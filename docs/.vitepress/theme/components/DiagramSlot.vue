<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { withBase } from 'vitepress'
import { DIAGRAM_ASSETS } from '../diagrams'

const props = withDefaults(
  defineProps<{
    id: string
    title: string
    type?: string
    goal?: string
    src?: string
    alt?: string
  }>(),
  {
    type: '原理图解',
    goal: '',
    src: '',
    alt: '',
  },
)

const copied = ref(false)
const imgEl = ref<HTMLImageElement | null>(null)
const pswpWidth = ref(1120)
const pswpHeight = ref(580)

const resolvedSrc = computed(() => {
  const path = props.src || DIAGRAM_ASSETS[props.id] || ''
  return path ? withBase(path) : ''
})

function syncNaturalSize(el: HTMLImageElement | null) {
  if (el && el.naturalWidth > 0 && el.naturalHeight > 0) {
    pswpWidth.value = el.naturalWidth
    pswpHeight.value = el.naturalHeight
  }
}

function onImgLoad(e: Event) {
  syncNaturalSize(e.target as HTMLImageElement | null)
}

onMounted(() => {
  if (imgEl.value?.complete) {
    syncNaturalSize(imgEl.value)
  }
})

async function copyId() {
  if (typeof navigator === 'undefined' || !navigator.clipboard) return
  try {
    await navigator.clipboard.writeText(props.id)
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
  <figure v-if="resolvedSrc" class="diagram-slot-rendered" :data-diagram-id="id">
    <a
      class="diagram-img-frame"
      :href="resolvedSrc"
      :data-pswp-width="pswpWidth"
      :data-pswp-height="pswpHeight"
      :data-pswp-caption="title"
      :aria-label="`放大查看配图：${title}`"
      target="_blank"
      rel="noreferrer"
    >
      <img ref="imgEl" :src="resolvedSrc" :alt="alt || title" loading="lazy" @load="onImgLoad" />
      <span class="diagram-zoom-pill">点击放大</span>
    </a>
    <figcaption class="diagram-slot-caption">{{ title }}</figcaption>
  </figure>

  <figure v-else class="diagram-slot" :data-diagram-id="id" role="region" :aria-label="`配图蓝图：${title}`">
    <div class="diagram-slot-header">
      <div class="diagram-slot-badges">
        <span class="diagram-badge-blueprint">
          <svg class="diagram-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <rect x="3" y="3" width="18" height="18" rx="2" />
            <path d="M3 9h18" />
            <path d="M9 21V9" />
          </svg>
          配图蓝图
        </span>
        <span class="diagram-badge-type">{{ type }}</span>
      </div>
      <button type="button" class="diagram-id-btn" :title="`点击复制配图 ID：${id}`" @click="copyId">
        <code>{{ id }}</code>
        <span class="diagram-copy-hint">{{ copied ? '已复制' : '复制' }}</span>
      </button>
    </div>

    <div class="diagram-slot-title">{{ title }}</div>

    <div v-if="goal" class="diagram-slot-goal">
      <span class="diagram-goal-label">一眼看懂什么</span>
      <span class="diagram-goal-text">{{ goal }}</span>
    </div>

    <div class="diagram-slot-body">
      <div class="diagram-body-heading">画面分镜与标注说明</div>
      <div class="diagram-body-content">
        <slot />
      </div>
    </div>
  </figure>
</template>

<style scoped>
.diagram-slot-rendered {
  margin: 1.5rem 0;
  padding: 0;
  border: none;
  background: transparent;
}

.diagram-img-frame {
  position: relative;
  display: block;
  width: 100%;
  padding: 0;
  border: none;
  border-radius: 0;
  background: transparent;
  cursor: zoom-in;
  transition: box-shadow 0.2s ease;
}

.diagram-img-frame:hover {
  box-shadow: 0 6px 20px rgba(15, 23, 42, 0.08);
}

.diagram-img-frame img {
  max-width: 100%;
  width: 100%;
  height: auto;
  border-radius: 0;
  margin: 0 auto;
  display: block;
}

.diagram-zoom-pill {
  position: absolute;
  right: 0.65rem;
  bottom: 0.65rem;
  padding: 0.18rem 0.55rem;
  border-radius: 999px;
  background: rgba(15, 23, 42, 0.72);
  color: #ffffff;
  font-size: 0.72rem;
  font-weight: 600;
  opacity: 0;
  transition: opacity 0.2s ease;
  pointer-events: none;
}

.diagram-img-frame:hover .diagram-zoom-pill {
  opacity: 1;
}

.diagram-slot-caption {
  margin-top: 0.45rem;
  text-align: center;
  font-size: 0.82rem;
  line-height: 1.45;
  color: var(--vp-c-text-2);
}

.diagram-slot {
  margin: 1.75rem 0;
  padding: 1.15rem 1.25rem;
  border-radius: 12px;
  border: 1.5px dashed color-mix(in srgb, var(--vp-c-brand-1) 42%, var(--vp-c-divider));
  background-color: var(--vp-c-bg-soft);
  background-image:
    linear-gradient(to right, color-mix(in srgb, var(--vp-c-divider) 35%, transparent) 1px, transparent 1px),
    linear-gradient(to bottom, color-mix(in srgb, var(--vp-c-divider) 35%, transparent) 1px, transparent 1px);
  background-size: 20px 20px;
  box-shadow: 0 2px 10px color-mix(in srgb, var(--vp-c-text-1) 4%, transparent);
}

.diagram-slot-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.75rem;
}

.diagram-slot-badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.diagram-badge-blueprint {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  padding: 0.18rem 0.58rem;
  border-radius: 6px;
  background: var(--vp-c-brand-soft);
  color: var(--vp-c-brand-1);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.diagram-icon {
  width: 13px;
  height: 13px;
}

.diagram-badge-type {
  padding: 0.18rem 0.55rem;
  border-radius: 6px;
  background: var(--vp-c-default-soft);
  color: var(--vp-c-text-2);
  font-size: 0.75rem;
  font-weight: 600;
}

.diagram-id-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  padding: 0.16rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--vp-c-divider);
  background: var(--vp-c-bg);
  color: var(--vp-c-text-2);
  cursor: pointer;
  transition: border-color 0.2s ease, color 0.2s ease;
}

.diagram-id-btn:hover {
  border-color: var(--vp-c-brand-1);
  color: var(--vp-c-brand-1);
}

.diagram-id-btn code {
  padding: 0;
  background: transparent;
  font-size: 0.74rem;
  color: inherit;
}

.diagram-copy-hint {
  font-size: 0.7rem;
  color: var(--vp-c-text-3);
  border-left: 1px solid var(--vp-c-divider);
  padding-left: 0.35rem;
}

.diagram-slot-title {
  font-size: 1.04rem;
  font-weight: 700;
  line-height: 1.45;
  color: var(--vp-c-text-1);
  margin-bottom: 0.65rem;
}

.diagram-slot-goal {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0.5rem;
  padding: 0.55rem 0.75rem;
  margin-bottom: 0.85rem;
  border-radius: 8px;
  border-left: 3px solid var(--vp-c-brand-1);
  background: color-mix(in srgb, var(--vp-c-bg) 88%, transparent);
  font-size: 0.88rem;
  line-height: 1.55;
}

.diagram-goal-label {
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--vp-c-brand-1);
  white-space: nowrap;
}

.diagram-goal-text {
  color: var(--vp-c-text-1);
  flex: 1;
  min-width: 180px;
}

.diagram-slot-body {
  padding: 0.75rem 0.9rem;
  border-radius: 8px;
  background: color-mix(in srgb, var(--vp-c-bg) 92%, transparent);
  border: 1px solid var(--vp-c-divider);
}

.diagram-body-heading {
  font-size: 0.76rem;
  font-weight: 700;
  color: var(--vp-c-text-2);
  margin-bottom: 0.45rem;
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.diagram-body-content {
  font-size: 0.88rem;
  line-height: 1.65;
  color: var(--vp-c-text-2);
}

.diagram-body-content :deep(ul) {
  margin: 0;
  padding-left: 1.2rem;
}

.diagram-body-content :deep(li) {
  margin: 0.35rem 0;
}

.diagram-body-content :deep(p) {
  margin: 0.35rem 0;
}

.diagram-body-content :deep(strong) {
  color: var(--vp-c-text-1);
}

.diagram-body-content :deep(code) {
  font-size: 0.83rem;
}
</style>
