import { describe, expect, it } from 'vitest'
import { defineComponent, h, nextTick } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { useDocumentQuery, type DocumentQueryState } from './useDocumentQuery'

async function setup(initialUrl: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/list', component: { template: '<div />' } }],
  })
  await router.push(initialUrl)
  await router.isReady()

  let state!: ReturnType<typeof useDocumentQuery<{ overdueOnly: boolean; direction: string; limit: number }>>
  const Comp = defineComponent({
    setup() {
      state = useDocumentQuery({
        defaultTimeField: 'createdAt',
        defaultSize: 20,
        defaults: { overdueOnly: false, direction: '', limit: 5 },
      })
      return () => h('div')
    },
  })
  mount(Comp, { global: { plugins: [router] } })
  return { router, state }
}

describe('useDocumentQuery', () => {
  it('restores filters, paging and custom types from route query', async () => {
    const { state } = await setup(
      '/list?page=2&size=50&keyword=%E8%AE%A2%E5%8D%95&status=PAID&timeField=createdAt&startDate=2026-12-01&endDate=2026-12-25&overdueOnly=true&direction=OUT&store=1101',
    )
    const query = state.query as DocumentQueryState<{ overdueOnly: boolean; direction: string; limit: number }>
    expect(query.page).toBe(2)
    expect(query.size).toBe(50)
    expect(query.keyword).toBe('订单')
    expect(query.status).toBe('PAID')
    expect(query.timeField).toBe('createdAt')
    expect(query.dateRange).toEqual(['2026-12-01', '2026-12-25'])
    expect(query.overdueOnly).toBe(true)
    expect(query.direction).toBe('OUT')
    expect(query.limit).toBe(5)

    const params = state.buildQueryParams()
    expect(params.get('page')).toBe('2')
    expect(params.get('keyword')).toBe('订单')
    expect(params.get('overdueOnly')).toBe('true')
    expect(params.get('limit')).toBe('5')
    expect(params.has('store')).toBe(false)

    const exportParams = state.buildQueryParams({ includePaging: false })
    expect(exportParams.has('page')).toBe(false)
    expect(exportParams.has('size')).toBe(false)
    expect(exportParams.get('status')).toBe('PAID')
  })

  it('syncs pagination and search to url while preserving unrelated query keys', async () => {
    const { router, state } = await setup('/list?store=1101')
    state.query.keyword = '  SO2026  '
    state.query.status = 'DRAFT'
    state.query.page = 3
    await nextTick()
    await flushPromises()
    expect(router.currentRoute.value.query).toMatchObject({
      store: '1101',
      page: '3',
      size: '20',
      keyword: 'SO2026',
      status: 'DRAFT',
    })

    state.query.page = 2
    await state.search()
    await flushPromises()
    expect(state.query.page).toBe(1)
    expect(router.currentRoute.value.query.page).toBe('1')
    expect(router.currentRoute.value.query.keyword).toBe('SO2026')
  })

  it('resets defaults and clears filters while keeping page at 1', async () => {
    const { router, state } = await setup('/list?page=4&size=100&keyword=abc&status=PAID&direction=OUT&overdueOnly=true')
    await state.reset()
    await flushPromises()
    const query = state.query as DocumentQueryState<{ overdueOnly: boolean; direction: string; limit: number }>
    expect(query.page).toBe(1)
    expect(query.size).toBe(20)
    expect(query.keyword).toBe('')
    expect(query.status).toBe('')
    expect(query.timeField).toBe('createdAt')
    expect(query.dateRange).toBeNull()
    expect(query.direction).toBe('')
    expect(query.overdueOnly).toBe(false)
    expect(router.currentRoute.value.query).toMatchObject({ page: '1', size: '20', limit: '5' })
    expect(router.currentRoute.value.query.keyword).toBeUndefined()
    expect(router.currentRoute.value.query.status).toBeUndefined()
  })

  it('hydrates state when route query changes externally', async () => {
    const { router, state } = await setup('/list')
    await router.push('/list?page=2&size=10&keyword=VIN&direction=IN')
    await nextTick()
    expect(state.query.page).toBe(2)
    expect(state.query.size).toBe(10)
    expect(state.query.keyword).toBe('VIN')
    expect(state.query.direction).toBe('IN')
  })

  it('restores sort state from url and includes sort params in query', async () => {
    const { state } = await setup('/list?sortField=orderNo&sortOrder=asc')
    expect(state.query.sortField).toBe('orderNo')
    expect(state.query.sortOrder).toBe('asc')

    const params = state.buildQueryParams()
    expect(params.get('sortField')).toBe('orderNo')
    expect(params.get('sortOrder')).toBe('asc')
  })

  it('updates sort in url, resets page and clears sort on reset', async () => {
    const { router, state } = await setup('/list?page=3')
    await state.setSort('orderNo', 'descending')
    await flushPromises()
    expect(state.query.sortField).toBe('orderNo')
    expect(state.query.sortOrder).toBe('desc')
    expect(state.query.page).toBe(1)
    expect(router.currentRoute.value.query).toMatchObject({
      page: '1',
      sortField: 'orderNo',
      sortOrder: 'desc',
    })

    await state.reset()
    await flushPromises()
    expect(state.query.sortField).toBe('')
    expect(state.query.sortOrder).toBe('')
    expect(router.currentRoute.value.query.sortField).toBeUndefined()
    expect(router.currentRoute.value.query.sortOrder).toBeUndefined()
  })

  it('ignores invalid sort order and clears sort field', async () => {
    const { state } = await setup('/list?sortField=orderNo&sortOrder=sideways')
    expect(state.query.sortField).toBe('')
    expect(state.query.sortOrder).toBe('')
  })

  it('defaults withTotal to false and builds count params with withTotal=true', async () => {
    const { state } = await setup('/list?page=2&size=20')
    const listParams = state.buildQueryParams()
    expect(listParams.get('withTotal')).toBe('false')
    expect(listParams.get('page')).toBe('2')
    expect(listParams.get('size')).toBe('20')

    const countParams = state.buildCountParams()
    expect(countParams.get('withTotal')).toBe('true')
    expect(countParams.get('page')).toBe('1')
    expect(countParams.get('size')).toBe('1')

    const exportParams = state.buildQueryParams({ includePaging: false })
    expect(exportParams.get('withTotal')).toBeNull()
  })
})
