import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'

async function login(page: Page, tenantId: number, username: string) {
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
}

test('admin navigates operating analytics, switches caliber, and opens drilldown drawer', async ({ page }) => {
  await login(page, 1001, 'admin-a')

  // Seed one delivered vehicle via the same HTTP APIs the UI uses so the current-period
  // operating dashboard and drilldown have deterministic real data on every clean database.
  const seeded = await page.evaluate(async () => {
    const token = localStorage.getItem('demo-token') ?? ''
    const headers = {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
      'X-Store-Id': '1101',
    }
    const post = async (url: string, body?: unknown) => {
      const response = await fetch(url, {
        method: 'POST',
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
      })
      const payload = await response.json()
      if (!response.ok || payload.code !== 0) {
        throw new Error(`${url} failed: ${response.status} ${payload.message}`)
      }
      return payload.data
    }
    const vin = `VIN-E2E-ANALYTICS-${Date.now()}`
    const inbound = await post('/api/purchases/inbound', {
      vin,
      vehicleSkuId: 4001,
      purchasePriceCents: 14500000,
    })
    await post(`/api/vehicles/${inbound.id}/pdi?status=PASSED`)
    const order = await post('/api/sales-orders', {
      customerId: 6001,
      vehicleId: inbound.id,
      salePriceCents: 16000000,
    })
    const detail = await fetch(`/api/sales-orders/${order.id}`, { headers }).then((r) => r.json())
    const arId = detail.data.receivables[0].id
    const transfer = await post('/api/finance/transfers', {
      arId,
      amountCents: 16000000,
      voucherNote: 'analytics e2e seed',
    })
    await post(`/api/finance/payments/${transfer.id}/confirm`)
    await post(`/api/sales-orders/${order.id}/deliver`)
    return { orderId: order.id, vin }
  })
  expect(seeded.orderId).toBeTruthy()

  await page.getByRole('menuitem', { name: '经营分析', exact: true }).click()
  await expect(page.getByRole('heading', { name: '经营分析', exact: true })).toBeVisible()
  await expect(page.getByText('交车确认口径 / 下单口径切换')).toBeVisible()
  await expect(page.getByText('订单状态漏斗')).toBeVisible()
  await expect(page.locator('canvas').first()).toBeVisible()

  await page.getByRole('button', { name: '查看下钻明细' }).click()
  await expect(page.locator('.el-drawer')).toBeVisible()
  await expect(page.locator('.el-drawer')).toContainText('订单号')
  await expect(page.locator('.el-drawer')).toContainText(seeded.vin)
  await page.keyboard.press('Escape')

  await page.getByText('库存分析', { exact: true }).click()
  await expect(page.getByText('库龄分桶与预警（60 / 90 天）')).toBeVisible()
  await expect(page.getByText('合格证状态分布')).toBeVisible()

  await page.getByText('订单分析', { exact: true }).click()
  await page.locator('.el-form-item').filter({ hasText: '统计口径' }).locator('.el-select').click()
  await page.getByRole('option', { name: '下单口径' }).click()
  await expect(page.getByText('月度趋势（下单口径）')).toBeVisible()
})

test('admin and finance access finance analytics and switch margin caliber and consolidated view', async ({ page }) => {
  await login(page, 1001, 'gfinance-a')
  await page.getByRole('menuitem', { name: '财务分析', exact: true }).click()
  await expect(page.getByRole('heading', { name: '财务分析', exact: true })).toBeVisible()
  await expect(page.getByText('月度收入与毛利趋势（SNAPSHOT）')).toBeVisible()
  await expect(page.locator('canvas').first()).toBeVisible()

  await page.locator('.el-form-item').filter({ hasText: '毛利口径' }).locator('.el-select').click()
  await page.getByRole('option', { name: '动态累计毛利' }).click()
  await expect(page.getByText('月度收入与毛利趋势（DYNAMIC）')).toBeVisible()

  await page.locator('.el-switch').click()
  await expect(page.getByText('已抵消内部往来')).toBeVisible()

  await page.getByRole('button', { name: '成本构成下钻' }).click()
  await expect(page.locator('.el-drawer')).toBeVisible()
  await page.keyboard.press('Escape')

  await page.getByText('现金流', { exact: true }).click()
  await expect(page.getByText('支付渠道分布')).toBeVisible()
  await expect(page.getByText('待出纳复核在途')).toBeVisible()

  await page.getByText('风控敞口', { exact: true }).click()
  await expect(page.getByText('应收账龄分布')).toBeVisible()
  await expect(page.getByText('SPECIAL_DELIVERY 特批放车敞口')).toBeVisible()

  await page.getByText('关账合规', { exact: true }).click()
  await expect(page.getByText('门店关账矩阵')).toBeVisible()
  await expect(page.getByText('交车开票率')).toBeVisible()
})

test('admin desktop layout keeps operating and finance menus visible', async ({ page }) => {
  await login(page, 1001, 'admin-a')
  await expect(page.getByRole('menuitem', { name: '经营分析', exact: true })).toBeVisible()
  await expect(page.getByRole('menuitem', { name: '财务分析', exact: true })).toBeVisible()
  await page.getByRole('menuitem', { name: '经营分析', exact: true }).click()
  await expect(page.getByText('客户分析', { exact: true })).toBeVisible()
})

test('sales consultant sees only SELF operating analytics and no inventory or finance entry', async ({ page }) => {
  await login(page, 1001, 'sales-a1')

  await page.getByRole('menuitem', { name: '经营分析', exact: true }).click()
  await expect(page.getByRole('heading', { name: '经营分析', exact: true })).toBeVisible()
  await expect(page.getByRole('menuitem', { name: '财务分析', exact: true })).toHaveCount(0)
  await expect(page.getByText('库存分析', { exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '导出 CSV' })).toHaveCount(0)
  await expect(page.getByRole('menuitem', { name: '整车库存', exact: true })).toBeVisible()

  await page.goto(`${BASE_URL}/analytics/finance`)
  await expect(page.getByText('当前角色不可查看财务分析')).toBeVisible()
  await expect(page.getByText('月度收入与毛利趋势')).toHaveCount(0)

  const status = await page.evaluate(async () => {
    const token = localStorage.getItem('demo-token') ?? ''
    const inventory = await fetch('/api/analytics/operating/inventory', {
      headers: { Authorization: `Bearer ${token}` },
    })
    const finance = await fetch('/api/analytics/finance/profit', {
      headers: { Authorization: `Bearer ${token}` },
    })
    const exported = await fetch('/api/analytics/export?report=OPERATING', {
      headers: { Authorization: `Bearer ${token}` },
    })
    return { inventory: inventory.status, finance: finance.status, exported: exported.status }
  })
  expect(status.inventory).toBe(403)
  expect(status.finance).toBe(403)
  expect(status.exported).toBe(403)
})
