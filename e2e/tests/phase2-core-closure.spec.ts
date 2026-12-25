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

test('admin navigates phase 2 management pages and generates reconciliation batch', async ({ page }) => {
  await login(page, 1001, 'admin-a')

  await page.goto(`${BASE_URL}/vehicle/transfers`)
  await expect(page.getByRole('heading', { name: '整车跨店调拨', exact: true })).toBeVisible()
  await expect(page.getByText('车辆质损隔离')).toBeVisible()
  await expect(page.getByText('整车盲盘')).toBeVisible()

  await page.goto(`${BASE_URL}/iam/users`)
  await expect(page.getByRole('heading', { name: '员工角色与踢下线管理', exact: true })).toBeVisible()
  await expect(page.getByText('admin-a', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '踢下线' }).first()).toBeVisible()

  await page.goto(`${BASE_URL}/master/catalog`)
  await expect(page.getByRole('heading', { name: '目录上下架与门店限价', exact: true })).toBeVisible()
  await expect(page.getByText('LYNKCO-03-2026')).toBeVisible()
  await expect(page.getByText('门店限价配置')).toBeVisible()

  await page.goto(`${BASE_URL}/master/customers`)
  await expect(page.getByRole('heading', { name: '客户主档与 PII 权限', exact: true })).toBeVisible()
  await expect(page.getByText('周先生')).toBeVisible()
  await page.getByRole('button', { name: '查看明文' }).first().click()
  await expect(page.getByText('已查看 PII 明文，操作已写入敏感读审计')).toBeVisible()
  await expect(page.getByText('13800001001')).toBeVisible()
})

test('cashier manages periods, reconciliation, vouchers and refunds', async ({ page }) => {
  await login(page, 1001, 'cashier-a1')

  await page.goto(`${BASE_URL}/finance/periods`)
  await expect(page.getByRole('heading', { name: '会计账期管理', exact: true })).toBeVisible()
  await expect(page.getByText('2026-12').first()).toBeVisible()

  await page.goto(`${BASE_URL}/finance/reconciliation`)
  await expect(page.getByRole('heading', { name: '日终对账与凭证导出', exact: true })).toBeVisible()
  await page.getByRole('button', { name: '生成对账批次' }).click()
  await expect(page.getByText('日终对账批次已生成')).toBeVisible()
  await expect(page.getByText('凭证底稿导出')).toBeVisible()
  await expect(page.getByRole('button', { name: '导出凭证 CSV' })).toBeVisible()

  await page.goto(`${BASE_URL}/finance/refunds`)
  await expect(page.getByRole('heading', { name: '退款单复核与放款', exact: true })).toBeVisible()
  await expect(page.getByText('新车退订与售后反结算共用统一退款单')).toBeVisible()
})

test('warehouse keeper sees vehicle transfer operations and blind stocktake controls', async ({ page }) => {
  await login(page, 1001, 'parts-a1')
  await page.goto(`${BASE_URL}/vehicle/transfers`)
  await expect(page.getByRole('heading', { name: '整车跨店调拨', exact: true })).toBeVisible()
  await page.getByRole('button', { name: '创建盲盘单' }).click()
  await expect(page.getByText('盲盘单已创建，账面 VIN 已隐蔽')).toBeVisible()
  await expect(page.getByText('录入实盘 VIN')).toBeVisible()
})
