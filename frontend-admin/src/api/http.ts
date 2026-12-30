import axios, {
  type AxiosInstance,
  type AxiosRequestConfig,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ElMessage } from 'element-plus'
import { useSessionStore } from '../stores/session'

export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: number,
    message: string,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

export type AuthChannel = 'tenant' | 'platform'

const LOGIN_PATH: Record<AuthChannel, string> = {
  tenant: '/login',
  platform: '/platform/login',
}

const MESSAGE_DEBOUNCE_MS = 1500

interface TransportConfig extends InternalAxiosRequestConfig {
  rawResponse?: boolean
}

function readStorage(key: string): string {
  try {
    return localStorage.getItem(key) ?? ''
  } catch {
    return ''
  }
}

function removeStorage(key: string): void {
  try {
    localStorage.removeItem(key)
  } catch {
    // Storage may be unavailable; the in-memory session is still cleared.
  }
}

interface TenantAuthState {
  token: string
  storeId?: string | number
}

function readTenantAuth(): TenantAuthState {
  const storedToken = readStorage('demo-token')
  try {
    const session = useSessionStore()
    return {
      token: session.token || storedToken,
      storeId: session.user?.storeId,
    }
  } catch {
    return { token: storedToken }
  }
}

export function getTenantAuthHeaders(): Record<string, string> {
  const { token, storeId } = readTenantAuth()
  const headers: Record<string, string> = {}
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  if (storeId !== undefined && storeId !== null && String(storeId) !== '') {
    headers['X-Store-Id'] = String(storeId)
  }
  return headers
}

const lastMessageAt = new Map<string, number>()

function notify(key: string, content: string): void {
  const now = Date.now()
  const last = lastMessageAt.get(key) ?? 0
  if (now - last < MESSAGE_DEBOUNCE_MS) return
  lastMessageAt.set(key, now)
  ElMessage.warning(content)
}

function redirectToLogin(channel: AuthChannel): void {
  if (import.meta.env.MODE === 'test' || typeof window === 'undefined') return
  const loginPath = LOGIN_PATH[channel]
  if (window.location.pathname === loginPath) return
  if (channel === 'tenant') {
    const current = `${window.location.pathname}${window.location.search}`
    window.location.assign(`${loginPath}?redirect=${encodeURIComponent(current)}`)
  } else {
    window.location.assign(loginPath)
  }
}

function clearChannelSession(channel: AuthChannel): void {
  if (channel === 'platform') {
    removeStorage('platform-token')
    return
  }
  try {
    useSessionStore().logout()
  } catch {
    removeStorage('demo-token')
    removeStorage('demo-refresh-token')
  }
}

function handleAuthFailure(channel: AuthChannel, status: number, message: string): void {
  if (status !== 401) return
  clearChannelSession(channel)
  notify(`401:${channel}`, message || '登录已失效，请重新登录')
  redirectToLogin(channel)
}

function createClient(channel: AuthChannel): AxiosInstance {
  const client = axios.create({
    baseURL: '',
    timeout: 15_000,
    headers: { 'Content-Type': 'application/json' },
    validateStatus: () => true,
  })

  client.interceptors.request.use((config) => {
    // Tenant context must come from the authenticated session, never from a caller-supplied header.
    config.headers.delete('X-Tenant-Id')
    if (channel === 'tenant') {
      const { token, storeId } = readTenantAuth()
      config.headers.delete('X-Store-Id')
      if (token) {
        config.headers.set('Authorization', `Bearer ${token}`)
      }
      if (storeId !== undefined && storeId !== null && String(storeId) !== '') {
        config.headers.set('X-Store-Id', String(storeId))
      }
    } else {
      const token = readStorage('platform-token')
      if (token) {
        config.headers.set('Authorization', `Bearer ${token}`)
      }
    }
    return config
  })

  client.interceptors.response.use(
    (response) => {
      const config = response.config as TransportConfig
      if (response.config.responseType === 'blob') {
        return response
      }
      if (config.rawResponse) {
        if (response.status === 401) {
          handleAuthFailure(channel, response.status, '')
        }
        return response
      }
      const body = response.data as ApiEnvelope<unknown> | undefined
      if (response.status >= 200 && response.status < 300 && body && body.code === 0) {
        return body.data as unknown as AxiosResponse
      }
      const code = typeof body?.code === 'number' ? body.code : response.status
      const message = body?.message || `HTTP ${response.status}`
      handleAuthFailure(channel, response.status, message)
      return Promise.reject(new ApiError(response.status, code, message))
    },
    (error) => {
      if (axios.isAxiosError(error)) {
        const timedOut = error.code === 'ECONNABORTED'
        return Promise.reject(
          new ApiError(
            error.response?.status ?? 0,
            -1,
            timedOut ? '请求超时，请稍后重试' : '网络异常，请检查网络连接',
          ),
        )
      }
      return Promise.reject(error)
    },
  )

  return client
}

export const tenantHttp = createClient('tenant')
export const platformHttp = createClient('platform')

function headersToRecord(headers: HeadersInit | undefined): Record<string, string> {
  const record: Record<string, string> = {}
  if (!headers) return record
  new Headers(headers).forEach((value, key) => {
    record[key] = value
  })
  return record
}

export function toAxiosConfig(path: string, options: RequestInit = {}): AxiosRequestConfig {
  return {
    url: path,
    method: (options.method ?? 'GET').toUpperCase(),
    data: options.body,
    headers: headersToRecord(options.headers),
  }
}

/** Raw tenant request used only by the temporary fetchWithAuth compatibility shim. */
export async function rawTenantRequest(config: AxiosRequestConfig): Promise<AxiosResponse<string>> {
  const rawConfig = { ...config, rawResponse: true, responseType: 'text' as const } as AxiosRequestConfig
  ;(rawConfig as TransportConfig).rawResponse = true
  return tenantHttp.request<string, AxiosResponse<string>>(rawConfig)
}

function getHeader(response: AxiosResponse, name: string): string | undefined {
  const headers = response.headers as Record<string, unknown> | undefined
  const value = headers?.[name.toLowerCase()] ?? headers?.[name]
  if (value === undefined || value === null) return undefined
  return Array.isArray(value) ? value.join(', ') : String(value)
}

function parseFilename(disposition: string | undefined, fallback: string): string {
  if (!disposition) return fallback
  const encoded = disposition.match(/filename\*\s*=\s*([^;]+)/i)?.[1]?.trim().replace(/^"|"$/g, '')
  if (encoded) {
    const value = encoded.replace(/^UTF-8''/i, '')
    try {
      const decoded = decodeURIComponent(value)
      if (decoded) return decoded
    } catch {
      if (value) return value
    }
  }
  const plain = disposition.match(/filename\s*=\s*"([^"]+)"|filename\s*=\s*([^;]+)/i)
  const value = (plain?.[1] ?? plain?.[2] ?? '').trim()
  return value || fallback
}

function triggerBlobDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob)
  try {
    const link = document.createElement('a')
    link.href = url
    link.download = filename
    link.style.display = 'none'
    document.body.appendChild(link)
    link.click()
    link.remove()
  } finally {
    URL.revokeObjectURL(url)
  }
}

async function readErrorBody(data: unknown): Promise<{ code?: number; message?: string }> {
  let payload: unknown = data
  if (typeof Blob !== 'undefined' && data instanceof Blob) {
    payload = await data.text()
  }
  if (typeof payload === 'string') {
    try {
      payload = JSON.parse(payload)
    } catch {
      return {}
    }
  }
  if (payload && typeof payload === 'object') {
    return payload as { code?: number; message?: string }
  }
  return {}
}

export async function downloadCsv(path: string, fallbackFilename = 'export.csv'): Promise<void> {
  const response = await tenantHttp.request<Blob, AxiosResponse<Blob>>({
    url: path,
    method: 'GET',
    responseType: 'blob',
    headers: { Accept: 'text/csv, application/json' },
  })

  const contentType = (getHeader(response, 'Content-Type') ?? '').toLowerCase()
  if (
    response.status >= 200 &&
    response.status < 300 &&
    !contentType.includes('application/json')
  ) {
    const filename = parseFilename(getHeader(response, 'Content-Disposition'), fallbackFilename)
    triggerBlobDownload(response.data, filename)
    return
  }

  const body = await readErrorBody(response.data)
  const code = typeof body.code === 'number' ? body.code : response.status
  const fallbackMessage = response.status >= 200 && response.status < 300 ? '导出失败' : `HTTP ${response.status}`
  const message = body.message || fallbackMessage
  handleAuthFailure('tenant', response.status, message)
  throw new ApiError(response.status, code, message)
}
