<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { adminApi } from '@/api/admin'
import { notifyRequestError } from '@/api/http'
import type { AdminTorrentItem } from '@/api/adminTypes'
import { useFormatters } from '@/utils/format'

const { t } = useI18n()
const { formatDate } = useFormatters()

const loading = ref(false)
const saving = ref(false)
const records = ref<AdminTorrentItem[]>([])
const availableTags = ref<string[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)

const filters = reactive({
  keyword: '',
  tag: '',
  visibility: 'all' as 'all' | 'public' | 'private',
})

const editVisible = ref(false)
const editForm = reactive<{
  id: number
  torrentIdentifier: string
  infoHash: string | null
  torrentName: string
  size: number | undefined
  privateTorrent: boolean
  tags: string[]
}>({
  id: 0,
  torrentIdentifier: '',
  infoHash: null,
  torrentName: '',
  size: undefined,
  privateTorrent: false,
  tags: [],
})

function formatBytes(bytes: number | null): string {
  if (bytes === null || bytes === undefined) return '-'
  if (bytes < 1024) return `${bytes} B`
  const units = ['KiB', 'MiB', 'GiB', 'TiB']
  let value = bytes / 1024
  let unit = 0
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024
    unit++
  }
  return `${value.toFixed(2)} ${units[unit]}`
}

async function load() {
  loading.value = true
  try {
    const privateTorrent =
      filters.visibility === 'all' ? null : filters.visibility === 'private'
    const res = await adminApi.torrents({
      keyword: filters.keyword.trim() || undefined,
      tag: filters.tag.trim() || undefined,
      privateTorrent,
      page: page.value,
      size: pageSize.value,
    })
    records.value = res.records
    total.value = res.total
    availableTags.value = res.availableTags ?? []
  } catch (error) {
    notifyRequestError(error, t('common.loadFailed'))
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function reset() {
  filters.keyword = ''
  filters.tag = ''
  filters.visibility = 'all'
  page.value = 1
  load()
}

function onPageChange(next: number) {
  page.value = next
  load()
}

function onPageSizeChange(next: number) {
  pageSize.value = next
  page.value = 1
  load()
}

function openEdit(item: AdminTorrentItem) {
  editForm.id = item.id
  editForm.torrentIdentifier = item.torrentIdentifier
  editForm.infoHash = item.infoHash
  editForm.torrentName = item.torrentName ?? ''
  editForm.size = item.size ?? undefined
  editForm.privateTorrent = Boolean(item.privateTorrent)
  editForm.tags = [...item.tags]
  editVisible.value = true
}

async function saveEdit() {
  saving.value = true
  try {
    const updated = await adminApi.updateTorrent(editForm.id, {
      torrentName: editForm.torrentName.trim() || null,
      size: editForm.size ?? null,
      privateTorrent: editForm.privateTorrent,
      tags: editForm.tags,
    })
    const idx = records.value.findIndex((r) => r.id === updated.id)
    if (idx !== -1) {
      records.value[idx] = updated
    }
    editVisible.value = false
    Message.success(t('common.saveSuccess'))
  } catch (error) {
    notifyRequestError(error, t('common.requestFailed'))
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <a-card class="surface-card" :title="t('admin.organization.pages.torrents')">
    <a-space wrap class="toolbar">
      <a-input
        v-model="filters.keyword"
        allow-clear
        style="width: 260px"
        placeholder="ID / 名称 / Identifier / InfoHash"
        @press-enter="search"
      />
      <a-select
        v-model="filters.tag"
        allow-clear
        allow-search
        allow-create
        style="width: 180px"
        placeholder="按标签筛选"
      >
        <a-option v-for="tag in availableTags" :key="tag" :value="tag">{{ tag }}</a-option>
      </a-select>
      <a-select v-model="filters.visibility" style="width: 140px">
        <a-option value="all">全部种子</a-option>
        <a-option value="public">公开种子</a-option>
        <a-option value="private">私有种子</a-option>
      </a-select>
      <a-button type="primary" :loading="loading" @click="search">{{ t('common.search') }}</a-button>
      <a-button @click="reset">{{ t('common.reset') }}</a-button>
    </a-space>

    <a-table
      :data="records"
      :loading="loading"
      :pagination="{
        current: page,
        pageSize,
        total,
        showTotal: true,
        showPageSize: true,
        pageSizeOptions: [20, 50, 100],
      }"
      :scroll="{ x: 960 }"
      @page-change="onPageChange"
      @page-size-change="onPageSizeChange"
    >
      <template #columns>
        <a-table-column title="ID" data-index="id" :width="90" />
        <a-table-column title="种子名称 / 标识" :width="340">
          <template #cell="{ record }">
            <div class="torrent-name">{{ record.torrentName || '-' }}</div>
            <div class="torrent-meta">{{ record.torrentIdentifier }}</div>
            <div v-if="record.infoHash" class="torrent-meta">{{ record.infoHash }}</div>
          </template>
        </a-table-column>
        <a-table-column title="大小" :width="130">
          <template #cell="{ record }">
            <span>{{ formatBytes(record.size) }}</span>
          </template>
        </a-table-column>
        <a-table-column title="类型" :width="90">
          <template #cell="{ record }">
            <a-tag :color="record.privateTorrent ? 'orangered' : 'arcoblue'">
              {{ record.privateTorrent ? '私有' : '公开' }}
            </a-tag>
          </template>
        </a-table-column>
        <a-table-column title="标签" :width="220">
          <template #cell="{ record }">
            <a-space v-if="record.tags.length" wrap size="mini">
              <a-tag v-for="tag in record.tags" :key="tag" color="green">{{ tag }}</a-tag>
            </a-space>
            <span v-else class="muted">-</span>
          </template>
        </a-table-column>
        <a-table-column title="最后观测" :width="170">
          <template #cell="{ record }">
            {{ record.lastSeenAt ? formatDate(record.lastSeenAt) : '-' }}
          </template>
        </a-table-column>
        <a-table-column :title="t('common.actions')" :width="90" fixed="right">
          <template #cell="{ record }">
            <a-button size="small" @click="openEdit(record)">{{ t('common.edit') }}</a-button>
          </template>
        </a-table-column>
      </template>
    </a-table>
  </a-card>

  <a-modal
    v-model:visible="editVisible"
    :title="`编辑种子 #${editForm.id}`"
    :ok-loading="saving"
    @ok="saveEdit"
  >
    <a-form :model="editForm" layout="vertical">
      <a-form-item label="Identifier">
        <a-input :model-value="editForm.torrentIdentifier" disabled />
      </a-form-item>
      <a-form-item v-if="editForm.infoHash" label="InfoHash">
        <a-input :model-value="editForm.infoHash" disabled />
      </a-form-item>
      <a-form-item label="种子名称">
        <a-input v-model="editForm.torrentName" allow-clear :max-length="1024" />
      </a-form-item>
      <a-form-item label="大小（字节）">
        <a-input-number v-model="editForm.size" :min="0" :precision="0" style="width: 100%" />
      </a-form-item>
      <a-form-item label="私有种子">
        <a-switch v-model="editForm.privateTorrent" />
      </a-form-item>
      <a-form-item label="关联标签">
        <a-select
          v-model="editForm.tags"
          multiple
          allow-clear
          allow-search
          allow-create
          placeholder="选择或输入标签"
        >
          <a-option v-for="tag in availableTags" :key="tag" :value="tag">{{ tag }}</a-option>
        </a-select>
      </a-form-item>
    </a-form>
  </a-modal>
</template>

<style scoped>
.toolbar {
  margin-bottom: 16px;
}
.torrent-name {
  font-weight: 500;
  word-break: break-all;
}
.torrent-meta {
  font-size: 12px;
  color: var(--color-text-3);
  font-family: monospace;
  word-break: break-all;
}
.muted {
  color: var(--color-text-3);
}
</style>
