export function isSalesConsultantOnly(roles: string[]): boolean {
  return roles.includes('SALES_CONSULTANT') && !roles.some((role) =>
    ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER', 'STORE_FINANCE'].includes(role),
  )
}

export function menuVisible(roles: string[], required: string[]): boolean {
  if (required.length === 0) return true
  return required.some((role) => roles.includes(role))
}

export type OperatingTab = 'orders' | 'inventory' | 'customers' | 'aftersales' | 'crm'

export function allowedOperatingTabs(roles: string[]): OperatingTab[] {
  const tabs: OperatingTab[] = []
  const restrictedSales = isSalesConsultantOnly(roles)
  if (roles.some((role) => [
    'GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE',
    'SALES_MANAGER', 'SALES_CONSULTANT',
  ].includes(role))) {
    tabs.push('orders')
  }
  if (roles.some((role) => [
    'GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE',
    'SALES_MANAGER', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER',
  ].includes(role))) {
    tabs.push('inventory')
  }
  if (roles.some((role) => [
    'GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE',
    'SALES_MANAGER', 'SALES_CONSULTANT',
  ].includes(role))) {
    tabs.push('customers')
  }
  if (!restrictedSales && roles.some((role) => [
    'GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE',
    'SALES_MANAGER', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER', 'SERVICE_ADVISOR',
  ].includes(role))) {
    tabs.push('aftersales')
  }
  if (roles.some((role) => [
    'GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE',
    'SALES_MANAGER', 'SALES_CONSULTANT',
  ].includes(role))) {
    tabs.push('crm')
  }
  return tabs
}
