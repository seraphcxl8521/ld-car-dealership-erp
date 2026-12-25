import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { downloadCsv } from './client'
import { useSessionStore } from '../stores/session'

describe('downloadCsv', () => {
  let clicked: Array<{ href: string; download: string }>
  let createObjectURL: ReturnType<typeof vi.fn>
  let revokeObjectURL: ReturnType<typeof vi.fn>

  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    clicked = []
    createObjectURL = vi.fn(() => 'blob:mock')
    revokeObjectURL = vi.fn()
    Object.defineProperty(URL, 'createObjectURL', { value: createObjectURL, configurable: true })
    Object.defineProperty(URL, 'revokeObjectURL', { value: revokeObjectURL, configurable: true })
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      clicked.push({ href: this.href, download: this.download })
    })
  })

  it('downloads csv with auth headers and parsed filename', async () => {
    const session = useSessionStore()
    session.token = 'tkn'
    session.user = { storeId: '1102' } as never
    const fetchMock = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) =>
      new Response('单号,金额\nSO1,100.00\n', {
        status: 200,
        headers: {
          'Content-Type': 'text/csv; charset=UTF-8',
          'Content-Disposition': 'attachment; filename="sales_20261225_100000.csv"',
        },
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    await downloadCsv('/api/sales-orders/export?status=PAID')

    const [url, init] = fetchMock.mock.calls[0]
    expect(String(url)).toBe('/api/sales-orders/export?status=PAID')
    expect(new Headers(init?.headers).get('Authorization')).toBe('Bearer tkn')
    expect(new Headers(init?.headers).get('X-Store-Id')).toBe('1102')
    expect(clicked).toEqual([{ href: 'blob:mock', download: 'sales_20261225_100000.csv' }])
    expect(createObjectURL).toHaveBeenCalledTimes(1)
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:mock')
  })

  it('decodes RFC 5987 filename* and falls back when header is missing', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response('a,b\n', {
          status: 200,
          headers: {
            'Content-Type': 'text/csv; charset=UTF-8',
            'Content-Disposition': "attachment; filename=\"fallback.csv\"; filename*=UTF-8''%E9%94%80%E5%94%AE%E8%AE%A2%E5%8D%95.csv",
          },
        }),
      ),
    )
    await downloadCsv('/api/sales-orders/export')
    expect(clicked[0].download).toBe('销售订单.csv')

    vi.stubGlobal('fetch', vi.fn(async () => new Response('a,b\n', { status: 200 })))
    await downloadCsv('/api/sales-orders/export', 'default.csv')
    expect(clicked[1].download).toBe('default.csv')
  })

  it('throws readable error from json error body without starting download', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response(
          JSON.stringify({
            code: 400,
            message: '当前筛选共 12000 条，超过单次最大导出上限 10000 条，请缩小时间或条件范围后重试',
            data: null,
          }),
          { status: 400, headers: { 'Content-Type': 'application/json' } },
        ),
      ),
    )

    await expect(downloadCsv('/api/sales-orders/export')).rejects.toMatchObject({
      status: 400,
      message: '当前筛选共 12000 条，超过单次最大导出上限 10000 条，请缩小时间或条件范围后重试',
    })
    expect(createObjectURL).not.toHaveBeenCalled()
    expect(clicked).toHaveLength(0)
  })
})
