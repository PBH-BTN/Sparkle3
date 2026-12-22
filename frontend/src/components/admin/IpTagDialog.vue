<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { IpTagCategory, IpTagInfo, IpTagSubscription } from '@/api/adminTypes'
import IpTagIcon, { IP_TAG_ICON_NAMES, hasIpTagIcon } from '@/components/IpTagIcon.vue'
import {
  IPV4_TAG_PREFIXES,
  IPV6_TAG_PREFIXES,
  applyTagPrefixes,
  detectDefaultPrefixes,
  isIpv6Network,
} from '@/utils/ipScope'

const emit = defineEmits<{ saved: [] }>()
const { t } = useI18n()
const visible = ref(false)
const busy = ref(false)
const saving = ref(false)
const quick = ref(false)
const existing = ref(false)
const choices = ref<IpTagInfo[]>([])
const categories = ref<IpTagCategory[]>([])
const total = ref(0)
const target = ref<number>()
const editing = ref<number>()
const revision = ref<number>()
const name = ref('')
const color = ref('#165dff')
const categoryId = ref<number | undefined>(undefined)
const icon = ref<string | undefined>(undefined)
const content = ref('')
const rawNetworks = ref<string[]>([])
const ipv4Prefix = ref(32)
const ipv6Prefix = ref(128)
const hasIpv4 = computed(() => rawNetworks.value.some(n => !isIpv6Network(n)))
const hasIpv6 = computed(() => rawNetworks.value.some(n => isIpv6Network(n)))
const urls = ref('')
const asns = ref('')
const subscriptions = ref<IpTagSubscription[]>([])
const urlSubscriptions = computed(() => subscriptions.value.filter(s => s.type !== 'asn'))
const asnSubscriptions = computed(() => subscriptions.value.filter(s => s.type === 'asn'))
const previewIcon = computed(() => {
  if (icon.value) return icon.value
  if (categoryId.value) return categories.value.find(c => c.id === categoryId.value)?.icon ?? null
  return null
})
const disabled = computed(() => busy.value || saving.value || (existing.value ? !target.value : !name.value.trim()))

function removeSubscription(id: number) {
  const index = subscriptions.value.findIndex(s => s.id === id)
  if (index >= 0) subscriptions.value.splice(index, 1)
}

async function more() {
  busy.value = true
  try {
    const data = await adminApi.ipTags(Math.floor(choices.value.length / 100) + 1)
    choices.value.push(...data.records)
    total.value = data.total
  } finally {
    busy.value = false
  }
}

async function open(networks?: string[], id?: number, defaultCategoryId?: number | null) {
  if (busy.value || saving.value) return
  quick.value = !!networks
  existing.value = false
  editing.value = id
  revision.value = undefined
  target.value = undefined
  name.value = ''
  color.value = '#165dff'
  categoryId.value = defaultCategoryId && defaultCategoryId > 0 ? defaultCategoryId : undefined
  icon.value = undefined
  urls.value = ''
  asns.value = ''
  subscriptions.value = []
  rawNetworks.value = networks ? networks.map(n => n.trim()).filter(Boolean) : []
  const defaults = detectDefaultPrefixes(rawNetworks.value)
  ipv4Prefix.value = defaults.v4
  ipv6Prefix.value = defaults.v6
  content.value = networks ? applyTagPrefixes(rawNetworks.value, ipv4Prefix.value, ipv6Prefix.value).join('\n') : ''
  choices.value = []
  total.value = 0
  visible.value = true
  busy.value = true
  try {
    categories.value = await adminApi.ipTagCategories()
    if (id) {
      const data = await adminApi.ipTag(id)
      name.value = data.name
      color.value = data.color
      categoryId.value = data.categoryId ?? undefined
      icon.value = data.icon ?? undefined
      content.value = data.networks.join('\n')
      subscriptions.value = data.subscriptions
      revision.value = data.revision
    } else if (networks) {
      await more()
      existing.value = choices.value.length > 0
    }
  } catch {
    visible.value = false
  } finally {
    busy.value = false
  }
}

function updateQuickScope() {
  if (!quick.value) return
  content.value = applyTagPrefixes(rawNetworks.value, ipv4Prefix.value, ipv6Prefix.value).join('\n')
}

async function save() {
  if (disabled.value) return false
  saving.value = true
  try {
    const networks = content.value.split(/\r?\n/).map(line => line.trim()).filter(Boolean)
    if (existing.value && target.value) {
      await adminApi.appendIpTag(target.value, networks)
    } else {
      await adminApi.saveIpTag({
        name: name.value.trim(),
        color: color.value,
        categoryId: categoryId.value ?? null,
        icon: icon.value?.trim() || null,
        networks,
        revision: revision.value,
        subscriptionUrls: quick.value ? undefined : urls.value.split(/\r?\n/).map(line => line.trim()).filter(Boolean),
        subscriptionAsns: quick.value ? undefined : asns.value.split(/[\r\n,\s]+/).map(item => item.trim()).filter(Boolean),
        keepSubscriptions: quick.value ? undefined : subscriptions.value.map(source => source.id),
      }, editing.value)
    }
    Message.success(t('ipTags.saved'))
    emit('saved')
    return true
  } catch (error) {
    const status = error instanceof ApiError ? error.status : 0
    Message.error(t(status === 409 ? 'ipTags.conflict' : status === 400 ? 'ipTags.invalid' : 'ipTags.failed'))
    return false
  } finally {
    saving.value = false
  }
}

defineExpose({ open })
</script>

<template>
  <a-modal v-model:visible="visible" :title="t(quick ? 'ipTags.quick' : editing ? 'ipTags.edit' : 'ipTags.create')"
    width="min(540px, 94vw)" :on-before-ok="save" :ok-button-props="{ disabled }" :ok-loading="saving"
    :mask-closable="!saving" :closable="!saving" :cancel-button-props="{ disabled: saving }">
    <a-spin :loading="busy" style="width: 100%">
      <a-form :model="{ name, color, categoryId, icon, content, target }" layout="vertical">
        <a-form-item v-if="quick && choices.length">
          <a-radio-group v-model="existing" type="button">
            <a-radio :value="true">{{ t('ipTags.existing') }}</a-radio>
            <a-radio :value="false">{{ t('ipTags.create') }}</a-radio>
          </a-radio-group>
        </a-form-item>
        <a-form-item v-if="existing" :label="t('ipTags.choose')">
          <a-select v-model="target" allow-search :placeholder="t('ipTags.choose')">
            <a-option v-for="item in choices" :key="item.id" :value="item.id" :label="item.name">
              <a-space size="mini">
                <a-tag :color="item.color">
                  <template v-if="item.effectiveIcon" #icon><IpTagIcon :name="item.effectiveIcon" /></template>
                  {{ item.name }}
                </a-tag>
                <span v-if="item.categoryName" style="color: var(--color-text-3); font-size: 12px">{{ item.categoryName }}</span>
              </a-space>
            </a-option>
          </a-select>
          <a-button v-if="choices.length < total" :disabled="busy" @click="more">{{ t('ipTags.more') }}</a-button>
        </a-form-item>
        <template v-else>
          <a-form-item :label="t('ipTags.name')" required>
            <a-input v-model="name" :max-length="64" show-word-limit />
          </a-form-item>
          <a-form-item :label="t('ipTags.category')">
            <a-select v-model="categoryId" allow-clear :placeholder="t('ipTags.uncategorized')">
              <a-option v-for="cat in categories" :key="cat.id" :value="cat.id" :label="cat.name">
                <a-space size="mini">
                  <IpTagIcon v-if="cat.icon" :name="cat.icon" />
                  <span>{{ cat.name }}</span>
                </a-space>
              </a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('ipTags.icon')" :extra="t('ipTags.iconInheritHint')">
            <a-select v-model="icon" allow-clear allow-search allow-create :placeholder="t('ipTags.iconPlaceholder')">
              <template v-if="hasIpTagIcon(icon)" #prefix>
                <IpTagIcon :name="icon" />
              </template>
              <a-option v-for="iconName in IP_TAG_ICON_NAMES" :key="iconName" :value="iconName" :label="iconName">
                <a-space size="mini">
                  <IpTagIcon :name="iconName" />
                  <span>{{ iconName }}</span>
                </a-space>
              </a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('ipTags.color')">
            <a-space wrap>
              <input v-model="color" type="color" :aria-label="t('ipTags.color')" />
              <a-tag :color="color">
                <template v-if="previewIcon" #icon><IpTagIcon :name="previewIcon" /></template>
                {{ name || t('ipTags.name') }}
              </a-tag>
            </a-space>
          </a-form-item>
        </template>
        <a-form-item v-if="quick && (hasIpv4 || hasIpv6)" :label="t('ipTags.scopeRange')">
          <a-space direction="vertical" size="mini">
            <a-space v-if="hasIpv4" align="center" size="small">
              <span v-if="hasIpv6" style="font-size: 12px; color: var(--color-text-3)">IPv4</span>
              <a-radio-group v-model="ipv4Prefix" type="button" size="small" @change="updateQuickScope">
                <a-radio v-for="p in IPV4_TAG_PREFIXES" :key="p" :value="p">
                  {{ p === 32 ? `${t('ipTags.singleIp')} (/32)` : `/${p}` }}
                </a-radio>
              </a-radio-group>
            </a-space>
            <a-space v-if="hasIpv6" align="center" size="small">
              <span v-if="hasIpv4" style="font-size: 12px; color: var(--color-text-3)">IPv6</span>
              <a-radio-group v-model="ipv6Prefix" type="button" size="small" @change="updateQuickScope">
                <a-radio v-for="p in IPV6_TAG_PREFIXES" :key="p" :value="p">
                  {{ p === 128 ? `${t('ipTags.singleIp')} (/128)` : `/${p}` }}
                </a-radio>
              </a-radio-group>
            </a-space>
          </a-space>
        </a-form-item>
        <a-form-item :label="t('ipTags.networks')" :extra="quick ? undefined : t('ipTags.hint')">
          <a-textarea v-model="content" :readonly="quick" :auto-size="{ minRows: quick ? 2 : 7, maxRows: 10 }" />
        </a-form-item>
        <a-form-item v-if="!quick" :label="t('ipTags.sources')" :extra="t('ipTags.sourceHint')">
          <a-space direction="vertical" fill style="width: 100%; min-width: 0">
            <a-tag v-for="source in urlSubscriptions" :key="source.id" closable
              style="max-width: 100%; height: auto; overflow-wrap: anywhere" @close="removeSubscription(source.id)">
              {{ t('ipTags.source', { host: source.host, count: source.count }) }}
            </a-tag>
            <a-textarea v-model="urls" :auto-size="{ minRows: 2, maxRows: 5 }" :placeholder="t('ipTags.sourcePlaceholder')" />
          </a-space>
        </a-form-item>
        <a-form-item v-if="!quick" :label="t('ipTags.asns')" :extra="t('ipTags.asnHint')">
          <a-space direction="vertical" fill style="width: 100%; min-width: 0">
            <a-space wrap>
              <a-tag v-for="source in asnSubscriptions" :key="source.id" closable
                @close="removeSubscription(source.id)">
                {{ t('ipTags.source', { host: source.host, count: source.count }) }}
              </a-tag>
            </a-space>
            <a-textarea v-model="asns" :auto-size="{ minRows: 2, maxRows: 4 }" :placeholder="t('ipTags.asnPlaceholder')" />
          </a-space>
        </a-form-item>
      </a-form>
    </a-spin>
  </a-modal>
</template>
