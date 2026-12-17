<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { Message, Modal, type TableColumnData } from '@arco-design/web-vue'
import {
  IconDelete,
  IconEdit,
  IconEye,
  IconPlus,
  IconRefresh,
  IconSchedule,
  IconSettings,
} from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import { adminApi } from '@/api/admin'
import type {
  GeoIpPermissiveEntry,
  GeoIpPermissiveInput,
  GeoIpPermissiveStatus,
} from '@/api/adminTypes'
import { errorMessage, useFormatters } from '@/utils/format'

const { t } = useI18n()
const router = useRouter()
const { formatDate, formatDuration, formatNumber } = useFormatters()

const loading = ref(true)
const saving = ref(false)
const refreshing = ref(false)
const togglingModule = ref(false)
const togglingDelivery = ref(false)
const entries = ref<GeoIpPermissiveEntry[]>([])
const status = ref<GeoIpPermissiveStatus | null>(null)
const editorVisible = ref(false)
const previewVisible = ref(false)
const previewLoading = ref(false)
const generatedContent = ref('')
const editingId = ref<number | null>(null)
const form = reactive<GeoIpPermissiveInput>({
  countryCode: 'CN',
  province: '',
  city: '',
  enabled: true,
})
let pollTimer: number | undefined

const columns = computed<TableColumnData[]>(() => [
  {
    title: t('admin.geoIpPermissive.location'),
    dataIndex: 'countryCode',
    slotName: 'location',
    width: 260,
  },
  {
    title: t('admin.geoIpPermissive.enabled'),
    dataIndex: 'enabled',
    slotName: 'enabled',
    width: 110,
  },
  {
    title: t('admin.geoIpPermissive.ipv4Count'),
    dataIndex: 'ipv4Count',
    slotName: 'ipv4Count',
    width: 130,
  },
  {
    title: t('admin.geoIpPermissive.ipv6Count'),
    dataIndex: 'ipv6Count',
    slotName: 'ipv6Count',
    width: 130,
  },
  {
    title: t('admin.geoIpPermissive.lastGeneratedAt'),
    dataIndex: 'lastGeneratedAt',
    slotName: 'lastGeneratedAt',
    width: 190,
  },
  {
    title: t('admin.geoIpPermissive.actions'),
    slotName: 'actions',
    width: 240,
  },
])

function formatLocationLabel(entry: GeoIpPermissiveEntry) {
  const parts = [entry.countryCode]
  if (entry.province) parts.push(entry.province)
  if (entry.city) parts.push(entry.city)
  return parts.join(' / ')
}

async function load() {
  loading.value = true
  try {
    const [entryList, generationStatus] = await Promise.all([
      adminApi.geoIpPermissive(),
      adminApi.geoIpPermissiveStatus(),
    ])
    entries.value = entryList
    status.value = generationStatus
    if (generationStatus.running) schedulePoll()
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  } finally {
    loading.value = false
  }
}

async function loadStatus() {
  try {
    status.value = await adminApi.geoIpPermissiveStatus()
    if (status.value.running) {
      schedulePoll()
    } else {
      entries.value = await adminApi.geoIpPermissive()
    }
  } catch {
    // Keep the last status visible while the backend is temporarily unavailable.
  }
}

function schedulePoll() {
  window.clearTimeout(pollTimer)
  pollTimer = window.setTimeout(loadStatus, 1800)
}

async function toggleDelivery(value: string | number | boolean) {
  const next = Boolean(value)
  togglingDelivery.value = true
  try {
    status.value = await adminApi.updateGeoIpPermissiveToggles({
      deliveryEnabled: next,
    })
    Message.success(
      next
        ? t('admin.geoIpPermissive.deliveryEnabledNotice')
        : t('admin.geoIpPermissive.deliveryDisabledNotice'),
    )
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
    await loadStatus()
  } finally {
    togglingDelivery.value = false
  }
}

async function toggleModule(value: string | number | boolean) {
  const next = Boolean(value)
  togglingModule.value = true
  try {
    status.value = await adminApi.updateGeoIpPermissiveToggles({
      moduleEnabled: next,
    })
    Message.success(
      next
        ? t('admin.geoIpPermissive.moduleEnabledNotice')
        : t('admin.geoIpPermissive.moduleDisabledNotice'),
    )
    if (next) schedulePoll()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
    await loadStatus()
  } finally {
    togglingModule.value = false
  }
}

function openCreate() {
  editingId.value = null
  form.countryCode = 'CN'
  form.province = ''
  form.city = ''
  form.enabled = true
  editorVisible.value = true
}

function openEdit(entry: GeoIpPermissiveEntry) {
  editingId.value = entry.id
  form.countryCode = entry.countryCode
  form.province = entry.province
  form.city = entry.city
  form.enabled = entry.enabled
  editorVisible.value = true
}

async function save() {
  if (!form.countryCode.trim()) {
    Message.warning(t('admin.geoIpPermissive.required'))
    return
  }
  saving.value = true
  try {
    const payload: GeoIpPermissiveInput = {
      countryCode: form.countryCode.trim().toUpperCase(),
      province: form.province.trim(),
      city: form.city.trim(),
      enabled: form.enabled,
    }
    if (editingId.value == null) {
      await adminApi.createGeoIpPermissiveEntry(payload)
    } else {
      await adminApi.updateGeoIpPermissiveEntry(editingId.value, payload)
    }
    editorVisible.value = false
    Message.success(t('admin.geoIpPermissive.saved'))
    await load()
    schedulePoll()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    saving.value = false
  }
}

async function toggleEnabled(entry: GeoIpPermissiveEntry, value: string | number | boolean) {
  try {
    await adminApi.updateGeoIpPermissiveEntry(entry.id, {
      countryCode: entry.countryCode,
      province: entry.province,
      city: entry.city,
      enabled: Boolean(value),
    })
    Message.success(t('admin.geoIpPermissive.saved'))
    await load()
    schedulePoll()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
    await load()
  }
}

function remove(entry: GeoIpPermissiveEntry) {
  Modal.confirm({
    title: t('admin.geoIpPermissive.deleteTitle'),
    content: t('admin.geoIpPermissive.deleteConfirm', {
      location: formatLocationLabel(entry),
    }),
    okButtonProps: { status: 'danger' },
    async onOk() {
      try {
        await adminApi.deleteGeoIpPermissiveEntry(entry.id)
        Message.success(t('admin.geoIpPermissive.deleted'))
        await load()
        schedulePoll()
      } catch (error) {
        Message.error(errorMessage(error, t('common.requestFailed')))
        throw error
      }
    },
  })
}

async function preview(entry: GeoIpPermissiveEntry) {
  previewVisible.value = true
  previewLoading.value = true
  generatedContent.value = ''
  try {
    const response = await adminApi.generatedGeoIpPermissiveContent(entry.id)
    generatedContent.value = response.content
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  } finally {
    previewLoading.value = false
  }
}

async function refreshNow() {
  refreshing.value = true
  try {
    status.value = await adminApi.refreshGeoIpPermissive()
    Message.success(t('admin.geoIpPermissive.refreshStarted'))
    schedulePoll()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    refreshing.value = false
  }
}

onMounted(load)
onBeforeUnmount(() => window.clearTimeout(pollTimer))
</script>

<template>
  <div class="page-stack geoip-permissive-page">
    <PageHeader
      :title="t('admin.geoIpPermissive.title')"
      :description="t('admin.geoIpPermissive.description')"
    >
      <template #actions>
        <a-button
          @click="router.push({ path: '/admin/tasks', query: { module: 'geoip-permissive' } })"
        >
          <template #icon><IconSchedule /></template>
          {{ t('admin.organization.taskSettings') }}
        </a-button>
        <a-button @click="router.push('/admin/btn/rule-delivery')">
          <template #icon><IconSettings /></template>
          {{ t('admin.organization.pages.rule-delivery') }}
        </a-button>
        <a-button type="primary" @click="openCreate">
          <template #icon><IconPlus /></template>
          {{ t('admin.geoIpPermissive.create') }}
        </a-button>
        <a-button
          :loading="refreshing || status?.running"
          :disabled="!status?.moduleEnabled"
          @click="refreshNow"
        >
          <template #icon><IconRefresh /></template>
          {{ t('admin.geoIpPermissive.regenerate') }}
        </a-button>
      </template>
    </PageHeader>

    <a-card class="surface-card">
      <div class="switches-grid">
        <div class="switch-item">
          <div class="switch-meta">
            <div class="switch-heading">
              <strong>{{ t('admin.geoIpPermissive.deliverySwitch') }}</strong>
              <a-tag :color="status?.deliveryEnabled ? 'green' : 'gray'" size="small">
                {{
                  status?.deliveryEnabled
                    ? t('admin.common.enabled')
                    : t('admin.common.disabled')
                }}
              </a-tag>
            </div>
            <p>{{ t('admin.geoIpPermissive.deliverySwitchHelp') }}</p>
          </div>
          <a-switch
            :model-value="Boolean(status?.deliveryEnabled)"
            :loading="togglingDelivery"
            :disabled="loading"
            @change="toggleDelivery"
          />
        </div>

        <div class="switch-item">
          <div class="switch-meta">
            <div class="switch-heading">
              <strong>{{ t('admin.geoIpPermissive.moduleSwitch') }}</strong>
              <a-tag :color="status?.moduleEnabled ? 'green' : 'gray'" size="small">
                {{
                  status?.moduleEnabled
                    ? t('admin.common.enabled')
                    : t('admin.common.disabled')
                }}
              </a-tag>
            </div>
            <p>{{ t('admin.geoIpPermissive.moduleSwitchHelp') }}</p>
          </div>
          <a-switch
            :model-value="Boolean(status?.moduleEnabled)"
            :loading="togglingModule"
            :disabled="loading"
            @change="toggleModule"
          />
        </div>
      </div>
    </a-card>

    <a-alert type="info" show-icon>
      {{ t('admin.geoIpPermissive.generationHint') }}
    </a-alert>

    <a-card class="surface-card">
      <div class="status-row">
        <a-tag :color="status?.running ? 'arcoblue' : 'green'">
          {{
            status?.running
              ? t('admin.geoIpPermissive.generating')
              : t('admin.geoIpPermissive.idle')
          }}
        </a-tag>
        <span>
          {{ t('admin.geoIpPermissive.enabledEntries') }}:
          {{ formatNumber(status?.enabledEntries) }}
        </span>
        <span>
          {{ t('admin.geoIpPermissive.ipv4Total') }}:
          {{ formatNumber(status?.ipv4Count) }}
        </span>
        <span>
          {{ t('admin.geoIpPermissive.ipv6Total') }}:
          {{ formatNumber(status?.ipv6Count) }}
        </span>
        <span>
          {{ t('admin.geoIpPermissive.lastFinished') }}:
          {{ formatDate(status?.lastFinishedAt) }}
        </span>
        <span>
          {{ t('admin.geoIpPermissive.duration') }}:
          {{ formatDuration(status?.lastDurationMs) }}
        </span>
      </div>
      <a-alert v-if="status?.lastError" type="error" show-icon class="status-error">
        {{ status.lastError }}
      </a-alert>
    </a-card>

    <a-spin :loading="loading" class="table-spin">
      <a-card class="surface-card table-card">
        <a-table
          :columns="columns"
          :data="entries"
          :pagination="false"
          :scroll="{ x: 1060 }"
          row-key="id"
          size="small"
          stripe
        >
          <template #empty><a-empty :description="t('common.noData')" /></template>
          <template #location="{ record }">
            <div class="location-cell">
              <a-tag color="arcoblue">{{ record.countryCode }}</a-tag>
              <strong>{{ record.province || t('admin.geoIpPermissive.allSubdivisions') }}</strong>
              <span>/</span>
              <span>{{ record.city || t('admin.geoIpPermissive.allCities') }}</span>
            </div>
          </template>
          <template #enabled="{ record }">
            <a-switch
              :model-value="record.enabled"
              @change="(value) => toggleEnabled(record, value)"
            />
          </template>
          <template #ipv4Count="{ record }">
            {{ formatNumber(record.ipv4Count) }}
          </template>
          <template #ipv6Count="{ record }">
            {{ formatNumber(record.ipv6Count) }}
          </template>
          <template #lastGeneratedAt="{ record }">
            {{ formatDate(record.lastGeneratedAt) }}
          </template>
          <template #actions="{ record }">
            <a-space>
              <a-button size="small" type="text" @click="preview(record)">
                <template #icon><IconEye /></template>
                {{ t('admin.geoIpPermissive.preview') }}
              </a-button>
              <a-button size="small" type="text" @click="openEdit(record)">
                <template #icon><IconEdit /></template>
                {{ t('admin.common.edit') }}
              </a-button>
              <a-button size="small" type="text" status="danger" @click="remove(record)">
                <template #icon><IconDelete /></template>
                {{ t('admin.common.delete') }}
              </a-button>
            </a-space>
          </template>
        </a-table>
      </a-card>
    </a-spin>

    <a-modal
      v-model:visible="editorVisible"
      :title="
        editingId == null
          ? t('admin.geoIpPermissive.createTitle')
          : t('admin.geoIpPermissive.editTitle')
      "
      :confirm-loading="saving"
      @ok="save"
    >
      <a-form :model="form" layout="vertical">
        <a-row :gutter="[12, 0]">
          <a-col :span="7">
            <a-form-item :label="t('admin.geoIpPermissive.countryCode')" required>
              <a-input v-model="form.countryCode" maxlength="2" />
            </a-form-item>
          </a-col>
          <a-col :span="17">
            <a-form-item :label="t('admin.geoIpPermissive.province')">
              <a-input
                v-model="form.province"
                maxlength="100"
                :placeholder="t('admin.geoIpPermissive.provincePlaceholder')"
              />
            </a-form-item>
          </a-col>
        </a-row>
        <a-form-item :label="t('admin.geoIpPermissive.city')">
          <a-input
            v-model="form.city"
            maxlength="100"
            :placeholder="t('admin.geoIpPermissive.cityPlaceholder')"
          />
          <template #extra>{{ t('admin.geoIpPermissive.optionalLocationHint') }}</template>
        </a-form-item>
        <a-form-item>
          <a-checkbox v-model="form.enabled">
            {{ t('admin.geoIpPermissive.enabled') }}
          </a-checkbox>
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal
      v-model:visible="previewVisible"
      :title="t('admin.geoIpPermissive.previewTitle')"
      :footer="false"
      width="min(900px, 92vw)"
    >
      <a-spin :loading="previewLoading" class="preview-spin">
        <pre class="generated-content">{{ generatedContent || t('admin.geoIpPermissive.emptyContent') }}</pre>
      </a-spin>
    </a-modal>
  </div>
</template>

<style scoped>
.geoip-permissive-page {
  width: 100%;
  min-width: 0;
}

.switches-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 24px;
}

.switch-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 14px;
  background: var(--color-fill-1);
  border: 1px solid var(--color-border-2);
  border-radius: var(--app-radius);
}

.switch-meta {
  min-width: 0;
}

.switch-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.switch-heading strong {
  color: var(--color-text-1);
  font-size: 14px;
}

.switch-meta p {
  margin: 6px 0 0;
  color: var(--color-text-3);
  font-size: 12px;
  line-height: 1.6;
}

.status-row {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 22px;
  align-items: center;
  color: var(--color-text-3);
  font-size: 12px;
}

.status-error {
  margin-top: 12px;
}

.table-spin,
.preview-spin {
  display: block;
  width: 100%;
}

.location-cell {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}

.location-cell strong {
  color: var(--color-text-1);
}

.generated-content {
  max-height: 62vh;
  padding: 14px;
  margin: 0;
  overflow: auto;
  color: var(--color-text-1);
  font-family: "JetBrains Mono", "Cascadia Code", Consolas, monospace;
  font-size: 12px;
  line-height: 1.65;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  background: var(--color-fill-1);
  border: 1px solid var(--color-border-2);
  border-radius: var(--app-radius);
}

@media (max-width: 980px) {
  .switches-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .status-row {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
