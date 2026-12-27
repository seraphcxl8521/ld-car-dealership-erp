import { describe, expect, it } from 'vitest'
import { splitAssistantContent } from '@cxl-ai/ai-assistant-vue'

describe('assistant content rendering', () => {
  it('keeps step lines and turns route markdown into clickable links', () => {
    const segments = splitAssistantContent('1. 进入“[客户主档](/master/customers)”，点击“新建客户”。\n2. 填写姓名。')
    expect(segments[0]).toEqual({ type: 'text', text: '1. 进入“' })
    expect(segments[1]).toEqual({ type: 'link', text: '客户主档', path: '/master/customers' })
    expect(segments[2]).toEqual({ type: 'text', text: '”，点击“新建客户”。\n2. 填写姓名。' })
  })

  it('leaves plain text unchanged', () => {
    expect(splitAssistantContent('纯文本')).toEqual([{ type: 'text', text: '纯文本' }])
  })
})
