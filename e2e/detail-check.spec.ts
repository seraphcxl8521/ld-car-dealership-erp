import { test } from '@playwright/test'

test('detail vehicle status', async ({ page }) => {
  await page.goto('http://127.0.0.1:5173/login')
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill('1001')
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill('sales-a1')
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill('demo1234')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.waitForSelector('main')
  const order = await page.evaluate(async () => {
    const token = localStorage.getItem('demo-token')
    const res = await fetch('/api/sales-orders', {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ customerId: '6001', vehicleId: '5001', salePriceCents: 20000000 }),
    })
    return res.json()
  })
  console.log('CREATE:', JSON.stringify(order))
  await page.goto(`http://127.0.0.1:5173/sales-orders/${order.data.id}`)
  await page.waitForTimeout(500)
  const statusText = await page.locator('.el-descriptions').first().innerText()
  console.log('DESCRIPTIONS:', statusText)
  const orderJson = await page.evaluate(async () => {
    const token = localStorage.getItem('demo-token')
    const list = await (await fetch('/api/sales-orders', {
      headers: { Authorization: `Bearer ${token}` },
    })).json()
    return list.data[0]
  })
  console.log('ORDER:', JSON.stringify(orderJson))
  const html = await page.locator('.el-descriptions').first().innerHTML()
  console.log('DESCRIPTIONS_HTML:', html.slice(0, 3000))
})
