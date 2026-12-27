<script setup lang="ts">
import { pluginRequest } from '@/api/pluginPage'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { adminApi } from '@/api/admin'
import type { PluginSummary } from '@/api/adminTypes'

const route = useRoute()
const router = useRouter()
const { t, locale } = useI18n()

const loading = ref(true)
const errorState = ref<'not_found' | 'disabled' | 'no_ui' | 'error' | null>(null)
const plugin = ref<PluginSummary | null>(null)
const frameRef = ref<HTMLIFrameElement>()
const frameHeight = ref(720)

const pluginId = computed(() => String(route.params.pluginId ?? ''))
const pageId = computed(() => {
  const param = route.params.pageId
  if (typeof param === 'string' && param.length > 0) return param
  return plugin.value?.menus[0]?.id ?? 'overview'
})

const iframeSrc = computed(() => {
  if (!plugin.value || !plugin.value.hasUi || plugin.value.state !== 'ENABLED') return ''
  const id = encodeURIComponent(plugin.value.id)
  const page = encodeURIComponent(pageId.value)
  return `/api/admin/plugins/${id}/assets/index.html#/${page}`
})

function currentTheme(): 'dark' | 'light' {
  return document.body.getAttribute('arco-theme') === 'dark' ? 'dark' : 'light'
}

function syncContextToFrame() {
  const win = frameRef.value?.contentWindow
  if (!win || !plugin.value) return
  win.postMessage(
    {
      type: 'sparkle:plugin:context',
      pluginId: plugin.value.id,
      pageId: pageId.value,
      locale: locale.value,
      theme: currentTheme(),
      apiBase: `/api/admin/plugins/${encodeURIComponent(plugin.value.id)}/api`,
    },
    window.location.origin,
  )
}

function handleMessage(event: MessageEvent) {
  if (event.origin !== window.location.origin) return
  if (event.source !== frameRef.value?.contentWindow) return
  if (frameRef.value?.contentWindow && event.data?.type === 'sparkle:plugin:action') {
    void pluginRequest(frameRef.value.contentWindow, pluginId.value, event)
    return
  }
  const payload = event.data as Record<string, unknown> | null
  if (!payload || typeof payload !== 'object') return

  if (payload.type === 'sparkle:plugin:resize' && typeof payload.height === 'number') {
    frameHeight.value = Math.max(480, Math.min(8000, Math.ceil(payload.height) + 16))
  } else if (payload.type === 'sparkle:plugin:navigate' && typeof payload.pageId === 'string' && plugin.value) {
    const nextPath = `/admin/plugins/${encodeURIComponent(plugin.value.id)}/${encodeURIComponent(payload.pageId)}`
    if (route.path !== nextPath) {
      void router.push(nextPath)
    }
  } else if (payload.type === 'sparkle:plugin:ready') {
    syncContextToFrame()
  }
}

let themeObserver: MutationObserver | undefined

async function loadPlugin() {
  loading.value = true
  errorState.value = null
  plugin.value = null
  frameHeight.value = 720
  try {
    const info = await adminApi.plugin(pluginId.value)
    plugin.value = info
    if (info.state !== 'ENABLED') {
      errorState.value = 'disabled'
    } else if (!info.hasUi) {
      errorState.value = 'no_ui'
    }
  } catch {
    errorState.value = 'not_found'
  } finally {
    loading.value = false
  }
}

watch(pluginId, () => {
  void loadPlugin()
}, { immediate: true })

watch([pageId, locale], () => {
  syncContextToFrame()
})

onMounted(() => {
  window.addEventListener('message', handleMessage)
  themeObserver = new MutationObserver(() => syncContextToFrame())
  themeObserver.observe(document.body, { attributes: true, attributeFilter: ['arco-theme'] })
})

onBeforeUnmount(() => {
  window.removeEventListener('message', handleMessage)
  themeObserver?.disconnect()
})
</script>

<template>
  <div class="plugin-host">
    <a-spin v-if="loading" class="plugin-loading" dot />
    <a-card v-else-if="errorState" class="surface-card">
      <a-result
        :status="errorState === 'not_found' ? '404' : 'warning'"
        :title="t(`admin.plugins.hostError.${errorState}`)"
        :subtitle="plugin?.errorMessage || undefined"
      >
        <template #extra>
          <a-button type="primary" @click="router.push('/admin/plugins')">
            {{ t('admin.plugins.backToOverview') }}
          </a-button>
        </template>
      </a-result>
    </a-card>
    <iframe
      v-else-if="iframeSrc"
      ref="frameRef"
      class="plugin-frame"
      :src="iframeSrc"
      :style="{ minHeight: `${frameHeight}px`, height: `${frameHeight}px` }"
      :title="plugin?.name || pluginId"
      @load="syncContextToFrame"
    />
  </div>
</template>

<style scoped>
.plugin-host {
  width: 100%;
  min-width: 0;
}
.plugin-loading {
  display: flex;
  justify-content: center;
  padding: 64px 0;
}
.plugin-frame {
  width: 100%;
  border: 0;
  border-radius: var(--app-radius);
  display: block;
  background: transparent;
}
</style>
