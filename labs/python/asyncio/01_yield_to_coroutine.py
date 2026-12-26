"""实验 01：从生成器 yield 到 async/await 协程对象的演进本质"""

import inspect
import sys


def gen_worker():
    print("  [生成器] 第 1 步开始，准备暂停")
    x = yield "等待 I/O"
    print(f"  [生成器] 收到恢复值 x={x}，继续收尾")
    return "gen_done"


async def coro_worker():
    print("  [协程]   开始执行直到 return")
    return "coro_done"


def main() -> None:
    print(f"Python {sys.version}")

    print("\n=== 1. 生成器的暂停与恢复 ===")
    g = gen_worker()
    print(f"  调用 gen_worker() 后返回: {type(g)} (函数体尚未运行)")
    yielded = next(g)
    print(f"  第 1 次 next(g) 暂停产出: {yielded!r}")
    try:
        g.send("来自内核的数据")
    except StopIteration as exc:
        print(f"  第 2 次 send() 结束，返回值藏在 StopIteration.value = {exc.value!r}")

    print("\n=== 2. async def 函数的真实返回值 ===")
    print(f"  iscoroutinefunction(coro_worker) = {inspect.iscoroutinefunction(coro_worker)}")
    coro = coro_worker()
    print(f"  调用 coro_worker() 后返回: {type(coro)} (iscoroutine={inspect.iscoroutine(coro)})")
    print("  (注意：直到此刻，coro_worker 函数体一行都还没执行！)")
    try:
        coro.send(None)
    except StopIteration as exc:
        print(f"  事件循环驱动 coro.send(None) 后拿到返回值: {exc.value!r}")


if __name__ == "__main__":
    main()
