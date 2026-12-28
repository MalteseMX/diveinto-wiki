---
title: Java 集合源码解剖：ArrayList、HashMap 与 ConcurrentHashMap 演进全解
description: 从最朴素的定长数组痛点出发，逐行解剖 JDK 25 的 ArrayList 扩容、HashMap 扰动/高低位拆分/树化源码与 ConcurrentHashMap 并发进化，附本机实跑碰撞与并发实验。
---

# Java 集合源码解剖：`ArrayList`、`HashMap` 与 `ConcurrentHashMap` 演进全解

> **阅读梯度**：`Lv1 校招夯基` → `Lv3 架构实战` ｜ **前置建议**：建议先浏览 [进程、线程与协程](/01-cs-fundamentals/06-process-thread-coroutine)（理解多线程共享堆内存为什么会撞车）
> **核心内容**：
> - 为什么平时写业务天天离不开 `ArrayList` 和 `HashMap`？`ArrayList` 的 1.5 倍扩容和 `fail-fast` 到底在防什么坑？
> - 从零“重新发明” `HashMap`：为什么容量必须是 `2` 的幂？`h ^ (h >>> 16)` 到底省掉了什么灾难？为什么树化阈值偏偏是 `8`、`6` 和 `64`？
> - JDK 8+ 扩容怎么靠一个 `e.hash & oldCap` 避开死循环和全量重算？`ConcurrentHashMap` 怎么从分段锁进化到 `CAS + synchronized` 锁桶头？
> - 亲手在 JDK 25 上跑通哈希碰撞树化、可变 Key 内存泄漏和 `ConcurrentHashMap` 复合操作丢失更新实验，把面试常考陷阱一次摸透。

## 0. 没有集合框架之前，存业务数据有多痛苦？

想象你刚入职一家电商公司，要写一个“购物车”和“商品详情查询”接口。最原始的工具是 Java 的**定长数组**（例如 `Item[] cart = new Item[10]`）。你很快就会被现实毒打三次：

1. **不知道要装多少个**：数组一旦 `new` 出来长度就焊死了。如果用户往购物车加第 11 件商品，程序直接抛出 `ArrayIndexOutOfBoundsException`（数组越界）。你想存 100 万个，提前开 100 万个空位又白白浪费内存。
2. **找东西太慢**：如果存了 10 万条商品信息在数组里，用户按 `skuId = "SKU-9527"` 查价格，你只能从下标 `0` 傻傻遍历到 `99999`，最坏扫 10 万次（时间复杂度 `O(n)`），接口延迟瞬间炸穿。
3. **多线程一起改直接崩盘**：秒杀活动一开，8 个线程同时往同一个“内存统计表”里塞数据，轻则计数少了三分之一，重则内部结构被写歪导致死循环或报错。

为了让你不再每天重复造轮子，Java 标准库设计了整套 **Collections Framework（集合框架）**。先用一张全景图记住整个家族的“户口本”，后面所有原理都不会迷路。

<DiagramSlot
  id="java-col-01-collection-map"
  title="Java 集合家族全景地图：Collection（装单个元素）vs Map（装键值对）"
  type="分类架构全景图"
  goal="帮零基础读者 30 秒看懂常见集合类的血缘关系、核心特点与适用场景"
>

- **整体布局**：画布左右分为两大阵营。左侧大框为 `Collection`（单列集合，继承自 `Iterable`），向下分叉为 `List`、`Set`、`Queue/Deque` 三条支线；右侧大框为 `Map`（双列键值对集合），向下分叉为普通 Map、有序 Map 与并发 Map。
- **核心元素与标注**：
  - **`List`（有序、可重复、支持下标）**：`ArrayList`（动态数组，主力）、`LinkedList`（双向链表，少用）、`CopyOnWriteArrayList`（读多写少并发容器）。
  - **`Set`（去重集合，底层多数是 Map 的“马甲”）**：`HashSet`（底层 `HashMap`）、`LinkedHashSet`（底层 `LinkedHashMap`）、`TreeSet`（底层 `TreeMap`）。
  - **`Queue / Deque`**：`ArrayDeque`（推荐替代古老 `Stack`）、`PriorityQueue`（小顶堆）、`BlockingQueue` 家族（如 `ArrayBlockingQueue`，线程池核心）。
  - **`Map`（Key→Value 映射）**：`HashMap`（O(1) 主力，非线程安全）、`LinkedHashMap`（维护插入/访问顺序，LRU 底座）、`TreeMap`（红黑树按键排序）、`ConcurrentHashMap`（高并发主力）、`ConcurrentSkipListMap`（高并发有序跳表）。
- **关键流向与高亮**：在 `HashSet` 与 `HashMap` 之间画一条虚线标注「`HashSet` 内部就藏着一个 `HashMap`，Value 统一放哑对象 `PRESENT`」；在 `Vector`、`Hashtable`、`Stack` 上标灰字提示「早期粗粒度 `synchronized` 同步遗留类，现代生产基本淘汰」。

</DiagramSlot>

> **核心结论**：所谓集合，就是帮你把“内存里怎么摆数据”封装好——**查多用连续数组（`ArrayList`），按 Key 秒查用哈希表（`HashMap`），并发按 Key 秒查用细粒度锁哈希表（`ConcurrentHashMap`）。**

## 1. 第一步直觉方案：`ArrayList` 的动态搬家与 `LinkedList` 的“教科书骗局”

先解决第一个痛点：数组长度焊死了怎么办？直觉方案非常简单——**不够用了就申请一个更大的新数组，把旧元素搬过去，然后把引用指向新数组**。这就是 `ArrayList`。

但紧接着会出现一个工程权衡问题：**每次扩容该加多大？**
- 如果每次只 `+1`：插入 10 万个元素要搬家 10 万次，总拷贝次数变成 `1 + 2 + ... + 100000 ≈ 50 亿` 次（`O(n²)`），CPU 直接冒烟。
- 如果每次翻倍（`2x`）：搬家频率极低，均摊单次插入 `O(1)`，但可能最多浪费一半空闲格子。
- `ArrayList` 选了一个折中数：**1.5 倍扩容**。

看看 **JDK 25** 中 `ArrayList.grow` 的核心源码（`java.util.ArrayList`）：

```java
// JDK 25: java.util.ArrayList (核心扩容逻辑)
private static final int DEFAULT_CAPACITY = 10;

private Object[] grow(int minCapacity) {
    int oldCapacity = elementData.length;
    // ① 如果数组已经被初始化过（不是默认空数组哨兵 DEFAULTCAPACITY_EMPTY_ELEMENTDATA）
    if (oldCapacity > 0 || elementData != DEFAULTCAPACITY_EMPTY_ELEMENTDATA) {
        // ② JDK 17+ 不再手写 old + (old >> 1)，而是交给 ArraysSupport.newLength 防整数溢出
        //    三个参数：旧长度、最少需要增加的量、期望增加的量（oldCapacity 的一半 -> 1.5 倍）
        int newCapacity = ArraysSupport.newLength(oldCapacity,
                minCapacity - oldCapacity, /* minimum growth */
                oldCapacity >> 1           /* preferred growth */);
        // ③ 底层调用本地方法 System.arraycopy，做整块内存高速拷贝（memmove 语义）
        return elementData = Arrays.copyOf(elementData, newCapacity);
    } else {
        // ④ 懒加载！new ArrayList<>() 时其实只指向一个共享空数组，首次 add 才真正分配容量 10
        return elementData = new Object[Math.max(DEFAULT_CAPACITY, minCapacity)];
    }
}
```

**顺手看透两个新手极易忽略的细节**：
1. **懒加载省内存**：`new ArrayList<>()` 不会立刻申请 10 个槽位，而是指向静态常量空数组 `DEFAULTCAPACITY_EMPTY_ELEMENTDATA`。线上很多 DTO 里挂着空列表，这个设计省下了海量无谓的堆内存。
2. **`ArraysSupport.newLength` 防溢出**：老八股只背 `old + (old >> 1)`，其实在现代 JDK（包括 JDK 25）里，当容量逼近 `Integer.MAX_VALUE`（约 21 亿）时，直接右移相加容易溢出成负数；`ArraysSupport.newLength` 会安全地向 `SOFT_MAX_ARRAY_LENGTH`（`Integer.MAX_VALUE - 8`，留 8 字节给某些 VM 的数组头元数据）逼近。

<DiagramSlot
  id="java-col-02-arraylist-grow"
  title="ArrayList 懒初始化、1.5 倍扩容搬家与 CPU 缓存局部性对比"
  type="内存布局与演进图"
  goal="让读者一眼看懂连续数组扩容搬家过程，并彻底理解为什么现代 CPU 下 LinkedList 几乎全面输给 ArrayList"
>

- **整体布局**：上下两层。上层画 `ArrayList` 从空数组 → 首次 `add` 分配 10 格 → 塞满第 11 个触发 `grow()` 申请 15 格新数组并 `Arrays.copyOf` 整块搬运；下层画 `ArrayList` 与 `LinkedList` 在 CPU L1 Cache（缓存行 64 字节）下的读取对比。
- **核心元素与标注**：
  - 上层：① `new ArrayList<>()` 指向共享空数组 `{}`（length=0）；② `add(e1)` 分配 `length=10` 连续槽位；③ `add(e11)` 发现 `size+1 > 10`，计算 `10 + (10 >> 1) = 15`，创建新数组并画出绿色宽箭头标「`System.arraycopy` 整块内存拷贝」，旧数组变灰标「等 GC 回收」。
  - 下层左侧（`ArrayList` 连续内存）：一个 64B 缓存行框一次预取连续多个元素引用，标绿字「顺序遍历命中缓存，快！」。
  - 下层右侧（`LinkedList` 散落节点）：3 个 `Node`（各占 24B 左右含 `item`/`next`/`prev` 指针）散落在堆的不同角落，箭头弯弯绕绕跳来跳去，标红字「指针追逐 + 频繁 Cache Miss + 额外对象头开销」。
- **关键流向与高亮**：用红色叉号划掉「`addAll` 时循环扩容」，旁注「已知数量时务必写 `new ArrayList<>(expectedSize)`！」。

</DiagramSlot>

### 为什么面试官总说：“生产里能用 `ArrayList` 就别用 `LinkedList`”？

传统教材教你：`LinkedList` 头插、中间插入是 `O(1)`，`ArrayList` 是 `O(n)`。**这句话放在真实硬件上是半真半假的“教科书陷阱”**：
- 在 `LinkedList` 中间插入，你得**先遍历 `O(n)` 找到那个位置**，而且节点散落在堆内存各处，每一次 `cur = cur.next` 都可能触发一次 **CPU 缓存未命中（Cache Miss）**，去主内存等上百纳秒；
- `ArrayList` 中间插入确实要搬运后半段元素，但它底层是连续内存的 `System.arraycopy`，能直接利用 CPU 缓存行预取与 SIMD 向量化指令批量搬字节，中小规模下反而常常更快！
- 更何况 `LinkedList` 每多存一个元素，都要多 `new` 一个 `Node` 对象（多付对象头 + `prev` + `next` 指针开销，内存膨胀数倍）。真正需要双端队列时，用循环数组实现的 **`ArrayDeque`** 也比 `LinkedList` 全面更快更省内存。

### `fail-fast`（快速失败）与 `modCount`

顺便理解一下经典的 `ConcurrentModificationException`：当你用 `for-each` 遍历一个 `ArrayList` 时，底层其实是拿到一个 `Iterator`。`ArrayList` 内部有个计数器叫 `modCount`（每增删一次结构就 `+1`）。迭代器创建时会抄一份 `expectedModCount = modCount`。如果你在遍历中途直接调用 `list.remove(x)` 而不是 `iterator.remove()`，就会导致 `modCount != expectedModCount`，下一次 `next()` 立刻抛异常“吹哨停机”。
- **它不是线程安全的替代品**：`modCount` 没加锁也没用 `volatile`，它只是**尽最大努力帮你在开发期尽早发现并发/误改 Bug**（`fail-fast`）；
- 如果需要真正在并发下“遍历不报错、读多写少（如监听器列表、黑名单快照）”，要用 **`CopyOnWriteArrayList`**（写时加锁复制一整份新数组，读完全无锁），代价是写操作极其昂贵、内存双倍且只能保证**最终一致性**（读到的可能是旧快照）。

## 2. 从零“重新发明” `HashMap`：怎么把 `O(n)` 查找压缩成 `O(1)`？

现在来解决第二个痛点：10 万条商品数据，怎么不遍历、**一步直达**找到 `SKU-9527` 的价格？

- **直觉方案 1（纯数组直接下标）**：如果 Key 是连续整数 `0..99999`，那直接 `arr[id]` 就是 `O(1)`！可现实中的 Key 是字符串 `"SKU-9527"`、用户 UUID 或订单号，取值空间无穷大，数组开不出那么长。
- **进化方案 2（哈希函数取模）**：把任意 Key 扔进一个数学加工厂 `hashCode()`，压成一个 32 位 `int` 整数，再对数组长度 `n` 取模 `idx = hash % n`，这样不管 Key 是什么，都能落进 `[0, n-1]` 的某个**桶（Bucket）** 里！
- **立刻撞上的灾难（哈希碰撞）**：鸽笼原理决定，无限多种 Key 往有限的 `n` 个桶里塞，必然会有两个不同的 Key 算出同一个下标（碰撞）！
- **进化方案 3（拉链法 = 数组 + 链表）**：每个桶不再只存一个值，而是挂一条**单向链表**。撞到同一个桶的 Key 排成一队；查的时候先 `O(1)` 跳到桶头，再顺着链表逐个用 `equals()` 对比（所以 **Java 铁律：重写 `equals` 必须重写 `hashCode`，否则两个“相等”的对象可能掉进不同桶里永远查不到**）。
- **极端攻击与退化（链表 → 红黑树）**：如果遇到黑客恶意构造几万个 `hashCode` 全一样的请求参数（HashDoS 攻击），或者你自己写烂了 `hashCode()`，所有 Key 全砸进同一个桶，链表变成 1 万长，`HashMap` 的 `O(1)` 当场退化成 `O(n)`，CPU 被打满！于是 **JDK 8** 引入了“防爆护盾”：当单个桶的链表长度太长且表也足够大时，把这条链表升级成**红黑树（自平衡二叉查找树）**，最坏查找复杂度从 `O(n)` 锁死到 `O(log n)`。

<DiagramSlot
  id="java-col-03-hashmap-structure"
  title="JDK 8+ HashMap 底层全景：数组 + 单向链表 + 红黑树"
  type="内存数据结构图"
  goal="建立对 HashMap 物理结构（table 桶数组、Node 链表、TreeNode 红黑树）的直观画面感"
>

- **整体布局**：左侧画一条竖直排列的数组 `Node<K,V>[] table`（下标 `0` 到 `15`，标明“长度恒为 2 的幂”）；从不同桶位向右水平引出三种形态。
- **核心元素与标注**：
  - `table[2]`：标 `null`（空桶，最常见）。
  - `table[5]`：向右挂 3 个蓝框 `Node`（包含字段：`final int hash`、`final K key`、`V value`、`Node<K,V> next`），末尾指向 `null`，旁注「JDK 8+ 改为**尾插法**」。
  - `table[10]`：向右挂一棵绿色**红黑树**（根节点与左右子树 `TreeNode`），节点上画红/黑圆点，旁注「满足 `链表节点数 > 8`（即插入第 9 个）且 `table.length >= 64` 时触发树化！查找最坏 `O(log n)`」。
  - 底部用虚线框标注 `size`、`threshold = capacity * loadFactor`（默认 `16 * 0.75 = 12`）、`modCount` 三个关键控制字段。
- **关键流向与高亮**：用醒目黄色高亮标注「`TreeNode` 内存体积约为普通 `Node` 的 2 倍，平时泊松分布下几乎不会树化，红黑树只是兜底护盾」。

</DiagramSlot>

## 3. `HashMap` JDK 25 核心源码逐行解剖

光看图还不够，面试深水区一定会追问**位运算细节、阈值数字和扩容代码**。下面直接抽取 **JDK 25 `java.util.HashMap`** 最核心的 4 段源码，逐行翻译成大白话。

### 3.1 `hash()` 扰动函数与 `tableSizeFor()`：为什么容量必须是 `2` 的幂？

```java
// JDK 25: java.util.HashMap
// 1) 扰动函数：把高 16 位异或混入低 16 位
static final int hash(Object key) {
    int h;
    // Key 允许为 null，固定放进桶 0；否则取高 16 位无符号右移后与原值 XOR
    return (key == null) ? 0 : (h = key.hashCode()) ^ (h >>> 16);
}

// 2) 把用户传入的任意初始容量向上圆整为“最小的 >= cap 的 2 的幂”
static final int tableSizeFor(int cap) {
    // 妙招：JDK 11+ 用前导零个数替代了老版本 5 行移位或运算！
    // 例如 cap=10 -> cap-1=9(0b1001) -> 前导零 28 个 -> -1 >>> 28 = 15 -> n + 1 = 16
    int n = -1 >>> Integer.numberOfLeadingZeros(cap - 1);
    return (n < 0) ? 1 : (n >= MAXIMUM_CAPACITY) ? MAXIMUM_CAPACITY : n + 1;
}
```

**为什么要大费周章保证容量 `n` 一定是 `2` 的幂（16、32、64……）？**
因为计算机里**取模 `%` 指令很慢，而按位与 `&` 只需要 1 个 CPU 时钟周期**。当且仅当 `n` 是 `2` 的幂时，数学上恒等：

```text
hash % n  ==  hash & (n - 1)    // 例如 n=16 时，n-1 = 15 = 0b0000_1111
```

**可是副作用立刻来了**：`n - 1` 的高 28 位全是 `0`！如果你只用原始 `key.hashCode()` 和 `0b1111` 做按位与，**高 28 位的信息全被一刀切掉了**。假如有两个 Key 的 `hashCode` 只有高 16 位不同、低 16 位一模一样，它们在小表里就会**100% 撞桶**！

于是作者加了那一行成本极低的魔法——**`(h = key.hashCode()) ^ (h >>> 16)`**：把高 16 位的特征值折下来和低 16 位做异或（用 `^` 而不是 `&` 或 `|`，是为了同时保留高、低两半的 `0/1` 随机性，不偏向全 0 或全 1）。

<DiagramSlot
  id="java-col-04-hash-spread-and-mask"
  title="HashMap 哈希计算两步走：高位扰动 XOR 与 (n - 1) 按位与定位"
  type="二进制位运算解剖图"
  goal="彻底看懂为什么高 16 位要右移异或，以及 2 的幂减 1 为什么能把取模变成按位与"
>

- **整体布局**：自上而下 4 行对齐的 32 位二进制格子条（分成高 16 位浅蓝区与低 16 位浅绿区）。
- **核心元素与标注**：
  - 第 1 行 `h = key.hashCode()`：填入一组具体 32 位示例（高位变化丰富，低位全一样如 `0000 1010`）。
  - 第 2 行 `h >>> 16`：画出斜向右下箭头，把高 16 位无符号右移滑进低 16 位，高位补 `0`。
  - 第 3 行 `hash = h ^ (h >>> 16)`：标出异或运算符 `⊕`，高低特征混合到低 16 位。
  - 第 4 行 `n - 1`（`n = 16` 即 `0000...0000_1111`）：前 28 位全灰 `0`（标注「被截断丢弃」），最后 4 位亮绿 `1111`（标注「最终算出桶下标 `index = 0..15`」）。
- **关键流向与高亮**：用对比气泡在右侧演示：若不做扰动，高 16 位不同的两个 Key 低位相同必定碰撞；做了 `^` 扰动后，它们落在不同桶。

</DiagramSlot>

### 3.2 `putVal()` 与 `treeifyBin()`：彻底弄清 `8`、`6`、`64` 和 `0.75`

```java
// JDK 25: java.util.HashMap.putVal（精简去无关分支，保留核心主干）
final V putVal(int hash, K key, V value, boolean onlyIfAbsent, boolean evict) {
    Node<K,V>[] tab; Node<K,V> p; int n, i;
    // ① 懒初始化：第一次 put 时才调用 resize() 建出容量 16 的数组
    if ((tab = table) == null || (n = tab.length) == 0)
        n = (tab = resize()).length;
    // ② 桶为空：直接放新节点，最爽的快路径！
    if ((p = tab[i = (n - 1) & hash]) == null)
        tab[i] = newNode(hash, key, value, null);
    else {
        Node<K,V> e; K k;
        // ③ 先检查桶头节点是不是同一个 Key（先比 hash，再比 ==，最后比 equals，短路优化）
        if (p.hash == hash && ((k = p.key) == key || (key != null && key.equals(k))))
            e = p;
        // ④ 桶头已经是红黑树了，走树插入
        else if (p instanceof TreeNode)
            e = ((TreeNode<K,V>)p).putTreeVal(this, tab, hash, key, value);
        else {
            // ⑤ 普通链表：JDK 8+ 采用尾插法遍历到末尾
            for (int binCount = 0; ; ++binCount) {
                if ((e = p.next) == null) {
                    p.next = newNode(hash, key, value, null);
                    // 注意！binCount 从 0 开始，当 binCount == 7 时，加上头节点和新节点共 9 个！
                    if (binCount >= TREEIFY_THRESHOLD - 1) // 8 - 1 = 7
                        treeifyBin(tab, hash);
                    break;
                }
                if (e.hash == hash && ((k = e.key) == key || (key != null && key.equals(k))))
                    break;
                p = e;
            }
        }
        if (e != null) { // Key 已存在，覆盖旧值直接返回（不触发扩容，也不增加 modCount）
            V oldValue = e.value;
            if (!onlyIfAbsent || oldValue == null) e.value = value;
            afterNodeAccess(e);
            return oldValue;
        }
    }
    ++modCount;
    // ⑥ 先插入再判扩容！size 超过阈值 threshold (capacity * loadFactor) 才扩容
    if (++size > threshold)
        resize();
    afterNodeInsertion(evict);
    return null;
}

// treeifyBin：链表长度到阈值不一定真变树，表太小优先扩容！
final void treeifyBin(Node<K,V>[] tab, int hash) {
    int n, index; Node<K,V> e;
    if (tab == null || (n = tab.length) < MIN_TREEIFY_CAPACITY) // 64
        resize(); // 先尝试扩容把碰撞摊薄，别急着建昂贵的红黑树
    else if ((e = tab[index = (n - 1) & hash]) != null) {
        // ... 把单向链表节点替换为双向的 TreeNode，再调用 hd.treeify(tab) 转成红黑树
    }
}
```

现在你可以像源码作者一样回答三个经典灵魂拷问：

1. **为什么树化阈值偏偏是 `8`？** 这不是拍脑袋，而是**泊松分布**算出来的概率学答案！`HashMap` 源码注释里白纸黑字列出了表：在默认负载因子 `0.75` 且 `hashCode()` 均匀随机的情况下，单个桶里的节点数遵循 `λ = 0.5` 的泊松分布——出现 **8 个节点**的概率只有 **`0.00000006`（不到千万分之一）**！也就是说，正常业务几乎一辈子都不会触发树化；一旦触发，大概率是 `hashCode()` 写烂了或者遭受了恶意碰撞攻击，这时才请出红黑树兜底。
2. **为什么退化回链表的阈值是 `6`，而不是 `7` 或 `8`？** 如果设成 `8`，在节点数 `8 ↔ 9` 反复增删时，红黑树和链表会不停“来回变身”（抖动），CPU 全耗在建树拆树上了。留出 **2 的缓冲迟滞带**（`8` 升树，`6` 退链，中间态保持不动），彻底消除频繁震荡。
3. **为什么还要卡 `table.length >= 64`？** 当数组只有 `16` 或 `32` 格时，桶太少才是拥挤的主因；此时扩容一次就能把冲突拆散，成本远低于维护一堆占双倍内存的 `TreeNode`！另外要注意：**`binCount` 从 0 开始且挂新节点后才触发判断，所以是在同一个桶插入第 9 个元素时才会调用 `treeifyBin`（不是第 8 个！）**——待会实验 1 会亲眼验证！
4. **为什么负载因子 `loadFactor` 默认是 `0.75`？** 这是**时间 vs 空间**的工程权衡：`1.0` 太满，桶里碰撞链变长（查询变慢）；`0.5` 太松，一半数组空着浪费内存（还频繁扩容）；`0.75` 让泊松分布参数稳定在 `0.5` 左右，且与初始容量 `16` 相乘恰好是整数 `12`。

<DiagramSlot
  id="java-col-05-treeify-flow"
  title="HashMap 桶形态状态机：为什么必须凑齐「第 9 个节点 + 容量 ≥ 64」才树化？"
  type="状态流转图"
  goal="彻底消灭「链表到 8 个就一定转红黑树」的经典面试误区，并讲清 6~8 迟滞缓冲带"
>

- **整体布局**：从左向右画一条状态转换主线：`空桶` → `普通链表 (1~8)` → 条件菱形判断（`table.length >= 64?`）→ 分出「否：执行 `resize()` 扩容」回到链表分支与「是：转成红黑树」。
- **核心元素与标注**：
  - 节点 1→链表：插入第 9 个节点时（源码 `binCount == 7 >= 7`）触发 `treeifyBin`。
  - 判断菱形：`len < 64`（例如 16→32、32→64）走上方橙色回环箭头「优先扩容打散冲突」；`len >= 64` 走右侧绿色箭头「构建双向 `TreeNode` → `treeify` 红黑树」。
  - 红黑树→链表：画下方蓝色返程箭头，标明两条退化路径——① 扩容拆分后单桶节点数 `<= 6`（`UNTREEIFY_THRESHOLD`）；② `remove` 时树规模很小（源码检查 root/right/left/left.left 是否为 `null`）。
- **关键流向与高亮**：在 `6 ~ 8` 区间标黄底提示「迟滞防抖带：避免反复增删导致树/链疯狂来回转换」。

</DiagramSlot>

### 3.3 `resize()` 扩容神技：零重算高低位拆分

JDK 7 的 `HashMap` 扩容有两件头疼事：第一要对每个元素重新做一次 `indexFor` 定位；第二用了**头插法**迁移，导致多线程并发扩容时容易把链表拧成**环形死循环**，把 CPU 吃满 100%。

JDK 8 彻底重写了 `resize()`，改用**尾插法**保持原相对顺序，还顺手发明了一招极度性感的位运算优化（JDK 25 依然沿用）：

```java
// JDK 25: java.util.HashMap.resize（仅抽取链表拆分核心）
Node<K,V> loHead = null, loTail = null; // 低位链：留在原桶下标 j
Node<K,V> hiHead = null, hiTail = null; // 高位链：平移到新桶下标 j + oldCap
Node<K,V> next;
do {
    next = e.next;
    // 绝杀！无需重算 hash % newCap，只看 oldCap 对应的那个二进制 bit 是 0 还是 1！
    if ((e.hash & oldCap) == 0) {
        if (loTail == null) loHead = e;
        else loTail.next = e;
        loTail = e; // 尾插法：保持顺序，彻底根除 JDK 7 成环死循环
    } else {
        if (hiTail == null) hiHead = e;
        else hiTail.next = e;
        hiTail = e;
    }
} while ((e = next) != null);
if (loTail != null) { loTail.next = null; newTab[j] = loHead; }
if (hiTail != null) { hiTail.next = null; newTab[j + oldCap] = hiHead; }
```

**凭什么只看 `(e.hash & oldCap) == 0` 就行？**
拿具体数字一秒悟透：假设 `oldCap = 16`（`0b1_0000`），扩容后 `newCap = 32`。
- 扩容前算下标看的是 `hash` 的**低 4 位**（`& 0b0_1111`）。
- 扩容后算下标看的是 `hash` 的**低 5 位**（`& 0b1_1111`）——**只比原来多看左边那第 5 位（也就是 `oldCap = 0b1_0000` 这一位）！**
- 如果那一位是 **`0`**：新下标和旧下标**一模一样**（留在 `j`）；
- 如果那一位是 **`1`**：新下标就是旧下标加上 `16`（平移到 `j + oldCap`）！

<DiagramSlot
  id="java-col-06-resize-split"
  title="HashMap 扩容神技：只看 oldCap 这一位，把一条桶链零重算拆成两半"
  type="左右对比迁移图"
  goal="让读者 10 秒看懂为什么 (e.hash & oldCap) == 0 能直接决定元素去向"
>

- **整体布局**：左侧是扩容前 `oldTab`（`length=16`），重点放大桶 `[5]` 里的两个节点（`rawHash=5` 二进制 `0_0101` 和 `rawHash=21` 二进制 `1_0101`）；右侧是扩容后 `newTab`（`length=32`），重点画出桶 `[5]` 与桶 `[21]`（即 `5 + 16`）。
- **核心元素与标注**：
  - 把两个节点的低 5 位逐格写出，**用红框高亮第 5 位（权重 `16 = oldCap`）**。
  - `rawHash=5` 第 5 位是 `0` → 走绿色水平直线留在 `newTab[5]`（`loHead`）。
  - `rawHash=21` 第 5 位是 `1` → 走橙色斜下箭头移至 `newTab[21]`（`5 + 16`，`hiHead`）。
- **关键流向与高亮**：右下角附注警示气泡「JDK 8+ 尾插法消灭了头插法并发成环死循环，但 **HashMap 依然是非线程安全的**——多线程并发 put 照样会丢数据（覆盖写入）！」。

</DiagramSlot>

> **顺便记牢两个“马甲兄弟”**：
> - **`LinkedHashMap`**：继承 `HashMap`，给每个节点多了 `before`/`after` 双向链表指针，可以按**插入顺序**或**访问顺序（`accessOrder = true`）** 串联；重写 `removeEldestEntry()` 只要 6 行代码就能手搓一个 **LRU 缓存**。
> - **`HashSet`**：内部就包了一个 `HashMap`，你 `set.add(x)` 其实是在调用 `map.put(x, PRESENT)`。

## 4. `ConcurrentHashMap`：高并发下怎么既不撞车又不排长队？

把流量放大到 8 核甚至 64 核服务器，多个线程同时读写同一张表怎么办？历史上一共走过了三代方案：

1. **第 1 代（`Hashtable` / `Collections.synchronizedMap`）**：简单粗暴地在整张表门口装**一把大锁**（所有 `get`/`put`/`remove` 全部 `synchronized`）。并发一高，所有线程不管操作的是不是同一个桶，全在门口排长队，吞吐暴跌。
2. **第 2 代（JDK 7 `ConcurrentHashMap` 分段锁）**：把整张大表切成 16 个“小办公室”（`Segment`，每个继承 `ReentrantLock`）。不同 `Segment` 的线程可以并行写，锁粒度降为原来的 1/16。缺点是结构复杂、`Segment` 数量初始化后固定死不能扩容，跨段统计 `size()` 也要反复试探。
3. **第 3 代（JDK 8 ~ JDK 25 `ConcurrentHashMap`：极细粒度桶锁 + CAS + 协作扩容）**：彻底砍掉 `Segment`，回到和 `HashMap` 一样的 `Node[] table`，把锁粒度**缩小到单个桶的头节点**！

看看 **JDK 25 `ConcurrentHashMap.putVal`** 的核心干货（重点感受它的分层并发美学）：

```java
// JDK 25: java.util.concurrent.ConcurrentHashMap.putVal（精简核心路径）
for (Node<K,V>[] tab = table;;) {
    Node<K,V> f; int n, i, fh; K fk; V fv;
    if (tab == null || (n = tab.length) == 0)
        tab = initTable(); // ① 自旋 + CAS 修改 sizeCtl，保证仅一个线程初始化数组
    else if ((f = tabAt(tab, i = (n - 1) & hash)) == null) {
        // ② 桶是空的：完全不加锁！用一次 CPU 原语 CAS 原子把新节点塞进槽位
        if (casTabAt(tab, i, null, new Node<K,V>(hash, key, value)))
            break;
    }
    else if ((fh = f.hash) == MOVED) // MOVED = -1，代表该桶已迁移到新表
        // ③ 遇到正在扩容的 ForwardingNode，不干等，直接挽起袖子帮忙迁移一部分桶！
        tab = helpTransfer(tab, f);
    else {
        V oldVal = null;
        // ④ 桶非空且不在迁移：只锁住当前这一个桶的头节点 f！其他 99% 的桶完全并行！
        synchronized (f) {
            if (tabAt(tab, i) == f) { // ⑤ Double-Check：防止加锁前桶头刚被别人替换/树化
                // ... 链表尾插 / TreeBin 红黑树插入
            }
        }
        if (binCount != 0) {
            if (binCount >= TREEIFY_THRESHOLD)
                treeifyBin(tab, i);
            break;
        }
    }
}
```

这段不到 30 行的代码里藏着 4 个令人拍案叫绝的并发工程智慧：

1. **读操作全程无锁**：`Node` 的 `val` 和 `next` 都加了 `volatile` 修饰，加上读取槽位走 `Unsafe`/`VarHandle` 的 `acquire` 内存语义（`tabAt`），普通 `get()` 连一把锁都不加，多核读吞吐拉满！
2. **写空桶无锁 CAS**：第一次往空桶写数据直接 `casTabAt`，连 `synchronized` 锁膨胀的开销都省了；只有真撞到同一个桶，才只锁那个桶的头节点 `f`。
3. **多线程协同扩容（`helpTransfer`）**：以前一张大表扩容时，1 个线程干活，其他 15 个线程只能傻等；JDK 8+ 里，一旦某桶迁移完就会放一个 `hash == MOVED (-1)` 的 `ForwardingNode` 路牌（指向新表）。后续写入线程看到路牌，**直接按 `stride` 分段帮着搬迁旧桶**，真正把扩容变成多核众包工程！（`ForwardingNode` 还能把并发 `get()` 自动转发到新表上，不丢读。）
4. **高性能计数（`CounterCell`）**：为了不让 `size()` 的单个计数器变成所有线程抢着 CAS 的热点（就像在总台旁多设几个分窗口并行叫号，下一单元第 09 篇会详解 `LongAdder`），`CHM` 用 `baseCount + CounterCell[]` 分散累加，读 `size()` 时求和。
5. **为什么 `ConcurrentHashMap` 绝对不允许 `null` 键和 `null` 值？**
   这不是洁癖，而是**多线程下的致命二义性（Ambiguity）**！在单线程 `HashMap` 里，如果你 `map.get(k)` 拿到 `null`，你还可以再调用 `map.containsKey(k)` 追问一句：“到底是真没这个 Key，还是 Key 存在但 Value 故意存了 `null`？”但在并发世界里，**在你调用 `get` 返回和调用 `containsKey` 这两行代码的缝隙里，另一个线程可能已经删掉了这个 Key！** 于是你永远无法区分真伪。作者 Doug Lea 干脆从源头禁止 `null`（源码 `if (key == null || value == null) throw new NullPointerException();`）。

<DiagramSlot
  id="java-col-07-chm-evolution"
  title="ConcurrentHashMap 三代并发演进：锁粒度从「整栋楼」缩到「一个工位」"
  type="三栏演进对比图"
  goal="让读者一眼看懂 JDK 7 分段锁 vs JDK 8+ 桶头锁 + CAS + 协同扩容的性能飞跃"
>

- **整体布局**：左中右三栏并排对比：`Hashtable / synchronizedMap`（左）、`JDK 7 Segment 分段锁`（中）、`JDK 8~25 Node + CAS + synchronized`（右）。
- **核心元素与标注**：
  - 左栏：整张表外面套一个巨大的红色锁图标，标注「所有读写全串行，并发 1」。
  - 中栏：画出 4 个（代表默认 16 个）独立蓝色 `Segment` 方框，各自带一把 `ReentrantLock`，标「锁粒度 1/16，Segment 数组不可扩容，结构冗余」。
  - 右栏：底层 `Node[] table`，标出 4 种典型桶状态同时并行运作——空桶标绿「`CAS` 无锁插入」、普通桶头节点挂微型锁标「`synchronized(f)` 仅锁此桶」、红黑树桶头标 `TreeBin`、迁移中桶挂黄色路牌 `ForwardingNode(hash=-1)` 指向右侧虚线新表 `nextTable` 并标注「其他线程撞见即 `helpTransfer` 帮忙搬砖！」。
- **关键流向与高亮**：右栏顶部额外标出一条绿色穿透箭头「`get()`：依赖 `volatile val/next`，全程无锁！」。

</DiagramSlot>

## 5. 跟着我跑一遍：JDK 25 集合底层实证实验

光说不练假把式。仓库里已经准备好了两份可直接运行的 JDK 25 实验代码：
- [`labs/java/collections/HashMapTreeifyAndResizeLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/collections/HashMapTreeifyAndResizeLab.java)
- [`labs/java/collections/HashMapConcurrencyLab.java`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/java/collections/HashMapConcurrencyLab.java)

打开终端切到 [`labs/java/collections/`](https://github.com/MalteseMX/diveinto-wiki/tree/main/labs/java/collections) 目录，亲自编译并跑一遍（反射观测 `HashMap.table` 需要 `--add-opens` 放开模块访问权限）：

```powershell
javac -encoding UTF-8 HashMapTreeifyAndResizeLab.java HashMapConcurrencyLab.java
java "-Dstdout.encoding=UTF-8" --add-opens java.base/java.util=ALL-UNNAMED HashMapTreeifyAndResizeLab
java "-Dstdout.encoding=UTF-8" HashMapConcurrencyLab
```

### 5.1 实跑输出 1：亲眼抓拍“第 9 个、第 10 个只扩容，第 11 个才树化”

下面是本机 JDK 25.0.5.1 的**真实运行输出**：

```text
=== 实验 1：观测 HashMap 碰撞树化（8 不是唯一条件，还要 table.length >= 64）===
刚 new 完，table 是否为 null: true
插入第  1 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 1
插入第  2 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 2
插入第  3 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 3
插入第  4 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 4
插入第  5 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 5
插入第  6 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 6
插入第  7 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 7
插入第  8 个 -> table.length=16, bucket[10], 头节点类型=Node    , 节点数= 8
插入第  9 个 -> table.length=32, bucket[10], 头节点类型=Node    , 节点数= 9
插入第 10 个 -> table.length=64, bucket[42], 头节点类型=Node    , 节点数=10
插入第 11 个 -> table.length=64, bucket[42], 头节点类型=TreeNode, 节点数=11
插入第 12 个 -> table.length=64, bucket[42], 头节点类型=TreeNode, 节点数=12

=== 实验 2：扩容高低位拆分（oldCap = 16 -> newCap = 32）===
扩容前 len=16: 留守原桶(rawHash=5) -> 桶[5], 迁移新桶(rawHash=21) -> 桶[5]
扩容后 len=32: 留守原桶(rawHash=5) -> 桶[5] (未动), 迁移新桶(rawHash=21) -> 桶[21] (原索引 + oldCap=16)

=== 实验 3：可变 Key 篡改 hashCode 导致内存泄漏 ===
修改前 get(mk): secret-order-data
修改后 get(mk): null
修改后 map.size(): 1（数据还躺着，但再也找不到也删不掉！）
尝试 remove(mk): null, remove 后 size(): 1
```

**逐行看懂三大震撼证据**：
1. **`刚 new 完，table 是否为 null: true`**：印证了 `HashMap` 的懒初始化，首次 `put` 才分配数组。
2. **第 9、10、11 个元素的精彩三连跳**：
   - 第 8 个插入完仍是 `Node`（`binCount` 刚到 `6`）；
   - **第 9 个**插入触发 `treeifyBin`，但 `table.length` 当时是 `16 < 64`，所以它**没变树，而是先扩容成了 `32`**！
   - **第 10 个**插入再次触发 `treeifyBin`，`32 < 64`，**继续扩容成了 `64`**！顺便注意桶下标从 `bucket[10]` 跳到了 `bucket[42]`——因为 `42 = 10 + 32`（`42` 的第 6 位恰好是 `1`！）；
   - **第 11 个**插入时，`table.length == 64 >= 64` 终于凑齐，头节点瞬间变成了 **`TreeNode`**！
3. **实验 3 的“幽灵内存泄漏”**：把 `mk.code` 从 `100` 改成 `200` 后，`get(mk)` 返回 `null`，连 `remove(mk)` 都删不掉，但 `map.size()` 依然死死卡在 **`1`**！这正是线上如果把可变对象（如未重写固定哈希的实体、动态 `List`）塞进 `HashMap` 当 Key，最后拖出 OOM 的真实罪魁祸首。

### 5.2 实跑输出 2：并发写丢失更新与 `CHM` 的“假安全”陷阱

下面是 `HashMapConcurrencyLab` 在本机 JDK 25 的真实运行输出（每次运行丢数和毫秒值会略有波动）：

```text
=== 实验 1：8 线程各写入 10,000 个不同 Key（合计 80,000）===
HashMap (非线程安全)              | 预期=80000 | 实际 size=78059 | 丢失= 1941 | 异常线程=0 | 耗时= 75 ms
Collections.synchronizedMap  | 预期=80000 | 实际 size=80000 | 丢失=    0 | 异常线程=0 | 耗时= 55 ms
ConcurrentHashMap (JDK 8+)   | 预期=80000 | 实际 size=80000 | 丢失=    0 | 异常线程=0 | 耗时= 70 ms

=== 实验 2：ConcurrentHashMap 也不是万能符（复合操作竞态）===
CHM 复合操作 get+put 结果 : 50019 / 80000 (丢失 29981 次累加!)
CHM 原子操作 merge   结果 : 80000 / 80000 (丢失 0 次累加)

=== 实验 3：ConcurrentHashMap 禁止 null key/value ===
chm.put("k", null) 抛出: NullPointerException
chm.put(null, "v") 抛出: NullPointerException
```

**看清两个反直觉却价值千金的真相**：
1. **实验 1 里 `HashMap` 一个异常都没报，却悄悄吞掉了 `1,941` 条数据！** 很多新人以为“并发写 `HashMap` 报错就能发现”，其实 JDK 8+ 最隐蔽的杀伤力就是**静默数据丢失**（两个线程同时读到同一个 `p.next == null`，后写者直接覆盖前写者，加上 `++size` 非原子）。
2. **顺便别迷信微基准跑分**：这里只有 8 线程纯写不同 Key、临界区极短且含频繁字符串拼接，`synchronizedMap` 甚至因为锁粗化偏向/无额外扩容协调开销和 `CHM` 耗时接近（55ms vs 70ms）——但在真实线上“高并发读多写少、90% 读请求并行”的服务里，`synchronizedMap` 读也要排大队，而 `CHM` 全程无锁读吞吐能甩它一个数量级！
3. **实验 2 最容易在业务代码里翻车**：即使你换上了 `ConcurrentHashMap`，如果写成 `int cur = map.get("hot"); map.put("hot", cur + 1);`，照样**狂丢 `29,981` 次计数**（接近 37.5%！）。因为“读”和“写”是两次独立的线程安全操作，中间没有原子保护。**正确姿势是用单次桶锁内完成的原子方法：`merge`、`compute`、`computeIfAbsent`**（注意：**绝不要在 `computeIfAbsent` 的 lambda 里做耗时 IO 或递归修改同一个 Map 的其他键**，否则会霸占桶锁——在 JDK 8 甚至会引发死锁卡死，JDK 9~25 则已改为直接抛 `IllegalStateException` 拦截！）。

## 6. 生产环境高频踩坑与防坑铁律

| 踩坑现象 | 底层根因 | 防坑铁律 |
|---|---|---|
| 大批量往 `HashMap` 塞 10000 条数据，频繁扩容卡顿 | 默认容量 16，触发 10 次倍增搬迁 | 按 `expected / 0.75 + 1` 预估；JDK 19+ 可直接用 **`HashMap.newHashMap(expectedSize)`**，连公式都帮你算好 |
| 线上 `Map` 的 `size()` 疯涨、`remove` 删不掉 | 用可变对象当 Key，且中途修改了参与 `hashCode()` 的字段 | Key 尽量只用不可变类型（`String`、`Integer`、`record`、不可变 ID）；自定义 Key 必须同时重写 `equals` 和 `hashCode` 且字段 `final` |
| `ConcurrentHashMap` 里 `computeIfAbsent` 导致线程死锁（Java 8 常见，JDK 9+ 已修同桶递归报异常） | 回调里再次操作同桶键触发 `ReservationNode` / 锁重入冲突 | `compute*` 回调必须保持**纯内存、短小、无副作用**，严禁调 RPC/查库/再写同 Map |
| 多线程拿 `HashMap` 做局部只读缓存偶尔丢值或空指针 | 没考虑可见性与并发写覆盖 | 真只读可用 `Map.of(...)` / `Map.copyOf(...)` 创建不可变集合；要动态更新就用 `ConcurrentHashMap` |
| `Arrays.asList(...)` 或 `List.of(...)` 调用 `add/remove` 报错 | 返回的是定长视图或不可变集合，不支持结构修改 | 需要增删时包一层 `new ArrayList<>(list)` |

## 7. 选型权衡（Trade-off）与生产实战视角

| 你面对的需求 | 推荐武器 | 为什么不是别的？ |
|---|---|---|
| 单线程常规列表、高频遍历 | `ArrayList` | 连续内存 + CPU 缓存友好，几乎全面碾压 `LinkedList` |
| 队列/栈 | `ArrayDeque` | 循环数组实现，无额外 `Node` 开销，淘汰古老 `Stack` |
| 并发读极多、写极少（如白名单配置） | `CopyOnWriteArrayList` | 读零锁，代价是写复制整数组，严禁用于写多或大集合 |
| 单线程按 Key 查、允许 `null` | `HashMap` | O(1) 极致性能 |
| 记住插入顺序，或实现内存 LRU 缓存 | `LinkedHashMap` | 双向链表维持顺序，注意 LRU 要设 `accessOrder=true` 且加锁或换 Caffeine |
| 需要按键范围查询/有序遍历（如时间窗口） | `TreeMap`（单线程）/ `ConcurrentSkipListMap`（高并发） | 红黑树 / 跳表维持有序，查找 `O(log n)` |
| 高并发键值映射 | `ConcurrentHashMap` | 无锁读 + 桶头细粒度锁 + 协作扩容，注意禁 `null` |

**生产实战视角再往外看一步**：哪怕 `ConcurrentHashMap` 再快，**它也只是无界、无过期时间的 JVM 堆内内存容器！**
- 只要往里不停塞数据不清理，迟早把老年代撑爆引发 Full GC / OOM → 生产本地缓存请直接上 **`Caffeine`**（自带 W-TinyLFU 淘汰算法 + 容量上限 + 过期策略 + 防缓存击穿 `LoadingCache`）；
- 一旦服务部署成 10 台 K8s Pod，内存 Map 之间各自为政、重启就丢 → 跨节点共享状态请交给分布式缓存 **`Redis`**（见板块 04）。

## 8. 常见追问

> 下面模拟一段真实大厂从校招一路追问到进阶实战的对话。注意看回答的节奏：**先抛核心结论 → 再摆底层机制与具体数字 → 最后落到工程权衡**，而不是背定义。

**第 1 轮（校招破冰）：你平时用 `HashMap` 挺多，说说它底层怎么存数据的？为什么查起来快？**
- 流畅答法：“JDK 8 以后是**数组 + 单向链表 + 红黑树**。写入时先算 Key 的 `hashCode`，经过高 16 位右移异或扰动，再用 `(n - 1) & hash` 算出桶下标，这样正常情况下一步就能定位到桶（`O(1)`）。撞桶就尾插成链表；极端碰撞下且数组足够大时转成红黑树，把最坏查找锁在 `O(log n)`。”

**第 2 轮（追问原理）：刚才你说了两个细节——为啥容量一定要 `2` 的幂？高 16 位异或又是图啥？**
- 流畅答法：“容量是 `2` 的幂，数学上 `hash % n` 才等价于位运算 `hash & (n - 1)`，CPU 指令更快；而且扩容翻倍时只多看左边 1 个 bit，`(e.hash & oldCap) == 0` 就能决定留在原位还是平移 `oldCap`，不用全量重算。但 `n - 1` 的高位全是 `0`，不扰动的话高位特征全丢了，很容易系统性撞桶，所以用 `h ^ (h >>> 16)` 把高位特征折进低位，异或又能保持 0/1 均匀。”

**第 3 轮（抠阈值数字）：那链表长度到 8 就一定会转红黑树吗？为什么退化是 6？**
- 流畅答法：“不是一到 8 就转。源码里有**双重门槛**：一是插入第 9 个节点触发 `treeifyBin`（`binCount` 从 0 开始 `>= 7`）；二是要同时满足 `table.length >= 64`，表太小的话会先优先扩容打散冲突——我在 JDK 25 上实测过，碰撞插入第 9、10 个时只是扩容 16→32→64，第 11 个才变成 `TreeNode`。至于选 8，是因为泊松分布下 `λ=0.5` 时桶长到 8 的概率不到千万分之一，平时不会浪费双倍内存建树；退化选 6 则是为了留出迟滞缓冲带，防止在阈值边缘反复增删时树和链表抖动转换。”

**第 4 轮（并发升级）：`HashMap` 线程不安全，JDK 8 改成尾插不会死循环了，那是不是多线程就能勉强用了？真要高并发应该怎么选？**
- 流畅答法：“绝对不能。JDK 8 尾插确实消灭了头插成环死循环，但并发 `put` 照样会**静默覆盖丢数据**（我们实跑 8 线程写 8 万个不同 Key 就悄无声息丢了近两千条，且无异常）。高并发首选 `ConcurrentHashMap`，它靠 `volatile` + `tabAt` 实现**全程无锁读**，写空桶走 **CAS**，冲突桶只用 `synchronized` 锁单个桶头节点，扩容时还能多核 `helpTransfer` 协作迁移。”

**第 5 轮（生产实战压轴）：用了 `ConcurrentHashMap` 就绝对线程安全了吗？线上如果要做热点统计或本地缓存，你还会注意什么？**
- 流畅答法：“`CHM` 只保证**单次方法调用**原子。像 `get` 加 `put` 这种复合操作依然会丢失更新，必须换成 `merge`/`compute`，而且回调里绝不能做 RPC 或递归写同 Map 防死锁。同时 `CHM` 禁 `null` 是为了消除并发下 `get` 返回 `null` 到底是“不存在”还是“值为 null”的二义性。最后如果是做生产本地缓存，我不会裸用无界的 `ConcurrentHashMap`，因为没有淘汰机制早晚 OOM，而是换成 **Caffeine** 并设好容量上限与 TTL；多实例一致性状态则交给 Redis。”

---

> **下一篇衔接**：`HashMap` 里的 `Node`、`TreeNode` 到底躺在 JVM 的哪块内存里？为什么 `new` 一个空对象都要吃掉 16 个字节（而 JDK 25 开启紧凑对象头后能砍半成 8 字节）？请继续阅读 [JVM 运行时内存、类加载双亲委派与对象内存布局](/02-backend/java/07-jvm-memory-and-object-layout)。
