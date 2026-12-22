<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { IconDelete, IconEdit, IconFolderAdd } from '@arco-design/web-vue/es/icon'
import { useFormatters } from '@/utils/format'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { IpTagCategory, IpTagInfo } from '@/api/adminTypes'
import PageHeader from '@/components/PageHeader.vue'
import IpTagDialog from '@/components/admin/IpTagDialog.vue'
import IpTagIcon, { IP_TAG_ICON_NAMES } from '@/components/IpTagIcon.vue'

const { t } = useI18n()
const { formatDate, formatNumber } = useFormatters()
const dialog = ref<InstanceType<typeof IpTagDialog>>()
const categories = ref<IpTagCategory[]>([])
const activeCategory = ref<number | null>(null) // null = all, 0 = uncategorized, >0 = category id
const tags = ref<IpTagInfo[]>([])
const page = ref(1)
const total = ref(0)
const busy = ref(false)
const failed = ref(false)

const refreshing = ref<number[]>([])
const submitting = ref(new Set<number>())
const selectedIds = ref<number[]>([])
let poll: number | undefined
let generation = 0

// Category modal state
const categoryModalVisible = ref(false)
const editingCategory = ref<IpTagCategory | null>(null)
const categoryName = ref('')
const categoryIcon = ref<string | undefined>(undefined)
const savingCategory = ref(false)

// Batch move modal state
const batchMoveVisible = ref(false)
const batchTargetCategory = ref<number>(0) // 0 = uncategorized
const batchBusy = ref(false)

const allSelected = computed(() => tags.value.length > 0 && tags.value.every(tag => selectedIds.value.includes(tag.id)))
const someSelected = computed(() => !allSelected.value && tags.value.some(tag => selectedIds.value.includes(tag.id)))

async function loadCategories() {
  try {
    categories.value = await adminApi.ipTagCategories()
    if (activeCategory.value && activeCategory.value > 0 && !categories.value.some(c => c.id === activeCategory.value)) {
      activeCategory.value = null
    }
  } catch {
    // Keep existing list on transient error
  }
}

async function load(current = page.value, silent = false) {
  const request = ++generation
  window.clearTimeout(poll)
  busy.value = !silent
  failed.value = false
  try {
    const [result] = await Promise.all([
      adminApi.ipTags(current, activeCategory.value),
      silent ? Promise.resolve() : loadCategories(),
    ])
    if (request !== generation) return
    refreshing.value = result.refreshingIds
    if (refreshing.value.length) poll = window.setTimeout(() => load(current, true), 2000)
    tags.value = result.records
    total.value = result.total
    page.value = current
    const visibleIds = new Set(result.records.map(r => r.id))
    selectedIds.value = selectedIds.value.filter(id => visibleIds.has(id))
  } catch {
    if (request === generation) failed.value = true
  } finally {
    if (request === generation) busy.value = false
  }
}

function selectCategory(categoryId: number | null) {
  if (activeCategory.value === categoryId) return
  activeCategory.value = categoryId
  selectedIds.value = []
  load(1)
}

function toggleSelectAll(checked: boolean) {
  selectedIds.value = checked ? tags.value.map(tag => tag.id) : []
}

function toggleSelect(id: number, checked: boolean) {
  if (checked) {
    if (!selectedIds.value.includes(id)) selectedIds.value = [...selectedIds.value, id]
  } else {
    selectedIds.value = selectedIds.value.filter(item => item !== id)
  }
}

function openCategoryModal(category?: IpTagCategory) {
  editingCategory.value = category ?? null
  categoryName.value = category?.name ?? ''
  categoryIcon.value = category?.icon ?? undefined
  categoryModalVisible.value = true
}

async function saveCategory() {
  const trimmed = categoryName.value.trim()
  if (!trimmed || savingCategory.value) return false
  savingCategory.value = true
  try {
    const payload = { name: trimmed, icon: categoryIcon.value || null }
    if (editingCategory.value) {
      await adminApi.updateIpTagCategory(editingCategory.value.id, payload)
    } else {
      await adminApi.createIpTagCategory(payload)
    }
    Message.success(t('ipTags.categorySaved'))
    await load(page.value)
    return true
  } catch (error) {
    const status = error instanceof ApiError ? error.status : 0
    Message.error(t(status === 409 ? 'ipTags.categoryConflict' : 'ipTags.failed'))
    return false
  } finally {
    savingCategory.value = false
  }
}

async function deleteCategory(category: IpTagCategory) {
  try {
    await adminApi.deleteIpTagCategory(category.id)
    Message.success(t('ipTags.categoryDeleted'))
    if (activeCategory.value === category.id) activeCategory.value = null
    await load(1)
  } catch (error) {
    const status = error instanceof ApiError ? error.status : 0
    Message.error(t(status === 409 ? 'ipTags.categoryConflict' : 'ipTags.failed'))
  }
}

function openBatchMove() {
  if (!selectedIds.value.length) return
  batchTargetCategory.value = 0
  batchMoveVisible.value = true
}

async function confirmBatchMove() {
  if (!selectedIds.value.length || batchBusy.value) return false
  batchBusy.value = true
  try {
    await adminApi.batchMoveIpTags(selectedIds.value, batchTargetCategory.value > 0 ? batchTargetCategory.value : null)
    Message.success(t('ipTags.batchMoved'))
    selectedIds.value = []
    await load(page.value)
    return true
  } catch (error) {
    const status = error instanceof ApiError ? error.status : 0
    Message.error(t(status === 409 ? 'ipTags.batchMoveConflict' : 'ipTags.failed'))
    return false
  } finally {
    batchBusy.value = false
  }
}

async function confirmBatchDelete() {
  if (!selectedIds.value.length || batchBusy.value) return
  batchBusy.value = true
  try {
    await adminApi.batchDeleteIpTags(selectedIds.value)
    Message.success(t('ipTags.batchDeleted'))
    const nextPage = page.value > 1 && selectedIds.value.length >= tags.value.length ? page.value - 1 : page.value
    selectedIds.value = []
    await load(nextPage)
  } catch {
    Message.error(t('ipTags.failed'))
  } finally {
    batchBusy.value = false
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
        <a-button @click="openCategoryModal()">
          <template #icon><IconFolderAdd /></template>
          {{ t('ipTags.createCategory') }}
        </a-button>
        <a-button type="primary" @click="dialog?.open(undefined, undefined, activeCategory)">
          {{ t('ipTags.create') }}
        </a-button>
      </template>
    </PageHeader>
    <IpTagDialog ref="dialog" @saved="load()" />

    <a-card class="surface-card category-bar">
      <div class="category-chips">
        <a-button
          size="small"
          :type="activeCategory === null ? 'primary' : 'secondary'"
          @click="selectCategory(null)"
        >
          {{ t('ipTags.allCategories') }}
        </a-button>
        <a-button
          size="small"
          :type="activeCategory === 0 ? 'primary' : 'secondary'"
          @click="selectCategory(0)"
        >
          {{ t('ipTags.uncategorized') }}
        </a-button>
        <div v-for="cat in categories" :key="cat.id" class="category-chip">
          <a-button
            size="small"
            :type="activeCategory === cat.id ? 'primary' : 'secondary'"
            @click="selectCategory(cat.id)"
          >
            <template v-if="cat.icon" #icon><IpTagIcon :name="cat.icon" /></template>
            {{ cat.name }} ({{ cat.tagCount }})
          </a-button>
          <a-tooltip :content="t('ipTags.editCategory')">
            <a-button type="text" size="mini" :aria-label="t('ipTags.editCategory')" @click="openCategoryModal(cat)">
              <template #icon><IconEdit /></template>
            </a-button>
          </a-tooltip>
          <a-popconfirm :content="t('ipTags.categoryDeleteConfirm')" @ok="deleteCategory(cat)">
            <a-button type="text" size="mini" status="danger" :aria-label="t('common.delete')">
              <template #icon><IconDelete /></template>
            </a-button>
          </a-popconfirm>
        </div>
      </div>
    </a-card>

    <a-card class="surface-card table-card">
      <div v-if="selectedIds.length" class="batch-bar">
        <span>{{ t('ipTags.selectedCount', { count: selectedIds.length }) }}</span>
        <a-button size="small" :disabled="batchBusy" @click="openBatchMove">
          {{ t('ipTags.batchMove') }}
        </a-button>
        <a-popconfirm :content="t('ipTags.batchDeleteConfirm', { count: selectedIds.length })" @ok="confirmBatchDelete">
          <a-button size="small" status="danger" :loading="batchBusy">
            {{ t('ipTags.batchDelete') }}
          </a-button>
        </a-popconfirm>
        <a-link @click="selectedIds = []">{{ t('ipTags.clearSelection') }}</a-link>
      </div>
      <a-button v-if="failed" @click="load()">{{ t('common.retry') }}</a-button>
      <a-table v-else :data="tags" row-key="id" :loading="busy" :pagination="false" :scroll="{ x: 960 }">
        <template #columns>
          <a-table-column :width="48">
            <template #title>
              <a-checkbox
                :model-value="allSelected"
                :indeterminate="someSelected"
                :disabled="!tags.length"
                @change="toggleSelectAll(!!$event)"
              />
            </template>
            <template #cell="{ record }">
              <a-checkbox
                :model-value="selectedIds.includes(record.id)"
                @change="toggleSelect(record.id, !!$event)"
              />
            </template>
          </a-table-column>
          <a-table-column :title="t('ipTags.name')">
            <template #cell="{ record }">
              <a-tag :color="record.color">
                <template v-if="record.effectiveIcon" #icon><IpTagIcon :name="record.effectiveIcon" /></template>
                {{ record.name }}
              </a-tag>
            </template>
          </a-table-column>
          <a-table-column :title="t('ipTags.category')" :width="180">
            <template #cell="{ record }">
              <span>{{ record.categoryName || t('ipTags.uncategorized') }}</span>
            </template>
          </a-table-column>
          <a-table-column :title="t('ipTags.ruleCount')" :width="130" align="right">
            <template #cell="{ record }">{{ formatNumber(record.ruleCount) }}</template>
          </a-table-column>
          <a-table-column :title="t('ipTags.updatedAt')" :width="210">
            <template #cell="{ record }">{{ record.updatedAt ? formatDate(record.updatedAt) : '—' }}</template>
          </a-table-column>
          <a-table-column :width="300" align="right">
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

    <a-modal
      v-model:visible="categoryModalVisible"
      :title="t(editingCategory ? 'ipTags.editCategory' : 'ipTags.createCategory')"
      width="min(440px, 94vw)"
      :on-before-ok="saveCategory"
      :ok-button-props="{ disabled: !categoryName.trim() || savingCategory }"
      :ok-loading="savingCategory"
    >
      <a-form :model="{ categoryName, categoryIcon }" layout="vertical">
        <a-form-item :label="t('ipTags.categoryName')" required>
          <a-input v-model="categoryName" :max-length="64" show-word-limit />
        </a-form-item>
        <a-form-item :label="t('ipTags.icon')">
          <a-select v-model="categoryIcon" allow-clear allow-search :placeholder="t('ipTags.iconPlaceholder')">
            <a-option v-for="iconName in IP_TAG_ICON_NAMES" :key="iconName" :value="iconName" :label="iconName">
              <a-space size="mini">
                <IpTagIcon :name="iconName" />
                <span>{{ iconName }}</span>
              </a-space>
            </a-option>
          </a-select>
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal
      v-model:visible="batchMoveVisible"
      :title="t('ipTags.batchMoveTitle', { count: selectedIds.length })"
      width="min(420px, 94vw)"
      :on-before-ok="confirmBatchMove"
      :ok-loading="batchBusy"
    >
      <a-form :model="{ batchTargetCategory }" layout="vertical">
        <a-form-item :label="t('ipTags.category')">
          <a-select v-model="batchTargetCategory">
            <a-option :value="0" :label="t('ipTags.uncategorized')">
              {{ t('ipTags.uncategorized') }}
            </a-option>
            <a-option v-for="cat in categories" :key="cat.id" :value="cat.id" :label="cat.name">
              <a-space size="mini">
                <IpTagIcon v-if="cat.icon" :name="cat.icon" />
                <span>{{ cat.name }}</span>
              </a-space>
            </a-option>
          </a-select>
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.category-chips { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.category-chip { display: inline-flex; align-items: center; gap: 2px; }
.batch-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 12px; }
.arco-tag { height: auto; white-space: normal; overflow-wrap: anywhere; max-width: 100%; }
.arco-pagination { margin-top: 16px; overflow-x: auto; }
</style>
