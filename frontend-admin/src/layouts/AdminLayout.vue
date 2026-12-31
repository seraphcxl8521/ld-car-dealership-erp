<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useRoute } from 'vue-router'
import { ArrowDown, ChatDotRound, Connection, Lock, SwitchButton } from '@element-plus/icons-vue'
import { useSessionStore } from '../stores/session'
import ThemeToggle from '../components/ThemeToggle.vue'
import HelpAssistantDrawer from '../components/HelpAssistantDrawer.vue'
import ChangePasswordModal from '../components/ChangePasswordModal.vue'
import { allowedOperatingTabs } from '../utils/access'
import {
  buildMenuConfig,
  menuLeafVisible,
  resolveActiveMenuPath,
  visibleMenu,
} from '../utils/menu'

const session = useSessionStore()
const router = useRouter()
const route = useRoute()

const storeOptions = computed(() =>
  (session.user?.allowedStores ?? []).map((id) => {
    const name = session.user?.storeNames?.[String(id)]
      || (id === session.user?.storeId ? session.user?.storeName : '')
      || `门店 ${id}`
    return {
      value: id,
      label: id === session.user?.storeId ? `${name}（当前）` : name,
    }
  }),
)

const operatingTabs = computed(() => allowedOperatingTabs(session.user?.roles ?? []))
const menuConfig = computed(() => visibleMenu(
  buildMenuConfig(operatingTabs.value),
  session.user?.roles ?? [],
  (leaf) => menuLeafVisible(leaf, session.user?.roles ?? []),
))
const analyticsMenuPath = computed(() => menuConfig.value.groups
  .find((group) => group.index === 'group-analytics')
  ?.items.find((item) => item.label === '经营分析')
  ?.path)
const activeMenuPath = computed(() => resolveActiveMenuPath(
  route.path,
  route.query.tab,
  operatingTabs.value,
  analyticsMenuPath.value,
))

const assistantOpen = ref(false)
const passwordModalOpen = ref(false)
const compactMenu = ref(false)
let compactMenuQuery: MediaQueryList | null = null
const syncCompactMenu = () => {
  compactMenu.value = compactMenuQuery?.matches ?? false
}
onMounted(() => {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return
  compactMenuQuery = window.matchMedia('(max-width: 1024px)')
  syncCompactMenu()
  compactMenuQuery.addEventListener?.('change', syncCompactMenu)
})
onBeforeUnmount(() => {
  compactMenuQuery?.removeEventListener?.('change', syncCompactMenu)
})

const defaultOpeneds = computed(() =>
  compactMenu.value ? [] : menuConfig.value.groups.map((group) => group.index),
)

let lastStoreId = session.user?.storeId ?? ''
watch(
  () => session.user?.storeId,
  async (storeId) => {
    if (!storeId || storeId === lastStoreId) return
    lastStoreId = storeId
    await router.replace({
      path: route.path,
      query: { ...route.query, store: storeId },
    })
  },
)

async function changeStore(storeId: string) {
  await session.switchStore(storeId)
}

async function logout() {
  await session.signOut()
  router.push('/login')
}

async function handleAccountMenu(command: string | number | object) {
  if (command === 'change-password') {
    passwordModalOpen.value = true
    return
  }
  if (command === 'agent-grants') {
    void router.push('/settings/agent-grants')
    return
  }
  if (command === 'logout') {
    await logout()
  }
}
</script>

<template>
  <el-container class="layout">
    <el-aside width="var(--sidebar-width)" class="aside">
      <div class="brand">
        <img
          v-if="session.user?.tenantLogoUrl"
          :src="session.user.tenantLogoUrl"
          class="brand-logo"
          alt="tenant logo"
        />
        <span class="brand-name">{{ session.user?.tenantName || 'LD Car Dealer' }}</span>
      </div>
      <el-menu
        :key="`${compactMenu ? 'horizontal' : 'vertical'}:${defaultOpeneds.join(',')}`"
        :default-active="activeMenuPath"
        :default-openeds="defaultOpeneds"
        :mode="compactMenu ? 'horizontal' : 'vertical'"
        :ellipsis="false"
        class="sidebar-menu"
        router
      >
        <el-menu-item
          v-for="item in menuConfig.top"
          :key="item.path"
          :index="item.path"
          tabindex="0"
        >
          {{ item.label }}
        </el-menu-item>
        <el-sub-menu
          v-for="group in menuConfig.groups"
          :key="group.index"
          :index="group.index"
          popper-class="admin-menu-popper"
        >
          <template #title>
            <span>{{ group.label }}</span>
          </template>
          <el-menu-item
            v-for="item in group.items"
            :key="item.path"
            :index="item.path"
            tabindex="0"
          >
            {{ item.label }}
          </el-menu-item>
        </el-sub-menu>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <div class="context">
          <el-tag type="info">{{ session.user?.userName }}</el-tag>
          <el-select
            :model-value="session.user?.storeId"
            size="small"
            class="store-select"
            aria-label="切换门店"
            @change="changeStore"
          >
            <el-option v-for="item in storeOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <span class="tenant">{{ session.user?.tenantName || `租户 ${session.user?.tenantId}` }}</span>
        </div>
        <div class="header-actions">
          <el-button text class="assistant-entry" @click="assistantOpen = true">
            <span class="assistant-entry-content">
              <el-icon><ChatDotRound /></el-icon>
              <span>AI助手</span>
            </span>
          </el-button>
          <ThemeToggle />
          <el-dropdown placement="bottom-end" @command="handleAccountMenu">
            <el-button text class="account-btn">
              <span class="account-btn-content">
                <span class="account-name">{{ session.user?.userName || '当前账号' }}</span>
                <el-icon><ArrowDown /></el-icon>
              </span>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="change-password">
                  <el-icon><Lock /></el-icon>
                  <span>修改密码</span>
                </el-dropdown-item>
                <el-dropdown-item command="agent-grants">
                  <el-icon><Connection /></el-icon>
                  <span>已授权 Agent 应用</span>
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
    <HelpAssistantDrawer v-model:open="assistantOpen" />
    <ChangePasswordModal v-model:open="passwordModalOpen" channel="tenant" />
  </el-container>
</template>

<style scoped>
.layout {
  height: 100vh;
  overflow: hidden;
  background: var(--color-bg-page);
}
.layout > .el-container {
  min-height: 0;
  overflow: hidden;
}
.layout :deep(.el-main) {
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.aside {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--color-bg-sidebar);
  backdrop-filter: saturate(180%) blur(20px);
  -webkit-backdrop-filter: saturate(180%) blur(20px);
  border-right: 1px solid var(--color-separator);
}
.brand {
  flex-shrink: 0;
  color: var(--color-text-primary);
  font-weight: var(--font-weight-semibold);
  font-size: var(--font-size-md);
  padding: 20px 18px;
  letter-spacing: -0.01em;
  display: flex;
  align-items: center;
  gap: 10px;
}
.brand-logo {
  width: 28px;
  height: 28px;
  border-radius: 6px;
  flex-shrink: 0;
}
.brand-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.aside :deep(.el-menu) {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: var(--color-separator-strong) transparent;
  border-right: none;
  padding: 0 8px;
  background: transparent;
  --el-menu-bg-color: var(--color-bg-surface);
  --el-menu-text-color: var(--color-text-primary);
  --el-menu-hover-text-color: var(--color-text-primary);
  --el-menu-active-color: var(--color-text-primary);
  --el-menu-hover-bg-color: var(--color-bg-hover);
  --el-menu-item-height: 38px;
  --el-menu-horizontal-height: 40px;
}
.aside :deep(.el-menu-item) {
  height: 38px;
  line-height: 38px;
  margin: 2px 0;
  border-radius: var(--radius-sm);
  font-size: var(--font-size-sm);
}
.aside :deep(.el-menu-item:hover),
.aside :deep(.el-sub-menu__title:hover) {
  background: var(--color-bg-hover);
}
.aside :deep(.el-menu-item.is-active) {
  background: var(--el-color-primary-light-9);
  font-weight: var(--font-weight-medium);
}
.aside :deep(.el-sub-menu__title) {
  height: 38px;
  line-height: 38px;
  margin: 2px 0;
  border-radius: var(--radius-sm);
  font-size: var(--font-size-sm);
}
.aside :deep(.el-sub-menu__title:focus-visible) {
  outline: none;
  box-shadow: var(--focus-ring);
}
.aside :deep(.el-menu-item:focus-visible) {
  outline: none;
  box-shadow: var(--focus-ring);
}
.aside :deep(.el-menu--popup) {
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  border: 1px solid var(--color-separator);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-pop);
  padding: 6px;
}
.aside :deep(.el-menu--popup .el-menu-item) {
  color: var(--color-text-primary);
  background: transparent;
  border-radius: var(--radius-sm);
}
.aside :deep(.el-menu--popup .el-menu-item:hover) {
  background: var(--color-bg-hover);
}
.aside :deep(.el-menu--popup .el-menu-item.is-active) {
  background: var(--el-color-primary-light-9);
  color: var(--color-text-primary);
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
.store-select {
  width: 210px;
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
.assistant-entry {
  color: var(--color-text-primary);
}
.assistant-entry-content {
  display: inline-flex;
  align-items: center;
  gap: 6px;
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
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 1024px) {
  .layout {
    height: auto;
    min-height: 100vh;
    overflow: visible;
    flex-direction: column;
  }
  .layout > .el-container {
    overflow: visible;
  }
  .aside {
    width: 100% !important;
    min-width: 0;
    display: block;
    overflow: visible;
    border-right: none;
    border-bottom: 1px solid var(--color-separator);
  }
  .brand {
    padding: 12px 16px 4px;
  }
  .aside :deep(.el-menu) {
    display: flex;
    align-items: center;
    flex: none;
    height: auto;
    overflow-x: auto;
    overflow-y: hidden;
    padding: 4px 8px 8px;
    border-bottom: none;
    scrollbar-width: thin;
  }
  .aside :deep(.el-menu-item),
  .aside :deep(.el-sub-menu) {
    flex-shrink: 0;
  }
  .aside :deep(.el-menu-item) {
    margin: 0 2px;
  }
  .aside :deep(.el-sub-menu__title) {
    margin: 0 2px;
  }
  .aside :deep(.el-menu--popup) {
    max-height: min(70vh, 420px);
    overflow-y: auto;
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
  .store-select {
    width: 150px;
  }
  .tenant {
    display: none;
  }
  .header-actions {
    margin-left: auto;
  }
}
</style>
