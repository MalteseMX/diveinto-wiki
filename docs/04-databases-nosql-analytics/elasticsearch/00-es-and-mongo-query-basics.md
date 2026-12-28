---
title: Elasticsearch & MongoDB 零基础查询入门：DSL、match vs term 与聚合管道
description: 零基础一次打通非关系型 JSON 查询手感！上半篇吃透 ES 7/8 去 Type 概念、dynamic 映射翻车坑、match vs term 分词大小写血泪坑、bool 四兄弟（filter 自动缓存）与 aggs 聚合；下半篇吃透 MongoDB CRUD、忘记 $set 整文档覆盖坑与 6 阶段聚合管道逐阶变换（附 SQL/ES/Mongo 横向速查）。
---

# Elasticsearch & MongoDB 零基础查询入门：DSL、match vs term 与聚合管道

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议了解基础 SQL 查询概念（可先读 [零基础 SQL 核心实战入门](/03-databases-relational/mysql/01-sql-basics-and-execution-order)）
> **核心内容**：
> - 既然已经会写 SQL 了，为什么还要分别面对 **Elasticsearch（ES）** 和 **MongoDB** 两套长得像 JSON 的查询语法？它们各自的“甜点区”在哪里？
> - **ES 头号新手血泪坑**：为什么对着 `"brand": "Apple"` 用 `term` 查 `"apple"` 返回 0 条，对着 `"title": "Apple iPhone 16"` 用 `term` 查 `"Apple"` 竟然**也返回 0 条**？
> - ES `bool` 查询四兄弟（`must` / `should` / `must_not` / `filter`）谁算相关性分、谁能自动缓存提速？`aggs` 聚合怎么平替 SQL `GROUP BY`？
> - **MongoDB 两大新手大坑**：更新时忘记写 `$set` 会发生什么惨剧？以及如何像搭工厂流水线一样，用 **6 阶段聚合管道**（`$match → $unwind → $group → $lookup → $project → $sort/$limit`）把嵌套订单数组算出销售报表！

## 0. 都会 SQL 了，为什么还要学两套 JSON 查询？

假设你的电商后台已经用 MySQL 稳稳扛住了下单和账务。很快产品经理提了两个需求，MySQL 当场皱起了眉头：
1. **“做个淘宝级搜索框”**：用户搜 `"苹果 拍照 手机"`，标题里写的是 `"Apple iPhone 16 Pro 超清影像智能手机"`——MySQL 的 `LIKE '%苹果%'` 既找不到同义/拆词，又全表扫盘慢成蜗牛，还不能按相关性打分排序！→ **这归 Elasticsearch 管。**
2. **“商品属性千奇百怪、订单里套多层数组”**：T 恤有尺码颜色，笔记本有显卡刷新率，护肤品有成分——在 MySQL 里要么建 200 列大宽表，要么拆 6 张表天天 `JOIN`。→ **这归 MongoDB 管。**

这两位明星工具都抛弃了纯文本 SQL，改用 **JSON 风格** 写查询，但在心智上截然不同：
- **Elasticsearch DSL（Domain Specific Language）** 像一张 **“自带打分引擎的搜索表单”**：既管“有没有匹配”，也管“哪一条排最前面（`_score`）”。
- **MongoDB Query & Aggregation Pipeline** 像一条 **“加工 JSON 文档的工厂流水线”**：上一道工序吐出的文档直接流进下一道工序继续筛、拆、算、拼。

*(注：下文所有 HTTP/ES 返回与 MongoDB 输出均为“基于上文示例文档的预期返回示意”，并非实机抓取日志；你可以在本地 Docker 起的 ES 8.x 与 MongoDB 7.x 容器里逐条复现。)*

## 1. 上半篇：Elasticsearch 零基础概念与 DSL 实战

### 1.1 ES vs MySQL 概念映射（顺手拍碎过时教材！）

| 概念层级 | MySQL 关系型数据库 | Elasticsearch（**ES 7/8 现代版**） | 大白话一句话翻译 |
| :--- | :--- | :--- | :--- |
| 数据集合 | Table（表） | **Index（索引）** | 装同一类商品/日志的集合（注意：名词叫索引，其实类似一张表！） |
| 历史废除概念 | （无） | ~~Type（类型）~~ | **ES 7.x 废弃、ES 8.x 彻底移除！统一只用 `_doc`！** |
| 一条记录 | Row（行） | **Document（文档）** | 一条完整的 JSON 对象，例如一件商品 |
| 一个属性 | Column（列） | **Field（字段）** | JSON 里的键值，例如 `"price": 5999` |
| 结构定义 | Schema（表结构） | **Mapping（映射）** | 规定每个字段是什么类型、**要不要分词**！ |

> **避坑提醒**：如果你在网上搜到十年前的博客还在写“ES 的 Index 等价于 Database、Type 等价于 Table”，直接关掉！在现代 ES 7/8 中，一个 Index 就是一类实体集合（相当于 MySQL 的 Table），HTTP 路径统一写 `/{index}/_doc/{id}`。

### 1.2 先建好 `Mapping`——千万别被 `dynamic` 自动映射坑哭！

ES 允许你“不先建表直接往里插 JSON”，这就是所谓的 **`dynamic: true`（动态自动映射）**。新手觉得真省心，结果上线第一周就翻了大车：
- 第 1 条日志写入 `{"code": "2026-12-01"}`（某个业务字段碰巧长得像日期），ES 热情地帮你猜成 **`date`** 类型！
- 两天后第 2 条日志写入 `{"code": "ERR_TIMEOUT"}`，ES 立刻拒写报 `failed to parse field [code] of type [date]`——**整个日志采集链路当场卡死！**
- 或者第 1 条日志 `{"status": 200}` 猜成 `long`，第 2 条变成 `"200"`，类型又撞车！
- 更常见的是：不显式声明 `Mapping`，ES 会把**每一个普通字符串**都默认建出 `text` + `.keyword` 两份索引（**存储体积平白膨胀！**）。

**生产铁律**：业务核心索引一律 **显式先建 `Mapping`**，并把 `dynamic` 设成 `false`（忽略未知新字段）或 `strict`（未知字段直接报错拦截脏数据）。

下面建一张「星河商城」商品索引 `products`（重点盯紧 **`title` 是 `text` 类型**，而 **`brand` 是 `keyword` 类型**）：

```json
PUT /products
{
  "mappings": {
    "dynamic": "strict",
    "properties": {
      "title":   { "type": "text" },
      "brand":   { "type": "keyword" },
      "price":   { "type": "integer" },
      "stock":   { "type": "integer" },
      "on_sale": { "type": "boolean" },
      "tags":    { "type": "keyword" }
    }
  }
}
```

*(中文生产项目通常会在 `title` 上额外指定中文分词器如 `"analyzer": "ik_max_word"` 与 `"search_analyzer": "ik_smart"`，详见下一篇 [倒排索引与 Lucene 底层](/04-databases-nosql-analytics/elasticsearch/01-inverted-index-and-lucene)。这里先用默认 `standard` 分词器把英文/大小写规则彻底看透！)*

### 1.3 CRUD 与批量写 `_bulk`

```json
# 写入/覆盖文档（指定 ID 用 PUT）
PUT /products/_doc/1
{ "title": "Apple iPhone 16 Pro 256G", "brand": "Apple", "price": 7999, "stock": 50, "on_sale": true, "tags": ["5G", "旗舰"] }

# 批量写入剩余 4 条（生产写 ES 严禁一条一条调接口，一律打包 _bulk！每条占两行：元数据行 + 数据行）
POST /products/_bulk
{"index":{"_id":"2"}}
{"title":"Apple MacBook Air M4 16G","brand":"Apple","price":8999,"stock":20,"on_sale":true,"tags":["轻薄本"]}
{"index":{"_id":"3"}}
{"title":"Huawei Pura 70 Ultra","brand":"Huawei","price":6999,"stock":0,"on_sale":true,"tags":["5G","拍照"]}
{"index":{"_id":"4"}}
{"title":"Apple iPhone 15 Case","brand":"Other","price":99,"stock":500,"on_sale":true,"tags":["配件"]}
{"index":{"_id":"5"}}
{"title":"Xiaomi 15 Pro","brand":"Xiaomi","price":5299,"stock":30,"on_sale":false,"tags":["5G","旗舰"]}

# 按 ID 查单条 / 局部更新 / 删除（语法演示；下文查询均基于上面 5 条初始未改动的文档）
GET /products/_doc/1
POST /products/_update/1
{ "doc": { "price": 7499 } }
DELETE /products/_doc/5
```

*(注意：`GET /products/_doc/1` 直接按主键读取是实时拿最新数据；而下面用 `_search` 搜索时，新写入的数据通常要等默认 1 秒 `refresh` 后才能搜到——这就是 ES 的近实时 NRT 特性！)*

### 1.4 头号新手血泪坑：`match`（会分词）vs `term`（不分词精确匹配）！

假设现在索引里躺着 `"id": 1`（`title = "Apple iPhone 16 Pro 256G"`, `brand = "Apple"`）。新手最常被气到拍桌子的一幕发生了——同样查“苹果”，有人查出 3 条，有人查出 0 条！

<DiagramSlot
  id="search-base-01-es-match-vs-term"
  title="ES 写入分词 + 查询分词：为什么 term 查 text 大写 'Apple' 会返回 0 条？"
  type="双通道对比流转图"
  goal="一图根治 ES 面试与开发最高频坑——彻底分清 text vs keyword 字段遇上 match vs term 的四种命运组合"
>

- **整体布局**：左侧为「写入阶段（Index Time）」，把文档 `1` 分成上下两条管道：`title (text)` 和 `brand (keyword)`；右侧为「查询阶段（Query Time）」，分别展示 `match` 和 `term` 敲门比对的结果。
- **核心元素与标注**：
  - 上方管道 `title (text)`：经过 **`standard` 分词器**，不仅按空格切开，还**强制全部转小写！** → 倒排字典里存的词项是 **`"apple"`、`"iphone"`、`"16"`、`"pro"`、`"256g"`**（没有大写的 `"Apple"`！）。
  - 下方管道 `brand (keyword)`：**跳过分词器，原样保存！** → 倒排字典里存的是 **`"Apple"`**（首字母大写还在！）。
  - 右侧 4 个碰撞检测气泡：
    1. `match` 查 `title` 搜 `"Apple"` → 查询词也被分词转小写 `"apple"` → **撞中 `"apple"` → 命中 3 条！（绿勾）**
    2. **`term` 查 `title` 搜 `"Apple"`** → 查询词不分词保持 `"Apple"` → 字典里只有小写 `"apple"` → **红叉：0 条！**
    3. `term` 查 `brand` 搜 `"Apple"` → 保持 `"Apple"` → 撞中原样 `"Apple"` → **命中 2 条！（绿勾）**
    4. **`term` 查 `brand` 搜 `"apple"`** → 保持 `"apple"` → 字典里只有大写 `"Apple"` → **红叉：0 条！**
- **关键流向与高亮**：底部醒目总结铁律：**`match` 专配 `text`（模糊全文搜）；`term` 专配 `keyword`/数字/布尔（精确值匹配，大小写必须一模一样！）。**

</DiagramSlot>

用一张表把 4 种组合结果锁死在脑海里（基于上文 5 条未删除商品数据演示）：

| 查询写法 | 字段类型 | 查询词如何处理 | 倒排表里实际存了什么 | 预期命中条数 |
| :--- | :--- | :--- | :--- | ---: |
| `match: { title: "Apple" }` | `text` | 分词+转小写 → `"apple"` | `"apple"` | **3 条**（id 1, 2, 4） |
| `term: { title: "Apple" }` | `text` | **不处理** → `"Apple"` | `"apple"` | **0 条！（大坑！）** |
| `term: { brand: "Apple" }` | `keyword` | **不处理** → `"Apple"` | `"Apple"` | **2 条**（id 1, 2） |
| `term: { brand: "apple" }` | `keyword` | **不处理** → `"apple"` | `"Apple"` | **0 条！（大坑！）** |

*(顺便提示：如果你既想要对 `title` 做全文搜索，又偶尔想对 `title` 做完全相等精确匹配或排序聚合，就在 Mapping 里用 **`fields`** 多字段特性挂一个 `title.keyword`！)*

### 1.5 `bool` 复合查询四兄弟：用好 `filter` 让查询快出几倍！

真实搜索框很少只有一个条件。比如用户同时输入：“搜 `iPhone`，最好是 `旗舰` 标签，不要 `配件`，而且**必须已上架、价格在 5000~9000 元、有库存**”。ES 用 **`bool`** 组合这四类条件：

<DiagramSlot
  id="search-base-02-es-bool-four-clauses"
  title="ES bool 复合查询四兄弟：相关性算分 vs 不算分自动缓存（BitSet）"
  type="四宫格逻辑图"
  goal="彻底明白为什么上架状态、价格区间、品牌筛选必须放进 filter 而不是全塞进 must"
>

- **整体布局**：2×2 四宫格卡片分别对应 `must`、`should`、`must_not`、`filter`，右侧汇总出「是否过滤文档」「是否参与 `_score` 算分」「能否自动走 Filter 缓存」三项徽章。
- **核心元素与标注**：
  - **`must`（必须满足，类似 SQL `AND`）**：参与过滤 + **算分** + 不走缓存。适合：“用户输入的搜索关键词 `match: title`”。
  - **`should`（最好满足，类似 SQL `OR`）**：满足则**加分提权** + 不走缓存。红字提醒坑点：**如果同一级同时存在 `must` 或 `filter`，`should` 默认 `minimum_should_match = 0`（不满足也能被返回，只影响排位）！**
  - **`must_not`（必须排除，类似 SQL `AND NOT`）**：参与过滤 + **不算分** + **自动缓存！**
  - **`filter`（必须满足，精准过滤上下文）**：参与过滤 + **不算分（跳过复杂 BM25 公式）** + **自动缓存热条件位图（BitSet Cache）！**
- **关键流向与高亮**：把 `filter` 和 `must_not` 标上绿色闪电图标 **`高频精确过滤首选！`**，提醒新人“把 `on_sale=true`、`price range` 放进 `must` 就是白白浪费 CPU！”

</DiagramSlot>

```json
GET /products/_search
{
  "query": {
    "bool": {
      "must": [
        { "match": { "title": "iPhone" } }
      ],
      "should": [
        { "term": { "tags": "旗舰" } }
      ],
      "must_not": [
        { "term": { "tags": "配件" } }
      ],
      "filter": [
        { "term": { "on_sale": true } },
        { "range": { "price": { "gte": 5000, "lte": 9000 } } },
        { "range": { "stock": { "gt": 0 } } }
      ]
    }
  }
}
```

**基于上文 5 条初始示例文档的预期返回示意**：
- `id=4（iPhone 15 Case）` 虽然标题含 `iPhone`，但被 `must_not: 配件` 和 `filter: price` 双双踢出。
- **最终仅精确命中 `id=1（Apple iPhone 16 Pro 256G）`**（且因为带了 `旗舰` 标签，`should` 还会给它额外加相关性分数！）。

*(5 号 `Xiaomi` 因 `on_sale: false` 和标题无 `iPhone` 被淘汰。如果想实现“必须满足 `on_sale=true` 且（`brand=Apple` **或** `brand=Huawei`）”，记得给 `bool` 加上 `"minimum_should_match": 1`！)*

### 1.6 `aggs` 聚合分析：ES 版的 `GROUP BY` + `SUM/AVG`

电商左侧筛选栏常见“Apple (2) / Huawei (1) / Other (1)”，还要顺带算出每个品牌的平均价格。ES 的 **`aggs`**（Aggregations）由两部分搭档完成：
- **桶聚合（Bucket，类比 `GROUP BY`）**：如 `terms`（按词分桶）、`range`（按价格区间分桶）、`date_histogram`（按天/小时分桶）。
- **指标聚合（Metric，类比 `AVG/SUM/MAX`）**：如 `avg`、`sum`、`max`、`cardinality`（去重计数，底层类似 HyperLogLog）。

```json
GET /products/_search
{
  "size": 0,
  "query": {
    "bool": {
      "filter": [{ "term": { "on_sale": true } }]
    }
  },
  "aggs": {
    "by_brand": {
      "terms": { "field": "brand", "size": 10 },
      "aggs": {
        "avg_price": { "avg": { "field": "price" } },
        "total_stock": { "sum": { "field": "stock" } }
      }
    }
  }
}
```

**关键性能小细节**：第一行的 **`"size": 0`**！如果你只想要统计报表、不需要展示具体的商品明细行，一定加上它——ES 就不用辛苦拉取并组装 `hits` 文档列表，大幅节省内存与网络带宽！

**基于上文 5 条初始示例文档的预期返回示意（5 号因 `on_sale: false` 被过滤）**：
- `Apple` 桶：`doc_count: 2`、`avg_price: 8499`（`(7999+8999)/2`）、`total_stock: 70`
- `Huawei` 桶：`doc_count: 1`、`avg_price: 6999`、`total_stock: 0`
- `Other` 桶：`doc_count: 1`、`avg_price: 99`、`total_stock: 500`

*(如果想把聚合跑在 `text` 字段上，ES 会直接报错或触发极其危险的内存爆炸——原因详见下一篇 `DocValues` vs `FieldData`！)*

## 2. 下半篇：MongoDB 零基础 CRUD 与聚合管道实战

### 2.1 MongoDB vs MySQL 概念映射

| 概念层级 | MySQL 关系型数据库 | MongoDB 文档数据库 | 大白话一句话翻译 |
| :--- | :--- | :--- | :--- |
| 库 | Database（库） | Database（库） | 装很多集合的大文件夹 |
| 集合 | Table（表） | **Collection（集合）** | 装 JSON 文档的容器（不强求每条文档字段一模一样） |
| 记录 | Row（行） | **Document（文档）** | 二进制 JSON（底层是 **BSON**，支持原生日期、`Decimal128` 等） |
| 主键 | `PRIMARY KEY` | **`_id`（默认自动生成 `ObjectId`）** | 每条文档唯一身份证，不传也会自动生成 |
| 表连接 | `JOIN` | 内嵌子文档 / `$lookup` | 常一起读的数据直接嵌在一起，免除跨表 `JOIN` |

*(关于 BSON 为什么比纯文本 JSON 强、单文档 16MB 上限和 WiredTiger 存储引擎，学完本篇请继续读 [MongoDB 文档模型与 WiredTiger](/04-databases-nosql-analytics/mongodb/01-document-model-and-wiredtiger)。)*

### 2.2 CRUD、常用操作符与“忘记 `$set`”整文档覆盖惨剧！

在 `mongosh`（官方交互终端）里插入我们准备好的 **5 条电商订单** 与 **3 条类目字典**（注意：`items` 是嵌套在订单文档里的商品明细数组！）：

```javascript
db.categories.insertMany([
  { _id: 'c_phone', name: '智能手机' },
  { _id: 'c_acc',   name: '数码配件' },
  { _id: 'c_pad',   name: '平板电脑' }
]);

db.orders.insertMany([
  { _id: 'ord_1', user_id: 101, status: 'PAID', tags: ['vip'],
    items: [
      { sku: 'A1', cat_id: 'c_phone', price: 5000, qty: 1 },
      { sku: 'B1', cat_id: 'c_acc',   price: 100,  qty: 2 }
    ]
  },
  { _id: 'ord_2', user_id: 102, status: 'PAID', tags: ['promo'],
    items: [{ sku: 'A2', cat_id: 'c_phone', price: 4000, qty: 1 }]
  },
  { _id: 'ord_3', user_id: 103, status: 'CANCELLED', tags: [],
    items: [{ sku: 'A1', cat_id: 'c_phone', price: 5000, qty: 2 }]
  },
  { _id: 'ord_4', user_id: 101, status: 'PAID', tags: ['vip', 'gift'],
    items: [
      { sku: 'B2', cat_id: 'c_acc', price: 200,  qty: 3 },
      { sku: 'C1', cat_id: 'c_pad', price: 3000, qty: 1 }
    ]
  },
  { _id: 'ord_5', user_id: 104, status: 'PAID', tags: [],
    items: [{ sku: 'C1', cat_id: 'c_pad', price: 3000, qty: 1 }]
  }
]);
```

#### 高频查询与数组/更新操作符速通

```javascript
// 查询：已支付 且（用户是 101 或 102）且 包含价格 >= 4000 的商品，只返回 user_id 和 status（投影）
db.orders.find(
  {
    status: 'PAID',
    user_id: { $in: [101, 102] },
    'items.price': { $gte: 4000 }
  },
  { user_id: 1, status: 1, _id: 0 }
);
// 预期返回示意：ord_1、ord_2 两条精简文档

// ✅ 正确局部更新：用 $set 改状态、用 $addToSet 去重追加标签、用 $inc 原子递增数量
db.orders.updateOne(
  { _id: 'ord_1' },
  {
    $set: { status: 'SHIPPED' },          // 只改 status，其他字段纹丝不动！
    $addToSet: { tags: 'vip' },           // 'vip' 已存在，不会重复插入！（若用 $push 会变成 ['vip','vip']！）
    $inc: { 'items.0.qty': 1 }            // 点号下标 .0. 表示 items 数组第 0 个元素；原子把第一个商品数量 +1
  }
);
```

<DiagramSlot
  id="search-base-03-mongo-update-set-trap"
  title="MongoDB 更新头号血案：replaceOne / 忘记 $set 整文档覆盖 vs 正确 $set 局部更新"
  type="左右状态变换图"
  goal="彻底记住修改字段必须包在 $set 里，以及 $push（可重复）与 $addToSet（自动去重）的差别"
>

- **整体布局**：左侧画「原始文档 `ord_1`（含 `_id`, `user_id`, `status`, `tags`, `items` 五个完整字段）」；右侧分上下两张输出卡片对比两种更新操作后的结果。
- **核心元素与标注**：
  - **上方红色警示卡片（`replaceOne({ _id: 'ord_1' }, { status: 'SHIPPED' })` 或旧版 `update` 忘写 `$set`）**：结果文档里 **`user_id`、`tags`、`items` 全部被抹除蒸发光了！** 只剩惨兮兮的两行 `{ _id: 'ord_1', status: 'SHIPPED' }`！*(注：现代 MongoDB 的 `updateOne` 会直接报错拦截漏写 `$` 操作符的调用，但旧版 `update()` 或误调 `replaceOne()` 依然会瞬间酿成数据灭门惨案！)*
  - **下方绿色正确卡片（`updateOne` + `$set` + `$addToSet`）**：`_id`、`user_id`、`items` 完好保留，仅 `status` 变为 `'SHIPPED'`，`tags` 保持唯一 `['vip']`。
- **关键流向与高亮**：把被蒸发消失的三个字段用红框虚线与垃圾桶图标标出，形成深刻记忆。

</DiagramSlot>

*(小补充：从数组移除某个元素用 `$pull`，例如 `{ $pull: { tags: 'gift' } }`；如果确实想要查完加改的原子操作，用 `findOneAndUpdate`。)*

### 2.3 灵魂核心：MongoDB 聚合管道（`Aggregation Pipeline`）逐阶段流水线！

如果说 `find()` 只是普通的 `SELECT ... WHERE`，那么 **`aggregate([...])` 聚合管道**就是 MongoDB 真正的分析大招。它的思想极其优雅：**给一个阶段数组，文档从第 1 站进工厂，加工完变个样子流进第 2 站，直到最后吐出你想要的统计报表！**

**真实业务目标**（把我们上面 5 条订单算清楚）：**“统计所有已支付（`PAID`）订单中，按商品类目汇总总销量与总销售额，关联出类目中文名和件均价，并按总销售额倒序取 Top 2。”**

<DiagramSlot
  id="search-base-04-mongo-agg-pipeline"
  title="MongoDB 6 阶段聚合管道：5 条嵌套订单如何一步步变身 Top 2 类目报表"
  type="横向流水线变换图"
  goal="亲眼看清 $match 前置剪枝、$unwind 把数组炸成多行、$group 汇总、$lookup 关联、$project 重塑每一步的数据数量变化"
>

- **整体布局**：一条从左到右的 6 工位流水线（每站顶部标操作符名，站内标当前流动的文档数量与样例形态）。
- **核心元素与标注**：
  - **入口**：`orders` 原始文档 **5 条**（含嵌套 `items` 数组与 `CANCELLED` 的 `ord_3`）。
  - **Stage 1 `$match`（前置剪枝！）**：剔除 `ord_3`，**剩余 4 条**。绿字标：**“必须放最前面才能吃索引！”**
  - **Stage 2 `$unwind`（数组炸开平铺）**：把 `ord_1`（2 商品）和 `ord_4`（2 商品）各拆成 2 条文档 → **膨胀为 6 条平铺文档**（每条只含 1 个商品 `items: {...}`）。
  - **Stage 3 `$group`（分组聚合）**：按 `cat_id` 装桶汇总 `total_qty` 与 `total_sales` → **压扁成 3 条**：`c_phone(9000)`、`c_pad(6000)`、`c_acc(800)`。
  - **Stage 4 `$lookup`（类比 `LEFT JOIN`）**：拿 `_id` 去 `categories` 集合捞中文名，塞进数组 `cat_info: [{name:'智能手机'}]`。红字小标：**“数据量小再关联，高频大表慎用！”**
  - **Stage 5 `$project`（裁剪重塑列）**：取出中文名、算出件均价 `avg_price`、去掉冗余 `_id` 字段。
  - **Stage 6 `$sort + $limit`**：倒序截断 Top 2 → **最终输出 2 条**：`智能手机(9000)`、`平板电脑(6000)`！
- **关键流向与高亮**：特别用粗箭头展示文档条数的“波浪变化”：`5 → 4 → 6 → 3 → 3 → 3 → 2`，帮新手彻底建立流水线体积感。

</DiagramSlot>

对应的完整聚合管道代码（逐行对应上图 6 个工位）：

```javascript
db.orders.aggregate([
  // Stage 1: 过滤已支付订单（务必前置以命中索引！）
  { $match: { status: 'PAID' } },

  // Stage 2: 将每笔订单里的 items 数组展开为独立文档（5→4→6 条）
  { $unwind: '$items' },

  // Stage 3: 按商品类目汇总总件数和总销售额（6→3 条）
  {
    $group: {
      _id: '$items.cat_id',
      total_qty: { $sum: '$items.qty' },
      total_sales: {
        $sum: { $multiply: ['$items.price', '$items.qty'] }
      }
    }
  },

  // Stage 4: 关联 categories 集合补类目中文名（类似 LEFT JOIN，结果是数组！）
  {
    $lookup: {
      from: 'categories',
      localField: '_id',
      foreignField: '_id',
      as: 'cat_info'
    }
  },

  // Stage 5: 字段重塑与计算件均价（$arrayElemAt 取关联数组第 0 个元素的 name）
  {
    $project: {
      _id: 0,
      category_id: '$_id',
      category_name: { $arrayElemAt: ['$cat_info.name', 0] },
      total_qty: 1,
      total_sales: 1,
      avg_price: { $divide: ['$total_sales', '$total_qty'] }
    }
  },

  // Stage 6: 按总销售额倒序取 Top 2（3→2 条）
  { $sort: { total_sales: -1 } },
  { $limit: 2 }
]);
```

**基于上文 5 条订单与 3 条类目文档的每阶段预期数据核对（最终输出 2 条）**：

| 阶段 | 输出文档数 | 关键计算结果核验 |
| :--- | ---: | :--- |
| `$match` | `4` | `ord_3`（CANCELLED）被淘汰 |
| `$unwind` | `6` | `ord_1`(2)+`ord_2`(1)+`ord_4`(2)+`ord_5`(1) = 6 |
| `$group` | `3` | `c_phone`: 1+1=2 件 / 5000+4000=`9000`；`c_pad`: 1+1=2 件 / 3000+3000=`6000`；`c_acc`: 2+3=5 件 / 200+600=`800` |
| `$lookup` + `$project` | `3` | `avg_price`：`智能手机=4500`、`平板电脑=3000`、`数码配件=160` |
| `$sort` + `$limit: 2` | **`2`** | `{ category_name: "智能手机", total_qty: 2, total_sales: 9000, avg_price: 4500 }` 与 `{ category_name: "平板电脑", total_qty: 2, total_sales: 6000, avg_price: 3000 }` |

*(小提示：在管道里引用字段值时，**别忘了字符串前面的 `$` 符号**，例如 `'$items.price'`，漏了 `$` 会被当成普通字符串字面量算！)*

### 2.4 一图/一表打通：MySQL vs Elasticsearch vs MongoDB 语法对照

<DiagramSlot
  id="search-base-05-sql-es-mongo-compare"
  title="同一套查询需求在 MySQL、Elasticsearch 与 MongoDB 三大引擎的思维同构对照"
  type="三栏并排同构图"
  goal="帮有 SQL 基础的读者建立“翻译器”，瞬间把脑海里的 SELECT/WHERE/GROUP BY 映射到 ES DSL 与 Mongo 管道"
>

- **整体布局**：三列等宽面板：`MySQL (SQL)`、`Elasticsearch (DSL)`、`MongoDB (Pipeline)`，横向对齐 5 个相同业务操作行（筛选、模糊/精确匹配、排序分页、分组求和、表关联）。
- **核心元素与标注**：
  - 筛选行：`WHERE status='PAID'` ↔ `bool.filter.term` ↔ `$match`。
  - 文本搜索行：`LIKE '%xx%'`（标红：扫全表！） ↔ `match`（标绿：倒排索引分词！） ↔ `$regex`（标橙：谨慎，难吃索引！）。
  - 排序分页行：`ORDER BY ... LIMIT` ↔ `sort` + `from/size`（提示超 1 万用 `search_after`） ↔ `$sort` + `$skip/$limit`。
  - 分组求和行：`GROUP BY` + `SUM()` ↔ `aggs.terms` + `sum`（加 `size:0`） ↔ `$group` + `$sum`。
  - 关联行：`LEFT JOIN`（原生强项） ↔ **无原生 JOIN（靠宽表冗余！）** ↔ `$lookup`（弱于关系库，优先内嵌！）。
- **关键流向与高亮**：底部统一用一句话点破本质：“三套语法看起来迥异，其实都在描述同样的四个动作——**过滤、重塑、分组、排序**！”

</DiagramSlot>

## 3. 生产环境起步四大踩坑与排障铁律

### Elasticsearch 起步避坑
1. **不要全量依赖 `dynamic: true`**：未知字段要么被猜错类型拒写整批日志，要么字段数爆炸（超过 `index.mapping.total_fields.limit` 默认 1000）拖垮集群！生产务必先设计好 `Mapping`。
2. **区分 `match` vs `term` 与 `text` vs `keyword`**：但凡出现“明明数据就在库里，查出来却是 0 条”，**第一时间 `GET /索引/_mapping` 看该字段到底是 `text` 还是 `keyword`**，再检查大小写与分词器（用 `_analyze` API 一眼验明正身）。
3. **深分页炸内存（`from + size > 10000`）**：ES 默认拒绝 `from + size` 超过 10000（原因在于协调节点要把每个分片前 10000+ 条全拉回内存归并排序，极易 OOM）。深度翻页必须改用 **`search_after` + `PIT`（Point In Time，先在服务端冻结查询时刻的轻量快照视图，防翻页途中新写入插队导致漏行或重行，详见 [02 篇](/04-databases-nosql-analytics/elasticsearch/02-distributed-nrt-and-pagination)）**。
4. **不要往 `text` 字段跑 `aggs` 聚合排序**：默认禁止开启 `fielddata`，强行打开会瞬间打爆 JVM 堆内存。聚合/排序一律落在 `keyword` 或数值字段上！

### MongoDB 起步避坑
1. **把 `$match` 死死放在管道第 1 站！** 如果先 `$unwind`、`$project` 或 `$lookup` 再 `$match`，不仅把大量废文档放进内存白干活，还会彻底废掉集合上的原生索引。
2. **警惕“无界数组”撞破 16MB 单文档上限**：不要把千万条订单或几十万条用户评论不断 `$push` 塞进同一个文档数组里——不仅越往后写越慢，达到 16MB 直接拒写报错！一对巨多关系一律拆集合引用或分桶（参见 [MongoDB 文档建模](/04-databases-nosql-analytics/mongodb/01-document-model-and-wiredtiger)）。
3. **避免在在线高并发核心链路上跑大表 `$lookup`**：MongoDB 的核心优势是“零 JOIN 单文档读取”，拿它天天做 5 张千万级集合 `$lookup` 就是拿跑车去犁地！
4. **更新操作严防整文档覆盖**：统一封装 `updateOne`/`updateMany` 并强制使用 `$set`、`$inc`、`$addToSet`，代码审查重点拦截 `replaceOne` 的滥用。

## 4. 选型权衡（Trade-off）与生产实战视角

1. **绝不把 Elasticsearch 当唯一主数据库！** ES 强在倒排索引搜索与多维聚合，但它是近实时（默认 1 秒延迟）、无跨文档强 ACID 事务、而且升级重建索引成本高。**现代标准架构永远是：MySQL / PostgreSQL 当唯一权威账本（Source of Truth）→ 通过 Binlog/WAL CDC（Canal / Debezium）准实时同步一份宽文档副本到 ES 专门扛搜索！**
2. **MongoDB vs PostgreSQL `JSONB` 怎么选？** 如果你的业务 **80% 还是标准关系事务、偶尔有 20% 灵活扩展属性**，今天的 PostgreSQL `JSONB` + `GIN` 索引完全能一库搞定，省一套运维组件（参见 [PG 多样索引与 JSONB](/03-databases-relational/postgresql/03-indexes-jsonb-and-tuning)）；如果文档结构高度多态、写入吞吐巨大、且天生适合水平分片扩展（IoT、日志、内容草稿、游戏背包），再上 MongoDB。
3. **继续深入路线图**：
   - 想揭开 ES 为什么比 `LIKE '%xx%'` 快百倍的秘密？→ [倒排索引与 Lucene 底层](/04-databases-nosql-analytics/elasticsearch/01-inverted-index-and-lucene) → [分布式读写、NRT 与深分页](/04-databases-nosql-analytics/elasticsearch/02-distributed-nrt-and-pagination) → [BM25 打分与集群调优](/04-databases-nosql-analytics/elasticsearch/03-bm25-and-cluster-tuning)
   - 想吃透 MongoDB 的 WiredTiger 引擎、ESR 复合索引法则与分片避坑？→ [MongoDB 文档模型与 WiredTiger](/04-databases-nosql-analytics/mongodb/01-document-model-and-wiredtiger) → [副本集选举与分片集群](/04-databases-nosql-analytics/mongodb/02-replica-set-and-sharding)

## 5. 常见追问

**第 1 问（校招破冰）：“Elasticsearch 的 `Index`、`Mapping`、`Document` 分别对应 MySQL 里的什么？`Type` 呢？”**
- **自然串联作答**：在现代 ES 7/8 中，一个 `Index` 对应 MySQL 的一张 `Table`，`Document` 对应一行 `Row`，`Field` 对应一列 `Column`，`Mapping` 对应表结构定义（决定字段类型和是否分词）。很多老资料把 `Type` 类比成表，但实际上 **ES 7 已经废弃了 `Type`，ES 8 彻底移除了它**，API 路径统一写成 `_doc`——因为同一索引下不同 Type 若有同名不同类型字段会导致 Lucene 底层存储冲突和稀疏字段浪费。

**第 2 问（经典挖坑）：“ES 里 `match` 和 `term` 有什么区别？为什么有时候我用 `term` 查 `title` 里的 `'Apple'` 一条都查不出来？”**
- **自然串联作答**：核心差异是**查之前会不会分词**。`match` 会先走分词器再查倒排表，适合 `text` 全文模糊搜索；`term` 不做任何分词和大小写转换，原样拿去倒排表精确比对，适合 `keyword`、数值、布尔等精确值。查不出 `'Apple'` 通常是因为 `title` 是 `text` 类型，写入时经过标准分词器已经被切词并转成小写 `'apple'` 了，而 `term` 带着大写的 `'Apple'` 去找自然撞不上，返回 0 条。反过来，如果 `brand` 是 `keyword` 类型存了 `'Apple'`，用 `term` 搜小写 `'apple'` 同样返回 0 条。

**第 3 问（性能追问）：“ES `bool` 查询里的 `must`、`should`、`must_not`、`filter` 怎么分工？为什么老手总是叮嘱把上架状态、价格范围放进 `filter`？”**
- **自然串联作答**：`must` 和 `should` 处于**查询上下文**，需要逐文档计算相关性得分 `_score`；而 `filter` 和 `must_not` 处于**过滤上下文**，只判断“是/否匹配”，**跳过复杂的相关性打分计算，而且 ES 会自动对高频过滤条件建立 BitSet 位图缓存**。所以关键词搜索放 `must`、加权加分条件放 `should`（同时有 `must/filter` 时要注意设 `minimum_should_match`），其余所有精确等值和范围过滤放进 `filter`，查询延迟会明显下降。

**第 4 问（Mongo 实战追问）：“MongoDB 更新字段时有什么常见惨案？如果要统计嵌套数组里的类目销售额 Top 2，聚合管道怎么写？”**
- **自然串联作答**：更新时最怕误用 `replaceOne` 或老版 `update` 忘写 `$set`，会把整条文档没提到的其他字段全部覆盖抹空；追加数组标签时也要分清 `$push`（允许重复）和 `$addToSet`（自动去重）。统计嵌套订单数组的流水线固定是：先 **`$match`** 尽早过滤吃索引 → **`$unwind`** 展开 `items` 数组 → **`$group`** 按类目求 `$sum` 总价与件数 → 必要时小表 `$lookup` 补中文名 → `$project` 计算均值和精简输出 → `$sort` + `$limit: 2` 截断。

**第 5 问（架构实战）：“既然 ES 也能存 JSON、又能多维聚合、还能全文搜索，为什么不直接砍掉 MySQL，全站数据只存 ES 一份？”**
- **自然串联作答**：绝对不行，这是职责错配。ES 是围绕**倒排索引和近实时检索**优化的系统，默认写入要等 `refresh`（1 秒）才可搜，不支持跨文档的严格 ACID 事务，且修改单个字段本质是标记删除加重写新文档，高并发频繁更新成本远高于 InnoDB 的原地页更新。工业界稳妥架构一定是 **MySQL/PG 做权威主账本 + CDC（Canal/Debezium）异步同步副本到 ES 扛搜索与多维筛选**，即使 ES 崩溃或需要重建 Mapping，也能随时从主库全量重放恢复。
