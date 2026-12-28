---
title: SQL EXPLAIN ANALYZE 逐行实战、10 大慢 SQL 改写与数据库连接池调优（HikariCP / PgBouncer）
description: 告别只会背 B+ 树却看不懂执行计划：手把手逐列拆解 MySQL 与 PostgreSQL EXPLAIN ANALYZE，汇总 10 个线上高频慢 SQL 改写前后对比，并彻底讲透数据库连接池公式与 PgBouncer Transaction Pooling 的 PREPARE 坑。
---

# SQL EXPLAIN ANALYZE 逐行实战、10 大慢 SQL 改写与数据库连接池调优

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先读过 [MySQL B+ 树与索引](/03-databases-relational/mysql/04-bplus-tree-and-index) 与 [PostgreSQL 索引与调优](/03-databases-relational/postgresql/03-indexes-jsonb-and-tuning)
> **核心内容**：
> 1. 面对线上一条跑了 8 秒的慢 SQL，如何用 **`EXPLAIN`** 和 **`EXPLAIN ANALYZE`** 逐列读懂它到底走没走索引、回没回表、扫了多少行、是不是偷偷建了临时表排序！
> 2. **10 个上线踩到吐血的慢 SQL 真实改写对照**（隐式类型转换、函数包裹索引列、前导 `%` 模糊查、`OR` 失效、深分页、`NOT IN` 遇 `NULL` 惨案等）。
> 3. **为什么“把数据库连接池调成 200 个连接”反而让系统慢了 5 倍？** 掌握 PostgreSQL 官方推荐的连接池公式、HikariCP 与 Go `database/sql` 核心参数。
> 4. Serverless / 高并发微服务必踩的 **`PgBouncer` Transaction Pooling** 暗坑——为什么开了事务池化后 `prepared statement already exists` 报错满天飞！

## 0. 懂 B+ 树原理，为什么还是抓不住线上的慢 SQL？

很多同学把“索引最左前缀”“回表”“覆盖索引”背得滚瓜烂熟，可真到了线上一打开慢查询日志，面对一张 `EXPLAIN` 表格还是两眼一抹黑：
- 明明给 `phone` 建了索引，为什么 `type` 列还是刺眼的 **`ALL`**（全表扫描）？
- 明明 `Extra` 写了 `Using index condition`，这是好消息还是坏消息？和 `Using index` 差在哪？
- 面试官问“你服务 10 台 Pod，每台数据库最大连接数该配多少？”，随口答“越多越好，配 200！”——当场扣光印象分！

**核心结论**：**调优 SQL 从来不靠玄学瞎猜，只看数据库优化器交出来的那张“施工图纸（`EXPLAIN ANALYZE`）”；而连接池不是“越宽的高速路越好”，而是“刚好让 CPU 和磁盘保持满载不排长队的最窄收费站”。**

## 1. 手把手读懂 `EXPLAIN` 与 `EXPLAIN ANALYZE`

记住一个关键区别：
- **`EXPLAIN`**：只打印优化器 **“猜出来”** 的执行计划（不真跑 SQL，极快、零副作用）；
- **`EXPLAIN ANALYZE`（MySQL 8.0.18+ / PostgreSQL 全系列）**：**真的把 SQL 跑一遍！** 返回每一步真实的耗时（毫秒）、真实扫了多少行、以及实际循环了几次（**注意：如果是 `UPDATE/DELETE`，在 PG 里务必套进 `BEGIN; EXPLAIN ANALYZE ...; ROLLBACK;` 里防真删数据！**）。

### 1.1 MySQL `EXPLAIN` 必盯 5 列黄金信号

执行 `EXPLAIN SELECT ...` 后会吐出一张宽表，日常排查死盯这 **5 列**：
1. **`type`**（访问方式等级，见下图光谱：至少要到 `range` 及以左，看到 `ALL` 全表扫直接报警）；
2. **`key`**（优化器**最终实际选中的索引名**，`NULL` 代表没用任何索引）；
3. **`key_len`**（实际用到了联合索引里的**几个字节**，一眼判断最左前缀走到哪一列截断）；
4. **`rows`**（优化器估算要扫描的行数，越接近实际返回行数越好）；
5. **`Extra`**（最关键的“幕后真相”提示：`Using index` / `Using index condition` / `Using filesort` / `Using temporary`）。

<DiagramSlot
  id="db-explain-01-mysql-access-spectrum"
  title="MySQL EXPLAIN type 访问性能光谱（从神速 const 到灾难 ALL）"
  type="横向性能光谱图"
  goal="3 秒内通过 type 与 Extra 两列判断一条 SQL 是健康毫秒级还是全表扫描定时炸弹"
>

- **整体布局**：画一条从左（深绿・极快 `O(1)/O(log N)`）向右（深红・极慢 `O(N)`）渐变的 7 格横向光谱条，下方挂 `Extra` 字段红绿灯卡片。
- **核心元素与标注**：
  - 绿区：`system/const`（主键/唯一键等值查 1 行）→ `eq_ref`（JOIN 时命中对方主键/唯一键）→ `ref`（普通非唯一索引等值查）。
  - 黄区：`range`（索引范围扫描，`BETWEEN / > / IN` — **业务常规底线！**）。
  - 橙红报警区：`index`（全扫描整棵二级索引树）→ **`ALL`（全表扫描聚簇索引，大表直接报警！）**。
  - 下方 `Extra` 红绿灯：
    - 🟢 `Using index`：**覆盖索引！** 索引树里已集齐所需列，**0 次回表**！
    - 🟢 `Using index condition`：**索引下推（ICP）！** 在引擎层先过滤非前缀条件，大幅减少回表！
    - 🔴 `Using filesort`：无法靠索引顺序输出，必须在内存/磁盘额外排序！
    - 🔴 `Using temporary`：建了内部临时表（常见于复杂 `GROUP BY` / `DISTINCT`），内存不够落磁盘极其慢！
- **关键流向与高亮**：右下角附一句话警报：“永远对比 `rows`（估算扫描行）与最终返回行数——如果扫了 50 万行只返回 10 行，这条 SQL 必有大优化空间！”

</DiagramSlot>

### 1.2 PostgreSQL `EXPLAIN (ANALYZE, BUFFERS)` 一眼抓住真凶

在 PostgreSQL 里习惯加上 **`BUFFERS`** 参数，它直接告诉你读了多少内存页 vs 多少物理硬盘页！

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, status, total_cents
FROM orders
WHERE user_id = 10086
ORDER BY created_at DESC
LIMIT 20;
```

读懂这 4 个关键输出词就够秒杀 90% 问题：
- **`Index Only Scan`**（最佳，等同覆盖索引）vs **`Index Scan`**（查索引再回堆表）vs **`Bitmap Heap Scan`**（批量收集页号排序后再顺读，消除随机跳盘）vs **`Seq Scan`**（全表扫描）。
- **`Buffers: shared hit=120 read=3400`**：`hit` 是命中内存缓冲池（飞快！），`read` 是真正穿透读磁盘/OS 缓存——`read` 巨大说明内存不够或索引没建对！
- **`actual time=0.04..1850.2 rows=20 loops=1`**：左边是第 1 行产出耗时，右边是该算子完成总耗时；如果 `estimated rows=5` 但 `actual rows=500000`，说明统计信息陈旧，立刻跑 **`ANALYZE orders;`**！
- **`Sort Method: external merge Disk: 45MB`**：`work_mem` 不够，排序溢写到硬盘临时文件了！

```text
-- 一段真实 PostgreSQL EXPLAIN (ANALYZE, BUFFERS) 输出逐行解读：
Limit  (cost=0.43..14.20 rows=20 width=32) (actual time=0.05..1.84 rows=20 loops=1)
  Buffers: shared hit=18 read=3           -- 命中内存 18 页、读磁盘 3 页（极健康！）
  ->  Index Scan Backward using idx_orders_user_created on orders
        (cost=0.43..1842.50 rows=2675 width=32) (actual time=0.04..1.82 rows=20 loops=1)
        Index Cond: (user_id = 10086)     -- 直接利用联合索引有序性倒序取 20 行，0 次额外排序！
Planning Time: 0.19 ms
Execution Time: 1.91 ms
```

## 2. 线上最高频 10 大慢 SQL 改写前后对照表

下面 10 条每一条都曾真实把大厂生产库 CPU 打满到 100%，建议直接收藏进 Code Review 清单：

| # | 慢 SQL 反面写法 | 为什么慢（索引失效/陷阱根因） | 工业级正确改写 |
| --- | --- | --- | --- |
| **1** | `WHERE phone = 13800138000`（`phone` 是 `VARCHAR`） | **隐式类型转换**：MySQL 把每行字符串转数字再比，等同在索引列套函数，直接全表扫！ | 加引号匹配原列类型：`WHERE phone = '13800138000'` |
| **2** | `WHERE DATE(created_at) = '2026-05-01'` | **对索引列套函数**：破坏 B+ 树有序性，无法二分定位。 | 改左闭右开范围：`WHERE created_at >= '2026-05-01' AND created_at < '2026-05-02'` |
| **3** | `WHERE name LIKE '%手机%'` | **前导通配符 `%`** 破坏最左前缀字典序。 | 短词改 `LIKE '手机%'`；真需任意包含上 ES / PG `pg_trgm` GIN 索引 |
| **4** | `WHERE a = 1 OR b = 2`（仅 `a` 有索引） | **`OR` 一侧无索引** 会拖垮整条语句退化成全表扫。 | 两列分别建索引触发 `index_merge`，或改写成 `UNION ALL` / `UNION` |
| **5** | `SELECT * FROM orders LIMIT 20 OFFSET 1000000` | **深分页弃行灾难**：老老实实回表读 100 万行再扔掉前 999,980 行。 | 游标分页：`WHERE (created_at, id) < (?, ?) ORDER BY created_at DESC, id DESC LIMIT 20`（或延迟关联子查询先扫 ID 再回表） |
| **6** | `WHERE status != 'CLOSED'` / `NOT IN (subquery)` | **否定条件**区分度极低；且 `NOT IN` 只要子查询含 **`NULL`**，整条查询永远返回 **0 行**（三值逻辑大坑！）。 | 改为正枚举 `IN ('OPEN','PAID')`；排除集合一律用 **`NOT EXISTS`** |
| **7** | 联合索引 `(a, b, c)` 却查 `WHERE b = 2 AND c = 3` | 违反**最左前缀**，跳过首列 `a` 无法有效二分定位。 | 调整查询或新建 `(b, c)` 索引（区分度高的等值列放最左！） |
| **8** | `WHERE a = 1 AND b > 5 AND c = 3`（索引 `(a, b, c)`） | **范围查询截断**：`b > 5` 之后 `c` 不再全局有序，仅能靠 **索引下推（ICP**——在存储引擎层提前拿索引里的 `c` 过滤掉不匹配行后再回表，原理见 [MySQL B+ 树与索引](/03-databases-relational/mysql/04-bplus-tree-and-index)）减少无效回表，不能直接二分定位。 | 范围列尽量放联合索引**最右边** → 建 **`(a, c, b)`**！ |
| **9** | `SELECT COUNT(*) FROM orders WHERE status = 1`（千万行） | 高并发精确计数扫描大量索引页拖慢 CPU。 | 精准总量小表实时查；大表走异步缓存计数器 / ClickHouse 汇总 / 估值 `pg_class.reltuples` |
| **10** | `SELECT *` 查出含 50KB `JSON/TEXT` 大字段的列表页 | 强行回表读大页 + 撑爆网络带宽与 `InnoDB Buffer Pool`！ | **显式列出列表页真要用的小列**，尽量命中覆盖索引，正文详情点开再查 |

## 3. 数据库连接池底层调优：`HikariCP` 与 `PgBouncer` 的暗坑

### 3.1 为什么“连接池开 200 个”反而比开 15 个慢得多？

很多人以为并发 1000 QPS 就该给数据库连接池开 1000 个连接。**完全反了！**

假设数据库服务器只有 **8 颗 CPU 核心**。同一微秒真正能同时跑 SQL 的线程最多只有 **8 个**！你开 200 个连接同时冲进来，剩下的 192 个线程只能在操作系统调度器里疯狂 **上下文切换（Context Switch）**，同时互相抢占锁和磁盘 IO——**CPU 全耗在切换调度上了，真正干活的吞吐量反而断崖下跌！**

PostgreSQL 与 **HikariCP** 官方作者共同推崇的黄金起始估算公式：

```text
最佳活跃连接数 ≈ (CPU 核心数 × 2) + 有效磁盘轴数（SSD 一般取 1）
```

例如一台 **8 核 NVMe SSD** 数据库服务器，全集群所有应用加起来总活跃连接数大概只需要 **`~17 ~ 32`** 个（当然若存在较多等待网络/从库阻塞，可按压测适度放宽到 `2~4 倍`，**绝不是拍脑袋 500 个！**）。如果前端有 20 个微服务 Pod，每个 Pod 的 HikariCP `maximumPoolSize` 设 `5~10` 个，总和就已经高达 `100~200` 个了！

### 3.2 当 Serverless / 100 个微服务撞上 PG `max_connections`：上 `PgBouncer`！

PostgreSQL 每新建一条真实后端连接都要 **`fork` 一个独立操作系统进程**（常吃 `5~10 MB` 内存！），开 1,000 条连接光是进程底噪就吃掉 10GB 内存！

此时必须在应用集群和 PostgreSQL 之间加一层超轻量 **连接池代理 `PgBouncer`**（单进程事件循环，轻松扛住上万条客户端连接，背后只复用 30 条真实 PG 后端连接！）。

<DiagramSlot
  id="db-explain-02-pgbouncer-pooling-modes"
  title="PgBouncer 三种池化模式对比与 Transaction Pooling 两大致命暗坑"
  type="架构分流与对比图"
  goal="彻底看懂为什么 Serverless/K8s 高并发必选 Transaction Pooling，以及为什么必须处理好 Prepared Statement 与 SET LOCAL"
>

- **整体布局**：左侧 500 个微服务/Serverless 函数实例连接 → 中间 **`PgBouncer` 轻量复用代理** → 右侧仅 **`30` 条真实 PostgreSQL 后端连接**；下方并列三张小卡片对比三种模式。
- **核心元素与标注**：
  - **Session Pooling（会话级）**：客户端连接不关，这条 PG 连接就一直霸占着不还！（防不了连接数爆炸，基本等于透传）。
  - **Transaction Pooling（事务级 — 生产主力推荐！）**：**只在执行 `BEGIN ... COMMIT` 那几毫秒借用真实 PG 连接**，事务一提交立刻还回池子给下一个请求用！1,000 个闲置 Pod 只占 ~30 条真实 PG 连接！
  - **Statement Pooling（语句级）**：每条 SQL 执行完就归还（**不支持多语句事务 `BEGIN/COMMIT`**，极少用）。
- **底部红色警戒框（Transaction Pooling 两大必踩暗坑）**：
  1. **`ERROR: prepared statement "stmt_1" already exists`**：连接 A 预编译了语句，还回池子后连接 B 恰巧被分配同一条 PG 后端连接！**解法**：使用新版 PgBouncer `>= 1.21` 的 `max_prepared_statements` 协议级支持，或在驱动 URL 上禁用服务端预编译（如 Prisma `?pgbouncer=true` / PG JDBC `prepareThreshold=0`）。
  2. **会话级状态污染（`SET` / `LISTEN` / 临时表）**：禁止使用会话级 `SET app.tenant_id = 'A'`（会漏给下一个租户！），**必须改用事务级 `SET LOCAL` 或 `set_config(..., true)`**！

</DiagramSlot>

### 3.3 HikariCP / Go `database/sql` 生产必填 4 个参数

无论用 Java 还是 Go，上线前必须显式配置下面 4 个防雪崩参数（绝不留默认无穷大或 0！）：
- **`maxOpenConns / maximumPoolSize`**：按总 Pod 数反推（确保 `Pod 最大扩容数 × 单 Pod 连接数 < 数据库 max_connections × 0.8`！）。
- **`connectionTimeout`**：借不到连接时最多等多久（推荐 `3000ms` 快速失败，绝不让线程无限挂死！）。
- **`maxLifetime / ConnMaxLifetime`**：连接最长寿命（推荐 **略小于数据库/云代理 `wait_timeout` 或负载均衡空闲超时**，如 25 分钟，避免复用到已被对端悄悄关闭的僵尸连接！）。
- **`leakDetectionThreshold`（HikariCP 神器）**：比如设 `2000ms`，哪个开发在事务里调了外部 HTTP 忘了释放连接，日志立刻打印精准调用栈抓获真凶！

## 4. 常见追问

**第 1 问（校招基础）：线上有一条慢 SQL，你拿到手第一步怎么排查？怎么判断有没有回表？**
- 答法脉络：先跑 **`EXPLAIN`** 看 `type`（是不是 `ALL`/`index`）、`key`（走没走对索引）、`rows` 和 `Extra`；要看真实耗时与估算偏差就跑 **`EXPLAIN ANALYZE`**（PG 加 `BUFFERS` 看内存 `hit` vs 磁盘 `read`，注意写操作要包事务回滚）。判断回表看 **`Extra`**：出现 `Using index`（PG `Index Only Scan`）说明覆盖索引零回表；同时核查有没有 `Using filesort` / `Using temporary`。

**第 2 问（进阶改写）：明明给字段建了索引，为什么线上的查询还是走全表扫描？举出至少 4 个常见原因。**
- 答法脉络：直接甩出经典四连——① **隐式类型转换**（字符串字段传数字）；② **对索引列套函数或运算**（`DATE(created_at)`、`id + 1`）；③ **前导 `%` 模糊匹配** 或违背最左前缀/范围列截断联合索引；④ **优化器算账觉得回表比全表扫还贵**（如 `status != 'CLOSED'` 命中 80% 数据时，直接顺序扫全表比随机跳盘回表 80% 快得多！）。

**第 3 问（社招架构）：你们 K8s 上有 100 个无状态服务 Pod 和 Serverless 函数，连 PostgreSQL 老报 `too many clients`，直接把 `max_connections` 调到 2000 行吗？怎么解？**
- 答法脉络：坚决答不行！PG 每连接一个进程耗 5~10MB 内存，高并发争用只会引发 OS 调度上下文切换雪崩（黄金活跃连接公式约 `CPU×2 + 磁盘数`）。正确解法是在中间加 **`PgBouncer` 开 Transaction Pooling**，让上千客户端连接复用 30~50 条真实后端连接；并主动点出两大必防暗坑——**处理好 `prepared statement` 冲突**（PgBouncer 1.21+ 或驱动关预编译）以及**绝不用会话级 `SET` / 改用 `SET LOCAL`** 防跨租户状态污染！
