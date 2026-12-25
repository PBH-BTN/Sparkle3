<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconRefresh } from '@arco-design/web-vue/es/icon'
import { adminApi } from '@/api/admin'
import type { PluginListResponse, PluginMenuItem, PluginSummary } from '@/api/adminTypes'
import { useFormatters } from '@/utils/format'
import PageHeader from '@/components/PageHeader.vue'

const router = useRouter()
const { t, locale } = useI18n()
const { formatDate } = useFormatters()

const loading = ref(false)
const loadError = ref(false)
const data = ref<PluginListResponse | null>(null)

function menuLabel(item: PluginMenuItem): string {
  return locale.value === 'zh-CN' ? item.labelZh : item.labelEn
}

function stateColor(state: PluginSummary['state']): string {
  switch (state) {
    case 'ENABLED':
      return 'green'
    case 'FAILED':
      return 'red'
    case 'DISABLED':
      return 'gray'
    default:
      return 'arcoblue'
  }
}

function stateLabel(state: PluginSummary['state']): string {
  return t(`admin.plugins.states.${state}`)
}

function openPlugin(plugin: PluginSummary, menuId?: string) {
  const targetMenu = menuId ?? plugin.menus[0]?.id
  const path = targetMenu
    ? `/admin/plugins/${encodeURIComponent(plugin.id)}/${encodeURIComponent(targetMenu)}`
    : `/admin/plugins/${encodeURIComponent(plugin.id)}`
  void router.push(path)
}

async function load() {
  loading.value = true
  loadError.value = false
  try {
    data.value = await adminApi.plugins()
    window.dispatchEvent(new CustomEvent('sparkle:plugins-updated', { detail: data.value }))
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page-stack">
    <PageHeader :title="t('admin.plugins.title')" :description="t('admin.plugins.description')">
      <template #actions>
        <a-button :loading="loading" @click="load">
          <template #icon><IconRefresh /></template>
          {{ t('common.refresh') }}
        </a-button>
      </template>
    </PageHeader>

    <a-card v-if="data" class="surface-card">
      <a-descriptions :column="{ xs: 1, sm: 3 }" size="medium">
        <a-descriptions-item :label="t('admin.plugins.loaderStatus')">
          <a-tag :color="data.enabled ? 'green' : 'gray'">
            {{ data.enabled ? t('admin.plugins.enabled') : t('admin.plugins.disabled') }}
          </a-tag>
        </a-descriptions-item>
        <a-descriptions-item :label="t('admin.plugins.installedCount')">
          {{ data.plugins.length }}
        </a-descriptions-item>
        <a-descriptions-item :label="t('admin.plugins.directory')">
          <code>{{ data.directory }}</code>
        </a-descriptions-item>
      </a-descriptions>
    </a-card>

    <a-card class="surface-card">
      <a-result v-if="loadError" status="error" :title="t('admin.plugins.loadFailed')">
        <template #extra>
          <a-button type="primary" @click="load">{{ t('common.retry') }}</a-button>
        </template>
      </a-result>

      <a-empty v-else-if="!loading && (!data || data.plugins.length === 0)" :description="t('admin.plugins.empty')" />

      <a-table
        v-else
        :data="data?.plugins ?? []"
        row-key="id"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: 860 }"
      >
        <template #columns>
          <a-table-column :title="t('admin.plugins.columns.plugin')" :width="260">
            <template #cell="{ record }">
              <div class="plugin-title">
                <strong>{{ record.name }}</strong>
                <span class="plugin-id">{{ record.id }}</span>
              </div>
              <div v-if="record.description" class="plugin-desc">{{ record.description }}</div>
            </template>
          </a-table-column>

          <a-table-column :title="t('admin.plugins.columns.version')" :width="140">
            <template #cell="{ record }">
              <div>v{{ record.version }}</div>
              <div v-if="record.author" class="plugin-meta">{{ record.author }}</div>
            </template>
          </a-table-column>

          <a-table-column :title="t('admin.plugins.columns.state')" :width="130">
            <template #cell="{ record }">
              <a-tag :color="stateColor(record.state)">{{ stateLabel(record.state) }}</a-tag>
            </template>
          </a-table-column>

          <a-table-column :title="t('admin.plugins.columns.loadedAt')" :width="180">
            <template #cell="{ record }">
              {{ record.loadedAt ? formatDate(record.loadedAt) : '-' }}
            </template>
          </a-table-column>

          <a-table-column :title="t('admin.plugins.columns.actions')">
            <template #cell="{ record }">
              <div v-if="record.state === 'FAILED' && record.errorMessage" class="plugin-error">
                {{ record.errorMessage }}
              </div>
              <a-space v-else-if="record.state === 'ENABLED' && record.hasUi" wrap>
                <a-button
                  v-for="item in record.menus"
                  :key="item.id"
                  size="small"
                  type="outline"
                  @click="openPlugin(record, item.id)"
                >
                  {{ menuLabel(item) }}
                </a-button>
                <a-button
                  v-if="record.menus.length === 0"
                  size="small"
                  type="primary"
                  @click="openPlugin(record)"
                >
                  {{ t('admin.plugins.openPage') }}
                </a-button>
              </a-space>
              <span v-else class="plugin-meta">{{ t('admin.plugins.noUi') }}</span>
            </template>
          </a-table-column>
        </template>
      </a-table>
    </a-card>
  </div>
</template>

<style scoped>
.plugin-title {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.plugin-id {
  font-size: 12px;
  color: var(--color-text-3);
  font-family: var(--font-mono, monospace);
}
.plugin-desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--color-text-2);
}
.plugin-meta {
  font-size: 12px;
  color: var(--color-text-3);
}
.plugin-error {
  font-size: 12px;
  color: rgb(var(--danger-6));
  word-break: break-word;
}
</style>
