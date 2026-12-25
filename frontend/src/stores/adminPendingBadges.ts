import { ref } from 'vue'
import { defineStore } from 'pinia'
import { adminApi } from '@/api/admin'

export const useAdminPendingBadgesStore = defineStore('adminPendingBadges', () => {
  const badges = ref<Record<string, number>>({})
  const pages = ref<Record<string, number>>({})
  let inFlight: Promise<void> | null = null

  async function refresh() {
    if (inFlight) return inFlight
    inFlight = (async () => {
      try {
        const res = await adminApi.pendingBadges()
        badges.value = res.badges ?? {}
        pages.value = res.pages ?? {}
      } catch {
        // Keep existing badge counts on transient network errors.
      } finally {
        inFlight = null
      }
    })()
    return inFlight
  }

  function clear() {
    badges.value = {}
    pages.value = {}
  }

  function badgeCount(key: string): number {
    return badges.value[key] ?? 0
  }

  function pageCount(pageId: string): number {
    return pages.value[pageId] ?? 0
  }

  function categoryCount(categoryPages: ReadonlyArray<{ id: string; locked: boolean }>): number {
    let total = 0
    for (const page of categoryPages) {
      if (!page.locked) {
        total += pages.value[page.id] ?? 0
      }
    }
    return total
  }

  return {
    badges,
    pages,
    refresh,
    clear,
    badgeCount,
    pageCount,
    categoryCount,
  }
})
