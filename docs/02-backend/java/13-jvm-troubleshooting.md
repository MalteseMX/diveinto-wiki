---
title: Java 生产排障实战：现场制造并定位 CPU 飙高、死锁与 OOM
description: 告别纸上谈兵！在 JDK 25 亲手制造死锁、Heap OOM 泄漏与 CPU 100% 死循环，实跑 jstack、jstat、jcmd、jmap 并逐行解读真实终端输出，同时掌握线上止血 SOP 与 JFR/Arthas 进阶排查。
---

# Java 生产排障实战：现场制造并定位 CPU 飙高、死锁与 OOM

> **阅读梯度**：`Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [JVM 运行时内存与对象布局](/02-backend/java/07-jvm-memory-and-object-layout)、[JVM 垃圾回收从零推演到 ZGC](/02-backend/java/08-jvm-gc-and-zgc) 与 [AQS 与线程池](/02-backend/java/10-aqs-threadpool-and-virtual-threads)
> **核心内容**：
> - 凌晨 3 点收到 P0 告警，老手第一动作**不是**立刻上去查堆栈，而是做什么？（大厂救命止血 SOP）
> - 亲手跑通 **三大经典故障实验室**：**双线程死锁**、**静态集合内存泄漏 OOM**、**单核 CPU 100% 死循环**，看懂每一行真实的 `jstack` / `jstat` / `jcmd` / `jmap` 输出！
> - **避开生产二次杀伤雷区**：为什么线上千万不要盲目敲 `jmap -histo:live` 或 `jmap -dump:live`？怎么用 `jcmd`、`JFR`（低开销飞行记录器）与 `Arthas` 优雅破案？
> - 实操踩坑彩蛋：**Windows Oracle javapath shim 假 PID 坑**，以及 **JDK 25 在 Windows vs Linux 上 `jstack` 的 `nid` 进制差异**！

## 0. 凌晨 3 点告警炸了，新手和老手差在哪？

假设你是值班后端，半夜手机震动：**“核心下单服务 P99 延迟从 30ms 飙升到 15 秒，Pod CPU 告警 98%，部分节点重启 `OOMKilled`！”**

**新手的典型崩溃动作**：慌张登录机器 → 直接 `kill -9` 重启（**犯罪现场瞬间毁尸灭迹！**），或者上来不看机器负载就狂敲 `jmap -dump:live`（直接触发 Full GC STW，把本来还喘气的半死节点彻底踹进 ICU！）。

**资深实践者的铁血 SOP（止血永远先于破案！）**：
1. **第 1 步（保业务 · 30 秒）**：优先判断影响面。刚发版出的事？立刻**回滚**；个别 Pod 抽风且还有健康副本？先**摘流隔离**（千万留着至少 1 台问题 Pod 的现场别急着杀！）；全站雪崩？优先扩容/限流降级。
2. **第 2 步（留案发现场 · 1 分钟）**：给问题节点拍“三件套快照”——**线程快照 `jstack`**（连续拍 3 次间隔 3 秒，对比动态变化！）、**GC/内存摘要 `jstat -gcutil` + `jcmd GC.class_histogram`**、以及事先配好的 **`-XX:+HeapDumpOnOutOfMemoryError`**（让 JVM 死前自己留遗书，绝不手工抢救式 Dump）。
3. **第 3 步（精准定位 → 修复 → 压测回归）**：按故障症状对号入座——**接口全卡住 CPU 却很低？查死锁 / 锁争用 / 线程池耗尽 / 下游阻塞！CPU 飙满？抓热点线程 `nid`！内存阶梯式爬升最后崩掉？查直方图与 Heap Dump 的 `GC Roots` 引用链！**

<DiagramSlot
  id="java-debug-01-triage-sop"
  title="Java 线上故障黄金排查决策图：止血 → 分诊 → 抓现场 → 破案"
  type="排查决策流程图"
  goal="帮零基础读者建立面对任何线上故障都不慌的系统化肌肉记忆"
>

- **整体布局**：左侧起点「P0 告警触发」，经过顶部绿色横栏「止血优先：摘流 1 台留现场 + 其余回滚/扩容」，向下分出 3 条核心症状排查泳道。
- **核心元素与标注**：
  - **泳道 ① CPU 飙高（90%~100%）**：先看是**业务线程**还是 **GC 线程**！→ 找最吃 CPU 的线程 TID（Linux `top -Hp <pid>` / Windows 进程线程 CPU）→ 映射 `jstack` 的 `nid` → 若是 `GC Thread` / `G1 Conc` 则转入内存/GC 排查，若是业务线程则直接定位死循环/正则回溯/锁自旋代码行！
  - **泳道 ② RT 飙升/卡死，CPU 却很低**：连抓 3 次 `jstack` → 搜 `Found one Java-level deadlock` → 看大量线程是否停在 `BLOCKED`（锁竞争）、`WAITING`（线程池打满/等锁）或 `RUNNABLE (socketRead0)`（下游慢 DB/RPC）。
  - **泳道 ③ 内存暴涨 / OOM / 频繁 Full GC**：`jstat -gcutil` 看老年代回收后是否降不下来 → 先跑 `jcmd <pid> GC.class_histogram`（**提醒：别乱加 `:live` 强触 Full GC！**）→ 离线下载 `hprof` 用 MAT 查 `Dominator Tree` 与 `GC Roots`。
- **关键流向与高亮**：右下方贴红牌警示：「**容器/K8s 环境别忘区分两种 OOM！** Java 堆 `OutOfMemoryError` ≠ Linux 内核 `OOMKilled`（后者是堆外内存/DirectByteBuffer/线程栈/Metaspace 突破容器 cgroup 上限！）」

</DiagramSlot>

## 1. 工具箱现代化升级：别再只会背老古董 `jmap`、`jstack` 了

JDK 7~25 这一路演进下来，官方早把分散的小工具整合进了一把瑞士军刀：**`jcmd`**！

| 排查需求 | 经典老命令 | **现代推荐（JDK 17~25 首选 `jcmd`）** | 线上生产安全提示 |
| :--- | :--- | :--- | :--- |
| 找 Java 进程 PID | `jps -lvm` | `jcmd -l` | 安全，无侵入 |
| 抓取线程快照 / 查死锁 | `jstack <pid>` | `jcmd <pid> Thread.print` | 极短安全点暂停；建议隔 3 秒连抓 3 份 |
| 查看类实例直方图 | `jmap -histo <pid>` | `jcmd <pid> GC.class_histogram` | **⚠️ 绝不轻易加 `:live`！** `:live` 会**强制触发 Full GC STW** |
| 导出堆快照 `hprof` | `jmap -dump:format=b,file=a.hprof <pid>` | `jcmd <pid> GC.heap_dump a.hprof` | 大堆（>8GB）可能停顿几秒~几十秒，务必**先摘流**再导！ |
| 查看 GC 与各区利用率 | `jstat -gcutil <pid> 1000 5` | `jstat -gcutil` / `-Xlog:gc*` | 几乎零开销，最适合长期盯梢 |
| 低开销火焰图级诊断 | 无 | **`jcmd <pid> JFR.start duration=60s filename=rec.jfr`** | **性能损耗通常 < 1%！** 用 JDK Mission Control 打开看 CPU/锁/分配全息图 |

> **本机实操踩坑彩蛋（亲手踩出来的真实经验！）**：
> 在 Windows 上直接用 PATH 里的 `java` 启动进程时，`C:\Program Files\Common Files\Oracle\Java\javapath\java.exe` 只是个**转发壳（shim）**，它背后会再拉起真正的子进程 `C:\Program Files\Java\jdk-25\bin\java.exe`！如果你对着外壳 PID 敲 `jstack`，会报 **`jvm.dll not loaded by target process`** 或 `AttachNotSupportedException: 拒绝访问`。实操时直接用 `jcmd -l` 看真实 PID，或直接调用 JDK 安装目录下的 `bin\java.exe`！

## 2. 实战破案一：双线程死锁（`jstack` 当场人赃俱获）

### 2.1 犯罪现场制造

打开 [`labs/java/troubleshooting/DeadlockLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/troubleshooting/DeadlockLab.java)：模拟最典型的电商并发事故——`worker-order-lock` 先锁订单再等库存；`worker-inventory-lock` 先锁库存再等订单。程序打印真实 PID，并自带 **30 秒安全自动退出定时器**，绝不会忘记清理挂死电脑。

```bash
javac -encoding UTF-8 labs/java/troubleshooting/DeadlockLab.java
"C:\Program Files\Java\jdk-25\bin\java.exe" -cp labs/java/troubleshooting DeadlockLab
```

另开一个终端，对着打印出来的 `PID`（本次实跑是 `29880`）立刻抓堆栈，抓完停掉进程：

```bash
"C:\Program Files\Java\jdk-25\bin\jstack.exe" 29880
```

### 2.2 真实 `jstack` 输出逐行破案（JDK 25.0.5.1 原汁原味）

翻到 `jstack` 输出最末尾，直接给你标好了醒目的案发报告：

```text
"worker-order-lock" #36 [12660] prio=5 os_prio=0 cpu=0.00ms elapsed=2.22s tid=0x00000244ff5d9b30 nid=12660 waiting for monitor entry  [0x00000067dddff000]
   java.lang.Thread.State: BLOCKED (on object monitor)
	at DeadlockLab.lambda$main$1(DeadlockLab.java:28)
	- waiting to lock <0x00000006250557c0> (a java.lang.Object)
	- locked <0x00000006250557b0> (a java.lang.Object)

"worker-inventory-lock" #37 [21236] prio=5 os_prio=0 cpu=0.00ms elapsed=2.22s tid=0x00000244ff5da2f0 nid=21236 waiting for monitor entry  [0x00000067ddeff000]
   java.lang.Thread.State: BLOCKED (on object monitor)
	at DeadlockLab.lambda$main$2(DeadlockLab.java:38)
	- waiting to lock <0x00000006250557b0> (a java.lang.Object)
	- locked <0x00000006250557c0> (a java.lang.Object)

Found one Java-level deadlock:
=============================
"worker-order-lock":
  waiting to lock monitor 0x00000244ff5dc7d0 (object 0x00000006250557c0, a java.lang.Object),
  which is held by "worker-inventory-lock"

"worker-inventory-lock":
  waiting to lock monitor 0x00000244ff5dc8a0 (object 0x00000006250557b0, a java.lang.Object),
  which is held by "worker-order-lock"

Java stack information for the threads listed above:
===================================================
"worker-order-lock":
	at DeadlockLab.lambda$main$1(DeadlockLab.java:28)
	- waiting to lock <0x00000006250557c0> (a java.lang.Object)
	- locked <0x00000006250557b0> (a java.lang.Object)
...
Found 1 deadlock.
```

**逐行教会新手看懂这几行天书**：
- **`"worker-order-lock"`**：**给线程起好名字有多救命！** 如果满屏都是 `Thread-18`、`pool-7-thread-42`，排障效率直接跌十倍。
- **`BLOCKED (on object monitor)`**：线程卡死在抢 `synchronized` 监视器锁的门口（区别于 `WAITING` 等 `Condition`/`wait()`/`join()`，也区别于 `TIMED_WAITING` 睡觉）。
- **`- locked <0x00000006250557b0>`** 和 **`- waiting to lock <0x00000006250557c0>`**：一目了然！甲抱死 `57b0` 要 `57c0`，乙抱死 `57c0` 要 `57b0`！
- **精确行号**：`DeadlockLab.java:28` 和 `DeadlockLab.java:38`，**一秒锁定代码行！**

<DiagramSlot
  id="java-debug-02-deadlock-cycle"
  title="死锁成环可视化：对照 jstack 锁地址 57b0 / 57c0 一秒抓现行"
  type="交叉持锁成环图"
  goal="帮新手秒懂 jstack 里「locked」和「waiting to lock」交叉成环的阅读方法，并掌握打破死锁的四大手段"
>

- **整体布局**：左侧圆形节点 `worker-order-lock (DeadlockLab.java:28)`，右侧圆形节点 `worker-inventory-lock (DeadlockLab.java:38)`，上方锁对象 `ORDER_LOCK <57b0>`，下方锁对象 `INVENTORY_LOCK <57c0>`。
- **核心元素与标注**：
  - 绿色实线表示「**已持有 (`- locked`)**」：`worker-order-lock` → `<57b0>`；`worker-inventory-lock` → `<57c0>`。
  - 红色虚线表示「**苦苦等待 (`- waiting to lock`)**」：`worker-order-lock` → `<57c0>`；`worker-inventory-lock` → `<57b0>`。
- **关键流向与高亮**：四条线围成一个红色顺时针死环，底部列出破环三招：① **全局统一加锁顺序**（最推荐！先按 ID 从小到大排好序再加锁，例如先锁 `ORDER` 再锁 `INVENTORY`）；② **用 `ReentrantLock.tryLock(timeout)` 设超时退让**；③ **缩小锁粒度、避免嵌套持锁**。

</DiagramSlot>

*(进阶实战提醒：如果业务是 **线程池父子任务共用一个池子** 导致的“逻辑饥饿死锁”，或者数据库层面的行锁死锁，`jstack` **不会** 打印 `Found one Java-level deadlock`！你必须靠观察大量业务线程都卡在 `FutureTask.get()` 或 `socketRead0` 自己拼凑因果链！)*

## 3. 实战破案二：内存泄漏与 Heap OOM（`jstat` + `jcmd` + `jmap` 联合作战）

### 3.1 第一步：真实触发 `-Xmx64m` Heap OOM 崩溃

打开 [`labs/java/troubleshooting/HeapOomLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/troubleshooting/HeapOomLab.java)：模拟线上最阴险的静态缓存泄漏——`private static final List<OrderPayload> LEAKED_CACHE = new ArrayList<>()` 只往里塞 1MB 对象，永远不淘汰清理。先跑崩溃模式：

```bash
"C:\Program Files\Java\jdk-25\bin\java.exe" -Xmx64m -cp labs/java/troubleshooting HeapOomLab
```

本机 **JDK 25.0.5.1** 真实输出：

```text
HeapOomLab started, PID=20652, pauseMode=false
Max heap (-Xmx): 64 MB
Allocated 10 MB payloads, heapUsed=23 MB
Allocated 20 MB payloads, heapUsed=41 MB
Allocated 30 MB payloads, heapUsed=61 MB

Exception: java.lang.OutOfMemoryError thrown from the UncaughtExceptionHandler in thread "main"
```

注意一个小细节：**为什么堆里刚分配到 `30 MB` 业务载荷、`heapUsed=61 MB` 就炸了？** 因为 `ArrayList` 背后还有对象头开销、JVM 启动本身类元信息和基础对象，加上 `-Xmx64m` 下 G1/堆内存预留区与 `OrderPayload` 大对象（1MB `byte[]` 在默认 1MB~2MB Region 的 G1 里直接走 **Humongous 大对象区**！），堆瞬间触顶！

### 3.2 第二步：抓活体快照（`jstat -gcutil` + `jcmd GC.class_histogram` + `jmap -histo`）

现在用 `pause` 模式启动 `-Xmx128m`（塞入 40 个 `OrderPayload` 共约 40MB 并暂停 20 秒供诊断）：

```bash
"C:\Program Files\Java\jdk-25\bin\java.exe" -Xmx128m -cp labs/java/troubleshooting HeapOomLab pause
```

对真实 PID `23744` 实跑三连诊断，以下是本机 **JDK 25.0.5.1** 原汁原味输出：

**① `jstat -gcutil 23744 500 2`**（每 500ms 打一行，看 2 次）：

```text
  S0     S1     E      O      M     CCS    YGC     YGCT     FGC    FGCT     CGC    CGCT       GCT   
     -  54.17   0.00  81.97  70.70  24.80      1     0.002     0     0.000     2     0.000     0.002
     -  54.17   0.00  81.97  70.70  24.80      1     0.002     0     0.000     2     0.000     0.002
```

逐列翻译给新手（瞬间秒懂！）：
- `S0` / `S1`：幸存者区使用率（G1 下只有一个活跃区所以 `S0` 是 `-`，`S1` 占 `54.17%`）；
- `E`：Eden 新生代使用率（`0.00%`，因为刚分配的大数组直接进老年代 Humongous 了）；
- **`O`（老年代 Old，最盯死这一列！）**：直接飙到了 **`81.97%`**！如果在线上连续观察几分钟，看到每次 GC 完 **`O` 列从 82% → 86% → 92% → 98% 只涨不跌**，铁定是内存泄漏！
- `M` / `CCS`：元空间 Metaspace（`70.70%`）和压缩类空间（**CCS**，Compressed Class Space，元空间里专门划出来存放压缩类指针元数据的一块区域）；
- `YGC` / `YGCT`：Young GC 次数（1 次）与耗时（`0.002s`）；
- `FGC` / `FGCT`：Full GC 次数（0 次）与耗时；
- `CGC` / `CGCT`：并发标记周期次数（2 次，G1/ZGC 特有）；
- `GCT`：GC 总累计耗时。

**② `jcmd 23744 GC.class_histogram`**（前 12 行）：

```text
23744:
 num     #instances         #bytes  class name (module)
-------------------------------------------------------
   1:          9028       42391824  [B (java.base@25.0.5.1)
   2:          1751         231632  java.lang.Class (java.base@25.0.5.1)
   3:          8908         213792  java.lang.String (java.base@25.0.5.1)
   4:          1479         155464  [Ljava.lang.Object; (java.base@25.0.5.1)
   5:           137         142816  [C (java.base@25.0.5.1)
   6:          1371          44640  [I (java.base@25.0.5.1)
   7:          1074          34368  java.util.concurrent.ConcurrentHashMap$Node (java.base@25.0.5.1)
   8:          1044          33408  java.util.HashMap$Node (java.base@25.0.5.1)
   9:           257          23952  [Ljava.util.HashMap$Node; (java.base@25.0.5.1)
  10:             1          16400  [Ljdk.internal.ref.PhantomCleanable; (java.base@25.0.5.1)
  11:            21          15760  [Ljava.util.concurrent.ConcurrentHashMap$Node; (java.base@25.0.5.1)
  12:           260          12480  java.util.HashMap (java.base@25.0.5.1)
```

*(对照：`jmap -histo:live 23744` 的第 1 行同样精准命中 `9028 instances / 42,391,824 bytes [B`！但记住：**线上生产尽量用不带 `:live` 的 `jcmd <pid> GC.class_histogram`**，避免强行触发 STW Full GC！)*

**看第 1 行怎么顺藤摸瓜！**
- **`[B`** 在 JVM 类型描述符里代表 **`byte[]` 数组**！整整 **42.39 MB**（几乎等于我们放进去的 40 个 `1MB byte[]`！），占了堆里绝对大头！
- 为什么直方图只告诉你“谁占内存最多（`byte[]`）”，却没直接告诉你“是谁拉住它不让 GC 回收的”？
  - **这就是直方图的局限 → 必须升级到离线 Heap Dump + Eclipse MAT！**
  - 在启动参数里**提前常态化配置**：`-XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/var/log/dumps/`。拿到 `.hprof` 文件后拉回本地用 **MAT（Memory Analyzer Tool）** 打开，点 **`Dominator Tree`（支配树）** → 一眼看到 `byte[]` 的**保留堆（Retained Heap）** 全被 **`HeapOomLab.LEAKED_CACHE`**（一个静态 `ArrayList`）死死拽着 → `Path to GC Roots (exclude weak/soft refs)` 当场结案！

<DiagramSlot
  id="java-debug-03-oom-gc-roots"
  title="内存泄漏破案链路：jcmd 直方图看到 [B → MAT 顺着 GC Roots 揪出元凶"
  type="对象引用链图"
  goal="帮新手区分「Shallow Heap 自身大小 vs Retained Heap 支配大小」，彻底看懂为什么 40MB 的 byte[] 追查源头是静态 List"
>

- **整体布局**：从左到右画一条强引用链，左侧是 GC Root（橙色星标），右侧是一个庞大的红色 `[B (byte[1MB])` 数组集合。
- **核心元素与标注**：
  - `GC Root: HeapOomLab.class`（方法区/Metaspace 静态变量）→ **`LEAKED_CACHE (static ArrayList)`**（标红「Retained Heap ≈ 40MB！自身 Shallow 仅 24B！」）→ `Object[40]` → `OrderPayload #1..#40` → **`byte[1048576] ([B)`**（占 `42,391,824 bytes`，居直方图第 1 名！）。
- **关键流向与高亮**：上方标一条对照虚线：「`jcmd GC.class_histogram` 只看到最右边红框 **`[B`**」；底部绿色箭头：「`MAT Dominator Tree` + `Path to GC Roots` 一键顺藤摸瓜锁定最左边 **`LEAKED_CACHE`**！」

</DiagramSlot>

### 3.3 进阶提醒：容器时代最容易误判的“伪 Java 堆 OOM”

在 Docker/K8s 里看到 Pod 莫名其妙重启、事件写着 **`OOMKilled`（退出码 `137`**——Linux 约定 `128 + 9`，代表容器触发内存上限被内核 `SIGKILL` 9 号信号当场强杀），去翻 Java 日志却连一行 `OutOfMemoryError` 都没有！为什么？
因为 **进程总内存 = 堆 (`-Xmx`) + 元空间 Metaspace + 线程栈 (线程数 × `-Xss`) + 堆外 DirectByteBuffer + JVM C++ 开销（GC 位图/JIT CodeCache）+ JNI 本地内存**！
- **经典事故**：容器限额 `2Gi`，你傻乎乎设了 `-Xmx2g`——堆刚用到 1.7G，加上堆外和线程栈直接突破 `2Gi`，**Linux 内核 OOM Killer 当场把 Java 进程斩首**，连 HeapDump 都来不及留！
- **铁律**：K8s 容器里推荐用 **`-XX:MaxRAMPercentage=70.0` ~ `75.0`**，永远给堆外和系统留出 **25%~30%** 的安全缓冲！

<DiagramSlot
  id="java-debug-04-container-memory"
  title="Java 进程真实内存账本：为什么设了 -Xmx2g 还是会被 K8s OOMKilled？"
  type="堆叠柱状容器对比图"
  goal="彻底破除「Java 内存 = -Xmx 堆内存」的致命新手误区，学会正确配置容器 JVM 内存占比"
>

- **整体布局**：左右两根等高柱子，外框虚线横贯顶部标红线 `K8s Pod limits.memory = 2Gi`。
- **核心元素与标注**：
  - **左柱（错误配置 `-Xmx2g`）**：底段巨大蓝色 `Heap (-Xmx 2048MB)` 顶到天花板，上面还叠着 `Metaspace (~150MB)` + `线程栈 (~200MB)` + `DirectByteBuffer (~150MB)` + `JIT CodeCache & GC (~150MB)` → **冲破红线 `2Gi`，被 Linux OOM Killer 强杀 `ExitCode 137`（无 hprof！）**。
  - **右柱（正确配置 `-XX:MaxRAMPercentage=70.0`）**：`Heap (~1430MB)` + `堆外/栈/元空间 (~500MB)` → 稳稳落在 `2Gi` 红线下方，预留 ~100MB+ 缓冲余量！
- **关键流向与高亮**：标注「若怀疑堆外内存泄漏，启动加 `-XX:NativeMemoryTracking=summary` 并用 `jcmd <pid> VM.native_memory summary` 排查」。

</DiagramSlot>

## 4. 实战破案三：CPU 飙高 100% 死循环（线程 ID 精准点穴）

### 4.1 犯罪现场制造

打开 [`labs/java/troubleshooting/CpuSpikeLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/troubleshooting/CpuSpikeLab.java)：启动 2 个正常 `sleep` 的健康线程 `healthy-worker-1/2`，以及 1 个在 `calculateFraudScoreLoop()` 方法里疯狂算三角函数的失控线程 `hot-spin-worker`（自带 30 秒安全退出）。

```bash
javac -encoding UTF-8 labs/java/troubleshooting/CpuSpikeLab.java
"C:\Program Files\Java\jdk-25\bin\java.exe" -cp labs/java/troubleshooting CpuSpikeLab
```

### 4.2 抓最烧 CPU 的线程 → 映射 `jstack` 精确到代码行！

**在 Linux 生产服务器上**，标准三板斧是：
```bash
# ① 找到最吃 CPU 的 Java 进程 PID
top
# ② 展开这个进程下的所有线程，按 CPU 占用排序，找到最顶上那个线程的十进制 TID（假设 14524）
top -Hp <pid>
# ③ 把十进制 TID 转成十六进制（Linux jstack 里的 nid 是 0x 十六进制！）
printf "%x\n" 14524   # 输出 38bc
# ④ 带着 nid=0x38bc 去 jstack 结果里搜前后 20 行！
jstack <pid> | grep -A 20 "nid=0x38bc"
```

**在本机 Windows PowerShell 上**，我们用 `Get-Process -Id 15432` 的 `.Threads` 按 `TotalProcessorTime` 排序抓到了真凶（真实输出！）：

```text
Captured CpuSpikeLab real PID=15432
--- Top 5 OS threads by CPU time ---
TID=14524 (hex=0x38bc) TotalCPU=00:00:02.6562500 State=Running
TID=21460 (hex=0x53d4) TotalCPU=00:00:00.1093750 State=Wait
TID=31056 (hex=0x7950) TotalCPU=00:00:00.0156250 State=Wait
TID=15072 (hex=0x3ae0) TotalCPU=00:00:00.0156250 State=Wait
TID=29192 (hex=0x7208) TotalCPU=00:00:00.0156250 State=Wait
```

紧接着看 `jstack 15432` 抓出来的真实线程栈对比：

```text
"healthy-worker-1" #36 [31368] daemon prio=5 os_prio=0 cpu=0.00ms elapsed=3.20s tid=0x00000197255d62a0 nid=31368 waiting on condition  [0x000000296b8ff000]
   java.lang.Thread.State: TIMED_WAITING (sleeping)
	at java.lang.Thread.sleepNanos0(java.base@25.0.5.1/Native Method)
	at java.lang.Thread.sleepNanos(java.base@25.0.5.1/Thread.java:509)
	at java.lang.Thread.sleep(java.base@25.0.5.1/Thread.java:540)
	at CpuSpikeLab.lambda$main$1(CpuSpikeLab.java:25)

"hot-spin-worker" #38 [14524] daemon prio=5 os_prio=0 cpu=2906.25ms elapsed=3.20s tid=0x00000197255d7a10 nid=14524 runnable  [0x000000296bafe000]
   java.lang.Thread.State: RUNNABLE
	at CpuSpikeLab.calculateFraudScoreLoop(CpuSpikeLab.java:47)
	at CpuSpikeLab$$Lambda/0x0000000092041c00.run(Unknown Source)
	at java.lang.Thread.runWith(java.base@25.0.5.1/Thread.java:1487)
	at java.lang.Thread.run(java.base@25.0.5.1/Thread.java:1474)
```

**一眼破案！！而且顺带发现了一个老博客绝不会告诉你的 JDK 25 实战细节！**
- 跑了短短 `3.20s`，`healthy-worker-1` 只用了 **`0.00ms`** CPU，处于 `TIMED_WAITING`；
- **`TID=14524`** 却独自吞噬了 **`2906.25ms`** CPU（几乎吃满整整 1 颗核心！），栈顶精准停在 **`CpuSpikeLab.calculateFraudScoreLoop(CpuSpikeLab.java:47)`**！
- **JDK 25 细节彩蛋**：**Linux** 的 `jstack` 里 `nid` 通常打印成**十六进制**（`nid=0x38bc`，需 `printf "%x\n" <tid>`）；而在 **Windows JDK 25** 下，`jstack` 直接把 `nid` 打印成了**十进制**（`nid=14524`，直接对应 Windows 的 `TID=14524`，而且连线程累计 `cpu=2906.25ms` 都直接帮你打印在标题行上了！）。

<DiagramSlot
  id="java-debug-05-cpu-spike-mapping"
  title="CPU 100% 精准点穴四步法：从 OS 线程 TID 到 Java 代码第 47 行"
  type="四步映射追踪图"
  goal="一口气打通操作系统线程视角与 JVM 线程堆栈视角的桥梁，以后任何死循环/正则回溯 30 秒破案"
>

- **整体布局**：自左向右 4 个连接卡片，用高亮箭头串联 `14524` → `0x38bc / 14524` → `hot-spin-worker` → `CpuSpikeLab.java:47`。
- **核心元素与标注**：
  - 步骤 ① OS 监控：`top -Hp <pid>`（Linux）或 `Get-Process.Threads`（Windows）揪出最高 CPU 线程 **`TID=14524`（2.65s+ / 91% 单核）**。
  - 步骤 ② 进制换算：Linux `printf "%x\n" 14524` → **`0x38bc`**；Windows JDK 25 `jstack` 直接匹配十进制 **`nid=14524`**！
  - 步骤 ③ `jstack <pid>` 定位：`#38 [14524] cpu=2906.25ms nid=14524 RUNNABLE`。
  - 步骤 ④ 读栈顶帧：**`CpuSpikeLab.calculateFraudScoreLoop(CpuSpikeLab.java:47)`**（旁标提醒：若发现吃满 CPU 的是 `GC Thread#0..N` 而非业务线程，说明问题不是死循环，而是 **堆内存快爆导致 GC 疯狂自旋回收**！）
- **关键流向与高亮**：左上角小注记「线上高频三大真凶：① 死循环 / `HashMap` 并发误用（JDK 7）；② 灾难性正则回溯（ReDoS）；③ 内存见底引发 GC 线程飙满！」

</DiagramSlot>

## 5. 进阶实战的进阶武器库：JFR 与 Arthas

光会 `jstack` 和 `jmap` 算熟练工；真正的大厂 进阶实战排障高手，手里还备着两件神器：

1. **Java Flight Recorder（JFR，JDK 11+ 全免费开源）**：
   过去大家觉得“线上抓性能剖析太重”，现在 JVM 内置的 JFR 采集 CPU 火焰图、锁争用、对象分配热点、GC 停顿、Socket I/O 的综合开销通常 **低于 1%**，甚至可以 7×24 小时常态化开启环形缓冲！排查时只需一行命令：
   ```bash
   jcmd <pid> JFR.start name=cpu-check settings=profile duration=60s filename=/tmp/cpu.jfr
   ```
   导出几十 MB 的 `.jfr` 文件拖进 **JDK Mission Control（JMC）** 或 IDEA 自带 Profiler，哪一行代码最吃 CPU、最爱分配垃圾、最爱抢锁，**一张火焰图全部明明白白！**
2. **Arthas（阿里开源线上诊断神器）**：
   遇到“代码逻辑没死锁没 OOM，但某个接口偶尔慢 3 秒，日志里偏偏没打耗时”怎么办？不用改代码重新发版！直接 `attach` 上去敲：
   - **`trace com.xxx.OrderService createOrder`**：把方法内部每个子调用精确到毫秒的耗时树打印出来，一秒看穿慢在哪个 SQL 或 RPC！
   - **`watch`**：不重启就能实时偷看某次报错请求的**入参、返回值和异常对象**！
   - **`dashboard`**：终端里直接看实时线程 CPU 排行、堆/元空间/GC 状态！
   - *(安全铁律：用完记得 `stop` 退出释放字节码增强，严禁对每秒 QPS 上万的热点方法无过滤条件 `watch`/`trace` 造成抖动！)*

<DiagramSlot
  id="java-debug-06-observability-toolbox"
  title="Java 排障工具侵入性与排查能力二维象限图"
  type="四象限坐标分布图"
  goal="帮工程师在「几乎零影响先摸底」和「精准深挖允许短暂停顿」之间选对工具，绝不在生产盲敲危险命令"
>

- **整体布局**：横轴「诊断信息深度（概要指标 → 全息调用链/引用链）」，纵轴「对线上业务的停顿/侵入风险（低风险安全 → 高风险 STW/抖动）」。
- **核心元素与标注**：
  - **右下黄金区（低风险 + 高深度 · 优先使用！）**：`JFR (Flight Recorder)`、`jcmd -l / jstat -gcutil`、`Prometheus + OpenTelemetry 指标链路`、`async-profiler 火焰图`。
  - **中区（轻微停顿 / 按需摘流使用）**：`jstack / jcmd Thread.print`、`jcmd GC.class_histogram`（**不加 `:live`**）、`Arthas`（带精准过滤条件）。
  - **左上危险红区（务必先摘流隔离！）**：`jmap -dump:live`、`jmap -histo:live`（强制 Full GC STW，大堆直接卡死几十秒！）、无过滤条件高频 `Arthas trace`。
- **关键流向与高亮**：底部附启动推荐基线参数组合：`-XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/dumps -Xlog:gc*,gc+heap=info:file=/logs/gc.log:time,uptime,level,tags:filecount=5,filesize=50m -XX:MaxRAMPercentage=70.0`。

</DiagramSlot>

## 6. 常见追问

- **第 1 问（`Lv1 校招`）**：线上 Java 服务 CPU 突然飙到 100%，你怎么一步步排查？
  - **自然回答**：标准四步点穴法：“先 `top` 找最吃 CPU 的 Java 进程 `<pid>`，再 `top -Hp <pid>` 找最烧 CPU 的线程 `<tid>`；Linux 下用 `printf "%x\n" <tid>` 转十六进制（Windows JDK 25 的 `jstack` 直接打印十进制 `nid`），最后带着 `nid` 去 `jstack <pid>` 里看栈顶代码行！顺带要补一个关键分支：如果最吃 CPU 的是 `GC Thread` 而不是业务线程，说明不是死循环，而是内存见底导致 GC 疯狂自旋！”

- **第 2 问（`Lv2 社招`）**：如果 CPU 不高，但接口全部超时卡死，怎么排查？死锁怎么看？
  - **自然回答**：CPU 低但卡死通常是“都在等”！连续隔 3 秒抓 3 次 `jstack`：先拉到末尾看有没有 **`Found one Java-level deadlock`**，对照 `locked` 和 `waiting to lock` 的锁对象地址直接定位行号；如果没有经典监视器死锁，就统计线程状态分布——大量 `BLOCKED` 查锁粒度争用，大量 `RUNNABLE` 停在 `socketRead0` 查慢 DB/慢下游，大量 `WAITING` 停在 `FutureTask.get` 或队列则排查线程池打满或父子同池饥饿死锁。

- **第 3 问（`Lv2 社招`）**：服务报了 OOM，你怎么区分内存泄漏还是内存确实给小了？能直接线上 `jmap -dump:live` 吗？
  - **自然回答**：先靠 `jstat -gcutil` 盯 `O`（老年代）和 `FGC`——每次 GC 后老年代占用阶梯式只涨不跌，基本就是泄漏。然后**特别强调生产红线**：“绝不能在承载流量的节点上直接敲 **`jmap -dump:live` 或 `-histo:live`**，因为 `:live` 会**强制触发 Full GC STW**，大堆可能直接卡死几十秒引起雪崩！正规做法是先摘流留现场，平时提前配好 `-XX:+HeapDumpOnOutOfMemoryError`，先用无 `:live` 的 `jcmd GC.class_histogram` 看大类，再离线用 MAT 的 `Dominator Tree` + `Path to GC Roots` 找到拉住大对象不放的静态集合/未清理 `ThreadLocal`。”

- **第 4 问（`Lv2~3`）**：K8s 里 Pod 突然被 `OOMKilled` 重启了，但业务日志里根本没看到 `OutOfMemoryError`，怎么回事？
  - **自然回答**：瞬间点破本质：“`OOMKilled`（退出码 `137`）是 **Linux 内核 cgroup** 动的手，不是 JVM 抛堆异常！说明 **堆 + 堆外 DirectByteBuffer + Metaspace + 线程栈 + GC/JIT 原生内存** 的总和撞破了容器限额。解法是别设 `-Xmx` 顶满容器上限，改用 `-XX:MaxRAMPercentage=70.0` 留出缓冲，同时用 `-XX:NativeMemoryTracking=summary` 配合 `jcmd VM.native_memory summary` 排查是不是 Netty 堆外未释放或线程暴涨。”

- **第 5 问（`Lv3 资深架构`）**：聊一次你处理线上故障的完整思路——如果现在让你给公司设计一套 Java 故障可观测基线，你会配什么？
  - **自然回答**：先答**救火 SOP**（业务止血第一：回滚/摘流留一台案发现场/限流降级，再取证复盘），再给**三层基线**：① **启动参数基线**（`MaxRAMPercentage=70%`、`HeapDumpOnOutOfMemoryError`、滚动 `-Xlog:gc*` 日志、开启 `NMT`）；② **低开销常态化剖析**（`JFR` 环形缓冲或 `async-profiler` 定时采样火焰图，结合 Prometheus 监控老年代趋势、线程池活跃度与拒绝率）；③ **动态排障利器**（预装/按需启用 `jcmd` 与 `Arthas`，并制定禁止盲敲 `:live` 和无过滤 `trace` 的 SRE 操作手册）。

> **继续往下读**：Java 服务端排障武器库已就位！不过现代高并发后端除了常规业务 Web，遇到自研 RPC、IM 长连接、MQTT 网关仍离不开事件驱动网络引擎，下一篇继续深潜：[Netty 核心原理与生产实践](/02-backend/java/14-netty-internals-and-production)！（若想直接看多语言横向对比，也可前往 [Java vs Go vs Python 选型对比](/02-backend/language-comparison)）
