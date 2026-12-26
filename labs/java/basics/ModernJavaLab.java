import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.io.Serializable;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 00d 配套实跑实验：注解 + 反射、原生序列化膨胀、Stream 惰性求值、Optional orElse 陷阱、record 与模式匹配 switch
 * 编译运行：
 *   javac -encoding UTF-8 ModernJavaLab.java
 *   java ModernJavaLab
 */
public class ModernJavaLab {

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface ApiTag {
        String value();
    }

    @ApiTag("order-service")
    static class SecretHolder {
        private final String token = "sk-demo-12345";

        private String sign(String payload) {
            return "SIG(" + payload + ":" + token.length() + ")";
        }
    }

    static class LegacyUser implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        final long id;
        final String name;

        LegacyUser(long id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    // sealed 密封类 + record 不可变数据载体
    sealed interface Shape permits Circle, Rect, Point {
    }

    record Circle(double radius) implements Shape {
        // 紧凑构造器校验
        Circle {
            if (radius < 0) {
                throw new IllegalArgumentException("半径不能为负数: " + radius);
            }
        }
    }

    record Rect(double w, double h) implements Shape {
    }

    record Point() implements Shape {
    }

    static String describeShape(Shape shape) {
        return switch (shape) {
            case Circle(double r) when r == 0 -> "退化为点的圆";
            case Circle(double r) -> String.format("圆(面积=%.2f)", Math.PI * r * r);
            case Rect(double w, double h) when w == h -> String.format("正方形(边长=%.1f)", w);
            case Rect(double w, double h) -> String.format("长方形(面积=%.2f)", w * h);
            case Point() -> "坐标点";
        };
    }

    static String expensiveDefault() {
        System.out.println("  [警告] expensiveDefault() 被真的执行了！");
        return "fallback";
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. 运行期注解读取 + 反射访问私有成员 ===");
        Class<SecretHolder> clazz = SecretHolder.class;
        ApiTag tag = clazz.getAnnotation(ApiTag.class);
        System.out.println("类注解 @ApiTag = " + tag.value());

        SecretHolder holder = clazz.getDeclaredConstructor().newInstance();
        Field tokenField = clazz.getDeclaredField("token");
        tokenField.setAccessible(true);
        System.out.println("反射读取私有字段 token = " + tokenField.get(holder));

        Method signMethod = clazz.getDeclaredMethod("sign", String.class);
        signMethod.setAccessible(true);
        System.out.println("反射调用私有方法 sign  = " + signMethod.invoke(holder, "ORD-99"));

        System.out.println("\n=== 2. Java 原生序列化体积 vs 紧凑 JSON 字符串 ===");
        LegacyUser lu = new LegacyUser(42L, "Alice");
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(lu);
        }
        String json = "{\"id\":42,\"name\":\"Alice\"}";
        System.out.println("Java 原生序列化字节数 = " + baos.size() + " bytes");
        System.out.println("UTF-8 JSON 字符串字节数 = " + json.getBytes(StandardCharsets.UTF_8).length + " bytes");

        System.out.println("\n=== 3. Stream 惰性求值与短路 + 只能消费一次 ===");
        Stream<String> pipeline = List.of("a", "bb", "ccc", "dddd", "eeeee").stream()
                .filter(s -> {
                    System.out.println("  filter: " + s);
                    return s.length() >= 3;
                })
                .map(s -> {
                    System.out.println("  map   : " + s);
                    return s.toUpperCase();
                });
        System.out.println("组装流水线完成（此时没有任何 filter/map 日志输出！）");
        String first = pipeline.findFirst().orElse("");
        System.out.println("findFirst 结果 = " + first + "（dddd/eeeee 压根没被处理！）");
        try {
            long cnt = pipeline.count();
            System.out.println(cnt);
        } catch (IllegalStateException e) {
            System.out.println("二次消费同一 Stream 抛出: " + e.getClass().getSimpleName());
        }

        System.out.println("\n=== 4. Optional: orElse（急切求值）vs orElseGet（惰性求值） ===");
        Optional<String> present = Optional.of("命中缓存");
        System.out.println("调用 orElse:");
        System.out.println("  返回 = " + present.orElse(expensiveDefault()));
        System.out.println("调用 orElseGet:");
        System.out.println("  返回 = " + present.orElseGet(ModernJavaLab::expensiveDefault));

        System.out.println("\n=== 5. record + sealed + 模式匹配 switch（解构 + when 守卫） ===");
        List<Shape> shapes = List.of(new Circle(0), new Circle(3), new Rect(4, 4), new Rect(3, 5), new Point());
        for (Shape s : shapes) {
            System.out.println("  " + s + " -> " + describeShape(s));
        }
    }
}
