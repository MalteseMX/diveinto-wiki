---
title: JVM 垃圾回收从零推演到 ZGC：分代假说、三色标记、G1 与分代 ZGC 日志实解
description: 从零推演 GC Roots 可达性分析、三大回收算法、卡表写屏障、三色标记与 SATB，深入解剖 G1GC 与 JDK 25 分代 ZGC 染色指针，附本机 -Xlog:gc 真实日志逐行拆解。
---

# JVM 垃圾回收从零推演到 ZGC：分代假说、三色标记、G1 与分代 ZGC 日志实解

> **阅读梯度**：`Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读完 [JVM 运行时内存与对象布局](/02-backend/java/07-jvm-memory-and-object-layout)
> **核心内容**：
> - 怎么判定一个对象“彻底死了”？为什么引用计数会被循环引用坑死，而 GC Roots 可达性分析稳如老狗？
> - 从最笨的标记-清除，一路进化出分代假说、复制算法、跨代卡表（Card Table）与写屏障，以及为什么 GC 必须存在“暂停世界（STW）”？
> - 并发回收最恐怖的灵魂拷问：**三色标记为什么会把活对象误删**？CMS 增量更新和 G1 SATB 各自破坏了哪一条条件？
> - **G1GC** 与 **JDK 25 默认分代 ZGC** 到底怎么工作？亲手跑一遍 `GcAllocationAndPromotionLab`，逐行看懂真实的 **`-Xlog:gc`** 日志（甚至亲眼抓拍 `512KB` 数组因为 16B 对象头意外触发 Humongous 大对象的生产彩蛋，以及 ZGC **19 微秒** STW 停顿！）。

## 0. 如果没有自动垃圾回收，在线系统会怎么死？

写 C/C++ 的工程师都知道，每次 `malloc` 申请一块内存，用完必须亲手 `free` 还回去。只要你的业务稍微复杂一点（比如有 20 个并发线程、8 条异常返回分支），你就会在两种噩梦里二选一：
- **忘了 `free`（内存泄漏）**：服务每处理一个 HTTP 请求就漏掉 1KB，运行 3 天后 32GB 内存彻底吃光，凌晨三点被报警电话叫醒重启。
- **提前 `free` 了别人还在用的指针（悬空指针 / Double Free）**：内存被回收重新分给了另一个用户，结果 A 用户的购物车里赫然显示出 B 用户的收货地址，甚至直接段错误崩溃！

于是 JVM 干脆雇了一个全自动的“保洁团队”——**GC（Garbage Collector，垃圾收集器）**。你只管安心 `new`，不用管 `delete`；但天下没有免费的午餐：**当保洁阿姨提着拖把冲进客厅大扫除时，如果所有程序员还在满屋子乱扔新东西、疯狂搬家具（改引用指针），要么垃圾漏扫，要么把你刚写好的活对象当垃圾给扫出门了！**

所以整个 JVM GC 五十年的进化史，说白了就是围绕一个终极矛盾展开：**怎么在“吞吐量高（干活时间多）”“内存不碎”“停顿极短（不让用户感到卡顿）”这三者之间做到极致平衡？**

## 1. 第一步：先回答“谁才是垃圾？”

### 1.1 直觉方案：引用计数法，以及它的死穴

最笨的直觉方案叫**引用计数（Reference Counting）**：给每个对象配一个计数器，多一个变量指向它就 `+1`，少一个就 `-1`；归零的瞬间立刻回收。

它简单高效（Python 和早年 Objective-C/Swift 都用过它，详见后续 Python 板块的《CPython 对象模型、引用计数与分代 GC》），但有一个天然致命伤：**循环引用！** 假如有两个对象 `A` 和 `B`，`A.next = B`，`B.next = A`，然后外面所有业务变量都把它们丢掉了。此刻没有任何代码能访问到 `A` 或 `B`，但它们的计数器**永远卡在 `1`**，纯引用计数这辈子也回收不掉它们！

### 1.2 JVM 的答案：可达性分析（Reachability Analysis）

JVM 果断换了思路——从一组 **“绝对不可能死”的根对象（GC Roots）** 出发，像拎起一串葡萄一样顺着引用链往下摸：凡是能摸到的都是**存活对象**；凡是和根彻底断链、孤悬在内存海里的“孤岛”（就算它们内部彼此手拉手循环引用），**全都是垃圾！**

<DiagramSlot
  id="java-gc-01-reachability"
  title="谁是垃圾？引用计数栽在「循环引用孤岛」，可达性分析（GC Roots）一网打尽"
  type="左右对比对象引用图"
  goal="让零基础读者 5 秒看懂 GC Roots 的核心直觉，记住四大典型 GC Root 来源"
>

- **整体布局**：左栏画引用计数困局；右栏画 JVM 可达性分析图（顶部一排深蓝 `GC Roots`，向下垂出引用链）。
- **核心元素与标注**：
  - 左栏：外部变量已断开，但 `对象 A (ref=1)` 与 `对象 B (ref=1)` 互相画双向箭头，标红字「计数器永远为 1，内存泄漏！」。
  - 右栏顶部 `GC Roots` 方框列出 4 大常见根源：
    - ① **虚拟机栈帧中的局部变量**（当前正在跑的方法里的 `this`、参数、临时变量）；
    - ② **方法区/元空间中类的静态字段（`static`）引用**；
    - ③ **方法区常量池引用**（如字符串常量引用）；
    - ④ **本地方法栈（JNI）引用**及**活跃线程对象、`synchronized` 持有的锁对象**。
  - 右栏中部：连着 `GC Roots` 的绿色节点标「存活」；右下角孤零零互相指着的 `C ↔ D`（没有根连着）涂灰并画垃圾桶标志「不可达 → 回收！」。
- **关键流向与高亮**：旁注小提示「对象里若有古老的 `finalize()` 已于 JDK 9 废弃并计划移除，现代生产绝不要依赖它救活对象！」。

</DiagramSlot>

顺带认识一下 Java 里的**四种引用强度**（按“多容易被 GC 清理”从强到弱）：
- **强引用**（普通 `Object o = new Object()`）：宁可 OOM 死掉也不回收。
- **软引用（`SoftReference`）**：内存还够就不动，快要 OOM 前才清理（适合做老式内存图片缓存，现代更推荐 Caffeine）。
- **弱引用（`WeakReference`）**：**不管内存够不够，只要发生 GC 必回收**（典型应用：`ThreadLocalMap` 的 Entry Key——注意这正是 `ThreadLocal` 若不 `remove()` 会泄漏 Value 的根因！）。
- **虚引用（`PhantomReference`）**：`get()` 永远返回 `null`，唯一作用是对象被回收时往 `ReferenceQueue` 发个通知（例如 Netty/NIO **`Cleaner`**，即 JDK 9+ 基于虚引用在堆外对象被回收时自动触发释放原生内存的清理器机制）。

## 2. 第二步：怎么收垃圾才既快又不碎？分代假说与跨代困局

知道谁是垃圾后，怎么把它们从堆内存里清掉？工业界演化出三种基础算法，每一种都有清晰得失：

1. **标记-清除（Mark-Sweep）**：打标记，直接把死对象原地清空。**快，但会留下满地“瑞士奶酪”式的内存碎片**，下次来个大数组明明总空闲够，却找不到连续空间。
2. **标记-复制（Mark-Copy）**：把内存一分为二，每次只用一半；回收时把活对象**整整齐齐搬到另一半**，原那半直接一键清空！**零碎片、极快（只搬活的，不碰死的）**，代价是**浪费一半内存**。
3. **标记-整理（Mark-Compact）**：不浪费一半内存，但要把活对象全部往内存一端挤过去、并更新所有引用指针。**零碎片、省空间，但搬迁耗时相对长**。

### 2.1 弱分代假说：为什么 98% 的对象活不过一毫秒？

工程师统计了无数真实业务系统，发现了一个惊人的物理规律——**分代假说（Generational Hypothesis）**：
- **弱分代假说**：**绝大多数对象都是“朝生夕死”的**（比如一次 HTTP 请求里反序列化的 JSON、拼 SQL 的 `String`、循环里的临时 DTO，几毫秒后就变垃圾）。
- **强分代假说**：熬过越多次回收的老江湖，往往越难死掉（比如 Spring 单例 Bean、全局配置缓存、线程池）。

既然如此，**对“刚出生区”和“养老区”搞一套一刀切的算法简直太蠢了！** 把堆拆成两代，各取所长：
- **年轻代（Young Generation）**：98% 都会死，只剩 2% 活的 → 用**标记-复制**简直爽翻！而且根本不用 1:1 浪费一半内存，HotSpot 把它切成 **`Eden : Survivor0 (From) : Survivor1 (To) = 8 : 1 : 1`**（实际可用 `90%`！）：新对象进 `Eden`，Minor GC 时把活着的复制进空着的 `S1`，`Eden` 和 `S0` 一键全清；每熬过一次 GC，对象头 `Mark Word` 里的 **4 bit 年龄计数器 `+1`**，熬到阈值（默认最大 **`15`**，或遇到 Survivor 放不下/动态年龄判定——同年龄对象大小总和超过 Survivor 一半时提前晋升）就**晋升（Promote）到老年代**！
- **老年代（Old Generation）**：大家都很长寿，复制太亏了 → 用**标记-清除**或**标记-整理**！

<DiagramSlot
  id="java-gc-02-generational-algorithms"
  title="三大回收算法对比 + 经典分代堆（Eden:S0:S1 = 8:1:1）晋升路径"
  type="分栏算法与布局对比图"
  goal="一眼看清为什么年轻代用复制算法、老年代用标记-整理/清除，以及 8:1:1 如何只浪费 10% 空间"
>

- **整体布局**：上半部分横向三格画「标记-清除（标出满地空洞碎片）」「标记-复制（双半区整洁搬运，红字标浪费 50%）」「标记-整理（向左侧紧凑挤压，零碎片）」；下半部分画一条分代堆长条：`Young [Eden 80% | S0 10% | S1 10%]` + `Old Generation`。
- **核心元素与标注**：
  - `Eden`：大块浅绿区，标「绝大多数新对象诞生于此（经 TLAB 极速分配）」。
  - `S0 (From)` / `S1 (To)`：永远有一块保持**空闲**，Minor GC 时将 `Eden + S0` 存活对象复制到 `S1`，然后角色互换。
  - **晋升箭头（Young → Old）**：画出 3 条晋升通道——① `age >= 15`（或 `-XX:MaxTenuringThreshold`）；② 动态年龄判定（Survivor 中年龄 `1..k` 累计超过 50%）；③ 超大对象直接进老年代 / 分配担保。
- **关键流向与高亮**：右下角标出「G1/分代 ZGC 虽不再物理连续划分 Eden/Old，但依然沿用这一分代思想！」。

</DiagramSlot>

### 2.2 隐藏杀招：跨代引用怎么解？（卡表 Card Table + 写屏障）

现在你想一个超级聪明的问题：**既然 Minor GC 号称“只扫年轻代就能极速结束”，万一老年代里某个 Spring Bean 的 `HashMap` 引用着年轻代里的一个对象呢？** 要是扫一遍整个 `20GB` 老年代去查这种引用，那“只扫年轻代”岂不是成了笑话？

工程师的解决方案叫 **记忆集（Remembered Set, RSet）**，它的经典落地实现是 **卡表（Card Table）**：
- 把整个老年代切成一小格一小格的 **`512 字节` 卡片（Card）**（对应你待会会在 G1 日志里亲眼看到的 `CardTable entry size: 512`！）；
- 用一个字节数组 `byte[] cardTable` 当索引账本：**只要老年代某张 512B 卡片里的对象被修改，指向了一个年轻代对象，JVM 就通过一段叫「写屏障（Write Barrier，类似引用赋值前后的 AOP 切面）」的小指令，顺手把这张卡标成 `DIRTY`（HotSpot 底层实际用 **`0x00`** 表示脏卡、用 **`0xff`** 表示干净以省一条判等指令；下方示意图里的 `CLEAN (0xff)` / `DIRTY (0x00)` 即按此真实编码）！**
- 下次 Minor GC 时，**再也不用扫描整个老年代，只需要顺着卡表里极少数标脏的 512B 卡片去扫就行了！**

<DiagramSlot
  id="java-gc-03-remembered-set"
  title="跨代引用破局：卡表（Card Table）+ 写屏障如何避免扫描整个老年代？"
  type="指针映射与拦截流程图"
  goal="讲透老年代指向年轻代时，512B 卡片 + 写屏障标记脏卡到底省掉了什么灾难性扫描"
>

- **整体布局**：左侧画老年代（横切成 8 个 `512B` 小格），中间画一行对应的 `Card Table` 字节数组（`byte[0..7]`），右侧画年轻代（Eden/Survivor）。
- **核心元素与标注**：
  - 老年代第 `3` 格内有一个老对象执行 `oldObj.field = youngObj`（绿色虚线箭头穿过分界线指向年轻代）。
  - 赋值语句旁画一个橙色小闸门图标「**Post-Write Barrier（写后屏障）**」：自动执行 `cardTable[addr >> 9] = DIRTY`！
  - `Card Table` 的第 `3` 格立刻亮红标 **`DIRTY`**，其余 7 格全灰标 `CLEAN`。
- **关键流向与高亮**：底部标出 Minor GC 视角——「只扫描红格 `DIRTY` 对应的 512B 区域加入 GC Roots，跳过 99% 干净的老年代！代价是每次写引用多几条 CPU 指令 + 潜在的伪共享（False Sharing，JVM 通过先查是否已脏再写入避免高频写同一缓存行）」。

</DiagramSlot>

### 2.3 为什么必须有 STW 和安全点（Safepoint）？

即使再牛逼的 GC，在开始/结束扫描栈上局部变量（GC Roots）的瞬间，也必须让业务线程暂停一刹那，这就叫 **STW（Stop-The-World）**。而且业务线程不能随时在半条指令中间被粗暴掐断，必须走到预先埋好的 **安全点（Safepoint）**（如方法调用结束、循环跳转末尾、异常跳转处）才能安心停下来等 GC。
- *真实线上隐患*：如果某个线程在跑一个**超长无安全点的 counted `for (int i = 0; i < 1_000_000_000; i++)` 循环**（HotSpot 默认对可数 `int` 循环末尾不插安全点！），整个集群几百个线程都停在安全点干等它一个，会导致 **TTSP（Time To Safe Point）暴涨到几百毫秒甚至几秒**！排查手段就是加 `-Xlog:safepoint` 查看耗时。

## 3. 并发回收的灵魂拷问：三色标记为什么会把活对象误删？

为了把 STW 压到极短，现代收集器（CMS、G1、ZGC）都选择让 **GC 标记线程** 和 **业务线程（Mutator）** 同时并发干活！

把 GC 扫描过程想象成给所有对象涂三种颜色（**三色标记法 Tri-color Marking**）：
- **白色**：还没被扫到（扫描彻底结束后还是白的，就判定为垃圾回收！）。
- **灰色**：自己已经被扫到了，但**自己引用的子节点还没扫完**（待办工作队列）。
- **黑色**：自己和自己所有直接子节点**都已经扫完了**（安全区，不会再回头重扫）。

**惊天漏洞来了！** 并发跑着跑着，业务线程突然在半路干了两件很正常的代码操作：
1. **插入一条新引用**：让一个已经扫完变**黑**的对象 `A`，新指向一个还没扫到的**白**对象 `C`（`A.c = C`）。
2. **断开一条旧引用**：把原本唯一指着 `C` 的**灰**对象 `B` 的引用给断掉了（`B.c = null`）。

GC 线程已经不回头扫**黑**的 `A` 了，扫**灰**的 `B` 又发现它已经不再指着 `C` 了。于是扫描结束时，明明被 `A` 活生生引用着的 **`C` 依然是白色——直接被 GC 当垃圾误删！** 这就是著名的 **“对象消失（漏标）”危机**。

<DiagramSlot
  id="java-gc-04-tricolor-and-satb"
  title="三色标记并发误删危机：漏标的两个充要条件，以及增量更新 vs SATB 如何各断一臂"
  type="三步并发状态演变图"
  goal="让读者亲眼看见黑对象指白对象 + 灰对象断白对象为何丢活对象，秒懂 CMS 与 G1 写屏障核心区别"
>

- **整体布局**：上半部横向画 3 步“翻车演练”（`初始状态` → `并发改指针` → `误删惨剧`）；下半部左右两栏画两大解法（`Incremental Update` vs `SATB`）。
- **核心元素与标注**：
  - 上半部：黑圆 `A`、灰圆 `B`、白圆 `C`（`B → C`）。步骤 2 中业务线程画红箭头新增 **`A → C`**（条件 ①：插入黑→白），同时红叉断掉 **`B ✕ C`**（条件 ②：删除灰→白）。步骤 3 中 `B` 变黑、`C` 仍白 → **标红“严重 Bug：存活对象 `C` 被误删！”**。
  - 下半左栏（**增量更新 Incremental Update · CMS 使用**）：盯住**新增引用**（破坏条件 ①）——写后屏障把黑对象 `A` 记录下来，Remark 阶段重新把 `A` 涂回**灰色**重扫一遍。
  - 下半右栏（**原始快照 SATB · G1 使用**）：盯住**删除引用**（破坏条件 ②）——在 `B.c = null` **写前屏障（Pre-Write Barrier）** 瞬间，强行把即将断开的旧引用 `C` 存进当前线程的 SATB 队列，当作“GC 开始那一刻的快照”保留，确保它本轮一定存活！
- **关键流向与高亮**：右栏下方附注小贴士「SATB 的代价是可能产生少量“浮动垃圾”（若 `C` 真的彻底死掉了，这轮先留着，下轮再收），换来的是 Remark 阶段几乎无需重扫黑对象，停顿比 CMS 短得多！」。

</DiagramSlot>

*(记住这组黄金搭档：上面两条其实共同构成了漏标的充分必要条件——**各自都是必要条件，必须同时满足才会误删**！所以想破坏“漏标”，只要打破两条里的**任意一条**就够了：CMS 选了“管新增（增量更新）”，G1 选了“管删除（SATB）”。)*

## 4. 现代主力收集器演进：G1GC 与 JDK 25 分代 ZGC

回顾一下 HotSpot 收集器家族的接力棒：
- **Serial / Serial Old**：单线程收集，适合几十 MB 的极小工具或客户端。
- **Parallel Scavenge / Parallel Old**：多线程并行 STW，追求**极致吞吐量**（不介意偶尔卡几百毫秒，适合离线批处理）。
- **CMS（Concurrent Mark Sweep）**：开创了低延迟并发老年代回收时代，但内存碎片严重、并发失败会退化 Serial Old 卡死几十秒——**已于 JDK 14 彻底移除**（面试别再说“我们线上用 CMS”了，除非维护古董 JDK 8 老系统！）。
- **G1GC（JDK 9 ~ JDK 25 默认主力）**：兼顾吞吐量与可控停顿（默认目标 `-XX:MaxGCPauseMillis=200`）。
- **分代 ZGC（JDK 21 引入，JDK 23 默认，JDK 24 移除非分代模式 → JDK 25 唯一且默认分代！）**：把 STW 停顿钉死在**亚毫秒（通常 `< 1ms`，本机实测十几微秒！）**，且停顿时间**不随堆大小增长**（无论是 `1GB` 还是 `1TB` 堆！）。

### 4.1 G1GC（Garbage-First）：把堆切成 2048 块棋盘格子

传统的分代 GC 把年轻代和老年代焊死成两大块连续内存，堆一大（比如 16GB），Full GC 动辄停好几秒。**G1 直接掀桌子：把整块堆切成最多约 `2048` 个等大小的 `Region`（1MB ~ 32MB，一定是 2 的幂）！**
- 每个 `Region` 的身份是**动态流动**的：今天当 `Eden`，清空后明天就能变成 `Survivor` 或 `Old`！
- **Humongous（大对象区）**：**凡是体积 `>= RegionSize / 2` 的单个对象**，直接划拨一个或多个**连续** `Region` 存放，逻辑上等同于老年代！（**生产大坑预警**：如果你堆较小导致 Region = `1MB`，你 `new byte[512 * 1024]` 以为刚压线？别忘了数组还有 **`16B` 对象头**，总大小 `524,304 B > 524,288 B`，当场变身 Humongous 直接吃掉一整块 `1MB` Region，白白浪费近一半空间！待会日志实测会亲眼看到这一幕！）
- **为什么叫 Garbage-First（垃圾优先）？** G1 给每个 `Region` 建了收益账本——统计“这块 Region 里垃圾占比有多高、搬走它要几毫秒”。每次回收时，在用户设定的 `-XX:MaxGCPauseMillis` 预算内，**优先挑选“垃圾最多、性价比最高”的那一批 Region（称为 `CSet` 回收集合）**，用复制算法搬空它们！
- **跨 Region 引用**：每个 `Region` 维护自己的 **`RSet`（Remembered Set）**，记着“别的哪个 Region 的哪张卡指向了我”。

<DiagramSlot
  id="java-gc-05-g1-region-layout"
  title="G1GC 棋盘式 Region 内存模型：动态身份、Humongous 连续区与 Garbage-First 筛选"
  type="网格拓扑内存图"
  goal="彻底看懂 G1 如何在不移动物理边界的情况下管理 Eden/Survivor/Old/Humongous 与 Mixed GC"
>

- **整体布局**：画一个 `6 × 4` 的圆角网格（标明“实际堆通常切约 2048 块，每块 1MB~32MB”），不同格子用字母和颜色标身份：`E`（浅绿 Eden）、`S`（亮蓝 Survivor）、`O`（橙色 Old）、`H`（紫色连续 3 格 Humongous）、空格（白色 Free）。
- **核心元素与标注**：
  - 给 `O` 格画出垃圾占比条（如 `85% 垃圾`、`20% 垃圾`），用绿色虚线框圈中几个 `E` + 垃圾最多的 `O` 格，标名为 **`CSet (Collection Set)`**。
  - 在其中一个 `O` 格底部挂一个小账本 **`RSet`**，画箭头指向别的 `O` 格里的 `Card`。
  - 在右上角标注 `Humongous` 条件：`对象大小 >= RegionSize / 2`（例如 Region=1M，512KB 数组加 16B 数组头 = 524,304B 即命中！）。
- **关键流向与高亮**：下方横排画出 G1 四步周期：**Young GC** → 堆占比超 IHOP（默认 45%）触发 **Concurrent Start (并发标记 + SATB)** → **Remark / Cleanup** → **Mixed GC（同时收年轻代 + 性价比最高的老年代 Region）**。

</DiagramSlot>

### 4.2 JDK 25 分代 ZGC：把停顿钉死在微秒级的两大黑科技

为什么 G1 在 `64GB` 大堆下偶尔还会停 50ms~200ms？因为在 **转移（搬迁存活对象）** 阶段，G1 必须 STW 停住业务线程，防止业务线程读到搬到一半的旧地址！

ZGC 的终极杀招就是：**连“搬家转移（Relocation）”都并发做！不让业务线程停！** 它靠的是两把神兵利器：

1. **着色指针（Colored Pointers）**：在 64 位机器上，真实的虚拟地址其实用不完 64 位（通常只用低 44~46 位）。ZGC 直接在**对象指针的高位比特里“涂颜色（元数据标记位）”**，记录这个对象是“标记好活着的（Marked0/1）”、“刚搬过家待修正指针的（Remapped）”、“是不是在年轻代”等信息！
   - *JDK 25 时代的重要演进*：早期非分代 ZGC 为了让不同颜色的指针都能找到同一份物理内存，用了 OS **多重映射（Multi-Mapping）**，导致 Linux `top` 监控常误报内存翻了 3 倍；**现代分代 ZGC（JDK 21 引入，JDK 24/25 唯一默认模式）已经彻底去掉了多重映射**，靠指令级掩码分离地址位和元数据位，不仅消除了虚拟内存虚高，还能同时跑独立并行的年轻代 Minor GC 和老年代 Major GC！
2. **读屏障（Load Barrier）与“指针自愈”**：每当业务线程从堆里读出一个对象引用时，CPU 执行几条极短的读屏障检查指令。如果发现这根指针上的“颜色”不对（说明指向的对象**正在搬家或已经搬去新地址了**），业务线程立刻去一张极小的**转发表（Forwarding Table）** 里查到新地址，**自己拿新对象用，顺手把旧引用原地改成新地址（CAS 指针自愈 Self-Healing）**！下次任何人再读这个字段，直接走快路径，零开销！

<DiagramSlot
  id="java-gc-06-zgc-colored-pointer"
  title="ZGC 黑科技：64 位着色指针元数据位 + 读屏障“指针自愈”并发搬家"
  type="位域结构与指针流转图"
  goal="打通「为什么 ZGC 搬迁对象时业务线程不用停顿」的核心黑魔法"
>

- **整体布局**：上方画一根 64 位指针的横向比特切分条（标出「高位颜色元数据位（Marked / Remapped / Remembered 等）」与「低位真实对象地址位」）；下方画并发搬家时的读屏障自愈流程 ①②③。
- **核心元素与标注**：
  - ① 旧页里的对象 `Obj` 被并发复制到新页 `Obj'`，并在 `Forwarding Table` 登记 `旧地址 → 新地址`。
  - ② 业务线程执行 `User u = order.user;` 时，触发极轻 **读屏障（Load Barrier）**：发现指针还是“未 Remapped”旧颜色。
  - ③ 查 `Forwarding Table` 拿到 `Obj'` 新地址 → **用 CAS 把 `order.user` 原地改写为指向 `Obj'`（自愈！）** → 业务线程无感继续往下跑！
- **关键流向与高亮**：右下角附注「分代 ZGC（JDK 25 唯一 ZGC）还增加了双指针结构与**写屏障**来维护跨代记忆集，并彻底移除了老版本多重映射（Multi-Mapping），年轻代高频短命对象再也不用陪着老年代一起全量扫描！」。

</DiagramSlot>

## 5. 跟着我跑一遍：JDK 25 实跑 G1GC 与分代 ZGC 真实日志逐行解剖

光背“G1 快、ZGC 微秒级”没用，直接打开终端跑仓库里的 [`labs/java/gc/GcAllocationAndPromotionLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/gc/GcAllocationAndPromotionLab.java)！

程序分三阶段制造真实压力：
- **Phase 1**：连续分配 600 个 `256KB` 短命数组（约 150MB 瞬时垃圾）。
- **Phase 2**：往 `SURVIVORS` 列表持续存入 80 个 `512KB` 数组（约 40MB 活跃数据），同时伴随产生大量短命垃圾。
- **Phase 3**：分配 6 个 `4MB` 超大数组（总共 24MB）。

```powershell
cd labs/java/gc
javac -encoding UTF-8 GcAllocationAndPromotionLab.java

# 1. G1GC（查看 Region 大小与完整日志）
java "-Dstdout.encoding=UTF-8" -Xms128m -Xmx128m -XX:+UseG1GC -Xlog:gc+init -version
java "-Dstdout.encoding=UTF-8" -Xms128m -Xmx128m -XX:+UseG1GC -Xlog:gc,gc+heap=info:stdout:uptime,level,tags GcAllocationAndPromotionLab

# 2. 分代 ZGC（JDK 25 中 -XX:+UseZGC 已默认且仅支持分代，无需也不能再传 -XX:+ZGenerational！）
java "-Dstdout.encoding=UTF-8" -Xms256m -Xmx256m -XX:+UseZGC -Xlog:gc,gc+heap,gc+phases=info:stdout:uptime,level,tags GcAllocationAndPromotionLab
```

### 5.1 G1GC 真实日志逐行解剖（`-Xms128m -Xmx128m`）

先看启动初始化的关键两行：
```text
[0.020s][info][gc,init] CardTable entry size: 512   // 卡表每张卡片 512 字节！
[0.033s][info][gc,init] Heap Region Size: 1M        // 128M 堆 -> 每个 Region 1MB（Humongous 门槛 = 512KB！）
```

再看完整运行的**真实 G1GC 日志**：

```text
[0.023s][info][gc] Using G1
=== Phase 1: 朝生夕死小对象分配 (256KB x 600 = ~150MB 瞬时垃圾) ===
[0.119s][info][gc,heap] GC(0) Eden regions: 47->0(58)
[0.119s][info][gc,heap] GC(0) Survivor regions: 0->1(6)
[0.119s][info][gc,heap] GC(0) Old regions: 2->2
[0.119s][info][gc,heap] GC(0) Humongous regions: 0->0
[0.119s][info][gc     ] GC(0) Pause Young (Normal) (G1 Evacuation Pause) 47M->1M(128M) 7.351ms
...
[0.150s][info][gc,heap] GC(2) Eden regions: 74->0(75)
[0.150s][info][gc,heap] GC(2) Survivor regions: 1->1(10)
[0.150s][info][gc,heap] GC(2) Old regions: 2->2
[0.150s][info][gc,heap] GC(2) Humongous regions: 0->0
[0.150s][info][gc     ] GC(2) Pause Young (Normal) (G1 Evacuation Pause) 75M->1M(128M) 0.823ms
=== Phase 2: 模拟存活对象晋升老年代 (保留 40MB 活跃数据 + 持续产生新垃圾) ===
[0.169s][info][gc,heap] GC(3) Eden regions: 75->0(75)
[0.169s][info][gc,heap] GC(3) Survivor regions: 1->1(10)
[0.169s][info][gc,heap] GC(3) Old regions: 2->2
[0.169s][info][gc,heap] GC(3) Humongous regions: 16->16
[0.169s][info][gc     ] GC(3) Pause Young (Normal) (G1 Evacuation Pause) 92M->17M(128M) 1.148ms
...
[0.201s][info][gc,heap] GC(5) Humongous regions: 56->56
[0.201s][info][gc     ] GC(5) Pause Young (Concurrent Start) (G1 Humongous Allocation) 117M->57M(128M) 1.141ms
[0.201s][info][gc     ] GC(6) Concurrent Mark Cycle
[0.209s][info][gc     ] GC(6) Pause Remark 86M->86M(128M) 0.595ms
[0.210s][info][gc     ] GC(6) Pause Cleanup 98M->98M(128M) 0.046ms
[0.211s][info][gc     ] GC(6) Concurrent Mark Cycle 9.893ms
[0.214s][info][gc,heap] GC(7) Eden regions: 53->0(44)
[0.214s][info][gc,heap] GC(7) Survivor regions: 1->0(0)
[0.214s][info][gc,heap] GC(7) Old regions: 2->3
[0.214s][info][gc,heap] GC(7) Humongous regions: 72->72
[0.214s][info][gc     ] GC(7) Pause Young (Prepare Mixed) (G1 Evacuation Pause) (Evacuation Failure: Allocation) 126M->73M(128M) 1.027ms
=== Phase 3: 分配 4MB 超大对象（G1 下超过 Region/2 直接进入 Humongous 区）===
[0.224s][info][gc,heap] GC(8) Old regions: 3->2
[0.224s][info][gc,heap] GC(8) Humongous regions: 95->95
[0.224s][info][gc     ] GC(8) Pause Young (Mixed) (G1 Humongous Allocation) 123M->96M(128M) 1.063ms
[0.227s][info][gc,heap] GC(9) Humongous regions: 100->100
[0.227s][info][gc     ] GC(9) Pause Young (Concurrent Start) (G1 Humongous Allocation) 101M->101M(128M) 0.846ms
[0.227s][info][gc     ] GC(10) Concurrent Mark Cycle
[0.230s][info][gc     ] GC(10) Pause Remark 111M->111M(128M) 0.301ms
[0.231s][info][gc     ] GC(10) Pause Cleanup 111M->111M(128M) 0.034ms
[0.231s][info][gc     ] GC(10) Concurrent Mark Cycle 3.704ms
```

**这段日志简直是教科书级现场直播，逐行抓出 4 个黄金线索**：
1. **`GC(2)` 印证弱分代假说**：`75M->1M(128M) 0.823ms`！74MB 瞬时垃圾在 **0.823 毫秒**内灰飞烟灭，`Old` 纹丝不动！
2. **绝妙真实彩蛋——`GC(3)` 里 `Humongous regions: 16->16`！** Phase 2 明明才刚分配 `new byte[512 * 1024]`（刚到 Region/2），还没进入 Phase 3，怎么就炸出 16 个 `Humongous` 区了？答案就是前面讲过的：**数组头 16 字节！`524,288 + 16 = 524,304 > 512KB`**, 于是每存一个 `512KB` 数组，G1 都得整整划拨 **1 个 `1MB` 的 Humongous Region**（等于白白浪费近一半空间！）——这正是线上调大 `-XX:G1HeapRegionSize` 的最经典实战诱因！
3. **`GC(5) -> GC(6) -> GC(7) -> GC(8)` 完整跑通 G1 生命周期**：
   - `GC(5)`：大对象暴涨触发 `Concurrent Start`（注意原因写着 `(G1 Humongous Allocation)`！）。
   - `GC(6)`：`Concurrent Mark Cycle` 并发标记（总耗时 9.893ms），中间仅 STW 停顿 `Pause Remark 0.595ms` 和 `Pause Cleanup 0.046ms`。
   - `GC(7)`：`Prepare Mixed`，甚至因为堆实在太紧抓到了 **`(Evacuation Failure: Allocation)`**（Survivor/Old 临时搬不动了，原地保留对象），同时 `Old regions: 2->3`（发生晋升！）。
   - `GC(8)`：正式进入 **`Pause Young (Mixed)`**，`Old regions: 3->2` 开始同步回收老年代！
4. **看停顿时间**：G1 在 128MB 小堆下的日常 STW 基本在 **0.8ms ~ 1.2ms**（冷启动 `GC(0)` 为 `7.351ms`）。

### 5.2 JDK 25 分代 ZGC 真实日志逐行解剖（`-Xms256m -Xmx256m`）

再看同样代码切到 `-XX:+UseZGC` 后的**真实日志**（节选 `GC(1)` Major 与 `GC(3)`、`GC(4)` Minor 精华）：

```text
[0.049s][info][gc] Using The Z Garbage Collector
...
[0.256s][info][gc       ] GC(1) Major Collection (Warmup)
[0.260s][info][gc,phases] GC(1) Y: Pause Mark Start (Major) 0.025ms
[0.262s][info][gc,phases] GC(1) Y: Concurrent Mark 1.871ms
[0.262s][info][gc,phases] GC(1) Y: Pause Mark End 0.015ms
[0.270s][info][gc,phases] GC(1) Y: Pause Relocate Start 0.020ms
[0.272s][info][gc,phases] GC(1) Y: Concurrent Relocate 1.532ms
[0.272s][info][gc,phases] GC(1) O: Old Generation
[0.279s][info][gc,phases] GC(1) O: Concurrent Mark 7.256ms
[0.280s][info][gc,phases] GC(1) O: Pause Mark End 0.017ms
[0.281s][info][gc,phases] GC(1) O: Pause Relocate Start 0.013ms
[0.281s][info][gc       ] GC(1) Major Collection (Warmup) 58M(23%)->18M(7%) 0.025s

=== Phase 2: 模拟存活对象晋升老年代 ===
[0.529s][info][gc       ] GC(3) Minor Collection (Allocation Rate)
[0.529s][info][gc,phases] GC(3) y: Pause Mark Start 0.019ms
[0.534s][info][gc,phases] GC(3) y: Concurrent Mark 5.232ms
[0.535s][info][gc,phases] GC(3) y: Pause Mark End 0.017ms
[0.540s][info][gc,phases] GC(3) y: Pause Relocate Start 0.019ms
[0.544s][info][gc,phases] GC(3) y: Concurrent Relocate 3.730ms
[0.544s][info][gc,heap  ] GC(3) y: Heap Statistics:
[0.544s][info][gc,heap  ] GC(3) y:                Mark Start          Mark End        Relocate Start      Relocate End
[0.544s][info][gc,heap  ] GC(3) y:      Used:      172M (67%)         180M (70%)         140M (55%)          36M (14%)
[0.544s][info][gc,heap  ] GC(3) y:      Live:         -                19M (8%)           19M (8%)           19M (8%)
[0.544s][info][gc,heap  ] GC(3) y:   Garbage:         -               150M (59%)         110M (43%)           1M (1%)
[0.544s][info][gc,heap  ] GC(3) y: Reclaimed:         -                  -                40M (16%)         148M (58%)
[0.544s][info][gc,heap  ] GC(3) y: Compacted:         -                  -                  -                19M (8%)
[0.544s][info][gc       ] GC(3) Minor Collection (Allocation Rate) 172M(67%)->36M(14%) 0.015s

[0.607s][info][gc       ] GC(4) Minor Collection (Allocation Rate)
[0.608s][info][gc,phases] GC(4) y: Pause Mark Start 0.019ms
[0.611s][info][gc,phases] GC(4) y: Pause Mark End 0.016ms
[0.611s][info][gc,phases] GC(4) y: Pause Relocate Start 0.011ms
[0.614s][info][gc       ] GC(4) Minor Collection (Allocation Rate) 150M(59%)->78M(30%) 0.007s
```

**看清每一行里的微秒级奇迹与分代细节**：
- **大写 `Y:` / `O:` vs 小写 `y:`**：`Y:` 和 `O:` 表示这次是 **Major Collection**（年轻代 + 老年代一起收）；小写 `y:` 表示这是一次独立的 **Minor Collection**（只收年轻代，完全不惊动老年代！），证明 JDK 25 的 `-XX:+UseZGC` 默认就是分代模式。
- **所有 `Pause` 都是亚毫秒级！** 看 `GC(3)`：整整回收了 **`148MB`（`172M → 36M`）** 并并发整理搬迁了 `19MB` 存活对象，但三次真正 STW 暂停加起来只有：
  `0.019ms + 0.017ms + 0.019ms = 0.055ms`（**55 微秒**！）；
  `GC(4)` 三次 STW 更是只有 **`0.046ms`（46 微秒）**！
- **别误读最后那个 `0.015s`**：那是整轮**并发周期墙钟总时间**（期间业务线程一直在正常跑，看上面统计表里的 `Used: 172M (67%) -> 180M (70%)` 就在并发 Mark 期间还在继续分配上涨！），**真正卡住用户的只有那 3 行带 `Pause` 的几十微秒！**

<DiagramSlot
  id="java-gc-07-gen-zgc-timeline"
  title="本机实测 STW 停顿时间轴直观对比：G1GC（毫秒级）vs JDK 25 分代 ZGC（微秒级）"
  type="双轨时间轴对比图"
  goal="直观纠正「ZGC 整行日志写着 15ms 是不是停顿 15ms？」的常见误读，建立正确数量级认知"
>

- **整体布局**：上下两条横向时间轴（统一时间尺度，红色竖条 = 业务线程 STW 暂停，浅绿条 = 与业务并发执行）。
- **核心元素与标注**：
  - 上轨（**G1GC `GC(3)`/`GC(5)`**）：出现明显较宽的红色 STW 方块 `Pause Young (1.14ms)`；旁注「大堆（如 32GB+）时搬迁对象量增大，STW 可升至数十到数百 ms」。
  - 下轨（**分代 ZGC `GC(3)` Minor**）：总宽度 15ms（浅绿并发条标「业务线程正常跑 + 分配新对象！」），内部仅嵌入 3 根头发丝一样细的红色针尖：`Pause Mark Start (0.019ms)`、`Pause Mark End (0.017ms)`、`Pause Relocate Start (0.019ms)`，合计 **`0.055ms`（快约 20 倍以上，且几乎与堆大小无关！）**。
- **关键流向与高亮**：底部醒目标注「看懂 GC 日志第一铁律：**只盯 `Pause` 行的停顿时长，别把并发周期耗时 `0.015s` 当成 STW！**」。

</DiagramSlot>

## 6. 选型权衡（Trade-off）与进阶实战生产调优心法

| 收集器 | 核心强项 | 天然代价 / 适用边界 | 典型选型场景 |
|---|---|---|---|
| **Parallel GC** | 吞吐量最高、CPU 利用率极限 | STW 停顿动辄几百 ms~秒级 | 离线大数据计算、定时批处理任务（不直接面对用户请求） |
| **G1GC**（JDK 9~25 默认） | 吞吐与延迟黄金平衡、生态最成熟 | 大堆下搬迁 STW 随存活集上升；需防 Humongous 碎片 | **绝大多数常规微服务首选**（堆 2GB ~ 32GB） |
| **分代 ZGC**（JDK 25 唯一 ZGC） | 停顿恒定亚毫秒（微秒级），可轻松驾驭百 GB~TB 堆 | 读写屏障带来小幅吞吐/CPU 开销（通常几个百分点）；需预留一定空闲堆余量防止分配追上回收 | **延迟极敏感核心链路**：交易撮合、网关、搜索引擎、风控、大堆缓存（建议 JDK 21/25+） |

### 生产调优 5 条铁律（绝不瞎背玄学参数）

1. **先抓证据再调参，绝不复制网上 15 行 GC 参数模板**：JDK 17~25 默认的 G1GC 已经非常聪明，绝大多数服务只需要设好 `-Xms == -Xmx`（防止运行期动态扩缩容触发额外震荡）+ 容器下 `-XX:MaxRAMPercentage=70.0` + 开启 `-Xlog:gc*:file=...:time,uptime,level,tags:filecount=5,filesize=20M`。
2. **线上看到大量 `Humongous Allocation` 触发并发标记**：如本文实验抓到的 `512KB + 16B`，先查代码是不是在循环里 `new` 大缓冲数组或一次查出几十 MB 报表列表；确认合理则适当调大 `-XX:G1HeapRegionSize`（如从 `1M`/`2M` 调到 `4M`/`8M`），让对象回归正常年轻代回收。
3. **看到 `Allocation Stall`（ZGC）或 `Evacuation Failure`（G1）**：说明**业务分配内存的速度跑赢了 GC 回收的速度**！解药依次是：排查是不是代码里有暴发式临时对象浪费 → **给足空闲堆空间余量（ZGC 强烈建议堆利用率别常年贴着 85%+，留足呼吸空间）** → 调大并发 GC 线程数（`-XX:ConcGCThreads`）。
4. **永远不要手动在业务里调 `System.gc()`**（常见坑：RMI/DirectBuffer 兜底）；必要时加 `-XX:+ExplicitGCInvokesConcurrent` 让它至少走并发而不是硬触发 Full GC。
5. **警惕老年代缓慢爬升（内存泄漏）**：任何 GC 调优都救不了真泄漏（例如静态 `HashMap` / 未 `remove` 的 `ThreadLocal` / 可变 Key 进 Map）。真正解法是抓 `jmap` / `jcmd GC.heap_dump` 用 MAT 排查——这正是本系列第 13 篇 [JVM 生产排障实战](/02-backend/java/13-jvm-troubleshooting) 的主场！

## 7. 常见追问

**第 1 轮（校招破冰）：JVM 怎么判断一个对象是垃圾？为什么不用引用计数？**
- 流畅答法：“用**可达性分析**：从栈帧局部变量、静态变量、常量池、JNI 引用等 **GC Roots** 出发沿着引用链往下遍历，连不上的就是垃圾。不用引用计数是因为一旦出现 `A ↔ B` 互相指着的**循环引用孤岛**，外部引用全断了计数器依然是 `1`，永远收不掉。”

**第 2 轮（分代与算法）：年轻代和老年代各用什么算法？跨代引用怎么避免扫整个老年代？**
- 流畅答法：“基于弱分代假说，年轻代朝生夕死，采用 `Eden:S0:S1 = 8:1:1` 的**标记-复制**算法（零碎片、只搬极少数存活对象）；老年代寿命长，用标记-清除或标记-整理。跨代引用靠 **卡表（Card Table）+ 写屏障**：把老年代切成 `512B` 小卡片，老对象指向新对象时写屏障顺手把对应卡标成 `DIRTY`，Minor GC 只需扫脏卡即可。”

**第 3 轮（并发深水区）：并发标记用三色标记，为什么会把活对象误删？G1 怎么解决的？**
- 流畅答法：“同时满足两个条件才会漏标：① 业务线程插入了一条**黑对象 → 白对象**的新引用；② 同时断掉了**灰对象 → 该白对象**的唯一旧引用。CMS 用**增量更新**破条件 ①（记录新增，Remark 时把黑对象涂灰重扫）；G1 用 **SATB（原始快照）** 破条件 ②（写前屏障把即将断开的旧引用存进队列，保证本轮按 GC 开始那一刻的快照一定存活），代价是少量浮动垃圾，换来极短的 Remark 停顿。”

**第 4 轮（现代收集器）：讲讲 G1 和 JDK 25 的分代 ZGC 各自核心原理？**
- 流畅答法：“G1 打破连续分代墙，把堆切成约 2048 个等大 `Region`（动态扮演 E/S/O/Humongous），维护 RSet 并按停顿预算挑垃圾最多的 Region 做 Mixed GC。**JDK 25 中 ZGC 已默认且仅支持分代模式**（不再有 `-XX:+ZGenerational` 开关，也移除了老版本多重映射），靠 **着色指针** 在高位存元数据 + **读屏障指针自愈** 把转移搬迁也彻底并发化；我本机实跑压测中，回收 148MB 堆时三次 STW 加起来只有 **`0.055ms`（55 微秒）**！”

**第 5 轮（进阶实战压轴）：线上遇到一次 GC 抖动，你怎么定位和选型？**
- 流畅答法：“第一步一定是拉 `-Xlog:gc*` 日志，先区分到底是**真 STW 变长**还是**并发周期长/CPU 被抢**，然后看触发原因：如果是 `Humongous Allocation`（比如 `512KB` 数组加 `16B` 数组头踩过 1MB Region 的一半），就查大对象来源或调大 `G1HeapRegionSize`；如果是 `Evacuation Failure` / `Allocation Stall`，通常是堆余量不足或突发分配太猛；如果是 `Old` 阶梯状只升不降，直接 `jcmd` 导出 Heap Dump 找泄漏点。收集器选型上，普通 2~32GB 微服务稳用默认 G1；核心延迟敏感链路且 JDK 21/25+ 就切分代 ZGC，同时留足堆余量与 CPU 核数。”

---

> **下一篇衔接**：GC 的写屏障、读屏障以及刚才埋下的 DCL 单例伏笔，全都绕不开多核 CPU 缓存与内存可见性真相！请继续阅读 [Java 并发底层基石：JMM、`volatile` 内存屏障、CAS 与 `synchronized` 锁升级](/02-backend/java/09-jmm-volatile-and-synchronized)。
