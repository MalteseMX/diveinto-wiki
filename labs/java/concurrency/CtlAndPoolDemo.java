import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class CtlAndPoolDemo {

    private static final int COUNT_BITS = Integer.SIZE - 3;      // 29
    private static final int COUNT_MASK = (1 << COUNT_BITS) - 1; // 0x1FFFFFFF (536,870,911)

    private static final int RUNNING    = -1 << COUNT_BITS;
    private static final int SHUTDOWN   =  0 << COUNT_BITS;
    private static final int STOP       =  1 << COUNT_BITS;
    private static final int TIDYING    =  2 << COUNT_BITS;
    private static final int TERMINATED =  3 << COUNT_BITS;

    private static int runStateOf(int c)     { return c & ~COUNT_MASK; }
    private static int workerCountOf(int c)  { return c & COUNT_MASK; }
    private static int ctlOf(int rs, int wc) { return rs | wc; }

    private static String bin32(int v) {
        String s = String.format("%32s", Integer.toBinaryString(v)).replace(' ', '0');
        return s.substring(0, 3) + "_" + s.substring(3);
    }

    private static String stateName(int rs) {
        if (rs == RUNNING) return "RUNNING";
        if (rs == SHUTDOWN) return "SHUTDOWN";
        if (rs == STOP) return "STOP";
        if (rs == TIDYING) return "TIDYING";
        if (rs == TERMINATED) return "TERMINATED";
        return "UNKNOWN";
    }

    public static void main(String[] args) throws InterruptedException {
        System.out.println("=== 1. ThreadPoolExecutor ctl (32-bit) layout ===");
        System.out.printf("COUNT_BITS = %d, COUNT_MASK = 0x%08X (%d)%n", COUNT_BITS, COUNT_MASK, COUNT_MASK);
        int[][] states = {
                {RUNNING, 0},
                {RUNNING, 3},
                {SHUTDOWN, 2},
                {STOP, 0},
                {TIDYING, 0},
                {TERMINATED, 0}
        };
        for (int[] st : states) {
            int ctl = ctlOf(st[0], st[1]);
            System.out.printf("%-10s (workers=%d): ctl=%11d | hex=0x%08X | bin=%s | decoded=(%s, %d)%n",
                    stateName(st[0]), st[1], ctl, ctl, bin32(ctl), stateName(runStateOf(ctl)), workerCountOf(ctl));
        }

        System.out.println();
        System.out.println("=== 2. Live ThreadPoolExecutor admission & rejection trace ===");
        // core=2, max=4, queue=2 -> 最多同时接纳 4 + 2 = 6 个任务，第 7~10 个触发拒绝策略
        AtomicInteger seq = new AtomicInteger(1);
        RejectedExecutionHandler customReject = (r, executor) ->
                System.out.printf("[REJECTED] %s | poolSize=%d, active=%d, queued=%d, completed=%d%n",
                        r, executor.getPoolSize(), executor.getActiveCount(),
                        executor.getQueue().size(), executor.getCompletedTaskCount());

        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                2, 4, 5, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(2),
                r -> new Thread(r, "demo-worker-" + seq.getAndIncrement()),
                customReject
        );

        for (int i = 1; i <= 10; i++) {
            final int taskId = i;
            Runnable task = new Runnable() {
                @Override
                public void run() {
                    System.out.printf("[RUN] task-%02d on %s (poolSize=%d, queued=%d)%n",
                            taskId, Thread.currentThread().getName(),
                            pool.getPoolSize(), pool.getQueue().size());
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                @Override
                public String toString() {
                    return "task-" + String.format("%02d", taskId);
                }
            };
            pool.execute(task);
            System.out.printf("[SUBMIT] task-%02d | poolSize=%d, active=%d, queued=%d%n",
                    taskId, pool.getPoolSize(), pool.getActiveCount(), pool.getQueue().size());
        }

        pool.shutdown();
        System.out.println("[STATE] after shutdown(): isShutdown=" + pool.isShutdown()
                + ", isTerminated=" + pool.isTerminated());
        boolean finished = pool.awaitTermination(5, TimeUnit.SECONDS);
        System.out.println("[STATE] after awaitTermination=" + finished
                + ": isTerminated=" + pool.isTerminated()
                + ", completed=" + pool.getCompletedTaskCount());
    }
}
