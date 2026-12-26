"""实验 01：dis 拆解 x += 1 字节码 + 复现“有 GIL 依然丢失更新”的竞态事故"""

import dis
import sys
import threading
import time

shared_counter = 0
locked_counter = 0
lock = threading.Lock()


def inc_global() -> None:
    global shared_counter
    shared_counter += 1


def compute_delta() -> int:
    """模拟读-算-写之间的纯 Python 计算逻辑（不涉及任何 I/O）"""
    s = 0
    for i in range(200):
        s += i
    return 1


def show_bytecode() -> None:
    print("=== 1. 反编译 inc_global() 字节码 ===")
    dis.dis(inc_global)


def race_tight_loop(n: int) -> None:
    """场景 A：紧循环里的单行 += 1（中间无函数调用、无 I/O）"""
    global shared_counter
    for _ in range(n):
        shared_counter += 1


def race_with_call(n: int) -> None:
    """场景 B：读-算-写之间夹带普通纯 Python 函数调用（无任何 I/O）"""
    global shared_counter
    for _ in range(n):
        shared_counter = shared_counter + compute_delta()


def race_with_gil_yield(n: int) -> None:
    """场景 C：读-改-写中间夹带一次主动让出 GIL（模拟日志/网络/锁等 I/O 边界）"""
    global shared_counter
    for _ in range(n):
        tmp = shared_counter
        time.sleep(0)
        shared_counter = tmp + 1


def safe_with_gil_yield(n: int) -> None:
    """场景 D：用 threading.Lock 把整个“读-算-写”包进原子临界区"""
    global locked_counter
    for _ in range(n):
        with lock:
            tmp = locked_counter
            time.sleep(0)
            locked_counter = tmp + 1


def run_pool(worker, n_threads: int, iters: int) -> None:
    threads = [threading.Thread(target=worker, args=(iters,)) for _ in range(n_threads)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()


def demo_race_condition() -> None:
    global shared_counter, locked_counter
    n_threads = 4
    print(f"=== 2. 并发累加竞态测试 (GIL={sys._is_gil_enabled()}, switchinterval={sys.getswitchinterval()*1000:.1f}ms) ===")

    # 场景 A：紧循环 += 1 (最容易迷惑新手的“假安全”)
    iters_a = 200_000
    shared_counter = 0
    run_pool(race_tight_loop, n_threads, iters_a)
    print(f"  [A 紧循环 += 1 无锁          ] 期望={n_threads*iters_a:>7,}, 实际={shared_counter:>7,}, 丢失={n_threads*iters_a - shared_counter:>7,}")

    # 场景 B：纯 Python 读-算-写（含函数调用，无 I/O，默认 5ms 切换）
    iters_b = 5_000
    shared_counter = 0
    run_pool(race_with_call, n_threads, iters_b)
    print(f"  [B 纯 Python 读算写(含调用)  ] 期望={n_threads*iters_b:>7,}, 实际={shared_counter:>7,}, 丢失={n_threads*iters_b - shared_counter:>7,}")

    # 场景 C：读-改-写中间遇到释放 GIL（模拟 I/O、日志打印、C 扩展释放 GIL）
    iters_c = 50_000
    shared_counter = 0
    run_pool(race_with_gil_yield, n_threads, iters_c)
    print(f"  [C 读改写间让出 GIL(无锁)    ] 期望={n_threads*iters_c:>7,}, 实际={shared_counter:>7,}, 丢失={n_threads*iters_c - shared_counter:>7,}")

    # 场景 D：加 Lock 修复场景 C
    locked_counter = 0
    run_pool(safe_with_gil_yield, n_threads, iters_c)
    print(f"  [D 读改写间让出 GIL(加 Lock) ] 期望={n_threads*iters_c:>7,}, 实际={locked_counter:>7,}, 丢失={n_threads*iters_c - locked_counter:>7,}")


if __name__ == "__main__":
    print(f"Python {sys.version}")
    show_bytecode()
    demo_race_condition()
