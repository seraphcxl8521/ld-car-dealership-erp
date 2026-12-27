const AGENT_SCOPE_LABELS: Record<string, string> = {
  'erp:l1:read': 'L1 只读洞察',
}

export function agentScopeLabel(scope: string): string {
  return AGENT_SCOPE_LABELS[scope] ?? scope
}
