---
title: 分布式限流、API 网关与 AI Token 配额计费系统（Cloudflare / OpenAI API 级）
description: 超越单机令牌桶：深入拆解大规模分布式限流如何避免每次请求都打 Redis（批量租约本地同步）、滑动窗口精确限流 Lua、多维规则组合与 AI LLM 的 RPM/TPM 双维配额预扣。
---

# 分布式限流、API 网关与 AI Token 配额计费系统（Cloudflare / OpenAI API 级）

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [限流、熔断与分布式 ID](/06-rpc-distributed/09-resilience-and-distributed-id) 与 [Nginx / Envoy / APISIX 网关](/07-cloud-native/ecosystem/01-nginx-envoy-apisix)
> **核心内容**：
> 1. 单机限流算法搬到 200 台网关节点后，为什么“每次请求调一次 Redis `INCR`”本身就会把 Redis 压垮；
> 2. **大厂破局神技：分层本地 + Redis 批量租约同步**（把 Redis QPS 直接砍掉 95%+）；
> 3. **Sliding Window Counter（滑动窗口计数器）Redis Lua** 实现（内存省 100 倍且平滑无边界毛刺）；
> 4. **AI API 时代新考题**：怎么同时按 **RPM（每分钟请求数）+ TPM（每分钟 Token 数）** 做流式预扣与多退少补。

## 0. 为什么“直接 Redis 限流”在高并发下会先挂？

在 [限流、熔断与分布式 ID](/06-rpc-distributed/09-resilience-and-distributed-id) 里，我们讲过固定窗口、滑动窗口、漏桶、令牌桶四大单机算法。可真到了 **Cloudflare / OpenAI API** 这种每秒 100 万请求的网关层，直接每来 1 个请求就往中心 Redis 发一次 **`EVALSHA`**（让 Redis 直接按校验和哈希值执行已缓存 Lua 脚本的命令，省去每次重传整段脚本的带宽），马上会撞上三堵墙：
1. **额外网络延迟**：每个正常 API 请求凭空多加 `0.5~2ms` **`RTT`**（Round-Trip Time，网络包跨机房一去一回的往返耗时）；
2. **热 Key 打爆单分片**：一个热门大客户的 API Key 占全站 20 万 QPS，全部 `INCR` 同一个 Redis Key，单分片 CPU 瞬间 100%；
3. **Redis 挂了怎么办**：全站网关是 **Fail-Open（放行保业务）** 还是 **Fail-Closed（拒绝保数据库）**？

## 1. 四大核心限流算法工程取舍速查

| 算法 | 内存开销 | 临界突刺问题 | 允许合理突发 | 典型适用场景 |
| :--- | :--- | :--- | :--- | :--- |
| **固定窗口（Fixed Window）** | 极小（1 个整数） | **有**（窗口交界处可放大到 **2 倍**） | 弱 | 粗粒度日/月配额统计 |
| **滑动窗口日志（Sliding Log）** | **极大**（存每个请求时间戳） | 无（100% 精确） | 强 | 低 QPS 极敏场景（如验证码） |
| **滑动窗口计数（Sliding Counter）** | 极小（仅前/当前 2 个整数） | **几乎无**（加权近似） | 强 | **通用 API 网关主力推荐** |
| **令牌桶（Token Bucket）** | 极小（令牌数+上次时间） | 可控（桶容量即最大突发） | **最佳** | 对外 SaaS API、下游保护 |

### 1.1 生产最常用的滑动窗口计数 Redis Lua

思想：把时间切成固定小格（比如 1 分钟），用 **“上一分钟计数 × 重叠比例 + 当前分钟计数”** 近似当前滑窗真实请求数，只存 2 个整数就把内存压到几十字节！

```lua
-- KEYS[1]: 上一窗口 Key, KEYS[2]: 当前窗口 Key
-- ARGV[1]: 上一窗口重叠权重 (0~1), ARGV[2]: 限流上限 limit, ARGV[3]: 窗口过期秒数
local prev = tonumber(redis.call('GET', KEYS[1]) or '0')
local curr = tonumber(redis.call('GET', KEYS[2]) or '0')
local est  = prev * tonumber(ARGV[1]) + curr
if est + 1 > tonumber(ARGV[2]) then
    return 0 -- 触发限流，返回 429
end
local nextVal = redis.call('INCR', KEYS[2])
if nextVal == 1 then
    redis.call('EXPIRE', KEYS[2], tonumber(ARGV[3]))
end
return 1     -- 放行
```

## 2. 百万 QPS 分布式限流核心架构：本地缓存 + 批量租约（Batch Leasing）

```text
                ┌─── Gateway Pod 1 (本地内存池：预领 50 个令牌) ───┐
客户端请求 ────►│  98% 请求本地原子扣减，0 网络耗时！              │
                │  快用完或每 200ms 异步向 Redis 申请下一批令牌     │
                └───────────────────────┬──────────────────────────┘
                                        ▼
                            Redis Cluster (全局配额真相源)
```

**三步搞定性能和精度平衡**：
1. **常规热规则本地批量预领（Batching）**：网关节点不再每次扣 `1`，而是一次向 Redis 申请 `N` 个令牌（例如根据当前集群节点数和 QPS 动态算批量大小）。10 万 QPS 的大客户只需每秒打几十次 Redis！
2. **软同步 + 定期校准**：如果限流规则是“每秒 100 次”（小配额、要求极严），则绕过批量直查 Redis Lua；如果配额是“每秒 10,000 次”，允许 1%~3% 轻微误差换取极低延迟和极稳 Redis。
3. **故障降级开关（Fail-Open vs Fail-Closed）**：
   - **普通业务读限流** → **`Fail-Open`（故障时放行）**：像商场闸机断电时自动抬杆让人正常通行——绝不能因为限流组件挂了就把全站正常用户全关在门外；
   - **扣费 / 防刷短信 / 密码登录** → **`Fail-Closed`（故障时拒绝）**：像银行金库门断电时必须死锁——安全和账单底线高于可用性，宁可暂时拒绝也不能被盗刷爆。

<DiagramSlot
  id="sd-ratelimit-01-batch-lease-and-sliding"
  src="/diagrams/sd-ratelimit-01-batch-lease-and-sliding.svg"
  title="百万 QPS 分布式限流：滑动窗口计数（左）与本地批量租约（右）"
  type="算法与架构对比图"
  goal="看懂 2 个整数的加权滑动窗口如何平滑消除跨界突刺，以及网关本地预领令牌批量租约如何把 Redis QPS 砍掉 95%+"
/>

## 3. 响应头规范与多维规则匹配

超限后统一返回 **`HTTP 429 Too Many Requests`**，并带上标准响应头让客户端学会优雅退避（而不是疯狂重试）：

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 12
X-RateLimit-Limit: 1000
X-RateLimit-Remaining: 0
X-RateLimit-Reset: 1745683260
```

## 4. AI 时代必考：LLM API 的 `RPM + TPM` 双维配额预扣

*(补齐两个新手词：**Token** 是大模型读文字时切分出来的小词块——中文大约 1~2 个字算 1 个 Token，英文约 3/4 个单词算 1 个 Token；**Tokenizer** 就是负责切词计数的工具；**Streaming 流式响应** 则是指模型每生成一个词就立刻推给前端显示，像打字机一样，不用傻等整段话全部生成完。)*

传统 API 限流只需要知道“来了 **1 个** 请求”，但大模型接口里，**1 个短请求只耗 50 Token，1 个长文档请求却耗 50,000 Token（差 1,000 倍！）**。如果只限 RPM，几个大请求就能瞬间把 GPU 显存打满！

**标准预扣 + 多退少补流程**：
1. **请求进入前（预估预扣）**：用轻量 Tokenizer 快速算出 `input_tokens`，加上用户传入的 `max_tokens`（或默认估算值）得到 `reserved_tokens`，先在 Redis Lua 里同时校验 **`RPM >= 1` 和 `TPM >= reserved_tokens`** 并扣减；
2. **流式生成结束时（真实结算）**：拿到大模型真实返回的 `actual_output_tokens`，计算差值 `refund = reserved_tokens - (input_tokens + actual_output_tokens)`，把多预扣的额度退回 TPM 桶（同时异步写一条计费事件进 Kafka/ClickHouse 对账）；
3. **客户端中途断开（Abort）**：立刻停掉下游推理并按已实际生成的 token 数结算退差额。

## 5. 常见追问

- **第 1 问（校招）**：固定窗口限流有什么缺陷？滑动窗口计数怎么用 2 个整数近似解决？
  - *答法脉络*：画出窗口边界 `00:59` 放行 100 次、`01:00` 又放行 100 次，导致 2 秒内涌入 **200 次（2 倍突刺）**；滑动窗口计数用 `prev * overlap_ratio + curr` 线性加权，只占 2 个整数内存且平滑消除边界尖峰。
- **第 2 问（社招）**：如果网关集群每秒 50 万 QPS，每次都去 Redis 执行限流 Lua，Redis 扛不住怎么办？
  - *答法脉络*：提出 **分层本地 + Redis 批量租约同步（Batch Leasing）**（大配额按批预领，异步刷写 Redis，将中心压力砍掉 95%+）；同时明确 **Fail-Open（普通读限流）vs Fail-Closed（防盗刷/计费）** 降级策略。
- **第 3 问（AI 架构进阶）**：OpenAI 这种按 Token 计费的流式接口怎么做限流？你发请求前根本不知道模型会吐多少 Token 呀！
  - *答法脉络*：**RPM + TPM 双维限流 + 预估预扣、结束后多退少补**！入口按 `input_tokens + max_tokens` 先原子预扣，流式结束（或连接中断）后退还未使用配额，并走异步日志流精确计费。
