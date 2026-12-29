<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message, Modal } from '@arco-design/web-vue'
import { IconDelete, IconEdit, IconPlus, IconRefresh } from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import { adminSignatureApi } from '@/api/admin'
import type {
  AdminRendererNodeRequest,
  AdminRendererNodeView,
  AdminSignatureSettings,
  AdminSignatureTemplateRequest,
  AdminSignatureTemplateView,
} from '@/api/adminTypes'

const { t } = useI18n()

const settings = ref<AdminSignatureSettings>({
  mode: 'NORMAL',
  fixedImageUrl: '',
  fixedCardToken: '',
  cacheTtlSeconds: 3600,
  maxCardsPerUser: 10,
})
const savingSettings = ref(false)
const clearingCache = ref(false)

const renderers = ref<AdminRendererNodeView[]>([])
const rendererModalOpen = ref(false)
const editingRendererId = ref<string | null>(null)
const rendererForm = ref<AdminRendererNodeRequest>({
  name: '',
  baseUrl: '',
  secretKey: '',
  baseWeight: 100,
  timeoutMs: 8000,
  enabled: true,
})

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
  outputFormat: 'png',
  slots: [],
  htmlTemplate: '',
  cssContent: '',
  jsContent: '',
  enabled: true,
  sortOrder: 100,
})

async function loadAll() {
  const [s, r, tpls] = await Promise.all([
    adminSignatureApi.settings(),
    adminSignatureApi.renderers(),
    adminSignatureApi.templates(),
  ])
  settings.value = s
  renderers.value = r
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

function openCreateRenderer() {
  editingRendererId.value = null
  rendererForm.value = {
    name: '',
    baseUrl: '',
    secretKey: '',
    baseWeight: 100,
    timeoutMs: 8000,
    enabled: true,
  }
  rendererModalOpen.value = true
}

function openEditRenderer(node: AdminRendererNodeView) {
  editingRendererId.value = node.id
  rendererForm.value = {
    name: node.name,
    baseUrl: node.baseUrl,
    secretKey: '',
    baseWeight: node.baseWeight,
    timeoutMs: node.timeoutMs,
    enabled: node.enabled,
  }
  rendererModalOpen.value = true
}

async function saveRenderer() {
  if (editingRendererId.value) {
    await adminSignatureApi.updateRenderer(editingRendererId.value, rendererForm.value)
  } else {
    await adminSignatureApi.createRenderer(rendererForm.value)
  }
  Message.success(t('admin.signatures.saved'))
  rendererModalOpen.value = false
  renderers.value = await adminSignatureApi.renderers()
}

function deleteRenderer(node: AdminRendererNodeView) {
  Modal.confirm({
    title: t('admin.signatures.deleteRenderer'),
    content: node.name,
    okButtonProps: { status: 'danger' },
    onOk: async () => {
      await adminSignatureApi.deleteRenderer(node.id)
      renderers.value = await adminSignatureApi.renderers()
    },
  })
}

async function testRenderer(node: AdminRendererNodeView) {
  const res = await adminSignatureApi.testRenderer(node.id)
  if (res.reachable) {
    Message.success(
      t('admin.signatures.rendererHealthy', {
        latency: res.latencyMs,
        active: res.activeRenders,
        max: res.maxConcurrency,
        queue: res.queueDepth,
      }),
    )
  } else {
    Message.error(
      t('admin.signatures.rendererUnreachable', {
        error: res.error || `HTTP ${res.httpStatus}`,
      }),
    )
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
    outputFormat: 'png',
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
    outputFormat: tpl.outputFormat,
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
    />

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

        <a-tab-pane key="renderers" :title="t('admin.signatures.tabs.renderers')">
          <div class="tab-toolbar">
            <a-button type="primary" @click="openCreateRenderer">
              <template #icon><IconPlus /></template>
              {{ t('admin.signatures.addRenderer') }}
            </a-button>
            <a-button @click="loadAll">
              <template #icon><IconRefresh /></template>
              {{ t('common.refresh') }}
            </a-button>
          </div>
          <a-table :data="renderers" :pagination="false" row-key="id">
            <template #columns>
              <a-table-column :title="t('admin.signatures.rendererName')" data-index="name" />
              <a-table-column :title="t('admin.signatures.baseUrl')" data-index="baseUrl" />
              <a-table-column :title="t('admin.signatures.weight')">
                <template #cell="{ record }">
                  {{ record.effectiveWeight }} / {{ record.baseWeight }}
                </template>
              </a-table-column>
              <a-table-column :title="t('admin.signatures.successRate')">
                <template #cell="{ record }">
                  <a-tag :color="record.inCooldown ? 'red' : record.successRate >= 0.9 ? 'green' : 'orange'">
                    {{ (record.successRate * 100).toFixed(1) }}%
                  </a-tag>
                </template>
              </a-table-column>
              <a-table-column :title="t('admin.signatures.latency')">
                <template #cell="{ record }">{{ record.ewmaLatencyMs.toFixed(0) }} ms</template>
              </a-table-column>
              <a-table-column :title="t('admin.signatures.status')">
                <template #cell="{ record }">
                  <a-tag v-if="!record.enabled" color="gray">{{ t('admin.signatures.disabled') }}</a-tag>
                  <a-tag v-else-if="record.inCooldown" color="red">{{ t('admin.signatures.cooldown') }}</a-tag>
                  <a-tag v-else color="green">{{ t('admin.signatures.active') }}</a-tag>
                </template>
              </a-table-column>
              <a-table-column :title="t('common.actions')">
                <template #cell="{ record }">
                  <a-space>
                    <a-button size="mini" @click="testRenderer(record)">
                      {{ t('admin.signatures.test') }}
                    </a-button>
                    <a-button size="mini" @click="openEditRenderer(record)">
                      <template #icon><IconEdit /></template>
                    </a-button>
                    <a-button size="mini" status="danger" @click="deleteRenderer(record)">
                      <template #icon><IconDelete /></template>
                    </a-button>
                  </a-space>
                </template>
              </a-table-column>
            </template>
          </a-table>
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
      v-model:visible="rendererModalOpen"
      :title="editingRendererId ? t('admin.signatures.editRenderer') : t('admin.signatures.addRenderer')"
      @ok="saveRenderer"
    >
      <a-form layout="vertical" :model="rendererForm">
        <a-form-item :label="t('admin.signatures.rendererName')">
          <a-input v-model="rendererForm.name" />
        </a-form-item>
        <a-form-item :label="t('admin.signatures.baseUrl')">
          <a-input v-model="rendererForm.baseUrl" placeholder="http://127.0.0.1:8787" />
        </a-form-item>
        <a-form-item :label="t('admin.signatures.secret')">
          <a-input-password
            v-model="rendererForm.secretKey"
            :placeholder="editingRendererId ? t('admin.signatures.secretKeepPlaceholder') : ''"
          />
        </a-form-item>
        <div class="form-row">
          <a-form-item :label="t('admin.signatures.weight')">
            <a-input-number v-model="rendererForm.baseWeight" :min="1" :max="1000" />
          </a-form-item>
          <a-form-item :label="t('admin.signatures.timeoutMs')">
            <a-input-number v-model="rendererForm.timeoutMs" :min="1000" :max="30000" />
          </a-form-item>
        </div>
        <a-form-item :label="t('admin.signatures.enabled')">
          <a-switch v-model="rendererForm.enabled" />
        </a-form-item>
      </a-form>
    </a-modal>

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
