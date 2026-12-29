<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message, Modal } from '@arco-design/web-vue'
import {
  IconCode,
  IconCopy,
  IconDelete,
  IconEdit,
  IconPlus,
  IconRefresh,
} from '@arco-design/web-vue/es/icon'
import { signatureApi } from '@/api'
import type {
  SignatureCardView,
  SignatureCatalogResponse,
  SignatureEmbedCodesView,
  SignatureTemplateSummary,
} from '@/api/types'
import SignatureCanvasEditor from '@/components/signature/SignatureCanvasEditor.vue'

const { t } = useI18n()

const loading = ref(false)
const saving = ref(false)
const catalog = ref<SignatureCatalogResponse | null>(null)
const cards = ref<SignatureCardView[]>([])
const totalViews = ref('0')
const totalClicks = ref('0')
const maxCards = ref(10)

const editorOpen = ref(false)
const editingCardId = ref<string | null>(null)
const formTitle = ref('')
const formTemplateId = ref('')
const formEnabled = ref(true)
const formBindings = ref<Record<string, string>>({})
const previewDataUri = ref<string | null>(null)
const previewLoading = ref(false)

const embedOpen = ref(false)
const embedLoading = ref(false)
const embedCodes = ref<SignatureEmbedCodesView | null>(null)

const selectedTemplate = computed<SignatureTemplateSummary | null>(() => {
  if (!catalog.value) return null
  return catalog.value.templates.find((tpl) => tpl.id === formTemplateId.value) ?? null
})

async function loadAll() {
  loading.value = true
  try {
    const [cat, list] = await Promise.all([signatureApi.catalog(), signatureApi.list()])
    catalog.value = cat
    cards.value = list.cards
    totalViews.value = list.totalViews
    totalClicks.value = list.totalClicks
    maxCards.value = list.maxCardsPerUser
  } finally {
    loading.value = false
  }
}

function defaultBindingsFor(tpl: SignatureTemplateSummary): Record<string, string> {
  const result: Record<string, string> = {}
  for (const slot of tpl.slots) {
    if (slot.defaultVariable) result[slot.slotKey] = slot.defaultVariable
  }
  return result
}

function openCreate() {
  const first = catalog.value?.templates[0]
  if (!first) {
    Message.warning(t('signatures.noTemplates'))
    return
  }
  editingCardId.value = null
  formTitle.value = ''
  formTemplateId.value = first.id
  formEnabled.value = true
  formBindings.value = defaultBindingsFor(first)
  previewDataUri.value = null
  editorOpen.value = true
}

function openEdit(card: SignatureCardView) {
  editingCardId.value = card.id
  formTitle.value = card.title
  formTemplateId.value = card.templateId
  formEnabled.value = card.enabled
  formBindings.value = { ...card.slotBindings }
  previewDataUri.value = null
  editorOpen.value = true
}

function onTemplateChange(nextId: string | number | boolean | Record<string, unknown> | (string | number | boolean | Record<string, unknown>)[]) {
  const id = String(nextId)
  formTemplateId.value = id
  const tpl = catalog.value?.templates.find((item) => item.id === id)
  if (tpl) {
    formBindings.value = defaultBindingsFor(tpl)
    previewDataUri.value = null
  }
}

async function refreshPreview() {
  if (!formTemplateId.value) return
  previewLoading.value = true
  try {
    const res = await signatureApi.preview({
      cardId: editingCardId.value ?? undefined,
      templateId: formTemplateId.value,
      slotBindings: formBindings.value,
    })
    previewDataUri.value = res.dataUri
  } catch {
    Message.error(t('signatures.editor.previewFailed'))
  } finally {
    previewLoading.value = false
  }
}

async function saveCard() {
  if (!formTitle.value.trim()) {
    Message.warning(t('signatures.titleRequired'))
    return
  }
  saving.value = true
  try {
    const payload = {
      templateId: formTemplateId.value,
      title: formTitle.value.trim(),
      slotBindings: formBindings.value,
      enabled: formEnabled.value,
    }
    if (editingCardId.value) {
      await signatureApi.update(editingCardId.value, payload)
    } else {
      await signatureApi.create(payload)
    }
    Message.success(t('signatures.saved'))
    editorOpen.value = false
    await loadAll()
  } finally {
    saving.value = false
  }
}

async function toggleCardEnabled(card: SignatureCardView, enabled: boolean) {
  await signatureApi.update(card.id, {
    templateId: card.templateId,
    title: card.title,
    slotBindings: card.slotBindings,
    enabled,
  })
  await loadAll()
}

function confirmResetToken(card: SignatureCardView) {
  Modal.confirm({
    title: t('signatures.resetTokenTitle'),
    content: t('signatures.resetTokenContent'),
    onOk: async () => {
      await signatureApi.resetToken(card.id)
      Message.success(t('signatures.tokenReset'))
      await loadAll()
    },
  })
}

function confirmDelete(card: SignatureCardView) {
  Modal.confirm({
    title: t('signatures.deleteTitle'),
    content: t('signatures.deleteContent', { title: card.title }),
    okButtonProps: { status: 'danger' },
    onOk: async () => {
      await signatureApi.remove(card.id)
      Message.success(t('signatures.deleted'))
      await loadAll()
    },
  })
}

async function openEmbed(card: SignatureCardView) {
  embedOpen.value = true
  embedLoading.value = true
  embedCodes.value = null
  try {
    embedCodes.value = await signatureApi.embed(card.id)
  } finally {
    embedLoading.value = false
  }
}

async function copyText(text: string) {
  try {
    await navigator.clipboard.writeText(text)
    Message.success(t('signatures.copied'))
  } catch {
    Message.error(t('common.requestFailed'))
  }
}

onMounted(loadAll)
</script>

<template>
  <div class="page-stack">
    <a-alert v-if="catalog && catalog.globalMode !== 'NORMAL'" type="warning">
      {{ t(`signatures.globalModeNotice.${catalog.globalMode}`) }}
    </a-alert>

    <section class="surface-card sig-summary">
      <div>
        <h2 class="section-title">{{ t('signatures.title') }}</h2>
        <p class="section-desc">{{ t('signatures.description') }}</p>
      </div>
      <div class="summary-stats">
        <a-statistic :title="t('signatures.totalViews')" :value="Number(totalViews)" />
        <a-statistic :title="t('signatures.totalClicks')" :value="Number(totalClicks)" />
        <a-statistic
          :title="t('signatures.cardQuota')"
          :value="cards.length"
        >
          <template #suffix>/ {{ maxCards }}</template>
        </a-statistic>
        <a-button
          type="primary"
          :disabled="cards.length >= maxCards"
          @click="openCreate"
        >
          <template #icon><IconPlus /></template>
          {{ t('signatures.create') }}
        </a-button>
      </div>
    </section>

    <a-spin :loading="loading">
      <div v-if="!loading && cards.length === 0" class="surface-card empty-box">
        <a-empty :description="t('signatures.empty')">
          <a-button type="primary" @click="openCreate">
            <template #icon><IconPlus /></template>
            {{ t('signatures.create') }}
          </a-button>
        </a-empty>
      </div>

      <div v-else class="cards-grid">
        <article v-for="card in cards" :key="card.id" class="surface-card sig-card">
          <div class="sig-card-head">
            <div>
              <div class="sig-card-title">{{ card.title }}</div>
              <div class="sig-card-meta">
                <a-tag size="small">{{ card.templateName || card.templateCode }}</a-tag>
                <a-tag v-if="card.usesVisitorVariables" size="small" color="cyan">
                  {{ t('signatures.visitorDynamic') }}
                </a-tag>
                <a-tag v-if="card.privacyWarnings.length > 0" size="small" color="orange">
                  {{ t('signatures.privacyWarningCount', { count: card.privacyWarnings.length }) }}
                </a-tag>
              </div>
            </div>
            <a-switch
              :model-value="card.enabled"
              @change="(v) => toggleCardEnabled(card, Boolean(v))"
            />
          </div>

          <div class="sig-card-stats">
            <span>{{ t('signatures.viewsLabel') }}: <strong>{{ card.viewCount }}</strong></span>
            <span>{{ t('signatures.clicksLabel') }}: <strong>{{ card.clickCount }}</strong></span>
          </div>

          <div class="sig-card-actions">
            <a-button size="small" type="primary" @click="openEdit(card)">
              <template #icon><IconEdit /></template>
              {{ t('common.edit') }}
            </a-button>
            <a-button size="small" @click="openEmbed(card)">
              <template #icon><IconCode /></template>
              {{ t('signatures.embed') }}
            </a-button>
            <a-button size="small" @click="confirmResetToken(card)">
              <template #icon><IconRefresh /></template>
              {{ t('signatures.resetToken') }}
            </a-button>
            <a-button size="small" status="danger" @click="confirmDelete(card)">
              <template #icon><IconDelete /></template>
              {{ t('common.delete') }}
            </a-button>
          </div>
        </article>
      </div>
    </a-spin>

    <a-modal
      v-model:visible="editorOpen"
      :title="editingCardId ? t('signatures.editTitle') : t('signatures.createTitle')"
      width="min(1040px, 96vw)"
      :ok-loading="saving"
      :mask-closable="false"
      @ok="saveCard"
    >
      <a-form layout="vertical" :model="{ title: formTitle, templateId: formTemplateId, enabled: formEnabled }">
        <div class="editor-header-fields">
          <a-form-item :label="t('signatures.cardTitle')">
            <a-input v-model="formTitle" :max-length="128" :placeholder="t('signatures.cardTitlePlaceholder')" />
          </a-form-item>
          <a-form-item :label="t('signatures.template')">
            <a-select :model-value="formTemplateId" @change="onTemplateChange">
              <a-option
                v-for="tpl in catalog?.templates ?? []"
                :key="tpl.id"
                :value="tpl.id"
              >
                {{ tpl.name }} ({{ tpl.width }}×{{ tpl.height }})
              </a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('signatures.enabled')">
            <a-switch v-model="formEnabled" />
          </a-form-item>
        </div>
      </a-form>

      <SignatureCanvasEditor
        v-if="selectedTemplate && catalog"
        v-model="formBindings"
        :template="selectedTemplate"
        :variables="catalog.variables"
        :privacy="catalog.privacy"
        :preview-data-uri="previewDataUri"
        :preview-loading="previewLoading"
        @refresh-preview="refreshPreview"
      />
    </a-modal>

    <a-modal
      v-model:visible="embedOpen"
      :title="t('signatures.embedTitle')"
      width="min(680px, 94vw)"
      :footer="false"
    >
      <a-spin :loading="embedLoading" class="embed-spin">
        <a-tabs v-if="embedCodes" default-active-key="bbcode">
          <a-tab-pane key="bbcode" title="BBCode">
            <a-textarea :model-value="embedCodes.bbcode" readonly :auto-size="{ minRows: 2, maxRows: 5 }" />
            <a-button class="copy-btn" size="small" @click="copyText(embedCodes.bbcode)">
              <template #icon><IconCopy /></template>{{ t('signatures.copy') }}
            </a-button>
          </a-tab-pane>
          <a-tab-pane key="html" title="HTML">
            <a-textarea :model-value="embedCodes.html" readonly :auto-size="{ minRows: 2, maxRows: 5 }" />
            <a-button class="copy-btn" size="small" @click="copyText(embedCodes.html)">
              <template #icon><IconCopy /></template>{{ t('signatures.copy') }}
            </a-button>
          </a-tab-pane>
          <a-tab-pane key="markdown" title="Markdown">
            <a-textarea :model-value="embedCodes.markdown" readonly :auto-size="{ minRows: 2, maxRows: 5 }" />
            <a-button class="copy-btn" size="small" @click="copyText(embedCodes.markdown)">
              <template #icon><IconCopy /></template>{{ t('signatures.copy') }}
            </a-button>
          </a-tab-pane>
          <a-tab-pane key="img" title="IMG">
            <a-textarea :model-value="embedCodes.img" readonly :auto-size="{ minRows: 2, maxRows: 4 }" />
            <a-button class="copy-btn" size="small" @click="copyText(embedCodes.img)">
              <template #icon><IconCopy /></template>{{ t('signatures.copy') }}
            </a-button>
          </a-tab-pane>
        </a-tabs>
      </a-spin>
    </a-modal>
  </div>
</template>

<style scoped>
.sig-summary {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}

.section-title {
  margin: 0;
  font-size: 18px;
}

.section-desc {
  margin: 4px 0 0;
  color: var(--color-text-3);
  font-size: 13px;
}

.summary-stats {
  display: flex;
  align-items: center;
  gap: 20px;
  flex-wrap: wrap;
}

.empty-box {
  padding: 32px;
}

.cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 14px;
}

.sig-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sig-card-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
}

.sig-card-title {
  font-size: 15px;
  font-weight: 600;
}

.sig-card-meta {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 6px;
}

.sig-card-stats {
  display: flex;
  gap: 18px;
  font-size: 13px;
  color: var(--color-text-2);
}

.sig-card-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.editor-header-fields {
  display: grid;
  grid-template-columns: 1fr 1fr auto;
  gap: 12px;
  align-items: end;
}

.embed-spin {
  width: 100%;
}

.copy-btn {
  margin-top: 8px;
}

@media (max-width: 720px) {
  .editor-header-fields {
    grid-template-columns: 1fr;
  }
}
</style>
