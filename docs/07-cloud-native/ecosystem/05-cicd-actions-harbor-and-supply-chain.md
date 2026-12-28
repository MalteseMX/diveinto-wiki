---
title: 现代 CI/CD 流水线与软件供应链安全：GitHub Actions、Buildx、Harbor 与 Trivy/SBOM/SLSA
description: 补齐 ArgoCD 之前的 CI 前半段生命线：深度对比 GitHub Actions、GitLab CI 与 Jenkins，逐行解剖带 Testcontainers、缓存、最小权限与 OIDC 免密钥认证的生产流水线，掌握 Docker Buildx 多架构省钱构建、Harbor 私有仓库架构，以及 Trivy、SBOM、Cosign 签名与 SLSA 溯源构成的供应链安全防线。
---

# 现代 CI/CD 流水线与软件供应链安全：GitHub Actions、Buildx、Harbor 与 Trivy/SBOM/SLSA

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读过 [Dockerfile 多阶段瘦身构建](/07-cloud-native/docker/02-dockerfile-network-volume) 与 [Terraform + Helm + ArgoCD 声明式交付闭环](/07-cloud-native/ecosystem/03-terraform-helm-argocd)
> **核心内容**：
> - 在 `ArgoCD` 把镜像拉进 Kubernetes **之前**，一段生产级 **CI 前半段流水线** 究竟要完成哪 7 道关卡？`GitHub Actions`、`GitLab CI` 和 `Jenkins` 怎么选才不踩坑？
> - 为什么把云厂商永久密钥 `AWS_SECRET_ACCESS_KEY` 塞进 CI Secret 是大忌？看懂 **OIDC 短效联邦认证** 和最小权限 `GITHUB_TOKEN` 的防泄密魔法。
> - 如何用 **`Docker Buildx`** 一条命令同时打出 `amd64 + arm64` 双架构镜像（切到 Graviton/倚天 ARM 机型立省 20%~40% 云账单！），并靠远端层缓存把 15 分钟构建压到 1 分钟？
> - 企业私有镜像仓库 **`Harbor`** 内部有哪些核心组件？为什么删了几百个旧镜像磁盘空间却一点没降（GC 两阶段陷阱）？
> - 面对越来越猖獗的 **`npm`/`PyPI` 依赖投毒与镜像篡改**，如何用 **`Trivy` + `SBOM` + `Cosign` 无密钥签名 + `SLSA` 构建溯源** 筑起一道让黑客无从下手的防线？

## 0. 为什么“我电脑能跑，打包推上去就行”会搞出灭顶之灾？

在 [Terraform + Helm + ArgoCD](/07-cloud-native/ecosystem/03-terraform-helm-argocd) 里，我们看到了 **CD（持续部署）** 有多优雅——ArgoCD 盯着 Git 仓库，只要镜像 Tag 变了，就安全地把新版本拉进 K8s。

**可那个“新鲜出炉的镜像”是从哪儿变出来的？** 很多团队在 CI 前半段还停留在石器时代：

1. **“开发机手打镜像”惨案**：张三在自己 M 芯片的 MacBook 上敲了 `docker build -t app:v1.2 . && docker push`，推上去后 K8s `amd64` 节点直接疯狂报 **`exec format error`** 崩掉；更离谱的是，王五本地 `node_modules` 里混着测试用调试依赖，也被原封不动打进了生产镜像。
2. **长期云密钥泄露事故**：为了让 CI 能推镜像、部署云资源，运维把一颗拥有管理员权限、永不过期的 `AccessKey` 粘贴进了 CI 全局变量。某天一个外部贡献者提了个恶意 PR 改了一行构建脚本，顺手把环境变量 Base64 编码打印/外传了——**20 分钟后，黑客在你的云账号里开了 80 台顶配 GPU 矿机！**
3. **软件供应链盲盒危机**：某周五晚，全行业爆出某个热门压缩库/日志库（类似当年的 Log4j、XZ Utils 后门、被劫持的 npm 包）存在远程执行高危漏洞。老板问：“我们公司 120 个微服务里，到底哪几个镜像装了这个包？”——**全员熬夜翻 `pom.xml` 和 `package.json`，根本不敢保证打进基础镜像底层 OS 的系统库有没有中招！**

**用一句话建立全篇心智模型**：

> **CI 流水线不是简单的“自动化打包脚本”，而是一座全封闭、无私钥、可验证、产得出体检报告和防伪钢印的“现代化无菌镜像工厂”。**

<DiagramSlot
  id="cn-cicd-01-end-to-end-ci-to-gitops"
  title="补齐 ArgoCD 之前的生命线：从 git push 到 K8s 准入放行的完整 CI/CD + 供应链闭环"
  type="全链路工厂流水线图"
  goal="一口气串起 CI（造镜像 + 验安全 + 盖钢印）与 CD（ArgoCD 拉取 + 准入控制器验钢印）的精确交接边界"
>

- **整体布局**：画布从左到右分为 3 大区：「**CI 无菌工厂（GitHub Actions / GitLab CI）**」→「**仓库与防伪公证层（Harbor + Sigstore）**」→「**CD 与运行准入层（ArgoCD + K8s）**」。
- **核心元素与标注**：
  - CI 区 6 道绿色质检站：① `Lint & Static Check` → ② `Unit Test` → ③ `Integration Test（Testcontainers 真实 PG/Redis）` → ④ `Buildx 多架构构建（amd64 + arm64）` → ⑤ `Trivy CVE 扫描 + 生成 SBOM` → ⑥ `Cosign 签名 + 附带 SLSA 溯源证明`（全程用 **OIDC 短效凭证**，无静态云密钥！）。
  - 仓库区：镜像连同 SBOM、Cosign 签名一起推入 **`Harbor` 企业私有仓库**（标注不可变 Tag `sha-9f3a2b1`，严禁 `latest`！）。
  - 交接动作：CI 机器人向 `gitops-manifests` 仓库提交一条带精准 Digest 的 PR/Commit（只改 `image: harbor.../order@sha256:9f3a...`）。
  - CD 与运行区：**`ArgoCD`** 拉取最新 Git 清单同步到 K8s → **准入控制器（Kyverno / Sigstore Policy Controller）** 拦在 Pod 创建前一秒核验：**“这颗镜像有我们 CI 盖的防伪钢印吗？”** 通过才放行创建 Pod！
- **关键流向与高亮**：用红色虚线拦在站 ⑤ 与站 ⑥ 之间标注「出现未豁免 `CRITICAL` 漏洞 → 直接熔断流水线，脏镜像禁止入库！」。

</DiagramSlot>

## 1. 三大 CI 平台架构对比：`GitHub Actions` vs `GitLab CI` vs `Jenkins`

选对流水线引擎，能省掉团队一半的运维白头发。三者核心差异本质上是 **“托管省心度 vs 私有化掌控力 vs 历史生态包袱”** 的三角权衡：

| 对比维度 | `GitHub Actions` | `GitLab CI` | `Jenkins` |
| :--- | :--- | :--- | :--- |
| **核心架构** | 事件驱动 YAML 工作流，托管 Runner（也可自建 ARC K8s Runner） | 与 GitLab 代码库原生一体，`.gitlab-ci.yml` + 轻量 `gitlab-runner` | JVM 主从架构（Controller + Agent），重度依赖 Groovy/Plugin 生态 |
| **部署与维护成本** | **极低**（SaaS 开箱即用；代码已在 GitHub 首选） | **中低**（私有化一体化神器，顺带集成 MR/镜像库/密钥） | **极高**（插件升级地狱、单点 Controller 内存膨大、升级常炸） |
| **复用与扩展方式** | `Reusable Workflows` + 庞大 Action 市场（**注意防第三方 Action 投毒！**） | `include` 模板、`CI/CD Components`、原生 Auto DevOps | `Shared Libraries` + 1,800+ 插件 |
| **安全与凭证机制** | 原生 **OIDC**、细粒度 `permissions:`、`Environments` 审批 | 原生 **OIDC/Vault 集成**、Protected Branches/Tags | 需大量插件与手工 RBAC 加固，历史漏洞高发 |
| **最佳适用场景** | 开源项目、出海/初创全栈、代码在 GitHub 的现代团队 | **国内中大厂私有化首选**、金融/政企内网一体化研发平台 | 存量老企业历史流水线维护、极度特殊的异构物理机/嵌入式构建 |

> **一句给新手的直白建议**：如果是今天新建项目，**代码在 GitHub 就无脑上 `GitHub Actions`，代码需私有化部署就无脑上 `GitLab CI`**；**千万别再为了“经典”从零搭一套 Jenkins 折磨自己！**

## 2. 生产级 `GitHub Actions` 完整流水线解剖（含 OIDC 与最小权限）

下面是一份去掉废话、直接对照大厂安全红线的完整 YAML 骨架。我们重点拆解其中的 **依赖缓存、Testcontainers 真实集成测试、`GITHUB_TOKEN` 最小权限、OIDC 免密钥认证、Buildx 多架构与供应链签名**！

```yaml
# .github/workflows/ci-build-release.yml
name: CI Build, Scan & Sign

on:
  pull_request:
    branches: [main]
  push:
    branches: [main]

# 铁律 1：默认把 GITHUB_TOKEN 压到只读最小权限，绝不给全库 write-all！
permissions:
  contents: read

concurrency:
  group: ci-${{ github.workflow }}-${{ github.ref }}
  cancel-in-progress: true # 连续 push 新提交时，自动取消旧的无用构建省钱！

jobs:
  verify:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout code
        uses: actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683 # 锁死 40 位 Commit SHA，防 tag 被投毒替换！

      - name: Setup JDK 21 with Maven cache
        uses: actions/setup-java@c5195efecf7bdfc987ee8bae7a71cb8b11521c00
        with:
          distribution: temurin
          java-version: "21"
          cache: maven # 自动缓存 ~/.m2 依赖，省去每次重新下载几百 MB！

      - name: Lint, Unit Test & Testcontainers Integration Test
        # 注意：ubuntu-latest 自带 Docker Daemon，Testcontainers 可直接拉起真实 PostgreSQL/Redis 容器跑测试！
        run: mvn -B verify -Dspring.profiles.active=test

  build-and-sign:
    needs: verify
    if: github.event_name == 'push' && github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    # 铁律 2：只给真正发布镜像的 Job 授 id-token 权限，PR 阶段绝不拿云凭证！
    permissions:
      contents: read
      id-token: write       # 允许向云厂商/Sigstore 申请短期 OIDC 令牌
      packages: write
      attestations: write   # 允许生成 SLSA 构建溯源证明
    steps:
      - uses: actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683

      # 铁律 3：OIDC 联邦认证，彻底告别永久 AWS_SECRET_ACCESS_KEY！
      - name: Assume AWS Role via OIDC (15-min temp creds)
        uses: aws-actions/configure-aws-credentials@e3dd6a429d7300a6a4c199c26e0e117bcd3e0976
        with:
          role-to-assume: arn:aws:iam::123456789012:role/github-ci-deployer
          aws-region: ap-southeast-1

      - name: Set up QEMU & Docker Buildx
        uses: docker/setup-qemu-action@49b3bc8e6bdd4a6f7deb95055f06c38d1666752b
      - uses: docker/setup-buildx-action@b5ca514318bd6ebac0fb2aedd5d36ec1b5c232a2

      - name: Login to Harbor
        uses: docker/login-action@9780b0c442fbb1117ed29e0efdff1e18412f7567
        with:
          registry: harbor.corp.example.com
          username: ${{ secrets.HARBOR_ROBOT_USER }}
          password: ${{ secrets.HARBOR_ROBOT_TOKEN }}

      - name: Build & Push Multi-Arch Image (amd64 + arm64) with Registry Cache
        id: build
        uses: docker/build-push-action@263435318d21b8e681c14492fe198d369a7d1193
        with:
          context: .
          platforms: linux/amd64,linux/arm64
          push: true
          tags: harbor.corp.example.com/shop/order-svc:sha-${{ github.sha }}
          cache-from: type=gha
          cache-to: type=gha,mode=max # 缓存多阶段构建中间层，二次构建提速 5~10 倍！

      - name: Scan Image CVEs with Trivy (Block CRITICAL/HIGH)
        uses: aquasecurity/trivy-action@6c175e9c4083a928ca23b02943b9f56565661487
        with:
          image-ref: harbor.corp.example.com/shop/order-svc@${{ steps.build.outputs.digest }}
          format: sarif # SARIF：静态分析与安全漏洞扫描结果的标准 JSON 交换格式
          severity: CRITICAL,HIGH
          ignore-unfixed: true # 务实策略：尚无官方补丁的漏洞先告警追踪，不无脑卡死紧急发布
          exit-code: "1"

      - name: Generate CycloneDX SBOM
        uses: anchore/sbom-action@e1347f1f89598d779be200b7121b60623354b84a
        with:
          image: harbor.corp.example.com/shop/order-svc@${{ steps.build.outputs.digest }}
          format: cyclonedx-json
          output-file: sbom.cdx.json

      - name: Keyless Sign Image with Cosign (OIDC + Fulcio + Rekor)
        run: |
          cosign sign --yes \
            harbor.corp.example.com/shop/order-svc@${{ steps.build.outputs.digest }}

      - name: Generate SLSA Provenance Attestation
        uses: actions/attest-build-provenance@c074443f1aee8d4aeeae555aebba3282517140ec
        with:
          subject-name: harbor.corp.example.com/shop/order-svc
          subject-digest: ${{ steps.build.outputs.digest }}
          push-to-registry: true
```

**停下来重点看懂这份 YAML 里的 4 个顶级大厂细节：**

1. **为什么第三方 Action 必须锁 40 位 Commit SHA，而不是 `@v4`？**
   Git 的 Tag（如 `v4`）是**可移动的指针**！2025 年就真实发生过热门开源 Action（如 `tj-actions/changed-files` 事件）的 Tag 被黑客恶意强推劫持，所有写着 `@v4` 的仓库在一夜间集体把 Secret 吐进了公开构建日志！锁死完整 Commit SHA 才能保证每次跑的都是你审查过的那一版代码。
2. **为什么用 `Testcontainers` 而不是 Mock 数据库或内存库 H2？**
   很多 Java 团队在单测里用 H2 模拟 PostgreSQL/MySQL，结果 `JSONB`、`FOR UPDATE SKIP LOCKED`、窗口函数语法全不一致，测试全绿、上线全挂。`Testcontainers` 在 CI 执行时自动拉起一颗真实的 Docker PostgreSQL 16 容器跑 Flyway 迁移和 SQL 集成测试，测完自动销毁——**既真实又干净！**
3. **注意扫描与推送顺序的微调（Lv3 严谨视角）**：先分清两个镜像标识——**`Tag`**（如 `:v1.2`，像书签一样可被覆盖改写）与 **`Digest`**（即 `@sha256:...`，按镜像实际字节算出的唯一不可变防篡改指纹）。上面示例先推了镜像拿到 Digest 再扫描，在极高安全要求公司通常采用 **“先推到隔离区 `staging-repo` 或本地加载扫描，通过后再 `cosign sign` 并同步/晋升到 `prod-repo`”**——配合准入控制器只认带签名 Digest 镜像，即使未扫描的镜像刚推上去，也绝不可能被生产集群拉起运行！
4. **OIDC 免长期云密钥到底是怎么变魔术的？**

<DiagramSlot
  id="cn-cicd-02-github-oidc-auth"
  title="告别永久 AccessKey：GitHub Actions OIDC 免密钥短效联邦认证全流程"
  type="跨系统信任握手时序图"
  goal="彻底看懂为什么 CI 里不存任何云厂商密码，却依然能安全地拿到 15 分钟有效的临时操作权限"
>

- **整体布局**：从左到右三列泳道：`GitHub Actions Runner（构建任务）`、`GitHub OIDC Provider（发证中心）`、`AWS IAM / 阿里云 RAM STS（云权限网关）`。
- **核心元素与标注**：
  - 步骤 ①：Job 启动时 Runner 申请身份，GitHub OIDC Provider 签发一份**短命 JWT**（包含关键声明：`iss = token.actions.githubusercontent.com`、`sub = repo:org/order-svc:ref:refs/heads/main`，签名用 GitHub 私钥）。
  - 步骤 ②：Runner 把这份 JWT 呈交给云端 STS（`AssumeRoleWithWebIdentity`），**全程无需任何静态密钥！**
  - 步骤 ③：云端 STS 拉取 GitHub 公开公钥验证签名，并严格比对**信任策略条件**——例如只允许 **`org/order-svc` 仓库的 `main` 分支** 扮演该角色！（如果来自外部 Fork 的恶意 PR，`sub` 不匹配，直接拒签 **`403`**！）。
  - 步骤 ④：验明正身，STS 下发一套**仅活 15 分钟、且只允许推镜像到指定仓库**的临时凭证（`AccessKeyId + Secret + SessionToken`）。
- **关键流向与高亮**：底部红绿对比框——左侧红标「旧方案：永久密钥躺 Secret → 一旦泄漏危害几年」；右侧绿标「OIDC 方案：无静态密钥 + 绑定仓库与分支 + 自动过期！」。

</DiagramSlot>

*(补充红线：在 `pull_request_target` 触发器下**极其危险**——它会用主分支高权限运行外部 Fork 的 PR 代码！除非明确知道自己在做什么且绝不检出执行 PR 分支代码，否则严禁滥用。)*

## 3. `Docker Buildx` 多架构构建与缓存后端：切换 ARM 省下 30% 云账单

为什么现代大厂都在推多架构镜像（`linux/amd64` + `linux/arm64`）？

原因非常现实：**省真金白银！** 无论是 AWS 的 **Graviton**（如 `c7g`/`m7g`/`r7g`）、还是阿里云的 **倚天 710** ARM64 服务器，在同等核数与内存下，相比传统 Intel/AMD `x86_64` 实例**通常便宜 20%~40%，而且高并发能效比还更高**（详见 [从零选服务器与 FinOps 降本](/09-enterprise-production/01-server-selection-cost-and-icp)）。

但你不能维护两套镜像标签（如 `order:v1-x86` 和 `order:v1-arm`）让运维手工分辨哪台节点该拉哪个！**`Docker Buildx` 基于 OCI Image Index（Manifest List）给出了优雅解法**：对外依然只有一个统一标签 `order-svc:sha-9f3a`，背后其实是一张“菜单目录”。

<DiagramSlot
  id="cn-cicd-03-buildx-multiarch-cache"
  title="Buildx 多架构镜像清单（Manifest List）与远端层缓存加速原理"
  type="存储索引与加速对比图"
  goal="一口气看懂“一个镜像 Tag 怎么同时通吃 Intel 服务器和 Mac/ARM Graviton 节点”，以及 BuildKit 缓存后端为何让构建提速 10 倍"
>

- **整体布局**：上半部分画「OCI Manifest List 目录结构 + 节点自动拉取」，下半部分画「QEMU 模拟慢速构建 vs 原生 ARM Builder + 远端缓存提速对比」。
- **核心元素与标注**：
  - 上半区：统一入口标签 `order-svc:sha-9f3a` 指向一份 **Manifest Index JSON**（菜单），内含两条记录：`linux/amd64 → sha256:aaa111` 与 `linux/arm64 → sha256:bbb222`；右侧画两台 K8s 节点分别拉取同一 Tag——x86 节点自动下载 `aaa111`，AWS Graviton ARM 节点自动下载 `bbb222`（对业务完全透明！）。
  - 下半区对比：
    - 慢速陷阱：在 `amd64` Runner 上靠 **QEMU 软件翻译 CPU 指令** 编译 Rust/Go/C++ 的 `arm64` 镜像 → **慢 5~10 倍（20 分钟）！**
    - 现代正解：① 语言原生交叉编译（如 Go 设 `GOOS=linux GOARCH=arm64` 几乎 0 损耗）或 **双原生 Builder（1 台 amd64 + 1 台 arm64 远程 BuildKit 拼装同一张 Manifest）**；② 配置 **`cache-from / cache-to`** 远端缓存（`type=gha` / `type=registry` / `type=s3`），复用未变动的依赖安装层，将二次构建压到 **`50 秒`**！
- **关键流向与高亮**：高亮标注“**不要在 Dockerfile 里把代码 `COPY . .` 写在 `mvn dependency` / `npm ci` 之前**”，否则改一行注释就会废掉整条缓存链！

</DiagramSlot>

**四种常见 BuildKit 缓存后端怎么选？**
- **`type=gha`**：GitHub Actions 专用，配置最省事，注意免费存储额度上限（超过 10GB 会 LRU 淘汰，大项目记得加 `scope=` 分隔离！）。
- **`type=registry`（推荐私有化/Harbor 通用）**：直接把中间缓存层以独立 tag（如 `:buildcache`）推到 Harbor/ECR，`mode=max` 保存所有多阶段中间层，跨 Runner 节点 100% 共享。
- **`type=s3`**：自建大型 BuildKit 集群时存对象存储，便宜且无容量上限。
- **`type=inline`**：最简单但只存最终产物层的元数据（**不缓存多阶段构建中 builder 阶段的安装层！**），效果最弱。

## 4. `Harbor` 企业级私有镜像仓库：不只是“能推拉镜像的网盘”

开发测试可以用公共 Docker Hub，但企业生产绝对不能把闭源核心代码打成的镜像放公网上，也扛不住 Docker Hub 臭名昭著的匿名拉取限流（Pull Rate Limit）。开源界事实标准的企业私有仓库就是 CNCF 毕业项目 **`Harbor`**。

<DiagramSlot
  id="cn-cicd-04-harbor-architecture"
  title="Harbor 企业级私有镜像仓库内部架构与关键治理能力"
  type="组件拓扑架构图"
  goal="看懂 Harbor 如何在原生 Docker Registry 之上补齐企业级 RBAC、复制、代理缓存、漏洞扫描与两阶段 GC 垃圾回收"
>

- **整体布局**：左侧是客户端（CI 推镜像、K8s 节点拉镜像、海外机房 Harbor），中间是 Nginx 反向代理入口，右侧展开 Harbor 核心模块与存储底座。
- **核心元素与标注**：
  - 入口层：`Proxy (Nginx)` 统一分发 `/v2/` 镜像流向与 Web UI/API 流量。
  - 控制核心：`Core`（管理 Project 项目隔离、RBAC 权限与 **Robot Account 机器人账号**、Webhook 事件、**不可变 Tag 规则 Immutable Tag** 与保留策略） + **`JobService`**（异步执行任务：多地域复制、清理 GC、定时扫描）。
  - 镜像与安全层：`Registry (Distribution)`（实际处理 Blob 层读写，背后接 **S3/OSS 对象存储**） + 内置 **`Trivy` 扫描器**（入库自动扫 CVE） + 元数据库 `PostgreSQL` & 任务队列 `Redis`。
  - 外侧两项高价值能力连线：
    - ① **Proxy Cache（代理缓存）**：拉取 `docker.io/library/nginx` 缓存到本地，彻底免疫 Docker Hub 限流与跨境抖动！
    - ② **Replication（跨地域复制）**：主区域 Harbor 新推镜像后自动异步推/拉至欧洲/新加坡分仓库（满足灾备与就近极速拉起 Pod！）。
- **关键流向与高亮**：右下角特别标出红框警示：**「两阶段 GC 垃圾回收：在 UI 里删除 Tag ≠ 释放硬盘！必须跑 Mark-and-Sweep GC 才会真正清理孤立 Blob 层！」**

</DiagramSlot>

Harbor 生产运维有三条必知铁律：
1. **不可变标签（Immutable Tag）+ 严禁 `latest`**：在 `prod` 项目下开启规则，禁止覆盖任何匹配 `sha-*` 或 `v*.*.*` 的 Tag。这样既能保证上周五发过的 `v1.2.3` 永远和今天拉下来的字节 100% 一致，也能防止被误操作或内鬼覆盖偷梁换柱。
2. **机器人账号（Robot Account）替代个人密码**：给 CI/K8s 配专属项目级最小权限 Robot Token（CI 只有 `push`，K8s `imagePullSecrets` 只有 `pull`），并设过期时间定期轮换，别把 admin 密码写进脚本！
3. **两阶段 GC（Garbage Collection）与磁盘暴满惨案**：镜像由共享 Blob 层组成，为了防误删其他 Tag 正在引用的基础层，你在 UI 点“删除 Tag”只是删了**引用索引**，真实大文件还躺在硬盘/对象存储里！必须配置定时 **GC 任务（标记未引用 Blob → 清理 Sweep）** 和 **Tag Retention 保留策略**（例如只留最近 30 个构建 + 所有带 `prod-` 标签的镜像）。早期版本执行 GC 需短暂切到只读模式（影响 CI 推送），务必安排在凌晨低峰窗口！

## 5. 现代软件供应链安全：防依赖投毒、防镜像篡改、可秒级溯源

**过去大家只防“外网攻击我写的接口”，今天黑客早就换了更省事的打法——攻击你的构建链！** 只要在你引用的某个小工具库里塞 5 行代码，或者偷偷替换了仓库里的一颗镜像，你再严密的 WAF 防火墙也形同虚设。

<DiagramSlot
  id="cn-cicd-05-supply-chain-threat-map"
  title="软件供应链攻击地图与四道现代防御盾牌"
  type="攻击链与防御映射图"
  goal="一口气看懂依赖投毒、依赖混淆、CI 篡改与镜像掉包四大真实攻击手法，以及 Lockfile/Trivy/SBOM/Cosign/SLSA 各挡哪一关"
>

- **整体布局**：上方画一条横向 5 节点「软件诞生链（源码/开源依赖 → 开发机 → CI 构建机 → 镜像仓库 → 生产 K8s）」；每个环节正下方画红色“攻击箭头”与绿色“防御盾牌”。
- **核心元素与标注**：
  - **节点 1（`npm / PyPI / Maven` 依赖）**：红箭 = **Typosquatting（仿冒包名如 `reqeusts`） / 依赖混淆（Dependency Confusion） / 维护者账号被盗投毒**；绿盾 = **Lockfile 锁死哈希 + 私有源代理（Nexus/Artifactory）+ 禁用非必要 `postinstall` 脚本 + Dependabot/Renovate 自动 PR**。
  - **节点 2 & 3（CI 构建与依赖打包）**：红箭 = **恶意 PR 偷 Secret / 第三方 Action 被劫持 / 植入木马**；绿盾 = **Action 锁 SHA + OIDC 免长密 + 隔离构建 + `Trivy` 扫描 + `SBOM` 生成 + `SLSA` 构建溯源**。
  - **节点 4（Harbor 镜像仓库）**：红箭 = **仓库被攻破后掉包镜像字节 / 篡改 Tag**；绿盾 = **Immutable Tag + `Cosign` 无密钥防伪签名 + 按 `@sha256` Digest 引用**。
  - **节点 5（生产 K8s）**：红箭 = **黑客拿 kubeconfig 偷塞未审计的矿机镜像**；绿盾 = **Admission Controller（Kyverno）验签阻断 + 只读根文件系统/非 root 运行**。
- **关键流向与高亮**：用粗绿线将节点 3 → 4 → 5 贯穿标注「**端到端可信链（Chain of Trust）**」。

</DiagramSlot>

### 5.1 **`Trivy` 漏洞扫描与务实阻断策略**

`Trivy`（Aqua Security 开源）是今天最省心的全能漏洞扫描器——能同时扫**容器镜像 OS 包（Debian/Alpine apk）**、**语言依赖（Maven/Go/npm/pip）**、**IaC 配置（Dockerfile/Terraform/K8s YAML）** 甚至不小心提交的明文密钥。

- **新手常踩的“一刀切阻断”坑**：兴冲冲设了 `severity: CRITICAL,HIGH` + `exit-code: 1`，第二天发现某个基础系统库爆了个连官方都还没发补丁的 CVE（Unfixed），结果全公司**所有紧急修 Bug 流水线全部卡死，开发最后烦到直接把 Trivy 注释掉了！**
- **大厂务实分级策略**：
  1. 对 **有官方修复补丁（`--ignore-unfixed`）且 `CRITICAL/HIGH`** 的漏洞 → **直接红灯阻断合并/发版**；
  2. 对暂无补丁或 `MEDIUM/LOW` 漏洞 → 产出 SARIF 报告上传安全中心持续跟踪；
  3. 确认某漏洞在当前业务路径**不可达（Not Affected）** 时，写入带 **到期日期** 的 `.trivyignore` 或标准 **VEX** 豁免文件（严禁永久豁免！），过期自动重新报警；
  4. **治本之道**：把基础镜像换成极简 **`distroless` / `chainguard` / `alpine`**（去掉 curl、bash、python 等多余工具，攻击面和 CVE 数量直接暴降 80%！）。

### 5.2 **`SBOM`（软件物料清单）：下一次“Log4j 大地震”如何在 30 秒内答卷？**

你可以把 **`SBOM`（Software Bill of Materials）** 类比成买回来的零食包装袋背面的 **“完整配料表”**——只不过它是一份机器可读的 JSON，精确记录了这颗生产镜像里到底装了哪些操作系统包、几百个间接依赖库、确切版本号以及开源许可证（顺便防 GPL 传染法务风险！）。

- **两大国际标准格式**：
  - **`CycloneDX`**：由 OWASP 主导，**偏安全导向、轻量简洁、JSON 结构极好用**，原生支持漏洞/VEX 关联，应用研发与微服务团队首选。
  - **`SPDX`**：Linux 基金会 / ISO 国际标准，**偏开源许可证合规与供应链法务审计**，大企业与政企招标常用。
- **核心价值**：每次构建产出 SBOM 存入依赖追踪平台（如开源 `Dependency-Track`）或直接作为 OCI Artifact 附着在镜像旁。下次爆出零日漏洞时，你**根本不需要翻 500 个代码仓库或重新扫描全集群**，在平台里敲一下包名查询，**30 秒就能精准列出受影响的每一个线上服务与版本！**

### 5.3 **`Cosign` 无密钥签名与 `SLSA` 构建溯源级别**

你可能会问：“Harbor 已经用 `@sha256:9f3a...` 算哈希了，不就防篡改了吗？”
**不够！** 如果黑客拿下了镜像仓库服务器，他完全可以同时**换掉恶意镜像 + 把它对应的新 `sha256` 写进部署清单**，K8s 根本不知道“这个 `9f3a...` 到底是不是你们公司正规 CI 构建出来的，还是黑客在自家地下室编的！”

**`Cosign`（Sigstore 生态）用极其巧妙的“无密钥签名（Keyless Signing）”终结了长期私钥管理的噩梦**：

它的核心机制非常优雅——① 构建结束瞬间，CI 在内存里临时生成一对**阅后即焚的私钥/公钥**；② 拿着 GitHub Actions 提供的 OIDC 身份令牌去找公共/企业自建的 **`Fulcio CA`**（短命代码签名证书颁发中心），换取一张**仅有效 10 分钟、并在主题字段里焊死了构建仓库与分支身份**的签名证书；③ 用临时私钥对镜像 `@sha256` Digest 和 **SLSA Provenance**（记录源码 Commit、构建命令与流水线身份的防篡改溯源 JSON）完成签名；④ 把签名记录写入只增不删的 **`Rekor`**（公共透明账本日志，类似证书透明日志 CT，用来在日后证明“签名那一刻证书确实合法有效”），最后**当场销毁临时私钥**！从此既不用苦苦保管永久私钥，生产 K8s 准入控制器也能精准验明“这个镜像确实来自官方受保护分支 CI”。

<DiagramSlot
  id="cn-cicd-06-cosign-slsa-verification"
  title="Cosign 无密钥签名（Fulcio + Rekor）与 K8s 准入验签阻断闭环"
  type="签名公证与准入校验流程图"
  goal="彻底看透“没有长期私钥怎么还能做数字签名防伪”，以及 SLSA 溯源证明如何挡住黑客在仓库或开发机偷换镜像"
>

- **整体布局**：左侧为「CI 签名端（Build 完成瞬间）」，中间为「Sigstore 两大公共/自建信任组件（`Fulcio CA` + `Rekor 不可篡改透明日志`）」，右侧为「生产 K8s 集群（`Kyverno / Sigstore Policy Controller` 准入网关）」。
- **核心元素与标注**：
  - ① CI 临时在内存生成一对**阅后即焚密钥对**（用完即毁，零私钥落盘！）。
  - ② CI 拿着 GitHub **OIDC 身份令牌**去找 **`Fulcio`** → 签发一张**仅活 10 分钟的短命代码签名证书**（证书上焊死了构建者身份：`github.com/org/order-svc/.github/workflows/ci.yml@refs/heads/main`）。
  - ③ 用临时私钥给镜像 Digest + **SLSA Provenance 溯源 JSON**（记录代码 Commit、编译命令、Runner 环境、全部输入依赖哈希）签名。
  - ④ 将签名事件写入只增不删的 **`Rekor` 公共透明账本**（类似区块链/CT 日志，留下不可篡改的时间戳证明“签名发生时证书确实有效！”）→ 随后**销毁临时私钥**，并把 `.sig` 与 `.att` 存回 Harbor。
  - ⑤ 部署 Pod 时，**K8s 准入控制器**核验：镜像是否具备合法签名？证书 `sub` 是否真的来自**官方主干 CI 流水线**？有没有被人在仓库偷换？—— **张三本地手推的未签名镜像当场红叉阻断 `Admission webhook denied`！**
- **关键流向与高亮**：底部标尺画出 **`SLSA`（Supply-chain Levels for Software Artifacts）四档演进**：`L1（有自动构建溯源文档）` → `L2（托管 CI 构建 + 签名防篡改）` → `L3（强隔离不可被用户脚本篡改的构建环境 + 零本地手工凭据）`（注：2023+ v1.0 Build Track 为 L0~L3）。

</DiagramSlot>

*(核心常识：很多团队做到 **SLSA L2 / L3 Build Track** —— 用受保护的托管构建服务、锁死工作流定义、自动产出带签名的 `Provenance` 并由准入控制器强制验签——就已经能挡住 99% 的仓库篡改与私自发版风险！)*

### 5.4 `npm` / `PyPI` 依赖投毒实战防坑与生产排障清单

既然源码供应链的第一环就是语言包管理器，下面四条是任何全栈与后端项目都应该在第一天落地的低成本硬规定：

1. **严禁忽略或篡改 Lockfile，CI 一律使用锁定安装命令**：Node 项目 CI 必须用 `npm ci` / `pnpm install --frozen-lockfile` 而非 `npm install`；Python 项目使用 `uv sync --frozen` / `pip install --require-hashes`；Go 项目启用 `go.sum` 校验与 `-mod=readonly`。这样即使某个间接依赖昨晚在公网被黑客强推了一个恶意补丁版本，今天的 CI 构建也绝不会静默拉下它！
2. **警惕“依赖混淆（Dependency Confusion）”攻击**：假如你们公司内部有一颗叫 `acme-auth-utils` 的私有包，如果包管理器同时配置了“优先查公网或版本更高者胜出”，攻击者只需要在公网 `npm`/`PyPI` 注册一个同名且版本号标成 `99.9.9` 的恶意包，你的 CI 就会兴高采烈地把它拉进内网！解法：给内部包加公司专属 Scope/前缀（如 `@acme/auth-utils`），并在私有源代理（Nexus/Artifactory/Harbor）里配置路由规则——**凡属内部前缀，绝不回源公网镜像站！**
3. **默认警惕恶意安装钩子脚本**：不少 `npm` 投毒包并不等你调用它的函数，而是在 `package.json` 的 `postinstall` 里直接执行脚本偷走 `~/.ssh`、`~/.aws` 或环境变量。CI 安装依赖时可配合 `--ignore-scripts` 并仅对已知需要编译原生模块的少数包显式放行，或者采用最小权限只读构建容器。
4. **生产排障速查：流水线卡死或镜像拉取报 `exec format error` / `MANIFEST_UNKNOWN`？**
   - 节点报 `exec format error` → 立刻跑 `docker buildx imagetools inspect <镜像:Tag>`，检查 Index 里是否真的包含该节点的 `os/arch`（大概率某同事手工 `docker build` 覆盖了多架构清单！）；
   - 构建突然变回 15 分钟 → 检查 Dockerfile 层顺序是否被破坏、Buildx `cache-to` 是否缺少 `mode=max`，或 GitHub `type=gha` 缓存是否超过 10GB 配额触发频繁淘汰；
   - Harbor 磁盘告警飙到 95% → 先查 Tag Retention 是否真正执行，再检查定时 **Garbage Collection** 任务是否因推送频繁或失败而停摆；切忌直接 SSH 进 Harbor 容器手动 `rm` Blob 文件（会把数据库索引和存储彻底搞脱节！）。

## 6. 选型权衡（Trade-off）与进阶实战架构视角

1. **构建速度 vs 安全厚度的平衡**：
   如果每个小 PR 都跑一遍 QEMU 多架构编译 + 全量 SBOM + Trivy 联网更新漏洞库，开发人员很快会因为“等一次 CI 要 18 分钟”开始骂娘甚至绕过检查。**正确分层**：PR 阶段只跑快反馈（Lint + 单测 + 关键集成测试 + **增量依赖扫描**，控制在 3 分钟内）；合并到 `main` 主干时才触发完整的多架构 Buildx + 全量 CVE 阻断 + SBOM + Cosign 签名 + GitOps 晋升！
2. **托管 Runner vs 自建 K8s ARC Runner**：
   小团队直接用 GitHub 托管 Runner 省心极了；但当每天几百次构建导致账单暴涨、或需要直连公司内网私有数据库/内网 Harbor 推拉时，切换到自建 **Actions Runner Controller（ARC）** 跑在 K8s Spot 抢占式实例上，往往立省 50%+ 且内网万兆拉缓存飞快——**注意安全红线：绝对不要把公共开源仓库的外部 PR 跑在有内网访问权限的自建 Runner 上！**
3. **公共 Sigstore（Fulcio/Rekor）vs 私有化部署**：
   使用公共 Rekor 意味着你的镜像摘要、仓库 URL 和构建者身份会**公开记录在透明日志里**（虽然不含代码和镜像内容）。涉及极高保密要求的金融/涉密政企团队，可以自建内部 Sigstore 实例或退回使用 **KMS/Vault 托管私钥做 Cosign 签名**，既享受防篡改又避免元数据外泄。

## 7. 常见追问

> **追问 1（Lv1 校招入门）：为什么有了 ArgoCD，我们还要花这么大劲设计 CI 流水线？GitHub Actions、GitLab CI、Jenkins 该怎么选？**
> - **自然作答思路**：ArgoCD 只负责 **CD 后半段**——忠实地把 Git 清单里声明的镜像拉进集群并防止漂移；如果前半段 CI 造出来的镜像本身带漏洞、架构错或者没测过，ArgoCD 只会帮你“更高效地把事故同步到全集群”。选型上看团队场景：开源或代码在 GitHub 的现代团队首选 GitHub Actions（生态丰富、托管省心、OIDC 原生）；国内中大厂需要内网私有化一体化体验的首选 GitLab CI；Jenkins 插件维护和单点成本极高，今天新建项目一般不再从零搭建，仅做存量兼容。

> **追问 2（Lv2 社招进阶）：CI 需要推镜像、部署云资源，怎么避免长期密钥泄露？你们 GitHub Actions 里有哪些安全硬规定？**
> - **自然作答思路**：核心是**彻底消灭静态长期密钥，换用 OIDC 短效联邦认证**。Runner 拿 GitHub OIDC JWT 去换云端 STS 的 15 分钟临时凭证，并在云端信任策略里死死绑定仓库名和 `refs/heads/main`，外部 Fork PR 根本换不到令牌。配套硬规定还有三条：工作流顶层把 `permissions:` 压到 `contents: read` 最小权限，只给发布 Job 授 `id-token: write`；所有第三方 Action 锁死 **40 位 Commit SHA** 防止 tag 被劫持；慎用 `pull_request_target` 检出执行外部 PR 代码。

> **追问 3（Lv2 社招进阶）：公司想从 x86 迁到更便宜的 AWS Graviton ARM 服务器，镜像层怎么平滑过渡？怎么顺带把 12 分钟的 Docker 构建压到 1 分钟？**
> - **自然作答思路**：用 **`Docker Buildx`** 打 **`linux/amd64,linux/arm64` 双架构 Manifest List**，对外保持同一镜像 Tag，节点拉取时自动匹配对应架构的 Digest，业务侧无感知就能混合调度灰度切换 ARM 节省 20%~40% 成本。提速靠三板斧：① 避免在 x86 机器上靠 QEMU 硬模拟编译 C++/Rust，改用语言原生交叉编译或双原生 Builder 并发拼装；② 严格优化 Dockerfile 层顺序（依赖清单先于源码复制）；③ 开启 BuildKit 远端缓存（`cache-from / cache-to` 选 `type=gha` 或 Harbor `type=registry`，注意 `mode=max` 才会缓存多阶段中间层！）。

> **追问 4（Lv3 社招进阶）：你们用 Harbor 遇到过删了几百个旧镜像磁盘空间却不降吗？怎么治？还有 Trivy 每天报一堆漏洞把上线全卡死了怎么办？**
> - **自然作答思路**：Harbor 删除 Tag 只是删了逻辑引用，因为基础 Blob 层被多镜像共享，真实文件必须靠 **`JobService` 跑两阶段 GC（标记未引用 Blob + Sweep 清理）** 配合 Tag Retention 保留策略才能释放磁盘；同时生产项目务必开启 **Immutable Tag** 和最小权限 Robot Account，严禁用 `latest`。Trivy 治理忌讳“一刀切”——我们只对 **`CRITICAL/HIGH` 且已有官方修复补丁（`--ignore-unfixed`）** 的漏洞阻断发版；暂无补丁或低危入库跟踪，误报/不可达路径写带到期时间的 VEX/`.trivyignore` 豁免；根本上则推行 `distroless`/极简基础镜像把多余组件砍掉，漏洞噪音直降 80%。

> **追问 5（Lv3 资深架构）：假设黑客攻破了你们私有镜像仓库，把线上的镜像字节替换了，你整套体系怎么发现并拦截？如果明天再爆一次 Log4j 级别零日漏洞，你怎么在 1 分钟内定位影响面？**
> - **自然作答思路**：靠 **“SBOM + Cosign 无密钥签名 + SLSA 溯源 + K8s 准入验签”** 构成不可篡改的信任链。① 镜像推入后仅凭 Repo Tag 甚至 Sha256 都不够，我们用 **Cosign 无密钥签名**（OIDC + Fulcio 短命证书 + Rekor 透明日志）签署镜像 Digest 和 **SLSA Provenance** 构建溯源证明；K8s 侧部署 Kyverno / Sigstore Policy Controller，在 Pod 创建前强制校验“必须有来自公司官方 main 分支 CI 的合法签名”，仓库被篡改的镜像或开发机私推镜像会被直接拒之门外；② 针对零日漏洞应急，每次 CI 都会产出 **`CycloneDX` 格式 SBOM** 并集中索引到依赖追踪库，爆雷后直接按组件名+版本反查全量生产镜像，30 秒内精准锁定受影响清单，而非人肉翻几百个仓库。
