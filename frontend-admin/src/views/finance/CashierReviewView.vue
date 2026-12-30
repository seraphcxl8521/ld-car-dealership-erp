<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { PaymentOrder } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { createSummaryMethod } from '../../utils/tableSummary'

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  summary?: Record<string, string | number | null | undefined>
}

interface ReceivableRow {
  id: string
  storeId: string
  arNo: string
  bizType: string
  bizId: string
  payerName: string
  feeCategory: string
  receivableCents: string
  receivedCents: string
  status: string
  dueDate?: string
  paidAt?: string
  createdAt: string
}

interface PaymentTxnRow {
  id: string
  storeId: string
  txnNo: string
  direction: string
  payChannel: string
  payOrderId: string
  arId?: string
  payableId?: string
  amountCents: string
  operatorId: string
  occurredAt: string
  accountingPeriod?: string
  createdAt: string
}

const activeTab = ref<'queue' | 'receivables' | 'payments' | 'txns'>('queue')

const queue = ref<PaymentOrder[]>([])
const queueLoading = ref(false)
const confirming = ref<string | null>(null)
const rejecting = ref<string | null>(null)
const queueFilter = reactive({ timeField: 'createdAt', dateRange: [] as string[] })

const receivables = ref<ReceivableRow[]>([])
const receivableCount = ref<number | null>(null)
const receivableCountLoading = ref(false)
const receivableLoading = ref(false)
const receivableExporting = ref(false)
const arTableRef = ref<{ clearSort: () => void } | null>(null)
const payTableRef = ref<{ clearSort: () => void } | null>(null)
const txnTableRef = ref<{ clearSort: () => void } | null>(null)
const {
  query: arQuery,
  search: arSearch,
  reset: arReset,
  buildQueryParams: arParams,
  buildCountParams: arCountParams,
  setSort: arSetSort,
} = useDocumentQuery({
  defaults: { bizType: '', overdueOnly: false },
  defaultTimeField: 'createdAt',
})
const arHasNext = computed(() => receivables.value.length >= arQuery.size)
const arSummaryMethod = createSummaryMethod({ moneyProps: ['receivableCents', 'receivedCents'] })
const arStatusOptions = [
  { label: '未收', value: 'UNPAID' },
  { label: '部分收款', value: 'PARTIAL_PAID' },
  { label: '已结清', value: 'PAID' },
  { label: '已退款', value: 'REFUNDED' },
  { label: '已关闭', value: 'CLOSED' },
]
const arBizTypeOptions = [
  { label: '整车销售', value: 'VEHICLE_SALES' },
  { label: '维保工单', value: 'WORK_ORDER' },
  { label: '跨店调拨', value: 'TRANSFER' },
  { label: '对账补单', value: 'RECONCILIATION_SUPPLEMENT' },
]
const arTimeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '到期日', value: 'dueDate' },
  { label: '结清时间', value: 'paidAt' },
]

const payments = ref<PaymentOrder[]>([])
const paymentCount = ref<number | null>(null)
const paymentCountLoading = ref(false)
const paymentLoading = ref(false)
const paymentExporting = ref(false)
const {
  query: payQuery,
  search: paySearch,
  reset: payReset,
  buildQueryParams: payParams,
  buildCountParams: payCountParams,
  setSort: paySetSort,
} = useDocumentQuery({
  defaults: { payChannel: '' },
  defaultTimeField: 'createdAt',
})
const payHasNext = computed(() => payments.value.length >= payQuery.size)
const paySummaryMethod = createSummaryMethod({ moneyProps: ['amountCents'] })
const payStatusOptions = [
  { label: '初始化', value: 'INIT' },
  { label: '支付中', value: 'PAYING' },
  { label: '待出纳复核', value: 'PENDING_CASHIER_CONFIRM' },
  { label: '已入账', value: 'SUCCESS' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '失败', value: 'FAILED' },
  { label: '已关闭', value: 'CLOSED' },
]
const payChannelOptions = [
  { label: '银行转账', value: 'BANK_TRANSFER' },
  { label: 'POS 刷卡', value: 'POS' },
  { label: '微信聚合', value: 'AGG_WECHAT' },
  { label: '支付宝聚合', value: 'AGG_ALIPAY' },
  { label: '现金', value: 'CASH' },
]
const payTimeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '确认时间', value: 'confirmedAt' },
  { label: '支付成功时间', value: 'paidAt' },
]

const txns = ref<PaymentTxnRow[]>([])
const txnCount = ref<number | null>(null)
const txnCountLoading = ref(false)
const txnLoading = ref(false)
const txnExporting = ref(false)
const {
  query: txnQuery,
  search: txnSearch,
  reset: txnReset,
  buildQueryParams: txnParams,
  buildCountParams: txnCountParams,
  setSort: txnSetSort,
} = useDocumentQuery({
  defaults: { direction: '', payChannel: '', accountingPeriod: '' },
  defaultTimeField: 'occurredAt',
})
const txnHasNext = computed(() => txns.value.length >= txnQuery.size)
const txnSummaryMethod = createSummaryMethod({ moneyProps: ['amountCents'] })
const queueSummaryMethod = createSummaryMethod({ moneyProps: ['amountCents'] })
const txnDirectionOptions = [
  { label: '收款', value: 'IN' },
  { label: '付款/退款', value: 'OUT' },
]
const txnTimeFieldOptions = [
  { label: '发生时间', value: 'occurredAt' },
  { label: '创建时间', value: 'createdAt' },
]

async function loadQueue() {
  queueLoading.value = true
  try {
    const params = new URLSearchParams()
    if (queueFilter.timeField) params.set('timeField', queueFilter.timeField)
    if (queueFilter.dateRange.length === 2) {
      params.set('startDate', queueFilter.dateRange[0])
      params.set('endDate', queueFilter.dateRange[1])
    }
    const query = params.toString()
    queue.value = await api<PaymentOrder[]>(
      `/api/finance/cashier-queue${query ? `?${query}` : ''}`,
    )
  } catch (error) {
    queue.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    queueLoading.value = false
  }
}

async function confirm(row: PaymentOrder) {
  confirming.value = row.id
  try {
    await api<PaymentOrder>(`/api/finance/payments/${row.id}/confirm`, { method: 'POST' })
    ElMessage.success('已确认到账，销售订单将推进为已结清')
    await loadQueue()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '复核失败')
  } finally {
    confirming.value = null
  }
}

async function reject(row: PaymentOrder) {
  const reason = window.prompt('请输入驳回原因', '回单信息不完整')
  if (!reason || !reason.trim()) return
  rejecting.value = row.id
  try {
    await api<PaymentOrder>(`/api/finance/payments/${row.id}/reject`, {
      method: 'POST',
      body: JSON.stringify({ reason: reason.trim() }),
    })
    ElMessage.success('已驳回该线下收款单')
    await loadQueue()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '驳回失败')
  } finally {
    rejecting.value = null
  }
}

async function loadReceivables() {
  receivableLoading.value = true
  try {
    const data = await api<PageResult<ReceivableRow>>(
      `/api/finance/receivables?${arParams().toString()}`,
    )
    receivables.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载应收单失败')
  } finally {
    receivableLoading.value = false
  }
}

async function loadReceivableCount() {
  if (receivableCountLoading.value) return
  receivableCountLoading.value = true
  try {
    const result = await api<PageResult<ReceivableRow>>(
      `/api/finance/receivables?${arCountParams().toString()}`,
    )
    receivableCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    receivableCountLoading.value = false
  }
}

async function handleArSearch() {
  receivableCount.value = null
  await arSearch()
  await loadReceivables()
}

async function handleArReset() {
  receivableCount.value = null
  await arReset()
  await nextTick()
  arTableRef.value?.clearSort()
  await loadReceivables()
}

async function handleArSortChange({ prop, order }: TableSortChange) {
  await arSetSort(prop, order ?? null)
  await loadReceivables()
}

async function exportReceivables() {
  receivableExporting.value = true
  try {
    const query = arParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/finance/receivables/export${query ? `?${query}` : ''}`,
      'finance_receivables.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    receivableExporting.value = false
  }
}

async function loadPayments() {
  paymentLoading.value = true
  try {
    const data = await api<PageResult<PaymentOrder>>(
      `/api/finance/payment-orders?${payParams().toString()}`,
    )
    payments.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载支付单失败')
  } finally {
    paymentLoading.value = false
  }
}

async function loadPaymentCount() {
  if (paymentCountLoading.value) return
  paymentCountLoading.value = true
  try {
    const result = await api<PageResult<PaymentOrder>>(
      `/api/finance/payment-orders?${payCountParams().toString()}`,
    )
    paymentCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    paymentCountLoading.value = false
  }
}

async function handlePaySearch() {
  paymentCount.value = null
  await paySearch()
  await loadPayments()
}

async function handlePayReset() {
  paymentCount.value = null
  await payReset()
  await nextTick()
  payTableRef.value?.clearSort()
  await loadPayments()
}

async function handlePaySortChange({ prop, order }: TableSortChange) {
  await paySetSort(prop, order ?? null)
  await loadPayments()
}

async function exportPayments() {
  paymentExporting.value = true
  try {
    const query = payParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/finance/payment-orders/export${query ? `?${query}` : ''}`,
      'finance_payment_orders.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    paymentExporting.value = false
  }
}

async function loadTxns() {
  txnLoading.value = true
  try {
    const data = await api<PageResult<PaymentTxnRow>>(
      `/api/finance/payment-txns?${txnParams().toString()}`,
    )
    txns.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载资金流水失败')
  } finally {
    txnLoading.value = false
  }
}

async function loadTxnCount() {
  if (txnCountLoading.value) return
  txnCountLoading.value = true
  try {
    const result = await api<PageResult<PaymentTxnRow>>(
      `/api/finance/payment-txns?${txnCountParams().toString()}`,
    )
    txnCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    txnCountLoading.value = false
  }
}

async function handleTxnSearch() {
  txnCount.value = null
  await txnSearch()
  await loadTxns()
}

async function handleTxnReset() {
  txnCount.value = null
  await txnReset()
  await nextTick()
  txnTableRef.value?.clearSort()
  await loadTxns()
}

async function handleTxnSortChange({ prop, order }: TableSortChange) {
  await txnSetSort(prop, order ?? null)
  await loadTxns()
}

async function exportTxns() {
  txnExporting.value = true
  try {
    const query = txnParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/finance/payment-txns/export${query ? `?${query}` : ''}`,
      'finance_payment_txns.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    txnExporting.value = false
  }
}

function receivableOutstanding(row: ReceivableRow) {
  return Number(row.receivableCents) - Number(row.receivedCents)
}

async function handleTabChange(name: string | number) {
  if (name === 'queue') {
    await loadQueue()
    return
  }
  if (name === 'receivables') {
    receivableCount.value = null
    await arReset()
    await nextTick()
    arTableRef.value?.clearSort()
    await loadReceivables()
    return
  }
  if (name === 'payments') {
    paymentCount.value = null
    await payReset()
    await nextTick()
    payTableRef.value?.clearSort()
    await loadPayments()
    return
  }
  txnCount.value = null
  await txnReset()
  await nextTick()
  txnTableRef.value?.clearSort()
  await loadTxns()
}

onMounted(() => {
  void loadQueue()
})
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>收款与资金</h2>
        <p>线下转账出纳复核、应收单台账、支付单台账与实收实付资金流水统一查询。</p>
      </div>
    </div>

    <el-tabs v-model="activeTab" @tab-change="handleTabChange">
      <el-tab-pane label="出纳待复核" name="queue">
        <el-card class="table-card">
        <div class="tab-toolbar">
          <el-select v-model="queueFilter.timeField" style="width: 140px" @change="loadQueue">
            <el-option label="创建时间" value="createdAt" />
            <el-option label="复核时间" value="confirmedAt" />
            <el-option label="支付成功时间" value="paidAt" />
          </el-select>
          <el-date-picker
            v-model="queueFilter.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 260px"
            @change="loadQueue"
          />
          <el-button @click="loadQueue" :loading="queueLoading">刷新队列</el-button>
        </div>
        <el-table
          v-loading="queueLoading"
          :data="queue"
          size="small"
          empty-text="当前没有待复核收款单"
          show-summary
          :summary-method="queueSummaryMethod"
        >
          <el-table-column prop="payOrderNo" label="收款单号" min-width="200" sortable />
          <el-table-column prop="bizId" label="订单 ID" min-width="170" sortable />
          <el-table-column prop="payChannel" label="渠道" width="130" sortable />
          <el-table-column prop="amountCents" label="金额" width="140" sortable>
            <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="150" sortable>
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
          <el-table-column prop="voucherNote" label="回单说明" min-width="200" sortable />
          <el-table-column label="操作" width="190">
            <template #default="{ row }">
              <el-button
                type="primary"
                size="small"
                :loading="confirming === row.id"
                @click="confirm(row)"
              >
                确认到账
              </el-button>
              <el-button
                type="danger"
                plain
                size="small"
                :loading="rejecting === row.id"
                @click="reject(row)"
              >
                驳回
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="应收单台账" name="receivables">
        <el-card class="table-card">
        <DocumentFilterBar
          v-model:keyword="arQuery.keyword"
          v-model:status="arQuery.status"
          v-model:time-field="arQuery.timeField"
          v-model:date-range="arQuery.dateRange"
          keyword-placeholder="应收单号/业务单号/客户"
          :status-options="arStatusOptions"
          :time-field-options="arTimeFieldOptions"
          :show-export="true"
          :exporting="receivableExporting"
          @search="handleArSearch"
          @reset="handleArReset"
          @export="exportReceivables"
        >
          <template #extra>
            <el-form-item>
              <el-select v-model="arQuery.bizType" clearable placeholder="业务类型" style="width: 150px">
                <el-option
                  v-for="option in arBizTypeOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-checkbox v-model="arQuery.overdueOnly">仅看逾期</el-checkbox>
            </el-form-item>
          </template>
        </DocumentFilterBar>
        <el-table
          ref="arTableRef"
          v-loading="receivableLoading"
          :data="receivables"
          size="small"
          empty-text="暂无应收单"
          show-summary
          :summary-method="arSummaryMethod"
          :default-sort="sortDefault(arQuery.sortField, arQuery.sortOrder)"
          @sort-change="handleArSortChange"
        >
          <el-table-column prop="arNo" label="应收单号" min-width="200" sortable="custom" />
          <el-table-column prop="bizType" label="业务类型" width="140" sortable="custom" />
          <el-table-column prop="bizId" label="业务单据 ID" min-width="150" sortable="custom" />
          <el-table-column prop="payerName" label="付款方" min-width="130" sortable="custom" />
          <el-table-column prop="feeCategory" label="费用类别" width="140" sortable="custom" />
          <el-table-column prop="receivableCents" label="应收金额" width="130" sortable="custom">
            <template #default="{ row }"><MoneyText :cents="row.receivableCents" /></template>
          </el-table-column>
          <el-table-column prop="receivedCents" label="已收" width="120" sortable="custom">
            <template #default="{ row }"><MoneyText :cents="row.receivedCents" /></template>
          </el-table-column>
          <el-table-column prop="unpaid" label="未收" width="120" sortable="custom">
            <template #default="{ row }"><MoneyText :cents="receivableOutstanding(row)" /></template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="120" sortable="custom">
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
          <el-table-column prop="dueDate" label="到期日" width="120" sortable="custom" />
        </el-table>
        <div class="table-footer">
          <DocumentCountHint :count="receivableCount" :loading="receivableCountLoading" @request="loadReceivableCount" />
          <DocumentPager
            v-model:page="arQuery.page"
            v-model:size="arQuery.size"
            :has-next="arHasNext"
            :loading="receivableLoading"
            @change="loadReceivables"
          />
        </div>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="支付单台账" name="payments">
        <el-card class="table-card">
        <DocumentFilterBar
          v-model:keyword="payQuery.keyword"
          v-model:status="payQuery.status"
          v-model:time-field="payQuery.timeField"
          v-model:date-range="payQuery.dateRange"
          keyword-placeholder="支付单号/凭证备注"
          :status-options="payStatusOptions"
          :time-field-options="payTimeFieldOptions"
          :show-export="true"
          :exporting="paymentExporting"
          @search="handlePaySearch"
          @reset="handlePayReset"
          @export="exportPayments"
        >
          <template #extra>
            <el-form-item>
              <el-select v-model="payQuery.payChannel" clearable placeholder="支付渠道" style="width: 140px">
                <el-option
                  v-for="option in payChannelOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
            </el-form-item>
          </template>
        </DocumentFilterBar>
        <el-table
          ref="payTableRef"
          v-loading="paymentLoading"
          :data="payments"
          size="small"
          empty-text="暂无支付单"
          show-summary
          :summary-method="paySummaryMethod"
          :default-sort="sortDefault(payQuery.sortField, payQuery.sortOrder)"
          @sort-change="handlePaySortChange"
        >
          <el-table-column prop="payOrderNo" label="支付单号" min-width="200" sortable="custom" />
          <el-table-column prop="bizType" label="业务类型" width="140" sortable="custom" />
          <el-table-column prop="bizId" label="业务单据 ID" min-width="150" sortable="custom" />
          <el-table-column prop="payChannel" label="渠道" width="130" sortable="custom" />
          <el-table-column prop="amountCents" label="金额" width="140" sortable="custom">
            <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="150" sortable="custom">
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
          <el-table-column prop="voucherNote" label="回单说明" min-width="180" sortable="custom" />
          <el-table-column prop="createdAt" label="创建时间" min-width="170" sortable="custom" />
        </el-table>
        <div class="table-footer">
          <DocumentCountHint :count="paymentCount" :loading="paymentCountLoading" @request="loadPaymentCount" />
          <DocumentPager
            v-model:page="payQuery.page"
            v-model:size="payQuery.size"
            :has-next="payHasNext"
            :loading="paymentLoading"
            @change="loadPayments"
          />
        </div>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="实收实付流水" name="txns">
        <el-card class="table-card">
        <DocumentFilterBar
          v-model:keyword="txnQuery.keyword"
          v-model:time-field="txnQuery.timeField"
          v-model:date-range="txnQuery.dateRange"
          keyword-placeholder="流水号/单号"
          :time-field-options="txnTimeFieldOptions"
          :show-export="true"
          :exporting="txnExporting"
          @search="handleTxnSearch"
          @reset="handleTxnReset"
          @export="exportTxns"
        >
          <template #extra>
            <el-form-item>
              <el-select v-model="txnQuery.direction" clearable placeholder="资金方向" style="width: 130px">
                <el-option
                  v-for="option in txnDirectionOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-select v-model="txnQuery.payChannel" clearable placeholder="支付渠道" style="width: 130px">
                <el-option
                  v-for="option in payChannelOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-input
                v-model="txnQuery.accountingPeriod"
                clearable
                placeholder="账期 YYYY-MM"
                style="width: 130px"
              />
            </el-form-item>
          </template>
        </DocumentFilterBar>
        <el-table
          ref="txnTableRef"
          v-loading="txnLoading"
          :data="txns"
          size="small"
          empty-text="暂无资金流水"
          show-summary
          :summary-method="txnSummaryMethod"
          :default-sort="sortDefault(txnQuery.sortField, txnQuery.sortOrder)"
          @sort-change="handleTxnSortChange"
        >
          <el-table-column prop="txnNo" label="流水号" min-width="200" sortable="custom" />
          <el-table-column prop="direction" label="方向" width="80" sortable="custom" />
          <el-table-column prop="payChannel" label="渠道" width="130" sortable="custom" />
          <el-table-column prop="amountCents" label="金额" width="140" sortable="custom">
            <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
          </el-table-column>
          <el-table-column prop="accountingPeriod" label="账期" width="100" sortable="custom" />
          <el-table-column prop="payOrderId" label="支付单 ID" min-width="170" sortable="custom" />
          <el-table-column prop="occurredAt" label="发生时间" min-width="170" sortable="custom" />
        </el-table>
        <div class="table-footer">
          <DocumentCountHint :count="txnCount" :loading="txnCountLoading" @request="loadTxnCount" />
          <DocumentPager
            v-model:page="txnQuery.page"
            v-model:size="txnQuery.size"
            :has-next="txnHasNext"
            :loading="txnLoading"
            @change="loadTxns"
          />
        </div>
        </el-card>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: 18px;
}
.tab-toolbar {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
  margin-bottom: var(--space-3);
}
h2,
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
</style>
