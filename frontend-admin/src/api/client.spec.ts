import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { AxiosHeaders, type AxiosAdapter, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { api, tenantHttp } from './client'
import { useSessionStore } from '../stores/session'

vi.mock('element-plus', () => ({
  ElMessage: { warning: vi.fn(), success: vi.fn(), error: vi.fn() },
}))

function respond(config: InternalAxiosRequestConfig, data: unknown, status = 200): AxiosResponse {
  return {
    data,
    status,
    statusText: 'OK',
    headers: new AxiosHeaders(),
    config,
  }
}

describe('api client', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('injects auth headers, drops X-Tenant-Id and unwraps the api envelope', async () => {
    const session = useSessionStore()
    session.token = 'tkn'
    session.user = { storeId: 1102 } as never
    const adapter = vi.fn(async (config: InternalAxiosRequestConfig) =>
      respond(config, { code: 0, message: 'OK', data: { id: 1 } }),
    )
    tenantHttp.defaults.adapter = adapter as unknown as AxiosAdapter

    const result = await api<{ id: number }>('/api/vehicles', {
      headers: { 'X-Tenant-Id': '999' },
    })

    expect(result).toEqual({ id: 1 })
    const config = adapter.mock.calls[0][0]
    expect(config.headers.get('Authorization')).toBe('Bearer tkn')
    expect(config.headers.get('X-Store-Id')).toBe('1102')
    expect(config.headers.get('X-Tenant-Id')).toBeUndefined()
  })

  it('clears the session on 401 without calling /api/auth/refresh', async () => {
    const session = useSessionStore()
    session.token = 'tkn'
    session.user = { storeId: 1102 } as never
    localStorage.setItem('demo-token', 'tkn')
    const urls: string[] = []
    const adapter = vi.fn(async (config: InternalAxiosRequestConfig) => {
      urls.push(String(config.url))
      return respond(config, { code: 401, message: 'Token expired', data: null }, 401)
    })
    tenantHttp.defaults.adapter = adapter as unknown as AxiosAdapter
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)

    await expect(api('/api/vehicles')).rejects.toMatchObject({ status: 401 })

    expect(urls).toEqual(['/api/vehicles'])
    expect(urls).not.toContain('/api/auth/refresh')
    expect(fetchMock).not.toHaveBeenCalled()
    expect(session.token).toBe('')
    expect(session.user).toBeNull()
    expect(localStorage.getItem('demo-token')).toBeNull()
  })
})
