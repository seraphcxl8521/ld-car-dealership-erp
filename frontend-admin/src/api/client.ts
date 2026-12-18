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

export async function api<T>(
  path: string,
  options: RequestInit = {},
): Promise<T> {
  const session = useSessionStore()
  const headers = new Headers(options.headers)
  headers.set('Content-Type', 'application/json')
  if (session.token) {
    headers.set('Authorization', `Bearer ${session.token}`)
  }
  const response = await fetch(path, { ...options, headers })
  const body = (await response.json()) as ApiEnvelope<T> | undefined
  if (!response.ok || !body || body.code !== 0) {
    throw new ApiError(
      response.status,
      body?.code ?? response.status,
      body?.message ?? `HTTP ${response.status}`,
    )
  }
  return body.data
}

