---
title: Docker 零基础极速上手与 Docker Compose 全栈联调实战
description: 从“在我电脑上跑得好好的”痛点出发，用菜谱/菜品/超市类比秒懂镜像、容器与仓库，按真实工作流串讲 15 条日常核心命令（严防 -p 端口写反），并手写一份带健康检查、持久化卷与内部网络的现代 compose.yaml 一键拉起 PG + Redis + API。
---

# Docker 零基础极速上手与 Docker Compose 全栈联调实战

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [启蒙 ① 终端与环境变量](/00-roadmap/primer-01-programming-and-terminal) 与 [启蒙 ③ 端口与服务](/00-roadmap/primer-03-web-http-json-api)（看完本篇再深入 [容器底层原理：Namespace / Cgroups / OverlayFS](/07-cloud-native/docker/01-container-internals)）
> **核心内容**：
> - 用 **菜谱（镜像）→ 做出来的菜（容器）→ 菜谱超市（仓库）** 三秒建立正确心智，再也不把镜像和容器搞混。
> - 按真实开发/排障工作流记住 **15 条日常高频命令**，彻底分清 `-p 宿主机端口:容器端口` 的左右方向，以及什么时候用 `exec`、什么时候看 `logs`。
> - 从零手写一份现代生产感 **`compose.yaml`**：一键同时拉起 **`PostgreSQL + Redis + 后端 API`**，配齐 `healthcheck` 依赖等待、`named volume` 持久化与内部桥接网络。
> - 破解纯新手排名前二的绝望报错：**“容器里明明连了 `localhost:5432` 怎么 `Connection refused`？”** 与 **“重启后数据库里的表怎么全清空了？”**

## 0. “在我电脑上好好的啊！”的终极终结者

每个刚入职的新人，迟早都会经历这一幕：

你在自己 Mac 或 Windows 笔记本上兴冲冲写完一个全栈项目——装好了 Node 22、Python 3.13、PostgreSQL 16、Redis 7，本地跑得丝滑无比。周五下午你把代码推给同事，或者部署到公司的 Linux 测试服务器，结果屏幕上红彤彤一片：
- 同事：“我电脑上还是 PostgreSQL 14，你的 SQL 报错了！”
- 服务器：“缺少系统动态库 `libpq.so.5`，而且机器上已经跑着另一个项目占死了 `6379` 端口！”
- 新入职实习生：光配齐本地开发环境就折腾了整整两天半，一行代码还没写。

**Docker 干了一件极其朴素又改变世界的事**：它把你的**代码 + 特定版本运行环境 + 系统依赖库 + 默认启动命令**，统统封装进一个**标准化的密封箱（集装箱）** 里。从此不管是在你的 Windows、同事的 Mac、测试机还是阿里云/AWS 的一万台 Linux 服务器上，只要装了 Docker，开箱就是**一模一样的运行结果**！

## 1. 三秒分清核心三剑客：镜像、容器与仓库

刚入门最容易把 `Image`（镜像）和 `Container`（容器）混着用。记住下面这个厨房类比，这辈子都不会忘：

- **镜像（Image）= 只读的标准菜谱 + 配好料的半成品预制包**：比如 `postgres:16-alpine`。它是**静态的、只读的、不可修改的**文件模板（写过面向对象的话，它就是 **`class` 类**）。你可以拿同一份镜像同时启动 10 个互不干扰的数据库。
- **容器（Container）= 按菜谱炒出来热气腾腾的“那一盘菜”**：它是镜像**跑起来的动态独立实例**（也就是 **`new Object()` 实例**）。容器里面有独立的文件系统视野、独立的进程号和虚拟网卡；你在容器里建了表、写了日志，都是在自己这一盘菜上改动，绝不会污染底层的只读镜像。
- **仓库（Registry）= 全球菜谱预制包超市**：最知名的是官方 **Docker Hub**，公司内部或云厂商还会搭私有超市（如 **Harbor**、阿里云 **ACR**、AWS **ECR**）。你敲下 `docker pull postgres:16-alpine`，就是去超市把这张官方预制菜谱下载到本地。

<DiagramSlot
  id="cn-dqs-01-image-container-registry"
  title="Docker 核心三剑客：仓库（Registry）→ 镜像（Image）→ 容器（Container）"
  type="三栏流转类比图"
  goal="让纯新手三秒彻底分清 pull / build / run 各自在搬运什么、以及“一模多实例”关系"
>

- **整体布局**：左栏「仓库 Registry（远程超市）」，中栏「本地镜像 Image（只读模板 / class）」，右栏「运行中容器 Container（隔离实例 / object）」。
- **核心元素与标注**：
  - **左栏**：货架图标展示 `nginx:1.27-alpine`、`postgres:16-alpine`、`my-api:v1.0`（标注「Docker Hub / 私有 Harbor / ACR」）。
  - **中栏**：一个带小锁图标的蓝色方框 **`Image: postgres:16-alpine`**（标注「只读不动！分层快照」），旁边附小纸片 `Dockerfile` 指向它（标注 `docker build` 自制菜谱）。
  - **右栏**：同一个镜像向右分叉出两个独立运行的绿色圆角框：`pg-project-a（映射端口 5432）` 与 `pg-project-b（映射端口 5433）`（标注「互不干扰，有各自独立可写层与网络」）。
- **关键流向与高亮**：左 → 中箭头标 `docker pull`（中 → 左标 `docker push`）；中 → 右箭头标 `docker run`（创建并启动）；下方橙字提示：「删除容器绝不会删除镜像，但没挂数据卷的写入数据会随容器灰飞烟灭！」

</DiagramSlot>

## 2. 按真实开发流串讲：日常必会 15 条核心命令

别去按字母表背 Docker 命令！跟着“**拉个库 → 自己打包 → 跑起来 → 查状态 → 看日志 → 钻进去排查 → 清理收尾**”的真实一天，15 条命令一口气顺下来就成肌肉记忆了。

### 第一步：准备镜像（命令 ①~③）

```bash
# ① 从仓库拉取官方镜像（不写标签默认拉 :latest，生产强烈建议锁死具体版本！）
docker pull postgres:16-alpine

# ② 查看本地已经攒了哪些镜像、各自多大体积
docker images

# ③ 用当前目录的 Dockerfile 构建自己的后端镜像（-t 起名加标签，最后的点 . 是构建上下文目录）
docker build -t my-order-api:1.0 .
```

### 第二步：把容器跑起来（命令 ④，最核心！）

```bash
# ④ 启动一个带端口映射、数据卷、环境变量和自定义名字的后台 PostgreSQL 容器
docker run -d \
  --name local-pg \
  -p 5432:5432 \
  -e POSTGRES_USER=app \
  -e POSTGRES_PASSWORD=dev_secret \
  -e POSTGRES_DB=order_db \
  -v pgdata:/var/lib/postgresql/data \
  postgres:16-alpine
```

这一条命令藏着新手最容易写反的 **5 个黄金参数**，逐个钉进脑子里：
- `-d`（detached）：放到后台默默运行，别霸占你当前的终端窗口。
- `--name local-pg`：给容器起个好记的名字；不写的话 Docker 会给你瞎起类似 `brave_hopper` 的怪名。
- **`-p 5432:5432`（端口映射——方向千万别记反！）**：**永远是 `宿主机端口:容器内部端口`（左外右内）**！比如你本机 `5432` 已经被旧库占用了，想改成用本机 `15432` 去连容器里面的 `5432`，必须写成 **`-p 15432:5432`**。写反成 `5432:15432`，你敲破键盘也连不上！
- `-e KEY=VALUE`：往容器里注入环境变量（如数据库密码、运行模式 `NODE_ENV=production`）。
- `-v pgdata:/var/lib/postgresql/data`：把容器里的数据库存储目录挂载到宿主机管理的命名卷 `pgdata` 里（**同样是 `宿主机/卷名:容器内路径`**，左外右内！）。顺带提一个超好用的开关：**`--rm`**，跑临时测试脚本时加上，容器一退出自动删掉不留垃圾。

<DiagramSlot
  id="cn-dqs-02-port-and-volume-mapping"
  title="牢记“左外右内”铁律：-p 端口映射与 -v 数据卷挂载图解"
  type="内外边界穿透图"
  goal="彻底消灭新手最常犯的端口写反、卷路径写反、删容器丢数据三大错误"
>

- **整体布局**：左侧为「宿主机（你的笔记本 / 云服务器）」，右侧为一个半透明玻璃罩框代表「容器内部（独立小宇宙）」，中间用两条彩色管道穿过容器外壁。
- **核心元素与标注**：
  - **上方蓝色管道（`-p 15432:5432`）**：左侧标签 **`宿主机端口 15432`（外）** → 箭头穿过外壁 → 右侧标签 **`容器端口 5432`（内，PostgreSQL 真监听这里！）**。浏览器/DBeaver 连 `localhost:15432` 被转发进容器 `5432`。
  - **下方绿色管道（`-v pgdata:/var/lib/postgresql/data`）**：左侧标签 **`命名卷 pgdata`（外，宿主机持久化硬盘）** ↔ 双向箭头穿过外壁 ↔ 右侧标签 **`/var/lib/postgresql/data`（内，容器读写路径）**。
- **关键流向与高亮**：顶栏大字高亮口诀：**`永远是 外(宿主机) : 内(容器) ！`**；右下角小字提示：「没挂 `-v` 的容器一旦 `docker rm`，里面新增的数据永久蒸发。」

</DiagramSlot>

### 第三步：盯着看、钻进去排查（命令 ⑤~⑪）

```bash
# ⑤ 看当前正在运行的容器（加 -a 可以连同已经崩溃退出的“尸体容器”一起看！）
docker ps
docker ps -a

# ⑥ 追踪容器控制台实时日志（--tail 100 先看最后 100 行，避免刷屏几万行）
docker logs -f --tail 100 local-pg

# ⑦ 钻进正在运行的容器里打开交互式终端排查问题（alpine 镜像常用 sh，Ubuntu/Debian 常用 bash）
docker exec -it local-pg sh

# ⑧ 在宿主机和容器之间直接拷文件（排障导日志/导出 dump 极好用）
docker cp local-pg:/tmp/error.log ./error.log

# ⑨ 实时看每个容器吃了多少 CPU、内存和网络流量（类似容器版 top）
docker stats

# ⑩ 查看容器最详尽的底层 JSON 档案（IP 地址、挂载卷、环境变量、退出码全在这）
docker inspect local-pg

# ⑪ 查看本地有哪些 Docker 网络
docker network ls
```

**排查小贴士**：`docker exec -it` 里 `-i` 是保持输入流打开，`-t` 是分配一个伪终端——俩字母总是成双成对写。退出来只要敲 `exit`，**不会停掉容器**（因为你退出的是你新开的 `sh` 进程，不是容器的主进程）。

### 第四步：停止、删除与打扫战场（命令 ⑫~⑮）

```bash
# ⑫ 优雅停止容器（先发 SIGTERM 让程序保存收尾，默认等 10 秒再强杀 SIGKILL）
docker stop local-pg

# ⑬ 删除已停止的容器（运行中需先 stop，或加 -f 强制删除；别忘了不会删卷！）
docker rm local-pg

# ⑭ 删除本地不再需要的镜像（注意比删容器多一个字母 i = image）
docker rmi my-order-api:1.0

# ⑮ 一键大扫除：清理所有停止的容器、悬空网络和无主镜像（磁盘报警救命命令！）
docker system prune
# 警告：千万别手滑加 --volumes，除非你真的确认要把没被使用的持久化卷（含数据库数据！）全清空！
```

## 3. 从“手动敲 5 条 `docker run`”到现代 `compose.yaml` 一键编排

真实开发一个全栈项目，从来不是只跑一个 PostgreSQL——你通常至少要同时拉起 **PostgreSQL + Redis + 后端 API**（可能还有前端和 MQ）。每次上班手动敲 3 条长长的 `docker run`、自己建网络、记环境变量，既反人类又极易漏参数。

**Docker Compose** 就是专门解决“**在一台机器上同时管理多个容器**”的声明式工具：把所有容器配置写进项目根目录一份叫 **`compose.yaml`** 的文件（注意：现代 Compose V2 规范推荐文件名就叫 `compose.yaml`，**已经不需要写过时的顶层 `version: "3.8"` 了**），然后新同事 clone 完代码只需敲**一条命令**：

```bash
docker compose up -d
```

下面给你手写一份**带有真实生产质感、可直接抄进自己全栈项目**的 `compose.yaml`，逐行吃透 4 个关键工程细节：

```yaml
# 文件名：compose.yaml（现代 Compose Specification，无需写已废弃的 version 字段）
name: order-stack

services:
  # 1. PostgreSQL 数据库
  postgres:
    image: postgres:16-alpine
    restart: unless-stopped
    environment:
      POSTGRES_USER: app
      POSTGRES_PASSWORD: ${DB_PASSWORD:-dev_secret_change_me}
      POSTGRES_DB: order_db
    ports:
      # 仅绑本机 127.0.0.1，防止把开发库意外暴露给同局域网/公网！
      - "127.0.0.1:5432:5432"
    volumes:
      - pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U app -d order_db"]
      interval: 5s
      timeout: 3s
      retries: 10
      start_period: 5s
    networks:
      - app-net

  # 2. Redis 缓存
  redis:
    image: redis:7.4-alpine
    restart: unless-stopped
    command: ["redis-server", "--appendonly", "yes"]
    ports:
      - "127.0.0.1:6379:6379"
    volumes:
      - redisdata:/data
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 5
    networks:
      - app-net

  # 3. 后端 API 服务
  api:
    build:
      context: ./backend
      dockerfile: Dockerfile
    restart: unless-stopped
    environment:
      # ⚠️ 灵魂重点：这里必须写服务名 postgres 和 redis，绝不是 localhost！
      DATABASE_URL: postgres://app:${DB_PASSWORD:-dev_secret_change_me}@postgres:5432/order_db?sslmode=disable
      REDIS_URL: redis://redis:6379/0
    ports:
      - "8080:8080"
    depends_on:
      # 必须等 DB 和 Redis 真的通过健康检查（service_healthy）才启动 API！
      postgres:
        condition: service_healthy
      redis:
        condition: service_healthy
    networks:
      - app-net

# 声明受 Docker 管理的命名卷，删容器/重建容器数据稳如泰山
volumes:
  pgdata:
  redisdata:

# 声明自定义桥接网络，容器之间自动拥有内置 DNS 服务名解析
networks:
  app-net:
    driver: bridge
```

<DiagramSlot
  id="cn-dqs-03-compose-topology"
  title="compose.yaml 内部全景：为什么容器连数据库必须写 postgres:5432 而非 localhost？"
  type="网络拓扑与启动时序图"
  goal="一口气打通自定义桥接网络内置 DNS、healthcheck 启动顺序等待与宿主机/容器网络边界"
>

- **整体布局**：外框代表「宿主机（笔记本 / 开发机）」，内部一个蓝色虚线大圆角框代表 **`自定义桥接网络 app-net`（内含 Docker 内置 DNS 服务器）**，里面并排 `api`、`postgres`、`redis` 三个容器，底部挂着两只绿色圆柱 `named volume: pgdata / redisdata`。
- **核心元素与标注**：
  - 在 **`api` 容器**内部画一个醒目红色小圈标 `lo: 127.0.0.1 (localhost)`，旁边红字叉号：「连 `localhost:5432` 只会敲 `api` 自己的门，没人监听直接报 `Connection refused`！」。
  - 从 `api` 指向 `postgres` 画一条绿色实线标 **`postgres:5432`**（先虚线经过顶部小图标 `内置 DNS: postgres → 172.20.0.2`），再指向 `redis` 标 **`redis:6379`**。
  - 在 `postgres` 和 `redis` 容器旁贴两个绿色打勾心电图徽章 `healthcheck: healthy`，虚线箭头标 `① 先 healthy → ② 再启动 api`。
  - 宿主机浏览器/DBeaver 从顶部穿过端口映射 `127.0.0.1:5432`、`127.0.0.1:6379`、`0.0.0.0:8080` 连入对应容器。
- **关键流向与高亮**：底部醒目标注「宿主机连容器走 `localhost:端口`；容器连容器走 `服务名:容器内部端口`！」

</DiagramSlot>

### 3.1 补齐最后一块拼图：让 `compose.yaml` 里的 `api` 真正跑起来的最小 `Dockerfile`

细心的你可能已经注意到，上面 `compose.yaml` 的 `api` 服务写了 `build: { context: ./backend, dockerfile: Dockerfile }`。很多新手第一次敲 `docker compose up -d` 报错，就是忘了放一份 `Dockerfile` 和 `.dockerignore`。下面用最常见的 Node.js / Go / Python 之一（以 Node.js 为例）给你一份能跑通联调的最小模板，并提醒两条新手铁律：

```dockerfile
# backend/Dockerfile（联调最小版；生产瘦身多阶段构建详见下一篇）
FROM node:22-alpine
WORKDIR /app

# 先拷贝依赖清单再装依赖——利用镜像层缓存，改业务代码不用每次重装 node_modules！
COPY package*.json ./
RUN npm ci

# 再拷贝源码
COPY . .
EXPOSE 8080
CMD ["node", "src/server.js"]
```

```text
# backend/.dockerignore（千万别省！否则会把本地垃圾和密钥打进镜像！）
node_modules
.git
.env
dist
*.log
```

**为什么必须写 `.dockerignore`？** 不写的话，`docker build` 会先把你宿主机上几百 MB 的 `node_modules`（甚至 `.git` 历史和装满生产密码的 `.env`）一股脑打包发给 Docker 引擎——不仅构建慢如蜗牛，还可能把 Mac 上编译的二进制覆盖进 Linux 容器直接报错，更会把私钥永久刻在镜像层里！

<DiagramSlot
  id="cn-dqs-04-dev-vs-prod-image"
  title="联调提效 vs 生产稳态：源码打包进镜像 vs Bind Mount 热重载"
  type="左右对比流转图"
  goal="帮全栈新手秒懂为什么改一行代码后有时要 --build、有时却能瞬间自动重启"
>

- **整体布局**：左栏蓝色「开发调试模式（Bind Mount 目录挂载）」，右栏绿色「测试/生产模式（Immutable 不可变镜像）」。
- **核心元素与标注**：
  - **左栏**：宿主机目录 `./backend/src` 通过双向箭头直接穿透挂载到容器 `/app/src`（标注 `-v ./backend/src:/app/src` + `docker compose watch`），改完代码保存 `Ctrl+S` 容器内秒级热重载。提示：「依赖变更（如 `package.json`）仍需重建！」
  - **右栏**：`源代码 + Dockerfile` → `docker build` → 生成带版本号的不可变镜像 `order-api:1.0.0`（内含全部静态代码，**不挂载宿主机源码目录**），推往镜像仓库后在任意服务器跑出 100% 一致的结果。
- **关键流向与高亮**：底部醒目标注：「开发图快可以用挂载/watch，**上线生产绝不能挂源码目录改线上文件**——永远打包发不可变镜像！」

</DiagramSlot>

### 3.2 Compose 日常最常用的 5 条收工命令

```bash
docker compose up -d --build   # 启动全部服务（若改了 Dockerfile 或后端代码，加 --build 重新打包）
docker compose ps              # 查看当前栈里每个服务的运行与 healthy 状态
docker compose logs -f api     # 只盯着后端 api 服务的实时日志看
docker compose stop            # 暂存停止容器（不删除）
docker compose down            # 停止并删除容器和网络，但 ✅ 完整保留 pgdata / redisdata 卷里的数据！
```

> **高危红线提醒**：千万别把 **`docker compose down -v`** 当成日常习惯！那个 **`-v`** 会把你在 `volumes:` 里声明的持久化卷**连根删光**，你的开发数据库当场清空，哭都来不及。

## 4. 新手必踩的 4 大高频坑与排障秒解手册

1. **坑一：容器内连数据库写 `localhost:5432` 报 `Connection refused`**
   - **根因**：每个容器都有自己独立的网络视角（`Network Namespace`），在 `api` 容器眼里，`localhost`（`127.0.0.1`）指的是 `api` **它自己**，而不是宿主机，更不是隔壁的 `postgres` 容器！
   - **秒解**：同一个自定义 `compose` 网络里，直接填**服务名** `postgres:5432`（Docker 内置 DNS 会自动解析到它的容器 IP）。如果你本机的数据库/Redis 不是跑在 Docker 里、而是直接装在宿主机上，容器想连宿主机通常用 `host.docker.internal`（Linux 需配 `extra_hosts: ["host.docker.internal:host-gateway"]`）。
2. **坑二：只写了 `depends_on: [postgres]`，结果 API 一起动还是报“连不上库”**
   - **根因**：裸写 `depends_on` 只保证 `postgres` **容器进程启动了**，但 PostgreSQL 里面可能还在初始化表空间、建索引，要过 3~8 秒才真正开始监听 `5432` 端口！
   - **秒解**：像上面范例一样，给依赖服务加 `healthcheck`，再配 `condition: service_healthy`。
3. **坑三：暴露了 `5432:5432` 到云服务器上，第二天数据库被勒索病毒清空**
   - **根因**：在 Linux 服务器上，Docker 写入的端口映射规则会**直接绕过 `ufw` 等常见主机防火墙**，把 `0.0.0.0:5432` 赤裸裸挂到公网上！
   - **秒解**：开发或内网服务绑定端口时**明确加上 `127.0.0.1:5432:5432`**，或者干脆去掉 `ports:` 只让内部 `app-net` 访问。
4. **坑四：改了代码重新 `docker compose up -d`，发现跑的还是老代码**
   - **根因**：Compose 发现镜像已经构建过了，默认不会重新执行 `docker build`。
   - **秒解**：加上 **`--build`** 参数（`docker compose up -d --build`）。本地写代码想热重载的话，现代 Compose 还支持 `docker compose watch` 或挂载源码目录。
5. **坑五：在 Apple Silicon（M1/M2/M3/M4）Mac 上打出来的镜像，放到 x86 云服务器上直接报 `exec format error`**
   - **根因**：Mac 是 `linux/arm64` 架构，大多数普通云服务器是 `linux/amd64` 架构，CPU 指令集完全不同！
   - **秒解**：构建推给服务器用的镜像时，显式指定目标平台：`docker buildx build --platform linux/amd64 -t my-api:1.0 --push .`（或 CI 流水线统一在目标架构机器/多架构 BuildKit 上打包）。

### 4.1 一眼看清演进台阶：单容器 vs Compose vs K8s

学完本篇后，把三者的分工清晰钉在脑子里，面试选型绝不糊涂：

| 工具 | 管辖范围 | 典型使用场景 | 核心短板 |
| --- | --- | --- | --- |
| **`docker run` 单容器** | 单机、单服务 | 临时起个 Redis/PG 测试、跑一次性脚本 | 多个服务互连全靠手敲，极易漏参数 |
| **`docker compose`** | 单机、多服务栈 | 本地全栈联调、个人小站/演示环境（1 台服务器够用） | 单机挂了全站跟着挂，不支持跨多机自动调度与扩缩容 |
| **`Kubernetes (K8s)`** | 多机集群（10~1000+ 台） | 公司正式生产环境、高可用自愈、弹性扩缩容、零停机发版 | 上手与运维复杂度显著更高 |

<DiagramSlot
  id="cn-dqs-05-container-lifecycle"
  title="一条完整的 Docker Compose 启停与数据留存生命周期"
  type="状态流转图"
  goal="帮新手直观记清 stop / start / down / down -v 四条命令对容器、网络、持久化卷的不同杀伤力"
>

- **整体布局**：横向状态轴，上方表示「容器与网络状态」，下方单独画出一条绿色生命线表示「Named Volume（数据库数据）」。
- **核心元素与标注**：
  - `compose.yaml` →(`up -d`)→ `Running 运行中（容器 ✅ / 网络 ✅ / 卷 ✅）`
  - `Running` →(`stop`)→ `Exited 已停止（容器保留 / 网络保留 / 卷 ✅）`；`start` 可秒回 Running。
  - `Running` →(`down`)→ `Removed 已清理（容器 ❌ / 网络 ❌ / 卷 ✅ 安全存活！）`；下次 `up -d` 数据原样回来。
  - `Running` →(`down -v` 红警告！)→ `完全销毁（容器 ❌ / 网络 ❌ / 卷 ❌ 数据库灰飞烟灭！）`。
- **关键流向与高亮**：把 `down` 与 `down -v` 之间用红绿分叉醒目对比，彻底打消“删容器就怕丢库”的心理阴影。

</DiagramSlot>

## 5. 常见追问

**第 1 问（校招启蒙）：你日常开发用过 Docker 吗？镜像、容器、仓库分别是什么关系？**
- **实战答法**：“常用。可以把**镜像**理解成只读的类/预制菜谱（打包了代码、运行时和依赖库），**容器**是按这个镜像运行起来的独立隔离实例，同一份镜像可以起很多个互不干扰的容器；**仓库**（如 Docker Hub / Harbor）就是存放和分发镜像的超市。日常开发通过 `pull` 拉镜像、`build` 打自己的镜像、`run` 跑容器。”

**第 2 问（校招夯基）：Docker Compose 里，后端容器怎么连数据库容器？为什么不能写 `localhost:5432`？**
- **实战答法**：“因为每个容器都有独立的网络命名空间（Network Namespace），容器里的 `localhost` 指向的是它自己那张回环网卡，而不是宿主机或隔壁容器。在 Compose 里，所有加入同一个自定义桥接网络的服务会自动注册进 Docker 内置 DNS，所以后端连接串直接写**服务名 + 容器内部端口**（如 `postgres:5432`）。同时还要配 `healthcheck` 和 `depends_on: condition: service_healthy`，防止 DB 容器进程刚启但还没 ready 就让后端连崩。”

**第 3 问（社招入门）：`docker compose down` 和 `down -v` 有什么区别？宿主机暴露数据库端口有什么安全隐患？**
- **实战答法**：“`down` 只停止并删除容器和自定义网络，命名卷（named volume）里的数据完整保留，下次 `up -d` 数据还在；加了 `-v` 会把命名卷一并销毁，生产/开发都极易酿成删库事故。安全上，Linux 上 Docker 的 `-p 5432:5432` 默认绑定 `0.0.0.0` 且会改写 `iptables` 绕过 `ufw` 防火墙，所以 DB/Redis 千万别裸暴露公网端口，必须写成 `127.0.0.1:5432:5432` 或干脆不映射只走内部网络。”

**第 4 问（进阶追问引向底层）：Docker 容器是不是就是一台特别小的虚拟机？**
- **实战答法**：“**不是！** 这是最常见的误区。虚拟机靠 Hypervisor 虚拟硬件，每台都带着一颗完整的独立 Guest OS 内核，启动慢、开销大；而容器直接**共享宿主机的唯一一颗 Linux 内核**，本质上只是被套上了 `Namespace`（隔离视图）、`Cgroups`（限制 CPU/内存）和 `OverlayFS`（分层写时复制文件系统）的普通进程，所以毫秒级就能起来且几乎零额外损耗。”（想亲眼看本机实跑证明？马上跳进下一篇！）

---

**下一篇直达**：已经能熟练驾驭单机 Docker 和 Compose？现在一起掀开引擎盖看内核真相：[容器根本不是轻量虚拟机：Namespace、Cgroups 与 OverlayFS](/07-cloud-native/docker/01-container-internals)，以及 [生产级 Dockerfile 多阶段瘦身与网络存储](/07-cloud-native/docker/02-dockerfile-network-volume)！
