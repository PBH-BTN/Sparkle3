<script setup lang="ts">
import { useI18n } from 'vue-i18n'

const { t } = useI18n()
const startsAt = defineModel<string | null>('startsAt', { required: true })
const endsAt = defineModel<string | null>('endsAt', { required: true })
</script>

<template>
  <div class="window-fields">
    <label>{{ t('ruleWindow.start') }}
      <a-date-picker :model-value="startsAt ?? undefined" show-time allow-clear value-format="YYYY-MM-DDTHH:mm:ssZ"
        style="width: 100%" @update:model-value="startsAt = $event ? String($event) : null" />
    </label>
    <label>{{ t('ruleWindow.end') }}
      <a-date-picker :model-value="endsAt ?? undefined" show-time allow-clear value-format="YYYY-MM-DDTHH:mm:ssZ"
        style="width: 100%" @update:model-value="endsAt = $event ? String($event) : null" />
    </label>
    <span v-if="startsAt && endsAt && Date.parse(startsAt) >= Date.parse(endsAt)" class="error">{{ t('ruleWindow.invalid') }}</span>
    <span v-else class="muted">{{ t('ruleWindow.hint') }}</span>
  </div>
</template>

<style scoped>
.window-fields { display: grid; gap: 10px; grid-template-columns: repeat(auto-fit, minmax(min(205px, 100%), 1fr)); }
.window-fields label { display: grid; gap: 6px; }
.window-fields span { grid-column: 1 / -1; font-size: 13px; }
.error { color: rgb(var(--danger-6)); }
</style>
