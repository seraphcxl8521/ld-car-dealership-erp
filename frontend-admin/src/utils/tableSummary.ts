import { formatCents } from './money'

export interface SummaryColumnLike {
  property?: string
}

export interface SummaryConfig {
  /** 金额列（单位分），按元展示合计 */
  moneyProps?: string[]
  /** 数量列，按整数展示合计 */
  countProps?: string[]
  /** 第一列展示的合计文案 */
  label?: string
}

function formatMoneySummary(cents: number): string {
  const text = formatCents(cents)
  return text === '-' ? '¥0.00' : text
}

function resolveValue(row: Record<string, unknown>, prop: string): unknown {
  if (!prop) return undefined
  if (!prop.includes('.')) return row[prop]
  return prop.split('.').reduce<unknown>((acc, key) => {
    if (acc === null || acc === undefined || typeof acc !== 'object') return undefined
    return (acc as Record<string, unknown>)[key]
  }, row)
}

/**
 * 生成 el-table 的 summary-method：第一列展示「合计」，仅对配置的金额列与数量列求和（当前页）。
 */
export function createSummaryMethod(config: SummaryConfig) {
  const moneyProps = new Set(config.moneyProps ?? [])
  const countProps = new Set(config.countProps ?? [])
  const label = config.label ?? '合计'
  return ({
    columns,
    data,
  }: {
    columns: SummaryColumnLike[]
    data: Array<Record<string, unknown>>
  }): string[] =>
    columns.map((column, index) => {
      const prop = column.property ?? ''
      if (index === 0) return label
      if (moneyProps.has(prop)) {
        const sum = data.reduce((acc, row) => acc + (Number(resolveValue(row, prop)) || 0), 0)
        return formatMoneySummary(sum)
      }
      if (countProps.has(prop)) {
        const sum = data.reduce((acc, row) => acc + (Number(resolveValue(row, prop)) || 0), 0)
        return String(sum)
      }
      return ''
    })
}
