import { describe, expect, it } from 'vitest'
import { centsToYuanInput, formatCents, yuanToCents } from './money'

describe('money utils', () => {
  it('formats cents as yuan currency', () => {
    expect(formatCents(14500000)).toBe('¥145,000.00')
    expect(formatCents('16000000')).toBe('¥160,000.00')
    expect(formatCents(0)).toBe('¥0.00')
    expect(formatCents(null)).toBe('-')
    expect(formatCents(undefined)).toBe('-')
    expect(formatCents('not-a-number')).toBe('-')
  })

  it('converts cents to editable yuan values', () => {
    expect(centsToYuanInput(14500000)).toBe(145000)
    expect(centsToYuanInput('11300')).toBe(113)
    expect(centsToYuanInput(1)).toBe(0.01)
    expect(centsToYuanInput(0)).toBe(0)
    expect(centsToYuanInput(null)).toBe(0)
    expect(centsToYuanInput('not-a-number')).toBe(0)
  })

  it('converts yuan values back to integer cents without floating drift', () => {
    expect(yuanToCents(145000)).toBe(14500000)
    expect(yuanToCents('160000')).toBe(16000000)
    expect(yuanToCents(19.99)).toBe(1999)
    expect(yuanToCents(0.29)).toBe(29)
    expect(yuanToCents(1.005)).toBe(101)
    expect(yuanToCents(0)).toBe(0)
    expect(yuanToCents('')).toBeNull()
    expect(yuanToCents(null)).toBeNull()
    expect(yuanToCents('not-a-number')).toBeNull()
    expect(yuanToCents(Number.MAX_SAFE_INTEGER)).toBeNull()
  })
})
