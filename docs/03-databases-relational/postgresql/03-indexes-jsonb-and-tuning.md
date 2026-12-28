---
title: PostgreSQL 瑞士军刀索引、JSONB、SSI 隔离与高并发生产调优全景
description: 全面拆解 PG 的 B-Tree/Hash/GIN/GiST/BRIN 与部分索引、JSONB 二进制存储、不靠间隙锁的 SSI 可串行化快照隔离、分区表、物理与逻辑复制，并给出一套可直接抄作业的 16C/64GB 生产调优与 PgBouncer 避坑清单。
---

# PostgreSQL 瑞士军刀索引、JSONB、SSI 隔离与高并发生产调优全景

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [PG 堆表与多进程全景](/03-databases-relational/postgresql/01-why-pg-and-heap-table) 和 [PG MVCC 与 VACUUM 救灾](/03-databases-relational/postgresql/02-mvcc-and-vacuum)
> **核心内容**：
> - 为什么 B-Tree 遇到「JSON 数组包含查询」「会议室时间段不重叠」「模糊匹配」「100 亿行时序日志」全都要跪？PG 的 **GIN / GiST / BRIN / 部分索引** 各自到底是怎么破局的？
> - `JSON` 和 `JSONB` 到底差在哪？`jsonb_ops` 和 `jsonb_path_ops` 怎么选？中文全文检索在 PG 里怎么踩坑避坑？
> - 没有 MySQL InnoDB 间隙锁（Gap Lock）的 PG，是怎么靠 **SSI（可串行化快照隔离）** 消灭幻读与“医生值班写偏斜（Write Skew）”的？
> - 物理流复制 vs 逻辑复制怎么选？一台 `16C/64GB` 机器的 `shared_buffers` / `work_mem` / `random_page_cost` 该怎么配，以及用 PgBouncer 时有哪些“暗雷”？

## 0. 只有 B-Tree 一把锤子时，业务有多难受？

B-Tree 是数据库世界最伟大的发明，只要你的查询长成 `WHERE user_id = 100` 或者 `WHERE created_at BETWEEN A AND B`，它几乎无敌。

但今天一个真实的互联网后台，每天都在往数据库里砸这些奇形怪状的问题：
1. **电商筛选**：“找出 `tags` 数组里同时包含 `'防水'` 和 `'无线充'`，或者 `attrs` JSON 里 `cpu = 'M4'` 的所有商品”；
2. **酒店/会议室预订**：“同一间房，绝对不能让两个人的入住时间区间 `[check_in, check_out)` 有哪怕 1 分钟重叠！”；
3. **运维审计日志**：“一张 **100 亿行、2TB** 的日志表，我只想按 `created_at` 查昨天下午 3 点的记录，但建一棵 B-Tree 光索引就要吃掉 250GB 磁盘和内存！”；
4. **后台待办工单**：“表里有 5000 万条历史工单，其中 99.9% 都已关闭（`done`），只有 5000 条是 `pending` 待处理——难道我要给 5000 万行全建一棵索引？”

传统方案会逼着你再搭一套 Elasticsearch、再搭一套 Redis 或 ClickHouse；而 **PostgreSQL 直接掏出一整套瑞士军刀索引体系**，让你在一个库里就把 90% 的痛点干净利落解决掉。

## 1. PostgreSQL 瑞士军刀 6 大索引家族全景

先用一张全景矩阵图把 PG 最常用的索引在脑海里对齐，记住一句话心法：**没有最好的索引，只有最匹配查询操作符和数据物理分布的索引。**

<DiagramSlot
  id="pg-idx-01-six-index-matrix"
  title="PostgreSQL 瑞士军刀索引家族：六种数据结构各自的看家本领"
  type="六宫格数据结构速览图"
  goal="帮新手一次分清 B-Tree、Hash、GIN、GiST、BRIN、部分/表达式索引分别长什么样、解哪类查询"
>

- **整体布局**：2 行 × 3 列共 6 个卡片网格，每个卡片画出迷你结构示意图 + 1 行适用操作符 + 1 行代表场景。
- **核心元素与标注**：
  - **1. `B-Tree`（默认全能王）**：有序多叉平衡树；操作符 `=`, `<`, `>`, `BETWEEN`, `ORDER BY`；支持 `INCLUDE` 覆盖索引。
  - **2. `Hash`（等值专精）**：哈希桶数组；仅 `=`；PG 10+ 才支持 WAL 崩溃恢复；仅在**超长键纯等值**时略省空间。
  - **3. `GIN`（通用倒排索引）**：`单词/标签 → ctid 链表`；操作符 `@>`, `?`, `@@`；主战场：**JSONB、数组、全文检索、`pg_trgm` 模糊查**。
  - **4. `GiST`（通用平衡搜索树）**：嵌套包围盒/区间树；操作符 `&&`（重叠）、`<->`（KNN 距离）；主战场：**PostGIS 地理、时间范围防重叠**。
  - **5. `BRIN`（块范围迷你索引）**：`[块 0~127] → (min, max)`；仅占 B-Tree **千分之一**体积！主战场：**按时间顺序追加的百亿日志表**。
  - **6. `Partial / Expression`（组合外挂）**：在 B-Tree/GIN 上加 `WHERE` 过滤或函数表达式；主战场：**待办任务、邮箱大小写无关唯一键**。
- **关键流向与高亮**：右下角加一行小字彩蛋：「还有专为无重叠前缀/四叉树设计的 `SP-GiST` 和 AI 向量专用 `HNSW / IVFFlat`（详见 pgvector 篇章）」。

</DiagramSlot>

### 1.1 `GIN` 倒排索引：JSONB、数组、全文与模糊查询的核武器

> **白话翻译**：普通 B-Tree 是“**按书页编号找单词**”；而 **GIN（Generalized Inverted Index，通用倒排索引）** 正好反过来——它是“书末尾的**关键词索引表**”：先列出每一个词或标签，后面跟着一串“这个词出现在哪些行（`ctid`）”的列表！

当你查询 `WHERE tags @> ARRAY['防水', '无线充']` 时，GIN 直接找出 `'防水'` 的行号集合和 `'无线充'` 的行号集合，在内存里快速求个交集，毫秒返回！

<DiagramSlot
  id="pg-idx-02-gin-vs-gist"
  title="GIN 倒排索引（Entry Tree + Posting List + Pending List 写入坑）vs GiST 层次包围盒对比"
  type="双结构内部剖析图"
  goal="彻底搞懂 GIN 为什么读极快但写起来沉重，以及 Pending List 刷盘引发线上毛刺的真相"
>

- **整体布局**：左大右小两栏。左栏详细解剖 `GIN` 三大部件，右栏画 `GiST` 空间/区间树示意。
- **核心元素与标注**：
  - **左栏（GIN 内部）**：
    - ① **`Entry Tree`（词项 B-Tree）**：节点里放拆分出来的 `key`，如 `'apple'`、`'fast'`、`'cpu:M4'`；
    - ② **`Posting List / Tree`（行号集合）**：少量命中时是紧凑有序数组 `[ctid1, ctid2, ctid3]`；命中行极多（如高频词）时自动升级为一棵独立的 B-Tree（`Posting Tree`）；
    - ③ **`Pending List`（`fastupdate=on` 写缓冲坑！）**：新写入的 1 行文档可能拆出 50 个词！为了不一次改 50 棵分支，PG 先把它们**追加进待处理链表 `Pending List`**；等它攒到 `gin_pending_list_limit`（默认 4MB），下一个倒霉的写请求会被当场强行触发**集中归并刷入主树**！（红字标注：**线上 P99 突然出现百毫秒写毛刺的经典元凶！**）
  - **右栏（GiST 内部）**：画 3 个套在一起的大矩形包围盒（Bounding Box），根框包住中框，中框包住具体二维坐标点或一维时间段 `[10:00, 11:00)`。标注：「查询时沿重叠分支下钻，特别适合“找最近 5 家店”和“区间相交检测”。」
- **关键流向与高亮**：左下角补充 GIN 与 GiST 做全文检索的经典取舍：「**GIN 查快 3 倍、建慢写慢、体积较小；GiST 查慢些但更新快，且支持动态 `<->` 距离排序**」。

</DiagramSlot>

**GIN 的三个生产实战绝技**：
1. **`pg_trgm`（三元组）拯救 `LIKE '%keyword%'`**：B-Tree 遇到前置通配符 `%` 直接废掉，但只要 `CREATE EXTENSION pg_trgm;`，把 `'postgres'` 拆成 `pos`, `ost`, `stg`, `tgr`, `gre`, `res` 扔进 GIN，**`WHERE name LIKE '%手机%'` 也能瞬间走索引！**（注意中文短词只有 2 个字，可能不如英文效果稳定。）
2. **中文全文检索现实**：PG 内置的 `to_tsvector('english', ...)` 不认识中文分词（它按空格切，一整个中文句子会被当成一个巨型单词！）。线上做中文全文检索一般三条路：① 装 `zhparser` / `pg_jieba` 中文分词插件配合 `tsvector` + GIN；② 用 `pg_bigm`（二元组切分，不挑词库、对专有名词稳）；③ 直接上基于 Rust Tantivy 的 **`pg_search`（ParadeDB）** 拿到真正的 **BM25** 相关性打分（详见 [混合检索与 RAG 实战](/03-databases-relational/pgvector/03-hybrid-search-and-rag)）。
3. **写敏感场景关掉 `fastupdate`**：如果你受不了 Pending List 偶发卡顿，且写入量中等，可显式设 `WITH (fastupdate = off)`（或者调小 `gin_pending_list_limit` 并靠勤快的 `autovacuum` 后台悄悄刷掉！）。

### 1.2 `GiST` 与业务防超卖神技：排他约束 `EXCLUDE USING gist`

以前在后端写“预约会议室 / 预订酒店房间”防止时间段撞车，你得加分布式锁、查半天 `WHERE start_time < new_end AND end_time > new_start` 再插入，高并发下还极易漏出并发 bug。

在 PG 里，**直接把这条业务铁律刻进数据库约束里，哪怕一万个请求同时冲进来，物理上绝对不可能冲突**：

```sql
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE room_bookings (
    room_id int NOT NULL,
    during  tstzrange NOT NULL,   -- 带时区的时间范围，如 [14:00, 15:30)
    booker  text NOT NULL,
    -- 核心神技：同一间 room_id（=）的时间段 during（&& 重叠）严禁相交！
    EXCLUDE USING gist (room_id WITH =, during WITH &&)
);
```

这背后靠的就是 `GiST` 索引对区间重叠操作符 `&&` 的原生支持！（`btree_gist` 扩展让普通等值列 `room_id` 也能一起塞进 GiST 索引里。）

### 1.3 `BRIN`（Block Range Index）：用 1MB 索引扛住 100GB 百亿日志

想象一张按时间不断追加的物联网传感器或审计日志表，有 **10 亿行（占用约 100GB，即 1,250 万个 8KB 数据页）**。

如果给 `created_at` 建一棵普通 B-Tree，这棵索引得给**每一行**都存一个条目，体积轻轻松松 **25GB~30GB**，不仅吃磁盘还挤爆内存！

**`BRIN`（块范围索引）** 换了个绝妙的懒人思路：**既然数据是按时间一页一页顺序写进去的，我根本不用记每一行的时间！我只需要每 128 个连续 8KB 页（默认 `pages_per_range = 128`，即 1MB 一块），在小本本上记一行摘要：“第 0~127 页里，时间最小值是 `10:00`，最大值是 `10:03`！”**

<DiagramSlot
  id="pg-idx-03-brin-tiny-index"
  title="BRIN 如何用极小摘要表跳过 99.9% 的磁盘块（以及物理乱序时的全面失效）"
  type="上下物理块对比图"
  goal="让读者一秒算清 BRIN 的体积优势，同时永远记住它的生死前提——物理写入顺序必须高度相关"
>

- **整体布局**：上下两幅条形图。上图「健康场景：按 `created_at` 顺序追加的日志表」，下图「翻车场景：随机更新或乱序写入的表」。
- **核心元素与标注**：
  - **上图（健康）**：横向画出 4 个 1MB 大块（各含 128 页）：`Block 0~127 [10:00~10:03]`、`Block 128~255 [10:03~10:06]`、`Block 256~383 [10:06~10:09]`、`Block 384~511 [10:09~10:12]`。查询 `WHERE created_at BETWEEN '10:07' AND '10:08'` → **BRIN 索引直接把块 0、1、3 全标红叉跳过，只精准读块 2 这 1MB！** 顶部绿字：「100GB 表 → B-Tree ≈ 25GB vs **BRIN ≈ 200KB~1MB（小 2 万倍！）**」。
  - **下图（失效）**：同样 4 个大块，里面被乱序塞进了各种时间：`[00:01~23:59]`、`[00:05~23:58]`、`[00:02~23:57]`、`[00:00~23:55]`。查询 `10:07~10:08` → **所有块的范围全都命中！BRIN 被迫把整张表 100GB 扫个底朝天！**
- **关键流向与高亮**：用黄色提醒：「PG 14+ 的 BRIN 还支持 `minmax_multi`（多区间摘要）和 `bloom` 过滤，对轻微乱序友好很多，但本质依然强依赖物理相关性。」

</DiagramSlot>

*(小提醒：向 BRIN 表追加新块后，记得确保有 `autovacuum` 定期汇总新块范围，或者开启 `WITH (autosummarize = on)`，防止刚写进来的数据暂时没生成摘要范围。)*

### 1.4 性价比最高的两个日常外挂：部分索引与表达式索引

几乎每家公司的慢查询治理里，这两招都能瞬间立奇功：

```sql
-- 1. 部分索引（Partial Index）：5000万行工单只有 5000 行 pending，索引瞬间缩小 10000 倍！
-- 注意：业务 SQL 的 WHERE 必须包含 status = 'pending' 才能让优化器命中它
CREATE INDEX idx_tickets_pending
ON tickets (created_at)
WHERE status = 'pending';

-- 2. 表达式索引（Expression Index）：实现大小写不敏感邮箱唯一注册 + 秒查！
CREATE UNIQUE INDEX idx_users_email_lower
ON users (LOWER(email));
-- 查询时也必须写 WHERE LOWER(email) = 'alice@example.com' 才能走索引！
```

还有一个超实用的现代特性：**`B-Tree` 覆盖索引 `INCLUDE`**（PG 11+），如 `CREATE INDEX idx_orders_user ON orders (user_id) INCLUDE (status, amount);`——它把 `status, amount` 只挂在叶子节点上不参与树分支排序，配合健康的 Visibility Map 即可触发免回堆表的 `Index-Only Scan`！

## 2. `JSON` vs `JSONB`：二进制存储、TOAST 陷阱与索引选型

PostgreSQL 有两种长得几乎一样的 JSON 类型，新手经常随便挑一个，结果埋下性能大雷：

<DiagramSlot
  id="pg-idx-04-jsonb-storage"
  title="JSON（原样字符串）vs JSONB（二进制键值树）与 TOAST 超大字段切片存储"
  type="存储格式与索引对照图"
  goal="看懂为什么线上 99% 场景该选 JSONB、为什么它能去重/建倒排索引，以及频繁小改大 JSONB 的写放大风险"
>

- **整体布局**：左中右三区。左区 `JSON`，中区 `JSONB`，右区 `TOAST 外存表`。
- **核心元素与标注**：
  - **左区 `JSON`（纯文本）**：直接原样存 `{"b": 1, "a": 2, "b": 3}`（保留空格、键顺序、重复键）。标注：「写入极快（仅校验语法），但**每次查询都要现场重新解析字符串！** 且**不支持直接建 GIN 索引**」。
  - **中区 `JSONB`（Binary 二进制）**：提前解析为有序紧凑结构：`{ "a": 2, "b": 3 }`（去空格、按键排序方便二分查找、**重复键只保留最后一个**）。标注绿色：「读与过滤极快 + 支持 `@>` 包含查询 + **原生支持 GIN 索引**」；小灰字：「写入解析稍慢、丢掉键顺序与重复键」。
  - **右区 `TOAST` 机制**：当单行 `JSONB`（或大文本/向量）超过 **~2KB（`TOAST_TUPLE_THRESHOLD`）** 时，PG 自动把它压缩（如 LZ4/pglz）并切片塞进隐藏的旁路 **`pg_toast` 表**，主表堆页里只留一个 18 字节指针！
- **关键流向与高亮**：下方用红色警报画出「大 JSONB 写放大坑」：「往一个 50KB 的 `JSONB` 字段里只改一个数字 `{"views": 100 → 101}`，**PG 会重写整个 50KB 的新 JSONB 切片进 TOAST 表 + 记满 WAL + 触发膨胀！** → 频繁更新的热计数必须拆成独立列！」。

</DiagramSlot>

### 2.1 `jsonb_ops` vs `jsonb_path_ops`：GIN 建 JSONB 索引怎么选？

```sql
-- 默认操作符类：jsonb_ops（支持 @>, ?, ?|, ?& 等所有操作符，索引体积较大，每个 key 和 value 都单独入树）
CREATE INDEX idx_prod_attrs_ops ON products USING gin (attrs);

-- 进阶神器：jsonb_path_ops（只支持 @> 包含查询！但会把整条路径+值哈希成一个 int，索引小 2~3 倍、查询更快！）
CREATE INDEX idx_prod_attrs_path ON products USING gin (attrs jsonb_path_ops);

-- 匹配查询（能完美命中 jsonb_path_ops）：
SELECT * FROM products WHERE attrs @> '{"brand": "Apple", "specs": {"ram": 16}}';
```

> **工程红线（反范式节制）**：`JSONB` 很爽，但**千万别把所有核心业务列全一股脑塞进一个叫 `data jsonb` 的万能大字段里！** 因为 PG 没法给 JSON 里的某个子字段精确维护单列统计分布直方图（优化器容易估算错行数选错执行计划），而且跨表外键约束也没法建。黄金法则是：**核心关系/外键/高频过滤/高频更新字段老老实实建强类型列；只有真正多变的长尾属性（如商品规格、第三方回调原始报文、租户自定义表单字段）才放进 `JSONB`。**

## 3. PG 的事务隔离与无间隙锁哲学：SSI 可串行化快照隔离

学过 MySQL InnoDB 的同学脑子里一定刻着一个经典印象：“`REPEATABLE READ` 下为了防止幻读，InnoDB 加了一大堆 **Gap Lock（间隙锁）** 和 **Next-Key Lock（临键锁）**，还动不动就死锁！”

**到了 PostgreSQL 这里，请清空这个执念：PG 根本没有间隙锁！**

先看 PG 三档实际生效的隔离级别（注意 PG 把 `READ UNCOMMITTED` 直接自动当成 `READ COMMITTED` 处理，不允许脏读）：

| 隔离级别 | 脏读 | 不可重复读 | 幻读 | 写偏斜（Write Skew） | PG 底层机制 |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **Read Committed**（PG 默认！） | 不可能 | 可能 | 可能 | 可能 | **每条 SQL** 重拍 Snapshot |
| **Repeatable Read** | 不可能 | **不可能** | **不可能**（比 SQL 标准更严格！） | **可能！** | **整个事务**共用第一条 SQL 的 Snapshot |
| **Serializable（SSI）** | 不可能 | 不可能 | 不可能 | **不可能！** | **SSI 可串行化快照隔离**（乐观检测，无重锁） |

### 3.1 什么是“写偏斜（Write Skew）”？为什么 `REPEATABLE READ` 防不住它？

经典的 **“医院值班医生”事故**最容易秒懂：业务铁律要求——“任何时刻至少留 **1 名**医生在岗”。初始状态 `Alice` 和 `Bob` 两人都是 `on_call = true`。

<DiagramSlot
  id="pg-idx-05-ssi-write-skew"
  title="写偏斜（Write Skew）并发事故与 PG SSI（rw-antidependency 危险环检测）"
  type="双事务并发时序图"
  goal="不用死记名词，一眼看穿为何 RR 防不住两个事务改不同行引发的约束破坏，以及 SSI 怎么无锁拦截它"
>

- **整体布局**：从上到下时间轴，左列「事务 T1（Alice 请假）」，右列「事务 T2（Bob 请假）」，中间标出数据库真实状态与 `SSI` 依赖箭头。
- **核心元素与标注**：
  - **t1**：T1 `BEGIN (RR/SSI);` 查在岗人数：`SELECT count(*) WHERE on_call = true` → 看见 **2 人**（包含 Bob！）。
  - **t2**：T2 `BEGIN (RR/SSI);` 查在岗人数：`SELECT count(*) WHERE on_call = true` → 也看见 **2 人**（包含 Alice！）。
  - **t3**：T1 判断 `2 >= 2`，放心执行 `UPDATE doctors SET on_call = false WHERE name = 'Alice'` → **改的是 Alice 行，不和 Bob 行冲突！**（常规行锁完全不拦！）。
  - **t4**：T2 同样执行 `UPDATE doctors SET on_call = false WHERE name = 'Bob'` → **改的是 Bob 行，照样秒过！**
  - **t5（结局分支）**：
    - `REPEATABLE READ` 下：两个事务都 `COMMIT` 成功！结果医院 **0 人值班**，酿成事故！
    - **`SERIALIZABLE (SSI)` 下**：画出两根红箭头组成危险结构：`T1 读了 Bob 的旧版本 → T2 写了 Bob`（`rw-antidependency` 读写反依赖） **AND** `T2 读了 Alice 的旧版本 → T1 写了 Alice`！→ **SSI 立刻判定出现不可串行化环，T1 提交成功，T2 被强制回滚报错 `ERROR: 40001 could not serialize access due to read/write dependencies`！**
- **关键流向与高亮**：底部绿色标注：「SSI 全程靠轻量级的 `SIRead` 谓词观察锁（**不阻塞任何人读写！**），代价是**业务代码必须包裹捕获 `SQLSTATE 40001` 的自动重试循环！**」。

</DiagramSlot>

这就是为什么 PG 工程师对 `SERIALIZABLE` 爱不释手：早期数据库的串行化靠“读也加共享大锁（2PL）”直接把并发打废；而 **PG 的 SSI（基于 Cahill 等人 2008 年经典论文实现）是真正高并发的乐观串行化——读不拦写、写不拦读，只在后台悄悄追踪依赖图抓出致命环！**

当然，工程上还有更接地气的防冲突三板斧：
- 单行库存扣减/余额变更：直接用原子 SQL `UPDATE account SET balance = balance - 100 WHERE id = 1 AND balance >= 100;`，或者 `SELECT ... FOR UPDATE` 悲观行锁；
- 区间/唯一约束防冲突：交给 **`UNIQUE`** 或前面讲过的 **`EXCLUDE USING gist`**；
- 跨多行复杂业务不变量（如上面的值班医生/转账对账）：开 **`SERIALIZABLE` + 指数退避重试**，或者用 `pg_advisory_xact_lock`（事务级**咨询锁**：开发者自行约定一个整数 Key，在 DB 内部做应用层互斥协作，不绑定具体表或数据行，且事务结束自动释放）。

*(提醒一句极常见的 MySQL → PG 迁移坑：MySQL 默认隔离级别是 `REPEATABLE READ`，而 **PG 默认是 `READ COMMITTED`**！在 PG `READ COMMITTED` 下，同一事务里连续跑两条相同 `SELECT`，中间如果别人提交了新数据，第二次 `SELECT` 会看到新值！)*

## 4. 分区表、复制高可用与 16C/64GB 生产调优实战

### 4.1 声明式分区表：让删除百亿历史数据从“痛苦一天”变成“1 毫秒”

上一篇我们讲到，大批量 `DELETE FROM logs WHERE created_at < '2025-01-01'` 简直是 PG 噩梦：制造海量死元组、撑爆表膨胀、WAL 狂飙、拖垮 `VACUUM`。

现代标准解法是 **声明式分区表（Declarative Partitioning，支持 `RANGE` / `LIST` / `HASH`）**：

```sql
CREATE TABLE events (
    id         bigint GENERATED ALWAYS AS IDENTITY,
    tenant_id  int NOT NULL,
    payload    jsonb,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (id, created_at) -- 铁律：分区表的 PK/UNIQUE 必须包含分区键！
) PARTITION BY RANGE (created_at);

-- 按月创建子分区
CREATE TABLE events_2026_01 PARTITION OF events
    FOR VALUES FROM ('2026-01-01') TO ('2026-02-01');
CREATE TABLE events_2026_02 PARTITION OF events
    FOR VALUES FROM ('2026-02-01') TO ('2026-03-01');

-- 归档 1 年前的历史数据时：再也不用 DELETE！
-- DROP TABLE events_2025_01;  ← 1 毫秒归还操作系统全部磁盘，零表膨胀、零 WAL 风暴！
```

*(工程提醒：分区数目不要失控到几万个！一般保持在几十到几百、最多一两千个子分区以内，否则查询规划器（Planner）光打开分区元数据裁剪就要吃光内存和 CPU 时间。)*

### 4.2 物理流复制 vs 逻辑复制与现代高可用全景

<DiagramSlot
  id="pg-idx-06-ha-replication-and-tuning"
  title="PostgreSQL 生产高可用全链路架构：PgBouncer + 物理流复制（Patroni）+ 逻辑复制（CDC/零停机升级）"
  type="生产级部署拓扑图"
  goal="一次性打通 PG 的读写分离、自动故障切换、同步提交权衡、逻辑复制升级与全链路参数落点"
>

- **整体布局**：左→中→右三段架构。「应用层 Pod」→「PgBouncer 连接池（Transaction 模式）」→「PG Primary 主库」，主库右侧分出上下两条复制专线：上方「物理流复制（WAL 字节流）」连向 `Standby 备库`（并画 `Patroni + etcd` 哨兵控制面）；下方「逻辑复制（行级变更 Pub/Sub）」连向「PG 新大版本集群 / ClickHouse / Kafka (Debezium)」。
- **核心元素与标注**：
  - **物理流复制（上方专线）**：字节级一模一样复制整个集群（包含 DDL、索引）。标出关键权衡旋钮 `synchronous_commit`：`off`（最快可丢几百毫秒） / `local`（单机落盘） / `on`（默认，同步备接收并落盘） / `remote_apply`（备库重放完立即可查，**读写分离防读不到刚写数据神器**，但延迟最高！）。
  - **自动切主（`Patroni + etcd`）**：备库监控主库失联 → 在 etcd 里争抢租约分布式锁（**防脑裂 Split-Brain！**）→ 胜出备库 Promote 晋升新主。
  - **逻辑复制（下方专线，`wal_level = logical`）**：只推特定表的 `INSERT/UPDATE/DELETE` 行数据（**注意：PG 原生逻辑复制默认不同步 DDL！**）。用途：① 跨 PG 大版本（如 `14 → 17`）零停机平滑升级；② 对接 **Debezium CDC** 同步去 ES / ClickHouse / Redis！
- **关键流向与高亮**：在主库框底部贴出一组「16C/64GB 推荐参数卡」：`shared_buffers=16GB`、`effective_cache_size=48GB`、`work_mem=32MB`、`random_page_cost=1.1`、`max_connections=300`。

</DiagramSlot>

### 4.3 `16C / 64GB / NVMe SSD` 生产核心参数抄作业与 `work_mem` OOM 铁律

| 参数 | PG 默认值（偏保守） | 16C/64GB NVMe 建议值 | 到底干嘛的 & 致命踩坑提醒 |
| :--- | :---: | :---: | :--- |
| **`shared_buffers`** | `128MB` | **`16GB`（内存 25%）** | PG 核心 8KB 页缓存。别设到 80%，记得给 OS PageCache 留足双缓冲空间！ |
| **`effective_cache_size`** | `4GB` | **`48GB`（内存 75%）** | **不真实分配内存！** 只是告诉查询规划器“你大概率能从 shared_buffers + OS PageCache 命中多少数据”，鼓励它大胆走索引！ |
| **`work_mem`** | `4MB` | **`16MB ~ 64MB`** | **最大 OOM 陷阱！** 它不是“每连接上限”，而是 **“每个查询里的每个排序/Hash 节点各分一份”！** 算账：200 并发查询 × 平均 4 个 Hash/Sort 节点 × `64MB` = **`51.2GB` 直接打爆 64GB 机器触发 OOM！**（大报表可单独在会话级 `SET LOCAL work_mem = '512MB'`）。 |
| **`maintenance_work_mem`** | `64MB` | **`1GB ~ 2GB`** | 给 `VACUUM`、`CREATE INDEX`（含 HNSW 建索引！）专用，别省这点钱。 |
| **`random_page_cost`** | **`4.0`（老机械盘！）** | **`1.1`（SSD/NVMe）** | PG 诞生在机械盘时代，默认觉得随机读比顺序读贵 4 倍，经常吓得它放弃走索引改扫全表！现代 SSD 务必改 `1.1`。 |
| **`max_connections`** | `100` | **`200 ~ 400` + PgBouncer** | 别硬拍 2000，把并发连接收敛交给 PgBouncer。 |
| **`wal_buffers`** | 自动（约 16MB） | **`16MB ~ 64MB`** | 高写并发可显式钉在 16~64MB。 |
| **`max_wal_size`** | `1GB` | **`8GB ~ 32GB`** | 太小会逼着数据库疯狂触发 Checkpoint 刷脏页，引发磁盘 IO 周期性抖动！ |
| **`checkpoint_completion_target`** | `0.9` | **`0.9`** | 让 Checkpoint 尽量平缓铺开在 90% 的周期时间里刷盘，杜绝突然砸满磁盘带宽。 |
| **`shared_preload_libraries`** | 空 | **`pg_stat_statements`** | **装机必开！** 线上抓慢 SQL、看总耗时/均值/缓存命中率的绝对神器。 |

### 4.4 PgBouncer 事务级池化（Transaction Mode）的四大隐藏坑

上 PgBouncer 把连接池收拢时，因为同一个客户端前后两条事务可能落在不同的物理 Backend 进程上，凡是**绑定在“数据库会话”上**的状态全部会串台或失效：

1. **预处理语句（Prepared Statements）报错**：旧版 PgBouncer（`< 1.21`）在事务模式下，A 客户端刚 `PREPARE stmt1`，下个事务切到别的 Backend 就报 `prepared statement "stmt1" does not exist`！解法：升级到 **PgBouncer 1.21+**（并设置 `max_prepared_statements`），或在 JDBC/psycopg/pgx 驱动层关掉服务端预编译。
2. **会话级 `SET` 污染邻居**：千万别用 `SET search_path = ...` 或 `SET work_mem = ...`，会遗留给下一个借走这个 Backend 的别家租户！**必须用 `SET LOCAL ...`**（只在当前事务有效，提交自动清零）。
3. **临时表（`TEMP TABLE`）与游标**：跨事务失效，改用 `ON COMMIT DROP` 或 CTE。
4. **`LISTEN / NOTIFY` 与会话级 `pg_advisory_lock`**：**会话级 `pg_advisory_lock` 把锁死死绑在后端连接会话上**，事务提交不会释放——在 Transaction Pooling 模式下可能被下一位借走连接的陌生请求继承或导致死锁无法解开！因此它们必须单独走直连或 `Session` 模式连接池，而高并发业务协同强烈建议改用**事务结束自动解锁的 `pg_advisory_xact_lock`**。

## 5. 常见追问

- **第 1 问（Lv1 校招）**：PG 除了默认的 B-Tree，还有哪些常用索引？分别解决什么问题？
  - **回答思路**：按场景触发回答最有画面感——① `GIN` 倒排索引解数组、`JSONB`、`tsvector` 全文及 `pg_trgm` `%xxx%` 模糊查；② `GiST` 解地理空间（PostGIS）和时间范围重叠防撞（`EXCLUDE USING gist`）；③ `BRIN` 每 128 页只存 `(min, max)`，用极小体积扛百亿按时间追加的日志表；④ `Partial Index`（`WHERE status = 'pending'`）和 `Expression Index`（`LOWER(email)`）砍掉 99% 无效索引体积。
- **第 2 问（Lv2 进阶）**：`JSON` 和 `JSONB` 有什么区别？线上往 `JSONB` 里建索引怎么防踩坑？
  - **回答思路**：`JSON` 存原样字符串（写入快、每次查都要重解析、无法直接建 GIN），`JSONB` 存预处理二进制有序键值结构（去重去空格、支持 GIN 和 `@>` 查询）。踩坑有三点：① 频繁更新大 `JSONB` 里的单个小字段会触发 **TOAST 整块重写**引发严重写放大；② 如果只做 `@>` 包含查，用 **`jsonb_path_ops`** 比默认 `jsonb_ops` 小 2~3 倍且更快；③ 注意 GIN 默认 `fastupdate=on` 的 **`Pending List`** 集中刷盘可能引发偶发 P99 写毛刺。
- **第 3 问（Lv2 事务隔离）**：PG 默认什么隔离级别？它没有 MySQL 的间隙锁（Gap Lock），那怎么防止幻读和写偏斜（Write Skew）？
  - **回答思路**：PG 默认 **`READ COMMITTED`**（每条 SQL 重拍快照），跟 MySQL 默认 `RR` 不同！PG 的 `REPEATABLE READ` 基于 MVCC 整个事务共用第一条快照，其实已经防住了不可重复读和幻读，但防不住两个事务改不同行破坏共同不变量的**写偏斜**（比如医生值班至少留 1 人）。PG 靠 **SSI（Serializable Snapshot Isolation）** 解局：全程不靠堵死读写的 2PL 重锁，而是靠轻量 `SIRead` 谓词追踪 `rw-antidependency` 危险环，抓到了直接回滚其中一个事务并抛出 `40001`，业务代码包裹重试循环即可。
- **第 4 问（Lv2~Lv3 调优实战）**：给你一台全新的 `16C / 64GB / NVMe SSD` 服务器跑 PG，你上线前必改哪几个参数？为什么？
  - **回答思路**：直接点名最立竿见影的五个：① `shared_buffers = 16GB`（留足 OS PageCache 做双缓冲，别盲目配 80%）；② `effective_cache_size = 48GB`（提示规划器但不真实占内存）；③ `random_page_cost = 1.1`（把默认值 `4.0` 机械盘假设改成 SSD，防止优化器吓得不走索引）；④ `work_mem` 保守配 `16~64MB` 并讲清**按算子节点乘并发**的 OOM 算账法；⑤ 打开 `pg_stat_statements` + 调大 `max_wal_size` + 调优 `autovacuum` 限流与单表 `scale_factor` + 前面架 PgBouncer。
- **第 5 问（Lv3 架构实战）**：你们的 PG 线上用 PgBouncer 事务级连接池时，遇到过什么“诡异 bug”？主从高可用读写分离下，怎么避免“刚下单完跳转详情页却查不到订单”？
  - **回答思路**：前半问抛 Transaction 模式的会话污染四大坑（`SET` 漏成全局污染租户改 `SET LOCAL`、旧版 `<1.21` 预处理语句报错、会话级咨询锁改事务级 `pg_advisory_xact_lock`、`LISTEN/NOTIFY` 分离专线）。后半问直接点出**物理流复制延迟**：最狠的兜底方案有三种——① 对关键写后读接口**强制路由主库**（如写入后 2 秒内带会话标记走 Primary）；② 对强一致要求极高的库局部事务设 `synchronous_commit = remote_apply`（代价是写延迟上升、且备库卡顿会影响主库）；③ 前端传刚写入的数据直接渲染或乐观更新，同时监控 `pg_stat_replication` 的 `replay_lag`。

---

> **恭喜通关 PostgreSQL 核心三部曲！** 现在你已经掌握了关系数据库里最强大的底座。接下来，我们要把这把瑞士军刀插进 **AI 时代最火的模块——`pgvector`**！下一篇零基础带你彻底看懂：**计算机到底怎么把“苹果”和“香蕉”的语义变成数字坐标？为什么 100 万条向量暴力扫一遍就能烧穿内存带宽？** 点开：[零基础看懂 AI 时代的数据：Embedding 向量与三大相似度度量直觉](/03-databases-relational/pgvector/01-embedding-and-similarity)！
