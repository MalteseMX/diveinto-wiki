import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

/**
 * Lab 1-1: 亲眼观测 HashMap 扩容、树化阈值 (8 & 64) 与高低位拆分。
 * 运行命令：
 *   javac -encoding UTF-8 HashMapTreeifyAndResizeLab.java
 *   java --add-opens java.base/java.util=ALL-UNNAMED HashMapTreeifyAndResizeLab
 */
public class HashMapTreeifyAndResizeLab {

    /** 故意让所有对象返回同一个 hashCode，制造极端哈希碰撞。 */
    static final class BadKey {
        final int id;
        BadKey(int id) { this.id = id; }

        @Override
        public int hashCode() {
            return 42; // 所有 key 都会被砸进同一个桶！
        }

        @Override
        public boolean equals(Object o) {
            return (o instanceof BadKey other) && this.id == other.id;
        }

        @Override
        public String toString() {
            return "BadKey(" + id + ")";
        }
    }

    /** 演示可变 key 修改参与 hashCode 的字段后“凭空消失”。 */
    static final class MutableKey {
        int code;
        MutableKey(int code) { this.code = code; }

        @Override
        public int hashCode() {
            return code;
        }

        @Override
        public boolean equals(Object o) {
            return (o instanceof MutableKey other) && this.code == other.code;
        }
    }

    /** 演示 JDK 8+ 扩容零重算：hash 的 oldCap 位为 0 留在原索引，为 1 移到 j + oldCap。 */
    static final class FixedHashKey {
        final String label;
        final int rawHash;
        FixedHashKey(String label, int rawHash) {
            this.label = label;
            this.rawHash = rawHash;
        }

        @Override
        public int hashCode() {
            return rawHash;
        }

        @Override
        public String toString() {
            return label + "(rawHash=" + rawHash + ")";
        }
    }

    @SuppressWarnings("unchecked")
    private static Object[] getTable(HashMap<?, ?> map) throws Exception {
        Field tableField = HashMap.class.getDeclaredField("table");
        tableField.setAccessible(true);
        return (Object[]) tableField.get(map);
    }

    private static int getChainLength(Object node) throws Exception {
        if (node == null) return 0;
        Class<?> nodeClass = Class.forName("java.util.HashMap$Node");
        Field nextField = nodeClass.getDeclaredField("next");
        nextField.setAccessible(true);
        int count = 0;
        Object cur = node;
        while (cur != null) {
            count++;
            cur = nextField.get(cur);
        }
        return count;
    }

    private static int spreadHash(Object key) {
        int h = key.hashCode();
        return h ^ (h >>> 16);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 实验 1：观测 HashMap 碰撞树化（8 不是唯一条件，还要 table.length >= 64）===");
        HashMap<BadKey, Integer> map = new HashMap<>(); // 默认初始容量 16（懒初始化，首次 put 才建表）
        System.out.println("刚 new 完，table 是否为 null: " + (getTable(map) == null));

        for (int i = 1; i <= 12; i++) {
            BadKey k = new BadKey(i);
            map.put(k, i);
            Object[] table = getTable(map);
            int hash = spreadHash(k);
            int idx = (table.length - 1) & hash;
            Object head = table[idx];
            String nodeType = (head == null) ? "null" : head.getClass().getSimpleName();
            int len = getChainLength(head);
            System.out.printf("插入第 %2d 个 -> table.length=%2d, bucket[%2d], 头节点类型=%-8s, 节点数=%2d%n",
                    i, table.length, idx, nodeType, len);
        }

        System.out.println("\n=== 实验 2：扩容高低位拆分（oldCap = 16 -> newCap = 32）===");
        HashMap<FixedHashKey, String> splitMap = new HashMap<>(16);
        FixedHashKey kStay = new FixedHashKey("留守原桶", 5);       // 二进制 ...0_0101 -> &16 == 0
        FixedHashKey kMove = new FixedHashKey("迁移新桶", 5 + 16);  // 二进制 ...1_0101 -> &16 == 16
        splitMap.put(kStay, "stay");
        splitMap.put(kMove, "move");
        Object[] before = getTable(splitMap);
        int idxStayBefore = (before.length - 1) & spreadHash(kStay);
        int idxMoveBefore = (before.length - 1) & spreadHash(kMove);
        System.out.printf("扩容前 len=%d: %s -> 桶[%d], %s -> 桶[%d]%n",
                before.length, kStay, idxStayBefore, kMove, idxMoveBefore);

        // 再塞入 11 个不冲突 key（总共 13 > threshold 12）触发扩容到 32
        for (int i = 1; i <= 11; i++) {
            splitMap.put(new FixedHashKey("filler" + i, i == 5 ? 999 : i), "x");
        }
        Object[] after = getTable(splitMap);
        int idxStayAfter = (after.length - 1) & spreadHash(kStay);
        int idxMoveAfter = (after.length - 1) & spreadHash(kMove);
        System.out.printf("扩容后 len=%d: %s -> 桶[%d] (未动), %s -> 桶[%d] (原索引 + oldCap=%d)%n",
                after.length, kStay, idxStayAfter, kMove, idxMoveAfter, before.length);

        System.out.println("\n=== 实验 3：可变 Key 篡改 hashCode 导致内存泄漏 ===");
        Map<MutableKey, String> leakMap = new HashMap<>();
        MutableKey mk = new MutableKey(100);
        leakMap.put(mk, "secret-order-data");
        System.out.println("修改前 get(mk): " + leakMap.get(mk));
        mk.code = 200; // 致命操作！
        System.out.println("修改后 get(mk): " + leakMap.get(mk));
        System.out.println("修改后 map.size(): " + leakMap.size() + "（数据还躺着，但再也找不到也删不掉！）");
        System.out.println("尝试 remove(mk): " + leakMap.remove(mk) + ", remove 后 size(): " + leakMap.size());
    }
}
