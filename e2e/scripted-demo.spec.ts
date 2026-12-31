import { test, expect, type Browser, type Page } from '@playwright/test'
import { writeStoryHtml, type DemoShot, type DemoStory, type DemoStep } from './demo-report'

const BASE_URL = 'http://127.0.0.1:5173'
const PASSWORD = 'demo1234'
const RUN_STAMP = new Date().toLocaleString('sv-SE', { hour12: false }).slice(0, 16)
const SHANGHAI_TZ = 'Asia/Shanghai'
const DEMO_SEED_PERIOD = '2026-12'

function currentPeriod() {
  return new Date().toLocaleDateString('sv-SE', { timeZone: SHANGHAI_TZ }).slice(0, 7)
}

function futureAppointmentTime() {
  const target = new Date(Date.now() + 24 * 60 * 60 * 1000)
  return target.toLocaleString('sv-SE', { timeZone: SHANGHAI_TZ, hour12: false }).slice(0, 19)
}

async function shot(page: Page, storyDir: string, name: string, caption: string): Promise<DemoShot> {
  await page.waitForLoadState('networkidle')
  await page.evaluate(() => document.fonts.ready)
  await page.waitForTimeout(300)
  const file = `${name}.png`
  await page.screenshot({ path: `demo-screenshots/${storyDir}/${file}`, fullPage: true })
  return { file, caption }
}

async function login(page: Page, tenantId: number, username: string) {
  await page.goto(`${BASE_URL}/login`)
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台' })).toBeVisible()
}

async function openAccount(browser: Browser, tenantId: number, username: string) {
  const context = await browser.newContext({ baseURL: BASE_URL, viewport: { width: 1440, height: 900 } })
  const page = await context.newPage()
  await login(page, tenantId, username)
  return { context, page }
}

async function switchStore(page: Page, storeId: string) {
  const names: Record<string, string> = { '1102': 'A2 城东店', '1103': 'A3 城西店' }
  await page.locator('.store-select').click()
  await page.locator('.el-select-dropdown__item').filter({ hasText: names[storeId] ?? storeId }).click()
  await expect(page.locator('.store-select')).toContainText(names[storeId] ?? storeId)
}

async function fillFormItem(page: Page, label: string, value: string) {
  const item = page.locator('.el-form-item').filter({ hasText: label }).first()
  await item.locator('input, textarea').first().fill(value)
}

async function setPeriod(page: Page, period: string) {
  const input = page.locator('.el-form-item').filter({ hasText: '账期' }).locator('input').first()
  await input.fill(period)
  await input.blur()
}

async function writeStory(story: DemoStory) {
  const target = writeStoryHtml(story, RUN_STAMP)
  console.log(`story html: ${target}`)
}

test('故事 1：核心成交链路', async ({ browser }) => {
  const dir = 'core'
  const steps: DemoStep[] = []
  const vin = `VIN-DEMO-${Date.now().toString().slice(-6)}`

  const keeper = await openAccount(browser, 1001, 'parts-a1')
  const sales = await openAccount(browser, 1001, 'sales-a1')
  const cashier = await openAccount(browser, 1001, 'cashier-a1')
  const advisor = await openAccount(browser, 1001, 'sa-a1')
  const tenantB = await openAccount(browser, 1002, 'sales-b1')

  const keeperHome = await shot(keeper.page, dir, '01-keeper-dashboard', '库管 parts-a1 登录后的工作台：租户 1001、A1 旗舰店')
  await keeper.page.goto(`${BASE_URL}/purchases`)
  await keeper.page.getByRole('button', { name: '新建', exact: true }).click()
  await keeper.page.getByPlaceholder('例如 VIN-LYNKCO-03-003').fill(vin)
  const purchasePrice = keeper.page.locator('.el-form-item').filter({ hasText: '采购价' }).locator('input')
  await purchasePrice.fill('145000')
  await purchasePrice.blur()
  const purchaseFilled = await shot(keeper.page, dir, '02-purchase-filled', `采购入库表单：VIN ${vin}，车型 领克 03，采购价 145,000.00 元`)
  await keeper.page.getByRole('button', { name: '扫码验收入库' }).click()
  await expect(keeper.page.getByText(`VIN ${vin} 已入库，销售可锁车`)).toBeVisible()
  const purchaseDone = await shot(keeper.page, dir, '03-purchase-done', '入库成功：采购单状态“已完成”，车辆进入在库台账')
  steps.push({
    title: '库管登录并采购入库',
    body: `库管在“采购入库”填写 VIN ${vin}，车型 SKU 保持“领克 03 2026 2.0TD 劲Pro / LYNKCO-03-2026”，把采购价改为 145000 元（默认 180000 元），点击“扫码验收入库”。`,
    shots: [keeperHome, purchaseFilled, purchaseDone],
    callout: 'VIN 是整车唯一锚点；入库后销售只能基于在库 VIN 建单，避免无车销售和重复销售。',
  })

  await sales.page.goto(`${BASE_URL}/sales-orders`)
  await sales.page.getByRole('button', { name: '新建订单', exact: true }).click()
  await sales.page.locator('.el-form-item').filter({ hasText: '现车' }).locator('.el-select').click()
  await sales.page.getByRole('option', { name: vin }).click()
  await fillFormItem(sales.page, '成交价', '160000')
  const orderForm = await shot(sales.page, dir, '04-order-form', `销售建单：客户周先生、现车 ${vin}、成交价 160,000.00 元`)
  await sales.page.getByRole('button', { name: '建单并锁车' }).click()
  await expect(sales.page).toHaveURL(/\/sales-orders\/\d+/)
  const orderUrl = sales.page.url()
  await expect(sales.page.getByText('订单详情')).toBeVisible()
  await expect(sales.page.getByText('已锁车').first()).toBeVisible()
  const orderDetail = await shot(sales.page, dir, '05-order-detail', '建单成功：订单已签约、车辆已锁车、PDI 待处理、应收 160,000.00 元未收款')
  steps.push({
    title: '销售建单并锁车',
    body: '销售选择客户和刚入库的现车，填写成交价后点击“建单并锁车”；页面跳转到订单详情。',
    shots: [orderForm, orderDetail],
    callout: '建单与锁车在同一事务完成：车辆从“在库”变为“已锁车”，其他销售不能再锁这台 VIN，同时生成应收单。',
  })

  await sales.page.getByRole('button', { name: '提交线下转账收款单' }).click()
  await expect(sales.page.getByText(/已提交，等待出纳复核/)).toBeVisible()
  const transferSubmitted = await shot(sales.page, dir, '06-transfer-submitted', '销售提交线下转账后：收款单进入待出纳复核，已收仍为 0，未收不变')
  steps.push({
    title: '销售发起线下转账',
    body: '在订单详情“应收与收款”区域保持默认全额 160000 元，点击“提交线下转账收款单”。',
    shots: [transferSubmitted],
    callout: '销售只是制单；未经出纳核对到账，不计实收、不推进订单、不放车。',
  })

  await cashier.page.goto(`${BASE_URL}/finance/cashier`)
  const cashierQueue = await shot(cashier.page, dir, '07-cashier-queue', '出纳复核队列出现待复核收款单：渠道 BANK_TRANSFER，金额 160,000.00 元')
  await cashier.page.getByRole('button', { name: '确认到账' }).first().click()
  await expect(cashier.page.getByText('已确认到账')).toBeVisible()
  const cashierConfirmed = await shot(cashier.page, dir, '08-cashier-confirmed', '出纳确认到账：写入不可变实收流水，队列清空')
  steps.push({
    title: '出纳复核确认到账',
    body: '切换到出纳窗口，在“出纳复核”队列点击“确认到账”。',
    shots: [cashierQueue, cashierConfirmed],
    callout: '出纳确认后应收从“未收款”变为“已收款”，订单从 SIGNED 推进为 FULL_PAID。',
  })

  await sales.page.goto(`${BASE_URL}/sales-orders`)
  await sales.page.getByText('详情').first().click()
  await expect(sales.page.getByText('已结清').first()).toBeVisible()
  const orderPaid = await shot(sales.page, dir, '09-order-paid', '销售刷新订单详情：订单已结清、应收已收款')

  await advisor.page.goto(orderUrl)
  await advisor.page.getByRole('button', { name: '标记 PDI 合格' }).click()
  await expect(advisor.page.getByText('PDI 已标记为合格')).toBeVisible()
  const pdiPassed = await shot(advisor.page, dir, '10-pdi-passed', '服务顾问 sa-a1 标记 PDI 合格：PDI 状态变为已合格')
  steps.push({
    title: '服务顾问标记 PDI 合格',
    body: '销售订单已结清后，服务顾问在订单详情点击“标记 PDI 合格”。',
    shots: [orderPaid, pdiPassed],
    callout: 'PDI 与收款由不同岗位完成；交车时服务端再次校验 PDI 和应收，不能靠前端点亮按钮。',
  })

  await sales.page.goto(orderUrl)
  await expect(sales.page.getByRole('button', { name: '进入交车确认' })).toBeEnabled()
  await sales.page.getByRole('button', { name: '进入交车确认' }).click()
  const deliveryCheck = await shot(sales.page, dir, '11-delivery-check', '交车前检查：订单已结清、车辆已锁车、PDI 已合格、应收已收款')
  await sales.page.getByRole('button', { name: '确认交车' }).click()
  await expect(sales.page.getByText('车辆已交付')).toBeVisible()
  const deliveryDone = await shot(sales.page, dir, '12-delivery-done', '交车完成：订单/车辆已交车、应收已收款、生成客户车辆档案 ID 与双口径毛利')
  steps.push({
    title: '销售确认交车',
    body: '销售进入交车确认页，核对订单、车辆、PDI、应收后点击“确认交车”。',
    shots: [deliveryCheck, deliveryDone],
    callout: '交车时车辆从 SALES_LOCKED 转为 DELIVERED，并按 VIN 创建集团共享客户车辆档案。',
  })

  await tenantB.page.goto(`${BASE_URL}/vehicles`)
  await expect(tenantB.page.getByText('VIN-LYNKCO-08-001')).toBeVisible()
  await expect(tenantB.page.getByText('VIN-LYNKCO-03-001')).toHaveCount(0)
  const tenantBIsolation = await shot(tenantB.page, dir, '13-tenant-b-isolation', '租户 B（1002 北方汽车集团）登录：侧栏与主题色切换，整车库存只显示 B1 门店车辆')
  steps.push({
    title: '租户 B 数据隔离',
    body: '切到租户 B 销售窗口，打开“整车库存”。',
    shots: [tenantBIsolation],
    callout: '租户身份来自服务端会话，不信任前端传入的 tenant_id；租户 B 看不到租户 A 的任何车辆。',
  })

  await writeStory({
    dir,
    title: '故事 1：核心成交链路',
    summary: '从采购入库、锁车建单、线下转账出纳复核、PDI 合格到交车转档，完整走通一台现车的成交闭环，并在结尾对比租户 B 的数据隔离。',
    audience: '首次接触系统的业务与售前听众',
    duration: '约 7 分钟',
    accounts: [
      'parts-a1（租户 1001 / A1）：采购入库',
      'sales-a1（租户 1001 / A1）：建单、提交转账、交车',
      'cashier-a1（租户 1001 / A1）：出纳复核',
      'sa-a1（租户 1001 / A1）：PDI 合格',
      'sales-b1（租户 1002 / B1）：租户隔离对比',
    ],
    steps,
  })
  for (const account of [keeper, sales, cashier, advisor, tenantB]) {
    await account.context.close()
  }
})

test('故事 2：风控与例外', async ({ browser }) => {
  const dir = 'risk'
  const steps: DemoStep[] = []
  const period = currentPeriod()
  const admin = await openAccount(browser, 1001, 'admin-a')
  const gm = await openAccount(browser, 1001, 'gm-a1')
  const gfinance = await openAccount(browser, 1001, 'gfinance-a')

  // 1) 基础卡控：种子订单 7101，PDI 未合格 + 应收未结清
  await admin.page.goto(`${BASE_URL}/delivery/7101`)
  await admin.page.getByRole('button', { name: '确认交车' }).click()
  await expect(admin.page.getByText('PDI must pass before delivery')).toBeVisible()
  const pdiGuard = await shot(admin.page, dir, '01-pdi-guard', '基础卡控一：PDI 未合格直接交车，服务端返回 409 PDI must pass before delivery')
  await admin.page.goto(`${BASE_URL}/sales-orders/7101`)
  await admin.page.getByRole('button', { name: '标记 PDI 合格' }).click()
  await expect(admin.page.getByText('PDI 已标记为合格')).toBeVisible()
  await admin.page.goto(`${BASE_URL}/delivery/7101`)
  await admin.page.getByRole('button', { name: '确认交车' }).click()
  await expect(admin.page.getByText('Receivable is not fully paid')).toBeVisible()
  const receivableGuard = await shot(admin.page, dir, '02-receivable-guard', '基础卡控二：PDI 已合格但应收未结清，服务端返回 409 Receivable is not fully paid')
  steps.push({
    title: '基础卡控：PDI 与应收',
    body: '用种子订单 SO-DEMO-SIGNED-001（7101）直接打开交车确认页：先触发 PDI 未合格拦截；再由管理员标记 PDI 合格后重试，触发应收未结清拦截。',
    shots: [pdiGuard, receivableGuard],
    callout: '前端按钮只是引导，最终由服务端交付守卫校验；未复核不放车、PDI 未合格不交车。',
  })

  // 2) A2 质押车特批
  await switchStore(admin.page, '1102')
  await admin.page.goto(`${BASE_URL}/sales-orders`)
  await admin.page.getByRole('button', { name: '新建订单', exact: true }).click()
  await admin.page.locator('.el-form-item').filter({ hasText: '现车' }).locator('.el-select').click()
  await admin.page.getByRole('option', { name: 'VIN-BMW-325-002' }).click()
  await fillFormItem(admin.page, '成交价', '340000')
  await admin.page.getByRole('button', { name: '建单并锁车' }).click()
  await expect(admin.page).toHaveURL(/\/sales-orders\/\d+/)
  const orderUrl = admin.page.url()
  const orderId = orderUrl.split('/').pop() as string
  const a2Order = await shot(admin.page, dir, '03-a2-order', 'A2 城东店为质押车 VIN-BMW-325-002 建单：客户吴女士、成交价 340,000.00 元、合格证质押')
  await admin.page.getByRole('button', { name: '标记 PDI 合格' }).click()
  await expect(admin.page.getByText('PDI 已标记为合格')).toBeVisible()
  await admin.page.getByRole('button', { name: '提交线下转账收款单' }).click()
  await expect(admin.page.getByText(/已提交，等待出纳复核/)).toBeVisible()
  await admin.page.goto(`${BASE_URL}/finance/cashier`)
  await admin.page.getByRole('button', { name: '确认到账' }).first().click()
  await expect(admin.page.getByText('已确认到账')).toBeVisible()
  await admin.page.goto(`${BASE_URL}/delivery/${orderId}`)
  await admin.page.getByRole('button', { name: '确认交车' }).click()
  await expect(admin.page.getByText('SPECIAL_DELIVERY approval is required before delivery')).toBeVisible()
  const specialGuard = await shot(admin.page, dir, '04-special-delivery-guard', '质押车直接交车被拦截：409 SPECIAL_DELIVERY approval is required before delivery')
  steps.push({
    title: 'A2 质押车直接交车被拦截',
    body: '管理员切到 A2 城东店，为 VIN-BMW-325-002 建单、标记 PDI 合格、提交转账并确认到账；直接打开交车确认页点击“确认交车”，被服务端 409 拦截。',
    shots: [a2Order, specialGuard],
    callout: '合格证处于 PLEDGED / NOT_ARRIVED 或按揭尾款未结清时必须走 SPECIAL_DELIVERY 特批；A2 没有专用销售/出纳/服务顾问账号，本故事由 admin-a 完成这些操作。',
  })

  await admin.page.goto(orderUrl)
  await admin.page.getByRole('button', { name: '申请交车特批' }).click()
  await expect(admin.page.getByText('特批申请已提交，等待店长与财务审批')).toBeVisible()
  const specialRequested = await shot(admin.page, dir, '05-special-requested', '管理员在订单详情点击“申请交车特批”，生成店长 + 财务两步审批任务')

  await switchStore(gm.page, '1102')
  await gm.page.goto(orderUrl)
  await gm.page.getByRole('button', { name: '通过当前步骤' }).click()
  await expect(gm.page.getByText('特批已通过当前步骤')).toBeVisible()
  const gmApproved = await shot(gm.page, dir, '06-gm-approved', '门店总经理 gm-a1 切到 A2 后通过第一级审批')

  await switchStore(gfinance.page, '1102')
  await gfinance.page.goto(orderUrl)
  await gfinance.page.getByRole('button', { name: '通过当前步骤' }).click()
  await expect(gfinance.page.getByText('特批已通过当前步骤')).toBeVisible()
  const financeApproved = await shot(gfinance.page, dir, '07-finance-approved', '集团财务主管 gfinance-a 切到 A2 后通过第二级审批，订单变为放车审批通过')
  steps.push({
    title: '店长 + 财务两级特批',
    body: '管理员发起特批后，gm-a1 切到 A2 在订单详情点击“通过当前步骤”；随后 gfinance-a 切到 A2 点击“通过当前步骤”。',
    shots: [specialRequested, gmApproved, financeApproved],
    callout: '审批按规则角色与门店范围约束：普通销售或集团管理员代批会被 403 拒绝；两级通过后订单变为 DELIVERY_APPROVED。',
  })

  // 3) 账期守卫：关闭 A2 当前月 → 交车 409 → 申请反关账 → 审批 → 重试
  await gfinance.page.goto(`${BASE_URL}/finance/periods`)
  const a2PeriodRow = gfinance.page.locator('.el-table__row').filter({ hasText: '1102' }).filter({ hasText: period })
  await a2PeriodRow.getByRole('button', { name: '关账' }).click()
  await expect(gfinance.page.getByText(`${period} 已关账`)).toBeVisible()
  const periodClosed = await shot(gfinance.page, dir, '08-period-closed', `财务主管在 A2 关闭 ${period} 账期`)

  await admin.page.goto(`${BASE_URL}/delivery/${orderId}`)
  await admin.page.getByRole('button', { name: '确认交车' }).click()
  await expect(admin.page.getByText(`Accounting period is closed: ${period}`)).toBeVisible()
  const periodGuard = await shot(admin.page, dir, '09-period-guard', `关闭账期后管理员重试交车：服务端返回 409 Accounting period is closed: ${period}`)

  gfinance.page.once('dialog', (dialog) => dialog.accept('演示反关账'))
  await gfinance.page.goto(`${BASE_URL}/finance/periods`)
  await a2PeriodRow.getByRole('button', { name: '申请反关账' }).click()
  await expect(gfinance.page.getByText('反关账审批已提交')).toBeVisible()
  const reopenRequested = await shot(gfinance.page, dir, '10-reopen-requested', '财务主管发起反关账申请（PERIOD_REOPEN 审批，规则为 GROUP_FINANCE 单步）')
  await gfinance.page.goto(`${BASE_URL}/approvals`)
  const reopenRow = gfinance.page.locator('.el-table__row').filter({ hasText: 'PERIOD_REOPEN' }).first()
  await reopenRow.getByRole('button', { name: '通过' }).click()
  await expect(gfinance.page.locator('.el-message').filter({ hasText: '已通过' })).toBeVisible()
  await gfinance.page.goto(`${BASE_URL}/finance/periods`)
  await expect(a2PeriodRow.getByText('已反关账')).toBeVisible()
  const periodReopened = await shot(gfinance.page, dir, '11-period-reopened', `审批通过后 A2 的 ${period} 变为“已反关账”，写操作恢复`)
  steps.push({
    title: '账期守卫与反关账审批',
    body: `gfinance-a 在 A2 关闭 ${period} 账期；admin-a 重试交车被 409 拦截；gfinance-a 申请反关账并在审批中心通过 PERIOD_REOPEN，账期变为 REOPENED。`,
    shots: [periodClosed, periodGuard, reopenRequested, periodReopened],
    callout: '当前 PERIOD_REOPEN 规则是 GROUP_FINANCE 单步，允许申请人自审，现场说明这是演示种子规则；关闭账期前需确保没有待出纳复核单。',
  })

  await admin.page.goto(`${BASE_URL}/delivery/${orderId}`)
  await admin.page.getByRole('button', { name: '确认交车' }).click()
  await expect(admin.page.getByText('车辆已交付')).toBeVisible()
  const deliveredPledged = await shot(admin.page, dir, '12-delivered-pledged', '账期恢复后交车成功：合格证仍为 PLEDGED，未移交')
  await admin.page.getByRole('button', { name: '登记合格证已赎回' }).click()
  await expect(admin.page.getByText('合格证已登记为已赎回')).toBeVisible()
  await admin.page.getByRole('button', { name: '登记合格证已移交车主' }).click()
  await expect(admin.page.getByText('合格证已移交给车主')).toBeVisible()
  const certHandedOver = await shot(admin.page, dir, '13-cert-handover', '管理员在交车结果页依次登记合格证已赎回、已移交车主，合格证变为 HANDED_OVER')
  steps.push({
    title: '交车与合格证登记',
    body: '账期恢复后 admin-a 重试交车成功；在交车结果页点击“登记合格证已赎回”，再点击“登记合格证已移交车主”。',
    shots: [deliveredPledged, certHandedOver],
    callout: '特批放车时合格证仍保持 PLEDGED、certificate_handed_over=false；赎回与移交全程写入审计日志。',
  })

  // 4) 财务分析：双口径毛利、合并抵消、特批敞口；单车毛利接口
  const margin = await gfinance.page.evaluate(async (deliveryPeriod) => {
    const token = localStorage.getItem('demo-token') ?? ''
    const response = await fetch(`/api/finance/vehicle-margin/5001?revenueCents=16000000&deliveryPeriod=${deliveryPeriod}`, {
      headers: { Authorization: `Bearer ${token}` },
    })
    return response.json()
  }, period)
  const marginData = margin.data
  await gfinance.page.goto(`${BASE_URL}/analytics/finance`)
  await expect(gfinance.page.getByText('月度收入与毛利趋势（SNAPSHOT）')).toBeVisible()
  const financeProfit = await shot(gfinance.page, dir, '14-finance-profit', '财务分析·盈利与毛利：默认交车账期快照毛利（SNAPSHOT）')
  await gfinance.page.locator('.el-form-item').filter({ hasText: '毛利口径' }).locator('.el-select').click()
  await gfinance.page.getByRole('option', { name: '动态累计毛利' }).click()
  await expect(gfinance.page.getByText('月度收入与毛利趋势（DYNAMIC）')).toBeVisible()
  await gfinance.page.locator('.el-switch').click()
  await expect(gfinance.page.getByText('已抵消内部往来')).toBeVisible()
  const financeDynamic = await shot(gfinance.page, dir, '15-finance-dynamic', '切换为动态累计毛利并打开集团合并抵消')
  await gfinance.page.getByText('风控敞口', { exact: true }).click()
  await expect(gfinance.page.getByText('SPECIAL_DELIVERY 特批放车敞口')).toBeVisible()
  const financeRisk = await shot(gfinance.page, dir, '16-finance-risk', '财务分析·风控敞口：应收账龄与 SPECIAL_DELIVERY 特批放车敞口')
  steps.push({
    title: '双口径毛利与风控敞口',
    body: `gfinance-a 打开财务分析，切换 SNAPSHOT / DYNAMIC 与集团合并抵消，再查看风控敞口。单车毛利当前没有页面入口，用接口 GET /api/finance/vehicle-margin/5001?revenueCents=16000000&deliveryPeriod=${period} 展示（接口入参仍为分，页面输入为元）。`,
    shots: [financeProfit, financeDynamic, financeRisk],
    callout: `种子车 5001（VIN-LYNKCO-03-001）按 revenueCents=16000000、deliveryPeriod=${period} 实测：快照毛利 ¥${(Number(marginData.snapshotGrossMarginCents) / 100).toFixed(2)}，动态毛利 ¥${(Number(marginData.dynamicGrossMarginCents) / 100).toFixed(2)}。若返利晚于交车账期入账，快照保持 ¥20,000.00、动态变为 ¥25,000.00，差额即返利贡献额。`,
  })

  await writeStory({
    dir,
    title: '故事 2：风控与例外',
    summary: '从 PDI 与应收的基础卡控，到 A2 质押车的店长 + 财务两级特批、账期关闭拦截与反关账审批，再到合格证赎回/移交和双口径毛利。',
    audience: '店长、财务与风控关注者',
    duration: '约 8 分钟',
    accounts: [
      'admin-a（租户 1001，切 A2）：建单、PDI、转账、确认到账、申请特批、交车、赎证/移交',
      'gm-a1（租户 1001，切 A2）：交车特批第一级审批',
      'gfinance-a（租户 1001，切 A2）：交车特批第二级审批、关账/反关账、财务分析',
    ],
    steps,
  })
  for (const account of [admin, gm, gfinance]) {
    await account.context.close()
  }
})

test('故事 3：售后与配件 FIFO', async ({ browser }) => {
  const dir = 'aftersales'
  const steps: DemoStep[] = []
  const vin = `VIN-AFT-DEMO-${Date.now().toString().slice(-6)}`
  const sa = await openAccount(browser, 1001, 'sa-a1')
  const tech = await openAccount(browser, 1001, 'tech-a1')
  const parts = await openAccount(browser, 1001, 'parts-a1')
  const qc = await openAccount(browser, 1001, 'qc-a1')
  const cashier = await openAccount(browser, 1001, 'cashier-a1')

  await sa.page.goto(`${BASE_URL}/aftersales/work-orders`)
  await sa.page.getByRole('button', { name: '新建接车/开单', exact: true }).click()
  await sa.page.getByPlaceholder('例如 VIN-AFT-DEMO-001').fill(vin)
  const receptionForm = await shot(sa.page, dir, '01-reception-form', `服务顾问 sa-a1 新建接车：VIN ${vin}，基础保养工时 + 原厂机油滤清器 1 个`)
  await sa.page.getByRole('button', { name: '接车并开单' }).click()
  await expect(sa.page.getByRole('heading', { name: '售后工单详情' })).toBeVisible()
  const orderUrl = sa.page.url()
  const woNo = (await sa.page.locator('.page-head p').innerText()).split(' · ')[0]
  await sa.page.getByRole('button', { name: '提交报价' }).click()
  await expect(sa.page.getByText('已估价')).toBeVisible()
  await sa.page.getByRole('button', { name: '派工（需先签章）' }).click()
  await expect(sa.page.getByText('Please complete the after-sales authorization e-sign first')).toBeVisible()
  const esignGuard = await shot(sa.page, dir, '02-esign-guard', '未签委托书直接派工被拦截：Please complete the after-sales authorization e-sign first')
  await sa.page.getByRole('button', { name: '发起主委托书' }).click()
  await expect(sa.page.getByText('委托书已发起（演示电子签章）')).toBeVisible()
  await sa.page.getByRole('button', { name: '模拟签署主委托书' }).click()
  await expect(sa.page.getByText('主委托书：已签署')).toBeVisible()
  const esignSigned = await shot(sa.page, dir, '03-esign-signed', '发起并模拟签署主委托书后，委托书状态变为已签署')
  await sa.page.getByRole('button', { name: '派工（需先签章）' }).click()
  await expect(sa.page.getByText('已派工').first()).toBeVisible()
  steps.push({
    title: '接车、报价与电子签章守卫',
    body: `服务顾问 sa-a1 接车并开单（工单 ${woNo}），提交报价；未签主委托书直接派工被 409 拦截；发起并模拟签署主委托书后派工成功。`,
    shots: [receptionForm, esignGuard, esignSigned],
    callout: '未签署委托书前禁止派工与领料；服务端硬校验，不依赖前端按钮。',
  })

  await tech.page.goto(orderUrl)
  await tech.page.getByRole('button', { name: '技师开工' }).click()
  await expect(tech.page.getByText('维修中').first()).toBeVisible()
  await parts.page.goto(orderUrl)
  await parts.page.getByRole('button', { name: '发料' }).first().click()
  await expect(parts.page.getByText('已按 FIFO 发料 1')).toBeVisible()
  const fifoIssued = await shot(parts.page, dir, '04-fifo-issued', '库管 parts-a1 按 FIFO 发料 1 个机油滤清器：配件明细显示 FIFO 成本，库存流水记录批次')
  await tech.page.goto(orderUrl)
  await tech.page.getByRole('button', { name: '完工' }).first().click()
  await expect(tech.page.getByText('工时已完工')).toBeVisible()
  steps.push({
    title: '技师开工与库管 FIFO 发料',
    body: '技师 tech-a1 点击“技师开工”；库管 parts-a1 在工单详情点击“发料”，系统按先进先出扣减批次；技师点击“完工”。',
    shots: [fifoIssued],
    callout: '配件成本按 FIFO 批次计价，出库流水不可变；发料与退料都会回冲原批次。',
  })

  await qc.page.goto(orderUrl)
  await qc.page.getByRole('button', { name: '质检通过' }).click()
  await expect(qc.page.getByText('质检通过').first()).toBeVisible()
  const qcPassed = await shot(qc.page, dir, '05-qc-passed', '质检员 qc-a1 点击“质检通过”，工单状态变为质检通过')
  await sa.page.goto(orderUrl)
  await sa.page.getByRole('button', { name: '拆单结算' }).click()
  await expect(sa.page.getByText('已拆单结算')).toBeVisible()
  await expect(sa.page.getByText('未收款').first()).toBeVisible()
  const settled = await shot(sa.page, dir, '06-settled', '服务顾问拆单结算：按付费方生成应收，客户自费应收显示未收款')
  await sa.page.getByRole('button', { name: '提交客户自费线下转账' }).click()
  await expect(sa.page.getByText(/已提交，请出纳复核/)).toBeVisible()
  await cashier.page.goto(`${BASE_URL}/finance/cashier`)
  await cashier.page.getByRole('button', { name: '确认到账' }).first().click()
  await expect(cashier.page.getByText('已确认到账')).toBeVisible()
  await sa.page.goto(orderUrl)
  await sa.page.getByRole('button', { name: '放行离厂' }).click()
  await expect(sa.page.getByText('工单已放行离厂')).toBeVisible()
  await expect(sa.page.getByText('已关账').first()).toBeVisible()
  const released = await shot(sa.page, dir, '07-released', '出纳确认到账后服务顾问放行离厂，工单状态变为已关账')
  steps.push({
    title: '质检、结算、出纳复核与放行',
    body: '质检员通过质检；服务顾问拆单结算并提交客户自费线下转账；出纳确认到账后，服务顾问点击“放行离厂”。',
    shots: [qcPassed, settled, released],
    callout: '结算前必须质检通过、增项确认、折让审批通过；放行前客户自费应收必须结清。',
  })

  await writeStory({
    dir,
    title: '故事 3：售后与配件 FIFO',
    summary: '一条最短的售后闭环：接车开单、电子签章守卫、派工、FIFO 发料、质检、拆单结算、出纳复核与放行离厂。',
    audience: '售后经理、库管与服务顾问',
    duration: '约 4 分钟',
    accounts: [
      'sa-a1（租户 1001 / A1）：接车、报价、签章、派工、结算、放行',
      'tech-a1（租户 1001 / A1）：开工、完工',
      'parts-a1（租户 1001 / A1）：FIFO 发料',
      'qc-a1（租户 1001 / A1）：质检通过',
      'cashier-a1（租户 1001 / A1）：确认到账',
    ],
    steps,
  })
  for (const account of [sa, tech, parts, qc, cashier]) {
    await account.context.close()
  }
})

test('故事 4：CRM 获客与留存', async ({ browser }) => {
  const dir = 'crm'
  const steps: DemoStep[] = []
  const unique = Date.now().toString().slice(-6)
  const mobile = `13888${unique}`
  const customerName = `演示线索 ${unique}`
  const sales = await openAccount(browser, 1001, 'sales-a1')
  const sa = await openAccount(browser, 1001, 'sa-a1')
  const manager = await openAccount(browser, 1001, 'salesmgr-a1')

  await sales.page.goto(`${BASE_URL}/crm/leads`)
  await sales.page.getByRole('button', { name: '新建线索', exact: true }).click()
  await sales.page.locator('.el-drawer .el-form-item').filter({ hasText: '姓名' }).locator('input').fill(customerName)
  await sales.page.locator('.el-drawer .el-form-item').filter({ hasText: '手机号' }).locator('input').fill(mobile)
  const leadForm = await shot(sales.page, dir, '01-lead-form', `销售顾问新建线索：${customerName} / ${mobile}，渠道默认懂车帝`)
  await sales.page.getByRole('button', { name: '创建线索' }).click()
  await expect(sales.page.getByText(/线索 LEAD-.*已创建/)).toBeVisible()
  const leadList = await shot(sales.page, dir, '02-lead-list', '线索创建成功并出现在列表中，手机号默认脱敏展示')
  await sales.page.locator('.el-table__row').filter({ hasText: customerName }).first().getByRole('button', { name: '详情' }).click()
  await expect(sales.page.getByText('线索详情')).toBeVisible()
  await expect(sales.page.getByText(mobile)).toHaveCount(0)
  await sales.page.getByRole('button', { name: '查看明文' }).click()
  await expect(sales.page.getByText(mobile)).toBeVisible()
  await sales.page.locator('.el-drawer textarea').fill('演示首次电话沟通，客户关注领克 03 现车')
  await sales.page.getByRole('button', { name: '保存跟进' }).click()
  await expect(sales.page.getByText('跟进记录已保存')).toBeVisible()
  await sales.page.getByRole('button', { name: '标记已试驾' }).click()
  await expect(sales.page.getByText('线索状态已更新')).toBeVisible()
  const leadDetail = await shot(sales.page, dir, '03-lead-detail', '线索详情：查看明文写入敏感读审计，登记跟进并推进到已试驾')
  steps.push({
    title: '线索建档、脱敏与跟进',
    body: 'sales-a1 在 CRM 线索新建线索；详情中手机号默认脱敏，点击“查看明文”后显示完整号码并写敏感读审计；登记跟进并标记已试驾。',
    shots: [leadForm, leadList, leadDetail],
    callout: '同手机号在其他门店存在活跃线索或已成交客户时，会显示撞单提示但不阻断建档。',
  })

  await sa.page.goto(`${BASE_URL}/crm/care-tasks`)
  await sa.page.getByPlaceholder('车牌/VIN/客户').fill('CT-8601')
  await sa.page.getByRole('button', { name: '查询', exact: true }).dispatchEvent('click')
  const careTaskRow = sa.page.locator('.el-table__row').filter({ hasText: 'CT-8601' }).first()
  await careTaskRow.getByRole('button', { name: '登记结果' }).dispatchEvent('click')
  const dialog = sa.page.locator('.el-dialog:visible').last()
  await dialog.locator('.el-form-item').filter({ hasText: '预约时间' }).locator('input').fill(futureAppointmentTime())
  await sa.page.keyboard.press('Enter')
  await dialog.locator('.el-form-item').filter({ hasText: '备注' }).locator('textarea').fill('演示预约')
  await dialog.getByRole('button', { name: '保存' }).click()
  await expect(sa.page.getByText('已登记并创建预约')).toBeVisible()
  const careResult = await shot(sa.page, dir, '04-care-appointed', '服务顾问在 CRM 关怀任务对 CT-8601 登记“已预约”，系统自动生成维保预约')
  await sa.page.goto(`${BASE_URL}/crm/appointments`)
  const apptRow = sa.page.locator('.el-table__row').filter({ hasText: 'VIN-DEMO-AFT-001' }).first()
  await expect(apptRow).toBeVisible()
  const appointmentList = await shot(sa.page, dir, '05-appointments', 'CRM 预约列表：显示刚生成的预约，可改约、取消、标记到店或从预约接车')
  await apptRow.getByRole('button', { name: '从预约接车' }).click()
  await expect(sa.page.getByRole('heading', { name: '售后工单', exact: true })).toBeVisible()
  await expect(sa.page.locator('.el-form-item').filter({ hasText: '预约接车' }).locator('.el-select')).toContainText('APPT-')
  const receptionFromAppointment = await shot(sa.page, dir, '06-reception-from-appointment', '从预约接车：跳转到售后工单页，预约接车字段自动带入预约')
  steps.push({
    title: '关怀任务转预约与接车',
    body: 'sa-a1 在 CRM 关怀任务对 CT-8601 点击“登记结果”，选择“已预约”并填写预约时间；系统生成预约。进入 CRM 预约，点击“从预约接车”，跳转售后工单并自动带入预约。',
    shots: [careResult, appointmentList, receptionFromAppointment],
    callout: '关怀任务归属单一门店与单一负责人；预约到店后可在售后接车环检单中回填预约引用。',
  })

  await sa.page.goto(`${BASE_URL}/crm/care-tasks`)
  await sa.page.getByPlaceholder('车牌/VIN/客户').fill('CT-8601')
  await sa.page.getByRole('button', { name: '查询', exact: true }).dispatchEvent('click')
  await careTaskRow.getByRole('button', { name: '触达' }).dispatchEvent('click')
  const touchDialog = sa.page.locator('.el-dialog:visible').last()
  await touchDialog.getByRole('button', { name: '发送' }).click()
  await expect(sa.page.getByText('触达已发送')).toBeVisible()
  await careTaskRow.getByRole('button', { name: '触达' }).dispatchEvent('click')
  await sa.page.locator('.el-dialog:visible').last().getByRole('button', { name: '发送' }).click()
  await expect(sa.page.getByText('触达被拦截：BLOCKED_FREQ')).toBeVisible()
  const touchLogs = await shot(sa.page, dir, '07-touch-logs', '触达记录：首次短信发送成功（SENT），7 天内再次触达被频控拦截（BLOCKED_FREQ）')
  steps.push({
    title: '关怀触达与频控',
    body: '在 CRM 关怀任务对 CT-8601 点击“触达”并发送：首次短信发送成功；立即再次触达被频控拦截。',
    shots: [touchLogs],
    callout: '免打扰（BLOCKED_DND）在服务端先于频控判断，但当前没有页面开关，需要把客户 do_not_disturb 置为 TRUE（接口/数据层）。',
  })

  await manager.page.goto(`${BASE_URL}/crm/roi`)
  await expect(manager.page.getByRole('heading', { name: 'CRM 渠道 ROI', exact: true })).toBeVisible()
  const roi = await shot(manager.page, dir, '08-roi', '展厅经理 salesmgr-a1 查看 CRM 渠道 ROI：按渠道/活动统计线索、试驾、成交、CPL 与 CAC')
  steps.push({
    title: '渠道 ROI',
    body: 'salesmgr-a1 打开 CRM 渠道 ROI，按渠道/活动查看线索数、试驾数、成交数、CPL、CAC，并可按需新增渠道或活动。',
    shots: [roi],
    callout: 'ROI 与经营分析中的“CRM 获客与留存”共用同一套获客归因口径。',
  })

  await writeStory({
    dir,
    title: '故事 4：CRM 获客与留存',
    summary: '从线索建档、脱敏查看、跟进转化，到关怀任务转预约、预约接车、触达频控与渠道 ROI，展示获客与留存的一条闭环。',
    audience: '销售经理、市场与客服负责人',
    duration: '约 4 分钟',
    accounts: [
      'sales-a1（租户 1001 / A1）：线索建档、查看明文、跟进',
      'sa-a1（租户 1001 / A1）：关怀任务、预约、接车、触达',
      'salesmgr-a1（租户 1001 / A1）：渠道 ROI',
    ],
    steps,
  })
  for (const account of [sales, sa, manager]) {
    await account.context.close()
  }
})

test('故事 5：经营与财务分析', async ({ browser }) => {
  const dir = 'analytics'
  const steps: DemoStep[] = []
  const admin = await openAccount(browser, 1001, 'admin-a')
  const gfinance = await openAccount(browser, 1001, 'gfinance-a')
  const sales = await openAccount(browser, 1001, 'sales-a1')

  await admin.page.goto(`${BASE_URL}/analytics/operating`)
  await expect(admin.page.getByRole('heading', { name: '经营分析', exact: true })).toBeVisible()
  await setPeriod(admin.page, DEMO_SEED_PERIOD)
  const operatingOrders = await shot(admin.page, dir, '01-operating-orders', '经营分析·订单分析：默认交车确认口径，显示订单漏斗、趋势与指标卡')
  await admin.page.locator('.el-form-item').filter({ hasText: '统计口径' }).locator('.el-select').click()
  await admin.page.getByRole('option', { name: '下单口径' }).click()
  await expect(admin.page.getByText('月度趋势（下单口径）')).toBeVisible()
  const operatingOrderCaliber = await shot(admin.page, dir, '02-operating-order-caliber', '切换为下单口径：用于观察前端转化与在手订单池，不可与交车确认口径混算')
  await admin.page.getByRole('button', { name: '查看下钻明细' }).click()
  await expect(admin.page.locator('.el-drawer')).toBeVisible()
  const operatingDrill = await shot(admin.page, dir, '03-operating-drill', '订单明细下钻抽屉：从汇总指标下钻到订单级明细')
  await admin.page.keyboard.press('Escape')
  await admin.page.getByText('库存分析', { exact: true }).click()
  await expect(admin.page.getByText('库龄分桶与预警（60 / 90 天）')).toBeVisible()
  const operatingInventory = await shot(admin.page, dir, '04-operating-inventory', '经营分析·库存分析：库龄分桶、合格证状态分布与超库龄下钻')
  await admin.page.getByText('售后维保', { exact: true }).click()
  await expect(admin.page.getByText('180 天呆滞件（1 个）')).toBeVisible()
  const operatingAftersales = await shot(admin.page, dir, '05-operating-aftersales', '经营分析·售后维保：产值趋势、180 天呆滞件、低安全库存预警与售后直接毛利')
  await admin.page.getByRole('button', { name: '工单下钻' }).click()
  await expect(admin.page.locator('.el-drawer')).toContainText('WO-DEMO-REWORK-001')
  await admin.page.keyboard.press('Escape')
  await admin.page.getByText('CRM 获客与留存', { exact: true }).click()
  await expect(admin.page.getByText('获客线索漏斗')).toBeVisible()
  const operatingCrm = await shot(admin.page, dir, '06-operating-crm', '经营分析·CRM 获客与留存：线索漏斗、二级渠道带毛利 ROI、关怀履约与车籍留存三分法')
  steps.push({
    title: '经营分析：订单、库存、售后与 CRM',
    body: 'admin-a 打开经营分析：订单分析切换交车确认口径/下单口径并查看下钻；库存分析看库龄与合格证；售后维保看产值、呆滞件与低库存预警；CRM 获客与留存看漏斗、ROI 与留存。',
    shots: [operatingOrders, operatingOrderCaliber, operatingDrill, operatingInventory, operatingAftersales, operatingCrm],
    callout: '经营分析默认使用交车确认口径；下单口径只用于观察前端转化与在手订单池，两者不可混算。',
  })

  await gfinance.page.goto(`${BASE_URL}/analytics/finance`)
  await setPeriod(gfinance.page, DEMO_SEED_PERIOD)
  await expect(gfinance.page.getByText('月度收入与毛利趋势（SNAPSHOT）')).toBeVisible()
  const financeProfit = await shot(gfinance.page, dir, '07-finance-profit', '财务分析·盈利与毛利：默认交车账期快照毛利（SNAPSHOT）')
  await gfinance.page.locator('.el-form-item').filter({ hasText: '毛利口径' }).locator('.el-select').click()
  await gfinance.page.getByRole('option', { name: '动态累计毛利' }).click()
  await expect(gfinance.page.getByText('月度收入与毛利趋势（DYNAMIC）')).toBeVisible()
  await gfinance.page.locator('.el-switch').click()
  await expect(gfinance.page.getByText('已抵消内部往来')).toBeVisible()
  const financeDynamic = await shot(gfinance.page, dir, '08-finance-dynamic', '切换为动态累计毛利并打开集团合并抵消')
  await gfinance.page.getByText('现金流', { exact: true }).click()
  await expect(gfinance.page.getByText('支付渠道分布')).toBeVisible()
  const financeCashflow = await shot(gfinance.page, dir, '09-finance-cashflow', '财务分析·现金流：实收、实付、净现金流、支付渠道分布与待出纳复核在途')
  await gfinance.page.getByText('风控敞口', { exact: true }).click()
  await expect(gfinance.page.getByText('SPECIAL_DELIVERY 特批放车敞口')).toBeVisible()
  const financeRisk = await shot(gfinance.page, dir, '10-finance-risk', '财务分析·风控敞口：应收账龄分布与 SPECIAL_DELIVERY 特批放车敞口')
  await gfinance.page.getByText('关账合规', { exact: true }).click()
  await expect(gfinance.page.getByText('门店关账矩阵')).toBeVisible()
  const financeCompliance = await shot(gfinance.page, dir, '11-finance-compliance', '财务分析·关账合规：门店关账矩阵、交车开票率、对账差异与应付汇总')
  steps.push({
    title: '财务分析：双口径、现金流、风控与关账',
    body: 'gfinance-a 打开财务分析：盈利与毛利切换 SNAPSHOT/DYNAMIC 并打开集团合并；依次查看现金流、风控敞口、关账合规。',
    shots: [financeProfit, financeDynamic, financeCashflow, financeRisk, financeCompliance],
    callout: '交车账期快照毛利只扣除交车账期及之前已入账成本；动态累计毛利包含跨期返利与晚到成本，两者差额即返利贡献额。',
  })

  await sales.page.goto(`${BASE_URL}/analytics/operating`)
  await expect(sales.page.getByText('交车确认口径 / 下单口径切换')).toBeVisible()
  const salesOperating = await shot(sales.page, dir, '12-sales-operating', '销售顾问 sales-a1 的经营分析：仅个人视图，没有库存分析、售后维保、导出 CSV 等入口')
  await sales.page.goto(`${BASE_URL}/analytics/finance`)
  await expect(sales.page.getByText('当前角色不可查看财务分析')).toBeVisible()
  const salesFinanceDenied = await shot(sales.page, dir, '13-sales-finance-denied', '销售顾问访问财务分析：页面提示当前角色不可查看，接口返回 403')
  steps.push({
    title: '权限裁剪对比',
    body: 'sales-a1 登录后打开经营分析，只看到个人视图；直接访问财务分析被拒绝。',
    shots: [salesOperating, salesFinanceDenied],
    callout: '同一套分析接口按角色与数据范围裁剪：销售顾问只能看本人经营视图，财务分析仅对授权角色开放。',
  })

  await writeStory({
    dir,
    title: '故事 5：经营与财务分析',
    summary: '经营分析 5 个 Tab 与财务分析 4 个 Tab 的关键视图、下钻与口径切换，并对比销售顾问的个人视图与权限裁剪。',
    audience: '老板、财务与运营管理层',
    duration: '约 4 分钟',
    accounts: [
      'admin-a（租户 1001）：经营分析全部 Tab 与下钻',
      'gfinance-a（租户 1001）：财务分析全部 Tab',
      'sales-a1（租户 1001）：个人视图与权限裁剪对比',
    ],
    steps,
  })
  for (const account of [admin, gfinance, sales]) {
    await account.context.close()
  }
})
