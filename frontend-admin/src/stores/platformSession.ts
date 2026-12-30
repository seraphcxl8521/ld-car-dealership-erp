import { defineStore } from 'pinia'
import { platformApi } from '../api/platformClient'

export interface PlatformUser {
  platformUserId: string
  username: string
  realName: string
}

interface PlatformSessionState {
  token: string
  user: PlatformUser | null
}

export const usePlatformSessionStore = defineStore('platformSession', {
  state: (): PlatformSessionState => ({
    token: localStorage.getItem('platform-token') ?? '',
    user: null,
  }),
  actions: {
    async login(username: string, password: string) {
      const data = await platformApi<{ token: string }>('/api/platform/auth/login', {
        method: 'POST',
        body: JSON.stringify({ username, password }),
      })
      this.token = data.token
      localStorage.setItem('platform-token', data.token)
      await this.loadMe()
    },
    async loadMe() {
      this.user = await platformApi<PlatformUser>('/api/platform/auth/me')
    },
    async changePassword(params: { oldPassword: string; newPassword: string }) {
      await platformApi('/api/platform/auth/change-password', {
        method: 'POST',
        body: JSON.stringify(params),
      })
      this.logout()
    },
    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem('platform-token')
    },
  },
})
