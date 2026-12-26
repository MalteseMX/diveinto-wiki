public class CpuSpikeLab {

    private static volatile double sink = 0;

    public static void main(String[] args) throws InterruptedException {
        long pid = ProcessHandle.current().pid();
        System.out.println("CpuSpikeLab started, PID=" + pid);
        System.out.flush();

        Thread safetyExit = new Thread(() -> {
            try {
                Thread.sleep(30_000);
                System.out.println("Safety timeout reached (30s), exiting. sink=" + sink);
                System.exit(0);
            } catch (InterruptedException ignored) {}
        }, "safety-exit-timer");
        safetyExit.setDaemon(true);
        safetyExit.start();

        // 两个正常干活/等待 IO 的健康线程
        for (int i = 1; i <= 2; i++) {
            Thread healthy = new Thread(() -> {
                while (true) {
                    try {
                        Thread.sleep(1_000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }, "healthy-worker-" + i);
            healthy.setDaemon(true);
            healthy.start();
        }

        // 一个失控的高 CPU 死循环线程（模拟正则回溯 / 无界重算 / 死循环）
        Thread hotThread = new Thread(CpuSpikeLab::calculateFraudScoreLoop, "hot-spin-worker");
        hotThread.setDaemon(true);
        hotThread.start();

        Thread.sleep(30_000);
    }

    private static void calculateFraudScoreLoop() {
        double acc = 1.0;
        while (true) {
            // 故意制造高 CPU 计算热点
            for (int i = 1; i < 10_000; i++) {
                acc = Math.sin(acc + i) * Math.cos(acc - i) + Math.sqrt(i);
            }
            sink = acc;
        }
    }
}
