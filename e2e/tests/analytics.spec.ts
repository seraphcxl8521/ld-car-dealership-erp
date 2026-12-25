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

async function openMenuGroup(page: Page, groupName: string) {
  const group = page.getByRole('menuitem', { name: groupName, exact: true })
  if (await group.isVisible()) {
    if ((await group.getAttribute('aria-expanded')) !== 'true') {
      await group.click()
    }
  }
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

  await openMenuGroup(page, '经营与分析')
  await page.getByRole('menuitem', { name: '经营分析', exact: true }).click()
  await expect(page.getByRole('heading', { name: '经营分析', exact: true })).toBeVisible()
  await expect(page.getByText('交车确认口径 / 下单口径切换')).toBeVisible()
  await expect(page.getByText('订单状态漏斗')).toBeVisible()
  await expect(page.locator('canvas').first()).toBeVisible()

  await page.getByRole('button', { name: '查看下钻明细' }).click()
  await expect(page.locator('.el-drawer')).toBeVisible()
  await expect(page.locator('.el-drawer')).toContainText('订单号')
  await expect(page.locator('.el-drawer')).toContainText(seeded.vin)
  await expect(page.locator('.el-drawer')).toContainText('¥160,000.00')
  await expect(page.locator('.el-drawer')).not.toContainText('16000000')
  await page.keyboard.press('Escape')

  await page.getByText('库存分析', { exact: true }).click()
  await expect(page.getByText('库龄分桶与预警（60 / 90 天）')).toBeVisible()
  await expect(page.getByText('合格证状态分布')).toBeVisible()

  await page.getByText('售后维保', { exact: true }).click()
  await expect(page.getByText('售后产值趋势（结算确认口径）')).toBeVisible()
  await expect(page.getByText('180 天呆滞件（1 个）')).toBeVisible()
  await expect(page.getByText('低安全库存预警（1 个）')).toBeVisible()
  await expect(page.getByText('单车产值', { exact: true })).toBeVisible()
  await expect(page.getByText('售后直接毛利', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '工单下钻' }).click()
  await expect(page.locator('.el-drawer')).toBeVisible()
  await expect(page.locator('.el-drawer')).toContainText('WO-DEMO-REWORK-001')
  await page.keyboard.press('Escape')

  await page.getByText('CRM 获客与留存', { exact: true }).click()
  await expect(page.getByText('获客线索漏斗')).toBeVisible()
  await expect(page.getByText('二级渠道带毛利 ROI 排行')).toBeVisible()
  await expect(page.getByText('关怀任务履约', { exact: true })).toBeVisible()
  await expect(page.getByText('自售车籍留存三分法', { exact: true })).toBeVisible()
  await expect(page.locator('.el-table').filter({ hasText: '本店维保留存' }).first()).toBeVisible()
  await page.getByRole('button', { name: '渠道线索下钻' }).click()
  await expect(page.locator('.el-drawer')).toBeVisible()
  await expect(page.locator('.el-drawer')).toContainText('LEAD-8301')
  await page.keyboard.press('Escape')

  await page.getByText('订单分析', { exact: true }).click()
  await page.locator('.el-form-item').filter({ hasText: '统计口径' }).locator('.el-select').click()
  await page.getByRole('option', { name: '下单口径' }).click()
  await expect(page.getByText('月度趋势（下单口径）')).toBeVisible()
})

test('admin and finance access finance analytics and switch margin caliber and consolidated view', async ({ page }) => {
  await login(page, 1001, 'gfinance-a')
  await openMenuGroup(page, '经营与分析')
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
  await openMenuGroup(page, '经营与分析')
  await expect(page.getByRole('menuitem', { name: '经营分析', exact: true })).toBeVisible()
  await expect(page.getByRole('menuitem', { name: '财务分析', exact: true })).toBeVisible()
  await page.getByRole('menuitem', { name: '经营分析', exact: true }).click()
  await expect(page.getByText('客户分析', { exact: true })).toBeVisible()
})

test('sales consultant sees only SELF operating analytics and no inventory or finance entry', async ({ page }) => {
  await login(page, 1001, 'sales-a1')

  await openMenuGroup(page, '经营与分析')
  await page.getByRole('menuitem', { name: '经营分析', exact: true }).click()
  await expect(page.getByRole('heading', { name: '经营分析', exact: true })).toBeVisible()
  await expect(page.getByRole('menuitem', { name: '财务分析', exact: true })).toHaveCount(0)
  await expect(page.getByText('库存分析', { exact: true })).toHaveCount(0)
  await expect(page.getByText('售后维保', { exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '导出 CSV' })).toHaveCount(0)
  await openMenuGroup(page, '整车业务')
  await expect(page.getByRole('menuitem', { name: '整车库存', exact: true })).toBeVisible()

  await page.getByText('CRM 获客与留存', { exact: true }).click()
  await expect(page.getByText('当前为销售顾问个人视图')).toBeVisible()
  await expect(page.getByText('获客线索漏斗')).toBeVisible()
  await expect(page.getByRole('button', { name: '导出 CSV' })).toHaveCount(0)
  await expect(page.getByText('二级渠道带毛利 ROI 排行')).toHaveCount(0)
  await expect(page.getByText('自售车籍留存三分法').first()).toHaveCount(0)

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
    const aftersales = await fetch('/api/analytics/operating/aftersales', {
      headers: { Authorization: `Bearer ${token}` },
    })
    const crm = await fetch('/api/analytics/operating/crm', {
      headers: { Authorization: `Bearer ${token}` },
    }).then((r) => r.json())
    return { inventory: inventory.status, finance: finance.status, exported: exported.status,
      aftersales: aftersales.status, crmSelfOnly: crm.data?.selfOnly }
  })
  expect(status.inventory).toBe(403)
  expect(status.finance).toBe(403)
  expect(status.exported).toBe(403)
  expect(status.aftersales).toBe(403)
  expect(status.crmSelfOnly).toBe(true)
})

test('service advisor sees aftersales analytics with cost and margin fields hidden', async ({ page }) => {
  await login(page, 1001, 'sa-a1')
  await openMenuGroup(page, '经营与分析')
  await page.getByRole('menuitem', { name: '经营分析', exact: true }).click()
  await expect(page.getByRole('heading', { name: '经营分析', exact: true })).toBeVisible()
  await page.getByText('售后维保', { exact: true }).click()
  await expect(page.getByText('售后产值趋势（结算确认口径）')).toBeVisible()
  await expect(page.getByText('进厂台次', { exact: true })).toBeVisible()
  await expect(page.getByText('售后直接毛利', { exact: true })).toHaveCount(0)
  await expect(page.getByText('配件库存总成本', { exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '导出 CSV' })).toHaveCount(0)
})
