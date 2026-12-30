import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'

async function login(page: Page, username: string) {
  page.on('pageerror', (err) => console.log('[pageerror]', err.message))
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill('1001')
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
}

test('CRM lead creation, follow-up, conversion attribution and ROI', async ({ page }) => {
  const unique = Date.now()
  const mobile = `13888${String(unique).slice(-6)}`
  const customerName = `E2E 线索 ${unique}`
  await login(page, 'sales-a1')
  await page.goto(`${BASE_URL}/crm/leads`)
  await expect(page.getByRole('heading', { name: 'CRM 线索', exact: true })).toBeVisible()
  await expect(page.locator('.el-form-item').filter({ hasText: '渠道' }).locator('.el-select')).toContainText('渠道')

  await page.getByRole('button', { name: '新建线索' }).click()
  const createDrawer = page.locator('.el-drawer').filter({ hasText: '新建线索' })
  await expect(createDrawer).toBeVisible()
  await createDrawer.locator('.el-form-item').filter({ hasText: '姓名' }).locator('input').fill(customerName)
  await createDrawer.locator('.el-form-item').filter({ hasText: '手机号' }).locator('input').fill(mobile)
  const submitLead = createDrawer.getByRole('button', { name: '创建线索' })
  await expect(submitLead).toBeEnabled()
  await submitLead.click()
  await expect(page.locator('.el-table__row').filter({ hasText: customerName }).first()).toBeVisible()

  await page.locator('.el-table__row').filter({ hasText: customerName }).first().getByRole('button', { name: '详情' }).click()
  await expect(page.getByText('线索详情')).toBeVisible()
  await expect(page.getByText(mobile)).toHaveCount(0)
  await page.getByRole('button', { name: '查看明文' }).click()
  await expect(page.getByText(mobile)).toBeVisible()

  await page.locator('.el-drawer textarea').fill('E2E 首次电话沟通')
  await page.getByRole('button', { name: '保存跟进' }).click()
  await expect(page.getByText('跟进记录已保存')).toBeVisible()
  await page.getByRole('button', { name: '标记已试驾' }).click()
  await expect(page.getByText('线索状态已更新')).toBeVisible()

  await page.goto(`${BASE_URL}/crm/roi`)
  await expect(page.getByRole('heading', { name: 'CRM 渠道 ROI', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '新增渠道' })).toBeVisible()
})

test('CRM care task appointment and reception from appointment', async ({ browser }) => {
  const saContext = await browser.newContext({ baseURL: BASE_URL })
  const sa = await saContext.newPage()
  await login(sa, 'sa-a1')
  const token = await sa.evaluate(() => localStorage.getItem('demo-token') ?? '')
  const headers = { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }
  const created = await (await sa.request.post(`${BASE_URL}/api/crm/appointments`, {
    headers,
    data: {
      careTaskId: null,
      customerId: '6001',
      customerVehicleId: '6501',
      vin: 'VIN-DEMO-AFT-001',
      appointedAt: nextApptTime(),
      serviceType: 'MAINTENANCE',
      remark: 'E2E 预约',
    },
  })).json()
  const appointmentId = String(created.data?.id ?? '')
  expect(appointmentId).not.toBe('')

  await sa.goto(`${BASE_URL}/crm/care-tasks`)
  await expect(sa.getByRole('heading', { name: 'CRM 关怀任务', exact: true })).toBeVisible()
  await sa.goto(`${BASE_URL}/crm/appointments`)
  await expect(sa.getByRole('heading', { name: 'CRM 预约', exact: true })).toBeVisible()
  const appointmentNo = `APPT-${appointmentId}`
  await expect(sa.getByText(appointmentNo)).toBeVisible()

  const row = sa.locator('.el-table__row').filter({ hasText: appointmentNo }).first()
  await row.getByRole('button', { name: '从预约接车' }).click()
  await expect(sa.getByRole('heading', { name: '售后工单', exact: true })).toBeVisible()
  await expect(sa.locator('.el-form-item').filter({ hasText: '预约接车' }).locator('.el-select')).toContainText(appointmentNo)
  await sa.getByRole('button', { name: '接车并开单' }).click()
  await expect(sa.getByRole('heading', { name: '售后工单详情' })).toBeVisible()

  await sa.goto(`${BASE_URL}/crm/appointments`)
  const arrivedRow = sa.locator('.el-table__row').filter({ hasText: appointmentNo }).first()
  await expect(arrivedRow.getByText('已到店')).toBeVisible()
  await saContext.close()
})

function nextApptTime() {
  const tomorrow = new Date(Date.now() + 24 * 60 * 60 * 1000)
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${tomorrow.getFullYear()}-${pad(tomorrow.getMonth() + 1)}-${pad(tomorrow.getDate())} 10:00:00`
}

test('CRM pages have no horizontal overflow in dark mode at mobile and tablet widths', async ({ page }) => {
  await login(page, 'sales-a1')
  await page.getByRole('button', { name: '切换到暗色模式' }).click()
  for (const width of [390, 900, 1440]) {
    await page.setViewportSize({ width, height: 900 })
    for (const [path, heading] of [
      ['/crm/leads', 'CRM 线索'],
      ['/crm/care-tasks', 'CRM 关怀任务'],
      ['/crm/appointments', 'CRM 预约'],
      ['/crm/roi', 'CRM 渠道 ROI'],
    ] as const) {
      await page.goto(`${BASE_URL}${path}`)
      await expect(page.getByRole('heading', { name: heading, exact: true })).toBeVisible()
      await page.waitForLoadState('networkidle')
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)
      expect(overflow, `${path} at ${width}px should not overflow horizontally`).toBe(false)
    }
  }
})
