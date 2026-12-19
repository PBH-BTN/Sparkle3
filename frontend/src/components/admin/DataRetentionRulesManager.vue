<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message, type TableColumnData } from '@arco-design/web-vue'
import { IconDelete, IconEdit, IconPlus, IconRefresh } from '@arco-design/web-vue/es/icon'
import RetentionFilterNodeEditor from './RetentionFilterNodeEditor.vue'
import { adminApi } from '@/api/admin'
import type {
  DataRetentionRule,
  RetentionFilterNode,
  RetentionTargetType,
} from '@/api/adminTypes'
import { notifyRequestError } from '@/api/http'
import { errorMessage, useFormatters } from '@/utils/format'

type DurationUnit = 'minutes' | 'hours' | 'days'

const UNIT_MS: Record<DurationUnit, number> = {
  minutes: 60_000,
  hours: 3_600_000,
  days: 86_400_000,
}

const MIN_RETENTION_MS = 60_000
const MAX_RETENTION_MS = 315_360_000_000

const { t } = useI18n()
const { formatDate, formatDuration } = useFormatters()

const activeTarget = ref<RetentionTargetType>('BAN_HISTORY')
const rules = ref<DataRetentionRule[]>([])
const loading = ref(true)
const loadError = ref('')

const modalVisible = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)

const editor = reactive<{
  targetType: RetentionTargetType
  name: string
  enabled: boolean
  priority: number
  durationAmount: number
  durationUnit: DurationUnit
  filterExpression: RetentionFilterNode
}>({
  targetType: 'BAN_HISTORY',
  name: '',
  enabled: true,
  priority: 0,
  durationAmount: 7,
  durationUnit: 'days',
  filterExpression: createEmptyRoot(),
})

function createEmptyRoot(): RetentionFilterNode {
  return { type: 'GROUP', operator: 'AND', children: [] }
}

function cloneNode(node: RetentionFilterNode | null | undefined): RetentionFilterNode {
  if (!node) return createEmptyRoot()
  return JSON.parse(JSON.stringify(node)) as RetentionFilterNode
}

function countConditions(node: RetentionFilterNode): number {
  if (node.type === 'CONDITION') return 1
  return (node.children ?? []).reduce((sum, child) => sum + countConditions(child), 0)
}

const totalConditions = computed(() => countConditions(editor.filterExpression))

const computedRetentionMs = computed(() => {
  const amount = Number(editor.durationAmount)
  if (!Number.isFinite(amount) || amount <= 0) return 0
  return Math.round(amount * UNIT_MS[editor.durationUnit])
})

const filteredRules = computed(() =>
  rules.value.filter((rule) => rule.targetType === activeTarget.value),
)

const columns = computed<TableColumnData[]>(() => [
  { title: t('admin.retentionRules.columns.priority'), dataIndex: 'priority', width: 90 },
  { title: t('admin.retentionRules.columns.name'), slotName: 'name', width: 200 },
  { title: t('admin.retentionRules.columns.status'), slotName: 'status', width: 100 },
  { title: t('admin.retentionRules.columns.retention'), slotName: 'retention', width: 140 },
  { title: t('admin.retentionRules.columns.filter'), slotName: 'filter' },
  { title: t('admin.retentionRules.columns.actions'), slotName: 'actions', width: 150 },
])

function splitDuration(ms: number): { amount: number; unit: DurationUnit } {
  if (ms >= UNIT_MS.days && ms % UNIT_MS.days === 0) {
    return { amount: ms / UNIT_MS.days, unit: 'days' }
  }
  if (ms >= UNIT_MS.hours && ms % UNIT_MS.hours === 0) {
    return { amount: ms / UNIT_MS.hours, unit: 'hours' }
  }
  return { amount: Math.max(1, Math.round(ms / UNIT_MS.minutes)), unit: 'minutes' }
}

function summarizeNode(node: RetentionFilterNode | null | undefined, isRoot = true): string {
  if (!node || node.type === 'GROUP') {
    const children = node?.children ?? []
    if (children.length === 0) {
      return isRoot ? t('admin.retentionRules.matchAllSummary') : '()'
    }
    const op = node?.operator === 'OR' ? ' OR ' : ' AND '
    const joined = children.map((child) => summarizeNode(child, false)).join(op)
    return isRoot ? joined : `(${joined})`
  }
  const fieldLabel = node.field ? t(`admin.retentionRules.fields.${node.field}`) : ''
  const opLabel = t(`admin.retentionRules.operators.${node.operator}`)
  if (node.operator === 'IS_EMPTY' || node.operator === 'IS_NOT_EMPTY') {
    return `${fieldLabel} ${opLabel}`
  }
  const suffix = node.caseSensitive ? ` [${t('admin.retentionRules.caseSensitiveShort')}]` : ''
  return `${fieldLabel} ${opLabel} "${node.value ?? ''}"${suffix}`
}

const expressionPreview = computed(() => summarizeNode(editor.filterExpression, true))

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    rules.value = await adminApi.retentionRules()
  } catch (error) {
    loadError.value = errorMessage(error, t('common.loadFailed'))
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  editor.targetType = activeTarget.value
  editor.name = ''
  editor.enabled = true
  editor.priority = 0
  editor.durationAmount = activeTarget.value === 'BAN_HISTORY' ? 30 : 3
  editor.durationUnit = 'days'
  editor.filterExpression = createEmptyRoot()
  modalVisible.value = true
}

function openEdit(rule: DataRetentionRule) {
  editingId.value = rule.id
  editor.targetType = rule.targetType
  editor.name = rule.name
  editor.enabled = rule.enabled
  editor.priority = rule.priority
  const split = splitDuration(rule.retentionMs)
  editor.durationAmount = split.amount
  editor.durationUnit = split.unit
  editor.filterExpression = cloneNode(rule.filterExpression)
  modalVisible.value = true
}

function validateNode(node: RetentionFilterNode, isRoot: boolean): string | null {
  if (node.type === 'GROUP') {
    const children = node.children ?? []
    if (!isRoot && children.length === 0) {
      return t('admin.retentionRules.validation.emptyNestedGroup')
    }
    for (const child of children) {
      const error = validateNode(child, false)
      if (error) return error
    }
    return null
  }
  if (!node.field) {
    return t('admin.retentionRules.validation.invalidCondition')
  }
  if (node.operator !== 'IS_EMPTY' && node.operator !== 'IS_NOT_EMPTY') {
    if (!node.value || node.value.length === 0) {
      return t('admin.retentionRules.validation.valueRequired')
    }
    if (
      ['to_peer_traffic', 'from_peer_traffic', 'to_peer_traffic_offset', 'from_peer_traffic_offset'].includes(
        node.field,
      ) &&
      !/^-?\d+$/.test(node.value.trim())
    ) {
      return t('admin.retentionRules.validation.numericRequired')
    }
  }
  return null
}

async function save() {
  const trimmedName = editor.name.trim()
  if (!trimmedName) {
    Message.warning(t('admin.retentionRules.validation.nameRequired'))
    return
  }
  const retentionMs = computedRetentionMs.value
  if (retentionMs < MIN_RETENTION_MS || retentionMs > MAX_RETENTION_MS) {
    Message.warning(t('admin.retentionRules.validation.retentionRange'))
    return
  }
  const filterError = validateNode(editor.filterExpression, true)
  if (filterError) {
    Message.warning(filterError)
    return
  }

  saving.value = true
  try {
    const payload = {
      targetType: editor.targetType,
      name: trimmedName,
      enabled: editor.enabled,
      priority: editor.priority,
      retentionMs,
      filterExpression: cloneNode(editor.filterExpression),
    }
    if (editingId.value == null) {
      await adminApi.createRetentionRule(payload)
    } else {
      await adminApi.updateRetentionRule(editingId.value, payload)
    }
    modalVisible.value = false
    Message.success(t('admin.retentionRules.saved'))
    await load()
  } catch (error) {
    notifyRequestError(error, t('common.requestFailed'))
  } finally {
    saving.value = false
  }
}

async function toggleEnabled(rule: DataRetentionRule, enabled: boolean) {
  try {
    await adminApi.updateRetentionRule(rule.id, {
      targetType: rule.targetType,
      name: rule.name,
      enabled,
      priority: rule.priority,
      retentionMs: rule.retentionMs,
      filterExpression: rule.filterExpression,
    })
    Message.success(t('admin.retentionRules.saved'))
    await load()
  } catch (error) {
    notifyRequestError(error, t('common.requestFailed'))
  }
}

async function removeRule(rule: DataRetentionRule) {
  try {
    await adminApi.deleteRetentionRule(rule.id)
    Message.success(t('admin.retentionRules.deleted'))
    await load()
  } catch (error) {
    notifyRequestError(error, t('common.requestFailed'))
  }
}

onMounted(load)
</script>

<template>
  <a-card class="surface-card" :title="t('admin.retentionRules.title')">
    <template #extra>
      <a-space>
        <a-button size="small" :loading="loading" @click="load">
          <template #icon><IconRefresh /></template>
          {{ t('admin.common.refresh') }}
        </a-button>
        <a-button type="primary" size="small" @click="openCreate">
          <template #icon><IconPlus /></template>
          {{ t('admin.retentionRules.create') }}
        </a-button>
      </a-space>
    </template>

    <p class="section-description">
      {{ t('admin.retentionRules.description') }}
    </p>

    <a-tabs v-model:active-key="activeTarget" type="rounded" class="target-tabs">
      <a-tab-pane key="BAN_HISTORY" :title="t('admin.retentionRules.targets.BAN_HISTORY')" />
      <a-tab-pane key="SWARM_TRACKER" :title="t('admin.retentionRules.targets.SWARM_TRACKER')" />
    </a-tabs>

    <a-alert v-if="loadError" type="error" show-icon class="rules-alert">
      {{ loadError }}
    </a-alert>

    <a-table
      :loading="loading"
      :columns="columns"
      :data="filteredRules"
      :pagination="false"
      :scroll="{ x: 860 }"
      row-key="id"
    >
      <template #empty>
        <a-empty :description="t('admin.retentionRules.empty')" />
      </template>

      <template #name="{ record }">
        <div class="rule-name-cell">
          <strong>{{ record.name }}</strong>
          <span class="rule-updated">
            {{ formatDate(record.updatedAt) }}
          </span>
        </div>
      </template>

      <template #status="{ record }">
        <a-switch
          size="small"
          :model-value="record.enabled"
          @change="(value) => toggleEnabled(record, Boolean(value))"
        />
      </template>

      <template #retention="{ record }">
        <a-tag color="arcoblue" size="small">
          {{ formatDuration(record.retentionMs) }}
        </a-tag>
      </template>

      <template #filter="{ record }">
        <code class="filter-summary">{{ summarizeNode(record.filterExpression, true) }}</code>
      </template>

      <template #actions="{ record }">
        <a-space size="mini">
          <a-button size="mini" @click="openEdit(record)">
            <template #icon><IconEdit /></template>
            {{ t('admin.common.edit') }}
          </a-button>
          <a-popconfirm
            :content="t('admin.retentionRules.deleteConfirm')"
            type="warning"
            @ok="removeRule(record)"
          >
            <a-button size="mini" status="danger">
              <template #icon><IconDelete /></template>
              {{ t('admin.common.delete') }}
            </a-button>
          </a-popconfirm>
        </a-space>
      </template>
    </a-table>

    <a-modal
      v-model:visible="modalVisible"
      :title="editingId == null ? t('admin.retentionRules.createTitle') : t('admin.retentionRules.editTitle')"
      :ok-loading="saving"
      width="780px"
      unmount-on-close
      @ok="save"
    >
      <a-form :model="editor" layout="vertical">
        <div class="editor-grid">
          <a-form-item :label="t('admin.retentionRules.columns.name')" required>
            <a-input
              v-model="editor.name"
              :max-length="128"
              :placeholder="t('admin.retentionRules.namePlaceholder')"
            />
          </a-form-item>

          <a-form-item :label="t('admin.retentionRules.columns.priority')">
            <a-input-number v-model="editor.priority" :min="-10000" :max="10000" :precision="0" />
            <template #extra>{{ t('admin.retentionRules.priorityHelp') }}</template>
          </a-form-item>
        </div>

        <div class="editor-grid">
          <a-form-item :label="t('admin.retentionRules.columns.retention')" required>
            <div class="duration-row">
              <a-input-number
                v-model="editor.durationAmount"
                :min="1"
                :precision="0"
                class="duration-amount"
              />
              <a-select v-model="editor.durationUnit" class="duration-unit">
                <a-option value="days">{{ t('admin.retentionRules.units.days') }}</a-option>
                <a-option value="hours">{{ t('admin.retentionRules.units.hours') }}</a-option>
                <a-option value="minutes">{{ t('admin.retentionRules.units.minutes') }}</a-option>
              </a-select>
            </div>
            <template #extra>
              {{
                t('admin.retentionRules.durationPreview', {
                  duration: formatDuration(computedRetentionMs),
                  ms: computedRetentionMs,
                })
              }}
            </template>
          </a-form-item>

          <a-form-item :label="t('admin.retentionRules.columns.status')">
            <a-switch v-model="editor.enabled" />
          </a-form-item>
        </div>

        <a-form-item :label="t('admin.retentionRules.filterBuilderLabel')">
          <div class="builder-wrap">
            <RetentionFilterNodeEditor
              :node="editor.filterExpression"
              :target-type="editor.targetType"
              :total-conditions="totalConditions"
            />
            <div class="preview-box">
              <span class="preview-label">{{ t('admin.retentionRules.expressionPreview') }}</span>
              <code>{{ expressionPreview }}</code>
            </div>
          </div>
        </a-form-item>
      </a-form>
    </a-modal>
  </a-card>
</template>

<style scoped>
.section-description {
  margin: -4px 0 14px;
  color: var(--color-text-3);
  font-size: 12px;
  line-height: 1.65;
}

.target-tabs {
  margin-bottom: 12px;
}

.rules-alert {
  margin-bottom: 12px;
}

.rule-name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.rule-updated {
  color: var(--color-text-3);
  font-size: 11px;
}

.filter-summary {
  display: inline-block;
  max-width: 100%;
  overflow-wrap: anywhere;
  font-size: 12px;
  color: var(--color-text-2);
}

.editor-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}

.duration-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

.duration-amount {
  flex: 1 1 auto;
}

.duration-unit {
  width: 110px;
  flex: 0 0 auto;
}

.builder-wrap {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.preview-box {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 10px;
  background: var(--color-fill-1);
  border-radius: var(--app-radius);
  font-size: 12px;
}

.preview-label {
  color: var(--color-text-3);
}

.preview-box code {
  overflow-wrap: anywhere;
  color: var(--color-text-1);
}

@media (max-width: 720px) {
  .editor-grid {
    grid-template-columns: 1fr;
  }
}
</style>
