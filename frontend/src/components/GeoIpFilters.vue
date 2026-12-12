<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { GeoIpField, GeoIpFilter } from '@/api/types'
import { geoIpFields, geoIpFilters } from '@/utils/peerRecords'

const { t } = useI18n()
const filters = defineModel<GeoIpFilter>({ required: true })
const count = computed(() => Object.keys(geoIpFilters(filters.value) ?? {}).length)
const exact = new Set<GeoIpField>([
  'countryIso', 'cityIso', 'asNumber', 'asIpAddress', 'asNetworkAddress', 'asNetworkPrefixLength',
])
</script>

<template>
  <details class="geo-filters">
    <summary>
      <span>{{ t('geoFilters.title') }}</span>
      <a-tag v-if="count" color="arcoblue" size="small">{{ count }}</a-tag>
    </summary>
    <p class="muted">{{ t('geoFilters.hint') }}</p>
    <div class="geo-fields">
      <a-form-item v-for="field in geoIpFields" :key="field" :label="t('geoFilters.' + field)">
        <a-input
          v-model="filters[field]"
          :placeholder="t(exact.has(field) ? 'geoFilters.exact' : 'peerFilters.contains')"
          :input-attrs="{ 'aria-label': t('geoFilters.' + field) }"
          allow-clear
        />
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
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 210px), 1fr));
  column-gap: 16px;
}
</style>
