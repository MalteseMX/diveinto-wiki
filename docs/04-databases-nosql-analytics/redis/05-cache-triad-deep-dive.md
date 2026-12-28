---
title: 多级缓存与高韧性防线：singleflight、Caffeine 广播失效与降级演练
description: 在 Redis 生产实战基础上继续往深水区挖：用可运行 Go/Java 代码讲透 singleflight 请求合并、Double Check、Cuckoo Filter 删除、Caffeine+Redis 广播失效与 Redis 全挂后的保命降级。
---

# 多级缓存与高韧性防线：singleflight、Caffeine 广播失效与降级演练

> **阅读梯度**：`Lv2 社招进阶` → `Lv3 架构实战` ｜ **前置建议**：基础穿透/击穿/雪崩定义、布隆 114MB 算账与 Cache-Aside 慢读竞态已在 [Redis 生产实战大全](/04-databases-nosql-analytics/redis/04-production-patterns) 讲透，**本篇专注不重复的进阶代码与高可用韧性防线**
> **核心内容**：
> 1. 如何用 **`singleflight`（进程内请求合并）+ 分布式锁 Double Check** 把 1 万并发回源压成 1 次；
> 2. **Cuckoo Filter（布谷鸟过滤器）** 解决传统布隆不能删除的工程痛点；
> 3. **多级缓存（本地 Caffeine + 分布式 Redis）** 的完整读写模板与 MQ/PubSub 广播失效防“半台机器旧价格”；
> 4. Redis 集群彻底挂死时，如何靠**短超时 + 熔断 + DB 舱壁限流 + 分级预热**保住核心下单。

## 0. 别再背口诀了：深水区真正考的四个工程追问

如果你把穿透、击穿、雪崩的定义背得再熟，面试官往下追问四句，没做过生产的人立刻露馅：
1. “1 万个并发同时打到一台机器发现热 Key 过期，**1 万个线程一起去抢 Redis 分布式锁，不就把 Redis 打爆了吗？**”
2. “布隆过滤器不能删除，用户注销、商品下架怎么处理？”
3. “上了本地 Caffeine 缓存后，改价了，**10 台机器里 3 台还留着旧价格，用户刷新一下变个价怎么办？**”
4. “就算 Redis **彻底全挂**了，你的核心下单/首页接口怎么保证不把 MySQL 一起拖死？”

<DiagramSlot
  id="redis-5y-01-triad-defense-layers"
  title="高韧性缓存纵深防御架构（网关 → 本地 L1 → 分布式 L2 → DB 保护伞）"
  type="分层架构图"
  goal="建立“永远不能把数据库裸露在缓存失效之后”的多层防御心智"
>
- **整体布局**：从上到下 4 层漏斗：L0 网关/BFF 限流与参数校验 → L1 进程内本地缓存（Caffeine + 布隆/Cuckoo 过滤器） → L2 分布式缓存（Redis Cluster + 逻辑过期/互斥锁） → L3 数据库保护伞（Sentinel 并发限流 + 熔断降级 + 只读从库）。
- **核心元素与标注**：
  - 穿透：L0（ID 格式/范围拦截）+ L1（布隆 / Cuckoo Filter）+ L2（短 TTL 空值）；
  - 击穿：L1（HotKey 广播多副本）+ L2（`singleflight` 进程内合并 + 分布式锁 Double Check / 逻辑过期异步刷新）；
  - 雪崩：L2（随机抖动 TTL + 永不过期热数据）+ L3（DB 并发信号量舱壁隔离 + 静态兜底页）。
- **关键流向与高亮**：右侧红框：“缓存是**性能加速器**，绝不是**可用性单点**。”
</DiagramSlot>

## 1. 击穿终极解法：`singleflight` + 分布式锁 + Double Check

**痛点**：假设你部署了 10 个服务 Pod，某爆款商品 Key 过期瞬间进来 10 万 QPS（平均每台 Pod 1 万并发）。如果让 1 万个协程直接去调 `SET lock NX`，Redis 单分片光处理抢锁失败就被打满了。

**正解 = 两层漏斗合并**：
1. **第一层（进程内）**：用 Go 的 `golang.org/x/sync/singleflight`（Java 可用 Caffeine 的 `get(key, loader)` 或 Guava/Resilience 工具），让同一台 Pod 里的 1 万个并发只派出 **1 个代表**去往下层查；其余 9,999 个原地等它算完共享同一份结果。
2. **第二层（跨进程）**：这 10 个 Pod 的代表再去抢 Redis 分布式锁；**拿到锁后必须做 Double Check**（可能第 1 个 Pod 刚刚填完缓存并释放锁，第 2 个 Pod 拿到锁后再查一次 Redis 直接命中返回，根本不用回源 DB）。

```go
// Go 实战模板：singleflight + Redis 分布式锁 + Double Check
package cache

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"time"

	"github.com/google/uuid"
	"github.com/redis/go-redis/v9"
	"golang.org/x/sync/singleflight"
)

var unlockScript = redis.NewScript(`
if redis.call("get", KEYS[1]) == ARGV[1] then
	return redis.call("del", KEYS[1])
end
return 0
`)

type ProductService struct {
	rdb *redis.Client
	sf  singleflight.Group
}

func (s *ProductService) GetProduct(ctx context.Context, id string) (string, error) {
	if id == "" {
		return "", errors.New("empty product id")
	}
	key := "product:" + id

	// 1. 快路径：直接读 Redis（99.9% 命中）
	if val, err := s.rdb.Get(ctx, key).Result(); err == nil {
		return val, nil
	}

	// 2. 进程内 singleflight 合并：10000 并发 → 仅 1 个代表执行回源逻辑
	v, err, _ := s.sf.Do(key, func() (any, error) {
		// 3. Double Check：等排到自己时，可能别的协程刚回填完
		if val, err := s.rdb.Get(ctx, key).Result(); err == nil {
			return val, nil
		}

		// 4. 跨进程抢随机 token 分布式短锁（防 10 个 Pod 同时打 DB；未抢到锁绝不直接击穿回源！）
		lockKey := "lock:" + key
		token := uuid.NewString()
		for retry := 0; retry < 3; retry++ {
			ok, lockErr := s.rdb.SetNX(ctx, lockKey, token, 3*time.Second).Result()
			if lockErr == nil && ok {
				defer unlockScript.Run(context.Background(), s.rdb, []string{lockKey}, token)
				// Double Check：刚拿到锁再看一眼，可能上一位持有者刚刚写入完成
				if val, err := s.rdb.Get(ctx, key).Result(); err == nil {
					return val, nil
				}
				raw, dbErr := queryProductFromDB(ctx, id)
				if dbErr != nil {
					return "", dbErr
				}
				bytes, _ := json.Marshal(raw)
				ttl := 10*time.Minute + time.Duration(id[len(id)-1]%120)*time.Second
				s.rdb.Set(ctx, key, bytes, ttl)
				return string(bytes), nil
			}
			// 未抢到锁：短暂退避后重读缓存，绝不直接击穿打 DB 或误删别人的锁
			time.Sleep(30 * time.Millisecond)
			if val, err := s.rdb.Get(ctx, key).Result(); err == nil {
				return val, nil
			}
		}
		return "", fmt.Errorf("cache rebuild busy for key %s, trigger degraded fallback", key)
	})
	if err != nil {
		return "", err
	}
	return v.(string), nil
}
```

> **锁失效边界提醒**：如果持锁线程突然 GC 卡顿 5 秒超过了 3 秒锁租期，别的线程会再进 DB 一次。生产里对极热 Key 更推荐 **逻辑过期**（Value 里存 `expireAt`，Redis 不设 TTL，读线程 0 阻塞，发现过期只开一个异步线程 `tryLock` 刷新）——牺牲秒级旧值换取极稳的 P99。

## 2. 穿透升级：什么时候把布隆换成 `Cuckoo Filter`？

在 [Redis 生产实战大全](/04-databases-nosql-analytics/redis/04-production-patterns) 里算过：1 亿个合法 ID 在 1% 误判率下用布隆过滤器约占 **114 MB**。但它**不支持安全删除**（把共享的 `1` 改回 `0` 会连坐误伤别的合法 ID）。

当你的场景**有高频新增 + 下架/注销删除**时，有两个务实方案：
- **方案 A（最常见）**：布隆过滤器继续只管“可能存在”，**删除时往 Redis 写一个短 TTL 空值哨兵（如 `""`，过期 60s）**，再每天低峰期重建一次布隆过滤器；
- **方案 B（高精度且需原地删除）**：改用 **Cuckoo Filter（布谷鸟过滤器，RedisBloom 提供 `CF.ADD / CF.EXISTS / CF.DEL`）**，存指纹而不是 1 bit，在误判率 `< 3%` 时甚至比传统布隆更省内存。**红线**：绝不能对“从未确认插入过”的 ID 调用 `CF.DEL`，否则会误删同指纹的别的合法元素。

## 3. 多级缓存（Caffeine + Redis）与广播失效代码

热 Key（如顶流直播间商品）哪怕全放在 Redis 集群上，也会把单个分片网卡/CPU 打满。标准解法是加一层 **L1 本地内存缓存（Java Caffeine / Go Ristretto）**，把跨机房网络 RTT 从 1ms 降到 **100 纳秒**。

**最关键的一致性问题**：怎么避免改价后部分 Pod 一直留着旧值？答案是 **双保险**：① 本地缓存 TTL 设极短（`5~15 秒`）兜底；② 数据库改完（经 CDC/MQ 或更新接口）往 **Redis Pub/Sub 或 RocketMQ 广播频道** 发一条失效消息，所有 Pod 订阅后立即 `localCache.invalidate(key)`。

```java
// Java 实战模板：Caffeine 本地 L1 + Redis L2 + Redis Pub/Sub 广播失效
public class MultiLevelProductCache {
    private final Cache<String, String> l1 = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(Duration.ofSeconds(10)) // 短 TTL 兜底，防广播消息偶发丢失
            .build();
    private final StringRedisTemplate redis;
    private static final String INVALIDATE_CHANNEL = "cache:invalidate:product";

    public String get(String id) {
        String key = "product:" + id;
        String local = l1.getIfPresent(key);
        if (local != null) return local;

        String remote = redis.opsForValue().get(key);
        if (remote != null) {
            l1.put(key, remote);
            return remote;
        }
        String fresh = loadFromDbAndSetRedis(id, key); // 内部配合 singleflight / 分布式锁
        l1.put(key, fresh);
        return fresh;
    }

    // 写完 DB 后调用：先立刻失效本机 L1，再删 Redis 并广播通知所有其他 Pod 清本地 L1
    public void evictAll(String id) {
        String key = "product:" + id;
        l1.invalidate(key);
        redis.delete(key);
        redis.convertAndSend(INVALIDATE_CHANNEL, key);
    }

    // 每个 Pod 启动时订阅 INVALIDATE_CHANNEL，收到消息后回调：
    public void onInvalidateMessage(String key) {
        l1.invalidate(key);
    }
}
```

<DiagramSlot
  id="redis-5y-02-consistency-race-timeline"
  title="Cache-Aside 极端并发脏数据时序 vs CDC Binlog 异步删缓存闭环"
  type="时间轴并发图"
  goal="看懂为什么“先更 DB 再删缓存”仍要搭配短 TTL 与异步重试"
>
- **整体布局**：上方为慢读 A 与写 B 的交错时间轴；下方为 DB → Binlog → CDC → Kafka → 重试删缓存 + 广播失效 L1 的收敛闭环。
- **核心元素与标注**：红色标注 A 读旧值后卡顿、B 更库删完、A 回填旧值；绿色标注“短 TTL + CDC 重试删缓存 + 广播清 L1”。
- **关键流向与高亮**：强调强一致资金/余额场景根本不走缓存读，直接读主库。
</DiagramSlot>

## 4. Redis 彻底全挂了，系统怎么活下来？

把下面四道闸门提前配进代码和压测演练里：
1. **客户端短超时 + 快速熔断**：Redis 读超时设 `50~100ms`（绝不要用默认 2 秒！），连续失败率超 50% 立即熔断 5 秒，避免把 Tomcat/Go 协程全部拖死在等 Redis 超时上；
2. **DB 并发舱壁限流**：数据库查询入口套上并发信号量（如最多放行 200 个同时在跑的查询，多出来的直接快速失败/返回降级数据），**宁可拒绝 80% 请求，也要保住剩下 20% 正常下单**；
3. **静态/陈旧兜底数据**：商品详情/首页推荐降级为 CDN 静态快照或本地上一份已过期缓存（Stale-While-Revalidate）；
4. **灾后分级预热**：空 Redis 重启上线前，绝不能直接切 100% 流量，先跑预热脚本把 Top 1 万热点 Key 灌入，再按 `10% → 30% → 100%` 灰度切回。

## 5. 常见追问

- **第 1 问**：`singleflight` 和分布式锁分别解决什么问题？为什么两者要叠加用？
  - *答法脉络*：`singleflight` 解决**单机内部** 1 万个并发同时打向 Redis 抢锁的“惊群效应”，把单机请求压成 1 次；分布式锁解决**多台机器之间**同时回源 DB 的竞争。拿到锁后的 Double Check 则防止排队等锁的机器在锁释放后再次重复查库。
- **第 2 问**：Redis Pub/Sub 广播清本地缓存会不会丢消息？丢了怎么办？
  - *答法脉络*：会的！Redis Pub/Sub 不持久化，某台 Pod 恰好网络闪断或重启就会漏收失效消息。生产解法是**双保险**：① 本地 Caffeine 永远配置短 TTL（如 5~15 秒）作为最终一致性兜底；② 对价格等敏感数据改用支持持久化重放的 RocketMQ 广播消费，或者只把“可容忍几秒旧值”的数据放 L1，强一致结算永远查 DB。
- **第 3 问**：Redis 集群因为大促热 Key 或网络抖动彻底不可用时，你的系统怎么保命？
  - *答法脉络*：① 客户端短超时（50~100ms）+ 快速熔断，防止拖垮业务线程池；② L1 本地缓存扛住热点读；③ DB 前加 Sentinel 并发信号量限流与静态/旧值降级，保住核心交易不被雪崩拖死；④ 恢复后先预热 Top 热 Key 再逐步放量切回。
