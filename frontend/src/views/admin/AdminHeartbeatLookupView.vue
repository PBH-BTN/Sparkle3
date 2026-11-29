<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { adminApi } from '@/api/admin'
import type { AdminPage, HeartbeatApplicationMatch } from '@/api/adminTypes'
import { ApiError } from '@/api/http'
import PageHeader from '@/components/PageHeader.vue'
import TablePager from '@/components/TablePager.vue'
import { useFormatters } from '@/utils/format'

const { t } = useI18n()
const { formatDate, formatNumber } = useFormatters()
const input = ref('')
const appliedIp = ref('')
const pageSize = ref(20)
const loading = ref(false)
const error = ref<'invalidIp' | 'loadError' | ''>('')
const result = ref<AdminPage<HeartbeatApplicationMatch> | null>(null)
let latestRequest = 0

async function load(page: number) {
  const request = ++latestRequest
  loading.value = true
  error.value = ''
  try {
    const data = await adminApi.heartbeatApplications({ ip: appliedIp.value, page, size: pageSize.value })
    if (request !== latestRequest) return
    result.value = data
  } catch (cause) {
    if (request !== latestRequest) return
    result.value = null
    error.value = cause instanceof ApiError && cause.status === 400 ? 'invalidIp' : 'loadError'
  } finally {
    if (request === latestRequest) loading.value = false
  }
}

function search() {
  appliedIp.value = input.value.trim()
  result.value = null
  if (!appliedIp.value) {
    latestRequest++
    loading.value = false
    error.value = 'invalidIp'
    return
  }
  void load(1)
}

function changePageSize(size: number) {
  pageSize.value = size
  void load(1)
}
</script>

<template>
  <div class="page-stack">
    <PageHeader
      :title="t('admin.organization.pages.heartbeat-lookup')"
      :description="t('admin.heartbeatLookup.description')"
    />

    <form class="surface-card heartbeat-search" @submit.prevent="search">
      <label for="heartbeat-lookup-ip">{{ t('admin.heartbeatLookup.ip') }}</label>
      <div class="heartbeat-search-controls">
        <a-input
          v-model="input"
          :placeholder="t('admin.heartbeatLookup.placeholder')"
          :error="error === 'invalidIp'"
          :input-attrs="{ id: 'heartbeat-lookup-ip', autocomplete: 'off', spellcheck: 'false' }"
          allow-clear
        />
        <a-button type="primary" html-type="submit" :loading="loading">
          {{ t('admin.heartbeatLookup.search') }}
        </a-button>
      </div>
      <a-alert v-if="error" type="error">{{ t(`admin.heartbeatLookup.${error}`) }}</a-alert>
    </form>

    <section v-if="loading || result" class="table-card surface-card heartbeat-results">
      <p class="heartbeat-results-scope">{{ t('admin.heartbeatLookup.results', { ip: appliedIp }) }}</p>
      <a-table
        :data="result?.records ?? []"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: 670 }"
        row-key="appId"
      >
        <template #columns>
          <a-table-column :title="t('admin.heartbeatLookup.app')" :width="180">
            <template #cell="{ record }">
              <strong>{{ record.appId }}</strong>
              <small v-if="record.appComment" class="heartbeat-row-detail">{{ record.appComment }}</small>
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.heartbeatLookup.owner')" :width="170">
            <template #cell="{ record }">
              <strong>{{ record.ownerNickname }}</strong>
              <small class="heartbeat-row-detail">{{ t('admin.heartbeatLookup.ownerId', { id: record.ownerId }) }}</small>
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.heartbeatLookup.matchedIps')" :width="140">
            <template #cell="{ record }">{{ formatNumber(record.matchedIpCount) }}</template>
          </a-table-column>
          <a-table-column :title="t('admin.heartbeatLookup.lastHeartbeat')" :width="180">
            <template #cell="{ record }">{{ formatDate(record.lastSeenAt) }}</template>
          </a-table-column>
        </template>
        <template #empty>
          <a-empty v-if="!loading" :description="t('admin.heartbeatLookup.empty')" />
        </template>
      </a-table>
      <TablePager
        v-if="result"
        :current="result.current"
        :page-size="result.size"
        :total="result.total"
        :records-length="result.records.length"
        @change="load"
        @page-size-change="changePageSize"
      />
    </section>
  </div>
</template>

<style scoped>
.heartbeat-search {
  display: grid;
  gap: 8px;
  padding: 16px;
}

.heartbeat-search-controls {
  display: grid;
  grid-template-columns: minmax(0, 380px) auto;
  justify-content: start;
  gap: 8px;
}

.heartbeat-results-scope {
  margin: 0 0 12px;
}

.heartbeat-results-scope,
.heartbeat-results :deep(td) {
  overflow-wrap: anywhere;
}

.heartbeat-row-detail {
  display: block;
  color: var(--color-text-2);
}

@media (max-width: 720px) {
  .heartbeat-search-controls {
    grid-template-columns: minmax(0, 1fr);
    justify-content: stretch;
  }
}
</style>
