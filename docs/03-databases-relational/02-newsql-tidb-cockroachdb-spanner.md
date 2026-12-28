---
title: 分布式数据库 NewSQL：TiDB / CockroachDB / Spanner 真相
description: 从传统 MySQL 分库分表 5 大地狱痛点出发，拆解现代 NewSQL 的三大核心突破——计算存储彻底分离、Multi-Raft Region 自动分裂均衡、以及全球强一致时钟与事务（Google TrueTime / CockroachDB HLC / TiDB TSO + Percolator），并给出清醒的“何时不该上 NewSQL”选型红线。
---

# 分布式数据库 NewSQL：TiDB / CockroachDB / Spanner 真相

> **阅读梯度**：`Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [01 LSM-Tree 与 RocksDB](/03-databases-relational/01-lsm-tree-sstable-and-rocksdb)、[05 分库分表](/03-databases-relational/mysql/07-logs-ha-and-sharding)、[CAP/Raft 与 etcd](/06-rpc-distributed/06-cap-raft-and-etcd) 与 [分布式事务全景](/06-rpc-distributed/07-distributed-transactions)
> **核心内容**：
> - 为什么老一辈“**MySQL 分库分表**”被称为运维和业务的五大噩梦，而现代 **NewSQL** 到底凭哪三大核心突破宣称“像用单机 MySQL/PG 一样无限横向扩容”？
> - 关系表在底层怎么被编码成有序 KV，**`Multi-Raft` + `Region`（如 `96MB`）** 怎么实现自动切分、热点迁移与跨可用区高可用？
> - 全球分布式事务最硬核的灵魂：**为什么物理时钟 `NTP` 会骗人？** `Google Spanner TrueTime`（原子钟 + GPS 等提交等待）、`CockroachDB HLC`（混合逻辑时钟 + 读重启）和 `TiDB TSO + Percolator`（中心授时 + 两阶段提交）分别怎么破局？
> - **`TiDB` vs `CockroachDB` vs `Spanner` vs `OceanBase`** 全景对比，以及 **进阶实战必须守住的清醒底线：什么时候千万别盲目上 NewSQL？**

## 0. 传统“分库分表”把好端端的业务折磨成了什么样？

你的电商公司起飞了，订单表从 500 万行一路涨到 **5 亿行、磁盘塞满 4TB**，一台顶级物理机 MySQL 彻底扛不住了。按照十年前的标准套路，你只能咬牙引入 ShardingSphere 等中间件搞**手工分库分表**：按 `user_id % 8` 劈成 8 个库、64 张表！

上线的那一刻，你的**五大噩梦**正式开演：

1. **跨分片查询写到吐血**：买家查“我的历史订单”带了 `user_id` 还好；可运营要按 `order_time`、`merchant_id`、`city` 做 `JOIN`、`GROUP BY`、排序分页时，中间件得把请求扇出给全部 64 张表，再在内存里归并排序——内存直接 OOM！往往被迫再维护一套“异构买家库 + 卖家库”或 ES/数仓双写。
2. **跨分片事务撕裂一致性**：用户下单扣库存（在分片 A）+ 记积分（在分片 B）+ 改订单（在分片 C），单机 `BEGIN ... COMMIT` 瞬间失效，逼着业务代码去啃 XA / TCC / 本地消息表 / Saga（见 [分布式事务](/06-rpc-distributed/07-distributed-transactions)）。
3. **二次扩容重平衡是场灾难**：两年后 8 个分片又满了，想扩成 16 个分片？`% 8` 变成 `% 16` 会导致**几乎一半历史数据搬家！** 你得写双写脚本、跑离线校验、抓 Binlog 追平增量、挑凌晨三点停写切流，每一步都走钢丝。
4. **“吵闹邻居”与数据倾斜**：大网红店铺自己就吃光了分片 3 的 90% 磁盘和 CPU，而另外 7 个分片闲得长草，你却不能把网红单独搬出去。
5. **运维与 DDL 爆炸**：几十上百个 MySQL 实例，加一个索引得向 64 张表并发发 DDL、备份快照根本不在同一个一致时间点上！

当年 NoSQL（MongoDB / Cassandra）试图解决扩容痛点，但早年牺牲了复杂 SQL 和严格跨行 ACID 事务。于是数据库界提出了终极梦想——**`NewSQL`**：**我要传统关系库的 SQL 表达力 + 严格 ACID 强一致事务 + NoSQL 的一键水平弹性扩容！**

<DiagramSlot
  id="db-newsql-01-sharding-pain-vs-newsql"
  title="左右对比：传统分库分表的手工胶水噩梦 vs NewSQL“逻辑单库、物理分布式”"
  type="左右架构对比图"
  goal="一秒建立 NewSQL 的存在意义：把分片、重平衡、分布式事务从业务代码里彻底收归数据库内核"
>

- **整体布局**：左栏 `传统 MySQL 分库分表（应用背锅）`，右栏 `现代 NewSQL（内核全包）`。
- **核心元素与标注**：
  - 左栏：业务 App 下方拖着沉重的 `Sharding 中间件 + 跨库事务代码 + 人工迁移脚本` → 连向 8 个孤立 MySQL 主从分片（画红色痛点徽章：`跨片 JOIN 崩`、`事务裂`、`%8→%16 重扩容惨案`、`热点倾斜`、`DDL 爆炸`）。
  - 右栏：业务 App 只连一条普通 MySQL/PG 驱动协议（无感知！）→ 面对一个发光的逻辑大框 **`"一台无限大的单机数据库"`**，框内隐式自动完成 `自动切分 96MB 分片`、`热点自动迁移`、`全局强一致 ACID 事务`、`跨节点并行 SQL 执行`。
- **关键流向与高亮**：底部醒目提示——“代价不是没有：**每一次写操作多出的网络 RTT、Raft 共识与全球时钟开销**，将在第 4 节冷静算总账！”

</DiagramSlot>

## 1. 第一步直觉方案与它的致命缺陷：简单把单机 MySQL 拆多台为啥不行？

你可能会想：“那我直接把 MySQL 的存储和 SQL 拆开，底层用一台大 Raft 集群存数据，不就既高可用又能扩容了吗？”

试一下就知道立刻撞墙：
- **单 Raft 组的天花板**：一个 Raft Group 只有 **1 个 Leader**，所有读写全压在 Leader 一台机器的 CPU 和磁盘上——这只是“高可用主从”，压根没有**水平扩容**！
- **多台服务器时钟各走各的**：北京机房服务器以为现在是 `12:00:00.010`，上海机房慢了 50ms 以为是 `11:59:59.960`。张三在北京刚提交事务把账户改成 0，立刻打电话告诉上海的李四；李四查账时因为上海时钟落后，**居然还能看到“刚才那笔钱还没花掉”的幽灵旧数据！**

现代 NewSQL（以 Google **Spanner** 论文为开山鼻祖，开源双子星 **TiDB**、**CockroachDB** 及国产 **OceanBase** 为代表）靠**三大核心架构突破**，把这两座大山同时踩平。

## 2. 现代核心原理深度解剖

### 2.1 突破一：计算与存储彻底分离（以 `TiDB` 全景架构为样本）

看看今天最受欢迎的开源 NewSQL —— **TiDB** 是怎么把“一台数据库”拆成四个各司其职的兵种的：

1. **`TiDB Server`（无状态 SQL 计算层）**：只干解析 SQL、优化执行计划、拼装结果集、兼容 MySQL 协议的活，**不存一字节业务数据！** CPU 不够用了？在负载均衡后面 30 秒再拉起 5 台 TiDB Pod，线性暴涨计算能力！
2. **`TiKV`（分布式事务型 KV 存储层）**：真正扛数据和磁盘的地方。每台 TiKV 节点底层嵌入的正是我们上一篇刚拆透的 **`RocksDB`（LSM-Tree）**，并在上面叠加 **`Multi-Raft`** 实现跨机器多副本强一致复制！每个 TiKV 还内置 **`Coprocessor`（计算下推协处理器）**，能直接在存储节点本地完成 `WHERE` 过滤与部分 `SUM/COUNT` 聚合，只把精简结果回传给 `TiDB Server`，大幅减少跨节点网络带宽消耗。
3. **`PD`（Placement Driver，集群大脑与调度中心）**：通常 3 或 5 节点高可用部署（内置 **`etcd`** 保证自身元数据强一致）。只干三件极关键的大事：
   - 记住“哪段数据落在哪些 TiKV 节点上”；
   - 盯着全局流量热度和磁盘水位，自动下令**分裂和搬运数据分片**；
   - **充当 `TSO`（Timestamp Oracle）全局单调递增时间戳发号器**，撑起全集群 MVCC 快照读和分布式事务！
4. **`TiFlash`（可选，列存 HTAP 加速引擎）**：通过 Raft **`Learner` 角色**实时异步复制 TiKV 数据并自动转成**列式存储**！这样你的运营大报表分析（OLAP）直接路由给 TiFlash，既做到 **T+0 实时分析**，又**丝毫不拖垮线上 TiKV 的下单交易（OLTP）**！

<DiagramSlot
  id="db-newsql-02-tidb-disaggregated-arch"
  title="TiDB 计算存储分离全景架构图：无状态 SQL 层 + PD 调度授时大脑 + TiKV/TiFlash"
  type="三层分布式架构拓扑图"
  goal="一口气看懂计算节点、存储节点、PD/TSO 控制面与 HTAP 列存 Learner 怎么解耦协作、独立弹性伸缩"
>

- **整体布局**：顶部为业务应用（兼容 MySQL 驱动），中层为横排 `TiDB Server × N`（无状态计算层），右侧悬浮 `PD 集群（etcd + 调度器 + TSO）`，底部左大半区为 `TiKV 集群（行存 RocksDB + Multi-Raft）`，右下角为 `TiFlash 集群（列存 HTAP）`。
- **核心元素与标注**：
  - `App` → `LB / VIP` → 任意一台无状态 `TiDB Server`（标绿字：“随时按 CPU 扩缩容，挂一台零丢数据！”）。
  - `TiDB Server` ↔ `PD`（细虚线：`① 拿 TSO 全局时间戳`、`② 查 Region 路由缓存`）。
  - `TiDB Server` ↔ `TiKV`（粗蓝实线：`gRPC 并发读写 / Coprocessor 计算下推（把 WHERE 过滤推到存储节点原地做！）`）。
  - `TiKV` → `TiFlash`（橙色单向异步线：`Raft Learner 日志实时同步，行转列，OLAP 不扰 OLTP！`）。
- **关键流向与高亮**：标注一句亮点——**`Coprocessor 计算下推`**：类似 Spark 的谓词下推，TiDB 绝不会把 1 亿行全拉回 SQL 层过滤，而是让每台 TiKV 先在自己本地筛完聚合完再吐回几百字节结果！

</DiagramSlot>

### 2.2 突破二：表行映射有序 KV + `Multi-Raft Region` 自动分裂迁移

SQL 表的二维结构，怎么塞进 TiKV 底层一维有序的 RocksDB KV 引擎里？规则极其干净：

- **表数据行编码**：`Key = t{tableID}_r{rowID}` → `Value = 该行所有列编码后的字节`；
- **二级索引编码**：`Key = t{tableID}_i{indexID}_{索引列值}_{rowID}` → `Value = 空（或主键）`；

注意看这个精妙结果：**同一张表的所有行、同一索引的相邻值，在全局字典序里天然紧挨在一起！** 这让范围扫描（`BETWEEN` / `ORDER BY`）飞快。

接下来就是 **`Multi-Raft`** 魔法登场：
- TiKV 不再用“1 个大 Raft 组”管全库，而是把这根无限长的一维有序 Key 空间，按默认约 **`96MB`**（CockroachDB 默认 **`512MB`**，Spanner 动态按大小/负载 split）切成成千上万个连续小切片，叫做 **`Region`（TiKV）/ `Range`（CockroachDB）**！
- **每一个 `Region` 都是一个独立的 Raft 复制组**，通常有 **3 个（或 5 个）副本**，打散放在不同物理机、甚至不同可用区（AZ）！
- **自动水平扩容与热点治愈**：
  1. 当某个 Region 写涨到 `144MB`（超出阈值），自动**一劈为二（Split）** 变成两个 Region；
  2. `PD` 定期巡检各节点心跳，发现“Node A 上挤了 80 个写 Leader，Node D 刚扩容加进来只有 0 个！”——PD 立刻下发调度指令 **`AddPeer` → 同步快照追日志 → `TransferLeader` → `RemovePeer`**，在线平滑把一批 Region 和 Leader 搬去 Node D！
  3. **全过程业务零停机、应用一行代码都不用改！** 这彻底终结了手工分库分表里 `%8 → %16` 的惨绝人寰迁移噩梦。

<DiagramSlot
  id="db-newsql-03-kv-encoding-multiraft"
  title="关系表映射一维有序 KV 与 Multi-Raft Region（96MB）自动分裂迁移图"
  type="数据结构映射与多节点复制拓扑图"
  goal="直观打通“SQL 表行如何变成 RocksDB 键值对”，以及 Multi-Raft 怎么打破单 Leader 瓶颈实现无限扩展"
>

- **整体布局**：左区画“SQL 二维表 → 有序 KV 切片”，右区画“跨 3 个可用区（AZ1/AZ2/AZ3）的 4 台 TiKV 节点与 Region 副本调度”。
- **核心元素与标注**：
  - 左区：小表格 `orders (id=101, 102...)` → 向下映射为连续 Key 轨道 `[t10_r001 .. t10_r500 | Region 1: 96MB]` | `[t10_r501 .. t10_r999 | Region 2: 96MB]` | `[t10_i1_2026.. | Region 3]`（橙色闪电标出“Region 2 涨满分裂为 2a + 2b！”）。
  - 右区：4 台节点分别用不同颜色圆牌标出 **`R1-L`(Leader)**、`R1-F`(Follower)、`R2-L`、`R3-L` 等——每个 Region 的 3 个副本严格分散在不同 AZ，且 **Leader 均匀打散在所有机器上！**
  - 右下方虚线箭头从过热的 `TiKV-1` 指向新加入空闲的 `TiKV-4`，标出三步平滑迁移：**`① AddPeer 拉快照` → `② TransferLeader 切主` → `③ RemovePeer 删旧副本`**。
- **关键流向与高亮**：醒目强调——**单台 TiKV 机器上可能同时运行着上万个不同 Region 的 Raft 状态机**，因此生产上都会做 Raft 合并优化（`Heartbeat` 批处理 / `Joint Consensus` 联合共识，即扩缩容改成员列表时让新旧成员集合先同时达成多数派再完成切换，防止配置切换瞬间脑裂），避免心跳风暴！

</DiagramSlot>

### 2.3 突破三：全球强一致的灵魂——三大时钟方案与分布式事务

数据切成了几万个散落在不同机器、甚至不同城市的 Region。现在你发起一个跨 Region 转账事务：`A 扣 100（在 Region 1）+ B 加 100（在 Region 2）`。

要想同时做到 **“外部一致性 / 严格可串行化（External Consistency）”**——即如果事务 T1 已经向客户端返回 `COMMIT OK`，之后全球任何地方发起的事务 T2 **绝对必须看到 T1 的修改，哪怕 T1 在纽约、T2 在东京**——最大的大魔王就是：**时钟漂移（Clock Skew）！**

普通机房用的 **`NTP` 协议**同步服务器时间，受网络抖动影响误差轻松高达 **`数十毫秒甚至几百毫秒`**，甚至偶尔还会倒退回跳！这直接摧毁事务时间戳的因果顺序。当代 NewSQL 分化出了**三条极其经典的技术路线**：

#### 路线 1：Google `Spanner` —— `TrueTime`（硬核“钞能力”：原子钟 + GPS + Commit Wait）
- **硬件绝活**：Google 在全球每个数据中心直接机房架设 **GPS 接收器 + 铷原子钟**（两种故障模式完全独立！），把全球所有服务器物理时钟的最大误差 `epsilon (ε)` 死死压在 **`7ms` 以内（通常约 `1~3ms`）**。
- **`TT.now()` 不给你一个“假装精确的时间点”，而是老实返回一个“不确定时间区间 `[earliest, latest]`”**！真正精确的宇宙物理时间必定落在这个区间内。
- **神级动作 —— `Commit Wait`（提交等待！）**：
  1. 当事务 T1 准备提交时，它挑 `s = TT.now().latest` 作为自己的提交时间戳；
  2. **在向客户端返回“提交成功”并释放锁之前，Coordinator 强行 `sleep` 原地傻等！一直等到 `TT.after(s)` 为真（即真实宇宙时间肯定已经彻底跨过了 `s`，平均最多等约 `2ε` 毫秒）**；
  3. 只有这时才敢对外宣布“OK”！于是之后全球任何角落开始的 T2 拿到的新 `TT.now().latest` **数学上 100% 严格大于 `s`！**
- *代价*：需要昂贵专属物理硬件（云外开源界复制不了）；每次写提交硬吃一段 **`~7~14ms`** 的 Commit Wait 延迟地板！

#### 路线 2：`CockroachDB` —— `HLC`（混合逻辑时钟：不用原子钟，纯软件破局！）
- **哲学**：我们买不起全球原子钟，只在普通 AWS/IDC 机器上跑 NTP（允许误差最大 `max_offset`，比如 **`250ms ~ 500ms`**，超过直接自杀退群防脑裂！）。
- **`HLC = (物理时钟 pt, 逻辑计数器 l)`**：节点之间每次发 RPC 消息都顺带捎带自己的 HLC，收方把本地 `pt` 拨快到 `max(本地, 远端)` 并递增 `l`——保证有因果通信链路的事件严格保序。
- **没有原子钟，写不愿硬等 `500ms` 怎么办？改用 `Read Restart`（不确定窗口读重启）！**
  - 写提交**不傻等**，直接落盘；
  - 当事务读到一个值的时间戳恰好落在我自己的不确定区间 **`(read_ts, read_ts + max_offset]`** 里时——“完了，我分不清这笔写入到底是发生在过去还是未来！” → **立刻抬高自己的 `read_ts` 重启重试本次读事务！**（并且 CockroachDB 靠 `Parallel Commits` 优化——在写事务意向记录的同时并行检查各分片是否就绪，省去一轮等待提交确认的跨洋网络往返——把跨洋写 RTT 几乎砍半！）
- *代价*：极高跨区域并发冲突时可能出现读重启抖动，且高度依赖 NTP 运维（不能关、误差超 `max_offset` 节点会主动 panic 保护一致性！）。

#### 路线 3：`TiDB` —— `TSO`（中心授时）+ `Percolator`（经典 2PC 分布式事务）
- **哲学**：只要主要集群部署在同一地域（同城多 AZ，RTT `< 1ms`），根本没必要费劲对表全球物理时钟！**直接让 `PD Leader` 一台中心大脑独揽发号权！**
- **`TSO` 混合时间戳结构（64 位整数）**：高 `46` 位是物理毫秒时间戳 + 低 `18` 位是逻辑递增序号（`2^18 = 262,144`）——意味着**单个 PD 节点每毫秒就能发 `26 万` 个全局严格单调递增的时间戳！** TiDB SQL 层每次还会批量申请一批（Pipeline 缓冲）摊平 RTT 开销。
- *跨洋痛点*：如果集群横跨中美欧，东京的写请求每次去北京 PD 拿 TSO 光往返就要 `80ms+`！（TiDB 后续引入 `Local TSO`——让同地域节点优先从本机房本地协调者拿局部有序时间戳，仅真正跨地域事务才回中心拿全局 TSO——给多区部署减负，但全局强一致事务依然受物理光速约束。）

<DiagramSlot
  id="db-newsql-04-truetime-vs-hlc-vs-tso"
  title="全球强一致三大时钟模型对比：Spanner TrueTime、CockroachDB HLC 与 TiDB TSO"
  type="三栏横向时间轴对比图"
  goal="一口气打通“没有完美物理时钟怎么保证事务因果不乱序”这一分布式数据库最硬核难题"
>

- **整体布局**：画布横向三栏（或上下三条独立横道），从上到下依次为 `Spanner TrueTime`、`CockroachDB HLC`、`TiDB TSO`。
- **核心元素与标注**：
  - 道 1 **`TrueTime`**：画出 GPS + 原子钟图标 → 时间轴上一段短误差区间 `[earliest, latest]`（宽度 `2ε < 7ms`）→ 事务选定 `s = latest` 后画一段红色小等待块 **`Commit Wait (sleep 直到 TT.after(s))`** → 绿勾“全球绝对因果保序！”。
  - 道 2 **`HLC`**：画出普通 NTP 时钟图标 → 数值 `(pt, logical)` → 时间轴上一段较宽的不确定区间 `[read_ts, read_ts + 500ms]`；落入此区间的值画橙色回旋箭头 **`Read Restart（抬高读时间戳重试！）`** → 写路径免等待！
  - 道 3 **`TSO`**：画出中心 `PD Leader` 发号机图标 → 64 位整数位图 **`[46-bit 物理毫秒 | 18-bit 逻辑计数]`** → 所有 `TiDB Server` 均向它批量拿号；标出优势“同机房 `<1ms` 极简无漂移”，红字警告“跨洲高 RTT 成为天然延迟瓶颈”。
- **关键流向与高亮**：底部附一句大白话总结：“Spanner 用**物理钱砸硬件 + 写等几毫秒**；CRDB 用**软件容忍不确定 + 冲突时读重试**；TiDB 用**中心独裁发号换极致同城简单**。”

</DiagramSlot>

#### 动手走一遍：`TiDB Percolator` 两阶段提交（2PC）怎么做到“要么全成、要么全回滚”？

假设事务 T 把账户 A（`-100`，落 Region 1）和账户 B（`+100`，落 Region 2）放在一起改：

1. **拿 `start_ts`**：从 PD TSO 拿到本次读快照时间 `start_ts = 100`。读写都在 `TiDB Server` 内存缓存里暂存，不提前动 TiKV！
2. **第一阶段 `Prewrite`（预写 + 挑主锁！）**：
   - 从本次涉及的所有修改键里，**任选 1 个键当 `Primary Key`（主锁，比如 `A`）**，其余全叫 `Secondary Keys`（副锁，比如 `B`）。
   - 向 Region 1 和 Region 2 并发发起 Prewrite：检查 `commit_ts > start_ts` 有没有别人先提交冲突？有没有别的未清理锁？
   - 通过则分别在 TiKV 的 `default` CF 写入真实新数据，在 `lock` CF 写入锁记录（**`Secondary B` 的锁里清晰记着“我的主锁老大是 `A`！”**）。
   - *只要任意一个 Prewrite 失败（比如冲突），直接全部回滚！*
3. **拿 `commit_ts`**：全部 Prewrite 成功后，向 PD 拿 `commit_ts = 105`。
4. **第二阶段 `Commit Primary`（定生死唯一原子点！）**：
   - **只向 `Primary A` 所在 Region 发 Commit 请求**——在 TiKV 事务里把 `A` 的锁删掉、并在 `write` CF 写入一条 `105 -> start_ts=100` 的提交记录！
   - **这一瞬间就是宇宙唯一的“不归点（Point of No Return）”！**
     - 如果 **`A` 提交成功**：哪怕下一毫秒 TiDB Server 炸机、`Secondary B` 的 Commit 请求压根没发出去，整个事务**已经 100% 永远算成功**！未来任何别的事务撞见 `B` 上的残留锁，只需顺着线索去问老大 `A`：“咱老大提交了吗？”看到 `A` 已在 `write` CF 提交，就**替它把 `B` 也顺手提交掉（Roll Forward）**！
     - 如果 **`A` 还没提交就炸了**：未来撞见 `B` 残留锁的人去问 `A`，发现 `A` 没提交 → **直接把 `A` 和 `B` 全部清理回滚（Roll Back）**！
5. **异步 `Commit Secondaries`**：主锁提交成功**立刻就能给客户端返回 `COMMIT OK`**，同时后台异步去清理副锁 `B` 并落提交标记！

*(社招加分细节：早年 TiDB 只支持**乐观事务**——Prewrite 时才发现冲突就整个事务打回重来，热点抢购一行库存直接疯狂报错重试！从 `TiDB 3.0+` 起默认改为**悲观事务**——执行 `UPDATE` 时先拿 `ForUpdateTS`（悲观加锁时用来校验最新提交版本的时间戳，防止基于过时快照加锁造成写偏斜）提前把锁抢到手，稳稳排队不浪费整轮白算；同时现代版本还引入了 **`Async Commit`（在 Prewrite 阶段把参与键互写指向依赖后立即先返回客户端成功、后台异步落提交标记）与 `1PC`（单 Region 小事务直接在 1 轮网络往返内同时完成预写与提交）**，硬生生把事务提交 RTT 砍掉了一半！)*

<DiagramSlot
  id="db-newsql-05-percolator-2pc-flow"
  title="TiDB Percolator 分布式事务 2PC 时序图：Primary 锁定生死与 Async/崩溃自愈"
  type="多参与者纵向时序图"
  goal="彻底看懂去中心化无常驻协调者下的 2PC 怎么靠 Primary 锁实现原子提交与零卡死故障恢复"
>

- **整体布局**：4 条竖向泳道：`TiDB Server`、`PD (TSO)`、`TiKV Region 1 (Primary: A)`、`TiKV Region 2 (Secondary: B)`。
- **核心元素与标注**：
  - ① `TiDB` → `PD` 拿 `start_ts = 100`；业务缓存修改 `A-100, B+100`。
  - ② **Phase 1 `Prewrite`**：并发发给 `Region 1`（写 `default` 数据 + `Primary Lock`）和 `Region 2`（写 `default` 数据 + `Secondary Lock` 指针 `primary=A`）。
  - ③ `TiDB` → `PD` 拿 `commit_ts = 105`。
  - ④ **Phase 2 唯一原子点 `Commit Primary`**：`TiDB` → `Region 1`（删锁 + 写 `write CF: commit=105`），画一颗醒目金星 **`★ 生死分界线：此处落盘即永久成功！`**，随后立刻向客户端返回 **`OK`**！
  - ⑤ **异步收尾**：`TiDB` 后台发 `Commit Secondary` 给 `Region 2`；右侧虚线小框画“万一 `TiDB` 在④后当机 → 后续读写撞见 `B` 残留锁 → 反查 `A` 状态：已提交则前滚 `B`，未提交则双双回滚！”
- **关键流向与高亮**：旁注 RocksDB 三列族分工（`default CF` 存真实大值、`lock CF` 存锁、`write CF` 存 MVCC 提交版本指针），完美联动上一篇 LSM-Tree 知识！

</DiagramSlot>

### 2.4 四大代表玩家终极横向对比

| 维度 | **`TiDB`（PingCAP）** | **`CockroachDB`（Cockroach Labs）** | **`Google Cloud Spanner`** | **`OceanBase`（蚂蚁/开源）** |
| :--- | :--- | :--- | :--- | :--- |
| **SQL 协议兼容** | **MySQL 5.7/8.0** 高度兼容 | **PostgreSQL** 线协议高度兼容 | 标准 SQL + PG 方言接口 | **MySQL / Oracle** 双兼容模式 |
| **底层存储引擎** | TiKV（**RocksDB** + Multi-Raft） | **Pebble**（Go 重写 RocksDB）+ Raft | Colossus 分布式文件系统 + Paxos | 自研 LSM-Tree 变体 + **Multi-Paxos** |
| **时钟与一致模型** | **PD `TSO`** 中心授时 + Percolator | **`HLC`** 混合逻辑时钟 + 读重启 | **`TrueTime`（GPS+原子钟）** + Commit Wait | **GTS** 全局时间戳服务 + 2PC |
| **计算存储分离** | 彻底分离（TiDB / TiKV / TiFlash） | 对等一体（每节点既算 SQL 又存 Range） | 计算与底层存储 Colossus 分离 | 经典一体部署（OBServer 兼管 SQL 与存储） |
| **HTAP 实时分析** | **极强（原生 `TiFlash` 列存）** | 偏弱（聚焦 OLTP / 多活） | 较强（Spanner Columnar Engine） | **较强（行列混存/列存副本）** |
| **跨洲多活地理部署** | 偏同城多 AZ（跨洲受制 TSO RTT） | **极强（Survivability / 地域表级绑定）** | **全球天花板**（硬件级跨洲强一致） | 同城三中心 / 两地三中心极强（金融标配） |
| **部署门槛** | 开源 Apache 2.0，云/私有皆可 | BSL（部分源码限制），云/私有 | 仅 GCP 全托管（贵但极其省心） | 开源社区版 + 商业版，国内金融生态厚 |

## 3. 生产环境高频踩坑与排障实战

### 踩坑 1：单调自增主键打爆“最后一个 Region”（写热点血案！）

在 MySQL 里，人人都爱 `BIGINT AUTO_INCREMENT`。搬上 TiDB / CockroachDB 后，秒变**全集群性能崩塌元凶**！

为什么？因为自增 ID `10001, 10002, 10003...` **在字典序上永远严格递增，100% 全落在排在最末尾的“那唯一一个 Region”里！** 哪怕你斥巨资买了 50 台 TiKV 机器组成豪华集群，**49 台机器都在喝茶看戏，1 台机器 CPU 和磁盘直接原地烧爆！**（同样受害的还有按当前时间递增的 `created_at` 二级索引！）

<DiagramSlot
  id="db-newsql-06-hotspot-auto-random"
  title="写热点血案：单调自增主键打爆末尾单 Region vs AUTO_RANDOM 均匀打散对比"
  type="左右流量分布对比图"
  goal="让读者死死记住分布式有序 KV 数据库的头号建表铁律——绝不盲目用连续自增主键"
>

- **整体布局**：左栏 `错误建表：AUTO_INCREMENT`；右栏 `正确建表：AUTO_RANDOM / UUIDv4 / SHARD_ROW_ID_BITS`。
- **核心元素与标注**：
  - 左栏：10000 QPS 红色箭头如洪水般**全部扎进**排在最后的 `Region 99 (TiKV-4)`（红框冒烟 **`CPU 100% 热点爆炸！`**）；前面的 `TiKV-1/2/3` 全部标灰 `CPU 5% 闲置`。
  - 右栏：主键高位注入随机分片比特（如 **`AUTO_RANDOM`** 的 5 bit 分片前缀）或使用随机 UUIDv4；10000 QPS 绿色箭头被**极其均匀地散落进** `TiKV-1 (25%)`、`TiKV-2 (25%)`、`TiKV-3 (25%)`、`TiKV-4 (25%)`！
- **关键流向与高亮**：底部贴两条避坑小贴士：① `AUTO_RANDOM` 会让 ID 不连续且不再严格按插入时间递增（业务严禁依赖 ID 大小排序！）；② 实在需要按时间建二级索引又怕热点，可评估去掉无用索引或加哈希前缀分桶。

</DiagramSlot>

### 踩坑 2：一个大事务 / 批量 `DELETE` 把全集群拖进 OOM 与锁清理地狱

- 习惯了在 MySQL 里写 `DELETE FROM logs WHERE created_at < '2025-01-01'`（一把删 1000 万行）的同学，搬上 NewSQL 会当场炸服：因为分布式事务要把全部待提交 KV 和 Prewrite 锁先塞进 SQL 节点内存和 Raft 日志（默认单个事务大小通常受限，如 TiDB 默认 `txn-total-size-limit = 100MB`）！
- **防坑铁律**：大批量更新/删除必须**按主键小批次切分**（如每批 `500~2000` 行，或者用 TiDB 专用的 `BATCH ON` 非事务化批量 DML）；且务必限制并发，留足后台 RocksDB Compaction 呼吸空间！

### 踩坑 3：跨洋跨 Region 随便做“强一致多活写入”，光速直接给你上一课

- 光纤里光速约为 `20 万公里/秒`，上海到美西物理往返 **RTT 天生 ≥ `130ms`**（谁也没法突破爱因斯坦相对论！）。如果在跨洲集群上强行要求每次 `INSERT` 都走 3 副本 Raft Quorum + 跨洲拿 TSO + 2PC，一条最简单的注册 SQL 耗时轻松超过 **`400ms ~ 800ms`**！
- **正确做法**：严格区分“数据主权/单元化”（见 [异地多活单元化架构](/10-system-design/03-multi-region-and-multi-tenancy)）——让大多数用户读写**本地域 Leader**，只有真正跨区全局强一致资产（如全球账本/元数据）才付跨洲延迟代价。

### 踩坑 4：盲信“兼容 MySQL 协议”，忘了它底层延迟模型完全不同

- 在单机 MySQL 上，一次事务里跑个循环 `for i in 1..200: SELECT ...`（经典的 N+1 查询），本机网络只要 `0.05ms × 200 = 10ms`，开发人员根本没察觉；
- 搬上 NewSQL 后，每次 `SELECT` 要穿过 TiDB → PD/路由 → TiKV 跨网络跳好几毫秒，`3ms × 200 = 600ms` 当场慢成狗！**解决之道：消灭 N+1，合并批量 `IN` 查询、`JOIN` 下推、减少不必要的小交互往返。**

## 4. 选型权衡（Trade-off）与生产实战视角

**每一篇架构长文最值钱的一段，往往是劝退！**

什么时候**坚决不该上 NewSQL**？（面试讲出这段清醒的边界判断，直接碾压只会吹牛的背题选手！）

1. **数据总量 `< 1~2 TB`、峰值写 QPS `< 1~2 万`、单表没爆炸**：一台高配云托管 MySQL / PostgreSQL 主从（加几台只读副本 + 合理的索引和缓存）比一套最小 3 TiDB + 3 PD + 3 TiKV（9 个起步实例！）的 NewSQL 集群**便宜 `3~10` 倍、点查延迟低 `3~5` 倍、排查简单 `10` 倍**！记住：分布式系统的复杂度税，一旦交上了就很难退！
2. **极度追求亚毫秒（`< 0.5ms`）超低延迟的核心点查/扣减**：NewSQL 哪怕同城部署，一次强一致写入都要穿过 `App → SQL 节点 → TSO → Raft Leader → Quorum Followers → RocksDB fsync`，天生难以做到单机内存命中级 `0.2ms`。
3. **重度依赖 MySQL/PG 边缘冷门特性**：如大量存储过程、触发器、复杂外键级联、PostgreSQL 特定冷门插件（如 PostGIS 深度全功能 / pgvector 超复杂定制），迁移成本极高，务必先验证兼容性矩阵！
4. **真正的黄金触发线（满足 2 条以上再果断上 NewSQL！）**：
   - 核心事务表已逼近单机存储/IO 天花板（例如 `> 2~5 TB` 且还在每年翻倍增长），开始被迫讨论“痛苦的手工分库分表”；
   - 业务**绝对不能容忍**分库分表带来的“跨分片 JOIN/强一致事务缺失/二次扩容灾难”；
   - 需要金融级跨 AZ/同城多活 RPO=0 高可用 + 在线 HTAP 实时分析（不想维护脆弱的 MySQL → Canal → ClickHouse 长链路）；
   - 需要全球多地域数据主权合规（如 CockroachDB / Spanner 按行绑死欧盟/美国节点存储，见 [GDPR 全球合规架构](/10-system-design/02-gdpr-global-data-compliance)）。

## 5. 常见追问

> **连环第 1 问（校招入门）**：单机 MySQL 数据太大了，我们是该搞手工分库分表，还是上 TiDB 这种 NewSQL？它们核心差别在哪？
- **自然作答思路**：传统分库分表是把分布式难题甩给了业务层——带来跨片 `JOIN/GROUP BY` 难、跨片事务裂、二次扩容 `%8→%16` 搬数据惨案、热点倾斜和海量实例运维爆炸。NewSQL 的核心是**把分片、自动重平衡、全局事务收归数据库内核**，对外依然表现得像一台无限扩容的单机 MySQL/PG；当然代价是单条 SQL 延迟比单机略高（多出 RPC + Raft + 时钟开销）且起步资源成本高，所以一般 `<1~2TB` 千万别盲目上 NewSQL。

> **连环第 2 问（校招→社招）**：TiDB 底层到底是怎么把一张 SQL 表存进多台机器，还能做到加一台机器就自动分担流量的？
- **自然作答思路**：核心是**计算存储分离 + `Multi-Raft Region`**。无状态 TiDB Server 管 SQL；TiKV 管数据（底层 RocksDB）。表行和索引按有序格式编码成 KV 键值对，全局连续 Key 空间按约 `96MB` 切成海量 **`Region`**，每个 Region 都是独立的 3 副本 Raft 组打散跨 AZ 部署。数据写涨超阈值会自动 Split 分裂；集群大脑 **`PD`** 会盯住各节点容量和 Leader 热度，在线通过 `AddPeer → TransferLeader → RemovePeer` 把热点 Region 平滑搬到新节点，业务无感知零停机。

> **连环第 3 问（社招进阶）**：分布式事务里，为什么普通服务器的 NTP 时钟不能用来发全局事务时间戳？Spanner、CockroachDB 和 TiDB 各自是怎么解决时钟这个终极难题的？
- **自然作答思路**：NTP 受网络抖动影响误差可达几十到几百毫秒甚至回跳，会导致“后发起的事务拿到了更小的时间戳”，破坏外部一致性看到幽灵旧数据。三大玩家三条绝路：① **Spanner `TrueTime`** 砸钱上 GPS+原子钟把误差压在 `~7ms` 内，`TT.now()` 返回区间，提交时挑 `latest` 并强行 **`Commit Wait`** 等真实时间跨过去；② **CockroachDB `HLC`** 不买原子钟，结合 NTP 与逻辑位并允许 `max_offset`（如 250~500ms），写不傻等，读撞进不确定区间就触发 **`Read Restart`** 重试；③ **TiDB `TSO`** 在同城内干脆由中心 **`PD Leader`** 统一发 64 位单调递增号（高 46 位毫秒 + 低 18 位序号），简洁高效，但跨洲部署会受中心往返 RTT 约束。

> **连环第 4 问（架构进阶）**：你们把一个高并发订单系统从 MySQL 迁到 TiDB 后，上线压测发现 10 台 TiKV 居然吞吐量还没原来单机好，而且监控里只有 1 台机器 CPU 100%，你第一反应排查什么？另外 Percolator 事务在 Primary 锁提交后如果 TiDB 宕机了会丢数据或死锁吗？
- **自然作答思路**：第一个现象 99% 是**单调自增主键（`AUTO_INCREMENT`）或按时间索引造成尾部单 Region 写热点**——所有连续递增的新行全扎进末尾唯一一个 Region，9 台陪跑 1 台烧穿！解法是用 `AUTO_RANDOM` 或打散前缀 / UUIDv4（或者查是不是业务逻辑把 `N+1` 循环带进了高 RTT 分布式库，合并批量 SQL）。第二个问题：Percolator 的巧妙之处就在 **`Primary 锁` 是唯一生死原子点**——一旦 Primary 锁提交落盘，哪怕 TiDB 立刻崩了、Secondary 锁没来得及清理，这个事务已经永久生效；后续任何读/写撞见残留的 Secondary 锁，只需顺着它记录的 `primary` 指针去查 Primary 的 `write CF` 状态，已提交就替它前滚提交（Roll Forward），未提交就全回滚（Roll Back），既不会丢也不会永久死锁！
