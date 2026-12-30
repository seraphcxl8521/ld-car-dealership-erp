<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { AftTransferOrder } from '../../api/types'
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
  summary?: Record<string, unknown> | null
}

const transfers = ref<AftTransferOrder[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const creating = ref(false)
const createVisible = ref(false)

const tableRef = ref<{ clearSort: () => void } | null>(null)
const queryState = useDocumentQuery({
  defaultTimeField: 'createdAt',
  defaults: { direction: '' },
})
const filter = queryState.query
const hasNext = computed(() => transfers.value.length >= filter.size)
const summaryMethod = createSummaryMethod({ moneyProps: ['total_cost_cents'] })

const statusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '已批准', value: 'APPROVED' },
  { label: '已发货', value: 'SHIPPED' },
  { label: '已收货', value: 'RECEIVED' },
  { label: '已取消', value: 'CANCELLED' },
]

const directionOptions = [
  { label: '调出', value: 'OUT' },
  { label: '调入', value: 'IN' },
]

const timeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '发货时间', value: 'shippedAt' },
  { label: '收货时间', value: 'receivedAt' },
]

const form = reactive({
  fromStoreId: '1102',
  fromWarehouseId: '5502',
  toStoreId: '1101',
  toWarehouseId: '5501',
  partSkuId: '4301',
  qty: 1,
})

async function load() {
  loading.value = true
  try {
    const params = queryState.buildQueryParams()
    const page = await api<PageResult<AftTransferOrder>>(
      `/api/aftersales/transfers?${params.toString()}`,
    )
    transfers.value = page.items
  } catch (error) {
    transfers.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载调拨单失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const params = queryState.buildCountParams()
    const result = await api<PageResult<AftTransferOrder>>(
      `/api/aftersales/transfers?${params.toString()}`,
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
    await downloadCsv(`/api/aftersales/transfers/export?${params.toString()}`, 'aft_transfers.csv')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function create() {
  creating.value = true
  try {
    await api('/api/aftersales/transfers', {
      method: 'POST',
      body: JSON.stringify({
        fromStoreId: Number(form.fromStoreId),
        fromWarehouseId: Number(form.fromWarehouseId),
        toStoreId: Number(form.toStoreId),
        toWarehouseId: Number(form.toWarehouseId),
        items: [{ partSkuId: Number(form.partSkuId), qty: form.qty }],
      }),
    })
    ElMessage.success('调拨单已创建')
    createVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建失败')
  } finally {
    creating.value = false
  }
}

async function action(row: AftTransferOrder, name: string) {
  try {
    await api(`/api/aftersales/transfers/${row.id}/${name}`, { method: 'POST' })
    ElMessage.success('操作成功')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>配件调拨</h2>
        <p>跨门店配件调拨：发起 → 审批 → 调出店发货 → 调入店收货，保持集团成本守恒。</p>
      </div>
      <div class="head-actions">
        <el-button @click="load" :loading="loading">刷新</el-button>
        <el-button type="primary" @click="createVisible = true">发起调拨</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <DocumentFilterBar
        v-model:keyword="filter.keyword"
        v-model:status="filter.status"
        v-model:time-field="filter.timeField"
        v-model:date-range="filter.dateRange"
        keyword-placeholder="调拨单号"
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
            <el-select v-model="filter.direction" placeholder="方向" clearable style="width: 120px">
              <el-option
                v-for="option in directionOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
        </template>
      </DocumentFilterBar>

      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="transfers"
        size="small"
        empty-text="暂无调拨单"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(filter.sortField, filter.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="transfer_no" label="调拨单号" min-width="170" sortable="custom" />
        <el-table-column prop="from_store_id" label="调出店" width="90" sortable="custom" />
        <el-table-column prop="to_store_id" label="调入店" width="90" sortable="custom" />
        <el-table-column prop="total_cost_cents" label="总成本" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.total_cost_cents" /></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="110" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="300">
          <template #default="{ row }">
            <el-button v-if="row.status === 'DRAFT'" link type="primary" @click="action(row, 'approve')">提交审批</el-button>
            <el-button v-if="row.status === 'APPROVED'" link type="primary" @click="action(row, 'ship')">发货</el-button>
            <el-button v-if="row.status === 'SHIPPED'" link type="success" @click="action(row, 'receive')">收货</el-button>
            <el-button v-if="['DRAFT', 'APPROVED'].includes(row.status)" link type="danger" @click="action(row, 'cancel')">取消</el-button>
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

    <el-drawer v-model="createVisible" title="发起调拨" size="520px">
      <el-form label-width="100px" :model="form" @submit.prevent="create">
        <el-form-item label="调出店"><el-input v-model="form.fromStoreId" /></el-form-item>
        <el-form-item label="调出仓"><el-input v-model="form.fromWarehouseId" /></el-form-item>
        <el-form-item label="调入店"><el-input v-model="form.toStoreId" /></el-form-item>
        <el-form-item label="调入仓"><el-input v-model="form.toWarehouseId" /></el-form-item>
        <el-form-item label="配件 SKU"><el-input v-model="form.partSkuId" /></el-form-item>
        <el-form-item label="数量"><el-input-number v-model="form.qty" :min="1" /></el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="create">创建调拨单</el-button>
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
</style>
