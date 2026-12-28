---
title: 后端视角速通浏览器：从输入 URL 到页面渲染与 JS 事件循环
description: 面向后端转全栈与校招零基础读者，用流水线、单线程 Reactor 与多级缓存的类比，讲透浏览器渲染、重排重绘、JS 宏微任务事件循环与 HTTP 缓存机制。
---

# 后端视角速通浏览器：从输入 URL 到页面渲染与 JS 事件循环

> **阅读梯度**：`Lv1 校招夯基` → `Lv2 现代校招与工程实战` ｜ **前置建议**：建议先浏览 [从阻塞 BIO 到 epoll](/01-cs-fundamentals/08-io-models-and-epoll) 与 [TCP 与 HTTP 演进](/01-cs-fundamentals/09-tcp-and-http-evolution)
> **核心内容**：
> 1. 浏览器拿到一段 HTML/CSS/JS 后，怎么一步步变成屏幕上 60 FPS 流畅滚动的像素。
> 2. 为什么改一个 `width` 可能让页面卡顿，而改 `transform` 却丝滑无比。
> 3. JavaScript 既然是单线程，为什么发网络请求不会卡死界面？宏任务与微任务到底谁先执行（附经典打印题逐行推演）。
> 4. `Cache-Control` 强缓存和 `ETag/304` 协商缓存怎么配合，为什么现代前端发布新版本不会让用户一直看到旧页面。

## 0. 没有它之前会发生什么？

假设你是一名后端工程师，刚写完一个高并发订单接口，响应时间压到了 15 毫秒。结果前端同学联调后告诉你：“用户点击按钮后页面卡住了 1 秒多，而且发完版用户刷新还是老代码。”

你打开浏览器 F12 面板（DevTools）一看，满屏都是陌生名词：DOM、Reflow、Composite、Microtask、304 Not Modified。其实只要换成后端熟悉的心智模型，浏览器一点也不神秘：

- **渲染流水线** ≈ 编译器把文本源代码编译成字节码，再交给 GPU 这块专用加速卡做光栅化渲染。
- **JS 事件循环（Event Loop）** ≈ Redis 或 Python `asyncio` 那种**单线程 `epoll` Reactor 事件循环**——靠异步 I/O 多路复用，避免多线程锁竞争。
- **HTTP 缓存头** ≈ 浏览器本地内置的一层“带 TTL 过期时间和版本号校验的微型 Redis/CDN”。

理解这三条主线，浏览器核心机制就通了八成。

## 1. 第一步直觉：输入 URL 到画出像素经历了什么？

当你敲下 `https://example.com/orders` 并按下回车，浏览器并不是“下载完一个大图片贴到屏幕上”，而是一条高度分工的流水线。

前半段是网络传输（我们在 [TCP/IP 与 HTTP 演进](/01-cs-fundamentals/09-tcp-and-http-evolution) 已详细拆解）：

1. **URL 解析与缓存检查**：先看本地有没有未过期的强缓存资源。
2. **DNS 解析**：把域名翻译成 IP 地址（浏览器缓存 → 系统 hosts/缓存 → 递归 DNS 查询）。
3. **建立 TCP 与 TLS 握手**：拿到可靠的加密字节流通道（HTTP/3 则走 QUIC/UDP）。
4. **发送 HTTP 请求并接收响应**：浏览器拿到响应头与 `text/html` 字节流。

真正属于浏览器渲染引擎的魔法，从拿到 HTML 的那一刻开始。

<DiagramSlot
  id="fe-browser-01-url-to-pixel"
  title="从输入 URL 到屏幕像素：网络阶段与渲染流水线全景"
  type="架构流水线图"
  goal="打通后端请求返回 HTML 后，浏览器内部 6 个核心转换阶段及阻塞关系"
>

- **整体布局**：上下两层横向流水线。上层为网络获取阶段（①～④），下层为渲染引擎阶段（⑤～⑩），用虚线框标出“关键渲染路径（Critical Rendering Path）”。
- **核心元素与标注**：
  - 上层依次：`URL 输入` → `DNS 解析` → `TCP/TLS 握手` → `HTTP 响应 (HTML 字节流)`。
  - 下层左侧分叉：`HTML 解析器 → DOM 树`（节点如 `html/body/div`）与 `CSS 解析器 → CSSOM 树`（样式规则）；中间画一个醒目分支箭头标出 `普通 script 标签会暂停 HTML 解析`。
  - 下层中右侧依次：`Render Tree（渲染树，剔除 display:none）` → `Layout（布局/重排，计算几何坐标）` → `Paint（绘制/重绘，填充像素指令）` → `Composite（合成，GPU 合并图层）`。
- **关键流向与高亮**：主路径用绿色实线标出；`script` 同步阻塞 DOM 构建用红色警告图标高亮；`Composite` 阶段单独加蓝色 GPU 芯片标签，体现独立于主线程的硬件加速。

</DiagramSlot>

### 1.1 为什么叫“构建两棵树再合并”？

你可能会问：“干嘛这么麻烦，边读 HTML 边画不好吗？”因为 HTML 只描述**结构**（这里有个按钮），CSS 只描述**外观**（这个按钮宽 120px、红色、绝对定位）。一个位于页面底部的 CSS 选择器可能改写顶部元素的尺寸。所以浏览器必须：

1. **构建 DOM 树**：把 HTML 标签解析成树状内存对象（Document Object Model）。
2. **构建 CSSOM 树**：把 CSS 规则解析成样式计算树（CSS Object Model）。
3. **合并成 Render Tree（渲染树）**：只保留**真正需要显示**的节点，比如 `display: none` 根本不会进渲染树，而 `visibility: hidden` 仍占据几何空间，所以会保留。
4. **Layout（布局，又称回流/重排 Reflow）**：算出每个盒子在视口中的确切坐标（x, y）和宽高（width, height）。
5. **Paint（绘制，又称重绘 Repaint）**：把颜色、文字、阴影、边框翻译成一串绘制指令（Display List），**光栅化（Rasterization，把矢量几何与绘制指令切片转换成 GPU 能直接贴图的像素位图纹理）**。
6. **Composite（合成）**：像 Photoshop 的图层一样，把多个独立的渲染层交给 **GPU 合成线程** 拼装成最终一帧画面送到显示器。

### 1.2 为什么改 `width` 会卡，改 `transform` 却很丝滑？

搞懂上面 4、5、6 三步的先后依赖，前端性能优化里最常考的“重排 vs 重绘 vs 合成”就不战自明：

<DiagramSlot
  id="fe-browser-02-reflow-vs-composite"
  title="重排（Reflow）、重绘（Repaint）与 GPU 合成（Composite）代价对比"
  type="左右对比图"
  goal="直观理解为什么修改几何属性开销极大，而 transform/opacity 能跳过主线程布局与绘制"
>

- **整体布局**：横向三行泳道，每行对应一种 CSS/JS 修改，横轴固定为 `JS 修改` → `Style` → `Layout` → `Paint` → `Composite` 五个步骤格。
- **核心元素与标注**：
  - 第 1 行 **重排 Reflow**（如改 `width` / `top` / `font-size` / 读 `offsetHeight`）：五个格子全部亮红灯，并标出“可能波及父节点与兄弟节点，CPU 主线程全量重算”。
  - 第 2 行 **重绘 Repaint**（如改 `color` / `background-color`）：`Layout` 格灰掉写“跳过”，`Style`、`Paint`、`Composite` 亮黄灯，标出“几何位置未变，重新涂色”。
  - 第 3 行 **纯合成 Composite**（如改 `transform` / `opacity`）：`Layout` 与 `Paint` 两格均灰掉写“跳过”，只有最后 `Composite` 亮绿灯，标出“独立图层直接交由 GPU 变换，60 FPS 无压力”。
- **关键流向与高亮**：右侧附标注柱状提示：主线程每帧总预算仅 `16.6ms`（60Hz），重排越多越容易掉帧卡顿。

</DiagramSlot>

**工程避坑两条铁律**：

- **不要在循环里“改样式 + 读几何”交替执行**：浏览器通常会把多次样式写入放进队列批量重排，但如果你在改完 `el.style.width = ...` 后立刻读取 `el.offsetHeight`，浏览器为了给你准确值，被迫**立即清空队列强制同步重排（Forced Synchronous Layout）**，循环 100 次就重排 100 次，直接卡死页面。
- **动画优先用 `transform` 和 `opacity`**：抽屉滑出、弹窗淡入、骨架屏平移，一律用 `transform: translateX(...)` 而不是改 `left` 或 `margin-left`。

### 1.3 `<script>` 放在哪？`defer` 与 `async` 有什么区别？

因为 JS 可以调用 `document.write` 或修改 DOM/CSSOM，浏览器解析 HTML 时一旦遇到普通 `<script>`，就必须**停下来下载并执行它**，这就是常说的“JS 阻塞渲染”。

现代前端工程中几乎都使用 ES Module（默认具备延迟执行特性），或在传统脚本标签上显式加上属性：

| 加载方式 | 下载是否阻塞 HTML 解析 | 执行时机 | 多脚本执行顺序 | 适用场景 |
| :--- | :--- | :--- | :--- | :--- |
| 普通 `<script>` | 阻塞 | 下载完立刻执行（暂停解析） | 按文档顺序 | 极少用（仅防闪烁的极小初始化脚本） |
| `async` | 不阻塞（并行下载） | 下载完**立刻抢占执行** | 不保证（谁先下完谁先跑） | 独立埋点、广告统计脚本 |
| `defer` | 不阻塞（并行下载） | 等 HTML 解析完成、`DOMContentLoaded` 前 | **严格按文档顺序** | 绝大多数业务脚本（推荐） |

## 2. 现代核心原理：JS 单线程与 Event Loop 事件循环

### 2.1 为什么 JavaScript 偏偏要设计成单线程？

后端同学第一反应往往是：“现代 CPU 都 16 核了，JS 怎么还是单线程？这不是浪费吗？”

回到它的诞生使命：**操作浏览器 DOM**。假设两个线程同时操作同一个页面按钮——线程 A 要把它删掉，线程 B 要给它改文字、绑点击事件。为了不崩溃，浏览器就必须像数据库和 Java 并发编程一样给整个 DOM 树加复杂的读写锁，极易死锁且心智负担极高。

于是 JS 选择了和 **Redis 主线程、Nginx Worker、Python `asyncio`** 一模一样的架构：**业务代码单线程执行 + 底层 I/O 交给多路复用线程/内核异步完成 + 就绪回调排进队列循环执行**。这就是 **Event Loop（事件循环）**。

> **同源对照**：如果你读过 [asyncio 事件循环与 FastAPI](/02-backend/python/06-asyncio-and-fastapi)，JS 的 `Promise` + `async/await` + Event Loop 和 Python `asyncio` 几乎是同一套设计哲学的双胞胎；Node.js 更是直接把这套模型配合 `libuv`（Linux 下底层就是 `epoll`）搬到了服务端。

### 2.2 调用栈、宏任务与微任务：到底谁先跑？

JS 主线程运行的是同步代码，保存在**调用栈（Call Stack）** 里。碰到 `setTimeout`、`fetch`、DOM 事件绑定这些异步 API 时，主线程把它们登记给浏览器的 **Web APIs** 后台模块（定时器线程、网络线程），自己继续往下跑。

异步操作完成后的回调，**不是随便丢进同一个队列**，而是分成两条优先级截然不同的队列：

- **微任务队列（Microtask Queue）**：高优先级VIP通道。常见来源：`Promise.then / catch / finally`、`await` 之后的代码、`queueMicrotask`、**`MutationObserver`**（浏览器原生监听 DOM 节点增删改与属性变化的回调 API）。
- **宏任务队列（Macrotask / Task Queue）**：普通排队通道。常见来源：`script` 整体代码、`setTimeout` / `setInterval`、网络/文件 I/O 回调、UI 点击等用户事件。

<DiagramSlot
  id="fe-browser-03-event-loop"
  title="浏览器单线程 Event Loop 调度模型（宏任务 vs 微任务清空机制）"
  type="状态流转图"
  goal="彻底记住单轮循环“先同步、再清空全部微任务、必要时渲染一帧、最后取一个宏任务”的精确顺序"
>

- **整体布局**：左侧为 JS 引擎内部（`调用栈 Call Stack` 与 `堆内存`），右侧上下分为 `Web APIs（定时器/网络/事件）`，下方并列两条队列：`微任务队列（VIP 橙色）` 与 `宏任务队列（普通蓝色）`，中间用一个大圆环箭头标出 Event Loop 调度顺序。
- **核心元素与标注**：
  - 步骤 ①：执行当前宏任务（最初是整个 script 脚本）直到调用栈为空。
  - 步骤 ②：**while 循环清空微任务队列**（标注重点：执行微任务期间若产生新的微任务，也在本轮全部清完！）。
  - 步骤 ③：检查是否到了屏幕刷新点（约每 `16.6ms` 一次），若需要则执行 **`rAF`**（`requestAnimationFrame`，在浏览器下一次画面重绘前精准触发的动画回调）与渲染流水线（Layout/Paint/Composite）。
  - 步骤 ④：从宏任务队列头部**只取 1 个**宏任务压入调用栈，回到步骤 ①。
- **关键流向与高亮**：在微任务队列回环箭头上用红字高亮警示：“微任务无限递归会饿死页面渲染与宏任务！”

</DiagramSlot>

### 2.3 面试必考经典题：一眼推演异步打印顺序

别死背口诀，跟着“调用栈 → 清空微任务 → 取下一个宏任务”的规则手动走一遍：

```js
console.log('1. sync start')

setTimeout(() => {
  console.log('2. timeout 1')
  Promise.resolve().then(() => console.log('3. microtask inside timeout 1'))
}, 0)

async function fetchUser() {
  console.log('4. async body sync')
  await Promise.resolve() // await 表达式同步执行，它后面的代码会被包装进微任务！
  console.log('5. after await')
}

fetchUser()

new Promise((resolve) => {
  console.log('6. promise executor sync') // Executor 本身是同步执行的！
  resolve()
}).then(() => {
  console.log('7. promise then 1')
}).then(() => {
  console.log('8. promise then 2')
})

console.log('9. sync end')
```

逐轮推演表（这比背答案管用十倍）：

| 阶段 | 执行动作 | 本阶段输出 | 结束时队列状态 |
| :--- | :--- | :--- | :--- |
| 第 1 轮宏任务（主脚本） | 跑同步代码；`setTimeout` 交定时器；`async` 函数体 `await` 前同步跑；`Promise` 构造函数参数同步跑 | `1`, `4`, `6`, `9` | 微任务：`[5, 7]`；宏任务：`[timeout 1]` |
| 第 1 轮清空微任务 | 执行 `5`；执行 `7`（执行完才把 chained `.then` 即 `8` 推进微任务队列！）；继续清空执行 `8` | `5`, `7`, `8` | 微任务：`[]`；宏任务：`[timeout 1]` |
| 第 2 轮宏任务 | 取出 `timeout 1` 执行，注册内部微任务 `3` | `2` | 微任务：`[3]` |
| 第 2 轮清空微任务 | 执行 `3` | `3` | 全部清空 |

最终严格输出顺序：`1 → 4 → 6 → 9 → 5 → 7 → 8 → 2 → 3`。

**两个新手最容易踩的坑**：
1. **`new Promise((resolve) => { ... })` 里面的代码是同步执行的**，只有 `.then(...)` 回调才是微任务。
2. **`await expr` 会同步计算 `expr`**，相当于把 `await` 下方的所有剩余代码包进 `.then(...)` 微任务里。

## 3. 生产高频：浏览器 HTTP 缓存与前端发版不生效事故

前端打包后动辄几 MB 的 JS/CSS/图片，如果每次刷新页面都从服务器重新下载，不仅浪费 CDN 带宽，用户白屏时间也会爆炸。浏览器通过 **HTTP 响应头**实现了两层缓存机制：

<DiagramSlot
  id="fe-browser-04-http-cache-flow"
  title="浏览器 HTTP 缓存决策流程图（强缓存 vs 协商缓存 304）"
  type="决策流程图"
  goal="看懂请求什么时候根本不发给后端（200 from disk/memory cache），什么时候只回一个空包 304"
>

- **整体布局**：从左到右按决策节点展开，上方绿线标注“零网络开销”，中间黄线标注“轻量校验开销”，下方红线标注“完整下载”。
- **核心元素与标注**：
  - 起点：`发起资源请求 GET /assets/app.8f3a.js` → 查本地缓存是否有副本？
  - 节点 A：`是否命中强缓存？`（判断 `Cache-Control: max-age` 未过期，如 `immutable`）→ 是 → **直接本地返回 `200 (memory/disk cache)`**（不发任何网络请求！）。
  - 节点 B：强缓存已过期或配置了 `no-cache` → 携带 `If-None-Match: <ETag>` / `If-Modified-Since` 发往服务端/CDN。
  - 节点 C：`服务端判断资源是否变更？` → 未变更 → 返回 **`304 Not Modified`**（空响应体，仅几百字节，复用本地缓存）；已变更 → 返回 **`200 OK`** + 新文件内容 + 新响应头。
- **关键流向与高亮**：把 `no-cache`（需要协商校验，仍存缓存）与 `no-store`（完全禁止缓存）做红底醒目区分提示。

</DiagramSlot>

### 3.1 两个极易搞反的缓存指令与现代发版策略

后端工程师配 Nginx 时最容易把下面两个头写错：

| 响应头指令 | 真实含义 | 常见误解 |
| :--- | :--- | :--- |
| `Cache-Control: no-cache` | **允许本地缓存，但每次使用前必须找服务器协商校验**（命中就回 304） | 误以为“不缓存”（那是 `no-store`！） |
| `Cache-Control: no-store` | **彻底禁止任何缓存**，每次都必须完整下载 `200`（用于敏感隐私数据） | — |
| `Cache-Control: public, max-age=31536000, immutable` | 强缓存 1 年，连用户手动点普通刷新都尽量不发校验请求 | — |
| `ETag` vs `Last-Modified` | `ETag` 是内容哈希指纹（精度高、能防 1 秒内改多次）；`Last-Modified` 只精确到秒且内容不变 `touch` 时间也会失效 | 两者并存时 `ETag` 优先级更高 |

**现代前端（Vite/Webpack）生产部署的黄金组合**：
1. **入口 `index.html`**：`Cache-Control: no-cache`（每次打开站点都快速问一下服务器有没有新版本，通常只是几百字节的 304）。
2. **带内容哈希的静态资源（如 `app.9f2a1c.js`、`logo.3c8b.png`）**：`Cache-Control: public, max-age=31536000, immutable`（强缓存一年！因为一旦代码改动，构建产物的文件名哈希就变了，`index.html` 会自动引用全新的 URL）。

> **真实线上事故**：曾有团队把 Nginx 的 `/` 和 `*.html` 也误配成 `max-age=86400`，结果发版修复严重支付 Bug 后，老用户整整一天还在加载旧 `index.html`，甚至报 `ChunkLoadError`（因为旧 HTML 引用的旧 JS 哈希文件已被新部署覆盖删除！）。

### 3.2 JS 主线程卡死与排查直觉

线上遇到“页面点击没反应、滚动掉帧”，后端同学可以用 F12 → **Performance** 面板录制几秒：
- 看到红色长条 **`Long Task`（超过 50ms 的同步任务）**，说明单线程被某个大循环、`JSON.parse` 超大响应体、或大规模 DOM 重排堵死了（就像 Redis 主线程里执行了 `KEYS *` 一样灾难！）。
- 解法也和后端思路一致：大任务切片分帧执行、大数据列表用虚拟滚动、重计算扔进 **Web Worker** 独立线程。

## 4. 选型权衡与现代全栈视角

浏览器主线程是极为稀缺的共享资源，现代全栈工程师应当养成两条意识：

1. **客户端渲染 vs 服务端减负**：复杂的聚合、鉴权与大批量计算放后端或 Server Components（后续 [Next.js 与 RSC 篇](/08-frontend-mobile/07-react-state-and-nextjs) 会详讲），别把几十万条原始 JSON 直接丢给浏览器解析和排序。
2. **进程隔离思维（顺带了解即可）**：现代浏览器采用多进程架构（浏览器主进程、GPU 进程、网络进程、每个站点独立的 Renderer 渲染进程）。一个标签页崩溃不会拖死整个浏览器，靠的正是操作系统级进程隔离。

另外，如果你写的是面向 C 端用户的页面，除了上面说的 JS 阻塞，还要盯住 **Core Web Vitals** 三个常用指标：**LCP**（最大内容绘制，衡量“看起来加载完”的速度）、**INP**（交互到下次绘制，衡量点击是否跟手）、**CLS**（累计布局偏移，防止图片没预留宽高突然把按钮挤跑导致误触）。

## 5. 常见追问

**Q1（校招入门）：从输入 URL 到页面显示，大致经历了哪些步骤？**
> **参考答法**：先按“网络”和“渲染”两段切开回答。网络阶段是查缓存、DNS、TCP/TLS 握手、拿回 HTML；渲染阶段把 HTML 和 CSS 分别解析成 DOM 和 CSSOM，合并成剔除了不可见元素的 Render Tree，再依次做 Layout（算几何位置）、Paint（绘制像素指令）和 Composite（GPU 图层合成上屏）。其中 `<script>` 默认会阻塞解析，现代工程通常用 `defer` 或 ES Module 避免堵住首屏。

**Q2（追问渲染性能）：你刚提到 Layout 和 Paint，那优化动画卡顿时应该怎么做？**
> **参考答法**：尽量避开会触发 Layout（重排）的几何属性修改，比如 `width`、`height`、`top`、`left`，也不要在循环里写样式后紧接着读 `offsetHeight` 触发强制同步重排。位移动画和淡入淡出优先用 `transform` 和 `opacity`，它们会被提升到独立合成层直接交给 GPU 做 Composite，跳过 CPU 主线程的布局和绘制，稳定跑在 60 FPS。

**Q3（追问并发与事件循环）：JS 是单线程的，怎么实现异步？宏任务和微任务怎么调度？**
> **参考答法**：JS 单线程是为了避免多线程并发修改 DOM 带来复杂的锁竞争问题，异步模型类似后端的 `epoll` 单线程 Reactor：耗时 I/O 交给浏览器底层多线程处理，回调按优先级进微任务队列（如 `Promise.then`、`await` 后续代码）和宏任务队列（如 `setTimeout`）。每执行完一个宏任务并清空调用栈后，引擎会**先把微任务队列全部清空**（包括运行中新增的微任务），到达刷新时机再渲染一帧，然后才从宏任务队列取下一个任务执行。所以如果微任务无限递归，页面会彻底卡死不渲染。

**Q4（追问工程落地）：你们前端项目上线发版，怎么既让用户加载飞快，又不至于缓存住老页面？**
> **参考答法**：核心是**分策略配缓存头**。入口 `index.html` 配 `Cache-Control: no-cache`（注意不是 `no-store`），每次访问只做轻量协商校验（未变返回 `304`，变了返回新 HTML）；而构建工具打包出的 JS/CSS/图片全部带上内容哈希指纹（如 `app.a1b2c3.js`），配 `max-age=31536000, immutable` 强缓存一年。新发版时文件哈希变了，用户拿到新 HTML 就会拉取全新资源，旧资源则不会互相覆盖，同时配合保留一段时间历史哈希文件避免旧标签页切路由报 `ChunkLoadError`。

---

> **下一篇**：[现代 JS/TS 核心、Vite 原理与 CORS 跨域实战](/08-frontend-mobile/04-modern-js-ts-and-vite) — 接着搞定闭包、`async/await` 并发、TypeScript 类型系统、Vite 为何比 Webpack 快十倍，以及前后端联调头号坑 CORS。
