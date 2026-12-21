<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { EChartsOption } from 'echarts'
import { api } from '../../api/client'
import AnalyticsChart from '../../components/AnalyticsChart.vue'
import MoneyText from '../../components/MoneyText.vue'
import { useSessionStore } from '../../stores/session'
import { formatCents } from '../../utils/money'
import { allowedOperatingTabs, type OperatingTab } from '../../utils/access'

interface MetricValue {
  code: string
  label: string
  unit: string
  cents?: string | null
  ratio?: number | null
  count?: string | null
  caliber?: string
}

interface TimeSeriesPoint {
  period: string
  count: number
  revenueCents: string | number
  vehicleRevenueCents: string | number
  derivativeRevenueCents: string | number
}

interface OrdersResponse {
  timeCaliber: string
  scopeType: string
  metrics: MetricValue[]
  trend: TimeSeriesPoint[]
  funnel: Array<Record<string, unknown>>
  brandRanking: Array<Record<string, unknown>>
  storeRanking: Array<Record<string, unknown>>
  orders: Array<Record<string, unknown>>
  allowedTabs?: string[]
}

interface InventoryResponse {
  costVisible: boolean
  metrics: MetricValue[]
  structure: Array<Record<string, unknown>>
  ageBuckets: Array<Record<string, unknown>>
  certDistribution: Array<Record<string, unknown>>
  brandSellThrough: Array<Record<string, unknown>>
  timeoutLocks: Array<Record<string, unknown>>
  vehicles: Array<Record<string, unknown>>
}

interface CustomersResponse {
  metrics: MetricValue[]
  sourceDistribution: Array<Record<string, unknown>>
  brandDistribution: Array<Record<string, unknown>>
  customers: Array<Record<string, unknown>>
}

interface AftersalesResponse {
  timeCaliber: string
  costVisible: boolean
  metrics: MetricValue[]
  repairTypes: Array<Record<string, unknown>>
  trend: Array<Record<string, unknown>>
  workOrders: Array<Record<string, unknown>>
  slowMovingParts: Array<Record<string, unknown>>
  lowStockParts: Array<Record<string, unknown>>
}

interface CrmResponse {
  selfOnly: boolean
  costVisible: boolean
  metrics: MetricValue[]
  funnel: Array<Record<string, unknown>>
  channelRanking: Array<Record<string, unknown>>
  careStats: Array<Record<string, unknown>>
  retention: Array<Record<string, unknown>>
  leads: Array<Record<string, unknown>>
}

interface DrilldownResponse {
  drillType: string
  total: number
  rows: Array<Record<string, unknown>>
}

const session = useSessionStore()
const route = useRoute()
const router = useRouter()
const roles = computed(() => session.user?.roles ?? [])
const isSalesConsultant = computed(() => roles.value.includes('SALES_CONSULTANT')
  && !roles.value.some((role) => ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'SALES_MANAGER'].includes(role)))
const isServiceAdvisor = computed(() => roles.value.includes('SERVICE_ADVISOR')
  && !roles.value.some((role) => ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'AFTERSALES_MANAGER', 'WAREHOUSE_KEEPER'].includes(role)))
const allowedTabs = computed<OperatingTab[]>(() => allowedOperatingTabs(roles.value))
const defaultTab = computed<OperatingTab>(() => allowedTabs.value.includes('orders')
  ? 'orders'
  : allowedTabs.value[0] ?? 'orders')
const queryTab = typeof route.query.tab === 'string' && allowedTabs.value.includes(route.query.tab as OperatingTab)
  ? route.query.tab as OperatingTab
  : null
const activeTab = ref<OperatingTab>(queryTab ?? defaultTab.value)
const tabsInitialized = ref(false)
const canViewOrders = computed(() => allowedTabs.value.includes('orders'))
const canViewInventory = computed(() => allowedTabs.value.includes('inventory'))
const canViewCustomers = computed(() => allowedTabs.value.includes('customers'))
const canViewAftersales = computed(() => allowedTabs.value.includes('aftersales'))
const canViewCrm = computed(() => allowedTabs.value.includes('crm'))
const canExport = computed(() => !isSalesConsultant.value && !isServiceAdvisor.value)
const loading = ref(false)
const exporting = ref(false)

const currentPeriod = new Date().toISOString().slice(0, 7)
const filter = reactive({
  period: currentPeriod,
  timeCaliber: 'DELIVERY' as 'DELIVERY' | 'ORDER',
  brandId: '',
  storeId: '',
  salesConsultantId: '',
})
const orders = ref<OrdersResponse | null>(null)
const inventory = ref<InventoryResponse | null>(null)
const customers = ref<CustomersResponse | null>(null)
const aftersales = ref<AftersalesResponse | null>(null)
const crm = ref<CrmResponse | null>(null)

const drawer = reactive({
  visible: false,
  title: '',
  loading: false,
  rows: [] as Array<Record<string, unknown>>,
})

const CENT_KEYS = new Set([
  'vehicleRevenueCents', 'derivativeRevenueCents', 'revenueCents', 'snapshotCostCents',
  'snapshotGrossMarginCents', 'dynamicCostCents', 'dynamicGrossMarginCents', 'grossMarginCents',
  'purchasePriceCents', 'laborRevenueCents', 'partRevenueCents', 'netRevenueCents', 'fifoCostCents',
  'directMarginCents', 'reversalRefundCents', 'reversalSupplementCents', 'stockCostCents',
  'amountCents', 'amount_cents', 'net_revenue_cents', 'direct_margin_cents', 'fifo_cost_cents',
  'labor_revenue_cents', 'part_revenue_cents', 'reversal_refund_cents', 'reversal_supplement_cents',
])

function isCentColumn(prop: string): boolean {
  return CENT_KEYS.has(prop) || prop.endsWith('Cents') || prop.endsWith('_cents')
}

const drawerColumns = computed(() => {
  const first = drawer.rows[0]
  if (!first) return [] as Array<{ prop: string; label: string; isMoney: boolean }>
  return Object.keys(first).map((prop) => ({
    prop,
    label: drillColumnLabel(prop),
    isMoney: isCentColumn(prop),
  }))
})

function drillColumnLabel(prop: string): string {
  const labels: Record<string, string> = {
    orderId: '订单ID', orderNo: '订单号', vin: 'VIN', storeId: '门店ID', customerId: '客户ID',
    salesConsultantId: '销售顾问ID', brandName: '品牌', spuName: '车系', skuName: '车型',
    paymentMethod: '付款方式', orderMode: '订单模式', deliveredAt: '交车时间',
    accountingPeriod: '会计账期', certificateHandedOver: '合格证已移交',
    vehicleRevenueCents: '整车收入（元）', derivativeRevenueCents: '衍生收入（元）',
    revenueCents: '成交额（元）', costVisible: '成本可见', snapshotCostCents: '快照成本（元）',
    snapshotGrossMarginCents: '快照毛利（元）', dynamicCostCents: '动态成本（元）',
    dynamicGrossMarginCents: '动态毛利（元）', grossMarginCents: '毛利（元）', grossMarginRate: '毛利率',
    vehicleId: '车辆ID', status: '状态', damageStatus: '质损状态', certStatus: '合格证状态',
    pdiStatus: 'PDI状态', lockedBizType: '锁车业务', lockedBizId: '锁车业务ID',
    lockExpireAt: '锁车到期', inboundAt: '入库时间', ageDays: '库龄(天)', ageWarning: '库龄预警',
    purchasePriceCents: '采购价（元）', customerNo: '客户编号', customerName: '客户姓名',
    vehicleCount: '保有台数', createdAt: '建档时间', deliveryApprovalId: '放车审批实例ID',
    workOrderId: '工单ID', workOrderNo: '工单号', origWorkOrderId: '原工单ID', repairType: '维修类型',
    settledAt: '结算时间', closedAt: '离厂时间', laborRevenueCents: '工时收入（元）',
    partRevenueCents: '配件收入（元）', netRevenueCents: '净产值（元）',
    fifoCostCents: 'FIFO成本（元）', directMarginCents: '直接毛利（元）',
    reversalRefundCents: '反结算退款（元）', reversalSupplementCents: '反结算补收（元）',
    stockId: '库存ID', warehouseId: '仓库ID', warehouseName: '仓库', partSkuId: '配件SKU',
    partCode: '配件编码', partName: '配件名称', onHandQty: '在库数量', availableQty: '可用数量',
    minSafetyQty: '安全库存下限', lastOutboundAt: '最近出库时间', stockCostCents: '库存成本（元）',
    leadId: '线索ID', leadNo: '线索编号', ownerUserId: '归属顾问', channelId: '渠道ID',
    channelName: '渠道', parentChannelName: '一级渠道', campaignId: '活动ID', campaignName: '活动',
    intentionLevel: '意向级别', convertedOrderId: '成交订单ID', lostReason: '战败原因',
    taskNo: '任务编号', careType: '关怀类型', dueDate: '到期日', assigneeUserId: '负责人',
    followResult: '跟进结果', appointmentId: '预约ID', soldStoreId: '售出门店',
    soldStoreName: '售出门店名', soldOrderId: '销售订单ID', lastServiceStoreId: '最近维保门店',
    lastServiceStoreName: '最近维保门店名', lastServiceAt: '最近维保时间',
    lastServiceMileageKm: '最近进厂里程', retentionCategory: '留存分类',
    amountCents: '金额（元）', amount_cents: '金额（元）',
    net_revenue_cents: '净产值（元）', direct_margin_cents: '直接毛利（元）',
    fifo_cost_cents: 'FIFO成本（元）', labor_revenue_cents: '工时收入（元）',
    part_revenue_cents: '配件收入（元）', reversal_refund_cents: '反结算退款（元）',
    reversal_supplement_cents: '反结算补收（元）',
  }
  return labels[prop] || prop
}

function queryString(extra: Record<string, string> = {}) {
  const params = new URLSearchParams()
  params.set('period', filter.period || currentPeriod)
  if (filter.brandId) params.set('brandId', filter.brandId)
  if (filter.storeId) params.set('storeId', filter.storeId)
  if (filter.salesConsultantId && !isSalesConsultant.value) params.set('salesConsultantId', filter.salesConsultantId)
  for (const [key, value] of Object.entries(extra)) {
    if (value) params.set(key, value)
  }
  return params.toString()
}

async function loadOrders() {
  if (!canViewOrders.value) return
  orders.value = await api<OrdersResponse>(
    `/api/analytics/operating/orders?${queryString({ timeCaliber: filter.timeCaliber })}`,
  )
}

async function loadInventory() {
  if (!canViewInventory.value) return
  inventory.value = await api<InventoryResponse>(`/api/analytics/operating/inventory?${queryString()}`)
}

async function loadCustomers() {
  if (!canViewCustomers.value) return
  customers.value = await api<CustomersResponse>(`/api/analytics/operating/customers?${queryString()}`)
}

async function loadAftersales() {
  if (!canViewAftersales.value) return
  aftersales.value = await api<AftersalesResponse>(`/api/analytics/operating/aftersales?${queryString()}`)
}

async function loadCrm() {
  if (!canViewCrm.value) return
  crm.value = await api<CrmResponse>(`/api/analytics/operating/crm?${queryString()}`)
}

async function loadAll() {
  loading.value = true
  try {
    if (activeTab.value === 'orders') {
      await loadOrders()
    } else if (activeTab.value === 'inventory') {
      await loadInventory()
    } else if (activeTab.value === 'customers') {
      await loadCustomers()
    } else if (activeTab.value === 'aftersales') {
      await loadAftersales()
    } else {
      await loadCrm()
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载经营分析失败')
  } finally {
    loading.value = false
  }
}

function metricText(metric: MetricValue | undefined): string {
  if (!metric) return '-'
  if (metric.cents !== null && metric.cents !== undefined) return formatCents(metric.cents)
  if (metric.ratio !== null && metric.ratio !== undefined) {
    if (metric.unit === '%') return `${(Number(metric.ratio) * 100).toFixed(2)}%`
    if (metric.unit === '天' || metric.unit === '倍') return Number(metric.ratio).toFixed(2)
    return `${(Number(metric.ratio) * 100).toFixed(2)}%`
  }
  if (metric.count !== null && metric.count !== undefined) return String(metric.count)
  return '-'
}

function findMetric(metrics: MetricValue[] | undefined, code: string): MetricValue | undefined {
  return metrics?.find((metric) => metric.code === code)
}

const orderTrendOption = computed<EChartsOption>(() => {
  const trend = orders.value?.trend ?? []
  return {
    tooltip: { trigger: 'axis' },
    legend: { top: 0 },
    grid: { left: 48, right: 24, top: 40, bottom: 28 },
    xAxis: { type: 'category', data: trend.map((item) => item.period) },
    yAxis: [
      { type: 'value', name: filter.timeCaliber === 'DELIVERY' ? '台数' : '订单数' },
      { type: 'value', name: '成交额（元）' },
    ],
    series: [
      {
        name: filter.timeCaliber === 'DELIVERY' ? '交车台数' : '新增订单',
        type: 'bar',
        data: trend.map((item) => item.count),
        barMaxWidth: 28,
      },
      {
        name: '成交额',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        data: trend.map((item) => Number(item.revenueCents) / 100),
      },
    ],
  }
})

const funnelOption = computed<EChartsOption>(() => {
  const funnel = orders.value?.funnel ?? []
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c} 台' },
    series: [
      {
        type: 'funnel',
        left: '8%',
        width: '84%',
        sort: 'none',
        label: { position: 'inside', formatter: '{b} {c}' },
        data: funnel.map((row) => ({ name: String(row.status), value: Number(row.count) || 0 })),
      },
    ],
  }
})

const inventoryAgeOption = computed<EChartsOption>(() => {
  const buckets = inventory.value?.ageBuckets ?? []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 44, right: 20, top: 24, bottom: 28 },
    xAxis: { type: 'category', data: buckets.map((row) => String(row.bucket)) },
    yAxis: { type: 'value', name: '台数' },
    series: [
      {
        type: 'bar',
        barMaxWidth: 36,
        data: buckets.map((row) => ({
          value: Number(row.count) || 0,
          itemStyle: {
            color: row.level === 'DANGER'
              ? 'var(--color-danger)'
              : row.level === 'WARNING'
                ? 'var(--color-warning)'
                : 'var(--el-color-primary)',
          },
        })),
      },
    ],
  }
})

const inventoryStructureOption = computed<EChartsOption>(() => {
  const structure = inventory.value?.structure ?? []
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c} 台' },
    legend: { bottom: 0 },
    series: [
      {
        type: 'pie',
        radius: ['42%', '68%'],
        center: ['50%', '44%'],
        label: { formatter: '{b}\n{c}' },
        data: structure.map((row) => ({ name: String(row.status), value: Number(row.count) || 0 })),
      },
    ],
  }
})

const customerSourceOption = computed<EChartsOption>(() => {
  const rows = customers.value?.sourceDistribution ?? []
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c} 台' },
    legend: { bottom: 0 },
    series: [
      {
        type: 'pie',
        radius: ['40%', '68%'],
        center: ['50%', '44%'],
        data: rows.map((row) => ({ name: String(row.sourceType), value: Number(row.count) || 0 })),
      },
    ],
  }
})

const aftersalesTrendOption = computed<EChartsOption>(() => {
  const trend = aftersales.value?.trend ?? []
  return {
    tooltip: { trigger: 'axis' },
    legend: { top: 0 },
    grid: { left: 48, right: 24, top: 40, bottom: 28 },
    xAxis: { type: 'category', data: trend.map((item) => String(item.period)) },
    yAxis: [
      { type: 'value', name: '台次' },
      { type: 'value', name: '金额（元）' },
    ],
    series: [
      {
        name: '进厂台次',
        type: 'bar',
        data: trend.map((item) => Number(item.visitCount) || 0),
        barMaxWidth: 28,
      },
      {
        name: '净产值',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        data: trend.map((item) => (Number(item.netRevenueCents) || 0) / 100),
      },
    ],
  }
})

const aftersalesRepairOption = computed<EChartsOption>(() => {
  const rows = aftersales.value?.repairTypes ?? []
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c}' },
    legend: { bottom: 0 },
    series: [
      {
        type: 'pie',
        radius: ['42%', '68%'],
        center: ['50%', '44%'],
        label: { formatter: '{b}\n{c}' },
        data: rows.map((row) => ({ name: String(row.repairType), value: Number(row.visitCount) || 0 })),
      },
    ],
  }
})

const crmFunnelOption = computed<EChartsOption>(() => {
  const rows = crm.value?.funnel ?? []
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c}' },
    series: [
      {
        type: 'funnel',
        left: '8%',
        width: '84%',
        sort: 'none',
        label: { position: 'inside', formatter: '{b} {c}' },
        data: rows.map((row) => ({ name: String(row.stage), value: Number(row.count) || 0 })),
      },
    ],
  }
})

const crmRetentionOption = computed<EChartsOption>(() => {
  const rows = crm.value?.retention ?? []
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c}' },
    legend: { bottom: 0 },
    series: [
      {
        type: 'pie',
        radius: ['42%', '68%'],
        center: ['50%', '44%'],
        label: { formatter: '{b}\n{c}' },
        data: rows.map((row) => ({ name: String(row.label), value: Number(row.count) || 0 })),
      },
    ],
  }
})

const aftersalesMetrics = computed(() => {
  const metrics = aftersales.value?.metrics ?? []
  if (aftersales.value?.costVisible) return metrics
  return metrics.filter((metric) => !metric.code.includes('COST') && !metric.code.includes('MARGIN')
    && metric.code !== 'AFTERSALES_DIRECT_MARGIN' && metric.code !== 'AFTERSALES_PART_DIO_DAYS')
})

const crmMetrics = computed(() => crm.value?.metrics ?? [])
const crmTotals = computed(() => crm.value?.careStats.find((row) => row.scope === 'TOTAL') ?? null)
async function openDrilldown(drillType: string, title: string) {
  drawer.visible = true
  drawer.title = title
  drawer.loading = true
  drawer.rows = []
  try {
    const result = await api<DrilldownResponse>(
      `/api/analytics/operating/drilldown?${queryString({ drillType, timeCaliber: filter.timeCaliber })}`,
    )
    drawer.rows = result.rows
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载下钻明细失败')
  } finally {
    drawer.loading = false
  }
}

function handleChartClick(payload: { name?: string }) {
  if (activeTab.value === 'orders' && payload.name) {
    openDrilldown('DELIVERY_ORDERS', `订单下钻 · ${payload.name}`)
  } else if (activeTab.value === 'inventory' && payload.name) {
    const type = payload.name === '90+' || payload.name === '61-90' ? 'OVER_AGE' : 'INVENTORY'
    openDrilldown(type, `库存下钻 · ${payload.name}`)
  } else if (activeTab.value === 'aftersales' && payload.name) {
    openDrilldown('AFTERSALES_WORK_ORDERS', `售后工单下钻 · ${payload.name}`)
  } else if (activeTab.value === 'crm' && payload.name) {
    if (payload.name === '集团内跨店维保') {
      openDrilldown('CRM_CROSS_STORE_RETENTION', `CRM 下钻 · ${payload.name}`)
    } else if (payload.name === '沉默/潜在流失') {
      openDrilldown('CRM_DORMANT_VEHICLES', `CRM 下钻 · ${payload.name}`)
    } else {
      openDrilldown('CRM_LEADS', `CRM 下钻 · ${payload.name}`)
    }
  }
}

async function exportCsv() {
  if (!canExport.value) return
  if (activeTab.value === 'crm' && crm.value?.selfOnly) return
  exporting.value = true
  try {
    const report = activeTab.value === 'aftersales'
      ? 'AFTERSALES'
      : activeTab.value === 'crm'
        ? 'CRM'
        : 'OPERATING'
    const drillType = activeTab.value === 'inventory'
      ? 'INVENTORY'
      : activeTab.value === 'aftersales'
        ? 'AFTERSALES_WORK_ORDERS'
        : activeTab.value === 'crm'
          ? 'CRM_LEADS'
          : 'DELIVERY_ORDERS'
    const response = await fetch(`/api/analytics/export?${queryString({
      report,
      drillType,
      timeCaliber: filter.timeCaliber,
    })}`, {
      headers: {
        Authorization: `Bearer ${session.token}`,
        'X-Store-Id': String(session.user?.storeId ?? '1101'),
      },
    })
    if (!response.ok) {
      throw new Error(`导出失败（HTTP ${response.status}）`)
    }
    const text = await response.text()
    const blob = new Blob([text], { type: 'text/csv;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = `${report.toLowerCase()}-analytics-${filter.period}.csv`
    anchor.click()
    URL.revokeObjectURL(url)
    ElMessage.success('经营分析 CSV 已导出并写入敏感读审计')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

watch(activeTab, (tab) => {
  if (!allowedTabs.value.includes(tab)) {
    activeTab.value = defaultTab.value
    return
  }
  tabsInitialized.value = true
  if (route.query.tab !== tab) {
    router.replace({ path: route.path, query: { ...route.query, tab } })
  }
  loadAll()
})
watch(allowedTabs, (tabs) => {
  if (!tabsInitialized.value && tabs.length > 0 && queryTab === null) {
    activeTab.value = defaultTab.value
  }
})
watch(() => route.query.tab, (tab) => {
  if (typeof tab === 'string' && allowedTabs.value.includes(tab as OperatingTab)) {
    activeTab.value = tab as OperatingTab
  }
})
watch(() => [filter.period, filter.timeCaliber, filter.brandId, filter.storeId, filter.salesConsultantId], loadAll)
watch(() => session.user?.storeId, loadAll)
onMounted(loadAll)
</script>

<template>
  <div class="analytics-page">
    <div class="page-head">
      <div>
        <h2>经营分析</h2>
        <p>交车确认口径 / 下单口径切换，订单、库存与客户经营洞察。</p>
      </div>
      <div class="actions">
        <el-button :loading="loading" @click="loadAll">刷新</el-button>
        <el-button v-if="canExport" type="primary" :loading="exporting" @click="exportCsv">导出 CSV</el-button>
      </div>
    </div>

    <el-card class="filter-card">
      <el-form :inline="true" class="filter-form" @submit.prevent="loadAll">
        <el-form-item label="账期">
          <el-input v-model="filter.period" placeholder="YYYY-MM" style="width: 120px" />
        </el-form-item>
        <el-form-item label="统计口径">
          <el-select v-model="filter.timeCaliber" style="width: 170px">
            <el-option label="交车确认口径" value="DELIVERY" />
            <el-option label="下单口径" value="ORDER" />
          </el-select>
        </el-form-item>
        <el-form-item label="品牌 ID">
          <el-input v-model="filter.brandId" clearable placeholder="全部品牌" style="width: 120px" />
        </el-form-item>
        <el-form-item v-if="!isSalesConsultant" label="门店 ID">
          <el-input v-model="filter.storeId" clearable placeholder="按权限范围" style="width: 130px" />
        </el-form-item>
        <el-form-item v-if="canExport" label="顾问 ID">
          <el-input v-model="filter.salesConsultantId" clearable placeholder="全部顾问" style="width: 120px" />
        </el-form-item>
      </el-form>
    </el-card>

    <el-tabs v-model="activeTab" class="tabs">
      <el-tab-pane v-if="canViewOrders" label="订单分析" name="orders">
        <template v-if="orders">
          <div class="metric-grid">
            <el-card v-for="metric in orders.metrics" :key="metric.code" class="metric-card">
              <div class="metric-label">{{ metric.label }}</div>
              <strong>{{ metricText(metric) }}</strong>
              <span v-if="metric.code === 'DELIVERY_COUNT'" class="metric-note">{{ orders.timeCaliber }}</span>
            </el-card>
          </div>
          <el-row :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="14">
              <el-card>
                <template #header>月度趋势（{{ orders.timeCaliber === 'DELIVERY' ? '交车确认口径' : '下单口径' }}）</template>
                <AnalyticsChart :option="orderTrendOption" aria-label="经营趋势图" @chart-click="handleChartClick" />
              </el-card>
            </el-col>
            <el-col :xs="24" :lg="10">
              <el-card>
                <template #header>订单状态漏斗</template>
                <AnalyticsChart :option="funnelOption" aria-label="订单漏斗图" @chart-click="handleChartClick" />
              </el-card>
            </el-col>
          </el-row>
          <el-card class="table-card">
            <template #header>
              <div class="card-head">
                <span>交车 / 订单明细（{{ orders.orders.length }} 条）</span>
                <el-button link type="primary" @click="openDrilldown('DELIVERY_ORDERS', '订单明细下钻')">
                  查看下钻明细
                </el-button>
              </div>
            </template>
            <el-table :data="orders.orders" size="small" max-height="360" empty-text="暂无数据">
              <el-table-column prop="orderNo" label="订单号" min-width="170" />
              <el-table-column prop="vin" label="VIN" min-width="150" />
              <el-table-column prop="brandName" label="品牌" width="100" />
              <el-table-column prop="skuName" label="车型" min-width="160" />
              <el-table-column label="成交额" width="130">
                <template #default="{ row }"><MoneyText :cents="row.revenueCents" /></template>
              </el-table-column>
              <el-table-column prop="paymentMethod" label="付款" width="90" />
              <el-table-column prop="deliveredAt" label="交车时间" min-width="170" />
            </el-table>
          </el-card>
        </template>
      </el-tab-pane>

      <el-tab-pane v-if="canViewInventory" label="库存分析" name="inventory">
        <template v-if="inventory">
          <div class="metric-grid">
            <el-card v-for="metric in inventory.metrics" :key="metric.code" class="metric-card">
              <div class="metric-label">{{ metric.label }}</div>
              <strong>{{ metricText(metric) }}</strong>
            </el-card>
          </div>
          <el-row :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="12">
              <el-card>
                <template #header>在库结构</template>
                <AnalyticsChart :option="inventoryStructureOption" aria-label="在库结构图" @chart-click="handleChartClick" />
              </el-card>
            </el-col>
            <el-col :xs="24" :lg="12">
              <el-card>
                <template #header>库龄分桶与预警（60 / 90 天）</template>
                <AnalyticsChart :option="inventoryAgeOption" aria-label="库龄分布图" @chart-click="handleChartClick" />
              </el-card>
            </el-col>
          </el-row>
          <el-row :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="12">
              <el-card>
                <template #header>合格证状态分布</template>
                <el-table :data="inventory.certDistribution" size="small">
                  <el-table-column prop="bucket" label="状态" />
                  <el-table-column prop="count" label="台数" />
                  <el-table-column label="占比">
                    <template #default="{ row }">
                      {{ row.ratio === null || row.ratio === undefined ? '-' : `${(Number(row.ratio) * 100).toFixed(1)}%` }}
                    </template>
                  </el-table-column>
                </el-table>
              </el-card>
            </el-col>
            <el-col :xs="24" :lg="12">
              <el-card>
                <template #header>
                  <div class="card-head">
                    <span>库存车辆（{{ inventory.vehicles.length }} 台）</span>
                    <el-button link type="primary" @click="openDrilldown('OVER_AGE', '超库龄车辆下钻')">
                      超库龄下钻
                    </el-button>
                  </div>
                </template>
                <el-table :data="inventory.vehicles" size="small" max-height="320" empty-text="暂无库存">
                  <el-table-column prop="vin" label="VIN" min-width="150" />
                  <el-table-column prop="status" label="状态" width="130" />
                  <el-table-column prop="ageDays" label="库龄(天)" width="90" />
                  <el-table-column v-if="inventory.costVisible" label="采购价" width="130">
                    <template #default="{ row }"><MoneyText :cents="row.purchasePriceCents" /></template>
                  </el-table-column>
                </el-table>
              </el-card>
            </el-col>
          </el-row>
        </template>
      </el-tab-pane>

      <el-tab-pane v-if="canViewCustomers" label="客户分析" name="customers">
        <template v-if="customers">
          <div class="metric-grid">
            <el-card v-for="metric in customers.metrics" :key="metric.code" class="metric-card">
              <div class="metric-label">{{ metric.label }}</div>
              <strong>{{ metricText(metric) }}</strong>
            </el-card>
          </div>
          <el-row :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="10">
              <el-card>
                <template #header>车籍来源分布（自售 / 外部）</template>
                <AnalyticsChart :option="customerSourceOption" aria-label="车籍来源分布图" />
              </el-card>
            </el-col>
            <el-col :xs="24" :lg="14">
              <el-card>
                <template #header>客户明细（{{ customers.customers.length }} 位）</template>
                <el-table :data="customers.customers" size="small" max-height="320" empty-text="暂无客户">
                  <el-table-column prop="customerNo" label="客户编号" min-width="140" />
                  <el-table-column prop="customerName" label="客户姓名" min-width="120" />
                  <el-table-column prop="vehicleCount" label="保有台数" width="100" />
                  <el-table-column prop="createdAt" label="建档时间" min-width="170" />
                </el-table>
              </el-card>
            </el-col>
          </el-row>
        </template>
      </el-tab-pane>

      <el-tab-pane v-if="canViewAftersales" label="售后维保" name="aftersales">
        <template v-if="aftersales">
          <div class="metric-grid">
            <el-card v-for="metric in aftersalesMetrics" :key="metric.code" class="metric-card">
              <div class="metric-label">{{ metric.label }}</div>
              <strong>{{ metricText(metric) }}</strong>
              <span v-if="metric.code === 'AFTERSALES_REWORK_RATE'" class="metric-note">关联原工单占比</span>
            </el-card>
          </div>
          <el-row :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="14">
              <el-card>
                <template #header>售后产值趋势（结算确认口径）</template>
                <AnalyticsChart :option="aftersalesTrendOption" aria-label="售后产值趋势图" @chart-click="handleChartClick" />
              </el-card>
            </el-col>
            <el-col :xs="24" :lg="10">
              <el-card>
                <template #header>按维修类型拆解</template>
                <AnalyticsChart :option="aftersalesRepairOption" aria-label="维修类型拆解图" @chart-click="handleChartClick" />
              </el-card>
            </el-col>
          </el-row>
          <el-row :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="12">
              <el-card>
                <template #header>
                  <div class="card-head">
                    <span>180 天呆滞件（{{ aftersales.slowMovingParts.length }} 个）</span>
                    <el-button link type="primary" @click="openDrilldown('AFTERSALES_SLOW_PARTS', '180 天呆滞件下钻')">
                      呆滞件下钻
                    </el-button>
                  </div>
                </template>
                <el-table :data="aftersales.slowMovingParts" size="small" max-height="280" empty-text="暂无呆滞件">
                  <el-table-column prop="partCode" label="配件编码" min-width="150" />
                  <el-table-column prop="partName" label="配件名称" min-width="150" />
                  <el-table-column prop="onHandQty" label="在库" width="80" />
                  <el-table-column prop="ageDays" label="未出库(天)" width="100" />
                  <el-table-column v-if="aftersales.costVisible" label="库存成本" width="130">
                    <template #default="{ row }"><MoneyText :cents="row.stockCostCents" /></template>
                  </el-table-column>
                </el-table>
              </el-card>
            </el-col>
            <el-col :xs="24" :lg="12">
              <el-card>
                <template #header>
                  <div class="card-head">
                    <span>低安全库存预警（{{ aftersales.lowStockParts.length }} 个）</span>
                    <el-button link type="primary" @click="openDrilldown('AFTERSALES_LOW_STOCK', '低安全库存下钻')">
                      低库存下钻
                    </el-button>
                  </div>
                </template>
                <el-table :data="aftersales.lowStockParts" size="small" max-height="280" empty-text="暂无低库存预警">
                  <el-table-column prop="partName" label="配件名称" min-width="150" />
                  <el-table-column prop="warehouseName" label="仓库" min-width="130" />
                  <el-table-column prop="availableQty" label="可用" width="80" />
                  <el-table-column prop="minSafetyQty" label="安全下限" width="90" />
                </el-table>
              </el-card>
            </el-col>
          </el-row>
          <el-card class="table-card">
            <template #header>
              <div class="card-head">
                <span>结算/离厂工单（{{ aftersales.workOrders.length }} 条）</span>
                <div class="head-actions">
                  <el-button link type="primary" @click="openDrilldown('AFTERSALES_WORK_ORDERS', '售后工单下钻')">
                    工单下钻
                  </el-button>
                  <el-button link type="primary" @click="openDrilldown('AFTERSALES_REWORK', '返修工单下钻')">
                    返修下钻
                  </el-button>
                </div>
              </div>
            </template>
            <el-table :data="aftersales.workOrders" size="small" max-height="320" empty-text="暂无售后工单">
              <el-table-column prop="workOrderNo" label="工单号" min-width="180" />
              <el-table-column prop="vin" label="VIN" min-width="150" />
              <el-table-column prop="repairType" label="维修类型" width="120" />
              <el-table-column label="净产值" width="130">
                <template #default="{ row }"><MoneyText :cents="row.netRevenueCents" /></template>
              </el-table-column>
              <el-table-column v-if="aftersales.costVisible" label="直接毛利" width="130">
                <template #default="{ row }"><MoneyText :cents="row.directMarginCents" /></template>
              </el-table-column>
              <el-table-column prop="closedAt" label="离厂时间" min-width="170" />
            </el-table>
          </el-card>
          <el-card v-if="aftersales.repairTypes.length" class="table-card">
            <template #header>按维修类型拆解明细</template>
            <el-table :data="aftersales.repairTypes" size="small" empty-text="暂无维修类型数据">
              <el-table-column prop="repairType" label="维修类型" min-width="130" />
              <el-table-column prop="visitCount" label="台次" width="80" />
              <el-table-column label="净产值" width="130">
                <template #default="{ row }"><MoneyText :cents="row.netRevenueCents" /></template>
              </el-table-column>
              <el-table-column label="工时收入" width="130">
                <template #default="{ row }"><MoneyText :cents="row.laborRevenueCents" /></template>
              </el-table-column>
              <el-table-column label="配件收入" width="130">
                <template #default="{ row }"><MoneyText :cents="row.partRevenueCents" /></template>
              </el-table-column>
              <el-table-column prop="reworkCount" label="返修台次" width="100" />
              <el-table-column prop="reversalCount" label="反结算次数" width="110" />
              <el-table-column v-if="aftersales.costVisible" label="直接毛利" width="130">
                <template #default="{ row }"><MoneyText :cents="row.directMarginCents" /></template>
              </el-table-column>
            </el-table>
          </el-card>
        </template>
      </el-tab-pane>

      <el-tab-pane v-if="canViewCrm" label="CRM 获客与留存" name="crm">
        <template v-if="crm">
          <el-alert
            v-if="crm.selfOnly"
            type="info"
            :closable="false"
            show-icon
            title="当前为销售顾问个人视图：仅展示本人名下线索漏斗，隐藏投放花费、带毛利 ROI 与大盘留存。"
            class="self-alert"
          />
          <div class="metric-grid">
            <el-card v-for="metric in crmMetrics" :key="metric.code" class="metric-card">
              <div class="metric-label">{{ metric.label }}</div>
              <strong>{{ metricText(metric) }}</strong>
            </el-card>
          </div>
          <el-row :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="crm.selfOnly ? 24 : 10">
              <el-card>
                <template #header>获客线索漏斗</template>
                <AnalyticsChart :option="crmFunnelOption" aria-label="CRM 线索漏斗图" @chart-click="handleChartClick" />
              </el-card>
            </el-col>
            <el-col v-if="!crm.selfOnly" :xs="24" :lg="14">
              <el-card>
                <template #header>自售车籍留存三分法</template>
                <AnalyticsChart :option="crmRetentionOption" aria-label="车籍留存饼图" @chart-click="handleChartClick" />
                <el-table :data="crm.retention" size="small" empty-text="暂无车籍数据" class="retention-table">
                  <el-table-column prop="label" label="留存分类" min-width="150" />
                  <el-table-column prop="count" label="车籍数" width="100" />
                  <el-table-column label="占比" width="100">
                    <template #default="{ row }">
                      {{ row.ratio === null || row.ratio === undefined ? '-' : `${(Number(row.ratio) * 100).toFixed(1)}%` }}
                    </template>
                  </el-table-column>
                </el-table>
              </el-card>
            </el-col>
          </el-row>
          <el-row v-if="!crm.selfOnly" :gutter="16" class="chart-row">
            <el-col :xs="24" :lg="15">
              <el-card>
                <template #header>
                  <div class="card-head">
                    <span>二级渠道带毛利 ROI 排行</span>
                    <el-button link type="primary" @click="openDrilldown('CRM_LEADS', '渠道线索下钻')">
                      渠道线索下钻
                    </el-button>
                  </div>
                </template>
                <el-table :data="crm.channelRanking" size="small" empty-text="暂无渠道数据">
                  <el-table-column prop="parentChannelName" label="一级渠道" width="110" />
                  <el-table-column prop="channelName" label="二级渠道" width="110" />
                  <el-table-column prop="campaignName" label="活动" min-width="170" />
                  <el-table-column prop="leadCount" label="线索" width="70" />
                  <el-table-column prop="visitedCount" label="到店" width="70" />
                  <el-table-column prop="orderedCount" label="成交" width="70" />
                  <el-table-column label="投放花费" width="120">
                    <template #default="{ row }"><MoneyText :cents="row.adSpendCents" /></template>
                  </el-table-column>
                  <el-table-column label="归因成交收入" width="140">
                    <template #default="{ row }"><MoneyText :cents="row.dealRevenueCents" /></template>
                  </el-table-column>
                  <el-table-column v-if="crm.costVisible" label="带毛利 ROI" width="110">
                    <template #default="{ row }">
                      {{ row.roi === null || row.roi === undefined ? '-' : `${Number(row.roi).toFixed(2)}x` }}
                    </template>
                  </el-table-column>
                </el-table>
              </el-card>
            </el-col>
            <el-col :xs="24" :lg="9">
              <el-card>
                <template #header>
                  <div class="card-head">
                    <span>关怀任务履约</span>
                    <el-button link type="primary" @click="openDrilldown('CRM_OVERDUE_CARE', '逾期关怀任务下钻')">
                      逾期任务下钻
                    </el-button>
                  </div>
                </template>
                <div v-if="crmTotals" class="care-grid">
                  <div class="care-item">
                    <span>到期任务</span>
                    <strong>{{ crmTotals.dueCount }}</strong>
                  </div>
                  <div class="care-item">
                    <span>履约率</span>
                    <strong>{{ crmTotals.fulfillmentRate === null ? '-' : `${(Number(crmTotals.fulfillmentRate) * 100).toFixed(1)}%` }}</strong>
                  </div>
                  <div class="care-item">
                    <span>逾期率</span>
                    <strong>{{ crmTotals.overdueRate === null ? '-' : `${(Number(crmTotals.overdueRate) * 100).toFixed(1)}%` }}</strong>
                  </div>
                  <div class="care-item">
                    <span>预约到店转化率</span>
                    <strong>{{ crmTotals.appointmentArrivalRate === null ? '-' : `${(Number(crmTotals.appointmentArrivalRate) * 100).toFixed(1)}%` }}</strong>
                  </div>
                </div>
              </el-card>
            </el-col>
          </el-row>
          <el-card v-if="!crm.selfOnly" class="table-card">
            <template #header>
              <div class="card-head">
                <span>车籍留存下钻</span>
                <div class="head-actions">
                  <el-button link type="primary" @click="openDrilldown('CRM_CROSS_STORE_RETENTION', '跨店维保车籍下钻')">
                    跨店维保下钻
                  </el-button>
                  <el-button link type="primary" @click="openDrilldown('CRM_DORMANT_VEHICLES', '沉默车籍下钻')">
                    沉默车籍下钻
                  </el-button>
                </div>
              </div>
            </template>
            <el-table :data="crm.retention" size="small" empty-text="暂无车籍数据">
              <el-table-column prop="label" label="留存分类" min-width="160" />
              <el-table-column prop="count" label="车籍数" width="120" />
              <el-table-column label="占比" width="120">
                <template #default="{ row }">
                  {{ row.ratio === null || row.ratio === undefined ? '-' : `${(Number(row.ratio) * 100).toFixed(1)}%` }}
                </template>
              </el-table-column>
            </el-table>
          </el-card>
          <el-card class="table-card">
            <template #header>
              <div class="card-head">
                <span>{{ crm.selfOnly ? '本人名下线索' : '线索明细' }}（{{ crm.leads.length }} 条）</span>
                <el-button link type="primary" @click="openDrilldown('CRM_LEADS', '线索明细下钻')">
                  线索下钻
                </el-button>
              </div>
            </template>
            <el-table :data="crm.leads" size="small" max-height="300" empty-text="暂无线索">
              <el-table-column prop="leadNo" label="线索编号" min-width="160" />
              <el-table-column prop="customerName" label="客户" width="110" />
              <el-table-column prop="parentChannelName" label="一级渠道" width="110" />
              <el-table-column prop="channelName" label="二级渠道" width="110" />
              <el-table-column prop="status" label="状态" width="120" />
              <el-table-column prop="ownerUserId" label="归属顾问ID" width="120" />
            </el-table>
          </el-card>
        </template>
      </el-tab-pane>
    </el-tabs>

    <el-drawer v-model="drawer.visible" :title="drawer.title" size="60%">
      <el-table v-loading="drawer.loading" :data="drawer.rows" size="small" empty-text="暂无下钻明细">
        <el-table-column
          v-for="column in drawerColumns"
          :key="column.prop"
          :prop="column.prop"
          :label="column.label"
          min-width="140"
        >
          <template #default="{ row }">
            <MoneyText v-if="column.isMoney" :cents="row[column.prop]" />
            <span v-else>{{ row[column.prop] }}</span>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<style scoped>
.analytics-page {
  min-width: 0;
}
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: var(--space-4);
}
.page-head h2 {
  margin: 0 0 4px;
  font-size: var(--font-size-xl);
  color: var(--color-text-primary);
}
.page-head p {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.actions {
  display: flex;
  gap: var(--space-2);
  flex-wrap: wrap;
}
.filter-card {
  margin-bottom: var(--space-4);
}
.filter-form {
  display: flex;
  flex-wrap: wrap;
  gap: 0 var(--space-2);
}
.tabs {
  margin-bottom: var(--space-4);
}
.metric-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: var(--space-4);
  margin-bottom: var(--space-4);
}
.metric-card :deep(.el-card__body) {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.metric-label {
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.metric-card strong {
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
}
.metric-note {
  font-size: var(--font-size-xs);
  color: var(--color-text-tertiary);
}
.chart-row {
  margin-bottom: var(--space-4);
}
.chart-row .el-col {
  margin-bottom: var(--space-4);
}
.table-card {
  margin-top: var(--space-2);
}
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}
.head-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}
.self-alert {
  margin-bottom: var(--space-4);
}
.care-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
}
.retention-table {
  margin-top: var(--space-3);
}
.care-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: var(--space-3);
  border: 1px solid var(--color-separator);
  border-radius: var(--radius-md);
  background: var(--color-bg-subtle);
}
.care-item span {
  font-size: var(--font-size-xs);
  color: var(--color-text-secondary);
}
.care-item strong {
  font-size: var(--font-size-lg);
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
}
</style>
