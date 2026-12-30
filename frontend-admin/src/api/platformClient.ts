import { platformHttp, toAxiosConfig } from './http'
import type { ApiEnvelope } from './http'

export type PlatformEnvelope<T> = ApiEnvelope<T>

export { platformHttp }

export async function platformApi<T>(path: string, options: RequestInit = {}): Promise<T> {
  return (await platformHttp.request(toAxiosConfig(path, options))) as unknown as T
}
