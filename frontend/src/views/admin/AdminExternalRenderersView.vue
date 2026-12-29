<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message, Modal } from '@arco-design/web-vue'
import { IconDelete, IconEdit, IconPlus, IconRefresh } from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import { adminExternalRendererApi } from '@/api/admin'
import type {
  ExternalRendererNodeRequest,
  ExternalRendererNodeView,
} from '@/api/adminTypes'

const { t } = useI18n()

const nodes = ref<ExternalRendererNodeView[]>([])
const loading = ref(false)
const modalOpen = ref(false)
const editingId = ref<string | null>(null)
const form = ref<ExternalRendererNodeRequest>({
  name: '',
  baseUrl: '',
  publicBaseUrl: '',
  deliveryMode: 'PROXY',
  secretKey: '',
  baseWeight: 100,
  timeoutMs: 8000,
  enabled: true,
})

async function loadNodes() {
  loading.value = true
  try {
    nodes.value = await adminExternalRendererApi.list()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  form.value = {
    name: '',
    baseUrl: '',
    publicBaseUrl: '',
    deliveryMode: 'PROXY',
    secretKey: '',
    baseWeight: 100,
    timeoutMs: 8000,
    enabled: true,
  }
  modalOpen.value = true
}

function openEdit(node: ExternalRendererNodeView) {
  editingId.value = node.id
  form.value = {
    name: node.name,
    baseUrl: node.baseUrl,
    publicBaseUrl: node.publicBaseUrl,
    deliveryMode: node.deliveryMode,
    secretKey: '',
    baseWeight: node.baseWeight,
    timeoutMs: node.timeoutMs,
    enabled: node.enabled,
  }
  modalOpen.value = true
}

async function saveNode() {
  if (editingId.value) {
    await adminExternalRendererApi.update(editingId.value, form.value)
  } else {
    await adminExternalRendererApi.create(form.value)
  }
  Message.success(t('admin.externalRenderers.saved'))
  modalOpen.value = false
  await loadNodes()
}

function confirmDelete(node: ExternalRendererNodeView) {
  Modal.confirm({
    title: t('admin.externalRenderers.deleteTitle'),
    content: node.name,
    okButtonProps: { status: 'danger' },
    onOk: async () => {
      await adminExternalRendererApi.remove(node.id)
      await loadNodes()
    },
  })
}

async function testNode(node: ExternalRendererNodeView) {
  const res = await adminExternalRendererApi.test(node.id)
  if (res.reachable) {
    Message.success(
      t('admin.externalRenderers.healthy', {
        latency: res.latencyMs,
        active: res.activeRenders,
        max: res.maxConcurrency,
        queue: res.queueDepth,
        store: res.metadataStore || '-',
        format: res.defaultFormat || 'webp',
      }),
    )
  } else {
    Message.error(
      t('admin.externalRenderers.unreachable', {
        error: res.error || `HTTP ${res.httpStatus}`,
      }),
    )
  }
}

onMounted(loadNodes)
</script>

<template>
  <div class="page-stack">
    <PageHeader
      :title="t('admin.externalRenderers.title')"
      :description="t('admin.externalRenderers.description')"
    >
      <template #actions>
        <a-space>
          <a-button @click="loadNodes">
            <template #icon><IconRefresh /></template>
            {{ t('common.refresh') }}
          </a-button>
          <a-button type="primary" @click="openCreate">
            <template #icon><IconPlus /></template>
            {{ t('admin.externalRenderers.addNode') }}
          </a-button>
        </a-space>
      </template>
    </PageHeader>

    <section class="surface-card table-card">
      <a-table :data="nodes" :loading="loading" :pagination="false" row-key="id">
        <template #columns>
          <a-table-column :title="t('admin.externalRenderers.name')" data-index="name" />
          <a-table-column :title="t('admin.externalRenderers.deliveryMode')">
            <template #cell="{ record }">
              <a-tag :color="record.deliveryMode === 'DIRECT_REDIRECT' ? 'arcoblue' : 'purple'">
                {{ t(`admin.externalRenderers.modes.${record.deliveryMode}`) }}
              </a-tag>
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.externalRenderers.baseUrl')" data-index="baseUrl" />
          <a-table-column :title="t('admin.externalRenderers.weight')">
            <template #cell="{ record }">
              {{ record.effectiveWeight }} / {{ record.baseWeight }}
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.externalRenderers.successRate')">
            <template #cell="{ record }">
              <a-tag :color="record.inCooldown ? 'red' : record.successRate >= 0.9 ? 'green' : 'orange'">
                {{ (record.successRate * 100).toFixed(1) }}%
              </a-tag>
            </template>
          </a-table-column>
          <a-table-column :title="t('admin.externalRenderers.latency')">
            <template #cell="{ record }">{{ record.ewmaLatencyMs.toFixed(0) }} ms</template>
          </a-table-column>
          <a-table-column :title="t('admin.externalRenderers.status')">
            <template #cell="{ record }">
              <a-tag v-if="!record.enabled" color="gray">{{ t('admin.externalRenderers.disabled') }}</a-tag>
              <a-tag v-else-if="record.inCooldown" color="red">{{ t('admin.externalRenderers.cooldown') }}</a-tag>
              <a-tag v-else color="green">{{ t('admin.externalRenderers.active') }}</a-tag>
            </template>
          </a-table-column>
          <a-table-column :title="t('common.actions')">
            <template #cell="{ record }">
              <a-space>
                <a-button size="mini" @click="testNode(record)">
                  {{ t('admin.externalRenderers.test') }}
                </a-button>
                <a-button size="mini" @click="openEdit(record)">
                  <template #icon><IconEdit /></template>
                </a-button>
                <a-button size="mini" status="danger" @click="confirmDelete(record)">
                  <template #icon><IconDelete /></template>
                </a-button>
              </a-space>
            </template>
          </a-table-column>
        </template>
      </a-table>
    </section>

    <a-modal
      v-model:visible="modalOpen"
      :title="editingId ? t('admin.externalRenderers.editNode') : t('admin.externalRenderers.addNode')"
      @ok="saveNode"
    >
      <a-form layout="vertical" :model="form">
        <a-form-item :label="t('admin.externalRenderers.name')">
          <a-input v-model="form.name" />
        </a-form-item>
        <a-form-item :label="t('admin.externalRenderers.deliveryMode')">
          <a-radio-group v-model="form.deliveryMode" type="button">
            <a-radio value="PROXY">{{ t('admin.externalRenderers.modes.PROXY') }}</a-radio>
            <a-radio value="DIRECT_REDIRECT">{{ t('admin.externalRenderers.modes.DIRECT_REDIRECT') }}</a-radio>
          </a-radio-group>
          <div class="mode-hint">
            {{ t(`admin.externalRenderers.modeHints.${form.deliveryMode}`) }}
          </div>
        </a-form-item>
        <a-form-item :label="t('admin.externalRenderers.baseUrl')">
          <a-input v-model="form.baseUrl" placeholder="http://127.0.0.1:8787" />
        </a-form-item>
        <a-form-item
          v-if="form.deliveryMode === 'DIRECT_REDIRECT'"
          :label="t('admin.externalRenderers.publicBaseUrl')"
        >
          <a-input v-model="form.publicBaseUrl" placeholder="https://render.example.com" />
        </a-form-item>
        <a-form-item :label="t('admin.externalRenderers.secret')">
          <a-input-password
            v-model="form.secretKey"
            :placeholder="editingId ? t('admin.externalRenderers.secretKeepPlaceholder') : ''"
          />
        </a-form-item>
        <div class="form-row">
          <a-form-item :label="t('admin.externalRenderers.baseWeight')">
            <a-input-number v-model="form.baseWeight" :min="1" :max="1000" />
          </a-form-item>
          <a-form-item :label="t('admin.externalRenderers.timeoutMs')">
            <a-input-number v-model="form.timeoutMs" :min="1000" :max="30000" />
          </a-form-item>
        </div>
        <a-form-item :label="t('admin.externalRenderers.enabled')">
          <a-switch v-model="form.enabled" />
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.form-row {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.mode-hint {
  margin-top: 6px;
  font-size: 12px;
  color: var(--color-text-3);
}
</style>
