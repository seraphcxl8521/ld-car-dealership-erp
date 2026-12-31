import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'

async function login(page: Page, tenantId: number, username: string) {
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台' })).toBeVisible()
}

async function primaryColor(page: Page): Promise<string> {
  return page.evaluate(() =>
    getComputedStyle(document.documentElement).getPropertyValue('--el-color-primary').trim(),
  )
}

test('each tenant sees its own name, logo and theme color after login', async ({ browser }) => {
  const tenantAContext = await browser.newContext({ baseURL: BASE_URL })
  const tenantBContext = await browser.newContext({ baseURL: BASE_URL })
  const pageA = await tenantAContext.newPage()
  const pageB = await tenantBContext.newPage()

  await login(pageA, 1001, 'sales-a1')
  await expect(pageA.locator('.brand-name')).toHaveText('华东汽车集团')
  await expect(pageA.locator('.brand-logo')).toHaveAttribute('src', /\/tenant-logos\/tenant-a\.svg/)
  await expect(pageA.locator('.tenant')).toHaveText('华东汽车集团')
  await expect.poll(() => primaryColor(pageA)).toBe('#1f6feb')
  await expect(pageA).toHaveTitle('华东汽车集团 · ERP')

  await login(pageB, 1002, 'sales-b1')
  await expect(pageB.locator('.brand-name')).toHaveText('北方汽车集团')
  await expect(pageB.locator('.brand-logo')).toHaveAttribute('src', /\/tenant-logos\/tenant-b\.svg/)
  await expect(pageB.locator('.tenant')).toHaveText('北方汽车集团')
  await expect.poll(() => primaryColor(pageB)).toBe('#0f766e')
  await expect(pageB).toHaveTitle('北方汽车集团 · ERP')

  await pageA.locator('.account-btn').click()
  await pageA.getByText('退出登录').click()
  await expect(pageA).toHaveTitle('LD Car Dealer ERP Demo')
  const colorAfterLogout = await pageA.evaluate(() =>
    document.documentElement.style.getPropertyValue('--el-color-primary'),
  )
  expect(colorAfterLogout).toBe('')

  await tenantAContext.close()
  await tenantBContext.close()
})
