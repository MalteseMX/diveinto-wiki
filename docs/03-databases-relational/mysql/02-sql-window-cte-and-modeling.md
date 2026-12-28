---
title: 高频面试 SQL 进阶：窗口函数、CTE 递归与关系表建模规范（含逻辑删除唯一索引坑）
description: 告别套娃子查询！从 EXISTS vs IN 破除旧误区出发，用真实销售与登录数据手把手推演窗口函数（ROW_NUMBER/RANK/DENSE_RANK、LAG/LEAD、滑动窗口帧）、WITH RECURSIVE 递归树、三大高频手写题、1NF→3NF→反范式快照，以及 deleted_at 撞上 UNIQUE 的 3 种生产解法。
---

# 高频面试 SQL 进阶：窗口函数、CTE 递归与关系表建模规范

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读完 [零基础 SQL 核心实战入门](/03-databases-relational/mysql/01-sql-basics-and-execution-order)
> **核心内容**：
> - `EXISTS` 和 `IN` 到底怎么选？现代优化器为什么早就推翻了老博客里“小表用 IN、大表用 EXISTS”的死口诀？
> - 为什么大厂手写 SQL 面试几乎必考**窗口函数**？一图分清 `ROW_NUMBER`、`RANK`、`DENSE_RANK`，以及 `ROWS` vs `RANGE` 滑动窗口帧的隐蔽炸弹！
> - 如何用 `WITH` 和 `WITH RECURSIVE` 把五层套娃子查询改造成优雅的流水线，并稳稳查出无限层级部门树且防死循环？
> - 怎么从零把一张烂 Excel 拆到 `3NF`，又在什么时候必须**故意反范式冗余快照**？以及线上血泪经典：**逻辑删除 `deleted_at` 撞上 `UNIQUE` 唯一索引导致用户再也无法重新注册**的 3 种根治方案！

## 0. 基础 SQL 遇到这三个真实需求就卡死了

学会了 `JOIN`、`WHERE`、`GROUP BY`，你已经能应付 60% 的日常 CRUD 了。但只要业务稍微复杂一点，或者踏进大厂面试间，马上就会迎面撞上三道坎：

1. **既想看每个人明细，又想算他在部门里的排名和占比**：你一写 `GROUP BY dept`，数据库“啪”地一下把部门里 4 个人压扁成 1 行汇总，员工姓名全没了！
2. **要把一段复杂查询拆清楚，甚至查“无限层级的组织架构树”**：你只好把子查询一层一层往 `FROM` 里套，缩进 5 层括号，三天后连自己都看不懂；面对不知道有几级的部门树更是直接傻眼。
3. **建表时只想着省事**：订单表直接存一个 `product_id` 每次去连商品表查价格——结果商品涨价后，去年的历史订单金额全变了；或者加了逻辑删除字段 `deleted_at` 后，用户注销账号再用同一个邮箱注册，数据库直接报 `Duplicate entry` 唯一键冲突！

解决这三大难题的现代 SQL 三件套就是：**窗口函数（Window Functions）**、**CTE 公共表表达式（`WITH` / `WITH RECURSIVE`）**，以及**务实的关系表建模规范**。

*(注：MySQL 8.0+ 与 PostgreSQL 均已原生支持窗口函数与递归 CTE，如果你们团队还在用古早 MySQL 5.7，就只能用极难维护的用户变量硬凑——现代全栈新项目统一默认 **MySQL 8.0+ / PostgreSQL 15+**。)*

## 1. 过渡基石：子查询与 `EXISTS` vs `IN` 真相

在祭出窗口函数之前，先理顺最容易写乱的**子查询（Subquery）**：把一条 `SELECT` 嵌套在另一条 SQL 内部。按返回值形状可以分为：
- **标量子查询**：只返回 1 行 1 列（例如 `WHERE salary > (SELECT AVG(salary) FROM employees)`）。
- **列子查询 / 表子查询**：返回一列（常配 `IN`）或一张派生临时表（放在 `FROM` 后必须起别名）。
- **相关子查询（Correlated Subquery）**：内层查询**引用了外层查询的字段**，就像一个“双层嵌套 for 循环”，逻辑上外层每来一行，内层就要拿着这行的值重新判断一次。

### `EXISTS` vs `IN` 到底怎么选？（破除过时口诀！）

先看两段查“至少下过一单 `PAID` 订单的用户”的写法：

```sql
-- 写法 A：IN（拿 user_id 去集合里碰运气）
SELECT u.id, u.username
FROM users u
WHERE u.id IN (
  SELECT o.user_id FROM orders o WHERE o.status = 'PAID'
);

-- 写法 B：EXISTS（只关心“有没有至少一行匹配”，返回布尔 TRUE/FALSE）
SELECT u.id, u.username
FROM users u
WHERE EXISTS (
  SELECT 1 FROM orders o WHERE o.user_id = u.id AND o.status = 'PAID'
);
```

你一定在某些老面经里背过一句口诀：“**外表大、内表小用 `IN`；外表小、内表大用 `EXISTS`！**”

在 **20 年前的古老优化器** 时代，这句话勉强算对——因为以前数据库傻乎乎地真的按“先跑内层还是先跑外层”死执行。但到了 **现代 MySQL 8.0+ 和 PostgreSQL** 里，这句话已经**不再是万能真理**了：
- 现代优化器遇到 `IN` 和 `EXISTS` 时，会自动启动 **Semi-Join（半连接）重写优化**，把它俩改写成同一套最优执行计划（比如 `Hash Semi-Join`、物化临时表去重，或者根据索引成本自主挑谁当驱动表！）。
- **今天真正决定你选 `EXISTS` 还是 `IN` 的头号原因，反而是语义正确性与 `NULL` 安全性**：
  - 否定查询时，**`NOT EXISTS` 永远不怕内层出现 `NULL`**, 而 `NOT IN` 只要混进一个 `NULL` 就会返回 **0 行惨案**（上一篇已逐行推导）。
  - 如果内层表非常大且连接列建好了索引，用 `EXISTS` 只要扫到**第 1 条匹配行**就会立刻短路停止，无需像去重全量列表那样把所有匹配全掏出来（而且 `EXISTS (SELECT 1 ...)` 里写 `1` 或 `*` 效果完全一样，数据库不会真取数据）。
  - 结论：**肯定查询看可读性（简单常量集合用 `IN (1, 2, 3)`，复杂关联用 `EXISTS` 或 `INNER JOIN`）；否定关联查询优先无脑上 `NOT EXISTS`！性能优化则一律看 `EXPLAIN` 执行计划，而不是背死口诀。**

## 2. 现代 SQL 进阶核心原理深度解剖

### 2.1 准备演示表（真实并列值 + 零值边界 + 层级树）

下面整节所有结果都基于这四张精心设计的小表逐步演算，方便你用肉眼直接验算每一行：

```sql
-- 表 1：Q4 员工业绩（故意制造“张伟=王强=120”、“陈杰=周婷=200”并列！）
CREATE TABLE sales_q4 (
  dept VARCHAR(20),
  emp_name VARCHAR(20),
  amount INT
);
INSERT INTO sales_q4 VALUES
  ('研发', '李娜', 150), ('研发', '张伟', 120), ('研发', '王强', 120), ('研发', '赵敏', 90),
  ('销售', '陈杰', 200), ('销售', '周婷', 200), ('销售', '吴磊', 160);

-- 表 2：月度营收（故意在 11 月放 0，测试环比除零坑！）
CREATE TABLE monthly_revenue (
  ym VARCHAR(7),
  rev INT
);
INSERT INTO monthly_revenue VALUES
  ('2026-07', 100), ('2026-08', 120), ('2026-09', 90),
  ('2026-10', 180), ('2026-11', 0),   ('2026-12', 150);

-- 表 3：用户登录日志（故意让 101 在 12-01 登录两次，测试去重！）
CREATE TABLE user_logins (
  user_id INT,
  login_date DATE
);
INSERT INTO user_logins VALUES
  (101, '2026-12-01'), (101, '2026-12-01'), (101, '2026-12-02'),
  (101, '2026-12-03'), (101, '2026-12-05'),
  (102, '2026-12-01'), (102, '2026-12-03'), (102, '2026-12-04');

-- 表 4：公司部门树
CREATE TABLE departments (
  id INT PRIMARY KEY,
  name VARCHAR(30),
  parent_id INT NULL
);
INSERT INTO departments VALUES
  (1, '集团总部', NULL), (2, '技术中心', 1), (3, '产品中心', 1),
  (4, '后端研发部', 2), (5, '前端研发部', 2), (6, '支付架构组', 4);
```

### 2.2 大厂面试必杀技一：窗口函数（Window Functions）

**为什么它叫“窗口”？** 想象你正盯着 `sales_q4` 这张表格，手里拿着一个透明画框（窗口），分别罩住“研发部”那 4 行和“销售部”那 3 行——你在画框里面悄悄算出了总和、排名、上一行的值，**然后直接把算好的数字贴回原来的每一行旁边，一行都不丢！**

<DiagramSlot
  id="sql-adv-01-groupby-vs-window"
  title="GROUP BY（折叠行）vs 窗口函数 OVER()（保留全部行并贴上统计标签）"
  type="左右对比图"
  goal="一秒看懂为什么需要窗口函数：既要保留每位员工的原始明细，又要顺带知道本部门的汇总与排名"
>

- **整体布局**：左侧画「原始表 `sales_q4`（7 行：研发 4 人 + 销售 3 人）」；右侧分成上下两个分支结果框——上方为 `GROUP BY dept`，下方为 `SUM(amount) OVER (PARTITION BY dept)`。
- **核心元素与标注**：
  - 上方 `GROUP BY` 分支：用“液压机压缩”图标将研发 4 行压成 1 行 `('研发', 480)`、销售 3 行压成 1 行 `('销售', 560)`，最终**只剩 2 行**，员工姓名消失！
  - 下方 `OVER (PARTITION BY dept)` 分支：用虚线框分别圈出“研发窗口（4 行）”和“销售窗口（3 行）”，内部算出 `480` 和 `560` 后，在原始 7 行右侧直接**新增一列 `dept_total`**，行数**依然稳稳保留 7 行**，员工明细一条不丢！
- **关键流向与高亮**：特别用橙色标签标注执行时机——**窗口函数在 `WHERE`、`GROUP BY`、`HAVING` 之后，在最终 `ORDER BY` 和 `LIMIT` 之前执行！**（所以不能把窗口函数直接写进 `WHERE` 里过滤，必须包一层 CTE 或子查询！）

</DiagramSlot>

窗口函数的通用语法只有一行心法：

`函数名() OVER (PARTITION BY 分组列 ORDER BY 排序列 [窗口帧])`

- **`PARTITION BY`**：把数据划成一个个互不干扰的小画框（类似 `GROUP BY`，但不折叠行！不写的话，整张表就是一个大窗口）。
- **`ORDER BY`**：决定每个画框里面按什么顺序排队（排名函数、取上下行函数、滚动累加都需要它）。
- **切记执行顺序大坑**：因为窗口函数在 `WHERE` 和 `HAVING` **之后**才算出来，所以 **`WHERE rn <= 2` 会直接报错！** 正确做法是把窗口函数写进 `WITH`（CTE）或子查询里，再在**外层** `WHERE rn <= 2`。

#### 排名三剑客：`ROW_NUMBER()` vs `RANK()` vs `DENSE_RANK()`

对 `sales_q4` 按部门分区、按业绩倒序排名，亲眼看它们遇到“并列 120”和“并列 200”时的不同性格：

```sql
SELECT
  dept,
  emp_name,
  amount,
  ROW_NUMBER() OVER (PARTITION BY dept ORDER BY amount DESC) AS rn,
  RANK()       OVER (PARTITION BY dept ORDER BY amount DESC) AS rnk,
  DENSE_RANK() OVER (PARTITION BY dept ORDER BY amount DESC) AS drnk
FROM sales_q4
ORDER BY dept, amount DESC, emp_name;
```

**基于上文示例表的预期结果示意**：

| `dept` | `emp_name` | `amount` | `rn` (`ROW_NUMBER`) | `rnk` (`RANK`) | `drnk` (`DENSE_RANK`) |
| :--- | :--- | ---: | ---: | ---: | ---: |
| `研发` | `李娜` | `150` | `1` | `1` | `1` |
| `研发` | `张伟` | `120` | `2` | `2` | `2` |
| `研发` | `王强` | `120` | `3` | `2` | `2` |
| `研发` | `赵敏` | `90` | `4` | **`4`** | **`3`** |
| `销售` | `陈杰` | `200` | `1` | `1` | `1` |
| `销售` | `周婷` | `200` | `2` | `1` | `1` |
| `销售` | `吴磊` | `160` | `3` | **`3`** | **`2`** |

用大白话秒记三者差别：
- **`ROW_NUMBER()`**：**硬性排队领号（1, 2, 3, 4）**——哪怕业绩一模一样，也必须分出个先来后到（*生产提示：想结果完全确定，就在 `ORDER BY` 末尾补一个唯一列如 `emp_id` 兜底！*）。适合“每部门严格只挑 2 个人领奖”。
- **`RANK()`**：**奥运奖牌榜（1, 2, 2, 4）**——并列同分，并占掉后面的名次空位（两个银牌就没有铜牌了，直接跳第 4）。
- **`DENSE_RANK()`**：**紧密排名不跳号（1, 2, 2, 3）**——并列同分，后面紧接着顺延（只要“业绩排在前 3 档的所有员工”，就必须用它！）。

#### 偏移函数 `LAG()` / `LEAD()`：一招算出月度环比增长！

以前想算“本月比上月涨了百分之多少”，必须把表自己 `JOIN` 自己写半屏。现在用 **`LAG(列, 1)`**（偷看上一行）和 **`LEAD(列, 1)`**（偷看下一行）三行搞定：

```sql
SELECT
  ym,
  rev,
  LAG(rev, 1) OVER (ORDER BY ym) AS prev_rev,
  ROUND(
    (rev - LAG(rev, 1) OVER (ORDER BY ym)) * 100.0
      / NULLIF(LAG(rev, 1) OVER (ORDER BY ym), 0),
    2
  ) AS mom_pct
FROM monthly_revenue
ORDER BY ym;
```

**基于上文示例表的预期结果示意**：

| `ym` | `rev` | `prev_rev` | `mom_pct (%)` |
| :--- | ---: | ---: | ---: |
| `2026-07` | `100` | `NULL` | `NULL` |
| `2026-08` | `120` | `100` | `20.00` |
| `2026-09` | `90` | `120` | `-25.00` |
| `2026-10` | `180` | `90` | `100.00` |
| `2026-11` | `0` | `180` | `-100.00` |
| `2026-12` | `150` | `0` | **`NULL`**（`NULLIF` 救命避免除 0！） |

*(生产细节：`NULLIF(x, 0)` 的意思是“如果 `x` 等于 0 就把它变成 `NULL`”，任何数除以 `NULL` 都安全返回 `NULL`，避免 PostgreSQL 直接除零报错（或 MySQL 在开启 `ERROR_FOR_DIVISION_BY_ZERO` 等严格模式时报错）导致整张报表直接崩掉！)*

#### 滚动累计与滑动窗口帧：最隐蔽的 `ROWS` vs `RANGE` 炸弹！

在 `SUM(amount) OVER (PARTITION BY dept ORDER BY amount DESC)` 末尾，其实藏着一个默认参数——**窗口帧（Frame Clause）**，它决定了“每次到底把哪几行加在一起”。

**90% 的人都不知道的坑**：只要你写了 `ORDER BY` 却没写窗口帧，SQL 标准默认给的**不是按行累加的 `ROWS`**，而是**按排序值范围累加的 `RANGE BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW`！**

<DiagramSlot
  id="sql-adv-02-ranking-and-frame"
  title="研发部窗口帧隐藏差异：ROWS（按物理行）vs 默认 RANGE（按数值并列合并）"
  type="逐行累加对比图"
  goal="亲眼看清在张伟=120、王强=120 的并列场景下，不显式写 ROWS 为什么会让累计销售额突然多加了王强的 120"
>

- **整体布局**：左中右三栏对齐同一组 4 行研发部数据（李娜 150、张伟 120、王强 120、赵敏 90）。
- **核心元素与标注**：
  - 左栏 **`ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW`**：严格从第 1 行加到当前行。逐行输出：`150` → **`270`** → `390` → `480`（绿框标注“严格逐行累计”）。
  - 中栏 **`RANGE BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW`（默认！）**：把所有“值 ≥ 当前行 `120`”的同分同行全打包一起算！逐行输出：`150` → **`390`（橙红高亮：张伟这一行竟然提前把王强的 120 也加进去了！）** → `390` → `480`。
  - 右栏 **`ROWS BETWEEN 1 PRECEDING AND CURRENT ROW`（2 行移动窗口）**：画一个高度只占 2 行的滑动框，框着“上一行 + 当前行”，算出：`150` → `270` → `240` → `210`（常用于算“最近 7 日移动平均销售额”！）。
- **关键流向与高亮**：把张伟所在行在中栏的 `390` 和左栏的 `270` 用红箭头对比圈出，让新手彻底记住这个隐蔽坑。

</DiagramSlot>

```sql
-- 显式写清 ROWS！不要被默认 RANGE 的并列行为坑到
SELECT
  dept,
  emp_name,
  amount,
  SUM(amount) OVER (
    PARTITION BY dept ORDER BY amount DESC
    ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
  ) AS running_sum_rows,
  SUM(amount) OVER (
    PARTITION BY dept ORDER BY amount DESC
    RANGE BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
  ) AS running_sum_range,
  SUM(amount) OVER (
    PARTITION BY dept ORDER BY amount DESC
    ROWS BETWEEN 1 PRECEDING AND CURRENT ROW
  ) AS rolling_2row_sum
FROM sales_q4
WHERE dept = '研发';
```

*(基于上文示例表的预期结果：李娜 `150/150/150`、张伟 **`270/390/270`**、王强 `390/390/240`、赵敏 `480/480/210`。以后写滚动累计或“近 N 日移动平均”，**铁律：永远显式写上 `ROWS BETWEEN ...`！**)*

### 2.3 大厂面试必杀技二：CTE（`WITH`）与 `WITH RECURSIVE` 递归查树

以前写复杂 SQL 就像写一坨没有函数抽离的意大利面条：子查询里套子查询。**CTE（Common Table Expression，公共表表达式，用 `WITH` 开启）** 就像是给 SQL 加上了“**局部变量**”——先定义好一步步命名的临时结果集，最后主查询像读流水账一样从上到下引用它，**而且同一个 CTE 在主查询里可以被多次引用！**

更酷的是 **`WITH RECURSIVE`**：面对电商类目树、企业部门树、评论盖楼嵌套树这种**不知道有几层**的数据，以前只能在 Java/Go 里循环查数据库 10 次（N+1 噩梦），现在一条 SQL 就能一口气把整棵子树连同层级深度和完整路径全捞出来！

<DiagramSlot
  id="sql-adv-03-recursive-cte-tree"
  title="WITH RECURSIVE 递归查 6 行部门树的迭代展开与防死循环机制"
  type="树形分层展开图"
  goal="看懂锚点成员 + UNION ALL 递归成员如何一轮一轮把 4 层部门树拉平，以及遇到脏数据环路时如何止损"
>

- **整体布局**：左侧画「原始 4 层部门树（1 集团总部 → 2 技术中心 / 3 产品中心 → 4 后端 / 5 前端 → 6 支付架构组）」；右侧画「4 轮迭代工作表（Round 0 锚点 → Round 1 → Round 2 → Round 3 → Round 4 空集终止）」。
- **核心元素与标注**：
  - `Round 0（锚点成员）`：捞出 `id = 1, 集团总部, level = 1, path = '集团总部'`。
  - `Round 1`：用上一轮结果 `JOIN departments` 找 `parent_id = 1`，产出 `2 技术中心(level=2)`、`3 产品中心(level=2)`。
  - `Round 2`：产出 `4 后端研发部(level=3)`、`5 前端研发部(level=3)`。
  - `Round 3`：产出 `6 支付架构组(level=4, path='集团总部 > 技术中心 > 后端研发部 > 支付架构组')`。
  - `Round 4`：找不到 `parent_id = 6` 的节点 → **产出 0 行，递归自动停止！**
- **关键流向与高亮**：右下角加一个红框警告气泡：“万一脏数据把总部 `parent_id` 错设成 `6` 形成环路怎么办？① `UNION`（自动去重，仅当不含递增列时能止环）；② 路径查重 `FIND_IN_SET`/字符串判断；③ 数据库强限制 `cte_max_recursion_depth`（MySQL 默认 1000）！”

</DiagramSlot>

```sql
WITH RECURSIVE dept_tree AS (
  -- 1. 锚点成员：起点（根节点）
  SELECT
    id,
    name,
    parent_id,
    1 AS lvl,
    CAST(name AS CHAR(500)) AS full_path,
    CAST(id AS CHAR(500))   AS id_path
  FROM departments
  WHERE parent_id IS NULL

  UNION ALL

  -- 2. 递归成员：拿上一轮的结果 dept_tree 继续向下找子节点
  SELECT
    d.id,
    d.name,
    d.parent_id,
    dt.lvl + 1,
    CONCAT(dt.full_path, ' > ', d.name),
    CONCAT(dt.id_path, ',', d.id)
  FROM departments d
  INNER JOIN dept_tree dt ON d.parent_id = dt.id
  -- 3. 防死循环保险栓：如果路径里已经出现过该 d.id，立即停止绕环！
  WHERE FIND_IN_SET(d.id, dt.id_path) = 0
    AND dt.lvl < 10
)
SELECT id, name, lvl, full_path
FROM dept_tree
ORDER BY full_path;
```

**基于上文示例表的预期结果示意**：6 行部门全部带层级 `lvl`（1~4）和面包屑 `full_path`（如 `'集团总部 > 技术中心 > 后端研发部 > 支付架构组'`）整齐输出。*(小细节：MySQL 里锚点列的 `CAST(name AS CHAR(500))` 非常重要！如果不显式扩宽长度，MySQL 会把 `full_path` 的最大长度锁死在锚点 `'集团总部'` 的 4 个字符宽，下一轮拼接就会直接报 `Data too long` 错！)*

### 2.4 三大高频面试手写 SQL 手把手推导

#### 经典题 1：分组 Top-N（每部门业绩前 2 名）

套路固定为两步：**CTE 里先用窗口函数标号 → 外层 `WHERE` 截断**。选 `DENSE_RANK()` 还是 `ROW_NUMBER()` 取决于业务要“前 2 档（含并列）”还是“硬凑 2 个人”：

```sql
WITH ranked AS (
  SELECT
    dept, emp_name, amount,
    DENSE_RANK() OVER (PARTITION BY dept ORDER BY amount DESC) AS drnk
  FROM sales_q4
)
SELECT dept, emp_name, amount, drnk
FROM ranked
WHERE drnk <= 2
ORDER BY dept, drnk, emp_name;
```

**基于上文示例表的预期结果示意（共 6 行）**：研发部李娜(150, 1)、张伟(120, 2)、王强(120, 2)；销售部陈杰(200, 1)、周婷(200, 1)、吴磊(160, 2)。你看，吴磊因为 `DENSE_RANK` 不跳号，稳稳排在第 2 档。

#### 经典题 2：连续登录至少 3 天的用户（绝杀技巧：日期减序号得恒定锚点！）

拿到 `user_logins` 表（记住：**101 号用户在 `2026-12-01` 登录了两次！**），先用 `DISTINCT` 把同一天多次登录压成 1 行，再做一件极其聪明的事——**用 `login_date` 减去它在组内排出的序号 `rn`！**

如果日期是连续递增的（`12-01, 12-02, 12-03`），序号也是每次加 1（`1, 2, 3`），**两者一相减，差值 `grp_date` 会奇迹般地恒定不变（全是 `2026-11-30`）！** 一旦断了一天跳到 `12-05`，差值立刻变成 `2026-12-01`，天然分进新的一组！

<DiagramSlot
  id="sql-adv-04-consecutive-login-trick"
  title="“日期减去 ROW_NUMBER”把连续登录天数转化为简单 GROUP BY 的魔法推演"
  type="表格变换推演图"
  goal="彻底记住这个面试必杀模板，再也不会在自连接 3 次的沼泽里翻车"
>

- **整体布局**：左中右三张小表依次用箭头连接：「表 1：去重后的 `user_logins`（7 行）」→「表 2：加上 `rn` 与差值 `grp_date`」→「表 3：按 `(user_id, grp_date)` 分组 `HAVING COUNT(*) >= 3`」。
- **核心元素与标注**：
  - 高亮标出 `101` 的前 3 行：`12-01 - 1 = 11-30`、`12-02 - 2 = 11-30`、`12-03 - 3 = 11-30`，用绿色竖条括起来标注 **`grp_date 相同 → 连续 3 天！`**。
  - `101` 的第 4 行 `12-05 - 4 = 12-01` 单独橙色标注“断档产生新锚点，计数 = 1”。
  - `102` 的 `12-01`、`12-03`、`12-04` 分别算出 `11-30`（1 天）和 `12-01`（2 天），均 `< 3` 被淘汰。
- **关键流向与高亮**：右下角提示“如果面试官问连续 7 天、连续 30 天，只需把最后的 `>= 3` 改成 `>= 7` / `>= 30`，一行代码不用多加！”。

</DiagramSlot>

```sql
WITH dedup AS (
  -- 必须先去重！防同一天登录 3 次被误判成连续 3 天！
  SELECT DISTINCT user_id, login_date
  FROM user_logins
),
numbered AS (
  SELECT
    user_id,
    login_date,
    DATE_SUB(
      login_date,
      INTERVAL ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY login_date) DAY
    ) AS grp_date
  FROM dedup
)
SELECT DISTINCT user_id
FROM numbered
GROUP BY user_id, grp_date
HAVING COUNT(*) >= 3;
```

**基于上文示例表的预期结果示意**：仅返回 `101`（`101` 连续登录 `12-01 ~ 12-03` 共 3 天；若问“最大连续天数”，把 `HAVING` 去掉并在外层套 `MAX(cnt)` 即可；在 PostgreSQL 里减法更简短：`login_date - (ROW_NUMBER() ...)::int`）。

#### 经典题 3：次日留存率（别忘了 `LEFT JOIN` 和 `DISTINCT`！）

假设有一张注册/首登记录表 `user_logins`，算每个日期的“次日留存率”（今天来过的人中，明天依然回来的人占比）：

```sql
WITH dedup AS (
  SELECT DISTINCT user_id, login_date FROM user_logins
)
SELECT
  a.login_date,
  COUNT(a.user_id) AS active_users,
  COUNT(b.user_id) AS next_day_retained,
  ROUND(COUNT(b.user_id) * 100.0 / COUNT(a.user_id), 2) AS retention_pct
FROM dedup a
LEFT JOIN dedup b
  ON a.user_id = b.user_id
 AND b.login_date = DATE_ADD(a.login_date, INTERVAL 1 DAY)
GROUP BY a.login_date
ORDER BY a.login_date;
```

*(核心踩坑点：必须先 `dedup` 去重防分母分子虚高；必须用 `LEFT JOIN` 把第二天没回来的用户也留在分母里！在我们的示例表里，`2026-12-01` 有 `101` 和 `102` 共 2 人，`12-02` 仅 `101` 回来，次日留存率恰好 `50.00%`！)*

### 2.5 关系表建模规范：1NF → 2NF → 3NF 与“故意反范式”

会写复杂 SQL 只是半个数据库高手，另一半是**把表设计好**。很多新手建表喜欢把所有东西塞进一张超级宽表——结果很快踩爆三大异常：**插入异常**（没下订单的顾客无处存放）、**更新异常**（改个商品名要改 10 万条订单）、**删除异常**（删掉最后一笔订单连顾客信息也蒸发了）。

**三范式（Normal Form）** 就是帮你拆干净表的手术刀，用大白话记住三句话就行：
- **1NF（列不可再分）**：一个格子里只装一个原子值！别把商品列表 `"iPhone,手机壳,充电器"` 塞进同一个字符串列里（要搜“买了手机壳的订单”直接废掉），必须拆成独立的行（订单明细表 `order_items`）。
- **2NF（非主键列必须完全依赖整个主键，针对联合主键）**：比如订单明细表如果以 `(order_id, sku_id)` 为联合主键，那么“订单创建时间”只依赖 `order_id`（不依赖 `sku_id`），放在明细表里就会反复冗余，必须拎回 `orders` 主表！
- **3NF（消除传递依赖）**：不要在 `orders` 表里既存 `user_id`，又存 `user_vip_level`、`city_zip_code`（因为邮编依赖城市、城市依赖用户，一环套一环，改一次全得改！）。

#### 反转时刻：什么时候必须“故意违反范式”冗余快照？

教科书读到这里容易走极端，把所有表拆得七零八落——结果上线一查发现：**商品涨价后，去年的历史订单总额全跟着变了！顾客搬家改了默认地址，昨晚刚发货的订单地址也跟着变了！**

这就是 **进阶实战和学生思维的巨大分水岭**：**范式消除的是“实时跟随变化的冗余”，但业务历史真相需要“不可篡改的快照冗余”！**
- `order_items`（订单明细表）**必须**冗余下单那一瞬间的 `product_title`、`unit_price`、`sku_spec`！
- `orders`（订单主表）**必须**冗余下单那一瞬间的 `receiver_name`、`receiver_phone`、`shipping_address`！
- 高频报表或读多写少列表中，为了消灭每次打开页面都要连 5 张表的恐怖开销，也会适度冗余 `user_nickname` 或汇总字段 `item_count`（但必须清楚：**只要冗余了会变的数据，就要承担双写一致或异步更新的维护成本！**）。

#### 现代数据库字段类型选型铁律

| 字段用途 | ✅ 推荐类型 | ❌ 绝对禁用 / 踩坑提醒 |
| :--- | :--- | :--- |
| **主键 ID** | `BIGINT UNSIGNED`（雪花/自增）或 `BIGINT` | `INT`（21 亿/42 亿很容易被打满）、随机无序 `UUID` 字符串（严重破坏 B+ 树聚簇页顺序插入！） |
| **金额 / 价格** | **`DECIMAL(12, 2)`** 或 **`BIGINT` 存“分”** | **严禁 `FLOAT` / `DOUBLE`！** 二进制浮点 `0.1 + 0.2 = 0.30000000000000004`，金融对账必出资损！ |
| **时间** | **`DATETIME(3)`**（全链路统一存 UTC！） | 少用 `TIMESTAMP`（32 位有符号整数存在 **2038 年溢出死期**，且随会话时区隐式转换极易乱套！） |
| **短字符串** | `VARCHAR(n)`（按实际合理设上限） | 不要动辄全表 `VARCHAR(255)` 或乱用 `TEXT`（影响内存临时表排序和索引效率），固定长度码如 MD5/国家码可用 `CHAR` |
| **字符集** | **`utf8mb4`**（`utf8mb4_0900_ai_ci`） | **严禁 MySQL 里的假 `utf8`（`utf8mb3`）！** 最多 3 字节，用户昵称里塞一个 4 字节 Emoji 当场报错写入失败！ |
| **布尔状态** | `TINYINT UNSIGNED`（0/1，或枚举小整数） | 不要随便用数据库 `ENUM`（后期改值涉及繁琐 DDL，跨语言映射也别扭） |

## 3. 生产环境高频踩坑：逻辑删除撞上唯一索引的经典血案！

几乎所有后端团队都会在表里加一个软删除字段 `deleted_at DATETIME NULL`（或 `is_deleted TINYINT DEFAULT 0`），避免误删数据无法找回。结果刚加上 `UNIQUE KEY uk_email (email)`，上线第一周客服电话就被打爆了：

> “我昨晚注销了旧账号 `alice@example.com`，今天想用同一个邮箱重新注册，页面一直弹窗报 **‘该邮箱已被注册’**！为什么？！”

因为旧记录在数据库里只是把 `is_deleted` 改成了 `1`，**那一行其实还躺着！** 哪怕你想聪明一点改成联合唯一索引 `UNIQUE KEY uk_email_del (email, is_deleted)`，撑到用户**第二次**注销再注册时，两行已删除记录的 `(email, 1)` 照样撞车报错！

<DiagramSlot
  id="sql-adv-05-soft-delete-unique-collision"
  title="逻辑删除撞上 UNIQUE 唯一索引的报错现场与 3 种生产级根治方案"
  type="对比架构图"
  goal="彻底消灭“删了同名账号再也无法重注册”的线上经典坑，并掌握跨 MySQL/PostgreSQL 最稳的建模套路"
>

- **整体布局**：最上方画「反面报错现场」；下方并排三列展示三种生产级根治方案，每列给出 3 行演示数据示例和核心优缺点角标。
- **核心元素与标注**：
  - **上方反面教材**：`UNIQUE(email, is_deleted)` 中，`('a@x.com', 1)` 第 1 次删除成功，第 2 次删除 `('a@x.com', 1)` 直接弹红色 **`ERROR 1062 Duplicate entry`**！
  - **方案 A（最稳跨库通用）：`delete_token BIGINT DEFAULT 0` 联合唯一**
    - 正常行：`('a@x.com', 0)`；第 1 次删：把 `delete_token` 改成自身主键 **`101`**；第 2 次删：改成 **`205`**！
    - 绿标：`UNIQUE(email, delete_token)`，任意次删除永不冲突，100% 兼容所有数据库且能走普通联合索引！
  - **方案 B（利用 `UNIQUE` 忽略多个 `NULL` 特性）：虚拟生成列 `active_flag`**
    - 正常行：`deleted_at IS NULL` → 计算列为 **`1`**；已删除行 → 计算列为 **`NULL`**。
    - 蓝标：因为 SQL 中 `NULL != NULL`，多个已删行的 `('a@x.com', NULL)` 互不冲突；而存活行 `('a@x.com', 1)` 严格唯一！
  - **方案 C（PG 王牌）：部分唯一索引（Partial Index）**
    - `CREATE UNIQUE INDEX uk_active_email ON users(email) WHERE deleted_at IS NULL;`
    - 紫标：索引只收存活行，体积更小更快！（角标注明：PostgreSQL 原生支持，MySQL 不支持！）
- **关键流向与高亮**：用绿色星标推荐 **方案 A（`delete_token`）** 和 **方案 C（PG 部分索引）** 为一线最干净的落地做法。

</DiagramSlot>

用 SQL 把 **方案 A**（MySQL / PG 通吃、零黑魔法）和 **方案 B**（MySQL 8.0 零侵入计算列）写出来对比：

```sql
-- ✅ 方案 A（推荐！最直观、跨库通用）：delete_token 存 0（存活）或 id（已删）
CREATE TABLE users_v1 (
  id BIGINT PRIMARY KEY,
  email VARCHAR(120) NOT NULL,
  deleted_at DATETIME(3) NULL,
  delete_token BIGINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_email_active (email, delete_token)
);
-- 软删除时执行：
-- UPDATE users_v1 SET deleted_at = NOW(3), delete_token = id WHERE id = 101;

-- ✅ 方案 B（MySQL 8.0 巧用 NULL 不冲突特性）：虚拟列不用业务代码手动维护 delete_token！
CREATE TABLE users_v2 (
  id BIGINT PRIMARY KEY,
  email VARCHAR(120) NOT NULL,
  deleted_at DATETIME(3) NULL,
  active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL,
  UNIQUE KEY uk_email_active (email, active_flag)
);

-- ✅ 方案 C（PostgreSQL 专属王牌）：部分唯一索引，索引里压根不存已删垃圾行！
-- CREATE UNIQUE INDEX uk_users_email_active ON users (email) WHERE deleted_at IS NULL;
```

*(额外避坑：`UNIQUE(email, deleted_at)` 乍一看好像也能用 `deleted_at` 的时间戳区分，但高并发下万一同一毫秒内连续创建又删除两次，照样撞车！用主键 `id` 做 `delete_token` 才是数学意义上绝对唯一。同时提醒一个窗口函数性能坑：**窗口函数需要把输入数据全量排序并物化到临时表（`filesort` / `Temporary`）**，千万别对着没加 `WHERE` 过滤的 5000 万行大表直接裸跑 `ROW_NUMBER() OVER ()`！)*

## 4. 选型权衡（Trade-off）与生产实战视角

1. **复杂报表 SQL 放哪里算？**
   - 几万行以内、低频运营报表：直接用窗口函数 / CTE 在 MySQL/PG 算，开发成本最低。
   - **高并发在线核心接口**：不要在主库跑多表 `JOIN` + 三层窗口函数！要么提前做汇总表/Redis 预计算，要么只捞原始 ID 交由应用层内存组装（甚至减少主库 CPU 负担）。
   - **亿级历史数据分析看板**：别折磨 OLTP 关系库了，通过 CDC 把数据同步到列式分析引擎 [ClickHouse](/04-databases-nosql-analytics/clickhouse/01-olap-and-columnar-engine)，速度能快出几十到上百倍！
2. **逻辑删除 vs 物理删除（合规大局观）**：
   - 业务日常运营喜欢逻辑删除（防手滑误删、保留审计轨迹），但它的隐蔽代价很大：**表会越来越臃肿、每条查询都必须死记硬背加 `WHERE deleted_at IS NULL`、索引体积翻倍、而且撞上唯一索引坑**。
   - 在面向欧洲用户的出海系统中，遇到 **GDPR**（欧盟《通用数据保护条例》）规定的**“被遗忘权”** 时，光把 `deleted_at` 标成已删绝对不合规——必须真正物理清除或销毁加密密钥！通常的做法是：热点主表保持精简（重要历史走归档表 `users_archive`），核心隐私字段按合规流程彻底擦除。
3. **跨层级查询的演进路线**：几百节点的组织树直接用 `WITH RECURSIVE`；百万级高频读路径（如电商商品全类目树），可以考虑维护一张 `closure_table`（闭包表）或物化路径列 `ancestors = '1/2/4'`（配合前缀索引）换取 `O(1)` 读取速度！

## 5. 常见追问

**第 1 问（校招破冰）：“`ROW_NUMBER()`、`RANK()` 和 `DENSE_RANK()` 有什么区别？窗口函数和 `GROUP BY` 的本质区别是什么？”**
- **自然串联作答**：本质区别是**会不会折叠行**——`GROUP BY` 会把每组多行压缩成 1 行汇总；窗口函数在 `PARTITION BY` 划定的画框内算聚合或排名，但**保留全部原始明细行**。遇到并列值 `150, 120, 120, 90` 时，`ROW_NUMBER` 硬给 `1, 2, 3, 4`；`RANK` 像奥运奖牌榜给 `1, 2, 2, 4`（并列后跳号）；`DENSE_RANK` 给 `1, 2, 2, 3`（并列后紧接顺延）。

**第 2 问（顺势追问）：“那我想直接查出每个部门业绩第 1 名，能把 `WHERE ROW_NUMBER() OVER (...) = 1` 写在一句 SQL 里吗？为什么？”**
- **自然串联作答**：不能。因为按 SQL 逻辑执行顺序，窗口函数是在 `WHERE`、`GROUP BY`、`HAVING` 之后才执行的，在 `WHERE` 阶段排名号还没算出来，数据库会直接报错。标准做法是用 `WITH`（CTE）或者子查询先把排名列算出来，再在外层 `WHERE rn = 1` 过滤。*(注：少数现代分析库如 DuckDB/BigQuery 有 `QUALIFY` 语法糖专门过滤窗口结果，但 MySQL 和 PostgreSQL 仍需包一层 CTE。)*

**第 3 问（实战加码）：“现场口述一下怎么用 SQL 查‘连续登录 3 天以上的用户’，有什么容易忽略的边界？”**
- **自然串联作答**：核心思路是 **“去重 + 构造恒定锚点”**。第一步必须先按 `(user_id, login_date)` 做 `DISTINCT` 去重（**这是最大边界！否则同一天登 3 次会被误算！**）；第二步用 `ROW_NUMBER()` 按用户分区、按日期排序，再用 `login_date - rn` 得到锚点日期 `grp_date`——连续登录的那几天，日期和序号同步加 1，相减差值完全相同；第三步按 `(user_id, grp_date)` 分组 `HAVING COUNT(*) >= 3` 就能秒出结果。

**第 4 问（建模拷打）：“你们做订单表时，严格遵守第三范式了吗？商品价格和收货地址放哪里？”**
- **自然串联作答**：不能教条地死守 3NF。基础主数据（用户、商品、SKU）按 3NF 拆分避免更新异常；但 **订单与订单明细属于交易快照**，必须故意**反范式冗余**下单那一刻的商品标题、单价、规格和收货地址——否则商品后来调价或用户搬家，历史订单账单就会被篡改，严重违反财务不可变原则。

**第 5 问（进阶实战压轴）：“表里加了逻辑删除 `deleted_at`，结果用户注销邮箱后重新注册报 `Duplicate entry`，怎么彻底解决？跨 MySQL 和 PostgreSQL 怎么选？”**
- **自然串联作答**：这是因为软删除行还占着 `UNIQUE(email)` 位置，就算改成 `UNIQUE(email, is_deleted)` 第二次删除照样撞车。生产里有三套解法：最通用稳妥的是加一列 `delete_token BIGINT DEFAULT 0`，存活时为 `0`、删除时更新为该行唯一主键 `id`，建 `UNIQUE(email, delete_token)`；MySQL 8.0 也可以利用 `UNIQUE` 忽略多个 `NULL` 的特性建虚拟生成列（存活为 `1`、已删为 `NULL`）；如果用 PostgreSQL，最优雅的是原生**部分唯一索引** `WHERE deleted_at IS NULL`，不仅永不冲突，还连带把已删行挡在索引之外节省空间。
