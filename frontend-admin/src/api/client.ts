import { tenantHttp, toAxiosConfig } from './http'

export { ApiError, downloadCsv, getTenantAuthHeaders, tenantHttp } from './http'
export type { ApiEnvelope } from './http'

export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  return (await tenantHttp.request(toAxiosConfig(path, options))) as unknown as T
}
