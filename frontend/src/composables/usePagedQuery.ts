import { computed, ref, shallowRef } from 'vue'
import type { TableColumnData } from '@arco-design/web-vue'
import { peerQueryError } from '@/api/http'
import type { PageResponse } from '@/api/types'

interface PageParameters {
  page: number
  size: number
  sortBy: string
  sortOrder: 'asc' | 'desc'
}

interface PagedQueryOptions {
  pageSize?: number
  sortBy: string
  sortOrder?: 'asc' | 'desc'
}

export function usePagedQuery<T, Q extends Record<string, unknown>>(
  fetcher: (query: Q & PageParameters) => Promise<PageResponse<T, Q>>,
  buildQuery: () => Q,
  options: PagedQueryOptions,
) {
  const records = ref<T[]>([])
  const loading = ref(false)
  const failure = ref('')
  const page = ref(1)
  const pageSize = ref(options.pageSize ?? 20)
  const total = ref(0)
  const pages = ref(0)
  // Clearing a column restores the server default without marking a header as selected.
  const tableSort = shallowRef<{ dataIndex: string; direction: 'ascend' | 'descend' }>()
  const sortBy = computed(() => tableSort.value?.dataIndex ?? options.sortBy)
  const sortOrder = computed(() => {
    if (!tableSort.value) return options.sortOrder ?? 'desc'
    return tableSort.value.direction === 'ascend' ? 'asc' : 'desc'
  })

  const appliedQuery = shallowRef<(Q & Pick<PageParameters, 'sortBy' | 'sortOrder'>) | null>(null)

  const canExport = ref(false)
  // Only a new search reads the form. Navigation and retry reuse the submitted values.
  let filters: Q
  let explicitSearch = false
  let sequence = 0

  async function run() {
    const request = ++sequence
    loading.value = true
    failure.value = ''
    canExport.value = false
    try {
      const query = { ...filters, sortBy: sortBy.value, sortOrder: sortOrder.value }
      const result = await fetcher({ ...query, page: page.value, size: pageSize.value })
      if (request !== sequence) return
      if (result.appliedFilters) filters = { ...filters, ...result.appliedFilters }
      appliedQuery.value = { ...query, ...result.appliedFilters }
      canExport.value = explicitSearch
      records.value = result.records
      total.value = result.total
      pages.value = result.pages
      page.value = result.current || page.value
      if (result.size > 0) {
        pageSize.value = result.size
      }
    } catch (error) {
      if (request !== sequence) return
      appliedQuery.value = null
      records.value = []
      total.value = 0
      pages.value = 0
      failure.value = peerQueryError(error)
    } finally {
      if (request === sequence) loading.value = false
    }
  }

  async function search(manual = false) {
    filters = buildQuery()
    explicitSearch = manual
    page.value = 1
    await run()
  }

  async function submitSearch() {
    await search(true)
  }

  async function changePage(nextPage: number) {
    page.value = nextPage
    await run()
  }

  async function changePageSize(nextSize: number) {
    pageSize.value = nextSize
    page.value = 1
    await run()
  }

  function sortableColumn(dataIndex: string): Pick<TableColumnData, 'dataIndex' | 'sortable'> {
    return {
      dataIndex,
      sortable: {
        sorter: true,
        sortDirections: ['ascend', 'descend'],
        sortOrder: tableSort.value?.dataIndex === dataIndex ? tableSort.value.direction : '',
      },
    }
  }

  async function changeSort(dataIndex: string, direction: string) {
    tableSort.value = direction === 'ascend' || direction === 'descend' ? { dataIndex, direction } : undefined
    page.value = 1
    await run()
  }

  return {
    records,
    appliedQuery,
    canExport,
    submitSearch,
    loading,
    failure,
    page,
    pageSize,
    total,
    pages,
    sortBy,
    sortOrder,
    sortableColumn,
    retry: run,
    search,
    changePage,
    changePageSize,
    changeSort,
  }
}
