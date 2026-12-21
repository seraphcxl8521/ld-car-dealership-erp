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

interface TrendPoint {
  period: string
  deliveryCount: number
  deliveryRevenueCents: string | number
  grossMarginCents?: string | number | null
  grossMarginRate?: number | null
}

interface ProfitResponse {
  marginCaliber: string
  consolidated: boolean
  metrics: MetricValue[]
  trend: TrendPoint[]
  brandRanking: Array<Record<string, unknown>>
  storeRanking: Array<Record<string, unknown>>
  costStructure: Array<Record<string, unknown>>
  alerts: Array<Record<string, unknown>>
  vehicles: Array<Record<string, unknown>>
}

interface CashflowResponse {
  metrics: MetricValue[]
  channelDistribution: Array<Record<string, unknown>>
  pendingReviews: Array<Record<string, unknown>>
  refunds: Array<Record<string, unknown>>
}

interface RiskResponse {
  metrics: MetricValue[]
  agingBuckets: Array<Record<string, unknown>>
  receivables: Array<Record<string, unknown>>
  specialDeliveryExposures: Array<Record<string, unknown>>
}

interface ComplianceResponse {
  periodMatrix: Array<Record<string, unknown>>
  invoiceStats: Array<Record<string, unknown>>
  reconciliationSummary: Array<Record<string, unknown>>
  payableSummary: Array<Record<string, unknown>>
}

interface DrilldownResponse {
  drillType: string
  total: number
  rows: Array<Record<string, unknown>>
}

const session = useSessionStore()
const canViewFinance = computed(() => (session.user?.roles ?? []).some((role) =>
  ['GROUP_ADMIN', 'GROUP_FINANCE', 'REGION_MANAGER', 'STORE_GM', 'STORE_FINANCE'].includes(role)))
const loading = ref(false)
const exporting = ref(false)
const activeSection = ref<'profit' | 'cashflow' | 'risk' | 'compliance'>('profit')
const currentPeriod = new Date().toISOString().slice(0, 7)
const filter = reactive({
  period: currentPeriod,
  storeId: '',
  brandId: '',
  marginCaliber: 'SNAPSHOT' as 'SNAPSHOT' | 'DYNAMIC',
  consolidated: false,
})
const profit = ref<ProfitResponse | null>(null)
const cashflow = ref<CashflowResponse | null>(null)
const risk = ref<RiskResponse | null>(null)
const compliance = ref<ComplianceResponse | null>(null)

const drawer = reactive({
  visible: false,
  title: '',
  loading: false,
  rows: [] as Array<Record<string, unknown>>,
})

const CENT_KEYS = new Set([
  'revenueCents', 'snapshotCostCents', 'snapshotGrossMarginCents', 'dynamicCostCents',
  'dynamicGrossMarginCents', 'rebateDeductionCents', 'grossMarginCents', 'receivableCents',
  'receivedCents', 'outstandingCents', 'loanOutstandingCents', 'channelAmountCents',
  'localAmountCents', 'diffCents', 'amountCents', 'totalCents', 'paidCents',
  'amount_cents', 'receivable_cents', 'received_cents', 'outstanding_cents',
  'channel_amount_cents', 'local_amount_cents', 'diff_cents', 'total_cents', 'paid_cents',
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
    deliveryId: '交车记录ID', orderId: '订单ID', orderNo: '订单号', storeId: '门店ID',
    storeName: '门店', vehicleId: '车辆ID', vin: 'VIN', deliveredAt: '交车时间',
    accountingPeriod: '会计账期', deliveryApprovalId: '放车审批实例ID',
    certificateHandedOver: '合格证已移交', brandName: '品牌', spuName: '车系', skuName: '车型',
    revenueCents: '收入（元）', snapshotCostCents: '快照成本（元）',
    snapshotGrossMarginCents: '快照毛利（元）', dynamicCostCents: '动态成本（元）',
    dynamicGrossMarginCents: '动态毛利（元）', rebateDeductionCents: '返利冲减（元）',
    grossMarginCents: '毛利（元）', grossMarginRate: '毛利率', marginCaliber: '毛利口径',
    negativeMargin: '负毛利', lowMargin: '低毛利预警', costVisible: '成本可见',
    receivableId: '应收ID', arNo: '应收单号', bizType: '业务类型', bizId: '业务ID',
    payerName: '付款方', feeCategory: '费用类别', receivableCents: '应收金额（元）',
    receivedCents: '已收金额（元）', outstandingCents: '未收金额（元）', status: '状态',
    createdAt: '创建时间', loanOutstandingCents: '按揭尾款未结（元）',
    approvalInstanceId: '审批实例ID', diffType: '差异类型', payOrderNo: '支付单号',
    extTradeNo: '通道单号', channelAmountCents: '通道金额（元）', localAmountCents: '本地金额（元）',
    diffCents: '差异金额（元）', handleStatus: '处理状态', handleAction: '处理动作',
    handleRemark: '处理说明', handledBy: '处理人', handledAt: '处理时间', billDate: '账单日期',
    batchNo: '批次号',
    amountCents: '金额（元）', totalCents: '金额（元）', paidCents: '已付（元）',
    amount_cents: '金额（元）', receivable_cents: '应收金额（元）', received_cents: '已收金额（元）',
    outstanding_cents: '未收金额（元）', channel_amount_cents: '通道金额（元）',
    local_amount_cents: '本地金额（元）', diff_cents: '差异金额（元）',
    total_cents: '金额（元）', paid_cents: '已付（元）',
  }
  return labels[prop] || prop
}

function queryString(extra: Record<string, string> = {}) {
  const params = new URLSearchParams()
  params.set('period', filter.period || currentPeriod)
  if (filter.storeId) params.set('storeId', filter.storeId)
  if (filter.brandId) params.set('brandId', filter.brandId)
  if (extra.marginCaliber !== undefined) {
    params.set('marginCaliber', extra.marginCaliber || filter.marginCaliber)
  } else if (activeSection.value === 'profit') {
    params.set('marginCaliber', filter.marginCaliber)
  }
  params.set('consolidated', String(filter.consolidated))
  for (const [key, value] of Object.entries(extra)) {
    if (key === 'marginCaliber') continue
    if (value) params.set(key, value)
  }
  return params.toString()
}

async function loadAll() {
  if (!canViewFinance.value) return
  loading.value = true
  try {
    const [profitData, cashflowData, riskData, complianceData] = await Promise.all([
      api<ProfitResponse>(`/api/analytics/finance/profit?${queryString({ marginCaliber: filter.marginCaliber })}`),
      api<CashflowResponse>(`/api/analytics/finance/cashflow?${queryString()}`),
      api<RiskResponse>(`/api/analytics/finance/risk?${queryString()}`),
      api<ComplianceResponse>(`/api/analytics/finance/compliance?${queryString()}`),
    ])
    profit.value = profitData
    cashflow.value = cashflowData
    risk.value = riskData
    compliance.value = complianceData
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载财务分析失败')
  } finally {
    loading.value = false
  }
}

function metricText(metric: MetricValue | undefined): string {
  if (!metric) return '-'
  if (metric.cents !== null && metric.cents !== undefined) return formatCents(metric.cents)
  if (metric.ratio !== null && metric.ratio !== undefined) {
    return `${(Number(metric.ratio) * 100).toFixed(2)}%`
  }
  if (metric.count !== null && metric.count !== undefined) return String(metric.count)
  return '-'
}

const profitTrendOption = computed<EChartsOption>(() => {
  const trend = profit.value?.trend ?? []
  return {
    tooltip: { trigger: 'axis' },
    legend: { top: 0 },
    grid: { left: 52, right: 28, top: 42, bottom: 28 },
    xAxis: { type: 'category', data: trend.map((item) => item.period) },
    yAxis: [
      { type: 'value', name: '金额（元）' },
      { type: 'value', name: '毛利率', axisLabel: { formatter: '{value}%' } },
    ],
    series: [
      {
        name: '交车收入',
        type: 'bar',
        barMaxWidth: 28,
        data: trend.map((item) => Number(item.deliveryRevenueCents) / 100),
      },
      {
        name: '毛利额',
        type: 'line',
        smooth: true,
        data: trend.map((item) => Number(item.grossMarginCents ?? 0) / 100),
      },
      {
        name: '毛利率',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        data: trend.map((item) => Number(((item.grossMarginRate ?? 0) * 100).toFixed(2))),
      },
    ],
  }
})

const brandRankingOption = computed<EChartsOption>(() => {
  const rows = profit.value?.brandRanking ?? []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 90, right: 28, top: 20, bottom: 28 },
    xAxis: { type: 'value', name: '毛利（元）' },
    yAxis: { type: 'category', data: rows.map((row) => String(row.brandName)) },
    series: [
      {
        type: 'bar',
        barMaxWidth: 24,
        data: rows.map((row) => Number(row.grossMarginCents) / 100),
      },
    ],
  }
})

const cashflowChannelOption = computed<EChartsOption>(() => {
  const rows = cashflow.value?.channelDistribution ?? []
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c} 元' },
    legend: { bottom: 0 },
    series: [
      {
        type: 'pie',
        radius: ['40%', '68%'],
        center: ['50%', '44%'],
        data: rows.map((row) => ({ name: String(row.payChannel), value: Number(row.amountCents) / 100 })),
      },
    ],
  }
})

const riskAgingOption = computed<EChartsOption>(() => {
  const rows = risk.value?.agingBuckets ?? []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 56, right: 24, top: 24, bottom: 28 },
    xAxis: { type: 'category', data: rows.map((row) => String(row.bucket)) },
    yAxis: { type: 'value', name: '应收未收（元）' },
    series: [
      {
        type: 'bar',
        barMaxWidth: 34,
        data: rows.map((row) => Number(row.amountCents) / 100),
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
      `/api/analytics/finance/drilldown?${queryString({ drillType, marginCaliber: filter.marginCaliber })}`,
    )
    drawer.rows = result.rows
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载财务下钻明细失败')
  } finally {
    drawer.loading = false
  }
}

async function exportCsv() {
  exporting.value = true
  try {
    const drillType = activeSection.value === 'profit'
      ? 'NEGATIVE_MARGIN'
      : activeSection.value === 'risk'
        ? 'SPECIAL_DELIVERY'
        : 'RECONCILIATION_DIFF'
    const response = await fetch(`/api/analytics/export?${queryString({
      report: 'FINANCE',
      drillType,
      marginCaliber: filter.marginCaliber,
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
    anchor.download = `finance-analytics-${filter.period}.csv`
    anchor.click()
    URL.revokeObjectURL(url)
    ElMessage.success('财务分析 CSV 已导出并写入敏感读审计')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

watch(() => [filter.period, filter.storeId, filter.brandId, filter.marginCaliber, filter.consolidated], loadAll)
watch(() => session.user?.storeId, loadAll)
onMounted(loadAll)
</script>

<template>
  <div class="analytics-page">
    <div class="page-head">
      <div>
        <h2>财务分析</h2>
        <p>双口径单车毛利、现金流、特批放车风控敞口与关账合规。</p>
      </div>
      <div class="actions">
        <el-button :loading="loading" @click="loadAll">刷新</el-button>
        <el-button type="primary" :loading="exporting" @click="exportCsv">导出 CSV</el-button>
      </div>
    </div>

    <el-card v-if="!canViewFinance" class="forbidden-card">
      <el-empty description="当前角色不可查看财务分析" />
    </el-card>

    <template v-else>
      <el-card class="filter-card">
        <el-form :inline="true" class="filter-form" @submit.prevent="loadAll">
          <el-form-item label="账期">
            <el-input v-model="filter.period" placeholder="YYYY-MM" style="width: 120px" />
          </el-form-item>
          <el-form-item label="门店 ID">
            <el-input v-model="filter.storeId" clearable placeholder="按权限范围" style="width: 130px" />
          </el-form-item>
          <el-form-item label="品牌 ID">
            <el-input v-model="filter.brandId" clearable placeholder="全部品牌" style="width: 120px" />
          </el-form-item>
          <el-form-item label="毛利口径">
            <el-select v-model="filter.marginCaliber" style="width: 180px">
              <el-option label="交车账期快照毛利" value="SNAPSHOT" />
              <el-option label="动态累计毛利" value="DYNAMIC" />
            </el-select>
          </el-form-item>
          <el-form-item label="视角">
            <el-switch
              v-model="filter.consolidated"
              active-text="集团合并"
              inactive-text="单店考核"
            />
          </el-form-item>
        </el-form>
        <el-alert
          v-if="filter.consolidated"
          type="info"
          :closable="false"
          show-icon
          title="已抵消内部往来：集团合并口径自动过滤内部调拨应收与内部交易。"
        />
      </el-card>

      <el-tabs v-model="activeSection" class="tabs">
        <el-tab-pane label="盈利与毛利" name="profit">
          <template v-if="profit">
            <div class="metric-grid">
              <el-card v-for="metric in profit.metrics" :key="metric.code" class="metric-card">
                <div class="metric-label">{{ metric.label }}</div>
                <strong>{{ metricText(metric) }}</strong>
              </el-card>
            </div>
            <el-row :gutter="16" class="chart-row">
              <el-col :xs="24" :lg="14">
                <el-card>
                  <template #header>月度收入与毛利趋势（{{ profit.marginCaliber }}）</template>
                  <AnalyticsChart :option="profitTrendOption" aria-label="财务毛利趋势图" />
                </el-card>
              </el-col>
              <el-col :xs="24" :lg="10">
                <el-card>
                  <template #header>品牌毛利排行</template>
                  <AnalyticsChart :option="brandRankingOption" aria-label="品牌毛利排行图" />
                </el-card>
              </el-col>
            </el-row>
            <el-row :gutter="16" class="chart-row">
              <el-col :xs="24" :lg="12">
                <el-card>
                  <template #header>
                    <div class="card-head">
                      <span>负毛利 / 低毛利预警（{{ profit.alerts.length }} 台）</span>
                      <el-button link type="primary" @click="openDrilldown('NEGATIVE_MARGIN', '负毛利单车成本下钻')">
                        成本构成下钻
                      </el-button>
                    </div>
                  </template>
                  <el-table :data="profit.alerts" size="small" max-height="300" empty-text="暂无预警车辆">
                    <el-table-column prop="vin" label="VIN" min-width="150" />
                    <el-table-column prop="brandName" label="品牌" width="90" />
                    <el-table-column label="收入" width="120">
                      <template #default="{ row }"><MoneyText :cents="row.revenueCents" /></template>
                    </el-table-column>
                    <el-table-column label="毛利" width="120">
                      <template #default="{ row }"><MoneyText :cents="row.grossMarginCents" /></template>
                    </el-table-column>
                    <el-table-column label="毛利率" width="90">
                      <template #default="{ row }">
                        {{ row.grossMarginRate === null || row.grossMarginRate === undefined ? '-' : `${(Number(row.grossMarginRate) * 100).toFixed(2)}%` }}
                      </template>
                    </el-table-column>
                  </el-table>
                </el-card>
              </el-col>
              <el-col :xs="24" :lg="12">
                <el-card>
                  <template #header>成本结构拆解</template>
                  <el-table :data="profit.costStructure" size="small" empty-text="暂无成本数据">
                    <el-table-column prop="costType" label="成本类型" />
                    <el-table-column label="金额" width="140">
                      <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
                    </el-table-column>
                    <el-table-column label="占比" width="100">
                      <template #default="{ row }">
                        {{ row.ratio === null || row.ratio === undefined ? '-' : `${(Number(row.ratio) * 100).toFixed(1)}%` }}
                      </template>
                    </el-table-column>
                  </el-table>
                </el-card>
              </el-col>
            </el-row>
          </template>
        </el-tab-pane>

        <el-tab-pane label="现金流" name="cashflow">
          <template v-if="cashflow">
            <div class="metric-grid">
              <el-card v-for="metric in cashflow.metrics" :key="metric.code" class="metric-card">
                <div class="metric-label">{{ metric.label }}</div>
                <strong>{{ metricText(metric) }}</strong>
              </el-card>
            </div>
            <el-row :gutter="16" class="chart-row">
              <el-col :xs="24" :lg="10">
                <el-card>
                  <template #header>支付渠道分布</template>
                  <AnalyticsChart :option="cashflowChannelOption" aria-label="支付渠道分布图" />
                </el-card>
              </el-col>
              <el-col :xs="24" :lg="14">
                <el-card>
                  <template #header>待出纳复核在途（{{ cashflow.pendingReviews.length }} 笔）</template>
                  <el-table :data="cashflow.pendingReviews" size="small" max-height="300" empty-text="暂无待复核支付">
                    <el-table-column prop="payOrderNo" label="支付单号" min-width="160" />
                    <el-table-column prop="payChannel" label="渠道" width="120" />
                    <el-table-column label="金额" width="130">
                      <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
                    </el-table-column>
                    <el-table-column prop="pendingHours" label="等待(小时)" width="100" />
                    <el-table-column label="超24h" width="90">
                      <template #default="{ row }">
                        <el-tag :type="row.overdue24h ? 'danger' : 'success'" size="small">
                          {{ row.overdue24h ? '超时' : '正常' }}
                        </el-tag>
                      </template>
                    </el-table-column>
                  </el-table>
                </el-card>
              </el-col>
            </el-row>
            <el-card class="table-card">
              <template #header>退款明细（{{ cashflow.refunds.length }} 笔）</template>
              <el-table :data="cashflow.refunds" size="small" empty-text="暂无退款">
                <el-table-column prop="refundNo" label="退款单号" min-width="160" />
                <el-table-column prop="bizType" label="业务类型" width="140" />
                <el-table-column label="退款金额" width="130">
                  <template #default="{ row }"><MoneyText :cents="row.refundCents" /></template>
                </el-table-column>
                <el-table-column label="违约金留存" width="130">
                  <template #default="{ row }"><MoneyText :cents="row.penaltyCents" /></template>
                </el-table-column>
                <el-table-column prop="status" label="状态" width="100" />
              </el-table>
            </el-card>
          </template>
        </el-tab-pane>

        <el-tab-pane label="风控敞口" name="risk">
          <template v-if="risk">
            <div class="metric-grid">
              <el-card v-for="metric in risk.metrics" :key="metric.code" class="metric-card">
                <div class="metric-label">{{ metric.label }}</div>
                <strong>{{ metricText(metric) }}</strong>
              </el-card>
            </div>
            <el-row :gutter="16" class="chart-row">
              <el-col :xs="24" :lg="10">
                <el-card>
                  <template #header>应收账龄分布</template>
                  <AnalyticsChart :option="riskAgingOption" aria-label="应收账龄分布图" />
                </el-card>
              </el-col>
              <el-col :xs="24" :lg="14">
                <el-card>
                  <template #header>
                    <div class="card-head">
                      <span>SPECIAL_DELIVERY 特批放车敞口（{{ risk.specialDeliveryExposures.length }} 条）</span>
                      <el-button link type="primary" @click="openDrilldown('SPECIAL_DELIVERY', '特批放车敞口下钻')">
                        敞口下钻
                      </el-button>
                    </div>
                  </template>
                  <el-table :data="risk.specialDeliveryExposures" size="small" max-height="320" empty-text="暂无特批敞口">
                    <el-table-column prop="orderNo" label="订单号" min-width="160" />
                    <el-table-column prop="vin" label="VIN" min-width="150" />
                    <el-table-column prop="deliveryApprovalId" label="审批实例" width="130" />
                    <el-table-column label="未结金额" width="130">
                      <template #default="{ row }"><MoneyText :cents="row.outstandingCents" /></template>
                    </el-table-column>
                    <el-table-column label="合格证已移交" width="120">
                      <template #default="{ row }">
                        <el-tag :type="row.certificateHandedOver ? 'success' : 'warning'" size="small">
                          {{ row.certificateHandedOver ? '已移交' : '延期未交' }}
                        </el-tag>
                      </template>
                    </el-table-column>
                  </el-table>
                </el-card>
              </el-col>
            </el-row>
          </template>
        </el-tab-pane>

        <el-tab-pane label="关账合规" name="compliance">
          <template v-if="compliance">
            <el-card class="table-card">
              <template #header>门店关账矩阵</template>
              <el-table :data="compliance.periodMatrix" size="small" empty-text="暂无账期记录">
                <el-table-column prop="store_name" label="门店" min-width="150" />
                <el-table-column prop="period_month" label="账期" width="110" />
                <el-table-column prop="status" label="状态" width="120" />
                <el-table-column prop="reopen_count" label="反关账次数" width="120" />
                <el-table-column prop="reopen_reason" label="反关账原因" min-width="200" />
              </el-table>
            </el-card>
            <el-row :gutter="16" class="chart-row top-gap">
              <el-col :xs="24" :lg="8">
                <el-card>
                  <template #header>交车开票率</template>
                  <el-table :data="compliance.invoiceStats" size="small">
                    <el-table-column prop="deliveryCount" label="交车台数" />
                    <el-table-column prop="invoicedCount" label="已开票" />
                    <el-table-column label="开票率">
                      <template #default="{ row }">
                        {{ row.deliveryInvoiceRate === null || row.deliveryInvoiceRate === undefined ? '-' : `${(Number(row.deliveryInvoiceRate) * 100).toFixed(1)}%` }}
                      </template>
                    </el-table-column>
                    <el-table-column label="开票金额">
                      <template #default="{ row }"><MoneyText :cents="row.invoiceAmountCents" /></template>
                    </el-table-column>
                  </el-table>
                </el-card>
              </el-col>
              <el-col :xs="24" :lg="8">
                <el-card>
                  <template #header>
                    <div class="card-head">
                      <span>日终对账摘要</span>
                      <el-button link type="primary" @click="openDrilldown('RECONCILIATION_DIFF', '对账差异下钻')">
                        差异下钻
                      </el-button>
                    </div>
                  </template>
                  <el-table :data="compliance.reconciliationSummary" size="small" empty-text="暂无对账批次">
                    <el-table-column prop="batch_no" label="批次" min-width="130" />
                    <el-table-column prop="status" label="状态" width="100" />
                    <el-table-column label="差异金额">
                      <template #default="{ row }"><MoneyText :cents="row.diffCents" /></template>
                    </el-table-column>
                  </el-table>
                </el-card>
              </el-col>
              <el-col :xs="24" :lg="8">
                <el-card>
                  <template #header>供应商应付摘要</template>
                  <el-table :data="compliance.payableSummary" size="small" empty-text="暂无应付">
                    <el-table-column prop="status" label="状态" width="110" />
                    <el-table-column prop="count" label="笔数" width="70" />
                    <el-table-column label="未付金额">
                      <template #default="{ row }"><MoneyText :cents="row.outstandingCents" /></template>
                    </el-table-column>
                  </el-table>
                </el-card>
              </el-col>
            </el-row>
          </template>
        </el-tab-pane>
      </el-tabs>
    </template>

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
.chart-row {
  margin-bottom: var(--space-4);
}
.chart-row .el-col {
  margin-bottom: var(--space-4);
}
.table-card {
  margin-top: var(--space-2);
}
.top-gap {
  margin-top: var(--space-4);
}
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}
.forbidden-card {
  margin-top: var(--space-6);
}
</style>
