<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useRoute } from 'vue-router'
import { useSessionStore } from '../stores/session'
import ThemeToggle from '../components/ThemeToggle.vue'

const session = useSessionStore()
const router = useRouter()
const route = useRoute()

const storeOptions = computed(() =>
  (session.user?.allowedStores ?? []).map((id) => ({
    value: id,
    label: id === session.user?.storeId ? `${session.user?.storeName}（当前）` : `门店 ${id}`,
  })),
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

function logout() {
  session.logout()
  router.push('/login')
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
        :default-active="$route.path"
        router
        background-color="transparent"
        text-color="var(--color-text-primary)"
        active-text-color="var(--color-text-primary)"
      >
        <el-menu-item index="/dashboard" tabindex="0">工作台</el-menu-item>
        <el-menu-item index="/vehicles" tabindex="0">整车库存</el-menu-item>
        <el-menu-item index="/purchases" tabindex="0">采购入库</el-menu-item>
        <el-menu-item index="/sales-orders" tabindex="0">销售订单</el-menu-item>
        <el-menu-item index="/finance/cashier" tabindex="0">出纳复核</el-menu-item>
        <el-menu-item index="/finance/payables" tabindex="0">应付管理</el-menu-item>
        <el-menu-item index="/finance/invoices" tabindex="0">发票管理</el-menu-item>
        <el-menu-item index="/crm/leads" tabindex="0">CRM 线索</el-menu-item>
        <el-menu-item index="/crm/care-tasks" tabindex="0">CRM 关怀任务</el-menu-item>
        <el-menu-item index="/crm/appointments" tabindex="0">CRM 预约</el-menu-item>
        <el-menu-item index="/crm/roi" tabindex="0">CRM 渠道 ROI</el-menu-item>
        <el-menu-item index="/aftersales/work-orders" tabindex="0">售后工单</el-menu-item>
        <el-menu-item index="/aftersales/parts" tabindex="0">配件库存</el-menu-item>
        <el-menu-item index="/aftersales/transfers" tabindex="0">配件调拨</el-menu-item>
        <el-menu-item index="/aftersales/stocktakes" tabindex="0">配件盘点</el-menu-item>
        <el-menu-item index="/aftersales/purchase-orders" tabindex="0">配件采购</el-menu-item>
        <el-menu-item index="/support-grants" tabindex="0">技术支持授权</el-menu-item>
        <el-menu-item index="/approvals" tabindex="0">审批中心</el-menu-item>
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
          <ThemeToggle />
          <el-button link @click="logout">退出</el-button>
        </div>
      </el-header>
      <el-main>
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout {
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

@media (max-width: 1024px) {
  .layout {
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
