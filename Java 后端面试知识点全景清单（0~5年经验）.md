# Java 后端面试知识点全景清单（0~5年经验）

> **核心定位**：专治「清单太粗、很多考点一笔带过」的痛点！本清单将 Java 后端校招到 5 年社招的全部高频考点拆解为 **15 大模块 · 47 个细分专题 · 330 条独立可打卡的原子知识点**（展开覆盖上千个面试追问踩分点），每条均给出**面试官真实问法 + 核心踩分要点 / 源码细节 / 避坑指南**，照着从头到尾逐条攻克打勾即可一步到位。
**配套资料**：👉 [LeetCode 面试手撕算法全景题单（428 题直达链接）](./leetcode-interview-guide.md) ｜ 👉 [Java 面试高频算法模板速查表](./java-algorithm-templates.md)
> 

---

## 星级与工作年限对照标准（请先对号入座）

能力要求**向下兼容**（高年限必须稳拿低星级所有条目，并能结合源码或生产案例展开）：

| 星级 | 对应经验阶段 | 掌握标准与面试定位 |
| --- | --- | --- |
| **`★`** | **校招 / 实习 / 0～1 年必背** | **校招底线基本盘**：科班基础 + Java/集合/并发/JVM/网络/OS/MySQL/Redis/Spring 核心高频八股，答不上来校招基本直接挂 |
| **`★★`** | **校招大厂拉分 · 1～3 年必会** | **底层源码 + 实战排错**：大厂校招（字节/阿里/腾讯/美团/拼多多）高频深挖项，也是 1～3 年社招的绝对底线 |
| **`★★★`** | **3～5 年（高级开发 / P6）核心** | **高并发/分布式方案 + 线上疑难根因定位**：缓存一致性、分库分表、分布式事务选型、死锁/OOM/GC 实战排查与复杂场景设计 |
| **`★★★★`** | **5 年冲刺 / SSP 拔高加分项** | **前沿演进与架构权衡（Trade-off）**：虚拟线程 Pinning、分代 ZGC、字节码探针、多级缓存同步、DDD 落地权衡；校招了解即可，3～5 年答出来直接强定级 |

> **校招生打卡建议**：第一轮先无脑通刷全部 **`★`**（打牢地基），第二轮攻克全部 **`★★`**（冲大厂 Offer 必备），第三轮挑 **`★★★`** 里的热点场景题（如防超卖、订单超时取消、秒杀基础）补齐项目深度！
> 

---

## 目录导航

- [一、Java 语言基础与现代版本演进](about:blank#%E4%B8%80java-%E8%AF%AD%E8%A8%80%E5%9F%BA%E7%A1%80%E4%B8%8E%E7%8E%B0%E4%BB%A3%E7%89%88%E6%9C%AC%E6%BC%94%E8%BF%9B)
- [二、Java 集合框架全源码细化](about:blank#%E4%BA%8Cjava-%E9%9B%86%E5%90%88%E6%A1%86%E6%9E%B6%E5%85%A8%E6%BA%90%E7%A0%81%E7%BB%86%E5%8C%96)
- [三、Java 并发编程与 JUC](about:blank#%E4%B8%89java-%E5%B9%B6%E5%8F%91%E7%BC%96%E7%A8%8B%E4%B8%8E-juc)
- [四、JVM 底层原理、GC 与线上排错](about:blank#%E5%9B%9Bjvm-%E5%BA%95%E5%B1%82%E5%8E%9F%E7%90%86gc-%E4%B8%8E%E7%BA%BF%E4%B8%8A%E6%8E%92%E9%94%99)
- [五、计算机网络（校招高权重）](about:blank#%E4%BA%94%E8%AE%A1%E7%AE%97%E6%9C%BA%E7%BD%91%E7%BB%9C%E6%A0%A1%E6%8B%9B%E9%AB%98%E6%9D%83%E9%87%8D)
- [六、操作系统与 Linux 实战（校招高权重）](about:blank#%E5%85%AD%E6%93%8D%E4%BD%9C%E7%B3%BB%E7%BB%9F%E4%B8%8E-linux-%E5%AE%9E%E6%88%98%E6%A0%A1%E6%8B%9B%E9%AB%98%E6%9D%83%E9%87%8D)
- [七、Spring、Spring Boot 与 MyBatis 生态](about:blank#%E4%B8%83springspring-boot-%E4%B8%8E-mybatis-%E7%94%9F%E6%80%81)
- [八、MySQL 深度原理、锁、日志与调优](about:blank#%E5%85%ABmysql-%E6%B7%B1%E5%BA%A6%E5%8E%9F%E7%90%86%E9%94%81%E6%97%A5%E5%BF%97%E4%B8%8E%E8%B0%83%E4%BC%98)
- [九、Redis 核心原理与高并发缓存](about:blank#%E4%B9%9Dredis-%E6%A0%B8%E5%BF%83%E5%8E%9F%E7%90%86%E4%B8%8E%E9%AB%98%E5%B9%B6%E5%8F%91%E7%BC%93%E5%AD%98)
- [十、消息队列（Kafka / RocketMQ / RabbitMQ）](about:blank#%E5%8D%81%E6%B6%88%E6%81%AF%E9%98%9F%E5%88%97kafka--rocketmq--rabbitmq)
- [十一、微服务架构、RPC 与分布式基础](about:blank#%E5%8D%81%E4%B8%80%E5%BE%AE%E6%9C%8D%E5%8A%A1%E6%9E%B6%E6%9E%84rpc-%E4%B8%8E%E5%88%86%E5%B8%83%E5%BC%8F%E5%9F%BA%E7%A1%80)
- [十二、搜索引擎（Elasticsearch）与常用 NoSQL](about:blank#%E5%8D%81%E4%BA%8C%E6%90%9C%E7%B4%A2%E5%BC%95%E6%93%8Eelasticsearch%E4%B8%8E%E5%B8%B8%E7%94%A8-nosql)
- [十三、设计模式、代码规范与软件工程](about:blank#%E5%8D%81%E4%B8%89%E8%AE%BE%E8%AE%A1%E6%A8%A1%E5%BC%8F%E4%BB%A3%E7%A0%81%E8%A7%84%E8%8C%83%E4%B8%8E%E8%BD%AF%E4%BB%B6%E5%B7%A5%E7%A8%8B)
- [十四、Nginx、容器化（Docker/K8s）、监控与安全](about:blank#%E5%8D%81%E5%9B%9Bnginx%E5%AE%B9%E5%99%A8%E5%8C%96dockerk8s%E7%9B%91%E6%8E%A7%E4%B8%8E%E5%AE%89%E5%85%A8)
- [十五、高频场景设计题与简历/面试实战](about:blank#%E5%8D%81%E4%BA%94%E9%AB%98%E9%A2%91%E5%9C%BA%E6%99%AF%E8%AE%BE%E8%AE%A1%E9%A2%98%E4%B8%8E%E7%AE%80%E5%8E%86%E9%9D%A2%E8%AF%95%E5%AE%9E%E6%88%98)

---

## 一、Java 语言基础与现代版本演进

### 1.1 基本类型、封装与面向对象

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 8 种基本数据类型与字节数 | `★` | `byte(1)/short(2)/int(4)/long(8)/float(4)/double(8)/char(2)/boolean(JVM按int或byte处理)`；默认值（局部变量无默认值） |
| ☐ | 自动装箱/拆箱与 `Integer` 缓存池 | `★` | 装箱调 `Integer.valueOf()`、拆箱调 `intValue()`；`IntegerCache` 默认缓存 `-128~127`，超出区间 `==` 比较地址返回 `false`；`null` 自动拆箱报 NPE |
| ☐ | Java 为什么只有「值传递」 | `★` | 基本类型传值拷贝；对象类型传「引用地址的拷贝」——修改对象内部字段影响原对象，但把形参重新 `new` 指向别处不影响外部引用 |
| ☐ | `==` 与 `equals()` 的区别 | `★` | `==` 对基本类型比值、对引用类型比内存地址；`Object.equals()` 默认就是 `==`，`String`/`Integer` 等重写为比较内容 |
| ☐ | 为什么重写 `equals` 必须重写 `hashCode` | `★` | 契约：`a.equals(b)==true` 必有 `a.hashCode()==b.hashCode()`（反之未必）；违背会导致 `HashMap`/`HashSet` 认为逻辑相等的两个对象落到不同桶，查不到或去重失败 |
| ☐ | 封装、继承、多态与动态分派 | `★` | 多态三条件：继承、重写、父类引用指向子类对象；编译看左边类型、运行看右边实际类型（字节码 `invokevirtual` 查虚方法表 vtable） |
| ☐ | 方法重载（Overload）vs 重写（Override） | `★` | 重载：同类同名不同参（编译期静态分派，不能仅靠返回值区分）；重写：子类覆写父类方法（两同两小一大：方法名参数同，返回值/异常更小，访问权限更大） |
| ☐ | 抽象类 vs 接口（含 JDK 8/9 演进） | `★` | 抽象类单继承、可有构造器与成员变量（is-a）；接口多实现、变量默认 `public static final`（like-a）；JDK 8 接口新增 `default`/`static` 方法，JDK 9 新增 `private` 方法 |
| ☐ | `final` 关键字的全部语义 | `★` | 修饰类（不可继承如 `String`）、方法（不可重写）、变量（基本类型值不变、引用类型指向不变但内部内容可变）；JMM 中还保证构造完成前对 `final` 域的写入对其他线程可见 |
| ☐ | `static` 与类/对象初始化执行顺序 | `★` | 静态变量/静态块属于类只加载一次；继承初始化顺序：父静态 → 子静态 → 父普通块与构造 → 子普通块与构造 |
| ☐ | 深拷贝 vs 浅拷贝 | `★` | 浅拷贝只拷贝基本类型和对象引用（共享内部可变对象）；深拷贝连内部引用对象一起递归新建（实现：重写 `clone` / 序列化 / MapStruct） |
| ☐ | `BigDecimal` 金融计算避坑 | `★` | 浮点二进制精度丢失（`0.1+0.2!=0.3`）；**必用 `new BigDecimal("0.1")` 或 `BigDecimal.valueOf(0.1)`**；除法必指定舍入模式防除不尽抛异常；判等用 `compareTo()==0` 而非 `equals()`（`1.0` 与 `1.00` 标度不同） |

### 1.2 字符串与常用核心类

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `String` 为什么设计成不可变 | `★` | 1. 线程安全；2. 支持字符串常量池复用省内存；3. 缓存 `hash` 字段加速 `HashMap` 查找；4. 安全性（网络连接、文件路径、类加载参数防篡改）；JDK 9 内部从 `char[]` 改为 `byte[] + coder`（Latin1 省一半内存） |
| ☐ | 字符串常量池与 `String.intern()` | `★★` | JDK 7+ 字符串常量池在**堆**中；字面量放常量池，`new String("abc")` 在堆新建对象（若池无则再建一个）；`intern()`：池有返回池引用，池无则把堆中引用放入池并返回 |
| ☐ | `String` / `StringBuilder` / `StringBuffer` | `★` | `String` 不可变；`StringBuilder` 可变非线程安全（单线程/局部变量首选）；`StringBuffer` 方法加 `synchronized` 线程安全；循环内用 `+` 拼接会反复 `new StringBuilder` 浪费内存 |
| ☐ | `Object` 类的核心方法 | `★` | `getClass`、`hashCode`、`equals`、`toString`、`clone`、`wait`/`notify`/`notifyAll`、`finalize`（JDK 9 已废弃，不要用来释放资源） |
| ☐ | `SimpleDateFormat` 线程不安全与 `LocalDateTime` | `★` | `SimpleDateFormat` 内部共享可变 `Calendar` 成员变量，多线程并发格式化会报错或串日期；解法：改用 JDK 8 不可变的 `DateTimeFormatter` + `LocalDateTime`（或 `ThreadLocal` 隔离） |
| ☐ | 序列化、`transient` 与 `serialVersionUID` | `★` | `Serializable` 标记接口；`transient` 和 `static` 字段不参与默认序列化；显式声明 `serialVersionUID` 防止增删字段后反序列化抛 `InvalidClassException` |

### 1.3 异常、泛型、反射、注解与动态代理

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 异常体系：Checked vs Unchecked | `★` | `Throwable` 分 `Error`（OOM/StackOverflow，程序不可恢复）和 `Exception`；`RuntimeException` 及其子类是未检查异常，其余为受检异常必须显式 `try` 或 `throws` |
| ☐ | `try-catch-finally` 与 `return` 执行顺序 | `★` | `finally` 总会执行（除非 `System.exit(0)` 或断电）；若 `try` 有 `return` 会先暂存返回值再执行 `finally`；若 `finally` 里也有 `return` 会直接**覆盖**原返回值（切忌在 `finally` 写 `return`） |
| ☐ | `try-with-resources` 自动关流 | `★` | 实现了 `AutoCloseable` 的资源在 `try(...)` 中声明，编译后自动生成 `finally` 关流代码，且正确保留抑制异常（`addSuppressed`） |
| ☐ | 泛型本质与类型擦除 | `★★` | Java 泛型是伪泛型，编译期检查类型后**擦除**为 `Object` 或上界，并插入强转与桥接方法；因此不能 `new T()`、`instanceof List<String>` 或建泛型数组 `new T[10]` |
| ☐ | 通配符 `? extends T` 与 `? super T`（PECS） | `★★` | **Producer Extends, Consumer Super**：`List<? extends T>` 只能安全读出 `T`（不能写非 null）；`List<? super T>` 可以安全写入 `T` 及其子类（读出只能当 `Object`） |
| ☐ | 反射机制与 `Class` 对象获取 | `★` | 运行时动态获取类结构并调用属性/方法；3 种获取方式：`Foo.class`、`obj.getClass()`、`Class.forName("...")`；`setAccessible(true)` 可绕过访问权限检查（可破坏普通单例） |
| ☐ | 为什么反射性能比直接调用慢 | `★★` | 1. 无法享受 JIT 内联等深度优化；2. 每次调用有访问权限校验、可变参数数组装箱拆箱；优化：缓存 `Method`、`setAccessible(true)` 或用 `MethodHandle` |
| ☐ | 注解原理与 4 大元注解 | `★` | 本质是继承 `java.lang.annotation.Annotation` 的特殊接口；元注解 `@Target`/`@Retention(SOURCE/CLASS/RUNTIME)`/`@Documented`/`@Inherited`；运行时注解靠反射读取，编译期注解靠 APT（如 Lombok、MapStruct） |
| ☐ | JDK 动态代理底层原理 | `★★` | 要求目标类**必须实现接口**；核心类 `Proxy.newProxyInstance()` + `InvocationHandler`；运行时在内存动态生成实现同接口的 `$Proxy0` 字节码类并转发调用到 `invoke()` |
| ☐ | CGLIB 动态代理底层原理 | `★★` | 通过 ASM 生成目标类的**子类**重写方法实现拦截（`MethodInterceptor`）；无需接口，但**不能代理 `final` 类和 `final`/`private` 方法**；FastClass 机制通过索引避开反射调用 |
| ☐ | Java SPI 机制原理与案例 | `★★` | `META-INF/services/接口全限定名` 写实现类名，`ServiceLoader.load()` 加载；案例：JDBC `DriverManager` 加载 MySQL 驱动；缺点：一次实例化全部实现类（Dubbo SPI 改进为按需 key 加载） |

### 1.4 IO/NIO、Lambda 与现代 JDK 特性

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Java BIO 字节流、字符流与缓冲流 | `★` | `InputStream`/`OutputStream` vs `Reader`/`Writer`（处理文本编码）；`BufferedInputStream` 减少系统调用次数；字节流转字符流用 `InputStreamReader`（适配器模式） |
| ☐ | Java NIO 三大核心组件 | `★★` | `Buffer`（`capacity/limit/position/mark`，切换读写调 `flip()`）、`Channel`（双向通道）、`Selector`（单线程靠 `epoll` 多路复用监听大量 Channel 事件） |
| ☐ | Lambda 表达式底层实现 | `★★` | 函数式接口（`@FunctionalInterface`，仅一个抽象方法）；底层不是匿名内部类，而是通过字节码 `invokedynamic` + `LambdaMetafactory` 动态生成实现类 |
| ☐ | Stream API 原理与 `parallelStream` 避坑 | `★～★★` | 中间操作（`filter`/`map`，惰性不执行）+ 终端操作（`collect`/`forEach`，触发流水线执行）；`parallelStream` 默认共用全局 `ForkJoinPool.commonPool()`，做 IO 阻塞会拖垮全应用 |
| ☐ | `Optional` 正确使用姿势 | `★` | 推荐 `orElseGet(Supplier)`（懒加载）而非 `orElse(val)`（即使非空也会执行参数表达式）；不要把 `Optional` 用作方法参数或实体类字段 |
| ☐ | JDK 17 / JDK 21 核心常用新特性 | `★★` | JDK 17：`record`（不可变数据载体）、`sealed` 密封类、文本块 `"""`、`instanceof` 模式匹配、ZGC 转正；JDK 21：**虚拟线程**、分代 ZGC、`switch` 模式匹配、顺序集合 `SequencedCollection` |
| ☐ | 字节码增强（ASM / ByteBuddy / Java Agent） | `★★★★` | 启动时 `-javaagent`（`premain`）或运行时 Attach（`agentmain`）结合 `Instrumentation` 修改字节码；Arthas 热诊断、SkyWalking 无侵入链路埋点的核心原理 |

---

## 二、Java 集合框架全源码细化

### 2.1 List 体系

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `ArrayList` 底层结构与懒初始化 | `★` | 底层 `Object[] elementData`；JDK 8 无参构造 `new ArrayList()` 初始为空数组 `{}`，**第一次 `add()` 时才扩容为默认容量 10**（省内存） |
| ☐ | `ArrayList` 扩容机制源码 | `★` | 每次扩容为原来的 **1.5 倍**（`oldCapacity + (oldCapacity >> 1)`），底层调用 `Arrays.copyOf()` → `System.arraycopy()`（native 内存块拷贝）；预知大小应传初始容量减少反复扩容 |
| ☐ | `ArrayList` vs `LinkedList` 选型 | `★` | `ArrayList` 随机访问 `O(1)`、尾插均摊 `O(1)`、中间插删 `O(n)`；`LinkedList` 双向链表随机访问 `O(n)`、头尾插删 `O(1)`；**实际工程几乎全用 `ArrayList`**（链表节点额外对象头占内存且不连续，CPU 缓存命中率极低） |
| ☐ | `ArrayList` 线程安全替代方案 | `★` | 1. `Collections.synchronizedList()`（全方法加锁）；2. `CopyOnWriteArrayList`（读多写少）；3. `Vector`（古老同步类，扩容 2 倍，已淘汰） |
| ☐ | Fail-Fast 机制与安全删除元素 | `★` | 遍历时直接 `list.remove()` 导致 `modCount != expectedModCount` 抛 `ConcurrentModificationException`；安全做法：**`Iterator.remove()`**、`list.removeIf(...)` 或倒序 `for` 循环 |
| ☐ | `Arrays.asList()` 与 `subList()` 经典坑 | `★` | `Arrays.asList()` 返回固定长度内部类，调 `add/remove` 抛 `UnsupportedOperationException`，且传 `int[]` 会被当成单个元素；`subList()` 返回原列表视图，修改原列表会触发 `ConcurrentModificationException` 且强转 `ArrayList` 报错 |
| ☐ | `CopyOnWriteArrayList` 底层原理 | `★★` | 写操作加锁、复制新数组修改后替换 `volatile` 数组引用；读操作完全无锁；缺点：**写时内存双倍占用易触发 GC**、**弱一致性**（读不到正在写的新数据）；适用读多写极少（黑名单、监听器列表） |

### 2.2 HashMap 逐点拆解（校招/社招必问天花板！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `HashMap` 底层数据结构（JDK 1.7 vs 1.8） | `★` | 1.7：数组 + 单向链表（头插法）；1.8：数组 + 链表（尾插法）+ **红黑树**（解决哈希冲突严重时查询退化为 `O(n)`，优化至 `O(log n)`） |
| ☐ | `HashMap` 扰动函数原理 | `★` | `(key == null) ? 0 : (h = key.hashCode()) ^ (h >>> 16)`；把高 16 位异或到低 16 位，让高位也参与桶下标计算，大幅减少低位碰撞 |
| ☐ | 数组长度为什么必须是 `2` 的幂次方 | `★` | 1. 取模运算 `hash % n` 可等价为高效位运算 **`(n - 1) & hash`**；2. 扩容翻倍时，节点新下标只需看 `hash & oldCap` 为 `0`（留原位）还是 `1`（原位 + `oldCap`），无需重新算 hash |
| ☐ | 默认初始容量 16 与负载因子 0.75 由来 | `★～★★` | 负载因子过大（如 1.0）省空间但哈希冲突剧增查询变慢；过小（如 0.5）空间浪费翻倍；**0.75** 是时间与空间的泊松分布经验折中（桶内节点数达到 8 的概率仅千万分之六） |
| ☐ | `HashMap.put()` 完整执行流程 | `★` | 算 hash → 数组为空则初始化 16 → 定位桶 `(n-1)&hash` → 桶空直接放 → 桶非空：首节点 key 相同覆写 / 红黑树节点调 `putTreeVal` / 链表遍历尾插（同 key 覆写，插完长度 ≥ 8 触发 `treeifyBin`）→ `++size > threshold` 触发 `resize()` |
| ☐ | 链表转红黑树与退化阈值 | `★～★★` | 树化**必须同时满足两个条件**：链表长度 **≥ 8** **且** 数组容量 **≥ 64**（数组小于 64 时优先 `resize()` 扩容而非树化！）；退化回链表阈值为 **6**（留缓冲防 7/8 频繁震荡） |
| ☐ | `HashMap` 扩容 `resize()` 源码细节 | `★★` | 容量翻倍（`oldCap << 1`），阈值翻倍；1.8 把原链表拆成 `loHead/loTail`（`hash & oldCap == 0` 留原索引 `j`）和 `hiHead/hiTail`（`!= 0` 移至 `j + oldCap`），保持相对顺序且极高效 |
| ☐ | `HashMap` 线程不安全的具体表现 | `★★` | **JDK 1.7**：并发扩容头插法反转链表，导致节点互相指向**成环死循环（CPU 100%）**；**JDK 1.8**：改尾插解决死循环，但并发 `put` 仍存在**数据覆盖丢失**和 `size` 不准 |
| ☐ | `HashMap` 指定初始容量如何设 | `★` | 若预计存 `N` 个元素，传 `(int)(N / 0.75f) + 1`（或用 Guava `Maps.newHashMapWithExpectedSize(N)`），且 `tableSizeFor()` 会向上取整为最近的 `2^n` |

### 2.3 其他 Map / Set / Queue 与并发容器

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `LinkedHashMap` 与手写 LRU | `★～★★` | 继承 `HashMap` 并维护所有 Entry 的双向链表；默认插入序，`accessOrder = true` 切换为访问序（每次 `get`/`put` 移到尾部），重写 `removeEldestEntry()` 即可 10 行实现 LRU |
| ☐ | `TreeMap` 与 `Comparable` / `Comparator` | `★` | 基于红黑树实现 key 有序（`O(log n)`）；`Comparable` 是类自身实现自然排序，`Comparator` 是外部定制比较器（更灵活） |
| ☐ | `HashSet` / `LinkedHashSet` / `TreeSet` | `★` | 底层全分别套壳 `HashMap` / `LinkedHashMap` / `TreeMap`（元素作 Key，Value 统一指向静态常量 `PRESENT`） |
| ☐ | `PriorityQueue` 底层原理 | `★` | 基于动态数组实现的**二叉小顶堆**（完全二叉树：`parent=(i-1)/2, left=2i+1, right=2i+2`）；插入 `siftUp`、出堆 `siftDown`，非线程安全，不允许 `null` |
| ☐ | 为什么推荐 `ArrayDeque` 替代 `Stack` | `★` | `Stack` 继承过时的 `Vector`，全方法加 `synchronized` 锁性能差；`ArrayDeque` 基于循环数组实现双端队列（2 倍扩容），作栈或队列效率都远高于 `Stack` 和 `LinkedList` |
| ☐ | `ConcurrentHashMap` JDK 1.7 实现 | `★★` | `Segment` 数组（继承 `ReentrantLock`，默认 16 段）+ `HashEntry` 数组 + 链表；不同分段互不阻塞，但并发度受限于初始化的 `Segment` 数 |
| ☐ | `ConcurrentHashMap` JDK 1.8 核心源码 | `★★` | 废弃 `Segment`，改为 `Node` 数组 + 链表 + 红黑树；**写操作**：桶空时用 **CAS** 无锁写入，桶非空时用 **`synchronized` 只锁当前桶的头节点**（锁粒度细到每个桶）；**读操作**：`Node.val` 和 `next` 用 `volatile` 修饰，完全无锁 |
| ☐ | `ConcurrentHashMap` 协助扩容与 `size()` 原理 | `★★★` | 扩容时旧桶放 `ForwardingNode` 标记，其他线程碰到时一起帮忙搬运迁移（多线程并发扩容）；`size()` 借鉴 `LongAdder`，用 `baseCount + CounterCell[]` 分段累加避免热点 CAS 竞争 |
| ☐ | 为什么 `ConcurrentHashMap` 不允许 `null` 键值 | `★★` | **二义性问题**：在并发环境下 `get(k)` 返回 `null` 时，无法区分是「key 不存在」还是「key 存在但值为 null」（单线程 `HashMap` 可靠 `containsKey` 区分，多线程下两次调用非原子） |
| ☐ | 常用阻塞队列对比（`BlockingQueue`） | `★★` | 4 组行为：抛异常(`add/remove`)、返回特殊值(`offer/poll`)、一直阻塞(`put/take`)、超时阻塞；`ArrayBlockingQueue`（有界单锁）、`LinkedBlockingQueue`（读写两把锁分离，无参构造容量 `Integer.MAX_VALUE` 易 OOM）、`SynchronousQueue`（容量 0 直接移交，用于 `CachedThreadPool`）、`DelayQueue`（小顶堆按过期时间出队） |

---

## 三、Java 并发编程与 JUC

### 3.1 线程基础与生命周期

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Java 线程的 6 种状态及转换 | `★` | `NEW` → `RUNNABLE`（涵盖 OS 就绪与运行中）↔︎ `BLOCKED`（等 `synchronized` 锁）/ `WAITING`（`wait`/`join`/`LockSupport.park`）/ `TIMED_WAITING`（`sleep(t)`/`wait(t)`）→ `TERMINATED` |
| ☐ | `start()` vs `run()` | `★` | `start()` 向 OS 申请启动新线程并由 JVM 回调 `run()`（只能调一次）；直接调 `run()` 只是在当前主线程里同步执行普通方法 |
| ☐ | `sleep()` vs `wait()` 完整对比 | `★` | 1. 归属：`Thread.sleep` vs `Object.wait`；2. **是否放锁**：`sleep` 不释放锁，`wait` 释放锁；3. 使用条件：`wait` 必须在 `synchronized` 块内；4. 唤醒：`sleep` 到点自醒，`wait()` 需 `notify/notifyAll` |
| ☐ | 创建线程的 4 种方式对比 | `★` | 继承 `Thread`、实现 `Runnable`（无返回值）、实现 `Callable` + `FutureTask`（有返回值与抛异常）、**线程池（生产唯一推荐，复用线程降开销）** |
| ☐ | 为什么不能用 `stop()`？如何优雅停止线程 | `★` | `stop()` 会粗暴释放所有锁导致共享数据状态不一致；正确方式：通过 **`interrupt()` 设置中断标志位** + 线程内检查 `isInterrupted()` 或捕获 `InterruptedException` 自行清理资源退出 |
| ☐ | `notify()` vs `notifyAll()` 与虚假唤醒 | `★～★★` | `notify` 随机唤醒一个等待线程（可能造成死锁或信号丢失）；`notifyAll` 唤醒全部；**`wait()` 必须放在 `while` 循环而非 `if` 里检查条件**，防止虚假唤醒 |

### 3.2 JMM 与 `volatile` 底层

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 并发三大核心特性 | `★` | **原子性**（操作不可分割：`synchronized`/Lock/CAS）、**可见性**（一改全见：`volatile`/`synchronized`/`final`）、**有序性**（防指令重排：`volatile`/`synchronized`） |
| ☐ | Java 内存模型（JMM）抽象结构 | `★～★★` | 屏蔽硬件差异；共享变量存主内存，每条线程有私有工作内存（对应 CPU 寄存器/L1/L2 缓存）存副本；线程间通信必须经主内存刷新 |
| ☐ | `happens-before` 原则核心规则 | `★★` | 程序顺序、监视器锁（解锁先于加锁）、`volatile`（写先于读）、传递性、线程启动与终止规则——决定无需强加锁时的跨线程可见性保证 |
| ☐ | `volatile` 如何保证可见性与有序性 | `★★` | 编译为汇编后在写操作加 **`lock` 前缀指令**：1. 强制把当前 CPU 缓存行写回主内存并经 MESI 协议使其他核缓存行失效（可见性）；2. 在指令前后插入 **内存屏障**（StoreStore/StoreLoad/LoadLoad/LoadStore）禁止编译器和 CPU 重排序（有序性） |
| ☐ | 为什么 `volatile` 不能保证 `i++` 原子性 | `★` | `i++` 拆成「读 `i` → `+1` → 写回 `i`」3 条字节码指令，多线程读到同一个旧值同时加 1 写回仍会丢失更新；须用 `AtomicInteger` 或加锁 |

### 3.3 `synchronized` 与锁体系

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `synchronized` 三种加锁方式与锁对象 | `★` | 修饰实例方法（锁当前对象 `this`）、静态方法（锁类对象 `Xxx.class`）、同步代码块（锁括号内指定对象；锁粒度更小更推荐） |
| ☐ | `synchronized` 字节码与 Monitor 原理 | `★★` | 代码块靠 `monitorenter`/`monitorexit`（编译器多生成一条异常出口防死锁），方法靠 `ACC_SYNCHRONIZED` 标志；底层关联 C++ `ObjectMonitor`（`owner`、阻塞队列 `EntryList`、等待队列 `WaitSet`、重入计数器 `count`） |
| ☐ | `synchronized` 锁升级全过程（高频！） | `★★` | 对象头 Mark Word 记录锁标志：**无锁 → 偏向锁**（Mark Word 记线程 ID，无竞争免 CAS；注：JDK 15 起默认禁用偏向锁因现代并发撤销开销大）→ **轻量级锁**（栈帧建 Lock Record，CAS 自旋争抢）→ **重量级锁**（自旋失败升级，依赖 OS Mutex 挂起线程，用户态切内核态）；注意：**锁升级不可逆** |
| ☐ | 锁消除与锁粗化 | `★★` | JIT 逃逸分析发现局部锁对象不会逃出线程（如方法内 `StringBuffer`）直接**锁消除**；循环内反复加同一把锁合并到循环外称**锁粗化** |
| ☐ | 常见锁分类辨析 | `★` | 乐观锁（CAS/版本号）vs 悲观锁（`synchronized`/Lock）；可重入锁（同线程递归加同一锁不死锁）；公平锁（按先来后到排队）vs 非公平锁（允许插队减少唤醒切换，吞吐更高） |

### 3.4 CAS、原子类与 AQS 源码

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | CAS 底层原理与三大问题 | `★★` | Compare-And-Swap（内存值 V、旧预期 A、新值 B），靠 `Unsafe` 调用 CPU 原子指令 `cmpxchg`；**三大问题**：1. **ABA 问题**；2. 竞争激烈时自旋空耗 CPU；3. 只能保证单个共享变量原子操作（多变量封装成对象用 `AtomicReference`） |
| ☐ | ABA 问题与 `AtomicStampedReference` | `★★` | 值从 A→B→A，CAS 误以为没变过（链表节点复用的经典隐患）；解法：引入递增版本号/时间戳（`AtomicStampedReference` / DB 乐观锁 `version`） |
| ☐ | `LongAdder` 为什么比 `AtomicLong` 快 | `★★` | 高并发下所有线程 CAS 抢同一个 `AtomicLong` 的 `value` 导致大量失败自旋；`LongAdder` 采用**空间换时间 + 分段热点分离**（`base + Cell[]` 数组），竞争时各线程哈希到不同 `Cell` 各自累加，最后 `sum()` 汇总（注意 `Cell` 加 `@Contended` 防伪共享） |
| ☐ | AQS 核心原理与源码结构 | `★★～★★★` | `volatile int state`（资源状态）+ **CLH 变体双向 FIFO 等待队列** + `LockSupport.park/unpark` 挂起唤醒；模板方法模式：子类只需重写 `tryAcquire/tryRelease`（独占）或 `tryAcquireShared/tryReleaseShared`（共享） |
| ☐ | `ReentrantLock` 源码与 `synchronized` 对比 | `★★` | 基于 AQS；**相比 `synchronized` 多出的能力**：可指定公平锁、可响应中断 `lockInterruptibly()`、可超时尝试 `tryLock(time)`、可绑定多个 `Condition` 精准分组唤醒；缺点：必须在 `finally` 手动 `unlock()` |
| ☐ | `ReentrantReadWriteLock` 与锁降级 | `★★` | AQS `state` 高 16 位存读锁计数、低 16 位存写锁重入次数；读读共享、读写/写写互斥；**支持写锁降级为读锁**（持写锁 → 获读锁 → 释写锁，保数据可见性），**不支持读锁升级写锁**（会死锁） |
| ☐ | `StampedLock` 乐观读原理 | `★★★` | 解决 `ReadWriteLock` 写饥饿问题，新增**乐观读**（完全不加锁，读完用 `validate(stamp)` 校验期间有无写操作，有则升级悲观读）；注意不可重入、不支持 `Condition` |

### 3.5 并发协作工具、`ThreadLocal`、线程池与虚拟线程

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `CountDownLatch` vs `CyclicBarrier` | `★★` | `CountDownLatch`（AQS 共享模式）：一个或多个线程等其他线程完成（`countDown` 到 0，**不可复用**）；`CyclicBarrier`（基于 `ReentrantLock`）：一组线程互相等待到达屏障后一起放行（**可 `reset` 循环复用**） |
| ☐ | `Semaphore` 信号量原理与场景 | `★★` | AQS 共享模式，维护许可证数量 `permits`；用于单机并发度限流（如限制最多 10 个线程同时访问数据库连接或外部接口） |
| ☐ | `ThreadLocal` 底层结构与归属关系 | `★★` | 每个 `Thread` 对象内部持有一个 `ThreadLocalMap`；`ThreadLocal` 自身只是作为这个 Map 的 **Key**（线性探测法解决哈希冲突）；实现线程间数据隔离（如 Spring 事务连接、用户登录上下文） |
| ☐ | `ThreadLocal` 内存泄漏与脏数据串号根因 | `★★` | `Entry` 的 **Key 是弱引用、Value 是强引用**：当 `ThreadLocal` 外部强引用断开，GC 回收 Key 变为 `null`，但若线程存活（**线程池核心线程长期复用！**），`Thread -> ThreadLocalMap -> Entry -> Value` 强引用链不断，导致 Value 泄漏且下次复用线程可能读到上一个用户的脏数据！**铁律：`try-finally` 必须调 `remove()`** |
| ☐ | 父子线程传值与 `TransmittableThreadLocal` | `★★～★★★` | `InheritableThreadLocal` 仅在 `new Thread` 时拷贝一次，线程池复用失效；阿里开源 **TTL** 通过装饰 `Runnable` 在提交/执行/结束时自动抓取、回放、恢复上下文 |
| ☐ | 线程池 7 大核心参数（必背！） | `★` | `corePoolSize`（核心数）、`maximumPoolSize`（最大数）、`keepAliveTime` + `unit`（非核心空闲存活时间）、`workQueue`（阻塞队列）、`threadFactory`（自定义线程名便于排错）、`handler`（拒绝策略） |
| ☐ | 线程池提交任务 4 步执行流程（必背！） | `★` | 提交任务 → 1. 线程数 `< core` 建核心线程执行 → 2. 否则尝试入 `workQueue` → 3. 队列满且线程数 `< max` 建非核心线程执行 → 4. 否则触发拒绝策略 |
| ☐ | 4 种内置拒绝策略与自定义 | `★` | `AbortPolicy`（默认，直接抛异常）、`CallerRunsPolicy`（由调用者线程同步执行，起到天然背压限流）、`DiscardPolicy`（静默丢新任务）、`DiscardOldestPolicy`（丢队头最老任务）；生产可自定义记日志/落库/发告警 |
| ☐ | 为什么禁止直接用 `Executors` 创建线程池 | `★` | `FixedThreadPool` / `SingleThreadExecutor` 用无界 `LinkedBlockingQueue`（任务堆积导致 OOM）；`CachedThreadPool` / `ScheduledThreadPool` 最大线程数 `Integer.MAX_VALUE`（疯狂建线程导致 OOM） |
| ☐ | 线程池参数评估与动态调整 | `★★～★★★` | 初始参考：CPU 密集 `N + 1`，IO 密集 `2N` 或 `N * (1 + 等待时间/计算时间)`，最终以压测为准；**核心与非核心业务必须线程池隔离**；动态线程池利用 `setCorePoolSize`/`setMaximumPoolSize` + 自定义可调容量队列配合配置中心热更新 |
| ☐ | `CompletableFuture` 异步编排与死锁坑 | `★★～★★★` | `supplyAsync`/`thenApply`/`thenCombine`/`allOf` 并行聚合多个 RPC 降低接口 RT；**两大避坑**：1. 必须传自定义线程池；2. **父任务与子任务绝不能共用同一个线程池**（父任务占满所有核心线程并 `.join()` 等子任务，子任务全堵在队列里引发饥饿死锁！） |
| ☐ | Java 21 虚拟线程（Project Loom）原理与避坑 | `★★★～★★★★` | JVM 调度的轻量级用户态线程（M:N 映射到少数平台载体线程），遇到阻塞 IO 自动卸载让出载体线程，大幅提升 IO 密集型吞吐；**不要为虚拟线程建池**（随用随建）；**Pinning 坑**：JDK 21 中在 `synchronized` 块内阻塞会钉住载体线程，须改用 `ReentrantLock`（JDK 24 已修复） |

---

## 四、JVM 底层原理、GC 与线上排错

### 4.1 运行时内存区域与对象机制

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | JVM 运行时数据区 5 大区域 | `★` | **线程私有**：程序计数器（唯一不会 OOM）、虚拟机栈（`StackOverflowError`/OOM）、本地方法栈；**线程共享**：堆（存放几乎所有对象实例）、方法区（类元信息、常量、静态变量） |
| ☐ | 虚拟机栈帧内部 4 大结构 | `★` | 局部变量表（slot 槽）、操作数栈、动态链接（符号引用转直接引用）、方法返回地址 |
| ☐ | JDK 8 为何用元空间（Metaspace）取代永久代 | `★～★★` | 永久代在堆内受限于固定大小极易 `PermGen OOM` 且 GC 调优复杂；元空间改用**本地直接内存（Native Memory）**，默认仅受系统内存限制（生产仍需配 `-XX:MaxMetaspaceSize` 防撑爆容器） |
| ☐ | 对象创建 5 步全过程与 TLAB | `★～★★` | 1. 类加载检查 → 2. 分配内存（规整用**指针碰撞**，不规整用**空闲列表**；并发冲突靠 CAS 或 **TLAB 线程本地分配缓冲**解决）→ 3. 内存空间初始化零值 → 4. 设置对象头 → 5. 执行 `<init>` 构造方法 |
| ☐ | 对象的内存布局与压缩指针 | `★★` | **对象头**（Mark Word 存 hashCode/GC年龄/锁状态 + Klass Pointer 类元数据指针 + 数组长度）+ 实例数据 + 8 字节对齐填充；64 位 JVM 默认开 `-XX:+UseCompressedOops` 将指针压成 4 字节省内存 |
| ☐ | 强、软、弱、虚四大引用 | `★～★★` | 强引用（死不回收）；软引用（内存快溢出前回收，可做敏感缓存）；弱引用（不管内存够不够，下次 GC 必回收，`ThreadLocal`）；虚引用（无法 `get`，仅用于对象被回收时收到 `ReferenceQueue` 通知，如堆外内存清理） |
| ☐ | 直接内存（Direct Memory）与堆外泄漏 | `★★～★★★` | `ByteBuffer.allocateDirect()` 分配在 OS 本地内存，减少 Java 堆与 Native 堆拷贝；受 `-XX:MaxDirectMemorySize` 控制，靠 `Cleaner`（虚引用）在 GC 时释放，若 `System.gc()` 被禁用或未手动 `release`（Netty）会报 `Direct buffer memory` OOM |

### 4.2 类加载机制与字节码执行

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 类加载 5 大生命周期 | `★` | **加载**（找 `.class` 字节流建 `Class` 对象）→ **验证**（安全校验）→ **准备**（为 `static` 变量分配内存并赋**零值**，`static final` 常量直接赋真实值）→ **解析**（符号引用转直接引用）→ **初始化**（执行 `<clinit>()` 静态赋值与静态块） |
| ☐ | 触发类初始化的主动引用 vs 被动引用 | `★★` | 主动：`new`/读写非 `final` 静态字段/反射/初始化子类触发父类；被动（**不触发初始化**）：子类引用父类静态字段、定义数组 `Foo[] arr = new Foo[10]`、引用编译期常量 `static final` |
| ☐ | 类加载器层级与双亲委派模型 | `★` | 启动类加载器 `Bootstrap` → 扩展/平台类加载器 `Ext/Platform` → 应用类加载器 `AppClassLoader` → 自定义；**双亲委派**：收到加载请求先委派父类加载器，父类找不到自己再加载；好处：**防止核心 API（如 `java.lang.String`）被恶意篡改 + 避免类重复加载** |
| ☐ | 打破双亲委派的 3 大经典场景 | `★★` | 1. **JDBC SPI**：`DriverManager` 在 Bootstrap 加载，却要加载第三方厂商驱动，改用 `Thread.currentThread().getContextClassLoader()` 向下委派；2. **Tomcat**：每个 WebApp 独立 `WebAppClassLoader` 优先加载自身类实现隔离；3. OSGi / 热部署 |
| ☐ | JIT 即时编译与热点代码优化 | `★★～★★★` | 解释执行（启动快）+ JIT 编译热点代码为本地机器码（运行快，C1 简单快编译 + C2 激进深度优化分层编译）；经典优化：**方法内联、逃逸分析（栈上分配、标量替换、锁消除）** |

### 4.3 垃圾回收算法与主流收集器

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 存活判定：可达性分析与 GC Roots | `★` | 引用计数法无法解决循环引用；JVM 用可达性分析从 **GC Roots** 出发找存活对象；GC Roots 包括：**虚拟机栈局部变量、方法区静态属性/常量引用、本地方法栈 JNI 引用、被 `synchronized` 持有的锁对象** |
| ☐ | 并发标记的三色标记与漏标解决 | `★★～★★★` | 白（未访）、灰（已访子未全访）、黑（全访）；并发标记期间用户线程修改引用会导致**漏标**（把活对象误删），需同时满足「黑指白」且「灰断白」；解法：**CMS 用增量更新（写屏障记录黑→白新引用）**；**G1 用原始快照 SATB（写屏障记录灰→白旧引用）** |
| ☐ | 三大垃圾收集算法与分代假说 | `★` | 标记-清除（产生内存碎片）、标记-复制（新生代无碎片但空间折半，HotSpot 优化为 `Eden:S0:S1 = 8:1:1`）、标记-整理（老年代无碎片但移动对象耗时） |
| ☐ | 对象进入老年代的 4 个条件 | `★★` | 1. 年龄达阈值（默认 15，CMS 默认 6）；2. 大对象直接进老年代（`-XX:PretenureSizeThreshold`）；3. **动态年龄判定**（Survivor 中同龄及以下对象总大小超 Survivor 一半，直接晋升）；4. 空间分配担保（Survivor 放不下直接进老年代） |
| ☐ | Minor GC / Major GC / Mixed GC / Full GC | `★～★★` | Minor GC（清理新生代 Eden）；Mixed GC（G1 清理新生代 + 部分回收价值高的老年代 Region）；**Full GC 触发条件**：老年代空间不足、元空间不足、调用 `System.gc()`、空间分配担保失败、CMS 并发模式失败 |
| ☐ | CMS 垃圾收集器原理与 3 大缺点 | `★★` | 4 步：初始标记（短 STW）→ 并发标记 → 重新标记（短 STW）→ 并发清除；**缺点**：1. 抢占 CPU 资源；2. 无法处理**浮动垃圾**，可能触发 `Concurrent Mode Failure` 退化为 Serial Old 长 STW；3. 标记-清除产生**内存碎片** |
| ☐ | G1 垃圾收集器原理（JDK 9+ 默认） | `★★` | 将堆划分为多个等大 **Region**（1~32MB，逻辑分代 + Humongous 存大对象）；靠 **Card Table + Remembered Set（RSet）** 避免跨代全堆扫描；维护停顿预测模型（`-XX:MaxGCPauseMillis`，默认 200ms），优先回收垃圾最多的 Region（Garbage-First） |
| ☐ | ZGC 亚毫秒级低延迟原理与分代 ZGC | `★★★～★★★★` | 无论堆几十 GB 还是 TB 级，STW 控制在 1ms 以内；核心黑科技：**染色指针（Colored Pointers，把标记信息存指针高位）+ 读屏障（Load Barrier，访问对象时自愈转移引用）**；JDK 21 引入**分代 ZGC**（`-XX:+UseZGC -XX:+ZGenerational`）大幅降低吞吐与内存开销 |

### 4.4 OOM 场景与线上排查工具实战

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 常见 6 种 OOM 类型与诱因 | `★★` | `Java heap space`（大对象/内存泄漏/查询未分页）、`GC overhead limit exceeded`（98%时间GC回收不到2%）、`Metaspace`（CGLIB/Groovy 动态生成类过多）、`Direct buffer memory`（NIO/Netty 堆外未释放）、`unable to create new native thread`（建线程过多超 OS `ulimit`）、`StackOverflowError`（无限递归） |
| ☐ | 生产必备 JVM 启动参数 | `★★` | 堆固定 `-Xms4g -Xmx4g`（避免动态扩缩抖动）；`-XX:MetaspaceSize=256m -XX:MaxMetaspaceSize=512m`；**自动转储** `-XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=...`；开启 GC 日志（JDK 11+ `-Xlog:gc*`） |
| ☐ | JDK 自带排查命令（`jps/jstat/jstack/jmap`） | `★★` | `jps -l` 查进程；`jstat -gcutil <pid> 1000` 实时看各区占比与 YGC/FGC 频率；`jstack <pid>` 导线程栈查死锁/阻塞；`jmap -dump:live,format=b,file=heap.hprof <pid>` 导堆快照（注意线上慎用 `live` 会触发 Full GC STW！） |
| ☐ | Arthas 线上无侵入诊断神器 | `★★～★★★` | `dashboard` 看全局线程/内存/GC；`thread -n 3` / `thread -b` 找最耗 CPU 或阻塞锁线程；`trace` 逐行统计方法内部调用耗时定位慢代码；`watch` 实时抓线上入参返回值；`jad` 反编译确认线上代码版本 |
| ☐ | 线上 CPU 100% 标准排查 SOP | `★★` | 1. `top` 找最高 CPU Java 进程 PID → 2. `top -Hp <pid>` 找最高 CPU 线程 TID → 3. `printf "%x\n" <tid>` 转 16 进制 → 4. 执行 `jstack <pid>` 配合 `grep -A 30 <hex>`（或直接 Arthas `thread -n 3`）定位是业务死循环还是 `GC Thread` 频繁 Full GC |
| ☐ | 线上内存泄漏 / 频繁 Full GC 排查 SOP | `★★～★★★` | 1. 看监控或 `jstat -gcutil` 确认老年代是否呈**锯齿状一路爬升、每次 FGC 后回收不了** → 2. 摘掉一台实例流量，`jmap` 导 `heap.hprof` → 3. 用 **MAT（Memory Analyzer Tool）** 查看 Leak Suspects 与 Dominator Tree，沿 Path to GC Roots 定位是谁一直强引用着大集合/静态 Map/未清理的 ThreadLocal |

---

## 五、计算机网络（校招高权重）

### 5.1 网络分层、DNS 与网络层基础

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | OSI 七层 vs TCP/IP 五层及代表协议 | `★` | 应用层（HTTP/DNS/SMTP）、传输层（TCP/UDP）、网络层（IP/ICMP/路由器）、数据链路层（ARP/以太网帧/交换机）、物理层 |
| ☐ | 浏览器输入 URL 到页面展示全过程 | `★` | 经典压轴题：URL 解析 → 查缓存（浏览器/强缓存）→ **DNS 域名解析得 IP** → **TCP 三次握手**（HTTPS 多 TLS 握手）→ 发 HTTP 请求 → 经 Nginx 反向代理到后端处理 → 返回响应（304 协商缓存/200 内容）→ 浏览器解析渲染 → TCP 四次挥手 |
| ☐ | DNS 域名解析过程（递归 vs 迭代） | `★` | 浏览器缓存 → OS `hosts` → 本地 DNS（递归）→ 根域名 `.` → 顶级域名 `.com` → 权威域名服务器（迭代）；DNS 默认走 **UDP 53 端口**，区域传送或超 512 字节走 TCP |
| ☐ | ARP 地址解析协议 | `★` | 已知目标 IP 求 MAC 地址（局域网内发广播 ARP Request，目标单播回复 ARP Reply 并写入 ARP 缓存表）；跨网段则 ARP 获取**默认网关路由器的 MAC** |
| ☐ | IP、子网掩码、CIDR 与 NAT | `★` | 子网掩码按位与算网络号；CIDR 无类域间路由（如 `/24`）；NAT（网络地址转换）解决 IPv4 公网地址枯竭，将私网 IP:Port 映射到公网 IP:Port |
| ☐ | `ping` 与 `traceroute` 底层原理 | `★` | 均基于网络层 **ICMP** 协议；`ping` 发 Echo Request/Reply 测连通性与 RTT；`traceroute` 利用 IP 头 **TTL 从 1 递增**触发沿途路由器返回 Time Exceeded 定位路径 |

### 5.2 传输层 TCP / UDP 深度（校招必问！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | TCP vs UDP 全面对比 | `★` | TCP：面向连接、可靠（确认/重传/排序/流控/拥塞控制）、**字节流（无边界）**、首部 20B、一对一；UDP：无连接、不可靠、**报文边界**、首部 8B、低延迟支持广播多播（DNS/音视频/QUIC） |
| ☐ | TCP 三次握手完整流程与状态 | `★` | 1. C 发 `SYN=1, seq=x`（`SYN_SENT`）→ 2. S 回 `SYN=1, ACK=1, ack=x+1, seq=y`（`SYN_RCVD`）→ 3. C 回 `ACK=1, ack=y+1`（双方 `ESTABLISHED`，**第三次握手可携带应用层数据**） |
| ☐ | 为什么是三次握手？两次或四次行不行？ | `★` | **为何不能两次**：1. 防止已失效的历史 `SYN` 滞留包突然到达服务端导致单方面建连空耗资源；2. 同步双方初始序列号 ISN 并确认双方「发」与「收」能力均正常；**为何不用四次**：服务端把 `ACK` 和 `SYN` 合并在一个包发已足够 |
| ☐ | TCP 四次挥手完整流程与状态 | `★` | 1. C 发 `FIN`（`FIN_WAIT_1`）→ 2. S 回 `ACK`（`CLOSE_WAIT`，C 进 `FIN_WAIT_2`）→ 3. S 发完剩余数据再发 `FIN`（`LAST_ACK`）→ 4. C 回 `ACK`（进 **`TIME_WAIT` 等 `2MSL`** 后 `CLOSED`，S 收 ACK 即 `CLOSED`） |
| ☐ | 为什么挥手要四次？为什么 `TIME_WAIT` 等 `2MSL` | `★` | TCP 全双工，主动方发 `FIN` 仅表示不再发数据，被动方可能还有数据要发，故 `ACK` 与 `FIN` 须分开发；**等 `2MSL` 两大原因**：1. 若最后一个 `ACK` 丢失，给被动方重发 `FIN` 并再次回复的时间；2. 让本次连接在网络中残留的所有延迟报文全部自然消亡，防串扰新连接 |
| ☐ | 线上大量 `TIME_WAIT` / `CLOSE_WAIT` 排查 | `★★` | **大量 `TIME_WAIT`**：高并发短连接主动断开导致端口耗尽 → 改用**长连接/连接池** + 调优 `tcp_tw_reuse`；**大量 `CLOSE_WAIT`**：**通常是己方代码 Bug！** 对方已关连接但己方忘记调用 `close()` 释放 Socket/HTTP 响应流 |
| ☐ | TCP 可靠传输：序列号、确认应答与重传 | `★` | 每个字节编号；超时重传（RTO 动态大于 RTT）、**快速重传**（连续收到 3 个冗余 ACK 立即重传，不等超时）、SACK（选择性确认只重传缺失段） |
| ☐ | TCP 滑动窗口与流量控制 | `★～★★` | 防止发送方发太快撑爆接收方缓冲区；接收方在 ACK 报文 `rwnd` 字段动态通告剩余接收窗口大小；窗口为 0 时发送方发零窗口探测包防死锁 |
| ☐ | TCP 拥塞控制 4 大算法 | `★～★★` | 维护拥塞窗口 `cwnd`（发送窗口 = `min(cwnd, rwnd)`）：1. **慢启动**（指数增长至门限 `ssthresh`）；2. **拥塞避免**（线性 +1）；3. **快重传**（3 冗余 ACK）；4. **快恢复**（`ssthresh = cwnd/2, cwnd = ssthresh`；若是超时重传则 `cwnd` 狠降回 1 重新慢启动） |
| ☐ | TCP 粘包与拆包原因及 4 种解法 | `★～★★` | TCP 是无边界**字节流**，缓冲区攒包（Nagle 算法）导致粘包、超 MSS 切分导致拆包；**解法**：1. 固定消息长度；2. 特殊分隔符（如 `\r\n`）；3. **消息头声明长度 + 消息体（工程最常用，如 Netty `LengthFieldBasedFrameDecoder`）**；4. 自定义应用层协议 |
| ☐ | TCP 半连接队列与 SYN Flood 攻击 | `★★` | 收到第一次 `SYN` 进半连接队列（SYN Queue），三次握手完成移入全连接队列（Accept Queue，受 `somaxconn` 限制）；SYN Flood 伪造大量 IP 发 SYN 占满半连接队列 → 开启 **SYN Cookie** 防护 |

### 5.3 应用层 HTTP / HTTPS 与认证

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `GET` vs `POST` 的本质区别 | `★` | 语义：`GET` 获取资源（**幂等、可缓存**）、`POST` 提交/修改资源（非幂等）；参数位置（URL Query vs Body，长度受限于浏览器/服务器而非协议）；TCP 发包数取决于浏览器实现而非协议硬规定 |
| ☐ | 高频 HTTP 状态码速记 | `★` | `200 OK`、`204 No Content`、`301` 永久重定向、`302` 临时重定向、`304` 协商缓存命中、`400` 参数错、`401` 未登录认证、`403` 已登录但无权限、`404` 不存在、`405` 方法不允许、`429` 限流、`500` 服务端内部错、`502 Bad Gateway`（上游挂）、`503` 服务不可用、`504` 网关超时 |
| ☐ | HTTP/1.0 → 1.1 → 2.0 → 3.0 演进 | `★～★★` | **1.0**：每次请求建新 TCP 短连接；**1.1**：默认 `Keep-Alive` 长连接、管线化（存在 **HTTP 层队头阻塞**）；**2.0**：**二进制分帧 + 多路复用**（单 TCP 并发交错收发流）、HPACK 头部压缩、服务端推送（但**仍存在 TCP 层丢包队头阻塞**）；**3.0（QUIC）**：基于 UDP，实现真正无队头阻塞、0-RTT 握手、WiFi/4G 无缝连接迁移 |
| ☐ | HTTP 强缓存与协商缓存 | `★` | **强缓存**（不发请求直接用本地）：`Cache-Control: max-age=xxx`（优先于 `Expires`）；**协商缓存**（发请求问服务器变没变，未变返 `304`）：`ETag / If-None-Match`（文件指纹，优先于 `Last-Modified / If-Modified-Since`） |
| ☐ | HTTPS 如何保证安全（混合加密 + CA） | `★` | 解决 HTTP 明文三大风险：窃听、篡改、冒充；**非对称加密（RSA/ECDHE）**安全协商对称密钥（太慢不直接加密正文）+ **对称加密（AES）**高效加密通信正文 + **CA 数字证书签名验签**防止中间人篡改公钥 |
| ☐ | TLS 1.2 vs TLS 1.3 握手过程 | `★★` | TLS 1.2 需 2-RTT（ClientHello → ServerHello+证书 → 密钥交换 → Finished）；TLS 1.3 砍掉弱算法、ClientHello 直接带密钥共享参数，实现 **1-RTT 完整握手**与会话复用 **0-RTT** |
| ☐ | Cookie / Session / Token / JWT 对比 | `★` | Cookie 存浏览器（4KB、同域自动带）；Session 存服务端（集群需存 Redis 共享）；JWT（`Header.Payload.Signature`）无状态自包含、签名防篡改但不加密（**Payload 只是 Base64 严禁放密码！**）、缺点是签发后过期前难以主动吊销（须配 Redis 黑名单或短有效期 + RefreshToken） |
| ☐ | CORS 跨域与预检请求（`OPTIONS`） | `★` | 浏览器同源策略（协议+域名+端口任一不同即跨域）；非简单请求（如 `Content-Type: application/json` 或带 `Authorization` 头）先发 `OPTIONS` 预检请求，后端返回 `Access-Control-Allow-Origin` 等头放行 |
| ☐ | WebSocket / SSE / 长轮询对比 | `★★` | 长轮询（HTTP 挂起等数据，开销大）；**SSE**（基于 HTTP 单向服务端流式推送，天然适合 AI 大模型打字机流式输出、实时通知）；**WebSocket**（一次 HTTP 升级后持久全双工双向通信，适合 IM/协同编辑） |

---

## 六、操作系统与 Linux 实战（校招高权重）

### 6.1 进程、线程与死锁

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 进程 vs 线程 vs 协程核心区别 | `★` | 进程是**资源分配**最小单位（独立地址空间，切换需切页表/刷 TLB 开销大）；线程是 **CPU 调度**最小单位（共享进程堆/文件描述符，私有栈与寄存器）；协程是**用户态轻量线程**（无内核态切换，高并发 IO 极省内存） |
| ☐ | 进程状态转换与僵尸/孤儿进程 | `★` | 就绪 ↔︎ 运行 → 阻塞 → 就绪；**孤儿进程**：父先死，被 `init/systemd(PID 1)` 收养无害；**僵尸进程**：子已死但父未调用 `wait()` 回收 PCB，长期占 PID 资源需清理或重启父进程 |
| ☐ | 常见 CPU 进程调度算法 | `★` | 先来先服务 FCFS、短作业优先 SJF（平均等待最短但长作业饥饿）、时间片轮转 RR、优先级调度、**多级反馈队列（Linux 思路：兼顾短交互与长批处理）** |
| ☐ | 进程间通信（IPC）6 种方式对比 | `★` | 匿名管道（父子单向）、命名管道 FIFO、消息队列（内核链表）、**共享内存（速度最快，零内核拷贝，需配信号量防竞态）**、信号 Signal（如 `kill -15` 优雅停机 vs `kill -9` 强杀）、Socket（支持跨机器通信） |
| ☐ | 死锁 4 大必要条件与破解 | `★` | **互斥、占有且等待、不可剥夺、循环等待**；缺一即不会死锁；工程预防：1. **所有线程按统一固定顺序加锁**（破循环等待）；2. 加锁带超时 `tryLock`（破不可剥夺）；经典理论避险：**银行家算法** |

### 6.2 内存管理与虚拟内存

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 虚拟内存的意义与局部性原理 | `★` | 每个进程独享连续隔离的虚拟地址空间（安全隔离 + 允许程序大于物理内存）；基于**时间局部性与空间局部性**按需加载页面 |
| ☐ | 分页、分段与段页式存储 | `★` | 分页（固定大小如 4KB，消除外部碎片但有少量页内碎片）；分段（按逻辑代码/数据段划分，方便共享保护但有外部碎片）；现代 OS 多采用分页/段页式 + **多级页表**（省页表内存）+ **TLB 快表**（硬件缓存加速虚实地址翻译） |
| ☐ | 缺页中断处理流程 | `★` | 访问虚拟页发现页表有效位为 0 → 触发缺页中断切内核态 → 若物理内存满按置换算法换出旧页（脏页写回磁盘）→ 从磁盘读目标页进内存 → 更新页表与 TLB → 重启原指令 |
| ☐ | 常见页面置换算法 | `★` | 最佳 OPT（理论最优不可实现）、FIFO（存在 Belady 异常）、**LRU（最近最久未使用）**、LFU（最不经常使用）、Clock 时钟算法（近似 LRU，开销低） |
| ☐ | Linux Swap 与 OOM Killer | `★★` | Swap 把冷内存换出到磁盘（Java 堆进 Swap 会引发 GC 停顿暴涨至几十秒，**线上 Java 服务器通常关闭 Swap**）；物理内存彻底耗尽时，内核 **OOM Killer** 按 `oom_score` 直接强杀占内存最多的进程（常是 Java 进程，在 `dmesg` 可查） |

### 6.3 内核态、IO 模型与零拷贝（大厂高频！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 用户态与内核态切换触发原因 | `★` | 1. 系统调用（如 `read`/`write`/`fork`）；2. 异常（缺页中断/除零）；3. 外设硬件中断（网卡收包/时钟）；切换需保存恢复寄存器上下文，开销远大于普通函数调用 |
| ☐ | 同步/异步 vs 阻塞/非阻塞辨析 | `★` | **阻塞/非阻塞**看「数据没准备好时调用线程是否挂起等待」；**同步/异步**看「数据从内核态拷贝到用户态这一步是否由调用线程自己主动完成」（前 4 种 IO 都是同步 IO，只有 AIO 是真异步） |
| ☐ | Linux 5 种 IO 模型详解 | `★★` | 1. 阻塞 IO（BIO）；2. 非阻塞 IO（用户轮询空耗 CPU）；3. **IO 多路复用（`select`/`poll`/`epoll`，单线程监听海量连接）**；4. 信号驱动 IO；5. 异步 IO（AIO / Linux 5.1+ `io_uring`） |
| ☐ | `select` vs `poll` vs `epoll` 深度对比 | `★★` | **`select`**：FD 上限默认 1024、每次调用都要拷贝全量 FD 到内核 + `O(n)` 线性轮询找就绪；**`poll`**：链表破 1024 限制但仍全量拷贝 + `O(n)` 扫描；**`epoll`**：内核维护**红黑树**（增删改 `O(log n)` 无上限）+ **就绪链表 `rdlist`** + **事件回调**（仅活跃连接进 `rdlist`，`epoll_wait` 返回复杂度 `O(1)` 仅拷就绪 FD） |
| ☐ | `epoll` 水平触发（LT）vs 边缘触发（ET） | `★★` | **LT（默认）**：缓冲区只要还有数据未读完，每次 `epoll_wait` 都会持续提醒（不易丢数据）；**ET（高性能，Nginx/Netty）**：仅在状态从无到有变化时提醒**一次**，必须配合非阻塞 IO 用 `while` 一次性把数据读空 |
| ☐ | Page Cache 与零拷贝（`mmap` / `sendfile`） | `★★～★★★` | 传统 `read+write`：**4 次态切换 + 4 次拷贝**（2 DMA + 2 CPU）；**`mmap + write`（RocketMQ）**：用户态与内核 Page Cache 共享虚拟地址映射，减为 **3 次拷贝（1 CPU）**；**`sendfile + SG-DMA`（Kafka/Nginx）**：数据不进用户态直接从 Page Cache 经 DMA 发网卡，**2 次态切换 + 2 次 DMA 拷贝 + 0 次 CPU 拷贝** |

### 6.4 Linux 线上高频命令实战

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 进程、CPU 与内存查看命令 | `★` | `top`（按 `P` 排 CPU、`M` 排内存、`top -Hp <pid>` 看线程）、`ps -ef`、`free -h`（看 `available` 而非 `free`，Linux 会把空闲内存拿去做 buff/cache）、`vmstat 1` |
| ☐ | 磁盘空间与 IO 排查命令 | `★` | `df -h`（看磁盘分区满没满，注意 `df -i` 查 inode 耗尽）、`du -sh *`（定位哪个大日志文件占满盘）、`iostat -xz 1`（看磁盘 `%util` 和 await） |
| ☐ | 网络与端口排查命令 | `★` | `ss -tanp` / `netstat -anp`（统计 TCP 各状态连接数如 `TIME_WAIT`/`CLOSE_WAIT`）、`lsof -i:8080`（查端口占用）、`curl -v`、`telnet ip port`、`tcpdump` 抓包 |
| ☐ | 日志检索三剑客（`grep`/`awk`/`sed`） | `★～★★` | `grep -n -C 5 "ERROR" app.log`（前后 5 行上下文）、`tail -f`/`less` 实时滚看、`awk` 按列统计（如统计访问量 Top 10 IP：`awk '{print $1}' access.log ... sort ... uniq -c ... sort -nr ... head -10`）、`sed` 文本替换/按行截取 |
| ☐ | 权限、软硬链接与后台守护 | `★` | `chmod 755`（r=4,w=2,x=1）；**软链接**（存目标路径可跨分区指目录，删原文件失效）vs **硬链接**（共享同一个 inode，删原文件数据仍在）；优雅停机发 `kill -15`（SIGTERM），慎用 `kill -9`（SIGKILL） |

---

## 七、Spring、Spring Boot 与 MyBatis 生态

### 7.1 Spring 核心容器与 IoC

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | IoC（控制反转）与 DI（依赖注入） | `★` | 对象创建与依赖装配权从业务代码交给 Spring 容器，大幅解耦、方便单测与扩展；注入方式：构造器注入（**官方最推荐**，保证必选依赖不可变且暴露循环依赖）、Setter 注入、字段 `@Autowired` 注入 |
| ☐ | `BeanFactory` vs `ApplicationContext` | `★` | `BeanFactory` 是顶层基础容器（懒加载 `getBean` 时才实例化）；`ApplicationContext` 是子接口，启动时预初始化单例 Bean，且扩展了国际化、事件发布、资源加载、AOP 集成等企业级特性 |
| ☐ | Bean 的作用域与单例线程安全 | `★` | `singleton`（默认）、`prototype`（每次新实例）、`request`/`session`/`application`；**单例 Bean（如 Controller/Service）在多线程下若定义可变成员变量存在线程安全问题** → 保持无状态，或用 `ThreadLocal` / 局部变量 |
| ☐ | Spring Bean 完整生命周期（必背！） | `★～★★` | 1. 实例化（反射调构造）→ 2. 属性填充（依赖注入）→ 3. `Aware` 回调（`BeanNameAware`/`ApplicationContextAware`）→ 4. **`BeanPostProcessor.postProcessBeforeInitialization`** → 5. 初始化（`@PostConstruct` → `InitializingBean.afterPropertiesSet` → `init-method`）→ 6. **`BeanPostProcessor.postProcessAfterInitialization`（AOP 代理对象在此生成！）** → 7. 就绪使用 → 8. 销毁（`@PreDestroy` → `DisposableBean`） |
| ☐ | `@Autowired` vs `@Resource` | `★` | `@Autowired`（Spring 提供）：默认按**类型 byType** 装配，多实现配 `@Qualifier`；`@Resource`（JDK/Jakarta 标准）：默认按**名称 byName** 装配，找不到再退回 byType |
| ☐ | Spring 三级缓存解决循环依赖（超高频！） | `★★` | 一级 `singletonObjects`（完整成品）、二级 `earlySingletonObjects`（提前暴露的半成品/代理对象）、三级 `singletonFactories`（存 `ObjectFactory` lambda）；流程：A 实例化后放 lambda 进三级 → 注入 B → B 找 A 命中三级并调用 lambda 生成早期引用移入二级（删三级）→ B 创建完回注给 A → A 完成进一级 |
| ☐ | 为什么必须三级缓存而非二级？哪些循环依赖解不了？ | `★★` | **为何要三级**：若无循环依赖，AOP 代理应规范地在 Bean 生命周期最后 `postProcessAfterInitialization` 创建；二级直接放代理会破坏生命周期规范，三级通过延迟 lambda 做到「**只有真发生循环依赖时才提前建代理**」；**解不了的情况**：构造器循环依赖（实例化都完不成，加 `@Lazy` 解）、`prototype` 多例循环依赖 |

### 7.2 Spring AOP 与声明式事务（必问！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Spring AOP 核心概念与代理选择 | `★` | 切面 Aspect、切点 Pointcut、通知 Advice（`@Before`/`@After`/`@Around`/`@AfterReturning`/`@AfterThrowing`）、连接点 JoinPoint；Spring 5 默认有接口用 JDK 代理、无接口用 CGLIB；**Spring Boot 2.x+ 默认统一启用 CGLIB**（`proxy-target-class=true`） |
| ☐ | Spring 声明式事务 7 种传播行为 | `★～★★` | 必背前 3 种：**`REQUIRED`**（默认：有则加入，无则新建）、**`REQUIRES_NEW`**（挂起当前事务，**独立开新事务**，内外互不影响，适合记录操作日志）、**`NESTED`**（利用 DB `Savepoint` 嵌套子事务，子回滚不影响父，父回滚连带子）；了解 `SUPPORTS`/`NOT_SUPPORTED`/`MANDATORY`/`NEVER` |
| ☐ | `@Transactional` 事务失效的 8 大场景（必背！） | `★～★★` | 1. **同类内部自调用**（`this.b()` 绕过了 Spring 代理对象！解法：拆分 Service 或注入自身/用 `AopContext`）；2. 方法非 `public`；3. 异常被内部 `try-catch` 吃掉未抛出；4. 抛出 **Checked Exception** 而未配 `rollbackFor = Exception.class`（默认仅回滚 `RuntimeException` 和 `Error`）；5. 方法是 `final`/`static`（CGLIB 无法重写）；6. 类未被 Spring 托管；7. 底层数据库引擎不支持（MyISAM）；8. 方法内新开子线程操作 DB（连接绑定在 `ThreadLocal`） |
| ☐ | `@Async` 异步注解失效与默认线程池坑 | `★～★★` | 同类自调用同样绕过代理导致 `@Async` 失效；**致命坑**：Spring 默认 `SimpleAsyncTaskExecutor` **不复用线程，每次调用都 `new` 一个新线程**极易打爆内存，生产务必配置自定义 `ThreadPoolTaskExecutor` 并指定 `@Async("myExecutor")` |
| ☐ | 长事务危害与事务提交后发 MQ 避坑 | `★★～★★★` | `@Transactional` 内调外部 HTTP/RPC 会长时间霸占数据库连接池拖垮全库 → 拆出远程调用，改用 **`TransactionTemplate` 编程式事务**最小化事务边界；事务内直接发 MQ 可能消费者比事务提交更快读不到数据 → 用 **`TransactionSynchronizationManager.registerSynchronization` 在 `afterCommit()` 中发消息** |

### 7.3 Spring MVC、Spring Boot 与 Tomcat

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Spring MVC 完整请求处理流程 | `★` | 请求 → `DispatcherServlet` → 查 `HandlerMapping` 得执行链（拦截器+Controller）→ 调 `HandlerAdapter`（参数解析/`@RequestBody` 反序列化）→ 执行 Controller → 返回 `ModelAndView` 或 `@ResponseBody` 经 `HttpMessageConverter` 转 JSON 写出 |
| ☐ | `Filter` vs `Interceptor` vs `AOP` 区别 | `★～★★` | 执行顺序由外到内：**Servlet `Filter`**（依赖 Servlet 容器，可改原始 Request/Response）→ **Spring `Interceptor`**（依赖 Spring MVC，能拿 Handler 方法与注入 Bean，做登录鉴权/日志）→ **Spring `AOP`**（作用于任意 Spring Bean 方法，粒度最细） |
| ☐ | `@SpringBootApplication` 与自动装配原理 | `★～★★` | 三合一：`@SpringBootConfiguration` + `@ComponentScan` + **`@EnableAutoConfiguration`**；后者通过 `@Import(AutoConfigurationImportSelector.class)` 读取 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（2.x 为 `spring.factories`）加载候选配置类，再经 `@ConditionalOnClass`/`@ConditionalOnMissingBean` 按需装配进容器 |
| ☐ | Spring Boot 配置文件加载与自定义 Starter | `★★` | 命令行参数 > 外部 `application.yml` > 内部 `application-{profile}.yml` > `application.yml`；自定义 Starter 3 步：写 `@ConfigurationProperties` 属性类 → 写 `@AutoConfiguration` + `@ConditionalOnMissingBean` 配置类 → 注册进 `AutoConfiguration.imports` |
| ☐ | Tomcat NIO 线程模型与 3 大连接参数 | `★★` | `Acceptor` 接连接 → `Poller`（epoll）监听读写事件 → `Worker` 线程池执行业务；**3 个关键参数**：`maxThreads`（最大工作线程，默认 200）、`maxConnections`（最大同时 TCP 连接，默认 8192）、`acceptCount`（连接满后的 OS 等待队列长度，默认 100，超了直接拒绝连接） |

### 7.4 MyBatis 核心底层与避坑

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `#{}` 与 `${}` 的区别（必背！） | `★` | `#{}` 解析为 JDBC `PreparedStatement` 占位符 `?` 预编译传参，**彻底防止 SQL 注入**；`${}` 是纯字符串直接拼接（仅在动态表名/排序列名时迫不得已使用，且必须做**白名单校验**！） |
| ☐ | MyBatis 为什么只有 Mapper 接口就能执行 SQL | `★～★★` | 启动解析 XML/注解把每条 SQL 封装为 `MappedStatement`；通过 **JDK 动态代理**生成 `MapperProxy` 代理对象，调用接口方法时根据「接口全限定名 + 方法名」匹配对应 `MappedStatement` 交给 `SqlSession` 执行 |
| ☐ | MyBatis 一级缓存与二级缓存避坑 | `★★` | **一级缓存**（默认开启，`SqlSession` 级别）：整合 Spring 后无事务时每次查询新开 `SqlSession` 相当于失效，有事务时同事务内缓存有效（但在分布式/其他服务改库时会读到**脏数据**）；**二级缓存**（Mapper Namespace 级别）：多表联查时另一张表更新不会清本 Mapper 缓存极易脏读，**生产强烈建议关闭二级缓存，统一用 Redis** |
| ☐ | MyBatis 插件原理与 PageHelper 分页坑 | `★★` | 责任链 + JDK 动态代理拦截四大核心对象（`Executor`/`ParameterHandler`/`ResultSetHandler`/`StatementHandler`）；PageHelper 通过 `ThreadLocal` 存分页参数拦截改写 `LIMIT` —— **避坑**：`PageHelper.startPage()` 后紧跟的第一条查询才生效，若中间抛异常未消费会污染线程导致后续查询误分页！ |

---

## 八、MySQL 深度原理、锁、日志与调优

### 8.1 架构、引擎与表设计基础

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 一条 SQL 在 MySQL 的完整执行流程 | `★` | 连接器（鉴权/连接池）→ 分析器（词法语法解析成 AST）→ 优化器（选索引/定 Join 顺序）→ 执行器（调存储引擎接口）→ InnoDB 引擎（读写 Buffer Pool 与日志）；注：MySQL 8.0 已彻底移除鸡肋的查询缓存 |
| ☐ | InnoDB vs MyISAM 5 大区别 | `★` | InnoDB 支持**事务、行级锁、外键、MVCC、Crash-Safe（Redo Log）**、采用聚簇索引（索引即数据）；MyISAM 只支持表锁、无事务、非聚簇索引、保存了总行数 `count(*)` 缓存 |
| ☐ | 常用数据类型选型与避坑 | `★` | `CHAR`（定长适合 MD5/手机号）vs `VARCHAR`（变长存实际长度+1~2B 长度头）；`INT(11)` 的 11 只是显示宽度而非存储范围；金额用 **`DECIMAL`** 不用 `FLOAT/DOUBLE`；时间选 `DATETIME`（范围大与时区无关）vs `TIMESTAMP`（4B 存到 2038 年、带时区转换）；`utf8mb4` 才能存 Emoji |
| ☐ | 数据库连接池（HikariCP 为何最快） | `★★` | 复用 TCP 连接免频繁三次握手与鉴权；HikariCP 极致优化：字节码精简、自定义无锁 `FastList` 替代 `ArrayList`、`ConcurrentBag` 线程本地优先借还连接；连接数公式常参考 `核数 * 2 + 磁盘数` 而非越大越好 |

### 8.2 索引底层与 SQL 调优（最高频！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | B+ 树底层结构与 3 层能存多少数据 | `★` | InnoDB 最小存储单元 **16KB 数据页**；非叶子节点只存「索引键 + 6B 指针」（一页约 1170 个指针），叶子节点存完整行数据并用**双向链表**相连；3 层 B+ 树高度可存约 `1170 × 1170 × 16 ≈ 2000 万` 行，查一次只需 **1~3 次磁盘 IO** |
| ☐ | 为什么 MySQL 选 B+ 树而非哈希/红黑树/B 树 | `★` | **不用哈希**：只支持等值，不支持范围查询与排序；**不用红黑树**：二叉树百万数据树高 20+ 层磁盘 IO 爆炸；**不用 B 树**：B 树非叶子也存完整行数据导致单页指针少、树变高，且叶子无双向链表范围查询要反复回溯中序遍历 |
| ☐ | 聚簇索引 vs 二级索引 & 回表 | `★` | 聚簇索引（主键索引）叶子直接存整行数据，每表仅 1 个；二级索引（辅助索引）叶子存**「索引列值 + 主键 ID」**；查非索引列时需拿主键 ID 回聚簇索引再查一次，称为**回表** |
| ☐ | 覆盖索引与联合索引最左前缀原则 | `★` | **覆盖索引**：要查的列全在二级索引树上，免去回表（`EXPLAIN` 显示 `Using index`）；**最左前缀**：联合索引 `(a, b, c)` 按左到右排序，跳过 `a` 查 `b` 无法走树搜索；遇到**范围查询 `>`/`<` 时其右侧索引列失效**（`>=`/`<=` 在 InnoDB 可继续用） |
| ☐ | 索引下推（ICP, Index Condition Pushdown） | `★★` | MySQL 5.6+ 优化：联合索引 `(a, b)` 查 `a = 1 AND b LIKE '%x'` 时，在存储引擎层遍历二级索引时先过滤 `b` 条件，**只对满足条件的记录才回表**，大幅减少回表次数（`Extra: Using index condition`） |
| ☐ | 为什么主键推荐自增整型而非 UUID | `★～★★` | 1. 自增整型有序尾插，**避免 B+ 树中间频繁页分裂与随机磁盘 IO**；2. UUID 占 36 字节（`bigint` 仅 8B），所有二级索引叶子都要存主键，UUID 会让所有二级索引体积膨胀数倍 |
| ☐ | `EXPLAIN` 执行计划核心字段解读 | `★～★★` | **`type`**（性能从优到劣：`system > const > eq_ref > ref > range > index > ALL`，至少优化到 `range`/`ref`）；**`key`**（实际走的索引）；**`rows`**（预估扫描行数）；**`Extra`**（好：`Using index`；警惕：`Using filesort` 文件排序、`Using temporary` 临时表） |
| ☐ | 索引失效的 8 大经典场景（必背！） | `★` | 1. 索引列上做**函数/数学运算**（`where id + 1 = 5`、`DATE(create_time)`）；2. **隐式类型转换**（字符串列传数字 `phone = 138...` 触发转为浮点失效！）；3. `LIKE '%abc'` 左模糊；4. 联合索引违背最左前缀；5. `OR` 连接的列有未建索引的；6. 索引区分度极低或返回比例超 2030% 优化器改走全表扫描；7. 字符集/排序规则不一致的 Join |
| ☐ | 深分页 `LIMIT 1000000, 20` 优化 | `★★` | MySQL 会扫描并回表 1000020 行再扔掉前 100 万行！**两种正解**：1. **游标/书签分页**（`where id > last_id order by id limit 20`，适合瀑布流翻页）；2. **延迟关联**（先用覆盖索引子查询只拿 20 个 `id`，再 `INNER JOIN` 原表回表 20 次） |
| ☐ | `COUNT(*)` / `COUNT(1)` / `COUNT(字段)` 区别 | `★` | `COUNT(*) ≈ COUNT(1)`（InnoDB 优化器专门优化，挑最小二级索引扫，不取字段值，性能最好）> `COUNT(主键)` > `COUNT(普通字段)`（需判非 `NULL` 且可能回表） |

### 8.3 事务、MVCC 与锁机制（核心分水岭！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 事务 ACID 各自靠什么底层机制实现 | `★～★★` | **A（原子性）**：Undo Log 回滚；**D（持久性）**：Redo Log WAL；**I（隔离性）**：MVCC + 锁机制；**C（一致性）**：前三大特性与业务约束共同达成的最终目标 |
| ☐ | 并发事务问题与 4 大隔离级别 | `★` | 脏读（读到未提交）→ **RC 读已提交**解决；不可重复读（同事务两次读同记录值变）→ **RR 可重复读（MySQL 默认）**解决；幻读（同事务两次范围查询行数变）→ **Serializable** 彻底解决（InnoDB RR 很大程度解决） |
| ☐ | 快照读 vs 当前读 | `★★` | **快照读**：普通 `SELECT`（不加锁，走 MVCC 读历史版本）；**当前读**：`SELECT ... FOR UPDATE` / `LOCK IN SHARE MODE` / `UPDATE` / `DELETE` / `INSERT`（读最新已提交版本并加锁） |
| ☐ | MVCC 底层实现原理（必背！） | `★★` | 三大组件：1. 行隐藏列 `trx_id`（最近修改事务 ID）与 `roll_pointer`（指向上一版本）；2. **Undo Log 版本链**；3. **ReadView**（`m_ids` 活跃未提交事务集合、`min_trx_id`、`max_trx_id` 下一个分配 ID、`creator_trx_id`）；判断可见性规则：`< min` 可见、`>= max` 不可见、在 `[min, max)` 内查是否在 `m_ids` 中（在则不可见，顺版本链往前找） |
| ☐ | RC 与 RR 隔离级别的本质区别 | `★★` | **唯一核心差异在 ReadView 生成时机**：RC 级别下**每一次 `SELECT` 都重新生成最新 ReadView**（所以能立刻看到别的事务刚提交的修改）；RR 级别下**仅在事务第一次 `SELECT` 时生成一次 ReadView 并全程复用** |
| ☐ | InnoDB 锁分类：S/X 锁与意向锁 | `★★` | 共享锁 S（读锁，S-S 兼容）、排他锁 X（写锁，全互斥）；**意向锁（IS/IX，表级锁）**：加行锁前引擎自动加表级意向锁，让后续想加表锁的事务 `O(1)` 判断表内是否有行锁，免去逐行扫描 |
| ☐ | 记录锁、间隙锁（Gap）与临键锁（Next-Key） | `★★～★★★` | **Record Lock**：锁单条索引记录；**Gap Lock**：锁开区间 `(a, b)`，防止区间内插入新记录（**Gap 锁之间互不冲突！**）；**Next-Key Lock = Record + Gap**（左开右闭 `(a, b]`），是 RR 下默认加锁单位；**重要坑**：若 `UPDATE`/`DELETE` 的 `WHERE` 条件**未命中索引**，行锁会退化为**锁住聚簇索引全部记录（等效锁全表）**！ |
| ☐ | RR 下到底能不能彻底解决幻读？ | `★★★` | 快照读靠 MVCC、当前读靠 Next-Key Lock 解决了绝大多数幻读；但存在**极端幻读场景**：事务 A 先快照读 → 事务 B 插入并提交 → 事务 A 执行 `UPDATE` 命中该新行（把新行 `trx_id` 改成 A 自己）→ 事务 A 再次快照读就能看到这行凭空冒出来！（避坑：事务开头直接用 `SELECT ... FOR UPDATE` 当前读） |
| ☐ | 线上 MySQL 死锁日志分析与避免 | `★★★` | 执行 `SHOW ENGINE INNODB STATUS` 看 `LATEST DETECTED DEADLOCK` 定位两事务各自持有和等待的锁类型；高频死锁诱因：1. 多行更新顺序相反；2. RR 下两个事务同时持有 Gap Lock 后再同时 `INSERT` 互相等待（间隙锁不互斥但阻塞插入意向锁！） |

### 8.4 Buffer Pool、三大日志、主从与分库分表

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Buffer Pool 与冷热分代 LRU | `★★` | InnoDB 读写以 16KB 页先操作内存 Buffer Pool 缓冲池；传统 LRU 易被全表扫描/预读冲垮热点页 → InnoDB 把 LRU 链表分成 **Young（5/8 热区）和 Old（3/8 冷区）**，新页进 Old 头部，存活超过 `innodb_old_blocks_time`（默认 1s）后再次被访问才晋升 Young 区 |
| ☐ | Redo Log（WAL）与刷盘参数 `0/1/2` | `★★` | 物理循环写日志，记录「某数据页做了什么物理修改」，实现 **WAL（先写日志再异步刷脏页）** 保证宕机不丢数据（Crash-Safe）；`innodb_flush_log_at_trx_commit`：`0`（每秒刷，可能丢 1s）、**`1`（默认，每次提交同步 fsync 刷盘最安全）**、`2`（写 OS Page Cache，仅 OS 宕机丢） |
| ☐ | Binlog 三种格式与两阶段提交（2PC） | `★★～★★★` | Server 层归档逻辑日志；格式：`STATEMENT`（记 SQL，函数可能主从不一致）、**`ROW`（默认，记行变更最安全但体积大）**、`MIXED`；**两阶段提交**：写 Redo Log 置 `prepare` → 写 Binlog 刷盘 → Redo Log 置 `commit`；崩溃恢复若 Redo 为 `prepare` 则查 Binlog 是否完整决定提交或回滚，**保证主从数据完全一致** |
| ☐ | 主从复制原理与主从延迟治理 | `★★～★★★` | 3 线程：主库 `Binlog Dump` 发 Binlog → 从库 `IO Thread` 写入本地 `Relay Log` → 从库 `SQL Thread` 重放 SQL；**主从延迟应对**：1. 强一致核心读（如支付后查订单）**强制路由主库**；2. 写库同时写一份短 TTL 缓存；3. 升级半同步复制 + 从库开启并行复制（WRITESET）；4. 避免大事务 |
| ☐ | 分库分表时机、切分方式与平滑迁移 | `★★★` | 时机：单表超 1000~2000 万行 / 容量超 10GB / 写 QPS 或连接打满；垂直拆分（拆业务/大字段）vs 水平拆分（按 `userId` 哈希或按时间分表）；**不停机迁移 5 步**：1. 业务代码**双写**新老库（以老库为准）→ 2. 离线/DTS 迁移历史存量数据 → 3. 定时任务全量/增量**数据对账校验修复** → 4. 灰度切读新库并对比结果 → 5. 切写新库，观察无误下线老库 |

### 8.5 校招与社招必会高频手写 SQL（笔试/面试常直接手写！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | `LEFT JOIN` 条件放 `ON` vs `WHERE` 的区别 | `★` | 放 `ON` 后是在关联阶段过滤右表，**不满足条件的左表行仍保留（右表补 NULL）**；放 `WHERE` 后是对关联完的最终结果过滤，若对右表字段加非空判断会把 `LEFT JOIN` 退化成 `INNER JOIN`！ |
| ☐ | `WHERE` vs `HAVING` 与 SQL 逻辑执行顺序 | `★` | 逻辑顺序：`FROM → JOIN → ON → WHERE → GROUP BY → 聚合函数 → HAVING → SELECT → DISTINCT → ORDER BY → LIMIT`；`WHERE` 在分组前过滤行（不能用聚合函数），`HAVING` 在分组后过滤组 |
| ☐ | 窗口函数分组 Top N（必考手写！） | `★～★★` | 求每个部门工资前 3 名：`ROW_NUMBER() / RANK() / DENSE_RANK() OVER (PARTITION BY dept_id ORDER BY salary DESC)`；三者区别：`1,2,3,4`（不并列）vs `1,1,3,4`（跳号）vs `1,1,2,3`（连续并列） |
| ☐ | 连续登录 N 天 / 连续出现 N 次问题 | `★★` | 经典解法：按用户分区按日期排序生成 `ROW_NUMBER() rn`，用 **`DATE_SUB(login_date, INTERVAL rn DAY)` 计算基准日期**，连续日期减递增序号结果相同，再 `GROUP BY user_id, base_date HAVING COUNT(*) >= N` |
| ☐ | 行列转换与去重删除重复记录 | `★～★★` | 行转列用 `SUM(CASE WHEN subject='Math' THEN score ELSE 0 END)`；保留最小 `id` 删除其余重复邮箱行：MySQL 不能在同一条 `DELETE` 子查询直接查同表，须套一层临时衍生表 `SELECT id FROM (SELECT ...) t` |

---

## 九、Redis 核心原理与高并发缓存

### 9.1 数据结构与底层编码

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 5 种基础 + 4 种进阶数据结构及场景 | `★` | `String`（缓存/计数器/分布式锁）、`Hash`（对象/购物车）、`List`（消息队列/最新列表）、`Set`（去重/共同好友/抽奖）、`ZSet`（排行榜/延时队列）；进阶：`Bitmap`（签到/布隆过滤器）、`HyperLogLog`（百万 UV 估算仅 12KB，误差 0.81%）、`GEO`（附近的人）、`Stream`（轻量 MQ 消费者组） |
| ☐ | `String` 底层 SDS 动态字符串优势 | `★★` | 对比 C 字符串：1. 记录 `len` 使 `STRLEN` 为 `O(1)`；2. **二进制安全**（不以 `\0` 结尾，可存图片/序列化字节）；3. 空间预分配与惰性释放减少内存重分配；4. 杜绝缓冲区溢出 |
| ☐ | `listpack` 为何取代 `ziplist`（压缩列表） | `★★` | `ziplist` 每个节点记录上一节点长度 `prevlen`（1B 或 5B），修改一个元素可能引发后面一连串节点重分配即**连锁更新（Cascade Update）**；Redis 7.0 全面用 `listpack`（只记录自身长度）彻底根除连锁更新 |
| ☐ | `ZSet` 底层跳表（SkipList）及为何不用红黑树 | `★★` | 数据少时用 `listpack`，多时用 **哈希表（`O(1)` 查分数）+ 跳表（`O(log n)` 范围查询）**；**不用红黑树 3 个原因**：1. 范围查询 `ZRANGE` 跳表找到起点直接顺底层链表扫，比树遍历更高效；2. 实现代码比平衡树简单得多；3. 可通过调整层高晋升概率 `p` 灵活权衡内存与查询速度 |
| ☐ | Redis 哈希表渐进式 Rehash 过程 | `★★` | 维护 `ht[0]` 和 `ht[1]` 两张哈希表；扩容时（负载因子 ≥ 1 或无 BGSAVE 时）不一次性搬迁防阻塞主线程，而是置 `rehashidx = 0`，在后续**每次增删改查顺带迁移 1 个桶 + 定时任务兜底**；期间查询先查 `ht[0]` 再查 `ht[1]`，新增一律写 `ht[1]` |

### 9.2 线程模型、过期淘汰与持久化

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Redis 单线程为什么还能跑到 10 万+ QPS | `★` | 1. 纯内存操作；2. 底层数据结构极致高效；3. **单线程免去多线程锁竞争与上下文切换**；4. 基于 `epoll` 的**IO 多路复用**事件驱动（瓶颈不在 CPU 而在内存和网络带宽） |
| ☐ | Redis 6.0 IO 多线程到底多线程在哪 | `★★` | **仅把网络 Socket 读写和协议解析交给多个 IO 线程并行处理**；所有内存命令的**实际执行依然严格由单个主线程串行完成**，因此仍无并发锁问题 |
| ☐ | 过期 Key 的两种删除策略 | `★` | 1. **惰性删除**：访问该 Key 时才检查是否过期，过期就删（省 CPU，但冷 Key 过期不访问会占内存）；2. **定期删除**：每隔 100ms 随机抽取部分带过期时间的 Key 检查删除（平衡 CPU 与内存）；两者配合使用 |
| ☐ | 内存打满后的 8 种淘汰策略 | `★～★★` | 默认 `noeviction`（不删，写直接报错）；常用 **`allkeys-lru`**（全库删最近最少用）、**`allkeys-lfu`**（Redis 4.0+ 删访问频率最低，防偶发扫描污染）、`volatile-lru`/`volatile-ttl`；Redis 用**随机采样 N 个 Key 取最旧**的近似 LRU，省内存 |
| ☐ | RDB 持久化原理与写时复制（COW） | `★～★★` | `SAVE`（阻塞主线程，禁用）vs **`BGSAVE`**（`fork()` 子进程写 `.rdb` 二进制快照，利用 OS **COW 写时复制**共享只读页，仅当主进程修改某内存页时才拷贝副本）；优点恢复极快，缺点可能丢失最后一次快照后的几分钟数据 |
| ☐ | AOF 持久化、刷盘策略与 Rewrite 重写 | `★～★★` | 写后日志追加每条写命令；`appendfsync` 三策略：`always`（每条刷盘最安全最慢）、**`everysec`（默认，每秒刷最多丢 1s）**、`no`（交由 OS）；文件膨胀触发 `BGREWRITEAOF` 合并冗余命令；**Redis 4.0+ 混合持久化**：AOF 文件前半段存 RDB 二进制快照 + 后半段存增量 AOF 命令（兼顾快恢复与少丢数） |
| ☐ | Redis 线上 `fork` 阻塞抖动优化 | `★★★` | 实例内存过大（如 32G）导致 `fork` 拷贝页表耗时几百毫秒阻塞主线程 → 1. 单实例内存严格控制在 **10GB 以内**；2. 避免在物理机开启大页内存（Transparent Huge Pages 会放大 COW 拷贝粒度）；3. 主库少做 RDB，交由从库持久化 |

### 9.3 高可用集群与事务/Lua

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Redis 主从复制（全量 vs 增量） | `★★` | 首次连接全量同步（主 `bgsave` 发 RDB + 缓冲期间写命令）；断线重连通过 `repl_backlog_buffer` 环形缓冲区比对 `offset` 做增量同步（若缓冲区太小被覆盖则退化回全量同步） |
| ☐ | 哨兵（Sentinel）高可用原理 | `★★` | 至少部署 3 个奇数哨兵节点；监控主从心跳 → 单哨兵连不上标**主观下线** → 达 `quorum` 票数标**客观下线** → Raft 选出领头哨兵 → 按「优先级 > 复制偏移量最大 > runid 最小」挑新主并通知客户端切换 |
| ☐ | Redis Cluster 分片集群与 16384 槽位 | `★★～★★★` | 去中心化无代理架构，Gossip 协议通信；`CRC16(key) % 16384` 映射哈希槽分配给各主节点；客户端算错槽收到 `MOVED`（永久更新路由表）或 `ASK`（槽迁移中临时转发）；**为什么是 16384 个槽**：心跳包带槽位位图，16384 仅占 2KB（65536 占 8KB 浪费带宽），且官方建议节点数不超 1000 |
| ☐ | Redis 主从/哨兵脑裂问题与缓解 | `★★★` | 网络分区导致旧主假死、哨兵切出新主，旧主在分区恢复前仍在接收客户端写入，恢复降为从库后这些写数据全部丢失！缓解：`min-replicas-to-write 1` + `min-replicas-max-lag 10`（连不上足够从库就拒绝写入） |
| ☐ | Redis 事务、Pipeline 与 Lua 脚本 | `★★` | **Pipeline**：把多条命令打包一次网络 RTT 发送（提速 10 倍但不保证原子）；**Redis 事务**（`MULTI/EXEC`）：仅顺序执行不插队，**不支持失败回滚**；**Lua 脚本**：单线程内作为一条整体命令原子执行（防超卖扣库存、分布式锁解锁、限流器标准武器） |

### 9.4 高并发缓存实战与分布式锁（必考！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 缓存穿透（查不存在的数据）与布隆过滤器 | `★～★★` | 恶意请求大量查 DB 里根本没有的 ID 绕过缓存直击 DB；解法：1. **缓存空对象**（设短 TTL 防占内存）；2. **布隆过滤器**（位数组 + K 个哈希函数，**判定「不存在」100% 准确，判定「存在」有极低误判率，且不支持普通删除**） |
| ☐ | 缓存击穿（单个热点 Key 瞬间过期） | `★～★★` | 某个爆款热点 Key 过期瞬间万级并发打垮 DB；解法：1. **互斥锁（分布式锁）**只放一个线程查 DB 回写缓存，其余自旋等待；2. **逻辑过期（永不过期）**把过期时间戳存在 Value 内，发现过期由单线程异步重建，其余线程先返回旧值 |
| ☐ | 缓存雪崩（大批量 Key 同过期或 Redis 挂） | `★～★★` | 解法：1. **过期时间加随机偏移量**打散失效点；2. Redis Cluster + 哨兵高可用；3. 引入**本地多级缓存（Caffeine）**兜底；4. 网关与服务层加熔断限流降级保护 DB |
| ☐ | 缓存与 DB 双写一致性（Cache-Aside） | `★★～★★★` | 为什么是**「先更新 DB，再删除缓存」**而非「先删缓存」或「更新缓存」？（更新缓存易因并发写乱序变脏且冷数据浪费；先删缓存更易在 DB 更新前被读请求把旧值回填进缓存）；极端兜底：1. 所有缓存必须设 **TTL**；2. **Canal 订阅 MySQL Binlog 异步删缓存 + MQ 重试**保证最终一致 |
| ☐ | 大 Key（BigKey）危害与治理 | `★★` | String > 10KB 或集合元素 > 5000；危害：阻塞单线程、网卡打满、Cluster 分片内存倾斜、`DEL` 删除卡顿；发现：`redis-cli --bigkeys` / `MEMORY USAGE`；治理：拆分成多个小 Key 分片存、删除用非阻塞 **`UNLINK`**（后台异步释放） |
| ☐ | 热 Key（HotKey）发现与打散方案 | `★★～★★★` | 单 Key QPS 超单节点极限（如顶流明星热搜）；发现：`redis-cli --hotkeys`、代理层/客户端本地滑动统计；治理：1. **JVM 本地缓存（Caffeine）**扛住 99% 读流量；2. 热点 Key 加随机后缀复制多份分摊到 Cluster 不同分片 |
| ☐ | Redis 分布式锁完整演进 | `★★～★★★` | 1. 加锁原子性：`SET lock_key unique_id NX PX 30000`；2. 解锁防误删：**Lua 脚本先比对 `unique_id` 再 `DEL`**；3. 业务没跑完锁过期：**Redisson 看门狗（WatchDog）后台每 `1/3 TTL` 自动续期**（前提是未手动传固定 `leaseTime`！）+ Hash 结构支持可重入；4. 异步主从切换可能丢锁 → 金融核心场景靠 DB 唯一键/乐观锁幂等兜底（了解 Redlock 争议） |

---

## 十、消息队列（Kafka / RocketMQ / RabbitMQ）

### 10.1 基础选型与底层架构

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 为什么用 MQ？引入 MQ 带来什么代价？ | `★` | **三大收益**：异步提速（缩短主链路 RT）、系统解耦、流量削峰填谷；**三大代价**：系统可用性降低（多一个中间件单点风险）、复杂度陡增（丢消息/重复/乱序）、数据变为最终一致性 |
| ☐ | Kafka vs RocketMQ vs RabbitMQ 选型 | `★★` | **Kafka**：百万级超高吞吐、大数据日志采集流处理（延迟消息/事务支持弱于 RocketMQ）；**RocketMQ**：阿里出品 Java 生态契合、稳定低延迟、**原生支持事务消息与任意延迟消息**（电商/金融交易首选）；**RabbitMQ**：Erlang 微秒级低延迟、路由灵活，适合中小吞吐 |
| ☐ | Kafka 核心架构与高吞吐 4 大秘诀 | `★★` | Producer → Broker（Topic 拆多个 **Partition**，每分区有 Leader + Follower，同步副本集 **ISR**）→ Consumer Group（**同组内一个 Partition 最多被一个 Consumer 消费**）；**高吞吐 4 秘诀**：1. 磁盘**顺序追加写**；2. 充分利用 OS **Page Cache**；3. **零拷贝 `sendfile`**；4. 生产端批量打包 + 压缩 |
| ☐ | RocketMQ 核心架构与存储设计 | `★★` | NameServer（无状态轻量路由集群）、Broker 主从；存储特色：**所有 Topic 的消息统一顺序追加写入同一个 `CommitLog`**（杜绝单机 Topic 多时变随机写），再异步构建轻量的逻辑索引文件 `ConsumeQueue` 供消费定位 |
| ☐ | RabbitMQ 架构与 4 种交换机（Exchange） | `★～★★` | Producer → Exchange → Binding → Queue → Consumer；4 种交换机：`Direct`（精确匹配 RoutingKey）、`Fanout`（广播给所有绑定队列）、`Topic`（`*`/`#` 通配符路由）、`Headers`；消费端设 `prefetchCount` 防单消费者一次性拉爆内存 |
| ☐ | 推模式（Push）vs 拉模式（Pull）对比 | `★★` | **Push**（实时性好，但易压垮消费能力弱的消费者）；**Pull**（消费者按自身速率主动拉，但无消息时易空轮询浪费 CPU）；RocketMQ/Kafka 采用**长轮询（Long Polling）拉模式**兼顾实时与流控 |

### 10.2 全链路可靠性与生产难题（必考！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 消息「不丢失」全链路 3 端保障 | `★★` | 1. **生产端**：不用单向异步乱发，改为同步发送或带回调确认 + 失败重试（Kafka 配 `acks = all`）；2. **Broker 端**：同步刷盘 + 同步复制多副本（Kafka 配 `replication.factor >= 3` 且 `min.insync.replicas >= 2`）；3. **消费端**：**关闭自动提交 Offset**，必须等本地业务处理并落库成功后再手动 ACK/提交位移 |
| ☐ | 消息「重复消费」与幂等性 3 大解法 | `★★` | 根因：网络超时重试、消费完还没 ACK 进程挂、Rebalance 导致重复投递（MQ 保证 At-Least-Once）；**幂等三板斧**：1. **DB 唯一主键/唯一索引**（如 `order_no` 防重复插单）；2. **状态机乐观锁**（`update order set status=PAID where id=? and status=UNPAID`）；3. Redis `SETNX` / 消费去重表 |
| ☐ | 顺序消息（全局有序 vs 局部有序） | `★★～★★★` | 全局有序只能单分区吞吐极低，业务通常只需**局部有序**（如同一订单的创建/支付/发货有序）；实现：1. **生产端**按业务键 `orderId % queueSize` 哈希发往同一个 Partition/Queue；2. **消费端**单个队列单线程串行消费（或拉取后按 `orderId` 哈希进内存多个独立工作队列并发消费） |
| ☐ | 延迟消息与死信队列（DLQ） | `★★` | **延迟消息**：RocketMQ 4.x 支持 18 个固定延迟级别、5.x 基于**时间轮**支持任意秒级定时（电商订单 30 分钟超时取消首选）；RabbitMQ 用队列 TTL + 死信交换机 DLX；**死信队列**：消费重试超最大次数（如 16 次）转入 DLQ，需配告警人工介入补偿，避免毒丸消息卡死正常消费 |
| ☐ | RocketMQ 事务消息底层原理 | `★★★` | 解决「更新本地 DB 与发送 MQ 原子一致」：1. 发 **Half 半消息**（消费者不可见）→ 2. Broker 确认后执行**本地 DB 事务** → 3. 成功向 Broker 发 `Commit`（消息变可见），失败发 `Rollback` → 4. 若网络断掉未收到二次确认，Broker 定时**回调生产者的事务状态回查接口**查 DB 决定提交还是回滚 |
| ☐ | 千万级消息积压怎么应急处理 | `★★～★★★` | 1. 先定位消费变慢根因（代码 Bug 抛异常反复重试 / 下游 DB 慢 SQL / 消费者频繁 Full GC）并修复；2. 若分区数够直接扩容消费者至等于分区数；3. **分区数不够时的标准大招**：临时新建一个 **10 倍分区数的新 Topic** + 写一个极简无业务逻辑的临时消费者把积压消息快速转发到新 Topic，再起 10 倍机器并发消费新 Topic，清空后切回原架构 |
| ☐ | Kafka Rebalance 抖动原因与优化 | `★★★` | 消费者加入/退出或**单批消费太久超过 `max.poll.interval.ms`** 被踢出组，触发全组暂停消费重新分配分区（STW）；优化：调小 `max.poll.records`、合理加大 `max.poll.interval.ms`、耗时逻辑异步化、升级为 `CooperativeStickyAssignor` 增量协作重平衡 |

---

## 十一、微服务架构、RPC 与分布式基础

### 11.1 分布式理论与基础组件

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | CAP 与 BASE 理论在工程中的取舍 | `★～★★` | 分布式网络分区 `P` 必然发生，只能在 **CP（强一致，如 ZooKeeper/Etcd/金融账务）** 与 **AP（高可用最终一致，如 Eureka/Nacos 默认/电商详情页）** 间二选一；互联网业务绝大多数遵循 **BASE（基本可用、软状态、最终一致）** |
| ☐ | 分布式唯一 ID 生成方案对比 | `★★` | 1. UUID（无序伤 B+ 树索引）；2. DB 号段模式（**美团 Leaf-segment 双 Buffer 异步预加载**，趋势递增高性能）；3. **雪花算法 Snowflake**（64 位：1 符号位 + 41 时间戳 + 10 机器 ID + 12 序列号，单机毫秒 4096 个；**时钟回拨解法**：小回拨等待追上、大回拨换备用 `workerId` 或报错） |
| ☐ | ZooKeeper 节点类型与分布式锁 | `★★` | 4 种 ZNode：持久、临时（会话断自动删）、持久顺序、临时顺序；**ZK 分布式锁**：争抢创建**临时顺序节点**，最小序号获锁，其余只监听**前一个序号节点**的删除事件（避免**羊群效应**）；强一致 CP，但写性能远低于 Redis |
| ☐ | Raft 共识算法核心流程 | `★★★～★★★★` | 节点三角色（Leader/Follower/Candidate）；**选主**：任期 `Term` + 随机选举超时时间（防止平票），获过半投票当选；**日志复制**：Leader 写日志同步给 Follower，过半 ACK 后提交（Nacos CP / Etcd / TiKV 基石） |

### 11.2 微服务核心组件与 Netty/RPC

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 注册中心原理（Nacos / Eureka / ZK） | `★★` | 服务启动注册 IP:Port → 定时心跳续约 → 超时踢出健康列表 → 客户端拉取并缓存服务表；**Nacos 特色**：临时实例（微服务默认）走 **AP（Distro 协议）**，持久化实例走 **CP（Raft 协议）**；注册中心全挂时，客户端靠**本地内存/文件缓存**仍可继续调用存量节点 |
| ☐ | 常见负载均衡算法与一致性哈希 | `★～★★` | 轮询、加权轮询、随机、最小活跃连接数、**一致性哈希**（把节点与请求映射到 `0 ~ 2^32-1` 哈希环，顺时针找最近节点；引入**虚拟节点**解决节点少时的数据分布倾斜，增删节点仅影响相邻极少数据，常用于分布式缓存路由） |
| ☐ | RPC 完整调用原理（Dubbo / OpenFeign / gRPC） | `★★` | 像调本地方法一样调远程服务：客户端动态代理封装请求 → 查注册中心 + 负载均衡选节点 → 序列化（JSON/Protobuf/Hessian2）→ Netty TCP 发送 → 服务端解码反射执行并回传结果；**严禁对非幂等写接口开启自动重试！** |
| ☐ | Netty 主从 Reactor 线程模型与内存管理 | `★★～★★★` | `BossGroup`（少量线程专接 `ACCEPT` 连接）→ 注册给 `WorkerGroup`（`NioEventLoop` 单线程绑定多连接用 `epoll` 读写 IO）→ 耗时 DB/RPC 交由独立**业务线程池**（绝不阻塞 IO 线程）；池化堆外 `ByteBuf` 减少 GC，但务必成对 `release()` 防堆外泄漏；`IdleStateHandler` 做心跳保活 |
| ☐ | API 网关（Spring Cloud Gateway） | `★★` | 流量统一入口：路由转发、统一鉴权、黑白名单、限流、跨域、灰度路由；底层基于 Netty/WebFlux 响应式非阻塞模型，**切忌在全局过滤器中做阻塞式同步数据库或 Feign 调用** |
| ☐ | 配置中心动态刷新与全链路追踪 | `★★` | Nacos 配置中心客户端长轮询（Long Polling，30s 挂起有变更立刻返回）+ `@RefreshScope` 动态刷新 Bean；全链路追踪（SkyWalking / OpenTelemetry）靠 HTTP/RPC Header 透传 `TraceId` 与 `SpanId` 还原调用树 |
| ☐ | 分布式定时任务调度（XXL-JOB）原理 | `★★` | 解决 Spring `@Scheduled` 多节点重复跑与单点故障；调度中心与执行器分离；支持**分片广播模式**（`shardIndex`/`shardTotal` 取模把千万级数据平摊给多台机器并行跑）、任务失败告警与防重入阻塞策略 |

### 11.3 高可用保护与分布式事务（3～5 年重点！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 4 大限流算法原理与对比 | `★★` | 1. **固定窗口**（简单，存在窗口交界处 2 倍流量**临界突刺**）；2. **滑动窗口**（把大窗口拆成细粒度小格滑动，缓解突刺）；3. **漏桶**（固定速率匀速流出，强整形但不支持突发流量）；4. **令牌桶**（恒定速率放令牌，桶满丢弃，**既控平均速率又允许适度突发**，Guava `RateLimiter` / Redis+Lua 常用） |
| ☐ | 熔断、降级与隔离（Sentinel） | `★★～★★★` | 防止某下游慢接口把上游线程池全打满引发**服务雪崩**；**熔断三状态**：关闭 → 异常/慢比例超阈值变**打开（直接快速失败走降级 Fallback）** → 过熔断时长变**半开**放行探测请求；隔离方式：线程池隔离（彻底但开销大）vs 信号量隔离（轻量无线程切换，无法超时中断） |
| ☐ | 分布式事务 5 大方案选型对比 | `★★★` | 1. **2PC / XA**：数据库层强一致，两阶段一直锁行资源吞吐极低；2. **Seata AT**：无业务侵入，一阶段提交本地事务并记 `undo_log` 与全局锁，二阶段异步删日志或反向 SQL 回滚；3. **TCC**（Try 预留资源 / Confirm 确认 / Cancel 释放）：高性能但代码侵入大，**必须处理空回滚、幂等、防悬挂**；4. **本地消息表 / RocketMQ 事务消息**（**互联网 90% 业务首选最终一致**）；5. **Saga**（长流程正向执行 + 逆向补偿） |

---

## 十二、搜索引擎（Elasticsearch）与常用 NoSQL

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | ES 核心概念（Index / Shard / Replica） | `★★` | Index（类比库/表）、Document（JSON 行）、Primary Shard（主分片，**创建后不可修改数量**）、Replica Shard（副本分片，高可用 + 分担读流量）；单分片大小建议控制在 **20~50GB** |
| ☐ | 倒排索引原理与 IK 分词器 | `★★` | 正排索引（文档 ID → 内容）vs **倒排索引**（分词词项 Term → 含该词的文档 ID 列表 Posting List），词项字典用 **FST 前缀树**驻留内存加速定位；中文必装 IK 分词器：写入建索引用 **`ik_max_word`**（细粒度全切）、搜索查询用 **`ik_smart`**（粗粒度精准） |
| ☐ | ES 文档写入与近实时搜索（NRT） | `★★～★★★` | 写入同时进 **Memory Buffer** 与顺序写 **Translog**（防宕机丢数）→ 默认每 **1 秒 `Refresh`** 生成不可变 Lucene Segment 写入 OS FileSystem Cache（此时可被搜到，故称近实时）→ 定时 **`Flush`** 刷盘并清空 Translog → 后台异步 **Segment Merge** 合并小段并物理清理标记删除的文档 |
| ☐ | `term` vs `match` & `filter` vs `query` | `★★` | `term` 不分词做精确匹配（字段需为 `keyword` 类型），`match` 会先分词再查；`filter` 上下文**不算相关性 `_score` 且自动走 BitSet 缓存**，过滤条件（如状态/时间范围）一律放 `filter` |
| ☐ | ES 深分页问题与 `search_after` | `★★` | `from=10000, size=10` 需从每个分片各取 10010 条汇总到协调节点排序再扔掉前 10000 条，极易 OOM；**解法**：实时翻页用 **`search_after`**（传上一页最后一条的排序值 + PIT，类似 MySQL 游标分页），离线全量导出用 `scroll` |
| ☐ | MySQL 到 ES 实时同步 3 种方案 | `★★～★★★` | 1. 代码双写（强侵入、失败难一致）；2. 业务发 MQ 异步写 ES；3. **Canal 伪装从库监听 MySQL Binlog → 发 MQ → 消费端幂等批量写入 ES（最解耦主流方案）** + 定时全量/增量对账兜底 |
| ☐ | MongoDB 与 OSS 对象存储使用场景 | `★★` | MongoDB（文档型 JSON/BSON，适合字段动态多变、高写吞吐如日志/表单/评论）；图片/音频/视频/导出报表一律直传 **OSS/S3 + CDN**（前端拿服务端签发的 STS 临时凭证直传，不经过业务服务器省带宽） |

---

## 十三、设计模式、代码规范与软件工程

### 13.1 设计原则与 12 大高频设计模式逐项打卡

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & JDK / Spring 真实源码案例 |
| --- | --- | --- | --- |
| ☐ | 面向对象 SOLID 原则 | `★` | **S** 单一职责、**O** 开闭原则（对扩展开放、对修改关闭——最核心！）、**L** 里氏替换、**I** 接口隔离、**D** 依赖倒置（面向接口编程）+ 迪米特法则（最少知道） |
| ☐ | 单例模式（手写 DCL + 枚举） | `★` | **懒汉双重检查锁定 DCL**：私有构造 + **`volatile` 修饰实例（防 `new` 指令重排导致拿到半初始化对象！）** + 双重判空；**静态内部类**（靠类加载线程安全懒加载）；**枚举单例**（《Effective Java》最推荐，天然防反射与反序列化破坏）；案例：`Runtime`、Spring 单例 Bean |
| ☐ | 工厂模式（简单工厂 / 工厂方法 / 抽象工厂） | `★` | 解耦对象创建与使用；案例：Spring `BeanFactory`、`FactoryBean`、`Calendar.getInstance()`、JDBC `DriverManager` |
| ☐ | 建造者模式（Builder） | `★` | 参数多且可选时链式构建不可变对象，避免构造器参数爆炸；案例：`StringBuilder`、Lombok `@Builder`、`MyBatis SqlSessionFactoryBuilder` |
| ☐ | 代理模式（静态代理 / 动态代理） | `★` | 控制目标对象访问并在前后无侵入增强功能；案例：**Spring AOP**、MyBatis `MapperProxy`、Dubbo/Feign 远程 RPC 代理 |
| ☐ | 装饰器模式（Decorator） | `★` | 动态给对象叠加新职责（替代多层继承爆炸）；案例：**Java IO 流**（`new BufferedInputStream(new FileInputStream(...))`）、Spring `HttpServletRequestWrapper` |
| ☐ | 适配器模式（Adapter） | `★` | 把不兼容的接口转换成期望接口；案例：**Spring MVC `HandlerAdapter`**、`InputStreamReader`（字节流转字符流）、SLF4J 桥接不同日志框架 |
| ☐ | 策略模式（Strategy） | `★～★★` | 封装一组可互换的算法族；案例：`Comparator`、`ThreadPoolExecutor` 的 4 种 `RejectedExecutionHandler`；业务：不同支付渠道/营销折扣计算 |
| ☐ | 模板方法模式（Template Method） | `★～★★` | 父类定义不变的骨架流程，把可变步骤延迟到子类重写；案例：**AQS（`acquire` 骨架 + 子类重写 `tryAcquire`）**、Spring `JdbcTemplate`/`AbstractApplicationContext.refresh()` |
| ☐ | 责任链模式（Chain of Responsibility） | `★～★★` | 请求沿处理器链依次传递过滤；案例：**Servlet `FilterChain`、Spring MVC `HandlerInterceptor`、Netty `ChannelPipeline`、MyBatis 拦截器链**；业务：风控校验/审批流 |
| ☐ | 观察者模式（Observer / 发布-订阅） | `★～★★` | 一对多事件通知解耦；案例：**Spring `ApplicationEvent` + `@EventListener`**、Guava `EventBus`、MQ 发布订阅 |
| ☐ | 享元模式（Flyweight）与外观模式（Facade） | `★` | **享元**（复用不可变细粒度对象省内存）：`IntegerCache(-128~127)`、字符串常量池、数据库连接池；**外观**（提供统一简化入口）：SLF4J 日志门面、MyBatis `Configuration` |

### 13.2 代码实战重构与工程协作

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 用设计模式优雅消除大段 `if-else` | `★★` | 面试高分实战回答：**策略接口 + Spring 自动注入 `Map<String, PayStrategy>`（Key 为 Bean 名/枚举）** 直接 `O(1)` 路由分发；复杂校验流改用**责任链**；订单状态流转改用**状态机** |
| ☐ | RESTful 规范、分层对象与参数校验 | `★` | 区分 `DO/PO`（表实体）、`DTO`（入参/传输）、`VO`（前端展示，防直接暴露表结构敏感字段）；`@RestControllerAdvice` 统一异常处理 + `@Valid`/`@Validated` 校验 |
| ☐ | Git 团队协作高频操作与避坑 | `★` | `git pull --rebase` 保持提交线整洁；`merge`（留分叉记录）vs `rebase`（变基线性化，**严禁对已推送共享主分支做 rebase**）；`cherry-pick` 挑单个 commit；回滚线上代码用 **`git revert`**（新增反向提交，安全留痕）而非 `reset --hard` |
| ☐ | Maven 依赖冲突排查与仲裁原则 | `★～★★` | 冲突表现：`NoSuchMethodError` / `ClassNotFoundException`；仲裁两大原则：**1. 最短路径优先**；**2. 声明顺序优先**；用 `mvn dependency:tree` 或 IDEA Maven Helper 定位，通过 `<exclusions>` 排除或 `<dependencyManagement>` 统一锁定版本 |
| ☐ | 单元测试与全链路日志规范 | `★～★★` | JUnit 5 + Mockito mock 外部 DB/RPC 写可重复单测；日志门面 SLF4J + 异步 Appender；用 **MDC（底层 `ThreadLocal`）在入口拦截器注入 `traceId`** 并随日志打印，排查问题一条 `grep traceId` 串出完整链路 |
| ☐ | DDD 领域驱动设计基础概念 | `★★★～★★★★` | 贫血模型（Service 大泥球）vs 充血模型（行为内聚在领域实体）；了解限界上下文、聚合根、值对象、防腐层 ACL；面试权衡：**简单 CRUD 千万别硬套 DDD，复杂核心域（交易/风控/营销）才适合引入** |

---

## 十四、Nginx、容器化（Docker/K8s）、监控与安全

### 14.1 Nginx、Docker、K8s 与监控

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | Nginx 架构与 4 大核心作用 | `★～★★` | Master（管配置与进程）+ 多 Worker（单线程 `epoll` 非阻塞，高并发低内存）；四大作用：**反向代理、负载均衡（轮询/权重/IP Hash/least_conn）、动静分离、限流（`limit_req_zone` 漏桶）与 HTTPS 卸载** |
| ☐ | Docker 底层原理与镜像分层 | `★★` | 容器轻量隔离三大基石：**Linux Namespace**（视图隔离：PID/NET/MNT/UTS）、**Cgroups**（资源配额：CPU/内存限制）、**OverlayFS 联合文件系统**（镜像只读分层复用 + 顶部可写容器层） |
| ☐ | Docker 线上常用排错命令 | `★` | `docker ps -a`（看容器状态与退出码，**退出码 137 = OOM 被强杀！**）、`docker logs -f --tail=200 <id>`、`docker exec -it <id> /bin/sh`、`docker stats`（实时 CPU/内存）、`docker inspect`（查 OOMKilled/网络/挂载） |
| ☐ | Dockerfile 规范与 Java 容器内存坑 | `★★～★★★` | 多阶段构建（Maven 打包阶段 + 精简 JRE 运行阶段）大幅缩小镜像；**经典生产坑**：容器限 2G 内存时，JVM 若不设合理堆占比（推荐 **`-XX:MaxRAMPercentage=75.0`**，留 25% 给 Metaspace/线程栈/堆外内存），极易超 Cgroups 上限被 Linux **OOM Killer 直接秒杀**（连 HeapDump 都来不及打！） |
| ☐ | Kubernetes（K8s）核心对象与探针 | `★★～★★★` | `Pod`（最小调度单元）、`Deployment`（副本数管理与滚动升级）、`Service`（虚拟 IP 负载均衡）、`Ingress`（七层路由）、`ConfigMap/Secret`；**三大探针**：`startupProbe`（启动完成）、`readinessProbe`（就绪才接流量）、`livenessProbe`（存活，失败自动重启 Pod） |
| ☐ | K8s 零中断发版与优雅停机 | `★★★` | 发版时若直接杀 Pod 会导致在途请求全部 502！标准做法：1. Pod `preStop` Hook 先 `sleep 5~10s` 等 kube-proxy/注册中心把流量摘净；2. 发送 `SIGTERM`；3. Spring Boot 配 **`server.shutdown=graceful`** 拒绝新请求并等在途请求/MQ 消费全部执行完再退出 |
| ☐ | 监控告警可观测性三支柱 | `★★` | **Metrics（指标）**：Prometheus + Grafana 盯 QPS、RT（**重点看 P99 而非平均值！**）、错误率、JVM GC、DB/线程池使用率；**Logging（日志）**：ELK / Loki 集中检索；**Tracing（链路）**：SkyWalking / OpenTelemetry 定位跨服务慢调用 |

### 14.2 后端安全与认证鉴权（高频必考！）

| 掌握 | 细化知识点 / 面试常问 | 星级 | 核心踩分要点 & 避坑细节 |
| --- | --- | --- | --- |
| ☐ | 认证（Authentication）vs 授权（Authorization）与 RBAC | `★` | 认证 = 「你是谁」（登录）；授权 = 「你能干什么」（权限）；经典 **RBAC 模型**：`用户 ↔︎ 角色 ↔︎ 权限（菜单/接口）` 五张表设计 |
| ☐ | OAuth 2.0 授权码模式完整流程 | `★★` | 第三方登录（如微信/GitHub 登录）最安全标准模式：前端跳转授权页 → 用户同意后回调带临时 `code` → **后端拿 `code + client_secret` 在服务端直连认证服务器换 `access_token`**（绝不把 token 暴露给浏览器 URL）→ 用 token 拉用户信息 |
| ☐ | 常见加密算法选型（对称 / 非对称 / 摘要） | `★` | **对称加密（AES）**：加解密同密钥、速度极快，用于大段数据加密；**非对称加密（RSA/ECC）**：公钥加密私钥解密（防窃听）、私钥签名公钥验签（防篡改），速度慢仅用于协商密钥或签名；**单向哈希摘要（SHA-256/MD5）**：不可逆，用于文件完整性校验与密码加盐存储 |
| ☐ | SQL 注入、XSS、CSRF 与 SSRF 防护 | `★～★★` | **SQL 注入**：MyBatis 一律 `#{}` 预编译参数化；**XSS**（恶意 JS 脚本注入）：输入过滤 + 输出 HTML 转义 + Cookie 设 `HttpOnly`；**CSRF**（跨站伪造利用自动携带的 Cookie 发请求）：校验 `Referer/Origin` + `SameSite=Lax/Strict` + CSRF Token / Header 传 Token；**SSRF**：后端请求外部 URL 时严禁访问内网 IP 段（`127.0.0.1`/`10.x`/`169.254`） |
| ☐ | 水平越权与垂直越权（IDOR）防护 | `★～★★` | **水平越权**（用户 A 改请求里的 `orderId=B的订单` 看到 B 的数据）：**铁律！所有查询/修改 SQL 必须带上从登录态取出的 `AND user_id = #{currentUserId}`**（绝不能信任前端传的 `userId`！）；**垂直越权**（普通用户直接调管理员接口）：后端接口严格校验角色权限注解 |
| ☐ | 密码存储与敏感数据加密脱敏 | `★～★★` | 密码严禁明文或裸 MD5（彩虹表秒破），必须用**随机盐 + 慢哈希算法（BCrypt / Argon2 / PBKDF2）**；身份证/手机号入库对称加密（AES-GCM）+ 展示脱敏 + 模糊检索拆分词哈希 |
| ☐ | 开放接口防篡改、防重放与防刷 | `★★` | **防篡改**：参数按字典序拼接 + `AppSecret` 算 HMAC-SHA256 签名校验；**防重放**：请求带 **`timestamp`（超 5 分钟直接拒）+ 唯一 `nonce`（存入 Redis 5 分钟防二次复用）**；**防刷**：按 IP / 用户 ID / 设备指纹维度做 Redis 限流 + 图形验证码 |

---

## 十五、高频场景设计题与简历/面试实战

> **场景题万能 4 步答题框架**（校招到 5 年通用）：① **先问清/假设规模**（日活、QPS、读写比、一致性要求）→ ② **画出核心链路与存储选型** → ③ **重点攻克 2~3 个核心难点**（防超卖、幂等、热点、扩展性）→ ④ **补上降级、监控与对账兜底**。
> 

### 15.1 校招 & 1～3 年高频必考场景题

| 掌握 | 高频场景题 | 星级 | 核心解题方案与踩分要点 |
| --- | --- | --- | --- |
| ☐ | 1. 登录鉴权与双 Token 无感刷新 | `★～★★` | `AccessToken`（短有效期如 15~30min，JWT 无状态校验快）+ `RefreshToken`（长有效期如 7~30 天，存 Redis）；AT 过期前端拦截 401 用 RT 静默换新 AT；修改密码/主动登出删 Redis 中 RT 并把旧 AT 进短黑名单 |
| ☐ | 2. 扫码登录完整实现原理（微信/PC） | `★★` | PC 端请求生成唯一 `uuid` 二维码（Redis 存 `uuid -> UNUSED`）→ PC 轮询/WebSocket 等状态 → 手机已登录态扫码发 `uuid + AppToken` 给服务端改状态为 `SCANNED` → 手机点确认改状态为 `CONFIRMED` 并生成临时凭证 → PC 拿凭证换正式登录态 |
| ☐ | 3. 电商订单 30 分钟超时自动取消 | `★★` | 方案演进：定时扫表（数据大压力高、时效差）→ 内存时间轮（重启丢任务）→ **RocketMQ 延迟消息（推荐主流）** + 兜底定时任务补偿；**核心并发坑**：第 30 分钟恰好同时收到支付回调与超时取消消息 → **数据库乐观锁状态机**（`where id=? and status=UNPAID`）确保只有一个成功，若已取消后支付到账则自动触发原路退款 |
| ☐ | 4. 接口防重复提交与全链路幂等 | `★★` | 前端按钮防连点 + 后端自定义 `@Idempotent` 注解（AOP + Redis `SETNX` 锁 `userId + 请求摘要` 短时间防抖）；核心交易（下单/支付）须靠**提前申请防重 Token** 或 **业务唯一流水号 + DB 唯一索引**硬兜底 |
| ☐ | 5. 实时排行榜（千万级用户 + 同分按时间） | `★★` | Redis `ZSet`（`ZINCRBY` 更新、`ZREVRANGE` 查 Top N、`ZREVRANK` 查自己排名）；**同分先达成者排前面技巧**：`score = 真实分数 + (MaxTimestamp - 当前时间戳) / 10^13`（注意 IEEE 754 double 仅 53 位有效精度，超长需控制位数） |
| ☐ | 6. 短链生成系统（TinyURL） | `★★` | 发号器（雪花/号段）或 MurmurHash 转 **62 进制**（6 位可达 568 亿条）；哈希冲突加盐重试 + DB 唯一索引；热点短链放 Redis + 布隆过滤器防穿透；跳转用 **`302` 临时重定向**（每次经过短链服务，便于统计 PV/UV/来源数据；若仅省服务器压力才用 `301`） |
| ☐ | 7. 高并发扣库存与防超卖 | `★★～★★★` | 普通并发：一条 SQL 原子扣减 **`update sku set stock = stock - 1 where id = ? and stock >= 1`**（无需先查再改！）；高并发：热点商品单行锁争抢严重 → **Redis Lua 脚本原子预扣库存 + MQ 异步写库**；超热单品把 1 个库存 Key 拆成 10 个子库存 Key（**库存分段打散**）提升 10 倍写并发 |
| ☐ | 8. 大文件分片上传与断点续传 | `★★` | 前端计算文件 MD5（先查服务端实现**秒传**）→ 按 5MB 切片并发直传 OSS/服务端 → Redis/DB 记录已上传分片号（断网重传只传缺失片）→ 全部传完通知服务端合并校验 MD5 |
| ☐ | 9. 百万级 Excel 导入导出防 OOM | `★★` | 传统 Apache POI 全量加载 DOM 必 OOM → 导入改用 **EasyExcel SAX 事件流逐行解析**，攒满 1000 条批量写 DB；导出改为**提交异步任务 → 后台分页游标查库流式写临时文件 → 上传 OSS → 通知用户下载** |

### 15.2 3～5 年进阶场景题与面试软实力

| 掌握 | 高频场景题 / 面试实战 | 星级 | 核心解题方案与踩分要点 |
| --- | --- | --- | --- |
| ☐ | 10. 高并发秒杀系统全链路架构 | `★★★` | 漏斗式层层削峰：1. 静态商品页放 CDN + 按钮防抖；2. 网关限流 + 隐藏秒杀接口动态 URL + 答题验证码防脚本；3. 活动前库存预热进 Redis + 本地缓存挡售罄标记；4. **Lua 脚本原子校验「一人一单 + 扣预占库存」**；5. 发 MQ 异步创建订单落库；6. 熔断降级兜底 |
| ☐ | 11. 亿级订单分库分表与多维查询 | `★★★` | 矛盾：买家按 `userId` 查、详情按 `orderId` 查、商家按 `shopId` 查、后台按时间/状态查；解法：**订单号末 4 位嵌入 `userId` 哈希基因（基因法）**让买家和订单号均单库直达；商家端与运营多维检索靠 **Canal 同步 MySQL Binlog 到 ES 异构索引**（或独立维护商家维度的异构冗余表） |
| ☐ | 12. 微博 / 朋友圈 Feed 信息流 | `★★★～★★★★` | **推模式（写扩散）**：发动态写入所有粉丝收件箱（读极快，但千万粉丝大 V 发一条写爆炸）；**拉模式（读扩散）**：读时拉取关注列表动态合并排序（写快，关注人多读慢）；**推拉结合**：普通用户走推、大 V 走拉，活跃用户读时合并收件箱 + 关注的大 V 列表 |
| ☐ | 13. 支付防掉单与资金对账系统 | `★★★` | **防掉单**：三方异步回调幂等处理 + 主动梯度定时查单补偿（10s/30s/2m/10m）；**对账**：T+1 拉取微信/支付宝对账单与我方流水逐笔核对金额与状态，自动识别长款/短款/金额差并触发自动补单或人工差错工单 |
| ☐ | 14. 分布式限流器设计 | `★★★` | Redis + Lua 实现分布式令牌桶或滑动窗口（ZSet 存时间戳或 Hash 存上次填充时间与令牌数）；超高 QPS 时单 Redis 扛不住 → **客户端本地批量预取令牌**（一次向 Redis 拿 100 个令牌本地消耗，降 100 倍网络交互） |
| ☐ | 15. 简历项目包装（STAR 法则）与深挖准备 | `★～★★★` | 简历上每一个写上去的技术词都必须能扛住**连续 3 层追问**（为什么用它不用别的？底层怎么实现？出过什么坑怎么量化收益？）；提前准备 2 个拿手项目亮点（量化数据：RT/QPS/内存/慢 SQL 耗时前后对比） |
| ☐ | 16. 面试高频反问问题准备 | `★～★★` | 展现工程思考而非问薪资福利：1. 团队目前核心业务与技术栈演进方向是什么？2. 这个岗位入职前 3~6 个月最看重解决哪些技术挑战？3. 团队日常代码评审、测试与线上稳定性保障机制是怎样的？ |

---

## 附录：校招 / 1～3 年 / 3～5 年一步到位打卡路线

1. **校招 / 实习生（0～1 年）**：
    - **第一阶段（保底拿面试）**：优先打完所有 **`★`** 条目 + [算法题单](./leetcode-interview-guide.md) 128 道 `🔥🔥🔥` 高频手撕题。
    - **第二阶段（冲大厂 Offer）**：攻克全部 **`★★`** 条目（尤其 HashMap、ConcurrentHashMap、锁升级、线程池、JVM GC、TCP、Spring 三级缓存与事务失效、MySQL B+树/MVCC/锁、Redis 持久化与三大缓存问题、MQ 不丢不重），并吃透模块十五的 **1～9 号场景题**。
2. **1～3 年（初中级开发）**：
    - 全部 **`★`** + **`★★`** 零死角，做到每一项都能结合自己的线上项目举例；重点拿下 **`★★★`** 中的 SQL 调优、死锁/OOM/CPU 排查、缓存一致性、分布式锁与事务消息。
3. **3～5 年（高级开发 / P6）**：
    - 全部 **`★`** + **`★★`** + **`★★★`** 融会贯通，并掌握 **`★★★★`** 拔高项（虚拟线程、分代 ZGC、字节码探针、多级缓存、DDD 权衡），在系统设计题（10～14 号）中清晰表达**架构取舍（Trade-off）与容量估算**。