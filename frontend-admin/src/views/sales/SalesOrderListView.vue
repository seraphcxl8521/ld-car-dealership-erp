<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { CrmLeadView, Customer, IamUser, PageResult, SalesOrder, VehicleUnit } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import SalesOrderDetailView from './SalesOrderDetailView.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { useSessionStore } from '../../stores/session'
import { createSummaryMethod } from '../../utils/tableSummary'

type ActiveTab = 'orders' | 'deliveries'

interface DeliveryRecord {
  id: string
  tenant_id?: string
  store_id?: string
  order_id: string
  vehicle_unit_id: string
  vin: string
  customer_vehicle_id: string
  delivered_by: string
  delivered_at: string
  delivery_approval_id?: string | null
  certificate_handed_over: boolean
  accounting_period?: string | null
  created_at: string
  updated_at?: string
  order_no?: string | null
  customer_id?: string | null
  vehicle_sale_price_cents?: string | null
  paid_amount_cents?: string | null
  customer_name?: string | null
  customer_mobile?: string | null
}

const router = useRouter()
const route = useRoute()
const session = useSessionStore()
const activeTab = ref<ActiveTab>(route.query.tab === 'deliveries' ? 'deliveries' : 'orders')

const orders = ref<SalesOrder[]>([])
const orderCount = ref<number | null>(null)
const orderCountLoading = ref(false)
const deliveries = ref<DeliveryRecord[]>([])
const deliveryCount = ref<number | null>(null)
const deliveryCountLoading = ref(false)

const customers = ref<Customer[]>([])
const vehicles = ref<VehicleUnit[]>([])
const leads = ref<CrmLeadView[]>([])
const users = ref<IamUser[]>([])
const loading = ref(false)
const exporting = ref(false)
const saving = ref(false)
const createVisible = ref(false)
const detailVisible = ref(false)
const detailOrderId = ref('')

const orderTableRef = ref<{ clearSort: () => void } | null>(null)
const deliveryTableRef = ref<{ clearSort: () => void } | null>(null)
const orderQuery = useDocumentQuery({
  defaultTimeField: 'createdAt',
  defaults: { salesConsultantId: '', orderMode: '', paymentMethod: '' },
})
const deliveryQuery = useDocumentQuery({
  defaultTimeField: 'deliveredAt',
  defaults: { accountingPeriod: '' },
})
const orderFilter = orderQuery.query
const deliveryFilter = deliveryQuery.query
const orderHasNext = computed(() => orders.value.length >= orderFilter.size)
const deliveryHasNext = computed(() => deliveries.value.length >= deliveryFilter.size)
const orderSummaryMethod = createSummaryMethod({
  moneyProps: ['vehicleSalePriceCents', 'paidAmountCents'],
})
const deliverySummaryMethod = createSummaryMethod({})

const form = reactive({
  customerId: '6001',
  leadId: '',
  vehicleId: '',
  salePriceCents: 20000000,
  paymentMethod: 'FULL',
  financeApprovalFileId: '',
})

const orderStatusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '待审批', value: 'PENDING_APPROVAL' },
  { label: '已签约', value: 'SIGNED' },
  { label: '已付定金', value: 'DEPOSIT_PAID' },
  { label: '已结清', value: 'FULL_PAID' },
  { label: '放车审批通过', value: 'DELIVERY_APPROVED' },
  { label: '已交车', value: 'DELIVERED' },
  { label: '退款中', value: 'REFUNDING' },
  { label: '已取消', value: 'CANCELLED' },
]
const orderTimeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '签约时间', value: 'signedAt' },
  { label: '交车时间', value: 'deliveredAt' },
  { label: '约定交车日', value: 'expectedDeliveryDate' },
]
const deliveryTimeFields = [
  { label: '交车时间', value: 'deliveredAt' },
  { label: '创建时间', value: 'createdAt' },
]
const orderModeOptions = [
  { label: '现车', value: 'SPOT' },
  { label: '期货', value: 'PRE_ORDER' },
]
const paymentMethodOptions = [
  { label: '全款', value: 'FULL' },
  { label: '按揭', value: 'FINANCE' },
]

const snapshots: Partial<Record<ActiveTab, Record<string, unknown>>> = {}

function captureSnapshot(tab: ActiveTab): Record<string, unknown> {
  const state = tab === 'orders' ? orderFilter : deliveryFilter
  const snapshot: Record<string, unknown> = {
    page: state.page,
    size: state.size,
    keyword: state.keyword,
    status: state.status,
    timeField: state.timeField,
    dateRange: state.dateRange ? [...state.dateRange] : null,
    sortField: state.sortField,
    sortOrder: state.sortOrder,
  }
  if (tab === 'orders') {
    snapshot.salesConsultantId = orderFilter.salesConsultantId
    snapshot.orderMode = orderFilter.orderMode
    snapshot.paymentMethod = orderFilter.paymentMethod
  } else {
    snapshot.accountingPeriod = deliveryFilter.accountingPeriod
  }
  return snapshot
}

function restoreSnapshot(tab: ActiveTab, snapshot: Record<string, unknown>) {
  const state = (tab === 'orders' ? orderFilter : deliveryFilter) as unknown as Record<
    string,
    unknown
  >
  for (const [key, value] of Object.entries(snapshot)) {
    state[key] = value
  }
}

function openDetail(orderId: string) {
  detailOrderId.value = orderId
  detailVisible.value = true
}

async function loadOrders() {
  loading.value = true
  try {
    const queryString = orderQuery.buildQueryParams().toString()
    const result = await api<PageResult<SalesOrder>>(
      `/api/sales-orders${queryString ? `?${queryString}` : ''}`,
    )
    orders.value = result.items
  } catch (error) {
    orders.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载销售订单失败')
  } finally {
    loading.value = false
  }
}

async function loadOrderCount() {
  if (orderCountLoading.value) return
  orderCountLoading.value = true
  try {
    const queryString = orderQuery.buildCountParams().toString()
    const result = await api<PageResult<SalesOrder>>(
      `/api/sales-orders${queryString ? `?${queryString}` : ''}`,
    )
    orderCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    orderCountLoading.value = false
  }
}

async function loadDeliveries() {
  loading.value = true
  try {
    const queryString = deliveryQuery.buildQueryParams().toString()
    const result = await api<PageResult<DeliveryRecord>>(
      `/api/sales-orders/delivery-records${queryString ? `?${queryString}` : ''}`,
    )
    deliveries.value = result.items
  } catch (error) {
    deliveries.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载交车记录失败')
  } finally {
    loading.value = false
  }
}

async function loadDeliveryCount() {
  if (deliveryCountLoading.value) return
  deliveryCountLoading.value = true
  try {
    const queryString = deliveryQuery.buildCountParams().toString()
    const result = await api<PageResult<DeliveryRecord>>(
      `/api/sales-orders/delivery-records${queryString ? `?${queryString}` : ''}`,
    )
    deliveryCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    deliveryCountLoading.value = false
  }
}

async function loadReference() {
  ;[customers.value, vehicles.value, leads.value, users.value] = await Promise.all([
    api<Customer[]>('/api/master/customers').catch(() => []),
    api<VehicleUnit[]>('/api/vehicles').catch(() => []),
    api<PageResult<CrmLeadView>>('/api/crm/leads?page=1&size=100')
      .then((res) => res.items)
      .catch(() => []),
    api<IamUser[]>('/api/iam/users').catch(() => []),
  ])
  const available = vehicles.value.find((item) => item.status === 'IN_STOCK')
  if (available && !form.vehicleId) {
    form.vehicleId = available.id
  }
  if (route.query.leadId) {
    form.leadId = String(route.query.leadId)
  }
  if (route.query.customerId) {
    form.customerId = String(route.query.customerId)
  }
}

async function loadActive() {
  if (activeTab.value === 'orders') {
    await loadOrders()
  } else {
    await loadDeliveries()
  }
}

async function handleOrderSearch() {
  orderCount.value = null
  await orderQuery.search()
  await loadOrders()
}

async function handleOrderReset() {
  orderCount.value = null
  await orderQuery.reset()
  await nextTick()
  orderTableRef.value?.clearSort()
  await loadOrders()
}

async function handleOrderSortChange({ prop, order }: TableSortChange) {
  await orderQuery.setSort(prop, order ?? null)
  await loadOrders()
}

async function handleDeliverySearch() {
  deliveryCount.value = null
  await deliveryQuery.search()
  await loadDeliveries()
}

async function handleDeliveryReset() {
  deliveryCount.value = null
  await deliveryQuery.reset()
  await nextTick()
  deliveryTableRef.value?.clearSort()
  await loadDeliveries()
}

async function handleDeliverySortChange({ prop, order }: TableSortChange) {
  await deliveryQuery.setSort(prop, order ?? null)
  await loadDeliveries()
}

async function exportOrders() {
  exporting.value = true
  try {
    const queryString = orderQuery.buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/sales-orders/export${queryString ? `?${queryString}` : ''}`,
      'sales_orders.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function exportDeliveries() {
  exporting.value = true
  try {
    const queryString = deliveryQuery.buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/sales-orders/delivery-records/export${queryString ? `?${queryString}` : ''}`,
      'sales_deliveries.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function submit() {
  saving.value = true
  try {
    const order = await api<SalesOrder>('/api/sales-orders', {
      method: 'POST',
      body: JSON.stringify({
        ...form,
        leadId: form.leadId || null,
      }),
    })
    ElMessage.success(`订单 ${order.orderNo} 已创建并锁车`)
    createVisible.value = false
    await router.push(`/sales-orders/${order.id}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '建单失败')
  } finally {
    saving.value = false
  }
}

watch(activeTab, async (tab, oldTab) => {
  if (!oldTab || oldTab === tab) return
  snapshots[oldTab] = captureSnapshot(oldTab)
  await router.replace({ path: route.path, query: { ...route.query, tab } })
  await nextTick()
  const snapshot = snapshots[tab]
  const target = tab === 'orders' ? orderQuery : deliveryQuery
  if (snapshot) {
    restoreSnapshot(tab, snapshot)
    await target.syncUrl()
  }
  await nextTick()
  await loadActive()
})

onMounted(async () => {
  await Promise.all([loadReference(), loadActive()])
})

watch(
  () => route.query.store,
  () => loadActive(),
)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>销售订单</h2>
        <p>选择可售现车创建订单，服务端同时锁车并生成应收。</p>
      </div>
      <el-button
        v-if="!session.user?.roles.includes('STORE_FINANCE')"
        type="primary"
        @click="createVisible = true"
      >
        新建订单
      </el-button>
    </div>

    <el-tabs v-model="activeTab" class="doc-tabs">
      <el-tab-pane label="销售订单" name="orders" />
      <el-tab-pane label="交车记录" name="deliveries" />
    </el-tabs>

    <el-card v-if="activeTab === 'orders'" class="table-card">
      <DocumentFilterBar
        v-model:keyword="orderFilter.keyword"
        v-model:status="orderFilter.status"
        v-model:time-field="orderFilter.timeField"
        v-model:date-range="orderFilter.dateRange"
        keyword-placeholder="订单号/VIN/客户/手机号"
        :status-options="orderStatusOptions"
        :time-field-options="orderTimeFields"
        :show-export="true"
        :exporting="exporting"
        @search="handleOrderSearch"
        @reset="handleOrderReset"
        @export="exportOrders"
      >
        <template #extra>
          <el-form-item>
            <el-select
              v-model="orderFilter.salesConsultantId"
              placeholder="销售顾问"
              clearable
              filterable
              style="width: 150px"
            >
              <el-option
                v-for="user in users"
                :key="user.id"
                :label="user.real_name || user.username"
                :value="user.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-select
              v-model="orderFilter.orderMode"
              placeholder="订单模式"
              clearable
              style="width: 120px"
            >
              <el-option
                v-for="option in orderModeOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-select
              v-model="orderFilter.paymentMethod"
              placeholder="付款方式"
              clearable
              style="width: 120px"
            >
              <el-option
                v-for="option in paymentMethodOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="orderTableRef"
        v-loading="loading"
        :data="orders"
        size="small"
        empty-text="暂无销售订单"
        show-summary
        :summary-method="orderSummaryMethod"
        :default-sort="sortDefault(orderFilter.sortField, orderFilter.sortOrder)"
        @sort-change="handleOrderSortChange"
      >
        <el-table-column prop="orderNo" label="订单号" min-width="190" sortable="custom" />
        <el-table-column prop="vin" label="VIN" min-width="140" sortable="custom" />
        <el-table-column prop="vehicleSalePriceCents" label="成交价" width="140" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.vehicleSalePriceCents" /></template>
        </el-table-column>
        <el-table-column prop="paidAmountCents" label="已收" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.paidAmountCents" /></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="130" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="170" sortable="custom" />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row.id)">
              详情
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="orderCount" :loading="orderCountLoading" @request="loadOrderCount" />
        <DocumentPager
          v-model:page="orderFilter.page"
          v-model:size="orderFilter.size"
          :has-next="orderHasNext"
          :loading="loading"
          @change="loadOrders"
        />
      </div>
    </el-card>

    <el-card v-else class="table-card">
      <DocumentFilterBar
        v-model:keyword="deliveryFilter.keyword"
        v-model:time-field="deliveryFilter.timeField"
        v-model:date-range="deliveryFilter.dateRange"
        keyword-placeholder="订单号/VIN/客户"
        :time-field-options="deliveryTimeFields"
        :show-export="true"
        :exporting="exporting"
        @search="handleDeliverySearch"
        @reset="handleDeliveryReset"
        @export="exportDeliveries"
      >
        <template #extra>
          <el-form-item>
            <el-input
              v-model="deliveryFilter.accountingPeriod"
              placeholder="财务账期 YYYY-MM"
              clearable
              style="width: 160px"
            />
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="deliveryTableRef"
        v-loading="loading"
        :data="deliveries"
        size="small"
        empty-text="暂无交车记录"
        show-summary
        :summary-method="deliverySummaryMethod"
        :default-sort="sortDefault(deliveryFilter.sortField, deliveryFilter.sortOrder)"
        @sort-change="handleDeliverySortChange"
      >
        <el-table-column prop="order_no" label="订单号" min-width="180" sortable="custom" />
        <el-table-column prop="vin" label="VIN" min-width="150" sortable="custom" />
        <el-table-column prop="customer_name" label="客户" min-width="110" />
        <el-table-column prop="customer_mobile" label="手机号" width="130" />
        <el-table-column prop="certificate_handed_over" label="合格证" width="100" sortable="custom">
          <template #default="{ row }">{{ row.certificate_handed_over ? '已移交' : '未移交' }}</template>
        </el-table-column>
        <el-table-column prop="accounting_period" label="财务账期" width="110" sortable="custom" />
        <el-table-column prop="delivered_at" label="交车时间" min-width="170" sortable="custom" />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row.order_id)">
              详情
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="deliveryCount" :loading="deliveryCountLoading" @request="loadDeliveryCount" />
        <DocumentPager
          v-model:page="deliveryFilter.page"
          v-model:size="deliveryFilter.size"
          :has-next="deliveryHasNext"
          :loading="loading"
          @change="loadDeliveries"
        />
      </div>
    </el-card>

    <el-drawer
      v-model="detailVisible"
      title="销售订单详情"
      direction="rtl"
      size="66%"
      destroy-on-close
      @closed="activeTab === 'orders' ? loadOrders() : loadDeliveries()"
    >
      <SalesOrderDetailView v-if="detailOrderId" :key="detailOrderId" :id="detailOrderId" embedded />
    </el-drawer>

    <el-drawer v-model="createVisible" title="新建现车订单" size="520px">
      <el-form label-position="top" :model="form" @submit.prevent="submit">
        <el-form-item label="客户">
          <el-select v-model="form.customerId" style="width: 100%">
            <el-option
              v-for="customer in customers"
              :key="customer.id"
              :label="`${customer.customerName} / ${customer.mobile}`"
              :value="customer.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="关联线索">
          <el-select
            v-model="form.leadId"
            clearable
            placeholder="可选：门店活跃线索"
            style="width: 100%"
          >
            <el-option
              v-for="item in leads.filter((row) => ['NEW', 'FOLLOWING', 'TEST_DRIVEN'].includes(row.lead.status))"
              :key="item.lead.id"
              :label="`${item.lead.customerName} / ${item.maskedMobile} / ${item.lead.leadNo}`"
              :value="item.lead.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="现车">
          <el-select v-model="form.vehicleId" style="width: 100%">
            <el-option
              v-for="vehicle in vehicles.filter((item) => item.status === 'IN_STOCK')"
              :key="vehicle.id"
              :label="vehicle.vin"
              :value="vehicle.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="成交价">
          <MoneyInput v-model="form.salePriceCents" :min="1" :step="10000" />
        </el-form-item>
        <el-form-item label="付款方式">
          <el-select v-model="form.paymentMethod" style="width: 100%">
            <el-option label="全款" value="FULL" />
            <el-option label="按揭" value="FINANCE" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.paymentMethod === 'FINANCE'" label="批复函文件 ID">
          <el-input v-model="form.financeApprovalFileId" placeholder="可选：文件 ID" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="submit">建单并锁车</el-button>
        </el-form-item>
      </el-form>
    </el-drawer>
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
