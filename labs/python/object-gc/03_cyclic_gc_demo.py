"""实验 03：循环引用、分代 GC 触发计数与 weakref 破环"""

import gc
import sys
import weakref


class Node:
    def __init__(self, name: str) -> None:
        self.name = name
        self.peer: Node | weakref.ReferenceType[Node] | None = None

    def __del__(self) -> None:
        print(f"    [__del__] Node({self.name}) 被回收")


def demo_cycle_leak_and_collect() -> None:
    print("=== 1. 默认 GC 阈值与当前分代计数 ===")
    gc.collect()
    print(f"  gc.get_threshold() = {gc.get_threshold()}")
    print(f"  gc.get_count()     = {gc.get_count()}")

    print("\n=== 2. 制造循环引用：del 后引用计数不为 0，无法立刻回收 ===")
    a = Node("A")
    b = Node("B")
    a.peer = b
    b.peer = a
    print(f"  删除外部引用前: count={gc.get_count()}, refcount(a)={sys.getrefcount(a)}")
    del a, b
    print("  执行 del a, b 完成！（注意上方还没有打印 __del__）")
    print(f"  当前 gc.get_count() = {gc.get_count()}")

    print("\n=== 3. 手动执行 gc.collect() 标记清除循环垃圾 ===")
    collected = gc.collect()
    print(f"  gc.collect() 共回收对象数: {collected}")
    print(f"  回收后 gc.get_count() = {gc.get_count()}")


def demo_weakref_break_cycle() -> None:
    print("\n=== 4. 使用 weakref 弱引用打破循环（不增加引用计数）===")
    x = Node("X")
    y = Node("Y")
    x.peer = y
    y.peer = weakref.ref(x)
    print(f"  weakref 绑定后 refcount(x) = {sys.getrefcount(x)} (y.peer 不再算强引用)")
    print("  执行 del x, y ...")
    del x, y
    print("  (无需等分代 GC，立刻完成了析构！)")


def demo_gc_trigger_by_alloc() -> None:
    print("\n=== 5. 观察容器分配推动第 0 代计数器 ===")
    gc.collect()
    c0 = gc.get_count()
    junk = []
    for _ in range(500):
        junk.append({})
    c1 = gc.get_count()
    print(f"  清空后 count={c0} -> 分配 500 个 dict 后 count={c1} (gen0 净增 {c1[0] - c0[0]})")


if __name__ == "__main__":
    print(f"Python {sys.version}")
    demo_cycle_leak_and_collect()
    demo_weakref_break_cycle()
    demo_gc_trigger_by_alloc()
