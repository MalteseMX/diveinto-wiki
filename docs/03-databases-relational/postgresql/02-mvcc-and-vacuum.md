---
title: PostgreSQL 的 MVCC 真相：原地追加、表膨胀危机、VACUUM 与 32 位事务 ID 回绕救灾
description: 深入解剖 PostgreSQL 独特的“原地追加新版本”MVCC 机制（xmin/xmax/Snapshot/Hint Bits），揭示它带来表膨胀、VACUUM FULL 锁表惨案与 32 位事务 ID 回绕停机危机的物理根因，并给出完整的 Autovacuum 调优与线上救火手册。
---

# PostgreSQL 的 MVCC 真相：原地追加、表膨胀危机、VACUUM 与 32 位事务 ID 回绕救灾

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [PG 多进程全景与堆表 vs 聚簇表](/03-databases-relational/postgresql/01-why-pg-and-heap-table)
> **核心内容**：
> - 同样的 MVCC（多版本并发控制），为什么 PostgreSQL 不用像 MySQL 那样维护专门的 Undo Log，而是把新旧版本直接并排塞在数据页里？
> - 一条 SQL 到底靠什么规则判断“眼前这行数据我是该看见、还是假装它不存在”？为什么连纯粹的 `SELECT` 在 PG 里都可能往磁盘写数据？
> - **表膨胀（Table Bloat）** 和 **索引膨胀** 是怎么把好好的 10GB 表变成 100GB 的？为什么线上跑 `VACUUM FULL` 堪称“自杀指令”？
> - 那个让无数大厂半夜响报警的 **32 位事务 ID 回绕（Transaction ID Wraparound）** 到底是怎么把整库锁成只读甚至停机的？以及怎么靠 `Autovacuum` 调优彻底根治？

## 0. 多版本并发控制的两条哲学路线

假设一张银行账户表里，张三余额原本是 `100` 元。上午 10:00:00 财务报表事务 A 正在全表求和（它希望看到整个 10:00:00 这一瞬间的静止世界）；就在同一毫秒，事务 B 把张三的余额改成了 `50` 元并提交。

为了做到 **“读不阻塞写、写不阻塞读”**（也就是 **MVCC，多版本并发控制**），数据库必须同时留住“100 元的旧快照”和“50 元的新事实”。怎么存这两个版本？数据库界分裂出了两条截然不同的哲学：

- **MySQL InnoDB 的路线（原地覆写 + 历史归档本）**：直接在原位置把 `100` 涂改覆盖成 `50`，同时把 `100` 这段旧记录剪下来粘到旁边的独立活页本——**Undo Log**——里，并用指针串成版本链。
- **PostgreSQL 的路线（原地追加 + 铅笔划线作废）**：**绝对不去擦改旧记录！** 把 `100` 原封不动留在当前笔记本页面（堆表 8KB 数据页）上，用铅笔标一句“10:00:01 被事务 B 作废了”；同时直接在旁边空白处新写一行 `50`，标一句“10:00:01 由事务 B 创建”。

一句话记住本篇本质心法：**PostgreSQL 用“不擦旧字、只贴标签”换来了回滚零成本（O(1)）与历史读取零额外搬运，但它把所有的“擦黑板债务”都欠给了未来的清理工——`VACUUM`。一旦清理工跟不上写字速度，表膨胀和事务 ID 回绕两座火山就会依次喷发。**

## 1. 钻进物理行头：PG 怎么用 4 个隐藏列演完 MVCC 全剧？

在 PG 里，哪怕你的表只有 1 个 `id` 列，PG 也会默默在每一行数据（Tuple）的头部塞进一套约 **23 字节（对齐后通常 24 字节）** 的隐藏档案袋。

<DiagramSlot
  id="pg-mvcc-01-tuple-header"
  title="PG Tuple 隐藏行头解剖与 INSERT / UPDATE / DELETE 三种操作的状态演进"
  type="内存字段与状态流转图"
  goal="让读者亲眼看到 PG 从不“覆盖删除”，而是靠修改 xmin / xmax / t_ctid 完成所有写操作"
>

- **整体布局**：上方画一个放大的「单行 Tuple 物理结构条」，下方并排画 3 个小格依次演示 `tx 100 INSERT` → `tx 101 UPDATE` → `tx 102 DELETE`。
- **核心元素与标注**：
  - **Tuple 头部字段（24B）**：`t_xmin`（创建该行的事务 ID，4B）、`t_xmax`（删除/更新/加锁该行的事务 ID，4B；`0` 代表没人动过）、`t_cid`（`cmin/cmax`，同一事务内的命令序号，4B）、`t_ctid`（指向自己或更新后的新版本 `(块号, 槽位)`，6B）、`t_infomask`（含 **Hint Bits** 快捷状态位，如 `HEAP_XMIN_COMMITTED`）、`Null Bitmap` + 真实用户列数据。
  - **步骤① `tx=100 INSERT ('Alice', 100)`**：页内写入 `Tuple v1`：`xmin=100, xmax=0, t_ctid=(0,1)`。
  - **步骤② `tx=101 UPDATE balance=50`**：**旧行 `v1` 不删！** 仅改 `v1.xmax=101`、`v1.t_ctid=(0,2)`；同时在旁新增 `v2`：`xmin=101, xmax=0, t_ctid=(0,2)`，值 `('Alice', 50)`。
  - **步骤③ `tx=102 DELETE`**：`v2` 肉身依旧留在页里！仅打标 `v2.xmax=102`。
- **关键流向与高亮**：用绿色标出 `tx 101` 若决定 `ROLLBACK`：「什么数据页都不用回放！只需要把 `pg_xact` 状态位里 `101` 标成 `ABORTED`，`v1` 自动复活、`v2` 自动隐形！」；用红色虚线标出 `v1` 最终变成了“占着茅坑不拉屎的死元组（Dead Tuple）”。

</DiagramSlot>

在 PG 里，`UPDATE` 本质上就是 **`DELETE` 旧行 + `INSERT` 新行** 的合体！你可以在 psql 里亲手把这几个隐藏列查出来验证：

```sql
CREATE TABLE mvcc_lab (id int, balance int);
INSERT INTO mvcc_lab VALUES (1, 100);

SELECT ctid, xmin, xmax, cmin, cmax, * FROM mvcc_lab;
-- 类似输出：ctid=(0,1) | xmin=750 | xmax=0 | cmin=0 | cmax=0 | id=1 | balance=100

BEGIN;
UPDATE mvcc_lab SET balance = 50 WHERE id = 1;
SELECT ctid, xmin, xmax, cmin, cmax, * FROM mvcc_lab;
-- 输出：ctid=(0,2) | xmin=751 | xmax=0 | cmin=0 | cmax=0 | id=1 | balance=50
ROLLBACK;
-- 注意：ROLLBACK 之后哪怕你什么也没还原，立刻再查，balance 瞬间变回 100，ctid 还是 (0,1)！
```

*(小注：虽然上面的 `SELECT` 同时吐出了 `cmin` 和 `cmax` 两列，但在物理 Tuple 24 字节行头里，它们共享 **同一块 4 字节 `t_cid` 槽位**——因为单条普通命令只看插入或删除序号，PostgreSQL 只是按指令视角分别映射显示为 `cmin` / `cmax` 两个别名，并不是多占了一倍空间。)*

### 1.1 PG 原地追加 vs MySQL Undo Log：一张图看透得失

<DiagramSlot
  id="pg-mvcc-02-pg-vs-mysql-mvcc"
  title="两大 MVCC 流派全景对照：PG 原地追加（堆表）vs MySQL Undo Log（聚簇表）"
  type="左右机制对比图"
  goal="帮读者同时记住两种数据库的底层差异，再也不用死背零散八股文"
>

- **整体布局**：左右双栏。左栏「PostgreSQL：原地追加」，右栏「MySQL InnoDB：Undo Log 版本链」。
- **核心元素与标注**：
  - **左栏（PG）**：1 个 8KB 堆页里同时挤着 `v1 (xmin=100, xmax=101)` 和 `v2 (xmin=101, xmax=0)`。标注绿色优点：① **`ROLLBACK` 瞬间 O(1) 完成**（哪怕更新了 1000 万行后回滚，也是秒回！）；② 读老版本不需要顺着 Undo 链层层逆向重组。标注红色代价：① **堆表和索引持续膨胀（Dead Tuples）**；② 必须依赖 `VACUUM` 定期清扫；③ 32 位 `XID` 有回绕危机！
  - **右栏（MySQL InnoDB）**：聚簇表叶子页里永远只有最新的 `v2 (trx_id=101)`，一根 `roll_ptr` 指针伸出去连向独立的 `Undo Log` 区里的 `v1 (trx_id=100)`。标注绿色优点：① 数据页紧凑无死版本堆积；② 非索引列更新不波及二级索引。标注红色代价：① 大事务 **`ROLLBACK` 极慢**（必须逐行把 Undo Log 回放复原，有时卡几十分钟）；② 长事务拖慢历史读取（顺着长长的 Undo 链拼旧行）。
- **关键流向与高亮**：底部用一句话横幅总结：「PG 怕“长期不扫地导致屋子塞满废纸和年龄溢出”，MySQL 怕“超大事务回滚和超长 Undo 链爆炸”。」

</DiagramSlot>

顺便提一句极少有人注意到的“隐藏字段作用”：**`cmin / cmax`（Command ID）是干嘛的？**
假设你在**同一个事务**里先执行 `INSERT INTO t VALUES (1);`（命令序号 0），再执行 `UPDATE t SET ...`（命令序号 1），中间如果打开了一个游标（Cursor）或写了一个触发器，PG 需要精准区分“这一行到底是**当前这条 SQL 之前**写的，还是**当前这条 SQL 自己刚刚**写出来的（防止 `INSERT INTO t SELECT * FROM t` 无限自己复制自己！）”。这就是 `cmin/cmax` 的存在意义。

## 2. 可见性判断：事务怎么知道眼前的 Tuple 该不该看见？

当你的事务开启、开始扫描表时，PG 会从共享内存的 `ProcArray` 里拍一张极轻的“合照”，叫做 **Snapshot（事务快照）**。它只有三个核心要素：

1. **`xmin`**：拍照片这一刻，**还活跃（未提交）的最小事务 ID**（比它小的事务，肯定已经尘埃落定，要么提交要么回滚了！）；
2. **`xmax`**：拍照片这一刻，**下一个即将被分配的新事务 ID**（大于或等于它的事务，全都是“未来才出生”的，肯定看不见！）；
3. **`xip_list`**：区间 `[xmin, xmax)` 之间，**拍照片那一刻还没提交的活跃事务 ID 名单**。

> **一个超重要的隔离级别细节**：在 PG 默认的 **Read Committed（读已提交）** 下，**每执行一条新 SQL 语句都会重拍一张 Snapshot**；而在 **Repeatable Read（可重复读）** 和 **Serializable（可串行化）** 下，**整个事务只在第一条 SQL 时拍一次 Snapshot**。

<DiagramSlot
  id="pg-mvcc-03-visibility-snapshot"
  title="PG 事务快照 (xmin, xmax, xip_list) 在事务 ID 时间轴上的可见性判定"
  type="一维时间轴分段判定图"
  goal="彻底看懂三段区间的可见规则，以及 Hint Bits 如何把每次查 CLOG 的成本降到零"
>

- **整体布局**：画一条从左向右延伸的「事务 ID（XID）演进轴」，用两条竖线切成三段：`[过去段 < xmin]`、`[并发窗口 xmin ≤ x < xmax]`、`[未来段 ≥ xmax]`；轴上方放置当前查询事务的快照标签 `Snapshot(xmin=100, xmax=108, xip=[100, 103, 105])`。
- **核心元素与标注**：
  - **过去段（`< 100`）**：绿色标出「肯定已结束！只需看 `t_infomask` Hint Bits（没写过就查 `pg_xact/CLOG`）是 `COMMITTED` 还是 `ABORTED`」。
  - **并发窗口（`100 ~ 107`）**：细画出几个小圆点——`100, 103, 105` 标红「在 `xip_list` 中 → 快照瞬间仍在运行 → **不可见**（它创建的看不见，它删除的仍可见！）」；`101, 102, 104, 106, 107` 标绿/灰「不在 `xip_list` → 按已提交/已回滚判定」。
  - **未来段（`≥ 108`）**：灰色标出「快照之后才诞生 → **绝对不可见**」。
- **关键流向与高亮**：右下角加一个放大气泡画 **Hint Bits（提示位）**：「第一次查完 `pg_xact` 确认 `tx=95` 已提交后，**顺手把结果缓存写回这条 Tuple 自己的 `t_infomask` 行头**，让这页变成脏页！→ 惊人结论：**PG 里纯粹的 `SELECT` 也可能产生磁盘写！**」。

</DiagramSlot>

看一眼 `Hint Bits` 这个冷知识——**它解释了一个线上超级诡异的现象**：
刚用 `COPY` 批量灌进 1000 万行数据后，业务还没做任何写入，第一次跑全表 `SELECT`，居然监控里冒出了一波猛烈的 **磁盘写 IOPS**！原因就是 `SELECT` 顺手帮每行刚提交的 Tuple 查了 `CLOG`，然后把“它真的已提交”这个结论打在了行头的 `Hint Bits` 缓存上，导致数据页变脏被刷盘了！好在这只是一次性开销（或者批量灌数后顺手跑一把 `VACUUM` 就能一次性打好 Hint Bits + 建好 VM）。

## 3. 代价一：表膨胀（Table Bloat）与 `VACUUM` 家族生死抉择

既然 `UPDATE` 和 `DELETE` 都只是在数据页里留下一堆死元组（Dead Tuples），如果你删掉了 1000 万行里的 900 万行，你执行 `ls -lh` 看磁盘文件大小——**它纹丝不动，1 个字节都不会还给操作系统！**

随着时间推移，一个原本只有 10GB 有效数据的热点订单表，可能会被死元组撑成 **80GB 甚至 200GB**！这就是大名鼎鼎的 **表膨胀（Table Bloat）**，更惨的是二级索引也会跟着膨胀（**Index Bloat**）。后果非常致命：
1. 明明只查 100 万有效行，全表扫描却要扫 80GB 废纸；
2. 内存 `Shared Buffers` 和 OS PageCache 里一大半空间都用来缓存垃圾死元组，缓存命中率暴跌；
3. 磁盘账单翻倍、备份变慢。

### 3.1 `VACUUM`、`VACUUM FULL` 与 `pg_repack` 到底差在哪？

为了收拾残局，PG 提供了 `VACUUM`（吸尘器）。但它有个极度反直觉的特点——**普通 `VACUUM` 几乎不缩小磁盘文件！**

<DiagramSlot
  id="pg-mvcc-04-bloat-and-vacuum"
  title="表膨胀清理三剑客对比：普通 VACUUM vs VACUUM FULL vs pg_repack"
  type="三行泳道文件变化对比图"
  goal="彻底分清谁能回收磁盘、谁会锁死全表、线上紧急瘦身到底该用哪一个"
>

- **整体布局**：横向分三条泳道，每条泳道展示「清理前 8 个 8KB 页（绿=活数据，灰=死元组）」→「动作与锁级别」→「清理后磁盘文件与 OS 空间变化」。
- **核心元素与标注**：
  - **泳道 1：普通 `VACUUM`（推荐日常）** — 锁级仅 `SHARE UPDATE EXCLUSIVE`（**不阻塞正常读写！**）。处理后：死元组被清成白色空闲空洞并登记进 **FSM（Free Space Map）** 供未来新写入**原地复用**，但文件长度还是 8 页！（仅当**最末尾**连续全空时，才偶然截断归还 OS）。同时更新 **VM（Visibility Map）**。
  - **泳道 2：`VACUUM FULL`（线上大忌！）** — 锁级 **`ACCESS EXCLUSIVE`（全表排他锁！读写全卡死！）**。处理后：申请全新磁盘文件，把所有活数据紧凑重写成 3 页，再删掉旧 8 页文件。虽然真还给了 OS 5 页，但重建期间**需要额外一倍磁盘空间 + 业务全程宕机！**
  - **泳道 3：`pg_repack`（在线瘦身神器）** — 仅在**极短暂的开头和结尾切换瞬间**拿表锁，主体搬运期间**完全不阻塞业务读写！** 做法：建影子新表 + 在原表挂触发器把增量写进日志表 → 全量拷活数据 + 重建索引 → 追平增量日志 → 毫秒级交换文件名并删旧文件。
- **关键流向与高亮**：给泳道 2 的锁标红骷髅头警示「生产百 GB 大表严禁直接跑 `VACUUM FULL`！」；给泳道 3 标绿「生产瘦身首选（需预留约 1 倍空余磁盘）」。

</DiagramSlot>

顺手记清两个伴生小文件（就跟表的本体文件躺在同一个目录里，后缀分别是 `_fsm` 和 `_vm`）：
- **FSM（Free Space Map，空闲空间映射）**：记着每个 8KB 数据页还剩多少字节空位，新 `INSERT` 一眼就能挑个有空洞的旧页塞进去——**这就是为什么健康运转的 `VACUUM` 能让表膨胀稳定在 10%~25% 左右，不会无限长大！**
- **VM（Visibility Map，可见性映射）**：用 2 个 bit 记下每个页的两个超能力状态：① **`all-visible`（全员可见）**，直接解锁 `Index-Only Scan` 免回堆表；② **`all-frozen`（全员已冻结）**，下次防事务回绕时直接跳过这页，极大减轻 I/O！

> **一个极易被坑的 `VACUUM` 盲区**：如果某个表 `n_dead_tup` 很高、你手动跑完 `VACUUM` 却发现死元组纹丝不动（`VERBOSE` 里打印 `dead row versions cannot be removed yet`），**99% 是有人在外面拉住了全局“最老可见水平线（`xmin` horizon）”！** 后面第 5 节我们会列全 4 大幕后黑手。

## 4. 代价二：吓哭无数资深 DBA 的「32 位事务 ID 回绕灾难」

如果说表膨胀只是“慢慢变胖变慢”，那么 **Transaction ID Wraparound（事务 ID 回绕）** 就是能把你整座生产数据库**当场打成只读、逼着停机几小时救火**的核弹级事故！

### 4.1 为什么 42 亿个事务 ID 会“不够用”？

为了省空间，PG 的每行 Tuple 头部只给 `t_xmin` 和 `t_xmax` 分配了 **32 位无符号整数（`uint32`）**。

算一下上限：`2^32 ≈ 42.9 亿` 个事务 ID！
听起来好像很大？其实在一条每秒 5,000 TPS（哪怕很多是只读事务？注意：**纯粹无修改的 `SELECT` 在 PG 里不消耗真实 XID！只有产生写操作才会真正分配 XID！**）的高并发库里，一天就能烧掉 **4.3 亿个 XID**，**10 天就能绕满一整圈！**

更要命的是，**PG 比较两个事务谁“更老”谁“更新”，用的不是普通大小比较，而是模 `2^32` 的圆环比较法！**

<DiagramSlot
  id="pg-mvcc-05-xid-wraparound"
  title="32 位事务 ID 回绕时钟圆盘：为什么旧数据会“瞬间穿越到未来并神秘消失”？"
  type="时钟圆盘环形图"
  goal="一秒看懂 21.4 亿半圆法则、Frozen 冻结的意义，以及 PG 为什么宁可停写也不允许跨过红线"
>

- **整体布局**：画一个巨大的圆形时钟表盘，代表 `0 ~ 2^32 - 1`（约 `42.9 亿`）循环空间。12 点方向标出当前事务 ID `Current XID`，从 `Current XID` 穿过圆心切一条直径，把圆盘严格分成左、右两个半圆。
- **核心元素与标注**：
  - **右半圆（当前 XID 往前 `2^31 ≈ 21.4 亿`）**：标灰色「未来（Future）——这些 ID 对当前事务来说都是**未发生、不可见**」。
  - **左半圆（当前 XID 往后 `2^31 ≈ 21.4 亿`）**：标绿色「过去（Past）——这些 ID 都已发生、正常可见」。
  - **危险案例小图标**：在 6 点钟刚刚偏左处贴一张纸条「3 年前建的 `users` 配置行，`xmin = Old_XID`」。画一段顺时针箭头表示 `Current XID` 不断前进——一旦两者差距突破 **21.4 亿**，`Old_XID` 瞬间从**左半圆（过去）滑进了右半圆（未来）！** 在所有查询眼里，这行 3 年前的数据 **“还没出生”，整张表的数据瞬间蒸发！**
  - **表盘外的两道安全阀门（顺时针标示）**：
    - ① **`2 亿` 处（`autovacuum_freeze_max_age = 200,000,000`）**：黄灯！**强行唤醒**防回绕 `autovacuum (to prevent wraparound)` 给老行盖“永久已冻结”印章；
    - ② **距回绕仅剩约 `300 万` 处（`xidStopLimit`）**：红灯核爆！PG 直接拒绝一切新写事务：`ERROR: database is not accepting commands to avoid wraparound data loss`，强制停机进单用户模式救火！
- **关键流向与高亮**：表盘中心放置一枚金色徽章 **`FROZEN`（永远处于过去）**：「只要 `VACUUM FREEZE` 盖章冻结了这行，`Current XID` 哪怕转 100 圈，它也永远可见，绝不回绕！」。

</DiagramSlot>

*(注：早期 PG 直接把 `t_xmin` 抹写成魔数 `FrozenTransactionId = 2`，后来 PG 9.4+ 改进为在 `t_infomask` 上同时置位 `HEAP_XMIN_COMMITTED | HEAP_XMIN_INVALID` 组成 `HEAP_XMIN_FROZEN` 组合标志位——既实现了“永久在过去”，又保留了当年到底哪个 `xmin` 写的这行记录，方便事故取证！)*

### 4.2 真实事故长什么样？（Sentry / Mailchimp 级别经典大坑）

回绕灾难几乎从来不是一瞬间发生的，它往往遵循这条致命的剧本：
1. 某张很少改动的历史归档大表（比如 15 亿行），`autovacuum_freeze_max_age` 达到 2 亿阈值，PG 触发了 `autovacuum: VACUUM public.big_log (to prevent wraparound)`；
2. 运维觉得平时 IO 高，或者 **默认 `autovacuum_vacuum_cost_limit = 200` 限流太狠**，导致它爬得像蜗牛一样慢，**甚至连续跑了好几天都扫不完**；或者更糟：有人手动 `CANCEL` 了这个看起来“一直占着 IO 的进程”，或者某条长事务/废弃复制槽卡住了 `xmin` 导致根本冻不住！
3. 眼看日志里开始狂刷 `WARNING: database "prod" must be vacuumed within 15000000 transactions`；
4. 终于有一天半夜，`xidStopLimit` 撞线，**全站所有 `INSERT / UPDATE / DELETE` 瞬间报错停摆**！甚至因为默认多进程没法再开写事务，被迫停库切到 `postgres --single` 单用户模式硬扫几个小时 `VACUUM FREEZE`，业务直接损失几小时 SLA！

> **顺手点出 进阶实战加分暗雷：MultiXact ID（`mxid`）也会回绕！**
> 当多个事务同时对同一行加共享锁（例如并发插子表触发外键 `FOR KEY SHARE` 锁）时，一个 4 字节的 `t_xmax` 放不下多个事务 ID，PG 会创建一个 **MultiXact ID（多事务组号）** 放进去——它也是 32 位整数，同样面临回绕风险（`autovacuum_multixact_freeze_max_age`）！高并发外键场景一定要一并监控 `mxid_age(datminmxid)`！

## 5. Autovacuum 调优实战与“四大拦路虎”排障

PG 自带的自动吸尘器 **Autovacuum** 是绝对的大功臣，但**它的默认参数是为十几年前小内存、几十万行小表设计的！** 上生产不调它，大表必然爆雷。

<DiagramSlot
  id="pg-mvcc-06-autovacuum-tuning"
  title="Autovacuum 默认触发公式的“大表盲区”与 Cost-based 限流节拍器"
  type="公式对比与限流可视化图"
  goal="让读者一眼算出 1 亿行表默认要积攒多少死行才扫地，以及为什么“关掉或限太死 autovacuum”必酿大祸"
>

- **整体布局**：上下两层。上层画「触发门槛对比条形图」，下层画「Cost-based I/O 限流节拍器示意图」。
- **核心元素与标注**：
  - **上层触发公式**：`触发死元组数 = vacuum_threshold (50) + scale_factor (0.2) × 表总行数`。
    - 1 万行小表：需攒 `2,050` 条死行（很积极）；
    - **1 亿行大表**：需攒 **`20,000,050` 条（两千万条！）** 死行才触发！（红字报警：等到那时候，表早就膨胀几十 GB，触发时 I/O 瞬间拉满！）；
    - **调优后（单表设 `scale_factor = 0.01` 甚至 `0.002`）**：仅需 `20 万 ~ 100 万` 条就勤快小步扫地！
    - 旁注 PG 13+ 新增参数：**`autovacuum_vacuum_insert_scale_factor`**（专门拯救只 `INSERT` 不 `UPDATE/DELETE` 的纯追加日志表！以前这类表永远不触发普通 vacuum，导致 Visibility Map 全灰、`Index-Only Scan` 废掉且最后突然触发一次剧烈的防回绕风暴）。
  - **下层限流节拍器**：画一个工作中的 `autovacuum worker` 攒积木（Hit 缓存命中 = 1 分、Miss 读磁盘 = 2 分、Dirty 弄脏页 = 20 分），积分攒到 **`cost_limit`（默认仅 `200`！）** 就强制睡觉 **`cost_delay`（PG 12+ 默认 `2ms`）**。注：多 worker 会**平分**总预算 `cost_limit`！
- **关键流向与高亮**：右下角绿色建议：「SSD/NVMe 现代机器把 `autovacuum_vacuum_cost_limit` 从 `200` 提至 `1000~4000`，让吸尘器跑得比脏速度更快！」。

</DiagramSlot>

### 5.1 必须记住的 Autovacuum 调优清单（表级 + 实例级）

```sql
-- 1. 实例级（postgresql.conf，针对现代 NVMe SSD 机器示例）
-- autovacuum_max_workers = 6                -- 默认 3，大库多活跃表适当提到 5~8
-- autovacuum_naptime = 15s                  -- 默认 1min，更勤快地巡检
-- autovacuum_vacuum_cost_limit = 2000       -- 默认 200（对 SSD 简直太保守！），防止永远追不上写入
-- autovacuum_vacuum_cost_delay = 2ms        -- 默认 2ms（PG 12 前是 20ms，老版本必须改！）
-- autovacuum_work_mem = 1GB                 -- 给每个 worker 足够内存装 dead tuple 数组，免得反复扫索引！
-- log_autovacuum_min_duration = 5000        -- 记录超过 5 秒的 autovacuum，事后复盘神器

-- 2. 针对亿级高频更新大表，单独调低比例门槛（最立竿见影！）
ALTER TABLE orders SET (
    autovacuum_vacuum_scale_factor = 0.005,        -- 0.5% 死行就启动，别等 20%！
    autovacuum_analyze_scale_factor = 0.005,
    autovacuum_vacuum_insert_scale_factor = 0.01,  -- 追加写入也能及时刷 VM 和 Freeze
    autovacuum_vacuum_cost_limit = 3000            -- 给 VIP 焦点表开绿灯加速扫地
);
```

> **绝对铁律**：**永远不要在生产环境关闭 `autovacuum = off`！**（就算你真的关了，PG 在接近事务 ID 回绕时依然会强制把防回绕 vacuum 拉起来，到时候欠下的十亿级技术债一起炸更惨。）
> **同时留意一个隐藏炸弹：`maintenance_work_mem` 太小！** 在 PG 17 之前（PG 17 才用全新的 Radix Tree `TidStore` 重构了存储），存放待删除死元组 `ctid` 列表的数组被硬上限卡在 **1GB**！如果内存不够装完一张大表所有死行，PG 就得**把同一张表的几十个 GB 索引反反复复扫 5 遍甚至 10 遍**，效率惨不忍睹。

### 5.2 堵死 VACUUM 的四大“拦路虎”（线上必查 SOP）

当你发现 `VACUUM` 跑完了死元组却一点没少，或者 `age(datfrozenxid)` 一路飙高报警，立刻挨个排查这四个全球最经典的幕后黑手：

1. **长事务 & `idle in transaction` 连接**：某个脚本开了 `BEGIN;` 查完一条数据就去调外部 HTTP 接口或干脆睡死了没提交。只要它不关，整个库里**比它快照更新的死元组，一个都不敢删！**（根治：配 `idle_in_transaction_session_timeout = '30s'` 或 `'1min'`）。
2. **废弃的逻辑/物理复制槽（Replication Slot）**：曾经接过 Debezium CDC 或测试过备库，后来下游服务下线了但没删 Slot！它不仅会把 `xmin` 死死拽在半年前（让死元组清不掉），还会把 **`pg_wal/` 目录积攒到 100% 爆盘引发全库宕机！**（根治：巡检 `pg_replication_slots`，并配置 `max_slot_wal_keep_size` 兜底！）
3. **挂死的两阶段提交预处理事务（`PREPARE TRANSACTION`）**：某些 XA 分布式事务协调器崩溃后留下了孤儿记录，永远卡住全局最老 XID！（排查 `SELECT * FROM pg_prepared_xacts;`）。
4. **备库开了 `hot_standby_feedback = on` 跑超长报表**：备库上的慢查询通过这个参数把自己的 `xmin` 反向传回主库，结果一条备库的 4 小时统计 SQL，直接把主库表撑爆了！

### 5.3 收藏级巡检监控 SQL 工具箱

```sql
-- A. 监控事务 ID 回绕距离（报警建议：> 5 亿 warn，> 10 亿 critical！）
SELECT datname,
       age(datfrozenxid) AS xid_age,
       ROUND(100.0 * age(datfrozenxid) / 2000000000, 2) AS pct_to_wraparound,
       mxid_age(datminmxid) AS mxid_age
FROM pg_database
ORDER BY xid_age DESC;

-- B. 抓出全库最老正在拉住 xmin 的前 5 大活跃事务
SELECT pid, usename, state, now() - xact_start AS xact_dur,
       backend_xid, backend_xmin, LEFT(query, 80) AS query
FROM pg_stat_activity
WHERE backend_xmin IS NOT NULL OR backend_xid IS NOT NULL
ORDER BY age(COALESCE(backend_xmin, backend_xid)) DESC
LIMIT 5;

-- C. 抓出废弃的复制槽（看 active 是否为 f，及 retained 字节数）
SELECT slot_name, slot_type, active, xmin, catalog_xmin,
       pg_size_pretty(pg_wal_lsn_diff(pg_current_wal_lsn(), restart_lsn)) AS wal_retained
FROM pg_replication_slots;

-- D. 找死元组最多、autovacuum 落后最狠的 Top 10 表
SELECT relname, n_live_tup, n_dead_tup,
       ROUND(100.0 * n_dead_tup / NULLIF(n_live_tup + n_dead_tup, 0), 2) AS dead_pct,
       last_autovacuum, last_autoanalyze
FROM pg_stat_user_tables
ORDER BY n_dead_tup DESC
LIMIT 10;
```

*(补充：如果想看最精确的真实磁盘表膨胀比例，线上可装官方扩展 `pgstattuple`，调用 `pgstattuple_approx('表名')` 低开销估算 `dead_tuple_percent` 和 `free_percent`。)*

## 6. 常见追问

- **第 1 问（Lv1 校招）**：PostgreSQL 是怎么实现 MVCC 的？和 MySQL InnoDB 最大的不同是什么？
  - **回答思路**：直接摆出两大流派。InnoDB 原地覆写新值、旧值丢进独立 Undo Log 串成版本链；PG 则是“原地追加”，旧 Tuple 留在原堆表页上，用行头 `xmin`、`xmax`、`cmin/cmax`、`t_ctid` 打标记录生死。结合 Snapshot `(xmin, xmax, xip_list)` 判断谁可见。代价差异：PG `ROLLBACK` 是 O(1) 瞬间完成且读老版本不用逆向回放 Undo，但留下了死元组和 32 位 XID 回绕两笔债，必须靠 `VACUUM` 偿还。
- **第 2 问（Lv2 进阶细节）**：在 PG 里，一条纯粹的 `SELECT` 查询有可能产生磁盘写入吗？为什么？
  - **回答思路**：**会！** 有个超级经典的底层机制叫 **Hint Bits**。判断旧行 `xmin` 到底提交没提交，第一次必须查 `pg_xact`（CLOG），为了避免以后每次查询都查一遍，PG 会顺手把“已提交/已回滚”的结果缓存写回 Tuple 行头的 `t_infomask` 字段里，导致这个 8KB 内存页变脏并最终刷盘。另外顺便提一嘴，纯 `SELECT` 还可能顺路触发页内轻量级 HOT Pruning！
- **第 3 问（Lv2 生产排障）**：线上发现一张表原本 100GB，删了 80% 数据后跑了 `VACUUM`，为什么 `df -h` 磁盘空间一丁点没降？能直接跑 `VACUUM FULL` 吗？
  - **回答思路**：普通 `VACUUM` 只拿 `SHARE UPDATE EXCLUSIVE` 锁，不阻塞读写，它把死元组空间登记进 **FSM** 留给后续写入复用，只有文件**最末尾**连续全空才会截断还给 OS。**生产百 GB 大表绝对不能直接跑 `VACUUM FULL`！** 因为它需要 `ACCESS EXCLUSIVE` 全表排他锁直接导致业务停摆，还得额外腾出一份磁盘空间。正确解法是确认不再有暴涨源后用 **`pg_repack`** 在线建影子表+触发器追增量+毫秒级切换；如果是按时间归档的数据，从一开始就应该改用 **RANGE 分区表**，到期直接 `DROP TABLE` 瞬间归还操作系统！
- **第 4 问（Lv3 架构实战杀手题）**：详细讲讲 PG 的事务 ID 回绕（Wraparound）是怎么回事？为什么 42 亿会不够用，你们监控和调优怎么做？
  - **回答思路**：`t_xmin/t_xmax` 只有 32 位，PG 用模 `2^32` 半圆时钟法比较新旧——前方 21.4 亿是“未来”，后方 21.4 亿是“过去”。只要老行超过 21.4 亿个写事务没被 `FREEZE`，就会被新事务当成“未来未出生的数据”凭空消失。PG 靠 `autovacuum_freeze_max_age`（默认 2 亿）强制启动防回绕 vacuum 盖冻结章（保留原 xmin 的 `HEAP_XMIN_FROZEN`），临近剩几百万时直接拒绝写入锁死停机。工程上：① 持续监控 `age(datfrozenxid)`、`mxid_age(datminmxid)`（防外键 MultiXact 回绕！）；② 调大 SSD 下的 `cost_limit` 与表级 `scale_factor`；③ 彻底堵死长事务、`idle in transaction`、孤儿复制槽与 `hot_standby_feedback` 拖住 `xmin`。
- **第 5 问（Lv3 极端救火）**：假设某天半夜真触发了回绕报错、`database is not accepting commands` 停写了，你的应急恢复 SOP 是什么？
  - **回答思路**：冷静走四步：① 先看是不是某个大表/系统表（甚至 `template1`、`postgres`！）年龄卡顶，停掉应用写入并杀掉残留长事务/废弃复制槽（释放 `xmin` 阻塞）；② 如果普通连接已经彻底拒写，优雅停实例，切到 **`postgres --single -D $PGDATA <dbname>` 单用户模式**（确保提前备份好快照/盘留余量）；③ 先挑年龄最老的那几张表执行 `VACUUM (FREEZE, VERBOSE) ...`（关掉索引清理若紧急且仅为了紧急降龄，PG 12+ 可配 `INDEX_CLEANUP OFF` 快速把年龄压下来！——*注：事后必须再正常 `VACUUM` 清理索引*）；④ 降回安全水位后立刻重启拉起服务、查账恢复业务，并做全面复盘调优 `autovacuum`。

---

> **下一站预告**：把 PG 的“多进程 + 堆表 + MVCC/VACUUM”地基全部夯实后，下一篇我们终于可以痛快把玩 PostgreSQL 最迷人的瑞士军刀工具箱了——**6 大索引家族（尤其是 GIN / GiST / 扛百亿日志的 BRIN / 部分索引）、`JSONB`、防止医生写偏斜的 `SSI` 隔离、复制高可用与高并发调优实战**：[PG 瑞士军刀索引、JSONB、SSI 隔离与高并发生产调优全景](/03-databases-relational/postgresql/03-indexes-jsonb-and-tuning)！
