<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { AftStocktakeOrder } from '../../api/types'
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

const stocktakes = ref<AftStocktakeOrder[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const creating = ref(false)
const createVisible = ref(false)
const form = reactive({ warehouseId: '5501', scopeType: 'FULL', blind: true })
const countVisible = ref(false)
const countTarget = ref<AftStocktakeOrder | null>(null)
const countItems = ref<Array<{ itemId: string; countedQty: number; remark: string }>>([])

const tableRef = ref<{ clearSort: () => void } | null>(null)
const queryState = useDocumentQuery({
  defaultTimeField: 'createdAt',
})
const filter = queryState.query
const hasNext = computed(() => stocktakes.value.length >= filter.size)
const summaryMethod = createSummaryMethod({ moneyProps: ['total_diff_cost_cents'] })

const statusOptions = [
  { label: '盘点中', value: 'IN_PROGRESS' },
  { label: '待审批', value: 'PENDING_APPROVAL' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已取消', value: 'CANCELLED' },
]

const timeFields = [
  { label: '创建时间', value: 'createdAt' },
  { label: '盘点基准日', value: 'stocktakeDate' },
  { label: '完成时间', value: 'completedAt' },
]

async function load() {
  loading.value = true
  try {
    const params = queryState.buildQueryParams()
    const page = await api<PageResult<AftStocktakeOrder>>(
      `/api/aftersales/stocktakes?${params.toString()}`,
    )
    stocktakes.value = page.items
  } catch (error) {
    stocktakes.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载盘点单失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const params = queryState.buildCountParams()
    const result = await api<PageResult<AftStocktakeOrder>>(
      `/api/aftersales/stocktakes?${params.toString()}`,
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
    await downloadCsv(`/api/aftersales/stocktakes/export?${params.toString()}`, 'aft_stocktakes.csv')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function create() {
  creating.value = true
  try {
    await api('/api/aftersales/stocktakes', {
      method: 'POST',
      body: JSON.stringify({
        warehouseId: Number(form.warehouseId),
        scopeType: form.scopeType,
        blind: form.blind,
      }),
    })
    ElMessage.success('盘点单已创建，库存已冻结')
    createVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建失败')
  } finally {
    creating.value = false
  }
}

async function openCount(row: AftStocktakeOrder) {
  try {
    const detail = await api<{ items: Array<Record<string, unknown>> }>(`/api/aftersales/stocktakes/${row.id}`)
    countItems.value = detail.items.map((item) => ({
      itemId: String(item.id),
      countedQty: item.counted_qty === null || item.counted_qty === undefined ? 0 : Number(item.counted_qty),
      remark: '',
    }))
    countTarget.value = row
    countVisible.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载盘点明细失败')
  }
}

async function submitCount() {
  if (!countTarget.value) return
  try {
    await api(`/api/aftersales/stocktakes/${countTarget.value.id}/count`, {
      method: 'POST',
      body: JSON.stringify({ items: countItems.value }),
    })
    ElMessage.success('实盘数已保存')
    countVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存失败')
  }
}

async function action(row: AftStocktakeOrder, name: string) {
  try {
    await api(`/api/aftersales/stocktakes/${row.id}/${name}`, { method: 'POST' })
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
        <h2>配件盘点</h2>
        <p>创建盘点单 → 录入实盘 → 提交审批 → 审批后按 FIFO 盘亏/最新成本盘盈调整。</p>
      </div>
      <div class="head-actions">
        <el-button @click="load" :loading="loading">刷新</el-button>
        <el-button type="primary" @click="createVisible = true">创建盘点单</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <DocumentFilterBar
        v-model:keyword="filter.keyword"
        v-model:status="filter.status"
        v-model:time-field="filter.timeField"
        v-model:date-range="filter.dateRange"
        keyword-placeholder="盘点单号"
        :status-options="statusOptions"
        :time-field-options="timeFields"
        show-export
        :exporting="exporting"
        @search="search"
        @reset="reset"
        @export="exportCsv"
      />

      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="stocktakes"
        size="small"
        empty-text="暂无盘点单"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(filter.sortField, filter.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="stocktake_no" label="盘点单号" min-width="170" sortable="custom" />
        <el-table-column prop="scope_type" label="范围" width="100" sortable="custom" />
        <el-table-column prop="warehouse_id" label="仓库" width="100" sortable="custom" />
        <el-table-column prop="total_diff_cost_cents" label="差异成本" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.total_diff_cost_cents" /></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="130" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="260">
          <template #default="{ row }">
            <el-button v-if="row.status === 'IN_PROGRESS'" link type="primary" @click="openCount(row)">录入实盘</el-button>
            <el-button v-if="row.status === 'IN_PROGRESS'" link type="success" @click="action(row, 'submit')">提交审批</el-button>
            <el-button v-if="['IN_PROGRESS', 'PENDING_APPROVAL'].includes(row.status)" link type="danger" @click="action(row, 'cancel')">取消</el-button>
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

    <el-drawer v-model="createVisible" title="创建盘点单" size="480px">
      <el-form label-width="100px" :model="form" @submit.prevent="create">
        <el-form-item label="仓库 ID"><el-input v-model="form.warehouseId" /></el-form-item>
        <el-form-item label="范围">
          <el-select v-model="form.scopeType" style="width: 100%">
            <el-option label="全盘" value="FULL" />
            <el-option label="按品类" value="CATEGORY" />
            <el-option label="抽盘" value="SPOT" />
          </el-select>
        </el-form-item>
        <el-form-item label="盲盘"><el-switch v-model="form.blind" /></el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="create">创建盘点单</el-button>
          <el-button @click="createVisible = false">取消</el-button>
        </el-form-item>
      </el-form>
    </el-drawer>

    <el-dialog v-model="countVisible" title="录入实盘数量" width="640px">
      <el-table :data="countItems" size="small">
        <el-table-column prop="itemId" label="明细 ID" min-width="170" sortable />
        <el-table-column prop="countedQty" label="实盘数量" sortable>
          <template #default="{ row }"><el-input-number v-model="row.countedQty" :min="0" /></template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" sortable>
          <template #default="{ row }"><el-input v-model="row.remark" /></template>
        </el-table-column>
      </el-table>
      <template #footer><el-button type="primary" @click="submitCount">保存实盘</el-button></template>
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
</style>
