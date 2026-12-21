<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message, Modal } from '@arco-design/web-vue'
import { adminApi } from '@/api/admin'
import { useSessionStore } from '@/stores/session'
import type { TableColumnData } from '@arco-design/web-vue'
import { IconExclamationCircle, IconRefresh, IconSearch } from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import PeerTextInput from '@/components/PeerTextInput.vue'
import DataExportButton from '@/components/DataExportButton.vue'
import EmptyState from '@/components/EmptyState.vue'
import TablePager from '@/components/TablePager.vue'
import { historyApi } from '@/api'
import type { ClientDiscoveryQuery, ClientDiscoveryRecord } from '@/api/types'
import { usePagedQuery } from '@/composables/usePagedQuery'
import { useFormatters } from '@/utils/format'
import { defaultPeerText, peerTextFilters } from '@/utils/peerRecords'

const { t } = useI18n()
const { formatDate } = useFormatters()
const session = useSessionStore()
const cleaning = ref(false)
const clientTypes = ref<string[]>([])
const defaults = {
  ...defaultPeerText(),
  clientType: '',
  clientSemver: '',
}
const form = reactive({ ...defaults })

type Filters = Omit<ClientDiscoveryQuery, 'page' | 'size' | 'sortBy' | 'sortOrder'>

function buildQuery(): Filters {
  return {
    ...peerTextFilters(form),
    clientType: form.clientType || undefined,
    clientSemver: form.clientSemver.trim() || undefined,
  }
}

const {
  records,
  appliedQuery,
  canExport,
  submitSearch,
  loading,
  page,
  pageSize,
  total,
  search,
  failure,
  retry,
  changePage,
  changePageSize,
  changeSort,
  sortableColumn,
} = usePagedQuery<ClientDiscoveryRecord, Filters>(
  historyApi.queryClientDiscovery,
  buildQuery,
  { pageSize: 50, sortBy: 'found_at' },
)

const columns = computed<TableColumnData[]>(() => [
  {
    title: t('clientDiscovery.peerId'),
    ...sortableColumn('peer_id'),
    slotName: 'peerId',
    width: 300,
  },
  {
    title: t('clientDiscovery.peerClientName'),
    ...sortableColumn('peer_client_name'),
    slotName: 'peerClientName',
    width: 240,
  },
  {
    title: t('clientDiscovery.clientType'),
    ...sortableColumn('client_type'),
    slotName: 'clientType',
    width: 180,
  },
  {
    title: t('clientDiscovery.clientSemver'),
    ...sortableColumn('client_semver'),
    slotName: 'clientSemver',
    width: 180,
  },
  {
    title: t('clientDiscovery.foundAt'),
    ...sortableColumn('found_at'),
    slotName: 'foundAt',
    width: 190,
  },
])

function confirmCleanup() {
  Modal.warning({
    title: t('clientDiscovery.cleanup'),
    content: t('clientDiscovery.cleanupConfirm'),
    okText: t('clientDiscovery.cleanup'),
    okButtonProps: { status: 'danger' },
    hideCancel: false,
    onOk: async () => {
      if (cleaning.value) return
      cleaning.value = true
      try {
        const { deleted } = await adminApi.deleteUnknownClients()
        Message.success(t('clientDiscovery.cleaned', { count: deleted }))
        await reload(changePage(1))
      } catch {
        Message.error(t('clientDiscovery.cleanupFailed'))
      } finally {
        cleaning.value = false
      }
    },
  })
}

function reset() {
  Object.assign(form, defaults)
  search()
}

async function reload(query: Promise<void>) {
  const [optionsResult] = await Promise.allSettled([
    historyApi.clientDiscoveryOptions(),
    query,
  ])
  if (optionsResult.status === 'fulfilled') {
    clientTypes.value = optionsResult.value.clientTypes
  }
}

onMounted(() => reload(search()))
</script>

<template>
  <div class="page-stack">
    <PageHeader
      :title="t('clientDiscovery.title')"
      :description="t('clientDiscovery.description')"
    />

    <a-card class="surface-card filter-card">
      <a-form :model="form" layout="vertical" @submit="submitSearch">
        <a-row :gutter="16">
          <a-col :xs="24" :sm="12" :lg="6">
            <PeerTextInput v-model="form.peerId" v-model:mode="form.peerIdMatchMode" :label="t('clientDiscovery.peerId')" />
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <PeerTextInput
              v-model="form.peerClientName" v-model:mode="form.peerClientNameMatchMode"
              :label="t('clientDiscovery.peerClientName')"
            />
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('clientDiscovery.clientType')">
              <a-select
                v-model="form.clientType"
                :placeholder="t('clientDiscovery.allTypes')"
                allow-search
                allow-clear
              >
                <a-option
                  v-for="clientType in clientTypes"
                  :key="clientType"
                  :value="clientType"
                >
                  {{ clientType }}
                </a-option>
              </a-select>
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('clientDiscovery.clientSemver')">
              <a-input
                v-model="form.clientSemver"
                :placeholder="t('clientDiscovery.fuzzyHint')"
                allow-clear
              />
            </a-form-item>
          </a-col>
        </a-row>
        <div class="filter-actions" style="flex-wrap: wrap">
          <a-button
            v-if="session.user?.admin || session.user?.moderator"
            status="danger"
            :loading="cleaning"
            :disabled="loading"
            @click="confirmCleanup"
          >
            {{ t('clientDiscovery.cleanup') }}
          </a-button>
          <a-button @click="reset">
            <template #icon><IconRefresh /></template>
            {{ t('common.reset') }}
          </a-button>
          <DataExportButton category="CLIENTS" :filters="appliedQuery" :disabled="loading || !canExport" />
          <a-button type="primary" html-type="submit">
            <template #icon><IconSearch /></template>
            {{ t('common.query') }}
          </a-button>
        </div>
      </a-form>
    </a-card>

    <a-card class="surface-card table-card">
      <a-alert v-if="failure" type="error">
        {{ failure }}
        <template #action><a-button size="small" @click="retry">{{ t('common.retry') }}</a-button></template>
      </a-alert>
      <a-table
        v-else
        :columns="columns"
        :data="records"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: 1100 }"
        row-key="hash"
        stripe
        @sorter-change="changeSort"
      >
        <template #empty>
          <EmptyState
            :title="t('clientDiscovery.emptyTitle')"
            :description="t('clientDiscovery.emptyText')"
          />
        </template>
        <template #peerId="{ record }">
          <code class="mono">{{ record.peerId || 'N/A' }}</code>
        </template>
        <template #peerClientName="{ record }">
          {{ record.peerClientName || 'N/A' }}
        </template>
        <template #clientType="{ record }">
          <a-tooltip v-if="record.clientType && record.suspicious" :content="t('clientFeatures.warning')">
            <a-tag color="gold" tabindex="0" :aria-label="record.clientType + ' ' + t('clientFeatures.warning')">
              <icon-exclamation-circle /> {{ record.clientType }}
            </a-tag>
          </a-tooltip>
          <a-tag v-else-if="record.clientType" color="arcoblue">{{ record.clientType }}</a-tag>
          <span v-else class="muted">N/A</span>
        </template>
        <template #clientSemver="{ record }">
          {{ record.clientSemver || 'N/A' }}
        </template>
        <template #foundAt="{ record }">{{ formatDate(record.foundAt) }}</template>
      </a-table>
      <TablePager
        v-if="!failure"
        :current="page"
        :page-size="pageSize"
        :total="total"
        :records-length="records.length"
        @change="changePage"
        @page-size-change="changePageSize"
      />
    </a-card>
  </div>
</template>
