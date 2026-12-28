---
title: Java 面向对象、异常体系与泛型擦除（PECS 通配符）
description: 用零基础直觉与 JDK 25 实跑实验打通 OOP 三大特性与动态分派、重载 vs 重写、抽象类 vs 接口与菱形继承、final/static/内部类泄漏、异常体系与 finally 吞异常陷阱、try-with-resources，以及泛型类型擦除与 PECS 法则。
---

# Java 面向对象、异常体系与泛型擦除（PECS 通配符）

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读完 [Java 零基础基石](/02-backend/java/01-basics-types-and-pass-by-value)
> **核心内容**：
> - 封装、继承、多态到底在解决什么工程痛苦？为什么**重载是编译期静态绑定**，而**重写是运行期动态分派**（靠 `vtable` 虚方法表）？
> - 既然接口能用 `default` 方法写实现，那今天**抽象类 vs 接口**还怎么选？为什么 Java 严禁类多继承却允许实现多个接口（菱形继承灾难）？
> - 为什么老工程师严禁在 `finally` 里写 `return`（它会直接把业务异常“人间蒸发”！）？`try-with-resources` 怎么逆序关闭连接并保住被抑制异常？
> - 亲眼验证 **JDK 25 泛型类型擦除**：为什么 `ArrayList` 装 `String` 和装 `Integer` 在运行期是**同一个 `Class`**？如何用 **`PECS` 法则（`? extends T` / `? super T`）** 一秒写对通配符？

## 0. 没有多态、异常和泛型之前，代码怎么失控的？

想象你正在写一个电商支付模块，老板说：“我们支持微信支付、支付宝、Stripe 银行卡。”
- **没有多态**：你的结算代码里会写满 `if ("WECHAT".equals(type)) ... else if ("ALIPAY".equals(type)) ... else if ("STRIPE".equals(type)) ...`——每接入一个新渠道，核心下单类都要改一遍、全量回归测试一遍。
- **没有异常机制**：每个底层方法只能靠返回 `-1`、`-2`、`null` 表示失败。只要有一个新手忘了 `if (ret == -1)`，程序就带着脏数据往下狂奔直到彻底炸毁。
- **没有泛型**：所有 `ArrayList` 里装的都是 `Object`，取出来全要手写强转 `(Order) list.get(0)`——编译期完全不管你是不是手滑塞进了一个 `String`，上线后用户一点开订单列表当场 `ClassCastException`！

**面向对象、异常体系与泛型**，就是 Java 用来把混乱的业务代码关进“安全契约笼子”里的三大基建。

## 1. 面向对象三大特性与方法分派真相

### 1.1 封装、继承、多态一句话直觉

- **封装（Encapsulation）**：把数据（字段）藏成 `private`，只暴露受控的业务方法（如 `withdraw(amount)`）。外部绝不能直接 `account.balance = -10000;`——规则和状态锁在一起，Bug 就有了单一防线。
- **继承（Inheritance）**：复用共性并建立 `is-a` 关系（`Dog extends Animal`）。*工程铁律*：千万别为了省几行代码乱用继承！继承是紧耦合（父类改一行可能崩掉所有子类），**优先用组合（`has-a`）**——把需要复用的能力作为字段传进来。
- **多态（Polymorphism）**：同一个接口引用 `PaymentChannel channel`，在运行期指向 `WechatPay` 就调微信、指向 `Alipay` 就调支付宝。调用方只依赖抽象契约，加新渠道时核心代码**一行不改**（开闭原则）。

### 1.2 面试必考：重载（Overload）vs 重写（Override）与方法表

很多新手分不清这两种长得很像的行为，其实只要记住 **“谁在什么时候做决定”**：
- **重载（Overload，编译期静态分派）**：同一个类里方法名相同、**参数列表不同**（类型/个数/顺序不同；**仅返回值不同不算重载！**）。编译器 `javac` 在编译期只看变量的**声明类型（静态类型）**，就早早把要调哪个方法写死在字节码里了！
- **重写（Override，运行期动态分派）**：子类重新定义父类的方法（签名相同，遵循 **“两同两小一大”**：方法名与参数同；子类返回值类型与抛出受检异常更小或相等；访问权限更大或相等）。JVM 在运行期会看堆里**实际住着哪个对象**，去该类的**虚方法表（`vtable`**，即每个类在方法区里维护的一张“方法真实入口地址对照表”，子类重写时就把对应格子的地址替换成自己的）里查出真正的方法入口执行！

<DiagramSlot
  id="java-oop-01-dispatch-vtable"
  title="重载（编译期静态绑定）vs 重写（运行期动态分派 vtable）"
  type="左右对比流程图"
  goal="彻底看懂 Animal pet = new Dog(); 时，为何 pet.speak() 调了 Dog 而 dispatchLabel(pet) 却调了 Animal！"
>

- **整体布局**：左右双栏。左栏标 `编译期 javac（重载 Overload）`；右栏标 `运行期 JVM（重写 Override）`。
- **核心元素与标注**：
  - 共同前提变量：`Animal pet = new Dog();`（标注「静态类型 = `Animal`，堆中实际对象类型 = `Dog`」）。
  - **左栏（重载静态绑定）**：`javac` 只看左边声明类型 `Animal`，无视堆里其实是 `Dog`，直接在字节码里写死调用 `dispatchLabel(Animal)`！（标注红灯「不会根据运行期真实对象变脸！」）
  - **右栏（重写动态分派）**：字节码生成 `invokevirtual Animal.speak()` → 运行期 JVM 沿着 `pet` 指针摸到堆里的 `Dog` 对象头 → 顺着 `Klass` 指针查 **`Dog` 的 vtable（虚方法表）** → `speak` 槽位早已被重写覆写为 `Dog.speak()` 的地址 → 执行打印 `"汪汪"`！
- **关键流向与高亮**：底部总结口诀：**「重载看声明类型（编译期决定），重写看实际对象（运行期决定）」**。

</DiagramSlot>

### 1.3 抽象类 vs 接口，以及“为什么 Java 不支持类多继承”

**菱形继承灾难（Diamond Problem）**：假如允许 `class D extends B, C`，而 `B` 和 `C` 都继承自 `A` 并各自定义了不同的 `int count` 字段与 `run()` 方法。那么当你调用 `d.run()` 或读写 `d.count` 时，编译器根本不知道该走 `B` 还是 `C`、对象内存里到底该留几份 `A` 的字段——这就是臭名昭著的菱形歧义灾难！

所以 Java 规定：**类只能单继承，但可以实现（`implements`）多个接口**。
- **既然 JDK 8+ 给接口加了 `default` 方法，万一两个接口都有同名 `default` 方法怎么办？** Java 用简单粗暴的规则彻底消除了歧义——**编译器直接报错，强制你在实现类里自己重写这个方法**（可以通过 `InterfaceA.super.foo()` 显式指定调哪个）。
- **今天抽象类 vs 接口怎么选？**

| 对比维度 | 抽象类（`abstract class`） | 接口（`interface`） |
| --- | --- | --- |
| **语义本质** | **`is-a` 血缘家族**（如 `AbstractPayment`） | **`can-do` 能力契约**（如 `Refundable`、`Serializable`） |
| **成员字段** | 可以有普通实例字段、状态与构造器 | 只能有 `public static final` 常量（无状态！） |
| **继承/实现数量** | 单继承 | 多实现 |
| **方法能力** | 任意访问权限方法 + 抽象方法 | 抽象方法、`default` 默认方法、`static` 工具方法、`private` 辅助方法（JDK 9+） |
| **工程优选** | 需要共享**状态字段**或模板方法骨架 | **对外暴露能力与解耦（90% 默认先写接口！）** |

### 1.4 `final`、`static` 与非静态内部类的隐形内存泄漏坑

- **`final` 三板斧**：修饰类 = 不能被继承（如 `String`）；修饰方法 = 不能被重写；修饰变量 = 栈里的基本值或引用地址不能再改（**注意：引用指向的堆对象字段本身依然可变！**）。
- **`static`**：属于“类”而不是某个对象实例，随类加载初始化（如工具方法、静态常量）。记住静态方法**不能被重写**（只有隐藏，按声明类型静态绑定）。
- **非静态内部类隐形内存泄漏（线上高发！）**：你在 `OrderService` 里写了一个非静态内部类 `class Task implements Runnable {}` 或匿名内部类，并把它丢进了长生命周期的线程池/全局监听器列表。你以为它只拿了一个字符串，其实 **`javac` 偷偷往它构造器里塞了一个 `this$0` 指针，死死拽住了整个外部 `OrderService` 对象！** 只要任务没完，外部大对象永远无法被 GC 回收！**铁律：内部类能加 `static` 一律写成 `static class`（静态内部类不持有外部引用）！**

## 2. 异常体系：`finally` 吞异常陷阱与 `try-with-resources`

### 2.1 `Throwable` 家族树与受检 vs 非受检之争

<DiagramSlot
  id="java-oop-02-exception-tree"
  title="Java 异常体系家族树：Error vs Checked Exception vs RuntimeException"
  type="树状分类架构图"
  goal="一口气理清哪些异常业务代码绝不该吞、哪些必须捕获、以及为什么现代 Spring 开发几乎全用 RuntimeException"
>

- **整体布局**：顶部根节点 `Throwable`，分叉为左右两大分支 `Error` 与 `Exception`；`Exception` 再分叉为 `受检异常 (Checked)` 与 `非受检异常 (RuntimeException)`。
- **核心元素与标注**：
  - **左侧 `Error`（标红「JVM 级绝症，不要 catch！」）**：`OutOfMemoryError`、`StackOverflowError`、`NoClassDefFoundError`——表示虚拟机身负重伤，业务代码强行接住只会掩盖现场。
  - **中间 `Checked Exception`（标黄「编译器强逼你处理」）**：`IOException`、`SQLException`、`ClassNotFoundException`——继承自 `Exception` 但不继承 `RuntimeException`。方法不 `try-catch` 或 `throws` 就编译不过。
  - **右侧 `RuntimeException`（标绿「现代业务异常主力！」）**：`NullPointerException`、`IllegalArgumentException`、`IndexOutOfBoundsException` 及自定义 `BizException`——编译器不强迫层层写 `throws`。
- **关键流向与高亮**：底部注记「**为何现代 Java（Spring `@Transactional` 默认规则）偏爱 `RuntimeException`？** ① 受检异常会让调用链每一层都污染 `throws IOException`，一旦底层换实现全栈都要改签名；② Spring 声明式事务默认**只对 `RuntimeException` 和 `Error` 回滚**，抛受检异常默认竟然会提交脏事务（除非显式配 `rollbackFor = Exception.class`）！」

</DiagramSlot>

### 2.2 千万别在 `finally` 里写 `return`！

新手常问：“`try` 里有 `return`，`finally` 还会执行吗？” **会！** 而且在执行 `try` 的 `return` 之前，`finally` 会插队先跑完。
- 真正恐怖的是在 `finally` 里**也写 `return`**，这会引爆两个恶性事故：
  1. **强行覆盖 `try` 里的返回值**：`try { return 1; } finally { return 2; }` → 最终返回 `2`；
  2. **彻底吞没业务异常！**：`try { throw new IllegalStateException("扣款失败"); } finally { return 999; }` → **异常连个日志都没有直接人间蒸发，调用方欢欢喜喜拿着 `999` 以为成功了！**

### 2.3 `try-with-resources`：告别手写 `finally close()` 地狱

老代码关数据库连接和流，光写 `try-catch-finally` 套娃 `if (conn != null) conn.close()` 就要二十行，而且万一 `try` 业务抛了异常、`finally` 里的 `close()` 也抛了异常，`close()` 的新异常会**把真正根因的主异常无情顶掉覆盖！**

JDK 7 引入 **`try-with-resources`**（凡是实现 `AutoCloseable` 接口的资源都能用）：
- 编译器自动生成隐藏的 `finally` 块，按声明的**逆序**关闭资源（先关 `Statement`，再关 `Connection`）；
- 如果业务代码和 `close()` 同时抛异常，**主异常原封不动保留**，`close()` 抛出的副异常会被温柔地挂进主异常的 **`Suppressed`（被抑制异常）列表**，排查根因一清二楚！（马上在实跑实验里亲眼看！）

## 3. 泛型深度启蒙：类型擦除真相与 `PECS` 万能法则

### 3.1 为什么 Java 选择了“类型擦除（Type Erasure）”这个有妥协的设计？

泛型（Generics）让编译器在编译期帮你拦住“往 `List` 里塞错类型”，而且免去满屏 `(Order) list.get(0)` 强转。

但 Java 5（2004 年）才引入泛型，当时全球已经有数千万行非泛型旧代码在跑。为了保证 **100% 向后兼容老字节码（无需大改 JVM 虚拟机指令集）**，Java 做了一个极其著名的妥协决定：**只在编译期检查泛型类型，编译成 `.class` 字节码时把泛型参数全部擦除掉！**
- 没指定上界（如 `T`）→ 擦除成 `Object`；
- 指定了上界（如 `T extends Number`）→ 擦除成 `Number`；
- 然后在每次读取元素的地方，**编译器偷偷帮你插一条 `(String)` 强转指令（`checkcast`）**。

<DiagramSlot
  id="java-oop-03-type-erasure"
  title="Java 泛型类型擦除：源码世界 vs 编译后的字节码世界"
  type="左右转换对比图"
  goal="一口气看透为什么运行时 ArrayList(String) 和 ArrayList(Integer) 是同一个类、为什么不能 new T()、以及堆污染为何在读取时才爆雷"
>

- **整体布局**：左侧框为 `开发者源码 (.java)`，中间画一枚漏斗/橡皮擦箭头标「`javac` 编译期检查 + 类型擦除」，右侧框为 `JVM 字节码与运行时 (.class)`。
- **核心元素与标注**：
  - 左侧：`List<String> s = new ArrayList<>();`、`List<Integer> i = new ArrayList<>();`、`String x = s.get(0);`。
  - 右侧：`List s = new ArrayList();`、`List i = new ArrayList();`、`String x = (String) s.get(0);`（红色气泡圈出 **`(String)` 编译器暗插强转！**）。
  - 底部列出由类型擦除直接衍生的 4 大限制：① `s.getClass() == i.getClass()` 恒为 **`true`**（都是 `java.util.ArrayList`）；② **不能写 `new T()` 或 `new T[10]`**（运行时根本不知道 `T` 是谁）；③ **不能用基本类型** `List<int>`（擦除后是 `Object`，装不下 `int`）；④ **不能写 `if (obj instanceof List<String>)`**。
- **关键流向与高亮**：标注「顺带明白为什么方法 `void f(List<String> a)` 和 `void f(List<Integer> b)` 不能共存重载——擦除后签名一模一样都是 `f(List)`！」

</DiagramSlot>

*(小彩蛋：顺便听过“泛型是伪泛型，但反射能拿到类字段上的 `List<String>`？”——没错！**对象实例本身**运行时确实没有泛型信息，但类的元数据签名 `Signature` 属性里保留了字段/方法声明的泛型信息，Jackson 反序列化 JSON 数组、Spring 泛型注入就是靠 `ParameterizedType` 读这个属性工作的！)*

### 3.2 破除最痛的泛型卡点：为什么 `List<Dog>` 不是 `List<Animal>`？`PECS` 是什么？

很多新手写 `List<Animal> list = new ArrayList<Dog>();` 发现编译报错，一脸懵：“狗难道不是动物吗？！”

**设想一下如果编译器放行了会怎样**：
```java
List<Dog> dogs = new ArrayList<>();
List<Animal> animals = dogs; // 假如允许！
animals.add(new Cat());      // 完全合法，猫也是动物！
Dog d = dogs.get(0);         // BOOM! 你从狗笼子里抓出了一只猫！
```

所以 Java 泛型默认是**不变（Invariant）** 的：`Dog` 是 `Animal` 子类，但 `List<Dog>` 和 `List<Animal>` **毫无继承关系**！

那我真的想写一个通用的 `copy(src, dest)` 方法，把 `List<Integer>` 里的数字拷贝进 `List<Number>` 怎么办？这就请出了泛型通配符的终极神器——**`PECS` 法则（Producer Extends, Consumer Super）**：

<DiagramSlot
  id="java-oop-04-pecs-wildcards"
  title="PECS 法则一图通关：? extends T（只读生产者）vs ? super T（只写消费者）"
  type="左右边界对比图"
  goal="不用再死记“上界不能写、下界不能读”，一眼推导出每个通配符到底允许 add 还是 get"
>

- **整体布局**：左右双栏，中央画一条自上而下的继承箭头 `Object → Number → Integer`。
- **核心元素与标注**：
  - **左栏：`List<? extends Number>`（Producer Extends，生产者——只往外取！）**
    - 可接收：`List<Number>`、`List<Integer>`、`List<Double>`。
    - **允许 `get()`**：取出来的元素**一定至少是个 `Number`**（安全！）。
    - **禁止 `add(new Integer(1))`**（标红叉）：因为真实容器可能是 `List<Double>`，塞 `Integer` 会毁掉类型安全！（唯一例外是 `add(null)`）。
  - **右栏：`List<? super Integer>`（Consumer Super，消费者——只往里塞！）**
    - 可接收：`List<Integer>`、`List<Number>`、`List<Object>`。
    - **允许 `add(new Integer(1))`**（标绿勾）：不管真实容器是 `Integer`、`Number` 还是 `Object` 列表，**`Integer` 一定是它们的子类，绝对塞得进去！**
    - **限制 `get()`**：取出来只能当成最顶层的 **`Object`**（因为你不知道真实容器到底多宽）。
- **关键流向与高亮**：画一个流向箭头把左栏“生产者 `src`”的数据搬进右栏“消费者 `dest`”，下方标出 JDK 标准库 `Collections.copy` 的经典签名：`static <T> void copy(List<? extends T> src, List<? super T> dest)`！

</DiagramSlot>

## 4. 亲手跑一遍！JDK 25 实跑实验（`OopAndGenericsLab.java`）

实验代码位于仓库 [`labs/java/basics/OopAndGenericsLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/basics/OopAndGenericsLab.java)：

```bash
cd labs/java/basics
javac -encoding UTF-8 OopAndGenericsLab.java
java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" OopAndGenericsLab
```

本机 **JDK 25.0.5.1 LTS 真实输出**：

```text
=== 1. 重载（编译期静态绑定）vs 重写（运行期动态分派） ===
静态类型 Animal、实际对象 Dog：
  pet.speak()        -> Dog.speak(): 汪汪
  dispatchLabel(pet) -> 命中重载 dispatchLabel(Animal)
  dispatchLabel((Dog)pet) -> 命中重载 dispatchLabel(Dog)

=== 2. finally 覆盖返回值与吞异常陷阱 ===
finallyOverwriteReturn()  = 2
finallySwallowException() = 999 (异常竟然人间蒸发了!)

=== 3. try-with-resources 逆序关闭与被抑制异常 ===
  [打开] DB连接
  [打开] Statement
  [关闭] Statement
  [关闭] DB连接
  主异常: SQL 执行异常
  被抑制异常(Suppressed): [Statement close 失败, DB连接 close 失败]

=== 4. 泛型类型擦除真相与堆污染事故 ===
strList.getClass() == intList.getClass() : true
运行时类名: java.util.ArrayList
读取第 2 个元素时爆发: ClassCastException -> class java.lang.Integer cannot be cast to class java.lang.String (java.lang.Integer and java.lang.String are in module java.base of loader 'bootstrap')

=== 5. PECS 通配符实战：List<Integer> 拷贝到 List<Number> ===
nums = [10, 20, 30]
```

**重点回味第 3 段和第 4 段**：
- 第 3 段清楚打印了打开顺序 `DB连接 → Statement`，关闭顺序自动反转成 **`Statement → DB连接`**；而且 `SQL 执行异常` 没有被两个 `close 失败` 覆盖掉，两个副异常整整齐齐躺在 `getSuppressed()` 里！
- 第 4 段证明了**堆污染不是在 `raw.add(12345)` 那一行炸的，而是在 `strList.get(1)` 读取时才被编译器暗插的 `(String)` 强转炸出来**！这就是为什么线上看到 `ClassCastException` 往往要往回追溯真正塞错数据的源头。

## 5. 生产环境高频踩坑与进阶实战权衡视角

### 5.1 线上高频事故清单

1. **吞掉异常或 `e.getMessage()` 直接丢堆栈**：写了 `catch (Exception e) { log.error("报错了: {}", e.getMessage()); }`（没把 `e` 作为最后一个参数传给日志框架！）——像 `NullPointerException` 有时候 `getMessage()` 干脆是 `null`，线上排障两眼一抹黑。**铁律：打日志务必写 `log.error("业务上下文 id={}", id, e);` 保留完整堆栈！**
2. **用异常控制正常业务分支**：在循环里靠抛 `NumberFormatException` 判断字符串是不是数字。构造异常对象时需要调用 native 方法抓取完整**调用栈快照（`fillInStackTrace`）**，比普通 `if` 慢几十上百倍！正常校验绝不要抛异常。
3. **非静态内部类/匿名类被长生命周期容器持有**：在 Android/后端定时任务/缓存回调中漏加 `static`，悄悄泄漏整个外部 Service 或大数组对象。
4. **用原生类型（Raw Type `List`）或强转消除泛型警告**：`@SuppressWarnings("unchecked")` 一时爽，上线后 `ClassCastException` 查到凌晨三点。

### 5.2 选型权衡（Trade-off）与演进视角

- **接口 vs 抽象类 + 组合**：现代 Java（尤其 Spring 微服务）推崇 **“面向接口编程 + 组合优先于继承 + 浅层继承（不超过 2~3 层）”**。复杂的行为差异用策略模式 + 接口实现表达，别动辄搭一座五层 `Base→Abstract→Common→Default→Biz` 的继承迷宫。
- **Java 类型擦除 vs C# 具化泛型 vs Rust 单态化**：Java 换来了**极致二进制兼容与较小字节码体积**，代价是无法 `new T()`、基本类型泛型需装箱（好消息：Java 社区的 **Project Valhalla** 长期演进目标正是解决值类型与泛型的性能鸿沟——即让轻量数据类能像基本类型 `int` 那样去掉对象头和装箱开销、紧凑拍平存储）；而 Rust 在编译期给每个类型生成独立机器码（单态化），运行零开销但编译慢、体积大。
- 学会 OOP/接口/异常/泛型之后，下一步进入 [反射、注解与现代 Java](/02-backend/java/04-reflection-annotations-and-modern-java)，看看 Spring、Jackson 这些框架怎么靠反射和注解在运行期操控这些类。

## 6. 常见追问

**第 1 问（校招入门）：重载和重写的区别是什么？`Animal a = new Dog();` 调用重载方法和重写方法分别走哪个？**
> 切入思路：“直接区分编译期静态绑定 vs 运行期动态分派。” 重载是同一类内方法名相同、参数列表不同，由 `javac` 在编译期只看变量的**声明类型**决定；重写是子类覆盖父类同名同参方法，由 JVM 在运行期通过堆里实际对象的 `Klass` 查虚方法表（vtable）动态决定。所以 `a.speak()` 走 `Dog` 的重写版本，而 `dispatchLabel(a)` 依然命中参数为 `Animal` 的重载版本。

**第 2 问（校招进阶）：JDK 8 之后接口已经有了 `default` 方法，那它和抽象类还有什么本质区别？**
> 切入思路：“从状态、单继承/多实现、语义契约切入。” 最根本的区别是**状态和继承数量**：抽象类可以有实例字段和构造器，用来承载 `is-a` 血缘和共享状态模板，但受制于 Java 单继承（避免菱形继承字段/方法歧义）；接口不能有实例状态字段（只能有常量），但可以多实现，用来表达 `can-do` 能力契约。万一两个接口 `default` 方法冲突，Java 强制实现类显式重写解决歧义。

**第 3 问（社招 1~2 年）：`finally` 一定会执行吗？里面写 `return` 会发生什么？`try-with-resources` 比手写 `finally close()` 强在哪？**
> 切入思路：“先讲极少不执行场景，再直击吞异常与 `Suppressed`。” 正常情况下 `finally` 都会在 `try`/`catch` 返回或抛异常前执行（除非遇到 `System.exit()`、守护线程随着主线程结束或断电崩溃）。如果在 `finally` 里写 `return`，不仅会覆盖 `try` 的返回值，还会**直接吞掉 `try` 抛出的异常**，酿成严重静默故障。`try-with-resources` 会自动按声明逆序调用 `AutoCloseable.close()`，最重要的是当主流程与 `close()` 同时抛异常时，它不会覆盖主异常，而是把关闭异常放进 `getSuppressed()` 保留完整现场。

**第 4 问（社招 2~3 年）：Java 泛型为什么不能写 `new T()` 和 `List<int>`？既然擦除了，为什么 Jackson 还能把 JSON 反序列化成 `List<Order>`？**
> 切入思路：“讲清编译期擦除 vs 元数据 `Signature` 保留的精细差异。” Java 为了向后兼容旧字节码采用编译期类型擦除：`T` 会被擦成 `Object`（或上界类型），基本类型无法当 `Object` 用，所以不能 `List<int>`；运行期实例也不携带 `T` 信息，因此不能 `new T()` 或 `instanceof List<String>`。但**类字节码的 `Signature` 属性仍保留了字段/方法声明及匿名子类（如 Jackson 的 `TypeReference<List<Order>>`）的泛型签名**，框架正是靠反射读取 `ParameterizedType` 拿到目标元素类型完成反序列化的。

**第 5 问（架构进阶）：日常设计通用 SDK 或工具方法时，你怎么用 `PECS` 避免调用方被泛型限制卡死？**
> 切入思路：“直接拿 `Collections.copy` 和常见业务批处理举例。” Java 泛型是不变的，`List<Dog>` 不是 `List<Animal>`。如果我写一个**只从集合读数据**的公共工具方法（如批量算账单总额 `sum(List<? extends Payable> items)`），必须用 `? extends`，否则调用方传 `List<Order>` 会编译报错；如果方法**只往集合写入数据**（如 `exportTo(List<? super OrderEvent> target)`），就用 `? super`，允许调用方传 `List<Object>` 或 `List<Event>` 接收；既读又写则老老实实保持精确类型 `List<T>`。同时在设计底层基类时尽量避免 `Checked Exception` 污染调用链，统一以结构化错误码 `RuntimeException` 配合全局异常边界处理。
