import { reactive, watch } from 'vue'
import { useRoute, useRouter, type LocationQuery, type LocationQueryRaw } from 'vue-router'

export const DOCUMENT_PAGE_SIZES = [10, 20, 50, 100] as const

export type DocumentQueryScalar = string | number | boolean

export type DocumentSortOrder = '' | 'asc' | 'desc'

export interface TableSortChange {
  prop?: string | null
  order?: 'ascending' | 'descending' | null
}

export function sortDefault(
  sortField: string,
  sortOrder: DocumentSortOrder,
): { prop: string; order: 'ascending' | 'descending' } | undefined {
  if (!sortField || !sortOrder) return undefined
  return { prop: sortField, order: sortOrder === 'asc' ? 'ascending' : 'descending' }
}

export interface DocumentQueryOptions<
  C extends Record<string, DocumentQueryScalar> = Record<string, DocumentQueryScalar>,
> {
  /** 业务自定义筛选默认值，key 即查询参数名 */
  defaults?: C
  /** 默认时间维度字段，如 createdAt */
  defaultTimeField?: string
  /** 默认每页条数，默认 20 */
  defaultSize?: number
}

export interface DocumentQueryBaseState {
  page: number
  size: number
  keyword: string
  status: string
  timeField: string
  dateRange: [string, string] | null
  sortField: string
  sortOrder: DocumentSortOrder
}

export type DocumentQueryState<C extends Record<string, DocumentQueryScalar>> = DocumentQueryBaseState & C

export interface BuildQueryParamsOptions {
  /** 是否包含 page/size；导出接口传 false */
  includePaging?: boolean
  /** 列表默认不查总数；点击总数占位符时传 true */
  withTotal?: boolean
}

function readString(value: unknown): string {
  if (Array.isArray(value)) return readString(value[0])
  return typeof value === 'string' ? value : ''
}

function isPresent(value: unknown): boolean {
  return value !== '' && value !== null && value !== undefined && value !== false
}

export function useDocumentQuery<
  C extends Record<string, DocumentQueryScalar> = Record<string, never>,
>(options: DocumentQueryOptions<C> = {}) {
  const route = useRoute()
  const router = useRouter()
  const defaults = (options.defaults ?? {}) as C
  const customKeys = Object.keys(defaults) as Array<keyof C & string>
  const defaultTimeField = options.defaultTimeField ?? ''
  const requestedSize = options.defaultSize ?? 20
  const defaultSize = (DOCUMENT_PAGE_SIZES as readonly number[]).includes(requestedSize) ? requestedSize : 20

  const query = reactive({
    page: 1,
    size: defaultSize,
    keyword: '',
    status: '',
    timeField: defaultTimeField,
    dateRange: null as [string, string] | null,
    sortField: '',
    sortOrder: '' as DocumentSortOrder,
    ...defaults,
  }) as unknown as DocumentQueryState<C>

  const bag = query as unknown as Record<string, DocumentQueryScalar>

  function hydrate(source: LocationQuery) {
    const page = Number.parseInt(readString(source.page), 10)
    const nextPage = Number.isFinite(page) && page >= 1 ? page : 1
    if (query.page !== nextPage) query.page = nextPage

    const size = Number.parseInt(readString(source.size), 10)
    const nextSize = (DOCUMENT_PAGE_SIZES as readonly number[]).includes(size) ? size : defaultSize
    if (query.size !== nextSize) query.size = nextSize

    const nextKeyword = readString(source.keyword)
    if (query.keyword.trim() !== nextKeyword) query.keyword = nextKeyword
    const nextStatus = readString(source.status)
    if (query.status !== nextStatus) query.status = nextStatus
    const nextTimeField = readString(source.timeField) || defaultTimeField
    if (query.timeField !== nextTimeField) query.timeField = nextTimeField

    const startDate = readString(source.startDate)
    const endDate = readString(source.endDate)
    const currentRange = query.dateRange
    if (!startDate || !endDate) {
      if (currentRange !== null) query.dateRange = null
    } else if (!currentRange || currentRange[0] !== startDate || currentRange[1] !== endDate) {
      query.dateRange = [startDate, endDate]
    }

    const rawSortOrder = readString(source.sortOrder)
    const nextSortOrder: DocumentSortOrder = rawSortOrder === 'asc' || rawSortOrder === 'desc' ? rawSortOrder : ''
    const nextSortField = nextSortOrder ? readString(source.sortField) : ''
    if (query.sortField !== nextSortField) query.sortField = nextSortField
    if (query.sortOrder !== nextSortOrder) query.sortOrder = nextSortOrder

    for (const key of customKeys) {
      const fallback = defaults[key]
      const raw = readString(source[key])
      let next: DocumentQueryScalar
      if (!raw) {
        next = fallback
      } else if (typeof fallback === 'boolean') {
        next = raw === 'true'
      } else if (typeof fallback === 'number') {
        const parsed = Number(raw)
        next = Number.isFinite(parsed) ? parsed : fallback
      } else {
        next = raw
      }
      if (bag[key] !== next) bag[key] = next
    }
  }

  function buildRouteQuery(): LocationQueryRaw {
    const next: LocationQueryRaw = { ...route.query }
    const managed = [
      'page', 'size', 'keyword', 'status', 'timeField', 'startDate', 'endDate',
      'sortField', 'sortOrder', ...customKeys,
    ]
    for (const key of managed) delete next[key]

    next.page = String(query.page)
    next.size = String(query.size)
    const keyword = query.keyword.trim()
    if (keyword) next.keyword = keyword
    if (query.status) next.status = query.status
    if (query.timeField) next.timeField = query.timeField
    if (query.dateRange) {
      if (query.dateRange[0]) next.startDate = query.dateRange[0]
      if (query.dateRange[1]) next.endDate = query.dateRange[1]
    }
    if (query.sortField && query.sortOrder) {
      next.sortField = query.sortField
      next.sortOrder = query.sortOrder
    }
    for (const key of customKeys) {
      const value = bag[key]
      if (isPresent(value)) next[key] = String(value)
    }
    return next
  }

  function buildQueryParams({
    includePaging = true,
    withTotal = false,
  }: BuildQueryParamsOptions = {}): URLSearchParams {
    const params = new URLSearchParams()
    if (includePaging) {
      params.set('page', String(query.page))
      params.set('size', String(query.size))
      params.set('withTotal', withTotal ? 'true' : 'false')
    }
    const keyword = query.keyword.trim()
    if (keyword) params.set('keyword', keyword)
    if (query.status) params.set('status', query.status)
    if (query.timeField) params.set('timeField', query.timeField)
    if (query.dateRange) {
      if (query.dateRange[0]) params.set('startDate', query.dateRange[0])
      if (query.dateRange[1]) params.set('endDate', query.dateRange[1])
    }
    if (query.sortField && query.sortOrder) {
      params.set('sortField', query.sortField)
      params.set('sortOrder', query.sortOrder)
    }
    for (const key of customKeys) {
      const value = bag[key]
      if (isPresent(value)) params.set(key, String(value))
    }
    return params
  }

  let pendingFullPath = ''

  async function syncUrl(): Promise<void> {
    const nextQuery = buildRouteQuery()
    const target = router.resolve({ path: route.path, query: nextQuery })
    if (target.fullPath === route.fullPath || target.fullPath === pendingFullPath) return
    pendingFullPath = target.fullPath
    try {
      await router.replace({ path: route.path, query: nextQuery })
    } finally {
      if (pendingFullPath === target.fullPath) pendingFullPath = ''
    }
  }

  hydrate(route.query)

  watch(
    () => [query.page, query.size] as const,
    () => {
      void syncUrl()
    },
  )

  watch(
    () => route.query,
    (next) => hydrate(next),
    { deep: true },
  )

  async function search(): Promise<void> {
    query.page = 1
    await syncUrl()
  }

  async function reset(): Promise<void> {
    query.page = 1
    query.size = defaultSize
    query.keyword = ''
    query.status = ''
    query.timeField = defaultTimeField
    query.dateRange = null
    query.sortField = ''
    query.sortOrder = ''
    for (const key of customKeys) bag[key] = defaults[key]
    await syncUrl()
  }

  async function setSort(prop: string | null | undefined, order: 'ascending' | 'descending' | null): Promise<void> {
    if (!prop || !order) {
      query.sortField = ''
      query.sortOrder = ''
    } else {
      query.sortField = prop
      query.sortOrder = order === 'ascending' ? 'asc' : 'desc'
    }
    query.page = 1
    await syncUrl()
  }

  function buildCountParams(): URLSearchParams {
    const params = buildQueryParams({ withTotal: true })
    params.set('page', '1')
    params.set('size', '1')
    return params
  }

  return { query, search, reset, buildQueryParams, buildCountParams, syncUrl, setSort }
}
