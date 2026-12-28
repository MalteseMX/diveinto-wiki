---
title: 现代复杂权限（RBAC → ABAC → ReBAC / Zanzibar）与无密码登录（Passkey / WebAuthn + TOTP 2FA）
description: 彻底讲透权限模型从角色爆炸到 Google Zanzibar 关系图谱（OpenFGA / SpiceDB 与 Zookie 一致性防幽灵越权）、WebAuthn/Passkey 免疫钓鱼与拖库的底层密码学时序，以及 TOTP 六位动态码与恢复码工程实现。
---

# 现代复杂权限（RBAC → ABAC → ReBAC / Zanzibar）与无密码登录（Passkey / WebAuthn + TOTP 2FA）

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先阅读 [现代 Web 安全、鉴权与实用工程密码学](/01-cs-fundamentals/10-web-security-and-crypto) 与 [真实业务高频基建：账号登录防刷、支付与越权](/09-enterprise-production/05-auth-payment-risk-and-timezone)，零基础也可顺畅读懂。
> **核心内容**：
> 1. 为什么小团队最好用的 `RBAC`（按角色分权）一旦遇到协作文档、多级组织和细粒度分享就会瞬间崩盘，以及 Google **`Zanzibar` / `ReBAC`（基于关系的权限模型）** 怎么用一张关系图优雅统管亿级文档权限，并用 **`Zookie`** 解决“刚踢出群却还能偷看文档”的经典幽灵越权（New Enemy 问题）。
> 2. 为什么密码加短信验证码防不住高仿钓鱼网站和数据库拖库，而 **`Passkey`（通行密钥 / WebAuthn）** 靠非对称公私钥 + 安全芯片 + 域名硬绑定，让假网站连一口密码渣都偷不到，还能跨设备安全同步。
> 3. 你每天在手机认证器里看到的 **6 位动态数字（`TOTP 2FA`）** 根本不需要联网，底层到底怎么靠“共享密钥 + 当前时间除以 30 秒”算出一模一样的数字，以及时间偏差容错、防重放与一次性恢复码怎么存才不翻车。

## 0. 没有它之前会发生什么？

把你放进一家飞速扩张的 B 端 SaaS 协作文档公司（类似飞书文档、Notion 或 Google Drive），你同时负责**账号安全**和**权限系统**。上线半年后，产品和客服一天内甩给你三起惊魂工单：

- **工单 A（权限模型崩塌）**：销售团队提出需求：“文档 A 属于华东大区，部门总监默认可编辑；但张三把文档 A 的‘只读链接’单独分享给了外包实习生小李；另外只要在‘财务审查组’里的成员都能评论这个文件夹下的所有子文档；而且**一旦张三离职，小李通过某项目组间接拿到的编辑权必须 1 秒内失效**！”老系统里只有 `admin`、`editor`、`viewer` 三个角色，研发硬拼出来的角色表已经涨到了 **1400 多个奇葩角色**（如 `east_china_temp_docA_commenter_except_intern`），改一行权限要通宵核对 SQL。
- **工单 B（管理员被钓鱼拖库）**：公司财务主管收到一封伪装极逼真的邮件“企业邮箱异常，请立即重新登录”，网址只把字母 `o` 换成了数字 `0`（`doc0-corp.com`）。他熟练地输入了账号密码，甚至把手机刚收到的 **6 位短信验证码**也填了进去——黑客后台机器人 0.5 秒内拿走这套凭据登录真站，转走了核心合同和客户名单。**传统密码 + 短信码在实时中间人钓鱼网站面前几乎是裸奔的！**
- **工单 C（幽灵越权事故）**：研发总监把一个即将被辞退的员工小赵从“核心研发组”移除了，30 秒后又把一篇绝密收购方案发到“核心研发组”群里并顺手丢了个链接给小赵的直属上司——因为权限系统的缓存副本还没追上删除操作，小赵刷了一下旧链接，**竟然把绝密方案全文读走了**！

这三个看似风马牛不相及的惨案，背后对应着现代大厂身份与访问控制（IAM）的两大核心演进：
1. **授权（Authorization，你能碰什么）**：从 `RBAC` → `ABAC` → **`ReBAC`（Google Zanzibar / OpenFGA / SpiceDB）**。
2. **认证（Authentication，你到底是谁）**：从“密码 + 短信码” → **`Passkey / WebAuthn` 无密码认证** + **`TOTP 2FA` 离线双因素兜底**。

> **核心结论**：**好认证的核心是“让秘密永不离开设备、且数学上死绑真实域名”；好授权的核心是“承认现实世界的权限本质是一张关系网络，并用严格一致性令牌守住撤权那一瞬间”。**

## 1. 第一步直觉方案与它的致命缺陷

在零基础视角（`Lv0` → `Lv1`），几乎每个后端新手都会先用最省事的直觉方案交差：

| 领域 | 新手直觉方案 | 业务规模放大后的致命缺陷 |
| --- | --- | --- |
| 权限校验 | 在业务表里建 `user_role` + `role_permission`，接口写 `if (role == 'admin')` | 无法优雅表达**资源实例级归属**与**层级继承**；每来一种细粒度组合就新建一个角色，瞬间发生**角色爆炸** |
| 规则补丁 | 在代码里堆 `if (doc.dept == user.dept && !doc.archived && ...)` | 权限判断散落 30 个微服务，谁也说不清“张三到底能看哪些文档”，审计报告直接交白卷 |
| 用户登录 | 数据库存密码哈希 + 短信 6 位码 | 密码复用被撞库、弱口令被爆破、**高仿钓鱼网站 1 秒转走密码和短信码**，短信通道还会被海外盗刷 |
| 权限缓存 | 把 `canView(user, doc)` 结果扔进 Redis 缓存 5 分钟 | 权限刚撤回但缓存未失效，叠加新建秘密写入，**刚好漏出“旧权限读新机密”的幽灵越权** |

我们先从“授权模型三代进化”拆起，再一步步亲手推演出 Passkey 和 TOTP 的每一颗齿轮。

## 2. 现代核心原理深度解剖

### 2.1 复杂权限模型三代进化：RBAC → ABAC → ReBAC（Zanzibar）

#### 1）第一代 `RBAC`（基于角色的访问控制）与它的天花板
先把零基础概念翻译成人话：**RBAC（Role-Based Access Control）** 就像公司发工牌——不直接给“张三”逐一开 50 个系统的门禁，而是先定义“财务工牌”“研发工牌”等角色（Role），再给每个角色挂权限（Permission），最后把人放进角色里。

- **优点**：直观、好懂、管理后台界面清爽，90% 的内部 OA、CMS、标准后台管理系统（只有粗粒度菜单与按钮权限）用 RBAC 就绰绰有余。
- **致命痛点**：RBAC 只擅长回答 **“这个岗位通常能做什么类型的事”**（如“所有编辑能改文章”），但极其不擅长回答 **“张三能不能改 *ID 为 9527 的这一篇* 文章”**。一旦业务要求“张三只能编辑 *自己建的* 或 *所在部门经理分享给他的* 或 *某个协作群可见的* 文档”，要么在每个业务接口里硬编码 `if (doc.ownerId == userId)`，要么陷入灾难性的**角色爆炸**。

#### 2）第二代 `ABAC`（基于属性的访问控制）与它的排查噩梦
为了补上 RBAC 的短板，行业提出了 **ABAC（Attribute-Based Access Control）**。大白话就是“写一堆 `if-else` 条件策略规则”，规则可以同时引用四类属性：
- **主体属性（Subject）**：张三的部门、职级、入职年限、是否是正式员工。
- **资源属性（Resource）**：文档的机密等级、所属项目、创建时间、是否归档。
- **动作属性（Action）**：读、写、删除、分享。
- **环境属性（Environment）**：当前是不是工作日 9~18 点、来源 IP 是否在公司内网 VPN、设备是否已加密。

典型策略引擎是 **OPA（Open Policy Agent，用 Rego 语言写策略）** 或 **AWS IAM Policy**。它的表达力极强——“只有研发部且安全等级 L3 以上员工，在工作时间内通过公司内网 IP 才能导出未归档的报销单”。

**那为什么协作软件、网盘、代码托管平台（GitHub）不单靠 ABAC？** 两个致命硬伤：
1. **“反向查询”几乎算不动**：当用户打开首页问“请列出**所有我有权查看的文档**（分页 20 条）”时，ABAC 规则里混杂着动态属性、时间、网段和外部函数，数据库根本没法给这种任意布尔表达式建索引，往往只能全表扫完逐条调策略引擎判断，100 万份文档当场卡死。
2. **排查难度极高**：规则分散在几十个 JSON/Rego 策略文件里，还带 `Allow` 与显式 `Deny` 叠加覆盖，运维常常对着日志抓狂：“为什么李四昨天能打开今天打不开了？”

#### 3）第三代 `ReBAC`（基于关系的访问控制）与 Google `Zanzibar`
2019 年，Google 发表了系统领域神级论文 **《Zanzibar: Google's Consistent, Global Authorization System》**。它统一支撑了 Google Drive、YouTube、Google Maps、Calendar、Cloud IAM 等所有产品的权限校验——峰值 **每秒超过 1000 万次权限查询、全球 P95 延迟低于 10 毫秒、可用性超过 99.999%**！

Zanzibar 的核心顿悟简单到令人拍案叫绝：**现实世界里绝大多数复杂协作权限，本质上不是“属性规则”，而是“人与人、人与组、资源与父资源之间的一张关系图”！**

<DiagramSlot
  id="ent-auth-01-rbac-abac-rebac-evolution"
  title="三代权限模型演进对比：RBAC vs ABAC vs ReBAC"
  type="三栏架构对比图"
  goal="让读者一眼看懂三代模型各自靠什么做判定、解决了什么痛点、又各自在什么业务边界撞墙"
>

- **整体布局**：画布从左到右等分为三栏，每栏顶部写模型名与一句大白话口号，中部画数据存储与判定示意，底部列出“典型适用场景”与“致命短板”。
- **核心元素与标注**：
  - 左栏【RBAC 角色模型 · 凭工牌进门】：`用户(张三) → 角色(编辑) → 权限(edit_doc)`。底部标绿“适合内部后台/菜单权限”，标红“实例级分享会角色爆炸”。
  - 中栏【ABAC 属性模型 · 写条件规则】：一个规则引擎框输入 `主体(dept=eng) + 资源(level=L2) + 环境(ip=office, 09:00-18:00)` → 输出 `Allow/Deny`。底部标绿“适合零信任/时间地点/合规强约束”，标红“策略排查难、反向列表查询慢”。
  - 右栏【ReBAC 关系图模型 · 顺藤摸瓜】：画出节点和带标签的连线——`张三 --member--> 研发组 --viewer--> 项目文件夹 --parent--> 文档123`。底部标绿“适合网盘/文档/GitHub/多租户 SaaS”，标黄“不直接管时间/IP 等瞬态环境条件，生产常与 ABAC 轻度组合”。
- **关键流向与高亮**：从左到右顶部画一条进化箭头标注“表达颗粒度越来越细”，用不同底色区分核心判定原语（角色连线 / 布尔表达式 / 有向图可达性）。

</DiagramSlot>

#### 4）深入 Zanzibar 核心：关系元组（Relation Tuple）与图可达判定
在 Zanzibar 以及它的两大现代开源实现 **OpenFGA**（CNCF 项目，Auth0 开源）和 **SpiceDB**（AuthZed 开源）里，全天下所有权限数据都统一存成一种极简的三段式记录，叫做 **关系元组（Relation Tuple）**：

```text
<对象类型:对象ID>#<关系>@<用户或用户集>
```

（为了避免混淆，记住它的口诀：**“某资源的某种关系，归属于谁”**。）下面看几条真实 SaaS 网盘里的关系元组，零基础一眼就能读懂：

```text
folder:q4-plan#owner@user:alice                  # 爱丽丝是文件夹 q4-plan 的拥有者
doc:123#parent@folder:q4-plan                    # 文档 123 的父文件夹是 q4-plan
group:eng#member@user:bob                        # 鲍勃是研发组 eng 的成员
group:frontend#member@user:charlie               # 查理是前端组 frontend 的成员
group:eng#member@group:frontend#member           # 前端组所有成员自动成为研发组成员（嵌套组！）
doc:123#viewer@group:eng#member                  # 研发组成员是文档 123 的查看者
```

注意最后三条的精妙之处——`@` 右侧不仅可以是单个用户 `user:bob`，还可以是一个 **Userset（用户集）** `group:eng#member`！再配上一份声明式的**权限模型 Schema**（下面用 OpenFGA 极简 **`DSL`**［Domain-Specific Language，专门描述权限拓扑而非通用编程的领域专用配置语言］演示）：

```text
model
  schema 1.1

type user

type group
  relations
    define member: [user, group#member]

type folder
  relations
    define owner: [user]
    define editor: [user, group#member] or owner
    define viewer: [user, group#member] or editor

type doc
  relations
    define parent: [folder]
    define owner: [user]
    define editor: [user, group#member] or owner or editor from parent
    define viewer: [user, group#member] or editor or viewer from parent
```

现在业务接口只需要问 OpenFGA 一个极简的问题：**`Check(user:charlie, viewer, doc:123)`**！引擎就会在底层把关系图展开，执行图可达性搜索：

<DiagramSlot
  id="ent-auth-02-zanzibar-tuple-graph"
  title="Zanzibar 关系元组展开与图可达判定路径"
  type="有向图拓扑追踪图"
  goal="直观演示 Check(user:charlie, viewer, doc:123) 如何通过嵌套用户集和父级继承一路找到 True，无需在业务表里写死多层 JOIN"
>

- **整体布局**：左侧画“业务查询请求框”，中央画展开的关系有向图（从左边的用户节点出发，经中间的组与继承边，抵达右边的文档权限节点），右侧底部附一个“数据库关系元组表”缩略框。
- **核心元素与标注**：
  - 起点：`user:charlie`（紫色圆角节点）。
  - 路径一（组嵌套）：`user:charlie` —`member`→ `group:frontend#member` —`member`→ `group:eng#member` —`viewer`→ `doc:123#viewer`（绿色高亮箭头标出“命中最短通路！”）。
  - 路径二（父文件夹继承，另一条备用线）：`user:alice` —`owner`→ `folder:q4-plan#owner` —推导→ `folder:q4-plan#editor` —`parent`继承→ `doc:123#editor` —推导→ `doc:123#viewer`。
  - 节点标注：每个虚线椭圆标出 Schema 规则推导（如 `or editor`、`viewer from parent`）。
- **关键流向与高亮**：标注 ① 检查直接关系（无命中）→ ② 展开 `editor`/`parent` 推导边 → ③ 展开 `userset` 嵌套组 → ④ 命中 `user:charlie` 立即短路返回 `ALLOWED`；并标注环路检测标识 `visited` 防止 A 组包含 B 组、B 组又包含 A 组导致死循环。

</DiagramSlot>

顺带提醒两个真实工程细节：
- **防环（Cycle Detection）**：允许 `group:a#member@group:b#member` 后，管理员一定有可能手滑配出 `A 包含 B、B 又包含 A`。OpenFGA/SpiceDB 引擎查询时必须维护遍历深度上限（如 25 层）与 `visited` 集合防止死循环打爆 CPU。
- **这和图数据库 Neo4j 有什么关系？** 如果你想了解图节点直接指针跳转的存储哲学，可参考 [Neo4j 属性图模型与免索引邻接](/04-databases-nosql-analytics/neo4j/01-graph-model-and-ifa)。Zanzibar 本质上是用**强一致性分布式存储（Google 用 Spanner，开源 SpiceDB 用 CockroachDB/PostgreSQL，OpenFGA 用 PostgreSQL/MySQL）+ 专门的 Userset 图求值索引 + 一致性快照协议**打造出来的“权限专用图引擎”。

#### 5）Zanzibar 最硬核的面试杀招：“New Enemy”幽灵越权与 `Zookie`！
这是架构视角和普通背名词选手的分水岭。先看开头“工单 C”的真实灾难是怎么在**分布式数据库 + 缓存**里发生的：

假设系统为了扛住千万 QPS，把权限图做成了多机房缓存副本（主从同步延迟仅几百毫秒）。现在按时间线发生三步操作：
1. **T1 时刻**：总监把小赵踢出 `group:core#member`（写进主库，生成事务时间戳 `T1`）。
2. **T2 时刻**：总监把一段新收购方案写进 `doc:secret`（文档本身保存在业务数据库，并记录了这次更新发生后的时间点）。
3. **T3 时刻**：小赵点开 `doc:secret`，权限请求被负载均衡打到了**落后了 500ms 的旧缓存副本（时间戳只有 `T0`）** 上！这个旧副本里小赵**还是** `group:core` 的成员，于是大方返回 `ALLOWED`，小赵成功偷看了在他被踢出**之后**才写进来的绝密内容！

在 Zanzibar 论文里，这叫 **New Enemy（新敌人问题）**：一个旧的、本应失效的权限视角，加上一个新写入的敏感内容，两者跨越因果顺序碰撞，制造出“绝不应该存在过”的越权！

<DiagramSlot
  id="ent-auth-03-new-enemy-and-zookie"
  title="New Enemy 幽灵越权时序图与 Zookie（ZedToken）一致性快照修复"
  type="双栏并发时序图"
  goal="一口气看懂为什么哪怕只有 200ms 的主从/缓存延迟，也会让刚被踢走的人看到新机密，以及 Zookie 如何用极低成本根治它"
>

- **整体布局**：左右双栏对比。左栏标题“没有 Zookie：发生 New Enemy”，右栏标题“携带 Zookie：严格因果一致”。每栏垂直画出 4 条泳道：`总监`、`权限库(主/旧副本)`、`业务库(文档)`、`小赵`。
- **核心元素与标注**：
  - 左栏（红框事故）：① `T1` 总监撤回小赵在 `core` 组的成员权（主库更新到 `T1`，副本仍在 `T0`）→ ② `T2` 总监更新绝密文档 `doc:secret`（业务库未保存任何权限版本号）→ ③ `T3` 小赵读 `doc:secret`，权限节点直接查了 `T0` 旧副本 → 返回 `ALLOWED`（红字爆炸标记：“T0 权限读到了 T2 的新内容！”）。
  - 右栏（绿框修复）：① `T1` 撤权后，权限系统返回一个不透明一致性令牌 **`Zookie_T1`** → ② `T2` 总监更新文档前顺手向权限系统拿最新令牌（或沿用 `Zookie_T1`），与文档元数据一起**绑定存进业务表** `docs.zookie = Zookie_T1` → ③ `T3` 小赵读文档，业务服务先读出 `docs.zookie`，调权限检查时传入 **`Check(zhao, view, doc:secret, at_least=Zookie_T1)`** → ④ 发现当前副本只有 `T0`（小于 `T1`），拒绝用陈旧快照！自动等待同步或路由到不早于 `T1` 的最新副本 → 在 `T1` 快照下小赵已被踢出，返回 `DENIED`（绿盾标记：“完美守住撤权瞬间！”）。
- **关键流向与高亮**：强调 Zookie **并不是**“强迫全天下每次查询都走主库锁死性能”——对于普通没变更的老文档，它的 `zookie` 停留在昨天，任何只落后 1 秒的缓存副本都满足“至少和昨天一样新”，**缓存命中率依然高达 95%+，同时 100% 根治了 New Enemy！**

</DiagramSlot>

在 SpiceDB 里，这个令牌叫 **`ZedToken`**；在 OpenFGA 里叫 `consistency` 参数（支持 `MINIMIZE_LATENCY` 与 `HIGHER_CONSISTENCY` 策略按场景权衡）。另外再补一个极其高频的工程坑——**“列出我有权访问的 20 篇文档”（批量列表查询）怎么做才不慢？**

新手最容易踩 **N+1 权限检查陷阱**：先从 MySQL `LIMIT 20` 查出 20 篇文档，再用 `for` 循环调 20 次 `Check`——结果 19 篇没权限，页面只显示 1 篇，翻页彻底乱套！生产上有三种标准解法，按数据量递增选择：
1. **后置批量过滤（Post-filter + BatchCheck）**：适合“大多数候选文档用户都有权看、只是少数私有”的场景，一次拉 50 条做批量并发检查凑够 20 条。
2. **反向展开拿 ID 集（ListObjects / LookupResources）**：让 OpenFGA/SpiceDB 返回 `doc_id` 列表再回业务表 `WHERE id IN (...)`。注意：**用户有权看的文档如果高达 10 万篇，`IN` 10 万个 ID 会直接撑爆 SQL！**
3. **预计算/宽表冗余 + CDC 同步（Materialized ACL / 搜索侧融合）**：大厂百万级文档平台最稳的做法——在 ES / PostgreSQL 文档索引记录里冗余同步一个 `allowed_principals` 集合（如 `["user:bob", "group:eng"]`），变更时通过 CDC 或消息队列异步更新，列表搜索直接走倒排过滤；点开单篇文档正文/修改/导出时，再强制走一次**强一致 `Zookie Check` 兜底**！这正是“列表求快可短暂最终一致、核心动作求稳必须强一致”的架构权衡。

---

### 2.2 `Passkey / WebAuthn`：终结密码时代的无密码登录革命

聊完了授权（你能干什么），回到另一条主线——认证（你是谁）。

#### 1）为什么密码 + 短信码依然会被一招秒杀？
回顾传统的“输入密码 → 填短信 6 位码”，它们都有一个**共同的致命原罪**：**你发给服务器的，是一个“可复制的共享秘密（Shared Secret）”！** 只要黑客架起一个高仿钓鱼网站（比如 `github-login-secure.com`），把你的输入实时转发给真 GitHub，真站甚至以为就是你本人在登录！更糟的是，数据库里一旦存了密码（哪怕是哈希），拖库后仍会被离线字典攻击或撞库利用。

**`Passkey`（通行密钥，底层协议栈是 W3C `WebAuthn` + FIDO2 硬件标准）** 用了一种彻底不同的思路——**非对称密码学（公钥放服务器，私钥锁在设备安全芯片里永不离开）+ 浏览器内核强制域名校验！**

#### 2）Passkey 注册全链路（绑定真域名）
当用户在 `https://bank.example.com` 点击“启用 Passkey”时，浏览器、系统安全芯片（硬件隔离防提取的私钥保管模块，包括 iPhone Secure Enclave / Android StrongBox / Windows Hello TPM / YubiKey 物理钥匙）和后端之间上演了极其精密的 6 步配合：

<DiagramSlot
  id="ent-auth-04-passkey-webauthn-register"
  title="Passkey / WebAuthn 注册流程全链路时序图"
  type="四泳道请求时序图"
  goal="让读者看清为什么 Passkey 私钥死都不会泄漏、服务端数据库被整库拖走也没法冒充用户"
>

- **整体布局**：从左到右 4 条泳道：`用户 & 设备安全芯片`、`浏览器(可信代理)`、`业务后端(RP)`、`数据库`。
- **核心元素与标注**：
  - ① 后端生成高强度随机 **`challenge`**（一次性防重放，存 Redis TTL 5min）连同 `rp.id = "example.com"`、用户信息 `user.id` 发给浏览器。
  - ② 浏览器调 `navigator.credentials.create(options)`，**由浏览器内核校验当前地址栏域名是否匹配 `rp.id`**（绝对不信任网页 JS 自己申报的域名！）。
  - ③ 用户通过面容/指纹/PIN 解锁本地**设备安全芯片（Authenticator）**。
  - ④ 安全芯片在内部为 `rp.id = "example.com"` **现场生成一对全新的非对称密钥**：`Private Key`（标注红锁：“死锁在芯片或端到端加密同步钥匙串里，JS 永远读不到！”）和 `Public Key` + `credentialId`。
  - ⑤ 芯片用新私钥对 `challenge + clientDataJSON(含真实 origin) + authenticatorData(含 rpIdHash)` 做签名并附带 **`attestation` 对象**（由设备安全芯片签发的“私钥确实产自正版可信硬件且未出芯片”的公钥声明凭证）返回给浏览器，再上传给后端。
  - ⑥ 后端用收到的 `Public Key` 验证该签名、核对 `challenge`（核销防重放）、核对 `origin == "https://example.com"` 和 `rpIdHash == SHA256("example.com")`，然后**只把 `credentialId` + `Public Key` + `signCount` 存进数据库！**
- **关键流向与高亮**：底部醒目提示框——“就算黑客把整张 `webauthn_credentials` 表拖走了，里面全是对外公开的公钥，**没有一个比特能用来冒充你登录！**”

</DiagramSlot>

#### 3）Passkey 登录与“数学级防钓鱼”真相
现在最激动人心的时刻来了：如果用户误点了高仿钓鱼网站 **`https://bank-examp1e.com`**（注意 `l` 换成了数字 `1`），会发生什么？

<DiagramSlot
  id="ent-auth-05-passkey-webauthn-login"
  title="Passkey 登录签名验签与“彻底免疫钓鱼网站”对比图"
  type="左右对比时序图"
  goal="直观揭示钓鱼网站哪怕把页面像素级复刻 100%，也绝不可能骗出你的 Passkey 签名"
>

- **整体布局**：左右双栏。左栏“正常登录 `bank.example.com`（绿框成功）”，右栏“高仿钓鱼站 `bank-examp1e.com`（红框物理阻断）”。
- **核心元素与标注**：
  - 左栏：① 后端下发一次性随机 `challenge` 与 `rpId = "example.com"` → ② 浏览器调 `navigator.credentials.get()`，核对地址栏域名 `bank.example.com` 属于 `example.com` → ③ 芯片刷脸确认，**用私钥对 `(challenge, rpIdHash, origin, flags, signCount)` 签名** → ④ 后端用数据库存的公钥验签、检查 `challenge` 未使用、核对 `origin` 与 `rpIdHash`、校验 `signCount` 只增不减 → **放行登录！**
  - 右栏：① 钓鱼站当中间人从真站讨来合法 `challenge` 转发给用户 → ② 浏览器硬核对地址栏域名 **`bank-examp1e.com` ≠ `example.com`**！→ ③ **两道死刑拦截**：若钓鱼站硬填 `rpId = "example.com"`，浏览器当场报错 `SecurityError` 拒不唤醒钥匙；若钓鱼站改填自己的 `rpId = "bank-examp1e.com"`，安全芯片根本找不到匹配该域名的私钥（就算有，签出的 `origin` 和 `rpIdHash` 发回真站验签也必然失败！）。
- **关键流向与高亮**：用粗红盾牌标注核心真相——“用户哪怕想主动把通行密钥送给假网站，浏览器协议栈和硬件芯片也不答应！”

</DiagramSlot>

这里把工程落地里最常被面试追问的 5 个关键字段和概念一次讲透：
1. **`rpId`（Relying Party ID）**：允许使用这把钥匙的域名范围（如 `example.com` 可覆盖 `www.example.com` 和 `login.example.com`，但**不能**跨主域到 `evil.com`，也不能设置成公共后缀 `com` 或 `github.io`！）。
2. **`userVerification`（UV）vs `userPresence`（UP）**：UP 只是点一下物理按钮证明旁边有人；UV 是面容/指纹/设备 PIN 解锁，**真正具备“你本人持有设备 + 你本人解锁”的双因素强度**，所以 Passkey 单独一次刷脸通常就能等价甚至超越“密码 + 短信 2FA”。
3. **`signCount`（签名计数器）与克隆检测**：如果使用的是硬件安全钥匙（如 YubiKey），每次签名 `signCount` 严格递增。若后端某天收到一个比数据库记录**还小或相等**的非零计数器，说明这把钥匙**可能被非法克隆**，应立即冻结并告警！（注意：云同步 Passkey 多端并发同步时无法保证单调递增，通常固定填 `0`，后端判断逻辑需按 `if (stored > 0 && current <= stored)` 触发告警，否则会误杀云同步用户！）
4. **Device-bound（硬件绑定）vs Syncable Passkey（可同步通行密钥）**：早期 WebAuthn 钥匙绑死在一台设备上，丢手机就进不去；现代 Passkey 允许通过 **iCloud 钥匙串 / Google Password Manager / 1Password** 进行端到端加密跨设备同步（苹果/谷歌云端也解不开私钥）。**换手机无缝登录，代价是信任模型从“纯单机芯片”略微扩展到“操作系统云钥匙串生态”**——对银行高危资金账户，仍可要求绑定两把硬件安全钥匙（Device-bound）。
5. **跨设备扫码与丢失恢复**：如果你在网吧 Windows 电脑上想登录绑定在 iPhone 里的 Passkey，浏览器会弹出二维码走 **Hybrid Transport（`caBLE` 协议：近场蓝牙 BLE 确认人就在电脑旁边防远程钓鱼 + 加密云隧道传签名）**。同时业务一定要提醒用户准备**至少两种登录/恢复途径**（例如多台 Passkey 同步、备用邮箱/硬件钥匙、或实名核验工单重置），绝不能把用户锁死在门外。

---

### 2.3 `TOTP 2FA`：不联网的 6 位动态口令到底怎么算出来的？

在企业级 SaaS、GitHub、Cloudflare 和运维堡垒机里，就算没有硬件钥匙，也普遍强制开启 **Authenticator 动态口令（Google Authenticator / Microsoft Authenticator / 1Password）**。它遵循 **RFC 6238（`TOTP`，Time-Based One-Time Password）** 标准，底层妙处在于：**你的手机开了飞行模式完全没网，依然能算出和远端服务器一模一样的 6 位数字！**

怎么做到不联网还每 30 秒同步？答案就是**双方提前共享一个“密码种子（Secret）”，并且都看着同一块“世界标准时钟（UTC Unix 时间戳）”**。一步步看它内部怎么跑：

<DiagramSlot
  id="ent-auth-06-totp-algorithm-flow"
  title="TOTP 6 位动态验证码计算流水线与 ±1 时间窗容错图"
  type="算法流水线与时间轴图"
  goal="不用死背 RFC 编号，一眼看清共享密钥、30 秒时间片、HMAC 哈希和动态截断如何变出 6 位数字，以及为什么服务器要容忍前/后 30 秒"
>

- **整体布局**：上半部分画从左到右的 5 步计算流水线；下半部分画一条以 30 秒为刻度的时间轴，标出客户端时钟微偏与 `±1` 验证窗口。
- **核心元素与标注**：
  - 上半流水线：
    1. 输入两样东西：`Base32 解码后的共享密钥 K`（绑定时通过 `otpauth://` 二维码扫入）+ **`Counter T = floor(Unix秒数 / 30)`**（转为 8 字节大端序整数）。
    2. 送入 **`HMAC-SHA1(K, T)`** 算出 20 字节（160 位）二进制摘要 `hash[0..19]`。
    3. **动态截断（Dynamic Truncation）**：取最后一个字节 `hash[19]` 的低 4 位作为偏移量 `offset = hash[19] & 0x0f`（范围 `0 ~ 15`）。
    4. 从 `hash[offset .. offset+3]` 取出连续 4 字节，最高位掩码清零（`& 0x7fffffff` 消除不同语言有符号整数坑！），得到一个 31 位正整数 `code`。
    5. 对 `1000000` 取模（`code % 1000000`）并在左侧补零至 6 位，吐出例如 **`048291`**！
  - 下半时间轴：画出连续三个格子 `T-1 (前 30s)`、`T (当前 30s)`、`T+1 (后 30s)`。标出场景：“用户在第 29 秒看到 `048291`，打字提交到服务器已是第 31 秒（进入 `T+1` 格）”，绿色弧线标明**服务端校验同时比对 `T-1`、`T`、`T+1` 三个窗口**，均通过即可放行。
- **关键流向与高亮**：旁注警示红标：“若同一个用户在 `T` 窗口已经用 `048291` 登录过，必须把它记入 Redis（TTL 90 秒）**拒绝二次重放**！”

</DiagramSlot>

下面用一段零依赖的简洁 Python 代码，把上面 5 步完整跑出来（你可以直接复制本机验证，和手机 Authenticator 算出的数字一字不差）：

```python
import base64
import hashlib
import hmac
import struct
import time

def generate_totp(secret_base32: str, step: int = 30, digits: int = 6, for_time: int | None = None) -> str:
    # 1. Base32 密钥补齐 "=" 并解码成原始字节
    padded = secret_base32.upper().replace(" ", "")
    padded += "=" * ((8 - len(padded) % 8) % 8)
    key = base64.b32decode(padded, casefold=True)

    # 2. 计算当前 30 秒时间步长 counter，并打包成 8 字节大端无符号整数 (>Q)
    ts = int(time.time()) if for_time is None else for_time
    counter = ts // step
    msg = struct.pack(">Q", counter)

    # 3. 执行 HMAC-SHA1（RFC 6238 也支持 SHA256/SHA512，但主流 App 默认 SHA1 兼容性最好）
    digest = hmac.new(key, msg, hashlib.sha1).digest()

    # 4. 动态截断：取末字节低 4 位作为起始偏移，取 4 字节并清除最高符号位 (0x7fffffff)
    offset = digest[-1] & 0x0F
    binary_code = struct.unpack(">I", digest[offset : offset + 4])[0] & 0x7FFFFFFF

    # 5. 取模并左侧补零，避免 "48291" 变成 5 位
    return str(binary_code % (10 ** digits)).zfill(digits)

def verify_totp(secret_base32: str, user_code: str, window: int = 1) -> tuple[bool, int | None]:
    now = int(time.time())
    current_step = now // 30
    matched_step = None
    for delta in range(-window, window + 1):
        candidate = generate_totp(secret_base32, for_time=(current_step + delta) * 30)
        # 必须用常量时间比较，杜绝按字符耗时差异泄露正确前缀（时序攻击）
        if hmac.compare_digest(candidate, user_code):
            matched_step = current_step + delta
    return (matched_step is not None, matched_step)
```

> **为什么验证循环里没有命中就立刻 `break`？** 理论上哪怕不 `break` 遍历完 3 次耗时也一致，进一步降低了极微小的侧信道信息泄露；更重要的是，返回 `matched_step` 后，业务代码就能在 Redis 执行 **`SET totp:used:{userId}:{matched_step} 1 EX 120 NX`**——如果返回空说明该时间窗的码**刚被别人抢先用过一次**，立刻拒绝防重放！

#### 生产级 TOTP 的 4 条安全底线（新手 90% 会漏）
1. **共享密钥（TOTP Secret）绝不能明文落盘，也不能像密码那样做不可逆哈希！** 想想为什么：服务端校验时**必须拿到原始明文密钥**才能执行 `HMAC-SHA1`，所以必须用 **AES-256-GCM + KMS 信封加密**（见 [工程密码学](/01-cs-fundamentals/10-web-security-and-crypto)）加密存储，只在内存中解密校验瞬间使用。
2. **一次性恢复码（Recovery Codes）恰恰相反——必须做单向哈希存储！** 用户把手机丢进马桶了，就靠开启 2FA 时抄在纸上的 8~10 组恢复码救命（例如每组 10~12 位随机高熵字母数字）。服务端校验恢复码时直接把用户输入的码做哈希后查库比对（类似密码），**绝不能明文存库**；且每次使用立刻标记 `used_at` 并原子作废（防并发重复使用）。
3. **防暴力枚举**：6 位数字只有 100 万种可能，如果允许黑客 1 分钟试 1 万次，100 分钟（或者并发叠加 `±1` 窗口只用几十分钟）就能撞中！必须加上 **“15 分钟内最多错 5 次就触发冷却锁定/告警”** 的严格频控。
4. **注意 `TOTP` 依然不能防实时钓鱼！** 和短信一样，如果用户主动把正在跳动的 6 位数字填进了高仿钓鱼站，黑客在 30 秒内就能立刻把它塞进真站。这就是为什么**最高安全等级的防钓鱼防线永远是 `Passkey / WebAuthn` 硬件或域名绑定密钥**，而 TOTP 是极佳的兼容兜底与第二因素。

## 3. 生产环境高频踩坑与排障实战

### 坑 1：权限模型上线后，用户抱怨“我明明在群里，为什么刚加入还是打不开文档？”
- **现象**：管理员在后台把新员工拉进了 `group:eng`，界面提示“成功”，但员工点刷新 3 秒内一直报 403 无权限。
- **根因**：业务把 `addMember` 的异步事件发进了 MQ，或写入权限引擎后没有把新的 `Zookie / ZedToken` 回传并保存到会话/群组/请求上下文，导致随后的读校验依然命中了旧缓存快照。
- **防坑铁律**：涉及“刚赋权马上跳转访问”的关键写路径，同步直写权限引擎并把返回令牌存下来，前端跳转或紧随的校验传入最低一致快照；或者对“自身刚变动的权限”短暂跳过读副本走更高一致性级别。

### 坑 2：多租户 SaaS 用 ReBAC 忘了在对象 ID 上隔离租户，发生跨公司窜号
- **现象**：A 公司和 B 公司各自有一份文档主键都叫 `doc:1`，两边写进了同一个 OpenFGA Store，结果互相看见对方的文档！
- **根因**：未开启按租户分 Store 或未在对象 ID 里拼接租户前缀。
- **防坑铁律**：小中型租户数（几百~几千）可按场景评估 Store 隔离上限；超大规模多租户 SaaS（十万租户以上）通常共享 Store，**强制通过 `tenant_a_doc:1` 或强类型约束（如 `doc` 必须带唯一 `tenant` 关系且 `Check` 上下文强绑定）**，配合单元测试做跨租户越权渗透校验（更多多租户架构见 [异地多活与多租户 SaaS 设计](/10-system-design/03-multi-region-and-multi-tenancy)）。

### 坑 3：开发在 `http://192.168.1.5:3000` 联调 Passkey，API 直接报未定义或 `SecurityError`
- **现象**：`localhost` 上 Passkey 丝滑运行，一部署到测试局域网 IP 就死活调不起。
- **根因**：WebAuthn 强约束必须运行在 **Secure Context（HTTPS 或 `localhost`）** 下，且 `rpId` 只能是合法域名（不能是裸 IP 地址！），还要确保 `rpId` 等于当前域名或其合法父域名。
- **防坑铁律**：本地跨设备联调使用带合法证书的内网域名或受信任 HTTPS 隧道，绝不要为图省事去写跳过域名校验的假开关。

### 坑 4：前端用了老版 `verify` 库或没校验 `origin`，导致同主域子站被接管波及主站
- **现象**：公司的老博客子域名 `blog.example.com` 存在 XSS 漏洞或被人接管，由于登录接口 `rpId` 配成了泛父域 `example.com` 且后端未严格限定 `origin` 白名单，攻击者尝试跨子域发起伪造请求。
- **防坑铁律**：后端校验 WebAuthn 响应时，**必须同时白名单精确匹配 `expectedOrigin`（如仅允许 `["https://login.example.com", "https://app.example.com"]`）与 `expectedRpId`**，不要用模糊后缀匹配！

### 坑 5：TOTP 二维码扫完一直提示“验证码错误”
- **现象**：新用户刚绑定 Authenticator，输入手机上的 6 位码永远不通过，后台 `verify_totp` 死活返回 `False`。
- **高频三根因**：
  1. **服务端或手机系统时钟偏差超过 90 秒**（比如 Docker 容器宿主机没开 NTP 同步，漂移了两分钟！）。
  2. `Base32` 密钥包含小写字母或未处理末尾 `=` 填充，某些库解码报错或悄悄截断。
  3. 前端展示了旧二维码，用户重刷新生成了新 Secret 覆盖了库，却扫了缓存的旧图。
- **防坑铁律**：所有服务器必须强制开启 `chrony / ntp` 校时并对时钟偏移监控报警；绑定流程必须是 **“先扫临时密钥 → 用户成功输入 1 次当前验证码确认 → 才正式落库启用 2FA”**，严禁扫完不校验就直接开启把用户锁死！

## 4. 选型权衡（Trade-off）与生产实战视角

到了 架构进阶视角，面试官最怕你“刚学会 ReBAC 和 Passkey，就想把全公司所有系统推倒重写”。真正成熟的技术选型一定是看清边界和成本：

| 权限方案 | 适合的业务特征 | 核心运维/改造成本 | 何时不要用它 |
| --- | --- | --- | --- |
| **RBAC** | 内部管理后台、运营工具、权限仅到“菜单/接口/固定岗位” | 极低（3 张 MySQL 表半天写完，排查直观） | 出现文档分享、多级文件夹继承、项目协作者时 |
| **ABAC（OPA/Cedar）** | 强合规策略、多环境约束（时间、IP、地理围栏、金额上限） | 中（需要管理 Rego/Cedar 策略发布与审计测试） | 高频社交/网盘的“列出我有权看的所有资源”反向查询 |
| **ReBAC（OpenFGA / SpiceDB）** | 文档协作、SaaS 多租户资源树、代码仓库、团队/组织嵌套共享 | 较高（引入独立高可用服务、关注元组双写一致性与 Zookie） | 只有 5 个固定管理员角色的小工具；或需要复杂数学/IP 范围比较（应把瞬态属性交给 ABAC 辅判） |

> **大厂真实终极形态往往是 `ReBAC + 轻度 ABAC` 混搭**：例如“先由 OpenFGA/SpiceDB 回答张三和文档 123 的关系是不是 `viewer`；再由业务/策略层补一刀动态条件判断（如当前文档未封禁、员工未触发异地高危 IP 限制、会员未过期）”。

认证侧同理：**“全站一刀切砍掉密码强制 Passkey”目前在面向大众的 C 端并不现实**，老用户手机系统老旧、多端生态跨苹果/安卓/Windows 切换还有摩擦。行业公认最佳渐进路线是：
1. **高安全场景（管理员后台、运维、财务审批、GitHub/云厂商账号）**：强制 `Passkey` 或 `硬件 FIDO2 钥匙` 优先，`TOTP 2FA` + 哈希恢复码兜底，彻底淘汰短信 2FA。
2. **大众 C 端产品**：保留已有密码/短信/微信/Apple 登录作为入口，但在用户成功登录后**温和引导“一键开启 Passkey，下次刷脸秒登且防钓鱼”**；同时对敏感动作（改密码、绑新手机、大额转账）做 **Step-up Auth（阶梯二次认证）**，唤起 Passkey 或 TOTP 确认。

## 5. 常见追问

**第 1 问（校招入门）：“RBAC 平时不是够用吗？为什么现在飞书、Notion、GitHub 这些产品都要折腾 ReBAC？”**
- **连贯思路演示**：先肯定 RBAC 的优势——给“岗位”发工牌（菜单/接口级）非常清爽，后台管理系统完全够用。再抛出具体破绽：协作产品的问题是 **“实例级关系”**（张三能不能看 *9527 号文档*）加上 **“多层传递继承”**（张三→前端组→研发组→项目文件夹→文档 9527）。如果硬用 RBAC，组合数会爆出成千上万个角色；如果硬写业务 SQL，每个服务都堆满多层 `JOIN` 和 `if-else` 根本没法维护。ReBAC 用统一的关系元组把人、组、资源的连线存成图，权限判定变成标准的图可达问题。

**第 2 问（社招进阶）：“用 OpenFGA 或 Zanzibar 缓存权限结果提升性能，如果刚把员工移出研发组，他还能偷看到刚发布的新机密吗？怎么解？”**
- **连贯思路演示**：直接点破这就是 Zanzibar 论文著名的 **New Enemy（新敌人）问题**——核心不是“缓存延迟了 200ms”，而是“旧的 `T0` 权限视角读到了 `T2` 才写入的新内容”。解法是引入一致性快照令牌 **`Zookie`（SpiceDB 叫 `ZedToken`）**：写操作（修改文档或成员变动）产生一个不透明时间戳令牌并随业务记录保存；后续校验时带上 `at_least = zookie`。权限节点发现本地缓存版本比令牌旧就拒绝用旧缓存，转而等同步或查新节点；而没改动的老文档依然 95%+ 命中热缓存，兼顾了极低延迟和严格因果一致。

**第 3 问（社招进阶）：“那我想做‘文档列表页，只分页显示张三有权看的 20 篇’，直接调用 OpenFGA 吗？”**
- **连贯思路演示**：主动指出新手的 **N+1 循环 `Check` 陷阱**（取 20 条筛掉 19 条导致分页塌陷）。给出按规模递进的三层解法：① 候选集小且命中率高时，一次拉多点做批量 `BatchCheck`；② 调用 `ListObjects` 反向拿 ID，但提醒当用户有权访问数十万篇时 `WHERE id IN (...)` 会炸 SQL；③ 大规模文档平台通常把展开的 `allowed_principals` 异步冗余同步到搜索引擎/数据库宽表做列表初筛，点开正文或执行修改/下载等关键操作时，再补一次带 `Zookie` 的强一致实时 `Check` 兜底。

**第 4 问（安全进阶）：“都说 Passkey 比‘密码 + 短信码’安全得多，假设我把用户骗到像素级一模一样的钓鱼网站，他主动刷脸登录，为什么还是钓不到？”**
- **连贯思路演示**：用一句话拆穿本质——密码和短信验证码是**可被原样转发的共享秘密**，而 Passkey 是**浏览器内核死绑域名的非对称私钥签名**。用户在 `examp1e.com` 发起登录时，浏览器强制用地址栏真实域名核对 `rpId`，不会替假域名去调 `example.com` 的私钥；就算假站伪造自己的 `rpId`，没有对应私钥，签出的 `origin` 和 `rpIdHash` 发到真站也会被公钥验签当场判死刑。另外服务端只存公钥，整库拖走也没法冒充。

**第 5 问（架构进阶综合）：“讲讲 TOTP 动态 6 位码为什么不用联网？以及它的密钥和一次性恢复码在数据库里分别应该怎么存？”**
- **连贯思路演示**：先点出核心机制——`TOTP = 共享密钥 K + floor(Unix 时间 / 30)` 喂给 `HMAC-SHA1`，再做动态截断（末字节低 4 位做偏移取 4 字节清符号位）对一百万取模补零。双方只要时钟对齐（服务端容忍 `±1` 时间窗防临界抖动，并用 Redis 记下已用窗口防重放）就能离线算出同一串数。最后点出极易答错的存储对比：**TOTP 共享密钥必须双向可逆加密存（AES-256-GCM + KMS 信封加密）**，因为后端验算必须拿回明文做 HMAC；而**一次性恢复码只需核对相等，必须像密码一样做单向哈希存储，用完即刻原子核销！** 同时提醒：TOTP 本身仍无法抵御实时钓鱼，高敏管理权限应叠加或切换为 Passkey/硬件钥匙。
