<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { CascaderOption, SelectOptionData } from '@arco-design/web-vue'
import { uiApi } from '@/api'
import type {
  GeoIpAsnOption,
  GeoIpCnDivisionNode,
  GeoIpFilter,
  GeoIpFilterOptions,
  GeoIpWorldCityOption,
} from '@/api/types'
import { geoIpFilters } from '@/utils/peerRecords'

const ASN_PAGE_SIZE = 200

let cachedReadyOptions: GeoIpFilterOptions | null = null
let cachedDefaultAsns: GeoIpAsnOption[] | null = null
let inflightOptions: Promise<GeoIpFilterOptions> | null = null
let inflightDefaultAsns: Promise<GeoIpAsnOption[]> | null = null

async function fetchOptions(): Promise<GeoIpFilterOptions> {
  if (cachedReadyOptions) {
    return cachedReadyOptions
  }
  if (!inflightOptions) {
    inflightOptions = uiApi.geoIpOptions()
      .then((data) => {
        if (data.ready) {
          cachedReadyOptions = data
        }
        return data
      })
      .finally(() => {
        inflightOptions = null
      })
  }
  return inflightOptions
}

async function fetchDefaultAsns(isCatalogReady: boolean): Promise<GeoIpAsnOption[]> {
  if (cachedDefaultAsns) {
    return cachedDefaultAsns
  }
  if (!inflightDefaultAsns) {
    inflightDefaultAsns = uiApi.searchGeoIpAsns('', ASN_PAGE_SIZE, 0)
      .then((data) => {
        if (data.length > 0 || isCatalogReady) {
          cachedDefaultAsns = data
        }
        return data
      })
      .finally(() => {
        inflightDefaultAsns = null
      })
  }
  return inflightDefaultAsns
}

function toCascaderOptions(nodes: GeoIpCnDivisionNode[]): CascaderOption[] {
  return nodes.map((node) => ({
    value: String(node.code),
    label: node.name,
    children: node.children.length ? toCascaderOptions(node.children) : undefined,
  }))
}

const { t } = useI18n()
const filters = defineModel<GeoIpFilter>({ required: true })
const count = computed(() => Object.keys(geoIpFilters(filters.value) ?? {}).length)

const options = ref<GeoIpFilterOptions>({
  ready: false,
  countries: [],
  cnDivisions: [],
  isps: [],
  netTypes: [],
})
const optionsLoading = ref(false)
const catalogReady = computed(() => options.value.ready)

const asnOptions = ref<GeoIpAsnOption[]>([])
const asnLoading = ref(false)
const asnQuery = ref('')
const asnHasMore = ref(true)
let asnRequestSeq = 0

const worldCityOptions = ref<GeoIpWorldCityOption[]>([])
const worldCityLoading = ref(false)

const remoteIsps = ref<string[]>([])
const ispLoading = ref(false)

let asnTimer: ReturnType<typeof setTimeout> | null = null
let cityTimer: ReturnType<typeof setTimeout> | null = null
let ispTimer: ReturnType<typeof setTimeout> | null = null
let pollTimer: ReturnType<typeof setTimeout> | null = null
let pollAttempts = 0
let unmounted = false

const normalizedCountry = computed(() => filters.value.countryIso?.trim().toUpperCase() || '')
const useCnDivisionPicker = computed(() => !normalizedCountry.value || normalizedCountry.value === 'CN')
const cnCascaderOptions = computed<CascaderOption[]>(() => toCascaderOptions(options.value.cnDivisions))

const asnSelectOptions = computed<SelectOptionData[]>(() => {
  const items: SelectOptionData[] = asnOptions.value.map((asn) => ({
    value: String(asn.number),
    label: `AS${asn.number} - ${asn.organization}`,
  }))
  items.push({ value: 'N/A', label: t('common.notAvailable') })
  return items
})

const mergedIspOptions = computed(() => {
  const seen = new Set<string>()
  const result: string[] = []
  for (const item of [...options.value.isps, ...remoteIsps.value]) {
    if (item && !seen.has(item)) {
      seen.add(item)
      result.push(item)
    }
  }
  return result
})

async function refreshCatalog(showSpinner = false) {
  if (unmounted) return
  if (showSpinner) {
    optionsLoading.value = true
  }
  try {
    const loadedOptions = await fetchOptions()
    if (unmounted) return
    options.value = loadedOptions

    if (!asnQuery.value && (!cachedDefaultAsns || asnOptions.value.length === 0)) {
      const defaultAsns = await fetchDefaultAsns(loadedOptions.ready)
      if (!unmounted && !asnQuery.value) {
        asnOptions.value = defaultAsns
        asnHasMore.value = defaultAsns.length >= ASN_PAGE_SIZE
      }
    }

    if (!loadedOptions.ready && pollAttempts < 30 && !unmounted) {
      pollAttempts += 1
      if (pollTimer) clearTimeout(pollTimer)
      pollTimer = setTimeout(() => {
        void refreshCatalog(false)
      }, 2000)
    }
  } catch {
    // Allow free-text fallback even if catalog options fail to load.
  } finally {
    if (showSpinner) {
      optionsLoading.value = false
    }
  }
}

function onDetailsToggle(event: Event) {
  const details = event.target as HTMLDetailsElement | null
  if (details?.open && !catalogReady.value) {
    pollAttempts = 0
    void refreshCatalog(false)
  }
}

onMounted(() => {
  void refreshCatalog(true)
})

watch(normalizedCountry, (next, prev) => {
  if (prev !== undefined && next !== prev) {
    const prevWasCn = !prev || prev === 'CN'
    const nextIsCn = !next || next === 'CN'
    if (prevWasCn !== nextIsCn || (!nextIsCn && prev !== next)) {
      filters.value.cityIso = undefined
    }
    if (next && next !== 'CN' && next !== 'N/A') {
      fetchWorldCities(next, '')
    } else {
      worldCityOptions.value = []
    }
  }
})

function onAsnSearch(value: string) {
  if (asnTimer) clearTimeout(asnTimer)
  const trimmed = value.trim()
  asnQuery.value = trimmed
  const seq = ++asnRequestSeq
  asnTimer = setTimeout(async () => {
    asnLoading.value = true
    try {
      const page = await uiApi.searchGeoIpAsns(trimmed, ASN_PAGE_SIZE, 0)
      if (seq === asnRequestSeq && !unmounted) {
        asnOptions.value = page
        asnHasMore.value = page.length >= ASN_PAGE_SIZE
      }
    } catch {
      // Keep existing options on transient error.
    } finally {
      if (seq === asnRequestSeq) {
        asnLoading.value = false
      }
    }
  }, 200)
}

async function onAsnReachBottom() {
  if (asnLoading.value || !asnHasMore.value) return
  const query = asnQuery.value
  const offset = asnOptions.value.length
  const seq = asnRequestSeq
  asnLoading.value = true
  try {
    const nextPage = await uiApi.searchGeoIpAsns(query, ASN_PAGE_SIZE, offset)
    if (seq === asnRequestSeq && !unmounted) {
      if (nextPage.length > 0) {
        const existing = new Set(asnOptions.value.map((item) => item.number))
        const appended = nextPage.filter((item) => !existing.has(item.number))
        asnOptions.value = [...asnOptions.value, ...appended]
      }
      asnHasMore.value = nextPage.length >= ASN_PAGE_SIZE
    }
  } catch {
    // Ignore transient pagination error.
  } finally {
    if (seq === asnRequestSeq) {
      asnLoading.value = false
    }
  }
}

function fetchWorldCities(country: string, query: string) {
  if (cityTimer) clearTimeout(cityTimer)
  cityTimer = setTimeout(async () => {
    worldCityLoading.value = true
    try {
      worldCityOptions.value = await uiApi.searchGeoIpCities(country, query.trim(), 50)
    } catch {
      // Keep existing options on transient error.
    } finally {
      worldCityLoading.value = false
    }
  }, 200)
}

function onWorldCitySearch(value: string) {
  const country = normalizedCountry.value
  if (!country || country === 'CN' || country === 'N/A') return
  fetchWorldCities(country, value)
}

function onIspSearch(value: string) {
  if (ispTimer) clearTimeout(ispTimer)
  const trimmed = value.trim()
  if (!trimmed) {
    remoteIsps.value = []
    return
  }
  ispTimer = setTimeout(async () => {
    ispLoading.value = true
    try {
      remoteIsps.value = await uiApi.searchGeoIpIsps(trimmed, 50)
    } catch {
      // Keep prefilled options on transient error.
    } finally {
      ispLoading.value = false
    }
  }, 200)
}

onBeforeUnmount(() => {
  unmounted = true
  if (asnTimer) clearTimeout(asnTimer)
  if (cityTimer) clearTimeout(cityTimer)
  if (ispTimer) clearTimeout(ispTimer)
  if (pollTimer) clearTimeout(pollTimer)
})
</script>

<template>
  <details class="geo-filters" @toggle="onDetailsToggle">
    <summary>
      <span>{{ t('geoFilters.title') }}</span>
      <a-tag v-if="count" color="arcoblue" size="small">{{ count }}</a-tag>
    </summary>
    <p class="muted">{{ t('geoFilters.hint') }}</p>
    <div class="geo-fields">
      <a-form-item :label="t('geoFilters.countryIso')">
        <a-select
          v-model="filters.countryIso"
          :placeholder="t('geoFilters.countryPlaceholder')"
          :loading="optionsLoading || (!catalogReady && !options.countries.length)"
          allow-search
          allow-create
          allow-clear
        >
          <a-option
            v-for="country in options.countries"
            :key="country.iso"
            :value="country.iso"
            :label="`${country.iso} - ${country.name}`"
          />
          <a-option value="N/A" :label="t('common.notAvailable')" />
        </a-select>
      </a-form-item>

      <a-form-item :label="t('geoFilters.region')">
        <a-cascader
          v-if="useCnDivisionPicker"
          v-model="filters.cityIso"
          :options="cnCascaderOptions"
          :placeholder="t('geoFilters.regionPlaceholder')"
          :loading="optionsLoading"
          check-strictly
          allow-search
          allow-clear
          expand-trigger="hover"
        />
        <a-select
          v-else
          v-model="filters.cityIso"
          :placeholder="t('geoFilters.cityPlaceholder')"
          :loading="worldCityLoading"
          :filter-option="false"
          allow-search
          allow-create
          allow-clear
          @search="onWorldCitySearch"
        >
          <a-option
            v-for="city in worldCityOptions"
            :key="city.id"
            :value="String(city.id)"
            :label="city.name"
          />
          <a-option value="N/A" :label="t('common.notAvailable')" />
        </a-select>
      </a-form-item>

      <a-form-item :label="t('geoFilters.asNumber')">
        <a-select
          v-model="filters.asNumber"
          :options="asnSelectOptions"
          :virtual-list-props="{ height: 240 }"
          :placeholder="t('geoFilters.asPlaceholder')"
          :loading="asnLoading || (!catalogReady && !asnOptions.length)"
          :filter-option="false"
          allow-search
          allow-create
          allow-clear
          @search="onAsnSearch"
          @dropdown-reach-bottom="onAsnReachBottom"
        />
      </a-form-item>

      <a-form-item :label="t('geoFilters.isp')">
        <a-select
          v-model="filters.isp"
          :placeholder="t('geoFilters.ispPlaceholder')"
          :loading="optionsLoading || ispLoading || (!catalogReady && !mergedIspOptions.length)"
          allow-search
          allow-create
          allow-clear
          @search="onIspSearch"
        >
          <a-option
            v-for="isp in mergedIspOptions"
            :key="isp"
            :value="isp"
            :label="isp"
          />
          <a-option value="N/A" :label="t('common.notAvailable')" />
        </a-select>
      </a-form-item>

      <a-form-item :label="t('geoFilters.netType')">
        <a-select
          v-model="filters.netType"
          :placeholder="t('geoFilters.netTypePlaceholder')"
          :loading="optionsLoading || (!catalogReady && !options.netTypes.length)"
          allow-search
          allow-create
          allow-clear
        >
          <a-option
            v-for="netType in options.netTypes"
            :key="netType"
            :value="netType"
            :label="netType"
          />
          <a-option value="N/A" :label="t('common.notAvailable')" />
        </a-select>
      </a-form-item>
    </div>
  </details>
</template>

<style scoped>
.geo-filters {
  border-top: 1px solid var(--color-border-2);
  margin-top: 4px;
}
summary {
  cursor: pointer;
  color: var(--color-text-1);
  font-weight: 500;
  padding: 10px 0;
}
summary span {
  margin-right: 8px;
}
p {
  margin: 0 0 12px;
  line-height: 1.5;
}
.geo-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 240px), 1fr));
  column-gap: 16px;
}
</style>
