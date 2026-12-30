import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { createSseParser, parseSseBlock, validateQuestion } from '@cxl-ai/ai-assistant-vue'
import { createErpAssistantClient } from './assistant'
import { useSessionStore } from '../stores/session'

describe('assistant SSE parser', () => {
  it('parses complete event blocks with JSON payloads', () => {
    const events: Array<{ event: string; data: unknown }> = []
    const parser = createSseParser((event, data) => events.push({ event, data }))
    parser.push('event:meta\ndata:{"sessionId":"1","mode":"offline"}\n\n')
    parser.push('event:delta\ndata:{"delta":"hello"}\n\nevent:done\ndata:{"messageId":"2"}')
    parser.flush()
    expect(events).toHaveLength(3)
    expect(events[0]).toEqual({ event: 'meta', data: { sessionId: '1', mode: 'offline' } })
    expect(events[1]).toEqual({ event: 'delta', data: { delta: 'hello' } })
    expect(events[2]).toEqual({ event: 'done', data: { messageId: '2' } })
  })

  it('handles CRLF separators and multi-line data', () => {
    const parsed = parseSseBlock('event:delta\r\ndata:{"delta":"a"}\r\ndata:{"delta":"b"}')
    expect(parsed?.event).toBe('delta')
    expect(parsed?.data).toBe('{"delta":"a"}\n{"delta":"b"}')
  })
})

describe('assistant input validation', () => {
  it('rejects blank and overly long questions', () => {
    expect(validateQuestion('   ')).toBe('请输入您想了解的问题')
    expect(validateQuestion('问'.repeat(1001))).toBe('问题不能超过 1000 字')
    expect(validateQuestion('怎么交车')).toBeNull()
  })
})

describe('assistant client integration', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('uses the authenticated client with api envelope unwrapping', async () => {
    const session = useSessionStore()
    session.token = 'tkn'
    session.user = { storeId: 1102 } as never
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({
        code: 0,
        message: 'OK',
        data: { questions: [], mode: 'offline', currentPath: '/master/customers' },
      }), { status: 200 })),
    )
    const client = createErpAssistantClient()
    const result = await client.fetchSuggestions('/master/customers')
    expect(result.currentPath).toBe('/master/customers')
    const [url, init] = (fetch as unknown as ReturnType<typeof vi.fn>).mock.calls[0]
    const parsed = new URL(String(url), 'http://localhost')
    expect(parsed.pathname).toBe('/api/assistant/suggestions')
    expect(parsed.searchParams.get('currentPath')).toBe('/master/customers')
    const headers = init?.headers as Record<string, string>
    expect(headers.Authorization).toBe('Bearer tkn')
    expect(headers['X-Store-Id']).toBe('1102')
    expect(headers['X-Tenant-Id']).toBeUndefined()
  })
})
