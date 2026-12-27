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
  if (action === 'viewport') {
    sendViewport()
    return
  }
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
function sendViewport() {
  const target = frame.value?.contentWindow
  if (!target) return
  const top = frame.value?.getBoundingClientRect().top ?? 110
  const available = Math.max(520, Math.floor(window.innerHeight - Math.max(0, top) - 16))
  target.postMessage({ type: 'sparkle:plugin:viewport', height: available }, location.origin)
}
onMounted(() => {
  window.addEventListener('message', receive)
  window.addEventListener('resize', sendViewport)
  window.scrollTo(0, 0)
  sendViewport()
})
onBeforeUnmount(() => {
  window.removeEventListener('message', receive)
  window.removeEventListener('resize', sendViewport)
})
</script>

<template>
  <iframe ref="frame" :src="src" :title="String(route.params.pluginId)" allowfullscreen scrolling="no"
    @load="sendViewport"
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
