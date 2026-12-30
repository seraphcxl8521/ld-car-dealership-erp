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
  await expect(page.getByRole('heading', { name: '工作台' })).toBeVisible()
}

test('aftersales work order: reception, esign guard, FIFO issue, QC, settle, cashier confirm, release', async ({ browser }) => {
  const saContext = await browser.newContext({ baseURL: BASE_URL })
  const partsContext = await browser.newContext({ baseURL: BASE_URL })
  const techContext = await browser.newContext({ baseURL: BASE_URL })
  const qcContext = await browser.newContext({ baseURL: BASE_URL })
  const cashierContext = await browser.newContext({ baseURL: BASE_URL })
  const sa = await saContext.newPage()
  const parts = await partsContext.newPage()
  const tech = await techContext.newPage()
  const qc = await qcContext.newPage()
  const cashier = await cashierContext.newPage()

  const vin = `VIN-AFT-E2E-${Date.now()}`
  await login(sa, 'sa-a1')
  await sa.goto(`${BASE_URL}/aftersales/work-orders`)
  await expect(sa.getByRole('heading', { name: '售后工单' })).toBeVisible()
  await sa.getByRole('button', { name: '新建接车/开单' }).click()
  const createDrawer = sa.locator('.el-drawer').filter({ hasText: '新建接车' })
  await expect(createDrawer).toBeVisible()
  await createDrawer.getByPlaceholder('例如 VIN-AFT-DEMO-001').fill(vin)
  await createDrawer.getByRole('button', { name: '接车并开单' }).click()
  await expect(sa.getByRole('heading', { name: '售后工单详情' })).toBeVisible()
  const orderUrl = sa.url()

  await expect(sa.getByText('主委托书：未签署')).toBeVisible()
  await sa.getByRole('button', { name: '提交报价' }).click()
  await expect(sa.getByText('已估价')).toBeVisible()

  await sa.getByRole('button', { name: '派工（需先签章）' }).click()
  await expect(sa.getByText('Please complete the after-sales authorization e-sign first')).toBeVisible()

  await sa.getByRole('button', { name: '发起主委托书' }).click()
  await expect(sa.getByText('主委托书：未签署')).toBeVisible()
  await sa.getByRole('button', { name: '模拟签署主委托书' }).click()
  await expect(sa.getByText('主委托书：已签署')).toBeVisible()
  await sa.getByRole('button', { name: '派工（需先签章）' }).click()
  await expect(sa.getByText('已派工').first()).toBeVisible()

  await login(tech, 'tech-a1')
  await tech.goto(orderUrl)
  await tech.getByRole('button', { name: '技师开工' }).click()
  await expect(tech.getByText('维修中').first()).toBeVisible()

  await login(parts, 'parts-a1')
  await parts.goto(orderUrl)
  await parts.getByRole('button', { name: '发料' }).first().click()
  await expect(parts.getByText('已按 FIFO 发料 1')).toBeVisible()
  await expect(parts.getByText('WO_ISSUE').first()).toBeVisible()

  await sa.goto(orderUrl)
  await sa.getByRole('button', { name: '提交增项（刹车片 1 套 + 工时）' }).click()
  await expect(sa.getByText('增项已提交，等待客户确认')).toBeVisible()
  await sa.getByRole('button', { name: '模拟客户确认增项' }).click()
  await expect(sa.getByText(/High-value addendum/)).toBeVisible()
  await sa.getByRole('button', { name: '发起补充委托书' }).click()
  await expect(sa.getByText('委托书已发起（演示电子签章）')).toBeVisible()
  await sa.getByRole('button', { name: '模拟签署补充委托书' }).click()
  await expect(sa.getByText('委托书已模拟签署')).toBeVisible()
  await sa.getByRole('button', { name: '模拟客户确认增项' }).click()
  await expect(sa.getByText('客户已确认增项')).toBeVisible()

  await sa.getByRole('button', { name: '申请折让 ¥30（售后经理审批）' }).click()
  await expect(sa.getByText('折让审批已提交，等待售后经理审批')).toBeVisible()
  await login(sa, 'aftmgr-a1')
  await sa.goto(orderUrl)
  await sa.getByRole('button', { name: '售后经理通过折让' }).click()
  await expect(sa.getByText('折让审批已通过')).toBeVisible()
  await login(sa, 'sa-a1')
  await sa.goto(orderUrl)

  for (let attempt = 0; attempt < 10; attempt++) {
    await tech.goto(orderUrl)
    await expect(tech.getByRole('heading', { name: '售后工单详情' })).toBeVisible()
    const completeButton = tech.locator('button', { hasText: '完工' }).first()
    if ((await completeButton.count()) === 0) {
      break
    }
    await completeButton.click()
    await expect(tech.getByText('工时已完工')).toBeVisible()
  }

  await login(qc, 'qc-a1')
  await qc.goto(orderUrl)
  await qc.getByRole('button', { name: '质检通过' }).click()
  await expect(qc.getByText('质检通过').first()).toBeVisible()

  await sa.goto(orderUrl)
  await sa.getByRole('button', { name: '拆单结算' }).click()
  await expect(sa.getByText('已拆单结算')).toBeVisible()
  await expect(sa.getByText('应收与收款')).toBeVisible()
  await expect(sa.getByText('未收款').first()).toBeVisible()

  await sa.getByRole('button', { name: '提交客户自费线下转账' }).click()
  await expect(sa.getByText(/已提交，请出纳复核/)).toBeVisible()

  await login(cashier, 'cashier-a1')
  await cashier.goto(`${BASE_URL}/finance/cashier`)
  await cashier.getByRole('button', { name: '确认到账' }).first().click()
  await expect(cashier.getByText('已确认到账')).toBeVisible()

  await sa.goto(orderUrl)
  await sa.getByRole('button', { name: '上传定损/索赔凭证（演示）' }).click()
  await expect(sa.getByText('定损单已上传（演示）')).toBeVisible()
  await sa.getByRole('button', { name: '放行离厂' }).click()
  await expect(sa.getByText('已关账').first()).toBeVisible()
  await expect(sa.getByRole('button', { name: '放行离厂' })).toHaveCount(0)

  await saContext.close()
  await partsContext.close()
  await techContext.close()
  await qcContext.close()
  await cashierContext.close()
})
