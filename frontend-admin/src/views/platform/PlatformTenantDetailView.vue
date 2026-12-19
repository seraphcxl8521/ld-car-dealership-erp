<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { platformApi } from '../../api/platformClient'

const route = useRoute()
const router = useRouter()
const tenantId = route.params.id as string
const detail = ref<any>(null)
const plans = ref<any[]>([])
const saving = ref(false)
const form = reactive({
  tenantName: '',
  contactName: '',
  contactMobile: '',
  planId: '',
  maxStores: 1,
  maxUsers: 10,
  expiredAt: '',
})

async function load() {
  detail.value = await platformApi(`/api/platform/tenants/${tenantId}`)
  plans.value = await platformApi('/api/platform/plans')
  const t = detail.value.tenant
  Object.assign(form, {
    tenantName: t.tenantName,
    contactName: t.contactName ?? '',
    contactMobile: t.contactMobile ?? '',
    planId: t.planId ?? '',
    maxStores: t.maxStores ?? 1,
    maxUsers: t.maxUsers ?? 10,
    expiredAt: t.expiredAt ?? '',
  })
}

async function save() {
  saving.value = true
  try {
    await platformApi(`/api/platform/tenants/${tenantId}`, {
      method: 'PUT',
      body: JSON.stringify({
        ...form,
        planId: form.planId ? Number(form.planId) : null,
        maxStores: Number(form.maxStores),
        maxUsers: Number(form.maxUsers),
        expiredAt: form.expiredAt || null,
      }),
    })
    ElMessage.success('租户信息已更新')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '更新失败')
  } finally {
    saving.value = false
  }
}

async function suspend() {
  try {
    await platformApi(`/api/platform/tenants/${tenantId}/suspend`, { method: 'POST' })
    ElMessage.success('租户已暂停')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

async function resume() {
  try {
    await platformApi(`/api/platform/tenants/${tenantId}/resume`, { method: 'POST' })
    ElMessage.success('租户已恢复')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

onMounted(load)
</script>

<template>
  <div v-if="detail">
    <div class="page-head">
      <div>
        <h2>租户详情 · {{ detail.tenant.tenantName }}</h2>
        <p>{{ detail.tenant.tenantCode }} · 有效状态 {{ detail.tenant.effectiveStatus }}</p>
      </div>
      <el-button @click="router.push('/platform/tenants')">返回列表</el-button>
    </div>

    <el-row :gutter="16">
      <el-col :xs="24" :md="14">
        <el-card>
          <template #header>基本信息与配额</template>
          <el-form label-width="110px" :model="form">
            <el-form-item label="集团名称"><el-input v-model="form.tenantName" /></el-form-item>
            <el-form-item label="联系人"><el-input v-model="form.contactName" /></el-form-item>
            <el-form-item label="手机"><el-input v-model="form.contactMobile" /></el-form-item>
            <el-form-item label="套餐">
              <el-select v-model="form.planId" style="width: 220px">
                <el-option v-for="p in plans" :key="p.id" :label="`${p.plan_name} (${p.plan_code})`" :value="p.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="门店上限"><el-input-number v-model="form.maxStores" :min="1" /></el-form-item>
            <el-form-item label="用户上限"><el-input-number v-model="form.maxUsers" :min="1" /></el-form-item>
            <el-form-item label="到期时间"><el-input v-model="form.expiredAt" placeholder="yyyy-MM-dd HH:mm:ss" /></el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="saving" @click="save">保存</el-button>
              <el-button v-if="detail.tenant.status === 'ACTIVE'" type="warning" @click="suspend">暂停租户</el-button>
              <el-button v-else type="success" @click="resume">恢复租户</el-button>
            </el-form-item>
          </el-form>
          <el-descriptions v-focusable-scroll :column="2" border>
            <el-descriptions-item label="当前门店数">{{ detail.tenant.storeCount }}</el-descriptions-item>
            <el-descriptions-item label="当前用户数">{{ detail.tenant.userCount }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ detail.tenant.createdAt }}</el-descriptions-item>
            <el-descriptions-item label="到期时间">{{ detail.tenant.expiredAt ?? '-' }}</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
      <el-col :xs="24" :md="10">
        <el-card>
          <template #header>有效 / 历史支持授权</template>
          <el-table :data="detail.grants" size="small" empty-text="暂无授权">
            <el-table-column prop="grant_scope" label="范围" width="120" />
            <el-table-column prop="status" label="状态" width="90" />
            <el-table-column prop="reason" label="原因" min-width="120" />
            <el-table-column prop="expires_at" label="到期" min-width="150" />
          </el-table>
        </el-card>
        <el-card class="section">
          <template #header>最近平台审计</template>
          <el-table :data="detail.audits" size="small" empty-text="暂无审计">
            <el-table-column prop="platform_user_name" label="操作人" width="100" />
            <el-table-column prop="action" label="动作" min-width="150" />
            <el-table-column prop="summary" label="摘要" min-width="160" />
            <el-table-column prop="created_at" label="时间" min-width="150" />
          </el-table>
        </el-card>
      </el-col>
    </el-row>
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
