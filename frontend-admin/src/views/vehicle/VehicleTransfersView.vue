<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { PageResult, VehicleTransferOrder, VehicleUnit } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { createSummaryMethod } from '../../utils/tableSummary'

type ActiveTab = 'transfers' | 'stocktakes'

interface VehicleStocktakeOrder {
  id: string
  stocktakeNo: string
  isBlind: boolean
  bookCount?: number | null
  countedCount?: number | null
  gainCount?: number | null
  lossCount?: number | null
  status: string
  stocktakeDate?: string
  completedAt?: string
  cancelledAt?: string
  createdAt: string
}

const route = useRoute()
const router = useRouter()
const activeTab = ref<ActiveTab>(route.query.tab === 'stocktakes' ? 'stocktakes' : 'transfers')

const transfers = ref<VehicleTransferOrder[]>([])
const transferCount = ref<number | null>(null)
const transferCountLoading = ref(false)
const stocktakes = ref<VehicleStocktakeOrder[]>([])
const stocktakeCount = ref<number | null>(null)
const stocktakeCountLoading = ref(false)
const vehicles = ref<VehicleUnit[]>([])
const loading = ref(false)
const exporting = ref(false)
const creating = ref(false)
const creatingStocktake = ref(false)
const createVisible = ref(false)
const stocktakeVisible = ref(false)
const activeStocktake = ref<VehicleStocktakeOrder | null>(null)
const countVins = ref('')

const transferTableRef = ref<{ clearSort: () => void } | null>(null)
const stocktakeTableRef = ref<{ clearSort: () => void } | null>(null)
const transferQuery = useDocumentQuery({
  defaultTimeField: 'createdAt',
  defaults: { direction: '' },
})
const stocktakeQuery = useDocumentQuery({
  defaultTimeField: 'createdAt',
})
const transferFilter = transferQuery.query
const stocktakeFilter = stocktakeQuery.query
const transferHasNext = computed(() => transfers.value.length >= transferFilter.size)
const stocktakeHasNext = computed(() => stocktakes.value.length >= stocktakeFilter.size)
const transferSummaryMethod = createSummaryMethod({ moneyProps: ['totalCostCents'] })
const stocktakeSummaryMethod = createSummaryMethod({
  countProps: ['bookCount', 'countedCount', 'gainCount', 'lossCount'],
})

const form = reactive({ toStoreId: '1102', vehicleId: '' })

const transferStatusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '待审批', value: 'PENDING_APPROVAL' },
  { label: '已批准', value: 'APPROVED' },
  { label: '已发车', value: 'SHIPPED' },
  { label: '已收车', value: 'RECEIVED' },
  { label: '已取消', value: 'CANCELLED' },
]
const transferTimeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '发车时间', value: 'shippedAt' },
  { label: '收车时间', value: 'receivedAt' },
]
const stocktakeStatusOptions = [
  { label: '盘点中', value: 'IN_PROGRESS' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已取消', value: 'CANCELLED' },
]
const stocktakeTimeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '盘点基准日', value: 'stocktakeDate' },
  { label: '完成时间', value: 'completedAt' },
]

const snapshots: Partial<Record<ActiveTab, Record<string, unknown>>> = {}

function captureSnapshot(tab: ActiveTab): Record<string, unknown> {
  const state = tab === 'transfers' ? transferFilter : stocktakeFilter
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
  if (tab === 'transfers') {
    snapshot.direction = transferFilter.direction
  }
  return snapshot
}

function restoreSnapshot(tab: ActiveTab, snapshot: Record<string, unknown>) {
  const state = (tab === 'transfers' ? transferFilter : stocktakeFilter) as unknown as Record<
    string,
    unknown
  >
  for (const [key, value] of Object.entries(snapshot)) {
    state[key] = value
  }
}

async function loadTransfers() {
  loading.value = true
  try {
    const queryString = transferQuery.buildQueryParams().toString()
    const result = await api<PageResult<VehicleTransferOrder>>(
      `/api/vehicle-operations/transfers${queryString ? `?${queryString}` : ''}`,
    )
    transfers.value = result.items
  } catch (error) {
    transfers.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载整车调拨数据失败')
  } finally {
    loading.value = false
  }
}

async function loadTransferCount() {
  if (transferCountLoading.value) return
  transferCountLoading.value = true
  try {
    const queryString = transferQuery.buildCountParams().toString()
    const result = await api<PageResult<VehicleTransferOrder>>(
      `/api/vehicle-operations/transfers${queryString ? `?${queryString}` : ''}`,
    )
    transferCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    transferCountLoading.value = false
  }
}

async function loadStocktakes() {
  loading.value = true
  try {
    const queryString = stocktakeQuery.buildQueryParams().toString()
    const result = await api<PageResult<VehicleStocktakeOrder>>(
      `/api/vehicle-operations/stocktakes${queryString ? `?${queryString}` : ''}`,
    )
    stocktakes.value = result.items
  } catch (error) {
    stocktakes.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载整车盲盘数据失败')
  } finally {
    loading.value = false
  }
}

async function loadStocktakeCount() {
  if (stocktakeCountLoading.value) return
  stocktakeCountLoading.value = true
  try {
    const queryString = stocktakeQuery.buildCountParams().toString()
    const result = await api<PageResult<VehicleStocktakeOrder>>(
      `/api/vehicle-operations/stocktakes${queryString ? `?${queryString}` : ''}`,
    )
    stocktakeCount.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    stocktakeCountLoading.value = false
  }
}

async function loadVehicles() {
  try {
    vehicles.value = await api<VehicleUnit[]>('/api/vehicles')
    const available = vehicles.value.find((item) => item.status === 'IN_STOCK')
    if (available && !form.vehicleId) {
      form.vehicleId = available.id
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载在库车辆失败')
  }
}

async function loadActive() {
  if (activeTab.value === 'transfers') {
    await loadTransfers()
  } else {
    await loadStocktakes()
  }
}

async function handleTransferSearch() {
  transferCount.value = null
  await transferQuery.search()
  await loadTransfers()
}

async function handleTransferReset() {
  transferCount.value = null
  await transferQuery.reset()
  await nextTick()
  transferTableRef.value?.clearSort()
  await loadTransfers()
}

async function handleTransferSortChange({ prop, order }: TableSortChange) {
  await transferQuery.setSort(prop, order ?? null)
  await loadTransfers()
}

async function handleStocktakeSearch() {
  stocktakeCount.value = null
  await stocktakeQuery.search()
  await loadStocktakes()
}

async function handleStocktakeReset() {
  stocktakeCount.value = null
  await stocktakeQuery.reset()
  await nextTick()
  stocktakeTableRef.value?.clearSort()
  await loadStocktakes()
}

async function handleStocktakeSortChange({ prop, order }: TableSortChange) {
  await stocktakeQuery.setSort(prop, order ?? null)
  await loadStocktakes()
}

async function exportTransfers() {
  exporting.value = true
  try {
    const queryString = transferQuery.buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/vehicle-operations/transfers/export${queryString ? `?${queryString}` : ''}`,
      'veh_transfers.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function exportStocktakes() {
  exporting.value = true
  try {
    const queryString = stocktakeQuery.buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/vehicle-operations/stocktakes/export${queryString ? `?${queryString}` : ''}`,
      'veh_stocktakes.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function createTransfer() {
  creating.value = true
  try {
    await api('/api/vehicle-operations/transfers', {
      method: 'POST',
      body: JSON.stringify({
        toStoreId: Number(form.toStoreId),
        vehicleUnitIds: form.vehicleId ? [Number(form.vehicleId)] : [],
      }),
    })
    ElMessage.success('整车调拨单已创建')
    createVisible.value = false
    await loadTransfers()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建调拨单失败')
  } finally {
    creating.value = false
  }
}

async function action(row: VehicleTransferOrder, name: string) {
  try {
    await api(`/api/vehicle-operations/transfers/${row.id}/${name}`, { method: 'POST' })
    ElMessage.success('操作成功')
    await loadTransfers()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

async function markDamage(vinId: string, status: string) {
  try {
    await api(`/api/vehicles/${vinId}/damage?status=${status}`, { method: 'POST' })
    ElMessage.success('车辆质损状态已更新')
    await loadVehicles()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '更新质损状态失败')
  }
}

async function createStocktake() {
  creatingStocktake.value = true
  try {
    const result = await api<{ order: VehicleStocktakeOrder }>('/api/vehicle-operations/stocktakes', {
      method: 'POST',
    })
    ElMessage.success('盲盘单已创建，账面 VIN 已隐蔽')
    countVins.value = ''
    activeStocktake.value = result.order
    activeTab.value = 'stocktakes'
    stocktakeVisible.value = true
    await loadStocktakes()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建盲盘单失败')
  } finally {
    creatingStocktake.value = false
  }
}

function openStocktake(row: VehicleStocktakeOrder) {
  activeStocktake.value = row
  countVins.value = ''
  stocktakeVisible.value = true
}

async function countStocktake() {
  if (!activeStocktake.value) return
  const vins = countVins.value
    .split(/[\n,]/)
    .map((item) => item.trim())
    .filter(Boolean)
  try {
    await api(`/api/vehicle-operations/stocktakes/${activeStocktake.value.id}/count`, {
      method: 'POST',
      body: JSON.stringify({ countedVins: vins }),
    })
    ElMessage.success('实盘 VIN 已保存')
    await loadStocktakes()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存实盘失败')
  }
}

async function completeStocktake() {
  if (!activeStocktake.value) return
  try {
    await api(`/api/vehicle-operations/stocktakes/${activeStocktake.value.id}/complete`, {
      method: 'POST',
    })
    ElMessage.success('盲盘已完成，盘盈盘亏结果已输出')
    stocktakeVisible.value = false
    await loadStocktakes()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '完成盘点失败')
  }
}

watch(activeTab, async (tab, oldTab) => {
  if (!oldTab || oldTab === tab) return
  snapshots[oldTab] = captureSnapshot(oldTab)
  await router.replace({ path: route.path, query: { ...route.query, tab } })
  await nextTick()
  const snapshot = snapshots[tab]
  const target = tab === 'transfers' ? transferQuery : stocktakeQuery
  if (snapshot) {
    restoreSnapshot(tab, snapshot)
    await target.syncUrl()
  }
  await nextTick()
  await loadActive()
})

onMounted(async () => {
  await Promise.all([loadVehicles(), loadActive()])
})
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>整车跨店调拨</h2>
        <p>创建调拨单、提交门店审批、调出方发车、调入方收车并生成集团内部往来。</p>
      </div>
      <div class="head-actions">
        <el-button type="primary" @click="createVisible = true">新建调拨</el-button>
        <el-button :loading="creatingStocktake" @click="createStocktake">创建盲盘单</el-button>
        <el-button :loading="loading" @click="loadActive">刷新</el-button>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="doc-tabs">
      <el-tab-pane label="整车调拨" name="transfers" />
      <el-tab-pane label="整车盲盘" name="stocktakes" />
    </el-tabs>

    <template v-if="activeTab === 'transfers'">
      <el-card class="table-card">
        <DocumentFilterBar
          v-model:keyword="transferFilter.keyword"
          v-model:status="transferFilter.status"
          v-model:time-field="transferFilter.timeField"
          v-model:date-range="transferFilter.dateRange"
          keyword-placeholder="调拨单号/VIN"
          :status-options="transferStatusOptions"
          :time-field-options="transferTimeFields"
          :show-export="true"
          :exporting="exporting"
          @search="handleTransferSearch"
          @reset="handleTransferReset"
          @export="exportTransfers"
        >
          <template #extra>
            <el-form-item>
              <el-select
                v-model="transferFilter.direction"
                placeholder="调拨方向"
                clearable
                style="width: 130px"
              >
                <el-option label="调出" value="OUT" />
                <el-option label="调入" value="IN" />
              </el-select>
            </el-form-item>
          </template>
        </DocumentFilterBar>
        <el-table
          ref="transferTableRef"
          v-loading="loading"
          :data="transfers"
          size="small"
          empty-text="暂无整车调拨单"
          show-summary
          :summary-method="transferSummaryMethod"
          :default-sort="sortDefault(transferFilter.sortField, transferFilter.sortOrder)"
          @sort-change="handleTransferSortChange"
        >
          <el-table-column prop="transferNo" label="调拨单号" min-width="170" sortable="custom" />
          <el-table-column prop="fromStoreId" label="调出店" width="90" sortable="custom" />
          <el-table-column prop="toStoreId" label="调入店" width="90" sortable="custom" />
          <el-table-column prop="totalCostCents" label="调拨成本" width="140" sortable="custom">
            <template #default="{ row }"><MoneyText :cents="row.totalCostCents" /></template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="130" sortable="custom">
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
          <el-table-column prop="createdAt" label="创建时间" min-width="170" sortable="custom" />
          <el-table-column label="操作" min-width="240">
            <template #default="{ row }">
              <el-button v-if="row.status === 'DRAFT'" link type="primary" @click="action(row, 'submit')">
                提交审批
              </el-button>
              <el-button v-if="row.status === 'APPROVED'" link type="primary" @click="action(row, 'ship')">
                调出方发车
              </el-button>
              <el-button v-if="row.status === 'SHIPPED'" link type="success" @click="action(row, 'receive')">
                调入方收车
              </el-button>
              <el-button
                v-if="['DRAFT', 'PENDING_APPROVAL', 'APPROVED'].includes(row.status)"
                link
                type="danger"
                @click="action(row, 'cancel')"
              >
                取消
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="table-footer">
          <DocumentCountHint :count="transferCount" :loading="transferCountLoading" @request="loadTransferCount" />
          <DocumentPager
            v-model:page="transferFilter.page"
            v-model:size="transferFilter.size"
            :has-next="transferHasNext"
            :loading="loading"
            @change="loadTransfers"
          />
        </div>
      </el-card>

      <el-card class="section">
        <template #header>车辆质损隔离</template>
        <el-table :data="vehicles" size="small" empty-text="暂无在库车辆">
          <el-table-column prop="vin" label="VIN" min-width="170" sortable />
          <el-table-column prop="status" label="库存状态" width="120" sortable>
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
          <el-table-column prop="damageStatus" label="质损状态" width="130" sortable>
            <template #default="{ row }"><StatusTag :status="row.damageStatus" /></template>
          </el-table-column>
          <el-table-column label="操作" width="230">
            <template #default="{ row }">
              <el-button
                v-if="row.damageStatus !== 'DAMAGED_LOCKED'"
                link
                type="danger"
                @click="markDamage(row.id, 'DAMAGED_LOCKED')"
              >
                标记质损
              </el-button>
              <el-button
                v-if="row.damageStatus === 'DAMAGED_LOCKED'"
                link
                type="success"
                @click="markDamage(row.id, 'REPAIRED')"
              >
                修复解禁
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </template>

    <el-card v-else class="table-card">
      <DocumentFilterBar
        v-model:keyword="stocktakeFilter.keyword"
        v-model:status="stocktakeFilter.status"
        v-model:time-field="stocktakeFilter.timeField"
        v-model:date-range="stocktakeFilter.dateRange"
        keyword-placeholder="盘点单号"
        :status-options="stocktakeStatusOptions"
        :time-field-options="stocktakeTimeFields"
        :show-export="true"
        :exporting="exporting"
        @search="handleStocktakeSearch"
        @reset="handleStocktakeReset"
        @export="exportStocktakes"
      />
      <el-table
        ref="stocktakeTableRef"
        v-loading="loading"
        :data="stocktakes"
        size="small"
        empty-text="暂无盘点单"
        show-summary
        :summary-method="stocktakeSummaryMethod"
        :default-sort="sortDefault(stocktakeFilter.sortField, stocktakeFilter.sortOrder)"
        @sort-change="handleStocktakeSortChange"
      >
        <el-table-column prop="stocktakeNo" label="盘点单号" min-width="180" sortable="custom" />
        <el-table-column prop="isBlind" label="盲盘" width="80" sortable="custom">
          <template #default="{ row }">{{ row.isBlind ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column prop="bookCount" label="账面数" width="90" sortable="custom" />
        <el-table-column prop="countedCount" label="实盘数" width="90" sortable="custom" />
        <el-table-column prop="gainCount" label="盘盈" width="80" sortable="custom" />
        <el-table-column prop="lossCount" label="盘亏" width="80" sortable="custom" />
        <el-table-column prop="status" label="状态" width="120" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="stocktakeDate" label="盘点基准日" width="130" sortable="custom" />
        <el-table-column prop="createdAt" label="创建时间" min-width="170" sortable="custom" />
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button link type="primary" @click="openStocktake(row)">
              {{ row.status === 'IN_PROGRESS' ? '录入实盘' : '查看' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="stocktakeCount" :loading="stocktakeCountLoading" @request="loadStocktakeCount" />
        <DocumentPager
          v-model:page="stocktakeFilter.page"
          v-model:size="stocktakeFilter.size"
          :has-next="stocktakeHasNext"
          :loading="loading"
          @change="loadStocktakes"
        />
      </div>
    </el-card>

    <el-drawer v-model="createVisible" title="新建整车调拨单" size="480px">
      <el-form label-position="top" :model="form" @submit.prevent="createTransfer">
        <el-form-item label="调入门店">
          <el-input v-model="form.toStoreId" />
        </el-form-item>
        <el-form-item label="在库车辆">
          <el-select v-model="form.vehicleId" style="width: 100%">
            <el-option
              v-for="vehicle in vehicles.filter((item) => item.status === 'IN_STOCK')"
              :key="vehicle.id"
              :label="`${vehicle.vin} / ${vehicle.damageStatus}`"
              :value="vehicle.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="createTransfer">创建调拨单</el-button>
        </el-form-item>
      </el-form>
    </el-drawer>

    <el-drawer
      v-model="stocktakeVisible"
      :title="activeStocktake ? `盘点单 ${activeStocktake.stocktakeNo}` : '盘点单'"
      size="520px"
    >
      <template v-if="activeStocktake">
        <div class="drawer-row">
          <StatusTag :status="activeStocktake.status" />
          <span>账面数：{{ activeStocktake.bookCount ?? '隐蔽' }}</span>
          <span>实盘数：{{ activeStocktake.countedCount ?? 0 }}</span>
          <span>盘盈：{{ activeStocktake.gainCount ?? 0 }}</span>
          <span>盘亏：{{ activeStocktake.lossCount ?? 0 }}</span>
        </div>
        <template v-if="activeStocktake.status === 'IN_PROGRESS'">
          <el-input
            v-model="countVins"
            type="textarea"
            :rows="4"
            class="count-input"
            placeholder="录入实盘 VIN（逗号或换行分隔）"
          />
          <div class="drawer-row">
            <el-button type="primary" @click="countStocktake">录入实盘 VIN</el-button>
            <el-button type="success" @click="completeStocktake">完成盘点并输出差异</el-button>
          </div>
        </template>
        <p v-else class="drawer-hint">盘点单已结束，仅支持查看结果。</p>
      </template>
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
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
}
.section {
  margin-top: var(--space-4);
}
.drawer-row {
  display: flex;
  gap: var(--space-2);
  flex-wrap: wrap;
  align-items: center;
  margin-bottom: var(--space-3);
}
.count-input {
  margin: var(--space-3) 0;
}
.drawer-hint {
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
</style>
