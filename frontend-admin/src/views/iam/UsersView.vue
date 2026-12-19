<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { IamUser } from '../../api/types'
import StatusTag from '../../components/StatusTag.vue'

const users = ref<IamUser[]>([])
const roles = ref<Array<Record<string, unknown>>>([])
const stores = ref<Array<Record<string, unknown>>>([])
const loading = ref(false)
const acting = ref<string | null>(null)
const roleDialog = ref(false)
const roleTarget = ref<IamUser | null>(null)
const roleForm = reactive({ roleIds: [] as string[], scopeStoreId: '0' })
const brandDialog = ref(false)
const brandStoreId = ref('1101')
const brandRows = ref<Array<Record<string, unknown>>>([])

async function load() {
  loading.value = true
  try {
    ;[users.value, roles.value, stores.value] = await Promise.all([
      api<IamUser[]>('/api/iam/users'),
      api<Array<Record<string, unknown>>>('/api/iam/roles'),
      api<Array<Record<string, unknown>>>('/api/iam/stores'),
    ])
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载员工列表失败')
  } finally {
    loading.value = false
  }
}

async function toggleStatus(row: IamUser) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  acting.value = row.id
  try {
    await api(`/api/iam/users/${row.id}/status`, {
      method: 'POST',
      body: JSON.stringify({ status: next }),
    })
    ElMessage.success(next === 'ACTIVE' ? '员工已启用' : '员工已停用并踢下线')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '状态更新失败')
  } finally {
    acting.value = null
  }
}

async function kickOut(row: IamUser) {
  acting.value = row.id
  try {
    await api(`/api/iam/users/${row.id}/kick-out`, { method: 'POST' })
    ElMessage.success('已强制踢下线并递增 token_version')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '踢下线失败')
  } finally {
    acting.value = null
  }
}

function openRoles(row: IamUser) {
  roleTarget.value = row
  roleForm.roleIds = row.roles.map((item) => String(item.role_id))
  roleForm.scopeStoreId = row.roles[0] ? String(row.roles[0].scope_store_id) : '0'
  roleDialog.value = true
}

async function saveRoles() {
  if (!roleTarget.value) return
  acting.value = roleTarget.value.id
  try {
    await api(`/api/iam/users/${roleTarget.value.id}/roles`, {
      method: 'PUT',
      body: JSON.stringify({
        roleIds: roleForm.roleIds.map(Number),
        scopeStoreId: Number(roleForm.scopeStoreId),
      }),
    })
    ElMessage.success('角色已更新，旧会话立即失效')
    roleDialog.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '角色更新失败')
  } finally {
    acting.value = null
  }
}

async function loadBrands() {
  try {
    const data = await api<{ brands: Array<Record<string, unknown>> }>(
      `/api/iam/stores/${brandStoreId.value}/brands`,
    )
    brandRows.value = data.brands
    brandDialog.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载门店品牌失败')
  }
}

async function saveBrands() {
  try {
    await api(`/api/iam/stores/${brandStoreId.value}/brands`, {
      method: 'PUT',
      body: JSON.stringify({
        grants: brandRows.value.map((row) => ({
          brandId: Number(row.brand_id),
          status: row.status,
        })),
      }),
    })
    ElMessage.success('门店授权品牌已保存')
    brandDialog.value = false
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存门店品牌失败')
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>员工角色与踢下线管理</h2>
        <p>维护员工角色与门店授权品牌；禁止停用租户内最后一个活跃 GROUP_ADMIN。</p>
      </div>
      <div class="head-actions">
        <el-select v-model="brandStoreId" style="width: 150px">
          <el-option
            v-for="store in stores"
            :key="String(store.id)"
            :label="String(store.store_name)"
            :value="String(store.id)"
          />
        </el-select>
        <el-button @click="loadBrands">门店授权品牌</el-button>
        <el-button @click="load" :loading="loading">刷新</el-button>
      </div>
    </div>

    <el-table v-loading="loading" :data="users" size="small" empty-text="暂无员工">
      <el-table-column prop="username" label="账号" min-width="130" />
      <el-table-column prop="real_name" label="姓名" min-width="120" />
      <el-table-column prop="store_name" label="主门店" min-width="130" />
      <el-table-column label="角色">
        <template #default="{ row }">
          <el-tag v-for="role in row.roles" :key="role.role_id" class="role-tag" type="info">
            {{ role.role_name }}（{{ role.scope_store_id === '0' ? '全集团' : `门店 ${role.scope_store_id}` }}）
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column prop="token_version" label="令牌版本" width="100" />
      <el-table-column label="操作" min-width="220">
        <template #default="{ row }">
          <el-button link type="primary" @click="openRoles(row)">分配角色</el-button>
          <el-button link type="warning" :loading="acting === row.id" @click="kickOut(row)">踢下线</el-button>
          <el-button
            link
            :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
            :loading="acting === row.id"
            @click="toggleStatus(row)"
          >
            {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="roleDialog" title="分配角色" width="520px">
      <el-form label-width="100px">
        <el-form-item label="员工">{{ roleTarget?.real_name }}（{{ roleTarget?.username }}）</el-form-item>
        <el-form-item label="角色">
          <el-checkbox-group v-model="roleForm.roleIds">
            <el-checkbox v-for="role in roles" :key="String(role.id)" :value="String(role.id)">
              {{ role.role_name }}（{{ role.role_code }}）
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="生效门店">
          <el-select v-model="roleForm.scopeStoreId" style="width: 180px">
            <el-option label="全集团（0）" value="0" />
            <el-option
              v-for="store in stores"
              :key="String(store.id)"
              :label="String(store.store_name)"
              :value="String(store.id)"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleDialog = false">取消</el-button>
        <el-button type="primary" :loading="acting === roleTarget?.id" @click="saveRoles">保存角色</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="brandDialog" title="门店授权品牌" width="600px">
      <el-table :data="brandRows" size="small">
        <el-table-column prop="brand_name" label="品牌" min-width="120" />
        <el-table-column prop="brand_code" label="编码" min-width="120" />
        <el-table-column label="授权状态" width="160">
          <template #default="{ row }">
            <el-select v-model="row.status" style="width: 120px">
              <el-option label="有效" value="ACTIVE" />
              <el-option label="停用" value="INACTIVE" />
            </el-select>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="brandDialog = false">取消</el-button>
        <el-button type="primary" @click="saveBrands">保存授权</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: 18px;
}
h2,
.page-head h2 {
  margin: 0 0 4px;
  font-size: var(--font-size-xl);
  color: var(--color-text-primary);
}
.page-head p {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.head-actions {
  display: flex;
  gap: var(--space-2);
  flex-wrap: wrap;
  align-items: center;
}
.role-tag {
  margin: 2px;
}
</style>
