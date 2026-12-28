---
title: 存储引擎另一极：LSM-Tree、SSTable、Compaction 与 RocksDB 深度解剖
description: 从“为什么 B+ 树在高频随机写入下写放大惨重、把 SSD 磨寿”出发，亲手重新发明 LSM-Tree（WAL + 跳表 MemTable + 不可变 SSTable + Compaction），吃透 RUM 猜想三放大权衡与 RocksDB 的 Write Stall 写入停顿血案，并串联起半个现代分布式存储宇宙的同源谱系。
---

# 存储引擎另一极：LSM-Tree、SSTable、Compaction 与 RocksDB 深度解剖

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [02 B+ 树索引底层](/03-databases-relational/mysql/04-bplus-tree-and-index) 与 [05 三大日志与调优](/03-databases-relational/mysql/07-logs-ha-and-sharding)
> **核心内容**：
> - 既然 MySQL InnoDB 的 **B+ 树** 这么好用，为什么 TiKV、Cassandra、HBase、CockroachDB(Pebble)、Kafka/Flink 状态后端全不约而同选了 **`LSM-Tree`**？
> - 亲手把一张纸“从原地涂改”改造成“只往末尾追加”：**`WAL`、`MemTable`、`Immutable MemTable`、`SSTable`、`Bloom Filter`、`Tombstone` 墓碑删除**究竟一步步怎么协作？
> - **`Compaction`（合并压缩）** 两大流派 `Size-Tiered` vs `Leveled`（以及现代混合策略）到底怎么在 **`RUM 猜想`（读放大 / 写放大 / 空间放大）** 的不可能三角里做取舍？
> - **`RocksDB` 凭什么称霸工业界**（Column Family、Prefix Bloom、BlobDB 大值分离），以及那个把无数大厂折磨得半夜爬起来的 **`Write Stall`（写入停顿毛刺血案）** 怎么定位与根治。

## 0. 为什么“好好的 B+ 树”在疯狂写入场景下快撑爆了？

在 [MySQL B+ 树](/03-databases-relational/mysql/04-bplus-tree-and-index) 里，我们见识过 B+ 树查询时的绝美优雅：哪怕表里有 1 亿行数据，从树根往下跳 3~4 次就能精准摸到目标行，读性能极其稳定。

可一旦你把业务换成下面这些 **“写远大于读”的现代洪峰场景**——物联网传感器每秒上报 50 万条指标、风控日志每秒疯狂落盘、分布式 KV 数据库 TiKV 承接全公司高并发写入、Flink 实时算子维护上亿个流式状态键——B+ 树突然就开始喘粗气了。

为什么？想象你在写一本按拼音排序的《新华字典》：
- 每来一个新词，或者要修改某个旧词的一句释义，B+ 树必须先在磁盘上**随机定位到对应的那个 `16KB` 数据页**；
- 哪怕你只改了 **`100 字节`**，磁盘刷盘时也必须把整整 **`16KB`（放大了 160 倍！）** 原地覆写回磁盘；
- 更要命的是，数据页插满了还要**页分裂（Page Split）**，不仅要搬移半页数据、改父节点指针，还会让叶子页只装了一半（空间碎片严重！）；
- 在机械硬盘上这叫**随机寻道地狱**（磁头满盘乱跳，IOPS 只有区区一两百）；**就算换到昂贵的企业级 NVMe SSD 上，随机原地覆写依然会触发 SSD 主控芯片内部的垃圾回收与擦写放大，既拖慢延迟又疯狂消耗 SSD 寿命！**

**核心结论**：
- **B+ 树**的哲学是 **`In-place Update`（原地覆写）**——为了读得极其稳当，每次写入都费劲把新数据塞回精确的排序位置；
- **`LSM-Tree`（Log-Structured Merge-Tree，日志结构合并树）** 的哲学是 **`Out-of-place Append`（异地顺序追加）**——**把一切随机写（更新、插入、甚至删除！）统统变成全世界磁盘最爱的“纯顺序追加写”，事后再派后台清洁工悄悄合并整理！**

<DiagramSlot
  id="db-lsm-01-bplus-vs-lsm-write"
  title="左右对比：B+ 树随机原地覆写 16KB 页的写放大 vs LSM-Tree 顺序追加写"
  type="左右对比原理图"
  goal="一秒看懂为什么写密集场景下 LSM-Tree 的吞吐量能甩开传统 B+ 树好几个数量级"
>

- **整体布局**：左栏 `B+ 树（原地更新）`，右栏 `LSM-Tree（异地追加）`，每栏上半画内存、下半画磁盘。
- **核心元素与标注**：
  - 左栏：同时涌入 4 条随机 Key 写入（`k=92`, `k=15`, `k=77`, `k=3`）→ 必须分别顺着树定位到磁盘 **4 个完全不连续的 `16KB` 物理位置** → 红色粗锯齿箭头标注 **`随机 IO + 整页脏写 + 页分裂！改 100B 写 16KB（极高局部写放大）`**。
  - 右栏：同样 4 条随机 Key 写入 → ① 先极速**顺序追加**进磁盘末尾的 `WAL` 日志（绿色直线箭头）；② 同时插入**内存 `MemTable` 跳表**自动排序；③ 攒够 `64MB` 后一次性**连续大片顺序写入**磁盘生成新不可变文件 `SSTable`（绿色宽直箭头标注 **`纯顺序吞吐，拉满 SSD 物理极限！`**）。
- **关键流向与高亮**：底部小注——“世界没有免费午餐：LSM 省下的写入代价，会在**后台合并（Compaction）与读放大**时讨债！”

</DiagramSlot>

## 1. 第一步直觉方案与它的致命缺陷：如果只写追加日志会怎样？

顺着“顺序写最快”的第一性原理，我们来亲手一步步“重新发明” LSM-Tree：

- **第 1 代最笨方案（纯追加日志 `Append-Only Log`）**：来一条 `PUT(user:101, "Alice")` 就往文件末尾追一行；改余额 `PUT(user:101, "Bob")` 再往末尾追一行；读的时候从末尾倒着扫回来，碰到第一条就是最新值！
  - *结果*：写入速度快到飞起；**但读取慢到崩溃**（1000 万行全扫一遍！），而且删改了 100 万次的老数据永远占着磁盘不释放。
- **第 2 代加个“内存哈希目录”（Bitcask 思路）**：在内存里存一张哈希表，记着每个 Key 最新值在磁盘文件的偏移量。
  - *结果*：点查 `O(1)` 极快！**但有两个死穴**：① 所有 Key 必须能**全塞进内存**（TB 级存储直接 OOM）；② 哈希表**完全不支持范围查询**（`SELECT WHERE id BETWEEN 100 AND 500` 直接傻眼！）。
- **第 3 代终极蜕变（现代 `LSM-Tree`）**：既不想把所有 Key 全塞内存，又要支持高效范围扫描，还要保持磁盘纯顺序写！工程师把两个绝招合二为一：
  1. **内存里只放“最近热写的一小批”有序结构（`MemTable`，通常 `64MB`），满了就整块冻结并顺序刷成一个内部已经按 Key 排好序的不可变磁盘文件——`SSTable`（Sorted String Table）！**
  2. **后台定期把多个重叠的旧 `SSTable` 像归并排序一样合二为一（`Compaction`），顺手把被覆盖的旧版本和被删除的尸体（`Tombstone`）彻底扫地出门！**

你看，没有一句玄学，整个 LSM-Tree 就这样被你亲手推演出来了！

## 2. 现代核心原理深度解剖

### 2.1 一条数据的一生：读写完整链路与 `Tombstone` 墓碑删除

以工业界绝对王者 **RocksDB** 为例，看看一次写入和一次读取到底经历了哪几站：

#### 写路径（快到像写内存！）
1. **写 `WAL`（预写日志，Write-Ahead Log）**：先把 `PUT(k, v)` 纯顺序追加到磁盘日志文件末尾（保证突然断电内存全清空时，重启还能重放 WAL 找回数据！）。*(注：对吞吐极敏感且容忍丢秒级数据的场景甚至可以关掉 `sync` 或关 WAL。)*
2. **写活跃内存表 `MemTable`**：默认底层是 **`SkipList`（跳表）**（和 Redis ZSet 同款，但更擅长无锁并发插入，实现比红黑树简单太多！），按 Key 严格有序存放。写完这两步，**立刻给客户端返回 OK！全程零随机磁盘 IO！**
3. **冻结为 `Immutable MemTable`**：当 `MemTable` 涨到阈值（如 `64MB`），瞬间把它变成**只读冻结态**（不再接受写入），同时光速新建一个空的活跃 `MemTable` 继续接业务流量——业务写入毫无停顿！
4. **后台 `Flush` 刷盘成 `L0 SSTable`**：后台线程把只读的 `Immutable MemTable` 从头到尾遍历一遍（本来就是排好序的！），**顺序写成磁盘上 `Level 0` 层的一个全新不可变 `.sst` 文件**，随后安全丢弃对应的旧 WAL 文件。

#### 删数据竟然也是“写”？`Tombstone` 墓碑机制的惊天陷阱

新手最容易问：“`SSTable` 文件一旦写到磁盘上就是**彻底不可变（Immutable）** 的，那我执行 `DELETE(user:101)` 怎么删掉它？”

答案极其反直觉：**不删！而是再往 `MemTable` 里新写入一条特殊标记记录——`Tombstone`（墓碑，Type = `Deletion`）！**
- 等到将来某次读操作查 `user:101` 时，从新到旧扫到这块“墓碑”，就知道“哦，它已经死了”，立刻返回 `Not Found`，绝不再往下找旧 SSTable 里躺着的老数据；
- 只有当后台 **`Compaction`** 一路把包含墓碑的层和包含旧数据的**最底层**合并到一起时，墓碑和尸体才会“同归于尽”真正释放磁盘空间！
- **血泪副作用**：如果你一次性 `DELETE` 掉 5000 万条过期日志，**删除刚执行完的那一刻，磁盘占用不但没变小，反而变大了！** 而且后续范围扫描扫过这片“墓碑坟场”时，CPU 要跳过几千万个墓碑才能找到下一条活数据，查 10 条数据耗时从 `1ms` 暴涨到 `5 秒`（经典 **Tombstone Storm 墓碑风暴**）。

#### 读路径（从新到旧逐层追查）
当执行 `GET(k)` 时，因为同一 Key 的多个版本可能同时存在于不同层，**必须严格按“从最新到最旧”的顺序查**：
1. 查活跃 `MemTable`（命中立即返回）；
2. 查等待刷盘的 `Immutable MemTable` 队列（从新到旧）；
3. 查内存 **`Block Cache`**（LRU / Clock 缓存热点 Data Block）；
4. 查 **`L0` 层的所有相关 `SSTable`**——**重点！** 因为每个 `L0` 文件都是某段时间 `MemTable` 直接倒出来的，它们的 Key 范围**彼此严重重叠！**（文件 A 有 `a~z`，文件 B 也有 `b~y`），所以**只要范围覆盖了 `k`，就必须把这些 L0 文件挨个查一遍**（好在有布隆过滤器短路！）；
5. 查 **`L1` → `L2` → … → `Ln` 层**——从 `L1` 开始，**同一层内所有 `SSTable` 的 Key 范围严格互不重叠且全局有序！** 所以每层通过二分查找最多只需锁定 **1 个** 文件！

<DiagramSlot
  id="db-lsm-02-write-read-full-path"
  title="LSM-Tree 完整读写链路与 Tombstone 墓碑生命周期图"
  type="双层上下流转架构图"
  goal="一口气串联写路径、后台 Flush/Compaction、L0 重叠 vs L1+ 不重叠特性以及读路径短路机制"
>

- **整体布局**：上半区为“内存 RAM”，下半区为“磁盘 SSD/NVMe”，左侧标“写入流（绿色编号 ①②③④）”，右侧标“读取流（蓝色虚线 R1→R4）”。
- **核心元素与标注**：
  - 内存区：`Active MemTable（跳表，64MB，读写并发）` → 写满冻结箭头 → `Immutable MemTable（只读排队）`；右上独立方框 `Block Cache（热点数据块缓存）` 与 `Filter/Index 缓存`。
  - 磁盘左侧：`WAL（顺序追加日志，断电重放保命）`。
  - 磁盘分层区：
    - **`Level 0`**：画 3 个横条文件，标出重叠区间 **`[a..m]`、`[c..z]`、`[b..k]`**（醒目橙字：“范围重叠！读可能查多个 L0 文件！”）。
    - **`Level 1`（目标 `256MB`）**：画 4 个横条文件 **`[a..d]`、`[e..i]`、`[j..p]`、`[q..z]`**（绿色标注：“严格不重叠！每层二分最多查 1 个文件！”）。
    - **`Level 2`（目标 `2.5GB`）** → **`Level 3`（目标 `25GB`）**，层容量逐级放大 `10 倍`！
  - 墓碑示意：在 `L0` 里放一个黑色小标签 `k=user:7 [DEL墓碑]`，在 `L2` 里放一个灰色旧块 `k=user:7 "old"`，箭头提示“Compaction 合并到达最底层时一并物理清除！”。
- **关键流向与高亮**：标注读路径顺序 `R1 MemTable → R2 Immutable → R3 查全部覆盖 L0 → R4 L1..Ln 每层至多 1 个（经 Bloom Filter 秒判跳过！）`。

</DiagramSlot>

### 2.2 拆开一个 `SSTable` 文件：里面的每一个字节是怎么省出空间的？

既然 `SSTable` 一旦生成就再也不修改，引擎就可以在写它时把空间压缩和查询加速压榨到极致！打开一个典型的 RocksDB `BlockBasedTable` (`.sst`) 文件，里面长这样：

- **`Data Blocks`（数据块，默认 `4KB` 或 `16KB`）**：真正存有序 KV 对的地方。因为 Key 是排好序的，相邻两个 Key 往往长得几乎一模一样（比如 `user:0000101` 和 `user:0000102`）！于是采用 **前缀压缩（Prefix Compression）**（只存“共享前缀长度 + 差异后缀”），每隔 `16` 个 Key 放一个完整 Key 的 **Restart Point（重启点）** 支持块内二分查找！最后整个 Block 再套一层 `LZ4` 或 `Zstd` 压缩，体积往往骤降 `3~5 倍`！
- **`Filter Block`（过滤器块 —— `Bloom Filter` 布隆过滤器）**：**LSM 读性能的救命恩人！** 每个 SSTable 会算出一份紧凑的布隆过滤器位图（平均每 Key 只需约 `10 bit`，假阳性率约 `1%`！原理见 [Redis 生产实战中的布隆过滤器](/04-databases-nosql-analytics/redis/04-production-patterns)：说“不存在”**100% 绝对不存在**，说“存在”有 1% 概率误报）。查一个根本不存在的 Key 时，**只需查内存里的 Bloom Filter 就能跳过 99% 的磁盘 Data Block IO！**
- **`Index Block`（稀疏索引块）**：记录每个 Data Block 的最大边界 Key 及其在文件里的 `offset + size`。查 Key 时先二分查 `Index Block` 精准跳到唯一那个 `Data Block`，避免扫描整个 SSTable！
- **`Metaindex Block`**：记录 `Filter Block`、属性统计块（行数、删除数、时间戳范围）等元数据块的位置。
- **`Footer`（固定长度文件尾）**：永远蹲在文件最末尾固定几十字节！里面存着 `Index Block` 和 `Metaindex Block` 的指针，外加一个校验文件合法性的 **`Magic Number`（魔数**——一段写死的固定指纹字节，防止误读错文件格式或磁盘损坏）。*(为什么放文件尾不放文件头？因为写 SSTable 时流式顺序写出 Data Blocks，直到最后才知道总共有多少块、索引在哪，直接追加一个 Footer 收尾最痛快！)*
- **`Partitioned Index / Filter`（分片索引与过滤器，应对超大 SSTable）**：当单个大 SSTable 达到几十上百 MB 时，如果把整份 Index Block 和 Bloom Filter 一股脑全塞进常驻内存依然很重；RocksDB 允许把它们也切成小片并存进 `Block Cache` **按需懒加载**，既保留 O(1) 定位又不爆内存。
- **外围控制双胞胎 `MANIFEST` + `CURRENT`**：`MANIFEST` 是一个记录“哪一层现在有哪些 SSTable 文件、最大最小 Key 是多少”的日志；`CURRENT` 里只写一行当前最新的 `MANIFEST` 文件名。每次 Flush 或 Compaction 完成后原子更新它们，崩溃重启绝不会丢文件或读到半截损坏表！

<DiagramSlot
  id="db-lsm-03-sstable-binary-layout"
  title="SSTable（BlockBasedTable）内部二进制布局与前缀压缩 + Footer 倒查流程"
  type="内存/磁盘文件布局解剖图"
  goal="让读者彻底看清一个不可变 .sst 文件里的每一块字节，理解为什么查一个不存在的 Key 几乎零磁盘 IO"
>

- **整体布局**：中间主体为一根横向展开的矩形文件条（从字节 0 到 EOF），底部画 `Data Block` 局部放大框，右下角单独画 `MANIFEST` + `CURRENT` 关联框。
- **核心元素与标注**：
  - 主文件条从左到右：`Data Block 0` | `Data Block 1` | `...` | `Data Block N` | **`Filter Block (Bloom Filter)`** | **`Index Block (稀疏索引)`** | `Properties/Meta Block` | `Metaindex Block` | **`Footer (固定末尾+Magic Number)`**。
  - 局部放大 `Data Block`：`[shared=10, unshared=1, "2", val]` + `Restart Array [0, ...]` + 外层 `Zstd/LZ4 压缩`。
  - 顶层查询编号箭头：① 打开文件先读末尾 `Footer` → ② 顺指针读 `Index Block` + `Filter Block`（常驻内存缓存）→ ③ 先问 Bloom Filter “Key 在不在？”：绿箭头“一定不在 → **0 次磁盘读取立刻放弃！**”；蓝箭头“可能在 → 二分 `Index Block` 精准单次读取 `Data Block 1`”。
- **关键流向与高亮**：标注 RocksDB 高级优化 **`Partitioned Index/Filter`**（当单 SSTable 高达几十 MB~百 MB 时，把索引和过滤器也切片按需加载，防止打爆内存）。

</DiagramSlot>

### 2.3 `Compaction`（合并压缩）三大流派：为什么没有万能的合并策略？

数据不断 Flush 下来，SSTable 越来越多、旧版本越积越厚、墓碑满地都是。后台 **`Compaction`** 清洁工必须定期出手：挑出几个文件，用类似归并排序的多路归并算法把它们读出来，去重留最新、踢掉底层过期墓碑，写成一批新 SSTable 再原子替换掉旧文件。

怎么挑文件合并？这直接决定了存储引擎的性格，工业界演化出两大经典流派 + 一大混合前沿：

#### 1. `Size-Tiered Compaction`（STCS，大小分级合并）
- **玩法**：**攒够 `N` 个（比如 4 个）体积差不多的文件**（如 4 个 `64MB` 的），一口气合并成一个 `256MB` 的；再攒够 4 个 `256MB` 的，合并成 `1GB` 的……（Apache Cassandra 和早期 HBase 默认风格）。
- **优点**：每个字节被重复搬运的次数少——**写放大（WA）极低！** 写入吞吐极其狂暴。
- **致命痛点**：
  - **空间放大（SA）恐怖**：在执行最顶层大合并（Major Compaction）那一瞬间，磁盘上同时躺着 `老文件 100GB` + `正在生成的新文件 100GB`，**你必须永远给磁盘预留 `50%` 空闲空间（SA 可达 `2x` 甚至更高！）**，否则合并当场报 `No space left on device`！
  - **读放大（RA）偏高**：不同大文件之间 Key 范围**依然可能互相重叠**，查一次可能要扫好多份 Bloom Filter 和文件！

#### 2. `Leveled Compaction`（LCS，层级合并）
- **玩法**：LevelDB 和 **RocksDB 默认王者策略**！把磁盘划分成严格递增的层 `L0, L1, L2, L3, ...`，**相邻层总容量通常按 `10 倍` 放大**（比如 `L1 = 256MB`, `L2 = 2.5GB`, `L3 = 25GB`, `L4 = 250GB`），并且强行规定：**从 `L1` 开始，同一层内的所有文件 Key 范围绝不许重叠！**
  - 一旦 `L1` 超容量了，挑出 `L1` 里一个文件（比如 `[g..m]`），把 `L2` 里所有和 `[g..m]` 重叠的那大约 10 个文件找出来，一起合并写回 `L2`！
- **优点**：
  - **空间放大（SA）极其可控（约 `1.11x`！）**：因为每层最多多出约 `10%` 的上层未归并重叠数据（`1 + 1/10 + 1/100... ≈ 1.11`），几乎不浪费 SSD 空间！
  - **读放大（RA）和范围查询极佳**：`L1+` 每层绝对最多查 1 个文件！
- **致命痛点**：**写放大（WA）剧增！** 挑 `L1` 里 `1` 份数据往下合并到 `L2` 时，因为 `L2` 容量是 10 倍大，往往要顺带拖出 `L2` 里整整 `10` 份原本没动过的数据陪着重写一遍！数据从 `L0` 一路落到 `L4`，**每个字节可能被反复读写 `10 ~ 30` 倍以上！**

#### 3. 混合与特化策略：`FIFO` 与 `Tiered + Leveled`（现代前沿！）
- **`FIFO Compaction`**：专门用来存 TTL 过期缓存/时序监控数据——压根不合并！总大小超过上限直接把最老的文件整块 `rm` 删掉，**写放大 ≈ 1**，爽到极点！
- **`Tiered + Leveled` 混合策略**（RocksDB `Universal Compaction` / ScyllaDB `ICS`（增量合并，分片控空间避免 2× 爆盘） / Apache Cassandra 5.0 `UCS`（统一合并，按分层密度动态自适配 Tiered 与 Leveled） / Pebble 的进化思路）：上层新热数据先用 Tiered 吸收突发写入狂暴降写放大，下层冷大块数据用 Leveled 控住空间放大和读延迟！

<DiagramSlot
  id="db-lsm-04-stcs-vs-lcs-compaction"
  title="Compaction 策略大对决：Size-Tiered（STCS）vs Leveled（LCS）vs 混合思路"
  type="三栏并列文件块演变图"
  goal="直观算清为什么 STCS 吃掉双倍磁盘空间，而 LCS 每次跨层合并要把 10 倍数据陪着重写一遍"
>

- **整体布局**：画布横向三栏——左栏 `Size-Tiered (STCS)`、中栏 `Leveled (LCS)`、右栏 `混合思路 (Tiered + Leveled)`。
- **核心元素与标注**：
  - 左栏 STCS：4 个大小相等、范围重叠的小框 `[a..z] [b..y] [a..w] [c..z]` 合并为 1 个 `4x 大框`（虚线框画出**旧大文件 + 新合并大文件并存**，红字标注 `瞬时空间翻倍 SA≥2x`；绿字标注 `写放大低 WA≈4~10x`）。
  - 中栏 LCS：`L1` 1 个小框 `[g..m]` 向下箭头穿透 `L2` 中与之重叠的约 **10 个** 互不重叠文件框 `[f..h] [h..j] ... [l..n]` → 合并后重新切回 `L2`；醒目红字标注 **`1 份牵连 10 份陪跑重写！WA≈10~30x+`**；绿字标注 `SA≈1.11x，每层至多查 1 文件`。
  - 右栏混合：最热的小层先按 Tiered 归并缓冲写洪峰，稳定底层维持非重叠分区块以控空间与加速点查。
- **关键流向与高亮**：用一行加粗数字对比三者的典型磁盘预留要求（STCS 需留 `~50%`，LCS 仅需留 `~10%~15%`）。

</DiagramSlot>

### 2.4 统领所有存储引擎的物理铁律：`RUM 猜想` 与三放大权衡

2016 年哈佛大学 DASlab 提出了存储界著名的 **`RUM 猜想`（Read, Update/Write, Memory/Space overheads）**：

> **任何读写存储数据结构，都不可能同时把「读放大（RA）」、「写放大（WA）」、「空间放大（SA）」三者全部压到理论最优（`1x`）——你优化了其中两项，第三项必然反弹！**

- **读放大（Read Amplification, RA）**：逻辑上读 `1` 条数据，底层实际要发起几次磁盘/页读取（或读多少倍字节）。
- **写放大（Write Amplification, WA）**：逻辑上写 `1KB` 业务数据，底层磁盘（含 WAL + Flush + 各层 Compaction）实际承受了多少 KB 写入。*(别忘了底下还有 SSD 主控自己的设备级写放大！)*
- **空间放大（Space Amplification, SA）**：实际有效业务数据 `100GB`，磁盘上占了多少 GB（被旧版本、墓碑、未满页填充率、预留空间撑大）。

<DiagramSlot
  id="db-lsm-05-rum-triangle-tradeoff"
  title="RUM 猜想三放大权衡三角：B+ 树、Leveled LSM、Size-Tiered LSM 到底押注了谁？"
  type="三角定位权衡图"
  goal="帮读者跳出死记硬背，站在第一性原理高度看懂全球所有存储引擎都在三角平面里挑位置"
>

- **整体布局**：画布中央为一个正三角形，三个顶点分别标注 **顶角 `低读放大 (Low RA)`**、**左下角 `低写放大 (Low WA)`**、**右下角 `低空间放大 (Low SA)`**。
- **核心元素与标注**：
  - 靠近**顶角偏右**（兼顾低 RA + 适中 SA，牺牲随机 WA）：放置 **`B+ 树（MySQL InnoDB / PG）`**，注 `点查极稳 ~3~4 IO，随机写放大高`。
  - 靠近**顶角与右下角连线中点**（兼顾低 SA + 较好 RA，牺牲 WA）：放置 **`Leveled LSM（RocksDB / TiKV / Pebble）`**，注 `SA≈1.11x，WA≈10~30x`。
  - 靠近**左下角**（极低 WA，牺牲 SA 与 RA）：放置 **`Size-Tiered LSM（Cassandra / 早期 HBase）`**，注 `写极快，SA 可达 2x`。
  - 最贴近**左下角极点**（几乎零写放大 + 零合并）：放置 **`FIFO LSM / Append-Only Log（Kafka）`**，注 `只管顺序追加，按时间整段丢弃`。
  - 额外在左侧边外浮一个标签说明：**`Bitcask / 内存索引哈希`** 贴近极低 RA + 低 WA，但代价是**极高的内存成本**。
- **关键流向与高亮**：三角形正中央放醒目红色叉号：**`物理不可能点：(RA=1, WA=1, SA=1)`**！

</DiagramSlot>

### 2.5 `RocksDB` 凭什么成为半个基础设施界的“隐形心脏”？

Google 写了轻量级 **LevelDB**，但它是单线程后台 Compaction、缺企业级监控和丰富调优开关。Meta（Facebook）基于 LevelDB 深度魔改出 **`RocksDB`**，塞进了四大工业级杀器：

1. **`Column Family`（列族，逻辑分表神器）**：
   - 你可以把一个 RocksDB 实例切出多个相互独立的命名空间（Column Family），比如 `cf_data`、`cf_meta`、`cf_lock`！
   - **绝妙之处**：每个 CF 拥有**完全独立的 MemTable、Block Cache、Compaction 策略**（例如小而热的表开激进 Compaction，大而冷的日志表开 Zstd + 大块），**但所有 CF 共享同一份 `WAL` 日志！** 这意味着**跨多个 CF 的 `WriteBatch` 写入天然满足原子性（要么全成功，要么全回滚）**——这正是 **TiKV** 实现 Percolator 分布式事务（`default` / `lock` / `write` 三个 CF 原子落盘！）的核心底座！
2. **`Prefix Bloom Filter`（前缀布隆过滤器）**：普通 Bloom Filter 只能加速精准等值点查 `GET(user:123)`，范围扫描 `SCAN(user:123:*)` 时直接失效；RocksDB 允许指定前缀提取器（如前 8 字节是 `user_id`），在范围扫描前先判断某个 SSTable 里到底有没有该用户的任意一条订单，**没有直接整文件跳过！**
3. **多线程并发 Flush & `Subcompaction`（子合并切分）**：把一个超大 `L0 → L1` 单线程卡脖子的合并任务，按 Key 范围劈成好几份同时多线程跑，吃满现代多核 CPU 与 NVMe 并发队列！
4. **`BlobDB` / `Titan`（大 Value 键值分离，降写放大核弹！）**：
   - 想一想：如果你的业务存的是 `20B 的 Key` + `16KB 的 JSON/图片缩略图 Value`，每次 Compaction 把这 `16KB` 大块 Value 跟着 Key 反复重写 `20` 遍，写放大简直丧心病狂（其实来自经典论文 **WiscKey** “Key 与大 Value 分离存储、LSM-Tree 只保留轻量的 Key 与值偏移指针”的思想）！
   - **`BlobDB`（以及 PingCAP 开源的 `Titan`）**：当 Value 大于阈值（如 `1KB` 或 `4KB`）时，**只把短短的 `Key -> (Blob 文件号, 偏移量)` 指针留在 LSM-Tree 里参与 Compaction，大块 Value 直接写进独立的 Append-Only Blob 文件！** Compaction 搬运的数据量瞬间骤降 `10~50 倍`，写放大断崖式下降！*(代价：读一次多一次指针跳转，且 Blob 文件需要独立垃圾回收 GC。)*

## 3. 生产环境高频踩坑与排障实战

### 血案头号杀手：`Write Stall`（写入停顿毛刺血案！）

只要你在生产上用过 RocksDB、TiKV、MyRocks 或 Flink RocksDB State Backend，十有八九撞见过这个让人心脏骤停的现象：**平时写入延迟平稳得像条直线（P99 = `2ms`），突然某几秒钟，延迟垂直冲上天变成 `8000ms` 甚至直接超时报错，紧接着又突然恢复正常，循环反复像心电图锯齿！**

这就是大名鼎鼎的 **`Write Stall`（主动写入限速/停顿保护）**。它不是 Bug，而是 RocksDB 的保命刹车——当**前台写入速度持续高于后台 Flush 或 Compaction 消化速度**时，再不踩刹车，L0 文件堆到几百个、读延迟会直接炸穿内存与磁盘！

三个最常见的触发红线（默认/典型开关）：
1. **Immutable MemTable 堆积过多**：`max_write_buffer_number` 填满且 Flush 线程来不及刷盘 → 直接 **Stop 阻塞**前台一切写入！
2. **`L0` 文件数爆表**：超过 `level0_slowdown_writes_trigger`（典型默认 `20`）→ 开始**人工 `sleep` 降速限流**；超过 `level0_stop_writes_trigger`（典型默认 `36`）→ **直接完全停止写入（Stop Writes），P99 当场原地升天！**
3. **`Pending Compaction Bytes`（待合并字节堆积）超标**：达到 `soft_pending_compaction_bytes_limit`（典型 `64GB`）开始限速，达到 `hard`（典型 `256GB`）直接彻底停写！

<DiagramSlot
  id="db-lsm-06-rocksdb-cf-and-write-stall"
  title="RocksDB 共享 WAL 多列族架构、BlobDB 大值分离与 Write Stall 雪崩传导链"
  type="双区架构与告警链图"
  goal="一口气看懂工业级 RocksDB 的两大王牌特性，以及 Write Stall 为什么会炸出恐怖的锯齿状延迟毛刺"
>

- **整体布局**：上半区画 `Column Family + 共享 WAL + BlobDB 分离` 结构；下半区画一条横向因果红灯链 `Write Stall 血案触发链`。
- **核心元素与标注**：
  - 上半区：底部一条公共 **`Shared WAL`（保证跨 CF 原子 `WriteBatch`）**，上方并立三个独立 `CF`：`cf_default`、`cf_lock`、`cf_write`（各配独立 MemTable 与 Compaction）；右侧引出 `Value > 4KB` 虚线箭头分流至独立的 **`Blob Files（Append-Only，免随 LSM 反复重写！）`**，LSM 内仅存轻量指针。
  - 下半区雪崩链（从左到右）：① `突发批量灌数 / 大值重写` → ② `Flush & Compaction 跑满磁盘/单线程追不上` → ③ `L0 文件数 15 → 20（橙灯 Slowdown 人工限速）→ 36（红灯 Stop Writes 彻底卡死前台写！）` → ④ `上游请求队列爆满、超时重试 → 恶性循环！`
- **关键流向与高亮**：下半区底部列出对应四味解药：`提高 max_background_jobs + subcompactions`、`开启 BlobDB 分离大 Value`、`避免短时巨量灌数 & 开启 Rate Limiter 平滑后台 IO`、`L0 与 L1 容量匹配调优`。

</DiagramSlot>

#### 排障与根治清单
- **第一眼看日志**：`grep -i "stalling writes\|stopping writes" LOG`（RocksDB 自己的 `LOG` 文件会白纸黑字写清楚到底是因为 `level0`、`pending_compaction_bytes` 还是 `memtable` 卡住的！）。
- **调优铁律**：
  1. **拉高后台并发**：`max_background_jobs`（通常按核数与 NVMe 吞吐适当放大到 `8~16`）并开启 `max_subcompactions`，别让 `L0→L1` 成为单核瓶颈；
  2. **开启 `Rate Limiter` 平滑后台 IO**：防止大 Compaction 瞬间吃光 100% 磁盘带宽，反而把前台 `WAL fsync` 和读请求活活饿死（产生毛刺！）；
  3. **大 Value（>1KB~4KB）果断评估 `BlobDB / Titan`**，直接从源头砍掉 80%+ 写放大；
  4. **警惕大范围 `DeleteRange` 或百万级墓碑风暴**：大批量删历史冷数据尽量按时间分表/分库或直接走 FIFO TTL，实在要删则在低峰期分批并触发手动 Compact。
  5. **给 `Bloom Filter` 和 `Index` 合理划拨内存**：别让它们每次都挤出 Block Cache 或被淘汰回磁盘，否则每次点查都要多做 1~2 次随机 IO。

## 4. 选型权衡（Trade-off）与生产实战视角

### 4.1 同源谱系全景：你每天都在跟 LSM-Tree 打交道！

别以为 LSM-Tree 是冷门学术玩具，半个现代云原生存储宇宙都是它的亲戚：

- **嵌入式单机内核**：Google **`LevelDB`** → Meta **`RocksDB`** → CockroachDB 用 Go 纯重写的 **`Pebble`**（彻底消灭 CGO 调用开销与 GC 撕裂！） → 存算分离对象存储新星 **`SlateDB`**（直接把 SSTable 存上 S3！）。
- **分布式 KV / 数据库**：**TiKV**（底层 RocksDB + Multi-Raft，见下一篇 [NewSQL 深度剖析](/03-databases-relational/02-newsql-tidb-cockroachdb-spanner)）、**MyRocks**（Meta 把 MySQL 的 InnoDB 换成 RocksDB，硬盘压缩省一半！）、**Cassandra / ScyllaDB**、**HBase**。
- **流计算与大数据近亲**：**Apache Flink**（超大状态后端就是 RocksDB！）、**Kafka Streams**、以及概念高度同源的 **ClickHouse `MergeTree`**（不可变有序 Part + 后台 Merge，见 [ClickHouse MergeTree](/04-databases-nosql-analytics/clickhouse/02-mergetree-and-sparse-index)）和 **Lucene `Segment`**（不可变倒排段 + 后台合并）。

### 4.2 终极选型表：`B+ 树` vs `LSM-Tree`

| 维度 | **`B+ 树`（InnoDB / PG / WiredTiger）** | **`LSM-Tree`（RocksDB / Pebble / Cassandra）** |
| :--- | :--- | :--- |
| **核心更新方式** | 原地覆写固定页（`In-place Update`） | 纯顺序追加日志 + 不可变文件（`Out-of-place Append`） |
| **随机写入吞吐** | 中（受制于随机 IO 与页分裂） | **极高**（前台写入纯顺序，吃满磁盘极限） |
| **点查 / 范围读稳定性** | **极高且极稳定**（通常 `3~4` 层树高直达，无墓碑拖累） | 良好（靠 Bloom Filter + Cache；但冷点查/L0 堆积/墓碑风暴时延迟易抖动） |
| **空间占用与压缩比** | 偏松散（页分裂导致填充率常仅 `60%~75%`） | **极高压缩比！**（不可变顺序块 + 前缀压缩 + Zstd，通常比 InnoDB 省 `40%~60%` 空间） |
| **写放大（WA）** | 随机小行更新极大（改 `100B` 写 `16KB` 页） | 分散在后台 Compaction（Leveled 仍可达 `10~30x`，大 Value 需 BlobDB） |
| **删除性能陷阱** | 标记删除页内槽位，空间可原地复用（PG 需 VACUUM） | 写墓碑反增体积，批量删易炸出 Tombstone 扫描风暴 |
| **典型主场** | **传统核心 OLTP、读多写少、强延迟平稳性** | **写远大于读、高压缩比诉求、分布式 KV 存储底座、时序/流状态** |

**进阶实战清醒视角**：选存储引擎从来不是“谁更先进取代谁”。在单机事务型核心库里，B+ 树依然稳坐江山；而在大规模分布式 KV、高压缩成本敏感业务、物联网/风控写洪峰里，LSM-Tree 则是当之无愧的王者。甚至现代数据库（如 OceanBase、TiDB 生态）早已把两者优势融会贯通——前台增量写走 LSM，后台稳定查询与列存异步构建 B+ 树/列存视图！

## 5. 常见追问

> **连环第 1 问（校招入门）**：既然 MySQL 的 B+ 树查询那么快，为什么 RocksDB、Cassandra、TiKV 这些存储引擎还要另起炉灶发明 LSM-Tree？
- **自然作答思路**：本质是读写矛盾与介质物理特性。B+ 树是原地覆写，随机写场景下哪怕改 100 字节也要把整页 16KB 刷回磁盘，还会触发页分裂，写放大高且压缩比低。LSM-Tree 把一切随机写/改/删统统转成磁盘最喜欢的**纯顺序追加写**：先写 WAL 保不丢，再进内存跳表 MemTable 排序，满了冻结成 Immutable MemTable 后台顺序刷盘为不可变 SSTable。代价是读要从新到旧查多层，且要靠后台 Compaction 清理旧版本。

> **连环第 2 问（校招→社招）**：数据刷成不可变的 SSTable 后，查询岂不是要翻遍几十个文件非常慢？删数据又是怎么删的？
- **自然作答思路**：读加速靠三层设计：一是 **`L1` 以上每层 Key 范围严格不重叠**，每层二分最多锁 1 个文件（只有 `L0` 因直接从 MemTable 刷出而重叠，需要多查）；二是每个 SSTable 都有稀疏 **`Index Block`**（通过文件尾 `Footer` 定位），免全文件扫描；三是**核心救星 `Bloom Filter`**，只要过滤器说“没有”就能 100% 跳过整块磁盘 IO。删除则是写入 **`Tombstone` 墓碑标记**遮蔽旧值，直到后台 Compaction 沉到最底层才物理释放，所以一次性删千万行短期内磁盘反涨，还易触发范围扫描的墓碑风暴。

> **连环第 3 问（社招进阶）**：Compaction 的 Size-Tiered 和 Leveled 怎么选？背后遵循什么理论？
- **自然作答思路**：背后是 **`RUM 猜想`（读放大 RA、写放大 WA、空间放大 SA 的不可能三角）**。Size-Tiered（STCS）合并同尺寸文件，搬运少、**写放大低**，适合极高写入，但大合并瞬间新旧并存**空间放大可达 `2x`** 且读放大偏高。Leveled（LCS，RocksDB 默认）每层放大 10 倍且 `L1+` 不重叠，**空间放大压到约 `1.11x`、读更稳**，代价是跨层合并会连带重写下层 10 倍重叠数据，**写放大剧增（`10~30x+`）**。所以工业界还会用 **FIFO** 扛 TTL 日志、或用 **Tiered+Leveled 混合策略**兼顾热写与冷存。

> **连环第 4 问（架构进阶）**：线上 RocksDB / TiKV 平时写入延迟只有 2ms，突然周期性飙升到几秒钟卡死（毛刺），你第一时间怀疑什么？如果存的都是 16KB 的 JSON 大 Value，有什么架构级优化？
- **自然作答思路**：最典型的就是 **`Write Stall`（主动写入限速/停顿）**！我会立刻 grep RocksDB `LOG` 里的 `stalling/stopping writes`，看卡在 `Immutable MemTable`、**`L0` 文件数超过 20/36 阈值**，还是 `pending_compaction_bytes` 爆表。根因都是前台写压倒了后台 Flush/Compaction。治理上会拉高 `max_background_jobs` 和 `subcompactions`、配 `Rate Limiter` 防止 Compaction 饿死前台 WAL 刷盘；而针对 `16KB` 大 Value 场景，架构级核武器是开启 **`BlobDB / Titan`（WiscKey 键值分离思想）**，把大 Value 单独扔进追加 Blob 文件，LSM 树里只参与短短的指针 Compaction，能把写放大和毛刺直接砍掉一个数量级。
