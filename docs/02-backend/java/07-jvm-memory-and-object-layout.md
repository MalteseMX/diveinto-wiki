---
title: JVM 运行时内存、类加载双亲委派与对象内存布局（附 JDK 25 字节码与对象头实跑）
description: 顺着一行 new User() 追踪 JVM 运行时数据区、ClassLoader.loadClass 双亲委派源码、javap -v 栈帧字节码解剖，并实测 JDK 25 默认 12B vs JEP 519 紧凑 8B 对象头大小。
---

# JVM 运行时内存、类加载双亲委派与对象内存布局

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读完 [Java 集合源码解剖](/02-backend/java/06-collections-and-hashmap) 与 [虚拟内存与零拷贝](/01-cs-fundamentals/07-virtual-memory-zero-copy)
> **核心内容**：
> - 从敲下 `User u = new User();` 到对象活在内存里，JVM 到底划分了哪些抽屉，谁线程私有、谁全员共享、哪里会炸 `OOM` / `StackOverflow`？
> - 类加载的 5 个生命周期阶段、`ClassLoader.loadClass` 双亲委派源码为什么这么写，以及 Tomcat / JDBC 为什么必须“合理打破”它？
> - 用 `javap -v` 亲眼看穿常量池、局部变量表、操作数栈、`i = i++` 为什么永远返回 `0`，以及 JDK 9+ 字符串拼接的 `invokedynamic` 真相。
> - 一个空对象在内存里占多少字节？为什么堆内存升到 `34GB` 反而可能比 `31GB` 可用空间更少？亲手用 `jcmd` 实测 **JDK 25 紧凑对象头（JEP 519）** 把对象头从 12B 砍成 8B！

## 0. 写下 `User u = new User();` 后，内存里到底发生了什么？

对零基础新手来说，“JVM（Java 虚拟机）”听起来像个黑盒子：我们只写了 `.java` 文件，点一下运行，程序就跨平台跑起来了。可到了真实生产里，这个黑盒子经常给你甩出一串冰冷的报错：
- `java.lang.StackOverflowError`（栈溢出了，却不知道哪个抽屉满了）；
- `java.lang.OutOfMemoryError: Java heap space` / `Metaspace` / `Direct buffer memory`（同样叫 OOM，完全是**三块不同的物理地盘**炸了！）；
- 容器明明给了 `4GB` 内存，JVM 刚用到 `2.5GB` 就被 Linux 内核无情 `OOMKilled` 杀掉了！

如果不弄明白 JVM 这座“内存大厦”的户型图，你查线上故障就只能靠瞎猜。好消息是，整座大厦只有 5 个核心房间 + 1 块城外飞地（直接内存）。记住核心结论：**JVM 就像一台用软件模拟出来的“假电脑”——它把 `.class` 字节码翻译成指令，在线程私有的“草稿本（栈）”上算逻辑，在全员共享的“大仓库（堆）”里摆对象，在“档案室（元空间）”里存类图纸。**

## 1. JVM 运行时数据区全景：哪些一人一份，哪些大厅共用？

当 `java` 进程启动时，JVM 会向操作系统申请内存，并切分成下面这 5 大逻辑区域（外加一块直接归 OS 管的“直接内存”）：

<DiagramSlot
  id="java-layout-01-runtime-areas"
  title="JVM 运行时数据区全景户型图（JDK 8 ~ JDK 25 现代布局）"
  type="分层内存布局图"
  goal="一眼分清线程私有 vs 线程共享区域、各区域存什么，以及每块区域炸掉时会报哪种错误"
>

- **整体布局**：用一个大虚线框表示 JVM 进程内存，内部左右分为「线程私有区（每个线程独立一份，随线程生灭）」和「线程共享区（全进程共用，随 JVM 生灭）」；虚线框下方紧贴 OS 本地内存区画「元空间（Metaspace）」与「直接内存（Direct Memory）」。
- **核心元素与标注**：
  - **线程私有区（左侧，竖排 3 格）**：
    - `程序计数器（PC Register）`：记录当前线程下一条要执行的字节码行号（唯一**永远不会 OOM** 的区域）。
    - `Java 虚拟机栈（JVM Stack）`：每次方法调用压入一个**栈帧（Stack Frame）**；递归过深报 `StackOverflowError`，线程开太多报 `OOM`。
    - `本地方法栈（Native Method Stack）`：为 `native` 方法（如底层 C/C++ 调用）服务，HotSpot 中通常与虚拟机栈合二为一。
  - **线程共享区（右侧，大块绿色）**：
    - `Java 堆（Heap）`：最大的一块！存放几乎所有 `new` 出来的对象实例、数组，以及 **JDK 7 起搬进来的字符串常量池 & 静态变量**；满了报 `OOM: Java heap space`。
  - **本地内存 / 非堆区（下方，橙色）**：
    - `元空间（Metaspace）`：存放类元数据（字段/方法签名、运行时常量池、字节码指令）。标注「JDK 8 彻底移除永久代（PermGen），改用本地内存！满了报 `OOM: Metaspace`」。
    - `直接内存（Direct Memory）`：NIO `ByteBuffer.allocateDirect` 申请的堆外内存（配合零拷贝避免一次内存复制，不受 `-Xmx` 限制，受 `-XX:MaxDirectMemorySize` 控制）。
- **关键流向与高亮**：用红色小闪电标出各区域的典型崩溃异常名，并在 `堆内存` 中的某个 `User` 引用上画一条指向 `Metaspace` 类信息的虚线箭头（代表对象头的 `Klass Pointer`）。

</DiagramSlot>

### 必须补透两个常见困惑

1. **为什么 JDK 8 要废掉“永久代（PermGen）”，换成“元空间（Metaspace）”？**
   老版本把类元数据硬塞在一段连续的、大小固定的堆内存里（`-XX:MaxPermSize`），动态代理/JSP/反射类一多，经常动不动就 `PermGen space OOM`，调参非常玄学，而且不同垃圾收集器管理起来很别扭。移到本地内存（Metaspace）后，默认只受物理机可用内存限制（**但生产强烈建议加上 `-XX:MaxMetaspaceSize=256m` 或 `512m` 兜底，防止某个 Bug 疯狂生成动态类吃光整台机器！**）。同时**字符串常量池（StringTable）** 从 JDK 7 起就搬到了堆里，让没用的字符串能跟着常规 GC 顺手回收。
2. **代码缓存（Code Cache）与堆外开销别忘了**：很多新手把 `-Xmx` 设成 `4GB` 塞进 `4GB` 容器里，结果直接被杀。因为**JVM 真实总内存 ≈ `Heap（堆）` + `Metaspace` + `ThreadCount × -Xss（默认约 1MB）` + `DirectMemory` + `CodeCache（JIT 编译热点机器码）` + `GC 自身数据结构`**！所以容器化时代务必用 `-XX:MaxRAMPercentage=70.0`（留出 25%~30% 给非堆和 OS），而不是把 `-Xmx` 顶满！

## 2. 栈帧的内部剧场：用 `javap -v` 亲眼看懂 `i = i++`

每次你调用一个 Java 方法，JVM 就会在当前线程的**虚拟机栈**顶压入一个**栈帧（Stack Frame）**；方法返回，栈帧立刻弹出。栈帧里最关键的两个小剧场就是：
- **局部变量表（Local Variable Table）**：像一排带编号的储物柜（槽位 `slot 0, 1, 2...`）。对于普通实例方法，**`slot 0` 永远暗中存着 `this` 引用**，后面依次排参数和局部变量。
- **操作数栈（Operand Stack）**：像一个后进先出的计算器草稿盘！JVM 不是基于寄存器（如 x86）而是**基于栈的字节码引擎**——做 `a + b`，必须先把 `a` 压上草稿盘，再把 `b` 压上草稿盘，然后一条 `iadd` 弹出俩数相加，把结果压回盘顶。

<DiagramSlot
  id="java-layout-02-stack-frame"
  title="栈帧解剖：逐步慢放 int i = 0; i = i++; 为什么最后 i 还是 0！"
  type="双区内存状态演进图"
  goal="彻底告别死背“先赋值后自增”，亲眼看见字节码在局部变量表与操作数栈之间覆写的真相"
>

- **整体布局**：横向分 5 个小分镜（步骤 ①~⑤），每个分镜上下两格：上方是「操作数栈（草稿盘）」，下方是「局部变量表（`slot 0=this`, `slot 1=i`）」。
- **核心元素与标注**：
  - ① `iconst_0; istore_1`：栈压入 `0` 后存进 `slot 1`（`i = 0`）。
  - ② `iload_1`：把当前 `slot 1` 的旧值 **`0`** 抄到栈顶（栈：`[0]`，`i = 0`）。
  - ③ `iinc 1, 1`：**直接原地把局部变量表 `slot 1` 加 1**！此时神奇的一幕出现了：栈顶还是 **`0`**，但 `slot 1` 已经变成了 **`1`**！
  - ④ `istore_1`：把栈顶存着的 **`0`** 弹出来，**狠狠覆盖回 `slot 1`**！`i` 当场被打回 **`0`**！
  - ⑤ `iload_1; ireturn`：返回 `0`！
- **关键流向与高亮**：第 ③④ 步之间用红色警告框高亮标出「关键反转：`iinc` 直接改了变量柜，没动草稿盘；随后 `istore_1` 又拿盘里的旧 `0` 覆盖了柜子里的 `1`！」。右侧附小对比框：`i = ++i` 只是把 `iinc 1, 1` 挪到了 `iload_1` 前面，所以最后返回 `1`。

</DiagramSlot>

### 跟着我跑一遍：`javap -v` 真实字节码解剖

打开仓库里的实验文件 [`labs/java/jvm-layout/BytecodeAnatomyDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/jvm-layout/BytecodeAnatomyDemo.java)，在终端编译并用 `javap -v -p` 反编译（`javap` 位于 JDK 的 `bin` 目录）：

```powershell
cd labs/java/jvm-layout
javac -encoding UTF-8 BytecodeAnatomyDemo.java
java "-Dstdout.encoding=UTF-8" BytecodeAnatomyDemo
& "C:\Program Files\Java\jdk-25\bin\javap.exe" -v -p BytecodeAnatomyDemo.class
```

先看程序真实输出：

```text
add(3, 4)           = 7
postIncrementTrap() = 0
preIncrementOk()    = 1
concatCompileTime() = abc
concatRuntime(dev)  = Hello, JVM 25 -> dev
```

再看本机 JDK 25 `javap -v` 吐出的**真实字节码**（节选最精华的 4 个方法 + 类头/BootstrapMethods）：

```text
  minor version: 0
  major version: 69            // 69 = JDK 25！（记忆规律：44 + JDK 版本号，Java 8=52，17=61，21=65，25=69）
  ...
  public int add(int, int);
    Code:
      stack=2, locals=4, args_size=3  // 最大栈深 2；槽位数 4（0:this, 1:a, 2:b, 3:sum）
         0: iload_1                   // 把参数 a 压入操作数栈
         1: iload_2                   // 把参数 b 压入操作数栈
         2: iadd                      // 弹出 b、a 相加，结果压回栈顶
         3: istore_3                  // 弹出结果存进局部变量 slot 3 (sum)
         4: iload_3                   // 再把 sum 读回栈顶
         5: ireturn                   // 返回栈顶 int

  public int postIncrementTrap();     // int i = 0; i = i++; return i;
    Code:
      stack=1, locals=2, args_size=1
         0: iconst_0                  // 压入常量 0
         1: istore_1                  // i = 0
         2: iload_1                   // 先把旧值 0 压栈！
         3: iinc          1, 1        // 直接在 slot 1 上原地 +1 -> i 暂变 1
         6: istore_1                  // 把栈顶旧值 0 覆盖回 slot 1 -> i 打回 0！
         7: iload_1
         8: ireturn

  public int preIncrementOk();        // int i = 0; i = ++i; return i;
    Code:
      stack=1, locals=2, args_size=1
         0: iconst_0
         1: istore_1
         2: iinc          1, 1        // 先原地 +1 -> i 变 1
         5: iload_1                   // 再把新值 1 压栈
         6: istore_1                  // 写回 1
         7: iload_1
         8: ireturn

  public java.lang.String concatCompileTime(); // return "a" + "b" + "c";
    Code:
      stack=1, locals=1, args_size=1
         0: ldc           #7          // String abc —— 编译期常量折叠！运行期 zero 拼接！
         2: areturn

  public java.lang.String concatRuntime(java.lang.String); // return GREETING + " -> " + user;
    Code:
      stack=1, locals=2, args_size=2
         0: aload_1
         1: invokedynamic #9,  0      // InvokeDynamic #0:makeConcatWithConstants:(Ljava/lang/String;)Ljava/lang/String;
         6: areturn
BootstrapMethods:
  0: ... StringConcatFactory.makeConcatWithConstants ...
    Method arguments:
      #67 Hello, JVM 25 -> \u0001     // \u0001 是占位符，运行时由 JDK 动态生成最高效的拼接字节数组逻辑！
```

> **顺手更新一个过期八股！** 很多老面试题还在说“Java 字符串 `+` 拼接底层就是 `new StringBuilder().append()`”。那是 **JDK 8 时代**的旧黄历了！从 **JDK 9 到 JDK 25**，普通运行期 `+` 拼接都走 `invokedynamic`（JVM 用来把字符串拼装逻辑推迟到首次运行时动态绑定最省内存工厂的引导指令）调用 `StringConcatFactory.makeConcatWithConstants`，底层可以直接预估总长度、一次性分配 `byte[]`（Compact Strings），性能比 `StringBuilder` 扩容更好——**唯一依然要手写 `StringBuilder` 的场景是在 `for` 循环体里反复 `str += ...`**（因为每次循环都会执行一次 `invokedynamic` 生成新字符串对象，变成 `O(n²)` 拷贝！）。

## 3. 类加载机制与双亲委派：一张 `.class` 图纸怎么变成活的类？

写好的 `.class` 文件躺在磁盘里，只有被 JVM 加载进内存并解析后才能 `new` 对象。它的一生经历 **5 个关键阶段**（验证、准备、解析合称“连接 Linking”）：

<DiagramSlot
  id="java-layout-03-class-lifecycle"
  title="一个 .class 文件的一生：加载 → 连接（验证/准备/解析）→ 初始化（clinit）"
  type="横向流水线流程图"
  goal="讲清 prepare（零值）与 clinit（真实赋值）的区别，以及哪些操作不会触发类初始化"
>

- **整体布局**：从左到右 5 个阶梯方框：`Loading 加载` → `Verification 验证` → `Preparation 准备` → `Resolution 解析` → `Initialization 初始化`。下方画两条虚线标注「`Using 使用` → `Unloading 卸载`」。
- **核心元素与标注**：
  - `加载`：按全限定名找 `.class` 字节流 → 转入元空间数据结构 → 在堆生成唯一的 `java.lang.Class` 对象作为访问入口。
  - `验证`：魔数 `0xCAFEBABE`、版本号（如 `69` = JDK 25）、字节码类型安全检查，防恶意篡改。
  - `准备`：**核心易考！** 在这里给 `static` 字段分配空间并设**默认零值**（`static int x = 10` 此时 `x == 0`！例外：如果是 `static final int C = 42` 这种编译期常量，直接赋 `42`）。
  - `解析`：把常量池里的“符号引用”（文字描述）换成真实内存指针“直接引用”。
  - `初始化`：执行编译器自动收集的 **`<clinit>()`** 方法（按源码顺序合并所有 `static` 字段真实赋值语句与 `static {}` 代码块）。**JVM 保证 `<clinit>()` 多线程并发加锁仅执行一次！**（所以静态内部类单例天然线程安全，但也可能因静态块互等产生类初始化死锁！）
- **关键流向与高亮**：在 `初始化` 上方画一个小盾牌标注「6 种主动引用才触发初始化；创建数组 `Child[]`、访问父类静态字段、引用 `static final` 编译期常量均属于**被动引用，不触发 `<clinit>`**！」。

</DiagramSlot>

### 3.1 双亲委派机制（Parent Delegation Model）源码逐行解剖

JVM 默认有 3 级类加载器（外加用户自定义的）：
1. **Bootstrap ClassLoader（启动类加载器）**：C++ 编写，Java 代码里打印它是 `null`，负责加载核心 JDK 模块（`java.base` 里的 `java.lang.String`、`Object` 等）。
2. **Platform ClassLoader（平台类加载器）**：JDK 9+ 取代了旧的 `ExtClassLoader`，负责加载平台扩展模块（如 `java.sql`、`java.xml`）。
3. **Application ClassLoader（应用类加载器）**：负责加载你业务代码 `classpath` / 模块路径下的类。

看 **JDK 25 `java.lang.ClassLoader.loadClass`** 的真实核心源码（不到 30 行，读懂终生受益）：

```java
// JDK 25: java.lang.ClassLoader.loadClass
protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
    // ① 按类名加细粒度并发锁（防止两个线程同时加载同一个类）
    synchronized (getClassLoadingLock(name)) {
        // ② 先查自己是否已经加载过，加载过直接返回缓存
        Class<?> c = findLoadedClass(name);
        if (c == null) {
            try {
                // ③ 灵魂一步：不管三七二十一，先向上“甩锅”给父加载器！（注意是组合 parent 字段，不是继承！）
                if (parent != null) {
                    c = parent.loadClass(name, false);
                } else {
                    // parent == null 说明自己父辈已是启动类加载器
                    c = findBootstrapClassOrNull(name);
                }
            } catch (ClassNotFoundException e) {
                // 父加载器表示“我这儿真找不到”，吞掉异常继续往下走
            }
            if (c == null) {
                // ④ 父辈全都没找到，才轮到调用自己的 findClass(name) 去磁盘/网络找字节码！
                c = findClass(name);
            }
        }
        if (resolve) resolveClass(c); // 若 resolve=true，则顺便执行前文第 2 阶段“连接（验证/准备/解析）”
        return c;
    }
}
```

**为什么要绕这么大一圈先向上甩锅？**
- **安全防篡改（沙箱防伪）**：假如某个黑客（或粗心同事）在自己项目里写了一个包名一模一样的 `java.lang.String`，想偷窥所有密码字符串。因为双亲委派，请求一路顶到 Bootstrap，直接返回 JDK 原装的 `String`，假冒 `String` 根本没机会加载！
- **避免类重复加载**：同一个全限定名被不同加载器加载出来，在 JVM 眼里就是**两个完全不相干的类**（`instanceof` 都会返回 `false`！）。先委派父辈保证基础类全进程唯一。

<DiagramSlot
  id="java-layout-04-parent-delegation"
  title="双亲委派加载链：先向上甩锅，查不到再回落；以及 JDBC/Tomcat 为什么必须打破它"
  type="纵向层级委派图"
  goal="打通双亲委派的“委派查询方向”与“真实打破场景（SPI 线程上下文类加载器、Tomcat 多应用隔离）”"
>

- **整体布局**：自上而下画 4 层加载器金字塔：`Bootstrap（核心库）` → `Platform（平台扩展）` → `Application（业务 Classpath）` → `Custom（自定义/WebAppClassLoader）`。
- **核心元素与标注**：
  - 金字塔左侧画绿色向上箭头链：①②③ 标「优先请求父加载器 `parent.loadClass()`」。
  - 金字塔右侧画橙色向下箭头链：④⑤ 标「父加载器找不到（抛 `ClassNotFoundException`），子加载器调用 `findClass()` 自己找」。
  - 最右侧加两个红色虚线旁路气泡（打破双亲委派）：
    - **旁路 A（JDBC / SPI 逆向调用）**：Bootstrap 里的 `DriverManager` 需要加载业务 `classpath` 里的 `mysql-connector-j` 驱动，Bootstrap 找不到，于是通过 **`Thread.currentThread().getContextClassLoader()`（线程上下文类加载器）** 反向委派给 `AppClassLoader`！
    - **旁路 B（Tomcat 多应用隔离）**：同一个 Tomcat 跑两个 WebApp，一个用 Spring 5，一个用 Spring 6，必须先让各自的 `WebAppClassLoader` 优先加载自己 `WEB-INF/lib` 的类（重写 `loadClass` 颠倒顺序），否则会相互冲突！
- **关键流向与高亮**：醒目标注「判断 JVM 里两个类是否“相等”，必须同时满足：**全限定名相同 + 同一个类加载器加载**」。

</DiagramSlot>

### 3.2 顺手注意：什么情况下写“打破双亲委派”是正解？

除图中 **SPI / JDBC**（`DriverManager` + `ServiceLoader`）和 **Tomcat 多应用隔离 / OSGi 热部署** 外，还有一个现代高频场景：**热加载 / 插件化框架**（比如 Arthas 诊断工具挂载到你的生产进程里，为了不污染业务应用的依赖包，它会用自定义 ClassLoader 隔离自身工具类）。

## 4. 对象在堆里到底长啥样？`Mark Word`、压缩指针与 JDK 25 紧凑对象头

当你写下 `new Object()`，在 64 位 HotSpot JVM 的堆内存里，这个“空无一物”的对象可不是 0 字节！它由**三部分**拼成：

1. **对象头（Object Header）**：存放对象的“身份证信息”。
   - **默认模式（JDK 8 ~ JDK 25 默认）= `12` 字节**（`8B` `Mark Word` + `4B` 压缩 `Klass Pointer`）：
     - **`Mark Word`（64 bit = 8B）**：一块极度抠门的“百变魔方”，根据最低 2~3 位锁标志位，在不同生命周期里复用同一段 64 位来存 **哈希码（`identityHashCode`）、GC 分代年龄（占 `4 bit`，最大 `15`！所以 `-XX:MaxTenuringThreshold` 最高只能设 15）、锁状态（无锁/轻量级锁/重量级锁/GC 标记）**。*(注：偏向锁在 JDK 15 已默认禁用、后续被彻底移除，现代 HotSpot 不再维护偏向锁状态。)*
     - **`Klass Pointer`（默认压缩后 `4B`，关闭压缩指针时 `8B`）**：指向元空间里这个对象所属的 `Class` 元数据，告诉 JVM “我是 `User` 还是 `Order`”。
     - *(数组对象还会额外多出 `4B` 的 **`Array Length`**，所以数组头是 **`16B`**！)*
2. **实例数据（Instance Data）**：真正存业务字段的地方。为了减少内存空洞，**HotSpot 默认会做字段重排**（把 `long/double` 8B、`int/float` 4B、`short/char` 2B、`byte/boolean` 1B 和引用字段紧凑排在一起）。
3. **对齐填充（Padding）**：HotSpot 强制要求**每个 Java 对象的总大小必须是 `8` 字节的整数倍**！这样 CPU 访问和指针压缩计算都更丝滑。不够就补空字节（例如 `12B` 对象头没字段，也得补 `4B` 凑够 **`16B`**）。

### 4.1 超级加分点：JDK 25 重磅新特性——紧凑对象头（JEP 519）！

在 **JDK 25** 中，经过 Project Lilliput 多年打磨的 **紧凑对象头（Compact Object Headers, `-XX:+UseCompactObjectHeaders`）正式转正为 Product 特性！** 它干了一件极度优雅的事：**把原本 `8B Mark Word + 4B Klass Pointer = 12B` 的对象头，压缩合并进了唯一一个 `8B`（64 bit）机器字里**（其中 22 位紧凑存放类指针偏移、其余位存锁状态/分代年龄/哈希码）！

这意味着：**只要你加上一个启动参数 `-XX:+UseCompactObjectHeaders`，大批小对象就能直接省下 4~8 字节，生产堆内存占用常见可下降 10%~20%，CPU 缓存命中率也同步飙升！**（本文第 5 节我们会用 `jcmd` 在 JDK 25 上亲手实测对比。）

<DiagramSlot
  id="java-layout-05-object-memory-layout"
  title="64 位 HotSpot 对象内存布局：默认 12B 对象头 vs JDK 25 紧凑 8B 对象头（JEP 519）"
  type="字节刻度内存布局对比图"
  goal="让读者亲眼看到每个字节花在哪里，并秒懂「空对象 16B→8B」「TwoLongs 32B→24B」的精确算术"
>

- **整体布局**：上下两组按 `8 字节` 为一行的刻度格图（每格 = 1 字节）。上组展示默认模式（`12B` 对象头），下组展示 `-XX:+UseCompactObjectHeaders` 模式（`8B` 紧凑头）。每组横向对比 3 个真实类：`EmptyObj`、`ScatteredFieldsObj (byte b1, long l1, byte b2, int i1)`、`TwoLongsObj (long a, long b)`。
- **核心元素与标注**：
  - 上组 `EmptyObj`：`[8B Mark Word][4B Klass][4B Padding 补齐]` = **`16B`**。
  - 下组 `EmptyObj`：`[8B 紧凑合并头 (Klass+Hash+Age+Lock)]` = **`8B`**（标绿字 **`-50%`！**）。
  - 上组 `TwoLongsObj`：`[8B Mark Word][4B Klass][4B 对齐空洞!][8B a][8B b]` = **`32B`**（红框圈出中间白白浪费的 `4B`）。
  - 下组 `TwoLongsObj`：`[8B 紧凑头][8B a][8B b]` = **`24B`**（零浪费，标绿字 **`-25%`！**）。
  - `ScatteredFieldsObj`（共 14B 字段）：画小箭头标出 HotSpot 自动重排 `l1(8B)`、`i1(4B)`、`b1(1B)`、`b2(1B)` 紧贴排布，默认 **`32B`** → 紧凑头 **`24B`**。
- **关键流向与高亮**：底部附一条 `Mark Word` 展开小条，标注低 2/3 位锁标志（`01` 无锁、`00` 轻量锁、`10` 重量锁、`11` GC 标记）以及 `4 bit 分代年龄 (0~15)`。

</DiagramSlot>

### 4.2 经典算术题：为什么堆内存从 `31GB` 升到 `34GB`，反而能装的对象变少了？

**压缩指针（`-XX:+UseCompressedOops`）** 默认在堆内存 `< 32GB` 时自动开启。它把原本 `8 字节` 的对象引用指针压成 **`4 字节`（32 位偏移量）**——你可能会疑惑：32 位只能寻址 `2³² = 4GB` 内存啊，怎么能覆盖到 `32GB`？

**秘密就在刚才的「8 字节对齐」里！** 因为每个对象起始地址的二进制**最后 3 位永远是 `000`**，所以存指针时完全不用存最后 3 个 `0`！32 位数字读取时左移 3 位（`× 8`），寻址范围瞬间暴涨 8 倍：`4GB × 8 = 32GB`！（实际留一点安全边界，生产通常建议控制在 `31GB` 以内，约 `30GB~31.5GB`。）

一旦你把 `-Xmx` 设为 **`34GB`**，压缩指针被迫关闭，**所有对象引用瞬间从 `4B` 膨胀回 `8B`（翻倍！）**！一个装满引用字段的业务应用（比如缓存、JSON 树、微服务 DTO），总对象体积暴涨 20%~30%，导致 `34GB` 实际能装的业务对象数量反而**不如 `31GB` 多**，同时 GC 带宽压力也跟着变大！

### 4.3 `new Object()` 背后的 5 步流水线

顺带把对象创建全链路串起来，你就把整个 JVM 内存拼图严丝合缝闭环了：

<DiagramSlot
  id="java-layout-06-new-object-flow"
  title="执行一条 `new User()` 字节码时，JVM 后台悄悄干的 5 件事"
  type="纵向步骤与并发分配图"
  goal="讲透 TLAB 线程本地分配缓冲、指针碰撞 vs 空闲列表，以及构造方法之前的零值安全期"
>

- **整体布局**：左侧是自上而下的 5 步主流程；右侧放大第 2 步「内存分配」的两种策略与并发防撞方案。
- **核心元素与标注**：
  - ① **类加载检查**：去元空间查 `User` 是否已加载解析初始化，没加载就先走类加载。
  - ② **分配内存**（右侧展开）：
    - 堆内存规整（如标记-复制/整理算法）→ **指针碰撞（Bump the Pointer）**，只挪一下分界指针。
    - 堆内存碎片化（如标记-清除）→ **空闲列表（Free List）**，查账本找够大的空块。
    - 多线程同时抢 Eden 区怎么防撞？→ 标绿框 **`TLAB`（Thread Local Allocation Buffer）**：每个线程提前从 Eden 划一小块私有领地，平时分配零锁零 CAS，用完再批量向 Eden 申请（默认开启 `-XX:+UseTLAB`）。
  - ③ **初始化零值**：把实例数据全刷成 `0 / false / null`，保证代码里未赋值也能安全读取默认零值。
  - ④ **设置对象头**：填入 `Klass Pointer`、`Mark Word`（锁标志、分代年龄 0）。
  - ⑤ **执行 `<init>()` 构造方法**：按源码顺序给字段赋初值、跑构造块与构造函数，返回一个“完全体”对象。
- **关键流向与高亮**：把 ② 中的 `TLAB` 和 ④⑤ 之间的「`new` 指令（内存分配）与 `invokespecial <init>`（构造完成）在无同步时可能被重排序」标小黄星，埋下伏笔直通下一章 DCL 单例 `volatile` 为什么必须加！

</DiagramSlot>

## 5. 跟着我跑一遍：类初始化顺序 + `jcmd` 实测 JDK 25 对象头字节数

仓库里已备好两份可直接复现的源码：
- [`labs/java/jvm-layout/ClassInitOrderDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/jvm-layout/ClassInitOrderDemo.java)
- [`labs/java/jvm-layout/ObjectLayoutAndHeaderDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/jvm-layout/ObjectLayoutAndHeaderDemo.java)

### 5.1 实跑输出 1：亲眼验证 `<clinit>` 顺序与 3 大被动引用

```powershell
cd labs/java/jvm-layout
javac -encoding UTF-8 ClassInitOrderDemo.java
java "-Dstdout.encoding=UTF-8" ClassInitOrderDemo
```

本机 JDK 25.0.5.1 真实输出：

```text
--- 场景 A：访问编译期常量 ConstOnly.ANSWER ---
ANSWER = 2026

--- 场景 B：创建数组 Child[]（不触发 Child 或 Parent 初始化）---
数组长度 = 3，类对象 = [LClassInitOrderDemo$Child;

--- 场景 C：通过 Child 访问父类静态字段 Parent.parentStaticVal ---
1. Parent.parentStaticVal 静态字段赋值
2. Parent static {} 静态代码块执行
Child.parentStaticVal = 10

--- 场景 D：真正 new Child()（触发 Child 初始化 + 完整构造链）---
3. Child.childStaticVal 静态字段赋值
4. Child static {} 静态代码块执行
5. Parent.parentInstanceVal 实例字段赋值
6. Parent {} 实例构造块执行
7. Parent() 构造函数执行
8. Child.childInstanceVal 实例字段赋值
9. Child {} 实例构造块执行
10. Child() 构造函数执行
创建完成: childInstanceVal = 200

--- 场景 E：访问非编译期常量 ConstOnly.RUNTIME_ID ---
!! ConstOnly <clinit> 被触发 !!
RUNTIME_ID = 3
```

**记住这张铁证如山的顺序**：
- 场景 A `ANSWER = 2026` 在编译期就内联进 `main` 的字节码常量池了，跟 `ConstOnly` 类压根没关系，所以**没触发 `<clinit>`**；而场景 E `RUNTIME_ID = "jvm".length()` 必须运行期才能算出，于是**立刻触发了 `ConstOnly` 初始化**！
- 场景 B 创建 `Child[3]` 时，JVM 生成的是动态数组类 `[LClassInitOrderDemo$Child;`，没初始化 `Child`。
- 场景 C 通过子类读父类静态字段，**只触发了父类 `Parent` 的初始化**，子类 `Child` 依然纹丝不动！
- 场景 D 严格遵循 **`1→2（父静态） → 3→4（子静态） → 5→6→7（父实例+构造） → 8→9→10（子实例+构造）`**。（其中场景 D 是续接场景 C 的同一次 JVM 进程，刚才场景 C 已经触发并初始化过父类 `Parent`，所以本次输出直接从 `3` 开始，不再重跑 `1、2`！）

### 5.2 实跑输出 2：零第三方依赖，用 `jcmd` 实测 JDK 25 默认 12B vs 紧凑 8B 对象头！

先编译，然后开两个终端：终端 A 运行 `ObjectLayoutAndHeaderDemo` 并记下它打印的 `PID`，终端 B 敲 `jcmd <pid> GC.class_histogram` 查看真实堆直方图（分别不加和加上 `-XX:+UseCompactObjectHeaders` 各跑一次；注意在 Windows 上建议直接用 JDK `bin\java.exe` 启动以免命中 Oracle `javapath` 启动器包装 PID）：

```powershell
javac -encoding UTF-8 ObjectLayoutAndHeaderDemo.java
# 默认对象头（12B）
& "C:\Program Files\Java\jdk-25\bin\java.exe" "-Dstdout.encoding=UTF-8" ObjectLayoutAndHeaderDemo 20
# 另一终端（把 <pid> 换为打印的 PID）
& "C:\Program Files\Java\jdk-25\bin\jcmd.exe" <pid> GC.class_histogram | Select-String "ObjectLayoutAndHeaderDemo"
# 再试 JDK 25 紧凑对象头（8B，JEP 519）
& "C:\Program Files\Java\jdk-25\bin\java.exe" "-Dstdout.encoding=UTF-8" -XX:+UseCompactObjectHeaders ObjectLayoutAndHeaderDemo 20
```

下面是本机 JDK 25.0.5.1 **真实抓取并换算的字节数**：

```text
=== 默认对象头 (CompressedClassPointers=true, UseCompactObjectHeaders=false) ===
READY PID=21112 (每类对象各 100000 个，保持存活 15 秒)
   1:        100000        3200000  ObjectLayoutAndHeaderDemo$ScatteredFieldsObj  --> 单对象 = 32 B
   2:        100000        3200000  ObjectLayoutAndHeaderDemo$TwoLongsObj         --> 单对象 = 32 B
   3:        100000        1600000  ObjectLayoutAndHeaderDemo$EmptyObj            --> 单对象 = 16 B
   4:        100000        1600000  ObjectLayoutAndHeaderDemo$OneByteObj          --> 单对象 = 16 B
   5:        100000        1600000  ObjectLayoutAndHeaderDemo$OneIntObj           --> 单对象 = 16 B
   7:             1         400016  [LObjectLayoutAndHeaderDemo$EmptyObj;         --> 单对象 = 400016 B

=== JDK 25 紧凑对象头 (-XX:+UseCompactObjectHeaders, JEP 519) ===
READY PID=4868 (每类对象各 100000 个，保持存活 15 秒)
   1:        100000        2400000  ObjectLayoutAndHeaderDemo$ScatteredFieldsObj  --> 单对象 = 24 B
   2:        100000        2400000  ObjectLayoutAndHeaderDemo$TwoLongsObj         --> 单对象 = 24 B
   3:        100000        1600000  ObjectLayoutAndHeaderDemo$OneByteObj          --> 单对象 = 16 B
   4:        100000        1600000  ObjectLayoutAndHeaderDemo$OneIntObj           --> 单对象 = 16 B
   5:        100000         800000  ObjectLayoutAndHeaderDemo$EmptyObj            --> 单对象 = 8 B
   7:             1         400016  [LObjectLayoutAndHeaderDemo$EmptyObj;         --> 单对象 = 400016 B
```

**每一行数字都在跟理论严丝合缝对表**：

| 类名 | 实例字段实际字节 | 默认对象头（12B）实测 | JDK 25 紧凑头（8B）实测 | 节省比例 |
|---|---:|---:|---:|---:|
| `EmptyObj` | 0 B | **16 B**（12 + 4 padding） | **8 B**（8 + 0） | **-50%** |
| `OneByteObj` | 1 B | **16 B**（12 + 1 + 3 padding） | **16 B**（8 + 1 + 7 padding） | 0% |
| `OneIntObj` | 4 B | **16 B**（12 + 4 + 0） | **16 B**（8 + 4 + 4 padding） | 0% |
| `TwoLongsObj` | 16 B | **32 B**（12 + 4 空洞 + 16） | **24 B**（8 + 16 + 0） | **-25%** |
| `ScatteredFieldsObj` | 14 B (`8+4+1+1`) | **32 B**（12 + 14 + 6 补齐） | **24 B**（8 + 14 + 2 补齐） | **-25%** |
| `Object[100_000]` | 400,000 B（4B 压缩引用） | **400,016 B**（16B 数组头） | **400,016 B**（8B 头 + 4B 长度 + 4B 补齐） | 0% |

顺便注意看最后一行引用数组：`400,016 = 16 + 100,000 × 4`——**400,000 字节刚好实锤了压缩指针 `UseCompressedOops` 生效了**（如果关掉它，这里会立刻暴涨成 `800,016` 字节！）。

## 6. 生产环境高频踩坑与生产实战视角

1. **动态生成类吃爆 Metaspace**：线上用 CGLIB/Javassist/Groovy 脚本引擎做规则计算时，如果每次请求都 `new` 一个新类加载器或缓存失效不断生成新代理类，类永远无法卸载，几小时后准时 `OOM: Metaspace`。防坑铁律：复用脚本编译结果 + 设置 `-XX:MaxMetaspaceSize=512m` + 开启告警。
2. **盲目把堆从 `30GB` 扩到 `36GB`**：压缩指针突然失效，所有引用体积翻倍，结果不仅能存的对象少了，GC 扫描耗时反而变长。**大内存服务要么卡在 `31GB` 以内跑单个 Pod，要么水平拆成两个 `16GB` 的 Pod，或者用上真正大堆低延迟的 ZGC（见下一篇）。**
3. **堆外直接内存漏掉监控**：Netty / 文件传输 / gRPC 大量使用 `DirectByteBuffer`，Prometheus 只盯 `heap_used` 觉得一切太平，直到容器突然 `OOMKilled`！排查时务必同时监控 `jvm_buffer_memory_used_bytes`（配合 `-XX:MaxDirectMemorySize` 上限）和容器总 RSS。
4. **把 `String.intern()` 当神药往常量池里猛塞随机 UUID**：如果用随机业务 ID 调用 `intern()`，StringTable（哈希表）会剧烈扩张引发哈希退化和 GC 停顿；只对有限、高重复的枚举类字符串使用 `intern()`。

## 7. 常见追问

**第 1 轮（校招破冰）：讲讲 JVM 运行时数据区，以及哪些地方会报 OOM？**
- 流畅答法：“按是否共享分两大块：线程私有的**程序计数器**（唯一不会 OOM）、**虚拟机栈**和**本地方法栈**（递归过深报 `StackOverflowError`，线程开太多报 OOM）；全员共享的**堆**（存对象、数组、JDK 7+ 字符串常量池，满了报 `Java heap space`）以及非堆本地内存里的**元空间**（存类信息，报 `Metaspace OOM`）和**直接内存**（Netty 堆外，报 `Direct buffer memory`）。”

**第 2 轮（类加载）：双亲委派是怎么工作的？什么场景要打破它？**
- 流畅答法：“`ClassLoader.loadClass` 收到请求后先查缓存，没找到就先通过 `parent` 组合引用向上委派直到 Bootstrap；上面都报找不到，自己才调 `findClass` 去加载。这样能防止业务代码伪造 `java.lang.String`，也避免同一个类被重复加载。典型打破场景有两个：一是 **JDBC/SPI**，启动类加载器要加载业务 `classpath` 里的数据库驱动，只能通过线程上下文类加载器逆向往下找；二是 **Tomcat 多 WebApp 隔离**，每个应用各自优先加载自己依赖的 Spring 版本。”

**第 3 轮（字节码）：为什么 `int i = 0; i = i++;` 结果是 `0`？**
- 流畅答法：“通过 `javap -v` 看字节码非常直观：`iload_1` 先把局部变量表里的旧值 `0` 压到了操作数栈；紧接着 `iinc 1, 1` **直接原地把局部变量表改成了 `1`**，没动操作数栈；最后 `istore_1` 把栈顶还存着的旧 `0` 弹出覆盖回局部变量表，所以结果被打回 `0`。`++i` 只是把 `iinc` 挪到 `iload_1` 之前。”

**第 4 轮（对象布局）：一个 `new Object()` 在 64 位 JVM 上占多大？**
- 流畅答法：“默认开启压缩指针下占 **`16` 字节**：`8B` Mark Word（存锁标志、哈希码、4 位分代年龄最大 15）+ `4B` 压缩 Klass Pointer + `4B` 对齐填充（凑够 8 字节倍数）。而且在 **JDK 25** 里开启正式转正的 **`-XX:+UseCompactObjectHeaders`（JEP 519）** 后，对象头被压缩合并成一个 `8B` 机器字，我实测 `EmptyObj` 直接从 **`16B` 砍半成 `8B`**，像 `TwoLongsObj` 也从 `32B` 降到 `24B`。”

**第 5 轮（进阶实战压轴）：既然聊到压缩指针，为什么大厂很少给单个 JVM 配 `35GB` 堆？容器里设 `-Xmx` 还有什么坑？**
- 流畅答法：“因为压缩指针靠 8 字节对齐省略最后 3 个零bit，最多只能寻址 `4GB × 8 = 32GB`。一旦 `-Xmx` 越过 `32GB` 触发压缩指针失效，所有引用从 4B 膨胀成 8B，实际可装对象量反降不升，所以常规应用宁可拆两个 `16GB` 实例或卡在 `31GB` 以内。容器里也不能把 `-Xmx` 设为等于容器限额，因为还要给 Metaspace、线程栈、DirectMemory、CodeCache 和 GC 结构留空间，一般用 `-XX:MaxRAMPercentage=70.0` 并给 Metaspace/DirectMemory 单独设上限。”

---

> **下一篇衔接**：对象们挤满堆内存后，谁负责把死掉的对象安全、高速、还不卡顿地清走？为什么 JDK 25 的分代 ZGC 能把 STW 停顿压进**十几微秒**？请继续阅读 [JVM 垃圾回收从零推演到 ZGC](/02-backend/java/08-jvm-gc-and-zgc)。
