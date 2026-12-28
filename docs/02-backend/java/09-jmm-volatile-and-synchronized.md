---
title: Java 并发底层基石：JMM、volatile 内存屏障、CAS 与 synchronized 锁升级
description: 从 CPU 缓存一致性与指令重排事故出发，附 JDK 25 实跑实验与 javap 字节码解剖，彻底打通 Java 内存模型（JMM）、volatile、happens-before、CAS/ABA 与 synchronized 现代演进。
---

# Java 并发底层基石：JMM、volatile 内存屏障、CAS 与 synchronized 锁升级

> **阅读梯度**：`Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [进程、线程与协程](/01-cs-fundamentals/06-process-thread-coroutine) 与 [JVM 运行时内存与对象布局](/02-backend/java/07-jvm-memory-and-object-layout)
> **核心内容**：
> - 为什么一个明明已经改了值的 `boolean` 变量，另一个线程能傻傻死循环到天荒地老？（附 JDK 25 真实复现）
> - `volatile` 到底在硬件和字节码层面偷偷干了什么？它为什么能保住可见性和有序性，却保不住 `count++` 丢更新？（实跑丢失 **76 万次** 更新！）
> - 什么叫 `happens-before`、内存屏障、Store Buffer 和伪共享？为什么双检锁单例（DCL）少写一个 `volatile` 就会在线上偶尔拿到“半初始化对象”？
> - 从 `javap -v` 字节码看穿 `synchronized` 底层 `monitorenter`/`monitorexit`（以及异常自动放锁），并搞懂锁升级在 **JDK 8 → JDK 25** 里的真实演进（偏向锁已被移除、轻量级锁已升级为 fast-locking）。

## 0. 没有并发内存规矩之前，代码会怎样发疯？

写单线程程序时，世界很温柔：你第 1 行写 `flag = false`，第 2 行读 `flag`，它铁定是 `false`。可一旦你开了两个线程——哪怕代码短到只有 10 行——所有“理所当然的常识”都会瞬间崩塌。

想象一个电商后台的真实事故：主线程负责监听运维后台的“急停按钮”，一旦按下就把 `plainRunning = false`；另一个守护线程负责不停地跑批处理任务 `while (plainRunning) { plainCounter++; }`。代码没有任何逻辑漏洞，单步 Debug 调试甚至完全正常。

可上线跑了 200 毫秒后，运维按下急停按钮，主线程明明已经把变量改成了 `false`，**那个工作线程却像瞎了一样，CPU 拉满，原地死循环永远停不下来**。

更离谱的是第二个场景：10 个线程同时往一个共享计数器里各执行 10 万次 `volatileCount++`（就算你老老实实加了 `volatile`！），数学上答案铁定是 `1,000,000`，可实际跑出来往往只有 `23 万` 出头——**凭空蒸发了 76 万多次写入**。

第三个场景更像鬼故事：线程 A 先写 `a = 1` 再读 `x = b`；线程 B 先写 `b = 1` 再读 `y = a`。按人类的顺序直觉，无论谁先谁后，至少有一个线程先完成了赋值，`x` 和 `y` 绝不可能同时等于 `0`。但在真实的现代 CPU 上，跑上几千轮后，**(x=0, y=0) 会真真切切地出现在你的屏幕上**。

这三个“灵异事件”，精准对应了并发编程里最著名的三座大山：**可见性（Visibility）**、**原子性（Atomicity）**、**有序性（Ordering）**。而 **JMM（Java Memory Model，Java 内存模型）**、`volatile`、`CAS` 和 `synchronized`，就是人类工程师为了把这三头猛兽关进笼子里而打造的四件武器。

一句话先记住本质心法：**CPU 和编译器为了极致性能，疯狂地加私有缓存、攒写缓冲区、调换指令顺序；JMM 就是一套“跨硬件的交通法规”，规定在什么时刻必须停下来对账、不许插队。**

## 1. 第一步直觉追问：为什么现代硬件会“撒谎”？

### 1.1 速度鸿沟逼出来的多层缓存与 Store Buffer

如果 CPU 每次读一个变量都要亲自去主内存（DRAM）搬数据，它算一条加法指令只要 **0.3 纳秒**，等一次主内存却要 **60~100 纳秒**——慢了整整 **200~300 倍**，就像一个每分钟切 200 盘菜的大厨，每切一根葱都要开车去 20 公里外的批发市场买。

所以现代 CPU 每一颗核心（Core）旁边都焊了私有的高速小仓库：**L1 / L2 缓存**（L1 约 1 纳秒），多核再共享一个大仓库 **L3 缓存**（约 10 纳秒）。更狠的是，为了让“写操作”也不卡顿，CPU 还在核心和 L1 之间塞了一个异步暂存袋，叫 **Store Buffer（写缓冲）**——核心写完 `a = 1` 先往袋子里一扔就继续跑下一行指令，稍后再慢慢刷进缓存；同时别的核心还可能用 **Invalidate Queue（失效队列）** 来先收下“某块缓存已作废”的通知并异步生效，同样会在极限并发下制造读延迟与乱序表象。

而 JVM 这边也没闲着：**JIT 即时编译器**（C2）看到你写了一段循环：

```java
while (plainRunning) {
    plainCounter++;
}
```

它心想：“循环体里根本没改过 `plainRunning` 啊，我每次循环都去内存查一遍太浪费了！”于是 JIT 直接把代码优化等价于：

```java
// JIT 循环不变量外提（Hoisting）后的等价逻辑
if (plainRunning) {
    while (true) {
        plainCounter++;
    }
}
```

看见没？**硬件缓存 + Store Buffer + 编译器优化** 三重叠加，直接导致主线程改了 `plainRunning = false`，工作线程却一辈子只盯着自己寄存器或 L1 里的旧值 `true`，死活停不下来！

<DiagramSlot
  id="java-jmm-01-hardware-vs-jmm"
  title="硬件多级缓存/写缓冲 vs JMM 抽象内存模型（主内存与工作内存）"
  type="左右映射架构图"
  goal="让零基础读者彻底分清「JMM 是抽象规范，不是物理区域」，并把工作内存与 CPU 寄存器/L1/Store Buffer 对上号"
>

- **整体布局**：画布左右对半。左栏画「真实硬件世界（多核 CPU）」，右栏画「JMM 抽象规范世界（跨平台契约）」，中间用虚线箭头做概念映射。
- **核心元素与标注**：
  - **左栏（真实硬件）**：顶部两个独立方框 `CPU Core 0`、`CPU Core 1`，各自内部含「寄存器」→「Store Buffer（写缓冲）」→「L1/L2 Cache（私有缓存，标注 ~1ns/~4ns）」→ 下方共享大框 `L3 Cache` → 底部大框 `主内存 DRAM（~80ns）`。Core 0 和 Core 1 的缓存之间标双向箭头「MESI 缓存一致性协议」。
  - **右栏（JMM 抽象规范）**：顶部两个独立方框 `线程 A`、`线程 B`，各自下面挂一个浅蓝色框「工作内存 Working Memory（私有副本，对应寄存器 + 各级 Cache + 写缓冲的抽象）」，底部共享大框「主内存 Main Memory（所有线程共享的堆字段）」。
- **关键流向与高亮**：在 Core 0 修改 `plainRunning = false` 时标红字「值可能暂时滞留在寄存器 / Store Buffer，未对 Core 1 可见」；中间虚线标注「JMM 屏蔽 x86 / ARM 硬件差异，开发者只按 JMM 规则写代码」。

</DiagramSlot>

> **零基础防踩坑提醒**：面试时千万别把“JMM 主内存/工作内存”和“JVM 运行时数据区的堆/栈”（详见第 07 篇 [JVM 运行时内存与对象布局](/02-backend/java/07-jvm-memory-and-object-layout)）混为一谈！它们是**两套完全不同维度的划分**：JVM 运行时内存是**真实划分出来的内存区域**，而 JMM 是一套**并发访问协议规范**——在抽象上，所有共享变量住在主内存，线程读写副本在工作内存（物理上大多对应 CPU 寄存器和 L1/L2 缓存，并非真的在虚拟机栈里又拷贝一份堆对象）。

### 1.2 跟着我跑一遍（实验一）：亲眼见证 `plainRunning` 死循环

本仓库已把实验代码落盘在 [`labs/java/jmm/VisibilityDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/jmm/VisibilityDemo.java)。核心逻辑非常干净：对照组 1 用普通 `boolean plainRunning = true`，对照组 2 只多加了一个关键字 `volatile boolean volatileRunning = true`。工作线程都设为守护线程（`setDaemon(true)`），这样即使对照组 1 陷入死循环，主线程超时 1500ms 打印诊断结论后 JVM 也能干脆退出，绝不会卡死你的终端。

```bash
javac -encoding UTF-8 labs/java/jmm/VisibilityDemo.java
java -cp labs/java/jmm VisibilityDemo
```

以下是本机 **JDK 25.0.5.1** 的真实实跑输出（一字未改）：

```text
=== Part 1: WITHOUT volatile ===
[main] set plainRunning = false, waiting up to 1500ms...
[RESULT] plainWorker is STILL STUCK in loop! state=RUNNABLE, plainCounter=1266248561

=== Part 2: WITH volatile ===
[main] set volatileRunning = false, waiting up to 1500ms...
[volatileWorker] exited cleanly, count=36613739
[RESULT] volatileWorker stopped in 2549 us!
```

停下来品一品这两行数字：
- **没有 `volatile`**：主线程明明把 `plainRunning` 设成 `false` 并傻等了整整 1.5 秒，`plainWorker` 依然处于 `RUNNABLE` 状态狂转了 **12.66 亿次**，完全看不见修改！（顺便说一句：如果你往循环体里加一句 `System.out.println(...)`，它可能会“神奇地停下来”——因为 `PrintStream.println` 内部自带同步锁机制（早期为 `synchronized`，JDK 21+ 部分路径已演进为适应虚拟线程的 `InternalLock/ReentrantLock`），顺带刷新了可见性！这也是线上最阴险的“一加日志 Bug 就消失”的经典原因。）
- **加上 `volatile`**：`volatileWorker` 在 **2,549 微秒（约 2.5 毫秒，含 OS 线程唤醒调度开销）** 内干脆利落地退出循环！

## 2. 现代核心原理深度解剖

### 2.1 `volatile` 到底干了什么？两把锁：可见性 + 禁止重排序

我们先看一眼 `volatile` 在字节码层面到底长什么样。运行 [`labs/java/jmm/MonitorBytecodeDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/jmm/MonitorBytecodeDemo.java) 编译后的反编译命令（注意本机 `javap` 在 JDK 的 `bin/` 目录下）：

```bash
javac -encoding UTF-8 labs/java/jmm/MonitorBytecodeDemo.java
"C:\Program Files\Java\jdk-25\bin\javap.exe" -v -p labs/java/jmm/MonitorBytecodeDemo.class
```

看字段定义区截出来的真实输出：

```text
  private volatile int flag;
    descriptor: I
    flags: (0x0042) ACC_PRIVATE, ACC_VOLATILE

  private int count;
    descriptor: I
    flags: (0x0002) ACC_PRIVATE
```

再看 `writeVolatile(int)` 方法的字节码：

```text
  public void writeVolatile(int);
    descriptor: (I)V
    flags: (0x0001) ACC_PUBLIC
    Code:
      stack=2, locals=2, args_size=2
         0: aload_0
         1: iload_1
         2: putfield      #7                  // Field flag:I
         5: return
```

**发现一个超关键的真相了吗？**
字节码指令本身还是普通的 `putfield`，没有任何特殊的“volatile 写指令”！唯一的区别是字段的访问标志多了一个 **`ACC_VOLATILE` (`0x0040`)**！真正施展魔法的，是 **JVM 执行引擎和 JIT 编译器** 在读到 `ACC_VOLATILE` 后，会在生成的**底层机器汇编指令**里插入 **内存屏障（Memory Barrier / Fence）**，同时禁止编译器对该变量做不合法的重排序优化（比如刚刚把 `plainRunning` 提到循环外面的外提优化）。

内存屏障就像交通警察在单行道上拉起的铁栅栏：栅栏前面的指令**必须全部先做完**，结果**必须刷到大家看得见的地方**，栅栏后面的指令才准放行。JMM 语义上定义了四类逻辑屏障：

| 屏障类型 | 拦截规则（大白话） | `volatile` 插入位置（保守策略） |
| :--- | :--- | :--- |
| **`LoadLoad`** | 屏障前的读，必须先于屏障后的读 | `volatile 读` **之后** |
| **`LoadStore`** | 屏障前的读，必须先于屏障后的写 | `volatile 读` **之后** |
| **`StoreStore`** | 屏障前的写，必须全部刷出且先于屏障后的写 | `volatile 写` **之前** |
| **`StoreLoad`** | 屏障前的写全部刷出可见后，才允许执行屏障后的读（**开销最大**，因为要排空 Store Buffer） | `volatile 写` **之后** |

落地到咱们最常用的 **x86-64 CPU** 上，由于 x86 内存模型本来就比较强（天然不乱序 `LoadLoad` / `LoadStore` / `StoreStore`），HotSpot 甚至只需要在 `volatile 写` 后面加一条 **`lock addl $0x0, (%rsp)`** 指令（空操作加上 `lock` 前缀）。这个 `lock` 前缀一触发，硬件就会干两件大事：
1. **排空写缓冲**：强行把当前核心 Store Buffer 里的所有改动刷到缓存一致性总线，写回主内存（或 L3 共享一致性域）。
2. **缓存行失效广播**：借由 CPU 的 **MESI 缓存一致性协议**（Modified / Exclusive / Shared / Invalid），向其他核心发信号，把它们缓存里存着这个变量的旧缓存行标记为 `Invalid`（无效）。别的核心下次再读这个变量时，发现自己兜里的货作废了，只能乖乖去最新副本重新拉！

而在 **ARM64**（比如 Apple M 系列芯片、AWS Graviton 云服务器）这种弱内存序架构上，硬件天然允许更激进的重排，编译器会使用更精准的 `ldar`（Load-Acquire）和 `stlr`（Store-Release）指令来完成单向屏障——性能比全屏障更优雅。

<DiagramSlot
  id="java-jmm-02-volatile-barrier"
  title="volatile 读写背后的内存屏障与 MESI 缓存失效全链路"
  type="双轨时序并发图"
  goal="让读者一眼看透 volatile 写和读是怎么联动「刷出写缓冲 + 作废别的核心旧缓存 + 锁死重排顺序」的"
>

- **整体布局**：上下两行代表两个线程（上：线程 A / Core 0 写普通变量与 `volatile` 变量；下：线程 B / Core 1 读 `volatile` 与普通变量）。中间插入一条醒目的红色竖向铁栅栏「StoreLoad 屏障（x86 `lock` 前缀）」。
- **核心元素与标注**：
  - **线程 A 动作序列**：① 普通写 `data = 42`（标注“还在私有 Store Buffer 里可能看不见”）→ ② 蓝色小栅栏 `StoreStore`（禁止下面那句插队跑到上面）→ ③ `volatile 写 ready = true` → ④ 红色重栅栏 `StoreLoad`（`lock` 指令触发：把 `data=42` 和 `ready=true` 一起刷出到共享一致性域，并广播 Invalidate 消息）。
  - **MESI 联动箭头**：从 Core 0 指向 Core 1 的 `ready` 缓存行，标红字「旧缓存行状态 S → I（作废！）」。
  - **线程 B 动作序列**：⑤ `volatile 读 ready` 发现本地缓存为 `I`（失效），重新从共享内存读到最新 `true` → ⑥ 蓝色小栅栏 `LoadLoad + LoadStore`（禁止后续读提前到 `ready` 判断之前）→ ⑦ 读普通变量 `data`，**必然读到 `42`！**
- **关键流向与高亮**：把「`data = 42` → `volatile 写 ready = true` → `volatile 读 ready` → 读 `data`」这条跨线程因果传递链用绿色粗线高亮，旁注「这就是 happens-before 传递性！」。

</DiagramSlot>

### 2.2 `volatile` 真的万能吗？（实验二）：亲眼看它丢掉 76 万次更新！

新手最容易踩的坑，是以为“加了 `volatile` 就线程安全了”。**大错特错！**

原因很简单：`volatileCount++` 在 Java 眼里是一行代码，但在 CPU 和字节码眼里却拆成了**完全独立的三步**（等会儿看 `javap` 你就能亲眼看见 `getfield` → `iconst_1` → `iadd` → `putfield`）：
1. **读**（Read）：把当前值 `100` 读到工作内存/寄存器；
2. **改**（Modify）：在自己手里算 `100 + 1 = 101`；
3. **写**（Write）：把 `101` 写回去。

假设线程 A 和线程 B 同时在第 1 步读到了最新的 `100`（`volatile` 确实保证了它俩都读到最新值！），然后各自算成 `101`，先后写回内存——**两次自增合并成了一次，1 次更新永久丢失！** `volatile` 只能保证“每次单次读是最新的、单次写是刷出的”，**管不了这三步合起来的原子性**。

我们来实跑 [`labs/java/jmm/AtomicityDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/jmm/AtomicityDemo.java)：10 个线程各循环 10 万次自增，期望结果 `1,000,000`。

```bash
java -cp labs/java/jmm AtomicityDemo
```

本机 **JDK 25.0.5.1** 真实实跑输出：

```text
Expected        : 1000000
volatileCount++ : 233652 (lost=766348, elapsed=61 ms)
AtomicInteger   : 1000000 (lost=0, elapsed=51 ms)
synchronized++  : 1000000 (lost=0, elapsed=147 ms)
```

看这组扎心的数据：
- **`volatileCount++`**：只剩 `233,652`，**整整丢了 766,348 次更新（丢掉 76.6%！）**。
- **`AtomicInteger`（底层 CAS 无锁）**：`1,000,000` **零丢失**，而且只用了 **51 ms**！
- **`synchronized++`（互斥锁）**：`1,000,000` **零丢失**，耗时 **147 ms**（在高频纯计数争用场景下比无锁慢了近 3 倍，因为涉及锁竞争排队与上下文切换）。

### 2.3 指令重排序与 JMM 的灵魂契约：`happens-before`

再来看前面那个鬼故事（[`labs/java/jmm/InstructionReorderDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/jmm/InstructionReorderDemo.java)）。我们让两个线程并发执行 `a = 1; x = b;` 和 `b = 1; y = a;`：

```bash
java -cp labs/java/jmm InstructionReorderDemo
```

在本机 **JDK 25.0.5.1** 上实跑，**第 2,638 轮**就抓到了现行：

```text
First (x=0, y=0) observed at round #2638!
```

为什么会这样？因为在单线程视角下，`a = 1` 和 `x = b` 毫无数据依赖关系（谁先谁后对单线程没影响），**as-if-serial** 语义允许编译器和 CPU（尤其是写缓冲滞留！）把 `x = b` 的读效果提前到 `a = 1` 对外可见之前。线程 A 读到 `b=0`（`a=1` 还卡在 Store Buffer），线程 B 读到 `a=0`（`b=1` 还卡在 Store Buffer），最后双双写回 `x=0, y=0`！

<DiagramSlot
  id="java-jmm-03-happens-before"
  title="指令重排序制造 (x=0, y=0) 的微观时序 与 happens-before 六大规则"
  type="左右因果对照图"
  goal="帮读者同时理解「为什么真的会出现 (0,0)」以及「happens-before 根本不是时间先后，而是可见性保证」"
>

- **整体布局**：左栏画 `a=1; x=b` 与 `b=1; y=a` 的 Store Buffer 重排时序图；右栏画 `happens-before` 规则传递桥。
- **核心元素与标注**：
  - **左栏（重排事故）**：线程 A 把 `a=1` 塞进 Core 0 的 Store Buffer（未刷新），紧接着去读共享 `b` 拿到 `0` → `x=0`；与此同时线程 B 把 `b=1` 塞进 Core 1 的 Store Buffer，紧接着去读共享 `a` 拿到 `0` → `y=0`；最后两个 Store Buffer 才各自异步刷进主内存。结果高亮标红：`x=0, y=0`。
  - **右栏（`happens-before` 契约）**：画 6 块积木拼成因果桥——① 程序次序规则（单线程内代码顺序）② 监视器锁规则（解锁 `hb` 后续加锁）③ `volatile` 变量规则（写 `hb` 后续读）④ 线程启动规则（`start()` `hb` 线程内首句）⑤ 线程终止规则（线程内末句 `hb` `join()` 返回）⑥ **传递性**（`A hb B` 且 `B hb C` ⇒ `A hb C`）。
- **关键流向与高亮**：底部醒目提示框「记住铁律：`A happens-before B` 的意思是 **A 的执行结果对 B 一定可见**，而不是物理时钟上 A 一定先发生（只要不影响可见性，JVM 依然可以偷偷重排优化！）」

</DiagramSlot>

面试官最爱在这里挖一个深坑：“`volatile` 只保证自己读写有序，那普通变量 `data = 42` 放在 `volatile boolean ready = true` 前面，会重排到后面去吗？”
答：**不会！** 因为根据 **happens-before 的传递性**（结合上面图 2 的绿线）：
1. 线程 A 里 `data = 42` `hb` `ready = true`（程序次序规则）；
2. `ready = true`（`volatile` 写） `hb` 线程 B 读 `ready`（`volatile` 规则）；
3. 线程 B 读 `ready` `hb` 读 `data`（程序次序规则）。
三段接力一传递：**`data = 42` `hb` 线程 B 读 `data`**！这就解释了为什么只要发布标志位加了 `volatile`，它**之前**准备好的普通数据在别的线程看到标志位为 `true` 时，就一定已经全部就绪！

### 2.4 CAS 无锁原子操作的魔法与 ABA 暗礁

既然 `volatile` 管不了 `count++`，而加重量级互斥锁又有切换开销，`AtomicInteger` 凭什么又快又准？答案是 **CAS（Compare-And-Swap，比较并交换）**。

生活类比秒懂：你去修改公司共享白板上的数字，不是把门反锁起来慢慢算（悲观锁 `synchronized`），而是先看一眼白板现在写着 `100`（旧预期值 `expected`），在自己草稿纸上算出 `101`（新值 `newVal`），然后**一气呵成**喊白板管理员：“**帮我瞄一眼，如果现在上面还是 `100`，就立刻替我改成 `101`；如果已经被别人改过了，别动它，告诉我失败了，我重看一眼再算！**”

最神奇的是，这句“看一眼 + 改一下”并不是 Java 代码写的 `if (...) { ... }`（那样还是非原子的），而是直接翻译成了 **CPU 硬件级单条原子指令**（x86 上是 `lock cmpxchg`，ARM 上是 `ldaxr/stlxr` 或 LSE 的 `cas`）。核心自旋逻辑（浓缩自 HotSpot `Unsafe.getAndAddInt`）：

```java
// 浓缩自 JDK Unsafe / VarHandle 底层 CAS 自旋模板（约 10 行核心逻辑）
public final int getAndAddInt(Object o, long offset, int delta) {
    int expected;
    do {
        // 1. 先读取对象 o 偏移量 offset 处的最新内存值（带 volatile 语义）
        expected = getIntVolatile(o, offset);
        // 2. 尝试用硬件原子指令：如果内存还是 expected，就改成 expected + delta；
        //    否则说明被别的线程抢先改了，返回 false，原地循环重试！
    } while (!weakCompareAndSetInt(o, offset, expected, expected + delta));
    return expected;
}
```

CAS 非常强，但天生带着**三个工程代价（面试必答 Trade-off）**：
1. **ABA 问题**：你出门前账本上是 `A`，等你回来发现账本上还是 `A`，CAS 就天真地以为“没人动过”。但其实隔壁线程偷偷把 **`A → B → A`** 改了两轮！在单纯做计数器时无所谓，但在**无锁链表/栈节点复用**（内存地址被回收重分配）或**金融状态机**里会酿成大祸。解法：加上**版本号戳**，用 `AtomicStampedReference`（带 int 版本号：`A,v1 → B,v2 → A,v3`，值相同但版本不同，CAS 拒绝修改！）。
2. **高并发自旋烧 CPU**：如果 100 个线程同时疯狂争抢同一个 `AtomicInteger`，失败的 99 个线程全部在 `do-while` 里空转重试，CPU 直接拉满到 100% 却干不出多少活！解法：JDK 8+ 提供了 **`LongAdder` / `DoubleAdder`**——核心思想是 **分段打散热点**（维护一个 `base` + 一组 `Cell[]` 数组，不同线程哈希到各自小格子里自增，读总和时把所有格子加起来），用空间换极致的写吞吐！
3. **只能原子操作单个共享变量**：想同时原子更新 `balance` 和 `status` 两个字段？光靠单次 CAS 搞不定，要么把俩字段包进一个不可变对象用 `AtomicReference` 整体替换，要么老老实实上锁（`synchronized` / `ReentrantLock`）。

<DiagramSlot
  id="java-jmm-04-cas-aba-longadder"
  title="CAS 的 ABA 暗礁 与 LongAdder 分段打散热点原理"
  type="左右对比原理图"
  goal="一口气看懂「为什么 ABA 会出错、版本号怎么破局」以及「LongAdder 凭什么高并发下吊打 AtomicLong」"
>

- **整体布局**：左栏画 ABA 时间线对比（无版本号 vs `AtomicStampedReference`）；右栏画 `AtomicLong` 单点拥堵 vs `LongAdder` 分段 `Cell[]` 并发分流。
- **核心元素与标注**：
  - **左栏（ABA 问题）**：上方线程 1 读到栈顶 `A` 后被挂起 → 中间线程 2 弹出 `A`、弹出 `B`、又把 `A` 压回（标红字「值还是 A，但底层结构/版本已变！」）→ 线程 1 恢复执行 `CAS(A, C)` 误判成功！下方绿色修复框：绑定 `(引用, stamp版本号)`，`(A,1) → (B,2) → (A,3)`，线程 1 执行 `CAS((A,1), (C,2))` 被版本号拦截失败。
  - **右栏（`AtomicLong` vs `LongAdder`）**：上部 16 个线程箭头全部挤进单个 `value` 盒子（标红「大量 CAS 失败自旋 + 缓存行伪共享乒乓！」）；下部线程通过哈希分流进 `Cell[0]`、`Cell[1]`、`Cell[2]`、`Cell[3]`（标 `@Contended` 缓存行填充防伪共享），`sum()` 时汇总 `base + ∑Cell[i]`。
- **关键流向与高亮**：标注 `LongAdder` 权衡：「读 `sum()` 并非强一致性快照（无锁累加），但高并发写吞吐量可提升一个数量级，适合监控指标/统计埋点，不适合严密金融余额」。

</DiagramSlot>

### 2.5 `synchronized` 字节码解剖与锁升级的现代真相（JDK 8 → JDK 25）

聊完乐观无锁的 CAS，来看 Java 最古老、却也最常被老博客写过时的老大哥：**`synchronized`**。

先拿 `javap -v -p MonitorBytecodeDemo.class` 的真实反编译输出开刀，亲眼看看**同步代码块**和**同步方法**在字节码里到底怎么加锁和解锁：

```text
  public void syncBlock();
    Code:
      stack=3, locals=3, args_size=1
         0: aload_0
         1: getfield      #16                 // Field lock:Ljava/lang/Object;
         4: dup
         5: astore_1
         6: monitorenter                      // ① 进入同步块：抢占 lock 对象的监视器锁
         7: aload_0
         8: dup
         9: getfield      #13                 // Field count:I   （非原子三步：读）
        12: iconst_1
        13: iadd                              // （非原子三步：加 1）
        14: putfield      #13                 // Field count:I   （非原子三步：写）
        17: aload_1
        18: monitorexit                       // ② 正常出口：释放锁
        19: goto          27
        22: astore_2                          // ③ 异常入口：接住任意抛出的异常
        23: aload_1
        24: monitorexit                       // ④ 异常出口：强制释放锁！（永不死锁）
        25: aload_2
        26: athrow                            // 把异常原样抛给调用者
        27: return
      Exception table:
         from    to  target type
             7    19    22   any              // 只要字节码 7~19 抛任何异常，跳到 22
            22    25    22   any              // 防止放锁本身出异步异常时漏解锁

  public synchronized void syncMethod();
    descriptor: ()V
    flags: (0x0021) ACC_PUBLIC, ACC_SYNCHRONIZED
    Code:
      stack=3, locals=1, args_size=1
         0: aload_0
         1: dup
         2: getfield      #13                 // Field count:I
         5: iconst_1
         6: iadd
         7: putfield      #13                 // Field count:I
        10: return
```

零基础读者顺着编号看，瞬间通透三件事：
1. **同步代码块靠 `monitorenter` + 两个 `monitorexit`**：编译器天生给你兜了一层 `try-finally`（Exception table 里的 `target 22`），**哪怕代码里抛出 `NullPointerException` 或 `OutOfMemoryError`，JVM 也会自动把锁放掉**，这就是它比手动 `ReentrantLock` 更不易忘解锁的原因。
2. **同步方法靠方法标志 `ACC_SYNCHRONIZED`**：没有显式 `monitorenter`，JVM 执行方法调用指令时发现这个标志，会自动对当前实例 `this`（或静态方法的 `Class` 对象）抢锁，正常或异常返回时自动释放。
3. **顺带印证了 `count++` 为啥不原子**：看字节码 `9..14`（`getfield` → `iconst_1` → `iadd` → `putfield`），清清楚楚拆成了好几条字节码！

#### 重点纠偏！`synchronized` 锁升级在 JDK 8 与 JDK 25 的真实演进

早期 JDK 1.5 以前，`synchronized` 一上来就呼叫操作系统互斥量（Mutex），每一次加锁解锁都要从用户态陷入内核态，慢到怀疑人生。于是在 JDK 6 里，HotSpot 引入了大名鼎鼎的**锁升级（自适应优化）** 机制，根据竞争激烈程度，按阶梯升级（**面试必知：经典 JDK 6~14 路径 vs 现代 JDK 15~25 路径！**）：

<DiagramSlot
  id="java-jmm-05-synchronized-escalation"
  title="synchronized 锁演进全景：JDK 8 经典四阶 vs JDK 22~25 Fast-Locking"
  type="双层状态流转图"
  goal="既能答出面试常问的经典锁升级原理，又能一针见血说出 JDK 15 移除偏向锁与 JDK 22+ fast-locking 的现代真相，瞬间碾压背老模板的候选人"
>

- **整体布局**：上下两层横向状态机。上层灰蓝色标签「经典时代（JDK 6 ~ JDK 14，网上 90% 博客停在这里）」，下层醒目绿色标签「现代时代（JDK 15+ 移除偏向锁，JDK 22~25 默认 `LM_LIGHTWEIGHT`）」。
- **核心元素与标注**：
  - **上层经典路径**：`无锁 (01)` → 同线程重入 CAS 贴线程 ID → `偏向锁 (101，标注“JDK 15 废弃，已禁用/移除！”)` → 出现轻微交替竞争时撤销偏向（需等 STW 安全点！）→ `轻量级锁 (00，栈帧 Lock Record 替换 Mark Word)` → 自旋多次仍抢不到/多线程竞争 → `重量级锁 (10，指向堆外 ObjectMonitor：EntryList / WaitSet / Owner)`。
  - **下层现代路径（JDK 25）**：`无锁 (01)` → **直接跳过偏向锁** → `轻量级锁 fast-locking (00，Mark Word 仅打 2 位标记，不再被替换掉，锁对象指针压入线程私有 Lock Stack！)` → 竞争升级 → `重量级锁 (10，ObjectMonitor + JDK 24+ JEP 491 虚拟线程卸载支持！)`。
- **关键流向与高亮**：在 `ObjectMonitor` 旁画一个简洁结构框：`Owner`（当前持锁线程）、`EntryList`（抢锁失败阻塞队列）、`WaitSet`（调了 `wait()` 休息的线程），标出 `notify()` 是从 `WaitSet` 移回竞争池而不是直接拿到锁！

</DiagramSlot>

为什么面试官特别喜欢听你讲出 **JDK 15+ 为什么砍掉偏向锁**？
- 偏向锁当年是为了加速单线程反复使用 `Vector`、`Hashtable`、`StringBuffer` 这类古老同步集合而发明的。
- 但在现代高并发微服务里，几乎没人用这些集合了，大家全用 `ArrayList` / `ConcurrentHashMap`；反而是**偏向锁一旦遇到第二个线程访问就要“撤销偏向（Revocation）”**——而撤销偏向往往需要等所有线程停在 **STW 安全点（Safepoint）**，维护成本和抖动代价极高！
- 所以 HotSpot 团队在 **JDK 15（JEP 374）默认关闭并废弃了偏向锁**，后续版本彻底移除；并在 **JDK 22~25 默认启用了 `LM_LIGHTWEIGHT`（fast-locking）**——轻量级加锁时连对象的 `Mark Word` 都不必整个置换到栈上（省掉了破坏哈希码/GC 年龄信息以及复杂的跨线程栈访问），直接把被锁对象压入线程私有的小数组 **Lock Stack** 里，又快又干净！

另外再记一个超关键的细节：**`wait()` / `notify()` 为什么必须写在 `synchronized` 里？** 因为这两个方法本质是在操作目标对象背后那个重量级 **`ObjectMonitor`** 里的 `WaitSet` 和 `EntryList`！而且调了 `lock.wait()` 之后线程会**释放锁**进 `WaitSet` 睡觉；调用 `Thread.sleep()` 却**死抱锁不放**！同时，唤醒检查永远要用 **`while (条件不满足)`** 而不是 `if`——防止操作系统**虚假唤醒（Spurious Wakeup）**。

## 3. 生产环境高频踩坑与排障实战

### 踩坑一：双检锁单例（DCL）少写一个 `volatile`，偶发 `NullPointerException`

经典高频事故代码：

```java
public class Singleton {
    // 致命漏洞：这里漏写了 volatile！
    private static Singleton instance;

    public static Singleton getInstance() {
        if (instance == null) {                      // 第一次检查（无锁快速通道）
            synchronized (Singleton.class) {
                if (instance == null) {              // 第二次检查（防止并发重复 new）
                    instance = new Singleton();      // <-- 暗藏杀机！
                }
            }
        }
        return instance;
    }
}
```

`instance = new Singleton()` 在底层其实是三步：
1. 在堆里分配一块内存；
2. 在这块内存上执行构造函数初始化字段；
3. 把 `instance` 引用指向这块内存的地址。

没有 `volatile` 时，JIT/CPU 允许把 **步骤 2 和 步骤 3 重排序**！于是线程 A 刚执行完步骤 1 和 3（`instance` 已经不是 `null` 了，但内部字段全是默认 `0`/`null`！），恰好这时线程 B 来到第一行 `if (instance == null)`——一看不是 `null`，**根本没进锁**，直接端着一个“半成品空壳对象”兴冲冲跑去调方法，线上直接随机炸出诡异的 `NullPointerException`！加上 **`private static volatile Singleton instance;`**，内存屏障彻底锁死 `1 → 2 → 3` 的顺序，永绝后患。

<DiagramSlot
  id="java-jmm-06-dcl-reorder"
  title="DCL 双检锁少写 volatile 如何把「半成品对象」泄露给隔壁线程"
  type="双线程竞态时序图"
  goal="彻底看懂 new 对象三步重排 + 第一次无锁判空联手制造诡异 NPE 的完整犯罪现场"
>

- **整体布局**：左线程 A（持锁初始化），右线程 B（无锁快速通道），中间一条虚线代表共享变量 `instance` 的值变化。
- **核心元素与标注**：
  - **线程 A**：拿到锁 → `new Singleton()` 被重排为：① 分配内存 → ③ **`instance = 地址`（提前赋值！此时字段未初始化！）** → ② 执行构造方法（尚未完成！）。
  - **线程 B（踩雷时刻）**：恰好在步骤 ③ 之后、步骤 ② 之前执行第一重 `if (instance == null)` → 读到**非 null 地址** → 跳过 `synchronized` 直接 `return instance` → 调用 `instance.config.getUrl()` 当场抛出 `NullPointerException`！
- **关键流向与高亮**：用红色闪电连线连接「③ 提前赋值」与「B 跳过加锁」；底部绿色修复条：`private static volatile Singleton instance;` 插入 StoreStore 屏障，强迫顺序锁定为 `① → ② → ③`。

</DiagramSlot>

### 踩坑二：伪共享（False Sharing）让毫无关系的两个字段互相拖慢 10 倍

假设你写了一个统计类：
```java
class Metrics {
    volatile long reqCount;  // 线程 A 狂写
    volatile long errCount;  // 线程 B 狂写
}
```
俩变量在逻辑上八竿子打不着，谁也不影响谁。但在物理内存里，它俩紧挨着，大概率落在 **同一条 64 字节的 CPU 缓存行（Cache Line）** 上！
因为 MESI 协议**以整个缓存行为最小作废单位**，线程 A 每改一次 `reqCount`，就会把线程 B 手里装有 `errCount` 的整条缓存行强行打成 `Invalid`；线程 B 改一次 `errCount` 又把线程 A 的缓存行作废！两颗核心隔空互踢皮球，吞吐量暴跌数倍甚至十倍。
- **解法**：使用 JDK 的 `@Contended` 注解（JVM 默认只对 JDK 内部如 `LongAdder.Cell` 和 `Thread` 生效，业务代码需加 `-XX:-RestrictContended`），或者手动在两个高频写字段前后各垫 7 个 `long`（`7 × 8 = 56` 字节）做缓存行隔离。

### 踩坑三：锁住了错误的对象（装箱缓存 / 字符串常量池 / 局部对象）

线上常见三大“假锁”事故：
- **`synchronized (new Object())`**：每个线程进来都锁自己私有的新对象，等于没锁。
- **`synchronized (userId)`（`Integer` 或 `String`）**：`Integer` 在 `-128 ~ 127` 之间共享缓存池，`String` 共享字符串常量池！你以为你锁的是业务 A 的 `"admin"`，结果隔壁八竿子打不着的模块也锁了 `"admin"`，直接跨业务死锁！反过来如果 `userId = 10000` 每次反序列化都是新 `Integer` 对象，锁又彻底失效！
- **铁律**：锁对象一律声明为 `private final Object lock = new Object();`，绝不把锁对象暴露给外部，绝不锁可变的引用字段（`lock = newVal` 会导致锁对象漂移）！

### 踩坑四：在 `synchronized` 里乱用 `String` 拼接或加日志掩盖可见性 Bug

就像 1.2 节提过的：开发同学遇到死循环，随手加了句 `System.out.println(running)` 想打日志看值，结果 `println` 源码里自带 `synchronized (this)`，进入/退出监视器顺带触发内存屏障刷新了工作内存，**“Bug 居然好了”**——一删日志又原地复发！排障时遇到这种“海森堡 Bug”，第一反应就是去查是不是漏写了 `volatile` 或同步原语。

## 4. 选型权衡（Trade-off）与生产实战视角

在实际工程里，没有哪一把工具能通吃天下。下面这张选型决策矩阵，帮你在面试和写代码时 3 秒拍板：

| 机制 | 可见性 | 有序性 | 原子性 | 阻塞/自旋 | 适用场景 | 致命短板 / 代价 |
| :--- | :---: | :---: | :---: | :---: | :--- | :--- |
| **`volatile`** | ✅ | ✅ | ❌ | 无锁 | 状态标志位（停机开关）、DCL 单例、读多写极少的配置引用发布 | 保不住 `count++` 等复合操作 |
| **CAS / `Atomic*`** | ✅ | ✅ | 单变量 ✅ | 无锁自旋 | 简单计数器、状态位翻转、无锁数据结构（如 AQS `state`） | ABA 问题、高竞争自旋烧 CPU、难协调多变量 |
| **`LongAdder`** | 最终一致 | — | 累加 ✅ | 分段无锁 | 高并发监控计数、QPS 埋点（写远多于读） | `sum()` 不是严格实时一致快照，占内存更大 |
| **`synchronized`** | ✅ | ✅ | 多步/多变量 ✅ | 轻量自旋→阻塞 | 大多数普通临界区（代码简洁、异常自动放锁，**JDK 25 已解除虚拟线程 pinning！**） | 不可中断等待、无尝试超时、无法多 `Condition` 条件队列 |
| **`ReentrantLock`** | ✅ | ✅ | 多步/多变量 ✅ | AQS 队列 | 需要 `tryLock` 超时、可中断锁、公平锁、多个 `Condition` 精准唤醒 | 必须在 `finally` 手动解锁，漏写即永久死锁 |

**进阶实战的更高一层视角**：
1. **能“不共享”就绝不加锁**：并发 Bug 最优雅的解法永远是 **线程封闭**（`ThreadLocal` 或栈内局部变量）、**不可变对象**（Java `record` + 不可变集合，如每次发布新配置时直接整体替换 `volatile Config` 引用）、或者像 Go / Actor 模型那样**通过消息队列异步串行化**。
2. **警惕 JDK 24/25 的时代变化**：过去 2023 年刚出 Java 21 虚拟线程时，所有人都在背“虚拟线程里不要用 `synchronized` 否则会 **pin 住载体线程**（即把底层跑虚拟线程的操作系统载体线程死死占住不放，详见下一篇第 10 篇）”。到了 **JDK 24（JEP 491）和 JDK 25 LTS**，这个历史包袱已经被官方彻底修复了！下一篇我们将亲手实跑证明这一点。
3. **跨机器就别迷信 JVM 锁了**：`synchronized` 和 `AtomicInteger` 只保护**单个 JVM 进程内的多个线程**！现代微服务部署了 10 个 Pod，防超卖必须升级到 **数据库乐观锁/条件更新** 或 **Redis 分布式锁**（详见板块 04 与板块 10）。

## 5. 常见追问

**场景开场**：面试官让你聊聊 Java 并发里的 `volatile` 和 `synchronized`。

- **第 1 问（`Lv1 校招`）**：`volatile` 有什么作用？能代替锁实现多线程累加 `count++` 吗？
  - **怎么自然串联答**：先讲它解决的两件事（**可见性 + 禁止指令重排**），再立刻甩出实跑直觉：“`count++` 其实是 `getfield` 读、`iadd` 加、`putfield` 写三步非原子指令，两个线程可以同时读到最新值却相互覆盖——我本地用 10 个线程跑了 100 万次，`volatileCount++` 丢了 76 万多次！所以单变量原子累加应该用 `AtomicInteger`（CAS）或高并发写用 `LongAdder`，多变量复合逻辑必须上锁。”

- **第 2 问（`Lv1~2`）**：那 `volatile` 底层到底怎么保证可见性和有序性的？`javap` 看字节码会有什么特殊指令吗？
  - **怎么自然串联答**：点破关键细节：“字节码里还是普通的 `putfield`，只是字段标志多了 **`ACC_VOLATILE`**。真正起作用的是 JIT 编译器和执行引擎——在语义上按 JMM 插入 `StoreStore`/`StoreLoad`/`LoadLoad`/`LoadStore` 内存屏障，落地到 x86 上通常是在 `volatile` 写后加带 **`lock` 前缀的指令**，一边排空 CPU Store Buffer 刷出修改，一边通过 MESI 协议广播让其他核的旧缓存行失效；同时禁止编译器把变量外提到循环之外。而在 ARM64 弱内存模型上会生成更精细的 `ldar`/`stlr` 指令。”

- **第 3 问（`Lv2 社招`）**：讲讲 `happens-before` 是不是说“时间上 A 必须先于 B 执行”？双检锁单例为什么一定要加 `volatile`？
  - **怎么自然串联答**：先纠正误区：“`happens-before` 不是物理时钟先后，而是**可见性契约**——`A hb B` 意思是 A 的结果必须对 B 可见，只要不影响可观测结果，JVM 照样能重排。接着套进 DCL：`new Singleton()` 分分配内存、构造初始化、赋值引用三步，没有 `volatile` 可能重排成 `1 → 3 → 2`，导致另一个线程在无锁的第一层判空看到非 `null` 的半成品对象直接抛 NPE。加了 `volatile` 借助屏障锁死初始化先于发布，再用 `happens-before` 传递性护住所有内部字段。”

- **第 4 问（`Lv2~3`）**：CAS 为什么会快？有什么坑？`LongAdder` 是怎么解决高并发瓶颈的？
  - **怎么自然串联答**：把 CAS 拆成“乐观比较交换 + 硬件 `lock cmpxchg` 原子指令”，讲透三个短板：**① ABA 问题**（值从 A 变 B 又变 A，需 `AtomicStampedReference` 加版本号解决）；**② 高竞争自旋烧 CPU**（引出 `LongAdder` 用 `Cell[]` 数组分段打散热点 + `@Contended` 防伪共享，权衡是 `sum()` 非强一致快照）；**③ 只能管单变量**（多变量用不可变快照对象或锁）。

- **第 5 问（`Lv3 资深架构`）**：聊聊 `synchronized` 的底层原理和锁升级，JDK 8 和现在的 JDK 25 有什么变化？
  - **怎么自然串联答**：先从字节码讲起：“代码块靠 `monitorenter` 和双份 `monitorexit`（异常表兜底自动释放），方法靠 `ACC_SYNCHRONIZED` 标志。接着讲**演进**：JDK 6~14 是经典的 `无锁 → 偏向锁 → 轻量级锁 → 重量级锁`；但偏向锁因为撤销需要安全点 STW，在现代去同步集合的场景下反而拖累性能，**JDK 15 起默认废弃关闭，后续已移除**；同时 JDK 22~25 默认采用 **`LM_LIGHTWEIGHT`（fast-locking）**，用线程私有 Lock Stack 取代修改 Mark Word 的栈锁指针，减少了争用与哈希码置换开销。如果再结合 JDK 24 的 JEP 491，如今连虚拟线程在 `synchronized` 里阻塞也不再 pin 住载体线程了。”

> **继续往下读**：既然我们已经搞懂了单次内存可见性、CAS 和 `synchronized`，下一篇就顺着 CAS 往上搭积木，逐行解剖 **`AQS`、`ReentrantLock`、`ThreadPoolExecutor` 的 `ctl` 位运算源码**，并在 JDK 25 上实跑 **10,000 个 I/O 任务：平台线程池 vs 虚拟线程** 的震撼对比：[AQS 源码逐行解剖、线程池与虚拟线程](/02-backend/java/10-aqs-threadpool-and-virtual-threads)！
