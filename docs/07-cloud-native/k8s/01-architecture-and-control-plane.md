---
title: 为什么现代大厂都在用 K8s？控制面与工作节点全景架构深度图解
description: 从 1000 台机器上手动管容器的崩溃现场出发，彻底讲透 Kubernetes 的声明式终态与调谐循环哲学、控制面与工作节点 7 大核心组件协作机制、弃用 Dockershim 的真相，以及一条 kubectl apply 背后的 8 步完整时序追踪。
---

# 为什么现代大厂都在用 K8s？控制面与工作节点全景架构深度图解

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [01 容器根本不是轻量虚拟机](/07-cloud-native/docker/01-container-internals) 与 [02 生产级 Dockerfile、网络与持久化](/07-cloud-native/docker/02-dockerfile-network-volume)
> **核心内容**：
> - 明明有了 Docker（甚至 `docker-compose`），为什么全世界的互联网大厂还是非要上复杂度极高的 Kubernetes（K8s）？
> - **声明式终态（Desired State）+ 调谐循环（Reconciliation Loop）** 到底有多巧妙？为什么它比写一堆运维 Shell 脚本强出好几个维度？
> - 控制面四大金刚（`kube-apiserver` / `etcd` / `kube-scheduler` / `kube-controller-manager`）和工作节点三大件（`kubelet` / `kube-proxy` / `containerd`）怎么严丝合缝协作？**K8s 为什么要狠心弃用 Dockershim？**
> - 你敲下 `kubectl apply -f deploy.yaml` 后，整整 **8 步底层时序** 究竟经历了哪几次认证、写入、Watch 推送与容器拉起？

## 0. 有了 Docker 之后，大厂在 1000 台机器上撞见了什么地狱？

学完前两篇，你兴奋地把公司 5 个微服务全打包成 Docker 镜像，用 `docker compose up -d` 在一台测试机上跑得飞起。你心想：“这不就够了吗？要 K8s 干嘛？”

半年后公司爆火，业务从 1 台服务器飙到 **1,000 台机器、500 个微服务、20,000 个容器**。周五晚上 10 点，灾难接连上演：

1. **机器突然断电重启**：23 号物理机硬盘坏了，上面跑着 18 个订单服务容器瞬间全灭。谁能 3 秒内发现、并自动把这 18 个容器挪到另一台空闲的机器上重新拉起？
2. **晚上发新版不敢停服**：你要把订单服务从 `v1.0` 升级到 `v2.0`，200 个副本怎么做到每次只替换 20 个、先验证健康再杀老的、发现报错瞬间一键回滚？
3. **大促流量暴涨 10 倍**：晚 8 点直播间开卖，CPU 飙到 95%。谁能自动把订单服务从 20 个副本扩到 200 个，等凌晨 2 点没人买了再自动缩回 20 个省钱？
4. **调度与资源拼图**：2000 个容器，有的要 GPU、有的吃内存、有的要求“绝对不能和同服务的另一个副本挤在同一个机房电源下（防单点全灭）”，靠人眼填 Excel 分配机器？
5. **服务发现与动态 IP**：容器死了重建 IP 就变了，200 个副本天天增减，调用方怎么永远只访问一个稳定的域名/虚拟 VIP？

`docker compose` 只管**单台机器**！一旦跨出单机迈向集群，你就急需一位不知疲倦、24 小时值班的 **“超级分布式包工头（容器编排系统）”**。这就是 **Kubernetes（希腊语“舵手”，简称 `K8s`，因为 `K` 和 `s` 之间正好隔着 8 个字母）**——今天整个云原生时代的“分布式操作系统内核”。

一句话记住核心心法：**Docker 管的是“怎么把一个程序安全装进集装箱”，Kubernetes 管的是“一艘装满几万个集装箱的远洋巨轮——箱子掉海里谁补、航线拥堵谁分流、货轮满载怎么自动加舱”。**

## 1. 第一步直觉方案与哲学跃迁：从“命令式脚本”到“声明式调谐循环”

在 K8s 之前，工程师遇到集群管理的第一直觉是：**写自动化运维脚本（命令式 Imperative）！** 比如用 Ansible / Python 写一条流水线：“SSH 登录机器 1~20 → 停止 `order:v1` → 删除旧容器 → 启动 `order:v2` → 如果机器 15 挂了发钉钉喊我起床修……”

命令式脚本在风平浪静时很管用，**但在分布式世界里极其脆弱**，因为网络随时抖动、脚本随时执行到一半崩溃！
- 机器 1~11 升到了 `v2`，机器 12 网络超时脚本报错退出——现在线上处于“半死不活”的中间态，你敢不敢重跑一遍脚本？重跑会不会把刚启好的容器又杀掉？
- 凌晨 3 点机器 7 死机了，脚本早就在 6 小时前跑完下班了，**没人负责把集群拉回正常状态！**

K8s 换了一个来自自动控制理论的降维打击哲学——**声明式终态（Declarative Desired State）+ 调谐循环（Reconciliation Loop / 控制器模式）**。

生活类比一秒秒懂——**家用空调恒温器**：
- **命令式脚本**就像你在遥控器上喊：“把压缩机打开转 15 分钟然后关掉！”（如果中途有人开了窗户热风吹进来，房间 32℃ 空调也不管你）。
- **声明式调谐循环**就像你只把目标温度设成 **`24℃`**（终态 `Desired State`）。空调内部的温控传感器永远在做同一个死循环：
  1. **观察（Observe）**：现在屋里到底几度（当前状态 `Current State`）？
  2. **对比（Diff）**：`28℃ != 24℃`，差了 `4℃`！
  3. **纠偏（Act）**：启动压缩机制冷！10 分钟后有人开了窗又变 `26℃`，循环自动再次启动制冷；如果太冷变成 `21℃`，自动切到制热或停机。

这就是 K8s 里**无处不在的 `Controller`（控制器）灵魂公式**：

```text
for {
    desired := 获取用户写在 YAML 里的“期望终态”（如：订单服务必须有 3 个副本）
    current := 观察集群里此刻真实的“实际状态”（如：机器 A 挂了，只剩 2 个副本在跑）
    if current != desired {
        执行纠偏动作（如：向 apiserver 申请新建 1 个副本！）
    }
}
```

**只要这个目标状态还保存在 `etcd` 里，无论半路断网、重启、哪台宿主机起火炸成灰，K8s 永远执着地、幂等地、永不疲倦地把现实拉向你的期望终态！** 这就是所谓的 **自愈（Self-Healing）**。

<DiagramSlot
  id="cn-k8s-arch-01-imperative-vs-declarative"
  title="命令式脚本 vs 声明式终态与调谐循环（恒温器隐喻）"
  type="左右控制流对比图"
  goal="彻底打通 K8s 最核心的设计哲学——为什么 K8s 敢宣称拥有“自愈能力”，且不怕网络抖动与控制器重启"
>

- **整体布局**：左栏红题「命令式脚本（一次性动作，走完即忘）」，右栏绿题「K8s 声明式调谐循环（目标驱动，永恒自愈）」。
- **核心元素与标注**：
  - **左栏（命令式）**：自上而下线性箭头：① `SSH 停旧容器` → ② `起 3 个新容器` → ③ 红色闪电 `第 2 台机网络超时 / 节点宕机！` → ④ 脚本卡在半死中间态退出，标红字 **`重跑可能出错 + 没人负责半夜补副本！`**。
  - **右栏（声明式）**：顶部放一张 YAML 目标牌 **`Desired State: replicas = 3`**（旁注小图标：空调设定 `24℃`），下方画一个永不停歇的**圆形三步闭环箭头**：① **`Observe` 观察**（现在 `Current State = 2`，因为节点 B 挂了）→ ② **`Diff` 对比**（`2 != 3`，缺 1 个副本！）→ ③ **`Act` 纠偏**（立刻补建 1 个新 Pod 调度到节点 C！）→ 箭头回到 ① 持续监控。
- **关键流向与高亮**：右栏底部用绿底徽章总结：「**幂等 + 最终一致 + 电平触发（Level-Triggered）**：哪怕控制器自己崩溃重启，重新读一眼 etcd 期望值就知道下一秒该补什么！」

</DiagramSlot>

## 2. 现代核心原理深度解剖：K8s 全景架构与 7 大核心组件

把几千台机器组织成一台“超级虚拟大电脑”，Kubernetes 极其工整地把节点切分成两大阵营：
- **Control Plane（控制面 / 大脑）**：只管决策、存储账本、发号施令、调度分配，通常高可用部署 **3 或 5 台** 专职节点（不跑业务 Pod，打上污点隔离）。
- **Worker Nodes（工作节点 / 干活的肌肉）**：成百上千台干活的服务器，专门用来拉镜像、跑你的业务容器、转发网络流量。

<DiagramSlot
  id="cn-k8s-arch-02-cluster-topology"
  title="Kubernetes 集群全景架构：控制面（大脑）与工作节点（肌肉）协作拓扑"
  type="集群架构拓扑图"
  goal="在一张图上建立整个 K8s 世界的全局地图，清楚记住 7 大核心组件各站哪个位置、干哪份活"
>

- **整体布局**：左侧/上方画蓝色大框「**Control Plane 控制面（大脑，生产 3/5 节点 HA）**」，右侧/下方画两个并排绿色大框「**Worker Node 1**」「**Worker Node 2**（生产可扩展至数千台）」。顶部外部画客户端 `kubectl / CI/CD / GitOps`。
- **核心元素与标注**：
  - **Control Plane 内部**：中心放金色六边形枢纽 **`kube-apiserver`**（标：`集群唯一入口与通信枢纽！`）；左侧连数据库圆柱 **`etcd`**（标：`唯一持久化大脑存储，Raft 强一致`）；上方连 **`kube-scheduler`**（标：`挑选最佳落脚节点`）；下方连 **`kube-controller-manager`**（标：`一堆调谐循环大管家：Deployment/Node/ReplicaSet...`）；右下角小框虚线可选 **`cloud-controller-manager`**（对接 AWS/阿里云负载均衡与云盘）。
  - **每个 Worker Node 内部**：画三个常驻组件——① **`kubelet`**（节点包工头，向 apiserver 汇报心跳与拉起本机 Pod）；② **`containerd + runc`**（真正创建容器的底层运行时，实现 CRI 接口）；③ **`kube-proxy`**（维护本机 Service iptables/IPVS 转发规则）；外加 Node 里画两个圆角虚线框 **`Pod`（业务容器）**。
- **关键流向与高亮**：**重点高亮铁律连线！** `etcd` 只连 `kube-apiserver`（绝对没有组件能绕过 apiserver 直连 etcd！）；`scheduler`、`controller-manager`、`kubelet`、`kube-proxy` **全部用双向箭头只连接 `kube-apiserver`！**

</DiagramSlot>

### 2.1 控制面四大金刚（一个都不能少）

#### ① `kube-apiserver` —— 集群唯一的前台接待大厅（也是唯一允许碰 `etcd` 的人！）
它是一个**无状态**的 HTTP/REST（及 Protobuf 选项）网关服务——这意味着你可以水平起 3~5 个副本挂在负载均衡器后面扛并发！
- **铁律**：全集群无论是人类（`kubectl`）、内部大脑组件（`scheduler`/`controller-manager`），还是几千台工作节点上的 `kubelet`/`kube-proxy`，**谁也不允许直接连 `etcd`！必须统一走 `kube-apiserver`！**
- 为什么？因为只有收拢在唯一入口，K8s 才能统一收口**认证、鉴权、准入校验、Schema 格式检查、审计日志、乐观锁并发冲突控制（`resourceVersion`）以及高效的 `List-Watch` 事件广播**！

#### ② `etcd` —— 集群唯一的大脑记忆体（分布式键值大脑）
`etcd` 是一个基于 **Raft 共识算法**（详见后续《板块 06：CAP、Raft 与 etcd》）的强一致高可用分布式 KV 数据库，生产环境通常部署 **3 或 5 个奇数节点**（允许分别容忍 1 台 / 2 台宕机而不丢脑裂）。
- 集群里**所有资源对象**（多少个 Deployment、每个 Pod 被分到哪台机、ConfigMap、Secret、Service IP 全量账本）**全部只存这一处**！控制面其他组件全是无状态的——哪怕 `apiserver` 和 `scheduler` 全挂了重启，从 `etcd` 里读回状态就能无缝恢复。
- **性能生命线**：`etcd` 对磁盘 **`fsync`**（强制把内存写缓冲区同步刷落物理磁盘的持久化系统调用）写入延迟极其敏感（生产必须独享低延迟 **SSD / NVMe**，严禁和业务日志抢盘），且单对象限制约 `1.5MB`、默认存储配额通常 `2GB ~ 8GB`（所以绝不能把大文件塞进 ConfigMap 或疯狂往集群塞海量废对象不清理！）。

#### ③ `List-Watch` 机制 —— 支撑千级节点实时协作的神经网！
几千个组件都盯着 `apiserver` 等指令，难道每毫秒狂发 HTTP 轮询 `GET /pods`？那 `apiserver` 和 `etcd` 一秒钟就被打趴下了！

K8s 靠的是 **`List-Watch`（全量拉取 + 增量长连接订阅）+ `Informer` 本地内存缓存**（尤其是 `client-go` 的 `SharedInformer`）：
1. **先 `List`**：组件启动时发一次 HTTP 请求，拉回自己关心的资源的当前全量列表，连同最新版本号 **`resourceVersion`（RV）** 存进本地内存缓存；
2. **再 `Watch`**：带着这个 `RV` 向 `apiserver` 建立一条 **HTTP/2 流式长连接**（早期 HTTP/1.1 时期为 `Chunked` 分块传输流；HTTP/2 协议改用 `DATA` 帧持续推送）。此后一旦 `etcd` 里有任何增删改（`ADDED` / `MODIFIED` / `DELETED`），`apiserver` 内部缓存（`Watch Cache` / `Bookmark` 书签机制）瞬间顺着长连接把增量事件推送到各个监听者手里，**毫秒级响应且不压垮 `etcd`！**
3. **断线重连不丢不重**：哪怕长连接断了，带着本地记住的最新 `RV` 重连即可断点续看（如果太久没连导致 `etcd` 历史压缩报错 `410 Gone`，则自动退回重新 `List` 一次兜底）。

<DiagramSlot
  id="cn-k8s-arch-03-apiserver-hub"
  title="为何全员只跟 kube-apiserver 对话？List-Watch 神经网与 etcd 唯一持久化真相源"
  type="星型通信与长连接机制图"
  goal="理解 K8s 如何同时保证强一致写入（etcd）与千节点毫秒级实时联动（List-Watch + 本地缓存）"
>

- **整体布局**：中间画大矩形 **`kube-apiserver`**（内部标出 `Watch Cache 内存环形缓存`），正左画数据库 **`etcd`（Raft 3 节点，标注：唯一允许直连者=apiserver）**，右侧画 3 个订阅者卡片：`kube-scheduler`、`kube-controller-manager`、`kubelet (Node 1..1000)`，每个卡片内部画一个小盒子 `本地 Informer Cache`。
- **核心元素与标注**：
  - **写路径（红色实线）**：客户端发出 `PATCH/POST` → `apiserver` → 强一致写入 `etcd`（返回新 `resourceVersion=1052`）。
  - **通知路径（绿色虚线）**：`etcd` 的 Watch 流把变化推给 `apiserver` 的 `Watch Cache` → `apiserver` 通过长连接 **扇出推送（Fan-out）** 给右侧所有订阅了对应资源的组件 → 组件更新各自内存中的 `Informer Cache` 并触发回调/入队。
  - **读路径（蓝色小标签）**：绝大多数控制器读取当前状态直接查自己的 **本地内存缓存**，几乎零网络开销、不骚扰 `etcd`！
- **关键流向与高亮**：用醒目黄色贴纸标注 `resourceVersion` 断点续看机制与 `Bookmark` 防心跳断流细节。

</DiagramSlot>

#### 请求进入 `kube-apiserver` 必须过哪“安检三道关”？
任何一条请求（哪怕是 `kubectl get pods` 或 `apply`）想写进 `etcd`，都要依次穿过三道安检闸机：

<DiagramSlot
  id="cn-k8s-arch-04-apiserver-admission"
  title="kube-apiserver 的安检三道关：认证（AuthN）→ 鉴权（AuthZ）→ 准入控制（Admission）"
  type="横向管道闸机图"
  goal="彻底分清 RBAC 管什么、Mutating/Validating Webhook 又怎么实现自动注入 Istio Sidecar 与安全拦截"
>

- **整体布局**：从左到右一条水平绿色安检传送带，起点是 `HTTP 请求（kubectl / SDK / Pod ServiceAccount）`，终点是 `持久化写入 etcd`，中间依次树立 4 道竖直闸机门。
- **核心元素与标注**：
  - ① **Authentication（认证：你是谁？）**：校验客户端 TLS 证书 / Bearer Token / OIDC / ServiceAccount JWT。不认识直接踢出 **`401 Unauthorized`**。
  - ② **Authorization（鉴权：你能干嘛？）**：主流用 **`RBAC`**（Role/ClusterRole + Binding），检查你有没有 `create deployment` 的权限。没权限直接踢出 **`403 Forbidden`**。
  - ③ **Mutating Admission（变更准入控制：悄悄帮你改！）**：**重点！** 内置控制器或外部 Webhook（如 **Istio 自动往你的 Pod YAML 里塞进 `envoy` Sidecar 容器！**、自动填默认 `LimitRange` 资源限额、自动加标签）。
  - ④ **Validating Admission（校验准入控制：最后把关，只审不改！）**：内置策略或 `OPA Gatekeeper` / `Kyverno` / 新一代 **CEL `ValidatingAdmissionPolicy`**（例如：禁止使用 `:latest` 镜像、禁止 `privileged: true` 特权容器、禁止不写 `resources.limits`）。不合规直接打回 **`403/422`！**
- **关键流向与高亮**：在 ③ 与 ④ 之间标一小框 `Schema 格式验证`；在下方注明：**`Mutating` 可以改写对象，`Validating` 只能放行或拒绝（且并行执行更快）**；`etcd` 落盘后再通过 Watch 触发异步控制器。

</DiagramSlot>

#### ④ `kube-scheduler` 与 `kube-controller-manager`
- **`kube-scheduler`（房产中介 / 调度器）**：专门盯着所有 **`nodeName` 为空（待分配）的新 Pod**。它经过 **`Filter`（预选剔除不够格节点）→ `Score`（打分选最优节点）→ `Bind`（写回 apiserver 把 `nodeName` 填上）** 三步，决定这个 Pod 去哪台机器安家（第 4 篇深度拆解！）。
- **`kube-controller-manager`（控制器总管）**：它是一个把几十个“恒温器”打包跑在同一个二进制进程里的集合体！包括：
  - `Deployment Controller`（管发版更新）
  - `ReplicaSet Controller`（管副本数量永远够数）
  - `Node Controller`（节点失联超时 40s 标 `Unknown`、5min 后启动驱逐搬迁）
  - `EndpointSlice Controller`（把健康的 Pod IP 实时同步进 Service 后端清单）
  - `Job Controller`、`ServiceAccount Controller` 等几十个小管家。
  - （生产 HA 多副本部署时，通过 `Lease` 租约对象做 **Leader Election 选主**，同一时刻只有 1 个主节点真正干活，防脑裂重复创建！）

### 2.2 工作节点三大件 + 揭秘“K8s 为何狠心弃用 Dockershim？”

每台干活的 Worker Node 上通常跑着 3 个核心守护进程：
1. **`kubelet`（驻场包工头）**：它本身**甚至不以 Pod 形式跑**，而是直接由宿主机 `systemd` 拉起守护。它盯住 `apiserver` 上分配给**本机节点名**的 Pod 清单，干四件事：① 调 CRI 让运行时拉镜像起容器；② 调 CNI 配网络；③ 调 CSI 挂磁盘卷；④ 定期跑 `Startup / Liveness / Readiness` 探针并向大脑汇报节点和 Pod 状态。
2. **`kube-proxy`（本机网络接线员）**：监听 `Service` 和 `EndpointSlice` 变化，在本机内核里动态维护 **`iptables` 或 `IPVS`** 转发规则，把访问虚拟 VIP（ClusterIP）的流量分发给具体某个健康 Pod（第 3 篇详讲！）。注意：如果用了 **Cilium（eBPF）** 的 kube-proxy replacement 模式，甚至可以直接把 `kube-proxy` 彻底省掉！
3. **容器运行时（`containerd` / `CRI-O` + `runc`）**：真正落实前两篇讲的 `Namespace` / `Cgroups` / `OverlayFS` 来创建和销毁容器。

#### 世纪大误会澄清：K8s 弃用 Dockershim，是不是“再也不能用 Docker 镜像了”？

**绝对不是！** 网上当年一片哀嚎“K8s 要抛弃 Docker 了”，纯属没看懂架构的标题党。

还记得我们在 `docker/01` 画的五层接力棒吗？`docker` CLI → **`dockerd`** → **`containerd`** → `containerd-shim` → `runc`！
- 当年 K8s 想统一对接各种容器运行时（`containerd`、`CRI-O` 等），发明了一套叫 **CRI（Container Runtime Interface）** 的标准 gRPC 接口。
- `containerd` 自己早就原生实现了 CRI（准确说叫 CRI 插件），但 **`dockerd` 当年一直没实现 CRI**！K8s 无奈只能在 `kubelet` 代码里硬塞了一段极其臃肿的“翻译转接胶水代码”——叫 **`Dockershim`**。
- 每次 `kubelet` 想在节点上起个容器，链路是：`kubelet → Dockershim → dockerd（多余的构建/卷/CLI 大管家！） → containerd → containerd-shim → runc`！多绕了一大圈不说，K8s 团队还得天天替 Docker 修兼容 Bug！
- 于是在 **K8s v1.20 宣布弃用、v1.24 正式移除 `Dockershim`**，让 **`kubelet` 直接通过标准 CRI 协议连 `containerd`（或 `CRI-O`）**！

**你平时用 `Dockerfile` / `docker build` 打出来的镜像，遵循的是全球统一的 OCI（Open Container Initiative）镜像规范，照样在 K8s 的 `containerd` 上无缝丝滑运行，一行代码都不用改！**

<DiagramSlot
  id="cn-k8s-arch-05-dockershim-removal"
  title="世纪误会终结：K8s v1.24 移除 Dockershim 前后的调用链对比"
  type="上下链路瘦身对比图"
  goal="一图澄清“弃用 Dockershim 不等于不能跑 Docker 镜像”，看懂 CRI 直连 containerd 砍掉了哪段冗余"
>

- **整体布局**：上下两条横向箭头流水线。上轨灰色标「旧时代（`K8s < v1.24`）」，下轨绿色标「新时代（`K8s >= v1.24`，现代生产标配）」。
- **核心元素与标注**：
  - **上轨**：`kubelet` → 红色叉号气泡 **`Dockershim`（K8s 维护的临时转接胶水）** → 红色大框 **`dockerd`（冗余层！K8s 根本不用它的 build/compose/swarm）** → `containerd` → `containerd-shim` → `runc` → `Linux 内核`。
  - **下轨**：`kubelet` → 绿色高速箭头标 **`标准 CRI (gRPC)`** → **`containerd`（或 `CRI-O`）** → `containerd-shim` → `runc` → `Linux 内核`。
- **关键流向与高亮**：右下角加一枚绿色印章：「**`docker build` 产出的 OCI 标准镜像完全通用！** 唯一区别是排查节点容器别再用 `docker ps`，改用 **`crictl ps`**（或 `ctr`）」。

</DiagramSlot>

## 3. 串联大闭环：敲下 `kubectl apply -f deploy.yaml` 后的 8 步全景时序！

这是面试官**最爱考的“核武器级”串联题**——一问就能瞬间分辨你是死背组件名词，还是脑海里真有一台活生生的 K8s 集群在运转！

假设你写好了一份声明 `replicas: 3` 的 `nginx` Deployment YAML，在终端敲下 `kubectl apply -f deploy.yaml`：

<DiagramSlot
  id="cn-k8s-arch-06-apply-8steps"
  title="一条 kubectl apply -f deploy.yaml 背后的 8 步完整时序全景追踪"
  type="多泳道请求时序图"
  goal="把 apiserver、etcd、controller-manager、scheduler、kubelet、containerd、CNI/CSI 全部串成一条丝滑的因果链"
>

- **整体布局**：从左到右排列 7 条纵向泳道：`kubectl` → `kube-apiserver` → `etcd` → `controller-manager (Deployment / RS)` → `kube-scheduler` → `kubelet (目标 Node)` → `containerd / CNI / CSI`。时间从上往下推进，标醒目圆形序号 ① ~ ⑧。
- **核心元素与标注**：
  - **① `kubectl → apiserver`**：读取 YAML 转 JSON（发 REST `POST/PATCH`）。
  - **② `apiserver` 安检 → `etcd`**：依次通过 **认证 → RBAC 鉴权 → 变更/校验准入** → 把 Deployment 对象持久化写进 `etcd` → 立刻向 `kubectl` 返回 `200 OK`（**注意：此时一个容器都还没开始启动！**）。
  - **③ `Deployment Controller` Watch 唤醒**：监听到新 Deployment，算好 Pod 模板哈希，向 `apiserver` 创建对应的 **`ReplicaSet (replicas=3)`** 对象并写入 `etcd`。
  - **④ `ReplicaSet Controller` Watch 唤醒**：监听到新 ReplicaSet 期望 `3`、当前 `0`，立刻向 `apiserver` 创建 **`3 个未调度的 Pod 对象`**（此时 `nodeName` 字段为空！），写入 `etcd`。
  - **⑤ `kube-scheduler` Watch 唤醒**：发现 3 个 `nodeName == ""` 的待分配 Pod，执行 **`Filter` 预选 + `Score` 打分**，挑出最佳工作节点（如 `node-2`），发 **`Bind` 请求** 让 `apiserver` 把 `nodeName: node-2` 写回 `etcd`。
  - **⑥ 目标节点 `kubelet` Watch 唤醒**：只监听 `nodeName == 本机名` 的 Pod！立刻拉取完整 Pod Spec，开始在本机落地执行。
  - **⑦ `kubelet → CNI / CSI / CRI (containerd)`**：依次调用 **CSI** 挂载磁盘卷、调用 **CRI (`containerd`)** 创建沙箱 **`Pause` 容器**、调用 **CNI**（如 Calico/Cilium）给沙箱配好 Pod IP 和虚拟网卡、再拉取业务镜像启动业务容器！
  - **⑧ 状态回写闭环**：`kubelet` 跑通健康探针，把 Pod 状态更新为 **`Running / Ready`** 上报 `apiserver → etcd`；同时 `EndpointSlice Controller` 捕捉到新就绪 Pod IP，通知各节点 `kube-proxy` 更新转发规则，流量正式放行！
- **关键流向与高亮**：把第 ② 步后返回 `200 OK` 的位置标出黄色提示气泡：「**为什么 `kubectl apply` 瞬间返回成功，Pod 却可能还在 `Pending` 或 `ImagePullBackOff`？因为一切后续操作全都是异步事件驱动的！**」。

</DiagramSlot>

## 4. 生产环境高频踩坑与排障实战

### 踩坑 1：`kubectl apply` 显示 `created`，高兴关电脑，第二天发现服务压根没起
- **真相**：刚才时序图第 ② 步已经揭底——`kubectl apply` 成功仅代表 **“你的期望 YAML 通过安检、存进了 `etcd`”**！后面调度、拉镜像、启容器全是异步推进的。
- **排障铁律**：生产 CI/CD 流水线绝不能 `kubectl apply` 完就标发布成功，必须跟一条 **`kubectl rollout status deployment/xxx --timeout=300s`** 死盯直至新版本全部 `Ready`！

### 踩坑 2：`etcd` 磁盘抖动导致整个 K8s 集群“失忆瘫痪”
- **现象**：集群里 `kubectl` 动不动超时、Pod 频繁报 `node NotReady` 被大规模误驱逐，引发全站雪崩！
- **根因**：`etcd` 对磁盘 `fsync` 延迟极其娇气（推荐 `<10ms`，超过 `100ms` 就能引发 Raft 选主抖动！）。很多新手图省钱把 `etcd` 跟高 I/O 监控库 Prometheus、ELK 甚至普通业务盘混在机械盘/低性能云盘上。
- **防坑铁律**：生产 `etcd` **独立集群 + 独享低延迟 SSD/NVMe + 定期自动备份快照（`etcdctl snapshot save`）**！没有备份的 `etcd` 等于没系安全带开 F1。

### 踩坑 3：集群规模变大（数千节点/数万 Pod）后，`kube-apiserver` 被 `List` 打到 OOM
- **根因**：某个自研监控脚本或 Operator 启动时反复无限制全量 `List` 所有 Pod/Secret/Event，或者没用 `SharedInformer` 共享缓存导致每分钟序列化几百 MB JSON 把 `apiserver` 内存打爆！
- **防坑铁律**：开启 **`APF`（API Priority and Fairness，API 优先级与公平性限流）** 保护 `apiserver` 不被单个失控客户端打死；客户端一律用 **`SharedInformer` + `LabelSelector` 过滤**，并定期清理过期 `Completed` Pod 和冗余历史 `ReplicaSet`（`revisionHistoryLimit`）。

### 踩坑 4：节点 `v1.24+` 上排查容器习惯敲 `docker ps` 报错
- **解法**：改用遵循 CRI 标准的 **`crictl`**（如 `crictl ps`、`crictl logs <id>`、`crictl inspect`），别忘了它还专门适合在 `apiserver` 挂掉时直连节点 `containerd` 抢修控制面**静态 Pod**（Static Pod——不经过 `apiserver` 调度，直接由节点上 `kubelet` 读取本地 `/etc/kubernetes/manifests/` YAML 目录拉起并守护的底层系统 Pod，如 `etcd` 与 `apiserver` 本身）。

## 5. 选型权衡（Trade-off）与生产实战视角

**K8s 是银弹吗？小团队/初创公司是不是一上来就该自己搭一套 K8s？**

绝对不是！进阶实战最值钱的能力之一，就是**知道什么时候不该上重武器**：

| 团队阶段 / 场景 | 推荐方案 | 理由与代价权衡（Trade-off） |
| --- | --- | --- |
| 1~5 人初创 MVP、单机 3~5 个容器 | **单机 Docker Compose / 轻量 PaaS** | 零集群心智负担，省下 90% 运维精力专注验证商业模式 |
| 5~30 人成长团队、需要弹性与高可用但无专职 K8s 运维 | **托管 K8s（EKS / GKE / ACK Serverless）或 Cloud Run / Fly.io** | **千万别自建控制面和 `etcd`！** 把最难的升级、证书轮转、etcd 灾备外包给云厂商，你只需付节点钱 |
| 大型企业 / 多团队数十~数百微服务 / 混合云多集群 | **标准 Kubernetes（托管控制面为主，超大规模才自建）+ GitOps（ArgoCD）** | 统一资源抽象、强自愈、弹性降本（混部/Spot 实例）、丰富 CNCF 生态（Prometheus / Istio / Envoy / Kyverno） |

另外点出**控制面高可用的底线常识**：自建生产 K8s **控制面至少 3 节点（奇数）**，因为 `etcd` 靠 Raft 多数派投票——**2 台节点反而比 1 台更危险！**（1 台挂了剩 1 台达不到多数派 2 票，直接整个集群只读停摆，故障率翻倍！）。

## 6. 常见追问

**第 1 问（Lv1 校招）：“为什么已经有了 Docker，大厂还要花那么大代价上 Kubernetes？”**
> **参考作答脉络**：Docker 解决的是单机环境一致性和容器打包运行，但跨到成百上千台机器后，故障自愈、滚动升级/回滚、弹性扩缩容、资源调度亲和性以及动态服务发现全部失守。K8s 的本质是面向集群的分布式编排操作系统，核心靠**声明式终态 + 调谐循环（Reconciliation Loop）**——用户只需声明期望结果（如 `replicas=3`），控制面持续观察现实并自动纠偏，赋予系统极强的幂等性和自愈力。

**第 2 问（Lv1~Lv2）：“简单说说 K8s 控制面和工作节点分别有哪些核心组件，为什么所有组件不能直接连 `etcd`？”**
> **参考作答脉络**：控制面四大件：`kube-apiserver`（唯一入口网关）、`etcd`（Raft 强一致存储，生产 3/5 奇数节点）、`kube-scheduler`（预选+打分调度）、`kube-controller-manager`（各种调谐循环大管家）；工作节点三大件：`kubelet`、`kube-proxy`、`containerd`（CRI 运行时）。只有 `apiserver` 能碰 `etcd`，是为了统一收口 **认证（AuthN）、RBAC 鉴权（AuthZ）、准入控制（Mutating/Validating）**、格式校验、审计日志、乐观锁并发冲突控制（`resourceVersion`）以及统一的 `List-Watch` 事件扇出缓存。

**第 3 问（Lv2 社招）：“`kubectl apply -f deploy.yaml` 回车之后，底层到底发生了什么？请你完整串一遍。”**
> **参考作答脉络**：直接按上文的 **8 步时序** 从容展开：`kubectl` 转 JSON 发请求 → `apiserver` 过安检三道关写 `etcd` 后**立即异步返回** → `Deployment Controller` Watch 到并创建 `ReplicaSet` → `ReplicaSet Controller` Watch 到并创建 `nodeName` 为空的 Pod → `kube-scheduler` Filter/Score/Bind 填上 `nodeName` → 目标 `kubelet` Watch 到后依次调 **CSI 挂卷 → CRI 起 Pause 沙箱 → CNI 配 IP → CRI 起业务容器** → 探针就绪回写 `Ready` → `EndpointSlice` / `kube-proxy` 更新转发规则正式放流量。

**第 4 问（Lv2）：“K8s 后来为什么弃用了 Dockershim？现在节点上还能跑 `docker build` 出来的镜像吗？”**
> **参考作答脉络**：完全可以跑！`dockerd` 底层本来就是调 `containerd → shim → runc`，但因为早期 `dockerd` 没原生实现 K8s 的 **CRI** 标准，K8s 被迫维护冗余的 `Dockershim` 转接层，调用链多绕了一层用不上的 `dockerd`。v1.24 移除 `Dockershim` 后 `kubelet` 直连 `containerd`（或 `CRI-O`），链条更短更稳；而 `docker build` 产出的是行业通用的 **OCI 镜像标准**，无缝兼容，只是节点排障命令从 `docker ps` 变成了 `crictl ps`。

**第 5 问（Lv3 资深架构）：“几千个节点的集群里，控制面怎么保证不被打垮？`etcd` 最容易出什么故障？”**
> **参考作答脉络**：核心靠三层防线：① **`List-Watch` + `Informer` 本地缓存 + `Bookmark` 书签** 避免高频轮询打穿 `apiserver`/`etcd`；② **`apiserver` 无状态多副本 + APF 公平性限流** 防止失控客户端全量 `List` 触发 OOM；③ **`etcd` 物理隔离独享 NVMe/SSD 防止 fsync 抖动引发 Raft 脑裂选主风暴**，同时控制单集群对象数与大字段体积、配置定时快照备份并演练恢复。另外自建控制面必须用 3/5 奇数节点，绝不能配 2 节点。
