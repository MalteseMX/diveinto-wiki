---
layout: home

hero:
  name: 现代全栈开发手册
  text: 从基础原理到生产实践
  tagline: 围绕现代后端、数据库、分布式、云原生、前端与系统设计，按由浅入深的脉络系统梳理核心机制与工程权衡。
  image:
    src: /fullstack.png
    alt: 现代全栈开发手册架构插图
  actions:
    - theme: brand
      text: 零基础启蒙
      link: /00-roadmap/primer-01-programming-and-terminal
    - theme: alt
      text: 学习路线
      link: /00-roadmap/01-learning-roadmap
    - theme: alt
      text: 技术选型地图
      link: /00-roadmap/02-tech-selection-map
    - theme: alt
      text: 算法手撕
      link: /11-algorithms/00-complexity-and-data-structures
    - theme: alt
      text: GitHub
      link: https://github.com/MalteseMX/diveinto-wiki

features:
  - icon: 🧭
    title: 连贯原理演进
    details: 从具体业务痛点与直觉方案出发，逐步推演核心数据结构、协议机制与工程取舍。
  - icon: 📐
    title: 配套结构图解
    details: 针对内存布局、索引树、并发时序、网络封包与分布式拓扑提供清晰配图，点击可放大查看。
  - icon: 🔬
    title: 源码与实验
    details: 后端核心章节配套源码剖析与可复现实验，直观验证底层行为与性能边界。
  - icon: 🌍
    title: 覆盖生产落地
    details: 涵盖成本选型、延迟优化、推送、对象存储、支付安全、合规与常见系统设计。
---

<div class="vp-doc" style="max-width: 1152px; margin: 2.5rem auto 4rem; padding: 0 24px;">

## 目录概览

<div class="roadmap-grid">
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">9 篇</span>
    <h4>00 · 零基础启蒙、路线与工程实践</h4>
    <p>4 篇纯小白前置启蒙（编程/终端、二进制、HTTP/JSON、数据结构直觉），以及成长路线、技术选型、面试表达、设计模式/测试/正则与工程协作（RFC/ADR/值班规范）。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">13 篇</span>
    <h4>01 · 计算机基础</h4>
    <p>CPU 与内存组成、UTF-8 编码、IP/NAT/DNS、Linux 命令、Git 原理、进程/线程/协程、零拷贝、高并发事件驱动（epoll）、磁盘 I/O、TCP/HTTP 与 Web 安全。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">31 篇</span>
    <h4>02 · 后端语言与框架</h4>
    <p>Java（含 Netty 网络编程）、Go、Python、Node.js/TypeScript 运行时、后端认证鉴权、数据库映射框架（ORM）与平滑改表工具。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">17 篇</span>
    <h4>03 · 关系型与向量数据库</h4>
    <p>SQL 语法与执行原理、MySQL InnoDB、慢查询排查与连接池、读写分离与分库分表、PostgreSQL、AI 向量检索（pgvector）、写优化引擎（LSM-Tree）与分布式 SQL。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">21 篇</span>
    <h4>04 · NoSQL、搜索与 OLAP</h4>
    <p>Redis 缓存与防雪崩、MongoDB 文档库、Elasticsearch 全文搜索（含中文分词与 PG 对比）、ClickHouse 分析引擎、数据湖仓、图数据库 Neo4j、数据变更同步（CDC）与实时流计算（Flink）。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">10 篇</span>
    <h4>05 · 消息队列与异步架构</h4>
    <p>MQ 削峰解耦基础、Kafka、RocketMQ、RabbitMQ/NATS/MQTT、消息格式规范（Schema Registry）、序列化与防丢防重（Outbox/死信队列）代码模板。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">14 篇</span>
    <h4>06 · RPC 与分布式系统</h4>
    <p>微服务演进、RESTful 接口规范、gRPC、Dubbo 3、分布式一致性与协调（CAP/Raft/etcd）、分布式事务、工作流引擎（Temporal）、高可用幂等、接口聚合（BFF/GraphQL）与领域建模（DDD）。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">16 篇</span>
    <h4>07 · Docker、K8s 与云原生</h4>
    <p>Docker 容器、Kubernetes 编排、网关（Envoy/APISIX）、服务网格（Istio）、自动化发布（GitOps）、监控追踪可观测、CI/CD、事件自动扩缩（KEDA）、内核加速网络（eBPF）与云成本调优。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">14 篇</span>
    <h4>08 · 前端与移动端</h4>
    <p>HTML/CSS/Tailwind、JS/TS、Vite、Vue 3、React/Next.js、表单校验（Zod）与组件库（shadcn/ui）、自动化测试、Android Compose 与 iOS SwiftUI 对照。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">14 篇</span>
    <h4>09 · 生产基建与 AI 工程</h4>
    <p>服务器与账单选型、全球网络加速、移动端推送、大文件存储与视频点播、支付与时区踩坑、发布与救火、AI 检索（RAG）/工具协议（MCP）/评测、开源协议与日程/PDF 生成。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">16 篇</span>
    <h4>10 · 系统设计场景</h4>
    <p>设计五步法、跨国合规（GDPR）、多活与多租户隔离、亿级大表无停机迁移、秒杀防超卖、金融复式记账、聊天/Feed/短链、排行榜、音视频通话（WebRTC）、定位派单（LBS）、协同文档、推荐系统、抢票选座、通知触达、分布式限流与爬虫调度。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">4 篇</span>
    <h4>11 · 算法与手撕代码</h4>
    <p>复杂度预算与数据结构入门、LeetCode 分场景题单，以及 Java / Go / Python 高频手撕代码模板。</p>
  </div>
</div>

## 实验代码与仓库

配套可运行实验位于仓库 [`labs/`](https://github.com/MalteseMX/diveinto-wiki/tree/main/labs) 目录（含 `go` / `java` / `python`）。

> [!NOTE] 零基础读者提示
> 如果你当前只是想先看懂原理，**完全不需要下载仓库或配置本地代码环境**，直接点击上方「零基础启蒙」在线阅读网页即可；当你学到后端章节想亲手验证输出时，再按下面步骤用 Git（版本管理工具）把源码下载到本机并按对应语言的环境要求运行：

```bash
# 1. 把仓库代码下载（克隆）到本地电脑（需提前安装 Git）
git clone https://github.com/MalteseMX/diveinto-wiki.git

# 2. 进入实验代码目录（分别对应 go / java / python 子目录）
cd diveinto-wiki/labs
```

</div>
