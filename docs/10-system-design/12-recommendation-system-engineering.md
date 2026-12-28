---
title: 推荐系统工程架构：召回、粗排、精排、重排与特征平台
description: 从全栈与后端工程视角彻底看懂信息流背后的四级漏斗、双塔向量召回、多路召回合并去重、Kafka+Flink 实时特征拼接、MMR 打散重排与在线/离线特征穿越避坑。
---

# 推荐系统工程架构：召回、粗排、精排、重排与特征平台

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [Embedding 与向量相似度度量直觉](/03-databases-relational/pgvector/01-embedding-and-similarity) 与 [pgvector IVFFlat 与 HNSW](/03-databases-relational/pgvector/02-ivfflat-and-hnsw)
> **核心内容**：
> 1. 为什么不能用一个超级大模型直接给全站 1 亿条商品/视频打分（算力与延迟算账）；
> 2. 工业界通用的 **四级漏斗：召回 → 粗排 → 精排 → 重排** 各自怎么分工与分配毫秒预算；
> 3. **双塔模型 + 向量检索（ANN）** 如何把用户兴趣和亿级物品在 20ms 内匹配出来，并附多路召回合并与 **MMR 多样性打散** 伪代码；
> 4. 后端与数据工程最核心的四大战场：**Kafka+Flink 实时特征管道、Feature Store 在线/离线一致性（防特征穿越）、曝光去重与冷启动降级**。

## 0. 没有漏斗之前会发生什么？

假设你刚给公司写完了一个短视频 App，现在库里有 **1000 万条**视频。每次用户下拉刷新，产品要求 **200ms 内**返回最想看的 20 条。

最直觉的方案是：写一个极其聪明的深度学习模型，每次刷新时把 1000 万条视频逐一喂进去算一个“用户会点赞的概率”，排序取前 20。

让我们算一笔简单的账：哪怕模型算 1 条只需要 **0.1 毫秒**，算完 1000 万条也要 **1000 秒（16 分钟）**！用户早把 App 卸载了。

所以工业界所有推荐系统都采用同一种优雅的妥协——**逐级缩小的漏斗（Cascade Funnel）**：越往上游候选越多、模型越轻越快；越往下游候选越少、模型越重越准。

## 1. 四级漏斗全景：从 1000 万到 20 条的 150ms 旅程

<DiagramSlot
  id="sd-rec-01-funnel-architecture"
  title="推荐系统经典四级漏斗：数量级压缩与延迟预算分配"
  type="漏斗架构图"
  goal="一眼看清召回/粗排/精排/重排各自处理多少候选、花多少毫秒、核心目标是什么"
>
- **整体布局**：从左到右 4 个逐级收窄的漏斗阶段，底部贯穿一条时间预算条（总计 ~150ms），上方贯穿一条横跨全链路的“用户/物品特征服务（Redis/Feature Store）”。
- **核心元素与标注**：
  1. **多路召回**（1000万 → 2000，~30ms）：热门/关注/协同过滤/双塔向量 ANN，追求“别漏掉好内容”；
  2. **粗排**（2000 → 300，~20ms）：轻量打分/简单 MLP，砍掉明显不相关的；
  3. **精排**（300 → 50，~60ms）：重型深度学习模型（如 DeepFM/DIN），融合实时行为预测点击率/停留时长；
  4. **重排**（50 → 20，~15ms）：业务规则——同类打散、去重、插广告、合规过滤。
- **关键流向与高亮**：标注“过滤已曝光”放在召回合并后、粗排前，避免把计算预算浪费在用户昨天刚刷过的视频上。
</DiagramSlot>

| 阶段 | 输入 → 输出 | 延迟预算 | 核心目标 | 典型方法 |
| --- | --- | --- | --- | --- |
| **多路召回** | 1000 万 → 2000 | ~30ms | **求全**（别漏掉用户喜欢的） | 双塔 ANN、关注流、热门榜、标签倒排、协同过滤 |
| **粗排** | 2000 → 300 | ~20ms | **省算力**（筛掉明显不搭的） | 轻量双塔/浅层 **`MLP`**（多层感知机，结构简单计算极快的轻量神经网络） |
| **精排** | 300 → 50 | ~60ms | **求准**（精准预测 **`CTR`**［Click-Through Rate 点击率］/时长） | **`DIN / DeepFM`**（工业界经典深度特征交叉与用户历史兴趣注意力排序模型） / 多目标融合 |
| **重排** | 50 → 20 | ~15ms | **体验与商业**（多样性/广告/合规） | MMR 打散、同作者频控、混排插广告 |

## 2. 召回核心：双塔模型与多路合并去重

为什么“双塔”能扛住亿级候选毫秒级召回？诀窍就是**把昂贵计算拆成“离线算好”和“在线只做点积”**：
- **物品塔（Item Tower）**：把视频标题、标签、类目、作者特征喂进模型输出 128 维向量，**离线提前算好**全站 1000 万条视频灌进 HNSW / Faiss / Milvus 索引；
- **用户塔（User Tower）**：刷新那一刻，只把**这一个用户**的画像和最近 10 次点击序列实时算出 1 个 128 维向量；
- **在线匹配**：用用户向量去查最相似的 Top-500 物品，耗时仅 **10~20ms**。代价是两塔在点积前没有早期特征交叉，所以精细排序必须交给精排层。

<DiagramSlot
  id="sd-rec-02-two-tower-retrieval"
  title="双塔召回模型：离线物品向量入库与在线毫秒级 ANN 检索"
  type="架构拓扑图"
  goal="看懂为什么用户特征和物品特征解耦成两座塔后，就能用近似最近邻（ANN）实现亿级召回"
>
- **整体布局**：左侧上半为“用户塔”（在线实时：画像+近 10 次点击 → 128d 向量），左侧下半为“物品塔”（离线批处理：标题/标签/类目 → 128d 向量），中间指向 **ANN 向量索引（HNSW/IVF）**，右侧输出 Top-500 召回候选。
- **核心元素与标注**：蓝色标“在线低延迟路径”，灰色标“离线/准实时向量预计算路径”。注明代价：“两塔点积前**没有交叉特征**，只能做召回。”
- **关键流向与高亮**：绿色高亮“一次用户推理 + 一次 ANN 查询 = 20ms 扫遍千万候选”。
</DiagramSlot>

### 多路召回并发合并与去重伪代码（Go）

```go
// 并行拉取多路召回，任一路超时立即丢弃不阻塞整体
func MultiChannelRecall(ctx context.Context, userID int64, seenFilter BloomOrSet) []Candidate {
    recallCtx, cancel := context.WithTimeout(ctx, 30*time.Millisecond)
    defer cancel()

    channels := []struct {
        name  string
        quota int
        fn    func(context.Context, int64, int) ([]int64, error)
    }{
        {"two_tower_ann", 800, recallByVector},
        {"following_feed", 300, recallByFollow},
        {"hot_trending", 400, recallHotPool},
        {"tag_inverted", 500, recallByUserTags},
    }

    type result struct{ ch string; ids []int64 }
    resCh := make(chan result, len(channels))
    for _, ch := range channels {
        go func() {
            ids, err := ch.fn(recallCtx, userID, ch.quota)
            if err == nil {
                resCh <- result{ch.name, ids}
            } else {
                resCh <- result{ch.name, nil} // 单路超时/失败降级为空
            }
        }()
    }

    merged := make(map[int64]*Candidate, 2000)
    for range channels {
        r := <-resCh
        for _, id := range r.ids {
            if seenFilter.Contains(id) {
                continue // 过滤已曝光历史，不浪费后续粗排精排算力
            }
            if c, ok := merged[id]; ok {
                c.Sources = append(c.Sources, r.ch) // 多路命中可作为强信号
            } else {
                merged[id] = &Candidate{ItemID: id, Sources: []string{r.ch}}
            }
        }
    }
    return mapValues(merged)
}
```

## 3. 重排打散：MMR 与同作者频控伪代码

精排只看单条得分，很容易把 10 条“做饭视频”连着排在最前面，用户刷 3 条就腻了。重排层常用 **MMR（Maximal Marginal Relevance，最大边际相关性）** 在“相关性得分”和“与已选集合的相似度”之间做折中：

```python
def rerank_mmr_with_freq_cap(items, top_k=20, lam=0.7, max_same_author=2):
    """
    items: 精排输出的候选列表，含 score, category, author_id, embedding
    lam: 越大越重得分，越小越重多样性
    """
    selected = []
    author_count = {}
    pool = sorted(items, key=lambda x: x.score, reverse=True)

    while pool and len(selected) < top_k:
        best_item = None
        best_mmr = -1e9
        for cand in pool:
            if author_count.get(cand.author_id, 0) >= max_same_author:
                continue  # 硬规则：同一刷里同作者最多出现 2 次
            if not selected:
                mmr = cand.score
            else:
                max_sim = max(cosine_sim(cand.emb, s.emb) for s in selected)
                mmr = lam * cand.score - (1 - lam) * max_sim
            if mmr > best_mmr:
                best_mmr = mmr
                best_item = cand
        if best_item is None:
            break
        selected.append(best_item)
        author_count[best_item.author_id] = author_count.get(best_item.author_id, 0) + 1
        pool.remove(best_item)
    return selected
```

## 4. 后端与数据工程四大核心基建（大厂面试必考！）

1. **曝光去重（Seen Filter）**：不能把用户刚划走的视频再推一遍。常用两级组合：近 24 小时精准去重放 Redis Set/Ring Buffer，近 30 天历史用 **布隆过滤器**（每用户几十字节到几 KB，容忍 0.1% 误判——少推一条无感，重复推用户极反感）。
2. **实时特征管道（Kafka + Flink + Redis）**：用户 2 秒前刚给一只猫点了赞，下一刷就应该多出猫！链路：`客户端埋点 → Kafka → Flink 滑动窗口聚合（近 10m 点击类目、最近 50 次交互 ID 序列）→ 写入 Redis Hash / Feature Store`（端到端延迟 `< 1~3 秒`）。典型 Redis 特征存储结构：
   ```text
   KEY:   u_feat:{user_id}  (Hash, TTL=7d)
   FIELD: last_click_ids   -> "[9912,8841,7720,...]"   // 最近 50 条互动序列
   FIELD: cat_ctr_1h       -> "{\"cat\":12,\"clk\":8,\"imp\":40}" // 1 小时类目点击率
   ```
3. **Feature Store 在线/离线一致性与防“特征穿越”（大厂高频杀手题！）**：
   - **什么是 Training-Serving Skew（训练-线上不一致）？** 训练时用 Hive/Spark SQL 算“用户过去 7 天点击率”，线上服务用 Go/Java 代码现场重算一遍——只要两边时区、空值填充或窗口边界差了一点点，**离线评估指标极高，一上线就暴跌**。解法：**一套特征定义同时产出离线样本和在线 Redis**（Feature Store 如 Feast / 自研）。
   - **什么是特征穿越（Data Leakage）？** 构造训练样本时，不小心把“这条视频发布后**未来**的累计点赞数”当成**当时曝光那一刻**的特征喂给模型——模型离线背题拿 99 分，线上根本看不到未来数据直接翻车。解法：**严格按曝光时间戳做 Point-in-Time Join（时间点快照对齐）**，只取 `event_time <= impression_time` 的特征！
4. **冷启动与降级兜底**：
   - 新用户：用地区/机型/引导兴趣标签 + 全球高热兜底榜，前 5 刷快速探索；
   - 新视频：进小流量赛马池，保底给 200 次随机曝光测试点击率，达标再晋级；
   - **降级底线**：精排模型服务超时（`> 80ms`）或报错，**绝不能白屏**！立即降级返回粗排或热门缓存，并触发告警。

## 5. 常见追问

- **第 1 问（校招）**：为什么推荐系统要分成召回、粗排、精排、重排这么多层？
  - *答法脉络*：先算账（单重模型扫千万候选延迟爆炸至 16 分钟），再讲漏斗逐级缩量 + 各层目标差异（召回求全、粗排省算力、精排求准、重排求多样性与业务规则）。
- **第 2 问（社招）**：双塔模型召回快的原因是什么？它有什么天然缺陷？
  - *答法脉络*：物品向量可离线预计算进 ANN 索引，在线只推理一次用户塔 + 内积检索；缺陷是点积前无早期特征交叉，无法刻画“这个用户×这个商品”的精细组合，必须交给精排层补足。
- **第 3 问（社招进阶）**：为什么模型离线 **`AUC`**（Area Under Curve，衡量推荐排序模型把用户会点击的正样本排在未点击负样本前面的离线核心打分指标）涨了很多，一上线业务点击率反而掉了？
  - *答法脉络*：重点排查三大工程杀手：① **特征穿越（Data Leakage）**——离线 Join 用了曝光时刻之后才产生的未来统计值，需改用 Point-in-Time Join；② **训练-线上不一致（Training-Serving Skew）**——离线 Python/Spark 与线上 Java/Go 两套逻辑口径不一致，需用统一 Feature Store；③ **采样偏差或线上延迟超时触发了部分降级**。
- **第 4 问（架构进阶）**：怎么保证用户刚点完赞下一刷立刻变？并同时防重复推荐和精排超时白屏？
  - *答法脉络*：串联 **Kafka + Flink + Redis 实时特征链路**（实时行为序列写入 Redis Hash 供用户塔与精排拉取）、**近短期 Set + 长期布隆过滤器曝光去重**、以及 **多路召回单路超时丢弃 + 精排超时降级热门缓存**。
