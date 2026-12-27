<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { pluginRequest } from '@/api/pluginPage'

const frame = ref<HTMLIFrameElement>()
const frameHeight = ref<number>()
const route = useRoute()
const router = useRouter()
const { locale } = useI18n()
const base = computed(() => '/api/ui/plugins/' + encodeURIComponent(String(route.params.pluginId)))
const src = computed(() => base.value + '/assets/index.html?lang=' + locale.value
  + '&theme=' + (document.body.getAttribute('arco-theme') || 'light')
  + (route.params.page ? '#' + encodeURIComponent(String(route.params.page)) : ''))

async function receive(event: MessageEvent) {
  const target = frame.value?.contentWindow
  if (!target || event.origin !== location.origin || event.source !== target) return
  const { action, input, height } = event.data || {}
  if (action === 'resize' && typeof height === 'number' && Number.isFinite(height) && height > 0) {
    frameHeight.value = Math.ceil(height)
    return
  }
  if (action === 'navigate' && /^[a-z0-9-]+$/.test(input)) {
    await router.push({ name: 'plugin-page', params: { pluginId: route.params.pluginId, page: input } })
    return
  }
  await pluginRequest(target, String(route.params.pluginId), event)
}
onMounted(() => {
  window.addEventListener('message', receive)
  window.scrollTo(0, 0)
})
onBeforeUnmount(() => window.removeEventListener('message', receive))
</script>

<template>
  <iframe ref="frame" :src="src" :title="String(route.params.pluginId)" allowfullscreen scrolling="no"
    :style="{
      scrollMarginTop: '84px',
      width: '100%',
      height: frameHeight ? `${frameHeight}px` : 'calc(100dvh - 140px)',
      minHeight: 'calc(100dvh - 140px)',
      border: 0,
      display: 'block',
      overflow: 'hidden',
    }" />
</template>
