<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import BtClassifierEditor from './BtClassifierEditor.vue'
import { adminApi } from '@/api/admin'
import { notifyRequestError } from '@/api/http'
import type { BtExtensionSettings } from '@/api/adminTypes'

const { t } = useI18n()
const form = ref<BtExtensionSettings>({
  visible: false,
  enabled: false,
  catalog: true,
  fillName: true,
  minutes: 5,
  seconds: 10,
  trackers: [],
  nodes: [],
  metadataWorkers: 1024,
  metadataQueue: 4096,
  announceConcurrency: 1,
  announceQueue: 256,
  observedQueue: 4096,
  dhtPeers: 16,
  trackerPeers: 16,
  handshakeConcurrency: 256,
  metadataDialSeconds: 5,
  metadataPieceSeconds: 10,
  metadataTotalSeconds: 60,
  trackerTimeoutSeconds: 8,
  dhtAnnounceSeconds: 30,
  handshakeTimeoutSeconds: 8,
})
const loaded = ref(false)
const existing = ref(new Set<string>())
const trackers = ref('')
const busy = ref(false)

function apply(value: BtExtensionSettings) {
  form.value = value
  loaded.value = true
  existing.value = new Set(value.nodes.map(entry => entry.url))
  trackers.value = value.trackers.join('\n')
}

async function load() {
  busy.value = true
  try {
    apply(await adminApi.btExtensions())
  } catch {
    loaded.value = false
  } finally {
    busy.value = false
  }
}

async function save() {
  if (!loaded.value) return
  busy.value = true
  try {
    apply(await adminApi.saveBtExtensions({
      ...form.value,
      trackers: trackers.value.split('\n').map(line => line.trim()).filter(Boolean),
      nodes: form.value.nodes.map(entry => ({ url: entry.url.trim().replace(/\/$/, ''), token: entry.token })),
    }))
    Message.success(t('btExtensions.saved'))
  } catch (error) {
    notifyRequestError(error, t('btExtensions.failed'))
  } finally {
    busy.value = false
  }
}

onMounted(load)
</script>

<template>
  <a-card class="surface-card" :title="t('admin.organization.pages.bt-extensions')">
    <a-spin :loading="busy" style="width: 100%">
      <a-form v-if="loaded" :model="form" layout="vertical" :disabled="busy" @submit-success="save">
        <a-form-item :label="t('btExtensions.visible')"><a-switch v-model="form.visible" /></a-form-item>
        <a-form-item :label="t('btExtensions.catalog')"><a-switch v-model="form.catalog" /></a-form-item>
        <a-form-item :label="t('btExtensions.fillName')" :extra="t('btExtensions.importHelp')">
          <a-switch v-model="form.fillName" />
        </a-form-item>
        <a-form-item :label="t('btExtensions.minutes')">
          <a-input-number v-model="form.minutes" :min="1" :max="60" :precision="0" />
        </a-form-item>
        <h3>{{ t('btExtensions.policy') }}</h3>
        <p>{{ t('btExtensions.policyHelp') }}</p>
        <div class="intervals">
          <a-form-item :label="t('btExtensions.enabled')"><a-switch v-model="form.enabled" /></a-form-item>
          <a-form-item :label="t('btExtensions.seconds')">
            <a-input-number v-model="form.seconds" :min="5" :max="3600" :precision="0" />
          </a-form-item>
          <a-form-item label="Metadata 抓取并发协程数">
            <a-input-number v-model="form.metadataWorkers" :min="1" :max="8192" :precision="0" />
          </a-form-item>
          <a-form-item label="Metadata 抓取队列缓冲">
            <a-input-number v-model="form.metadataQueue" :min="16" :max="65536" :precision="0" />
          </a-form-item>
          <a-form-item label="宣告并发协程数">
            <a-input-number v-model="form.announceConcurrency" :min="1" :max="256" :precision="0" />
          </a-form-item>
          <a-form-item label="宣告队列缓冲">
            <a-input-number v-model="form.announceQueue" :min="16" :max="65536" :precision="0" />
          </a-form-item>
          <a-form-item label="观测落库队列缓冲">
            <a-input-number v-model="form.observedQueue" :min="64" :max="65536" :precision="0" />
          </a-form-item>
          <a-form-item label="入站握手并发协程数">
            <a-input-number v-model="form.handshakeConcurrency" :min="1" :max="8192" :precision="0" />
          </a-form-item>
          <a-form-item label="单次 DHT 宣告尝试 Peer 数">
            <a-input-number v-model="form.dhtPeers" :min="1" :max="256" :precision="0" />
          </a-form-item>
          <a-form-item label="单次 Tracker 宣告尝试 Peer 数">
            <a-input-number v-model="form.trackerPeers" :min="1" :max="256" :precision="0" />
          </a-form-item>
          <a-form-item label="Metadata 连接超时（秒）">
            <a-input-number v-model="form.metadataDialSeconds" :min="1" :max="60" :precision="0" />
          </a-form-item>
          <a-form-item label="Metadata 单片读取超时（秒）">
            <a-input-number v-model="form.metadataPieceSeconds" :min="1" :max="120" :precision="0" />
          </a-form-item>
          <a-form-item label="Metadata 总抓取超时（秒）">
            <a-input-number v-model="form.metadataTotalSeconds" :min="5" :max="600" :precision="0" />
          </a-form-item>
          <a-form-item label="Tracker 宣告超时（秒）">
            <a-input-number v-model="form.trackerTimeoutSeconds" :min="1" :max="60" :precision="0" />
          </a-form-item>
          <a-form-item label="DHT 宣告收集 Peer 超时（秒）">
            <a-input-number v-model="form.dhtAnnounceSeconds" :min="5" :max="300" :precision="0" />
          </a-form-item>
          <a-form-item label="入站 TCP 握手超时（秒）">
            <a-input-number v-model="form.handshakeTimeoutSeconds" :min="1" :max="60" :precision="0" />
          </a-form-item>
        </div>
        <a-form-item :label="t('btExtensions.trackers')" :extra="t('btExtensions.hint')">
          <a-textarea v-model="trackers" :auto-size="{ minRows: 2, maxRows: 8 }" />
        </a-form-item>
        <h3>{{ t('btExtensions.nodes') }}</h3>
        <p>{{ t('btExtensions.help') }}</p>
        <a-table v-if="form.nodes.length" :data="form.nodes" :pagination="false" :scroll="{ x: 560 }">
          <template #columns>
            <a-table-column :title="t('btExtensions.url')">
              <template #cell="{ rowIndex }">
                <a-input v-model="form.nodes[rowIndex].url" />
              </template>
            </a-table-column>
            <a-table-column :title="t('btExtensions.token')">
              <template #cell="{ rowIndex }">
                <a-input-password :model-value="form.nodes[rowIndex].token ?? ''" autocomplete="new-password"
                  @update:model-value="form.nodes[rowIndex].token = $event"
                  :placeholder="t(existing.has(form.nodes[rowIndex].url) ? 'btExtensions.keep' : 'btExtensions.required')" />
              </template>
            </a-table-column>
            <a-table-column :width="110">
              <template #cell="{ rowIndex }">
                <a-button status="danger" @click="form.nodes.splice(rowIndex, 1)">{{ t('btExtensions.remove') }}</a-button>
              </template>
            </a-table-column>
          </template>
        </a-table>
        <a-space wrap>
          <a-button @click="form.nodes.push({ url: '', token: '' })">
            {{ t('btExtensions.add') }}
          </a-button>
          <a-button type="primary" html-type="submit" :loading="busy">{{ t('common.save') }}</a-button>
        </a-space>
      </a-form>
      <a-result v-else-if="!busy" status="error" :title="t('common.loadFailed')">
        <template #extra><a-button @click="load">{{ t('common.retry') }}</a-button></template>
      </a-result>
    </a-spin>
  </a-card>
  <BtClassifierEditor />
</template>

<style scoped>
.intervals { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
.arco-table { margin-bottom: 16px; }
p { color: var(--color-text-3); }
@media (max-width: 720px) {
  .intervals { grid-template-columns: 1fr; gap: 0; }
}
</style>
