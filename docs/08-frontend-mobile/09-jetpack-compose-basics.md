---
title: Jetpack Compose 入门：类比 React/Vue 吃透声明式移动端 UI
description: 面向后端/Web 转 Android 零基础读者的精炼入门：用 React/Vue 镜像类比讲透声明式 UI、@Composable 本质、重组三大原则、Stability 智能跳过与 Modifier 链式顺序像素真相。
---

# Jetpack Compose 入门：类比 React/Vue 吃透声明式移动端 UI

> **阅读梯度**：`Lv1 校招夯基` → `Lv2 现代校招与工程实战` ｜ **前置建议**：建议先读过 [Vue 3 校招核心](/08-frontend-mobile/05-vue3-essentials) 或 [React 18/19 校招核心](/08-frontend-mobile/06-react-hooks-and-fiber)（用 Web 经验迁移学 Compose 效率翻倍！）
> **核心内容**：
> 1. 为什么现代 Android 开发全面转向 **Jetpack Compose**，它和 React/Vue 的底层映射关系是什么。
> 2. `@Composable` 注解到底施了什么魔法（Kotlin 编译期转换 + Slot Table 槽表，不是简单注解）。
> 3. **重组（Recomposition）三大核心原则**（并行、乱序、可跳过/取消）以及它为什么强制要求函数纯洁无副作用。
> 4. **Stability（稳定性）与智能跳过**里的经典 `List<T>` 陷阱，以及为什么 **`Modifier` 链式顺序直接决定画出来的像素！**

## 0. 写过 React/Vue 的人看 Compose 是什么体验？

过去做 Android 开发，工程师必须先写一份 XML 布局文件画框框，再在 Kotlin/Java 代码里写满屏 `findViewById(R.id.tv_price)` 找控件，手动调用 `textView.setText(...)` 去改界面——跟早期原生 JS 时代手撸 DOM 一模一样，状态分散在界面控件身上，动不动就忘更新或空指针崩溃。

**Jetpack Compose** 就是 Android 官方带来的“React/Vue 级别声明式 UI 革命”，彻底告别了繁琐的 XML 和 `findViewById`。如果你刚学完前面两篇 Web 框架，对照下面这张表，**5 分钟就能打通全部直觉**：

| 概念 | React 18/19 | Vue 3 | Jetpack Compose（Kotlin） |
| :--- | :--- | :--- | :--- |
| 核心范式 | `UI = f(state)` | 声明式模板 | `UI = f(state)` |
| UI 构建单元 | 函数组件 `function Card()` | 单文件组件 `.vue` | **`@Composable fun Card()`** |
| 局部记忆状态 | `useState` | `ref()` | **`remember { mutableStateOf(...) }`** |
| 增量刷新术语 | Re-render + Diff | 响应式更新 + Diff | **Recomposition（重组）** |
| 防无意义重绘 | `React.memo` | 自动细粒度追踪 | **Smart Skipping（智能跳过）** |
| 布局原语 | Flexbox (`row` / `column`) | Flexbox | **`Row` / `Column` / `Box`** |
| 样式修饰 | Tailwind / CSS 类链 | CSS | **`Modifier` 链式调用（顺序极关键！）** |

<DiagramSlot
  id="mob-compose-01-xml-vs-compose"
  title="传统命令式修改视图（左）vs Jetpack Compose 声明式单向刷新（右）"
  type="左右对比图"
  goal="一秒看懂 Compose 彻底消除了“UI 控件自身存一份状态、内存业务模型再存一份状态”的双份数据同步噩梦"
>

- **整体布局**：左右双栏对比“收到新订单消息时更新角标 + 按钮文案”。
- **核心元素与标注**：
  - 左栏（命令式旧痛点）：业务数据 `count` 改动后，开发者必须手动调 `badge.setText()`、`btn.setEnabled()`、`emptyView.setVisibility(GONE)`，漏掉任何一行就会出现 **“角标显示 0 但列表有 3 条”** 的不一致 Bug（红色警告叉）。
  - 右栏（Compose 声明式）：只有一个唯一数据源 `uiState`，数据流向下喂给 `@Composable fun OrderScreen(state)`，Compose 引擎自动比较差异并只重绘变动的 UI 节点（绿色单向闭环“单一事实来源 SSOT”）。
- **关键流向与高亮**：标注一句类比：“跟 React `UI = f(state)` 是完全同一套灵魂，只是目标平台从浏览器 DOM 换成了 Android 原生画布！”

</DiagramSlot>

## 1. 第一步直觉：`@Composable` 注解到底干了什么？

新手常以为 `@Composable` 是个运行期反射注解（类似 Spring `@Service`）。**其实不是！**

它是一个交给 **Kotlin 编译器插件（Compose Compiler）** 的编译期标记——跟 Kotlin 协程的 `suspend` 关键字如出一辙！编译器在后台默默给每个 `@Composable` 函数塞进了一个隐藏参数 **`$composer: Composer`**。

```kotlin
// 你写的代码（极其清爽）
@Composable
fun Greeting(name: String) {
    Text(text = "Hello, $name!")
}

// 编译器大致改写后（概念示意，帮助理解底层）
fun Greeting(name: String, $composer: Composer, $changed: Int) {
    // 借助 $composer 查询“Slot Table（槽表）”：name 和上次一样吗？
    // 一样就跳过执行！不一样才更新节点！
    Text(text = "Hello, $name!", $composer, ...)
}
```

**Slot Table（槽表）直觉**：React 在内存里建两棵 JS 虚拟 DOM 对象树来 Diff；Compose 则更省内存，底层维护一块类似 **文本编辑器 `Gap Buffer`（带可移动空隙的紧凑连续数组，方便在中间原地高效增删 UI 槽位）** 的连续数据结构（记录组件调用位置、参数快照和 `remember` 缓存值）。状态改变时顺着数组线性比对差异，GC 压力极小，更契合手机有限的内存与电量！

## 2. 现代核心原理：重组（Recomposition）三大铁律

当某个 `State` 发生变化，Compose 会重新调用读取了该状态的 `@Composable` 函数，这个过程叫**重组（Recomposition）**。和普通函数不同，Compose 对重组定下了三条极为激进的调度规则（**校招与社招移动端面试必考！**）：

<DiagramSlot
  id="mob-compose-02-recomposition-rules"
  title="Compose 重组（Recomposition）三大核心原则与禁忌"
  type="架构拓扑图"
  goal="直观记住重组可能并行、乱序、随时取消或跳过，因此函数体内严禁写副作用代码"
>

- **整体布局**：中间一棵组件树（根节点 `Screen`，子节点 `Header`、`FeedList`、`BottomBar`），四周环绕四张简洁特性卡片。
- **核心元素与标注**：
  - 卡片 1 **尽可能跳过未变化部分（Smart Skipping）**：`Header` 与 `BottomBar` 读取的参数未变，标灰打钩“直接跳过，省电省 CPU”。
  - 卡片 2 **可乱序执行（Out of Order）**：高优先级的用户可见 `FeedList` 可以插队先于次要节点重组。
  - 卡片 3 **可并行执行（Parallel）**：不同独立子树理论可分配到后台多线程并行计算（所以**禁止读写共享可变变量**！）。
  - 卡片 4 **乐观执行且可被取消（Optimistic / Cancellable）**：重组到一半突然来了更新的 `state`，Compose 会果断扔掉半成品重新开始！
- **关键流向与高亮**：底部醒目红条警示：“绝对禁止在 `@Composable` 函数体直接发网络请求、写数据库或做 `var count++` 全局累加！”

</DiagramSlot>

```kotlin
// ❌ 严重错误：把副作用直接写在 Composable 函数体里！
@Composable
fun BadList(items: List<String>) {
    var totalRendered = 0 // 甚至别用外部可变变量累加
    sendAnalyticsEvent("viewed") // 重组 10 次就误报 10 次埋点，且可能被中途取消乱序执行！
    Column {
        items.forEach {
            Text(it)
            totalRendered++ // 并行/乱序/重复重组下数字彻底乱套！
        }
    }
}
```

正确的副作用写法（如 `LaunchedEffect` / `SideEffect`）将在下一篇专门拆解。记住一条底线：**把 `@Composable` 当成纯粹、幂等、飞快的函数**，不要在里面做重计算或改外部状态！

## 3. 智能跳过（Smart Skipping）与稳定性（Stability）陷阱

Compose 能跑出 120 FPS 丝滑帧率，全靠“**输入参数没变就跳过函数执行**”。但编译器怎么敢确定“参数真的没变”？它必须在编译期判断参数类型是不是 **Stable（稳定）** 的：

- **天然稳定**：基础类型（`Int`、`String`、`Boolean`、`Float`）、函数引用、所有字段都是 `val` 且类型稳定的 `data class`。
- **经典不稳定大坑（`List<T>` 陷阱！）**：

```kotlin
// ❌ 传统陷阱：kotlin.collections.List 是只读接口，但底层完全可能是个随时被原地 .add() 的 MutableList！
data class OrderUiState(
    val title: String,         // 稳定
    val items: List<String>,   // Compose 无法保证它不会被外部悄悄修改 -> 标为 Unstable！
)
```

在传统（Strong Skipping 开启前）Compose 编译器眼里，因为 `OrderUiState` 含有一个 `List` 字段，整个类都被打上 **`Unstable`（不稳定）** 标签——哪怕父组件只是改了无关的计时器秒数，接收 `OrderUiState` 的重型子组件也**不敢跳过，被迫跟着疯狂重组**！

<DiagramSlot
  id="mob-compose-03-stability-and-skipping"
  title="Compose 编译器 Stability 判定与 Strong Skipping 跳过策略"
  type="决策流程图"
  goal="看懂为什么普通 List 曾导致组件白白重组，以及现代 Kotlin 2.0+ Strong Skipping 模式怎么兜底"
>

- **整体布局**：左侧输入 `参数类型检查`，分支为绿色 `Stable` 路径与橙色 `Unstable` 路径，右侧汇聚到 `是否跳过重组`。
- **核心元素与标注**：
  - 绿色 `Stable` 路径（`val` 原始值 / `@Immutable` / `ImmutableList`）：使用结构相等 **`equals()`** 判断是否变化 → 相等即跳过（哪怕换了新对象实例但内容相同也能跳过！）。
  - 橙色 `Unstable` 路径（`var` 可变字段 / 标准 `List<T>` / 第三方模块类）：
    - 旧版默认：直接**禁止跳过**，每次父级重组都陪跑（红标卡顿风险）。
    - **现代 Kotlin 2.0.20+ 默认开启 Strong Skipping Mode**：降级用**引用相等 `===`** 检查——只要还是同一个对象引用依然能跳过！但若每次重组都构造全新列表实例，仍会触发重组，此时用 `ImmutableList` 或 `@Immutable` 依然是最佳实践。
- **关键流向与高亮**：标注一句工程结论：“保持 UI State 为不可变 `data class` + 尽量使用 `ImmutableList`（`kotlinx.collections.immutable`），是最稳妥的性能习惯。”

</DiagramSlot>

## 4. 三大基础布局与 `Modifier` 链式顺序决定生死

Compose 放弃了复杂嵌套的传统 Relative/LinearLayout 组合，日常 90% 的界面只靠三个积木拼出来：
- **`Column`**：从上到下竖排（对应 CSS `flex-direction: column`）。
- **`Row`**：从左到右横排（对应 CSS `flex-direction: row`）。
- **`Box`**：叠在一起层叠摆放（对应 CSS `position: relative` + 绝对定位，如图片右下角叠一个“VIP”角标）。

而真正让每个刚转来的工程师目瞪口呆的，是 **`Modifier`（修饰符）的链式顺序**——它在 CSS 里 `padding` 和 `background` 怎么写顺序无所谓，**在 Compose 里调换两行顺序，画出来的像素完全不一样！**

因为 Compose 的 `Modifier` 不是平铺的样式字典，而是一层层**由外向内包裹的装饰器中间件**（就像后端的 Servlet Filter / Gin Middleware 责任链！）。

<DiagramSlot
  id="mob-compose-04-modifier-order-pixels"
  title="Modifier 链式顺序像素级对比：padding 在前 vs background 在前"
  type="左右对比图"
  goal="一秒建立“Modifier 从外到内逐层嵌套生效”的直觉，从此不再调错内外边距和点击热区"
>

- **整体布局**：画布左右两张 1:1 比例尺像素示意框，内部都画同一个文本 `"提交"`（高 40dp × 宽 80dp）。
- **核心元素与标注**：
  - 左图：`.padding(16.dp).background(Color.Blue)`
    - 最外层先留出 **16dp 透明空白**（标注“相当于 CSS `margin`！”）。
    - 再在剩下的内部区域涂上 **蓝色背景**，包裹 `"提交"`。蓝色块紧凑贴着文字。
  - 右图：`.background(Color.Blue).padding(16.dp)`
    - 最外层先涂满一整块 **大号蓝色背景**。
    - 再往里面缩进 **16dp 蓝色内边距**（标注“相当于 CSS `padding`！”），文字居中在蓝色大块里，蓝框四周宽出 16dp！
- **关键流向与高亮**：底部附加一条实战高频陷阱图标：“`.clickable {}` 也同理！写 `.padding(16.dp).clickable {}` 外圈空白**点不中**；把 `.clickable {}` 放在 `.padding(16.dp)` 前面才能扩大手指可点击热区（符合移动端 `>= 48dp` 无障碍标准——注：Android 里的 **`dp`** 是密度无关像素 Density-independent Pixels，保证在不同分辨率屏幕上物理点击大小一致，字体则用跟随系统字号缩放的 **`sp`**）！”

</DiagramSlot>

```kotlin
// 对比记忆：想象成从左到右剥洋葱（先执行的在最外层）
Box(
    modifier = Modifier
        .clickable { onSubmit() }        // 第 1 层（最外）：整个大区域（含内边距）都能点！
        .background(Color(0xFF2563EB))   // 第 2 层：涂上蓝色背景
        .padding(horizontal = 20.dp, vertical = 12.dp) // 第 3 层（最内）：文字四周撑开蓝底
) {
    Text(text = "提交订单", color = Color.White)
}
```

### 4.1 后端/Web 转 Compose 最常懵的三对高频细节

刚从 CSS Flexbox 转过来写 Compose，只要理清下面三组对比，布局基本不会再翻车：

1. **`Arrangement`（主轴） vs `Alignment`（交叉轴）**：在 `Row`（横排）里，主轴是水平方向，所以控制子元素水平间隔或靠右用 `horizontalArrangement`（类似 `justify-content`），垂直居中用 `verticalAlignment`（类似 `align-items`）；到了 `Column`（竖排）里刚好反过来，用 `verticalArrangement` 与 `horizontalAlignment`。记死一句话：**`Arrangement` 管排布方向上的“怎么散开”，`Alignment` 管垂直方向的“怎么对齐”。**
2. **宽高约束不是“谁想多大就多大”**：Compose 的测量遵循“父约束传递给子、子在范围内报尺寸、父摆放子”的单遍测量（Single-pass Layout，性能比老 XML 多次测量高一个量级！）。想让组件占满屏幕用 `fillMaxSize()`；如果链式里写了两个 `.size(100.dp).size(60.dp)`，**外层（先写的）约束优先级更高**，最终尺寸依然被锁死在 `100.dp`！
3. **`@Preview` 实时预览与“只传数据不传 ViewModel”**：Compose 内置 `@Preview` 注解，不必每次改个颜色就重装 APK 到模拟器。前提是把界面拆成接收纯数据的无状态组件（如 `OrderCard(title, price)`），这样预览器和单元测试都能瞬间渲染出结果；一旦把依赖网络或数据库的 `ViewModel` 直接塞死进卡片组件，`@Preview` 当场崩溃！

### 4.2 顺手避开两个高频性能小坑

- **别在每次重组都 `items.sortedBy { ... }`**：如果列表排序开销不小，必须用 `remember(items) { items.sortedBy { ... } }` 缓存起来（类比 React `useMemo`），否则每次按钮动画闪烁都会把列表白白重排一遍。
- **使用 `graphicsLayer` 做动画**：跟浏览器端优先改 `transform` 跳过 Layout 一样，Compose 做位移、缩放、旋转和透明度动画时，优先用 `Modifier.graphicsLayer { alpha = ...; translationX = ... }`（配合 lambda 版本）——它能**跳过重组与重新测量**，直接在渲染阶段驱动 GPU 更新，稳定跑满 120 FPS！

## 5. 常见追问

**Q1（校招入门）：Jetpack Compose 相比传统 XML View 最大的优势是什么？`@Composable` 的原理是什么？**
> **参考答法**：Compose 是声明式 UI，通过 `UI = f(state)` 的单一事实来源模式，彻底省掉了 `findViewById` 和手动同步多处控件状态的模板代码，开发和复用效率极高。原理上 `@Composable` 不是运行期反射注解，而是由 Kotlin 编译器插件改写函数签名，注入隐藏的 `$composer` 参数（类似 `suspend` 协程机制），运行时把节点和状态存在紧凑的 Slot Table（槽表）数组里做高效增量重组。

**Q2（追问核心规则）：Compose 的重组（Recomposition）有哪些关键特性？写代码时要注意什么禁忌？**
> **参考答法**：核心特性有三点：一是**尽量跳过未变化子树**；二是**可能乱序或并行执行**（按优先级调度，甚至多线程）；三是**乐观且可被中途取消**（新状态到达就丢弃旧重组）。所以最大的禁忌就是不能在 `@Composable` 函数体里直接写副作用——比如发请求、埋点上报或改外部共享变量，否则会出现重复请求、数据错乱甚至死循环；副作用必须交给 `LaunchedEffect` / `DisposableEffect` 等受控 API。

**Q3（追问性能优化）：听说 Compose 里传 `List` 给子组件会影响跳过重组，这是真的吗？现代版本怎么处理？**
> **参考答法**：原因在于 `kotlin.collections.List` 是只读接口，但运行期传入的真实对象可能是随时会被原地修改的 `MutableList`，所以早期 Compose 编译器把它判为 `Unstable`（不稳定），导致包含它的 `data class` 参数无法安全跳过重组。工程上的标准做法是保持 UI State 为不可变 `data class`，集合字段用 `kotlinx.collections.immutable` 的 `ImmutableList` 或标记 `@Immutable`。而在 Kotlin 2.0.20+ 默认开启 Strong Skipping Mode 后，编译器对不稳定参数会退回用引用相等 `===` 检查，只要对象引用没换也能跳过，但配合不可变集合依然最稳妥（可以靠 `equals` 跳过）。

**Q4（追问细节实战）：`Modifier.padding(16.dp).background(Color.Blue)` 和 `background` 在前有什么区别？`clickable` 放哪更合理？**
> **参考答法**：Compose 的 `Modifier` 是按从左到右、从外向内的顺序逐层包裹生效的。`padding` 在前相当于 CSS 的 `margin`，外圈留 16dp 透明边距，里面才涂蓝底；`background` 在前则先涂满整个外框蓝底，再往里缩进 16dp 蓝色内边距。同理，`clickable` 应当放在 `padding` 前面，这样整个带内边距的视觉区域都能响应点击，避免按钮看起来很大但边缘死活点不动的体验问题。

---

> **上一篇**：[React 状态管理与 Next.js](/08-frontend-mobile/07-react-state-and-nextjs) ｜ **下一篇**：[Compose 状态管理、副作用、LazyColumn 性能与跨端选型](/08-frontend-mobile/10-jetpack-compose-state-and-crossplatform)
