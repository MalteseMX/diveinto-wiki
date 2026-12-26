import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * 00b 配套实跑实验：String 常量池、intern、javap 字节码、Compact Strings、Emoji 代理对、split 正则坑与拼接压测
 * 编译运行：
 *   javac -encoding UTF-8 StringLab.java
 *   java StringLab
 *   javap -c StringLab
 */
public class StringLab {

    // 专供 javap -c 反编译观察的方法
    static String bytecodeDemo(String user) {
        String literal = "hello";
        String heapNew = new String("hello");
        String folded = "he" + "llo";
        String dynamic = literal + "-" + user;
        return heapNew.isEmpty() ? folded : dynamic;
    }

    static void printUtf8AndMemoryHint() {
        int count = 200_000;
        // 确保构造出各自独立内容且避免常量折叠
        String[] asciiArr = new String[count];
        String[] cjkArr = new String[count];
        String asciiBase = "A".repeat(120);
        String cjkBase = "中".repeat(120);

        Runtime rt = Runtime.getRuntime();
        System.gc();
        long beforeAscii = rt.totalMemory() - rt.freeMemory();
        for (int i = 0; i < count; i++) {
            asciiArr[i] = new String(asciiBase.toCharArray());
        }
        System.gc();
        long afterAscii = rt.totalMemory() - rt.freeMemory();

        long asciiBytes = afterAscii - beforeAscii;

        for (int i = 0; i < count; i++) {
            cjkArr[i] = new String(cjkBase.toCharArray());
        }
        System.gc();
        long afterCjk = rt.totalMemory() - rt.freeMemory();
        long cjkBytes = afterCjk - afterAscii;

        // 防止 JIT 提前消除死数组
        System.out.printf("20 万条 120 字符纯英文占用约: %.2f MB (sampleLen=%d)%n",
                asciiBytes / (1024.0 * 1024.0), asciiArr[count - 1].length());
        System.out.printf("20 万条 120 字符纯中文占用约: %.2f MB (sampleLen=%d)%n",
                cjkBytes / (1024.0 * 1024.0), cjkArr[count - 1].length());
        if (asciiBytes > 0) {
            System.out.printf("中文 / 英文 内存比值约: %.2fx%n", (double) cjkBytes / asciiBytes);
        }
    }

    public static void main(String[] args) {
        System.out.println("=== 1. 常量池、编译期折叠与 intern() ===");
        String s1 = "abc";
        String s2 = "abc";
        String s3 = new String("abc");
        String s4 = "ab" + "c"; // 编译期常量折叠为 "abc"
        String prefix = "ab";
        String s5 = prefix + "c"; // 运行期拼接，走 invokedynamic，新堆对象
        String s6 = s5.intern();  // 命中常量池已有 "abc"
        System.out.println("s1 == s2 (同字面量)       : " + (s1 == s2));
        System.out.println("s1 == s3 (new String)     : " + (s1 == s3));
        System.out.println("s1 == s4 (编译期折叠)     : " + (s1 == s4));
        System.out.println("s1 == s5 (运行期变量拼接) : " + (s1 == s5));
        System.out.println("s1 == s6 (s5.intern())    : " + (s1 == s6));

        // 不可变性验证
        String upper = s1.toUpperCase();
        System.out.println("不可变验证: s1=" + s1 + ", upper=" + upper);

        System.out.println("\n=== 2. Compact Strings（纯英文 vs 中文堆内存实测） ===");
        printUtf8AndMemoryHint();

        System.out.println("\n=== 3. Emoji 代理对与 length() 陷阱 ===");
        String smile = "😀";
        String family = "👨‍👩‍👧‍👦";
        System.out.println("\"😀\".length()          = " + smile.length());
        System.out.println("\"😀\".codePointCount()  = " + smile.codePointCount(0, smile.length()));
        System.out.println("\"😀\".UTF-8 bytes       = " + smile.getBytes(StandardCharsets.UTF_8).length);
        System.out.println("\"😀\".substring(0, 1)   = [" + smile.substring(0, 1)
                + "] (lone surrogate U+" + Integer.toHexString(smile.charAt(0)).toUpperCase() + ")");
        System.out.println("家庭 Emoji length()     = " + family.length()
                + ", codePointCount() = " + family.codePointCount(0, family.length()));
        System.out.println("安全遍历 \"Hi😀!\" 码点数量 = " + "Hi😀!".codePoints().count());

        System.out.println("\n=== 4. String.split() 正则与尾部丢弃坑 ===");
        String ip = "192.168.1.1";
        System.out.println("ip.split(\".\")      = " + Arrays.toString(ip.split(".")));
        System.out.println("ip.split(\"\\\\.\")    = " + Arrays.toString(ip.split("\\.")));
        String csv = "a,b,,";
        System.out.println("csv.split(\",\")     = " + Arrays.toString(csv.split(",")) + " (len=" + csv.split(",").length + ")");
        System.out.println("csv.split(\",\", -1) = " + Arrays.toString(csv.split(",", -1)) + " (len=" + csv.split(",", -1).length + ")");

        System.out.println("\n=== 5. Text Blocks 多行文本块 ===");
        String json = """
                {
                  "service": "order",
                  "version": 25
                }
                """;
        System.out.print(json);

        System.out.println("\n=== 6. 循环 + 拼接 vs StringBuilder 真实耗时对比（50,000 次） ===");
        int n = 50_000;
        long t0 = System.nanoTime();
        String acc = "";
        for (int i = 0; i < n; i++) {
            acc += "x";
        }
        long t1 = System.nanoTime();

        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append("x");
        }
        String built = sb.toString();
        long t2 = System.nanoTime();

        double plusMs = (t1 - t0) / 1_000_000.0;
        double sbMs = (t2 - t1) / 1_000_000.0;
        System.out.printf("循环 + 拼接   : %8.2f ms (len=%d)%n", plusMs, acc.length());
        System.out.printf("StringBuilder : %8.2f ms (len=%d)%n", sbMs, built.length());
        System.out.printf("差距倍数      : %.1fx%n", plusMs / Math.max(sbMs, 0.001));
    }
}
