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
import { useSessionStore } from '../stores/session'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: LoginView },
    {
      path: '/',
      component: AdminLayout,
      children: [
        { path: '', redirect: '/dashboard' },
    { path: 'dashboard', component: DashboardView },
        { path: 'vehicles', component: VehicleListView },
        { path: 'purchases', component: PurchaseInboundView },
        { path: 'sales-orders', component: SalesOrderListView },
        { path: 'sales-orders/:id', component: SalesOrderDetailView },
        { path: 'finance/cashier', component: CashierReviewView },
        { path: 'delivery/:orderId', component: DeliveryView },
      ],
    },
  ],
})

router.beforeEach(async (to) => {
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
