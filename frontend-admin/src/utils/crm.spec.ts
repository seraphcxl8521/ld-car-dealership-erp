import { describe, expect, it } from 'vitest'
import { formatConversionRate, maskMobilePreview } from './crm'

describe('crm utils', () => {
  it('formats conversion rate and null values', () => {
    expect(formatConversionRate(0.5)).toBe('50.0%')
    expect(formatConversionRate('0.125')).toBe('12.5%')
    expect(formatConversionRate(null)).toBe('-')
    expect(formatConversionRate(undefined)).toBe('-')
    expect(formatConversionRate('not-a-number')).toBe('-')
  })

  it('masks mobile numbers for list previews', () => {
    expect(maskMobilePreview('13800001001')).toBe('138****1001')
    expect(maskMobilePreview('123')).toBe('****')
    expect(maskMobilePreview(null)).toBe('-')
  })
})
