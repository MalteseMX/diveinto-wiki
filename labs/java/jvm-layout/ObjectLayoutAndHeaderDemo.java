/**
 * Lab 2-3: 创建 4 类不同字段组合的对象各 100,000 个并保持存活，
 * 供外部终端使用 jcmd <pid> GC.class_histogram（或 -XX:+UseCompactObjectHeaders）实测单对象字节大小。
 *
 * 运行步骤：
 *   1. javac -encoding UTF-8 ObjectLayoutAndHeaderDemo.java
 *   2. 终端 A 启动默认对象头（12B 对象头）：
 *        java ObjectLayoutAndHeaderDemo 20
 *      终端 B 执行（把 <pid> 换成终端 A 打印的数字）：
 *        "C:\Program Files\Java\jdk-25\bin\jcmd.exe" <pid> GC.class_histogram | Select-String "ObjectLayoutAndHeaderDemo"
 *   3. 终端 A 启动 JDK 25 紧凑对象头（JEP 519，8B 对象头）：
 *        java -XX:+UseCompactObjectHeaders ObjectLayoutAndHeaderDemo 20
 *      再执行一次同样的 jcmd 命令，对比每类对象字节数！
 */
public class ObjectLayoutAndHeaderDemo {

    static final int COUNT = 100_000;

    static final class EmptyObj {}

    static final class OneByteObj {
        byte b;
    }

    static final class OneIntObj {
        int a;
    }

    // 故意把字段写得乱序，验证 HotSpot 是否会自动重排字段以减少对齐空洞
    static final class ScatteredFieldsObj {
        byte b1;
        long l1;
        byte b2;
        int i1;
    }

    static final class TwoLongsObj {
        long a;
        long b;
    }

    static EmptyObj[] empties = new EmptyObj[COUNT];
    static OneByteObj[] oneBytes = new OneByteObj[COUNT];
    static OneIntObj[] oneInts = new OneIntObj[COUNT];
    static ScatteredFieldsObj[] scattered = new ScatteredFieldsObj[COUNT];
    static TwoLongsObj[] twoLongs = new TwoLongsObj[COUNT];

    public static void main(String[] args) throws Exception {
        int holdSeconds = args.length > 0 ? Integer.parseInt(args[0]) : 30;
        for (int i = 0; i < COUNT; i++) {
            empties[i] = new EmptyObj();
            oneBytes[i] = new OneByteObj();
            oneInts[i] = new OneIntObj();
            scattered[i] = new ScatteredFieldsObj();
            twoLongs[i] = new TwoLongsObj();
        }
        long pid = ProcessHandle.current().pid();
        System.out.println("READY PID=" + pid + " (每类对象各 " + COUNT + " 个，保持存活 " + holdSeconds + " 秒)");
        System.out.flush();
        Thread.sleep(holdSeconds * 1000L);
        // 防止编译器优化掉引用
        System.out.println("DONE " + (empties[0].hashCode() + oneBytes[0].b + oneInts[0].a
                + scattered[0].i1 + twoLongs[0].a));
    }
}
