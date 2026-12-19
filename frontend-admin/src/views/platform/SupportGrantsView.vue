<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { useSessionStore } from '../../stores/session'

interface GrantView {
  id: string
  grantScope: string
  reason: string
  status: string
  effectiveStatus: string
  expiresAt?: string
  createdAt: string
}

const session = useSessionStore()
const grants = ref<GrantView[]>([])
const audits = ref<any[]>([])
const creating = ref(false)
const revoking = ref<string | null>(null)
const form = reactive({ grantScope: 'READ_ONLY', reason: '', durationHours: 2 })
const isGroupAdmin = computed(() => (session.user?.roles ?? []).includes('GROUP_ADMIN'))

async function load() {
  if (!isGroupAdmin.value) return
  try {
    ;[grants.value, audits.value] = await Promise.all([
      api<GrantView[]>('/api/support-grants'),
      api<any[]>('/api/support-grants/audits'),
    ])
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载失败')
  }
}

async function createGrant() {
  if (!form.reason.trim()) {
    ElMessage.warning('请填写授权原因')
    return
  }
  creating.value = true
  try {
    await api('/api/support-grants', {
      method: 'POST',
      body: JSON.stringify({ ...form, durationHours: Number(form.durationHours) }),
    })
    ElMessage.success('技术支持授权已创建')
    form.reason = ''
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建失败')
  } finally {
    creating.value = false
  }
}

async function revoke(grant: GrantView) {
  revoking.value = grant.id
  try {
    await api(`/api/support-grants/${grant.id}/revoke`, { method: 'POST' })
    ElMessage.success('授权已撤销，支持会话立即失效')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '撤销失败')
  } finally {
    revoking.value = null
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>技术支持授权</h2>
        <p>仅集团管理员可签发/撤销平台限时支持授权；平台人员进入后的操作全部标记 IMPERSONATED 并记入审计。</p>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>
    <el-alert v-if="!isGroupAdmin" type="warning" :closable="false"
              title="当前账号不是集团管理员，无法管理技术支持授权。" />
    <template v-else>
      <el-card>
        <template #header>签发授权</template>
        <el-form :inline="true" :model="form" @submit.prevent="createGrant">
          <el-form-item label="授权范围">
            <el-select v-model="form.grantScope" style="width: 170px">
              <el-option label="只读（READ_ONLY）" value="READ_ONLY" />
              <el-option label="受限写入（本期未开放）" value="LIMITED_WRITE" disabled />
            </el-select>
          </el-form-item>
          <el-form-item label="原因">
            <el-input v-model="form.reason" placeholder="如 排查工单结算异常" style="width: 240px" />
          </el-form-item>
          <el-form-item label="时长（小时）">
            <el-input-number v-model="form.durationHours" :min="1" :max="24" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="creating" @click="createGrant">签发授权</el-button>
          </el-form-item>
        </el-form>
      </el-card>
      <el-card class="section">
        <template #header>本租户授权单</template>
        <el-table :data="grants" size="small" empty-text="暂无授权">
          <el-table-column prop="grantScope" label="范围" width="130" />
          <el-table-column prop="reason" label="原因" min-width="180" />
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <el-tag :type="row.effectiveStatus === 'ACTIVE' ? 'success' : 'info'">
                {{ row.effectiveStatus === 'ACTIVE' ? '生效中' : row.effectiveStatus === 'REVOKED' ? '已撤销' : '已过期' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="expiresAt" label="到期时间" min-width="160" />
          <el-table-column label="操作" width="100">
            <template #default="{ row }">
              <el-button
                v-if="row.effectiveStatus === 'ACTIVE'"
                link
                type="danger"
                :loading="revoking === row.id"
                @click="revoke(row)"
              >
                撤销
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
      <el-card class="section">
        <template #header>平台支持操作审计（IMPERSONATED）</template>
        <el-table :data="audits" size="small" empty-text="暂无平台支持会话操作记录">
          <el-table-column prop="operator_name" label="平台人员" width="120" />
          <el-table-column prop="action" label="动作" width="150" />
          <el-table-column prop="summary" label="摘要" min-width="220" />
          <el-table-column prop="delegated_by_user_id" label="平台账号ID" width="120" />
          <el-table-column prop="created_at" label="时间" min-width="160" />
        </el-table>
      </el-card>
    </template>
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
h2 {
  margin: 0 0 6px;
  font-size: var(--font-size-xl);
  color: var(--color-text-primary);
}
.page-head p {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.section {
  margin-top: var(--space-4);
}
</style>
