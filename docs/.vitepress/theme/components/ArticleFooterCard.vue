<script setup lang="ts">
import { computed, ref } from 'vue'
import { useData, useRoute } from 'vitepress'

const { page, frontmatter } = useData()
const route = useRoute()
const copied = ref(false)

const isDocPage = computed(() => frontmatter.value.layout !== 'home')
const title = computed(() => frontmatter.value.title || page.value.title || '现代全栈开发手册')
const canonicalUrl = computed(() => {
  const path = route.path === '/' ? '/' : route.path.replace(/\.html$/, '')
  return `https://diveinto.wiki${path}`
})

async function copyLink() {
  if (typeof navigator === 'undefined' || !navigator.clipboard) return
  try {
    await navigator.clipboard.writeText(canonicalUrl.value)
    copied.value = true
    setTimeout(() => {
      copied.value = false
    }, 1500)
  } catch {
    // 剪贴板权限受限时静默降级
  }
}
</script>

<template>
  <section v-if="isDocPage" class="article-footer-card" aria-label="文章版权信息">
    <div class="afc-title">{{ title }}</div>
    <dl class="afc-meta">
      <div class="afc-row">
        <dt>作者</dt>
        <dd>
          <a href="mailto:contact@maltese.app">MalteseMX &lt;contact@maltese.app&gt;</a>
        </dd>
      </div>
      <div class="afc-row">
        <dt>链接</dt>
        <dd class="afc-link-wrap">
          <a :href="canonicalUrl" target="_blank" rel="noreferrer">{{ canonicalUrl }}</a>
          <button type="button" class="afc-copy-btn" @click="copyLink">
            {{ copied ? '已复制' : '复制' }}
          </button>
        </dd>
      </div>
      <div class="afc-row">
        <dt>许可</dt>
        <dd>
          <a href="https://creativecommons.org/licenses/by-nc-sa/4.0/" target="_blank" rel="noreferrer">
            CC BY-NC-SA 4.0
          </a>
          <span class="afc-note">（署名-非商业性使用-相同方式共享）</span>
        </dd>
      </div>
    </dl>
  </section>
</template>

<style scoped>
.article-footer-card {
  margin-top: 2.25rem;
  padding: 1rem 1.2rem;
  border: 1px solid var(--vp-c-divider);
  border-left: 3px solid var(--vp-c-brand-1);
  border-radius: 8px;
  background: var(--vp-c-bg-soft);
  font-size: 0.86rem;
  line-height: 1.55;
}

.afc-title {
  margin-bottom: 0.6rem;
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--vp-c-text-1);
}

.afc-meta {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
}

.afc-row {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0.5rem;
}

.afc-row dt {
  width: 2.6rem;
  flex-shrink: 0;
  color: var(--vp-c-text-2);
  font-weight: 600;
}

.afc-row dd {
  margin: 0;
  flex: 1;
  min-width: 0;
  color: var(--vp-c-text-1);
  overflow-wrap: anywhere;
}

.afc-row a {
  color: var(--vp-c-brand-1);
  text-decoration: none;
}

.afc-row a:hover {
  text-decoration: underline;
}

.afc-link-wrap {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.afc-copy-btn {
  padding: 0.08rem 0.48rem;
  border: 1px solid var(--vp-c-divider);
  border-radius: 5px;
  background: var(--vp-c-bg);
  color: var(--vp-c-text-2);
  font-size: 0.74rem;
  line-height: 1.4;
  cursor: pointer;
  transition: border-color 0.2s ease, color 0.2s ease;
}

.afc-copy-btn:hover {
  border-color: var(--vp-c-brand-1);
  color: var(--vp-c-brand-1);
}

.afc-note {
  margin-left: 0.25rem;
  color: var(--vp-c-text-2);
  font-size: 0.82rem;
}
</style>
