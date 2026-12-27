<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { request, ApiError } from '@/api/http'

const frame = ref<HTMLIFrameElement>()
const route = useRoute()
const router = useRouter()
const { locale } = useI18n()
const base = computed(() => '/api/ui/plugins/' + encodeURIComponent(String(route.params.pluginId)))
const src = computed(() => base.value + '/assets/index.html?lang=' + locale.value
  + '&theme=' + (document.body.getAttribute('arco-theme') || 'light')
  + '#' + encodeURIComponent(String(route.params.page || '')))

async function receive(event: MessageEvent) {
  const target = frame.value?.contentWindow
  if (!target || event.origin !== location.origin || event.source !== target) return
  const { action, input, id } = event.data || {}
  if (action === 'navigate' && /^[a-z0-9-]+$/.test(input)) {
    await router.push({ name: 'plugin-page', params: { pluginId: route.params.pluginId, page: input } })
    return
  }
  if (!Number.isSafeInteger(id) || !/^[a-zA-Z0-9-]+$/.test(action)) return
  try {
    const result = await request(base.value + '/actions/' + action,
      { method: 'POST', body: JSON.stringify(input) }, { notifyOnError: false })
    target.postMessage({ id, result }, location.origin)
  } catch (error) {
    target.postMessage({ id, error: error instanceof ApiError ? error.status || 500 : 500 }, location.origin)
  }
}
onMounted(() => window.addEventListener('message', receive))
onBeforeUnmount(() => window.removeEventListener('message', receive))
</script>

<template>
  <iframe ref="frame" :src="src" :title="String(route.params.pluginId)" allowfullscreen
    style="width:100%;height:calc(100dvh - 90px);border:0;display:block" />
</template>
