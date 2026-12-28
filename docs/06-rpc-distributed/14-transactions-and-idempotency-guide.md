---
title: 事务故障全景与全链路幂等防线
description: 把散落在 Spring、MySQL、MQ 与分布式里的两大高频深水区合二为一：从本地事务失效/写偏斜一路推演到分布式事务选型，再建立覆盖 HTTP/MQ/支付/定时的全链路幂等防御体系。
---

# 事务故障全景与全链路幂等防线

> **阅读梯度**：`Lv2 社招进阶` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [MySQL 事务与 MVCC](/03-databases-relational/mysql/05-transactions-and-mvcc)、[分布式事务全景](/06-rpc-distributed/07-distributed-transactions) 与 [MQ 生产代码模板](/05-message-queues/03-mq-production-code-templates)
> **核心内容**：
> 1. 聚焦不重复的本地深坑：Spring `@Transactional` 代理失效 4 坑、**Write Skew 写偏斜**医生排班实例、大事务锁池与“超时即未知”；
> 2. 面对真实业务，如何在 **2PC/XA、TCC、Outbox 本地消息表、MQ 事务消息、Saga** 中 10 秒选型；
> 3. **全链路幂等防御清单**与最易踩的 3 个“伪幂等”陷阱（含重复支付回调返回 `200 SUCCESS`）。

## 0. 为什么资深面试官总把「事务」和「幂等」绑在一起考？

因为**在分布式世界里，只要你放弃了昂贵的全局强同步锁（2PC），剩下的所有方案本质上都是同一套哲学**：
> **“允许网络重试、允许消息至少投递一次（At-Least-Once），然后靠『本地小事务 + 端到端严格幂等 + 定时对账』把最终结果锁死在绝对正确的状态上！”**

如果只背 `@Transactional` 有哪几种失效场景、2PC 分哪两个阶段，一旦被追问到线上并发故障就很容易答散；把**本地事务边界 → 隔离级别并发异常 → 分布式方案选型 → 全链路幂等防重**串成一条闭环，才是真正稳健的工程视野。

## 1. 事务问题全家桶：从单机隐蔽陷阱到跨库选型决策树

<DiagramSlot
  id="tx-5y-01-local-to-distributed-map"
  title="事务问题四层演进与选型决策树（单机 → 并发隔离 → 跨库最终一致）"
  type="决策树图"
  goal="遇到任何涉及数据一致性的业务需求，10 秒顺着决策树选出最稳、最轻量的事务方案"
>
- **整体布局**：从左到右逐级决策：单库内？ → 【是】走本地 ACID 短事务（避开 5 大陷阱）；【否】→ 能否合并域或容忍秒级最终一致？ → 【高并发异步解耦】走 **Outbox 本地消息表 / RocketMQ 事务消息**；【多步骤长流程需补偿】走 **Saga / Temporal**；【极低延迟强资金冻结】走 **TCC（必带三异常防重表）**；【低并发内部管理后台】才考虑 **XA/2PC**。
- **核心元素与标注**：每个叶子节点附带核心代价标签（如“侵入高/需写 3 接口”“允许秒级不一致”“锁持有久吞吐低”）。
- **关键流向与高亮**：底部贯穿一条绿色保底带——**“所有跨库资金/库存核心链路，无论用哪种方案，都必须配 T+1 / 准实时对账！”**
</DiagramSlot>

### 1.1 本地事务最常踩的 4 个真实坑（含 Spring 代理失效代码示例）

1. **事务里包远程 RPC / 发 HTTP / 传文件（大事务灾难）**：数据库连接被这个慢 HTTP 死死占着 3 秒，并发 50 个请求直接耗光整个连接池拖死全站！**铁律**：远程调用、发通知、算复杂报表全部挪到事务外（**只留纯 DB SQL 在事务里**）。
2. **Spring `@Transactional` 代理失效经典 4 坑**：同类内部 `this.method()` 自调用（绕过代理）、非 `public` 方法、异常被 `try/catch` 吞掉没重抛、默认只回滚 `RuntimeException`（检查异常须加 `rollbackFor = Exception.class`）。
   ```java
   @Service
   public class OrderService {
       public void createOrder(OrderReq req) {
           this.saveWithTx(req); // ❌ 坑：同类内部直接 this 调用，绕过 Spring 动态代理，事务完全不生效！
       }

       @Transactional(rollbackFor = Exception.class) // ✅ 须为 public，且检查异常要显式声明 rollbackFor
       public void saveWithTx(OrderReq req) {
           try {
               orderMapper.insert(req);
               itemMapper.batchInsert(req.getItems());
           } catch (Exception e) {
               log.error("save failed", e);
               // ❌ 坑：如果吞掉异常不重抛，Spring 以为正常结束直接提交，绝不会回滚！
               throw e;
           }
       }
   }
   ```
3. **写偏斜（Write Skew）并发异常**：两个事务在 `Snapshot Isolation / Repeatable Read` 下各自读到对方修改前的数据并各自写入**不同行**，合起来却违反了业务不变量！（经典例子：医院值班表至少留 1 名医生，医生 A 和 B 同时查询发现“还有 2 人”，于是两人同时把自己改成请假，提交后变成 **0 人值班**！）
   - **解法**：对关键不变量改用 **`SELECT ... FOR UPDATE` 悲观锁** 或**数据库唯一约束 / 版本号乐观锁**（或 PG 的 `SERIALIZABLE`）。
4. **先 `SELECT` 判空再 `INSERT`（Check-Then-Act 竞态）**：两个请求同时查不到订单，同时插入两笔！**铁律**：让**数据库唯一索引（`UNIQUE KEY`）** 当最终裁判。

### 1.2 跨库分布式事务 5 大方案：一句话选型（详原理见 [分布式事务全景](/06-rpc-distributed/07-distributed-transactions)）

| 方案 | 一致性 | 侵入度 | 吞吐量 | 适用场景 | 致命陷阱 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **XA / 2PC** | 强一致 | 低 | **极低**（全程锁行） | 低并发内部财务/老系统 | 协调者单点、同步阻塞死锁 |
| **TCC** | 强/准强 | **极高**（Try/Confirm/Cancel） | 高 | 核心资金账户冻结/扣减 | **空回滚、悬挂、幂等**（必须建状态控制表） |
| **本地消息表 (Outbox)** | 最终一致 | 低~中 | 高 | 订单→发券/积分/通知（首选） | 需定时扫表或接 CDC，依赖消费端幂等 |
| **MQ 事务消息** | 最终一致 | 中 | 高 | 已有 RocketMQ 的核心链路 | 需实现回查接口，同样要求消费幂等 |
| **Saga / Temporal** | 最终一致 | 中 | 高 | 跨境电商/机酒预订多步长流程 | 无隔离性（并发可能看到中间态），需写补偿 |

## 2. 全链路幂等防御体系：让任意请求重放 100 次结果完全一样

**数学定义**：$f(f(x)) = f(x)$。
**工程真相**：**查询（GET）** 和 **纯覆盖更新（`SET status='DONE'`）** 天然幂等；**创建订单、扣钱、扣库存、发优惠券** 都不是天然幂等的，必须按所处链路分层上锁！

<DiagramSlot
  id="tx-5y-02-idempotency-end-to-end"
  title="全链路幂等防线全景：从用户双击按钮到支付异步回调的 4 道闸门"
  type="全链路架构图"
  goal="一次看清 HTTP、RPC/MQ、数据库写入、资金支付回调各层最稳的幂等实现手段"
>
- **整体布局**：从左到右 4 个竖向防线关卡：
  1. **前端/HTTP 入口层**：防手抖双击（按钮置灰 + 一次性 **Idempotency-Key / Token** 放入 Header，Redis `SETNX` 拦截并发重放）；
  2. **微服务/MQ 投递层**：携带全局唯一 **`biz_id / event_id`**（超时重试不换 ID！），下游按 ID 查结果表直接返回首次响应；
  3. **数据库状态机层（终极铁律）**：**唯一索引（`UNIQUE KEY(biz_no)`）** 防重复创建 + **状态机 CAS**（`UPDATE orders SET status='PAID' WHERE id=? AND status='UNPAID'`）防逆转/重复扣款；
  4. **外部回调与补偿层**：支付/物流回调按第三方流水号 `out_trade_no` 去重 + **定时对账任务** 兜底漏掉或卡在中间态的单据。
- **核心元素与标注**：重点高亮第 3 层数据库原子约束为**唯一不可绕过的底线**（前两层是挡流量优化，第三层才是保资损真相）。
- **关键流向与高亮**：底部小注：“区分 **防重复提交** 与 **并发重入**：并发两请求同时到，必须靠原子指令（唯一键/CAS/Lua）而非先查再写！”。
</DiagramSlot>

### 2.1 三段可直接写进面试和生产的“防资损”核心 SQL

```sql
-- 场景 A：防重复下单 / 防重复回调（唯一索引裁决，冲突直接报 DuplicateKey 捕获后返回原单）
ALTER TABLE payment_record ADD UNIQUE KEY uk_out_trade_no (out_trade_no);

-- 场景 B：状态机 CAS 更新（即使 1000 个回调并发打进来，影响行数 rows == 1 的永远只有 1 个！）
UPDATE orders
SET status = 'PAID', paid_at = NOW(), version = version + 1
WHERE order_no = ? AND status = 'UNPAID';

-- 场景 C：防超卖原子扣减（绝不要先查 stock 再内存中减！）
UPDATE sku_stock
SET available = available - ?, updated_at = NOW()
WHERE sku_id = ? AND available >= ?;
```

<DiagramSlot
  id="tx-5y-03-tcc-three-anomalies"
  title="TCC 分布式事务三大致命异常时序（空回滚、悬挂、幂等）与单表终结法"
  type="三栏时序对照图"
  goal="彻底看懂 TCC 最爱考的 3 个边界事故，以及为什么一张 tx_control 控制表就能同时锁死三者"
>
- **整体布局**：左中右三栏分别展示：① **幂等**（Confirm 网络丢包重试两次，不能扣两次钱）、② **空回滚**（Try 请求丢在路上根本没到，超时后 Cancel 却先到了，此时不能报错或误加余额）、③ **悬挂**（Cancel 先执行完空回滚后，迟到的 Try 终于抵达，若继续冻结资金就会永久死锁！）。
- **核心元素与标注**：底部横跨一张统一的 **`tx_control (PK: xid + branch_id, state)` 复合主键控制表**：
  - `Try` 进来：先 `INSERT (TRYING)`，若发现已有 `ROLLBACKED` 状态 → 直接拒绝（防**悬挂**！）；
  - `Confirm` 进来：看状态已是 `COMMITTED` → 直接返回成功（防**幂等**！）；
  - `Cancel` 进来：查不到 `Try` 记录 → 插入一条 `ROLLBACKED` 占位直接返回成功，不真回滚资产（防**空回滚**！）。
- **关键流向与高亮**：绿色标注“一张控制表 + 本地事务原子校验 = 一次性终结 TCC 三大异常”。
</DiagramSlot>

## 3. 生产最易踩的 3 个“伪幂等”陷阱

1. **客户端重试时重新生成了 `Idempotency-Key`**：每次超时重试都 `uuid.v4()` 生成新 ID，服务端以为是两笔全新订单，照扣不误！**铁律**：幂等键必须在**业务意图产生那一刻**（比如用户进入结算页时）生成，所有重试复用同一把钥匙。
2. **只把 `Idempotency-Key` 存 Redis，没有落 DB 唯一键**：Redis 偶发抖动主从切换丢 key 后，重复请求穿透 Redis 造成双倍扣款。**铁律**：Redis 做高速前置拦截，**核心资产变更必须以 DB 唯一约束/CAS 为最后一道死线**。
3. **去重时直接吞掉异常返回“失败”**：对于重复到达的支付成功回调，应该返回 **`200 SUCCESS`** 告诉支付网关“我早就收到了别再轰炸我了”；返回 500 只会让对方疯狂重试 24 小时。

## 4. 常见追问

- **第 1 问（社招）**：你们下单接口怎么防重复提交和并发重复扣款？
  - *答法脉络*：先讲**前端置灰 + 一次性 `Idempotency-Key`** 防手抖和网络重放 → 再强调**数据库唯一索引 + 状态机 CAS（`WHERE status='UNPAID'`）** 才是防并发竞态的真正底线，点破“先 SELECT 再 INSERT”会翻车。
- **第 2 问（社招进阶）**：事务里调外部支付或 RPC 有什么问题？MySQL `RR` 隔离级别还会发生并发问题吗？
  - *答法脉络*：先讲**大事务占连接池 + 锁行雪崩** → 再举 **Write Skew（写偏斜）** 值班医生例子，说明 `RR` 虽解决大部分幻读，但两个事务读快照后修改**不同行**依然会破坏业务不变量，必须靠 `FOR UPDATE`、乐观锁或唯一约束收口。
- **第 3 问（架构进阶）**：订单库、库存库、优惠券库物理拆开了，你会用 Seata AT/XA、TCC 还是本地消息表？出问题了怎么办？
  - *答法脉络*：按**业务一致性强度与吞吐权衡**作答：常规订单→发券/通知首选 **Outbox 本地消息表 / RocketMQ 事务消息**（吞吐高、无长锁）；极严苛资金冻结才考虑 **TCC**（并主动讲出用 `tx_control` 单表防空回滚/悬挂/幂等）；最后落到底线——**所有异步最终一致链路必须配定时补偿与 T+1 对账闭环**。
