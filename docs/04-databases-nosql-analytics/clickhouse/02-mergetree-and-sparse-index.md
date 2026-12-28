---
title: MergeTree 引擎家族、主键稀疏索引与物化视图实战
description: 深度拆解 ClickHouse 灵魂引擎 MergeTree 的磁盘目录结构（Data Parts、primary.idx、.mrk 双偏移标记、.bin 压缩块），讲透每 8192 行只记 1 个索引点的稀疏索引为何省爆内存、ORDER BY 与 PARTITION BY 铁律、跳数索引，以及 Replacing/Summing/Aggregating 引擎与写入即预聚合的物化视图。
---

# MergeTree 引擎家族、主键稀疏索引与物化视图实战

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读完 [01 OLTP vs OLAP 与列式引擎](/04-databases-nosql-analytics/clickhouse/01-olap-and-columnar-engine)
> **核心内容**：
> - ClickHouse 的 **`MergeTree`** 为什么名字里带个 **`Merge`（合并）**？它跟前面刚拆透的 **LSM-Tree**（以及后续将学到的 Lucene Segment）有什么神奇的血缘关系？
> - **100 亿行数据**，MySQL 的 B+ 树索引要占好几十 GB 内存，而 ClickHouse 的 **`primary.idx` 稀疏索引** 竟然只需要区区 **`~20 MB`** 就能全放进内存、秒级跳过 99.9% 的数据！怎么做到的？
> - 磁盘里那个神秘的 **`*.mrk`（标记文件）** 为什么要存“**两个偏移量**”？
> - `ORDER BY`、`PRIMARY KEY`、`PARTITION BY` 到底怎么设计才不踩爆库？什么是 **二级跳数索引（Skip Index）**？
> - `ReplacingMergeTree`、`SummingMergeTree`、`AggregatingMergeTree` 怎么选？以及 ClickHouse 里的 **物化视图（Materialized View）** 根本不是 MySQL 的视图，而是一个**实时“写入即预聚合触发器”**！

## 0. 就算只读 1 列，扫完 1000 亿行也受不了！

上一篇我们见识了列存的暴力美学——10 亿行统计全表均值，只读一两列只要 0.1 秒。
但现实业务更多时候是这样的查询：
> “请帮我查 **昨天 14:00~14:10**、并且 **`app_id = 42`** 的错误日志有多少条！”

数据规模已经涨到了 **1000 亿行**。哪怕只读 `app_id` 和 `event_time` 两列，扫完 1000 亿行依然要读几十 GB！

**直觉第一反应**：“那学 MySQL，给 `(app_id, event_time)` 建一棵 B+ 树**稠密索引**（每一行都建一个索引项指过去）呗！”
立刻撞上两堵死墙：
1. **内存炸穿**：1000 亿行 × 每条索引指针 16 字节 = **1.6 TB！** 光是索引本身就能买一卡车内存条！
2. **写入拖垮**：ClickHouse 一秒要灌入 **100 万行** 日志，如果每插一行都要去一棵 1.6TB 的 B+ 树里做随机分裂、平衡、刷盘，写入吞吐当场从 100 万行/秒暴跌到 1 万行/秒！

**怎么办？** ClickHouse 的缔造者们想出了一个极其优雅、堪称教科书典范的方案：**`MergeTree` + 主键稀疏索引（Sparse Primary Index）！**

## 1. 从零解剖 `MergeTree`：不可变数据块（Part）+ 稀疏索引

### 1.1 先学它的写盘哲学：像 Lucene 和 LSM-Tree 一样“只追加、后合并”

还记得前面 [LSM-Tree 与 RocksDB](/03-databases-relational/01-lsm-tree-sstable-and-rocksdb) 里见过的“不可变顺序落盘 + 后台合并”吗（后续的 Elasticsearch Lucene Segment 也是同一思想）？ClickHouse 的 `MergeTree` 简直是异父异母的亲兄弟！
1. 当业务**批量插入（INSERT）** 10 万行数据时，ClickHouse **绝不去修改老文件**，而是在磁盘上新建一个独立目录，叫做一个 **Data Part（数据片段）**，比如叫 `202601_1_1_0`；
2. 在落盘前，它先在内存里把这 10 万行数据严格按你定义的 **`ORDER BY` 排序键**排好队，然后按列拆成 `*.bin` 压缩文件写盘；
3. 随着不断写入，分区里攒出一堆小 Part（`202601_1_1_0`、`202601_2_2_0`、`202601_3_3_0`……）；
4. 后台默默运转的 **Merge 合并线程** 定期挑出几个同分区的小 Part，把它们做多路归并排序合成一个更大的新 Part（`202601_1_3_1`），然后删掉老的小 Part！（这就是名字里 **`Merge`** 的由来！）

*(提前剧透下一篇大事故：正因为“每 `INSERT` 一次至少生成 1 个 Part”，如果应用蠢到每秒发 1000 次单行 `INSERT`，后台 Merge 当场忙疯直接拒写报错 `Too many parts`！)*

<DiagramSlot
  id="ch-mt-01-merge-lifecycle"
  title="MergeTree 的后台归并生命周期：小 Part 不断生成、异步合并成有序大 Part"
  type="背景合并演化图"
  goal="讲透 MergeTree 名字里 Merge 的由来，顺便直观理解数据为何能高速顺序写盘且为下一篇 Too many parts 打基础"
>

- **整体布局**：从左到右按时间推进。左侧为 3 批新写入触发生成的 3 个小 Part 文件夹（内部画有序小条）；中间为漏斗箭头标为 `Background Merge（多路归并排序）`；右侧生成 1 个干净紧凑的大 Part 文件夹。
- **核心元素与标注**：
  - Part 命名真实拆解示例：**`202601_1_1_0`**（用虚线箭头逐段注解：`202601` = 分区 ID；`1_1` = 最小/最大数据块编号；`0` = 合并层级 Level）。
  - 第二批 `202601_2_2_0`、第三批 `202601_3_3_0` 与之合体为 **`202601_1_3_1`**（层级从 `0` 升为 `1`！旁注“所有行重新按 `ORDER BY` 全局有序 + 若为 Replacing/Summing 引擎，顺便在这步完成去重/求和！”）。
  - 原先 3 个旧小 Part 标灰虚线“无活跃查询引用后安全物理删除”。
- **关键流向与高亮**：上方标明“**全程不可变（Immutable）**：并发读老 Part 完全无需加锁！”。

</DiagramSlot>

### 1.2 核心魔法：每 `8192` 行只记 1 个路标的 **稀疏索引（`primary.idx`）**

想一个生活里的天才类比：**查字典！**
如果一本 1000 页的厚字典，在目录里印了整整 **10 万个词**（每个词一页目录），那目录本身就比字典还厚了（这就是稠密索引）。
**聪明的字典只会在每一页的顶角印上“本页第一个词”（比如 `p.1: apple`、`p.2: banana`、`p.3: cat`）！** 目录瞬间薄如一张纸，你要找 `bag`，一眼看到它在 `apple` 和 `banana` 之间，直接翻开第 2 页就行了！

ClickHouse 把每一张排好序的数据表，每隔 **`index_granularity = 8192` 行（默认，叫做 1 个 Granule / 颗粒）**，只抽取出**那第 `0`、`8192`、`16384`、`24576`…… 行的排序键值**，写进一个叫 **`primary.idx`** 的极小文件里！

**来算一笔惊掉下巴的内存账**：
假设表里有 **100 亿行**（MySQL 稠密索引要 **160 GB** 起步）：
- 颗粒总数：`10,000,000,000 ÷ 8,192 ≈ 1,220,703` 个；
- 假设主键占 16 字节：`1,220,703 × 16 B ≈` **`19.5 MB`！**
**不到 20 MB 内存！** 一张 100 亿行的宇宙级大表，整张主键索引轻轻松松**常驻 RAM 内存里**，查找时直接在内存做二分查找，纳秒级就能死死锁住目标数据落在哪几个“8192 行小颗粒”里，**直接跳过 99.9% 无关数据！**

### 1.3 走进一个 Data Part 目录：揭秘 **`primary.idx` → `*.mrk` → `*.bin`** 三级跳！

打开 ClickHouse 磁盘上任意一个 Part 目录，你会看到这些极其工整的真实文件：

- **`primary.idx`**：刚刚讲的稀疏主键索引文件（按颗粒记录第 0, 8192, 16384... 行的排序键值，**常驻内存**）。
- **`amount.bin`、`app_id.bin`、`event_time.bin`**：每一列独立的**压缩数据文件**！注意：为了解压效率，它不是把一整列压缩成一个巨块，而是攒够大约 `64KB ~ 1MB` 的未压缩数据（`min_compress_block_size` / `max_compress_block_size`）就单独压成一个 **Compressed Block（压缩块）**，依次拼接在 `.bin` 里。
- **`amount.mrk2` / `app_id.mrk2`（Mark 标记文件）**：**连接“颗粒编号”和“物理压缩文件字节位置”的翻译官！**
  *面试杀手追问：为什么 `*.mrk` 文件里，每个颗粒要记录 **两个偏移量**（而不是一个）？*
  **想一想刚才的压缩结构就瞬间秒懂了！** 一个 `Compressed Block` 里可能装着 **好几个颗粒（比如颗粒 10、11、12）**。你想直接跳去读“颗粒 11”的 `amount` 列：
  1. **第一个偏移量（`offset_in_compressed_file`）**：告诉你这个颗粒所在的压缩块，在 **`amount.bin` 文件里的第几字节**——先读磁盘把这整块解压进内存！
  2. **第二个偏移量（`offset_in_decompressed_block`）**：告诉你“颗粒 11”的数据，在**解压出来的那块明文内存里的第几字节**——精准切出你要的那 8192 行！
- **`minmax_<partition_col>.idx`**：记录该分区里分区列的最大/最小值，先做粗粒度分区裁剪。
- **`count.txt`、`checksums.txt`、`columns.txt`**：行数统计、文件校验和、列定义元数据。

<DiagramSlot
  id="ch-mt-02-part-directory-anatomy"
  title="Data Part 内部三级定位：primary.idx → *.mrk 双偏移标记 → *.bin 压缩块"
  type="磁盘结构与偏移映射图"
  goal="彻底打通稀疏索引定位到物理磁盘解压的全链路，并一眼记住为何 .mrk 必须存“双偏移量”"
>

- **整体布局**：左中右三列文件框。左：`primary.idx（常驻内存）`；中：`app_id.mrk2（磁盘/PageCache 标记表）`；右：`app_id.bin（磁盘压缩块序列）`，下方展开一个被放大镜放大的解压明文块。
- **核心元素与标注**：
  - **左 `primary.idx`**：列出 Mark #0 `(1, ts1)`、Mark #1 `(42, ts5)`、Mark #2 `(42, ts9)`、Mark #3 `(88, ts2)`，每格旁注“间隔 8192 行”。高亮目标 `app_id = 42` 命中 **`Mark #1 ~ #2`**！
  - **中 `app_id.mrk2`**：对应每一行 Mark 存着一对坐标 **`(压缩文件偏移, 解压块内偏移)`**，如 Mark #1 → `(0x4000, 16384B)`。
  - **右 `app_id.bin`**：画出 `Compressed Block A [0x0000]`、`Compressed Block B [0x4000]`（高亮绿框！含 Mark #0、#1、#2 多个颗粒一起压缩）、`Compressed Block C [0x9200]`。
  - **放大镜展开**：将 Block B 解压后，用第二偏移量 `16384B` 精准切出 **颗粒 #1（8192 行）** 喂给向量化执行引擎！
- **关键流向与高亮**：标注 ① 二分查内存 `primary.idx` → ② 下标直查 `.mrk` 拿双偏移 → ③ 仅读并解压 Block B，Block A 与 C **一字节不读！**

</DiagramSlot>

<DiagramSlot
  id="ch-mt-03-sparse-vs-dense-index"
  title="左右对比：100 亿行表下 MySQL 稠密 B+ 树（160GB+）vs ClickHouse 稀疏索引（~20MB）"
  type="左右对比图"
  goal="直观建立“为什么 ClickHouse 的索引小到能全塞进内存、却依然快如闪电”的数量级直觉"
>

- **整体布局**：左栏红标「稠密索引（每 1 行 1 个指针）」；右栏绿标「稀疏索引（每 8192 行 1 个路标）」。
- **核心元素与标注**：
  - **左栏**：100 亿行数据上方压着一棵巨大臃肿的 B+ 树，100 亿个指针节点标明占用 `~160 GB`（远超单机内存，被迫高频磁盘随机找树页！写入时还要频繁页分裂）。
  - **右栏**：100 亿行数据被切分成 `122 万个` `8192 行`小方块，上方仅一条细长的 `primary.idx` 配列，标注占用 **`~19.5 MB`（缩小 8,000 倍，常驻内存零磁盘 I/O！）**。
- **关键流向与高亮**：右下角诚信标注 **Trade-off 代价**：稀疏索引**最多只能精确到“8192 行颗粒”**，命中后仍需把这 8192 行扫完过滤（所以它天然适合范围/批量分析，而不如 B+ 树适合极高并发的“单行 1ms 精准点查”！）。

</DiagramSlot>

## 2. 建表三巨头与跳数索引：`ORDER BY`、`PRIMARY KEY`、`PARTITION BY` 怎么配？

写好一张 ClickHouse 建表 DDL，基本就决定了 80% 的查询性能！

### 2.1 `ORDER BY` vs `PRIMARY KEY`（大坑：它俩不要求唯一！）

刚从 MySQL 转过来的新人一定会震碎三观：
- **在 ClickHouse 里，`PRIMARY KEY` 不保证唯一！** 你可以连续插入 100 条主键完全一模一样的数据，ClickHouse 照单全收（它根本不敢在高频写入时查全表判重！）。
- **`ORDER BY` 决定了数据在磁盘上的物理排序方式**；**`PRIMARY KEY` 决定写进 `primary.idx` 稀疏索引的键**。
- 平时写表只写 `ORDER BY (a, b, c)` 就够了（默认 `PRIMARY KEY` 自动等于 `ORDER BY`）。如果 `c` 是一个很长的字符串字段（比如 `url`），放进内存 `primary.idx` 太占空间，可以显式把 `PRIMARY KEY` 设为 **`ORDER BY` 的前缀**，例如 `ORDER BY (a, b, url)` + `PRIMARY KEY (a, b)`！

**排序键 `ORDER BY` 黄金设计三法则（也是最左前缀匹配！）**：
1. **高频出现在 `WHERE` 里做等值过滤的字段放前面**（同理 MySQL 最左前缀！）。
2. **低基数列放前面，高基数列放后面**！例如 `ORDER BY (tenant_id, event_type, toDate(event_time), user_id)`——为什么？
   - 低基数列放前面，相邻行值高度相同，`LZ4` / `RLE` 压缩率飙升；
   - **时间列慎用精确到秒/毫秒的 `event_time` 排最前面！** 如果把 `event_time` 精确到毫秒放第一位，后面的 `tenant_id` 全被打散乱序了，按 `tenant_id` 查就失效！通常先放业务维度列，或用 **`toDate(event_time)` / `toStartOfHour(event_time)`** 截断后再接高基数列！
3. **一般控制在 `3 ~ 5` 个字段以内**，不要把 20 个字段全塞进 `ORDER BY`（既浪费 `primary.idx` 内存，又拖慢后台 Merge 排序！）。

### 2.2 `PARTITION BY`（分区键）铁律：它是管生命周期的，不是用来查数据的！

新手最爱犯的惨剧：一看“按用户查得多”，就随手写了个 `PARTITION BY user_id` 或者 `PARTITION BY toStartOfMinute(event_time)`！
- **结果 10 秒钟内库就炸了！** 100 万个 `user_id` = **100 万个独立分区目录**！每一次批量写入都要裂成几千个小 Part 目录写入磁盘，**ZooKeeper / ClickHouse Keeper**（负责在多副本之间协调表元数据与选主的分布式协调组件）元数据瞬间爆炸，重启加载都要卡半小时！

**记住分区键的唯一正道**：
- **分区是为了方便冷热清理和物理删除！** 比如 `ALTER TABLE app_logs DROP PARTITION '202501'`（秒级删掉一整个月几十亿行，零写放大！），以及配合 `TTL` 自动过期清理。
- **粒度铁律**：通常选择 **按月 `toYYYYMM(event_time)`**；单月超过几十亿行/数 TB 的超级大表才考虑 **按天 `toYYYYMMDD(event_time)`**！控制整张表的**活跃分区总数在几十到几百个以内**（超过 1,000 个就该警惕了！）。

### 2.3 二级跳数索引（Data Skipping Indexes）：非主键列怎么加速？

如果表按 `ORDER BY (service, event_time)` 排好序了，但运维突然想查 **`WHERE trace_id = '9f8e7d6c'`** 或者 **`WHERE message LIKE '%NullPointer%'`**——`primary.idx` 完全派不上用场，难道只能全表扫吗？

ClickHouse 提供了轻量的 **跳数索引（Data Skipping Index）**：它不是 B+ 树那种指向精确行号的指针，而是**每打包连续的 `GRANULARITY N` 个颗粒（例如 `4 × 8192 = 32,768` 行），额外记一小份“摘要档案”**！查的时候先看摘要，**如果摘要敢打包票“这 3 万行里绝对不可能有 `9f8e7d6c`”，就直接整块跳过！**

| 跳数索引类型 | 摘要里存了什么？ | 擅长加速的查询 | 适用基数/特点 |
| :--- | :--- | :--- | :--- |
| **`minmax`** | 这 `N` 个颗粒里该列的 **`[最小值, 最大值]`** | 范围查（`latency_ms > 5000`） | 极轻量！适合数值/时间与主键有点局部相关性的列 |
| **`set(max_rows)`** | 如果这段里不重复值 `≤ max_rows` 个，全存下来；否则放弃过滤 | 等值查 `error_code = 'E502'` | 低~中基数列极稳（每块内种类少） |
| **`bloom_filter(fp)`** | 一个紧凑的**布隆过滤器位图**（如误判率 `0.01`） | 高基数等值查 **`trace_id = 'xxx'`**、`user_id IN (...)` | **“说没有就一定没有，说有大概率有！”** 空间极小 |
| **`ngrambf_v1(n, size, hash, seed)`** / **`tokenbf_v1`** | 把长字符串切 `n-gram` 或分词后放进布隆过滤器 | 日志模糊搜 **`message LIKE '%timeout%'`** | 帮 ClickHouse 具备一定的文本加速能力（仍弱于 ES 全文） |

```sql
ALTER TABLE app_logs
  ADD INDEX idx_trace trace_id TYPE bloom_filter(0.01) GRANULARITY 4,
  ADD INDEX idx_latency latency_ms TYPE minmax GRANULARITY 4;
-- 注：对历史已有 Part 生效需要显式物化索引：
-- ALTER TABLE app_logs MATERIALIZE INDEX idx_trace;
```

<DiagramSlot
  id="ch-mt-04-query-pruning-flow"
  title="一条查询的四层漏斗裁剪：分区裁剪 → 稀疏主键二分 → 跳数索引 → 精准解压"
  type="查找追踪图"
  goal="串联分区、稀疏索引、跳数索引和 .mrk 标记文件的协作全流程，让读者一眼看清 1000 亿行如何剩几万行"
>

- **整体布局**：自上而下的漏斗形管道，左侧标出数据量从 `1000 亿行` 逐级锐减到 `~2.4 万行（3 个颗粒）`。
- **核心元素与标注**：
  - 第 1 层：`minmax_<partition>.idx` 分区裁剪（查昨天 → 扔掉 359 个无关日分区，只剩 1 个）。
  - 第 2 层：内存 **`primary.idx` 二分查找**（查 `service='pay'` → 从 1 万个颗粒精准缩到 20 个候选颗粒！）。
  - 第 3 层：**跳数索引 `bloom_filter` / `minmax`**（查 `trace_id='9f8e...'` → 20 个颗粒按 `GRANULARITY 4` 再筛掉 17 个，只剩 **3 个颗粒**！）。
  - 第 4 层：**`*.mrk2` 双偏移量 → `*.bin` 局部解压** → 向量化过滤返回精确命中的 12 行日志！
- **关键流向与高亮**：用红色叉号划掉每一层“零 I/O 直接跳过”的大块，绿色突出“真正进 CPU 解压的不足 0.001%”。

</DiagramSlot>

<DiagramSlot
  id="ch-mt-05-skip-index-types"
  title="二级跳数索引三大主力原理：minmax / set / bloom_filter（GRANULARITY = 4）"
  type="数据结构对比图"
  goal="讲清跳数索引与 MySQL 二级 B+ 树索引的本质差异——它只负责“整块快速否决”，绝不存单行指针"
>

- **整体布局**：画一个大块覆盖连续 4 个颗粒（Granule 0~3，共 `32,768` 行），下面横向并排 3 张摘要卡片。
- **核心元素与标注**：
  - 卡片 1 **`minmax`**：记录 `min: 12ms, max: 480ms`，查询 `latency > 5000` → 480 < 5000，**整块秒跳！**
  - 卡片 2 **`set(100)`**：记录 `{200, 404, 500}`，查询 `http_code = 502` → 不在集合里，**整块秒跳！**
  - 卡片 3 **`bloom_filter(0.01)`**：画出哈希函数映射到位图 `[0, 1, 0, 1, ...]`，查询 `trace_id='xyz'` 时某一位是 `0` → **100% 确定没有，整块秒跳！**（旁注“若全为 1，则可能假阳性，仍需解压核实”）。
- **关键流向与高亮**：底部醒目提示：“**注意：若某个值在所有块里几乎都随机出现（如查 `status=200` 占比 99%），跳数索引一块也跳不掉，反而白占空间拖慢写！**”。

</DiagramSlot>

## 3. MergeTree 引擎家族与“写入即预聚合”的物化视图

纯 `MergeTree` 只能老老实实追加明细。为了应付生产里的 **去重、累加、UV 预聚合、主备高可用**，ClickHouse 设计了一整套家族兄弟（注意：所有去重和合并动作都发生在 **后台异步 Merge** 期间！）：

| 引擎名称 | 后台 Merge 时多干了什么活？ | 核心注意点 / 常见坑 | 典型应用场景 |
| :--- | :--- | :--- | :--- |
| **`MergeTree`** | 纯粹按 `ORDER BY` 合并排序，不做任何去重累加 | 最基础、最快、最省心 | 原始日志、埋点流水（天然无需改删） |
| **`ReplacingMergeTree(ver, is_deleted)`** | 对 `ORDER BY` 键相同的行做**去重**，只保留 `ver` 版本最大的一行（新版还支持 `is_deleted` 软删除列） | **⚠️ 绝不保证实时去重！** 仅后台 Merge 同分区时触发（下一篇头号深坑！） | 同步 MySQL 变更明细（CDC）、订单状态快照 |
| **`SummingMergeTree(cols)`** | 对 `ORDER BY` 键相同的行，自动把指定数值列**相加求和** | 仅适合可累加指标（`SUM` / `COUNT`），算不了 `UV` 去重！ | 广告曝光/点击计数、PV/金额按小时汇总表 |
| **`AggregatingMergeTree`** | 存**聚合函数的中间二进制状态**（如 `uniqState` 的 HyperLogLog 状态、`avgState` 的 `(sum, count)`） | 查询时必须配对使用 `-Merge` 后缀函数（如 **`uniqMerge`**）！ | **UV 独立访客、中位数/P99 分位、多维预聚合 Cubes** |
| **`CollapsingMergeTree(sign)` / `VersionedCollapsingMergeTree`** | 用 `sign = +1` 插入、`sign = -1` 抵消旧行来模拟修改/删除 | 写入乱序或跨分区容易配对失败，现代已多被 `ReplacingMergeTree` + `is_deleted` 替代 | 早期状态流变更折算 |
| **`Replicated*MergeTree`** | 给上述任意引擎加上 **多副本同步**，靠 **ZooKeeper / ClickHouse Keeper** 协调元数据与日志复制 | 生产环境**必用 `Replicated` 系列！** 单机无副本坏一块盘就全没 | 所有严肃线上生产表 |

### 3.1 颠覆认知：ClickHouse 的 **物化视图（Materialized View）** 是一个实时触发器！

很多从 MySQL / PostgreSQL / Oracle 转过来的工程师，以为“物化视图 = 定时跑一条慢 SQL 刷新的一张静态结果快照表”。

**在 ClickHouse 里彻底不是这回事！**
**ClickHouse 的 Materialized View 本质是一个挂在源表上的 `AFTER INSERT` 实时流式触发器！**
- 源表 `raw_events` 每次新插进来一批 **10 万行 Block**；
- 物化视图**只拿刚插进来的这 10 万行**（绝不扫源表几十亿老数据！），立刻跑一遍预定义的 `SELECT ... GROUP BY` 算出中间结果，直接**顺手塞进目标表**（通常是 `SummingMergeTree` 或 `AggregatingMergeTree`）！
- **惊人红利**：就算源表明细攒了 **1000 亿行**，你查“每天各渠道的 PV 和 UV（HyperLogLog）”时直接查目标预聚合表（可能只有区区 **50 万行**），**永远都是 10 毫秒出图！**

来看一套生产可直接抄作业的 **`MergeTree` + `Materialized View` + `AggregatingMergeTree` 实时 PV/UV 预聚合代码**：

```sql
-- 1. 原始明细表（留着查细粒度明细，也可以设置 TTL 7 天过期省盘！）
CREATE TABLE raw_events
(
    event_time DateTime,
    channel    LowCardinality(String),
    user_id    UInt64
)
ENGINE = MergeTree()
PARTITION BY toYYYYMM(event_time)
ORDER BY (channel, event_time)
TTL event_time + INTERVAL 7 DAY;

-- 2. 目标预聚合表（永久保留！用 AggregateFunction 存 UV 的中间状态！）
CREATE TABLE agg_daily_stats
(
    stat_date Date,
    channel   LowCardinality(String),
    pv        SimpleAggregateFunction(sum, UInt64),
    uv_state  AggregateFunction(uniq, UInt64)
)
ENGINE = AggregatingMergeTree()
PARTITION BY toYYYYMM(stat_date)
ORDER BY (stat_date, channel);

-- 3. 物化视图（写入即触发！只算新写入的那一批 Block！）
CREATE MATERIALIZED VIEW mv_daily_stats TO agg_daily_stats AS
SELECT
    toDate(event_time) AS stat_date,
    channel,
    count()            AS pv,
    uniqState(user_id) AS uv_state
FROM raw_events
GROUP BY stat_date, channel;

-- 4. 毫秒级查询（注意！必须使用对应的 -Merge 函数把多块中间状态合起来！）
SELECT
    stat_date,
    channel,
    sum(pv)             AS total_pv,
    uniqMerge(uv_state) AS total_uv
FROM agg_daily_stats
WHERE stat_date >= today() - 30
GROUP BY stat_date, channel;
```

*(为什么不能直接存 `uniq(user_id)` 整数，非要费劲用 `uniqState` → `uniqMerge`？想想看！上午 `Batch 1` 有 `{用户A, 用户B}` → UV=2，下午 `Batch 2` 有 `{用户B, 用户C}` → UV=2；如果你把整数 `2 + 2` 傻傻相加得出 `4`，**就重复算了用户 B！** 而 `uniqState` 存的是 **HyperLogLog 集合指纹状态**，`uniqMerge` 把上午和下午的集合指纹融合去重，精准算出 UV = `3`！这就是可合并中间态的数学美感！)*

<DiagramSlot
  id="ch-mt-06-materialized-view-trigger"
  title="ClickHouse 物化视图真相：它不是定时快照，而是实时 INSERT 触发器！"
  type="实时流向架构图"
  goal="彻底破除传统数据库物化视图误区，并讲透 uniqState / uniqMerge 为何能解决跨批次 UV 去重难题"
>

- **整体布局**：左到右流转。左侧 `客户端 Bulk Insert (10 万行新 Block)`；中间分叉两路——下路落盘 `raw_events (明细表，TTL 7 天)`，上路同步流过 `Materialized View（内存中只算这 10 万行！）` → 写入 `agg_daily_stats (AggregatingMergeTree)`；右侧 `BI 大屏查询` 直接读小巧的目标聚合表。
- **核心元素与标注**：
  - 在 `MV` 方框上画一个闪电图标标注“**`AFTER INSERT TRIGGER`：绝不回扫 1000 亿历史明细！**”。
  - 在 `agg_daily_stats` 内画出两个批次的 `uv_state`（`Batch1 HLL{A, B}`、`Batch2 HLL{B, C}`），旁注“**若直接存整数 2+2=4 就错了！存 HLL 状态才能跨批精准去重！**”。
  - 右侧查询框高亮 `uniqMerge(uv_state) → UV = 3`（标注“耗时 `5ms`！”）。
- **关键流向与高亮**：底部小红牌提示：“**新手常见坑**：① 建 MV 之前的历史老数据**不会自动补算**，需手动 `INSERT SELECT` 回灌；② 源表挂 10 个重型 MV 会显著拖慢源表 `INSERT` 延迟！”。

</DiagramSlot>

## 4. 选型权衡（Trade-off）与生产实战视角

1. **稀疏索引 vs B+ 树 vs 倒排索引**：没有绝对王者，只有完美匹配——
   - **B+ 树（MySQL）**：精准定位到**某 1 行**，适合高并发点查与单行事务改删，代价是索引极大、随机写入慢；
   - **倒排索引（ES）**：定位“**哪些文档包含某个分词**”，适合全文模糊搜索与相关性打分，代价是存储大与高写入放大；
   - **稀疏索引（ClickHouse）**：只定位到**每 8192 行小颗粒**，索引极小可全常驻内存、顺序写快如闪电，天生配合列存与向量化扫块！
2. **`AggregatingMergeTree + MV` vs `Flink` 流式预聚合**：
   - 仅做**单表维度滚动汇总**（PV/UV/P99/错误率）→ 直接用 ClickHouse 原生物化视图！少维护一套 Flink 作业，简单稳如老狗；
   - 涉及**跨多表复杂流式 JOIN、多分钟迟到窗口 Watermark、复杂状态风控关联** → 上 **Kafka + Flink** 预先计算并打平成宽表再落入 ClickHouse！

## 5. 常见追问

> **第 1 问（Lv0 校招）**：ClickHouse 的 `MergeTree` 为什么叫这个名字？它跟 MySQL 的 InnoDB 在写入磁盘上有什么根本不同？
> **参考答法**：InnoDB 往一棵原地修改的 B+ 树里插行，可能触发页分裂和随机 I/O；`MergeTree` 走类似 LSM-Tree / Lucene Segment 的“**不可变追加 + 后台合并**”路线——每次批量写入直接排序生成一个独立只读的 **Data Part** 文件夹顺序落盘（所以写吞吐极高！），后台再异步把多个小 Part 归并排序 **`Merge`** 成大 Part，顺带完成去重或预聚合。

> **第 2 问（Lv1 校招）**：ClickHouse 一张 100 亿行的表，为什么主键索引能整个塞进内存里？查询时怎么一步步找到磁盘上的数据？
> **参考答法**：因为它采用 **稀疏索引（`primary.idx`）**，不像 B+ 树每行建指针，而是默认每 **`8192` 行（1 个 Granule）** 只取第 0 行排序键记一个路标，100 亿行算下来索引才 ~20MB，轻松常驻 RAM！查询走四步：先用分区键裁剪无关分区 → 内存二分查 `primary.idx` 锁住候选颗粒范围 →（若有）再用跳数索引整块否决 → 最后查 **`*.mrk` 标记文件**拿到**双偏移量**（压缩块在 `.bin` 里的位置 + 颗粒在解压块内的偏移），只读并解压那几个压缩块。

> **第 3 问（Lv2 社招）**：建 `MergeTree` 表时，`ORDER BY`、`PRIMARY KEY`、`PARTITION BY` 怎么配？如果有人建表写了 `PARTITION BY user_id`，会发生什么？
> **参考答法**：`ORDER BY` 是物理排序键，**`PRIMARY KEY` 在 CH 里不保证唯一**，默认等于 `ORDER BY` 或取其前缀以省内存；排序键遵循“低基数/等值高频过滤在前，时间截断到天/小时，总列数 3~5 列”。**`PARTITION BY` 是用来做生命周期（`TTL` / `DROP PARTITION`）管理的，绝不能用来按高基数维度分区！** 若写了 `PARTITION BY user_id`，一次批写会裂出几十万个碎片 Part 目录，瞬间引发 `Too many parts` 拒写、重启极慢乃至打爆 ZooKeeper 元数据！生产一般按月 `toYYYYMM` 或超大表按天 `toYYYYMMDD`。

> **第 4 问（Lv2 社招）**：什么是 ClickHouse 的跳数索引？它和 MySQL 的普通二级索引有什么区别？
> **参考答法**：当查询条件不是 `ORDER BY` 前缀列（如查 `trace_id`）时，可以加 **Skip Index**，支持 `minmax`、`set`、`bloom_filter` 和文本 `ngrambf_v1`。本质区别在于它**不指向单行记录**，而是按 `GRANULARITY N`（比如每 4 个颗粒共 32,768 行）算一个轻量摘要；查询时靠摘要“**整块快速否决**”绝不可能命中的块，若某块里数据随机均匀分布（如 `status=200` 占比极高），则完全跳过不了。

> **第 5 问（Lv3 架构实战）**：你们想做一张实时大屏看 100 亿条流水的每天各渠道 PV 和去重 UV，怎么用 ClickHouse 的物化视图实现？过程中最容易踩哪 3 个坑？
> **参考答法**：建一张带 `TTL 7天` 的原始 `MergeTree` 表 + 一张 **`AggregatingMergeTree`** 目标表（`uv` 列类型为 `AggregateFunction(uniq, UInt64)`）+ 一个挂在源表上的 **物化视图（`INSERT` 触发器，只算新插的 Block）**，写入时调用 `uniqState(user_id)` 存 HyperLogLog 中间态，查询时调用 **`uniqMerge`** 合并跨批次状态，永远毫秒级出图。三大必防坑：**第一**，建 MV 之前的历史数据不会自动回灌，要手动 `INSERT SELECT`；**第二**，源表不要挂太多重型 MV，否则会严重拖慢主表 `INSERT` 吞吐；**第三**，查 UV 时忘记 `-Merge` 或直接存 `uniq()` 整数相加会导致跨批次重复计数！

---

**下一篇预告**：懂了原理还不够，真正上生产后，ClickHouse 是一个 **“用对了封神，用错了分分钟炸库”** 的硬汉数据库！高频小批量 `INSERT` 触发 **`Too many parts` 拒写**、`ReplacingMergeTree` 查出重复鬼影、**`ALTER UPDATE` 写放大灾难**、以及 **右表全塞内存的 `JOIN` OOM**——请进入收官之作 [03 ClickHouse 生产五大红线事故与防炸库实战](/04-databases-nosql-analytics/clickhouse/03-production-pitfalls)！
