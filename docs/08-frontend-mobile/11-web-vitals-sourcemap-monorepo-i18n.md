---
title: 现代前端性能监控与进阶工程化（Core Web Vitals / SourceMap / TanStack Query / Monorepo / i18n / a11y）
description: 面向后端转全栈的进阶工程化指南：讲透 Core Web Vitals 三大指标（LCP、INP、CLS）、Sentry SourceMap 报错还原与安全隔离、TanStack Query 服务端缓存、pnpm + Turborepo Monorepo、国际化 i18n/RTL 镜像与 WCAG 无障碍基线。
---

# 现代前端性能监控与进阶工程化

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv2 现代校招与工程实战` ｜ **前置建议**：[浏览器渲染与事件循环](/08-frontend-mobile/03-browser-and-event-loop)、[React 状态管理与 Next.js](/08-frontend-mobile/07-react-state-and-nextjs)
> **学完你将搞懂**：① 用 **Core Web Vitals（LCP / INP / CLS）** 量化前端真实体验；② **Sentry + `SourceMap`** 报错还原与隔离安全；③ **`TanStack Query`** 服务端缓存；④ **`pnpm` + `Turborepo` Monorepo**、**`i18n`/`RTL`** 与 **`a11y`/`WCAG`** 实用基线。

## 0. 没有这套工程基建，上线后会发生什么？

后端刚上线一个全栈项目，在自己光纤笔记本上点开飞快，第二天早会却收到四条吐槽：

1. **慢且乱跳**：海外安卓机打开首页，主图 4 秒才出；点“提交订单”半天没反应；正要戳“确认”，上方突然插进一张无宽高广告图，按钮下窜导致误点“取消”。
2. **报错如天书**：线上抛出 `TypeError at a.9f2c1.js:1:48291`，打包混淆成一行，根本查不到是哪行源码。
3. **接口状态失控**：每个列表页重复手写 `useEffect` + `loading` + 竞态防抖，切回标签页看到的还是半小时前的旧库存。
4. **扩张即混乱**：开拓中东市场后，写死的 `margin-left` 在阿拉伯语页面全挤歪；想在 `web` 和 `admin` 间共用类型定义，却陷入发 npm 包泥潭。

**核心结论**：**现代前端的成熟度，靠体验量化（Web Vitals）、异常反混淆（SourceMap）、服务端缓存（TanStack Query）、多包构建（Monorepo）与全球包容体验（i18n + a11y）这五根支柱撑起来。**

## 1. 第一步直觉方案与它的致命缺陷

新手遇到痛点往往先用“土办法”硬扛，结果很快踩坑：

- **只看本地加载耗时**：千兆网加满血 CPU 测出 200ms 毫无意义，真实用户只在乎“主内容出没出、点下去卡不卡、画面跳不跳”。
- **把 `.map` 直接丢上公网 CDN**：自己看报错爽了，但竞争对手打开开发者工具就能一键扒走未混淆源码和内部校验逻辑。
- **接口列表全塞 Redux/Zustand**：很快被迫手动重造“过期、去重、窗口聚焦刷新、重试、乐观回滚”——等于在浏览器里笨拙重写一个残血 Redis 客户端。
- **跨项目复制粘贴 `types.ts`**：后端改一个字段，`admin` 忘了同步，上线即白屏。

<DiagramSlot
  id="fe-perf-01-core-web-vitals"
  title="Core Web Vitals 三大体验指标时间轴：LCP（加载）、INP（响应）、CLS（稳定）"
  type="时间轴与画面对比图"
  goal="一秒看懂前端为什么不看单一的页面加载完时间，而是用三个正交指标刻画真实用户体感"
>

- **整体布局**：画布从左到右为一条用户打开并操作页面的时间轴，分为三个高亮阶段：`阶段一：首屏加载 (LCP)`、`阶段二：持续交互 (INP)`、`阶段三：视觉稳定 (CLS)`。顶部标注达标口径：**统计所有真实用户数据的 P75（第 75 百分位）**。
- **核心元素与标注**：
  - `LCP（最大内容绘制）`：从导航开始到视口内最大文字块或主图渲染完成的时刻。标出绿区 `<= 2.5s`、黄区 `2.5s ~ 4.0s`、红区 `> 4.0s`。下方小字顺带标出两个辅助定位指标：`TTFB`（首字节到达）与 `FCP`（首次内容绘制）。
  - `INP（交互至下一帧绘制）`：在页面上画一次点击“加入购物车”按钮的放大时间条，拆成三段：**输入延迟（主线程正被长任务堵住）** + **事件处理回调执行** + **浏览器重新布局绘制下一帧**。标出绿区 `<= 200ms`、黄区 `200ms ~ 500ms`、红区 `> 500ms`；旁边灰框标注已被替代的旧指标 `FID`（“只测首次点击的输入延迟，忽略后续所有卡顿”）。
  - `CLS（累积布局偏移）`：画两帧手机屏幕前后对比。左帧上方无宽高占位，文字按钮紧贴顶部；右帧广告图突然插入把按钮往下顶，红色虚线框标注“发生位移面积比例 × 最大移动距离”。标出绿区 `<= 0.1`、黄区 `0.1 ~ 0.25`、红区 `> 0.25`。
- **关键流向与高亮**：底部总结一句后端类比：“LCP ≈ 首屏主接口快不快；INP ≈ 每次操作的 P75 响应延迟；CLS ≈ 页面有没有意外跳变导致误点。”

</DiagramSlot>

## 2. 现代核心原理深度解剖

### 2.1 `Core Web Vitals`：把“我觉得挺快”变成可告警的工程数字

Google 推进的 **Core Web Vitals** 已成为全球 SEO 排名与大厂前端监控大盘的通用语言。类比后端看延迟不看平均值、而看 P95/P99，前端规范要求使用真实用户监控（RUM，Real User Monitoring，例如接入官方 `web-vitals` 库上报埋点）统计 **P75** 分位值——因为平均数会被高速 Wi-Fi 桌面用户严重拉低，掩盖掉大量弱网手机用户的痛苦。

1. **`LCP`（最大内容绘制，`<= 2.5s`）**：测量首屏“主角”（Banner 大图或主标题）渲染耗时。拖慢元凶通常是服务端 **`TTFB`**（Time To First Byte，首字节时间——发出请求到收到服务器首个响应字节的耗时）慢、阻塞渲染的大 JS/CSS、图片未压缩，或主图藏在懒加载/CSS 背景里太晚被发现。优化：首屏主图**禁加 `loading="lazy"`**，改加 `fetchpriority="high"` 与 `<link rel="preload">`，图片转 `WebP`/`AVIF` 并用 SSR/SSG 直出 HTML。
2. **`INP`（交互至下一帧绘制，`<= 200ms`）**：2024 年正式取代旧指标 **`FID`**。因为 `FID` 只测**首次**点击的**排队输入延迟**，完全漏掉了回调执行卡顿与渲染重绘耗时；`INP` 覆盖停留期间**每一次交互**的 `输入延迟 + 回调执行 + 下一帧绘制`。优化：把超过 **50ms** 的长任务拆开让出主线程（`scheduler.yield()`、Web Worker、分批渲染），非紧急更新用 `startTransition`，减少无意义重渲染。
3. **`CLS`（累积布局偏移，`<= 0.1`）**：量化非用户主动触发的“画面乱跳”，直觉公式是 `位移受影响面积比例 × 最大移动距离比例`。优化：所有图片、视频、广告位与卡片**必须预留 `width`/`height` 或 `aspect-ratio`**；动画只改 `transform`/`opacity`；Web 字体配 `font-display: swap` 与 `size-adjust`。

### 2.2 前端线上报错监控与 `SourceMap`（Sentry 原理）

现代打包工具（Vite / Webpack / Rspack）上线前会做两件破坏可读性的事：**压缩（Minify）**（把所有换行和空格删光，压成 1 行）和 **混淆（Mangle）**（把 `calculateOrderDiscount` 改名叫 `t`）。这么做能把 JS 体积砍掉 60%+，但也让线上堆栈彻底变成天书。

怎么在不泄露源码的前提下看懂报错？答案就是 **`SourceMap`**——一份通常以 `.js.map` 结尾的 JSON 映射表，里面用极其紧凑的 **`VLQ` 编码**（Variable-Length Quantity，变长编码——用尽量少的 ASCII 字符压缩存储大量行号/列号偏移差值，防止 `.map` 体积比代码本身还大）记录了“压缩后第 1 行第 48291 列”对应“原始 `src/utils/price.ts` 第 37 行第 14 列，变量名原本叫 `coupon`”。

<DiagramSlot
  id="fe-perf-02-sourcemap-sentry"
  title="Sentry 线上异常捕获与 SourceMap 安全隔离还原全链路"
  type="双通道架构时序图"
  goal="彻底看懂生产包报错是怎么安全还原成原始源码行号的，以及为什么绝对不能把 .map 文件暴露给公网"
>

- **整体布局**：画布分上下两条泳道。上泳道为 **CI/CD 发布流水线（内网可信）**，下泳道为 **线上用户浏览器（公网不可信）**，最右侧是 **Sentry 私有/云端平台**。
- **核心元素与标注**：
  - 上泳道 CI 构建产出 `app.9f2c1.js` + `app.9f2c1.js.map` 与唯一的 `release` 版本号（如 `web@2026.12.25-sha7a`）：① 先把 `.map` 通过 HTTPS **私密上传**给 Sentry 并绑定 `release`；② **立刻从发布目录删除 `.map` 文件（红色警告剪刀图标：“严禁上传公网 CDN！”）**；③ 仅将无 `.map` 的精简 `app.9f2c1.js` 推送至 CDN。
  - 下泳道用户浏览器发生崩溃：④ 全局监听器（`window.onerror` / `unhandledrejection` / `ErrorBoundary`）捕获混淆堆栈 `a.9f2c1.js:1:48291` + 当前 `release` 版本号 + 用户面包屑轨迹（最近点击/路由/接口状态码）；⑤ 上报轻量 JSON 给 Sentry。
  - 最右侧 Sentry 后端：⑥ 按 `release` + 文件名找到私密保存的 `.map`，解析 VLQ 还原出 `src/pages/Order.tsx:42` 及上下 5 行源码上下文，聚合指纹（Fingerprint）去重后飞书/Slack 告警值班工程师。
- **关键流向与高亮**：用绿色盾牌标出“用户只能拿到压缩 JS，永远下不到 `.map`”，用红色叉号标出“忘记删 `.map` = 源码裸奔”。

</DiagramSlot>

除了 `SourceMap`，生产级前端监控还有三个必须补齐的“盲区防护”：

- **React `ErrorBoundary` 的能力边界**：类组件 `ErrorBoundary` 只能捕获子组件在**渲染期间、生命周期函数和构造函数**里抛出的同步错误，防止一处组件报错导致整棵页面树白屏。它**捕获不到**事件回调（`onClick`）、异步 `setTimeout` / `Promise`（这俩必须靠全局 `window.onerror` 与 `window.addEventListener('unhandledrejection', ...)`）以及 SSR 服务端报错。
- **白屏检测**：有时 JS 压根没跑起来（例如 CDN 脚本 404 或浏览器语法不兼容），连上报脚本都可能半残。大厂常用手段是：在首屏 HTML 内联一段极小的独立探测脚本，页面加载数秒后用 `document.elementsFromPoint(x, y)` 对屏幕中心十字线的 18 个采样点做检测——如果命中的全是 `html` / `body` / `#root` 空容器，立刻用 `navigator.sendBeacon` 或 `<img>` 像素打点上报白屏告警。
- **性能与隐私合规**：给 SDK 配置合理的采样率（如性能追踪采样 5%~10%，错误 100%），开启敏感字段脱敏（过滤密码、身份证、手机号、Token），别把监控系统自己打爆或触碰隐私红线。

### 2.3 服务端状态缓存管理：`TanStack Query`（React Query）

写 React 最容易犯的架构错误，就是把“**客户端 UI 状态**”（侧边栏是否展开、多选框勾了哪几项）和“**服务端状态**”（数据库里的订单列表、商品详情）混为一谈。

两者的物理本质完全不同：客户端状态**你是唯一的主人**，改了立刻生效且绝不会在后台偷偷过期；服务端状态只是远端数据库在你浏览器里的一份**带延迟、随时可能被别人修改的只读快照**。后端同学理解 `TanStack Query`（Vue 生态对应 `@tanstack/vue-query`）最简单的方式是：**它是跑在浏览器内存里的智能本地缓存客户端，自带请求合并（Singleflight）、TTL 过期、后台异步回源、指数退避重试和乐观更新回滚。**

<DiagramSlot
  id="fe-perf-03-tanstack-query-lifecycle"
  title="TanStack Query 查询缓存生命周期与 staleTime vs gcTime 区别时间轴"
  type="状态流转时间轴图"
  goal="彻底消灭把 staleTime 和 gcTime 搞混的最高频坑，看懂用户秒开旧数据同时后台静默刷新的丝滑机制"
>

- **整体布局**：一条横向时间轴从 `t = 0s` 延伸至 `t = 6min`，上方标注“组件 A 挂载 / 卸载 / 重新挂载”，下方画出缓存条目的颜色状态带。
- **核心元素与标注**：
  - `t = 0s`：组件 A 请求 `queryKey: ['orders', { page: 1 }]`，状态 `fetching` → 拿到数据后进入 **`fresh`（新鲜期，绿色）**。假设配置 `staleTime: 30_000`（30 秒）、`gcTime: 5 * 60_000`（5 分钟）。
  - `t = 10s`：组件 B 同时挂载并请求相同的 `['orders', { page: 1 }]` → **直接命中缓存，零网络请求！**（如果是同时并发发起，则自动合并为 1 次 HTTP 请求）。
  - `t = 30s`：超出 `staleTime`，缓存转为 **`stale`（陈旧但仍可用，黄色）**。此时组件 C 挂载或窗口重新聚焦：用户**立刻看到缓存里的旧列表（零白屏闪烁）**，同时后台静默发起 `GET /api/orders` 刷新，新数据回来后无感替换。
  - `t = 60s`：所有订阅该 Key 的组件都卸载了，缓存进入 **`inactive`（无人引用，灰色倒计时）**，此时才开始计算 `gcTime`（原 v4 的 `cacheTime`）。
  - `t = 6min`：无人引用满 5 分钟，`gcTime` 到期，条目被**彻底垃圾回收（删除内存）**。
- **关键流向与高亮**：底部醒目对照框：“**`staleTime` 管‘多久内别重拉接口（新鲜度）’；`gcTime` 管‘没人用了以后在内存里留多久（存活期）’**。默认 `staleTime` 是 **`0`**（刚拿到就标 stale），很多人没改它就抱怨切换窗口狂发请求！”

</DiagramSlot>

来看一段非常典型、直接能搬进生产项目的**乐观更新（Optimistic Update）** 与回滚模板（例如点赞或勾选待办，用户点下去 0ms 变亮，如果后端接口失败自动弹回原状）：

```ts
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

interface Todo { id: string; title: string; done: boolean }

export function useTodos() {
  return useQuery({
    queryKey: ['todos'],
    queryFn: () => fetch('/api/todos').then((r) => {
      if (!r.ok) throw new Error('HTTP ' + r.status)
      return r.json() as Promise<Todo[]>
    }),
    staleTime: 30_000, // 30 秒内视为新鲜，避免无意义重复请求
    gcTime: 5 * 60_000, // 卸载 5 分钟后再从内存回收
  })
}

export function useToggleTodo() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (id: string) =>
      fetch(`/api/todos/${id}/toggle`, { method: 'POST' }),
    onMutate: async (id) => {
      await qc.cancelQueries({ queryKey: ['todos'] }) // 先取消在途拉取，防旧响应覆盖
      const prev = qc.getQueryData<Todo[]>(['todos'])
      qc.setQueryData<Todo[]>(['todos'], (old) =>
        old?.map((t) => (t.id === id ? { ...t, done: !t.done } : t)),
      )
      return { prev } // 快照交给 onError 回滚
    },
    onError: (_err, _id, ctx) => {
      if (ctx?.prev) qc.setQueryData(['todos'], ctx.prev)
    },
    onSettled: () => {
      qc.invalidateQueries({ queryKey: ['todos'] }) // 无论成败，最终与服务端对齐
    },
  })
}
```

### 2.4 现代 `Monorepo`：`pnpm workspace` + `Turborepo`

当公司前端演化出官网 `apps/web`、运营后台 `apps/admin`、文档站 `apps/docs`，甚至再加一个 Node BFF 服务时，传统 **Multirepo（多仓库）** 会让“改一个共享按钮或 API DTO 类型”变成噩梦：改 `ui` 库 → 提 PR → 发 npm 包 → 分别在 3 个仓库升版本号 → 联调发现又少了个字段，循环三遍一天就过去了。

**Monorepo（单一代码仓库）** 把它们放进同一个 Git 仓库，并靠两个黄金工具解决规模化痛点：

- **`pnpm workspace`（管依赖与共享链接）**：在根目录通过 `pnpm-workspace.yaml` 声明 `apps/*` 与 `packages/*`。应用内部直接引用 `"@acme/ui": "workspace:*"`——**不需要发 npm 包，改一行公共组件立刻全仓库热更新生效**。同时 `pnpm` 依靠内容寻址存储（硬链接 + 严格软链接隔离），既省硬盘又彻底消灭 npm/yarn 早期扁平 `node_modules` 带来的**幽灵依赖（Ghost Dependency）**（没在 `package.json` 声明的包，代码里根本 `import` 不到）。
- **`Turborepo`（管并行调度与缓存）**：仓库里 20 个包，总不能每次改了一行文档就把 20 个包串行重编一遍吧？`Turborepo` 会扫描依赖关系画出任务有向无环图（DAG），自动把互不依赖的包拉满多核并行构建，并对每个任务的**输入哈希**（源码、环境变量、`turbo.json` 配置、上游产物哈希）计算指纹：只要哈希没变，直接秒级复用**本地缓存**，或者从 **Remote Cache（团队共享 S3 / Vercel 缓存服务）** 拉取同事刚才 CI 编好的产物——15 分钟构建常能骤降到 20 秒！

<DiagramSlot
  id="fe-perf-04-monorepo-turborepo"
  title="pnpm workspace + Turborepo 任务 DAG 并行构建与 Remote Cache 命中示意"
  type="依赖拓扑图"
  goal="看懂 Monorepo 怎么做到‘改一个底层类型包，只精确重编受影响分支，其余包全部秒级命中远程缓存’"
>

- **整体布局**：左侧画目录树（`apps/web`、`apps/admin`、`packages/ui`、`packages/types`、`packages/eslint-config`），中间画构建任务 **DAG 拓扑图**，右侧画 **Remote Cache（团队共享缓存桶）**。
- **核心元素与标注**：
  - 底层公共包 `packages/types`（被标注“刚刚改动 1 行字段”，橙色高亮 `Cache Miss → 重新构建`）。
  - 依赖链箭头：上方 `packages/eslint-config` 未改且不依赖 `types` → 绿色标出 **`REMOTE CACHE HIT (0.1s)`**；中间 `packages/ui` 依赖 `types` → 重新构建；顶层 `apps/web` 与 `apps/admin` 依赖 `ui` → 在 `ui` 完成后**双路并行**触发构建。
  - 若单独还有个无关的 `apps/docs` → 绿色直通 **`HIT (0.2s)`**，完全不耗费 CI CPU。
- **关键流向与高亮**：右下角附 `turbo.json` 核心一行规则：`dependsOn: ["^build"]`（“先编完所有上游 `workspace` 依赖包，再编我自己”）。

</DiagramSlot>

### 2.5 国际化 `i18n`（含 `RTL` 镜像）与无障碍 `a11y` / `WCAG`

做全球化 SaaS 或出海 App，前端工程化有两道常被后端同学忽略、但一线大厂面试必问的“素养题”：

1. **国际化 `i18n` 不只是换翻译字典**：
   - **文案结构与复数**：不同语言的语序、单复数规则天差地别（英文只有 1 和 N，阿拉伯语有 6 种复数形态！），绝对不要用 `` `共 ${n} 条订单` `` 或字符串拼接句子；统一交给 **ICU MessageFormat**（配合 `i18next` / `next-intl` / `react-intl`），日期、数字、货币则交给浏览器原生 **`Intl` API**（如 `new Intl.NumberFormat('de-DE', { style: 'currency', currency: 'EUR' })` 自动渲染出 `1.234,56 €`）。
   - **文字膨胀预留**：德语和俄语往往比英文或中文长 **30% ~ 50%**，写死按钮宽度 `width: 80px` 上线直接文字溢出折行崩坏。
   - **阿拉伯语 / 希伯来语 `RTL`（Right-to-Left）全站镜像**：全球有超数亿 RTL 语言用户。在 `<html lang="ar" dir="rtl">` 下，**不只是文字右对齐，整个页面阅读流、侧边栏、返回箭头方向、表单标签都要水平镜像翻转**！如果代码里满屏写死 `margin-left` / `padding-right` / `left: 0` / `text-align: left`，你就得被迫维护一套双倍 CSS；而使用现代 **CSS 逻辑属性（Logical Properties）**——`margin-inline-start`、`padding-inline-end`、`inset-inline-start`、`border-inline-start`、`text-align: start`——浏览器会根据 `dir="ltr"` 或 `dir="rtl"` **一行代码自动完成全站镜像**（配合 Tailwind 的 `ms-*` / `pe-*` / `start-*` 类名更丝滑）。

<DiagramSlot
  id="fe-perf-05-i18n-rtl-logical-css"
  title="物理 CSS 属性踩坑（左）vs CSS Logical Properties 自动适配 LTR 与 RTL 镜像（右）"
  type="左右界面镜像对比图"
  goal="一秒明白阿拉伯语场景下为什么写 margin-left 会彻底错位，而 margin-inline-start 能一套样式全球通吃"
>

- **整体布局**：上下两行、左右两栏对比卡片。上行模拟中文/英文 `dir="ltr"`，下行模拟阿拉伯语 `dir="rtl"`；每行卡片展示同一条消息列表项（头像 + 标题 + 摘要 + 未读红点角标）。
- **核心元素与标注**：
  - 左列标红 `❌ 物理属性（margin-left: 12px; text-align: left; right: 8px;）`：在 `LTR` 下正常；切到 `RTL` 时，头像靠右贴边但间距仍死锁在左边，文字紧贴头像撞车，红点压在文字上方！
  - 右列标绿 `✅ 逻辑属性（margin-inline-start: 12px; text-align: start; inset-inline-end: 8px;）`：在 `LTR` 下“起点 = 左、终点 = 右”；切到 `RTL` 时浏览器**自动把起点翻转成右、终点翻转成左**，头像、间距、右对齐文本、左侧红点角标全部完美对称镜像！
- **关键流向与高亮**：卡片下方列出小贴士：“方向性图标（返回箭头、步骤条前进图标）需要加 `rtl:scale-x-[-1]`（Tailwind 任意值语法，意为在 RTL 环境下水平按 `-1` 倍镜像翻转）翻转，但**时钟、视频播放键、勾选号不要翻转**！”

</DiagramSlot>

2. **无障碍 `a11y`（Accessibility）与 `WCAG` 实用基线**：
   面向欧美市场（如美国 ADA / 欧洲 EAA 法案）以及政府企业招标，无障碍不只是情怀，而是硬性合规底线。不需要背整本 WCAG 2.2 标准，日常开发守住这 5 条就能解决 90% 的问题：
   - **能用原生语义标签就别用 `<div>`**：按钮用 `<button>`、跳转用 `<a href>`、表单配 `<label htmlFor>`——天然自带键盘回车触发、聚焦和屏幕阅读器语义；非要用自定义图标按钮时，务必补上 `aria-label="关闭弹窗"`。
   - **全键盘可达与焦点可见**：拔掉鼠标只按 `Tab` / `Shift+Tab` / `Enter` / `Space` / `Esc`，确保能走完整个核心业务流程；**严禁全局粗暴写 `outline: none`**，改用 `:focus-visible` 给键盘用户留清晰高亮框；模态框（Modal）要实现焦点陷阱（Focus Trap）并在关闭后把焦点还给触发按钮。
   - **色彩对比度（`WCAG AA`）**：普通正文与背景对比度 **`>= 4.5 : 1`**，大号文字（18pt+ / 加粗 14pt+）及关键 UI 边界 **`>= 3 : 1`**；也别只靠“红/绿色”区分成败（对色盲用户不友好，要同时配图标或文案）。
   - **动态区域与动效降级**：Toast 提示、异步报错使用 `aria-live="polite"`（或紧急报错 `role="alert"`）让读屏软件自动播报；动画尊重系统偏好 `@media (prefers-reduced-motion: reduce)`。

## 3. 生产环境高频踩坑与排障实战

| 真实线上事故 | 现象与后果 | 根因与防坑铁律 |
| :--- | :--- | :--- |
| **公网暴露 `.map`** | TS 源码与内部路由被一键下载 | 上传 Sentry 后**立刻删除 `.map`** 再推 CDN，CI 断言线上返回 404 |
| **把 `INP` 怪给后端** | 本地筛选 1 万行时打字冻结 600ms | 主线程同步计算加无虚拟化渲染；改**后端分页/虚拟滚动 + `startTransition`** |
| **忘设 `staleTime`** | 切换标签页 API QPS 翻倍 | 默认 `staleTime: 0` + 聚焦重拉；按容忍度设 `30s ~ 5min` 或 `Infinity` |
| **乐观更新竞态闪回** | 慢响应覆盖了最新点赞态 | `onMutate` 先 `cancelQueries`，`onSettled` 统一 `invalidateQueries` |
| **Turborepo 缓存污染** | 改了 `.env` 却打出了测试环境包 | 构建环境变量须写入 `turbo.json` 的 `env`/`globalEnv` |
| **RTL 阿拉伯语错位** | 头像压字、箭头方向全反 | 全仓禁写物理 `margin-left`，强制 CSS 逻辑属性 |

## 4. 选型权衡（Trade-off）与生产实战视角

- **`Monorepo` vs `Multirepo`**：中小团队多端强耦合时 `pnpm + Turborepo` 完胜；几百人跨部门且有严格目录权限隔离时，需权衡 Git 体积与 CI 排队，或拆分仓库/演进至 `Nx`/`Bazel`。
- **`TanStack Query` vs `SWR`**：轻量拉取选 `SWR`；涉及乐观更新回滚、分页缓存、跨 React/Vue 复用选 `TanStack Query`。
- **监控成本与隐私**：错误 100% 上报、常规追踪 1%~10% 采样、关键交易白名单全采，并默认脱敏敏感字段。

## 5. 常见追问

**第 1 问（校招）：三大 Core Web Vitals 是什么？为什么用 `INP` 替代 `FID`？**
> 答题脉络：按加载 `LCP <= 2.5s`、响应 `INP <= 200ms`、稳定 `CLS <= 0.1` 作答，强调看真实用户 P75。点出 `FID` 只测首次交互的排队延迟，`INP` 覆盖整个生命周期的全部交互（排队 + 回调 + 绘制）。

**第 2 问（进阶）：线上压缩报错只有 `a.js:1:48291` 怎么查？**
> 答题脉络：CI 生成绑定 `release` 的 `.js.map`（VLQ 映射），私密上传 Sentry 后立刻删掉不发 CDN，防源码泄露；补充 `ErrorBoundary` 漏抓异步/事件错误，需搭配 `window.onerror`、`unhandledrejection` 与白屏采样检测。

**第 3 问（架构）：为什么不把接口列表塞 Zustand？`staleTime` 与 `gcTime` 区别？**
> 答题脉络：客户端 UI 状态与远端快照分离，`TanStack Query` 提供去重、缓存、重试与乐观回滚。`staleTime`（默认 `0`）管新鲜期多久不重拉，`gcTime`（默认 `5min`）管卸载后多久回收内存。

**第 4 问（架构进阶）：多端共享且要出海支持阿拉伯语，怎么搭工程底座？**
> 答题脉络：`pnpm + Turborepo` 建 Monorepo（共享类型/UI + DAG 并行 + Remote Cache）；`i18n` 用 ICU MessageFormat + `Intl` API，CSS 全量逻辑属性适配 `dir="rtl"`；守住 `WCAG AA` 对比度与全键盘语义，用线上 Web Vitals P75 持续护航。
