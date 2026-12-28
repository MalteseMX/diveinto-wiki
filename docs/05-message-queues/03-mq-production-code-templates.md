---
title: 消息队列生产代码模板：幂等消费、本地消息表与死信重试（Java/Go/Python）
description: 告别纯理论空谈：提供可直接抄进生产的 Kafka / RocketMQ 幂等防重、Outbox 事务外发与指数退避死信队列工程模板（Java / Go / Python）。
---

# 消息队列生产代码模板：幂等消费、本地消息表与死信重试（Java/Go/Python）

> **阅读梯度**：`Lv1 校招夯基` → `Lv2 社招进阶` ｜ **前置建议**：建议先读 [Kafka 生产可靠性全家桶](/05-message-queues/kafka/03-reliability-and-backlog) 与 [RocketMQ 事务消息与死信队列](/05-message-queues/rocketmq/02-transactions-delay-and-dlq)
> **核心内容**：
> 1. 为什么“先查 Redis 有没有再处理”在并发下会翻车，**数据库唯一约束 / 状态机 CAS** 才是防重底线；
> 2. **Transactional Outbox（本地消息表）** 在代码里到底长什么样，怎么杜绝“数据库提交成功但发 MQ 失败”；
> 3. **指数退避重试 + 死信队列（DLQ）** 的标准落盘与人工重放姿势；
> 4. 一套三语言（Java / Go / Python）都能直接对照落地的生产骨架代码。

## 0. 没有这套模板之前会发生什么？

面试时人人都会背“消费者要保证幂等、提交位移要手动、异常要进死信队列”。但真正入职写业务代码时，90% 的新人还是会写出这三类上线必炸的 Bug：
1. **自动提交 offset**：刚从 Kafka 拉下 100 条消息，异步丢进线程池还没算完，Pod 发版重启，这 100 条消息**永久丢失**。
2. **DB 事务内直接发 MQ**：`tx.commit()` 之前调 `mq.send()`，结果 DB 回滚了消息却发了出去（幽灵消息）；反过来 `commit()` 之后调 `mq.send()`，网络抖一下消息就丢了（漏发）。
3. **无脑无限重试**：遇到一条格式非法的毒丸消息（Poison Pill），消费者原地 `while true` 疯狂报错重试，把整个分区的正常订单全部堵死。

下面直接给出大厂最稳的三套**生产级代码骨架**。

## 1. 模板一：Transactional Outbox（本地消息表）保证发消息不丢

核心心法：**把“业务数据修改”和“待发事件记录”放进同一个本地数据库事务里**。事务提交成功，就 100% 保证事件已经安全落盘；随后由后台调度器（或 Canal/Debezium CDC）异步投递到 MQ 并标记已发送。

<DiagramSlot
  id="mq-tpl-01-idempotent-outbox-flow"
  title="Transactional Outbox + 消费端唯一键幂等：端到端不丢不重闭环"
  type="请求时序图"
  goal="串联生产端本地事务落盘与消费端原子去重表，看清真正的 Exactly-Once 业务语义"
>
- **整体布局**：从左到右分为生产服务、业务数据库（含业务表 + `outbox_event` 表）、Relay/CDC 投递器、MQ Broker、消费服务、消费端数据库（含 `consumed_event` 唯一键表）。
- **核心元素与标注**：生产端一步框出“同一个本地事务：INSERT order + INSERT outbox_event(status=PENDING)”，标注“提交成功即不丢”；中间 Relay 异步扫表或 CDC 读 Binlog 投递 MQ 后更新为 `SENT`；消费端一步框出“同一个本地事务：INSERT consumed_event(event_id 唯一键) + 执行业务”，若触发唯一键冲突则直接跳过并手动 commit offset。
- **关键流向与高亮**：绿色标注两端事务原子边界，红色虚线标出“重复投递被消费端唯一键拦截”。
</DiagramSlot>

```sql
-- 说明：下面建表 DDL 以 MySQL 8.0+ 为例；下文 Go 代码采用 PostgreSQL 占位符($1)与 ON CONFLICT DO NOTHING 语法。
-- 若项目实际使用 MySQL，请将参数占位符改为 ?，幂等插表改为 INSERT IGNORE INTO consumed_event(...)。
-- 1) 生产端：本地消息表（与业务表同库）
CREATE TABLE outbox_event (
    id           BIGINT PRIMARY KEY,
    event_id     VARCHAR(64) NOT NULL UNIQUE,   -- 全局唯一业务事件ID
    topic        VARCHAR(128) NOT NULL,
    payload      JSON NOT NULL,
    status       VARCHAR(16) NOT NULL DEFAULT 'PENDING', -- PENDING / SENT
    retry_count  INT NOT NULL DEFAULT 0,
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_status_created (status, created_at)
);

-- 2) 消费端：去重记录表（与消费端业务表同库）
CREATE TABLE consumed_event (
    event_id     VARCHAR(64) PRIMARY KEY,       -- 主键/唯一键天然防并发重入
    consumer_grp VARCHAR(64) NOT NULL,
    consumed_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);
```

### Outbox Relay 异步投递器精简示例（Go，配合 `FOR UPDATE SKIP LOCKED`）

```go
// 多 Pod 并发扫表不抢同一行：利用 PostgreSQL/MySQL 8.0 SKIP LOCKED
func flushOutboxBatch(ctx context.Context, db *sql.DB, publish func(topic, key string, payload []byte) error) error {
	tx, err := db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()

	rows, err := tx.QueryContext(ctx, `
		SELECT id, event_id, topic, payload FROM outbox_event
		WHERE status = 'PENDING'
		ORDER BY id ASC LIMIT 50
		FOR UPDATE SKIP LOCKED`)
	if err != nil {
		return err
	}

	type outboxRow struct {
		id      int64
		eventID string
		topic   string
		payload []byte
	}
	var batch []outboxRow
	for rows.Next() {
		var r outboxRow
		if err := rows.Scan(&r.id, &r.eventID, &r.topic, &r.payload); err != nil {
			rows.Close()
			return err
		}
		batch = append(batch, r)
	}
	if err := rows.Err(); err != nil {
		rows.Close()
		return err
	}
	rows.Close() // 先读取进内存切片并关闭游标；注意若 publish 网络延迟极高，生产更建议用 CDC 监听 Binlog/WAL 免除长事务持锁

	for _, item := range batch {
		if err := publish(item.topic, item.eventID, item.payload); err == nil {
			if _, err := tx.ExecContext(ctx, `UPDATE outbox_event SET status='SENT' WHERE id=$1`, item.id); err != nil {
				return err
			}
		}
	}
	return tx.Commit()
}
```
> **提示**：高吞吐场景推荐改用 CDC（Canal/Debezium）直接订阅 Binlog/WAL，免去轮询扫库开销；若是 **RocketMQ**，也可直接用原生 Half 事务消息 + 回查接口替代 Outbox 表（详见 [RocketMQ 事务消息与死信队列](/05-message-queues/rocketmq/02-transactions-delay-and-dlq)）。

## 2. 模板二：消费端幂等 + 手动提交（Java / Go / Python）

### Java（Spring Boot + Kafka 手动确认）

```java
@KafkaListener(topics = "order-created", groupId = "inventory-service")
public void onMessage(ConsumerRecord<String, String> record, Acknowledgment ack) {
    OrderEvent event = parse(record.value());
    try {
        // 关键：必须在一个本地事务里同时插入去重表并扣减库存
        inventoryService.deductStockIdempotent(event.eventId(), event.skuId(), event.qty());
        ack.acknowledge(); // 只有 DB 事务真正提交后才推进 offset
    } catch (NonRetryableException badData) {
        // 毒丸消息：立即投递死信队列并提交 offset，绝不堵死分区
        dlqPublisher.send("order-created.DLQ", record.key(), record.value(), badData.getMessage());
        ack.acknowledge();
    }
    // 其他可重试异常（如 DB 瞬断）不 ack，交给框架退避重试或重投
}

@Transactional(rollbackFor = Exception.class)
public void deductStockIdempotent(String eventId, Long skuId, int qty) {
    // 利用数据库主键冲突做并发防重，千万别先 SELECT 再 INSERT
    int inserted = consumedEventMapper.insertIgnore(eventId, "inventory-service");
    if (inserted == 0) {
        log.info("duplicate event ignored: {}", eventId);
        return;
    }
    int updated = stockMapper.deductIfEnough(skuId, qty); // UPDATE stock SET num=num-? WHERE sku_id=? AND num>=?
    if (updated == 0) {
        throw new NonRetryableException("insufficient stock for sku=" + skuId);
    }
}
```

### Go（`segmentio/kafka-go` 显式 Fetch + Commit）

```go
func consumeLoop(ctx context.Context, r *kafka.Reader, db *sql.DB, dlq *kafka.Writer) error {
	for {
		msg, err := r.FetchMessage(ctx) // 只拉取，绝不自动 commit
		if err != nil {
			return err
		}

		// 同一条 msg 就地做有界重试：绝不能带着失败直接 continue 去 Fetch 下一条，否则下一条提交更高 Offset 会永久覆盖丢掉本条消息！
		const maxRetry = 3
		for attempt := 0; attempt <= maxRetry; attempt++ {
			err = handleIdempotent(ctx, db, msg)
			if err == nil {
				break
			}
			if errors.Is(err, ErrPoisonPill) || attempt == maxRetry {
				if pubErr := dlq.WriteMessages(ctx, kafka.Message{
					Key: msg.Key, Value: msg.Value,
					Headers: []kafka.Header{{Key: "error", Value: []byte(err.Error())}},
				}); pubErr != nil {
					return pubErr // 连 DLQ 都写不进去则退出让出分区，绝不提交 Offset 丢消息
				}
				break
			}
			time.Sleep(time.Duration(1<<attempt) * 200 * time.Millisecond)
		}
		if err := r.CommitMessages(ctx, msg); err != nil {
			return err
		}
	}
}

func handleIdempotent(ctx context.Context, db *sql.DB, msg kafka.Message) error {
	eventID := string(msg.Key)
	tx, err := db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()

	res, err := tx.ExecContext(ctx,
		`INSERT INTO consumed_event(event_id, consumer_grp) VALUES($1, $2) ON CONFLICT DO NOTHING`,
		eventID, "inventory-service",
	)
	if err != nil {
		return err
	}
	if rows, _ := res.RowsAffected(); rows == 0 {
		return nil // 已处理过，幂等返回 nil 并提交 offset
	}
	if err := applyBusiness(ctx, tx, msg.Value); err != nil {
		return err
	}
	return tx.Commit()
}
```

### Python（`confluent-kafka` 显式提交 + 指数退避）

```python
import time, random
from confluent_kafka import Consumer

def backoff_sleep(attempt: int, base: float = 0.5, cap: float = 30.0) -> None:
    # 注意：同步 sleep 总时长绝不能逼近 max.poll.interval.ms（默认 5 分钟），否则触发 Rebalance
    delay = min(cap, base * (2 ** attempt))
    time.sleep(delay * random.uniform(0.5, 1.0))  # Full Jitter 防惊群

def run_consumer(consumer: Consumer, handle_fn, dlq_send):
    consumer.subscribe(["order-created"])
    while True:
        msg = consumer.poll(timeout=1.0)
        if msg is None or msg.error():
            continue
        key = msg.key().decode() if msg.key() is not None else ""
        for attempt in range(4):
            try:
                handle_fn(key, msg.value())  # 内部包含 DB 唯一键去重事务
                consumer.commit(message=msg, asynchronous=False)
                break
            except ValueError as poison:
                dlq_send("order-created.DLQ", msg.key(), msg.value(), str(poison))
                consumer.commit(message=msg, asynchronous=False)
                break
            except Exception as transient:
                if attempt == 3:
                    dlq_send("order-created.DLQ", msg.key(), msg.value(), repr(transient))
                    consumer.commit(message=msg, asynchronous=False)
                else:
                    backoff_sleep(attempt)
```

## 3. 模板三：指数退避重试与死信队列（DLQ）告警闭环

很多新手把死信队列当成“垃圾桶”，消息丢进去再也没人管，结果客户投诉订单丢了才发现。一个完整的死信闭环必须包含**错误分类、分级重试和可重放**：

<DiagramSlot
  id="mq-tpl-02-retry-backoff-dlq"
  title="消费异常分流架构：可重试分级退避 vs 毒丸消息直进死信队列"
  type="状态流转图"
  goal="建立“瞬时故障退避重试、坏数据直进 DLQ、监控告警后人工/脚本一键重放”的生产标准"
>
- **整体布局**：从左到右为正常消费 → 异常分类网关 → 上方“可重试（DB 抖动/超时）”进入阶梯退避队列（`1s → 5s → 30s → 2m`），下方“不可重试（反序列化失败/业务断言错误）”直进 `Topic.DLQ` → 右侧接告警通知与后台重放按钮（修完 Bug 后重投回原 Topic）。
- **核心元素与标注**：明确标出 `Full Jitter` 随机抖动防止下游恢复瞬间被重试风暴打死；标出 DLQ 消息必须保留原始 `key`、`value`、`headers`（含错误栈、重试次数、原分区/offset）。
- **关键流向与高亮**：绿色表示正常提交 offset，琥珀色表示退避重试，红色表示进 DLQ 并触发 P2 告警（绝不静默吞掉）。
</DiagramSlot>

## 4. 生产环境高频踩坑清单

1. **Redis `SETNX` 判重 ≠ 严格幂等**：如果在 Redis 写入成功之后、DB 事务提交之前进程崩了，下次消息重投时 Redis 却以为处理过了，导致**永久丢业务**！**铁律**：幂等记录必须与核心业务状态同库同事务，Redis 最多只做前置挡流优化。
2. **去重表无限膨胀**：`consumed_event` 每天涨几百万行怎么办？给 `consumed_at` 建分区或定时归档清理（只保留超过 MQ 最大保留期，如 14~30 天的数据）。
3. **Kafka 消费耗时过长触发 Rebalance 死循环**：如果同步退避 `sleep` 总耗时超过了 `max.poll.interval.ms`（默认 5 分钟），Broker 会踢出消费者触发疯狂 Rebalance。**解法**：重试超过 2~3 秒的等待改投延迟重试 Topic（`topic.retry.1m`），不要堵死原消费线程。

## 5. 常见追问

- **第 1 问（校招）**：消费端防重为什么不能“先 `SELECT` 查一下处理过没，没有再处理”？
  - *答法脉络*：并发下两台消费者或两个线程同时 `SELECT` 都看到空，都会执行扣款/发券（经典的 Check-Then-Act 竞态）。必须把“唯一键 `INSERT`”和业务更新放进**同一个 DB 事务**里由数据库锁原子裁决。
- **第 2 问（社招）**：用本地消息表（Outbox）发 MQ，如果 Relay 投递器发 MQ 成功了但还没来得及把表改成 `SENT` 就宕机了，怎么办？
  - *答法脉络*：坦然承认 Relay 只能保证 **At-Least-Once（至少一次）**，因此重启后会再发一条相同 `event_id` 的消息——但这正好由**消费端 `consumed_event` 唯一键**稳稳接住，合起来就是业务层的 **Exactly-Once**。
- **第 3 问（社招进阶）**：消费端遇到一条反序列化必崩的“毒丸消息”，你会怎么处理？
  - *答法脉络*：区分不可重试异常与瞬时异常；毒丸消息携带错误原因头直写 `DLQ`、立刻 `ack/commit offset` 保证分区不被卡死，并接上告警与修复后重放流程。
