import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lab 1-2: 多线程并发写 HashMap vs synchronizedMap vs ConcurrentHashMap，
 * 以及 ConcurrentHashMap 复合操作（get + put）依然丢失更新的真相。
 * 运行命令：
 *   javac -encoding UTF-8 HashMapConcurrencyLab.java
 *   java HashMapConcurrencyLab
 */
public class HashMapConcurrencyLab {

    private static final int THREADS = 8;
    private static final int OPS_PER_THREAD = 10_000;
    private static final int EXPECTED_TOTAL = THREADS * OPS_PER_THREAD;

    private static long runDistinctPut(String name, Map<String, Integer> map) throws InterruptedException {
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(THREADS);
        AtomicInteger exceptions = new AtomicInteger();

        for (int t = 0; t < THREADS; t++) {
            final int tid = t;
            new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < OPS_PER_THREAD; i++) {
                        map.put("t" + tid + "-k" + i, i);
                    }
                } catch (Throwable ex) {
                    exceptions.incrementAndGet();
                } finally {
                    done.countDown();
                }
            }).start();
        }

        long t0 = System.nanoTime();
        start.countDown();
        done.await();
        long costMs = (System.nanoTime() - t0) / 1_000_000L;

        System.out.printf("%-28s | 预期=%d | 实际 size=%5d | 丢失=%5d | 异常线程=%d | 耗时=%3d ms%n",
                name, EXPECTED_TOTAL, map.size(), EXPECTED_TOTAL - map.size(), exceptions.get(), costMs);
        return costMs;
    }

    private static void runLostUpdateComparison() throws InterruptedException {
        ConcurrentHashMap<String, Integer> unsafeCompound = new ConcurrentHashMap<>();
        unsafeCompound.put("hot", 0);

        ConcurrentHashMap<String, Integer> safeMerge = new ConcurrentHashMap<>();
        safeMerge.put("hot", 0);

        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(THREADS);

        for (int t = 0; t < THREADS; t++) {
            new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < OPS_PER_THREAD; i++) {
                        // 错误姿势：两次调用各自线程安全，但组合起来非原子！
                        int cur = unsafeCompound.get("hot");
                        unsafeCompound.put("hot", cur + 1);

                        // 正确姿势：单次桶锁内完成原子合并
                        safeMerge.merge("hot", 1, Integer::sum);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }

        start.countDown();
        done.await();

        System.out.printf("CHM 复合操作 get+put 结果 : %d / %d (丢失 %d 次累加!)%n",
                unsafeCompound.get("hot"), EXPECTED_TOTAL, EXPECTED_TOTAL - unsafeCompound.get("hot"));
        System.out.printf("CHM 原子操作 merge   结果 : %d / %d (丢失 %d 次累加)%n",
                safeMerge.get("hot"), EXPECTED_TOTAL, EXPECTED_TOTAL - safeMerge.get("hot"));
    }

    public static void main(String[] args) throws InterruptedException {
        System.out.println("=== 实验 1：8 线程各写入 10,000 个不同 Key（合计 80,000）===");
        runDistinctPut("HashMap (非线程安全)", new HashMap<>());
        runDistinctPut("Collections.synchronizedMap", Collections.synchronizedMap(new HashMap<>()));
        runDistinctPut("ConcurrentHashMap (JDK 8+)", new ConcurrentHashMap<>());

        System.out.println("\n=== 实验 2：ConcurrentHashMap 也不是万能符（复合操作竞态）===");
        runLostUpdateComparison();

        System.out.println("\n=== 实验 3：ConcurrentHashMap 禁止 null key/value ===");
        ConcurrentHashMap<String, String> chm = new ConcurrentHashMap<>();
        try {
            chm.put("k", null);
        } catch (NullPointerException e) {
            System.out.println("chm.put(\"k\", null) 抛出: " + e.getClass().getSimpleName());
        }
        try {
            chm.put(null, "v");
        } catch (NullPointerException e) {
            System.out.println("chm.put(null, \"v\") 抛出: " + e.getClass().getSimpleName());
        }
    }
}
