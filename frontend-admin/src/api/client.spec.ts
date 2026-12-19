import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { api } from './client'
import { useSessionStore } from '../stores/session'

describe('api client headers', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ code: 0, message: 'OK', data: {} }), { status: 200 })))
  })

  it('sends the current store id and bearer token', async () => {
    const session = useSessionStore()
    session.token = 'tkn'
    session.user = { storeId: 1102 } as never
    await api('/api/vehicles')
    const [, init] = (fetch as unknown as ReturnType<typeof vi.fn>).mock.calls[0]
    expect(init.headers.get('X-Store-Id')).toBe('1102')
    expect(init.headers.get('Authorization')).toBe('Bearer tkn')
  })
})

describe('api client single-flight refresh', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('refreshes once for concurrent 401 responses and replays each request with the new token', async () => {
    const session = useSessionStore()
    session.setTokens('expired-access', 'refresh-v1')
    const rotatedRefresh = ['refresh', 'v2'].join('-')

    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      const authorization = new Headers(init?.headers).get('Authorization')
      if (url === '/api/auth/refresh') {
        await new Promise((resolve) => setTimeout(resolve, 10))
        return new Response(
          JSON.stringify({
            code: 0,
            message: 'OK',
            data: { token: 'fresh-access', refreshToken: rotatedRefresh, expiresInSeconds: 7200 },
          }),
          { status: 200 },
        )
      }
      if (authorization === 'Bearer expired-access') {
        return new Response(JSON.stringify({ code: 401, message: 'Token expired', data: null }), {
          status: 401,
        })
      }
      return new Response(
        JSON.stringify({ code: 0, message: 'OK', data: { url, authorization } }),
        { status: 200 },
      )
    })
    vi.stubGlobal('fetch', fetchMock)

    const [vehicles, orders] = await Promise.all([
      api<{ url: string; authorization: string }>('/api/vehicles'),
      api<{ url: string; authorization: string }>('/api/sales-orders'),
    ])

    const refreshCalls = fetchMock.mock.calls.filter(([url]) => String(url) === '/api/auth/refresh')
    expect(refreshCalls).toHaveLength(1)
    expect(vehicles.authorization).toBe('Bearer fresh-access')
    expect(orders.authorization).toBe('Bearer fresh-access')
    expect(session.token).toBe('fresh-access')
    expect(session.refreshToken).toBe(rotatedRefresh)
    expect(localStorage.getItem('demo-token')).toBe('fresh-access')
    expect(localStorage.getItem('demo-refresh-token')).toBe(rotatedRefresh)
  })

  it('clears the session when refresh fails and propagates the original 401', async () => {
    const session = useSessionStore()
    session.setTokens('expired-access', 'expired-refresh')

    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        if (String(input) === '/api/auth/refresh') {
          return new Response(
            JSON.stringify({ code: 401, message: 'Refresh token expired', data: null }),
            { status: 401 },
          )
        }
        return new Response(JSON.stringify({ code: 401, message: 'Token expired', data: null }), {
          status: 401,
        })
      }),
    )

    await expect(api('/api/vehicles')).rejects.toMatchObject({ status: 401 })
    expect(session.token).toBe('')
    expect(session.refreshToken).toBe('')
    expect(localStorage.getItem('demo-token')).toBeNull()
    expect(localStorage.getItem('demo-refresh-token')).toBeNull()
  })
})
