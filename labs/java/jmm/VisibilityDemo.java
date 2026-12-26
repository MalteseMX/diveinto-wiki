public class VisibilityDemo {

    // 对照组 1：未加 volatile，工作线程可能永远看不到主线程的修改
    private static boolean plainRunning = true;
    private static long plainCounter = 0;

    // 对照组 2：加上 volatile，写操作会刷回主内存并让其他核心缓存行失效
    private static volatile boolean volatileRunning = true;
    private static long volatileCounter = 0;

    public static void main(String[] args) throws InterruptedException {
        System.out.println("=== Part 1: WITHOUT volatile ===");
        Thread plainWorker = new Thread(() -> {
            while (plainRunning) {
                plainCounter++;
            }
            System.out.println("[plainWorker] exited cleanly, count=" + plainCounter);
        }, "plain-worker");
        // 设为守护线程：即使陷入死循环，主线程打印诊断结论后 JVM 也能正常退出，不会挂死
        plainWorker.setDaemon(true);
        plainWorker.start();

        Thread.sleep(200);
        plainRunning = false;
        System.out.println("[main] set plainRunning = false, waiting up to 1500ms...");
        plainWorker.join(1500);
        if (plainWorker.isAlive()) {
            System.out.println("[RESULT] plainWorker is STILL STUCK in loop! state="
                    + plainWorker.getState() + ", plainCounter=" + plainCounter);
        }

        System.out.println();
        System.out.println("=== Part 2: WITH volatile ===");
        Thread volatileWorker = new Thread(() -> {
            while (volatileRunning) {
                volatileCounter++;
            }
            System.out.println("[volatileWorker] exited cleanly, count=" + volatileCounter);
        }, "volatile-worker");
        volatileWorker.setDaemon(true);
        volatileWorker.start();

        Thread.sleep(200);
        long startNs = System.nanoTime();
        volatileRunning = false;
        System.out.println("[main] set volatileRunning = false, waiting up to 1500ms...");
        volatileWorker.join(1500);
        long elapsedMicros = (System.nanoTime() - startNs) / 1_000;
        if (!volatileWorker.isAlive()) {
            System.out.println("[RESULT] volatileWorker stopped in " + elapsedMicros + " us!");
        } else {
            System.out.println("[RESULT] volatileWorker unexpectedly still alive!");
        }
    }
}
