<script setup lang="ts">
import { useI18n } from 'vue-i18n'

const { t } = useI18n()
defineProps<{ label: string }>()
const min = defineModel<number>('min')
const max = defineModel<number>('max')
</script>

<template>
  <a-form-item :label="label">
    <div class="progress-range">
      <a-input-number
        v-model="min" :min="0" :max="100" :precision="2" hide-button allow-clear
        :placeholder="t('peerFilters.min')" :input-attrs="{ 'aria-label': t('peerFilters.minLabel', { label }) }"
      >
        <template #suffix>%</template>
      </a-input-number>
      <span aria-hidden="true">–</span>
      <a-input-number
        v-model="max" :min="0" :max="100" :precision="2" hide-button allow-clear
        :placeholder="t('peerFilters.max')" :input-attrs="{ 'aria-label': t('peerFilters.maxLabel', { label }) }"
      >
        <template #suffix>%</template>
      </a-input-number>
    </div>
  </a-form-item>
</template>

<style scoped>
.progress-range {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  align-items: center;
  gap: 6px;
  width: 100%;
}
</style>
