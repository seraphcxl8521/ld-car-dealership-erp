import { describe, expect, it } from 'vitest'
import { createSseParser, parseSseBlock, validateQuestion } from './assistant'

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
