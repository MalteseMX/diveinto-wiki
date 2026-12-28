---
title: Python 函数进阶、生成器、装饰器、面向对象与类型注解
description: 从按共享对象传递、LEGB 闭包延迟绑定大坑出发，透彻拆解 yield 生成器省内存原理、装饰器与 @functools.wraps、with 上下文管理器、C3 MRO 多继承、__slots__ 以及 typing/Protocol/dataclass，附 CPython 3.15 实跑实验。
---

# Python 函数进阶、生成器、装饰器、面向对象与类型注解

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [Python 零基础核心语法与内置容器实战](/02-backend/python/01-basics-syntax-and-containers)
> **核心内容**：
> - Python 传参到底是“值传递”还是“引用传递”？为什么函数签名里会突然冒出神秘的 `/` 和 `*`？
> - 闭包是怎么记住外层变量的（`LEGB` + `nonlocal`）？为什么循环里写的 `[lambda: i for i in range(4)]` 全都吐出了 `3`？
> - 生成器 `yield` 凭什么只用 `216 字节` 就能流式处理百万行数据？装饰器和 `with` 上下文管理器底层到底干了什么？
> - Python 面向对象里的 `__new__` vs `__init__`、多继承 `C3` MRO 线性化与 `super()` 协作、`__slots__` 省内存真相，以及 `typing` / `Protocol` / `@dataclass` 为什么是现代工程标配？

## 0. 写脚本和写工业级 Python 差在哪？

刚学会 `for` 循环和字典的同学，写出来的代码往往像一盘散落的面条：所有逻辑塞进一个大函数、一次性把 2GB 日志读进 `list` 把容器 OOM 杀掉、每个接口都手动复制粘贴一遍“打日志 + 耗时统计 + 重试 3 次”、文件打开后遇到异常忘记 `close()` 导致句柄耗尽。

而当你翻开 FastAPI、SQLAlchemy、PyTorch 这些顶级开源库的源码，你会发现它们反复在用**同一套 Python 高阶武器库**：
- 用 **生成器 `yield`** 把“一口吞爆内存”变成“细水长流管道”；
- 用 **装饰器 `@decorator`** 把横切关注点（鉴权/缓存/重试/计时）像乐高一样零入侵地贴到函数上；
- 用 **`with` 上下文管理器** 把“申请资源 → 哪怕抛异常也 100% 释放资源”焊死进语法里；
- 用 **`typing` + `Protocol` + `@dataclass`** 让原本自由放飞的动态语言拥有媲美 Go/TypeScript 的静态检查与清晰契约。

一句话先记住本章心法：**函数、类、模块在 Python 里全都是“一等公民对象”——能当参数传、能当返回值吐、能挂属性；看透了这一点，闭包、装饰器、回调和描述符就全都是同一个积木的不同拼法！**

## 1. 参数传递、签名约束与闭包 `LEGB` 大坑

### 1.1 别再吵“值传递还是引用传递”：Python 是按共享对象传递

如果你把 [上一篇的“便利贴模型”](/02-backend/python/01-basics-syntax-and-containers) 记牢了，参数传递根本不需要死背概念——它叫 **Pass-by-Object-Reference（按共享对象传递 / Pass-by-Assignment）**，本质上就是把实参的对象引用再抄一张新便利贴给形参：
- 如果函数体内**原地修改可变对象**（比如 `items.append(99)`），因为形参和实参贴着同一个 `list` 盒子，**外面看得见**！
- 如果函数体内**重新赋值形参**（比如 `items = [0]` 或 `num += 1`），那只是把函数内部那张小便利贴撕下来贴到别处，**外面毫无察觉**！

> **顺手避雷**：也正因如此，**永远不要把可变对象写成函数默认参数**（如 `def add(x, buf=[])`），因为默认参数只在 `def` 定义那一刻求值**一次**，以后每次调用共享同一个 `buf`！标准写法是 `buf: list | None = None`，函数体内再 `if buf is None: buf = []`（内存证据见 [CPython 对象模型](/02-backend/python/04-object-model-and-gc)）。

### 1.2 现代函数签名：`*args`、`**kwargs` 以及 `/` 和 `*`

- `*args` 把多余的**位置参数**打包成 `tuple`；`**kwargs` 把多余的**关键字参数**打包成 `dict`。在写通用装饰器或中间件透传参数时，`def wrapper(*args, **kwargs):` 几乎是固定模板。
- Python 3.8+ 广泛使用的 `/` 和 `*` 分隔符，则是**API 设计防手抖利器**：
  - **`/` 左边（仅位置参数）**：调用时只能按位置传（如 `create_user(7, ...)`），防止以后你改参数名把所有调用方弄崩。
  - **`*` 右边（仅关键字参数）**：调用时必须写清参数名（如 `role="admin"`），杜绝业务代码里出现让人猜不透的 `send_mail("a@b.com", True, False, 3)` 这种“神秘魔法布尔串”！

### 1.3 作用域 `LEGB` 与循环 `lambda` 延迟绑定大坑

当你在函数里读取一个变量名 `x` 时，Python 按 **`LEGB`** 顺序从近到远逐层翻找名字本：
1. **`L`（Local）**：当前函数内部。
2. **`E`（Enclosing）**：外层嵌套函数（**闭包**捕获的自由变量就住在这里的 `cell` 对象里！）。
3. **`G`（Global）**：当前 `.py` 模块顶层。
4. **`B`（Built-in）**：内置命名空间（`len`、`print`、`int` 等）。

> **经典改写坑**：读外层变量直接沿 `LEGB` 查找就行；但如果想在函数内部**重新赋值**外层变量，必须在里面显式声明 `nonlocal x`（改 `E` 层）或 `global x`（改 `G` 层），否则 Python 会直接把 `x` 当成全新的 `L` 层局部变量，并在读取时抛出经典的 **`UnboundLocalError`**！

更阴险的是**循环闭包延迟绑定（Late Binding）**：很多同学写回调注册表时写出 `[lambda: i for i in range(4)]`，以为 4 个函数分别记住 `0, 1, 2, 3`，结果调用时**全部返回 `3`！**

<DiagramSlot
  id="py-func-01-legb-closure-trap"
  title="LEGB 查找链与循环 lambda 延迟绑定惨案（为何全输出 3）"
  type="内存布局图"
  goal="让读者亲眼看到 4 个 lambda 并没有各自拍下 i 的照片，而是共同攥着同一格 cell 里不断被覆盖的 i"
>

- **整体布局**：左栏画 `LEGB` 四层同心圆查找栈（L → E → G → B，箭头标明“先找到先停止”）；右栏上下对比“延迟绑定踩坑”与“默认参数快照修复”。
- **核心元素与标注**：
  - 右上错误态：`fn0`、`fn1`、`fn2`、`fn3` 四个函数对象，全部用箭头指向**同一个循环变量格子 `i`**；循环结束时 `i` 的值已经被刷成了 **`3`**，所以之后调用任意 `fn()` 都读到 `3`！
  - 右下正确态：`lambda i=i: i` 在**每次定义 `lambda` 的瞬间**求值默认参数，把当时值拷贝绑定到每个函数自己的 `__defaults__` 元组槽位：`fn0 -> (0,)`、`fn1 -> (1,)`、`fn2 -> (2,)`、`fn3 -> (3,)`。
- **关键流向与高亮**：红字标注“闭包捕获的是**变量格子（引用）**，不是定义那一刻的值快照！”；绿字标注“用 `i=i`（或 `functools.partial`）在定义期拍下快照！”。

</DiagramSlot>

## 2. 迭代器协议与生成器 `yield`：把内存压到 216 字节

### 2.1 如果没有生成器，读 1000 万行日志会发生什么？

最笨的直觉方案是写一个函数，把处理好的结果全 `append` 进 `result = []` 再一次性 `return`。如果数据只有 100 条很爽；可要是 1000 万行日志（几 GB），**哪怕你只打算看前 3 行，内存也会当场被 `list` 撑爆，触发 K8s `OOMKilled`！**

Python 用**迭代器协议**优雅地破局：只要一个对象实现了 `__iter__()`（返回迭代器自身）和 `__next__()`（每次吐出一个元素，没了就抛 `StopIteration`），它就可以被 `for` 循环一个一个“按需拉取”，永远不用把全部数据同时放进内存。

而 **生成器（Generator）** 则是编写迭代器最极简的语法糖——你只要把函数里的 `return` 换成 **`yield`**（或把列表推导式的方括号 `[]` 换成圆括号 `()`）：
- 调用生成器函数时，函数体**一行都不会执行**，立刻返回一个极小的生成器对象（本机实测仅 **216 字节**）。
- 每次调用 `next(gen)`，函数运行到下一个 `yield` 就**冻结当前栈帧现场（所有局部变量 + 指令指针）** 并交出值；下次再 `next(gen)` 时从刚才冻结的那一行原地复活继续算！

<DiagramSlot
  id="py-func-02-generator-lazy-pipeline"
  title="一次性 list 爆内存 vs 生成器 yield 惰性流水线"
  type="左右对比图"
  goal="直观建立“先造整座山再吃”vs“要一口做一口”的惰性求值心智，顺带衔接后续 asyncio 协程"
>

- **整体布局**：上下两行横向流水线对比。上行标题“`list` 急切模式（Eager）”，下行标题“`yield` 生成器惰性模式（Lazy）”。
- **核心元素与标注**：
  - 上行：`读全部 1000 万行` → 巨大的红色内存水库 **`[全部装入 7.65MB+ / GB 级]`** → `过滤` → 另一个巨大水库 → `取前 3 条`（标注：前面 9999997 条全白算了！）。
  - 下行：`read_lines()` → `filter_err()` → `parse_json()` → `islice(..., 3)`；每次需求箭头**从右向左 pull 一条**，同一时刻内存管道里永远只躺着 **1 条数据**（右侧标注绿色标签：`gen 对象自身 216B，峰值仅 0.38KB`！）。
- **关键流向与高亮**：右下角彩蛋注释框：“记住这个‘暂停栈帧 + 恢复执行’的超能力！Python 的 **`async/await` 协程**正是从生成器 `yield` 进化而来的！”（呼应后续 `asyncio` 篇章）。

</DiagramSlot>

> **进阶连接**：顺着这条线索往下走，你在读 [asyncio 异步事件循环底层原理](/02-backend/python/06-asyncio-and-fastapi) 时会瞬间顿悟——所谓异步协程，本质上就是把“等数据”换成了“等网络 I/O”，让单线程在 `await` 处暂停栈帧、切去服务别的请求！

## 3. 装饰器（Decorator）与 `with` 上下文管理器

### 3.1 装饰器本质：零入侵“套壳函数”

假设你有 20 个调用下游微服务的函数，现在老板要求：“给所有外部调用加上超时重试 3 次 + 耗时日志，但别把业务函数改得乱七八糟。”

既然函数是一等公民，你就可以写一个**接收函数 `fn`、返回一个新函数 `wrapper` 的高阶函数**。Python 的 `@retry(max_attempts=3)` 语法糖，写成真实源码就是三层套壳函数，翻译过来纯粹就是 `flaky_rpc = retry(max_attempts=3)(flaky_rpc)`（第一对括号传配置生成装饰器，第二对括号把原函数装进去）：
```python
import functools

def retry(max_attempts: int = 3):       # 第 1 层：接收配置参数
    def decorator(fn):                  # 第 2 层：接收被装饰的原函数
        @functools.wraps(fn)
        def wrapper(*args, **kwargs):   # 第 3 层：每次真实调用时执行包装逻辑
            for _ in range(max_attempts - 1):
                try: return fn(*args, **kwargs)
                except RuntimeError: pass
            return fn(*args, **kwargs)
        return wrapper
    return decorator
```

<DiagramSlot
  id="py-func-03-decorator-wrap-flow"
  title="带参装饰器 @retry(max_attempts=3) 的调用包裹与 @functools.wraps 元信息传递"
  type="请求时序图"
  goal="彻底消灭带参三层嵌套装饰器的眩晕感：分清“定义期装配”与“运行期调用”两个阶段"
>

- **整体布局**：左右双阶段画布。左栏“定义期（import 模块时只执行一次）”，右栏“运行期（每次调用 `flaky_rpc()`）”。
- **核心元素与标注**：
  - 左栏三层拆解：`retry(max_attempts=3)` 吐出 `decorator` → `decorator(flaky_rpc)` 吐出 `wrapper` → 变量名 `flaky_rpc` 被悄悄改绑到 `wrapper`！同时画出 **`@functools.wraps(fn)`** 虚线把原函数的 `__name__`、`__doc__`、`__wrapped__` 抄到 `wrapper` 脸上。
  - 右栏洋葱调用流：调用方 → `wrapper`（前置：初始化重试计数）→ 进入原 `flaky_rpc` → 第 1、2 次抛 `RuntimeError` 被 `wrapper` 拦截重试 → 第 3 次返回 `"OK"` → 返回给调用方。
- **关键流向与高亮**：红字警示：“忘记 `@functools.wraps(fn)` 会让 `fn.__name__` 全变成 `'wrapper'`，导致日志追踪、FastAPI 路由/文档反射、pytest 诊断信息集体失明！”。

</DiagramSlot>

### 3.2 `with` 上下文管理器：告别 `try...finally` 漏关资源

手动写 `f = open(...)` + `try:` + `finally: f.close()` 既啰嗦又容易漏。`with Resource() as conn:` 背后是一份极简的协议（任何实现了以下两个魔法方法的类都是上下文管理器）：
1. **`__enter__(self)`**：进入 `with` 块时执行，返回值绑给 `as` 后面的变量 `conn`。
2. **`__exit__(self, exc_type, exc_val, exc_tb)`**：离开 `with` 块时**无论正常结束还是抛了异常，100% 会执行**。它如果返回 `False`（或 `None`），异常继续向外抛；返回 `True` 则吞掉异常（生产里极其慎用！）。

日常写业务根本不用每次都建一个类——用标准库 **`@contextlib.contextmanager`** 配合一个 `yield` 就能三行搞定：
- `yield` **之前**的代码等价于 `__enter__`（例如 `BEGIN` 开启事务）；
- `yield` **之后**正常走下去等价于 `COMMIT`；
- **`except`** 分支捕获异常执行 `ROLLBACK`，再 `raise` 原样抛出！

> **对比 Go 与 Java**：Python 的 `with`、Java 的 `try-with-resources`、Go 的 `defer`，解决的其实是同一个工程母题：**确定性资源释放**（锁、数据库连接、文件句柄、临时目录）。区别在于 `with` 是**词法块级**立刻释放，而 Go 的 `defer` 是**函数级**释放（详见 [Go 错误处理与 `defer` 陷阱](/02-backend/go/02-errors-defer-and-panic-recover)）。

## 4. 面向对象深解与现代 `typing` 工程契约

### 4.1 `__new__` vs `__init__` 与双下划线名称改写

- **`__new__(cls, ...)`**：真正的“构造函数”，负责在堆内存里分配出一个空实例并返回；单例模式、继承不可变类型（如 `int`/`str`/`tuple`）时必须重写它。
- **`__init__(self, ...)`**：其实是“初始化器”，拿到 `__new__` 造好的空实例 `self`，往上面挂属性（如 `self.name = ...`）。它**不能**返回非 `None` 值。
- **双下划线私有属性 `__secret`**：Python 没有 Java 那种编译器级强制 `private`（奉行“大家都是成年人”哲学：单下划线 `_helper` 约定内部使用）；而双下划线 `__secret` 做的其实是**名称改写（Name Mangling）**——悄悄把它改名叫 **`_类名__secret`**，初衷不是加密，而是防止子类不小心撞名覆盖父类核心字段。

### 4.2 多继承 `C3` MRO 线性化与协作式 `super()`

很多初学者以为 `super()` 就是“直接调用我写的那个父类”。**大错特错！** 在多继承（尤其是菱形继承 `D(B, C)`，而 `B`、`C` 都继承自 `A`）里，如果 `B` 和 `C` 各自硬调 `A.__init__()`，`A` 就会被初始化**两次**！

Python 用 **`C3 线性化算法`** 为每个类算出一张唯一、无重复、尊重局部顺序的查找链表 **`D.__mro__`**：`['D', 'B', 'C', 'A', 'object']`（核心直觉记住两条规则：**子类永远排在父类前面**，且严格保留括号里 `class D(B, C)` **从左到右的声明顺序**，共享祖先 `A` 顺延到所有子类后面且只留一次）。而 **`super()` 的真正含义是：“按当前实例的 `MRO` 名单，把接力棒传给下一个排队的类！”**——所以在菱形图里，`B` 里的 `super()` 调的**竟然是兄弟类 `C`**，最终 `A` 只干净地执行**一次**！

<DiagramSlot
  id="py-func-04-c3-mro-diamond"
  title="菱形继承 C3 MRO 线性化：super() 调的不是父类，而是名单里的下一位"
  type="状态流转图"
  goal="彻底看懂为何 D().hi() 的输出顺序是 D → B → C → A，且 A 不会被重复执行两次"
>

- **整体布局**：左侧画菱形继承拓扑图（顶部 `A`，中间并排 `B`、`C`，底部 `D(B, C)`）；右侧画摊平后的 C3 MRO 线性接力跑道：`D -> B -> C -> A -> object`。
- **核心元素与标注**：
  - 左侧用虚线标出常见误区：“若误写 `A.hi(self)`，会触发 D→B→A→C→A，A 被重复调两次！”。
  - 右侧用实线绿色接力箭头标注每一步 `super().hi()` 的真实跳转：`① D` → `② B` → `③ C`（特别高亮：B 的下一棒是兄弟 `C`！）→ `④ A` → 返回汇总 `['D', 'B', 'C', 'A']`。
- **关键流向与高亮**：下方附工程铁律卡片：“在业务代码里**能用组合绝不用多继承**；多继承仅建议用于轻量的 Mixin 能力拼装。”

</DiagramSlot>

### 4.3 `@property`、描述符直觉与 `__slots__` 省内存真相

- **`@property`**：让你用“读字段”的优雅语法（`user.age`）触发“方法校验”（比如拦截 `age < 0` 抛异常），以后把公开属性升级成带校验/懒计算的属性时，**完全不用改任何调用方代码**。它底层正是靠 Python 的**描述符协议（Descriptor）**（实现 `__get__` / `__set__` / `__delete__`）拦截属性访问——ORM 字段（如 SQLAlchemy `MappedColumn`）也全靠同一套机制。
- **`__slots__` 省内存神器**：默认情况下，每个 Python 实例都自带一个动态哈希字典 **`instance.__dict__`**，用来支持随时动态贴新属性（`obj.foo = 123`）。字典本身极其费内存！如果你要同时在内存里扛住几百万个坐标点/日志记录对象，在类里声明 **`__slots__ = ("x", "y")`**，CPython 就会**直接砍掉 `__dict__`**，改用像 C 结构体一样的固定槽位存字段——不仅**省下 30%~50% 实例内存**，属性读写也更快！代价则是：不能再随意动态挂未声明的属性。

<DiagramSlot
  id="py-func-05-dict-vs-slots-memory"
  title="普通实例 __dict__ 动态字典 vs __slots__ 固定槽位内存布局对比"
  type="内存布局图"
  goal="直观明白为何加一行 __slots__ 就能让 5 万个实例峰值内存从 6.11MB 骤降到 4.20MB"
>

- **整体布局**：左右对比两个 `Point(x=1, y=2)` 实例的内存块构成。
- **核心元素与标注**：
  - 左栏 `RegularPoint`：实例本体（`ob_refcnt`、`ob_type`、`__dict__` 指针）**外加**一大块堆上独立哈希表字典 `{ 'x': 1, 'y': 2 }`（标出哈希表空槽浪费和额外指针跳追）。
  - 右栏 `SlottedPoint`：`__slots__ = ("x", "y")` 直接把两个 `PyObject*` 指针槽位**内联镶嵌在实例本体尾部**（没有 `__dict__`！），紧紧凑凑，一步到位。
- **关键流向与高亮**：底部贴出本机实跑数据徽章：`50,000 个实例峰值：6.11MB → 4.20MB（节省约 31%，若字段多/空字典场景省幅更惊人）`。

</DiagramSlot>

### 4.4 现代 `typing` 类型注解、`Protocol` 与 `@dataclass`

写现代 Python（尤其是 FastAPI + Pydantic + SQLAlchemy 2.0 工程），类型注解已经不是加分项，而是**生存底线**：
- **核心认知铁律**：Python 的类型注解（`def add(a: int, b: int) -> int:`）**默认只在开发期给 IDE / `mypy` / `pyright` 做静态检查，运行期解释器根本不强检！** 实跑 `add("foo", "bar")` 照样欢快地吐出 `"foobar"`！（想要运行期真校验外部 JSON，交给 `Pydantic v2`！）
- **`Protocol`（结构化子类型 / 静态鸭子类型）**：核心意思就是 **“只要你长得像鸭子（实现了约定的方法），我就认你是鸭子”**——哪怕某各类完全没有写 `class MyFile(Closable):` 显式继承它，只要它身上有 `def close(self) -> None:`，类型检查器就认它满足 `Closable` 协议（加上 `@runtime_checkable` 还能支持 `isinstance()`）。这彻底摆脱了“为了传个测试替身非要继承一个庞大抽象基类”的笨重耦合。
- **`@dataclass(frozen=True, slots=True)`**：告别手写枯燥的 `__init__`、`__repr__`、`__eq__` 模板代码！加上 `frozen=True` 自动变成不可变值对象（防误改，还可哈希当字典键），加上 `slots=True`（3.10+）再顺手把 `__dict__` 内存省掉！

## 5. 跟着我跑一遍：CPython 3.15 实跑验证全部核心机制

直接运行仓库中的实操脚本 [`labs/python/basics/02_func_decorator_oop.py`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/python/basics/02_func_decorator_oop.py)：

```bash
uv run --no-project --python 3.15 python labs/python/basics/02_func_decorator_oop.py
```

以下是在本机 **CPython 3.15.3** 上的真实输出：

```text
Python 3.15.3

=== 1. 参数传递（共享对象）、/ 与 *、*args / **kwargs ===
调用后: lst=[1, 2, 99], k=10
id=7, name=Alice, role=admin, extra={'dept': 'infra'}

=== 2. 闭包 LEGB、nonlocal 与循环 lambda 延迟绑定坑 ===
nonlocal 计数器: 1, 2, 3
延迟绑定踩坑 [fn() for fn in bad_fns] : [3, 3, 3, 3]
默认参数固定 [fn() for fn in good_fns]: [0, 1, 2, 3]

=== 3. 生成器 yield vs list 内存占用实测 ===
list(200000): 容器自身=1586.0KB, 峰值追踪内存=7.65MB
gen (200000): 对象自身=216B, 峰值追踪内存=0.38KB, 前3项=[0, 1, 4]

=== 4. 装饰器与 @functools.wraps ===
未加 wraps 的 __name__='wrapper', __doc__=None
加了 wraps 的 __name__='flaky_rpc', __doc__='调用不稳定下游接口'
  第 1/3 次失败: timeout
  第 2/3 次失败: timeout
retry 返回结果: OK

=== 5. 上下文管理器 with & @contextmanager ===
  [__enter__] 获取资源
  业务使用 conn-01
  [__exit__] 释放资源 (exc=None)
  [tx:pay] BEGIN
  [tx:pay] ROLLBACK
  捕获回滚后的业务异常: 余额不足

=== 6. OOP 深解：__new__/__init__、名称改写、C3 MRO、__slots__ ===
  1. __new__ 创建空实例
  2. __init__ 初始化 val=42
  双下划线名称改写后属性名: 42
菱形继承 MRO: ['D', 'B', 'C', 'A', 'object']
super() 调用链: D -> B -> C -> A
50000 个实例内存峰值: 普通类(__dict__)=6.11MB | __slots__=4.20MB

=== 7. typing 运行期不强检、Protocol 与 @dataclass ===
运行期不强检 add('foo', 'bar') = foobar
isinstance(CustomStream(), Closable) -> True
dataclass: Money(amount_fen=19900, currency='CNY'), m1==m2 -> True
frozen dataclass 拦截修改: FrozenInstanceError: cannot assign to field 'amount_fen'
```

仔细品味这三组真实数据带来的震撼：
1. 生成 `200,000` 个平方数：`list` 峰值内存 **`7.65 MB`**，生成器 `gen` 峰值仅 **`0.38 KB`**（**相差超过 20,000 倍！**），如果换成 1 亿条日志流，那就是活下来和 `OOMKilled` 的生死线。
2. 忘记 `@functools.wraps` 时 `foo_lost.__name__` 当场变成 `'wrapper'`，文档字符串直接蒸发成 `None`。
3. 50,000 个仅含两个字段的坐标对象，加上 `__slots__` 后内存峰值从 **`6.11 MB` 降到 `4.20 MB`**，白省了近三分之一堆内存！

## 6. 选型权衡（Trade-off）与生产实战视角

1. **生成器不是万能的**：生成器**只能单次消费**（遍历完就空了，再 `for` 一遍什么都没有），而且不能 `len(gen)` 或 `gen[5]` 随机下标访问。如果你要多次遍历或反复按索引查小数据，老老实实转 `list`；只有大文件流、分页拉取、AI 流式输出（SSE）场景才全力上生成器！
2. **装饰器叠太多会变“调试噩梦”**：叠 5 层装饰器会让调用栈像俄罗斯套娃一样长，而且如果忘记控制重试策略（比如对**非幂等**的扣款接口乱加 `@retry`），一次网络抖动就会给用户扣 3 次款！**铁律：重试装饰器只许加在幂等读请求或带幂等键的写操作上，并配合指数退避 + 随机抖动（Jitter）。**
3. **`__slots__` 的工程代价**：用了 `__slots__` 的类默认不支持弱引用（除非显式把 `'__weakref__'` 写进槽位），也不能靠 `setattr` 动态挂载 mock 属性；所以它适合高频小数据对象（DTO、AST 节点、坐标），**不适合**强依赖动态扩展的业务实体或老旧测试框架对象。
4. **下一站衔接**：语法和面向对象武器齐备后，进入现代工程实践 [uv、pytest 与 SQLAlchemy 2.0 异步 ORM](/02-backend/python/03-uv-pytest-and-sqlalchemy)，把单文件脚本真正升级为一线大厂标准工程！

## 7. 常见追问

- **第 1 问（Lv0 破冰）：“Python 写一个重试装饰器要注意什么坑？为什么要加 `@functools.wraps`？”**
  > **自然串联回答**：装饰器本质是接收函数并返回包裹函数 `wrapper` 的高阶函数，写带参数 `@retry(max_attempts=3)` 时需要三层函数嵌套。最容易漏的坑有两个：一是忘记加 `@functools.wraps(fn)`，会导致原函数的 `__name__`、`__doc__` 和类型签名信息被替换成 `wrapper`，破坏日志、OpenAPI 文档和调试链路；二是不区分异常类型和接口幂等性，对扣款等非幂等写接口无脑重试可能引发资损。
- **第 2 问（Lv1 进阶）：“你刚说装饰器本质依赖闭包，那如果我在 `for` 循环里用闭包或 `lambda` 批量生成回调，会踩什么坑？”**
  > **自然串联回答**：经典坑是**延迟绑定**。闭包按 `LEGB` 规则捕获得到的是外层循环变量 `i` 的 `cell` 引用，而不是定义那一刻的数值快照。循环跑完时 `i` 已经停在终值，所以之后调用所有回调拿到的全是最后一个值（如 `[3, 3, 3, 3]`）。最简单的修法是用默认参数 `lambda i=i: i` 在定义期把值锁死，或者使用 `functools.partial`。
- **第 3 问（Lv2 实战）：“如果线上有一个任务要扫 50GB 的文本日志做过滤聚合，用 `list` 直接爆内存了，你打算怎么改？如果里面还用了自定义类呢？”**
  > **自然串联回答**：第一步是用 `yield` 生成器（和 `with open(...)` 流式逐行读取）替代把全文塞进 `list`，把整个链路改造成惰性 pull 管道，实测 20 万条平方数时峰值内存能从 `7.65MB` 压到 `0.38KB`——同一时刻内存里只需要留当前正在处理的那一行；第二步，如果聚合期间必须在内存保存大量轻量对象，就给数据类加上 `@dataclass(slots=True)` 或手写 `__slots__`，砍掉每个实例背着的 `__dict__` 动态哈希表，再省 30% 以上内存。
- **第 4 问（Lv3 契约与多继承）：“团队用 Python 写大项目时，类型注解到底能不能防止线上 `TypeError`？`Protocol` 和抽象基类 `ABC` 怎么选？”**
  > **自然串联回答**：`typing` 注解在标准 CPython 运行期**根本不强制校验**（实跑 `add("foo", "bar")` 照样返回 `"foobar"`），它的价值是在 CI 阶段配合 `mypy`/`pyright` 提前发现类型错配；真正面向外部不可信 JSON 的运行期校验必须交给 `Pydantic v2` 这类边界校验库。至于接口抽象，优先选 `Protocol` 做结构化子类型——类似 Go 的隐式接口，不强迫下游业务类或测试 Mock 去继承基类，耦合度低得多；只有在确实需要共享父类模板方法或运行期强制禁止实例化时，才考虑 `ABC`。
