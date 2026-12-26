"""实验 03：零依赖模拟 FastAPI/Starlette 的 async def vs def 路由并发调度模型"""

import asyncio
from concurrent.futures import ThreadPoolExecutor
import sys
import time


def sync_route_io(req_id: int) -> str:
    """模拟 FastAPI 的 `def` 路由：内部调用同步阻塞 SDK"""
    time.sleep(0.3)
    return f"sync-{req_id}"


async def async_route_good(req_id: int) -> str:
    """模拟 FastAPI 的 `async def` 路由：使用真正的异步 I/O 客户端"""
    await asyncio.sleep(0.3)
    return f"async-{req_id}"


async def async_route_poisoned(req_id: int) -> str:
    """模拟 FastAPI 最经典线上事故：`async def` 里误调同步阻塞库"""
    time.sleep(0.3)
    return f"poisoned-{req_id}"


async def simulate_requests(label: str, coros) -> None:
    t0 = time.perf_counter()
    await asyncio.gather(*coros)
    print(f"  {label:<38}: {time.perf_counter() - t0:.3f} s")


async def main() -> None:
    print(f"Python {sys.version}")
    total_reqs = 12
    pool_size = 4  # 故意缩小模拟 FastAPI 默认线程池被打满（真实默认 anyio 为 40）

    print(f"\n=== 模拟 {total_reqs} 个并发请求同时打入 (每个请求 I/O 耗时 0.30s, 线程池容量={pool_size}) ===")
    loop = asyncio.get_running_loop()

    with ThreadPoolExecutor(max_workers=pool_size) as pool:
        await simulate_requests(
            "def 路由 (走线程池, 4 并发/波 -> 3 波)",
            [loop.run_in_executor(pool, sync_route_io, i) for i in range(total_reqs)],
        )

    await simulate_requests(
        "async def 路由 (真正异步 I/O -> 1 波)",
        [async_route_good(i) for i in range(total_reqs)],
    )

    await simulate_requests(
        "async def 误调同步阻塞 (全站串行 -> 12 波)",
        [async_route_poisoned(i) for i in range(total_reqs)],
    )


if __name__ == "__main__":
    asyncio.run(main())
