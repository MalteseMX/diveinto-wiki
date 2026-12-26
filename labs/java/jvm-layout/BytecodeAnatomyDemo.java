/**
 * Lab 2-1: 用 javap -v 解剖字节码（常量池、局部变量表、操作数栈、i = i++ 陷阱与字符串拼接）。
 * 编译与反编译命令：
 *   javac -encoding UTF-8 BytecodeAnatomyDemo.java
 *   java BytecodeAnatomyDemo
 *   "C:\Program Files\Java\jdk-25\bin\javap.exe" -v -p BytecodeAnatomyDemo.class
 */
public class BytecodeAnatomyDemo {

    private static final String GREETING = "Hello, JVM 25";

    public int add(int a, int b) {
        int sum = a + b;
        return sum;
    }

    public int postIncrementTrap() {
        int i = 0;
        i = i++;
        return i;
    }

    public int preIncrementOk() {
        int i = 0;
        i = ++i;
        return i;
    }

    public String concatCompileTime() {
        // 全是字面量，javac 编译期直接折叠成常量 "abc"
        return "a" + "b" + "c";
    }

    public String concatRuntime(String user) {
        // 运行期变量拼接，JDK 9+ 使用 invokedynamic StringConcatFactory
        return GREETING + " -> " + user;
    }

    public static void main(String[] args) {
        BytecodeAnatomyDemo demo = new BytecodeAnatomyDemo();
        System.out.println("add(3, 4)           = " + demo.add(3, 4));
        System.out.println("postIncrementTrap() = " + demo.postIncrementTrap());
        System.out.println("preIncrementOk()    = " + demo.preIncrementOk());
        System.out.println("concatCompileTime() = " + demo.concatCompileTime());
        System.out.println("concatRuntime(dev)  = " + demo.concatRuntime("dev"));
    }
}
