---
title: SwiftUI vs Jetpack Compose 极速对照入门（全栈移动端拼图）
description: 面向已熟悉 Jetpack Compose 或 React 的全栈工程师：一张概念映射表 + 完整对照代码，20 分钟快速看懂 iOS 现代声明式 UI SwiftUI 的状态、布局与生命周期。
---

# SwiftUI vs Jetpack Compose 极速对照入门（全栈移动端拼图）

> **阅读梯度**：`Lv1 校招夯基` ｜ **前置建议**：建议先读 [Jetpack Compose 声明式 UI 与重组](/08-frontend-mobile/09-jetpack-compose-basics) 与 [Compose 状态与跨端选型](/08-frontend-mobile/10-jetpack-compose-state-and-crossplatform)
> **核心内容**：
> 1. 为什么 **React / Vue 3 / Jetpack Compose / SwiftUI** 底层全都是同一个公式：**`UI = f(State)`**；
> 2. 从 Compose（Kotlin）切换到 SwiftUI（Swift）时，**布局容器、状态装饰器、列表与副作用**的一一对应关系；
> 3. 一段完整的计数器 + 列表页双端对照代码，帮你迅速建立现代 iOS 开发直觉。

## 0. 学会一个声明式 UI，另一个只需半小时映射

如果你以前做过 Android（XML）或老 iOS（UIKit Storyboard），换平台几乎要从头学；但现代全栈时代，**Android（Jetpack Compose）和 iOS（SwiftUI）已经长得像双胞胎了**。它们的思想都源自同一个核心等式：你不再手动去 `findViewById` 改文字、改颜色，而是**只改状态数据，让框架自动算出最小差异并刷新界面**。

<DiagramSlot
  id="fe-mob-01-swiftui-vs-compose-map"
  title="声明式 UI 双雄对照地图：Jetpack Compose (Kotlin) ↔ SwiftUI (Swift)"
  type="左右对比映射图"
  goal="用已知的 Compose/React 心智，30 秒完成 SwiftUI 核心 API 一对一迁移"
>
- **整体布局**：左右双栏对称卡片（左：Jetpack Compose / Kotlin，右：SwiftUI / Swift），中间用双向虚线箭头一一配对。
- **核心元素与标注**：依次映射 6 组高频概念——`Column / Row / Box` ↔ `VStack / HStack / ZStack`、`remember { mutableStateOf() }` ↔ `@State`、`ViewModel + StateFlow` ↔ `ObservableObject / @Observable`、`Modifier.padding().background()` ↔ `.padding().background()`、`LazyColumn` ↔ `List / LazyVStack`、`LaunchedEffect` ↔ `.task { }`。
- **关键流向与高亮**：底部强调一个容易写错的细节差异：SwiftUI 修饰符顺序（`.padding().background()` vs `.background().padding()`）和 Compose 一样**严格从外到内/链式生效，顺序颠倒视觉完全不同**。
</DiagramSlot>

## 1. 核心代码 1:1 对照：同一个“待办计数器”页面

先记住这张核心原语 1:1 速查表（正文对照）：

| 维度 | Jetpack Compose（Kotlin） | SwiftUI（Swift） |
| :--- | :--- | :--- |
| 布局容器（纵/横/叠） | `Column` / `Row` / `Box` | `VStack` / `HStack` / `ZStack` |
| 局部视图状态 | `remember { mutableStateOf() }` | `@State` |
| 页面共享/跨层状态 | `ViewModel` + `StateFlow` | `@Observable` / `ObservableObject` |
| 修饰符链 | `Modifier.padding().background()` | `.padding().background()` |
| 懒加载长列表 | `LazyColumn` | `List` / `LazyVStack` |
| 生命周期异步副作用 | `LaunchedEffect` | `.task { }` |

### Jetpack Compose（Kotlin）
```kotlin
@Composable
fun TodoCounterScreen() {
    var count by remember { mutableStateOf(0) }
    var items by remember { mutableStateOf(listOf("学习 Compose", "看懂 SwiftUI")) }

    Column(modifier = Modifier.padding(16.dp)) {
        Text(text = "已完成：$count", fontSize = 20.sp)
        Spacer(modifier = Modifier.height(12.dp))
        Button(onClick = {
            count++
            items = items + "新任务 #$count"
        }) {
            Text("添加任务")
        }
        LazyColumn(modifier = Modifier.padding(top = 12.dp)) {
            items(items) { item ->
                Text(text = "• $item", modifier = Modifier.padding(vertical = 4.dp))
            }
        }
    }
}
```

### SwiftUI（Swift）
```swift
import SwiftUI

struct TodoCounterScreen: View {
    @State private var count = 0
    @State private var items = ["学习 Compose", "看懂 SwiftUI"]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) { // .leading：逻辑左对齐（阿拉伯语等 RTL 语言下自动切为右对齐）
            Text("已完成：\(count)")
                .font(.title2)
            Button("添加任务") {
                count += 1
                items.append("新任务 #\(count)")
            }
            .buttonStyle(.borderedProminent)

            List(items, id: \.self) { item in // KeyPath id: \.self 表示用字符串元素自身值作为列表唯一 key
                Text("• \(item)")
            }
        }
        .padding(16)
    }
}
```

## 2. 底层刷新差异：SwiftUI 的 `body` vs Compose 的重组

<DiagramSlot
  id="fe-mob-02-declarative-recomposition"
  title="状态变化驱动局部刷新：单一数据流（UDF）在双端的一致运转"
  type="状态流转图"
  goal="看懂点击事件 → 更新状态 → 触发视图重算/Diff → 仅更新变化像素的统一闭环"
>
- **整体布局**：一条环形单向数据流（Unidirectional Data Flow）：用户点击 → 触发 Action 回调 → 更新不可变状态（`@State` / `StateFlow`） → 驱动视图树重算（SwiftUI 重求值 `body` / Compose 跳过未变参数函数重组） → 渲染引擎只提交发生变化的节点。
- **核心元素与标注**：右侧标注双方共同的性能红线——**列表必须提供稳定唯一 `id`/`key`**（否则增删元素会触发全量重建动画错乱）；**不要在 `body` 或 `@Composable` 主体里直接发网络请求**（须放进 `.task {}` 或 `LaunchedEffect`）。
- **关键流向与高亮**：绿色标注“数据向下流动，事件向上传递”。
</DiagramSlot>

## 3. 校招级快速避坑与跨端选型总结

1. **SwiftUI 的值类型优势与坑**：`View` 在 SwiftUI 里是轻量的 `struct`（值类型），频繁创建销毁几乎无 GC 压力；但注意 `@State` 必须标记为 `private`，它真正的存储由 SwiftUI 运行时托管在堆上。
2. **修饰符顺序陷阱**：`.padding(16).background(.blue)` 是“先留白再填蓝（蓝色框变大）”；`.background(.blue).padding(16)` 是“先填蓝再往外推（文字紧贴蓝边）”。
3. **跨端 vs 原生一句话选型**：重系统硬件/极致动画/大厂主 App 用 **Compose + SwiftUI 原生双端**；追求一套代码快速上线 iOS+Android 的业务型 App，优先评估 **Flutter**、**React Native** 或 **Kotlin Multiplatform (KMP)**（共享业务逻辑层，UI 各用原生 Compose/SwiftUI）。

## 4. 进阶状态与导航速查：`@Binding`、`@Observable` 与 `NavigationStack`

```swift
// 1. @Binding：把父视图的状态“双向引用”传给子控件（类似 Compose 传 value + onValueChange）
struct VolumeSlider: View {
    @Binding var level: Double
    // $level 美元符号写法表示从 @State/@Binding 取出双向绑定投影（Binding<Double>）而非只读数值
    var body: some View { Slider(value: $level, in: 0...100) }
}

// 2. @Observable（iOS 17+，等价于 Compose ViewModel + StateFlow）
@Observable
final class ProfileStore {
    var nickname = "Guest"
}

// 3. NavigationStack：类型安全栈式导航（对应 Compose Navigation）
struct AppRootView: View {
    @State private var path = NavigationPath()
    var body: some View {
        NavigationStack(path: $path) {
            Button("查看详情") { path.append("item-42") }
                .navigationDestination(for: String.self) { id in
                    Text("详情页：\(id)")
                }
        }
    }
}
```

## 5. 常见追问

- **第 1 问（校招）**：SwiftUI 里的 `View` 是 `struct`（值类型）而不是 `class`，那每次重求值 `body` 状态不会丢吗？
  - *答法脉络*：`struct` 描述的只是轻量 UI 快照，会被 SwiftUI 频繁创建和销毁；真正的状态值由 **`@State` / `@Observable` 交给 SwiftUI 运行时托管在外部存储中**，框架按视图身份（Identity）把旧状态重新绑定回新 `struct`。
- **第 2 问（全栈对照）**：SwiftUI 的 `.padding().background()` 和 Compose 的 `Modifier.padding().background()` 有什么坑？
  - *答法脉络*：两者的链式修饰符都是**包裹式顺序生效**——先 `padding` 再 `background` 会让背景色把留白也填满；先 `background` 再 `padding` 则背景只包住文字、外圈是透明留白。
- **第 3 问（跨端选型）**：一个小团队要同时做 iOS 和 Android，选 SwiftUI+Compose 原生双端还是 Flutter/RN/KMP？
  - *答法脉络*：只有重度依赖原生性能、系统级小组件/锁屏生态或预算充足的大厂主 App 才上原生双端；普通业务型 SaaS/内容产品更适合 Flutter/RN 一套 UI 通吃，或用 **KMP** 共享网络/缓存/业务逻辑、UI 各自用原生 Compose 和 SwiftUI。
