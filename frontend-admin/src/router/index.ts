import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '../layouts/AdminLayout.vue'
import DashboardView from '../views/DashboardView.vue'
import LoginView from '../views/iam/LoginView.vue'
import VehicleListView from '../views/vehicle/VehicleListView.vue'
import PurchaseInboundView from '../views/vehicle/PurchaseInboundView.vue'
import SalesOrderListView from '../views/sales/SalesOrderListView.vue'
import SalesOrderDetailView from '../views/sales/SalesOrderDetailView.vue'
import CashierReviewView from '../views/finance/CashierReviewView.vue'
import DeliveryView from '../views/sales/DeliveryView.vue'
import WorkOrderListView from '../views/aftersales/WorkOrderListView.vue'
import WorkOrderDetailView from '../views/aftersales/WorkOrderDetailView.vue'
import PartsStockView from '../views/aftersales/PartsStockView.vue'
import PlatformLayout from '../layouts/PlatformLayout.vue'
import PlatformLoginView from '../views/platform/PlatformLoginView.vue'
import PlatformTenantsView from '../views/platform/PlatformTenantsView.vue'
import PlatformTenantDetailView from '../views/platform/PlatformTenantDetailView.vue'
import PlatformPlansView from '../views/platform/PlatformPlansView.vue'
import PlatformSupportGrantsView from '../views/platform/PlatformSupportGrantsView.vue'
import SupportGrantsView from '../views/platform/SupportGrantsView.vue'
import ApprovalCenterView from '../views/approval/ApprovalCenterView.vue'
import TransfersView from '../views/aftersales/TransfersView.vue'
import StocktakesView from '../views/aftersales/StocktakesView.vue'
import PurchaseOrdersView from '../views/aftersales/PurchaseOrdersView.vue'
import PayablesView from '../views/finance/PayablesView.vue'
import InvoicesView from '../views/finance/InvoicesView.vue'
import CrmLeadsView from '../views/crm/CrmLeadsView.vue'
import CrmCareTasksView from '../views/crm/CrmCareTasksView.vue'
import CrmAppointmentsView from '../views/crm/CrmAppointmentsView.vue'
import CrmRoiView from '../views/crm/CrmRoiView.vue'
import VehicleTransfersView from '../views/vehicle/VehicleTransfersView.vue'
import AccountingPeriodsView from '../views/finance/AccountingPeriodsView.vue'
import RefundsView from '../views/finance/RefundsView.vue'
import ReconciliationView from '../views/finance/ReconciliationView.vue'
import UsersView from '../views/iam/UsersView.vue'
import CatalogView from '../views/master/CatalogView.vue'
import CustomersView from '../views/master/CustomersView.vue'
import { useSessionStore } from '../stores/session'
import { usePlatformSessionStore } from '../stores/platformSession'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: LoginView },
    { path: '/platform/login', component: PlatformLoginView },
    {
      path: '/',
      component: AdminLayout,
      children: [
        { path: '', redirect: '/dashboard' },
    { path: 'dashboard', component: DashboardView },
        { path: 'vehicles', component: VehicleListView },
        { path: 'vehicle/transfers', component: VehicleTransfersView },
        { path: 'purchases', component: PurchaseInboundView },
        { path: 'sales-orders', component: SalesOrderListView },
        { path: 'sales-orders/:id', component: SalesOrderDetailView },
        { path: 'finance/cashier', component: CashierReviewView },
        { path: 'finance/payables', component: PayablesView },
        { path: 'finance/invoices', component: InvoicesView },
        { path: 'finance/periods', component: AccountingPeriodsView },
        { path: 'finance/refunds', component: RefundsView },
        { path: 'finance/reconciliation', component: ReconciliationView },
        { path: 'iam/users', component: UsersView },
        { path: 'master/catalog', component: CatalogView },
        { path: 'master/customers', component: CustomersView },
        { path: 'crm/leads', component: CrmLeadsView },
        { path: 'crm/care-tasks', component: CrmCareTasksView },
        { path: 'crm/appointments', component: CrmAppointmentsView },
        { path: 'crm/roi', component: CrmRoiView },
        { path: 'delivery/:orderId', component: DeliveryView },
        { path: 'aftersales/work-orders', component: WorkOrderListView },
        { path: 'aftersales/work-orders/:id', component: WorkOrderDetailView },
        { path: 'aftersales/parts', component: PartsStockView },
        { path: 'aftersales/transfers', component: TransfersView },
        { path: 'aftersales/stocktakes', component: StocktakesView },
        { path: 'aftersales/purchase-orders', component: PurchaseOrdersView },
        { path: 'support-grants', component: SupportGrantsView },
        { path: 'approvals', component: ApprovalCenterView },
      ],
    },
    {
      path: '/platform',
      component: PlatformLayout,
      children: [
        { path: '', redirect: '/platform/tenants' },
        { path: 'tenants', component: PlatformTenantsView },
        { path: 'tenants/:id', component: PlatformTenantDetailView },
        { path: 'plans', component: PlatformPlansView },
        { path: 'support-grants', component: PlatformSupportGrantsView },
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
    return '/login'
  }
  if (!session.user) {
    try {
      await session.loadMe()
    } catch {
      session.logout()
      return '/login'
    }
  }
  return true
})

export default router
