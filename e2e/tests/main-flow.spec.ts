import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'

async function login(page: Page, tenantId: number, username: string) {
  page.on('console', (msg) => console.log(`[page:${msg.type()}]`, msg.text()))
  page.on('pageerror', (err) => console.log('[pageerror]', err.message))
  page.on('requestfailed', (req) => console.log('[requestfailed]', req.url(), req.failure()?.errorText))
  page.on('response', (res) => {
    if (res.url().includes('/api/')) console.log('[api]', res.status(), res.url())
  })
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台' })).toBeVisible()
}

test('inbound, lock, cashier confirm, PDI, delivery', async ({ browser }) => {
  const salesContext = await browser.newContext({ baseURL: BASE_URL })
  const keeperContext = await browser.newContext({ baseURL: BASE_URL })
  const cashierContext = await browser.newContext({ baseURL: BASE_URL })
  const advisorContext = await browser.newContext({ baseURL: BASE_URL })
  const salesPage = await salesContext.newPage()
  const keeperPage = await keeperContext.newPage()
  const cashierPage = await cashierContext.newPage()
  const advisorPage = await advisorContext.newPage()

  await login(keeperPage, 1001, 'parts-a1')
  await keeperPage.goto(`${BASE_URL}/purchases`)
  const vin = `VIN-E2E-${Date.now()}`
  await keeperPage.getByRole('button', { name: '新建', exact: true }).click()
  const inboundDrawer = keeperPage.locator('.el-drawer').filter({ hasText: '新建采购入库' })
  await expect(inboundDrawer).toBeVisible()
  await inboundDrawer.getByPlaceholder('例如 VIN-LYNKCO-03-003').fill(vin)
  await inboundDrawer.getByRole('button', { name: '扫码验收入库' }).click()
  await expect(keeperPage.getByText(`VIN ${vin} 已入库，销售可锁车`)).toBeVisible()

  await login(salesPage, 1001, 'sales-a1')
  await salesPage.goto(`${BASE_URL}/sales-orders`)
  await salesPage.getByRole('button', { name: '新建订单', exact: true }).click()
  const orderDrawer = salesPage.locator('.el-drawer').filter({ hasText: '新建现车订单' })
  await expect(orderDrawer).toBeVisible()
  const vehicleSelect = orderDrawer.locator('.el-form-item').filter({ hasText: '现车' }).locator('.el-select')
  await expect(vehicleSelect).toContainText('VIN-')
  await orderDrawer.getByRole('button', { name: '建单并锁车' }).click()
  await expect(salesPage).toHaveURL(/\/sales-orders\/\d+/)
  const orderUrl = salesPage.url()
  await expect(salesPage.getByText('订单详情')).toBeVisible()

  await login(advisorPage, 1001, 'sa-a1')
  await advisorPage.goto(orderUrl)
  await advisorPage.getByRole('button', { name: '标记 PDI 合格' }).click()
  await expect(advisorPage.getByText('PDI 已标记为合格')).toBeVisible()

  await salesPage.getByRole('button', { name: '提交线下转账收款单' }).click()
  await expect(salesPage.getByText(/已提交，等待出纳复核/)).toBeVisible()

  await login(cashierPage, 1001, 'cashier-a1')
  await cashierPage.goto(`${BASE_URL}/finance/cashier`)
  await expect(cashierPage.getByRole('button', { name: '确认到账' }).first()).toBeVisible()
  await cashierPage.getByRole('button', { name: '确认到账' }).first().click()
  await expect(cashierPage.getByText('已确认到账')).toBeVisible()

  await salesPage.goto(orderUrl)
  await expect(salesPage.getByText('已收款')).toBeVisible()
  await salesPage.getByRole('button', { name: '进入交车确认' }).click()
  await salesPage.getByRole('button', { name: '确认交车' }).click()
  await expect(salesPage.getByText('车辆已交付')).toBeVisible()
  await expect(salesPage.getByText('已交车').first()).toBeVisible()

  await salesContext.close()
  await keeperContext.close()
  await cashierContext.close()
  await advisorContext.close()
})
