---
title: 生产级混合检索实战（全文 + 向量 + 过滤）与 pgvector vs 专用向量库终极选型
description: 揭秘纯向量检索在专有名词与精确单号上的翻车真相，手把手用一条 PG SQL 实现全文/BM25 + pgvector + RRF 倒数排名融合混合检索，彻底破解多租户 WHERE 过滤返回 0 条噩梦（Iterative Index Scans），并给出 pgvector vs Qdrant/Milvus/ES 终极选型决策账本。
---

# 生产级混合检索实战（全文 + 向量 + 过滤）与 pgvector vs 专用向量库终极选型

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [Embedding 向量与三大相似度度量](/03-databases-relational/pgvector/01-embedding-and-similarity) 与 [IVFFlat 与 HNSW 原理权衡](/03-databases-relational/pgvector/02-ivfflat-and-hnsw)
> **核心内容**：
> - 为什么把纯向量检索直接搬上生产客服系统，用户一搜“订单号”或“错误码”就当场翻车？如何用 **一条 PostgreSQL SQL** 跑通 **关键词（BM25 / `tsvector`）+ 语义向量 + RRF 倒数排名融合** 的生产级混合检索？
> - 多租户 SaaS 里最著名的 **“明明库里有 10 篇文档，加上 `WHERE tenant_id = 999` 却返回 0 条结果！”** 噩梦到底是怎么发生的？`Post-filtering`、`Pre-filtering`、**pgvector 0.8+ 迭代扫描（Iterative Index Scans）** 与分区/部分索引怎么选？
> - 为什么说企业级 RAG 里“权限过滤必须下推到检索层”，以及千万别在 `BEGIN ... COMMIT` 事务里调 LLM / Embedding API？
> - **终极架构拷问**：什么时候用 `pgvector` 一把梭完胜，什么时候必须咬牙拆出 **Qdrant / Milvus / Elasticsearch**？

## 0. 纯向量 RAG 上线第一周就会撞上的三大“社死事故”

在老板眼里，你搭完 `pgvector + HNSW` 的 Demo 简直惊艳；可一开放给真实客户使用，第一周就能连撞三面冰墙：

1. **精确型号/单号翻车**：客户粘贴了一串错误码 **`ORA-12541`** 或者型号 **`A7-PRO-2025`**，纯向量检索把它压缩成“好像在聊数据库连不上 / 电子产品”的模糊坐标，结果排第 1 名给你吐出了一篇 `A6-LITE-2023` 或无关的网络科普——真正包含 `ORA-12541` 的那篇文档反而掉到了第 30 名开外！
2. **小租户查出“空气”**：新签约的 VIP 小租户刚传了 **10 篇机密合同**（占全库 100 万文档的 `0.001%`）。老板搜自己合同里的核心词，**`SELECT ... WHERE tenant_id = 999 ORDER BY embedding <=> $1 LIMIT 5;` 竟然只返回了 0 条结果！** 老板以为你把人家数据弄丢了！
3. **跨库同步噩梦**：隔壁团队早早独立搭了一套向量库，结果业务在 PG 里删了一条涉及 GDPR 注销或涉密下架的文档，向量库忘了同步删除——第二天 AI 机器人把**已删掉的绝密报价单**一字不差背给了竞争对手！

一句话记住这一篇的本质心法：**AI 检索从来不是“纯向量打天下”，生产级检索铁三角永远是 `关键词精确命中（BM25/FTS） + 向量语义召回（pgvector） + 强约束权限标量过滤（WHERE tenant_id/ACL）`——而 PostgreSQL 恰恰最擅长把这三件事拧进同一条 ACID 事务里！**

## 1. 混合检索（Hybrid Search）：为什么“向量 + 关键词”吊打单打独斗？

<DiagramSlot
  id="pgv-rag-01-why-hybrid"
  title="三类真实企业查询对比：纯关键词盲区 vs 纯向量盲区 vs 混合检索通吃"
  type="三行红绿对照矩阵图"
  goal="一秒看懂为什么大厂生产 RAG 几乎 100% 强制上混合检索，而不是盲信纯向量"
>

- **整体布局**：三行表格卡片，列头为「用户查询」「纯关键词（FTS/BM25）」「纯向量（Dense Embedding）」「混合检索（Hybrid）」。
- **核心元素与标注**：
  - **场景 1（意图/同义改写）**：“出差不带充电器的电脑” → 关键词：红叉（字面不重合，漏掉“超长续航轻薄本”）；向量：绿勾（秒中语义）；混合：绿勾（由向量腿兜底！）。
  - **场景 2（精确单号/专有名词）**：“`ERR_ECONNREFUSED`” / “`iPhone 16 Pro Max 256G`” → 关键词：绿勾（精确倒排秒锁！）；向量：红叉（专有名词语义稀疏、容易混成 `15 Pro` 或泛网络报错）；混合：绿勾（由关键词腿兜底！）。
  - **场景 3（混合长问句）**：“`PG 17` 的 `Vacuum` 内存上限改成什么结构了？” → 关键词：半勾（命中版本号但难理解“内存上限”意图）；向量：半勾（聊 Vacuum 泛泛而谈可能混进 PG 12 老文）；混合：**双绿勾（同时锁定 `PG 17` + 精准捞出 `TidStore Radix Tree` 段落！）**。
- **关键流向与高亮**：底部总结横幅：「关键词管 **“查准（精确符号）”**，向量管 **“查全（泛化语义）”**，两人天生互补！」

</DiagramSlot>

### 1.1 PG 里的关键词这一腿怎么搭？`tsvector` vs `pg_search`（真 BM25）

PG 原生自带全文检索类型 **`tsvector` + `GIN` 倒排索引**，不需要装插件就能用：
- **优点**：开箱即用、零运维成本；
- **两个诚实短板**：① 内置分词器不认中文（英文按空格切，中文要配合 `zhparser` / `pg_jieba` 或 **`pg_bigm`** 二元组切分！）；② 原生 `ts_rank / ts_rank_cd` 只算局域词频密度，**不是工业标准的 BM25 算法**（缺少全局逆文档频率 IDF——“的”“系统”这种烂大街高频词区分度不够，且缺少严格文档长度归一化）。
- **现代升级王牌**：如果团队想在 PG 里拿**媲美 Elasticsearch 的真 BM25 评分**，可以直接评估开源扩展 **`pg_search`（ParadeDB，底层内嵌 Rust `Tantivy` 搜索引擎）**！同样挂在 PG 事务里，既不用多维护一套 ES，又能跑出顶级 BM25！

### 1.2 核心难题：向量分 `[0, 1]` 和 BM25 分 `[0, 28]` 怎么相加？—— **RRF 倒数排名融合**

假设你分别用向量搜到了 Top-50，又用 BM25 搜到了 Top-50。新手第一反应是：“直接 `0.5 * 向量分 + 0.5 * BM25分` 不就行了？”

**一试就崩！** 因为：
- **量纲完全不可比**：余弦相似度紧紧挤在 **`0.65 ~ 0.85`** 之间（差 `0.05` 已经是天壤之别）；而 BM25 分数没有上界，有时候是 `1.2`，有时候是 **`34.8`**！直接相加，BM25 一脚就能把向量分踩成灰！
- 就算你做 Min-Max 归一化，不同查询的分数分布尖锐程度也完全不同（有时第一名遥遥领先，有时大家挤成一团），权重参数极难稳定。

于是工业界（Elasticsearch、OpenSearch、Weaviate、Azure AI Search、Supabase）几乎不约而同选用了极其简单、鲁棒、**完全无视原始分值量纲**的神公式——**RRF（Reciprocal Rank Fusion，倒数排名融合）**：

`RRF_score(文档 d) = 1 / (k + rank_vector(d)) + 1 / (k + rank_keyword(d))`

其中 **`k` 是平滑常数，论文与工程经典默认值取 `60`**！（只看**排第几名**，根本不看原始分是 `0.78` 还是 `34.8`！）

<DiagramSlot
  id="pgv-rag-02-rrf-pipeline"
  title="一条 SQL 跑通生产级混合检索：双路召回 → RRF 倒数排名融合 → 可选精排 → LLM"
  type="双路汇合流水线图"
  goal="彻底看懂 RRF 如何用名次倒数奖励“双料好学生”，以及 Bi-Encoder 粗召回 + Cross-Encoder 精排的经典两级架构"
>

- **整体布局**：左到右 4 个阶段，中间明显分叉成上下两条并行召回支路，再汇合到 RRF 融合块。
- **核心元素与标注**：
  - **阶段① 用户 Query**：`"PG 17 Vacuum 内存改进"`。
  - **阶段② 双路 Top-50 召回（同一条 PG SQL 的两个 CTE）**：
    - 上路 **`Semantic 语义腿`（`pgvector` HNSW）**：产出 `Doc B (#1)`, `Doc A (#2)`, `Doc C (#3)`...
    - 下路 **`Keyword 关键词腿`（`tsvector`/BM25 GIN）**：产出 `Doc D (#1)`, `Doc A (#2)`, `Doc E (#3)`...
  - **阶段③ `RRF 融合算分（k = 60）`**（列出真实手算对比！）：
    - **`Doc A`（双料第 2！）**：`1/(60+2) + 1/(60+2) = 0.0161 + 0.0161 = 0.0323` → **荣登总榜 #1！**
    - **`Doc B`（仅向量 #1，关键词未入榜）**：`1/(60+1) + 0 = 0.0164` → 总榜 #2。
    - **`Doc D`（仅关键词 #1，向量未入榜）**：`0 + 1/(60+1) = 0.0164` → 总榜 #3。
  - **阶段④ 可选精排（Cross-Encoder Reranker）**：把 RRF 选出的 **Top-20~30** 交给轻量交叉编码精排模型（如 `bge-reranker-v2-m3`，字字做全注意力交互比对，准得多但慢），最终截取最精华的 **Top-5** 塞进 LLM Prompt！
- **关键流向与高亮**：底部标绿色亮点：「为什么 `k=60` 这么妙？它**压扁了第 1 名和第 2 名的极端差距**，让同时在两路都靠前的“稳健文档”强势反超某一路偶然蒙对的偏科生！」。

</DiagramSlot>

### 1.3 可直接抄进生产项目的单条 PostgreSQL 混合检索 SQL

```sql
-- 假设 docs 表已有：tenant_id, is_deleted, content, embedding halfvec(1536), fts tsvector
-- 索引：HNSW (embedding halfvec_cosine_ops) + GIN (fts)
WITH semantic AS (
    SELECT
        id,
        ROW_NUMBER() OVER (ORDER BY embedding <=> $1::halfvec(1536)) AS rnk
    FROM docs
    WHERE tenant_id = $2
      AND is_deleted = false
    ORDER BY embedding <=> $1::halfvec(1536)
    LIMIT 50
),
keyword AS (
    SELECT
        id,
        -- 注：'simple' 分词器仅按空格与标点切词；中文长句生产环境应替换为 pg_jieba/zhparser 分词配置或改用 pg_bigm
        ROW_NUMBER() OVER (ORDER BY ts_rank_cd(fts, websearch_to_tsquery('simple', $3)) DESC) AS rnk
    FROM docs
    WHERE tenant_id = $2
      AND is_deleted = false
      AND fts @@ websearch_to_tsquery('simple', $3)
    ORDER BY ts_rank_cd(fts, websearch_to_tsquery('simple', $3)) DESC
    LIMIT 50
),
fused AS (
    SELECT
        COALESCE(s.id, k.id) AS id,
        -- 在经典无权 RRF 公式 1/(60+rank) 基础上，乘以可调的语义权重 $4 与关键词权重 $5（均默认 1.0）
        COALESCE(1.0 / (60 + s.rnk), 0.0) * $4
      + COALESCE(1.0 / (60 + k.rnk), 0.0) * $5
        AS rrf_score
    FROM semantic s
    FULL OUTER JOIN keyword k ON s.id = k.id
)
SELECT d.id, d.content, f.rrf_score
FROM fused f
JOIN docs d ON d.id = f.id
ORDER BY f.rrf_score DESC
LIMIT 10;
```

*(工程提醒：上面这条 SQL 真正能稳跑的前提是——`semantic` 那一路在加上 `WHERE tenant_id = $2` 之后，**不能返回 0 条或只返回 2 条！** 接下来我们就彻底攻克这个 `pgvector` 历史上最臭名昭著的难题！)*

## 2. 破解头号噩梦：`WHERE tenant_id = ?` 为何返回 0 条？

如果一个面试官问你“用过 `pgvector` 吗？聊聊踩过最深的一个坑”，能把 **`Post-filtering` 过度过滤返回 0 条** 以及 **`pgvector 0.8+ Iterative Index Scans`** 讲得明明白白，直接稳拿高级社招分！

### 2.1 三种过滤机制的生死对决

假设全库有 **100 万条文档**，其中大租户 A 占 50 万条，而小租户 B（`tenant_id = 999`）只有 **100 条（占比仅 `0.01%`）**！现在小租户 B 查 `WHERE tenant_id = 999 ORDER BY embedding <=> $1 LIMIT 10`。

<DiagramSlot
  id="pgv-rag-03-filter-nightmare"
  title="多租户过滤三大策略对比：Post-filtering（返回 0 条惨案）vs Pre-filtering vs pgvector 0.8+ 迭代扫描"
  type="三泳道图解对比图"
  goal="彻底看懂为什么旧版 pgvector 加上 WHERE 条件后会悄无声息丢光结果，以及迭代扫描如何优雅填补这个历史大洞"
>

- **整体布局**：横向三条泳道，画出同一批 100 万混合散点（灰色点=别家大租户 99.99%，鲜红星=当前小租户 B 仅 0.01%）。
- **核心元素与标注**：
  - **泳道 1：`Post-filtering`（旧版默认后过滤——惨案！）**：HNSW 盲目按全库语义距离先抓回 `ef_search = 40` 个点 → **画一个圈：里面全是 40 个灰点，红星一个都没进来！** → 交给 PG 上层执行 `WHERE tenant_id = 999` 过滤 → **最终输出：`0 rows`！（明明库里有 100 篇！！）**；就算强行把 `ef_search` 调到 1000，也极可能还是 0 条！
  - **泳道 2：`Pre-filtering`（先过滤再暴力扫——两极分化！）**：先用 `tenant_id` B-Tree 索引筛出这个租户的所有行，再逐一暴力算距离。对小租户 B（100 行）：**极快且 100% 精确！** 但换到大租户 A（50 万行）：**瞬间退化成 50 万行 Exact KNN 暴力扫（`500ms+` 炸裂）！**
  - **泳道 3：`Iterative Index Scans`（pgvector 0.8+ 迭代扫描——救星！）**：HNSW 图扫描变成**按需流式迭代器**！先扫第一批 40 个发现过滤完只剩 1 条红星？**不放弃！自动接着往外扩展下一圈图邻居继续搜，边搜边过滤**，直到**凑够 `LIMIT 10` 条红星**（或者触达安全上限 `hnsw.max_scan_tuples = 20000` 防止彻底扫爆全库）！
- **关键流向与高亮**：用绿色标出泳道 3 两种模式的区别：`strict_order`（严格保证距离有序、略慢） vs `relaxed_order`（允许极微小的乱序但更快，业务外层套一层 `ORDER BY` 重排 Top-10 即可！）。

</DiagramSlot>

### 2.2 `pgvector 0.8+` 迭代扫描标准写法

```sql
BEGIN;
-- 开启迭代扫描（relaxed_order 通常比 strict_order 吞吐更高，外层可再精排）
SET LOCAL hnsw.iterative_scan = relaxed_order;
-- 安全阀：避免某个条件真只有 2 条命中结果时，扫描器傻傻把 100 万个节点全爬一遍！
SET LOCAL hnsw.max_scan_tuples = 20000;

SELECT id, content, embedding <=> $1 AS dist
FROM docs
WHERE tenant_id = 999
  AND is_deleted = false
ORDER BY embedding <=> $1
LIMIT 10;
COMMIT;
```

*(同时，IVFFlat 也同样支持 `SET LOCAL ivfflat.iterative_scan = relaxed_order;` 与 `ivfflat.max_probes`！)*

### 2.3 多租户 SaaS 隔离的“三层梯度架构”（真实大厂做法）

千万别以为有了 Iterative Scan 就一劳永逸——如果某极小租户只有 50 条数据，但全库有 5000 万条，迭代扫到 `max_scan_tuples = 20000` 依然可能没凑齐！真实 SaaS 多租户必须按**体量分层治理**（防“吵闹邻居”）：

<DiagramSlot
  id="pgv-rag-04-multitenant-isolation"
  title="SaaS 多租户向量隔离三层演进：Iterative Scan → 分区/部分索引 → 物理 Schema/独立库"
  type="三阶规模演进架构图"
  goal="帮架构师从 10 个租户平滑扩展到 10 万个租户，既不建爆索引数量也不让小租户搜出空气"
>

- **整体布局**：从左到右三列递进卡片，顶部一条横向坐标轴标示「单租户数据占比与合规等级递增」。
- **核心元素与标注**：
  - **1. 共享表 + `Iterative Scan` + 复合过滤索引**（适合大量均衡中小租户）：所有租户一张表，小占比租户（极稀疏如 `<0.1%`）靠路由层自动提示走 `B-Tree(tenant_id)` Pre-filtering，中占比租户走 `HNSW Iterative Scan`！**优点：表和索引少，极省运维！**
  - **2. `LIST / HASH 分区` 或 `部分 HNSW 索引（Partial Index）`**（适合存在“少数巨无霸租户 + 海量小租户”的典型二八分布！）：给 Top 20 大客户单独开 `CREATE INDEX ... USING hnsw (embedding halfvec_cosine_ops) WHERE tenant_id = 42;`（或单独 List 分区），其他小租户落进 `DEFAULT` 共享分区！**红字警告：严禁给 10 万个小微租户各自建一张部分 HNSW 索引（10 万个文件句柄直接打崩 PG 元数据与内存！）。**
  - **3. 独立 Schema / 独立数据库实例**（适合银行/欧洲 GDPR 跨国大客户，硬性合规要求）：物理级隔离、一键 `DROP` 碎纸机式销毁、绝无越权和吵闹邻居，代价是运维调度复杂度上升（依赖路由层）。
- **关键流向与高亮**：底部贴一道**不可逾越的安全红线**：「**权限控制（RBAC / ACL / RLS）必须在检索前/检索内强行生效！** 绝不能先把无权查看的文档捞出来丢给 LLM，再叮嘱 LLM “如果用户没权限就别告诉他”——Prompt 注入 1 秒套出全部机密！」。

</DiagramSlot>

*(小陷阱提醒：PG 支持极其优雅的 **RLS（Row-Level Security，行级安全策略）** 给每个租户自动挂隐藏 `WHERE` 条件！但在 `pgvector` 里一定要测真实执行计划，因为 RLS 注入的函数/子查询同样会触发上面的过滤衰减问题，务必配合 `iterative_scan` 与 `LEAKPROOF`（防泄漏安全函数标记：避免条件被恶意重排先算而通过报错反推越权行内容）检查。)*

## 3. 企业级 RAG 全链路工程化与两个隐蔽线上事故

把数据库单点拓宽成一套完整能抗住流量的企业级 RAG（检索增强生成）链路，架构全貌长这样：

<DiagramSlot
  id="pgv-rag-05-rag-ingestion-arch"
  title="基于 PostgreSQL + pgvector 的企业级 RAG 双链路全景（异步摄入 + 在线检索）"
  type="全链路架构拓扑图"
  goal="打通业务增删改与向量同步的一致性闭环，标出最易引发数据库连接池打爆的致命反模式"
>

- **整体布局**：上下两条横向主干流。「上半部：文档异步摄入链路（Ingestion）」，「下半部：在线混合问答链路（Query / Streaming）」，中间横卧核心底座 **`PostgreSQL（业务表 + chunks + halfvec + tsvector/BM25 + 权限 ACL）`**。
- **核心元素与标注**：
  - **上路（异步摄入）**：`用户上传/修改文档` → `对象存储 (S3/OSS)` → `消息队列/任务队列` → `Worker 解析 + 语义分块 (Chunking) + Batch 调 Embedding API` → **单事务原子写入 PG**（同步删旧 chunks + 插新 chunks 与 `halfvec` 与 `tsvector`）。标注绿色亮点：**「文档删除/权限变更 = 1 条 ACID 事务秒生效，绝无跨库幽灵数据！」**
  - **下路（在线检索）**：`用户提问` → **（在开启 DB 事务之前！）调 Embedding API 得查询向量** → `PG 一条 SQL 跑 Hybrid Search + ACL 过滤 + RRF` → `可选 Reranker 精排 Top-5` → **（已归还 DB 连接！）** → `调 LLM 流式 SSE 返回前端`。
- **关键流向与高亮**：用两条刺眼红叉标出**头号连接池雪崩反模式**：**「严禁在 `BEGIN ... COMMIT` 数据库事务里发 HTTP 调用外部 Embedding / Rerank / LLM API！（外部接口慢 3~10 秒，瞬间把 PgBouncer 连接池全部占死、全站瘫痪！）」**

</DiagramSlot>

顺手记牢另外两个生产级高频暗雷：
1. **“幽灵旧块（Stale Chunks）”**：文档从 10 页改短成 3 页时，如果只做 `UPSERT` 没先清掉第 4~10 页的旧 `chunk`，AI 依然会把早已作废的旧条款当宝贝引述出来！标准做法：给文档记录 `doc_version` 或在同一个 PG 事务里先按 `doc_id` 清理旧 chunks 再批量插入新版本（若考虑高吞吐怕产生死元组，可按需异步批删或控制 `autovacuum_vacuum_scale_factor`）。
2. **文档被引用但无从溯源（无元数据）**：每个 `chunk` 行必须带齐 `doc_id`、`doc_title`、`page_number`、`section_path`、`updated_at`、`acl_role_ids`——这样前端才能画出让老板放心的**可点击原文引用角标**，并且支持按“只查最近 30 天文档”过滤！

## 4. 终极架构拷问：什么时候 `pgvector` 一把梭，什么时候拆分 Milvus / Qdrant / Elasticsearch？

面试官在最后 5 分钟最爱抛出的压轴系统设计题：**“你们现在用 `pgvector`，那到了什么阶段会考虑引入 Qdrant、Milvus 或 Elasticsearch？把利弊和账本给我算清楚。”**

<DiagramSlot
  id="pgv-rag-06-pgvector-vs-dedicated"
  title="pgvector 一把梭 vs 拆分专用引擎（Qdrant / Milvus / ES）：四维度架构决策树"
  type="决策树与复杂度对照图"
  goal="建立 全栈工程的清醒判断：90% 场景别过早拆分引入双写灾难，但也清楚看清拆分临界点与成本账"
>

- **整体布局**：左侧画「判断决策树（从顶向下 4 个分岔问号）」，右侧画「架构税天平：省下的向量查询耗时 vs 新增的跨系统运维与一致性税」。
- **核心元素与标注**：
  - **问 1：向量总数是否 `< 500万 ~ 1000万`（上 `halfvec`+BQ/DiskANN 可扩至 `3000~5000万`）？** → 是，继续看问 2；**否（迈向亿级~十亿级！）→ 指向 `Milvus / Qdrant 分布式集群`**。
  - **问 2：是否强依赖与业务表实时强一致（如删除/改权限必须毫秒可见、多表复杂 `JOIN`、防 GDPR 孤儿数据）？** → 是：**强推 `pgvector`！**
  - **问 3：公司是否本来就已重度运维 `Elasticsearch / OpenSearch` 集群（且有复杂中文分词/聚合分析/日志大盘）？** → 是：顺手利用 ES 的 **BM25 + Dense Vector 混合检索** 也很香，不必再造轮子（但仍需处理 PG→ES CDC 同步）。
  - **问 4：是否面临高并发 QPS（数千 QPS 向量检索）、计算与主业务数据库必须物理隔离防互相打崩（吵闹邻居）、需要多模态多向量/高级 Payload 分片路由？** → 是：**拆出 `Qdrant`（Rust 极致性能与过滤）或 `Milvus`（云原生存算分离扛亿级）**。
- **关键流向与高亮**：右侧天平标出最扎心的真实成本账：「**1 亿条 × 1536 维 `float32` ≈ `600GB` 纯向量、`~1TB` HNSW 内存**！如果硬放进 PG（主库 + 2 台 HA 同步备库 = **`3TB` 顶级云内存机**！），账单能让你当场辞职——此时独立存算分离/分层量化的专用引擎才真正划算！」。

</DiagramSlot>

用一张终极选型速查表收尾这一整套数据库对比：

| 维度 | `PostgreSQL + pgvector (+ pg_search)` | `Qdrant`（专用向量库） | `Milvus`（大规模向量库） | `Elasticsearch / OpenSearch` |
| :--- | :--- | :--- | :--- | :--- |
| **最佳规模甜点区** | **`< 500万~1000万`**（量化/DiskANN 可冲几千万） | 百万 ~ 数千万（极强过滤与高并发） | **千万 ~ 百亿级！** | 百万 ~ 亿级文档混合搜索 |
| **ACID 与业务一致性** | **满分！（单库单事务，零同步延迟）** | 需双写 / Outbox / CDC 同步 | 需双写 / Outbox / CDC 同步 | 需 Debezium/Canal CDC（NRT 近实时） |
| **复杂 SQL JOIN & 事务** | **原生无敌** | 不支持（仅 Payload JSON 过滤） | 不支持（标量过滤为主） | 不支持事务与复杂 JOIN |
| **原生混合搜索（BM25+向量）** | 配合 `tsvector` 或 **`pg_search`（ParadeDB）** | 原生支持 Dense + Sparse（如 SPLADE/BM25） | 支持 Dense + Sparse 混合 | **BM25 天花板** + 密集向量 HNSW |
| **运维复杂度（团队成本）** | **最低！（本来就有 PG）** | 中（Rust 单二进制易部署，但多套备份/同步） | 较高（分布式组件多：etcd/MinIO/Pulsar 等） | 较高（JVM GC / 分片 / 堆内存调优） |
| **独立扩缩容与计算隔离** | 弱（向量检索吃满 CPU/RAM 会连带拖慢订单写！） | **强** | **极强（存算分离、GPU 建索引）** | 强 |

> **一句绝佳的架构实战折中建议（很多大厂都在用！）**：
> **“主库 + 独立检索副本分离”**——即便你暂时不想上 Milvus/Qdrant，只要你的向量查起来开始抢业务订单主库的 CPU 和 `Shared Buffers`，**先拉一台专用的 PG 只读副本（或者独立逻辑复制出来的 Vector PG 实例）专门扛 RAG 检索！** 既保住了统一技术栈和低心智负担，又立刻隔离了“AI 重查询拖死下单交易”的连环故障！

## 5. 常见追问

- **第 1 问（Lv1 校招）**：做企业 RAG 知识库，为什么不能只用 `pgvector` 纯向量检索？怎么改进？
  - **回答思路**：纯向量对语义改写很强，但遇到精确型号（`A7-PRO-2025`）、订单号、错误码（`ORA-12541`）和专有名词会严重失焦。生产级必须上 **Hybrid Search 混合检索**：一边用 `tsvector` / `pg_search`（真 BM25 + 中文分词或 `pg_bigm`）抓字面精确命中，一边用 `pgvector` 抓语义相似，再通过 **RRF 倒数排名融合**合并 Top-K，条件允许最后叠加一层 **Cross-Encoder Reranker** 精排给 LLM。
- **第 2 问（Lv2 算法直觉）**：为什么混合检索不能直接把余弦相似度和 BM25 分数相加？RRF 公式怎么算？
  - **回答思路**：两者量纲、分布完全不可比（余弦在 `0~1` 挤得很紧，BM25 无上界可能飙到 `30+`），硬加会导致高方差那一路彻底主导结果。**RRF（`Σ 1 / (k + rank_i)`，`k` 默认 `60`）** 完全丢掉绝对分值只看排名，天生尺度无关，并且靠分母 `60` 平滑压制单一偏科生、奖励同时在两路都靠前的文档。
- **第 3 问（Lv2~Lv3 pgvector 深水杀手题）**：多租户知识库里，小租户明明上传了 10 篇文档，但执行 `WHERE tenant_id = 999 ORDER BY embedding <=> $1 LIMIT 5` 竟然返回 **0 条结果**！这是什么原因？怎么彻底解决？
  - **回答思路**：直击 **Post-filtering 过度过滤惨案**！默认 HNSW 先按全库距离抓出 `ef_search = 40` 个点，小租户只占全库 0.01% 时这 40 个点全被别家大租户占满，上层再 `WHERE tenant_id = 999` 过滤就全删光成 0 条了！解法按演进说三层：① **升级 `pgvector 0.8+` 开启 `SET LOCAL hnsw.iterative_scan = relaxed_order` 迭代扫描**（配 `max_scan_tuples` 安全阀防止扫描失控），边扩图边过滤直到凑够 K 条；② 若租户呈二八分布，给大租户建 **`LIST` 分区或部分 HNSW 索引（`WHERE tenant_id = ?`）**，极小租户走 B-Tree 预过滤 Exact Scan；③ 严苛合规大客户上独立 Schema 或物理库。
- **第 4 问（Lv3 生产工程防坑）**：在一个完整的 PG + pgvector RAG 接口里，有哪些容易把线上拖崩的工程反模式？
  - **回答思路**：重点抛三条血泪坑：① **严禁在 `BEGIN ... COMMIT` DB 事务里调外部 Embedding / Rerank / LLM HTTP 接口**，几秒钟的外部延迟会瞬间榨干 PgBouncer 连接池导致全站雪崩；② **权限 ACL 过滤必须强行下推到检索 SQL 里（千万不能捞出来交给 LLM 靠 Prompt 遮掩）**，防止 Prompt 注入越权泄密；③ 文档修改/缩短必须**同事务清旧块插新块**，防幽灵旧内容污染 AI 回答；再加一个加分项——向量检索流量大时记得与核心交易主库隔离（如专用 PG 副本）。
- **第 5 问（Lv3 架构终极权衡）**：什么时候你会坚持用 `pgvector`，什么时候拍板迁移到 Qdrant / Milvus / Elasticsearch？
  - **回答思路**：算三笔硬账——① **规模与内存账**：`< 500~1000 万`（或上 `halfvec` + 二值量化 / `pgvectorscale` 冲几千万）`pgvector` 毫无压力；迈向 **1 亿 × 1536 维**（光纯向量 600GB+、HNSW 约 1TB 内存×多副本 HA），单机 PG 账单炸裂，必须拆给存算分离/分布式集群（如 Milvus / Qdrant）；② **一致性与运维税**：强依赖 ACID 删权限毫秒生效、团队小不想维护 CDC/双写对账，死守 `pgvector`；③ **生态与并发隔离**：已重度维护 ES 做日志搜索就直接复用 ES 混合检索，或者超高 QPS 向量检索怕打死主交易库时果断拆分独立检索层！

---

> **恭喜你圆满通关「PostgreSQL + pgvector」六篇超深度全景实战！** 从 8KB 堆表物理槽位、`HOT` 优化、MVCC 行头与 32 位事务回绕救灾，到瑞士军刀索引、SSI 隔离、PgBouncer 调优，再到 AI 时代 Embedding 几何直觉、`halfvec`/二值量化、IVFFlat/HNSW、RRF 混合检索与多租户迭代扫描——你已经拥有一套从 **零基础直觉直通 一线实战大厂全栈架构师** 的完整关系库与向量检索心智地图！
>
> *后续阅读提示：在后续的「板块 04」中，你可以接着对比 Redis、Elasticsearch、ClickHouse 与 CDC 同步（Canal / Debezium），并在「板块 10」把本组知识与 SSE 流式传输串联成完整的「企业级 RAG 知识库全栈系统设计」。*
