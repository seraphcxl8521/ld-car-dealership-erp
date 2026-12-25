import { api, ApiError } from './client'

export interface AssistantQuestion {
  id: string
  question: string
}

export interface AssistantSuggestions {
  questions: AssistantQuestion[]
  mode: 'online' | 'offline'
  currentPath: string
}

export interface AssistantSessionSummary {
  id: string
  title: string
  lastPagePath?: string
  messageCount: number
  createdAt: string
  updatedAt: string
}

export interface AssistantReference {
  docId: string
  docTitle: string
  sectionId: string
  sectionTitle: string
  source: string
}

export interface AssistantRoute {
  path: string
  title: string
  module: string
}

export interface AssistantMessage {
  id: string
  sessionId: string
  role: 'USER' | 'ASSISTANT'
  content: string
  pagePath?: string
  references: AssistantReference[]
  routes: AssistantRoute[]
  model?: string
  promptTokens: number
  completionTokens: number
  latencyMs: number
  fallbackMode?: string
  feedback?: 'UP' | 'DOWN' | null
  feedbackReason?: string | null
  createdAt?: string
}

export interface AssistantSessionDetail {
  session: AssistantSessionSummary
  messages: AssistantMessage[]
}

export interface AssistantChatRequest {
  sessionId?: string
  question: string
  currentPath?: string
}

export interface AssistantStreamDone {
  messageId: string
  sessionId: string
  fallbackMode: string
  model: string
  latencyMs: number
  mode: 'online' | 'offline'
  content?: string
}

export interface AssistantStreamHandlers {
  onMeta?: (meta: { sessionId: string; userMessageId: string; mode: 'online' | 'offline' }) => void
  onDelta?: (delta: string) => void
  onReferences?: (references: AssistantReference[]) => void
  onRoutes?: (routes: AssistantRoute[]) => void
  onDone?: (done: AssistantStreamDone) => void
  onError?: (message: string) => void
}

export interface AssistantFeedbackPayload {
  feedback: 'UP' | 'DOWN'
  reason?: string
}

export function parseSseBlock(block: string): { event: string; data: unknown } | null {
  let event = 'message'
  const dataLines: string[] = []
  for (const rawLine of block.split('\n')) {
    const line = rawLine.trimEnd()
    if (line.startsWith('event:')) {
      event = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trimStart())
    }
  }
  if (dataLines.length === 0) {
    return null
  }
  const rawData = dataLines.join('\n')
  try {
    return { event, data: JSON.parse(rawData) }
  } catch {
    return { event, data: rawData }
  }
}

export function createSseParser(onEvent: (event: string, data: unknown) => void) {
  let buffer = ''
  return {
    push(chunk: string) {
      buffer += chunk.replace(/\r\n/g, '\n')
      let separator = buffer.indexOf('\n\n')
      while (separator >= 0) {
        const block = buffer.slice(0, separator)
        buffer = buffer.slice(separator + 2)
        const parsed = parseSseBlock(block)
        if (parsed) {
          onEvent(parsed.event, parsed.data)
        }
        separator = buffer.indexOf('\n\n')
      }
    },
    flush() {
      if (!buffer.trim()) return
      const parsed = parseSseBlock(buffer)
      buffer = ''
      if (parsed) {
        onEvent(parsed.event, parsed.data)
      }
    },
  }
}

export function validateQuestion(question: string): string | null {
  const trimmed = question.trim()
  if (!trimmed) {
    return '请输入您想了解的问题'
  }
  if (trimmed.length > 1000) {
    return '问题不能超过 1000 字'
  }
  return null
}

export async function fetchAssistantSuggestions(currentPath: string) {
  const query = encodeURIComponent(currentPath || '')
  return api<AssistantSuggestions>(`/api/assistant/suggestions?currentPath=${query}`)
}

export async function fetchAssistantSessions() {
  return api<AssistantSessionSummary[]>('/api/assistant/sessions')
}

export async function fetchAssistantSession(sessionId: string) {
  return api<AssistantSessionDetail>(`/api/assistant/sessions/${encodeURIComponent(sessionId)}`)
}

export async function postAssistantSession(payload: { title?: string; lastPagePath?: string }) {
  return api<AssistantSessionSummary>('/api/assistant/sessions', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function deleteAssistantSession(sessionId: string) {
  return api<void>(`/api/assistant/sessions/${encodeURIComponent(sessionId)}`, {
    method: 'DELETE',
  })
}

export async function submitAssistantFeedback(
  messageId: string,
  payload: AssistantFeedbackPayload,
) {
  return api<{ messageId: string; feedback: string; reason?: string }>(
    `/api/assistant/messages/${encodeURIComponent(messageId)}/feedback`,
    {
      method: 'POST',
      body: JSON.stringify(payload),
    },
  )
}

function buildStreamHeaders(token: string, storeId?: string) {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream',
  }
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  if (storeId) {
    headers['X-Store-Id'] = String(storeId)
  }
  return headers
}

export async function streamAssistantChat(
  payload: AssistantChatRequest,
  token: string,
  storeId: string | undefined,
  handlers: AssistantStreamHandlers,
  signal?: AbortSignal,
) {
  const response = await fetch('/api/assistant/chat/stream', {
    method: 'POST',
    headers: buildStreamHeaders(token, storeId),
    body: JSON.stringify(payload),
    signal,
  })
  if (response.status === 429) {
    const retryAfter = response.headers.get('Retry-After')
    throw new ApiError(
      429,
      429,
      retryAfter
        ? `提问过于频繁，请 ${retryAfter} 秒后再试`
        : '提问过于频繁，请稍后再试',
    )
  }
  if (!response.ok) {
    const body = await response.json().catch(() => undefined) as { message?: string } | undefined
    throw new ApiError(response.status, response.status, body?.message ?? `HTTP ${response.status}`)
  }
  if (!response.body) {
    throw new ApiError(500, 500, '浏览器不支持流式响应')
  }
  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  const parser = createSseParser((event, data) => {
    if (event === 'meta' && data && typeof data === 'object') {
      const meta = data as { sessionId: string; userMessageId: string; mode: 'online' | 'offline' }
      handlers.onMeta?.(meta)
    } else if (event === 'delta' && data && typeof data === 'object') {
      const delta = (data as { delta?: string }).delta ?? ''
      if (delta) handlers.onDelta?.(delta)
    } else if (event === 'references' && data && typeof data === 'object') {
      handlers.onReferences?.((data as { references?: AssistantReference[] }).references ?? [])
    } else if (event === 'routes' && data && typeof data === 'object') {
      handlers.onRoutes?.((data as { routes?: AssistantRoute[] }).routes ?? [])
    } else if (event === 'done' && data && typeof data === 'object') {
      handlers.onDone?.(data as AssistantStreamDone)
    } else if (event === 'error' && data && typeof data === 'object') {
      handlers.onError?.((data as { message?: string }).message ?? '帮助助手暂时无法回答')
    }
  })
  while (true) {
    const { value, done } = await reader.read()
    if (done) break
    if (value) {
      parser.push(decoder.decode(value, { stream: true }))
    }
  }
  parser.push(decoder.decode())
  parser.flush()
}
