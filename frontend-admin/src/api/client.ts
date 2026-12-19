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
    window.location.assign('/login')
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

export async function api<T>(
  path: string,
  options: RequestInit = {},
  retried = false,
): Promise<T> {
  const session = useSessionStore()
  const headers = buildHeaders(session, options, session.token)
  const response = await fetch(path, { ...options, headers })
  const body = (await response.json().catch(() => undefined)) as ApiEnvelope<T> | undefined
  if (response.status === 401 && !retried && !SKIP_REFRESH_PATHS.has(path) && session.refreshToken) {
    try {
      const nextToken = await sharedRefresh()
      const retryHeaders = buildHeaders(session, options, nextToken)
      return await api<T>(path, { ...options, headers: retryHeaders }, true)
    } catch (refreshError) {
      if (refreshError instanceof ApiError || isRefreshError(refreshError)) {
        handleRefreshFailure()
        throw new ApiError(
          response.status,
          body?.code ?? response.status,
          body?.message ?? `HTTP ${response.status}`,
        )
      }
      throw refreshError
    }
  }
  if (!response.ok || !body || body.code !== 0) {
    throw new ApiError(
      response.status,
      body?.code ?? response.status,
      body?.message ?? `HTTP ${response.status}`,
    )
  }
  return body.data
}

function isRefreshError(error: unknown): boolean {
  return error instanceof Error && error.message === 'No refresh token available'
}

