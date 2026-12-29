<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import type { TableColumnData } from '@arco-design/web-vue'
import {
  IconCheckCircle,
  IconDelete,
  IconEdit,
  IconEye,
  IconPlus,
  IconRefresh,
  IconSave,
  IconSend,
} from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import TablePager from '@/components/TablePager.vue'
import { adminApi } from '@/api/admin'
import type {
  AbuseIpDbBatch,
  AbuseIpDbBulkPreviewResponse,
  AbuseIpDbCategory,
  AbuseIpDbMetadata,
  AbuseIpDbPolicy,
  AbuseIpDbRecord,
  AbuseIpDbSettings,
  AbuseIpDbTemplate,
} from '@/api/adminTypes'
import { errorMessage, useFormatters } from '@/utils/format'

const { t } = useI18n()
const { formatDate } = useFormatters()

const activeTab = ref('settings')
const loading = ref(false)
const savingSettings = ref(false)
const testing = ref(false)
const metadata = ref<AbuseIpDbMetadata | null>(null)
const settings = ref<AbuseIpDbSettings | null>(null)
const templates = ref<AbuseIpDbTemplate[]>([])
const policies = ref<AbuseIpDbPolicy[]>([])
const batches = ref<AbuseIpDbBatch[]>([])
const batchPage = ref(1)
const batchSize = ref(20)
const batchTotal = ref(0)

const form = reactive({
  apiKey: '',
  clearApiKey: false,
  queryEnabled: true,
  maxAgeInDays: 90,
  cacheTtlSeconds: 3600,
  timeoutMs: 3000,
  reportEnabled: false,
  reportDryRun: true,
  reportCooldownHours: 24,
  reportExcludeAllowlist: true,
  autoSingleEnabled: false,
  autoSingleDailyCap: 200,
  autoBulkEnabled: false,
  autoBulkCron: '0 0 */6 * * *',
  quotaReserveThreshold: 50,
  defaultCategories: [19] as number[],
  defaultCommentTemplate: '',
})

const templateModalVisible = ref(false)
const editingTemplateId = ref<number | null>(null)
const templateForm = reactive({
  name: '',
  categories: [19] as number[],
  commentTemplate: '',
  sortOrder: 0,
})
const templatePreview = ref('')
const savingTemplate = ref(false)

const policyModalVisible = ref(false)
const editingPolicyId = ref<number | null>(null)
const policyForm = reactive({
  name: '',
  enabled: true,
  sourceType: 'RULE_PROVIDER',
  sourceKey: '',
  submitMode: 'AUTO_BULK',
  categories: [19] as number[],
  commentTemplate: '',
  minBanCount: 3,
  minDistinctApps: 2,
  banWindowHours: 24,
  includeUserTags: false,
  includeSubscriptions: false,
})
const policyPreview = ref('')
const savingPolicy = ref(false)

const bulkForm = reactive({
  inputMode: 'MANUAL',
  rawIps: '',
  sourceKey: '',
  includeUserTags: false,
  includeSubscriptions: false,
  categories: [19] as number[],
  commentTemplate: '',
  ignoreCooldown: false,
  banWindowHours: 24,
  extractCidrHits: false,
})
const bulkTemplateId = ref<number | undefined>()
const bulkPreview = ref<AbuseIpDbBulkPreviewResponse | null>(null)
const previewRows = computed(() =>
  (bulkPreview.value?.items ?? []).map((item, idx) => ({
    ...item,
    _key: `${idx}:${item.input}:${item.ip ?? ''}:${item.status}`,
  })),
)
const previewingBulk = ref(false)
const submittingBulk = ref(false)

const recordDrawerVisible = ref(false)
const activeBatch = ref<AbuseIpDbBatch | null>(null)
const records = ref<AbuseIpDbRecord[]>([])
const recordPage = ref(1)
const recordSize = ref(20)
const recordTotal = ref(0)
const recordStatusFilter = ref('')
const loadingRecords = ref(false)

const categories = computed(() => metadata.value?.categories ?? [])
const placeholders = computed(() => metadata.value?.placeholders ?? [])

function categoryLabel(cat: AbuseIpDbCategory) {
  const key = `abuseIpDb.categories.${cat.id}`
  const localized = t(key)
  return localized === key ? `${cat.id} - ${cat.name}` : `${cat.id} - ${localized}`
}

function sourceTypeLabel(type: string) {
  return t(`abuseIpDb.sourceTypes.${type}`)
}

function statusTagColor(status: string) {
  if (status === 'SUBMITTED' || status === 'COMPLETED' || status === 'READY') return 'green'
  if (status === 'DRY_RUN') return 'arcoblue'
  if (status === 'FAILED' || status === 'INVALID') return 'red'
  if (status === 'PARTIAL' || status === 'QUEUED' || status === 'PENDING' || status === 'RUNNING') return 'orange'
  return 'gray'
}

function sourceKeyOptions(sourceType: string) {
  if (sourceType === 'RULE_PROVIDER') {
    return (metadata.value?.ruleProviders ?? []).map((item) => ({ value: item.id, label: item.name }))
  }
  if (sourceType === 'RULE_CATEGORY') {
    return (metadata.value?.ruleCategories ?? []).map((item) => ({ value: item, label: item }))
  }
  if (sourceType === 'IP_TAG') {
    return (metadata.value?.ipTags ?? []).map((item) => ({
      value: String(item.id),
      label: item.categoryName ? `${item.categoryName} / ${item.name}` : item.name,
    }))
  }
  if (sourceType === 'IP_TAG_CATEGORY') {
    return (metadata.value?.ipTagCategories ?? []).map((item) => ({
      value: String(item.id),
      label: `${item.name} (${item.tagCount})`,
    }))
  }
  return []
}

const templateColumns = computed<TableColumnData[]>(() => [
  { title: t('abuseIpDb.admin.templateName'), dataIndex: 'name', width: 200 },
  { title: t('abuseIpDb.categoriesLabel'), slotName: 'categories', width: 160 },
  { title: t('abuseIpDb.commentLabel'), dataIndex: 'commentTemplate', ellipsis: true, tooltip: true },
  { title: t('abuseIpDb.admin.sortOrder'), dataIndex: 'sortOrder', width: 80 },
  { title: t('common.actions'), slotName: 'actions', width: 150 },
])

const policyColumns = computed<TableColumnData[]>(() => [
  { title: t('abuseIpDb.admin.policyName'), dataIndex: 'name', width: 180 },
  { title: t('abuseIpDb.admin.enabled'), slotName: 'enabled', width: 80 },
  { title: t('abuseIpDb.admin.source'), slotName: 'source', width: 200 },
  { title: t('abuseIpDb.admin.submitMode'), slotName: 'submitMode', width: 120 },
  { title: t('abuseIpDb.categoriesLabel'), slotName: 'categories', width: 140 },
  { title: t('abuseIpDb.admin.thresholds'), slotName: 'thresholds', width: 150 },
  { title: t('common.actions'), slotName: 'actions', width: 150 },
])

const batchColumns = computed<TableColumnData[]>(() => [
  { title: 'ID', dataIndex: 'id', width: 70 },
  { title: t('abuseIpDb.admin.mode'), dataIndex: 'mode', width: 130 },
  { title: t('abuseIpDb.admin.triggerSource'), dataIndex: 'triggerSource', width: 180, ellipsis: true },
  { title: t('abuseIpDb.admin.status'), slotName: 'status', width: 140 },
  { title: t('abuseIpDb.admin.counts'), slotName: 'counts', width: 220 },
  { title: t('abuseIpDb.admin.remainingQuota'), dataIndex: 'rateLimitRemaining', width: 100 },
  { title: t('abuseIpDb.admin.createdAt'), slotName: 'createdAt', width: 170 },
  { title: t('common.actions'), slotName: 'actions', width: 160 },
])

const previewColumns = computed<TableColumnData[]>(() => [
  { title: 'IP', dataIndex: 'ip', width: 170 },
  { title: t('abuseIpDb.admin.status'), slotName: 'status', width: 160 },
  { title: t('abuseIpDb.commentLabel'), slotName: 'comment', minWidth: 280 },
  { title: t('abuseIpDb.admin.reason'), dataIndex: 'reason', width: 220 },
])

const recordColumns = computed<TableColumnData[]>(() => [
  { title: 'IP', dataIndex: 'ip', width: 150 },
  { title: t('abuseIpDb.admin.source'), dataIndex: 'sourceName', width: 140 },
  { title: t('abuseIpDb.categoriesLabel'), slotName: 'categories', width: 120 },
  { title: t('abuseIpDb.admin.status'), slotName: 'status', width: 150 },
  { title: t('abuseIpDb.commentLabel'), dataIndex: 'comment', ellipsis: true, tooltip: true },
  { title: t('abuseIpDb.admin.reason'), dataIndex: 'errorSummary', width: 160 },
])

function applySettings(view: AbuseIpDbSettings) {
  settings.value = view
  form.apiKey = ''
  form.clearApiKey = false
  form.queryEnabled = view.queryEnabled
  form.maxAgeInDays = view.maxAgeInDays
  form.cacheTtlSeconds = view.cacheTtlSeconds
  form.timeoutMs = view.timeoutMs
  form.reportEnabled = view.reportEnabled
  form.reportDryRun = view.reportDryRun
  form.reportCooldownHours = view.reportCooldownHours
  form.reportExcludeAllowlist = view.reportExcludeAllowlist
  form.autoSingleEnabled = view.autoSingleEnabled
  form.autoSingleDailyCap = view.autoSingleDailyCap
  form.autoBulkEnabled = view.autoBulkEnabled
  form.autoBulkCron = view.autoBulkCron
  form.quotaReserveThreshold = view.quotaReserveThreshold
  form.defaultCategories = [...view.defaultCategories]
  form.defaultCommentTemplate = view.defaultCommentTemplate
  if (!bulkForm.commentTemplate) {
    bulkForm.commentTemplate = view.defaultCommentTemplate
    bulkForm.categories = [...view.defaultCategories]
  }
}

async function loadAll() {
  loading.value = true
  try {
    const [cfg, meta, tplList, polList] = await Promise.all([
      adminApi.abuseIpDbSettings(),
      adminApi.abuseIpDbMetadata(),
      adminApi.abuseIpDbTemplates(),
      adminApi.abuseIpDbPolicies(),
    ])
    applySettings(cfg)
    metadata.value = meta
    templates.value = tplList
    policies.value = polList
    await loadBatches()
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  } finally {
    loading.value = false
  }
}

async function loadBatches() {
  try {
    const page = await adminApi.abuseIpDbBatches(batchPage.value, batchSize.value)
    batches.value = page.records
    batchTotal.value = page.total
    batchPage.value = page.current
    batchSize.value = page.size
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  }
}

async function saveSettings() {
  savingSettings.value = true
  try {
    const updated = await adminApi.updateAbuseIpDbSettings({
      apiKey: form.apiKey.trim() || undefined,
      clearApiKey: form.clearApiKey,
      queryEnabled: form.queryEnabled,
      maxAgeInDays: form.maxAgeInDays,
      cacheTtlSeconds: form.cacheTtlSeconds,
      timeoutMs: form.timeoutMs,
      reportEnabled: form.reportEnabled,
      reportDryRun: form.reportDryRun,
      reportCooldownHours: form.reportCooldownHours,
      reportExcludeAllowlist: form.reportExcludeAllowlist,
      autoSingleEnabled: form.autoSingleEnabled,
      autoSingleDailyCap: form.autoSingleDailyCap,
      autoBulkEnabled: form.autoBulkEnabled,
      autoBulkCron: form.autoBulkCron.trim(),
      quotaReserveThreshold: form.quotaReserveThreshold,
      defaultCategories: form.defaultCategories,
      defaultCommentTemplate: form.defaultCommentTemplate.trim(),
    })
    applySettings(updated)
    Message.success(t('admin.btn.saved'))
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    savingSettings.value = false
  }
}

async function testConnection() {
  testing.value = true
  try {
    const result = await adminApi.testAbuseIpDbConnection()
    if (result.ok) {
      Message.success(t('abuseIpDb.admin.testOk', {
        remaining: result.rateLimit?.remaining ?? '?',
      }))
    } else {
      Message.error(result.message)
    }
    if (settings.value && result.rateLimit) {
      settings.value.rateLimit = result.rateLimit
    }
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    testing.value = false
  }
}

function insertToken(target: 'settings' | 'template' | 'policy' | 'bulk', token: string) {
  if (target === 'settings') form.defaultCommentTemplate += token
  else if (target === 'template') templateForm.commentTemplate += token
  else if (target === 'policy') policyForm.commentTemplate += token
  else bulkForm.commentTemplate += token
}

function openTemplateModal(item?: AbuseIpDbTemplate) {
  editingTemplateId.value = item?.id ?? null
  templateForm.name = item?.name ?? ''
  templateForm.categories = item ? [...item.categories] : [...(form.defaultCategories.length ? form.defaultCategories : [19])]
  templateForm.commentTemplate = item?.commentTemplate ?? form.defaultCommentTemplate
  templateForm.sortOrder = item?.sortOrder ?? 0
  templatePreview.value = ''
  templateModalVisible.value = true
}

async function refreshTemplatePreview() {
  try {
    const res = await adminApi.previewAbuseIpDbTemplate({ template: templateForm.commentTemplate })
    templatePreview.value = res.rendered
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  }
}

async function saveTemplate() {
  savingTemplate.value = true
  try {
    if (editingTemplateId.value == null) {
      await adminApi.createAbuseIpDbTemplate({ ...templateForm })
    } else {
      await adminApi.updateAbuseIpDbTemplate(editingTemplateId.value, { ...templateForm })
    }
    templates.value = await adminApi.abuseIpDbTemplates()
    templateModalVisible.value = false
    Message.success(t('admin.btn.saved'))
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    savingTemplate.value = false
  }
}

async function deleteTemplate(id: number) {
  try {
    await adminApi.deleteAbuseIpDbTemplate(id)
    templates.value = await adminApi.abuseIpDbTemplates()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  }
}

function openPolicyModal(item?: AbuseIpDbPolicy) {
  editingPolicyId.value = item?.id ?? null
  policyForm.name = item?.name ?? ''
  policyForm.enabled = item?.enabled ?? false
  policyForm.sourceType = item?.sourceType ?? 'RULE_PROVIDER'
  policyForm.sourceKey = item?.sourceKey ?? ''
  policyForm.submitMode = item?.submitMode ?? 'AUTO_BULK'
  policyForm.categories = item ? [...item.categories] : [...(form.defaultCategories.length ? form.defaultCategories : [19])]
  policyForm.commentTemplate = item?.commentTemplate ?? ''
  policyForm.minBanCount = item?.minBanCount ?? 3
  policyForm.minDistinctApps = item?.minDistinctApps ?? 2
  policyForm.banWindowHours = item?.banWindowHours ?? 24
  policyForm.includeUserTags = item?.includeUserTags ?? false
  policyForm.includeSubscriptions = item?.includeSubscriptions ?? false
  policyPreview.value = ''
  policyModalVisible.value = true
}

async function refreshPolicyPreview() {
  try {
    const res = await adminApi.previewAbuseIpDbTemplate({
      template: policyForm.commentTemplate || form.defaultCommentTemplate,
      sourceType: policyForm.sourceType,
      ruleName: policyForm.sourceType.startsWith('RULE') ? policyForm.sourceKey : '',
      tagName: policyForm.sourceType.startsWith('IP_TAG') ? policyForm.sourceKey : '',
      banWindowHours: policyForm.banWindowHours,
    })
    policyPreview.value = res.rendered
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  }
}

async function savePolicy() {
  savingPolicy.value = true
  try {
    const payload = {
      ...policyForm,
      commentTemplate: policyForm.commentTemplate.trim() || null,
    }
    if (editingPolicyId.value == null) {
      await adminApi.createAbuseIpDbPolicy(payload)
    } else {
      await adminApi.updateAbuseIpDbPolicy(editingPolicyId.value, payload)
    }
    policies.value = await adminApi.abuseIpDbPolicies()
    policyModalVisible.value = false
    Message.success(t('admin.btn.saved'))
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    savingPolicy.value = false
  }
}

async function togglePolicy(item: AbuseIpDbPolicy, enabled: boolean) {
  try {
    await adminApi.updateAbuseIpDbPolicy(item.id, { ...item, enabled })
    policies.value = await adminApi.abuseIpDbPolicies()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  }
}

async function deletePolicy(id: number) {
  try {
    await adminApi.deleteAbuseIpDbPolicy(id)
    policies.value = await adminApi.abuseIpDbPolicies()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  }
}

function applyBulkTemplate(id: number | undefined) {
  bulkTemplateId.value = id
  const tpl = templates.value.find((item) => item.id === id)
  if (!tpl) return
  bulkForm.categories = [...tpl.categories]
  bulkForm.commentTemplate = tpl.commentTemplate
}

async function runBulkPreview() {
  previewingBulk.value = true
  try {
    bulkPreview.value = await adminApi.previewAbuseIpDbBulk({
      inputMode: bulkForm.inputMode,
      rawIps: bulkForm.rawIps,
      sourceKey: bulkForm.sourceKey || null,
      includeUserTags: bulkForm.includeUserTags,
      includeSubscriptions: bulkForm.includeSubscriptions,
      categories: bulkForm.categories,
      commentTemplate: bulkForm.commentTemplate || null,
      ignoreCooldown: bulkForm.ignoreCooldown,
      banWindowHours: bulkForm.banWindowHours,
      extractCidrHits: bulkForm.extractCidrHits,
    })
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    previewingBulk.value = false
  }
}

async function runBulkSubmit() {
  submittingBulk.value = true
  try {
    const batch = await adminApi.submitAbuseIpDbBulk({
      inputMode: bulkForm.inputMode,
      rawIps: bulkForm.rawIps,
      sourceKey: bulkForm.sourceKey || null,
      includeUserTags: bulkForm.includeUserTags,
      includeSubscriptions: bulkForm.includeSubscriptions,
      categories: bulkForm.categories,
      commentTemplate: bulkForm.commentTemplate || null,
      ignoreCooldown: bulkForm.ignoreCooldown,
      banWindowHours: bulkForm.banWindowHours,
      extractCidrHits: bulkForm.extractCidrHits,
    })
    Message.success(t('abuseIpDb.admin.bulkQueued', { id: batch.id }))
    activeTab.value = 'batches'
    await loadBatches()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    submittingBulk.value = false
  }
}

async function openBatchRecords(batch: AbuseIpDbBatch) {
  activeBatch.value = batch
  recordPage.value = 1
  recordStatusFilter.value = ''
  recordDrawerVisible.value = true
  await loadRecords()
}

async function loadRecords() {
  if (!activeBatch.value) return
  loadingRecords.value = true
  try {
    const page = await adminApi.abuseIpDbBatchRecords(
      activeBatch.value.id,
      recordPage.value,
      recordSize.value,
      recordStatusFilter.value,
    )
    records.value = page.records
    recordTotal.value = page.total
    recordPage.value = page.current
    recordSize.value = page.size
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  } finally {
    loadingRecords.value = false
  }
}

async function retryBatch(batchId: number) {
  try {
    await adminApi.retryAbuseIpDbBatch(batchId)
    Message.success(t('abuseIpDb.admin.retrySubmitted'))
    await loadBatches()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  }
}

onMounted(loadAll)
</script>

<template>
  <div class="page-stack abuseipdb-admin-page">
    <PageHeader
      :title="t('admin.organization.pages.abuseipdb')"
      :description="t('abuseIpDb.admin.description')"
    >
      <template #actions>
        <a-button :loading="loading" @click="loadAll">
          <template #icon><IconRefresh /></template>
          {{ t('admin.common.refresh') }}
        </a-button>
      </template>
    </PageHeader>

    <a-alert v-if="settings && !settings.apiKeyConfigured" type="warning" show-icon>
      {{ t('abuseIpDb.admin.missingApiKey') }}
    </a-alert>

    <a-card class="surface-card">
      <a-tabs v-model:active-key="activeTab">
        <a-tab-pane key="settings" :title="t('abuseIpDb.admin.tabs.settings')">
          <a-spin :loading="loading" class="block-spin">
            <a-form :model="form" layout="vertical" class="settings-form">
              <div class="settings-grid">
                <a-form-item :label="t('abuseIpDb.admin.apiKey')">
                  <a-input-password
                    v-model="form.apiKey"
                    :placeholder="settings?.apiKeyConfigured ? t('admin.btn.secretKeepPlaceholder') : t('admin.btn.secretPlaceholder')"
                  />
                  <template #extra>
                    <a-space>
                      <a-tag v-if="settings?.apiKeyConfigured" color="green" size="small">
                        {{ t('admin.btn.secretConfigured') }}
                      </a-tag>
                      <a-checkbox v-if="settings?.apiKeyConfigured" v-model="form.clearApiKey">
                        {{ t('admin.btn.clearSecret') }}
                      </a-checkbox>
                      <a-button size="mini" :loading="testing" @click="testConnection">
                        <template #icon><IconCheckCircle /></template>
                        {{ t('abuseIpDb.admin.testConnection') }}
                      </a-button>
                      <span v-if="settings?.rateLimit?.remaining != null" class="muted">
                        {{ t('abuseIpDb.admin.quotaHint', {
                          remaining: settings.rateLimit.remaining,
                          limit: settings.rateLimit.limit ?? '?',
                        }) }}
                      </span>
                    </a-space>
                  </template>
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.queryEnabled')">
                  <a-switch v-model="form.queryEnabled" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.lookbackWindow')">
                  <a-input-number v-model="form.maxAgeInDays" :min="1" :max="365" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.cacheTtlSeconds')">
                  <a-input-number v-model="form.cacheTtlSeconds" :min="60" :max="86400" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.timeoutMs')">
                  <a-input-number v-model="form.timeoutMs" :min="500" :max="15000" />
                </a-form-item>
              </div>

              <a-divider>{{ t('abuseIpDb.admin.reportSettings') }}</a-divider>

              <div class="settings-grid">
                <a-form-item :label="t('abuseIpDb.admin.reportEnabled')">
                  <a-switch v-model="form.reportEnabled" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.reportDryRun')">
                  <a-switch v-model="form.reportDryRun" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.excludeAllowlist')">
                  <a-switch v-model="form.reportExcludeAllowlist" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.cooldownHours')">
                  <a-input-number v-model="form.reportCooldownHours" :min="1" :max="720" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.quotaReserve')">
                  <a-input-number v-model="form.quotaReserveThreshold" :min="0" :max="5000" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.autoSingleEnabled')">
                  <a-switch v-model="form.autoSingleEnabled" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.autoSingleDailyCap')">
                  <a-input-number v-model="form.autoSingleDailyCap" :min="1" :max="10000" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.autoBulkEnabled')">
                  <a-switch v-model="form.autoBulkEnabled" />
                </a-form-item>

                <a-form-item :label="t('abuseIpDb.admin.autoBulkCron')">
                  <a-input v-model="form.autoBulkCron" placeholder="0 0 */6 * * *" />
                  <template #extra>
                    <router-link to="/admin/tasks">{{ t('admin.organization.taskSettings') }}</router-link>
                  </template>
                </a-form-item>
              </div>

              <a-form-item :label="t('abuseIpDb.admin.defaultCategories')">
                <a-select v-model="form.defaultCategories" multiple allow-search>
                  <a-option
                    v-for="cat in categories"
                    :key="cat.id"
                    :value="cat.id"
                    :label="categoryLabel(cat)"
                  >
                    <span>{{ categoryLabel(cat) }}</span>
                    <a-tag v-if="cat.recommendedForBtn" size="small" color="arcoblue" style="margin-left: 8px">BTN</a-tag>
                  </a-option>
                </a-select>
              </a-form-item>

              <a-form-item :label="t('abuseIpDb.admin.defaultTemplate')">
                <a-textarea
                  v-model="form.defaultCommentTemplate"
                  :max-length="1024"
                  show-word-limit
                  :auto-size="{ minRows: 3, maxRows: 6 }"
                />
                <template #extra>
                  <div class="placeholder-chips">
                    <a-tag
                      v-for="ph in placeholders"
                      :key="ph.name"
                      class="chip-btn"
                      color="arcoblue"
                      @click="insertToken('settings', ph.token)"
                    >
                      {{ ph.token }}
                    </a-tag>
                  </div>
                </template>
              </a-form-item>

              <a-button type="primary" :loading="savingSettings" @click="saveSettings">
                <template #icon><IconSave /></template>
                {{ t('admin.common.save') }}
              </a-button>
            </a-form>
          </a-spin>
        </a-tab-pane>

        <a-tab-pane key="templates" :title="t('abuseIpDb.admin.tabs.templates')">
          <div class="tab-toolbar">
            <a-button type="primary" @click="openTemplateModal()">
              <template #icon><IconPlus /></template>
              {{ t('abuseIpDb.admin.addTemplate') }}
            </a-button>
          </div>
          <a-table :columns="templateColumns" :data="templates" :pagination="false" row-key="id" size="small" stripe>
            <template #categories="{ record }">
              <a-space wrap size="mini">
                <a-tag v-for="id in record.categories" :key="id" size="small">{{ id }}</a-tag>
              </a-space>
            </template>
            <template #actions="{ record }">
              <a-space size="mini">
                <a-button size="mini" @click="openTemplateModal(record)">
                  <template #icon><IconEdit /></template>
                </a-button>
                <a-popconfirm :content="t('common.confirmDelete')" @ok="deleteTemplate(record.id)">
                  <a-button size="mini" status="danger">
                    <template #icon><IconDelete /></template>
                  </a-button>
                </a-popconfirm>
              </a-space>
            </template>
          </a-table>
        </a-tab-pane>

        <a-tab-pane key="policies" :title="t('abuseIpDb.admin.tabs.policies')">
          <div class="tab-toolbar">
            <a-button type="primary" @click="openPolicyModal()">
              <template #icon><IconPlus /></template>
              {{ t('abuseIpDb.admin.addPolicy') }}
            </a-button>
            <router-link to="/admin/tasks">{{ t('admin.organization.taskSettings') }}</router-link>
          </div>
          <a-table :columns="policyColumns" :data="policies" :pagination="false" row-key="id" size="small" stripe>
            <template #enabled="{ record }">
              <a-switch :model-value="record.enabled" size="small" @change="(v) => togglePolicy(record, Boolean(v))" />
            </template>
            <template #source="{ record }">
              <div>{{ sourceTypeLabel(record.sourceType) }}</div>
              <small class="muted">{{ record.sourceKey }}</small>
            </template>
            <template #submitMode="{ record }">
              <a-tag size="small" :color="record.submitMode === 'AUTO_BULK' ? 'arcoblue' : 'purple'">
                {{ record.submitMode }}
              </a-tag>
            </template>
            <template #categories="{ record }">
              <a-space wrap size="mini">
                <a-tag v-for="id in record.categories" :key="id" size="small">{{ id }}</a-tag>
              </a-space>
            </template>
            <template #thresholds="{ record }">
              <small>{{ record.minBanCount }} / {{ record.minDistinctApps }} / {{ record.banWindowHours }}h</small>
            </template>
            <template #actions="{ record }">
              <a-space size="mini">
                <a-button size="mini" @click="openPolicyModal(record)">
                  <template #icon><IconEdit /></template>
                </a-button>
                <a-popconfirm :content="t('common.confirmDelete')" @ok="deletePolicy(record.id)">
                  <a-button size="mini" status="danger">
                    <template #icon><IconDelete /></template>
                  </a-button>
                </a-popconfirm>
              </a-space>
            </template>
          </a-table>
        </a-tab-pane>

        <a-tab-pane key="bulk" :title="t('abuseIpDb.admin.tabs.bulk')">
          <a-form :model="bulkForm" layout="vertical">
            <div class="settings-grid">
              <a-form-item :label="t('abuseIpDb.admin.inputMode')">
                <a-select v-model="bulkForm.inputMode" @change="bulkForm.sourceKey = ''">
                  <a-option value="MANUAL">{{ sourceTypeLabel('MANUAL') }}</a-option>
                  <a-option value="RULE_PROVIDER">{{ sourceTypeLabel('RULE_PROVIDER') }}</a-option>
                  <a-option value="RULE_CATEGORY">{{ sourceTypeLabel('RULE_CATEGORY') }}</a-option>
                  <a-option value="IP_TAG">{{ sourceTypeLabel('IP_TAG') }}</a-option>
                  <a-option value="IP_TAG_CATEGORY">{{ sourceTypeLabel('IP_TAG_CATEGORY') }}</a-option>
                </a-select>
              </a-form-item>

              <a-form-item v-if="bulkForm.inputMode !== 'MANUAL'" :label="t('abuseIpDb.admin.source')">
                <a-select v-model="bulkForm.sourceKey" allow-search>
                  <a-option
                    v-for="opt in sourceKeyOptions(bulkForm.inputMode)"
                    :key="opt.value"
                    :value="opt.value"
                    :label="opt.label"
                  />
                </a-select>
              </a-form-item>

              <a-form-item :label="t('abuseIpDb.template')">
                <a-select
                  :model-value="bulkTemplateId"
                  allow-clear
                  @change="(val) => applyBulkTemplate(val as number | undefined)"
                >
                  <a-option v-for="tpl in templates" :key="tpl.id" :value="tpl.id" :label="tpl.name" />
                </a-select>
              </a-form-item>

              <a-form-item :label="t('abuseIpDb.admin.banWindowHours')">
                <a-input-number v-model="bulkForm.banWindowHours" :min="1" :max="720" />
              </a-form-item>
            </div>

            <a-form-item v-if="bulkForm.inputMode === 'MANUAL'" :label="t('abuseIpDb.admin.rawIps')">
              <a-textarea
                v-model="bulkForm.rawIps"
                :auto-size="{ minRows: 5, maxRows: 12 }"
                :placeholder="t('abuseIpDb.admin.rawIpsPlaceholder')"
              />
            </a-form-item>

            <a-space v-if="bulkForm.inputMode.startsWith('IP_TAG') || bulkForm.inputMode === 'RULE_CATEGORY'" style="margin-bottom: 12px">
              <a-checkbox v-model="bulkForm.includeUserTags">{{ t('abuseIpDb.admin.includeUserTags') }}</a-checkbox>
              <a-checkbox v-model="bulkForm.includeSubscriptions">{{ t('abuseIpDb.admin.includeSubscriptions') }}</a-checkbox>
            </a-space>

            <a-form-item :label="t('abuseIpDb.categoriesLabel')">
              <a-select v-model="bulkForm.categories" multiple allow-search>
                <a-option
                  v-for="cat in categories"
                  :key="cat.id"
                  :value="cat.id"
                  :label="categoryLabel(cat)"
                />
              </a-select>
            </a-form-item>

            <a-form-item :label="t('abuseIpDb.commentLabel')">
              <a-textarea
                v-model="bulkForm.commentTemplate"
                :max-length="1024"
                show-word-limit
                :auto-size="{ minRows: 3, maxRows: 6 }"
              />
              <template #extra>
                <div class="placeholder-chips">
                  <a-tag
                    v-for="ph in placeholders"
                    :key="ph.name"
                    class="chip-btn"
                    color="arcoblue"
                    @click="insertToken('bulk', ph.token)"
                  >
                    {{ ph.token }}
                  </a-tag>
                </div>
              </template>
            </a-form-item>

            <a-space wrap style="margin-bottom: 16px">
              <a-checkbox v-model="bulkForm.extractCidrHits">{{ t('abuseIpDb.admin.extractCidrHits') }}</a-checkbox>
              <a-checkbox v-model="bulkForm.ignoreCooldown">{{ t('abuseIpDb.ignoreCooldown') }}</a-checkbox>
              <a-button :loading="previewingBulk" @click="runBulkPreview">
                <template #icon><IconEye /></template>
                {{ t('abuseIpDb.admin.previewBulk') }}
              </a-button>
              <a-button type="primary" status="danger" :loading="submittingBulk" @click="runBulkSubmit">
                <template #icon><IconSend /></template>
                {{ t('abuseIpDb.admin.submitBulk') }}
              </a-button>
            </a-space>
          </a-form>

          <template v-if="bulkPreview">
            <a-space wrap style="margin-bottom: 12px">
              <a-tag color="green">{{ t('abuseIpDb.admin.readyCount', { count: bulkPreview.readyCount }) }}</a-tag>
              <a-tag color="gray">{{ t('abuseIpDb.admin.skippedAllowlist', { count: bulkPreview.skippedAllowlist }) }}</a-tag>
              <a-tag color="gray">{{ t('abuseIpDb.admin.skippedCooldown', { count: bulkPreview.skippedCooldown }) }}</a-tag>
              <a-tag color="orange">{{ t('abuseIpDb.admin.skippedCidr', { count: bulkPreview.skippedCidr }) }}</a-tag>
              <a-tag color="orange">{{ t('abuseIpDb.admin.skippedNonPublic', { count: bulkPreview.skippedNonPublic }) }}</a-tag>
              <a-tag color="red">{{ t('abuseIpDb.admin.invalidCount', { count: bulkPreview.invalidCount }) }}</a-tag>
            </a-space>
            <div v-if="bulkPreview.sampleComment" class="preview-box">
              <div class="preview-label">
                {{
                  bulkPreview.readyCount > 0
                    ? t('abuseIpDb.admin.renderedCommentPreview')
                    : t('abuseIpDb.admin.renderedCommentPreviewSample')
                }}
              </div>
              <div class="preview-comment">{{ bulkPreview.sampleComment }}</div>
            </div>
            <a-table :columns="previewColumns" :data="previewRows" :pagination="{ pageSize: 20 }" row-key="_key" size="small" stripe>
              <template #status="{ record }">
                <a-tag :color="statusTagColor(record.status)" size="small">{{ record.status }}</a-tag>
              </template>
              <template #comment="{ record }">
                <span v-if="record.comment" class="preview-comment">{{ record.comment }}</span>
                <span v-else class="muted">—</span>
              </template>
            </a-table>
          </template>
        </a-tab-pane>

        <a-tab-pane key="batches" :title="t('abuseIpDb.admin.tabs.batches')">
          <a-table :columns="batchColumns" :data="batches" :pagination="false" row-key="id" size="small" stripe>
            <template #status="{ record }">
              <a-space size="mini">
                <a-tag :color="statusTagColor(record.status)" size="small">{{ record.status }}</a-tag>
                <a-tag v-if="record.dryRun" color="arcoblue" size="small">DRY-RUN</a-tag>
              </a-space>
            </template>
            <template #counts="{ record }">
              <span>{{ record.submittedCount }} / {{ record.skippedCount }} / {{ record.failedCount }} ({{ record.totalCount }})</span>
            </template>
            <template #createdAt="{ record }">
              {{ formatDate(record.createdAt) }}
            </template>
            <template #actions="{ record }">
              <a-space size="mini">
                <a-button size="mini" @click="openBatchRecords(record)">
                  {{ t('abuseIpDb.admin.viewRecords') }}
                </a-button>
                <a-button
                  v-if="record.failedCount > 0"
                  size="mini"
                  type="outline"
                  status="warning"
                  @click="retryBatch(record.id)"
                >
                  {{ t('abuseIpDb.admin.retry') }}
                </a-button>
              </a-space>
            </template>
          </a-table>
          <TablePager
            v-if="batchTotal > 0"
            :current="batchPage"
            :page-size="batchSize"
            :total="batchTotal"
            :records-length="batches.length"
            @change="(p) => { batchPage = p; void loadBatches() }"
            @page-size-change="(s) => { batchSize = s; batchPage = 1; void loadBatches() }"
          />
        </a-tab-pane>
      </a-tabs>
    </a-card>

    <!-- Template Modal -->
    <a-modal
      v-model:visible="templateModalVisible"
      :title="editingTemplateId == null ? t('abuseIpDb.admin.addTemplate') : t('abuseIpDb.admin.editTemplate')"
      width="640px"
      :footer="false"
    >
      <a-form :model="templateForm" layout="vertical">
        <a-form-item :label="t('abuseIpDb.admin.templateName')" required>
          <a-input v-model="templateForm.name" />
        </a-form-item>
        <a-form-item :label="t('abuseIpDb.categoriesLabel')" required>
          <a-select v-model="templateForm.categories" multiple allow-search>
            <a-option v-for="cat in categories" :key="cat.id" :value="cat.id" :label="categoryLabel(cat)" />
          </a-select>
        </a-form-item>
        <a-form-item :label="t('abuseIpDb.admin.sortOrder')">
          <a-input-number v-model="templateForm.sortOrder" :min="0" :max="9999" />
        </a-form-item>
        <a-form-item :label="t('abuseIpDb.commentLabel')" required>
          <a-textarea v-model="templateForm.commentTemplate" :max-length="1024" show-word-limit :auto-size="{ minRows: 3, maxRows: 6 }" />
          <template #extra>
            <div class="placeholder-chips">
              <a-tag
                v-for="ph in placeholders"
                :key="ph.name"
                class="chip-btn"
                color="arcoblue"
                @click="insertToken('template', ph.token)"
              >
                {{ ph.token }}
              </a-tag>
            </div>
          </template>
        </a-form-item>
        <a-alert v-if="templatePreview" type="info" style="margin-bottom: 12px">{{ templatePreview }}</a-alert>
        <a-space>
          <a-button @click="refreshTemplatePreview">{{ t('abuseIpDb.admin.previewTemplate') }}</a-button>
          <a-button type="primary" :loading="savingTemplate" @click="saveTemplate">{{ t('admin.common.save') }}</a-button>
        </a-space>
      </a-form>
    </a-modal>

    <!-- Policy Modal -->
    <a-modal
      v-model:visible="policyModalVisible"
      :title="editingPolicyId == null ? t('abuseIpDb.admin.addPolicy') : t('abuseIpDb.admin.editPolicy')"
      width="680px"
      :footer="false"
    >
      <a-form :model="policyForm" layout="vertical">
        <div class="settings-grid">
          <a-form-item :label="t('abuseIpDb.admin.policyName')" required>
            <a-input v-model="policyForm.name" />
          </a-form-item>
          <a-form-item :label="t('abuseIpDb.admin.enabled')">
            <a-switch v-model="policyForm.enabled" />
          </a-form-item>
          <a-form-item :label="t('abuseIpDb.admin.inputMode')" required>
            <a-select v-model="policyForm.sourceType" @change="policyForm.sourceKey = ''">
              <a-option value="RULE_PROVIDER">{{ sourceTypeLabel('RULE_PROVIDER') }}</a-option>
              <a-option value="RULE_CATEGORY">{{ sourceTypeLabel('RULE_CATEGORY') }}</a-option>
              <a-option value="IP_TAG">{{ sourceTypeLabel('IP_TAG') }}</a-option>
              <a-option value="IP_TAG_CATEGORY">{{ sourceTypeLabel('IP_TAG_CATEGORY') }}</a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('abuseIpDb.admin.source')" required>
            <a-select v-model="policyForm.sourceKey" allow-search>
              <a-option
                v-for="opt in sourceKeyOptions(policyForm.sourceType)"
                :key="opt.value"
                :value="opt.value"
                :label="opt.label"
              />
            </a-select>
          </a-form-item>
          <a-form-item :label="t('abuseIpDb.admin.submitMode')">
            <a-select v-model="policyForm.submitMode">
              <a-option value="AUTO_BULK">AUTO_BULK</a-option>
              <a-option value="AUTO_SINGLE">AUTO_SINGLE</a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('abuseIpDb.admin.minBanCount')">
            <a-input-number v-model="policyForm.minBanCount" :min="0" />
          </a-form-item>
          <a-form-item :label="t('abuseIpDb.admin.minDistinctApps')">
            <a-input-number v-model="policyForm.minDistinctApps" :min="0" />
          </a-form-item>
          <a-form-item :label="t('abuseIpDb.admin.banWindowHours')">
            <a-input-number v-model="policyForm.banWindowHours" :min="1" :max="720" />
          </a-form-item>
        </div>
        <a-space v-if="policyForm.sourceType.startsWith('IP_TAG')" style="margin-bottom: 12px">
          <a-checkbox v-model="policyForm.includeUserTags">{{ t('abuseIpDb.admin.includeUserTags') }}</a-checkbox>
          <a-checkbox v-model="policyForm.includeSubscriptions">{{ t('abuseIpDb.admin.includeSubscriptions') }}</a-checkbox>
        </a-space>
        <a-form-item :label="t('abuseIpDb.categoriesLabel')" required>
          <a-select v-model="policyForm.categories" multiple allow-search>
            <a-option v-for="cat in categories" :key="cat.id" :value="cat.id" :label="categoryLabel(cat)" />
          </a-select>
        </a-form-item>
        <a-form-item :label="t('abuseIpDb.admin.policyTemplateOptional')">
          <a-textarea v-model="policyForm.commentTemplate" :max-length="1024" show-word-limit :auto-size="{ minRows: 3, maxRows: 6 }" />
          <template #extra>
            <div class="placeholder-chips">
              <a-tag
                v-for="ph in placeholders"
                :key="ph.name"
                class="chip-btn"
                color="arcoblue"
                @click="insertToken('policy', ph.token)"
              >
                {{ ph.token }}
              </a-tag>
            </div>
          </template>
        </a-form-item>
        <a-alert v-if="policyPreview" type="info" style="margin-bottom: 12px">{{ policyPreview }}</a-alert>
        <a-space>
          <a-button @click="refreshPolicyPreview">{{ t('abuseIpDb.admin.previewTemplate') }}</a-button>
          <a-button type="primary" :loading="savingPolicy" @click="savePolicy">{{ t('admin.common.save') }}</a-button>
        </a-space>
      </a-form>
    </a-modal>

    <!-- Batch Records Drawer -->
    <a-drawer
      v-model:visible="recordDrawerVisible"
      :title="activeBatch ? `${t('abuseIpDb.admin.batchRecords')} #${activeBatch.id}` : t('abuseIpDb.admin.batchRecords')"
      width="820px"
      :footer="false"
    >
      <a-space style="margin-bottom: 12px">
        <a-select v-model="recordStatusFilter" allow-clear style="width: 200px" @change="loadRecords">
          <a-option value="SUBMITTED">SUBMITTED</a-option>
          <a-option value="DRY_RUN">DRY_RUN</a-option>
          <a-option value="QUEUED">QUEUED</a-option>
          <a-option value="SKIPPED_COOLDOWN">SKIPPED_COOLDOWN</a-option>
          <a-option value="SKIPPED_ALLOWLIST">SKIPPED_ALLOWLIST</a-option>
          <a-option value="SKIPPED_CIDR">SKIPPED_CIDR</a-option>
          <a-option value="SKIPPED_NON_PUBLIC">SKIPPED_NON_PUBLIC</a-option>
          <a-option value="SKIPPED_THRESHOLD">SKIPPED_THRESHOLD</a-option>
          <a-option value="SKIPPED_QUOTA">SKIPPED_QUOTA</a-option>
          <a-option value="FAILED">FAILED</a-option>
        </a-select>
        <a-button @click="loadRecords"><IconRefresh /></a-button>
      </a-space>
      <a-spin :loading="loadingRecords" class="block-spin">
        <a-table :columns="recordColumns" :data="records" :pagination="false" row-key="id" size="small" stripe>
          <template #categories="{ record }">
            {{ record.categories.join(', ') }}
          </template>
          <template #status="{ record }">
            <a-tag :color="statusTagColor(record.status)" size="small">{{ record.status }}</a-tag>
          </template>
        </a-table>
        <TablePager
          v-if="recordTotal > 0"
          :current="recordPage"
          :page-size="recordSize"
          :total="recordTotal"
          :records-length="records.length"
          @change="(p) => { recordPage = p; void loadRecords() }"
          @page-size-change="(s) => { recordSize = s; recordPage = 1; void loadRecords() }"
        />
      </a-spin>
    </a-drawer>
  </div>
</template>

<style scoped>
.block-spin {
  display: block;
  width: 100%;
}

.settings-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 0 16px;
}

.tab-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.placeholder-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}

.chip-btn {
  cursor: pointer;
}

.preview-box {
  margin-bottom: 12px;
  padding: 10px 12px;
  border-radius: var(--app-radius);
  background: var(--color-fill-2);
}

.preview-label {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--color-text-3);
}

.preview-comment {
  white-space: pre-wrap;
  word-break: break-word;
}

.muted {
  color: var(--color-text-3);
}
</style>
