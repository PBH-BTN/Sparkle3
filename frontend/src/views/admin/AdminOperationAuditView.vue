<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { type TableColumnData } from '@arco-design/web-vue'
import PageHeader from '@/components/PageHeader.vue'
import TablePager from '@/components/TablePager.vue'
import { adminApi } from '@/api/admin'
import type { OperationAuditEntry, OperationAuditQuery } from '@/api/adminTypes'
import { useFormatters } from '@/utils/format'

const { t } = useI18n()
const { formatDate } = useFormatters()
const fields = [
  { field: 'role', values: ['USER', 'MODERATOR', 'ADMIN', 'SYSTEM'] },
  { field: 'module', values: ['ACCOUNT', 'USERS', 'APPLICATIONS', 'CONTENT', 'MEMBERSHIPS', 'CONFIGURATION', 'TASKS', 'DATA', 'INTEGRATIONS'] },
  { field: 'operation', values: ['CREATE', 'UPDATE', 'DELETE', 'EXECUTE'] },
  { field: 'outcome', values: ['SUCCEEDED', 'SUBMITTED', 'REJECTED', 'FAILED', 'SKIPPED'] },
  { field: 'targetType', values: ['USER', 'APPLICATION', 'COMMENT', 'MESSAGE', 'TOKEN', 'EXPORT', 'ANNOUNCEMENT', 'GROUP', 'RULE', 'LICENSE', 'TASK', 'SETTINGS'] },
  { field: 'anonymized', values: ['true', 'false'] },
] as const
const filters = ref<OperationAuditQuery>({})
const applied = ref<OperationAuditQuery>({})
const records = ref<OperationAuditEntry[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(25)
const loading = ref(false)
const loadError = ref(false)
const filterError = ref('')
const selected = ref<OperationAuditEntry>()
const detailsVisible = ref(false)
let currentRequest = 0

function label(key: string) {
  return t('admin.operationAudit.' + key)
}

function option(field: string, value: string) {
  return label(field + 'Options.' + value)
}

const columns = computed<TableColumnData[]>(() => [
  { title: label('occurredAt'), slotName: 'occurredAt', width: 190 },
  { title: label('actorId'), slotName: 'actor', width: 155 },
  { title: label('role'), slotName: 'role', width: 115 },
  { title: label('module'), slotName: 'module', width: 128 },
  { title: label('operation'), slotName: 'operation', width: 105 },
  { title: label('targetType'), slotName: 'target', width: 155 },
  { title: label('outcome'), slotName: 'outcome', width: 110 },
  { title: label('details'), slotName: 'details', width: 100 },
])

const outcomeColors = { SUCCEEDED: 'green', SUBMITTED: 'arcoblue', REJECTED: 'orange', FAILED: 'red', SKIPPED: 'gray' }

function actor(entry: OperationAuditEntry) {
  if (entry.actorAnonymized) return label('deletedUser')
  return entry.actorId ?? '—'
}

function target(entry: OperationAuditEntry) {
  if (entry.targetAnonymized) return label('anonymizedTarget')
  if (entry.targetType === 'NONE') return '—'
  const name = option('targetType', entry.targetType)
  return entry.targetId ? name + ' #' + entry.targetId : name
}

async function load() {
  const request = ++currentRequest
  loading.value = true
  loadError.value = false
  try {
    const result = await adminApi.operationAudit({ ...applied.value, page: page.value, size: size.value })
    if (request !== currentRequest) return
    records.value = result.records
    total.value = result.total
  } catch {
    if (request !== currentRequest) return
    records.value = []
    total.value = 0
    loadError.value = true
  } finally {
    if (request === currentRequest) loading.value = false
  }
}

function search() {
  const { from, to, actorId, targetId, requestId } = filters.value
  const start = from ? new Date(from) : undefined
  const end = to ? new Date(to) : undefined
  const uid = actorId?.trim()
  const trace = requestId?.trim()
  if ((start && Number.isNaN(start.getTime())) || (end && Number.isNaN(end.getTime()))
      || (start && end && start >= end)) {
    filterError.value = label('invalidRange')
    return
  }
  if (uid && (!/^[1-9][0-9]{0,18}$/.test(uid) || BigInt(uid) > 9223372036854775807n)) {
    filterError.value = label('invalidActor')
    return
  }
  if (trace && !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(trace)) {
    filterError.value = label('invalidRequest')
    return
  }
  filterError.value = ''
  applied.value = {
    ...filters.value,
    from: start?.toISOString(),
    to: end?.toISOString(),
    actorId: uid,
    targetId: targetId?.trim(),
    requestId: trace,
  }
  page.value = 1
  void load()
}

function reset() {
  filters.value = {}
  search()
}

function changePage(value: number) {
  page.value = value
  void load()
}

function changeSize(value: number) {
  size.value = value
  changePage(1)
}

function showDetails(entry: OperationAuditEntry) {
  selected.value = entry
  detailsVisible.value = true
}

onMounted(load)
</script>

<template>
  <div class="page-stack">
    <PageHeader :title="label('title')" :description="label('description')" />

    <a-card class="surface-card">
      <form class="audit-filters" @submit.prevent="search">
        <label class="audit-field">
          <span>{{ label('from') }}</span>
          <input v-model="filters.from" type="datetime-local" />
        </label>
        <label class="audit-field">
          <span>{{ label('to') }}</span>
          <input v-model="filters.to" type="datetime-local" />
        </label>
        <label class="audit-field">
          <span>{{ label('actorId') }}</span>
          <a-input v-model="filters.actorId" inputmode="numeric" allow-clear :max-length="19" />
        </label>
        <label v-for="filter in fields" :key="filter.field" class="audit-field">
          <span>{{ label(filter.field) }}</span>
          <a-select v-model="filters[filter.field]" :placeholder="label('all')" allow-clear>
            <a-option v-for="value in filter.values" :key="value" :value="value">
              {{ option(filter.field, value) }}
            </a-option>
          </a-select>
        </label>
        <label class="audit-field">
          <span>{{ label('targetId') }}</span>
          <a-input v-model="filters.targetId" allow-clear :max-length="128" />
        </label>
        <label class="audit-field audit-request">
          <span>{{ label('requestId') }}</span>
          <a-input v-model="filters.requestId" allow-clear :max-length="36" />
        </label>
        <div class="filter-actions">
          <a-button html-type="submit" type="primary" :loading="loading">{{ t('admin.common.search') }}</a-button>
          <a-button @click="reset">{{ label('reset') }}</a-button>
        </div>
      </form>
      <a-alert v-if="filterError" class="audit-alert" type="warning">{{ filterError }}</a-alert>
    </a-card>

    <a-card class="surface-card table-card">
      <a-alert v-if="loadError" type="error">
        {{ label('loadFailed') }}
        <template #action><a-button size="mini" @click="load">{{ t('admin.common.refresh') }}</a-button></template>
      </a-alert>
      <a-table v-else :columns="columns" :data="records" :loading="loading"
               :pagination="false" :scroll="{ x: 1058 }" row-key="id"
               @row-click="record => showDetails(record as OperationAuditEntry)">
        <template #occurredAt="{ record }">{{ formatDate(record.occurredAt) }}</template>
        <template #actor="{ record }">{{ actor(record) }}</template>
        <template #role="{ record }">{{ option('role', record.role) }}</template>
        <template #module="{ record }">{{ option('module', record.module) }}</template>
        <template #operation="{ record }">{{ option('operation', record.operation) }}</template>
        <template #target="{ record }">{{ target(record) }}</template>
        <template #outcome="{ record }">
          <a-tag :color="outcomeColors[(record as OperationAuditEntry).outcome]">{{ option('outcome', record.outcome) }}</a-tag>
        </template>
        <template #details="{ record }">
          <a-button type="text" size="small" @click.stop="showDetails(record)">{{ label('details') }}</a-button>
        </template>
        <template #empty><a-empty :description="label('noResults')" /></template>
      </a-table>
      <TablePager v-if="!loadError" :current="page" :page-size="size" :total="total" :records-length="records.length"
                  @change="changePage" @page-size-change="changeSize" />
    </a-card>

    <a-modal v-model:visible="detailsVisible" :title="label('details')" :footer="false" width="min(520px, calc(100vw - 24px))">
      <dl v-if="selected" class="audit-details">
        <dt>{{ label('occurredAt') }}</dt><dd>{{ formatDate(selected.occurredAt) }}</dd>
        <dt>{{ label('actorId') }}</dt><dd>{{ actor(selected) }} · {{ option('role', selected.role) }}</dd>
        <dt>{{ label('module') }}</dt><dd>{{ option('module', selected.module) }}</dd>
        <dt>{{ label('operation') }}</dt><dd>{{ option('operation', selected.operation) }}</dd>
        <dt>{{ label('action') }}</dt><dd>{{ selected.action }}</dd>
        <dt>{{ label('targetType') }}</dt><dd>{{ target(selected) }}</dd>
        <dt>{{ label('outcome') }}</dt><dd>{{ option('outcome', selected.outcome) }}</dd>
        <dt>{{ label('requestId') }}</dt><dd>{{ selected.requestId }}</dd>
      </dl>
    </a-modal>
  </div>
</template>

<style scoped>
.audit-filters {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px 16px;
  align-items: end;
}

.audit-field {
  display: grid;
  gap: 6px;
  min-width: 0;
  color: var(--color-text-2);
}

.audit-field input[type='datetime-local'] {
  box-sizing: border-box;
  width: 100%;
  min-height: 32px;
  padding: 4px 10px;
  color: var(--color-text-1);
  font: inherit;
  background: var(--color-fill-2);
  border: 1px solid transparent;
  border-radius: var(--border-radius-small);
}

.audit-request { grid-column: span 2; }
.audit-alert { margin-top: 12px; }
.audit-details {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: 10px 16px;
  margin: 0;
}
.audit-details dt { color: var(--color-text-2); }
.audit-details dd { margin: 0; overflow-wrap: anywhere; }

@media (max-width: 980px) {
  .audit-filters { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (max-width: 720px) {
  .audit-filters { grid-template-columns: minmax(0, 1fr); }
  .audit-request { grid-column: auto; }
}
</style>
