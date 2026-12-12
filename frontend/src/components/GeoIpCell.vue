<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { BanHistoryRecord } from '@/api/types'
import { geoIp, geoIpDetails, geoIpFields } from '@/utils/peerRecords'

const { t } = useI18n()
const props = defineProps<{ record: Pick<BanHistoryRecord, 'peerGeoip'> }>()
const details = computed(() => geoIpDetails(props.record.peerGeoip))
</script>

<template>
  <a-popover v-if="record.peerGeoip" :trigger="['hover', 'focus']">
    <span tabindex="0" class="table-cell-ellipsis geo-summary">{{ geoIp(record) }}</span>
    <template #content>
      <dl class="geo-details">
        <template v-for="field in geoIpFields" :key="field">
          <dt class="muted">{{ t('geoFilters.' + field) }}</dt>
          <dd>{{ details[field] === '' ? t('common.notAvailable') : details[field] ?? t('common.notAvailable') }}</dd>
        </template>
      </dl>
    </template>
  </a-popover>
  <span v-else>{{ t('common.notAvailable') }}</span>
</template>

<style scoped>
.geo-summary {
  font-size: 12px;
  cursor: help;
}
.geo-details {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 4px 12px;
  margin: 0;
  width: min(360px, 75vw);
  max-height: 65vh;
  overflow-y: auto;
  line-height: 1.5;
}
dd {
  margin: 0;
  overflow-wrap: anywhere;
}
</style>
