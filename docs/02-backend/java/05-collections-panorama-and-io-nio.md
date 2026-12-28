---
title: Java 集合家族全景补全与 BIO → NIO / Netty 核心脉络
description: 补齐 HashMap 之外的常用集合版图（LinkedList 缓存局部性惨败实测、TreeMap、PriorityQueue、ArrayDeque、BlockingQueue、fail-fast 彩蛋），并从 BIO 缓冲提速 76.8 倍一路推演到 NIO ByteBuffer 状态机与 Netty 主从 Reactor / 粘包拆包。
---

# Java 集合家族全景补全与 BIO → NIO / Netty 核心脉络

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读完 [Java 零基础基石](/02-backend/java/01-basics-types-and-pass-by-value) 与 [面向对象与泛型](/02-backend/java/03-oop-exceptions-and-generics)；想逐行解剖 `HashMap` / `ConcurrentHashMap` 源码，请搭配 [Java 集合源码解剖](/02-backend/java/06-collections-and-hashmap) 食用；想深挖操作系统多路复用，可联读 [BIO 到 epoll](/01-cs-fundamentals/08-io-models-and-epoll)
> **核心内容**：
> - 除了天天见的 `ArrayList` 和 `HashMap`，生产里什么时候必须掏出 `TreeMap`、`PriorityQueue`、`ArrayDeque`、`CopyOnWriteArrayList` 和 **`BlockingQueue` 五大金刚**？
> - 为什么课本吹上天的 `LinkedList` 在真实硬件上几乎全面输给 `ArrayList`（实测 2 万次随机 `get` 慢 **246 倍**）？
> - 亲眼触发 **`fail-fast` `ConcurrentModificationException`**，并揭秘为什么“删除 3 元素列表里倒数第 2 个元素”居然不会报错！
> - **Java I/O 完整进化史**：为什么 `BufferedInputStream` 能把 1 MB 读取提速 **76.8 倍**（`4007 ms` → `52 ms`）？NIO 的 `ByteBuffer` 三个指针怎么转？为什么一线大厂的 RocketMQ、Dubbo、gRPC 网关底层清一色都在用 **Netty** 而不是原生 JDK NIO？

## 0. 写完业务代码，为什么还得懂“非主力集合”和网络 I/O？

下一篇 [集合源码解剖](/02-backend/java/06-collections-and-hashmap) 将带大家打透日常 80% 场景里的动态数组与哈希表。但只要你开始写稍微复杂点的生产系统，很快就会撞上两堵墙：
1. **剩下 20% 的数据结构刚需**：要做排行榜/定时任务 Top-K（`PriorityQueue`）、要按时间区间查配置（`TreeMap`）、要写撤销栈/BFS 队列（`ArrayDeque`）、要在线程池里缓冲任务（`BlockingQueue`）、要在遍历时删元素不崩掉（`Iterator` `fail-fast`）。
2. **数据一离开内存就变慢一万倍**：程序总要读磁盘文件、发 HTTP、接十万个长连接 TCP。如果一直傻傻地一个字节一个字节发系统调用、或者每来一个连接就开一个沉重线程阻塞等字节，服务器瞬间就会被上下文切换拖死。

这一篇一次性帮你补齐 **集合全景拼图 + BIO → NIO → Netty 完整工程脉络**！

## 1. 常用集合家族补全：每件武器只在对的战场封神

### 1.1 `ArrayList` vs `LinkedList`：CPU 缓存局部性带来的“降维打击”

很多教材教新手：“查询多用 `ArrayList`，增删多用 `LinkedList`。” **放到真实工业场景里，这句话 95% 时候都在误导你！**

原因有三层：
1. **随机定位惨败**：`LinkedList` 是双向链表，哪怕调用 `list.get(50000)` 也要从头/尾指针一个一个节点往后跳几万步（`O(n)`），而 `ArrayList` 直接靠连续数组下标公式算出内存偏移，**1 步直达（`O(1)`）**！
2. **内存膨胀 + GC 负担**：`LinkedList` 每多存 1 个 `Integer`，都要额外 `new` 一个 `Node` 对象（多付对象头 + `item` + `prev` + `next` 指针开销，内存体积膨胀数倍）。
3. **CPU 缓存行局部性（Cache Locality）惨败**：现代 CPU 读内存不是 1 个字节 1 个字节读的，而是一口气预取 **64 字节缓存行**。`ArrayList` 底层是连续数组，扫过一个元素时后面好几个元素已经免费躺进高速 L1 Cache；而 `LinkedList` 的节点东一个西一个散落在堆里，每次 `cur = cur.next` 都可能踩空缓存去主内存苦等（**Pointer Chasing 指针追逐**）。即使是“中间插入”，`LinkedList` 也得先 `O(n)` 找位置，而 `ArrayList` 搬运后半段靠的是能利用 CPU **SIMD 向量化指令**（一条指令批量搬运多个连续元素）的 `System.arraycopy` 整块内存拷贝！

### 1.2 四大特种兵集合：`TreeMap`、`PriorityQueue`、`ArrayDeque`、`CopyOnWriteArrayList`

| 集合类 | 底层数据结构 | 时间复杂度核心特征 | 典型业务/面试场景 | 避坑提醒 |
| --- | --- | --- | --- | --- |
| **`TreeMap`** | **红黑树**（自平衡二叉搜索树） | 增删改查均 `O(log n)` | 按 Key **有序遍历**、范围查询（`subMap`、`ceilingKey`、`floorKey`、一致性哈希环） | Key 必须实现 `Comparable` 或传 `Comparator`，**默认不允许 `null` Key** |
| **`PriorityQueue`** | **数组实现的完全二叉小顶堆** | 入队/出队 `O(log n)`，看堆顶 `O(1)` | Top-K 问题、任务调度按到期时间出队、合并 K 个有序链表 | **内部数组不是完全有序的！** 直接 `for-each` 遍历顺序乱七八糟，必须反复 `poll()` 才有序！非线程安全 |
| **`ArrayDeque`** | **循环数组（双端队列）** | 头尾增删均摊 `O(1)` | **全面替代古老的 `Stack`（同步笨重）与 `LinkedList` 当栈/队列/BFS** | 不允许存 `null`（用 `null` 表达空队列返回值） |
| **`CopyOnWriteArrayList`** | 内部 `volatile Object[]` + 写时 `ReentrantLock` | **读完全无锁 `O(1)`**，写需复制整个数组 `O(n)` | **读多写极少**的监听器列表、路由白名单/黑白名单 | 写一次内存翻倍且拷贝耗 CPU；**只能保证最终一致性**（读到的可能是旧快照） |

<DiagramSlot
  id="java-io-01-specialty-collections"
  title="四大特种兵集合底层结构一览：TreeMap / PriorityQueue / ArrayDeque / CopyOnWrite"
  type="四宫格数据结构图"
  goal="不用死记 API，一眼看懂红黑树、数组小顶堆、环形缓冲下标和写时复制快照的物理长相"
>

- **整体布局**：2×2 四宫格。
- **核心元素与标注**：
  - **左上 `TreeMap`（红黑树）**：画出红黑节点平衡树，标注「中序遍历天生有序！支持 `subMap(70, 90)` 与 `ceilingKey(80)` 区间检索」。
  - **右上 `PriorityQueue`（小顶堆数组）**：上方画二叉树 `[2 → (5, 18) → (30, 11)]`，下方画对应的连续数组 `[2, 5, 18, 30, 11]`，标出公式「父 `(i-1)/2`，左子 `2i+1`，右子 `2i+2`」，红字提醒「`for-each` 扫数组不是有序的，只有不断 `poll()` 才按 `[2,5,11,18,30]` 输出！」。
  - **左下 `ArrayDeque`（环形数组）**：画成一条 首尾相连的 8 格环，`head` 与 `tail` 指针取模推进，标注「栈 `push/pop` 和队列 `offer/poll` 通吃，比 `Stack` 和 `LinkedList` 更快更省内存」。
  - **右下 `CopyOnWriteArrayList`**：画线程 R 无锁读旧数组 `[x, y]`；同时线程 W 加锁复制出一份全新数组 `[x, y, z]`，写完后原子把 `array` 引用切向新数组（标绿「读不加锁、写复制全量」）。
- **关键流向与高亮**：底部注记「若需要**高并发 + 有序范围查询**，升级使用基于跳表的 **`ConcurrentSkipListMap`**！」。

</DiagramSlot>

### 1.3 `BlockingQueue`（阻塞队列）家族：生产者-消费者与线程池的传送带

在多线程世界里，“队列空了消费者别傻傻自旋烧 CPU，队列满了生产者先歇着”，这种带**阻塞等待/超时**能力的队列就是 `BlockingQueue`（底层全靠 `ReentrantLock + Condition` 实现，详见 [AQS 与线程池](/02-backend/java/10-aqs-threadpool-and-virtual-threads)）：

| 队列实现 | 是否有界 | 锁与数据结构 | 典型使用位置 |
| --- | --- | --- | --- |
| `ArrayBlockingQueue` | **有界**（必传容量） | 单把锁 + 连续数组 | 生产推荐可控缓冲、防止 OOM |
| `LinkedBlockingQueue` | 默认 `Integer.MAX_VALUE`（**假无界高危！**） | 读写分离双锁 + 链表 | `Executors.newFixedThreadPool`（易堆积 OOM，生产需显式传界！） |
| `SynchronousQueue` | 容量 **0**（一手交钱一手交货） | 无缓冲直接配对交接 | `newCachedThreadPool`、高即时性 RPC 线程交接 |
| `PriorityBlockingQueue` | 无界（可扩容） | 堆结构 | 按优先级执行任务 |
| `DelayQueue` | 无界 | 基于 `PriorityQueue` | 内存级到期延迟任务（**注意重启丢失，分布式延迟仍靠 MQ/Redis！**） |

### 1.4 迭代器 `fail-fast` vs `fail-safe`（外加一个经典彩蛋！）

为什么在 `for-each` 遍历 `ArrayList` 时直接调 `list.remove(x)` 会抛 `ConcurrentModificationException`？
- **真相**：`for-each` 编译后就是 `Iterator` 遍历。容器里维护着修改计数器 **`modCount`**；迭代器出生时记下快照 **`expectedModCount = modCount`**。每一次 `next()` 开头都会检查 `if (modCount != expectedModCount) throw new ConcurrentModificationException();`！
- **经典面试彩蛋（我们在本机实跑证实了！）**：如果列表是 `["a", "b", "c"]`（3 个元素），你在 `for-each` 里删掉了**倒数第二个元素 `"b"`**：删完后 `size` 从 `3` 变成 `2`，此时迭代器的游标 `cursor` **也刚好是 `2`**！下一轮 `hasNext()` 判断 `cursor != size`（`2 != 2` → **`false`**），循环直接优雅退出，**压根没机会调 `next()` 去检查 `modCount`**，于是奇迹般躲过了报错！但代码一旦换成 4 个元素 `["a","b","c","d"]`，删 `"b"` 立刻爆炸！
- **正确做法**：单线程遍历删除一律用 **`iterator.remove()`**（它会自动同步更新 `expectedModCount`）或 **`list.removeIf(cond)`**；并发场景下则使用 **`fail-safe`（安全失败）** 集合，如 `CopyOnWriteArrayList`（遍历拷贝快照，绝不报 CME，但看不到并发新增）或 `ConcurrentHashMap` 的**弱一致性**迭代器。

## 2. Java I/O 完整进化脉络：从 BIO 🐢 到 NIO 🚗 再到 Netty 🚀

### 2.1 第一代 `BIO`（阻塞 I/O）：为什么逐字节读 1 MB 要 4 秒，加个 8 KB 缓冲只要 52 毫秒？

Java 传统的 `java.io` 把流分成两大家族：
- **字节流**（`InputStream` / `OutputStream`）：搬运原始二进制字节（图片、音视频、压缩包、网络报文）。
- **字符流**（`Reader` / `Writer`）：在字节流之上自动按字符集（如 `UTF-8`）做编解码，专管文本。

它最优雅的 OOP 设计是**装饰器模式（Decorator Pattern）**：基础的 `FileInputStream` 只管打开文件，外面想加缓冲就套一层 `BufferedInputStream`，想读对象就套一层 `ObjectInputStream`，想按行读文本就套 `BufferedReader(new InputStreamReader(fis, UTF_8))`，自由组合不爆炸类数量。

**为什么 `BufferedInputStream` 能快几十倍？**
每次调用无缓冲的 `fis.read()` 读取 **1 个字节**，底层都会穿透 JVM、发起一次昂贵的**操作系统 `read()` 系统调用**（涉及用户态 ⇄ 内核态上下文切换！）。读 1 MB（`1,048,576` 字节）就是整整 **100 万次系统调用**！
而套上 8 KB 缓冲的 `BufferedInputStream` 后，一次系统调用直接拉回 **8,192 字节**放进用户态内存数组，接下来 8,191 次 `read()` 只是从 JVM 内存数组里顺手拿 1 个字节——**系统调用次数直接骤降 8,192 倍**（`128` 次 vs `1,048,576` 次）！

<DiagramSlot
  id="java-io-02-bio-buffer"
  title="BIO 逐字节直读（100 万次系统调用）vs BufferedInputStream（128 次批读）"
  type="左右对比时序图"
  goal="一口气看懂“用户态 ⇄ 内核态切换”才是磁盘/网络 I/O 慢的罪魁祸首，记住缓冲流实测提速 76.8 倍的原因"
>

- **整体布局**：左右双栏，每栏顶部为 `JVM 用户态`，中间一条红虚线为 `系统调用边界 (Syscall)`，底部为 `OS 内核态 / 磁盘缓存`。
- **核心元素与标注**：
  - **左栏（`FileInputStream.read()` 逐字节）**：画密密麻麻往下穿透再返回的双向锯齿箭头，标红「1 MB 文件触发 **1,048,576 次** 用户态 ⇄ 内核态切换！JDK 25 实测 **`4007.22 ms`**」。
  - **右栏（`BufferedInputStream` 8KB）**：画 1 个粗绿箭头一次性搬回 `8192 B` 填满 JVM 内 `byte[8192]` 缓冲槽，上方小圆弧箭头标「后续 8191 次直接从内存取，零系统调用！」。旁标绿字「仅 **128 次** 系统调用！JDK 25 实测 **`52.20 ms`（快 76.8 倍！）**」。
- **关键流向与高亮**：顺带注明在**网络 BIO** 模型里，传统“一个连接独占一个线程”（One-Connection-One-Thread）在 1 万并发连接下光线程栈内存和上下文切换就能拖垮机器——由此逼出 NIO！

</DiagramSlot>

### 2.2 第二代 `NIO`（Non-Blocking I/O）：`Channel`、`Buffer` 三指针与 `Selector`

为了解决 BIO “1 万个空闲连接占 1 万个线程干等”的噩梦，JDK 1.4 引入了 **`java.nio`**（三大核心：`Channel`、`Buffer`、`Selector`）：
1. **`Channel`（双向通道）**：不像 BIO 单向流，同一个 `SocketChannel` / `FileChannel` 既能读也能写，并且总是与 `Buffer` 打交道（甚至能利用操作系统零拷贝 `transferTo()`，原理见 [虚拟内存与零拷贝](/01-cs-fundamentals/07-virtual-memory-zero-copy)）。
2. **`Selector`（多路复用器）**：一个线程盯着一个 `Selector`，把成千上万个非阻塞 `SocketChannel` 注册上去；操作系统底层调用 **`epoll`**（Linux）/ `kqueue`（macOS）——**哪几个连接真的来数据了，就只唤醒那几个，零线程干等！**（详见 [从 BIO 到 epoll](/01-cs-fundamentals/08-io-models-and-epoll)）。
3. **`ByteBuffer`（令无数新手头大的三指针状态机）**：因为同一块数组既要往里写又要往外读，NIO 塞了三个核心下标：`capacity`（总容量，死不变）、`position`（当前读写游标）、`limit`（本次读写上限）。每次写完切读都必须手动调一次 **`flip()`**！

<DiagramSlot
  id="java-io-03-bytebuffer-state"
  title="NIO ByteBuffer 核心三指针状态机：allocate → put → flip → get → compact → clear"
  type="状态流转内存图"
  goal="彻底告别“忘了 flip() 读出一堆 0”的初学者噩梦，把每个 API 对 pos/limit/cap 的改写刻进脑海"
>

- **整体布局**：自上而下 6 条横向 16 格内存条（下标 `0..15`），左侧标操作名，右侧标三指针数值。
- **核心元素与标注**：
  - ① `allocate(16)`：`pos=0, limit=16, cap=16`（16 格全空，准备写入）。
  - ② `put("Hello")`：前 5 格填入 `H e l l o`，`pos=5, limit=16, cap=16`。
  - ③ **`flip()`（写切读核心！）**：`limit` 收缩到旧 `pos`（`5`），`pos` 归 `0`！绿框标注「有效可读区间 `[0, 5)`！」。
  - ④ `get(3)` 读出 `"Hel"`：`pos=3, limit=5, cap=16`（还剩 `"lo"` 躺在 `[3, 5)` 未读完！）。
  - ⑤ `compact()`（半包残留处理！）：把未读完的 `"lo"` 搬回 `[0, 2)`，**`pos=2, limit=16, cap=16`**（紧接着就能继续往 `[2, 16)` 写新网络字节而不覆盖残留数据！）。
  - ⑥ `clear()`（逻辑清空）：`pos=0, limit=16, cap=16`（注意：**并没有真的擦除数组里的旧字节**，只是重置游标准备覆盖重写！）。
- **关键流向与高亮**：用红色感叹号注明「原生 `ByteBuffer` 最大槽点：读写共用一个 `position`，漏一次 `flip()` 就全错且不能自动扩容！这也正是 Netty 发明双指针 `ByteBuf` 的直接原因。」

</DiagramSlot>

### 2.3 第三代 **`Netty`**：为什么大厂高并发网关与 RPC 绝不直接裸写 JDK NIO？

如果你尝试用原生 JDK NIO 从零写一个生产级聊天服务器或 RPC 框架，很快会被 4 座大山压垮：
1. **API 繁琐且历史坑多**：`Selector` 空轮询 100% CPU 著名 Bug（底层 `epoll` 明明没连接真就绪却反复唤醒返回 0 个事件，导致外层 `while(true)` 空转烧满单核 CPU）、手动 `flip()` 容易写错、`ByteBuffer` 定长不能自动扩容、多线并发处理断开重连极难写对。
2. **必须自己解决 TCP 粘包/拆包**：TCP 是没有消息边界的“自来水管字节流”！你连续发了两条 JSON，对方一次 `read` 可能收到“1 条半”（粘包），也可能只收到“半条”（拆包）。

**Netty** 就是把 NIO 最脏最累的底层全部封装成工业级艺术品的网络框架（**Dubbo、RocketMQ、Elasticsearch、gRPC-Java、Spring WebFlux 底层全是它！**），记住它的四大杀手锏：

1. **主从 Reactor 多线程模型（BossGroup + WorkerGroup）**：
   - `BossGroup`（少量线程，常设 1 个）只负责 `accept` 接收新客户端 TCP 连接，然后像大堂经理一样把建立好的 `SocketChannel` 派给 `WorkerGroup`；
   - `WorkerGroup`（通常 `CPU 核数 * 2` 个 `EventLoop` 线程）每个线程自带一个 `Selector`，负责自己名下一批连接的读写与编解码。**铁律：严禁在 `EventLoop` 线程里写慢 SQL 或同步 RPC！** 否则这个线程名下的几百上千个连接全部跟着卡死（耗时业务必须扔给独立的业务线程池！）。
2. **`ChannelPipeline` 责任链**：把“解粘包 → 反序列化 → 心跳检测 → 业务 Handler → 编码回写”串成一条可插拔管道（入站 `InboundHandler` 正序、出站 `OutboundHandler` 逆序），像搭乐高一样清晰。
3. **升级版 `ByteBuf`（双指针 + 池化 + 零拷贝视图）**：
   - 分离出 **`readerIndex`** 和 **`writerIndex`**，**读写彻底不用 `flip()`**，容量不够自动动态扩容！
   - 使用 **内存池化（`PooledByteBufAllocator`**，预先批发大块内存池切分复用，省去高频新建/回收触发 GC）+ **堆外直接内存（Direct Buffer**，绕开 JVM 堆直接分配在操作系统内存，省去从堆拷出的一次搬运）减少拷贝与 GC 抖动；
   - `CompositeByteBuf` 把请求头和请求体逻辑拼成一体、`slice()` 逻辑切分，**全程不复制底层字节**（用户态零拷贝）。
4. **内置 4 大开箱即用解码器终结 TCP 粘包/拆包**：
   - 固定长度 `FixedLengthFrameDecoder`；
   - 换行/分隔符 `LineBasedFrameDecoder` / `DelimiterBasedFrameDecoder`；
   - **生产 RPC 最主流：长度字段 `LengthFieldBasedFrameDecoder`**（在报文头先写 4 字节表示“后面消息体到底有多长”，按长度精确切帧！）。

<DiagramSlot
  id="java-io-04-netty-reactor"
  title="Netty 主从 Reactor 线程模型与 ChannelPipeline 责任链"
  type="架构拓扑图"
  goal="一口气打通 BossGroup/WorkerGroup 分工、EventLoop 不能阻塞的铁律、以及消息穿过 Pipeline 的全链路"
>

- **整体布局**：左侧为大量并发客户端连接；中间上下分层画出 `BossGroup (Main Reactor)` 与多个 `EventLoop (Sub Reactor / WorkerGroup)`；右侧放大一条 `SocketChannel` 内部的 `ChannelPipeline` 责任链，末端指向独立 `业务线程池`。
- **核心元素与标注**：
  - `BossGroup`：监听端口，`Selector` 仅关注 `OP_ACCEPT`，建立连接后轮询注册到某个 `Worker EventLoop`。
  - `WorkerGroup`：每个 `EventLoop` = `1 个线程 + 1 个 Selector + 一个任务队列`，死守“一个 Channel 终身绑定同一个 EventLoop 线程”（无锁串行处理，零线程安全烦恼！）。
  - `ChannelPipeline` 放大框：入站（绿色向右）依次经过 `LengthFieldBasedFrameDecoder (解粘包)` → `Protobuf/JSON Decoder` → `IdleStateHandler (心跳)` → `BizHandler`；若含 DB/RPC 慢操作，箭头虚线转交给右侧 `BusinessExecutor (业务线程池)`（红牌警示「严禁阻塞 EventLoop！」）；出站（橙色向左）经 `Encoder` 写回 `SocketChannel`。
- **关键流向与高亮**：右下角对比原生 `ByteBuffer` 与 Netty `ByteBuf`：小条形框标出 `[ 已丢弃 | readerIndex → 可读字节 ← writerIndex | 可写空间 | capacity ]`，旁注「彻底告别 `flip()`！」。

</DiagramSlot>

<DiagramSlot
  id="java-io-05-tcp-framing"
  title="TCP 粘包/拆包现象与 LengthFieldBasedFrameDecoder 切帧解法"
  type="字节流对比图"
  goal="用一根自来水管里的字节帧让零基础新手秒懂为什么“发 2 次 ≠ 收 2 次”，以及协议头加长度字段怎么精准切包"
>

- **整体布局**：上行画发送端发出的两帧完整业务消息 `[Msg1]`、`[Msg2]`；中行画 TCP 接收端缓冲里出现的两种“粘/拆”怪状；下行画带 `4 字节 Length 协议头` 切帧还原。
- **核心元素与标注**：
  - **粘包**：接收端一次 `read()` 读出 `[Msg1][Msg2]` 连成一坨。
  - **拆包**：第 1 次 `read()` 只读到 `[Msg1前半]`，第 2 次才读到 `[Msg1后半][Msg2]`。
  - **解法（长度前缀帧协议）**：把每条消息包装成 `[4B Length=12 | 12B Payload]`；`LengthFieldBasedFrameDecoder` 先读 4 字节得知“本条还需 12 字节”，不够 12 字节就原地乖乖等下一个包到达，凑齐后精准切出完整 `Msg1` 交给下游！
- **关键流向与高亮**：标红提醒「本质原因：**TCP 是面向字节流的协议，压根没有“一条消息”的概念！** 所谓粘包拆包，其实是你没有在**应用层**定义消息边界。」

</DiagramSlot>

## 3. 亲手跑一遍！JDK 25 实跑实验（`CollectionsAndIoLab.java`）

实验代码位于仓库 [`labs/java/basics/CollectionsAndIoLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/basics/CollectionsAndIoLab.java)：

```bash
cd labs/java/basics
javac -encoding UTF-8 CollectionsAndIoLab.java
java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" CollectionsAndIoLab
```

本机 **JDK 25.0.5.1 LTS 真实输出**：

```text
=== 1. ArrayList vs LinkedList 真实耗时对比 ===
20,000 次随机 get(): ArrayList = 4.865 ms (sum=828530000) | LinkedList = 1197.08 ms (sum=828530000)
100,000 元素顺序遍历: ArrayList = 13.540 ms (sum=4999950000) | LinkedList = 16.316 ms (sum=4999950000)

=== 2. TreeMap 有序范围查 / PriorityQueue 小顶堆 / ArrayDeque ===
TreeMap subMap(70, 90) = {72=中等, 85=良好}, ceilingKey(80)=85
PriorityQueue 出队顺序（小顶堆）= [2, 5, 11, 18, 30]
ArrayDeque 当栈 pop() = step3, 剩余 = [step2, step1]

=== 3. fail-fast (CME) vs iterator.remove() vs CopyOnWriteArrayList ===
for-each [a,b,c,d] 中删除 "b" 触发: ConcurrentModificationException
彩蛋：[a,b,c] 删除倒数第二个 "b" 未报错，剩余 = [a, c] (但绝不能依赖此巧合!)
iterator.remove() 安全删除后 = [a, c]
COW 遍历中看到的快照 = [x, y] | 遍历结束后的新数组 = [x, y, z(快照外新增)]

=== 4. BIO 逐字节读取 vs BufferedInputStream (1 MB 临时文件) ===
FileInputStream 逐字节     : 4007.22 ms (checksum=66058272)
BufferedInputStream (8KB)  :   52.20 ms (checksum=66058272)
缓冲提速倍数               : 76.8x

=== 5. NIO ByteBuffer 状态机 (position / limit / capacity) ===
allocate(16)  : pos=0, limit=16, cap=16
put("Hello")  : pos=5, limit=16, cap=16
flip() 切读   : pos=0, limit=5, cap=16
get(3) -> "Hel": pos=3, limit=5, cap=16
compact()     : pos=2, limit=16, cap=16 (残留"lo"移到开头)
clear() 重置  : pos=0, limit=16, cap=16
```

**四个令人拍案叫绝的实证**：
- 第 1 段：同样 2 万次随机 `get()`，`ArrayList` **`4.865 ms`**，`LinkedList` 高达 **`1197.08 ms`**（慢了 **246 倍**！），顺序遍历也是 `ArrayList` 更快（在堆经过长时间 GC 碎片化打乱后差距会更大）。
- 第 3 段：同一段 `list.remove("b")` 代码，4 元素列表立刻抛 `ConcurrentModificationException`，而 3 元素列表 `[a,b,c]` 竟然悄无声息绕过了报错！写代码千万别靠“我测了 3 条数据没报错”就以为安全。
- 第 4 段：读区区 1 MB 临时文件，`FileInputStream` 逐字节耗了整整 **4 秒（`4007.22 ms`）**，套了一层 `8KB BufferedInputStream` 直接降到 **`52.20 ms`**（提速 **76.8 倍**）！
- 第 5 段：`ByteBuffer` 从 `put("Hello")` → `flip()` → `get(3)` 残留 `"lo"` → `compact()` 精准变成 `pos=2, limit=16, cap=16`，每个数字和上面状态图丝丝入扣。

## 4. 生产环境高频踩坑与进阶实战权衡视角

### 4.1 线上高频事故清单

1. **Netty 堆外内存泄漏（Direct Memory OOM）**：Netty 的 `ByteBuf` 很多分配在堆外直接内存并采用**引用计数（`refCnt`）** 管理。如果你自己写了 `InboundHandler` 消费掉 `ByteBuf` 却忘了调 `ReferenceCountUtil.release(msg)`（或者没继承自动释放的 `SimpleChannelInboundHandler`），JVM 堆内存监控看起来风平浪静，服务器物理内存却一路飙升直到被 Linux OOM Killer 一刀斩杀！开启 `-Dio.netty.leakDetection.level=PARANOID`（测试环境）可精准抓泄漏点。
2. **Netty `EventLoop` 里误写同步 JDBC / Redis 阻塞调用**：一个 `EventLoop` 服务 1,000 个连接，只要有一个慢请求卡 2 秒，同线程上另外 999 个正常用户的请求跟着全部超时雪崩。
3. **无界 `LinkedBlockingQueue` 或 `PriorityQueue` 吃爆堆**：消费速度低于生产速度时悄悄积压数百万对象直接 OOM；务必有界 + 明确拒绝/降级/反压策略。
4. **`CopyOnWriteArrayList` 错用在高频写场景**：每秒写入上千次的大列表用它，每一次 `add` 都在复制整份数组，CPU 与 GC 瞬间炸穿！

### 4.2 选型权衡（Trade-off）：什么时候用虚拟线程 BIO 风格，什么时候上 Netty？

- **2025 年的新视野**：JDK 21~25 带来了**虚拟线程（Virtual Threads）**！如果你写的是普通微服务 HTTP/业务调用，直接用直观的同步阻塞 API（Spring MVC + 虚拟线程），JVM 会在 I/O 阻塞时自动把虚拟线程挂起让出平台载体线程——**既有接近异步 NIO 的高并发吞吐，又完全不用忍受异步回调和手动 `ByteBuf` 释放的心智负担！**
- **Netty 依然不可替代的领地**：底层网络协议网关（API Gateway、MQTT/IM 推送长连接服务器、RPC 框架底座、数据库代理、Redis/ES 客户端），你需要精细掌控**百万长连接内存布局、堆外池化零拷贝、自定义二进制协议帧、心跳重连与背压**时，Netty 依然是 Java 生态的绝对王者。

*(读完这 5 篇 Java 零基础内功课，你已经平滑跨过了新手断层！接下来沿着路线继续进攻 [Java 集合源码解剖](/02-backend/java/06-collections-and-hashmap) → [JVM 内存与对象布局](/02-backend/java/07-jvm-memory-and-object-layout) → [Spring Boot 3 与 Web MVC 全链路](/02-backend/java/11-springboot3-mvc-and-mybatis)！)*

## 5. 常见追问

**第 1 问（校招入门）：`ArrayList` 和 `LinkedList` 有什么区别？为什么大家都说生产里很少用 `LinkedList`？**
> 切入思路：“先讲复杂度，再打硬件缓存局部性与实测数据。” 虽然教科书说链表插入 `O(1)`，但真实场景里中间插入前必须先 `O(n)` 遍历找节点，且节点散落堆内存导致频繁 CPU Cache Miss 与额外 `Node` 对象头开销。我在 JDK 25 实测 2 万次随机 `get()`，`ArrayList` 只要 `4.8 ms`，`LinkedList` 高达 `1197 ms`；就算头尾双端进出，`ArrayDeque`（环形数组）也比 `LinkedList` 更快更省内存。

**第 2 问（校招进阶）：如果要实现一个“高并发读多写极少”的配置监听器列表，以及一个“按到期时间弹出的任务队列”，分别选什么集合？**
> 切入思路：“精确匹配数据结构与边界缺陷。” 读多写极少的监听器列表选 `CopyOnWriteArrayList`，读完全无锁、遍历快照不会抛 `ConcurrentModificationException`，但要注意写时全量拷贝代价高且读可能弱一致；按到期时间出队选 `PriorityQueue`（单线程）或 `DelayQueue`（多线程阻塞），底层都是小顶堆，记得提醒“直接遍历 `PriorityQueue` 内部数组不是有序的，必须逐个 `poll()`”。

**第 3 问（社招 1~2 年）：遍历 `ArrayList` 时删除元素为什么会报 `ConcurrentModificationException`？有哪些安全写法？**
> 切入思路：“解释 `modCount` vs `expectedModCount`，可以顺带提 `[a,b,c]` 彩蛋拉满印象分！” 迭代器每次 `next()` 都会校验容器的 `modCount` 是否等于创建迭代器时记录的 `expectedModCount`，直接调 `list.remove` 会导致不一致而快速失败。单线程安全写法是 `iterator.remove()` 或 JDK 8+ 的 `list.removeIf()`；多线程则需加锁或使用 `CopyOnWriteArrayList` / `ConcurrentHashMap`。注意 `[a,b,c]` 删倒数第 2 个元素会因 `hasNext()` 判断 `cursor == size` 提前退出而掩盖报错，绝不能侥幸依赖。

**第 4 问（社招 2~3 年）：为什么 `BufferedInputStream` 能比 `FileInputStream` 快几十倍？NIO 的 `ByteBuffer` 为什么设计了 `flip()` 和 `compact()`？**
> 切入思路：“直击系统调用开销与单游标限制。” 逐字节 `FileInputStream.read()` 读 1 MB 文件会触发 100 万次用户态 ⇄ 内核态系统调用，实测耗了 4 秒；加 8 KB 缓冲流后只需 128 次批读，耗时骤降到 52 毫秒（快了近 77 倍）。NIO 的 `ByteBuffer` 用同一块数组兼顾读写，却只有一个 `position` 游标，所以写完切读必须靠 `flip()` 把 `limit` 收紧到当前 `pos` 再归零；遇到网络半包没读完时，则靠 `compact()` 把残留字节挪回数组头部并把 `pos` 停在尾部等待新字节续写。

**第 5 问（架构进阶）：为什么 RocketMQ、Dubbo 这些大厂组件底层都用 Netty 而不是直接用原生 Java NIO？生产上用 Netty 最怕哪两个事故？**
> 切入思路：“讲清 Netty 的架构抽象价值 + 线上高危事故排查思路。” Netty 用主从 Reactor（`BossGroup` 专管建连，`WorkerGroup` 的 `EventLoop` 专管读写）规避了原生 NIO 的繁琐 API 和底层空轮询坑；用双指针可自动扩容、池化堆外内存的 `ByteBuf` 消灭了 `flip()` 并实现用户态零拷贝；用 `ChannelPipeline` 解耦编解码与心跳；用 `LengthFieldBasedFrameDecoder` 等解码器标准解决 TCP 字节流粘包/拆包。生产上最怕两个事故：**一是堆外 `ByteBuf` 引用计数未释放导致的 Direct Memory 泄漏**（靠 `SimpleChannelInboundHandler` 和 `PARANOID` 泄漏检测定位），**二是在 `EventLoop` 线程里执行阻塞 DB/RPC 把同组上千个连接全部拖死**（必须卸载到独立业务线程池）。
