export function formatCents(cents: number | string | null | undefined): string {
  if (cents === null || cents === undefined) {
    return '-'
  }
  const value = Number(cents)
  if (!Number.isFinite(value)) {
    return '-'
  }
  return new Intl.NumberFormat('zh-CN', {
    style: 'currency',
    currency: 'CNY',
    minimumFractionDigits: 2,
  }).format(value / 100)
}

const MAX_SAFE_CENTS = Number.MAX_SAFE_INTEGER

export function centsToYuanInput(cents: number | string | null | undefined): number {
  if (cents === null || cents === undefined) {
    return 0
  }
  const value = Number(cents)
  if (!Number.isFinite(value)) {
    return 0
  }
  return Number((value / 100).toFixed(2))
}

export function yuanToCents(yuan: number | string | null | undefined): number | null {
  if (yuan === null || yuan === undefined || yuan === '') {
    return null
  }
  const value = Number(yuan)
  if (!Number.isFinite(value)) {
    return null
  }
  const cents = Math.round((value + Number.EPSILON) * 100)
  if (!Number.isSafeInteger(cents) || Math.abs(cents) > MAX_SAFE_CENTS) {
    return null
  }
  return cents
}
