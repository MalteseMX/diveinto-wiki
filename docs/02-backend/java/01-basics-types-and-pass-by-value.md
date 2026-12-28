---
title: Java 零基础基石：数据类型、包装类缓存、== vs equals 与值传递真相
description: 面向零基础新手的第一篇 Java 核心内功课：用 JDK 25 实跑实验彻底讲透 JDK/JRE/JVM、8 种基本类型与引用内存模型、IntegerCache (-128~127)、自动拆箱 NPE、equals/hashCode 契约、为什么 Java 永远只有值传递，以及浅拷贝与深拷贝。
---

# Java 零基础基石：数据类型、包装类缓存、`==` vs `equals` 与值传递真相

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：如果从未写过代码，先看 [启蒙 ① 程序与终端](/00-roadmap/primer-01-programming-and-terminal) 与 [启蒙 ④ 栈与堆直觉](/00-roadmap/primer-04-data-structures-and-bigo)
> **核心内容**：
> - JDK、JRE、JVM 到底谁包着谁？Java 所谓的“一次编写，到处运行”背后是靠什么翻译官实现的？
> - 8 种基本类型与引用类型在**栈内存**和**堆内存**里分别怎么摆？为什么 `0.1 + 0.2 != 0.3`、为什么 `Integer` 的 `127 == 127` 是 `true` 而 `128 == 128` 却是 `false`？
> - 亲眼跑通 JDK 25 实验：自动拆箱如何引爆隐形 `NullPointerException`、为什么重写 `equals` 却漏写 `hashCode` 会让对象在 `HashSet` 里“人间蒸发”？
> - 终结全网最大谣言：**Java 到底有没有“引用传递”？** 用三组实跑实验 + 一张内存栈帧图一次看透，并掌握浅拷贝与防御性深拷贝（含 `record` 陷阱）。

## 0. 写下第一行 Java 之前，代码到底怎么跑起来的？

想象你写好了一段非常简单的订单计算代码 `Order.java`。如果用 C/C++ 编译，编译器会直接把它翻译成**只认某一种 CPU 指令集**的机器码——在 Windows x86 上编出来的 `.exe`，直接丢到 Linux ARM 服务器上压根跑不动，你得针对每种操作系统和芯片重新编译。

Java 团队换了一个更聪明的思路：**别直接翻译给硬件看，先翻译给一个虚拟的“万能翻译官”看！**

1. **`.java` 源码 → `.class` 字节码**：你执行 `javac Order.java`，编译器把人类能读的源码编译成平台无关的 `.class` 字节码（你可以把它想象成一套“全世界通用的标准乐谱”）。
2. **JVM（Java Virtual Machine，Java 虚拟机）**：不同操作系统（Windows / Linux / macOS）各自安装对应版本的 JVM。JVM 负责读懂 `.class` 这套乐谱，在运行期把它翻译（解释 + JIT 即时编译热代码）成当前这台机器真正的 CPU 指令。这就是 **“一次编写，到处运行（Write Once, Run Anywhere）”** 的真相——真正跨平台的不是程序凭空适配了硬件，而是**每个平台都有专门造好的 JVM 帮你垫底**。
3. **JDK vs JRE vs JVM 到底啥关系？** 用俄罗斯套娃一句话记住：
   - **JVM**：最里层的执行引擎，只管跑 `.class` 字节码、管内存和垃圾回收。
   - **JRE**（Java Runtime Environment，运行时环境）= `JVM` + 运行程序必备的标准类库（比如 `java.lang.String`、`java.util.ArrayList`）。
   - **JDK**（Java Development Kit，开发工具包）= `JRE` + 开发/编译/诊断工具（`javac` 编译器、`javap` 反编译、`jstack`、`jcmd`、`jmap` 等）。**现代 Java（JDK 11 之后）已不再单独分发独立 JRE 安装包**，开发和生产部署统一直接装 JDK（或用 `jlink` 裁剪出精简镜像）。

<DiagramSlot
  id="java-base-01-jdk-jvm-flow"
  title="Java 跨平台运行流程与 JDK / JRE / JVM 包含关系"
  type="左右分栏架构图"
  goal="帮纯新手 20 秒分清源码、字节码、JVM 与 JDK 三个最基础名词，不再背混"
>

- **整体布局**：左侧画“一次编译、到处运行”的纵向流水线；右侧画三层同心套娃框表示 JDK ⊃ JRE ⊃ JVM。
- **核心元素与标注**：
  - 左侧：① `Hello.java` 源码 → 绿色箭头标「`javac` 编译」→ ② `Hello.class` 字节码（高亮标注「平台无关的标准中间格式」）→ 分叉为三个向下箭头分别进入 `Windows JVM`、`Linux JVM`、`macOS JVM` → 各自输出对应硬件的机器码执行。
  - 右侧：最外层 `JDK`（标注含 `javac` / `javap` / `jstack` / `jcmd` 开发与排障工具）；中间层 `JRE`（标注含 `java.base` 等核心标准类库）；最内层 `JVM`（标注含类加载器、执行引擎、JIT 与堆/栈内存管理）。
- **关键流向与高亮**：底部用一行小字注明「JDK 11+ 起官方不再单独提供独立 JRE 下载，线上通常使用 JDK 或 `jlink` 定制运行时」。

</DiagramSlot>

> **本质心法**：当你后面在 [JVM 运行时内存与对象布局](/02-backend/java/07-jvm-memory-and-object-layout) 看到“类加载、字节码、堆与栈”时，全都发生在这颗 `JVM` 内核里。

## 1. 第一步：8 种基本类型 vs 引用类型——变量在内存里到底装了什么？

假设你要给一个电商系统存“商品价格、库存数量、是否上架、用户姓名”。如果把数字 `100` 也打包成一个沉重的 Java 对象塞进堆内存，光对象头就要多花 12~16 字节，算一千万次加法还得不停找地址、做垃圾回收，性能会慢得没法看。

所以 Java 把数据类型明确分成两大阵营：**8 种基本类型（Primitive Types）** 和 **引用类型（Reference Types）**。

### 1.1 8 种基本类型速查表（必须滚瓜烂熟）

| 分类 | 类型名 | 字节数 | 位数 | 取值范围 / 精度 | 成员字段默认值 | 常见工程场景与避坑 |
| --- | --- | --- | --- | --- | --- | --- |
| 整数 | `byte` | 1 | 8 位 | `-128 ~ 127` | `0` | 字节流、网络报文、文件 I/O |
| 整数 | `short` | 2 | 16 位 | `-32768 ~ 32767` | `0` | 极少直接用于业务，多见于底层协议 |
| 整数 | **`int`** | 4 | 32 位 | 约 `-21 亿 ~ +21 亿` | `0` | 最常用整数（小心 `int + int` 溢出！） |
| 整数 | **`long`** | 8 | 64 位 | 约 `-9.22×10¹⁸ ~ +9.22×10¹⁸` | `0L` | 数据库主键 ID、时间戳毫秒数、金额“分” |
| 浮点 | `float` | 4 | 32 位 | IEEE 754 单精度（约 6~7 位有效） | `0.0f` | 图形学、粗略比例（**严禁算钱！**） |
| 浮点 | `double` | 8 | 64 位 | IEEE 754 双精度（约 15~16 位有效） | `0.0d` | 科学计算、经纬度（**严禁算钱！**） |
| 字符 | `char` | 2 | 16 位 | `0 ~ 65535`（UTF-16 码元） | `'\u0000'` | 单个基础字符（**装不下 Emoji！** 详见 [字符串篇](/02-backend/java/02-strings-and-compact-strings)） |
| 布尔 | `boolean` | 规范未强定 | — | `true` / `false` | `false` | 逻辑判断（数组中通常 1 字节，单个变量槽占 4 字节） |

**顺手记住两个纯新手必踩的坑**：
1. **局部变量没有默认值！** 上表最后一列“默认值”**只对类的成员变量（字段）和数组元素生效**。方法里的局部变量如果不先赋值就读取，编译器直接拒绝编译（防止读到未知脏值）。
2. **为什么金额严禁用 `float` / `double`？** 计算机用二进制表示小数，十进制里简简单单的 `0.1` 在二进制里是无限循环小数 `0.0001100110011...`，强行截断存进 64 位就会产生微小误差，导致 `0.1 + 0.2` 变成 `0.30000000000000004`！财务与电商金额一律用 **`BigDecimal`（且必须用字符串构造 `new BigDecimal("0.1")`，绝不用 `new BigDecimal(0.1)`！）** 或直接以最小单位 **“分”存 `long`**。

### 1.2 栈变量到底存“值”还是存“地址”？

这是理解后续所有 Java 谜团（`==`、值传递、浅拷贝、`NullPointerException`）的唯一总开关：
- **基本类型局部变量**（如 `int count = 42;`）：栈帧里的 `count` 格子里，**直接躺着 `42` 这个数字本身**。
- **引用类型局部变量**（如 `User u = new User("Alice");`）：真正的 `User` 对象本体住在 **堆内存（Heap）** 里，占一块连续字节；而栈帧里的 `u` 格子里，**存的不是对象本身，而是指向堆里那个对象的地址指针（句柄/引用值）**——就像你钱包里放着一张写着“北京市朝阳区 XX 号”的门牌号纸条，房子本身在堆里，纸条在栈里。

<DiagramSlot
  id="java-base-02-stack-heap-ref"
  title="基本类型 vs 引用类型在线程栈帧与堆内存中的真实布局"
  type="内存布局图"
  goal="用一张图同时打通「基本类型直接存值」「引用变量存地址门牌号」「多个引用可指向同一对象」三大直觉"
>

- **整体布局**：左侧为浅蓝色竖长框 `线程栈（main 方法栈帧）`，右侧为浅绿色大矩形 `堆内存（Heap）`。
- **核心元素与标注**：
  - 栈帧中 3 个局部变量格：
    - `int count` → 格子里直接写着数字 **`42`**（标注「基本类型：值就地存放」）。
    - `User u1` → 格子里写着地址 **`0x1A40`**。
    - `User u2` → 格子里写着同样地址 **`0x1A40`**（模拟 `User u2 = u1;`）。
    - `User empty` → 格子里写着 **`null`**（标注「空纸条，谁也不指，解引用必爆 NPE！」）。
  - 堆内存 `0x1A40` 处画一个 `User` 对象框，包含对象头与字段 `name -> "Alice"`。
- **关键流向与高亮**：从 `u1` 和 `u2` 同时画出两支箭头指向同一个 `0x1A40` 对象；用红色气泡注明「**改 `u2.name` 就是改 `0x1A40` 的字段，所以 `u1.name` 跟着变；但让 `u2 = new User("Bob")` 只是把 `u2` 的纸条改写成 `0x2B80`，`u1` 纹丝不动！**」。

</DiagramSlot>

## 2. 包装类、自动装箱/拆箱与 `IntegerCache (-128 ~ 127)`

### 2.1 为什么基本类型不够用，非要搞出 `Integer`、`Long` 等包装类？

想象两个场景：
1. 你要往 `ArrayList` 或 `HashMap` 里存一堆数字。Java 泛型在底层会被**擦除成 `Object`**（即编译完运行期容器里其实只按通用 `Object` 存对象，细节见第 3 篇），而 `int` 不是 `Object` 子类，放不进去！
2. 数据库有一列“用户年龄 `age`”，允许为空（`NULL`）。如果 Java DTO 字段写 `int age`，你根本无法区分“刚出生的婴儿 0 岁”和“用户没填年龄”。

于是 8 种基本类型各配了一个“对象外壳”叫**包装类**：`Byte`、`Short`、`Integer`、`Long`、`Float`、`Double`、`Character`、`Boolean`。

为了让你少写繁琐的 `Integer.valueOf(10)` 和 `.intValue()`，Java 5 引入了**自动装箱（Autoboxing）和自动拆箱（Unboxing）**——它们不是 JVM 魔法，而是 **`javac` 编译器悄悄替你插代码的语法糖**：
- `Integer x = 10;` → 编译后等价于 `Integer x = Integer.valueOf(10);`
- `int y = x;` → 编译后等价于 `int y = x.intValue();`

### 2.2 面试必考名场面：为什么 `127 == 127` 是 `true`，`128 == 128` 却是 `false`？

翻开 `Integer.valueOf(int i)` 的源码，真相简单得让人拍大腿：

```java
// JDK 源码核心逻辑：java.lang.Integer
public static Integer valueOf(int i) {
    // 默认 low = -128, high = 127（可通过 -XX:AutoBoxCacheMax=N 调大上限）
    if (i >= IntegerCache.low && i <= IntegerCache.high)
        return IntegerCache.cache[i + (-IntegerCache.low)];
    return new Integer(i);
}
```

小整数（`-128 ~ 127`）在程序里出现频率高到离谱（循环计数器、状态码、HTTP 枚举、数组小索引）。如果每次装箱都 `new` 一个新对象，堆里会瞬间塞满几十万个一模一样的小整数对象。所以 Java 启动时提前造好了一个**长度 256 的静态数组 `IntegerCache`**，存好 `-128` 到 `127`：
- 当你写 `Integer a1 = 127; Integer a2 = 127;`，两次 `valueOf(127)` 返回的是**缓存池里同一个对象的地址**，所以 `a1 == a2` 为 `true`！
- 当你写 `Integer b1 = 128; Integer b2 = 128;`，超出范围了，每次都会 `new Integer(128)`，堆里诞生了两个地址不同的对象，所以 `b1 == b2` 为 `false`！
- 顺带记住：`Byte` / `Short` / `Long` 也缓存 `-128 ~ 127`；`Character` 缓存 `0 ~ 127`；`Boolean` 直接复用 `TRUE`/`FALSE` 两个静态单例；而 **`Float` 和 `Double` 没有缓存**（浮点值分布太密集，缓存无意义）。

**铁律**：**比较两个包装类对象的数值是否相等，永远只用 `Objects.equals(a, b)` 或 `a.equals(b)`，严禁写 `==`！**（`a == b` 只会在“刚好踩中 `-128~127`”时给你制造“测试环境正常、线上用户 ID 大于 127 就全错”的恶性 Bug！）

### 2.3 自动拆箱的两颗隐形炸弹：`NullPointerException` 与循环性能暴跌

1. **直接拆箱 + 三目运算符隐形拆箱**：
   - `Integer count = null; int n = count;` → 编译器偷偷插入 `count.intValue()`，当场空指针！
   - 更阴险的是**三目运算符**：`boolean flag = true; Integer maybeNull = null; Integer r = flag ? maybeNull : 0;` ——明明接收变量也是 `Integer`，但右边两个分支一个是 `Integer`、一个是基本类型 `int`（`0`），按 Java 语言规范，两边必须统一对齐成 `int`，于是编译器悄悄把 `maybeNull` 拆箱成 `int`，再装箱回 `Integer`！哪怕你直觉上觉得“左边是 `Integer`，不该拆箱”，线上照样炸出 `NullPointerException`！
2. **循环里无意装箱**：如果写 `Long sum = 0L; for (int i = 0; i < 10_000_000; i++) sum += i;`，每一次 `sum += i` 都会先拆箱相加再 `new` 一个新的 `Long` 对象，平白制造一千万个垃圾对象拖慢 GC！累加变量务必用基本类型 `long sum = 0L;`。

## 3. `==` vs `equals()` 与 `hashCode()` 的生死契约

### 3.1 `==` 和 `equals()` 到底各自在比什么？

- **`==`**：永远只比**栈格子里躺着的原始比特**：
  - 对**基本类型**：直接比数值（`1 == 1.0` 为 `true`）。
  - 对**引用类型**：直接比**门牌号地址**（是不是堆里的同一个对象？）。
- **`equals(Object o)`**：是 `Object` 基类定义的方法，默认实现其实也就是 `return (this == obj);`！但像 `String`、`Integer`、`LocalDate` 和我们自己的业务值对象，都会**重写 `equals()`**，把语义改成“**内容/逻辑是否相等**”（比如两个 `OrderKey` 只要 `id` 和 `code` 一样就算同一个键）。

### 3.2 为什么全天下都在喊“重写 `equals()` 必须同时重写 `hashCode()`”？

我们先看 `HashMap` / `HashSet` 的查表规矩（底层原理详见 [集合源码解剖](/02-backend/java/06-collections-and-hashmap)）：当你把一个对象扔进 `HashSet` 时，它**不会**傻乎乎地挨个调所有老元素的 `equals()`，而是分两步走：
1. **先算 `hashCode()` 决定去哪个桶（Bucket）里放/找**；
2. **只有落进同一个桶里，才会进一步调用 `equals()` 确认是不是真相等**。

如果你只重写了 `equals()`，忘了重写 `hashCode()`，就会沿用 `Object.hashCode()`（通常与对象身份有关，两个 `new` 出来的不同对象哈希值大概率完全不一样！）：

<DiagramSlot
  id="java-base-03-equals-hashcode"
  title="只重写 equals() 漏写 hashCode() 时，HashSet 里的“对象失踪案”"
  type="左右对比图"
  goal="一眼看懂哈希容器“先看 hashCode 分桶、再看 equals 判重”的两步法则，瞬间记住不重写 hashCode 的灾难后果"
>

- **整体布局**：左右双栏。左栏画 `BadKey`（只重写 `equals`，未重写 `hashCode`）；右栏画 `GoodKey`（两者同时重写）。每个栏内画一个横排 4 格的哈希桶数组 `table[0..3]`。
- **核心元素与标注**：
  - **左栏 `BadKey`**：`bk1 = (1001, "SKU-A")` 的 `hashCode` 算出桶 **`#3`** 存入；`bk2 = (1001, "SKU-A")` 虽然 `bk1.equals(bk2) == true`，但因沿用 `Object.hashCode()` 算出桶 **`#1`**！结果：① `set.size()` 变成 **`2`**（重复对象成功混入！）；② 查询 `set.contains(new BadKey(1001, "SKU-A"))` 算出桶 **`#0`**，发现是空的，直接返回 **`false`**（明明存进去了却找不到！）。
  - **右栏 `GoodKey`**：`gk1` 和 `gk2` 都用 `Objects.hash(id, code)` 算出同一桶 **`#2`** → 触发 `equals()` 返回 `true` → 判定已存在！结果：`set.size() == 1`，`contains(new GoodKey(1001, "SKU-A"))` 返回 **`true`**。
- **关键流向与高亮**：底部醒目列出两条铁律：① **若 `a.equals(b)` 为 `true`，则 `a.hashCode() == b.hashCode()` 必须恒成立**；② **反之不要求**（两个不同对象哈希值相同叫“哈希碰撞”，允许落同桶后用 `equals` 区分）。

</DiagramSlot>

## 4. 终结最大谣言：为什么 Java 永远只有“值传递（Pass-by-Value）”？

很多教材甚至老程序员都会脱口而出：“Java 基本类型是值传递，对象是引用传递。” **这句话是错的！**

先把两个术语严格分清楚：
- **值传递（Pass-by-Value）**：调用方法时，把实参栈格子里躺着的内容**复制一份副本**塞给形参。方法里无论怎么修改形参格子本身，都绝对改不动调用方的那个实参格子。
- **引用传递（Pass-by-Reference）**：把调用方变量的**真实内存别名**直接交给方法（例如 C++ 的 `int& x`）。方法里执行 `x = 999` 或 `u = new User("Charlie")`，调用方手里的变量**本体**也会被直接换掉！

**Java 压根没有引用传递！** 当你把 `User u2 = new User("Alice")` 传给方法时，Java 确实复制了一份东西——**复制的是 `u2` 栈格子里那张“门牌号纸条”的副本！**
- 所以你在方法里顺着纸条去敲门、把房子里的墙漆成 Bob（`u.name = "Bob"`），**调用方顺着原纸条去看同一栋房子，当然看到 Bob**；
- 但如果你在方法里把形参纸条涂改掉，指向一栋新房子 `u = new User("Charlie")`，**改的只是形参的副本纸条，调用方钱包里那张原纸条依然指着 Alice 的房子！**

<DiagramSlot
  id="java-base-04-pass-by-value"
  title="Java 只有值传递：三组对照实验的栈帧与堆内存变化"
  type="三栏对比内存图"
  goal="彻底打破“对象是引用传递”的误区，用“复印门牌号纸条”模型让纯新手永不再错"
>

- **整体布局**：画布横向分三栏：`实验 A：交换 int`、`实验 B：改对象字段`、`实验 C：重赋对象引用`。每栏上层是 `main` 栈帧，中层是被调方法栈帧，下层是堆内存。
- **核心元素与标注**：
  - **实验 A（`swapPrimitives(x, y)`）**：`main` 的 `x=1, y=2` 拷贝值到形参 `a=1, b=2`；方法内交换后变成 `a=2, b=1`，但方法出栈销毁后，`main` 的 `x=1, y=2` **毫无变化**。
  - **实验 B（`mutateField(u1)`）**：`main` 的 `u1` 持有门牌号 `0x1A`；拷贝一份 `0x1A` 给形参 `u`；`u.name = "Bob"` 沿指针修改了堆中 `0x1A` 的字段；调用后 `main` 的 `u1` 依然指 `0x1A`，读到 **`"Bob"`**。
  - **实验 C（`reassignReference(u2)`）**：`main` 的 `u2` 持有 `0x2B`（Alice）；拷贝一份 `0x2B` 给形参 `u`；方法内执行 `u = new User("Charlie")` 后，**仅把形参 `u` 的纸条改写为 `0x3C`**，堆里新造一个 Charlie；方法返回后 `main` 的 `u2` 纸条仍是 `0x2B`，读到依然是 **`"Alice"`**！
- **关键流向与高亮**：在实验 C 用红框圈出「若是真正的引用传递，`u2` 应当变成 `0x3C` (Charlie)；但现实依然是 `0x2B` (Alice) — 铁证 Java 只有值传递！」。

</DiagramSlot>

### 4.1 顺水推舟：浅拷贝（Shallow Copy）vs 深拷贝（Deep Copy）

弄懂了“门牌号纸条”，浅拷贝和深拷贝也就一秒悟透：
- **浅拷贝**（例如默认的 `Object.clone()` 或直接拷贝字段引用）：给新对象造了一个外壳，但里面的引用字段（比如 `List<String> items`）**只抄了一份门牌号**！两个订单快照其实共用同一个 `items` 列表，外部往原列表里 `add("鼠标")`，新对象里的商品列表也跟着被污染！
- **深拷贝**：连同内部引用的子对象也**重新造一份独立副本**（例如用防御性拷贝 `List.copyOf(items)`、复制构造器，或者 JSON/专用映射器拷贝）。
- **高频彩蛋**：很多人以为 JDK 16+ 的 `record` 就绝对不可变了——**错！** `record` 只是帮字段加了 `final`（不准换纸条），如果字段类型是可变的 `ArrayList`，外部照样能往那个列表里塞元素篡改数据！**必须在 `record` 的紧凑构造器里写 `items = List.copyOf(items);` 才能真正实现深层不可变：**
```java
record OrderSnapshot(List<String> items) {} // ❌ 浅层：外部修改原 List 会污染快照
record SafeOrderSnapshot(List<String> items) {
    SafeOrderSnapshot { items = List.copyOf(items); } // ✅ 紧凑构造器里防御性拷贝成只读列表
}
```

## 5. 亲手跑一遍！JDK 25 实跑实验（`JavaBasicsLab.java`）

所有理论不如亲眼看一次控制台输出。实验代码已落盘在仓库 [`labs/java/basics/JavaBasicsLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/basics/JavaBasicsLab.java)，你可以直接打开仓库用下面命令复现（本机环境为 **JDK 25.0.5.1 LTS**）：

```bash
cd labs/java/basics
javac -encoding UTF-8 JavaBasicsLab.java
java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" JavaBasicsLab
```

下面是本机 JDK 25 的**真实运行输出**（一字未改）：

```text
=== 1. IntegerCache (-128 ~ 127) 与 == vs equals ===
127  == 127  : true | equals: true
128  == 128  : false | equals: true
-128 == -128 : true
-129 == -129 : false

=== 2. 浮点精度直觉（为何金额严禁用 double） ===
0.1 + 0.2 == 0.3 ? false (actual=0.30000000000000004)

=== 3. 自动拆箱隐形 NPE（含三目运算符陷阱） ===
直接拆箱 null 触发: NullPointerException
三目运算符 (flag ? maybeNull : 0) 触发: NullPointerException

=== 4. 值传递三组对照实验 ===
  swapPrimitives 方法内: a=2, b=1
  调用后 main 内: x=1, y=2
  mutateField 调用后: u1.name=Bob(字段被改)
  reassignReference 方法内: u.name=Charlie(新对象)
  reassignReference 调用后: u2.name=Alice

=== 5. 重写 equals 却漏写 hashCode 的 HashSet 事故 ===
BadKey  bk1.equals(bk2)=true | hashCodes=(1943105171, 1704856573) | set.size=2 | contains(new)=false
GoodKey gk1.equals(gk2)=true | hashCodes=(79001705, 79001705) | set.size=1 | contains(new)=true

=== 6. 浅拷贝 vs 防御性深拷贝（record 也挡不住可变字段） ===
shallow.items = [键盘, 鼠标(被外部偷偷篡改)]
safe.items    = [键盘]
```

**逐段划重点看懂每一行**：
- **第 1 段**：`127` 与 `-128` 踩中 `IntegerCache`，`==` 返回 `true`；一旦踏出边界（`128`、`-129`），立刻变成两个独立堆对象，`==` 返回 `false`，只有 `.equals()` 始终可靠。
- **第 3 段**：`flag ? maybeNull : 0` 这行看着完全像正常代码，却实打实抛出了 `NullPointerException`——上线后这种坑极难肉眼发现，Static Analyzer / SpotBugs 和代码评审都会重点盯它。
- **第 4 段**：`reassignReference` 方法内明明打印了 `Charlie`，返回 `main` 后 `u2.name` 依然是 `Alice`，**铁证 Java 只有值传递**。
- **第 5 段**：`BadKey` 明明 `equals` 为 `true`，但两个对象的 `hashCode` 一个是 `1943105171`、一个是 `1704856573`，放进 `HashSet` 后不仅没去重（`size=2`），再用等值新对象去查还直接返回 `false`！
- **第 6 段**：普通 `record OrderSnapshot` 的 `items` 被外部偷偷塞进了 `"鼠标(被外部偷偷篡改)"`，而加了 `items = List.copyOf(items)` 紧凑构造器的 `SafeOrderSnapshot` 稳如磐石。

## 6. 生产环境高频踩坑与进阶实战权衡视角

### 6.1 线上高频事故清单

1. **大客户 ID 突然查重失败**：开发用 `userId == otherUserId`（两个 `Long` 包装类）判断“是不是本人”，自测时测试账号 ID 是 `1`、`2`、`100` 全通过；上线后真实用户 ID 超过 `127`，所有权限校验全部判错！
2. **可变字段作 `HashMap` / `HashSet` Key**：哪怕你同时重写了 `equals` 和 `hashCode`，如果对象放进 `HashSet` 后又修改了参与计算哈希的字段（例如改了 `order.code`），下次查它时算出来的桶号变了，对象就永远滞留在老桶里**既查不到又删不掉，造成隐蔽内存泄漏**。**作 Key 的对象尽量全用 `final` 不可变字段（或直接用 `record`）！**
3. **`BigDecimal` 精度与 `equals` 坑**：不仅构造要用 `new BigDecimal("0.1")`（或 `BigDecimal.valueOf(0.1)`），而且比较数值大小必须用 `a.compareTo(b) == 0`，**不要用 `a.equals(b)`**——因为 `new BigDecimal("1.0").equals(new BigDecimal("1.00"))` 返回 **`false`**（它连标度 scale 也一起比！）。

### 6.2 选型权衡（Trade-off）与工程建议

- **DTO 字段用包装类 `Integer` 还是基本类型 `int`？**
  - **外部请求 DTO（如 `PATCH` 更新接口）和数据库 Entity**：优先用**包装类**（`Integer` / `Long`），这样能精确表达“前端没传这个字段（`null`），别覆盖成 `0`”。
  - **热点计算循环内部、大数组与明确的必填非空值**：优先用**基本类型**（`int` / `long`），彻底省掉对象头内存开销、缓存未命中和 GC 压力（例如一亿个 `int` 占 400 MB；一亿个 `Integer` 对象至少膨胀 4 倍以上！）。
- **深拷贝方案选型**：别再迷信 Java 原生 `Cloneable`（设计缺陷多、返回 `Object`、强转啰嗦、默认浅拷贝）或缓慢的原生反序列化深拷贝。生产里**手写复制构造器 / `record` + `List.copyOf` / 编译期生成代码工具（如 MapStruct）** 既类型安全又快如手写赋值。
- **往深处走**：弄清对象在堆里怎么存值之后，如果你想看看一个 `new User()` 的对象头 Mark Word 到底占几个字节、开启压缩指针怎么省内存，可以接着看 [字符串深度入门](/02-backend/java/02-strings-and-compact-strings)，再顺着路线走进 [JVM 内存与对象布局](/02-backend/java/07-jvm-memory-and-object-layout)。

## 7. 常见追问

**第 1 问（校招入门）：`==` 和 `equals()` 有什么区别？为什么大家都说包装类比较不能用 `==`？**
> 切入思路：“先讲栈格子存什么，再自然带出 `IntegerCache`。” `==` 比较的是栈里存放的值——基本类型直接比数值，引用类型比堆内存地址；而 `equals()` 默认也比地址，但 `String`、`Integer` 等类重写后比的是逻辑内容。包装类用 `==` 特别危险，因为 `Integer.valueOf()` 会把 `-128 ~ 127` 缓存成同一个对象实例，测试用小数字碰巧为 `true`，线上超过 `127` 就会 `new` 新对象变成 `false`。所以包装类判等一律用 `Objects.equals()`。

**第 2 问（校招进阶）：既然重写了 `equals()`，为什么还必须重写 `hashCode()`？不重写会怎样？**
> 切入思路：“从哈希容器两步查找规则讲，配合 `HashSet` 实测现象。” `HashMap` / `HashSet` 存取对象遵循“先算 `hashCode()` 定桶位，同桶内再调 `equals()` 判等”。如果只重写 `equals()`，两个逻辑相等的对象会因沿用 `Object.hashCode()` 算出不同桶号，导致集合出现重复元素，并且用等值新对象 `get`/`contains` 返回 `false`。规范要求：只要 `a.equals(b)` 为 `true`，`hashCode()` 必须相同；反过来哈希相同允许碰撞，靠 `equals()` 区分。

**第 3 问（社招 1 年）：Java 到底是值传递还是引用传递？有人说“基本类型是值传递，对象是引用传递”，你怎么反驳？**
> 切入思路：“定义 + 纸条比喻 + 重赋引用反证。” Java 永远只有**值传递**。传对象时，确实复制了一份实参——只不过栈里存的是对象在堆里的引用地址（门牌号），拷贝的是这份地址的副本。因此方法内顺着地址改对象字段（`u.name = "Bob"`）调用方能看到；但如果把形参重赋值为新对象（`u = new User("Charlie")`），调用方的原引用丝毫不变。要是真正的引用传递，调用方的变量本体早就被换掉了。

**第 4 问（社招 2 年）：线上如果出现一个很诡异的 `NullPointerException`，代码里既没有点调用方法也没有数组下标，可能是怎么回事？**
> 切入思路：“立刻联想到自动拆箱语法糖与三目运算符隐形坑！” 最常见就是 `Integer`/`Long`/`Boolean` 为 `null` 时发生了**自动拆箱**：比如赋给基本类型 `int`、在 `if (flag)` 里判布尔包装类、用 `a == 0` 比较包装类和基本类型，或者在三目运算符 `cond ? nullableInteger : 0` 中因为分支类型不齐被编译器强行插入 `.intValue()` 拆箱再装箱。另外也要排查 Stream/Collectors `toMap` 遇到 `null` value 或方法参数拆箱。

**第 5 问（架构进阶）：在高并发或大内存服务里，基本类型、包装类、`BigDecimal` 和 `record` 不可变对象该怎么做性能与正确性权衡？**
> 切入思路：“体现业务正确性优先 + 大规模内存/GC 成本意识。” 正确性红线放第一：金融金额禁用 `float`/`double`，用 `long` 存分或 `BigDecimal`（字符串构造、`compareTo` 判大小）；接口字段允许缺失时用包装类表达 `null` 语义，并配合构造校验尽早拦截空值。到了性能敏感路径（大批量统计循环、百万级缓存数组），绝不用包装类做累加器或大数组元素，避免无谓装箱制造 GC 压力；做 Map Key 或跨线程共享快照时优先使用 `record` 并在紧凑构造器里对可变集合做 `List.copyOf` 防御性深拷贝，既杜绝哈希失踪泄漏，又天生线程安全。
