#!/usr/bin/env node
/**
 * Build-time KnowledgeBundle generator.
 *
 * Deterministic, zero-dependency Node.js ESM script. Reads:
 *   1. docs/help/*.md (highest priority, first-line business language)
 *   2. docs/product-specs/*.md + GLOSSARY.md (sanitized, non-goals extracted)
 *   3. frontend-admin/src/ (static routes + role mapping, no source bodies)
 *   4. backend guards / error messages (business-facing summaries)
 *
 * Output: backend/erp-assistant/src/main/resources/knowledge-bundle/
 */
import { createHash } from 'node:crypto'
import { mkdir, readFile, readdir, rm, writeFile } from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const ROOT = path.resolve(__dirname, '..')
const OUT_DIR = path.join(
  ROOT,
  'backend/erp-assistant/src/main/resources/knowledge-bundle',
)
const DOCS_HELP = path.join(ROOT, 'docs/help')
const DOCS_SPECS = path.join(ROOT, 'docs/product-specs')
const GLOSSARY_PATH = path.join(ROOT, 'GLOSSARY.md')
const FRONTEND_SRC = path.join(ROOT, 'frontend-admin/src')
const BACKEND_SRC = path.join(ROOT, 'backend')

const MAX_CHUNK_CHARS = 1400
const SPEC_CHUNK_CHARS = 900

const TECHNICAL_TOKENS = [
  /\b[a-z]{2,5}_[a-z0-9_]{2,}\b/gi,
  /\b[A-Z][a-z0-9]+(?:[A-Z][a-z0-9]+){1,}\b/g,
  /\b(?:SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP)\b[\s\S]*?(?:;|$)/gi,
  /\b(?:GET|POST|PUT|PATCH|DELETE)\s+\/api\/[A-Za-z0-9_\-/{}:.]+/g,
  /`\/api\/[A-Za-z0-9_\-/{}:.]+`/g,
  /`(?:classpath:|jdbc:)[^`]+`/g,
]

const BUSINESS_ACRONYMS = [
  'PDI', 'VIN', 'FIFO', 'CRM', 'ERP', 'SKU', 'SPU', '4S', 'ROI', 'SOP', 'DMS',
]

function normalizeNewlines(text) {
  return text.replace(/\r\n/g, '\n').replace(/\r/g, '\n')
}

function sha256(text) {
  return createHash('sha256').update(text, 'utf8').digest('hex')
}

function stableCompare(a, b) {
  return a < b ? -1 : a > b ? 1 : 0
}

function slugify(name) {
  return name
    .toLowerCase()
    .replace(/[^a-z0-9\u4e00-\u9fa5]+/g, '-')
    .replace(/^-+|-+$/g, '')
}

function sanitizeForBusiness(text, { keepCodeBlocks = false } = {}) {
  let output = normalizeNewlines(text)
  if (!keepCodeBlocks) {
    output = output.replace(/```[\s\S]*?```/g, '')
  } else {
    output = output.replace(/```[a-zA-Z0-9_-]*\n?([\s\S]*?)```/g, (_, body) => body)
  }
  output = output.replace(/<!--[\s\S]*?-->/g, '')
  output = output.replace(/\|[\s\S]*?\|\n\|[\s\S]*?\|\n/g, (table) => {
    const rows = table
      .split('\n')
      .filter((line) => line.trim().startsWith('|'))
      .filter((line) => !/^\s*\|[\s:|-]+\|\s*$/.test(line))
      .map((line) =>
        line
          .split('|')
          .slice(1, -1)
          .map((cell) =>
            cell
              .replace(/\b[a-z]{2,5}_[a-z0-9_]{2,}\b/gi, '')
              .replace(/`[^`]*`/g, '')
              .replace(/\b[A-Z][a-z0-9]+(?:[A-Z][a-z0-9]+)+\b/g, '')
              .replace(/\s+/g, ' ')
              .trim(),
          )
          .filter(Boolean)
          .join('；'),
      )
      .filter(Boolean)
    return rows.length > 0 ? rows.join('\n') + '\n' : ''
  })
  for (const pattern of TECHNICAL_TOKENS) {
    output = output.replace(pattern, ' ')
  }
  // Strip internal ALL_CAPS enum/class tokens while preserving business acronyms.
  output = output.replace(/\b[A-Z][A-Z0-9_]{2,}\b/g, (token) =>
    BUSINESS_ACRONYMS.includes(token) ? token : ' ')
  output = output.replace(/`([^`]+)`/g, '$1')
  output = output.replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
  output = output.replace(/^>\s?/gm, '')
  output = output.replace(/^#{1,6}\s*/gm, '')
  output = output.replace(/[*_~]{1,3}/g, '')
  output = output.replace(/[ \t]+/g, ' ')
  output = output.replace(/\n{3,}/g, '\n\n')
  return output.trim()
}

function splitByHeading(markdown, maxChars) {
  const lines = normalizeNewlines(markdown).split('\n')
  const sections = []
  let title = ''
  let buffer = []
  let currentLevel = 0

  const flush = () => {
    const body = buffer.join('\n').trim()
    if (body) {
      sections.push({ title, body, level: currentLevel })
    }
    buffer = []
  }

  for (const line of lines) {
    const heading = /^(#{1,4})\s+(.+?)\s*$/.exec(line)
    if (heading) {
      const level = heading[1].length
      if (level === 1 || level === 2 || (level === 3 && currentLevel <= 2)) {
        flush()
        title = heading[2].replace(/`/g, '').trim()
        currentLevel = level
        continue
      }
    }
    buffer.push(line)
  }
  flush()

  const chunks = []
  for (const section of sections) {
    const paragraphs = section.body.split(/\n\s*\n/).map((p) => p.trim()).filter(Boolean)
    let current = ''
    for (const paragraph of paragraphs) {
      const candidate = current ? `${current}\n\n${paragraph}` : paragraph
      if (candidate.length > maxChars && current) {
        chunks.push({ title: section.title, body: current, level: section.level })
        current = paragraph
      } else {
        current = candidate
      }
    }
    if (current) {
      chunks.push({ title: section.title, body: current, level: section.level })
    }
  }
  return chunks
}

function extractKeywords(title, body) {
  const text = `${title} ${body}`
  const words = new Set()
  const tokens = text.match(/[\u4e00-\u9fa5]{2,8}|[a-zA-Z0-9]{2,32}/g) ?? []
  for (const token of tokens) {
    if (/^[a-zA-Z0-9]+$/.test(token)) {
      words.add(token.toLowerCase())
    } else if (token.length <= 8) {
      for (let i = 0; i < token.length - 1; i += 1) {
        words.add(token.slice(i, i + 2))
      }
    } else {
      for (let i = 0; i < token.length - 1; i += 1) {
        words.add(token.slice(i, i + 2))
      }
    }
  }
  return [...words].sort(stableCompare).slice(0, 80)
}

function moduleTagForFile(fileName) {
  const mapping = {
    'vehicle-sales-and-delivery': 'sales',
    'special-approval': 'approval',
    'vehicle-procurement-and-transfer': 'vehicle',
    'aftersales-workorder-and-parts': 'aftersales',
    'finance-reconciliation-and-closing': 'finance',
    'iam-roles-and-store-switching': 'iam',
  }
  return mapping[fileName] ?? 'general'
}

function moduleTagForSpec(fileName) {
  if (fileName.includes('sale') || fileName.includes('delivery')) return 'sales'
  if (fileName.includes('finance') || fileName.includes('reconcil')) return 'finance'
  if (fileName.includes('aftersales') || fileName.includes('parts')) return 'aftersales'
  if (fileName.includes('procurement') || fileName.includes('catalog') || fileName.includes('inventory')) return 'vehicle'
  if (fileName.includes('iam') || fileName.includes('permission')) return 'iam'
  if (fileName.includes('hr')) return 'hr'
  if (fileName.includes('analytics')) return 'analytics'
  if (fileName.includes('approval')) return 'approval'
  return 'general'
}

async function listMarkdown(dir) {
  const entries = await readdir(dir, { withFileTypes: true }).catch(() => [])
  return entries
    .filter((entry) => entry.isFile() && entry.name.endsWith('.md'))
    .map((entry) => entry.name)
    .sort(stableCompare)
}

async function buildHelpChunks() {
  const files = await listMarkdown(DOCS_HELP)
  const chunks = []
  const docs = []
  for (const file of files) {
    const raw = normalizeNewlines(await readFile(path.join(DOCS_HELP, file), 'utf8'))
    const title = (raw.match(/^#\s+(.+)$/m)?.[1] ?? file).trim()
    const docId = file.replace(/\.md$/, '')
    docs.push({ docId, title, module: moduleTagForFile(docId), source: 'help' })
    const sections = splitByHeading(raw, MAX_CHUNK_CHARS)
    sections.forEach((section, index) => {
      const chunkId = `${docId}#${index + 1}`
      const body = sanitizeForBusiness(section.body)
      if (!body) return
      chunks.push({
        id: chunkId,
        docId,
        docTitle: title,
        sectionId: `section-${index + 1}`,
        sectionTitle: section.title || title,
        module: moduleTagForFile(docId),
        source: 'help',
        priority: 3,
        content: body,
        keywords: extractKeywords(section.title || title, body),
      })
    })
  }
  return { chunks, docs }
}

async function buildSpecChunks() {
  const files = await listMarkdown(DOCS_SPECS)
  const chunks = []
  const docs = []
  for (const file of files) {
    if (file === 'ai-help-assistant.md') {
      continue
    }
    const raw = normalizeNewlines(await readFile(path.join(DOCS_SPECS, file), 'utf8'))
    const title = (raw.match(/^#\s+(.+)$/m)?.[1] ?? file).trim()
    const docId = file.replace(/\.md$/, '')
    docs.push({ docId, title, module: moduleTagForSpec(docId), source: 'spec' })
    const sections = splitByHeading(raw, SPEC_CHUNK_CHARS)
    for (const [index, section] of sections.entries()) {
      if (/^AC-\d+/.test(section.title) || /Given .*When .*Then|AC-\d/i.test(section.body)) {
        continue
      }
      const cleaned = sanitizeForBusiness(section.body)
      if (cleaned.length < 30) continue
      chunks.push({
        id: `${docId}#${index + 1}`,
        docId,
        docTitle: title,
        sectionId: `section-${index + 1}`,
        sectionTitle: section.title || title,
        module: moduleTagForSpec(docId),
        source: 'spec',
        priority: 2,
        content: cleaned,
        keywords: extractKeywords(section.title || title, cleaned),
      })
    }
  }
  return { chunks, docs }
}

function extractBulletItems(text) {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => /^[-*]\s+/.test(line))
    .map((line) => line.replace(/^[-*]\s+/, '').trim())
    .filter(Boolean)
}

async function buildUnsupportedItems() {
  const files = await listMarkdown(DOCS_SPECS)
  const items = []
  for (const file of files) {
    const raw = normalizeNewlines(await readFile(path.join(DOCS_SPECS, file), 'utf8'))
    const docTitle = (raw.match(/^#\s+(.+)$/m)?.[1] ?? file).trim()
    const lines = raw.split('\n')
    let currentHeading = ''
    let inNonGoals = false
    let buffer = []
    const flush = () => {
      if (!inNonGoals) return
      const bullets = extractBulletItems(buffer.join('\n'))
      for (const bullet of bullets) {
        const text = sanitizeForBusiness(bullet)
        if (text) {
          items.push({
            id: `${file.replace(/\.md$/, '')}-${items.length + 1}`,
            docTitle,
            module: moduleTagForSpec(file.replace(/\.md$/, '')),
            text,
            triggers: extractUnsupportedTriggers(text),
          })
        }
      }
      buffer = []
    }
    for (const line of lines) {
      if (/^#{1,4}\s+/.test(line)) {
        flush()
        currentHeading = line.replace(/^#{1,4}\s+/, '').trim()
        inNonGoals = /^(?:Non-?goals?|目标与非目标|非目标)/i.test(currentHeading)
          || /(?:一期不做|暂不支持范围)/.test(currentHeading)
        continue
      }
      if (inNonGoals) buffer.push(line)
    }
    flush()
  }
  // Curated, high-signal boundaries that appear outside non-goal headings.
  const curated = [
    {
      docTitle: '员工部门、考勤同步与绩效考核产品规格',
      module: 'hr',
      text: '当前人力模块只覆盖部门、员工档案、考勤同步与绩效考核，不支持薪酬发薪、提成金额发薪、社保公积金和个税核算。',
      triggers: ['工资', '发薪', '个税', '薪酬', '社保', '公积金', '算工资'],
    },
    {
      docTitle: '财务收款、对账与关账产品规格',
      module: 'finance',
      text: '系统不自动对接金蝶、用友等总账凭证，只提供凭证底稿导出供财务软件导入。',
      triggers: ['金蝶', '用友', '总账', '自动对接', '凭证'],
    },
    {
      docTitle: '整车销售产品规格',
      module: 'sales',
      text: '系统不包含二手车置换入库，也不支持客户在线征信查询。',
      triggers: ['二手车', '置换', '征信'],
    },
    {
      docTitle: 'ERP 帮助助手产品规格',
      module: 'assistant',
      text: '帮助助手不查询实时业务数据、不执行写操作或发起审批，也不覆盖平台运营端和移动端。',
      triggers: ['实时数据', '查订单', '帮我审批', '帮我建单'],
    },
  ]
  for (const item of curated) {
    if (!items.some((existing) => existing.text === item.text)) {
      items.push({
        id: `curated-${items.length + 1}`,
        ...item,
      })
    }
  }
  return items
}

function extractUnsupportedTriggers(text) {
  const candidates = [
    ['工资', '发薪', '个税', '薪酬', '社保', '公积金'],
    ['二手车', '置换'],
    ['金蝶', '用友', '总账'],
    ['实时业务数据', '写操作', '发起审批', '平台运营端', '移动端'],
    ['自动同步', '反向写回'],
    ['薪酬核算', '个税申报'],
    ['不提供', '不支持'],
  ]
  const triggers = new Set()
  for (const group of candidates) {
    for (const keyword of group) {
      if (text.includes(keyword)) triggers.add(keyword)
    }
  }
  if (triggers.size === 0) {
    triggers.add(text.slice(0, 8))
  }
  return [...triggers].sort(stableCompare)
}

async function buildGlossary() {
  const raw = normalizeNewlines(await readFile(GLOSSARY_PATH, 'utf8'))
  const terms = []
  const lines = raw.split('\n')
  for (const line of lines) {
    const match = /^\*\*(.+?)\s*\((.+?)\)\*\*:\s*$/.exec(line.trim())
    if (!match) continue
    const termId = match[1].trim()
    const english = match[2].trim()
    let description = ''
    const idx = lines.indexOf(line)
    for (let i = idx + 1; i < lines.length; i += 1) {
      const next = lines[i].trim()
      if (next.startsWith('**') && next.endsWith('**:')) break
      if (next.startsWith('#')) break
      if (next && !next.startsWith('_Avoid_')) {
        description = sanitizeForBusiness(next)
        break
      }
    }
    if (description) {
      terms.push({
        id: slugify(termId),
        term: termId,
        english,
        description,
        keywords: extractKeywords(termId, description),
      })
    }
  }
  terms.sort((a, b) => stableCompare(a.id, b.id))
  return terms
}

function parseRoleCondition(condition) {
  const roles = []
  const regex = /'([A-Z][A-Z_]+)'/g
  let match
  while ((match = regex.exec(condition)) !== null) {
    if (match[1] !== 'ALL_TENANT') roles.push(match[1])
  }
  return [...new Set(roles)].sort(stableCompare)
}

async function buildRoutes() {
  const routerFile = path.join(FRONTEND_SRC, 'router/index.ts')
  const layoutFile = path.join(FRONTEND_SRC, 'layouts/AdminLayout.vue')
  const routerText = await readFile(routerFile, 'utf8')
  const layoutText = await readFile(layoutFile, 'utf8')

  const routes = []
  const roleRegex = /path:\s*['"]([^'"]+)['"][\s\S]*?import\(['"]([^'"]+)['"]\)/g
  let match
  while ((match = roleRegex.exec(routerText)) !== null) {
    const routePath = match[1].startsWith('/') ? match[1] : `/${match[1]}`
    if (routePath.startsWith('/platform') || routePath === '/login' || routePath.includes(':')) continue
    const componentPath = match[2]
    const title = await resolvePageTitle(componentPath)
    routes.push({
      path: routePath,
      title,
      module: routePath.split('/').filter(Boolean)[0] ?? 'dashboard',
      roles: [],
      dynamic: false,
    })
  }

  const menuRegex =
    /\{\s*path:\s*['"]([^'"]+)['"],\s*label:\s*['"]([^'"]+)['"],\s*visible:\s*([^}]+?)\s*\}/g
  const roleGroups = [
    { text: layoutText, dynamicPaths: ['/analytics/operating'] },
  ]
  for (const group of roleGroups) {
    let menuMatch
    while ((menuMatch = menuRegex.exec(group.text)) !== null) {
      const menuPath = menuMatch[1].startsWith('/') ? menuMatch[1] : `/${menuMatch[1]}`
      if (menuPath.startsWith('/platform') || menuPath.includes(':')) continue
      const label = menuMatch[2].trim()
      const visibility = menuMatch[3]
      if (visibility.includes('true')) continue
      const roles = parseRoleCondition(visibility)
      const existing = routes.find((route) => route.path === menuPath)
      if (existing) {
        existing.title = label
        existing.roles = roles
      } else {
        routes.push({
          path: menuPath,
          title: label,
          module: menuPath.split('/').filter(Boolean)[0] ?? 'general',
          roles,
          dynamic: group.dynamicPaths.includes(menuPath),
        })
      }
    }
  }

  // Scoped menu arrays in AdminLayout (analyticsItems, hrItems, systemItems)
  const itemRegex = /label:\s*['"]([^'"]+)['"],\s*visible:\s*([^\n]+)/g
  let itemMatch
  while ((itemMatch = itemRegex.exec(layoutText)) !== null) {
    const label = itemMatch[1].trim()
    const roles = parseRoleCondition(itemMatch[2])
    if (roles.length === 0) continue
    const existing = routes.find((route) => route.title === label)
    if (existing && existing.roles.length === 0) {
      existing.roles = roles
    }
  }

  const analyticsRoute = routes.find((route) => route.path === '/analytics/operating')
  if (analyticsRoute) {
    analyticsRoute.roles = [
      'AFTERSALES_MANAGER',
      'GROUP_ADMIN',
      'GROUP_FINANCE',
      'REGION_MANAGER',
      'SALES_CONSULTANT',
      'SALES_MANAGER',
      'STORE_FINANCE',
      'STORE_GM',
      'WAREHOUSE_KEEPER',
    ]
  }
  const supportGrants = routes.find((route) => route.path === '/support-grants')
  if (supportGrants) supportGrants.roles = ['GROUP_ADMIN']
  const approvals = routes.find((route) => route.path === '/approvals')
  if (approvals) approvals.roles = []

  for (const route of routes) {
    if (route.path === '/dashboard' || route.path === '/approvals') {
      route.roles = []
      continue
    }
    if (route.roles.length === 0) {
      // Always-visible fallback routes that are safe for every authenticated tenant user.
      if (route.path === '/vehicle/transfers') {
        route.roles = [
          'GROUP_ADMIN',
          'STORE_GM',
          'SALES_MANAGER',
          'WAREHOUSE_KEEPER',
          'REGION_MANAGER',
          'GROUP_FINANCE',
        ]
      } else if (route.path === '/finance/periods') {
        route.roles = ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE']
      } else if (route.path === '/finance/cashier' || route.path === '/finance/refunds' || route.path === '/finance/invoices' || route.path === '/finance/payables') {
        route.roles = ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE', 'STORE_GM']
      } else if (route.path === '/finance/reconciliation') {
        route.roles = ['GROUP_ADMIN', 'GROUP_FINANCE', 'STORE_FINANCE']
      } else if (route.path === '/analytics/finance') {
        route.roles = ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE']
      } else if (route.path === '/system/audit-logs') {
        route.roles = ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE']
      } else if (route.path === '/iam/users') {
        route.roles = ['GROUP_ADMIN']
      } else if (route.path.startsWith('/hr/')) {
        route.roles = [
          'GROUP_ADMIN',
          'HR_ADMIN',
          'STORE_HR',
          'STORE_GM',
          'SALES_MANAGER',
          'AFTERSALES_MANAGER',
          'SALES_CONSULTANT',
          'SERVICE_ADVISOR',
          'TECHNICIAN',
          'WAREHOUSE_KEEPER',
        ]
      } else if (route.path.startsWith('/master/')) {
        route.roles = ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM']
      } else if (route.path.startsWith('/crm/')) {
        route.roles = ['GROUP_ADMIN', 'REGION_MANAGER', 'STORE_GM', 'SALES_MANAGER', 'SALES_CONSULTANT']
      } else if (route.path.startsWith('/aftersales/')) {
        route.roles = [
          'GROUP_ADMIN',
          'REGION_MANAGER',
          'STORE_GM',
          'SERVICE_ADVISOR',
          'AFTERSALES_MANAGER',
          'TECHNICIAN',
          'QC_INSPECTOR',
          'WAREHOUSE_KEEPER',
        ]
      } else if (route.path.startsWith('/sales-orders') || route.path.startsWith('/delivery')) {
        route.roles = [
          'GROUP_ADMIN',
          'GROUP_FINANCE',
          'REGION_MANAGER',
          'STORE_GM',
          'STORE_FINANCE',
          'SALES_MANAGER',
          'SALES_CONSULTANT',
        ]
      } else if (route.path === '/vehicles' || route.path === '/purchases') {
        route.roles = ['GROUP_ADMIN', 'STORE_GM', 'SALES_MANAGER', 'WAREHOUSE_KEEPER', 'REGION_MANAGER']
      }
    }
    route.roles = [...new Set(route.roles)].sort(stableCompare)
  }
  routes.sort((a, b) => stableCompare(a.path, b.path))
  return routes
}

async function resolvePageTitle(componentPath) {
  const resolved = path.resolve(path.dirname(path.join(FRONTEND_SRC, 'router/index.ts')), componentPath)
  const source = await readFile(resolved, 'utf8').catch(() => '')
  const heading = /<h[12][^>]*>([\s\S]*?)<\/h[12]>/.exec(source)
  if (heading) {
    const text = heading[1].replace(/<[^>]+>/g, '').replace(/\{\{[^}]+\}\}/g, '').replace(/\s+/g, ' ').trim()
    if (text) return text
  }
  const titleMatch = /defineOptions\(\{\s*name:\s*['"]([^'"]+)['"]/.exec(source)
  if (titleMatch) return titleMatch[1]
  const base = path.basename(resolved).replace(/\.vue$/, '')
  return base
}

function extractGuardsFromSource(source) {
  const messages = []
  const regex = /BizException\.(?:badRequest|conflict|forbidden)\(\s*"([^"]+)"\s*\)/g
  let match
  while ((match = regex.exec(source)) !== null) {
    messages.push(match[1])
  }
  return messages
}

function translateGuardMessage(message) {
  const mapping = [
    [/PDI must pass before delivery/i, '车辆尚未通过 PDI 售前检查，无法交车。', '交车', ['PDI', '交车']],
    [/Main contract and latest supplement must be signed/i, '主合同或最新补充协议未签署，无法交车。', '交车', ['合同', '补充协议', '交车']],
    [/Receivable is not fully paid/i, '仍有应收未全部结清，不能交车。', '交车', ['收款', '应收', '交车']],
    [/Finance approval document is required/i, '按揭订单缺少按揭批复文件。', '特批', ['按揭', '批复']],
    [/SPECIAL_DELIVERY approval is required/i, '按揭尾款未结清或合格证未到店，需先完成特批放车审批。', '特批', ['特批', '放车']],
    [/FINANCE_BALANCE approval is missing/i, '特批单未包含按揭尾款例外类型。', '特批', ['按揭尾款', '特批']],
    [/CERT_DEFERRED approval is missing/i, '特批单未包含先交车后补证例外类型。', '特批', ['合格证', '补证']],
    [/Check pdi/i, '车辆尚未通过 PDI 售前检查，无法交车。', '交车', ['PDI', '交车']],
    [/Current role cannot close accounting period/i, '当前角色不能关账，请由门店财务、集团财务主管或集团管理员操作。', '财务', ['关账', '财务']],
    [/Cannot close period with pending cashier confirmations/i, '当月还有待出纳确认的收款，不能关账。', '财务', ['关账', '出纳', '收款']],
    [/Cannot close period with OPEN reconciliation differences/i, '当月还有未处理的对账差异，不能关账。', '财务', ['关账', '对账', '差异']],
    [/Current role cannot reopen accounting period/i, '当前角色不能发起反关账，请由集团财务主管或集团管理员操作。', '财务', ['反关账', '关账', '财务']],
    [/Only CLOSED period can be reopened/i, '只有已关账的账期才能发起反关账。', '财务', ['反关账', '账期']],
    [/Reopen reason is required/i, '发起反关账必须填写原因。', '财务', ['反关账', '原因']],
    [/Store is not authorized for this part brand/i, '当前门店未获得该配件品牌授权。', '权限', ['品牌授权', '配件']],
    [/Current role cannot deliver a vehicle/i, '当前角色没有交车权限。', '交车', ['交车', '权限']],
    [/Order has no vehicle assigned/i, '订单尚未配车，不能交车。', '交车', ['配车', '交车']],
    [/Vehicle is busy/i, '车辆正在被其他操作占用，请稍后重试。', '库存', ['车辆', '忙碌']],
    [/Only DRAFT sales order can be signed/i, '只有草稿状态的订单才能发起签约。', '销售', ['签约', '订单']],
    [/Only PRE_ORDER sales order can allocate a vehicle/i, '只有期货订单才能配车。', '销售', ['期货', '配车']],
    [/Store is outside the current user's data scope/i, '当前门店不在你的数据范围内。', '权限', ['门店', '数据范围']],
    [/Current role cannot create a sales order/i, '当前角色不能创建销售订单。', '销售', ['销售订单', '权限']],
  ]
  for (const [pattern, answer, module, triggers] of mapping) {
    if (pattern.test(message)) {
      return { answer, module, triggers }
    }
  }
  return null
}

async function collectJavaFiles(dir) {
  const entries = await readdir(dir, { withFileTypes: true }).catch(() => [])
  const files = []
  for (const entry of entries) {
    if (entry.name === 'target' || entry.name === 'test') continue
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      files.push(...(await collectJavaFiles(full)))
    } else if (entry.name.endsWith('.java')) {
      files.push(full)
    }
  }
  return files
}

async function buildGuardRules() {
  const modules = await readdir(BACKEND_SRC, { withFileTypes: true })
  const rules = new Map()
  for (const module of modules) {
    if (!module.isDirectory() || !module.name.startsWith('erp-')) continue
    if (['erp-common', 'erp-infra', 'erp-bootstrap', 'erp-assistant'].includes(module.name)) continue
    const mainDir = path.join(BACKEND_SRC, module.name, 'src/main/java')
    const files = await collectJavaFiles(mainDir)
    for (const file of files) {
      const source = await readFile(file, 'utf8')
      for (const message of extractGuardsFromSource(source)) {
        const translated = translateGuardMessage(message)
        if (!translated) continue
        const key = translated.answer
        if (!rules.has(key)) {
          rules.set(key, {
            id: `guard-${rules.size + 1}`,
            module: translated.module,
            triggerText: message,
            answer: translated.answer,
            triggers: translated.triggers,
          })
        }
      }
    }
  }
  return [...rules.values()].sort((a, b) => stableCompare(a.id, b.id))
}

async function main() {
  const [help, spec, unsupported, glossary, routes, guards] = await Promise.all([
    buildHelpChunks(),
    buildSpecChunks(),
    buildUnsupportedItems(),
    buildGlossary(),
    buildRoutes(),
    buildGuardRules(),
  ])
  const chunks = [...help.chunks, ...spec.chunks].sort((a, b) => {
    if (a.priority !== b.priority) return b.priority - a.priority
    return stableCompare(a.id, b.id)
  })

  await rm(OUT_DIR, { recursive: true, force: true })
  await mkdir(OUT_DIR, { recursive: true })

  const manifestBase = {
    version: '1.0.0',
    generator: 'scripts/build-knowledge-bundle.mjs',
    chunkCount: chunks.length,
    helpDocCount: help.docs.length,
    specDocCount: spec.docs.length,
    routeCount: routes.length,
    glossaryCount: glossary.length,
    unsupportedCount: unsupported.length,
    guardCount: guards.length,
  }
  const artifacts = {
    'chunks.json': JSON.stringify(chunks, null, 2) + '\n',
    'routes.json': JSON.stringify(routes, null, 2) + '\n',
    'glossary.json': JSON.stringify(glossary, null, 2) + '\n',
    'unsupported.json': JSON.stringify(unsupported, null, 2) + '\n',
    'guards.json': JSON.stringify(guards, null, 2) + '\n',
  }
  for (const [name, content] of Object.entries(artifacts)) {
    await writeFile(path.join(OUT_DIR, name), content, 'utf8')
  }
  const hashes = {}
  for (const name of Object.keys(artifacts).sort(stableCompare)) {
    hashes[name] = sha256(artifacts[name])
  }
  const manifest = {
    ...manifestBase,
    files: Object.keys(artifacts).sort(stableCompare),
    sha256: hashes,
  }
  const manifestText = JSON.stringify(manifest, null, 2) + '\n'
  await writeFile(path.join(OUT_DIR, 'manifest.json'), manifestText, 'utf8')

  console.log(`KnowledgeBundle written to ${path.relative(ROOT, OUT_DIR)}`)
  console.log(`chunks=${chunks.length} helpDocs=${help.docs.length} routes=${routes.length} glossary=${glossary.length} unsupported=${unsupported.length} guards=${guards.length}`)
  console.log(`manifest.sha256=${sha256(manifestText)}`)
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
