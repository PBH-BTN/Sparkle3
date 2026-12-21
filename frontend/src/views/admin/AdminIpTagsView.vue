<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { useFormatters } from '@/utils/format'
import { adminApi } from '@/api/admin'
import type { IpTagInfo } from '@/api/adminTypes'
import PageHeader from '@/components/PageHeader.vue'
import IpTagDialog from '@/components/admin/IpTagDialog.vue'

const { t } = useI18n()
const { formatDate, formatNumber } = useFormatters()
const dialog = ref<InstanceType<typeof IpTagDialog>>()
const tags = ref<IpTagInfo[]>([])
const page = ref(1)
const total = ref(0)
const busy = ref(false)
const failed = ref(false)

const refreshing = ref<number[]>([])
const submitting = ref(new Set<number>())
let poll: number | undefined
let generation = 0

async function load(current = page.value, silent = false) {
  const request = ++generation
  window.clearTimeout(poll)
  busy.value = !silent
  failed.value = false
  try {
    const result = await adminApi.ipTags(current)
    if (request !== generation) return
    refreshing.value = result.refreshingIds
    if (refreshing.value.length) poll = window.setTimeout(() => load(current, true), 2000)
    tags.value = result.records
    total.value = result.total
    page.value = current
  } catch {
    if (request === generation) failed.value = true
  } finally {
    if (request === generation) busy.value = false
  }
}

async function refresh(tag: IpTagInfo) {
  if (!tag.subscribed || submitting.value.has(tag.id) || refreshing.value.includes(tag.id)) return
  submitting.value.add(tag.id)
  try {
    await adminApi.refreshIpTag(tag.id)
    Message.success(t('ipTags.queued'))
    await load(page.value, true)
  } catch {
    Message.error(t('ipTags.refreshFailed'))
  } finally {
    submitting.value.delete(tag.id)
  }
}

async function remove(tag: IpTagInfo) {
  try {
    await adminApi.deleteIpTag(tag)
  } finally {
    await load(page.value > 1 && tags.value.length === 1 ? page.value - 1 : page.value)
  }
}

onMounted(() => load())
onUnmounted(() => {
  generation++
  window.clearTimeout(poll)
})
</script>

<template>
  <div class="page-stack">
    <PageHeader :title="t('ipTags.title')">
      <template #actions>
        <router-link :to="{ path: '/admin/tasks', query: { module: 'ip-tag-subscriptions' } }">
          {{ t('admin.organization.taskSettings') }}
        </router-link>
        <a-button type="primary" @click="dialog?.open()">{{ t('ipTags.create') }}</a-button>
      </template>
    </PageHeader>
    <IpTagDialog ref="dialog" @saved="load()" />
    <a-card class="surface-card table-card">
      <a-button v-if="failed" @click="load()">{{ t('common.retry') }}</a-button>
      <a-table v-else :data="tags" row-key="id" :loading="busy" :pagination="false" :scroll="{ x: 820 }">
        <template #columns>
          <a-table-column :title="t('ipTags.name')">
            <template #cell="{ record }"><a-tag :color="record.color">{{ record.name }}</a-tag></template>
          </a-table-column>
          <a-table-column :title="t('ipTags.ruleCount')" :width="130" align="right">
            <template #cell="{ record }">{{ formatNumber(record.ruleCount) }}</template>
          </a-table-column>
          <a-table-column :title="t('ipTags.updatedAt')" :width="230">
            <template #cell="{ record }">{{ record.updatedAt ? formatDate(record.updatedAt) : '—' }}</template>
          </a-table-column>
          <a-table-column :width="340" align="right">
            <template #cell="{ record }">
              <a-button type="text" @click="dialog?.open(undefined, record.id)">{{ t('ipTags.edit') }}</a-button>
              <a-button type="text" :disabled="!record.subscribed"
                :loading="submitting.has(record.id) || refreshing.includes(record.id)"
                @click="refresh(record)">{{ t('ipTags.refresh') }}</a-button>
              <a-popconfirm :content="t('ipTags.confirm')" @ok="remove(record)">
                <a-button type="text" status="danger">{{ t('ipTags.remove') }}</a-button>
              </a-popconfirm>
            </template>
          </a-table-column>
        </template>
      </a-table>
      <a-pagination v-if="total > 100" :total="total" :current="page" :page-size="100" :disabled="busy" @change="load" />
    </a-card>
  </div>
</template>

<style scoped>
.arco-tag { height: auto; white-space: normal; overflow-wrap: anywhere; max-width: 100%; }
.arco-pagination { margin-top: 16px; overflow-x: auto; }
</style>
