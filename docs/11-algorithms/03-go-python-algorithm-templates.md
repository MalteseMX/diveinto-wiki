---
title: Go 与 Python 高频算法手撕模板速查表（对照 Java 版）
description: 补齐全栈三语言手撕拼图：提供 Go 与 Python 版本的二分查找、滑动窗口、单调栈、并查集、堆/TopK、BFS/DFS、LRU 与高频 DP 干净模板与避坑提示。
---

# Go 与 Python 高频算法手撕模板速查表（对照 Java 版）

> **阅读梯度**：`Lv0 零基础` → `Lv2 社招进阶` ｜ **前置建议**：建议先读《Java 面试高频算法模板速查表》
> **核心内容**：
> 1. 同一道面试题，Go / Python / Java 在**数据结构标准库、切片扩容与堆操作**上最容易手撕写崩的差异；
> 2. 8 大高频算法模板（二分、滑窗、单调栈、并查集、堆/TopK、层序 BFS、LRU、背包/区间 DP）的 **Go 与 Python 可直接背写级代码**；
> 3. 考前 10 分钟快速避坑清单（例如 Python `deque` vs `list.pop(0)`、Go 切片引用陷阱与 `container/heap` 接口坑）。

## 0. 为什么换语言手撕经常翻车？

算法思路和语言无关，但在 25 分钟白板/CoderPad 面试里，真正把人写挂的往往是**语言标准库细节**：
- 在 Python 里图省事用 `list.pop(0)` 做 BFS 队列，结果时间复杂度从 $O(N)$ 退化成 $O(N^2)$ 超时；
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

### Python 面试极速版 LRU（`OrderedDict`）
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

> **提示**：面试官如果要求“不准用 `OrderedDict` / `LinkedHashMap`”，再切换到手写 `哈希表 + 双向链表（带 dummy head/tail 哨兵）`。

## 7. 考前 3 分钟避坑清单

1. **Go 回溯保存结果**：必须 `tmp := make([]int, len(path)); copy(tmp, path); res = append(res, tmp)`，绝不能直接 `append(res, path)`！
2. **Go `int` 最小值 / 最大值**：用 `math.MinInt` / `math.MaxInt`，别手写容易少个零的魔数。
3. **Python 整数除法与负数取模**：`-1 // 2` 在 Python 里是 `-1`（向下取整），不是 `0`（Java/Go 是向零截断），涉及负数二分或进制转换务必留心 `int(a / b)`。
4. **Python 递归深度限制**：默认 1000，写树/图 DFS 时开头加 `sys.setrecursionlimit(200_000)` 或改迭代栈。
