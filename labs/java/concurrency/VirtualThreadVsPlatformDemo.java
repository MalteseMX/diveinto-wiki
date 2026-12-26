import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class VirtualThreadVsPlatformDemo {

    private static final int TASK_COUNT = 10_000;
    private static final int IO_SLEEP_MS = 50;

    public static void main(String[] args) throws Exception {
        ThreadMXBean tmx = ManagementFactory.getThreadMXBean();
        System.out.println("Java Version : " + System.getProperty("java.version"));
        System.out.println("CPU Cores    : " + Runtime.getRuntime().availableProcessors());
        System.out.println("Tasks        : " + TASK_COUNT + " x sleep(" + IO_SLEEP_MS + "ms)");
        System.out.println();

        // 1. 固定平台线程池（200 线程）
        tmx.resetPeakThreadCount();
        runBenchmark("FixedPlatformPool(200)", Executors.newFixedThreadPool(200), tmx, false);

        // 2. 虚拟线程（每任务一个虚拟线程）
        tmx.resetPeakThreadCount();
        runBenchmark("VirtualThreadPerTask", Executors.newVirtualThreadPerTaskExecutor(), tmx, false);

        // 3. JDK 24+/25 JEP 491 验证：1000 个虚拟线程在 synchronized 块内 sleep（不再 pin 住载体线程！）
        tmx.resetPeakThreadCount();
        runSynchronizedSleepCheck();
    }

    private static void runBenchmark(String label, ExecutorService executor, ThreadMXBean tmx, boolean useSync)
            throws Exception {
        Set<String> carrierOrWorkerNames = ConcurrentHashMap.newKeySet();
        long startNs = System.nanoTime();
        List<Future<?>> futures = new ArrayList<>(TASK_COUNT);
        try (executor) {
            for (int i = 0; i < TASK_COUNT; i++) {
                futures.add(executor.submit(() -> {
                    if (useSync) {
                        Object localLock = new Object();
                        synchronized (localLock) {
                            sleepQuietly(IO_SLEEP_MS);
                        }
                    } else {
                        String name = Thread.currentThread().toString();
                        int at = name.indexOf('@');
                        carrierOrWorkerNames.add(at >= 0 ? name.substring(at + 1) : name);
                        sleepQuietly(IO_SLEEP_MS);
                    }
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
        System.out.printf("%-26s | elapsed=%5d ms | peakOsThreads=%4d | distinctExecutors=%d%n",
                label, elapsedMs, tmx.getPeakThreadCount(), carrierOrWorkerNames.size());
    }

    private static void runSynchronizedSleepCheck() throws Exception {
        int count = 2_000;
        long startNs = System.nanoTime();
        try (ExecutorService vt = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                futures.add(vt.submit(() -> {
                    Object perTaskLock = new Object();
                    synchronized (perTaskLock) {
                        sleepQuietly(IO_SLEEP_MS);
                    }
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
        System.out.printf("JEP491 sync+sleep(%d vt) | elapsed=%5d ms (JDK 21 pinning would take several seconds!)%n",
                count, elapsedMs);
    }

    private static void sleepQuietly(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
