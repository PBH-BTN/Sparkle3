<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import type { TableColumnData } from '@arco-design/web-vue'
import {
  IconExclamationCircle,
  IconLaunch,
  IconSafe,
  IconSend,
} from '@arco-design/web-vue/es/icon'
import { adminApi } from '@/api/admin'
import type { AbuseIpDbCategory, AbuseIpDbTemplate } from '@/api/adminTypes'
import type { AbuseIpDbView } from '@/api/types'
import { useSessionStore } from '@/stores/session'
import { errorMessage, useFormatters } from '@/utils/format'

const props = defineProps<{
  data: AbuseIpDbView
  ip: string
  globallyRoutable: boolean
  isSingleHost: boolean
}>()

const { t } = useI18n()
const { formatDate, formatNumber } = useFormatters()
const session = useSessionStore()

const canModerate = computed(() => Boolean(session.user?.admin || session.user?.moderator))
const canReport = computed(() => canModerate.value && props.isSingleHost && props.globallyRoutable)
const reports = computed(() => props.data.reports ?? [])
const reportColumns = computed<TableColumnData[]>(() => [
  { title: t('abuseIpDb.reportTime'), slotName: 'reportedAt', width: 170 },
  { title: t('abuseIpDb.reportCategories'), slotName: 'categories', width: 220 },
  { title: t('abuseIpDb.reportCountry'), slotName: 'reporterCountry', width: 130 },
  { title: t('abuseIpDb.reportComment'), slotName: 'comment', minWidth: 320 },
])
const score = computed(() => props.data.abuseConfidenceScore ?? 0)
const scoreColor = computed(() => {
  if (score.value >= 75) return 'rgb(var(--red-6))'
  if (score.value >= 25) return 'rgb(var(--orange-6))'
  if (score.value > 0) return 'rgb(var(--arcoblue-6))'
  return 'rgb(var(--green-6))'
})
const scoreTagColor = computed(() => {
  if (score.value >= 75) return 'red'
  if (score.value >= 25) return 'orange'
  if (score.value > 0) return 'arcoblue'
  return 'green'
})
const externalUrl = computed(() => `https://www.abuseipdb.com/check/${encodeURIComponent(props.ip)}`)

const modalVisible = ref(false)
const loadingMeta = ref(false)
const submitting = ref(false)
const categories = ref<AbuseIpDbCategory[]>([])
const templates = ref<AbuseIpDbTemplate[]>([])
const selectedTemplateId = ref<number | undefined>()
const selectedCategories = ref<number[]>([])
const comment = ref('')
const ignoreCooldown = ref(false)

async function openReportModal() {
  selectedTemplateId.value = undefined
  selectedCategories.value = []
  comment.value = ''
  ignoreCooldown.value = false
  modalVisible.value = true
  if (categories.value.length > 0) return
  loadingMeta.value = true
  try {
    const [meta, tplList] = await Promise.all([
      adminApi.abuseIpDbMetadata(),
      adminApi.abuseIpDbTemplates(),
    ])
    categories.value = meta.categories
    templates.value = tplList
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  } finally {
    loadingMeta.value = false
  }
}

async function applyTemplate(templateId: number | undefined) {
  selectedTemplateId.value = templateId
  const tpl = templates.value.find((item) => item.id === templateId)
  if (!tpl) return
  selectedCategories.value = [...tpl.categories]
  try {
    const preview = await adminApi.previewAbuseIpDbTemplate({
      template: tpl.commentTemplate,
      ip: props.ip,
      sourceType: 'MANUAL',
    })
    comment.value = preview.rendered
  } catch {
    comment.value = tpl.commentTemplate
  }
}

async function submitReport() {
  if (selectedCategories.value.length === 0) {
    Message.warning(t('abuseIpDb.selectCategoryRequired'))
    return
  }
  submitting.value = true
  try {
    const result = await adminApi.submitAbuseIpDbSingle({
      ip: props.ip,
      categories: selectedCategories.value,
      comment: comment.value.trim() || null,
      templateId: selectedTemplateId.value ?? null,
      ignoreCooldown: ignoreCooldown.value,
    })
    if (result.record.status === 'DRY_RUN') {
      Message.success(t('abuseIpDb.reportDryRunSuccess'))
    } else if (result.record.status === 'SUBMITTED') {
      Message.success(t('abuseIpDb.reportSuccess'))
    } else {
      Message.warning(t(`abuseIpDb.statuses.${result.record.status}`) || result.record.status)
    }
    modalVisible.value = false
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    submitting.value = false
  }
}

function categoryLabel(cat: AbuseIpDbCategory) {
  const key = `abuseIpDb.categories.${cat.id}`
  const localized = t(key)
  return localized === key ? `${cat.id} - ${cat.name}` : `${cat.id} - ${localized}`
}

function categoryTagLabel(id: number) {
  const key = `abuseIpDb.categories.${id}`
  const localized = t(key)
  return localized === key ? `#${id}` : localized
}
</script>

<template>
  <a-card class="surface-card abuseipdb-card">
    <template #title>
      <span class="card-heading">
        <IconSafe />
        {{ t('abuseIpDb.cardTitle') }}
        <a-tag v-if="data.cached" size="small" color="gray">{{ t('abuseIpDb.cached') }}</a-tag>
      </span>
    </template>
    <template #extra>
      <a-space size="small">
        <a-button
          v-if="canReport"
          size="mini"
          type="outline"
          status="danger"
          @click="openReportModal"
        >
          <template #icon><IconExclamationCircle /></template>
          {{ t('abuseIpDb.reportButton') }}
        </a-button>
        <a-link :href="externalUrl" target="_blank" rel="noopener noreferrer">
          <IconLaunch />
          {{ t('abuseIpDb.viewExternal') }}
        </a-link>
      </a-space>
    </template>

    <template v-if="data.status === 'AVAILABLE'">
      <div class="abuse-summary">
        <div class="score-block">
          <span class="score-label">{{ t('abuseIpDb.confidenceScore') }}</span>
          <div class="score-row">
            <strong :style="{ color: scoreColor }">{{ score }}%</strong>
            <a-tag :color="scoreTagColor" size="small">
              {{
                score >= 75
                  ? t('abuseIpDb.riskHigh')
                  : score >= 25
                    ? t('abuseIpDb.riskMedium')
                    : score > 0
                      ? t('abuseIpDb.riskLow')
                      : t('abuseIpDb.riskClean')
              }}
            </a-tag>
          </div>
          <a-progress :percent="score / 100" :show-text="false" :color="scoreColor" size="small" />
        </div>
        <div class="abuse-metrics">
          <div>
            <span>{{ t('abuseIpDb.totalReports') }}</span>
            <strong>{{ formatNumber(data.totalReports ?? 0) }}</strong>
          </div>
          <div>
            <span>{{ t('abuseIpDb.distinctUsers') }}</span>
            <strong>{{ formatNumber(data.numDistinctUsers ?? 0) }}</strong>
          </div>
          <div>
            <span>{{ t('abuseIpDb.lastReported') }}</span>
            <strong>{{ data.lastReportedAt ? formatDate(data.lastReportedAt) : t('abuseIpDb.never') }}</strong>
          </div>
        </div>
      </div>

      <div class="abuse-badges" v-if="data.isWhitelisted || data.isTor">
        <a-tag v-if="data.isWhitelisted" color="green">{{ t('abuseIpDb.whitelisted') }}</a-tag>
        <a-tag v-if="data.isTor" color="purple">{{ t('abuseIpDb.torExit') }}</a-tag>
      </div>

      <a-descriptions :column="2" size="small" bordered class="abuse-details">
        <a-descriptions-item :label="t('abuseIpDb.usageType')">
          {{ data.usageType || 'N/A' }}
        </a-descriptions-item>
        <a-descriptions-item :label="t('abuseIpDb.isp')">
          {{ data.isp || 'N/A' }}
        </a-descriptions-item>
        <a-descriptions-item :label="t('abuseIpDb.domain')">
          {{ data.domain || 'N/A' }}
        </a-descriptions-item>
        <a-descriptions-item :label="t('abuseIpDb.lookbackWindow')">
          {{ t('abuseIpDb.days', { count: data.maxAgeInDays }) }}
        </a-descriptions-item>
        <a-descriptions-item v-if="data.hostnames?.length" :label="t('abuseIpDb.hostnames')" :span="2">
          <code>{{ data.hostnames.join(', ') }}</code>
        </a-descriptions-item>
      </a-descriptions>

      <a-collapse v-if="reports.length" :bordered="false" class="abuse-reports-collapse">
        <a-collapse-item
          :header="t('abuseIpDb.reportRecords', { count: data.totalReports ?? reports.length })"
          key="reports"
        >
          <a-table
            :columns="reportColumns"
            :data="reports"
            :pagination="reports.length > 10 ? { pageSize: 10, size: 'small', showTotal: true } : false"
            :scroll="{ x: 840 }"
            size="small"
            stripe
          >
            <template #reportedAt="{ record }">
              {{ record.reportedAt ? formatDate(record.reportedAt) : '—' }}
            </template>
            <template #categories="{ record }">
              <a-space v-if="record.categories?.length" wrap :size="[4, 4]">
                <a-tag v-for="catId in record.categories" :key="catId" size="small">
                  {{ categoryTagLabel(catId) }}
                </a-tag>
              </a-space>
              <span v-else class="report-muted">—</span>
            </template>
            <template #reporterCountry="{ record }">
              <span v-if="record.reporterCountryName || record.reporterCountryCode">
                {{ record.reporterCountryName || record.reporterCountryCode }}
                <small v-if="record.reporterCountryName && record.reporterCountryCode" class="report-muted">
                  ({{ record.reporterCountryCode }})
                </small>
              </span>
              <span v-else class="report-muted">—</span>
            </template>
            <template #comment="{ record }">
              <span v-if="record.comment" class="report-comment">{{ record.comment }}</span>
              <span v-else class="report-muted">{{ t('abuseIpDb.noComment') }}</span>
            </template>
          </a-table>
          <div v-if="(data.totalReports ?? 0) > reports.length" class="abuse-reports-truncated">
            {{ t('abuseIpDb.reportRecordsTruncated', { shown: reports.length, total: data.totalReports }) }}
          </div>
        </a-collapse-item>
      </a-collapse>

      <div class="abuse-meta">
        {{ t('abuseIpDb.fetchedAt', { time: formatDate(data.fetchedAt) }) }}
      </div>
    </template>

    <a-alert v-else type="info" show-icon>
      {{ t(`abuseIpDb.queryStatuses.${data.status}`) }}
    </a-alert>

    <a-modal
      v-model:visible="modalVisible"
      :title="t('abuseIpDb.reportModalTitle', { ip })"
      :ok-loading="submitting"
      :ok-text="t('abuseIpDb.submitReport')"
      width="620px"
      @before-ok="async () => { await submitReport(); return false }"
    >
      <a-spin :loading="loadingMeta" class="modal-spin">
        <a-form :model="{}" layout="vertical">
          <a-form-item :label="t('abuseIpDb.template')">
            <a-select
              :model-value="selectedTemplateId"
              allow-clear
              :placeholder="t('abuseIpDb.templatePlaceholder')"
              @change="(val) => applyTemplate(val as number | undefined)"
            >
              <a-option
                v-for="tpl in templates"
                :key="tpl.id"
                :value="tpl.id"
                :label="tpl.name"
              />
            </a-select>
          </a-form-item>

          <a-form-item :label="t('abuseIpDb.categoriesLabel')" required>
            <a-select
              v-model="selectedCategories"
              multiple
              allow-search
              :placeholder="t('abuseIpDb.categoriesPlaceholder')"
            >
              <a-option
                v-for="cat in categories"
                :key="cat.id"
                :value="cat.id"
                :label="categoryLabel(cat)"
              >
                <span>{{ categoryLabel(cat) }}</span>
                <a-tag v-if="cat.recommendedForBtn" size="small" color="arcoblue" style="margin-left: 8px">
                  BTN
                </a-tag>
              </a-option>
            </a-select>
          </a-form-item>

          <a-form-item :label="t('abuseIpDb.commentLabel')">
            <a-textarea
              v-model="comment"
              :max-length="1024"
              show-word-limit
              :auto-size="{ minRows: 4, maxRows: 8 }"
              :placeholder="t('abuseIpDb.commentPlaceholder')"
            />
          </a-form-item>

          <a-form-item>
            <a-checkbox v-model="ignoreCooldown">
              {{ t('abuseIpDb.ignoreCooldown') }}
            </a-checkbox>
          </a-form-item>
        </a-form>
      </a-spin>
      <template #footer>
        <a-space>
          <a-button @click="modalVisible = false">{{ t('common.cancel') }}</a-button>
          <a-button type="primary" status="danger" :loading="submitting" @click="submitReport">
            <template #icon><IconSend /></template>
            {{ t('abuseIpDb.submitReport') }}
          </a-button>
        </a-space>
      </template>
    </a-modal>
  </a-card>
</template>

<style scoped>
.abuseipdb-card {
  margin-top: 16px;
}

.abuse-summary {
  display: grid;
  grid-template-columns: minmax(220px, 280px) minmax(0, 1fr);
  gap: 20px;
  align-items: center;
  margin-bottom: 14px;
}

.score-block {
  padding: 12px 14px;
  background: var(--color-fill-1);
  border-radius: var(--app-radius);
}

.score-label {
  color: var(--color-text-3);
  font-size: 12px;
}

.score-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 4px 0 8px;
}

.score-row strong {
  font-size: 28px;
  line-height: 1.1;
}

.abuse-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.abuse-metrics > div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px 14px;
  background: var(--color-fill-1);
  border-radius: var(--app-radius);
}

.abuse-metrics span {
  color: var(--color-text-3);
  font-size: 12px;
}

.abuse-metrics strong {
  font-size: 15px;
  overflow-wrap: anywhere;
}

.abuse-badges {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.abuse-details {
  margin-top: 4px;
}

.abuse-reports-collapse {
  margin-top: 12px;
}

.abuse-reports-truncated {
  margin-top: 8px;
  color: var(--color-text-3);
  font-size: 12px;
}

.report-comment {
  white-space: pre-wrap;
  word-break: break-word;
}

.report-muted {
  color: var(--color-text-3);
}

.abuse-meta {
  margin-top: 10px;
  color: var(--color-text-3);
  font-size: 12px;
}

.modal-spin {
  display: block;
  width: 100%;
}

@media (max-width: 768px) {
  .abuse-summary,
  .abuse-metrics {
    grid-template-columns: 1fr;
  }
}
</style>
