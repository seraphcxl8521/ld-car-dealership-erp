import {
  createAgentOAuthClient,
  type AgentGrantView,
  type AuthorizeDecisionRequest,
  type AuthorizeDecisionResponse,
  type ConsentContext,
  type ConsentContextQuery,
} from '@cxl-ai/ai-assistant-core'
import { fetchWithAuth } from './client'

export type {
  AgentGrantView,
  AuthorizeDecisionRequest,
  AuthorizeDecisionResponse,
  ConsentContext,
  ConsentContextQuery,
}

const client = createAgentOAuthClient({ baseUrl: '', fetchImpl: (input, init) => fetchWithAuth(String(input), init) })

export function fetchConsentContext(query: ConsentContextQuery): Promise<ConsentContext> {
  return client.fetchConsentContext(query)
}

export function submitAuthorizeDecision(
  request: AuthorizeDecisionRequest,
): Promise<AuthorizeDecisionResponse> {
  return client.submitAuthorizeDecision(request)
}

export function fetchAgentGrants(): Promise<AgentGrantView[]> {
  return client.listGrants()
}

export function revokeAgentGrant(grantId: number | string): Promise<void> {
  return client.revokeGrant(grantId).then(() => undefined)
}
