import { defineStore } from 'pinia'
import { api, tenantHttp } from '../api/client'
import type { SessionUser } from '../api/types'
import { applyTenantTheme, applyTenantTitle, clearTenantTheme } from '../utils/theme'

function applyBranding(user: SessionUser | null) {
  if (!user) {
    clearTenantTheme()
    applyTenantTitle(null)
    return
  }
  applyTenantTheme(user.tenantThemeColor)
  applyTenantTitle(user.tenantName)
}

interface SessionState {
  token: string
  user: SessionUser | null
}

export const useSessionStore = defineStore('session', {
  state: (): SessionState => ({
    token: localStorage.getItem('demo-token') ?? '',
    user: null,
  }),
  actions: {
    async login(tenantId: string | number, username: string, password: string) {
      const data = await api<{ token: string; expiresInSeconds?: number }>(
        '/api/auth/login',
        {
          method: 'POST',
          body: JSON.stringify({ tenantId: String(tenantId), username, password }),
        },
      )
      this.token = data.token
      localStorage.setItem('demo-token', data.token)
      await this.loadMe()
    },
    async loadMe() {
      this.user = await api<SessionUser>('/api/auth/me')
      applyBranding(this.user)
    },
    async adoptToken(token: string) {
      this.token = token
      localStorage.setItem('demo-token', token)
      await this.loadMe()
    },
    async changePassword(params: { oldPassword: string; newPassword: string }) {
      await api('/api/auth/change-password', {
        method: 'POST',
        body: JSON.stringify(params),
      })
      this.logout()
    },
    async switchStore(storeId: string) {
      this.user = await api<SessionUser>(`/api/auth/store?storeId=${storeId}`, {
        method: 'PUT',
      })
      applyBranding(this.user)
    },
    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem('demo-token')
      applyBranding(null)
    },
    async signOut() {
      const accessToken = this.token
      this.logout()
      if (!accessToken) return
      try {
        await tenantHttp.post('/api/auth/logout', undefined, {
          headers: { Authorization: 'Bearer ' + accessToken },
        })
      } catch {
        // Local session is already cleared even if the revoke call fails.
      }
    },
  },
})
