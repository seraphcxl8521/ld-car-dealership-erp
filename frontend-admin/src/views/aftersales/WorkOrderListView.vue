<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { AftReception, AftWorkOrder, CrmAppointment, Customer, IamUser } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import WorkOrderDetailView from './WorkOrderDetailView.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { createSummaryMethod } from '../../utils/tableSummary'

type ActiveTab = 'work-orders' | 'receptions'

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  summary?: Record<string, unknown> | null
}

interface AftWorkOrderRow extends AftWorkOrder {
  customerName?: string
}

const router = useRouter()
const route = useRoute()
const activeTab = ref<ActiveTab>(route.query.tab === 'receptions' ? 'receptions' : 'work-orders')
const loading = ref(false)
const exporting = ref(false)
const creating = ref(false)
const createVisible = ref(false)
const detailVisible = ref(false)
const detailWoId = ref('')

const workOrders = ref<AftWorkOrderRow[]>([])
const workOrderCount = ref<number | null>(null)
const workOrderCountLoading = ref(false)
const receptions = ref<AftReception[]>([])
const receptionCount = ref<number | null>(null)
const receptionCountLoading = ref(false)

const customers = ref<Customer[]>([])
const appointments = ref<CrmAppointment[]>([])
const advisors = ref<IamUser[]>([])

const workOrderTableRef = ref<{ clearSort: () => void } | null>(null)
const receptionTableRef = ref<{ clearSort: () => void } | null>(null)
const workOrderQuery = useDocumentQuery({
  defaultTimeField: 'createdAt',
  defaults: { serviceAdvisorId: '', orderType: '' },
})
const receptionQuery = useDocumentQuery({
  defaultTimeField: 'createdAt',
})

const workOrderFilter = workOrderQuery.query
const receptionFilter = receptionQuery.query
const workOrderHasNext = computed(() => workOrders.value.length >= workOrderFilter.size)
const receptionHasNext = computed(() => receptions.value.length >= receptionFilter.size)
const workOrderSummaryMethod = createSummaryMethod({
  moneyProps: ['receivableTotalCents', 'paidTotalCents'],
})
const receptionSummaryMethod = createSummaryMethod({ countProps: ['mileageKm'] })
const snapshots: Partial<Record<ActiveTab, Record<string, unknown>>> = {}

function captureSnapshot(tab: ActiveTab): Record<string, unknown> {
  const state = tab === 'work-orders' ? workOrderFilter : receptionFilter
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
  if (tab === 'work-orders') {
    snapshot.serviceAdvisorId = workOrderFilter.serviceAdvisorId
    snapshot.orderType = workOrderFilter.orderType
  }
  return snapshot
}

function restoreSnapshot(tab: ActiveTab, snapshot: Record<string, unknown>) {
  const state = (tab === 'work-orders' ? workOrderFilter : receptionFilter) as unknown as Record<
    string,
    unknown
  >
  for (const [key, value] of Object.entries(snapshot)) {
    state[key] = value
  }
}

const statusOptions = [
  { label: '已接车', value: 'RECEPTION' },
  { label: '已估价', value: 'ESTIMATED' },
  { label: '已派工', value: 'DISPATCHED' },
  { label: '维修中', value: 'IN_REPAIR' },
  { label: '质检通过', value: 'QC_PASSED' },
  { label: '已结算', value: 'SETTLED' },
  { label: '已关闭', value: 'CLOSED' },
  { label: '已取消', value: 'CANCELLED' },
]

const receptionStatusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '已转工单', value: 'CONVERTED' },
  { label: '已取消', value: 'CANCELLED' },
]

const workOrderTimeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '结算时间', value: 'settledAt' },
  { label: '关闭时间', value: 'closedAt' },
  { label: '承诺交车时间', value: 'promisedFinishAt' },
]

const receptionTimeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '到店时间', value: 'arrivedAt' },
]

const orderTypeOptions = [
  { label: '保养', value: 'MAINTENANCE' },
  { label: '维修', value: 'REPAIR' },
  { label: '事故', value: 'ACCIDENT' },
  { label: '索赔', value: 'WARRANTY' },
  { label: 'PDI 装潢', value: 'PDI_INSTALL' },
  { label: '返修', value: 'REWORK' },
]

const form = reactive({
  vin: '',
  plateNo: '',
  appointmentId: '',
  customerId: '6001',
  mileageKm: 18000,
  fuelLevelPct: 60,
  customerComplaint: '常规保养',
  repairType: 'MAINTENANCE',
  origWoId: '',
  laborCode: 'MAINTENANCE_BASIC',
  laborName: '基础保养工时',
  stdHours: 1,
  hourPriceCents: 15000,
  partSkuId: '4301',
  partQty: 1,
})

function openDetail(woId: string) {
  detailWoId.value = woId
  detailVisible.value = true
}

async function loadWorkOrders() {
  loading.value = true
  try {
    const params = workOrderQuery.buildQueryParams()
    const result = await api<PageResult<AftWorkOrderRow>>(
      `/api/aftersales/work-orders?${params.toString()}`,
    )
    workOrders.value = result.items
  } catch (error) {
    workOrders.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载工单失败')
  } finally {
    loading.value = false
  }
}

async function loadWorkOrderCount() {
  if (workOrderCountLoading.value) return
  workOrderCountLoading.value = true
  try {
    const params = workOrderQuery.buildCountParams()
    const result = await api<PageResult<AftWorkOrderRow>>(
      `/api/aftersales/work-orders?${params.toString()}`,
    )
    workOrderCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    workOrderCountLoading.value = false
  }
}

async function loadReceptions() {
  loading.value = true
  try {
    const params = receptionQuery.buildQueryParams()
    const result = await api<PageResult<AftReception>>(
      `/api/aftersales/receptions?${params.toString()}`,
    )
    receptions.value = result.items
  } catch (error) {
    receptions.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载接车环检单失败')
  } finally {
    loading.value = false
  }
}

async function loadReceptionCount() {
  if (receptionCountLoading.value) return
  receptionCountLoading.value = true
  try {
    const params = receptionQuery.buildCountParams()
    const result = await api<PageResult<AftReception>>(
      `/api/aftersales/receptions?${params.toString()}`,
    )
    receptionCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    receptionCountLoading.value = false
  }
}

async function loadReference() {
  ;[customers.value, appointments.value, advisors.value] = await Promise.all([
    api<Customer[]>('/api/master/customers').catch(() => []),
    api<PageResult<CrmAppointment>>('/api/crm/appointments?status=CONFIRMED&page=1&size=100')
      .then((res) => res.items)
      .catch(() => []),
    api<IamUser[]>('/api/iam/users').catch(() => []),
  ])
  if (route.query.appointmentId) {
    form.appointmentId = String(route.query.appointmentId)
    syncAppointment(form.appointmentId)
    createVisible.value = true
  }
}

async function loadActive() {
  if (activeTab.value === 'work-orders') {
    await loadWorkOrders()
  } else {
    await loadReceptions()
  }
}

function syncAppointment(appointmentId: string) {
  const matched = appointments.value.find((item) => item.id === appointmentId)
  if (matched) {
    form.vin = matched.vin
    form.plateNo = matched.plateNo ?? ''
    form.customerId = matched.customerId
  }
}

async function searchWorkOrders() {
  workOrderCount.value = null
  await workOrderQuery.search()
  await loadWorkOrders()
}

async function resetWorkOrders() {
  workOrderCount.value = null
  await workOrderQuery.reset()
  await nextTick()
  workOrderTableRef.value?.clearSort()
  await loadWorkOrders()
}

async function handleWorkOrderSortChange({ prop, order }: TableSortChange) {
  await workOrderQuery.setSort(prop, order ?? null)
  await loadWorkOrders()
}

async function searchReceptions() {
  receptionCount.value = null
  await receptionQuery.search()
  await loadReceptions()
}

async function resetReceptions() {
  receptionCount.value = null
  await receptionQuery.reset()
  await nextTick()
  receptionTableRef.value?.clearSort()
  await loadReceptions()
}

async function handleReceptionSortChange({ prop, order }: TableSortChange) {
  await receptionQuery.setSort(prop, order ?? null)
  await loadReceptions()
}

async function exportWorkOrders() {
  exporting.value = true
  try {
    const params = workOrderQuery.buildQueryParams({ includePaging: false })
    await downloadCsv(
      `/api/aftersales/work-orders/export?${params.toString()}`,
      'aft_work_orders.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function exportReceptions() {
  exporting.value = true
  try {
    const params = receptionQuery.buildQueryParams({ includePaging: false })
    await downloadCsv(
      `/api/aftersales/receptions/export?${params.toString()}`,
      'aft_receptions.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function createReceptionAndOrder() {
  if (!form.appointmentId && !form.vin.trim()) {
    ElMessage.warning('请填写 VIN')
    return
  }
  creating.value = true
  try {
    const reception = await api<{ id: string }>('/api/aftersales/receptions', {
      method: 'POST',
      body: JSON.stringify({
        vin: form.vin,
        plateNo: form.plateNo,
        customerId: form.customerId,
        appointmentId: form.appointmentId || null,
        mileageKm: form.mileageKm,
        fuelLevelPct: form.fuelLevelPct,
        customerComplaint: form.customerComplaint,
      }),
    })
    const order = await api<{ id: string; woNo: string }>('/api/aftersales/work-orders', {
      method: 'POST',
      body: JSON.stringify({
        receptionId: reception.id,
        repairType: form.repairType,
        origWoId: form.origWoId ? Number(form.origWoId) : null,
        labors: [
          {
            laborCode: form.laborCode,
            laborName: form.laborName,
            stdHours: form.stdHours,
            hourPriceCents: form.hourPriceCents,
            payerType: 'CUSTOMER',
          },
        ],
        parts: form.partSkuId
          ? [{ partSkuId: Number(form.partSkuId), qty: form.partQty, payerType: 'CUSTOMER' }]
          : [],
      }),
    })
    ElMessage.success(`接车单已创建，工单 ${order.woNo} 已生成`)
    createVisible.value = false
    form.vin = ''
    form.plateNo = ''
    form.appointmentId = ''
    await router.push(`/aftersales/work-orders/${order.id}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '开单失败')
  } finally {
    creating.value = false
  }
}

watch(activeTab, async (tab, oldTab) => {
  if (!oldTab || oldTab === tab) return
  snapshots[oldTab] = captureSnapshot(oldTab)
  await router.replace({ path: route.path, query: { tab } })
  await nextTick()
  const snapshot = snapshots[tab]
  const target = tab === 'work-orders' ? workOrderQuery : receptionQuery
  if (snapshot) {
    restoreSnapshot(tab, snapshot)
    await target.syncUrl()
  }
  await nextTick()
  await loadActive()
})

onMounted(async () => {
  await loadReference()
  await loadActive()
})
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>售后工单</h2>
        <p>接车环检 → 报价 → 电子签章 → 派工/领料 → 质检 → 拆单结算 → 离厂。</p>
      </div>
      <div class="head-actions">
        <el-button @click="loadActive" :loading="loading">刷新</el-button>
        <el-button type="primary" @click="createVisible = true">新建接车/开单</el-button>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="doc-tabs">
      <el-tab-pane label="维保工单" name="work-orders" />
      <el-tab-pane label="接车环检单" name="receptions" />
    </el-tabs>

    <el-card v-if="activeTab === 'work-orders'" class="table-card">
      <DocumentFilterBar
        v-model:keyword="workOrderFilter.keyword"
        v-model:status="workOrderFilter.status"
        v-model:time-field="workOrderFilter.timeField"
        v-model:date-range="workOrderFilter.dateRange"
        keyword-placeholder="工单号 / VIN / 车牌 / 客户"
        :status-options="statusOptions"
        :time-field-options="workOrderTimeFields"
        show-export
        :exporting="exporting"
        @search="searchWorkOrders"
        @reset="resetWorkOrders"
        @export="exportWorkOrders"
      >
        <template #extra>
          <el-form-item>
            <el-select
              v-model="workOrderFilter.serviceAdvisorId"
              placeholder="服务顾问"
              clearable
              filterable
              style="width: 150px"
            >
              <el-option
                v-for="advisor in advisors"
                :key="advisor.id"
                :label="advisor.real_name"
                :value="advisor.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-select
              v-model="workOrderFilter.orderType"
              placeholder="维修类型"
              clearable
              style="width: 130px"
            >
              <el-option
                v-for="option in orderTypeOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
        </template>
      </DocumentFilterBar>

      <el-table
        ref="workOrderTableRef"
        v-loading="loading"
        :data="workOrders"
        size="small"
        empty-text="暂无售后工单"
        show-summary
        :summary-method="workOrderSummaryMethod"
        :default-sort="sortDefault(workOrderFilter.sortField, workOrderFilter.sortOrder)"
        @sort-change="handleWorkOrderSortChange"
      >
        <el-table-column prop="woNo" label="工单号" min-width="190" sortable="custom" />
        <el-table-column prop="vin" label="VIN" min-width="150" sortable="custom" />
        <el-table-column prop="plateNo" label="车牌" width="110" sortable="custom" />
        <el-table-column prop="customerName" label="客户" min-width="100" />
        <el-table-column prop="repairType" label="类型" width="110" sortable="custom" />
        <el-table-column prop="receivableTotalCents" label="应收" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.receivableTotalCents" /></template>
        </el-table-column>
        <el-table-column prop="paidTotalCents" label="已收" width="120" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.paidTotalCents" /></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="140" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="170" sortable="custom" />
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row.id)">
              详情
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="workOrderCount" :loading="workOrderCountLoading" @request="loadWorkOrderCount" />
        <DocumentPager
          v-model:page="workOrderFilter.page"
          v-model:size="workOrderFilter.size"
          :has-next="workOrderHasNext"
          :loading="loading"
          @change="loadWorkOrders"
        />
      </div>
    </el-card>

    <el-card v-else class="table-card">
      <DocumentFilterBar
        v-model:keyword="receptionFilter.keyword"
        v-model:status="receptionFilter.status"
        v-model:time-field="receptionFilter.timeField"
        v-model:date-range="receptionFilter.dateRange"
        keyword-placeholder="环检单号 / VIN / 车牌"
        :status-options="receptionStatusOptions"
        :time-field-options="receptionTimeFields"
        show-export
        :exporting="exporting"
        @search="searchReceptions"
        @reset="resetReceptions"
        @export="exportReceptions"
      />

      <el-table
        ref="receptionTableRef"
        v-loading="loading"
        :data="receptions"
        size="small"
        empty-text="暂无接车环检单"
        show-summary
        :summary-method="receptionSummaryMethod"
        :default-sort="sortDefault(receptionFilter.sortField, receptionFilter.sortOrder)"
        @sort-change="handleReceptionSortChange"
      >
        <el-table-column prop="receptionNo" label="环检单号" min-width="190" sortable="custom" />
        <el-table-column prop="vin" label="VIN" min-width="150" sortable="custom" />
        <el-table-column prop="plateNo" label="车牌" width="110" sortable="custom" />
        <el-table-column prop="mileageKm" label="里程(km)" width="100" sortable="custom" />
        <el-table-column prop="customerComplaint" label="客户诉求" min-width="180" sortable="custom" />
        <el-table-column prop="status" label="状态" width="130" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="arrivedAt" label="到店时间" min-width="170" sortable="custom" />
        <el-table-column prop="createdAt" label="创建时间" min-width="170" sortable="custom" />
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="receptionCount" :loading="receptionCountLoading" @request="loadReceptionCount" />
        <DocumentPager
          v-model:page="receptionFilter.page"
          v-model:size="receptionFilter.size"
          :has-next="receptionHasNext"
          :loading="loading"
          @change="loadReceptions"
        />
      </div>
    </el-card>

    <el-drawer
      v-model="detailVisible"
      title="售后工单详情"
      direction="rtl"
      size="66%"
      destroy-on-close
      @closed="loadWorkOrders"
    >
      <WorkOrderDetailView v-if="detailWoId" :key="detailWoId" :id="detailWoId" embedded />
    </el-drawer>

    <el-drawer v-model="createVisible" title="新建接车 / 开单" size="560px">
      <el-form label-width="100px" :model="form" @submit.prevent="createReceptionAndOrder">
        <el-form-item label="预约接车">
          <el-select
            v-model="form.appointmentId"
            clearable
            placeholder="可选：已确认预约"
            style="width: 100%"
            @change="syncAppointment"
          >
            <el-option
              v-for="item in appointments"
              :key="item.id"
              :label="`${item.apptNo} / ${item.vin} / ${item.appointedAt}`"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="VIN">
          <el-input v-model="form.vin" placeholder="例如 VIN-AFT-DEMO-001" />
        </el-form-item>
        <el-form-item label="车牌">
          <el-input v-model="form.plateNo" placeholder="可选" />
        </el-form-item>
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
        <el-form-item label="里程(km)">
          <el-input-number v-model="form.mileageKm" :min="0" />
        </el-form-item>
        <el-form-item label="油量%">
          <el-input-number v-model="form.fuelLevelPct" :min="0" :max="100" />
        </el-form-item>
        <el-form-item label="维修类型">
          <el-select v-model="form.repairType" style="width: 100%">
            <el-option
              v-for="option in orderTypeOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.repairType === 'REWORK'" label="原工单 ID">
          <el-input v-model="form.origWoId" placeholder="已关闭的原工单 ID" />
        </el-form-item>
        <el-form-item label="主诉">
          <el-input v-model="form.customerComplaint" />
        </el-form-item>
        <el-form-item label="工时">
          <el-select v-model="form.laborCode" style="width: 100%">
            <el-option label="基础保养工时" value="MAINTENANCE_BASIC" />
            <el-option label="更换刹车片工时" value="BRAKE_REPLACE" />
            <el-option label="故障诊断工时" value="DIAGNOSIS" />
          </el-select>
        </el-form-item>
        <el-form-item label="配件">
          <el-select v-model="form.partSkuId" style="width: 100%">
            <el-option label="原厂机油滤清器" value="4301" />
            <el-option label="原厂前刹车片" value="4302" />
            <el-option label="原厂空调滤芯" value="4303" />
          </el-select>
        </el-form-item>
        <el-form-item label="数量">
          <el-input-number v-model="form.partQty" :min="1" :max="20" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="createReceptionAndOrder">
            接车并开单
          </el-button>
          <el-button @click="createVisible = false">取消</el-button>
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
.head-actions {
  display: flex;
  gap: var(--space-2);
}
.doc-tabs {
  margin-bottom: var(--space-3);
}
</style>
