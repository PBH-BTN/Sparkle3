<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message, Modal } from '@arco-design/web-vue'
import { IconDelete, IconDown, IconEdit, IconFolderAdd } from '@arco-design/web-vue/es/icon'
import { useFormatters } from '@/utils/format'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { IpTagCategory, IpTagInfo, ReadOnlyIpTagProviderInfo, UserIpTagSubmission } from '@/api/adminTypes'
import PageHeader from '@/components/PageHeader.vue'
import IpTagDialog from '@/components/admin/IpTagDialog.vue'
import IpTagIcon, { IP_TAG_ICON_NAMES, hasIpTagIcon } from '@/components/IpTagIcon.vue'
import { useAdminPendingBadgesStore } from '@/stores/adminPendingBadges'

const { t } = useI18n()
const { formatDate, formatNumber } = useFormatters()
const pendingBadges = useAdminPendingBadgesStore()
const activeTab = ref('tags')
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

// User submissions review state
const submissions = ref<UserIpTagSubmission[]>([])
const submissionPage = ref(1)
const submissionTotal = ref(0)
const submissionStatus = ref('PENDING')
const submissionBusy = ref(false)
const selectedSubmissionIds = ref<number[]>([])
const reviewBusy = ref(false)

// Settings state
const settingsAutoApprove = ref(3)
const settingsExpireMs = ref(0)
const settingsBusy = ref(false)
const settingsSaving = ref(false)

// Read-only plugin IP tag providers
const readOnlyProviders = ref<ReadOnlyIpTagProviderInfo[]>([])
const readOnlyBusy = ref(false)

const pendingSubmissions = computed(() => submissions.value.filter(s => s.status === 'PENDING'))
const allSubmissionsSelected = computed(() =>
  pendingSubmissions.value.length > 0 && pendingSubmissions.value.every(s => selectedSubmissionIds.value.includes(s.id)))
const someSubmissionsSelected = computed(() =>
  !allSubmissionsSelected.value && pendingSubmissions.value.some(s => selectedSubmissionIds.value.includes(s.id)))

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
    const payload = { name: trimmed, icon: categoryIcon.value?.trim() || null }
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
    Message.error(t(status === 409 ? 'ipTags.categoryConflict' : status === 400 ? 'ipTags.invalid' : 'ipTags.failed'))
    return false
  } finally {
    savingCategory.value = false
  }
}

function confirmDeleteCategory(category: IpTagCategory) {
  Modal.confirm({
    title: t('common.delete'),
    content: t('ipTags.categoryDeleteConfirm'),
    okButtonProps: { status: 'danger' },
    okText: t('common.delete'),
    cancelText: t('common.cancel'),
    onOk: () => deleteCategory(category),
  })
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

async function loadSubmissions(current = submissionPage.value) {
  submissionBusy.value = true
  try {
    const res = await adminApi.ipTagSubmissions(current, submissionStatus.value)
    submissions.value = res.records
    submissionTotal.value = res.total
    submissionPage.value = current
    const visible = new Set(res.records.filter(r => r.status === 'PENDING').map(r => r.id))
    selectedSubmissionIds.value = selectedSubmissionIds.value.filter(id => visible.has(id))
  } finally {
    submissionBusy.value = false
  }
}

function toggleAllSubmissions(checked: boolean) {
  selectedSubmissionIds.value = checked ? pendingSubmissions.value.map(s => s.id) : []
}

function toggleSubmission(id: number, checked: boolean) {
  if (checked) {
    if (!selectedSubmissionIds.value.includes(id)) selectedSubmissionIds.value = [...selectedSubmissionIds.value, id]
  } else {
    selectedSubmissionIds.value = selectedSubmissionIds.value.filter(item => item !== id)
  }
}

async function approveSubmissions(ids: number[]) {
  if (!ids.length || reviewBusy.value) return
  reviewBusy.value = true
  try {
    await adminApi.approveIpTagSubmissions(ids)
    Message.success(t('ipTags.approvedSuccess'))
    selectedSubmissionIds.value = selectedSubmissionIds.value.filter(id => !ids.includes(id))
    await Promise.all([loadSubmissions(submissionPage.value), load(page.value, true), pendingBadges.refresh()])
  } catch {
    Message.error(t('ipTags.failed'))
  } finally {
    reviewBusy.value = false
  }
}

async function rejectSubmissions(ids: number[]) {
  if (!ids.length || reviewBusy.value) return
  reviewBusy.value = true
  try {
    await adminApi.rejectIpTagSubmissions(ids)
    Message.success(t('ipTags.rejectedSuccess'))
    selectedSubmissionIds.value = selectedSubmissionIds.value.filter(id => !ids.includes(id))
    await Promise.all([loadSubmissions(submissionPage.value), pendingBadges.refresh()])
  } catch {
    Message.error(t('ipTags.failed'))
  } finally {
    reviewBusy.value = false
  }
}

async function loadSettings() {
  settingsBusy.value = true
  try {
    const res = await adminApi.ipTagSettings()
    settingsAutoApprove.value = res.autoApproveThreshold
    settingsExpireMs.value = res.userTagExpireMs
  } finally {
    settingsBusy.value = false
  }
}

async function saveSettings() {
  if (settingsSaving.value) return
  settingsSaving.value = true
  try {
    const saved = await adminApi.updateIpTagSettings({
      autoApproveThreshold: Math.max(0, Math.floor(Number(settingsAutoApprove.value) || 0)),
      userTagExpireMs: Math.max(0, Math.floor(Number(settingsExpireMs.value) || 0)),
    })
    settingsAutoApprove.value = saved.autoApproveThreshold
    settingsExpireMs.value = saved.userTagExpireMs
    Message.success(t('ipTags.settingsSaved'))
  } catch {
    Message.error(t('ipTags.failed'))
  } finally {
    settingsSaving.value = false
  }
}

async function loadReadOnlyProviders() {
  readOnlyBusy.value = true
  try {
    readOnlyProviders.value = await adminApi.ipTagProviders()
  } catch {
    readOnlyProviders.value = []
  } finally {
    readOnlyBusy.value = false
  }
}

function onTabChange(key: string | number) {
  activeTab.value = String(key)
  if (activeTab.value === 'submissions') loadSubmissions(1)
  else if (activeTab.value === 'settings') loadSettings()
  else if (activeTab.value === 'readonly') loadReadOnlyProviders()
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

    <a-tabs :active-key="activeTab" @change="onTabChange">
      <a-tab-pane key="tags" :title="t('ipTags.tabTags')">
        <div class="page-stack">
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
        <a-button-group v-for="cat in categories" :key="cat.id" size="small" class="category-chip">
          <a-button
            :type="activeCategory === cat.id ? 'primary' : 'secondary'"
            @click="selectCategory(cat.id)"
          >
            <template v-if="cat.icon" #icon><IpTagIcon :name="cat.icon" /></template>
            {{ cat.name }} ({{ cat.tagCount }})
          </a-button>
          <a-dropdown trigger="click" position="br">
            <a-button
              class="category-chip-trigger"
              :type="activeCategory === cat.id ? 'primary' : 'secondary'"
              :aria-label="t('admin.common.more')"
            >
              <template #icon><IconDown /></template>
            </a-button>
            <template #content>
              <a-doption @click="openCategoryModal(cat)">
                <template #icon><IconEdit /></template>
                {{ t('ipTags.editCategory') }}
              </a-doption>
              <a-doption style="color: rgb(var(--danger-6))" @click="confirmDeleteCategory(cat)">
                <template #icon><IconDelete /></template>
                {{ t('common.delete') }}
              </a-doption>
            </template>
          </a-dropdown>
        </a-button-group>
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
          <a-table-column :width="56" align="center">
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
        </div>
      </a-tab-pane>

      <a-tab-pane key="submissions">
        <template #title>
          <span class="tab-title-with-badge">
            <span>{{ t('ipTags.tabSubmissions') }}</span>
            <a-badge
              v-if="pendingBadges.badgeCount('ip-tags:submissions') > 0"
              :count="pendingBadges.badgeCount('ip-tags:submissions')"
              :max-count="99"
            />
          </span>
        </template>
        <a-card class="surface-card table-card">
          <div class="batch-bar">
            <a-radio-group v-model="submissionStatus" type="button" size="small" @change="loadSubmissions(1)">
              <a-radio value="PENDING">{{ t('ipTags.statusPending') }}</a-radio>
              <a-radio value="APPROVED">{{ t('ipTags.statusApproved') }}</a-radio>
              <a-radio value="REJECTED">{{ t('ipTags.statusRejected') }}</a-radio>
              <a-radio value="ALL">{{ t('ipTags.statusAll') }}</a-radio>
            </a-radio-group>
            <template v-if="selectedSubmissionIds.length">
              <span>{{ t('ipTags.selectedCount', { count: selectedSubmissionIds.length }) }}</span>
              <a-button size="small" type="primary" :loading="reviewBusy" @click="approveSubmissions(selectedSubmissionIds)">
                {{ t('ipTags.batchApprove') }}
              </a-button>
              <a-button size="small" status="danger" :loading="reviewBusy" @click="rejectSubmissions(selectedSubmissionIds)">
                {{ t('ipTags.batchReject') }}
              </a-button>
              <a-link @click="selectedSubmissionIds = []">{{ t('ipTags.clearSelection') }}</a-link>
            </template>
          </div>

          <a-table :data="submissions" row-key="id" :loading="submissionBusy" :pagination="false" :scroll="{ x: 1080 }">
            <template #columns>
              <a-table-column :width="56" align="center">
                <template #title>
                  <a-checkbox
                    :model-value="allSubmissionsSelected"
                    :indeterminate="someSubmissionsSelected"
                    :disabled="!pendingSubmissions.length"
                    @change="toggleAllSubmissions(!!$event)"
                  />
                </template>
                <template #cell="{ record }">
                  <a-checkbox
                    v-if="record.status === 'PENDING'"
                    :model-value="selectedSubmissionIds.includes(record.id)"
                    @change="toggleSubmission(record.id, !!$event)"
                  />
                </template>
              </a-table-column>
              <a-table-column :title="t('ipTags.networks')" :width="180">
                <template #cell="{ record }"><code class="mono">{{ record.subnet }}</code></template>
              </a-table-column>
              <a-table-column :title="t('ipTags.name')" :width="220">
                <template #cell="{ record }">
                  <a-space size="mini" wrap>
                    <a-tag :color="record.tagColor">
                      <template v-if="record.effectiveIcon" #icon><IpTagIcon :name="record.effectiveIcon" /></template>
                      {{ record.tagName }}
                    </a-tag>
                    <a-tag v-if="!record.tagApproved" color="orange" size="small">{{ t('ipTags.pendingTagBadge') }}</a-tag>
                  </a-space>
                </template>
              </a-table-column>
              <a-table-column :title="t('ipTags.category')" :width="140">
                <template #cell="{ record }">{{ record.categoryName || t('ipTags.uncategorized') }}</template>
              </a-table-column>
              <a-table-column :title="t('ipTags.supporters')" :width="95" align="right">
                <template #cell="{ record }">{{ record.supporterCount }}</template>
              </a-table-column>
              <a-table-column :title="t('ipTags.submitter')" :width="140">
                <template #cell="{ record }">{{ record.username || `#${record.userId}` }}</template>
              </a-table-column>
              <a-table-column :title="t('ipTags.submittedAt')" :width="180">
                <template #cell="{ record }">{{ formatDate(record.createdAt) }}</template>
              </a-table-column>
              <a-table-column :title="t('ipTags.expiresAt')" :width="180">
                <template #cell="{ record }">{{ record.expiresAt ? formatDate(record.expiresAt) : t('ipTags.neverExpires') }}</template>
              </a-table-column>
              <a-table-column :width="150" align="right">
                <template #cell="{ record }">
                  <template v-if="record.status === 'PENDING'">
                    <a-button type="text" size="small" :disabled="reviewBusy" @click="approveSubmissions([record.id])">
                      {{ t('ipTags.approve') }}
                    </a-button>
                    <a-button type="text" size="small" status="danger" :disabled="reviewBusy" @click="rejectSubmissions([record.id])">
                      {{ t('ipTags.reject') }}
                    </a-button>
                  </template>
                  <a-tag v-else :color="record.status === 'APPROVED' ? 'green' : 'red'" size="small">
                    {{ record.status === 'APPROVED' ? t('ipTags.statusApproved') : t('ipTags.statusRejected') }}
                  </a-tag>
                </template>
              </a-table-column>
            </template>
          </a-table>
          <a-pagination
            v-if="submissionTotal > 100"
            :total="submissionTotal"
            :current="submissionPage"
            :page-size="100"
            :disabled="submissionBusy"
            @change="loadSubmissions"
          />
        </a-card>
      </a-tab-pane>

      <a-tab-pane key="settings" :title="t('ipTags.tabSettings')">
        <a-card class="surface-card">
          <a-spin :loading="settingsBusy" style="width: 100%">
            <a-form :model="{ settingsAutoApprove, settingsExpireMs }" layout="vertical" style="max-width: 520px">
              <a-form-item :label="t('ipTags.autoApproveThreshold')" :extra="t('ipTags.autoApproveThresholdHint')">
                <a-input-number v-model="settingsAutoApprove" :min="0" :precision="0" style="width: 240px" />
              </a-form-item>
              <a-form-item :label="t('ipTags.userTagExpireMs')" :extra="t('ipTags.userTagExpireMsHint')">
                <a-input-number v-model="settingsExpireMs" :min="0" :precision="0" style="width: 240px" />
              </a-form-item>
              <a-form-item>
                <a-button type="primary" :loading="settingsSaving" @click="saveSettings">
                  {{ t('common.save') }}
                </a-button>
              </a-form-item>
            </a-form>
          </a-spin>
        </a-card>
      </a-tab-pane>

      <a-tab-pane key="readonly" :title="t('ipTags.tabReadOnly')">
        <a-card class="surface-card">
          <a-alert type="info" style="margin-bottom: 14px">
            {{ t('ipTags.readOnlyHint') }}
          </a-alert>
          <a-empty v-if="!readOnlyBusy && readOnlyProviders.length === 0" :description="t('ipTags.readOnlyEmpty')" />
          <a-table v-else :data="readOnlyProviders" row-key="providerId" :loading="readOnlyBusy" :pagination="false" :scroll="{ x: 760 }">
            <template #columns>
              <a-table-column :title="t('ipTags.name')">
                <template #cell="{ record }">
                  <a-space>
                    <a-tag :color="record.color">
                      <template v-if="record.icon" #icon><IpTagIcon :name="record.icon" /></template>
                      {{ record.name }}
                    </a-tag>
                    <a-tag size="small" color="gray">{{ t('ipTags.readOnlyBadge') }}</a-tag>
                  </a-space>
                </template>
              </a-table-column>
              <a-table-column :title="t('ipTags.category')">
                <template #cell="{ record }">
                  {{ record.categoryName || t('ipTags.uncategorized') }}
                </template>
              </a-table-column>
              <a-table-column :title="t('ipTags.readOnlyPlugin')">
                <template #cell="{ record }">
                  <code>{{ record.pluginId }}</code>
                </template>
              </a-table-column>
              <a-table-column :title="t('ipTags.readOnlyEntries')" :width="120">
                <template #cell="{ record }">
                  {{ formatNumber(record.entryCount) }}
                </template>
              </a-table-column>
              <a-table-column :title="t('ipTags.readOnlyStatus')" :width="110">
                <template #cell="{ record }">
                  <a-tag :color="record.enabled ? 'green' : 'gray'">
                    {{ record.enabled ? t('admin.plugins.enabled') : t('admin.plugins.disabled') }}
                  </a-tag>
                </template>
              </a-table-column>
              <a-table-column :title="t('ipTags.readOnlyUpdatedAt')" :width="180">
                <template #cell="{ record }">
                  {{ record.updatedAt ? formatDate(record.updatedAt) : '-' }}
                </template>
              </a-table-column>
            </template>
          </a-table>
        </a-card>
      </a-tab-pane>
    </a-tabs>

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
          <a-select v-model="categoryIcon" allow-clear allow-search allow-create :placeholder="t('ipTags.iconPlaceholder')">
            <template v-if="hasIpTagIcon(categoryIcon)" #prefix>
              <IpTagIcon :name="categoryIcon" />
            </template>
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
.tab-title-with-badge { display: inline-flex; align-items: center; gap: 6px; }
.category-chips { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.category-chip { display: inline-flex; align-items: center; }
.category-chip-trigger { padding: 0 6px; }
.batch-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 12px; }
.arco-tag { height: auto; white-space: normal; overflow-wrap: anywhere; max-width: 100%; }
.arco-pagination { margin-top: 16px; overflow-x: auto; }
:deep(.arco-table-th:first-child .arco-table-cell),
:deep(.arco-table-td:first-child .arco-table-cell),
:deep(.arco-table-td:first-child .arco-table-td-content) {
  padding-left: 8px;
  padding-right: 8px;
  overflow: visible;
}
:deep(.arco-table-th:first-child .arco-checkbox),
:deep(.arco-table-td:first-child .arco-checkbox) {
  padding-left: 0;
}
</style>
