import { api } from './client'

export interface AgentStoreOption {
  id: number
  storeCode: string
  storeName: string
}

export interface ConsentContext {
  clientId: string
  clientName: string
  tenantName: string
  scopes: string[]
  availableStores: AgentStoreOption[]
  defaultStoreIds: number[]
  state: string | null
  redirectUri: string
}

export interface ConsentContextQuery {
  clientId: string
  redirectUri: string
  scope?: string
  state?: string
}

export interface AuthorizeDecisionRequest {
  clientId: string
  redirectUri: string
  scope: string
  state: string
  codeChallenge: string
  codeChallengeMethod: string
  approved: boolean
  allowedStoreIds: number[]
}

export interface AuthorizeDecisionResponse {
  approved: boolean
  redirectUrl: string | null
  code: string | null
  state: string | null
  error: string | null
  errorDescription: string | null
}

export type AgentGrantStatus = 'ACTIVE' | 'REVOKED'

export interface AgentGrantView {
  id: number
  clientId: string
  clientName: string
  scopes: string[]
  allowedStoreIds: number[]
  status: AgentGrantStatus
  createdAt: string
  lastUsedAt: string | null
  revokedAt: string | null
  expiresAt: string | null
}

export function fetchConsentContext(query: ConsentContextQuery): Promise<ConsentContext> {
  const params = new URLSearchParams()
  params.set('clientId', query.clientId)
  params.set('redirectUri', query.redirectUri)
  if (query.scope) params.set('scope', query.scope)
  if (query.state) params.set('state', query.state)
  return api<ConsentContext>(`/api/agent/oauth/consent-context?${params.toString()}`)
}

export function submitAuthorizeDecision(
  request: AuthorizeDecisionRequest,
): Promise<AuthorizeDecisionResponse> {
  return api<AuthorizeDecisionResponse>('/oauth/authorize/decision', {
    method: 'POST',
    body: JSON.stringify(request),
  })
}

export function fetchAgentGrants(): Promise<AgentGrantView[]> {
  return api<AgentGrantView[]>('/api/agent/grants')
}

export function revokeAgentGrant(grantId: number | string): Promise<void> {
  return api<void>(`/api/agent/grants/${encodeURIComponent(String(grantId))}/revoke`, {
    method: 'POST',
  })
}
