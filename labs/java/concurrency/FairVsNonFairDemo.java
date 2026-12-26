import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

public class FairVsNonFairDemo {

    public static void main(String[] args) throws InterruptedException {
        System.out.println("=== Non-fair ReentrantLock (default) ===");
        runLockTest(new ReentrantLock(false));
        System.out.println();
        System.out.println("=== Fair ReentrantLock(true) ===");
        runLockTest(new ReentrantLock(true));
    }

    private static void runLockTest(ReentrantLock lock) throws InterruptedException {
        int threads = 4;
        int roundsPerThread = 200_000;
        List<Thread> list = new ArrayList<>();
        long[] shared = {0};

        long startNs = System.nanoTime();
        for (int t = 0; t < threads; t++) {
            Thread worker = new Thread(() -> {
                for (int i = 0; i < roundsPerThread; i++) {
                    lock.lock();
                    try {
                        shared[0]++;
                    } finally {
                        lock.unlock();
                    }
                }
            }, "t-" + t);
            list.add(worker);
            worker.start();
        }
        for (Thread worker : list) {
            worker.join();
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
        System.out.printf("isFair=%-5s | count=%d | elapsed=%d ms%n",
                lock.isFair(), shared[0], elapsedMs);
    }
}
