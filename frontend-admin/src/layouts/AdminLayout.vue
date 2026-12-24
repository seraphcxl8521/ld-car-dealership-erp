<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useRoute } from 'vue-router'
import { useSessionStore } from '../stores/session'
import ThemeToggle from '../components/ThemeToggle.vue'
import HelpAssistantDrawer from '../components/HelpAssistantDrawer.vue'
import { allowedOperatingTabs, type OperatingTab } from '../utils/access'

const session = useSessionStore()
const router = useRouter()
const route = useRoute()

const storeOptions = computed(() =>
  (session.user?.allowedStores ?? []).map((id) => ({
    value: id,
    label: id === session.user?.storeId ? `${session.user?.storeName}（当前）` : `门店 ${id}`,
  })),
)

const roleSet = computed(() => new Set(session.user?.roles ?? []))
const hasAnyRole = (...roles: string[]) => roles.some((role) => roleSet.value.has(role))
const isSalesConsultantOnly = computed(() => hasAnyRole('SALES_CONSULTANT')
  && !hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'SALES_MANAGER'))
const operatingTabs = computed(() => allowedOperatingTabs(session.user?.roles ?? []))
const canViewOperatingAnalytics = computed(() => operatingTabs.value.length > 0)
const analyticsMenuPath = computed(() => operatingTabs.value.includes('orders') || operatingTabs.value.length === 0
  ? '/analytics/operating'
  : `/analytics/operating?tab=${operatingTabs.value[0]}`)
const activeAnalyticsPath = computed(() => {
  if (route.path === '/analytics/operating' && typeof route.query.tab === 'string'
    && operatingTabs.value.includes(route.query.tab as OperatingTab)) {
    return `/analytics/operating?tab=${route.query.tab}`
  }
  return route.path
})
const menuItems = computed(() => [
  { path: '/dashboard', label: '工作台', visible: true },
  { path: '/vehicles', label: '整车库存', visible: true },
  { path: '/vehicle/transfers', label: '整车调拨', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'WAREHOUSE_KEEPER', 'SALES_MANAGER') },
  { path: '/purchases', label: '采购入库', visible: hasAnyRole('GROUP_ADMIN', 'WAREHOUSE_KEEPER', 'STORE_GM') },
  { path: '/sales-orders', label: '销售订单', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'SALES_MANAGER', 'SALES_CONSULTANT') },
  { path: '/finance/cashier', label: '出纳复核', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM') },
  { path: '/finance/payables', label: '应付管理', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM') },
  { path: '/finance/invoices', label: '发票管理', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM') },
  { path: '/finance/periods', label: '账期管理', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE') },
  { path: '/finance/refunds', label: '退款复核', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM') },
  { path: '/finance/reconciliation', label: '日终对账', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE') },
  { path: '/iam/users', label: '员工与权限', visible: hasAnyRole('GROUP_ADMIN') },
  { path: '/master/catalog', label: '目录与限价', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM') },
  { path: '/master/customers', label: '客户主档', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'SALES_MANAGER', 'SALES_CONSULTANT') },
  { path: '/crm/leads', label: 'CRM 线索', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER', 'SALES_CONSULTANT') },
  { path: '/crm/care-tasks', label: 'CRM 关怀任务', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER', 'SALES_CONSULTANT', 'SERVICE_ADVISOR', 'AFTERSALES_MANAGER') },
  { path: '/crm/appointments', label: 'CRM 预约', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER', 'SALES_CONSULTANT', 'SERVICE_ADVISOR', 'AFTERSALES_MANAGER') },
  { path: '/crm/roi', label: 'CRM 渠道 ROI', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER') },
  { path: '/aftersales/work-orders', label: '售后工单', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SERVICE_ADVISOR', 'AFTERSALES_MANAGER', 'TECHNICIAN', 'QC_INSPECTOR', 'WAREHOUSE_KEEPER') },
  { path: '/aftersales/parts', label: '配件库存', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SERVICE_ADVISOR', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER') },
  { path: '/aftersales/transfers', label: '配件调拨', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER') },
  { path: '/aftersales/stocktakes', label: '配件盘点', visible: hasAnyRole('GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER') },
  { path: '/aftersales/purchase-orders', label: '配件采购', visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER') },
  { path: '/support-grants', label: '技术支持授权', visible: hasAnyRole('GROUP_ADMIN') },
  { path: '/approvals', label: '审批中心', visible: true },
])

const analyticsItems = computed(() => [
  {
    path: analyticsMenuPath.value,
    label: '经营分析',
    visible: canViewOperatingAnalytics.value,
  },
  {
    path: '/analytics/finance',
    label: '财务分析',
    visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE'),
  },
])

const hrItems = computed(() => [
  {
    path: '/hr/org',
    label: '部门与员工',
    visible: hasAnyRole('GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR', 'STORE_GM'),
  },
  {
    path: '/hr/attendance',
    label: '考勤与同步',
    visible: hasAnyRole('GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR', 'STORE_GM', 'SALES_CONSULTANT', 'SERVICE_ADVISOR', 'TECHNICIAN', 'WAREHOUSE_KEEPER', 'AFTERSALES_MANAGER', 'SALES_MANAGER'),
  },
  {
    path: '/hr/performance',
    label: '绩效考核',
    visible: hasAnyRole('GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR', 'STORE_GM', 'SALES_MANAGER', 'AFTERSALES_MANAGER', 'SALES_CONSULTANT', 'SERVICE_ADVISOR', 'TECHNICIAN', 'WAREHOUSE_KEEPER'),
  },
])

const systemItems = computed(() => [
  {
    path: '/system/audit-logs',
    label: '操作审计日志',
    visible: hasAnyRole('GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE'),
  },
])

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
        :default-active="activeAnalyticsPath"
        router
        background-color="transparent"
        text-color="var(--color-text-primary)"
        active-text-color="var(--color-text-primary)"
      >
        <el-menu-item
          v-for="item in menuItems.filter((entry) => entry.visible)"
          :key="item.path"
          :index="item.path"
          tabindex="0"
        >
          {{ item.label }}
        </el-menu-item>
        <el-menu-item-group title="数据分析">
          <el-menu-item
            v-for="item in analyticsItems.filter((entry) => entry.visible)"
            :key="item.path"
            :index="item.path"
            tabindex="0"
          >
            {{ item.label }}
          </el-menu-item>
        </el-menu-item-group>
        <el-menu-item-group title="人力与绩效">
          <el-menu-item
            v-for="item in hrItems.filter((entry) => entry.visible)"
            :key="item.path"
            :index="item.path"
            tabindex="0"
          >
            {{ item.label }}
          </el-menu-item>
        </el-menu-item-group>
        <el-menu-item-group title="系统管理">
          <el-menu-item
            v-for="item in systemItems.filter((entry) => entry.visible)"
            :key="item.path"
            :index="item.path"
            tabindex="0"
          >
            {{ item.label }}
          </el-menu-item>
        </el-menu-item-group>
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
    <HelpAssistantDrawer />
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
