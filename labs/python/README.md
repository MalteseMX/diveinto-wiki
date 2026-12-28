# Python 深水区本地可运行实验（Labs）

本目录配套《现代全栈开发手册》板块 02 的 Python 体系三篇核心长文，全部脚本**零第三方依赖**，只用标准库即可一键复现。

### 阅读前置（建议先看对应文章再跑脚本）

1. [04 · 对象模型、引用计数与垃圾回收](./../../docs/02-backend/python/04-object-model-and-gc.md)
2. [05 · GIL 全局解释器锁、多线程真相与 Free-Threading](./../../docs/02-backend/python/05-gil-and-concurrency.md)
3. [06 · asyncio 协程与 FastAPI 并发模型](./../../docs/02-backend/python/06-asyncio-and-fastapi.md)

## 环境要求

- 推荐使用 `uv`（一款速度极快的现代 Python 包与解释器管理工具，未安装可参考 [uv 官方安装指南](https://docs.astral.sh/uv/getting-started/installation/)；如本机已有标准 `python3`，也可跳过 `uv` 直接用 `python3` 运行下面脚本）。
- 为什么命令里带 `--no-project`？因为本目录没有 `pyproject.toml` 工程配置，加上 `--no-project` 可以让 `uv` 直接借用它管理的 Python 解释器单跑脚本，免去建虚拟环境的步骤；Windows 上直接敲 `python` 常会弹出微软商店，因此推荐显式用 `uv run --no-project python` 或 `python3`。
- 仓库文章实测环境：**CPython 3.15.3**（部分版本差异已交叉验证 **CPython 3.14.11**）。

## 实验清单

### 1. 对象模型、引用计数与垃圾回收（`object-gc/`）

```bash
uv run --no-project python labs/python/object-gc/01_pyobject_size_and_interning.py
uv run --no-project python labs/python/object-gc/02_refcount_and_immortal.py
uv run --no-project python labs/python/object-gc/03_cyclic_gc_demo.py
uv run --no-project python labs/python/object-gc/04_mutable_default_and_copy.py
```

### 2. GIL 全局解释器锁与并发实测（`gil/`）

```bash
uv run --no-project python labs/python/gil/01_dis_race_condition.py
uv run --no-project python labs/python/gil/02_cpu_vs_io_benchmark.py
```

### 3. asyncio 事件循环与 FastAPI 并发模型（`asyncio/`）

```bash
uv run --no-project python labs/python/asyncio/01_yield_to_coroutine.py
uv run --no-project python labs/python/asyncio/02_blocking_vs_async_vs_thread.py
uv run --no-project python labs/python/asyncio/03_fastapi_def_vs_async_sim.py
```

> 若使用 macOS / Linux 且已安装 `python3`，也可将上述命令中的 `uv run --no-project python` 替换为 `python3`。若要对比无锁自由线程（Free-Threading）行为，可自行用 `uv run --no-project --python 3.14t python`（其中后缀 `t` 代表移除 GIL 的 `free-threaded` 编译版，需先用 `uv python install 3.14t` 安装）重跑 `gil/` 下两个脚本。
