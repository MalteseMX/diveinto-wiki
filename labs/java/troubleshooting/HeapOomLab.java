import java.util.ArrayList;
import java.util.List;

public class HeapOomLab {

    // 模拟最常见的内存泄漏：静态集合只往里放、从不清理（也没有容量上限/TTL）
    static class OrderPayload {
        private final long orderId;
        private final byte[] rawJson = new byte[1024 * 1024]; // 每单 1MB

        OrderPayload(long orderId) {
            this.orderId = orderId;
            this.rawJson[0] = (byte) (orderId & 0xFF);
        }
    }

    private static final List<OrderPayload> LEAKED_CACHE = new ArrayList<>();

    public static void main(String[] args) throws InterruptedException {
        boolean pauseBeforeCrash = args.length > 0 && "pause".equals(args[0]);
        long pid = ProcessHandle.current().pid();
        System.out.println("HeapOomLab started, PID=" + pid + ", pauseMode=" + pauseBeforeCrash);
        System.out.println("Max heap (-Xmx): " + (Runtime.getRuntime().maxMemory() / (1024 * 1024)) + " MB");
        System.out.flush();

        if (pauseBeforeCrash) {
            // 演示模式：先塞进 40MB 对象然后暂停 20 秒，方便用 jcmd/jmap 实时拍直方图
            for (int i = 1; i <= 40; i++) {
                LEAKED_CACHE.add(new OrderPayload(i));
            }
            System.out.println("Allocated 40 x OrderPayload (~40MB). Holding for 20s for jcmd/jmap inspection...");
            System.out.flush();
            Thread.sleep(20_000);
            return;
        }

        // 崩溃模式：持续分配直到触发 java.lang.OutOfMemoryError: Java heap space
        int i = 0;
        while (true) {
            i++;
            LEAKED_CACHE.add(new OrderPayload(i));
            if (i % 10 == 0) {
                long usedMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024);
                System.out.println("Allocated " + i + " MB payloads, heapUsed=" + usedMb + " MB");
            }
        }
    }
}
