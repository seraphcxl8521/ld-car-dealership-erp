<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { platformApi } from '../../api/platformClient'
import { useSessionStore } from '../../stores/session'

interface GrantView {
  id: string
  targetTenantId: string
  tenantName: string
  grantScope: string
  reason: string
  status: string
  effectiveStatus: string
  expiresAt?: string
  createdAt: string
}

const router = useRouter()
const session = useSessionStore()
const grants = ref<GrantView[]>([])
const loading = ref(false)
const entering = ref<string | null>(null)

async function load() {
  loading.value = true
  try {
    grants.value = await platformApi<GrantView[]>('/api/platform/support-grants')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function impersonate(grant: GrantView) {
  entering.value = grant.id
  try {
    const result = await platformApi<{ token: string; tenantId: string; tenantName: string }>(
      `/api/platform/support-grants/${grant.id}/impersonate`,
      { method: 'POST' },
    )
    await session.adoptToken(result.token)
    ElMessage.success(`已以只读支持会话进入 ${result.tenantName}`)
    await router.push('/dashboard')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '进入失败')
  } finally {
    entering.value = null
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>技术支持授权</h2>
        <p>租户主动签发的限时授权；READ_ONLY 授权可只读进入租户，LIMITED_WRITE 本期未开放。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>
    <el-card>
      <el-table v-loading="loading" :data="grants" size="small" empty-text="暂无租户签发的支持授权">
        <el-table-column prop="tenantName" label="租户" min-width="140" />
        <el-table-column prop="grantScope" label="范围" width="120" />
        <el-table-column prop="reason" label="原因" min-width="160" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="row.effectiveStatus === 'ACTIVE' ? 'success' : 'info'">
              {{ row.effectiveStatus === 'ACTIVE' ? '生效中' : row.effectiveStatus === 'REVOKED' ? '已撤销' : '已过期' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="expiresAt" label="到期时间" min-width="160" />
        <el-table-column label="操作" width="150">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :disabled="row.effectiveStatus !== 'ACTIVE' || row.grantScope !== 'READ_ONLY'"
              :loading="entering === row.id"
              @click="impersonate(row)"
            >
              只读进入
            </el-button>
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
</style>
