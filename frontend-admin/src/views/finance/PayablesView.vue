<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import MoneyInput from '../../components/MoneyInput.vue'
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

interface Payable {
  id: string
  payable_no: string
  store_id: string
  supplier_id?: string
  supplier_name?: string
  po_no?: string
  receipt_no?: string
  original_amount_cents: string
  adjusted_amount_cents: string
  paid_amount_cents: string
  status: string
  due_date?: string
  paid_at?: string
  closed_at?: string
  created_at: string
  payments?: Array<Record<string, unknown>>
}

const payables = ref<Payable[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const selected = ref<Payable | null>(null)
const detailVisible = ref(false)
const payVisible = ref(false)
const form = reactive({ amountCents: 1, voucherNote: '', voucherFileId: '' })
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaults: { supplierId: '', overdueOnly: false },
  defaultTimeField: 'createdAt',
})
const hasNext = computed(() => payables.value.length >= query.size)
const summaryMethod = createSummaryMethod({
  moneyProps: ['adjusted_amount_cents', 'paid_amount_cents'],
})
const statusOptions = [
  { label: '未付', value: 'UNPAID' },
  { label: '部分付款', value: 'PARTIAL_PAID' },
  { label: '已付清', value: 'PAID' },
  { label: '已关闭', value: 'CLOSED' },
]
const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '到期日', value: 'dueDate' },
  { label: '付清时间', value: 'paidAt' },
]

async function load() {
  loading.value = true
  try {
    const data = await api<PageResult<Payable>>(
      `/api/finance/payables?${buildQueryParams().toString()}`,
    )
    payables.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载应付失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await api<PageResult<Payable>>(
      `/api/finance/payables?${buildCountParams().toString()}`,
    )
    count.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    countLoading.value = false
  }
}

async function handleSearch() {
  count.value = null
  await search()
  await load()
}

async function handleReset() {
  count.value = null
  await reset()
  await nextTick()
  tableRef.value?.clearSort()
  await load()
}

async function handleSortChange({ prop, order }: TableSortChange) {
  await setSort(prop, order ?? null)
  await load()
}

async function exportCsv() {
  exporting.value = true
  try {
    const queryString = buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/finance/payables/export${queryString ? `?${queryString}` : ''}`,
      'finance_payables.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function openDetail(row: Payable) {
  try {
    selected.value = await api<Payable>(`/api/finance/payables/${row.id}`)
    detailVisible.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载详情失败')
  }
}

function openPay(row: Payable) {
  selected.value = row
  form.amountCents = Number(row.adjusted_amount_cents) - Number(row.paid_amount_cents)
  form.voucherNote = ''
  form.voucherFileId = ''
  payVisible.value = true
}

async function submitPayment() {
  if (!selected.value) return
  try {
    await api(`/api/finance/payables/${selected.value.id}/payments`, {
      method: 'POST',
      body: JSON.stringify({
        amountCents: form.amountCents,
        voucherNote: form.voucherNote,
        voucherFileId: form.voucherFileId ? Number(form.voucherFileId) : null,
      }),
    })
    ElMessage.success('付款已登记，已写入资金流水')
    payVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '付款登记失败')
  }
}

function outstanding(row: Payable) {
  return Number(row.adjusted_amount_cents) - Number(row.paid_amount_cents)
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>应付管理</h2>
        <p>配件采购收货生成应付；财务登记对公付款并写入实付流水。</p>
      </div>
      <div class="actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <template #header>应付单列表</template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="应付单号/供应商/业务单号"
        :status-options="statusOptions"
        :time-field-options="timeFieldOptions"
        :show-export="true"
        :exporting="exporting"
        @search="handleSearch"
        @reset="handleReset"
        @export="exportCsv"
      >
        <template #extra>
          <el-form-item>
            <el-input
              v-model="query.supplierId"
              clearable
              placeholder="供应商 ID"
              style="width: 130px"
            />
          </el-form-item>
          <el-form-item>
            <el-checkbox v-model="query.overdueOnly">仅看逾期</el-checkbox>
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="payables"
        size="small"
        empty-text="暂无应付单"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="payable_no" label="应付单号" min-width="190" sortable="custom" />
        <el-table-column prop="store_id" label="归属门店" width="100" sortable="custom" />
        <el-table-column prop="supplier_name" label="供应商" min-width="160" />
        <el-table-column prop="po_no" label="采购单号" min-width="180" />
        <el-table-column prop="adjusted_amount_cents" label="应付金额" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.adjusted_amount_cents" /></template>
        </el-table-column>
        <el-table-column prop="paid_amount_cents" label="已付" width="120" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.paid_amount_cents" /></template>
        </el-table-column>
        <el-table-column prop="outstanding" label="未付" width="120" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="outstanding(row)" /></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="130" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="190">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button
              v-if="['UNPAID', 'PARTIAL_PAID'].includes(row.status)"
              link
              type="success"
              @click="openPay(row)"
            >
              登记付款
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="count" :loading="countLoading" @request="loadCount" />
        <DocumentPager
          v-model:page="query.page"
          v-model:size="query.size"
          :has-next="hasNext"
          :loading="loading"
          @change="load"
        />
      </div>
    </el-card>

    <el-drawer v-model="detailVisible" title="应付详情" direction="rtl" size="66%">
      <template v-if="selected">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="应付单号">{{ selected.payable_no }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <StatusTag :status="selected.status" />
          </el-descriptions-item>
          <el-descriptions-item label="供应商">{{ selected.supplier_name }}</el-descriptions-item>
          <el-descriptions-item label="采购单">{{ selected.po_no }}</el-descriptions-item>
          <el-descriptions-item label="收货单">{{ selected.receipt_no }}</el-descriptions-item>
          <el-descriptions-item label="原始应付">
            <MoneyText :cents="selected.original_amount_cents" />
          </el-descriptions-item>
          <el-descriptions-item label="退货冲减后">
            <MoneyText :cents="selected.adjusted_amount_cents" />
          </el-descriptions-item>
          <el-descriptions-item label="已付">
            <MoneyText :cents="selected.paid_amount_cents" />
          </el-descriptions-item>
        </el-descriptions>
        <el-table :data="selected.payments ?? []" size="small" class="dialog-table">
          <el-table-column prop="pay_order_no" label="付款单号" min-width="180" sortable />
          <el-table-column prop="amount_cents" label="金额" width="120" sortable>
            <template #default="{ row }"><MoneyText :cents="row.amount_cents" /></template>
          </el-table-column>
          <el-table-column prop="voucher_note" label="回单备注" min-width="160" sortable />
          <el-table-column prop="created_at" label="登记时间" min-width="170" sortable />
        </el-table>
      </template>
    </el-drawer>

    <el-dialog v-model="payVisible" title="登记对公付款" width="480px">
      <el-form label-width="110px">
        <el-form-item label="付款金额"><MoneyInput v-model="form.amountCents" :min="1" /></el-form-item>
        <el-form-item label="回单备注"><el-input v-model="form.voucherNote" /></el-form-item>
        <el-form-item label="回单文件 ID">
          <el-input v-model="form.voucherFileId" placeholder="可选" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="payVisible = false">取消</el-button>
        <el-button type="primary" @click="submitPayment">确认登记</el-button>
      </template>
    </el-dialog>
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
.actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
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
.dialog-table {
  margin-top: var(--space-3);
}
</style>
