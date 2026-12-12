<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { PeerTextMatchMode } from '@/api/types'

const { t } = useI18n()
defineProps<{ label: string }>()
const value = defineModel<string>({ required: true })
const mode = defineModel<PeerTextMatchMode>('mode', { required: true })
</script>

<template>
  <a-form-item :label="label">
    <div class="peer-text">
      <!-- Label the nested input without forwarding a second click to the select trigger. -->
      <label @click.prevent>
        <span class="sr-only">{{ t('peerFilters.matchMode', { label }) }}</span>
        <a-select v-model="mode">
          <a-option value="PREFIX">{{ t('peerFilters.prefix') }}</a-option>
          <a-option value="CONTAINS">{{ t('peerFilters.contains') }}</a-option>
        </a-select>
      </label>
      <a-input v-model="value" :input-attrs="{ 'aria-label': label }" allow-clear />
    </div>
  </a-form-item>
</template>

<style scoped>
.peer-text {
  display: grid;
  grid-template-columns: 7.5em minmax(0, 1fr);
  gap: 6px;
  width: 100%;
}
</style>
