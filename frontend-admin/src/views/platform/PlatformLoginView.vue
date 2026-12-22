<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { usePlatformSessionStore } from '../../stores/platformSession'
import ThemeToggle from '../../components/ThemeToggle.vue'

const router = useRouter()
const session = usePlatformSessionStore()
const loading = ref(false)
const demoMode = import.meta.env.VITE_DEMO_MODE === 'true'
const form = reactive({
  username: demoMode ? 'platform-admin' : '',
  password: demoMode ? 'demo1234' : '',
})

async function submit() {
  if (!form.username.trim() || !form.password) {
    ElMessage.warning('请填写平台账号和密码')
    return
  }
  loading.value = true
  try {
    await session.login(form.username, form.password)
    await router.push('/platform/tenants')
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
      <div class="eyebrow">SAAS PLATFORM · OPERATIONS</div>
      <h1>平台运营登录</h1>
      <p class="subtitle">管理租户开通、套餐配额与限时技术支持授权；平台端默认无法查看租户业务数据。</p>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="平台账号">
          <el-input v-model="form.username" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password autocomplete="current-password" />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading" class="submit">登录</el-button>
      </el-form>
      <p v-if="demoMode" class="hint">Demo 平台账号：platform-admin / {{ form.password }}</p>
      <router-link class="back" to="/login">返回租户登录</router-link>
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
    var(--color-bg-page);
}
.login-theme {
  position: fixed;
  top: 16px;
  right: 20px;
}
.login-card {
  width: min(420px, calc(100vw - 32px));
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
  color: var(--color-text-primary);
}
.subtitle {
  color: var(--color-text-secondary);
  line-height: var(--line-height-relaxed);
  margin-bottom: 20px;
}
.submit {
  width: 100%;
  height: 40px;
  border-radius: var(--radius-md);
}
.hint {
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
  margin-top: 14px;
}
.back {
  display: inline-block;
  margin-top: 10px;
  font-size: var(--font-size-xs);
  color: var(--el-color-primary);
  text-decoration: none;
}
.back:hover,
.back:focus-visible {
  color: var(--color-primary-hover);
  text-decoration: underline;
}

@media (max-width: 720px) {
  .login-card {
    padding: 24px 20px;
  }
}
</style>
