import { describe, expect, it } from 'vitest'
import { allowedOperatingTabs } from './access'
import {
  buildMenuConfig,
  menuLeafVisible,
  resolveActiveMenuPath,
  resolveMenuForRoles,
  visibleMenu,
} from './menu'

describe('menu structure', () => {
  it('defines three top-level items and seven business-domain groups', () => {
    const config = buildMenuConfig(allowedOperatingTabs(['GROUP_ADMIN']))

    expect(config.top.map((item) => item.label)).toEqual(['工作台', '审批中心', '已授权 Agent 应用'])
    expect(config.top.find((item) => item.path === '/settings/agent-grants')?.roles).toEqual([])
    expect(config.groups.map((group) => group.label)).toEqual([
      '客户运营（CRM）',
      '整车业务',
      '售后与配件',
      '财务管理',
      '经营与分析',
      '人力与绩效',
      '系统管理',
    ])
    expect(config.groups.map((group) => group.index)).toEqual([
      'group-crm',
      'group-vehicle',
      'group-aftersales',
      'group-finance',
      'group-analytics',
      'group-hr',
      'group-system',
    ])
    expect(config.groups.flatMap((group) => group.items)).toHaveLength(29)
  })

  it('keeps every business menu path and label in the expected group', () => {
    const config = buildMenuConfig(allowedOperatingTabs(['GROUP_ADMIN']))
    const pathsByGroup = Object.fromEntries(
      config.groups.map((group) => [group.label, group.items.map((item) => `${item.label}:${item.path}`)]),
    )

    expect(pathsByGroup['客户运营（CRM）']).toEqual([
      '客户主档:/master/customers',
      '线索管理:/crm/leads',
      '维保预约:/crm/appointments',
      '关怀任务:/crm/care-tasks',
      '渠道 ROI:/crm/roi',
    ])
    expect(pathsByGroup['整车业务']).toEqual([
      '整车采购入库:/purchases',
      '整车库存:/vehicles',
      '整车调拨:/vehicle/transfers',
      '销售订单:/sales-orders',
    ])
    expect(pathsByGroup['售后与配件']).toEqual([
      '售后工单:/aftersales/work-orders',
      '配件库存:/aftersales/parts',
      '配件采购:/aftersales/purchase-orders',
      '配件调拨:/aftersales/transfers',
      '配件盘点:/aftersales/stocktakes',
    ])
    expect(pathsByGroup['财务管理']).toEqual([
      '出纳复核:/finance/cashier',
      '退款复核:/finance/refunds',
      '应付管理:/finance/payables',
      '发票管理:/finance/invoices',
      '日终对账:/finance/reconciliation',
      '账期管理:/finance/periods',
    ])
    expect(pathsByGroup['经营与分析']).toEqual([
      '经营分析:/analytics/operating',
      '财务分析:/analytics/finance',
    ])
    expect(pathsByGroup['人力与绩效']).toEqual([
      '部门与员工:/hr/org',
      '考勤与同步:/hr/attendance',
      '绩效考核:/hr/performance',
    ])
    expect(pathsByGroup['系统管理']).toEqual([
      '账号与权限:/iam/users',
      '目录与限价:/master/catalog',
      '操作审计日志:/system/audit-logs',
      '技术支持授权:/support-grants',
    ])
  })

  it('uses a dynamic operating analytics path when the first allowed tab is not orders', () => {
    const config = buildMenuConfig(allowedOperatingTabs(['SERVICE_ADVISOR']))
    const analytics = config.groups.find((group) => group.index === 'group-analytics')

    expect(analytics?.items.find((item) => item.label === '经营分析')?.path)
      .toBe('/analytics/operating?tab=aftersales')
  })
})

describe('role filtering', () => {
  it('shows all seven groups for GROUP_ADMIN', () => {
    const menu = resolveMenuForRoles(['GROUP_ADMIN'])

    expect(menu.top.map((item) => item.label)).toEqual(['工作台', '审批中心', '已授权 Agent 应用'])
    expect(menu.groups).toHaveLength(7)
    expect(menu.groups.every((group) => group.items.length > 0)).toBe(true)
  })

  it('filters menus and hides empty groups for SALES_CONSULTANT', () => {
    const menu = resolveMenuForRoles(['SALES_CONSULTANT'])

    expect(menu.groups.map((group) => group.label)).toEqual([
      '客户运营（CRM）',
      '整车业务',
      '经营与分析',
      '人力与绩效',
    ])
    expect(menu.groups.find((group) => group.label === '客户运营（CRM）')?.items.map((item) => item.label))
      .toEqual(['客户主档', '线索管理', '维保预约', '关怀任务'])
    expect(menu.groups.find((group) => group.label === '整车业务')?.items.map((item) => item.label))
      .toEqual(['整车库存', '销售订单'])
    expect(menu.groups.find((group) => group.label === '经营与分析')?.items.map((item) => item.label))
      .toEqual(['经营分析'])
    expect(menu.groups.find((group) => group.label === '人力与绩效')?.items.map((item) => item.label))
      .toEqual(['考勤与同步', '绩效考核'])
  })

  it('keeps aftersales and HR entries for TECHNICIAN and hides unrelated groups', () => {
    const menu = resolveMenuForRoles(['TECHNICIAN'])

    expect(menu.groups.map((group) => group.label)).toEqual(['整车业务', '售后与配件', '人力与绩效'])
    expect(menu.groups.find((group) => group.label === '整车业务')?.items.map((item) => item.label))
      .toEqual(['整车库存'])
    expect(menu.groups.find((group) => group.label === '售后与配件')?.items.map((item) => item.label))
      .toEqual(['售后工单'])
    expect(menu.groups.find((group) => group.label === '人力与绩效')?.items.map((item) => item.label))
      .toEqual(['考勤与同步', '绩效考核'])
  })

  it('keeps warehouse groups and hides finance and system for WAREHOUSE_KEEPER', () => {
    const menu = resolveMenuForRoles(['WAREHOUSE_KEEPER'])

    expect(menu.groups.map((group) => group.label)).toEqual([
      '整车业务',
      '售后与配件',
      '经营与分析',
      '人力与绩效',
    ])
    expect(menu.groups.find((group) => group.label === '整车业务')?.items.map((item) => item.label))
      .toEqual(['整车采购入库', '整车库存', '整车调拨'])
    expect(menu.groups.find((group) => group.label === '售后与配件')?.items.map((item) => item.label))
      .toEqual(['售后工单', '配件库存', '配件采购', '配件调拨', '配件盘点'])
    expect(menu.groups.find((group) => group.label === '经营与分析')?.items.map((item) => item.label))
      .toEqual(['经营分析'])
  })

  it('keeps the personal Agent grants entry visible to every role', () => {
    const leaf = buildMenuConfig([]).top.find((item) => item.label === '已授权 Agent 应用')
    expect(leaf?.path).toBe('/settings/agent-grants')
    expect(menuLeafVisible(leaf!, ['TECHNICIAN'])).toBe(true)
    expect(resolveMenuForRoles(['SALES_CONSULTANT']).top.map((item) => item.label))
      .toContain('已授权 Agent 应用')
  })

  it('hides empty groups when a role has no items in a domain', () => {
    const config = buildMenuConfig([])
    const filtered = visibleMenu(config, ['TECHNICIAN'])

    expect(filtered.groups.map((group) => group.label)).toEqual(['整车业务', '售后与配件', '人力与绩效'])
    expect(filtered.groups.every((group) => group.items.length > 0)).toBe(true)
    expect(menuLeafVisible({ path: '/finance/cashier', label: '出纳复核', roles: ['GROUP_ADMIN'] }, ['TECHNICIAN']))
      .toBe(false)
    expect(menuLeafVisible({ path: '/dashboard', label: '工作台', roles: [] }, []))
      .toBe(true)
  })
})

describe('active menu path', () => {
  it('maps operating analytics to the menu index so the entry stays highlighted', () => {
    const tabs = allowedOperatingTabs(['SALES_CONSULTANT'])
    expect(resolveActiveMenuPath('/analytics/operating', 'crm', tabs, '/analytics/operating?tab=orders'))
      .toBe('/analytics/operating?tab=orders')
    expect(resolveActiveMenuPath('/analytics/operating', 'crm', tabs))
      .toBe('/analytics/operating?tab=crm')
    expect(resolveActiveMenuPath('/analytics/operating', 'unknown', tabs))
      .toBe('/analytics/operating')
  })

  it('maps detail pages back to their list entry', () => {
    const tabs = allowedOperatingTabs(['GROUP_ADMIN'])
    expect(resolveActiveMenuPath('/sales-orders/123', undefined, tabs)).toBe('/sales-orders')
    expect(resolveActiveMenuPath('/aftersales/work-orders/123', undefined, tabs))
      .toBe('/aftersales/work-orders')
    expect(resolveActiveMenuPath('/delivery/123', undefined, tabs)).toBe('/sales-orders')
    expect(resolveActiveMenuPath('/vehicles', undefined, tabs)).toBe('/vehicles')
  })
})
