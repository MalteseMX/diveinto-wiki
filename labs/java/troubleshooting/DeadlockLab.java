public class DeadlockLab {

    private static final Object ORDER_LOCK = new Object();
    private static final Object INVENTORY_LOCK = new Object();

    public static void main(String[] args) throws InterruptedException {
        long pid = ProcessHandle.current().pid();
        System.out.println("DeadlockLab started, PID=" + pid);
        System.out.println("Run: jstack " + pid);
        System.out.flush();

        // 安全阀：30 秒后自动退出，避免读者忘记手动终止进程导致后台挂死
        Thread safetyExit = new Thread(() -> {
            try {
                Thread.sleep(30_000);
                System.out.println("Safety timeout reached (30s), exiting.");
                System.exit(0);
            } catch (InterruptedException ignored) {}
        }, "safety-exit-timer");
        safetyExit.setDaemon(true);
        safetyExit.start();

        Thread t1 = new Thread(() -> {
            synchronized (ORDER_LOCK) {
                System.out.println("[worker-order-lock] acquired ORDER_LOCK, waiting for INVENTORY_LOCK...");
                sleepQuietly(300);
                synchronized (INVENTORY_LOCK) {
                    System.out.println("[worker-order-lock] acquired both locks!");
                }
            }
        }, "worker-order-lock");

        Thread t2 = new Thread(() -> {
            synchronized (INVENTORY_LOCK) {
                System.out.println("[worker-inventory-lock] acquired INVENTORY_LOCK, waiting for ORDER_LOCK...");
                sleepQuietly(300);
                synchronized (ORDER_LOCK) {
                    System.out.println("[worker-inventory-lock] acquired both locks!");
                }
            }
        }, "worker-inventory-lock");

        t1.start();
        t2.start();
        t1.join();
        t2.join();
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
