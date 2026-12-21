<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { adminApi } from '@/api/admin'
import type { IpTagInfo } from '@/api/adminTypes'
import PageHeader from '@/components/PageHeader.vue'
import IpTagDialog from '@/components/admin/IpTagDialog.vue'

const { t } = useI18n()
const dialog = ref<InstanceType<typeof IpTagDialog>>()
const tags = ref<IpTagInfo[]>([])
const page = ref(1)
const total = ref(0)
const busy = ref(false)
const failed = ref(false)

async function load(current = page.value) {
  busy.value = true
  failed.value = false
  try {
    const result = await adminApi.ipTags(current)
    tags.value = result.records
    total.value = result.total
    page.value = current
  } catch {
    failed.value = true
  } finally {
    busy.value = false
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
      <a-table v-else :data="tags" row-key="id" :loading="busy" :pagination="false" :scroll="{ x: 440 }">
        <template #columns>
          <a-table-column :title="t('ipTags.name')">
            <template #cell="{ record }"><a-tag :color="record.color">{{ record.name }}</a-tag></template>
          </a-table-column>
          <a-table-column :width="230" align="right">
            <template #cell="{ record }">
              <a-button type="text" @click="dialog?.open(undefined, record.id)">{{ t('ipTags.edit') }}</a-button>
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
