<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useData, useRoute } from 'vitepress'

const { frontmatter, isDark } = useData()
const route = useRoute()
const container = ref<HTMLElement | null>(null)

const isDocPage = computed(() => frontmatter.value.layout !== 'home')
const giscusTheme = computed(() => (isDark.value ? 'dark' : 'light'))

function renderGiscus() {
  const el = container.value
  if (!el || !isDocPage.value) return
  el.innerHTML = ''
  const script = document.createElement('script')
  script.src = 'https://giscus.app/client.js'
  script.setAttribute('data-repo', 'MalteseMX/diveinto-wiki')
  script.setAttribute('data-repo-id', 'R_kgDOWZrmYA')
  script.setAttribute('data-category', 'Ideas')
  script.setAttribute('data-category-id', 'DIC_kwDOWZrmYM4DObeC')
  script.setAttribute('data-mapping', 'pathname')
  script.setAttribute('data-strict', '0')
  script.setAttribute('data-reactions-enabled', '1')
  script.setAttribute('data-emit-metadata', '0')
  script.setAttribute('data-input-position', 'bottom')
  script.setAttribute('data-theme', giscusTheme.value)
  script.setAttribute('data-lang', 'zh-CN')
  script.setAttribute('crossorigin', 'anonymous')
  script.async = true
  el.appendChild(script)
}

function syncTheme() {
  const iframe = container.value?.querySelector<HTMLIFrameElement>('iframe.giscus-frame')
  if (!iframe?.contentWindow) return
  iframe.contentWindow.postMessage(
    { giscus: { setConfig: { theme: giscusTheme.value } } },
    'https://giscus.app',
  )
}

onMounted(() => {
  renderGiscus()
})

watch(
  () => route.path,
  async () => {
    await nextTick()
    renderGiscus()
  },
)

watch(giscusTheme, () => {
  syncTheme()
})
</script>

<template>
  <div v-if="isDocPage" ref="container" class="giscus-wrapper" />
</template>

<style scoped>
.giscus-wrapper {
  margin-top: 2rem;
}
</style>
