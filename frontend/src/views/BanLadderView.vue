<script setup lang="ts">
import { computed, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import type { EChartsCoreOption } from 'echarts/core'
import { Message, type FormInstance } from '@arco-design/web-vue'
import { IconCopy, IconDownload, IconRefresh, IconSearch, IconTag } from '@arco-design/web-vue/es/icon'
import { historyApi } from '@/api'
import { adminApi } from '@/api/admin'
import { useSessionStore } from '@/stores/session'
import type { BanRuleCoverage } from '@/api/adminTypes'
import type { BanRankingFilters, BanRankingPage, BanRankingRow, GeoIpFilter } from '@/api/types'
import { ApiError, peerQueryError } from '@/api/http'
import EChart from '@/components/EChart.vue'
import PageHeader from '@/components/PageHeader.vue'
import RuleWindowFields from '@/components/admin/RuleWindowFields.vue'
import BanRuleAction from '@/components/admin/BanRuleAction.vue'
import IpTags from '@/components/IpTags.vue'
import IpTagDialog from '@/components/admin/IpTagDialog.vue'
import UserIpTagDialog from '@/components/UserIpTagDialog.vue'
import GeoIpCell from '@/components/GeoIpCell.vue'
import GeoIpFilters from '@/components/GeoIpFilters.vue'
import PeerTextInput from '@/components/PeerTextInput.vue'
import { useFormatters } from '@/utils/format'
import { defaultPeerText, geoIp, geoIpFilters, integerFilterRule, peerTextFilters, shortModuleName } from '@/utils/peerRecords'

const props = defineProps<{ adminView?: boolean }>()
const session = useSessionStore()
const canManage = computed(() => !!(session.user?.admin || session.user?.moderator))
const tagDialog = ref<InstanceType<typeof IpTagDialog>>()
const userTagDialog = ref<InstanceType<typeof UserIpTagDialog>>()
function openQuickTag(networks: string[]) {
  if (canManage.value) tagDialog.value?.open(networks)
  else if (session.user) userTagDialog.value?.open(networks)
}
const { t } = useI18n()
const router = useRouter()
const { formatDate } = useFormatters()
const multiDialingBlocker = 'com.ghostchu.peerbanhelper.module.impl.rule.MultiDialingBlocker'
const defaults = ['ProgressCheatBlocker', 'MultiDialingBlocker'].map(name => 'com.ghostchu.peerbanhelper.module.impl.rule.' + name)
const moduleNames = ref([...defaults])
const initial = () => ({
  torrentId: '', peerIp: '', peerPort: undefined as number | undefined, ...defaultPeerText(),
  modules: [...defaults], rule: '', description: '', geoIp: {} as GeoIpFilter,
})
const form = reactive(initial())
const formRef = ref<FormInstance>()
const integerRule = computed(() => integerFilterRule(t('peerFilters.integerHint')))
const loading = ref(false)
const exporting = ref(false)
const failure = ref('')
const result = shallowRef<BanRankingPage>()
const snapshot = computed(() => result.value?.snapshot)
const family = ref(0)
const top = ref(20)
const leaders = computed(() => result.value?.leaders.filter(row => !family.value || row.version === family.value).slice(0, top.value) ?? [])
let applied: BanRankingFilters = {}

const coverage = shallowRef<BanRuleCoverage>()
const checking = ref(false)
const selected = ref<string[]>([])
const visible = ref(false)
const saving = ref(false)
const pending = ref<string[]>([])
const mode = ref<'existing' | 'create'>('existing')
const target = ref('')
const category = ref('')
const schedule = reactive<{ startsAt: string | null; endsAt: string | null }>({ startsAt: null, endsAt: null })
const choice = computed(() => coverage.value?.choices.find(rule => rule.id === target.value))
const saveError = ref('')
const canSave = computed(() => mode.value === 'create'
  ? !!category.value.trim() && (!schedule.startsAt || !schedule.endsAt || Date.parse(schedule.startsAt) < Date.parse(schedule.endsAt))
  : !!choice.value)
let requestId = 0

async function checkRules() {
  const data = result.value
  const id = ++requestId
  coverage.value = undefined
  checking.value = canManage.value && !!data?.total
  if (!checking.value || !data) return
  try {
    const networks = [...new Set([...data.leaders, ...data.records].map(row => row.network))]
    const response = await adminApi.banRuleCoverage(networks)
    if (id === requestId) coverage.value = response
  } catch {
    // Show a retry action instead of treating missing results as an empty denylist.
  } finally {
    if (id === requestId) checking.value = false
  }
}

watch(canManage, () => {
  visible.value = false
  selected.value = []
  pending.value = []
  void checkRules()
})

function toggle(networks: string[], checked: boolean) {
  const next = new Set(selected.value)
  for (const network of networks) {
    if (checked) next.add(network)
    else next.delete(network)
  }
  if (next.size > 500) return Message.warning(t('banRanking.limit'))
  selected.value = [...next]
}

function allChecked(rows: BanRankingRow[]) {
  return rows.length > 0 && rows.every(row => selected.value.includes(row.network))
}

function toggleRows(rows: BanRankingRow[], checked: boolean) {
  toggle(rows.map(row => row.network), checked)
}

function openRule(networks: string[]) {
  if (!canManage.value || !coverage.value || !networks.length) return
  pending.value = [...networks]
  mode.value = coverage.value.choices.length ? 'existing' : 'create'
  target.value = ''
  category.value = ''
  schedule.startsAt = schedule.endsAt = null
  saveError.value = ''
  visible.value = true
}

async function saveRule() {
  if (!canManage.value || !canSave.value || saving.value) return false
  saving.value = true
  saveError.value = ''
  try {
    const { added } = await adminApi.addBanRule(pending.value, mode.value === 'existing'
      ? { id: target.value } : { category: category.value.trim(), ...schedule })
    Message.success(t('banRanking.saved', { added, skipped: pending.value.length - added }))
    toggle(pending.value, false)
    void checkRules()
    return true
  } catch {
    saveError.value = t('banRanking.saveFailed')
    void checkRules()
    target.value = ''
    return false
  } finally {
    saving.value = false
  }
}

function filters(): BanRankingFilters {
  return {
    torrentId: form.torrentId.trim() || undefined, peerIp: form.peerIp.trim() || undefined,
    peerPort: form.peerPort, ...peerTextFilters(form), modules: [...(form.modules ?? [])],
    rule: form.rule.trim() || undefined, description: form.description.trim() || undefined,
    geoIp: geoIpFilters(form.geoIp),
  }
}

function errorText(error: unknown) {
  return error instanceof ApiError && error.status === 410 ? t('banRanking.expired') : peerQueryError(error)
}

async function search(refresh = false, page?: number) {
  if (loading.value || (page === undefined && await formRef.value?.validate())) return
  loading.value = true
  failure.value = ''
  try {
    const draft = page ? applied : filters()
    result.value = await historyApi.banRanking(page ? { snapshot: snapshot.value?.id, page } : { filters: draft, refresh })
    applied = draft
    if (!page) selected.value = []
    void checkRules()
  } catch (error) {
    failure.value = errorText(error)
    result.value = undefined
  } finally {
    loading.value = false
  }
}

function reset() {
  Object.assign(form, initial())
  family.value = 0
  top.value = 20
  formRef.value?.clearValidate()
  search()
}

async function download() {
  const data = snapshot.value
  if (!data) return
  exporting.value = true
  try {
    const url = URL.createObjectURL(await historyApi.exportBanRanking(data.id))
    const link = document.createElement('a')
    link.href = url
    link.download = 'ban-ranking-' + data.end.slice(0, 19).replace(/[:-]/g, '') + 'Z.zip'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 30000)
  } catch (error) {
    Message.error(errorText(error))
  } finally {
    exporting.value = false
  }
}

function inspect(network: string) {
  const data = snapshot.value
  if (!data) return
  const peerIp = applied.peerIp
  const mask = peerIp?.split('/')[1]
  const networkMask = Number(network.split('/')[1])
  const narrower = peerIp && (mask === undefined || Number(mask) > networkMask)
  const banRanking = JSON.parse(JSON.stringify({
    ...applied,
    modules: applied.modules?.filter(moduleName => moduleName !== multiDialingBlocker),
    peerIp: narrower ? peerIp : network,
    timeRange: [Date.parse(data.start), Date.parse(data.end)],
  }))
  const key = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`
  try {
    localStorage.setItem(`sparkle:ban-ranking:${key}`, JSON.stringify(banRanking))
    const { href } = router.resolve({ name: 'ban-history', query: { rk: key } })
    window.open(href, '_blank', 'noopener')
  } catch {
    router.push({ name: 'ban-history', state: { banRanking } })
  }
}

async function copy(network: string) {
  try {
    await navigator.clipboard.writeText(network)
    Message.success(t('banRanking.copied'))
  } catch {
    Message.error(t('banRanking.copyFailed'))
  }
}

function share(count: number) {
  return (100 * count / (snapshot.value?.bans || 1)).toFixed(2) + '%'
}

const chart = computed<EChartsCoreOption>(() => ({
  grid: { left: 0, right: 85, top: 8, bottom: 8 },
  tooltip: {
    trigger: 'item', renderMode: 'richText', confine: true,
    formatter: ({ dataIndex }: { dataIndex: number }) => {
      const row = leaders.value[dataIndex]
      return row ? [row.network, geoIp(row), row.bans.toLocaleString() + ' · ' + share(row.bans)].join('\n') : ''
    },
  },
  xAxis: { type: 'value', show: false },
  yAxis: {
    type: 'category', inverse: true, axisLine: { show: false }, axisTick: { show: false },
    axisLabel: { show: false },
    data: leaders.value.map(row => row.network + '\n' + geoIp(row)),
  },
  series: [{
    type: 'bar', barWidth: 16, label: { show: true, position: 'right', color: '#4e5969' },
    data: leaders.value.map(row => ({
      value: row.bans, itemStyle: { color: row.version === 4 ? '#4080ff' : '#0eac99', borderRadius: 4 },
    })),
  }],
}))

onMounted(() => {
  search()
  historyApi.banHistoryOptions().then(options => {
    moduleNames.value = [...new Set([...defaults, ...options.moduleNames])]
  }).catch(() => Message.error(t('common.requestFailed')))
})
</script>

<template>
  <div class="page-stack">
    <IpTagDialog v-if="canManage" ref="tagDialog" @saved="search(false, result?.current)" />
    <UserIpTagDialog v-else-if="session.user" ref="userTagDialog" @saved="search(false, result?.current)" />
    <PageHeader
      :title="t(props.adminView ? 'banRanking.title' : 'banRanking.ladder')"
      :description="t('banRanking.hint', { ipv4: snapshot?.ipv4Prefix ?? 24, ipv6: snapshot?.ipv6Prefix ?? 56 })"
    >
      <template v-if="props.adminView && session.user?.admin" #actions>
        <a-button @click="router.push('/admin/btn/ranking')">
          {{ t('admin.organization.pages.ranking') }}
        </a-button>
      </template>
    </PageHeader>
    <a-card class="surface-card filter-card">
      <a-form ref="formRef" :model="form" layout="vertical" @submit-success="search()">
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
                :max-tag-count="2"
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
        </a-row>
        <GeoIpFilters v-model="form.geoIp" />
        <div class="filter-actions">
          <a-button :disabled="loading" @click="reset">{{ t('common.reset') }}</a-button>
          <a-button :disabled="loading || !result?.total" :loading="exporting" @click="download">
            <template #icon><IconDownload /></template>
            {{ t('banRanking.export') }}
          </a-button>
          <a-button :disabled="loading" @click="search(true)">
            <template #icon><IconRefresh /></template>
            {{ t('banRanking.refresh') }}
          </a-button>
          <a-button type="primary" html-type="submit" :loading="loading">
            <template #icon><IconSearch /></template>
            {{ t('common.query') }}
          </a-button>
        </div>
      </a-form>
    </a-card>
    <a-alert v-if="failure" type="error">{{ failure }}</a-alert>
    <a-modal v-if="canManage" v-model:visible="visible" :title="t('banRanking.quick')" :on-before-ok="saveRule"
      :ok-button-props="{ disabled: !canSave }" :mask-closable="false" :closable="!saving"
      :cancel-button-props="{ disabled: saving }" width="min(540px, 94vw)">
      <div class="page-stack">
        <a-radio-group v-model="mode" :disabled="saving">
          <a-radio value="existing" :disabled="!coverage?.choices.length">{{ t('banRanking.existing') }}</a-radio>
          <a-radio value="create">{{ t('banRanking.create') }}</a-radio>
        </a-radio-group>
        <a-select v-if="mode === 'existing'" v-model="target" allow-search :placeholder="t('banRanking.choose')" :disabled="saving">
          <a-option v-for="rule in coverage?.choices" :key="rule.id" :value="rule.id">{{ rule.category }}</a-option>
        </a-select>
        <a-input v-else v-model="category" :max-length="255" :placeholder="t('banRanking.category')" :disabled="saving" />
        <RuleWindowFields v-if="mode === 'create'" v-model:starts-at="schedule.startsAt" v-model:ends-at="schedule.endsAt" />
        <span v-else-if="choice" class="muted">
          {{ t('ruleWindow.period') }} · {{ choice.startsAt ? formatDate(choice.startsAt) : t('ruleWindow.now') }}
          → {{ choice.endsAt ? formatDate(choice.endsAt) : t('ruleWindow.forever') }}
        </span>
        <div>{{ t('banRanking.confirm', { n: pending.length }) }}</div>
        <div class="pending"><code v-for="network in pending" :key="network">{{ network }}</code></div>
        <a-alert v-if="saveError" type="error">{{ saveError }}</a-alert>
      </div>
    </a-modal>
    <a-spin :loading="loading" style="width: 100%">
      <div v-if="snapshot && result" class="page-stack">
        <div class="window">
          <a-tag>{{ t(result.cached ? 'banRanking.cached' : 'banRanking.fresh') }}</a-tag>
          {{ formatDate(snapshot.start) }} – {{ formatDate(snapshot.end) }}
        </div>
        <div class="totals">
          <a-card v-for="(value, label) in {
            [t('banRanking.bans')]: snapshot.bans, [t('banRanking.networks')]: result.total,
            IPv4: snapshot.ipv4, IPv6: snapshot.ipv6,
          }" :key="label" class="surface-card">
            <span class="muted">{{ label }}</span><strong>{{ value.toLocaleString() }}</strong>
          </a-card>
        </div>
        <a-empty v-if="!result.total" :description="t('banHistory.emptyTitle')" />
        <template v-else>
          <a-card class="surface-card">
            <a-space wrap>
              <a-radio-group v-model="family" type="button">
                <a-radio :value="0">{{ t('banRanking.all') }}</a-radio>
                <a-radio :value="4">IPv4</a-radio>
                <a-radio :value="6">IPv6</a-radio>
              </a-radio-group>
              <a-select v-model="top" style="width: 140px" :aria-label="t('banRanking.range')">
                <a-option v-for="n in [10, 20, 50, 100]" :key="n" :value="n">{{ t('banRanking.top', { n }) }}</a-option>
              </a-select>
            </a-space>
            <div v-if="canManage" class="selection">
              <a-checkbox :model-value="allChecked(leaders)" :disabled="!leaders.length"
                @change="toggleRows(leaders, !!$event)">{{ t('banRanking.selectChart') }}</a-checkbox>
              <span v-if="checking" class="muted">{{ t('banRanking.checking') }}</span>
              <template v-else-if="!coverage">
                <span>{{ t('banRanking.unavailable') }}</span>
                <a-link @click="checkRules">{{ t('banRanking.reload') }}</a-link>
              </template>
              <a-button type="primary" size="small" :disabled="!coverage || !selected.length" @click="openRule(selected)">
                {{ t('banRanking.quick') }} ({{ selected.length }})
              </a-button>
              <a-button size="small" :disabled="!selected.length" @click="tagDialog?.open(selected)">
                {{ t('ipTags.quick') }} ({{ selected.length }})
              </a-button>
              <a-link v-if="selected.length" @click="selected = []">{{ t('banRanking.clear') }}</a-link>
            </div>
            <div v-if="leaders.length" class="chart-scroll">
              <div class="chart-labels" :class="{ readonly: !canManage }">
                <div v-for="row in leaders" :key="row.network" class="network-row">
                  <a-checkbox v-if="canManage" :model-value="selected.includes(row.network)" :aria-label="t('banRanking.select', { network: row.network })"
                    @change="toggle([row.network], !!$event)" />
                  <div class="network-name">
                    <div class="network-head">
                      <a-link @click="inspect(row.network)">{{ row.network }}</a-link>
                      <IpTags :tags="result.ipTags?.[row.network]" />
                    </div>
                    <GeoIpCell :record="row" />
                  </div>
                  <div v-if="canManage" class="network-actions">
                    <BanRuleAction :hits="coverage?.matches[row.network]" :disabled="!coverage" @add="openRule([row.network])" />
                    <a-tooltip :content="t('ipTags.quick')">
                      <a-button type="text" size="mini" :aria-label="t('ipTags.quick')" @click="tagDialog?.open([row.network])">
                        <template #icon><IconTag /></template>
                      </a-button>
                    </a-tooltip>
                  </div>
                </div>
              </div>
              <EChart class="bars" :option="chart" :height="(leaders.length * 60 + 16) + 'px'" />
            </div>
            <a-empty v-else :description="t('banHistory.emptyTitle')" />
          </a-card>
          <a-card class="surface-card table-card">
            <div v-if="canManage" class="selection">
              <a-checkbox :model-value="allChecked(result.records)" @change="toggleRows(result.records, !!$event)">
                {{ t('banRanking.selectPage') }}
              </a-checkbox>
              <a-button type="primary" size="small" :disabled="!coverage || !selected.length" @click="openRule(selected)">
                {{ t('banRanking.quick') }} ({{ selected.length }})
              </a-button>
              <a-button size="small" :disabled="!selected.length" @click="tagDialog?.open(selected)">
                {{ t('ipTags.quick') }} ({{ selected.length }})
              </a-button>
              <a-link v-if="selected.length" @click="selected = []">{{ t('banRanking.clear') }}</a-link>
            </div>
            <a-table :data="result.records" row-key="network" :scroll="{ x: canManage ? 1330 : 1040 }" :pagination="false">
              <template #columns>
                <a-table-column v-if="canManage" :width="64" align="center">
                  <template #cell="{ record }">
                    <a-checkbox :model-value="selected.includes(record.network)" :aria-label="t('banRanking.select', { network: record.network })"
                      @change="toggle([record.network], !!$event)" />
                  </template>
                </a-table-column>
                <a-table-column :title="t('banRanking.rank')" :width="85">
                  <template #cell="{ rowIndex }">{{ (result.current - 1) * result.size + rowIndex + 1 }}</template>
                </a-table-column>
                <a-table-column :title="t('banRanking.network')" :width="265">
                  <template #cell="{ record }">
                    <a-link @click="inspect(record.network)">{{ record.network }}</a-link>
                    <a-button type="text" size="mini" :aria-label="t('banRanking.copy')" @click="copy(record.network)">
                      <template #icon><IconCopy /></template>
                    </a-button>
                  </template>
                </a-table-column>
                <a-table-column :title="t('banHistory.geoIp')" :width="250">
                  <template #cell="{ record }"><GeoIpCell :record="record" /></template>
                </a-table-column>
                <a-table-column :title="t('ipTags.column')" :width="190">
                  <template #cell="{ record }">
                    <IpTags :tags="result.ipTags?.[record.network]" />
                    <a-tooltip v-if="session.user" :content="t('ipTags.quick')">
                      <a-button type="text" size="mini" :aria-label="t('ipTags.quick')" @click="openQuickTag([record.network])">
                        <template #icon><IconTag /></template>
                      </a-button>
                    </a-tooltip>
                  </template>
                </a-table-column>
                <a-table-column :title="t('banRanking.bans')" align="right">
                  <template #cell="{ record }">{{ record.bans.toLocaleString() }}</template>
                </a-table-column>
                <a-table-column :title="t('banRanking.share')" align="right">
                  <template #cell="{ record }">{{ share(record.bans) }}</template>
                </a-table-column>
                <a-table-column v-if="canManage" :title="t('banRanking.manual')" :width="255">
                  <template #cell="{ record }">
                    <BanRuleAction :hits="coverage?.matches[record.network]" :disabled="!coverage" @add="openRule([record.network])" />
                  </template>
                </a-table-column>
              </template>
            </a-table>
            <a-pagination :total="result.total" :page-size="result.size" :current="result.current"
              show-total :buffer-size="1" @change="search(false, $event)" />
          </a-card>
        </template>
      </div>
    </a-spin>
  </div>
</template>

<style scoped>
.totals { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px; }
.totals strong { display: block; font-size: 24px; margin-top: 6px; font-variant-numeric: tabular-nums; }
.window { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; color: var(--color-text-2); }
.selection { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 16px; margin: 12px 0; }
.pending { display: grid; gap: 4px; max-height: 32vh; overflow: auto; }
.chart-scroll { display: flex; max-height: 620px; overflow: auto; }
.network-actions { display: flex; align-items: center; }
.chart-labels { flex: 0 0 570px; padding: 8px 0; }
.chart-labels.readonly { flex-basis: clamp(155px, 32%, 280px); }
.chart-labels.readonly .network-row { display: flex; }
.network-row { display: flex; align-items: center; gap: 8px; height: 60px; padding-right: 8px; }
.network-row:hover { background: var(--color-fill-1); }
.network-name { flex: 1; min-width: 0; display: flex; flex-direction: column; align-items: start; }
.network-head { display: flex; align-items: center; gap: 6px; max-width: 100%; min-width: 0; }
.network-head :deep(.ip-tags) { flex-wrap: nowrap; min-width: 0; }
.network-head :deep(.arco-tag) { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.network-name :deep(.geo-summary) { max-width: 100%; color: var(--color-text-3); }
.network-name :deep(.arco-link) { padding: 0; overflow-wrap: anywhere; }
.bars { flex: 1; min-width: 240px; }
@media (max-width: 980px) {
  .chart-labels { flex-basis: 370px; }
  .network-row { display: grid; grid-template-columns: 20px 1fr; grid-template-rows: 32px 26px; gap: 0 4px; }
  .network-row > :first-child { grid-row: 1 / 3; }
  .network-name { font-size: 12px; }
  .network-name :deep(.arco-link) { font-size: 12px; }
}
.arco-pagination { margin-top: 16px; overflow-x: auto; }
@media (max-width: 980px) { .totals { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 720px) {
  .totals { gap: 8px; }
  .totals strong { font-size: 18px; }
  .chart-scroll { max-height: 440px; }
  .readonly + .bars { min-width: 100px; }
  .filter-actions { flex-wrap: wrap; }
}
</style>
