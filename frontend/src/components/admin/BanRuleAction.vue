<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { BanRuleCoverage } from '@/api/adminTypes'

defineProps<{ hits?: BanRuleCoverage['matches'][string]; disabled: boolean }>()
defineEmits<{ add: [] }>()
const { t, te } = useI18n()
</script>

<template>
  <a-space :size="4">
    <a-popover v-if="hits?.length" :trigger="['hover', 'focus']">
      <a-tag color="red" tabindex="0">{{ t('banRanking.banned') }}</a-tag>
      <template #content>
        <div class="matches">
          <div v-for="(hit, i) in hits" :key="i">
            {{ hit.category || (te('rulePreview.sources.' + hit.source)
              ? t('rulePreview.sources.' + hit.source) : t('banRanking.generated')) }}
          </div>
        </div>
      </template>
    </a-popover>
    <a-button type="text" size="mini" :disabled="disabled" @click="$emit('add')">
      {{ t('banRanking.quick') }}
    </a-button>
  </a-space>
</template>

<style scoped>
.matches { max-width: min(360px, 75vw); max-height: 45vh; overflow: auto; overflow-wrap: anywhere; }
</style>
