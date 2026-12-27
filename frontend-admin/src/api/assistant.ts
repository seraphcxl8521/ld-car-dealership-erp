import { createAssistantClient, type AssistantClient } from '@cxl-ai/ai-assistant-core'
import { fetchWithAuth } from './client'

export function createErpAssistantClient(): AssistantClient {
  return createAssistantClient({ baseUrl: '', fetchImpl: (input, init) => fetchWithAuth(String(input), init) })
}
