<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import dayjs from 'dayjs'
import type { TooltipComponentOption } from 'echarts/components'
import { uiApi } from '@/api'
import type { DailyBanTrends } from '@/api/types'
import EChart from '@/components/EChart.vue'
import HomeStatisticsFilters from '@/components/HomeStatisticsFilters.vue'
import { stackedAreaChartOption, type StackedChartSeries } from '@/utils/charts'
import { shortModuleName } from '@/utils/peerRecords'

const MAX_MODULES = 15

const { t, n } = useI18n()
const days = ref(30)
const range = ref<[string, string]>(dateRange(days.value))
const records = ref<DailyBanTrends[]>([])
const loading = ref(false)
const failed = ref(false)

function dateRange(dayCount: number): [string, string] {
  const end = new Date()
  const to = end.toISOString().slice(0, 10)
  end.setUTCDate(end.getUTCDate() - dayCount + 1)
  return [end.toISOString().slice(0, 10), to]
}

function moduleLabel(name: string) {
  if (name === 'Unknown') return t('home.statistics.unknown')
  if (name === 'Other') return t('home.statistics.other')
  return shortModuleName(name)
}

const hasData = computed(() =>
  records.value.some((row) => Object.values(row.counts).some((value) => value > 0)),
)

const option = computed(() => {
  const [from, to] = range.value
  const start = dayjs(from)
  const categories = Array.from(
    { length: dayjs(to).diff(start, 'day') + 1 },
    (_, index) => start.add(index, 'day').format('YYYY-MM-DD'),
  )

  const totals = new Map<string, number>()
  const byDay = new Map<string, Record<string, number>>()
  for (const row of records.value) {
    byDay.set(row.day, row.counts)
    for (const [moduleName, count] of Object.entries(row.counts)) {
      if (count > 0) {
        totals.set(moduleName, (totals.get(moduleName) ?? 0) + count)
      }
    }
  }

  const sortedModules = [...totals.entries()]
    .sort((left, right) => right[1] - left[1] || left[0].localeCompare(right[0]))
    .map(([name]) => name)

  const topModules = sortedModules.slice(0, MAX_MODULES)
  const overflowModules = new Set(sortedModules.slice(MAX_MODULES))

  const series: StackedChartSeries[] = topModules.map((moduleName) => ({
    name: moduleLabel(moduleName),
    values: categories.map((day) => byDay.get(day)?.[moduleName] ?? 0),
  }))

  if (overflowModules.size > 0) {
    series.push({
      name: moduleLabel('Other'),
      values: categories.map((day) => {
        const counts = byDay.get(day)
        if (!counts) return 0
        let sum = 0
        for (const [moduleName, count] of Object.entries(counts)) {
          if (overflowModules.has(moduleName)) {
            sum += count
          }
        }
        return sum
      }),
    })
  }

  const chart = stackedAreaChartOption(categories, series)
  chart.tooltip = {
    ...(chart.tooltip as TooltipComponentOption),
    valueFormatter: (value: unknown) =>
      typeof value === 'number' ? n(value) : String(value ?? ''),
  }
  return chart
})

let requestId = 0

async function load() {
  const id = ++requestId
  range.value = dateRange(days.value)
  const [from, to] = range.value
  records.value = []
  failed.value = false
  loading.value = true

  try {
    const result = await uiApi.homeBanTrends(from, to)
    if (id === requestId) records.value = result
  } catch {
    if (id === requestId) failed.value = true
  } finally {
    if (id === requestId) loading.value = false
  }
}

watch(days, load, { immediate: true })
</script>

<template>
  <section class="ban-trends">
    <HomeStatisticsFilters
      v-model="days"
      :title="t('home.banTrends.title')"
      :description="t('home.banTrends.description')"
      :ranges="[30, 14, 7, 3, 1]"
      calendar-days
    />
    <a-card class="surface-card">
      <a-result v-if="failed" status="error" :title="t('home.banTrends.failed')">
        <template #extra><a-button @click="load">{{ t('common.retry') }}</a-button></template>
      </a-result>
      <div v-else-if="loading" class="ban-trends-status" role="status">
        <a-spin :tip="t('common.loading')" />
      </div>
      <a-empty v-else-if="!hasData" :description="t('home.banTrends.empty')" />
      <EChart v-else :option="option" height="360px" />
    </a-card>
  </section>
</template>

<style scoped>
.ban-trends {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.ban-trends-status {
  display: grid;
  min-height: 160px;
  place-items: center;
}
</style>
