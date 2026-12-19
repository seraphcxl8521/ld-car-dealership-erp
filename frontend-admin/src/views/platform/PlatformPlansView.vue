<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { platformApi } from '../../api/platformClient'

interface PlanRow {
  id: string
  plan_code: string
  plan_name: string
  default_max_stores: number
  default_max_users: number
  status: string
}

const plans = ref<PlanRow[]>([])
const saving = ref(false)
const form = reactive({
  planCode: '',
  planName: '',
  defaultMaxStores: 3,
  defaultMaxUsers: 30,
  status: 'ACTIVE',
})

async function load() {
  plans.value = await platformApi<PlanRow[]>('/api/platform/plans')
}

async function createPlan() {
  if (!form.planCode.trim() || !form.planName.trim()) {
    ElMessage.warning('请填写套餐编码与名称')
    return
  }
  saving.value = true
  try {
    await platformApi('/api/platform/plans', {
      method: 'POST',
      body: JSON.stringify({
        ...form,
        defaultMaxStores: Number(form.defaultMaxStores),
        defaultMaxUsers: Number(form.defaultMaxUsers),
      }),
    })
    ElMessage.success('套餐已创建')
    form.planCode = ''
    form.planName = ''
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建失败')
  } finally {
    saving.value = false
  }
}

async function toggleStatus(plan: PlanRow) {
  const next = plan.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'
  try {
    await platformApi(`/api/platform/plans/${plan.id}`, {
      method: 'PUT',
      body: JSON.stringify({
        planCode: plan.plan_code,
        planName: plan.plan_name,
        defaultMaxStores: plan.default_max_stores,
        defaultMaxUsers: plan.default_max_users,
        status: next,
      }),
    })
    ElMessage.success(next === 'ACTIVE' ? '套餐已启用' : '套餐已停用')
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
        <h2>套餐管理</h2>
        <p>维护租户套餐的默认门店数/用户数上限；修改套餐不会自动覆盖已开通租户的配额。</p>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>
    <el-card>
      <template #header>新建套餐</template>
      <el-form :inline="true" :model="form" @submit.prevent="createPlan">
        <el-form-item label="编码"><el-input v-model="form.planCode" placeholder="如 PRO" style="width: 140px" /></el-form-item>
        <el-form-item label="名称"><el-input v-model="form.planName" placeholder="如 专业版" style="width: 150px" /></el-form-item>
        <el-form-item label="默认门店数"><el-input-number v-model="form.defaultMaxStores" :min="1" /></el-form-item>
        <el-form-item label="默认用户数"><el-input-number v-model="form.defaultMaxUsers" :min="1" /></el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="createPlan">创建套餐</el-button>
        </el-form-item>
      </el-form>
    </el-card>
    <el-card class="list-card">
      <template #header>套餐列表</template>
      <el-table :data="plans" size="small">
        <el-table-column prop="plan_code" label="编码" min-width="130" />
        <el-table-column prop="plan_name" label="名称" min-width="140" />
        <el-table-column prop="default_max_stores" label="默认门店数" width="110" />
        <el-table-column prop="default_max_users" label="默认用户数" width="110" />
        <el-table-column prop="status" label="状态" width="100" />
        <el-table-column label="操作" width="110">
          <template #default="{ row }">
            <el-button link type="primary" @click="toggleStatus(row)">
              {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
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
.list-card {
  margin-top: var(--space-4);
}
</style>
