// Capture real LD Car Dealer demo pages as 1920x1080 2x textures and layout.json.
// Business state is advanced through the app's own API, then every page is captured
// from a real Chrome render. No source files in the ERP project are changed.

import puppeteer from 'puppeteer';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const here = path.dirname(fileURLToPath(import.meta.url));
const BASE = 'http://127.0.0.1:5173';
const OUT = path.resolve(here, '../public/textures/live');
const LAYOUT = path.resolve(here, '../src/aifl/live-layout.json');
const PASSWORD = 'demo1234';
const VIN = `VIN-PROMO-${String(Date.now()).slice(-6)}`;
const TOKEN_KEY = 'demo-token';
const DASHBOARD_ONLY = process.argv.includes('--dashboard-only');
const KEEP_DASHBOARD = process.argv.includes('--keep-dashboard');

fs.mkdirSync(OUT, { recursive: true });
if (!KEEP_DASHBOARD) fs.rmSync(LAYOUT, { force: true });

const browser = await puppeteer.launch({
  headless: true,
  executablePath: '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  args: ['--no-sandbox', '--disable-dev-shm-usage'],
});

const pageFor = async () => {
  const page = await browser.newPage();
  await page.setViewport({ width: 1920, height: 1080, deviceScaleFactor: 2 });
  return page;
};

const sales = await pageFor();
const cashier = await pageFor();
const existingLayout = KEEP_DASHBOARD && fs.existsSync(LAYOUT)
  ? JSON.parse(fs.readFileSync(LAYOUT, 'utf8'))
  : { pageW: 1920 };
const layout = { ...existingLayout, pageW: 1920 };

const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const settle = async (page, ms = 700) => {
  await page.evaluate(async () => {
    await document.fonts.ready;
  });
  await wait(ms);
};

const fill = async (page, label, value, blur = false) => {
  const actual = await page.evaluate(
    (labelText, inputValue, shouldBlur) => {
      const item = [...document.querySelectorAll('.el-form-item')].find((el) =>
        el.textContent.includes(labelText),
      );
      const input = item?.querySelector('input');
      if (!input) throw new Error(`missing input: ${labelText}`);
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
      setter.call(input, inputValue);
      input.dispatchEvent(new Event('input', { bubbles: true }));
      input.dispatchEvent(new Event('change', { bubbles: true }));
      if (shouldBlur) input.blur();
      return input.value;
    },
    label,
    value,
    blur,
  );
  if (actual !== value) throw new Error(`input mismatch for ${label}: ${actual}`);
};

const click = async (page, text) => {
  const rect = await page.evaluate((buttonText) => {
    const button = [...document.querySelectorAll('button')].find((el) =>
      el.textContent.trim() === buttonText,
    );
    if (!button) throw new Error(`missing button: ${buttonText}`);
    const r = button.getBoundingClientRect();
    return { x: r.x + r.width / 2, y: r.y + r.height / 2 };
  }, text);
  await page.mouse.click(rect.x, rect.y);
};

const login = async (page, tenantId, username) => {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle0' });
  await fill(page, '租户 ID', String(tenantId));
  await fill(page, '账号', username);
  await fill(page, '密码', PASSWORD);
  await click(page, '登录');
  await page.waitForSelector('main');
  await settle(page);
};

const api = (page, requestPath, options = {}) =>
  page.evaluate(
    async ({ requestPath, options, tokenKey }) => {
      const token = localStorage.getItem(tokenKey);
      const response = await fetch(requestPath, {
        ...options,
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
      });
      const body = await response.json();
      if (!response.ok || body.code !== 0) {
        throw new Error(`${requestPath}: ${body.message ?? response.status}`);
      }
      return body.data;
    },
    { requestPath, options, tokenKey: TOKEN_KEY },
  );

const waitForApi = (page, part, method = 'POST') =>
  page
    .waitForResponse(
      (response) =>
        response.url().includes(part) && response.request().method() === method,
      { timeout: 45_000 },
    )
    .then(async (response) => {
      const body = await response.json();
      if (!response.ok() || body.code !== 0) {
        throw new Error(`${part}: ${body.message ?? response.status()}`);
      }
      return body.data;
    });

const capturePage = async (page, name, boxes, mainBox) => {
  await page.bringToFront();
  await settle(page);
  await page.evaluate(() => scrollTo(0, 0));
  await page.screenshot({ path: `${OUT}/${name}-full.png`, fullPage: true });
  const pageH = await page.evaluate(() => document.documentElement.scrollHeight);
  const entry = { pageH, boxes: {} };

  entry.boxes = await page.evaluate((boxSpecs) => {
    const result = {};
    for (const [key, selector] of Object.entries(boxSpecs)) {
      result[key] = [...document.querySelectorAll(selector)].map((el) => {
        const r = el.getBoundingClientRect();
        return { x: r.x + scrollX, y: r.y + scrollY, w: r.width, h: r.height };
      });
    }
    return result;
  }, boxes ?? {});

  if (mainBox && entry.boxes[mainBox]?.[0]) {
    const box = entry.boxes[mainBox][0];
    await page.screenshot({
      path: `${OUT}/${name}-main.png`,
      clip: { x: box.x, y: box.y, width: box.w, height: box.h },
    });
  }

  layout[name] = entry;
  const tags = await page.evaluate(() =>
    [...document.querySelectorAll('.el-tag')].map((el) => {
      const rect = el.getBoundingClientRect();
      const style = getComputedStyle(el);
      return {
        text: el.textContent.trim(),
        w: Math.round(rect.width),
        h: Math.round(rect.height),
        opacity: style.opacity,
        inline: el.getAttribute('style'),
      };
    }),
  );
  console.log(`captured ${name} (${pageH}px)`, tags.length ? JSON.stringify(tags) : '');
};

await login(sales, 1001, 'sales-a1');

// The opening dashboard must be the untouched seed state: 2 in stock, 0 orders.
if (!KEEP_DASHBOARD || DASHBOARD_ONLY || !layout.dashboard) {
  await capturePage(
    sales,
    'dashboard',
    {
      cards: '.el-card',
      flowCard: '.flow-card',
      steps: '.el-step',
      metrics: '.metric',
    },
    'flowCard',
  );
}

if (DASHBOARD_ONLY) {
  fs.writeFileSync(LAYOUT, JSON.stringify(layout, null, 1));
  console.log('wrote dashboard layout', LAYOUT);
  await browser.close();
  process.exit(0);
}

await sales.goto(`${BASE}/purchases`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'purchase-empty', { form: '.el-card', table: '.list-card' }, 'form');
await fill(sales, 'VIN', VIN, true);
await capturePage(
  sales,
  'purchase-filled',
  { form: '.el-card', table: '.list-card', inputs: '.el-form-item input' },
  'form',
);

const vehicle = await api(sales, '/api/purchases/inbound', {
  method: 'POST',
  body: JSON.stringify({ vin: VIN, modelId: 4001, purchasePriceCents: 18000000 }),
});
await sales.reload({ waitUntil: 'networkidle0' });
await sales.waitForFunction(() => document.body.innerText.includes('已完成'), { timeout: 30_000 });
await capturePage(
  sales,
  'purchase-done',
  { form: '.el-card', table: '.list-card', rows: '.el-table__body tbody tr' },
  'form',
  );
console.log(`inbound ${vehicle.vin} (${vehicle.id})`);

await sales.goto(`${BASE}/vehicles`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'inventory', { rows: '.el-table__body tbody tr', table: '.el-table' }, 'table');

await sales.goto(`${BASE}/sales-orders`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'orders-before', { form: '.el-card', table: '.el-table' }, 'form');

const order = await api(sales, '/api/sales-orders', {
  method: 'POST',
  body: JSON.stringify({ customerId: '6001', vehicleId: vehicle.id, salePriceCents: 20000000 }),
});
await sales.goto(`${BASE}/sales-orders/${order.id}`, { waitUntil: 'networkidle0' });
await capturePage(
  sales,
  'order-detail',
  {
    orderCard: '.el-col-15 .el-card',
    receivableCard: '.el-col-9 .el-card',
    receivable: '.receivable',
  },
  'orderCard',
);
console.log(`order ${order.orderNo} (${order.id})`);

const detail = await api(sales, `/api/sales-orders/${order.id}`);
const payment = await api(sales, '/api/finance/transfers', {
  method: 'POST',
  body: JSON.stringify({
    arId: detail.receivables[0].id,
    amountCents: 20000000,
    voucherNote: '客户公户转账，回单已上传（演示）',
  }),
});
await sales.reload({ waitUntil: 'networkidle0' });
await capturePage(
  sales,
  'transfer-submitted',
  { receivableCard: '.el-col-9 .el-card', receivable: '.receivable' },
  'receivableCard',
);

await login(cashier, 1001, 'cashier-a1');
await cashier.goto(`${BASE}/finance/cashier`, { waitUntil: 'networkidle0' });
await capturePage(
  cashier,
  'cashier-queue',
  { table: '.el-table', rows: '.el-table__body tbody tr', buttons: '.el-table__body button' },
  'table',
);

await api(cashier, `/api/finance/payments/${payment.id}/confirm`, { method: 'POST' });
await cashier.reload({ waitUntil: 'networkidle0' });
await capturePage(cashier, 'cashier-confirmed', { table: '.el-table' }, 'table');

await sales.goto(`${BASE}/sales-orders/${order.id}`, { waitUntil: 'networkidle0' });
await capturePage(
  sales,
  'order-paid',
  { orderCard: '.el-col-15 .el-card', receivableCard: '.el-col-9 .el-card' },
  'orderCard',
);

await api(sales, `/api/vehicles/${vehicle.id}/pdi?status=PASSED`, { method: 'POST' });
await sales.reload({ waitUntil: 'networkidle0' });
await capturePage(
  sales,
  'order-pdi',
  { orderCard: '.el-col-15 .el-card', receivableCard: '.el-col-9 .el-card' },
  'orderCard',
);

await sales.goto(`${BASE}/delivery/${order.id}`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'delivery-check', { card: '.el-card', rows: '.el-descriptions__body tr' }, 'card');

const deliverResponse = waitForApi(sales, `/api/sales-orders/${order.id}/deliver`);
await click(sales, '确认交车');
await deliverResponse;
await sales.waitForFunction(() => document.body.innerText.includes('车辆已交付'), { timeout: 30_000 });
await capturePage(sales, 'delivery-done', { card: '.el-card' }, 'card');

await login(sales, 1002, 'sales-b1');
await sales.goto(`${BASE}/vehicles`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'tenant-b', { table: '.el-table', rows: '.el-table__body tbody tr' }, 'table');

await login(sales, 1001, 'admin-a');
await sales.goto(`${BASE}/vehicles`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'store-a1-admin', { table: '.el-table', rows: '.el-table__body tbody tr' }, 'table');

await api(sales, '/api/auth/store?storeId=1102', { method: 'PUT' });
await sales.goto(`${BASE}/vehicles`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'store-a2', { table: '.el-table', rows: '.el-table__body tbody tr' }, 'table');

await api(sales, '/api/auth/store?storeId=1103', { method: 'PUT' });
await sales.goto(`${BASE}/vehicles`, { waitUntil: 'networkidle0' });
await capturePage(sales, 'store-a3', { table: '.el-table', rows: '.el-table__body tbody tr' }, 'table');

const mergedLayout = fs.existsSync(LAYOUT) && !DASHBOARD_ONLY
  ? { ...JSON.parse(fs.readFileSync(LAYOUT, 'utf8')), ...layout, pageW: 1920 }
  : layout;
fs.writeFileSync(LAYOUT, JSON.stringify(mergedLayout, null, 1));
console.log('wrote', LAYOUT);
await browser.close();
