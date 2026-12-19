import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'

async function login(page: Page, username: string) {
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill('1001')
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
}

test('parts stock links to purchase orders and purchase page renders', async ({ page }) => {
  await login(page, 'parts-a2')
  await page.goto(`${BASE_URL}/aftersales/parts`)
  await page.getByRole('button', { name: '配件采购' }).click()
  await expect(page.getByRole('heading', { name: '配件采购', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '创建采购单' })).toBeVisible()
})

test('payables and invoices pages render for finance', async ({ page }) => {
  await login(page, 'gfinance-a')
  await page.goto(`${BASE_URL}/finance/payables`)
  await expect(page.getByRole('heading', { name: '应付管理', exact: true })).toBeVisible()
  await page.goto(`${BASE_URL}/finance/invoices`)
  await expect(page.getByRole('heading', { name: '发票管理', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '开具发票' })).toBeVisible()
})

test('new finance and purchase pages have no horizontal overflow at mobile width', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await login(page, 'gfinance-a')
  for (const path of ['/aftersales/purchase-orders', '/finance/payables', '/finance/invoices']) {
    await page.goto(`${BASE_URL}${path}`)
    await page.waitForLoadState('networkidle')
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)
    expect(overflow, `${path} should not overflow horizontally`).toBe(false)
  }
})
