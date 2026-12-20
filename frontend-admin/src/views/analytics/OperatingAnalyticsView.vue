<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { EChartsOption } from 'echarts'
import { api } from '../../api/client'
import AnalyticsChart from '../../components/AnalyticsChart.vue'
import MoneyText from '../../components/MoneyText.vue'
import { useSessionStore } from '../../stores/session'
import { formatCents } from '../../utils/money'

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

interface DrilldownResponse {
  drillType: string
  total: number
  rows: Array<Record<string, unknown>>
}

const session = useSessionStore()
const roles = computed(() => session.user?.roles ?? [])
const isSalesConsultant = computed(() => roles.value.includes('SALES_CONSULTANT')
  && !roles.value.some((role) => ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE', 'SALES_MANAGER'].includes(role)))
const canExport = computed(() => !isSalesConsultant.value)
const activeTab = ref<'orders' | 'inventory' | 'customers'>('orders')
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

const drawer = reactive({
  visible: false,
  title: '',
  loading: false,
  rows: [] as Array<Record<string, unknown>>,
})

const drawerColumns = computed(() => {
  const first = drawer.rows[0]
  if (!first) return [] as Array<{ prop: string; label: string }>
  return Object.keys(first).map((prop) => ({ prop, label: drillColumnLabel(prop) }))
})

function drillColumnLabel(prop: string): string {
  const labels: Record<string, string> = {
    orderId: '订单ID', orderNo: '订单号', vin: 'VIN', storeId: '门店ID', customerId: '客户ID',
    salesConsultantId: '销售顾问ID', brandName: '品牌', spuName: '车系', skuName: '车型',
    paymentMethod: '付款方式', orderMode: '订单模式', deliveredAt: '交车时间',
    accountingPeriod: '会计账期', certificateHandedOver: '合格证已移交',
    vehicleRevenueCents: '整车收入（分）', derivativeRevenueCents: '衍生收入（分）',
    revenueCents: '成交额（分）', costVisible: '成本可见', snapshotCostCents: '快照成本（分）',
    snapshotGrossMarginCents: '快照毛利（分）', dynamicCostCents: '动态成本（分）',
    dynamicGrossMarginCents: '动态毛利（分）', grossMarginCents: '毛利（分）', grossMarginRate: '毛利率',
    vehicleId: '车辆ID', status: '状态', damageStatus: '质损状态', certStatus: '合格证状态',
    pdiStatus: 'PDI状态', lockedBizType: '锁车业务', lockedBizId: '锁车业务ID',
    lockExpireAt: '锁车到期', inboundAt: '入库时间', ageDays: '库龄(天)', ageWarning: '库龄预警',
    purchasePriceCents: '采购价（分）', customerNo: '客户编号', customerName: '客户姓名',
    vehicleCount: '保有台数', createdAt: '建档时间', deliveryApprovalId: '放车审批实例ID',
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
  orders.value = await api<OrdersResponse>(
    `/api/analytics/operating/orders?${queryString({ timeCaliber: filter.timeCaliber })}`,
  )
}

async function loadInventory() {
  if (isSalesConsultant.value) return
  inventory.value = await api<InventoryResponse>(`/api/analytics/operating/inventory?${queryString()}`)
}

async function loadCustomers() {
  customers.value = await api<CustomersResponse>(`/api/analytics/operating/customers?${queryString()}`)
}

async function loadAll() {
  loading.value = true
  try {
    if (activeTab.value === 'orders') {
      await loadOrders()
    } else if (activeTab.value === 'inventory') {
      await loadInventory()
    } else {
      await loadCustomers()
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
  }
}

async function exportCsv() {
  if (!canExport.value) return
  exporting.value = true
  try {
    const response = await fetch(`/api/analytics/export?${queryString({
      report: 'OPERATING',
      drillType: activeTab.value === 'inventory' ? 'INVENTORY' : 'DELIVERY_ORDERS',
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
    anchor.download = `operating-analytics-${filter.period}.csv`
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
  if (tab === 'inventory' && isSalesConsultant.value) {
    activeTab.value = 'orders'
    return
  }
  loadAll()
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
      <el-tab-pane label="订单分析" name="orders">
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

      <el-tab-pane v-if="!isSalesConsultant" label="库存分析" name="inventory">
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

      <el-tab-pane label="客户分析" name="customers">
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
    </el-tabs>

    <el-drawer v-model="drawer.visible" :title="drawer.title" size="60%">
      <el-table v-loading="drawer.loading" :data="drawer.rows" size="small" empty-text="暂无下钻明细">
        <el-table-column
          v-for="column in drawerColumns"
          :key="column.prop"
          :prop="column.prop"
          :label="column.label"
          min-width="140"
        />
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
</style>
