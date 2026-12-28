---
title: Compose 状态提升、副作用、LazyColumn 性能与跨端选型
description: 面向后端/Web 转全栈的移动端收官篇：吃透 remember/rememberSaveable、状态提升 UDF、ViewModel + StateFlow、四大副作用 API、LazyColumn 性能铁律与五种现代跨端方案选型矩阵。
---

# Compose 状态提升、副作用、LazyColumn 性能与跨端选型

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv2 现代校招与工程实战` ｜ **前置建议**：[Jetpack Compose 入门](/08-frontend-mobile/09-jetpack-compose-basics)
> **核心内容**：
> 1. `remember` 和 `rememberSaveable` 在用户旋转屏幕或 App 退后台被系统杀掉时有什么生死差异。
> 2. 怎么用**状态提升（State Hoisting）+ 单向数据流（UDF）** 写出干净可测的 `ViewModel + StateFlow + collectAsStateWithLifecycle` 架构。
> 3. `LaunchedEffect`、`DisposableEffect`、`SideEffect`、`rememberCoroutineScope` 四个副作用 API 到底各自什么时候用。
> 4. 长列表 `LazyColumn` 的三条性能铁律（`key`、`contentType`、`derivedStateOf`），以及**原生 Compose / Flutter / KMP / React Native / 小程序**的真实选型权衡。

## 0. 移动端的“两个残酷现实”

写习惯了 Web 前后端，转做移动端 App 第一周最容易被现实教育两件事：

1. **你的进程随时会被操作系统“处决”**：用户只是接了个电话、刷了两分钟微信，回来时 Android 内存紧张早就默默把你的 App 进程杀掉重建了；甚至用户把手机横过来旋转屏幕，页面默认就会销毁重建一遍！只存在普通内存变量里的表单草稿瞬间归零。
2. **后台耗电会被系统拉黑**：App 退到后台看不见时，如果界面层还在傻傻订阅轮询接口流或开动画，手机发烫掉电，用户转头就卸载。

所以 Compose 的状态管理和副作用体系，本质上就是围绕**生命周期安全**与**省电丝滑**设计出来的。

## 1. 状态管理与单向数据流（UDF）

### 1.1 `mutableStateOf`、`remember` 与 `rememberSaveable`

用 Web 类比秒懂：
- `mutableStateOf(0)`：可被 Compose 自动追踪读写的响应式状态盒子（类似 Vue 3 的 `ref(0)`——底层叫 **Snapshot 快照系统**，读到它的地方自动订阅，不需要像 React 手填依赖数组！）。
- `remember { ... }`：**跨重组保留值**（否则每次函数重跑变量就被重置回 `0` 了！）。但它只存活在内存的 Slot Table 里，**横竖屏旋转或进程重建后会丢失！**
- `rememberSaveable { ... }`：**跨重组 + 跨屏幕旋转 + 跨系统杀进程重建依然保留值**（原理是自动序列化进 Android 的 `Bundle` / **`SavedStateHandle`**［ViewModel 专用的跨进程重建轻量键值对恢复句柄］，适合存搜索框关键词、当前 Tab 下标等轻量状态；**别塞几 MB 大列表**，`Bundle` 有 ~1MB 上限限制！）。

| 存储层级 | 重组时保留 | 屏幕旋转保留 | 后台杀进程重建保留 | 适合存什么 |
| :--- | :---: | :---: | :---: | :--- |
| 普通局部变量 `var x = 0` | ❌ | ❌ | ❌ | 极少使用（临时计算） |
| `remember { mutableStateOf(0) }` | ✅ | ❌ | ❌ | 纯瞬时 UI 状态（下拉菜单展开、动画控制器） |
| `rememberSaveable` | ✅ | ✅ | ✅ | 轻量用户输入、滚动位置、选中 Tab（须可序列化） |
| `ViewModel` + `SavedStateHandle` | ✅ | ✅ | 部分（仅 `SavedStateHandle`） | **页面级业务状态与接口请求（工程主力）** |
| Room / **`DataStore`**（Jetpack 官方协程异步轻量键值对/Proto 本地存储）本地存储 | ✅ | ✅ | ✅ | 登录态、离线缓存、永久配置 |

### 1.2 状态提升（State Hoisting）与单向数据流（UDF）

如果一个 `CounterButton` 自己内部 `remember { mutableStateOf(0) }`，父页面想点“重置”清零它、或者把计数提交给后端，根本摸不着里面！

解法就是跟 React 完全一样的**状态提升（State Hoisting）**：把状态挪到调用方手里，子组件只接收两个参数——**当前状态值（向下流）** 和**修改请求回调（向上冒）**：

```kotlin
// ✅ 无状态（Stateless）纯展示组件：可预览、可单测、可复用！
@Composable
fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    TextField(value = query, onValueChange = onQueryChange, modifier = modifier)
}

// 顶层屏幕对接 ViewModel：遵循 UDF 单向数据流！
@Composable
fun OrderRoute(viewModel: OrderViewModel = viewModel()) {
    // ✅ 关键：用 collectAsStateWithLifecycle，App 退后台自动暂停订阅省电！
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    OrderScreen(
        query = uiState.query,
        onQueryChange = viewModel::onQueryChanged,
    )
}
```

<DiagramSlot
  id="mob-state-01-udf-state-hoisting"
  title="Compose 现代推荐架构：UDF 单向数据流与 ViewModel 状态提升"
  type="架构拓扑图"
  goal="打通“ViewModel 管业务与 StateFlow → 界面层 collectAsStateWithLifecycle 渲染 → 事件回传 ViewModel”的标准闭环"
>

- **整体布局**：上中下三层闭环结构：`Data Layer（Repository / 网络 API / 本地 DB）` ↔ `State Holder（ViewModel + MutableStateFlow）` ↔ `UI Layer（OrderRoute → 无状态 SearchBar / OrderList）`。
- **核心元素与标注**：
  - 向下绿色粗箭头 **State（只读不可变 `StateFlow<OrderUiState>`）**：穿过 **`collectAsStateWithLifecycle()` 闸门**（旁边画个小盾牌标注：“页面退到后台 Stopped 时自动断开收集，省电防泄漏！”）喂给无状态 Composable。
  - 向上蓝色细箭头 **Event（用户动作 `onQueryChange` / `onSubmit`）**：子组件不直接改状态，而是把事件抛回 ViewModel，由 ViewModel 统一修改 `_uiState.update { ... }` 产生新快照。
- **关键流向与高亮**：右侧用小卡片标出对比：`collectAsState()`（后台继续收，容易浪费流量/触发意外弹窗）vs `collectAsStateWithLifecycle()`（官方唯一推荐！）。

</DiagramSlot>

<DiagramSlot
  id="mob-state-02-remember-lifecycle"
  title="状态在不同生命周期事件下的存活边界（普通变量 vs remember vs rememberSaveable vs ViewModel）"
  type="时间轴并发图"
  goal="直观记住旋转屏幕与系统低内存杀进程时，哪一层状态会清空、哪一层能满血复活"
>

- **整体布局**：横轴划分 4 个里程碑节点：`正常渲染` → `事件 A：触发重组` → `事件 B：横竖屏旋转（Activity 重建）` → `事件 C：退后台被 OS 杀进程后恢复`。纵轴四行泳道分别对应四种保存方式。
- **核心元素与标注**：
  - 行 1 普通变量：节点 A 就变红打叉“归零”。
  - 行 2 `remember`：A 绿勾存活，B 和 C 红叉“清空”。
  - 行 3 `ViewModel`（不带 `SavedStateHandle`）：A、B 绿勾存活（横竖屏旋转不断请求！），C 红叉“丢失”。
  - 行 4 `rememberSaveable` / `SavedStateHandle`：A、B、C 全部绿勾存活（底部注脚：“仅存轻量 Key/ID，重型列表仍需重新查本地 DB/网络！”）。
- **关键流向与高亮**：用不同颜色竖虚线把“重组”“配置变更”“进程死亡”三个移动端高频概念一眼区分开。

</DiagramSlot>

## 2. 副作用 API 辨析：别再乱写协程和监听器！

上一篇说过，不能在 `@Composable` 函数体直接发请求、开协程或注册广播监听器。Compose 提供了四个精确分工的“受控安全出口”：

<DiagramSlot
  id="mob-state-03-side-effects-matrix"
  title="Jetpack Compose 四大副作用 API 触发时机与场景对照"
  type="决策流程图"
  goal="根据“要不要开协程、要不要清理资源、在回调里还是组合期间触发”一秒选对 API"
>

- **整体布局**：从左上角起点 `需要执行副作用` 出发，分出 3 个清晰判断问题，落向 4 张彩色结果卡片。
- **核心元素与标注**：
  - 分支 ① **是否在用户点击等事件回调里启动协程？** → 是 → **`rememberCoroutineScope()`**（如点按钮弹 Snackbar 或平滑滚动列表；离开界面自动取消）。
  - 分支 ② **是否需要在进入界面/Key 变化时自动跑挂起函数（suspend）？** → 是 → **`LaunchedEffect(key)`**（类比 React `useEffect`！`key` 变更自动取消旧协程并重启新协程，离开界面自动取消）。
  - 分支 ③ **是否是非协程的外部资源（广播/回调监听器）需要手动反注册？** → 是 → **`DisposableEffect(key) { onDispose { ... } }`**（成对绑定与清理，防止内存泄漏）。
  - 分支 ④ **仅需在每次成功重组后把状态单向同步给非 Compose 对象（如老 SDK/分析日志）？** → 是 → **`SideEffect`**（非挂起，失败/取消的重组不会执行！）。
- **关键流向与高亮**：为每个卡片标上对应 React 印象锚点（如 `LaunchedEffect ≈ useEffect(async)`、`DisposableEffect ≈ useEffect return cleanup`），加速 Web 开发者记忆。

</DiagramSlot>

```kotlin
@Composable
fun UserDetailScreen(userId: String, onTimeout: () -> Unit) {
    // 1. 协程副作用：userId 一变，旧请求协程自动 cancel 并重新拉取！
    LaunchedEffect(userId) {
        viewModel.loadUser(userId)
    }

    // 2. 防过时回调坑：rememberUpdatedState 类似 React 的 latestRef.current
    val currentOnTimeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(Unit) {
        delay(3000)
        currentOnTimeout() // 3 秒后调用的是最新的回调，不会抓到旧快照！
    }

    // 3. 绑定与解绑非协程资源
    DisposableEffect(Unit) {
        val listener = registerNetworkCallback()
        onDispose { unregisterNetworkCallback(listener) }
    }
}
```

## 3. `LazyColumn` 长列表性能铁律

移动端信息流（抖音、小红书、订单历史）动辄成百上千条。直接用普通 `Column` 会一次性实例化全部 1,000 个卡片直接卡爆内存；必须用 **`LazyColumn`**（只渲染屏幕上看得见的十几项，类似前端虚拟滚动列表）。

三条面试必考 + 线上必写的性能铁律：

1. **必须传稳定唯一的 `key = { it.id }`**：防止头部插一条新消息后，整列表卡片错位重组、动画和滚动位置全乱套（跟 Vue/React `key` 铁律一模一样！）。
2. **多类型卡片务必传 `contentType = { it.type }`**：信息流里混排“图文卡 / 视频卡 / 广告卡”时，声明 `contentType` 让 Compose 在滑动复用池里只把“广告槽位”复用给下一个“广告”，避免销毁重建不同结构的子树。
3. **高频滚动判定必用 `derivedStateOf`**：假设页面有个“回到顶部”悬浮按钮，只要 `listState.firstVisibleItemIndex > 0` 就显示。如果你直接读这个属性，用户每滚 1 像素（每秒 60~120 次！）都会触发整个父页面疯狂重组！包一层 **`derivedStateOf`**，它就像 Vue 的 **`computed` 计算属性**——只有布尔结果真的从 `false` 翻转成 `true` 的那一瞬间才通知界面刷新！

<DiagramSlot
  id="mob-state-04-lazycolumn-derived"
  title="derivedStateOf 如何把每秒 120 次滚动状态变化拦截成仅 1 次布尔翻转重组"
  type="左右对比图"
  goal="一秒看懂高频变化数据源（滚动位置/输入长度）为什么必须配合 derivedStateOf 防重组风暴"
>

- **整体布局**：上下对比两条数据流管道。横轴记录用户往下快速滑动的 5 个时刻（`firstVisibleItemIndex` 从 `0 → 1 → 2 → 3 → 4`）。
- **核心元素与标注**：
  - 上轨（❌ 直接读取）：`val showBtn = listState.firstVisibleItemIndex > 0` → 红色脉冲箭头连续触发 **5 次重组**（哪怕按钮其实一直处于“显示”状态！）。
  - 下轨（✅ 包裹 `derivedStateOf`）：中间多出一个蓝色“变化滤波器闸门” `derivedStateOf { firstVisibleItemIndex > 0 }`。输出值为 `false → true → true → true → true`，只有第 1→2 帧发生状态翻转时放出 **1 个绿色脉冲重组**，后续 2/3/4 帧全部拦截静音！
- **关键流向与高亮**：底部顺手注脚一条反向避坑：“别滥用 `derivedStateOf`！当两个输入变化频率本身和输出一样快（如 `firstName + lastName`）时，直接拼字符串更省开销。”

</DiagramSlot>

```kotlin
val listState = rememberLazyListState()
// ✅ 仅在 > 0 的真假翻转瞬间触发重组，拒绝每秒 120 次无效刷新！
val showBackToTop by remember {
    derivedStateOf { listState.firstVisibleItemIndex > 0 }
}

LazyColumn(state = listState) {
    items(
        items = orders,
        key = { it.id },                 // 铁律 1：稳定唯一 ID
        contentType = { it.cardType },   // 铁律 2：异构卡片按类型高效复用
    ) { order ->
        OrderCard(order)
    }
}
```

## 4. 选型权衡：现代移动端与跨端开发大局对比表

全栈面试官经常在最后抛出一道大局题：“**如果公司现在要从零做一个移动端 App，你们选原生 Compose、Flutter、KMP、React Native 还是小程序？**”

没有银弹，关键看**性能要求、团队基因与分发渠道**：

| 方案 | 渲染与技术栈 | 核心优势 | 明显短板 | 最适合谁 |
| :--- | :--- | :--- | :--- | :--- |
| **原生 Kotlin（Compose）+ Swift（SwiftUI）** | 各自平台原生引擎 | 性能/电量/系统新特性（推送/桌面组件/相机/蓝牙）拉满，无桥接损耗 | Android 与 iOS **写两套 UI 与团队**，研发成本最高 | 大型核心 App（微信、支付宝、抖音底层、重硬件/音视频体验产品） |
| **Flutter** | Dart + 自绘引擎 Impeller（Skia 演进） | 双端像素级 100% 一致、高帧率动画极稳、生态成熟 | 包体积略大、需要学 Dart 语言、深度调用系统特性仍需写原生通道 | 追求极致跨端 UI 一致与流畅度的中大型 App、创业团队主力选择 |
| **KMP / Compose Multiplatform** | Kotlin（共享业务逻辑 + 可选共享 Compose UI） | **不绑定自绘壳子**，业务层无缝复用到 Android/iOS/Desktop/Server，渐进接入风险极低 | iOS 生态与第三方 UI 库仍在快速发展成熟期 | **强烈推荐给已有 Kotlin/Android 基因**或想共享核心网络/缓存/状态逻辑的团队 |
| **React Native（新架构 `Fabric/JSI`：用 C++ 同步直接互调替代老版本异步 JSON 桥接的新渲染与通信架构）** | JS/TS + 映射到原生控件 | **Web 前端团队零门槛转移动**，可热更新迭代快（合规前提下） | 复杂长列表与重动画调优上限略逊 Flutter/原生，原生依赖升级偶尔踩坑 | **React 全栈团队**、业务表单驱动型电商/工具 App |
| **小程序（微信/支付宝等）** | 类 Web 双线程架构 | **免下载安装、自带超级 App 流量与支付闭环**，开发极快 | 强受制于平台规则/包体积上限/后台能力受限 | 线下点餐、轻量服务工具、获客验证 MVP（冷启动成本最低！） |

**架构视角一句话选型心法**：
- 只是想最快验证业务、背靠国内社交获客？**先做小程序**！
- 团队清一色写 React/Next.js 且偏重业务页面？**React Native（配 Expo）** 效率最高！
- 重交互、要求 iOS/Android 体验高度统一且人手有限？**Flutter**！
- 对原生体验有极致执念或已有 Kotlin 强团队？**原生 Compose/SwiftUI + 渐进引入 KMP 共享核心业务逻辑**！

## 5. 常见追问

**Q1（校招入门）：`remember` 和 `rememberSaveable` 有什么区别？为什么推荐用 `ViewModel + StateFlow` 管理页面状态？**
> **参考答法**：`remember` 只在内存 Slot Table 里跨重组保留状态，一旦屏幕旋转导致 Activity 重建或后台进程被系统杀掉就会丢失；`rememberSaveable` 会把可序列化轻量数据写入 `Bundle` 跨旋转和进程重建保留，但受限于 `Bundle` 大小不能塞大列表。生产项目里一般把业务状态收口进 `ViewModel`，用 `StateFlow` 实现 UDF 单向数据流（界面不可直接改状态，只能抛事件），一方面在配置变更旋转屏幕时不会中断网络请求，另一方面界面层用 `collectAsStateWithLifecycle()` 收集，App 退后台自动暂停订阅节省电量与流量。

**Q2（追问副作用API）：`LaunchedEffect`、`DisposableEffect`、`SideEffect` 和 `rememberCoroutineScope` 怎么选？**
> **参考答法**：看触发时机和资源类型：在进入组合或依赖 `key` 变化时跑协程（如拉详情接口），用 `LaunchedEffect(key)`，`key` 变更或离场会自动取消旧协程；如果是点击按钮等事件回调里要手动启动协程（如弹 Snackbar），用 `rememberCoroutineScope()`；需要注册/反注册非协程监听器的资源，用 `DisposableEffect(key)` 在 `onDispose` 里成对清理；只需要在每次**成功**重组后把 Compose 状态同步给外部非 Compose 对象，用 `SideEffect`。

**Q3（追问列表性能）：`LazyColumn` 滑起来掉帧怎么排查和优化？**
> **参考答法**：先检查三件高频铁律：一是有没有传稳定唯一的 `key = { it.id }` 避免增删时错误重组与错位；二是异构多卡片流有没有传 `contentType` 让复用池按卡片类型精准复用；三是如果顶部有悬浮按钮或标题联动了 `listState.firstVisibleItemIndex`，必须套一层 `derivedStateOf` 把高频数值变化折叠成低频布尔翻转，否则每滚 1 像素都触发整页重组。另外还要排查列表项里是否误传了不稳定对象、没开启 Release 模式（Debug 包自带大量检查开销，真机测帧率必须用 Release / **`Baseline Profile`**［基准配置文件：预置关键首屏热点代码路径，让 App 安装时提前 AOT 编译消除首次滑动卡顿］！）。

**Q4（大局选型题）：你们如果要新起一个面向国内外用户的 App，原生 Compose、Flutter、KMP 和 React Native 怎么选？**
> **参考答法**：不能脱离团队栈和业务形态空谈最优。如果以重交互和双端 UI 像素一致为先、且移动端人手紧张，Flutter 是非常成熟的性价比之选；如果团队主打 React/TypeScript 全栈、业务逻辑迭代频繁，React Native（Expo + 新架构）复人效极高；如果涉及强系统底层特性（推送保活、复杂蓝牙/音视频/小组件），就必须原生 Compose + SwiftUI 双端开发，此时非常值得用 **KMP** 把网络、序列化、加解密和状态机逻辑抽成共享层，减少双端 Bug 漂移。

---

> **上一篇**：[Jetpack Compose 入门](/08-frontend-mobile/09-jetpack-compose-basics) ｜ **板块回顾**：至此「板块 08：现代前端与移动端」全部 7 篇完结！接下来建议回看 [BFF 与 GraphQL](/06-rpc-distributed/10-bff-and-graphql) 或 [现代 Web 安全与鉴权](/01-cs-fundamentals/10-web-security-and-crypto)，把前后端全链路彻底串成一张网。
