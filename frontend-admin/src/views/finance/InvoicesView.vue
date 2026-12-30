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

interface Invoice {
  id: string
  biz_type: string
  biz_id: string
  invoice_type: string
  invoice_no: string
  buyer_name: string
  amount_cents: string
  tax_cents: string
  status: string
  accounting_period: string
  issued_at?: string
  voided_at?: string
  red_dashed_at?: string
  original_invoice_id?: string
  archive_ref?: string
  vehicle_order_no?: string
  work_order_no?: string
  receipt_no?: string
}

const invoices = ref<Invoice[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const issueVisible = ref(false)
const inputVisible = ref(false)
const actionVisible = ref(false)
const actionType = ref<'red-flush' | 'void' | 'reissue'>('red-flush')
const target = ref<Invoice | null>(null)
const issueForm = reactive({ bizType: 'WORK_ORDER', bizId: '', invoiceType: 'VAT_NORMAL', taxRate: 0.13 })
const inputForm = reactive({
  bizId: '',
  invoiceType: 'VAT_SPECIAL',
  invoiceCode: '',
  invoiceNo: '',
  sellerName: '',
  sellerTaxNo: '',
  amountCents: 0,
  taxCents: 0,
  archiveRef: '',
})
const reason = ref('')
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaults: { direction: 'OUTPUT', bizType: '', accountingPeriod: '' },
  defaultTimeField: 'issuedAt',
})
const hasNext = computed(() => invoices.value.length >= query.size)
const summaryMethod = createSummaryMethod({ moneyProps: ['amount_cents', 'tax_cents'] })
const directionOptions = [
  { label: '销项发票', value: 'OUTPUT' },
  { label: '进项发票', value: 'INPUT' },
]
const statusOptions = [
  { label: '已开具', value: 'ISSUED' },
  { label: '已红冲', value: 'RED_DASHED' },
  { label: '已作废', value: 'VOIDED' },
  { label: '已登记', value: 'REGISTERED' },
]
const bizTypeOptions = [
  { label: '维保工单', value: 'WORK_ORDER' },
  { label: '整车销售', value: 'VEHICLE_SALES' },
  { label: '配件采购收货', value: 'PART_PURCHASE_RECEIPT' },
  { label: '整车采购', value: 'VEHICLE_PURCHASE' },
]
const timeFieldOptions = [
  { label: '开票时间', value: 'issuedAt' },
  { label: '创建时间', value: 'createdAt' },
]

async function load() {
  loading.value = true
  try {
    const data = await api<PageResult<Invoice>>(
      `/api/finance/invoices?${buildQueryParams().toString()}`,
    )
    invoices.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载发票失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await api<PageResult<Invoice>>(
      `/api/finance/invoices?${buildCountParams().toString()}`,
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
      `/api/finance/invoices/export${queryString ? `?${queryString}` : ''}`,
      'finance_invoices.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function issue() {
  try {
    await api('/api/finance/invoices', {
      method: 'POST',
      body: JSON.stringify({
        bizType: issueForm.bizType,
        bizId: Number(issueForm.bizId),
        invoiceType: issueForm.invoiceType,
        taxRate: issueForm.taxRate,
      }),
    })
    ElMessage.success('发票已开具')
    issueVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '开票失败')
  }
}

async function registerInput() {
  try {
    await api('/api/finance/invoices/input', {
      method: 'POST',
      body: JSON.stringify({
        bizType: 'PART_PURCHASE_RECEIPT',
        bizId: Number(inputForm.bizId),
        invoiceType: inputForm.invoiceType,
        invoiceCode: inputForm.invoiceCode,
        invoiceNo: inputForm.invoiceNo,
        sellerName: inputForm.sellerName,
        sellerTaxNo: inputForm.sellerTaxNo,
        amountCents: inputForm.amountCents,
        taxCents: inputForm.taxCents,
        archiveRef: inputForm.archiveRef,
      }),
    })
    ElMessage.success('进项发票已登记')
    inputVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '登记失败')
  }
}

function openAction(row: Invoice, type: 'red-flush' | 'void' | 'reissue') {
  target.value = row
  actionType.value = type
  reason.value = ''
  actionVisible.value = true
}

async function submitAction() {
  if (!target.value) return
  try {
    if (actionType.value === 'reissue') {
      await api(`/api/finance/invoices/${target.value.id}/reissue`, { method: 'POST' })
    } else {
      await api(`/api/finance/invoices/${target.value.id}/${actionType.value}`, {
        method: 'POST',
        body: JSON.stringify({ reason: reason.value }),
      })
    }
    ElMessage.success('操作成功')
    actionVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

function bizNo(row: Invoice) {
  return row.vehicle_order_no || row.work_order_no || row.receipt_no || row.biz_id
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>发票管理</h2>
        <p>销项发票开具、整张红冲、当期作废、重开；进项发票只登记归档。</p>
      </div>
      <div class="actions">
        <el-button v-if="query.direction === 'OUTPUT'" type="primary" @click="issueVisible = true">
          开具发票
        </el-button>
        <el-button v-else type="primary" @click="inputVisible = true">登记进项发票</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <template #header>发票列表</template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="发票号/抬头/业务单号"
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
            <el-select v-model="query.direction" style="width: 130px" @change="handleSearch">
              <el-option
                v-for="option in directionOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-select v-model="query.bizType" clearable placeholder="业务类型" style="width: 150px">
              <el-option
                v-for="option in bizTypeOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-input
              v-model="query.accountingPeriod"
              clearable
              placeholder="账期 YYYY-MM"
              style="width: 130px"
            />
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="invoices"
        size="small"
        empty-text="暂无发票"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="invoice_no" label="发票号" min-width="210" sortable="custom" />
        <el-table-column prop="biz_type" label="业务类型" width="150" sortable="custom" />
        <el-table-column prop="biz_id" label="业务单号" min-width="150" sortable="custom">
          <template #default="{ row }">{{ bizNo(row) }}</template>
        </el-table-column>
        <el-table-column prop="buyer_name" label="购方/销方" min-width="140" sortable="custom" />
        <el-table-column prop="amount_cents" label="不含税金额" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.amount_cents" /></template>
        </el-table-column>
        <el-table-column prop="tax_cents" label="税额" width="110" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.tax_cents" /></template>
        </el-table-column>
        <el-table-column prop="accounting_period" label="账期" width="100" sortable="custom" />
        <el-table-column prop="status" label="状态" width="120" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="260">
          <template #default="{ row }">
            <template v-if="query.direction === 'OUTPUT' && row.status === 'ISSUED'">
              <el-button link type="warning" @click="openAction(row, 'red-flush')">红冲</el-button>
              <el-button link type="danger" @click="openAction(row, 'void')">作废</el-button>
            </template>
            <el-button
              v-if="query.direction === 'OUTPUT' && ['RED_DASHED', 'VOIDED'].includes(row.status)"
              link
              type="primary"
              @click="openAction(row, 'reissue')"
            >
              重开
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

    <el-dialog v-model="issueVisible" title="开具销项发票" width="480px">
      <el-form label-width="110px">
        <el-form-item label="业务类型">
          <el-select v-model="issueForm.bizType">
            <el-option label="维保工单" value="WORK_ORDER" />
            <el-option label="整车销售" value="VEHICLE_SALES" />
          </el-select>
        </el-form-item>
        <el-form-item label="业务 ID"><el-input v-model="issueForm.bizId" /></el-form-item>
        <el-form-item label="发票类型">
          <el-select v-model="issueForm.invoiceType">
            <el-option label="增值税普通发票" value="VAT_NORMAL" />
            <el-option label="增值税专用发票" value="VAT_SPECIAL" />
            <el-option label="机动车统一发票" value="MOTOR_VEHICLE_UNIFIED" />
          </el-select>
        </el-form-item>
        <el-form-item label="税率">
          <el-input-number v-model="issueForm.taxRate" :step="0.01" :min="0" :max="0.99" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="issueVisible = false">取消</el-button>
        <el-button type="primary" @click="issue">确认开票</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="inputVisible" title="登记采购进项发票" width="560px">
      <el-form label-width="110px">
        <el-form-item label="收货单 ID"><el-input v-model="inputForm.bizId" /></el-form-item>
        <el-form-item label="发票代码"><el-input v-model="inputForm.invoiceCode" /></el-form-item>
        <el-form-item label="发票号码"><el-input v-model="inputForm.invoiceNo" /></el-form-item>
        <el-form-item label="销方名称"><el-input v-model="inputForm.sellerName" /></el-form-item>
        <el-form-item label="销方税号"><el-input v-model="inputForm.sellerTaxNo" /></el-form-item>
        <el-form-item label="不含税金额"><MoneyInput v-model="inputForm.amountCents" :min="0" /></el-form-item>
        <el-form-item label="税额"><MoneyInput v-model="inputForm.taxCents" :min="0" /></el-form-item>
        <el-form-item label="归档引用"><el-input v-model="inputForm.archiveRef" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="inputVisible = false">取消</el-button>
        <el-button type="primary" @click="registerInput">确认登记</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="actionVisible"
      :title="actionType === 'red-flush' ? '红冲发票' : actionType === 'void' ? '作废发票' : '重开发票'"
      width="460px"
    >
      <el-form v-if="actionType !== 'reissue'" label-width="90px">
        <el-form-item label="原因"><el-input v-model="reason" type="textarea" /></el-form-item>
      </el-form>
      <p v-else>将按当前业务金额生成新发票并关联原发票。</p>
      <template #footer>
        <el-button @click="actionVisible = false">取消</el-button>
        <el-button type="primary" @click="submitAction">确认</el-button>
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
</style>
