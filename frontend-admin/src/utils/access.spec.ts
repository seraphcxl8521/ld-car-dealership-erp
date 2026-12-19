import { describe, expect, it } from 'vitest'
import { isSalesConsultantOnly, menuVisible } from './access'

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
})
