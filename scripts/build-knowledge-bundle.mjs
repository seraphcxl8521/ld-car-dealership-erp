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
 * Output: backend/erp-assistant/src/main/resources/knowledge-bundle/knowledge-bundle.json.gz
 */
import { createHash } from 'node:crypto'
import { gzipSync } from 'node:zlib'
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
const REQUIRED_HELP_DOCS = [
  'vehicle-sales-and-delivery',
  'special-approval',
  'vehicle-procurement-and-transfer',
  'aftersales-workorder-and-parts',
  'finance-reconciliation-and-closing',
  'finance-invoices-payables-refunds',
  'iam-roles-and-store-switching',
  'master-data-customer-and-catalog',
  'crm-leads-care-and-roi',
  'analytics-operating-and-finance',
  'hr-org-attendance-and-performance',
  'approval-center-and-rules',
  'audit-and-vin-trace',
  'platform-tenants-plans-and-support',
  'help-assistant-and-knowledge',
  'agent-mcp-integration',
]
const REQUIRED_MODULES = [
  'sales', 'vehicle', 'aftersales', 'finance', 'iam', 'master', 'crm',
  'analytics', 'hr', 'approval', 'audit', 'platform', 'assistant', 'agent',
]
const REQUIRED_ROUTES = [
  '/', '/dashboard', '/vehicles', '/vehicle/transfers', '/purchases',
  '/sales-orders', '/approvals', '/finance/cashier', '/finance/payables',
  '/finance/invoices', '/finance/periods', '/finance/refunds', '/finance/reconciliation',
  '/iam/users', '/master/catalog', '/master/customers',
  '/crm/leads', '/crm/care-tasks', '/crm/appointments', '/crm/roi',
  '/aftersales/work-orders', '/aftersales/parts', '/aftersales/transfers',
  '/aftersales/stocktakes', '/aftersales/purchase-orders',
  '/analytics/operating', '/analytics/finance',
  '/hr/org', '/hr/attendance', '/hr/performance',
  '/system/audit-logs', '/support-grants', '/settings/agent-grants',
]
// /settings/agent-grants is a personal security page visible to every logged-in tenant role.
const AGENT_GRANTS_ROLES = [
  'AFTERSALES_MANAGER', 'GROUP_ADMIN', 'GROUP_FINANCE', 'HR_ADMIN', 'QC_INSPECTOR',
  'REGION_MANAGER', 'SALES_CONSULTANT', 'SALES_MANAGER', 'SERVICE_ADVISOR',
  'STORE_FINANCE', 'STORE_GM', 'STORE_HR', 'TECHNICIAN', 'WAREHOUSE_KEEPER',
]
const ALLOWED_LATIN_PUBLIC = [
  'PDI', 'VIN', 'FIFO', 'CRM', 'ERP', 'SKU', 'SPU', '4S', 'ROI', 'SOP', 'DMS',
  'HR', 'AI', 'CSV', 'PDF', 'API', 'ID', 'IP', 'UID', 'BOM', 'OSS', 'SaaS',
  'Excel', 'Redis', 'MySQL', 'JWT', 'HTTP', 'HTTPS', 'URL', 'JSON',
  'CPL', 'CAC', 'DIO', 'ECS', 'RDS', 'L0', 'L1', 'L2', 'L3',
  'OpenAI', 'DeepSeek', 'Qwen', 'vLLM', 'OneAPI', 'Java', 'Maven', 'Spring',
  'MyBatis', 'Flyway', 'Vue', 'ECharts', 'Playwright', 'Element', 'Kingdee',
  'Yonyou', 'Mock', 'Token', 'PC', 'PDA', 'APP', 'MCP', 'OAuth', 'PII',
]
const GLOSSARY_HEADINGS = new Map([
  ['用户运营与销售协同（CRM）', 'crm'],
  ['组织角色与作业边界', 'iam'],
  ['库存、交付与财务风控', 'vehicle'],
  ['数据分析（经营与财务分析）', 'analytics'],
  ['人力组织、考勤与绩效（HR）', 'hr'],
  ['全链路操作审计与追溯（Audit）', 'audit'],
  ['ERP 帮助助手（Assistant）', 'assistant'],
])
const HELP_MODULE_PREFIXES = [
  ['vehicle-sales', 'sales'],
  ['special-approval', 'approval'],
  ['approval-center', 'approval'],
  ['vehicle-procurement', 'vehicle'],
  ['aftersales', 'aftersales'],
  ['finance', 'finance'],
  ['iam', 'iam'],
  ['master', 'master'],
  ['crm', 'crm'],
  ['analytics', 'analytics'],
  ['hr', 'hr'],
  ['audit', 'audit'],
  ['platform', 'platform'],
  ['help-assistant', 'assistant'],
  ['assistant', 'assistant'],
  ['agent-mcp', 'agent'],
]

const TECHNICAL_TOKENS = [
  /\b[a-z]{2,5}_[a-z0-9_]{2,}\b/gi,
  /\b[A-Z][a-z0-9]+(?:[A-Z][a-z0-9]+){1,}\b/g,
  /\b(?:SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP)\b[\s\S]*?(?:;|$)/gi,
  /\b(?:GET|POST|PUT|PATCH|DELETE)\s+\/api\/[A-Za-z0-9_\-/{}:.]+/g,
  /`\/api\/[A-Za-z0-9_\-/{}:.]+`/g,
  /`(?:classpath:|jdbc:)[^`]+`/g,
]

const ALLOWED_LATIN = new Set(ALLOWED_LATIN_PUBLIC.map((token) => token.toUpperCase()))

const ENGLISH_REPLACEMENTS = [
  [/\bNon-?goals?\b/gi, '非目标'],
  [/\bGoals\b/g, '目标'],
  [/\bApproved\b/g, '已批准'],
  [/\bDraft\b/g, '草稿'],
  [/\bPhase\s*3B-?2\b/gi, '第三阶段二批'],
  [/\bPhase\s*3B-?1\b/gi, '第三阶段一批'],
  [/\bPhase\b/g, '阶段'],
  [/\bTab\b/g, '标签页'],
  [/\bDemo\b/g, '演示'],
  [/\bAgent\b/g, '智能体'],
  [/\bBrand\b/g, '品牌'],
  [/\bFacade\b/g, '门面'],
  [/\bDiff\b/g, '差异'],
  [/\bAppend-only\b/gi, '只追加'],
  [/\bfail-closed\b/gi, '默认拒绝'],
  [/\be-?sign\b/gi, '电子签'],
  [/\bToken\b/g, '令牌'],
  [/\bnull\b/gi, '空值'],
  [/\btrue\b/gi, '是'],
  [/\bfalse\b/gi, '否'],
  [/\bGoals\b/gi, '目标'],
  [/\bNon-?goals?\b/gi, '非目标'],
  [/\bOperating\b/gi, '经营'],
  [/\bFinancial\b/gi, '财务'],
  [/\bAnalytics\b/gi, '分析'],
  [/\bInventory\b/gi, '库存'],
  [/\bCatalog\b/gi, '目录'],
  [/\bSales\b/gi, '销售'],
  [/\bProcurement\b/gi, '采购'],
  [/\bInbound\b/gi, '入库'],
  [/\bReconciliation\b/gi, '对账'],
  [/\bAttendance\b/gi, '考勤'],
  [/\bPerformance\b/gi, '绩效'],
  [/\bPermissions?\b/gi, '权限'],
  [/\bAudit\b/gi, '审计'],
  [/\bAssistant\b/gi, '助手'],
  [/\bDeliverVehicle\b/g, '交车放行'],
  [/\bYYYY-MM\b/g, '年-月'],
  [/\bYYYY-MM-DD\b/g, '年-月-日'],
  [/\bH\/A\/B\/C\b/g, '高、中高、中、低'],
  [/\bA\/B\/C\b/g, '高、中、低'],
]

function findDisallowedLatin(text) {
  const found = new Set()
  for (const token of text.match(/[A-Za-z][A-Za-z0-9-]{0,}/g) ?? []) {
    if (!ALLOWED_LATIN.has(token.toUpperCase())) {
      found.add(token)
    }
  }
  return [...found].sort(stableCompare)
}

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
  output = output.replace(/^>.*$/gm, '')
  output = output.replace(/^#{1,6}\s+/gm, '')
  output = output.replace(/^[ \t]*\|?[ \t:|-]+\|[ \t:|-]*$/gm, '')
  output = output.replace(/\|/g, ' ')
  output = output.replace(/!\[[^\]]*\]\([^)]*\)/g, '')
  output = output.replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
  output = output.replace(/`([^`]+)`/g, (_, inner) =>
    /[\u4e00-\u9fa5]{2,}/.test(inner) ? inner : ' ')
  output = output.replace(/([A-Za-z0-9])[（(]([^）)\n]{1,40})[）)]/g, (_, prefix, inner) => {
    if (/[\u4e00-\u9fa5]{2,}/.test(inner)) return `${prefix}（${inner}）`
    return prefix
  })
  output = output.replace(/[（(][^）)\n]{0,60}[）)]/g, (group) => {
    if (/[\u4e00-\u9fa5]{2,}/.test(group) && !/`/.test(group)) return group
    return ''
  })
  output = output.replace(/\b[a-z]+(?:[A-Z][a-z0-9]+)+\b/g, ' ')
  output = output.replace(/\berp-[a-z0-9-]+\b/gi, ' ')
  for (const [pattern, replacement] of ENGLISH_REPLACEMENTS) {
    output = output.replace(pattern, replacement)
  }
  output = output.replace(/[A-Za-z][A-Za-z0-9'-]*/g, (token) =>
    ALLOWED_LATIN.has(token.toUpperCase()) ? token : ' ')
  output = output.replace(/\bH\s*\/\s*A\s*\/\s*B\s*\/\s*C\b/g, '高、中高、中、低')
  output = output.replace(/\bA\s*\/\s*B\s*\/\s*C\b/g, '高、中、低')
  for (const pattern of TECHNICAL_TOKENS) {
    output = output.replace(pattern, ' ')
  }
  output = output.replace(/\b[A-Z][A-Z0-9_]{2,}\b/g, (token) =>
    ALLOWED_LATIN.has(token.toUpperCase()) ? token : ' ')
  output = output.replace(/`/g, '')
  output = output.replace(/[*_~]{1,3}/g, '')
  output = output.replace(/[（(][^\u4e00-\u9fa5\n]{0,8}[）)]/g, '')
  output = output.replace(/[（(]\s*[）)]/g, '')
  output = output.replace(/([，、；：])\s*([，。；：])/g, '$2')
  output = output.replace(/([（(])\s*([，。；：、\/])/g, '$1')
  output = output.replace(/([，。；：、\/])\s*([）)])/g, '$2')
  output = output.replace(/[，、；：]{2,}/g, (match) => match[0])
  output = output.replace(/^[ \t]*[-*][ \t]*[，。；：、\/` ]*$/gm, '')
  output = output.replace(/[ \t]+/g, ' ')
  output = output.replace(/ \.(?:md|java|vue|json)\b/g, ' ')
  output = output
    .split('\n')
    .filter((line) => {
      const cjk = (line.match(/[\u4e00-\u9fa5]/g) ?? []).length
      return cjk >= 4 || /[0-9]/.test(line) || /^#{1,6}\s/.test(line)
    })
    .join('\n')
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
      if (level === 1 || level === 2 || level === 3) {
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


function moduleTagForFile(fileName) {
  const matched = HELP_MODULE_PREFIXES.find(([prefix]) => fileName.startsWith(prefix))
  if (!matched) {
    throw new Error(`Unmapped help document module: ${fileName}`)
  }
  return matched[1]
}

function moduleTagForSpec(fileName) {
  if (fileName.includes('sale') || fileName.includes('delivery')) return 'sales'
  if (fileName.includes('finance') || fileName.includes('reconcil')) return 'finance'
  if (fileName.includes('aftersales') || fileName.includes('parts')) return 'aftersales'
  if (fileName.includes('procurement') || fileName.includes('inventory')) return 'vehicle'
  if (fileName.includes('catalog')) return 'master'
  if (fileName.includes('iam') || fileName.includes('permission')) return 'iam'
  if (fileName.includes('hr')) return 'hr'
  if (fileName.includes('analytics')) return 'analytics'
  if (fileName.includes('approval')) return 'approval'
  if (fileName.includes('audit')) return 'audit'
  return 'general'
}

function specStatus(raw) {
  const match = /^- 状态：(.+)$/m.exec(raw)
  return match ? match[1].trim() : ''
}

function isApprovedSpec(raw) {
  return specStatus(raw).startsWith('Approved')
}

function isDeprioritizedSpecSection(title) {
  return /成功指标|开放问题|验收标准|依赖、风险|目标与非目标|背景、问题|目标用户|Goals|规划|尚未实现/.test(title)
}

function stripPlannedContent(text) {
  return normalizeNewlines(text)
    .split('\n')
    .filter((line) => !/(二期|尚未实现|规划)/.test(line))
    .join('\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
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
    const title = sanitizeForBusiness((raw.match(/^#\s+(.+)$/m)?.[1] ?? file).trim())
    const docId = file.replace(/\.md$/, '')
    docs.push({ docId, title, module: moduleTagForFile(docId), source: 'help' })
    const sections = splitByHeading(raw, MAX_CHUNK_CHARS)
    sections.forEach((section, index) => {
      const chunkId = `${docId}#${index + 1}`
      const body = sanitizeForBusiness(section.body)
      if (!body) return
      const sectionTitle = sanitizeForBusiness(section.title || title)
      chunks.push({
        id: chunkId,
        docId,
        docTitle: title,
        sectionId: `section-${index + 1}`,
        sectionTitle,
        module: moduleTagForFile(docId),
        source: 'help',
        priority: 3,
        content: body,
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
    if (file === 'index.md') {
      continue
    }
    const raw = normalizeNewlines(await readFile(path.join(DOCS_SPECS, file), 'utf8'))
    if (!isApprovedSpec(raw)) {
      continue
    }
    const title = sanitizeForBusiness((raw.match(/^#\s+(.+)$/m)?.[1] ?? file).trim())
    const docId = file.replace(/\.md$/, '')
    docs.push({ docId, title, module: moduleTagForSpec(docId), source: 'spec' })
    const sections = splitByHeading(raw, SPEC_CHUNK_CHARS)
    for (const [index, section] of sections.entries()) {
      if (index === 0 && /状态：|最近更新：|关联文档：/.test(section.body)) continue
      if (isDeprioritizedSpecSection(section.title) || /^AC-\d+/.test(section.title) || /Given .*When .*Then|AC-\d/i.test(section.body)) {
        continue
      }
      const cleaned = sanitizeForBusiness(stripPlannedContent(section.body))
      if (cleaned.length < 30) continue
      const sectionTitle = sanitizeForBusiness(section.title || title)
      chunks.push({
        id: `${docId}#${index + 1}`,
        docId,
        docTitle: title,
        sectionId: `section-${index + 1}`,
        sectionTitle,
        module: moduleTagForSpec(docId),
        source: 'spec',
        priority: 2,
        content: cleaned,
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
    if (file === 'index.md') continue
    const raw = normalizeNewlines(await readFile(path.join(DOCS_SPECS, file), 'utf8'))
    if (!isApprovedSpec(raw)) continue
    const docTitle = (raw.match(/^#\s+(.+)$/m)?.[1] ?? file).trim()
    const lines = raw.split('\n')
    let currentHeading = ''
    let inNonGoals = false
    let buffer = []
    const flush = () => {
      if (!inNonGoals) return
      const bullets = extractBulletItems(buffer.join('\n'))
      for (const bullet of bullets) {
        if (/二期规划|二期扩展|二期按需|尚未实现/.test(bullet)) continue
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
  for (let index = 0; index < lines.length; index += 1) {
    const line = lines[index]
    const match = /^\*\*(.+?)\s*\((.+?)\)\*\*:\s*$/.exec(line.trim())
    if (!match) continue
    const termId = match[1].trim()
    const english = match[2].trim()
    let description = ''
    for (let i = index + 1; i < lines.length; i += 1) {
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
  const menuFile = path.join(FRONTEND_SRC, 'utils/menu.ts')
  const routerText = await readFile(routerFile, 'utf8')
  const menuText = await readFile(menuFile, 'utf8')

  const routes = []
  routes.push({
    path: '/',
    title: '工作台',
    module: 'dashboard',
    roles: [],
    dynamic: false,
  })
  // Top-level full-screen routes such as /oauth/consent are intentionally excluded from tenant route cards.
  const tenantBlock = /component:\s*AdminLayout,[\s\S]*?children:\s*\[([\s\S]*?)\n\s*\]\s*,?\s*\n\s*\}/.exec(routerText)
  if (!tenantBlock) {
    throw new Error('Cannot locate AdminLayout children in frontend router')
  }
  const routeRegex = /\{\s*path:\s*['"]([^'"]+)['"],\s*component:\s*\(\)\s*=>\s*import\(['"]([^'"]+)['"]\)\s*\}/g
  let match
  while ((match = routeRegex.exec(tenantBlock[1])) !== null) {
    const rawPath = match[1]
    if (!rawPath || rawPath.includes(':')) continue
    const routePath = rawPath.startsWith('/') ? rawPath : `/${rawPath}`
    const componentPath = match[2]
    if (componentPath.startsWith('../views/platform/')) continue
    const title = await resolvePageTitle(componentPath)
    routes.push({
      path: routePath,
      title,
      module: routeModule(routePath),
      roles: [],
      dynamic: false,
    })
  }

  const menuLeaves = parseMenuLeaves(menuText)
  for (const leaf of menuLeaves) {
    const menuPath = leaf.path === 'analyticsMenuPath'
      ? '/analytics/operating'
      : leaf.path.startsWith('/') ? leaf.path : `/${leaf.path}`
    if (menuPath.startsWith('/platform') || menuPath.includes(':')) continue
    const existing = routes.find((route) => route.path === menuPath)
    if (existing) {
      existing.title = leaf.label
      existing.roles = leaf.roles
      existing.dynamic = leaf.dynamic
    } else {
      routes.push({
        path: menuPath,
        title: leaf.label,
        module: routeModule(menuPath),
        roles: leaf.roles,
        dynamic: leaf.dynamic,
      })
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

  const agentGrantsRoute = routes.find((route) => route.path === '/settings/agent-grants')
  if (agentGrantsRoute) {
    agentGrantsRoute.roles = [...AGENT_GRANTS_ROLES].sort(stableCompare)
  }

  for (const route of routes) {
    if (['/', '/dashboard', '/approvals', '/vehicles'].includes(route.path)) {
      route.roles = []
      continue
    }
    if (route.roles.length === 0) {
      throw new Error(`Route missing explicit role list: ${route.path}`)
    }
    route.roles = [...new Set(route.roles)].sort(stableCompare)
  }
  const seen = new Map()
  const deduped = []
  for (const route of routes) {
    if (seen.has(route.path)) {
      throw new Error(`Duplicate tenant route: ${route.path}`)
    }
    seen.set(route.path, route)
    deduped.push(route)
  }
  deduped.sort((a, b) => stableCompare(a.path, b.path))
  return deduped
}

function parseMenuLeaves(menuText) {
  const constantExpressions = new Map()
  const constantRegex = /const\s+([A-Z][A-Z0-9_]*)\s*=\s*\[([^\]]*)\]/g
  let constantMatch
  while ((constantMatch = constantRegex.exec(menuText)) !== null) {
    constantExpressions.set(constantMatch[1], constantMatch[2])
  }
  const resolveConstants = (expression, seen = new Set()) => {
    const roles = parseRoleCondition(expression)
    for (const spread of expression.matchAll(/\.\.\.([A-Z][A-Z0-9_]*)/g)) {
      if (seen.has(spread[1])) continue
      seen.add(spread[1])
      roles.push(...resolveConstants(constantExpressions.get(spread[1]) ?? '', seen))
    }
    return roles
  }

  const leaves = []
  const objectRegex = /\{([^{}]*)\}/g
  let objectMatch
  while ((objectMatch = objectRegex.exec(menuText)) !== null) {
    const block = objectMatch[1]
    const pathMatch = /path:\s*(['"])([^'"]+)\1|path:\s*(analyticsMenuPath)/.exec(block)
    const labelMatch = /label:\s*['"]([^'"]+)['"]/.exec(block)
    if (!pathMatch || !labelMatch) continue
    const rawPath = pathMatch[2] ?? pathMatch[3]
    const roleMatch = /roles:\s*(\[[^\]]*\]|[A-Z][A-Z0-9_]*)/.exec(block)
    const roleExpression = roleMatch?.[1]?.trim() ?? '[]'
    const roles = roleExpression.startsWith('[')
      ? resolveConstants(roleExpression)
      : resolveConstants(constantExpressions.get(roleExpression) ?? '')
    leaves.push({
      path: rawPath,
      label: labelMatch[1].trim(),
      roles: [...new Set(roles)].sort(stableCompare),
      dynamic: rawPath === 'analyticsMenuPath',
    })
  }
  return leaves
}

function routeModule(routePath) {
  if (routePath === '/') return 'dashboard'
  const first = routePath.split('/').filter(Boolean)[0] ?? 'dashboard'
  if (first === 'vehicles' || first === 'vehicle' || first === 'purchases') return 'vehicle'
  if (first === 'sales-orders' || first === 'delivery') return 'sales'
  if (first === 'approvals') return 'approval'
  if (first === 'system') return 'audit'
  if (first === 'support-grants') return 'platform'
  if (routePath === '/settings/agent-grants') return 'agent'
  return first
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

const GUARD_RULES = [
  // 交车与销售
  [/PDI must pass before delivery/i, '车辆尚未通过 PDI 售前检查，无法交车。', 'sales', ['PDI', '交车']],
  [/Main contract and latest supplement must be signed/i, '主合同或最新补充协议未签署，无法交车。', 'sales', ['合同', '补充协议', '交车']],
  [/Receivable is not fully paid/i, '仍有应收未全部结清，不能交车。', 'sales', ['收款', '应收', '交车']],
  [/Down payment and fees must be PAID before delivery/i, '按揭订单的首付款和费用尚未全部结清，不能交车。', 'sales', ['按揭', '首付', '交车']],
  [/Finance approval document is required/i, '按揭订单缺少按揭批复文件。', 'sales', ['按揭', '批复']],
  [/SPECIAL_DELIVERY approval is required/i, '按揭尾款未结清或合格证未到店，需先完成特批放车审批。', 'sales', ['特批', '放车']],
  [/FINANCE_BALANCE approval is missing/i, '特批单未包含按揭尾款例外类型。', 'sales', ['按揭尾款', '特批']],
  [/CERT_DEFERRED approval is missing/i, '特批单未包含先交车后补证例外类型。', 'sales', ['合格证', '补证']],
  [/Check pdi/i, '车辆尚未通过 PDI 售前检查，无法交车。', 'sales', ['PDI', '交车']],
  [/Current role cannot deliver a vehicle/i, '当前角色没有交车权限，请由销售顾问、门店财务或集团管理员操作。', 'sales', ['交车', '权限']],
  [/Order has no vehicle assigned/i, '订单尚未配车，不能交车。', 'sales', ['配车', '交车']],
  [/Order is not ready for delivery/i, '订单当前状态不允许交车，请先完成签约、收款和审批。', 'sales', ['订单状态', '交车']],
  [/Vehicle is busy/i, '车辆正在被其他操作占用，请稍后重试。', 'vehicle', ['车辆', '忙碌']],
  [/Vehicle is not available for sale/i, '车辆已被锁定或已交付，不能用于新订单。', 'vehicle', ['车辆', '锁车']],
  [/Vehicle is locked because of transport damage/i, '车辆因运输质损处于隔离状态，不能销售或调拨。', 'vehicle', ['质损', '隔离']],
  [/Current role cannot create a sales order/i, '当前角色不能创建销售订单，请由销售顾问或展厅经理操作。', 'sales', ['销售订单', '权限']],
  [/Only DRAFT sales order can be signed/i, '只有草稿状态的订单才能发起签约。', 'sales', ['签约', '订单']],
  [/Only PRE_ORDER sales order can allocate a vehicle/i, '只有期货订单才能配车。', 'sales', ['期货', '配车']],
  [/Sales order already has a vehicle assigned/i, '订单已经配过车辆，不能重复配车。', 'sales', ['配车', '订单']],
  [/Current role cannot change sales order price/i, '当前角色不能调整销售订单价格。', 'sales', ['改价', '权限']],
  [/New sale price must differ from the current price/i, '新成交价与当前价格相同，无需改价。', 'sales', ['改价', '成交价']],
  [/Received amount exceeds the new sale price/i, '已收金额超过新成交价，不能把价格改到已收金额以下。', 'sales', ['改价', '已收']],
  [/Sales order cannot change price in /i, '订单当前状态不允许改价，已交车订单需走退订退款。', 'sales', ['改价', '订单状态']],
  [/Current role cannot request cancellation/i, '当前角色不能发起退订。', 'sales', ['退订', '权限']],
  [/penaltyCents cannot exceed paid amount/i, '违约金不能超过客户已支付金额。', 'sales', ['退订', '违约金']],
  [/Requested exception types do not match current order exceptions/i, '申请的特批类型与订单当前缺口不一致，请刷新订单后重新申请。', 'sales', ['特批', '例外类型']],
  [/Current role cannot sign a sales order/i, '当前角色不能签署销售订单。', 'sales', ['签约', '权限']],
  // 整车采购、调拨、盘点
  [/Current role cannot create a vehicle purchase order/i, '当前角色不能创建整车采购单，请由库管、门店总经理或集团管理员操作。', 'vehicle', ['采购', '权限']],
  [/Purchase order must be DRAFT before submission/i, '只有草稿状态的采购单才能提交。', 'vehicle', ['采购', '状态']],
  [/Purchase order must be APPROVED before receiving/i, '采购单尚未审批通过，不能收货入库。', 'vehicle', ['采购', '收货']],
  [/Current role cannot receive vehicle purchases/i, '当前角色不能确认整车采购收货。', 'vehicle', ['采购', '收货', '权限']],
  [/VIN already exists/i, '该 VIN 已存在，不能重复入库。', 'vehicle', ['VIN', '入库']],
  [/Vehicle is not in the current store/i, '车辆不属于当前门店，请切换门店或确认 VIN。', 'vehicle', ['门店', '车辆']],
  [/Current role cannot update PDI/i, '当前角色不能登记 PDI 结果。', 'vehicle', ['PDI', '权限']],
  [/Current role cannot update vehicle damage status/i, '当前角色不能变更车辆质损状态。', 'vehicle', ['质损', '权限']],
  [/Only DAMAGED_LOCKED vehicle can be marked REPAIRED/i, '只有质损隔离中的车辆才能登记修复解禁。', 'vehicle', ['质损', '修复']],
  [/Current role cannot update certificate/i, '当前角色不能登记合格证状态。', 'vehicle', ['合格证', '权限']],
  [/Certificate must be IN_STORE or REDEEMED before handover/i, '合格证在店或已赎回后才能登记移交给车主。', 'vehicle', ['合格证', '移交']],
  [/Current role cannot perform vehicle stocktake/i, '当前角色不能执行整车盘点。', 'vehicle', ['盘点', '权限']],
  [/Current role cannot create vehicle transfers/i, '当前角色不能创建整车调拨单。', 'vehicle', ['调拨', '权限']],
  [/Transfer order must be APPROVED before shipping/i, '整车调拨单审批通过后才能发车。', 'vehicle', ['调拨', '发车']],
  [/Transfer order must be SHIPPED before receiving/i, '调出方尚未发车，调入方不能收货。', 'vehicle', ['调拨', '收货']],
  [/Vehicle is not available for transfer/i, '车辆当前状态不允许调拨，请确认车辆在库且未被锁定。', 'vehicle', ['调拨', '状态']],
  [/Only the from-store can ship this transfer/i, '只有调出方门店可以发车。', 'vehicle', ['调拨', '门店']],
  [/Only the to-store can receive this transfer/i, '只有调入方门店可以收货。', 'vehicle', ['调拨', '门店']],
  // 售后工单与配件
  [/Please complete the after-sales authorization e-sign first/i, '主委托书尚未签署，不能派工或领料。', 'aftersales', ['委托书', '派工']],
  [/Current role cannot issue parts/i, '当前角色不能发料，请由库管操作。', 'aftersales', ['领料', '权限']],
  [/Current role cannot return parts/i, '当前角色不能退料。', 'aftersales', ['退料', '权限']],
  [/Parts can only be issued for DISPATCHED or IN_REPAIR work orders/i, '只有已派工或维修中的工单才能领料。', 'aftersales', ['领料', '工单状态']],
  [/Addendum parts require customer confirmation before issue/i, '增项配件尚未经客户确认，不能发料。', 'aftersales', ['增项', '客户确认']],
  [/Issue quantity exceeds requested quantity/i, '发料数量超过工单申请数量。', 'aftersales', ['领料', '数量']],
  [/Insufficient part stock for SKU/i, '该配件库存不足，请先采购或发起调拨。', 'aftersales', ['库存不足', '配件']],
  [/Stock is frozen for stocktake/i, '库存正在盘点冻结中，暂不能领料或调拨。', 'aftersales', ['盘点', '冻结']],
  [/Insufficient FIFO batch quantity/i, '先进先出批次可用数量不足，不能产生负库存。', 'aftersales', ['FIFO', '库存']],
  [/Parts can only be returned before settlement/i, '工单结算后不能再退料，需走反结算流程。', 'aftersales', ['退料', '结算']],
  [/Store is not authorized for this part brand/i, '当前门店未获得该配件品牌授权。', 'iam', ['品牌授权', '配件']],
  [/Current role cannot create a work order/i, '当前角色不能创建售后工单。', 'aftersales', ['工单', '权限']],
  [/Appointment is not CONFIRMED/i, '只有已确认的预约才能改约、到店、取消或转接车。', 'aftersales', ['预约', '状态']],
  [/Only SETTLED or CLOSED work orders can request reversal/i, '只有已结算或已关账的工单才能申请反结算。', 'aftersales', ['反结算', '工单状态']],
  [/Customer self-pay receivable must be fully paid before reversal/i, '客户自费应收未结清，不能发起反结算。', 'aftersales', ['反结算', '应收']],
  [/A reversal request is already pending/i, '该工单已有待处理的反结算申请，请勿重复提交。', 'aftersales', ['反结算', '重复']],
  [/Discount exceeds subtotal/i, '折让金额不能超过可折让金额。', 'aftersales', ['折让', '金额']],
  [/Work order must be ESTIMATED before dispatch/i, '工单需先提交报价进入已估价状态才能派工。', 'aftersales', ['派工', '报价']],
  [/Work order must be IN_REPAIR before QC/i, '只有维修中的工单才能提交质检。', 'aftersales', ['质检', '状态']],
  [/All labor lines must be completed before QC/i, '仍有工时项目未完工，不能提交质检。', 'aftersales', ['质检', '完工']],
  [/Pending addenda must be confirmed before QC/i, '还有待客户确认的增项，确认后才能质检。', 'aftersales', ['增项', '质检']],
  [/QC inspector cannot be the same person as the technician/i, '质检员不能与维修技师是同一人。', 'aftersales', ['质检', '角色']],
  [/Work order must be QC_PASSED before settlement/i, '工单质检通过后才能拆单结算。', 'aftersales', ['结算', '质检']],
  [/Discount approval must be approved before settlement/i, '折让审批尚未通过，不能结算。', 'aftersales', ['折让', '结算']],
  [/Work order must be SETTLED before release/i, '工单完成结算后才能放行离厂。', 'aftersales', ['放行', '结算']],
  [/Insurance loss assessment \/ warranty claim document is required before release/i, '索赔或保险工单需先上传定损/索赔凭证才能放行。', 'aftersales', ['索赔', '放行']],
  [/Settled or closed work orders are read-only/i, '已结算或已关账的工单为只读，如需修改请走反结算。', 'aftersales', ['反结算', '工单状态']],
  [/Only DRAFT or APPROVED transfer can be cancelled/i, '只有草稿或已审批的调拨单才能取消。', 'aftersales', ['调拨', '取消']],
  [/Transfer order must be APPROVED before shipping/i, '配件调拨单审批通过后才能发货。', 'aftersales', ['调拨', '发货']],
  [/Transfer order must be SHIPPED before receiving/i, '调出方尚未发货，调入方不能收货。', 'aftersales', ['调拨', '收货']],
  [/Purchase order must be DRAFT before submission/i, '只有草稿状态的配件采购单才能提交。', 'aftersales', ['采购', '状态']],
  [/Purchase order is not ready for receiving/i, '配件采购单尚未审批通过，不能收货。', 'aftersales', ['采购', '收货']],
  [/Only the initiating store or GROUP_ADMIN can cancel/i, '只有发起门店或集团管理员可以取消采购单。', 'aftersales', ['采购', '取消']],
  [/Purchase return exceeds unpaid payable balance/i, '采购退货金额超过应付未付余额。', 'aftersales', ['退货', '应付']],
  [/Only GROUP_ADMIN can create a group central purchase/i, '只有集团管理员可以创建集团集采单。', 'aftersales', ['集采', '权限']],
  // 财务
  [/Current role cannot close accounting period/i, '当前角色不能关账，请由门店财务、集团财务主管或集团管理员操作。', 'finance', ['关账', '财务']],
  [/Cannot close period with pending cashier confirmations/i, '当月还有待出纳确认的收款，不能关账。', 'finance', ['关账', '出纳', '收款']],
  [/Cannot close period with OPEN reconciliation differences/i, '当月还有未处理的对账差异，不能关账。', 'finance', ['关账', '对账', '差异']],
  [/Current role cannot reopen accounting period/i, '当前角色不能发起反关账，请由集团财务主管或集团管理员操作。', 'finance', ['反关账', '关账', '财务']],
  [/Only CLOSED period can be reopened/i, '只有已关账的账期才能发起反关账。', 'finance', ['反关账', '账期']],
  [/Reopen reason is required/i, '发起反关账必须填写原因。', 'finance', ['反关账', '原因']],
  [/Accounting period is closed/i, '当前账期已关闭，相关记账动作被拦截；需先发起反关账审批。', 'finance', ['账期', '关账']],
  [/Current role cannot review cashier payments/i, '当前角色不能复核收款，请由门店财务或集团管理员操作。', 'finance', ['出纳复核', '权限']],
  [/Current role cannot record payable payments/i, '当前角色不能登记应付付款。', 'finance', ['应付', '付款', '权限']],
  [/Payable is not open for payment/i, '应付单当前状态不允许付款。', 'finance', ['应付', '状态']],
  [/Payment amount exceeds outstanding payable/i, '付款金额超过应付未付余额。', 'finance', ['应付', '付款']],
  [/Current role cannot run reconciliation/i, '当前角色不能执行日终对账。', 'finance', ['对账', '权限']],
  [/Current role cannot resolve reconciliation diffs/i, '当前角色不能处理对账差异。', 'finance', ['对账差异', '权限']],
  [/Only CHANNEL_ONLY long payment can be supplemented/i, '只有渠道有、本地无的长款差异才能补单。', 'finance', ['对账', '补单']],
  [/Current role cannot manage invoices/i, '当前角色不能管理发票。', 'finance', ['发票', '权限']],
  [/An ISSUED invoice already exists for this business document/i, '该业务单据已开具过有效发票，不能重复开票。', 'finance', ['发票', '重复']],
  [/Only an ISSUED output invoice can be red-flushed/i, '只有已开具的销项发票才能红冲。', 'finance', ['发票', '红冲']],
  [/Only an ISSUED output invoice can be voided/i, '只有已开具的销项发票才能作废。', 'finance', ['发票', '作废']],
  [/Only a RED_DASHED or VOIDED invoice can be reissued/i, '只有已红冲或已作废的发票才能重开。', 'finance', ['发票', '重开']],
  [/Red-flush reason is required/i, '红冲发票必须填写原因。', 'finance', ['发票', '红冲']],
  [/Void reason is required/i, '作废发票必须填写原因。', 'finance', ['发票', '作废']],
  [/Invoice number already exists/i, '发票号码已存在，请核对进项发票信息。', 'finance', ['发票', '重复']],
  [/Refund order must be APPROVED before disbursement/i, '退款单审批通过后才能放款。', 'finance', ['退款', '放款']],
  [/Refund order is not waiting for review/i, '退款单当前状态不在待复核。', 'finance', ['退款', '复核']],
  [/This refund requires approval workflow/i, '该退款需先走审批流程，审批通过后再复核放款。', 'finance', ['退款', '审批']],
  [/Refund amount exceeds received amount/i, '退款金额超过已收金额。', 'finance', ['退款', '金额']],
  [/Current role cannot export finance vouchers/i, '当前角色不能导出凭证底稿。', 'finance', ['凭证', '导出', '权限']],
  [/Current role cannot create a transfer payment/i, '当前角色不能提交线下转账收款单。', 'finance', ['收款', '权限']],
  [/Payment order is not waiting for cashier confirmation/i, '该收款单已确认或已驳回，不能重复确认。', 'finance', ['出纳复核', '状态']],
  [/Transfer amount exceeds outstanding receivable/i, '本次转账金额超过应收未收金额。', 'finance', ['收款', '金额']],
  // CRM 与客户主档
  [/Current role cannot create leads/i, '当前角色不能创建 CRM 线索。', 'crm', ['线索', '权限']],
  [/Sales consultant can only view own leads/i, '销售顾问只能查看本人名下的线索。', 'crm', ['线索', '权限']],
  [/Only managers can assign leads/i, '只有管理者可以分配线索负责人。', 'crm', ['线索', '分配']],
  [/Closed leads cannot be edited/i, '已成交或已战败的线索不能再编辑。', 'crm', ['线索', '状态']],
  [/Closed leads cannot receive follow-ups/i, '已关闭线索不能再登记跟进。', 'crm', ['线索', '跟进']],
  [/Leads become ORDERED only when a sales order is created/i, '线索只有通过转销售订单后才能变为已成交。', 'crm', ['线索', '成交']],
  [/Invalid lead status transition/i, '线索状态流转不符合规则，请按新建、跟进、试驾、成交或战败顺序操作。', 'crm', ['线索', '状态']],
  [/Customer mobile already exists/i, '该手机号已存在客户主档，请勿重复建档。', 'master', ['客户', '重复']],
  [/Current role cannot reveal customer PII/i, '当前角色无权查看客户手机号或身份证号明文。', 'master', ['客户', '明文', '权限']],
  [/Current role cannot create customers/i, '当前角色不能新建客户主档。', 'master', ['客户', '权限']],
  [/Only CONFIRMED appointments can be rescheduled/i, '只有已确认的预约才能改约。', 'crm', ['预约', '改约']],
  [/Only CONFIRMED appointments can be cancelled/i, '只有已确认的预约才能取消。', 'crm', ['预约', '取消']],
  [/Only CONFIRMED appointments can be marked arrived/i, '只有已确认的预约才能标记到店。', 'crm', ['预约', '到店']],
  [/Only CONFIRMED appointments can be marked no-show/i, '只有已确认的预约才能标记未到店。', 'crm', ['预约', '未到店']],
  [/apptTime must not be in the past/i, '预约时间不能早于当前时间。', 'crm', ['预约', '时间']],
  [/Task already has an active appointment/i, '该关怀任务已存在有效预约，不能重复创建。', 'crm', ['关怀', '预约']],
  [/Task is already closed/i, '该关怀任务已完成或已跳过，不能重复操作。', 'crm', ['关怀', '状态']],
  [/Current role cannot create campaigns/i, '当前角色不能创建市场活动。', 'crm', ['活动', '权限']],
  [/Only GROUP_ADMIN can manage channels/i, '只有集团管理员可以维护渠道。', 'crm', ['渠道', '权限']],
  [/channelCode already exists/i, '渠道编码已存在，请更换编码。', 'crm', ['渠道', '重复']],
  [/campaignCode already exists/i, '活动编码已存在，请更换编码。', 'crm', ['活动', '重复']],
  // HR
  [/Only HR_ADMIN or STORE_GM can unlock attendance periods/i, '只有集团人事主管或门店总经理可以解锁考勤月度。', 'hr', ['考勤', '解锁', '权限']],
  [/Attendance period is locked/i, '该考勤月份已锁定，需先解锁才能修改或同步。', 'hr', ['考勤', '锁定']],
  [/reason is required for manual attendance adjustment/i, '人工修正考勤必须填写修正原因。', 'hr', ['考勤', '修正']],
  [/Attendance record is manually adjusted; use adjust endpoint/i, '该考勤记录已人工修正，不能重复直接修改。', 'hr', ['考勤', '修正']],
  [/Employees can only view their own attendance/i, '普通员工只能查看本人考勤记录。', 'hr', ['考勤', '权限']],
  [/Employees can only view their own performance/i, '普通员工只能查看本人绩效考核单。', 'hr', ['绩效', '权限']],
  [/Weighted item weights must sum to 100/i, '加权指标项的权重合计必须等于 100。', 'hr', ['绩效', '权重']],
  [/DEDUCTION item weight must be 0/i, '扣分项权重必须为 0。', 'hr', ['绩效', '权重']],
  [/Only the employee can submit self evaluation/i, '只有员工本人可以提交自评。', 'hr', ['绩效', '自评']],
  [/Self evaluation is disabled for this plan/i, '该考核方案未开启员工自评。', 'hr', ['绩效', '自评']],
  [/Only HR_ADMIN or STORE_GM can calibrate grades/i, '只有集团人事主管或门店总经理可以校准定档。', 'hr', ['绩效', '定档', '权限']],
  [/Submitted or confirmed performance review is frozen/i, '考核单已提交或已定档，指标已固化，不能修改。', 'hr', ['绩效', '固化']],
  [/Metrics can only be refreshed in DRAFT or MANAGER_EVAL/i, '只有草稿或主管评分阶段的考核单才能刷新指标。', 'hr', ['绩效', '刷新']],
  [/Only MANAGER_EVAL review can be submitted for approval/i, '只有主管评分完成的考核单才能提交定档审批。', 'hr', ['绩效', '审批']],
  [/Cannot delete department with sub-departments/i, '该部门下还有子部门，不能删除。', 'hr', ['部门', '删除']],
  [/Cannot delete department with active employees/i, '该部门下还有在职员工，不能删除。', 'hr', ['部门', '删除']],
  [/Department code already exists/i, '部门编码已存在。', 'hr', ['部门', '重复']],
  [/Employee number already exists/i, '员工工号已存在。', 'hr', ['员工', '重复']],
  [/External HR sync config is not configured/i, '尚未配置外部考勤同步源，请先在“考勤与同步”保存配置。', 'hr', ['考勤', '同步']],
  // 审批
  [/Current step requires/i, '当前审批步骤需要对应角色的审批人，请切换到有权限的账号。', 'approval', ['审批', '角色']],
  [/Approval task is assigned to another user/i, '该审批任务已分配给其他审批人。', 'approval', ['审批', '待办']],
  [/Only the applicant can withdraw this approval/i, '只有申请人本人可以撤回审批。', 'approval', ['审批', '撤回']],
  [/Approval has already started and cannot be withdrawn/i, '审批已开始流转，不能再撤回。', 'approval', ['审批', '撤回']],
  [/Approval instance is not pending/i, '该审批已结束或已处理，不能重复操作。', 'approval', ['审批', '状态']],
  [/Approval instance is not in the current store/i, '该审批不属于当前门店，请切换门店后再查看。', 'approval', ['审批', '门店']],
  [/At least one exception type is required/i, '申请特批放车时至少要勾选一个例外类型。', 'approval', ['特批', '例外类型']],
  // 权限与审计
  [/Store is outside the current user's data scope/i, '当前门店不在你的数据范围内，请切换到有权限的门店。', 'iam', ['门店', '数据范围']],
  [/X-Store-Id: ALL requires ALL_TENANT or REGION data scope/i, '只有全集团或大区数据范围才能查看全部门店。', 'iam', ['数据范围', '门店']],
  [/Store is outside the current region scope/i, '门店不在你负责的大区范围内。', 'iam', ['大区', '数据范围']],
  [/Cannot disable the last active GROUP_ADMIN/i, '不能停用租户内最后一个活跃的集团管理员。', 'iam', ['集团管理员', '停用']],
  [/Cannot disable the current user/i, '不能停用当前登录账号。', 'iam', ['账号', '停用']],
  [/Cannot remove GROUP_ADMIN from the last active GROUP_ADMIN/i, '不能移除最后一个活跃集团管理员的集团管理员角色。', 'iam', ['集团管理员', '角色']],
  [/Support grant is revoked or expired/i, '技术支持授权已撤销或已过期。', 'iam', ['技术支持', '授权']],
  [/audit:log:view permission is required/i, '当前账号没有查看操作审计日志的权限。', 'iam', ['审计', '权限']],
  [/Target document belongs to a store outside your data scope/i, '目标单据属于你数据范围之外的门店。', 'iam', ['审计', '数据范围']],
  [/Target document is owned by another user/i, '目标单据属于其他员工，当前账号不能查看。', 'iam', ['审计', '本人']],
  // 分析
  [/Current role cannot view order analytics/i, '当前角色不能查看订单分析。', 'analytics', ['经营分析', '权限']],
  [/Current role cannot view inventory analytics/i, '当前角色不能查看库存分析。', 'analytics', ['经营分析', '库存', '权限']],
  [/Current role cannot view CRM analytics/i, '当前角色不能查看 CRM 分析。', 'analytics', ['经营分析', 'CRM', '权限']],
  [/Current role cannot view finance analytics/i, '当前角色不能查看财务分析。', 'analytics', ['财务分析', '权限']],
  [/Current role cannot view aftersales analytics/i, '当前角色不能查看售后分析。', 'analytics', ['经营分析', '售后', '权限']],
  [/Current role cannot export analytics/i, '当前角色不能导出分析 CSV。', 'analytics', ['导出', '权限']],
  [/Analytics date range must not exceed 12 months/i, '分析查询的日期范围不能超过 12 个月。', 'analytics', ['查询', '时间范围']],
  [/period must use YYYY-MM/i, '账期格式必须为“年-月”。', 'analytics', ['账期', '格式']],
  [/timeCaliber must be DELIVERY or ORDER/i, '统计口径只能是交车确认口径或下单口径。', 'analytics', ['统计口径']],
  [/marginCaliber must be SNAPSHOT or DYNAMIC/i, '毛利口径只能是交车账期快照毛利或动态累计毛利。', 'analytics', ['毛利口径']],
  // 平台运营
  [/Quota cannot be lower than current usage/i, '租户配额不能低于当前已使用的门店数或用户数。', 'platform', ['租户', '配额']],
  [/LIMITED_WRITE support access is not available in this demo/i, '受限写入的技术支持授权本期尚未开放，只支持只读进入。', 'platform', ['技术支持', '只读']],
  [/Only GROUP_ADMIN can manage support grants/i, '只有集团管理员可以签发或撤销技术支持授权。', 'platform', ['技术支持', '权限']],
  [/Tenant is already suspended/i, '租户已处于暂停状态。', 'platform', ['租户', '暂停']],
  [/Tenant is not suspended/i, '租户当前未暂停，无需恢复。', 'platform', ['租户', '恢复']],
]

function translateGuardMessage(message) {
  for (const [pattern, answer, module, triggers] of GUARD_RULES) {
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

function assertCoverage(help, routes, glossary) {
  const errors = []
  const helpIds = new Set(help.docs.map((doc) => doc.docId))
  for (const required of REQUIRED_HELP_DOCS) {
    if (!helpIds.has(required)) {
      errors.push(`missing help document: docs/help/${required}.md`)
    }
  }
  const helpModules = new Set(help.docs.map((doc) => doc.module))
  for (const required of REQUIRED_MODULES) {
    if (!helpModules.has(required)) {
      errors.push(`missing help coverage for module: ${required}`)
    }
  }
  const routePaths = new Set(routes.map((route) => route.path))
  for (const required of REQUIRED_ROUTES) {
    if (!routePaths.has(required)) {
      errors.push(`missing tenant route: ${required}`)
    }
  }
  if (routes.some((route) => route.path.startsWith('/platform'))) {
    errors.push('platform routes must not be exposed to tenant routes')
  }
  if (new Set(routes.map((route) => route.path)).size !== routes.length) {
    errors.push('duplicate tenant route paths')
  }
  if (glossary.length === 0) {
    errors.push('glossary is empty')
  }
  if (errors.length > 0) {
    throw new Error(`KnowledgeBundle coverage check failed:\n- ${errors.join('\n- ')}`)
  }
}

function assertPublicLanguage(help, spec, glossary, unsupported, guards) {
  const errors = []
  const check = (label, text) => {
    const found = findDisallowedLatin(text)
    if (found.length > 0) {
      errors.push(`${label}: ${found.join(', ')}`)
    }
  }
  for (const doc of help.docs) check(`help title ${doc.docId}`, doc.title)
  for (const chunk of help.chunks) {
    check(`help ${chunk.id} title`, chunk.sectionTitle)
    check(`help ${chunk.id}`, chunk.content)
  }
  for (const doc of spec.docs) check(`spec title ${doc.docId}`, doc.title)
  for (const chunk of spec.chunks) {
    check(`spec ${chunk.id} title`, chunk.sectionTitle)
    check(`spec ${chunk.id}`, chunk.content)
  }
  for (const term of glossary) {
    check(`glossary ${term.id}`, `${term.term} ${term.description}`)
  }
  for (const item of unsupported) check(`unsupported ${item.id}`, item.text)
  for (const rule of guards) check(`guard ${rule.id}`, rule.answer)
  if (errors.length > 0) {
    throw new Error(`KnowledgeBundle language check failed (use Simplified Chinese; keep only essential acronyms):\n- ${errors.join('\n- ')}`)
  }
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
  assertCoverage(help, routes, glossary)
  assertPublicLanguage(help, spec, glossary, unsupported, guards)

  await rm(OUT_DIR, { recursive: true, force: true })
  await mkdir(OUT_DIR, { recursive: true })

  const payload = {
    schemaVersion: 2,
    version: '1.0.0',
    generator: 'scripts/build-knowledge-bundle.mjs',
    chunks,
    routes,
    glossary,
    unsupported,
    guards,
  }
  const payloadText = JSON.stringify(payload)
  const compressed = gzipSync(Buffer.from(payloadText, 'utf8'), { level: 9, mtime: 0 })
  const bundleFile = 'knowledge-bundle.json.gz'
  await writeFile(path.join(OUT_DIR, bundleFile), compressed)
  const manifest = {
    version: '1.0.0',
    generator: 'scripts/build-knowledge-bundle.mjs',
    bundleFile,
    chunkCount: chunks.length,
    helpDocCount: help.docs.length,
    specDocCount: spec.docs.length,
    routeCount: routes.length,
    glossaryCount: glossary.length,
    unsupportedCount: unsupported.length,
    guardCount: guards.length,
    bundleBytes: compressed.length,
    payloadBytes: Buffer.byteLength(payloadText, 'utf8'),
    sha256: sha256(payloadText),
  }
  const manifestText = JSON.stringify(manifest, null, 2) + '\n'
  await writeFile(path.join(OUT_DIR, 'manifest.json'), manifestText, 'utf8')

  console.log(`KnowledgeBundle written to ${path.relative(ROOT, OUT_DIR)}`)
  console.log(`chunks=${chunks.length} helpDocs=${help.docs.length} routes=${routes.length} glossary=${glossary.length} unsupported=${unsupported.length} guards=${guards.length}`)
  console.log(`bundleBytes=${compressed.length} payloadBytes=${manifest.payloadBytes}`)
  console.log(`manifest.sha256=${sha256(manifestText)}`)
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
