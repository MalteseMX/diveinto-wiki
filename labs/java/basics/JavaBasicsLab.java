import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 00a 配套实跑实验：基本类型、IntegerCache、拆箱 NPE、值传递真相、equals/hashCode 与浅/深拷贝
 * 编译运行：
 *   javac -encoding UTF-8 JavaBasicsLab.java
 *   java JavaBasicsLab
 */
public class JavaBasicsLab {

    static class User {
        String name;

        User(String name) {
            this.name = name;
        }
    }

    static class BadKey {
        final int id;
        final String code;

        BadKey(int id, String code) {
            this.id = id;
            this.code = code;
        }

        // 故意只重写 equals，不重写 hashCode（典型线上 Bug）
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BadKey other)) return false;
            return id == other.id && Objects.equals(code, other.code);
        }
    }

    static class GoodKey {
        final int id;
        final String code;

        GoodKey(int id, String code) {
            this.id = id;
            this.code = code;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof GoodKey other)) return false;
            return id == other.id && Objects.equals(code, other.code);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, code);
        }
    }

    record OrderSnapshot(String orderNo, List<String> items) {
    }

    record SafeOrderSnapshot(String orderNo, List<String> items) {
        SafeOrderSnapshot {
            // 防御性拷贝 + 不可变包装，彻底封死外部修改
            items = List.copyOf(items);
        }
    }

    static void swapPrimitives(int a, int b) {
        int tmp = a;
        a = b;
        b = tmp;
        System.out.println("  swapPrimitives 方法内: a=" + a + ", b=" + b);
    }

    static void mutateField(User u) {
        u.name = "Bob(字段被改)";
    }

    static void reassignReference(User u) {
        u = new User("Charlie(新对象)");
        System.out.println("  reassignReference 方法内: u.name=" + u.name);
    }

    public static void main(String[] args) {
        System.out.println("=== 1. IntegerCache (-128 ~ 127) 与 == vs equals ===");
        Integer a1 = 127, a2 = 127;
        Integer b1 = 128, b2 = 128;
        Integer c1 = -128, c2 = -128;
        Integer d1 = -129, d2 = -129;
        System.out.println("127  == 127  : " + (a1 == a2) + " | equals: " + a1.equals(a2));
        System.out.println("128  == 128  : " + (b1 == b2) + " | equals: " + b1.equals(b2));
        System.out.println("-128 == -128 : " + (c1 == c2));
        System.out.println("-129 == -129 : " + (d1 == d2));

        System.out.println("\n=== 2. 浮点精度直觉（为何金额严禁用 double） ===");
        System.out.println("0.1 + 0.2 == 0.3 ? " + (0.1 + 0.2 == 0.3) + " (actual=" + (0.1 + 0.2) + ")");

        System.out.println("\n=== 3. 自动拆箱隐形 NPE（含三目运算符陷阱） ===");
        Integer nullableCount = null;
        try {
            int unboxed = nullableCount; // 编译器插入 nullableCount.intValue()
            System.out.println(unboxed);
        } catch (NullPointerException e) {
            System.out.println("直接拆箱 null 触发: " + e.getClass().getSimpleName());
        }
        boolean flag = true;
        Integer maybeNull = null;
        try {
            // 三目运算符两个分支为 Integer 与 int，编译器强行把 Integer 拆箱成 int 再装箱！
            Integer result = flag ? maybeNull : 0;
            System.out.println(result);
        } catch (NullPointerException e) {
            System.out.println("三目运算符 (flag ? maybeNull : 0) 触发: " + e.getClass().getSimpleName());
        }

        System.out.println("\n=== 4. 值传递三组对照实验 ===");
        int x = 1, y = 2;
        swapPrimitives(x, y);
        System.out.println("  调用后 main 内: x=" + x + ", y=" + y);

        User u1 = new User("Alice");
        mutateField(u1);
        System.out.println("  mutateField 调用后: u1.name=" + u1.name);

        User u2 = new User("Alice");
        reassignReference(u2);
        System.out.println("  reassignReference 调用后: u2.name=" + u2.name);

        System.out.println("\n=== 5. 重写 equals 却漏写 hashCode 的 HashSet 事故 ===");
        Set<BadKey> badSet = new HashSet<>();
        BadKey bk1 = new BadKey(1001, "SKU-A");
        BadKey bk2 = new BadKey(1001, "SKU-A");
        badSet.add(bk1);
        badSet.add(bk2);
        System.out.println("BadKey  bk1.equals(bk2)=" + bk1.equals(bk2)
                + " | hashCodes=(" + bk1.hashCode() + ", " + bk2.hashCode() + ")"
                + " | set.size=" + badSet.size()
                + " | contains(new)=" + badSet.contains(new BadKey(1001, "SKU-A")));

        Set<GoodKey> goodSet = new HashSet<>();
        GoodKey gk1 = new GoodKey(1001, "SKU-A");
        GoodKey gk2 = new GoodKey(1001, "SKU-A");
        goodSet.add(gk1);
        goodSet.add(gk2);
        System.out.println("GoodKey gk1.equals(gk2)=" + gk1.equals(gk2)
                + " | hashCodes=(" + gk1.hashCode() + ", " + gk2.hashCode() + ")"
                + " | set.size=" + goodSet.size()
                + " | contains(new)=" + goodSet.contains(new GoodKey(1001, "SKU-A")));

        System.out.println("\n=== 6. 浅拷贝 vs 防御性深拷贝（record 也挡不住可变字段） ===");
        List<String> cart = new ArrayList<>(List.of("键盘"));
        OrderSnapshot shallow = new OrderSnapshot("ORD-1", cart);
        SafeOrderSnapshot safe = new SafeOrderSnapshot("ORD-2", cart);
        cart.add("鼠标(被外部偷偷篡改)");
        System.out.println("shallow.items = " + shallow.items());
        System.out.println("safe.items    = " + safe.items());
    }
}
