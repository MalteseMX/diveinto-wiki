/**
 * Lab 2-2: 亲眼验证 JVM 类初始化 (<clinit>) 顺序与“被动引用不触发初始化”三大场景。
 * 运行命令：
 *   javac -encoding UTF-8 ClassInitOrderDemo.java
 *   java ClassInitOrderDemo
 */
public class ClassInitOrderDemo {

    static class Parent {
        static final int COMPILE_CONST = 42; // 编译期常量，内联进调用方字节码
        static int parentStaticVal = init("1. Parent.parentStaticVal 静态字段赋值", 10);

        static {
            System.out.println("2. Parent static {} 静态代码块执行");
        }

        int parentInstanceVal = init("5. Parent.parentInstanceVal 实例字段赋值", 100);

        {
            System.out.println("6. Parent {} 实例构造块执行");
        }

        Parent() {
            System.out.println("7. Parent() 构造函数执行");
        }

        static int init(String msg, int val) {
            System.out.println(msg);
            return val;
        }
    }

    static class Child extends Parent {
        static int childStaticVal = init("3. Child.childStaticVal 静态字段赋值", 20);

        static {
            System.out.println("4. Child static {} 静态代码块执行");
        }

        int childInstanceVal = init("8. Child.childInstanceVal 实例字段赋值", 200);

        {
            System.out.println("9. Child {} 实例构造块执行");
        }

        Child() {
            System.out.println("10. Child() 构造函数执行");
        }
    }

    static class ConstOnly {
        static final int ANSWER = 2026;
        static final int RUNTIME_ID = "jvm".length(); // 非编译期常量！
        static {
            System.out.println("!! ConstOnly <clinit> 被触发 !!");
        }
    }

    public static void main(String[] args) {
        System.out.println("--- 场景 A：访问编译期常量 ConstOnly.ANSWER ---");
        System.out.println("ANSWER = " + ConstOnly.ANSWER);

        System.out.println("\n--- 场景 B：创建数组 Child[]（不触发 Child 或 Parent 初始化）---");
        Child[] arr = new Child[3];
        System.out.println("数组长度 = " + arr.length + "，类对象 = " + arr.getClass().getName());

        System.out.println("\n--- 场景 C：通过 Child 访问父类静态字段 Parent.parentStaticVal ---");
        System.out.println("Child.parentStaticVal = " + Child.parentStaticVal);

        System.out.println("\n--- 场景 D：真正 new Child()（触发 Child 初始化 + 完整构造链）---");
        Child c = new Child();
        System.out.println("创建完成: childInstanceVal = " + c.childInstanceVal);

        System.out.println("\n--- 场景 E：访问非编译期常量 ConstOnly.RUNTIME_ID ---");
        System.out.println("RUNTIME_ID = " + ConstOnly.RUNTIME_ID);
    }
}
