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
    <p>4 篇纯小白前置启蒙（编程/终端、二进制、HTTP/JSON、数据结构直觉），以及成长路线、选型地图、面试表达、设计模式/测试/正则与 RFC/ADR/CR/On-call。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">13 篇</span>
    <h4>01 · 计算机基础</h4>
    <p>组成原理、编码、IP/NAT/DNS、Linux、Git、进程线程协程、零拷贝、epoll、文件系统/io_uring、TCP/HTTP 与安全。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">31 篇</span>
    <h4>02 · 后端语言与框架</h4>
    <p>Java（含 Netty）、Go、Python、Node.js/TypeScript 运行时、Spring Security、ORM 与数据库迁移。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">17 篇</span>
    <h4>03 · 关系型与向量数据库</h4>
    <p>SQL、MySQL InnoDB、EXPLAIN 与连接池、读写分离与分库分表、PostgreSQL、pgvector、LSM-Tree 与 NewSQL。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">21 篇</span>
    <h4>04 · NoSQL、搜索与 OLAP</h4>
    <p>Redis、缓存三件套、MongoDB、Elasticsearch（含中文分词与 PG 对比）、ClickHouse、湖仓、Neo4j、CDC 与 Flink。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">10 篇</span>
    <h4>05 · 消息队列与异步架构</h4>
    <p>MQ 基础、Kafka、RocketMQ、RabbitMQ/NATS/MQTT、Schema Registry、序列化与幂等/Outbox/DLQ 代码模板。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">14 篇</span>
    <h4>06 · RPC 与分布式系统</h4>
    <p>微服务演进、RESTful、gRPC、Dubbo 3、CAP/Raft/etcd、分布式事务、Temporal、幂等防线、BFF/GraphQL 与 DDD。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">16 篇</span>
    <h4>07 · Docker、K8s 与云原生</h4>
    <p>Docker、Kubernetes、Envoy/APISIX、Istio、GitOps、可观测性、CI/CD、KEDA、Cilium eBPF 与成本调优。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">14 篇</span>
    <h4>08 · 前端与移动端</h4>
    <p>HTML/CSS/Tailwind、JS/TS、Vite、Vue 3、React/Next.js、Zod/shadcn/ui、测试、Compose 与 SwiftUI 对照。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">14 篇</span>
    <h4>09 · 生产基建与 AI 工程</h4>
    <p>服务器选型、延迟优化、Push、对象存储/HLS、支付与时区、发布与排障、RAG/MCP/Evals、开源协议与 RRULE/PDF。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">16 篇</span>
    <h4>10 · 系统设计场景</h4>
    <p>设计方法、GDPR、多活/多租户、大表迁移、秒杀、复式记账、IM/Feed/短链、排行榜、WebRTC、LBS、协同文档、推荐系统、抢票选座、通知/Webhook、限流/Token 配额与分布式爬虫。</p>
  </div>
  <div class="roadmap-card">
    <span class="roadmap-card-status ready">4 篇</span>
    <h4>11 · 算法与手撕代码</h4>
    <p>复杂度与数据结构入门、LeetCode 题单，以及 Java / Go / Python 高频算法模板。</p>
  </div>
</div>

## 实验代码与仓库

配套可运行实验位于仓库 [`labs/`](https://github.com/MalteseMX/diveinto-wiki/tree/main/labs) 目录（`go` / `java` / `python`）。克隆到本地后进入对应目录运行：

```bash
git clone https://github.com/MalteseMX/diveinto-wiki.git
cd diveinto-wiki/labs
```

</div>
