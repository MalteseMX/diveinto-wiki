---
title: 核心资源对象演进：Pod（Pause 容器）、Deployment、StatefulSet、DaemonSet 与配置管理
description: 彻底讲透 K8s 为何不直接调度容器非要发明 Pod（Pause 沙箱与 Sidecar 模式），全景对比 Deployment / ReplicaSet、StatefulSet（稳定网络标识 + 独立 PVC）、DaemonSet、Job/CronJob 四大工作负载，以及 ConfigMap 与 Secret 的挂载热更新坑与“默认非加密”安全真相。
---

# 核心资源对象演进：Pod（Pause 容器）、Deployment、StatefulSet、DaemonSet 与配置管理

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [01 K8s 控制面与工作节点全景架构](/07-cloud-native/k8s/01-architecture-and-control-plane)
> **核心内容**：
> - 明明 Docker 容器就是最小运行单元，K8s 为什么非要多发明一层 **`Pod`**？神秘的 **`Pause`（沙箱）容器** 到底是怎么撑起 Istio Sidecar、日志收集等神仙模式的？
> - 无状态服务为什么不直接写裸 Pod，而要 **`Deployment → ReplicaSet → Pod` 三级套娃**？
> - 面对 MySQL、Kafka、Redis 这种**有状态（Stateful）** 怪物，为什么 `Deployment` 直接跪地？**`StatefulSet` 的三件法宝**（稳定网络标识 + `Headless Service`、独立专属 PVC、有序启停）是怎么精准破局的？
> - 面试超级高频的安全炸弹：**`Secret` 真的“加密”了吗？** `ConfigMap` 挂载环境变量 vs 挂载文件卷，`subPath` 为什么会让热更新当场失效？

## 0. 直接调度单容器，会撞上什么尴尬现场？

上一篇我们把 K8s 集群大脑和肌肉的骨架搭起来了。这一篇我们往集群里“塞业务”，看看 K8s 每天打交道最频繁的“积木块”。

先思考一个直觉问题：**我在 K8s 里直接跑一个个独立的 Docker 容器不行吗，非要再包一层叫 `Pod`（豌豆荚）的壳干嘛？**

来看一个极其真实的生产场景：你写了一个只管业务下单的 Go 服务，它需要另外两个“贴身小跟班”：
- 跟班 1：**日志收集器（Fluent Bit）**，必须实时读取主程序吐到某个本地目录的日志文件；
- 跟班 2：**安全代理（Envoy Sidecar）**，负责替主程序加密所有进出网络的 TLS 流量（mTLS），并且主程序代码里希望只发 `http://localhost:9001` 就能把请求交给代理转发！

如果你把主程序和两个跟班分别当成**3 个互不相干的独立容器**扔给调度器：
1. 调度器一不小心把它们分到了 **3 台不同的物理机**上——本地日志文件直接读不到！
2. 哪怕凑巧分到同一台机，它们各自有独立的 `NET Namespace` 和 IP，根本没法通过 `localhost` 互通！
3. 主程序想先等代理把加密隧道建好再启动，它们却各跑各的生命周期，协调起来痛苦不堪！

一句话记住核心心法：**容器是“单个进程”，而现实业务往往是一组“同生共死、必须住同一间房、共用一张网卡和一块本地盘的紧密协作进程”。`Pod` 就是这间共享的“豌豆荚合租房”，也是 K8s 里调度、扩缩容、分配 IP 的最小原子单位！**

## 1. `Pod` 的底层魔术：神秘的 `Pause` 基础设施容器

打开任何一台 K8s 工作节点，执行 `crictl ps`，你会惊讶地发现：明明你只部署了 1 个 Nginx Pod，节点上却静悄悄多出了一个叫 **`pause`**（`registry.k8s.io/pause`）的迷你容器——它几乎什么代码都不跑（源码就几十行 C 代码，镜像大小 **不到 1MB**），永远只干一件事：调用 `pause()` 系统调用躺平睡觉！

**这个躺平的 `Pause` 容器，正是整个 Pod 共享魔术的灵魂锚点！**

想一想：如果不用 `Pause` 容器，直接让“业务容器 A”作为大哥、让“Sidecar 容器 B”共享 A 的网络命名空间，会发生什么灾难？——**只要业务容器 A 抛了个异常崩掉重启，它的 `NET Namespace` 当场跟着销毁，IP 变了，Sidecar B 的网络也瞬间断死！**

于是 K8s 工程师极其聪明地派出了永远不会崩溃的 **`Pause` 容器当“房东”**：
1. `kubelet` 创建 Pod 时，**第一个启动的一定是 `Pause` 容器**；
2. 由 `Pause` 容器创建并死死持有这个 Pod 专属的 **`NET`、`IPC`、`UTS` 命名空间**（以及 Pod 的唯一 IP 地址和 `eth0` 网卡！）；
3. 随后启动的**业务容器**和 **Sidecar 容器**，全都以类似 `docker run --network=container:pause` 的方式**加入 `Pause` 容器的命名空间！**
4. 就算业务容器崩了重启 100 次，**只要 `Pause` 房东还稳如泰山，Pod 的 IP、网络端口表、已经建立好的网络连接上下文、共享的 `emptyDir` 本地卷全都原封不动！**

<DiagramSlot
  id="cn-k8s-wl-01-why-pod-pause"
  title="Pod 的底层真相：Pause 沙箱容器如何撑起多容器共享与 Sidecar 模式"
  type="嵌套沙箱容器布局图"
  goal="彻底看懂 K8s 为什么必须发明 Pod，以及 Sidecar（如 Envoy / 日志收集）为何能通过 localhost 零损耗配合业务容器"
>

- **整体布局**：画一个大圆角蓝框代表一个 **`Pod`（IP: `10.244.1.15`）**，顶部嵌一个金色底座小条 **`Pause 基础设施容器（<1MB，永远先启动、永不轻易崩溃）`**，下方并排画 3 个容器：`业务主容器 App (:8080)`、`Sidecar: Envoy 代理 (:15001)`、`Sidecar: Fluent Bit 日志收集`，底部横铺一块绿色共享硬盘 **`共享 Volume (emptyDir / PVC)`**，左侧挂一个虚线前置阶段 `Init Container（启动前先跑完并退出）`。
- **核心元素与标注**：
  - **金色 `Pause` 容器向外广播标签**：标注全体 Pod 内容器**共享**：① **`NET Namespace`**（同 IP `10.244.1.15`、同端口表——**所以两个容器不能同时绑 `8080` 端口！**、互访直接走 **`localhost`**）；② **`IPC Namespace`**（可共享内存信号量）；③ **`UTS Namespace`**（同 hostname）；④ **存储卷（Volumes）**。
  - **各自依然保持独立隔离的部分**（灰字提醒）：**`PID Namespace`**（默认独立，可按需开 `shareProcessNamespace`）、**`MNT Namespace`**（各自镜像根目录互不干扰）、**`Cgroups` 资源限额**（每个容器单独设 `requests/limits`！）。
- **关键流向与高亮**：用绿色双向弧线连接 `App` 与 `Envoy` 标注 `localhost` 极速回环通信（零跨机网卡开销）；用橙色虚线标注「若 `App` 崩了重启，`Pause` 仍在，Pod IP 和 Sidecar 连接不丢失！」。

</DiagramSlot>

顺手认识 Pod 里另外两位非常有用的“特勤队友”：
- **`Init Container`（初始化容器）**：在业务主容器启动之前**按严格顺序依次运行，且必须全部成功退出（`Exit 0`）** 才会启动主容器！典型用途：等待上游数据库 DNS 就绪、下载配置文件/模型权重、执行目录权限修正。
- **原生 `Sidecar Container`（K8s 1.28+ Beta / 1.29+ 默认开启 / 1.33 GA）**：以前普通 Sidecar 和主容器同时启动常遇到竞态（主容器抢先发请求时 Envoy 还没起好！），而且跑批 `Job` 的主容器干完活退出了，日志 Sidecar 却死赖着不退出导致整个 Job 永远卡住！现代 K8s 正式支持在 `initContainers` 里加 **`restartPolicy: Always`** 定义**原生 Sidecar**——它保证**先于主容器启动就绪、晚于主容器最后优雅退出！** 面试说出这一点绝对是生产实战加分项！

## 2. 核心工作负载演进：为什么没人直接创建“裸 Pod”？

把一个光秃秃的 `Pod` YAML 直接丢给 K8s（俗称“裸 Pod”），只要它所在的宿主机断电了——**它就永远死了，没有任何控制器会替它重建！**

因此生产中 **99.9% 的 Pod 都是由上层“控制器（Workload Controller）”代为托管生死的**。按照业务特性不同，K8s 演进出了 **4 大主力工作负载家族**（经典的云计算比喻：**“牛群 Cattle vs 宠物 Pets”**——无状态像牧场里的牛，死了一头随手补一头没人在乎编号；有状态像家里的宠物狗，每只都有固定名字、专属饭盆和独一无二的记忆！）：

### 2.1 无状态王者：`Deployment` → `ReplicaSet` → `Pod`（三级套娃）

无状态 Web 服务（Spring Boot / Go API / Nginx / 前端静态页）的特点是：**每个副本长得一模一样，随便杀掉一个、随便换台机新建一个，用户体验零差异！**

新手第一次看 `kubectl get all` 总是一脸问号：“我明明只写了一个 `Deployment`，怎么凭空多出一个叫 `ReplicaSet` 的东西，Pod 名字还带了一长串乱码（如 `order-api-7d9f8b6c4-x2k9p`）？”

**答案是：为了丝滑地做“滚动更新（Rolling Update）”和“一秒回滚（Rollback）”！**

- **`ReplicaSet`（副本集）**：它是个老实巴交的计数工，**只负责盯紧“某一个固定版本模板”的 Pod 数量永远等于 `N`**（死了补一个，多了杀一个）。它根本不懂什么叫“版本升级”。
- **`Deployment`（部署管理器）**：它站在 `ReplicaSet` 上面一层！当你把镜像从 `v1` 改成 `v2` 时，`Deployment` **不会**粗暴地把老 `ReplicaSet` 全杀掉，而是新建一个 **`ReplicaSet-v2`**：
  1. 先让 `RS-v2` 从 `0 → 1` 起一个新版 Pod，等它 **`ReadinessProbe` 就绪探针全绿**；
  2. 再让 `RS-v1` 从 `3 → 2` 温柔杀掉一个老版 Pod；
  3. 如此“进一退一”（由 `maxSurge` 和 `maxUnavailable` 精确控制步长！），直到 `RS-v2` 满员 `3`、`RS-v1` 归零 `0`；
  4. **妙处在于**：`Deployment` 会把归零的 `RS-v1` **悄悄留着当历史存档**（默认保留 `revisionHistoryLimit: 10` 个）！哪天半夜发现 `v2` 有线上 Bug，一条 **`kubectl rollout undo`**，直接把 `RS-v1` 拉回 `3`、`RS-v2` 压回 `0`，**3 秒无痛回滚！**

<DiagramSlot
  id="cn-k8s-wl-02-workload-hierarchy"
  title="Deployment → ReplicaSet → Pod 三级套娃与零中断滚动更新过程"
  type="状态演进层级图"
  goal="彻底看清为何无状态部署多了一层 ReplicaSet，以及 maxSurge / maxUnavailable 与 rollout undo 的底层真相"
>

- **整体布局**：从左到右画出滚动更新的 3 个时间快照：`t0（纯 v1）` → `t1（灰绿交替中）` → `t2（纯 v2，v1 留底归档）`。每个快照内部按「`Deployment` → `ReplicaSet` → `Pod`」自上而下连线。
- **核心元素与标注**：
  - **`t0`**：`Deployment (replicas: 3)` → 蓝色 `RS-v1 (replicas: 3)` → 3 个蓝色 `v1 Pod`。
  - **`t1`（标 `maxSurge: 1, maxUnavailable: 0`）**：`Deployment` 同时管两个 `ReplicaSet`！蓝色 `RS-v1 (3→2)` 与绿色新建 **`RS-v2 (0→1)`** 并存（总共有 4 个 Pod 短暂在线，**老服务一点容量都没少！**），绿色箭头标注「等新 `v2 Pod` 通过 `Readiness` 探针才杀老 `v1 Pod`！」。
  - **`t2`**：绿色 `RS-v2 (replicas: 3)` 全部上线接流；蓝色 `RS-v1 (replicas: 0)` **变成虚线保留在历史记录中**。
- **关键流向与高亮**：从 `t2` 的 `RS-v1 (0)` 画一条醒目弯箭头回指向 `t0`，标注 **`kubectl rollout undo：瞬间把 RS-v1 调回 3，秒级回滚！`**。

</DiagramSlot>

### 2.2 有状态重器：`StatefulSet` —— 如何安顿 MySQL / Kafka / Redis 集群？

现在尝试用 `Deployment` 去跑一个 **3 节点 MySQL 主从（或 Kafka / Raft / etcd 集群）**，三秒钟就能原地爆炸：
1. **名字和 IP 天天乱变**：Pod 挂了重建，名字从 `mysql-7d9f-a1b2` 变成 `mysql-7d9f-z9k8`，IP 也换了——从库配的“同步主库地址”当场断联！
2. **共享同一块磁盘直接踩烂数据**：`Deployment` 下所有副本共享同一个 PVC 模板，3 个 MySQL 进程同时往同一块盘里写表空间，数据文件一秒钟毁坏！
3. **并发乱序启停**：Raft / 主从集群要求 **`node-0`（主）必须先健康起来，`node-1`、`node-2`（从）才能依次加入**；升级/缩容也要反着来（先停 `node-2` 再停 `node-1`）。`Deployment` 一拥而上全拉起，初始化直接死锁！

为了驯服这些有状态的“宠物”，K8s 专门设计了 **`StatefulSet`**，配齐 **三件镇山法宝**：
1. **稳定的网络标识（Sticky Network Identity）**：
   - Pod 名字**不再是随机乱码**，而是严格从 `0` 开始递增的固定编号：**`mysql-0`、`mysql-1`、`mysql-2`**！即使 `mysql-1` 所在的物理机爆炸，新补建的 Pod 依然死死叫 **`mysql-1`**！
   - 配合一个 **`Headless Service`（无头服务，即 `clusterIP: None`——不分配虚拟 VIP，直接返回每个 Pod 的真实 A 记录）**，每个 Pod 自动获得**永恒不变的专属域名**：
     `mysql-0.mysql-headless.prod.svc.cluster.local`
     哪怕 Pod 飘到了另一台宿主机、IP 变了，CoreDNS 也会立刻刷新这个固定域名的解析记录！
2. **独立且永不随 Pod 销毁的专属存储（`volumeClaimTemplates`）**：
   - 不是共抢一块盘，而是模板自动为每个编号生出一块**一一绑定**的专属云盘 / **`PVC`**（PersistentVolumeClaim，即“持久卷申请单”——Pod 向集群申请并锁定一块独立持久化云盘的凭据）：`data-mysql-0`、`data-mysql-1`、`data-mysql-2`！
   - `mysql-1` 宕机重建甚至缩容再扩容回 `2` 时，**K8s 依然会精准把原本那块 `data-mysql-1` 重新挂回给新的 `mysql-1`！**（并且缩容/删除 `StatefulSet` 时默认**绝不自动删除 PVC**，防止手滑误删整库数据！）
3. **严格有序的部署、扩容与逆序缩容**：
   - 创建：`0` 完全 `Running & Ready` → 才建 `1` → `1` 就绪 → 才建 `2`；
   - 缩容/更新：反过来从最大编号 `2 → 1 → 0` 依次进行，最大限度保护主节点最后退场（若需要并发提速，如 Cassandra 等去中心化集群，也可显式设置 `podManagementPolicy: Parallel`）。

<DiagramSlot
  id="cn-k8s-wl-03-deployment-vs-statefulset"
  title="Deployment（牛群/无状态）vs StatefulSet（宠物/有状态）三件法宝全景对比"
  type="左右对比架构图"
  goal="一口气打通无状态与有状态的本质分界，彻底记住 StatefulSet 为何必须绑定 Headless Service + volumeClaimTemplates"
>

- **整体布局**：左栏蓝色标题「`Deployment`（无状态 · 牛群）」，右栏橙色标题「`StatefulSet`（有状态 · 宠物）」。
- **核心元素与标注**：
  - **左栏**：顶部画普通 `Service (ClusterIP: 10.96.1.8)` 做负载均衡，下面连 3 个随机后缀 Pod：`web-7d9f-a1`、`web-7d9f-c4`、`web-7d9f-x9`（标注：并发乱序启停、死后重建名字全变、**无专属磁盘或共享只读资源**）。
  - **右栏**：顶部画 **`Headless Service (clusterIP: None)`**（标注：无 VIP，DNS 直接返回各 Pod 固定域名！），下面并排画 3 个编号有序的 Pod：**`mysql-0`**、**`mysql-1`**、**`mysql-2`**，每个 Pod 下面各自用锁扣垂直死绑一块专属黄色磁盘：**`PVC: data-mysql-0`**、**`PVC: data-mysql-1`**、**`PVC: data-mysql-2`**；Pod 之间画有序箭头 **`启动: 0 → 1 → 2` / `缩容: 2 → 1 → 0`**；每个 Pod 上方标固定 DNS：`mysql-0.mysql-hl.default.svc.cluster.local`。
- **关键流向与高亮**：把右栏 `mysql-1` 画一条虚线移到新节点并标绿字「**节点宕机重调度：IP 变了，但名字、DNS 域名与原盘 `data-mysql-1` 精准找回重绑！**」。

</DiagramSlot>

### 2.3 `DaemonSet` 与 `Job` / `CronJob`：节点保镖与批处理短工

剩下两类高频控制器非常好懂，各自精准填补了场景拼图：
- **`DaemonSet`（节点守护集）**：不管集群以后加到 50 台还是 5,000 台机器，**强制在每一台（符合污点/标签的）工作节点上不多不少只驻扎 1 个副本！** 新机器刚加入集群，它自动悄悄落上去；机器移出集群，它自动回收。
  - 典型主角：**日志采集 Agent（Fluent Bit / Filebeat）**、**节点监控（Prometheus `node_exporter`）**、**网络插件（Calico / Cilium / `kube-proxy`）**、**分布式存储节点代理（Ceph / Longhorn）**。
- **`Job`（一次性批处理）**：刚才三个都是“永远不能停的常驻服务”；而 **`Job`** 专为“干完活就体面 `Completed (Exit 0)` 退场”的任务而生（如数据库迁移脚本、离线对账、批量图片转码、AI 模型微调训练），支持并发度 `parallelism`、重试上限 `backoffLimit` 与 `ttlSecondsAfterFinished` 自动清尸！
- **`CronJob`（定时批处理）**：就是分布式高可用版的 Linux `crontab`——按 Cron 表达式（如 `0 2 * * *` 每天凌晨 2 点）自动派生 `Job` 对象（注意防重入：`concurrencyPolicy: Forbid` 防止上一个任务还没跑完，下一个又叠上去把库打爆！）。

<DiagramSlot
  id="cn-k8s-wl-04-daemonset-job"
  title="DaemonSet（每节点必驻 1 副本）与 Job / CronJob（干完即退）拓扑对比"
  type="左右场景拓扑图"
  goal="帮新手一次补齐 K8s 四大工作负载的最后两块拼图，知道不同业务类型该挑哪个控制器"
>

- **整体布局**：左栏画 3 台 Worker Node（外加虚线框「刚扩容加入的 Node 4」），演示 `DaemonSet` 自动补位；右栏画一条时间轴演示 `CronJob` 定时生出 `Job` 再拉起临时 Pod 干完退场。
- **核心元素与标注**：
  - **左栏（`DaemonSet`）**：每台节点上都画一个绿色业务盾牌 **`fluent-bit / node_exporter`**（与普通多个随机业务 Pod 并列），`Node 4` 一接入立刻画出自动调度箭头 **`自动补上第 4 个副本（1 节点 = 1 副本）`**。
  - **右栏（`Job / CronJob`）**：左侧时钟图标 `CronJob ("0 2 * * *")` → 按点放出 `Job #1`、`Job #2` → 各自拉起临时执行 `Pod`（标记状态演变：`Pending → Running → Completed (Exit 0)`）→ 旁注黄色告警标签 **`concurrencyPolicy: Forbid` 防并发重叠 + `ttlSecondsAfterFinished` 自动垃圾回收！**。
- **关键流向与高亮**：顶部放一行极简四选一速查标签：`无状态常驻→Deployment｜有状态存储/选主→StatefulSet｜每机必装→DaemonSet｜跑完退出→Job/CronJob`。

</DiagramSlot>

四大工作负载决策总表（面试一分钟口答模板）：

| 工作负载 | 是否常驻 | 副本标识 & 存储 | 启停顺序 | 典型生产场景 |
| --- | --- | --- | --- | --- |
| **`Deployment`** | 是 | 随机哈希后缀；无专属持久化状态 | 并发 / 滚动比例（`maxSurge`） | 后端 API 微服务、BFF、Web 前端、无状态 Worker |
| **`StatefulSet`** | 是 | 固定序号 `0,1,2...` + Headless 域名 + 专属独立 PVC | 严格 `0→1→2` / 逆序 `2→1→0` | 数据库主从、Kafka、Redis 集群、ZK、etcd、ES 节点 |
| **`DaemonSet`** | 是 | 每符合条件的 Node 恰好 1 个 | 随节点增减自动同步 | 日志收集、节点监控、CNI 网络插件、GPU 驱动插件 |
| **`Job` / `CronJob`** | **否（完成即退）** | 一次性任务 / 周期任务 | 支持并行与重试退避 | 数据迁移、报表导出、对账脚本、AI 训练作业 |

## 3. 配置与机密管理：`ConfigMap` 与 `Secret`（戳穿最大安全谎言！）

容器镜像追求“**一次构建，到处运行（Build once, run anywhere）**”——开发、测试、预发、生产跑的必须是**同一个镜像**！绝不能把测试环境的数据库连接串和生产密钥写死在镜像里。于是 K8s 把配置彻底剥离出来：
- **`ConfigMap`**：存非敏感配置（端口、开关、Nginx 配置、`application.yaml`、功能灰度白名单）。
- **`Secret`**：存敏感凭据（数据库密码、TLS 私钥证书、JWT 签名密钥、镜像拉取凭据 `imagePullSecrets`）。

### 3.1 注入方式大坑：环境变量不会热更新，`subPath` 挂载也不会！

把 `ConfigMap` / `Secret` 塞进 Pod 有两种姿势，它们的行为天差地别：

1. **注入为环境变量（`env` / `envFrom`）**：**绝对不支持热更新！** 环境变量是在进程 `fork/exec` 启动那一纳秒被冻结进进程内存表的；之后就算你改了 ConfigMap，老 Pod 里的变量纹丝不动，**必须滚动重启 Pod**（如借助 `Reloader` 自动触发重启）。
2. **挂载为文件卷（`volumeMounts`）**：**支持后台自动热更新（约 1 分钟延迟）！** K8s 的 `kubelet` 会定时同步变更，底层用了一个极其巧妙的 **`symlink`（符号链接）原子切换**（`..data -> ..2026_12_25_xxx`），防止你的程序读到写了一半的残缺配置文件！
   - **超级暗坑（`subPath` 破坏热更新）**：很多新手只想把 ConfigMap 里的单个文件挂到 `/etc/nginx/nginx.conf`（不想覆盖掉 `/etc/nginx/` 里其他自带文件），于是顺手写了 **`subPath: nginx.conf`**。**一旦用了 `subPath`，内核挂载的是老 inode 而不是父目录的符号链接，热更新瞬间彻底失效！** 以后改配置必得重启 Pod！

<DiagramSlot
  id="cn-k8s-wl-05-config-secret-hotreload"
  title="ConfigMap / Secret 注入与热更新真相：环境变量 vs Volume 软链原子切换 vs subPath 坑"
  type="三栏挂载机制对比图"
  goal="彻底看懂 kubelet 为什么靠双层软链做无损原子热更新，以及为什么加了 subPath 就再也不更新了"
>

- **整体布局**：左中右三栏并列，顶部统一标注事件：`运维执行 kubectl edit configmap 更新超时时间 3s → 5s`。
- **核心元素与标注**：
  - **左栏（`env / envFrom` 环境变量）**：画进程启动瞬间快照 `TIMEOUT=3s` 锁进冰块图标里，红叉标注 **`永不热更新！必须滚动重启 Pod`**。
  - **中栏（目录级 `volumeMount`）**：画 `/etc/app/` 目录内部结构——`app.yaml -> ..data/app.yaml`，而 `..data` 是指向真实快照目录 `..2026_12_25_old` 的软链！演示 `kubelet` 先建好 `..2026_12_25_new`，再把 **`..data` 软链一键原子切过去**（绿勾标注 **`约 1 分钟内自动生效，无半写脏读！`**；灰字提醒：`应用自身也得监听文件变化或 reload 才行`）。
  - **右栏（单文件 `subPath: app.yaml`）**：画挂钩直接死死钉在旧文件 inode 上，绕过了 `..data` 符号链接，红叉标注 **`热更新彻底失效！改完不会同步，必须重启 Pod`**。
- **关键流向与高亮**：用醒目黄色提示带在底部写一句实战铁律：「**虽然挂载卷能热更新，但生产上更推荐“配置变更即触发滚动发版（Immutable Config）”——每次把 config hash 写进 Pod annotation，防灰度不一致！**」。

</DiagramSlot>

### 3.2 面试必考安全炸弹：`Secret` 真的“加密”了吗？

> **绝对没有！！** 这是新手甚至很多社招最爱踩的致命误区！

打开任意一份 K8s `Secret` YAML，你会看到密码长得像 `ZGIgcGFzc3dvcmQ=`。**那根本不是加密（Encryption），只是人人都能一秒解码的 `Base64` 编码（Encoding）！** 随便在终端敲一句 `echo 'ZGIgcGFzc3dvcmQ=' | base64 -d`，你的数据库密码明文当场裸奔！而且**默认情况下，它就这么以接近明文的 Protobuf/JSON 直接躺在大脑 `etcd` 的硬盘文件里**！

所以生产环境管理 `Secret` 必须筑起 **3 道真实防线**（对照 [05 现代 Web 安全与实用密码学](/01-cs-fundamentals/10-web-security-and-crypto) 中的信封加密思想）：
1. **启用 `etcd` 静止加密（EncryptionConfiguration + KMS v2）**：让 `kube-apiserver` 在把 `Secret` 写进 `etcd` 前，先用云厂商 KMS（AWS KMS / 阿里云 KMS / Vault）托管的主密钥做 **信封加密（AES-GCM / AES-CBC）**，哪怕黑客拖走整个 `etcd` 备份文件也解不开！
2. **严格的 RBAC 最小权限 + 审计**：普通开发者绝对不给 `get/list secrets` 权限（注意：只要有权限给某个命名空间 `create pod`，就能把该命名空间任意 Secret 挂进新 Pod 里读走，所以 RBAC 要连着管！）。
3. **永远别把明文 `Secret` 提交进 Git 仓库！**：现代大厂 GitOps 标配是 **`External Secrets Operator`（ESO）** 或 **`Secrets Store CSI Driver`**——真正的密码只躺在 **AWS Secrets Manager / HashiCorp Vault / 阿里云 KMS** 里，Git 里只存“去哪拉哪个密钥”的引用占位符，由 Operator 运行时动态安全拉取并注入！

<DiagramSlot
  id="cn-k8s-wl-06-secret-not-encrypted"
  title="Secret 安全真相与生产三道防线：默认 Base64 裸奔 vs KMS 信封加密与 External Secrets"
  type="红绿安全链路对比图"
  goal="一秒粉碎“K8s Secret 是加密的”危险谣言，建立生产级零明文 Git + 静止加密标准心智"
>

- **整体布局**：上下两层横向流程。上层红框「危险默认态（裸奔！）」，下层绿框「现代大厂生产标准态」。
- **核心元素与标注**：
  - **上层（危险默认）**：`Git 仓库 (Base64 密码)` → `kube-apiserver` → **`etcd 硬盘（明文落盘！）`**；旁边画放大镜图标 `base64 -d` 一秒还原出 `"P@ssw0rd123"`，标红字 **`Base64 ≠ 加密！拖走 etcd 快照或误推 Git 全站沦陷`**。
  - **下层（生产标准）**：左侧画保险库 **`Vault / AWS Secrets Manager`**（唯一真相源）→ 绿色 **`External Secrets Operator (ESO)`** 自动同步 → `kube-apiserver`（配 **`EncryptionConfiguration + KMS v2` 信封加密**）→ **`etcd 硬盘（仅存 AES-GCM 密文）`** → 严格 RBAC 保护下挂载给目标 Pod（内存 tmpfs 卷！）。
- **关键流向与高亮**：把上层 `Base64` 箭头画成鲜红警示色；把下层 `Git 仓库` 标上绿牌「Git 里只存引用路径（`ExternalSecret`），零密钥落盘代码库！」。

</DiagramSlot>

## 4. 生产环境高频踩坑与排障实战

### 踩坑 1：一个 Pod 里顺手塞进 `Nginx + Java API + MySQL + Redis` 四个进程
- **现象**：新手把 K8s Pod 当成了“小虚拟机”，把整个技术栈全塞进一个 Pod——结果想给 API 扩容 5 份，顺手把 MySQL 也复制了 5 份直接数据撕裂！而且 Redis 内存打满把 Java 一起拖进同一个节点 OOM 泥潭。
- **铁律**：**“一个 Pod 只干一件独立的事”**。只有**生命周期完全绑定、缺一不可、需要共享 `localhost` 或本地共享卷**的辅助进程（如 Envoy Sidecar、日志收集器、本地指标转换器），才配和主容器同住一个 Pod！其余全部拆成独立的工作负载。

### 踩坑 2：误把有状态数据库（或本地缓存）塞进 `Deployment`，还配了 `replicas: 3`
- **后果**：数据损坏、主从拓扑崩溃、Pod 重建后数据直接蒸发。哪怕是单副本 MySQL 测试环境，也务必用 **`StatefulSet` + 独立 PVC**（甚至生产核心数据库优先考虑云托管 RDS/Aurora 或专用 Operator 如 CloudNativePG、TiDB Operator！）。

### 踩坑 3：`Deployment` 滚动更新时新版本起不来，发布直接卡住
- **排查**：看 `kubectl rollout status` 卡在 `Waiting for rollout to finish`，立刻 `kubectl get pods` 找到新创建且一直 `0/1 Running` 或 `CrashLoopBackOff` 的新 Pod，`describe` + `logs --previous` 排查（因为 `maxUnavailable` 默认或设为 0 时，老版本不会退出，**线上业务依然完好无损**，排查完修正镜像或 `rollout undo` 即可！）。

### 踩坑 4：`Secret` / `ConfigMap` 超大（塞进了几 MB 的 TLS 大链或模型词典/静态资源）
- **根因**：`etcd` 单对象默认大小上限约为 **1.5MB**（API 请求限制与 `etcd` `--max-request-bytes` 约束），塞进超大文件直接报 `Request entity too large` 甚至拖慢整个控制面 `List-Watch`！
- **防坑铁律**：超过几百 KB 的静态资源、机器学习权重或词典，放对象存储（S3/OSS）由 `Init Container` 拉取，或打进只读镜像/挂共享对象存储卷，绝别塞进 `ConfigMap`。

## 5. 选型权衡（Trade-off）与生产实战视角

**终极灵魂拷问：既然 `StatefulSet` 这么强，大厂生产环境的核心数据库（MySQL / PostgreSQL / Redis）都直接跑在 K8s 的 `StatefulSet` 里吗？**

这是极能体现 **架构进阶工程判断力** 的回答：**“能跑，但绝不等于无脑都自己用裸 `StatefulSet` 跑！”**
- **原生 `StatefulSet` 的边界**：它只帮你管住了“固定名字、固定域名、专属磁盘和顺序启停”，**它完全不懂数据库的主从自动故障转移（Failover）、脑裂保护、在线备份恢复、`PITR`（Point-in-Time Recovery，按任意历史时间戳精确回滚数据库状态）、主从复制延迟监控、无锁大表 DDL！**
- **工业界真实分层演进**：
  1. **中小型团队 / 核心交易主库**：**优先云托管数据库（RDS / Aurora / Cloud SQL）**——省下通宵修主从切换的命，把算力服务跑 K8s、数据层交托管，是最稳妥的 ROI 选择；
  2. **超大规模企业 / 混合云私有化必须 DB-on-K8s**：绝不用裸 `StatefulSet`！必须引入 **`Operator` 模式**（即 **`CRD` 自定义资源定义**——CustomResourceDefinition，用来教会 K8s 认识像 `PostgresCluster` 这样本来不内置的新资源类型——**再搭配一个持续监听它们的自定义调谐控制器**，把资深 DBA 的运维脑子写进 Go 代码里！例如 PostgreSQL 的 **CloudNativePG**、MySQL 的 **Vitess / MOCO**、Kafka 的 **Strimzi**、ES 的 **ECK**），让控制器真正懂“谁是 Leader、谁落后了多少字节、怎么安全升主切流”！

## 6. 常见追问

**第 1 问（Lv1 校招）：“K8s 里为什么不直接调度 Docker 容器，非要多包一层 Pod？”**
> **参考作答脉络**：因为真实业务经常有“主进程 + 紧密伴生辅助进程”的需求（如 Envoy 代理、日志采集 Sidecar），要求它们必须落在同一台机、共用一个 IP 和 `localhost` 互通、共享本地文件卷且同生共死。K8s 发明 Pod 的底层锚点是一个不到 1MB 的 **`Pause` 基础设施容器**——它先起起来并死死持有 Pod 的 `NET/IPC/UTS` 命名空间，后续业务容器和 Sidecar 全部加入 `Pause` 的命名空间。这样即使业务容器崩了重启，IP 和 Sidecar 连接上下文依然稳固不丢。

**第 2 问（Lv1~Lv2）：“说说 `Deployment`、`StatefulSet`、`DaemonSet`、`Job` 各自适用什么场景？为什么 `Deployment` 下面还隔着一层 `ReplicaSet`？”**
> **参考作答脉络**：按“无状态常驻 / 有状态常驻 / 每节点必驻 / 一次性批处理”四象限拆解。`Deployment` 不直接管 Pod 而套一层 `ReplicaSet`，是为了把“维持某固定版本副本数（RS）”和“版本滚动演进（Deployment）”解耦：发新版时新建 `RS-v2` 渐进放量、`RS-v1` 缩容至 0 后作为历史快照保留，出错时 `rollout undo` 一秒切回旧 RS！

**第 3 问（Lv2 社招）：“`StatefulSet` 到底靠哪三个核心机制支撑起 Kafka / MySQL 这类有状态应用？”**
> **参考作答脉络**：三件法宝缺一不可：① **稳定网络标识**（固定编号 `0,1,2...` + **`Headless Service`（`clusterIP: None`）** 提供永恒不变的专属域名 `pod-0.svc.ns.svc.cluster.local`）；② **独立专属存储**（`volumeClaimTemplates` 为每个序号自动生成绑定专属 PVC，节点宕机重调度依然精确重绑原盘，缩容默认不删盘防误删）；③ **严格有序启停**（`0→1→2` 顺序启动，`2→1→0` 逆序缩容更新）。顺带点出进阶：生产核心数据库光靠裸 `StatefulSet` 不够，通常优先云托管 RDS 或上 **Operator（CRD + 专用控制器）** 补齐选主切换与备份能力。

**第 4 问（Lv2~Lv3）：“`ConfigMap` 修改后 Pod 里会自动生效吗？如果用了 `subPath` 呢？”**
> **参考作答脉络**：看注入方式。注入为**环境变量**绝不热更新，必须重启 Pod；以**目录级 Volume 挂载**会自动热更新（`kubelet` 通过 `..data` 符号链接原子切换新快照目录，防应用读到半写文件，前提是应用本身监听重读）；但一旦用了 **`subPath`** 挂载单个文件，内核挂的是旧文件 inode 而不是软链目录，**热更新彻底失效！** 另外生产实践中为防止不同批次 Pod 配置版本不一致，往往更推荐将配置 Hash 写进 Pod 注解触发受控滚动更新。

**第 5 问（Lv3 资深架构）：“K8s 的 `Secret` 把密码存成那样是不是就绝对安全了？生产上你们怎么做 Secret 全链路治理？”**
> **参考作答脉络**：立刻纠正误区——**`Secret` 默认只是 Base64 编码，绝非加密！** 且默认明文落在 `etcd` 里，任何人拿到快照或 RBAC 权限一秒解码。生产三道防线：① 给 `kube-apiserver` 配 **`EncryptionConfiguration` 结合 KMS v2** 开启 `etcd` 静止信封加密；② 收紧 RBAC 权限（不仅限 `get secrets`，还要防有人借 `create pod` 偷挂 Secret）；③ Git 仓绝不存任何明文/Base64 凭据，接入 **External Secrets Operator（ESO）** 或 **Secrets Store CSI Driver** 对接 Vault / 云 KMS 动态拉取注入。
