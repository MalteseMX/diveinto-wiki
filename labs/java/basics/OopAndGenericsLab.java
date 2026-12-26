import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 00c 配套实跑实验：重载(静态绑定) vs 重写(动态分派)、finally 覆盖陷阱、try-with-resources、泛型类型擦除与 PECS
 * 编译运行：
 *   javac -encoding UTF-8 OopAndGenericsLab.java
 *   java OopAndGenericsLab
 */
public class OopAndGenericsLab {

    static class Animal {
        String speak() {
            return "Animal.speak()";
        }
    }

    static class Dog extends Animal {
        @Override
        String speak() {
            return "Dog.speak(): 汪汪";
        }
    }

    static String dispatchLabel(Animal a) {
        return "命中重载 dispatchLabel(Animal)";
    }

    static String dispatchLabel(Dog d) {
        return "命中重载 dispatchLabel(Dog)";
    }

    static int finallyOverwriteReturn() {
        try {
            return 1;
        } finally {
            return 2; // 危险！直接覆盖 try 的返回值
        }
    }

    static int finallySwallowException() {
        try {
            throw new IllegalStateException("核心业务报错！");
        } finally {
            return 999; // 更危险！把异常彻底吞没，调用方毫无察觉
        }
    }

    static class MockResource implements AutoCloseable {
        private final String name;
        private final boolean failOnClose;

        MockResource(String name, boolean failOnClose) {
            this.name = name;
            this.failOnClose = failOnClose;
            System.out.println("  [打开] " + name);
        }

        @Override
        public void close() {
            System.out.println("  [关闭] " + name);
            if (failOnClose) {
                throw new RuntimeException(name + " close 失败");
            }
        }
    }

    // PECS: Producer Extends (只读), Consumer Super (只写)
    static <T> void copyPecs(List<? extends T> src, List<? super T> dest) {
        for (T item : src) {
            dest.add(item);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void main(String[] args) {
        System.out.println("=== 1. 重载（编译期静态绑定）vs 重写（运行期动态分派） ===");
        Animal pet = new Dog();
        System.out.println("静态类型 Animal、实际对象 Dog：");
        System.out.println("  pet.speak()        -> " + pet.speak());
        System.out.println("  dispatchLabel(pet) -> " + dispatchLabel(pet));
        System.out.println("  dispatchLabel((Dog)pet) -> " + dispatchLabel((Dog) pet));

        System.out.println("\n=== 2. finally 覆盖返回值与吞异常陷阱 ===");
        System.out.println("finallyOverwriteReturn()  = " + finallyOverwriteReturn());
        System.out.println("finallySwallowException() = " + finallySwallowException() + " (异常竟然人间蒸发了!)");

        System.out.println("\n=== 3. try-with-resources 逆序关闭与被抑制异常 ===");
        try (MockResource r1 = new MockResource("DB连接", true);
             MockResource r2 = new MockResource("Statement", true)) {
            throw new IllegalArgumentException("SQL 执行异常");
        } catch (Exception e) {
            System.out.println("  主异常: " + e.getMessage());
            System.out.println("  被抑制异常(Suppressed): "
                    + Arrays.toString(Arrays.stream(e.getSuppressed()).map(Throwable::getMessage).toArray()));
        }

        System.out.println("\n=== 4. 泛型类型擦除真相与堆污染事故 ===");
        List<String> strList = new ArrayList<>();
        List<Integer> intList = new ArrayList<>();
        System.out.println("strList.getClass() == intList.getClass() : "
                + (strList.getClass() == intList.getClass()));
        System.out.println("运行时类名: " + strList.getClass().getName());

        // 演示绕过编译检查塞入错误类型（堆污染）
        strList.add("正常字符串");
        List raw = strList;
        raw.add(12345);
        try {
            String second = strList.get(1); // 编译器暗插 (String) 强转，这里才爆 ClassCastException!
            System.out.println(second);
        } catch (ClassCastException e) {
            System.out.println("读取第 2 个元素时爆发: " + e.getClass().getSimpleName() + " -> " + e.getMessage());
        }

        System.out.println("\n=== 5. PECS 通配符实战：List<Integer> 拷贝到 List<Number> ===");
        List<Integer> ints = List.of(10, 20, 30);
        List<Number> nums = new ArrayList<>();
        copyPecs(ints, nums);
        System.out.println("nums = " + nums);
    }
}
