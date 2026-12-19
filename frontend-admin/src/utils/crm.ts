export function formatConversionRate(value: number | string | null | undefined): string {
  if (value === null || value === undefined) return '-'
  const num = Number(value)
  if (!Number.isFinite(num)) return '-'
  return `${(num * 100).toFixed(1)}%`
}

export function maskMobilePreview(mobile: string | null | undefined): string {
  if (!mobile) return '-'
  const trimmed = mobile.trim()
  if (trimmed.length < 7) return '****'
  return `${trimmed.slice(0, 3)}****${trimmed.slice(-4)}`
}
