<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchAgentGrants,
  revokeAgentGrant,
  type AgentGrantView,
} from '../../api/agent'
import { agentScopeLabel } from '../../utils/agent'

const grants = ref<AgentGrantView[]>([])
const loading = ref(false)
const loadError = ref('')
const revokingId = ref<number | string | null>(null)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    grants.value = await fetchAgentGrants()
  } catch (error) {
    grants.value = []
    loadError.value = error instanceof Error ? error.message : '加载已授权应用失败'
    ElMessage.error(loadError.value)
  } finally {
    loading.value = false
  }
}

function statusLabel(status: string): string {
  if (status === 'ACTIVE') return '生效中'
  if (status === 'REVOKED') return '已撤销'
  return status
}

function storeSummary(values: string[] | null | undefined): string {
  if (!values || values.length === 0) return '0 家'
  return `${values.length} 家（${values.join('、')}）`
}

async function revoke(row: AgentGrantView) {
  try {
    await ElMessageBox.confirm(
      `确认撤销「${row.clientName}」的授权吗？撤销后该应用持有的访问令牌与刷新令牌将立即失效。`,
      '撤销授权',
      {
        type: 'warning',
        confirmButtonText: '撤销授权',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }
  revokingId.value = row.id
  try {
    await revokeAgentGrant(row.id)
    ElMessage.success('授权已撤销')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '撤销授权失败，请稍后重试')
  } finally {
    revokingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>已授权 Agent 应用</h2>
        <p>
          仅展示当前账号本人的外部 Agent 授权。授权仅限 L1 只读洞察，不会返回客户明文手机号与身份证号；撤销后对应令牌立即失效。
        </p>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-alert
      v-if="loadError"
      class="section"
      type="error"
      :closable="false"
      show-icon
      :title="loadError"
    />

    <el-card>
      <el-table v-loading="loading" :data="grants" size="small" empty-text="尚未授权任何 Agent 应用">
        <el-table-column prop="clientName" label="应用名称" min-width="150" />
        <el-table-column prop="clientId" label="客户端 ID" min-width="190" show-overflow-tooltip />
        <el-table-column label="权限范围" min-width="130">
          <template #default="{ row }">
            <div class="scope-tags">
              <el-tag
                v-for="scope in row.scopes"
                :key="scope"
                size="small"
                :title="scope"
              >
                {{ agentScopeLabel(scope) }}
              </el-tag>
              <span v-if="!row.scopes?.length" class="muted">-</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="授权门店" min-width="180">
          <template #default="{ row }">
            {{ storeSummary(row.resourceScopes?.store) }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'" size="small">
              {{ statusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="授权时间" min-width="160">
          <template #default="{ row }">{{ row.createdAt || '-' }}</template>
        </el-table-column>
        <el-table-column prop="lastUsedAt" label="最近调用时间" min-width="160">
          <template #default="{ row }">{{ row.lastUsedAt || '尚未调用' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'ACTIVE'"
              link
              type="danger"
              :loading="revokingId === row.id"
              @click="revoke(row)"
            >
              撤销授权
            </el-button>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: var(--space-6);
}
.page-head h2 {
  margin: 0 0 6px;
  font-size: var(--font-size-xl);
  color: var(--color-text-primary);
}
.page-head p {
  margin: 0;
  max-width: 760px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}
.section {
  margin-bottom: var(--space-4);
}
.scope-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.muted {
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
}
</style>
