<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { ipTagApi } from '@/api'
import { ApiError } from '@/api/http'
import type { UserIpTagCategory, UserIpTagOption } from '@/api/types'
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
const mode = ref<'existing' | 'new'>('existing')
const categories = ref<UserIpTagCategory[]>([])
const options = ref<UserIpTagOption[]>([])
const filterCategoryId = ref<number | undefined>(undefined)
const selectedTagId = ref<number | undefined>(undefined)
const newTagName = ref('')
const newTagColor = ref('#165dff')
const newCategoryId = ref<number | undefined>(undefined)
const newIcon = ref<string | undefined>(undefined)
const rawNetworks = ref<string[]>([])
const ipv4Prefix = ref(32)
const ipv6Prefix = ref(128)
const hasIpv4 = computed(() => rawNetworks.value.some(n => !isIpv6Network(n)))
const hasIpv6 = computed(() => rawNetworks.value.some(n => isIpv6Network(n)))
const networksText = ref('')

const filteredOptions = computed(() => {
  if (filterCategoryId.value === undefined) return options.value
  if (filterCategoryId.value === 0) return options.value.filter(o => !o.categoryId)
  return options.value.filter(o => o.categoryId === filterCategoryId.value)
})

const previewIcon = computed(() => {
  if (newIcon.value) return newIcon.value
  if (newCategoryId.value) return categories.value.find(c => c.id === newCategoryId.value)?.icon ?? null
  return null
})

const disabled = computed(() => {
  if (busy.value || saving.value) return true
  if (mode.value === 'existing') return !selectedTagId.value
  return !newTagName.value.trim()
})

function updateScope() {
  networksText.value = applyTagPrefixes(rawNetworks.value, ipv4Prefix.value, ipv6Prefix.value).join('\n')
}

async function open(networks: string[]) {
  if (busy.value || saving.value) return
  rawNetworks.value = networks.map(n => n.trim()).filter(Boolean)
  const defaults = detectDefaultPrefixes(rawNetworks.value)
  ipv4Prefix.value = defaults.v4
  ipv6Prefix.value = defaults.v6
  networksText.value = applyTagPrefixes(rawNetworks.value, ipv4Prefix.value, ipv6Prefix.value).join('\n')
  selectedTagId.value = undefined
  filterCategoryId.value = undefined
  newTagName.value = ''
  newTagColor.value = '#165dff'
  newCategoryId.value = undefined
  newIcon.value = undefined
  visible.value = true
  busy.value = true
  try {
    const [cats, opts] = await Promise.all([ipTagApi.categories(), ipTagApi.options()])
    categories.value = cats
    options.value = opts
    mode.value = opts.length > 0 ? 'existing' : 'new'
  } catch {
    visible.value = false
  } finally {
    busy.value = false
  }
}

async function save() {
  if (disabled.value) return false
  saving.value = true
  try {
    const networks = networksText.value.split(/\r?\n/).map(line => line.trim()).filter(Boolean)
    const result = await ipTagApi.submit(
      mode.value === 'existing'
        ? { tagId: selectedTagId.value, networks }
        : {
            newTagName: newTagName.value.trim(),
            newTagColor: newTagColor.value,
            categoryId: newCategoryId.value ?? null,
            icon: newIcon.value?.trim() || null,
            networks,
          },
    )
    if (result.autoApproved > 0) {
      Message.success(t('ipTags.userAutoApproved'))
    } else {
      Message.success(t('ipTags.userSubmitted'))
    }
    emit('saved')
    return true
  } catch (error) {
    const status = error instanceof ApiError ? error.status : 0
    Message.error(t(status === 400 ? 'ipTags.invalid' : 'ipTags.failed'))
    return false
  } finally {
    saving.value = false
  }
}

defineExpose({ open })
</script>

<template>
  <a-modal
    v-model:visible="visible"
    :title="t('ipTags.quick')"
    width="min(520px, 94vw)"
    :on-before-ok="save"
    :ok-button-props="{ disabled }"
    :ok-loading="saving"
    :mask-closable="!saving"
    :closable="!saving"
    :cancel-button-props="{ disabled: saving }"
  >
    <a-spin :loading="busy" style="width: 100%">
      <a-form :model="{ mode, selectedTagId, newTagName, newTagColor, newCategoryId, newIcon }" layout="vertical">
        <a-form-item v-if="options.length">
          <a-radio-group v-model="mode" type="button">
            <a-radio value="existing">{{ t('ipTags.existing') }}</a-radio>
            <a-radio value="new">{{ t('ipTags.requestNewTag') }}</a-radio>
          </a-radio-group>
        </a-form-item>

        <template v-if="mode === 'existing'">
          <a-form-item :label="t('ipTags.category')">
            <a-select v-model="filterCategoryId" allow-clear :placeholder="t('ipTags.allCategories')" @change="selectedTagId = undefined">
              <a-option :value="0" :label="t('ipTags.uncategorized')">{{ t('ipTags.uncategorized') }}</a-option>
              <a-option v-for="cat in categories" :key="cat.id" :value="cat.id" :label="cat.name">
                <a-space size="mini">
                  <IpTagIcon v-if="cat.icon" :name="cat.icon" />
                  <span>{{ cat.name }}</span>
                </a-space>
              </a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('ipTags.choose')" required>
            <a-select v-model="selectedTagId" allow-search :placeholder="t('ipTags.choose')">
              <a-option v-for="item in filteredOptions" :key="item.id" :value="item.id" :label="item.name">
                <a-space size="mini">
                  <a-tag :color="item.color">
                    <template v-if="item.effectiveIcon" #icon><IpTagIcon :name="item.effectiveIcon" /></template>
                    {{ item.name }}
                  </a-tag>
                  <span v-if="item.categoryName" style="color: var(--color-text-3); font-size: 12px">{{ item.categoryName }}</span>
                </a-space>
              </a-option>
            </a-select>
          </a-form-item>
        </template>

        <template v-else>
          <a-form-item :label="t('ipTags.category')">
            <a-select v-model="newCategoryId" allow-clear :placeholder="t('ipTags.uncategorized')">
              <a-option v-for="cat in categories" :key="cat.id" :value="cat.id" :label="cat.name">
                <a-space size="mini">
                  <IpTagIcon v-if="cat.icon" :name="cat.icon" />
                  <span>{{ cat.name }}</span>
                </a-space>
              </a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('ipTags.name')" required>
            <a-input v-model="newTagName" :max-length="64" show-word-limit />
          </a-form-item>
          <a-form-item :label="t('ipTags.icon')" :extra="t('ipTags.iconInheritHint')">
            <a-select v-model="newIcon" allow-clear allow-search allow-create :placeholder="t('ipTags.iconPlaceholder')">
              <template v-if="hasIpTagIcon(newIcon)" #prefix>
                <IpTagIcon :name="newIcon" />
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
              <input v-model="newTagColor" type="color" :aria-label="t('ipTags.color')" />
              <a-tag :color="newTagColor">
                <template v-if="previewIcon" #icon><IpTagIcon :name="previewIcon" /></template>
                {{ newTagName || t('ipTags.name') }}
              </a-tag>
            </a-space>
          </a-form-item>
        </template>

        <a-form-item v-if="hasIpv4 || hasIpv6" :label="t('ipTags.scopeRange')">
          <a-space direction="vertical" size="mini">
            <a-space v-if="hasIpv4" align="center" size="small">
              <span v-if="hasIpv6" style="font-size: 12px; color: var(--color-text-3)">IPv4</span>
              <a-radio-group v-model="ipv4Prefix" type="button" size="small" @change="updateScope">
                <a-radio v-for="p in IPV4_TAG_PREFIXES" :key="p" :value="p">
                  {{ p === 32 ? `${t('ipTags.singleIp')} (/32)` : `/${p}` }}
                </a-radio>
              </a-radio-group>
            </a-space>
            <a-space v-if="hasIpv6" align="center" size="small">
              <span v-if="hasIpv4" style="font-size: 12px; color: var(--color-text-3)">IPv6</span>
              <a-radio-group v-model="ipv6Prefix" type="button" size="small" @change="updateScope">
                <a-radio v-for="p in IPV6_TAG_PREFIXES" :key="p" :value="p">
                  {{ p === 128 ? `${t('ipTags.singleIp')} (/128)` : `/${p}` }}
                </a-radio>
              </a-radio-group>
            </a-space>
          </a-space>
        </a-form-item>

        <a-form-item :label="t('ipTags.networks')" :extra="t('ipTags.userApprovalHint')">
          <a-textarea v-model="networksText" readonly :auto-size="{ minRows: 2, maxRows: 6 }" />
        </a-form-item>
      </a-form>
    </a-spin>
  </a-modal>
</template>
