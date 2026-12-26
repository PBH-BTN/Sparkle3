<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { IconCopy, IconPlus } from '@arco-design/web-vue/es/icon'
import SocialProviderIcon from '@/components/SocialProviderIcon.vue'
import { loginCatalog } from '@/api/admin'
import type { LoginConfig, LoginVersion } from '@/api/adminTypes'
import { brands, templates } from './loginTemplates'

const { t } = useI18n()
const props = defineProps<{ versions: LoginVersion[] }>()
const emit = defineEmits<{ reload: [] }>()
const visible = ref(false)
const editing = ref(false)
const busy = ref(false)
const secret = ref('')
const draft = ref<LoginConfig>({ key: '', name: '', type: '', callback: '', settings: {} })
const methods = computed(() => Object.keys(templates).map(type => ({
  label: brands[type] ?? t('catalog.' + type), value: type,
})))
const groups = computed(() => [...new Set(props.versions.map(v => v.key))].map(key =>
  props.versions.filter(v => v.key === key)))
const origin = ref('')
const originInput = ref('')
const savingOrigin = ref(false)

async function saveOrigin() {
  if (savingOrigin.value) return
  savingOrigin.value = true
  try {
    const saved = await loginCatalog.saveBase(originInput.value.trim())
    origin.value = originInput.value = saved.origin
    Message.success(t('social.saved'))
  } catch {
    Message.error(t('catalog.originInvalid'))
  } finally {
    savingOrigin.value = false
  }
}

onMounted(async () => {
  try {
    origin.value = originInput.value = (await loginCatalog.base()).origin
  } catch {
    Message.error(t('catalog.failed'))
  }
})
const callbackUrl = computed(() => origin.value + (draft.value.callback || '/auth/callback/' + draft.value.key))
const isDirectory = computed(() => draft.value.type === 'LDAP')
const isOpenId = computed(() => ['STEAM', 'OPENID2'].includes(draft.value.type))
const fields = computed(() => Object.keys(templates[draft.value.type] ?? {}).filter(key =>
  !['auth', 'pkce'].includes(key) && !(key === 'userinfo' && ['WECHAT', 'AFDIAN'].includes(draft.value.type))))
function select(type: string) {
  draft.value = { type, key: type === 'GITHUB' ? '' : type.toLowerCase(), name: brands[type] ?? t('catalog.' + type), callback: '',
    settings: { ...templates[type], registration: 'false' } }
  secret.value = ''
}
function open(item?: LoginVersion, copy = false) {
  editing.value = !!item && !copy
  if (item) {
    draft.value = { type: item.type, name: item.name, key: copy ? '' : item.key, callback: copy ? '' : item.callback,
      settings: { ...item.settings } }
  } else select('GITHUB')
  if (!item) draft.value.key = ''
  secret.value = ''
  visible.value = true
}
async function copyCallback() {
  await navigator.clipboard.writeText(callbackUrl.value)
  Message.success(t('common.copied'))
}
async function discover() {
  try {
    const issuer = draft.value.settings.issuer
    if (!issuer) return
    const fields = await loginCatalog.discover(issuer)
    if (issuer === draft.value.settings.issuer) Object.assign(draft.value.settings, fields)
  } catch {
    Message.error(t('catalog.discoveryFailed'))
  }
}
function fillForum() {
  if (draft.value.type !== 'FLARUM' || editing.value) return
  const base = draft.value.settings.issuer?.replace(/\/+$/, '')
  if (base) Object.assign(draft.value.settings, { issuer: base, authorization: base + '/oauth/authorize',
    token: base + '/oauth/token', jwks: base + '/.well-known/jwks.json' })
}
async function save() {
  const item = draft.value
  if (!/^[a-z][a-z0-9_-]{0,63}$/.test(item.key) || item.key === 'github' || !item.name.trim()
      || (!editing.value && props.versions.some(v => v.key === item.key))) {
    Message.error(t('catalog.invalid'))
    return false
  }
  try {
    await loginCatalog.save({ ...item, callback: item.callback || '/auth/callback/' + item.key, secret: secret.value })
    secret.value = ''
    emit('reload')
    Message.success(t('catalog.saved'))
    return true
  } catch {
    Message.error(t('catalog.failed'))
    return false
  }
}
async function run(item: LoginVersion, action: 'verify' | 'publish' | 'archive') {
  busy.value = true
  try {
    if (action === 'archive') await loginCatalog.archive(item.key)
    else await loginCatalog.action(item.key, item.version, action)
    if (action === 'verify') window.location.assign('/login/social/' + item.key)
    else emit('reload')
  } catch {
    Message.error(t(action === 'verify' ? 'social.relogin' : 'catalog.changeFailed'))
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <a-card class="surface-card" :title="t('catalog.origin')">
    <div class="origin-form">
      <a-input v-model="originInput" placeholder="https://btn.example.org" :aria-label="t('catalog.origin')"
               :disabled="savingOrigin" />
      <a-button v-if="!origin" type="primary" :loading="savingOrigin" :disabled="!originInput.trim()"
                @click="saveOrigin">{{ t('common.save') }}</a-button>
      <a-popconfirm v-else :content="t('catalog.originConfirm')" @ok="saveOrigin">
        <a-button type="primary" :loading="savingOrigin" :disabled="!originInput.trim() || originInput.trim() === origin">{{ t('common.save') }}</a-button>
      </a-popconfirm>
    </div>
    <div class="origin-help">{{ t('catalog.originHelp') }}</div>
  </a-card>
  <a-card class="surface-card" :title="t('catalog.title')">
    <template #extra>
      <a-button type="primary" :disabled="!origin" @click="open()">
        <template #icon><IconPlus /></template>{{ t('catalog.add') }}
      </a-button>
    </template>
    <a-empty v-if="!groups.length" :description="t('catalog.empty')" />
    <a-collapse v-else :bordered="false">
      <a-collapse-item v-for="group in groups" :key="group[0]!.key">
        <template #header>
          <a-space><SocialProviderIcon :instance="group[0]!.key" :brand="group[0]!.type" />
            {{ group[0]!.name }} <a-tag>{{ group[0]!.key }}</a-tag>
          </a-space>
        </template>
        <a-space wrap>
          <a-button @click="open(group[0])">{{ t('common.edit') }}</a-button>
          <a-button @click="open(group[0], true)">{{ t('common.copy') }}</a-button>
          <a-popconfirm :content="t('catalog.archiveConfirm')" @ok="run(group[0]!, 'archive')">
            <a-button status="danger" :disabled="busy">{{ t('catalog.archive') }}</a-button>
          </a-popconfirm>
        </a-space>
        <div v-for="item in group" :key="item.version" class="version">
          <a-space>
            <span>v{{ item.version }}</span>
            <a-tag :color="item.active ? 'green' : item.verified ? 'arcoblue' : 'gray'">
              {{ t(item.active ? 'catalog.active' : item.verified ? 'catalog.verified' : 'catalog.draft') }}
            </a-tag>
          </a-space>
          <a-space>
            <a-button type="text" :disabled="busy" @click="run(item, 'verify')">{{ t('social.verify') }}</a-button>
            <a-button v-if="!item.active && item.verified" type="primary" :disabled="busy" @click="run(item, 'publish')">
              {{ t('catalog.publish') }}
            </a-button>
          </a-space>
        </div>
      </a-collapse-item>
    </a-collapse>
    <a-alert v-if="!origin" type="warning">{{ t('catalog.missing') }}</a-alert>
    <a-drawer v-model:visible="visible" width="min(560px, 100vw)" :title="t(editing ? 'catalog.edit' : 'catalog.add')"
              :ok-text="t('catalog.save')" :on-before-ok="save" @close="secret = ''">
      <a-form :model="draft" layout="vertical">
        <a-form-item :label="t('catalog.type')">
          <a-select :model-value="draft.type" :disabled="editing" @change="select(String($event))">
            <template #prefix><SocialProviderIcon :instance="draft.type" /></template>
            <a-option v-for="opt in methods" :key="opt.value" :value="opt.value">
              <a-space><SocialProviderIcon :instance="opt.value" />{{ opt.label }}</a-space>
            </a-option>
          </a-select>
        </a-form-item>
        <a-form-item :label="t('catalog.key')" required :extra="t('catalog.keyHint')">
          <a-input v-model="draft.key" :disabled="editing" :max-length="64" />
        </a-form-item>
        <a-form-item :label="t('social.name')" required>
          <a-input v-model="draft.name" :disabled="editing" :max-length="100" />
        </a-form-item>
        <a-form-item v-if="!isDirectory" :label="t('catalog.callback')">
          <a-input v-model="draft.callback" :disabled="editing" :placeholder="'/auth/callback/' + draft.key">
            <template #append>
              <a-button :disabled="!origin" :aria-label="t('common.copy')" @click="copyCallback">
                <template #icon><IconCopy /></template>
              </a-button>
            </template>
          </a-input>
          <template #extra>{{ origin ? callbackUrl : t('catalog.missing') }}</template>
        </a-form-item>
        <a-form-item v-if="!isDirectory && !isOpenId" label="Client ID">
          <a-input v-model="draft.settings.client" :disabled="editing" autocomplete="off" />
        </a-form-item>
        <a-form-item v-if="!isOpenId" :extra="t('catalog.secretHint')" :label="isDirectory ? t('catalog.bindPassword') : 'Client secret'">
          <a-input-password v-model="secret" autocomplete="new-password" :placeholder="editing ? t('catalog.keep') : ''" />
        </a-form-item>
        <a-form-item v-if="!editing && ['OIDC', 'FLARUM'].includes(draft.type)" :label="t('catalog.issuer')">
          <a-input-group>
            <a-input v-model="draft.settings.issuer" @blur="fillForum" />
            <a-button @click="discover">{{ t('catalog.discover') }}</a-button>
          </a-input-group>
        </a-form-item>
        <a-form-item v-for="key in fields.filter(field => field !== 'issuer' || editing || !['OIDC', 'FLARUM'].includes(draft.type))" :key="key" :label="t('catalog.' + key)">
          <a-input v-model="draft.settings[key]"
                   :disabled="(editing && !['scope', 'filter', 'group', 'bind'].includes(key))
                     || (key === 'subject' && !['LDAP', 'OIDC', 'OAUTH2'].includes(draft.type))"
                   @blur="key === 'issuer' && fillForum()" />
        </a-form-item>
        <template v-if="!isOpenId && !isDirectory">
          <a-form-item :label="t('catalog.auth')">
            <a-radio-group v-model="draft.settings.auth" type="button">
              <a-radio value="post">POST</a-radio><a-radio value="basic">Basic</a-radio>
            </a-radio-group>
          </a-form-item>
          <a-form-item label="PKCE (S256)">
            <a-switch v-model="draft.settings.pkce" checked-value="true" unchecked-value="false" />
          </a-form-item>
        </template>
        <a-form-item :label="t('catalog.registration')">
          <a-switch v-model="draft.settings.registration" checked-value="true" unchecked-value="false" />
        </a-form-item>
      </a-form>
    </a-drawer>
  </a-card>
</template>

<style scoped>
.origin-form { display: flex; gap: 12px; max-width: 640px; }
.origin-form :deep(.arco-input-wrapper) { flex: 1; min-width: 0; }
.origin-help { margin-top: 8px; color: var(--color-text-3); font-size: 12px; line-height: 1.6; }
.version { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; padding: 12px 0; }
.version + .version { border-top: 1px solid var(--color-border-2); }
</style>
