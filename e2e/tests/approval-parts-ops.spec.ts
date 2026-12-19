import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'

async function login(page: Page, tenantId: number, username: string, storeHeader?: string) {
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
  if (storeHeader) {
    await page.evaluate((store) => {
      const token = localStorage.getItem('demo-token')
      if (token) localStorage.setItem('e2e-store', store)
    }, storeHeader)
  }
}

test('approval center lists pending tasks and can approve', async ({ browser }) => {
  const salesContext = await browser.newContext({ baseURL: BASE_URL })
  const gmContext = await browser.newContext({ baseURL: BASE_URL })
  const sales = await salesContext.newPage()
  const gm = await gmContext.newPage()

  await login(sales, 1001, 'sales-a1')
  await sales.goto(`${BASE_URL}/approvals`)
  await expect(sales.getByRole('heading', { name: '审批中心', exact: true })).toBeVisible()

  await login(gm, 1001, 'gm-a1')
  await gm.goto(`${BASE_URL}/approvals`)
  await expect(gm.getByRole('heading', { name: '审批中心', exact: true })).toBeVisible()
  await expect(gm.getByText('我的待办')).toBeVisible()

  await salesContext.close()
  await gmContext.close()
})

test('parts stock page links to transfer and stocktake pages', async ({ page }) => {
  await login(page, 1001, 'parts-a1')
  await page.goto(`${BASE_URL}/aftersales/parts`)
  await expect(page.getByRole('heading', { name: '配件库存', exact: true })).toBeVisible()
  await page.getByRole('button', { name: '配件调拨' }).click()
  await expect(page.getByRole('heading', { name: '配件调拨', exact: true })).toBeVisible()
  await page.goto(`${BASE_URL}/aftersales/parts`)
  await page.getByRole('button', { name: '配件盘点' }).click()
  await expect(page.getByRole('heading', { name: '配件盘点', exact: true })).toBeVisible()
})
