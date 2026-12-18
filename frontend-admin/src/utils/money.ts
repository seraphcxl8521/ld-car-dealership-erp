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
