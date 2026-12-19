import { test, expect, type Page } from '@playwright/test'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'

async function platformLogin(page: Page) {
  await page.goto(`${BASE_URL}/platform/login`)
  await page.locator('.el-form-item').filter({ hasText: '平台账号' }).locator('input').fill('platform-admin')
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '租户管理' })).toBeVisible()
}

async function tenantLogin(page: Page, tenantId: string | number, username: string) {
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台' })).toBeVisible()
}

test('platform onboards tenant, tenant grants support, platform reads only, revocation kills access', async ({ browser }) => {
  const platformContext = await browser.newContext({ baseURL: BASE_URL, viewport: { width: 1440, height: 900 } })
  const tenantContext = await browser.newContext({ baseURL: BASE_URL, viewport: { width: 1440, height: 900 } })
  const platform = await platformContext.newPage()
  const tenant = await tenantContext.newPage()

  const suffix = Date.now()
  const tenantCode = `TENANT_E2E_${suffix}`
  const adminUsername = `admin_${suffix}`
  const tenantName = `E2E 新集团 ${suffix}`

  await platformLogin(platform)
  await platform.getByPlaceholder('如 TENANT_C').fill(tenantCode)
  await platform.getByPlaceholder('如 南方汽车集团').fill(tenantName)
  await platform.getByPlaceholder('如 admin-c').fill(adminUsername)
  await platform.getByRole('button', { name: '开通租户' }).click()
  await expect(platform.getByText('租户已开通：门店、9 个内置角色与集团管理员已初始化')).toBeVisible()
  await expect(platform.getByText(tenantName)).toBeVisible()

  // capture new tenant id via platform API using the platform token in this context
  const newTenantId = await platform.evaluate(async (code) => {
    const token = localStorage.getItem('platform-token')
    const res = await fetch('/api/platform/tenants', { headers: { Authorization: `Bearer ${token}` } })
    const body = await res.json()
    const found = body.data.find((t: { tenantCode: string; id: string }) => t.tenantCode === code)
    return found ? found.id : null
  }, tenantCode)
  expect(newTenantId).toBeTruthy()

  // new tenant admin logs in
  await tenantLogin(tenant, String(newTenantId), adminUsername)
  await tenant.goto(`${BASE_URL}/support-grants`)
  await expect(tenant.getByRole('heading', { name: '技术支持授权' })).toBeVisible()
  await tenant.getByPlaceholder('如 排查工单结算异常').fill('E2E 排障')
  await tenant.getByRole('button', { name: '签发授权' }).click()
  await expect(tenant.getByText('技术支持授权已创建')).toBeVisible()

  // platform sees the active grant and impersonates read-only
  await platform.goto(`${BASE_URL}/platform/support-grants`)
  await expect(platform.getByRole('heading', { name: '技术支持授权' })).toBeVisible()
  const firstEnter = platform.getByRole('button', { name: '只读进入' }).first()
  await expect(firstEnter).toBeEnabled()
  await firstEnter.click()
  await expect(platform.getByRole('heading', { name: '工作台' })).toBeVisible()
  const supportToken = await platform.evaluate(() => localStorage.getItem('demo-token'))
  expect(supportToken).toBeTruthy()

  // read-only support session can GET but not POST
  const getStatus = await platform.evaluate(async () => {
    const token = localStorage.getItem('demo-token')
    const res = await fetch('/api/vehicles', { headers: { Authorization: `Bearer ${token}` } })
    return res.status
  })
  expect(getStatus).toBe(200)
  const postStatus = await platform.evaluate(async () => {
    const token = localStorage.getItem('demo-token')
    const res = await fetch('/api/purchases/inbound', {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ vin: 'VIN-SUPPORT-E2E', vehicleSkuId: 4001, purchasePriceCents: 100 }),
    })
    return res.status
  })
  expect(postStatus).toBe(403)

  // tenant admin revokes the grant; support token becomes invalid immediately
  await tenant.reload()
  await expect(tenant.getByRole('button', { name: '撤销' }).first()).toBeVisible()
  await tenant.getByRole('button', { name: '撤销' }).first().click()
  await expect(tenant.getByText('授权已撤销，支持会话立即失效')).toBeVisible()
  const afterRevoke = await platform.evaluate(async () => {
    const token = localStorage.getItem('demo-token')
    const res = await fetch('/api/vehicles', { headers: { Authorization: `Bearer ${token}` } })
    return res.status
  })
  expect(afterRevoke).toBe(403)

  await platformContext.close()
  await tenantContext.close()
})
