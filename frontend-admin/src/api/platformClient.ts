import { ApiError } from './client'

export interface PlatformEnvelope<T> {
  code: number
  message: string
  data: T
}

export async function platformApi<T>(path: string, options: RequestInit = {}): Promise<T> {
  const token = localStorage.getItem('platform-token') ?? ''
  const headers = new Headers(options.headers)
  headers.set('Content-Type', 'application/json')
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  const response = await fetch(path, { ...options, headers })
  const body = (await response.json()) as PlatformEnvelope<T> | undefined
  if (!response.ok || !body || body.code !== 0) {
    throw new ApiError(
      response.status,
      body?.code ?? response.status,
      body?.message ?? `HTTP ${response.status}`,
    )
  }
  return body.data
}
