<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useSessionStore } from '../stores/session'
import {
  deleteAssistantSession,
  fetchAssistantSession,
  fetchAssistantSessions,
  fetchAssistantSuggestions,
  postAssistantSession,
  streamAssistantChat,
  submitAssistantFeedback,
  validateQuestion,
  type AssistantMessage,
  type AssistantQuestion,
  type AssistantReference,
  type AssistantRoute,
  type AssistantSessionSummary,
  type AssistantStreamDone,
} from '../api/assistant'
import { ApiError } from '../api/client'
import { splitAssistantContent } from '../utils/assistantContent'

interface ChatBubble {
  id: string
  role: 'USER' | 'ASSISTANT'
  content: string
  references: AssistantReference[]
  routes: AssistantRoute[]
  fallbackMode?: string
  model?: string
  feedback?: 'UP' | 'DOWN' | null
  streaming?: boolean
  error?: string
  retryQuestion?: string
}

const route = useRoute()
const router = useRouter()
const session = useSessionStore()

const open = ref(false)
const loading = ref(false)
const suggestions = ref<AssistantQuestion[]>([])
const mode = ref<'online' | 'offline'>('offline')
const sessions = ref<AssistantSessionSummary[]>([])
const activeSessionId = ref<string>('')
const bubbles = ref<ChatBubble[]>([])
const question = ref('')
const sending = ref(false)
const streamingMessageId = ref('')
const historyDialog = ref(false)
const feedbackDialog = ref(false)
const feedbackTargetId = ref('')
const feedbackReason = ref('步骤不准')
const feedbackSubmitting = ref(false)
const messageListRef = ref<HTMLElement | null>(null)
let streamAbort: AbortController | null = null

const feedbackOptions = ['步骤不准', '找不到入口', '答非所问', '内容过时', '其他']
const currentPath = computed(() => route.fullPath)
const modeLabel = computed(() => (mode.value === 'online' ? 'AI 在线回答' : '离线检索模式'))

watch(
  () => route.fullPath,
  async (path) => {
    if (!open.value) return
    await loadSuggestions(path)
  },
)

async function toggleOpen() {
  open.value = !open.value
  if (open.value) {
    await Promise.all([loadSuggestions(currentPath.value), loadSessions()])
    await scrollToBottom()
  } else {
    cancelStreaming()
  }
}

async function loadSuggestions(path: string) {
  try {
    const response = await fetchAssistantSuggestions(path)
    suggestions.value = response.questions
    mode.value = response.mode
  } catch {
    suggestions.value = []
  }
}

async function loadSessions() {
  try {
    sessions.value = await fetchAssistantSessions()
  } catch {
    sessions.value = []
  }
}

async function selectSession(sessionId: string) {
  if (sending.value) return
  activeSessionId.value = sessionId
  historyDialog.value = false
  loading.value = true
  try {
    const detail = await fetchAssistantSession(sessionId)
    bubbles.value = detail.messages.map((item) => ({
      id: item.id,
      role: item.role,
      content: item.content,
      references: item.references ?? [],
      routes: item.routes ?? [],
      fallbackMode: item.fallbackMode,
      model: item.model,
      feedback: item.feedback ?? null,
      streaming: item.role === 'USER' ? undefined : undefined,
    }))
    await scrollToBottom()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载会话失败')
  } finally {
    loading.value = false
  }
}

async function startNewSession() {
  if (sending.value) return
  cancelStreaming()
  activeSessionId.value = ''
  bubbles.value = []
  question.value = ''
  historyDialog.value = false
}

async function deleteSession(item: AssistantSessionSummary) {
  if (sending.value) return
  try {
    await ElMessageBox.confirm(`确认删除会话“${item.title}”？删除后不可恢复。`, '删除会话', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteAssistantSession(item.id)
    sessions.value = sessions.value.filter((sessionItem) => sessionItem.id !== item.id)
    if (activeSessionId.value === item.id) {
      await startNewSession()
    }
    ElMessage.success('会话已删除')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除会话失败')
  }
}

async function ask(text?: string) {
  if (sending.value) return
  const target = (text ?? question.value).trim()
  const validation = validateQuestion(target)
  if (validation) {
    ElMessage.warning(validation)
    return
  }
  if (text) {
    question.value = text
  }
  const userBubble: ChatBubble = {
    id: `local-user-${Date.now()}`,
    role: 'USER',
    content: target,
    references: [],
    routes: [],
  }
  const assistantBubble: ChatBubble = {
    id: `local-assistant-${Date.now() + 1}`,
    role: 'ASSISTANT',
    content: '',
    references: [],
    routes: [],
    streaming: true,
    retryQuestion: target,
  }
  bubbles.value.push(userBubble, assistantBubble)
  question.value = ''
  sending.value = true
  streamingMessageId.value = assistantBubble.id
  await scrollToBottom()

  if (!activeSessionId.value) {
    try {
      const created = await postAssistantSession({
        title: target.slice(0, 32) || '新会话',
        lastPagePath: currentPath.value,
      })
      activeSessionId.value = created.id
      sessions.value = [created, ...sessions.value.filter((item) => item.id !== created.id)]
    } catch {
      // Session creation is retried implicitly by chat/stream when no sessionId is sent.
    }
  }

  streamAbort = new AbortController()
  let finalMessageId = ''
  try {
    await streamAssistantChat(
      {
        sessionId: activeSessionId.value || undefined,
        question: target,
        currentPath: currentPath.value,
      },
      session.token,
      session.user?.storeId,
      {
        onMeta(meta) {
          if (meta.sessionId) {
            activeSessionId.value = meta.sessionId
            if (!sessions.value.some((item) => item.id === meta.sessionId)) {
              sessions.value = [
                {
                  id: meta.sessionId,
                  title: target.slice(0, 32),
                  lastPagePath: currentPath.value,
                  messageCount: 2,
                  createdAt: new Date().toISOString(),
                  updatedAt: new Date().toISOString(),
                },
                ...sessions.value,
              ]
            }
          }
          mode.value = meta.mode
        },
        onDelta(delta) {
          assistantBubble.content += delta
          void scrollToBottom()
        },
        onReferences(references) {
          assistantBubble.references = references
        },
        onRoutes(routes) {
          assistantBubble.routes = routes
        },
        onDone(done: AssistantStreamDone) {
          finalMessageId = done.messageId
          assistantBubble.id = done.messageId
          if (typeof done.content === 'string') {
            assistantBubble.content = done.content
          }
          assistantBubble.fallbackMode = done.fallbackMode
          assistantBubble.model = done.model
          assistantBubble.streaming = false
          mode.value = done.mode
          void loadSessions()
        },
        onError(message) {
          assistantBubble.error = message || '帮助助手暂时无法回答'
          assistantBubble.streaming = false
        },
      },
      streamAbort.signal,
    )
  } catch (error) {
    assistantBubble.streaming = false
    if ((error as { name?: string }).name === 'AbortError') {
      if (!assistantBubble.content) {
        assistantBubble.content = '已取消本次回答。'
      }
    } else if (error instanceof ApiError) {
      assistantBubble.error = error.message
      ElMessage.error(error.message)
    } else {
      assistantBubble.error = error instanceof Error ? error.message : '请求失败，请稍后重试'
    }
  } finally {
    sending.value = false
    streamingMessageId.value = ''
    streamAbort = null
    const canRetryOffline = assistantBubble.fallbackMode === 'OFFLINE_SEARCH'
      || assistantBubble.fallbackMode === 'LLM_ERROR'
    assistantBubble.retryQuestion = (!finalMessageId || canRetryOffline) ? target : undefined
    await scrollToBottom()
  }
}

async function retryBubble(bubble: ChatBubble) {
  if (sending.value || !bubble.retryQuestion) return
  const index = bubbles.value.findIndex((item) => item.id === bubble.id)
  if (index >= 0) {
    bubbles.value.splice(index, 1)
    if (index > 0 && bubbles.value[index - 1]?.role === 'USER') {
      bubbles.value.splice(index - 1, 1)
    }
  }
  await ask(bubble.retryQuestion)
}

async function sendFeedback(bubble: ChatBubble, type: 'UP' | 'DOWN') {
  if (bubble.streaming || bubble.id.startsWith('local-')) {
    ElMessage.warning('请等待回答完成后再反馈')
    return
  }
  if (type === 'DOWN') {
    feedbackTargetId.value = bubble.id
    feedbackReason.value = '步骤不准'
    feedbackDialog.value = true
    return
  }
  await persistFeedback(bubble, 'UP')
}

async function persistFeedback(bubble: ChatBubble, type: 'UP' | 'DOWN', reason?: string) {
  feedbackSubmitting.value = true
  try {
    await submitAssistantFeedback(bubble.id, { feedback: type, reason })
    bubble.feedback = type
    feedbackDialog.value = false
    ElMessage.success(type === 'UP' ? '感谢您的认可' : '已记录反馈，我们会持续完善帮助内容')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交反馈失败')
  } finally {
    feedbackSubmitting.value = false
  }
}

async function confirmDownFeedback() {
  const bubble = bubbles.value.find((item) => item.id === feedbackTargetId.value)
  if (!bubble) return
  await persistFeedback(bubble, 'DOWN', feedbackReason.value)
}

function navigateTo(routeItem: AssistantRoute) {
  navigateToPath(routeItem.path)
}

function navigateToPath(path: string) {
  open.value = false
  void router.push(path)
}

function cancelStreaming() {
  if (streamAbort) {
    streamAbort.abort()
    streamAbort = null
  }
}

async function scrollToBottom() {
  await nextTick()
  if (messageListRef.value) {
    messageListRef.value.scrollTop = messageListRef.value.scrollHeight
  }
}

function handleKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    void ask()
  }
}

onBeforeUnmount(() => cancelStreaming())
</script>

<template>
  <div class="assistant-root">
    <el-button
      v-if="!open"
      class="assistant-fab"
      type="primary"
      circle
      aria-label="打开 ERP 帮助助手"
      title="ERP 帮助助手"
      @click="toggleOpen"
    >
      <span class="fab-glyph">?</span>
    </el-button>
    <el-button
      v-else
      class="assistant-fab assistant-fab-close"
      circle
      aria-label="收起 ERP 帮助助手"
      title="收起帮助助手"
      @click="toggleOpen"
    >
      <span class="fab-glyph">×</span>
    </el-button>

    <transition name="assistant-slide">
      <aside v-if="open" class="assistant-drawer" aria-label="ERP 帮助助手">
        <header class="assistant-header">
          <div class="assistant-title-group">
            <div class="assistant-title">ERP 帮助助手</div>
            <div class="assistant-subtitle">
              <el-tag size="small" :type="mode === 'online' ? 'success' : 'warning'" effect="light">
                {{ modeLabel }}
              </el-tag>
              <span>仅提供操作指引，不查询业务数据</span>
            </div>
          </div>
          <div class="assistant-header-actions">
            <el-button link size="small" @click="startNewSession">新建</el-button>
            <el-button link size="small" @click="historyDialog = true">历史</el-button>
          </div>
        </header>

        <div class="assistant-privacy" role="note">
          请勿输入客户手机号、身份证号等敏感信息
        </div>

        <div ref="messageListRef" class="assistant-messages">
          <div v-if="bubbles.length === 0" class="assistant-empty">
            <p class="empty-title">你好，我可以帮你了解系统操作流程</p>
            <p class="empty-desc">可以点击下方推荐问题，或直接输入你想了解的操作、拦截原因与业务口径。</p>
          </div>

          <div
            v-for="bubble in bubbles"
            :key="bubble.id"
            class="bubble-row"
            :class="bubble.role === 'USER' ? 'bubble-row-user' : 'bubble-row-assistant'"
          >
            <div class="bubble" :class="bubble.role === 'USER' ? 'bubble-user' : 'bubble-assistant'">
              <div class="bubble-content">
                <template v-for="(segment, segIndex) in splitAssistantContent(bubble.content)" :key="segIndex">
                  <button
                    v-if="!bubble.streaming && segment.type === 'link' && segment.path"
                    type="button"
                    class="content-link"
                    @click="navigateToPath(segment.path)"
                  >
                    {{ segment.text }}
                  </button>
                  <template v-else>{{ segment.text }}</template>
                </template>
              </div>
              <div v-if="bubble.role === 'ASSISTANT' && bubble.streaming && !bubble.content" class="bubble-typing">
                正在整理帮助内容…
              </div>
              <div v-if="bubble.error" class="bubble-error">
                <span>{{ bubble.error }}</span>
                <el-button
                  v-if="bubble.retryQuestion"
                  link
                  type="primary"
                  size="small"
                  @click="retryBubble(bubble)"
                >
                  重试
                </el-button>
              </div>
              <template v-if="bubble.role === 'ASSISTANT' && !bubble.streaming">
                <div v-if="bubble.fallbackMode === 'OFFLINE_SEARCH' || bubble.fallbackMode === 'LLM_ERROR'" class="bubble-mode">
                  <el-tag size="small" type="warning" effect="plain">
                    {{ bubble.fallbackMode === 'LLM_ERROR' ? 'AI 暂不可用，已降级为离线检索' : '离线检索模式' }}
                  </el-tag>
                  <el-button
                    v-if="bubble.retryQuestion"
                    link
                    type="primary"
                    size="small"
                    @click="retryBubble(bubble)"
                  >
                    重试 AI 回答
                  </el-button>
                </div>
                <div v-if="bubble.routes.length > 0" class="bubble-routes">
                  <button
                    v-for="routeItem in bubble.routes"
                    :key="routeItem.path"
                    type="button"
                    class="route-card"
                    @click="navigateTo(routeItem)"
                  >
                    <span class="route-title">{{ routeItem.title }}</span>
                    <span class="route-path">{{ routeItem.path }}</span>
                  </button>
                </div>
                <details v-if="bubble.references.length > 0" class="bubble-references">
                  <summary>参考章节（{{ bubble.references.length }}）</summary>
                  <ul>
                    <li v-for="reference in bubble.references" :key="`${reference.docId}-${reference.sectionId}`">
                      {{ reference.docTitle }} · {{ reference.sectionTitle }}
                    </li>
                  </ul>
                </details>
                <div class="bubble-actions">
                  <button
                    type="button"
                    class="feedback-button"
                    :class="{ active: bubble.feedback === 'UP' }"
                    :aria-label="bubble.feedback === 'UP' ? '已点赞' : '点赞'"
                    @click="sendFeedback(bubble, 'UP')"
                  >
                    有用
                  </button>
                  <button
                    type="button"
                    class="feedback-button"
                    :class="{ active: bubble.feedback === 'DOWN' }"
                    :aria-label="bubble.feedback === 'DOWN' ? '已点踩' : '点踩'"
                    @click="sendFeedback(bubble, 'DOWN')"
                  >
                    没用
                  </button>
                </div>
              </template>
            </div>
          </div>
        </div>

        <div class="assistant-suggestions">
          <button
            v-for="item in suggestions"
            :key="item.id"
            type="button"
            class="suggestion-chip"
            :disabled="sending"
            @click="ask(item.question)"
          >
            {{ item.question }}
          </button>
        </div>

        <footer class="assistant-input">
          <el-input
            v-model="question"
            type="textarea"
            :rows="2"
            resize="none"
            maxlength="1000"
            show-word-limit
            placeholder="输入你的问题，例如：新车交车需要满足什么条件？"
            @keydown="handleKeydown"
          />
          <div class="input-actions">
            <span class="input-tip">Enter 发送，Shift + Enter 换行</span>
            <el-button type="primary" :loading="sending" @click="ask()">发送</el-button>
          </div>
        </footer>
      </aside>
    </transition>

    <el-dialog v-model="historyDialog" title="我的历史会话" width="460px" append-to-body>
      <div v-if="sessions.length === 0" class="history-empty">暂无历史会话</div>
      <ul v-else class="history-list">
        <li
          v-for="item in sessions"
          :key="item.id"
          class="history-item"
          :class="{ active: item.id === activeSessionId }"
        >
          <button type="button" class="history-main" @click="selectSession(item.id)">
            <span class="history-title">{{ item.title }}</span>
            <span class="history-meta">{{ item.messageCount }} 条消息 · {{ item.updatedAt }}</span>
          </button>
          <el-button link type="danger" size="small" @click="deleteSession(item)">删除</el-button>
        </li>
      </ul>
    </el-dialog>

    <el-dialog v-model="feedbackDialog" title="请选择反馈原因" width="420px" append-to-body>
      <el-radio-group v-model="feedbackReason" class="feedback-options">
        <el-radio v-for="option in feedbackOptions" :key="option" :value="option">{{ option }}</el-radio>
      </el-radio-group>
      <template #footer>
        <el-button @click="feedbackDialog = false">取消</el-button>
        <el-button type="primary" :loading="feedbackSubmitting" @click="confirmDownFeedback">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.assistant-root {
  position: fixed;
  inset: 0;
  pointer-events: none;
  z-index: 2000;
}
.assistant-fab {
  position: fixed;
  right: var(--space-6);
  bottom: var(--space-6);
  width: 52px;
  height: 52px;
  pointer-events: auto;
  box-shadow: var(--shadow-pop);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  transition: transform var(--motion-fast) var(--ease-standard);
}
.assistant-fab:hover {
  transform: translateY(-2px);
}
.assistant-fab-close {
  right: calc(min(420px, 100vw - 32px) + var(--space-4));
  top: var(--space-4);
  bottom: auto;
  width: 36px;
  height: 36px;
  font-size: var(--font-size-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  border-color: var(--color-separator-strong);
}
.fab-glyph {
  line-height: 1;
}
.assistant-drawer {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  width: min(420px, 100vw);
  display: flex;
  flex-direction: column;
  background: var(--color-bg-surface);
  border-left: 1px solid var(--color-separator);
  box-shadow: var(--shadow-pop);
  pointer-events: auto;
}
.assistant-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-4);
  border-bottom: 1px solid var(--color-separator);
  background: var(--color-bg-surface);
}
.assistant-title-group {
  min-width: 0;
}
.assistant-title {
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  color: var(--color-text-primary);
}
.assistant-subtitle {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-1);
  font-size: var(--font-size-xs);
  color: var(--color-text-tertiary);
}
.assistant-header-actions {
  display: flex;
  align-items: center;
  gap: var(--space-1);
  flex-shrink: 0;
}
.assistant-privacy {
  padding: var(--space-2) var(--space-4);
  font-size: var(--font-size-xs);
  color: var(--color-warning);
  background: var(--color-warning-soft-bg);
  border-bottom: 1px solid var(--color-separator);
}
.assistant-messages {
  flex: 1 1 auto;
  overflow-y: auto;
  padding: var(--space-4);
  background: var(--color-bg-subtle);
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}
.assistant-empty {
  margin: auto 0;
  padding: var(--space-6) var(--space-2);
  text-align: center;
  color: var(--color-text-secondary);
}
.empty-title {
  margin: 0 0 var(--space-2);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--color-text-primary);
}
.empty-desc {
  margin: 0;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}
.bubble-row {
  display: flex;
}
.bubble-row-user {
  justify-content: flex-end;
}
.bubble-row-assistant {
  justify-content: flex-start;
}
.bubble {
  max-width: 92%;
  padding: var(--space-3);
  border-radius: var(--radius-lg);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
  color: var(--color-text-primary);
}
.bubble-user {
  background: var(--color-accent-soft);
  border: 1px solid var(--color-separator);
  border-bottom-right-radius: var(--radius-sm);
}
.bubble-assistant {
  background: var(--color-bg-surface);
  border: 1px solid var(--color-separator);
  border-bottom-left-radius: var(--radius-sm);
  box-shadow: var(--shadow-card);
}
.bubble-content {
  white-space: pre-wrap;
  word-break: break-word;
}
.content-link {
  display: inline;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--color-accent-default);
  font: inherit;
  text-decoration: underline;
  text-underline-offset: 2px;
  cursor: pointer;
}
.content-link:hover {
  color: var(--color-accent-hover);
}
.bubble-typing {
  margin-top: var(--space-2);
  font-size: var(--font-size-xs);
  color: var(--color-text-tertiary);
}
.bubble-error {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin-top: var(--space-2);
  font-size: var(--font-size-xs);
  color: var(--color-danger);
}
.bubble-mode {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-3);
}
.bubble-routes {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  margin-top: var(--space-3);
}
.route-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
  width: 100%;
  padding: var(--space-2) var(--space-3);
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-separator);
  border-radius: var(--radius-md);
  color: var(--color-text-primary);
  font-size: var(--font-size-sm);
  cursor: pointer;
  transition: border-color var(--motion-fast) var(--ease-standard),
    background var(--motion-fast) var(--ease-standard);
}
.route-card:hover {
  border-color: var(--color-accent-default);
  background: var(--color-accent-soft);
}
.route-title {
  font-weight: var(--font-weight-medium);
}
.route-path {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  color: var(--color-text-tertiary);
}
.bubble-references {
  margin-top: var(--space-3);
  font-size: var(--font-size-xs);
  color: var(--color-text-secondary);
}
.bubble-references summary {
  cursor: pointer;
  color: var(--color-text-secondary);
}
.bubble-references ul {
  margin: var(--space-2) 0 0;
  padding-left: var(--space-4);
}
.bubble-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin-top: var(--space-3);
  padding-top: var(--space-2);
  border-top: 1px solid var(--color-separator);
}
.feedback-button {
  padding: 2px var(--space-2);
  border: 1px solid var(--color-separator);
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
  cursor: pointer;
}
.feedback-button:hover {
  border-color: var(--color-accent-default);
  color: var(--color-accent-default);
}
.feedback-button.active {
  background: var(--color-accent-soft);
  border-color: var(--color-accent-default);
  color: var(--color-accent-default);
}
.assistant-suggestions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  padding: var(--space-3) var(--space-4);
  border-top: 1px solid var(--color-separator);
  background: var(--color-bg-surface);
}
.suggestion-chip {
  padding: 5px var(--space-3);
  border: 1px solid var(--color-separator-strong);
  border-radius: var(--radius-pill);
  background: var(--color-bg-subtle);
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
  cursor: pointer;
  transition: border-color var(--motion-fast) var(--ease-standard),
    color var(--motion-fast) var(--ease-standard);
}
.suggestion-chip:hover:not(:disabled) {
  border-color: var(--color-accent-default);
  color: var(--color-accent-default);
}
.suggestion-chip:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.assistant-input {
  padding: var(--space-3) var(--space-4) var(--space-4);
  border-top: 1px solid var(--color-separator);
  background: var(--color-bg-surface);
}
.input-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-top: var(--space-2);
}
.input-tip {
  font-size: var(--font-size-xs);
  color: var(--color-text-tertiary);
}
.history-empty {
  padding: var(--space-6) 0;
  text-align: center;
  color: var(--color-text-tertiary);
}
.history-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}
.history-item {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-2) var(--space-3);
  border: 1px solid var(--color-separator);
  border-radius: var(--radius-md);
  background: var(--color-bg-subtle);
}
.history-item.active {
  border-color: var(--color-accent-default);
  background: var(--color-accent-soft);
}
.history-main {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  border: none;
  background: transparent;
  color: inherit;
  cursor: pointer;
  text-align: left;
}
.history-title {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--font-size-sm);
  color: var(--color-text-primary);
}
.history-meta {
  font-size: var(--font-size-xs);
  color: var(--color-text-tertiary);
}
.feedback-options {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--space-2);
}
.assistant-slide-enter-active,
.assistant-slide-leave-active {
  transition: transform var(--motion-base) var(--ease-standard),
    opacity var(--motion-base) var(--ease-standard);
}
.assistant-slide-enter-from,
.assistant-slide-leave-to {
  transform: translateX(24px);
  opacity: 0;
}
@media (prefers-reduced-motion: reduce) {
  .assistant-fab,
  .assistant-slide-enter-active,
  .assistant-slide-leave-active {
    transition: none;
  }
}
@media (max-width: 720px) {
  .assistant-fab {
    right: var(--space-4);
    bottom: var(--space-4);
  }
  .assistant-fab-close {
    right: var(--space-3);
    top: var(--space-3);
  }
}
</style>
