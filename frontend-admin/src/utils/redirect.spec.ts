import { describe, expect, it } from 'vitest'
import { isAllowedOAuthRedirect, resolveLoginRedirect } from './redirect'

describe('resolveLoginRedirect', () => {
  it('keeps a complete local consent path with query parameters', () => {
    const target = '/oauth/consent?client_id=c1&redirect_uri=http%3A%2F%2F127.0.0.1%3A9000%2Fcallback&state=abc'
    expect(resolveLoginRedirect(target)).toBe(target)
  })

  it('falls back to the dashboard for missing or unsafe redirects', () => {
    expect(resolveLoginRedirect(undefined)).toBe('/dashboard')
    expect(resolveLoginRedirect('')).toBe('/dashboard')
    expect(resolveLoginRedirect('https://evil.example')).toBe('/dashboard')
    expect(resolveLoginRedirect('//evil.example')).toBe('/dashboard')
    expect(resolveLoginRedirect('/login')).toBe('/dashboard')
    expect(resolveLoginRedirect('/login?redirect=/oauth/consent')).toBe('/dashboard')
  })
})

describe('isAllowedOAuthRedirect', () => {
  it('allows http and https callback URLs only', () => {
    expect(isAllowedOAuthRedirect('http://127.0.0.1:9000/callback?code=1')).toBe(true)
    expect(isAllowedOAuthRedirect('https://agent.example.com/callback')).toBe(true)
    expect(isAllowedOAuthRedirect('javascript:alert(1)')).toBe(false)
    expect(isAllowedOAuthRedirect('data:text/html,hello')).toBe(false)
  })
})
