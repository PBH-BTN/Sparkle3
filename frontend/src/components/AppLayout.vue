<script setup lang="ts">
import {
  computed,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
  type Component,
} from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Message } from '@arco-design/web-vue'
import {
  IconApps,
  IconBrush,
  IconBug,
  IconDashboard,
  IconDown,
  IconEmail,
  IconFile,
  IconFire,
  IconHome,
  IconLink,
  IconList,
  IconMenu,
  IconSearch,
  IconCode,
  IconSwap,
  IconTrophy,
  IconUser,
} from '@arco-design/web-vue/es/icon'
import ThemeSwitcher from './ThemeSwitcher.vue'
import LanguageSwitcher from './LanguageSwitcher.vue'
import AppFooter from './AppFooter.vue'
import { useSessionStore } from '@/stores/session'
import { uiApi } from '@/api'
import type { DailyTraffic } from '@/api/types'
import { errorMessage, useFormatters } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const { t, locale } = useI18n()
const { formatBytes, formatHours, formatRank } = useFormatters()
const mobileMenuOpen = ref(false)
const unreadMessages = ref(0)
const exitingImpersonation = ref(false)
let unreadTimer: number | undefined

const navigationIcons: Record<string, Component> = {
  home: IconHome,
  apps: IconApps,
  ban: IconBug,
  search: IconSearch,
  swarm: IconList,
  rules: IconCode,
  ranking: IconTrophy,
  link: IconLink,
  file: IconFile,
  dashboard: IconDashboard,
  palette: IconBrush,
}

const navItems = computed(() => [
  {
    id: 'builtin-ip-query',
    href: '/ip-query',
    openInNewTab: false,
    label: t('nav.ipQuery'),
    icon: IconSearch,
  },
  ...session.navigation.map((item) => ({
    id: item.id,
    href: item.href,
    openInNewTab: item.openInNewTab,
    label:
      locale.value.startsWith('en')
        ? item.labelEn || item.labelZh
        : item.labelZh || item.labelEn,
    icon: navigationIcons[item.icon] ?? IconLink,
  })),
].filter(
  (item, index, items) =>
    items.findIndex((candidate) => candidate.href === item.href) === index,
))

const selectedKey = computed(() => {
  return (
    navItems.value.find(
      (item) =>
        item.href.startsWith('/') &&
        (route.path === item.href || route.path.startsWith(`${item.href}/`)),
    )?.id ?? ''
  )
})

const trafficWindowDays = computed(() => Math.min(90, Math.max(1, session.traffic?.windowDays ?? 7)))
const rankingEnabled = computed(() => !!session.traffic && session.navigation.some(item => item.id === 'builtin-ranking'))
watch([() => session.user?.id, rankingEnabled, () => route.name === 'ranking'],
  ([userId, enabled, onRankingPage], previous, onCleanup) => {
    if (!enabled || userId !== previous[0]) session.trafficRank = null
    // On the leaderboard, use the exact snapshot displayed in the personal card.
    if (!userId || !enabled || onRankingPage) return
    let active = true
    async function refreshRank() {
      try {
        const { rank } = await uiApi.trafficRank()
        if (active) session.trafficRank = rank
      } catch {
        if (active) session.trafficRank = null
      }
    }
    void refreshRank()
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible') void refreshRank()
    }, 300_000)
    onCleanup(() => {
      active = false
      window.clearInterval(timer)
    })
  }, { immediate: true })

const trafficRecords = ref<DailyTraffic[] | null>(null)
const trafficMetrics = [
  { key: 'upload', label: 'ranking.sentSelf' },
  { key: 'download', label: 'ranking.receivedSelf' },
  { key: 'uploadAck', label: 'ranking.sentAck' },
  { key: 'downloadAck', label: 'ranking.receivedAck' },
  { key: 'seeding', label: 'career.seeding', duration: true },
  { key: 'downloading', label: 'career.downloading', duration: true },
]
const trafficTotals = computed(() => {
  const records = trafficRecords.value
  if (!records) return null
  return trafficMetrics.map(({ key, label, duration }) => ({
    key,
    label,
    value: duration
      ? formatHours(records.reduce((sum, row) => sum + Number(row.metrics[key] ?? '0'), 0))
      : formatBytes(records.reduce((sum, row) => sum + BigInt(row.metrics[key] ?? '0'), 0n)),
  }))
})

watch([() => session.user?.id, trafficWindowDays], ([userId, windowDays], _, onCleanup) => {
  trafficRecords.value = null
  if (!userId) return
  let active = true
  let loading = false
  async function refreshTraffic() {
    if (loading) return
    loading = true
    try {
      const { records } = await uiApi.dailyTraffic(1, windowDays)
      if (!active || session.user?.id !== userId) return
      const date = new Date()
      const today = date.toISOString().slice(0, 10)
      date.setUTCDate(date.getUTCDate() - (windowDays - 1))
      const firstDay = date.toISOString().slice(0, 10)
      trafficRecords.value = records.filter(({ day }) => day >= firstDay && day <= today)
    } catch {
      // Keep the last successful totals while the next refresh retries.
    } finally {
      loading = false
    }
  }
  void refreshTraffic()
  const timer = window.setInterval(() => {
    if (document.visibilityState === 'visible') void refreshTraffic()
  }, 60_000)
  onCleanup(() => {
    active = false
    window.clearInterval(timer)
  })
}, { immediate: true })

function navigate(id: string) {
  mobileMenuOpen.value = false
  const item = navItems.value.find((candidate) => candidate.id === id)
  if (!item) {
    router.push(id)
    return
  }
  const internal = item.href.startsWith('/')
  if (item.openInNewTab) {
    window.open(item.href, '_blank', 'noopener,noreferrer')
    return
  }
  if (internal) {
    router.push(item.href)
  } else {
    window.location.assign(item.href)
  }
}

async function stopImpersonation() {
  if (exitingImpersonation.value) return
  exitingImpersonation.value = true
  try {
    await uiApi.stopImpersonation()
    Message.success(t('impersonation.switchedBack'))
    window.location.assign('/')
  } catch (error) {
    Message.error(errorMessage(error, t('common.requestFailed')))
  } finally {
    exitingImpersonation.value = false
  }
}

async function refreshUnread() {
  try {
    unreadMessages.value = (await uiApi.unreadMessageCount()).count
  } catch {
    // The next poll or inbox visit retries without blocking navigation.
  }
}

watch(
  () => route.fullPath,
  () => {
    refreshUnread()
  },
)

onMounted(() => {
  refreshUnread()
  window.addEventListener('sparkle:messages-changed', refreshUnread)
  unreadTimer = window.setInterval(() => {
    if (document.visibilityState === 'visible') {
      refreshUnread()
    }
  }, 60_000)
})

onBeforeUnmount(() => {
  window.clearInterval(unreadTimer)
  window.removeEventListener('sparkle:messages-changed', refreshUnread)
})
</script>

<template>
  <a-layout class="app-layout">
    <a-layout-header class="app-header">
      <div class="app-header-inner">
        <button class="brand-button" type="button" @click="navigate('/')">
          <span class="brand-mark"><IconFire /></span>
          <span class="brand-copy">
            <strong>{{ t('app.shortName') }}</strong>
            <small>Threat Intelligence Network</small>
          </span>
        </button>

        <nav class="desktop-navigation">
          <a-menu
            mode="horizontal"
            :selected-keys="[selectedKey]"
            :ellipsis="true"
            @menu-item-click="navigate"
          >
            <a-menu-item v-for="item in navItems" :key="item.id">
              <template #icon><component :is="item.icon" /></template>
              {{ item.label }}
            </a-menu-item>
          </a-menu>
        </nav>

        <div class="header-actions">
          <ThemeSwitcher />
          <LanguageSwitcher />
          <a-badge :count="unreadMessages" :max-count="99" :offset="[-4, 4]">
            <a-button
              class="inbox-trigger"
              type="text"
              :aria-label="t('inbox.open')"
              @click="navigate('/user/inbox')"
            >
              <template #icon><IconEmail /></template>
            </a-button>
          </a-badge>
          <a-dropdown trigger="click" popup-container=".app-header">
            <button class="user-trigger" type="button">
              <a-avatar :size="32" :image-url="session.user?.avatarUrl">
                <IconUser />
              </a-avatar>
              <span class="user-name">{{ session.user?.nickname }}</span>
              <IconDown class="user-chevron" />
            </button>
            <template #content>
              <a-doption @click="navigate('/user/profile')">
                <template #icon><IconUser /></template>
                {{ t('nav.profile') }}
              </a-doption>
              <a-doption @click="navigate('/user/points')">
                <template #icon><IconFire /></template>
                {{ t('nav.points') }}
              </a-doption>
              <a-doption @click="navigate('/user/traffic')">
                <template #icon><IconDashboard /></template>
                {{ t('traffic.title') }}
              </a-doption>
              <a-doption @click="navigate('/user/submissions')">
                <template #icon><IconList /></template>
                {{ t('nav.submissions') }}
              </a-doption>
              <a-doption
                v-if="session.user?.admin || session.user?.moderator"
                @click="navigate(session.user?.admin ? '/admin/dashboard' : '/admin/tasks')"
              >
                <template #icon><IconDashboard /></template>
                {{ t('admin.title') }}
              </a-doption>
              <a-doption
                v-if="session.impersonation?.active"
                @click="stopImpersonation"
              >
                <template #icon><IconSwap /></template>
                {{ t('impersonation.switchBack') }}
              </a-doption>
            </template>
          </a-dropdown>
          <a-button class="mobile-menu-button" type="text" @click="mobileMenuOpen = true">
            <template #icon><IconMenu /></template>
          </a-button>
        </div>
      </div>
    </a-layout-header>

    <div v-if="session.impersonation?.active" class="impersonation-strip">
      <div class="impersonation-strip-inner">
        <span>
          {{
            t('impersonation.banner', {
              name: session.user?.nickname || session.user?.id || '',
              uid: session.user?.id || '',
              admin: session.impersonation.originalNickname || session.impersonation.originalUserId,
            })
          }}
        </span>
        <a-button
          size="small"
          type="primary"
          status="warning"
          :loading="exitingImpersonation"
          @click="stopImpersonation"
        >
          <template #icon><IconSwap /></template>
          {{ t('impersonation.switchBack') }}
        </a-button>
      </div>
    </div>

    <div v-if="trafficTotals" class="traffic-strip">
      <div class="traffic-strip-inner">
        <span class="traffic-strip-title">
          {{ t('home.trafficWindow', { days: trafficWindowDays }) }}
          <RouterLink v-if="rankingEnabled && session.trafficRank != null" class="traffic-rank" :to="{ name: 'ranking' }">
            {{ t('ranking.rank') }} {{ formatRank(session.trafficRank, '#') }}
          </RouterLink>
        </span>
        <span v-for="metric in trafficTotals" :key="metric.key" class="traffic-item">
          <span class="traffic-label">{{ t(metric.label) }}</span>
          <strong>{{ metric.value }}</strong>
        </span>
      </div>
    </div>

    <a-layout-content class="app-content">
      <main class="page-container">
        <slot />
      </main>
    </a-layout-content>

    <AppFooter />

    <a-drawer
      v-model:visible="mobileMenuOpen"
      placement="right"
      :width="280"
      :footer="false"
      unmount-on-close
    >
      <template #title>
        <span class="brand-mark brand-mark--small"><IconFire /></span>
        {{ t('app.shortName') }}
      </template>
      <a-menu mode="vertical" :selected-keys="[selectedKey]" @menu-item-click="navigate">
        <a-menu-item v-for="item in navItems" :key="item.id">
          <template #icon><component :is="item.icon" /></template>
          {{ item.label }}
        </a-menu-item>
        <a-menu-item key="/user/profile">
          <template #icon><IconUser /></template>
          {{ t('nav.profile') }}
        </a-menu-item>
        <a-menu-item key="/user/points">
          <template #icon><IconFire /></template>
          {{ t('nav.points') }}
        </a-menu-item>
        <a-menu-item key="/user/traffic">
          <template #icon><IconDashboard /></template>
          {{ t('traffic.title') }}
        </a-menu-item>
        <a-menu-item key="/user/submissions">
          <template #icon><IconList /></template>
          {{ t('nav.submissions') }}
        </a-menu-item>
        <a-menu-item key="/user/inbox">
          <template #icon><IconEmail /></template>
          {{ t('inbox.open') }}
        </a-menu-item>
      </a-menu>
    </a-drawer>
  </a-layout>
</template>

<style scoped>
.app-layout {
  min-height: 100vh;
}

.app-header {
  position: sticky;
  top: 0;
  z-index: 100;
  height: 64px;
  padding: 0;
  background: var(--color-bg-2);
  border-bottom: 1px solid var(--color-border-2);
  box-shadow: 0 1px 2px rgb(0 0 0 / 3%);
}

.app-header-inner,
.traffic-strip-inner,
.page-container {
  width: min(1440px, calc(100% - 40px));
  margin: 0 auto;
}

.app-header-inner {
  display: flex;
  align-items: center;
  height: 100%;
  gap: 16px;
}

.brand-button {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 10px;
  padding: 0;
  color: var(--color-text-1);
  text-align: left;
  background: none;
  border: 0;
  cursor: pointer;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  color: white;
  font-size: 19px;
  background: rgb(var(--primary-6));
  border-radius: var(--app-radius);
}

.brand-mark--small {
  width: 28px;
  height: 28px;
  margin-right: 8px;
  font-size: 15px;
}

.brand-copy {
  display: flex;
  flex-direction: column;
  line-height: 1.15;
}

.brand-copy strong {
  font-size: 15px;
}

.brand-copy small {
  margin-top: 3px;
  color: var(--color-text-3);
  font-size: 10px;
  font-weight: 500;
  letter-spacing: 0.02em;
}

.desktop-navigation {
  flex: 1 1 auto;
  min-width: 0;
}

.desktop-navigation :deep(.arco-menu-horizontal) {
  background: transparent;
  border-bottom: 0;
}

.desktop-navigation :deep(.arco-menu-inner) {
  padding: 14px 0;
}

.desktop-navigation :deep(.arco-menu-item) {
  padding: 0 8px;
}

.desktop-navigation :deep(.arco-menu-item .arco-menu-icon) {
  margin-right: 6px;
}

.header-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 4px 8px;
  color: var(--color-text-1);
  background: transparent;
  border: 0;
  border-radius: var(--app-radius);
  cursor: pointer;
  transition: background-color 0.2s;
}

.inbox-trigger {
  color: var(--color-text-2);
  font-size: 18px;
}

.user-trigger:hover {
  background: var(--color-fill-2);
}

.user-name {
  max-width: 108px;
  overflow: hidden;
  font-weight: 500;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-chevron {
  color: var(--color-text-3);
  font-size: 12px;
}

.mobile-menu-button {
  display: none;
}

.impersonation-strip {
  background: var(--color-warning-light-1);
  border-bottom: 1px solid var(--color-warning-light-3);
}

.impersonation-strip-inner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  max-width: 1440px;
  margin: 0 auto;
  padding: 8px 24px;
  color: var(--color-text-1);
  font-size: 13px;
  font-weight: 500;
}

.traffic-strip {
  background: var(--color-primary-light-1);
  border-bottom: 1px solid var(--color-border-2);
}

.traffic-strip-inner {
  display: flex;
  align-items: center;
  gap: 32px;
  min-height: 38px;
  overflow-x: auto;
  color: var(--color-text-2);
  font-size: 12px;
  white-space: nowrap;
}

.traffic-strip-title {
  color: rgb(var(--primary-6));
  font-weight: 600;
}

.traffic-rank {
  margin-inline-start: 12px;
  color: inherit;
}

.traffic-rank:hover,
.traffic-rank:focus-visible {
  text-decoration: underline;
}

.traffic-item {
  display: inline-flex;
  align-items: center;
  gap: 7px;
}

.traffic-label {
  color: var(--color-text-3);
}

.app-content {
  background: var(--color-fill-2);
}

.page-container {
  min-height: calc(100vh - 190px);
  padding: 24px 0 48px;
}

@media (max-width: 1180px) {
  .desktop-navigation {
    display: none;
  }

  .header-actions {
    margin-left: auto;
  }

  .mobile-menu-button {
    display: inline-flex;
  }
}

@media (max-width: 720px) {
  .app-header-inner,
  .traffic-strip-inner,
  .page-container {
    width: min(100% - 24px, 1440px);
  }

  .brand-copy small,
  .user-name,
  .user-chevron {
    display: none;
  }

  .traffic-strip-inner {
    gap: 20px;
  }

}
@media (max-width: 480px) {
  .brand-copy { display: none; }
  .app-header-inner { gap: 8px; }
  .header-actions { gap: 4px; }
  .user-trigger { padding: 4px; }
}
</style>
