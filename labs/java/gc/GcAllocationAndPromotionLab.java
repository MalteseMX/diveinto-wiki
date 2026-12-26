import java.util.ArrayList;
import java.util.List;

/**
 * Lab 3-1: 内存分配、年轻代回收、老年代晋升与大对象 (Humongous) 实验。
 * 分别配合 G1GC 与 JDK 25 默认分代 ZGC 运行，抓取真实 -Xlog:gc 日志。
 *
 * 编译：
 *   javac -encoding UTF-8 GcAllocationAndPromotionLab.java
 * G1GC 运行：
 *   java -Xms128m -Xmx128m -XX:+UseG1GC -Xlog:gc,gc+heap,gc+ergo=info:stdout:uptime,level,tags GcAllocationAndPromotionLab
 * 分代 ZGC 运行（JDK 25 中 ZGC 已默认且仅支持分代）：
 *   java -Xms256m -Xmx256m -XX:+UseZGC -Xlog:gc,gc+heap,gc+phases=info:stdout:uptime,level,tags GcAllocationAndPromotionLab
 */
public class GcAllocationAndPromotionLab {

    // 保留一个“滑动窗口”集合，模拟缓存/会话等中长寿命对象晋升到老年代
    private static final List<byte[]> SURVIVORS = new ArrayList<>();

    public static void main(String[] args) {
        System.out.println("=== Phase 1: 朝生夕死小对象分配 (256KB x 600 = ~150MB 瞬时垃圾) ===");
        long sink = 0;
        for (int i = 0; i < 600; i++) {
            byte[] shortLived = new byte[256 * 1024];
            shortLived[0] = (byte) i;
            sink += shortLived[0];
        }

        System.out.println("=== Phase 2: 模拟存活对象晋升老年代 (保留 40MB 活跃数据 + 持续产生新垃圾) ===");
        for (int i = 0; i < 80; i++) {
            SURVIVORS.add(new byte[512 * 1024]); // 每次 512KB，80 次约 40MB
            // 伴随产生大量短命垃圾触发多次 Young GC，让存活对象熬过年龄阈值晋升
            for (int j = 0; j < 10; j++) {
                byte[] garbage = new byte[256 * 1024];
                garbage[0] = (byte) (i + j);
                sink += garbage[0];
            }
        }

        System.out.println("=== Phase 3: 分配 4MB 超大对象（G1 下超过 Region/2 直接进入 Humongous 区）===");
        List<byte[]> hugeList = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            hugeList.add(new byte[4 * 1024 * 1024]);
            sink += hugeList.get(i).length;
        }

        System.out.println("=== 实验完成：存活列表大小=" + SURVIVORS.size()
                + ", 大对象数量=" + hugeList.size() + ", sink=" + sink + " ===");
    }
}
