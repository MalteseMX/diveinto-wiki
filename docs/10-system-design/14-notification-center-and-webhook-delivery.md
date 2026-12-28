---
title: 统一消息通知中心与高可靠 Webhook 投递引擎（Stripe / GitHub 级）
description: 拆解企业级通知与 Webhook 两大高频系统设计题：多渠道优先级路由、用户偏好与免打扰窗口、Webhook HMAC 验签、指数退避重试、单租户故障隔离熔断与投递日志重放。
---

# 统一消息通知中心与高可靠 Webhook 投递引擎（Stripe / GitHub 级）

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [移动端 Push（APNs/FCM/厂商通道）](/09-enterprise-production/03-mobile-push-and-realtime) 与 [MQ 生产代码模板](/05-message-queues/03-mq-production-code-templates)
> **核心内容**：
> 1. 为什么 **`OTP` 验证码**（One-Time Password，如登录/支付 6 位一次性动态短信验证码）和 **营销促销推送** 绝对不能共用同一条 MQ 队列（队列饥饿惨案）；
> 2. **统一通知中台** 的核心抽象：模板渲染、渠道降级链（Push → 短信 → 邮件）、频控与时区免打扰（DND）；
> 3. **Stripe / GitHub 级 Webhook 投递引擎**：HMAC-SHA256 签名防伪造、防重放时间戳、指数退避重试；
> 4. 最关键的稳定性设计：**怎么防止一个宕机的客户接收端把你的 Webhook Worker 池全部拖死？**（按 Endpoint 独立限流与自动熔断）

## 0. 两个看起来简单、上线立刻爆雷的事故

1. **验证码晚到 20 分钟**：运营大促一次性群发了 **500 万条**促销推送，全部塞进同一个 `notification` 队列；结果新用户注册时发的 **6 位短信验证码** 排在 500 万条后面，20 分钟后才收到（这就是典型的 **队头阻塞**：前面慢任务堵死了后面急任务），注册转化率瞬间归零！
2. **一个客户的烂服务器拖垮全平台 Webhook**：平台开放了支付成功 Webhook 通知外部商户。某天商户 A 的接收接口卡死 30 秒才超时，并发 200 个回调把你平台的所有 HTTP Worker 线程全部占满——结果**商户 B、C、D 的正常回调全部跟着延迟 10 分钟**！

## 1. 统一通知中心（Notification Center）架构

核心原则只有四个字：**分道 + 限频**。

### 1.1 物理隔离的三条优先级车道

| 优先级车道 | 典型场景 | 延迟目标 | 渠道与队列策略 |
| :--- | :--- | :--- | :--- |
| **P0 关键实时** | 登录 OTP 验证码、异常登录告警、支付确认 | `< 3 秒` | **独立高优 Topic + 独立 Worker 池**，严禁被营销挤占 |
| **P1 重要业务** | 订单发货、工单回复、评论 @提醒 | `< 30 秒` | 中优队列，支持按用户偏好走 Push / 邮件 / 站内信 |
| **P2 批量营销** | 周报摘要、大促优惠券群发 | 分钟~小时级 | 独立批处理通道 + 速率控制（防把短信商/邮件商打限流） |

### 1.2 发送前必过的 4 道规则闸门

```text
业务事件 (event_type, user_id, payload)
   │
   ├─► 1. 幂等去重：unique(event_id, channel) 防同一条消息发两遍短信烧钱！
   ├─► 2. 偏好与免打扰（DND）：按用户本地时区检查 22:00~08:00（P0 验证码除外）
   ├─► 3. 频控（Rate Limit）：如营销短信每用户 7 天最多 2 条；防同一异常连发 100 封告警邮件
   └─► 4. 模板渲染与渠道路由：站内在线走 WS → 离线走 Push → P0 关键失败再兜底短信
```

> **成本优化实战**：SMS 短信一条约 `0.04~0.1 元`，而 App Push 几乎免费。很多产品采用 **“先发 Push，若 30 秒内未送达/未打开且为关键通知，再升级补发短信”**，能直接砍掉 60%+ 短信账单！

<DiagramSlot
  id="sd-notify-01-lanes-and-webhook-breaker"
  src="/diagrams/sd-notify-01-lanes-and-webhook-breaker.svg"
  title="统一通知三车道物理隔离与 Webhook 单商户舱壁熔断架构"
  type="架构隔离对比图"
  goal="直观记住 P0/P1/P2 三车道隔离防验证码饥饿，以及按 endpoint_id 独立熔断防止慢客户拖死全平台 Worker"
/>

## 2. Stripe / GitHub 级高可靠 Webhook 投递引擎

**Webhook** 本质上是“平台主动发 HTTP `POST` 把事件推给客户的服务器”。难点在于：**对方的服务器完全不可控**——它可能返回 500、可能 30 秒不回包、可能证书过期、甚至可能是恶意内网地址。

### 2.1 安全三件套：防伪造、防重放、防 SSRF

```http
POST https://merchant.example.com/webhooks/payment
Content-Type: application/json
X-Webhook-Id: evt_01HX9K3Q
X-Webhook-Timestamp: 1745683200
X-Webhook-Signature: t=1745683200,v1=5f8a...c91e

{"event":"payment.succeeded","order_id":"ORD_9912","amount_cents":19900}
```

- **防伪造（HMAC-SHA256 签名）**：可以把它想成“**用只有双方知道的暗语私钥，给信件正文盖一枚无法伪造的蜡封印章**”。平台把 `timestamp + "." + raw_body` 加上商户专属 `signing_secret` 算出一串指纹，客户收到后用自己手里的同一把 `signing_secret` 再算一遍；只要中间被人改了一个数字，印章就对不上！
  - *什么是“时序攻击”与“常量时间比较”？* 普通 `a == b` 字符串比较只要发现第 1 个字符不一样就立刻返回 `false`；黑客如果疯狂测几万次并拿秒表统计返回花了多少纳秒，就能一个字符一个字符把签名猜出来。`timingSafeEqual` / `hmac.Equal` 强行把所有字符全部比完再返回结果，耗时尚无差别，堵死这条侧信道。
- **防重放（时间戳窗口）**：签名绑定 `X-Webhook-Timestamp`，接收端拒绝超过 **5 分钟** 的旧请求。
- **防 SSRF（服务端请求伪造）**：商户填回调 URL 时，平台**严禁**向内网 IP（`10.*`、`127.*`、`169.254.169.254`、`192.168.*`）发请求！
  - *什么是“DNS 重绑定攻击”？* ① 你保存 URL 时校验域名 `evil.com` → 对方 DNS 先诚实返回公网 IP `1.2.3.4`，校验放行；② 几秒后平台真发 HTTP 请求再查一次 DNS → 对方把解析突然改成内网 `169.254.169.254`（云密钥地址），服务器就把密钥泄露出去了！所以必须在**真正建连接拨号那一刻**再次校验最终连上去的 IP。

```go
// Go HMAC-SHA256 签名与验签（防伪造 + 防时序攻击）
func SignWebhook(secret, timestamp string, rawBody []byte) string {
	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write([]byte(timestamp))
	mac.Write([]byte("."))
	mac.Write(rawBody)
	return hex.EncodeToString(mac.Sum(nil))
}

func VerifyWebhook(secret, timestamp, sigHex string, rawBody []byte) bool {
	expected := SignWebhook(secret, timestamp, rawBody)
	return hmac.Equal([]byte(expected), []byte(sigHex)) // 常量时间比较
}
```

### 2.2 高可靠投递与“烂商户隔离”架构

1. **短超时 + 快速返回**：连接超时 `3s`、读超时 `5s`，**禁止等客户跑完重业务**（文档明确要求客户收到后先存队列立即返回 `2xx`）。
2. **指数退避重试**：遇网络超时、`429` 或 `5xx` 按阶梯重试（如 **`5s → 30s → 2m → 10m → 1h → 6h`**，最多 24 小时共 8 次），`4xx`（除 `429` 外）默认不盲目狂重试。
3. **按 Endpoint 独立熔断 + 舱壁隔离（核心！）**：
   - 在 Redis/内存里给每个 `endpoint_id` 维护健康状态：连续失败 **10 次** 或 5 分钟内失败率超 **90%** → 立即打开该商户的 **熔断器**，把它移出热队列放进低频探测通道（或持续失败 72 小时后自动暂停推送并发邮件通知商户修复）。
   - **绝不让一个宕机商户拖垮共用 Worker 池**！
4. **可观测与一键重放（Replay UI）**：落盘每次投递记录（HTTP 状态码、耗时、响应体截断前 1KB、重试次数），在开发者后台提供“查看失败原因 + 一键重放”按钮——这是 Stripe 开发者体验口碑炸裂的核心原因。

## 3. 常见追问

- **第 1 问（校招）**：为什么不能把验证码短信和营销推送放进同一个消息队列？
  - *答法脉络*：营销群发瞬间百万量级会导致 **队头阻塞/队列饥饿**，延迟敏感的 OTP 验证码会超时失效。必须按 **`SLA`**（Service Level Agreement，服务耗时与可用性等级协议——验证码要求 `<3s`，营销可容忍分钟级）**物理拆分独立优先级 Topic 和独立 Worker 池**。
- **第 2 问（社招）**：设计对外 Webhook 推送时，怎么保证安全且客户不会收到假消息或被重放攻击？
  - *答法脉络*：① 每商户独立 Secret + **`HMAC-SHA256(timestamp + "." + raw_body)`** 签名 + 常量时间验签；② 时间戳 5 分钟有效窗口防重放；③ 拨号层校验真实解析 IP 屏蔽内网/云元数据防 SSRF 与 DNS 重绑定。
- **第 3 问（架构进阶）**：如果有 10 个外部商户的回调接口同时挂了且超时 30 秒，你怎么保证其余 1 万个健康商户的 Webhook 毫无延迟？
  - *答法脉络*：短超时（3~5s）+ **按 `endpoint_id` 做独立并发限额与熔断器**（连续失败立刻切入慢速重试/自动暂停并邮件通知商户），彻底隔离故障爆炸半径。
