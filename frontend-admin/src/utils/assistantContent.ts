export interface AssistantContentSegment {
  type: 'text' | 'link'
  text: string
  path?: string
}

export function splitAssistantContent(content: string): AssistantContentSegment[] {
  const segments: AssistantContentSegment[] = []
  const pattern = /\[([^\]]+)\]\((\/[^)\s]*)\)/g
  let lastIndex = 0
  let match: RegExpExecArray | null
  while ((match = pattern.exec(content)) !== null) {
    if (match.index > lastIndex) {
      segments.push({ type: 'text', text: content.slice(lastIndex, match.index) })
    }
    segments.push({ type: 'link', text: match[1], path: match[2] })
    lastIndex = match.index + match[0].length
  }
  if (lastIndex < content.length) {
    segments.push({ type: 'text', text: content.slice(lastIndex) })
  }
  return segments
}
