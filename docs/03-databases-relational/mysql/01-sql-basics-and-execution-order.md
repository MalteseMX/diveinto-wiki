---
title: 零基础 SQL 核心实战入门：表约束、逻辑执行顺序、四大 JOIN 与 NULL 三值逻辑
description: 从“为什么不用 Excel 管 10 万条订单”出发，用 5 位用户与 7 笔真实订单数据手把手推演四大约束、SELECT 书写顺序与逻辑执行顺序、四大 JOIN 韦恩图、NULL 三值逻辑（含 NOT IN 零行惨案）以及 GROUP BY / COUNT / UNION 核心避坑。
---

# 零基础 SQL 核心实战入门：表约束、逻辑执行顺序、四大 JOIN 与 NULL 三值逻辑

> **阅读梯度**：`Lv0 零基础` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [启蒙 ① 程序与终端](/00-roadmap/primer-01-programming-and-terminal)（读完本篇即可无缝衔接 [高级 SQL 与表建模](/03-databases-relational/mysql/02-sql-window-cte-and-modeling) 与 [MySQL 架构与 InnoDB 全景](/03-databases-relational/mysql/03-architecture-and-sql-flow)）
> **核心内容**：
> - 为什么几百行数据用 Excel 很香，但到了业务系统必须换成关系型数据库？主键、外键、唯一键、非空约束各自在守卫什么底线？
> - **SQL 最核心的底层心智**：为什么你按 `SELECT ... FROM ... WHERE ...` 的顺序写代码，数据库却偏偏按另一套顺序执行？为什么 `WHERE` 里不能用 `SELECT` 起的别名？
> - `INNER` / `LEFT` / `RIGHT` / `FULL OUTER` / `CROSS JOIN` 到底怎么连表才不丢行、不炸库？为什么新手把右表条件写进 `WHERE` 会让 `LEFT JOIN` 当场“变质”？
> - **`NULL` 三值逻辑**为什么能让 `col = NULL` 什么都查不出来，甚至让一条看起来无比正确的 `NOT IN` 子查询静默返回 **0 行**？

## 0. 为什么不用 Excel 存订单？

假设你和朋友合伙开了一家线上咖啡店，第一周每天只有 20 单，拿一张 Excel 表格登记绰绰有余：第一列写订单号，第二列写顾客姓名，第三列写手机号，第四列写买了什么、多少钱。

撑到第 2 个月，日订单涨到 5,000 单，表格长到了 30 万行，你很快就会崩溃：
1. **复制粘贴改到手抽筋（数据冗余与不一致）**：老顾客张三换了手机号，你得在这张表里翻出他过去下过的 80 条订单逐个改一遍；万一漏改了 2 条，同一位客户在系统里就长出了两个电话号码。
2. **手抖写脏数据无人拦截（缺乏约束）**：实习生把订单金额填成文字 `"两杯拿铁"`，或者把两笔不同订单填成同一个订单号，Excel 照单全收，月底对账直接炸锅。
3. **两个人同时保存会互相覆盖**：你和运营同时打开文件改状态，后点“保存”的直接把对方改的 10 行冲没了。
4. **越查越卡**：打开 30 万行表格都要转圈 10 秒，更别提每秒同时有几百个用户查“我的历史订单”。

**关系型数据库（Relational Database，例如 MySQL、PostgreSQL）** 就是为了解决这些痛点而诞生的。它把数据按“主题”拆成多张规整的二维**表（Table）**，再用一门专门的声明式语言——**SQL（Structured Query Language，结构化查询语言）** 来对表发号施令。

> **核心结论**：写 Java、Go、Python 是**命令式**的——你得一步步教计算机“先打开循环、再比对、再放进列表”；写 SQL 是**声明式**的——你只负责清清楚楚说出 **“我想要什么样的结果集合”**，至于底层怎么走索引、怎么读磁盘，全交给数据库优化器去操心。

### 关系表的四个核心概念与四大“安检门”约束

先用 1 分钟把表世界里的术语翻译成大白话：
- **数据库（Database）**：装很多张相关表格的大文件夹，比如 `coffee_shop`。
- **表（Table）**：存放同一类实体的二维表格，比如用户表 `users`、订单表 `orders`。
- **行（Row / Record）**：一条具体的业务数据，例如“Alice 这个用户”或“101 号订单”。
- **列（Column / Field）**：描述实体的一个属性，例如 `username`、`amount`，同一列里的每个格子必须遵守同一种数据类型（整数就是整数、日期就是日期）。

光分表还不够，如果允许随便往表里塞垃圾值，很快又会退回 Excel 的混乱。于是数据库在表上设了四道“安检门”，叫**约束（Constraint）**：

| 约束名称 | SQL 关键字 | 大白话作用（没有它会怎样？） | 真实业务例子 |
| :--- | :--- | :--- | :--- |
| **主键约束** | `PRIMARY KEY` | 每行数据的“唯一身份证号”，**不能重复、不能为空**。没有它，删改时可能分不清两行一模一样的数据 | `users.id`、`orders.id` |
| **唯一约束** | `UNIQUE` | 这列的值不能撞车，但**可以为空 `NULL`**（且标准 SQL/MySQL 中多个 `NULL` 互不冲突）。没有它，同一个手机号能注册 10 个账号 | `users.email`、`orders.order_no` |
| **非空约束** | `NOT NULL` | 绝不允许填“未知空值 `NULL`”。没有它，计算或业务代码处处要判空防崩 | `users.username`、`orders.amount` |
| **外键约束** | `FOREIGN KEY` | 强行绑定两张表的父子关系，防止订单表里出现一个根本不存在的 `user_id = 999` 孤儿数据 | `orders.user_id` 引用 `users.id` |

*(先埋一个社招伏笔：在课程里老师会强调外键约束，但到了互联网大厂高并发生产库里，你会发现很多 MySQL 表**故意不建物理外键**，而是由业务代码来维护这种逻辑关联。具体代价与权衡，我们在第 4 节展开讲透。)*

## 1. SQL 四大家族与一张贯穿全文的真实演示表

进入写 SQL 之前，先记住工程师圈里常用的四类“缩写黑话”——其实它们只是按 **“你在干什么操作”** 把 SQL 分成了四个抽屉：

- **DDL（Data Definition Language，数据定义语言）**：造表、改表结构、删表、建索引——改的是“表壳子”，关键字有 `CREATE`、`ALTER`、`DROP`、`TRUNCATE`。
- **DML（Data Manipulation Language，数据操作语言）**：往表里增、删、改数据行——动的是“表里的内容”，关键字有 `INSERT`、`UPDATE`、`DELETE`。
- **DQL（Data Query Language，数据查询语言）**：从表里查数据（平时占你 80% 工作量、面试占 90% 考点！），核心关键字就是 `SELECT`。
- **DCL（Data Control Language，数据控制语言）**：管账号权限和事务开关，关键字有 `GRANT`、`REVOKE`（事务的 `COMMIT`、`ROLLBACK` 有时也被单独归为 TCL）。

### 准备我们的演示数据（下文所有 SQL 都基于这两张表推演）

为了让你亲眼看清每一条 SQL 到底是怎么算出结果的，我们先建两张极简的电商演示表：**`users`（5 位用户）** 与 **`orders`（7 笔订单）**。注意，我故意在数据里埋了 **3 颗真实生产里天天见的“地雷”**：
1. `5 号用户 eve` **从来没有下过单**，而且城市 `city` 为 `NULL`；
2. `1 号用户 alice` 的推荐人 `referrer_id` 为 `NULL`（她是元老种子用户，没人推荐她）；
3. `107 号订单` 的 `user_id` 为 `NULL`（模拟游客下单或历史脏数据），部分订单的优惠码 `coupon_code` 也为 `NULL`。

```sql
CREATE TABLE users (
  id BIGINT PRIMARY KEY,
  username VARCHAR(50) NOT NULL,
  city VARCHAR(30) NULL,
  referrer_id BIGINT NULL
);

CREATE TABLE orders (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NULL,
  amount DECIMAL(10, 2) NOT NULL,
  status VARCHAR(20) NOT NULL,
  coupon_code VARCHAR(30) NULL
);

INSERT INTO users VALUES
  (1, 'alice', '上海', NULL),
  (2, 'bob',   '北京', 1),
  (3, 'carol', '上海', 1),
  (4, 'dave',  '深圳', 2),
  (5, 'eve',   NULL,   2);

INSERT INTO orders VALUES
  (101, 1,    200.00, 'PAID',      'SAVE10'),
  (102, 1,    350.00, 'PAID',      NULL),
  (103, 2,    150.00, 'PAID',      'SAVE20'),
  (104, 2,     80.00, 'CANCELLED', NULL),
  (105, 3,    500.00, 'PAID',      NULL),
  (106, 4,    120.00, 'PENDING',   'SAVE10'),
  (107, NULL,  90.00, 'PAID',      NULL);
```

### 新手第一脚必踩的懵圈坑：起个别名怎么还报错？

假设老板让你查“所有实付金额折后（这里先假设统一打 9 折）超过 180 元的订单”。你按人的直觉写出了下面这句代码：

```sql
SELECT id, amount * 0.9 AS discounted_amount
FROM orders
WHERE discounted_amount > 180;
```

你满心欢喜一回车，数据库当场甩给你一个冷冰冰的报错：

`ERROR 1054 (42S22): Unknown column 'discounted_amount' in 'where clause'`

新手当场石化：“我明明在第一行清清楚楚定义了 `AS discounted_amount`，你怎么睁眼说瞎话，说不认识这个列？！”

这个报错，正是打开 SQL 底层世界大门的第一把金钥匙：**数据库并不是像人读文章一样，从第一行 `SELECT` 往下读到最后一行 `LIMIT` 的。**

## 2. 现代 SQL 核心执行原理深度解剖

### 2.1 灵魂核心：书写顺序 vs 逻辑执行顺序

为什么 SQL 要反人类地把 `SELECT` 放在第一行？因为 1970 年代 IBM 发明 SQL 时，希望它读起来像一句流畅的英语句子：“选出（SELECT）姓名、金额，来自（FROM）订单表，满足（WHERE）……”

但对数据库引擎而言，**你还没告诉我数据在哪个表里（`FROM`）、哪几行符合条件（`WHERE`），我根本不知道要算哪些行的 `SELECT` 表达式！**

所以，标准 SQL 规定了严格且固定的 **逻辑执行顺序（Logical Query Processing Order）**——每一环都只吃上一环产出的“虚拟临时表”，再把加工后的新虚拟表交给下一环：

<DiagramSlot
  id="sql-base-01-execution-pipeline"
  title="SQL 书写顺序 vs 数据库逻辑执行顺序（流水线 11 步接力图）"
  type="左右对照流水线图"
  goal="一击打通为什么 WHERE 不能引用 SELECT 别名、为什么 HAVING 和 WHERE 分工不同、以及 ORDER BY 与 LIMIT 为什么放最后"
>

- **整体布局**：左侧窄栏列出「人类书写顺序（`SELECT → FROM → JOIN/ON → WHERE → GROUP BY → HAVING → ORDER BY → LIMIT`）」，用虚线标出顺序编号；右侧为主视觉，画一条从上往下弯折的「数据库引擎逻辑流水线」，共 11 个加工工位，每个工位旁边标注当前阶段生成的虚拟表变化。
- **核心元素与标注**：
  - ① `FROM` + ② `ON` + ③ `JOIN`（先把相关表拼出一张大宽表，确定数据源）。
  - ④ `WHERE`（逐行安检过滤原始行；红字气泡标注：**此时 `SELECT` 还没执行，别名根本不存在！也不能用 `SUM/COUNT` 等聚合函数！**）。
  - ⑤ `GROUP BY` + ⑥ 聚合计算（把多行折叠成按组汇总的结果）。
  - ⑦ `HAVING`（过滤“分组之后”的统计结果）。
  - ⑧ `SELECT`（终于计算列表达式、起 `AS` 别名！绿字气泡标注：**别名在这个时刻才正式诞生！**）。
  - ⑨ `DISTINCT`（对算好的结果集去重）。
  - ⑩ `ORDER BY`（排序，此时已能安全使用 `SELECT` 别名）。
  - ⑪ `LIMIT / OFFSET`（最后才截取前 N 行返回给客户端）。
- **关键流向与高亮**：从左侧的 `SELECT` 行拉出一根长长的橙色弯曲箭头指向右侧第 ⑧ 步，突出它“写得最早、执行很晚”的反直觉真相；把第 ④ 步 `WHERE` 与第 ⑧ 步 `SELECT` 之间用红叉虚线标注“不可反向引用别名”。

</DiagramSlot>

用一条综合查询把这条流水线从头走一遍：

```sql
SELECT
  u.city,
  COUNT(o.id) AS paid_order_cnt,
  SUM(o.amount) AS total_amount
FROM users u
INNER JOIN orders o ON u.id = o.user_id
WHERE o.status = 'PAID'
GROUP BY u.city
HAVING SUM(o.amount) >= 300
ORDER BY total_amount DESC
LIMIT 2;
```

跟着引擎的视角逐站验货：
1. **`FROM users u` 与 `INNER JOIN orders o ON u.id = o.user_id`**：把 5 位用户和 7 笔订单按 `id = user_id` 拼接，得到 6 行匹配的宽表（没有下单的 `eve` 和 `user_id` 为空的 `107` 订单被排除）。
2. **`WHERE o.status = 'PAID'`**：逐行检查状态，踢掉 `104（CANCELLED）` 和 `106（PENDING）`，剩下 **4 行**（订单 `101, 102, 103, 105`）。
3. **`GROUP BY u.city` + 聚合函数**：把这 4 行按城市装桶——`上海`桶里有 `101(200), 102(350), 105(500)` 共 3 单合计 `1050.00`；`北京`桶里有 `103(150)` 共 1 单合计 `150.00`。
4. **`HAVING SUM(o.amount) >= 300`**：按组过滤！`北京`桶总计 `150.00 < 300` 被踢掉，只剩`上海`桶。
5. **`SELECT`**：终于算出输出列，并给它们正式挂上别名 `paid_order_cnt` 和 `total_amount`。
6. **`DISTINCT`**：本例没写，原样跳过。
7. **`ORDER BY total_amount DESC`**：此时 `SELECT` 已经诞生了别名，所以这里放心大胆用 `total_amount` 排序。
8. **`LIMIT 2`**：最多只吐出前 2 行。

**基于上文示例表的预期结果示意**：

| `city` | `paid_order_cnt` | `total_amount` |
| :--- | ---: | ---: |
| `上海` | `3` | `1050.00` |

> **跨数据库方言避坑小贴士**：按严格的 ANSI SQL 国际标准（各主流关系型数据库通用的基础 SQL 语法规范），不仅 `WHERE` 不能用 `SELECT` 别名，连 `GROUP BY` 和 `HAVING` 也不能用（因为它们都在 `SELECT` 之前执行）。但 **MySQL 偷偷做了扩展**，允许你在 `GROUP BY`、`HAVING` 里直接写 `SELECT` 的列别名；而 **PostgreSQL 会严格按标准报错！** 所以跨库稳妥写法是：**在 `WHERE`、`GROUP BY`、`HAVING` 里老老实实写原始表达式（如 `SUM(o.amount) >= 300`），只在 `ORDER BY` 里放心用别名。**

### 2.2 四大 `JOIN` 韦恩图直觉与 `CROSS JOIN` 炸库警告

业务数据拆成多张表后，查询时就必须把它们再“拼”起来。假设左表是集合 `users`（A），右表是集合 `orders`（B），新手用**两个相交的圆（韦恩图）** 一秒就能记住所有连接方式：

<DiagramSlot
  id="sql-base-02-join-venn-matrix"
  title="五大 JOIN 韦恩图矩阵与实际匹配行对比（users 5 行 × orders 7 行）"
  type="矩阵对比图"
  goal="彻底分清 INNER、LEFT、RIGHT、FULL OUTER 与 CROSS JOIN 各自保留哪些行，并掌握 MySQL 模拟 FULL OUTER JOIN 的套路"
>

- **整体布局**：2 行 × 3 列卡片矩阵（最后一个格子留作「模拟写法提示」）。每个卡片上半部分画左圆 `users (A)` 和右圆 `orders (B)` 的着色区域，下半部分用简短标签标出基于示例表的预期行数和独有行。
- **核心元素与标注**：
  - 卡片 1 **`INNER JOIN`**：仅涂色中间交集。标注：`共 6 行（订单 101~106）；eve 与订单 107 双双丢弃`。
  - 卡片 2 **`LEFT JOIN`**：涂色整个左圆 A + 交集。标注：`共 7 行；保住 eve（订单列全填 NULL）`。
  - 卡片 3 **`RIGHT JOIN`**：涂色整个右圆 B + 交集。标注：`共 7 行；保住订单 107（用户列全填 NULL）`。
  - 卡片 4 **`FULL OUTER JOIN`**：两圆全部涂色。标注：`共 8 行；同时保住 eve 与订单 107！红字角标：MySQL 无此关键字，需 UNION 模拟`。
  - 卡片 5 **`CROSS JOIN`（笛卡尔积）**：不画圆，改为 `5 行 × 7 行` 的网格点阵爆满整张卡片，红色警示标 **`共 35 行！两张 10 万行表误连 = 100 亿行炸库！`**。
  - 卡片 6 **`LEFT JOIN ... WHERE B.key IS NULL`（反连接 / 差集）**：只涂色左圆 A 的月牙部分。标注：`仅保留“从没下过单的用户” = 1 行（eve）`。
- **关键流向与高亮**：所有被保留但对方表没匹配到的格子统一用浅灰底标 `NULL`，让新手瞬间理解 `NULL` 是从哪冒出来的。

</DiagramSlot>

逐一对照我们演示表的真实结果来看：

1. **`INNER JOIN`（内连接，简写 `JOIN`）**：最严格的“双向奔赴”——两张表必须都能按 `ON u.id = o.user_id` 对上号才留下。结果 **6 行**（订单 `101`~`106`），既没有 `eve`，也没有 `107`。
2. **`LEFT JOIN`（左外连接，`LEFT OUTER JOIN` 的简写）**：保左表全员！左表 `users` 的 5 个人一个都不能少；如果 `eve` 在右边找不到匹配订单，数据库就给她硬拼一行，右边所有 `orders.*` 字段全填 `NULL`。结果 **7 行**。
3. **`RIGHT JOIN`（右外连接）**：与左连接完全镜像，保右表全员。这里会保住 `107` 号订单，左边 `users.*` 字段全填 `NULL`。结果 **7 行**。*(生产习惯：为了 SQL 从左到右顺着读，团队通常把主表放左边统一用 `LEFT JOIN`，极少写 `RIGHT JOIN`。)*
4. **`FULL OUTER JOIN`（全外连接）**：两边一个都不丢，结果 **8 行**（6 行匹配 + `eve` + `107`）。**注意！PostgreSQL 和 SQL Server 原生支持 `FULL OUTER JOIN`，但 MySQL 截至 8.0/8.4 依然不支持这个语法！** 在 MySQL 里必须用 `UNION` 手动拼起来：

```sql
-- MySQL 模拟 FULL OUTER JOIN（用 UNION ALL 拼上左表没匹配到的和右表独有的，性能比 UNION 更高！）
SELECT u.id AS user_id, u.username, o.id AS order_id, o.amount
FROM users u
LEFT JOIN orders o ON u.id = o.user_id

UNION ALL

SELECT u.id AS user_id, u.username, o.id AS order_id, o.amount
FROM users u
RIGHT JOIN orders o ON u.id = o.user_id
WHERE u.id IS NULL;
```

**基于上文示例表的预期结果示意（共 8 行）**：

| `user_id` | `username` | `order_id` | `amount` |
| :--- | :--- | :--- | ---: |
| `1` | `alice` | `101` | `200.00` |
| `1` | `alice` | `102` | `350.00` |
| `2` | `bob` | `103` | `150.00` |
| `2` | `bob` | `104` | `80.00` |
| `3` | `carol` | `105` | `500.00` |
| `4` | `dave` | `106` | `120.00` |
| `5` | `eve` | `NULL` | `NULL` |
| `NULL` | `NULL` | `107` | `90.00` |

*(这里有个非常漂亮的细节：下半段加了 `WHERE u.id IS NULL`，所以不会重复吐出那 6 行已匹配数据，因此可以放心用不用去重排序的 `UNION ALL` 替代 `UNION`，避免无意义的性能损耗。)*

5. **`CROSS JOIN`（交叉连接 / 笛卡尔积）**：没有 `ON` 条件，把左表每一行强行和右表每一行两两配对。`5 行 × 7 行 = 35 行`。它平时只有极少数合法用途（比如生成“7 种颜色 × 5 种尺码”的全部 SKU 组合）；**一旦你在业务查询里忘了写 `ON` 条件，两张 10 万行的大表相乘就是 100 亿行，瞬间把数据库内存、临时磁盘和 CPU 全部打爆！**

### 2.3 `NULL` 三值逻辑：最阴险的“未知幽灵”

学过 Java、Go、Python 的新手最容易把 SQL 的 `NULL` 当成普通值来比较——以为它就像数字 `0` 或空字符串 `""`。

大错特错！**在 SQL 世界里，`NULL` 不代表“0”，也不代表“空字符串”，它代表“不知道（Unknown / Missing）”！**

试想一个生活场景：我手里攥着一个盲盒，你手里也攥着一个盲盒，我问你：“这两个盲盒里的东西一样吗？”你唯一诚实的回答既不是“是（TRUE）”，也不是“否（FALSE）”，而是 **“不知道（UNKNOWN）”！**

因此，SQL 的布尔判断不是非黑即白的“二值逻辑”，而是**三值逻辑（Three-Valued Logic，3VL）：`TRUE`、`FALSE`、`UNKNOWN`**。

<DiagramSlot
  id="sql-base-03-null-three-valued-logic"
  title="NULL 三值逻辑真值表与 NOT IN 含 NULL 返回 0 行的推导链"
  type="逻辑真值表与展开图"
  goal="彻底明白为什么 col = NULL 永远查不出数据，以及为什么子查询混进一个 NULL 就会毒死整条 NOT IN"
>

- **整体布局**：左半边为简洁直观的「3VL 逻辑运算矩阵（`AND` / `OR` / `NOT`）」；右半边为自上而下的「`NOT IN` 惨案代数展开链路」。
- **核心元素与标注**：
  - 左半边突出三条反直觉规律：
    - `UNKNOWN AND FALSE = FALSE`（只要有一个明确是假，整体必假）。
    - `UNKNOWN AND TRUE = UNKNOWN`（被“不知道”传染！）。
    - `UNKNOWN OR TRUE = TRUE`（只要有一个明确是真，整体必真）；`NOT UNKNOWN = UNKNOWN`。
    - 底部标出 **`WHERE` 与 `HAVING` 铁律：只放行结果为 `TRUE` 的行，`FALSE` 和 `UNKNOWN` 统统拦截丢弃！**
  - 右半边逐步展开 `SELECT * FROM users WHERE id NOT IN (SELECT referrer_id FROM users)`：
    - 步骤① 子查询产出集合：`(NULL, 1, 1, 2, 2)`（红圈高亮那个毒药 **`NULL`**）。
    - 步骤② 以 `id = 3 (carol)` 为例展开：`3 != NULL AND 3 != 1 AND 3 != 2`。
    - 步骤③ 计算每项：`UNKNOWN` AND `TRUE` AND `TRUE` → **`UNKNOWN`**！
    - 步骤④ `WHERE` 拦截 `UNKNOWN` → **最终返回 0 行（空结果集）！**
- **关键流向与高亮**：把 `NULL` 节点标为醒目紫/红色警示色，让“一颗老鼠屎坏了一锅汤”的传播路径一目了然。

</DiagramSlot>

亲手验证三个每天都有人踩的 `NULL` 坑：

**坑 1：`WHERE city = NULL` 和 `WHERE city != NULL` 永远返回 0 行！**
哪怕表里明明躺着 `5 号用户 eve` 的 `city` 是 `NULL`，`NULL = NULL` 的结果依然是 `UNKNOWN`，`WHERE` 只放行 `TRUE`，所以一条都查不到。
- **正确判空写法**：`WHERE city IS NULL` 或 `WHERE city IS NOT NULL`。
- **如果要“查不是上海的用户”呢？** 如果你写 `WHERE city != '上海'`，会把 `city = NULL` 的 `eve` 也**静默吞掉**！因为 `NULL != '上海'` 也是 `UNKNOWN`！想要同时保住 `eve`，必须写成 `WHERE city != '上海' OR city IS NULL`，或者在 MySQL 里用专门的 NULL 安全等号 `<=>`（`WHERE NOT (city <=> '上海')`；PostgreSQL 用标准语法 `WHERE city IS DISTINCT FROM '上海'`）。

**坑 2：`NOT IN` 子查询里只要混进一个 `NULL`，整条查询直接返回 0 行！**

你想查“哪些用户从来没有推荐过别人？”——直觉写下：

```sql
-- 危险！极度危险的写法！
SELECT id, username
FROM users
WHERE id NOT IN (SELECT referrer_id FROM users);
```

肉眼看 `users` 表：`1 (alice)` 和 `2 (bob)` 当过推荐人，所以 `3 (carol)`、`4 (dave)`、`5 (eve)` 肯定应该被查出来吧？

**基于上文示例表的预期结果示意**：**`Empty set (0 rows)`——整整齐齐 0 行！**

原因就是上面图里展开的那条公式：`id NOT IN (NULL, 1, 1, 2, 2)` 等价于 `id != NULL AND id != 1 AND id != 2`。由于 `id != NULL` 永远算出 `UNKNOWN`，整个 `AND` 表达式的结果永远不可能是 `TRUE`，所有行全军覆没！

- **两套根治写法**（推荐第一种 **`NOT EXISTS`**，既免疫 `NULL`，语义也最清晰）：

```sql
-- 解法 A（最推荐）：NOT EXISTS 不会受子查询 NULL 值传染！
SELECT u.id, u.username
FROM users u
WHERE NOT EXISTS (
  SELECT 1
  FROM users sub
  WHERE sub.referrer_id = u.id
);

-- 解法 B：如果坚持用 NOT IN，必须显式过滤掉子查询里的 NULL
SELECT id, username
FROM users
WHERE id NOT IN (
  SELECT referrer_id
  FROM users
  WHERE referrer_id IS NOT NULL
);
```

**基于上文示例表的预期结果示意（3 行全部正确找回）**：`(3, 'carol')`、`(4, 'dave')`、`(5, 'eve')`。

**坑 3：`NULL` 在排序和聚合里的“性格分裂”**
- 在 `GROUP BY` 和 `DISTINCT` 中，数据库又把**所有 `NULL` 归到同一组**视为相等（否则 100 条未知城市会碎成 100 个组）。
- 在 `SUM`、`AVG`、`MIN`、`MAX`、`COUNT(col)` 这些聚合函数里，**`NULL` 会被直接跳过忽略**！（`AVG(col)` 的分母是**非 NULL 行数**，而不是总行数——如果你希望 `NULL` 按 0 参与平均分，必须写 `AVG(COALESCE(col, 0))`（`COALESCE` 会返回参数列表里的第一个非 `NULL` 值，也就是把 `NULL` 兜底成 `0`）。）
- 在 `ORDER BY ASC` 时，**MySQL 把 `NULL` 当作最小值排在最前面**，而 **PostgreSQL 默认把 `NULL` 排在最后面**（跨库迁移时务必显式写 `NULLS LAST` / `IS NULL` 兜底）。

### 2.4 `GROUP BY` + `HAVING`、`COUNT` 三兄弟与 `UNION` vs `UNION ALL`

这三组是校招面试高频必问，放在逻辑执行顺序的框架下看简直易如反掌：

<DiagramSlot
  id="sql-base-04-groupby-having-count"
  title="WHERE 与 HAVING 分工、COUNT 三兄弟语义对比及 GROUP BY 分桶过程"
  type="分桶与计数对比图"
  goal="直观区分行级过滤与组级过滤，并看清 COUNT(*)、COUNT(1)、COUNT(coupon_code) 在同一张 7 行表上的真实差异"
>

- **整体布局**：上方为「先 `WHERE` 剔除单行 → 再 `GROUP BY` 装桶 → 最后 `HAVING` 剔除整桶」三段漏斗；下方为一张 7 行 `orders` 表的扫描箭头对比图，分别展示 `COUNT(*)`、`COUNT(1)`、`COUNT(coupon_code)` 和 `COUNT(DISTINCT coupon_code)` 的计数规则。
- **核心元素与标注**：
  - 上半漏斗标注效率铁律：**能在 `WHERE` 提前过滤掉的行，绝不要拖到 `HAVING` 再过滤！**（早过滤能走索引且减少分组内存开销）。
  - 下半 7 行 `orders` 表的 `coupon_code` 列中，用绿色勾标出 `101(SAVE10)`、`103(SAVE20)`、`106(SAVE10)` 三个非空值，用灰色叉标出另外 4 个 `NULL`。
  - 四条统计气泡框汇总预期值：`COUNT(*) = 7`、`COUNT(1) = 7`、`COUNT(coupon_code) = 3`、`COUNT(DISTINCT coupon_code) = 2`。
- **关键流向与高亮**：特别用蓝色高亮气泡标出“MySQL InnoDB 官方优化：`COUNT(*)` 和 `COUNT(1)` 性能几乎完全一致，规范推荐直接写 `COUNT(*)`”。

</DiagramSlot>

#### 1. `WHERE` vs `HAVING`：能写 `WHERE` 就别写 `HAVING`

- **`WHERE`**：发生在分组**之前**，针对**单条原始行**做筛选，不能写 `SUM()`/`COUNT()` 等聚合函数，但**能直接利用索引**大幅减少读取行数。
- **`HAVING`**：发生在分组**之后**，针对**分组后的统计结果**做筛选（例如“总消费金额 ≥ 300 的城市”），必须跟聚合结果或分组列打交道。
- **反面教材**：把 `WHERE o.status = 'PAID'` 写到 `HAVING o.status = 'PAID'` 里——既白白把大量废数据搬进分组内存，还可能触发严格模式报错！

#### 2. `COUNT(*)` vs `COUNT(1)` vs `COUNT(列名)` 的真相

先看**语义差异**（对 `orders` 表 7 行执行）：

| 写法 | 是否统计 `NULL`？ | 预期结果（`orders` 7 行） | 真实语义 |
| :--- | :--- | ---: | :--- |
| `COUNT(*)` | **统计**（只要有这行就算） | `7` | 统计结果集总行数（SQL 标准推荐） |
| `COUNT(1)` | **统计** | `7` | 每行放个常量 `1`（非 NULL），统计行数 |
| `COUNT(coupon_code)` | **忽略 `NULL`** | `3` | 仅统计 `coupon_code IS NOT NULL` 的行数 |
| `COUNT(DISTINCT coupon_code)` | **忽略 `NULL` 且去重** | `2` | 仅统计不重复的非空优惠码种数 |

再讲**性能真相（打破老谣言）**：网上很多十年前的博客还在瞎传“`COUNT(1)` 比 `COUNT(*)` 快，因为 `COUNT(*)` 要把所有列读出来”。
- **错！** SQL92 标准早已明确定义 `COUNT(*)` 统计的是行数，**绝不会展开读取所有列的值**。
- 在 **MySQL InnoDB** 中，优化器对 `COUNT(*)` 和 `COUNT(1)` 做了特殊优化——**根本不取值、不判空**，按行累计计数，两者性能几乎完全一样；反而是 `COUNT(主键)` 需要把主键字段读出并判非空，略多一步开销；而 `COUNT(可空普通列)` 不仅要判空，还可能无法使用最小的二级索引覆盖扫描。*(MyISAM 是 MySQL 早期历史引擎，会单独记一个表总行数但**不支持事务与行锁**；更多现代默认引擎 InnoDB 为什么不像 MyISAM 那样缓存总行数的底层原因，读到 [事务与 MVCC](/03-databases-relational/mysql/05-transactions-and-mvcc) 你会彻底悟透！)*
- **结论**：算总行数，直接写最清晰标准的 **`COUNT(*)`**。

#### 3. 别再关掉 `ONLY_FULL_GROUP_BY`！

新手写 `SELECT city, username, COUNT(*) FROM users GROUP BY city;` 时常遇到报错，网上竟然有教程教人“把 SQL 模式里的 `ONLY_FULL_GROUP_BY` 关掉”。**千万别关！** 上海桶里有 `alice` 和 `carol` 两个人，你只按 `city` 分组却要返回单个 `username`，逻辑上本身就是自相矛盾的——关掉严格模式后，数据库只会随机吐给你一个名字，线上报表数据每次查都不一样！要么把非聚合列也写进 `GROUP BY`，要么用 `MAX()` / `ANY_VALUE()` 明确表达业务意图。

#### 4. `UNION` vs `UNION ALL`：差一个词，性能差十倍

当你想把两张表或两条查询的结果“上下竖着拼接”到一起时：
- **`UNION`**：拼接后会自动做**全字段去重**（底层通常需要建立临时表 + 排序或哈希去重），开销较大。
- **`UNION ALL`**：**原样直接拼接**，不去重、不额外排序，速度快得多、省内存得多。
- **工程铁律**：除非业务明确要求剔除重复行，**默认一律优先写 `UNION ALL`**！（比如前面模拟 `FULL OUTER JOIN` 时，我们已经靠 `WHERE u.id IS NULL` 保证了上下两段绝对互斥，用 `UNION ALL` 既正确又飞快！）

## 3. 生产环境四大高频血案与防坑铁律

### 血案 1：`LEFT JOIN` 把右表条件错写进 `WHERE`，当场退化成 `INNER JOIN`！

这是校招新人甚至不少 社招**线上出 Bug 频率排名第一**的 SQL 血案。

业务需求：“查出**所有注册用户**，以及他们**已支付（`PAID`）** 的订单金额；没有已支付订单的用户也要显示出来，订单信息留空。”

新人顺手写出下面左边这条 SQL——看着简直毫无破绽：

```sql
-- ❌ 错误写法：把右表筛选条件错放进了 WHERE！
SELECT u.id, u.username, o.id AS order_id, o.amount
FROM users u
LEFT JOIN orders o ON u.id = o.user_id
WHERE o.status = 'PAID';

-- ✅ 正确写法：右表的筛选条件必须放进 ON 子句！
SELECT u.id, u.username, o.id AS order_id, o.amount
FROM users u
LEFT JOIN orders o
  ON u.id = o.user_id
 AND o.status = 'PAID';
```

<DiagramSlot
  id="sql-base-05-left-join-where-trap"
  title="LEFT JOIN 条件错放 WHERE vs 正确放进 ON 的逐行命运对比"
  type="左右分叉流转图"
  goal="亲眼看清 dave（待支付）和 eve（无订单）是怎么在 WHERE 阶段被无情杀掉，导致 LEFT JOIN 退化为 INNER JOIN 的"
>

- **整体布局**：左侧展示「错误路径（条件在 `WHERE`）」，右侧展示「正确路径（条件在 `ON`）」，两条路径都从 `users(5行) + orders(7行)` 出发，分两步演化出最终结果表。
- **核心元素与标注**：
  - **左侧错误路径**：
    - 第 1 步 `LEFT JOIN ON u.id = o.user_id`：产出 7 行，其中 `dave` 带着 `106(PENDING)`，`eve` 右侧全为 `NULL`。
    - 第 2 步 `WHERE o.status = 'PAID'`：红叉划掉 `bob-104(CANCELLED)`、划掉 **`dave-106(PENDING)`**、划掉 **`eve-NULL`（因为 `NULL = 'PAID'` 是 `UNKNOWN`！）**。
    - 底部红色结果框：**仅剩 4 行（alice×2, bob×1, carol×1）！`LEFT JOIN` 彻底退化成 `INNER JOIN`！**
  - **右侧正确路径**：
    - 第 1 步 `LEFT JOIN ON u.id = o.user_id AND o.status = 'PAID'`：先按复合条件去右边找“已支付订单”。`dave` 和 `eve` 在右边找不到匹配，但因为是 `LEFT JOIN`，**左表主地位神圣不可侵犯，双双被保留**，右边订单列补 `NULL`！
    - 底部绿色结果框：**完整保留 6 行（alice×2, bob×1, carol×1, dave-NULL, eve-NULL）！**
- **关键流向与高亮**：用红色高亮框标注 `WHERE` 阶段杀死 `dave` 与 `eve` 的瞬间，形成强烈视觉冲击。

</DiagramSlot>

**记住一条一辈子不会犯错的铁律**：
- 对 **`LEFT JOIN` 的右表**做筛选：想保留左表未匹配行 → 条件放 **`ON`**；真想把右边没满足条件的左表行也踢掉 → 条件放 **`WHERE`**（不过此时不如直接改写成 `INNER JOIN`，表意更诚实！）。
- 对 **`LEFT JOIN` 的左表**做筛选（例如“只看上海用户”）：直接放 **`WHERE u.city = '上海'`**（因为放进 `ON` 反而会让非上海用户也作为“未匹配行”保留下来！）。

### 血案 2：`NOT IN` 遇 `NULL` 静默返回空集

前面已完整推导，再强调一次生产后果：业务代码写 `WHERE user_id NOT IN (SELECT user_id FROM blacklist)`，只要某一天测试同学往黑名单表插了一条 `user_id` 为 `NULL` 的异常数据，整个推荐/风控系统会瞬间以为“**没有任何正常用户**”，不报错、不抛异常，静默把结果清空！**铁律：除非你能 100% 用 `NOT NULL` 约束保证子查询列非空，否则一律改写为 `NOT EXISTS`。**

### 血案 3：忘了写 `WHERE` / `ON`——笛卡尔积炸库与误删全表

- **查炸库**：写多表查询漏掉关联条件，或一对多 `LEFT JOIN` 没意识到一个用户匹配 50 笔订单导致结果行数暴涨 50 倍（连带 `SUM(u.balance)` 把用户余额重复累加 50 次——**扇出重复累加 Bug！**）。
- **改/删全表**：上线手工订正数据时手滑漏掉 `WHERE` 执行了 `UPDATE orders SET status = 'CANCELLED';`。防呆三板斧：**① 执行 `UPDATE/DELETE` 前先把语句改成同条件的 `SELECT COUNT(*)` 核对行数；② 包在显式事务 `BEGIN; ...` 里看 `affected rows`，确认无误再 `COMMIT;`；③ 日常运维客户端开启 `SQL_SAFE_UPDATES=1`（安全更新模式：一旦 `UPDATE/DELETE` 的 `WHERE` 没用到索引条件且没加 `LIMIT`，客户端或服务端直接拦截拒执行，防手滑改爆全表）。**

### 血案 4：无脑 `SELECT *` + 滥用 `DISTINCT`

- `SELECT *` 会多拉取不需要的大文本列浪费带宽，还会让 MySQL 失去“**覆盖索引**”优化机会（详见 [B+ 树与索引](/03-databases-relational/mysql/04-bplus-tree-and-index)），线上表加字段时还可能搞崩老代码里的顺序映射。
- 滥用 `DISTINCT` 往往是在掩盖连表条件没写对导致的重复行，既掩盖 Bug 又白白触发排序去重开销。

## 4. 选型权衡（Trade-off）与生产实战视角

### 4.1 重要认知升级：逻辑执行顺序 ≠ 优化器物理执行顺序！

前面我们说数据库“逻辑上”按 `FROM → WHERE → GROUP BY → SELECT → ORDER BY → LIMIT` 执行，那是**为了保证查询语义正确而定下的合同**。

但真到了底层干活时，MySQL/PostgreSQL 的**查询优化器（CBO，Cost-Based Optimizer）** 非常聪明，会在**绝对不改变最终结果**的前提下重排物理执行步骤：
- **谓词下推（Predicate Pushdown）**：虽然逻辑上 `JOIN` 在 `WHERE` 之前，但优化器会提前把 `WHERE u.city = '上海'` 推到扫描 `users` 表的第一步，先滤掉 99% 无关用户，再去 `JOIN` 订单表，避免先拼出巨无霸中间表。
- **索引覆盖与免排序**：如果 `ORDER BY` 刚好命中了 B+ 树索引的顺序，引擎直接按顺序读出前 `LIMIT 2` 行就立刻收工，压根不用把所有行拉出来做内存排序。
- **小表驱动大表**：优化器会根据统计信息评估成本，哪怕你写 `big_table INNER JOIN small_table`，它也可能会反过来先扫小表！

所以，**用“逻辑执行顺序”保住语法与结果绝对正确，用“优化器物理执行计划（`EXPLAIN`）”来排查性能瓶颈**——这两套心智缺一不可（深入物理层请接着读 [MySQL 架构全景](/03-databases-relational/mysql/03-architecture-and-sql-flow) 与 [B+ 树与索引](/03-databases-relational/mysql/04-bplus-tree-and-index)）。

### 4.2 物理外键 vs 应用层逻辑外键怎么选？

| 对比维度 | 数据库物理外键（`FOREIGN KEY`） | 应用层逻辑外键（代码维护关联） |
| :--- | :--- | :--- |
| **数据一致性保障** | 最强，哪怕 DBA 手工连库乱改也被数据库拦住 | 依赖代码严谨、事务边界与定时对账巡检 |
| **高并发写入性能** | 每次插/改/删都要额外查父表并加共享锁，易引发锁等待与死锁 | 无额外跨表锁检查，吞吐更高 |
| **水平分库分表/微服务** | **致命受限**：跨库/跨服务根本建不了物理外键 | 天然兼容分布式微服务与分库分表 |
| **DDL 改表与数据归档** | 删除/归档历史父表记录处处受制 | 灵活可控 |
| **主流选型结论** | 小型内部后台系统、低并发强一致单库可用 | **互联网大厂与微服务生产库几乎 100% 选用逻辑外键** |

### 4.3 MySQL vs PostgreSQL 基础语法差异速记

同样是关系数据库，跨库干活记住这三处常见差异：
- `FULL OUTER JOIN`：PG 原生支持；MySQL 需用 `LEFT JOIN ... UNION ALL ... RIGHT JOIN ... WHERE 左键 IS NULL` 模拟。
- `GROUP BY/HAVING` 引用 `SELECT` 别名：MySQL 宽松允许；PG 严格按 ANSI SQL 标准报错。
- 字符串拼接与 `NULL` 排序：MySQL 用 `CONCAT()`（且遇 `NULL` 变 `NULL`，更推荐 `CONCAT_WS()`），`NULL` 排最前；PG 用标准 `||` 且 `NULL` 默认排最后。

## 5. 常见追问

**第 1 问（校招破冰）：“`SELECT` 语句里的各个关键字，数据库是按什么顺序执行的？`WHERE` 和 `HAVING` 有什么区别？”**
- **自然串联作答**：不要干巴巴背顺口溜，先说本质——“SQL 是按英语阅读习惯写的，但数据库必须先找到数据再过滤、再汇总、最后决定展示哪些列”。逻辑顺序是 `FROM/ON/JOIN → WHERE → GROUP BY → 聚合函数 → HAVING → SELECT → DISTINCT → ORDER BY → LIMIT`。正因为 `WHERE` 执行时还没走到 `SELECT` 也没分组，所以它既不能用 `SELECT` 别名，也不能用聚合函数，但好处是能在最前面过滤行、充分利用索引；`HAVING` 则是分组之后的二次筛选，专门用来卡 `SUM/COUNT` 这种组级指标。

**第 2 问（顺势追问）：“那 `LEFT JOIN` 时，把右表的过滤条件写在 `ON` 里和写在 `WHERE` 里结果一样吗？”**
- **自然串联作答**：不一样，这是生产最容易出事故的坑。用“查所有用户及其已支付订单”举例：`ON` 是连接阶段的匹配规则，没匹配上的左表用户依然会保留、右表补 `NULL`；但如果把 `o.status = 'PAID'` 放进 `WHERE`，会在连接之后再做行过滤——既把状态是 `PENDING` 的行干掉了，也把右边补出来为 `NULL` 的行因为 `NULL = 'PAID'` 算出 `UNKNOWN` 给踢掉了，最终 `LEFT JOIN` 当场退化成 `INNER JOIN`。

**第 3 问（继续加码）：“你刚提到 `NULL = 'PAID'` 是 `UNKNOWN`，那 SQL 里 `NOT IN` 遇到 `NULL` 会出什么事？怎么解决？”**
- **自然串联作答**：SQL 使用三值逻辑（`TRUE` / `FALSE` / `UNKNOWN`），`WHERE` 只放行 `TRUE`。如果 `NOT IN (SELECT ...)` 的子查询结果里哪怕只混进一个 `NULL`，展开后就变成 `id != NULL AND id != 1 AND ...`，其中 `id != NULL` 永远是 `UNKNOWN`，导致整条 `AND` 表达式永远无法为 `TRUE`，最终**静默返回 0 行**。解决方式是优先改写为 `NOT EXISTS` 相关子查询，或者在子查询内部显式加上 `IS NOT NULL` 过滤；判空本身也必须用 `IS NULL / IS NOT NULL` 而不是 `= NULL`。

**第 4 问（社招深挖）：“`COUNT(*)`、`COUNT(1)` 和 `COUNT(字段)` 有什么区别？在 MySQL InnoDB 下哪个最快？”**
- **自然串联作答**：先说语义：`COUNT(*)` 和 `COUNT(1)` 都统计总行数（含 `NULL`），`COUNT(字段)` 会跳过该字段为 `NULL` 的行；`COUNT(DISTINCT 字段)` 跳过 `NULL` 并去重。再破除误区：InnoDB 对 `COUNT(*)` 和 `COUNT(1)` 都做了专门优化，不会真的读取所有列的值，两者性能基本一致，规范推荐直接用 `COUNT(*)`。而 `COUNT(字段)` 要额外取值判空，通常更慢；真正决定速度的是优化器有没有挑到更小的二级覆盖索引去扫描。

**第 5 问（架构实战视角收尾）：“刚刚你背了逻辑执行顺序，那是不是意味着数据库物理执行时一定要等 `JOIN` 全拼完才执行 `WHERE`？高并发下如果两张表都有外键关系，你们为什么不建物理外键？”**
- **自然串联作答**：逻辑顺序只是**语义规范**，真实执行靠的是优化器（CBO）生成的物理计划——它会在不改变结果的前提下做谓词下推（先过滤再 JOIN）、JOIN 顺序重排、甚至借助索引跳过排序。至于外键，我们生产库基本只保留**逻辑外键**，由应用层和事务保证一致性，再配定时对账兜底；因为物理外键在每次写入时都会触发跨表检查与额外的锁开销，不仅拖慢并发吞吐、容易死锁，在分库分表和微服务拆库场景下更是根本无法落地。
