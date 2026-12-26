import { defineComponent, h, nextTick, onBeforeUnmount, onMounted, watch } from 'vue'
import DefaultTheme from 'vitepress/theme'
import { useRoute } from 'vitepress'
import type { Theme } from 'vitepress'
import PhotoSwipeLightbox from 'photoswipe/lightbox'
import 'photoswipe/style.css'
import DiagramSlot from './components/DiagramSlot.vue'
import ArticleFooterCard from './components/ArticleFooterCard.vue'
import GiscusComments from './components/GiscusComments.vue'
import './custom.css'

const LayoutWithPhotoSwipe = defineComponent({
  name: 'LayoutWithPhotoSwipe',
  setup() {
    const route = useRoute()
    let lightbox: PhotoSwipeLightbox | null = null

    function initLightbox() {
      lightbox?.destroy()
      lightbox = new PhotoSwipeLightbox({
        gallery: '.vp-doc',
        children: 'a.diagram-img-frame',
        pswpModule: () => import('photoswipe'),
        wheelToZoom: true,
        bgOpacity: 0.9,
        padding: { top: 44, bottom: 56, left: 24, right: 24 },
      })

      lightbox.on('uiRegister', () => {
        lightbox?.pswp?.ui?.registerElement({
          name: 'custom-caption',
          order: 9,
          isButton: false,
          appendTo: 'root',
          html: '',
          onInit: (el, pswp) => {
            el.className = 'pswp__custom-caption'
            pswp.on('change', () => {
              const currEl = pswp.currSlide?.data?.element as HTMLElement | undefined
              el.textContent = currEl?.getAttribute('data-pswp-caption') || ''
            })
          },
        })
      })

      lightbox.init()
    }

    onMounted(() => {
      initLightbox()
    })

    watch(
      () => route.path,
      async () => {
        await nextTick()
        initLightbox()
      },
    )

    onBeforeUnmount(() => {
      lightbox?.destroy()
      lightbox = null
    })

    return () =>
      h(DefaultTheme.Layout, null, {
        'doc-after': () => [h(ArticleFooterCard), h(GiscusComments)],
      })
  },
})

export default {
  extends: DefaultTheme,
  Layout: LayoutWithPhotoSwipe,
  enhanceApp({ app }) {
    app.component('DiagramSlot', DiagramSlot)
  },
} satisfies Theme
