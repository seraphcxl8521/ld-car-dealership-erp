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

test('help assistant offline drawer: ask, permission-filtered jump, and feedback', async ({ page }) => {
  await login(page, 'sales-a1')
  await page.goto(`${BASE_URL}/sales-orders`)
  await expect(page.getByRole('heading', { name: '销售订单' })).toBeVisible()

  await page.getByRole('button', { name: 'AI助手', exact: true }).click()
  const drawer = page.getByRole('complementary', { name: 'ERP 帮助助手', exact: true })
  await expect(drawer).toBeVisible()
  await expect(drawer.getByText('请勿输入客户手机号、身份证号等敏感信息')).toBeVisible()
  await expect(drawer.getByText(/离线检索模式/).first()).toBeVisible()

  // Sales consultant asks a sales question and receives grounded offline answer with permitted route.
  await drawer.getByRole('button', { name: '新车订单满足什么条件才能交车？' }).click()
  await expect(drawer.getByText(/PDI|合同|交车/).first()).toBeVisible({ timeout: 10_000 })
  const salesRoute = drawer.locator('button.route-card', { hasText: '销售订单' })
  await expect(salesRoute).toBeVisible()
  await expect(drawer.getByText('/finance/periods')).toHaveCount(0)

  // Clicking a route card navigates and closes the drawer.
  await salesRoute.click()
  await expect(page).toHaveURL(/\/sales-orders$/)
  await expect(drawer).toHaveCount(0)

  // Re-open, ask a finance-closing question: must not expose /finance/periods to sales consultant.
  await page.getByRole('button', { name: 'AI助手', exact: true }).click()
  const input = drawer.locator('textarea')
  await input.fill('怎么把上个月已经关账的账期重新打开？')
  await drawer.getByRole('button', { name: '发送' }).click()
  await expect(drawer.getByText(/反关账|账期/).first()).toBeVisible({ timeout: 10_000 })
  await expect(drawer.getByText('/finance/periods')).toHaveCount(0)

  // Submit negative feedback.
  await drawer.getByRole('button', { name: '点踩' }).last().click()
  await page.getByRole('dialog', { name: '请选择反馈原因' }).getByRole('button', { name: '提交' }).click()
  await expect(page.getByText('已记录反馈，我们会持续完善帮助内容')).toBeVisible({ timeout: 10_000 })
})
