"""实跑方式（在仓库根目录执行）：
    uv run --no-project --python 3.15 python labs/python/basics/02_func_decorator_oop.py

对应文章：docs/02-backend/python/00b-functions-decorators-oop-and-typing.md
"""

from contextlib import contextmanager
from dataclasses import dataclass
import functools
import sys
import tracemalloc
from typing import Protocol, runtime_checkable

print(f"Python {sys.version.split()[0]}")

print("\n=== 1. 参数传递（共享对象）、/ 与 *、*args / **kwargs ===")


def mutate_and_rebind(items: list[int], num: int) -> None:
    items.append(99)  # 原地修改传入对象，外部可见
    items = [0]       # 重新绑定形参便利贴，外部无感
    num += 1          # int 不可变，重新绑定


lst = [1, 2]
k = 10
mutate_and_rebind(lst, k)
print(f"调用后: lst={lst}, k={k}")


def create_user(user_id: int, /, name: str, *, role: str = "member", **extra) -> str:
    return f"id={user_id}, name={name}, role={role}, extra={extra}"


print(create_user(7, name="Alice", role="admin", dept="infra"))

print("\n=== 2. 闭包 LEGB、nonlocal 与循环 lambda 延迟绑定坑 ===")


def make_counter():
    count = 0

    def inc():
        nonlocal count
        count += 1
        return count

    return inc


counter = make_counter()
print(f"nonlocal 计数器: {counter()}, {counter()}, {counter()}")

bad_fns = [lambda: i for i in range(4)]
good_fns = [lambda i=i: i for i in range(4)]
print("延迟绑定踩坑 [fn() for fn in bad_fns] :", [fn() for fn in bad_fns])
print("默认参数固定 [fn() for fn in good_fns]:", [fn() for fn in good_fns])

print("\n=== 3. 生成器 yield vs list 内存占用实测 ===")
N = 200_000
tracemalloc.start()
big_list = [i * i for i in range(N)]
list_cur, list_peak = tracemalloc.get_traced_memory()
list_obj_size = sys.getsizeof(big_list)
del big_list
tracemalloc.stop()

tracemalloc.start()
big_gen = (i * i for i in range(N))
gen_cur, gen_peak = tracemalloc.get_traced_memory()
gen_obj_size = sys.getsizeof(big_gen)
first_three = [next(big_gen) for _ in range(3)]
tracemalloc.stop()

print(f"list({N}): 容器自身={list_obj_size / 1024:.1f}KB, 峰值追踪内存={list_peak / 1024 / 1024:.2f}MB")
print(f"gen ({N}): 对象自身={gen_obj_size}B, 峰值追踪内存={gen_peak / 1024:.2f}KB, 前3项={first_three}")

print("\n=== 4. 装饰器与 @functools.wraps ===")


def bad_dec(fn):
    def wrapper(*args, **kwargs):
        return fn(*args, **kwargs)

    return wrapper


def retry(max_attempts: int = 3):
    def decorator(fn):
        @functools.wraps(fn)
        def wrapper(*args, **kwargs):
            for attempt in range(1, max_attempts + 1):
                try:
                    return fn(*args, **kwargs)
                except RuntimeError as exc:
                    print(f"  第 {attempt}/{max_attempts} 次失败: {exc}")
                    if attempt == max_attempts:
                        raise

        return wrapper

    return decorator


@bad_dec
def foo_lost():
    """原始文档字符串"""


attempts = {"n": 0}


@retry(max_attempts=3)
def flaky_rpc():
    """调用不稳定下游接口"""
    attempts["n"] += 1
    if attempts["n"] < 3:
        raise RuntimeError("timeout")
    return "OK"


print(f"未加 wraps 的 __name__={foo_lost.__name__!r}, __doc__={foo_lost.__doc__!r}")
print(f"加了 wraps 的 __name__={flaky_rpc.__name__!r}, __doc__={flaky_rpc.__doc__!r}")
print("retry 返回结果:", flaky_rpc())

print("\n=== 5. 上下文管理器 with & @contextmanager ===")


class Resource:
    def __enter__(self):
        print("  [__enter__] 获取资源")
        return "conn-01"

    def __exit__(self, exc_type, exc_val, exc_tb):
        print(f"  [__exit__] 释放资源 (exc={exc_type.__name__ if exc_type else None})")
        return False  # False 表示不吞掉异常


with Resource() as conn:
    print(f"  业务使用 {conn}")


@contextmanager
def managed_tx(name: str):
    print(f"  [tx:{name}] BEGIN")
    try:
        yield name
        print(f"  [tx:{name}] COMMIT")
    except Exception:
        print(f"  [tx:{name}] ROLLBACK")
        raise


try:
    with managed_tx("pay"):
        raise ValueError("余额不足")
except ValueError as exc:
    print(f"  捕获回滚后的业务异常: {exc}")

print("\n=== 6. OOP 深解：__new__/__init__、名称改写、C3 MRO、__slots__ ===")


class Life:
    def __new__(cls, *args, **kwargs):
        print("  1. __new__ 创建空实例")
        return super().__new__(cls)

    def __init__(self, val):
        print(f"  2. __init__ 初始化 val={val}")
        self.__secret = val


obj = Life(42)
print("  双下划线名称改写后属性名:", obj._Life__secret)


class A:
    def hi(self):
        return ["A"]


class B(A):
    def hi(self):
        return ["B"] + super().hi()


class C(A):
    def hi(self):
        return ["C"] + super().hi()


class D(B, C):
    def hi(self):
        return ["D"] + super().hi()


print("菱形继承 MRO:", [cls.__name__ for cls in D.__mro__])
print("super() 调用链:", " -> ".join(D().hi()))


class RegularPoint:
    def __init__(self, x, y):
        self.x = x
        self.y = y


class SlottedPoint:
    __slots__ = ("x", "y")

    def __init__(self, x, y):
        self.x = x
        self.y = y


M = 50_000
tracemalloc.start()
reg = [RegularPoint(i, i) for i in range(M)]
_, reg_peak = tracemalloc.get_traced_memory()
del reg
tracemalloc.stop()

tracemalloc.start()
slt = [SlottedPoint(i, i) for i in range(M)]
_, slt_peak = tracemalloc.get_traced_memory()
del slt
tracemalloc.stop()

print(f"{M} 个实例内存峰值: 普通类(__dict__)={reg_peak / 1024 / 1024:.2f}MB | __slots__={slt_peak / 1024 / 1024:.2f}MB")

print("\n=== 7. typing 运行期不强检、Protocol 与 @dataclass ===")


def add(a: int, b: int) -> int:
    return a + b


print("运行期不强检 add('foo', 'bar') =", add("foo", "bar"))


@runtime_checkable
class Closable(Protocol):
    def close(self) -> None: ...


class CustomStream:
    def close(self) -> None:
        pass


print("isinstance(CustomStream(), Closable) ->", isinstance(CustomStream(), Closable))


@dataclass(frozen=True, slots=True)
class Money:
    amount_fen: int
    currency: str = "CNY"


m1 = Money(19900)
m2 = Money(19900)
print(f"dataclass: {m1}, m1==m2 -> {m1 == m2}")
try:
    m1.amount_fen = 0  # frozen=True 禁止修改
except AttributeError as exc:
    print(f"frozen dataclass 拦截修改: {type(exc).__name__}: {exc}")
