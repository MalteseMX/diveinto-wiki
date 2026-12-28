---
title: 生产级 Dockerfile 多阶段瘦身构建、容器网络模式与持久化存储
description: 从写出 1.2GB 臃肿且不安全的玩具镜像，演进到 15MB 极简生产级 Dockerfile（层缓存顺序、多阶段构建、非 root 与 PID 1 信号/僵尸进程坑），并深度拆解 Docker 4 大网络模式（veth pair + docker0 + NAT）与 Volume 数据持久化选型。
---

# 生产级 Dockerfile 多阶段瘦身构建、容器网络模式与持久化存储

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [01 容器根本不是轻量虚拟机](/07-cloud-native/docker/01-container-internals) 与 [04 TCP/IP 与 HTTP 演进全景](/01-cs-fundamentals/09-tcp-and-http-evolution)
> **核心内容**：
> - 怎么把一个 800MB~1.2GB 的臃肿玩具镜像，靠**多阶段构建（Multi-stage Build）** 和精简运行时瘦身到 **15MB~25MB**（Go）/ **精简 JRE**（Java），并且 CI 构建速度暴涨 10 倍？
> - 为什么发版时容器每次都要死等整整 **10 秒** 才退出，还留下一堆杀不死的僵尸进程（`<defunct>`）？`CMD` / `ENTRYPOINT` 的 Shell 写法和 Exec 写法、`PID 1` 特殊契约与 `tini` 到底藏着什么暗坑？
> - 容器的 4 种网络模式（`bridge` / `host` / `none` / `container`）怎么选？数据包到底怎么穿过 `eth0 → veth pair → docker0 → iptables NAT` 走上公网？
> - 为什么容器重启数据还在、**删掉重建数据却灰飞烟灭**？`Volume`、`Bind Mount` 与 `tmpfs` 的生产选型边界与容器安全加固铁律是什么？

## 0. 一个“能跑就行”的 Dockerfile 能捅出多少娄子？

上一篇我们拆穿了容器的内核本质，这一篇来解决**日常开发和生产上线最容易翻车的三件事：怎么造镜像、怎么连网络、怎么存数据**。

刚学会 Docker 的新手，往往兴高采烈写出下面这份“看起来完全能跑”的 Go 服务 `Dockerfile`：

```dockerfile
# ⚠️ 反面教材：千万别把这份 Dockerfile 推到生产！
FROM golang:1.27
WORKDIR /app
COPY . .
RUN go build -o server .
CMD go run . || ./server
```

它确实在本地跑起来了，可一进公司生产流水线，立刻炸出 **6 个致命事故**：
1. **镜像高达 ~1GB**：把整套 Go 编译器、标准库源码、系统工具全打包上了线上——推送拉取慢成蜗牛，K8s 扩容多等 30 秒，而且黑客一旦 RCE 进来，`curl`、`apt`、`gcc`、`bash` 武器库一应俱全！
2. **改一行注释全量重新编译**：`COPY . .` 放在前面，缓存层每次全失效，CI 排队排到下班。
3. **打包进了 `.git` 和本地 `.env` 密钥**：没有 `.dockerignore`，机密凭证直接刻进公开镜像层里！
4. **默认 `root` 身份裸奔**：正如我们实跑 `redis:7.4-alpine` 看到的默认 `uid=0(root)`，应用有漏洞直接获得容器内最高权限。
5. **发版必卡死 10 秒强杀**：`CMD` 用了 Shell 字符串形式，进程 **PID 1** 是 `/bin/sh -c`，根本不把 `SIGTERM` 转发给你的 `server`，优雅停机彻底废掉！
6. **数据写死在容器里 + 端口满天飞**：哪天一重新部署，上传的用户头像全没了。

一句话记住本篇核心心法：**生产级镜像的追求只有 4 个字——小、快、净、稳（体积最小、缓存最快、无多余工具与 root 权限、信号与退出语义正确）；容器本身永远是“阅后即焚”的无状态宠物，网络靠虚拟网线桥接，状态必须外挂持久化卷。**

## 1. 生产级 Dockerfile 黄金规范：从 1GB 瘦身到 20MB 的完整推演

### 1.1 第一步：利用镜像层缓存（Layer Cache）让 CI 快 10 倍

还记得上一篇的 `OverlayFS` 吗？`Dockerfile` 里几乎每一条 `FROM` / `RUN` / `COPY` / `ADD` 指令都会生成一层只读快照。Docker 构建引擎（如今默认是更强的 **BuildKit**）遵循一条死规则：**从上往下逐层比对缓存；只要某一层的输入变了，它和它后面所有的层缓存瞬间全部报废！**

所以黄金铁律只有一句：**把变动最慢的层放最上面，变动最快的业务代码放最下面！**（依赖清单先拷 → 先装依赖 → 最后再 `COPY` 业务代码！）

<DiagramSlot
  id="cn-dfile-01-layer-cache-order"
  title="Dockerfile 层缓存命中 vs 失效雪崩：改一行代码为何差出 10 倍构建耗时"
  type="左右分层缓存对比图"
  goal="帮新手秒懂“先 COPY 依赖清单、再装依赖、最后 COPY 源码”背后的缓存链失效原理"
>

- **整体布局**：左右两列纵向堆叠方块。左列红题「错误顺序（缓存雪崩）」，右列绿题「正确顺序（精准命中）」。两列顶部均标本次改动事件：`仅修改 src/order.go 第 12 行`。
- **核心元素与标注**：
  - **左列**：Layer 1 `FROM golang:1.27`（绿勾 HIT）→ Layer 2 **`COPY . .`**（红叉 **MISS！`order.go` 变了**）→ Layer 3 `RUN go mod download`（红叉 **连带失效，重新下载 200MB 依赖！耗时 90s**）→ Layer 4 `RUN go build`（红叉重新编译）。
  - **右列**：Layer 1 `FROM golang:1.27`（绿勾 HIT）→ Layer 2 **`COPY go.mod go.sum ./`**（绿勾 **HIT！依赖清单没变**）→ Layer 3 `RUN go mod download`（绿勾 **HIT！0 秒直接复用缓存**，加蓝标提示：`也可配合 BuildKit --mount=type=cache 缓存模块目录`）→ Layer 4 `COPY . .`（黄/红 MISS，仅拷贝改动源码）→ Layer 5 `RUN go build`（增量/秒级编译，耗时 3s）。
- **关键流向与高亮**：在左列 Layer 2 处画一道红色断崖线标注「一处改动，整条下链雪崩！」；在右列 Layer 3 与 Layer 4 之间画绿色分水岭标注「不变依赖与高频源码彻底解耦」。

</DiagramSlot>

顺手写好 **`.dockerignore`**（和 `.gitignore` 同理，把 `.git`、`node_modules`、`target`、`.env`、`*.log`、`docs` 全挡在构建上下文之外），避免每次 `docker build` 都往构建守护进程传输几个 GB 的垃圾文件！

### 1.2 第二步：多阶段构建（Multi-stage Build）—— 造完房子把脚手架扔掉！

想想一个最朴素的逻辑：**我编译 Go / Java / Rust / React 代码时，确实需要编译器、Node.js、Maven、JDK 源码这些庞然大物；但程序已经编译成二进制 `.jar` / 静态可执行文件 / 静态 `dist/` 了，线上跑的时候还要编译器干嘛？！**

**多阶段构建（Multi-stage Build）** 允许你在**同一个 `Dockerfile`** 里写多个 `FROM` 阶段：前一个阶段（`builder`）放心装全套编译器大干快上，后一个阶段（生产运行阶段）换一个**极简空底座**，只用 `COPY --from=builder` 把最终成品文件“镊子夹出来”！脚手架和源码原地销毁！

<DiagramSlot
  id="cn-dfile-02-multistage-build"
  title="多阶段构建（Multi-stage Build）瘦身魔法：把编译器留在上一阶段"
  type="双阶段流水线瘦身图"
  goal="直观看到 Go 800MB+ 如何压缩成 15~20MB，以及 Java/前端各自的生产级瘦身套路"
>

- **整体布局**：画布从左到右分为「阶段 1：构建期（builder 仓库）」（大而厚实的灰色虚线箱）与「阶段 2：运行期（最终生产镜像）」（小而精致的绿色实线箱），中间只伸出 **1 条极细的绿色传送管** 标注 `COPY --from=builder`。
- **核心元素与标注**：
  - **阶段 1（builder，构建完即丢弃，不进最终镜像）**：包含 `golang:1.27` / `eclipse-temurin:25-jdk` / `node:22`、`go.mod`/`pom.xml`/`package.json`、源代码、编译器、中间缓存。体积标签红底白字 **`~850MB ~ 1.2GB`**。
  - **绿色传送管**：只搬运极简成品——Go 仅拷贝 **`/out/server` 静态二进制**；Java 仅拷贝 **`app.jar` + `jlink` 裁剪出的最小 JRE**（或分层 jar）；前端仅拷贝 **`/app/dist` 静态产物**。
  - **阶段 2（最终镜像，推送至镜像仓库并拉上 K8s）**：
    - Go → `gcr.io/distroless/static-debian12:nonroot` 或 `alpine:3.21`（体积 **`~15MB ~ 20MB`**，**无 shell、无包管理器！**）
    - Java → 裁剪版 JRE / `distroless/java` 或 `alpine` 精简 JRE（体积 **`~110MB ~ 180MB`**）
    - 前端 → `nginx:1.27-alpine`（体积 **`~45MB`**）
- **关键流向与高亮**：把左侧大箱底部画个红色垃圾桶标签「不会进入最终镜像、不占仓库流量、不留攻击武器」；在右侧小箱旁标出三大红利：「拉取快 20 倍 / 攻击面剧减 / 镜像安全扫描漏洞归零」。

</DiagramSlot>

#### 生产级 Go Dockerfile 终极模板（直接抄去用）

```dockerfile
# syntax=docker/dockerfile:1
# ==================== 阶段 1：构建阶段 ====================
FROM golang:1.27-alpine AS builder
WORKDIR /src

# ① 先拷贝依赖清单，最大化命中缓存层
COPY go.mod go.sum ./
# 利用 BuildKit 缓存挂载，避免每次重下模块（缓存不写入镜像层！）
RUN --mount=type=cache,target=/go/pkg/mod \
    go mod download

# ② 再拷贝业务源码并静态编译（CGO_ENABLED=0 摆脱动态库依赖）
COPY . .
RUN --mount=type=cache,target=/go/pkg/mod \
    --mount=type=cache,target=/root/.cache/go-build \
    CGO_ENABLED=0 GOOS=linux go build \
    -trimpath -ldflags="-s -w" -o /out/server ./cmd/server

# ==================== 阶段 2：极简安全运行阶段 ====================
# distroless 镜像没有 shell、没有 apk/apt，默认内置非 root 用户 nonroot (UID 65532)
FROM gcr.io/distroless/static-debian12:nonroot
WORKDIR /app

COPY --from=builder --chown=nonroot:nonroot /out/server /app/server
# （若需调用外部 HTTPS 接口，distroless 已内置根证书 CA，无需手装）

USER nonroot:nonroot
EXPOSE 8080
# ③ 必须是 Exec JSON 数组形式！让 /app/server 直接成为 PID 1 接收 SIGTERM
ENTRYPOINT ["/app/server"]
```

#### Java（Spring Boot 3 / JDK 25）瘦身核心套路

Go 可以压到 20MB 是因为静态编译无虚拟机；Java 要带 JVM，但同样别傻乎乎用 `jdk` 完整开发镜像跑生产：
1. **JDK → JRE 或 `jlink` 自定义最小运行时**：JDK 带了 `javac`、`javap`、调试器和文档，占几百 MB；生产只需要用 **`jlink`** 按 `jdeps` 分析出的实际依赖模块（如 `java.base,java.logging,java.sql,java.net.http...`）裁剪出一套仅 **40MB~70MB** 的迷你 JRE，再叠加 `debian-slim` 或 `alpine`（注意 Alpine 用的是 **`musl libc`** 极简 C 语言运行库而非常见发行版的 **`glibc`**，部分通过 **`JNI`**［Java Native Interface，Java 调用底层 C/C++ 本地动态库的桥梁］封装的压缩或加密组件在上面可能报错不兼容，**求稳优先 `debian-slim` 或 `distroless`**）。
2. **Spring Boot 分层 JAR（Layered JAR）**：依赖包（几十上百 MB）几乎不变，业务类（几百 KB）天天改。用 `java -Djarmode=tools -jar app.jar extract --layers` 把 `dependencies`、`spring-boot-loader`、`snapshot-dependencies`、`application` 拆成 4 层分别 `COPY`，每次发版只推最后那几百 KB 的 `application` 层，拉取镜像瞬间完成！

> **顺手提醒一个镜像层“假瘦身”大坑**：有人在 Dockerfile 里先 `RUN apt-get install xxx`（生成层 1，+200MB），然后在下一行写 `RUN rm -rf /var/cache/apt/*`（生成层 2）。**最终体积根本不会减少半个字节！** 因为层 1 是只读快照，层 2 只是用 `whiteout` 遮罩把文件“藏起来了”，那 200MB 垃圾依然死死躺在层 1 里！**必须用 `&&` 合并进同一条 `RUN` 指令里清理！**

### 1.3 第三步：`PID 1` 的隐秘契约 —— 为什么发版卡死 10 秒还满地僵尸进程？

写好极简镜像后，90% 的中级工程师依然会栽在 `CMD` / `ENTRYPOINT` 上。这背后是 Linux 内核赋予 **1 号进程（`PID 1`）** 的两条特殊“皇帝待遇”：

1. **信号特权（不自动触发默认死刑）**：对普通进程（比如 `PID 42`），收到 `SIGTERM (15)` 或 `SIGINT (2)` 会立刻触发系统默认动作——退出或被应用捕获优雅停机。但对 **`PID 1`**，Linux 内核认为“你是整个系统的祖宗，万一误发信号杀了你，系统就崩了！”，所以**如果 `PID 1` 没有显式注册自己的信号处理函数（Signal Handler），内核会直接忽略 `SIGTERM`！**
   - 当你写成 **Shell 形式**：`CMD java -jar app.jar` 或 `CMD ./server` 时，Docker 实际偷偷把命令包成了 **`/bin/sh -c "java -jar app.jar"`**！此时 **`PID 1` 是 `/bin/sh`**，你的 Java/Go 程序只是个子进程（比如 `PID 7`）。
   - 执行 `docker stop`（或 K8s 滚动发版）时，系统发 `SIGTERM` 给 `PID 1`（`sh`），**`sh` 默认根本不转发信号给子进程**！你的应用毫不知情继续接流量，苦等整整 **10 秒**（Docker 默认宽限期，K8s 默认 30 秒）后，内核忍无可忍发来 **`SIGKILL (9)`** 一刀砍死，所有正在处理的请求全部报错 `502`！
2. **孤儿收养与僵尸进程收割（Reaping Zombies）**：在 Linux 中，任何子进程死后，如果它的父进程没调 `wait()`/`waitpid()` 帮它收尸，它就会变成 **`Z` 状态的僵尸进程（`<defunct>`）**，白白占着内核进程表 PID 号（终究会把 PID 池耗尽！）。普通父进程死了，它留下的孤儿进程会被自动“过继”给 `PID 1`——**如果容器里的 `PID 1` 是你自己的业务程序（比如某个没写收割循环的 Node/Python/Shell 脚本），它根本不管这些过继来的死孩子，容器跑两周满屏都是 `<defunct>`！**

<DiagramSlot
  id="cn-dfile-03-pid1-signal-zombie"
  title="PID 1 特殊契约：Shell-form 吞掉 SIGTERM 卡死 10 秒 vs Exec-form / tini 优雅转发与收尸"
  type="双轨时序故障对比图"
  goal="彻底讲清为何 Dockerfile 必须用 Exec JSON 数组形式，以及多进程/会 fork 子进程的容器为何必须加 tini"
>

- **整体布局**：上下两条横向对比带。上轨红标「反面教材：Shell-form (`CMD java -jar app.jar`)」，下轨绿标「生产正解：Exec-form + `tini`（`ENTRYPOINT ["/sbin/tini", "--", "java", ...]`）」。
- **核心元素与标注**：
  - **上轨**：`docker stop` 发出 `SIGTERM (15)` → 击中 **`PID 1: /bin/sh -c`**（画一道红墙挡住信号：`sh 不转发信号！`）→ 下方子进程 `PID 7: java` 一脸懵继续干活 → 时间轴拖出长长红色等待条 **`干等 10s (Docker) / 30s (K8s)`** → 红色闪电 **`SIGKILL (9)` 强杀！正在执行的支付请求瞬间 502！** 右下角画三个灰色小鬼标注「子进程退出无人 `wait()` → 变 `<defunct>` 僵尸进程」。
  - **下轨**：`docker stop` 发出 `SIGTERM (15)` → 击中 **`PID 1: tini`（极简 init 进程）** → 绿箭头**瞬间（`<1ms`）透传 `SIGTERM` 给业务进程 `PID 7`** → 业务优雅停止接新流量、处理完在途请求、关闭数据库连接 → **`0.8s` 干净退出 `Exit 0`！** 右下角绿标：「`tini` 持续调用 `waitpid()` 自动收割所有孤儿僵尸进程」。
- **关键流向与高亮**：旁注提示：「`docker run --init` 或 `ENTRYPOINT` 显式引入 `tini` 即可零成本解决（Go 单二进制不 fork 外部子进程且自己监听 `signal.Notify` 时，直接用 Exec-form 即可）」。

</DiagramSlot>

- **黄金规则 1**：`ENTRYPOINT` 和 `CMD` **永远用 Exec JSON 数组形式**（如 `ENTRYPOINT ["/app/server"]`），绝不用纯字符串 Shell 形式！
- **黄金规则 2**：搞懂 `ENTRYPOINT` 和 `CMD` 配合——`ENTRYPOINT` 定义“主程序是谁”（不可被 `docker run <image> <args>` 覆盖，除非显式传 `--entrypoint`），`CMD` 定义“默认参数”（方便启动时覆盖参数，比如默认 `["--port", "8080"]`）。
- **黄金规则 3**：只要你的容器里可能派生外部子进程（如 Python/Node 调 `ffmpeg`、命令行脚本、多进程 **`Supervisor`** 守护管理器），**务必套一层 `tini`**（或 Docker 的 `--init`）。

## 2. 容器网络全景：数据包到底怎么从容器里飞向百度？

前面我们知道每个容器启动时都会新建一个独立的 **`NET Namespace`**——刚建出来时，它就像被关进黑屋子的手机，只有一块连自己的 `lo`（`127.0.0.1`）环回网卡，**连外网、连宿主机、连隔壁容器全都不通！**

### 2.1 Docker 四种经典网络模式全景对比

为了满足不同场景的通信诉求，Docker 提供了 4 种基础网络模式（`docker run --network=...`）：

<DiagramSlot
  id="cn-dfile-04-network-4modes"
  title="Docker 四种网络模式全景拓扑：bridge / host / none / container"
  type="2x2 四宫格拓扑对比图"
  goal="一眼看清四种网络模式各自的 Namespace 共享关系、隔离性与典型应用场景"
>

- **整体布局**：2×2 四个等大圆角格子，每个格子内画一个「宿主机边框（含 Host 网卡 `ens33`）」和内部的「容器圆角框」。
- **核心元素与标注**：
  - **左上 `bridge`（默认模式）**：宿主机上有虚拟网桥 `docker0 (172.17.0.1)`；容器有独立 `NET NS` 与 `eth0 (172.17.0.2)`，靠一根 `veth pair` 连上 `docker0`（标：`隔离好，默认首选；需端口映射 -p 和 NAT 转换`）。
  - **右上 `host`（主机模式）**：容器虚线边框**完全融合**进宿主机 `NET NS`，直接使用宿主机真实网卡 `ens33` 与真实 IP（标：`零 NAT/网桥转发损耗，性能最高；但端口直接冲突、隔离性弱，常用于高性能网关/采集器`）。
  - **左下 `none`（无网络模式）**：容器有独立 `NET NS`，但里面**孤零零只有一块 `lo (127.0.0.1)`**，无任何对外网卡（标：`彻底断网！用于离线批处理计算、高敏安全沙箱，或由第三方 CNI 手动接管配网`）。
  - **右下 `container:<id>`（共享模式）**：容器 B 不新建 `NET NS`，而是用橙色箭头**直接插进容器 A 的 `NET NS` 里**，两人共用同一个 IP、同一张端口表，彼此直接用 `localhost` 极速互访！（下方大字剧透：**`这就是下一篇 Kubernetes Pod 的底层原型！`**）。
- **关键流向与高亮**：把右下角 `container` 模式框加金色边框高亮，建立和 K8s `Pause` 容器的无缝直觉连接！

</DiagramSlot>

| 模式 | NET Namespace | IP 与端口 | 性能损耗 | 典型场景 |
| --- | --- | --- | --- | --- |
| **`bridge`**（默认 / 自定义网桥） | 独立 | 私有虚拟 IP（如 `172.17.0.2`），靠 `-p` 映射 | 极小（多一次网桥 + NAT） | 绝大多数业务容器；**生产推荐自定义 bridge**（自带内置 DNS 可用容器名互访！） |
| **`host`** | 与宿主机共享 | 宿主机 IP 与端口（容易冲突） | **最低（零虚拟化损耗）** | 压测工具、超高吞吐网关、节点监控采集 Daemon |
| **`none`** | 独立但无网卡 | 仅 `127.0.0.1` | — | 纯离线安全计算任务、自定义 CNI 插件接管 |
| **`container:<name/id>`** | 与目标容器共享 | 共用同一 IP 与端口表，用 `localhost` 通信 | 零跨网卡损耗 | Sidecar 边车伴生容器、**Kubernetes Pod 底层实现原理** |

### 2.2 深度拆解默认 `bridge` 模式：`veth pair` + `docker0` + `iptables` 的封包奇幻漂流

还记得我们在上一篇实跑 `redis:7.4-alpine` 看到的真实网卡信息吗？

```text
2: eth0@if54: <BROADCAST,MULTICAST,UP,LOWER_UP,M-DOWN> mtu 1500 ...
    inet 172.17.0.2/16 brd 172.17.255.255 scope global eth0
default via 172.17.0.1 dev eth0
```

盯着 **`eth0@if54`** 和 **`172.17.0.1`** 看！这就是 Linux 内核的魔术道具——**`veth pair`（虚拟以太网设备对）**。它永远**成双成对出现，像一根隐形的虚拟网线**：数据包从这头塞进去，瞬间原封不动从另一头吐出来！

Docker 启动容器时默默干了 4 件事：
1. 在宿主机预先创建好一块名叫 **`docker0`** 的 Linux 虚拟二层交换机（网桥），IP 设为 `172.17.0.1/16`；
2. 造一根 `veth pair` 虚拟网线：一端（编号 `54`，宿主机叫 `vethXXXX`）插到 `docker0` 交换机上，另一端塞进容器的 `NET NS` 并改名叫 `eth0`（`@if54` 就是它在宿主机那头孪生兄弟的接口索引！）；
3. 从 `172.17.0.0/16` 网段里给容器分配一个私网 IP `172.17.0.2`，并配默认路由指向 `docker0`（`172.17.0.1`）；
4. 在宿主机 **`iptables`（Netfilter）** 里自动写入 `NAT` 规则：
   - **容器访问外网（出站 `SNAT / MASQUERADE`）**：源地址是 `172.17.0.2` 的私网包出不了公网，经过宿主机 `POSTROUTING` 链时，被伪装改写成宿主机物理网卡 IP（如 `10.0.0.8`）发出去；回包再由内核 `conntrack` 连接跟踪表反向改回 `172.17.0.2` 送进容器。
   - **外部访问容器（`-p 8080:80`，入站 `DNAT`）**：流量打到宿主机 `8080` 端口时，在 `PREROUTING` / `OUTPUT` 链里被悄悄把目标改写成 `172.17.0.2:80`，经 `docker0` 甩进容器 `eth0`！

<DiagramSlot
  id="cn-dfile-05-veth-bridge-nat"
  title="Docker Bridge 封包奇幻漂流：从容器 eth0 到外部公网与 -p 端口映射全链路"
  type="网络封包流转拓扑图"
  goal="彻底看懂 veth pair、docker0 虚拟交换机和 iptables SNAT/DNAT 各自在哪个位置篡改包头"
>

- **整体布局**：从左到右分为 3 个物理/逻辑区域：「左侧：容器 A（`NET NS`，IP `172.17.0.2`）」和下方「容器 B（`NET NS`，IP `172.17.0.3`）」→「中间：宿主机网络协议栈（`docker0 172.17.0.1` + `iptables NAT` + 物理网卡 `ens33 10.0.0.8`）」→「右侧：外部世界（公网目标 `93.184.216.34` 与外部客户端）」。
- **核心元素与标注**：
  - **绿色实线（同机容器互访）**：容器 A `eth0` → `veth pair (@if54)` → `docker0` 虚拟交换机二层直接转发 → `veth pair` → 容器 B `eth0`（标注：`不走宿主机外网网卡，纯内核内存拷贝转发`）。
  - **蓝色实线（出站访问公网 `SNAT`）**：① 容器 A 发出 `src=172.17.0.2 → dst=93.184.216.34` → ② 经 `veth` 到 `docker0` 发现非同网段，交给宿主机内核路由表 → ③ 穿过 **`iptables POSTROUTING (MASQUERADE)`**，源 IP 被替换为 `10.0.0.8`（旁注：`conntrack 表记下映射关系，回包才能准确送回！`）→ ④ 从 `ens33` 出公网。
  - **橙色实线（入站 `-p 8080:80` `DNAT`）**：外部客户端访问 `10.0.0.8:8080` → 宿主机 `PREROUTING` **`DNAT` 把目标改写为 `172.17.0.2:80`** → `docker0` → 容器 A `eth0:80`。
- **关键流向与高亮**：用小卡片标出默认 `docker0` 网桥的隐藏短板：「**不支持通过容器名直接 DNS 解析，只能靠 IP！生产同机编排务必用 `docker network create my-net`（Docker Compose 默认就是自定义网桥，自带 `127.0.0.11` 内置 DNS！）**」。

</DiagramSlot>

> **大坑预警（`docker run -p` 会绕过 UFW / firewalld 防火墙！）**
> 这是无数个人开发者和中小企业把 Redis/MySQL 直接曝光公网被勒索挖矿的血泪事故！当你给容器加 `-p 6379:6379` 时，Docker 直接往 `iptables` 的 `PREROUTING` / `DOCKER` 链里插了 `DNAT` + `ACCEPT` 规则——**它的优先级在 Linux `ufw` 常规规则之前！** 你以为开了 `ufw` 封掉了 6379 端口高枕无忧，其实公网扫描器一秒钟就能连上你的裸奔 Redis！**铁律：内网中间件绑定回环地址 `-p 127.0.0.1:6379:6379`，绝不裸写 `-p 6379:6379`！**

## 3. 容器数据持久化：为什么删掉容器，数据库就灰飞烟灭？

上一篇讲透了 `OverlayFS`：容器自己写入的数据全落在私有 **`upperdir` 可写层** 里。只要容器重启（`docker restart`），`upperdir` 还在，数据没丢；可**只要发版升级（`docker rm` + 新 `docker run`）**，旧容器的 `upperdir` 会被瞬间连根删掉——**存在里面的 MySQL 表、用户上传的文件全数蒸发光！**

而且，往 `upperdir` 写数据还慢（OverlayFS 损耗 + `copy_up` 复制风暴）。因此 Docker 提供了 **3 种绕过 OverlayFS、直通底层存储的挂载机制**：

<DiagramSlot
  id="cn-dfile-06-storage-3types"
  title="容器数据持久化三剑客：Volume vs Bind Mount vs tmpfs 全景对比"
  type="宿主机-容器存储分层图"
  goal="一眼分清三种挂载方式的数据物理位置、生命周期与各自不可替代的使用场景"
>

- **整体布局**：上方画一个大框代表「容器视图（`/app`、`/var/lib/mysql`、`/etc/nginx`、`/dev/shm`）」，中间画一条水平边界线标「挂载穿透（完全绕过 OverlayFS 可写层！）」，下方画出宿主机 3 个不同颜色的存储区域：绿色 `Docker Volume 管理区`、蓝色 `宿主机任意目录`、紫色 `宿主机纯内存 (RAM)`，外加灰色虚线框对比 `容器可写层 upperdir`。
- **核心元素与标注**：
  - **绿色 `Volume`（如 `-v pgdata:/var/lib/postgresql/data`）**：物理位于 `/var/lib/docker/volumes/pgdata/_data`（由 Docker 全权托管，支持命名、备份、迁移以及外部驱动插件如 NFS/云盘）；标绿勾 **`生产有状态首选`**。
  - **蓝色 `Bind Mount`（如 `-v ./src:/app/src:ro`）**：直接把宿主机**任意绝对路径**硬挂进容器指定目录；标蓝标签 **`本地热更新开发 / 挂载只读宿主机配置（如时区文件、证书）`**；加红标警告 **`若挂空目录会直接遮盖掉容器原有内容！路径强绑定宿主机，难移植`**。
  - **紫色 `tmpfs`（如 `--tmpfs /app/secrets`）**：根本不落磁盘，**直接存在宿主机内存（RAM）中**，容器一停立刻蒸发且永不写入磁盘扇区！标紫标签 **`极速临时缓存 / 高敏感内存密钥`**。
  - **灰色对比框 `upperdir`**：标红叉 `随容器销毁永久丢失 + COW 复制慢，严禁存业务数据！`。
- **关键流向与高亮**：四条箭头中，前三条直接绕过 OverlayFS 穿透到底层，突出零联合层开销。

</DiagramSlot>

| 存储方式 | 数据放哪？ | 随容器删除销毁？ | 典型适用场景 | 避坑提醒 |
| --- | --- | --- | --- | --- |
| **容器可写层 (`upperdir`)** | 联合文件系统私有层 | **是（永久丢失）** | 无状态程序运行时微小的临时文件 | 严禁存数据库与用户上传资产；大文件修改触发 `copy_up` |
| **命名卷 (`Volume`)** | Docker 托管区（或外部存储驱动） | **否**（除非显式 `--volumes` / `volume rm`） | 数据库（MySQL/PG/Redis）、ES 数据、生产持久化资产 | **推荐首选**：可移植、权限自动初始化、初次挂载空卷会自动拷入镜像原目录内容！ |
| **绑定挂载 (`Bind Mount`)** | 宿主机指定绝对路径 | **否** | 本地代码热重载、挂载宿主机只读配置/SSL 证书/日志目录 | 不会把镜像原目录内容拷出来（宿主机空目录会直接“盖空”容器目录！）；权限 UID 易错配 |
| **`tmpfs`** | 宿主机内存（RAM） | **是（停即焚）** | 短期密钥/令牌、极致速度的只读临时目录 | 耗用计入容器内存上限（cgroup `memory.max`），写爆照样触发 OOMKilled！ |

## 4. 生产环境高频踩坑与容器安全加固清单

### 踩坑 1：容器里的时间比北京时间慢 8 小时（UTC vs Asia/Shanghai）
- **根因**：官方极简镜像（Alpine / Debian-slim / Distroless）默认都是 UTC 时区，甚至没装 `tzdata` 数据库。
- **解法**：后端系统底层存储与日志统一推荐 **UTC**（或带时区 ISO-8601）；若业务确实需要本地时区展示，可在镜像里装 `tzdata` 并设 `ENV TZ=Asia/Shanghai`，或在 Distroless 上挂载宿主机只读 `/usr/share/zoneinfo/Asia/Shanghai:/etc/localtime:ro`（注意 Go 1.15+ 可直接 `import _ "time/tzdata"` 内嵌时区库）。

### 踩坑 2：`Bind Mount` 挂载写出来的日志/数据库文件权限变成 `root`，宿主机删都删不掉
- **根因**：容器进程默认 `UID 0` 创建了文件，宿主机普通用户（如 `UID 1000`）无权修改；反过来容器切换了非 `root` 用户（如 `UID 65532`），去写宿主机上 `root` 属主的挂载目录直接报 **`Permission denied`**！
- **解法**：Dockerfile 里显式固定 `USER` 的数字 UID/GID（如 `10001:10001`），不要只写用户名（K8s 的 `runAsNonRoot: true` 校验看不懂字母用户名，只认数字 UID！）；配合宿主机目录 `chown 10001:10001` 或 K8s 的 `fsGroup`。

### 踩坑 3：把密码和 Token 写进 `Dockerfile` 的 `ENV` 或 `ARG`
- **根因**：哪怕你后面某一步用 `rm` 删掉了密钥文件，或者在 `ENV` 里覆盖置空了，**它依然永久明文刻在历史镜像层的元数据里！** 任何人一条 `docker history --no-trunc <image>` 就能一眼抄走你的生产私钥！
- **解法**：构建期需要拉取私有包的令牌，使用 BuildKit 的 **`RUN --mount=type=secret,id=npmrc ...`**（密钥仅挂载在临时内存，绝不进任何镜像层）；运行期密钥一律通过环境变量注入、Secret 文件挂载或 KMS/Vault 动态拉取。

### 踩坑 4：生产容器安全加固 6 件套（最小权限清单）
1. **非 `root` 运行**：`USER 10001:10001`；
2. **只读根文件系统**：`--read-only`（只把 `/tmp` 挂成 `tmpfs`），攻击者连恶意脚本都写不进磁盘！
3. **砍光 Linux Capabilities**：`--cap-drop=ALL`，绝不开 `--privileged`；
4. **禁止提权**：`--security-opt no-new-privileges:true`；
5. **精简镜像 + CI 漏洞扫描**：用 `Trivy` / `Grype` 扫 CVE 漏洞，无 shell 镜像（`distroless`）天然大幅削减攻击面；
6. **固定镜像标签与摘要（Digest）**：生产绝不用漂移的 `:latest`，固定精确版本或 `image@sha256:...` 确保每次部署比特级可复现！

## 5. 选型权衡（Trade-off）与生产实战视角

你可能会问：“既然 `distroless` 体积又小又没 shell 又安全，是不是所有公司所有服务都无脑上 `distroless`？”

这就是 **生产实战视角下真实的工程权衡（Trade-off）**：
- **`distroless` / `scratch` 的爽点**：镜像最小、漏洞最少、黑客进来连 `sh`、`curl` 都没有，极度安全。
- **`distroless` 的痛点**：线上突发网络抖动或 DNS 诡异异常时，你执行 `docker exec -it <id> sh` —— **报错：`exec failed: sh not found`！** 连个临时排查的壳都没有，排障非常依赖提前建好的可观测性（Metrics/Logs/Traces）或 **K8s Ephemeral Debug Container（临时调试容器 `kubectl debug`，挂载进目标 Pod 的命名空间借尸还魂排障）**。
- **落地建议**：基础设施成熟、有完整 Prometheus + Tracing + `kubectl debug` 能力的中大型团队，**核心业务尤其是 Go/Rust/Java 强烈推荐 `distroless`**；初创小团队早期排查手段有限时，用 **`alpine` 或 `debian-slim`（但务必非 `root` + `--cap-drop=ALL`）** 作为务实折中同样优秀！

另外多补一句多架构趋势：现在越来越多公司开发者用 **Apple Silicon（ARM64）** 写代码，线上却混用 **x86_64（AMD64）** 和性价比更高的 **AWS Graviton（ARM64）** 服务器！靠 **`docker buildx`** 交叉构建并推送多架构清单（Multi-arch Manifest Index），同一个镜像 tag 在 M 系列笔记本和云端 x86/ARM 服务器上自动拉取各自匹配的架构，彻底告别 `exec format error`！

## 6. 常见追问

**第 1 问（Lv1 校招）：“你们平时怎么优化 Dockerfile 减小镜像体积和加快构建速度？”**
> **参考作答脉络**：分两条主线答。**快构建**靠合理利用层缓存顺序——变动慢的依赖清单（`go.mod` / `package.json` / `pom.xml`）先 `COPY` 进镜像装好依赖，频繁改动的源码放最后 `COPY`；同时配好 `.dockerignore` 和 BuildKit `--mount=type=cache`。**小体积**靠**多阶段构建（Multi-stage Build）**，把编译器留在 `builder` 阶段，运行阶段只用 `COPY --from=builder` 拷贝静态二进制（Go 从 800MB+ 压到 ~20MB）或 `jlink` 裁剪版 JRE（Java）；同一层 `RUN` 内用 `&&` 合并清理包管理缓存避免垃圾残留在只读层里。

**第 2 问（Lv1~Lv2）：“发版停机时遇到过容器死等 10 秒甚至 30 秒才退出的情况吗？为什么会这样？”**
> **参考作答脉络**：核心在于 **`PID 1` 的信号特权**和 **Dockerfile 的 Shell-form vs Exec-form**。Linux 内核默认不给 `PID 1` 自动执行 `SIGTERM` 的默认终止动作。如果写成 `CMD java -jar app.jar`，实际 `PID 1` 是 `/bin/sh -c`，`sh` 收到 `SIGTERM` 后不会转发给子进程，导致等满宽限期后被 `SIGKILL (9)` 强杀、在途请求 502。改成 Exec JSON 数组形式（`ENTRYPOINT [...]`）让业务直接成为 `PID 1`；若业务会派生子进程还需套一层 `tini` 兼职转发信号并 `waitpid()` 收割 `<defunct>` 僵尸进程。

**第 3 问（Lv2 社招）：“能说说 Docker 默认的 `bridge` 网络模式，容器 A 怎么访问外网、外部怎么访问容器 A 吗？”**
> **参考作答脉络**：讲清三个内核组件：`veth pair`（成对虚拟网线）、`docker0`（虚拟二层网桥，默认 `172.17.0.1/16`）与 `iptables`（Netfilter NAT）。容器一端 `eth0` 通过 `veth pair` 插在 `docker0` 上；出公网经过 `POSTROUTING` 链做 `SNAT/MASQUERADE` 把容器私网 IP 替换成宿主机网卡 IP，并依赖 `conntrack` 表把回包转回来；外部访问 `-p` 映射端口则靠 `PREROUTING` 做 `DNAT` 重写目标地址转发进容器。顺手带出坑点：自定义 bridge 支持容器名内置 DNS 解析，以及 `-p` 会插在 `ufw` 之前导致防火墙意外放行！

**第 4 问（Lv2~Lv3）：“容器里的 MySQL 数据为什么不能直接放容器里？Volume 和 Bind Mount 到底有什么区别？”**
> **参考作答脉络**：默认写入的是 OverlayFS 的私有 `upperdir` 可写层，容器一 `rm` 重建数据全丢，且修改旧大文件还会触发 COW 整文件复制拖垮性能。`Volume` 由 Docker 全权托管，生命周期独立于容器，初次挂载空卷还会自动拷贝镜像目录初始化内容，适合数据库等生产有状态持久化；`Bind Mount` 直接把宿主机任意目录硬挂进容器，会盖空目标目录且强绑定宿主机路径，适合本地热开发或挂载只读配置/证书；纯内存极速敏感数据则用 `tmpfs`。

**第 5 问（Lv3 资深架构）：“线上怎么给 Docker 镜像做纵深安全加固？构建期需要拉私有包怎么办，直接写 `ARG TOKEN` 行不行？”**
> **参考作答脉络**：绝不能用 `ARG` / `ENV` 传密钥，因为历史镜像层元数据永久留痕（`docker history` 可见），必须用 BuildKit 的 `--mount=type=secret` 临时挂载。运行时做最小权限加固：使用数字 UID 的非 `root` 用户（便于 K8s `runAsNonRoot` 校验）、`--read-only` 只读根文件系统（仅 `/tmp` 挂 `tmpfs`）、`--cap-drop=ALL`、`no-new-privileges`、无 shell 的 `distroless` 配合 `kubectl debug` 临时排障容器、CI 接入 `Trivy` 扫描，以及镜像固定 Digest 杜绝 `:latest` 漂移。
