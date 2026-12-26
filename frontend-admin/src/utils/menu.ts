import { allowedOperatingTabs, type OperatingTab } from './access'

export interface MenuLeaf {
  path: string
  label: string
  roles: string[]
  visible?: boolean
}

export interface MenuGroup {
  index: string
  label: string
  items: MenuLeaf[]
}

export interface MenuConfig {
  top: MenuLeaf[]
  groups: MenuGroup[]
}

const ADMIN_ONLY = ['GROUP_ADMIN']
const FINANCE_VIEW_ROLES = ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE']
const CRM_MANAGER_ROLES = ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER']
const CRM_FRONT_LINE_ROLES = [...CRM_MANAGER_ROLES, 'SALES_CONSULTANT']
const CRM_SERVICE_ROLES = [...CRM_FRONT_LINE_ROLES, 'SERVICE_ADVISOR', 'AFTERSALES_MANAGER']

export function buildMenuConfig(operatingTabs: OperatingTab[]): MenuConfig {
  const analyticsMenuPath = operatingTabs.includes('orders') || operatingTabs.length === 0
    ? '/analytics/operating'
    : `/analytics/operating?tab=${operatingTabs[0]}`

  return {
    top: [
      { path: '/dashboard', label: '工作台', roles: [] },
      { path: '/approvals', label: '审批中心', roles: [] },
      { path: '/settings/agent-grants', label: '已授权 Agent 应用', roles: [] },
    ],
    groups: [
      {
        index: 'group-crm',
        label: '客户运营（CRM）',
        items: [
          {
            path: '/master/customers',
            label: '客户主档',
            roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'SALES_MANAGER', 'SALES_CONSULTANT'],
          },
          { path: '/crm/leads', label: '线索管理', roles: CRM_FRONT_LINE_ROLES },
          { path: '/crm/appointments', label: '维保预约', roles: CRM_SERVICE_ROLES },
          { path: '/crm/care-tasks', label: '关怀任务', roles: CRM_SERVICE_ROLES },
          { path: '/crm/roi', label: '渠道 ROI', roles: CRM_MANAGER_ROLES },
        ],
      },
      {
        index: 'group-vehicle',
        label: '整车业务',
        items: [
          {
            path: '/purchases',
            label: '整车采购入库',
            roles: ['GROUP_ADMIN', 'WAREHOUSE_KEEPER', 'STORE_GM'],
          },
          {
            path: '/vehicles',
            label: '整车库存',
            roles: [],
          },
          {
            path: '/vehicle/transfers',
            label: '整车调拨',
            roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'WAREHOUSE_KEEPER', 'SALES_MANAGER'],
          },
          {
            path: '/sales-orders',
            label: '销售订单',
            roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'SALES_MANAGER', 'SALES_CONSULTANT'],
          },
        ],
      },
      {
        index: 'group-aftersales',
        label: '售后与配件',
        items: [
          {
            path: '/aftersales/work-orders',
            label: '售后工单',
            roles: ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SERVICE_ADVISOR', 'AFTERSALES_MANAGER', 'TECHNICIAN', 'QC_INSPECTOR', 'WAREHOUSE_KEEPER'],
          },
          {
            path: '/aftersales/parts',
            label: '配件库存',
            roles: ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SERVICE_ADVISOR', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER'],
          },
          {
            path: '/aftersales/purchase-orders',
            label: '配件采购',
            roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER'],
          },
          {
            path: '/aftersales/transfers',
            label: '配件调拨',
            roles: ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER'],
          },
          {
            path: '/aftersales/stocktakes',
            label: '配件盘点',
            roles: ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER'],
          },
        ],
      },
      {
        index: 'group-finance',
        label: '财务管理',
        items: [
          { path: '/finance/cashier', label: '出纳复核', roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM'] },
          { path: '/finance/refunds', label: '退款复核', roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM'] },
          { path: '/finance/payables', label: '应付管理', roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM'] },
          { path: '/finance/invoices', label: '发票管理', roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM'] },
          { path: '/finance/reconciliation', label: '日终对账', roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE'] },
          { path: '/finance/periods', label: '账期管理', roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE'] },
        ],
      },
      {
        index: 'group-analytics',
        label: '经营与分析',
        items: [
          {
            path: analyticsMenuPath,
            label: '经营分析',
            roles: [],
            visible: operatingTabs.length > 0,
          },
          { path: '/analytics/finance', label: '财务分析', roles: FINANCE_VIEW_ROLES },
        ],
      },
      {
        index: 'group-hr',
        label: '人力与绩效',
        items: [
          { path: '/hr/org', label: '部门与员工', roles: ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR', 'STORE_GM'] },
          {
            path: '/hr/attendance',
            label: '考勤与同步',
            roles: ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR', 'STORE_GM', 'SALES_CONSULTANT', 'SERVICE_ADVISOR', 'TECHNICIAN', 'WAREHOUSE_KEEPER', 'AFTERSALES_MANAGER', 'SALES_MANAGER'],
          },
          {
            path: '/hr/performance',
            label: '绩效考核',
            roles: ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR', 'STORE_GM', 'SALES_MANAGER', 'AFTERSALES_MANAGER', 'SALES_CONSULTANT', 'SERVICE_ADVISOR', 'TECHNICIAN', 'WAREHOUSE_KEEPER'],
          },
        ],
      },
      {
        index: 'group-system',
        label: '系统管理',
        items: [
          { path: '/iam/users', label: '账号与权限', roles: ADMIN_ONLY },
          { path: '/master/catalog', label: '目录与限价', roles: ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM'] },
          {
            path: '/system/audit-logs',
            label: '操作审计日志',
            roles: ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE'],
          },
          { path: '/support-grants', label: '技术支持授权', roles: ADMIN_ONLY },
        ],
      },
    ],
  }
}

export function menuLeafVisible(leaf: MenuLeaf, roles: string[]): boolean {
  if (leaf.visible === false) return false
  if (leaf.roles.length === 0) return true
  return leaf.roles.some((role) => roles.includes(role))
}

export function visibleMenu(
  config: MenuConfig,
  roles: string[],
  isVisible: (leaf: MenuLeaf) => boolean = (leaf) => menuLeafVisible(leaf, roles),
): MenuConfig {
  const top = config.top.filter(isVisible)
  const groups = config.groups
    .map((group) => ({
      ...group,
      items: group.items.filter(isVisible),
    }))
    .filter((group) => group.items.length > 0)
  return { top, groups }
}

export function resolveActiveMenuPath(
  path: string,
  queryTab: unknown,
  operatingTabs: OperatingTab[],
  analyticsMenuPath?: string,
): string {
  if (path === '/analytics/operating') {
    if (analyticsMenuPath) return analyticsMenuPath
    if (typeof queryTab === 'string' && operatingTabs.includes(queryTab as OperatingTab)) {
      return `/analytics/operating?tab=${queryTab}`
    }
    return '/analytics/operating'
  }
  if (path.startsWith('/sales-orders/')) return '/sales-orders'
  if (path.startsWith('/aftersales/work-orders/')) return '/aftersales/work-orders'
  if (path.startsWith('/delivery/')) return '/sales-orders'
  return path
}

export function resolveMenuForRoles(roles: string[]): MenuConfig {
  return visibleMenu(buildMenuConfig(allowedOperatingTabs(roles)), roles)
}
