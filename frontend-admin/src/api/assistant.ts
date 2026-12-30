import { createAssistantClient, type AssistantClient } from '@cxl-ai/ai-assistant-core'
import { getTenantAuthHeaders } from './client'

export function createErpAssistantClient(): AssistantClient {
  return createAssistantClient({ baseUrl: '', getHeaders: getTenantAuthHeaders })
}
