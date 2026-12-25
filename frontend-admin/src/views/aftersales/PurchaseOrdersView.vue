<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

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

const orders = ref<PurchaseOrder[]>([])
const suppliers = ref<Supplier[]>([])
const loading = ref(false)
const creating = ref(false)
const detailVisible = ref(false)
const selected = ref<{ order: PurchaseOrder; items: PurchaseItem[] } | null>(null)
const receiveVisible = ref(false)
const receiveTarget = ref<PurchaseOrder | null>(null)
const receiveItems = ref<Array<{ poItemId: string; qty: number; freightAllocatedCents?: number }>>([])
const returnVisible = ref(false)
const returnTarget = ref<PurchaseOrder | null>(null)
const returnForm = reactive({ reason: '', batchId: '', qty: 1 })
const receiptRows = ref<Array<Record<string, unknown>>>([])
const filter = reactive({ timeField: 'createdAt', dateRange: [] as string[] })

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
    const params = new URLSearchParams()
    if (filter.timeField) params.set('timeField', filter.timeField)
    if (filter.dateRange.length === 2) {
      params.set('startDate', filter.dateRange[0])
      params.set('endDate', filter.dateRange[1])
    }
    const query = params.toString()
    ;[orders.value, suppliers.value] = await Promise.all([
      api<PurchaseOrder[]>(`/api/aftersales/purchase-orders${query ? `?${query}` : ''}`),
      api<Supplier[]>('/api/master/suppliers?status=ACTIVE'),
    ])
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载采购单失败')
  } finally {
    loading.value = false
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
  <div>
    <div class="page-head">
      <div>
        <h2>配件采购</h2>
        <p>门店自采与集团集采：提交审批、分批收货、分摊运费并生成应付。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>

    <el-card>
      <template #header>新建采购单</template>
      <el-form :inline="true" :model="form" @submit.prevent="create">
        <el-form-item label="采购模式">
          <el-select v-model="form.purchaseScope" style="width: 150px">
            <el-option label="门店自采" value="STORE" />
            <el-option label="集团集采" value="GROUP_CENTRAL" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标门店"><el-input v-model="form.targetStoreId" style="width: 100px" /></el-form-item>
        <el-form-item v-if="form.purchaseScope === 'GROUP_CENTRAL'" label="应付归属">
          <el-select v-model="form.settlementOwner" style="width: 130px">
            <el-option label="目标门店" value="TARGET_STORE" />
            <el-option label="集团" value="GROUP" />
          </el-select>
        </el-form-item>
        <el-form-item label="供应商">
          <el-select v-model="form.supplierId" style="width: 180px">
            <el-option
              v-for="supplier in suppliers"
              :key="supplier.id"
              :label="`${supplier.supplierName} / ${supplier.supplierCode}`"
              :value="supplier.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="入库仓"><el-input v-model="form.warehouseId" style="width: 100px" /></el-form-item>
        <el-form-item label="SKU"><el-input v-model="form.partSkuId" style="width: 100px" /></el-form-item>
        <el-form-item label="数量"><el-input-number v-model="form.qty" :min="1" /></el-form-item>
        <el-form-item label="含税单价"><MoneyInput v-model="form.taxIncludedPriceCents" :min="1" :step="100" /></el-form-item>
        <el-form-item label="不含税单价"><MoneyInput v-model="form.taxExcludedPriceCents" :min="1" :step="100" /></el-form-item>
        <el-form-item label="运费"><MoneyInput v-model="form.freightCents" :min="0" :step="100" /></el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="create">创建采购单</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="card-head">
          <span>采购单列表</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 150px" @change="load">
              <el-option label="创建时间" value="createdAt" />
              <el-option label="审批通过时间" value="approvedAt" />
              <el-option label="预计到货日" value="expectedArrivalDate" />
              <el-option label="完成时间" value="completedAt" />
            </el-select>
            <el-date-picker
              v-model="filter.dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              style="width: 260px"
              @change="load"
            />
            <el-button @click="load">筛选</el-button>
          </div>
        </div>
      </template>
      <el-table v-loading="loading" :data="orders" size="small" empty-text="暂无采购单">
        <el-table-column prop="po_no" label="采购单号" min-width="190" />
        <el-table-column prop="purchase_scope" label="模式" width="130" />
        <el-table-column prop="supplier_name" label="供应商" min-width="160" />
        <el-table-column label="含税金额" width="130">
          <template #default="{ row }"><MoneyText :cents="row.tax_included_total_cents" /></template>
        </el-table-column>
        <el-table-column label="运费" width="110">
          <template #default="{ row }"><MoneyText :cents="row.freight_cents" /></template>
        </el-table-column>
        <el-table-column label="收货进度" width="110">
          <template #default="{ row }">{{ row.received_qty ?? 0 }} / {{ row.ordered_qty ?? 0 }}</template>
        </el-table-column>
        <el-table-column prop="settlement_owner" label="应付归属" width="120" />
        <el-table-column label="状态" width="140">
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
    </el-card>

    <el-dialog v-model="detailVisible" title="采购单详情" width="760px">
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
          <el-table-column prop="qty" label="订购" width="80" />
          <el-table-column prop="received_qty" label="已收" width="80" />
          <el-table-column label="含税单价" width="120">
            <template #default="{ row }"><MoneyText :cents="row.tax_included_price_cents" /></template>
          </el-table-column>
          <el-table-column label="不含税单价" width="120">
            <template #default="{ row }"><MoneyText :cents="row.tax_excluded_price_cents" /></template>
          </el-table-column>
        </el-table>
      </template>
    </el-dialog>

    <el-dialog v-model="receiveVisible" title="分批收货" width="620px">
      <el-table :data="receiveItems" size="small">
        <el-table-column prop="poItemId" label="采购明细 ID" min-width="180" />
        <el-table-column label="本次收货数量" width="180">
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
.section {
  margin-top: var(--space-4);
}
.dialog-table {
  margin-top: var(--space-3);
}
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.filter-row { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
</style>
