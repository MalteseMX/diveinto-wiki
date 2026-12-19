# LeetCode 面试手撕算法全景题单

> **面向人群**：准备互联网技术面试手撕代码的算法初学者 / 转岗 / 校招 / 社招同学。
**核心目标**：不仅给你刷什么题，更专治**「题目看得懂，但不知道该用什么算法」**的卡壳痛点。
**融合来源**：CodeTop 大厂面经高频榜 + LeetCode 热题 100 / 面试经典 150 + 灵茶山艾府《科学刷题》分类体系 + 代码随想录。
**收录规模**：共 **14 大类 · 57 小类 · 428 道** 去重精选面试题（简单 93 / 中等 283 / 困难 52；其中 `🔥🔥🔥` 绝对必考 128 题、`🔥🔥` 大厂高频 142 题、`🔥` 巩固进阶 158 题）。
**配套代码模板**：👉 [Java 面试高频算法模板速查表](./java-algorithm-templates.md)**阅读建议**：每个小类按 **入门模板题 → 面试高频题 → 变式进阶题** 顺序编排。每一题都标注了**「破题信号」**，刷题时先盖住方法，训练自己从题干里抓取触发词。
> 

---

## 目录导航

- [模块零：初学者「看题想方法」总纲（刷题前必看）](about:blank#%E6%A8%A1%E5%9D%97%E9%9B%B6%E5%88%9D%E5%AD%A6%E8%80%85%E7%9C%8B%E9%A2%98%E6%83%B3%E6%96%B9%E6%B3%95%E6%80%BB%E7%BA%B2%E5%88%B7%E9%A2%98%E5%89%8D%E5%BF%85%E7%9C%8B)
- **第一阶段：线性结构与基础技巧**
    - [一、数组、哈希表与前缀和](about:blank#%E4%B8%80%E6%95%B0%E7%BB%84%E5%93%88%E5%B8%8C%E8%A1%A8%E4%B8%8E%E5%89%8D%E7%BC%80%E5%92%8C)
    - [二、双指针（Two Pointers）](about:blank#%E4%BA%8C%E5%8F%8C%E6%8C%87%E9%92%88two-pointers)
    - [三、滑动窗口（Sliding Window）](about:blank#%E4%B8%89%E6%BB%91%E5%8A%A8%E7%AA%97%E5%8F%A3sliding-window)
    - [四、链表（Linked List）](about:blank#%E5%9B%9B%E9%93%BE%E8%A1%A8linked-list)
- **第二阶段：栈、队列、堆与二分**
    - [五、栈、队列与单调结构](about:blank#%E4%BA%94%E6%A0%88%E9%98%9F%E5%88%97%E4%B8%8E%E5%8D%95%E8%B0%83%E7%BB%93%E6%9E%84)
    - [六、堆（优先队列）与面试手撕排序](about:blank#%E5%85%AD%E5%A0%86%E4%BC%98%E5%85%88%E9%98%9F%E5%88%97%E4%B8%8E%E9%9D%A2%E8%AF%95%E6%89%8B%E6%92%95%E6%8E%92%E5%BA%8F)
    - [七、二分查找与二分答案（Binary Search）](about:blank#%E4%B8%83%E4%BA%8C%E5%88%86%E6%9F%A5%E6%89%BE%E4%B8%8E%E4%BA%8C%E5%88%86%E7%AD%94%E6%A1%88binary-search)
- **第三阶段：树、图与搜索**
    - [八、二叉树与二叉搜索树（Binary Tree & BST）](about:blank#%E5%85%AB%E4%BA%8C%E5%8F%89%E6%A0%91%E4%B8%8E%E4%BA%8C%E5%8F%89%E6%90%9C%E7%B4%A2%E6%A0%91binary-tree--bst)
    - [九、网格图与通用图论（Graph）](about:blank#%E4%B9%9D%E7%BD%91%E6%A0%BC%E5%9B%BE%E4%B8%8E%E9%80%9A%E7%94%A8%E5%9B%BE%E8%AE%BAgraph)
    - [十、回溯算法（Backtracking）](about:blank#%E5%8D%81%E5%9B%9E%E6%BA%AF%E7%AE%97%E6%B3%95backtracking)
- **第四阶段：最优化双雄与高频工程专项**
    - [十一、贪心算法（Greedy）](about:blank#%E5%8D%81%E4%B8%80%E8%B4%AA%E5%BF%83%E7%AE%97%E6%B3%95greedy)
    - [十二、动态规划（Dynamic Programming）](about:blank#%E5%8D%81%E4%BA%8C%E5%8A%A8%E6%80%81%E8%A7%84%E5%88%92dynamic-programming)
    - [十三、数据结构设计与工程手撕（Design）](about:blank#%E5%8D%81%E4%B8%89%E6%95%B0%E6%8D%AE%E7%BB%93%E6%9E%84%E8%AE%BE%E8%AE%A1%E4%B8%8E%E5%B7%A5%E7%A8%8B%E6%89%8B%E6%92%95design)
    - [十四、字符串专项、位运算与数学思维](about:blank#%E5%8D%81%E5%9B%9B%E5%AD%97%E7%AC%A6%E4%B8%B2%E4%B8%93%E9%A1%B9%E4%BD%8D%E8%BF%90%E7%AE%97%E4%B8%8E%E6%95%B0%E5%AD%A6%E6%80%9D%E7%BB%B4)

**热度图例**：`🔥🔥🔥` 面试绝对必考（盲写不出错）｜`🔥🔥` 大厂高频常客｜`🔥` 经典巩固/进阶变式

---

## 模块零：初学者「看题想方法」总纲（刷题前必看）

当你拿到一道陌生面试题，大脑一片空白时，**不要急着写代码**，按下面 3 步快速扫描题干，80% 的题都能在 2 分钟内锁定方向。

### 0.1 第一步：看「题目怎么问」+「给什么结构」

| 题干特征 / 关键词 | 第一时间联想的算法 | 典型例题 |
| --- | --- | --- |
| 「判断是否存在某值 / 统计出现次数 / 找配对」 | **哈希表** | LC 1 两数之和、LC 49 字母异位词分组 |
| 「**连续**子数组 / 子串」+ 问最长 / 最短 / 个数 + 元素非负或看字符频次 | **滑动窗口** | LC 3 无重复最长子串、LC 209、LC 76 |
| 「**连续**子数组和」+ **数组中含负数** | **前缀和 + 哈希表**（滑窗失效！） | LC 560 和为 K 的子数组 |
| 「多次对区间 `[l, r]` 统一加减一个值」 | **差分数组** | LC 1094 拼车、LC 1109 航班预订 |
| 「有序数组配对 / 原地 `O(1)` 空间修改 / 合并两有序序列」 | **双指针** | LC 15 三数之和、LC 283 移动零 |
| 「数组有序 / 旋转有序 / 要求 `O(log n)`」 | **二分查找** | LC 33、LC 34、LC 153 |
| 「**最大值的最小值** / **最小值的最大值** / 至少需要多少天或速度」 | **二分答案** | LC 875 吃香蕉、LC 410 分割数组最大值 |
| 「括号匹配 / 表达式计算 / 撤销与嵌套结构」 | **栈** | LC 20 有效括号、LC 394 字符串解码 |
| 「找每个元素左边/右边**第一个更大/更小**的值」 | **单调栈** | LC 739 每日温度、LC 84 柱状图最大矩形 |
| 「固定窗口内动态求最大值/最小值」 | **单调队列** | LC 239 滑动窗口最大值 |
| 「Top K（第 K 大/前 K 高频）/ 动态中位数 / 多路有序合并」 | **堆（优先队列）** / 快速选择 | LC 215、LC 23、LC 295 |
| 「链表改指针 / 判环 / 找中点 / 倒数第 K / 分组翻转」 | **虚拟头节点 + 快慢指针 + 反转模板** | LC 206、LC 141、LC 25 |
| 「树形结构 / 父子节点关系 / 按层遍历」 | **二叉树递归（DFS）或层序（BFS）** | LC 102、LC 236 LCA、LC 124 |
| 「二维网格上下左右连通块（岛屿/染色）」 | **网格 DFS** | LC 200 岛屿数量、LC 695 |
| 「网格/图中的**最少步数 / 最短距离**（每步代价相同）」 | **BFS / 多源 BFS** | LC 994 腐烂的橘子、LC 542 |
| 「任务/课程有先后依赖顺序，问能否完成或输出顺序」 | **拓扑排序** | LC 207、LC 210 课程表 |
| 「动态合并集合、查询两点是否连通、求连通块数」 | **并查集** | LC 547 省份数量、LC 684 冗余连接 |
| 「带正权边的图求单源最短路」 | **Dijkstra（堆优化）** | LC 743 网络延迟时间 |
| 「返回**所有**可能的组合 / 排列 / 子集 / 分割 / 合法路径」 | **回溯算法** | LC 46 全排列、LC 78 子集、LC 39 |
| 「求最值 / 最少操作次数」，且排序后局部最优直观成立 | **贪心算法** | LC 55 跳跃游戏、LC 435 无重叠区间 |
| 「求最值 / **方案数** / 能否凑出」，且贪心能举出反例 | **动态规划（DP）** | LC 322 零钱兑换、LC 300 LIS、LC 72 |
| 「设计一个类，要求 `get/put/insert/delete` 达到 `O(1)`」 | **哈希表 + 双向链表 / 数组 / Trie** | LC 146 LRU、LC 208 Trie、LC 380 |
| 「只出现一次的数 / 不用加减乘除 / 空间 `O(1)` 状态标记」 | **位运算** | LC 136、LC 191 |

### 0.2 第二步：看「数据规模 `n`」反推时间复杂度

面试题的数据范围往往直接泄露天机（一般 1 秒允许约 `10^7 ~ 10^8` 次基本操作）：

| 数据规模 `n` | 允许的最高复杂度 | 大概率对应的算法 |
| --- | --- | --- |
| `n ≤ 15 ~ 20` | `O(2^n)` 或 `O(n!)` | **回溯暴搜**、子集枚举、状压 DP |
| `n ≤ 100 ~ 500` | `O(n^3)` | 区间 DP、Floyd 最短路、三重枚举 |
| `n ≤ 1000 ~ 5000` | `O(n^2)` | **二维 DP**（LCS/编辑距离/背包）、中心扩散、双层循环 |
| `n ≤ 10^5` | `O(n log n)` 或 `O(n)` | **排序+双指针/贪心、二分、堆、滑窗、单调栈、前缀和、线性 DP、树/图遍历** |
| `n ≤ 10^9` 以上 | `O(log n)` 或 `O(1)` | **二分答案**、快速幂、数学规律、位运算 |

### 0.3 第三步：初学者最易混淆的 5 组算法辨析

1. **滑动窗口 vs 前缀和 + 哈希表**
    - 看到「连续子数组和」先检查**有没有负数**！
    - **全是正数/非负数**：窗口越长和越大（具有单调性）→ 用**滑动窗口** `O(n)` 空间 `O(1)`。
    - **包含负数**：窗口拉长和可能反而变小，失去单调性 → 必须用**前缀和 + 哈希表**（或前缀和 + 单调队列）。
2. **贪心 vs 动态规划**
    - 拿到最值题，先试着想一个最直观的贪心策略，**立刻尝试举反例**（比如用硬币面值 `[1, 3, 4]` 凑 `6`，贪心选 `4+1+1=3` 枚，实际最优 `3+3=2` 枚）。
    - 能举出反例 → 立刻切到**动态规划**；举不出反例且排序后决策单调 → **贪心**。
3. **回溯 vs 动态规划**
    - 问「请输出**所有**方案 / 组合 / 路径」→ 只能**回溯**（因为必须枚举出每一个具体解）。
    - 只问「有**多少种**方案 / 最长是多少 / 最小代价是多少 / 能不能凑出」→ 优先**动态规划**（重叠子问题合并计数，避免指数级超时）。
4. **DFS vs BFS**
    - 求「有多少个连通块、最大面积、是否存在路径、所有路径」→ **DFS**（代码短、好写）。
    - 求「无权图/网格中从起点到终点的**最少步数 / 最短路径**」或「逐层扩散（腐烂橘子）」→ **BFS**（第一次到达终点必是最短）。
5. **二叉树自顶向下（前序） vs 自底向上（后序）**
    - 如果当前节点需要把信息（如当前路径和、深度）**往下传给孩子** → **自顶向下（传参递归）**。
    - 如果当前节点需要**先拿到左右子树的答案再合并**（如树高、直径、LCA、最大路径和）→ **自底向上（带返回值递归）**。

---

# 第一阶段：线性结构与基础技巧

---

## 一、数组、哈希表与前缀和

> 🎯 **什么时候想到它？**
> 
> - 需要 `O(1)` 判断「某个元素以前出现过没」、统计频次、做键值映射 → **哈希表**。
> - 频繁问「某一段连续区间的和」，或「**含负数**的数组中找和等于/整除 `k` 的连续子数组」→ **前缀和（+ 哈希表）**。
> - 频繁对数组的多个连续区间 `[l, r]` 统一加减一个值，最后问整个数组状态 → **差分数组**。
> - 题目给二维矩阵，要求按某种顺序遍历或原地旋转/标记 → **矩阵模拟与原地技巧**。
> 
> 💡 **一句话心法**：哈希表用「空间换时间」消除内层循环；前缀和把「区间求和」变成「两数相减 `pre[r] - pre[l]`」，从而转化成经典的两数之和问题！
> 

### 1.1 哈希查找与频次统计

**小类识别特征**：寻找配对元素、判断字符组成是否相同（异位词）、去重或统计出现次数。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 1. 两数之和**](https://leetcode.cn/problems/two-sum/) | 简单 | 🔥🔥🔥 | 找两个数相加等于 `target` → 遍历 `x` 时查哈希表里有没有 `target - x` |
| ☐ | [**LC 217. 存在重复元素**](https://leetcode.cn/problems/contains-duplicate/) | 简单 | 🔥 | 判断数组是否有重复值 → 哈希集合 `Set` 一遍扫描 |
| ☐ | [**LC 242. 有效的字母异位词**](https://leetcode.cn/problems/valid-anagram/) | 简单 | 🔥🔥 | 判断两串字母出现次数是否完全一致 → 长度 26 数组/哈希表计数 |
| ☐ | [**LC 349. 两个数组的交集**](https://leetcode.cn/problems/intersection-of-two-arrays/) | 简单 | 🔥 | 求两数组去重后的公共元素 → 哈希集合查重 |
| ☐ | [**LC 350. 两个数组的交集 II**](https://leetcode.cn/problems/intersection-of-two-arrays-ii/) | 简单 | 🔥 | 求交集且保留重复次数 → 哈希表记录每个数出现次数 |
| ☐ | [**LC 202. 快乐数**](https://leetcode.cn/problems/happy-number/) | 简单 | 🔥 | 迭代过程可能陷入死循环 → 哈希集合记录出现过的数判环（也可快慢指针） |
| ☐ | [**LC 383. 赎金信**](https://leetcode.cn/problems/ransom-note/) | 简单 | 🔥 | 判断字符串 B 的字符频次是否覆盖字符串 A → 26 位频次数组 |
| ☐ | [**LC 205. 同构字符串**](https://leetcode.cn/problems/isomorphic-strings/) | 简单 | 🔥 | 字符一一双射关系 → 维护两个方向的哈希映射 |
| ☐ | [**LC 49. 字母异位词分组**](https://leetcode.cn/problems/group-anagrams/) | 中等 | 🔥🔥🔥 | 把字母组成相同的词归为一组 → 排序后的字符串或频次签名作为哈希 Key |
| ☐ | [**LC 454. 四数相加 II**](https://leetcode.cn/problems/4sum-ii/) | 中等 | 🔥🔥 | 四个独立数组选数和为 0 → 分两组 `A+B` 存哈希表，再枚举 `-(C+D)` 降维到 `O(n^2)` |
| ☐ | [**LC 128. 最长连续序列**](https://leetcode.cn/problems/longest-consecutive-sequence/) | 中等 | 🔥🔥🔥 | 要求 `O(n)` 找最长连续整数段 → 哈希表去重，只从 `x-1` 不存在的「起点」往后数 |
| ☐ | [**LC 219. 存在重复元素 II**](https://leetcode.cn/problems/contains-duplicate-ii/) | 简单 | 🔥 | 相同元素下标差 `≤ k` → 哈希表记录元素最近一次出现的下标 |

### 1.2 前缀和与「前缀和 + 哈希表」

**小类识别特征**：题目出现「**连续子数组和**」且**数组可能含负数/零**，或者多次查询静态区间和。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 303. 区域和检索 - 数组不可变**](https://leetcode.cn/problems/range-sum-query-immutable/) | 简单 | 🔥 | 多次静态查询区间 `[l, r]` 的和 → 一维前缀和标准模板 |
| ☐ | [**LC 724. 寻找数组的中心下标**](https://leetcode.cn/problems/find-pivot-index/) | 简单 | 🔥 | 左侧元素和等于右侧元素和 → 前缀和 + 总和一次遍历 |
| ☐ | [**LC 304. 二维区域和检索 - 矩阵不可变**](https://leetcode.cn/problems/range-sum-query-2d-immutable/) | 中等 | 🔥🔥 | 多次静态查询子矩阵和 → 二维前缀和容斥公式模板 |
| ☐ | [**LC 238. 除自身以外数组的乘积**](https://leetcode.cn/problems/product-of-array-except-self/) | 中等 | 🔥🔥🔥 | 不让用除法求其余元素乘积 → 前缀积 × 后缀积 |
| ☐ | [**LC 560. 和为 K 的子数组**](https://leetcode.cn/problems/subarray-sum-equals-k/) | 中等 | 🔥🔥🔥 | 含负数！连续子数组和为 `k` → 转化为找前面有多少个 `preSum - k`（前缀和+哈希表模板） |
| ☐ | [**LC 525. 连续数组**](https://leetcode.cn/problems/contiguous-array/) | 中等 | 🔥🔥 | 0 和 1 数量相等的最长子数组 → 把 `0` 看成 `-1`，转化为和为 `0` 的最长子数组 |
| ☐ | [**LC 523. 连续的子数组和**](https://leetcode.cn/problems/continuous-subarray-sum/) | 中等 | 🔥🔥 | 子数组和为 `k` 的倍数 → 同余定理：两个前缀和模 `k` 余数相同，记录最早下标 |
| ☐ | [**LC 974. 和可被 K 整除的子数组**](https://leetcode.cn/problems/subarray-sums-divisible-by-k/) | 中等 | 🔥🔥 | 统计和被 `k` 整除的子数组个数 → 前缀和取模（注意负数修正）+ 哈希表计数 |
| ☐ | [**LC 1248. 统计「优美子数组」**](https://leetcode.cn/problems/count-number-of-nice-subarrays/) | 中等 | 🔥 | 恰好含 `k` 个奇数的子数组 → 奇数看作 `1`、偶数看作 `0`，化归为 LC 560 |
| ☐ | [**LC 930. 和相同的二元子数组**](https://leetcode.cn/problems/binary-subarrays-with-sum/) | 中等 | 🔥 | 0/1 数组中统计和为 `goal` 的子数组 → 前缀和 + 哈希表（也可用滑窗） |

### 1.3 差分数组（区间批量修改）

**小类识别特征**：给你一堆区间操作 `[l, r, val]`，表示把 `[l, r]` 内所有元素同时加上 `val`，最后求某个值或最大值。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 1109. 航班预订统计**](https://leetcode.cn/problems/corporate-flight-bookings/) | 中等 | 🔥🔥 | 多次对区间 `[first, last]` 批量增加座位数 → 一维差分数组模板题 |
| ☐ | [**LC 1094. 拼车**](https://leetcode.cn/problems/car-pooling/) | 中等 | 🔥🔥 | 每组乘客在 `[from, to)` 占用人数 → 差分标记上下车，求前缀和是否超载 |
| ☐ | [**LC 2848. 与车相交的点**](https://leetcode.cn/problems/points-that-intersect-with-cars/) | 简单 | 🔥 | 多辆车停在区间 `[start, end]`，问覆盖了多少整数点 → 差分后统计前缀和 > 0 的点 |
| ☐ | [**LC 253. 会议室 II *(VIP/经典)***](https://leetcode.cn/problems/meeting-rooms-ii/) | 中等 | 🔥🔥 | 求同时进行的最大会议数 → 差分/扫描线统计区间最大重叠数（也可用最小堆） |
| ☐ | [**LC 2381. 字母移位 II**](https://leetcode.cn/problems/shifting-letters-ii/) | 中等 | 🔥 | 多次对字符串区间整体前移/后移字符 → 差分累计每个位置的净偏移量 |
| ☐ | [**LC 2251. 花期内花的数目**](https://leetcode.cn/problems/number-of-flowers-in-full-bloom/) | 困难 | 🔥 | 区间覆盖次数查询且坐标很大（`10^9`） → 离散化/有序字典差分或二分 |

### 1.4 矩阵遍历与原地数组技巧

**小类识别特征**：二维数组按螺旋/对角线走、原地旋转 90 度、或者要求 `O(1)` 额外空间记录状态。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 54. 螺旋矩阵**](https://leetcode.cn/problems/spiral-matrix/) | 中等 | 🔥🔥🔥 | 顺时针由外向内打印矩阵 → 维护上下左右四个边界 `top/bottom/left/right` 收缩 |
| ☐ | [**LC 59. 螺旋矩阵 II**](https://leetcode.cn/problems/spiral-matrix-ii/) | 中等 | 🔥🔥 | 按螺旋顺序填充 `1..n^2` → 同 LC 54 四边界收缩模拟 |
| ☐ | [**LC 48. 旋转图像**](https://leetcode.cn/problems/rotate-image/) | 中等 | 🔥🔥🔥 | 原地顺时针旋转 90 度 → 「先沿主对角线转置，再每行左右翻转」 |
| ☐ | [**LC 73. 矩阵置零**](https://leetcode.cn/problems/set-matrix-zeroes/) | 中等 | 🔥🔥 | 要求 `O(1)` 空间将含 0 行列全置零 → 用第一行、第一列本身充当标记数组 |
| ☐ | [**LC 498. 对角线遍历**](https://leetcode.cn/problems/diagonal-traverse/) | 中等 | 🔥🔥 | 沿 45 度交替遍历矩阵 → 规律：同一条反对角线上 `i + j` 为定值，奇偶决定方向 |
| ☐ | [**LC 189. 轮转数组**](https://leetcode.cn/problems/rotate-array/) | 中等 | 🔥🔥 | 原地向右轮转 `k` 步 → 「三次翻转法」：整体翻 + 前 k 翻 + 后 n-k 翻 |
| ☐ | [**LC 289. 生命游戏**](https://leetcode.cn/problems/game-of-life/) | 中等 | 🔥 | 原地同步更新下一代状态 → 用复合状态码（如 2 表示活转死）避免覆盖旧值 |
| ☐ | [**LC 442. 数组中重复的数据**](https://leetcode.cn/problems/find-all-duplicates-in-an-array/) | 中等 | 🔥🔥 | 值域 `[1, n]` 且要求 `O(1)` 空间找重复 → 原地哈希：把 `nums[abs(x)-1]` 取负号做标记 |
| ☐ | [**LC 448. 找到所有数组中消失的数字**](https://leetcode.cn/problems/find-all-numbers-disappeared-in-an-array/) | 简单 | 🔥 | 值域 `[1, n]` 找缺失数 → 同 LC 442 原地取负标记法 |

---

## 二、双指针（Two Pointers）

> 🎯 **什么时候想到它？**
> 
> - 数组**已经有序**（或排序后不破坏答案），需要找两数/三数/四数组合满足目标 → **相向双指针**。
> - 要求**原地**（`O(1)` 额外空间）删除元素、去重、移动零、按奇偶分区 → **同向快慢指针**。
> - 给了**两个有序数组/字符串**，要合并、求交集、判断子序列 → **双序列双指针**。
> - 问**回文串**（从中间向两边对称扩展）或统计连续相同段 → **背向/中心扩散指针、分组循环**。
> 
> 💡 **一句话心法**：双指针的本质是通过**利用有序性或单调性，一次性排除一整批不可能的组合**，把 `O(n^2)` 暴力降到 `O(n)`。
> 

### 2.1 同向快慢指针（原地修改 / 分区）

**小类识别特征**：一个 `fast` 指针负责扫描探索，一个 `slow` 指针维护「已处理好的有效区域边界」。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 27. 移除元素**](https://leetcode.cn/problems/remove-element/) | 简单 | 🔥🔥 | 原地删掉等于 `val` 的元素 → `fast` 扫，不等于 `val` 就覆写到 `slow` |
| ☐ | [**LC 26. 删除有序数组中的重复项**](https://leetcode.cn/problems/remove-duplicates-from-sorted-array/) | 简单 | 🔥🔥 | 有序数组原地去重（保留 1 个）→ `nums[fast] != nums[slow]` 时写入 |
| ☐ | [**LC 80. 删除有序数组中的重复项 II**](https://leetcode.cn/problems/remove-duplicates-from-sorted-array-ii/) | 中等 | 🔥🔥 | 有序数组原地去重（最多保留 2 个）→ 对比 `nums[fast]` 与 `nums[slow - 2]` |
| ☐ | [**LC 283. 移动零**](https://leetcode.cn/problems/move-zeroes/) | 简单 | 🔥🔥🔥 | 原地把所有 0 移到末尾且保序 → 非零元素交换/前移到 `slow` 位置 |
| ☐ | [**LC 75. 颜色分类**](https://leetcode.cn/problems/sort-colors/) | 中等 | 🔥🔥🔥 | 只有 0/1/2 三种元素要求一趟原地排序 → 荷兰国旗三指针 `p0 / curr / p2` |
| ☐ | [**LC 905. 按奇偶排序数组**](https://leetcode.cn/problems/sort-array-by-parity/) | 简单 | 🔥 | 偶数放前奇数放后，原地分区 → 首尾双指针或快慢指针交换 |
| ☐ | [**LC 844. 比较含退格的字符串**](https://leetcode.cn/problems/backspace-string-compare/) | 简单 | 🔥 | 含 `#` 退格且要求 `O(1)` 空间比较 → 从后往前双指针跳过被删字符 |

### 2.2 相向双指针（有序配对 / 极值夹逼）

**小类识别特征**：`left` 从最左、`right` 从最右往中间夹逼，根据当前结果偏大还是偏小决定移动哪一端。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 125. 验证回文串**](https://leetcode.cn/problems/valid-palindrome/) | 简单 | 🔥🔥 | 忽略非字母数字判断对称 → 首尾相向双指针跳过无关字符逐一比对 |
| ☐ | [**LC 344. 反转字符串**](https://leetcode.cn/problems/reverse-string/) | 简单 | 🔥 | 原地反转字符数组 → 首尾双指针交换向中间靠拢 |
| ☐ | [**LC 167. 两数之和 II - 输入有序数组**](https://leetcode.cn/problems/two-sum-ii-input-array-is-sorted/) | 中等 | 🔥🔥 | 有序数组找两数和 = `target` → 和太大 `right--`，和太小 `left++` |
| ☐ | [**LC 977. 有序数组的平方**](https://leetcode.cn/problems/squares-of-a-sorted-array/) | 简单 | 🔥🔥 | 含负数的有序数组平方后排序 → 最大平方值一定在数组最左或最右两端 |
| ☐ | [**LC 15. 三数之和**](https://leetcode.cn/problems/3sum/) | 中等 | 🔥🔥🔥 | 找不重复的三元组和为 0 → 排序 + 固定一个数 + 相向双指针 + **关键去重逻辑** |
| ☐ | [**LC 16. 最接近的三数之和**](https://leetcode.cn/problems/3sum-closest/) | 中等 | 🔥🔥 | 三数和最接近 `target` → 排序 + 固定一数 + 相向双指针动态更新最小差值 |
| ☐ | [**LC 18. 四数之和**](https://leetcode.cn/problems/4sum/) | 中等 | 🔥 | 找不重复四元组 → 排序 + 两层固定 + 相向双指针（注意剪枝与防溢出） |
| ☐ | [**LC 611. 有效三角形的个数**](https://leetcode.cn/problems/valid-triangle-number/) | 中等 | 🔥🔥 | 选三条边满足 `a + b > c` → 排序后固定最长边 `c`，相向双指针统计满足的对数 |
| ☐ | [**LC 11. 盛最多水的容器**](https://leetcode.cn/problems/container-with-most-water/) | 中等 | 🔥🔥🔥 | 两条垂线围最大面积 → 谁短移谁（移长边面积只会更小，一次性排除所有劣解） |
| ☐ | [**LC 42. 接雨水**](https://leetcode.cn/problems/trapping-rain-water/) | 困难 | 🔥🔥🔥 | 计算每个柱子上方积水 → 相向双指针维护 `leftMax / rightMax`（也可用单调栈） |
| ☐ | [**LC 680. 验证回文串 II**](https://leetcode.cn/problems/valid-palindrome-ii/) | 简单 | 🔥 | 最多删一个字符能否成回文 → 首尾失配时，分别尝试跳过左边或跳过右边 |

### 2.3 双序列双指针

**小类识别特征**：同时给了两个数组/字符串 `A` 和 `B`，各放一个指针 `i`、`j` 同步推进。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 88. 合并两个有序数组**](https://leetcode.cn/problems/merge-sorted-array/) | 简单 | 🔥🔥🔥 | 把 `nums2` 原地合并进 `nums1` → **倒序双指针**从后往前填，避免覆盖未读元素 |
| ☐ | [**LC 392. 判断子序列**](https://leetcode.cn/problems/is-subsequence/) | 简单 | 🔥🔥 | 判断 `s` 是否为 `t` 的非连续子序列 → 两指针分别扫 `s` 和 `t`，匹配则 `i++` |
| ☐ | [**LC 986. 区间列表的交集**](https://leetcode.cn/problems/interval-list-intersections/) | 中等 | 🔥 | 两个已排序区间列表求交集 → 双指针比较区间，谁右端点小谁先往前移 |
| ☐ | [**LC 524. 通过删除字母匹配到字典里最长单词**](https://leetcode.cn/problems/longest-word-in-dictionary-through-deleting/) | 中等 | 🔥 | 判断字典中哪些单词是原串子序列 → 双序列双指针子序列匹配 |
| ☐ | [**LC 925. 长按键入**](https://leetcode.cn/problems/long-pressed-name/) | 简单 | 🔥 | 判断键入串是否为名字长按某些字母得到 → 双指针同步比对并消费重复字符 |
| ☐ | [**LC 2540. 最小公共值**](https://leetcode.cn/problems/minimum-common-value/) | 简单 | 🔥 | 两个升序数组找最小公共元素 → 谁小移谁，相等即最小 |

### 2.4 中心扩散与分组循环

**小类识别特征**：回文子串从中心向两侧展开；或者按「连续相同/连续满足某规律的段」一段一段切分数组。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 5. 最长回文子串**](https://leetcode.cn/problems/longest-palindromic-substring/) | 中等 | 🔥🔥🔥 | 找最长回文连续子串 → 枚举所有中心点（分奇/偶两种长度）向两边扩散 |
| ☐ | [**LC 647. 回文子串**](https://leetcode.cn/problems/palindromic-substrings/) | 中等 | 🔥🔥 | 统计有多少个回文子串 → 枚举每个中心向两边扩散，每成功一次计数 +1 |
| ☐ | [**LC 443. 压缩字符串**](https://leetcode.cn/problems/string-compression/) | 中等 | 🔥🔥 | 原地把连续相同字符压缩成 `a3b2` → 分组循环（外层找段起点，内层数段长）+ 写指针 |
| ☐ | [**LC 1446. 连续字符**](https://leetcode.cn/problems/consecutive-characters/) | 简单 | 🔥 | 求只包含一种字符的最长非空子串 → 分组循环基础入门题 |
| ☐ | [**LC 845. 数组中的最长山脉**](https://leetcode.cn/problems/longest-mountain-in-array/) | 中等 | 🔥 | 先严格递增再严格递减的最长子数组 → 分组循环分别统计上坡与下坡段 |
| ☐ | [**LC 228. 汇总区间**](https://leetcode.cn/problems/summary-ranges/) | 简单 | 🔥 | 把有序数组连续整数合并成 `"a->b"` → 分组循环模板题 |

---

## 三、滑动窗口（Sliding Window）

> 🎯 **什么时候想到它？**
> 
> 1. 题目明确问**「连续子数组」**或**「连续子串」**（注意：子序列不能用滑窗！）。
> 2. 满足**单调性**：窗口向右扩大时，某种指标单调变大（如全正数数组之和、窗口内不同字符种类数、窗口内 0 的个数），因此当条件不满足时，只需单调收缩左边界，左指针**绝不回头**。
> 
> 💡 **一句话心法**：记住灵神三步曲——**「入窗（更新右端）→ 判合法并出窗（收缩左端）→ 更新答案」**。
> ⚠️ **避坑提醒**：只要数组出现**负数**且问「子数组和」，滑窗的单调性就失效了，立刻转去 **1.2 前缀和 + 哈希表**！
> 

### 3.1 定长滑动窗口

**小类识别特征**：题目直接给出了窗口的**固定长度 `k`**（或者需要拼出一个长度固定的目标串 `p`）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 643. 子数组最大平均数 I**](https://leetcode.cn/problems/maximum-average-subarray-i/) | 简单 | 🔥 | 固定长度 `k` 的连续子数组最大和 → 定长滑窗最简入门模板 |
| ☐ | [**LC 1456. 定长子串中元音的最大数目**](https://leetcode.cn/problems/maximum-number-of-vowels-in-a-substring-of-given-length/) | 中等 | 🔥 | 固定长度 `k` 的子串内统计元音个数 → 右进一个、左出一个维护元音计数 |
| ☐ | [**LC 1343. 大小为 K 且平均值大于等于阈值的子数组数目**](https://leetcode.cn/problems/number-of-sub-arrays-of-size-k-and-average-greater-than-or-equal-to-threshold/) | 中等 | 🔥 | 固定长度 `k` 统计满足和 `≥ k * threshold` 的窗口数 → 定长滑窗计数 |
| ☐ | [**LC 2379. 得到 K 个黑块的最少涂色次数**](https://leetcode.cn/problems/minimum-recolors-to-get-k-consecutive-black-blocks/) | 简单 | 🔥 | 转化：找长度 `k` 的窗口中白色块（`'W'`）最少的那个 |
| ☐ | [**LC 1052. 爱生气的书店老板**](https://leetcode.cn/problems/grumpy-bookstore-owner/) | 中等 | 🔥🔥 | 老板可连续 `minutes` 分钟不生气 → 找长度为 `minutes` 窗口内原本「生气损失顾客数」最大 |
| ☐ | [**LC 1423. 可获得的最大点数**](https://leetcode.cn/problems/maximum-points-you-can-obtain-from-cards/) | 中等 | 🔥🔥 | 逆向思维！从首尾拿 `k` 张牌最大 = 中间留下连续 `n - k` 张牌的和**最小** |
| ☐ | [**LC 2461. 长度为 K 子数组中的最大和**](https://leetcode.cn/problems/maximum-sum-of-distinct-subarrays-with-length-k/) | 中等 | 🔥 | 长度固定 `k` 且窗口内元素互不相同 → 定长滑窗 + 哈希表维护元素频次 |
| ☐ | [**LC 567. 字符串的排列**](https://leetcode.cn/problems/permutation-in-string/) | 中等 | 🔥🔥 | 判断 `s2` 是否包含 `s1` 的异位词 → 固定长度 `len(s1)` 滑窗比对 26 字母频次 |
| ☐ | [**LC 438. 找到字符串中所有字母异位词**](https://leetcode.cn/problems/find-all-anagrams-in-a-string/) | 中等 | 🔥🔥🔥 | 找出 `s` 中所有 `p` 的异位词起点 → 固定长度 `len(p)` 滑窗 + 字符频次匹配 |
| ☐ | [**LC 30. 串联所有单词的子串**](https://leetcode.cn/problems/substring-with-concatenation-of-all-words/) | 困难 | 🔥 | 多个等长单词拼接成的子串 → 按单个单词长度分组做**单词级**定长滑窗 |

### 3.2 不定长滑窗——求最长 / 最大（越短越合法）

**小类识别特征**：求**最长**子串/子数组；窗口越长越容易违规（比如出现重复字符、超过 `k` 个 0），一旦违规就 `while` 收缩左边界直到重新合法，然后更新最大长度。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 3. 无重复字符的最长子串**](https://leetcode.cn/problems/longest-substring-without-repeating-characters/) | 中等 | 🔥🔥🔥 | **面试滑窗第一题**：连续子串 + 最长 + 无重复 → 右端入窗出现重复就收缩左端 |
| ☐ | [**LC 1493. 删掉一个元素以后全为 1 的最长子数组**](https://leetcode.cn/problems/longest-subarray-of-1s-after-deleting-one-element/) | 中等 | 🔥 | 转化：窗口内最多包含 `1` 个 `0` 的最长子数组长度减 1 |
| ☐ | [**LC 1004. 最大连续 1 的个数 III**](https://leetcode.cn/problems/max-consecutive-ones-iii/) | 中等 | 🔥🔥 | 最多把 `k` 个 0 翻转成 1 → 转化为「窗口内最多有 `k` 个 0 的最长子数组」 |
| ☐ | [**LC 904. 水果成篮**](https://leetcode.cn/problems/fruit-into-baskets/) | 中等 | 🔥🔥 | 只有两个篮子装连续果树 → 转化为「最多包含 2 种不同数字的最长子数组」 |
| ☐ | [**LC 1695. 删除子数组的最大得分**](https://leetcode.cn/problems/maximum-erasure-value/) | 中等 | 🔥 | 元素互不相同的连续子数组最大和 → LC 3 变体，多维护一个窗口元素和 |
| ☐ | [**LC 2958. 最多 K 个重复元素的最长子数组**](https://leetcode.cn/problems/length-of-longest-subarray-with-at-most-k-frequency/) | 中等 | 🔥 | 每个元素频次 `≤ k` 的最长子数组 → 哈希表统计，当前元素频次超 `k` 就收缩左端 |
| ☐ | [**LC 424. 替换后的最长重复字符**](https://leetcode.cn/problems/longest-repeating-character-replacement/) | 中等 | 🔥🔥 | 最多替换 `k` 次让子串全相同 → 条件：`窗口长度 - 窗口内最高频字符数 ≤ k` |
| ☐ | [**LC 2024. 考试的最大困扰度**](https://leetcode.cn/problems/maximize-the-confusion-of-an-exam/) | 中等 | 🔥 | 最多改 `k` 次得到最长连续 `'T'` 或 `'F'` → 窗口内 `'T'` 和 `'F'` 较少数 `≤ k` |
| ☐ | [**LC 1658. 将 x 减到 0 的最小操作数**](https://leetcode.cn/problems/minimum-operations-to-reduce-x-to-zero/) | 中等 | 🔥🔥 | 逆向思维！首尾移除和为 `x` 的最少元素 = 中间保留和为 `sum - x` 的**最长**子数组 |
| ☐ | [**LC 1838. 最高频元素的频数**](https://leetcode.cn/problems/frequency-of-the-most-frequent-element/) | 中等 | 🔥 | 排序后，让窗口内所有元素都加到等于右端点 `nums[right]`，总增量 `≤ k` |

### 3.3 不定长滑窗——求最短 / 最小（越长越合法）

**小类识别特征**：求**最短**子串/子数组；窗口越长越容易达标（比如和 `≥ target`、包含了目标串所有字符），一旦达标就先记录答案并不断 `while` 尝试收缩左边界榨干最小长度。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 209. 长度最小的子数组**](https://leetcode.cn/problems/minimum-size-subarray-sum/) | 中等 | 🔥🔥🔥 | 正整数数组求和 `≥ target` 的最短子数组 → 越长越合法的滑窗标准模板 |
| ☐ | [**LC 76. 最小覆盖子串**](https://leetcode.cn/problems/minimum-window-substring/) | 困难 | 🔥🔥🔥 | **大厂手撕高频 Hard**：包含 `t` 所有字符的最短子串 → 达标后疯狂收缩左边界 |
| ☐ | [**LC 1234. 替换子串得到平衡字符串**](https://leetcode.cn/problems/replace-the-substring-for-balanced-string/) | 中等 | 🔥 | 替换一段最短子串使 `Q/W/E/R` 均等 → 窗口**外部**各字符数量均 `≤ n/4` 即合法 |
| ☐ | [**LC 2875. 无限数组的最短子数组**](https://leetcode.cn/problems/minimum-size-subarray-in-infinite-array/) | 中等 | 🔥 | 循环数组找和为 `target` 的最短子数组 → 拆成整数倍整圈 + 拼接两倍数组滑窗 |
| ☐ | [**LC 1574. 删除最短的子数组使剩余数组有序**](https://leetcode.cn/problems/shortest-subarray-to-be-removed-to-make-array-sorted/) | 中等 | 🔥 | 保留前后两段有序前缀与后缀，双指针/滑窗寻找中间要删的最短段 |
| ☐ | [**LC 632. 最小区间**](https://leetcode.cn/problems/smallest-range-covering-elements-from-k-lists/) | 困难 | 🔥 | 含 `k` 个有序列表各至少 1 个数的最小区间 → 归并排序后转化为 LC 76 最小覆盖 |

### 3.4 不定长滑窗——求子数组个数（含「恰好 K 个」转化套路）

**小类识别特征**：问「有多少个连续子数组满足条件」。

- **越短越合法**：固定 `right` 时，合法左端点是 `[left, right]`，新增 `right - left + 1` 个。
- **越长越合法**：固定 `right` 时，当滑窗缩到恰好不合法停下，合法左端点是 `[0, left - 1]`，新增 `left` 个。
- **恰好等于 `k`**：转化为 **`至多 k 个 − 至多 k−1 个`**（或 **`至少 k 个 − 至少 k+1 个`**）！

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 713. 乘积小于 K 的子数组**](https://leetcode.cn/problems/subarray-product-less-than-k/) | 中等 | 🔥🔥 | 正整数数组乘积 `< k` 的个数（越短越合法）→ 每次累加 `right - left + 1` |
| ☐ | [**LC 1358. 包含所有三种字符的子字符串数目**](https://leetcode.cn/problems/number-of-substrings-containing-all-three-characters/) | 中等 | 🔥 | 至少含 `a/b/c` 各一个的子串数（越长越合法）→ 缩到不合法后累加 `left` |
| ☐ | [**LC 2962. 统计最大元素出现至少 K 次的子数组**](https://leetcode.cn/problems/count-subarrays-where-max-element-appears-at-least-k-times/) | 中等 | 🔥 | 最大值出现 `≥ k` 次（越长越合法）→ 滑窗计数标准模板 |
| ☐ | [**LC 2302. 统计得分小于 K 的子数组数目**](https://leetcode.cn/problems/count-subarrays-with-score-less-than-k/) | 困难 | 🔥 | `子数组和 × 长度 < k`（正数数组，越短越合法）→ 同 LC 713 套路 |
| ☐ | [**LC 992. K 个不同整数的子数组**](https://leetcode.cn/problems/subarrays-with-k-different-integers/) | 困难 | 🔥🔥 | **恰好**包含 `k` 种不同整数 → 经典套路：`atMost(k) - atMost(k - 1)` |
| ☐ | [**LC 3306. 元音辅音字符串计数 II**](https://leetcode.cn/problems/count-of-substrings-containing-every-vowel-and-k-consonants-ii/) | 中等 | 🔥 | 含全部 5 个元音且**恰好** `k` 个辅音 → `atLeast(k) - atLeast(k + 1)` 滑窗 |

---

## 四、链表（Linked List）

> 🎯 **什么时候想到它？**
题目输入直接就是 `ListNode* head`！链表题**不存在想不到方法**，最大的杀手是**空指针、断链、头节点特判写错**。
> 
> 
> 💡 **一句话心法**：
> 
> 1. 只要头节点可能改变（删除/反转/合并），**无脑先建虚拟头节点 `dummy`**！
> 2. 改指针前，**先画图，再把 `next` 存成临时变量**，绝对不丢链！
> 3. 面试链表高频套路基本由 4 块积木拼成：**虚拟头节点 + 反转模板 + 快慢指针 + 归并**。

### 4.1 虚拟头节点与基础增删合并

**小类识别特征**：删除节点、合并有序链表、按值分割链表、链表模拟加法。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 203. 移除链表元素**](https://leetcode.cn/problems/remove-linked-list-elements/) | 简单 | 🔥 | 删除所有值为 `val` 的节点 → 虚拟头节点 `dummy` 统一处理头节点被删情况 |
| ☐ | [**LC 237. 删除链表中的节点**](https://leetcode.cn/problems/delete-node-in-a-linked-list/) | 中等 | 🔥 | 不给头节点只给待删节点 → 脑筋急转弯：把下一个节点的值抄过来，删掉下一个节点 |
| ☐ | [**LC 83. 删除排序链表中的重复元素**](https://leetcode.cn/problems/remove-duplicates-from-sorted-list/) | 简单 | 🔥🔥 | 重复值保留 1 个 → `cur.val == cur.next.val` 就跳过 `cur.next` |
| ☐ | [**LC 82. 删除排序链表中的重复元素 II**](https://leetcode.cn/problems/remove-duplicates-from-sorted-list-ii/) | 中等 | 🔥🔥🔥 | 只要重复就**全部删光** → 必须用 `dummy`，遇到重复用 `while` 把同值全跳过 |
| ☐ | [**LC 21. 合并两个有序链表**](https://leetcode.cn/problems/merge-two-sorted-lists/) | 简单 | 🔥🔥🔥 | 两个升序链表合一 → `dummy` + 尾指针拉链式拼接（归并核心子过程） |
| ☐ | [**LC 2. 两数相加**](https://leetcode.cn/problems/add-two-numbers/) | 中等 | 🔥🔥🔥 | 逆序链表表示大整数相加 → 同步遍历 + 进位变量 `carry`，别漏掉最后的 `carry > 0` |
| ☐ | [**LC 445. 两数相加 II**](https://leetcode.cn/problems/add-two-numbers-ii/) | 中等 | 🔥🔥 | 正序链表表示大整数相加 → 反转两链表变 LC 2，或者用两个栈辅助 |
| ☐ | [**LC 86. 分隔链表**](https://leetcode.cn/problems/partition-list/) | 中等 | 🔥 | 小于 `x` 放左边、其余放右边且保序 → 拆成两个带 `dummy` 的小链表再首尾相接 |
| ☐ | [**LC 328. 奇偶链表**](https://leetcode.cn/problems/odd-even-linked-list/) | 中等 | 🔥🔥 | 奇数位节点在前、偶数位在后 → 维护 `odd` 和 `even` 两条链最后拼接 |

### 4.2 链表反转三部曲（大厂手撕王牌）

**小类识别特征**：反转整条链、反转中间一段、两两交换、每 `k` 个一组翻转。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 206. 反转链表**](https://leetcode.cn/problems/reverse-linked-list/) | 简单 | 🔥🔥🔥 | **手撕必会地基**：三指针 `pre / cur / nxt` 迭代写法 + 递归写法都要会盲写 |
| ☐ | [**LC 92. 反转链表 II**](https://leetcode.cn/problems/reverse-linked-list-ii/) | 中等 | 🔥🔥🔥 | 反转第 `left` 到 `right` 段 → 找到 `left` 前驱 `p0`，局部反转后重接两端接口 |
| ☐ | [**LC 24. 两两交换链表中的节点**](https://leetcode.cn/problems/swap-nodes-in-pairs/) | 中等 | 🔥🔥 | 相邻节点两两互换 → `dummy` + 三指针局部改向（也是 K=2 的特例） |
| ☐ | [**LC 25. K 个一组翻转链表**](https://leetcode.cn/problems/reverse-nodes-in-k-group/) | 困难 | 🔥🔥🔥 | **字节/大厂手撕 Top 3**：先统计剩余长度够不够 `k`，每组复用 LC 92 反转并接回 |
| ☐ | [**LC 61. 旋转链表**](https://leetcode.cn/problems/rotate-list/) | 中等 | 🔥 | 向右移动 `k` 个位置 → 先连成环，算长度 `n`，在新尾节点处断开 |

### 4.3 链表快慢指针（找中点 / 判环 / 倒数第 K）

**小类识别特征**：只遍历一次找倒数第 N 个、找链表中点、判断链表有没有环、折叠重排链表。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 876. 链表的中间结点**](https://leetcode.cn/problems/middle-of-the-linked-list/) | 简单 | 🔥🔥 | 找中点 → `fast` 每次走 2 步、`slow` 每次走 1 步（许多难题的子模块） |
| ☐ | [**LC 19. 删除链表的倒数第 N 个结点**](https://leetcode.cn/problems/remove-nth-node-from-end-of-list/) | 中等 | 🔥🔥🔥 | 一趟扫描删倒数第 `n` 个 → `fast` 先走 `n` 步，再与 `slow` 同速走（配合 `dummy`） |
| ☐ | [**LC 141. 环形链表**](https://leetcode.cn/problems/linked-list-cycle/) | 简单 | 🔥🔥🔥 | 判断有没有环 → 快慢指针若在环内相遇则必有环 |
| ☐ | [**LC 142. 环形链表 II**](https://leetcode.cn/problems/linked-list-cycle-ii/) | 中等 | 🔥🔥🔥 | 找**入环的第一个节点** → 相遇后一指针回 `head`，两指针同速再走相遇即为入口 |
| ☐ | [**LC 234. 回文链表**](https://leetcode.cn/problems/palindrome-linked-list/) | 简单 | 🔥🔥🔥 | `O(1)` 空间判链表回文 → 组合拳：`LC 876 找中点` + `LC 206 反转后半段` + 逐一比较 |
| ☐ | [**LC 143. 重排链表**](https://leetcode.cn/problems/reorder-list/) | 中等 | 🔥🔥🔥 | `L0→Ln→L1→Ln-1...` → 组合拳：`找中点` + `反转后半段` + `交错合并两链表` |
| ☐ | [**LC 287. 寻找重复数**](https://leetcode.cn/problems/find-the-duplicate-number/) | 中等 | 🔥🔥 | 看似数组题实则链表判环！`i -> nums[i]` 建图，重复数就是入环口（同 LC 142） |

### 4.4 链表相交、排序与深拷贝

**小类识别特征**：两条链找公共交点、要求 `O(n log n)` 排序链表、带额外随机指针的链表复制。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 160. 相交链表**](https://leetcode.cn/problems/intersection-of-two-linked-lists/) | 简单 | 🔥🔥🔥 | 找两链表首个公共节点 → 浪漫双指针：`pA` 走完切 `headB`，`pB` 走完切 `headA`，路程相等必相遇 |
| ☐ | [**LC 148. 排序链表**](https://leetcode.cn/problems/sort-list/) | 中等 | 🔥🔥🔥 | `O(n log n)` 排序链表 → **链表的归并排序**：`找中点断开` + 递归排左右 + `LC 21 合并` |
| ☐ | [**LC 147. 对链表进行插入排序**](https://leetcode.cn/problems/insertion-sort-list/) | 中等 | 🔥 | 维护已排序区间，逐个取出后续节点从头寻找插入位置 |
| ☐ | [**LC 138. 随机链表的复制**](https://leetcode.cn/problems/copy-list-with-random-pointer/) | 中等 | 🔥🔥🔥 | 节点多一个 `random` 指针 → 方法一：哈希表 `旧节点 -> 新节点`；方法二：`O(1)` 穿插复制再拆分 |
| ☐ | [**LC 430. 扁平化多级双向链表**](https://leetcode.cn/problems/flatten-a-multilevel-doubly-linked-list/) | 中等 | 🔥 | 节点带 `child` 子链 → 遇到 `child` 递归展开或用栈保存 `next` 指针 |

---

# 第二阶段：栈、队列、堆与二分

---

## 五、栈、队列与单调结构

> 🎯 **什么时候想到它？**
> 
> - 括号成对抵消、嵌套解码（`3[a2[c]]`）、算术表达式求值、路径简化（`../`）→ **普通栈**（后进先出 LIFO）。
> - 题目核心是**「对每个元素，找它左边/右边第一个比它大/小的元素」**，或者算柱状图面积/接雨水 → **单调栈**！
> - 需要一边滑动窗口，一边 `O(1)` 知道**当前窗口里的最大值或最小值** → **单调队列**！
> 
> 💡 **一句话心法**：单调栈的本质是**「及时淘汰没有用的数据」**——如果后面来了一个更高的柱子，前面比它矮的柱子就永远不可能成为更后面元素的「最近更高者」，直接出栈！
> 

### 5.1 普通栈与队列基础模拟

**小类识别特征**：成对抵消（括号/相邻重复）、辅助栈维护极值、栈与队列互相转换、模拟入栈出栈合法性。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 20. 有效的括号**](https://leetcode.cn/problems/valid-parentheses/) | 简单 | 🔥🔥🔥 | 括号嵌套匹配 → 左括号入栈，右括号看栈顶是否配对 |
| ☐ | [**LC 155. 最小栈**](https://leetcode.cn/problems/min-stack/) | 中等 | 🔥🔥🔥 | `O(1)` 返回栈内最小值 → 同步维护一个辅助栈记录当前前缀最小值 |
| ☐ | [**LC 232. 用栈实现队列**](https://leetcode.cn/problems/implement-queue-using-stacks/) | 简单 | 🔥🔥🔥 | 两个栈倒腾：`inStack` 负责入，`outStack` 为空时一次性把 `inStack` 倒进去 |
| ☐ | [**LC 225. 用队列实现栈**](https://leetcode.cn/problems/implement-stack-using-queues/) | 简单 | 🔥 | 入队后把前面 `size - 1` 个元素重新出队再入队到尾部 |
| ☐ | [**LC 1047. 删除字符串中的所有相邻重复项**](https://leetcode.cn/problems/remove-all-adjacent-duplicates-in-string/) | 简单 | 🔥 | 相邻相同字符「消消乐」 → 与栈顶相同就弹栈，否则入栈 |
| ☐ | [**LC 71. 简化路径**](https://leetcode.cn/problems/simplify-path/) | 中等 | 🔥🔥 | Unix 文件路径含 `.` 和 `..` → 按 `/` 切分，遇 `..` 弹栈返回上一级 |
| ☐ | [**LC 946. 验证栈序列**](https://leetcode.cn/problems/validate-stack-sequences/) | 中等 | 🔥🔥 | 给入栈和出栈序列判合法性 → 模拟入栈，只要栈顶等于当前待出元素就循环弹栈 |
| ☐ | [**LC 735. 小行星碰撞**](https://leetcode.cn/problems/asteroid-collision/) | 中等 | 🔥🔥 | 正负方向相撞抵消 → 右行入栈，左行与栈顶右行循环碰撞 |

### 5.2 表达式求值与嵌套解析（大厂常考手撕）

**小类识别特征**：逆波兰式、加减乘除带括号计算器、多层嵌套字符串解码。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 150. 逆波兰表达式求值**](https://leetcode.cn/problems/evaluate-reverse-polish-notation/) | 中等 | 🔥🔥 | 后缀表达式求值 → 遇数字入栈，遇运算符弹出两个数计算后压回 |
| ☐ | [**LC 394. 字符串解码**](https://leetcode.cn/problems/decode-string/) | 中等 | 🔥🔥🔥 | `3[a2[c]]` 多层括号嵌套展开 → 遇 `[` 把当前倍数和前缀压栈，遇 `]` 弹栈拼接 |
| ☐ | [**LC 227. 基本计算器 II**](https://leetcode.cn/problems/basic-calculator-ii/) | 中等 | 🔥🔥🔥 | 无括号但含 `+ - * /` 优先级 → 乘除直接与栈顶运算，加减把带符号数入栈，最后求和 |
| ☐ | [**LC 224. 基本计算器**](https://leetcode.cn/problems/basic-calculator/) | 困难 | 🔥🔥🔥 | 含括号的 `+ -` 计算 → 遇 `(` 把当前结果与括号前符号压栈，遇 `)` 弹栈合并 |
| ☐ | [**LC 32. 最长有效括号**](https://leetcode.cn/problems/longest-valid-parentheses/) | 困难 | 🔥🔥🔥 | 求最长合法括号子串 → 栈底永远放「最后一个未匹配右括号的下标」作参照物（也可 DP） |
| ☐ | [**LC 1190. 反转每对括号间的子串**](https://leetcode.cn/problems/reverse-substrings-between-each-pair-of-parentheses/) | 中等 | 🔥 | 嵌套括号逐层反转 → 栈记录左括号位置，遇右括号反转对应区间 |

### 5.3 单调栈（寻找最近更大/更小 & 矩形面积 & 最小字典序）

**小类识别特征**：看到「下一个更高温度 / 下一个更大元素 / 最大矩形 / 积水 / 删掉 k 位使数字最小」，**立刻条件反射单调栈**！

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 739. 每日温度**](https://leetcode.cn/problems/daily-temperatures/) | 中等 | 🔥🔥🔥 | **单调栈入门第一题**：找右边第一个比当天高的温度 → 维护单调递减栈存下标 |
| ☐ | [**LC 496. 下一个更大元素 I**](https://leetcode.cn/problems/next-greater-element-i/) | 简单 | 🔥🔥 | 找数组元素右侧首个更大值 → 单调递减栈 + 哈希表存映射 |
| ☐ | [**LC 503. 下一个更大元素 II**](https://leetcode.cn/problems/next-greater-element-ii/) | 中等 | 🔥🔥 | **循环数组**找下一个更大值 → 遍历两遍数组（下标取模 `% n`）+ 单调栈 |
| ☐ | [**LC 901. 股票价格跨度**](https://leetcode.cn/problems/online-stock-span/) | 中等 | 🔥 | 找左侧连续小于等于今天的天数 → 单调递减栈存 `(价格, 跨度)` |
| ☐ | [**LC 84. 柱状图中最大的矩形**](https://leetcode.cn/problems/largest-rectangle-in-histogram/) | 困难 | 🔥🔥🔥 | **面积类核心模板**：对每根柱子找「左/右第一个比它矮的柱子」决定最大宽度（另见 LC 42 接雨水） |
| ☐ | [**LC 85. 最大矩形**](https://leetcode.cn/problems/maximal-rectangle/) | 困难 | 🔥🔥 | 0/1 矩阵最大全 1 矩形 → 逐行累加高度转化为做 `m` 次 LC 84 柱状图最大矩形 |
| ☐ | [**LC 402. 移掉 K 位数字**](https://leetcode.cn/problems/remove-k-digits/) | 中等 | 🔥🔥🔥 | 删 `k` 位让剩下数字最小 → **最小字典序单调栈**：高位比低位大就弹栈删掉（贪心+单调栈） |
| ☐ | [**LC 316. 去除重复字母**](https://leetcode.cn/problems/remove-duplicate-letters/) | 中等 | 🔥🔥 | 去重且字典序最小 → 单调递增栈 + 仅当栈顶字符「后面还会出现」时才敢弹出 |
| ☐ | [**LC 907. 子数组的最小值之和**](https://leetcode.cn/problems/sum-of-subarray-minimums/) | 中等 | 🔥 | 贡献法！单调栈找每个元素作为最小值能向左右辐射的范围 `(i - L) * (R - i)` |
| ☐ | [**LC 2104. 子数组范围和**](https://leetcode.cn/problems/sum-of-subarray-ranges/) | 中等 | 🔥 | 所有子数组 `max - min` 之和 → 两次单调栈分别算最大值贡献 − 最小值贡献 |

### 5.4 单调队列（滑动窗口动态极值）

**小类识别特征**：需要在**不断滑动的区间内实时获取最大值或最小值**（时间要求 `O(n)`）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 239. 滑动窗口最大值**](https://leetcode.cn/problems/sliding-window-maximum/) | 困难 | 🔥🔥🔥 | **单调队列唯一指定模板题**：双端队列维护单调递减下标，队头过期出队、队尾更小出队 |
| ☐ | [**LC 1438. 绝对差不超过限制的最长连续子数组**](https://leetcode.cn/problems/longest-continuous-subarray-with-absolute-diff-less-than-or-equal-to-limit/) | 中等 | 🔥🔥 | 窗口内 `max - min ≤ limit` → 滑窗 + **两个单调队列**分别维护窗口最大值和最小值 |
| ☐ | [**LC 862. 和至少为 K 的最短子数组**](https://leetcode.cn/problems/shortest-subarray-with-sum-at-least-k/) | 困难 | 🔥🔥 | **含负数**求最短子数组和 `≥ k` → 前缀和 + 单调递增队列（不能直接用普通滑窗！） |
| ☐ | [**LC 1696. 跳跃游戏 VI**](https://leetcode.cn/problems/jump-game-vi/) | 中等 | 🔥 | 每次最多跳 `k` 步求最大得分 → `dp[i] = nums[i] + max(dp[i-k..i-1])`，用单调队列优化 DP |

---

## 六、堆（优先队列）与面试手撕排序

> 🎯 **什么时候想到它？**
> 
> - 看到 **「第 K 大 / 第 K 小 / 前 K 个高频 / 最小的 K 个数」** → **堆**（或快速选择）。
> - 数据不断动态到来，需要随时问当前集合的**最大值、最小值或中位数** → **单堆 / 对顶双堆**。
> - 需要合并 `K` 个已经排好序的链表或数组 → **最小堆做 K 路归并**。
> - 面试官直接让你 **手撕快速排序 / 归并排序 / 堆排序**（极高概率原题！）。
> 
> 💡 **一句话心法**：找**前 K 大用大小为 K 的小顶堆**（守门员机制：比堆顶大的才有资格踢掉堆顶进场）；找**前 K 小用大顶堆**。
> 

### 6.1 Top K 与快速选择

**小类识别特征**：从 `n` 个元素中挑出排名第 `k` 或前 `k` 个，不要求整个数组完全有序。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 215. 数组中的第K个最大元素**](https://leetcode.cn/problems/kth-largest-element-in-an-array/) | 中等 | 🔥🔥🔥 | **CodeTop Top 5 必考**：掌握「大小 K 小顶堆 `O(n log k)`」+「三路快排快速选择 `O(n)`」两种写法 |
| ☐ | [**LC 347. 前 K 个高频元素**](https://leetcode.cn/problems/top-k-frequent-elements/) | 中等 | 🔥🔥🔥 | 统计频次后取前 K → 哈希表计数 + 大小 K 小顶堆（或桶排序 `O(n)`） |
| ☐ | [**LC 703. 数据流中的第 K 大元素**](https://leetcode.cn/problems/kth-largest-element-in-a-stream/) | 简单 | 🔥 | 动态插入新数并实时返回第 K 大 → 始终维护大小为 K 的小顶堆，堆顶即答案 |
| ☐ | [**LC 973. 最接近原点的 K 个点**](https://leetcode.cn/problems/k-closest-points-to-origin/) | 中等 | 🔥🔥 | 按欧氏距离找前 K 小 → 大小 K 大顶堆或快速选择 |
| ☐ | [**LC 692. 前K个高频单词**](https://leetcode.cn/problems/top-k-frequent-words/) | 中等 | 🔥 | 频次高的在前、频次相同字典序小在前 → 自定义堆比较器 |
| ☐ | [**LC 1046. 最后一块石头的重量**](https://leetcode.cn/problems/last-stone-weight/) | 简单 | 🔥 | 每次选最重的两块相撞放回差值 → 大顶堆模拟入门题 |
| ☐ | [**LC 451. 根据字符出现频率排序**](https://leetcode.cn/problems/sort-characters-by-frequency/) | 中等 | 🔥 | 按频次降序重构字符串 → 哈希统计 + 大顶堆或桶排序 |

### 6.2 多路归并与对顶堆

**小类识别特征**：多个有序序列合并成一个；或者动态数据流随时要查**中位数**。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 23. 合并 K 个升序链表**](https://leetcode.cn/problems/merge-k-sorted-lists/) | 困难 | 🔥🔥🔥 | **大厂超高频**：最小堆存每个链表的当前头节点，每次弹出最小并把其 `next` 入堆（也可分治合并） |
| ☐ | [**LC 373. 查找和最小的 K 对数字**](https://leetcode.cn/problems/find-k-pairs-with-smallest-sums/) | 中等 | 🔥🔥 | 两有序数组配对找和最小前 K 个 → 转化为 `m` 路有序序列归并，最小堆扩展 |
| ☐ | [**LC 295. 数据流的中位数**](https://leetcode.cn/problems/find-median-from-data-stream/) | 困难 | 🔥🔥🔥 | 动态加数 + `O(1)` 查中位数 → **对顶双堆**：大顶堆存较小一半、小顶堆存较大一半，保持数量差 `≤ 1` |
| ☐ | [**LC 480. 滑动窗口中位数**](https://leetcode.cn/problems/sliding-window-median/) | 困难 | 🔥 | 滑动窗口版 LC 295 → 对顶双堆 + **懒删除**（记录待删元素到堆顶时再弹） |
| ☐ | [**LC 264. 丑数 II**](https://leetcode.cn/problems/ugly-number-ii/) | 中等 | 🔥🔥 | 生成只含质因子 2/3/5 的第 `n` 个数 → 最小堆扩展去重，或三指针动态归并 |
| ☐ | [**LC 502. IPO**](https://leetcode.cn/problems/ipo/) | 困难 | 🔥 | 每次在资本够的项目里选利润最大的 → 按资本排序 + 大顶堆维护当前可选项目的最大利润 |

### 6.3 面试必会手撕排序与经典应用

**小类识别特征**：直接考排序手写实现、逆序对计数（归并排序套壳）、按自定义规则或桶思想排序。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 912. 排序数组**](https://leetcode.cn/problems/sort-an-array/) | 中等 | 🔥🔥🔥 | **手撕排序练习场**：请在这题分别手写通过「随机化三路快排」「归并排序」「手写堆排序」 |
| ☐ | [**LC 170 (LCR 170). 交易逆序对的总数**](https://leetcode.cn/problems/shu-zu-zhong-de-ni-xu-dui-lcof/) | 困难 | 🔥🔥🔥 | 统计 `i < j` 且 `a[i] > a[j]` 的对数 → **归并排序模板题**：合并时右半元素出列即贡献左半剩余个数 |
| ☐ | [**LC 315. 计算右侧小于当前元素的个数**](https://leetcode.cn/problems/count-of-smaller-numbers-after-self/) | 困难 | 🔥 | 逆序对进阶版 → 归并排序带原始下标记录每个位置右侧更小数个数 |
| ☐ | [**LC 493. 翻转对**](https://leetcode.cn/problems/reverse-pairs/) | 困难 | 🔥 | 统计 `i < j` 且 `nums[i] > 2 * nums[j]` → 归并排序合并前先双指针统计翻转对 |
| ☐ | [**LC 164. 最大间距**](https://leetcode.cn/problems/maximum-gap/) | 中等 | 🔥 | 要求 `O(n)` 时间求排序后相邻最大差值 → **桶排序 / 鸽巢原理**（也可用基数排序） |
| ☐ | [**LC 274. H 指数**](https://leetcode.cn/problems/h-index/) | 中等 | 🔥 | 至少有 `h` 篇论文被引用 `≥ h` 次 → 计数排序（桶思想）`O(n)` 一次扫描 |

---

## 七、二分查找与二分答案（Binary Search）

> 🎯 **什么时候想到它？**
> 
> 1. **直接特征**：数组有序（或旋转后局部有序）、或者题目明确提示「请设计时间复杂度 `O(log n)` 的算法」。
> 2. **隐藏神技——二分答案**：题目**根本没给有序数组**，但问的是：
>     - 「使 **最大值尽可能小**（最小化最大值）」
>     - 「使 **最小值尽可能大**（最大化最小值）」
>     - 「至少需要多少天 / 最小速度是多少 / 最多能分成几组」
>     只要你发现：**「如果答案 `x` 能做到，那么比 `x` 更宽松的答案一定也能做到」**（单调性），立刻二分答案 + 写一个 `check(mid)` 验证函数！
> 
> 💡 **一句话心法**：只背一种最不容易写死循环的模板——**左闭右闭 `[left, right]` 的红蓝染色法**，永远写 `lower_bound(target)`（找第一个 `≥ target` 的位置）：
> 
> - 找 `> target` → 等价于 `lower_bound(target + 1)`
> - 找 `< target` → 等价于 `lower_bound(target) - 1`
> - 找 `≤ target` → 等价于 `lower_bound(target + 1) - 1`

### 7.1 标准二分与左右边界查找

**小类识别特征**：在完全有序数组中查找目标值、插入位置、首次/末次出现位置或单调函数的根。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 704. 二分查找**](https://leetcode.cn/problems/binary-search/) | 简单 | 🔥🔥🔥 | 有序无重复数组找目标下标 → 标准二分最基础入门题 |
| ☐ | [**LC 35. 搜索插入位置**](https://leetcode.cn/problems/search-insert-position/) | 简单 | 🔥🔥🔥 | 找第一个 `≥ target` 的位置 → **`lower_bound` 核心模板题**，必须倒背如流 |
| ☐ | [**LC 34. 在排序数组中查找元素的第一个和最后一个位置**](https://leetcode.cn/problems/find-first-and-last-position-of-element-in-sorted-array/) | 中等 | 🔥🔥🔥 | 找左右边界 → 复用两次 `lower_bound(target)` 和 `lower_bound(target + 1) - 1` |
| ☐ | [**LC 278. 第一个错误的版本**](https://leetcode.cn/problems/first-bad-version/) | 简单 | 🔥🔥 | `[好, 好, ..., 坏, 坏]` 找第一个坏版本 → 最直观的「红蓝染色二分」模型 |
| ☐ | [**LC 69. x 的平方根**](https://leetcode.cn/problems/sqrtx/) | 简单 | 🔥🔥🔥 | 找最大整数 `m` 满足 `m * m ≤ x` → 整数值域二分（防溢出用 `mid <= x / mid`） |
| ☐ | [**LC 367. 有效的完全平方数**](https://leetcode.cn/problems/valid-perfect-square/) | 简单 | 🔥 | 同 LC 69 值域二分判断是否存在 `m * m == num` |
| ☐ | [**LC 744. 寻找比目标字母大的最小字母**](https://leetcode.cn/problems/find-smallest-letter-greater-than-target/) | 简单 | 🔥 | 有序字符数组找第一个 `> target` 的字符 → `upper_bound` 模板 |
| ☐ | [**LC 2529. 正整数和负整数的最大计数**](https://leetcode.cn/problems/maximum-count-of-positive-integer-and-negative-integer/) | 简单 | 🔥 | 有序数组统计负数和正数个数 → 二分找 `0` 和 `1` 的 `lower_bound` |

### 7.2 旋转排序数组与局部有序/峰值查找

**小类识别特征**：数组不是全局有序，而是「旋转切开的两段有序」「先升后降山脉」或「只要找任意一个局部极大值」。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 153. 寻找旋转排序数组中的最小值**](https://leetcode.cn/problems/find-minimum-in-rotated-sorted-array/) | 中等 | 🔥🔥🔥 | 两段升序数组找断点最小值 → 把 `nums[mid]` 和**最右端 `nums[right]`** 比较确定哪边有序 |
| ☐ | [**LC 154. 寻找旋转排序数组中的最小值 II**](https://leetcode.cn/problems/find-minimum-in-rotated-sorted-array-ii/) | 困难 | 🔥🔥 | 含重复元素的旋转数组 → `nums[mid] == nums[right]` 时无法判断，安全缩减 `right--` |
| ☐ | [**LC 33. 搜索旋转排序数组**](https://leetcode.cn/problems/search-in-rotated-sorted-array/) | 中等 | 🔥🔥🔥 | **大厂必考 Top 10**：旋转数组找 `target` → 每次切半必有一半有序，判断 `target` 是否落在有序半边 |
| ☐ | [**LC 81. 搜索旋转排序数组 II**](https://leetcode.cn/problems/search-in-rotated-sorted-array-ii/) | 中等 | 🔥 | LC 33 含重复元素版 → 左右中三值相等时收缩边界 `left++, right--` |
| ☐ | [**LC 162. 寻找峰值**](https://leetcode.cn/problems/find-peak-element/) | 中等 | 🔥🔥🔥 | 无序数组找任意极大值且要求 `O(log n)` → 比较 `nums[mid]` 与 `nums[mid+1]`，**往高处走必有峰** |
| ☐ | [**LC 852. 山脉数组的峰顶索引**](https://leetcode.cn/problems/peak-index-in-a-mountain-array/) | 中等 | 🔥 | 先严格递增再严格递减找山顶 → 同 LC 162 比较相邻斜率二分 |
| ☐ | [**LC 540. 有序数组中的单一元素**](https://leetcode.cn/problems/single-element-in-a-sorted-array/) | 中等 | 🔥🔥 | 其余成对出现仅一个落单 → 观察成对元素首位的**下标奇偶性**是否被破坏来二分 |

### 7.3 二维矩阵二分与第 K 小问题

**小类识别特征**：行有序/列有序的二维矩阵搜索，或者在有序结构/值域中找第 `K` 小的数或中位数。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 74. 搜索二维矩阵**](https://leetcode.cn/problems/search-a-2d-matrix/) | 中等 | 🔥🔥 | 下一行首 > 上一行尾 → 把二维拉直成一维有序数组直接二分（`row = mid / n, col = mid % n`） |
| ☐ | [**LC 240. 搜索二维矩阵 II**](https://leetcode.cn/problems/search-a-2d-matrix-ii/) | 中等 | 🔥🔥🔥 | 每行递增、每列递增 → **右上角 Z 字形排除法 `O(m+n)`**（比逐行二分更优雅，面试常考） |
| ☐ | [**LC 378. 有序矩阵中第 K 小的元素**](https://leetcode.cn/problems/kth-smallest-element-in-a-sorted-matrix/) | 中等 | 🔥🔥 | 行列均有序矩阵找第 K 小 → **值域二分**：猜答案 `mid`，从左下角 `O(n)` 统计 `≤ mid` 的个数 |
| ☐ | [**LC 4. 寻找两个正序数组的中位数**](https://leetcode.cn/problems/median-of-two-sorted-arrays/) | 困难 | 🔥🔥🔥 | **著名面试压轴 Hard**：要求 `O(log(m+n))` → 二分较短数组的切分线（或转化为找第 K 小元素） |
| ☐ | [**LC 668. 乘法表中第k小的数**](https://leetcode.cn/problems/kth-smallest-number-in-multiplication-table/) | 困难 | 🔥 | `m × n` 乘法表找第 K 小 → 值域二分 `mid`，每行 `≤ mid` 的个数直接公式算 `min(n, mid // i)` |
| ☐ | [**LC 719. 找出第 K 小的数对距离**](https://leetcode.cn/problems/find-k-th-smallest-pair-distance/) | 困难 | 🔥 | 找第 K 小的 `abs(a[i] - a[j])` → 排序后值域二分差值 `mid` + 双指针统计差 `≤ mid` 的对数 |

### 7.4 二分答案（最容易想不到、拉开差距的核心题型！）

**小类识别特征**：看到「**最小化最大值 / 最大化最小值 / 最少速度 / 最小运载能力 / 最多能切几段**」，把求最值拆成：**外层二分猜答案 `mid` + 内层写贪心/模拟函数 `check(mid)`**。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 875. 爱吃香蕉的珂珂**](https://leetcode.cn/problems/koko-eating-bananas/) | 中等 | 🔥🔥🔥 | **二分答案第一入门题**：速度越快用时越少（单调！）→ 二分速度 `k`，`check` 总小时数 `≤ h` |
| ☐ | [**LC 1011. 在 D 天内送达包裹的能力**](https://leetcode.cn/problems/capacity-to-ship-packages-within-d-days/) | 中等 | 🔥🔥🔥 | 运载能力越大需要天数越少 → 二分船载重，顺序贪心模拟装货天数 `≤ days` |
| ☐ | [**LC 1283. 使结果不超过阈值的最小除数**](https://leetcode.cn/problems/find-the-smallest-divisor-given-a-threshold/) | 中等 | 🔥 | 除数越大商和越小 → 二分除数，验证向上取整之和 `≤ threshold` |
| ☐ | [**LC 1482. 制作 m 束花所需的最少天数**](https://leetcode.cn/problems/minimum-number-of-days-to-make-m-bouquets/) | 中等 | 🔥🔥 | 天数越多盛开的花越多 → 二分天数 `day`，贪心统计连续 `k` 朵盛开能凑出几束 |
| ☐ | [**LC 2187. 完成旅途的最少时间**](https://leetcode.cn/problems/minimum-time-to-complete-trips/) | 中等 | 🔥 | 时间越长完成趟数越多 → 二分时间 `t`，累加 `t // time[i]` 判断 `≥ totalTrips` |
| ☐ | [**LC 410. 分割数组的最大值**](https://leetcode.cn/problems/split-array-largest-sum/) | 困难 | 🔥🔥🔥 | **最小化最大值经典代表**：分成 `k` 段使最大段和最小 → 二分最大段和上限，贪心看最少分几段 |
| ☐ | [**LC 1552. 两球之间的磁力**](https://leetcode.cn/problems/magnetic-force-between-two-balls/) | 中等 | 🔥🔥 | **最大化最小值经典代表**：放 `m` 个球使最近两球距离最大 → 排序后二分最小间距 `d`，贪心放球 |
| ☐ | [**LC 2517. 礼盒的最大甜蜜度**](https://leetcode.cn/problems/maximum-tastiness-of-candy-basket/) | 中等 | 🔥🔥 | 同 LC 1552（最大化最小差值）→ 排序 + 二分甜蜜度 `d` + 贪心挑糖果 |
| ☐ | [**LC 2616. 最小化数对的最大差值**](https://leetcode.cn/problems/minimize-the-maximum-difference-of-pairs/) | 中等 | 🔥 | 选 `p` 对不重叠元素使最大差最小 → 排序 + 二分最大差 `d` + 贪心相邻配对 |
| ☐ | [**LC 2594. 修车的最少时间**](https://leetcode.cn/problems/minimum-time-to-repair-cars/) | 中等 | 🔥 | 给定时间 `t`，第 `i` 个机械工最多修 `⌊sqrt(t / r[i])⌋` 辆 → 二分时间 `t` |
| ☐ | [**LC 2439. 最小化数组中的最大值**](https://leetcode.cn/problems/minimize-maximum-of-array/) | 中等 | 🔥 | 向左搬运数字使数组最大值最小 → 二分上限 `limit` 从右往左验证（也可用前缀平均数贪心） |

---

# 第三阶段：树、图与搜索

---

## 八、二叉树与二叉搜索树（Binary Tree & BST）

> 🎯 **什么时候想到它？**
输入直接是 `TreeNode* root`。初学者做二叉树最大的障碍是**想把整棵树的递归过程在脑子里一层层模拟到底——千万不要这样！**
> 
> 
> 💡 **一句话心法（递归信念）**：
> 
> 1. **写递归先明确函数定义**（比如 `maxDepth(node)` 保证返回以 `node` 为根的子树高度），**信任递归调用能把左右子树算对**，你只需要思考「当前节点拿到左右子树结果后怎么合并」以及「空节点怎么返回」。
> 2. 两条核心路线：
>     - **按层处理**（每层平均值、最右边节点、锯齿形）→ **队列 BFS 层序遍历**。
>     - **父子递归** → 问自己：「我是把信息往下传（自顶向下），还是把子树答案往上汇总（自底向上）？」
> 3. 看到 **二叉搜索树（BST）**，立刻条件反射：**中序遍历 = 严格递增有序数组！**

### 8.1 二叉树遍历与层序 BFS

**小类识别特征**：基础前中后序（递归+迭代）、按层输出、每一层的最值/最右/最左节点。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 144. 二叉树的前序遍历**](https://leetcode.cn/problems/binary-tree-preorder-traversal/) | 简单 | 🔥🔥 | 根左右：务必同时掌握递归 + **显式栈迭代**写法 |
| ☐ | [**LC 94. 二叉树的中序遍历**](https://leetcode.cn/problems/binary-tree-inorder-traversal/) | 简单 | 🔥🔥🔥 | 左根右：**迭代写法最高频**（一路压左孩子进栈，弹出访问后转右孩子） |
| ☐ | [**LC 145. 二叉树的后序遍历**](https://leetcode.cn/problems/binary-tree-postorder-traversal/) | 简单 | 🔥🔥 | 左右根：迭代可记「前序改根右左再整体反转」或记上次访问节点 `prev` |
| ☐ | [**LC 102. 二叉树的层序遍历**](https://leetcode.cn/problems/binary-tree-level-order-traversal/) | 中等 | 🔥🔥🔥 | **BFS 模板第一题**：队列每次记录当前层大小 `size`，循环弹出整层 |
| ☐ | [**LC 107. 二叉树的层序遍历 II**](https://leetcode.cn/problems/binary-tree-level-order-traversal-ii/) | 中等 | 🔥 | 自底向上层序 → 正常 LC 102 后反转结果数组 |
| ☐ | [**LC 103. 二叉树的锯齿形层序遍历**](https://leetcode.cn/problems/binary-tree-zigzag-level-order-traversal/) | 中等 | 🔥🔥🔥 | 奇数层从左到右、偶数层从右到左 → 层序 BFS + 偶数层反转（或双端队列） |
| ☐ | [**LC 199. 二叉树的右视图**](https://leetcode.cn/problems/binary-tree-right-side-view/) | 中等 | 🔥🔥🔥 | 每层最右侧看到的节点 → 层序 BFS 取每层最后一个（或 DFS 先右后左记深度） |
| ☐ | [**LC 515. 在每个树行中找最大值**](https://leetcode.cn/problems/find-largest-value-in-each-tree-row/) | 中等 | 🔥 | 每层求最大值 → 层序 BFS 维护当层 `maxVal` |
| ☐ | [**LC 513. 找树左下角的值**](https://leetcode.cn/problems/find-bottom-left-tree-value/) | 中等 | 🔥🔥 | 最后一层最左侧节点 → 层序 BFS 改为「先右后左入队」，最后一个出队的就是答案 |
| ☐ | [**LC 662. 二叉树最大宽度**](https://leetcode.cn/problems/maximum-width-of-binary-tree/) | 中等 | 🔥🔥 | 带空节点的层宽 → 层序 BFS 给节点编号（左 `2*i`、右 `2*i+1`，注意防溢出减掉层首偏移） |
| ☐ | [**LC 116. 填充每个节点的下一个右侧节点指针**](https://leetcode.cn/problems/populating-next-right-pointers-in-each-node/) | 中等 | 🔥🔥 | 连接同层右侧 `next` 指针 → 层序 BFS 或利用上一层已连好的 `next` 链表 `O(1)` 空间遍历 |

### 8.2 自顶向下 vs 自底向上递归思维

**小类识别特征**：求树高、判对称/相同/平衡、翻转树、叶子路径判断。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 104. 二叉树的最大深度**](https://leetcode.cn/problems/maximum-depth-of-binary-tree/) | 简单 | 🔥🔥🔥 | 自底向上：`1 + max(depth(left), depth(right))`；也可自顶向下传 `curDepth` |
| ☐ | [**LC 111. 二叉树的最小深度**](https://leetcode.cn/problems/minimum-depth-of-binary-tree/) | 简单 | 🔥🔥 | **经典坑点**：必须到「叶子节点」！单边为空不能取 0（BFS 遇到第一个叶子直接返回更优） |
| ☐ | [**LC 226. 翻转二叉树**](https://leetcode.cn/problems/invert-binary-tree/) | 简单 | 🔥🔥🔥 | 交换每个节点的左右子树 → 前序/后序递归交换 `left, right` |
| ☐ | [**LC 100. 相同的树**](https://leetcode.cn/problems/same-tree/) | 简单 | 🔥 | 两棵树结构与值全等 → 同步递归 `isSame(p.left, q.left) && isSame(p.right, q.right)` |
| ☐ | [**LC 101. 对称二叉树**](https://leetcode.cn/problems/symmetric-tree/) | 简单 | 🔥🔥🔥 | 左右子树镜像对称 → 拆成双节点函数 `check(L, R)`：比 `L.left` 对 `R.right`、`L.right` 对 `R.left` |
| ☐ | [**LC 110. 平衡二叉树**](https://leetcode.cn/problems/balanced-binary-tree/) | 简单 | 🔥🔥 | 任意节点左右高度差 `≤ 1` → 自底向上算高度，发现失衡立刻返回 `-1` 剪枝避免 `O(n^2)` |
| ☐ | [**LC 222. 完全二叉树的节点个数**](https://leetcode.cn/problems/count-complete-tree-nodes/) | 中等 | 🔥🔥 | 利用完全二叉树性质：左右侧深度相等则是满二叉树，直接用公式 `2^h - 1` 降到 `O(log^2 n)` |
| ☐ | [**LC 958. 二叉树的完全性检验**](https://leetcode.cn/problems/check-completeness-of-a-binary-tree/) | 中等 | 🔥🔥 | 判断是不是完全二叉树 → 层序 BFS 把空节点也入队，**遇到第一个空节点后不能再出现非空节点** |
| ☐ | [**LC 572. 另一棵树的子树**](https://leetcode.cn/problems/subtree-of-another-tree/) | 简单 | 🔥 | 判断 `subRoot` 是否为子树 → 枚举每个节点调用 LC 100 `isSameTree` |
| ☐ | [**LC 404. 左叶子之和**](https://leetcode.cn/problems/sum-of-left-leaves/) | 简单 | 🔥 | 只统计「是父节点左孩子且自己是叶子」的节点 → 递归传标记 `isLeft` |

### 8.3 路径问题、树直径与最近公共祖先（LCA）

**小类识别特征**：路径总和、任意两点间最长路径/最大路径和（拐弯路径！）、找两个节点的最近公共祖先。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 112. 路径总和**](https://leetcode.cn/problems/path-sum/) | 简单 | 🔥🔥 | 根到叶子是否存在和为 `target` → 自顶向下把剩余目标值 `target - root.val` 往下传 |
| ☐ | [**LC 113. 路径总和 II**](https://leetcode.cn/problems/path-sum-ii/) | 中等 | 🔥🔥 | 输出**所有**根到叶子和为 `target` 的路径 → DFS 自顶向下 + 回溯 `path.pop()` |
| ☐ | [**LC 129. 求根节点到叶节点数字之和**](https://leetcode.cn/problems/sum-root-to-leaf-numbers/) | 中等 | 🔥🔥 | 每条根叶路径拼成一个整数求和 → 自顶向下传递 `cur = cur * 10 + root.val` |
| ☐ | [**LC 437. 路径总和 III**](https://leetcode.cn/problems/path-sum-iii/) | 中等 | 🔥🔥 | 路径不必从根开始也不必到叶结束（仍需向下）→ **树上的前缀和 + 哈希表**（LC 560 树版）+ 回溯恢复 |
| ☐ | [**LC 543. 二叉树的直径**](https://leetcode.cn/problems/diameter-of-binary-tree/) | 简单 | 🔥🔥🔥 | **拐弯路径入门**：经过当前节点的最长链 = `leftDepth + rightDepth`；向上只返回单边最长链 |
| ☐ | [**LC 124. 二叉树中的最大路径和**](https://leetcode.cn/problems/binary-tree-maximum-path-sum/) | 困难 | 🔥🔥🔥 | **字节/大厂最爱 Hard**：同 LC 543 思维！负贡献子树取 `max(0, gain)`，更新全局拐弯和，向上返回单边最大 |
| ☐ | [**LC 236. 二叉树的最近公共祖先**](https://leetcode.cn/problems/lowest-common-ancestor-of-a-binary-tree/) | 中等 | 🔥🔥🔥 | **大厂必考 Top 10**：后序递归；若左右子树各找到一个，当前节点就是 LCA；只在一侧找到就返回那一侧 |
| ☐ | [**LC 235. 二叉搜索树的最近公共祖先**](https://leetcode.cn/problems/lowest-common-ancestor-of-a-binary-search-tree/) | 中等 | 🔥🔥 | 利用 BST 有序性：`p, q` 都小于根就去左、都大于根就去右，**分叉点即为 LCA**（迭代 `O(1)` 空间） |

### 8.4 构造、修改与序列化二叉树

**小类识别特征**：由遍历数组还原树、把树原地拉平为链表、合并两棵树、把树转成字符串再还原。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 105. 从前序与中序遍历序列构造二叉树**](https://leetcode.cn/problems/construct-binary-tree-from-preorder-and-inorder-traversal/) | 中等 | 🔥🔥🔥 | 前序首元素是根 → 用哈希表 `O(1)` 查根在中序的位置，切分出左右子树区间递归构造 |
| ☐ | [**LC 106. 从中序与后序遍历序列构造二叉树**](https://leetcode.cn/problems/construct-binary-tree-from-inorder-and-postorder-traversal/) | 中等 | 🔥🔥 | 同 LC 105，区别在于**后序最后一个元素是根** |
| ☐ | [**LC 889. 根据前序和后序遍历构造二叉树**](https://leetcode.cn/problems/construct-binary-tree-from-preorder-and-postorder-traversal/) | 中等 | 🔥 | 前序第二个元素是左子树的根 → 在后序中找到它切分左右区间 |
| ☐ | [**LC 654. 最大二叉树**](https://leetcode.cn/problems/maximum-binary-tree/) | 中等 | 🔥 | 区间最大值作根，左右切分递归构造（也可用单调栈 `O(n)`） |
| ☐ | [**LC 617. 合并二叉树**](https://leetcode.cn/problems/merge-two-binary-trees/) | 简单 | 🔥 | 两棵树重叠节点相加 → 同步递归合并 `root1` 和 `root2` |
| ☐ | [**LC 114. 二叉树展开为链表**](https://leetcode.cn/problems/flatten-binary-tree-to-linked-list/) | 中等 | 🔥🔥🔥 | 按前序展开成右斜链表 → 找左子树最右节点接上右子树（Morris 思想 `O(1)` 空间），或逆后序 `右-左-根` 拼接 |
| ☐ | [**LC 297. 二叉树的序列化与反序列化**](https://leetcode.cn/problems/serialize-and-deserialize-binary-tree/) | 困难 | 🔥🔥🔥 | 树 ↔︎ 字符串互转 → 前序 DFS（记录空节点 `#`）或层序 BFS 均可，反序列化用队列按同样顺序消费 |

### 8.5 二叉搜索树（BST）专项

**小类识别特征**：题干出现「**二叉搜索树**」，永远先想两条性质：① **中序遍历严格递增**；② **单边剪枝搜索（像在树上做二分）**。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 700. 二叉搜索树中的搜索**](https://leetcode.cn/problems/search-in-a-binary-search-tree/) | 简单 | 🔥 | 小于根往左、大于根往右 → BST 查找基础 |
| ☐ | [**LC 98. 验证二叉搜索树**](https://leetcode.cn/problems/validate-binary-search-tree/) | 中等 | 🔥🔥🔥 | **新手易错坑**：不能只比直接左右孩子！方法一：中序遍历检查严格递增；方法二：递归传递上下界 `(low, high)` |
| ☐ | [**LC 230. 二叉搜索树中第K小的元素**](https://leetcode.cn/problems/kth-smallest-element-in-a-bst/) | 中等 | 🔥🔥🔥 | 中序遍历就是升序 → 中序遍历数到第 `k` 个直接返回 |
| ☐ | [**LC 530. 二叉搜索树的最小绝对差**](https://leetcode.cn/problems/minimum-absolute-difference-in-bst/) | 简单 | 🔥 | 有序数组最小差值必在相邻元素间 → 中序遍历维护 `prev` 计算相邻差 |
| ☐ | [**LC 538. 把二叉搜索树转换为累加树**](https://leetcode.cn/problems/convert-bst-to-greater-tree/) | 中等 | 🔥 | 每个节点加上所有比它大的节点 → **反中序遍历（右-根-左）** 维护累加和 |
| ☐ | [**LC 108. 将有序数组转换为高度平衡的二叉搜索树**](https://leetcode.cn/problems/convert-sorted-array-to-binary-search-tree/) | 简单 | 🔥🔥 | 每次取有序数组中间点 `mid` 作根，左右两半递归建树 |
| ☐ | [**LC 701. 二叉搜索树中的插入操作**](https://leetcode.cn/problems/insert-into-a-binary-search-tree/) | 中等 | 🔥 | 一路按大小往下走到空位直接挂上新节点 |
| ☐ | [**LC 450. 删除二叉搜索树中的节点**](https://leetcode.cn/problems/delete-node-in-a-bst/) | 中等 | 🔥🔥 | **BST 最考细节**：删有两个孩子的节点时，用「右子树最小节点（中序后继）」替身再删掉那个替身 |
| ☐ | [**LC 669. 修剪二叉搜索树**](https://leetcode.cn/problems/trim-a-binary-search-tree/) | 中等 | 🔥 | 若 `root.val < low`，左子树全废直接返回修剪后的右子树；`> high` 同理 |

---

## 九、网格图与通用图论（Graph）

> 🎯 **什么时候想到它？**
> 
> - 给一个**二维矩阵（0/1 网格）**，可以上下左右移动：
>     - 问连通块数量、最大面积、边界淹没 → **网格 DFS**（四方向数组 `dirs = [(1,0),(-1,0),(0,1),(0,-1)]` + 访问标记）。
>     - 问「从起点到终点的**最少步数**」或「**多个起点同时向外一圈圈扩散**」→ **网格 BFS / 多源 BFS**。
> - 给节点和边关系（邻接表/边列表）：
>     - 有先后依赖（先修课、任务调度），问能否完成/输出顺序 → **拓扑排序（Kahn 入度队列 BFS）**。
>     - 不断合并两个集合、查询两点是否连通、求连通分量个数、找多余成环边 → **并查集（Union-Find）**。
>     - 带正权边求单源最短路径 → **堆优化 Dijkstra**。

### 9.1 网格图 DFS（连通块与染色）

**小类识别特征**：把矩阵看作图，走过的格子直接原地修改值（淹没/染色）或用 `visited` 避免回头死循环。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 733. 图像渲染**](https://leetcode.cn/problems/flood-fill/) | 简单 | 🔥 | 起点相连同色区域全涂新颜色 → 网格 DFS 最简入门 |
| ☐ | [**LC 200. 岛屿数量**](https://leetcode.cn/problems/number-of-islands/) | 中等 | 🔥🔥🔥 | **图论手撕第一必考题**：遇到 `'1'` 计数 +1，立刻 DFS 把整座岛淹成 `'0'` |
| ☐ | [**LC 695. 岛屿的最大面积**](https://leetcode.cn/problems/max-area-of-island/) | 中等 | 🔥🔥🔥 | 统计每座岛的大小 → DFS 返回 `1 + 上 + 下 + 左 + 右` |
| ☐ | [**LC 463. 岛屿的周长**](https://leetcode.cn/problems/island-perimeter/) | 简单 | 🔥🔥 | 周长来源：DFS 从陆地走向**越界或海洋**时贡献 1 条边 |
| ☐ | [**LC 130. 被围绕的区域**](https://leetcode.cn/problems/surrounded-regions/) | 中等 | 🔥🔥 | **逆向思维经典**：不被围绕的 `'O'` 必与四条边相连 → 先从四条边界的 `'O'` 出发 DFS 标记保护，剩下全变 `'X'` |
| ☐ | [**LC 1020. 飞地的数量**](https://leetcode.cn/problems/number-of-enclaves/) | 中等 | 🔥 | 无法走到边界的陆地格子数 → 同 LC 130 从四条边界 DFS 淹没相连陆地，数剩下的 `1` |
| ☐ | [**LC 417. 太平洋大西洋水流问题**](https://leetcode.cn/problems/pacific-atlantic-water-flow/) | 中等 | 🔥🔥 | 找能流向两大洋的格子 → **逆向水往高处流**：分别从太平洋边界和大西洋边界 DFS，取交集 |
| ☐ | [**LC 827. 最大人工岛**](https://leetcode.cn/problems/making-a-large-island/) | 困难 | 🔥🔥 | 最多把一个 0 变 1 后最大岛面积 → 先 DFS 给每座岛编号并记录面积，再枚举每个 0 合并四周不同编号岛屿 |

### 9.2 网格图 BFS 与多源 BFS（无权最短路 / 扩散模型）

**小类识别特征**：看到「**最少分钟数 / 最短路径长度 / 距离最近的 0 / 所有烂橘子同时扩散**」，无脑用 **BFS**！多个起点同时扩散就先把**所有起点一起入队**（多源 BFS）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 994. 腐烂的橘子**](https://leetcode.cn/problems/rotting-oranges/) | 中等 | 🔥🔥🔥 | **多源 BFS 第一模板题**：所有初始烂橘子同时入队，按层向外扩散并统计分钟数 |
| ☐ | [**LC 542. 01 矩阵**](https://leetcode.cn/problems/01-matrix/) | 中等 | 🔥🔥 | 求每个 1 到最近 0 的距离 → 逆向思维：把**所有 0 作为多源起点**同时入队 BFS 扩散 |
| ☐ | [**LC 1091. 二进制矩阵中的最短路径**](https://leetcode.cn/problems/shortest-path-in-binary-matrix/) | 中等 | 🔥🔥 | 左上角到右下角八方向最短步数 → 单源 BFS 模板题 |
| ☐ | [**LC 1162. 地图分析**](https://leetcode.cn/problems/as-far-from-land-as-possible/) | 中等 | 🔥 | 找离所有陆地最远的海洋 → 把所有陆地入队做多源 BFS，最后一层即最远距离 |
| ☐ | [**LC 1926. 迷宫中离入口最近的出口**](https://leetcode.cn/problems/nearest-exit-from-entrance-in-maze/) | 中等 | 🔥 | 迷宫求出口最短步数 → 标准单源 BFS |
| ☐ | [**LC 127. 单词接龙**](https://leetcode.cn/problems/word-ladder/) | 困难 | 🔥🔥🔥 | 每次改一个字母变成目标词的最短转换次数 → 抽象为隐式无权图，**单源/双向 BFS** 求最短路 |
| ☐ | [**LC 752. 打开转盘锁**](https://leetcode.cn/problems/open-the-lock/) | 中等 | 🔥🔥 | 每次拨动一位数字求最少步数避开死亡数字 → 状态空间最短路 BFS |

### 9.3 图的遍历与拓扑排序（依赖调度与判环）

**小类识别特征**：任务/课程存在先后顺序 `[a, b]`（想学 a 必先学 b），问能不能全部完成、或者输出一个合法执行顺序。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 133. 克隆图**](https://leetcode.cn/problems/clone-graph/) | 中等 | 🔥🔥 | 无向图深拷贝 → DFS/BFS + 哈希表 `原节点 -> 克隆节点`（防止环上无限递归） |
| ☐ | [**LC 797. 所有可能的路径**](https://leetcode.cn/problems/all-paths-from-source-to-target/) | 中等 | 🔥 | 有向无环图输出从 `0` 到 `n-1` 的所有路径 → 图上 DFS + 回溯 |
| ☐ | [**LC 207. 课程表**](https://leetcode.cn/problems/course-schedule/) | 中等 | 🔥🔥🔥 | **拓扑排序第一模板题**：建邻接表 + 统计入度，入度为 0 的课入队，最后看学完数是否等于 `numCourses` |
| ☐ | [**LC 210. 课程表 II**](https://leetcode.cn/problems/course-schedule-ii/) | 中等 | 🔥🔥🔥 | LC 207 升级：要求返回具体的上课顺序 → 拓扑排序出队顺序直接记录进结果数组 |
| ☐ | [**LC 802. 找到最终的安全状态**](https://leetcode.cn/problems/find-eventual-safe-states/) | 中等 | 🔥 | 不会进入环的节点 → 建**反图**做拓扑排序，能剥离出来的节点全安全（或三色标记 DFS） |
| ☐ | [**LC 310. 最小高度树**](https://leetcode.cn/problems/minimum-height-trees/) | 中等 | 🔥 | 找无向树的中心作根使树最矮 → 类似拓扑排序：**剥洋葱法**，逐层剥掉度为 1 的叶子直到剩 1~2 个点 |
| ☐ | [**LC 785. 判断二分图**](https://leetcode.cn/problems/is-graph-bipartite/) | 中等 | 🔥🔥 | 能否用两种颜色给图染色使相邻点异色 → BFS/DFS 黑白交替染色，遇同色相邻则失败 |
| ☐ | [**LC 841. 钥匙和房间**](https://leetcode.cn/problems/keys-and-rooms/) | 中等 | 🔥 | 从 0 号房出发能否拿到所有房间钥匙 → 基础图连通性 DFS/BFS |

### 9.4 并查集（Union-Find）

**小类识别特征**：动态连边合并集合、问「有多少个连通块/朋友圈」、问「加入哪条边会导致成环」。牢记模板：**路径压缩 `find` + 按大小/秩合并 `union`**。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 547. 省份数量**](https://leetcode.cn/problems/number-of-provinces/) | 中等 | 🔥🔥 | 邻接矩阵求连通分量数 → 并查集基础模板题（也可 DFS） |
| ☐ | [**LC 684. 冗余连接**](https://leetcode.cn/problems/redundant-connection/) | 中等 | 🔥🔥🔥 | 树多加了一条边形成环，找最后那条多余边 → 依次合并边的两端，**合并前已经同根的就是多余边** |
| ☐ | [**LC 990. 等式方程的可满足性**](https://leetcode.cn/problems/satisfiability-of-equality-equations/) | 中等 | 🔥 | 先把所有 `a==b` 合并进并查集，再检查所有 `a!=b` 是否误在同一个集合 |
| ☐ | [**LC 1319. 连通网络的操作次数**](https://leetcode.cn/problems/number-of-operations-to-make-network-connected/) | 中等 | 🔥 | 最少拆几条多余网线把所有电脑连成一片 → 只要总边数 `≥ n-1`，答案就是「连通分量数 − 1」 |
| ☐ | [**LC 721. 账户合并**](https://leetcode.cn/problems/accounts-merge/) | 中等 | 🔥🔥 | 有相同邮箱的账户合并为同一个人 → 把邮箱映射到账户索引，用并查集合并账户 |
| ☐ | [**LC 399. 除法求值**](https://leetcode.cn/problems/evaluate-division/) | 中等 | 🔥🔥 | `a/b = 2.0, b/c = 3.0` 求 `a/c` → 建带权有向图 DFS/BFS，或**带权并查集** |

### 9.5 带权最短路与最小生成树（大厂进阶选学）

**小类识别特征**：边带有**非负权重**求两点最短路径（Dijkstra）；或者用最小总边权把所有点连成一棵树（Kruskal = 边排序 + 并查集）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 743. 网络延迟时间**](https://leetcode.cn/problems/network-delay-time/) | 中等 | 🔥🔥 | **堆优化 Dijkstra 标准模板题**：正权有向图求起点到所有点的最短路最大值 |
| ☐ | [**LC 1631. 最小体力消耗路径**](https://leetcode.cn/problems/path-with-minimum-effort/) | 中等 | 🔥🔥 | 网格路径代价为相邻高度差的最大值 → 变体 Dijkstra（优先队列存当前最大差），也可用二分+BFS 或并查集 |
| ☐ | [**LC 1514. 概率最大的路径**](https://leetcode.cn/problems/path-with-maximum-probability/) | 中等 | 🔥 | 路径成功率为边权乘积求最大 → 改用**大顶堆**的 Dijkstra |
| ☐ | [**LC 787. K 站中转内最便宜的航班**](https://leetcode.cn/problems/cheapest-flights-within-k-stops/) | 中等 | 🔥🔥 | 最多中转 `k` 次的最便宜路径 → **Bellman-Ford 松弛 `k+1` 轮**（或 DP） |
| ☐ | [**LC 1584. 连接所有点的最小费用**](https://leetcode.cn/problems/min-cost-to-connect-all-points/) | 中等 | 🔥 | 所有点两两连边的最小生成树 → **Kruskal 算法**（边按权排序 + 并查集去环）或 Prim |

---

## 十、回溯算法（Backtracking）

> 🎯 **什么时候想到它？**
> 
> 1. 题目明确要求：**「返回所有可能的组合 / 排列 / 子集 / 分割方案 / 合法括号 / 棋盘摆法」**。
> 2. 看数据规模：`n` 通常非常小（`n ≤ 15 ~ 20`），暗示必须指数级穷举搜索。
> 
> 💡 **一句话心法**：把问题画成一棵**决策树**，记住 3 句万能代码结构：**「做选择 → 递归进入下一层 → 撤销选择（恢复现场）」**。
> ⚠️ **去重防坑必背**：当输入数组含**重复元素**（如 LC 40 / 47 / 90）且要求解集不重复时——**先排序！** 然后在**同一层循环**里写 `if (i > start && nums[i] == nums[i-1]) continue;`（即「树层去重，树枝不去重」）。
> 

### 10.1 子集型回溯与字符串分割

**小类识别特征**：每个元素「选或不选」，或者在字符串的每个间隙决定「切或不切」，递归树上的每个节点或叶子都收集答案。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 78. 子集**](https://leetcode.cn/problems/subsets/) | 中等 | 🔥🔥🔥 | **子集型回溯第一模板**：无重复数组求所有子集 → 枚举选哪个（用 `start` 防止回头）或选/不选 |
| ☐ | [**LC 90. 子集 II**](https://leetcode.cn/problems/subsets-ii/) | 中等 | 🔥🔥 | 含重复元素求不重复子集 → **先排序 + 同层跳过相同元素** |
| ☐ | [**LC 17. 电话号码的字母组合**](https://leetcode.cn/problems/letter-combinations-of-a-phone-number/) | 中等 | 🔥🔥🔥 | 多个集合各选一个字符拼串 → 按数字下标逐层展开多叉决策树 |
| ☐ | [**LC 131. 分割回文串**](https://leetcode.cn/problems/palindrome-partitioning/) | 中等 | 🔥🔥🔥 | 返回所有切分方案使每段都是回文 → 枚举切点 `i`，若 `[start..i]` 是回文就切下并递归 `i+1` |
| ☐ | [**LC 93. 复原 IP 地址**](https://leetcode.cn/problems/restore-ip-addresses/) | 中等 | 🔥🔥🔥 | **字节高频手撕**：切分成 4 段且每段 `0..255` 无前导零 → 最多 4 层的分割回溯 + 剪枝 |
| ☐ | [**LC 491. 非递减子序列**](https://leetcode.cn/problems/non-decreasing-subsequences/) | 中等 | 🔥 | **不能排序**的同层去重！→ 每一层递归函数内部新建局部 `usedSet` 做树层去重 |

### 10.2 组合型回溯与剪枝去重

**小类识别特征**：从候选池里挑出满足个数 `k` 或和等于 `target` 的**无序组合**（`[1,2]` 和 `[2,1]` 算同一个，所以靠 `startIndex` 只往后选）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 77. 组合**](https://leetcode.cn/problems/combinations/) | 中等 | 🔥🔥 | `[1..n]` 选 `k` 个数的所有组合 → 标准组合模板 + 剩余数量不够剪枝 |
| ☐ | [**LC 216. 组合总和 III**](https://leetcode.cn/problems/combination-sum-iii/) | 中等 | 🔥 | `[1..9]` 选 `k` 个不重复数和为 `n` → LC 77 加上剩余和剪枝 |
| ☐ | [**LC 39. 组合总和**](https://leetcode.cn/problems/combination-sum/) | 中等 | 🔥🔥🔥 | 元素无重复但**可无限重复选取** → 递归下一层传 `i` 而不是 `i + 1`（排序后 `sum > target` 剪枝） |
| ☐ | [**LC 40. 组合总和 II**](https://leetcode.cn/problems/combination-sum-ii/) | 中等 | 🔥🔥 | 元素**有重复**且**每个最多选一次** → 排序 + 传 `i + 1` + 同层 `nums[i] == nums[i-1]` 去重 |
| ☐ | [**LC 22. 括号生成**](https://leetcode.cn/problems/generate-parentheses/) | 中等 | 🔥🔥🔥 | **大厂必考**：生成 `n` 对所有有效括号 → 随时保持「已选左括号数 `≤ n`」且「已选右括号数 `< 左括号数`」 |
| ☐ | [**LC 301. 删除无效的括号**](https://leetcode.cn/problems/remove-invalid-parentheses/) | 困难 | 🔥 | 删除最少括号得到所有合法串 → 先算最少删几个左/右括号，再回溯去重或 BFS |

### 10.3 排列型回溯与棋盘约束

**小类识别特征**：**顺序不同算不同方案**（`[1,2]` 和 `[2,1]` 都算），所以不再用 `startIndex`，改用 `used[]` 布尔数组记录哪些元素已经被用过。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 46. 全排列**](https://leetcode.cn/problems/permutations/) | 中等 | 🔥🔥🔥 | **排列型回溯第一必考题**：无重复数组求全排列 → `used[]` 标记已选元素，每层从 `0` 开始枚举 |
| ☐ | [**LC 47. 全排列 II**](https://leetcode.cn/problems/permutations-ii/) | 中等 | 🔥🔥🔥 | 含重复元素求不重复全排列 → 排序 + `!used[i-1] && nums[i] == nums[i-1]` 树层去重 |
| ☐ | [**LC 51. N 皇后**](https://leetcode.cn/problems/n-queens/) | 困难 | 🔥🔥🔥 | 棋盘逐行放皇后 → 用三个数组/集合 `O(1)` 检查列、`row+col` 副对角线、`row-col` 主对角线冲突 |
| ☐ | [**LC 52. N 皇后 II**](https://leetcode.cn/problems/n-queens-ii/) | 困难 | 🔥 | 同 LC 51，只需返回总方案数 |
| ☐ | [**LC 37. 解数独**](https://leetcode.cn/problems/sudoku-solver/) | 困难 | 🔥 | 二维棋盘填 1~9 → 逐个空格尝试，记录每行/列/3×3 宫占用状态，找到第一组解立即返回 `true` |

### 10.4 网格回溯与其他搜索

**小类识别特征**：在二维矩阵中走一条不重复经过格子的路径去匹配目标（不同于岛屿淹没，走完回来**必须撤销访问标记**！）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 79. 单词搜索**](https://leetcode.cn/problems/word-search/) | 中等 | 🔥🔥🔥 | 网格里上下左右走能否拼出单词 → DFS 四方向探索，**进入前标记已访问、退出时恢复原字符** |
| ☐ | [**LC 212. 单词搜索 II**](https://leetcode.cn/problems/word-search-ii/) | 困难 | 🔥🔥 | 网格里同时搜索字典里的多个单词 → **前缀树 Trie + 网格回溯**（前缀不在 Trie 里直接剪枝） |
| ☐ | [**LC 1219. 黄金矿工**](https://leetcode.cn/problems/path-with-maximum-gold/) | 中等 | 🔥 | 任意矿格出发不重复走采集最大黄金 → 网格回溯 + 恢复现场 |
| ☐ | [**LC 698. 划分为k个相等的子集**](https://leetcode.cn/problems/partition-to-k-equal-sum-subsets/) | 中等 | 🔥🔥 | 把数组分成 `k` 个和相等的桶 → 排序降序优先放大的 + 桶视角/球视角回溯强力剪枝 |
| ☐ | [**LC 473. 火柴拼正方形**](https://leetcode.cn/problems/matchsticks-to-square/) | 中等 | 🔥 | LC 698 的 `k = 4` 特例 → 降序排序 + 4 条边回溯剪枝 |

---

# 第四阶段：最优化双雄与高频工程专项

---

## 十一、贪心算法（Greedy）

> 🎯 **什么时候想到它？**
题目问「最值 / 最少操作次数 / 最多能完成几个 / 能否到达」，当你直觉想到一种**「每一步都选眼下最好」**的策略（往往需要**先排序**！），并且**尝试举反例发现举不出来**时，就是贪心！
> 
> 
> 💡 **一句话心法**：面试里的贪心 80% 逃不出四大套路：
> 
> 1. **区间问题**：先按**左端点**或**右端点**排序！
> 2. **跳跃/覆盖问题**：始终维护「当前能触达的最远边界 `maxReach`」。
> 3. **配对/分配问题**：排序后用最小代价满足最小需求，或者**左右各扫一遍**。
> 4. **反悔贪心**：先贪心选着，遇到更优的或超限时，用**堆**把之前选得最差/耗时最长的那个退掉！

### 11.1 区间贪心（面试超高频）

**小类识别特征**：输入是一组区间 `[start, end]`，问合并区间、最多选多少不重叠区间、最少用几支箭穿透所有区间。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 56. 合并区间**](https://leetcode.cn/problems/merge-intervals/) | 中等 | 🔥🔥🔥 | **大厂绝对必考**：按**左端点升序**排序，与结果集最后一个区间有重叠就更新右端点取 `max` |
| ☐ | [**LC 57. 插入区间**](https://leetcode.cn/problems/insert-interval/) | 中等 | 🔥🔥 | 在已有序不重叠区间中插入新区间 → 分三段处理：左侧无交集 + 中间合并 + 右侧无交集 |
| ☐ | [**LC 435. 无重叠区间**](https://leetcode.cn/problems/non-overlapping-intervals/) | 中等 | 🔥🔥🔥 | 最少移除几个区间使剩余不重叠 → 按**右端点升序**排序，优先保留结束最早的给后面留空间 |
| ☐ | [**LC 452. 用最少数量的箭引爆气球**](https://leetcode.cn/problems/minimum-number-of-arrows-to-burst-balloons/) | 中等 | 🔥🔥 | 找最少点覆盖所有区间 → 按右端点排序，把箭射在当前最早结束区间的右端点上 |
| ☐ | [**LC 763. 划分字母区间**](https://leetcode.cn/problems/partition-labels/) | 中等 | 🔥🔥 | 同一字母只能出现在同一片段 → 预处理每个字母最远出现下标，转化为维护当前段最远右边界 |
| ☐ | [**LC 1024. 视频拼接**](https://leetcode.cn/problems/video-stitching/) | 中等 | 🔥 | 选最少子区间覆盖 `[0, time]` → 转化为跳跃游戏 II 模型（维护当前边界能扩展的最远右端） |
| ☐ | [**LC 1326. 灌溉花园的最少水龙头数目**](https://leetcode.cn/problems/minimum-number-of-taps-to-open-to-water-a-garden/) | 困难 | 🔥 | 区间覆盖 `[0, n]` → 把每个水龙头转成 `[i-r, i+r]` 区间，同 LC 45 / LC 1024 跳跃贪心 |

### 11.2 跳跃、覆盖与环路起点类

**小类识别特征**：从左往右推进，能走多远取决于沿途资源，问「能不能到达终点 / 最少跳几步 / 从哪出发能绕一圈」。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 55. 跳跃游戏**](https://leetcode.cn/problems/jump-game/) | 中等 | 🔥🔥🔥 | 能否跳到最后 → 实时维护能到达的最远下标 `maxReach`，只要 `i ≤ maxReach` 就更新 |
| ☐ | [**LC 45. 跳跃游戏 II**](https://leetcode.cn/problems/jump-game-ii/) | 中等 | 🔥🔥🔥 | 到终点的**最少跳跃次数** → 维护「当前这一步的边界 `curEnd`」与「下一步最远边界 `nextEnd`」，走到 `curEnd` 步数 +1 |
| ☐ | [**LC 134. 加油站**](https://leetcode.cn/problems/gas-station/) | 中等 | 🔥🔥 | 找能绕环一圈的唯一起点 → 总油量 `<` 总耗油必无解；否则累计净油量一跌破 0，**起点直接跳到 `i + 1`** |
| ☐ | [**LC 1005. K 次取反后最大化的数组和**](https://leetcode.cn/problems/maximize-sum-of-array-after-k-negations/) | 简单 | 🔥 | 优先把绝对值最大的负数变正，剩余奇数次取反施加给最小非负数 |
| ☐ | [**LC 605. 种花问题**](https://leetcode.cn/problems/can-place-flowers/) | 简单 | 🔥 | 相邻不能种花，问能否种 `n` 朵 → 从左到右能种就立刻种（局部最优不影响后续） |

### 11.3 排序配对、双向遍历与字典序贪心

**小类识别特征**：两个维度约束（先排一个维度再处理另一个）、相邻左右都有要求（左右各扫一遍）、或者拼接出最大/最小数字。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 455. 分发饼干**](https://leetcode.cn/problems/assign-cookies/) | 简单 | 🔥 | 胃口与饼干双排序 → 用能满足当前孩子的最小饼干去匹配 |
| ☐ | [**LC 860. 柠檬水找零**](https://leetcode.cn/problems/lemonade-change/) | 简单 | 🔥 | 收到 20 元优先找 `10+5` 而不是 `5+5+5`（保留更万能的 5 元） |
| ☐ | [**LC 135. 分发糖果**](https://leetcode.cn/problems/candy/) | 困难 | 🔥🔥🔥 | 相邻高分拿更多糖 → **两个方向拆解**：先从左向右满足左边规则，再从右向左满足右边规则取 `max` |
| ☐ | [**LC 406. 根据身高重建队列**](https://leetcode.cn/problems/queue-reconstruction-by-height/) | 中等 | 🔥🔥 | 双维度排序！身高**降序**、`k` **升序**，然后按 `k` 值逐个插入列表（矮个插前面不影响高个） |
| ☐ | [**LC 179. 最大数**](https://leetcode.cn/problems/largest-number/) | 中等 | 🔥🔥🔥 | **字节高频手撕**：数组拼成最大整数 → 自定义排序比较器：`str(a)+str(b) > str(b)+str(a)` |
| ☐ | [**LC 670. 最大交换**](https://leetcode.cn/problems/maximum-swap/) | 中等 | 🔥🔥 | 最多交换一次数字使整数最大 → 从后往前记最大值位置，把最靠左且比右边最大值小的位换掉 |
| ☐ | [**LC 738. 单调递增的数字**](https://leetcode.cn/problems/monotone-increasing-digits/) | 中等 | 🔥 | 小于等于 `N` 的最大各位递增数 → 从右往左遇到 `s[i-1] > s[i]`，就减 1 并把后面全变 `'9'` |
| ☐ | [**LC 881. 救生艇**](https://leetcode.cn/problems/boats-to-save-people/) | 中等 | 🔥 | 每船最多坐 2 人且不超重 → 排序后**最重配最轻**（双指针贪心） |
| ☐ | [**LC 870. 优势洗牌**](https://leetcode.cn/problems/advantage-shuffle/) | 中等 | 🔥 | 田忌赛马！排序后能赢就用刚好赢的最小马，赢不了就派最弱马去送人头 |

### 11.4 反悔贪心与堆结合（大厂进阶加分）

**小类识别特征**：按时间/顺序走，遇到资源不够时，用**优先队列（堆）**把之前选过的最亏的那个换掉，或者每次优先挑频次最多的任务执行。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 621. 任务调度器**](https://leetcode.cn/problems/task-scheduler/) | 中等 | 🔥🔥 | 相同任务需隔 `n` 冷却求最短时间 → 桶公式 `(maxCnt - 1) * (n + 1) + countOfMax` 与总任务数取 `max` |
| ☐ | [**LC 767. 重构字符串**](https://leetcode.cn/problems/reorganize-string/) | 中等 | 🔥🔥 | 重排使相邻字符不同 → 最大堆每次取频次最高的不同字符（或先填偶数位再填奇数位） |
| ☐ | [**LC 630. 课程表 III**](https://leetcode.cn/problems/course-schedule-iii/) | 困难 | 🔥 | **反悔贪心代表**：按截止日排序，先上课并把耗时入大顶堆；超时了就**反悔**弹出耗时最长的课 |
| ☐ | [**LC 1642. 可以到达的最远建筑**](https://leetcode.cn/problems/furthest-building-you-can-reach/) | 中等 | 🔥 | 砖块有限、梯子有限 → 先全用梯子（入小顶堆），梯子不够就把堆里**最小爬升**改用砖块补 |
| ☐ | [**LC 1353. 最多可以参加的会议数目**](https://leetcode.cn/problems/maximum-number-of-events-that-can-be-attended/) | 中等 | 🔥 | 每天参加一个当天可选且**结束时间最早**的会议 → 按开始日排序 + 小顶堆存结束日 |

---

## 十二、动态规划（Dynamic Programming）

> 🎯 **什么时候想到它？**
> 
> 1. 题目问**「最大值 / 最小值 / 方案总数 / 能否恰好凑出」**（注意：**不要求输出所有具体方案**！）。
> 2. 尝试贪心时发现能举出反例，且大问题能由更小规模的**同类子问题**推导出来。
> 
> 💡 **一句话心法（初学者 DP 五步法，绝不靠猜！）**：
> 
> 1. **定状态**：`dp[i]`（或 `dp[i][j]`）用一句大白话说清楚它代表什么（通常是「以 `i` 结尾的……」「前 `i` 个元素凑出容量 `j` 的……」）。
> 2. **找最后一步（转移方程）**：站在最后一步问自己「我有哪些合法选择？」（选或不选？从哪个前驱跳过来？）。
> 3. **设初值**：`dp[0]` 应该是什么？求最小值初始化为 `+∞`，求最大值初始化为 `-∞` 或 `0`，求方案数 `dp[0] = 1`。
> 4. **看顺序**：计算 `dp[i]` 依赖谁，就先算谁（**初学者强烈推荐先写「记忆化搜索 DFS + Cache」，再翻译成递推数组**！）。
> 5. **空间优化（可选）**：递推只依赖上一行/前两个数时，可压缩为滚动数组。

### 12.1 线性 DP 入门（一维状态推导）

**小类识别特征**：沿着数组从左到右推进，当前状态 `dp[i]` 仅取决于前几个状态 `dp[i-1], dp[i-2]`。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 70. 爬楼梯**](https://leetcode.cn/problems/climbing-stairs/) | 简单 | 🔥🔥🔥 | **DP 启蒙第一题**：每次爬 1 或 2 阶 → `dp[i] = dp[i-1] + dp[i-2]` |
| ☐ | [**LC 746. 使用最小花费爬楼梯**](https://leetcode.cn/problems/min-cost-climbing-stairs/) | 简单 | 🔥 | 爬楼梯带权版 → `dp[i] = min(dp[i-1] + cost[i-1], dp[i-2] + cost[i-2])` |
| ☐ | [**LC 198. 打家劫舍**](https://leetcode.cn/problems/house-robber/) | 中等 | 🔥🔥🔥 | **「选或不选」模板题**：不能偷相邻 → `dp[i] = max(dp[i-1], dp[i-2] + nums[i])` |
| ☐ | [**LC 213. 打家劫舍 II**](https://leetcode.cn/problems/house-robber-ii/) | 中等 | 🔥🔥 | 房屋围成**环**（首尾不能同时偷）→ 拆成两趟 LC 198：「不偷尾 `[0..n-2]`」与「不偷首 `[1..n-1]`」取最大 |
| ☐ | [**LC 740. 删除并获得点数**](https://leetcode.cn/problems/delete-and-earn/) | 中等 | 🔥 | 选了 `x` 就不能选 `x-1` 和 `x+1` → 按值汇总成新数组 `sum[x]`，**完全转化为打家劫舍**！ |
| ☐ | [**LC 53. 最大子数组和**](https://leetcode.cn/problems/maximum-subarray/) | 中等 | 🔥🔥🔥 | **大厂必考 Top 5**：以 `i` 结尾的最大连续和 → `dp[i] = max(nums[i], dp[i-1] + nums[i])`（Kadane 算法） |
| ☐ | [**LC 918. 环形子数组的最大和**](https://leetcode.cn/problems/maximum-sum-circular-subarray/) | 中等 | 🔥 | 环形最大子数组和 → 要么在中间（普通 LC 53），要么跨首尾（`总和 - 最小子数组和`，注意全负数特判） |
| ☐ | [**LC 152. 乘积最大子数组**](https://leetcode.cn/problems/maximum-product-subarray/) | 中等 | 🔥🔥🔥 | **负负得正陷阱**：同时维护以 `i` 结尾的「最大乘积 `maxDP`」和「最小乘积 `minDP`」 |
| ☐ | [**LC 91. 解码方法**](https://leetcode.cn/problems/decode-ways/) | 中等 | 🔥🔥 | 数字串转字母的方案数 → 看当前 1 位合法（加 `dp[i-1]`）+ 看后 2 位合法（加 `dp[i-2]`） |
| ☐ | [**LC 343. 整数拆分**](https://leetcode.cn/problems/integer-break/) | 中等 | 🔥 | 拆成若干正整数使乘积最大 → `dp[i] = max(j * (i - j), j * dp[i - j])` |

### 12.2 子序列与双序列 DP（面试最爱考二维 DP）

**小类识别特征**：看到「**子序列**（可不连续）」「两个字符串 `s` 和 `t` 对比/转换/编辑距离」，立刻定义 **`dp[i][j]` 表示 `s` 前 `i` 个字符与 `t` 前 `j` 个字符的结果**！

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 300. 最长递增子序列**](https://leetcode.cn/problems/longest-increasing-subsequence/) | 中等 | 🔥🔥🔥 | **LIS 核心模板**：`dp[i]` 表示以 `nums[i]` 结尾的最长递增长度（进阶要求掌握 `O(n log n)` 贪心+二分） |
| ☐ | [**LC 674. 最长连续递增序列**](https://leetcode.cn/problems/longest-continuous-increasing-subsequence/) | 简单 | 🔥 | 注意多了**连续**二字！只需对比 `nums[i] > nums[i-1]`，退化为 `O(n)` 线性 DP |
| ☐ | [**LC 673. 最长递增子序列的个数**](https://leetcode.cn/problems/number-of-longest-increasing-subsequence/) | 中等 | 🔥🔥 | 在 LC 300 基础上多开一个 `cnt[i]` 数组同步记录最长长度对应的方案数 |
| ☐ | [**LC 354. 俄罗斯套娃信封问题**](https://leetcode.cn/problems/russian-doll-envelopes/) | 困难 | 🔥🔥 | 二维 LIS！**宽度升序、同宽时高度降序**（防同宽套娃），再对高度做 `O(n log n)` LIS |
| ☐ | [**LC 1143. 最长公共子序列**](https://leetcode.cn/problems/longest-common-subsequence/) | 中等 | 🔥🔥🔥 | **双序列 DP 第一模板**：`s[i]==t[j]` 时 `dp[i-1][j-1]+1`，否则 `max(dp[i-1][j], dp[i][j-1])` |
| ☐ | [**LC 718. 最长重复子数组**](https://leetcode.cn/problems/maximum-length-of-repeated-subarray/) | 中等 | 🔥🔥 | 注意是**连续**公共子数组 → `A[i]==B[j]` 时 `dp[i-1][j-1]+1`，不等直接清 0 |
| ☐ | [**LC 72. 编辑距离**](https://leetcode.cn/problems/edit-distance/) | 中等 | 🔥🔥🔥 | **大厂必考压轴**：增/删/改三种操作对应 `dp[i][j-1]`、`dp[i-1][j]`、`dp[i-1][j-1]` 三者取最小 + 1 |
| ☐ | [**LC 583. 两个字符串的删除操作**](https://leetcode.cn/problems/delete-operation-for-two-strings/) | 中等 | 🔥 | 只允许删除使两串相同 → 等价于 `len(s) + len(t) - 2 * LCS(s, t)` |
| ☐ | [**LC 115. 不同的子序列**](https://leetcode.cn/problems/distinct-subsequences/) | 困难 | 🔥 | `s` 的子序列中 `t` 出现的次数 → 字符相等时可选可不选：`dp[i-1][j-1] + dp[i-1][j]` |
| ☐ | [**LC 97. 交错字符串**](https://leetcode.cn/problems/interleaving-string/) | 中等 | 🔥 | `s3` 能否由 `s1, s2` 交错组成 → `dp[i][j]` 表示 `s1` 前 `i` 与 `s2` 前 `j` 能否拼出 `s3` 前 `i+j` |
| ☐ | [**LC 10. 正则表达式匹配**](https://leetcode.cn/problems/regular-expression-matching/) | 困难 | 🔥🔥 | 含 `.` 和 `*` 的通配匹配 → 双序列 DP，重点分类讨论 `*` 匹配 0 次还是多次 |

### 12.3 背包问题全家桶（0-1 背包 / 完全背包 / 划分背包）

**小类识别特征**：从一堆物品里选若干个，去凑某个「目标和 / 目标金额 / 目标容量」：

- 每个物品**只能用一次** → **0-1 背包**（一维滚动数组内层容量**倒序遍历**）。
- 每个物品**可以无限次重复用** → **完全背包**（一维滚动数组内层容量**正序遍历**；外物品内容量=**组合数**，外容量内物品=**排列数**）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 416. 分割等和子集**](https://leetcode.cn/problems/partition-equal-subset-sum/) | 中等 | 🔥🔥🔥 | **0-1 背包第一题**：能否分成和相等两部分 = 能否挑出若干数恰好凑满容量 `sum / 2` |
| ☐ | [**LC 1049. 最后一块石头的重量 II**](https://leetcode.cn/problems/last-stone-weight-ii/) | 中等 | 🔥 | 石头两两抵消最小剩余 = 把石头尽量均分成两堆，求容量 `sum / 2` 最多能装多少 |
| ☐ | [**LC 494. 目标和**](https://leetcode.cn/problems/target-sum/) | 中等 | 🔥🔥 | 每个数前填 `+` 或 `-` 凑出 `target` → 推导得正数和 `(sum + target) / 2`，0-1 背包求**方案数** |
| ☐ | [**LC 474. 一和零**](https://leetcode.cn/problems/ones-and-zeroes/) | 中等 | 🔥 | 二维费用 0-1 背包！每个字符串同时消耗 `0` 的容量和 `1` 的容量，倒序双层循环 |
| ☐ | [**LC 322. 零钱兑换**](https://leetcode.cn/problems/coin-change/) | 中等 | 🔥🔥🔥 | **完全背包最值模板**：硬币无限用，凑出 `amount` 的最少枚数 → `dp[j] = min(dp[j], dp[j - c] + 1)` |
| ☐ | [**LC 279. 完全平方数**](https://leetcode.cn/problems/perfect-squares/) | 中等 | 🔥🔥 | 把 `1, 4, 9, 16...` 当作无限硬币面值，完全转化为 LC 322 零钱兑换 |
| ☐ | [**LC 518. 零钱兑换 II**](https://leetcode.cn/problems/coin-change-ii/) | 中等 | 🔥🔥 | **完全背包组合数**（顺序无关）：外层遍历硬币、内层正序遍历金额 |
| ☐ | [**LC 377. 组合总和 Ⅳ**](https://leetcode.cn/problems/combination-sum-iv/) | 中等 | 🔥 | **完全背包排列数**（顺序不同算不同方案）：外层遍历目标和、内层遍历数字 |
| ☐ | [**LC 139. 单词拆分**](https://leetcode.cn/problems/word-break/) | 中等 | 🔥🔥🔥 | 字符串能否被字典单词拼出 → 排列型完全背包：`dp[i]` 看是否存在 `j < i` 使 `dp[j]` 为真且 `s[j..i]` 在字典中 |

### 12.4 网格路径 DP

**小类识别特征**：只能在二维网格里**向右或向下**走（无回头路，天然无环！），问路径总数、最小路径和、最大全 1 正方形。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 62. 不同路径**](https://leetcode.cn/problems/unique-paths/) | 中等 | 🔥🔥🔥 | 只能向右或向下 → `dp[i][j] = dp[i-1][j] + dp[i][j-1]` |
| ☐ | [**LC 63. 不同路径 II**](https://leetcode.cn/problems/unique-paths-ii/) | 中等 | 🔥🔥 | LC 62 加障碍物 → 障碍物格子 `dp[i][j] = 0`（注意第一行/第一列初始化别越过障碍） |
| ☐ | [**LC 64. 最小路径和**](https://leetcode.cn/problems/minimum-path-sum/) | 中等 | 🔥🔥🔥 | 右/下移动求最小权值和 → `dp[i][j] = grid[i][j] + min(dp[i-1][j], dp[i][j-1])` |
| ☐ | [**LC 120. 三角形最小路径和**](https://leetcode.cn/problems/triangle/) | 中等 | 🔥🔥 | 从顶到底最小路径和 → 自底向上 DP 更简洁，不用特判边界 |
| ☐ | [**LC 221. 最大正方形**](https://leetcode.cn/problems/maximal-square/) | 中等 | 🔥🔥🔥 | 全 1 最大正方形面积 → `dp[i][j]` 表示以 `(i,j)` 为右下角的最大边长 = `min(上, 左, 左上) + 1` |
| ☐ | [**LC 931. 下降路径最小和**](https://leetcode.cn/problems/minimum-falling-path-sum/) | 中等 | 🔥 | 每步可往左下/正下/右下走 → 网格 DP 从左上/正上/右上三者取最小 |
| ☐ | [**LC 329. 矩阵中的最长递增路径**](https://leetcode.cn/problems/longest-increasing-path-in-a-matrix/) | 困难 | 🔥🔥 | 四个方向都能走但要求**严格递增**（天然 DAG 无环！）→ **记忆化搜索 DFS** |

### 12.5 状态机 DP（买卖股票全家桶）

**小类识别特征**：每一天/每一步处在有限个明确状态之一（如「持有股票 / 未持有股票 / 冷冻期」），画出状态转移箭头直接写出方程！

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 121. 买卖股票的最佳时机**](https://leetcode.cn/problems/best-time-to-buy-and-sell-stock/) | 简单 | 🔥🔥🔥 | 只能买卖 1 次 → 贪心记录历史最低价，或状态机 `hold / unhold` |
| ☐ | [**LC 122. 买卖股票的最佳时机 II**](https://leetcode.cn/problems/best-time-to-buy-and-sell-stock-ii/) | 中等 | 🔥🔥🔥 | 不限买卖次数 → 贪心吃掉所有正涨幅，或 2 状态 DP |
| ☐ | [**LC 123. 买卖股票的最佳时机 III**](https://leetcode.cn/problems/best-time-to-buy-and-sell-stock-iii/) | 困难 | 🔥🔥 | 最多 2 笔交易 → 4 个状态：`一买 / 一卖 / 二买 / 二卖` |
| ☐ | [**LC 188. 买卖股票的最佳时机 IV**](https://leetcode.cn/problems/best-time-to-buy-and-sell-stock-iv/) | 困难 | 🔥🔥 | 最多 `k` 笔交易 → 状态机通解模板 `dp[j][0/1]`（一题通杀整个股票系列！） |
| ☐ | [**LC 309. 买卖股票的最佳时机含冷冻期**](https://leetcode.cn/problems/best-time-to-buy-and-sell-stock-with-cooldown/) | 中等 | 🔥🔥 | 卖出次日不可买 → 拆为 3 状态：`持有 / 刚卖出(冷冻) / 未持有非冷冻` |
| ☐ | [**LC 714. 买卖股票的最佳时机含手续费**](https://leetcode.cn/problems/best-time-to-buy-and-sell-stock-with-transaction-fee/) | 中等 | 🔥 | 每次交易扣 `fee` → 在 LC 122 卖出或买入转移时减去 `fee` |

### 12.6 区间 DP 与树形 DP 入门

**小类识别特征**：

- **区间 DP**：围绕区间 `[i, j]` 从小区间向大区间扩展（回文子序列、消除气球/合并石子），枚举顺序必须保证算 `[i, j]` 时内部小区间已算完！
- **树形 DP**：在二叉树上做「选/不选」或状态汇总，直接用后序 DFS 返回多个状态组成的元组。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 516. 最长回文子序列**](https://leetcode.cn/problems/longest-palindromic-subsequence/) | 中等 | 🔥🔥 | **区间 DP 第一题**：`s[i]==s[j]` 则 `dp[i+1][j-1]+2`，否则 `max(dp[i+1][j], dp[i][j-1])`（`i` 倒序、`j` 正序） |
| ☐ | [**LC 1312. 让字符串成为回文串的最少插入次数**](https://leetcode.cn/problems/minimum-insertion-steps-to-make-a-string-palindrome/) | 困难 | 🔥 | 等价于 `n - 最长回文子序列(LC 516)`，或直接区间 DP |
| ☐ | [**LC 312. 戳气球**](https://leetcode.cn/problems/burst-balloons/) | 困难 | 🔥🔥 | **逆向区间 DP 经典**：枚举开区间 `(i, j)` 中**最后一个**被戳破的气球 `k`，两边互不干扰 |
| ☐ | [**LC 337. 打家劫舍 III**](https://leetcode.cn/problems/house-robber-iii/) | 中等 | 🔥🔥🔥 | **树形 DP 第一题**：后序 DFS 每个节点返回 `(偷当前最大, 不偷当前最大)` 两个值 |
| ☐ | [**LC 968. 监控二叉树**](https://leetcode.cn/problems/binary-tree-cameras/) | 困难 | 🔥 | 树上最少放几个摄像头覆盖所有节点 → 树形 DP 返回 3 状态（或自底向上贪心） |
| ☐ | [**LC 96. 不同的二叉搜索树**](https://leetcode.cn/problems/unique-binary-search-trees/) | 中等 | 🔥🔥 | `1..n` 能构成多少种 BST → 枚举谁作根节点 `k`：`dp[n] = Σ dp[k-1] * dp[n-k]`（卡特兰数） |

---

## 十三、数据结构设计与工程手撕（Design）

> 🎯 **什么时候想到它？**
题目直接给你一个类的骨架，要求实现 `get / put / insert / delete / search` 等方法，并死磕 **`O(1)` 或 `O(log n)` 复杂度**！
这是**大厂一面、二面出现频率极高**的板块，重点考察**哈希表与其他底层结构的组合设计**以及**代码封装整洁度**。
> 

### 13.1 缓存淘汰机制（大厂必考压轴）

**小类识别特征**：按「最近最少使用（LRU）」或「最不经常使用（LFU）」淘汰超容量的键，且要求读写全部 `O(1)`。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 146. LRU 缓存**](https://leetcode.cn/problems/lru-cache/) | 中等 | 🔥🔥🔥 | **全网面试第一高频手撕题**：`哈希表(key -> Node)` + `带虚拟首尾哨兵的双向链表`，务必 10 分钟内零 Bug 盲写 |
| ☐ | [**LC 460. LFU 缓存**](https://leetcode.cn/problems/lfu-cache/) | 困难 | 🔥🔥 | 字节/腾讯进阶拷打：`key -> Node` + `freq -> 双向链表` + 维护 `minFreq` |
| ☐ | [**LC 432. 全 O(1) 的数据结构**](https://leetcode.cn/problems/all-oone-data-structure/) | 困难 | 🔥 | `inc / dec / getMaxKey / getMinKey` 全 `O(1)` → 类似 LFU 的有序计数双向链表 + 哈希表 |

### 13.2 前缀树（Trie / 字典树）

**小类识别特征**：海量字符串的**前缀匹配、词典查找、自动补全**。每个节点含长度 26 的 `children` 数组和 `isEnd` 标记。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 208. 实现 Trie (前缀树)**](https://leetcode.cn/problems/implement-trie-prefix-tree/) | 中等 | 🔥🔥🔥 | **Trie 标准模板题**：`insert / search / startsWith` 必须能快速手写 |
| ☐ | [**LC 211. 添加与搜索单词 - 数据结构设计**](https://leetcode.cn/problems/design-add-and-search-words-data-structure/) | 中等 | 🔥🔥 | Trie + 通配符 `.` 匹配 → 遇到 `.` 时 DFS 回溯尝试当前节点所有非空孩子 |
| ☐ | [**LC 648. 单词替换**](https://leetcode.cn/problems/replace-words/) | 中等 | 🔥 | 把句子里的词替换成最短词根 → 词根建 Trie，查每个单词遇到的第一个 `isEnd` |
| ☐ | [**LC 677. 键值映射**](https://leetcode.cn/problems/map-sum-pairs/) | 中等 | 🔥 | 求指定前缀所有键的值之和 → Trie 节点顺带维护子树总和 `valSum` |
| ☐ | [**LC 1268. 搜索推荐系统**](https://leetcode.cn/problems/search-suggestions-system/) | 中等 | 🔥 | 输入每个字母推荐字典序前 3 词 → Trie + 节点存前 3 推荐，或排序后二分前缀 |

### 13.3 O(1) 随机集合、时间戳与迭代器设计

**小类识别特征**：要求 `O(1)` 随机访问 + `O(1)` 删除；或者实现支持 `next / hasNext` 的惰性迭代器；或者工程限流/历史快照。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 380. O(1) 时间插入、删除和获取随机元素**](https://leetcode.cn/problems/insert-delete-getrandom-o1/) | 中等 | 🔥🔥🔥 | **经典组合设计**：动态数组支持 `O(1)` 随机下标 + 哈希表存 `val -> idx`；删除时**把末尾元素换到待删位置再 pop** |
| ☐ | [**LC 381. O(1) 时间插入、删除和获取随机元素 - 允许重复**](https://leetcode.cn/problems/insert-delete-getrandom-o1-duplicates-allowed/) | 困难 | 🔥 | LC 380 允许重复版 → 哈希表 `val -> 下标集合 Set` |
| ☐ | [**LC 173. 二叉搜索树迭代器**](https://leetcode.cn/problems/binary-search-tree-iterator/) | 中等 | 🔥🔥 | 要求 `O(h)` 空间实现 BST 升序迭代 → 把**中序遍历迭代栈**拆解进 `next()` 里按需弹出 |
| ☐ | [**LC 341. 扁平化嵌套列表迭代器**](https://leetcode.cn/problems/flatten-nested-list-iterator/) | 中等 | 🔥🔥 | 嵌套列表按需展开 → 栈逆序压入元素，在 `hasNext()` 中把栈顶列表循环拆包直到露整数 |
| ☐ | [**LC 981. 基于时间的键值存储**](https://leetcode.cn/problems/time-based-key-value-store/) | 中等 | 🔥🔥 | 按 `key` 存 `(timestamp, value)` 列表（时间戳天然递增）→ 查 `≤ t` 的最新值直接**二分** |
| ☐ | [**LC 706. 设计哈希映射**](https://leetcode.cn/problems/design-hashmap/) | 简单 | 🔥 | 考察底层原理：拉链法（定长桶数组 + 链表）手写 HashMap |
| ☐ | [**LC 622. 设计循环队列**](https://leetcode.cn/problems/design-circular-queue/) | 中等 | 🔥🔥 | 固定数组 + `front / rear` 取模指针实现环形队列（常考工程基础） |
| ☐ | [**LC 355. 设计推特**](https://leetcode.cn/problems/design-twitter/) | 中等 | 🔥 | 哈希表维护关注关系 + 每个用户推文链表 + **多路归并（最大堆）**拉取最近 10 条 Feed |

---

## 十四、字符串专项、位运算与数学思维

> 🎯 **什么时候想到它？**
> 
> - 超过 `long` 范围的大整数加减乘、版本号对比、字符串格式清洗 → **字符串模拟**。
> - 题目限制「不能用额外空间 `O(1)`」或出现「只出现一次、其余出现两次/三次、二进制 1 的个数、2 的幂」→ **位运算**。
> - 题目看似普通数组但要求 `O(n)` 时间 `O(1)` 空间（如寻找超过一半的众数、缺失的第一个正数、随机函数转换）→ **经典数学/面经思维技巧**。

### 14.1 字符串模拟、大数运算与模式匹配

**小类识别特征**：竖式模拟大数运算、单词反转、公共前缀、字符串子串匹配（KMP）。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 415. 字符串相加**](https://leetcode.cn/problems/add-strings/) | 简单 | 🔥🔥🔥 | **大厂必考热身手撕**：大数加法 → 双指针从尾部对齐相加 + 进位 `carry` |
| ☐ | [**LC 43. 字符串相乘**](https://leetcode.cn/problems/multiply-strings/) | 中等 | 🔥🔥🔥 | 大数乘法 → `num1[i] * num2[j]` 贡献到结果数组的 `i + j` 和 `i + j + 1` 位，统一处理进位 |
| ☐ | [**LC 151. 反转字符串中的单词**](https://leetcode.cn/problems/reverse-words-in-a-string/) | 中等 | 🔥🔥🔥 | 去多余空格 + 单词逆序 → 进阶 `O(1)` 空间：先去空格 → 整体反转 → 逐个单词反转 |
| ☐ | [**LC 165. 比较版本号**](https://leetcode.cn/problems/compare-version-numbers/) | 中等 | 🔥🔥🔥 | **字节高频手撕**：按 `.` 切分双指针逐段解析整数比较（自动忽略前导零和末尾 `.0`） |
| ☐ | [**LC 14. 最长公共前缀**](https://leetcode.cn/problems/longest-common-prefix/) | 简单 | 🔥🔥 | 纵向逐列扫描字符，或排序后只需比较第一个和最后一个字符串 |
| ☐ | [**LC 8. 字符串转换整数 (atoi)**](https://leetcode.cn/problems/string-to-integer-atoi/) | 中等 | 🔥🔥 | 考察边界防御：去前导空格 → 判正负号 → 读数字并在**乘 10 之前判断 32 位整型溢出** |
| ☐ | [**LC 6. Z 字形变换**](https://leetcode.cn/problems/zigzag-conversion/) | 中等 | 🔥 | 用 `numRows` 个字符串行模拟，行指针触顶/触底时翻转方向 `flag = -flag` |
| ☐ | [**LC 28. 找出字符串中第一个匹配项的下标**](https://leetcode.cn/problems/find-the-index-of-the-first-occurrence-in-a-string/) | 简单 | 🔥🔥 | 暴力双循环入门 + **进阶掌握 KMP（前缀函数 `next` 数组）** |
| ☐ | [**LC 459. 重复的子字符串**](https://leetcode.cn/problems/repeated-substring-pattern/) | 简单 | 🔥 | 巧妙结论：`s` 可由子串重复构成 ⇔ `s` 出现在 `(s + s)[1 : -1]` 中（或 KMP 周期结论） |
| ☐ | [**LC 68. 文本左右对齐**](https://leetcode.cn/problems/text-justification/) | 困难 | 🔥 | 极考代码细节与边界模拟：按行贪心装词，均匀分配空格，最后一行左对齐 |

### 14.2 位运算高频套路

**小类识别特征**：记住面试最常用的 4 个位运算神技：

1. **异或 `^`**：`a ^ a = 0`、`a ^ 0 = a`（成对消除找落单）。
2. **`n & (n - 1)`**：消掉二进制最右侧的一个 `1`（数 1 的个数、判 2 的幂）。
3. **`n & (-n)`**：只保留二进制最右侧的一个 `1`（`lowbit`，按某一位分两组）。
4. **状态压缩**：26 个小写字母出现与否可用一个 `int` 的低 26 位表示。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 136. 只出现一次的数字**](https://leetcode.cn/problems/single-number/) | 简单 | 🔥🔥🔥 | 其余全出现 2 次 → 全部异或 `^`，成对抵消只剩落单数 |
| ☐ | [**LC 137. 只出现一次的数字 II**](https://leetcode.cn/problems/single-number-ii/) | 中等 | 🔥🔥 | 其余全出现 3 次 → 统计 32 位上每一位 `1` 的总个数对 `3` 取模还原结果 |
| ☐ | [**LC 260. 只出现一次的数字 III**](https://leetcode.cn/problems/single-number-iii/) | 中等 | 🔥🔥 | 有**两个**落单数 → 全部异或得 `xor = a ^ b`，取 `lowbit = xor & (-xor)` 把数组分成两组各自异或 |
| ☐ | [**LC 191. 位1的个数**](https://leetcode.cn/problems/number-of-1-bits/) | 简单 | 🔥🔥 | 循环执行 `n &= (n - 1)` 统计消去次数 |
| ☐ | [**LC 231. 2 的幂**](https://leetcode.cn/problems/power-of-two/) | 简单 | 🔥🔥 | 二进制有且仅有一个 `1` → `n > 0 && (n & (n - 1)) == 0` |
| ☐ | [**LC 338. 比特位计数**](https://leetcode.cn/problems/counting-bits/) | 简单 | 🔥🔥 | 位运算 + DP：`dp[i] = dp[i >> 1] + (i & 1)` 或 `dp[i & (i - 1)] + 1` |
| ☐ | [**LC 461. 汉明距离**](https://leetcode.cn/problems/hamming-distance/) | 简单 | 🔥 | 两数二进制不同位的个数 → `x ^ y` 后数 `1` 的个数（LC 191） |
| ☐ | [**LC 190. 颠倒二进制位**](https://leetcode.cn/problems/reverse-bits/) | 简单 | 🔥 | 循环 32 次取出最低位 `n & 1` 拼到结果高位 |
| ☐ | [**LC 268. 丢失的数字**](https://leetcode.cn/problems/missing-number/) | 简单 | 🔥 | `[0..n]` 缺一个数 → 把下标 `0..n` 与数组元素全异或（或等差数列求和相减） |
| ☐ | [**LC 371. 两整数之和**](https://leetcode.cn/problems/sum-of-two-integers/) | 中等 | 🔥🔥 | 不用 `+` 和 `-` 做加法 → `a ^ b` 算无进位和，`(a & b) << 1` 算进位，循环至进位为 0 |

### 14.3 数学技巧与面经高频思维题

**小类识别特征**：不靠复杂数据结构，而靠特定经典定理、概率采样、原地交换或巧妙构造。

| 进度 | 题号与名称 | 难度 | 热度 | 破题信号（看到什么想到这个方法） |
| --- | --- | --- | --- | --- |
| ☐ | [**LC 169. 多数元素**](https://leetcode.cn/problems/majority-element/) | 简单 | 🔥🔥🔥 | 找出现次数 `> n/2` 的数且 `O(1)` 空间 → **摩尔投票法**：不同元素两两同归于尽，活到最后必是众数 |
| ☐ | [**LC 229. 多数元素 II**](https://leetcode.cn/problems/majority-element-ii/) | 中等 | 🔥 | 找出现次数 `> n/3` 的所有数 → 摩尔投票升级版：最多 2 个候选人，三方混战抵消后再二次验证 |
| ☐ | [**LC 31. 下一个排列**](https://leetcode.cn/problems/next-permutation/) | 中等 | 🔥🔥🔥 | **大厂必考 Top 15**：三步固定套路：①从右找首个降序 `a[i] < a[i+1]`；②从右找首个 `> a[i]` 交换；③反转 `i+1` 后段 |
| ☐ | [**LC 41. 缺失的第一个正数**](https://leetcode.cn/problems/first-missing-positive/) | 困难 | 🔥🔥🔥 | **大厂最爱 Hard**：要求 `O(n)` 时间 `O(1)` 空间 → **原地哈希置换**：把每个 `x ∈ [1, n]` 放到下标 `x - 1` 的座位上 |
| ☐ | [**LC 50. Pow(x, n)**](https://leetcode.cn/problems/powx-n/) | 中等 | 🔥🔥🔥 | 计算 `x^n` → **快速幂**：把指数按二进制拆解，每次底数平方、指数右移 `O(log n)`（注意负指数 `-2^31` 溢出） |
| ☐ | [**LC 470. 用 Rand7() 实现 Rand10()**](https://leetcode.cn/problems/implement-rand10-using-rand7/) | 中等 | 🔥🔥🔥 | **经典概率面经题**：`(Rand7()-1)*7 + Rand7()` 构造均匀 `[1..49]`，**拒绝采样**：丢弃 `> 40` 的重试，其余 `% 10 + 1` |
| ☐ | [**LC 7. 整数反转**](https://leetcode.cn/problems/reverse-integer/) | 中等 | 🔥🔥 | 逐位取模拼接，在 `res * 10 + digit` 前检查是否越过 `INT_MAX / 10` 或 `INT_MIN / 10` |
| ☐ | [**LC 9. 回文数**](https://leetcode.cn/problems/palindrome-number/) | 简单 | 🔥 | 不转字符串判回文 → 只反转数字的**后一半**与前一半比较（天然防溢出） |
| ☐ | [**LC 172. 阶乘后的零**](https://leetcode.cn/problems/factorial-trailing-zeroes/) | 中等 | 🔥 | 尾随 0 来自因子 `2 × 5`，2 远多于 5 → 统计 `1..n` 中因子 `5` 的个数：`n/5 + n/25 + n/125...` |
| ☐ | [**LC 204. 计数质数**](https://leetcode.cn/problems/count-primes/) | 中等 | 🔥🔥 | 统计 `< n` 的质数个数 → **埃氏筛法**：每找到质数 `i`，从 `i * i` 开始把倍数全部筛掉 |
| ☐ | [**LC 384. 打乱数组**](https://leetcode.cn/problems/shuffle-an-array/) | 中等 | 🔥🔥 | 等概率随机洗牌 → **Fisher-Yates 洗牌算法**：`i` 从 `n-1` 到 `0`，与 `[0..i]` 随机位置交换 |
| ☐ | [**LC 1823. 找出游戏的获胜者**](https://leetcode.cn/problems/find-the-winner-of-the-circular-game/) | 中等 | 🔥 | 经典**约瑟夫环**：递推公式 `f(n, k) = (f(n - 1, k) + k) % n` |

---

## 附录：初学者科学刷题 4 步实战建议

1. **按「阶段 → 热度」分两轮刷**：
    - **第一轮（拿稳面试保底，约 120 题）**：优先把每个小类中标有 **`🔥🔥🔥`** 的核心模板题全部刷通，先建立起 14 个大类的完整「题型地图」。
    - **第二轮（查漏补缺 + 提升破题速度）**：补齐 **`🔥🔥`** 和 **`🔥`** 的变式题，把同一小类的几道题连着刷，刻意对比它们**题干措辞的细微差异**如何导致解法变化。
2. **严禁死磕超过 20 分钟**：
    - 初学者看到不会的题，**先看模块零的速查表 + 思考 10~15 分钟**。没思路就直接看题解的核心思想，**关掉题解自己写一遍代码**，千万不要照着抄。
3. **「破题复盘」比「多写代码」更重要**：
    - 每道题 AC 后，花 30 秒自问：**「如果一个月后面试官把这道题换个背景出给我，我是靠哪句话想到这个算法的？」**
4. **高频题必须「白板/无提示盲写」**：
    - 链表反转（LC 206/92/25）、快排/归并（LC 912）、二分左右边界（LC 34/33）、LRU（LC 146）、层序/中序迭代（LC 102/94）、LCA（LC 236）、全排列/子集（LC 46/78）等 **`🔥🔥🔥`** 题目，面试前建议在无代码补全的记事本里盲写 2~3 遍，确保边界条件零失误。