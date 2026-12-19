# Java 面试高频算法模板速查表

> **配套题单**：👉 [LeetCode 面试手撕算法全景题单（428 题带中文站链接）](./leetcode-interview-guide.md)**编写原则**：所有模板均遵循**大厂白板手撕标准**——变量命名清晰、边界防溢出、无冗余依赖、可直接用于 LeetCode 提交与无提示盲写。
> 

---

## 目录导航

- [零、Java 刷题高频 API 与防坑速查](about:blank#%E9%9B%B6java-%E5%88%B7%E9%A2%98%E9%AB%98%E9%A2%91-api-%E4%B8%8E%E9%98%B2%E5%9D%91%E9%80%9F%E6%9F%A5)
- [一、前缀和与差分模板](about:blank#%E4%B8%80%E5%89%8D%E7%BC%80%E5%92%8C%E4%B8%8E%E5%B7%AE%E5%88%86%E6%A8%A1%E6%9D%BF)
- [二、双指针模板](about:blank#%E4%BA%8C%E5%8F%8C%E6%8C%87%E9%92%88%E6%A8%A1%E6%9D%BF)
- [三、滑动窗口模板（三大框架）](about:blank#%E4%B8%89%E6%BB%91%E5%8A%A8%E7%AA%97%E5%8F%A3%E6%A8%A1%E6%9D%BF%E4%B8%89%E5%A4%A7%E6%A1%86%E6%9E%B6)
- [四、链表四大核心模板](about:blank#%E5%9B%9B%E9%93%BE%E8%A1%A8%E5%9B%9B%E5%A4%A7%E6%A0%B8%E5%BF%83%E6%A8%A1%E6%9D%BF)
- [五、栈、单调栈与单调队列模板](about:blank#%E4%BA%94%E6%A0%88%E5%8D%95%E8%B0%83%E6%A0%88%E4%B8%8E%E5%8D%95%E8%B0%83%E9%98%9F%E5%88%97%E6%A8%A1%E6%9D%BF)
- [六、堆与面试手撕三大排序模板](about:blank#%E5%85%AD%E5%A0%86%E4%B8%8E%E9%9D%A2%E8%AF%95%E6%89%8B%E6%92%95%E4%B8%89%E5%A4%A7%E6%8E%92%E5%BA%8F%E6%A8%A1%E6%9D%BF)
- [七、二分查找与二分答案模板](about:blank#%E4%B8%83%E4%BA%8C%E5%88%86%E6%9F%A5%E6%89%BE%E4%B8%8E%E4%BA%8C%E5%88%86%E7%AD%94%E6%A1%88%E6%A8%A1%E6%9D%BF)
- [八、二叉树与 BST 模板](about:blank#%E5%85%AB%E4%BA%8C%E5%8F%89%E6%A0%91%E4%B8%8E-bst-%E6%A8%A1%E6%9D%BF)
- [九、网格图与通用图论模板](about:blank#%E4%B9%9D%E7%BD%91%E6%A0%BC%E5%9B%BE%E4%B8%8E%E9%80%9A%E7%94%A8%E5%9B%BE%E8%AE%BA%E6%A8%A1%E6%9D%BF)
- [十、回溯算法三大模板](about:blank#%E5%8D%81%E5%9B%9E%E6%BA%AF%E7%AE%97%E6%B3%95%E4%B8%89%E5%A4%A7%E6%A8%A1%E6%9D%BF)
- [十一、贪心高频模板](about:blank#%E5%8D%81%E4%B8%80%E8%B4%AA%E5%BF%83%E9%AB%98%E9%A2%91%E6%A8%A1%E6%9D%BF)
- [十二、动态规划核心模板](about:blank#%E5%8D%81%E4%BA%8C%E5%8A%A8%E6%80%81%E8%A7%84%E5%88%92%E6%A0%B8%E5%BF%83%E6%A8%A1%E6%9D%BF)
- [十三、高频工程数据结构手撕模板（LRU / Trie / O(1) 集合）](about:blank#%E5%8D%81%E4%B8%89%E9%AB%98%E9%A2%91%E5%B7%A5%E7%A8%8B%E6%95%B0%E6%8D%AE%E7%BB%93%E6%9E%84%E6%89%8B%E6%92%95%E6%A8%A1%E6%9D%BFlru--trie--o1-%E9%9B%86%E5%90%88)
- [十四、字符串、位运算与数学模板](about:blank#%E5%8D%81%E5%9B%9B%E5%AD%97%E7%AC%A6%E4%B8%B2%E4%BD%8D%E8%BF%90%E7%AE%97%E4%B8%8E%E6%95%B0%E5%AD%A6%E6%A8%A1%E6%9D%BF)

---

## 零、Java 刷题高频 API 与防坑速查

| 场景 | 推荐写法（面试规范） | 常见避坑点 |
| --- | --- | --- |
| **栈（Stack）** | `Deque<Integer> st = new ArrayDeque<>();st.push(x); st.pop(); st.peek();` | **不要用 `java.util.Stack`**（底层继承 `Vector` 有同步锁，面试官常扣分） |
| **队列（Queue）** | `Deque<Integer> q = new ArrayDeque<>();q.offer(x); q.poll(); q.peek();` | `ArrayDeque` 不能存 `null`；若需存 `null`（如二叉树完全性检验）改用 `LinkedList` |
| **优先队列（堆）** | 小顶堆：`new PriorityQueue<>()`大顶堆：`new PriorityQueue<>((a, b) -> Integer.compare(b, a))` | **切忌直接写 `(a, b) -> b - a`**！遇到 `Integer.MIN_VALUE` 相减会整型溢出！ |
| **二维数组排序** | `Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));` | 用 `Integer.compare` 替代 `a[0] - b[0]` |
| **哈希表计数** | `map.merge(key, 1, Integer::sum);map.getOrDefault(key, 0);` | 比较两个 `Integer` 对象相等用 `.equals()`，**不要用 `==`**（超过 `-128~127` 缓存会失效！） |
| **邻接表建图** | `List<Integer>[] g = new ArrayList[n];Arrays.setAll(g, i -> new ArrayList<>());` | `Arrays.fill(g, new ArrayList<>())` 是**致命 Bug**（所有格子指向同一个对象！） |
| **字符串拼接** | `StringBuilder sb = new StringBuilder();` | 循环内绝不要用 `s += ch`（`O(n^2)` 复杂度） |
| **位运算优先级** | `(n & 1) == 0`、`mid = left + ((right - left) >> 1)` | 位运算（按位与 `&`、按位或、异或 `^`、移位 `<< >>`）优先级**低于 `==` 和 `+`**，务必加括号！ |
| **常用极值** | `Integer.MAX_VALUE / 2`（防加法溢出） | DP 里 `INF + 1` 会溢成负数，初始化无穷大建议用 `0x3f3f3f3f` 或 `Integer.MAX_VALUE / 2` |

---

## 一、前缀和与差分模板

### 1.1 一维前缀和 & 前缀和 + 哈希表（含负数子数组和，LC 560）

```java
// 1. 静态区间求和：闭区间 [l, r] 的和 = pre[r + 1] - pre[l]
int[] buildPrefixSum(int[] nums) {
    int n = nums.length;
    int[] pre = new int[n + 1];
    for (int i = 0; i < n; i++) {
        pre[i + 1] = pre[i] + nums[i];
    }
    return pre;
}

// 2. 前缀和 + 哈希表：统计和为 k 的连续子数组个数（可含负数）
int subarraySum(int[] nums, int k) {
    Map<Integer, Integer> cnt = new HashMap<>();
    cnt.put(0, 1); // 关键初始化：空前缀和为 0 出现 1 次
    int pre = 0, ans = 0;
    for (int x : nums) {
        pre += x;
        ans += cnt.getOrDefault(pre - k, 0);
        cnt.merge(pre, 1, Integer::sum);
    }
    return ans;
}
```

### 1.2 二维前缀和（LC 304）

```java
class NumMatrix {
    private final int[][] pre;

    public NumMatrix(int[][] matrix) {
        int m = matrix.length, n = matrix[0].length;
        pre = new int[m + 1][n + 1];
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                pre[i + 1][j + 1] = pre[i + 1][j] + pre[i][j + 1] - pre[i][j] + matrix[i][j];
            }
        }
    }

    // 查询左上角 (r1, c1) 到右下角 (r2, c2) 的闭区间子矩阵和
    public int sumRegion(int r1, int c1, int r2, int c2) {
        return pre[r2 + 1][c2 + 1] - pre[r1][c2 + 1] - pre[r2 + 1][c1] + pre[r1][c1];
    }
}
```

### 1.3 一维差分数组（区间批量加减，LC 1109 / 1094）

```java
// 对闭区间 [l, r] 所有元素加上 val（0-indexed），最后还原结果数组
int[] applyRangeUpdates(int n, int[][] ops) {
    int[] diff = new int[n + 1];
    for (int[] op : ops) {
        int l = op[0], r = op[1], val = op[2];
        diff[l] += val;
        if (r + 1 < n) {
            diff[r + 1] -= val;
        }
    }
    int[] res = new int[n];
    res[0] = diff[0];
    for (int i = 1; i < n; i++) {
        res[i] = res[i - 1] + diff[i];
    }
    return res;
}
```

---

## 二、双指针模板

### 2.1 相向双指针：三数之和（含核心去重，LC 15）

```java
List<List<Integer>> threeSum(int[] nums) {
    Arrays.sort(nums);
    List<List<Integer>> ans = new ArrayList<>();
    int n = nums.length;
    for (int i = 0; i < n - 2; i++) {
        if (nums[i] > 0) break; // 剪枝：最小数已 > 0
        if (i > 0 && nums[i] == nums[i - 1]) continue; // 外层去重
        int l = i + 1, r = n - 1;
        while (l < r) {
            int sum = nums[i] + nums[l] + nums[r];
            if (sum < 0) {
                l++;
            } else if (sum > 0) {
                r--;
            } else {
                ans.add(Arrays.asList(nums[i], nums[l], nums[r]));
                while (l < r && nums[l] == nums[l + 1]) l++; // 左指针去重
                while (l < r && nums[r] == nums[r - 1]) r--; // 右指针去重
                l++;
                r--;
            }
        }
    }
    return ans;
}
```

### 2.2 中心扩散（最长回文子串，LC 5）

```java
String longestPalindrome(String s) {
    int start = 0, maxLen = 0;
    for (int i = 0; i < s.length(); i++) {
        int len1 = expand(s, i, i);     // 奇数长度中心
        int len2 = expand(s, i, i + 1); // 偶数长度中心
        int len = Math.max(len1, len2);
        if (len > maxLen) {
            maxLen = len;
            start = i - (len - 1) / 2;
        }
    }
    return s.substring(start, start + maxLen);
}

private int expand(String s, int l, int r) {
    while (l >= 0 && r < s.length() && s.charAt(l) == s.charAt(r)) {
        l--;
        r++;
    }
    return r - l - 1;
}
```

---

## 三、滑动窗口模板（三大框架）

### 3.1 定长滑动窗口（固定长度 `k`，LC 1456 / 643）

```java
// 模板：入窗 -> 未满 k 跳过 -> 更新答案 -> 左端出窗
int fixedSlidingWindow(int[] nums, int k) {
    int windowSum = 0, ans = Integer.MIN_VALUE;
    for (int r = 0; r < nums.length; r++) {
        windowSum += nums[r];               // 1. 右端入窗
        if (r < k - 1) continue;            // 窗口长度不足 k
        ans = Math.max(ans, windowSum);     // 2. 更新答案
        windowSum -= nums[r - k + 1];       // 3. 左端出窗，为下一轮腾位置
    }
    return ans;
}
```

### 3.2 不定长滑窗——求最长（越短越合法，LC 3 / 1004）

```java
// 示例：无重复字符的最长子串（LC 3）
int lengthOfLongestSubstring(String s) {
    int[] cnt = new int[128];
    int l = 0, ans = 0;
    for (int r = 0; r < s.length(); r++) {
        char c = s.charAt(r);
        cnt[c]++;                           // 1. 入窗
        while (cnt[c] > 1) {                // 2. 不合法时收缩左边界直到合法
            cnt[s.charAt(l)]--;
            l++;
        }
        ans = Math.max(ans, r - l + 1);     // 3. 此时 [l, r] 必合法，更新最大长度
    }
    return ans;
}
```

### 3.3 不定长滑窗——求最短（越长越合法，LC 209 / 76）

```java
// 示例：长度最小的正整数子数组和 >= target（LC 209）
int minSubArrayLen(int target, int[] nums) {
    int l = 0, sum = 0, ans = Integer.MAX_VALUE;
    for (int r = 0; r < nums.length; r++) {
        sum += nums[r];                     // 1. 入窗
        while (sum >= target) {             // 2. 合法时先更新答案，再疯狂收缩左边界
            ans = Math.min(ans, r - l + 1);
            sum -= nums[l];
            l++;
        }
    }
    return ans == Integer.MAX_VALUE ? 0 : ans;
}
```

### 3.4 「恰好 K 个」转化模板（LC 992）

```java
// 恰好包含 k 种不同元素的子数组个数 = atMost(k) - atMost(k - 1)
int subarraysWithKDistinct(int[] nums, int k) {
    return atMostK(nums, k) - atMostK(nums, k - 1);
}

private int atMostK(int[] nums, int k) {
    Map<Integer, Integer> cnt = new HashMap<>();
    int l = 0, ans = 0;
    for (int r = 0; r < nums.length; r++) {
        cnt.merge(nums[r], 1, Integer::sum);
        while (cnt.size() > k) {
            int leftVal = nums[l++];
            if (cnt.merge(leftVal, -1, Integer::sum) == 0) {
                cnt.remove(leftVal);
            }
        }
        ans += r - l + 1; // 以 r 为右端点的所有合法子数组个数
    }
    return ans;
}
```

---

## 四、链表四大核心模板

```java
// LeetCode 链表节点标准定义
class ListNode {
    int val;
    ListNode next;
    ListNode() {}
    ListNode(int val) { this.val = val; }
    ListNode(int val, ListNode next) { this.val = val; this.next = next; }
}
```

### 4.1 反转链表（迭代 & 递归，LC 206）

```java
// 迭代写法（面试首选，O(1) 空间）
ListNode reverseList(ListNode head) {
    ListNode pre = null, cur = head;
    while (cur != null) {
        ListNode nxt = cur.next; // 先存后继防断链
        cur.next = pre;
        pre = cur;
        cur = nxt;
    }
    return pre;
}
```

### 4.2 K 个一组翻转链表（LC 25，大厂王牌手撕）

```java
ListNode reverseKGroup(ListNode head, int k) {
    int n = 0;
    for (ListNode p = head; p != null; p = p.next) n++;

    ListNode dummy = new ListNode(0, head);
    ListNode p0 = dummy; // 当前待反转组的「前驱节点」
    ListNode pre = null, cur = head;

    for (; n >= k; n -= k) {
        for (int i = 0; i < k; i++) {
            ListNode nxt = cur.next;
            cur.next = pre;
            pre = cur;
            cur = nxt;
        }
        // 重接首尾：p0.next 原来是该组头，现在变成该组尾
        ListNode nextP0 = p0.next;
        p0.next.next = cur;
        p0.next = pre;
        p0 = nextP0;
    }
    return dummy.next;
}
```

### 4.3 快慢指针（找中点 + 找入环口，LC 876 / 142）

```java
// 1. 找链表中点（偶数个节点返回靠右的那个；若要靠左的则 fast = head.next）
ListNode middleNode(ListNode head) {
    ListNode slow = head, fast = head;
    while (fast != null && fast.next != null) {
        slow = slow.next;
        fast = fast.next.next;
    }
    return slow;
}

// 2. 判断是否有环并找出入环第一个节点（LC 142）
ListNode detectCycle(ListNode head) {
    ListNode slow = head, fast = head;
    while (fast != null && fast.next != null) {
        slow = slow.next;
        fast = fast.next.next;
        if (slow == fast) {
            ListNode p = head;
            while (p != slow) {
                p = p.next;
                slow = slow.next;
            }
            return p;
        }
    }
    return null;
}
```

### 4.4 链表归并排序（O(n log n)，LC 148）

```java
ListNode sortList(ListNode head) {
    if (head == null || head.next == null) return head;
    // 找左中点并断开
    ListNode slow = head, fast = head.next;
    while (fast != null && fast.next != null) {
        slow = slow.next;
        fast = fast.next.next;
    }
    ListNode mid = slow.next;
    slow.next = null;
    return mergeTwoLists(sortList(head), sortList(mid));
}

private ListNode mergeTwoLists(ListNode l1, ListNode l2) {
    ListNode dummy = new ListNode(0), tail = dummy;
    while (l1 != null && l2 != null) {
        if (l1.val <= l2.val) {
            tail.next = l1;
            l1 = l1.next;
        } else {
            tail.next = l2;
            l2 = l2.next;
        }
        tail = tail.next;
    }
    tail.next = (l1 != null) ? l1 : l2;
    return dummy.next;
}
```

---

## 五、栈、单调栈与单调队列模板

### 5.1 单调栈（找右边第一个严格更大的元素，LC 739）

```java
// 栈内保存下标，对应的 nums 值保持「从栈底到栈顶单调递减」
int[] dailyTemperatures(int[] temperatures) {
    int n = temperatures.length;
    int[] ans = new int[n];
    Deque<Integer> st = new ArrayDeque<>();
    for (int i = 0; i < n; i++) {
        while (!st.isEmpty() && temperatures[i] > temperatures[st.peek()]) {
            int idx = st.pop();
            ans[idx] = i - idx; // i 就是 idx 右边第一个更大元素的下标
        }
        st.push(i);
    }
    return ans;
}
```

### 5.2 单调栈求柱状图最大矩形（哨兵写法，LC 84）

```java
int largestRectangleArea(int[] heights) {
    int n = heights.length;
    int[] h = new int[n + 2]; // 首尾补 0 哨兵，免去边界判空和循环后清栈
    System.arraycopy(heights, 0, h, 1, n);
    Deque<Integer> st = new ArrayDeque<>();
    int ans = 0;
    for (int i = 0; i < h.length; i++) {
        while (!st.isEmpty() && h[i] < h[st.peek()]) {
            int curH = h[st.pop()];
            int left = st.peek();          // 左边第一个更矮柱子
            int width = i - left - 1;      // i 是右边第一个更矮柱子
            ans = Math.max(ans, curH * width);
        }
        st.push(i);
    }
    return ans;
}
```

### 5.3 单调队列（滑动窗口最大值，LC 239）

```java
int[] maxSlidingWindow(int[] nums, int k) {
    int n = nums.length;
    int[] ans = new int[n - k + 1];
    Deque<Integer> dq = new ArrayDeque<>(); // 存下标，队头到队尾值单调递减
    for (int i = 0; i < n; i++) {
        // 1. 队尾入队：比当前值小的永远不可能成为最大值，全部踢掉
        while (!dq.isEmpty() && nums[dq.peekLast()] <= nums[i]) {
            dq.pollLast();
        }
        dq.offerLast(i);
        // 2. 队头出队：下标滑出窗口左边界 i - k + 1
        if (dq.peekFirst() <= i - k) {
            dq.pollFirst();
        }
        // 3. 窗口形成后记录队头最大值
        if (i >= k - 1) {
            ans[i - k + 1] = nums[dq.peekFirst()];
        }
    }
    return ans;
}
```

---

## 六、堆与面试手撕三大排序模板

### 6.1 Top K（小顶堆 & 对顶双堆中位数，LC 215 / 295）

```java
// 1. 第 K 大元素：维护大小为 k 的小顶堆 O(n log k)
int findKthLargestHeap(int[] nums, int k) {
    PriorityQueue<Integer> minHeap = new PriorityQueue<>();
    for (int x : nums) {
        minHeap.offer(x);
        if (minHeap.size() > k) minHeap.poll();
    }
    return minHeap.peek();
}

// 2. 数据流中位数：对顶双堆（大顶堆 left 存较小一半，小顶堆 right 存较大一半）
class MedianFinder {
    private final PriorityQueue<Integer> left = new PriorityQueue<>((a, b) -> Integer.compare(b, a));
    private final PriorityQueue<Integer> right = new PriorityQueue<>();

    public void addNum(int num) {
        // 保持 left.size() == right.size() 或 left.size() == right.size() + 1
        if (left.size() == right.size()) {
            right.offer(num);
            left.offer(right.poll());
        } else {
            left.offer(num);
            right.offer(left.poll());
        }
    }

    public double findMedian() {
        if (left.size() > right.size()) return left.peek();
        return (left.peek() + right.peek()) / 2.0;
    }
}
```

### 6.2 随机化三路快排（防大量重复元素退化，LC 912）

```java
private final Random rand = new Random();

void quickSort(int[] nums, int l, int r) {
    if (l >= r) return;
    int pivot = nums[l + rand.nextInt(r - l + 1)];
    // 三路划分：[l..lt-1] < pivot, [lt..gt] == pivot, [gt+1..r] > pivot
    int lt = l, i = l, gt = r;
    while (i <= gt) {
        if (nums[i] < pivot) {
            swap(nums, lt++, i++);
        } else if (nums[i] > pivot) {
            swap(nums, i, gt--);
        } else {
            i++;
        }
    }
    quickSort(nums, l, lt - 1);
    quickSort(nums, gt + 1, r);
}

private void swap(int[] a, int i, int j) {
    int t = a[i]; a[i] = a[j]; a[j] = t;
}
```

### 6.3 归并排序（含逆序对计数位置，LC 912 / LCR 170）

```java
void mergeSort(int[] nums, int l, int r, int[] tmp) {
    if (l >= r) return;
    int mid = l + ((r - l) >> 1);
    mergeSort(nums, l, mid, tmp);
    mergeSort(nums, mid + 1, r, tmp);
    int i = l, j = mid + 1, k = l;
    while (i <= mid && j <= r) {
        if (nums[i] <= nums[j]) {
            tmp[k++] = nums[i++];
        } else {
            // 若统计逆序对：ans += (mid - i + 1);
            tmp[k++] = nums[j++];
        }
    }
    while (i <= mid) tmp[k++] = nums[i++];
    while (j <= r) tmp[k++] = nums[j++];
    System.arraycopy(tmp, l, nums, l, r - l + 1);
}
```

### 6.4 手写堆排序（原地 O(1) 空间，面试常考）

```java
void heapSort(int[] nums) {
    int n = nums.length;
    // 1. 自底向上建大顶堆 O(n)
    for (int i = n / 2 - 1; i >= 0; i--) {
        siftDown(nums, n, i);
    }
    // 2. 逐个把堆顶最大值换到末尾并缩小堆
    for (int i = n - 1; i > 0; i--) {
        swap(nums, 0, i);
        siftDown(nums, i, 0);
    }
}

private void siftDown(int[] nums, int heapSize, int i) {
    while (true) {
        int largest = i;
        int left = 2 * i + 1, right = 2 * i + 2;
        if (left < heapSize && nums[left] > nums[largest]) largest = left;
        if (right < heapSize && nums[right] > nums[largest]) largest = right;
        if (largest == i) break;
        swap(nums, i, largest);
        i = largest;
    }
}
```

---

## 七、二分查找与二分答案模板

### 7.1 万能红蓝染色闭区间 `lowerBound`（一套通吃所有边界，LC 34 / 35）

```java
// 返回有序数组中第一个 >= target 的下标；若全小于 target 则返回 nums.length
// 四种边界一键转化：
//   >= target : lowerBound(nums, target)
//   >  target : lowerBound(nums, target + 1)
//   <  target : lowerBound(nums, target) - 1
//   <= target : lowerBound(nums, target + 1) - 1
int lowerBound(int[] nums, int target) {
    int l = 0, r = nums.length - 1; // 闭区间 [l, r]
    while (l <= r) {
        int mid = l + ((r - l) >> 1);
        if (nums[mid] >= target) {
            r = mid - 1; // mid 及右侧都 >= target，答案在 [l, mid-1] 或就是 mid
        } else {
            l = mid + 1; // mid 及左侧都 < target
        }
    }
    return l; // 循环结束时 l == r + 1，l 即第一个 >= target 的位置
}
```

### 7.2 旋转排序数组二分查找（LC 33）

```java
int searchRotated(int[] nums, int target) {
    int l = 0, r = nums.length - 1;
    while (l <= r) {
        int mid = l + ((r - l) >> 1);
        if (nums[mid] == target) return mid;
        if (nums[l] <= nums[mid]) { // 左半段 [l, mid] 有序
            if (nums[l] <= target && target < nums[mid]) r = mid - 1;
            else l = mid + 1;
        } else {                    // 右半段 [mid, r] 有序
            if (nums[mid] < target && target <= nums[r]) l = mid + 1;
            else r = mid - 1;
        }
    }
    return -1;
}
```

### 7.3 二分答案通用骨架（最小化最大值 / 最大化最小值，LC 875 / 410 / 1552）

```java
// 1. 求「满足 check(mid) 的最小答案」（如吃香蕉最小速度、最小化最大子段和）
int binarySearchMinAnswer(int low, int high) {
    int l = low, r = high;
    while (l <= r) {
        int mid = l + ((r - l) >> 1);
        if (check(mid)) {
            r = mid - 1; // mid 可行，尝试更小
        } else {
            l = mid + 1; // mid 不可行，必须更大
        }
    }
    return l;
}

// 2. 求「满足 check(mid) 的最大答案」（如两球最大磁力、礼盒最大甜蜜度）
int binarySearchMaxAnswer(int low, int high) {
    int l = low, r = high;
    while (l <= r) {
        int mid = l + ((r - l) >> 1);
        if (check(mid)) {
            l = mid + 1; // mid 可行，尝试更大
        } else {
            r = mid - 1; // mid 不可行，必须更小
        }
    }
    return r;
}
```

---

## 八、二叉树与 BST 模板

```java
// LeetCode 二叉树节点标准定义
class TreeNode {
    int val;
    TreeNode left, right;
    TreeNode() {}
    TreeNode(int val) { this.val = val; }
    TreeNode(int val, TreeNode left, TreeNode right) {
        this.val = val; this.left = left; this.right = right;
    }
}
```

### 8.1 二叉树迭代遍历（中序迭代 + 层序 BFS，LC 94 / 102）

```java
// 1. 中序遍历非递归（面试高频手撕，LC 94）
List<Integer> inorderIterative(TreeNode root) {
    List<Integer> ans = new ArrayList<>();
    Deque<TreeNode> st = new ArrayDeque<>();
    TreeNode cur = root;
    while (cur != null || !st.isEmpty()) {
        while (cur != null) {
            st.push(cur);
            cur = cur.left;      // 一路向左压栈
        }
        cur = st.pop();
        ans.add(cur.val);        // 访问根
        cur = cur.right;         // 转向右子树
    }
    return ans;
}

// 2. 层序遍历 BFS（LC 102）
List<List<Integer>> levelOrder(TreeNode root) {
    List<List<Integer>> ans = new ArrayList<>();
    if (root == null) return ans;
    Deque<TreeNode> q = new ArrayDeque<>();
    q.offer(root);
    while (!q.isEmpty()) {
        int size = q.size();     // 锁定当前层节点数
        List<Integer> level = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            TreeNode node = q.poll();
            level.add(node.val);
            if (node.left != null) q.offer(node.left);
            if (node.right != null) q.offer(node.right);
        }
        ans.add(level);
    }
    return ans;
}
```

### 8.2 最近公共祖先（LCA，LC 236）与最大路径和（LC 124）

```java
// 1. 二叉树最近公共祖先 LCA（后序自底向上，LC 236）
TreeNode lowestCommonAncestor(TreeNode root, TreeNode p, TreeNode q) {
    if (root == null || root == p || root == q) return root;
    TreeNode left = lowestCommonAncestor(root.left, p, q);
    TreeNode right = lowestCommonAncestor(root.right, p, q);
    if (left != null && right != null) return root; // 左右各找到一个，当前节点即 LCA
    return left != null ? left : right;
}

// 2. 二叉树最大路径和（LC 124）
private int maxPathAns = Integer.MIN_VALUE;

int maxPathSum(TreeNode root) {
    maxPathAns = Integer.MIN_VALUE;
    dfsGain(root);
    return maxPathAns;
}

private int dfsGain(TreeNode node) {
    if (node == null) return 0;
    int leftGain = Math.max(0, dfsGain(node.left));   // 负贡献直接舍弃
    int rightGain = Math.max(0, dfsGain(node.right));
    maxPathAns = Math.max(maxPathAns, node.val + leftGain + rightGain); // 拐弯路径更新全局
    return node.val + Math.max(leftGain, rightGain);  // 向上只能返回单边链
}
```

### 8.3 验证二叉搜索树（上下界递归，LC 98）

```java
boolean isValidBST(TreeNode root) {
    return checkBST(root, Long.MIN_VALUE, Long.MAX_VALUE); // 用 long 防止节点值为 Integer 边界
}

private boolean checkBST(TreeNode node, long low, long high) {
    if (node == null) return true;
    if (node.val <= low || node.val >= high) return false;
    return checkBST(node.left, low, node.val) && checkBST(node.right, node.val, high);
}
```

---

## 九、网格图与通用图论模板

### 9.1 网格 DFS（岛屿问题，LC 200）与多源 BFS（腐烂橘子，LC 994）

```java
private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

// 1. 网格 DFS 淹没连通块（LC 200）
void dfsGrid(char[][] grid, int r, int c) {
    int m = grid.length, n = grid[0].length;
    if (r < 0 || r >= m || c < 0 || c >= n || grid[r][c] != '1') return;
    grid[r][c] = '0'; // 原地标记已访问
    for (int[] d : DIRS) {
        dfsGrid(grid, r + d[0], c + d[1]);
    }
}

// 2. 多源 BFS 求最短扩散时间（LC 994）
int orangesRotting(int[][] grid) {
    int m = grid.length, n = grid[0].length, fresh = 0;
    Deque<int[]> q = new ArrayDeque<>();
    for (int i = 0; i < m; i++) {
        for (int j = 0; j < n; j++) {
            if (grid[i][j] == 2) q.offer(new int[]{i, j});
            else if (grid[i][j] == 1) fresh++;
        }
    }
    int minutes = 0;
    while (!q.isEmpty() && fresh > 0) {
        minutes++;
        int size = q.size();
        for (int s = 0; s < size; s++) {
            int[] cur = q.poll();
            for (int[] d : DIRS) {
                int nr = cur[0] + d[0], nc = cur[1] + d[1];
                if (nr >= 0 && nr < m && nc >= 0 && nc < n && grid[nr][nc] == 1) {
                    grid[nr][nc] = 2;
                    fresh--;
                    q.offer(new int[]{nr, nc});
                }
            }
        }
    }
    return fresh == 0 ? minutes : -1;
}
```

### 9.2 拓扑排序（Kahn 入度队列 BFS，LC 207 / 210）

```java
int[] findOrder(int numCourses, int[][] prerequisites) {
    List<Integer>[] g = new ArrayList[numCourses];
    Arrays.setAll(g, i -> new ArrayList<>());
    int[] indeg = new int[numCourses];
    for (int[] e : prerequisites) {
        g[e[1]].add(e[0]); // 先修 e[1] -> 再修 e[0]
        indeg[e[0]]++;
    }
    Deque<Integer> q = new ArrayDeque<>();
    for (int i = 0; i < numCourses; i++) {
        if (indeg[i] == 0) q.offer(i);
    }
    int[] order = new int[numCourses];
    int idx = 0;
    while (!q.isEmpty()) {
        int u = q.poll();
        order[idx++] = u;
        for (int v : g[u]) {
            if (--indeg[v] == 0) q.offer(v);
        }
    }
    return idx == numCourses ? order : new int[0]; // 若 idx < n 说明有环
}
```

### 9.3 并查集（路径压缩 + 按大小合并，LC 547 / 684）

```java
class UnionFind {
    private final int[] parent;
    private final int[] size;
    public int components; // 当前连通分量个数

    public UnionFind(int n) {
        parent = new int[n];
        size = new int[n];
        components = n;
        for (int i = 0; i < n; i++) {
            parent[i] = i;
            size[i] = 1;
        }
    }

    public int find(int x) {
        if (parent[x] != x) {
            parent[x] = find(parent[x]); // 路径压缩
        }
        return parent[x];
    }

    // 返回 false 表示合并前已在同一集合（即成环/冗余边）
    public boolean union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra == rb) return false;
        if (size[ra] < size[rb]) { int t = ra; ra = rb; rb = t; } // 小树挂大树
        parent[rb] = ra;
        size[ra] += size[rb];
        components--;
        return true;
    }
}
```

### 9.4 堆优化 Dijkstra 最短路（非负权图，LC 743）

```java
int[] dijkstra(int n, List<int[]>[] g, int start) {
    int[] dist = new int[n];
    Arrays.fill(dist, Integer.MAX_VALUE);
    dist[start] = 0;
    // 堆中存 {当前距离, 节点编号}，按距离从小到大弹出
    PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> Integer.compare(a[0], b[0]));
    pq.offer(new int[]{0, start});
    while (!pq.isEmpty()) {
        int[] cur = pq.poll();
        int d = cur[0], u = cur[1];
        if (d > dist[u]) continue; // 懒删除：旧的更差记录直接跳过
        for (int[] edge : g[u]) {
            int v = edge[0], w = edge[1];
            if (d + w < dist[v]) {
                dist[v] = d + w;
                pq.offer(new int[]{dist[v], v});
            }
        }
    }
    return dist;
}
```

---

## 十、回溯算法三大模板

### 10.1 子集型回溯（含重复元素去重，LC 78 / 90）

```java
List<List<Integer>> subsetsWithDup(int[] nums) {
    Arrays.sort(nums); // 有重复元素必须先排序
    List<List<Integer>> ans = new ArrayList<>();
    dfsSubset(nums, 0, new ArrayList<>(), ans);
    return ans;
}

private void dfsSubset(int[] nums, int start, List<Integer> path, List<List<Integer>> ans) {
    ans.add(new ArrayList<>(path)); // 每个节点都是一个合法子集，务必深拷贝！
    for (int i = start; i < nums.length; i++) {
        if (i > start && nums[i] == nums[i - 1]) continue; // 同层去重
        path.add(nums[i]);
        dfsSubset(nums, i + 1, path, ans);
        path.remove(path.size() - 1);
    }
}
```

### 10.2 组合型回溯（剪枝 + 可复选 / 不可复选，LC 39 / 40）

```java
// 示例：LC 40 不可复选且含重复元素，凑出 target
List<List<Integer>> combinationSum2(int[] candidates, int target) {
    Arrays.sort(candidates);
    List<List<Integer>> ans = new ArrayList<>();
    dfsComb(candidates, 0, target, new ArrayList<>(), ans);
    return ans;
}

private void dfsComb(int[] a, int start, int remain, List<Integer> path, List<List<Integer>> ans) {
    if (remain == 0) {
        ans.add(new ArrayList<>(path));
        return;
    }
    for (int i = start; i < a.length; i++) {
        if (a[i] > remain) break;                        // 排序后可行性剪枝
        if (i > start && a[i] == a[i - 1]) continue;     // 树层去重
        path.add(a[i]);
        dfsComb(a, i + 1, remain - a[i], path, ans);     // 若允许无限复选（LC 39），此处传 i 即可
        path.remove(path.size() - 1);
    }
}
```

### 10.3 排列型回溯（`used[]` + 去重，LC 46 / 47）

```java
List<List<Integer>> permuteUnique(int[] nums) {
    Arrays.sort(nums);
    List<List<Integer>> ans = new ArrayList<>();
    dfsPerm(nums, new boolean[nums.length], new ArrayList<>(), ans);
    return ans;
}

private void dfsPerm(int[] nums, boolean[] used, List<Integer> path, List<List<Integer>> ans) {
    if (path.size() == nums.length) {
        ans.add(new ArrayList<>(path));
        return;
    }
    for (int i = 0; i < nums.length; i++) {
        if (used[i]) continue;
        // 同层去重：前一个相同元素刚被撤销（!used[i - 1]），说明在同一树层重复选了
        if (i > 0 && nums[i] == nums[i - 1] && !used[i - 1]) continue;
        used[i] = true;
        path.add(nums[i]);
        dfsPerm(nums, used, path, ans);
        path.remove(path.size() - 1);
        used[i] = false;
    }
}
```

---

## 十一、贪心高频模板

### 11.1 合并区间（按左端点排序，LC 56）

```java
int[][] mergeIntervals(int[][] intervals) {
    Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));
    List<int[]> res = new ArrayList<>();
    for (int[] cur : intervals) {
        if (res.isEmpty() || res.get(res.size() - 1)[1] < cur[0]) {
            res.add(cur);
        } else {
            int[] last = res.get(res.size() - 1);
            last[1] = Math.max(last[1], cur[1]);
        }
    }
    return res.toArray(new int[res.size()][]);
}
```

### 11.2 跳跃游戏 II（最少步数边界推进，LC 45）

```java
int jump(int[] nums) {
    int steps = 0, curEnd = 0, nextEnd = 0;
    for (int i = 0; i < nums.length - 1; i++) { // 注意停在 n - 2 即可
        nextEnd = Math.max(nextEnd, i + nums[i]);
        if (i == curEnd) {
            steps++;
            curEnd = nextEnd;
        }
    }
    return steps;
}
```

---

## 十二、动态规划核心模板

### 12.1 背包问题核心模板（0-1 背包 vs 完全背包，LC 416 / 322 / 518）

```java
// 1. 0-1 背包（每件物品最多选 1 次）-> 内层容量必须【倒序】遍历！
// 示例：LC 416 分割等和子集
boolean canPartition(int[] nums) {
    int sum = 0;
    for (int x : nums) sum += x;
    if ((sum & 1) == 1) return false;
    int target = sum / 2;
    boolean[] dp = new boolean[target + 1];
    dp[0] = true;
    for (int x : nums) {
        for (int j = target; j >= x; j--) { // 倒序！防止同一物品被重复使用
            dp[j] = dp[j] || dp[j - x];
        }
    }
    return dp[target];
}

// 2. 完全背包（每件物品无限次）-> 内层容量【正序】遍历！
// 示例：LC 322 零钱兑换最少硬币数
int coinChange(int[] coins, int amount) {
    int INF = amount + 1;
    int[] dp = new int[amount + 1];
    Arrays.fill(dp, INF);
    dp[0] = 0;
    for (int c : coins) {
        for (int j = c; j <= amount; j++) { // 正序！允许同一硬币反复选
            dp[j] = Math.min(dp[j], dp[j - c] + 1);
        }
    }
    return dp[amount] > amount ? -1 : dp[amount];
}

// 3. 完全背包求【组合数】（LC 518）：外层物品，内层正序容量
//    完全背包求【排列数】（LC 377）：外层正序容量，内层物品
```

### 12.2 最长递增子序列 LIS（O(n log n) 贪心 + 二分，LC 300）

```java
int lengthOfLIS(int[] nums) {
    // tails[i] 表示长度为 i + 1 的严格递增子序列的「最小可能末尾元素」
    int[] tails = new int[nums.length];
    int len = 0;
    for (int x : nums) {
        int l = 0, r = len - 1;
        while (l <= r) {
            int mid = l + ((r - l) >> 1);
            if (tails[mid] >= x) r = mid - 1; // 找第一个 >= x 的位置（非严格递增改 >）
            else l = mid + 1;
        }
        tails[l] = x;
        if (l == len) len++;
    }
    return len;
}
```

### 12.3 双序列 DP：编辑距离（LC 72）

```java
int minDistance(String word1, String word2) {
    int m = word1.length(), n = word2.length();
    int[][] dp = new int[m + 1][n + 1];
    for (int i = 0; i <= m; i++) dp[i][0] = i;
    for (int j = 0; j <= n; j++) dp[0][j] = j;
    for (int i = 1; i <= m; i++) {
        for (int j = 1; j <= n; j++) {
            if (word1.charAt(i - 1) == word2.charAt(j - 1)) {
                dp[i][j] = dp[i - 1][j - 1];
            } else {
                dp[i][j] = 1 + Math.min(
                    dp[i - 1][j - 1],                 // 替换
                    Math.min(dp[i - 1][j], dp[i][j - 1]) // 删除 / 插入
                );
            }
        }
    }
    return dp[m][n];
}
```

### 12.4 状态机 DP：股票交易至多 `k` 次通解（LC 188，一题通杀股票全家桶）

```java
int maxProfit(int k, int[] prices) {
    int INF = Integer.MIN_VALUE / 2;
    // dp[j][0]: 至多完成 j 笔交易且当前不持股的最大利润
    // dp[j][1]: 至多完成 j 笔交易且当前持股的最大利润
    int[][] dp = new int[k + 2][2];
    for (int j = 0; j <= k + 1; j++) {
        dp[j][0] = INF;
        dp[j][1] = INF;
    }
    for (int j = 1; j <= k + 1; j++) dp[j][0] = 0;
    for (int p : prices) {
        for (int j = k + 1; j >= 1; j--) {
            dp[j][0] = Math.max(dp[j][0], dp[j][1] + p);     // 卖出
            dp[j][1] = Math.max(dp[j][1], dp[j - 1][0] - p); // 买入（计入一笔交易）
        }
    }
    return dp[k + 1][0];
}
```

### 12.5 区间 DP（最长回文子序列，LC 516）与树形 DP（打家劫舍 III，LC 337）

```java
// 1. 区间 DP：最长回文子序列（LC 516）—— i 必须倒序、j 必须正序！
int longestPalindromeSubseq(String s) {
    int n = s.length();
    int[][] dp = new int[n][n];
    for (int i = n - 1; i >= 0; i--) {
        dp[i][i] = 1;
        for (int j = i + 1; j < n; j++) {
            if (s.charAt(i) == s.charAt(j)) dp[i][j] = dp[i + 1][j - 1] + 2;
            else dp[i][j] = Math.max(dp[i + 1][j], dp[i][j - 1]);
        }
    }
    return dp[0][n - 1];
}

// 2. 树形 DP：打家劫舍 III（LC 337）—— 返回 [不偷当前节点最大, 偷当前节点最大]
int robTree(TreeNode root) {
    int[] res = dfsRob(root);
    return Math.max(res[0], res[1]);
}

private int[] dfsRob(TreeNode node) {
    if (node == null) return new int[]{0, 0};
    int[] l = dfsRob(node.left);
    int[] r = dfsRob(node.right);
    int notRob = Math.max(l[0], l[1]) + Math.max(r[0], r[1]);
    int rob = node.val + l[0] + r[0];
    return new int[]{notRob, rob};
}
```

---

## 十三、高频工程数据结构手撕模板（LRU / Trie / O(1) 集合）

### 13.1 LRU 缓存（全网面试第一高频手撕，LC 146）

```java
class LRUCache {
    private static class Node {
        int key, val;
        Node prev, next;
        Node(int k, int v) { key = k; val = v; }
    }

    private final int capacity;
    private final Map<Integer, Node> map = new HashMap<>();
    private final Node dummy = new Node(0, 0); // 循环双向哨兵节点，dummy.next 为最新，dummy.prev 为最旧

    public LRUCache(int capacity) {
        this.capacity = capacity;
        dummy.prev = dummy;
        dummy.next = dummy;
    }

    public int get(int key) {
        Node node = map.get(key);
        if (node == null) return -1;
        remove(node);
        pushFront(node);
        return node.val;
    }

    public void put(int key, int value) {
        Node node = map.get(key);
        if (node != null) {
            node.val = value;
            remove(node);
            pushFront(node);
            return;
        }
        Node fresh = new Node(key, value);
        map.put(key, fresh);
        pushFront(fresh);
        if (map.size() > capacity) {
            Node oldest = dummy.prev;
            remove(oldest);
            map.remove(oldest.key);
        }
    }

    private void remove(Node x) {
        x.prev.next = x.next;
        x.next.prev = x.prev;
    }

    private void pushFront(Node x) {
        x.prev = dummy;
        x.next = dummy.next;
        x.prev.next = x;
        x.next.prev = x;
    }
}
```

### 13.2 前缀树 Trie（LC 208）

```java
class Trie {
    private static class Node {
        Node[] next = new Node[26];
        boolean isEnd;
    }

    private final Node root = new Node();

    public void insert(String word) {
        Node cur = root;
        for (int i = 0; i < word.length(); i++) {
            int c = word.charAt(i) - 'a';
            if (cur.next[c] == null) cur.next[c] = new Node();
            cur = cur.next[c];
        }
        cur.isEnd = true;
    }

    public boolean search(String word) {
        Node node = findPrefix(word);
        return node != null && node.isEnd;
    }

    public boolean startsWith(String prefix) {
        return findPrefix(prefix) != null;
    }

    private Node findPrefix(String s) {
        Node cur = root;
        for (int i = 0; i < s.length(); i++) {
            int c = s.charAt(i) - 'a';
            if (cur.next[c] == null) return null;
            cur = cur.next[c];
        }
        return cur;
    }
}
```

### 13.3 O(1) 时间插入、删除与获取随机元素（LC 380）

```java
class RandomizedSet {
    private final List<Integer> list = new ArrayList<>();
    private final Map<Integer, Integer> pos = new HashMap<>();
    private final Random rand = new Random();

    public boolean insert(int val) {
        if (pos.containsKey(val)) return false;
        pos.put(val, list.size());
        list.add(val);
        return true;
    }

    public boolean remove(int val) {
        Integer idx = pos.get(val);
        if (idx == null) return false;
        // 核心技巧：把末尾元素挪到待删位置覆盖，再 O(1) 删除末尾
        int lastVal = list.get(list.size() - 1);
        list.set(idx, lastVal);
        pos.put(lastVal, idx);
        list.remove(list.size() - 1);
        pos.remove(val);
        return true;
    }

    public int getRandom() {
        return list.get(rand.nextInt(list.size()));
    }
}
```

---

## 十四、字符串、位运算与数学模板

### 14.1 字符串大数相加（LC 415）与 KMP 字符串匹配（LC 28）

```java
// 1. 大数字符串相加（LC 415）
String addStrings(String num1, String num2) {
    StringBuilder sb = new StringBuilder();
    int i = num1.length() - 1, j = num2.length() - 1, carry = 0;
    while (i >= 0 || j >= 0 || carry > 0) {
        int a = i >= 0 ? num1.charAt(i--) - '0' : 0;
        int b = j >= 0 ? num2.charAt(j--) - '0' : 0;
        int sum = a + b + carry;
        sb.append(sum % 10);
        carry = sum / 10;
    }
    return sb.reverse().toString();
}

// 2. KMP 模板（返回 pattern 在 text 中首次出现下标，不存在返回 -1，LC 28）
int kmpSearch(String text, String pattern) {
    int m = pattern.length();
    if (m == 0) return 0;
    int[] pi = new int[m]; // 前缀函数：pattern[0..i] 的最长相等真前后缀长度
    for (int i = 1, j = 0; i < m; i++) {
        while (j > 0 && pattern.charAt(i) != pattern.charAt(j)) j = pi[j - 1];
        if (pattern.charAt(i) == pattern.charAt(j)) j++;
        pi[i] = j;
    }
    for (int i = 0, j = 0; i < text.length(); i++) {
        while (j > 0 && text.charAt(i) != pattern.charAt(j)) j = pi[j - 1];
        if (text.charAt(i) == pattern.charAt(j)) j++;
        if (j == m) return i - m + 1;
    }
    return -1;
}
```

### 14.2 常用位运算 6 大速查公式

```java
// 1. 判断奇偶：       (n & 1) == 1 为奇数，== 0 为偶数
// 2. 消去最右侧的 1： n = n & (n - 1)          （LC 191 数1的个数 / LC 231 判2的幂）
// 3. 提取最右侧的 1： int lowbit = n & (-n);   （LC 260 分组异或 / 树状数组）
// 4. 取第 k 位(0起)： (n >> k) & 1
// 5. 第 k 位置 1/0：  n | (1 << k)   /   n & ~(1 << k)
// 6. 异或消成对数：   a ^ a == 0, a ^ 0 == a   （LC 136 只出现一次的数字）
```

### 14.3 数学高频手撕（快速幂 / 埃氏筛 / 摩尔投票 / 下一个排列 / 洗牌）

```java
// 1. 快速幂（LC 50，注意用 long 接住 -Integer.MIN_VALUE 防溢出）
double myPow(double x, int n) {
    long exp = n;
    if (exp < 0) { x = 1.0 / x; exp = -exp; }
    double ans = 1.0;
    while (exp > 0) {
        if ((exp & 1) == 1) ans *= x;
        x *= x;
        exp >>= 1;
    }
    return ans;
}

// 2. 埃氏筛统计 < n 的质数个数（LC 204）
int countPrimes(int n) {
    boolean[] isComposite = new boolean[n];
    int cnt = 0;
    for (int i = 2; i < n; i++) {
        if (!isComposite[i]) {
            cnt++;
            if ((long) i * i < n) {
                for (int j = i * i; j < n; j += i) isComposite[j] = true;
            }
        }
    }
    return cnt;
}

// 3. 摩尔投票法找出现次数 > n/2 的众数（LC 169）
int majorityElement(int[] nums) {
    int cand = 0, votes = 0;
    for (int x : nums) {
        if (votes == 0) cand = x;
        votes += (x == cand) ? 1 : -1;
    }
    return cand;
}

// 4. 下一个排列（LC 31，三步必背）
void nextPermutation(int[] nums) {
    int n = nums.length, i = n - 2;
    while (i >= 0 && nums[i] >= nums[i + 1]) i--;   // 1. 从右找首个降序位置 i
    if (i >= 0) {
        int j = n - 1;
        while (nums[j] <= nums[i]) j--;             // 2. 从右找首个大于 nums[i] 的数交换
        swap(nums, i, j);
    }
    for (int l = i + 1, r = n - 1; l < r; l++, r--) // 3. 反转右侧降序段使其最小
        swap(nums, l, r);
}

// 5. Fisher-Yates 等概率随机洗牌（LC 384）
void shuffle(int[] nums, Random rand) {
    for (int i = nums.length - 1; i > 0; i--) {
        int j = rand.nextInt(i + 1); // [0, i] 闭区间等概率随机
        swap(nums, i, j);
    }
}
```