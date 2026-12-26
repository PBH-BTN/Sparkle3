<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import SocialCatalogEditor from './SocialCatalogEditor.vue'
import { loginCatalog } from '@/api/admin'
import type { LoginVersion } from '@/api/adminTypes'
import PageHeader from '@/components/PageHeader.vue'
import SocialLoginButton from '@/components/SocialLoginButton.vue'
import SocialProviderIcon from '@/components/SocialProviderIcon.vue'
import { IconUp, IconDown, IconRefresh } from '@arco-design/web-vue/es/icon'
import { Message } from '@arco-design/web-vue'
import { loginButtons, saveLoginButtons, loginStates, toggleLogin, loginCandidates, verifyLogin } from '@/api/admin'
import type { LoginButton, LoginState } from '@/api/adminTypes'

const { t } = useI18n()
const buttons = ref<LoginButton[]>([])
const busy = ref(false)
const states = ref<LoginState[]>([])
const versions = ref<LoginVersion[]>([])
const health = ref<Record<string, boolean>>({})
const impact = ref('')
async function countImpact(key: string, enabled: boolean) {
  impact.value = ''
  if (enabled) {
    const totals = await loginCatalog.impact(key)
    impact.value = t('catalog.impact', totals)
  }
}
const candidates = ref<LoginState[]>([])

async function verify(key: string) {
  busy.value = true
  try {
    await verifyLogin(key)
    window.location.assign('/oauth2/authorization/' + encodeURIComponent(key))
  } catch {
    Message.error(t('social.relogin'))
    busy.value = false
  }
}

async function toggle(item: LoginState) {
  busy.value = true
  try {
    await toggleLogin(item.key, !item.enabled)
    await load()
  } catch {
    Message.error(t('social.toggleFailed'))
  } finally {
    busy.value = false
  }
}

async function load() {
  busy.value = true
  try {
    const [options, current, pending, configs, checks] = await Promise.all([loginButtons(), loginStates(), loginCandidates(), loginCatalog.list(), loginCatalog.health()])
    health.value = checks
    versions.value = configs
    candidates.value = pending
    buttons.value = options
    states.value = current
  } finally {
    busy.value = false
  }
}

const draft = ref<LoginButton>({ key: '', name: '', iconUrl: null, backgroundColor: null, textColor: null })
const editing = ref(false)

function edit(item: LoginButton) {
  draft.value = { ...item }
  editing.value = true
}

async function save(next: LoginButton[]) {
  busy.value = true
  try {
    await saveLoginButtons(next)
    buttons.value = next
    Message.success(t('social.saved'))
    return true
  } catch {
    return false
  } finally {
    busy.value = false
  }
}

async function apply() {
  const item = draft.value
  if (!item || !item.name.trim() || [item.backgroundColor, item.textColor].some(
    value => value && !/^#[0-9a-f]{6}$/i.test(value)
  ) || (item.iconUrl && !item.iconUrl.startsWith('https://'))) {
    Message.error(t('social.invalid'))
    return false
  }
  return save(buttons.value.map(button => button.key === item.key ? item : button))
}

function move(index: number, direction: number) {
  const next = [...buttons.value]
  const [button] = next.splice(index, 1)
  if (!button) return
  next.splice(index + direction, 0, button)
  void save(next)
}

onMounted(load)
</script>

<template>
  <div class="page-stack">
    <PageHeader :title="t('admin.organization.pages.social-login')" :description="t('social.description')">
      <template #actions>
        <a-button :loading="busy" @click="load">
          <template #icon><IconRefresh /></template>
          {{ t('common.refresh') }}
        </a-button>
      </template>
    </PageHeader>
    <a-card class="surface-card" :loading="busy && !states.length">
      <a-empty v-if="!states.length" :description="t('social.empty')" />
      <div v-for="(item, i) in [...buttons, ...states.filter(s => !s.enabled)]" :key="item.key" class="provider-row">
        <div class="identity">
          <SocialProviderIcon :instance="item.key" :brand="item.brand" :name="item.name" :url="buttons[i]?.iconUrl" />
          <span>{{ item.name }}</span>
          <a-tag v-if="health[item.key] === false" color="red">{{ t('catalog.unreachable') }}</a-tag>
        </div>
        <a-space v-if="buttons[i]" class="actions" :size="4">
          <a-button-group>
            <a-button size="small" :aria-label="t('social.up')" :disabled="busy || !i" @click="move(i, -1)">
              <template #icon><IconUp /></template>
            </a-button>
            <a-button size="small" :aria-label="t('social.down')" :disabled="busy || i === buttons.length - 1" @click="move(i, 1)">
              <template #icon><IconDown /></template>
            </a-button>
          </a-button-group>
          <a-button type="text" :disabled="busy" @click="edit(buttons[i]!)">{{ t('common.edit') }}</a-button>
        </a-space>
        <a-popconfirm :content="buttons[i] ? impact || t('social.disable') : t('social.enable')"
                      @popup-visible-change="open => open && countImpact(item.key, !!buttons[i])"
                      @ok="toggle({ key: item.key, name: item.name, enabled: !!buttons[i] })">
          <a-switch class="switch" :model-value="!!buttons[i]" :disabled="busy" :aria-label="item.name" />
        </a-popconfirm>
      </div>
    </a-card>
    <a-card v-if="candidates.length" class="surface-card" :title="t('social.pending')">
      <div v-for="item in candidates" :key="item.key" class="provider-row">
        <div class="identity">
          <SocialProviderIcon :instance="item.key" :brand="item.brand" :name="item.name" />
          <span>{{ item.name }}</span>
          <a-tag v-if="health[item.key] === false" color="red">{{ t('catalog.unreachable') }}</a-tag>
        </div>
        <a-button class="switch" :disabled="busy" @click="verify(item.key)">{{ t('social.verify') }}</a-button>
      </div>
    </a-card>
    <SocialCatalogEditor :versions="versions" @reload="load" />
    <a-modal v-model:visible="editing" :title="t('social.appearance')" :on-before-ok="apply"
             :ok-text="t('common.save')" width="min(480px, 94vw)">
      <a-form :model="draft" layout="vertical">
        <a-form-item :label="t('social.name')" required>
          <a-input v-model="draft.name" :max-length="100" />
        </a-form-item>
        <a-form-item :label="t('social.icon')">
          <a-input :model-value="draft.iconUrl ?? ''" allow-clear placeholder="https://…" @input="draft.iconUrl = $event || null" @clear="draft.iconUrl = null" />
        </a-form-item>
        <div class="colors">
          <a-form-item v-for="key in (['backgroundColor', 'textColor'] as const)" :key="key"
                       :label="t(key === 'backgroundColor' ? 'social.bg' : 'social.fg')">
            <a-input :model-value="draft[key] ?? ''" allow-clear :placeholder="t('social.auto')"
                     @input="draft[key] = $event || null" @clear="draft[key] = null">
              <template #prefix>
                <input type="color" :aria-label="t(key === 'backgroundColor' ? 'social.bg' : 'social.fg')"
                       :value="draft[key] || (key === 'backgroundColor' ? '#ffffff' : '#1d2129')"
                       @input="draft[key] = ($event.target as HTMLInputElement).value" />
              </template>
            </a-input>
          </a-form-item>
        </div>
        <div class="preview"><SocialLoginButton :button="draft" :tabindex="-1" /></div>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.provider-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 20px;
  padding: 14px 0;
}
.provider-row + .provider-row { border-top: 1px solid var(--color-border-2); }
.identity { display: flex; align-items: center; gap: 12px; overflow-wrap: anywhere; font-weight: 500; }
.switch { grid-column: 3; }
.colors { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
input[type=color] { border: none; padding: 0; background: transparent; width: 22px; height: 28px; cursor: pointer; }
.preview { padding: 16px 10px; border-radius: var(--app-radius); background: var(--color-fill-1); pointer-events: none; }
@media (max-width: 720px) {
  .provider-row { gap: 10px; }
  .identity { grid-column: 1 / 3; }
  .actions { grid-row: 2; grid-column: 1 / 4; margin-left: 32px; }
  .switch { grid-row: 1; }
}
</style>
