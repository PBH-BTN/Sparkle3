<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { loginButtons, saveLoginButtons } from '@/api/admin'
import type { LoginButton } from '@/api/adminTypes'

const { t } = useI18n()
const buttons = ref<LoginButton[]>([])
const busy = ref(false)

async function load() {
  busy.value = true
  try {
    buttons.value = await loginButtons()
  } finally {
    busy.value = false
  }
}

function move(index: number, direction: number) {
  const [button] = buttons.value.splice(index, 1)
  if (button) buttons.value.splice(index + direction, 0, button)
}

async function save() {
  busy.value = true
  try {
    await saveLoginButtons(buttons.value)
    Message.success(t('social.saved'))
  } finally {
    busy.value = false
  }
}
onMounted(load)
</script>

<template>
  <section class="page-stack">
    <h2>{{ t('admin.organization.pages.social-login') }}</h2>
    <a-spin v-if="busy" />
    <a-empty v-else-if="!buttons.length" :description="t('social.empty')">
      <a-button @click="load">{{ t('common.retry') }}</a-button>
    </a-empty>
    <a-card v-for="(button, i) in buttons" :key="button.key" class="surface-card">
      <template #title>{{ button.key }}</template>
      <template #extra>
        <a-space>
          <a-button :disabled="busy || !i" @click="move(i, -1)">{{ t('social.up') }}</a-button>
          <a-button :disabled="busy || i === buttons.length - 1" @click="move(i, 1)">{{ t('social.down') }}</a-button>
        </a-space>
      </template>
      <div class="fields">
        <label>{{ t('social.name') }}
          <a-input v-model="button.name" :max-length="100" :disabled="busy" />
        </label>
        <label>{{ t('social.icon') }}
          <a-input :model-value="button.iconUrl ?? ''" :disabled="busy" @input="button.iconUrl = $event || null" />
        </label>
        <label>{{ t('social.bg') }}
          <a-input :model-value="button.backgroundColor ?? ''" placeholder="#24292f" :disabled="busy" @input="button.backgroundColor = $event || null" />
        </label>
        <label>{{ t('social.fg') }}
          <a-input :model-value="button.textColor ?? ''" placeholder="#ffffff" :disabled="busy" @input="button.textColor = $event || null" />
        </label>
      </div>
      <div class="preview" :style="{ backgroundColor: button.backgroundColor ?? undefined, color: button.textColor ?? undefined }">
        <img v-if="button.iconUrl?.startsWith('https://')" :src="button.iconUrl" referrerpolicy="no-referrer" width="20" height="20" alt="" />
        {{ t('social.login', { name: button.name }) }}
      </div>
    </a-card>
    <a-button v-if="buttons.length" type="primary" :loading="busy" @click="save">{{ t('common.save') }}</a-button>
  </section>
</template>

<style scoped>
.fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
.preview {
  margin: 20px auto 0;
  padding: 12px;
  display: flex;
  justify-content: center;
  gap: 8px;
  max-width: 340px;
  background: var(--color-text-1);
  color: var(--color-bg-2);
  overflow-wrap: anywhere;
  border-radius: var(--app-radius);
}
@media (max-width: 720px) { .fields { grid-template-columns: 1fr; } }
</style>
