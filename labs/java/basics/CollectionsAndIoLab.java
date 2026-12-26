import java.io.BufferedInputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 00e 配套实跑实验：ArrayList vs LinkedList 耗时对比、TreeMap/PriorityQueue/ArrayDeque、
 * fail-fast (CME) vs CopyOnWriteArrayList、BIO 逐字节 vs BufferedInputStream、NIO ByteBuffer 状态机
 * 编译运行：
 *   javac -encoding UTF-8 CollectionsAndIoLab.java
 *   java CollectionsAndIoLab
 */
public class CollectionsAndIoLab {

    public static void main(String[] args) throws IOException {
        System.out.println("=== 1. ArrayList vs LinkedList 真实耗时对比 ===");
        int size = 100_000;
        List<Integer> arrayList = new ArrayList<>(size);
        List<Integer> linkedList = new LinkedList<>();
        for (int i = 0; i < size; i++) {
            arrayList.add(i);
            linkedList.add(i);
        }

        // 1) 随机下标 get 对比（取 20,000 次避免耗时太久）
        int queries = 20_000;
        long t0 = System.nanoTime();
        long sumA = 0;
        for (int i = 0; i < queries; i++) {
            sumA += arrayList.get((i * 7) % size);
        }
        long t1 = System.nanoTime();
        long sumL = 0;
        for (int i = 0; i < queries; i++) {
            sumL += linkedList.get((i * 7) % size);
        }
        long t2 = System.nanoTime();
        System.out.printf("20,000 次随机 get(): ArrayList = %.3f ms (sum=%d) | LinkedList = %.2f ms (sum=%d)%n",
                (t1 - t0) / 1e6, sumA, (t2 - t1) / 1e6, sumL);

        // 2) for-each 顺序遍历对比（缓存局部性）
        long t3 = System.nanoTime();
        long iterA = 0;
        for (int v : arrayList) iterA += v;
        long t4 = System.nanoTime();
        long iterL = 0;
        for (int v : linkedList) iterL += v;
        long t5 = System.nanoTime();
        System.out.printf("100,000 元素顺序遍历: ArrayList = %.3f ms (sum=%d) | LinkedList = %.3f ms (sum=%d)%n",
                (t4 - t3) / 1e6, iterA, (t5 - t4) / 1e6, iterL);

        System.out.println("\n=== 2. TreeMap 有序范围查 / PriorityQueue 小顶堆 / ArrayDeque ===");
        TreeMap<Integer, String> scores = new TreeMap<>();
        scores.put(60, "及格线");
        scores.put(85, "良好");
        scores.put(95, "优秀");
        scores.put(72, "中等");
        System.out.println("TreeMap subMap(70, 90) = " + scores.subMap(70, true, 90, true)
                + ", ceilingKey(80)=" + scores.ceilingKey(80));

        PriorityQueue<Integer> minHeap = new PriorityQueue<>();
        minHeap.addAll(List.of(30, 5, 18, 2, 11));
        List<Integer> popped = new ArrayList<>();
        while (!minHeap.isEmpty()) popped.add(minHeap.poll());
        System.out.println("PriorityQueue 出队顺序（小顶堆）= " + popped);

        Deque<String> stack = new ArrayDeque<>();
        stack.push("step1");
        stack.push("step2");
        stack.push("step3");
        System.out.println("ArrayDeque 当栈 pop() = " + stack.pop() + ", 剩余 = " + stack);

        System.out.println("\n=== 3. fail-fast (CME) vs iterator.remove() vs CopyOnWriteArrayList ===");
        List<String> list = new ArrayList<>(List.of("a", "b", "c", "d"));
        try {
            for (String s : list) {
                if ("b".equals(s)) {
                    list.remove(s); // 直接改 list，modCount != expectedModCount，下一次 next() 立刻报错!
                }
            }
        } catch (ConcurrentModificationException e) {
            System.out.println("for-each [a,b,c,d] 中删除 \"b\" 触发: " + e.getClass().getSimpleName());
        }

        // 彩蛋：3 元素列表删除倒数第二个 "b"，cursor==size 让 hasNext() 直接返回 false，竟然躲过报错！
        List<String> tricky = new ArrayList<>(List.of("a", "b", "c"));
        for (String s : tricky) {
            if ("b".equals(s)) tricky.remove(s);
        }
        System.out.println("彩蛋：[a,b,c] 删除倒数第二个 \"b\" 未报错，剩余 = " + tricky + " (但绝不能依赖此巧合!)");

        List<String> safeList = new ArrayList<>(List.of("a", "b", "c"));
        Iterator<String> it = safeList.iterator();
        while (it.hasNext()) {
            if ("b".equals(it.next())) it.remove();
        }
        System.out.println("iterator.remove() 安全删除后 = " + safeList);

        CopyOnWriteArrayList<String> cow = new CopyOnWriteArrayList<>(List.of("x", "y"));
        List<String> seen = new ArrayList<>();
        for (String s : cow) {
            seen.add(s);
            if ("x".equals(s)) cow.add("z(快照外新增)");
        }
        System.out.println("COW 遍历中看到的快照 = " + seen + " | 遍历结束后的新数组 = " + cow);

        System.out.println("\n=== 4. BIO 逐字节读取 vs BufferedInputStream (1 MB 临时文件) ===");
        Path tmpFile = Files.createTempFile("java-io-lab-", ".bin");
        try {
            byte[] payload = new byte[1024 * 1024]; // 1 MB
            for (int i = 0; i < payload.length; i++) payload[i] = (byte) (i % 127);
            try (FileOutputStream fos = new FileOutputStream(tmpFile.toFile())) {
                fos.write(payload);
            }

            long b0 = System.nanoTime();
            long check1 = 0;
            try (FileInputStream fis = new FileInputStream(tmpFile.toFile())) {
                int v;
                while ((v = fis.read()) != -1) check1 += v;
            }
            long b1 = System.nanoTime();

            long check2 = 0;
            try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(tmpFile.toFile()), 8192)) {
                int v;
                while ((v = bis.read()) != -1) check2 += v;
            }
            long b2 = System.nanoTime();

            double rawMs = (b1 - b0) / 1e6;
            double bufMs = (b2 - b1) / 1e6;
            System.out.printf("FileInputStream 逐字节     : %7.2f ms (checksum=%d)%n", rawMs, check1);
            System.out.printf("BufferedInputStream (8KB)  : %7.2f ms (checksum=%d)%n", bufMs, check2);
            System.out.printf("缓冲提速倍数               : %.1fx%n", rawMs / Math.max(bufMs, 0.001));
        } finally {
            Files.deleteIfExists(tmpFile);
        }

        System.out.println("\n=== 5. NIO ByteBuffer 状态机 (position / limit / capacity) ===");
        ByteBuffer buf = ByteBuffer.allocate(16);
        System.out.printf("allocate(16)  : pos=%d, limit=%d, cap=%d%n", buf.position(), buf.limit(), buf.capacity());
        buf.put("Hello".getBytes(StandardCharsets.UTF_8));
        System.out.printf("put(\"Hello\")  : pos=%d, limit=%d, cap=%d%n", buf.position(), buf.limit(), buf.capacity());
        buf.flip();
        System.out.printf("flip() 切读   : pos=%d, limit=%d, cap=%d%n", buf.position(), buf.limit(), buf.capacity());
        byte[] out = new byte[3];
        buf.get(out);
        System.out.printf("get(3) -> \"%s\": pos=%d, limit=%d, cap=%d%n",
                new String(out, StandardCharsets.UTF_8), buf.position(), buf.limit(), buf.capacity());
        buf.compact();
        System.out.printf("compact()     : pos=%d, limit=%d, cap=%d (残留\"lo\"移到开头)%n",
                buf.position(), buf.limit(), buf.capacity());
        buf.clear();
        System.out.printf("clear() 重置  : pos=%d, limit=%d, cap=%d%n", buf.position(), buf.limit(), buf.capacity());
    }
}
