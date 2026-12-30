import { rawTenantRequest, tenantHttp, toAxiosConfig } from './http'

export { ApiError, downloadCsv, getTenantAuthHeaders, tenantHttp } from './http'
export type { ApiEnvelope } from './http'

export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  return (await tenantHttp.request(toAxiosConfig(path, options))) as unknown as T
}

/** Temporary compatibility shim for callers awaiting migration to getTenantAuthHeaders. */
export async function fetchWithAuth(path: string, options: RequestInit = {}): Promise<Response> {
  const response = await rawTenantRequest(toAxiosConfig(path, options))
  const headers = new Headers()
  const rawHeaders = response.headers as Record<string, unknown> | undefined
  if (rawHeaders) {
    for (const [key, value] of Object.entries(rawHeaders)) {
      if (value === undefined || value === null) continue
      const lower = key.toLowerCase()
      if (lower === 'content-encoding' || lower === 'content-length') continue
      headers.set(key, Array.isArray(value) ? value.join(', ') : String(value))
    }
  }
  return new Response(response.data ?? null, { status: response.status, headers })
}
