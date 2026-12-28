---
title: 可观测性三支柱：Metrics（Prometheus）+ Logs（Loki/ELK）+ Traces（OpenTelemetry 全链路串联）
description: 为什么传统“CPU > 80% 报警”在微服务时代彻底失灵？深入拆解现代可观测性三大支柱：Prometheus 指标原理（Pull 模型、4 大类型、为何 P99 不能求平均、高基数标签 OOM 惨案）、结构化日志（ELK 全文索引 vs Loki 省钱哲学）、OpenTelemetry 全链路追踪（W3C traceparent、头/尾部采样），最后用 Exemplars 实现 15 秒从 P99 毛刺直跳报错源码日志！
---

# 可观测性三支柱：Metrics（Prometheus）+ Logs（Loki/ELK）+ Traces（OpenTelemetry 全链路串联）

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议了解 HTTP 基础与多服务调用概念；若读过 [01 倒排索引与 Lucene](/04-databases-nosql-analytics/elasticsearch/01-inverted-index-and-lucene) 会对 ELK vs Loki 的成本对比感触更深
> **核心内容**：
> - **监控（Monitoring）** 和 **可观测性（Observability）** 到底有什么本质区别？为什么 CPU 才 22% 整个网站却卡死了？
> - **Metrics（Prometheus）**：为什么它偏爱“拉（Pull）”而不是“推（Push）”？`Counter/Gauge/Histogram/Summary` 怎么选？**为什么把两台机器的 P99 延迟相加除以 2 是初中数学级别的灾难错误？** 把 `user_id` 塞进 Label 怎么一分钟打爆内存？
> - **Logs（ELK vs Grafana Loki）**：为什么全网越来越多的中大厂把日志从昂贵的 Elasticsearch 迁往 Loki？“只索引标签、不建全文倒排”到底省了谁的钱、又牺牲了什么？
> - **Traces（OpenTelemetry + Jaeger/Tempo）**：`TraceID / SpanID` 怎么靠一个 HTTP 头 `traceparent` 穿透 12 个微服务？**为什么头部采样会完美漏掉最致命的偶发 Bug，而尾部采样能 100% 抓住所有报错与慢请求？**
> - **三支柱大一统**：亲眼走通大厂 SRE 的“15 秒破案黄金动线”——从 Grafana P99 毛刺上的一个 **`Exemplar` 小圆点**，一键直跳精准的 Trace 火焰图与那一行报错日志！

## 0. CPU 才 22%，为什么全站 VIP 用户都在骂“卡死了”？

想象一个真实到让人窒息的周五晚高峰：你的老板怒气冲冲地打来电话：“微博上都在骂我们 App 结账要转圈 6 秒！快看看怎么回事！”

你慌忙打开公司老旧的监控大盘：
- 所有服务器 **CPU 使用率 22%**，一片健康翠绿；
- 所有机器 **内存使用率 45%**，稳如老狗；
- 磁盘空间剩余 80%，网卡带宽只用了 10%；
- **一条报警短信都没响！**

可是把用户投诉细查一遍，你冷汗直流：受影响的**既不是全站所有人，也不是某台机器宕机**——而是 **“使用 iOS 新版本 App、身处新加坡、购物车里有满减优惠券、且是 VIP 会员的用户，在结账时调用第 7 个微服务里的某个重试锁，触发了 6 秒超时！”**

这就是传统**监控（Monitoring）** 与现代**可观测性（Observability）** 的分水岭：

- **传统监控**：只擅长回答 **“已知的未知（Known Unknowns）”**——也就是你提前猜得到、写好告警阈值的故障（“CPU 会不会超 80%？”“磁盘会不会满？”“进程是不是挂了？”）。
- **现代可观测性**（源自控制论）：**哪怕你上线前压根没猜到会有这种离奇的复合故障（“未知的未知 / Unknown Unknowns”），系统也能仅凭对外吐出的高质量遥测数据，让你像侦探一样任意切片、顺藤摸瓜，把从没见过的新 Bug 逼出原形！**

为此，行业把系统的“体检输出信号”统一归纳为黄金三支柱——你可以用一个极好记的**医院体检类比**瞬间秒懂：

| 支柱名称 | 医院类比 | 核心回答什么问题？ | 数据特征 | 代表现代开源组合 |
| :--- | :--- | :--- | :--- | :--- |
| **`Metrics`（指标）** | 心电图 / 体温计 | **“现在是不是出事了？严重吗？”**（宏观趋势与告警） | 体积极小、可长期存几个月、聚合算得极快 | **Prometheus + Grafana**（规模大上 VictoriaMetrics/Mimir） |
| **`Traces`（链路追踪）** | 顺着快递扫码查每站耗时 | **“这一次慢请求，到底卡在 12 个微服务里的哪一跳？”** | 树状调用关系、跨服务透传、通常需要采样 | **OpenTelemetry + Tempo / Jaeger** |
| **`Logs`（结构化日志）** | 医院病历 / 飞机黑匣子 | **“那一跳里，代码当时具体报了什么错、参数是什么？”** | 细节最全、**体积最大（最烧钱！）**、按需查询 | **Grafana Loki / ELK / ClickHouse** |

<DiagramSlot
  id="cn-obs-01-three-pillars-overview"
  title="可观测性三支柱黄金闭环：从宏观异常（Metrics）→ 定位慢节点（Traces）→ 锁定根因现场（Logs）"
  type="三角关联与排查漏斗图"
  goal="一口气建立 Metrics/Traces/Logs 的互补心智模型，理解为什么单靠其中任何一根柱子都查不清微服务疑难杂症"
>

- **整体布局**：中间画一个三角形闭环，三个顶点分别是蓝色 **`Metrics`（Prometheus）**、紫色 **`Traces`（Tempo / Jaeger）**、橙色 **`Logs`（Loki / ELK）**；外围标注一条顺时针破案路径（①→②→③）。
- **核心元素与标注**：
  - 顶点 `Metrics`：「轻量化数值序列 · 回答 **What & When**（P99 从 80ms 飙到 1.9s！）」。
  - 顶点 `Traces`：「分布式调用树 · 回答 **Where**（耗时 95% 卡在 `inventory-svc` 的 DB 查询！）」。
  - 顶点 `Logs`：「结构化明细事件 · 回答 **Why**（`Lock wait timeout exceeded` 锁冲突报错！）」。
  - 三条连接边标出**关联魔法钥匙**：
    - `Metrics → Traces`：**`Exemplars`（毛刺上的 TraceID 采样点）**；
    - `Traces ↔ Logs`：**日志字段内嵌 `trace_id` & `span_id`**；
    - `Logs → Metrics`：**日志提取指标（如 LogQL/OTel）**。
- **关键流向与高亮**：画布下方突出标注一条现代行业标准底座——**`OpenTelemetry（OTel）` 统一采集层**，横托三个顶点并标绿「一套 SDK · 零厂商锁定！」

</DiagramSlot>

## 1. 第一支柱 `Metrics`（指标）：Prometheus 底层核心与两个经典大坑

### 1.1 为什么 Prometheus 偏爱“拉模式（Pull）”？什么时候才用“推（Push）”？

老牌监控多让业务机器主动往监控中心发数据（Push）。Prometheus 反其道而行之：**每个业务服务只在内存里维护计数，暴露一个 HTTP 接口 `GET /metrics`；Prometheus Server 每隔 15 秒主动去全集群“抓取（Scrape）”一次！**

- **Pull 模式的四大神级优势**：
  1. **天然知道谁死了**：抓 `/metrics` 超时连接不上，Prometheus 自己就能生成 `up{instance="order-1"} == 0` 告警！Push 模式下机器一断电根本发不出“我死了”。
  2. **控压权在中心**：不会因为业务流量暴涨顺带把监控中心打爆——Prometheus 按自己节奏抓。
  3. **零侵入易调试**：排查指标对不对？你在本地敲一行 `curl http://localhost:8080/metrics` 肉眼立刻看清！
  4. **自动服务发现**：无缝对接 K8s API Server，新起一个带注解的 Pod 自动开始抓，Pod 销毁自动停抓。
- **什么时候必须用 Push？** 比如跑完就退出的 **短生命周期批处理任务（CronJob，只活了 3 秒）**——还没等 Prometheus 下个 15 秒来抓，Pod 就已经销毁了！这时才让它退出前把指标推给 **`Pushgateway`**（或大规模多云集群使用 **`Prometheus Remote Write`** 推给中央 VictoriaMetrics / Mimir）。

### 1.2 四大核心指标类型与 PromQL 灵魂拷问：为什么 P99 绝不能求平均？

Prometheus 的指标只有四种类型，每一种都藏着精确的数学含义：

1. **`Counter`（计数器，只增不减）**：像汽车总里程表（比如 `http_requests_total`）。服务重启时会归零，所以**绝不能直接看原始值**，必须用 **`rate(http_requests_total[5m])`**（PromQL 自动处理重启归零！）算出每秒 QPS。
2. **`Gauge`（仪表盘，可升可降）**：像汽车时速表或温度计（如当前内存占用、在线 WebSocket 连接数、队列积压长度）。
3. **`Summary`（客户端分位数，小心踩坑！）**：业务客户端在自己内存里直接算出“本台机器的 P50 / P99 = 120ms”上报。**致命缺陷**：它算完的结果**无法跨多台机器聚合**，客户端还更费 CPU。
4. **`Histogram`（直方图，生产算 P99 的唯一正解！）**：客户端提前定义好一组**累计分桶**（比如 `le="0.05"`、`le="0.1"`、`le="0.5"`、`le="1.0"`、`le="+Inf"`），每次请求耗时落入对应桶就加 1，再顺带记录 `_sum`（总耗时）和 `_count`（总请求数）。

**现在我们亲手算一道小学数学题，彻底终结“平均 P99”的荒唐错误！**

假设订单服务部署在 A、B 两台机器上：
- **机器 A** 承接了 **990 次** 请求，每次耗时 **10ms** → 机器 A 的 `P99 = 10ms`。
- **机器 B** 承接了 **10 次** 请求，这 10 次全卡了 **5000ms** → 机器 B 的 `P99 = 5000ms`。
- 如果你傻乎乎地对两台机器的 P99 求平均：`(10 + 5000) / 2 = 2505ms`——**完全胡说八道！**
- **真相是什么？** 全局共 `1000` 次请求，`990` 次是 10ms，`10` 次是 5000ms，全局真实的 P99（排在第 990 位的那个请求）**其实是 `10ms`！** 反过来如果 B 接了 20 次慢请求，全局真实 P99 又会瞬间跳到 **`5000ms`**，也绝对不是中间那个假想的 `2505ms`！

**这就是 `Histogram` 的天才之处**：虽然“分位数”不能相加求平均，但 **“桶里的计数”完全符合加法结合律！** 你只需把 A、B、C 一百台机器的 `le="0.1"` 桶加在一起、把 `le="0.5"` 桶加在一起……再用 **`histogram_quantile`** 函数在**全局合并后的直方图**上做线性插值，算出的才是靠谱的全局 P99！

```promql
# 正确姿势：先 sum(...) by (le) 按桶跨所有 Pod 求和，再算全局 P99！
histogram_quantile(
  0.99,
  sum(rate(http_request_duration_seconds_bucket{service="order-svc"}[5m])) by (le)
)
```

*(Lv3 加分彩蛋：传统固定边界 `Histogram` 有个小毛病——桶设太少插值误差大，桶设太多时间序列数量暴涨。现代 Prometheus 已支持 **`Native Histograms`（原生直方图 / 稀疏指数桶）**，只用**1 条时间序列**就能存下自适应精度的高分辨率直方图，成本直降一个量级！)*

### 1.3 黄金监控信号：RED 与 USE

新手面对几百个指标不知道该给大盘放啥？直接套用行业铁律：
- **看业务服务接口健康度 → `RED` 方法**（偏用户体验）：**R**ate（每秒请求数 QPS）、**E**rrors（错误率 5xx）、**D**uration（响应耗时分布 P50/P95/P99）。*(Google SRE 四大黄金信号再加一个 **S**aturation 饱和度，如线程池打满比例！)*
- **看底层机器/中间件资源 → `USE` 方法**（偏硬件瓶颈）：**U**tilization（利用率，如 CPU 70%）、**S**aturation（饱和度/排队，如 CPU Load 队列、磁盘 I/O 等待）、**E**rrors（硬件/网卡丢包报错）。

### 1.4 生产头号杀手：**高基数标签（High Cardinality）** 一分钟打爆 Prometheus 内存！

这是面试官最喜欢问、线上最容易发生的惨案。

Prometheus 底层是 **TSDB（时序数据库）**，它怎么标识“一条独立的时间序列（Time Series）”？答案是：**指标名 + 所有 Label 标签键值对的精确组合！**

算笔触目惊心的账：
- 一条正常的 HTTP 请求指标：`http_requests_total{service="order", method="POST", status="200"}`。
  - `service` 10 种 × `method` 4 种 × `status` 5 种 = **只有 200 条序列**，几百 KB 内存轻松搞定！
- 某个实习生图省事，想“以后好查哪个用户访问最多”，随手加了一个标签 `user_id`（或者把没归类的原始 URL `/users/9823412` 直接放进 `path` 标签！）：
  - **200 × 100 万个 `user_id` = 2 亿条独立时间序列！**
  - TSDB 必须在内存里为**每一条**序列维护**倒排索引项**（按标签键值对快速反查对应时间序列 ID 的内存映射表，原理详见 ES 篇）和活跃数据块元数据——**几分钟内 Prometheus 直接吃光 64GB 内存 `OOMKilled` 崩溃重启，全公司监控失明！**

**防爆铁律**：**Label 标签值必须是“有界小集合”（如状态码段 `2xx/4xx/5xx`、路由模板 `/users/:id`、环境 `prod/staging`）；凡是无界唯一 ID（`user_id`、`order_id`、`trace_id`、客户端 IP、完整报错文本），统统滚去 `Logs` 和 `Traces`，绝不准踏进 Prometheus Label 半步！**

<DiagramSlot
  id="cn-obs-02-histogram-and-cardinality"
  title="Prometheus 两大核心命门图解：左看为什么 Histogram 分桶可合并（平均 P99 大错），右看高基数标签怎么瞬间炸穿 TSDB"
  type="左右对比原理图"
  goal="一次性打通全局分位数计算的数学真相，以及铭记「绝不把 user_id/原始 URL 放进 Label」的生产红线"
>

- **整体布局**：左栏画「全局 P99 计算对比（错误平均 vs 正确 Histogram 桶合并）」，右栏画「TSDB 序列笛卡尔积爆炸柱状图」。
- **核心元素与标注**：
  - **左栏**：两只小框——`Pod A（990 次 × 10ms，P99=10ms）` 与 `Pod B（10 次 × 5000ms，P99=5000ms）`。红色叉号箭头指着 `(10+5000)/2 = 2505ms ❌（纯属虚构！）`。下方绿色对号画三个合并柱状桶：`le=50ms（990 次）` + `le=1000ms（0 次）` + `le=+Inf（10 次）` → 全局 1000 次里第 990 个落在 **`10ms` 桶 ✅**。
  - **右栏**：画出 `指标名 × Label` 的乘法爆炸公式——绿色低基数柱（`10 服务 × 4 方法 × 5 状态 = 200 序列`，内存 1MB）；红色冲天高柱（叠加 `user_id` 或原始路径 `/orders/8819273` → **`× 1,000,000 = 2 亿序列！` 直接撞破天花板 `OOMKilled`**）。
- **关键流向与高亮**：右下角加粗贴条：「红线口诀：有界枚举进 Metrics，无界唯一 ID 进 Logs/Traces！」

</DiagramSlot>

## 2. 第二支柱 `Logs`（结构化日志）：为什么越来越多人用 Loki 替换 ELK？

### 2.1 先戒掉“拼字符串日志”，拥抱结构化 JSON

老派代码喜欢打印：`log.info("user " + uid + " buy " + item + " failed in " + cost + "ms")`。写着爽，查着想哭——想统计“过去 1 小时耗时超 500ms 的失败请求”，你得写极其脆弱、性能极差的正则表达式！

现代生产规范强制使用 **结构化 JSON 日志**，固定核心字段契约（字段名全公司对齐）：

```json
{
  "ts": "2026-12-25T19:45:12.318Z",
  "level": "error",
  "service": "order-svc",
  "env": "prod",
  "trace_id": "4bf92f3577b34da6a3ce929d0e0e4736",
  "span_id": "00f067aa0ba902b7",
  "route": "/api/v1/orders",
  "latency_ms": 1842,
  "err_code": "DB_LOCK_TIMEOUT",
  "msg": "failed to reserve inventory lock"
}
```

**安全合规铁律（千万别踩红线！）**：无论怎么记日志，**严禁明文打印密码、API Key、JWT Token、银行卡号、完整身份证/手机号（PII 个人敏感信息）！** 务必在日志框架/Collector 中间件层做统一脱敏掩码（例如 `phone: 138****1234`），并按合规要求配置自动过期销毁周期（TTL）。

### 2.2 ELK（Elasticsearch）vs Grafana Loki：两种截然不同的存储哲学

当公司一天产生 **10 TB 日志** 时，日志存储账单往往会贵过业务服务器本身！这时你必须懂为什么 **`Grafana Loki`**（号称“日志界的 Prometheus”）会爆火：

- **经典 ELK（Elasticsearch）路线——“全书每个字都做新华字典索引”**：
  ES 会把每条日志里的**每一个词**分词后塞进庞大的**倒排索引**（底层原理见 [倒排索引与 Lucene](/04-databases-nosql-analytics/elasticsearch/01-inverted-index-and-lucene)）。
  - **优点**：跨几个月、几十亿条日志里搜一个冷门词 `"DB_LOCK_TIMEOUT"`，**毫秒级出结果！**
  - **代价**：**极其烧钱！** 倒排索引 + DocValues 的体积常常比压缩后的原始日志还要大出好几倍，再加上沉重的 JVM 堆内存与高昂的 SSD 磁盘，账单高到肉疼（且 90% 的日志写进去一辈子根本没人搜过几次！）。

- **现代 `Grafana Loki` 路线——“只索引贴在箱子外面的标签，正文压缩扔进超便宜对象存储！”**：
  Loki 干脆**彻底不给日志正文建全文倒排索引！** 它只给少量低基数流标签建极小的索引（比如 `{service="order-svc", env="prod", level="error"}`），然后把成批原始日志用 gzip/zstd 高压缩比压成块（Chunk），直接甩进便宜到白菜价的 **对象存储（S3 / OSS / GCS）** 里！
  - 当你用 `LogQL` 查询 `{service="order-svc", env="prod"} |= "DB_LOCK_TIMEOUT" | json | latency_ms > 500` 时，Loki 先靠标签索引精准锁定“过去 15 分钟内属于 `order-svc` 的那几个压缩块”，再并发拉进内存高速“暴力扫描（`grep` 式并行计算）”！
  - **效果**：在典型的“查最近 1 小时报错”高频场景下，**存储与机器成本往往能比传统 ES 集群砍掉 50% ~ 80%！**
  - **诚实权衡**：如果你非要跨 90 天、不做标签缩小范围、在 1 PB 日志里大海捞针搜一个单词，Loki 会明显慢于建好倒排索引的 ES（尽管新版 Loki 引入了布隆过滤器 Bloom Filters 加速，但边界依然清晰）。*(提示：很多日志量巨大又想兼顾超快列式聚合的团队，也会选用 **ClickHouse** 来存日志——压缩比极高且分析聚合极快！详见 [列式存储与向量化引擎](/04-databases-nosql-analytics/clickhouse/01-olap-and-columnar-engine)。)*

<DiagramSlot
  id="cn-obs-03-elk-vs-loki-architecture"
  title="日志存储成本巅峰对决：Elasticsearch（全文重索引，极快极贵）vs Grafana Loki（只索引标签+对象存储，极省钱）"
  type="左右存储架构对比图"
  goal="彻底看懂 Loki 为什么能把日志成本砍掉一大半，以及它的速度权衡边界究竟在哪里"
>

- **整体布局**：左栏画 `ELK（Elasticsearch）`，右栏画 `Grafana Loki`，两者均接收底部同一批 100GB 原始 JSON 日志流进行直观对比。
- **核心元素与标注**：
  - **左栏（ES）**：日志进入后经过分词器 → 生成一个巨大的红色框 **`全字段倒排索引 + DocValues`（标注「存储膨胀至原始压缩文本数倍 · 高配 SSD + 重 JVM 堆」）**。右侧查询放大镜图标标绿：「冷门全文词跨月秒查 ⚡」。
  - **右栏（Loki）**：日志拆成两路——① 极细的蓝色条 **`仅索引低基数标签 {app, env, level}`（极小内存开销！）**；② 压缩后的正文日志块直接扔进底部绿色大桶 **`S3 / OSS 对象存储`（成本几分钱/GB）**。右侧查询图标标示：「先按时间+标签定位少数块 → 并行暴力扫描过滤（近实时排查超快，跨百 TB 盲搜偏慢）」。
- **关键流向与高亮**：底部并列贴上选型结论：「需要重度全文分析/安全审计跨月秒搜 → ES / OpenSearch；日常研发查近几小时排障 + 控成本 → Loki（或分析型选 ClickHouse）」。

</DiagramSlot>

## 3. 第三支柱 `Traces`（全链路追踪）：OpenTelemetry 与采样博弈

假设 Prometheus 已经报警说 `/api/checkout` 变慢了，但这条请求背后经过了：`APISIX 网关 → BFF → order-svc → coupon-svc / inventory-svc / payment-svc → MySQL / Redis`。你要是傻傻翻 8 个服务的日志去凑时间点，半小时都理不清到底是谁慢！

### 3.1 `Trace`、`Span` 与 W3C `traceparent` 跨服务接力棒

分布式链路追踪的原理优雅到只需记住三个 ID：
- **`TraceID`（全局唯一接力棒，128-bit）**：一个用户请求从网关进来时生成，**穿透后面所有微服务始终不变**，用来把整条请求的所有动作归为一次“完整行程”。
- **`SpanID`（单个动作编号，64-bit）**：行程中的每一个操作（一次 HTTP 调用、一次 RPC、一次 SQL 查询、一次 Redis GET）就是一个 **`Span`**，记录自己的开始时间、耗时、标签、报错状态。
- **`ParentSpanID`（上游是谁？）**：记录是谁呼叫了自己，从而在 UI 上精准还原出像瀑布一样的**火焰图 / 调用树（Waterfall）**！

**关键问题：这根接力棒怎么在 HTTP、gRPC、甚至 Kafka 消息里跨机器不丢地传下去？**

过去各家厂商（Zipkin 的 `X-B3-*`、Jaeger 的 `uber-trace-id`）各搞一套私有请求头，乱成一锅粥。今天全世界终于统一在了 **`W3C Trace Context` 国际标准请求头 `traceparent`** 上！它长得极其规整，拆开只有 4 段：

```http
traceparent: 00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01
             ^^ ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^ ^^^^^^^^^^^^^^^^ ^^
             │              │                           │          └─ trace-flags（01=已采样记录）
             │              │                           └─ parent-id（上一跳的 SpanID，64-bit）
             │              └─ trace-id（全链路唯一身份证，128-bit）
             └─ version（协议版本，当前固定 00）
```

*(工程注意：别忘了在异步线程池切换、Go `context.Context` 传递、以及往 Kafka/RocketMQ 发消息时，把 `traceparent` 塞进线程上下文或 MQ Message Header 里，否则一过异步队列追踪链就断成两截了！)*

### 3.2 **`OpenTelemetry（OTel）`**：终结厂商锁定的大一统标准

过去公司接了某商业 APM 厂商的私有 SDK，想换家便宜点的，得把 200 个微服务的埋点代码全拆重写！CNCF 把 OpenTracing 和 OpenCensus 合并成了今天的行业绝对霸主——**`OpenTelemetry（OTel）`**：
- **统一规范与 SDK（甚至支持零代码 Auto-Instrumentation 字节码探针！）**：业务代码只管吐标准 **`OTLP`** 协议数据（OpenTelemetry Protocol，OpenTelemetry 统一传输协议，把 Metrics + Logs + Traces 三合一标准化输出）。
- **神器 `OTel Collector`（独立中转水厂）**：所有服务都把遥测数据发给旁边的 Collector，由它统一走 **Receivers（接收） → Processors（批处理、脱敏敏感字段、做尾部采样！） → Exporters（任意分发给 Prometheus / Tempo / Jaeger / Loki / Datadog / ClickHouse）**。明天想换后端存储？**改 5 行 Collector YAML，业务代码一行不动！**

<DiagramSlot
  id="cn-obs-04-trace-waterfall-and-otel"
  title="分布式追踪瀑布图与 OpenTelemetry 管道：一个 W3C traceparent 如何串起全链路耗时真相？"
  type="时序瀑布图 + 采集管线"
  goal="一眼看透 Trace/Span/ParentSpanID 怎么还原「串行慢 vs 并行慢」，并记住 OTel Collector 解耦厂商锁定的核心价值"
>

- **整体布局**：上半区画一条真实的「结账请求 Trace Waterfall 瀑布图（横轴 `0ms ~ 1920ms`）」；下半区画一条横贯左右的 **`OpenTelemetry Collector` 数据中转管线**。
- **核心元素与标注**：
  - **上半区（瀑布图，标注同一个 `trace_id: 4bf92f...`）**：
    - 第 1 层：`gateway (APISIX)` 完整横条 `0 ~ 1920ms`（标注 `Span A`）。
    - 第 2 层：`order-svc` 横条 `10 ~ 1910ms`（`Parent: A`）。
    - 第 3 层并列三个子 Span（直观看出谁是**串行/并行**！）：`coupon-svc` `20 ~ 60ms`（绿，很快）、`payment-svc` `20 ~ 80ms`（绿，很快）、**`inventory-svc` `20 ~ 1890ms`（橙红，超级大长条！）**。
    - 第 4 层（缩进在 `inventory-svc` 下）：**`MySQL UPDATE inventory` `40 ~ 1880ms`（深红高亮：`1840ms 锁等待超时！`）**。
  - **下半区（OTel Collector）**：左边 3 种语言服务发 `OTLP` → 进入 Collector 框（三段：`Receivers` → `Processors [batch / 脱敏 / 尾部采样]` → `Exporters`）→ 右边扇形分给 `Prometheus`、`Tempo/Jaeger`、`Loki`。
- **关键流向与高亮**：醒目标注：「只看总耗时只能猜；拉出瀑布图 1 秒就锁定深红色 `MySQL UPDATE` 占了总耗时 96%！」

</DiagramSlot>

### 3.3 烧钱还是漏 Bug？**头部采样（Head）vs 尾部采样（Tail）**

如果你的核心服务每秒 **10 万 QPS**，把每一条请求的所有 Span 全量存下来，光 Trace 存储一天就能干掉几万美元！**所以生产必须采样——可怎么采才不会刚好把最致命的偶发 Bug 扔掉？**

- **头部采样（Head-based Sampling）——“门口闭眼抛硬币”**：
  在网关入口处，请求刚进来（还不知道它最后会不会报错、会不会卡 6 秒！），直接抛一枚概率硬币——比如**只留 `1%` 的请求**（把 `traceparent` 最后一位标为 `01`），剩下 `99%` 全丢弃。
  - **优点**：极其简单、几乎零内存开销、全链路天然一致。
  - **致命痛点**：假设线上有个极其阴险的 **0.05% 概率报错 Bug** 或极端毛刺 P999 慢请求——**按 1% 瞎抽，99% 的概率你把所有报错样本全都扔进了垃圾桶，事后查起来一根毛都看不见！**

- **尾部采样（Tail-based Sampling）——“全部先暂存等结局，好坏看清再留！”**：
  业务服务先暂时把 100% Trace 发到 **`OTel Collector` 集群内存缓冲区**；等一条 Trace 完整跑完（例如等待窗口 10 秒）看清结果再拍板：
  - **`status == ERROR`（任何报错）→ `100% 全量保留！`**
  - **`latency > 1000ms`（任何慢请求）→ `100% 全量保留！`**
  - **平平无奇的 `200 OK` 正常快请求 → 只抽 `0.5% ~ 1%` 当健康对照基线！**
  - **真实工程代价（面试答出这一句直接封神！）**：尾部采样要求 **同一条 `TraceID` 的所有 Span 必须飞到同一台 Collector 实例的内存里**，否则 A 机器只收到半截“正常 Span”，B 机器收到另一半“报错 Span”，判断就彻底乱套了！所以前面必须加一层 **`Load Balancing Exporter`（按 `TraceID` 做一致性哈希路由！）**，并给 Collector 配充足的内存防止流量暴涨时 OOM。

<DiagramSlot
  id="cn-obs-05-head-vs-tail-sampling"
  title="采样策略生死抉择：头部采样（闭眼瞎抽漏掉致命报错）vs 尾部采样（按 TraceID 哈希汇聚，100% 留存错慢）"
  type="左右对比流程图"
  goal="彻底看透尾采样如何用适度内存与一致性哈希前置路由，换取「省 95% 存储费 + 零漏抓致命偶发报错」的巨大收益"
>

- **整体布局**：左栏画「Head 头部采样（入口抛硬币）」，右栏画「Tail 尾部采样（两层 Collector 架构）」。
- **核心元素与标注**：
  - **左栏**：1000 条请求流（990 条绿快、**9 条红错、1 条黄慢**）撞上入口“1% 骰子” → 漏出的只有 10 条绿快请求！**红错与黄慢全被灰框叉掉（`LOST!` 标红叹号）**。
  - **右栏**：上游服务全量吐出 Span → 经过 **`Layer 1: OTel 网关层（Load Balancing Exporter，标注 hash(TraceID) 一致性路由！）`** → 确保同一个 Trace 的所有 Span 汇聚进 **`Layer 2: 同一台采样 Collector 内存缓冲`** → 策略闸门：`IF error OR latency > 1s → 100% KEEP!`（全部红错与黄慢绿灯存入 Tempo/Jaeger！）｜`ELSE 正常请求 → 只留 1%！`。
- **关键流向与高亮**：右栏底部用橙色小注脚标明权衡代价：「代价：多一层按 TraceID 哈希分发 + 缓冲内存成本；但排查疑难偶发故障效率提升百倍！」

</DiagramSlot>

## 4. 三支柱大一统与 15 秒破案实战（`Exemplars` + 告警防疲劳）

过去哪怕三套系统全装齐了，排查还是得开三个浏览器标签页手动复制粘贴时间戳去人肉对齐。现代云原生可观测性栈（例如 Grafana 全家桶：`Prometheus/Mimir + Tempo + Loki`）已经用 **`Exemplars`（指标样例锚点）** 和 **关联跳转** 把三根柱子彻底焊死在了一起！

### 4.1 亲眼走一遍现代 SRE 的“15 秒光速破案动线”

1. **第 0 秒（症状告警触发）**：不是“CPU > 80%”，而是 **“结账接口过去 5 分钟 P99 延迟突破 1.5s，预计 30 分钟内烧光本周错误预算（SLO Burn Rate Alert）！”**——*告别每天 200 条无效噪音短信（告警疲劳）！*
2. **第 3 秒（Metrics → Traces 一键穿越）**：值班同学打开 Grafana P99 折线图，看到尖刺顶上浮着几个闪烁的小菱形点——这就是 **`Exemplars`**（Prometheus 抓取 `Histogram` 桶时，顺手把某条真正落进慢桶的 **`trace_id="4bf92f..."`** 塞在桶旁边一起上报！）。**鼠标轻轻一点这个小菱形，屏幕直接弹开 `Tempo / Jaeger` 对应的那条真实 Trace 瀑布图！**
3. **第 8 秒（Traces 锁定真凶节点）**：瀑布图一眼看清：`gateway` 1920ms 里，`inventory-svc` 内部的一条 `MySQL UPDATE` 占了 **1840ms**，并且状态标红。
4. **第 12 秒（Traces → Logs 精准落地）**：点击这个慢 Span 右侧的 **`Logs for this span`** 按钮，Grafana 自动带着 **`{service="inventory-svc"} |= "4bf92f3577b34da6a3ce929d0e0e4736"`** 和精确的 10 秒时间窗跳进 **`Loki`**，当场抓获那一行结构化日志：`"err_code": "DB_LOCK_TIMEOUT", "sku_id": "hot-iphone-17"`！

**全程 15 秒，不需要登录一台 SSH 跳板机，不需要盲目猜哪里挂了！**

<DiagramSlot
  id="cn-obs-06-exemplar-15s-drill"
  title="终极大一统：从 Grafana P99 尖刺的 Exemplar 锚点，15 秒一键穿透三支柱抓获真凶日志"
  type="四步联动界面流转图"
  goal="建立现代大厂排障的肌肉记忆——不再人工对着三个孤立网页肉眼比对时间戳，而是靠 Exemplar + trace_id 实现丝滑下钻"
>

- **整体布局**：从左到右横向串联四张精简“控制台窗口卡片”，用粗亮的蓝色跳转箭头标出秒数与携带的钥匙 ID。
- **核心元素与标注**：
  - 卡片 1（`t=0s · Alert`）：**SLO 告警卡片**「`checkout` P99 > 1.5s（用户受影响症状告警，拒绝 CPU 噪音！）」
  - 卡片 2（`t=3s · Metrics / Grafana`）：**Prometheus 直方图 P99 折线图**，尖刺顶峰用闪亮菱形标出 **`Exemplar {trace_id="4bf92f..."}`**（鼠标点击图标！）
  - 卡片 3（`t=8s · Traces / Tempo`）：**瀑布图自动展开**，深红高亮 `inventory-svc → MySQL UPDATE (1840ms)`，右侧弹出按钮 `Logs for this Span`
  - 卡片 4（`t=12s · Logs / Loki`）：自动带入查询 `{service="inventory-svc"} |= "4bf92f..."` → 命中唯一一行高亮报错日志 **`DB_LOCK_TIMEOUT`（热销 SKU 行锁竞争！）**
- **关键流向与高亮**：画布下方加一条进阶彩蛋小条：「Lv3 第四支柱预告：如果连慢 SQL 都没有、纯 CPU 飙高，就靠 **Continuous Profiling（持续性能剖析，如 Pyroscope / OTel Profiles）** 直接定位到吃 CPU 的具体代码函数行！」

</DiagramSlot>

### 4.2 顺手记住 3 条生产反模式避坑铁律

1. **按“用户症状”告警，别按“机器原因”狂叫**：CPU 95% 但接口 P99 还是 20ms、错误率 0%——半夜 3 点把 SRE 叫醒干嘛？把 **SLA/SLO（如 99.9% 可用性）错误预算燃烧率** 作为电话叫醒级（P0/P1）告警；CPU/内存趋势放白天工单看。
2. **严控全栈遥测账单（`FinOps` 云成本精细化运营意识）**：大厂里经常发生“**可观测性账单高达基础设施总成本 15% ~ 30%**”的荒诞现象！降本四板斧：**砍掉无用 Debug 日志（或改异步/降级）、用 Loki/ClickHouse 替代高配全索引 ES、上尾部采样砍掉 99% 平庸成功 Trace、清理无人看过的冗余 Prometheus 指标与高基数 Label！**
3. **监控系统本身要与被监控业务物理隔离**：千万别把 Prometheus 和 Alertmanager 部署在和订单业务同一组容易被打爆的 K8s 节点上！业务集群雪崩时，你的报警系统必须活得好好的。

## 5. 常见追问

**第 1 问（校招基础）：监控（Monitoring）和可观测性（Observability）有什么区别？它包含哪三大支柱？**
> 回答主线：用最传神的“已知故障 vs 未知故障”破冰——传统监控盯 CPU/内存等预先猜到的阈值（Known Unknowns），在微服务里经常出现“指标全绿但某类特定用户卡死”的盲区；可观测性强调靠外部遥测数据反推从未见过的新故障（Unknown Unknowns）。三支柱分工清晰：**Metrics（Prometheus）** 看宏观趋势和报警，**Traces（OTel + Tempo/Jaeger）** 看请求跨服务卡在哪一跳，**Logs（Loki/ELK）** 看具体出错的参数与堆栈详情。

**第 2 问（Prometheus 原理深挖）：Prometheus 为什么用 Pull 拉模式？4 种指标里怎么正确统计全局 P99 延迟？有没有遇到过 Prometheus OOM？**
> 回答主线：先点明 Pull 的核心优势（天然探测 `up` 存活、控制抓取压力、本地 `curl /metrics` 好调试、契合 K8s 服务发现），短任务才搭 `Pushgateway`。接着甩出硬核数学证明：**绝不能把各实例上报的 `Summary` P99 求平均！** 必须使用 **`Histogram`** 按固定/原生分桶统计，用 `sum(rate(..._bucket[5m])) by (le)` 先跨节点合并桶计数，再用 `histogram_quantile(0.99, ...)` 求全局真实 P99。最后谈 OOM 惨案——**高基数标签（High Cardinality）** 把 `user_id`、`order_id` 或原始带 ID 的 URL 放进 Label，引发时间序列笛卡尔积爆炸直接吃爆内存；铁律是 Label 必须有界枚举（路由改模板 `/users/:id`），无界 ID 只进 Logs/Traces。

**第 3 问（日志架构选型）：你们项目日志用的 ELK 还是 Loki？为什么很多公司从 ELK 迁到了 Loki？**
> 回答主线：先讲清两者根本的存储索引差异——ELK（Elasticsearch）给每条日志正文的每个词建全量**倒排索引**，跨月冷门词搜索飞快，但索引体积膨胀、JVM 内存与 SSD 成本极高；Loki 借鉴 Prometheus 思路，**只索引低基数标签（如 `app/env/level`）**，原始正文高压缩存进便宜的对象存储（S3/OSS），查询时按标签缩小范围再并行扫描，典型排障场景下成本直降大半。诚实补一句权衡：如果需要跨数月无标签大海捞针做重度安全审计全文检索，ES 依然不可替代；日志结构化（JSON）和 PII 敏感字段脱敏是两套方案都必须守住的底线。

**第 4 问（Tracing 深度追问）：全链路追踪怎么跨微服务和消息队列透传？如果 QPS 10 万，全量存 Trace 存不起，怎么采样最合理？**
> 回答主线：解释 **`W3C Trace Context` 标准头 `traceparent`**（`version-trace_id-parent_id-flags`）以及在异步线程/MQ Header 中透传防止断链，并通过 **OpenTelemetry Collector** 解耦厂商绑定。采样方案直击痛点——**头部采样（Head-based）** 在入口瞎抛硬币（如 1%），省资源但大概率把最致命的 0.05% 偶发报错丢光；**尾部采样（Tail-based）** 等整条 Trace 跑完再决策，做到 **100% 保留所有 Error 和慢请求 + 少量正常基线**。关键加分点：立刻补上工程代价——**前面必须加按 `TraceID` 做一致性哈希路由的 Load Balancing Exporter**，保证同一条 Trace 的全部 Span 落到同一台 Collector 内存里才能正确判定，并规划好内存缓冲防 OOM。

**第 5 问（进阶实战终极闭环）：假设线上突然报结账接口 P99 飙升，你平时怎么把 Metrics、Logs、Traces 串联起来在 1 分钟内定位到根因？顺便怎么控制可观测性账单？**
> 回答主线：完整演示“**15 秒破案黄金动线**”——靠 **SLO 症状告警**触发（避免 CPU 假警报疲劳）→ 打开 Grafana 直方图 P99 毛刺点击 **`Exemplar` 样例点**（关联着 `trace_id`）直跳 Tempo/Jaeger 瀑布图 → 一眼看出耗时 96% 卡在哪个下游服务的哪条 SQL Span → 一键 `Logs for this Span` 带着 `trace_id` 跳进 Loki 锁定锁等待超时/具体参数报错日志。收尾展现 FinOps 视野：把可观测性成本控制在合理水位（砍无关 Debug 日志、Loki 替代全索引 ES、尾采样去平庸流量、清理冗余指标和高基数标签），同时物理隔离监控与业务集群避免“业务雪崩时报警失明”。

---

> **板块 07 云原生生态圆满通关！** 至此你已经把现代云原生生态最硬核的四块拼图全部咬合在一起：**入口流量大门（Nginx/Envoy/APISIX）→ 内部零信任网格（Istio/Ambient）→ 自动化声明交付（Terraform/Helm/ArgoCD）→ 全栈透视眼（Prometheus/Loki/OTel）**。回看 [全景技术选型地图](/00-roadmap/02-tech-selection-map)，这套云原生基建正是支撑后续高并发系统设计、全球多活与企业生产落地的终极底座！
