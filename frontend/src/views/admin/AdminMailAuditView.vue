<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message, type TableColumnData } from '@arco-design/web-vue'
import { IconRefresh } from '@arco-design/web-vue/es/icon'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { MailAuditEntry, MailAuditSettings } from '@/api/adminTypes'
import PageHeader from '@/components/PageHeader.vue'
import TablePager from '@/components/TablePager.vue'
import { useFormatters } from '@/utils/format'

const { t } = useI18n()
const { formatDate } = useFormatters()
const settings = ref<MailAuditSettings>()
const settingsLoading = ref(false)
const saving = ref(false)
const savedSettings = ref<MailAuditSettings>()
const records = ref<MailAuditEntry[]>([])
const recordsLoading = ref(false)
const recordsFailed = ref(false)
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)

const changed = computed(() => settings.value?.enabled !== savedSettings.value?.enabled
  || settings.value?.bccAddress.trim() !== savedSettings.value?.bccAddress)
const columns = computed<TableColumnData[]>(() => [
  { title: t('admin.mailAudit.sentAt'), slotName: 'sentAt', width: 180 },
  { title: t('admin.mailAudit.sender'), dataIndex: 'fromAddress', width: 220, ellipsis: true, tooltip: true },
  { title: t('admin.mailAudit.recipient'), dataIndex: 'recipientAddress', width: 220, ellipsis: true, tooltip: true },
  { title: t('admin.mailAudit.subject'), dataIndex: 'subject', width: 260, ellipsis: true, tooltip: true },
  { title: t('admin.mailAudit.bcc'), slotName: 'blindCopied', width: 120 },
])

function setSettings(value: MailAuditSettings) {
  settings.value = { ...value }
  savedSettings.value = value
}

async function loadSettings() {
  settingsLoading.value = true
  try {
    setSettings(await adminApi.mailAuditSettings())
  } catch {
    settings.value = undefined
  } finally {
    settingsLoading.value = false
  }
}

async function save() {
  if (!settings.value || saving.value || !changed.value) return
  const bccAddress = settings.value.bccAddress.trim()
  saving.value = true
  try {
    setSettings(await adminApi.updateMailAuditSettings({ enabled: settings.value.enabled, bccAddress }))
    Message.success(t('admin.mailAudit.saved'))
  } catch (error) {
    Message.error(t(error instanceof ApiError && error.status === 400
      ? 'admin.mailAudit.invalidBcc' : 'admin.mailAudit.saveFailed'))
  } finally {
    saving.value = false
  }
}

async function loadRecords(nextPage = page.value, size = pageSize.value) {
  if (recordsLoading.value) return
  recordsLoading.value = true
  recordsFailed.value = false
  try {
    const response = await adminApi.mailAudit(nextPage, size)
    records.value = response.records
    total.value = response.total
    page.value = response.current
    pageSize.value = response.size
  } catch {
    recordsFailed.value = true
  } finally {
    recordsLoading.value = false
  }
}

onMounted(() => {
  void loadSettings()
  void loadRecords()
})
</script>

<template>
  <div class="page-stack">
    <PageHeader :title="t('admin.organization.pages.mail-audit')" :description="t('admin.mailAudit.description')" />

    <a-card class="surface-card" :title="t('admin.mailAudit.settings')" :loading="settingsLoading">
      <a-form v-if="settings" :model="settings" layout="vertical" :disabled="saving" @submit-success="save">
        <a-form-item field="enabled" :label="t('admin.mailAudit.enabled')">
          <a-switch v-model="settings.enabled" :aria-label="t('admin.mailAudit.enabled')" />
        </a-form-item>
        <a-form-item field="bccAddress" :label="t('admin.mailAudit.bccAddress')" :extra="t('admin.mailAudit.bccHelp')">
          <a-input
            v-model="settings.bccAddress"
            :input-attrs="{ 'aria-label': t('admin.mailAudit.bccAddress'), autocomplete: 'off' }"
            :max-length="320"
            class="bcc-input"
          />
        </a-form-item>
        <a-button html-type="submit" type="primary" :disabled="!changed" :loading="saving">
          {{ t('common.save') }}
        </a-button>
      </a-form>
      <a-space v-else-if="!settingsLoading" wrap>
        <span>{{ t('common.loadFailed') }}</span>
        <a-button @click="loadSettings">{{ t('admin.common.refresh') }}</a-button>
      </a-space>
    </a-card>

    <a-card class="surface-card table-card" :title="t('admin.mailAudit.records')">
      <template #extra>
        <a-button :loading="recordsLoading" @click="loadRecords()">
          <template #icon><IconRefresh /></template>
          {{ t('admin.common.refresh') }}
        </a-button>
      </template>
      <a-alert v-if="recordsFailed" type="error">{{ t('common.loadFailed') }}</a-alert>
      <a-table
        :columns="columns"
        :data="records"
        :loading="recordsLoading"
        :pagination="false"
        :scroll="{ x: 1000 }"
        row-key="id"
      >
        <template #sentAt="{ record }">{{ formatDate(record.sentAt) }}</template>
        <template #blindCopied="{ record }">
          {{ t(record.blindCopied ? 'admin.mailAudit.copied' : 'common.notAvailable') }}
        </template>
        <template #empty><a-empty v-if="!recordsFailed" :description="t('admin.mailAudit.empty')" /></template>
      </a-table>
      <TablePager
        :current="page"
        :page-size="pageSize"
        :total="total"
        :records-length="records.length"
        @change="loadRecords($event)"
        @page-size-change="loadRecords(1, $event)"
      />
    </a-card>
  </div>
</template>

<style scoped>
.bcc-input {
  width: 100%;
  max-width: 360px;
}
</style>
