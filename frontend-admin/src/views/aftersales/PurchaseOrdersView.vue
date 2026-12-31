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

interface Supplier {
  id: string
  supplierCode: string
  supplierName: string
  status: string
}

interface PurchaseOrder {
  id: string
  po_no: string
  purchase_scope: string
  store_id: string
  target_store_id: string
  settlement_owner: string
  supplier_id: string
  warehouse_id: string
  tax_included_total_cents: string
  freight_cents: string
  freight_allocated_cents: string
  status: string
  approved_at?: string
  expected_arrival_date?: string
  completed_at?: string
  cancelled_at?: string
  created_at: string
  supplier_name?: string
  ordered_qty?: number
  received_qty?: number
}

interface PurchaseItem {
  id: string
  part_sku_id: string
  qty: number
  received_qty: number
  tax_rate: string
  tax_included_price_cents: string
  tax_excluded_price_cents: string
  sku_code?: string
  sku_name?: string
}

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  summary?: Record<string, unknown> | null
}

const orders = ref<PurchaseOrder[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const suppliers = ref<Supplier[]>([])
const loading = ref(false)
const exporting = ref(false)
const creating = ref(false)
const createVisible = ref(false)
const detailVisible = ref(false)
const selected = ref<{ order: PurchaseOrder; items: PurchaseItem[] } | null>(null)
const receiveVisible = ref(false)
const receiveTarget = ref<PurchaseOrder | null>(null)
const receiveItems = ref<Array<{ poItemId: string; qty: number; freightAllocatedCents?: number }>>([])
const returnVisible = ref(false)
const returnTarget = ref<PurchaseOrder | null>(null)
const returnForm = reactive({ reason: '', batchId: '', qty: 1 })
const receiptRows = ref<Array<Record<string, unknown>>>([])

const tableRef = ref<{ clearSort: () => void } | null>(null)
const queryState = useDocumentQuery({
  defaultTimeField: 'createdAt',
  defaults: { supplierId: '' },
})
const filter = queryState.query
const hasNext = computed(() => orders.value.length >= filter.size)
const summaryMethod = createSummaryMethod({
  moneyProps: ['tax_included_total_cents', 'freight_cents'],
  countProps: ['received_qty'],
})

const statusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '待审批', value: 'PENDING_APPROVAL' },
  { label: '已批准', value: 'APPROVED' },
  { label: '部分收货', value: 'PARTIAL_RECEIVED' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已取消', value: 'CANCELLED' },
]

const timeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '审批通过时间', value: 'approvedAt' },
  { label: '预计到货日', value: 'expectedArrivalDate' },
  { label: '完成时间', value: 'completedAt' },
]

const form = reactive({
  purchaseScope: 'STORE',
  targetStoreId: '1102',
  settlementOwner: 'TARGET_STORE',
  supplierId: '6201',
  warehouseId: '5502',
  freightCents: 0,
  partSkuId: '4301',
  qty: 1,
  taxRate: 0.13,
  taxIncludedPriceCents: 11300,
  taxExcludedPriceCents: 10000,
})

async function load() {
  loading.value = true
  try {
    const params = queryState.buildQueryParams()
    const [page, supplierList] = await Promise.all([
      api<PageResult<PurchaseOrder>>(`/api/aftersales/purchase-orders?${params.toString()}`),
      api<Supplier[]>('/api/master/suppliers?status=ACTIVE').catch(() => []),
    ])
    orders.value = page.items
    suppliers.value = supplierList
  } catch (error) {
    orders.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载采购单失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const params = queryState.buildCountParams()
    const result = await api<PageResult<PurchaseOrder>>(
      `/api/aftersales/purchase-orders?${params.toString()}`,
    )
    count.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    countLoading.value = false
  }
}

async function search() {
  count.value = null
  await queryState.search()
  await load()
}

async function reset() {
  count.value = null
  await queryState.reset()
  await nextTick()
  tableRef.value?.clearSort()
  await load()
}

async function handleSortChange({ prop, order }: TableSortChange) {
  await queryState.setSort(prop, order ?? null)
  await load()
}

async function exportCsv() {
  exporting.value = true
  try {
    const params = queryState.buildQueryParams({ includePaging: false })
    await downloadCsv(
      `/api/aftersales/purchase-orders/export?${params.toString()}`,
      'aft_purchase_orders.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function create() {
  creating.value = true
  try {
    await api('/api/aftersales/purchase-orders', {
      method: 'POST',
      body: JSON.stringify({
        purchaseScope: form.purchaseScope,
        targetStoreId: Number(form.targetStoreId),
        settlementOwner: form.purchaseScope === 'STORE' ? 'TARGET_STORE' : form.settlementOwner,
        supplierId: Number(form.supplierId),
        warehouseId: Number(form.warehouseId),
        freightCents: form.freightCents,
        items: [
          {
            partSkuId: Number(form.partSkuId),
            qty: form.qty,
            taxRate: form.taxRate,
            taxIncludedPriceCents: form.taxIncludedPriceCents,
            taxExcludedPriceCents: form.taxExcludedPriceCents,
          },
        ],
      }),
    })
    ElMessage.success('采购单已创建')
    createVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建采购单失败')
  } finally {
    creating.value = false
  }
}

async function openDetail(row: PurchaseOrder) {
  try {
    selected.value = await api<{ order: PurchaseOrder; items: PurchaseItem[] }>(
      `/api/aftersales/purchase-orders/${row.id}`,
    )
    detailVisible.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载详情失败')
  }
}

async function submit(row: PurchaseOrder) {
  try {
    await api(`/api/aftersales/purchase-orders/${row.id}/submit`, { method: 'POST' })
    ElMessage.success('已提交审批')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交失败')
  }
}

async function cancel(row: PurchaseOrder) {
  try {
    await api(`/api/aftersales/purchase-orders/${row.id}/cancel`, {
      method: 'POST',
      body: JSON.stringify({ reason: '页面取消' }),
    })
    ElMessage.success('采购单已取消')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '取消失败')
  }
}

async function openReceive(row: PurchaseOrder) {
  const detail = await api<{ order: PurchaseOrder; items: PurchaseItem[] }>(
    `/api/aftersales/purchase-orders/${row.id}`,
  )
  receiveTarget.value = detail.order
  receiveItems.value = detail.items
    .filter((item) => item.received_qty < item.qty)
    .map((item) => ({ poItemId: item.id, qty: item.qty - item.received_qty }))
  receiveVisible.value = true
}

async function openReturnWithBatches(row: PurchaseOrder) {
  try {
    receiptRows.value = await api<Array<Record<string, unknown>>>(
      `/api/aftersales/purchase-orders/${row.id}/receipts`,
    )
    const available = receiptRows.value.filter((item) => Number(item.remaining_qty) > 0)
    if (!available.length) {
      ElMessage.warning('暂无可退货批次')
      return
    }
    openReturn(row)
    returnForm.batchId = String(available[0].batch_id ?? '')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载批次失败')
  }
}

async function confirmReceive() {
  if (!receiveTarget.value) return
  try {
    await api(`/api/aftersales/purchase-orders/${receiveTarget.value.id}/receipts`, {
      method: 'POST',
      body: JSON.stringify({ items: receiveItems.value }),
    })
    ElMessage.success('收货成功，已生成批次与应付')
    receiveVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '收货失败')
  }
}

function openReturn(row: PurchaseOrder) {
  returnTarget.value = row
  returnForm.reason = ''
  returnForm.batchId = ''
  returnForm.qty = 1
  returnVisible.value = true
}

async function confirmReturn() {
  if (!returnTarget.value) return
  try {
    await api(`/api/aftersales/purchase-orders/${returnTarget.value.id}/returns`, {
      method: 'POST',
      body: JSON.stringify({
        reason: returnForm.reason,
        items: [{ batchId: Number(returnForm.batchId), qty: returnForm.qty }],
      }),
    })
    ElMessage.success('退货成功，已冲减应付')
    returnVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '退货失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>配件采购</h2>
        <p>门店自采与集团集采：提交审批、分批收货、分摊运费并生成应付。</p>
      </div>
      <div class="head-actions">
        <el-button @click="load" :loading="loading">刷新</el-button>
        <el-button type="primary" @click="createVisible = true">新建采购单</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <DocumentFilterBar
        v-model:keyword="filter.keyword"
        v-model:status="filter.status"
        v-model:time-field="filter.timeField"
        v-model:date-range="filter.dateRange"
        keyword-placeholder="采购单号 / 供应商"
        :status-options="statusOptions"
        :time-field-options="timeFields"
        show-export
        :exporting="exporting"
        @search="search"
        @reset="reset"
        @export="exportCsv"
      >
        <template #extra>
          <el-form-item>
            <el-select
              v-model="filter.supplierId"
              placeholder="供应商"
              clearable
              filterable
              style="width: 170px"
            >
              <el-option
                v-for="supplier in suppliers"
                :key="supplier.id"
                :label="supplier.supplierName"
                :value="supplier.id"
              />
            </el-select>
          </el-form-item>
        </template>
      </DocumentFilterBar>

      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="orders"
        size="small"
        empty-text="暂无采购单"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(filter.sortField, filter.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="po_no" label="采购单号" min-width="190" sortable="custom" />
        <el-table-column prop="purchase_scope" label="模式" width="130" sortable="custom" />
        <el-table-column prop="supplier_name" label="供应商" min-width="160" />
        <el-table-column prop="tax_included_total_cents" label="含税金额" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.tax_included_total_cents" /></template>
        </el-table-column>
        <el-table-column prop="freight_cents" label="运费" width="110" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.freight_cents" /></template>
        </el-table-column>
        <el-table-column prop="received_qty" label="收货进度" width="110" sortable="custom">
          <template #default="{ row }">{{ row.received_qty ?? 0 }} / {{ row.ordered_qty ?? 0 }}</template>
        </el-table-column>
        <el-table-column prop="settlement_owner" label="应付归属" width="120" sortable="custom" />
        <el-table-column prop="status" label="状态" width="140" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="320">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button v-if="row.status === 'DRAFT'" link type="primary" @click="submit(row)">提交审批</el-button>
            <el-button v-if="['APPROVED', 'PARTIAL_RECEIVED'].includes(row.status)" link type="success" @click="openReceive(row)">收货</el-button>
            <el-button v-if="['PARTIAL_RECEIVED', 'COMPLETED'].includes(row.status)" link type="warning" @click="openReturnWithBatches(row)">退货</el-button>
            <el-button v-if="['DRAFT', 'PENDING_APPROVAL', 'APPROVED'].includes(row.status)" link type="danger" @click="cancel(row)">取消</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="count" :loading="countLoading" @request="loadCount" />
        <DocumentPager
          v-model:page="filter.page"
          v-model:size="filter.size"
          :has-next="hasNext"
          :loading="loading"
          @change="load"
        />
      </div>
    </el-card>

    <el-drawer v-model="createVisible" title="新建采购单" size="560px">
      <el-form label-width="110px" :model="form" @submit.prevent="create">
        <el-form-item label="采购模式">
          <el-select v-model="form.purchaseScope" style="width: 100%">
            <el-option label="门店自采" value="STORE" />
            <el-option label="集团集采" value="GROUP_CENTRAL" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标门店"><el-input v-model="form.targetStoreId" /></el-form-item>
        <el-form-item v-if="form.purchaseScope === 'GROUP_CENTRAL'" label="应付归属">
          <el-select v-model="form.settlementOwner" style="width: 100%">
            <el-option label="目标门店" value="TARGET_STORE" />
            <el-option label="集团" value="GROUP" />
          </el-select>
        </el-form-item>
        <el-form-item label="供应商">
          <el-select v-model="form.supplierId" style="width: 100%">
            <el-option
              v-for="supplier in suppliers"
              :key="supplier.id"
              :label="`${supplier.supplierName} / ${supplier.supplierCode}`"
              :value="supplier.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="入库仓"><el-input v-model="form.warehouseId" /></el-form-item>
        <el-form-item label="SKU"><el-input v-model="form.partSkuId" /></el-form-item>
        <el-form-item label="数量"><el-input-number v-model="form.qty" :min="1" /></el-form-item>
        <el-form-item label="含税单价">
          <MoneyInput v-model="form.taxIncludedPriceCents" :min="1" :step="100" />
        </el-form-item>
        <el-form-item label="不含税单价">
          <MoneyInput v-model="form.taxExcludedPriceCents" :min="1" :step="100" />
        </el-form-item>
        <el-form-item label="运费">
          <MoneyInput v-model="form.freightCents" :min="0" :step="100" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="create">创建采购单</el-button>
          <el-button @click="createVisible = false">取消</el-button>
        </el-form-item>
      </el-form>
    </el-drawer>

    <el-drawer v-model="detailVisible" title="采购单详情" direction="rtl" size="66%">
      <template v-if="selected">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="采购单号">{{ selected.order.po_no }}</el-descriptions-item>
          <el-descriptions-item label="状态"><StatusTag :status="selected.order.status" /></el-descriptions-item>
          <el-descriptions-item label="采购模式">{{ selected.order.purchase_scope }}</el-descriptions-item>
          <el-descriptions-item label="应付归属">{{ selected.order.settlement_owner }}</el-descriptions-item>
          <el-descriptions-item label="含税货款"><MoneyText :cents="selected.order.tax_included_total_cents" /></el-descriptions-item>
          <el-descriptions-item label="运费"><MoneyText :cents="selected.order.freight_cents" /></el-descriptions-item>
        </el-descriptions>
        <el-table :data="selected.items" size="small" class="dialog-table">
          <el-table-column prop="sku_name" label="配件" min-width="170" />
          <el-table-column prop="qty" label="订购" width="80" sortable />
          <el-table-column prop="received_qty" label="已收" width="80" sortable />
          <el-table-column prop="tax_included_price_cents" label="含税单价" width="120" sortable>
            <template #default="{ row }"><MoneyText :cents="row.tax_included_price_cents" /></template>
          </el-table-column>
          <el-table-column prop="tax_excluded_price_cents" label="不含税单价" width="120" sortable>
            <template #default="{ row }"><MoneyText :cents="row.tax_excluded_price_cents" /></template>
          </el-table-column>
        </el-table>
      </template>
    </el-drawer>

    <el-dialog v-model="receiveVisible" title="分批收货" width="620px">
      <el-table :data="receiveItems" size="small">
        <el-table-column prop="poItemId" label="采购明细 ID" min-width="180" sortable />
        <el-table-column prop="qty" label="本次收货数量" width="180" sortable>
          <template #default="{ row }"><el-input-number v-model="row.qty" :min="0" /></template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="receiveVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmReceive">确认收货</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="returnVisible" title="按原批次退货" width="520px">
      <el-form label-width="120px">
        <el-form-item label="原批次 ID"><el-input v-model="returnForm.batchId" /></el-form-item>
        <el-form-item label="退货数量"><el-input-number v-model="returnForm.qty" :min="1" /></el-form-item>
        <el-form-item label="退货原因"><el-input v-model="returnForm.reason" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="returnVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmReturn">确认退货</el-button>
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
.head-actions {
  display: flex;
  gap: var(--space-2);
}
.dialog-table {
  margin-top: var(--space-3);
}
</style>
