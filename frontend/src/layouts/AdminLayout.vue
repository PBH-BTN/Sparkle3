<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconArrowLeft, IconLock, IconMenu, IconSearch } from '@arco-design/web-vue/es/icon'
import { useSessionStore } from '@/stores/session'
import { useAdminPendingBadgesStore } from '@/stores/adminPendingBadges'
import { adminCategories, adminPages } from '@/router/adminNavigation'
import { request } from '@/api/http'
import { adminApi } from '@/api/admin'
import type { PluginListResponse, PluginMenuItem, PluginSummary } from '@/api/adminTypes'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const pendingBadges = useAdminPendingBadgesStore()
const { t, locale } = useI18n()
const drawerVisible = ref(false)
const categoryNav = ref<HTMLElement>()
const sidebar = ref<HTMLElement>()
const searchSelection = ref<string>()
const moderatorPlugins = ref<{ id: string; zh: string; en: string; moderatorPage: string }[]>([])
const installedPlugins = ref<PluginSummary[]>([])

const isAdmin = computed(() => session.user?.admin === true)
const pages = computed(() => adminPages.map((page) => ({ ...page, locked: !isAdmin.value && !page.moderator })))
const categories = computed(() => adminCategories
  .map((category) => ({ ...category, locked: !(category.id === 'plugins' && moderatorPlugins.value.length) && pages.value.filter((page) => page.category === category.id).every((page) => page.locked) }))
  .filter((category) => pages.value.some((page) => page.category === category.id)))

const isPluginSubRoute = computed(() => route.path.startsWith('/admin/plugins/'))
const activePluginId = computed(() => (isPluginSubRoute.value ? String(route.params.pluginId ?? '') : ''))
const activePluginPageId = computed(() => (isPluginSubRoute.value ? String(route.params.pageId ?? '') : ''))
const activePlugin = computed(() => installedPlugins.value.find((p) => p.id === activePluginId.value))
const activePluginMenu = computed(() => {
  if (!activePlugin.value) return undefined
  return activePlugin.value.menus.find((m) => m.id === activePluginPageId.value) ?? activePlugin.value.menus[0]
})

const currentPage = computed(() => pages.value.find((page) => page.path === route.path))
const currentCategory = computed(() => {
  if (isPluginSubRoute.value) {
    return categories.value.find((category) => category.id === 'plugins')
  }
  return categories.value.find((category) => category.id === currentPage.value?.category)
})
const isPluginsCategory = computed(() => currentCategory.value?.id === 'plugins')

const items = computed(() => pages.value
  .filter((page) => page.category === currentCategory.value?.id)
  .sort((a, b) => Number(a.locked) - Number(b.locked)))

function pageBadgeCount(item: { id: string; locked: boolean }): number {
  return item.locked ? 0 : pendingBadges.pageCount(item.id)
}

function categoryBadgeCount(categoryId: string): number {
  return pendingBadges.categoryCount(pages.value.filter((page) => page.category === categoryId))
}

const openPluginSubMenus = computed(() => installedPlugins.value.map((p) => `plugin:${p.id}`))

function pluginMenuLabel(item: PluginMenuItem): string {
  return locale.value === 'zh-CN' ? item.labelZh : item.labelEn
}

function pluginMenuPath(plugin: PluginSummary, item?: PluginMenuItem): string {
  return item
    ? `/admin/plugins/${encodeURIComponent(plugin.id)}/${encodeURIComponent(item.id)}`
    : `/admin/plugins/${encodeURIComponent(plugin.id)}`
}

const searchOptions = computed(() => {
  const base = pages.value.map((page) => ({
    value: page.path,
    disabled: page.locked,
    label: `${t(`admin.organization.categories.${page.category}`)} / ${t(page.label)}`,
  }))
  if (!isAdmin.value) return base
  const pluginCategoryLabel = t('admin.organization.categories.plugins')
  const dynamic: { value: string; disabled: boolean; label: string }[] = []
  for (const plugin of installedPlugins.value) {
    if (plugin.state !== 'ENABLED' || !plugin.hasUi) continue
    if (plugin.menus.length === 0) {
      dynamic.push({
        value: pluginMenuPath(plugin),
        disabled: false,
        label: `${pluginCategoryLabel} / ${plugin.name}`,
      })
    } else {
      for (const item of plugin.menus) {
        dynamic.push({
          value: pluginMenuPath(plugin, item),
          disabled: false,
          label: `${pluginCategoryLabel} / ${plugin.name} / ${pluginMenuLabel(item)}`,
        })
      }
    }
  }
  return [...base, ...dynamic]
})

async function loadPlugins() {
  if (!isAdmin.value) {
    moderatorPlugins.value = (await request<typeof moderatorPlugins.value>('/api/ui/plugins', {}, { notifyOnError: false })
      .catch(() => [])).filter(item => !!item.moderatorPage)
    installedPlugins.value = []
    return
  }
  try {
    const res = await adminApi.plugins()
    installedPlugins.value = res.plugins ?? []
  } catch {
    // Keep existing plugin list on transient error.
  }
}

function onPluginsUpdated(event: Event) {
  const detail = (event as CustomEvent<PluginListResponse>).detail
  if (detail && Array.isArray(detail.plugins)) {
    installedPlugins.value = detail.plugins
  }
}

function navigate(path: string) {
  drawerVisible.value = false
  searchSelection.value = undefined
  void router.push(path)
}

function selectCategory(category: string) {
  if (!isAdmin.value && category === 'plugins') {
    const plugin = moderatorPlugins.value[0]
    if (plugin) navigate('/plugins/' + encodeURIComponent(plugin.id) + '/' + encodeURIComponent(plugin.moderatorPage))
    return
  }
  const available = pages.value.filter((page) => page.category === category && !page.locked)
  let remembered: string | null = null
  try { remembered = localStorage.getItem(`sparkle:admin:category:${category}`) } catch { /* Storage may be disabled. */ }
  if (category === 'plugins' && remembered && remembered.startsWith('/admin/plugins/')) {
    navigate(remembered)
    return
  }
  const destination = available.find((page) => page.path === remembered) ?? available[0]
  if (destination) navigate(destination.path)
}

function syncSidebar() {
  const selected = sidebar.value?.querySelector('.arco-menu-selected')
  if (sidebar.value && selected?.getClientRects().length) {
    const top = Math.max(88, sidebar.value.getBoundingClientRect().top)
    sidebar.value.style.maxHeight = `${Math.max(160, window.innerHeight - top - 20)}px`
    const panel = sidebar.value.getBoundingClientRect()
    const item = selected.getBoundingClientRect()
    if (item.top < panel.top) sidebar.value.scrollTop -= panel.top - item.top
    else if (item.bottom > panel.bottom) sidebar.value.scrollTop += item.bottom - panel.bottom
  }
}

let sidebarObserver: ResizeObserver | undefined
let sidebarFrame = 0
let badgeTimer: number | undefined
function scheduleSidebar() {
  cancelAnimationFrame(sidebarFrame)
  sidebarFrame = requestAnimationFrame(syncSidebar)
}
onMounted(() => {
  sidebarObserver = new ResizeObserver(scheduleSidebar)
  sidebarObserver.observe(document.body)
  if (sidebar.value) sidebarObserver.observe(sidebar.value)
  window.addEventListener('resize', scheduleSidebar)
  window.addEventListener('sparkle:plugins-updated', onPluginsUpdated)
  void loadPlugins()
  void pendingBadges.refresh()
  badgeTimer = window.setInterval(() => void pendingBadges.refresh(), 60_000)
  syncSidebar()
})
onBeforeUnmount(() => {
  sidebarObserver?.disconnect()
  cancelAnimationFrame(sidebarFrame)
  if (badgeTimer !== undefined) window.clearInterval(badgeTimer)
  window.removeEventListener('resize', scheduleSidebar)
  window.removeEventListener('sparkle:plugins-updated', onPluginsUpdated)
})

watch(isAdmin, (admin) => {
  if (admin) moderatorPlugins.value = []
  void loadPlugins()
  if (!admin) installedPlugins.value = []
})

watch(() => route.path, async (path) => {
  await nextTick()
  categoryNav.value?.querySelector('[aria-current="page"]')?.scrollIntoView({ inline: 'nearest', block: 'nearest' })
  syncSidebar()
  const cat = currentCategory.value?.id
  if (cat) {
    try { localStorage.setItem(`sparkle:admin:category:${cat}`, path) } catch { /* Navigation does not require storage. */ }
  }
}, { immediate: true })
</script>

<template>
  <div class="admin-shell">
    <header class="admin-header surface-card">
      <div class="admin-heading">
        <strong>{{ t('admin.title') }}</strong>
        <a-button type="text" @click="navigate('/')">
          <template #icon><IconArrowLeft /></template>
          {{ t('admin.backToSite') }}
        </a-button>
      </div>
      <nav ref="categoryNav" class="admin-categories" :aria-label="t('admin.organization.menu')">
        <button v-for="category in categories" :key="category.id" type="button" :disabled="category.locked"
          :class="{ active: category.id === currentCategory?.id }"
          :aria-current="category.id === currentCategory?.id ? 'page' : undefined"
          @click="selectCategory(category.id)">
          <span>{{ t(category.label) }}</span>
          <a-badge
            v-if="!category.locked && categoryBadgeCount(category.id) > 0"
            :count="categoryBadgeCount(category.id)"
            :max-count="99"
            class="nav-badge"
          />
          <IconLock v-if="category.locked" class="lock-icon" />
        </button>
      </nav>
    </header>

    <div class="admin-toolbar">
      <a-space>
        <a-button class="admin-menu-button" :aria-label="t('admin.organization.menu')" @click="drawerVisible = true">
          <template #icon><IconMenu /></template>
        </a-button>
        <a-breadcrumb>
          <a-breadcrumb-item>{{ t('admin.title') }}</a-breadcrumb-item>
          <a-breadcrumb-item v-if="currentCategory">{{ t(currentCategory.label) }}</a-breadcrumb-item>
          <a-breadcrumb-item v-if="currentPage">{{ t(currentPage.label) }}</a-breadcrumb-item>
          <template v-else-if="isPluginSubRoute">
            <a-breadcrumb-item>{{ activePlugin?.name || activePluginId }}</a-breadcrumb-item>
            <a-breadcrumb-item v-if="activePluginMenu">{{ pluginMenuLabel(activePluginMenu) }}</a-breadcrumb-item>
          </template>
        </a-breadcrumb>
      </a-space>
      <div class="admin-search"><a-select v-model="searchSelection" allow-search allow-clear
        :options="searchOptions" :placeholder="t('admin.organization.search')"
        :aria-label="t('admin.organization.search')" @change="(value) => value && navigate(String(value))">
        <template #prefix><IconSearch /></template>
      </a-select></div>
    </div>

    <div class="admin-body">
      <aside ref="sidebar" class="admin-sidebar surface-card">
        <strong class="admin-category-title">{{ currentCategory ? t(currentCategory.label) : t('admin.title') }}</strong>
        <a-menu
          :selected-keys="[route.path]"
          :default-open-keys="openPluginSubMenus"
          :auto-open="isPluginsCategory"
          @menu-item-click="navigate"
        >
          <a-menu-item v-for="item in items" :key="item.path" :disabled="item.locked">
            <span class="menu-item-row">
              <span class="menu-label">{{ t(item.label) }}</span>
              <a-badge
                v-if="pageBadgeCount(item) > 0"
                :count="pageBadgeCount(item)"
                :max-count="99"
                class="menu-badge"
              />
              <IconLock v-if="item.locked" class="lock-icon" />
            </span>
          </a-menu-item>

          <template v-if="isPluginsCategory && isAdmin">
            <a-sub-menu v-for="plugin in installedPlugins" :key="`plugin:${plugin.id}`">
              <template #title>
                <span class="plugin-submenu-title">{{ plugin.name }}</span>
              </template>
              <template v-if="plugin.state === 'ENABLED' && plugin.hasUi && plugin.menus.length > 0">
                <a-menu-item
                  v-for="menu in plugin.menus"
                  :key="pluginMenuPath(plugin, menu)"
                >
                  <span class="menu-label">{{ pluginMenuLabel(menu) }}</span>
                </a-menu-item>
              </template>
              <a-menu-item
                v-else-if="plugin.state === 'ENABLED' && plugin.hasUi"
                :key="pluginMenuPath(plugin)"
              >
                <span class="menu-label">{{ t('admin.plugins.openPage') }}</span>
              </a-menu-item>
              <a-menu-item v-else :key="`plugin-disabled:${plugin.id}`" disabled>
                <span class="menu-label">{{ t(`admin.plugins.states.${plugin.state}`) }}</span>
              </a-menu-item>
            </a-sub-menu>
          </template>
        </a-menu>
      </aside>
      <section class="admin-content">
        <router-view v-slot="{ Component }">
          <component :is="Component" :key="route.path" />
        </router-view>
      </section>
    </div>

    <a-drawer v-model:visible="drawerVisible" placement="left" :width="280" :footer="false"
      :title="t('admin.organization.menu')">
      <a-select :model-value="currentCategory?.id" :options="categories.map((category) => ({ value: category.id, label: t(category.label) }))"
        :aria-label="t('admin.organization.menu')" @change="(value) => selectCategory(String(value))" />
      <a-menu
        :selected-keys="[route.path]"
        :default-open-keys="openPluginSubMenus"
        :auto-open="isPluginsCategory"
        @menu-item-click="navigate"
      >
        <a-menu-item v-for="item in items" :key="item.path" :disabled="item.locked">
          <span class="menu-item-row">
            <span class="menu-label">{{ t(item.label) }}</span>
            <a-badge
              v-if="pageBadgeCount(item) > 0"
              :count="pageBadgeCount(item)"
              :max-count="99"
              class="menu-badge"
            />
            <IconLock v-if="item.locked" class="lock-icon" />
          </span>
        </a-menu-item>
        <template v-if="isPluginsCategory && isAdmin">
          <a-sub-menu v-for="plugin in installedPlugins" :key="`drawer-plugin:${plugin.id}`">
            <template #title>
              <span class="plugin-submenu-title">{{ plugin.name }}</span>
            </template>
            <template v-if="plugin.state === 'ENABLED' && plugin.hasUi && plugin.menus.length > 0">
              <a-menu-item
                v-for="menu in plugin.menus"
                :key="pluginMenuPath(plugin, menu)"
              >
                <span class="menu-label">{{ pluginMenuLabel(menu) }}</span>
              </a-menu-item>
            </template>
            <a-menu-item
              v-else-if="plugin.state === 'ENABLED' && plugin.hasUi"
              :key="pluginMenuPath(plugin)"
            >
              <span class="menu-label">{{ t('admin.plugins.openPage') }}</span>
            </a-menu-item>
            <a-menu-item v-else :key="`drawer-plugin-disabled:${plugin.id}`" disabled>
              <span class="menu-label">{{ t(`admin.plugins.states.${plugin.state}`) }}</span>
            </a-menu-item>
          </a-sub-menu>
        </template>
      </a-menu>
    </a-drawer>
  </div>
</template>

<style scoped>
.admin-shell, .admin-content { width: 100%; min-width: 0; }
.admin-shell { display: flex; flex-direction: column; gap: 16px; }
.admin-header { padding: 12px 16px 0; }
.admin-heading, .admin-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.admin-heading strong { font-size: 17px; }
.admin-categories { display: flex; gap: 6px; margin-top: 10px; padding-bottom: 8px; overflow-x: auto; }
.admin-categories button { display: inline-flex; align-items: center; gap: 6px; flex-shrink: 0; padding: 8px 15px; border: 0; border-radius: var(--app-radius); color: var(--color-text-2); background: transparent; font: inherit; cursor: pointer; }
.admin-categories button:hover { background: var(--color-fill-2); }
.admin-categories button.active { color: rgb(var(--primary-6)); background: var(--color-primary-light-1); font-weight: 600; }
.admin-categories button:focus-visible { outline: 2px solid rgb(var(--primary-6)); outline-offset: -2px; }
.admin-search { width: 280px; flex: 0 0 280px; }
.admin-toolbar > :first-child { min-width: 0; }
.admin-body { display: grid; grid-template-columns: 224px minmax(0, 1fr); gap: 20px; align-items: start; }
.admin-sidebar { position: sticky; top: 88px; max-height: calc(100dvh - 108px); padding: 12px 8px; overflow-y: auto; }
.admin-category-title { display: block; padding: 8px 12px 14px; font-size: 15px; }
.admin-sidebar :deep(.arco-menu-inner) { padding: 0; }
.admin-sidebar :deep(.arco-menu-item) { height: auto; min-height: 40px; padding-block: 10px; line-height: 1.5; white-space: normal; }
.admin-sidebar :deep(.arco-menu-item-inner) { white-space: normal; overflow: visible; text-overflow: clip; }
.admin-sidebar :deep(.arco-menu-inline-header) { height: auto; min-height: 40px; padding-block: 8px; line-height: 1.4; white-space: normal; }
.plugin-submenu-title { font-weight: 600; word-break: break-word; }
.admin-categories button:disabled { color: var(--color-text-4); cursor: not-allowed; }
.admin-categories button:disabled:hover { background: transparent; }
.lock-icon { margin-left: 4px; font-size: 12px; vertical-align: -1px; }
.menu-item-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; width: 100%; }
.menu-label { flex: 1; min-width: 0; }
.nav-badge, .menu-badge { flex-shrink: 0; line-height: 1; }
.admin-menu-button { display: none; }
@media (max-width: 980px) {
  .admin-body { grid-template-columns: 1fr; }
  .admin-sidebar { display: none; }
  .admin-menu-button { display: inline-flex; }
}
@media (max-width: 720px) {
  .admin-toolbar { flex-wrap: wrap; }
  .admin-search { width: 100%; flex-basis: 100%; }
  .admin-categories button { padding: 8px 12px; }
  .admin-toolbar :deep(.arco-breadcrumb) { font-size: 12px; }
}
</style>
