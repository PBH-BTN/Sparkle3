<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { IconRefresh, IconSave } from '@arco-design/web-vue/es/icon'
import { adminApi } from '@/api/admin'
import type { TableStorage } from '@/api/adminTypes'
import { notifyRequestError } from '@/api/http'
import { errorMessage, useFormatters } from '@/utils/format'

const { t } = useI18n()
const { formatDate } = useFormatters()

const loading = ref(true)
const saving = ref(false)
const loadError = ref('')
const tableInfo = ref<TableStorage | null>(null)

const form = reactive({
  enabled: false,
  dropAfterDays: 180,
  scheduleHours: 24,
})

function applyTable(table: TableStorage) {
  tableInfo.value = table
  form.enabled = table.retentionPolicy.enabled
  form.dropAfterDays = Math.max(1, Math.round(table.retentionPolicy.afterDays ?? 180))
  form.scheduleHours = Math.max(1, Math.round(table.retentionPolicy.scheduleHours ?? 24))
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    applyTable(await adminApi.storageTable('public', 'ban_history'))
  } catch (error) {
    loadError.value = errorMessage(error, t('common.loadFailed'))
  } finally {
    loading.value = false
  }
}

async function save() {
  if (!tableInfo.value?.hypertable) return
  saving.value = true
  try {
    const updated = await adminApi.updateRetentionPolicy('public', 'ban_history', {
      enabled: form.enabled,
      dropAfterDays: form.dropAfterDays,
      scheduleHours: form.scheduleHours,
    })
    applyTable(updated)
    Message.success(t('admin.retentionRules.tsdbSaved'))
  } catch (error) {
    notifyRequestError(error, t('common.requestFailed'))
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <a-card class="surface-card" :title="t('admin.retentionRules.tsdbTitle')">
    <template #extra>
      <a-button size="small" :loading="loading" @click="load">
        <template #icon><IconRefresh /></template>
        {{ t('admin.common.refresh') }}
      </a-button>
    </template>

    <p class="section-description">
      {{ t('admin.retentionRules.tsdbDescription') }}
    </p>

    <a-spin :loading="loading" style="width: 100%">
      <a-alert v-if="loadError" type="error" show-icon>
        {{ loadError }}
      </a-alert>

      <a-alert
        v-else-if="tableInfo && !tableInfo.hypertable"
        type="info"
        show-icon
      >
        {{ t('admin.retentionRules.tsdbUnavailable') }}
      </a-alert>

      <a-form v-else-if="tableInfo" :model="form" layout="vertical" @submit="save">
        <div class="tsdb-grid">
          <a-form-item :label="t('admin.storage.enableRetentionPolicy')">
            <a-switch v-model="form.enabled" />
          </a-form-item>

          <a-form-item :label="t('admin.storage.dropAfterDays')">
            <a-input-number
              v-model="form.dropAfterDays"
              :min="1"
              :max="36500"
              :precision="0"
              :disabled="!form.enabled"
              class="tsdb-number"
            >
              <template #suffix>{{ t('admin.settings.days') }}</template>
            </a-input-number>
          </a-form-item>

          <a-form-item :label="t('admin.storage.scheduleHours')">
            <a-input-number
              v-model="form.scheduleHours"
              :min="1"
              :max="720"
              :precision="0"
              :disabled="!form.enabled"
              class="tsdb-number"
            >
              <template #suffix>{{ t('admin.retentionRules.units.hours') }}</template>
            </a-input-number>
          </a-form-item>
        </div>

        <div class="tsdb-footer">
          <div class="tsdb-status">
            <a-tag :color="tableInfo.retentionPolicy.enabled ? 'green' : 'gray'" size="small">
              {{
                tableInfo.retentionPolicy.enabled
                  ? tableInfo.retentionPolicy.after || t('duration.days', { count: Math.round(tableInfo.retentionPolicy.afterDays ?? 0) })
                  : t('admin.storage.noPolicy')
              }}
            </a-tag>
            <span v-if="tableInfo.retentionPolicy.nextStart" class="tsdb-next-run">
              {{ t('admin.retentionRules.tsdbNextRun', { time: formatDate(tableInfo.retentionPolicy.nextStart) }) }}
            </span>
          </div>
          <a-button type="primary" html-type="submit" :loading="saving">
            <template #icon><IconSave /></template>
            {{ t('admin.storage.saveRetention') }}
          </a-button>
        </div>
      </a-form>
    </a-spin>
  </a-card>
</template>

<style scoped>
.section-description {
  margin: -4px 0 16px;
  color: var(--color-text-3);
  font-size: 12px;
  line-height: 1.65;
}

.tsdb-grid {
  display: grid;
  grid-template-columns: minmax(120px, auto) repeat(2, minmax(0, 1fr));
  gap: 0 20px;
  align-items: start;
}

.tsdb-number {
  width: 100%;
}

.tsdb-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
}

.tsdb-status {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.tsdb-next-run {
  color: var(--color-text-3);
  font-size: 12px;
}

@media (max-width: 720px) {
  .tsdb-grid {
    grid-template-columns: 1fr;
  }
}
</style>
