import java.util.concurrent.atomic.AtomicInteger;

public class AtomicityDemo {

    private static volatile int volatileCount = 0;
    private static final AtomicInteger atomicCount = new AtomicInteger(0);
    private static int syncCount = 0;
    private static final Object LOCK = new Object();

    private static final int THREADS = 10;
    private static final int INCREMENTS_PER_THREAD = 100_000;
    private static final int EXPECTED = THREADS * INCREMENTS_PER_THREAD;

    public static void main(String[] args) throws InterruptedException {
        long t0 = System.nanoTime();
        runWorkers(() -> {
            for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                volatileCount++; // 非原子操作：read -> add -> write 三步
            }
        });
        long volatileMs = (System.nanoTime() - t0) / 1_000_000;

        long t1 = System.nanoTime();
        runWorkers(() -> {
            for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                atomicCount.incrementAndGet(); // CAS 原子自增
            }
        });
        long atomicMs = (System.nanoTime() - t1) / 1_000_000;

        long t2 = System.nanoTime();
        runWorkers(() -> {
            for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                synchronized (LOCK) {
                    syncCount++;
                }
            }
        });
        long syncMs = (System.nanoTime() - t2) / 1_000_000;

        System.out.println("Expected        : " + EXPECTED);
        System.out.printf("volatileCount++ : %d (lost=%d, elapsed=%d ms)%n",
                volatileCount, EXPECTED - volatileCount, volatileMs);
        System.out.printf("AtomicInteger   : %d (lost=%d, elapsed=%d ms)%n",
                atomicCount.get(), EXPECTED - atomicCount.get(), atomicMs);
        System.out.printf("synchronized++  : %d (lost=%d, elapsed=%d ms)%n",
                syncCount, EXPECTED - syncCount, syncMs);
    }

    private static void runWorkers(Runnable task) throws InterruptedException {
        Thread[] threads = new Thread[THREADS];
        for (int i = 0; i < THREADS; i++) {
            threads[i] = new Thread(task);
            threads[i].start();
        }
        for (Thread t : threads) {
            t.join();
        }
    }
}
