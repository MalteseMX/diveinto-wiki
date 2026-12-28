---
title: 文件系统、磁盘 I/O 与 io_uring：为什么数据库敢说数据已经落盘？
description: 从 inode 与 ext4 块布局、Buffered I/O 与 Direct I/O，一路讲透 fsync、Write Amplification 与 Linux 新一代异步 I/O 引擎 io_uring。
---

# 文件系统、磁盘 I/O 与 io_uring：为什么数据库敢说数据已经落盘？

> **阅读梯度**：`Lv1~Lv2 进阶实战` → `Lv3 架构实战` ｜ **前置建议**：建议先读 [Linux 基础与常用命令](/01-cs-fundamentals/04-linux-essentials-and-commands)、[虚拟内存、PageCache 与零拷贝](/01-cs-fundamentals/07-virtual-memory-zero-copy) 与 [从阻塞 BIO 到 epoll](/01-cs-fundamentals/08-io-models-and-epoll)
> **核心内容**：
> 1. 文件名根本不是文件的本体——`inode`、目录项（`dentry`）与磁盘数据块是怎么协作找到你那 1KB 数据的；
> 2. 为什么调了 `write()` 返回成功，拔掉电源数据还是丢了？`PageCache`、`fsync`、`fdatasync` 与 `O_DIRECT` 各自在干什么；
> 3. 为什么 SSD 怕随机小写入与写放大（Write Amplification），数据库（MySQL/RocksDB/Kafka）又是如何针对磁盘物理特性做设计的；
> 4. 为什么 Linux 的 `epoll` 对本地磁盘文件基本没用，而 `io_uring` 靠一对无锁环形队列彻底改写了高并发存储 I/O 的天花板。

## 0. 没有它之前会发生什么？

想象一个最真实的线上事故：某天机房突然断电，重启后老板冲过来问：“昨天下午支付成功那 200 笔订单，你的程序明明打了日志 `write order success`，怎么数据库里查不到了？”

新手最常踩的误区，就是以为 `write(fd, buf, len)` 返回成功，数据就已经安全躺进硬盘了。实际上，从你的代码发出一次写入，到真正变成 SSD 闪存颗粒里的电荷（或机械盘磁道上的磁性翻转），中间至少隔着**四道关卡**：用户态缓冲区 → 内核 `PageCache` → 文件系统日志与块分配（如 ext4 Journal） → 磁盘控制器自己的 DRAM 写缓存。

只要其中任何一层还没刷下去就断电，数据就会人间蒸发。反过来，如果你为了绝对安全，每一条 100 字节的写入都强制 `fsync()`，磁盘 IOPS 瞬间被打爆，吞吐量可能从 50 万/秒暴跌到 3000/秒。**文件系统与磁盘 I/O 的全部核心艺术，就是在“不丢数据”和“榨干硬盘带宽”之间走钢丝。**

## 1. 第一步直觉方案与它的致命缺陷：磁盘是怎么存文件的？

假如你拿到一块全新的 1TB 裸盘，把它想成一条长长的字节数组（按 `4KB` 切成约 2.6 亿个块 Block）。最笨的方案是按顺序把文件一个挨着一个塞进去：文件 A 占块 `0~9`，文件 B 占块 `10~15`。

这个直觉方案立刻会在两个地方崩盘：
1. **文件长大怎么办？** 你往文件 A 里追加 1 个字节，它后面已经紧挨着文件 B 了，难道把后面 900GB 的文件全部往后挪？
2. **文件删除留下碎片怎么办？** 文件 B 删掉后留下 6 个空块，新来的文件 C 需要 7 个块，明明有空位却塞不下。

为了解决“不连续也能拼成一个文件”，现代文件系统（如 Linux 默认的 `ext4`、`XFS`）把 **“文件名”** 和 **“文件元信息与数据位置”** 彻底拆开，重新发明了 **`inode`（Index Node，索引节点）**：

- **目录项（dentry）**：只是一张极小的映射表——`文件名 -> inode 编号`（比如 `order.log -> #1048576`）。这就是为什么重命名文件（`mv`）在同一分区内几乎是瞬时完成的，因为只改了映射表，没搬数据！
- **`inode`**：存放文件的真正身份证信息——权限、属主、大小、时间戳、硬链接计数，以及**数据块指针**（在 ext4 中叫 Extent 树：用 `[逻辑偏移, 物理起始块, 连续块数]` 表达连续区间，比老式三级间接块高效得多）。
- **硬链接 vs 软链接**：硬链接是两个文件名指向**同一个 inode 编号**（删一个只是 `link_count - 1`，归零且无进程打开时才真释放空间）；软链接是一个独立的小文件，内容里写着目标路径字符串（删了源文件它就成悬空指针）。

<DiagramSlot
  id="cs-fs-01-inode-ext4-layout"
  title="Linux 文件系统三层结构：目录项 → inode → Extent 数据块"
  type="内存与磁盘布局图"
  goal="一眼看懂文件名、硬链接/软链接与磁盘 4KB 数据块之间的解耦关系"
>
- **整体布局**：从左到右三列结构，分别是目录项（dentry）、inode 表、磁盘 4KB 数据块区。
- **核心元素与标注**：展示 `order.log` 和硬链接 `order_bak.log` 指向同一个 `inode #1048576`（标注 `link_count=2`）；软链接 `latest.log` 指向独立 `inode #1048999`，其数据块只存放字符串 `"/var/log/order.log"`；`inode #1048576` 内含元数据与 Extent 范围 `[0..3] -> Block 500..503`、`[4..5] -> Block 812..813`。
- **关键流向与高亮**：用绿色高亮 Extent 连续映射的高效寻址，用琥珀色虚线标出软链接多一次路径解析的开销。
</DiagramSlot>

## 2. 现代核心原理深度解剖

### 2.1 Buffered I/O vs Direct I/O：内核好心，有时却是累赘

默认情况下，你调用 `read()` / `write()` 走的是 **Buffered I/O（缓冲 I/O）**：

- **读路径**：先看内核 `PageCache`（以 4KB 页为单位缓存热点文件）里有没有。命中直接拷贝给用户态（微秒级）；未命中则触发**缺页（Page Fault：要读的数据还不在内存里，CPU 暂停并触发内核从磁盘加载）**/磁盘读，顺带做**预读（Read-Ahead）**，把相邻数据也拉进缓存。
- **写路径**：先把数据拷贝进 `PageCache`，将对应的页标为 **Dirty Page（脏页）**，然后 `write()` **立刻返回成功**！真正的落盘由内核后台 `flush` 线程按策略异步刷出，Linux 常见默认值如下：
  - `vm.dirty_background_ratio = 10`（脏页占可用内存 10% 时，后台线程悄悄开始异步刷盘，业务不阻塞）；
  - `vm.dirty_ratio = 20`（脏页涨到 20% 时，**强行阻塞业务写线程**同步刷盘，引发线上毛刺！）；
  - `vm.dirty_expire_centisecs = 3000`（脏页驻留满 30 秒必被后台刷出）。
  - 数据库/高吞吐日志节点常调低比例或改用字节上限（如 `vm.dirty_background_bytes = 64MB`、`vm.dirty_bytes = 256MB`），把一次大抖动拆成小步持续平稳刷盘。

这对普通日志、配置文件、静态资源是神级优化；但对 **MySQL InnoDB、PostgreSQL、RocksDB** 这类数据库，却会引发两个致命问题：
1. **双重缓存（Double Buffering）**：数据库自己已经有 `Buffer Pool`（动辄占 70% 内存），内核又在 `PageCache` 里存一份一模一样的数据页，白白浪费内存。
2. **脏页抖动（Flush Stall）**：内核不知情地积攒了几个 GB 脏页，突然达到 `vm.dirty_ratio` 阈值，强制把所有业务写线程挂起同步刷盘，导致线上 P99 延迟飙升到数秒。

因此数据库通常打开文件时指定 **`O_DIRECT`（Direct I/O，直接 I/O）**：绕过内核 `PageCache`，由 **`DMA`（Direct Memory Access，直接内存访问控制器——磁盘硬件自己把数据搬进用户内存，不用 CPU 当苦力逐字节拷贝）** 直接在用户态内存缓冲区和磁盘之间搬运数据（代价是缓冲区地址、长度和文件偏移必须按块大小 512B/4KB 对齐；**同时切记：`O_DIRECT` 只是绕过了系统 PageCache，依然绕不开硬盘硬件自带的 DRAM 写缓存，不加 `fsync`/`O_DSYNC` 断电照样可能丢数据**）。而 **`Kafka` 反其道而行之**：它不用自己的大堆内存做缓存，反而把绝大部分内存留给操作系统的 `PageCache`，再配合 `sendfile` 零拷贝，直接把文件页送进网卡。

<DiagramSlot
  id="cs-fs-02-buffered-vs-direct-io"
  title="Buffered I/O 与 Direct I/O 数据路径及适用场景对比"
  type="左右对比图"
  goal="彻底分清用户态缓冲区、内核 PageCache、DMA 与数据库 Buffer Pool 的分工"
>
- **整体布局**：上下两行或左右两栏对比“默认 Buffered I/O（Kafka/静态文件）”与“O_DIRECT（MySQL/RocksDB）”。
- **核心元素与标注**：每侧分为用户态内存、Linux 内核态（PageCache + 文件系统）、NVMe/SSD 磁盘控制器三层。左侧标出 CPU 拷贝进 PageCache → 标记脏页立即返回 → 后台 flush / `fsync()` 落盘；右侧标出跳过 PageCache、由数据库自管 `Buffer Pool`、要求 4KB 内存对齐并由 DMA 直连磁盘。
- **关键流向与高亮**：高亮左侧“双重缓存/脏页抖动风险”与右侧“精确控制刷盘时机与内存配额”。
</DiagramSlot>

### 2.2 断电不丢数据的真相：`fsync`、`fdatasync` 与文件系统日志

当你调用 `fsync(fd)` 时，内核会同时刷下两类东西：
1. 该文件的所有脏数据页（data）；
2. 该文件的元数据（metadata：文件大小、修改时间、Extent 映射等），并且触发硬盘的 cache flush 命令（`FUA`/Flush Cache）。

而 **`fdatasync(fd)`** 更聪明：如果这次写入没有改变文件大小（比如数据库预分配好固定大小的 **`WAL`（Write-Ahead Logging，预写日志：先顺序记一笔改账再动主数据表，防断电丢更新）** 文件，只覆盖写入预留空间），它就**跳过刷写时间戳等非必要元数据**，减少一次随机磁盘 I/O。这就是为什么 Redis AOF、MySQL Redo Log、PostgreSQL WAL 和 Kafka 都极力偏爱**顺序追加 + 预分配文件 + `fdatasync`**。

| 写入策略 | 断电丢失窗口 | 典型吞吐量级 | 常见应用 |
| :--- | :--- | :--- | :--- |
| 仅 `write()`（依赖内核刷盘） | 最多 30 秒左右 | 极高（纯内存拷贝） | 普通非关键日志 |
| `write()` + 每秒 `fdatasync()` | 最多 ~1 秒 | 高 | Redis `appendfsync everysec` |
| 每次提交 `fdatasync()` + 组提交 | 0（单笔确认不丢） | 中高（靠批处理） | MySQL `innodb_flush_log_at_trx_commit=1` |
| `O_DIRECT` + `O_DSYNC` | 0（绕过 PageCache） | 取决于 SSD 延迟 | 高安全要求 WAL / 存储引擎 |

> **关键区分：`O_DSYNC` vs `O_SYNC` 与 `ext4` vs `XFS`**
> - **`O_SYNC`**：每次 `write` 都强刷数据 **+** 全部元数据（含访问/修改时间戳），每次多 1 次随机元数据 I/O；**`O_DSYNC`** 只强刷数据及“读回数据所必需的元数据”（如文件大小变更），性能明显更好。
> - **`ext4` vs `XFS`**：`ext4` 是通用默认稳妥选择，单文件上限 16TB；**`XFS`** 在大文件并发追加写、高核数扩展性和快速删除超大文件上更强，生产上大吞吐 **MySQL / ClickHouse / Kafka / Prometheus** 数据盘普遍优先选 `XFS`（注意 `XFS` 不支持在线缩小分区）。
> - **术语补注**：`ext4 Journal` 是文件系统给元数据变更记的小账本（防断电文件目录损坏）；`FUA`（Force Unit Access）指令强迫硬盘跳过自身 DRAM 写缓存直落闪存颗粒；`seccomp` 是 Linux 容器限制进程能调用哪些系统调用的安全白名单。

### 2.3 为什么 SSD 怕随机小写入？写放大（Write Amplification）

机械硬盘（HDD）怕随机 I/O 是因为磁头要寻道；固态硬盘（SSD）没有机械臂，按理说随机读写都快，但它有个物理怪癖：**可以按页（Page，如 4KB/16KB）读和写，却只能按块（Block，如 2MB/4MB）擦除，而且写入前必须先擦除！**

当你修改 SSD 上一个 4KB 页时，SSD 内部的 **FTL（闪存转换层）** 只能把新数据写到另一个空白页，把旧页标为失效。等空白块快用完了，SSD 后台做 **GC（垃圾回收）**：把一个快满的块里还有效的数据读出来搬到别处，再把整个块擦除。这就导致 **“应用层只写了 1GB，闪存颗粒实际被写入了 3GB~10GB”**——这就是**写放大（Write Amplification）**。

如果业务频繁做随机 4KB 原地修改，SSD 寿命骤降且延迟毛刺暴增。所以现代存储引擎（RocksDB、ClickHouse、Kafka）几乎都在往**顺序追加写（Append-Only / `LSM-Tree`——先把随机增删改攒在内存和顺序日志里，凑够一批再排序归并整块写盘的数据结构）**靠拢，把随机修改变成连续的大块顺序写。

### 2.4 为什么 `epoll` 救不了磁盘 I/O，而 `io_uring` 可以？

很多面试者会问：“Linux 早就有 `epoll` 了，怎么磁盘 I/O 还要搞 `io_uring`？”

答案非常直白：**`epoll` 只监听“内核缓冲区有没有数据可搬”，对普通本地磁盘文件，内核认为它永远“就绪”（永远立即返回可读/可写），一旦数据不在 `PageCache` 里，`read()` 还是会把整个线程死死卡在 `D` 状态（不可中断睡眠）等硬盘返回！** 以前为了规避这个问题，数据库只能自己养一个庞大的阻塞 I/O 线程池，频繁在用户态和内核态之间做上下文切换与系统调用。

Linux 5.1 引入的 **`io_uring`** 彻底换了思路：在用户态和内核态之间共享两块**无锁环形缓冲区（Ring Buffer）**：
1. **SQ（Submission Queue，提交队列）**：用户态把读/写/fsync/网络收发请求（SQE）直接塞进共享内存队列里，批量攒够 64 个只需**一次**系统调用 `io_uring_enter`（开启 `SQPOLL` 模式时内核线程自己轮询，甚至做到**零系统调用**！）。
2. **CQ（Completion Queue，完成队列）**：内核完成磁盘 DMA 后，把结果（CQE）写进 CQ，用户态直接读内存收结果，连中断切换和多余拷贝都省掉了。

<DiagramSlot
  id="cs-fs-03-io-uring-sq-cq-rings"
  title="io_uring 共享内存双环架构：批量提交与零拷贝完成"
  type="架构拓扑图"
  goal="看懂 SQ/CQ 环形队列如何通过共享内存把成百上千次 syscall 压缩成极少数甚至零次"
>
- **整体布局**：左侧为用户态应用（如数据库/Web 引擎），中间为内核与用户态共享的两条环形队列（上方 SQ 提交环、下方 CQ 完成环），右侧为内核 Worker / NVMe 驱动与硬盘。
- **核心元素与标注**：SQ 环上标记 `tail`（用户写入 SQE 读/写请求）和 `head`（内核消费），CQ 环上标记 `head`（用户收割 CQE 结果）和 `tail`（内核写回）。底部标注“传统 POSIX AIO/阻塞读：每次请求 2 次 syscall + 上下文切换”对比“io_uring：批量提交 + 可选 SQPOLL 零系统调用”。
- **关键流向与高亮**：蓝色箭头表示提交方向（用户 → SQ → 内核 → NVMe），绿色箭头表示完成方向（NVMe → 内核 → CQ → 用户）。
</DiagramSlot>

## 3. 生产环境高频踩坑与排障实战

1. **`rm` 了 50GB 的大日志，`df -h` 空间却没释放！**
   - **根因**：某个进程还持有该文件的打开句柄（fd），Linux 只有在 `link_count == 0` **且** 打开句柄数为 0 时才真正回收数据块。
   - **排查与急救**：执行 `lsof +L1`（或 `lsof | grep deleted`）找到占用进程；如果是线上服务不想重启，可以向 `/proc/<pid>/fd/<fd>` 写入空内容（`: > /proc/<pid>/fd/3`，Shell 里冒号 `:` 代表空操作、配合 `>` 把该文件原地截断为 `0` 字节，同时不破坏进程握着的句柄）直接释放空间。
2. **小文件海量堆积导致 `No space left on device`，但磁盘明明只用了 30%！**
   - **根因**：`inode` 用完了！每个文件哪怕只有 1 字节也要占 1 个 `inode`。
   - **排查**：`df -i` 查看各分区 inode 使用率。防范方式是避免在单目录平铺百万级小图或小缓存文件，改用对象存储（S3/OSS）或二级哈希目录。
3. **线上突然卡死、`load average` 飙到 50，但 CPU 使用率只有 5%！**
   - **根因**：大量线程卡在 `D` 状态等磁盘 I/O（常见于日志爆刷触发 `PageCache` 脏页同步回收、或硬盘出现坏道/云盘 IOPS 打满）。
   - **排查**：`iostat -xz 1` 重点盯住 `%util`、`await`（单次 I/O 平均等待毫秒数）、`aqu-sz`（平均排队深度）和 `r/s, w/s`；再用 `iotop -o` 揪出打满磁盘的罪魁进程。

```bash
# 真实 iostat -xz 1 关键列解读（NVMe 盘正常延迟 < 1ms，SATA SSD < 5ms）
Device   r/s    w/s    rkB/s    wkB/s  aqu-sz  await  %util
nvme0n1  120  18400   1920.0 294400.0   28.4   1.52  96.80
# 解读：w/s 达 1.84 万次写/秒且 %util≈97%、aqu-sz=28 → 写入已逼近饱和！
# 注：高并发 NVMe 盘即使 %util=100% 也不一定慢，必须结合 await 和业务 P99 判断是否真阻塞。

# 用 fio 压测 4KB 随机写 IOPS 与 io_uring 引擎对比
fio --name=randwrite --filename=/data/test.bin --size=4G --bs=4k \
    --rw=randwrite --ioengine=io_uring --iodepth=64 --direct=1 --runtime=30
```

## 4. 选型权衡与生产实战视角

- **什么时候用 `Buffered I/O`？** 读多写少、热点集中、业务容忍依赖操作系统做统一内存调度（如 Kafka、静态资源服务器、普通日志）。
- **什么时候用 `O_DIRECT`？** 自研/成熟存储引擎自带精细化缓存淘汰策略（LRU/Clock），并且需要严格把控 P99 尾延迟不被内核脏页刷新搅局（如 MySQL、PostgreSQL 可配置、RocksDB）。
- **什么时候上 `io_uring`？** 超高 IOPS 的 NVMe 存储节点、代理网关、数据库异步刷盘引擎。**生产提示**：升级 Linux 内核至 5.15+ / 6.x 并留意容器安全基线（部分默认 `seccomp` 策略在旧版 K8s 中禁用 `io_uring` 系统调用，因为早期内核暴露过一些提权漏洞）。

## 5. 常见追问

- **第 1 问（校招）**：在 Linux 里删除一个正在被进程写入的大文件，磁盘空间会立刻释放吗？为什么？
  - *答法脉络*：先讲 `dentry` 和 `inode` 分离，删文件只是断开目录映射让硬链接数减 1；只要进程还持有打开的 `fd`，数据块就不会回收。顺手报出排查命令 `lsof | grep deleted`。
- **第 2 问（校招→社招）**：程序调用 `write()` 返回成功了，为什么断电还是会丢数据？数据库怎么保证不丢？
  - *答法脉络*：画出 `用户态 -> PageCache（脏页） -> 文件系统日志 -> 磁盘写缓存 -> 介质` 这条链路，引出 `fsync` vs `fdatasync`（预分配 WAL 省元数据刷盘）以及组提交（Group Commit）如何兼顾安全与吞吐。
- **第 3 问（社招）**：为什么 MySQL 用 `O_DIRECT` 绕过 `PageCache`，而 Kafka 反而死磕 `PageCache`？
  - *答法脉络*：从**双份缓存浪费 + 脏页刷盘抖动**讲 MySQL 为何要自己管 `Buffer Pool`；从**顺序追加 + 顺序消费 + `sendfile` 零拷贝直通网卡**讲 Kafka 为什么把内存让给内核更划算。
- **第 4 问（架构进阶）**：既然 `epoll` 已经是高并发神器，为什么数据库和新一代存储系统还在追捧 `io_uring`？生产用它有什么坑？
  - *答法脉络*：点破 `epoll` 对本地磁盘文件永远“伪就绪”，`read()` 缺页照样阻塞线程进 `D` 状态；再讲 `io_uring` 共享内存 SQ/CQ 双环怎么减少 syscall 与上下文切换；最后补上内核版本要求、容器 `seccomp` 安全策略与云盘延迟边界，体现真实生产视野。
