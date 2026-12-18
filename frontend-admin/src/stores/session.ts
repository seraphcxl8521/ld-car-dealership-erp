import { defineStore } from 'pinia'
import { api } from '../api/client'
import type { SessionUser } from '../api/types'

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
    async login(tenantId: number, username: string, password: string) {
      const data = await api<{ token: string }>('/api/auth/login', {
        method: 'POST',
        body: JSON.stringify({ tenantId, username, password }),
      })
      this.token = data.token
      localStorage.setItem('demo-token', data.token)
      await this.loadMe()
    },
    async loadMe() {
      this.user = await api<SessionUser>('/api/auth/me')
    },
    async switchStore(storeId: string) {
      this.user = await api<SessionUser>(`/api/auth/store?storeId=${storeId}`, {
        method: 'PUT',
      })
    },
    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem('demo-token')
    },
  },
})
