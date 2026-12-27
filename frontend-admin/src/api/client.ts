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
  }
}

const SKIP_REFRESH_PATHS = new Set(['/api/auth/login', '/api/auth/refresh', '/api/auth/logout'])

let refreshPromise: Promise<string> | null = null

async function refreshAccessToken(): Promise<string> {
  const session = useSessionStore()
  if (!session.refreshToken) {
    throw new ApiError(401, 401, 'No refresh token available')
  }
  const response = await fetch('/api/auth/refresh', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ refreshToken: session.refreshToken }),
  })
  const body = (await response.json().catch(() => undefined)) as
    | ApiEnvelope<{ token: string; refreshToken: string; expiresInSeconds: number }>
    | undefined
  if (!response.ok || !body || body.code !== 0 || !body.data?.token) {
    throw new ApiError(
      response.status,
      body?.code ?? response.status,
      body?.message ?? 'Session refresh failed',
    )
  }
  session.setTokens(body.data.token, body.data.refreshToken || session.refreshToken)
  return body.data.token
}

function sharedRefresh(): Promise<string> {
  if (!refreshPromise) {
    refreshPromise = refreshAccessToken().finally(() => {
      refreshPromise = null
    })
  }
  return refreshPromise
}

function handleRefreshFailure() {
  const session = useSessionStore()
  session.logout()
  if (
    import.meta.env.MODE !== 'test' &&
    typeof window !== 'undefined' &&
    window.location.pathname !== '/login'
  ) {
    const current = `${window.location.pathname}${window.location.search}`
    window.location.assign(`/login?redirect=${encodeURIComponent(current)}`)
  }
}

function buildHeaders(session: ReturnType<typeof useSessionStore>, options: RequestInit, token: string) {
  const headers = new Headers(options.headers)
  headers.set('Content-Type', 'application/json')
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  if (session.user?.storeId) {
    headers.set('X-Store-Id', String(session.user.storeId))
  }
  return headers
}

export async function fetchWithAuth(
  path: string,
  options: RequestInit = {},
  retried = false,
): Promise<Response> {
  const session = useSessionStore()
  const headers = buildHeaders(session, options, session.token)
  const response = await fetch(path, { ...options, headers })
  if (response.status === 401 && !retried && !SKIP_REFRESH_PATHS.has(path) && session.refreshToken) {
    try {
      const nextToken = await sharedRefresh()
      const retryHeaders = buildHeaders(session, options, nextToken)
      return await fetchWithAuth(path, { ...options, headers: retryHeaders }, true)
    } catch (refreshError) {
      if (refreshError instanceof ApiError || isRefreshError(refreshError)) {
        handleRefreshFailure()
        return response
      }
      throw refreshError
    }
  }
  return response
}

export async function api<T>(
  path: string,
  options: RequestInit = {},
  retried = false,
): Promise<T> {
  const response = await fetchWithAuth(path, options, retried)
  const body = (await response.json().catch(() => undefined)) as ApiEnvelope<T> | undefined
  if (!response.ok || !body || body.code !== 0) {
    throw new ApiError(
      response.status,
      body?.code ?? response.status,
      body?.message ?? `HTTP ${response.status}`,
    )
  }
  return body.data
}

function parseFilename(disposition: string | null, fallback: string): string {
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

export async function downloadCsv(path: string, fallbackFilename = 'export.csv'): Promise<void> {
  const response = await fetchWithAuth(path, {
    headers: { Accept: 'text/csv, application/json' },
  })
  if (!response.ok) {
    const body = (await response.json().catch(() => undefined)) as
      | { code?: number; message?: string }
      | undefined
    throw new ApiError(
      response.status,
      body?.code ?? response.status,
      body?.message ?? `HTTP ${response.status}`,
    )
  }
  const contentType = response.headers.get('Content-Type') ?? ''
  if (contentType.includes('application/json')) {
    const body = (await response.json().catch(() => undefined)) as
      | { code?: number; message?: string }
      | undefined
    throw new ApiError(response.status, body?.code ?? response.status, body?.message ?? '导出失败')
  }
  const blob = await response.blob()
  const filename = parseFilename(response.headers.get('Content-Disposition'), fallbackFilename)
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

function isRefreshError(error: unknown): boolean {
  return error instanceof Error && error.message === 'No refresh token available'
}

