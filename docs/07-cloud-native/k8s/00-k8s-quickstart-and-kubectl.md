---
title: Kubernetes 零基础动手入门与 kubectl 日常操作速查
description: 从“Compose 只管单机、20 台服务器怎么办”出发，零基础打通 Namespace、Pod、Deployment、Service、Ingress/Gateway 与 Label/Selector 最小闭环，逐行拆解一份 45 行可抄 Deployment+Service YAML，并串讲 kubectl 日常 12 条起手式。
---

# Kubernetes 零基础动手入门与 kubectl 日常操作速查

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [Docker 零基础极速上手与 Compose 实战](/07-cloud-native/docker/00-docker-quickstart-and-compose)（看完本篇再深入 [K8s 控制面与工作节点架构](/07-cloud-native/k8s/01-architecture-and-control-plane)）
> **核心内容**：
> - 为什么有了 `compose.yaml`，公司一上 **20 台服务器** 就必须请出 **Kubernetes（K8s）**？
> - K8s 最核心的最小对象闭环：**`Namespace` → `Pod` → `Deployment` → `Service` → `Ingress / Gateway`**，以及贯穿全局的 **`Label & Selector` 贴标签松耦合哲学**。
> - 逐行读懂一份 **~45 行完整可抄的 `Deployment + Service` YAML**——彻底告别抄模板却不知道 `selector.matchLabels`、`port` 和 `targetPort` 怎么对上的心虚感！
> - 按日常研发/排障顺序掌握 **`kubectl` 12 条起手式**：确认环境、`apply`、`-o wide/yaml`、`describe` 盯底部 `Events`、`logs --previous` 看崩溃遗言、`port-forward` 本地直连集群 DB、`rollout undo` 秒级回滚。

## 0. Compose 很好用，为什么 20 台服务器就哑火了？

上一篇用一份 `compose.yaml`，你在自己电脑上 10 秒拉起了 PostgreSQL + Redis + 后端 API，爽到飞起。

可一旦项目上线到公司生产环境，你手里不再是一台笔记本，而是 **20 台甚至 200 台云服务器**，问题立刻铺天盖地砸过来：
1. `docker compose up -d` 只管**这一台机器**。3 号机器半夜磁盘坏了死机，上面跑的 6 个订单 API 容器全死了，谁自动把它们挪到健康的 7 号机器上救活？
2. 晚高峰订单接口快顶不住了，怎么把 `api` 从 **3 份自动扩成 15 份**，均匀撒在 10 台不同机器上别挤在一台？
3. 明天发 `v2.0` 新版本，怎么做到**一个请求都不丢**地逐个替换？万一刚上线 2 分钟报错飙升，怎么 **5 秒一键回滚** 到 `v1.9`？

这就是 **Kubernetes（简称 `K8s`）** 登场的舞台：它把 20 台分散的服务器拧成一台统一的“**超级虚拟大电脑**”。你再也不用手动 SSH 登录 7 号机器敲 `docker run`，你只需要递给 K8s 一份声明清单说：“**我要 `order-api:v2.0` 永远保持 3 个健康副本，并暴露一个固定内部入口！**”剩下的选机器、拉镜像、死了救活、滚动升级，K8s 全天候替你干！

## 1. 先建最小闭环：K8s 里只需先认识这 6 个核心角色

初学 K8s 最怕一上来被 50 个资源名词吓退。其实日常研发 **90% 的时间只跟 6 个概念打交道**，把它们串成一条清晰的链条，你就入门了：

<DiagramSlot
  id="cn-kqs-01-minimal-object-loop"
  title="K8s 最小核心对象闭环：Namespace / Ingress / Service / Deployment / Pod / Label"
  type="自上而下分层架构图"
  goal="让纯新手一次打通“流量怎么从域名一路精准打进某个 Pod”，并理解为什么需要 Deployment 和 Service 两层抽象"
>

- **整体布局**：整张画布是一个淡蓝色虚线大框，左上角标签 **`Namespace: ecommerce-prod`（逻辑房间隔离，防误删/重名）**。从上往下按流量进入顺序分为四层。
- **核心元素与标注**：
  - **第 1 层：`Ingress / Gateway API`**（公网大门）：域名规则 `api.shop.com/orders → order-svc:80` + HTTPS 证书。
  - **第 2 层：`Service: order-svc`**（固定虚拟 VIP 与内部域名）：恒定地址 `10.96.12.8:80`，内部贴着一块磁铁标签 **`selector: app=order-api`**（标注「就算后端 Pod 天天死掉换新 IP，它永远不动！」）。
  - **第 3 层：`Deployment: order-api`**（包工头 / 副本管家）：写明期望终态 **`replicas: 3`**、`image: my/order-api:v1.0`（标注「少一个就立刻补，升级时优雅滚动替换！」），下方用虚线连着它管辖的 3 个 Pod。
  - **第 4 层：3 个 `Pod`（最小调度单元）**：分散落在 `Node 1`、`Node 2`、`Node 3` 三台机器上；每个 Pod 外壳贴着两张黄色便利贴标签 **`labels: app=order-api, tier=backend`**，内部装有 `order-api` 主容器（带动态 IP 如 `10.244.1.12:8080`）。
- **关键流向与高亮**：用橙色虚线把 `Service` 的 **`selector: app=order-api`** 吸向 3 个 Pod 的 **`labels: app=order-api`**，醒目标注：「松耦合核心哲学——只认标签，不认死 IP！」

</DiagramSlot>

用大白话逐个认个脸熟：

1. **`Namespace`（命名空间 — 逻辑合租房间）**：一个大集群可以同时服务开发、测试、预发、生产或不同部门。建 `dev`、`staging`、`prod` 三个 Namespace，同名资源互不冲突，还能分别限制谁有权限操作哪间屋子、最多能吃多少 CPU 内存。
2. **`Pod`（豆荚 — K8s 调度的最小单位）**：**K8s 不直接调度“裸容器”，而是把容器包进一个“豆荚”叫 Pod。** 绝大多数时候，1 个 Pod 里只放 1 个业务容器（比如你的 `order-api`）；特殊场景下（比如顺带放一个日志采集代理 Sidecar）会把 2 个紧密配合的容器塞进同一个 Pod，它们共享同一张虚拟网卡（可以直接用 `localhost` 聊天！）和同一个生命周期。**记住：Pod 是短命的、随时会死掉重建换新 IP 的！**
3. **`Deployment`（部署控制器 — 不知疲倦的包工头）**：正因为 Pod 随时会死（机器断电、OOM、发版），生产上**绝不会直接裸建一个 Pod**，而是建一个 **`Deployment`**！你告诉它“保持 3 份副本”，它就在后台死盯（底层通过管理 `ReplicaSet`）：少 1 份立刻补，镜像版本改了就按规则“启 1 个新的 → 探针健康了 → 杀 1 个旧的”，零停机完成发版。
4. **`Service`（服务 — 永不换号的固定前台总机）**：3 个 Pod 今天 IP 是 `.11 / .12 / .13`，明天重启全变成 `.24 / .38 / .41`，调用方难道天天改配置？**`Service`** 为这一组 Pod 提供一个**固定不变的虚拟 IP（ClusterIP）和稳定内部域名**（如 `order-svc.ecommerce-prod.svc.cluster.local`），并自动做负载均衡。
5. **`Ingress` / `Gateway API`（公网门卫与路由器）**：`Service` 默认只在集群内网能访问。想让外网用户的浏览器通过 `https://api.shop.com/orders` 进来，就在最外层配 `Ingress`（或新一代更标准强大的 **`Gateway API`**），统一管域名路由、TLS 证书与路径转发。
6. **`Label & Selector`（标签与选择器 — K8s 最精妙的松耦合哲学）**：K8s 故意不把 `Service` 和某个具体 `Pod` 的名字写死绑定！而是给所有 Pod 随手贴上键值对便利贴（`labels`，如 `app: order-api`、`env: prod`、`version: canary`），然后 `Service` 和 `Deployment` 只拿一个选择器（`selector`）去喊：“**所有身上贴着 `app=order-api` 的兄弟都归我管/接流量！**” 你想做灰度切流、按版本摘流量，只要改一下标签，秒级生效，彻底解耦！

## 2. 逐行读懂一份 ~45 行完整可抄的 `Deployment + Service` YAML

别再复制粘贴公司 YAML 时心里发虚了！下面这份文件用一个 `---` 分隔符放进了 **1 个 `Deployment` + 1 个 `Service`**，可以直接丢给任何 K8s 集群运行：

```yaml
# 文件名：order-api.yaml
apiVersion: apps/v1             # ① 资源所属 API 组与版本（Deployment 在 apps/v1）
kind: Deployment                # ② 资源类型：声明一个部署控制器
metadata:                       # ③ 这份对象自身的身份信息
  name: order-api               #    Deployment 名字
  namespace: default            #    放到哪个命名空间（省略则跟当前上下文默认一致）
spec:                           # ④ 期望终态规格（Desired State）
  replicas: 3                   #    我要永远保持 3 个健康 Pod 副本！
  selector:                     #    包工头靠什么标签认领自己的小弟？
    matchLabels:
      app: order-api            #    ⚠️ 铁律 A：必须和下方 template.metadata.labels 完全一致！
  template:                     #    新建 Pod 时照抄的“模具模板”
    metadata:
      labels:
        app: order-api          #    ⚠️ 给每个造出来的 Pod 贴上标签，严丝合缝匹配铁律 A！
        tier: backend
    spec:
      containers:
        - name: api             #    容器名
          image: ghcr.io/demo/order-api:1.0.0   # 生产严禁用 :latest，必须锁版本号！
          ports:
            - containerPort: 8080               # 告知/记录程序实际监听 8080（声明性字段）
          resources:                            # 生产保命护城河：配齐请求与上限！
            requests:
              cpu: "100m"       #    最少预留 0.1 核（调度器据此选机器）
              memory: "128Mi"
            limits:
              cpu: "500m"       #    最多允许吃 0.5 核
              memory: "256Mi"   #    超 256Mi 会被内核强杀（OOMKilled）
          readinessProbe:       #    就绪探针：返回 200 才让 Service 把流量放进来！
            httpGet:
              path: /healthz
              port: 8080
            initialDelaySeconds: 5
            periodSeconds: 5
---
apiVersion: v1                  # Core 核心组的 Service 写法就是 v1
kind: Service
metadata:
  name: order-svc               # 集群内其他服务直接请求 http://order-svc/xxx
  namespace: default
spec:
  type: ClusterIP               # 默认类型：仅集群内网可访问（临时暴露外网调试可用 NodePort/LoadBalancer）
  selector:
    app: order-api              # ⚠️ 铁律 B：靠同一张标签吸住上面那 3 个 Pod！
  ports:
    - name: http
      port: 80                  # Service 对外暴露的固定“前门端口”（调用方访问 order-svc:80）
      targetPort: 8080          # 转发到 Pod 容器内部真正监听的端口（必须对上程序真实端口！）
```

<DiagramSlot
  id="cn-kqs-02-yaml-anatomy"
  title="一眼看透 YAML 两大命门：Label 对齐铁律与 port / targetPort 映射"
  type="代码连线标注图"
  goal="帮零基础读者彻底消灭“YAML 写完 Service 访问不通”和“API Server 拒收 selector 不匹配”两大入门卡点"
>

- **整体布局**：左栏简明展示 `Deployment` 核心三块（`selector.matchLabels`、`template.metadata.labels`、`containerPort: 8080`），右栏展示 `Service` 核心两块（`selector`、`port: 80` → `targetPort: 8080`），顶部加一条黄金骨架条：`apiVersion + kind + metadata + spec`。
- **核心元素与标注**：
  - **绿色连线 ①（标签对齐双锁）**：`Deployment.selector.matchLabels (app: order-api)` ↔ `Pod template.metadata.labels (app: order-api)` ↔ `Service.selector (app: order-api)`。旁边加红字警告：「任何一处少个字母 → 包工头不认儿子 / Service 背后 Endpoints 为空、流量全 503！」
  - **蓝色流量折线 ②（端口接力）**：`集群内调用方请求 http://order-svc:80` → 命中 `Service.port: 80`（对外门牌）→ 自动翻译转发到 **`Service.targetPort: 8080`** → 精准砸进 `Pod 容器内监听的 8080`！（若配 `NodePort`，最外侧再多一段 `NodeIP:30080 → Service.port: 80`。）
- **关键流向与高亮**：右下角加提示条：「记住这 4 行黄金顶层键 `apiVersion / kind / metadata / spec`，你就已经能读懂 K8s 99% 的任何 YAML！」

</DiagramSlot>

记住两个刚写 YAML 时值千金的冷知识：
- **`containerPort` 只是“备忘录”**：即使你不写它，容器照样在监听 `8080`；真正决定流量往哪转发的是 `Service` 里的 **`targetPort`**（和你的程序代码实际监听的端口）。
- **生产 YAML 绝不偷懒省略 `resources` 和 `readinessProbe`**：不写 `readinessProbe`，新 Pod 刚启动 0.1 秒、Spring/连接池还没初始化完，Service 就傻乎乎把用户请求砸过来，每次发版必报一波 502；不写 `requests/limits`，一个失控服务能把整台宿主机内存吃干拖死所有邻居！

## 3. `kubectl` 日常 12 条起手式：从上线到救火一条龙

`kubectl` 就是你跟 K8s 大脑对话的遥控器。按每天上班真实操作顺序记住这 **12 条起手式**，足以让你在第一天入职就从容干活！

### 阶段 A：动手前先保命（命令 ①）

```bash
# ① 【保命第一条！】永远先看一眼你当前连的是 dev 还是 prod 集群，防止手抖删错生产！
kubectl config current-context
```

### 阶段 B：把 YAML 交上去、盯状态（命令 ②~④）

```bash
# ② 声明式应用配置：资源不存在就创建，已存在就智能比对更新（团队首选，别用 create！）
kubectl apply -f order-api.yaml

# ③ 查看 Pod 列表并带上所在节点名与 Pod IP（-n 指定命名空间，-A 看全集群，-w 持续盯刷新）
kubectl get pods -n default -o wide

# ④ 把集群里真实运行生效的完整 YAML 导出来看（常用于比对线上到底跑着哪个镜像/配置）
kubectl get deploy order-api -o yaml
```

### 阶段 C：Pod 挂了、起不来、接口报错怎么查？（命令 ⑤~⑨）

```bash
# ⑤ 【排障王炸！】看对象全貌，尤其是最底部的 Events 案发现场记录（镜像拉取失败/探针挂/调度失败全写在这！）
kubectl describe pod order-api-7f8b9c6d4-xk2pq

# ⑥ 实时跟踪运行中 Pod 的标准输出日志（-f 滚动，--tail 100 先看最后 100 行；多容器时加 -c 容器名）
kubectl logs -f --tail 100 order-api-7f8b9c6d4-xk2pq

# ⑦ 【看崩溃前遗言神器！】Pod 无限重启（CrashLoopBackOff）时，看“上一条命”挂掉前的最后日志！
kubectl logs --previous order-api-7f8b9c6d4-xk2pq

# ⑧ 钻进运行中的 Pod 容器里排查环境变量、网络连通性（注意双横杠 -- 分隔 kubectl 参数和容器命令）
kubectl exec -it order-api-7f8b9c6d4-xk2pq -- sh

# ⑨ 【本地开发神器！】把集群内网 DB/Redis/内部服务端口映射回自己笔记本，免开公网端口安全调试！
kubectl port-forward svc/postgres 5432:5432
```

> **为什么新手总查不到崩溃原因？** 因为他只敲 `kubectl logs`，看到的却是**刚重启 1 秒、还没来得及打日志的空容器**！加上 **`--previous`**，上一任死掉进程留下的 OOM / 空指针 / 连不上 DB 的完整报错立刻原形毕露！

<DiagramSlot
  id="cn-kqs-03-kubectl-debug-flow"
  title="Pod 出事三分钟排查决策流：get → describe → logs --previous"
  type="故障排查流程图"
  goal="帮新手遇到 Pending、ImagePullBackOff、CrashLoopBackOff 时不再盲猜，3 步精准锁定根因"
>

- **整体布局**：从左到右横向排查流水线，起点是红框 `kubectl get pods 发现异常状态！`。
- **核心元素与标注**：
  - 节点 ①：查看 `STATUS` 列，分出 3 条分支：
    - `Pending`（卡在调度/排队）→ 指向 **`kubectl describe pod`** 底部的 **`Events`**（标注「常见根因：CPU/内存不足、无匹配节点、PVC 挂不上」）。
    - `ImagePullBackOff`（拉镜像失败）→ 指向 **`describe`** 底部 `Events`（标注「常见根因：镜像名/标签拼错、缺私有仓库拉取密钥 imagePullSecrets」）。
    - `CrashLoopBackOff` / `Error`（启完又死）→ 指向 **`kubectl logs --previous`**（标注「常见根因：代码启动抛异常、漏配环境变量、OOMKilled 退出码 137」）。
  - 节点 ②：若 Pod 是 `Running` 却连不上 `Service` → 虚线指向 `describe svc order-svc` 检查 **`Endpoints`**（标注「若为 `<none>`，99% 是 `selector` 标签没对上 Pod！」）。
- **关键流向与高亮**：底部绿色提示条：「记住口诀：**看状态用 `get`，查死因看 `describe Events`，看遗言加 `logs --previous`！**」

</DiagramSlot>

### 阶段 D：扩缩容、发版验收与秒级回滚（命令 ⑩~⑫）

```bash
# ⑩ 手动应急扩缩容（流量突然暴涨先顶住！）
kubectl scale deploy/order-api --replicas=6

# ⑪ 实时盯着滚动更新进度，直到所有新副本都 Ready
kubectl rollout status deploy/order-api

# ⑫ 发版翻车救命按钮！一键秒级回滚到上一个 Deployment 历史版本
kubectl rollout undo deploy/order-api
```

另外顺手记三个每天都在用的偷懒/收尾绝招：
- **不想手背 YAML 模板？** 用 `--dry-run=client -o yaml` 让 `kubectl` 免费帮你打印干净的骨架，重定向进文件再微调：`kubectl create deploy order-api --image=nginx:1.27 --dry-run=client -o yaml > app.yaml`（**零风险，完全不改动集群！**）。
- **常用资源短名缩写**：`pods`→`po`、`services`→`svc`、`deployments`→`deploy`、`namespaces`→`ns`、`configmaps`→`cm`、`nodes`→`no`。老工程师敲 `kubectl get po,svc -n prod` 飞快就是靠它。
- **清理与事件回溯**：删除资源用 `kubectl delete -f order-api.yaml`；想知道整个 Namespace 最近 10 分钟发生了什么异常，跑 `kubectl get events --sort-by=.lastTimestamp`。

<DiagramSlot
  id="cn-kqs-04-rollout-and-undo"
  title="滚动更新与一键回滚：为什么发新版时线上用户零感知？"
  type="时间轴演进图"
  goal="一眼看懂 Deployment 如何通过 ReplicaSet 实现「起新验活再杀旧」和 rollout undo 秒级止血"
>

- **整体布局**：从左到右 4 个时间切片，展示 `Deployment: order-api (replicas: 3)` 底层管理 `ReplicaSet v1`（蓝）与 `ReplicaSet v2`（绿）。
- **核心元素与标注**：
  - **T0（稳态 v1）**：`RS-v1: 3 个蓝 Pod（Ready）`，`RS-v2: 0`。
  - **T1（`apply` 切到 v2）**：先创建 `1 个绿 Pod`（标「等待 readinessProbe 返回 200…」），此时 3 个蓝 Pod 稳稳承接全部 100% 流量！
  - **T2（逐步替换）**：绿 Pod 就绪后，杀掉 1 个蓝 Pod，再起第 2 个绿 Pod（标「`maxUnavailable` / `maxSurge` 控制替换步幅，总有健康副本扛流量！」）。
  - **T3（翻车止血分支）**：红色虚线箭头标 **`kubectl rollout undo`**——立刻逆向把 `RS-v1` 从 0 拉回 3，把带 Bug 的 `RS-v2` 缩回 0（因为老 ReplicaSet 一直被历史保留！）。
- **关键流向与高亮**：底部醒目标注：「`rollout undo` 之所以只需几秒，是因为老版本 ReplicaSet 的定义本来就安静躺在集群历史里！」

</DiagramSlot>

### 3.1 补齐公网最后一公里：一份 15 行最小 `Ingress` 路由示例

上面我们搭好了 `Deployment`（管副本）+ `Service`（固定内网总机）。如果想让外网用户直接访问 `https://api.shop.com/orders`，就在前面再接一份 **`Ingress`**（说明：现代云原生正在平滑向更规范的 **Gateway API** 演进，详见 [K8s 网络深度拆解](/07-cloud-native/k8s/03-networking-service-ingress)，但在大量现有集群中 `Ingress` 依然最常见）：

```yaml
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: order-ingress
  namespace: default
spec:
  ingressClassName: nginx          # 由集群里的 Nginx/Traefik 等 Ingress Controller 真正执行转发
  tls:
    - hosts: ["api.shop.com"]
      secretName: shop-tls-cert    # 提前存好的 HTTPS 证书 Secret
  rules:
    - host: api.shop.com
      http:
        paths:
          - path: /orders
            pathType: Prefix
            backend:
              service:
                name: order-svc    # 精准衔接上面定义的 Service 名称与 port: 80！
                port:
                  number: 80
```

到此，整条 **`用户浏览器 HTTPS → Ingress → Service (order-svc:80) → 标签 selector 匹配 → Pod (8080)`** 的完整流量闭环，你已经亲手全部打通了！

## 4. 新手极易踩坑与生产安全红线

1. **只用 `kubectl get pods` 却忘了加 `-n`**：新手惊呼“我刚部署完的东西怎么全没了？！”——其实只是你当前上下文默认盯着 `default`，而对象部署在 `dev` 或 `prod` 命名空间里。排查先加 `-n 目标命名空间` 或直接 `-A` 全局搜一眼。
2. **线上直接用 `kubectl edit` 改完不回写 Git 仓库**：半夜救火临时改了内存上限确实快，但第二天 CI/CD 或 ArgoCD 一重新同步，线上修改瞬间被 Git 里的旧 YAML 覆盖，**故障原地复发**！正规流程永远是改 YAML 走 Git 提交 + `apply`（即 GitOps，详见 [Terraform / Helm / ArgoCD](/07-cloud-native/ecosystem/03-terraform-helm-argocd)）。
3. **镜像标签写死 `:latest`**：你以为发新版重打了个 `:latest`，结果 K8s 发现节点上缓存里已经有叫 `:latest` 的老镜像（加上默认策略），根本没拉你新代码——更惨的是回滚时连“上个版本是什么”都说不清楚！**生产镜像必须用不可变版本号（如 `:v1.4.2` 或 Git Commit SHA）**。
4. **给 `Service` 配错 `selector`，导致访问永远 502/超时**：排障第一时间敲 `kubectl get endpoints order-svc`（或新版 `endpointslices`——**`Endpoints` 就是 Service 背后实际匹配并登记到的后端健康 Pod IP 名单**），只要发现背后是空的 `<none>`，立刻回头核对标签拼写！
5. **在生产执行危险操作前忘看 `current-context`**：真实业界出现过不止一次“工程师以为自己在删测试库，敲完 `kubectl delete` 抬头一看连着的是 `prod`”。强烈建议终端装个 **`kubectx` / `kubens`**（快速切换不同 K8s 集群上下文和默认命名空间的开源小工具）或把生产集群提示符染成醒目大红色！

<DiagramSlot
  id="cn-kqs-05-service-port-vs-compose"
  title="心智平滑升级：从单机 Docker Compose 到集群 Kubernetes 的一一映射"
  type="左右概念映射对照图"
  goal="让刚学完 Compose 的读者瞬间迁移全部已有直觉，实现零门槛跨入 K8s"
>

- **整体布局**：左栏灰色/蓝色「单机世界：Docker Compose」，右栏深蓝/绿色「集群世界：Kubernetes」，5 条横向箭头一一对应。
- **核心元素与标注**：
  - `1 个容器（service 实例）` → `Pod`（最小调度单元，可含 1+ 紧密协同容器）
  - `compose.yaml 中的某个 service + scale` → `Deployment`（多节点副本托管 + 滚动升级 + 自愈）
  - `自定义桥接网络 DNS 服务名` → `Service`（固定 ClusterIP + 内部域名 + Label 动态负载均衡）
  - `ports: "80:8080" 对外暴露` → `Ingress / Gateway API`（七层域名路由 + TLS 证书卸载）
  - `docker compose up -d` → `kubectl apply -f`（声明式递交终态给控制面）
- **关键流向与高亮**：顶部醒目标注：「K8s 没有推翻 Docker，它只是把你单机干的事，升级成了 1,000 台机器自动容灾的分布式版本！」

</DiagramSlot>

## 5. 常见追问

**第 1 问（校招启蒙）：你平时用 K8s 部署过服务吗？说说 `Pod`、`Deployment`、`Service` 三者是什么关系？**
- **实战答法**：“它们是层层托管的关系。**`Pod`** 是 K8s 调度的最小单位，通常包着 1 个业务容器，但它随时可能因节点故障或发版死掉重建换 IP；所以生产上用 **`Deployment`** 当包工头管着一组 Pod，保证副本数量恒定、支持滚动更新和一键回滚；因为 Pod IP 天天变，调用方不能记死 IP，所以再用 **`Service`** 提供固定虚拟 IP 和内部域名，并通过 **`Label & Selector`** 贴标签动态把流量负载均衡给健康的 Pod。”

**第 2 问（校招夯基）：YAML 里 `Service` 的 `port`、`targetPort` 和 `nodePort` 分别是干嘛的？`containerPort` 漏写会怎样？**
- **实战答法**：“顺着请求流向记最清楚：外部测试访问节点机器的 `NodeIP:nodePort`（例如 `30080`），转到 `Service` 的对外端口 `port`（例如 `80`，集群内服务直接访问这个），再转到真正落进 Pod 容器监听的 `targetPort`（例如 `8080`）。至于 Pod 里的 `containerPort` 主要是声明和文档提示作用，漏写本身不会阻断端口监听，但写清它能让 YAML 可读性和后续引用更规范。”

**第 3 问（社招入门）：一个 Pod 突然变成 `CrashLoopBackOff`，你登录终端后按什么顺序排查？**
- **实战答法**：“先确认当前 `kubectl config current-context` 别连错环境；接着看三板斧：第一，跑 `kubectl describe pod <name>` 重点盯底部 **`Events`**，看是不是被 OOMKilled（退出码 137）、探针连续失败或挂载异常；第二，跑 **`kubectl logs --previous <name>`** 看上一次崩溃退出前留下的真实报错栈（直接 `logs` 往往只能看到新重启容器的空日志）；第三，如果问题出在依赖连不上，就用 `kubectl get endpoints` 检查后端标签是否对齐，或用 `exec -it` 进容器验证 DNS 和网络连通性。”

**第 4 问（社招进阶）：如果刚发完一版 `v2.0` 发现线上错误率飙升，你用 `kubectl` 最快怎么止血？后续又该如何进一步看清 K8s 底层？**
- **实战答法**：“第一秒直接 **`kubectl rollout undo deploy/order-api`** 回滚到上一个已验证的 ReplicaSet，通常几秒~十几秒就能把流量切回老版本止血，然后再慢慢查 `v2.0` 日志根因；同时要确保平时镜像禁止用 `:latest` 且配齐 `readinessProbe` 防止带病流量进来。再往底层走，就要理解我们递交的这份 YAML 是怎么经过 `kube-apiserver → etcd → scheduler → controller-manager → kubelet → containerd` 完成真正调谐与拉起的。”

---

**下一篇直达**：恭喜你已经拿到云原生世界的“驾驶证”！现在掀开引擎盖，进入真正的面试深水区：[为什么现代大厂都在用 K8s？控制面与工作节点全景架构](/07-cloud-native/k8s/01-architecture-and-control-plane)，继续通关 [核心工作负载与配置管理](/07-cloud-native/k8s/02-workloads-and-config)、[K8s 网络深度拆解](/07-cloud-native/k8s/03-networking-service-ingress) 与 [零停机优雅停机和排障手册](/07-cloud-native/k8s/04-scheduling-zero-downtime-debug)！
