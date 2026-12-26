<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import TorrentIdCell from '@/components/TorrentIdCell.vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import type { EChartsCoreOption } from 'echarts/core'
import { Message, type FormInstance, type TableColumnData } from '@arco-design/web-vue'
import {
  IconCode,
  IconLock,
  IconRefresh,
  IconSearch,
  IconTag,
} from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import IpTags from '@/components/IpTags.vue'
import IpTagDialog from '@/components/admin/IpTagDialog.vue'
import UserIpTagDialog from '@/components/UserIpTagDialog.vue'
import GeoIpCell from '@/components/GeoIpCell.vue'
import GeoIpFilters from '@/components/GeoIpFilters.vue'
import PeerTextInput from '@/components/PeerTextInput.vue'
import DataExportButton from '@/components/DataExportButton.vue'
import SuspensionModal from '@/components/admin/SuspensionModal.vue'
import EmptyState from '@/components/EmptyState.vue'
import EChart from '@/components/EChart.vue'
import TablePager from '@/components/TablePager.vue'
import { historyApi } from '@/api'
import { adminApi } from '@/api/admin'
import type {
  BanHistoryQuery,
  BanHistoryRecord,
  BanPeerInsightsResponse,
  GeoIpFilter,
} from '@/api/types'
import { usePagedQuery } from '@/composables/usePagedQuery'
import { useStickyTableColumn } from '@/composables/useStickyTableColumn'
import { useSessionStore } from '@/stores/session'
import { distributionPieOption } from '@/utils/charts'
import { notifyRequestError } from '@/api/http'
import { useFormatters } from '@/utils/format'
import {
  defaultPeerText, geoIpFilters, integerFilterRule, peerTextFilters, queryTime, shortModuleName, type TimeRange,
} from '@/utils/peerRecords'

const tagDialog = ref<InstanceType<typeof IpTagDialog>>()
const userTagDialog = ref<InstanceType<typeof UserIpTagDialog>>()
function openQuickTag(networks: string[]) {
  if (canManage.value) tagDialog.value?.open(networks)
  else if (session.user) userTagDialog.value?.open(networks)
}
const canManage = computed(() => !!(session.user?.admin || session.user?.moderator))
const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const {
  formatDate,
  formatBytes,
  formatProgress,
} = useFormatters()
const moduleNames = ref<string[]>([])
const structuredRecord = ref<BanHistoryRecord | null>(null)
const structuredVisible = ref(false)
const quickBanVisible = ref(false)
const quickBanSaving = ref(false)
const quickBanUserappId = ref<number | null>(null)
const peerInsights = ref<BanPeerInsightsResponse | null>(null)
const peerInsightsLoading = ref(false)
const peerInsightDays = ref(7)

const defaults = {
  timeRange: undefined as TimeRange | undefined,
  torrentId: '',
  peerIp: '',
  peerPort: undefined as number | undefined,
  ...defaultPeerText(),
  modules: [] as string[],
  rule: '',
  description: '',
}
const form = reactive({ ...defaults, geoIp: {} as GeoIpFilter })
const formRef = ref<FormInstance>()
const integerRule = computed(() => integerFilterRule(t('peerFilters.integerHint')))

type BanQueryFilters = Omit<BanHistoryQuery, 'page' | 'size' | 'sortBy' | 'sortOrder'>

function buildQuery(): BanQueryFilters {
  const rule = form.rule.trim() || undefined
  const description = form.description.trim() || undefined
  const filters: BanQueryFilters = {
    populateTimeStart: queryTime(form.timeRange?.[0]),
    populateTimeEnd: queryTime(form.timeRange?.[1]),
    torrentId: form.torrentId.trim() || undefined,
    peerIp: form.peerIp.trim() || undefined,
    geoIp: geoIpFilters(form.geoIp),
    peerPort: form.peerPort,
    ...peerTextFilters(form),
    modules: form.modules.length ? [...form.modules] : undefined,
    rule,
    ruleMatchMode: rule ? 'CONTAINS' : undefined,
    description,
    descriptionMatchMode: description ? 'CONTAINS' : undefined,
  }
  // Keep the default browse view uncounted when pagination adds the effective date bounds.
  if (Object.values(filters).every((value) => value == null)) filters.skipCount = true
  return filters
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
} = usePagedQuery<BanHistoryRecord, BanQueryFilters>(
  historyApi.queryBanHistory,
  buildQuery,
  { pageSize: 50, sortBy: 'populate_time' },
)

const columns = computed<TableColumnData[]>(() => {
  const result: TableColumnData[] = [
    {
    title: t('banHistory.populateTime'),
    ...sortableColumn('populate_time'),
    slotName: 'populateTime',
    width: 180,
    },
    {
    title: t('banHistory.torrentId'),
    ...sortableColumn('torrent_id'),
    slotName: 'torrentId',
    width: 120,
    },
    {
    title: t('banHistory.peerIp'),
    ...sortableColumn('peer_ip'),
    slotName: 'peerIp',
    width: 170,
    ellipsis: true,
    cellClass: 'sticky-left-col',
    },
    { title: t('ipTags.column'), slotName: 'ipTags', width: 190 },
    {
    title: t('banHistory.peerPort'),
    ...sortableColumn('peer_port'),
    slotName: 'peerPort',
    width: 100,
    },
    {
    title: t('banHistory.peerId'),
    ...sortableColumn('peer_id'),
    slotName: 'peerId',
    width: 170,
    ellipsis: true,
    },
    {
    title: t('banHistory.peerClientName'),
    ...sortableColumn('peer_client_name'),
    slotName: 'peerClientName',
    width: 170,
    ellipsis: true,
    },
    {
    title: t('banHistory.progress'),
    ...sortableColumn('peer_progress'),
    slotName: 'progress',
    width: 100,
    },
    { title: t('banHistory.fromPeerTraffic'), slotName: 'fromPeerTraffic', width: 170 },
    { title: t('banHistory.toPeerTraffic'), slotName: 'toPeerTraffic', width: 170 },
    { title: t('banHistory.geoIp'), slotName: 'geoIp', width: 170, ellipsis: true },
    {
    title: t('banHistory.moduleName'),
    ...sortableColumn('module_name'),
    slotName: 'moduleName',
    width: 220,
    ellipsis: true,
    },
    {
    title: t('banHistory.rule'),
    ...sortableColumn('rule'),
    slotName: 'rule',
    width: 220,
    ellipsis: true,
    },
    {
    title: t('banHistory.descriptionField'),
    dataIndex: 'description',
    slotName: 'descriptionField',
    width: 300,
    ellipsis: true,
    },
    { title: '', slotName: 'details', width: 70, fixed: 'right' },
  ]
  if (session.user?.admin) {
    result.splice(1, 0, {
      title: t('banHistory.userAppId'),
      slotName: 'userAppId',
      width: 135,
    })
  }
  return result
})

const tableWrapRef = ref<HTMLElement | null>(null)
const { stuck: peerIpStuck } = useStickyTableColumn(
  tableWrapRef,
  () => [columns.value.length, Boolean(failure.value)],
)

const peerVersionOption = computed<EChartsCoreOption>(() =>
  distributionPieOption(
    t('banHistory.peerVersionsTitle'),
    (peerInsights.value?.ipVersions ?? []).map((item) => ({
      name: item.name,
      value: item.peers,
    })),
  ),
)

function reset() {
  Object.assign(form, defaults, { geoIp: {} })
  formRef.value?.clearValidate()
  search()
}

function showStructuredData(record: BanHistoryRecord) {
  structuredRecord.value = record
  structuredVisible.value = true
}

function openQuickBan(record: BanHistoryRecord) {
  if (!record.userappId) return
  quickBanUserappId.value = record.userappId
  quickBanVisible.value = true
}

async function submitQuickBan(reason: string, unbanAt: string | null) {
  if (!quickBanUserappId.value) return
  quickBanSaving.value = true
  try {
    await adminApi.setApplicationBanned(quickBanUserappId.value, true, reason, unbanAt)
    Message.success(t('banHistory.disabledSuccess'))
    quickBanVisible.value = false
  } catch (error) {
    notifyRequestError(error, t('common.requestFailed'))
  } finally {
    quickBanSaving.value = false
  }
}

async function loadPeerInsights() {
  peerInsightsLoading.value = true
  try {
    peerInsights.value = await historyApi.banPeerInsights(peerInsightDays.value)
  } catch {
    peerInsights.value = null
  } finally {
    peerInsightsLoading.value = false
  }
}

onMounted(async () => {
  const rk = typeof route.query.rk === 'string' ? route.query.rk : ''
  let ranking: Record<string, unknown> | undefined = window.history.state?.banRanking
  if (rk) {
    try {
      const stored = localStorage.getItem(`sparkle:ban-ranking:${rk}`)
      if (stored) {
        ranking = JSON.parse(stored)
        localStorage.removeItem(`sparkle:ban-ranking:${rk}`)
      }
    } catch { /* Storage may be disabled. */ }
    const { rk: _ignored, ...rest } = route.query
    void router.replace({ query: rest })
  }
  if (ranking && typeof ranking === 'object' && typeof ranking.peerIp === 'string') {
    Object.assign(form, ranking)
    if (window.history.state?.banRanking) {
      const { banRanking, ...state } = window.history.state
      window.history.replaceState(state, '')
    }
  }
  loadPeerInsights()
  const [optionsResult] = await Promise.allSettled([
    historyApi.banHistoryOptions(),
    search(),
  ])
  if (optionsResult.status === 'fulfilled') {
    moduleNames.value = optionsResult.value.moduleNames
  }
})
</script>

<template>
  <div class="page-stack">
    <IpTagDialog v-if="canManage" ref="tagDialog" @saved="retry()" />
    <UserIpTagDialog v-else-if="session.user" ref="userTagDialog" @saved="retry()" />
    <PageHeader :title="t('banHistory.title')" :description="t('banHistory.description')" />

    <a-row v-if="peerInsights?.enabled" :gutter="[16, 16]">
      <a-col :xs="24" :xl="12">
        <a-card
          class="surface-card chart-card"
          :title="t('banHistory.peerVersionsTitle')"
        >
          <template #extra>
            <a-radio-group
              v-model="peerInsightDays"
              type="button"
              size="small"
              @change="loadPeerInsights"
            >
              <a-radio :value="1">{{ t('banHistory.range1') }}</a-radio>
              <a-radio :value="3">{{ t('banHistory.range3') }}</a-radio>
              <a-radio :value="7">{{ t('banHistory.range7') }}</a-radio>
            </a-radio-group>
          </template>
          <EChart
            v-if="peerInsights.ipVersions?.some((item) => item.peers > 0)"
            :option="peerVersionOption"
            height="330px"
            :loading="peerInsightsLoading"
            :loading-text="t('common.loading')"
          />
          <a-empty v-else :description="t('banHistory.noInsights')" />
        </a-card>
      </a-col>
    </a-row>

    <a-card class="surface-card filter-card">
      <a-form ref="formRef" :model="form" layout="vertical" @submit-success="submitSearch">
        <a-row :gutter="16">
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item field="torrentId" :rules="integerRule" :label="t('banHistory.torrentId')">
              <a-input v-model="form.torrentId" :input-attrs="{ inputmode: 'numeric' }" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('banHistory.peerIp')">
              <a-input v-model="form.peerIp" :placeholder="t('peerFilters.ipHint')" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('banHistory.peerPort')">
              <a-input-number
                v-model="form.peerPort"
                :min="0"
                :max="65535"
                :precision="0"
                hide-button
                allow-clear
              />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <PeerTextInput v-model="form.peerId" v-model:mode="form.peerIdMatchMode" :label="t('banHistory.peerId')" />
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <PeerTextInput
              v-model="form.peerClientName" v-model:mode="form.peerClientNameMatchMode"
              :label="t('banHistory.peerClientName')"
            />
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('banHistory.moduleName')">
              <a-select
                v-model="form.modules"
                multiple
                :placeholder="t('banHistory.allModules')"
                allow-search
                allow-clear
              >
                <a-option
                  v-for="moduleName in moduleNames"
                  :key="moduleName"
                  :value="moduleName"
                >
                  {{ shortModuleName(moduleName) }}
                </a-option>
              </a-select>
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('banHistory.rule')">
              <a-input v-model="form.rule" :placeholder="t('peerFilters.contains')" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('banHistory.descriptionField')">
              <a-input v-model="form.description" :placeholder="t('peerFilters.contains')" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="24" :lg="12">
            <a-form-item :label="t('banHistory.timeRange')" :extra="t('banHistory.timeHint')">
              <a-range-picker
                v-model="form.timeRange"
                :trigger-props="{ contentClass: 'peer-time-picker' }"
                show-time
                value-format="timestamp"
                style="width: 100%"
              />
            </a-form-item>
          </a-col>
        </a-row>
        <GeoIpFilters v-model="form.geoIp" />
        <div class="filter-actions">
          <a-button @click="reset">
            <template #icon><IconRefresh /></template>
            {{ t('common.reset') }}
          </a-button>
          <DataExportButton category="BANS" :filters="appliedQuery" :disabled="loading || !canExport" />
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
      <div v-else ref="tableWrapRef" :class="{ 'table-sticky-col-stuck': peerIpStuck }">
      <a-table
        :columns="columns"
        :data="records"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: canManage ? 2810 : 2580 }"
        row-key="id"
        stripe
        @sorter-change="changeSort"
      >
        <template #empty>
          <EmptyState
            :title="t('banHistory.emptyTitle')"
            :description="t('banHistory.emptyText')"
          />
        </template>
        <template #populateTime="{ record }">{{ formatDate(record.populateTime) }}</template>
        <template #userAppId="{ record }">
          <div class="userapp-actions">
            <a-tooltip v-if="record.userappSuspended" :content="t('banHistory.userAppSuspended')">
              <IconLock class="userapp-suspended-icon" />
            </a-tooltip>
            <code>{{ record.userappId ?? 'N/A' }}</code>
            <a-tooltip
              v-if="record.userappId && (session.user?.admin || session.user?.moderator)"
              :content="t('banHistory.quickDisable')"
            >
              <a-button
                type="text"
                size="mini"
                status="danger"
                :aria-label="t('banHistory.quickDisable')"
                @click="openQuickBan(record)"
              >
                <template #icon><IconLock /></template>
              </a-button>
            </a-tooltip>
          </div>
        </template>
        <template #torrentId="{ record }">
          <TorrentIdCell :id="record.torrentId" :details="record.torrentDetails" />
        </template>
        <template #peerIp="{ record }">
          <div class="peer-ip-cell">
            <code class="mono table-cell-ellipsis" :title="record.peerIp || ''">
              {{ record.peerIp || 'N/A' }}
            </code>
            <a-tooltip v-if="record.peerIp" :content="t('ipQueryPage.search')">
              <a-button
                type="text"
                size="mini"
                :aria-label="t('ipQueryPage.search')"
                @click="router.push({ name: 'ip-query', query: { q: record.peerIp } })"
              >
                <template #icon><IconSearch /></template>
              </a-button>
            </a-tooltip>
          </div>
        </template>
        <template #peerPort="{ record }">{{ record.peerPort ?? 'N/A' }}</template>
        <template #peerId="{ record }">
          <span class="table-cell-ellipsis mono" :title="record.peerId || ''">
            {{ record.peerId || 'N/A' }}
          </span>
        </template>
        <template #peerClientName="{ record }">
          <span class="table-cell-ellipsis" :title="record.peerClientName || ''">
            {{ record.peerClientName || 'N/A' }}
          </span>
        </template>
        <template #progress="{ record }">{{ formatProgress(record.peerProgress) }}</template>
        <template #fromPeerTraffic="{ record }">{{ formatBytes(record.fromPeerTraffic) }}</template>
        <template #toPeerTraffic="{ record }">{{ formatBytes(record.toPeerTraffic) }}</template>
        <template #ipTags="{ record }">
          <IpTags :tags="record.ipTags" />
          <a-tooltip v-if="session.user && record.peerIp" :content="t('ipTags.quick')">
            <a-button
              size="mini"
              type="text"
              :aria-label="t('ipTags.quick')"
              @click="openQuickTag([record.peerIp])"
            >
              <template #icon><IconTag /></template>
            </a-button>
          </a-tooltip>
        </template>
        <template #geoIp="{ record }">
          <GeoIpCell :record="record" />
        </template>
        <template #moduleName="{ record }">
          <a-tooltip :content="record.moduleName || 'N/A'">
            <a-tag color="arcoblue" nowrap class="module-tag">
              {{ shortModuleName(record.moduleName) }}
            </a-tag>
          </a-tooltip>
        </template>
        <template #rule="{ record }">
          <span class="table-cell-ellipsis" :title="record.rule || ''">
            {{ record.rule || 'N/A' }}
          </span>
        </template>
        <template #descriptionField="{ record }">
          <span class="table-cell-ellipsis" :title="record.description || ''">
            {{ record.description || 'N/A' }}
          </span>
        </template>
        <template #details="{ record }">
          <a-tooltip :content="t('banHistory.structuredData')">
            <a-button
              type="text"
              size="mini"
              :disabled="!record.structuredData"
              @click="showStructuredData(record)"
            >
              <template #icon><IconCode /></template>
            </a-button>
          </a-tooltip>
        </template>
      </a-table>
      </div>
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

    <SuspensionModal
      v-model:visible="quickBanVisible"
      :title="t('banHistory.quickDisableTitle', { id: quickBanUserappId ?? 'N/A' })"
      :subject="t('banHistory.quickDisableHint')"
      :submit-label="t('admin.apps.suspend')"
      :saving="quickBanSaving"
      @submit="submitQuickBan"
    />

    <a-modal
      v-model:visible="structuredVisible"
      :title="t('banHistory.structuredData')"
      :footer="false"
      width="760px"
    >
      <pre class="structured-data">{{ JSON.stringify(structuredRecord?.structuredData, null, 2) }}</pre>
    </a-modal>
  </div>
</template>

<style scoped>
.peer-ip-cell {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.peer-ip-cell code {
  flex: 1;
  min-width: 0;
}

.peer-ip-cell :deep(.arco-btn) {
  flex-shrink: 0;
}

.module-tag {
  display: inline-flex;
  max-width: 100%;
  vertical-align: middle;
}

.chart-card :deep(.arco-card-body) {
  min-height: 270px;
}

.chart-card :deep(.arco-empty) {
  padding: 70px 0;
}

.userapp-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.userapp-actions code {
  color: var(--color-text-2);
  font-size: 12px;
}

.userapp-suspended-icon {
  flex-shrink: 0;
  color: rgb(var(--danger-6));
  font-size: 13px;
}

.structured-data {
  max-height: 520px;
  padding: 16px;
  overflow: auto;
  color: var(--color-text-2);
  font-family: "SFMono-Regular", Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  background: var(--color-fill-1);
  border-radius: var(--app-radius);
}
</style>
