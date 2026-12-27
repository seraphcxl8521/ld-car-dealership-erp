import { readdir } from 'node:fs/promises'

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
const PUBLIC_ROUTES = ['/', '/dashboard', '/approvals', '/vehicles']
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
  'Yonyou', 'Mock', 'Token', 'Agent', 'PC', 'PDA', 'APP', 'MCP', 'OAuth', 'PII',
]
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
const SPEC_MODULE_RULES = [
  ['sale', 'sales'],
  ['delivery', 'sales'],
  ['finance', 'finance'],
  ['reconcil', 'finance'],
  ['aftersales', 'aftersales'],
  ['parts', 'aftersales'],
  ['procurement', 'vehicle'],
  ['inventory', 'vehicle'],
  ['catalog', 'master'],
  ['iam', 'iam'],
  ['permission', 'iam'],
  ['hr', 'hr'],
  ['analytics', 'analytics'],
  ['approval', 'approval'],
  ['audit', 'audit'],
]
const ERP_ENGLISH_REPLACEMENTS = [
  [/\berp-[a-z0-9-]+\b/gi, ' '],
  [/\b(?:CLI|DCR|PKCE|RBAC|REST|SDK|SSO|UI|UX)\b/gi, ' '],
  [/\bPhase\s*3B-?2\b/gi, '第三阶段二批'],
  [/\bPhase\s*3B-?1\b/gi, '第三阶段一批'],
  [/\bPhase\b/g, '阶段'],
  [/\bTab\b/g, '标签页'],
  [/\bBrand\b/g, '品牌'],
  [/\bFacade\b/g, '门面'],
  [/\bDiff\b/g, '差异'],
  [/\be-?sign\b/gi, '电子签'],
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
const UNSUPPORTED_TRIGGER_GROUPS = [
  ['工资', '发薪', '个税', '薪酬', '社保', '公积金'],
  ['二手车', '置换'],
  ['金蝶', '用友', '总账'],
  ['实时业务数据', '写操作', '发起审批', '平台运营端', '移动端'],
  ['自动同步', '反向写回'],
  ['薪酬核算', '个税申报'],
  ['不提供', '不支持'],
]
const CURATED_UNSUPPORTED = [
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

function stableCompare(a, b) {
  return a < b ? -1 : a > b ? 1 : 0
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

async function buildRoutes({ rootDir, readFile, path }) {
  const frontendSrc = path.join(rootDir, 'frontend-admin/src')
  const routerFile = path.join(frontendSrc, 'router/index.ts')
  const menuFile = path.join(frontendSrc, 'utils/menu.ts')
  const routerText = await readFile(routerFile)
  const menuText = await readFile(menuFile)

  const resolvePageTitle = async (componentPath) => {
    const resolved = path.resolve(path.dirname(routerFile), componentPath)
    const source = await readFile(resolved).catch(() => '')
    const heading = /<h[12][^>]*>([\s\S]*?)<\/h[12]>/.exec(source)
    if (heading) {
      const text = heading[1].replace(/<[^>]+>/g, '').replace(/\{\{[^}]+\}\}/g, '').replace(/\s+/g, ' ').trim()
      if (text) return text
    }
    const titleMatch = /defineOptions\(\{\s*name:\s*['"]([^'"]+)['"]/.exec(source)
    if (titleMatch) return titleMatch[1]
    return path.basename(resolved).replace(/\.vue$/, '')
  }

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
    routes.push({
      path: routePath,
      title: await resolvePageTitle(componentPath),
      module: routeModule(routePath),
      roles: [],
      dynamic: false,
    })
  }

  for (const leaf of parseMenuLeaves(menuText)) {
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
    if (PUBLIC_ROUTES.includes(route.path)) {
      route.roles = []
      continue
    }
    if (route.roles.length === 0) {
      throw new Error(`Route missing explicit role list: ${route.path}`)
    }
    route.roles = [...new Set(route.roles)].sort(stableCompare)
  }
  return routes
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

function extractGuardsFromSource(source) {
  const messages = []
  const regex = /BizException\.(?:badRequest|conflict|forbidden)\(\s*"([^"]+)"\s*\)/g
  let match
  while ((match = regex.exec(source)) !== null) {
    messages.push(match[1])
  }
  return messages
}

async function collectJavaFiles(dir) {
  const entries = await readdir(dir, { withFileTypes: true }).catch(() => [])
  const files = []
  for (const entry of entries) {
    if (entry.name === 'target' || entry.name === 'test') continue
    const full = `${dir}/${entry.name}`
    if (entry.isDirectory()) {
      files.push(...(await collectJavaFiles(full)))
    } else if (entry.name.endsWith('.java')) {
      files.push(full)
    }
  }
  return files
}

async function buildGuards({ rootDir, readFile }) {
  const backendSrc = `${rootDir}/backend`
  const modules = await readdir(backendSrc, { withFileTypes: true })
  const rules = new Map()
  for (const module of modules) {
    if (!module.isDirectory() || !module.name.startsWith('erp-')) continue
    if (['erp-common', 'erp-infra', 'erp-bootstrap', 'erp-assistant'].includes(module.name)) continue
    const mainDir = `${backendSrc}/${module.name}/src/main/java`
    const files = await collectJavaFiles(mainDir)
    for (const file of files) {
      const source = await readFile(file)
      for (const message of extractGuardsFromSource(source)) {
        const translated = translateGuardMessage(message)
        if (!translated) continue
        if (!rules.has(translated.answer)) {
          rules.set(translated.answer, {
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

export default {
  version: '1.0.0',
  generator: 'scripts/build-knowledge-bundle.mjs',
  outDir: 'backend/erp-assistant/src/main/resources/knowledge-bundle',
  sanitize: {
    allowedLatin: ALLOWED_LATIN_PUBLIC,
    replacements: ERP_ENGLISH_REPLACEMENTS,
  },
  languageGate: { mode: 'zh-CN-strict' },
  helpDocs: {
    dir: 'docs/help',
    modulePrefixes: HELP_MODULE_PREFIXES,
    maxChunkChars: MAX_CHUNK_CHARS,
    priority: 3,
  },
  specs: {
    dir: 'docs/product-specs',
    ignore: ['index.md'],
    moduleRules: SPEC_MODULE_RULES,
    maxChunkChars: SPEC_CHUNK_CHARS,
    priority: 2,
    statusFilter: 'Approved',
  },
  glossary: { path: 'GLOSSARY.md' },
  unsupported: {
    headingPatterns: [
      /^(?:Non-?goals?|目标与非目标|非目标)/i,
      /(?:一期不做|暂不支持范围)/,
    ],
    skipBulletPatterns: /(二期规划|二期扩展|二期按需|尚未实现)/,
    triggerGroups: UNSUPPORTED_TRIGGER_GROUPS,
    curated: CURATED_UNSUPPORTED,
  },
  routes: { extractor: buildRoutes },
  guards: { extractor: buildGuards },
  coverage: {
    requiredDocs: REQUIRED_HELP_DOCS,
    requiredModules: REQUIRED_MODULES,
    requiredRoutes: REQUIRED_ROUTES,
    forbiddenRoutePrefixes: ['/platform'],
    requireExplicitRouteAuthorities: true,
    publicRoutes: PUBLIC_ROUTES,
    requireGlossary: true,
  },
}
