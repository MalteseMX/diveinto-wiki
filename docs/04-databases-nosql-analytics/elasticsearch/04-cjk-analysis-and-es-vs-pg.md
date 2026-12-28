---
title: Elasticsearch 中文（CJK）分词、零停机重建与「PG 到底做不到什么」
description: 拆透中文分词（standard/ngram/IK/smart vs max_word/拼音/同义词）、零停机 Alias+Reindex 切流，以及 PostgreSQL 全文检索在真实生产中真正做不到的 6 件事。
---

# Elasticsearch 中文（CJK）分词、零停机重建与「PG 到底做不到什么」

> **阅读梯度**：`Lv2 社招进阶` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [ES 倒排索引与 Lucene](/04-databases-nosql-analytics/elasticsearch/01-inverted-index-and-lucene)、[BM25 与集群调优](/04-databases-nosql-analytics/elasticsearch/03-bm25-and-cluster-tuning) 与 [PostgreSQL 索引与 JSONB](/03-databases-relational/postgresql/03-indexes-jsonb-and-tuning)
> **核心内容**：
> 1. 为什么 ES 默认的 `standard` 分词器在中文场景下几乎等于“单字切碎废品”，**IK（`ik_smart` vs `ik_max_word`）、Edge N-Gram、拼音与同义词**该怎么组合搭配（附完整 JSON 定义）；
> 2. 索引一旦上线后发现分词规则写错了，为什么不能原地改 `mapping`，**Alias 别名双索引 + Reindex 零停机无缝切换**的标准 SOP；
> 3. **PostgreSQL + `pg_trgm` / `zhparser` / `pg_search` 已经很强了，到底哪 6 件硬事是 PG 真正做不到（或代价高到离谱）、必须上 ES 的？**

## 0. 为什么资深面试官总爱问「PG 这么强，干嘛还用 ES？」

近几年很多技术文章都在喊“Just use Postgres! 砍掉 Elasticsearch！”。如果你在面试里跟着喊口号“ES 太重了，PG 都能替代”，面试官立刻会反问你三个灵魂拷问：
- “中文搜 `蓝牙降噪耳机` 时，用户只打了 `降噪耳`，你的 PG `tsvector` 能召回吗？能做拼音首字母 `lyjzej` 和错别字容错吗？”
- “商品库每天 2 亿次查询，同时要算 **品牌×价格段×发货地×评分 4 维度分面计数（Facets）**，还能扛住双 11 流量不拖垮交易主库吗？”
- “我们要给全站 5000 万条文章改中文分词词典并重算倒排权重，**不能停机一秒钟**，你在 PG 里怎么零锁表完成？”

反过来，如果你的业务只有 50 万条后台订单要按手机号/公司名模糊搜，你还非要运维一套 3 节点 64GB 内存的 ES 集群，面试官同样会觉得你**过度设计、不会算 ROI（投入产出比）**。

这一篇就把 **CJK 中文分词工程实战** 和 **PG vs ES 真实能力边界** 一次性讲透。

## 1. 中文（CJK）分词深度解剖：为什么默认分词会灾难翻车？

英文天然靠**空格**划词（`"wireless noise cancelling"` → 3 个清晰词项）。中文没有空格，ES 默认的 `standard` 分词器遇到 `"南京市长江大桥"` 时，只能粗暴地把每个汉字**单个切开**：`南 | 京 | 市 | 长 | 江 | 大 | 桥`。

这会直接引发两个严重事故：
1. **召回灾难（搜不准）**：搜 `"南京"` 只能碰运气靠位置短语；搜 `"市长"` 会莫名其妙匹配到 `"南京市 / 长江大桥"`！
2. **倒排膨胀（性能差）**：高频单字（的/是/在/人/大/小）的倒排链表长达数百万，交集求算极慢。

<DiagramSlot
  id="es-cjk-01-analyzer-pipeline"
  title="Elasticsearch 中文分词（Analyzer）三段流水线与四类分词器对比"
  type="流水线对比图"
  goal="直观对比 standard 单字切碎、ik_max_word 索引全切、ik_smart 查询精准切、ngram 子串匹配的真实产出"
>
- **整体布局**：上方为一条水平三段流水线（`Character Filters 字符过滤（去HTML/繁简转换）` → `Tokenizer 分词器` → `Token Filters 词元过滤（转小写/停用词/同义词/拼音）`）；下方为 4 行直观词元卡片对比同一句输入 **`"南京市长江大桥"`**（及 **`"降噪耳机"`**）的切词结果。
- **核心元素与标注**：
  - `standard`：`[南][京][市][长][江][大][桥]`（红框：召回垃圾多）
  - `ik_max_word`（**写入索引推荐**）：`[南京市][南京][市长][长江大桥][长江][大桥]`（绿框：穷尽切分保召回）
  - `ik_smart`（**用户搜索推荐**）：`[南京市][长江大桥]`（蓝框：粗粒度切分保精度）
  - `edge_ngram / ngram`（**前缀联想/子串**）：`[降][降噪][降噪耳][降噪耳机]`（琥珀框：索引膨胀 3~5 倍，慎用于大正文）
- **关键流向与高亮**：右下角高亮黄金口诀：**“写入用 `ik_max_word` 铺全，搜索用 `ik_smart` 狙准！”**
</DiagramSlot>

### 1.1 生产级中文搜索 Mapping 黄金组合（多字段 Multi-fields）

下面这份多字段 Mapping 配置直观展示了如何把细粒度分词、同义词、拼音与前缀联想挂在同一字段下（*注：下例为方便阅读写进了 `//` 注释，仅 Kibana Dev Tools 直接支持；若用 `curl` 或脚本导入 JSON，请先去掉 `//` 注释*）：

```json
PUT /products_v2
{
  "settings": {
    "analysis": {
      "tokenizer": {
        "edge_ngram_tok": {
          "type": "edge_ngram",
          "min_gram": 1,
          "max_gram": 10,
          "token_chars": ["letter", "digit"]
        }
      },
      "filter": {
        "pinyin_filter": {
          "type": "pinyin",
          "keep_first_letter": true,
          "keep_full_pinyin": true,
          "keep_original": false,
          "remove_duplicated_term": true
        },
        "my_synonyms": {
          "type": "synonym_graph",
          "synonyms_path": "analysis/synonyms.txt",
          "updateable": true
        }
      },
      "analyzer": {
        "my_pinyin": {
          "tokenizer": "ik_smart",
          "filter": ["pinyin_filter", "lowercase"]
        },
        "edge_ngram_idx": {
          "tokenizer": "edge_ngram_tok",
          "filter": ["lowercase"]
        },
        "ik_synonym_search": {
          "tokenizer": "ik_smart",
          "filter": ["lowercase", "my_synonyms"]
        }
      }
    }
  },
  "mappings": {
    "properties": {
      "title": {
        "type": "text",
        "analyzer": "ik_max_word",        // 写入时细粒度全切，绝不漏召回
        "search_analyzer": "ik_synonym_search", // 查询时粗粒度切分 + 可热更同义词
        "fields": {
          "keyword": { "type": "keyword", "ignore_above": 256 }, // 精确排序/聚合
          "pinyin":  { "type": "text", "analyzer": "my_pinyin" }, // 搜 lyjzej 命中
          "ngram":   { "type": "text", "analyzer": "edge_ngram_idx", "search_analyzer": "standard" } // 写入按前缀切 1~10 字，查询时用 standard 按单字/空格切分并建议配合 operator: "and" 匹配前缀，防止把输入再切碎扩张
        }
      }
    }
  }
}
```

### 1.2 线上高频 3 个 CJK 暗坑

1. **新词/专有名词切碎（如 `"鸿蒙智行"`、`"黑神话悟空"`）**：IK 默认词典不认识当年新词！生产必须在 `config/analysis-ik/IKAnalyzer.cfg.xml` 里配置**热更新远程词典**（`remote_ext_dict` 挂一个 HTTP 接口返回每行一个词的文本，配合 `ETag`/`Last-Modified` 实现每分钟无重启增量拉取）：
   ```xml
   <properties>
     <comment>IK Analyzer 扩展配置</comment>
     <entry key="remote_ext_dict">http://dict.internal/ik/hotwords.txt</entry>
   </properties>
   ```
   - **冷知识坑**：IK 热更新词典只对**后续新写入的文档**生效！已经建好倒排的老文档不会自动重分词，必须靠下文讲的 **Reindex** 或 `_update_by_query` 刷新。
2. **同义词陷阱（`synonym` vs `synonym_graph`）**：
   - 把 `"手机, 智能手机"` 配在 `index` 阶段，每次加同义词都要重建整张索引；
   - 配在 `search` 阶段配合 **`synonym_graph`** 过滤器（能正确处理多词同义词的位置偏移），改完词表后只需要 `POST /idx/_reload_search_analyzers` 即可秒级生效！
3. **中英文混排与大小写（如 `"iPhone16ProMax"` / `"C++面试"`）**：标准分词器经常把 `+`、`#` 吞掉，导致搜 `C++` 和搜 `C` 结果一样！解决：在 `char_filter` 里用 `mapping` 把 `C++ => cplusplus`、`C# => csharp` 提前保护下来。

## 2. 索引改错分词器怎么办？零停机 `Alias + Reindex` 标准 SOP

**铁律**：ES 索引一旦创建，已有字段的 `analyzer` 和核心类型**严禁原地修改**（底层 Lucene Segment 是不可变的）。生产标准做法是永远**不让业务代码直连物理索引名**，而是永远读写**别名（Alias）**：

<DiagramSlot
  id="es-cjk-02-alias-zero-downtime-reindex"
  title="ES 零停机改分词/改 Mapping 标准 SOP：Alias 原子切换与双写增量追平"
  type="时序演练图"
  goal="看懂线上几亿条文档在不中断一毫秒读写的条件下，怎么安全完成分词器升级与数据回填"
>
- **整体布局**：从左到右 4 个阶段，上方是业务读写流量（永远只认别名 `products_read` / `products_write`），下方并行展示旧物理索引 `products_v1` 和新物理索引 `products_v2`。
- **核心元素与标注**：
  1. **建新索引**：按新分词/词典建好 `products_v2`（写入前先调低 `refresh_interval=-1`、`number_of_replicas=0` 提速 5 倍）；
  2. **开启双写 + 全量回填**：新数据同时写 `v1` 和 `v2`（或通过 Canal/Kafka 位点暂存增量）；老数据跑 `_reindex?wait_for_completion=false` 异步搬进 `v2`；
  3. **追平校验**：恢复 `refresh_interval=1s` 与副本，比对 `v1/v2` 文档数与核心检索 Case Top-10；
  4. **原子切流**：单次 `POST /_aliases` 同时 `remove v1` + `add v2`（毫秒级原子切换），观察 24h 无异常再删 `v1` 回滚兜底。
- **关键流向与高亮**：绿色标注原子切流时刻，琥珀色标注“保留 `v1` 24 小时 = 随时 1 秒无损回滚”。
</DiagramSlot>

```json
POST /_aliases
{
  "actions": [
    { "remove": { "index": "products_v1", "alias": "products_read" } },
    { "add":    { "index": "products_v2", "alias": "products_read" } }
  ]
}
```

## 3. PostgreSQL 到底真正做不到 ES 的哪 6 件事？

先说公道话：**PG 真的很强**。装上 `pg_trgm`（按每 3 个连续字符切块建 GIN 索引，直接加速 `LIKE '%降噪%'`）、内置 `tsvector` + 中文分词插件 `zhparser`/`pg_jieba`，或者新一代 Rust 扩展 **`pg_search`（ParadeDB，内置 Tantivy 倒排 + BM25）** 后，中小规模（千万行以内、并发 QPS 几百以内）完全可以省掉一套 ES 运维！

但是，当数据量、查询维度和可用性跨过阈值后，下面这 **6 件硬事是 PostgreSQL 架构基因决定它真正做不到（或代价高到离谱）的**：

<DiagramSlot
  id="es-cjk-03-es-vs-pg-boundary"
  title="PostgreSQL vs Elasticsearch 六维能力边界雷达/对照图"
  type="六维对照图"
  goal="面试被问“为什么不全放 PG 里”时，拿出硬核底层原因而非泛泛而谈“ES 搜索快”"
>
- **整体布局**：左右双栏 6 行硬核对比（维度 / PG 真实边界 / ES 架构原生优势），每行标注场景阈值红线。
- **核心元素与标注**：
  1. **CJK 搜索生态与打分管道**：PG 扩展生态碎片化、难热更词典/拼音/模糊编辑距离（Fuzzy）；ES 原生 Analyzer 链 + BM25 + `function_score` 业务加权 + Highlight 高亮。
  2. **高维分面聚合（Facets）**：PG `GROUP BY` 走堆表扫描/行存临时聚合易飙 I/O；ES 列式 **DocValues** 缓存 + 并发分片归并毫秒算 10 维度分面。
  3. **多节点分布式水平扩展**：PG 单主写瓶颈，分片需 Citus/应用层改造且跨分片全局 BM25 TF/IDF 难一致；ES 原生 Sharding 自动分散写入与查询并归并。
  4. **MVCC 表膨胀 vs 不可变段**：PG 频繁更新/删大文本索引会引发死元组（Dead Tuples）与 GIN 索引膨胀 + Autovacuum 抖动；ES 追加写不可变 Segment + 后台 Merge。
  5. **日志/时序冷热分层（ILM）**：PG 全库放同构 SSD，百 TB 日志存储账单爆炸；ES Hot-Warm-Cold-Frozen 原生自动迁往 S3 廉价对象存储并可按需搜。
  6. **隔离核心交易主库**：PG 若把重搜索/大聚合混在交易库上，一个慢查询拖垮全站下单连接池；ES 独立集群天然物理隔离，挂了也不阻断下单！
- **关键流向与高亮**：底部附一句话金句：“**主交易存真相（PG/MySQL），复杂检索与分面读投影（ES），中间用 CDC 异步最终一致！**”
</DiagramSlot>

### 3.1 什么时候千万别上 ES？（反过来也能答出成熟度）
- 数据量 `< 1000 万行`、仅需后台管理列表的简单关键词 `LIKE` / `pg_trgm` 检索；
- **强事务一致性要求**：用户改完状态下一毫秒必须 100% 搜到最新值（ES 是 NRT 近实时，默认 1 秒 `refresh` 延迟，强一致业务直接查 PG 主库！）；
- **高频原地 `UPDATE` 单个计数器（如点赞数、库存）**：ES 更新本质是“标删旧文档 + 重写整篇新文档”，频繁小字段更新会产生大量垃圾 Segment 把 CPU 拖死，应存 PG/Redis。

## 4. 常见追问

- **第 1 问（社招）**：中文搜索在 ES 里如果直接用默认分词会出什么问题？生产怎么配？
  - *答法脉络*：点破 `standard` 单字切分导致召回噪声与高频单字慢查询 → 引出 **`ik_max_word` 写入 + `ik_smart` 查询**黄金组合 → 补上 `fields` 多字段挂 `keyword`、`pinyin`、`edge_ngram`，以及热更新词典和 `synonym_graph` 放 `search_analyzer` 热重载。
- **第 2 问（社招进阶）**：线上 2 亿条商品索引发现分词器写错了，怎么不中断业务修好？
  - *答法脉络*：明确 Lucene Segment 不可变不能原地改 → 走 **Alias 原子切流 SOP**（建 `v2` 关副本提速 → 双写/CDC 记位点 → 异步 `_reindex` 回填 → 校验数与 Top-10 → `_aliases` 原子 `remove+add` → 保留 `v1` 兜底回滚）。
- **第 3 问（架构进阶）**：现在 PG 有 `pg_trgm`、`zhparser` 和 ParadeDB `pg_search`，为什么大厂还是离不开 Elasticsearch？
  - *答法脉络*：先肯定 PG 在中小规模下能砍掉 ES 降复杂度（展示不盲从、懂 ROI）；再逐一摆出 PG 在架构上真正做不到的 6 件事：**多节点原生分片水平扩展与全局 BM25 归并、DocValues 列式高维分面聚合、完整 CJK/拼音/纠错/高亮/重打分 DSL 生态、冷热分层 ILM 降百 TB 成本、规避 GIN 膨胀与 Autovacuum 抖动、以及核心交易库的物理故障隔离**。最后补一句“PG 做真相源、ES 做 CDC 读投影，且强一致/高频小字段更新不进 ES”。
