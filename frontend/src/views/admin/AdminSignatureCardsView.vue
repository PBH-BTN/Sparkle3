<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { Message, Modal } from '@arco-design/web-vue'
import { IconDelete, IconEdit, IconLink, IconPlus, IconRefresh } from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import { adminSignatureApi } from '@/api/admin'
import type {
  AdminSignatureSettings,
  AdminSignatureTemplateRequest,
  AdminSignatureTemplateView,
} from '@/api/adminTypes'

const { t } = useI18n()
const router = useRouter()

const settings = ref<AdminSignatureSettings>({
  mode: 'NORMAL',
  fixedImageUrl: '',
  fixedCardToken: '',
  cacheTtlSeconds: 3600,
  maxCardsPerUser: 10,
})
const savingSettings = ref(false)
const clearingCache = ref(false)

const templates = ref<AdminSignatureTemplateView[]>([])
const tplModalOpen = ref(false)
const editingTplId = ref<string | null>(null)
const tplSlotsJson = ref('[]')
const tplPreviewUri = ref<string | null>(null)
const tplPreviewLoading = ref(false)
const tplForm = ref<AdminSignatureTemplateRequest>({
  code: '',
  name: '',
  description: '',
  width: 640,
  height: 180,
  scaleFactor: 1,
  outputFormat: 'webp',
  slots: [],
  htmlTemplate: '',
  cssContent: '',
  jsContent: '',
  enabled: true,
  sortOrder: 100,
})

async function loadAll() {
  const [s, tpls] = await Promise.all([
    adminSignatureApi.settings(),
    adminSignatureApi.templates(),
  ])
  settings.value = s
  templates.value = tpls
}

async function saveSettings() {
  savingSettings.value = true
  try {
    settings.value = await adminSignatureApi.updateSettings(settings.value)
    Message.success(t('admin.signatures.saved'))
  } finally {
    savingSettings.value = false
  }
}

async function clearCache() {
  clearingCache.value = true
  try {
    const res = await adminSignatureApi.clearCache()
    Message.success(t('admin.signatures.cacheCleared', { count: res.deletedKeys }))
  } finally {
    clearingCache.value = false
  }
}

function openCreateTemplate() {
  editingTplId.value = null
  tplPreviewUri.value = null
  tplForm.value = {
    code: '',
    name: '',
    description: '',
    width: 640,
    height: 180,
    scaleFactor: 1,
    outputFormat: 'webp',
    slots: [],
    htmlTemplate: '<div class="card" id="s-title"></div>',
    cssContent: '.card { width:100%; height:100%; background:#0f172a; color:#fff; padding:20px; }',
    jsContent: 'const s=(window.__SPARKLE_SIG__||{}).slots||{};if(s.title)document.getElementById("s-title").textContent=s.title.displayValue;window.__SIG_READY__&&window.__SIG_READY__();',
    enabled: true,
    sortOrder: 100,
  }
  tplSlotsJson.value = JSON.stringify([
    {
      slotKey: 'title',
      label: 'Title',
      description: '',
      allowedTypes: ['TEXT'],
      required: true,
      defaultVariable: 'user.nickname',
      layout: { x: 5, y: 20, width: 50, height: 30 },
    },
  ], null, 2)
  tplModalOpen.value = true
}

function openEditTemplate(tpl: AdminSignatureTemplateView) {
  editingTplId.value = tpl.id
  tplPreviewUri.value = null
  tplForm.value = {
    code: tpl.code,
    name: tpl.name,
    description: tpl.description,
    width: tpl.width,
    height: tpl.height,
    scaleFactor: tpl.scaleFactor,
    outputFormat: tpl.outputFormat || 'webp',
    slots: tpl.slots,
    htmlTemplate: tpl.htmlTemplate,
    cssContent: tpl.cssContent,
    jsContent: tpl.jsContent,
    enabled: tpl.enabled,
    sortOrder: tpl.sortOrder,
  }
  tplSlotsJson.value = JSON.stringify(tpl.slots, null, 2)
  tplModalOpen.value = true
}

function parseTplPayload(): AdminSignatureTemplateRequest | null {
  try {
    const parsedSlots = JSON.parse(tplSlotsJson.value)
    return { ...tplForm.value, slots: parsedSlots }
  } catch {
    Message.error(t('admin.signatures.invalidSlotsJson'))
    return null
  }
}

async function saveTemplate() {
  const payload = parseTplPayload()
  if (!payload) return
  if (editingTplId.value) {
    await adminSignatureApi.updateTemplate(editingTplId.value, payload)
  } else {
    await adminSignatureApi.createTemplate(payload)
  }
  Message.success(t('admin.signatures.saved'))
  tplModalOpen.value = false
  templates.value = await adminSignatureApi.templates()
}

async function previewTemplate() {
  const payload = parseTplPayload()
  if (!payload) return
  tplPreviewLoading.value = true
  try {
    const res = await adminSignatureApi.previewTemplate(payload)
    tplPreviewUri.value = res.dataUri
  } catch {
    Message.error(t('signatures.editor.previewFailed'))
  } finally {
    tplPreviewLoading.value = false
  }
}

function resetTemplate(tpl: AdminSignatureTemplateView) {
  Modal.confirm({
    title: t('admin.signatures.resetTemplate'),
    content: tpl.name,
    onOk: async () => {
      await adminSignatureApi.resetTemplate(tpl.id)
      templates.value = await adminSignatureApi.templates()
      Message.success(t('admin.signatures.saved'))
    },
  })
}

function deleteTemplate(tpl: AdminSignatureTemplateView) {
  Modal.confirm({
    title: t('admin.signatures.deleteTemplate'),
    content: tpl.name,
    okButtonProps: { status: 'danger' },
    onOk: async () => {
      await adminSignatureApi.deleteTemplate(tpl.id)
      templates.value = await adminSignatureApi.templates()
    },
  })
}

onMounted(loadAll)
</script>

<template>
  <div class="page-stack">
    <PageHeader
      :title="t('admin.signatures.title')"
      :description="t('admin.signatures.description')"
    >
      <template #actions>
        <a-button @click="router.push('/admin/external-renderers')">
          <template #icon><IconLink /></template>
          {{ t('admin.externalRenderers.title') }}
        </a-button>
      </template>
    </PageHeader>

    <section class="surface-card">
      <a-tabs default-active-key="settings">
        <a-tab-pane key="settings" :title="t('admin.signatures.tabs.settings')">
          <a-form layout="vertical" :model="settings" class="settings-form">
            <a-form-item :label="t('admin.signatures.mode')">
              <a-radio-group v-model="settings.mode" type="button">
                <a-radio value="NORMAL">{{ t('admin.signatures.modes.NORMAL') }}</a-radio>
                <a-radio value="FIXED_IMAGE">{{ t('admin.signatures.modes.FIXED_IMAGE') }}</a-radio>
                <a-radio value="FIXED_CARD">{{ t('admin.signatures.modes.FIXED_CARD') }}</a-radio>
                <a-radio value="TRANSPARENT_PIXEL">{{ t('admin.signatures.modes.TRANSPARENT_PIXEL') }}</a-radio>
              </a-radio-group>
            </a-form-item>

            <a-form-item
              v-if="settings.mode === 'FIXED_IMAGE'"
              :label="t('admin.signatures.fixedImageUrl')"
            >
              <a-input v-model="settings.fixedImageUrl" placeholder="https://..." />
            </a-form-item>

            <a-form-item
              v-if="settings.mode === 'FIXED_CARD'"
              :label="t('admin.signatures.fixedCardToken')"
            >
              <a-input v-model="settings.fixedCardToken" />
            </a-form-item>

            <div class="form-row">
              <a-form-item :label="t('admin.signatures.cacheTtlSeconds')">
                <a-input-number v-model="settings.cacheTtlSeconds" :min="60" :max="86400" />
              </a-form-item>
              <a-form-item :label="t('admin.signatures.maxCardsPerUser')">
                <a-input-number v-model="settings.maxCardsPerUser" :min="1" :max="50" />
              </a-form-item>
            </div>

            <div class="action-row">
              <a-button type="primary" :loading="savingSettings" @click="saveSettings">
                {{ t('common.save') }}
              </a-button>
              <a-button :loading="clearingCache" @click="clearCache">
                <template #icon><IconRefresh /></template>
                {{ t('admin.signatures.clearCache') }}
              </a-button>
            </div>
          </a-form>
        </a-tab-pane>

        <a-tab-pane key="templates" :title="t('admin.signatures.tabs.templates')">
          <div class="tab-toolbar">
            <a-button type="primary" @click="openCreateTemplate">
              <template #icon><IconPlus /></template>
              {{ t('admin.signatures.addTemplate') }}
            </a-button>
          </div>
          <a-table :data="templates" :pagination="false" row-key="id">
            <template #columns>
              <a-table-column :title="t('admin.signatures.templateCode')" data-index="code" />
              <a-table-column :title="t('admin.signatures.templateName')" data-index="name" />
              <a-table-column :title="t('admin.signatures.size')">
                <template #cell="{ record }">{{ record.width }} × {{ record.height }}</template>
              </a-table-column>
              <a-table-column :title="t('admin.signatures.format')" data-index="outputFormat" />
              <a-table-column :title="t('admin.signatures.slotCount')">
                <template #cell="{ record }">{{ record.slots.length }}</template>
              </a-table-column>
              <a-table-column :title="t('admin.signatures.status')">
                <template #cell="{ record }">
                  <a-tag :color="record.enabled ? 'green' : 'gray'">
                    {{ record.enabled ? t('admin.signatures.active') : t('admin.signatures.disabled') }}
                  </a-tag>
                </template>
              </a-table-column>
              <a-table-column :title="t('common.actions')">
                <template #cell="{ record }">
                  <a-space>
                    <a-button size="mini" @click="openEditTemplate(record)">
                      <template #icon><IconEdit /></template>
                    </a-button>
                    <a-button v-if="record.builtIn" size="mini" @click="resetTemplate(record)">
                      {{ t('admin.signatures.reset') }}
                    </a-button>
                    <a-button v-else size="mini" status="danger" @click="deleteTemplate(record)">
                      <template #icon><IconDelete /></template>
                    </a-button>
                  </a-space>
                </template>
              </a-table-column>
            </template>
          </a-table>
        </a-tab-pane>
      </a-tabs>
    </section>

    <a-modal
      v-model:visible="tplModalOpen"
      :title="editingTplId ? t('admin.signatures.editTemplate') : t('admin.signatures.addTemplate')"
      width="min(920px, 95vw)"
      @ok="saveTemplate"
    >
      <a-form layout="vertical" :model="tplForm">
        <div class="form-row">
          <a-form-item :label="t('admin.signatures.templateCode')">
            <a-input v-model="tplForm.code" :disabled="Boolean(editingTplId)" />
          </a-form-item>
          <a-form-item :label="t('admin.signatures.templateName')">
            <a-input v-model="tplForm.name" />
          </a-form-item>
        </div>
        <a-form-item :label="t('admin.signatures.templateDesc')">
          <a-input v-model="tplForm.description" />
        </a-form-item>
        <div class="form-row">
          <a-form-item :label="t('admin.signatures.width')">
            <a-input-number v-model="tplForm.width" :min="16" :max="1600" />
          </a-form-item>
          <a-form-item :label="t('admin.signatures.height')">
            <a-input-number v-model="tplForm.height" :min="16" :max="1200" />
          </a-form-item>
          <a-form-item :label="t('admin.signatures.scaleFactor')">
            <a-input-number v-model="tplForm.scaleFactor" :min="0.5" :max="3" :step="0.5" />
          </a-form-item>
          <a-form-item :label="t('admin.signatures.format')">
            <a-select v-model="tplForm.outputFormat" style="width: 110px">
              <a-option value="webp">WebP</a-option>
              <a-option value="png">PNG</a-option>
            </a-select>
          </a-form-item>
          <a-form-item :label="t('admin.signatures.enabled')">
            <a-switch v-model="tplForm.enabled" />
          </a-form-item>
        </div>
        <a-form-item :label="t('admin.signatures.slotsSchema')">
          <a-textarea v-model="tplSlotsJson" :auto-size="{ minRows: 5, maxRows: 10 }" class="code-area" />
        </a-form-item>
        <a-form-item label="HTML">
          <a-textarea v-model="tplForm.htmlTemplate" :auto-size="{ minRows: 4, maxRows: 10 }" class="code-area" />
        </a-form-item>
        <a-form-item label="CSS">
          <a-textarea v-model="tplForm.cssContent" :auto-size="{ minRows: 4, maxRows: 10 }" class="code-area" />
        </a-form-item>
        <a-form-item label="JS">
          <a-textarea v-model="tplForm.jsContent" :auto-size="{ minRows: 4, maxRows: 10 }" class="code-area" />
        </a-form-item>
        <div class="action-row">
          <a-button :loading="tplPreviewLoading" @click="previewTemplate">
            {{ t('admin.signatures.previewTemplate') }}
          </a-button>
        </div>
        <div v-if="tplPreviewUri" class="tpl-preview-box">
          <img :src="tplPreviewUri" alt="preview" />
        </div>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.settings-form {
  max-width: 680px;
}

.form-row {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.action-row {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.tab-toolbar {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}

.code-area :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.tpl-preview-box {
  margin-top: 12px;
  padding: 12px;
  border: 1px dashed var(--color-border-3);
  border-radius: 8px;
  overflow-x: auto;
}

.tpl-preview-box img {
  max-width: 100%;
  display: block;
}
</style>
