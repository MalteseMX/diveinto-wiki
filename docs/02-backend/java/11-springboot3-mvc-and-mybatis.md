---
title: Spring Boot 3 开发实战与 Web MVC 请求全链路（含 MyBatis 核心与缓存陷阱）
description: 彻底打破“还没看懂 @RestController 怎么跑起来，就被扔进三级缓存源码”的断层：从零串起 Starter 自动装配、HTTP 请求 7 步生命线、Filter vs Interceptor vs AOP、分层建模，以及 MyBatis #{} vs ${}、缓存脏读与 N+1 痛点。
---

# Spring Boot 3 开发实战与 Web MVC 请求全链路（含 MyBatis 核心与缓存陷阱）

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先读完 [Java 面向对象与泛型](/02-backend/java/03-oop-exceptions-and-generics) 和 [反射、注解与现代 Java](/02-backend/java/04-reflection-annotations-and-modern-java)；想深挖 IoC 三级缓存与 `@Transactional` 代理源码，读完本篇后再看 [Spring 核心原理与事务失效](/02-backend/java/12-spring-core-and-transactions)
> **核心内容**：
> - 为什么有了 Spring 还要再发明 Spring Boot 3？`@SpringBootApplication` 背后怎样用 `AutoConfiguration.imports` 自动帮你配好 Tomcat 和数据源？
> - 一个 HTTP 请求打到后端，究竟按什么顺序穿过 Tomcat、**`Filter`**、`DispatcherServlet`、**`Interceptor`**、**`AOP`**、参数校验、Controller、Jackson 序列化和全局异常处理器？
> - 为什么生产代码强烈要求“构造器注入”而非到处写字段 `@Autowired`？为什么 `DTO` / `Entity` / `VO` 不能合并成一个类直接丢给前端？
> - MyBatis 里 `#{}` 和 `${}` 差在底层哪一行 JDBC 动作？为什么几乎所有成熟团队都会主动**关闭 MyBatis 二级缓存**？分页插件和 `N+1` 查询怎样在悄无声息间拖垮数据库？

> **说明**：本篇聚焦 Spring Boot 3（基于 Spring Framework 6 与 JDK 17+ 基线）及 MyBatis 的工程架构与源码机制，仓库本地实验目录 [`labs/java/basics/`](https://github.com/MalteseMX/diveinto-wiki/tree/main/labs/java/basics) 不引入 Maven/Spring 外部依赖，因此文中代码均为清晰标注的**典型工程示意代码**，不展示虚构的框架启动日志。

## 0. 没有 Spring Boot 之前，写一个“Hello World”接口有多劝退？

假设你穿越回 2012 年，刚入职一家公司，老板让你写一个最简单的 `GET /api/orders/1001` JSON 接口。在只有原生 Spring MVC（没有 Spring Boot）的年代，你根本写不到业务逻辑，光搭脚手架就得经历“三重折磨”：

1. **XML 配置地狱**：你要手写 `web.xml` 注册 `DispatcherServlet`、手写 `spring-mvc.xml` 配视图解析器和 Jackson 转换器、手写 `applicationContext.xml` 配数据库连接池、事务管理器和 MyBatis 扫描路径——漏一个字母，启动报错几百行。
2. **依赖冲突地狱（JAR Hell）**：引入 Spring 5.3、Jackson 2.13、MyBatis 3.5、HikariCP、Logback 时，每个库都有自己的兼容版本。A 依赖了旧版 `guava`，B 要新版，运行到一半突然抛 `NoSuchMethodError`。
3. **部署地狱**：你得先把代码打成 `.war` 包，再在服务器上单独装一个 Tomcat、调 Tomcat 版本和 JDK 版本，把包丢进 `webapps/` 才能跑。本地开发环境和线上 Tomcat 差一个小版本，就可能莫名其妙崩掉。

**Spring Boot 干的事，用一句大白话总结就是“约定大于配置（Convention over Configuration）”**：既然 95% 的 Web 服务都需要“一个内嵌 Tomcat + JSON 解析器 + 连接池 + 日志框架”，那就别让每个程序员重新抄一遍 XML 了——我直接给你打包成一套**经过官方测试验证的版本组合（Starter）**，启动时自动侦测你的依赖清单并把常用 Bean 配好；你想改哪一项（比如把端口从 `8080` 改成 `9000`），只在 `application.yml` 里写一行覆盖即可。

而 **Spring Boot 3**（2022 年底发布，至今仍是国内与海外 Java 主流基线）还带来三个里程碑变化：
- **底层基线抬升到 JDK 17+ 与 Jakarta EE 9+**：所有历史遗留的 `javax.servlet.*`、`javax.validation.*` 全部迁到了 `jakarta.servlet.*`、`jakarta.validation.*`。
- **自动装配文件格式全面换新**：彻底移除旧版 `META-INF/spring.factories` 的自动装配入口，改用更清晰的 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`。
- **拥抱云原生与 JDK 21+ 虚拟线程**：Spring Boot 3.2+ 只要加一行 `spring.threads.virtual.enabled=true`，内嵌 Tomcat 就能直接用虚拟线程扛高阻塞 I/O 请求（底层原理见 [AQS、线程池与虚拟线程](/02-backend/java/10-aqs-threadpool-and-virtual-threads)）。

## 1. 第一步：Spring Boot 3 是怎么“一键自己配好自己”的？

### 1.1 Maven/Gradle 的 BOM 与 Starter 魔法

新手打开一个 Spring Boot 项目的 `pom.xml`，常常惊讶：“我只引了一个 `spring-boot-starter-web`，怎么 Tomcat、Spring MVC、Jackson、Logback、参数校验全都自动进来了？”

它靠的是两个简单机制叠加：
- **BOM（Bill of Materials，物料清单）**：`spring-boot-starter-parent`（或其导入的 `spring-boot-dependencies`）预先锁死了一整套兼容版本号。你引入子依赖时不用自己填 `<version>`，彻底告别版本打架。
- **Starter（场景启动器）**：`spring-boot-starter-web` 本身几乎不含业务代码，它就是一个“空壳聚合包”，帮你声明了一组强相关的传递依赖（`spring-webmvc`、`spring-boot-starter-tomcat`、`spring-boot-starter-json` 等）。

### 1.2 拆开 `@SpringBootApplication` 这颗“三合一胶囊”

每个 Spring Boot 项目的入口类长这样：

```java
// 示意代码：Spring Boot 3 启动入口
@SpringBootApplication
public class OrderApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrderApplication.class, args);
    }
}
```

`@SpringBootApplication` 本质是把三个核心注解打包成了一个组合注解：

1. **`@SpringBootConfiguration`**：底层就是 `@Configuration`，表明这个启动类本身也是一个配置类，可以声明 `@Bean`。
2. **`@ComponentScan`**：从**启动类所在的包**开始往下递归扫描所有标注了 `@Component`、`@Service`、`@Repository`、`@Controller`、`@RestController` 的类，注册进 IoC 容器。
   - *新手高发坑*：如果把启动类放在 `com.demo.app` 包里，却把某个 `OrderController` 放在平级的 `com.demo.controller` 包里，扫描不到！**启动类必须放在业务根包**。
3. **`@EnableAutoConfiguration`**：这才是“自动装配”的发动机。它内部通过 `@Import(AutoConfigurationImportSelector.class)`，去读取所有依赖 JAR 包里约定好的配置文件：

```text
META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

这个文件里一行写一个自动配置类的全限定名（例如 `DataSourceAutoConfiguration`、`DispatcherServletAutoConfiguration`、`JacksonAutoConfiguration`），Spring Boot 会一口气读出上百个候选配置类。

**等等！如果我只写了纯内存工具服务，压根没引入 MySQL 驱动，它把 `DataSourceAutoConfiguration` 也强行装配起来，岂不是当场报错？**

答案是靠 **条件注解家族（`@Conditional*`）** 做“智能安检”：
- `@ConditionalOnClass(DataSource.class)`：Classpath 里真的有这个类才生效，没引依赖就静默跳过。
- `@ConditionalOnMissingBean(ObjectMapper.class)`：**只有你自己没手动配**，官方默认 Bean 才兜底生效；一旦你自定义了 `@Bean ObjectMapper`，默认配置立刻优雅退让！
- `@ConditionalOnProperty(prefix = "spring.threads.virtual", name = "enabled", havingValue = "true")`：配置文件开关打开才生效。

<DiagramSlot
  id="java-sb-01-autoconfig"
  title="Spring Boot 3 自动装配全流程：从 @SpringBootApplication 到按需生效的默认 Bean"
  type="纵向流水线流程图"
  goal="帮新手一眼看清 Starter 依赖、AutoConfiguration.imports 和 @Conditional 条件安检是如何配合实现“零 XML 启动”的"
>

- **整体布局**：从上到下分为 4 层：启动入口层 → 候选清单扫描层 → 条件安检过滤层 → 容器装配与业务覆盖层。
- **核心元素与标注**：
  - **第 1 层**：`OrderApplication.main()` 上的 `@SpringBootApplication`，展开为三个小标签：`@SpringBootConfiguration`、`@ComponentScan(扫描业务根包)`、`@EnableAutoConfiguration`。
  - **第 2 层**：箭头指向 `AutoConfigurationImportSelector`，从各 Starter JAR 读取 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（右侧小灰框标注「Boot 2 旧路径 `spring.factories` 已弃用用于自动装配」），列出候选类：`TomcatAutoConfig`、`JacksonAutoConfig`、`DataSourceAutoConfig`、`RedisAutoConfig`。
  - **第 3 层（条件安检闸门）**：每个候选类经过 `@ConditionalOnClass`、`@ConditionalOnMissingBean`、`@ConditionalOnProperty` 筛选；`RedisAutoConfig` 因未引入 Redis 依赖亮红叉「跳过」，`DataSourceAutoConfig` 若已有自定义 `DataSource` 亮黄灯「让位给用户 Bean」。
  - **第 4 层**：通过安检的配置类结合 `application.yml`（`@ConfigurationProperties`）创建默认 Bean 注入 IoC 容器，同时启动内嵌 Tomcat 监听端口。
- **关键流向与高亮**：主干用绿色箭头表示“通过安检并装配”，被过滤的配置类用虚线灰箭头引出，让读者瞬间破除“自动装配是魔法”的神秘感。

</DiagramSlot>

## 2. 一个 HTTP 请求进入 Spring Boot 3 / Spring MVC 的完整 7 步生命线

假设前端向你的服务发来一条请求：`POST /api/orders`（请求体是一段 JSON，请求头里带着 `Authorization: Bearer ...`）。从网卡收到字节到前端拿到 JSON 响应，它在 Java 进程里到底依次经过了谁？

**请把下面这张全链路地图刻进脑海——面试问“Spring MVC 请求流程”和“Filter / Interceptor / AOP 区别”，本质上考的全是这一张图！**

<DiagramSlot
  id="java-sb-02-mvc-lifecycle"
  title="一个 HTTP 请求穿过 Spring Boot 3 / Spring MVC 的完整 7 步生命线"
  type="请求时序流程图"
  goal="让读者按真实时间顺序彻底看懂 Tomcat、Filter、DispatcherServlet、HandlerMapping、Interceptor、Controller 与全局异常处理的分工"
>

- **整体布局**：从左到右画出一条主请求管道（蓝色箭头前进）和底部一条响应/异常回流管道（绿色正常返回、红色异常拦截）。
- **核心元素与标注（编号 ① → ⑦）**：
  - **① 内嵌 Tomcat（Servlet 容器）**：监听 8080 端口，解析 HTTP 报文为 `HttpServletRequest` / `HttpServletResponse`，分配平台线程池线程（或 Boot 3.2+ 虚拟线程）。
  - **② `Filter` 过滤器链**（Servlet 规范层）：`TraceIdFilter` → `CorsFilter` → `SpringSecurityFilterChain`，在进入 Spring 前执行 `doFilter()`。
  - **③ `DispatcherServlet`（前端控制器）**：Spring MVC 的总调度台，所有业务请求汇总到这里。
  - **④ `HandlerMapping`**：根据 URL + HTTP Method（如 `POST /api/orders`）查表找到目标 Controller 方法与拦截器列表，打包成 `HandlerExecutionChain`。
  - **⑤ `Interceptor` 拦截器链（`preHandle`）**：进入方法前执行登录态解析、接口耗时打点、灰度标记等；返回 `false` 直接短路返回。
  - **⑥ `HandlerAdapter` 执行目标方法**：`HttpMessageConverter`（Jackson）反序列化 JSON 为 DTO → `@Valid` 参数校验 → **经过 AOP 代理层（切面/事务）** → 执行 `OrderController.createOrder()` → 返回结果再由 Jackson 序列化为 JSON。
  - **⑦ `Interceptor.postHandle` / `@RestControllerAdvice` 全局异常兜底 → `afterCompletion` → `Filter` 后置收尾 → 返回 HTTP 响应**。
- **关键流向与高亮**：用一条红色虚线从 ⑤/⑥ 抛出的异常指向 `@RestControllerAdvice`，同时在 ② `Filter` 处额外画一个红色感叹号标注「`Filter` 里抛的异常走不到 `@RestControllerAdvice`！」。

</DiagramSlot>

我们逐站拆开最容易写错的 3 个关键站点：

1. **参数反序列化与校验（站 ⑥）**：前端传来的 JSON 字节流，先由 `MappingJackson2HttpMessageConverter` 映射成 Java DTO 对象；如果参数前加了 `@Valid`（Jakarta Bean Validation），Hibernate Validator 会检查 `@NotBlank`、`@Min(1)`、`@Size(max = 50)` 等规则。校验失败会抛 `MethodArgumentNotValidException`，直接交给全局异常处理器返回友好的 `400 Bad Request` 参数错误列表，**业务代码里再也不用写十层 `if (req.getName() == null)`！**
2. **统一返回体与全局异常兜底（站 ⑦）**：正常生产接口绝不会把 Java 的 `NullPointerException` 堆栈原样吐给前端（既丑又泄露表结构安全信息）。通过 `@RestControllerAdvice` + `@ExceptionHandler`，把自定义业务异常（如 `BizException(ErrorCode.STOCK_NOT_ENOUGH)`）、参数校验异常和兜底未知异常统一翻译成标准 JSON 结构（例如包含 `code`、`message`、`traceId`、`data`）。
3. **一个真实工程细节**：`@RestControllerAdvice` 本质上是 Spring MVC 内部的 `ExceptionHandlerExceptionResolver`，它**只能接住进入 `DispatcherServlet` 之后的异常**。如果你的自定义 `Filter` 里（例如鉴权过滤器）直接 `throw new BizException(...)`，`@RestControllerAdvice` 根本接不到，客户端会收到 Tomcat 默认的难看 `500` 页面——在 `Filter` 里必须直接往 `response` 写入 JSON 错误体，或显式转发给 Spring MVC 的 `HandlerExceptionResolver`（全局异常分发解析器）。

### 2.1 高频必辨：`Filter` vs `Interceptor` vs `AOP` 到底怎么选？

很多新手学了这三个“都能拦截请求做点事”的东西，写代码全凭心情。其实按**所处层次和能看到的信息粒度**一对比，边界清清楚楚：

<DiagramSlot
  id="java-sb-03-filter-interceptor-aop"
  title="Filter、Interceptor 与 AOP 三层洋葱包裹关系对比"
  type="同心圆分层包含图"
  goal="一口气理清三者的执行嵌套顺序、所属规范以及“各自能拿到什么上下文信息”"
>

- **整体布局**：画三个从外到内嵌套的矩形/圆角框（类似洋葱模型），最中心是 `Controller / Service 业务方法`。
- **核心元素与标注**：
  - **最外层（`Filter`，Servlet 规范层）**：执行于 Tomcat 刚解析出 HTTP 报文时，能拿到原始 `ServletRequest` / `ServletResponse` 字节流；但**不知道**请求会进哪个 Java 类和方法；适用：CORS 跨域、全链路 `TraceId` 注入、请求/响应体包装与日志脱敏、编码字符集、底层安全框架（Spring Security 核心就是一组 Filter 链）。
  - **中间层（`HandlerInterceptor`，Spring MVC 层）**：执行于 `DispatcherServlet` 找到 `HandlerMethod` 之后；能拿到 HTTP 请求对象、目标 Controller 方法签名与注解（如自定义 `@RequireLogin`），**但拿不到**已经反序列化完成的业务参数值（如 `CreateOrderRequest` 对象本身）和返回值；适用：登录态校验、接口权限、接口级耗时统计、多租户上下文解析（注意 `afterCompletion` 必须清理 `ThreadLocal`！）。
  - **最内层（`AOP @Aspect`，Spring IoC 代理层）**：能拦截**任意 Spring Bean 的方法**（不限于 Web 请求，定时任务、MQ 消费也有效！）；通过 `ProceedingJoinPoint` 可以拿到**反序列化后的真实 Java 参数对象、方法返回值、抛出的异常**；适用：`@Transactional` 事务、分布式锁、操作审计日志、接口限流、防重提交切面。
- **关键流向与高亮**：画一条箭头从左往右穿过外→中→内再从内→中→外返回，依次标注执行顺序：`Filter(前) → Interceptor.preHandle → AOP(@Before/@Around前) → 目标方法 → AOP(@After/返回) → Interceptor.postHandle → Interceptor.afterCompletion → Filter(后)`。

</DiagramSlot>

用表格再速查一遍选型边界：

| 对比维度 | `Filter`（过滤器） | `Interceptor`（拦截器） | `AOP`（切面） |
| --- | --- | --- | --- |
| **所属规范** | Jakarta Servlet 规范（Tomcat 管） | Spring MVC 框架 | Spring IoC / AspectJ 代理 |
| **能否注入 Spring Bean** | 把 Filter 类声明为 `@Component` 或通过 `FilterRegistrationBean` 托管实例即可（注意若手动 `new` 且未交由 Spring 管理，`@Autowired` 会失效） | 可以（原生 Spring 组件） | 可以（原生 Spring 组件） |
| **能否覆盖非 Web 场景** | 不能（仅限 HTTP） | 不能（仅限 MVC 请求） | **能**（Service/Job/MQ 消费者均可） |
| **拿到方法参数值/返回值** | 不能（只有原始字符/字节流） | 只能拿到方法元信息，拿不到实参 | **能**（`joinPoint.getArgs()` 与返回值） |
| **拦截器内抛异常** | `@RestControllerAdvice` **接不到** | `@RestControllerAdvice` **能接到** | `@RestControllerAdvice` **能接到**（若由 Web 调用） |
| **典型生产用法** | `TraceId`、CORS、Spring Security | 登录态解析、租户上下文、耗时 | 事务、审计日志、幂等、缓存、限流 |

## 3. 分层架构、Bean 作用域与依赖注入的工程铁律

### 3.1 为什么大家总强调 `DTO`、`Entity`、`VO` 必须分家？

刚写项目的新手最喜欢建一个 `User` 类通吃全程：数据库映射用它，接前端注册 JSON 用它，查用户信息返回给前端还是用它。上线两周就会连环爆雷：
- **批量赋值越权（Mass Assignment 漏洞）**：`User` 表里有个 `boolean isAdmin` 字段。如果你直接把前端 JSON 反序列化进 `User` Entity 再 `insert`，黑客在注册请求体里多塞一行 `"isAdmin": true`，直接提权成管理员！
- **敏感字段泄露**：返回 `User` Entity 给前端时忘了加忽略注解，`passwordHash`、`salt`、`phone` 全顺着 JSON 发到了浏览器控制台。
- **表结构与接口强耦合**：后端数据库想把 `full_name` 拆成 `first_name` + `last_name`，前端 App 还没发版，接口字段直接崩掉。

<DiagramSlot
  id="java-sb-04-layered-dto"
  title="标准后端三层架构与 DTO / Entity / VO 数据边界隔离"
  type="架构分层与对象转换图"
  goal="帮新手看懂每层只干什么事、对象为什么要分 DTO/Entity/VO，彻底杜绝字段泄露与越权漏洞"
>

- **整体布局**：从左到右分为客户端 → `Controller`（接入层） → `Service`（业务编排层） → `Mapper/Repository`（数据访问层） → 数据库，下方标出跨层流转的三种对象类型。
- **核心元素与标注**：
  - 客户端到 `Controller`：携带 **`Request DTO`**（只包含前端允许传入的字段 + `@Valid` 校验注解；禁止出现 `isAdmin`、`balance` 等内部字段）。
  - `Controller` 到 `Service`：传 DTO 或命令对象（Cmd），**`Controller` 保持极薄**（只做参数校验、调用 Service、包装响应，不写事务和复杂业务 `if/else`）。
  - `Service` 到 `Mapper`：组装成 **`Entity` / `PO`**（与数据库表结构一一对应，如 `OrderEntity`），在 Service 层控制 `@Transactional` 事务边界。
  - 返回路径：`Entity` 在 Service/Controller 边界转换为 **`VO` / `Response DTO`**（按页面展示裁剪、脱敏手机号 `138****1234`、拼接枚举中文名）再序列化 JSON 给前端。
- **关键流向与高亮**：在 `Request DTO → Entity` 之间标绿盾牌「白名单字段映射（MapStruct/手写），阻断批量赋值越权」，在 `Entity → VO` 之间标绿盾牌「脱敏裁剪，阻断 `passwordHash` 泄露」。

</DiagramSlot>

### 3.2 为什么 Spring 官方强烈推荐“构造器注入”而非字段 `@Autowired`？

老教程喜欢在字段头上随手贴 `@Autowired`，现代 Spring 团队（以及 IDEA 黄色波浪线警告）几乎一律要求改用**构造器注入**：

```java
// 示意代码：现代 Spring Boot 3 推荐写法
@Service
public class OrderService {

    private final OrderMapper orderMapper;
    private final InventoryClient inventoryClient;

    // 只有一个构造器时，Spring 4.3+ 自动注入，甚至不用写 @Autowired！
    public OrderService(OrderMapper orderMapper, InventoryClient inventoryClient) {
        this.orderMapper = orderMapper;
        this.inventoryClient = inventoryClient;
    }
}
```

构造器注入完胜字段注入的四条硬理由：
1. **依赖可声明为 `final`（不可变 + 必选契约）**：对象一旦创建完成，依赖就不可能被意外改成 `null` 或替换，天然杜绝运行期 `NullPointerException`。
2. **脱离 Spring 容器也能轻松写单元测试**：直接 `new OrderService(mockMapper, mockClient)` 即可毫秒级跑单测，不用苦等 Spring 上下文启动几秒钟，也不用动用反射硬塞私有字段。
3. **尽早暴露循环依赖（架构坏味道）**：字段注入会靠三级缓存偷偷掩盖 `A ⇄ B` 循环依赖（见 [Spring 核心原理与事务失效](/02-backend/java/12-spring-core-and-transactions)），代码腐化到后期极难拆解；而构造器注入在启动阶段就会立刻报错逼你重构边界。
4. **防止“上帝类”无节制膨胀**：一个类的构造参数堆到 8 个以上时，代码审查的人一眼就能喊停：“你这 Service 职责太杂了，该拆分了！”

### 3.3 默认 `singleton` 单例作用域的并发隐形雷区

Spring Bean 默认是 **单例（`singleton`）**——整个 JVM 进程里只有一个 `OrderService` 实例，Tomcat 的几百个请求线程会**同时**调用它的同一个方法！
- 因此 **Controller / Service / Mapper 必须保持无状态**！千万别把“当前登录用户 ID”、“当前正在计算的订单金额”存成 Service 的成员变量（`private Long currentUserId;`），否则 A 用户的请求和 B 用户的请求会互相覆写，造成**数据串号**（比报错可怕一百倍的严重安全事故！）。
- 请求级上下文如果需要跨方法透传，要么老老实实通过方法参数传，要么放进带 `try-finally { remove(); }` 清理的 `ThreadLocal`（或 Spring Security Context）；顺带记住其他常见作用域：`prototype`（每次获取 `new` 一个新对象）、`request`（每个 HTTP 请求一个）、`session`（每个会话一个，现代无状态 JWT 架构极少用）。

## 4. MyBatis / MyBatis-Plus 必考核心：防注入、缓存脏读与 N+1 灾难

后端服务写完接口，下一步就是把数据读写到 MySQL。相比全自动黑盒 ORM（Hibernate/JPA），国内互联网大厂更偏好 **MyBatis**（或在其上提供单表 CRUD 增强的 **MyBatis-Plus**），因为复杂 SQL 必须可控、可调优、能直接看执行计划。

### 4.1 面试第一铁律：`#{}` vs `${}` 到底差在哪？

假设你要写一个按用户名查用户的 SQL：

```xml
<!-- 安全写法：#{} 预编译占位符 -->
<select id="findByUsername" resultType="UserEntity">
    SELECT id, username, status FROM t_user WHERE username = #{username}
</select>

<!-- 高危写法：${} 纯字符串拼接（严禁用于用户输入！） -->
<select id="findByUsernameUnsafe" resultType="UserEntity">
    SELECT id, username, status FROM t_user WHERE username = '${username}'
</select>
```

它们发给 MySQL 的真实底层指令完全不同：
- **`#{username}`**：MyBatis 把 SQL 改写成 `SELECT ... WHERE username = ?`，走 JDBC 的 **`PreparedStatement`**。数据库提前把 SQL 语法树编译锁死，然后再单独把参数值 `"admin' OR '1'='1"` 当成**纯文本值**填进 `?` 号槽位——它永远只是个奇怪的用户名，不可能变成 `OR` 逻辑条件！顺带还能复用 MySQL 预编译语句结构。
- **`${username}`**：MyBatis **直接做字符串替换**，发给数据库的 SQL 变成了 `WHERE username = 'admin' OR '1'='1'`！`OR '1'='1'` 恒为真，黑客一秒拖库，若 JDBC 连接串还打开了多语句执行开关（`allowMultiQueries=true`），甚至能直接拼接分号删表。
- **那 `${}` 还有存在的必要吗？** 有的——SQL 语法中，**表名、列名、排序方向（`ASC`/`DESC`）** 不能用 `?` 占位符。例如动态排序 `ORDER BY ${sortColumn} ${sortDir}`，此时**必须在 Java 代码里用严格白名单 `Set.of("created_at", "price")` 校验**，绝不能直接把前端字符串丢给 `${}`！

### 4.2 动态 SQL 的常见小坑

MyBatis 的 `<where>`、`<if>`、`<choose>`、`<foreach>` 极其好用（`<where>` 会智能去掉多余的前置 `AND`/`OR`）。**生产最常爆的一个坑是 `<foreach>` 空集合**：

```xml
<select id="findByIds" resultType="OrderEntity">
    SELECT * FROM t_order WHERE id IN
    <foreach collection="ids" item="id" open="(" separator="," close=")">
        #{id}
    </foreach>
</select>
```

如果调用方传进来的 `ids` 是空列表 `List.of()`，拼接出来的 SQL 是 `SELECT * FROM t_order WHERE id IN`——当场语法报错 `SQLSyntaxErrorException`！**防坑铁律**：在 Service 层遇到空集合直接提前 `return List.of()`，根本不要打一次无效的数据库网络往返。

### 4.3 一级缓存与二级缓存：为什么生产几乎一律关闭二级缓存？

MyBatis 内置了两层查询缓存，听起来很美好，实际放到微服务生产环境全是坑：

<DiagramSlot
  id="java-sb-05-mybatis-cache"
  title="MyBatis 一级缓存（SqlSession）vs 二级缓存（Namespace）与跨节点脏读事故"
  type="架构拓扑与时序故障图"
  goal="直观说明一二级缓存的作用范围，以及为什么在多表关联和分布式集群下开启二级缓存会导致灾难性脏读"
>

- **整体布局**：上方画出两台并行的微服务实例（节点 A 与节点 B）共享同一个 MySQL；每个节点内画两个 `SqlSession` 框代表一级缓存，外围画一个大虚线框标注 `OrderMapper Namespace` 代表二级缓存。
- **核心元素与标注**：
  - **一级缓存（默认开启，不可单独“彻底不用”但受事务约束）**：作用域是同一个 `SqlSession`。若方法**没加 `@Transactional`**，Spring 的 `SqlSessionTemplate` 每执行完一条 SQL 就会立刻关闭/回收 `SqlSession`，因此一级缓存默认等同于单次查询即毁；若在同一个 `@Transactional` 内连查两次相同 SQL，第二次直接命中 `SqlSession` 内存（期间若有本会话写操作会清空一级缓存）。
  - **二级缓存（默认未对单个 Mapper 生效，需显式 `<cache/>` 开启）**：作用域是同一个 `Mapper` 的 `namespace`（跨 `SqlSession` 共享）。
- **关键流向与高亮（标红展示两大脏读事故）**：
  - **事故 1（多表关联脏读）**：`OrderMapper` 的二级缓存存了 `ORDER JOIN USER` 的查询结果；此时 `UserMapper` 更新了用户名并清空了 `UserMapper` 自己的缓存，但 `OrderMapper` 的缓存毫不知情，继续吐出旧用户名！
  - **事故 2（多实例集群脏读）**：节点 A 查完订单把旧值放进**本机 JVM 内存的二级缓存**；请求打到节点 B 把订单改成了“已取消”并提交 MySQL；下一次请求落回节点 A，仍然读到“待支付”的脏数据！
  - 底部结论绿框：「**生产铁律**：关闭 MyBatis 二级缓存！需要缓存时显式交由集中的 **Redis + 清晰失效策略** 管理。」

</DiagramSlot>

*(小注：在 Spring 中整合 MyBatis 时，底层实际通过 **`SqlSessionTemplate`**（Spring 托管的线程安全代理模板，按当前是否处于 `@Transactional` 事务自动决定复不复用或关闭 `SqlSession`）操作会话；因此无事务时一级缓存随单条 SQL 结束立即失效，而有事务时同一会话重复查同条 SQL 会命中一级缓存。如果遇到长事务担心同事务内读到旧缓存，可在配置里设为 `mybatis.configuration.local-cache-scope=STATEMENT`（每条 SQL 执行完立即清空一级缓存）彻底隔离。至于跨表、跨 Pod 极易引发脏读的**二级缓存**，生产一律禁用！)*

### 4.4 分页插件原理与 `N+1` 关联查询雪崩

1. **物理分页 vs 逻辑分页**：千万不要把数据库 100 万行全 `SELECT *` 拉到 Java 内存里再 `subList`（逻辑分页，直接 OOM 打爆堆！）。物理分页插件（如 **PageHelper**、MyBatis-Plus `PaginationInnerInterceptor`）的做法是利用 MyBatis 的 **Interceptor 插件机制**（拦截 `Executor` / `StatementHandler`）：
   - 先自动把原 SQL 改写执行一条 `SELECT COUNT(*) ...` 查总数；
   - 再给原 SQL 自动拼上 `LIMIT offset, pageSize`（MySQL 语法）。
   - *PageHelper 著名 `ThreadLocal` 污染坑*：`PageHelper.startPage(pageNum, pageSize)` 会把分页参数放进当前线程的 `ThreadLocal`，**只消费紧随其后的第一条查询 SQL**！如果你在 `startPage` 和查询之间插了一句 `if (...) return;` 提前返回，或者中间插了另一条查字典表的 SQL——分页参数就会被错消费，甚至污染 Tomcat 线程池复用该线程的下一个倒霉用户！**MyBatis-Plus 直接把 `Page<T>` 作为显式方法参数传递，彻底消除了这个 `ThreadLocal` 隐患。**
   - *深分页提醒*：当 `offset` 达到 100 万（`LIMIT 1000000, 20`），MySQL 依然要扫前 100 万行再丢掉，详见 [MySQL B+ 树与索引](/03-databases-relational/mysql/04-bplus-tree-and-index)，生产大表必须改用**游标分页**（`WHERE id > lastMaxId ORDER BY id LIMIT 20`）。

2. **`N+1` 关联查询灾难**：假设你要查最新 100 条订单，并带上每条订单里的商品明细。如果图省事在 MyBatis XML 的 `<collection select="findItemsByOrderId"/>` 里开启嵌套子查询，就会出现恐怖的一幕：

<DiagramSlot
  id="java-sb-06-n-plus-one"
  title="MyBatis N+1 查询雪崩 vs 批量 IN 查询 + 内存 Map 组装"
  type="左右对比图"
  goal="直观看到 100 条订单如何变成 101 次数据库网络往返（RTT），以及如何用 2 次查询将耗时骤降几十倍"
>

- **整体布局**：左右双栏对比。
- **左栏（红色警示：N+1 雪崩）**：顶部画 `1 次` SQL：`SELECT * FROM t_order LIMIT 100`（拿到 100 个订单 ID）；下方画出 100 条密集小箭头打向 MySQL：`SELECT * FROM t_order_item WHERE order_id = 1`、`= 2`、……、`= 100`。旁标「总计 **1 + 100 = 101 次数据库往返**！每次 RTT 就算 1ms，光网络来回就卡 100ms+，高并发直接打满连接池！」。
- **右栏（绿色推荐：批量聚合）**：① 第 1 次 SQL 查出 100 条订单，提取 `List<Long> orderIds`；② 第 2 次 SQL 一次查完：`SELECT * FROM t_order_item WHERE order_id IN (1, 2, ..., 100)`；③ 在 Java 内存用 `Collectors.groupingBy(OrderItem::getOrderId)` 生成 `Map<Long, List<OrderItem>>`，`O(n)` 组装返回。旁标「总计仅 **2 次往返**，数据库 QPS 压力骤降 **50 倍**！」。
- **关键流向与高亮**：右下角小贴士「`IN (...)` 集合超过 500~1000 个时记得分批查询，避免单条 SQL 过大或影响优化器索引选择」。

</DiagramSlot>

## 5. 生产环境高频踩坑与排障清单

| 线上事故现象 | 典型根因 | 排查与防坑铁律 |
| --- | --- | --- |
| 接口偶尔串号（A 看到 B 的数据） | `Controller` / `Service` 里写了可变成员变量；或 `ThreadLocal` 未在 `finally` / `afterCompletion` 清理 | 业务 Bean 严禁存请求级可变状态；一切 `ThreadLocal` 必须配 `try { ... } finally { tl.remove(); }` |
| `Filter` 鉴权失败却返回 Tomcat 丑陋 500 页 | `Filter` 在 `DispatcherServlet` 之外，`@RestControllerAdvice` 拦截不到异常 | 在 `Filter` 内捕获后直接写 JSON 响应，或转发 `HandlerExceptionResolver` |
| 某接口突然分页错乱、只返回 1 条 | `PageHelper.startPage()` 与目标 SQL 之间插了其他查询或早退抛异常 | 紧贴目标 SQL 调用（或切到 MyBatis-Plus 显式 `Page` 参数），并在拦截器兜底清理 |
| 升级 Spring Boot 3 编译报 `javax.servlet` 不存在 | Boot 3 迁至 Jakarta EE 9+ 命名空间 | 统一替换为 `jakarta.servlet.*` / `jakarta.validation.*` / `jakarta.annotation.*`，并确认第三方 Starter 已适配 Boot 3 |
| 偶现极慢查询甚至 `SQLSyntaxErrorException` | `<foreach>` 未判空、`${}` 拼接导致 SQL 注入或语义异常 | `ids` 为空提前短路返回；禁用 `${}` 接用户输入；复杂排序字段走白名单校验 |
| 列表接口本地正常、线上 QPS 一高就连接池耗尽 | 隐蔽的 `N+1` 子查询（列表每页从 10 条调大到 200 条直接打爆 DB） | 开启 SQL 日志统计单请求 SQL 次数，超过 5~10 条立刻在 CI / Code Review 拦截 |

## 6. 选型权衡（Trade-off）与生产实战视角

1. **Web 运行模型：Spring MVC（平台线程）vs Spring MVC + 虚拟线程 vs WebFlux（响应式）**
   - 过去想用少数线程扛数万慢 I/O 并发（比如代理大量下游 HTTP 调用），不得不咬牙写极其晦涩、排障堆栈像天书一样的 **WebFlux（Reactor）**；
   - **Spring Boot 3.2+ 搭配 JDK 21~25 虚拟线程**后，绝大多数常规业务只要继续写直觉清晰的同步 **Spring MVC** 并打开 `spring.threads.virtual.enabled=true`，就能拿到接近异步非阻塞的 I/O 并发吞吐！当然别忘了规避老版本 JDK 中 `synchronized` 长时间持锁做 I/O 导致的载体线程钉住问题（JDK 24/25 已大幅改进，详见 [AQS、线程池与虚拟线程](/02-backend/java/10-aqs-threadpool-and-virtual-threads)）。WebFlux 现在更聚焦于真正的背压流式网关（如 Spring Cloud Gateway）。
2. **持久层框架选型：MyBatis vs MyBatis-Plus vs Spring Data JPA vs jOOQ**
   - **MyBatis**：SQL 掌控力满分、适合国内复杂报表/连表/DBA 联合调优，代价是手写基础 CRUD 略啰嗦；
   - **MyBatis-Plus**：在 MyBatis 之上无侵入补齐单表 CRUD、分页与条件构造器，是目前中小到大型 Java 业务团队最平衡的主力；代价是新人滥用 `LambdaQueryWrapper` 拼超复杂查询时反而不如手写 XML 直观；
   - **JPA / Hibernate**：领域模型驱动开发效率高，跨数据库移植方便，但对 SQL 控制较弱，不熟懒加载机制的新手极易写出隐藏的 `N+1`；
   - **jOOQ**：用 Java 类型安全 DSL 写 SQL，编译期就能查出列名拼错，海外现代团队很喜欢。
3. **为什么学完这篇再读 [Spring 核心原理与事务失效](/02-backend/java/12-spring-core-and-transactions) 会豁然开朗？**
   - 你已经看到了请求怎么走到 Controller、方法怎么被代理包裹，以及 MyBatis 怎么依赖 `@Transactional` 复用同一个 `SqlSession`（一级缓存）。下一步深入 IoC 三级缓存与 JDK/CGLIB 动态代理源码，所有拼图就彻底扣合了！

## 7. 常见追问

**第 1 问（校招入门）：能简单说说 Spring Boot 3 自动装配是怎么工作的吗？它和 Spring Boot 2 有什么区别？**
> 切入思路：“先讲痛点（告别 XML 和依赖版本打架），再串 `@SpringBootApplication` 三合一注解。” Spring Boot 3 里 `@EnableAutoConfiguration` 通过 `AutoConfigurationImportSelector` 读取所有 Starter JAR 的 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（Boot 2 以前用的是 `spring.factories`），拿到候选配置类列表后，再通过 `@ConditionalOnClass`、`@ConditionalOnMissingBean` 等条件注解做“安检”，只把当前依赖满足、且用户没有自定义覆盖的配置类装配进容器。同时 Boot 3 基线升到了 JDK 17+ 和 `jakarta.*` 命名空间。

**第 2 问（校招进阶）：从前端发一个 HTTP JSON 请求到 Spring MVC，会依次经过哪些核心组件？**
> 切入思路：“顺着请求生命线 7 步讲，别跳。” 报文先到内嵌 Tomcat 封装成 `HttpServletRequest` → 经过 Servlet 层的 `Filter` 链 → 进入前端控制器 `DispatcherServlet` → 由 `HandlerMapping` 匹配到目标 `HandlerExecutionChain`（Controller 方法 + 拦截器列表）→ 依次执行 `Interceptor.preHandle` → 交给 `HandlerAdapter`，用 Jackson `HttpMessageConverter` 反序列化 JSON 并触发 `@Valid` 参数校验 → 执行目标方法（期间会穿过 Spring AOP 代理层如 `@Transactional`）→ 返回值再经 Jackson 序列化输出 → `postHandle` / `afterCompletion` → 回到 `Filter` 后置处理；如果 MVC 链路内抛异常，则会被 `@RestControllerAdvice` 捕获并返回统一错误结构。

**第 3 问（社招 1~2 年）：`Filter`、`Interceptor`、`AOP` 都能做接口拦截，你们项目里是怎么划分职责的？**
> 切入思路：“按层次 + 能否拿到业务参数 + 异常处理边界三点切开。” 我们把跨协议/最外层的关注点放 `Filter`（比如全链路 `TraceId`、CORS、Spring Security 认证过滤链），它最早介入但看不到 Spring 方法信息且抛出的异常走不到 `@RestControllerAdvice`；HTTP 语义级通用校验放 `Interceptor`（如登录态解析、租户 ID 注入和 `afterCompletion` 清理 `ThreadLocal`）；需要拿到反序列化后的真实 Java 参数对象、返回值，或者需要同时覆盖 Service / 定时任务 / MQ 消费的场景，一律用 `AOP`（例如操作审计日志、分布式锁、幂等防重和声明式事务）。

**第 4 问（社招 2~3 年）：MyBatis 里 `#{}` 和 `${}` 有什么区别？二级缓存为什么生产里一般要关掉？**
> 切入思路：“从 JDBC 预编译原理切入，再讲二级缓存的两大硬伤。” `#{}` 对应 JDBC `PreparedStatement` 的 `?` 占位符，参数与 SQL 语法分离，天然防 SQL 注入；`${}` 是纯字符串直拼，存在严重注入风险，只能在表名/排序列这类不支持占位符的地方配合严格白名单校验使用。至于二级缓存，它是 `Mapper namespace` 级别且默认存放在本机 JVM 内存里的：一方面多表关联查询时，另一个 Mapper 改表无法让当前 Mapper 缓存失效，必然脏读；另一方面多实例微服务部署时，节点 A 和 B 的本地缓存互不相通，改完数据另一台节点还在吐旧值。所以生产通常关闭 MyBatis 二级缓存，真要缓存就上集中式 Redis 并设计清晰的失效/更新机制。

**第 5 问（架构进阶）：如果一个分页列表接口线上压测发现 RT 偏高、DB QPS 暴涨，你会从 MVC 和 MyBatis 哪几个维度排查治理？**
> 切入思路：“展示全链路观测 + 典型根因定位 + 演进方案。” 我会先看链路追踪（Trace）里 DB 耗时占比和单次请求执行的 SQL 数量：第一，是不是隐藏了 MyBatis `<collection>` 引起的 **`N+1` 关联子查询**，如果是就改成主表分页 + `IN` 批量查询 + 内存 `Map` 组装；第二，是不是深分页 `LIMIT offset, size` 扫了海量废行，大表翻页改用基于索引的游标分页；第三，检查有没有无意的逻辑分页把大量行拉进 JVM，或者 `PageHelper.startPage` `ThreadLocal` 错位导致的慢查；第四，如果请求本身包含大量下游 HTTP 阻塞调用，且跑在 Boot 3.2+ / JDK 21~25 上，还可以评估开启虚拟线程（配合排查连接池上限，避免几千个虚拟线程瞬间冲垮 DB 连接池——记得必须控制 DB 并发信号量！）。
