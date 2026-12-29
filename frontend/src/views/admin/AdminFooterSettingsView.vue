<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { IconSettings, IconSave } from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import { useAdminDraft } from '@/composables/useAdminDraft'
import {
  footerApi,
  type FooterConfig,
  type FooterMetricKey,
  type FooterRightSidebarBlock,
  type FooterRightSidebarBlockType,
} from '@/api/footer'
import {
  FOOTER_BADGE_PRESETS,
  getFooterBadgePreset,
  isExternalBadgeImage,
  resolveBadgeImageUrl,
} from '@/constants/footerBadges'
import {
  FOOTER_ICON_PRESETS,
  getFooterIconPreset,
} from '@/constants/footerIcons'
import { notifyRequestError } from '@/api/http'
const { t, locale } = useI18n()
const loading = ref(true)
const saving = ref(false)
const failed = ref(false)
const performanceMetricKeys: FooterMetricKey[] = [
  'loadAverage',
  'cpu',
  'memory',
  'systemUptime',
  'serverUptime',
  'diskIo',
  'network',
  'httpRps',
  'sqlQps',
  'redisQps',
  'httpApiAverage',
  'httpApiP99',
  'httpPingAverage',
  'httpPingP99',
  'httpOtherAverage',
  'httpOtherP99',
]
const footerForm = reactive<FooterConfig>({
  supportButtons: [],
  rightSidebarBlocks: [],
  disclaimerZh: '',
  disclaimerEn: '',
  disclaimerAudience: 'AUTHENTICATED',
  icp: '',
  icpAudience: 'AUTHENTICATED',
  columns: [],
  columnsAudience: 'AUTHENTICATED',
  timeAudience: 'AUTHENTICATED',
  loginAudience: 'AUTHENTICATED',
  buildInfoAudience: 'MODERATOR',
  performanceMetrics: performanceMetricKeys.map((key) => ({
    key,
    enabled: true,
    audience: 'ADMIN',
  })),
})
const audienceOptions = computed(() => [
  {
    label: t('siteFooterAdmin.authenticated'),
    value: 'AUTHENTICATED',
  },
  {
    label: t('siteFooterAdmin.moderatorOnly'),
    value: 'MODERATOR',
  },
  {
    label: t('siteFooterAdmin.adminOnly'),
    value: 'ADMIN',
  },
])
const draft = useAdminDraft(() => footerForm)

function applyFooterConfig(config: FooterConfig) {
  const normalized = structuredClone(config)
  normalized.supportButtons ??= []
  normalized.buildInfoAudience ??= 'MODERATOR'
  normalized.rightSidebarBlocks = (normalized.rightSidebarBlocks ?? []).map((block) => ({
    type: block.type,
    badgePreset: block.badgePreset || (block.type === 'BADGE' ? 'custom' : ''),
    iconUrl: block.iconUrl ?? '',
    labelZh: block.labelZh ?? '',
    labelEn: block.labelEn ?? '',
    href: block.href ?? '',
    items: (block.items ?? []).map((item) => ({
      icon: item.icon || 'custom',
      iconUrl: item.iconUrl ?? '',
      labelZh: item.labelZh ?? '',
      labelEn: item.labelEn ?? '',
      href: item.href ?? '',
    })),
  }))
  const configuredMetrics = new Map(
    normalized.performanceMetrics.map((metric) => [metric.key, metric]),
  )
  normalized.performanceMetrics = performanceMetricKeys.map(
    (key) =>
      configuredMetrics.get(key) ?? {
        key,
        enabled: true,
        audience: 'ADMIN',
      },
  )
  Object.assign(footerForm, normalized)
  draft.accept()
}

function isValidImageUrl(value: string) {
  return /^(\/(?!\/)[^\\\s]*|https?:\/\/[^\s\\]+)$/i.test(value.trim())
}

function isValidLinkUrl(value: string) {
  const trimmed = value.trim()
  if (!trimmed) return false
  if (trimmed.toLowerCase().startsWith('mailto:')) {
    const addr = trimmed.slice('mailto:'.length)
    return Boolean(addr && addr.includes('@') && !/[\s\x7f]/.test(addr))
  }
  return isValidImageUrl(trimmed)
}

function localizedText(zh?: string, en?: string) {
  return locale.value.startsWith('zh') ? zh || en || '' : en || zh || ''
}

function badgePresetHrefPlaceholder(preset?: string) {
  return getFooterBadgePreset(preset)?.defaultHrefPlaceholder ?? 'https://example.com'
}

function onBadgePresetChange(block: FooterRightSidebarBlock, presetValue: string) {
  const prevPreset = getFooterBadgePreset(block.badgePreset)
  block.badgePreset = presetValue
  const nextPreset = getFooterBadgePreset(presetValue)
  if (nextPreset) {
    if (!block.labelZh.trim() || (prevPreset && block.labelZh === prevPreset.defaultLabelZh)) {
      block.labelZh = nextPreset.defaultLabelZh
    }
    if (!block.labelEn.trim() || (prevPreset && block.labelEn === prevPreset.defaultLabelEn)) {
      block.labelEn = nextPreset.defaultLabelEn
    }
    block.iconUrl = ''
  }
}

function onIconPresetChange(
  item: FooterRightSidebarBlock['items'][number],
  iconValue: string,
) {
  const prevPreset = getFooterIconPreset(item.icon)
  item.icon = iconValue
  const nextPreset = getFooterIconPreset(iconValue)
  if (nextPreset) {
    if (!item.labelZh.trim() || (prevPreset && item.labelZh === prevPreset.labelZh)) {
      item.labelZh = nextPreset.labelZh
    }
    if (!item.labelEn.trim() || (prevPreset && item.labelEn === prevPreset.labelEn)) {
      item.labelEn = nextPreset.labelEn
    }
    item.iconUrl = ''
  }
}

function blockTypeLabel(type: FooterRightSidebarBlockType) {
  if (type === 'BADGE') return t('siteFooterAdmin.blockTypeBadge')
  if (type === 'ICON_ROW') return t('siteFooterAdmin.blockTypeIconRow')
  return t('siteFooterAdmin.blockTypeText')
}

function addRightSidebarBlock(type: FooterRightSidebarBlockType) {
  if (footerForm.rightSidebarBlocks.length >= 20) return
  if (type === 'BADGE') {
    const preset = FOOTER_BADGE_PRESETS[0]!
    footerForm.rightSidebarBlocks.push({
      type: 'BADGE',
      badgePreset: preset.id,
      iconUrl: '',
      labelZh: preset.defaultLabelZh,
      labelEn: preset.defaultLabelEn,
      href: '',
      items: [],
    })
  } else if (type === 'ICON_ROW') {
    footerForm.rightSidebarBlocks.push({
      type: 'ICON_ROW',
      badgePreset: '',
      iconUrl: '',
      labelZh: '',
      labelEn: '',
      href: '',
      items: [
        {
          icon: 'github',
          iconUrl: '',
          labelZh: 'GitHub',
          labelEn: 'GitHub',
          href: '',
        },
      ],
    })
  } else {
    footerForm.rightSidebarBlocks.push({
      type: 'TEXT',
      badgePreset: '',
      iconUrl: '',
      labelZh: '',
      labelEn: '',
      href: '',
      items: [],
    })
  }
}

function moveRightSidebarBlock(index: number, direction: number) {
  const target = index + direction
  if (target < 0 || target >= footerForm.rightSidebarBlocks.length) return
  const [block] = footerForm.rightSidebarBlocks.splice(index, 1)
  if (block) footerForm.rightSidebarBlocks.splice(target, 0, block)
}

function addIconItem(blockIndex: number) {
  const block = footerForm.rightSidebarBlocks[blockIndex]
  if (!block || block.items.length >= 16) return
  block.items.push({
    icon: 'globe',
    iconUrl: '',
    labelZh: '',
    labelEn: '',
    href: '',
  })
}

function moveIconItem(blockIndex: number, itemIndex: number, direction: number) {
  const block = footerForm.rightSidebarBlocks[blockIndex]
  if (!block) return
  const target = itemIndex + direction
  if (target < 0 || target >= block.items.length) return
  const [item] = block.items.splice(itemIndex, 1)
  if (item) block.items.splice(target, 0, item)
}

function validateFooter() {
  for (const block of footerForm.rightSidebarBlocks) {
    if (block.type === 'BADGE') {
      const customImage = !block.badgePreset || block.badgePreset === 'custom'
      if (
        (!block.labelZh.trim() && !block.labelEn.trim()) ||
        !isValidLinkUrl(block.href) ||
        (customImage && !isValidImageUrl(block.iconUrl))
      ) {
        Message.warning(t('siteFooterAdmin.invalidRightSidebarBadge'))
        return false
      }
    } else if (block.type === 'ICON_ROW') {
      if (!block.items.length) {
        Message.warning(t('siteFooterAdmin.invalidRightSidebarIconRow'))
        return false
      }
      for (const item of block.items) {
        const customIcon = !item.icon || item.icon === 'custom'
        if (
          (!item.labelZh.trim() && !item.labelEn.trim()) ||
          !isValidLinkUrl(item.href) ||
          (customIcon && !isValidImageUrl(item.iconUrl))
        ) {
          Message.warning(t('siteFooterAdmin.invalidRightSidebarIconRow'))
          return false
        }
      }
    } else if (block.type === 'TEXT') {
      if (
        (!block.labelZh.trim() && !block.labelEn.trim()) ||
        (block.href.trim() && !isValidLinkUrl(block.href))
      ) {
        Message.warning(t('siteFooterAdmin.invalidRightSidebarText'))
        return false
      }
    }
  }
  for (const column of footerForm.columns) {
    if (!column.titleZh.trim() && !column.titleEn.trim()) {
      Message.warning(t('siteFooterAdmin.invalidColumn'))
      return false
    }
    for (const link of column.links) {
      if (
        (!link.labelZh.trim() && !link.labelEn.trim()) ||
        !link.href.trim() ||
        (!link.href.startsWith('/') &&
          !/^https?:\/\/[^\s]+$/i.test(link.href.trim()))
      ) {
        Message.warning(t('siteFooterAdmin.invalidLink'))
        return false
      }
    }
  }
  return true
}

function addFooterColumn() {
  if (footerForm.columns.length >= 12) return
  footerForm.columns.push({
    titleZh: '',
    titleEn: '',
    links: [],
  })
}

function removeFooterColumn(index: number) {
  footerForm.columns.splice(index, 1)
}

function addFooterLink(columnIndex: number) {
  const column = footerForm.columns[columnIndex]
  if (!column || column.links.length >= 30) return
  column.links.push({
    labelZh: '',
    labelEn: '',
    href: '',
  })
}

function removeFooterLink(columnIndex: number, linkIndex: number) {
  footerForm.columns[columnIndex]?.links.splice(linkIndex, 1)
}

function footerMetricLabel(key: FooterMetricKey) {
  const httpMetric = key.match(
    /^http(Api|Ping|Other)(Average|P99)$/,
  )
  if (httpMetric) {
    const categoryKey =
      httpMetric[1] === 'Api'
        ? 'api'
        : httpMetric[1] === 'Ping'
          ? 'btnPing'
          : 'other'
    const valueKey = httpMetric[2] === 'Average' ? 'average' : 'p99'
    return `${t(`siteFooter.performance.${categoryKey}`)} ${t(
      `siteFooter.performance.${valueKey}`,
    )}`
  }
  return t(`siteFooter.performance.${key}`)
}


async function load() {
  if (!(await draft.confirmDiscard())) return
  loading.value = true
  failed.value = false
  try { applyFooterConfig(await footerApi.config()) }
  catch (error) { failed.value = true; notifyRequestError(error, t('common.loadFailed')) }
  finally { loading.value = false }
}
async function save() {
  if (failed.value || loading.value || !validateFooter()) return
  saving.value = true
  try {
    const payload: FooterConfig = {
      ...structuredClone(footerForm),
      supportButtons: [],
    }
    applyFooterConfig(await footerApi.updateConfig(payload))
  }
  catch (error) { notifyRequestError(error, t('common.requestFailed')) }
  finally { saving.value = false }
}
onMounted(load)
</script>
<template>
  <div class="page-stack">
    <PageHeader :title="t('admin.organization.pages.footer')">
      <template #actions><a-button type="primary" :loading="saving" :disabled="loading || failed" @click="save"><template #icon><IconSave /></template>{{ t('admin.common.save') }}</a-button></template>
    </PageHeader>
    <a-alert v-if="failed" type="error">{{ t('admin.organization.loadFailed') }}<template #action><a-button @click="load">{{ t('common.retry') }}</a-button></template></a-alert>
    <a-spin :loading="loading" class="settings-spin">
      <a-card class="surface-card footer-settings-card">
        <template #title>
          <span class="card-title">
            <IconSettings />
            {{ t('siteFooterAdmin.title') }}
          </span>
        </template>
        <template #extra>
          <span class="footer-settings-description">
            {{ t('siteFooterAdmin.description') }}
          </span>
        </template>

        <a-form :model="footerForm" layout="vertical">
          <section class="footer-settings-section">
            <div class="footer-section-heading">
              <div>
                <strong>{{ t('siteFooterAdmin.rightSidebarTitle') }}</strong>
                <p>{{ t('siteFooterAdmin.rightSidebarDescription') }}</p>
              </div>
              <a-space wrap class="footer-section-actions">
                <a-button
                  :disabled="footerForm.rightSidebarBlocks.length >= 20"
                  @click="addRightSidebarBlock('BADGE')"
                >
                  {{ t('siteFooterAdmin.addBadgeBlock') }}
                </a-button>
                <a-button
                  :disabled="footerForm.rightSidebarBlocks.length >= 20"
                  @click="addRightSidebarBlock('ICON_ROW')"
                >
                  {{ t('siteFooterAdmin.addIconRowBlock') }}
                </a-button>
                <a-button
                  :disabled="footerForm.rightSidebarBlocks.length >= 20"
                  @click="addRightSidebarBlock('TEXT')"
                >
                  {{ t('siteFooterAdmin.addTextBlock') }}
                </a-button>
              </a-space>
            </div>

            <div
              v-if="footerForm.rightSidebarBlocks.length"
              class="footer-right-sidebar-preview"
            >
              <span class="footer-right-sidebar-preview-label">
                {{ t('siteFooterAdmin.rightSidebarPreview') }}
              </span>
              <template v-for="(block, index) in footerForm.rightSidebarBlocks" :key="`preview-${index}`">
                <div
                  v-if="block.type === 'BADGE' && resolveBadgeImageUrl(block.badgePreset, block.iconUrl)"
                  class="footer-right-sidebar-preview-badge"
                >
                  <img
                    :src="resolveBadgeImageUrl(block.badgePreset, block.iconUrl)"
                    :alt="localizedText(block.labelZh, block.labelEn)"
                    :referrerpolicy="isExternalBadgeImage(block.badgePreset, block.iconUrl) ? 'no-referrer' : undefined"
                  />
                </div>
                <div
                  v-else-if="block.type === 'ICON_ROW' && block.items.length"
                  class="footer-right-sidebar-preview-icons"
                >
                  <span
                    v-for="(item, itemIndex) in block.items"
                    :key="itemIndex"
                    class="footer-right-sidebar-preview-icon"
                    :title="localizedText(item.labelZh, item.labelEn)"
                  >
                    <svg
                      v-if="getFooterIconPreset(item.icon)"
                      :viewBox="getFooterIconPreset(item.icon)!.viewBox"
                      width="16"
                      height="16"
                      fill="currentColor"
                      aria-hidden="true"
                    >
                      <path :d="getFooterIconPreset(item.icon)!.path" />
                    </svg>
                    <img
                      v-else-if="item.iconUrl"
                      :src="item.iconUrl"
                      alt=""
                      :referrerpolicy="/^https?:\/\//i.test(item.iconUrl) ? 'no-referrer' : undefined"
                    />
                  </span>
                </div>
                <p
                  v-else-if="block.type === 'TEXT' && localizedText(block.labelZh, block.labelEn)"
                  class="footer-right-sidebar-preview-text"
                  :class="{ 'is-link': Boolean(block.href.trim()) }"
                >
                  {{ localizedText(block.labelZh, block.labelEn) }}
                </p>
              </template>
            </div>

            <p v-if="!footerForm.rightSidebarBlocks.length" class="empty-columns">
              {{ t('siteFooterAdmin.noRightSidebarBlocks') }}
            </p>
            <div class="footer-column-editor-list">
              <div
                v-for="(block, blockIndex) in footerForm.rightSidebarBlocks"
                :key="blockIndex"
                class="footer-column-editor"
              >
                <div class="footer-column-editor-heading">
                  <a-space>
                    <a-tag
                      :color="
                        block.type === 'BADGE'
                          ? 'arcoblue'
                          : block.type === 'ICON_ROW'
                            ? 'green'
                            : 'gray'
                      "
                    >
                      {{ blockTypeLabel(block.type) }}
                    </a-tag>
                    <strong>#{{ blockIndex + 1 }}</strong>
                  </a-space>
                  <a-space wrap>
                    <a-button
                      size="small"
                      :disabled="blockIndex === 0"
                      @click="moveRightSidebarBlock(blockIndex, -1)"
                    >
                      {{ t('siteFooterAdmin.moveUp') }}
                    </a-button>
                    <a-button
                      size="small"
                      :disabled="blockIndex === footerForm.rightSidebarBlocks.length - 1"
                      @click="moveRightSidebarBlock(blockIndex, 1)"
                    >
                      {{ t('siteFooterAdmin.moveDown') }}
                    </a-button>
                    <a-button
                      size="small"
                      status="danger"
                      @click="footerForm.rightSidebarBlocks.splice(blockIndex, 1)"
                    >
                      {{ t('siteFooterAdmin.removeLink') }}
                    </a-button>
                  </a-space>
                </div>

                <template v-if="block.type === 'BADGE'">
                  <div class="settings-grid">
                    <a-form-item :label="t('siteFooterAdmin.badgePreset')">
                      <a-select
                        :model-value="block.badgePreset || 'custom'"
                        @change="(val) => onBadgePresetChange(block, String(val))"
                      >
                        <a-option
                          v-for="preset in FOOTER_BADGE_PRESETS"
                          :key="preset.id"
                          :value="preset.id"
                          :label="localizedText(preset.nameZh, preset.nameEn)"
                        >
                          <div class="badge-option">
                            <img
                              :src="preset.imageUrl"
                              :alt="localizedText(preset.nameZh, preset.nameEn)"
                              class="badge-option-thumb"
                            />
                            <span>{{ localizedText(preset.nameZh, preset.nameEn) }}</span>
                          </div>
                        </a-option>
                        <a-option
                          value="custom"
                          :label="t('siteFooterAdmin.badgeCustomOption')"
                        >
                          {{ t('siteFooterAdmin.badgeCustomOption') }}
                        </a-option>
                      </a-select>
                    </a-form-item>
                    <a-form-item :label="t('siteFooterAdmin.badgeHref')">
                      <a-input
                        v-model="block.href"
                        :placeholder="badgePresetHrefPlaceholder(block.badgePreset)"
                        :max-length="2048"
                      />
                    </a-form-item>
                    <a-form-item
                      v-if="!block.badgePreset || block.badgePreset === 'custom'"
                      :label="t('siteFooterAdmin.badgeIconUrl')"
                    >
                      <a-input
                        v-model="block.iconUrl"
                        :placeholder="t('siteFooterAdmin.linkUrlPlaceholder')"
                        :max-length="2048"
                      />
                    </a-form-item>
                    <a-form-item :label="t('siteFooterAdmin.badgeLabelZh')">
                      <a-input v-model="block.labelZh" :max-length="100" />
                    </a-form-item>
                    <a-form-item :label="t('siteFooterAdmin.badgeLabelEn')">
                      <a-input v-model="block.labelEn" :max-length="100" />
                    </a-form-item>
                  </div>
                </template>

                <template v-else-if="block.type === 'ICON_ROW'">
                  <div class="footer-link-list">
                    <div
                      v-for="(item, itemIndex) in block.items"
                      :key="itemIndex"
                      class="footer-icon-item-editor"
                    >
                      <div class="footer-icon-item-grid">
                        <a-select
                          :model-value="item.icon || 'custom'"
                          @change="(val) => onIconPresetChange(item, String(val))"
                        >
                          <a-option
                            v-for="preset in FOOTER_ICON_PRESETS"
                            :key="preset.key"
                            :value="preset.key"
                            :label="localizedText(preset.labelZh, preset.labelEn)"
                          >
                            <span class="icon-option">
                              <svg
                                :viewBox="preset.viewBox"
                                width="14"
                                height="14"
                                fill="currentColor"
                                aria-hidden="true"
                              >
                                <path :d="preset.path" />
                              </svg>
                              <span>{{ localizedText(preset.labelZh, preset.labelEn) }}</span>
                            </span>
                          </a-option>
                          <a-option
                            value="custom"
                            :label="t('siteFooterAdmin.iconCustomOption')"
                          >
                            {{ t('siteFooterAdmin.iconCustomOption') }}
                          </a-option>
                        </a-select>
                        <a-input
                          v-model="item.labelZh"
                          :placeholder="t('siteFooterAdmin.iconLabelZh')"
                          :max-length="100"
                        />
                        <a-input
                          v-model="item.labelEn"
                          :placeholder="t('siteFooterAdmin.iconLabelEn')"
                          :max-length="100"
                        />
                        <a-input
                          v-model="item.href"
                          :placeholder="t('siteFooterAdmin.iconHref')"
                          :max-length="2048"
                        />
                      </div>
                      <div
                        v-if="!item.icon || item.icon === 'custom'"
                        class="footer-icon-item-custom"
                      >
                        <a-input
                          v-model="item.iconUrl"
                          :placeholder="t('siteFooterAdmin.iconUrl')"
                          :max-length="2048"
                        />
                      </div>
                      <a-space wrap>
                        <a-button
                          size="mini"
                          :disabled="itemIndex === 0"
                          @click="moveIconItem(blockIndex, itemIndex, -1)"
                        >
                          {{ t('siteFooterAdmin.moveEarlier') }}
                        </a-button>
                        <a-button
                          size="mini"
                          :disabled="itemIndex === block.items.length - 1"
                          @click="moveIconItem(blockIndex, itemIndex, 1)"
                        >
                          {{ t('siteFooterAdmin.moveLater') }}
                        </a-button>
                        <a-button
                          size="mini"
                          status="danger"
                          :disabled="block.items.length <= 1"
                          @click="block.items.splice(itemIndex, 1)"
                        >
                          {{ t('siteFooterAdmin.removeLink') }}
                        </a-button>
                      </a-space>
                    </div>
                    <a-button
                      type="dashed"
                      long
                      :disabled="block.items.length >= 16"
                      @click="addIconItem(blockIndex)"
                    >
                      {{ t('siteFooterAdmin.addIconItem') }}
                    </a-button>
                  </div>
                </template>

                <template v-else>
                  <div class="settings-grid">
                    <a-form-item :label="t('siteFooterAdmin.textContentZh')">
                      <a-textarea
                        v-model="block.labelZh"
                        :auto-size="{ minRows: 1, maxRows: 4 }"
                        :max-length="500"
                      />
                    </a-form-item>
                    <a-form-item :label="t('siteFooterAdmin.textContentEn')">
                      <a-textarea
                        v-model="block.labelEn"
                        :auto-size="{ minRows: 1, maxRows: 4 }"
                        :max-length="500"
                      />
                    </a-form-item>
                  </div>
                  <a-form-item :label="t('siteFooterAdmin.textHref')">
                    <a-input
                      v-model="block.href"
                      :placeholder="t('siteFooterAdmin.linkUrlPlaceholder')"
                      :max-length="2048"
                    />
                  </a-form-item>
                </template>
              </div>
            </div>
          </section>
          <a-divider />
          <section class="footer-settings-section">
            <div class="footer-section-heading">
              <div>
                <strong>{{ t('siteFooterAdmin.disclaimerTitle') }}</strong>
                <p>{{ t('siteFooterAdmin.disclaimerDescription') }}</p>
              </div>
              <a-select
                v-model="footerForm.disclaimerAudience"
                :options="audienceOptions"
                class="audience-select"
              />
            </div>
            <div class="settings-grid">
              <a-form-item :label="t('siteFooterAdmin.disclaimerZh')">
                <a-textarea
                  v-model="footerForm.disclaimerZh"
                  :auto-size="{ minRows: 5, maxRows: 12 }"
                  :max-length="20000"
                />
              </a-form-item>
              <a-form-item :label="t('siteFooterAdmin.disclaimerEn')">
                <a-textarea
                  v-model="footerForm.disclaimerEn"
                  :auto-size="{ minRows: 5, maxRows: 12 }"
                  :max-length="20000"
                />
              </a-form-item>
            </div>
            <div class="settings-grid">
              <a-form-item :label="t('siteFooterAdmin.icp')">
                <a-input v-model="footerForm.icp" :max-length="128" />
                <template #extra>{{ t('siteFooterAdmin.icpHint') }}</template>
              </a-form-item>
              <a-form-item :label="t('siteFooterAdmin.icpAudience')">
                <a-select
                  v-model="footerForm.icpAudience"
                  :options="audienceOptions"
                />
              </a-form-item>
            </div>
          </section>

          <a-divider />

          <section class="footer-settings-section">
            <div class="footer-section-heading">
              <div>
                <strong>{{ t('siteFooterAdmin.columnsTitle') }}</strong>
                <p>{{ t('siteFooterAdmin.columnsDescription') }}</p>
              </div>
              <div class="footer-section-actions">
                <a-select
                  v-model="footerForm.columnsAudience"
                  :options="audienceOptions"
                  class="audience-select"
                />
                <a-button type="outline" @click="addFooterColumn">
                  {{ t('siteFooterAdmin.addColumn') }}
                </a-button>
              </div>
            </div>

            <p v-if="footerForm.columns.length === 0" class="empty-columns">
              {{ t('siteFooterAdmin.noColumns') }}
            </p>
            <div class="footer-column-editor-list">
              <div
                v-for="(column, columnIndex) in footerForm.columns"
                :key="columnIndex"
                class="footer-column-editor"
              >
                <div class="footer-column-editor-heading">
                  <strong>
                    {{
                      t('siteFooterAdmin.column', {
                        index: columnIndex + 1,
                      })
                    }}
                  </strong>
                  <a-button
                    type="text"
                    size="small"
                    @click="removeFooterColumn(columnIndex)"
                  >
                    {{ t('siteFooterAdmin.removeColumn') }}
                  </a-button>
                </div>
                <div class="settings-grid">
                  <a-form-item :label="t('siteFooterAdmin.columnTitleZh')">
                    <a-input v-model="column.titleZh" :max-length="100" />
                  </a-form-item>
                  <a-form-item :label="t('siteFooterAdmin.columnTitleEn')">
                    <a-input v-model="column.titleEn" :max-length="100" />
                  </a-form-item>
                </div>

                <div class="footer-link-list">
                  <div class="field-label">{{ t('siteFooterAdmin.links') }}</div>
                  <div
                    v-for="(link, linkIndex) in column.links"
                    :key="linkIndex"
                    class="footer-link-editor"
                  >
                    <a-input
                      v-model="link.labelZh"
                      :placeholder="t('siteFooterAdmin.linkLabelZh')"
                      :max-length="100"
                    />
                    <a-input
                      v-model="link.labelEn"
                      :placeholder="t('siteFooterAdmin.linkLabelEn')"
                      :max-length="100"
                    />
                    <a-input
                      v-model="link.href"
                      :placeholder="t('siteFooterAdmin.linkUrlPlaceholder')"
                      :max-length="2048"
                    />
                    <a-button type="text" @click="removeFooterLink(columnIndex, linkIndex)">
                      {{ t('siteFooterAdmin.removeLink') }}
                    </a-button>
                  </div>
                  <a-button
                    type="dashed"
                    long
                    @click="addFooterLink(columnIndex)"
                  >
                    {{ t('siteFooterAdmin.addLink') }}
                  </a-button>
                </div>
              </div>
            </div>
          </section>

          <a-divider />

          <section class="footer-settings-section">
            <div class="settings-grid">
              <a-form-item :label="t('siteFooterAdmin.timeAudience')">
                <a-select
                  v-model="footerForm.timeAudience"
                  :options="audienceOptions"
                />
                <template #extra>
                  {{ t('siteFooterAdmin.timeDescription') }}
                </template>
              </a-form-item>
              <a-form-item :label="t('siteFooterAdmin.loginAudience')">
                <a-select
                  v-model="footerForm.loginAudience"
                  :options="audienceOptions"
                />
                <template #extra>
                  {{ t('siteFooterAdmin.loginDescription') }}
                </template>
              </a-form-item>
              <a-form-item :label="t('siteFooterAdmin.buildInfoAudience')">
                <a-select
                  v-model="footerForm.buildInfoAudience"
                  :options="audienceOptions"
                />
                <template #extra>
                  {{ t('siteFooterAdmin.buildInfoDescription') }}
                </template>
              </a-form-item>
            </div>
          </section>

          <a-divider />

          <section class="footer-settings-section">
            <div class="footer-section-heading">
              <div>
                <strong>{{ t('siteFooterAdmin.performanceTitle') }}</strong>
                <p>{{ t('siteFooterAdmin.performanceDescription') }}</p>
              </div>
            </div>
            <div class="metric-visibility-grid">
              <template
                v-for="(metric, metricIndex) in footerForm.performanceMetrics"
                :key="metric.key"
              >
                <div v-if="metricIndex === 10" class="metric-group-heading">
                  <strong>{{ t('siteFooterAdmin.httpResponses') }}</strong>
                  <span>{{ t('siteFooterAdmin.httpResponsesHint') }}</span>
                </div>
                <div class="metric-visibility-row">
                  <span>{{ footerMetricLabel(metric.key) }}</span>
                  <a-switch v-model="metric.enabled" size="small" />
                  <a-select
                    v-model="metric.audience"
                    :options="audienceOptions"
                    size="small"
                    :disabled="!metric.enabled"
                  />
                </div>
              </template>
            </div>
          </section>
        </a-form>
      </a-card>

    </a-spin>
  </div>
</template>
<style scoped src="./adminSettings.css"></style>
