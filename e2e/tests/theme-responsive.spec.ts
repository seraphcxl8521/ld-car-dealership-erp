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

test('theme toggle persists in dark mode and keeps tenant accent readable', async ({ page }) => {
  await login(page, 'sales-a1')
  await page.getByRole('button', { name: '切换到暗色模式' }).click()

  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  await expect.poll(() => page.evaluate(() => getComputedStyle(document.body).backgroundColor)).toBe('rgb(17, 17, 19)')
  await expect.poll(() => page.evaluate(() => localStorage.getItem('ld-erp-theme'))).toBe('dark')

  const accent = await page.evaluate(() => {
    const primary = getComputedStyle(document.documentElement).getPropertyValue('--el-color-primary').trim()
    const toRgb = (hex: string) => {
      const [r, g, b] = [1, 3, 5].map((index) => parseInt(hex.slice(index, index + 2), 16) / 255)
      const channel = (value: number) => (value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4))
      return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }
    const ratio = (a: string, b: string) => {
      const [x, y] = [toRgb(a), toRgb(b)]
      return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05)
    }
    return {
      primary,
      contrastOnSurface: ratio(primary, '#2c2c2e'),
      contrastOnButton: ratio(primary, '#0b0b0d'),
    }
  })
  expect(accent.primary).not.toBe('#1f6feb')
  expect(accent.contrastOnSurface).toBeGreaterThanOrEqual(4.5)
  expect(accent.contrastOnButton).toBeGreaterThanOrEqual(4.5)

  await page.reload()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')

  await page.getByRole('button', { name: '切换到浅色模式' }).click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light')
  await expect.poll(() => page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue('--el-color-primary').trim())).toBe('#1f6feb')
})

test('mobile layout has no page-level horizontal overflow in dark mode', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto(`${BASE_URL}/login`)
  await page.getByRole('button', { name: '切换到暗色模式' }).click()

  for (const [path, heading] of [
    ['/login', null],
    ['/dashboard', '工作台'],
    ['/vehicles', '整车库存'],
    ['/purchases', '采购入库'],
    ['/sales-orders', '销售订单'],
    ['/finance/cashier', '收款与资金'],
    ['/aftersales/work-orders', '售后工单'],
    ['/aftersales/parts', '配件库存'],
    ['/support-grants', '技术支持授权'],
  ] as const) {
    if (path !== '/login') {
      if (path === '/dashboard') {
        await login(page, 'sales-a1')
      } else {
        await page.goto(`${BASE_URL}${path}`)
      }
      await expect(page.getByRole('heading', { name: heading!, exact: true })).toBeVisible()
    }
    await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
  }
})
