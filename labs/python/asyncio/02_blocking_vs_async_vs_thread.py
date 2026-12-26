"""实验 02：误调 time.sleep 冻死事件循环 vs await asyncio.sleep vs asyncio.to_thread vs TaskGroup"""

import asyncio
import sys
import time


async def bad_blocking_job(job_id: int) -> str:
    # 致命错误：在 async def 中调用同步阻塞的 time.sleep，直接卡死整个事件循环线程
    time.sleep(0.3)
    return f"bad-{job_id}"


async def good_async_job(job_id: int) -> str:
    await asyncio.sleep(0.3)
    return f"async-{job_id}"


async def good_thread_offload_job(job_id: int) -> str:
    # 遇到历史遗留同步阻塞库（如旧 SDK、本地文件 IO），甩进后台线程池
    await asyncio.to_thread(time.sleep, 0.3)
    return f"thread-{job_id}"


async def flaky_job(job_id: int, delay: float, should_fail: bool = False) -> str:
    try:
        await asyncio.sleep(delay)
        if should_fail:
            raise ValueError(f"job-{job_id} 炸了")
        print(f"    [完成] job-{job_id}")
        return f"ok-{job_id}"
    except asyncio.CancelledError:
        print(f"    [被联动取消] job-{job_id}")
        raise


async def main() -> None:
    print(f"Python {sys.version}")
    n = 5

    print(f"\n=== 1. {n} 个并发任务耗时对比 (每个任务等待 0.30s) ===")
    t0 = time.perf_counter()
    await asyncio.gather(*(bad_blocking_job(i) for i in range(n)))
    print(f"  [反例] async + time.sleep      : {time.perf_counter() - t0:.3f} s  (事件循环被冻死，退化为串行!)")

    t0 = time.perf_counter()
    await asyncio.gather(*(good_async_job(i) for i in range(n)))
    print(f"  [正解] async + asyncio.sleep   : {time.perf_counter() - t0:.3f} s  (单线程并发多路复用)")

    t0 = time.perf_counter()
    await asyncio.gather(*(good_thread_offload_job(i) for i in range(n)))
    print(f"  [兜底] async + asyncio.to_thread: {time.perf_counter() - t0:.3f} s  (同步阻塞卸载至线程池)")

    print("\n=== 2. 结构化并发 asyncio.TaskGroup 异常联动取消 ===")
    try:
        async with asyncio.TaskGroup() as tg:
            tg.create_task(flaky_job(1, 0.10, should_fail=False))
            tg.create_task(flaky_job(2, 0.20, should_fail=True))
            tg.create_task(flaky_job(3, 0.50, should_fail=False))
    except* ValueError as eg:
        print(f"  捕获到 ExceptionGroup: {[str(e) for e in eg.exceptions]}")


if __name__ == "__main__":
    asyncio.run(main())
