import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '../layouts/AdminLayout.vue'
import PlatformLayout from '../layouts/PlatformLayout.vue'
import { useSessionStore } from '../stores/session'
import { usePlatformSessionStore } from '../stores/platformSession'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: () => import('../views/iam/LoginView.vue') },
    { path: '/oauth/consent', component: () => import('../views/oauth/OAuthConsentView.vue') },
    { path: '/platform/login', component: () => import('../views/platform/PlatformLoginView.vue') },
    {
      path: '/',
      component: AdminLayout,
      children: [
        { path: '', redirect: '/dashboard' },
        { path: 'dashboard', component: () => import('../views/DashboardView.vue') },
        { path: 'vehicles', component: () => import('../views/vehicle/VehicleListView.vue') },
        { path: 'vehicle/transfers', component: () => import('../views/vehicle/VehicleTransfersView.vue') },
        { path: 'purchases', component: () => import('../views/vehicle/PurchaseInboundView.vue') },
        { path: 'sales-orders', component: () => import('../views/sales/SalesOrderListView.vue') },
        { path: 'sales-orders/:id', component: () => import('../views/sales/SalesOrderDetailView.vue') },
        { path: 'finance/cashier', component: () => import('../views/finance/CashierReviewView.vue') },
        { path: 'finance/payables', component: () => import('../views/finance/PayablesView.vue') },
        { path: 'finance/invoices', component: () => import('../views/finance/InvoicesView.vue') },
        { path: 'finance/periods', component: () => import('../views/finance/AccountingPeriodsView.vue') },
        { path: 'finance/refunds', component: () => import('../views/finance/RefundsView.vue') },
        { path: 'finance/reconciliation', component: () => import('../views/finance/ReconciliationView.vue') },
        { path: 'iam/users', component: () => import('../views/iam/UsersView.vue') },
        { path: 'system/audit-logs', component: () => import('../views/system/AuditLogsView.vue') },
        { path: 'master/catalog', component: () => import('../views/master/CatalogView.vue') },
        { path: 'master/customers', component: () => import('../views/master/CustomersView.vue') },
        { path: 'crm/leads', component: () => import('../views/crm/CrmLeadsView.vue') },
        { path: 'crm/care-tasks', component: () => import('../views/crm/CrmCareTasksView.vue') },
        { path: 'crm/appointments', component: () => import('../views/crm/CrmAppointmentsView.vue') },
        { path: 'crm/roi', component: () => import('../views/crm/CrmRoiView.vue') },
        { path: 'delivery/:orderId', component: () => import('../views/sales/DeliveryView.vue') },
        { path: 'aftersales/work-orders', component: () => import('../views/aftersales/WorkOrderListView.vue') },
        { path: 'aftersales/work-orders/:id', component: () => import('../views/aftersales/WorkOrderDetailView.vue') },
        { path: 'aftersales/parts', component: () => import('../views/aftersales/PartsStockView.vue') },
        { path: 'aftersales/transfers', component: () => import('../views/aftersales/TransfersView.vue') },
        { path: 'aftersales/stocktakes', component: () => import('../views/aftersales/StocktakesView.vue') },
        { path: 'aftersales/purchase-orders', component: () => import('../views/aftersales/PurchaseOrdersView.vue') },
        { path: 'analytics/operating', component: () => import('../views/analytics/OperatingAnalyticsView.vue') },
        { path: 'analytics/finance', component: () => import('../views/analytics/FinanceAnalyticsView.vue') },
        { path: 'hr/org', component: () => import('../views/hr/HrOrgView.vue') },
        { path: 'hr/attendance', component: () => import('../views/hr/HrAttendanceView.vue') },
        { path: 'hr/performance', component: () => import('../views/hr/HrPerformanceView.vue') },
        { path: 'support-grants', component: () => import('../views/platform/SupportGrantsView.vue') },
        { path: 'settings/agent-grants', component: () => import('../views/agent/AgentGrantsView.vue') },
        { path: 'approvals', component: () => import('../views/approval/ApprovalCenterView.vue') },
      ],
    },
    {
      path: '/platform',
      component: PlatformLayout,
      children: [
        { path: '', redirect: '/platform/tenants' },
        { path: 'tenants', component: () => import('../views/platform/PlatformTenantsView.vue') },
        { path: 'tenants/:id', component: () => import('../views/platform/PlatformTenantDetailView.vue') },
        { path: 'plans', component: () => import('../views/platform/PlatformPlansView.vue') },
        { path: 'support-grants', component: () => import('../views/platform/PlatformSupportGrantsView.vue') },
      ],
    },
  ],
})

router.beforeEach(async (to) => {
  if (to.path.startsWith('/platform')) {
    if (to.path === '/platform/login') {
      return true
    }
    const platformSession = usePlatformSessionStore()
    if (!platformSession.token) {
      return '/platform/login'
    }
    if (!platformSession.user) {
      try {
        await platformSession.loadMe()
      } catch {
        platformSession.logout()
        return '/platform/login'
      }
    }
    return true
  }
  const session = useSessionStore()
  if (to.path === '/login') {
    return true
  }
  if (!session.token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (!session.user) {
    try {
      await session.loadMe()
    } catch {
      session.logout()
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }
  return true
})

export default router
