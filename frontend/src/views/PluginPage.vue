<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { pluginRequest } from '@/api/pluginPage'

const frame = ref<HTMLIFrameElement>()
const frameHeight = ref<number>()
const route = useRoute()
const router = useRouter()
const { locale } = useI18n()
const base = computed(() => '/api/ui/plugins/' + encodeURIComponent(String(route.params.pluginId)))
const initialTheme = document.body.getAttribute('arco-theme') || 'light'
const src = computed(() => base.value + '/assets/index.html?lang=' + locale.value
  + '&theme=' + initialTheme
  + (route.params.page ? '#' + encodeURIComponent(String(route.params.page)) : ''))

function sendContext() {
  const target = frame.value?.contentWindow
  if (!target) return
  target.postMessage(
    {
      type: 'sparkle:plugin:context',
      theme: document.body.getAttribute('arco-theme') || 'light',
      locale: locale.value,
    },
    location.origin,
  )
}

function sendViewport() {
  const target = frame.value?.contentWindow
  if (!target) return
  const top = frame.value?.getBoundingClientRect().top ?? 110
  const available = Math.max(520, Math.floor(window.innerHeight - Math.max(0, top) - 16))
  target.postMessage({ type: 'sparkle:plugin:viewport', height: available }, location.origin)
}

function onFrameLoad() {
  sendContext()
  sendViewport()
}

async function receive(event: MessageEvent) {
  const target = frame.value?.contentWindow
  if (!target || event.origin !== location.origin || event.source !== target) return
  const { action, input, height } = event.data || {}
  if (action === 'viewport') {
    sendContext()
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

let themeObserver: MutationObserver | undefined
watch(locale, sendContext)

onMounted(() => {
  window.addEventListener('message', receive)
  window.addEventListener('resize', sendViewport)
  themeObserver = new MutationObserver(sendContext)
  themeObserver.observe(document.body, { attributes: true, attributeFilter: ['arco-theme'] })
  window.scrollTo(0, 0)
  sendContext()
  sendViewport()
})
onBeforeUnmount(() => {
  window.removeEventListener('message', receive)
  window.removeEventListener('resize', sendViewport)
  themeObserver?.disconnect()
})
</script>

<template>
  <iframe ref="frame" :src="src" :title="String(route.params.pluginId)" allowfullscreen scrolling="no"
    @load="onFrameLoad"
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
