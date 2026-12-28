---
title: Go 与 Python 高频算法手撕模板速查表（对照 Java 版）
description: 补齐全栈三语言手撕拼图：提供 Go 与 Python 版本的二分查找、滑动窗口、单调栈、并查集、堆/TopK、BFS/DFS、LRU 与高频 DP 干净模板与避坑提示。
---

# Go 与 Python 高频算法手撕模板速查表（对照 Java 版）

> **阅读梯度**：`Lv0 零基础` → `Lv2 社招进阶` ｜ **前置建议**：建议先读 [Java 面试高频算法模板速查表](/11-algorithms/02-java-algorithm-templates)
> **核心内容**：
> 1. 同一道面试题，Go / Python / Java 在**数据结构标准库、切片扩容与堆操作**上最容易手撕写崩的差异；
> 2. 8 大高频算法模板（二分、滑窗、单调栈、并查集、堆/TopK、层序 BFS、LRU、背包/区间 DP）的 **Go 与 Python 可直接背写级代码**；
> 3. 考前 10 分钟快速避坑清单（例如 Python `deque` vs `list.pop(0)`、Go 切片引用陷阱与 `container/heap` 接口坑）。

## 0. 为什么换语言手撕经常翻车？

算法思路和语言无关，但在 25 分钟白板/**`CoderPad`**（海外大厂常用的在线共享代码执行面试平台）面试里，真正把人写挂的往往是**语言标准库细节**：
- 在 Python 里图省事用 `list.pop(0)` 做 BFS 队列，结果时间复杂度从 `O(N)` 退化成 `O(N^2)` 超时；
- 在 Go 里 `append` 切片传进递归函数做回溯，回来时忘记恢复长度或直接保存了共享底层数组的切片，结果全变成最后一组答案；
- 在 Go 里手写 `container/heap` 忘了它是**最小堆**，或者混淆了 `heap.Push(&h, x)` 和 `h.Push(x)`。

<DiagramSlot
  id="algo-poly-01-three-lang-complexity-map"
  title="Java / Go / Python 算法常用容器与易错复杂度速查矩阵"
  type="对比矩阵图"
  goal="一眼看清三种后端语言在队列、栈、堆、集合、排序上的标准写法与性能坑位"
>
- **整体布局**：4 列对比表（数据结构操作 / Java / Go / Python），共 6 行（动态数组、双端队列、优先队列/堆、哈希表、字符串拼接、排序）。
- **核心元素与标注**：重点高亮红色警告单元格——Python `list.pop(0)` 为 `O(n)`（须用 `collections.deque`）、Go `container/heap` 须实现 5 个接口且通过 `heap.Push/Pop` 包函数调用、Go 字符串 `s[i]` 是 `byte` 不是 Unicode 字符（须转 `[]rune`）。
- **关键流向与高亮**：绿色勾选表示面试最优标准写法。
</DiagramSlot>

## 1. 二分查找（左闭右开下界模板：找第一个 `>= target`）

*(区间约定提示：本篇沿用 Go `sort.Search` / Python `bisect` 标准库风格的左闭右开 `[lo, hi)` 写法；而同系列 [02-Java 模板](/11-algorithms/02-java-algorithm-templates) 使用闭区间 `[l, r]` 写法——两种均完全等价，建议选定自己习惯的一套练到条件反射即可，千万别把两种混写！)*

<DiagramSlot
  id="algo-poly-02-sliding-window-pointer-trace"
  title="左闭右开二分与同向滑动窗口双指针移动轨迹图解"
  type="指针轨迹图"
  goal="彻底消灭 +1/-1 死循环：看懂 [left, right) 半开区间不变量与滑窗扩张/收缩时机"
>
- **整体布局**：上下两部分。上方为数组下标 `0..n` 展示左闭右开二分 `[lo, hi)` 收敛到第一个 `>= target` 位置；下方展示滑动窗口 `r` 右移扩窗纳入元素、`l` 右移缩窗恢复合法性的 3 步快照。
- **核心元素与标注**：上方高亮 `hi = len(nums)`（不是 `len-1`）、`mid = lo + (hi - lo) / 2`、不变量 `nums[0..lo-1] < target` 且 `nums[hi..n-1] >= target`。下方标注“扩窗更新答案/计数 → `while` 不满足条件缩窗 → 更新最优解”。
- **关键流向与高亮**：红色标注“切勿写错成 `while lo <= hi` 配 `hi = mid`”，避免死循环。
</DiagramSlot>

### Go
```go
func lowerBound(nums []int, target int) int {
	lo, hi := 0, len(nums) // [lo, hi) 左闭右开
	for lo < hi {
		mid := lo + (hi-lo)/2
		if nums[mid] < target {
			lo = mid + 1
		} else {
			hi = mid
		}
	}
	return lo
}
```

### Python
```python
def lower_bound(nums: list[int], target: int) -> int:
    lo, hi = 0, len(nums)  # 等价于 bisect.bisect_left(nums, target)
    while lo < hi:
        mid = lo + (hi - lo) // 2
        if nums[mid] < target:
            lo = mid + 1
        else:
            hi = mid
    return lo
```

## 2. 滑动窗口（最长无重复子串 / 最小覆盖通用骨架）

### Go
```go
func lengthOfLongestSubstring(s string) int {
	cnt := make(map[byte]int)
	left, ans := 0, 0
	for right := 0; right < len(s); right++ {
		cnt[s[right]]++
		for cnt[s[right]] > 1 { // 不满足合法条件时收缩左边界
			cnt[s[left]]--
			left++
		}
		if right-left+1 > ans {
			ans = right - left + 1
		}
	}
	return ans
}
```

### Python
```python
from collections import Counter

def length_of_longest_substring(s: str) -> int:
    cnt: dict[str, int] = {}
    left = ans = 0
    for right, ch in enumerate(s):
        cnt[ch] = cnt.get(ch, 0) + 1
        while cnt[ch] > 1:
            cnt[s[left]] -= 1
            left += 1
        ans = max(ans, right - left + 1)
    return ans
```

## 3. 单调栈（下一个更大元素 / 柱状图最大矩形）

### Go
```go
func dailyTemperatures(t []int) []int {
	ans := make([]int, len(t))
	stack := make([]int, 0, len(t)) // 存下标，保持温度单调递减
	for i, temp := range t {
		for len(stack) > 0 && temp > t[stack[len(stack)-1]] {
			j := stack[len(stack)-1]
			stack = stack[:len(stack)-1]
			ans[j] = i - j
		}
		stack = append(stack, i)
	}
	return ans
}
```

### Python
```python
def daily_temperatures(t: list[int]) -> list[int]:
    ans = [0] * len(t)
    stack: list[int] = []
    for i, temp in enumerate(t):
        while stack and temp > t[stack[-1]]:
            j = stack.pop()
            ans[j] = i - j
        stack.append(i)
    return ans
```

## 4. 并查集（Union-Find，路径压缩 + 简洁模板）

### Go
```go
type DSU struct{ parent []int }

func NewDSU(n int) *DSU {
	p := make([]int, n)
	for i := range p {
		p[i] = i
	}
	return &DSU{parent: p}
}
func (d *DSU) Find(x int) int {
	if d.parent[x] != x {
		d.parent[x] = d.Find(d.parent[x])
	}
	return d.parent[x]
}
func (d *DSU) Union(a, b int) bool {
	ra, rb := d.Find(a), d.Find(b)
	if ra == rb {
		return false
	}
	d.parent[ra] = rb
	return true
}
```

### Python
```python
class DSU:
    def __init__(self, n: int) -> None:
        self.parent = list(range(n))

    def find(self, x: int) -> int:
        if self.parent[x] != x:
            self.parent[x] = self.find(self.parent[x])
        return self.parent[x]

    def union(self, a: int, b: int) -> bool:
        ra, rb = self.find(a), self.find(b)
        if ra == rb:
            return False
        self.parent[ra] = rb
        return True
```

## 5. Top-K（优先队列 / 小顶堆）

### Go（最小堆保留最大的 K 个）
```go
type MinHeap []int
func (h MinHeap) Len() int           { return len(h) }
func (h MinHeap) Less(i, j int) bool { return h[i] < h[j] }
func (h MinHeap) Swap(i, j int)      { h[i], h[j] = h[j], h[i] }
func (h *MinHeap) Push(x any)        { *h = append(*h, x.(int)) }
func (h *MinHeap) Pop() any          { old := *h; x := old[len(old)-1]; *h = old[:len(old)-1]; return x }

func findKthLargest(nums []int, k int) int {
	h := &MinHeap{}
	heap.Init(h)
	for _, x := range nums {
		heap.Push(h, x) // 必须调包函数 heap.Push，不要调 h.Push
		if h.Len() > k {
			heap.Pop(h)
		}
	}
	return (*h)[0]
}
```

### Python（`heapq` 默认小顶堆）
```python
import heapq

def find_kth_largest(nums: list[int], k: int) -> int:
    h: list[int] = []
    for x in nums:
        heapq.heappush(h, x)
        if len(h) > k:
            heapq.heappop(h)
    return h[0]
```

## 6. BFS 层序 / 最短路 & LRU 缓存

### BFS 模板（Python 务必用 `deque`）
```python
from collections import deque

def bfs_shortest(grid: list[list[int]]) -> int:
    m, n = len(grid), len(grid[0])
    q = deque([(0, 0, 0)])
    seen = {(0, 0)}
    while q:
        r, c, d = q.popleft()  # O(1)，千万别用 list.pop(0)
        if (r, c) == (m - 1, n - 1):
            return d
        for dr, dc in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nr, nc = r + dr, c + dc
            if 0 <= nr < m and 0 <= nc < n and grid[nr][nc] == 0 and (nr, nc) not in seen:
                seen.add((nr, nc))
                q.append((nr, nc, d + 1))
    return -1
```

### Python 面试极速版 LRU（**`OrderedDict`**，Python 内置“能严格记住 Key 插入与访问顺序”的双向链表哈希字典）
```python
from collections import OrderedDict

class LRUCache:
    def __init__(self, capacity: int) -> None:
        self.cap = capacity
        self.od: OrderedDict[int, int] = OrderedDict()

    def get(self, key: int) -> int:
        if key not in self.od:
            return -1
        self.od.move_to_end(key)
        return self.od[key]

    def put(self, key: int, value: int) -> None:
        if key in self.od:
            self.od.move_to_end(key)
        self.od[key] = value
        if len(self.od) > self.cap:
            self.od.popitem(last=False)
```

> **提示**：面试官如果要求“不准用 `OrderedDict` / `LinkedHashMap`”，下面给出手写 `哈希表 + 双向链表（带 dummy head/tail 哨兵）` 版，以及 Go 版 BFS 与 LRU！

### Go BFS 模板
```go
func bfsShortest(grid [][]int) int {
	m, n := len(grid), len(grid[0])
	type cell struct{ r, c, d int }
	q := []cell{{0, 0, 0}}
	seen := make([][]bool, m)
	for i := range seen {
		seen[i] = make([]bool, n)
	}
	seen[0][0] = true
	dirs := [][2]int{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}
	for len(q) > 0 {
		cur := q[0]
		q = q[1:] // 算法题单次图遍历队列总元素 ≤ V 且函数结束整体 GC，可直接切片出队；长生命周期服务队列请改用 head 索引指针或环形缓冲防底层数组滞留泄漏！
		if cur.r == m-1 && cur.c == n-1 {
			return cur.d
		}
		for _, dir := range dirs {
			nr, nc := cur.r+dir[0], cur.c+dir[1]
			if nr >= 0 && nr < m && nc >= 0 && nc < n && grid[nr][nc] == 0 && !seen[nr][nc] {
				seen[nr][nc] = true
				q = append(q, cell{nr, nc, cur.d + 1})
			}
		}
	}
	return -1
}
```

### Go 手写双向链表 LRU
```go
type lruNode struct {
	key, val   int
	prev, next *lruNode
}

type LRUCache struct {
	cap        int
	m          map[int]*lruNode
	head, tail *lruNode // 哨兵头尾
}

func Constructor(capacity int) LRUCache {
	h, t := &lruNode{}, &lruNode{}
	h.next, t.prev = t, h
	return LRUCache{cap: capacity, m: make(map[int]*lruNode, capacity), head: h, tail: t}
}
func (c *LRUCache) remove(n *lruNode) { n.prev.next, n.next.prev = n.next, n.prev }
func (c *LRUCache) pushFront(n *lruNode) {
	n.prev, n.next = c.head, c.head.next
	c.head.next.prev, c.head.next = n, n
}
func (c *LRUCache) Get(key int) int {
	n, ok := c.m[key]
	if !ok {
		return -1
	}
	c.remove(n)
	c.pushFront(n)
	return n.val
}
func (c *LRUCache) Put(key, value int) {
	if n, ok := c.m[key]; ok {
		n.val = value
		c.remove(n)
		c.pushFront(n)
		return
	}
	n := &lruNode{key: key, val: value}
	c.m[key] = n
	c.pushFront(n)
	if len(c.m) > c.cap {
		old := c.tail.prev
		c.remove(old)
		delete(c.m, old.key)
	}
}
```

## 7. 回溯（子集 / 排列通用模板）与高频 DP（背包 / LIS / 编辑距离 / 区间 DP）

### Go & Python 回溯（子集模板）
```go
func subsets(nums []int) [][]int {
	var res [][]int
	var path []int
	var dfs func(int)
	dfs = func(start int) {
		tmp := make([]int, len(path))
		copy(tmp, path) // 必须拷贝，绝不能直接 append(res, path)！
		res = append(res, tmp)
		for i := start; i < len(nums); i++ {
			path = append(path, nums[i])
			dfs(i + 1)
			path = path[:len(path)-1]
		}
	}
	dfs(0)
	return res
}
```

```python
def subsets(nums: list[int]) -> list[list[int]]:
    res, path = [], []
    def dfs(start: int) -> None:
        res.append(path[:])  # 必须切片拷贝
        for i in range(start, len(nums)):
            path.append(nums[i])
            dfs(i + 1)
            path.pop()
    dfs(0)
    return res
```

### 高频 DP 四大核心骨架（Python 完整版 + Go 二维切片初始化提示）

*(Go 初始化提示：Go 定义二维 DP 表不像 Python 一行列表推导式，必须先 `dp := make([][]int, m+1)` 再逐行 `dp[i] = make([]int, n+1)`；表示“无效/极大代价”时建议写 `const INF = math.MaxInt / 2` 防止相加溢出！)*

```go
// Go 版 0-1 背包 & 二维 DP 切片初始化骨架
func knapsack01Go(weights, values []int, cap int) int {
	dp := make([]int, cap+1)
	for idx, w := range weights {
		v := values[idx]
		for j := cap; j >= w; j-- {
			if dp[j-w]+v > dp[j] {
				dp[j] = dp[j-w] + v
			}
		}
	}
	return dp[cap]
}
```
```python
# 1. 0-1 背包（容量 j 倒序，防同一物品重复选）
def knapsack_01(weights: list[int], values: list[int], cap: int) -> int:
    dp = [0] * (cap + 1)
    for w, v in zip(weights, values):
        for j in range(cap, w - 1, -1):
            dp[j] = max(dp[j], dp[j - w] + v)
    return dp[cap]

# 2. 完全背包（容量 j 正序，物品可无限选）
def knapsack_unbounded(weights: list[int], values: list[int], cap: int) -> int:
    dp = [0] * (cap + 1)
    for w, v in zip(weights, values):
        for j in range(w, cap + 1):
            dp[j] = max(dp[j], dp[j - w] + v)
    return dp[cap]

# 3. 编辑距离（二维经典字符串 DP）
def min_distance(a: str, b: str) -> int:
    m, n = len(a), len(b)
    dp = [[0] * (n + 1) for _ in range(m + 1)]
    for i in range(m + 1): dp[i][0] = i
    for j in range(n + 1): dp[0][j] = j
    for i in range(1, m + 1):
        for j in range(1, n + 1):
            if a[i - 1] == b[j - 1]:
                dp[i][j] = dp[i - 1][j - 1]
            else:
                dp[i][j] = 1 + min(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])
    return dp[m][n]

# 4. 区间 DP 通用框架（按区间长度 len 从小到大枚举）
def interval_dp_template(arr: list[int]) -> int:
    n = len(arr)
    dp = [[0] * n for _ in range(n)]
    for length in range(2, n + 1):
        for l in range(0, n - length + 1):
            r = l + length - 1
            for k in range(l, r):
                dp[l][r] = max(dp[l][r], dp[l][k] + dp[k + 1][r])  # 按题意加合并代价
    return dp[0][n - 1]
```

## 8. 考前 3 分钟避坑清单

1. **Go 回溯保存结果**：必须 `tmp := make([]int, len(path)); copy(tmp, path); res = append(res, tmp)`，绝不能直接 `append(res, path)`！
2. **Go `int` 最小值 / 最大值**：用 `math.MinInt` / `math.MaxInt`，别手写容易少个零的魔数。
3. **Python 整数除法与负数取模**：`-1 // 2` 在 Python 里是 `-1`（向下取整），不是 `0`（Java/Go 是向零截断），涉及负数二分或进制转换务必留心 `int(a / b)`。
4. **Python 递归深度限制**：默认 1000，写树/图 DFS 时开头加 `sys.setrecursionlimit(200_000)` 或改迭代栈。
