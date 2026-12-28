---
title: 现代 Python 工程化生态：uv、pytest 与 SQLAlchemy 2.0 异步 ORM
description: 彻底告别 pip 依赖地狱，掌握 Rust 驱动的极速工具 uv、pyproject.toml 与 ruff、pytest 四件套（assert/fixture/parametrize/monkeypatch），并深度剖析 SQLAlchemy 2.0 异步 MissingGreenlet 与 N+1 惨案，附纯标准库 sqlite3+unittest 实跑验证。
---

# 现代 Python 工程化生态：uv、pytest 与 SQLAlchemy 2.0 异步 ORM

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [函数进阶、生成器、装饰器、面向对象与类型注解](/02-backend/python/02-functions-decorators-oop-and-typing)
> **核心内容**：
> - 为什么老一辈 `pip install` 经常把两个项目搞到“你装新版我当场崩”？Rust 打造的 `uv` 如何用锁文件 + 硬链接缓存终结依赖地狱？
> - 现代 Python 标准工程 `pyproject.toml` 长什么样？`ruff` 为什么一个人替代了 flake8 + black + isort 三个老工具？
> - 为什么行业写测试几乎全面倒向 `pytest`？它的 `assert`、`fixture`、`parametrize`、`monkeypatch` 各自解决了什么痛点？
> - 使用 `SQLAlchemy 2.0` 异步 ORM 时，为什么随便访问一个 `user.orders` 会炸出著名的 `MissingGreenlet`，以及如何用 `selectinload` / `joinedload` 彻底消灭拖垮数据库的 **N+1 查询惨案**？

> [!NOTE] 说明：哪些代码可直接运行，哪些是工程示意？
> 本文涉及 `uv`、`ruff`、`pytest`、`SQLAlchemy 2.0`、`Pydantic v2` 等**第三方生态工具**的配置与代码片段已明确标注为 **「工程示意代码（需在独立项目中通过 `uv add` 安装对应依赖）」**；而第 5 节的实验脚本 [`labs/python/basics/03_unittest_and_sqlite_demo.py`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/python/basics/03_unittest_and_sqlite_demo.py) 完全基于 Python **纯标准库**（`sqlite3` + `unittest` + `unittest.mock`），在本机零依赖直接实跑并粘贴了真实输出！

## 0. 没有现代工程化工具链之前会多崩溃？

很多学 Python 的同学觉得自己会写语法了，一进公司接手真实微服务却当场傻眼：
1. **依赖地狱**：你在电脑全局环境 `pip install requests==2.32` 写新项目，回头一跑半年前的老项目——当场崩溃，因为老项目依赖 `requests==2.25`；更可怕的是你本地跑得好好的，部署到测试环境却报错，因为你忘记锁定**间接依赖（传递依赖）** 的版本！
2. **测试全靠 `print`**：改完一行核心计费代码，不敢直接上线，只好启动服务用 Postman 手动点 5 次接口看眼返回 JSON，结果漏改了隔壁边界分支，半夜被告警电话叫醒。
3. **异步 ORM 踩雷炸库**：用了 `FastAPI` + 异步数据库驱动，以为写了 `await session.execute(select(User))` 就万事大吉，结果一遍历 `user.orders` 要么直接抛 `MissingGreenlet` 崩溃，要么悄悄对数据库疯狂扫出 `1001` 条 SQL（1 条查用户 + 1000 条逐个查订单）！

一句话记住本章本质心法：**好工程不是“在我电脑上能跑”，而是靠「锁死环境与依赖（`uv`）+ 自动化可重复回归（`pytest`）+ 显式掌控边界与 SQL（`SQLAlchemy 2.0` + `Pydantic v2`）」，让任何新人 clone 代码后一条命令就能稳稳跑起来！**

## 1. 告别 `pip` 依赖地狱：从 `venv` → `Poetry` → `uv`

### 1.1 工具链演进：为什么 `uv` 成了现代首选？

回顾 Python 打包与依赖管理的血泪史，正好是一部不断补窟窿的进化史：
- **第一代 `pip` + `venv` + `requirements.txt`**：需要手动建虚拟环境、手动激活、手动 `pip freeze`。最大痛点是 `requirements.txt` 把你直接想装的包和它拉进来的几十个子依赖混成一锅粥；想删掉一个顶层包，它留下的孤儿依赖根本清不干净，而且依赖解析极慢、不区分开发依赖与生产依赖。
- **第二代 `Poetry` / `PDM`**：引入了标准配置文件 **`pyproject.toml`** 和真正的确定性锁文件 **`poetry.lock`**，终于分清了“我要什么”和“具体锁死什么版本”。但因为工具本身用 Python 编写，装包解析往往还是动辄几十秒，且往往还需另装 `pyenv` 来管理不同版本的 Python 解释器。
- **第三代 `uv`（Astral 出品，Rust 编写）**：直接把 **`pyenv`（Python 版本管理）+ `venv`（虚拟环境）+ `pip`（安装器）+ `poetry`（锁文件工程管理）+ `pipx`（命令行工具运行）** 合体为一个单二进制文件！依靠 Rust 并发下载、全局共享硬链接缓存和极速回溯解析器，冷热安装速度通常比 `pip` 快上 **10 ~ 100 倍**，且在本仓库实验里你早已亲眼见过 `uv run --no-project --python 3.15 python ...` 一条命令无缝切换解释器的爽感。

<DiagramSlot
  id="py-eng-01-uv-isolation-arch"
  title="uv 现代化工程架构：单二进制统一管理解释器、虚拟环境与硬链接缓存"
  type="架构拓扑图"
  goal="彻底看懂两个项目如何各用各的 Python 版本与依赖却互不污染、还不浪费双份硬盘空间"
>

- **整体布局**：顶部展示开发者的 4 条极简命令（`uv init` / `uv add` / `uv lock` / `uv run`）；中间画“项目 A”与“项目 B”两个独立隔离框；底部画“全局共享缓存池 `~/.cache/uv`”与托管 Python 解释器池。
- **核心元素与标注**：
  - 项目 A 框：包含 `pyproject.toml`（声明要 `fastapi>=0.115`）、`uv.lock`（锁死全部间接依赖的精确版本 + SHA256 哈希）、隐藏目录 `.venv/`（仅存软链/硬链指向 Python 3.14 及对应包版本）。
  - 项目 B 框：同样包含自己的 `pyproject.toml`、`uv.lock` 和 `.venv/`（指向 Python 3.15 及另一套包版本）。
  - 底部全局缓存池：画硬链接虚线箭头指向项目 A/B 的 `.venv/site-packages`——同一版本的 `pydantic` 只占一份磁盘空间！
- **关键流向与高亮**：右侧绿色对比徽章：“只要把 `pyproject.toml` + `uv.lock` 提交进 Git（`.venv/` 必须写进 `.gitignore`！），CI 和新同事执行 **`uv sync --frozen`** 就能 100% 字节级复现一模一样的运行环境！”。

</DiagramSlot>

### 1.2 现代 Python 标准工程布局（`pyproject.toml` + `ruff`）

过去一个 Python 仓库根目录要塞满 `setup.py`、`setup.cfg`、`requirements.txt`、`requirements-dev.txt`、`.flake8`、`pytest.ini`、`.isort.cfg` 七八个配置文件。今天全部收口进一个 **`pyproject.toml`**（下面为工程示意模板，需在本地新项目运行 `uv init` 使用）：

```toml
# 工程示意代码：pyproject.toml（现代标准单文件配置）
[project]
name = "order-api"
version = "0.1.0"
requires-python = ">=3.13"
dependencies = [
    "fastapi>=0.115",
    "pydantic-settings>=2.6",
    "sqlalchemy[asyncio]>=2.0",
    "asyncpg>=0.30",
]

[dependency-groups]
dev = [
    "pytest>=8.3",
    "pytest-asyncio>=0.24",
    "ruff>=0.9",
    "pyright>=1.1",
]

[tool.ruff]
line-length = 100
target-version = "py313"

[tool.ruff.lint]
select = ["E", "F", "I", "UP", "B", "ASYNC"]  # 含常见 Bug 规则 B 与异步陷阱规则 ASYNC！

[tool.pytest.ini_options]
asyncio_mode = "auto"
```

> **为什么推荐 `ruff` 顺手开启 `ASYNC` 规则？** 同样由 Rust 打造的 `ruff` 一个人干掉了老三件套（`flake8` 代码检查 + `isort` 导入排序 + `black` 自动格式化），毫秒级扫描全仓。更妙的是开启 `ASYNC` 规则后，你如果在 `async def` 协程里手滑写了阻塞调用（比如 `time.sleep` 或 `open`），它在你提交代码之前就当场红线报警！（为什么阻塞调用在异步接口里是灾难，见 [asyncio 异步事件循环底层原理](/02-backend/python/06-asyncio-and-fastapi)！）

## 2. `pytest` 自动化测试四件套：从手点 Postman 到秒级回归

相比标准库 `unittest` 需要写臃肿的 `class TestXxx(unittest.TestCase)` 和满屏 `self.assertEqual(a, b)`，`pytest` 用四招彻底征服了 Python 社区（下面为工程示意代码，需 `uv add --dev pytest`）：

1. **`assert` 重写魔法**：直接写纯原生的 `assert total == 720.0`。失败时 `pytest` 会通过 AST 重写把两边变量的值、列表差异逐项展开打印，比 `self.assertEqual` 直观十倍！
2. **`fixture` 依赖注入与 `scope` 生命周期**：把测试数据库、HTTP Client、测试用户抽成带 `@pytest.fixture` 的准备函数，测试函数只要**在形参里写上同样的名字**就自动注入！用 `yield` 一行把“前置建表”和“后置清理”写在一起，并通过 `scope`（`function` / `module` / `session`）控制开销——比如建连接池用 `session`（整个测试跑一次），每个用例的事务回滚用 `function`（用例间绝对隔离！）。
3. **`@pytest.mark.parametrize` 参数化测试**：一份测试逻辑批量灌入 10 组边界输入（空值、0、负数、超大金额），告别复制粘贴 10 个几乎一样的测试函数。
4. **`monkeypatch` 隔离外部依赖**：单元测试**绝不能真去调支付网关或外网汇率接口**！用 `monkeypatch.setattr(...)` 或 `setenv(...)` 在本用例期间临时替换函数/环境变量，测试结束后自动还原，绝不污染下一个用例。

<DiagramSlot
  id="py-eng-02-pytest-fixture-lifecycle"
  title="pytest fixture 依赖注入与 scope 生命周期（session → module → function）"
  type="时间轴并发图"
  goal="让读者一眼明白为什么重型容器/引擎放 session，而数据清理必须放 function + yield 保证用例隔离"
>

- **整体布局**：从左到右为测试会话时间轴，自上而下叠放 3 条彩色生命条：`session`（最宽，跨越全部用例）、`module`（跨越单个测试文件）、`function`（每个测试函数独立一段）。
- **核心元素与标注**：
  - `session` 轨道：左端 `启动临时测试库 / 建表结构` → 贯穿全部 `test_a`、`test_b`、`test_c` → 右端 `yield 后销毁测试库`。
  - `function` 轨道（每个用例独立）：`BEGIN 开启事务 (yield 前)` → 运行 `test_create_order`（注入 `db` + `monkeypatch`）→ `ROLLBACK 回滚脏数据 (yield 后)`！
  - 右侧用气泡标出 `parametrize` 扇出：一个 `test_discount` 自动裂变出 `(0, 0)`、`(100, 90)`、`(None, 100)` 三个独立绿点！
- **关键流向与高亮**：底部红线铁律：“任何测试之间绝不能依赖执行顺序！用例 A 改完的数据没回滚导致用例 B 失败，是最典型的脆弱测试（Flaky Test）。”

</DiagramSlot>

```python
# 工程示意代码：需要安装 pytest / pytest-asyncio
import pytest

@pytest.fixture
def fake_rate(monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setattr("app.fx.fetch_exchange_rate", lambda pair: 7.2)

@pytest.mark.parametrize("amount,expected", [(0, 0.0), (100, 720.0), (12.5, 90.0)])
def test_convert_to_cny(fake_rate, amount: float, expected: float):
    # 注：fake_rate 在函数体里虽没直接读写，但写在形参里就会告诉 pytest 先激活它的 monkeypatch 替身动作！
    assert convert_to_cny(amount, "USD/CNY") == expected
```

## 3. `SQLAlchemy 2.0` 现代异步 ORM 与两大致命惨案

### 3.1 告别 1.x 老写法：全面拥抱 `select()` + `Mapped` 类型安全

很多老教程还在教 `session.query(User).filter_by(name="alice").all()`——那是 **SQLAlchemy 1.x 遗留写法**，在异步引擎 `AsyncSession` 里根本不支持！**SQLAlchemy 2.0 现代标准**统一为三板斧（工程示意代码，需 `uv add "sqlalchemy[asyncio]" asyncpg`）：
- **声明式模型**：使用 `Mapped[int] = mapped_column(primary_key=True)`，配合 `mypy`/`pyright` 全程类型推导！
- **核心查询语法**：统一写 `stmt = select(User).where(User.active.is_(True))`，再用 `result = await session.execute(stmt)` 取回结果（`.scalars().all()` 拿到 ORM 对象列表）。
- **连接池与会话隔离**：`AsyncEngine` 全局单例（背后管理连接池，类似 Java HikariCP）；**`AsyncSession` 绝不能跨协程/跨请求共享！** 必须做到“一个请求一个 `async with AsyncSessionLocal() as session:`”，写操作结束后显式 `await session.commit()`，异常自动回滚。

<DiagramSlot
  id="py-eng-03-sqlalchemy-async-session"
  title="FastAPI + SQLAlchemy 2.0 异步会话请求链路与 MissingGreenlet 报错位置"
  type="请求时序图"
  goal="彻底打通为何异步 ORM 绝对禁止隐式懒加载（Lazy Loading），必须显式预加载关联表"
>

- **整体布局**：从左到右 4 条泳道：`HTTP 请求协程` → `AsyncSession`（每请求独立） → `AsyncEngine 连接池` → `PostgreSQL`。
- **核心元素与标注**：
  - 正常路径（绿线）：① 请求进入打开 `async with session:` → ② `await session.execute(select(User))`（异步挂起不阻塞事件循环）→ ③ 返回 `User` 对象后，`session` 内仅存 `User` 字段，**此时 `user.orders` 尚未查询**。
  - 爆炸路径（红叉）：④ 业务代码或 Pydantic 序列化突然同步读取 `user.orders`！在同步 ORM 里 SQLAlchemy 会偷偷发起一条隐藏 SQL（懒加载）；**但在 `async` 世界里，普通的属性点号访问 `.orders` 没法写 `await`！** → 当场炸出 **`MissingGreenlet: greenlet_spawn has not been called`**！
- **关键流向与高亮**：右下角绿色解法框：“① 模型里给关系配 `lazy='raise'`（把隐式查询彻底禁用，早暴露！）；② 查询时显式用 **`.options(selectinload(User.orders))`** 或 **`.options(joinedload(User.orders))`** 提前一次性拉完！”

</DiagramSlot>

> **报错名解析：为什么异步隐式懒加载会偏偏报出 `MissingGreenlet`？**
> SQLAlchemy 内部为了把“同步风格的 ORM 属性访问”和“异步 `await` 驱动”拼在一起，在底层用 `greenlet`（轻量微线程协程切换桥）搭了一座上下文桥梁。普通写法 `user.orders` 只是一个点号读取属性，没法在上面加 `await` 关键字去让出事件循环，于是走不到这座桥梁，就会直接甩出 `MissingGreenlet`！记住解法：永远禁用隐式懒加载，查询时显式预加载关联表。

### 3.2 头号性能杀手：N+1 查询惨案与两大预加载解法

就算你用的是同步驱动没有报 `MissingGreenlet`，默认懒加载一样会在上线后把数据库打死——这就是全栈面试必考的 **N+1 查询惨案**！

假设你要展示 100 位用户以及他们各自的订单列表：
- **反例（N+1）**：先发 **`1` 条** SQL `SELECT id, name FROM users` 拿到 100 个人；接着在 `for` 循环里读取 `user.orders`，ORM 默默补发了 **`100` 条** `SELECT * FROM orders WHERE user_id = ?`！总共 **`1 + N = 101` 次数据库网络往返（RTT）**。如果内网 RTT 是 1ms，光等网络就白白卡掉 100ms+，高并发下数据库 CPU 直接满载！
- **正例一：`selectinload(User.orders)`（一对多/多对多首选！）**
  - 先发 **1 条**查用户；再把这批 `user_id` 打包成 **1 条** `SELECT * FROM orders WHERE user_id IN (1, 2, ..., 100)`！总共永远只有 **`2` 条** SQL，且不会出现笛卡尔积数据膨胀！
- **正例二：`joinedload(Order.user)`（多对一/一对一首选！）**
  - 直接用一条 `LEFT JOIN` 把主表和关联表拉回来，总共 **`1` 条** SQL！但注意：如果拿 `joinedload` 去查“1 个用户挂 1000 个订单”且还要带 `LIMIT` 分页，会产生**行数膨胀（Cartesian explosion）** 并要求显式加 `.unique()` 去重，**一对多场景请优先选 `selectinload`！**

<DiagramSlot
  id="py-eng-04-nplusone-vs-selectinload"
  title="SQL 执行次数生死对比：N+1（6 次）vs selectinload IN 批量（2 次）vs joinedload（1 次）"
  type="左右对比图"
  goal="直观建立“一次往返扛回批量数据”的数据库延迟意识，分清一对多 vs 多对一预加载选型"
>

- **整体布局**：三栏横向并排对比（均查询 5 位用户及各自订单，映射第 5 节真实 `sqlite3` 实验）。
- **核心元素与标注**：
  - 左栏（红框 **`6 条 SQL = 1 + 5`**）：画 1 根“查 users”箭头 + 5 根密密麻麻排队的“逐条查 orders”串行箭头（标注：N=1000 时就是 1001 次往返！）。
  - 中栏（绿框 **`2 条 SQL · selectinload`**）：箭头① `SELECT id, name FROM users`；箭头② `SELECT user_id, amount FROM orders WHERE user_id IN (1,2,3,4,5)`。标注：**一对多首选，无行数膨胀！**
  - 右栏（蓝框 **`1 条 SQL · joinedload`**）：单根粗箭头 `LEFT JOIN orders ON u.id = o.user_id`。标注：**多对一/一对一首选，一对多需 `.unique()` 且警惕 `LIMIT` 错位！**
- **关键流向与高亮**：底部附提示：“真实生产若用户数达上万，`IN (...)` 也须配合分批分页，切勿一次把 10 万个 ID 塞进一条 `IN` 列表！”

</DiagramSlot>

```python
# 工程示意代码：SQLAlchemy 2.0 现代异步预加载模板（需安装 sqlalchemy[asyncio]）
from sqlalchemy import select
from sqlalchemy.orm import selectinload

stmt = (
    select(User)
    .where(User.active.is_(True))
    .options(selectinload(User.orders))  # 显式批量预加载，根治 MissingGreenlet 与 N+1！
    .limit(50)
)
result = await session.execute(stmt)
users = result.scalars().all()
```

### 3.3 `Pydantic v2` 数据校验与环境变量管理

还记得 [上一篇](/02-backend/python/02-functions-decorators-oop-and-typing) 强调过的铁律吗？Python 的 `typing` 注解运行期根本不校验！**`Pydantic v2`**（核心校验器 `pydantic-core` 同样是 Rust 写的！）正好补齐了系统最危险的“外部输入边界”：
- HTTP 请求 JSON 进来 → `CreateOrderReq` 自动强类型校验字段缺失、金额范围、邮箱格式，非法请求当场挡回 `422 Unprocessable Entity`；
- 响应输出 → `response_model=OrderResp` 自动过滤掉 `password_hash`、`internal_flag` 等敏感字段，防越权泄密；
- 环境变量配置 → 用 **`pydantic-settings` 的 `BaseSettings`** 把 `DATABASE_URL`、`REDIS_URL`、`JWT_SECRET` 启动时一次性读入并校验，**缺一个关键环境变量直接 Fail-Fast 拒绝启动**，而不是等到半夜有用户下单才报 `KeyError`！

<DiagramSlot
  id="py-eng-05-pydantic-config-pipeline"
  title="FastAPI + Pydantic v2 + SQLAlchemy 2.0 边界防线全景"
  type="架构拓扑图"
  goal="看懂类型注解在哪个节点真正生效：外部不可信数据过 Pydantic 校验门，核心逻辑靠静态类型，数据库靠参数化 SQL"
>

- **整体布局**：自左向右 4 个站点流水线，上方挂一条横跨全局的 `Settings (BaseSettings)` 强类型配置注入线。
- **核心元素与标注**：
  - 站点 1 **`HTTP JSON 请求`**（不可信外部输入）→ 穿过 **`Pydantic v2 Request Schema`** 安检门（Rust 校验器：拦截非法字段、类型强转/报错 422）。
  - 站点 2 **`Service 业务逻辑`**（内部可信域：使用强类型 DTO / `dataclass` + `pyright` 静态检查保障）。
  - 站点 3 **`SQLAlchemy 2.0 AsyncSession`** → 参数化绑定 SQL（`?` / `$1` 占位符，彻底隔绝 SQL 注入！）→ `PostgreSQL` / `MySQL`。
  - 站点 4 **`Pydantic v2 Response Schema`** → 自动剔除 `password_hash` 等敏感字段后序列化返回客户端。
- **关键流向与高亮**：底部标语：“绝对不要把 ORM 实体直接裸吐给前端！也绝对不要把前端传来的字典 `**payload` 直接塞进数据库模型（防 Mass Assignment 批量赋值篡改 `is_admin=True` 越权！）。”

</DiagramSlot>

## 4. 生产环境高频踩坑与排障铁律

1. **SQL 注入红线**：哪怕你觉得“这只是后台管理界面”，也**绝不允许用 f-string 拼接用户输入进 SQL**（如 `f"SELECT ... WHERE name = '{name}'"`）！一旦遇到 `"admin' OR '1'='1"`，整张表立刻被拖库！永远使用 ORM 条件或原生参数化占位符（`?` / `:name` / `$1`）。
2. **`AsyncSession` 写操作“没提交”与事务长挂起**：
   - `SQLAlchemy 2.0` 默认开启了“自动开始事务（autobegin）”，不写 `await session.commit()`，退出 `async with` 时所有 `INSERT/UPDATE` 会静默 `ROLLBACK`！
   - 反过来，也不要拿着同一个开启了事务的 `session` 去发一个耗时 5 秒的第三方 HTTP / LLM 大模型调用——那会霸占宝贵的数据库连接池槽位，几百个并发就能把 DB 连接池打枯（参见 [MySQL 架构与连接管理](/03-databases-relational/mysql/03-architecture-and-sql-flow) 与 [AI 全栈工程化](/09-enterprise-production/07-ai-fullstack-engineering)）！
3. **`expire_on_commit=False` 必配**：在异步 SQLAlchemy 里，默认 `commit()` 后会把实例所有属性标记为过期，下次你想在返回 JSON 前顺手读一下 `order.id`，它又会偷偷触发一次懒加载并当场炸出 `MissingGreenlet`！建 `async_sessionmaker(engine, expire_on_commit=False)` 是生产标配。
4. **把 `uv.lock` 忘在 `.gitignore` 里**：应用程序仓库**必须提交 `uv.lock`**！只有这样，今天测试通过的依赖树和下周线上 Docker 构建拉下来的依赖树才会一模一样（注意：Docker 构建建议用多阶段镜像 + `uv sync --frozen --no-dev`，把测试包和编译工具挡在生产镜像外）。

## 5. 跟着我跑一遍：纯标准库验证 SQL 注入、回滚、N+1 与测试模式

为了保证零第三方依赖在任何机器上都能一键复现，仓库准备了纯标准库实验脚本 [`labs/python/basics/03_unittest_and_sqlite_demo.py`](https://github.com/MalteseMX/diveinto-wiki/blob/main/labs/python/basics/03_unittest_and_sqlite_demo.py)（用内置 `sqlite3` 还原参数化防注入、事务回滚和精确 SQL 追踪计数，用内置 `unittest` + `mock.patch` 模拟 `pytest` 的准备清理、参数化和隔离 Mock 模式）：

```bash
uv run --no-project --python 3.15 python labs/python/basics/03_unittest_and_sqlite_demo.py
```

以下是在本机 **CPython 3.15.3** 上的真实输出：

```text
Python 3.15.3

=== 1. 参数化查询防 SQL 注入 ===
拼接 SQL 结果 (全部用户被拖库!): ['user_1', 'user_2', 'user_3', 'user_4', 'user_5']
参数化 ? 结果 (安全返回空!): []

=== 2. 事务原子性：中途异常 ROLLBACK ===
捕获异常 模拟扣款后写入账单失败 -> 执行 ROLLBACK
回滚后 user_1 余额: 1000

=== 3. N+1 查询惨案 vs JOIN / selectinload(IN) 统计 ===

[反例: 经典 N+1] 总 SQL 次数 = 6 | 结果示例 = [('user_1', [50, 80]), ('user_2', [120])]
  SQL#1: SELECT id, name FROM users
  SQL#2: SELECT amount FROM orders WHERE user_id = 1
  SQL#3: SELECT amount FROM orders WHERE user_id = 2
  SQL#4: SELECT amount FROM orders WHERE user_id = 3
  SQL#5: SELECT amount FROM orders WHERE user_id = 4
  SQL#6: SELECT amount FROM orders WHERE user_id = 5

[正例: 模拟 selectinload (IN 批量)] 总 SQL 次数 = 2 | 结果示例 = [('user_1', [50, 80]), ('user_2', [120])]
  SQL#1: SELECT id, name FROM users
  SQL#2: SELECT user_id, amount FROM orders WHERE user_id IN (1,2,3,4,5)

[正例: 模拟 joinedload (LEFT JOIN)] 总 SQL 次数 = 1 | 结果示例 = [('user_1', [50, 80]), ('user_2', [120])]
  SQL#1: SELECT u.id, u.name, o.amount FROM users u LEFT JOIN orders o ON u.id = o.user_id ORDER BY u.id

=== 4. 自动化测试核心模式（标准库 unittest 演示） ===
test_mock_external_rate (__main__.TestOrderService.test_mock_external_rate) ... ok
test_parametrized_queries (__main__.TestOrderService.test_parametrized_queries) ... ok

----------------------------------------------------------------------
Ran 2 tests in 0.002s

OK
测试通过: True | 用例数: 2
```

注意第 3 节 `set_trace_callback` 打印出的每一条 SQL：**同样的业务结果 `[('user_1', [50, 80]), ('user_2', [120])]`**，反例默默执行了 **6 条 SQL**（当用户增长到 1000 时就是 **1001 条**！），模拟 `selectinload` 永远只执行 **2 条**，模拟 `joinedload` 只执行 **1 条**——这就是生产里靠 SQL 日志/APM 一眼抓出性能瓶颈的真本事！

## 6. 选型权衡（Trade-off）与生产实战视角

| 场景 | 推荐选择 | 为什么不用另一方案？ |
| :--- | :--- | :--- |
| **新建 Python 后端 / AI 项目** | `uv` + `pyproject.toml` + `ruff` | 比 `pip + venv` 可复现、比 `Poetry` 快一个量级且自带解释器管理 |
| **单元测试与集成测试** | `pytest`（+ `pytest-asyncio`） | `fixture` 组合与 `assert` 诊断体验远超 `unittest` 继承样板代码 |
| **SQLAlchemy 异步预加载** | 一对多 **`selectinload`**；多对一 **`joinedload`** | `joinedload` 拉一对多会造成笛卡尔行数膨胀和分页 `LIMIT` 错位 |
| **超高吞吐纯读写 / 复杂手写 SQL 报表** | SQLAlchemy Core（`text()` 参数化）或 `asyncpg` 原生 | ORM 实例化几万个大对象有 CPU/内存损耗，热点报表直接取行记录更快 |
| **数据库选型搭配** | [PostgreSQL](/03-databases-relational/postgresql/01-why-pg-and-heap-table) + `asyncpg` + SQLAlchemy 2.0 | 现代 Python/FastAPI/AI 全栈（`pgvector`）黄金生态组合 |

**恭喜！至此你已经完成 Python 零基础到现代工程实战的全部筑基。** 接下来直接杀入三大深水区：
- [CPython 对象模型、引用计数与 GC](/02-backend/python/04-object-model-and-gc)
- [GIL 全局解释器锁深度剖析（含 3.13+ Free-Threading）](/02-backend/python/05-gil-and-concurrency)
- [asyncio 异步事件循环底层原理与 FastAPI 高并发实战](/02-backend/python/06-asyncio-and-fastapi)

## 7. 常见追问

- **第 1 问（Lv0 破冰）：“你们公司现在 Python 项目怎么管依赖和虚拟环境？为什么不用 `pip` + `requirements.txt` 了？”**
  > **自然串联回答**：`requirements.txt` 最大的硬伤是把直接依赖和传递依赖混在一起，不锁定哈希也难清理孤儿包，跨机器很容易“本地能跑、线上报错”。我们现代工程用 Rust 写的 `uv` 统一管 Python 版本、`.venv` 隔离、全局硬链接缓存和锁文件 `uv.lock`，再把代码规范收口到 `pyproject.toml` 配 `ruff`（尤其开启 `ASYNC` 规则抓阻塞）。CI 构建直接 `uv sync --frozen --no-dev`，保证字节级可复现。
- **第 2 问（Lv1 进阶）：“写 `pytest` 单测时，如果一个服务既要读数据库又要调外部第三方汇率接口，你怎么保证测试既快又稳定？”**
  > **自然串联回答**：核心是“分层隔离 + 生命周期控制”：数据库测试用 `@pytest.fixture(scope="session")` 只建一次库表结构，每个用例包一层 `function` 级 `fixture` 用 `yield` 在用例后自动 `ROLLBACK`，杜绝用例间脏数据串扰；外部 HTTP 依赖绝不发真网请求，用 `monkeypatch`（或 `unittest.mock.patch`）替身返回固定汇率，再用 `@pytest.mark.parametrize` 批量覆盖 0、负数、正常值等边界。
- **第 3 问（Lv2 实战）：“你在 FastAPI + SQLAlchemy 2.0 异步项目里遇到过 `MissingGreenlet` 报错吗？底层原因是什么？顺便聊聊 N+1 怎么治。”**
  > **自然串联回答**：遇到过，两个常见诱因：一是 `commit()` 后属性默认过期再去读，只要设 `expire_on_commit=False` 即可；二是异步下隐式懒加载访问未查询的关联属性（如 `user.orders`），因为属性访问无法 `await` 挂起 greenlet 上下文所以直接报错。解决方案是在模型配 `lazy='raise'` 尽早暴露，并在查询时显式 `.options(selectinload(User.orders))`（一对多走 2 条 SQL 避免行数膨胀）或 `joinedload`（多对一走 1 条 `LEFT JOIN`）。这也同时根治了循环读关联表引发的 `1+N` 条 SQL 往返灾难。
- **第 4 问（Lv3 安全与并发边界）：“用上 `Pydantic v2` + `SQLAlchemy 2.0` 就绝对安全了吗？高并发下还容易踩哪些架构雷？”**
  > **自然串联回答**：绝不能掉以轻心，至少还要守住三道防线：第一，严禁 f-string 拼 SQL（即使有 ORM，写原生 `text()` 时也必须用绑定参数防注入）；第二，入参和出参必须拆分独立 Pydantic Schema，防批量赋值篡改 `is_admin` 越权，也防把 `password_hash` 直接吐给前端；第三，严格控制 `AsyncSession` 的事务边界，禁止拿着未提交的 DB 事务去等几秒的外部 HTTP 或大模型流式响应，否则高并发瞬间就会把连接池占死拖垮整个数据库。
