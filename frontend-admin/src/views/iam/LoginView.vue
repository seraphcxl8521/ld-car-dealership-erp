<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useSessionStore } from '../../stores/session'
import { resolveLoginRedirect } from '../../utils/redirect'
import ThemeToggle from '../../components/ThemeToggle.vue'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const loading = ref(false)
const demoMode = import.meta.env.VITE_DEMO_MODE === 'true'
const form = reactive<{ tenantId: string; username: string; password: string }>({
  tenantId: demoMode ? '1001' : '',
  username: demoMode ? 'sales-a1' : '',
  password: demoMode ? 'demo1234' : '',
})

const accounts = [
  { label: '销售顾问 · A1 店', tenantId: '1001', username: 'sales-a1' },
  { label: '门店出纳 · A1 店', tenantId: '1001', username: 'cashier-a1' },
  { label: '集团管理员 · 跨门店', tenantId: '1001', username: 'admin-a' },
  { label: '租户 B 销售 · B1 店', tenantId: '1002', username: 'sales-b1' },
  { label: '服务顾问 · A1 店', tenantId: '1001', username: 'sa-a1' },
  { label: '维修技师 · A1 店', tenantId: '1001', username: 'tech-a1' },
  { label: '质检员 · A1 店', tenantId: '1001', username: 'qc-a1' },
  { label: '库管 · A1 店', tenantId: '1001', username: 'parts-a1' },
  { label: '售后经理 · A1 店', tenantId: '1001', username: 'aftmgr-a1' },
]

function pickAccount(account: (typeof accounts)[number]) {
  form.tenantId = account.tenantId
  form.username = account.username
}

async function submit() {
  const tenantId = form.tenantId.trim()
  if (!/^\d+$/.test(tenantId) || Number(tenantId) <= 0 || !form.username.trim() || !form.password) {
    ElMessage.warning('请填写完整的租户 ID、账号和密码')
    return
  }
  loading.value = true
  try {
    await session.login(tenantId, form.username, form.password)
    await router.push(resolveLoginRedirect(route.query.redirect))
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-theme"><ThemeToggle /></div>
    <div class="login-card">
      <div class="eyebrow">4S DEALERSHIP ERP · VERTICAL SLICE</div>
      <h1>车行集团业务后台</h1>
      <p class="subtitle">
        {{ demoMode ? '演示链路：采购入库 → 锁车建单 → 线下转账复核 → PDI → 交车转档' : '多门店 4S 集团一体化业务管理平台' }}
      </p>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="租户 ID">
          <el-input v-model="form.tenantId" />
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
        <router-link class="platform-link" to="/platform/login">平台运营登录入口</router-link>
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
    radial-gradient(circle at 15% 10%, var(--color-accent-soft), transparent 42%),
    radial-gradient(circle at 85% 90%, var(--color-success-soft), transparent 40%),
    var(--color-bg-page);
}
.login-theme {
  position: fixed;
  top: 16px;
  right: 20px;
}
.login-card {
  width: min(440px, calc(100vw - 32px));
  box-sizing: border-box;
  background: var(--color-bg-surface);
  padding: 32px;
  border-radius: var(--radius-xl);
  box-shadow: var(--shadow-pop);
  border: 1px solid var(--color-separator);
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
  color: var(--color-text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
  margin-bottom: 24px;
}
.submit {
  width: 100%;
  height: 40px;
  border-radius: var(--radius-md);
  font-size: var(--font-size-base);
}
.accounts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.hint {
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
  margin-top: 16px;
}
.platform-link {
  display: inline-block;
  margin-top: 8px;
  font-size: var(--font-size-xs);
  color: var(--el-color-primary);
  text-decoration: none;
}
.platform-link:hover,
.platform-link:focus-visible {
  color: var(--color-primary-hover);
  text-decoration: underline;
}

@media (max-width: 720px) {
  .login-card {
    padding: 24px 20px;
  }
}
</style>
