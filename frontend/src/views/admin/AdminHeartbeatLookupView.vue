<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { adminApi } from '@/api/admin'
import type { AdminPage, HeartbeatApplicationMatch, HeartbeatIpMatch } from '@/api/adminTypes'
import { ApiError } from '@/api/http'
import PageHeader from '@/components/PageHeader.vue'
import TablePager from '@/components/TablePager.vue'
import { useFormatters } from '@/utils/format'

type LookupMode = 'ip' | 'app'

const { t } = useI18n()
const { formatDate, formatNumber } = useFormatters()
const mode = ref<LookupMode>('ip')
const input = ref('')
const appliedQuery = ref('')
const pageSize = ref(20)
const loading = ref(false)
const error = ref<'invalidIp' | 'invalidAppId' | 'loadError' | ''>('')
const appResult = ref<AdminPage<HeartbeatApplicationMatch> | null>(null)
const ipResult = ref<AdminPage<HeartbeatIpMatch> | null>(null)
let latestRequest = 0

async function load(page: number) {
  const request = ++latestRequest
  loading.value = true
  error.value = ''
  try {
    if (mode.value === 'ip') {
      const data = await adminApi.heartbeatApplications({ ip: appliedQuery.value, page, size: pageSize.value })
      if (request !== latestRequest) return
      appResult.value = data
      ipResult.value = null
    } else {
      const data = await adminApi.heartbeatIps({ appId: appliedQuery.value, page, size: pageSize.value })
      if (request !== latestRequest) return
      ipResult.value = data
      appResult.value = null
    }
  } catch (cause) {
    if (request !== latestRequest) return
    appResult.value = null
    ipResult.value = null
    if (cause instanceof ApiError && cause.status === 400) {
      error.value = mode.value === 'ip' ? 'invalidIp' : 'invalidAppId'
    } else {
      error.value = 'loadError'
    }
  } finally {
    if (request === latestRequest) loading.value = false
  }
}

function search() {
  appliedQuery.value = input.value.trim()
  appResult.value = null
  ipResult.value = null
  if (!appliedQuery.value) {
    latestRequest++
    loading.value = false
    error.value = mode.value === 'ip' ? 'invalidIp' : 'invalidAppId'
    return
  }
  void load(1)
}

function switchMode(nextMode: LookupMode) {
  if (mode.value === nextMode) return
  mode.value = nextMode
  latestRequest++
  loading.value = false
  error.value = ''
  input.value = ''
  appliedQuery.value = ''
  appResult.value = null
  ipResult.value = null
}

function lookupAppIps(appId: string) {
  mode.value = 'app'
  input.value = appId
  search()
}

function lookupIpApps(ip: string) {
  mode.value = 'ip'
  input.value = ip
  search()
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
      <a-radio-group :model-value="mode" type="button" @change="switchMode($event as LookupMode)">
        <a-radio value="ip">{{ t('admin.heartbeatLookup.modeByIp') }}</a-radio>
        <a-radio value="app">{{ t('admin.heartbeatLookup.modeByApp') }}</a-radio>
      </a-radio-group>

      <label for="heartbeat-lookup-input">
        {{ mode === 'ip' ? t('admin.heartbeatLookup.ip') : t('admin.heartbeatLookup.appId') }}
      </label>
      <div class="heartbeat-search-controls">
        <a-input
          v-model="input"
          :placeholder="mode === 'ip' ? t('admin.heartbeatLookup.placeholder') : t('admin.heartbeatLookup.appPlaceholder')"
          :error="error === 'invalidIp' || error === 'invalidAppId'"
          :input-attrs="{ id: 'heartbeat-lookup-input', autocomplete: 'off', spellcheck: 'false' }"
          allow-clear
        />
        <a-button type="primary" html-type="submit" :loading="loading">
          {{ t('admin.heartbeatLookup.search') }}
        </a-button>
      </div>
      <a-alert v-if="error" type="error">{{ t(`admin.heartbeatLookup.${error}`) }}</a-alert>
    </form>

    <section v-if="mode === 'ip' && (loading || appResult)" class="table-card surface-card heartbeat-results">
      <p class="heartbeat-results-scope">{{ t('admin.heartbeatLookup.results', { ip: appliedQuery }) }}</p>
      <a-table
        :data="appResult?.records ?? []"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: 670 }"
        row-key="appId"
      >
        <template #columns>
          <a-table-column :title="t('admin.heartbeatLookup.app')" :width="180">
            <template #cell="{ record }">
              <a-link class="heartbeat-jump-link" @click="lookupAppIps(record.appId)">
                <strong>{{ record.appId }}</strong>
              </a-link>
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
        v-if="appResult"
        :current="appResult.current"
        :page-size="appResult.size"
        :total="appResult.total"
        :records-length="appResult.records.length"
        @change="load"
        @page-size-change="changePageSize"
      />
    </section>

    <section v-if="mode === 'app' && (loading || ipResult)" class="table-card surface-card heartbeat-results">
      <p class="heartbeat-results-scope">{{ t('admin.heartbeatLookup.appResults', { appId: appliedQuery }) }}</p>
      <a-table
        :data="ipResult?.records ?? []"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: 820 }"
        row-key="ip"
      >
        <template #columns>
          <a-table-column :title="t('admin.heartbeatLookup.ipAddress')" :width="180">
            <template #cell="{ record }">
              <a-link class="heartbeat-jump-link" @click="lookupIpApps(record.ip)">
                <strong>{{ record.ip }}</strong>
              </a-link>
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.heartbeatLookup.app')" :width="170">
            <template #cell="{ record }">
              <strong>{{ record.appId }}</strong>
              <small v-if="record.appComment" class="heartbeat-row-detail">{{ record.appComment }}</small>
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.heartbeatLookup.owner')" :width="160">
            <template #cell="{ record }">
              <strong>{{ record.ownerNickname }}</strong>
              <small class="heartbeat-row-detail">{{ t('admin.heartbeatLookup.ownerId', { id: record.ownerId }) }}</small>
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.heartbeatLookup.firstSeen')" :width="160">
            <template #cell="{ record }">{{ formatDate(record.firstSeenAt) }}</template>
          </a-table-column>
          <a-table-column :title="t('admin.heartbeatLookup.lastHeartbeat')" :width="160">
            <template #cell="{ record }">{{ formatDate(record.lastSeenAt) }}</template>
          </a-table-column>
        </template>
        <template #empty>
          <a-empty v-if="!loading" :description="t('admin.heartbeatLookup.emptyIps')" />
        </template>
      </a-table>
      <TablePager
        v-if="ipResult"
        :current="ipResult.current"
        :page-size="ipResult.size"
        :total="ipResult.total"
        :records-length="ipResult.records.length"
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
  justify-items: start;
}

.heartbeat-search-controls {
  display: grid;
  grid-template-columns: minmax(0, 380px) auto;
  justify-content: start;
  gap: 8px;
  width: 100%;
}

.heartbeat-results-scope {
  margin: 0 0 12px;
}

.heartbeat-results-scope,
.heartbeat-results :deep(td) {
  overflow-wrap: anywhere;
}

.heartbeat-jump-link {
  padding: 0;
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
