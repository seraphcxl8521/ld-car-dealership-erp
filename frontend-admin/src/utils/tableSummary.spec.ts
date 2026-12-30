import { describe, expect, it } from 'vitest'
import { createSummaryMethod } from './tableSummary'

describe('createSummaryMethod', () => {
  const columns = [
    { property: 'orderNo' },
    { property: 'quantity' },
    { property: 'paidAmountCents' },
    { property: 'rateBps' },
  ]

  it('第一列显示合计，仅汇总配置的金额列与数量列', () => {
    const method = createSummaryMethod({ moneyProps: ['paidAmountCents'], countProps: ['quantity'] })
    const result = method({
      columns,
      data: [
        { quantity: 2, paidAmountCents: 10000, rateBps: 500 },
        { quantity: 3, paidAmountCents: 25050, rateBps: 200 },
      ],
    })
    expect(result).toEqual(['合计', '5', '¥350.50', ''])
  })

  it('支持嵌套字段并处理负数与空数据', () => {
    const method = createSummaryMethod({
      moneyProps: ['batch.amountCents'],
      countProps: ['batch.localCount'],
    })
    const nestedColumns = [
      { property: 'batchNo' },
      { property: 'batch.localCount' },
      { property: 'batch.amountCents' },
    ]
    expect(
      method({
        columns: nestedColumns,
        data: [{ batch: { localCount: 2, amountCents: -1500 } }],
      }),
    ).toEqual(['合计', '2', '-¥15.00'])
    expect(method({ columns: nestedColumns, data: [] })).toEqual(['合计', '0', '¥0.00'])
  })
})
