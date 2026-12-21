import { describe, expect, it } from 'vitest'
import { allowedOperatingTabs, isSalesConsultantOnly, menuVisible } from './access'

describe('role access helpers', () => {
  it('treats pure sales consultants as restricted', () => {
    expect(isSalesConsultantOnly(['SALES_CONSULTANT'])).toBe(true)
    expect(isSalesConsultantOnly(['SALES_CONSULTANT', 'SALES_MANAGER'])).toBe(false)
    expect(isSalesConsultantOnly(['GROUP_ADMIN'])).toBe(false)
  })

  it('filters menu items by any required role', () => {
    expect(menuVisible(['SALES_CONSULTANT'], ['GROUP_ADMIN', 'WAREHOUSE_KEEPER'])).toBe(false)
    expect(menuVisible(['WAREHOUSE_KEEPER'], ['GROUP_ADMIN', 'WAREHOUSE_KEEPER'])).toBe(true)
    expect(menuVisible([], [])).toBe(true)
  })

  it('maps operating analytics tabs to each role without triggering forbidden first screens', () => {
    expect(allowedOperatingTabs(['SERVICE_ADVISOR'])).toEqual(['aftersales'])
    expect(allowedOperatingTabs(['AFTERSALES_MANAGER'])).toEqual(['inventory', 'aftersales'])
    expect(allowedOperatingTabs(['WAREHOUSE_KEEPER'])).toEqual(['inventory', 'aftersales'])
    expect(allowedOperatingTabs(['SALES_CONSULTANT'])).toEqual(['orders', 'customers', 'crm'])
    expect(allowedOperatingTabs(['GROUP_ADMIN'])).toEqual(
      ['orders', 'inventory', 'customers', 'aftersales', 'crm'],
    )
    expect(allowedOperatingTabs(['TECHNICIAN'])).toEqual([])
  })
})
