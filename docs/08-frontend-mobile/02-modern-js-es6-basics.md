---
title: 零基础现代 JavaScript（ES6+）语法起手式
description: 面向后端转全栈的 ES6+ 核心语法速通：let/const 与 TDZ、7 大基本类型与 typeof null 历史 Bug、=== 严格相等与 ??/?.、普通函数 vs 箭头函数 this、浅拷贝陷阱、数组高阶函数类比 Java Stream、ESM 模块化与 fetch 404/500 不进 catch 血坑。
---

# 零基础现代 JavaScript（ES6+）语法起手式

> **阅读梯度**：`Lv0 零基础` → `Lv2 现代校招与工程实战` ｜ **前置建议**：建议先扫一眼 [现代 HTML5/CSS/Tailwind](/08-frontend-mobile/01-modern-html5-css-and-tailwind)（零基础也可直接读）
> **核心内容**：
> 1. `let` / `const` 与 `var` 的本质差异（暂时性死区 TDZ）、7 种基本类型与引用类型，以及 `typeof null === 'object'` 这个流传三十年的历史 Bug。
> 2. 为什么代码审查里看到 `==` 必须打回、如何用 **`===`**、**`??`（空值合并）** 和 **`?.`（可选链）** 写稳健防错逻辑而不误伤数字 `0` 和空串 `""`。
> 3. **普通函数 `this` 动态绑定** vs **箭头函数词法继承 `this`**，以及解构/展开运算符 `...` 的浅拷贝连坐坑。
> 4. 如何像写 Java Stream 一样熟练使用 **`map` / `filter` / `reduce` / `find` / `some` / `every`**，用 `ESM` 模块化，并用原生 `fetch` 稳妥调用后端 REST API（避开 `404/500` **不进 `catch`** 的头号血坑！）。

## 0. 写惯了 Java / Go 的人看 JS 会遇到哪些魔幻现象？

如果你来自强类型后端语言，刚打开一段 JavaScript 代码，多半会怀疑人生：

- 后端返回了 `0`（比如库存为 `0`），前端用 `data.stock || 10` 做兜底，结果页面显示库存 **`10`**，运营直接吓晕。
- 把后端生成的 64 位雪花订单号 `1834567890123456789` 原样放进 JS `number`，转手就变成了 `1834567890123456800`，末尾两位蒸发了！
- 调用 `fetch('/api/orders/999')`，后端明明返回了 `404 Not Found` 甚至 `500`，可 `try { ... } catch (err) { ... }` 里的 `catch` **连看都不看一眼**！
- 把一个对象的某方法传给定时器回调，执行时里面的 `this.name` 突然变成了 `undefined` 甚至直接崩溃。

好消息是：这些全都有极其清晰的底层原因。本篇专门把现代 **ES6+** 最核心、天天要写的语法基石一次性打通（更进阶的闭包、事件委托、原型链、`Promise.all`、TypeScript 与 Vite 构建请接着看 [现代 JS/TS 核心、Vite 原理与 CORS 跨域实战](/08-frontend-mobile/04-modern-js-ts-and-vite)）。

## 1. 变量声明与数据类型：`let`/`const`、7 大基本类型与雪花 ID 血坑

### 1.1 `var` 已退休：记住块级作用域与暂时性死区（TDZ）

老教材满屏都是 `var`，但现代项目**严禁再写 `var`**，统一遵循一条极简铁律：**默认全用 `const`，确实要重新赋值才用 `let`**。

- `var` 是**函数作用域**，且会**变量提升（Hoisting）**：声明行还没跑到，变量就已经悄悄存在且值为 `undefined`，极其容易把逻辑 Bug 藏得很深；它还允许同作用域重复声明。
- `let` 和 `const` 是**块级作用域**（`{ ... }` 内生效，和 Java/Go 的 `{}` 一样符合直觉），并且存在**暂时性死区（TDZ, Temporal Dead Zone）**：从代码块顶部到声明行之间访问该变量，引擎会直接大声抛出 `ReferenceError`，当场暴露错误。
- **`const` 锁的是绑定地址，不是内容**：和 Java 的 `final` 引用完全一致。

```js
console.log(oldVar) // undefined（var 提升带来的静默诡异行为）
var oldVar = 1

// console.log(modernLet) // ReferenceError: Cannot access 'modernLet' before initialization（TDZ！）
let modernLet = 2

const user = { name: 'Alice' }
user.name = 'Bob'  // ✅ 合法！没有改动 user 指向的堆地址
// user = {}       // ❌ TypeError: Assignment to constant variable
```

### 1.2 7 种基本类型 vs 引用类型（含两个后端最爱踩的坑）

JS 把所有值分成两大阵营：**7 种基本类型（Primitive，按值存在栈/执行上下文中，不可变）** 和 **引用类型（Object，如普通对象、数组、函数，本体存在堆内存，变量里只存地址引用）**。

7 种基本类型是：`string`、`number`、`boolean`、`undefined`、`null`、`symbol`（唯一键）、`bigint`（任意精度大整数；注意 **`JSON.stringify` / `JSON.parse` 原生不支持 `bigint` 并会直接抛错**，所以前后端接口传递 64 位雪花 ID 仍必须用 `string`）。

**必记两大历史名坑**：
1. **`typeof null === 'object'`**：这是 1995 年 JS 第一版实现时的著名 Bug——值底层标签全 0 被误判成对象标签。由于全网历史包袱太重至今未修！判断是不是 `null` **永远用 `x === null`**，绝不要用 `typeof x === 'object'`！
2. **JS `number` 是 IEEE 754 双精度 64 位浮点数**（只有一种数字类型，不分 `int` 和 `double`！）：
   - `0.1 + 0.2 === 0.30000000000000004`（和所有 IEEE 754 语言一样，**算钱永远用分（整数）或交由后端处理**）。
   - **安全整数上限只有 `2^53 - 1 = 9007199254740991`（16 位）**！而后端 Java `Long` / 雪花算法 ID 往往是 19 位（如 `1834567890123456789`），直接丢给前端当 JSON 数字解析会**静默丢失末尾精度**！生产铁律：**后端序列化 64 位 ID 给前端时必须转成 `string` 字符串！**（相关原理见 [限流降级与分布式 ID](/06-rpc-distributed/09-resilience-and-distributed-id)）。

<DiagramSlot
  id="fe-es6-01-stack-heap-and-tdz"
  title="基本类型直存 vs 引用类型堆指针（左）与 var 提升 vs let/const 暂时性死区（右）"
  type="左右对比图"
  goal="直观建立 JS 内存值/引用拷贝心智，同时彻底搞懂 TDZ 为什么比 var 更安全"
>

- **整体布局**：左右双栏。左栏画栈区与堆区方格；右栏画代码块从上到下的执行时间线。
- **核心元素与标注**：
  - 左栏：栈格 `const count = 42` 直接存放数值 `42`；栈格 `const user` 存放地址 `0x20A`，箭头指向堆内存 `{ name: "Alice" }`，并在 `user` 旁画一把锁标明 “`const` 锁住的是 `0x20A` 这根箭头，而非堆里字段”。
  - 右栏：左侧 `var` 块顶部虚线提升 `var a = undefined`（黄色提示“悄悄返回 undefined”）；右侧 `let/const` 块顶部到声明行之间刷红色斜纹标注 **`TDZ 暂时性死区：提前访问立即报 ReferenceError`**，跨过声明行才变绿色可用区。
- **关键流向与高亮**：右下角附小贴士：“`typeof null === 'object'` 是 1995 年遗留 Bug，判空永远用 `=== null`。”

</DiagramSlot>

## 2. 相等比较、空值安全与真假值陷阱

### 2.1 `==` 隐式转换魔幻剧场 vs 永远用 `===`

JS 的双等号 `==` 会偷偷帮你做一系列令人抓狂的类型转换：

```js
0 == ''          // true
0 == '0'         // true
false == []      // true
' \t\n ' == 0    // true
null == undefined // true
```

**全栈铁律**：代码里**永远只写三等号 `===`（严格相等）和 `!==`**——类型不同直接判 `false`，绝不猜谜！唯一的特殊边界是 `NaN === NaN` 为 `false`，判断 NaN 用 `Number.isNaN(x)`，或者直接用 `Object.is(a, b)`。

### 2.2 `null` vs `undefined`：`??` 才是空值兜底的真神

- **`undefined`**：系统默认的“未赋值/缺省”——变量声明了没初始化、函数参数没传、对象上不存在这个字段。
- **`null`**：程序员**主动表达“这里明确没有值”**（如后端数据库查空返回 JSON 的 `null`）。

接着看最痛的真假值陷阱！在 `if (...)` 或 `||` 里，JS 把下面这些值都当成假值（**Falsy**）：`false`、`0`、`-0`、`0n`、`""`（空串）、`null`、`undefined`、`NaN`。**其余全是真值——特别注意空数组 `[]` 和空对象 `{}` 在 JS 里都是 `true`！（这和 Python 的 `bool([]) == False` 完全相反，Python 后端同学必踩！）**

正因 `0` 和 `""` 是 Falsy，老式 `||` 兜底写法会酿成大祸——ES2020 引入的 **`??`（空值合并）** 只认 `null` 和 `undefined`，完美保住合法的 `0`、`""` 和 `false`！再配上 **`?.`（可选链）** 安全读取嵌套属性，彻底告别 `Cannot read properties of undefined` 白屏：

```js
const stock = 0
console.log(stock || 10) // ❌ 10！把合法库存 0 当成假值覆盖了
console.log(stock ?? 10) // ✅ 0！只有 null 或 undefined 才回退到 10

const discountText = ''
console.log(discountText ?? '无折扣') // ✅ ''（保住空串意图）

// 可选链 ?. 遇 null/undefined 立刻短路返回 undefined，不会抛错炸白屏
const city = apiResponse?.user?.address?.city ?? '未知城市'
```

<DiagramSlot
  id="fe-es6-02-equality-and-nullish"
  title="|| 逻辑或误伤合法零值 vs ?? 空值合并精准兜底逻辑流"
  type="左右对比图"
  goal="一图记死何时用 ?? 与 ?.，再也不把后端返回的 0 或空串误覆写成默认值"
>

- **整体布局**：左栏画 `||` 的判定分流门，右栏画 `??` 的判定分流门；顶部并排列出 6 个测试输入：`null`、`undefined`、`0`、`""`、`false`、`42`。
- **核心元素与标注**：
  - 左栏 `a || default`：红色过滤漏斗同时拦截了 `null`、`undefined` 以及 **`0`、`""`、`false`、`NaN`**，统统改成 `default`（标注“业务事故高发！”）。
  - 右栏 `a ?? default`：绿色精准过滤网**只放过 `null` 和 `undefined` 进兜底**，而 `0`、`""`、`false` 原样直通左侧结果！
- **关键流向与高亮**：右下角标注 Python 对比红字：“警惕：JS 里 `Boolean([]) === true`、`Boolean({}) === true`，判空数组写 `arr.length === 0`！”

</DiagramSlot>

## 3. 函数、`this` 绑定真相与箭头函数

在 Java 里，`this` 永远铁板钉钉指向当前实例对象；但在 JS 里，**普通函数的 `this` 是在调用那一刻才动态决定的（谁点了 `.` 调用它，`this` 就指向谁）！**

```js
const counter = {
  count: 0,
  inc() {
    this.count += 1
  }
}

counter.inc() // ✅ 点号前面是 counter，所以 this === counter，count 变 1

const detached = counter.inc
detached()    // ❌ 独立调用！严格模式下 this === undefined，直接 TypeError 崩溃！
```

而 **ES6 箭头函数 `() => {}`** 干了一件极为清爽的事：**它自己根本没有 `this`，而是永远“词法继承”它定义时所在外层作用域的 `this`！**（像打包带走了外层的 `this`，无论怎么把它当回调传递都不会丢。）

```js
const timer = {
  seconds: 0,
  start() {
    // 箭头函数捕获了 start() 里的 this（即 timer 实例）
    setInterval(() => {
      this.seconds += 1
    }, 1000)
  }
}
```

<DiagramSlot
  id="fe-es6-03-this-binding-dynamic-vs-lexical"
  title="普通函数运行时动态绑定 this（左）vs 箭头函数定义时词法继承 this（右）"
  type="左右对比图"
  goal="彻底摆脱 JS this 指向玄学，写回调函数时一眼知道该用箭头函数"
>

- **整体布局**：左右双栏对比同一份 `setTimeout(cb, 100)` 回调在调用时刻的 `this` 来源。
- **核心元素与标注**：
  - 左栏（普通函数 `function() {}`）：虚线从 `obj.run()` 断开，回调函数被定时系统孤立调用，红箭头标出“调用者缺失 → 严格模式 `this === undefined`（或浏览器非严格 `window`）”。
  - 右栏（箭头函数 `() => {}`）：箭头函数上画一个绿色小锁扣，虚线箭头回指外层 `run()` 出生时的作用域 **`this === obj`**，标明“无自身 `this`、无 `arguments`、不能 `new` 构造”。
- **关键流向与高亮**：底部总结口诀：“回调 / `map` / 事件处理 / 定时器优先箭头函数；对象里要靠 `.` 调用访问自身的方法或需要 `this` 的地方用普通方法简写 `inc() {}`。”

*(注：传统 `function` 内部会自动绑定一个隐式类数组对象 `arguments` 来接收全部实参，而箭头函数没有自身 `arguments`——现代 ES6+ 无论哪种函数，都统一推荐写更清晰的剩余参数 `(...args)` 来替代 `arguments`。)*

</DiagramSlot>

## 4. 解构赋值、展开运算符 `...` 与浅拷贝血坑

ES6 解构赋值让你像拆快递包裹一样把对象或数组字段一步提取出来，非常适配接后端 JSON：

```js
// 对象解构：支持重命名 + 默认值
const { id: orderId, status = 'PENDING', items = [] } = response.data

// 数组解构：忽略中间项或一键交换变量
const [first, , third] = ['a', 'b', 'c']
let a = 1, b = 2;
[a, b] = [b, a] // 不用临时变量 tmp 交换！
```

展开运算符 `...` 则用来快速合并或复制数组/对象（在 React/Vue 更新状态时天天见）。**但请把这条警告刻在脑门上：`{ ...obj }` 和 `[...arr]` 都是浅拷贝（Shallow Copy）！** 它只克隆第一层壳子，如果里面嵌了子对象或数组，拷贝件和原件**依然共享同一块堆内存！**

```js
const origin = { name: 'Alice', profile: { role: 'user' } }
const copy = { ...origin }

copy.name = 'Bob'            // ✅ 顶层基本类型，互不影响
copy.profile.role = 'admin'  // 🚨 爆炸！origin.profile.role 也跟着变成了 'admin'！

// 现代深拷贝内置方案（支持对象/数组/Date/Map/Set，且处理循环引用，但不能拷贝函数）
const deepCopy = structuredClone(origin)
```

<DiagramSlot
  id="fe-es6-04-shallow-vs-deep-copy"
  title="展开运算符 {...obj} 浅拷贝共享引用陷阱（左）vs structuredClone 深拷贝独立堆图（右）"
  type="内存布局图"
  goal="直观看到为什么改 copy.profile.role 会悄悄污染原对象 origin"
>

- **整体布局**：左右双栏，各自上半部分画 `origin` / `copy` 顶层外壳框，下半部分画堆里的 nested `{ role: 'user' }` 对象。
- **核心元素与标注**：
  - 左栏（`{ ...origin }`）：两个不同的外框（`name` 字段各自独立），但两者的 `profile` 字段同时拉出**红色交叉箭头指向堆里同一个 `{ role: ... }` 方块**！修改后原件连带变红污染。
  - 右栏（`structuredClone(origin)`）：不仅外框独立，连下层 `profile` 对象也被完整克隆出第二份独立方块，两条绿色平行箭头互不干扰。
- **关键流向与高亮**：标注 React/Vue 状态更新法则：“改嵌套字段时，必须逐层展开 `{ ...origin, profile: { ...origin.profile, role: 'admin' } }` 或用不可变方案。”

</DiagramSlot>

## 5. 数组高阶函数：前端版的 Java Stream！

写过 Java 8+ Stream 或 Python 推导式的同学，看 JS 数组高阶函数会倍感亲切——**它们默认都不修改原数组，链式写起来极度丝滑**：

| JS 数组方法 | 类比 Java Stream / Python | 返回值 | 典型场景 |
| :--- | :--- | :--- | :--- |
| `map(fn)` | `.map(fn)` / 列表推导 | **等长新数组** | 把订单对象数组转成订单号数组 |
| `filter(fn)` | `.filter(fn)` | 满足条件的新数组 | 筛选所有 `status === 'PAID'` 的订单 |
| `reduce(fn, init)` | `.reduce(init, fn)` | **单个汇总值**（数字/对象/Map） | 计算购物车总金额、按状态分组计数 |
| `find(fn)` | `.filter().findFirst()` | 首个匹配元素或 `undefined` | 找 `id === 42` 的那一条记录 |
| `some(fn)` | `.anyMatch(fn)` | 布尔值 | 检查购物车里是否有任意缺货商品 |
| `every(fn)` | `.allMatch(fn)` | 布尔值 | 检查所有表单项是否都校验通过 |

```js
const orders = [
  { id: 1, paid: true, amount: 120 },
  { id: 2, paid: false, amount: 80 },
  { id: 3, paid: true, amount: 300 },
]

// 统计已支付订单总金额（链式声明式写法，一眼读懂）
const totalPaid = orders
  .filter((o) => o.paid)
  .map((o) => o.amount)
  .reduce((sum, amt) => sum + amt, 0) // 420
```

**顺带避开两个数组大坑**：
1. **`sort()` 默认会修改原数组，而且默认按字符串字典序排序！** `[10, 2, 1].sort()` 会得到 **`[1, 10, 2]`**！排数字必须传比较器 `nums.toSorted((a, b) => a - b)`（`toSorted` 是 ES2023 新增的不改原数组安全版）。
2. 会改变原数组的方法要格外留神：`push / pop / shift / unshift / splice / sort / reverse`——在 React 状态更新中直接调用它们会导致视图不刷新！

## 6. `ESM` 模块化与原生 `fetch` 调后端 REST 接口

### 6.1 `ESM`（`import` / `export`）：现代前后端通用标准

早期 JS 没有模块系统，全靠 `<script>` 往全局贴变量撞车；后来 Node.js 发明了 CommonJS（`require` / `module.exports`，运行时动态加载）。今天无论浏览器、Vite 还是现代 Node.js，统一标准都是 **ESM（ECMAScript Modules）**：支持**静态分析**，打包工具能精准做 **Tree-Shaking**（“摇树优化”，在打包构建阶段自动剔除未被任何文件 `import` 使用到的死代码）。

```js
// api/user.js
export const API_BASE = '/api/v1'           // 命名导出（一个文件可有多个，导出名必须一致）
export function formatName(u) { return u.name.trim() }
export default class UserClient {}          // 默认导出（一个文件最多一个，引入可任意起名）

// main.js
import UserClient, { API_BASE, formatName as fmt } from './api/user.js'
```

### 6.2 `fetch` 血泪头号坑：`404` / `500` **不会进 `catch`！**

这是几乎每个全栈新手上线后都会中招的超级大坑。和 `axios` 等第三方库不同，**浏览器原生的 `fetch()` 只在“网络彻底断开、DNS 失败、跨域拦截、主动 abort 取消”时才会 reject 进 `catch`！** 只要服务器勉强回了你一个 HTTP 响应——哪怕状态码是 `401 未登录`、`404 不存在` 还是 `500 服务器炸了`——**`fetch` 都会高高兴兴地走 `resolve` 正常分支！**

<DiagramSlot
  id="fe-es6-05-fetch-vs-http-status"
  title="原生 fetch() Promise 状态分流真相：网络故障 vs HTTP 4xx/5xx"
  type="请求时序图"
  goal="彻底记住 fetch 必须手动检查 res.ok，否则后端报 500 前端还会当成成功去解析 JSON"
>

- **整体布局**：左侧发起 `await fetch(url)`，中间分成上下两条绿色/红色分叉流向不同的终点框。
- **核心元素与标注**：
  - 上轨（网络层根本没通：断网 / DNS 挂了 / CORS 拦截 / `AbortController` 超时）：直接落入 **`Promise rejected` → 进入 `catch (err)`**。
  - 下轨（拿到了任何 HTTP 响应）：无论返回 **`200 OK`** 还是 **`404 / 500`**，全部先进入 **`Promise fulfilled`（绿色假象！）**。随后设一道紫色检查闸门 **`if (!res.ok)`**（即 `status < 200 || status >= 300`）：不通过时主动 `throw new Error(...)` 引流回错误处理！
- **关键流向与高亮**：高亮标注“204 No Content 也没有 JSON body，直接调 `res.json()` 会报 SyntaxError！”

</DiagramSlot>

下面这段就是你在真实全栈项目里可以直接抄走的稳健 `fetch` 封装模板（含 **`res.ok` 检查** + **`AbortController` 超时取消** + **安全 JSON 解析**）：

```js
export async function requestJson(url, { method = 'GET', body, timeoutMs = 8000 } = {}) {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs) // 防后端卡死无限挂起

  try {
    const res = await fetch(url, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : undefined,
      body: body ? JSON.stringify(body) : undefined,
      signal: controller.signal,
    })

    if (!res.ok) { // 必查！404/500 不会自动进 catch
      const errText = await res.text().catch(() => '')
      throw new Error(`HTTP ${res.status}: ${errText || res.statusText}`)
    }
    if (res.status === 204) return null // 204 无响应体，避免 res.json() 炸错
    return await res.json()
  } finally {
    clearTimeout(timer) // 及时清理定时器防泄漏
  }
}
```

## 7. 常见追问

**第 1 问（校招入门）：`var`、`let`、`const` 有什么区别？为什么推荐默认用 `const`？**
> 答法脉络：从作用域（函数 vs 块级）、变量提升 vs TDZ（提前访问 `let/const` 直接报 `ReferenceError` 而非静默 `undefined`）、重复声明限制三点讲透。补充 `const` 只锁引用地址不锁对象内部属性（类似 Java `final`），默认 `const` 能减少意外重赋值 Bug，让代码意图更清晰。

**第 2 问（高频陷阱）：为什么大家都不让用 `==`？`||` 和 `??` 在处理后端字段时有什么坑？**
> 答法脉络：`==` 会触发隐式类型转换（如 `0 == ''`、`false == []`），所以生产统一用 `===`；而 `||` 按真假值判断，会误伤合法的 `0`、`""` 和 `false`（例如库存为 `0` 却被兜底成默认库存 `10`），`??` 只对 `null` 和 `undefined` 生效，配合 `?.` 可选链安全防白屏。顺带提醒 64 位雪花 ID 超过 JS `2^53 - 1` 安全整数范围，后端必须以字符串返回。

**第 3 问（进阶原理）：箭头函数和普通函数核心区别是什么？展开运算符 `...` 做拷贝安全吗？**
> 答法脉络：核心在于 `this`——普通函数运行时动态绑定（丢进回调极易丢失 `this`），箭头函数词法继承定义时的外层 `this`（且无自身 `arguments`、不能 `new`）。展开运算符 `...` 只是**浅拷贝**，嵌套对象仍共享堆引用，改副本嵌套字段会连带污染原件，需逐层展开或用 `structuredClone` 深拷贝。

**第 4 问（全栈实战）：你用原生 `fetch` 调后端接口遇到 500 会进 `catch` 吗？怎么优雅封装超时和错误？**
> 答法脉络：斩钉截铁答**不会**——`fetch` 仅在网络故障、CORS 拦截或请求被 abort 时 reject，收到 `404/500` 仍走 fulfilled。所以必须显式检查 `res.ok` 主动抛错、处理 `204` 空响应体避免 `res.json()` 崩溃，并用 `AbortController` + `setTimeout` 实现请求超时并在 `finally` 清理定时器。

---

> **下一站推荐**：有了扎实的 ES6+ 手感，立刻继续阅读 [浏览器渲染与 JS 事件循环](/08-frontend-mobile/03-browser-and-event-loop) 和 [现代 JS/TS 核心、Vite 原理与 CORS 跨域实战](/08-frontend-mobile/04-modern-js-ts-and-vite)，彻底打通前端运行时与工程化全链路！
