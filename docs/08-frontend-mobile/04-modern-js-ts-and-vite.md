---
title: 现代 JS/TypeScript 核心、Vite 原理与 CORS 跨域实战
description: 面向后端转全栈的精炼核心篇：讲透闭包、事件委托、Promise 并发、TS 类型安全与擦除真相、ESM/pnpm/Vite 启动提速原理，以及前后端联调必踩的 CORS 预检请求。
---

# 现代 JS/TypeScript 核心、Vite 原理与 CORS 跨域实战

> **阅读梯度**：`Lv1 校招夯基` → `Lv2 现代校招与工程实战` ｜ **前置建议**：[浏览器渲染与 JS 事件循环](/08-frontend-mobile/03-browser-and-event-loop)
> **核心内容**：
> 1. 闭包、事件委托、原型链和 `Promise.all` / `allSettled` 各自解决什么工程痛点。
> 2. TypeScript 怎么用（`interface` vs `type`、`any` vs `unknown`、工具类型），以及为什么它**挡不住后端脏数据**。
> 3. 为什么现代项目抛弃 Webpack/npm 拥抱 `pnpm` 和 `Vite`，启动速度能从 30 秒降到 0.5 秒。
> 4. 前后端联调第一天必撞的 `CORS` 报错底层发生了什么，`OPTIONS` 预检请求和 `withCredentials` 为什么不能配 `*`。

## 0. 写后端的人转 JS/TS 最容易踩什么坑？

Java/Go 工程师初学 JavaScript，常常觉得它“语法真松散，写起来挺爽”，直到遇到下面四个灵魂暴击：

1. 一个 `for` 循环绑定的点击回调，点哪个按钮打印出来的下标都是 `5`。
2. 写了三个 `await`，接口总耗时变成了串行的 `300ms + 300ms + 300ms = 900ms`。
3. 已经给 API 响应标好了 TypeScript `interface User`，线上后端把数字 `id` 改成字符串后依然直接炸在运行时。
4. 本地联调接口，Postman 测试 `200 OK`，浏览器一发请求满屏标红 `blocked by CORS policy`。

这一篇把现代 JS、TS、工程构建和 CORS 四个最高频的核心一网打尽。

## 1. 现代 JS 核心：四个必须吃透的语言基石

### 1.1 `var` vs `let` / `const`：别再用 `var` 了

- `var` 只有**函数作用域**，存在**变量提升**（声明提前到函数顶部但值是 `undefined`），而且可以重复声明，极易造成变量污染。
- `let` 和 `const` 是**块级作用域**（`{}` 内有效），存在**暂时性死区（TDZ）**：在声明行之前访问会直接抛 `ReferenceError`，而不是静默返回 `undefined`。
- **`const` 坑点提示**：它锁住的是**变量绑定的内存地址**（类似 Java 的 `final` 引用），而不是对象内部字段。所以 `const user = { name: 'a' }; user.name = 'b'` 完全合法；真想禁止改动得用不可变写法或 `Object.freeze`。

### 1.2 作用域、闭包与事件委托

**闭包（Closure）** 用一句话翻译：**函数带着它出生时所在作用域的“背包”一起走，即使外层函数已经执行完毕并返回了**。

后端同学可以类比 Java Lambda 捕获局部变量——但有个关键区别：**Java 要求被捕获变量必须是 `final / effectively final`，而 JS 闭包直接捕获的是变量的活引用**！

```js
// 经典事故：var 只有函数作用域，3 个回调共享同一个 i（循环结束时已是 3）
for (var i = 0; i < 3; i++) {
  setTimeout(() => console.log('var:', i), 0) // 输出 3, 3, 3
}

// 现代解法：let 每次循环创建一个全新的块级词法环境，各自捕获各自的 i
for (let i = 0; i < 3; i++) {
  setTimeout(() => console.log('let:', i), 0) // 输出 0, 1, 2
}

// 闭包正经用途：防抖（debounce）把 timer 状态私有化，避免污染全局
function debounce(fn, delayMs) {
  let timer = null // 被返回函数长期引用，不会被 GC 回收
  return (...args) => {
    clearTimeout(timer)
    timer = setTimeout(() => fn(...args), delayMs)
  }
}
```

**事件委托（Event Delegation）** 则是后端熟悉的“网关统一路由”思想：假设一个表格有 1,000 行，如果给每行按钮都绑一个 `click` 监听器，不仅浪费内存，翻页新增行还得重新绑。利用 DOM **事件冒泡**（子元素触发点击会一路向上冒到父容器），我们只需在父元素 `<ul>` / `<tbody>` 上挂 **1 个** 监听器，通过 `event.target.closest('button')` 识别具体点击的是哪一行即可。

<DiagramSlot
  id="fe-ts-01-closure-and-delegation"
  title="闭包词法环境捕获（左）与 DOM 事件冒泡委托机制（右）"
  type="左右对比图"
  goal="直观建立“闭包保留外层变量引用”和“父容器统一监听替代千个子监听器”的心智模型"
>

- **整体布局**：画布左右两栏。左栏画堆内存引用示意图，右栏画 DOM 树冒泡路径图。
- **核心元素与标注**：
  - 左栏：`debounce()` 执行完出栈，但其词法环境框 `{ timer: 42 }` 未被 GC 回收，因为被外部持有的返回函数通过虚线箭头 `[[Environment]]` 牢牢抓住（红色标注：“若不再需要却一直挂载在全局/DOM 上，会造成闭包内存泄漏”）。
  - 右栏：父节点 `<ul>` 挂唯一监听器（绿框“1 个 handler”），下方 3 个 `<li>` 内嵌套 `<button>`。点击 `<li> #2` 里的按钮后，橙色箭头逐级向上冒泡：`button → li → ul`，在 `ul` 处标出 `event.target`（实际被点的按钮）与 `event.currentTarget`（绑监听器的 `ul`）。
- **关键流向与高亮**：强调 `event.target` vs `event.currentTarget` 这一高频面试辨析点。

</DiagramSlot>

### 1.3 原型链直觉（不必死抠冷门继承写法）

Java/Go 里“对象有什么方法”由类模板或结构体定义决定；JS 里每个对象内部都有一个隐藏指针（`[[Prototype]]`）指向它的“上级原型对象”。访问 `obj.toString()` 时，引擎先找 `obj` 自己，找不到就顺着原型链往上找，一直找到 `Object.prototype`，再找不到就是 `null` 返回 `undefined`。

**现代工程结论**：ES6 的 `class` 语法本质上只是原型链的语法糖，平时写业务很少手写 `prototype`，你只需要理解“方法挂在原型上让所有实例共享内存，而不是每个对象复制一份函数”，以及 `a instanceof B` 就是沿着原型链检查是否存在 `B.prototype`。

### 1.4 `Promise` 与 `async/await` 并发：别把并行写成串行！

`Promise` 是一个状态不可逆的异步结果占位符（类似 Java 的 `CompletableFuture`），只有三种状态：`pending`（进行中）→ `fulfilled`（成功）或 `rejected`（失败），一旦落地永不改变。

**`async/await` 最大的初学者陷阱是无意识的串行瀑布（Waterfall）**：

```ts
// ❌ 串行：两个互不依赖的接口各耗时 300ms，总耗时 600ms！
async function loadBad(userId: string) {
  const profile = await fetchProfile(userId)
  const orders = await fetchOrders(userId)
  return { profile, orders }
}

// ✅ 并行：先同时发起 Promise，再统一 await，总耗时约 300ms
async function loadGood(userId: string) {
  const [profile, orders] = await Promise.all([
    fetchProfile(userId),
    fetchOrders(userId),
  ])
  return { profile, orders }
}
```

三种常用并发原语速查：

<DiagramSlot
  id="fe-ts-02-promise-concurrency"
  title="Promise.all / Promise.allSettled / Promise.race 并发行为对比"
  type="时间轴并发图"
  goal="一眼分清多请求并发时“一个挂了全挂”还是“部分成功照样渲染”"
>

- **整体布局**：三组横向时间轴泳道，每组并行跑三条请求线 `API A（成功 200ms）`、`API B（失败 120ms）`、`API C（成功 350ms）`。
- **核心元素与标注**：
  - 泳道 1 `Promise.all`：在 `120ms` `API B` 失败的瞬间，竖虚线标出 **Fast-Fail 立即 reject**，不再等待 C 的结果（适合强依赖聚合：缺一不可）。
  - 泳道 2 `Promise.allSettled`：一直等到最慢的 `350ms` 全部落定，返回包含 `{ status: 'fulfilled', value }` 与 `{ status: 'rejected', reason }` 的完整数组（适合首页多卡片容错降级）。
  - 泳道 3 `Promise.race`：谁最先完成或失败（`120ms` B）就立刻以它的结果定音（常用来和 `setTimeout` 竞速实现请求超时控制，实际发请求也推荐 `AbortController`）。
- **关键流向与高亮**：分别用红/绿/蓝标出三者的结算时间点和返回结构差异。

</DiagramSlot>

## 2. TypeScript 必考核心：给 JS 穿上“编译期防弹衣”

TypeScript 不是一门全新的运行时语言，它是 JS 的**静态类型超集**。它在编译阶段帮你拦住“拼错字段名、漏判 `null`、传错参数类型”这类低级 Bug，**但编译成 JS 后所有类型信息都会彻底擦除**（跟 Java 泛型类型擦除非常像！）。

### 2.1 四组高频必考对比

| 考点 | 核心差异与建议 |
| :--- | :--- |
| `interface` vs `type` | 两者大多数场景可互换。`interface` 专攻对象结构定义，支持 `extends` 继承与同名声明合并（库类型扩展常用）；`type`（类型别名）更万能，能表达**联合类型**（`type Status = 'paid' \| 'pending'`）、元组和工具类型运算。团队常规：**对象契约用 `interface`，联合/复杂运算用 `type`**。 |
| `any` vs `unknown` | `any` 是“放弃治疗”，闭眼跳过所有类型检查，传染性极强；**`unknown` 是类型安全的顶层类型**——任何值都能赋给它，但在使用前必须经过**类型收窄**（`typeof` / `instanceof` / 字段判别），推荐所有外部不确定输入（如 `JSON.parse`、`catch (err)`）用 `unknown`。 |
| **泛型与约束** | `function pickId<T extends { id: string }>(item: T): string`——用 `extends` 约束入参至少具备某个契约，既复用逻辑又不丢失具体返回值类型。 |
| **可辨识联合类型** | 用字面量字段做标签：`type Result = { ok: true; data: User } \| { ok: false; error: string }`，在 `if (res.ok)` 分支里 TS 会自动把类型收窄为前者，**消除了“可能为 undefined”的猜谜**。 |

### 2.2 四个每天都在写的内置工具类型

后端写 DTO/VO 时总想少抄几遍字段，TS 内置工具类型就是干这个的：

```ts
interface User {
  id: string
  name: string
  email: string
  passwordHash: string
}

type PublicUser = Omit<User, 'passwordHash'>            // 剔除敏感字段
type UserCard = Pick<User, 'id' | 'name'>               // 只挑展示字段
type UpdateUserDto = Partial<Omit<User, 'id'>>          // 更新接口：除 id 外全部可选
type UserMap = Record<string, PublicUser>               // 等价于哈希表 Map<String, PublicUser>
```

> **血泪提醒（类型擦除）**：TS **不会**在运行时验证后端返回的 JSON 是否真的有 `name` 字段！生产项目中，前后端对齐契约应靠 **OpenAPI / Swagger 自动生成 TS 类型**，或者在接口边界用 **`zod`** 这类校验库做运行时 Schema 解析。

## 3. 现代前端工程化：ESM、`pnpm` 与 Vite 为什么快十倍？

### 3.1 ESM vs CommonJS

- **CommonJS（`require` / `module.exports`）**：早期 Node.js 的模块规范，**运行时动态加载**，很难在打包前静态分析到底用了哪个函数。
- **ESM（`import` / `export`）**：JS 官方标准（浏览器和现代 Node.js 都原生支持），**编译期静态确定依赖关系**，所以打包工具可以安全地做 **Tree-Shaking（摇树优化）**——把引入了但没调用的死代码剔除出产物体积。

### 3.2 为什么大家纷纷从 `npm` 切换到 `pnpm`？

以前用 `npm` 装 10 个项目，每个项目的 `node_modules` 都会复制一份庞大的依赖（磁盘直接爆炸）；而且由于扁平化提升（Hoisting），即使你的 `package.json` 没声明 `lodash`，只要某个二级依赖装了它，你的代码也能直接 `import`——这就是**幽灵依赖（Phantom Dependency）**，哪天对方升级删了它，你的项目突然炸裂。

`pnpm` 用操作系统级技巧优雅解决（类比 Docker 镜像层复用）：
1. 全局只有一个**内容寻址仓库（Store）**，相同版本的包磁盘只存一份。
2. 各项目的 `node_modules` 通过**硬链接（Hard Link）+ 符号链接（Symlink）** 引用仓库，既省磁盘又飞快。
3. 默认只把 `package.json` 里显式声明的直接依赖暴露到顶层，**彻底根治幽灵依赖**。

### 3.3 Vite 开发启动为什么比传统 Webpack 快十倍？

<DiagramSlot
  id="fe-ts-03-vite-vs-webpack"
  title="传统打包器（Webpack）vs 现代按需构建器（Vite）开发启动对比"
  type="左右对比图"
  goal="直观理解“先全量打包再启动”与“利用浏览器原生 ESM 按需编译”的本质效率差异"
>

- **整体布局**：画布上下或左右分为两栏。左栏 `Webpack（Bundler 模式）`，右栏 `Vite（Native ESM 模式）`。
- **核心元素与标注**：
  - 左栏流程：`入口文件` → 顺着依赖图把 `Module A / B / C / 第三方库` **全部扫描解析并打包** → 产出巨大 `bundle.js` → 红色计时牌 **`Server Ready（大项目 15~60s）`** → 才发给浏览器。每次改一行代码还要局部重打包。
  - 右栏流程：左侧 `预构建（Go 编写的 esbuild，把 node_modules 转 ESM，仅毫秒~秒级）` → 绿色计时牌 **`Server Ready（< 500ms）`** → 浏览器打开当前首页，主动发原生 `import /src/App.vue` 请求 → Vite **仅编译当前页面用到的模块**返回；未访问的后台管理页根本不编译！
- **关键流向与高亮**：底部注脚说明生产环境权衡：“生产构建 Vite 仍使用 Rollup/Rolldown 打包合并压缩，避免浏览器线上发起上千个零碎 HTTP 请求。”

</DiagramSlot>

简单记两句：**开发环境拼的是启动和热更新速度**，所以 Vite 借力 **浏览器原生 ESM 按需编译 + Go 语言写的 `esbuild` 预构建**；**生产环境拼的是加载体积与缓存复用**，所以依然要打包压缩、拆分 Chunk。

## 4. 前后端联调头号坑：彻底搞懂 CORS 跨域

### 4.1 同源策略（Same-Origin Policy）

浏览器规定：**协议 + 域名 + 端口**三者必须完全相同才叫“同源”。`http://localhost:5173`（前端 Vite）调 `http://localhost:8080`（后端 Spring Boot/Go），虽然都是 `localhost`，但**端口不同，依然跨域**！

**为什么 Postman / curl 能通，浏览器却报错？**
因为**拦截响应的是浏览器，而不是后端**（你的后端接口其实已经执行完毕甚至把数据写库了！）。没有同源策略，恶意网页就能在你浏览器里偷偷带着银行 Cookie 调转账接口读取余额。

> **重要安全误区**：CORS **不是服务端鉴权机制**！它只约束浏览器里的 JS 代码，防不住伪造请求的脚本/爬虫。后端依然必须做好 CSRF 防护、JWT/Session 鉴权与越权校验（见 [现代 Web 安全与鉴权](/01-cs-fundamentals/10-web-security-and-crypto)）。

### 4.2 简单请求 vs 预检请求（`OPTIONS` Preflight）

<DiagramSlot
  id="fe-ts-04-cors-preflight"
  title="CORS 跨域通信时序图：简单请求 vs 非简单请求（OPTIONS 预检）"
  type="请求时序图"
  goal="彻底看懂为什么 Chrome Network 面板里同一个 POST 接口会出现两条请求，以及后端怎么正确放行"
>

- **整体布局**：两列泳道（`浏览器前端 :5173` 与 `后端 API :8080`），上下拆分为“场景 A：简单请求”和“场景 B：非简单请求（触发预检）”。
- **核心元素与标注**：
  - 场景 A（`GET/HEAD/POST` + 简单请求头，如表单类型）：① 直接发出 `GET` 带 `Origin: http://localhost:5173` → ② 后端返回数据 + `Access-Control-Allow-Origin` 放行。
  - 场景 B（含 `Content-Type: application/json`、自定义头 `Authorization: Bearer ...` 或 `PUT/DELETE`）：
    - ① **浏览器先发探路包 `OPTIONS /api/orders`**（带 `Access-Control-Request-Method: POST`、`Access-Control-Request-Headers: authorization,content-type`）。
    - ② 后端必须放行 `OPTIONS` 并回 `204` + `Allow-Origin` + `Allow-Methods` + `Allow-Headers` + `Max-Age: 86400`（缓存预检结果 1 天）。
    - ③ 校验通过后，浏览器才真正发出 **`POST /api/orders`** 业务请求并允许 JS 读取响应！
- **关键流向与高亮**：底部醒目红框警示：“若携带 Cookie（`credentials: 'include'`），后端 `Allow-Origin` **严禁写 `*`**，必须精确回显合法白名单 Origin 且加上 `Access-Control-Allow-Credentials: true`。”

</DiagramSlot>

### 4.3 生产环境优雅解法：尽量别让浏览器真跨域！

- **本地开发阶段**：在 `vite.config.ts` 里配 `server.proxy` 把 `/api` 代理转发到后端 `localhost:8080`，浏览器以为自己一直在请求同源的 `:5173`。
- **线上生产阶段**：用 Nginx 或云原生网关（见 [Nginx / Envoy / APISIX](/07-cloud-native/ecosystem/01-nginx-envoy-apisix)）统一暴露 `https://app.example.com`，`/` 路由到前端静态产物，`/api/*` 反向代理到后端集群——**同源部署**不仅彻底消除 CORS 和双倍 `OPTIONS` 预检延迟，Cookie 配置也最安全干净。

## 5. 常见追问

**Q1（校招入门）：说说什么是闭包？平时开发中什么时候用到它，有什么风险？**
> **参考答法**：闭包就是函数和它声明时所在词法环境的组合，内层函数返回后依然保留对外部局部变量的引用。日常最常见的用途是防抖/节流函数里私藏 `timer`、封装私有状态，以及 React Hooks 底层依赖它记住渲染快照。风险在于如果把引用了大对象的闭包长期挂在全局或没注销的 DOM 事件上，GC 无法回收对应词法环境，导致内存泄漏。

**Q2（追问 TS 安全）：你们项目用了 TypeScript，后端返回字段类型错了页面还会报错吗？**
> **参考答法**：会的，因为 TS 的类型只存在于编译期，编译成 JS 后完全被擦除了。所以 TS 能帮我们拦住开发时手滑拼错属性名，但挡不住运行时后端脏数据或契约漂移。工程上一般双管齐下：一方面用 `unknown` 替代 `any` 强制做类型收窄，另一方面用 OpenAPI 生成契约类型，并在关键边界用 `zod` 做运行时校验。

**Q3（追问工程工具）：为什么现代新项目都倾向用 Vite 替代传统 Webpack？**
> **参考答法**：核心是开发环境构建模型的革新。Webpack 启动时要把整张依赖图从头打包成一个大 bundle，项目大了启动动辄二三十秒；Vite 在开发环境利用浏览器原生支持的 ESM，跳过全量打包，启动时只用 Go 写的 `esbuild` 快速预构建第三方依赖，页面真正 `import` 到哪个模块才即时编译哪个模块，冷启动基本亚秒级。而在生产环境为了合并请求和体积优化，Vite 底层依然会走 Rollup/Rolldown 打包。

**Q4（前后端联调高频）：为什么我的 POST JSON 接口在 Network 里发了两次请求？如果带 Cookie 跨域报错怎么排查？**
> **参考答法**：多出来的那一次是浏览器的 `OPTIONS` 预检请求（Preflight）。因为请求带了 `Content-Type: application/json` 或自定义 `Authorization` 头，触发了非简单请求规则，浏览器得先问后端允不允许跨域带这些头。排查时先确认网关和鉴权拦截器没有误拦 `OPTIONS`（它不带业务 Token！），再检查返回头是否包含匹配的 `Allow-Headers`/`Allow-Methods`。如果前端开了 `withCredentials`，后端 `Access-Control-Allow-Origin` **绝对不能配通配符 `*`**，必须精确匹配白名单域名并返回 `Allow-Credentials: true`。当然最省心的生产实践还是通过 Nginx 同源反代避免跨域，再配合 `Access-Control-Max-Age` 缓存预检。

---

> **上一篇**：[浏览器渲染与 JS 事件循环](/08-frontend-mobile/03-browser-and-event-loop) ｜ **下一篇**：[Vue 3 校招核心：组合式 API、Proxy 响应式与 Pinia](/08-frontend-mobile/05-vue3-essentials)
