import { defineStore } from 'pinia'
import { api } from '../api/client'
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
      const data = await api<{ token: string }>('/api/auth/login', {
        method: 'POST',
        body: JSON.stringify({ tenantId: String(tenantId), username, password }),
      })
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
  },
})
