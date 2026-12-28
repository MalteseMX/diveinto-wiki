# 现代全栈开发手册（diveinto-wiki）

面向**零基础入门到生产架构落地**的系统化全栈工程文档与配套可运行实验仓库。内容覆盖计算机基础、后端多语言、数据库与大数据、消息队列、分布式架构、云原生、现代前端/移动端、生产基建、系统设计与算法模板，配套 **870+ 张原创 SVG 原理图解**。

- **在线阅读入口**：[https://diveinto.wiki](https://diveinto.wiki)
- **如果你是零基础纯新手**：建议直接从 [启蒙 ①：程序到底是怎么跑起来的？](./docs/00-roadmap/primer-01-programming-and-terminal.md) 开始按顺序阅读，然后看 [全栈学习路线与知识地图](./docs/00-roadmap/01-learning-roadmap.md)。

## 仓库目录结构

- `docs/`：全站 Markdown 文档与 `docs/public/diagrams/` 原理配图（基于 VitePress 构建）。
- `labs/`：后端核心章节配套的可复现实验源码（包含 `go/`、`java/`、`python/` 三个子目录，仅在你想亲手运行验证时才需要下载执行）。

## 本地预览文档网站

如需在本地启动文档预览（需安装 [Node.js](https://nodejs.org/)）：

```bash
# 1. 安装文档构建依赖
npm install

# 2. 启动本地开发预览服务器
npm run docs:dev
```

