---
title: K8s 网络深度拆解：CNI（Flannel / Calico / Cilium）、Service（iptables vs IPVS）与 Ingress / Gateway API
description: 从 K8s 网络三大铁律出发，深度对比 Flannel VXLAN、Calico BGP 与 Cilium eBPF 降维打击，解剖 Service 虚拟 IP 从 iptables O(N) 万级规则灾难到 IPVS O(1) 哈希表的演进、CoreDNS ndots:5 翻车坑，以及 Ingress 向现代 Gateway API 的架构升级。
---

# K8s 网络深度拆解：CNI（Flannel / Calico / Cilium）、Service（iptables vs IPVS）与 Ingress / Gateway API

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [02 容器网络模式与 veth/docker0/NAT](/07-cloud-native/docker/02-dockerfile-network-volume) 与 [02 Pod、工作负载与配置管理](/07-cloud-native/k8s/02-workloads-and-config)
> **核心内容**：
> - K8s 网络设计的**三大铁律**是什么？跨机器的两个 Pod 怎么做到“像插在同一个家庭路由器上一样，**不经 NAT 直接互 ping**”？
> - 三大主流 **CNI 网络插件**怎么选？`Flannel` 的 VXLAN 封包损耗、`Calico` 的 BGP 路由直通，以及现代云原生王者 **`Cilium`（eBPF）** 凭什么能绕过臃肿的 `iptables` 实现降维打击？
> - `Service` 背后的虚拟 VIP 根本没有真实网卡——`kube-proxy` 的 **`iptables` 模式（`O(N)` 万级规则灾难）vs `IPVS` 模式（`O(1)` 哈希表）** 性能差出多少个数量级？
> - 真实线上诡异故障：明明内部 QPS 不高，CoreDNS 却被压到 CPU 爆表、外部接口延迟飙高（**`ndots:5` 引发的 DNS 查询放大 5 倍陷阱！**）；以及为什么现代大厂正在从 **`Ingress`** 全面迁移向 **`Gateway API`**？

## 0. 把 Docker 的单机网络直接搬上 100 台服务器，哪里会彻底炸锅？

回忆一下 `docker/02` 里的默认 `bridge` 模式：
- 服务器 A（`10.0.0.1`）上有个 `docker0 (172.17.0.1/16)`，里面跑着订单容器 `172.17.0.2`；
- 服务器 B（`10.0.0.2`）上也有个 `docker0 (172.17.0.1/16)`，里面跑着支付容器 `172.17.0.2`！

**两台机器上的两个容器直接撞 IP 了！** 而且服务器 A 根本不认识服务器 B 的 `docker0` 子网——如果你想靠 Docker 原生的 `-p` 端口映射把端口全暴露在宿主机上互访，100 台机器上跑 5,000 个微服务，谁来分配不撞车的端口？日志里看到的源 IP 全被 NAT 改写成了宿主机 IP，风控审计和安全策略直接变瞎子！

于是 Kubernetes 在诞生第一天，就极其霸道地立下了 **K8s 网络模型三大铁律**（不满足就别想接进 K8s！）：

1. **Pod 到 Pod 直连（无 NAT）**：任何节点上的任意 Pod，都可以**不经过 NAT 地址转换**，直接通过真实 IP 访问集群内任何其他节点上的 Pod；
2. **节点到 Pod 直连（无 NAT）**：任何宿主机节点（及其系统守护进程）都可以直接无 NAT 访问本节点及跨节点的所有 Pod；
3. **所见即所得（IP 一致性）**：Pod 自己在容器里 `ifconfig`/`ip addr` 看到的 IP，必须**和其他机器眼里看到的它的 IP 完全一致！**（彻底消灭 Docker `-p` 端口映射和源 IP 丢失噩梦！）

一句话记住核心心法：**K8s 网络层其实只解决“三跳”问题——① 跨机 Pod 怎么互通（靠 `CNI` 插件）；② Pod IP 天天变怎么稳定访问（靠 `Service` + `kube-proxy` + `CoreDNS`）；③ 集群外公网用户怎么优雅进来（靠 `Ingress` / 现代 `Gateway API`）。**

<DiagramSlot
  id="cn-k8s-net-01-three-laws"
  title="K8s 网络模型三大铁律：跨节点扁平大局域网全景与“三跳”问题地图"
  type="集群跨节点网络全景图"
  goal="在一张图上清晰分清 CNI、Service/CoreDNS 和 Ingress/Gateway API 各自负责哪一段流量"
>

- **整体布局**：上方画「公网用户流量入口」，中间并排画两台工作节点 **`Node 1 (10.0.0.1, Pod CIDR: 10.244.1.0/24)`** 与 **`Node 2 (10.0.0.2, Pod CIDR: 10.244.2.0/24)`**，下方铺一条贯穿两台机器的绿色高速干道标「底层物理网络（Underlay）」。
- **核心元素与标注**：
  - **第一跳（蓝色，外部进集群）**：公网用户 → **`Ingress / Gateway API`**（L7 七层域名/路径路由）→ `Service` 虚拟 VIP。
  - **第二跳（橙色，稳定服务发现）**：`Pod A (10.244.1.5)` 请求域名 `pay-svc` → **`CoreDNS`** 解析出虚拟 VIP **`10.96.50.10`**（无真实网卡！）→ **`kube-proxy (iptables/IPVS)`** 拦截并负载均衡到真实的 `Pod B1 (10.244.2.8)`。
  - **第三跳（绿色，跨机 Pod 互通）**：`Pod A` 的包标注 `src=10.244.1.5, dst=10.244.2.8`，穿过 **`CNI 插件通道`** 抵达 `Node 2` 的 `Pod B1`（**重点高亮：`Pod B1` 看到的源 IP 依然是原汁原味的 `10.244.1.5`，绝对没有经过 NAT 改写！**）。
- **关键流向与高亮**：两台节点标注绝不重叠的 `Pod CIDR`（`/24` 网段按节点切分），体现“全集群就是一个超级扁平大局域网”。

</DiagramSlot>

## 1. 第一跳底层真相：CNI 网络插件（`Flannel` vs `Calico` vs `Cilium`）

K8s 自己非常克制——它只制定了三大铁律和一个标准插件接口 **`CNI`（Container Network Interface）**，把“怎么真的把数据包跨宿主机送到对面 Pod”的脏活交给了第三方开源 CNI 插件。

演进历程极其精彩，一代更比一代狠：

### 1.1 第一代经典：`Flannel`（Overlay 叠加网络 · `VXLAN` 封包）
最朴素的思路：**底层公司机房的物理交换机不认识 `10.244.1.5` 和 `10.244.2.8` 这些虚拟 Pod IP 怎么办？那就“信封套信封”（隧道封装 / Overlay）！**
- 每个节点分配一个不重叠的子网（如 Node 1 用 `10.244.1.0/24`，Node 2 用 `10.244.2.0/24`）；
- 当 `Pod A` 发包去 `Pod B`，`Node 1` 的内核 **`flannel.1`（VXLAN 虚拟网卡）** 把原始数据包（内层 IP：`10.244.1.5 → 10.244.2.8`）整个当成“信件”，**外面再套一层 UDP 外壳信封**（外层 IP：`10.0.0.1 → 10.0.0.2`，目的端口 `UDP 8472`）！
- 物理交换机只看懂外层信封 `10.0.0.1 → 10.0.0.2`，顺利把包裹送到 `Node 2`；`Node 2` 拆掉外层信封，露出里面的 Pod IP，精准投递进 `Pod B`！
- **优缺点**：部署极简、**对底层物理网络零要求**（什么公有云/破交换机都能直接跑！）；**痛点**：多了一层封包/解包开销（吞吐打折、CPU 损耗、默认 MTU 从 `1500` 被削掉 `50` 字节变 **`1450`**，一旦 MTU 没对齐直接引发诡异大包丢包超时！），且 **`Flannel` 原生不支持 `NetworkPolicy` 防火墙隔离！**

### 1.2 第二代生产霸主：`Calico`（Underlay 三层纯路由 · `BGP` + `NetworkPolicy`）
工程师嫌套信封太慢：“如果我的机房路由器或者二层同网段能直接沟通，干嘛多套一层 UDP 信封？**直接把每台节点伪装成一台路由器，用互联网骨干网都在用的 `BGP` 协议广播路由表不就行了！**”
- `Node 1` 大喊一声：“喂！全网注意，`10.244.1.0/24` 这批人住在我 `10.0.0.1` 这里！”
- `Node 2` 也喊：“收到，`10.244.2.0/24` 住在我 `10.0.0.2` 这里！”
- 于是发包时**零隧道封包、零 MTU 损耗**！数据包直接走标准 Linux 三层 IP 路由高速直达对端（跨公有云/跨网段不支持 BGP 时，Calico 也支持降级成 `IPIP` 或 `VXLAN` 封装）。
- 同时 Calico 还是 **`NetworkPolicy`（零信任微隔离防火墙，规定“前端 Pod 绝不允许直连数据库 Pod！”）** 的行业老牌标杆。

### 1.3 第三代现代降维打击：`Cilium`（内核黑科技 `eBPF`）
`Flannel` 和 `Calico` 干活（转发/防火墙/Service）重度依赖 Linux 几十年前留下的老古董——**`iptables` / Netfilter 协议栈**！当集群膨胀到几千个 Service、上万个 Pod、频繁扩缩容时，数据包要穿过又长又臭的几十层协议栈和成千上万条线性 `iptables` 规则，CPU 和延迟双双爆表！

**`Cilium`**（CNCF 毕业顶级项目，如今 GKE Dataplane V2、EKS 等云巨头的新宠）直接祭出 Linux 内核革命性技术 **`eBPF`（extended Berkeley Packet Filter）**：
- `eBPF` 允许你把一小段经过内核严格安全验证的高速字节码，**直接热挂载到网卡驱动刚收包的最底层（`XDP` / `TC` 钩子：分别位于网卡驱动层与内核流量控制层，能在数据包进入协议栈前完成高速转发或丢弃）和 Socket 系统调用层（`sockops`：拦截并优化套接字连接事件）**！
- **有多凶残？** 数据包刚碰到虚拟网卡，**甚至还没走进冗长的 Linux TCP/IP 协议栈和 `iptables` 规则链**，就被 `eBPF` 查一张 `O(1)` 的内存哈希表（BPF Map）直接改好目标地址瞬间转发走了！
- 同机两个 Pod 互访，甚至在 **`Socket` 层直接内存短路直连（Sockmap Redirect）**，绕过整个 TCP/IP 封装解包！
- **一举多得**：不仅彻底消灭 `kube-proxy`（`kube-proxy replacement`）、原生支持 L3/L4/L7（HTTP/gRPC 路径级！）零信任策略、还能顺手白嫖神级全链路网络观测工具 **`Hubble`**！

<DiagramSlot
  id="cn-k8s-net-02-cni-flannel-calico-cilium"
  title="三大 CNI 插件封包与转发路径对比：Flannel VXLAN vs Calico BGP vs Cilium eBPF"
  type="三轨数据面对比图"
  goal="一眼看懂三代 CNI 插件在封包损耗、路由方式与绕过 iptables 方面的代际差距"
>

- **整体布局**：自上而下三条横向数据高速路（起点均为 `Node 1 Pod A`，终点均为 `Node 2 Pod B`）。
- **核心元素与标注**：
  - **上轨 `Flannel (VXLAN Overlay)`**：画两个“俄罗斯套娃信封”——内层 IP `10.244.1.5 → 10.244.2.8` 外面被包上厚厚的橙色外壳 `UDP 8472 (10.0.0.1 → 10.0.0.2)`！旁注：`封包解包损耗 + MTU 1450；不支持 NetworkPolicy；胜在最简单兼容性无敌`。
  - **中轨 `Calico (BGP Underlay)`**：没有外层信封！裸数据包 `10.244.1.5 → 10.244.2.8` 直接查内核路由表（旁注：`Node 间 BGP 协议广播 CIDR`）直通对端物理网卡。旁注：`零封包损耗，MTU 1500；原生强 NetworkPolicy；跨网段需切 IPIP/VXLAN`。
  - **下轨 `Cilium (eBPF)`**：画出绿色“地下高速隧道”，`eBPF` 程序直接挂在 **`TC / XDP / Socket` 层**查 **BPF HashMap (`O(1)`)**，红色斜杠划掉旁边的灰色大框 **`绕过臃肿 iptables & kube-proxy！`**。旁注：`极低延迟与 CPU 开销；支持 L7 策略与 Hubble 可观测性（要求较新内核 5.10+）`。
- **关键流向与高亮**：把 Cilium 的绿色短路直达通道做成视觉焦点，清楚标出三代技术演进因果。

</DiagramSlot>

| CNI 插件 | 数据面核心机制 | 额外封包损耗 | `NetworkPolicy` | 取代 `kube-proxy` | 适用场景与要求 |
| --- | --- | --- | --- | --- | --- |
| **`Flannel`** | VXLAN Overlay（可选 host-gw） | 有（MTU -50） | **不支持** | 否 | 学习测试、轻量小集群、底层网络极复杂受限环境 |
| **`Calico`** | BGP 三层直连（可选 IPIP/VXLAN） | **无（BGP 模式）** | 极强（L3/L4，企业版 L7） | 可选（eBPF 模式） | 成熟稳定、自建 IDC 与传统生产集群中流砥柱 |
| **`Cilium`** | **eBPF（XDP / TC / Sockops）** | **极低（甚至同机绕过协议栈）** | **极强（原生 L3/L4/L7）** | **原生支持** | 现代新建大规模集群、高吞吐低延迟、云原生可观测首选（需 Linux 5.10+ 内核） |

## 2. 第二跳核心机制：`Service` 虚拟 IP、`iptables` vs `IPVS` 与 `CoreDNS` 翻车现场

Pod 天生短命易逝：发一次版、节点重启一次，Pod 的 IP 就换了一茬！客户端总不能每次发 HTTP 请求前都去查 `apiserver` 吧？

于是 K8s 发明了 **`Service`**——它给一群拥有相同标签（如 `app: order-api`）的 Pod 套上一个**终身不变的虚拟 IP（`ClusterIP`，如 `10.96.50.10`）** 和一个**终身不变的集群内域名（`order-api.prod.svc.cluster.local`）**！

**震撼真相**：如果你登录工作节点去跑 `ip addr`，你**根本找不到 `10.96.50.10` 这块网卡**！`ClusterIP` 是一个彻底“不存在于物理设备上的幽灵地址”——流量发向它时，**还没出宿主机，就被本机内核里的规则半路截胡、直接篡改目标地址甩给后面某个健康 Pod 的真实 IP！**

负责把这份 `Service → 后端健康 Pod IP 列表`（如今存储在轻量增量的 **`EndpointSlice`** 对象里，取代了老版本全量同步会把网络打爆的巨型 `Endpoints`！）翻译成本机内核转发规则的，就是 **`kube-proxy`**！

### 2.1 万级规则灾难：`iptables`（`O(N)`）vs `IPVS`（`O(1)`）

早期 `kube-proxy` 默认使用 Linux 的 **`iptables`** 模式（注意：K8s 更早还有个极其慢的 `userspace` 代理模式早被淘汰了）：
- `iptables` 本质是**一串按顺序一条条往下匹配的链表**！
- 每个 Service 和后端 Pod 都会生成好几条 `KUBE-SVC-xxx` 和 `KUBE-SEP-xxx` 规则（靠 `statistic --probability` 掷骰子做随机负载均衡！）。
- **当集群有 100 个 Service 时丝滑无感；可一旦大厂集群膨胀到 5,000 ~ 10,000 个 Service、数万条规则时，灾难降临了**：
  1. **转发匹配 `O(N)`**：每个新建连接的数据包都要从头到尾顺序扫过几千上万条规则，延迟飙升、CPU 暴涨！
  2. **更新规则“全量重写锁”**：哪怕只重启了 1 个小 Pod，`iptables-restore` 就要锁住整张大表**全量刷新一遍几万条规则**，秒级抖动甚至丢包卡死！
  3. **负载均衡策略简陋**：只支持“随机百分比”，连最基本的最小连接数（`lc`）或加权轮询（`wrr`）都做不到！

于是生产大集群纷纷把 `kube-proxy` 切到 **`IPVS`（IP Virtual Server）模式**（或者更进一步上 Cilium eBPF！）：
- `IPVS` 是 Linux 内核里专门干四层负载均衡的模块（就是著名 LVS 的内核芯！）。它把所有 Service 规则放进一张**内核哈希表（Hash Table）**！
- **查询时间复杂度瞬间从 `O(N)` 骤降至 `O(1)`！** 不管集群里是 10 个还是 50,000 个 Service，查表时间永远是**常数级纳秒/微秒**！
- 更新时支持**精细化增量增删**，不锁全表！
- 天然支持丰富的负载均衡算法：`rr`（轮询）、`lc`（最少连接）、`dh`/`sh`（哈希会话保持）、`wrr`（加权轮询）！（附带小细节：`IPVS` 会真的在本机创建一块叫 `kube-ipvs0` 的虚拟 dummy 网卡挂载所有 ClusterIP！）

<DiagramSlot
  id="cn-k8s-net-03-iptables-vs-ipvs"
  title="Service 转发性能分水岭：iptables 顺序链表 O(N) vs IPVS 内核哈希表 O(1)"
  type="数据结构性能对比图"
  goal="彻底看懂为何大厂集群一旦超过千级 Service 就必须从 iptables 切向 IPVS（或直接上 Cilium eBPF）"
>

- **整体布局**：左栏红橙色「`iptables` 模式（顺序链表，复杂度 `O(N)`）」，右栏绿色「`IPVS` 模式（哈希表 + 专用 LB，复杂度 `O(1)`）」，底部横条补充「终极演进：`Cilium eBPF`（BPF Map `O(1)` 且绕过 Netfilter）」。
- **核心元素与标注**：
  - **左栏（`iptables`）**：画一条竖直漫长的规则链 `Rule #1` → `Rule #2` → ... → `Rule #18,452`（红字标出 `匹配 O(N)！每次小改动还要全量 iptables-restore 刷表！`）→ 命中 `KUBE-SVC` 后画 3 个骰子图标分别标概率 `0.33 / 0.50 / 1.00` 选出后端 Pod。
  - **右栏（`IPVS`）**：画一张精致的 **`Hash Table`** 网格（`key = 10.96.50.10:80`），数据包 **1 跳哈希命中（`O(1)`！）**，右侧挂 LB 算法徽章：`rr / lc / wrr / sh`，增量指针直接指向 3 个后端 `Pod IP`（旁注：`依赖宿主机加载 ip_vs 内核模块 + 创建 dummy 网卡 kube-ipvs0`）。
- **关键流向与高亮**：用小警示条顺带剧透 gRPC 大坑：「**注意！无论是 iptables 还是 IPVS，都是 `L4` 四层（按 TCP 连接）负载均衡！遇到 HTTP/2 / gRPC 长连接多路复用时，所有请求会粘死在同一条 TCP 连接只打 1 个 Pod！（后续《板块 06：gRPC 生产实战》专门破解！）**」。

</DiagramSlot>

### 2.2 超级高频线上鬼故事：`CoreDNS` 与 **`ndots:5`** 引发的 5 倍 DNS 放大灾难！

集群里的 Pod 凭什么输入 `http://pay-svc` 就能找到 `10.96.50.10`？全靠集群内置的 DNS 服务器 **`CoreDNS`**（部署在 `kube-system` 命名空间），以及 `kubelet` 自动往每个 Pod 里塞的那份 **`/etc/resolv.conf`**！

打开任何一台 K8s Pod 的 `/etc/resolv.conf`，你会看到惊人的 **3 行默认配置**：

```text
nameserver 10.96.0.10
search prod.svc.cluster.local svc.cluster.local cluster.local
options ndots:5
```

**祸根就藏在 `options ndots:5` 这四个字符里！**

它的规则是：**你发起的域名里，如果“点（`.`）的数量”小于 `5` 个**，操作系统 glibc 解析器就觉得“这大概是个集群内部短域名吧！”，于是**绝不直接问外部 DNS，而是强行把 `search` 列表里的后缀一个一个拼上去问一遍！**

现在假设你的后端微服务高并发调用外部微信支付 API：**`api.mch.weixin.qq.com`**——数数里面有几个点？**只有 `4` 个点（`4 < 5`）！**

噩梦开始了！你的程序每解析一次 `api.mch.weixin.qq.com`，底层实际疯狂发出 **5 次（乘以 IPv4 `A` + IPv6 `AAAA` 双栈就是恐怖的 `10` 次！）** DNS 查询：
1. `api.mch.weixin.qq.com.prod.svc.cluster.local` → **`NXDOMAIN`（不存在！）**
2. `api.mch.weixin.qq.com.svc.cluster.local` → **`NXDOMAIN`！**
3. `api.mch.weixin.qq.com.cluster.local` → **`NXDOMAIN`！**
4. `api.mch.weixin.qq.com.ec2.internal`（如果节点带云搜索域，甚至还要再废问一次！）→ **`NXDOMAIN`！**
5. **`api.mch.weixin.qq.com`（终于试对了！）** → 转发上游外部 DNS 返回真实 IP！

<DiagramSlot
  id="cn-k8s-net-04-coredns-ndots5"
  title="ndots:5 暗坑现场：一次外部域名解析如何放大成 5~10 次 DNS 风暴！"
  type="查询放大时序图"
  goal="让读者亲眼看到一个看似无害的默认值如何拖垮 CoreDNS 并让外部接口 RT 飙升，同时掌握 3 招立竿见影的解法"
>

- **整体布局**：左侧画 `业务 Pod`（内嵌气泡 `请求: api.mch.weixin.qq.com，点数=4 < ndots:5！`），右侧画 `CoreDNS` 和最右 `上游公网 DNS`。从上到下画 5 组横向往返箭头（标注同时发 `A` 和 `AAAA` 双倍箭头）。
- **核心元素与标注**：
  - **第 ①~④ 轮（全部鲜红叉号）**：分别拼上 `.prod.svc.cluster.local`、`.svc.cluster.local`、`.cluster.local`、`...` → CoreDNS 全部返回红字 **`NXDOMAIN`**（白白消耗 CPU 与数毫秒 RTT！）。
  - **第 ⑤ 轮（终于变绿）**：不带任何后缀直接查询 `api.mch.weixin.qq.com` → CoreDNS 转发上游 → 返回真实 IP！
- **关键流向与高亮**：底部画一张绿色「三招拆弹速查卡」：① **域名末尾加一个绝对点号（FQDN）：`api.mch.weixin.qq.com.`**（瞬间直达第 ⑤ 步，零放大！）；② **Pod 配置 `dnsConfig.options: [{name: ndots, value: "2"}]`**（兼顾 `svc.ns` 内网短名与外网域名不放大）；③ **大集群必开 `NodeLocal DNSCache`**（每台宿主机放一层本地 UDP/TCP 缓存代理，同时规避 Linux conntrack UDP 竞争丢包 5 秒超时的著名坑！）。

</DiagramSlot>

## 3. 第三跳：把流量请进集群 —— `ClusterIP` → `NodePort` → `LoadBalancer` → `Ingress` → **`Gateway API`**

### 3.1 四层暴露阶梯（L4）
`Service` 一共有 4 种核心暴露形态（含前面讲 `StatefulSet` 遇到的 `Headless` 特例）：

| Service 类型 | 能不能从集群外访问？ | 原理与局限 |
| --- | --- | --- |
| **`ClusterIP`**（默认） | ❌ 不能（仅集群内） | 分配仅集群内可达的虚拟 VIP，供内部微服务互访 |
| **`NodePort`** | ✅ 能（不适合直面公网） | 在**每一台**工作节点上强行撬开同一个高位端口（`30000~32767`），用户访问 `任意节点IP:30080`；痛点：端口丑陋、无域名/HTTPS、暴露节点 IP |
| **`LoadBalancer`** | ✅ 能（云厂商常用） | 在 NodePort 上再对接云厂商（AWS NLB / 阿里云 SLB）自动申请一个公网 IP 和四层 LB；痛点：**每暴露 1 个微服务都要买 1 个独立云 LB，烧钱且管不了七层 URL 路径路由！** |
| **`ExternalName`** | — | 不分配 VIP，纯粹在 CoreDNS 里配一条 `CNAME` 别名指向外部域名（如托管 RDS 地址） |

<DiagramSlot
  id="cn-k8s-net-05-svc-exposure-types"
  title="K8s 服务暴露四层阶梯：ClusterIP → NodePort → LoadBalancer → L7 统一入口"
  type="阶梯递进拓扑图"
  goal="一口气理清为什么不能靠 100 个 LoadBalancer 暴露 100 个微服务，顺理成章推出 Ingress / Gateway API"
>

- **整体布局**：画布从左到右画出 4 个递增圆角框，用向右箭头表示能力逐层叠加（内网 → 端口 → 云 LB → 七层统一域名/路径网关）。
- **核心元素与标注**：
  - **框 1 `ClusterIP`**：仅集群内部 `Pod A → 10.96.1.10:80 → Pod B`（虚线盾牌挡住外网）。
  - **框 2 `NodePort`**：外网流量 → 任一 `Node IP:30080` → 经 `kube-proxy` 二次转给 `ClusterIP` → 目标 Pod（标黄字：`仅限调试或作为 LB 底座；端口范围 30000-32767`）。
  - **框 3 `LoadBalancer`**：外网 → `云厂商公网 LB (1 个微服务 = 1 个 LB，$$$！)` → `NodePort` → Pod。
  - **框 4 `L7 入口（Ingress / Gateway）`**：外网 → **只买 1 个公网 LB** → 集群内统一七层网关（终止 HTTPS/TLS + 按域名/路径分流）→ `/order` 转 `order-svc`、`/pay` 转 `pay-svc`、`api.example.com` 转 `api-svc`（全绿勾 **`省钱 + 统一证书 + 灰度切流！`**）。
- **关键流向与高亮**：把框 3 的 $$$ 标签与框 4 的“1 个 LB 统一承载百个微服务”做成强烈视觉对比。

</DiagramSlot>

### 3.2 七层统一入口的代际更迭：为什么现代 K8s 正在用 **`Gateway API`** 取代 **`Ingress`**？

**`Ingress`**（配 Nginx Ingress Controller / APISIX / Envoy）在过去 8 年立下了汗马功劳——用 1 个云 LB + 1 个域名网关，按 `Host` 和 `Path` 转发给上百个后端 `ClusterIP Service`，顺手管好 HTTPS 证书（配合 `cert-manager` 自动续签 Let's Encrypt！）。

**但 `Ingress` 天生设计太简陋，很快在生产里崩成一地鸡毛**：
1. **“注解（Annotations）地狱”**：原生 `Ingress` YAML 连“按 90%/10% 做金丝雀权重切流”“重写路径”“配 CORS”“限流”“转发 gRPC”“配置超时时间”都不支持！各家厂商只能各自定义几百个奇形怪状的 `annotations`（如 `nginx.ingress.kubernetes.io/rewrite-target`）——换个网关全得重写一遍，**彻底丧失可移植性！**
2. **权责混杂不安全**：平台运维管 TLS 证书/监听端口/公网域名，业务开发只管“把 `/order` 指到我的服务”。`Ingress` 把两波人的配置全塞进同一份 YAML 里，业务研发一不小心手滑就把网关 TLS 证书改崩了！
3. **跨命名空间与协议局促**：只专注 HTTP/HTTPS，对原生 TCP/UDP/TLS 透传与 gRPC 支持极其别扭，也不方便不同团队的 Namespace 安全共享同一个网关。

于是 CNCF 正式推出了下一代官方标准——**`Gateway API`**（现已 GA 成为现代云原生标配！注意：著名的 Kubernetes `ingress-nginx` 项目也已进入维护退场轨迹，新建项目应高度关注向 Gateway API / Envoy Gateway / APISIX / Cilium 演进！）。

**`Gateway API` 最绝的设计是“三权分立的角色模型”**：
- **`GatewayClass`**（**基础设施提供商 / 云厂商**管）：定义用哪种网关引擎实现（如 Envoy Gateway、Cilium、Nginx Gateway Fabric、Istio）；
- **`Gateway`**（**平台运维 / SRE** 管）：开哪些公网/内网监听端口（`80`/`443`）、绑哪些 TLS 证书、允许哪些命名空间挂载路由；
- **`HTTPRoute` / `GRPCRoute` / `TCPRoute` / `TLSRoute`**（**各业务研发团队**管）：只管自家业务路径匹配、**原生加权灰度切流（`weight: 90 / 10`）**、Header 染色匹配、请求头改写、超时与重试——**零私有 Annotations！跨命名空间绑定还需显式 `ReferenceGrant` 授权，安全铁桶！**

<DiagramSlot
  id="cn-k8s-net-06-ingress-vs-gateway-api"
  title="从 Ingress（注解爆炸）到现代 Gateway API（三权分立角色模型）"
  type="左右架构演进对比图"
  goal="一图看懂为什么大厂都在淘汰“塞满私有 annotations 的旧 Ingress”，掌握 GatewayClass / Gateway / HTTPRoute 的清晰分工"
>

- **整体布局**：左栏灰色旧版「`Ingress`（单对象全混杂 + 私有注解爆炸）」，右栏绿色现代「`Gateway API`（三层解耦 + 原生强类型字段）」。
- **核心元素与标注**：
  - **左栏**：一个膨胀的 `Ingress` 大方块，里面塞满了 `TLS 证书` + `Host/Path` + 密密麻麻橙色气泡 `nginx.ingress.kubernetes.io/canary-weight`、`proxy-read-timeout`、`rewrite-target`、`grpc-backend`……顶部标痛点：`换引擎全作废！运维与研发改同一份文件互相踩脚！`。
  - **右栏**：自上而下分 3 个泳道角色，各自管 1 个独立 YAML 对象：
    - ① **基础设施团队** → **`GatewayClass`**（选实现引擎：Envoy / Cilium / Istio）；
    - ② **平台运维 / SRE** → **`Gateway`**（管 `:443` 监听器、TLS 证书与域名边界）；
    - ③ **业务研发 A / B** → **`HTTPRoute` / `GRPCRoute`**（各自独立写在自己 Namespace！原生字段写 **`weight: 90 → v1` / `weight: 10 → v2`**、Header 匹配、超时重试；跨 Namespace 访问通过绿色小锁 **`ReferenceGrant`** 显式授权！）。
- **关键流向与高亮**：右栏右侧标出三大红利：「原生支持权重切流 & 镜像流量 / 原生 gRPC·TCP·UDP / 零供应商锁定」。

</DiagramSlot>

## 4. 生产环境高频踩坑与排障实战

### 踩坑 1：集群刚上线很稳，流量一大就随机偶发 **`5 秒` 超时**！
- **根因**：Linux 内核极其著名的 **`conntrack` UDP 竞争丢包 Bug**！一个 Pod 同时发 IPv4 `A` 和 IPv6 `AAAA` 两次 UDP DNS 查询，在多核并发穿过 `iptables DNAT`（`conntrack` 插入）时产生竞争，其中一个 UDP 包被内核静默丢弃——DNS 客户端只能死等整整 **`5 秒`** 超时后才重试！
- **解法**：① 部署 **`NodeLocal DNSCache`**（把 Pod 到 CoreDNS 的 UDP 变成宿主机本地通信或上游 TCP 长连接，彻底绕过 conntrack 竞争！）；② 或者在 `dnsConfig` 里加上 `single-request-reopen`。

### 踩坑 2：`Service` 报 `Connection refused` 或访问没反应，怎么 30 秒定位？
按经典“四查铁律”顺着排，绝不瞎猜：
1. **查 `EndpointSlice` 有没有 IP**：`kubectl get endpointslices -l kubernetes.io/service-name=pay-svc`。如果为空，99% 是 **Service 的 `selector` 标签写错**，或者 Pod 的 **`ReadinessProbe` 没通过**！
2. **查 `targetPort` 对不对**：Service 的 `port` 是暴露给调用方连的，**`targetPort` 必须等于容器进程实际监听的端口**（比如容器监听 `8080`，`targetPort` 写成 `80` 必报拒绝连接）。
3. **查 Pod 监听地址是不是 `127.0.0.1`**：如果代码里写死 `app.listen("127.0.0.1:8080")` 而非 **`0.0.0.0:8080`**，宿主机/别的 Pod 过来的流量绝对连不进去！
4. **查 `NetworkPolicy` 防火墙**：是不是忘了放行 ingress/egress 规则（或者忘了放行去 `kube-system` 53 端口的 DNS 出口流量！）？

### 踩坑 3：配好了 `ClusterIP` 负载均衡，结果 `gRPC` 服务 10 个副本只打爆了 1 个！
- **真相**：`Service` 默认是 **L4 四层（按 TCP 连接）** 分发！gRPC 底层跑在 **HTTP/2 多路复用** 上，客户端只建 1 条长连接就把 10,000 QPS 全塞进这一条管道里，后面 9 个副本躺平摸鱼，第 1 个副本 CPU 100% 打爆！（解决方法：Client-Side LB + `Headless Service` 解析全部 Pod IP，或者上 Envoy / Cilium / Istio 做 **L7 七层逐请求负载均衡**！详见前文 [gRPC 生产级负载均衡实战](/06-rpc-distributed/04-grpc-production-lb)。）

## 5. 选型权衡（Trade-off）与生产实战视角

从生产实战视角看 K8s 网络，核心判断是 **“按规模和内核代际分层选型，别追新也别死守古董”**：
- **CNI 选型**：Linux 内核较新（`5.10+`）的新建大集群或追求极致吞吐/可观测性 → **优先 `Cilium`**（一步到位搞定网络 + `kube-proxy` 替代 + 策略 + Hubble）；老旧内核或团队极度熟悉 BGP 传统排障 → **`Calico`** 依然极其稳健可靠；仅实验/极简测试用 `Flannel`。
- **`kube-proxy` 选型**：超过 500 个 Service 就**坚决告别 `iptables`**，切到 **`IPVS`**（或者用 Cilium eBPF 完全移除 `kube-proxy`）。
- **七层入口选型**：存量历史集群继续稳定维护现有 Ingress 没问题，但**所有新立项集群或网关改造，优先评估 `Gateway API`（搭配 Envoy Gateway / APISIX / Cilium / Istio）**——统一标准、天然支撑灰度切流与 gRPC、权责清晰。

## 6. 常见追问

**第 1 问（Lv1 校招）：“K8s 网络模型必须满足哪三个基本要求？Pod 和 Pod 跨机器是怎么直接通信的？”**
> **参考作答脉络**：三大铁律：Pod 到 Pod 无 NAT 直连、Node 到 Pod 无 NAT 直连、Pod 自己看到的 IP 与外部看到的 IP 完全一致。跨节点通信靠 **CNI 插件**——例如 `Flannel` 用 VXLAN 给原始数据包外加 UDP 信封做 Overlay 隧道透传；`Calico` 用 BGP 把每个节点变成路由器广播 Pod 子网 CIDR 做三层 Underlay 直连（无封包损耗）；现代 `Cilium` 则利用内核 `eBPF` 直接在驱动/TC/Socket 层做高速哈希查表转发。

**第 2 问（Lv1~Lv2）：“`Service` 的 `ClusterIP` 是怎么工作的？`kube-proxy` 的 `iptables` 和 `IPVS` 模式到底差在哪？”**
> **参考作答脉络**：`ClusterIP` 是没有物理网卡承载的虚拟 VIP，靠 `EndpointSlice` 同步健康后端 Pod 列表，再由各节点的 `kube-proxy` 编写内核拦截规则做 DNAT 和负载均衡。**`iptables`** 本质是线性链表，规则过万后匹配复杂度是 `O(N)` 且小改动会触发全量刷表抖动，均衡算法也只有随机概率；**`IPVS`** 基于内核哈希表实现 **`O(1)` 常数级查找**、增量更新不锁表、还原生支持 `rr/lc/wrr/sh` 等丰富算法。顺带补充现代趋势：`Cilium` eBPF 甚至可直接替代 `kube-proxy`。

**第 3 问（Lv2 社招）：“你线上排查过什么棘手的 K8s 网络问题？讲一个真实典型案例。”**
> **参考作答脉络**：直接抛出 **`ndots:5` + `conntrack` UDP 5 秒超时**组合拳！解释 Pod `/etc/resolv.conf` 默认 `ndots:5`，导致请求外部域名 `api.mch.weixin.qq.com`（只有 4 个点）被先后拼上 3~4 个集群内搜索域反复查 `NXDOMAIN`，双栈 A/AAAA 更是放大 8~10 倍压垮 CoreDNS；同时高并发 UDP 撞上 Linux conntrack 竞争丢包会触发 5 秒卡死。解决方案：外部域名末尾加 `.`（FQDN）、下调 `ndots` 至 `2`、并上 `NodeLocal DNSCache` 彻底根治。

**第 4 问（Lv2~Lv3）：“既然 `Service` 已经能做负载均衡了，为什么还要有 `Ingress`，而现在又在推 `Gateway API`？”**
> **参考作答脉络**：`ClusterIP` 只限内网，`NodePort` 暴露高位丑陋端口，`LoadBalancer` 每暴露一个服务买一个云 LB 太烧钱且管不了七层域名/路径和 TLS 终止，所以需要 L7 统一入口 `Ingress`。但 `Ingress` 抽象太弱，灰度权重、限流、重写、gRPC 全靠各家私有 `annotations` 绑定，且运维和研发改同一份 YAML 易踩脚。新一代 **`Gateway API`** 做到了三权分立（`GatewayClass` 归设施方、`Gateway` 归 SRE、`HTTPRoute/GRPCRoute` 归业务团队），原生字段支持权重切流/gRPC，并通过 `ReferenceGrant` 安全管理跨命名空间授权。

**第 5 问（Lv3 资深架构）：“同样用 `Service`，HTTP 短连接分流很均匀，为什么换成 gRPC 后一台 Pod 打爆、其他 Pod 全闲着？”**
> **参考作答脉络**：本质是 **L4（连接级）vs L7（请求级）** 的错位！`kube-proxy` 的 `iptables`/`IPVS` 工作在四层，只在 TCP 三次握手建立连接时挑选一次后端 Pod。而 gRPC 底层基于 HTTP/2 多路复用，所有 RPC 请求长期复用到同一条 TCP 长连接上，导致流量牢牢粘死在一个 Pod。解法是升级到 L7 负载均衡（客户端 LB 配合 `Headless Service` 解析全量 Pod IP，或上 Envoy Gateway / Istio Sidecar / Cilium L7）。
