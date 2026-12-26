"""实验 02：引用计数 (sys.getrefcount)、不朽对象 (PEP 683) 与栈借用优化"""

import dis
import sys


class Probe:
    def __init__(self, name: str) -> None:
        self.name = name
        print(f"  [创建] Probe({self.name})")

    def __del__(self) -> None:
        print(f"  [销毁] Probe({self.name}) 引用归零，立刻释放！")


def show_immortal_and_refcount() -> None:
    print("=== 1. 不朽对象 (PEP 683) 的特殊 ob_refcnt ===")
    for label, obj in [("None", None), ("True", True), ("False", False), ("1", 1), ('""', "")]:
        rc = sys.getrefcount(obj)
        print(f"  {label:<6}: refcount = {rc:<12} (hex = {hex(rc)})")

    print("\n=== 2. 普通堆对象的引用计数变化 ===")
    p = object()
    print(f"  刚绑定变量 p 后 sys.getrefcount(p)        = {sys.getrefcount(p)}")
    print(f"  直接传临时对象 sys.getrefcount(object())  = {sys.getrefcount(object())}")
    lst = [p]
    print(f"  放入列表 [p] 后 sys.getrefcount(p)        = {sys.getrefcount(p)}")
    d = {"k": p}
    print(f"  放入字典 {{'k': p}} 后 sys.getrefcount(p) = {sys.getrefcount(p)}")
    lst.clear()
    d.clear()
    print(f"  清空容器后 sys.getrefcount(p)             = {sys.getrefcount(p)}")


def show_immediate_dealloc() -> None:
    print("\n=== 3. 无循环引用时：del 瞬间触发析构 ===")
    a = Probe("alpha")
    b = a
    print(f"  当前 refcount(a) = {sys.getrefcount(a)}")
    print("  执行 del a ...")
    del a
    print("  (alpha 还活着，因为 b 还指着它)")
    print("  执行 del b ...")
    del b
    print("  函数即将返回")


def show_bytecode_hint() -> None:
    print("\n=== 4. 字节码一瞥：3.14+ 栈引用借用优化 ===")

    def f():
        p = object()
        return sys.getrefcount(p)

    dis.dis(f)


if __name__ == "__main__":
    print(f"Python {sys.version}")
    show_immortal_and_refcount()
    show_immediate_dealloc()
    show_bytecode_hint()
