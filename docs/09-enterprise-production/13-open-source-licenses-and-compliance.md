---
title: 开源协议（MIT/Apache/GPL/AGPL）与软件供应链合规实战
description: 别等融资尽调或收到律师函才看懂开源协议：一张光谱看清宽松 vs 传染性协议、GPL/AGPL 避坑红线，以及大厂 CI 里的 SBOM 与 License 自动化门禁。
---

# 开源协议（MIT/Apache/GPL/AGPL）与软件供应链合规实战

> **阅读梯度**：`Lv0 零基础` → `Lv2 社招进阶` ｜ **前置建议**：无，所有写业务代码和做技术选型的工程师必读
> **核心内容**：
> 1. 为什么“GitHub 上能免费 `git clone`”**不等于**“可以随便放进公司闭源商业产品里”；
> 2. **MIT / BSD / Apache 2.0 / LGPL / GPL / AGPL / SSPL** 到底有什么区别，哪些会传染你的闭源源码；
> 3. 为什么 SaaS 公司特别怕 **AGPLv3**，以及 MongoDB/Redis 后来为什么把协议改成了 SSPL/RSAL；
> 4. 大厂在 CI/CD 里怎么用 **SBOM + License 扫描器** 自动拦截违规依赖。

## 0. 没有它之前会发生什么？

想象一下：你是个很有干劲的全栈工程师，为了快速交付一个 AI 图像生成商业产品，随手在 `npm` 或 `pip` 里装了一个好用的开源库。产品上线半年卖了几百万，准备融资做技术尽调（Due Diligence）时，法务跑完依赖扫描脸色一变——你引用的那个小库是 **AGPLv3 协议**，这意味着**哪怕你只是把它部署在自己服务器上提供 SaaS 接口，也必须依法把你整个商业产品的全部核心后端源码开源！**

开源协议不是纸上谈兵的法条，而是**技术选型的硬约束**。在进阶面试和 Tech Lead 面试里，“选型时有没有考虑过 License 合规”往往是一个极其加分的工程成熟度信号。

## 1. 开源协议风险光谱：宽松型 vs 传染型

你可以按“**对闭源商业软件有多友好**”把常见协议排成一条从绿到红的光谱：

<DiagramSlot
  id="ent-oss-01-license-spectrum"
  title="开源协议商业风险光谱：从宽松友好到网络传染红线"
  type="光谱对比图"
  goal="一眼记住 MIT/Apache 可以放心商用，GPL 静态/动态链接会传染，AGPL 连 SaaS 网络调用都会传染"
>
- **整体布局**：一条从左（绿色·宽松）到右（红色·强传染/商用受限）的横向渐变光谱轴，上方排列 6 张协议卡片，下方标注“商业闭源 SaaS 使用结论”。
- **核心元素与标注**：绿色区：`MIT / BSD`（只需保留版权声明）、`Apache 2.0`（加专利授权与修改声明）；琥珀色区：`LGPL`（动态链接通常不传染，修改库本身需开源）、`MPL 2.0`（文件级弱传染）；红色区：`GPLv3`（分发时传染整套衍生作品）、`AGPLv3`（**SaaS 部署也视为分发，直接传染**）。底部小注补充 `SSPL`（Server Side Public License，服务器端公共许可） / `BSL`（Business Source License，商业源码许可）：源码可见，但禁止直接拿去做竞争性托管云服务。
- **关键流向与高亮**：红色高亮“最容易踩坑的隐藏炸弹：AGPL 后端库与未授权商用字体/图片”。
</DiagramSlot>

### 核心协议速查表

| 协议 | 能否闭源商用 | 必须保留版权声明 | 专利授权 | 关键传染/限制条款 | 代表项目 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **MIT / BSD** | ✅ 可以 | 是 | 无明示 | 几乎无限制，商业最友好 | React, Vue, Go 生态多数库 |
| **Apache 2.0** | ✅ 可以 | 是 | **有（显式）** | 修改文件须注明变动，大厂最偏爱 | Kubernetes, Kafka, Spring Boot |
| **LGPL** | ⚠️ 慎用 | 是 | 视版本 | 动态链接通常 OK；静态编译进闭源包有风险 | glibc, FFmpeg（部分组件） |
| **GPLv2/v3** | ❌ 分发传染 | 是 | v3 有 | 二进制分发给客户时须同步开源整套代码 | Linux 内核, Git, MySQL 社区版 |
| **AGPLv3** | ❌ **SaaS 也传染** | 是 | 有 | **通过网络提供服务也触发强制开源** | Grafana(部分), MinIO |
| **`SSPL`（服务器端公共许可） / `RSAL`（Redis Source Available License）** | ⚠️ 限云服务 | 是 | 有 | 不可直接包装成竞争性托管云对外售卖 | MongoDB, Redis 新版 |

> **两个最常被忽视的坑**：
> 1. **开源的“双授权（Dual License）”**：很多项目（如 MySQL 社区版、Qt、MinIO）提供“AGPL/GPL 免费用，不想开源就买商业授权”。
> 2. **“无 License 文件”的 GitHub 仓库**：**默认保留所有版权（All Rights Reserved）**！法律上你连复制使用的权限都没有，绝对不要直接抄进公司项目。

## 2. 工程落地：在 CI 里用 SBOM 与自动门禁堵死风险

**`SBOM`（Software Bill of Materials，软件物料清单）**相当于给你的软件拍一张完整透明的“食品配料表”——自动列出直接引用及嵌套几层的全部间接开源依赖、版本号与许可证协议。不要指望靠工程师人肉点开 500 个传递依赖（Transitive Dependencies）的 README。现代大厂的做法是在 CI 流水线里接入自动化合规检查：

<DiagramSlot
  id="ent-oss-02-sbom-supply-chain"
  title="现代 CI/CD 开源合规与 SBOM 软件物料清单门禁流程"
  type="架构拓扑图"
  goal="看懂从代码依赖锁文件到自动生成 SBOM、拦截 AGPL/高危 CVE 漏洞的闭环"
>
- **整体布局**：从左到右 4 个阶段：代码仓锁文件（`package-lock.json` / `go.sum` / `pom.xml` / `uv.lock`） → 生成 **SBOM**（CycloneDX / SPDX JSON） → 双重扫描引擎（License 协议策略 + Trivy/Grype CVE 漏洞库） → 门禁结果（通过则打包发布 + 存档 SBOM；命中 AGPL/Critical CVE 则直接阻断 PR）。
- **核心元素与标注**：上方标注白名单/黑名单策略（如 `allow: MIT, Apache-2.0, BSD`；`deny: AGPL-3.0, GPL-3.0`）。
- **关键流向与高亮**：绿色放行，红色阻断并回帖到 PR 评论提示具体哪个传递依赖引入了违规协议。
</DiagramSlot>

- **常用免费工具与传递依赖排查命令**：
  ```bash
  # 生成 CycloneDX 格式 SBOM
  syft . -o cyclonedx-json=sbom.json
  # 一键扫描容器镜像漏洞 + 开源协议风险
  trivy image --scanners vuln,license --severity HIGH,CRITICAL --exit-code 1 myapp:latest
  # Node.js / Go 传递依赖快速排查
  npx license-checker --summary --excludePrivatePackages
  go-licenses report ./... --template csv
  ```
- **GitHub Actions CI 门禁 YAML 示例**：
  ```yaml
  name: license-gate
  on: [pull_request]
  jobs:
    scan:
      runs-on: ubuntu-latest
      steps:
        - uses: actions/checkout@v4
        - name: Scan licenses with Trivy
          uses: aquasecurity/trivy-action@0.28.0
          with:
            scan-type: fs
            scanners: license
            exit-code: "1"
            ignore-unfixed: true
            format: table
  ```
- **易忽略的非代码合规盲区**：
  1. **CC（知识共享）协议**：常用于文档和图片——`CC BY-NC` **禁止商用**，`CC BY-SA` 要求衍生作品以相同协议开源；
  2. **商用字体与图片**：微软雅黑/部分免费下载字体并非全平台可商用，产品打包优先选 **思源黑体 / Noto Sans（`SIL OFL` 开放字体许可，支持免费商用并嵌入产品发布）**；
  3. **GPL 静态 vs 动态链接争议**：静态编译进闭源二进制通常明确触发传染；动态链接在法律解释上仍存在灰色地带，商业闭源产品稳妥做法是只用 **LGPL / MIT / Apache 2.0** 或购买商业授权；
  4. **AI 生成代码版权**：部分大模型训练语料含 GPL 片段，企业合规通常开启代码相似度过滤并保留人工评审记录。
- **大厂经验**：把第三方依赖统一收口到私有制品库（如 Harbor / Nexus / Artifactory）并配置代理规则，新包入库时自动审计一次，避免“开发机能跑、合规过不了”。

## 3. 常见追问

- **第 1 问（选型底线）**：*“你在做一个面向 B 端客户的闭源 SaaS 平台，选型开源组件时对 License 有什么底线？”*
  - *答法脉络*：优先选 **MIT / Apache 2.0**（后者带明示专利授权）；避开 **GPL** 分发传染和 **AGPLv3** 的“网络使用即传染”条款（确需使用则改用商业授权或替换为 Apache/MIT 替代品）；对 **SSPL** 确认自己不做转售型托管云；同时在 CI 里接 `Trivy`/SBOM 自动扫描传递依赖，杜绝人工疏漏。
- **第 2 问（CI 落地）**：*“项目里有 800 个间接依赖，怎么防止新人无意引入一个 AGPL 包？”*
  - *答法脉络*：在 PR 流水线里接入 `Syft` 生成 SBOM + `Trivy --scanners license` 黑名单门禁，命中 `AGPL-3.0`/`GPL-3.0` 直接阻断合并；同时用私有制品库（Nexus/Harbor）统一代理拉包。
