<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { platformApi } from '../../api/platformClient'

interface TenantRow {
  id: string
  tenantCode: string
  tenantName: string
  status: string
  effectiveStatus: string
  contactName?: string
  contactMobile?: string
  planName?: string
  maxStores?: number
  maxUsers?: number
  expiredAt?: string
  storeCount: number
  userCount: number
}

interface PlanRow {
  id: string
  plan_code: string
  plan_name: string
  default_max_stores: number
  default_max_users: number
}

const router = useRouter()
const tenants = ref<TenantRow[]>([])
const plans = ref<PlanRow[]>([])
const creating = ref(false)
const demoMode = import.meta.env.VITE_DEMO_MODE === 'true'
const form = reactive({
  tenantCode: '',
  tenantName: '',
  contactName: '',
  contactMobile: '',
  planId: '',
  maxStores: 2,
  maxUsers: 20,
  expiredAt: '2027-12-31 23:59:59',
  firstStoreCode: 'S1',
  firstStoreName: '首店',
  adminUsername: '',
  adminPassword: demoMode ? 'demo1234' : '',
  adminRealName: '',
})

async function load() {
  ;[tenants.value, plans.value] = await Promise.all([
    platformApi<TenantRow[]>('/api/platform/tenants'),
    platformApi<PlanRow[]>('/api/platform/plans'),
  ])
  if (!form.planId && plans.value.length) {
    form.planId = plans.value[0].id
  }
}

async function createTenant() {
  if (!form.tenantCode.trim() || !form.tenantName.trim() || !form.adminUsername.trim()) {
    ElMessage.warning('请填写租户编码、名称与管理员账号')
    return
  }
  creating.value = true
  try {
    await platformApi('/api/platform/tenants', {
      method: 'POST',
      body: JSON.stringify({
        ...form,
        planId: form.planId ? Number(form.planId) : null,
        maxStores: Number(form.maxStores),
        maxUsers: Number(form.maxUsers),
      }),
    })
    ElMessage.success('租户已开通：门店、9 个内置角色与集团管理员已初始化')
    form.tenantCode = ''
    form.tenantName = ''
    form.adminUsername = ''
    form.adminRealName = ''
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '开通失败')
  } finally {
    creating.value = false
  }
}

async function suspend(row: TenantRow) {
  try {
    await platformApi(`/api/platform/tenants/${row.id}/suspend`, { method: 'POST' })
    ElMessage.success('租户已暂停')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

async function resume(row: TenantRow) {
  try {
    await platformApi(`/api/platform/tenants/${row.id}/resume`, { method: 'POST' })
    ElMessage.success('租户已恢复')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>租户管理</h2>
        <p>开通车行集团租户、管理套餐配额与生命周期；平台默认无法查看租户业务数据。</p>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-card>
      <template #header>开通租户</template>
      <el-form :inline="true" :model="form" @submit.prevent="createTenant">
        <el-form-item label="租户编码">
          <el-input v-model="form.tenantCode" placeholder="如 TENANT_C" style="width: 150px" />
        </el-form-item>
        <el-form-item label="集团名称">
          <el-input v-model="form.tenantName" placeholder="如 南方汽车集团" style="width: 170px" />
        </el-form-item>
        <el-form-item label="联系人">
          <el-input v-model="form.contactName" style="width: 110px" />
        </el-form-item>
        <el-form-item label="手机">
          <el-input v-model="form.contactMobile" style="width: 130px" />
        </el-form-item>
        <el-form-item label="套餐">
          <el-select v-model="form.planId" style="width: 150px">
            <el-option v-for="p in plans" :key="p.id" :label="`${p.plan_name} (${p.plan_code})`" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="门店上限">
          <el-input-number v-model="form.maxStores" :min="1" />
        </el-form-item>
        <el-form-item label="用户上限">
          <el-input-number v-model="form.maxUsers" :min="1" />
        </el-form-item>
        <el-form-item label="到期时间">
          <el-input v-model="form.expiredAt" placeholder="yyyy-MM-dd HH:mm:ss" style="width: 180px" />
        </el-form-item>
        <el-form-item label="首店编码">
          <el-input v-model="form.firstStoreCode" style="width: 90px" />
        </el-form-item>
        <el-form-item label="首店名称">
          <el-input v-model="form.firstStoreName" style="width: 120px" />
        </el-form-item>
        <el-form-item label="管理员账号">
          <el-input v-model="form.adminUsername" placeholder="如 admin-c" style="width: 140px" />
        </el-form-item>
        <el-form-item label="管理员姓名">
          <el-input v-model="form.adminRealName" style="width: 110px" />
        </el-form-item>
        <el-form-item label="初始密码">
          <el-input v-model="form.adminPassword" style="width: 130px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="createTenant">开通租户</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="list-card">
      <template #header>租户列表</template>
      <el-table :data="tenants" size="small">
        <el-table-column prop="tenantCode" label="编码" min-width="130" />
        <el-table-column prop="tenantName" label="集团名称" min-width="150" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="row.effectiveStatus === 'ACTIVE' ? 'success' : 'danger'">
              {{ row.effectiveStatus === 'ACTIVE' ? '正常' : row.effectiveStatus === 'SUSPENDED' ? '已暂停' : '已到期' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="planName" label="套餐" width="110" />
        <el-table-column label="门店" width="100">
          <template #default="{ row }">{{ row.storeCount }} / {{ row.maxStores ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="用户" width="100">
          <template #default="{ row }">{{ row.userCount }} / {{ row.maxUsers ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="expiredAt" label="到期时间" min-width="160" />
        <el-table-column label="操作" width="230">
          <template #default="{ row }">
            <el-button link type="primary" @click="router.push(`/platform/tenants/${row.id}`)">详情</el-button>
            <el-button v-if="row.status === 'ACTIVE'" link type="warning" @click="suspend(row)">暂停</el-button>
            <el-button v-else link type="success" @click="resume(row)">恢复</el-button>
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
.list-card {
  margin-top: var(--space-4);
}
</style>
