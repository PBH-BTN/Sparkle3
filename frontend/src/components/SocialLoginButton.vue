<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { LoginButton } from '@/api/adminTypes'
import SocialProviderIcon from './SocialProviderIcon.vue'

defineProps<{ button: LoginButton }>()
const { t } = useI18n()
</script>

<template>
  <a-button
    size="large"
    long
    class="provider-button"
    :style="{ backgroundColor: button.backgroundColor ?? undefined, color: button.textColor ?? undefined }"
  >
    <span class="provider-content">
      <SocialProviderIcon :instance="button.key" :brand="button.brand" :name="button.name" :url="button.iconUrl" />
      <span class="label">{{ t('social.login', { name: button.name }) }}</span>
    </span>
  </a-button>
</template>

<style scoped>
.provider-button.arco-btn {
  height: auto;
  min-height: 44px;
  padding: 10px 16px;
  color: var(--color-text-1);
  background: var(--color-bg-2);
  border: 1px solid var(--color-border-3);
  font-weight: 500;
}
.provider-button.arco-btn:not(:disabled):hover {
  border-color: rgb(var(--primary-6));
  background: var(--color-primary-light-1);
}
.provider-content {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-width: 0;
}
.label { text-wrap: balance; line-height: 22px; white-space: normal; overflow-wrap: anywhere; }
</style>
