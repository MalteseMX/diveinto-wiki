---
title: CPython 对象模型、引用计数、分代 GC 与经典语法避坑
description: 从一个整数为什么占 28 字节出发，解剖 CPython PyObject/PyVarObject 源码、PEP 683 不朽对象、3.14+ 栈引用借用优化、循环引用分代 GC（含 3.14.5 回滚增量 GC 真相），并用 uv 实跑实验逐行验证。
---

# CPython 对象模型、引用计数、分代 GC 与经典语法避坑

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [进程、线程与协程](/01-cs-fundamentals/06-process-thread-coroutine)；若熟悉 C/Java 基本概念更佳，但零基础也能顺畅读完
> **核心内容**：
> - 为什么在 Python 里一个最普通的整数 `0` 要吃掉 **28 字节**（是 C 语言 `int` 的 7 倍），以及“一切皆对象”到底在内存里长什么样？
> - 为什么你写了 `a = 1`，它的引用计数却是离谱的 `3221225472`（`0xc0000000`），而 `sys.getrefcount(p)` 在 CPython 3.15 里竟然打印出了 `1` 而不是教科书写的 `2`？
> - CPython 靠引用计数已经能瞬间释放内存了，为什么还要多此一举做一套分代垃圾回收（GC）？`gc.get_threshold()` 为什么在 3.14/3.15 里变成了 `(2000, 10, 10)`？
> - 为什么 `def add_tag(tag, tags=[])` 会把上一个用户的标签偷偷塞进下一个用户的请求里？浅拷贝和深拷贝到底踩到了同一块内存的什么陷阱？

## 0. 没有它之前会发生什么？

如果你写过 C 语言，大概知道 `int a = 42;` 在内存里就是干干净净的 **4 个字节**——CPU 直接把数字 `42` 的二进制塞进栈上的一格小抽屉，连“它是什么类型”都不需要记录，因为编译器早就记住了。

可 Python 偏偏是一门**动态类型语言**：同一行变量名 `x`，上一秒可以装整数 `42`，下一秒可以装字符串 `"你好"`，再下一秒还能装一个函数甚至整个模块。

这就立刻引出一个根本难题：**当程序在运行时看到 `x + y`，解释器怎么知道 `x` 到底是整数还是字符串？又怎么知道这块内存什么时候再也没人用、该还给操作系统了？**

如果每申请一块内存都要程序员像 C 语言那样手动 `free()`，写 Web 业务的人每天都在制造内存泄漏和野指针崩溃；如果什么元数据都不带，运行时根本分不清一堆二进制比特是数字 `65` 还是字母 `'A'`。

CPython 给出的回答极其朴素、又影响了整个 Python 生态三十多年：**把地球上所有数据——哪怕是一个小小的 `0`、`None`、甚至函数和类本身——全都装进一个统一带标签的“标准快递盒”里，这个盒子就叫 `PyObject`。**

一句话先记住本质心法：**Python 的“变量”不是装数据的盒子，而是贴在对象盒子上的“便利贴”（指针）；引用计数记录“还有几张便利贴贴着我”，分代 GC 专门负责扫掉“互相贴着对方、但外部已经没人贴”的死循环垃圾岛。**

## 1. 一切皆对象：从 `PyObject` 结构体看透内存开销

### 1.1 第一步直觉方案：每个数据自带“身份证 + 计数器”

假设让你来设计一个动态语言解释器，你至少得在每个值前面贴两张标签：
1. **类型指针（`ob_type`）**：指向“我是 `int` 还是 `str` 还是 `list`”的说明书（`PyTypeObject`），这样 `x + y` 时才能去说明书里查该调用整数加法还是字符串拼接。
2. **引用计数（`ob_refcnt`）**：记录此刻全世界有多少个变量、列表或字典正在引用我。归零就当场销毁回收。

再加上对于字符串、列表、元组这种**长度不固定**的对象，还得再多贴第三张标签：
3. **元素个数（`ob_size`）**：告诉我里面当前装了几个元素。

这就是 CPython 源码 `Include/object.h` 里最著名的两个基石结构体（下面保留最核心字段并去掉跨平台宏杂音，便于零基础直读）：

```c
// Include/object.h（精简核心视图，64 位 CPython 标准构建）

// 1. 定长对象公共头：int、float、None、自定义对象实例等的基础（16 字节）
typedef struct _object {
    Py_ssize_t ob_refcnt;   // 8 字节：引用计数（3.12+ 高位同时编码不朽标记）
    PyTypeObject *ob_type;  // 8 字节：指向类型对象（定义该对象支持哪些方法与算子）
} PyObject;

// 2. 变长对象公共头：str、bytes、list、tuple 等需要记录长度的对象（24 字节）
typedef struct {
    PyObject ob_base;       // 16 字节：直接内嵌 PyObject，实现 C 语言里的“继承”
    Py_ssize_t ob_size;     // 8 字节：变长部分的元素个数（如 list 的 len()）
} PyVarObject;
```

> **给后端同学的直觉类比**：在 [JVM 对象内存布局](/02-backend/java/07-jvm-memory-and-object-layout) 里，Java 每个对象头有 `Mark Word` + `Klass Pointer`（默认 12~16 字节，JDK 25 启用 JEP 519 紧凑对象头可压到 8 字节）；CPython 的 `ob_refcnt` + `ob_type` 扮演的正是几乎一模一样的角色——只是 CPython 把**垃圾回收计数器直接塞进了对象头**！

<DiagramSlot
  id="py-obj-01-pyobject-layout"
  title="CPython 内存真相：定长 PyObject、变长 PyVarObject 与变量便利贴模型"
  type="内存布局图"
  goal="让零基础读者一眼看明白：为什么 int 0 占 28 字节、list 存的是指针数组，以及变量名只是引用而非值拷贝"
>

- **整体布局**：画布分上下两层。上层横向并排展示 3 个典型对象的内存格切分（从左到右按字节标注偏移）：`None`（16B）、`int 0`（28B，CPython 3.12+ `PyLongObject` 采用紧凑字段）、`list [10, "hi"]`（本体 56B+ 动态指针槽数组）；下层展示“变量栈帧（Namespace）”里的便利贴 `a` 和 `b` 同时用箭头指向同一个对象盒。
- **核心元素与标注**：
  - `None`：前 8B 标注 `ob_refcnt = 0xc0000000 (不朽)`，后 8B 标注 `ob_type -> NoneType`。
  - `int 0`：8B `ob_refcnt` + 8B `ob_type -> int` + 8B `lv_tag`（符号与 digit 数量标记）+ 4B `ob_digit[0]`（2^30 进制大数切片）= **28 字节**。
  - `list` 盒子：8B `ob_refcnt` + 8B `ob_type -> list` + 8B `ob_size = 2` + 8B `ob_item`（二级指针）+ 8B `allocated = 4`（过度分配容量）+ 其余管理字段；箭头从 `ob_item` 指向堆上另一块连续的 `PyObject*` 指针数组（第 0 格指向 `int 10` 对象，第 1 格指向 `str "hi"` 对象，第 2、3 格标注为灰色“预留空槽”）。
- **关键流向与高亮**：用醒目的对比标签标出“C 语言 `int`: 4 字节直接存值” vs “Python `int`: 28 字节堆对象 + 8 字节引用指针”，并在 `list` 指针数组下方高亮“为什么 `list` 可以混装任意类型？因为数组里存的根本不是数据本身，而是大小固定为 8 字节的地址指针！”。

</DiagramSlot>

### 1.2 跟着我跑一遍：亲眼量出每个对象的真实体重

空谈字节数没感觉，直接运行仓库里的实操脚本 [`labs/python/object-gc/01_pyobject_size_and_interning.py`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/python/object-gc/01_pyobject_size_and_interning.py)（Windows 上用 `uv run --no-project python`，macOS/Linux 可换用 `python3`）：

```bash
uv run --no-project python labs/python/object-gc/01_pyobject_size_and_interning.py
```

以下是在本机 **CPython 3.15.3** 上的真实输出：

```text
Python 3.15.3 (main, Dec 15 2026, 20:47:54) [MSC v.1952 64 bit (AMD64)]
=== 1. 基础对象与容器内存占用 (sys.getsizeof) ===
  int 0          ->  28 bytes  (type=int)
  int 1          ->  28 bytes  (type=int)
  int 2**30      ->  32 bytes  (type=int)
  int 2**60      ->  36 bytes  (type=int)
  int 2**100     ->  40 bytes  (type=int)
  float 3.14     ->  24 bytes  (type=float)
  bool True      ->  28 bytes  (type=bool)
  None           ->  16 bytes  (type=NoneType)
  str ""         ->  41 bytes  (type=str)
  str "a"        ->  42 bytes  (type=str)
  str "hello"    ->  46 bytes  (type=str)
  str "你"        ->  60 bytes  (type=str)
  list []        ->  56 bytes  (type=list)
  tuple ()       ->  48 bytes  (type=tuple)
  dict {}        ->  64 bytes  (type=dict)
  set()          -> 216 bytes  (type=set)

=== 2. list 动态数组过度分配扩容曲线 ===
  len= 0, size= 56 bytes
  len= 1, size= 88 bytes (扩容! 预留约 4 个指针槽)
  len= 5, size=120 bytes (扩容! 预留约 8 个指针槽)
  len= 9, size=184 bytes (扩容! 预留约 16 个指针槽)
  len=17, size=248 bytes (扩容! 预留约 24 个指针槽)
  len=25, size=312 bytes (扩容! 预留约 32 个指针槽)
  len=33, size=376 bytes (扩容! 预留约 40 个指针槽)

=== 3. 小整数池边界与运行期对象身份 (3.14: -5~256, 3.15: -5~1024) ===
  n=  -6: a == b -> True , a is b -> False
  n=  -5: a == b -> True , a is b -> True
  n=   0: a == b -> True , a is b -> True
  n= 256: a == b -> True , a is b -> True
  n= 257: a == b -> True , a is b -> True
  n=1024: a == b -> True , a is b -> True
  n=1025: a == b -> True , a is b -> False

=== 4. 字符串驻留 (Interning) ===
  字面量相同:         s1 is s2 -> True
  动态拼接未 intern:  s1 is s3 -> False
  手动 sys.intern 后: s1 is s4 -> True, s4 is s5 -> True
```

**逐行拆解这四组硬核证据**：

1. **为什么 Python 的整数永远不会溢出？** 看 `int 0` (28B) → `2**30` (32B) → `2**60` (36B) → `2**100` (40B)：每跨过 **30 位二进制**，就多长出一个 4 字节的 `digit` 切片！这就是 CPython 用 2³⁰ 进制数组实现的任意精度大整数。代价也显而易见：装 1 亿个整数光对象本体就是 **2.8GB**（还要再加 800MB 列表指针数组），这也是为什么科学计算必须用 NumPy 把数据拍平回连续的 C `int64` 数组。
2. **为什么 `"a"` 是 42 字节，而单个汉字 `"你"` 却是 60 字节？** Python 3 内部使用 **PEP 393 灵活字符串表示**：纯 ASCII 字符串用 1 字节/字符的 Latin-1 紧凑布局（空串头 41B + 1B = 42B）；一旦混入一个汉字（码点大于 `0xFF`），整个字符串升级成 2 字节/字符的 UCS-2（同时换用带更多元数据头的 `PyCompactUnicodeObject` 紧凑字符串结构体），哪怕只放 1 个 `"你"` 也占 60 字节。（图里的 `lv_tag` 则是 `int` 内部用来记录正负号与切片个数的标记字段。）
3. **为什么 `list.append()` 的均摊时间复杂度是 `O(1)`？** 看扩容曲线：从 0 → 1 一次性预留 **4** 个槽位，5 → **8**，9 → **16**，17 → **24**，25 → **32**……这种**过度分配（Over-allocation）** 策略让绝大多数 `append` 直接往预留空槽里填一个指针，不用每次都搬家重分配内存。（细心的读者还会注意到 `sys.getsizeof(list)` **只统计指针槽本身，不统计元素对象的大小**！）
4. **注意一个超新的 2026 版本细节——小整数池边界变了！** 很多老八股还在死背“小整数池是 `-5` 到 `256`”。我们在本机同步用 **CPython 3.14.11** 复核了一次：

```text
  3.14 n=  -6: a is b -> False
  3.14 n=  -5: a is b -> True
  3.14 n= 256: a is b -> True
  3.14 n= 257: a is b -> False
  3.14 n=1024: a is b -> False
  3.14 n=1025: a is b -> False
```

   在 **CPython 3.14 及更早版本**，小整数缓存池确实是 `[-5, 256]`；但从 **CPython 3.15** 起，它扩大到了 **`[-5, 1024]`**！这就是为什么实验里 `int(str(257))` 和 `int(str(1024))` 在 3.15 上 `a is b` 都是 `True`，直到 `1025` 才变成 `False`。顺便记牢一条铁律：**永远用 `==` 比较值是否相等，只有判断是不是同一个对象（如 `is None`）才用 `is`！** 绝对不要把业务逻辑赌在解释器的缓存边界上。
5. **字符串驻留（Interning）**：像 `"hello_world"` 这种形似标识符的字符串字面量，编译期会被放进全局驻留池复用地址；但运行期 `"".join(...)` 拼出来的动态字符串默认**不会**自动驻留，因此 `s1 is s3` 为 `False`，直到手动调用 `sys.intern()` 才会合并成同一个对象指针（在需要解析海量重复 JSON Key、日志字段名时，适当使用 `sys.intern` 可以省下可观内存）。

## 2. 内存管理深度解剖：引用计数、不朽对象与分代 GC

### 2.1 引用计数（Reference Counting）：最简单粗暴、也最及时的第一道防线

CPython 内存回收的第一主角是**引用计数**。规则简单到小学二年级就能懂：
- 新建对象赋给变量 `p = object()` → 引用计数加 1；
- 塞进列表/字典 `[p]`、`{"k": p}`、或再绑一个别名 `q = p` → 引用计数加 1；
- 变量离开作用域、被重新赋值、`del p` 或从容器移除 → 引用计数减 1；
- **一旦 `ob_refcnt` 降到 `0`，CPython 立刻当场调用类型析构函数并把内存还回去！**

对比 Java 的 JVM 追踪式 GC（垃圾往往要在堆里躺一阵子，等触发 Young GC 才批量清理），引用计数的最大优点是**实时性极强、停顿被摊平到了日常每次赋值的纳秒级**。

但问题马上来了——**如果一个对象是 `None`、`True`、`False`、`1`、`""`，全程序每秒钟要引用/释放它几千万次怎么办？**

1. **无效写内存**：明明程序结束前 `None` 永远不可能被回收，却还要反复对它的 `ob_refcnt` 做 `+1 / -1`；
2. **多核缓存风暴（Cache Line Bouncing）**：在多核 / Free-Threading（去 GIL，见下一篇 [GIL 深度剖析](/02-backend/python/05-gil-and-concurrency)）场景下，几十个 CPU 核心同时争抢修改 `None` 这同一块 64 字节缓存行里的 `ob_refcnt`，会把总线彻底堵死！

于是 **CPython 3.12（PEP 683）引入了“不朽对象（Immortal Objects）”**：给 `None`、`True`、`False`、小整数、空串等全局单例的 `ob_refcnt` 写上一个特殊高位哨兵值 **`0xC0000000`（十进制 `3221225472`）**。解释器在执行 `Py_INCREF` / `Py_DECREF` 时先看高位标记——**一旦发现是不朽对象，直接跳过，根本不去修改内存！**

更进一步，**CPython 3.13 / 3.14+ 又引入了栈引用（`_PyStackRef`）与借用加载字节码（`LOAD_FAST_BORROW`）**：以前函数每次把局部变量压入求值栈去调用别的函数，都要机械地 `+1`、返回再 `-1`；现在如果确定栈上只是“临时借用”一下，直接贴个借用标签跳过引用计数改动——配合 Free-Threading 里的**延迟引用计数（Deferred Reference Counting）**，大幅消除了局部热点变量带来的计数器抖动。

<DiagramSlot
  id="py-obj-02-refcnt-immortal"
  title="普通对象引用计数变化 vs PEP 683 不朽对象与 3.14+ 栈借用优化"
  type="左右对比图"
  goal="彻底消除读者运行 sys.getrefcount(None) 看到 3221225472、以及 3.15 看到 getrefcount(p) == 1 时的困惑"
>

- **整体布局**：画布左右分栏。左栏展示“传统模型 / 普通堆对象 `p = object()` 的引用计数生命周期”；右栏展示“CPython 3.12+ 不朽对象 `None` & 3.14+ 栈借用 `LOAD_FAST_BORROW` 路径”。
- **核心元素与标注**：
  - 左栏画出 `p = object()` → `lst = [p]` → `d = {'k': p}` → `del lst, d` → `del p`，旁边用阶梯条标注 `ob_refcnt`: `1 → 2 → 3 → 1 → 0 (立即释放)`。
  - 左栏底部补一个小框对比：“3.13 之前调用 `sys.getrefcount(p)` 会把参数 `+1` 压栈，故返回 `2`；3.14+ 编译为 `LOAD_FAST_BORROW`，借用不 `+1`，故返回 **`1`**”。
  - 右栏画 `None` 对象的 64 位 `ob_refcnt` 比特条，高亮最高两位为 `11`（即 `0xC0000000 = 3221225472`），旁边画多颗 CPU 核心同时读写，标绿字“检测到不朽标记：INCREF/DECREF 直接空操作，零缓存行抖动！”；底部加一条红字警示“老旧 C 扩展若绕过新宏硬写 `--ob_refcnt`，会把不朽对象拖下神坛引发随机崩溃！”。
- **关键流向与高亮**：左右两侧分别用灰色“频繁写内存”箭头 vs 绿色“零写入跳过”箭头形成鲜明对比。

</DiagramSlot>

### 2.2 跟着我跑一遍：亲眼验证不朽对象、`LOAD_FAST_BORROW` 与即时析构

```bash
uv run --no-project python labs/python/object-gc/02_refcount_and_immortal.py
```

本机 **CPython 3.15.3** 真实输出：

```text
Python 3.15.3 (main, Dec 15 2026, 20:47:54) [MSC v.1952 64 bit (AMD64)]
=== 1. 不朽对象 (PEP 683) 的特殊 ob_refcnt ===
  None  : refcount = 3221225472   (hex = 0xc0000000)
  True  : refcount = 3221225472   (hex = 0xc0000000)
  False : refcount = 3221225472   (hex = 0xc0000000)
  1     : refcount = 3221225472   (hex = 0xc0000000)
  ""    : refcount = 3221225472   (hex = 0xc0000000)

=== 2. 普通堆对象的引用计数变化 ===
  刚绑定变量 p 后 sys.getrefcount(p)        = 1
  直接传临时对象 sys.getrefcount(object())  = 1
  放入列表 [p] 后 sys.getrefcount(p)        = 2
  放入字典 {'k': p} 后 sys.getrefcount(p) = 3
  清空容器后 sys.getrefcount(p)             = 1

=== 3. 无循环引用时：del 瞬间触发析构 ===
  [创建] Probe(alpha)
  当前 refcount(a) = 2
  执行 del a ...
  (alpha 还活着，因为 b 还指着它)
  执行 del b ...
  [销毁] Probe(alpha) 引用归零，立刻释放！
  函数即将返回

=== 4. 字节码一瞥：3.14+ 栈引用借用优化 ===
 51           RESUME                   0

 52           LOAD_GLOBAL              1 (object + NULL)
              CALL                     0
              STORE_FAST               0 (p)

 53           LOAD_GLOBAL              2 (sys)
              LOAD_ATTR                4 (getrefcount)
              PUSH_NULL
              LOAD_FAST_BORROW         0 (p)
              CALL                     1
              RETURN_VALUE
```

**看第 4 段字节码的铁证**！`LOAD_FAST_BORROW 0 (p)` 就明晃晃躺在那里——所以第 2 段里 `刚绑定变量 p 后 sys.getrefcount(p)` 返回的不再是老教科书上写的 `2`，而是 **`1`**！如果面试官问起引用计数时你能顺嘴补上一句：“不过从 CPython 3.14/3.15 开始，因为 `LOAD_FAST_BORROW` 栈引用借用优化，实测 `sys.getrefcount(p)` 只返回 `1` 了，而 `None`/`True`/`1` 这些不朽对象更是直接锁定在 `0xc0000000`”，面试官心里立刻就会给你打上“真动手研究过底层”的标签。

同时看第 3 段：`del a` 只是撕掉了 `a` 这张便利贴，`alpha` 因为还被 `b` 指着，没有销毁；一旦 `del b` 执行完，**连函数都还没返回**，`[销毁] Probe(alpha)` 就当场触发了！

---

### 2.3 引用计数的死穴：循环引用（Reference Cycle）

引用计数这么快、这么及时，为什么 CPython 还要再搭一套**分代垃圾回收器（Cyclic GC）**？

答案是它有一个**数学上无解的盲区——孤岛循环引用**：

假设你写了两个对象 `a` 和 `b`，`a.peer = b`、`b.peer = a`。此时外部变量 `a` 和 `b` 贴着它们，两个对象的引用计数都是 `2`。接着你执行 `del a, b`，外部的所有便利贴都撕干净了，你的程序**再也永远访问不到它们**。可是因为 `a` 和 `b` 还在互相指着对方，**两个人的 `ob_refcnt` 永远停留在 `1`，永远不可能归零！**

更隐蔽的循环引用甚至不需要两个对象——一个列表自己装自己 `lst = []; lst.append(lst)`，或者一个类实例的回调属性闭包里捕获了 `self`，都会制造出永远靠引用计数回收不了的内存泄漏！

<DiagramSlot
  id="py-obj-03-cycle-and-gc"
  title="循环引用“孤岛死锁”与分代 GC 标记-清除（减法破环）三步法"
  type="状态流转图"
  goal="让读者不用背术语，一眼看懂 CPython 怎么在不知道“根集合”的情况下，单靠 gc_refs 副本减法揪出孤岛垃圾"
>

- **整体布局**：画布从左到右分 3 个阶段（① 制造孤岛 → ② 模拟剔除内部引用 → ③ 区分真活对象与孤岛回收），底部画一条“双向链表（仅串起容器对象）”贯穿三个阶段。
- **核心元素与标注**：
  - **阶段 ①（初始态）**：画一个存活的外部字典 `root_dict`（外界引用=1）→ 指向 `Node C`；旁边画互相箭头指着对方的 `Node A` 与 `Node B`（外界已 `del a, b`）。每个节点标出两个格子：`ob_refcnt` 和副本 `gc_refs`。此时 `C: ref=1, gc_refs=1`；`A: ref=1, gc_refs=1`；`B: ref=1, gc_refs=1`。
  - **阶段 ②（减法探测）**：遍历该代双向链表中每个容器的子引用，**把被指对象的 `gc_refs` 减去 1**：`A` 被 `B` 指 → `A.gc_refs` 从 `1` 变 `0`；`B` 被 `A` 指 → `B.gc_refs` 从 `1` 变 `0`；`C` 被**代外**根对象指（不在本次扫描集合里减）→ **`C.gc_refs` 仍为 `1`**！
  - **阶段 ③（可达传播与清除）**：将 `gc_refs > 0` 的 `C` 标绿“存活（reachable）”并沿它的出边递归救活它指向的所有对象；剩下仍为 `0` 的 `A` 和 `B` 标红“孤岛垃圾（unreachable）”，打破内部引用后统一回收释放内存！
- **关键流向与高亮**：底部特别标注“只有可能藏住其他对象的**容器**（`list/dict/set/tuple/class 实例/函数闭包`）才会挂入 GC 链表；纯 `int/float/str` 根本不会被 GC 扫描！”。

</DiagramSlot>

用三句话按步看懂上面的**“副本减法破环法”**：
1. **复制计数器**：给本代双向链表里所有容器建一份临时计数副本 `gc_refs = ob_refcnt`；
2. **只扣本代内部引用**：逐个扫描**当前这一代内部**容器引用了谁，每指到本代一个容器就把对方的 `gc_refs` 减 1——比如孤岛 `A`、`B` 互相指着，双方都从 `1` 被扣成 `0`；而 `Node C` 是由代外根对象 `root_dict` 指着的，这次扫描碰不到 `root_dict`，所以 `C.gc_refs` 仍保持 `1`！
3. **救活出边并收网**：把所有 `gc_refs > 0` 的对象（比如 `C`）标为“真存活”并沿它指出的边救活全部子孙；剩下的 `gc_refs == 0` 对象（`A`、`B`）就是彻底断绝外部联系的孤岛死锁，集中破环释放！

### 2.4 分代回收（Generational GC）：把 90% 的力气省在“短命对象”上

即使只扫描容器对象，如果每次分配新对象就把全内存几十万个容器全做一遍“副本减法”，程序早卡死了。

计算机科学里有一条经过几十年验证的经验铁律——**弱分代假说（Weak Generational Hypothesis）**：**绝大多数对象都是“朝生夕死”的**（比如一次 HTTP 请求里临时拼出来的 `dict`、解析出来的 JSON 列表），真正活过几轮回收还活着的老对象（比如全局配置、路由表、缓存字典），大概率还能一直活下去。

因此 CPython 把所有被追踪的容器分成**三代双向链表**：
- **第 0 代（Gen 0）**：刚出生的嫩容器。当（新分配容器数 - 释放容器数）超过阈值 `threshold[0]` 时，触发一次只扫 Gen 0 的快速回收。没死的晋升到 Gen 1。
- **第 1 代（Gen 1）**：扛过一轮的小年轻。Gen 0 每回收 `threshold[1]` 次，顺带把 Gen 1 也扫一遍；还没死的晋升到 Gen 2。
- **第 2 代（Gen 2）**：老祖宗。Gen 1 每回收 `threshold[2]` 次，执行一次全量 Full GC（停顿相对最久）。

> **2026 版本演进避坑（面试超级加分项）**：
> 1. 很多老教材写着 `gc.get_threshold()` 默认是 `(700, 10, 10)`；但在 **CPython 3.14.11 和 3.15.3** 里，默认阈值已经上调到了 **`(2000, 10, 10)`**，减少高频 GC 触发。
> 2. **一段极具戏剧性的真实历史**：Python 3.14.0 ~ 3.14.4 曾经雄心勃勃地引入了一套“两代增量式 GC（Young + Old）”，想把 Full GC 的大卡顿切片摊平；结果上线后大量生产环境反馈**循环垃圾堆积过快、内存暴涨甚至 OOM**！于是 CPython 核心团队在 **Python 3.14.5** 果断做出了罕见的**回滚决定**，恢复了经典的三代分代 GC（所以 3.14.11 与 3.15.3 看到的都是三元组 `(2000, 10, 10)`）。工程世界没有银弹——**用内存换延迟的权衡，一旦超出生产红线就会被推翻重来**。

<DiagramSlot
  id="py-obj-04-generational-gc"
  title="CPython 三代分代 GC 晋升流水线与阈值触发机制"
  type="架构拓扑图"
  goal="帮新手一次记住 Gen0 / Gen1 / Gen2 各自装着什么、什么时候触发扫描、以及对象如何晋升"
>

- **整体布局**：从左到右画三个宽度递增的泳道矩形：`Gen 0（年轻代）` → `Gen 1（中年代）` → `Gen 2（老年代）`。
- **核心元素与标注**：
  - 左侧入口箭头标注“新建容器对象（`list`/`dict`/实例）挂入 Gen 0 链表，计数器 `count[0] + 1`”。
  - `Gen 0` 上方标触发条件：“`count[0] > threshold[0]`（3.14/3.15 默认 `2000`；经典 3.13 前为 `700`）→ 仅扫 Gen 0”。底部标红出口“死亡孤岛回收”，向右箭头标绿“幸存者晋升至 Gen 1，`count[1] + 1`”。
  - `Gen 1` 上方标触发条件：“`count[1] > 10` → 扫 Gen 0 + Gen 1”。向右箭头标绿“幸存者晋升至 Gen 2，`count[2] + 1`”。
  - `Gen 2` 上方标触发条件：“`count[2] > 10` → **Full GC（扫全部三代，STW 停顿最长）**”。
- **关键流向与高亮**：右下角附一个小注释框：“注：3.14.0–3.14.4 曾尝试改为两代增量 GC，因生产内存膨胀已在 3.14.5 回滚为经典三代模型”。

</DiagramSlot>

### 2.5 跟着我跑一遍：亲眼制造循环引用并验证 `weakref` 破环

```bash
uv run --no-project python labs/python/object-gc/03_cyclic_gc_demo.py
```

真实输出如下：

```text
Python 3.15.3 (main, Dec 15 2026, 20:47:54) [MSC v.1952 64 bit (AMD64)]
=== 1. 默认 GC 阈值与当前分代计数 ===
  gc.get_threshold() = (2000, 10, 10)
  gc.get_count()     = (5, 0, 0)

=== 2. 制造循环引用：del 后引用计数不为 0，无法立刻回收 ===
  删除外部引用前: count=(8, 0, 0), refcount(a)=2
  执行 del a, b 完成！（注意上方还没有打印 __del__）
  当前 gc.get_count() = (8, 0, 0)

=== 3. 手动执行 gc.collect() 标记清除循环垃圾 ===
    [__del__] Node(A) 被回收
    [__del__] Node(B) 被回收
  gc.collect() 共回收对象数: 2
  回收后 gc.get_count() = (2, 0, 0)

=== 4. 使用 weakref 弱引用打破循环（不增加引用计数）===
  weakref 绑定后 refcount(x) = 1 (y.peer 不再算强引用)
  执行 del x, y ...
    [__del__] Node(X) 被回收
    [__del__] Node(Y) 被回收
  (无需等分代 GC，立刻完成了析构！)

=== 5. 观察容器分配推动第 0 代计数器 ===
  清空后 count=(0, 0, 0) -> 分配 500 个 dict 后 count=(502, 0, 0) (gen0 净增 502)
```

看这五步对比有多震撼：
- **第 2 段 vs 第 3 段**：`a` 和 `b` 相互指着对方，`del a, b` 后没有任何 `__del__` 执行，内存就那么悄无声息地悬在那里；只有等 `gc.collect()`（或者未来净分配突破 2000 触发自动 GC）时，才一次性揪出并回收了 `2` 个对象！
- **第 4 段**：把反向指针 `y.peer` 改成 `weakref.ref(x)`（弱引用——“我只记你的地址，不给你加引用计数，你随时可以走，我访问时 `peer()` 返回 `None` 就行”），`refcount(x)` 立马从 `2` 降回 `1`，`del x, y` 当场就把 `X` 和 `Y` 双双回收，完全不需要劳动 GC！（双向链表、缓存字典 `WeakValueDictionary`、父子节点树结构都是 `weakref` 的主场。）
- **第 5 段**：每分配 1 个 `dict` 容器，Gen 0 计数器就老老实实涨 1（多出来的 2 是 `junk` 列表本身和实验辅助开销）。

> **顺手科普：为什么早期 Python 说“定义了 `__del__` 的循环引用会永久泄漏进 `gc.garbage`”？**
> 在 Python 3.4（**PEP 442**）之前，GC 不知道该先调 `A.__del__` 还是先调 `B.__del__`，干脆怂了把它们丢进 `gc.garbage` 列表导致永久泄漏。**PEP 442 之后已经彻底修复了**：就像你刚在输出里看到的，带 `__del__` 的 `Node(A)`、`Node(B)` 照样能被安全终结并回收。只有极其罕见的“在 `__del__` 里又把 `self` 重新塞回某个全局列表复活了”才需要特殊处理。

## 3. 经典语法避坑与生产环境内存排障实战

理解了“变量是便利贴、对象在堆上、可变对象就地改”，平时面试最爱考的三大经典语法陷阱瞬间就通透了——**根本不是死记硬背的奇技淫巧，而是对象模型必然推出的物理规律！**

### 3.1 避坑一：可变默认参数（`def f(x=[])`）与浅拷贝 vs 深拷贝

先跑实验 `04_mutable_default_and_copy.py`：

```bash
uv run --no-project python labs/python/object-gc/04_mutable_default_and_copy.py
```

真实输出：

```text
Python 3.15.3 (main, Dec 15 2026, 20:47:54) [MSC v.1952 64 bit (AMD64)]
=== 1. 可变默认参数坑 (默认值在 def 定义时仅创建一次) ===
  初始 __defaults__: ([],) (id=2335851135936)
  第 1 次返回 r1 = ['python', 'fastapi']
  第 2 次返回 r2 = ['python', 'fastapi']
  r1 is r2 -> True, 最终 __defaults__ = (['python', 'fastapi'],)

=== 2. 正确写法：使用 None 作为哨兵值 ===
  第 1 次返回 s1 = ['python']
  第 2 次返回 s2 = ['fastapi']
  s1 is s2 -> False

=== 3. 浅拷贝 vs 深拷贝：嵌套容器里的共享炸弹 ===
  修改 shallow['user']='bob' 并向 shallow['roles'] 追加 'admin' 后：
    origin  = {'user': 'alice', 'roles': ['reader', 'editor', 'admin']}
    shallow = {'user': 'bob', 'roles': ['reader', 'editor', 'admin']}
    deep    = {'user': 'alice', 'roles': ['reader', 'editor']}
  外层字典是否同一对象: origin is shallow -> False
  内层 roles 是否同一对象: origin['roles'] is shallow['roles'] -> True
  内层 roles 是否同一对象: origin['roles'] is deep['roles']    -> False
```

**为什么会这样？**
- **`def` 语句本身是一条在模块加载时执行的代码！** 当 Python 读到 `def buggy_add_tag(tag, tags=[])`，它会立刻在堆上创建**唯一一个**空列表 `[]`，并挂在函数对象的 `__defaults__` 元组里。以后每次不传 `tags` 调用函数，都在反复修改**同一个**列表！放到线上 Web 服务里，就是典型的**跨用户数据串号事故**——A 用户的购物车莫名其妙出现了 B 用户的商品！
- **浅拷贝（`copy.copy`、`dict.copy()`、`lst[:]`）只新建了最外层那个盒子**，里面装着的指针全原封不动抄了一份；所以改 `shallow['user'] = 'bob'`（让外层便利贴换贴新字符串）不影响 `origin`，但 `shallow['roles'].append('admin')`（顺着指针改内层可变列表）却直接污染了 `origin['roles']`！同样原理，千万别用 `matrix = [[0] * 3] * 3` 建二维数组——改 `matrix[0][0] = 1` 会让三行的第 0 列全部变成 `1`！正确写法是 `[[0] * 3 for _ in range(3)]`。

<DiagramSlot
  id="py-obj-05-copy-and-default"
  title="可变默认参数串号事故 & 浅拷贝 vs 深拷贝内存指向图"
  type="左右对比图"
  goal="让读者一眼看穿为什么 r1 和 r2 是同一张列表、为什么 shallow 改内层列表会炸穿 origin"
>

- **整体布局**：左栏画 `buggy_add_tag.__defaults__` 指向堆上唯一列表 `[]`，两次调用分别画弧线箭头指向并就地 `.append()`，标红“A、B 两个请求共享同一个列表对象！”；右栏画 `origin`、`shallow`、`deep` 三个外层字典盒子，对比它们内部 `"roles"` 槽位指针的去向。
- **核心元素与标注**：
  - 右栏 `origin`（外层字典 A）与 `shallow`（外层字典 B）是两个独立框，但它们的 `"roles"` 指针**汇聚指向堆上同一个列表 `['reader', 'editor', 'admin']`**（标红警示“共享爆炸点！”）。
  - `deep`（外层字典 C）的 `"roles"` 指针指向**另一块全新克隆的列表 `['reader', 'editor']`**（标绿“完全隔离”）。
- **关键流向与高亮**：在 `shallow["user"] = "bob"` 处标小提示“不可变对象重新赋值只改便利贴本身，不伤 `origin`”。

</DiagramSlot>

### 3.2 避坑二：类属性误当实例属性 + 不可变/可变哈希铁律

- **类变量共享坑**：在 `class User:` 下直接写 `tags = []` 而不是写在 `__init__` 的 `self.tags = []` 里，所有 `User` 实例共享同一个列表（和默认参数坑异曲同工）。
- **为什么 `list` 和 `dict` 不能当字典 Key？** 因为字典查表靠 `hash(key)` 定位桶位；如果 Key 是可变的，塞进字典后你偷偷改了它的内容，它的哈希值变了，字典就**永远找不回这个 Key 了**！所以只有不可变对象（或自定义 `__hash__` 与 `__eq__` 一致的不可变值对象，比如 `@dataclass(frozen=True)`）才能安全放进 `dict` Key / `set`。

### 3.3 生产环境排障：Python 服务内存“越跑越大”怎么办？

线上 FastAPI / Celery 服务跑了 3 天，容器内存从 200MB 一路爬到 3.8GB 然后被 K8s `OOMKilled`，你该怎么排查？记住这套 5 步实战 SOP：

1. **先分清“真泄漏”还是“分配器未归还 OS”**：CPython 的小对象分配器（`pymalloc`，处理 ≤512 字节对象；Free-Threading 下改用 `mimalloc`）释放对象后，有时会把空闲页**留在进程内缓存备用**，不立刻 `munmap` 还给 Linux 内核。如果内存爬到某个平台期不再涨，往往是高水位缓存；如果呈线性斜坡无限上升，就是真泄漏。
2. **用 `tracemalloc` 拍两张堆快照做 Diff**：在压测前后调用 `tracemalloc.take_snapshot()`，用 `snap2.compare_to(snap1, 'lineno')` 几秒钟就能精确抓出**哪一行代码**净增了几十万个对象。
3. **抓常见的“四大真凶”**：
   - 全局 `dict` / `list` 缓存忘了设上限（误用 `@lru_cache(maxsize=None)` 而不是固定 `maxsize=1024`；或者在实例方法上加 `@lru_cache`，导致 `self` 被强引用锁死在全局缓存里永远释放不了！）；
   - 未关闭的后台日志/指标缓冲、未消费完的闭包引用；
   - **C 扩展 / NumPy / PyTorch 堆外内存泄漏**：`tracemalloc` 只看 Python 分配器，看不到 C `malloc` 泄漏，需要配合 Linux `memray`（Bloomberg 开源的神器，能同时追踪 Python 帧和 C/C++ 调用栈！）定位；
   - 大批短命进程频繁 fork 场景（如 Gunicorn `preload_app=True`）：因为 Linux **Copy-on-Write（写时复制）** 遇到 Python 每次访问对象就改 `ob_refcnt` 的老毛病，会瞬间触发父子进程物理内存页大量复制！Instagram 工程师曾专门用 `gc.freeze()` 在 `fork` 前把常驻对象移出 GC 链表（配合后来 PEP 683 不朽对象），直接省掉了数百 MB 共享内存拷贝！

<DiagramSlot
  id="py-obj-06-cow-and-oom-triage"
  title="Fork 写时复制（COW）被 ob_refcnt 击穿原理 & 内存暴涨排障决策树"
  type="架构拓扑图"
  goal="打通 生产实战视角：把对象头 ob_refcnt 与 Linux 操作系统 COW、Gunicorn 多进程部署彻底串联起来"
>

- **整体布局**：上半部分画父进程 `Gunicorn Master` `fork()` 出两个子进程 `Worker 1/2` 共享物理页，然后因为子进程“只读”了某个列表却改动了 `ob_refcnt`（以及 GC 链表指针 `gc_prev/gc_next`）而触发橙色“页分裂复制（COW）”；下半部分画 4 步排障流水线：`容器 RSS 上涨` → `平台期还是线性爬升?` → `tracemalloc 快照 Diff (Python 堆)` vs `memray (C/native 堆)` → `定位根因（无界缓存 / lru_cache 绑 self / 循环引用 / COW）`。
- **核心元素与标注**：突出标注“在 Python 3.12 之前，连读一下对象都会写脏物理内存页！`gc.freeze()` + PEP 683 不朽对象正是为此而生的工业解法”。
- **关键流向与高亮**：用绿色标出 `memray` / `tracemalloc` 工具节点，用红色标出“严禁在类方法上裸贴 `@lru_cache`（会把 `self` 永久钉死）”防坑红线。

</DiagramSlot>

## 4. 选型权衡（Trade-off）与生产实战视角

把 CPython 的对象与 GC 设计放到现代后端语言版图里横向看，一切优缺点都极其清晰：

| 维度 | CPython（引用计数 + 三代分代 GC） | Java JVM（G1 / Generational ZGC） | Go（并发三色标记 + 混合写屏障 + Green Tea GC） |
| :--- | :--- | :--- | :--- |
| **内存布局代价** | 每个 `int` 都是 28B 堆对象；无值类型（NumPy 等靠 C 绕开） | 基本类型 `int` 栈/数组仅 4B；对象头 8~16B | `int`/`struct` 默认值布局紧凑，可栈分配（逃逸分析决定） |
| **垃圾回收主力** | **引用计数（即时）** + **三代分代 GC（破环）** | 纯追踪式 GC（分代压缩/染色指针并发整理） | 纯追踪式 GC（无分代，Go 1.26+ 默认页级扫描 Green Tea GC） |
| **回收实时性** | 无环对象归零**立刻释放**，极适合文件句柄/上下文管理 | 依赖 GC 周期触发，句柄需靠 `try-with-resources` | 依赖 GC 周期触发，句柄需靠 `defer` |
| **STW 停顿特征** | 日常极平滑，但超大堆（几十 GB 容器）Gen 2 Full GC 仍会抖动 | Generational ZGC 停顿压至**亚毫秒级**（不随堆增大恶化） | 停顿通常在**百微秒~1 毫秒级** |
| **最大隐藏代价** | 每次引用改动都有 `ob_refcnt` 写开销；无 GIL 时必须引入原子/延迟引用计数 | 堆内存占用偏高，需配置 `-Xmx` 与调优参数 | 指针密集堆易受扫描压力影响（Green Tea GC 正是在攻克此点） |

**进阶实战架构判断力**：
- **什么时候不要用 Python 纯容器扛数据？** 几百万条数值/表格记录在内存里用 `list[dict]` 存放，光是对象头和指针开销就能把内存撑大 **10~20 倍**，还附带 Gen 2 GC 扫描噩梦；工程上要立刻切到 `dataclass(slots=True)`（省掉每实例一个 `__dict__`，内存直降 40%~60%！）、NumPy/Polars/Arrow 列式内存，或者把重数据服务交给 Go/Java/Rust。
- **什么时候不要盲目关掉 GC（`gc.disable()`）？** 除非你是像 Instagram 那样在严格监控下做短生命周期批处理或配合 `gc.freeze()` 管理进程共享页，否则盲目禁用 GC 只会让隐藏在 ORM、框架、闭包里的循环引用把机器慢慢憋死。

## 5. 常见追问

下面模拟一场从校招入门一路追问到进阶实战深水区的真实面试对话，看如何用原理自然串联，而不是干巴巴背词条：

**第 1 问（校招破冰）：Python 里的变量赋值 `b = a` 和 Java/C++ 有什么区别？为什么改了函数里的列表，外面的也跟着变？**
> 切入思路：先抛“便利贴模型”。Python 里一切皆堆对象（`PyObject`），变量名只是指向对象地址的引用。`b = a` 从不复制数据，只是多贴了一张便利贴。至于改函数里的列表外部也跟着变，是因为列表是可变容器，`.append()` 是顺着指针原地修改对象内部数组；如果改成 `a = a + [1]` 则是新建了列表并让局部变量改贴新对象，外部不受影响。顺带点出经典事故 `def f(x=[])`——默认值在定义期只创建一次，挂在 `__defaults__` 上被所有调用共享。

**第 2 问（校招进阶）：既然 CPython 有引用计数，对象没人用立刻就释放了，为什么还要搞一个分代 GC？**
> 切入思路：直接给反例——循环引用。`a.peer = b; b.peer = a` 后再 `del a, b`，外界再也访问不到它们，但彼此引用计数永远是 `1`，单靠引用计数永远泄漏。分代 GC 只追踪**容器对象**，通过模拟扣减“内部引用副本 `gc_refs`”揪出孤岛垃圾，再基于“大部分对象朝生夕死”的弱分代假说分成 Gen 0/1/2 三代双向链表，平时只扫年轻代避免卡顿。

**第 3 问（社招 1~3 年）：我刚刚在 Python 3.15 里敲了 `sys.getrefcount(None)` 打印出 32 亿，敲 `sys.getrefcount(p)` 打印出 1 而不是 2，这是 Bug 吗？**
> 切入思路：这是 CPython 近年最硬核的两个优化。第一，`3221225472` 就是 `0xC0000000`，代表 **PEP 683 不朽对象**（Python 3.12+ 引入），像 `None`、`True`、`False`、小整数这些全局单例永远不会被销毁，标上高位标记后 `Py_INCREF/DECREF` 直接跳过，避免多核缓存行争抢。第二，`getrefcount(p)` 返回 `1` 是因为 Python 3.14+ 在字节码层面使用了 **`LOAD_FAST_BORROW` 栈引用借用优化**，临时传参时不再机械地先 `+1` 再 `-1`。如果对方追问 GC 阈值，顺便带出 3.14/3.15 默认阈值已变为 `(2000, 10, 10)`，以及 3.14.0 尝试两代增量 GC 因内存暴涨在 3.14.5 回滚的真实演进。

**第 4 问（架构进阶）：你们线上 Python Web 服务跑几天内存一直涨，怎么排查？还有为什么 Gunicorn 开 `preload_app` 后子进程内存并没有像理论那样省很多？**
> 切入思路：先讲排查分层——看曲线（平台期是 `pymalloc/mimalloc` 未归还 OS，线性斜坡是真泄漏）；Python 堆用 `tracemalloc` 拍快照 diff 定位行号，重点查无界缓存（尤其在方法上误贴 `@lru_cache` 锁死 `self`）；C/NumPy 堆外内存用 `memray` 抓原生调用栈。再收尾 COW 深水区——Linux `fork()` 虽然号称写时复制，但老版本 CPython 哪怕只“读”一个对象也要改写它对象头里的 `ob_refcnt` 和 GC 链表指针，直接把共享内存页写脏触发页分裂；工业界正是靠 `gc.freeze()` + PEP 683 不朽对象 + 合理控制 Worker `max_requests` 滚动重启来兜底的。

---

**下一篇直达**：[GIL 全局解释器锁深度剖析（含 Python 3.13~3.15 Free-Threading）](/02-backend/python/05-gil-and-concurrency)——看看正是因为今天讲的 `ob_refcnt`，当年 CPython 才不得不套上那把著名的“全局大锁”。
