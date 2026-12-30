import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import {
  fetchAgentGrants,
  fetchConsentContext,
  revokeAgentGrant,
  submitAuthorizeDecision,
} from './agent'
import { useSessionStore } from '../stores/session'

const fetchMock = vi.hoisted(() => {
  const mock = vi.fn()
  vi.stubGlobal('fetch', mock)
  return mock
})

describe('agent oauth api', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    const session = useSessionStore()
    session.token = 'tkn'
    session.user = { storeId: 1102 } as never
    fetchMock.mockReset()
    fetchMock.mockImplementation(async () =>
      new Response(JSON.stringify({ code: 0, message: 'OK', data: [] }), { status: 200 }),
    )
  })

  it('requests consent context with encoded oauth query parameters', async () => {
    await fetchConsentContext({
      clientId: 'client-1',
      redirectUri: 'http://127.0.0.1:9000/callback',
      scope: 'erp:l1:read',
      state: 'xyz',
    })
    const [url, init] = (fetch as unknown as ReturnType<typeof vi.fn>).mock.calls[0]
    const parsed = new URL(String(url), 'http://localhost')
    expect(parsed.pathname).toBe('/api/agent/oauth/consent-context')
    expect(parsed.searchParams.get('clientId')).toBe('client-1')
    expect(parsed.searchParams.get('redirectUri')).toBe('http://127.0.0.1:9000/callback')
    expect(parsed.searchParams.get('scope')).toBe('erp:l1:read')
    expect(parsed.searchParams.get('state')).toBe('xyz')
    const headers = init?.headers as Record<string, string>
    expect(headers.Authorization).toBe('Bearer tkn')
    expect(headers['X-Store-Id']).toBe('1102')
    expect(headers['X-Tenant-Id']).toBeUndefined()
  })

  it('posts authorize decision without the api prefix', async () => {
    const payload = {
      clientId: 'client-1',
      redirectUri: 'http://127.0.0.1:9000/callback',
      scope: 'erp:l1:read',
      state: 'xyz',
      codeChallenge: 'challenge',
      codeChallengeMethod: 'S256',
      approved: true,
      resourceScopes: { store: ['1101'] },
    }
    await submitAuthorizeDecision(payload)
    const [url, init] = (fetch as unknown as ReturnType<typeof vi.fn>).mock.calls[0]
    expect(url).toBe('/oauth/authorize/decision')
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body)).toEqual(payload)
  })

  it('lists and revokes grants through the agent endpoints', async () => {
    await fetchAgentGrants()
    await revokeAgentGrant(42)
    const calls = (fetch as unknown as ReturnType<typeof vi.fn>).mock.calls
    expect(calls[0][0]).toBe('/api/agent/grants')
    expect(calls[1][0]).toBe('/api/agent/grants/42/revoke')
    expect(calls[1][1].method).toBe('POST')
  })
})
