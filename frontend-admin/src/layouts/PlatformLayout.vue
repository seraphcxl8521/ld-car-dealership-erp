<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, Lock, SwitchButton } from '@element-plus/icons-vue'
import { usePlatformSessionStore } from '../stores/platformSession'
import ThemeToggle from '../components/ThemeToggle.vue'
import ChangePasswordModal from '../components/ChangePasswordModal.vue'

const session = usePlatformSessionStore()
const router = useRouter()
const route = useRoute()
const passwordModalOpen = ref(false)

function logout() {
  session.logout()
  router.push('/platform/login')
}

function handleAccountMenu(command: string | number | object) {
  if (command === 'change-password') {
    passwordModalOpen.value = true
    return
  }
  if (command === 'logout') {
    logout()
  }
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
        active-text-color="var(--color-text-primary)"
      >
        <el-menu-item index="/platform/tenants" tabindex="0">租户管理</el-menu-item>
        <el-menu-item index="/platform/plans" tabindex="0">套餐管理</el-menu-item>
        <el-menu-item index="/platform/support-grants" tabindex="0">技术支持授权</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <div class="context">
          <el-tag type="info">{{ session.user?.realName || session.user?.username }}</el-tag>
          <span class="tenant">SaaS 平台运营 · 默认零业务可见</span>
        </div>
        <div class="header-actions">
          <ThemeToggle />
          <el-dropdown placement="bottom-end" @command="handleAccountMenu">
            <el-button text class="account-btn">
              <span class="account-btn-content">
                <span class="account-name">
                  {{ session.user?.realName || session.user?.username || '当前账号' }}
                </span>
                <el-icon><ArrowDown /></el-icon>
              </span>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="change-password">
                  <el-icon><Lock /></el-icon>
                  <span>修改密码</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>
                  <span>退出登录</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main>
        <router-view />
      </el-main>
    </el-container>
    <ChangePasswordModal v-model:open="passwordModalOpen" channel="platform" />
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
  -webkit-backdrop-filter: saturate(180%) blur(20px);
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
  color: var(--color-text-on-primary);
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
.aside :deep(.el-menu-item:hover) {
  background: var(--color-bg-hover);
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
  backdrop-filter: saturate(180%) blur(20px);
  -webkit-backdrop-filter: saturate(180%) blur(20px);
}
.context {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex-wrap: wrap;
}
.tenant {
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
}
.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.account-btn {
  color: var(--color-text-primary);
}
.account-btn-content {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.account-name {
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 1024px) {
  .platform-layout {
    flex-direction: column;
  }
  .aside {
    width: 100% !important;
    border-right: none;
    border-bottom: 1px solid var(--color-separator);
  }
  .brand {
    padding: 12px 16px 4px;
  }
  .aside :deep(.el-menu) {
    display: flex;
    overflow-x: auto;
    padding: 4px 8px 8px;
    scrollbar-width: thin;
  }
  .aside :deep(.el-menu-item) {
    flex-shrink: 0;
  }
  .header {
    height: auto;
    min-height: var(--header-height);
    padding: 8px 16px;
    gap: 8px;
    flex-wrap: wrap;
  }
  .context {
    flex: 1 1 auto;
  }
  .el-main {
    padding: var(--space-4) !important;
  }
}

@media (max-width: 720px) {
  .tenant {
    display: none;
  }
  .header-actions {
    margin-left: auto;
  }
}
</style>
