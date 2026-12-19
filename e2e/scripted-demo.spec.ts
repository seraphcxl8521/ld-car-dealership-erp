import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'
const SCREENSHOT_DIR = 'demo-screenshots'

async function shot(page: Page, name: string) {
  await page.waitForLoadState('networkidle')
  await page.evaluate(() => document.fonts.ready)
  await page.waitForTimeout(400)
  await page.screenshot({ path: `${SCREENSHOT_DIR}/${name}.png`, fullPage: true })
}

async function login(page: Page, tenantId: number, username: string) {
  await page.goto(`${BASE_URL}/login`)
  await shot(page, '01-login')
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台' })).toBeVisible()
  await shot(page, `02-dashboard-${username}`)
}

test('manual walkthrough', async ({ browser }) => {
  const salesContext = await browser.newContext({ baseURL: BASE_URL })
  const cashierContext = await browser.newContext({ baseURL: BASE_URL })
  const sales = await salesContext.newPage()
  const cashier = await cashierContext.newPage()

  await login(sales, 1001, 'sales-a1')

  await sales.goto(`${BASE_URL}/purchases`)
  await shot(sales, '03-purchase-empty')
  const vin = `VIN-MANUAL-${Date.now()}`
  await sales.getByPlaceholder('例如 VIN-LYNKCO-03-003').fill(vin)
  await shot(sales, '04-purchase-filled')
  await sales.getByRole('button', { name: '扫码验收入库' }).click()
  await expect(sales.getByText(`VIN ${vin} 已入库，销售可锁车`)).toBeVisible()
  await shot(sales, '05-purchase-done')

  await sales.goto(`${BASE_URL}/sales-orders`)
  await shot(sales, '06-sales-list-before-order')
  await sales.getByRole('button', { name: '建单并锁车' }).click()
  await expect(sales).toHaveURL(/\/sales-orders\/\d+/)
  await expect(sales.getByText('订单详情')).toBeVisible()
  await shot(sales, '07-order-detail')

  await sales.getByRole('button', { name: '提交线下转账收款单' }).click()
  await expect(sales.getByText(/已提交，等待出纳复核/)).toBeVisible()
  await shot(sales, '08-transfer-submitted')

  await login(cashier, 1001, 'cashier-a1')
  await cashier.goto(`${BASE_URL}/finance/cashier`)
  await shot(cashier, '09-cashier-queue')
  await cashier.getByRole('button', { name: '确认到账' }).first().click()
  await expect(cashier.getByText('已确认到账')).toBeVisible()
  await shot(cashier, '10-cashier-confirmed')

  await sales.goto(`${BASE_URL}/sales-orders`)
  await sales.getByText('详情').first().click()
  await expect(sales.getByRole('button', { name: '进入交车确认' })).toBeEnabled()
  await shot(sales, '11-order-after-confirm')
  await sales.getByRole('button', { name: '标记 PDI 合格' }).click()
  await expect(sales.getByText('PDI 已标记为合格')).toBeVisible()
  await shot(sales, '12-pdi-passed')

  await sales.getByRole('button', { name: '进入交车确认' }).click()
  await shot(sales, '13-delivery-check')
  await sales.getByRole('button', { name: '确认交车' }).click()
  await expect(sales.getByText('车辆已交付')).toBeVisible()
  await shot(sales, '14-delivery-done')

  await login(sales, 1002, 'sales-b1')
  await sales.goto(`${BASE_URL}/vehicles`)
  await expect(sales.getByText('VIN-LYNKCO-08-001')).toBeVisible()
  await expect(sales.getByText('VIN-LYNKCO-03-001')).toHaveCount(0)
  await shot(sales, '15-tenant-b-isolation')

  await login(sales, 1001, 'admin-a')
  await sales.goto(`${BASE_URL}/vehicles`)
  await sales.locator('.store-select').click()
  await sales.keyboard.press('ArrowDown')
  await sales.keyboard.press('Enter')
  await expect(sales.getByText('VIN-LYNKCO-03-002')).toBeVisible()
  await shot(sales, '16-store-a2')

  await sales.locator('.store-select').click()
  await sales.keyboard.press('ArrowDown')
  await sales.keyboard.press('Enter')
  await expect(sales.getByText('VIN-BENZ-C260-002')).toBeVisible()
  await shot(sales, '17-store-a3')

  await salesContext.close()
  await cashierContext.close()
})
