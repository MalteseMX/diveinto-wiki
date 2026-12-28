---
title: 调度亲和性、HPA 弹性、零停机优雅停机（PreStop）与 Pod 故障排障手册
description: 全面通关 K8s 生产运维深水区：scheduler 预选打分、requests/limits 与 QoS 三级 OOM 宰杀顺序、CPU limits 的 CFS Throttling 毛刺坑、亲和性/污点/PDB/HPA、三大健康探针误配雪崩、零停机发版 502 竞态与 preStop 铁律，以及 5 大高频故障排障速查手册。
---

# 调度亲和性、HPA 弹性、零停机优雅停机（PreStop）与 Pod 故障排障手册

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [01 K8s 全景架构](/07-cloud-native/k8s/01-architecture-and-control-plane)、[02 工作负载与配置](/07-cloud-native/k8s/02-workloads-and-config) 与 [03 K8s 网络与 Service](/07-cloud-native/k8s/03-networking-service-ingress)
> **核心内容**：
> - `kube-scheduler` 怎么在一百台机器里挑中“最合适的那一台”？`NodeAffinity`、`PodAntiAffinity`、污点与容忍（`Taints & Tolerations`）和 `PDB` 怎么打配合防全站单点团灭？
> - 为什么 `requests` 和 `limits` 直接决定节点内存不够时**哪个倒霉蛋第一个被 OOM 宰杀**（**QoS 三级：`Guaranteed` / `Burstable` / `BestEffort`**）？以及为什么大厂 SRE 反复强调：**慎重设置 CPU `limits`！**（`CFS Throttling` 毛刺杀手）
> - `StartupProbe` / `ReadinessProbe` / `LivenessProbe` 怎么配才不会**把一个“只是稍微慢了点”的健康数据库连环重启成雪崩**？
> - **进阶实战必考终极时序题**：为什么配了滚动更新和优雅停机，发版瞬间依然报了一串 **`502 Bad Gateway`**？`Endpoints` 异步摘流 vs `SIGTERM` 并发竞态怎么靠 **`preStop: sleep`** 彻底归零？
> - 线上遇到 **`CrashLoopBackOff` / `OOMKilled (Exit 137)` / `Pending` / `ImagePullBackOff` / `Terminating` 卡死** 怎么 60 秒秒速定位根因？

## 0. 为什么“YAML 写跑起来了”，一上生产还是天天半夜告警？

前三篇我们已经把 K8s 的骨架、积木和血管全部打通了。可真正让 90% 的团队在深夜吃 P0 事故的，从来不是“怎么把服务跑起来”，而是下面这 **4 个极其隐蔽的生产深水炸弹**：
- **炸弹 1（发版闪断）**：每次滚动发版，监控曲线上总要尖叫一下，冒出几十条 **`502`**，客户骂付款报错！
- **炸弹 2（探针雪崩）**：上游数据库抖动了 2 秒，结果你配的 `LivenessProbe` 判定“自己死了”狂重启 100 个 API Pod，重启拉缓存又把数据库直接打穿，全站瘫痪 20 分钟！
- **炸弹 3（毛刺与误杀）**：明明平均 CPU 才用了 20%，接口 P99 延迟却时不时莫名其妙卡顿 `90ms`；晚上节点内存吃紧，核心支付 Pod 居然被日志采集 Pod 给“挤死”了！
- **炸弹 4（全灭事故）**：某台机房物理机硬盘炸了，一查监控——订单服务的 3 个副本居然全被调度器凑巧塞在了这同一台机器上！

**这一篇，我们把这 4 颗炸弹一颗颗彻底拆解，再送你一张一线值班直接掏出来的 5 大故障排障速查图。**

## 1. 智能调度全景：`kube-scheduler` 怎么给 Pod 挑房子？

每当一个新的 Pod 诞生（`nodeName` 为空），`kube-scheduler` 就像一位拿着放大镜的资深房产中介，对集群里所有节点执行严谨的 **`Filter` → `Score` → `Bind` 三步流水线**：

1. **`Filter`（预选 / 硬淘汰）**：先用一堆“一票否决”的硬条件把不合格节点全部划掉——CPU/内存 `requests` 剩得够不够？端口撞没撞？满不满足 `nodeSelector` / 硬亲和性？节点有没有不可容忍的污点（`NoSchedule`）？如果全军覆没，Pod 就卡死在 **`Pending`**！
2. **`Score`（优选 / 打分排队）**：对剩下的合格候选节点，按一堆权重策略综合打分（`0~100`）：资源尽量均衡分布、尽量分散到不同可用区、优先挑本地已经缓存了该镜像的节点（`ImageLocality`）、软亲和加分等。
3. **`Bind`（绑定落锤）**：挑出最高分节点（同分随机挑，防所有新 Pod 扎堆一台机！），异步发请求让 `apiserver` 把 `nodeName` 写进 `etcd`，唤醒目标节点上的 `kubelet` 开干！

<DiagramSlot
  id="cn-k8s-ops-01-scheduler-pipeline"
  title="kube-scheduler 调度流水线：Filter 预选淘汰 → Score 打分优选 → Bind 绑定落锤"
  type="漏斗筛选流水线图"
  goal="一口气理清调度器如何综合资源 requests、亲和/反亲和与污点容忍做出最终落脚决策"
>

- **整体布局**：从左到右画出宽口收窄的三阶段漏斗：① **`Filter`（预选硬淘汰）** → ② **`Score`（打分优选）** → ③ **`Bind`（写回 apiserver）**。
- **核心元素与标注**：
  - **入口**：`待调度 Pod (nodeName: "")` + 候选池 `Node 1 ~ Node 5`。
  - **`Filter` 阶段（淘汰 3 台红叉节点）**：
    - `Node 1` 淘汰：`内存 requests 不足`（红字标：**`看的是 requests，不是 limits，也不是实时使用率！`**）；
    - `Node 2` 淘汰：挂了污点 **`gpu=true:NoSchedule`**，而 Pod 没写对应 `Toleration` 容忍；
    - `Node 3` 淘汰：违背硬反亲和性 `podAntiAffinity`（同机已有 1 个 `order-api` 副本！）。
  - **`Score` 阶段（仅剩 2 台合格节点比拼）**：`Node 4` 得 `68 分`（无镜像缓存）vs **`Node 5` 得 `92 分`**（资源均衡 + 本地已有镜像 + 满足软亲和 `preferred` + 满足 `topologySpreadConstraints` 跨可用区打散！）。
  - **`Bind` 阶段**：调度器调用 `apiserver` 写回 `nodeName: node-5` → 唤醒 `node-5` 的 `kubelet`。
- **关键流向与高亮**：底部附带一排 4 个“调度控制工具箱”小卡片，用一句话点出区别：`亲和性（Pod 主动挑 Node）｜反亲和/拓扑分布（副本跨机跨区打散防团灭）｜污点与容忍（Node 主动嫌弃/驱离 Pod）｜PDB（主动运维腾挪时保证至少活几个！）`。

</DiagramSlot>

### 必须分清的 4 个高频调度控制武器
- **亲和性（`nodeAffinity` / `podAffinity`）**：**“我想和谁住一起”**（如 AI 服务想去带 GPU 标签的节点，计算 Pod 想靠近同机的缓存 Pod 降低网络跳数）。分硬要求（`requiredDuringScheduling...`）和软偏好（`preferredDuringScheduling...`）。
- **反亲和性（`podAntiAffinity`）与 `topologySpreadConstraints`（拓扑分布约束）**：**“核心副本绝对别挤在一起！”** 生产级多副本微服务必配，强制把 3 个副本均匀打散到 **3 台不同物理机 / 3 个不同可用区（AZ）**，单机宕机或单机房断电依然稳如泰山！（注：超大集群几十个副本打散时，用新一代 **`topologySpreadConstraints`** 的 `maxSkew: 1` 比传统 `podAntiAffinity` 更优雅且不卡死！）。
- **污点与容忍（`Taints & Tolerations`）**：与亲和性方向相反，**这是节点“挑剔拒客”**！比如给控制面节点或昂贵的 GPU 节点打上污点 `nvidia.com/gpu=present:NoSchedule`，普通 Web 服务就会被无情拒之门外；只有声明了对应 `toleration` 的 AI 推理 Pod 才能住进去！三种效果：`NoSchedule`（新来的不让进）、`PreferNoSchedule`（尽量别进）、**`NoExecute`**（新来的不让进，**已住着的不容忍老 Pod 当场驱逐赶走！**）。
- **`PDB`（PodDisruptionBudget，中断预算）**：当你做集群升级、缩容节点或 `kubectl drain` 腾空机器维护时，`PDB` 像一份刚性护身符（如 `minAvailable: 2` 或 `maxUnavailable: 1`），**严禁运维自动化工具一口气把所有副本全踢下线！**

## 2. 资源管理、QoS 三级生死榜与 **`CPU limits`** 隐形延迟杀手

### 2.1 `requests` vs `limits` 与 **QoS（服务质量）三级宰杀顺序**

每个容器里都能配两组关键资源值：
- **`requests`（保底底薪 / 调度依据）**：调度器只看它！你写 `requests.memory: 1Gi`，K8s 就承诺保证至少给你留出 1GiB 物理空间，并把 `cpu.weight` 权重分给你；
- **`limits`（封顶红线 / cgroup 硬上限）**：你在运行期最多允许烧多少！一旦 `memory` 超过 `limits`，直接写入我们在 `docker/01` 实跑过的 **`memory.max`**，越界瞬间 **OOMKilled（Exit 137）**！

当某台节点物理内存真不够用、触发节点级 **OOM / Eviction 驱逐保命** 时，K8s 会毫不留情地按 **QoS（Quality of Service，服务质量）三大等级**给 Pod 打上不同高低的 **`oom_score_adj`**（Linux 内核 OOM 杀手优先得分调整值：越接近 `+1000` 越最先被挑中杀掉，负值如 `-997` 则几乎不会动它），按优先级排队处决：

<DiagramSlot
  id="cn-k8s-ops-02-requests-limits-qos"
  title="requests / limits 与 QoS 三级生死榜：节点内存告急时谁先被 OOM 宰杀？"
  type="三级阶梯优先级图"
  goal="彻底掌握 Guaranteed / Burstable / BestEffort 的判定公式与生存优先级，保护核心交易服务绝不被边缘任务连累"
>

- **整体布局**：从左到右按“生存铁律由弱到强”排成三张阶梯牌：红牌 **`BestEffort`（第一个被杀！）** → 黄牌 **`Burstable`（第二个被杀！）** → 绿牌 **`Guaranteed`（最后才动它！）**。
- **核心元素与标注**：
  - **红牌 `BestEffort`（`oom_score_adj = 1000`）**：**判定条件**：Pod 内所有容器**既没写 `requests` 也没写 `limits`**。标红叉：`零保底！节点一吃紧立刻第一个祭天（只适合无所谓随时重跑的离线测试任务）`。
  - **黄牌 `Burstable`（`oom_score_adj` 按 `1000 - request/节点总内存` 动态算）**：**判定条件**：至少一个容器写了 `requests` 或 `limits`，但**不满足** Guaranteed（如 `req=512Mi, limit=2Gi`）。标黄字：`常规业务常见配置，优先杀超额吃得最肥、实际占比远高于 request 的那个！`。
  - **绿牌 `Guaranteed`（`oom_score_adj = -997`）**：**判定条件**：Pod 内**每个容器**都同时显式写了 CPU 和内存的 `requests` 与 `limits`，且 **`requests == limits`**！标绿盾：`最高免死金牌！核心支付、数据库、网关必配内存 Guaranteed（CPU limits 视情况权衡！）`。
- **关键流向与高亮**：底部附带一行醒目警示条：「**内存是不可压缩资源！一旦超额立刻被杀；而 CPU 是可压缩资源——超额不会被杀，但会被疯狂限流（Throttling）！**」。

</DiagramSlot>

### 2.2 颠覆直觉的生产共识：为什么顶级 SRE 都在劝你 **“慎重设置 CPU `limits`！”**？

回到我们在 `docker/01` 亲眼看到的 `/sys/fs/cgroup/cpu.max` 真实输出：**`50000 100000`**！

假设你的 Go/Java 服务平时的 CPU 平均使用率只有 **`20%`**（看着监控空荡荡，你心里暗喜“限得刚刚好！”），于是你顺手给它设了 `requests.cpu: 500m, limits.cpu: 500m`。

**灾难悄无声息地发生了！** 某 10 毫秒内并发来了 5 个请求，JVM/Go 的 4 个线程同时活跃计算——它们只花了 **`12.5ms`** 的真实墙钟时间，就把这个 `100ms` 周期里的 `50ms` 总配额全部烧干！如果这批请求正好从周期起始点到达，接下来的整整 **`87.5ms`**（若像下方示意图在 `t=10ms` 才到达，则剩余 **`77.5ms`**）里，哪怕这台物理机还有 **15 颗空闲 CPU 核心在晒太阳**，Linux 内核的 **CFS Throttling** 依然冷酷地把你的服务**强行冻结罚站！**

结果监控图上：**平均 CPU 只有 20%，但用户接口的 P99 / P999 延迟莫名其妙每隔一会就猛刺到 `100ms+`！**

<DiagramSlot
  id="cn-k8s-ops-03-cpu-cfs-throttling"
  title="隐形延迟杀手：CPU limits 如何制造 87ms 的冻结毛刺（对比不设 CPU limits）"
  type="双轨请求延迟对比图"
  goal="彻底打通“为什么平均 CPU 很低却 P99 延迟飙高”，理解现代云原生推荐设 CPU requests 但慎设 CPU limits 的工程权衡"
>

- **整体布局**：上下两条横向时间轴（长度均为 `200ms`，分为两个 `100ms` CFS 记账周期）。上轨红标「设了 `limits.cpu: 500m`（每 100ms 仅 50ms 配额）」，下轨绿标「只设 `requests.cpu: 500m`，**不设 `limits.cpu`**（保底权重，空闲核可突发）」。
- **核心元素与标注**：
  - **上轨**：一个原本只需要 `25ms` 的多线程请求在第 `10ms` 到达 → 仅跑了 `12.5ms`（4 线程合计 50ms 配额耗尽）→ 红色斜杠长块 **`被 CFS 强制冻结 77.5ms！`**（旁注：`即便宿主机此时 CPU Idle = 80%！`）→ 到第 `100ms` 下个周期才跑完剩下 `12.5ms` → 总耗时 **`102.5ms`（严重尾延迟抖动！）**。
  - **下轨**：同样的 `25ms` 请求到达 → 直接借用宿主机此刻空闲核顺畅跑完 → 总耗时 **`25ms` 丝滑完成！**（旁注：`如果宿主机真的满载抢 CPU，内核仍严格按 requests 对应的 cpu.weight 权重保障你保底算力！`）。
- **关键流向与高亮**：右下角标出权衡边界：「**代价提示**：不设 `CPU limits` 时，记得配合 `memory requests == limits` 保稳定，并防止某单租户程序写死循环/高噪声邻居（或者用 K8s 新内核支持的 burst 配额 / 按监控指标 `container_cpu_cfs_throttled_periods_total` 调优！）」

</DiagramSlot>

### 2.3 弹性扩缩容：`HPA`（Horizontal Pod Autoscaler）

当晚 8 点直播大促流量暴涨 5 倍，靠人肉 `kubectl scale` 根本来不及。**`HPA`** 就是一个每隔 **15 秒** 向 **`metrics-server`** 拉取 CPU/内存使用率的调谐控制器，按极其简洁的公式自动改写 Deployment 的 `replicas`：

```text
期望副本数 = ceil[ 当前副本数 × ( 当前指标平均值 / 目标阈值 ) ]
```

例如当前 4 个副本，目标 CPU 使用率 `60%`，现在实测飙到 `120%`，则瞬间算出 `ceil(4 × 120 / 60) = 8` 副本自动扩容！
- **生产避坑 3 铁律**：
  1. **必须给容器设 `requests.cpu`！** 否则 HPA 算不出百分比分母，直接报错 `unknown` 罢工；
  2. **缩容加防抖稳定窗口（`stabilizationWindowSeconds: 300`）**：防流量刚掉一秒就急着缩容、下一秒流量回来又要冷启动，导致副本数像过山车一样抖动（Flapping）；
  3. **别傻盯着 CPU！** I/O 密集型业务（如消费 Kafka 消息积压、调用 LLM API 等待流式输出）CPU 才 10%，队列早就堆了几十万条！现代生产大量使用 **`KEDA`**（基于 Prometheus QPS、Kafka Lag、Redis 队列长度等自定义事件指标驱动弹性，甚至支持缩容到 0！）。

## 3. 三大健康探针与零停机发版终极时序！

### 3.1 三大探针（`Startup` / `Readiness` / `Liveness`）别再配成连环炸弹！

容器状态显示 **`Running`**，**绝对不代表你的服务已经能接用户流量了！**（Spring Boot 启动可能要加载 25 秒 Bean、预热连接池；或者程序进程还活着，但内部死锁卡死了！）。K8s 给了 3 根听诊器：

1. **`StartupProbe`（启动探针，专治慢启动）**：在它第一次探测成功前，**完全暂停 `Liveness` 和 `Readiness`**！专门保护慢启动的 Java/大缓存服务（比如给它最多 `30 × 5s = 150s` 的启动宽限时间，一旦通过立刻交棒退休）。
2. **`ReadinessProbe`（就绪探针，管“接不接流量”）**：失败了**不杀容器！** 只是悄悄把该 Pod 的 IP 从 Service 的 **`EndpointSlice`** 摘除，让它冷静歇着不接新流量；等它恢复健康再重新加回流量池！
3. **`LivenessProbe`（存活探针，管“杀不杀重启”）**：失败了直接让 `kubelet` **原地 `kill` 重启这个容器！**

<DiagramSlot
  id="cn-k8s-ops-04-three-probes"
  title="三大健康探针生命周期时间轴与“误配 Liveness 雪崩”警示"
  type="状态时间轴对比图"
  goal="彻底分清 Readiness（摘流保命）与 Liveness（重启兜底）的致命区别，杜绝把上游 DB 检查塞进 Liveness 的灾难"
>

- **整体布局**：一条自左向右的 Pod 生命时间轴，分 3 个阶段：① `启动期（StartupProbe 值班）` → ② `正常运行期（Readiness + Liveness 并行值班）` → ③ `异常发生期（上下分叉演示两种探针的完全不同后果）`。
- **核心元素与标注**：
  - **阶段 ① `StartupProbe`**：标蓝条（如 `failureThreshold: 30, periodSeconds: 5`），提示：`成功一次后永久退场，彻底避免慢启动 Java 服务被 Liveness 提前反复杀死陷入死循环！`。
  - **阶段 ②→③ 上分叉（`ReadinessProbe` 失败）**：**橙色温和动作** → 仅从 `EndpointSlice` 摘掉该 Pod IP（**不重启容器！**），`kube-proxy` 不再转发新流量给它 → 恢复后自动重新入列！
  - **阶段 ②→③ 下分叉（`LivenessProbe` 失败）**：**鲜红猛烈动作** → **`kubelet` 直接发信号杀掉并重启容器！**
  - **底部红色灾难警报框（最经典事故！）**：`Liveness` 误调 `/health` 且里面连带查了 **`MySQL / Redis` 连通性** → 上游 DB 短暂抖动 3 秒 → **全体 100 个 API Pod 同时被 `Liveness` 判死刑齐刷刷重启** → 100 个 Pod 同时重启狂连重建连接池 + 刷缓存 → **把原本快恢复的 DB 彻底锤死，全站崩溃！**
- **关键流向与高亮**：用醒目绿牌钉死铁律：**`Liveness` 只准检查进程自身是否死锁/僵死（极轻 `/livez`），绝不依赖外部 DB/Redis/下游 RPC！依赖健康检查一律只放进 `Readiness`（`/readyz`）！**

</DiagramSlot>

### 3.2 进阶实战必考压轴：零停机发版为何还会冒 **`502`**？`preStop` 的竞态真相！

假设你自以为做得很完美：配好了 `maxUnavailable: 0`、配好了 `ReadinessProbe`、Dockerfile 也用了 Exec-form（没有 Shell 吞信号）、Java/Go 代码也监听了 `SIGTERM` 优雅停机！

**结果一发版，监控曲线上照样精准蹦出十几条 `502 Bad Gateway`！为什么？**

因为你撞上了 K8s 里最著名的 **“并行异步竞态条件（Race Condition）”**！当一个老 Pod 被决定删除（进入 `Terminating`）的那 **第 `0` 毫秒**，**两条完全独立的链路同时并发开跑**：
- **链路 A（控制面 → 各节点 `kube-proxy` 摘流）**：`apiserver` 标 Pod 为 `Terminating` → `EndpointSlice Controller` 把老 Pod IP 踢出列表 → Watch 推给 100 台节点的 `kube-proxy` / Ingress Controller / Envoy → 刷新本机 `iptables/IPVS` 规则……**这一整圈跨网络异步传播，通常需要 `1 ~ 3 秒`！**
- **链路 B（本机 `kubelet` → 老 Pod 停机）**：`kubelet` 收到通知，**几乎在同一毫秒立刻把 `SIGTERM` 拍到老容器脸上！**

**灾难就在这 `0 ~ 3 秒` 的时间差里发生**：你的应用刚收到 `SIGTERM`，**`0.01 秒` 就乖乖把 HTTP `8080` 端口关了准备退场**——可此时此刻，隔壁节点 Ingress 的 `EndpointSlice` 缓存还没刷完，**还在源源不断地把新用户的付款请求往你刚刚关掉的 `8080` 端口上砸！** 客户端当场吃到一嘴 **`Connection refused / 502 Bad Gateway`！**

<DiagramSlot
  id="cn-k8s-ops-05-zero-downtime-shutdown"
  title="零停机发版终极时序竞态：异步摘流慢于 SIGTERM 导致 502 及 preStop 完美解法"
  type="双轨并发竞态时序图"
  goal="亲眼看清那致命的 1~3 秒空窗期怎么产生 502，以及为什么加上 preStop sleep 5~10s 就能实现真正零报错发版"
>

- **整体布局**：上下两条横向时间轴（起点均为 `t=0s：Pod 被标记 Terminating`）。上轨红标「没有 `preStop`（必冒 502 闪断！）」，下轨绿标「加上 `preStop: sleep 10`（真正 0 报错优雅退场！）」。
- **核心元素与标注**：
  - **上轨（双线并发撞车）**：
    - 摘流线：`t=0s` 触发 → `t=0~2.5s` 异步同步 `EndpointSlice → kube-proxy/Ingress`（黄条推进中……`t=2.5s` 才真正停止向老 Pod 派发新流量！）。
    - 容器线：`t=0.05s` 立刻收到 `SIGTERM` → **`t=0.1s` 关闭监听端口退出！** → 在 **`t=0.1s ~ 2.5s`** 这段血红重叠空窗期画满闪电图标：**`新请求仍疯狂打向已关闭端口 → 连续 502 Bad Gateway！`**。
  - **下轨（完美错峰）**：
    - 摘流线：照常 `t=0~2.5s` 完成全网摘流。
    - 容器线：`t=0s` 先执行 **`preStop: ["sh", "-c", "sleep 10"]`**（**阻塞 `SIGTERM` 10 秒！** 期间容器继续**健康接完路上最后那批迷路的新请求**！）→ `t=10s` 全网流量早已彻底切走，`kubelet` 这时才发 **`SIGTERM`** → 应用安全停止监听、排空在途请求（比如 `t=10~14s`）、关闭 DB 连接池 → **`t=14s` 干净返回 `Exit 0`！**（旁注数学公式：`terminationGracePeriodSeconds (如 30s) >= preStop 秒数 (10s) + 应用排空最大耗时 (15s) + 余量 (5s)`！）。
- **关键流向与高亮**：右下角加一条无 Shell 镜像进阶贴士：「**用 `distroless` 没 `sh/sleep` 怎么办？** K8s 1.29+ 原生支持 **`lifecycle.preStop.sleep: { seconds: 10 }`**（GA 1.34，不需要容器里有 `sleep` 二进制！），或者直接在应用代码收到 `SIGTERM` 后自己先延迟 5~10 秒再关端口（同时注意保持 `/readyz` 返回 `503`）！」。

</DiagramSlot>

下面这份直接能抄进生产的 YAML 黄金模板，把本篇全部心法一次凝聚：

```yaml
spec:
  # 必须大于：preStop 等待时间(10s) + 应用最长在途请求排空时间(15s) + 余量(5s)
  terminationGracePeriodSeconds: 35
  topologySpreadConstraints:
    - maxSkew: 1
      topologyKey: topology.kubernetes.io/zone
      whenUnsatisfiable: DoNotSchedule
      labelSelector:
        matchLabels:
          app: order-api
  containers:
    - name: order-api
      image: registry.example.com/order-api:v2.4.1
      resources:
        requests:
          cpu: "500m"
          memory: "1Gi"
        limits:
          # 核心服务内存 Guaranteed（requests == limits），慎设 CPU limits 避免 CFS 毛刺！
          memory: "1Gi"
      startupProbe:
        httpGet: { path: /livez, port: 8080 }
        failureThreshold: 30
        periodSeconds: 5
      readinessProbe:
        httpGet: { path: /readyz, port: 8080 } # 可检查内部预热与核心依赖
        periodSeconds: 5
        failureThreshold: 3
      livenessProbe:
        httpGet: { path: /livez, port: 8080 } # 只查自身僵死，绝不查 DB/Redis！
        periodSeconds: 10
        failureThreshold: 3
      lifecycle:
        preStop:
          # 现代无 shell 镜像（distroless）可直接用原生 sleep 动作（较新 K8s）
          sleep:
            seconds: 10
```

## 4. 生产 5 大高频故障排障速查手册（值班救命神器）

凌晨 3 点报警把你吵醒，别慌！打开终端按这张决策树顺藤摸瓜，95% 的故障 60 秒锁定元凶：

<DiagramSlot
  id="cn-k8s-ops-06-troubleshooting-tree"
  title="K8s 生产 5 大高频 Pod 故障 60 秒排障决策树"
  type="故障分类排查树图"
  goal="建立标准化肌肉记忆：看到任何异常状态字样，一秒反应出第一条要敲的诊断命令和 Top3 根因"
>

- **整体布局**：左侧起点 **`kubectl get pods` 发现状态异常**，向右分叉出 5 条不同颜色的横向排查路径卡片，每张卡片固定包含 3 栏：`状态名` → `首查命令` → `Top 根因与解药`。
- **核心元素与标注**：
  - ① **黄色 `Pending`（一直调度不上节点）** → `kubectl describe pod <p>` 看 `Events` → 节点 CPU/内存 `requests` 不足 / 缺 `Toleration` 容忍污点 / 反亲和无解 / PVC 没绑定成功（`WaitForFirstConsumer` 或 StorageClass 错误）。
  - ② **橙色 `ImagePullBackOff` / `ErrImagePull`** → `kubectl describe pod <p>` → 镜像名或 tag 拼错 / 私有仓库漏配 `imagePullSecrets` 或凭据过期 / 节点到仓库网络超时限流。
  - ③ **红色 `CrashLoopBackOff`（启了崩、崩了启，指数退避 `10s→20s→40s→5min`）** → **`kubectl logs <p> --previous`（看上一具尸体的遗言！）** → 代码启动 panic/异常 / 环境变量或 ConfigMap 缺必填项 / 数据库连接串错 / `LivenessProbe` 误杀（注意：它本身不是错误原因，只是“反复崩溃中”的症状！）。
  - ④ **深红 `OOMKilled`（`Exit Code 137`）** → `kubectl describe pod <p>` 查 `Last State: Terminated / Reason: OOMKilled` → 容器内存突破 `limits`（Java 未开感知/堆外泄漏、Go 没设 `GOMEMLIMIT`、大报表一次性加载进内存）。
  - ⑤ **紫色 `Terminating`（永久卡死删不掉）** → `kubectl get pod <p> -o yaml` 查 **`finalizers`** + 节点状态 → 节点 `NotReady` 失联 / `preStop` 卡死或挂载卷卸载僵死 / 控制器（如 PVC/Namespace）挂着遗留 `finalizer` 未清除（紧急确认无副作用后可 `--force` 或排查修复节点/控制器）。
- **关键流向与高亮**：底部贴一条排查口诀：「**看 `Events` 敲 `describe`，看遗言敲 `logs --previous`，进无 shell 镜像查网络敲 `kubectl debug`！**」。

</DiagramSlot>

顺手补充一个极高频的 **`Exit Code` 密码本**：
- **`0`**：正常干完活退出（`Job` 期望状态）；
- **`1`**：应用自身报错退出（看 `logs --previous`）；
- **`137`**（`128 + 9`）：收到 **`SIGKILL (9)`** 强杀——**90% 是 `OOMKilled`**，也可能是超过 `terminationGracePeriodSeconds` 被强杀；
- **`143`**（`128 + 15`）：收到 **`SIGTERM (15)`** 退出（常见于优雅停机退出或被发版/驱逐终止）。

## 5. 选型权衡（Trade-off）与生产实战视角

把这一整章浓缩成 **3 条 架构视角才真正吃透的反直觉权衡**：
1. **“完美配置不存在，永远在成本与稳健之间做减法”**：给所有测试环境和小服务都硬上 `Guaranteed` + 3 AZ 反亲和 + `preStop: 30s`，会导致集群碎片率极高、账单翻倍且发版奇慢。正确姿势是 **分级 SLA**：核心支付/交易链路用 `Guaranteed`（内存）+ 跨 AZ `topologySpreadConstraints` + `PDB` + 严谨 `preStop`；普通内部后台与批处理大胆用 `Burstable`/`Spot` 抢占式实例压榨降本！
2. **“CPU `limits` 不是绝对禁区，而是看邻居可信度”**：自己内部可信微服务、延迟敏感型 API（电商/IM/网关），优先 **设 `requests` + 不设 `limits`（或给较大 burst 裕量）** 杜绝 CFS 毛刺；但多租户 SaaS、不确定行为的离线脚本或极易写死循环的实验任务，还是得加 `limits` 防止“吵闹邻居”拖垮全节点！
3. **“能用 `Readiness` 缓解的，绝不用 `Liveness` 粗暴重启”**：重启从来不是治病的药——很多时候“服务慢”是因为外部依赖抖动或 GC 暂停，粗暴重启反而制造“冷启动 + 缓存击穿 + 连接池风暴”的二次踩踏！

## 6. 常见追问

**第 1 问（Lv1 校招）：“Pod 的 `requests` 和 `limits` 有什么区别？节点内存不够时 K8s 先杀谁？”**
> **参考作答脉络**：`requests` 是保底额度，是 **`kube-scheduler` 预选打分的唯一依据**；`limits` 是运行期硬上限，写入内核 `cgroup`（超内存触发 OOMKilled，超 CPU 触发 CFS Throttling 限流）。内存紧缺按 **QoS 三级顺序**宰杀：先杀既没配 `requests` 也没配 `limits` 的 **`BestEffort`**，再杀配置不等的 **`Burstable`**（优先杀实际吃超额最猛的），最后才动 `requests == limits` 齐备的 **`Guaranteed`**。

**第 2 问（Lv2 社招）：“你线上遇到过 average CPU 不高、但 P99 接口延迟却莫名飙到 100ms 左右的诡异问题吗？”**
> **参考作答脉络**：大概率是 **CPU `limits` 引发的 `CFS Throttling`**！Linux CFS 按 `100ms` 周期记账配额（如 `limits: 500m` 即 `50ms/100ms`）。多线程并发突发瞬间可能 `12.5ms` 就把 `50ms` 烧光，哪怕物理机 80% 空闲也得强制冻结 `87.5ms` 等下个周期！排查指标看 `container_cpu_cfs_throttled_periods_total`。核心低延迟 API 的工程解法通常是：**保住合理的 CPU `requests`（靠权重保障底线），慎设或放宽 CPU `limits`**。

**第 3 问（Lv2）：“`Startup`、`Readiness`、`Liveness` 三个探针有什么区别？配探针有哪些致命误区？”**
> **参考作答脉络**：`StartupProbe` 保护慢启动应用，通过前屏蔽另两个探针防提前误杀；`ReadinessProbe` 失败只把 Pod 从 `EndpointSlice` 摘流保命、不重启；`LivenessProbe` 失败直接重启容器。**最致命的误区**是把检查外部 MySQL/Redis/下游 RPC 连通性的逻辑放进 `LivenessProbe`——一旦 DB 短暂抖动，全集群 Pod 连环自杀重启，引发缓存与连接池风暴拖死全局。

**第 4 问（Lv2~Lv3 压轴）：“配好了 `Deployment` 滚动更新和优雅停机，为什么发版瞬间依然报了 `502 Bad Gateway`？怎么彻底实现零停机？”**
> **参考作答脉络**：这是经典的 **`EndpointSlice` 异步摘流 vs `SIGTERM` 并发竞态**！`t=0s` 标 Pod 为 `Terminating` 时，全网 `kube-proxy`/Ingress 刷新转发规则需要异步 `1~3s`，而 `kubelet` 几乎同时就把 `SIGTERM` 发给了老容器。老容器若立刻关端口退出，还在途的新请求打进来就报 502。**完美解法 4 件套**：① Dockerfile 用 Exec-form（防 Shell 吞信号）；② 配 **`preStop` 等待 `5~10s`**（无 shell 镜像用 K8s 原生 `preStop.sleep`），确保全网彻底摘流完毕再接 `SIGTERM`；③ 代码收到 `SIGTERM` 后优雅排空在途请求并关连接池；④ `terminationGracePeriodSeconds` 必须大于 `preStop + 排空耗时 + 余量`。

**第 5 问（Lv3 资深架构）：“给你一个线上突然 `CrashLoopBackOff` 或 `OOMKilled (Exit 137)` 或卡死 `Pending` 的 Pod，你的标准化排查顺序是什么？”**
> **参考作答脉络**：先澄清 `CrashLoopBackOff` 是反复崩溃退避的症状而非根因。① `Pending` 先 `describe pod` 看 `Events`（资源不足/污点无容忍/反亲和/PVC 异常）；② `CrashLoopBackOff` 核心是 **`kubectl logs <pod> --previous`** 看上次崩溃遗言，外加查配置/启动参数/是否被 `Liveness` 误杀；③ `Exit 137` / `OOMKilled` 确认 `describe` 的 `Last State`，排查是否突破内存 `limits`（JVM 堆外溢出、未感知 Cgroup、Go 漏设 `GOMEMLIMIT` 或大查询全量加载）；④ `Terminating` 卡死查节点健康、挂载卷状态与遗留 `finalizers`。若使用 `distroless` 无 shell 镜像，结合 **`kubectl debug`** 挂临时排障容器进入同一命名空间诊断。
