---
title: 日历重复规则（RRULE / 夏令时）与服务端 PDF 生成实战
description: 两个极其容易把后端工程师坑惨的真实业务需求：如何用 RFC 5545 RRULE 正确处理跨时区与夏令时重复日程，以及服务端高并发生成 PDF/合同/发票的三种工程方案。
---

# 日历重复规则（RRULE / 夏令时）与服务端 PDF 生成实战

> **阅读梯度**：`Lv1 校招夯基` → `Lv2 社招进阶` ｜ **前置建议**：建议先读 [账号防刷、支付闭环与时区/金额陷阱](/09-enterprise-production/05-auth-payment-risk-and-timezone)
> **核心内容**：
> 1. 为什么“把未来 10 年的每周会议提前 INSERT 成 520 行数据库记录”是灾难设计，**RFC 5545 RRULE** 怎么用一行规则表达无限重复日程；
> 2. 跨国夏令时（DST）切换日，为什么**存 UTC 时间戳会让纽约同事的早会提前/推迟一小时**，正确存法是什么；
> 3. 服务端生成 PDF（电子发票、合同、报表）的三大流派：**HTML → Playwright/Chromium、原生 PDF 库、LaTeX/Typst** 的选型权衡与防 OOM 架构。

## 0. 这两个需求有多容易写崩？

做 SaaS、协同办公、电商ERP或在线教育，迟早会撞上两个看似不起眼、实则暗坑遍地的需求：
1. **日历与重复日程**：产品经理说“做个像 Google Calendar 一样的功能，支持每两周周一三五早上 9 点开会，其中某一天可以单独改期或取消”。你以为存个 `UTC 时间戳 + interval_days` 就完了，结果遇到**美国夏令时切换**、**2 月 29 日闰年**和**单次改期例外**，全公司的会全乱了套。
2. **服务端 PDF 导出**：财务要下载带复杂表格、二维码、中文字体和页眉页脚的电子发票/合同。你在本地用无头浏览器跑得好好的，一上线并发 30 个请求，容器内存瞬间飙到 8GB 直接 OOM 重启。

## 1. 日历与重复日程：RFC 5545 RRULE 与夏令时真相

### 1.1 不要提前展开存 520 行，用 `RRULE` + 例外表

标准做法遵循 **RFC 5545（iCalendar）**：
- **主规则只存 1 行**：用 `RRULE` 字符串描述规律，例如：`FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE,FR`（每两周的周一、三、五）。
- **查询时按窗口动态展开**：用户看 2026 年 5 月月视图时，服务端才用 mature 库（JS 的 `rrule`、Python 的 `dateutil.rrule`、Java 的 `ical4j`）展开 `[2026-05-01, 2026-05-31]` 这个窗口内的实例。
- **单次修改/取消怎么办？** 建一张例外关联表（`parent_event_id + original_start_time`）：取消某一天就记录一条 **`EXDATE`**（RFC 5545 日历标准中专门用来排除特定日期的“例外排除时刻”记录）；改期记录一条覆盖行（`is_exception=true`），展开时遇到同 `original_start_time` 就替换或跳过。

### 1.2 夏令时（DST）铁律：未来日程必须存「本地墙上时间 + IANA 时区」

**过去已发生的事件**（订单支付时间、登录日志）：**一律存 UTC 时间戳**。
**未来重复的日程**（“纽约团队每周一早上 9:00 晨会”）：**绝不能只存 UTC！**

因为纽约夏天是 `EDT (UTC-4)`，冬天是 `EST (UTC-5)`。如果你把“早上 9 点”换算成固定 `UTC 13:00` 存库，到了冬天纽约本地就会变成**早上 8:00**，同事全迟到/早到！

**正确字段组合**：
```text
dtstart_local = "2026-03-02T09:00:00"   # 墙上时间（不带 Z）
timezone      = "America/New_York"      # IANA 时区名（绝不要存 "-05:00"）
rrule         = "FREQ=WEEKLY;BYDAY=MO"  # 重复规则
```
每次展开某一天时，先按纽约本地时间取“当天 09:00”，**再**结合 `America/New_York` 当天真实偏移量换算成具体 UTC 时刻发给前端和 Push 提醒。

```sql
-- 生产级 RRULE 日历与单次改期/取消表结构
CREATE TABLE calendar_events (
  id             BIGINT PRIMARY KEY,
  title          VARCHAR(200) NOT NULL,
  dtstart_local  TIMESTAMP NOT NULL,       -- 墙上时间，绝不存带 Z 的固定 UTC！
  timezone       VARCHAR(64) NOT NULL,     -- IANA 时区名，如 America/New_York
  duration_sec   INT NOT NULL,
  rrule          VARCHAR(255)              -- NULL 表示单次日程
);

CREATE TABLE calendar_event_exceptions (
  id                  BIGINT PRIMARY KEY,
  parent_event_id     BIGINT NOT NULL,
  original_start_utc  TIMESTAMPTZ NOT NULL, -- PostgreSQL 带时区的绝对 UTC 时间戳，存要覆盖/取消的那一次原实例时刻
  is_cancelled        BOOLEAN NOT NULL DEFAULT FALSE,
  override_start_utc  TIMESTAMPTZ,          -- 单次改期后的新时刻
  override_title      VARCHAR(200),
  UNIQUE (parent_event_id, original_start_utc)
);
```

> **边界暗坑**：`BYMONTHDAY=31`（每月 31 号）遇到只有 30 天的 4 月或 28 天的 2 月会**自动跳过**！如果业务期望“月底最后一天”，必须写成 `BYMONTHDAY=-1`（或 `FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1`，其中 **`BYSETPOS=-1`** 表示“在当月命中的所有工作日里取倒数第 1 个”，即每月最后一个工作日）。闰年 `02-29` 同样建议在 UI 上明确提示规则。

<DiagramSlot
  id="ent-cal-01-rrule-dst-expansion"
  title="RRULE 重复日程动态展开与夏令时（DST）防漂移原理"
  type="时间轴对比图"
  goal="一眼看懂为什么存固定 UTC 会在夏令时切换后漂移 1 小时，而存墙上时间+IANA 时区始终精准"
>
- **整体布局**：上下两条时间轴，横跨夏令时切换线（11 月第一个周日，`UTC-4 → UTC-5`）。
- **核心元素与标注**：上方错误方案“只存 UTC 13:00”在切换前显示 `纽约 09:00`，切换后红色高亮漂移成 `纽约 08:00`；下方正确方案“存 `09:00` + `America/New_York` + `RRULE`”在切换前动态算成 `UTC 13:00`，切换后动态算成 `UTC 14:00`，本地永远精准显示 `09:00`。右侧小框标出单次取消（`EXDATE`）覆盖规则。
- **关键流向与高亮**：绿色标注推荐存法，红色标注固定 UTC 偏移在跨国 SaaS 中的经典事故。
</DiagramSlot>

## 2. 服务端 PDF 生成：三种主流方案与防 OOM 架构

| 方案 | 代表工具 | 排版自由度 | 单次内存/耗时 | 适用场景 |
| :--- | :--- | :--- | :--- | :--- |
| **HTML → 无头浏览器** | **Playwright / Puppeteer** (Chromium) | 极高（复用前端 CSS/Flex/Tailwind） | **高（200~500MB/实例，1~3s）** | 复杂报表、精美账单、可视化大屏导出 |
| **原生 PDF 代码库** | PDFKit (Node) / ReportLab (Py) / OpenPDF (Java) | 中低（坐标手写布局） | 极低（几 MB，50ms） | 高并发标准化收据、物流面单、批量凭证 |
| **排版引擎** | **Typst**（Rust，新一代极快） / WeasyPrint / LaTeX | 极高（学术/合同级分页控制） | 低~中（Typst 毫秒级） | 法律合同、论文报告、超长多页文档 |

### 使用无头浏览器生成 PDF 的生产四条铁律

<DiagramSlot
  id="ent-pdf-02-render-pipeline"
  title="高并发服务端 PDF 渲染异步隔离架构（防 Chromium 打爆主服务）"
  type="架构拓扑图"
  goal="看懂为什么 PDF 渲染必须从主 Web API 剥离为带并发信号量的独立 Worker 池"
>
- **整体布局**：从左到右：用户请求 → 主 Web API（校验权限 → 立即返回 `taskId`，HTTP 202） → MQ 任务队列 → 独立 PDF Worker Pod（复用浏览器实例、信号量限并发=4、禁止外网 SSRF 访问） → 上传对象存储（S3/OSS） → 返回预签名下载链接（Presigned URL）。
- **核心元素与标注**：重点标出安全红线——渲染用户可控 HTML 前**必须屏蔽内网 IP / 云元数据地址**（防止 `169.254.169.254` SSRF 漏洞！）。另标出预装中文字体（`Noto Sans CJK`），防止导出全变“□□□豆腐块”。
- **关键流向与高亮**：绿色标注“主 API 永远不会被重渲染拖死”，红色标注“SSRF 与字体豆腐块两大高频坑”。
</DiagramSlot>

1. **绝不在主请求线程同步起 Chromium**：改用队列异步渲染 + 对象存储预签名链接（小票等超轻场景可用原生 PDF 库直出）。
2. **复用 Browser、隔离 Context**：不要每次请求都冷启动一个 Chromium 进程（耗时 1~2 秒）；常驻 1 个 Browser 实例，每次请求新建并销毁轻量的 `BrowserContext`，并用信号量限制并发页数。
3. **打包中文字体进 Docker 镜像**：最小化 Alpine/Debian 镜像默认没装中文字体，导出的中文全变方框 `□□□`！务必安装 `fonts-noto-cjk`。
4. **严防 `SSRF`（Server-Side Request Forgery，服务端请求伪造）**：如果 HTML 内容来自用户输入（如自定义模板），攻击者诱导你的后端去请求内网地址——例如写 `<img src="http://169.254.169.254/latest/meta-data/...">`（`169.254.169.254` 是云厂商默认的实例元数据服务 IP，里面往往直接能读出云主机的临时 IAM 权限凭证！）就能把云服务器敏感凭证直接截图印进 PDF 里发出来！渲染前必须拦掉所有内网请求或彻底禁用外部网络加载。

```ts
// Playwright PDF Worker：复用 Browser + 信号量限并发 + 拦截 SSRF
import { chromium, type Browser } from "playwright";

let browser: Browser | null = null;
const MAX_CONCURRENT = 4;
let running = 0;

export async function renderPdfSafe(html: string): Promise<Buffer> {
  if (running >= MAX_CONCURRENT) throw new Error("PDF_WORKER_BUSY");
  running++;
  browser ??= await chromium.launch({ args: ["--no-sandbox"] });
  const ctx = await browser.newContext({ javaScriptEnabled: false });
  try {
    const page = await ctx.newPage();
    await page.route("**/*", (route) => {
      const url = route.request().url();
      // 严禁访问内网、回环及云厂商元数据地址（防 SSRF）
      if (/^https?:\/\/(127\.|10\.|192\.168\.|169\.254\.|172\.(1[6-9]|2\d|3[01])\.)/.test(url)) {
        return route.abort();
      }
      return route.continue();
    });
    await page.setContent(html, { waitUntil: "networkidle", timeout: 10_000 });
    return await page.pdf({ format: "A4", printBackground: true });
  } finally {
    await ctx.close(); // 每次只销毁轻量 Context，常驻 Browser 进程
    running--;
  }
}
```

## 3. 面试追问演练

- **问**：*“把一个未来每周一早上 9 点的会议存在数据库里，存 UTC 时间戳行不行？”*
  - *答法脉络*：不行！明确区分**过去已发生的时间点（存 UTC）** 与**未来带重复规则的本地日程（存墙上时间 + IANA 时区 + RRULE）**，举夏令时切换导致 1 小时漂移的例子，并顺手补充单次改期用 `EXDATE` + 例外行。
- **问 2**：*“Typst、Playwright 和原生 PDF 库怎么选型？”*
  - *答法脉络*：高并发标准化小票/物流单 → 原生 PDF 库（几 MB、毫秒级）；复用前端 CSS/复杂图表报表 → Playwright 异步 Worker 池（但防 OOM/SSRF/字体豆腐块）；长篇法律合同、精确分页与多栏排版 → **Typst**（Rust 实现，比 Chromium 快几十倍且省内存）。
