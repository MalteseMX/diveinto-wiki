---
title: Spring / Spring Boot 3 核心原理：IoC 三级缓存、AOP 动态代理与事务失效真相
description: 从零手写纯 JDK 迷你三级缓存与动态代理事务实验，彻底讲透 Spring Bean 生命周期、为何非要三级缓存、JDK vs CGLIB、Spring Boot 3 自动装配，以及全部高频 @Transactional 失效事故。
---

# Spring / Spring Boot 3 核心原理：IoC 三级缓存、AOP 动态代理与事务失效真相

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [Spring Boot 3 开发实战与 Web MVC 请求全链路](/02-backend/java/11-springboot3-mvc-and-mybatis) 建立整体 接口/ORM 体感，并了解 Java 反射与接口；若想理解 `ThreadLocal` 事务上下文可顺带看 [AQS 与并发](/02-backend/java/10-aqs-threadpool-and-virtual-threads)
> **核心内容**：
> - Spring 到底是怎么管着成百上千个 Bean 的？从零拆透 Bean 完整生命周期，以及 **为什么循环依赖非要搞出“三级缓存”**（两级到底哪一步会翻车？）
> - AOP 动态代理底层 **JDK Proxy vs CGLIB** 到底差在哪？为什么 `proxy instanceof OrderServiceImpl` 会返回 `false`？
> - **零 Maven 依赖亲手跑通实验**：亲眼见证“同一个类里 `this.inner()` 自调用”绕过动态代理，导致 `@Transactional` 彻底失效、脏数据直接留在数据库！
> - Spring Boot 3 自动装配（从 `spring.factories` 演进到 `AutoConfiguration.imports`）底层原理，以及线上最容易踩爆的 **8 大事务失效真相**。

## 0. 没有 Spring 之前，写后端像在搭纸牌屋

想象你刚入职一家电商公司，接手一个完全没有 Spring 的原生 Java 项目。你要写一个下单服务 `OrderService`，它依赖 `InventoryService`（扣库存）、`CouponService`（核销券）、`PayService`（调支付）；而 `PayService` 又依赖 `HttpClient` 和 `DatabasePool`……

没有容器时，你的业务代码会变成这样：

```java
// 地狱级手动组装：谁改了一个构造参数，全项目几十个 new 全要跟着改！
OrderService orderService = new OrderService(
    new InventoryService(new DataSource(url, user, pwd)),
    new CouponService(new RedisClient(host, port)),
    new PayService(new HttpClient(timeout))
);
```

更崩溃的是横切关注点（**打日志、验权限、开事务、回滚事务**）：你在 200 个 Service 方法里，每个方法开头都要复制粘贴 `conn.setAutoCommit(false); try { ... conn.commit(); } catch { conn.rollback(); }`——只要有一个实习生漏写了 `rollback()`，线上就资损！

**Spring 只发明了两件极其朴素、却统治了 Java 生态二十年的武器**：
1. **IoC / DI（控制反转 / 依赖注入）**：你别自己 `new` 对象了，把所有对象（**Bean**）交给 Spring 这个“总包工头工厂”统一创建、装配、销毁；你需要谁，喊一嗓子（构造器注入），工厂自动塞给你！
2. **AOP（面向切面编程）**：你别在 200 个业务方法里复制粘贴事务代码了，Spring 在交给你对象之前，**偷偷给它套一层“代理外套（Proxy）”**——外面的调用先经过代理外套的拦截逻辑（开事务、打日志、做限流），再转调真正的业务方法！

一句话先记住本篇灵魂：**Spring 的一切魔法——尤其是 `@Transactional`、`@Async`、`@Cacheable`——全都建立在“你拿到的是代理外套，不是裸体原始对象”这一件事上。只要绕开了外套，魔法当场失效！**

## 1. 第一步直觉推演：如果让你设计一个 Spring 容器

假设我们用一张 `Map<String, Object> singletonObjects`（单例池）来存造好的 Bean。一个 Bean 从零诞生到能被业务使用，必须按顺序走完下面几道流水线：

1. **读图纸（`BeanDefinition`）**：扫描 `@Component` / `@Service` / `@Configuration` + `@Bean`，把每个类的类名、构造参数、作用域、初始化方法记成元数据图纸（此时**还没 `new` 对象！**）。
2. **实例化（Instantiation）**：通过反射调用构造器，在堆里分配出空壳对象（`new OrderServiceImpl()`），里面的依赖字段全是 `null`。
3. **属性填充（Populate Properties）**：发现它需要 `InventoryService`，就去单例池找；找不到就递归先创建 `InventoryService`，然后反射注入进来。
4. **初始化（Initialization）**：依次触发各种 Aware 回调 → **`BeanPostProcessor.postProcessBeforeInitialization`** → `@PostConstruct` / `InitializingBean.afterPropertiesSet()` → **`BeanPostProcessor.postProcessAfterInitialization`**！
   - **划重点！AOP 动态代理外套，正常情况下就是在这最后一步 `postProcessAfterInitialization` 里套上去的！**
5. **入池待命 & 优雅销毁**：把最终对象（可能是原始对象，也可能是代理对象！）放进单例池 `singletonObjects`；容器关闭时触发 `@PreDestroy` / `DisposableBean.destroy()`。

<DiagramSlot
  id="java-spring-01-bean-lifecycle"
  title="Spring 单例 Bean 完整生命周期（AOP 代理到底在哪一步诞生的？）"
  type="横向流水线流程图"
  goal="一口气理清「实例化 ≠ 初始化」，精准定位 AOP 代理生成的正常时机与循环依赖时的提前时机"
>

- **整体布局**：从左到右 6 个大圆角步骤卡片串联，下方用两条橙色虚线回调箭头标注 `BeanPostProcessor` 前后拦截点。
- **核心元素与标注**：
  - ① `加载 BeanDefinition`（图纸阶段，未占业务堆）
  - ② `实例化 createBeanInstance`（堆里出现空壳对象 `rawA`，字段全 `null`；旁挂黄色气泡「循环依赖时在此向三级缓存注册 `ObjectFactory`！」）
  - ③ `属性填充 populateBean`（递归 `getBean` 注入依赖 `@Autowired` / 构造器）
  - ④ `Aware + 前置处理器 + 初始化`（`BeanNameAware` → `BPP.before` → `@PostConstruct` → `afterPropertiesSet`）
  - ⑤ **`BPP.after`（标绿星！正常 AOP 代理包装在此生成！）**
  - ⑥ `存入一级缓存 singletonObjects` → 对外服务 → 容器关闭 `@PreDestroy`
- **关键流向与高亮**：把「② 注册三级缓存工厂」和「⑤ 正常生成代理」用一条弧线连起来，旁注「若提前在 ③ 就被依赖者触发生成了早期代理，⑤ 就会跳过重复代理，保证全局唯一！」

</DiagramSlot>

*(小彩蛋：顺带秒懂 **`BeanFactory` vs `FactoryBean`** 这对常考双胞胎——`BeanFactory` 是整个 Spring **造 Bean 的大工厂接口**；`FactoryBean` 是个**专门帮你定制复杂对象的特种 Bean**，比如 MyBatis 的 `SqlSessionFactoryBean`：你调 `getBean("myFactory")` 拿到的是它 `getObject()` 造出来的成品，想拿工厂本身得加个 `&` 前缀 `getBean("&myFactory")`！)*

## 2. 现代核心原理深度解剖

### 2.1 循环依赖终极追问：为什么 Spring 非要用“三级缓存”？

先看一个真实噩梦：`ServiceA` 里注入了 `ServiceB`，而 `ServiceB` 里又注入了 `ServiceA`（鸡生蛋、蛋生鸡）！
- 如果只有**一级缓存 `singletonObjects`**（只放完全初始化好的成品）：A 刚 `new` 完空壳还没进池，跑去填属性 B；B 又去池里找 A，找不到就重新 `new` 一个 A……**无限递归直接 `StackOverflowError`！**

既然一级缓存不够，那我加个**二级缓存 `earlySingletonObjects`**，A 刚 `new` 完空壳（还没填属性），立刻塞进二级缓存，不就破了吗？
- B 去找 A → 在二级缓存拿到 `rawA` → B 顺利完成并进一级缓存 → A 拿到 B 完成初始化并移进一级缓存。**等等！如果没有 AOP 代理，两级缓存确实已经完全够用了！**

**那第三级缓存 `singletonFactories`（`Map<String, ObjectFactory<?>>`）到底是干嘛的？**
答案只有四个字：**保住 AOP 原则！**
假设 **`ServiceA` 加了 `@Transactional` 或日志切面 AOP**！
- 如果你只有两级缓存，在 A 实例化完**还没填属性**时，你面临一个两难死局：
  - **选择 1**：直接把原始空壳 `rawA` 塞进二级缓存 → 那么 B 注入到自己字段 `b.a` 里的就是**原始裸对象 `rawA`**！等 A 走完初始化变成 `proxyA` 放进一级缓存后，**全系统出现了两个不同的 A（别人手里是 `proxyA`，B 手里却是 `rawA`，调 B 内部 `a.save()` 事务全丢，而且破坏了单例唯一性！）**。
  - **选择 2**：不管有没有循环依赖，在所有 Bean 刚 `new` 完空壳时**全部提前创建代理**塞进二级缓存 → 哪怕根本没有循环依赖的 99% 的 Bean，也被强行把 AOP 代理提前到了属性填充之前，**违背了 Spring“在初始化完成后的 `BeanPostProcessor` 里才做代理”的生命周期契约**！
- **Spring 的神来之笔——三级缓存**：放进去的不是成品对象，也不是提前生成的代理，而是一段 **延迟执行的 Lambda 工厂 `() -> getEarlyBeanReference(beanName, mbd, bean)`**！
  - **99% 没有循环依赖时**：这个 Lambda 压根不会被执行，Bean 老老实实走到生命周期第 5 步再生成代理，完美遵守规范！
  - **1% 真发生循环依赖时**：B 回头找 A，命中三级缓存 → 现场触发 Lambda，**按需提前生成 `proxyA`** → 立刻放进**二级缓存 `earlySingletonObjects`** 并删掉三级缓存（防止如果还有 C 也依赖 A，再调一次 Lambda 造出第二个不同的代理 `proxyA2`！）→ 最后 A 自己走完初始化后，直接从二级缓存把同一个 `proxyA` 搬进一级缓存，**全系统从头到尾只有一个 `proxyA`！**

<DiagramSlot
  id="java-spring-02-three-level-cache"
  title="Spring 三级缓存化解「ServiceA ⇄ ServiceB 循环依赖 + AOP 代理」全时序"
  type="泳道缓存跃迁图"
  goal="彻底看透 L1/L2/L3 各自存什么，以及「为什么两级不够、为什么升到 L2 后要立刻删 L3」"
>

- **整体布局**：顶部横向画 3 个缓存桶：`L1 singletonObjects (成品单例)`、`L2 earlySingletonObjects (早期对象/早期代理)`、`L3 singletonFactories (ObjectFactory 工厂 lambda)`。下方按编号 ① → ⑥ 画出创建流程。
- **核心元素与标注**：
  - ① 实例化 `rawA`，**存入 L3**：`serviceA -> () -> getEarlyBeanReference(rawA)`。
  - ② 填充 `rawA.b` → 触发创建 `serviceB`，实例化 `rawB` 并同样存入 L3。
  - ③ 填充 `rawB.a` → 调用 `getSingleton("serviceA")`：L1 未命中 → L2 未命中 → **命中 L3！执行 Lambda 提前生成 `proxyA`！**
  - ④ 将 `proxyA` **放入 L2，并从 L3 移除 `serviceA`**（红字标注「防止 C 也循环依赖时二次创建出不一样的代理！」）。
  - ⑤ `rawB` 注入 `proxyA`，完成初始化 → 移入 **L1 (`serviceB`)**。
  - ⑥ 回到 `rawA` 注入 `serviceB` → 从 L2 取出**同一个 `proxyA`**，跳过重复代理 → 移入 **L1 (`serviceA`)** 并清空 L2！
- **关键流向与高亮**：底部醒目提示「**铁律局限**：三级缓存只能解决**属性注入 / Setter 注入**的单例循环依赖！**构造器循环依赖**（连对象都 `new` 不出来，没法进 L3）与 **Prototype 多例循环依赖**，Spring 直接报错 `BeanCurrentlyInCreationException`！」

</DiagramSlot>

下面直接看 **浓缩自 Spring `DefaultSingletonBeanRegistry.getSingleton` 的真实核心源码**（不到 25 行，每一行都值千金）：

```java
// 浓缩自 org.springframework.beans.factory.support.DefaultSingletonBeanRegistry
protected Object getSingleton(String beanName, boolean allowEarlyReference) {
    // ① 先查一级缓存（成品单例池，无锁快速通道）
    Object singletonObject = this.singletonObjects.get(beanName);
    if (singletonObject == null && isSingletonCurrentlyInCreation(beanName)) {
        // ② 只有“正在创建中”的 Bean（发生了循环依赖！），才查二级缓存
        singletonObject = this.earlySingletonObjects.get(beanName);
        if (singletonObject == null && allowEarlyReference) {
            synchronized (this.singletonObjects) {
                // 双重检查（类似 DCL！防止多线程并发初始化）
                singletonObject = this.singletonObjects.get(beanName);
                if (singletonObject == null) {
                    singletonObject = this.earlySingletonObjects.get(beanName);
                    if (singletonObject == null) {
                        // ③ 命中三级缓存！拿到延迟工厂 ObjectFactory
                        ObjectFactory<?> singletonFactory = this.singletonFactories.get(beanName);
                        if (singletonFactory != null) {
                            // 现场回调：必要时提前生成 AOP 代理对象！
                            singletonObject = singletonFactory.getObject();
                            // ④ 升级放入二级缓存，并删掉三级缓存，确保后续依赖者拿到同一个引用！
                            this.earlySingletonObjects.put(beanName, singletonObject);
                            this.singletonFactories.remove(beanName);
                        }
                    }
                }
            }
        }
    }
    return singletonObject;
}
```

*(工程提醒：在 **Spring Boot 2.6+ / Spring Boot 3** 中，官方甚至**默认直接禁止了循环依赖**！因为循环依赖本身是糟糕的模块设计信号。如果你遇到老项目升级报错，正规解法是**拆解职责 / 用事件驱动解耦**，次选才是 `@Lazy` 懒加载打破环，绝不要无脑靠配置打开 `allow-circular-references: true`！)*

### 2.2 AOP 动态代理：JDK Proxy vs CGLIB 的底层真相

Spring AOP 的“代理外套”有两种织造工艺：

| 对比维度 | **JDK 动态代理（JDK Proxy）** | **CGLIB 字节码代理** |
| :--- | :--- | :--- |
| **底层原理** | 实现目标对象的**接口**（`Proxy.newProxyInstance`），生成 `$ProxyN` 类，转发给 `InvocationHandler.invoke` | 通过 ASM 动态生成目标类的**子类**（`OrderServiceImpl$$SpringCGLIB$$0`），重写非 final 方法拦截 |
| **强制限制** | 目标类**必须实现至少一个接口**；生成的代理类**不是**实现类子类（`proxy instanceof Impl == false`！） | **无法代理 `final` 类**，也**无法重写拦截 `final` / `private` / `static` 方法**！ |
| **Spring Boot 3 默认** | 若配置 `spring.aop.proxy-target-class=false` 且目标有接口时启用 | **Spring Boot 2.x / 3.x 默认 `true`（优先使用 CGLIB！）**，避免开发用具体类注入时直接报错 |
| **性能特征** | 现代 JDK（17~25）反射调用已极度优化，生成代理类快 | 生成子类字节码稍慢，运行时调用重写方法极快（传统通过 CGLIB 生成方法索引类 **FastClass** 避开反射调用；Spring 6+ 已随现代 JVM 优化逐渐弱化传统 FastClass） |

<DiagramSlot
  id="java-spring-03-jdk-vs-cglib"
  title="JDK 动态代理 vs CGLIB 代理对象结构与「为什么 this 自调用会穿透外套」"
  type="左右类结构与穿透对比图"
  goal="让读者一眼看懂两种代理的继承关系，同时一秒悟透「this 指向的是内部裸对象，不是外部代理外壳」"
>

- **整体布局**：左栏画 `JDK Proxy` 类关系与调用路径，右栏画 `CGLIB` 子类代理关系与 `this` 自调用穿透路径。
- **核心元素与标注**：
  - **左栏（JDK Proxy）**：虚线接口框 `OrderService` ← 同时被 `OrderServiceImpl`（目标裸对象）和 `$Proxy0`（代理外壳）实现；`$Proxy0` 内部持有 `InvocationHandler` 和 `target` 引用。标红字：`$Proxy0` 与 `OrderServiceImpl` 是**兄弟关系**，不是父子！
  - **右栏（CGLIB）**：父类框 `OrderServiceImpl` ← 虚线继承实心框 `OrderServiceImpl$$SpringCGLIB$$0`（代理子类），**同时**内部仍持有被注入的原始 `target` 对象引用。标橙字：`final` 方法 / `private` 方法子类重写不了，直接失效！
- **关键流向与高亮**：画一个绿色外部调用箭头打在代理外壳上 → 进入 `TransactionInterceptor` 开事务 → 转发进 `target.placeOrder()` → 在 `target` 内部画出一条红色弯箭头 `this.recordPoints()` **直接打回 `target` 自己**，完全绕开了顶层的代理外套！

</DiagramSlot>

### 2.3 跟着我跑一遍（零依赖实跑实验）：亲眼看懂自调用事务失效 + 三级缓存！

不用拉几百 MB 的 Maven 依赖！我们把纯 JDK 实现的迷你 Spring 动态代理事务引擎和三级缓存写在了 [`labs/java/spring-proxy/MiniSpringTxDemo.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/spring-proxy/MiniSpringTxDemo.java) 里。一键编译运行：

```bash
javac -encoding UTF-8 labs/java/spring-proxy/MiniSpringTxDemo.java
java -cp labs/java/spring-proxy MiniSpringTxDemo
```

本机 **JDK 25.0.5.1** 真实实跑输出（每一行都值得细看！）：

```text
=== Part 1: JDK Dynamic Proxy & Self-Invocation Transaction Bug ===
proxy class                 : $Proxy0
proxy instanceof Impl?      : false
proxy instanceof Interface? : true

--- Case 1: Normal call via proxy ---
  [TX] BEGIN    for OrderServiceImpl.createOrderAndFail | snapshot={orders=0, points=0}
    [BIZ] inserted order, db={orders=1, points=0}
  [TX] ROLLBACK for createOrderAndFail | reason=payment gateway timeout | restored db={orders=0, points=0}
  [CALLER] caught exception: payment gateway timeout
DB after Case 1: {orders=0, points=0} (expected orders=0, points=0)

--- Case 2: Self-invocation bug (this.recordPointsAndFail) ---
    [BIZ] outer (non-tx) inserted order, calling this.recordPointsAndFail()
    [BIZ] added +100 points, db={orders=1, points=100}
  [CALLER] caught exception: points rule check failed
DB after Case 2: {orders=1, points=100} (BUG! points=100 was NOT rolled back!)

--- Case 3: Fixed (call via selfProxy / separate Bean) ---
    [BIZ] outer (non-tx) inserted order, calling selfProxy.recordPointsAndFail()
  [TX] BEGIN    for OrderServiceImpl.recordPointsAndFail | snapshot={orders=1, points=0}
    [BIZ] added +100 points, db={orders=1, points=100}
  [TX] ROLLBACK for recordPointsAndFail | reason=points rule check failed | restored db={orders=1, points=0}
  [CALLER] caught exception: points rule check failed
DB after Case 3: {orders=1, points=0} (points rolled back to 0; outer non-tx order=1 kept)

=== Part 2: Mini Spring 3-Level Cache (Circular Dependency + AOP Proxy) ===
[1] instantiated raw ServiceAImpl @816f27d
[2] registered ObjectFactory for 'serviceA' in L3 (singletonFactories)
[3] filling serviceA.b -> instantiated raw ServiceBImpl
  [L3->L2] cycle detected for 'serviceA', invoking ObjectFactory to expose early proxy!
[4] serviceB injected early proxy of serviceA and promoted 'serviceB' to L1
[5] promoted 'serviceA' from L2 to L1 | same proxy instance? true
[CHECK] serviceB.callA() => ServiceB -> [AOP-Logged] ServiceA(hasB=true) [aClass=$Proxy3]
```

**停下来对照代码看这三段输出，比背十遍八股管用一百倍！**
1. **`proxy instanceof Impl? : false`**：如果代码里写 `@Autowired private OrderServiceImpl service;` 且走的是 JDK 动态代理，启动直接报类型不匹配！
2. **Case 1 vs Case 2 vs Case 3**：
   - **Case 1**：从外部调 `proxy.createOrderAndFail()`，顺利触发 `[TX] BEGIN` → 抛异常 → `[TX] ROLLBACK`，数据库干净归零 `{orders=0, points=0}`。
   - **Case 2（经典线上资损 Bug！）**：外层 `placeOrderWithSelfCall()` 没加事务注解，内部调用 `this.recordPointsAndFail()`（明明标了 `@MiniTransactional`！）——**输出里根本没有 `[TX] BEGIN` 和 `[TX] ROLLBACK`**，积分直接脏留在数据库 `{orders=1, points=100}`！
   - **Case 3（修复后）**：改走 `selfProxy.recordPointsAndFail()`（生产最推荐**拆成独立 `PointsService` Bean 注入**！），拦截器重新生效，`points` 稳稳回滚回 `0`！
3. **Part 2（三级缓存实跑轨迹）**：清楚看见 `L3` 注册 → `serviceB` 触发 `[L3->L2]` 提前生成代理 → `serviceA` 最终晋升 `L1` 时 **`same proxy instance? true`** → `serviceB.callA()` 打印出 `[AOP-Logged] ServiceA(hasB=true) [aClass=$Proxy3]`！

### 2.4 Spring `@Transactional` 底层与 Spring Boot 3 自动装配全景

Spring 声明式事务本质上只靠 **`TransactionInterceptor`** + **`PlatformTransactionManager`** + **`ThreadLocal` 连接绑定** 三件套运转：
- 代理收到调用 → 从 `DataSource` 借出一条 JDBC 连接，设置 `autoCommit = false`，**绑定到当前线程的 `ThreadLocal`**（`TransactionSynchronizationManager`）→ 所以同一个线程里后续调用的 5 个 Mapper/DAO 全都会拿到**同一条数据库连接**，才能一起提交、一起回滚！
- 同时把当前事务状态放进栈，支持著名的 **7 种事务传播行为**（最常考 3 种）：
  - **`REQUIRED`（默认）**：有事务就加入（同生共死），没事务就新建。
  - **`REQUIRES_NEW`**：不管外层有没有，**先挂起外层事务**，另开一条全新连接开独立事务（适合“核心下单哪怕回滚，审计日志必须落盘”的场景；注意**极易引发死锁或双倍占用连接池！**）。
  - **`NESTED`**：依赖 JDBC **Savepoint 保存点**，子事务失败只回滚到保存点，外层可决定是否连带回滚。

#### Spring Boot 3 自动装配（别再背过时的 `spring.factories` 了！）

[第 11 篇](/02-backend/java/11-springboot3-mvc-and-mybatis) 已从“开发启动体验”视角带大家串联过自动装配流程；这里我们从 **SPI 演进与注解筛选机制** 切入补齐底层拼图。面试被问“为什么加了一个 `spring-boot-starter-data-redis` 依赖，写一行 `@Autowired RedisTemplate` 就能直接用？”时，顺着下面这条链路答：

<DiagramSlot
  id="java-spring-04-boot3-autoconfig"
  title="Spring Boot 3 自动装配全链路（SPI 演进：spring.factories → AutoConfiguration.imports）"
  type="纵向管道流程图"
  goal="一口气打通 Spring Boot 3 约定大于配置的核心原理，并纠正过时的 Spring Boot 2 文件路径"
>

- **整体布局**：自上而下 5 层流水线，右侧配一条绿色「条件过滤筛子」与一条蓝色「用户配置覆盖优先箭头」。
- **核心元素与标注**：
  - ① `@SpringBootApplication` 启动注解拆解为三合一：`@SpringBootConfiguration` + `@ComponentScan` + **`@EnableAutoConfiguration`**。
  - ② `@EnableAutoConfiguration` 通过 `@Import(AutoConfigurationImportSelector.class)` 触发扫描机制。
  - ③ **加载候选清单（版本演进红框！）**：Spring Boot 2.7 以前读 `META-INF/spring.factories`；**Spring Boot 3.0 彻底移除旧方式，改为读取 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`**（一行一个全限定自动配置类）。
  - ④ **条件注解过滤筛（`@Conditional` 家族）**：`@ConditionalOnClass`（classpath 有没有这个类？）、`@ConditionalOnMissingBean`（**用户自己配了就让位！**）、`@ConditionalOnProperty`（yml 开关开了没？）。
  - ⑤ 绑定 `application.yml`（`@EnableConfigurationProperties`），将生效的配置 Bean 注入 IoC 容器。
- **关键流向与高亮**：把 `@ConditionalOnMissingBean` 用绿色高亮标注「这就是“约定大于配置”的核心：默认给你开箱即用，但你随时能自定义覆盖」。

</DiagramSlot>

*(顺带加分项：Spring Boot 3 基于 **Spring Framework 6**，基线要求 **JDK 17+**、包名从 `javax.*` 全面迁至 **`jakarta.*`**，并深度支持 **GraalVM AOT 原生镜像编译** 与 **Spring Boot 3.2+ 一键开启虚拟线程 `spring.threads.virtual.enabled=true`**！)*

## 3. 生产环境高频踩坑与排障实战

### 3.1 `@Transactional` 失效全景清单（背会这 8 条，线上少赔几十万）

<DiagramSlot
  id="java-spring-05-tx-pitfalls"
  title="Spring @Transactional 事务失效 8 大暗坑全景地图"
  type="分类辐射排查图"
  goal="帮读者形成肌肉记忆：线上遇到“报错了数据却没回滚”，按「没走代理 / 异常被吞 / 线程越界 / 底层不支持」四大象限 10 秒定位"
>

- **整体布局**：中心节点 `@Transactional 失效`，向四周辐射出四大象限（每象限 2 个具体红牌陷阱）。
- **核心元素与标注**：
  - **象限 A（根本没进代理！）**：① **同类 `this` 自调用**（最常见！）；② 方法为 `private` / `final` / `static`（代理重写/拦截不到）。
  - **象限 B（异常规则踩雷！）**：③ `try-catch` 吞掉异常未重抛；④ 抛出了 **受检异常（Checked Exception，如 `IOException`）**，而默认只回滚 `RuntimeException` 与 `Error`！→ 铁律：统一写 **`@Transactional(rollbackFor = Exception.class)`**！
  - **象限 C（容器/线程脱离！）**：⑤ 类没有交给 Spring 管理（自己 `new` 出来的）；⑥ **方法内另开新线程异步写库**（`ThreadLocal` 连接不共享，子线程不在当前事务里！）。
  - **象限 D（事务属性/引擎！）**：⑦ 错用 `Propagation.NOT_SUPPORTED` / `NEVER` 或 `readOnly=true`；⑧ MySQL 表用了不支持事务的古老引擎（如 MyISAM）。
- **关键流向与高亮**：底部附排障绝招：「加日志配置 `logging.level.org.springframework.jdbc.support.JdbcTransactionManager=DEBUG`，没看到 `Creating new transaction` 就是根本没进事务！」

</DiagramSlot>

*(注：图内象限 D 提到的古老引擎 **MyISAM** 之所以不支持事务，是因为它没有维护记录修改前镜像、用来支撑回滚的 **Undo Log 事务日志**；这将在后续 MySQL 事务篇展开。现代 MySQL 8+ 默认表引擎均已使用 InnoDB。)*

### 3.2 生产大坑二：大事务把数据库连接池彻底打爆！

新手常喜欢把 `@Transactional` 直接扣在 Controller 或超长方法头上，里面先**查 DB → 调支付宝 HTTP 接口（耗时 2 秒）→ 发短信/MQ → 再更新 DB**！
- **灾难后果**：整个 2 秒钟里，**这条昂贵的 MySQL 数据库连接一直被死锁占着不放！**（假设连接池 HikariCP 上限只有 20，只要来 20 个并发请求，整个服务的**所有接口全部卡死超时**！）而且如果更新的是热点商品行，InnoDB **行锁**也被死死霸占 2 秒，引发连锁雪崩！
- **铁律**：**绝不在 `@Transactional` 方法里发起任何远程 RPC/HTTP、文件上传或耗时计算！** 正确姿势：用编程式事务 **`TransactionTemplate`** 精准只包住那几毫秒的纯写库操作；发 MQ 通知用事务提交后回调（`TransactionSynchronization.afterCommit`）或本地消息表/RocketMQ 事务消息！

### 3.3 生产大坑三：Spring MVC / Filter / Interceptor 里的多例状态污染与异步吞上下文

Spring 默认的 `@Service` / `@Controller` 全是**单例（Singleton）**——全公司所有用户的并发请求都在共享**同一个实例**！如果有人在 `OrderService` 里随手写了个成员变量 `private OrderDTO currentOrder;` 来在方法间传值，线上立刻上演“张三下单扣了李四的钱”。**铁律：无状态设计，严禁在单例 Bean 里存请求级可变成员变量！**

## 4. 选型权衡（Trade-off）与生产实战视角

| 方案 | 代码侵入 | 控制粒度 | 能否避免自调用陷阱 | 进阶实战推荐场景 |
| :--- | :---: | :---: | :---: | :--- |
| **声明式 `@Transactional`** | 低 | 方法级 | ❌ 容易踩坑 | 简短、纯粹的单一写库 Service 方法（必加 `rollbackFor = Exception.class`） |
| **编程式 `TransactionTemplate`** | 中 | **精确到代码块** | ✅ **100% 免疫自调用与代理失效！** | **大厂核心交易/支付链路首选**：先做 RPC/校验，再精确包住几毫秒 DB 写入，彻底消灭大事务 |
| **分布式事务（Saga / 本地消息表 / MQ）** | 高 | 跨微服务 | — | 跨数据库、跨服务场景（单机 `@Transactional` 彻底无能为力！将在板块 06 分布式事务专题展开） |

关于**依赖注入方式**：如今 Spring 官方强烈推荐 **构造器注入**（配合 `private final` 字段），彻底抛弃字段 `@Autowired`——好处有三：① 依赖不可变且非空安全；② 写单元测试直接 `new Service(mockRepo)` 无需启动容器；③ **启动阶段立刻暴露循环依赖坏味道**，逼你写出高内聚低耦合的模块化架构！

## 5. 常见追问

- **第 1 问（`Lv1 校招`）**：简单说说 Spring Bean 的生命周期，以及 AOP 代理是在哪一步创建的？
  - **自然回答**：从 `BeanDefinition` 图纸出发，一路串讲 `实例化（new 出空壳）→ 属性填充（注入依赖）→ Aware 与初始化（@PostConstruct / afterPropertiesSet）→ 存入单例池`，点睛收尾：“AOP 动态代理正常是在初始化完成后的 **`BeanPostProcessor.postProcessAfterInitialization`** 里套上去的——只有发生了循环依赖时，才会提前到三级缓存回调里生成。”

- **第 2 问（`Lv2 社招`）**：Spring 怎么解决循环依赖的？为什么一定要“三级缓存”，两级不行吗？
  - **自然回答**：精准区分“普通循环依赖”和“带 AOP 的循环依赖”：“如果全工程都没 AOP，二级缓存确实够用！之所以加第三级 **`singletonFactories`**（放 `ObjectFactory` Lambda 而不是现成对象），是为了**既不提前破坏 AOP 代理的生命周期顺序，又能保证发生循环依赖时只生成一个唯一的早期代理**——99% 没成环时 Lambda 不执行；一旦 B 回头找 A 成环，立刻触发 Lambda 生成 `proxyA` 放进二级缓存并**删掉三级缓存**，确保 A、B、C 全系统拿到的都是同一个代理引用。”再补边界：“构造器循环依赖和多例循环依赖三级缓存都救不了，且 Spring Boot 3 默认已禁用循环依赖。”

- **第 3 问（`Lv2 社招`）**：JDK 动态代理和 CGLIB 有什么区别？Spring Boot 3 默认用哪个？
  - **自然回答**：JDK 代理靠**实现接口**（代理类与实现类是兄弟，`instanceof Impl` 是 `false`）；CGLIB 靠**生成子类重写方法**（没法代理 `final` 类和 `final`/`private`/`static` 方法）。**Spring Boot 2/3 默认开启 `proxy-target-class=true` 优先用 CGLIB**，省掉强绑接口的麻烦，但写业务时仍要注意别在需要代理的方法上加 `final`/`private`。

- **第 4 问（`Lv2~3`）**：线上的 `@Transactional` 突然不回滚了，你会怎么排查？常见失效场景有哪些？
  - **自然回答**：先给排查抓手（看 `JdbcTransactionManager` DEBUG 日志有没有 `Creating new transaction`），再按“代理层 → 异常层 → 线程层 → 引擎层”报出核心 8 条：**① 同类 `this` 自调用绕过代理**（重点讲自己用纯 JDK 代理复现脏数据、解法是拆 Bean 或改用 `TransactionTemplate`）；② `private`/`final` 方法；③ 异常被 `try-catch` 吞掉；④ 受检异常未配 `rollbackFor = Exception.class`；⑤ 没交 Spring 管理；⑥ 方法内开子线程写库脱离 `ThreadLocal` 连接；⑦ 错配传播行为；⑧ 存储引擎不支持事务。

- **第 5 问（`Lv3 资深架构`）**：聊聊大事务的危害、Spring Boot 3 自动装配变化，以及高并发下你会怎么改进事务写法？
  - **自然回答**：把视野拔高到生产稳定性：“Spring Boot 3 的自动装配已彻底从 `spring.factories` 迁到 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`，配合 `@ConditionalOnMissingBean` 实现约定大于配置。而在真实高并发核心链路里，我反而**很少无脑在 Service 顶层挂 `@Transactional`**，因为里面一旦夹带 RPC 或发 MQ 就会把 HikariCP 连接池和 MySQL 行锁霸占数秒拖垮全站——正确做法是用 **`TransactionTemplate` 精确缩小事务边界到几毫秒纯 SQL**，同时天然免疫代理自调用失效；跨服务一致性交给本地消息表/MQ 事务或 Saga。”

> **继续往下读**：代码上线了，半夜告警电话突然响起——**CPU 飙到 100%、接口全部卡死、堆内存突然 OOM！** 下一篇我们直接现场制造死锁、内存泄漏和死循环，拿着 **`jstack`、`jstat`、`jcmd`、`jmap`** 手把手带你破案：[生产排障实战：现场制造并定位 CPU 飙高、死锁与 OOM](/02-backend/java/13-jvm-troubleshooting)！
