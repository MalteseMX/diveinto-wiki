import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public class MiniSpringTxDemo {

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    public @interface MiniTransactional {
    }

    // 模拟数据库（内存表）+ 回滚快照
    static class FakeDatabase {
        int orderCount = 0;
        int points = 0;

        int[] snapshot() { return new int[]{orderCount, points}; }
        void restore(int[] snap) { this.orderCount = snap[0]; this.points = snap[1]; }

        @Override
        public String toString() {
            return "{orders=" + orderCount + ", points=" + points + "}";
        }
    }

    // 模拟 Spring 的 PlatformTransactionManager + ThreadLocal 事务上下文
    static class FakeTxManager {
        private final FakeDatabase db;
        private final ThreadLocal<Boolean> active = ThreadLocal.withInitial(() -> false);
        private final ThreadLocal<int[]> snapshot = new ThreadLocal<>();

        FakeTxManager(FakeDatabase db) { this.db = db; }

        boolean isActive() { return active.get(); }

        void begin(String methodName) {
            active.set(true);
            snapshot.set(db.snapshot());
            System.out.println("  [TX] BEGIN    for " + methodName + " | snapshot=" + db);
        }

        void commit(String methodName) {
            System.out.println("  [TX] COMMIT   for " + methodName + " | db=" + db);
            clear();
        }

        void rollback(String methodName, Throwable cause) {
            db.restore(snapshot.get());
            System.out.println("  [TX] ROLLBACK for " + methodName + " | reason=" + cause.getMessage()
                    + " | restored db=" + db);
            clear();
        }

        private void clear() {
            active.remove();
            snapshot.remove();
        }
    }

    interface OrderService {
        void createOrderAndFail();
        void placeOrderWithSelfCall();
        void placeOrderWithProxySelfCall();
        @MiniTransactional
        void recordPointsAndFail();
        void setSelfProxy(OrderService selfProxy);
    }

    static class OrderServiceImpl implements OrderService {
        private final FakeDatabase db;
        private OrderService selfProxy; // 修复方式之一：注入代理对象（或拆分成独立 Bean）

        OrderServiceImpl(FakeDatabase db) { this.db = db; }

        @Override
        public void setSelfProxy(OrderService selfProxy) { this.selfProxy = selfProxy; }

        @Override
        @MiniTransactional
        public void createOrderAndFail() {
            db.orderCount++;
            System.out.println("    [BIZ] inserted order, db=" + db);
            throw new RuntimeException("payment gateway timeout");
        }

        @Override
        // 注意：外层方法没有 @MiniTransactional，内部用 this.recordPointsAndFail() 自调用
        public void placeOrderWithSelfCall() {
            db.orderCount++;
            System.out.println("    [BIZ] outer (non-tx) inserted order, calling this.recordPointsAndFail()");
            this.recordPointsAndFail(); // <-- 致命坑：this 是原始目标对象，绕过了动态代理！
        }

        @Override
        // 修复：通过代理对象调用，让调用重新经过 InvocationHandler
        public void placeOrderWithProxySelfCall() {
            db.orderCount++;
            System.out.println("    [BIZ] outer (non-tx) inserted order, calling selfProxy.recordPointsAndFail()");
            selfProxy.recordPointsAndFail();
        }

        @Override
        @MiniTransactional
        public void recordPointsAndFail() {
            db.points += 100;
            System.out.println("    [BIZ] added +100 points, db=" + db);
            throw new RuntimeException("points rule check failed");
        }
    }

    // 模拟 JDK 动态代理：只有经过 proxy 的调用才会触发 InvocationHandler
    static class JdkTxProxyFactory {
        @SuppressWarnings("unchecked")
        static <T> T wrap(T target, Class<T> iface, FakeTxManager tx) {
            InvocationHandler handler = (proxy, method, args) -> {
                Method targetMethod = target.getClass().getMethod(method.getName(), method.getParameterTypes());
                boolean hasTx = targetMethod.isAnnotationPresent(MiniTransactional.class)
                        || method.isAnnotationPresent(MiniTransactional.class);
                if (!hasTx || tx.isActive()) {
                    return invokeTarget(targetMethod, target, args);
                }
                tx.begin(target.getClass().getSimpleName() + "." + method.getName());
                try {
                    Object res = invokeTarget(targetMethod, target, args);
                    tx.commit(method.getName());
                    return res;
                } catch (Throwable ex) {
                    if (ex instanceof RuntimeException || ex instanceof Error) {
                        tx.rollback(method.getName(), ex);
                    } else {
                        // 默认只对 RuntimeException / Error 回滚，受检异常直接提交！
                        tx.commit(method.getName());
                    }
                    throw ex;
                }
            };
            return (T) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, handler);
        }

        private static Object invokeTarget(Method m, Object target, Object[] args) throws Throwable {
            try {
                return m.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getTargetException();
            }
        }
    }

    // 迷你三级缓存演示（复刻 Spring DefaultSingletonBeanRegistry 核心逻辑）
    interface ServiceA { String hello(); }
    interface ServiceB { String callA(); }

    static class ServiceAImpl implements ServiceA {
        ServiceB b;
        @Override public String hello() { return "ServiceA(hasB=" + (b != null) + ")"; }
    }

    static class ServiceBImpl implements ServiceB {
        ServiceA a;
        @Override public String callA() { return "ServiceB -> " + a.hello() + " [aClass=" + a.getClass().getSimpleName() + "]"; }
    }

    static class MiniThreeLevelContainer {
        // 一级缓存：完整初始化好的成品单例 Bean
        private final Map<String, Object> singletonObjects = new HashMap<>();
        // 二级缓存：已提前暴露（可能是代理）但还没完成属性填充的早期 Bean
        private final Map<String, Object> earlySingletonObjects = new HashMap<>();
        // 三级缓存：工厂 lambda，只在真发生循环依赖时才按需提前生成代理
        private final Map<String, Supplier<Object>> singletonFactories = new HashMap<>();

        Object getSingleton(String name) {
            Object obj = singletonObjects.get(name);
            if (obj == null) {
                obj = earlySingletonObjects.get(name);
                if (obj == null) {
                    Supplier<Object> factory = singletonFactories.get(name);
                    if (factory != null) {
                        System.out.println("  [L3->L2] cycle detected for '" + name + "', invoking ObjectFactory to expose early proxy!");
                        obj = factory.get();
                        earlySingletonObjects.put(name, obj);
                        singletonFactories.remove(name);
                    }
                }
            }
            return obj;
        }

        void runCircularDependencyDemo() {
            System.out.println("=== Part 2: Mini Spring 3-Level Cache (Circular Dependency + AOP Proxy) ===");
            // 1. 开始创建 serviceA（实例化）
            ServiceAImpl rawA = new ServiceAImpl();
            System.out.println("[1] instantiated raw ServiceAImpl @" + Integer.toHexString(System.identityHashCode(rawA)));
            // 2. 放入三级缓存工厂（平时不提前做代理；只有别人找我形成循环依赖时才触发）
            singletonFactories.put("serviceA", () -> Proxy.newProxyInstance(
                    ServiceA.class.getClassLoader(),
                    new Class<?>[]{ServiceA.class},
                    (p, m, args) -> {
                        if ("toString".equals(m.getName())) return "Proxy(ServiceA)";
                        return "[AOP-Logged] " + m.invoke(rawA, args);
                    }));
            System.out.println("[2] registered ObjectFactory for 'serviceA' in L3 (singletonFactories)");

            // 3. 填充 serviceA 的属性 b -> 需要创建 serviceB
            ServiceBImpl rawB = new ServiceBImpl();
            System.out.println("[3] filling serviceA.b -> instantiated raw ServiceBImpl");
            // 4. 填充 serviceB 的属性 a -> 从缓存查找 serviceA -> 命中三级缓存并升级到二级缓存！
            ServiceA earlyAProxy = (ServiceA) getSingleton("serviceA");
            rawB.a = earlyAProxy;
            singletonObjects.put("serviceB", rawB);
            System.out.println("[4] serviceB injected early proxy of serviceA and promoted 'serviceB' to L1");

            // 5. serviceB 创建完毕，回到 serviceA 注入 b，并从 L2 取出同一个代理放进 L1！
            rawA.b = rawB;
            Object finalA = earlySingletonObjects.remove("serviceA");
            singletonObjects.put("serviceA", finalA);
            System.out.println("[5] promoted 'serviceA' from L2 to L1 | same proxy instance? "
                    + (finalA == earlyAProxy));
            System.out.println("[CHECK] serviceB.callA() => " + rawB.callA());
        }
    }

    public static void main(String[] args) {
        System.out.println("=== Part 1: JDK Dynamic Proxy & Self-Invocation Transaction Bug ===");
        FakeDatabase db = new FakeDatabase();
        FakeTxManager tx = new FakeTxManager(db);
        OrderServiceImpl target = new OrderServiceImpl(db);
        OrderService proxy = JdkTxProxyFactory.wrap(target, OrderService.class, tx);
        target.setSelfProxy(proxy);

        System.out.println("proxy class                 : " + proxy.getClass().getName());
        System.out.println("proxy instanceof Impl?      : " + (proxy instanceof OrderServiceImpl));
        System.out.println("proxy instanceof Interface? : " + (proxy instanceof OrderService));
        System.out.println();

        // 场景 1：外部通过代理调用 @MiniTransactional 方法 -> 正常回滚
        System.out.println("--- Case 1: Normal call via proxy ---");
        runExpectFail(proxy::createOrderAndFail);
        System.out.println("DB after Case 1: " + db + " (expected orders=0, points=0)\n");

        // 场景 2：同类 this 自调用 -> 绕过代理 -> 事务完全失效，脏数据残留在 DB！
        System.out.println("--- Case 2: Self-invocation bug (this.recordPointsAndFail) ---");
        runExpectFail(proxy::placeOrderWithSelfCall);
        System.out.println("DB after Case 2: " + db + " (BUG! points=100 was NOT rolled back!)\n");

        // 重置 DB，测试修复版
        db.orderCount = 0;
        db.points = 0;
        System.out.println("--- Case 3: Fixed (call via selfProxy / separate Bean) ---");
        runExpectFail(proxy::placeOrderWithProxySelfCall);
        System.out.println("DB after Case 3: " + db + " (points rolled back to 0; outer non-tx order=1 kept)\n");

        // 三级缓存演示
        new MiniThreeLevelContainer().runCircularDependencyDemo();
    }

    private static void runExpectFail(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            System.out.println("  [CALLER] caught exception: " + e.getMessage());
        }
    }
}
