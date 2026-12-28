---
title: Redis 零基础实战入门：9 种数据结构常用命令与真实业务映射
description: 在钻进 SDS/listpack/跳表之前，用“星河商城”实战场景从零建立 Redis 内存 K-V 直觉、Key 命名规范与 TTL 铁律，逐一拆解 5 大基础类型与 4 大进阶武器（Bitmap 12MB 存 1 亿签到、HyperLogLog 12KB 算千万 UV、GEO、Stream），附全场景命令速查表与禁 KEYS * 等生产起步禁令。
---

# Redis 零基础实战入门：9 种数据结构常用命令与真实业务映射

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [启蒙 ③ 客户端/服务器/端口](/00-roadmap/primer-03-web-http-json-api) 与 [启蒙 ④ 哈希表与复杂度直觉](/00-roadmap/primer-04-data-structures-and-bigo)（学完本篇后即可顺滑进入 [Redis 底层数据结构与 I/O 多线程](/04-databases-nosql-analytics/redis/01-data-structures-and-io)）
> **核心内容**：
> - 既然已经有了稳固的 MySQL，为什么现代全栈项目几乎无一例外还要再搭一个 **Redis**？它们到底是谁替谁挡子弹？
> - 生产环境怎么给 Redis 的 Key 起名字才不会“一年后没人敢删、重名互盖、内存爆满”？为什么缓存几乎必须设 `TTL`？
> - 一次性用大白话和真实命令彻底掌握 **9 大核心数据类型**（`String`、`Hash`、`List`、`Set`、`ZSet` + `Bitmap`、`HyperLogLog`、`GEO`、`Stream`），学会看到需求秒选最省内存的数据结构。
> - 为什么刚入职的实习生在生产敲了一句 `KEYS *` 就可能被当场请去喝茶？

## 0. 刚学会 MySQL，为什么还要多学一个 Redis？

假设你开发了「星河商城」上线了。平时每秒只有 100 个用户逛首页、查商品详情，MySQL 优哉游哉，CPU 占用只有 5%。

突然公司请了顶流主播带货，晚上 8 点整瞬间涌进来 **5 万个用户**，全在疯狂刷新“商品 `9001` 的详情”和“当前剩余点赞数”。几秒之内，MySQL 的连接池打满、CPU 飙到 100%、磁盘狂响，整个网站白屏转圈——连原本正常付款的订单接口都被一起拖死了。

本质原因特别朴素：**硬盘和内存的速度差了几百到几千倍，而且 MySQL 每次还要解析 SQL、检查事务锁、写日志保证断电不丢。** 可是“热门商品标题”“实时点赞数”“验证码 5 分钟过期”这些高频热数据，根本不需要每一次读取都大费周章去盘问硬盘！

**Redis（Remote Dictionary Server）** 就是帮 MySQL 挡在门前的 **“极速内存接待台”**：
- 它把数据直接放在 **内存（RAM）** 里（微秒级甚至百纳秒级操作），跳过 SQL 解析，直接通过极其简短的命令按 Key 读写。
- 它不是用来“替代 MySQL 当唯一账本”的（毕竟内存比硬盘贵几十倍，且机器一断电可能丢最近一小段未落盘数据），而是用来承担**热点缓存、高频计数、临时会话/验证码、排行榜、分布式锁、轻量去重**等最抗压的脏活累活。
- **常见直觉印象**：默认端口 `6379`，平时用命令行客户端 **`redis-cli`** 连上就能像敲对话一样发命令（生产里当然是用 Java/Go/Python 客户端库连它）。核心命令执行是**单线程串行**的——听起来像缺点，其实正是它不怕多线程抢锁、天然支持 **`INCR` 原子自增不会并发丢数** 的大秘诀！

*(注：下文所有命令返回均标注为“基于前序命令状态的预期输出示意”，并非实机日志；你用本机或 Docker 启动 `redis:7` 后打开 `redis-cli` 即可逐条复现。)*

## 1. 上手必懂的三个地基：逻辑库、Key 命名规范与 TTL

在猛敲命令之前，先把这三个最容易踩坑的“规矩”立起来：

<DiagramSlot
  id="redis-base-01-kv-model-and-naming"
  title="Redis 全局内存字典视图、冒号命名空间分层与 TTL 倒计时机制"
  type="架构分层与键值示意图"
  goal="建立 Redis 扁平 Key-Value 心智模型，学会像目录树一样规范命名 Key 并养成必设 TTL 的好习惯"
>

- **整体布局**：左侧画「客户端 `redis-cli` / 应用代码（发送命令 `SET` / `GET`）」；中间大框为「Redis 内存键空间（单层扁平字典，无 SQL 表概念）」；右侧列出每条 Key 旁挂着的「倒计时小闹钟（TTL）」。
- **核心元素与标注**：
  - 内存字典内用 4 条规范 Key 展示“用冒号模拟文件夹”：`mall:user:profile:10086 → Hash`、`mall:cart:10086 → Hash`、`mall:sms:code:13800138000 → String (TTL 298s)`、`rank:points:202612 → ZSet (TTL 30d)`。
  - 顶部画一个灰底划掉的小标签 **`SELECT 0~15（生产慎用多逻辑库！）`**，标注：“Cluster 集群模式下**只支持 `db 0`**，多业务请拆独立实例或用 Key 前缀隔离！”
  - 下方对比反面教材红框：`a`、`test_1`、`用户资料 张三`（标注“重名互盖、含空格/中文、无前缀导致无法排查大 Key 和归档！”）。
- **关键流向与高亮**：把 `TTL = -1` 标成红色隐患标签 **`永不过期（当心内存泄漏撑爆）`**，`TTL = -2` 标成灰色 **`已过期/不存在`**。

</DiagramSlot>

1. **Key 命名规范：`业务:模块:实体:主键[:子维度]`**
   Redis 没有“表”的概念，所有 Key 挤在同一个扁平大字典里。用英文冒号 `:` 分隔出清晰层级（现代可视化工具如 RedisInsight 会自动把相同前缀折叠成文件夹！）。
   - **✅ 规范**：`mall:product:9001`、`mall:sms:login:13800138000`、`social:follow:10086`
   - **❌ 禁止**：含空格、换行、无意义缩写、超长句子（记住 Key 本身也占宝贵内存！）。
2. **`TTL`（Time To Live，生存时间）——内存保命符**
   硬盘动辄几个 TB，内存往往只有几十 GB。**工程铁律：凡是缓存类、验证码、限流窗口、临时锁，写入时必须顺手带上过期时间！**
   - `EX 300`：300 秒后自动过期；`PX 500`：500 毫秒后过期。
   - `EXPIRE key 60`：给已有 Key 补设过期时间；`TTL key`：查看剩余秒数（返回 **`-1`** 代表永不过期，返回 **`-2`** 代表 Key 不存在或已过期）。
   - **隐蔽新手坑**：执行 `SET key value`（没带 `EX` 或 `KEEPTTL`）会**悄悄把原来的过期时间清空变回 `-1` 永不过期！**

## 2. 9 大核心数据类型逐一实战拆解

记住一个新手超级容易混淆的词：**Redis 里说的“9 种数据类型”，指的是 `Value` 的类型！`Key` 永远是二进制安全的字符串！**

先看前 **5 大基础类型**，它们能覆盖日常开发 90% 的场景：

<DiagramSlot
  id="redis-base-02-five-basic-types"
  title="Redis 5 大基础数据类型直观形态与访问入口总览"
  type="数据结构对比卡片图"
  goal="零基础一图看懂 String、Hash、List、Set、ZSet 各自长得像生活里的什么容器，绝不再把它们用混"
>

- **整体布局**：横向五栏卡片，每栏从上到下包含「生活比喻图标」「内存逻辑结构示意」「代表性 Key 例子」「最擅长的一件事」。
- **核心元素与标注**：
  - **String（单格储物柜）**：一个格子里放 `"hello"` 或整数 `42`；例子 `mall:stock:9001`；特长：单值缓存、O(1) 原子计数 `INCR`、分布式锁。
  - **Hash（带标签的档案袋）**：内部多个 `field -> value` 小格（如 `9001 -> 2`、`9002 -> 1`）；例子 `mall:cart:10086`；特长：局部读写对象字段，不用整存整取。
  - **List（两头敞开的排队管子）**：有序、可重复，左端 `LPUSH/LPOP`、右端 `RPUSH/RPOP`；例子 `mall:feed:latest:10086`；特长：最新消息时间线、简单阻塞队列。
  - **Set（不重复的摇号抽签箱）**：无序、元素绝对唯一（`10086`, `10087`）；例子 `mall:like:post:501`；特长：去重点赞、随机抽奖、`SINTER` 算共同好友。
  - **ZSet（带成绩单的排行榜）**：元素唯一 + 每个人挂一个 `score` 浮点数，自动按分数排序；例子 `rank:points:202612`；特长：实时 Top-N 榜单、按时间戳出队的延迟队列。
- **关键流向与高亮**：在 `List` 上标红提醒“两头快 `O(1)`，查中间慢 `O(N)`”；在 `ZSet` 上标绿突出“既能查某人分数，又能按分数排名/切片”。

</DiagramSlot>

### 2.1 五大基础类型：命令与真实业务手把手演练

#### 1. `String`（最万能的基础类型，最大可存 512MB——但严禁真塞几百 MB！）

除了存缓存 JSON、登录 Session，它的真正杀手锏是**原子自增**与**条件互斥写入**：

```text
# 1) 缓存 + 过期时间（手机验证码 5 分钟失效）
SET mall:sms:login:13800138000 "492817" EX 300
# 预期输出：OK

GET mall:sms:login:13800138000
# 预期输出："492817"

# 2) 批量读写（把多次网络往返 RTT 压成 1 次！极其提速！）
MSET mall:cfg:timeout "3000" mall:cfg:retry "3"
# 预期输出：OK
MGET mall:cfg:timeout mall:cfg:retry
# 预期输出：1) "3000"  2) "3"

# 3) 原子计数器（秒杀库存扣减 / 文章阅读量 / 接口 1 分钟限流）
SET mall:post:view:501 100
INCR mall:post:view:501
# 预期输出：(integer) 101
INCRBY mall:post:view:501 5
# 预期输出：(integer) 106
DECR mall:stock:9001
# 预期输出：(integer) -1  <-- 新手注意！若提前没初始化，默认从 0 开始减！

# 4) 分布式锁雏形：NX（不存在才写成功）+ EX（防止服务崩溃变死锁！）
SET lock:order:88001 "req-uuid-123" NX EX 10
# 第一次执行预期输出：OK（抢锁成功）
# 10 秒内第二个节点再执行预期输出：(nil)（抢锁失败）
```

*(温馨提醒：上面最后一行只是分布式锁的最小教学雏形——真实生产上还要解决“删错别人的锁”“业务没执行完锁先过期”等并发难题，读到 [缓存三灾与分布式锁](/04-databases-nosql-analytics/redis/04-production-patterns) 会用 Lua 脚本 + Redisson 完整拆透！)*

#### 2. `Hash`（对象局部更新神器，购物车首选）

**直觉痛点**：如果把用户购物车拼成一坨 JSON 串 `{"9001": 2, "9002": 1}` 塞进 `String`，每当用户点一下 `+` 给 `9001` 加 1 件，你得先把整段 JSON 拉回应用服务器、反序列化、改数字、再序列化写回去——不仅浪费带宽，两个人/两台设备同时加购不同商品还会**互相覆盖丢数据**！换成 `Hash` 直接在 Redis 内部改单个字段：

```text
# 给用户 10086 的购物车加入商品 9001（2 件）和 9002（1 件）
HSET mall:cart:10086 sku:9001 2 sku:9002 1
# 预期输出：(integer) 2

# 点击“+1”，原子递增单个字段，完全不影响 sku:9002！
HINCRBY mall:cart:10086 sku:9001 1
# 预期输出：(integer) 3

# 读取单个商品数量 / 删除单个商品
HGET mall:cart:10086 sku:9001
# 预期输出："3"
HDEL mall:cart:10086 sku:9002
# 预期输出：(integer) 1

# 读取整个小对象（仅限确定字段数很少时用，如购物车一般几十项！）
HGETALL mall:cart:10086
# 预期输出：1) "sku:9001"  2) "3"
```

#### 3. `List`（双端链表/队列：时间线与阻塞任务）

像一根两头都能塞能拔的吸管，天然**有序且允许重复**：

```text
# 场景 A：用户最新动态时间线（新发动态从左边插，保证第 0 号永远最新！）
LPUSH mall:feed:10086 "msg_101" "msg_102" "msg_103"
# 预期输出：(integer) 3  （此时列表从左到右：msg_103, msg_102, msg_101）

# 只查最新 2 条（左闭右闭下标！0~1 表示前两个元素）
LRANGE mall:feed:10086 0 1
# 预期输出：1) "msg_103"  2) "msg_102"

# 只保留最近 100 条，防止列表无限膨胀变大 Key！
LTRIM mall:feed:10086 0 99
# 预期输出：OK

# 场景 B：轻量 FIFO 队列（左进 RPUSH 右出 LPOP，或右进左出）
RPUSH mall:job:email "send:1001" "send:1002"
# 阻塞弹出（最多等 5 秒，队列有货立刻返回，没货不空转烧 CPU！）
BLPOP mall:job:email 5
# 预期输出：1) "mall:job:email"  2) "send:1001"
```

**踩坑提醒**：`List` 拿来做重要业务队列（如订单付款通知）非常危险——`LPOP` 一弹出，如果消费者进程刚好崩了，**这条消息就永远人间蒸发了**（没有 ACK 确认机制！需要轻量可靠队列请往后看 `Stream`）。

#### 4. `Set`（无序集合：去重、抽奖与共同好友）

只要业务出现 **“不能重复”“随机抽一个”“查两个人有什么交集”** 这三个信号，立刻想起 `Set`：

```text
# 记录谁关注了大 V（天然去重，重复关注不报错只返回 0）
SADD social:follow:10086 "u1" "u2" "u3"
# 预期输出：(integer) 3
SADD social:follow:10087 "u2" "u3" "u4"
# 预期输出：(integer) 3

# 查是否已点赞/关注（O(1) 极快！）
SISMEMBER social:follow:10086 "u2"
# 预期输出：(integer) 1

# 算共同关注（交集 SINTER）、全部关注（并集 SUNION）、可能认识的人（差集 SDIFF）
SINTER social:follow:10086 social:follow:10087
# 预期输出：1) "u2"  2) "u3"
SDIFF social:follow:10087 social:follow:10086
# 预期输出：1) "u4"  （10087 关注了但 10086 还没关注，推荐给 10086！）

# 抽奖场景：SPOP 抽出即删除（不重复中奖）；SRANDMEMBER 抽完放回
SPOP mall:lottery:202612 1
# 预期输出：1) "u3"（随机抽中一位）
```

*(性能防坑：线上千万级大集合做 `SINTER` 会堵死单线程！大交并差建议拆批、放从库或用 `SINTERSTORE` 异步离线算好缓存结果。)*

#### 5. `ZSet`（有序集合：实时排行榜与轻量延迟队列）

`ZSet` 堪称 Redis 的颜值担当——每个元素（`member`）唯一，同时自带一个双精度浮点数 **`score`**，永远自动按分数排好队：

```text
# 写入积分榜（注意语法顺序：先 score 分数，再 member 成员！）
ZADD rank:points:202612 120 "alice" 350 "bob" 280 "carol"
# 预期输出：(integer) 3

# alice 完成任务加 200 分（立刻变为 320，自动跃升第 2 名！）
ZINCRBY rank:points:202612 200 "alice"
# 预期输出："320"

# 查积分前 3 名（REV 表示倒序从高到低，WITHSCORES 连分数一起返回）
ZREVRANGE rank:points:202612 0 2 WITHSCORES
# 预期输出：1) "bob" 2) "350" 3) "alice" 4) "320" 5) "carol" 6) "280"

# 查 alice 排名（从 0 开始计！0 是第 1 名，1 是第 2 名！）
ZREVRANK rank:points:202612 "alice"
# 预期输出：(integer) 1

# 延迟队列用法：score 存到期 Unix 秒时间戳，定时拉取 [0, 当前时间] 的任务
ZADD mall:delay:unpaid 1798230000 "order:88001"
# 注：Redis 6.2+ 推荐统一使用 ZRANGE mall:delay:unpaid 0 1798230050 BYSCORE LIMIT 0 10 替代旧命令 ZRANGEBYSCORE
ZRANGEBYSCORE mall:delay:unpaid 0 1798230050 LIMIT 0 10
# 预期输出：1) "order:88001"
```

### 2.2 四大进阶武器：省出百倍内存与解锁新能力

理解完 5 大基础结构，接下来这 4 个“特种兵”才是面试里最容易拉开差距的亮点：

<DiagramSlot
  id="redis-base-03-bitmap-and-hll"
  title="Bitmap（1 亿用户签到仅 12MB）与 HyperLogLog（12KB 估算千万 UV）内存对比"
  type="内存体量对比与位图结构图"
  goal="直观感受概率与位运算结构如何用几百倍的内存压缩率解决亿级统计问题，并一眼看穿两者的适用红线"
>

- **整体布局**：左半边画 `Bitmap` 的一排 0/1 比特开关灯（每个格子标上 offset 用户编号 `0, 1, 2, ..., 99,999,999`）；右半边画「存 1 亿用户数据的内存柱状对比图」。
- **核心元素与标注**：
  - 左半边 `Bitmap` 连续 1 字节拆成 8 个小格：`offset=0 -> 1`（已签到）、`offset=1 -> 0`、`offset=2 -> 1`……。底部算账公式：`1 亿 bit ÷ 8 = 12,500,000 B = 12.5 MB（按 1024 换算约 11.92 MiB）`。
  - 右半边三根柱子强烈反差：
    - 红柱 **`Set` 精确存 1 亿个用户 ID**：`约数 GB`（还要挂指针和哈希元数据）。
    - 蓝柱 **`Bitmap` 精确存 1 亿个连续用户签到**：`≈ 12 MB`（精准无误差，支持 `AND` 算连续签到！）。
    - 绿柱 **`HyperLogLog` 估算 1 亿页面 UV**：**固定仅 `≈ 12 KB`**（绿字角标：`标准误差约 0.81%！`）。
- **关键流向与高亮**：底部两条红框警戒线——① `Bitmap` 严禁直接把 **64 位雪花大整数 ID** 当 offset（会瞬间开辟几十 GB 空白字符串炸穿内存！）；② `HyperLogLog` 绝不能用来算**发红包人数/精准计费**！

</DiagramSlot>

#### 6. `Bitmap`（位图：本质是 `String` 按比特位操作）

做“1 亿用户每日签到”或“统计 30 天内连续 7 天活跃用户”，如果用 `Set` 存 1 亿个用户 ID，光内存就得几 GB！换 `Bitmap`，每个用户只占 **1 个 bit**（0 = 没签，1 = 已签），**一天 1 亿用户总共只占 `100,000,000 / 8 = 12,500,000 字节 ≈ 11.92 MB`！**

```text
# 给 user_offset = 10086 在 2026-12-25 这天签到置 1
SETBIT sign:20261225 10086 1
# 预期输出：(integer) 0  （返回该位原来的值）

# 查询是否签到
GETBIT sign:20261225 10086
# 预期输出：(integer) 1

# 统计当天总签到人数
BITCOUNT sign:20261225
# 预期输出：(integer) 1

# 杀手锏：位运算 BITOP 算“连续两天都签到”的用户数！
BITOP AND sign:both sign:20261224 sign:20261225
BITCOUNT sign:both
```

*(死穴警告：如果你们系统的 `user_id` 是 19 位雪花算法 ID `1872349182349182345`，直接拿它做 `SETBIT` 偏移量会把中间全填满 0——单个 `String` 超过 512MB 直接报错拒写！必须是紧凑自增 ID，或先用映射/分片缩小范围。)*

#### 7. `HyperLogLog`（基数估算神器：固定 12KB！）

如果你只想知道“星河商城今天首页有多少个**不重复访客 UV**”，不需要反查“具体张三来没来”，也不用精确到个位数——`HyperLogLog` 靠概率论里的极值估算算法，**不管塞进去 10 万还是 1 亿个访客 ID，内存占用始终死死封顶在约 `12 KB`，标准误差仅约 `0.81%`！**

```text
PFADD uv:home:20261225 "u1" "u2" "u1" "u3"
# 预期输出：(integer) 1  （内部基数估测有变化返回 1）

PFCOUNT uv:home:20261225
# 预期输出：(integer) 3  （小数据非常准，亿级数据时允许 ±0.81% 误差）

# 合并过去 7 天的 UV 去重统计！
PFMERGE uv:home:week uv:home:20261219 uv:home:20261220 ... uv:home:20261225
```

#### 8. `GEO`（地理位置：附近 5km 的外卖骑手）

底层其实偷偷复用了 `ZSet`（把二维经纬度网格按 Z 字形曲线折叠成一维 52 位 Geohash 整数塞进 `score` 里——地理位置越近的点整数前缀越相似！），让你不用装专业 GIS 数据库就能秒算“附近门店/骑手”：

```text
# 添加骑手坐标（注意顺序：先经度 longitude，再纬度 latitude，最后成员名！）
GEOADD geo:riders:sh 121.4737 31.2304 "rider:A" 121.4850 31.2350 "rider:B"
# 预期输出：(integer) 2

# 计算两个骑手之间的直线距离
GEODIST geo:riders:sh "rider:A" "rider:B" km
# 预期输出：约 "1.1892"（km）

# 搜索指定坐标方圆 5km 内最近的骑手（Redis 6.2+ 推荐 GEOSEARCH 替代已废弃的 GEORADIUS！）
GEOSEARCH geo:riders:sh FROMLONLAT 121.4750 31.2310 BYRADIUS 5 km ASC WITHDIST COUNT 5
# 预期输出：按距离从近到远列出 rider:A、rider:B 及其公里数
```

#### 9. `Stream`（带 ACK 和消费者组的轻量可靠消息流）

前面说过 `List` 做队列没 ACK 会丢消息；Redis 的另一个旧功能 `Pub/Sub`（发布订阅）更惨——**消息发出去那一秒如果没人在线听，直接石沉大海，也不持久化**！于是 Redis 5.0 借鉴 Kafka 思路推出了 **`Stream`**：每条消息带全局有序 ID、支持多消费者组（Consumer Group）、支持未确认消息挂起列表（`PEL`）和 `XACK` 确认！

<DiagramSlot
  id="redis-base-04-geo-and-stream"
  title="Stream 轻量消息流架构：消费者组、PEL 待确认列表与 XACK 闭环"
  type="消息流转拓扑图"
  goal="一眼看懂 Stream 为什么比 List 和 Pub/Sub 可靠得多，以及它和 Kafka/RocketMQ 的能力边界"
>

- **整体布局**：左端为「生产者 `XADD`」；中间为一条横向时间轴「`Stream: mq:order:paid`（按时间戳-序号递增的消息块 `1798...-0`、`...-1`、`...-2`）」；右端上下挂两个消费者组 `cg-email`（含消费者 `w1`/`w2`）和 `cg-points`。
- **核心元素与标注**：
  - 同一条消息既会被投递给 `cg-email` 组里的**其中一个**工人（竞争消费），也会同时投递给 `cg-points` 组（广播多订阅）。
  - 在 `cg-email` 下方单独画一个小盒 **`PEL（Pending Entries List，未确认列表）`**：`w1` 用 `XREADGROUP` 拿走 `msg-1` 后它立刻进入 PEL；正常处理完调用 `XACK` 才从 PEL 移除；如果 `w1` 当场崩溃，后续可通过 `XAUTOCLAIM` 把超时的 `msg-1` 接管重放！
- **关键流向与高亮**：底部标出容量边界提示——“必须配 `MAXLEN ~ 100000` 裁剪防止把内存撑爆！超大吞吐与长久积压仍请交给 Kafka / RocketMQ。”

</DiagramSlot>

```text
# 生产者追加一条消息（* 表示自动生成毫秒时间戳-序号 ID，MAXLEN ~ 控制最大长度防 OOM）
XADD mq:order:paid MAXLEN ~ 100000 * order_id "88001" amount "199.00"
# 预期输出："1798230001234-0"

# 创建消费者组（$ 表示只读从现在起的新消息，0 表示从头读；MKSTREAM 表示若 Stream 尚不存在则自动新建空流避免报错）
XGROUP CREATE mq:order:paid cg-email $ MKSTREAM
# 预期输出：OK

# 消费者 w1 拉取新消息（> 表示还没发给任何组内成员的新消息，最多阻塞 2 秒）
XREADGROUP GROUP cg-email w1 COUNT 1 BLOCK 2000 STREAMS mq:order:paid >
# 预期输出：返回刚才那条 order_id=88001 的消息

# 业务发邮件成功后确认 ACK（从 PEL 移除）
XACK mq:order:paid cg-email "1798230001234-0"
# 预期输出：(integer) 1

# 查看尚未 ACK 的消息积压（排障神器）
XPENDING mq:order:paid cg-email
```

### 2.3 一张全场景业务 → Redis 数据结构与命令速查表

| 真实业务需求 | 首选数据类型 | 核心命令组合 | 为什么选它 / 避坑一句 |
| :--- | :--- | :--- | :--- |
| 热点商品详情缓存 | `String` | `SET ... EX` / `GET` / `MGET` | 简单直接；必设随机抖动 TTL 防雪崩 |
| 短信验证码 5 分钟失效 | `String` | `SET ... EX 300` / `GET` / `DEL` | 天然到期自动清理 |
| 文章阅读量 / 点赞总数 | `String` | `INCR` / `INCRBY` | 单线程原子自增不丢数 |
| 接口单机/集群简单限流 | `String` / `ZSet` | `INCR`+`EXPIRE` 或 `ZADD`+`ZREMRANGEBYSCORE` | 精确滑动窗口用 `ZSet`（防临界突发） |
| 轻量分布式锁 | `String` | `SET key val NX EX` + Lua 删锁 | 生产推荐用 Redisson（含看门狗续期） |
| 电商购物车 / 局部改属性 | `Hash` | `HSET` / `HINCRBY` / `HDEL` | 改单个字段不覆写整个对象 |
| 个人最新 100 条动态 | `List` | `LPUSH` + `LTRIM 0 99` + `LRANGE` | 定长截断防无限膨胀 |
| 帖子点赞用户去重列表 | `Set` | `SADD` / `SREM` / `SISMEMBER` / `SCARD` | 天然去重、O(1) 判存在 |
| 共同好友 / 共同关注 | `Set` | `SINTER` / `SDIFF` | 大集合慎在线上直接交集 |
| 抽奖（一人限中一次） | `Set` | `SPOP` | 弹出即移除 |
| 游戏/积分实时排行榜 | `ZSet` | `ZADD` / `ZINCRBY` / `ZREVRANGE` | 自动有序、O(logN) 更新 |
| 轻量级订单超时延迟队列 | `ZSet` | `ZADD score=expire_ts` + `ZRANGEBYSCORE` | 生产强可靠延迟推荐 RocketMQ |
| 亿级用户每日签到 | `Bitmap` | `SETBIT` / `GETBIT` / `BITCOUNT` / `BITOP` | 1 亿人 1 天仅 ~12MB；禁稀疏大 ID |
| 千万级页面去重访客 UV | `HyperLogLog` | `PFADD` / `PFCOUNT` / `PFMERGE` | 固定 ~12KB，误差 ~0.81% |
| 附近 5km 外卖骑手/门店 | `GEO` | `GEOADD` / `GEODIST` / `GEOSEARCH` | 先经度后纬度，别写反！ |
| 轻量级带 ACK 异步事件 | `Stream` | `XADD` / `XREADGROUP` / `XACK` | 必配 `MAXLEN ~`；大流量选 Kafka |

## 3. 生产环境起步五大禁令与排障实战

学会了命令，先在工位电脑贴一张**保命红线表**——下面第 1 条已经送走过无数刚毕业的同学：

### 禁令 1：绝对禁止在生产执行 `KEYS *`（哪怕带前缀 `KEYS mall:*` 也不行！）

Redis 执行命令的主线程是**单线程**的。当你在一台装有 5,000 万个 Key 的生产 Redis 上敲下 `KEYS mall:user:*` 时，主线程会立刻放下手头所有正常的登录、下单、查询请求，**闷头从头到尾扫完整个 5,000 万 Key 的大字典**，哪怕只耗时 2 秒钟——这 2 秒里整个公司几万 QPS 的请求全部超时雪崩、哨兵甚至误判主节点“挂了”触发灾难级主从切换！

<DiagramSlot
  id="redis-base-05-keys-vs-scan"
  title="KEYS *（一次性堵死单线程 2 秒）vs SCAN（游标分批穿插执行）时间轴对比"
  type="时间轴并发调度图"
  goal="彻底看懂单线程 Redis 为什么绝对不能执行 O(N) 全量扫描命令，以及 SCAN 的游标机制是如何不阻塞业务流量的"
>

- **整体布局**：上下两条横向时间轴（从左到右 0ms → 2000ms），色块代表主线程每一毫秒在干什么。
- **核心元素与标注**：
  - **上方时间轴（`KEYS mall:*`）**：一整条长达 2000ms 的刺眼红条写着 **`全量扫 5000 万 Key（主线程完全占死！）`**；下方挤着一排被打红叉的蓝色请求 `登录/查商品/扣库存 全部超时 504！`。
  - **下方时间轴（`SCAN 0 MATCH mall:* COUNT 500`）**：红条被切成极短的微片（每片 < 1ms：`SCAN cursor1`、`SCAN cursor2`、`SCAN cursor3`...），**每两片之间立刻穿插放行正常的蓝色业务请求（`GET/SET/INCR`）！**
- **关键流向与高亮**：右下角附注 `SCAN` 的两个小脾气——① **`COUNT` 只是“建议值”**，返回数量可能多也可能少（甚至为空，只要游标没变回 `0` 就必须继续迭代！）；② **弱一致性**（期间若有扩容/增删，可能返回重复 Key，业务侧需用 Set 去重！）。

</DiagramSlot>

```text
# ✅ 正确替代方案：从游标 0 开始，每次扫一小批，直到返回的下一个游标重新变为 "0" 为止！
SCAN 0 MATCH mall:sms:* COUNT 500
# 预期输出：1) "38492"   <-- 下一次要传的新游标
#           2) 1) "mall:sms:login:138..."  2) ...

SCAN 38492 MATCH mall:sms:* COUNT 500
# ... 反复执行，直至返回游标 "0" 才代表一轮扫描结束
```

### 另外四条上线前必背禁令

2. **禁止对未知规模的集合裸跑 `HGETALL` / `LRANGE 0 -1` / `SMEMBERS` / `ZRANGE 0 -1`**：万一某个大 V 粉丝列表 `Set` 里攒了 200 万个成员（**Big Key 大 Key**），一条 `SMEMBERS` 瞬间把单线程和出口网卡同时打满！大集合遍历统一换用渐进式的 **`HSCAN` / `SSCAN` / `ZSCAN`**，并在设计期就监控大 Key。
3. **禁止删除大 Key 时裸跑同步 `DEL`**：删一个几百万元素的 `Hash` 会卡主线程好几秒；生产用 **`UNLINK key`**（Redis 4.0+），它会瞬间把 Key 从字典里摘掉，然后甩给后台线程慢慢异步释放内存！
4. **禁止不设 `TTL`、禁止把同一批缓存设为同一个死过期时间**：全部挤在凌晨 0 点同时过期会诱发**缓存雪崩**，通常在基准 TTL 上加一点随机抖动（比如 `3600 + rand(0, 300)` 秒）。
5. **禁止生产环境裸奔高危命令**：运维应在配置中通过 **ACL** 或 `rename-command` 禁用/限制 `FLUSHALL`、`FLUSHDB`、`KEYS`、`CONFIG`，防止实习生误连生产库一键清库！

## 4. 选型权衡（Trade-off）与生产实战视角

1. **存对象时，到底用 `String` 存 JSON 还是用 `Hash`？**
   - 如果这个对象**每次都是整读整写**、几乎不改单个字段、且有嵌套子结构（数组/多层对象），**`String` 存 JSON** 更简单直观（省得维护多级拆分），代码也清爽。
   - 如果**高频只改某一个或几个字段**（如购物车数量、用户积分+等级+头像），或者需要给对象里不同字段做原子 `HINCRBY`，**`Hash`** 不仅防并发覆写，还能大幅节省网络带宽！*(提示：下一篇会讲 `Hash` 只有小对象时才走紧凑 `listpack` 编码，字段超阈值也会升级哈希表。)*
2. **`Stream` vs Kafka / RocketMQ 边界**：
   - 团队小、日消息量几万到几十万、不想多运维一套重型 MQ 集群 → **Redis `Stream`** 够用又轻巧。
   - 金融交易、千万级日志/埋点、需要磁盘保存 7 天回溯、严苛持久化不丢消息 → 果断上 [Kafka](/05-message-queues/kafka/01-architecture-and-high-throughput) 或 RocketMQ，别拿昂贵易失的内存去当主力消息盘！
3. **后续学习地图**：掌握了这 9 种结构的“用法”，接下来你就该顺着好奇心往底层钻了——
   - 想知道 Redis 为什么这么快、44 字节 `embstr` 怎么算出来、`listpack` 和跳表长什么样？→ 下一站：[底层数据结构与 I/O 多线程](/04-databases-nosql-analytics/redis/01-data-structures-and-io)
   - 想知道断电了怎么办、内存满了怎么淘汰？→ [持久化与 8 种淘汰策略](/04-databases-nosql-analytics/redis/02-persistence-and-eviction)
   - 想知道哨兵和 Cluster 16384 哈希槽怎么扛高可用？→ [主从、哨兵与 Cluster](/04-databases-nosql-analytics/redis/03-replication-sentinel-cluster)
   - 想知道穿透/击穿/雪崩、双写一致和分布式锁实战？→ [生产实战大全](/04-databases-nosql-analytics/redis/04-production-patterns)

## 5. 常见追问

**第 1 问（校招破冰）：“Redis 常用数据结构有哪些？你们项目里分别用它们干了什么？”**
- **自然串联作答**：先按“5 基础 + 4 进阶”有条理地答——不要只报名字，每个带一个真实场景。比如 `String` 存热点缓存、验证码、原子计数 `INCR` 与互斥锁雏形；`Hash` 存购物车方便 `HINCRBY` 局部改数量；`List` 做定长最新动态列表；`Set` 做点赞去重和 `SINTER` 共同关注；`ZSet` 做实时排行榜和超时延迟队列；进阶里 `Bitmap` 统计签到、`HyperLogLog` 估 UV、`GEO` 查附近骑手、`Stream` 做带 ACK 的轻量事件流。

**第 2 问（场景拷打）：“我要做一个‘1 亿用户每日签到 + 统计连续 7 天签到人数’的功能，怎么设计最省内存？有没有坑？”**
- **自然串联作答**：首选 `Bitmap`，每天一个 Key（如 `sign:20261225`），每位用户占 1 bit，1 亿人一天只要 `12.5MB` 左右，7 天也就 `~87MB`；统计连续 7 天直接用 `BITOP AND` 对 7 张位图做按位与，再 `BITCOUNT` 就能一瞬间算出精确人数。**必说的坑**：不能直接拿 64 位雪花大整数 ID 当 offset，否则会分配超大空白字符串撑爆 `String` 512MB 上限！需要用紧凑连续的自增 ID 或提前做分桶映射。

**第 3 问（继续追问）：“那我要统计首页千万级独立访客 UV 呢？也能用 `HyperLogLog` 算‘今天某个具体用户到底来没来’吗？”**
- **自然串联作答**：统计大盘 UV 非常适合 `HyperLogLog`，不管来 100 万还是 1 亿人，单 Key 固定只占约 `12KB`，标准误差约 `0.81%`，比 `Set` 省出几十万倍内存。但**它绝对不能反查某个特定用户来没来**，因为它是基于概率哈希极值的估算结构，不保存原始元素；需要精确去重或精准发钱计数时，只能用 `Set`、`Bitmap` 或数据库。

**第 4 问（线上事故模拟）：“同事想批量清理 `mall:tmp:*` 开头的缓存，直接连上生产 Redis 敲了 `KEYS mall:tmp:*`，会发生什么？正确做法是什么？”**
- **自然串联作答**：因为 Redis 执行命令的核心线程是单线程的，`KEYS` 会触发全量 `O(N)` 扫描，期间彻底阻塞所有其他正常请求；如果在几千万 Key 的实例上阻塞几秒，会引发接口全线超时甚至触发哨兵误切换。正确做法是使用 **`SCAN cursor MATCH mall:tmp:* COUNT 500`** 分批游标迭代，每次只扫极小一批，让正常读写请求穿插执行；拿到 Key 后若是大 Key 再用异步的 **`UNLINK`** 而不是同步 `DEL` 清理，同时在业务端用集合对 `SCAN` 可能出现的少量重复 Key 做去重。

**第 5 问（架构实战视角收尾）：“既然 Redis 的 `List` 能压入弹出、`Pub/Sub` 能广播、`Stream` 还有消费者组和 ACK，为什么大厂不直接全用 Redis 当消息队列，还要专门运维一套 Kafka？”**
- **自然串联作答**：核心在于 **存储介质与可靠性权衡**。`List` 无 ACK 会丢消息、`Pub/Sub` 不持久化无在线订阅者直接丢失；`Stream` 虽然补齐了 ACK 和多消费组，但数据主要躺在**昂贵的内存**里，既无法像 Kafka 那样低成本把几十 TB 日志在廉价 SSD/HDD 上保留 7~30 天供随时回溯重放，也受限于 Redis 单主节点内存上限和单线程调度吞吐。所以 `Stream` 定位是“中小体量轻量解耦”，海量吞吐与高可靠长留存消息链路依然要交给 Kafka / RocketMQ。
