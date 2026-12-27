<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  fetchConsentContext,
  submitAuthorizeDecision,
  type ConsentContext,
} from '../../api/agent'
import { agentScopeLabel } from '../../utils/agent'
import { isAllowedOAuthRedirect } from '../../utils/redirect'
import ThemeToggle from '../../components/ThemeToggle.vue'

const route = useRoute()

function queryValue(key: string): string {
  const value = route.query[key]
  return typeof value === 'string' ? value : ''
}

const params = {
  clientId: queryValue('client_id'),
  redirectUri: queryValue('redirect_uri'),
  scope: queryValue('scope'),
  state: queryValue('state'),
  codeChallenge: queryValue('code_challenge'),
  codeChallengeMethod: queryValue('code_challenge_method'),
}

const loading = ref(true)
const loadError = ref('')
const context = ref<ConsentContext | null>(null)
const selectedStoreIds = ref<string[]>([])
const submitting = ref<'' | 'approve' | 'deny'>('')

const storeOptions = computed(() => context.value?.resourceScopeOptions?.store ?? [])
const storeIds = computed(() => storeOptions.value.map((option) => option.value))
const allSelected = computed(
  () => storeIds.value.length > 0 && selectedStoreIds.value.length === storeIds.value.length,
)
const canApprove = computed(
  () =>
    !loading.value &&
    !submitting.value &&
    !!context.value &&
    selectedStoreIds.value.length > 0,
)

async function load() {
  if (!params.clientId || !params.redirectUri) {
    loading.value = false
    loadError.value = '缺少必要的授权参数（client_id、redirect_uri），请从外部 Agent 应用重新发起授权。'
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    const data = await fetchConsentContext({
      clientId: params.clientId,
      redirectUri: params.redirectUri,
      scope: params.scope,
      state: params.state,
    })
    context.value = data
    const available = new Set((data.resourceScopeOptions?.store ?? []).map((option) => option.value))
    selectedStoreIds.value = (data.defaultResourceScopes?.store ?? []).filter((value) => available.has(value))
  } catch (error) {
    context.value = null
    loadError.value = error instanceof Error ? error.message : '加载授权信息失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function selectAll() {
  selectedStoreIds.value = [...storeIds.value]
}

function invertSelection() {
  const checked = new Set(selectedStoreIds.value)
  selectedStoreIds.value = storeIds.value.filter((id) => !checked.has(id))
}

async function decide(approved: boolean) {
  if (!context.value) return
  if (approved && selectedStoreIds.value.length === 0) {
    ElMessage.warning('请至少选择 1 家授权门店')
    return
  }
  submitting.value = approved ? 'approve' : 'deny'
  try {
    const response = await submitAuthorizeDecision({
      clientId: context.value.clientId || params.clientId,
      redirectUri: context.value.redirectUri || params.redirectUri,
      scope: params.scope || context.value.scopes.join(' '),
      state: context.value.state ?? params.state,
      codeChallenge: params.codeChallenge,
      codeChallengeMethod: params.codeChallengeMethod,
      approved,
      resourceScopes: { store: approved ? selectedStoreIds.value.map(String) : [] },
    })
    if (response.redirectUrl) {
      if (!isAllowedOAuthRedirect(response.redirectUrl)) {
        ElMessage.error('服务端返回的回调地址不合法，已阻止跳转')
        return
      }
      window.location.href = response.redirectUrl
      return
    }
    if (response.error) {
      ElMessage.error(response.errorDescription || `授权未完成：${response.error}`)
      return
    }
    if (approved) {
      ElMessage.error('授权已提交，但服务端未返回回调地址，请联系管理员')
    } else {
      ElMessage.info('已拒绝本次授权请求')
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交授权决定失败，请稍后重试')
  } finally {
    submitting.value = ''
  }
}

onMounted(load)
</script>

<template>
  <div class="consent-page">
    <div class="consent-theme"><ThemeToggle /></div>
    <div class="consent-card" v-loading="loading">
      <template v-if="loadError">
        <div class="eyebrow">AGENT ACCESS · OAUTH 2.1</div>
        <h1>无法完成授权</h1>
        <el-alert type="error" :closable="false" :title="loadError" show-icon />
        <div class="error-actions">
          <el-button v-if="params.clientId && params.redirectUri" @click="load">重试</el-button>
          <router-link class="back-link" to="/dashboard">返回工作台</router-link>
        </div>
      </template>

      <template v-else-if="context">
        <div class="eyebrow">AGENT ACCESS · OAUTH 2.1</div>
        <h1>授权外部 Agent 访问 ERP</h1>
        <p class="subtitle">
          <strong>{{ context.clientName }}</strong> 请求以你的身份只读访问
          <strong>{{ context.workspaceName }}</strong> 的业务数据。
        </p>

        <div class="grant-summary">
          <div class="summary-row">
            <span class="summary-label">请求应用</span>
            <span class="summary-value">
              {{ context.clientName }}
              <span class="muted">（{{ context.clientId }}）</span>
            </span>
          </div>
          <div class="summary-row">
            <span class="summary-label">所属集团</span>
            <span class="summary-value">{{ context.workspaceName }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">申请权限</span>
            <span class="summary-value scope-tags">
              <el-tag
                v-for="scope in context.scopes"
                :key="scope"
                size="small"
                :title="scope"
              >
                {{ agentScopeLabel(scope) }}
              </el-tag>
            </span>
          </div>
        </div>

        <el-alert
          class="readonly-alert"
          type="warning"
          :closable="false"
          show-icon
          title="仅限 L1 只读洞察，不可执行任何业务修改，客户手机号与身份证号将强制脱敏"
        />

        <section class="stores-section">
          <div class="stores-head">
            <div>
              <h2>授权门店范围</h2>
              <p class="stores-hint">
                该 Agent 仅能查询你勾选的门店；默认已选中推荐门店，可自行调整，至少选择 1 家。
              </p>
            </div>
            <div class="stores-actions">
              <el-button size="small" :disabled="allSelected || submitting !== ''" @click="selectAll">
                全选
              </el-button>
              <el-button size="small" :disabled="storeIds.length === 0 || submitting !== ''" @click="invertSelection">
                反选
              </el-button>
            </div>
          </div>

          <el-checkbox-group
            v-if="storeOptions.length"
            v-model="selectedStoreIds"
            class="store-options"
            :disabled="submitting !== ''"
          >
            <el-checkbox
              v-for="store in storeOptions"
              :key="store.value"
              :value="store.value"
              border
            >
              {{ store.label }}
              <span class="store-code">{{ store.value }}</span>
            </el-checkbox>
          </el-checkbox-group>
          <el-alert
            v-else
            type="info"
            :closable="false"
            title="当前账号没有可授权的门店，无法同意本次授权。"
          />

          <p class="selection-hint" :class="{ warning: selectedStoreIds.length === 0 }">
            已选择 {{ selectedStoreIds.length }} / {{ storeIds.length }} 家门店
            <template v-if="selectedStoreIds.length === 0 && storeIds.length > 0">
              ，至少选择 1 家后才能同意授权
            </template>
          </p>
        </section>

        <div class="actions">
          <el-button
            :loading="submitting === 'deny'"
            :disabled="submitting !== ''"
            @click="decide(false)"
          >
            拒绝授权
          </el-button>
          <el-button
            type="primary"
            :loading="submitting === 'approve'"
            :disabled="!canApprove"
            @click="decide(true)"
          >
            同意授权
          </el-button>
        </div>
        <p class="footnote">
          授权后可在「已授权 Agent 应用」中随时查看与撤销。若你未登录或登录已过期，请先完成登录后自动返回本页。
        </p>
      </template>
    </div>
  </div>
</template>

<style scoped>
.consent-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 32px 16px;
  box-sizing: border-box;
  background:
    radial-gradient(circle at 15% 10%, var(--color-accent-soft), transparent 42%),
    radial-gradient(circle at 85% 90%, var(--color-success-soft), transparent 40%),
    var(--color-bg-page);
}
.consent-theme {
  position: fixed;
  top: 16px;
  right: 20px;
}
.consent-card {
  width: min(640px, 100%);
  box-sizing: border-box;
  background: var(--color-bg-surface);
  padding: 32px;
  border-radius: var(--radius-xl);
  box-shadow: var(--shadow-pop);
  border: 1px solid var(--color-separator);
  min-height: 180px;
}
.consent-card :deep(.el-loading-mask) {
  border-radius: var(--radius-xl);
}
.eyebrow {
  font-size: var(--font-size-xs);
  letter-spacing: 0.08em;
  color: var(--color-text-tertiary);
  font-weight: var(--font-weight-semibold);
}
h1 {
  margin: 8px 0 10px;
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
}
.subtitle {
  margin: 0 0 20px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}
.grant-summary {
  border: 1px solid var(--color-separator);
  border-radius: var(--radius-md);
  background: var(--color-bg-subtle);
  padding: 12px 14px;
  display: grid;
  gap: 8px;
}
.summary-row {
  display: flex;
  align-items: baseline;
  gap: 12px;
  font-size: var(--font-size-sm);
}
.summary-label {
  width: 72px;
  flex-shrink: 0;
  color: var(--color-text-tertiary);
}
.summary-value {
  color: var(--color-text-primary);
  word-break: break-all;
}
.muted {
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
}
.scope-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.readonly-alert {
  margin-top: 16px;
}
.stores-section {
  margin-top: 20px;
}
.stores-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.stores-head h2 {
  margin: 0 0 4px;
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  color: var(--color-text-primary);
}
.stores-hint {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}
.stores-actions {
  display: flex;
  gap: 6px;
  flex-shrink: 0;
}
.store-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.store-options :deep(.el-checkbox) {
  margin-right: 0;
  height: auto;
  padding: 8px 12px;
  border-radius: var(--radius-sm);
}
.store-code {
  margin-left: 6px;
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
}
.selection-hint {
  margin: 10px 0 0;
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
}
.selection-hint.warning {
  color: var(--color-warning);
}
.actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 24px;
}
.actions .el-button {
  min-width: 112px;
  height: 38px;
  border-radius: var(--radius-md);
}
.footnote {
  margin: 16px 0 0;
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}
.error-actions {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-top: 18px;
}
.back-link {
  color: var(--el-color-primary);
  font-size: var(--font-size-sm);
  text-decoration: none;
}
.back-link:hover,
.back-link:focus-visible {
  text-decoration: underline;
}
@media (max-width: 720px) {
  .consent-card {
    padding: 24px 20px;
  }
  .actions {
    flex-direction: column-reverse;
  }
  .actions .el-button {
    width: 100%;
  }
}
</style>
