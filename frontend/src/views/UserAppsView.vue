<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Message, type TableColumnData } from '@arco-design/web-vue'
import {
  IconCopy,
  IconDelete,
  IconEdit,
  IconPlus,
  IconRefresh,
} from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import { uiApi } from '@/api'
import type {
  ApplicationBypassIp,
  ApplicationCredentials,
  RuleFilterMode,
  SelectableRuleset,
  UserApplication,
} from '@/api/types'
import { errorMessage, useFormatters } from '@/utils/format'
import { geoIp } from '@/utils/peerRecords'

const router = useRouter()
const { t } = useI18n()
const { formatDate } = useFormatters()

function suspensionDetails(application: { bannedReason: string | null; unbanAt: string | null }) {
  const reason = t('userApps.pausedReason', { reason: application.bannedReason || 'N/A' })
  return application.unbanAt
    ? `${reason} · ${t('common.suspensionEndsAt', { time: formatDate(application.unbanAt) })}`
    : reason
}
const applications = ref<UserApplication[]>([])
const loading = ref(true)
const actionLoading = ref<string | null>(null)

const columns = computed<TableColumnData[]>(() => [
  { title: t('userApps.appId'), dataIndex: 'appId', slotName: 'appId', width: 250 },
  { title: t('userApps.comment'), dataIndex: 'comment', slotName: 'comment', width: 240 },
  {
    title: t('userApps.exemptIps'),
    dataIndex: 'exemptIps',
    slotName: 'exemptIps',
    width: 240,
  },
  { title: t('common.lastSeenAt'), dataIndex: 'lastSeenAt', slotName: 'lastSeenAt', width: 190 },
  { title: t('userApps.status'), dataIndex: 'bannedAt', slotName: 'status', width: 110 },
  { title: t('common.actions'), slotName: 'actions', width: 280, fixed: 'right' },
])

const bypassApplication = ref<UserApplication | null>(null)
const bypassVisible = ref(false)
const bypassLoading = ref(false)
const bypassFailed = ref(false)
const bypassIps = ref<ApplicationBypassIp[]>([])
let bypassRequest = 0
const bypassColumns = computed<TableColumnData[]>(() => [
  { title: t('userApps.ipAddress'), slotName: 'ip', width: 280 },
  { title: t('userApps.geoIp'), slotName: 'geoIp', width: 260 },
])
async function showBypassIps(application: UserApplication) {
  const request = ++bypassRequest
  bypassApplication.value = application
  bypassVisible.value = true
  bypassLoading.value = true
  bypassFailed.value = false
  bypassIps.value = []
  try {
    const result = await uiApi.userAppBypassIps(application.appId)
    if (request === bypassRequest) bypassIps.value = result
  } catch {
    if (request === bypassRequest) bypassFailed.value = true
  } finally {
    if (request === bypassRequest) bypassLoading.value = false
  }
}

const editVisible = ref(false)
const editSaving = ref(false)
const editingApp = ref<UserApplication | null>(null)
const rulesetsLoading = ref(false)
const rulesetsFailed = ref(false)
const selectableRulesets = ref<SelectableRuleset[]>([])
const editForm = reactive<{
  comment: string
  useManagedRules: boolean
  ruleFilterMode: RuleFilterMode
  ruleFilterSets: string[]
}>({
  comment: '',
  useManagedRules: true,
  ruleFilterMode: 'BLACKLIST',
  ruleFilterSets: [],
})

function sourceLabel(source: string) {
  const key = `rulePreview.sources.${source}`
  const translated = t(key)
  return translated === key ? source : translated
}

function typeLabel(type: string) {
  const key = `rulePreview.types.${type}`
  const translated = t(key)
  return translated === key ? type : translated
}

function formatRulesetLabel(ruleset: SelectableRuleset) {
  const typeText = typeLabel(ruleset.type)
  const sourceText = sourceLabel(ruleset.source)
  if (ruleset.category) {
    return `[${typeText}] ${sourceText} - ${ruleset.category}`
  }
  return `[${typeText}] ${sourceText}`
}

const transferData = computed(() => {
  const items = selectableRulesets.value.map((ruleset) => ({
    value: ruleset.key,
    label: formatRulesetLabel(ruleset),
    disabled: false,
  }))
  const known = new Set(items.map((item) => item.value))
  for (const selectedKey of editForm.ruleFilterSets) {
    if (!known.has(selectedKey)) {
      items.push({ value: selectedKey, label: selectedKey, disabled: false })
      known.add(selectedKey)
    }
  }
  return items
})

const transferTitles = computed<[string, string]>(() => [
  t('userApps.availableRulesets'),
  editForm.ruleFilterMode === 'WHITELIST'
    ? t('userApps.whitelistRulesets')
    : t('userApps.blacklistRulesets'),
])

const modeHint = computed(() =>
  editForm.ruleFilterMode === 'WHITELIST'
    ? t('userApps.whitelistModeTip')
    : t('userApps.blacklistModeTip'),
)

async function loadSelectableRulesets() {
  rulesetsLoading.value = true
  rulesetsFailed.value = false
  try {
    selectableRulesets.value = await uiApi.userAppRulesets()
  } catch {
    rulesetsFailed.value = true
  } finally {
    rulesetsLoading.value = false
  }
}

async function openEditModal(application: UserApplication) {
  editingApp.value = application
  editForm.comment = application.comment ?? ''
  editForm.useManagedRules = application.useManagedRules ?? true
  editForm.ruleFilterMode = application.ruleFilterMode ?? 'BLACKLIST'
  editForm.ruleFilterSets = [...(application.ruleFilterSets ?? [])]
  editVisible.value = true
  if (selectableRulesets.value.length === 0 || rulesetsFailed.value) {
    await loadSelectableRulesets()
  }
}

async function saveEdit() {
  if (!editingApp.value) return
  const trimmedComment = editForm.comment.trim()
  if (!trimmedComment) {
    Message.warning(t('userApps.appNameRequired'))
    return
  }
  if (trimmedComment.length > 100) {
    Message.warning(t('userApps.appNameTooLong'))
    return
  }
  editSaving.value = true
  try {
    const updated = await uiApi.updateUserApp(editingApp.value.appId, {
      comment: trimmedComment,
      useManagedRules: editForm.useManagedRules,
      ruleFilterMode: editForm.ruleFilterMode,
      ruleFilterSets: editForm.useManagedRules ? [] : [...editForm.ruleFilterSets],
    })
    applications.value = applications.value.map((item) =>
      item.appId === updated.appId ? updated : item,
    )
    editVisible.value = false
    Message.success(t('userApps.updatedSuccess'))
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    editSaving.value = false
  }
}

const bypassApplyUrl = 'https://bbs.pbh-btn.com/d/58'
const credentialStorageKey = 'sparkle-application-credentials'

async function loadApplications() {
  loading.value = true
  try {
    applications.value = await uiApi.userApps()
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  } finally {
    loading.value = false
  }
}

async function copyText(value: string) {
  await navigator.clipboard.writeText(value)
  Message.success(t('common.copied'))
}

async function resetSecret(application: UserApplication) {
  actionLoading.value = application.appId
  try {
    const credentials = await uiApi.resetUserAppSecret(application.appId)
    saveCredentials(credentials)
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    actionLoading.value = null
  }
}

async function deleteApplication(application: UserApplication) {
  actionLoading.value = application.appId
  try {
    await uiApi.deleteUserApp(application.appId)
    Message.success(t('userApps.deletedSuccess'))
    await loadApplications()
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    actionLoading.value = null
  }
}

function saveCredentials(credentials: ApplicationCredentials) {
  sessionStorage.setItem(credentialStorageKey, JSON.stringify(credentials))
  router.push('/userapp/created')
}

onMounted(loadApplications)
</script>

<template>
  <div class="page-stack">
    <PageHeader :title="t('userApps.title')" :description="t('userApps.description')">
      <template #actions>
        <a-button type="primary" @click="router.push('/userapp/create')">
          <template #icon><IconPlus /></template>
          {{ t('userApps.create') }}
        </a-button>
      </template>
    </PageHeader>

    <a-card class="surface-card table-card">
      <div class="desktop-applications">
        <a-table
          :columns="columns"
          :data="applications"
          :loading="loading"
          :pagination="false"
          :scroll="{ x: 1340 }"
          row-key="appId"
          stripe
        >
          <template #empty>
            <EmptyState :title="t('userApps.emptyTitle')" :description="t('userApps.emptyText')" />
          </template>

          <template #appId="{ record }">
            <div class="app-id-cell">
              <code class="mono">{{ record.appId }}</code>
              <a-tooltip :content="t('common.copy')">
                <a-button size="mini" type="text" @click="copyText(record.appId)">
                  <template #icon><IconCopy /></template>
                </a-button>
              </a-tooltip>
            </div>
          </template>

          <template #comment="{ record }">
            <span class="app-comment" :title="record.comment">{{ record.comment }}</span>
          </template>

          <template #lastSeenAt="{ record }">
            {{ formatDate(record.lastSeenAt) }}
          </template>

          <template #exemptIps="{ record }">
            <a-button v-if="record.btnBypass" size="small" @click="showBypassIps(record)">
              {{ t('userApps.linkedIps', { count: record.exemptIps.length }) }}
            </a-button>
            <a-button v-else size="small" :href="bypassApplyUrl" target="_blank" rel="noopener noreferrer">
              {{ t('userApps.applyBypass') }}
            </a-button>
          </template>

          <template #status="{ record }">
            <a-popover position="left" trigger="hover">
              <a-tag v-if="record.bannedAt" color="red" class="status-tag">
                {{ t('common.paused') }}
              </a-tag>
              <a-tag v-else color="green" class="status-tag">
                {{ t('common.normal') }}
              </a-tag>
              <template #content>
                <div v-if="record.bannedAt" class="status-popover">
                  <div class="status-popover-section">
                    <div class="status-popover-label">{{ t('userApps.banReasonLabel') }}</div>
                    <div class="status-popover-value">{{ record.bannedReason || 'N/A' }}</div>
                  </div>
                  <div class="status-popover-section">
                    <div class="status-popover-label">{{ t('userApps.unbanAtLabel') }}</div>
                    <div class="status-popover-value">
                      {{ record.unbanAt ? formatDate(record.unbanAt) : t('userApps.permanentBan') }}
                    </div>
                  </div>
                </div>
                <div v-else class="status-popover">
                  <div class="status-popover-section">
                    <div class="status-popover-label">{{ t('userApps.lastUserAgent') }}</div>
                    <div class="status-popover-value mono">
                      {{ record.lastUserAgent || t('userApps.noUserAgent') }}
                    </div>
                  </div>
                  <div class="status-popover-section">
                    <div class="status-popover-label">{{ t('userApps.heartbeatIps') }}</div>
                    <ul v-if="record.heartbeatIps?.length" class="status-ip-list">
                      <li v-for="ip in record.heartbeatIps" :key="ip">
                        <code class="mono">{{ ip }}</code>
                      </li>
                    </ul>
                    <div v-else class="status-popover-muted">{{ t('userApps.noHeartbeatIps') }}</div>
                  </div>
                </div>
              </template>
            </a-popover>
          </template>

          <template #actions="{ record }">
            <a-space>
              <a-button
                type="text"
                size="small"
                :disabled="actionLoading === record.appId"
                @click="openEditModal(record)"
              >
                <template #icon><IconEdit /></template>
                {{ t('userApps.edit') }}
              </a-button>
              <a-popconfirm
                :content="t('userApps.resetConfirm')"
                position="left"
                @ok="resetSecret(record)"
              >
                <a-button
                  type="text"
                  size="small"
                  :loading="actionLoading === record.appId"
                >
                  <template #icon><IconRefresh /></template>
                  {{ t('userApps.resetSecret') }}
                </a-button>
              </a-popconfirm>
              <a-popconfirm
                :content="t('userApps.deleteConfirm')"
                position="left"
                @ok="deleteApplication(record)"
              >
                <a-button
                  status="danger"
                  type="text"
                  size="small"
                  :loading="actionLoading === record.appId"
                >
                  <template #icon><IconDelete /></template>
                  {{ t('userApps.delete') }}
                </a-button>
              </a-popconfirm>
            </a-space>
          </template>
        </a-table>
      </div>

      <div class="mobile-applications">
        <a-spin :loading="loading" class="mobile-applications-spin">
          <EmptyState
            v-if="!loading && applications.length === 0"
            :title="t('userApps.emptyTitle')"
            :description="t('userApps.emptyText')"
          />
          <div v-else class="mobile-app-list">
            <article
              v-for="application in applications"
              :key="application.appId"
              class="mobile-app-card"
            >
              <header class="mobile-app-header">
                <div>
                  <h3>{{ application.comment }}</h3>
                  <span>
                    {{ t('common.createdAt') }} · {{ formatDate(application.createdAt) }}
                  </span>
                </div>
                <a-popover position="left" trigger="hover">
                  <a-tag v-if="application.bannedAt" color="red" class="status-tag">
                    {{ t('common.paused') }}
                  </a-tag>
                  <a-tag v-else color="green" class="status-tag">
                    {{ t('common.normal') }}
                  </a-tag>
                  <template #content>
                    <div v-if="application.bannedAt" class="status-popover">
                      <div class="status-popover-section">
                        <div class="status-popover-label">{{ t('userApps.banReasonLabel') }}</div>
                        <div class="status-popover-value">{{ application.bannedReason || 'N/A' }}</div>
                      </div>
                      <div class="status-popover-section">
                        <div class="status-popover-label">{{ t('userApps.unbanAtLabel') }}</div>
                        <div class="status-popover-value">
                          {{ application.unbanAt ? formatDate(application.unbanAt) : t('userApps.permanentBan') }}
                        </div>
                      </div>
                    </div>
                    <div v-else class="status-popover">
                      <div class="status-popover-section">
                        <div class="status-popover-label">{{ t('userApps.lastUserAgent') }}</div>
                        <div class="status-popover-value mono">
                          {{ application.lastUserAgent || t('userApps.noUserAgent') }}
                        </div>
                      </div>
                      <div class="status-popover-section">
                        <div class="status-popover-label">{{ t('userApps.heartbeatIps') }}</div>
                        <ul v-if="application.heartbeatIps?.length" class="status-ip-list">
                          <li v-for="ip in application.heartbeatIps" :key="ip">
                            <code class="mono">{{ ip }}</code>
                          </li>
                        </ul>
                        <div v-else class="status-popover-muted">{{ t('userApps.noHeartbeatIps') }}</div>
                      </div>
                    </div>
                  </template>
                </a-popover>
              </header>

              <div class="mobile-field">
                <span>{{ t('userApps.appId') }}</span>
                <div class="mobile-app-id">
                  <code>{{ application.appId }}</code>
                  <a-button size="mini" type="text" @click="copyText(application.appId)">
                    <template #icon><IconCopy /></template>
                    {{ t('common.copy') }}
                  </a-button>
                </div>
              </div>

              <div class="mobile-field">
                <span>{{ t('common.lastSeenAt') }}</span>
                <strong>{{ formatDate(application.lastSeenAt) }}</strong>
              </div>

              <div class="mobile-field">
                <span>{{ t('userApps.exemptIps') }}</span>
                <a-button
                  :href="application.btnBypass ? undefined : bypassApplyUrl"
                  target="_blank" rel="noopener noreferrer"
                  @click="application.btnBypass && showBypassIps(application)"
                >
                  {{ application.btnBypass ? t('userApps.linkedIps', { count: application.exemptIps.length }) : t('userApps.applyBypass') }}
                </a-button>
              </div>

              <a-alert
                v-if="application.bannedAt"
                type="error"
                class="mobile-ban-reason"
              >
                {{ suspensionDetails(application) }}
              </a-alert>

              <footer class="mobile-app-actions">
                <a-button
                  long
                  :disabled="actionLoading === application.appId"
                  @click="openEditModal(application)"
                >
                  <template #icon><IconEdit /></template>
                  {{ t('userApps.edit') }}
                </a-button>
                <a-popconfirm
                  :content="t('userApps.resetConfirm')"
                  position="top"
                  @ok="resetSecret(application)"
                >
                  <a-button
                    long
                    :loading="actionLoading === application.appId"
                  >
                    <template #icon><IconRefresh /></template>
                    {{ t('userApps.resetSecret') }}
                  </a-button>
                </a-popconfirm>
                <a-popconfirm
                  :content="t('userApps.deleteConfirm')"
                  position="top"
                  @ok="deleteApplication(application)"
                >
                  <a-button
                    long
                    status="danger"
                    :loading="actionLoading === application.appId"
                  >
                    <template #icon><IconDelete /></template>
                    {{ t('userApps.delete') }}
                  </a-button>
                </a-popconfirm>
              </footer>
            </article>
          </div>
        </a-spin>
      </div>
    </a-card>

    <a-modal
      v-model:visible="editVisible"
      :title="t('userApps.editTitle')"
      :ok-loading="editSaving"
      :mask-closable="!editSaving"
      width="min(820px, calc(100vw - 32px))"
      @ok="saveEdit"
    >
      <a-form :model="editForm" layout="vertical">
        <a-form-item :label="t('userApps.appName')" :help="t('userApps.appNameHelp')" required>
          <a-input
            v-model="editForm.comment"
            :placeholder="t('userApps.appNamePlaceholder')"
            :max-length="100"
            show-word-limit
          />
        </a-form-item>

        <a-form-item :label="t('userApps.ruleDelivery')">
          <div class="managed-rules-toggle">
            <a-checkbox v-model="editForm.useManagedRules">
              {{ t('userApps.useManagedRules') }}
            </a-checkbox>
            <p class="managed-rules-hint">{{ t('userApps.useManagedRulesHint') }}</p>
          </div>
        </a-form-item>

        <template v-if="!editForm.useManagedRules">
          <a-form-item :label="t('userApps.filterMode')">
            <a-radio-group v-model="editForm.ruleFilterMode" type="button">
              <a-radio value="BLACKLIST">{{ t('userApps.blacklistMode') }}</a-radio>
              <a-radio value="WHITELIST">{{ t('userApps.whitelistMode') }}</a-radio>
            </a-radio-group>
          </a-form-item>

          <a-form-item>
            <a-alert v-if="rulesetsFailed" type="error" class="rulesets-alert">
              {{ t('userApps.rulesetsLoadFailed') }}
              <template #action>
                <a-button size="small" @click="loadSelectableRulesets">
                  {{ t('common.retry') }}
                </a-button>
              </template>
            </a-alert>
            <a-spin v-else :loading="rulesetsLoading" class="rules-transfer-spin">
              <a-transfer
                v-model="editForm.ruleFilterSets"
                class="rules-transfer"
                :data="transferData"
                :title="transferTitles"
                show-search
              />
            </a-spin>
          </a-form-item>

          <a-alert type="info" show-icon>
            {{ modeHint }}
          </a-alert>
        </template>
      </a-form>
    </a-modal>

    <a-modal v-model:visible="bypassVisible" :title="t('userApps.bypassIpsTitle', { name: bypassApplication?.comment || '' })" :footer="false" width="min(720px, calc(100vw - 32px))">
      <p class="bypass-ip-note">{{ t('userApps.bypassIpsNote') }}</p>
      <a-alert v-if="bypassFailed" type="error">
        {{ t('userApps.bypassIpsFailed') }}
        <template #action>
          <a-button v-if="bypassApplication" size="small" @click="showBypassIps(bypassApplication)">{{ t('common.retry') }}</a-button>
        </template>
      </a-alert>
      <a-table v-else :columns="bypassColumns" :data="bypassIps" :loading="bypassLoading" :pagination="false" :scroll="{ x: 540, y: 360 }" row-key="ip">
        <template #ip="{ record }"><code class="mono">{{ record.ip }}</code></template>
        <template #geoIp="{ record }">{{ geoIp(record) }}</template>
        <template #empty><EmptyState :title="t('userApps.noExemptIps')" /></template>
      </a-table>
    </a-modal>
  </div>
</template>

<style scoped>
.bypass-ip-note { color: var(--color-text-3); line-height: 1.6; }
.status-tag {
  cursor: default;
}

.status-popover {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-width: 340px;
}

.status-popover-section {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.status-popover-label {
  color: var(--color-text-3);
  font-size: 12px;
}

.status-popover-value {
  color: var(--color-text-1);
  font-size: 13px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.status-popover-muted {
  color: var(--color-text-3);
  font-size: 12px;
}

.status-ip-list {
  margin: 0;
  padding-left: 16px;
  max-height: 180px;
  overflow-y: auto;
  font-size: 12px;
  line-height: 1.6;
}
.app-id-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.app-comment {
  display: inline-block;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.managed-rules-toggle {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.managed-rules-hint {
  margin: 0;
  color: var(--color-text-3);
  font-size: 12px;
  line-height: 1.5;
}

.rules-transfer-spin,
.rulesets-alert {
  width: 100%;
}

.rules-transfer {
  width: 100%;
}

.rules-transfer :deep(.arco-transfer-view) {
  flex: 1 1 0;
  width: auto;
  min-width: 0;
  height: 320px;
}

.mobile-applications {
  display: none;
}

.mobile-applications-spin {
  display: block;
  width: 100%;
}

.mobile-app-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mobile-app-card {
  padding: 16px;
  background: var(--color-bg-2);
  border: 1px solid var(--color-border-2);
  border-radius: var(--app-radius);
}

.mobile-app-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--color-border-2);
}

.mobile-app-header > div {
  min-width: 0;
}

.mobile-app-header h3 {
  margin: 0 0 4px;
  overflow-wrap: anywhere;
  font-size: 16px;
  line-height: 1.4;
}

.mobile-app-header span {
  color: var(--color-text-3);
  font-size: 12px;
}

.mobile-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: 14px;
}

.mobile-field > span {
  color: var(--color-text-3);
  font-size: 12px;
}

.mobile-field strong {
  font-size: 13px;
}

.mobile-app-id {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  padding: 10px;
  background: var(--color-fill-1);
  border-radius: var(--app-radius);
}

.mobile-app-id code {
  min-width: 0;
  overflow-wrap: anywhere;
  font-family: "SFMono-Regular", Consolas, "Liberation Mono", monospace;
  font-size: 12px;
  line-height: 1.6;
}

.mobile-ban-reason {
  margin-top: 14px;
}

.mobile-app-actions {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin-top: 16px;
}

@media (max-width: 800px) {
  .desktop-applications {
    display: none;
  }

  .mobile-applications {
    display: block;
    padding: 16px;
  }

  .rules-transfer {
    flex-direction: column;
    gap: 12px;
  }

  .rules-transfer :deep(.arco-transfer-view) {
    width: 100%;
    height: 240px;
  }
}
</style>
