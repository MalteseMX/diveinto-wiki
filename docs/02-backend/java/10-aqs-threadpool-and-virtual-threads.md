---
title: AQS 源码逐行解剖、ReentrantLock、线程池与 Java 21~25 虚拟线程
description: 从 CAS 与 LockSupport 亲手搭出 AQS 同步队列，逐行拆解 ThreadPoolExecutor 的 ctl 32位状态压缩与拒绝链路，并在 JDK 25 实跑验证虚拟线程与 JEP 491 解除 pinning。
---

# AQS 源码逐行解剖、ReentrantLock、线程池与 Java 21~25 虚拟线程

> **阅读梯度**：`Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [Java 并发底层基石：JMM、volatile 与 synchronized](/02-backend/java/09-jmm-volatile-and-synchronized) 与 [进程、线程与协程](/01-cs-fundamentals/06-process-thread-coroutine)
> **核心内容**：
> - `ReentrantLock`、`Semaphore`、`CountDownLatch`、`ReadWriteLock` 底层为什么几乎全长在一个叫 **AQS** 的类上？（逐行拆透 `state` + CLH 双向队列 + `LockSupport.park/unpark`）
> - 公平锁到底比非公平锁慢多少？（本机 JDK 25 实跑相差 **118 倍**！）
> - 为什么阿里巴巴手册严禁 `Executors.newFixedThreadPool`？`ThreadPoolExecutor` 怎么用一个 `AtomicInteger ctl` 同时装下运行状态和线程数？（实跑位运算与拒绝策略全程追踪）
> - Java 21~25 的虚拟线程到底快在哪？实跑 **10,000 个阻塞 I/O 任务** 对比平台线程池与虚拟线程，并现场验证 **JEP 491** 彻底解除 `synchronized` pinning！

## 0. 没有 AQS 和线程池，写高并发服务会多崩溃？

上一篇我们拿到了 `CAS` 和 `volatile` 两块原木，也学会了 `synchronized`。但真到了写大型业务服务时，你马上会撞上两堵墙：

**第一堵墙是“同步工具不够用”**：`synchronized` 很省心，可它**抢不到锁就只能死等**（不能设置“等 50ms 拿不到就放弃”、不能被中断退出、不能建两个独立等待室分别唤醒“生产者”和“消费者”、更没法做成“允许 5 个人同时进”的限流器）。如果自己手写各种锁，难道每种锁都要重新写一套“抢不到就排队 → 挂起线程 → 释放时精准叫醒队头”的苦力代码吗？**Doug Lea 大神说：不用！把排队骨架抽出来写一次，叫 AQS。**

**第二堵墙是“线程开不起、管不住”**：每来一个 HTTP 请求就 `new Thread().start()`？Java 默认一个平台线程栈约 **1MB**，瞬间涌来 5000 个请求就吃光 5GB 内存，线程创建销毁和内核上下文切换直接把 CPU 烧化。于是大家把固定数量的线程养起来循环复用，发明了 **线程池（ThreadPoolExecutor）**——可很快又发现，哪怕开了 200 个平台线程，一旦下游数据库抖动，200 个线程**全部卡在干等网络回包上**，第 201 个请求只能干瞪眼超时。直到 **Java 21~25 虚拟线程（Virtual Thread）** 登场，把“等待 I/O 的成本”从 MB 级 OS 线程降到了 KB 级用户态协程，才真正捅破了这层天花板。

一句话记住本篇的进化主线：**AQS 解决“抢不到锁怎么体面排队”（同步框架）→ 线程池解决“线程怎么复用和限流防爆”（OS 资源池化）→ 虚拟线程解决“高 I/O 并发怎么榨干每一颗 CPU 核”（M:N 调度革命）。**

## 1. 第一步直觉推演：如果让你自己造一把 `ReentrantLock`

假设你手里只有上一篇学的三样原语：`volatile int state`、`CAS`、`LockSupport.park() / unpark(thread)`。怎么造一把**可重入互斥锁**？

1. **最笨方案（纯自旋）**：大家疯抢 `compareAndSetState(0, 1)`，没抢到的就写个 `while (!cas(0, 1)) {}` 原地死等。
   - **致命缺陷**：抢锁的人要干 20ms 活，没抢到的 50 个线程原地狂转 20ms，CPU 直接烧到 100%，干正事的线程反而被抢走了时间片！
2. **聪明进化（抢不到就去排队睡觉）**：
   - 谁抢到了就把 `state` 改成 `1`，记下 `exclusiveOwnerThread = 当前线程`。
   - **可重入怎么实现？** 如果又是自己回来抢锁，发现 `owner == 当前线程`，直接把 `state` 加 `1`（变成 `2`、`3`……）放行；解锁时减 `1`，只有减到 **`0`** 才真正放锁！
   - 没抢到的线程怎么办？**别自旋烧 CPU 了！** 把自己包装成一个**节点（Node）**，用 CAS 尾插法挂进一条**双向链表队列（CLH 变体**——由 Craig、Landin、Hagersten 三位发明者首字母命名的排队自旋锁，Doug Lea 将其改造成了可休眠唤醒的阻塞队列） 的尾巴，然后调 `LockSupport.park(this)` 安安心心睡觉（让出 CPU）！
   - 等持锁线程干完活放锁，把 `state` 归零后，顺手戳一下**队列里排在最前面的那个节点**——调 `LockSupport.unpark(next.waiter)` 把它叫醒起来抢锁！

恭喜你，**你在 10 行脑海推演里，已经把 Java 并发包灵魂 `AbstractQueuedSynchronizer`（AQS）重新发明了一遍！**

## 2. 现代核心原理深度解剖

### 2.1 AQS 核心结构与源码逐行解剖

AQS 的设计美学在于“**模板方法模式**”：AQS 自己包办了所有脏活累活（维护 `state`、CAS 入队、挂起/唤醒、处理中断），只把“**怎么算抢到锁 / 怎么算放掉锁**”这两个钩子方法（`tryAcquire`、`tryRelease` 或共享版的 `tryAcquireShared`、`tryReleaseShared`）留给子类去填！

- **`ReentrantLock`（独占锁）**：`state = 0` 未锁，`state >= 1` 已锁且表示重入次数。
- **`Semaphore`（信号量）**：`state = N` 表示还剩多少张许可证；`acquire` 减 1，`release` 加 1。
- **`CountDownLatch`（倒计时门闩）**：`state = N` 表示还要等几个任务；`countDown()` 减 1，归零时唤醒所有 `await()` 的线程。
- **`ReentrantReadWriteLock`（读写锁）**：更骚！把一个 32 位 `int state` 切两半——**高 16 位存读锁计数，低 16 位存写锁重入次数**，靠一次 CAS 同时管理读写互斥！

<DiagramSlot
  id="java-aqs-01-clh-queue"
  title="AQS 内部全景：volatile state + CLH 双向等待队列 + Condition 条件队列"
  type="内存指针结构图"
  goal="让读者一眼看懂「为什么 head 是个哨兵空节点」「prev/next 双向指针怎么安全入队」以及「Condition.await() 怎么把节点转移到同步队列」"
>

- **整体布局**：左上方画一个醒目方框 `AQS 核心字段`（`volatile int state`、`exclusiveOwnerThread`）；中间横向画一条 **同步队列（CLH 变体，双向链表）**；下方另画一条虚线 **Condition 条件等待队列（单向链表）**。
- **核心元素与标注**：
  - **同步队列**：`head` 指向一个**哑节点/哨兵节点（Dummy Node，当前持锁或刚唤醒的节点，不存有效 waiter）** ⇄ `Node 1 (waiter=T2, 睡觉中)` ⇄ `Node 2 (waiter=T3, 睡觉中)` ← `tail`。每个节点标注 `prev`、`next`、`waiter`、`status`（注：JDK 8 叫 `waitStatus`，JDK 17~25 重构后简化为 `status` 位标志：`WAITING=1`, `CANCELLED=0x80000000`, `COND=2`）。
  - **Condition 队列**：`firstWaiter` → `ConditionNode(T4)` → `ConditionNode(T5)` ← `lastWaiter`。
- **关键流向与高亮**：
  - ① **入队**：新线程 T6 CAS 争抢 `tail` 失败，从尾插入并 `park()`；
  - ② **唤醒**：持锁线程放锁归零 `state`，从 `head.next` 找到第一个未取消节点 `unpark(T2)`（若 `next` 因并发入队竞态暂时为 `null`，则**从 `tail` 往前顺着 `prev` 扫**——这是超经典面试追问！）；
  - ③ **`signal()` 转移**：绿色弯箭头将 `ConditionNode(T4)` 从条件队列摘下，尾插转移到同步队列重新排队抢锁。

</DiagramSlot>

下面我们直接看 **浓缩自现代 OpenJDK（JDK 17~25）`AbstractQueuedSynchronizer` 与 `ReentrantLock` 的核心源码骨架**（逐行白话注释，克制精准；并标注与早期 JDK 8 命名的细微差异）：

```java
// 1. 入口模板：独占模式获取锁（JDK 17~25 核心流程）
public final void acquire(int arg) {
    // ① 先调子类实现的 tryAcquire：抢到了就直接返回，根本不进队列！
    if (!tryAcquire(arg))
        // ② 抢不到才进入 acquire() 内部循环：创建 ExclusiveNode -> CAS 尾插 -> park 挂起
        acquire(null, arg, false, false, false, 0L); // 后4参依次为: 非共享(独占)/不可中断/不超时/0纳秒
}

// 2. 独占锁释放模板
public final boolean release(int arg) {
    // ① 调子类 tryRelease（例如 ReentrantLock 把 state 减 arg，若减到 0 则清空 owner 返回 true）
    if (tryRelease(arg)) {
        // ② 锁已彻底释放，叫醒同步队列里 head 后面第一个还在等待的有效节点
        signalNext(head);
        return true;
    }
    return false;
}

// 3. 公平 vs 非公平的唯一差别（浓缩自 ReentrantLock）：
final boolean nonfairTryAcquire(int acquires) {
    int c = getState();
    if (c == 0) {
        // 【非公平插队点！】根本不看队列里有没有人排着队，直接上去 CAS 偷锁！
        if (compareAndSetState(0, acquires)) {
            setExclusiveOwnerThread(Thread.currentThread());
            return true;
        }
    } else if (Thread.currentThread() == getExclusiveOwnerThread()) {
        setState(c + acquires); // 可重入：state++
        return true;
    }
    return false;
}

// 公平锁（FairSync.tryAcquire）只多了这一个判断：!hasQueuedPredecessors()
// -> 只有“队列为空”或“队头下一个恰好是我自己”时，才允许 CAS 抢锁！
```

这里藏着**两个 社招进阶必考的灵魂细节**：
1. **为什么 `unpark` 查找后继节点时，常常要从 `tail` 往回顺着 `prev` 扫，而不是顺着 `next` 往后走？**
   看 CAS 尾插法入队那三步：`node.prev = oldTail;` → `CAS(tail, oldTail, node);` → `oldTail.next = node;`！**注意第 2 步和第 3 步不是原子的！** 如果线程刚做完第 2 步（`tail` 已经指向新节点，`node.prev` 已经绝对稳固可靠），CPU 还没来得及执行第 3 步（`oldTail.next` 暂时还是 `null`！），恰好这时持锁线程释放锁顺着 `next` 往后找——直接就漏掉了这个新节点！所以 AQS **宁可从 `tail` 沿着绝对可靠的 `prev` 指针往前倒推找最靠近 `head` 的有效节点**，绝不丢唤醒！
2. **注意 JDK 8 和 JDK 17~25 的源码差异**：很多背老八股的人只会念 `Node.SIGNAL = -1`、`addWaiter`、`enq`、`acquireQueued`（那是 JDK 8 写法）。在 **JDK 17~25** 中，Doug Lea 重构精简了 AQS：`Node` 被拆成了 `ExclusiveNode` / `SharedNode` / `ConditionNode` 子类，状态字简化成正数位标志 `WAITING = 1`、`COND = 2`、`CANCELLED = 0x80000000`，主循环也统一收敛进了 `acquire(...)` 方法。但**底层核心思想（`state` + `CAS` + 尾插 `prev` 稳固 + `park`/`unpark`）二十年没变！**

### 2.2 跟着我跑一遍（实验一）：公平锁真的比非公平锁慢这么多？

很多人听说“默认非公平锁吞吐量更高”，但到底高多少？我们在 [`labs/java/concurrency/FairVsNonFairDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/concurrency/FairVsNonFairDemo.java) 里开了 4 个线程，各抢锁累加 20 万次（共 80 万次）。

```bash
javac -encoding UTF-8 labs/java/concurrency/FairVsNonFairDemo.java
java -cp labs/java/concurrency FairVsNonFairDemo
```

本机 **JDK 25.0.5.1** 真实实跑输出：

```text
=== Non-fair ReentrantLock (default) ===
isFair=false | count=800000 | elapsed=93 ms

=== Fair ReentrantLock(true) ===
isFair=true  | count=800000 | elapsed=11048 ms
```

**93 毫秒 vs 11,048 毫秒——整整差了 118 倍！！**
为什么会恐怖成这样？因为非公平锁里，刚放完锁的线程正处于 CPU 热点态，立刻就能顺手再抢一次锁继续干活，**省下了海量的操作系统线程 `park/unpark` 挂起唤醒切换**；而公平锁每执行完一次极短的 `shared[0]++`，哪怕自己手里还热乎着，也必须乖乖滚到队尾去睡觉、再花数微秒把排在前面的线程叫醒——**99.9% 的时间全浪费在了来回切换线程上！** 所以除非业务强要求绝对先来后到（且每次持锁耗时较长），工程上永远默认用**非公平锁**。

<DiagramSlot
  id="java-aqs-02-fair-vs-nonfair"
  title="非公平锁为何吞吐量碾压公平锁（实测 93ms vs 11048ms）"
  type="双轨时序对比图"
  goal="一眼看懂「刚唤醒的线程有唤醒延迟」导致的 CPU 空窗期，彻底记住为什么 ReentrantLock 默认非公平"
>

- **整体布局**：上下两轨时间轴，每轨画 `Thread A`（刚释放锁）与 `Thread B`（在队列头部沉睡）。
- **核心元素与标注**：
  - **上轨（非公平锁，93ms）**：T1 释放锁顺手 `unpark(B)` → 在 OS 把 B 从睡眠叫醒的几微秒空隙里，热乎乎的 T3/T1 直接“插队”抢走锁干完 10 次极短任务 → **CPU 全程绿色满载，零浪费！**（旁注缺点：极端情况下排队者可能短暂饥饿。）
  - **下轨（公平锁，11048ms）**：T1 释放锁后绝不准插队，哪怕 T1 醒着空闲也只能排到队尾睡觉 → CPU 干等 OS 唤醒 B（标红灰色空窗块「上下文切换耗时远超临界区本身！」）→ B 干完几纳秒又叫醒 C……
- **关键流向与高亮**：右下角总结框标注「实测 JDK 25 / 4 线程×20 万次累加：非公平 93ms，公平 11048ms（慢 118 倍）」。

</DiagramSlot>

### 2.3 `ThreadPoolExecutor` 源码与 `ctl` 32 位魔法

接下来把视野放大到任务调度：**`ThreadPoolExecutor`** 是 Java 后端面试出现频率 Top 3 的超级大怪。先记住它的 **7 大核心参数**：
1. `corePoolSize`：核心线程数（常驻正式工，默认干完活不辞退）
2. `maximumPoolSize`：最大线程数（正式工 + 临时外包工上限）
3. `keepAliveTime` + `unit`：临时工空闲多久后裁员
4. `workQueue`：任务等待队列（`ArrayBlockingQueue`、`LinkedBlockingQueue`、`SynchronousQueue` 等）
5. `threadFactory`：造线程的工厂（**强烈建议给线程起有意义的业务名字！** 排查 `jstack` 救命用）
6. `handler`：拒绝策略（正式工+队列+临时工全爆满怎么办：`AbortPolicy` 抛异常默认 / `CallerRunsPolicy` 让提交者自己干实现天然背压 / `DiscardPolicy` 静默丢 / `DiscardOldestPolicy` 踢掉队头老任务）

#### 核心绝活：为什么 Doug Lea 要把状态和线程数塞进**同一个** `AtomicInteger ctl`？

想一个并发问题：线程池同时维护“运行状态 `runState`”和“工作线程数 `workerCount`”。如果分成两个独立变量，在并发提交任务和调 `shutdown()` 的瞬间，你需要**同时**判断状态和修改数量——那就只能加把大锁！Doug Lea 嫌慢，直接把 **一个 32 位 `int` 劈成两半**，用一次无锁 CAS 同时原子更新状态和人数：

```java
// 浓缩自 java.util.concurrent.ThreadPoolExecutor 核心位运算源码
private final AtomicInteger ctl = new AtomicInteger(ctlOf(RUNNING, 0));
private static final int COUNT_BITS = Integer.SIZE - 3;        // 29：低 29 位存线程数
private static final int COUNT_MASK = (1 << COUNT_BITS) - 1;   // 0x1FFFFFFF（上限约 5.36 亿）

// 高 3 位存 5 种生命周期状态（巧妙利用负数补码：从小到大严格有序！）
private static final int RUNNING    = -1 << COUNT_BITS; // 高3位 111：接单并处理队列
private static final int SHUTDOWN   =  0 << COUNT_BITS; // 高3位 000：不接新单，处理完队列里的
private static final int STOP       =  1 << COUNT_BITS; // 高3位 001：不接新单、清空队列、中断运行中
private static final int TIDYING    =  2 << COUNT_BITS; // 高3位 010：任务归零，即将调 terminated()
private static final int TERMINATED =  3 << COUNT_BITS; // 高3位 011：彻底寿终正寝

private static int runStateOf(int c)     { return c & ~COUNT_MASK; } // 抹掉低 29 位，只留高 3 位
private static int workerCountOf(int c)  { return c & COUNT_MASK;  } // 抹掉高 3 位，只留低 29 位
private static int ctlOf(int rs, int wc) { return rs | wc;         } // 按位或拼成一个 int
```

注意这个绝妙的设计：**`RUNNING < SHUTDOWN < STOP < TIDYING < TERMINATED`**！判断线程池是否还在运行，连位掩码都不需要，直接一行 **`if (c < SHUTDOWN)`** 就能搞定，快到极致！

<DiagramSlot
  id="java-aqs-03-tpe-ctl-bits"
  title="ThreadPoolExecutor 的 ctl 32 位内存布局与 5 态单向跃迁"
  type="位布局与状态机组合图"
  goal="一口气看懂「为什么 1 个 int 能同时防并发错乱」和「shutdown vs shutdownNow 到底差在哪」"
>

- **整体布局**：上半部分画一条 32 格横向比特条（左侧 3 格橙色 `runState`，右侧 29 格蓝色 `workerCount`）；下半部分画 5 个圆角状态节点从左向右单向箭头流转。
- **核心元素与标注**：
  - **比特条示例**：展示 `RUNNING(workers=3)` → `111_00000000000000000000000000011` (`0xE0000003`, 十进制 `-536870909`)；旁标 `COUNT_MASK = 0x1FFFFFFF (最大 536,870,911 线程)`。
  - **五态跃迁**：`RUNNING` —(`shutdown()`)→ `SHUTDOWN`（不收新任务、**干完队列**）—(队列空且 worker=0)→ `TIDYING` —(`terminated()` 钩子结束)→ `TERMINATED`；另画一条红线 `RUNNING / SHUTDOWN` —(`shutdownNow()`)→ `STOP`（不收新任务、**丢弃队列、interrupt 线程**）—(worker=0)→ `TIDYING`。
- **关键流向与高亮**：状态只允许**从左到右单向递增**，永远不会回退（`RUNNING < SHUTDOWN < STOP < TIDYING < TERMINATED`）。

</DiagramSlot>

#### 接单流水线（90% 初学者会记错顺序！）

新任务调用 `execute(task)` 提交进来，顺序铁律是：**先满核心 → 再塞队列 → 再雇临时工 → 最后拒绝**！（注意：**队列没满之前，绝不会去创建临时工线程！**）

<DiagramSlot
  id="java-aqs-04-tpe-admission"
  title="线程池 execute() 任务接纳四步流水线（先队列、再扩容！）"
  type="决策流程图"
  goal="彻底破除「超过 corePoolSize 就立刻创建非核心线程」的经典误解，并看清 Tomcat 等 IO 线程池为何要反过来魔改队列"
>

- **整体布局**：从左到右四个菱形判断关口，下方挂出口动作框。
- **核心元素与标注**：
  - 关口 ① `workerCount < corePoolSize`？ → 是：创建**核心线程**立刻执行。
  - 关口 ② 否 → `workQueue.offer(task)` 塞进等待队列成功？ → 是：入队排队（顺带二次校验状态防并发 `shutdown`）。
  - 关口 ③ 队列满！ → `workerCount < maximumPoolSize`？ → 是：创建**非核心临时工**立刻执行**刚进来的这个新任务**（注意不是队头那个！）。
  - 关口 ④ 临时工也满！ → 执行 **`RejectedExecutionHandler` 拒绝策略**（标出 4 种策略气泡）。
- **关键流向与高亮**：在关口 ② 下方标红醒目警告：「如果错用了默认 `Integer.MAX_VALUE` 无界队列（如 `newFixedThreadPool`），关口 ② 永远返回 true，导致 `maximumPoolSize` 和拒绝策略**形同虚设**，流量洪峰下直接把堆内存塞到 **OOM**！」。

</DiagramSlot>

### 2.4 跟着我跑一遍（实验二）：实测 `ctl` 位运算与 10 个任务入池/拒绝全程

运行 [`labs/java/concurrency/CtlAndPoolDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/concurrency/CtlAndPoolDemo.java)（配置 `core=2, max=4, queue=2`，最多同时接纳 `4 + 2 = 6` 个任务，一次灌入 10 个 300ms 任务）：

```bash
javac -encoding UTF-8 labs/java/concurrency/CtlAndPoolDemo.java
java -cp labs/java/concurrency CtlAndPoolDemo
```

本机 **JDK 25.0.5.1** 真实实跑输出：

```text
=== 1. ThreadPoolExecutor ctl (32-bit) layout ===
COUNT_BITS = 29, COUNT_MASK = 0x1FFFFFFF (536870911)
RUNNING    (workers=0): ctl= -536870912 | hex=0xE0000000 | bin=111_00000000000000000000000000000 | decoded=(RUNNING, 0)
RUNNING    (workers=3): ctl= -536870909 | hex=0xE0000003 | bin=111_00000000000000000000000000011 | decoded=(RUNNING, 3)
SHUTDOWN   (workers=2): ctl=          2 | hex=0x00000002 | bin=000_00000000000000000000000000010 | decoded=(SHUTDOWN, 2)
STOP       (workers=0): ctl=  536870912 | hex=0x20000000 | bin=001_00000000000000000000000000000 | decoded=(STOP, 0)
TIDYING    (workers=0): ctl= 1073741824 | hex=0x40000000 | bin=010_00000000000000000000000000000 | decoded=(TIDYING, 0)
TERMINATED (workers=0): ctl= 1610612736 | hex=0x60000000 | bin=011_00000000000000000000000000000 | decoded=(TERMINATED, 0)

=== 2. Live ThreadPoolExecutor admission & rejection trace ===
[SUBMIT] task-01 | poolSize=1, active=1, queued=0
[SUBMIT] task-02 | poolSize=2, active=2, queued=0
[SUBMIT] task-03 | poolSize=2, active=2, queued=1
[SUBMIT] task-04 | poolSize=2, active=2, queued=2
[RUN] task-01 on demo-worker-1 (poolSize=2, queued=2)
[SUBMIT] task-05 | poolSize=3, active=3, queued=2
[RUN] task-02 on demo-worker-2 (poolSize=3, queued=2)
[SUBMIT] task-06 | poolSize=4, active=4, queued=2
[REJECTED] task-07 | poolSize=4, active=4, queued=2, completed=0
[SUBMIT] task-07 | poolSize=4, active=4, queued=2
[RUN] task-05 on demo-worker-3 (poolSize=4, queued=2)
[REJECTED] task-08 | poolSize=4, active=4, queued=2, completed=0
[SUBMIT] task-08 | poolSize=4, active=4, queued=2
[REJECTED] task-09 | poolSize=4, active=4, queued=2, completed=0
[SUBMIT] task-09 | poolSize=4, active=4, queued=2
[REJECTED] task-10 | poolSize=4, active=4, queued=2, completed=0
[SUBMIT] task-10 | poolSize=4, active=4, queued=2
[RUN] task-06 on demo-worker-4 (poolSize=4, queued=2)
[STATE] after shutdown(): isShutdown=true, isTerminated=false
[RUN] task-03 on demo-worker-1 (poolSize=4, queued=1)
[RUN] task-04 on demo-worker-2 (poolSize=4, queued=0)
[STATE] after awaitTermination=true: isTerminated=true, completed=6
```

**看日志里那段极其反直觉但 100% 真实的细节！**
- `task-01`、`task-02`：拉起核心线程 `demo-worker-1`、`demo-worker-2`（`poolSize=2`）。
- `task-03`、`task-04`：**没开新线程**，老老实实排队（`queued=1 → 2`）。
- `task-05`、`task-06`：队列满了，才雇起临时工 `demo-worker-3`、`demo-worker-4`，**插队直接跑新进来的 `task-05`、`task-06`**！而排在队列里的 `task-03`、`task-04`，反而是等 `demo-worker-1`/`2` 空下来后才执行！
- `task-07 ~ 10`：全满，当场触发拒绝策略；最后调完 `shutdown()`，立刻进入 `isShutdown=true`（不接新单但还没死透 `isTerminated=false`），等排队的 `task-03`、`task-04` 全跑完（`completed=6`），才真正变成 `isTerminated=true`！

### 2.5 Java 21~25 虚拟线程革命：告别“一请求一平台线程”的枷锁

传统平台线程是 **1:1** 映射操作系统线程（栈约 1MB）。如果一台 16 核服务器要同时扛 10,000 个阻塞调下游 API（每个耗时 50ms）的请求，开 10,000 个平台线程光栈就吃掉约 10GB 内存；只开 200 个平台线程池，每批只能同时等 200 个，10,000 ÷ 200 × 50ms ≈ **至少 2.5 秒**！

**虚拟线程（Virtual Thread，JEP 444，Java 21 正式发布）** 采用 **M:N 调度模型**：由 JVM 在**用户态**自己维护一个轻到极致（初始堆上栈仅数百字节~几 KB，按需扩缩）的虚拟线程，底层只挂载到少量 **载体线程（Carrier Thread，默认 `ForkJoinPool` 等于 CPU 核数）** 上运行。
- 当虚拟线程遇到 `Thread.sleep`、JDBC/Socket 阻塞 I/O 或 `LockSupport.park` 时，JVM **瞬间把它“卸载（Unmount）”**——把当前调用栈帧存成堆里的一个轻量 `Continuation` 对象，释放出底层的载体线程立刻去跑下一个就绪的虚拟线程！
- 当 50ms 到期或网卡数据抵达时，JVM 再把它重新“**挂载（Mount）**”到任意一颗空闲载体线程上接着往下跑！

**更重磅的 JDK 24/25 里程碑 —— JEP 491（解除 `synchronized` Pinning！）**：
在早期的 Java 21 里，如果虚拟线程在 **`synchronized` 块里面** 做了阻塞 I/O，它会“钉死（Pin）”底层的载体线程，导致载体线程既不能干别的、又只能干等！老文章当年都会警告“用虚拟线程就把 `synchronized` 全改成 `ReentrantLock`”。但在 **JDK 24（JEP 491）及 JDK 25 LTS** 里，JVM 彻底重写了监视器挂起逻辑，**虚拟线程即使在 `synchronized` 内部阻塞也能优雅卸载，不再 pin 住载体线程！**（仅剩下极少数调用 JNI 本地方法等边界情况还会 pin。）

<DiagramSlot
  id="java-aqs-05-virtual-thread-mount"
  title="Java 25 虚拟线程 Mount / Unmount 原理与 JEP 491 解除 pinning"
  type="架构与动态卸载对比图"
  goal="彻底看透「为什么 10,000 个阻塞任务只用到 16 个 OS 线程，而且 300ms 就全跑完」以及 JEP 491 到底修好了什么"
>

- **整体布局**：上层画「Java 堆内存中的海量虚拟线程池（`VT#1 .. VT#10000`，标注“Continuation 栈快照，仅几 KB”）」，中层画「JDK ForkJoinPool 调度器（等于 16 个 CPU 核）」，下层画「16 个 OS 载体线程（Carrier Threads）」。
- **核心元素与标注**：
  - ① `VT#1` 挂载（Mount）到 `Carrier-0` 执行业务代码；
  - ② 遇到 `sleep(50ms)` / Socket 读 / **甚至 `synchronized` 内阻塞（标绿徽章 `JDK 24+ JEP 491!`）**；
  - ③ JVM 触发卸载（Unmount）：将 `VT#1` 的执行栈挂起存放回堆内存，**`Carrier-0` 立刻空出**；
  - ④ `Carrier-0` 花几十纳秒挂上 `VT#2` 继续执行！
- **关键流向与高亮**：右下角对比气泡：`JDK 21 遇 synchronized 阻塞` → 标红「Carrier-0 被钉死（Pinned），2000 个任务排长队耗时数秒！」；`JDK 25 (JEP 491)` → 标绿「正常卸载，2000 个任务实测仅 **85ms**！」

</DiagramSlot>

### 2.6 跟着我跑一遍（实验三）：JDK 25 平台线程池 vs 虚拟线程震撼实测

打开 [`labs/java/concurrency/VirtualThreadVsPlatformDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/concurrency/VirtualThreadVsPlatformDemo.java)：同一台 16 核机器上，一口气提交 **10,000 个 50ms 模拟 I/O 任务**，同时再额外验证 **2,000 个虚拟线程在 `synchronized` 块里 `sleep(50ms)`**！

```bash
javac -encoding UTF-8 labs/java/concurrency/VirtualThreadVsPlatformDemo.java
java -cp labs/java/concurrency VirtualThreadVsPlatformDemo
```

本机 **JDK 25.0.5.1**（16 核）真实实跑输出：

```text
Java Version : 25.0.5.1
CPU Cores    : 16
Tasks        : 10000 x sleep(50ms)

FixedPlatformPool(200)     | elapsed= 2839 ms | peakOsThreads= 207 | distinctExecutors=200
VirtualThreadPerTask       | elapsed=  306 ms | peakOsThreads=  25 | distinctExecutors=16
JEP491 sync+sleep(2000 vt) | elapsed=   85 ms (JDK 21 pinning would take several seconds!)
```

停下来仔细看每一列数字：
1. **`FixedPlatformPool(200)`**：耗光了 **207 个 OS 线程**，整整跑了 **2,839 ms**（接近 3 秒！因为 `10000/200 × 50ms = 2500ms` 再加排队调度损耗）。
2. **`VirtualThreadPerTask`**：**只用了 16 个载体线程**（刚好等于本机 16 颗 CPU 核，峰值 OS 线程仅 25 个含 JVM 系统线程！），**306 ms** 就全部搞定——**速度快了 9.3 倍，OS 线程数少了近 90%！**（你还可以继续把任务数加到 100,000 感受一下虚拟线程的从容！）
3. **`JEP491 sync+sleep(2000 vt)`**：2,000 个虚拟线程全部在 `synchronized` 块里 `sleep(50ms)`——如果在 JDK 21 里，16 个载体线程全被钉死，理论耗时 `2000 / 16 × 50ms = 6,250 ms`；在 **JDK 25** 上，**只用了 85 ms**！这就是实打实的时代红利！

*(注：因为任务数开到 1 万个时，一次性构造 10,000 个虚拟线程对象、调度和定时唤醒本身约有 250ms 的 JVM 预热/吞吐开销；在持续运行预热后的生产 Web 服务器如 Spring Boot 3.2+ 开启 `spring.threads.virtual.enabled=true` 后，收益还会更干净！)*

## 3. 生产环境高频踩坑与排障实战

### 踩坑一：无脑用 `Executors` 静态工厂，线上半夜直接 OOM！
- `Executors.newFixedThreadPool(n)` / `newSingleThreadExecutor()`：底层硬编码了 **`new LinkedBlockingQueue<>()`（容量 `Integer.MAX_VALUE` = 21 亿！）**。下游数据库变慢时，请求全堆在内存队列里，分分钟 `OutOfMemoryError: Java heap space`。
- `Executors.newCachedThreadPool()`：底层硬编码了 **`maximumPoolSize = Integer.MAX_VALUE`**！遇到突发流量洪峰，疯狂创建成千上万个 OS 线程，直接把机器内存和线程表打爆（`unable to create native thread`）。
- **铁律**：生产代码一律显式 `new ThreadPoolExecutor(...)` 手填有界队列、合理上限、**带业务语义的 `ThreadFactory` 线程名**、明确拒绝策略（并把拒绝计数上报 Prometheus 告警！）。

### 踩坑二：线程池复用线程 + `ThreadLocal` 不 `remove()` = 串联用户数据/内存泄漏！
Web 容器和线程池里的线程是**循环复用**的。请求 A 把 `userContext.set(userA)` 塞进了当前线程的 `ThreadLocal` 却忘了在 `finally` 里调 `userContext.remove()`；下一个请求 B 碰巧被分配到同一个线程，一读上下文直接看到了 **用户 A 的身份和订单**——这可是最严重的 P0 越权资损事故！同时长期强引用大对象还会导致静默内存泄漏（`ThreadLocalMap` 只对 Key 是弱引用，对 Value 依然是强引用！）。

### 踩坑三：父子任务共用同一个线程池 = 饥饿死锁（Thread Pool Starvation Deadlock）！
假设线程池只有 4 个线程。4 个外层任务各自占据 1 个线程，同时往**同一个线程池**提交子任务并调用 `future.get()` 阻塞等结果——子任务全憋在队列里等着父任务腾出线程，父任务全卡在 `get()` 上等着子任务跑完，**四个人大眼瞪小眼永远死锁**（且 `jstack` 还不会报告经典 Monitor Deadlock，极难排查！）。**铁律**：不同层级、不同业务域、快慢悬殊的 I/O 任务必须**隔离独立线程池**（仓壁隔离原则 Bulkhead）。

### 踩坑四：`submit()` 吞掉了异常！
用 `executor.execute(r)` 抛出未捕获异常会直接打到 stderr/UncaughtExceptionHandler；但用 **`executor.submit(r)`** 时，异常会被打包吞进返回的 **`Future` 对象**里！如果你调了 `submit` 却从来没调 `future.get()`，线上报错会**悄无声息彻底蒸发**，查日志查到怀疑人生！

### 踩坑五：把虚拟线程也塞进“固定大小线程池”里“池化”！
**大错特错！** 平台线程要池化，是因为创建它极贵（1MB 栈 + 系统调用）；虚拟线程创建只要不到 1 微秒、占几 KB，用完直接让 GC 回收！**正确姿势是“一个任务一个新虚拟线程”**（`Executors.newVirtualThreadPerTaskExecutor()`）；如果你真正想限制同时打向下游数据库的并发数（保护 DB 连接池别被 10 万个虚拟线程冲垮），应该用的是 **`Semaphore`（限流许可）**，而不是池化虚拟线程！

## 4. 选型权衡（Trade-off）与生产实战视角

### 4.1 线程池大小怎么配？（别再死背“N+1 / 2N”教条了！）

教科书上的经验公式只能当**压测起点**，绝不能当最终答案：
- **CPU 密集型**（加密、压缩、图像处理、本地计算）：线程太多只会徒增上下文切换 → 起点设为 **`CPU 核数` 或 `CPU 核数 + 1`**。
- **I/O 密集型**（调 RPC、查 DB、读写 Redis）：线程大多数时间在等网络 → 经典利特尔法则推算起点 **`N_cpu × (1 + 等待时间 / 计算时间)`**（例如 8 核机器每次请求算 5ms、等 DB 45ms，理论上限约 `8 × 10 = 80`）。
- **进阶实战的真实答案**：公式算出来的永远只是毛估，真生产里一台机器还跑着 GC 线程、Netty I/O 线程、多个微服务线程池，且下游连接池有上限。正确做法是**按公式设初始值 → 上压测看 QPS 拐点、P99 延迟和 CPU 利用率 → 结合动态配置中心（Nacos/Apollo）支持运行时热调整参数，同时监控队列堆积深度与拒绝次数！**

### 4.2 `synchronized` vs `ReentrantLock` vs 虚拟线程

<DiagramSlot
  id="java-aqs-06-concurrency-decision"
  title="Java 并发选型决策树：什么时候用虚拟线程、平台线程池、AQS 还是 Semaphore"
  type="决策树架构图"
  goal="帮工程师在面对具体业务场景时 5 秒选出最现代、最稳妥的并发模型，不盲目炫技"
>

- **整体布局**：自顶向下分叉，按「任务类型 → 协调需求 → 推荐方案」三层展开。
- **核心元素与标注**：
  - **分支 A（高并发 I/O 阻塞型，如 Web 接口/微服务聚合/爬虫，JDK 21~25）** → 首选 **虚拟线程**（Spring Boot 3.2+ 开启 `spring.threads.virtual.enabled=true`）；旁注黄色气泡「下游 DB/API 需要并发保护？**叠一层 `Semaphore` 限流**，不要池化虚拟线程！」「若含重度 JNI/老旧 native 库调用需注意 pinning 监控」。
  - **分支 B（纯 CPU 密集计算，如音视频转码/风控模型推理）** → 虚拟线程**毫无提速**！继续用 **有界平台线程池**（线程数 ≈ CPU 核数）。
  - **分支 C（临界区互斥保护）** → 简单短逻辑用 `synchronized`（JDK 25 已不 pin 虚拟线程）；需超时 `tryLock`、可中断、多 `Condition` 或公平调度时选 `ReentrantLock`；读多写极少且能容忍复杂性时选 `StampedLock` / 读写锁。
- **关键流向与高亮**：底部标红警示「凡涉及跨 Pod/多实例共享状态，上述 JVM 锁全部失效 → 转向数据库条件更新 / Redis 分布式锁」。

</DiagramSlot>

*(选锁补充：上文决策图分支 C 里提到的 **`StampedLock`** 是 JDK 8 引入的读写锁进阶版——它支持**乐观读**（读数据时完全不加锁，读完只校验一下版本号“邮戳”期间有没有人写过），在读多写极少场景下比 `ReentrantReadWriteLock` 吞吐量高得多；但它有一个致命陷阱：**不支持可重入**（同一线程连续加两次写锁会直接把自己锁死）也不支持 `Condition`，只适合临界区逻辑非常简单的场景。)*

*(另外注意一个虚拟线程的冷门深水区坑：因为每个虚拟线程都很短命且数量高达十万级，**绝对不要往虚拟线程的 `ThreadLocal` 里缓存重量级大对象**（如数据库连接、巨大的 `SimpleDateFormat` 或复用 `byte[]` 缓冲池），否则 10 万个虚拟线程就会克隆 10 万份大缓存直接撑爆堆内存！在 Java 25 里，官方更推荐用全新的 **`ScopedValue`（作用域值，JEP 506 正式版）** 来替代只读上下文传递的 `ThreadLocal`！)*

<DiagramSlot
  id="java-aqs-07-threadlocal-vs-scopedvalue"
  title="Virtual Thread 时代隐患：ThreadLocal 大缓存爆炸 vs ScopedValue"
  type="左右对比内存图"
  goal="讲清为什么 10 万虚拟线程不能乱用 ThreadLocal，顺带展示 JDK 25 正式落地的 ScopedValue 亮点"
>

- **整体布局**：左栏红框 `ThreadLocal`（10 万份可变的重型 Map 挂在每个虚拟线程上 + 忘记 remove 内存泄漏），右栏绿框 `ScopedValue`（不可变引用、严格绑定执行作用域、结构化并发下零拷贝共享给子任务）。
- **核心元素与标注**：左栏标注「可变、无界生命周期、需手动 `remove()`、高数量虚拟线程内存放大风险」；右栏标注「不可变、自动随 `run()` 结束销毁、子虚拟线程零复制继承」。
- **关键流向与高亮**：右上角贴标签 `JDK 25 LTS 正式特性 (JEP 506)`。

</DiagramSlot>

## 5. 常见追问

- **第 1 问（`Lv1 校招`）**：说说 AQS 是什么？哪些常用并发类基于它？
  - **自然回答**：AQS 是 `java.util.concurrent.locks` 的同步框架底座，用模板方法把“状态管理和排队挂起唤醒”统一封装好——内部核心是一个 `volatile int state` + 一条 **CLH 双向等待队列** + `LockSupport.park/unpark`。子类只需定义 `tryAcquire`/`tryRelease`（或共享版）就能造出各种神器：`ReentrantLock`（独占重入）、`Semaphore`（剩余许可）、`CountDownLatch`（归零放行）、`ReentrantReadWriteLock`（高 16 位读低 16 位写）。

- **第 2 问（`Lv2 社招`）**：追问底层：为什么 `ReentrantLock` 默认非公平？AQS 唤醒节点时为什么要从 `tail` 往回找？
  - **自然回答**：先摆数据：“公平锁每次都必须严格按队列先后 wake-up 交接，线程频繁 `park/unpark` 切换——我本机 JDK 25 实测 4 线程×20 万次累加，非公平只要 **93ms**，公平飙到 **11,048ms**（慢了 118 倍）！非公平锁利用线程刚唤醒的空隙允许插队，最大化 CPU 利用率。”再补链表竞态：“CAS 入队是先设 `node.prev = oldTail`，再 `CAS(tail)`，最后才设 `oldTail.next = node`——后两步非原子，如果正好卡在中间，顺着 `next` 往后找会漏掉新节点，所以 AQS 宁可从 `tail` 沿着绝对可靠的 `prev` 指针往前扫！”

- **第 3 问（`Lv2 社招`）**：`ThreadPoolExecutor` 的提交顺序和 `ctl` 位运算能画一下吗？为什么不用 `Executors`？
  - **自然回答**：直接报出核心流程：`core → queue → max → reject`（强调**队列未满不会开临时工**），讲清 `ctl` 把高 3 位 `runState`（`RUNNING < SHUTDOWN < STOP < TIDYING < TERMINATED`）和低 29 位 `workerCount` 压进一个 `AtomicInteger`，一次 CAS 原子更新状态与线程数。最后点破 `Executors` 陷阱：`newFixedThreadPool` 无界队列导致 `max` 和拒绝策略失效容易 OOM；`newCachedThreadPool` 无限建线程打爆内存。

- **第 4 问（`Lv2~3`）**：线上下游抖动，线程池快被打满了，怎么排查和优雅兜底？
  - **自然回答**：分层回答：① **预防**：按核心/非核心业务做**仓壁隔离**（绝不让慢查拖垮核心下单），显式起业务线程名，配合拒绝策略告警（如非关键用降级、写库防丢结合持久化重试或 `CallerRunsPolicy` 背压）；② **排查**：先看监控指标（活跃线程数、队列长度、拒绝速率）判断是慢 SQL 阻塞还是锁争用，再 `jstack` 看线程卡在哪一行；③ **防坑**：确认没有父子任务同池饥饿死锁、没有 `ThreadLocal` 未清理串号、没有 `submit` 吞异常。

- **第 5 问（`Lv3 资深架构`）**：上了 Java 21/25 虚拟线程后，还要不要线程池？以前大家说的 `synchronized` pinning 问题还在吗？
  - **自然回答**：一针见血讲透本质：“**虚拟线程彻底干掉了 I/O 密集型场景下的平台线程池，但绝不能去池化虚拟线程本身**——应该每任务一个虚拟线程，并发限流改用 **`Semaphore`** 保护下游 DB。对 **CPU 密集计算**（编解码、加解密）虚拟线程没有任何优势，仍要配核数级别的平台线程池。另外一定要补上版本演进：Java 21 确实有 `synchronized` pinning 载体线程的坑，但 **JDK 24（JEP 491）及 JDK 25 LTS 已经彻底解决了这个问题**（我本机实测 2000 个虚拟线程在 `synchronized` 里 `sleep(50ms)` 仅需 **85ms**）；反而更该提醒团队别在十万虚拟线程里塞大对象到 `ThreadLocal`，只读上下文传播优先迁移到 JDK 25 正式版的 `ScopedValue`！”

> **继续往下读**：掌握了线程和并发引擎，接下来我们上到日常业务开发最常打交道的框架应用层——完整串联一次 HTTP 请求从 Tomcat、Filter、DispatcherServlet、Interceptor、AOP 到 MyBatis 落库的全链路：[Spring Boot 3 开发实战与 Web MVC 请求全链路](/02-backend/java/11-springboot3-mvc-and-mybatis)！
