export function isSalesConsultantOnly(roles: string[]): boolean {
  return roles.includes('SALES_CONSULTANT') && !roles.some((role) =>
    ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER', 'STORE_FINANCE'].includes(role),
  )
}

export function menuVisible(roles: string[], required: string[]): boolean {
  if (required.length === 0) return true
  return required.some((role) => roles.includes(role))
}
