<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useSessionStore } from '../../stores/session'

const router = useRouter()
const session = useSessionStore()
const loading = ref(false)
const demoMode = import.meta.env.VITE_DEMO_MODE === 'true'
const form = reactive<{ tenantId: number | undefined; username: string; password: string }>({
  tenantId: demoMode ? 1001 : undefined,
  username: demoMode ? 'sales-a1' : '',
  password: demoMode ? 'demo1234' : '',
})

const accounts = [
  { label: '销售顾问 · A1 店', tenantId: 1001, username: 'sales-a1' },
  { label: '门店出纳 · A1 店', tenantId: 1001, username: 'cashier-a1' },
  { label: '集团管理员 · 跨门店', tenantId: 1001, username: 'admin-a' },
  { label: '租户 B 销售 · B1 店', tenantId: 1002, username: 'sales-b1' },
  { label: '服务顾问 · A1 店', tenantId: 1001, username: 'sa-a1' },
  { label: '维修技师 · A1 店', tenantId: 1001, username: 'tech-a1' },
  { label: '质检员 · A1 店', tenantId: 1001, username: 'qc-a1' },
  { label: '配件库管 · A1 店', tenantId: 1001, username: 'parts-a1' },
  { label: '售后经理 · A1 店', tenantId: 1001, username: 'aftmgr-a1' },
]

function pickAccount(account: (typeof accounts)[number]) {
  form.tenantId = account.tenantId
  form.username = account.username
}

async function submit() {
  const tenantId = Number(form.tenantId)
  if (!Number.isInteger(tenantId) || tenantId <= 0 || !form.username.trim() || !form.password) {
    ElMessage.warning('请填写完整的租户 ID、账号和密码')
    return
  }
  loading.value = true
  try {
    await session.login(tenantId, form.username, form.password)
    router.push('/dashboard')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <div class="eyebrow">4S DEALERSHIP ERP · VERTICAL SLICE</div>
      <h1>车行集团业务后台</h1>
      <p class="subtitle">
        {{ demoMode ? '演示链路：采购入库 → 锁车建单 → 线下转账复核 → PDI → 交车转档' : '多门店 4S 集团一体化业务管理平台' }}
      </p>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="租户 ID">
          <el-input v-model.number="form.tenantId" />
        </el-form-item>
        <el-form-item label="账号">
          <el-input v-model="form.username" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password autocomplete="current-password" />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading" class="submit">
          登录
        </el-button>
      </el-form>
      <template v-if="demoMode">
        <el-divider>演示账号</el-divider>
        <div class="accounts">
          <el-button
            v-for="account in accounts"
            :key="account.username"
            size="small"
            plain
            @click="pickAccount(account)"
          >
            {{ account.label }}
          </el-button>
        </div>
        <p class="hint">密码仅用于本地 demo 种子账号：{{ form.password }}</p>
      </template>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  background:
    radial-gradient(circle at 20% 20%, rgba(64, 158, 255, 0.22), transparent 35%),
    linear-gradient(135deg, #0f1d30 0%, #1c3554 55%, #eef3f9 55.1%, #f7f9fc 100%);
}
.login-card {
  width: min(440px, calc(100vw - 40px));
  background: white;
  padding: 34px;
  border-radius: 18px;
  box-shadow: 0 18px 50px rgba(16, 42, 76, 0.24);
}
.eyebrow {
  font-size: 11px;
  letter-spacing: 0.12em;
  color: #409eff;
  font-weight: 700;
}
h1 {
  margin: 8px 0 10px;
  font-size: 28px;
  color: #14243b;
}
.subtitle {
  color: #7a8798;
  line-height: 1.6;
  margin-bottom: 24px;
}
.submit {
  width: 100%;
}
.accounts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.hint {
  color: #a0a8b4;
  font-size: 12px;
  margin-top: 16px;
}
</style>
