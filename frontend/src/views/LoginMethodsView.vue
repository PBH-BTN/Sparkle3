<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { loginButtons } from '@/api/admin'
import { getLoginBindings, beginLoginBinding, unlinkLogin } from '@/api'
import type { LoginBinding } from '@/api/types'
import SocialProviderIcon from '@/components/SocialProviderIcon.vue'
import PageHeader from '@/components/PageHeader.vue'

const { t } = useI18n()
const bindings = ref<LoginBinding[]>([])
const icons = ref<Record<string, string | null>>({})
const redirecting = ref(false)
const loading = ref(true)

async function load() {
  loading.value = true
  try {
    const [options, buttons] = await Promise.all([getLoginBindings(), loginButtons()])
    icons.value = Object.fromEntries(buttons.map(button => [button.key, button.iconUrl]))
    bindings.value = buttons.flatMap(button => options.filter(option => option.key === button.key))
  } finally {
    loading.value = false
  }
}
onMounted(load)

async function unlink(key: string) {
  redirecting.value = true
  try {
    await unlinkLogin(key)
    window.location.assign('/login')
  } catch {
    Message.error(t('social.unlinkDenied'))
    redirecting.value = false
  }
}

async function bind(key: string) {
  if (redirecting.value) return
  redirecting.value = true
  try {
    await beginLoginBinding(key)
    window.location.assign('/oauth2/authorization/' + encodeURIComponent(key))
  } catch {
    Message.error(t('social.relogin'))
    redirecting.value = false
  }
}

</script>

<template>
  <div class="page-stack">
    <PageHeader :title="t('accountSettings.loginMethod')" :description="t('social.personal')" />
    <a-spin v-if="loading" />
    <a-card v-else-if="bindings.length" class="surface-card">
      <div>
        <div v-for="item in bindings" :key="item.key" class="binding-row">
          <SocialProviderIcon :instance="item.key" :brand="item.brand" :name="item.name" :url="icons[item.key]" />
          <span>{{ item.name }}</span>
          <a-space v-if="item.bound">
            <a-tag color="green">{{ t('social.bound') }}</a-tag>
            <a-popconfirm v-if="bindings.filter(method => method.bound).length > 1" :content="t('social.unlinkConfirm')" @ok="unlink(item.key)">
              <a-button size="small" type="text" status="danger" :disabled="redirecting">{{ t('social.unlink') }}</a-button>
            </a-popconfirm>
          </a-space>
          <a-popconfirm v-else :content="t('social.confirm')" @ok="bind(item.key)">
            <a-button :disabled="redirecting">{{ t('social.bind') }}</a-button>
          </a-popconfirm>
        </div>
      </div>
    </a-card>
    <a-empty v-else :description="t('social.empty')">
      <a-button @click="load">{{ t('common.retry') }}</a-button>
    </a-empty>
  </div>
</template>

<style scoped>
.binding-row {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  gap: 12px;
  align-items: center;
  padding: 12px 0;
  overflow-wrap: anywhere;
}
.binding-row + .binding-row { border-top: 1px solid var(--color-border-2); }
</style>
