<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Message, Modal } from '@arco-design/web-vue'
import {
  IconArrowLeft,
  IconEmail,
  IconLock,
  IconSwap,
  IconUser,
  IconUserGroup,
} from '@arco-design/web-vue/es/icon'
import PageHeader from '@/components/PageHeader.vue'
import LifetimeTrafficCard from '@/components/LifetimeTrafficCard.vue'
import { uiApi } from '@/api'
import { adminApi } from '@/api/admin'
import { useSessionStore } from '@/stores/session'
import type { PublicUserProfileResponse } from '@/api/types'
import { errorMessage, useFormatters } from '@/utils/format'

const props = defineProps<{ uid: string }>()
const router = useRouter()
const session = useSessionStore()
const { t } = useI18n()
const { formatPointBytes } = useFormatters()
const profile = ref<PublicUserProfileResponse | null>(null)
const loading = ref(true)
const sending = ref(false)
const switchingUser = ref(false)
const messageVisible = ref(false)
const messageForm = reactive({
  subject: '',
  content: '',
})

const displayName = computed(() =>
  profile.value?.anonymous
    ? t('common.anonymous')
    : profile.value?.nickname || t('common.anonymous'),
)
const canSwitchToUser = computed(
  () =>
    !!session.user?.admin &&
    !session.impersonation?.active &&
    !!profile.value &&
    !profile.value.self,
)
const privacyTags = computed(() => {
  const privacy = profile.value?.privacy
  if (!privacy) return []
  return [
    t(`privacy.avatarOptions.${privacy.avatarVisibility}`),
    t(`privacy.usernameOptions.${privacy.usernameVisibility}`),
    t(`privacy.pointsOptions.${privacy.pointsVisibility}`),
    t(`privacy.lifetimeTrafficOptions.${privacy.lifetimeTrafficVisibility}`),
  ]
})

function showPointRaw(value: string | null | undefined) {
  if (!value) return false
  try {
    const points = BigInt(value)
    return (points < 0n ? -points : points) >= 1024n
  } catch {
    return false
  }
}

async function load() {
  loading.value = true
  try {
    profile.value = await uiApi.publicProfile(props.uid)
  } catch (error) {
    Message.error(errorMessage(error, t('common.loadFailed')))
  } finally {
    loading.value = false
  }
}

function openMessage() {
  messageForm.subject = ''
  messageForm.content = ''
  messageVisible.value = true
}

function confirmSwitchToUser() {
  const target = profile.value
  if (!target || !canSwitchToUser.value || switchingUser.value) return
  Modal.confirm({
    title: t('publicProfile.switchUserConfirmTitle'),
    content: t('publicProfile.switchUserConfirmContent', {
      name: displayName.value,
      uid: target.id,
    }),
    okText: t('publicProfile.switchUser'),
    cancelText: t('common.cancel'),
    onBeforeOk: async () => {
      switchingUser.value = true
      try {
        await adminApi.startImpersonation(target.id)
        Message.success(t('publicProfile.switchUserSuccess', { uid: target.id }))
        window.location.assign('/')
        return true
      } catch (error) {
        Message.error(errorMessage(error, t('common.requestFailed')))
        return false
      } finally {
        switchingUser.value = false
      }
    },
  })
}

async function sendMessage(): Promise<boolean> {
  const recipient = profile.value
  if (!messageVisible.value || !recipient?.canSendMessage || sending.value) return false
  if (!messageForm.subject.trim()) {
    Message.warning(t('publicProfile.messageSubjectRequired'))
    return false
  }
  if (!messageForm.content.trim()) {
    Message.warning(t('publicProfile.messageContentRequired'))
    return false
  }
  sending.value = true
  try {
    const result = await uiApi.sendMessage(
      recipient.id,
      messageForm.subject,
      messageForm.content,
    )
    Message.success(
      t('publicProfile.messageSent', { remaining: result.remainingToday }),
    )
    return true
  } catch (error) {
    Message.error(errorMessage(error, t('publicProfile.messageSendFailed')))
    return false
  } finally {
    sending.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="public-profile-page">
    <PageHeader :title="t('publicProfile.title')">
      <template #actions>
        <a-button @click="router.back()">
          <template #icon><IconArrowLeft /></template>
          {{ t('common.back') }}
        </a-button>
      </template>
    </PageHeader>

    <a-spin :loading="loading" class="profile-spin">
      <template v-if="profile">
        <a-alert v-if="profile.banned" type="warning" show-icon>
          {{ t('publicProfile.accountDisabled') }}
        </a-alert>

        <a-card class="surface-card profile-card">
          <div class="profile-main">
            <a-avatar :size="88" :image-url="profile.avatarUrl ?? undefined">
              <IconUserGroup v-if="profile.anonymous" />
              <IconUser v-else />
            </a-avatar>
            <div class="profile-copy">
              <h2>{{ displayName }}</h2>
              <span class="muted">UID {{ profile.id }}</span>
              <div class="profile-tags">
                <a-tag
                  v-for="item in privacyTags"
                  :key="item"
                  color="arcoblue"
                >
                  <template #icon><IconLock /></template>
                  {{ item }}
                </a-tag>
                <a-tag v-if="profile.banned" color="red">
                  {{ t('common.paused') }}
                </a-tag>
              </div>
            </div>
          </div>

          <div class="profile-side">
            <div v-if="profile.scoreBytesRaw" class="score-block">
              <div class="score-topline">
                <span>{{ t('profile.bytesScore') }}</span>
                <span>{{ t('points.unit') }}</span>
              </div>
              <strong>{{ formatPointBytes(profile.scoreBytesRaw) }}</strong>
              <span v-if="showPointRaw(profile.scoreBytesRaw)" class="score-raw">
                {{ profile.scoreBytesRaw }} Bytes
              </span>
            </div>

            <div class="profile-actions">
              <a-button v-if="profile.self" type="primary" @click="router.push('/user/profile')">
                {{ t('publicProfile.openOwnProfile') }}
              </a-button>
              <a-button
                v-else-if="profile.canSendMessage"
                type="primary"
                @click="openMessage"
              >
                <template #icon><IconEmail /></template>
                {{ t('publicProfile.sendMessage') }}
              </a-button>
              <a-button
                v-if="canSwitchToUser"
                status="warning"
                :loading="switchingUser"
                @click="confirmSwitchToUser"
              >
                <template #icon><IconSwap /></template>
                {{ t('publicProfile.switchUser') }}
              </a-button>
            </div>
          </div>
        </a-card>

        <LifetimeTrafficCard
          :user-id="profile.id" :traffic="profile.lifetimeTraffic"
          :hidden="!profile.self && profile.privacy.lifetimeTrafficVisibility === 'HIDDEN'"
        />

        <a-alert
          v-if="!profile.self && !profile.canSendMessage && !profile.banned"
          type="info"
          show-icon
        >
          {{ t('publicProfile.messageUnavailable') }}
        </a-alert>
      </template>
    </a-spin>

    <a-modal
      v-model:visible="messageVisible"
      :title="t('publicProfile.sendMessage')"
      :ok-loading="sending"
      :ok-text="t('publicProfile.sendMessage')"
      :cancel-text="t('common.cancel')"
      :on-before-ok="sendMessage"
      unmount-on-close
    >
      <a-alert type="info" show-icon class="email-hint">
        {{ t('publicProfile.messageHint') }}
      </a-alert>
      <a-form :model="messageForm" layout="vertical" @submit="sendMessage">
        <a-form-item :label="t('publicProfile.messageSubject')" required>
          <a-input
            v-model="messageForm.subject"
            :max-length="80"
            show-word-limit
            :placeholder="t('publicProfile.messageSubjectPlaceholder')"
          />
        </a-form-item>
        <a-form-item :label="t('publicProfile.messageContent')" required>
          <a-textarea
            v-model="messageForm.content"
            :max-length="2000"
            show-word-limit
            :auto-size="{ minRows: 7, maxRows: 14 }"
            :placeholder="t('publicProfile.messageContentPlaceholder')"
          />
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.public-profile-page {
  width: min(820px, 100%);
  margin: 0 auto;
}

.profile-spin {
  display: flex;
  flex-direction: column;
  gap: 16px;
  width: 100%;
}

.profile-card :deep(.arco-card-body) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
}

.profile-main {
  display: flex;
  align-items: center;
  gap: 20px;
  min-width: 0;
}

.profile-side {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-end;
  gap: 14px;
}

.score-block {
  display: flex;
  flex-direction: column;
  min-width: 250px;
  padding: 18px 20px;
  color: var(--app-feature-text);
  background: var(--app-feature-bg);
  border-radius: var(--app-radius);
  box-shadow: 0 12px 30px rgb(var(--primary-6) / 8%);
}

.score-topline {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 9px;
  color: var(--app-feature-muted);
  font-size: 11px;
}

.score-block strong {
  color: var(--app-feature-text);
  font-size: 28px;
  letter-spacing: -0.03em;
}

.score-raw {
  margin-top: 3px;
  color: var(--app-feature-muted);
  font-family: "SFMono-Regular", Consolas, monospace;
  font-size: 11px;
}

.profile-copy h2 {
  margin: 0 0 4px;
  overflow-wrap: anywhere;
  font-size: 24px;
}

.profile-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.muted {
  color: var(--color-text-3);
}

.email-hint {
  margin-bottom: 16px;
}

@media (max-width: 620px) {
  .profile-card :deep(.arco-card-body),
  .profile-main,
  .profile-side {
    align-items: flex-start;
    flex-direction: column;
  }

  .score-block {
    width: 100%;
    min-width: 0;
  }
}
</style>
