import {
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  toValue,
  watch,
  type MaybeRefOrGetter,
  type Ref,
} from 'vue'

export function useStickyTableColumn(
  containerRef: Ref<HTMLElement | null>,
  deps?: MaybeRefOrGetter<unknown>,
  cellClass = 'sticky-left-col',
) {
  const stuck = ref(false)
  let scrollEl: HTMLElement | null = null
  let resizeObserver: ResizeObserver | null = null

  function measureThreshold(container: HTMLElement): number {
    const headerCell = container.querySelector<HTMLElement>(`thead th.${cellClass}`)
    if (!headerCell) return 0
    let width = 0
    let sibling = headerCell.previousElementSibling as HTMLElement | null
    while (sibling) {
      width += sibling.getBoundingClientRect().width
      sibling = sibling.previousElementSibling as HTMLElement | null
    }
    return width
  }

  function updateStuck() {
    const container = containerRef.value
    if (!container || !scrollEl) {
      stuck.value = false
      return
    }
    const threshold = measureThreshold(container)
    stuck.value = threshold > 0 && scrollEl.scrollLeft > threshold + 0.5
  }

  function detach() {
    if (scrollEl) {
      scrollEl.removeEventListener('scroll', updateStuck)
      scrollEl = null
    }
    if (resizeObserver) {
      resizeObserver.disconnect()
      resizeObserver = null
    }
  }

  async function attach() {
    await nextTick()
    detach()
    const container = containerRef.value
    if (!container) {
      stuck.value = false
      return
    }
    scrollEl = container.querySelector<HTMLElement>('.arco-table-content-scroll-x, .arco-table-body')
    if (!scrollEl) {
      stuck.value = false
      return
    }
    scrollEl.addEventListener('scroll', updateStuck, { passive: true })
    if (typeof ResizeObserver !== 'undefined') {
      resizeObserver = new ResizeObserver(updateStuck)
      resizeObserver.observe(scrollEl)
      const tableEl = scrollEl.querySelector<HTMLElement>('table')
      if (tableEl) resizeObserver.observe(tableEl)
    }
    updateStuck()
  }

  onMounted(() => {
    void attach()
  })

  watch(
    () => [containerRef.value, deps !== undefined ? toValue(deps) : null] as const,
    () => {
      void attach()
    },
  )

  onBeforeUnmount(detach)

  return { stuck }
}
