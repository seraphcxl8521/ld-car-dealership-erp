import { chromium, expect } from '@playwright/test'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { performance } from 'node:perf_hooks'

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url))
const WORK_DIR = path.join(SCRIPT_DIR, '.work')
const FRAMES_DIR = path.join(WORK_DIR, 'frames')
const MANIFEST_PATH = path.join(WORK_DIR, 'manifest.json')

const BASE_URL = process.env.DEMO_BASE_URL || 'http://127.0.0.1:5173'
const PASSWORD = process.env.DEMO_PASSWORD
if (!PASSWORD) {
  console.error('Missing DEMO_PASSWORD environment variable')
  process.exit(1)
}

const VIEWPORT = { width: 1920, height: 1080 }
const MIN_SECONDS = 3.0
const MAX_SECONDS = 5.0

const config = JSON.parse(fs.readFileSync(path.join(SCRIPT_DIR, 'story1.json'), 'utf8'))
const stepIds = config.steps.map((step) => step.id)
const frames = new Map()
const manifest = { storyId: config.id, viewport: VIEWPORT, clips: [] }

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

// ---------- cursor + click ripple overlay ----------
function installOverlay() {
  const STORE_KEY = '__demo_cursor_pos__'
  const mount = () => {
    if (!document.body) {
      requestAnimationFrame(mount)
      return
    }
    if (document.getElementById('__demo_cursor_root__')) return
    const root = document.createElement('div')
    root.id = '__demo_cursor_root__'
    root.style.cssText = 'position:fixed;inset:0;pointer-events:none;z-index:2147483647;overflow:hidden;'

    const style = document.createElement('style')
    style.textContent = `
      @keyframes __demo_ripple__ {
        0% { transform: translate(-50%, -50%) scale(.28); opacity: .8; }
        100% { transform: translate(-50%, -50%) scale(1.55); opacity: 0; }
      }
      #__demo_cursor__ {
        position: fixed; left: 0; top: 0; width: 30px; height: 30px;
        pointer-events: none; z-index: 2147483647; will-change: transform;
        filter: drop-shadow(0 2px 3px rgba(0, 0, 0, .35));
      }
      .__demo_ripple__ {
        position: fixed; left: 0; top: 0; width: 52px; height: 52px; border-radius: 50%;
        border: 3px solid rgba(31, 111, 235, .9); background: rgba(31, 111, 235, .16);
        pointer-events: none; z-index: 2147483646;
        animation: __demo_ripple__ .55s ease-out forwards;
      }
    `
    root.appendChild(style)

    const cursor = document.createElement('div')
    cursor.id = '__demo_cursor__'
    cursor.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" width="30" height="30" viewBox="0 0 30 30"><path d="M4 2 L4 24.5 L10.6 18.6 L14.8 27.4 L18.6 25.6 L14.5 17 L23 16.6 Z" fill="#ffffff" stroke="#111827" stroke-width="1.8" stroke-linejoin="round"/></svg>'

    let pos = { x: -120, y: -120 }
    try {
      const saved = sessionStorage.getItem(STORE_KEY)
      if (saved) {
        const [sx, sy] = saved.split(',').map(Number)
        if (Number.isFinite(sx) && Number.isFinite(sy)) pos = { x: sx, y: sy }
      }
    } catch {
      // ignore storage errors
    }
    const apply = () => {
      cursor.style.transform = `translate3d(${pos.x - 3}px, ${pos.y - 2}px, 0)`
    }
    apply()

    document.body.appendChild(root)
    root.appendChild(cursor)

    window.addEventListener('mousemove', (event) => {
      pos = { x: event.clientX, y: event.clientY }
      apply()
      try {
        sessionStorage.setItem(STORE_KEY, `${Math.round(pos.x)},${Math.round(pos.y)}`)
      } catch {
        // ignore storage errors
      }
    }, true)

    window.addEventListener('mousedown', (event) => {
      const ripple = document.createElement('div')
      ripple.className = '__demo_ripple__'
      ripple.style.left = `${event.clientX}px`
      ripple.style.top = `${event.clientY}px`
      root.appendChild(ripple)
      setTimeout(() => ripple.remove(), 700)
    }, true)
  }
  mount()
}

// ---------- mouse helpers ----------
const cursorPositions = new WeakMap()

async function placeCursor(page, x, y) {
  await page.mouse.move(x, y)
  cursorPositions.set(page, { x, y })
  await page.waitForTimeout(80)
}

async function glide(page, x, y, duration = 320) {
  const from = cursorPositions.get(page) ?? { x: 960, y: 540 }
  const steps = Math.max(5, Math.round(duration / 16))
  for (let i = 1; i <= steps; i += 1) {
    const k = 1 - Math.pow(1 - i / steps, 2.2)
    await page.mouse.move(from.x + (x - from.x) * k, from.y + (y - from.y) * k)
    await page.waitForTimeout(Math.max(1, Math.round(duration / steps)))
  }
  cursorPositions.set(page, { x, y })
}

async function locatePoint(page, locator, { dx = 0, dy = 0 } = {}) {
  await locator.waitFor({ state: 'visible' })
  const box = await locator.boundingBox()
  if (!box) throw new Error('locator has no bounding box')
  const x = box.x + box.width / 2 + dx
  const y = box.y + box.height / 2 + dy
  if (x < 0 || x > VIEWPORT.width || y < 0 || y > VIEWPORT.height) {
    throw new Error(`point (${Math.round(x)}, ${Math.round(y)}) is outside viewport`)
  }
  return { x, y }
}

async function glideTo(page, locator, { duration = 320, dx = 0, dy = 0 } = {}) {
  const point = await locatePoint(page, locator, { dx, dy })
  await glide(page, point.x, point.y, duration)
}

async function clickAt(page, locator, { move = 300, after = 100 } = {}) {
  await glideTo(page, locator, { duration: move })
  await page.waitForTimeout(60)
  await locator.click()
  await page.waitForTimeout(after)
}

async function typeInto(page, input, text, { move = 300, delay = 50 } = {}) {
  await clickAt(page, input, { move, after: 70 })
  await page.keyboard.press('Meta+A')
  await input.pressSequentially(text, { delay })
  await page.waitForTimeout(90)
}

async function cursorNear(page, locator, { left = 80, down = 46 } = {}) {
  const point = await locatePoint(page, locator)
  // place at the left-bottom side of the target, clear of any cover
  await placeCursor(page, Math.max(20, point.x - left), Math.min(VIEWPORT.height - 20, point.y + down))
}

// ---------- app helpers ----------
async function login(page, tenantId, username) {
  await page.goto(`${BASE_URL}/login`)
  await page.getByRole('heading', { name: '车行集团业务后台' }).waitFor()
  await page.locator('.el-form-item').filter({ hasText: '租户 ID' }).locator('input').fill(String(tenantId))
  await page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input').fill(username)
  await page.locator('.el-form-item').filter({ hasText: '密码' }).locator('input').fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.getByRole('heading', { name: '工作台' }).waitFor()
}

// ---------- per-page screencast recorder ----------
class PageRecorder {
  constructor(page, context) {
    this.page = page
    this.cdp = null
    this.active = false
    this.current = null
  }

  async init() {
    this.cdp = await this.page.context().newCDPSession(this.page)
    this.cdp.on('Page.screencastFrame', ({ data, sessionId }) => {
      void this.cdp.send('Page.screencastFrameAck', { sessionId }).catch(() => {})
      if (!this.active || !this.current) return
      const cur = this.current
      const elapsed = (performance.now() - cur.t0) / 1000
      const index = cur.frames.length
      const filePath = path.join(cur.dir, `${String(index).padStart(5, '0')}.png`)
      fs.writeFileSync(filePath, Buffer.from(data, 'base64'))
      cur.frames.push({ file: path.relative(WORK_DIR, filePath), t: elapsed })
    })
  }

  async start(id) {
    if (this.active) throw new Error(`clip ${id}: another clip is already recording on this page`)
    const dir = path.join(FRAMES_DIR, id)
    fs.rmSync(dir, { recursive: true, force: true })
    fs.mkdirSync(dir, { recursive: true })
    this.current = { id, dir, frames: [], t0: performance.now() }
    this.active = true
    await this.cdp.send('Page.startScreencast', { format: 'png', everyNthFrame: 1, maxWidth: VIEWPORT.width, maxHeight: VIEWPORT.height })
  }

  async stop() {
    if (!this.active || !this.current) throw new Error('no active clip')
    const cur = this.current
    await this.cdp.send('Page.stopScreencast')
    await sleep(40)
    this.active = false
    this.current = null
    if (cur.frames.length === 0) throw new Error(`clip ${cur.id}: no screencast frames captured`)
    const first = cur.frames[0].t
    const stoppedAt = (performance.now() - cur.t0) / 1000
    const duration = stoppedAt - first
    const framesRel = cur.frames.map((frame) => ({ file: frame.file, t: Math.max(0, frame.t - first) }))
    return {
      id: cur.id,
      duration: Number(duration.toFixed(3)),
      frames: framesRel,
    }
  }
}

async function recordClip(recorder, id, fn) {
  if (!stepIds.includes(id)) throw new Error(`unknown clip ${id}`)
  await recorder.start(id)
  const startedAt = performance.now()
  try {
    await fn()
  } finally {
    const clip = await recorder.stop()
    clip.wallSeconds = Number(((performance.now() - startedAt) / 1000).toFixed(3))
    manifest.clips.push(clip)
    const flag = clip.duration < MIN_SECONDS || clip.duration > MAX_SECONDS ? '  <-- OUT OF RANGE' : ''
    console.log(`[clip] ${id}: ${clip.duration.toFixed(2)}s, ${clip.frames.length} frames${flag}`)
  }
}

// ---------- main ----------
fs.rmSync(WORK_DIR, { recursive: true, force: true })
fs.mkdirSync(FRAMES_DIR, { recursive: true })

const browser = await chromium.launch({ channel: 'chrome', headless: true })
const makeAccount = async () => {
  const context = await browser.newContext({ viewport: VIEWPORT, deviceScaleFactor: 1, locale: 'zh-CN', timezoneId: 'Asia/Shanghai' })
  await context.addInitScript(installOverlay)
  const page = await context.newPage()
  page.on('pageerror', (error) => console.warn(`[pageerror] ${error.message}`))
  const recorder = new PageRecorder(page, context)
  await recorder.init()
  return { context, page, recorder }
}

let exitCode = 0
try {
  // verify app is reachable
  const health = await fetch(`${BASE_URL}/login`).catch(() => null)
  if (!health || !health.ok) throw new Error(`frontend is not reachable at ${BASE_URL}`)

  const vin = `VIN-DEMO-${Date.now().toString().slice(-6)}`
  const keeper = await makeAccount()
  const sales = await makeAccount()
  const cashier = await makeAccount()
  const advisor = await makeAccount()
  const tenantB = await makeAccount()

  await login(sales.page, 1001, 'sales-a1')
  await login(cashier.page, 1001, 'cashier-a1')
  await login(advisor.page, 1001, 'sa-a1')
  await login(tenantB.page, 1002, 'sales-b1')
  console.log(`[setup] accounts ready, VIN=${vin}`)

  // 01 库管登录
  await keeper.page.goto(`${BASE_URL}/login`)
  await keeper.page.getByRole('heading', { name: '车行集团业务后台' }).waitFor()
  await placeCursor(keeper.page, 1200, 600)
  await recordClip(keeper.recorder, '01-keeper-login', async () => {
    const username = keeper.page.locator('.el-form-item').filter({ hasText: '账号' }).locator('input')
    await typeInto(keeper.page, username, 'parts-a1', { move: 380, delay: 50 })
    const loginBtn = keeper.page.getByRole('button', { name: '登录', exact: true })
    await glideTo(keeper.page, loginBtn, { duration: 340 })
    await keeper.page.waitForTimeout(80)
    await loginBtn.click()
    await keeper.page.getByRole('heading', { name: '工作台' }).waitFor()
    await keeper.page.waitForTimeout(260)
    await glideTo(keeper.page, keeper.page.getByText('本轮演示的业务卡控'), { duration: 420 })
    await keeper.page.waitForTimeout(1550)
  })

  // 02 采购入库表单
  await keeper.page.goto(`${BASE_URL}/purchases`)
  await keeper.page.getByRole('heading', { name: '采购入库' }).waitFor()
  await keeper.page.waitForLoadState('networkidle')
  await keeper.page.waitForTimeout(250)
  const vinInput = keeper.page.getByPlaceholder('例如 VIN-LYNKCO-03-003')
  const purchasePrice = keeper.page.locator('.el-form-item').filter({ hasText: '采购价' }).locator('input')
  const inboundBtn = keeper.page.getByRole('button', { name: '扫码验收入库' })
  await cursorNear(keeper.page, vinInput, { left: 190, down: 54 })
  await recordClip(keeper.recorder, '02-purchase-form', async () => {
    await typeInto(keeper.page, vinInput, vin, { move: 340, delay: 34 })
    await typeInto(keeper.page, purchasePrice, '14500000', { move: 360, delay: 46 })
    await glideTo(keeper.page, inboundBtn, { duration: 340 })
    await keeper.page.waitForTimeout(1600)
  })

  // 03 扫码验收入库
  await cursorNear(keeper.page, inboundBtn, { left: 70, down: 50 })
  await recordClip(keeper.recorder, '03-purchase-inbound', async () => {
    await clickAt(keeper.page, inboundBtn, { move: 230, after: 90 })
    await keeper.page.getByText(`VIN ${vin} 已入库，销售可锁车`).waitFor()
    await keeper.page.waitForTimeout(320)
    await glideTo(keeper.page, keeper.page.getByRole('heading', { name: '采购入库' }), { duration: 380 })
    await keeper.page.waitForTimeout(2600)
  })

  // 04 销售建单表单
  await sales.page.goto(`${BASE_URL}/sales-orders`)
  await sales.page.getByRole('heading', { name: '销售订单' }).waitFor()
  await sales.page.waitForLoadState('networkidle')
  await sales.page.waitForTimeout(300)
  const vehicleSelect = sales.page.locator('.el-form-item').filter({ hasText: '现车' }).locator('.el-select')
  const salePrice = sales.page.locator('.el-form-item').filter({ hasText: '成交价' }).locator('input')
  const createBtn = sales.page.getByRole('button', { name: '建单并锁车' })
  await cursorNear(sales.page, vehicleSelect, { left: 120, down: 50 })
  await recordClip(sales.recorder, '04-order-form', async () => {
    await clickAt(sales.page, vehicleSelect, { move: 300, after: 80 })
    await sales.page.waitForTimeout(260)
    const option = sales.page.getByRole('option', { name: vin, exact: true })
    await option.waitFor({ state: 'visible' })
    await option.scrollIntoViewIfNeeded()
    await sales.page.waitForTimeout(120)
    await clickAt(sales.page, option, { move: 300, after: 240 })
    await typeInto(sales.page, salePrice, '16000000', { move: 300, delay: 42 })
    await glideTo(sales.page, createBtn, { duration: 300 })
    await sales.page.waitForTimeout(1250)
  })

  // 05 建单并锁车
  let orderUrl = ''
  await cursorNear(sales.page, createBtn, { left: 70, down: 50 })
  await recordClip(sales.recorder, '05-order-lock', async () => {
    await clickAt(sales.page, createBtn, { move: 220, after: 80 })
    await sales.page.waitForURL(/\/sales-orders\/\d+/)
    await sales.page.getByRole('heading', { name: '订单详情' }).waitFor()
    orderUrl = sales.page.url()
    const locked = sales.page.locator('.el-descriptions').getByText('已锁车').first()
    await locked.waitFor()
    await sales.page.waitForTimeout(260)
    await glideTo(sales.page, locked, { duration: 400 })
    await sales.page.waitForTimeout(2500)
  })
  if (!orderUrl) throw new Error('orderUrl was not captured')
  console.log(`[setup] order ${orderUrl}`)

  // 06 提交线下转账
  await sales.page.waitForLoadState('networkidle')
  await sales.page.waitForTimeout(200)
  const transferBtn = sales.page.getByRole('button', { name: '提交线下转账收款单' })
  await transferBtn.waitFor({ state: 'visible' })
  await transferBtn.scrollIntoViewIfNeeded()
  await sales.page.waitForTimeout(200)
  await cursorNear(sales.page, transferBtn, { left: 120, down: 54 })
  await recordClip(sales.recorder, '06-transfer-submit', async () => {
    await clickAt(sales.page, transferBtn, { move: 280, after: 90 })
    await sales.page.getByText(/已提交，等待出纳复核/).waitFor()
    await sales.page.waitForTimeout(240)
    const submitted = sales.page.getByText(/已提交，等待出纳复核/).first()
    await submitted.waitFor({ state: 'visible' })
    await glideTo(sales.page, submitted, { duration: 400 })
    await sales.page.waitForTimeout(2550)
  })

  // 07 出纳复核队列
  await cashier.page.goto(`${BASE_URL}/finance/cashier`)
  await cashier.page.getByRole('heading', { name: '出纳复核' }).waitFor()
  await cashier.page.waitForLoadState('networkidle')
  const queueRow = cashier.page.locator('.el-table__row').filter({ hasText: 'BANK_TRANSFER' }).first()
  await queueRow.waitFor({ state: 'visible' })
  await cashier.page.waitForTimeout(250)
  const refreshBtn = cashier.page.getByRole('button', { name: '刷新队列' })
  await cursorNear(cashier.page, refreshBtn, { left: 100, down: 46 })
  await recordClip(cashier.recorder, '07-cashier-queue', async () => {
    await clickAt(cashier.page, refreshBtn, { move: 250, after: 80 })
    await cashier.page.waitForTimeout(380)
    await glideTo(cashier.page, queueRow, { duration: 400, dx: -260 })
    await cashier.page.waitForTimeout(420)
    const confirmBtn = queueRow.getByRole('button', { name: '确认到账' })
    await glideTo(cashier.page, confirmBtn, { duration: 360 })
    await cashier.page.waitForTimeout(1650)
  })

  // 08 出纳确认到账
  await recordClip(cashier.recorder, '08-cashier-confirm', async () => {
    const confirmBtn = cashier.page.getByRole('button', { name: '确认到账' }).first()
    await clickAt(cashier.page, confirmBtn, { move: 140, after: 80 })
    await cashier.page.getByText(/已确认到账/).waitFor()
    await cashier.page.waitForTimeout(280)
    const empty = cashier.page.getByText('当前没有待复核收款单')
    await empty.waitFor()
    await glideTo(cashier.page, empty, { duration: 380, dx: -210 })
    await cashier.page.waitForTimeout(2500)
  })

  // 09 销售查看订单已结清
  await cursorNear(sales.page, sales.page.locator('.el-menu-item').filter({ hasText: '销售订单' }), { left: 90, down: 0 })
  await recordClip(sales.recorder, '09-order-paid', async () => {
    const menu = sales.page.locator('.el-menu-item').filter({ hasText: '销售订单' })
    await clickAt(sales.page, menu, { move: 240, after: 80 })
    await sales.page.getByRole('heading', { name: '销售订单' }).waitFor()
    const row = sales.page.locator('.el-table__row').filter({ hasText: vin }).first()
    await row.waitFor({ state: 'visible' })
    await sales.page.waitForTimeout(260)
    const paid = row.getByText('已结清').first()
    await paid.waitFor({ state: 'visible' })
    await glideTo(sales.page, paid, { duration: 400 })
    await sales.page.waitForTimeout(2550)
  })

  // 10 服务顾问标记 PDI 合格
  await advisor.page.goto(orderUrl)
  await advisor.page.getByRole('heading', { name: '订单详情' }).waitFor()
  const pdiBtn = advisor.page.getByRole('button', { name: '标记 PDI 合格' })
  await pdiBtn.waitFor({ state: 'visible' })
  await advisor.page.waitForTimeout(250)
  await cursorNear(advisor.page, pdiBtn, { left: 100, down: 48 })
  await recordClip(advisor.recorder, '10-pdi-passed', async () => {
    await clickAt(advisor.page, pdiBtn, { move: 260, after: 80 })
    await advisor.page.getByText('PDI 已标记为合格').waitFor()
    const passed = advisor.page.locator('.el-descriptions').getByText('已合格').first()
    await passed.waitFor({ state: 'visible' })
    await advisor.page.waitForTimeout(300)
    await glideTo(advisor.page, passed, { duration: 400 })
    await advisor.page.waitForTimeout(2550)
  })

  // 11 销售进入交车确认
  await sales.page.goto(orderUrl)
  await sales.page.getByRole('heading', { name: '订单详情' }).waitFor()
  const enterBtn = sales.page.getByRole('button', { name: '进入交车确认' })
  await expect(enterBtn).toBeEnabled()
  await enterBtn.scrollIntoViewIfNeeded()
  await sales.page.waitForTimeout(200)
  await cursorNear(sales.page, enterBtn, { left: 110, down: 52 })
  await recordClip(sales.recorder, '11-delivery-check', async () => {
    await clickAt(sales.page, enterBtn, { move: 240, after: 80 })
    await sales.page.waitForURL(/\/delivery\/\d+/)
    await sales.page.getByRole('heading', { name: '交车确认' }).waitFor()
    const pdiPassed = sales.page.locator('.el-descriptions').getByText('已合格').first()
    await pdiPassed.waitFor({ state: 'visible' })
    await sales.page.waitForTimeout(220)
    await glideTo(sales.page, pdiPassed, { duration: 400 })
    await sales.page.waitForTimeout(2600)
  })

  // 12 销售确认交车
  const deliverBtn = sales.page.getByRole('button', { name: '确认交车' })
  await deliverBtn.waitFor({ state: 'visible' })
  await deliverBtn.scrollIntoViewIfNeeded()
  await sales.page.waitForTimeout(200)
  await cursorNear(sales.page, deliverBtn, { left: 100, down: 52 })
  await recordClip(sales.recorder, '12-delivery-done', async () => {
    await clickAt(sales.page, deliverBtn, { move: 230, after: 80 })
    await sales.page.getByText('车辆已交付').waitFor()
    const archive = sales.page.getByText('客户车辆档案 ID')
    await archive.waitFor({ state: 'visible' })
    await sales.page.waitForTimeout(320)
    await glideTo(sales.page, archive, { duration: 400 })
    await sales.page.waitForTimeout(2550)
  })

  // 13 租户 B 数据隔离
  await tenantB.page.goto(`${BASE_URL}/dashboard`)
  await tenantB.page.getByRole('heading', { name: '工作台' }).waitFor()
  await tenantB.page.waitForLoadState('networkidle')
  await tenantB.page.waitForTimeout(250)
  await cursorNear(tenantB.page, tenantB.page.locator('.el-menu-item').filter({ hasText: '整车库存' }), { left: 90, down: 0 })
  await recordClip(tenantB.recorder, '13-tenant-isolation', async () => {
    const menu = tenantB.page.locator('.el-menu-item').filter({ hasText: '整车库存' })
    await clickAt(tenantB.page, menu, { move: 230, after: 80 })
    await tenantB.page.getByRole('heading', { name: '整车库存' }).waitFor()
    const vinCell = tenantB.page.getByText('VIN-LYNKCO-08-001')
    await vinCell.waitFor({ state: 'visible' })
    await tenantB.page.waitForTimeout(260)
    await glideTo(tenantB.page, vinCell, { duration: 400 })
    await tenantB.page.waitForTimeout(2550)
  })

  // verify order of clips
  for (const id of stepIds) {
    if (!manifest.clips.find((clip) => clip.id === id)) throw new Error(`clip missing: ${id}`)
  }
  manifest.clips.sort((a, b) => stepIds.indexOf(a.id) - stepIds.indexOf(b.id))
  manifest.vin = vin
  manifest.orderUrl = orderUrl
  fs.writeFileSync(MANIFEST_PATH, JSON.stringify(manifest, null, 2))

  const outOfRange = manifest.clips.filter((clip) => clip.duration < MIN_SECONDS || clip.duration > MAX_SECONDS)
  console.log(`[done] ${manifest.clips.length} clips, total ${manifest.clips.reduce((sum, clip) => sum + clip.duration, 0).toFixed(1)}s, manifest: ${path.relative(process.cwd(), MANIFEST_PATH)}`)
  if (outOfRange.length) {
    console.warn(`[warn] clips outside ${MIN_SECONDS}-${MAX_SECONDS}s: ${outOfRange.map((clip) => `${clip.id}=${clip.duration}s`).join(', ')}`)
  }
  for (const account of [keeper, sales, cashier, advisor, tenantB]) {
    await account.context.close()
  }
} catch (error) {
  exitCode = 1
  console.error('[record failed]', error)
  try {
    fs.mkdirSync(WORK_DIR, { recursive: true })
    fs.writeFileSync(path.join(WORK_DIR, 'manifest.partial.json'), JSON.stringify(manifest, null, 2))
  } catch {
    // ignore
  }
} finally {
  await browser.close()
}
process.exit(exitCode)
