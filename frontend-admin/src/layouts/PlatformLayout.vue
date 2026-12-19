<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { usePlatformSessionStore } from '../stores/platformSession'

const session = usePlatformSessionStore()
const router = useRouter()
const route = useRoute()

function logout() {
  session.logout()
  router.push('/platform/login')
}
</script>

<template>
  <el-container class="platform-layout">
    <el-aside width="var(--sidebar-width)" class="aside">
      <div class="brand">
        <span class="brand-mark">P</span>
        <span class="brand-name">平台运营</span>
      </div>
      <el-menu
        :default-active="route.path"
        router
        background-color="transparent"
        text-color="var(--color-text-primary)"
        active-text-color="var(--el-color-primary)"
      >
        <el-menu-item index="/platform/tenants">租户管理</el-menu-item>
        <el-menu-item index="/platform/plans">套餐管理</el-menu-item>
        <el-menu-item index="/platform/support-grants">技术支持授权</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <div class="context">
          <el-tag type="info">{{ session.user?.realName || session.user?.username }}</el-tag>
          <span class="tenant">SaaS 平台运营 · 默认零业务可见</span>
        </div>
        <el-button link @click="logout">退出</el-button>
      </el-header>
      <el-main>
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.platform-layout {
  min-height: 100vh;
  background: var(--color-bg-page);
}
.aside {
  background: var(--color-bg-sidebar);
  backdrop-filter: saturate(180%) blur(20px);
  border-right: 1px solid var(--color-separator);
}
.brand {
  color: var(--color-text-primary);
  font-weight: var(--font-weight-semibold);
  font-size: var(--font-size-md);
  padding: 20px 18px;
  display: flex;
  align-items: center;
  gap: 10px;
}
.brand-mark {
  width: 28px;
  height: 28px;
  border-radius: 7px;
  background: var(--el-color-primary);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
}
.aside :deep(.el-menu) {
  border-right: none;
  padding: 0 8px;
  background: transparent;
}
.aside :deep(.el-menu-item) {
  height: 38px;
  line-height: 38px;
  margin: 2px 0;
  border-radius: var(--radius-sm);
  font-size: var(--font-size-sm);
}
.aside :deep(.el-menu-item.is-active) {
  background: var(--el-color-primary-light-9);
  font-weight: var(--font-weight-medium);
}
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: var(--header-height);
  border-bottom: 1px solid var(--color-separator);
  background: var(--color-bg-header);
}
.context {
  display: flex;
  align-items: center;
  gap: 10px;
}
.tenant {
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
}
</style>
