public class MonitorBytecodeDemo {

    private volatile int flag = 0;
    private int count = 0;
    private final Object lock = new Object();

    public void writeVolatile(int v) {
        this.flag = v;
    }

    public void syncBlock() {
        synchronized (lock) {
            count++;
        }
    }

    public synchronized void syncMethod() {
        count++;
    }

    public static void main(String[] args) {
        MonitorBytecodeDemo demo = new MonitorBytecodeDemo();
        demo.writeVolatile(1);
        demo.syncBlock();
        demo.syncMethod();
        System.out.println("flag=" + demo.flag + ", count=" + demo.count);
    }
}
