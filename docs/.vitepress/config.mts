import { defineConfig } from 'vitepress'
import { sidebar } from './sidebar'

export default defineConfig({
  lang: 'zh-CN',
  title: '现代全栈开发手册',
  description: '覆盖后端、数据库、分布式、云原生、前端与系统设计的原理教程与工程实践',
  lastUpdated: true,
  cleanUrls: true,
  ignoreDeadLinks: false,
  sitemap: {
    hostname: 'https://diveinto.wiki',
  },

  head: [
    ['meta', { name: 'theme-color', content: '#0f766e' }],
    ['meta', { name: 'author', content: 'MalteseMX <contact@maltese.app>' }],
    ['meta', { property: 'og:site_name', content: '现代全栈开发手册' }],
    ['meta', { property: 'og:title', content: '现代全栈开发手册' }],
    ['meta', { property: 'og:url', content: 'https://diveinto.wiki' }],
  ],

  markdown: {
    lineNumbers: true,
  },

  themeConfig: {
    siteTitle: '现代全栈开发手册',
    nav: [
      {
        text: '总纲与基石',
        items: [
          { text: '00 学习路线、选型与设计模式', link: '/00-roadmap/01-learning-roadmap' },
          { text: '01 计算机组成、Linux、Git 与网络', link: '/01-cs-fundamentals/01-computer-architecture-and-binary' },
        ],
      },
      { text: '后端三剑客', link: '/02-backend/java/01-basics-types-and-pass-by-value', activeMatch: '/02-backend/' },
      {
        text: '数据与消息',
        items: [
          { text: '03 SQL 入门、PG 与 AI 向量库', link: '/03-databases-relational/mysql/01-sql-basics-and-execution-order' },
          { text: '04 Redis、ES、OLAP 与实时链', link: '/04-databases-nosql-analytics/redis/00-redis-basics-and-commands' },
          { text: '05 消息队列（启蒙 / Kafka / RocketMQ）', link: '/05-message-queues/00-mq-basics-panorama' },
        ],
      },
      {
        text: '分布式云原生',
        items: [
          { text: '06 微服务启蒙、REST、gRPC 与 Temporal', link: '/06-rpc-distributed/01-monolith-to-microservices' },
          { text: '07 Docker、K8s 与云原生生态', link: '/07-cloud-native/docker/00-docker-quickstart-and-compose' },
        ],
      },
      {
        text: '全栈与实战',
        items: [
          { text: '08 前端与移动端', link: '/08-frontend-mobile/01-modern-html5-css-and-tailwind' },
          { text: '09 大企业落地基建实战', link: '/09-enterprise-production/01-server-selection-cost-and-icp' },
          { text: '10 大厂杀手级场景与系统设计', link: '/10-system-design/01-system-design-framework' },
        ],
      },
      { text: '算法手撕', link: '/11-algorithms/00-complexity-and-data-structures', activeMatch: '/11-algorithms/' },
    ],

    sidebar,

    socialLinks: [
      { icon: 'github', link: 'https://github.com/MalteseMX/diveinto.wiki' },
    ],

    editLink: {
      pattern: 'https://github.com/MalteseMX/diveinto.wiki/edit/main/docs/:path',
      text: '在 GitHub 上编辑此页',
    },

    outline: {
      level: [2, 3],
      label: '本页导航',
    },

    docFooter: {
      prev: '上一篇',
      next: '下一篇',
    },

    footer: {
      message: '现代全栈开发手册 · <a href="https://diveinto.wiki">diveinto.wiki</a>',
      copyright: 'Copyright © 2026 <a href="mailto:contact@maltese.app">MalteseMX &lt;contact@maltese.app&gt;</a>',
    },

    lastUpdated: {
      text: '最后更新',
    },

    returnToTopLabel: '回到顶部',
    sidebarMenuLabel: '目录',
    darkModeSwitchLabel: '外观',
    lightModeSwitchTitle: '切换到浅色模式',
    darkModeSwitchTitle: '切换到深色模式',

    search: {
      provider: 'local',
      options: {
        translations: {
          button: {
            buttonText: '搜索全站',
            buttonAriaLabel: '搜索全站文档',
          },
          modal: {
            noResultsText: '未找到相关内容',
            resetButtonTitle: '清空查询',
            footer: {
              selectText: '跳转',
              navigateText: '切换',
              closeText: '关闭',
            },
          },
        },
      },
    },
  },
})
