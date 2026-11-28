<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import { IconCopy, IconPlus } from '@arco-design/web-vue/es/icon'
import { uiApi } from '@/api'
import { ApiError } from '@/api/http'
import type { UserApiToken } from '@/api/types'
import PageHeader from '@/components/PageHeader.vue'
import { useFormatters } from '@/utils/format'

const { t } = useI18n()
const { formatDate } = useFormatters()
const tokens = ref<UserApiToken[]>([])
const loading = ref(true)
const loadFailed = ref(false)
const createOpen = ref(false)
const creating = ref(false)
const createFailed = ref(false)
const secret = ref<string | null>(null)
const revokeOpen = ref(false)
const revokeTarget = ref<UserApiToken | null>(null)
const revoking = ref(false)
const revokeFailed = ref(false)
const expiryDays = [30, 90, 365]
const form = reactive({ name: '', expiryDays: 90 })
const atLimit = computed(() => tokens.value.length >= 25)
const modalWidth = 'min(480px, calc(100vw - 32px))'

async function loadTokens() {
  loading.value = true
  loadFailed.value = false
  try {
    tokens.value = await uiApi.apiTokens()
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

function openCreate() {
  form.name = ''
  form.expiryDays = 90
  createFailed.value = false
  createOpen.value = true
}

async function createToken() {
  const name = form.name.trim()
  if (!name || creating.value) return false

  creating.value = true
  createFailed.value = false
  const expiresAt = form.expiryDays
    ? new Date(Date.now() + form.expiryDays * 86_400_000).toISOString()
    : null
  try {
    const { token, ...metadata } = await uiApi.createApiToken({ name, expiresAt })
    tokens.value = [metadata, ...tokens.value]
    secret.value = token
    return true
  } catch {
    createFailed.value = true
    return false
  } finally {
    creating.value = false
  }
}

async function copyToken() {
  if (!secret.value) return
  try {
    await navigator.clipboard.writeText(secret.value)
    Message.success(t('common.copied'))
  } catch {
    Message.error(t('apiTokens.copyFailed'))
  }
}

function openRevoke(token: UserApiToken) {
  revokeTarget.value = token
  revokeFailed.value = false
  revokeOpen.value = true
}

async function revokeToken() {
  if (!revokeTarget.value || revoking.value) return false
  const { id } = revokeTarget.value

  revoking.value = true
  revokeFailed.value = false
  try {
    await uiApi.revokeApiToken(id)
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 404) {
      revokeFailed.value = true
      return false
    }
  } finally {
    revoking.value = false
  }

  tokens.value = tokens.value.filter((token) => token.id !== id)
  Message.success(t('apiTokens.revoked'))
  return true
}

onMounted(loadTokens)
</script>

<template>
  <div>
    <PageHeader :title="t('apiTokens.title')" :description="t('apiTokens.description')">
      <template #actions>
        <a-button type="primary" :disabled="loading || loadFailed || atLimit" @click="openCreate">
          <template #icon><IconPlus /></template>
          {{ t('apiTokens.create') }}
        </a-button>
      </template>
    </PageHeader>

    <a-card class="surface-card">
      <a-spin :loading="loading" class="token-list-content">
        <div v-if="loadFailed" class="token-list-error">
          <a-alert type="error" show-icon>{{ t('apiTokens.loadFailed') }}</a-alert>
          <a-button @click="loadTokens">{{ t('common.retry') }}</a-button>
        </div>
        <a-empty v-else-if="!loading && !tokens.length" :description="t('apiTokens.empty')" />
        <template v-else>
          <a-alert v-if="atLimit" type="info" show-icon>{{ t('apiTokens.limitReached') }}</a-alert>
          <ul class="token-list">
            <li v-for="token in tokens" :key="token.id" class="token-row">
              <div class="token-details">
                <div class="token-name">
                  <strong>{{ token.name }}</strong>
                  <a-tag v-if="token.expiresAt && Date.parse(token.expiresAt) <= Date.now()">
                    {{ t('apiTokens.expired') }}
                  </a-tag>
                </div>
                <code>{{ token.prefix }}…</code>
                <dl class="token-dates">
                  <div>
                    <dt>{{ t('common.createdAt') }}</dt>
                    <dd><time :datetime="token.createdAt">{{ formatDate(token.createdAt) }}</time></dd>
                  </div>
                  <div>
                    <dt>{{ t('apiTokens.expiresAt') }}</dt>
                    <dd>
                      <time v-if="token.expiresAt" :datetime="token.expiresAt">
                        {{ formatDate(token.expiresAt) }}
                      </time>
                      <span v-else>{{ t('apiTokens.noExpiration') }}</span>
                    </dd>
                  </div>
                </dl>
              </div>
              <a-button status="danger" @click="openRevoke(token)">{{ t('apiTokens.revoke') }}</a-button>
            </li>
          </ul>
        </template>
      </a-spin>
    </a-card>

    <a-modal
      v-model:visible="createOpen"
      :width="modalWidth"
      role="dialog"
      aria-modal="true"
      :aria-label="t('apiTokens.create')"
      :title="t('apiTokens.create')"
      :ok-text="t('apiTokens.create')"
      :cancel-text="t('common.cancel')"
      :ok-button-props="{ disabled: !form.name.trim() }"
      :cancel-button-props="{ disabled: creating }"
      :on-before-ok="createToken"
      :on-before-cancel="() => !creating"
      :closable="!creating"
      :mask-closable="false"
      unmount-on-close
    >
      <a-form :model="form" layout="vertical">
        <a-form-item field="name" :label="t('apiTokens.name')" required>
          <a-input
            v-model="form.name"
            :placeholder="t('apiTokens.namePlaceholder')"
            :max-length="80"
            :word-length="(value: string) => Array.from(value).length"
            :word-slice="(value: string, limit: number) => Array.from(value).slice(0, limit).join('')"
          />
        </a-form-item>
        <a-form-item field="expiryDays" :label="t('apiTokens.expiration')">
          <a-select v-model="form.expiryDays">
            <a-option v-for="days in expiryDays" :key="days" :value="days">
              {{ t('apiTokens.expiresInDays', { days }) }}
            </a-option>
            <a-option :value="0">{{ t('apiTokens.noExpiration') }}</a-option>
          </a-select>
        </a-form-item>
      </a-form>
      <a-alert v-if="createFailed" type="error" show-icon>{{ t('apiTokens.createFailed') }}</a-alert>
    </a-modal>

    <a-modal
      :visible="secret !== null && !createOpen"
      :width="modalWidth"
      role="dialog"
      aria-modal="true"
      :aria-label="t('apiTokens.created')"
      :title="t('apiTokens.created')"
      :ok-text="t('common.close')"
      :hide-cancel="true"
      :mask-closable="false"
      unmount-on-close
      @ok="secret = null"
      @cancel="secret = null"
    >
      <a-alert type="warning" show-icon>{{ t('apiTokens.creationHint') }}</a-alert>
      <div class="issued-token">
        <code>{{ secret }}</code>
        <a-button type="primary" @click="copyToken">
          <template #icon><IconCopy /></template>
          {{ t('common.copy') }}
        </a-button>
      </div>
      <p class="token-usage">{{ t('apiTokens.usage') }}</p>
      <code>Authorization: Bearer &lt;token&gt;</code>
    </a-modal>

    <a-modal
      v-model:visible="revokeOpen"
      :width="modalWidth"
      role="dialog"
      aria-modal="true"
      :aria-label="t('apiTokens.revokeTitle')"
      :title="t('apiTokens.revokeTitle')"
      :ok-text="t('apiTokens.revoke')"
      :cancel-text="t('common.cancel')"
      :ok-button-props="{ status: 'danger' }"
      :cancel-button-props="{ disabled: revoking }"
      :on-before-ok="revokeToken"
      :on-before-cancel="() => !revoking"
      :closable="!revoking"
      :mask-closable="false"
      unmount-on-close
    >
      <p class="revoke-description">{{ t('apiTokens.revokeDescription', { name: revokeTarget?.name }) }}</p>
      <a-alert v-if="revokeFailed" type="error" show-icon>{{ t('apiTokens.revokeFailed') }}</a-alert>
    </a-modal>
  </div>
</template>

<style scoped>
.token-list-content {
  display: block;
  min-height: 64px;
}

.token-list-error {
  display: grid;
  justify-items: start;
  gap: 12px;
}

.token-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.token-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 16px 0;
}

.token-row + .token-row {
  border-top: 1px solid var(--color-border-2);
}

.token-details {
  display: grid;
  min-width: 0;
  gap: 8px;
  overflow-wrap: anywhere;
}

.token-name,
.token-dates {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 8px 16px;
}

.token-name strong {
  color: var(--color-text-1);
}

.token-details code,
.token-dates,
.token-usage {
  color: var(--color-text-2);
}

.token-dates,
.token-dates dd {
  margin: 0;
}

.token-dates > div {
  display: grid;
  gap: 2px;
}

.token-dates dt {
  color: var(--color-text-3);
  font-size: 12px;
}

.issued-token {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 16px;
  padding: 12px;
  background: var(--color-fill-1);
  border-radius: var(--app-radius);
}

.issued-token code,
.revoke-description {
  overflow-wrap: anywhere;
}

.revoke-description {
  margin: 0 0 12px;
}

@media (max-width: 720px) {
  .token-row,
  .issued-token {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
