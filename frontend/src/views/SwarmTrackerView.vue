<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import TorrentIdCell from '@/components/TorrentIdCell.vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import type { LineSeriesOption } from 'echarts/charts'
import type { EChartsCoreOption } from 'echarts/core'
import type { FormInstance, TableColumnData } from '@arco-design/web-vue'
import { IconLock, IconRefresh, IconSearch, IconTag } from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import IpTags from '@/components/IpTags.vue'
import IpTagDialog from '@/components/admin/IpTagDialog.vue'
import UserIpTagDialog from '@/components/UserIpTagDialog.vue'
import { useSessionStore } from '@/stores/session'
import GeoIpCell from '@/components/GeoIpCell.vue'
import GeoIpFilters from '@/components/GeoIpFilters.vue'
import PeerProgressRange from '@/components/PeerProgressRange.vue'
import PeerTextInput from '@/components/PeerTextInput.vue'
import DataExportButton from '@/components/DataExportButton.vue'
import EmptyState from '@/components/EmptyState.vue'
import EChart from '@/components/EChart.vue'
import TablePager from '@/components/TablePager.vue'
import { historyApi } from '@/api'
import type {
  GeoIpFilter,
  SwarmPeerInsightsResponse,
  SwarmTrackerQuery,
  SwarmTrackerRecord,
} from '@/api/types'
import { usePagedQuery } from '@/composables/usePagedQuery'
import { useStickyTableColumn } from '@/composables/useStickyTableColumn'
import { distributionPieOption, stackedAreaChartOption } from '@/utils/charts'
import { useFormatters } from '@/utils/format'
import { defaultPeerText, geoIpFilters, integerFilterRule, peerTextFilters, queryTime, type TimeRange } from '@/utils/peerRecords'

const tagDialog = ref<InstanceType<typeof IpTagDialog>>()
const userTagDialog = ref<InstanceType<typeof UserIpTagDialog>>()
function openQuickTag(networks: string[]) {
  if (canManage.value) tagDialog.value?.open(networks)
  else if (session.user) userTagDialog.value?.open(networks)
}
const session = useSessionStore()
const canManage = computed(() => !!(session.user?.admin || session.user?.moderator))
const { t } = useI18n()
const router = useRouter()
const {
  formatDate,
  formatBytes,
  formatProgress,
} = useFormatters()
const insights = ref<SwarmPeerInsightsResponse | null>(null)
const insightsLoading = ref(false)
const insightDays = ref(7)
const defaults = {
  torrentId: '',
  infoHash: '',
  peerIp: '',
  peerPort: undefined as number | undefined,
  ...defaultPeerText(),
  peerProgressMin: undefined as number | undefined,
  peerProgressMax: undefined as number | undefined,
  fromPeerTraffic: '',
  toPeerTraffic: '',
  flags: '',
  firstSeen: undefined as TimeRange | undefined,
  lastSeen: undefined as TimeRange | undefined,
  userProgressMin: undefined as number | undefined,
  userProgressMax: undefined as number | undefined,
}
const form = reactive({ ...defaults, geoIp: {} as GeoIpFilter })
const formRef = ref<FormInstance>()
const integerRule = computed(() => integerFilterRule(t('peerFilters.integerHint')))

type Filters = Omit<SwarmTrackerQuery, 'page' | 'size' | 'sortBy' | 'sortOrder'>

function fraction(percent: number | undefined) {
  return percent == null ? undefined : Number((percent / 100).toFixed(4))
}

function buildQuery(): Filters {
  return {
    torrentId: form.torrentId.trim() || undefined,
    infoHash: form.infoHash.trim() || undefined,
    peerIp: form.peerIp.trim() || undefined,
    geoIp: geoIpFilters(form.geoIp),
    peerPort: form.peerPort,
    ...peerTextFilters(form),
    peerProgressMin: fraction(form.peerProgressMin),
    peerProgressMax: fraction(form.peerProgressMax),
    fromPeerTraffic: form.fromPeerTraffic.trim() || undefined,
    toPeerTraffic: form.toPeerTraffic.trim() || undefined,
    flags: form.flags.trim() || undefined,
    firstTimeSeenAfter: queryTime(form.firstSeen?.[0]),
    firstTimeSeenBefore: queryTime(form.firstSeen?.[1]),
    lastTimeSeenAfter: queryTime(form.lastSeen?.[0]),
    lastTimeSeenBefore: queryTime(form.lastSeen?.[1]),
    userProgressMin: fraction(form.userProgressMin),
    userProgressMax: fraction(form.userProgressMax),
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
} = usePagedQuery<SwarmTrackerRecord, Filters>(
  historyApi.querySwarmTracker,
  buildQuery,
  { pageSize: 100, sortBy: 'last_time_seen' },
)

const columns = computed<TableColumnData[]>(() => {
  const result: TableColumnData[] = [
    {
      title: t('swarmTracker.torrentId'),
      ...sortableColumn('torrent_id'),
      slotName: 'torrentId',
      width: 110,
    },
  {
    title: t('swarmTracker.peerIp'),
    ...sortableColumn('peer_ip'),
    slotName: 'peerIp',
    width: 155,
    cellClass: 'sticky-left-col',
  },
  { title: t('ipTags.column'), slotName: 'ipTags', width: 190 },
  {
    title: t('swarmTracker.peerPort'),
    ...sortableColumn('peer_port'),
    slotName: 'peerPort',
    width: 105,
  },
  {
    title: t('swarmTracker.peerId'),
    ...sortableColumn('peer_id'),
    slotName: 'peerId',
    width: 180,
  },
  { title: t('swarmTracker.peerClientName'), slotName: 'peerClientName', width: 170 },
  {
    title: t('swarmTracker.peerTaskProgress'),
    ...sortableColumn('peer_progress'),
    slotName: 'peerProgress',
    width: 130,
  },
  {
    title: t('banHistory.fromPeerTraffic'),
    ...sortableColumn('from_peer_traffic'),
    slotName: 'fromPeerTraffic',
    width: 170,
  },
  {
    title: t('banHistory.toPeerTraffic'),
    ...sortableColumn('to_peer_traffic'),
    slotName: 'toPeerTraffic',
    width: 170,
  },
  { title: t('banHistory.geoIp'), slotName: 'geoIp', width: 170, ellipsis: true },
  { title: t('swarmTracker.flags'), slotName: 'flags', width: 100 },
  {
    title: t('swarmTracker.firstSeen'),
    ...sortableColumn('first_time_seen'),
    slotName: 'firstTimeSeen',
    width: 180,
  },
  {
    title: t('swarmTracker.lastSeen'),
    ...sortableColumn('last_time_seen'),
    slotName: 'lastTimeSeen',
    width: 180,
  },
  {
    title: t('swarmTracker.userTaskProgress'),
    ...sortableColumn('user_progress'),
    slotName: 'userProgress',
    width: 130,
  },
  ]
  if (session.user?.admin) {
    result.unshift({
      title: t('banHistory.userAppId'),
      slotName: 'userAppId',
      width: 120,
    })
  }
  return result
})

const tableWrapRef = ref<HTMLElement | null>(null)
const { stuck: peerIpStuck } = useStickyTableColumn(
  tableWrapRef,
  () => [columns.value.length, Boolean(failure.value)],
)

const peerPieOption = computed<EChartsCoreOption>(() =>
  distributionPieOption(
    t('swarmTracker.ipVersionsTitle'),
    (insights.value?.ipVersions ?? []).map((item) => ({
      name: item.name,
      value: item.peers,
    })),
  ),
)

const peerDistributionOption = computed<EChartsCoreOption>(() => {
  const data = insights.value
  if (!data?.categories.length) return stackedAreaChartOption([], [])
  const timestamps = data.categories.map(value => Date.parse(value))
  const first = timestamps[0]!
  const last = timestamps.at(-1)!
  const bucketHours = data.days === 1 ? 1 : data.days === 3 ? 3 : 6
  const bucketMillis = bucketHours * 3_600_000
  const buckets = Array.from({ length: (last - first) / bucketMillis + 1 }, (_, index) => first + index * bucketMillis)
  const sourceIndexes = new Map(timestamps.map((timestamp, index) => [timestamp, index]))
  const manySeries = data.series.length > 50
  const option = stackedAreaChartOption(
    buckets.map(bucket => formatDate(new Date(bucket).toISOString())),
    data.series.map(item => {
      const rawValues = buckets.map(bucket => item.values[sourceIndexes.get(bucket) ?? -1] ?? null)
      const values = manySeries
        ? rawValues.map((value, index) => {
            if (value !== 0) return value
            const prev = index > 0 ? rawValues[index - 1] : null
            const next = index + 1 < rawValues.length ? rawValues[index + 1] : null
            return (prev != null && prev > 0) || (next != null && next > 0) ? 0 : null
          })
        : rawValues
      return {
        name: item.torrentId,
        values,
      }
    }),
  )
  option.tooltip = {
    ...(option.tooltip as Record<string, unknown>),
    enterable: true,
  }
  const showSymbols = buckets.length !== timestamps.length || buckets.length === 1
  if (manySeries) {
    option.animation = false
  }
  if (showSymbols || manySeries) {
    option.series = (option.series as LineSeriesOption[]).map(series => ({
      ...series,
      ...(showSymbols ? { symbol: 'circle', symbolSize: 4 } : {}),
      ...(manySeries ? { lineStyle: { width: 1 }, emphasis: { focus: 'none' } } : {}),
    }))
  }
  return option
})

function reset() {
  Object.assign(form, defaults, { geoIp: {} })
  formRef.value?.clearValidate()
  search()
}

async function loadInsights() {
  insightsLoading.value = true
  try {
    insights.value = await historyApi.swarmPeerInsights(insightDays.value)
  } catch {
    insights.value = null
  } finally {
    insightsLoading.value = false
  }
}

onMounted(() => {
  search()
  loadInsights()
})
</script>

<template>
  <div class="page-stack">
    <IpTagDialog v-if="canManage" ref="tagDialog" @saved="retry()" />
    <UserIpTagDialog v-else-if="session.user" ref="userTagDialog" @saved="retry()" />
    <PageHeader
      :title="t('swarmTracker.title')"
      :description="t('swarmTracker.description')"
    />

    <a-card v-if="insights?.enabled" class="surface-card chart-controls">
      <div class="chart-controls-row">
        <div class="insights-title">
          <strong>{{ t('swarmTracker.insightsTitle') }}</strong>
          <small>{{ t('swarmTracker.insightsDescription') }}</small>
        </div>
        <a-radio-group
          v-model="insightDays"
          type="button"
          size="small"
          @change="loadInsights"
        >
          <a-radio :value="1">{{ t('swarmTracker.range1') }}</a-radio>
          <a-radio :value="3">{{ t('swarmTracker.range3') }}</a-radio>
          <a-radio :value="7">{{ t('swarmTracker.range7') }}</a-radio>
        </a-radio-group>
      </div>
    </a-card>

    <a-spin
      v-if="insights?.enabled"
      :loading="insightsLoading"
      class="insights-spin"
    >
      <a-row :gutter="[16, 16]">
        <a-col :xs="24" :xl="12">
          <a-card
            class="surface-card chart-card"
            :title="t('swarmTracker.ipVersionsTitle')"
          >
            <template #extra>
              <a-tag color="arcoblue">{{ t('swarmTracker.peerCount') }}</a-tag>
            </template>
            <EChart
              v-if="insights.ipVersions?.some((item) => item.peers > 0)"
              :option="peerPieOption"
              height="330px"
              :loading="insightsLoading"
              :loading-text="t('common.loading')"
            />
            <a-empty v-else :description="t('swarmTracker.noInsights')" />
          </a-card>
        </a-col>
        <a-col :xs="24" :xl="12">
          <a-card
            class="surface-card chart-card"
            :title="t('swarmTracker.insightsTitle')"
          >
            <template #extra>
              <a-tag color="green">{{ t('swarmTracker.top50Hint') }}</a-tag>
            </template>
            <EChart
              v-if="insights.series?.length"
              :option="peerDistributionOption"
              height="330px"
              :loading="insightsLoading"
              :loading-text="t('common.loading')"
            />
            <a-empty v-else :description="t('swarmTracker.noInsights')" />
          </a-card>
        </a-col>
      </a-row>
    </a-spin>

    <a-card class="surface-card filter-card">
      <a-form ref="formRef" :model="form" layout="vertical" @submit-success="submitSearch">
        <a-row :gutter="16">
          <a-col :xs="24" :sm="12" :lg="4">
            <a-form-item field="torrentId" :rules="integerRule" :label="t('swarmTracker.torrentId')">
              <a-input v-model="form.torrentId" :input-attrs="{ inputmode: 'numeric' }" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="10">
            <a-form-item :label="t('swarmTracker.infoHash')">
              <a-input v-model="form.infoHash" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item :label="t('swarmTracker.peerIp')">
              <a-input v-model="form.peerIp" :placeholder="t('peerFilters.ipHint')" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="4">
            <a-form-item :label="t('swarmTracker.peerPort')">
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
          <a-col :xs="24" :sm="12" :lg="8">
            <PeerTextInput v-model="form.peerId" v-model:mode="form.peerIdMatchMode" :label="t('swarmTracker.peerId')" />
          </a-col>
          <a-col :xs="24" :sm="12" :lg="8">
            <PeerTextInput
              v-model="form.peerClientName" v-model:mode="form.peerClientNameMatchMode"
              :label="t('swarmTracker.peerClientName')"
            />
          </a-col>
          <a-col :xs="24" :sm="12" :lg="8">
            <a-form-item :label="t('swarmTracker.flags')">
              <a-input v-model="form.flags" :placeholder="t('peerFilters.contains')" allow-clear />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item field="fromPeerTraffic" :rules="integerRule" :label="t('swarmTracker.fromPeerTraffic')">
              <a-input
                v-model="form.fromPeerTraffic"
                :placeholder="t('swarmTracker.trafficBytes')"
                :input-attrs="{ inputmode: 'numeric' }"
                allow-clear
              />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <a-form-item field="toPeerTraffic" :rules="integerRule" :label="t('swarmTracker.toPeerTraffic')">
              <a-input
                v-model="form.toPeerTraffic"
                :placeholder="t('swarmTracker.trafficBytes')"
                :input-attrs="{ inputmode: 'numeric' }"
                allow-clear
              />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <PeerProgressRange
              v-model:min="form.peerProgressMin" v-model:max="form.peerProgressMax"
              :label="t('swarmTracker.peerProgress')"
            />
          </a-col>
          <a-col :xs="24" :sm="12" :lg="6">
            <PeerProgressRange
              v-model:min="form.userProgressMin" v-model:max="form.userProgressMax"
              :label="t('swarmTracker.userProgress')"
            />
          </a-col>
          <a-col :xs="24" :lg="12">
            <a-form-item :label="t('swarmTracker.firstSeen')">
              <a-range-picker
                v-model="form.firstSeen" :trigger-props="{ contentClass: 'peer-time-picker' }"
                show-time value-format="timestamp" style="width: 100%"
              />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :lg="12">
            <a-form-item :label="t('swarmTracker.lastSeen')">
              <a-range-picker
                v-model="form.lastSeen" :trigger-props="{ contentClass: 'peer-time-picker' }"
                show-time value-format="timestamp" style="width: 100%"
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
          <DataExportButton category="SWARM" :filters="appliedQuery" :disabled="loading || !canExport" />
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
        :scroll="{ x: 2290 }"
        row-key="id"
        stripe
        @sorter-change="changeSort"
      >
        <template #empty>
          <EmptyState
            :title="t('swarmTracker.emptyTitle')"
            :description="t('swarmTracker.emptyText')"
          />
        </template>
        <template #userAppId="{ record }">
          <div class="userapp-id-cell">
            <a-tooltip v-if="record.userappSuspended" :content="t('banHistory.userAppSuspended')">
              <IconLock class="userapp-suspended-icon" />
            </a-tooltip>
            <code>{{ record.userappId ?? 'N/A' }}</code>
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
          <span class="text-truncate mono" :title="record.peerId || ''">
            {{ record.peerId || 'N/A' }}
          </span>
        </template>
        <template #peerClientName="{ record }">
          {{ record.peerClientName || 'N/A' }}
        </template>
        <template #peerProgress="{ record }">
          {{ formatProgress(record.peerProgress) }}
        </template>
        <template #fromPeerTraffic="{ record }">
          {{ formatBytes(record.fromPeerTraffic) }}
        </template>
        <template #toPeerTraffic="{ record }">
          {{ formatBytes(record.toPeerTraffic) }}
        </template>
        <template #flags="{ record }">
          <code class="mono">{{ record.flags || 'N/A' }}</code>
        </template>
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
        <template #firstTimeSeen="{ record }">
          {{ formatDate(record.firstTimeSeen) }}
        </template>
        <template #lastTimeSeen="{ record }">
          {{ formatDate(record.lastTimeSeen) }}
        </template>
        <template #userProgress="{ record }">
          {{ formatProgress(record.userProgress) }}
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

.userapp-id-cell {
  display: flex;
  align-items: center;
  gap: 4px;
}

.userapp-id-cell code {
  color: var(--color-text-2);
  font-size: 12px;
}

.userapp-suspended-icon {
  flex-shrink: 0;
  color: rgb(var(--danger-6));
  font-size: 13px;
}

.chart-controls-row,
.insights-title {
  display: flex;
}

.chart-controls-row {
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.insights-title {
  flex-direction: column;
  gap: 3px;
}

.insights-title strong {
  font-size: 14px;
}

.insights-title small {
  color: var(--color-text-3);
  font-size: 11px;
  font-weight: 400;
}

.insights-spin {
  display: block;
  width: 100%;
}

.chart-card :deep(.arco-card-body) {
  min-height: 270px;
}

.chart-card :deep(.arco-empty) {
  padding: 70px 0;
}

@media (max-width: 720px) {
  .chart-controls-row {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
