"""实验 02：CPU 密集 vs I/O 等待 vs 释放 GIL 的 C 扩展（hashlib）多方式耗时对比"""

from concurrent.futures import ProcessPoolExecutor, ThreadPoolExecutor
import hashlib
import os
import sys
import time

CPU_N = 15_000_000
IO_TASKS = 8
IO_SLEEP = 0.25
HASH_BYTES = 32 * 1024 * 1024  # 32 MB


def cpu_task(n: int) -> int:
    total = 0
    for i in range(n):
        total += i
    return total


def io_task(delay: float) -> float:
    time.sleep(delay)
    return delay


def c_ext_hash_task(size: int) -> str:
    # OpenSSL SHA-256 在 C 层计算大数据块时会主动释放 GIL
    data = b"x" * size
    return hashlib.sha256(data).hexdigest()[:8]


def bench(label: str, fn) -> float:
    t0 = time.perf_counter()
    fn()
    elapsed = time.perf_counter() - t0
    print(f"  {label:<28}: {elapsed:.3f} s")
    return elapsed


def main() -> None:
    print(f"Python {sys.version}")
    print(f"CPU 核数: {os.cpu_count()} | GIL 开启: {sys._is_gil_enabled()} | switchinterval: {sys.getswitchinterval() * 1000:.1f} ms")

    print(f"\n=== 1. 纯 Python CPU 密集任务 (4 x {CPU_N:,} 次累加) ===")
    t_cpu_seq = bench("单线程串行", lambda: [cpu_task(CPU_N) for _ in range(4)])
    with ThreadPoolExecutor(max_workers=4) as pool:
        t_cpu_thr = bench("ThreadPoolExecutor (4线程)", lambda: list(pool.map(cpu_task, [CPU_N] * 4)))
    with ProcessPoolExecutor(max_workers=4) as pool:
        # 先预热一次进程池，避免把 Windows spawn 创建进程开销混进纯计算时间，同时单独展示含启动成本
        list(pool.map(cpu_task, [10] * 4))
        t_cpu_proc = bench("ProcessPoolExecutor (4进程)", lambda: list(pool.map(cpu_task, [CPU_N] * 4)))
    print(f"  -> 多线程相对单线程加速比: {t_cpu_seq / t_cpu_thr:.2f}x | 多进程加速比: {t_cpu_seq / t_cpu_proc:.2f}x")

    print(f"\n=== 2. I/O 等待模拟 ({IO_TASKS} 个任务 x time.sleep({IO_SLEEP}s)) ===")
    t_io_seq = bench("单线程串行", lambda: [io_task(IO_SLEEP) for _ in range(IO_TASKS)])
    with ThreadPoolExecutor(max_workers=IO_TASKS) as pool:
        t_io_thr = bench(f"ThreadPoolExecutor ({IO_TASKS}线程)", lambda: list(pool.map(io_task, [IO_SLEEP] * IO_TASKS)))
    print(f"  -> 多线程相对单线程加速比: {t_io_seq / t_io_thr:.2f}x")

    print(f"\n=== 3. 释放 GIL 的 C 标准库任务 (4 x SHA-256 32MB) ===")
    t_c_seq = bench("单线程串行", lambda: [c_ext_hash_task(HASH_BYTES) for _ in range(4)])
    with ThreadPoolExecutor(max_workers=4) as pool:
        t_c_thr = bench("ThreadPoolExecutor (4线程)", lambda: list(pool.map(c_ext_hash_task, [HASH_BYTES] * 4)))
    print(f"  -> 多线程相对单线程加速比: {t_c_seq / t_c_thr:.2f}x")


if __name__ == "__main__":
    main()
