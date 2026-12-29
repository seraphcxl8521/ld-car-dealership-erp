<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { RefundOrder } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentPagination from '../../components/DocumentPagination.vue'
import DocumentSummaryBar from '../../components/DocumentSummaryBar.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  summary?: Record<string, string | number | null | undefined>
}

const refunds = ref<RefundOrder[]>([])
const total = ref(0)
const summary = ref<Record<string, string | number | null | undefined>>({})
const loading = ref(false)
const exporting = ref(false)
const acting = ref<string | null>(null)
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, setSort } = useDocumentQuery({
  defaults: { bizType: '' },
  defaultTimeField: 'createdAt',
})
const statusOptions = [
  { label: '待审批', value: 'PENDING_APPROVAL' },
  { label: '已通过', value: 'APPROVED' },
  { label: '处理中', value: 'PROCESSING' },
  { label: '已退款', value: 'SUCCESS' },
  { label: '失败', value: 'FAILED' },
  { label: '已驳回', value: 'REJECTED' },
]
const bizTypeOptions = [
  { label: '新车退订', value: 'VEHICLE_SALES' },
  { label: '售后反结算', value: 'WORK_ORDER' },
]
const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '退款完成时间', value: 'refundedAt' },
]

async function load() {
  loading.value = true
  try {
    const data = await api<PageResult<RefundOrder>>(
      `/api/finance/refunds?${buildQueryParams().toString()}`,
    )
    refunds.value = data.items
    total.value = Number(data.total)
    summary.value = data.summary ?? {}
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载退款单失败')
  } finally {
    loading.value = false
  }
}

async function handleSearch() {
  await search()
  await load()
}

async function handleReset() {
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
      `/api/finance/refunds/export${queryString ? `?${queryString}` : ''}`,
      'finance_refunds.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

function summaryItems() {
  const s = summary.value
  return [
    { label: '当前筛选', value: s.totalCount ?? 0 },
    { label: '退款总额', value: s.totalRefundCents, isMoney: true },
    { label: '违约金总额', value: s.totalPenaltyCents, isMoney: true },
  ]
}

async function disburse(row: RefundOrder) {
  const extRefundNo = window.prompt('请输入退款流水号（可选）', '') || undefined
  acting.value = row.id
  try {
    await api(`/api/finance/refunds/${row.id}/disburse`, {
      method: 'POST',
      body: JSON.stringify({ extRefundNo }),
    })
    ElMessage.success('退款已放款，VIN 锁与销售订单将同步更新')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '退款放款失败')
  } finally {
    acting.value = null
  }
}

async function review(row: RefundOrder, approve: boolean) {
  acting.value = row.id
  try {
    await api(`/api/finance/refunds/${row.id}/review`, {
      method: 'POST',
      body: JSON.stringify({ approve, reason: approve ? undefined : '复核驳回' }),
    })
    ElMessage.success(approve ? '退款复核已通过' : '退款复核已驳回')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '退款复核失败')
  } finally {
    acting.value = null
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>退款单复核与放款</h2>
        <p>新车退订与售后反结算共用统一退款单；出纳放款后写入 OUT 流水并通知业务域回写。</p>
      </div>
      <div class="actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card>
      <template #header>退款单列表</template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="退款单号/原单号"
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
            <el-select v-model="query.bizType" clearable placeholder="业务类型" style="width: 140px">
              <el-option
                v-for="option in bizTypeOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <DocumentSummaryBar :items="summaryItems()" />
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="refunds"
        size="small"
        empty-text="暂无退款单"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="refundNo" label="退款单号" min-width="180" sortable="custom" />
        <el-table-column prop="bizType" label="业务类型" width="130" sortable="custom" />
        <el-table-column prop="bizId" label="业务单据 ID" min-width="170" sortable="custom" />
        <el-table-column prop="refundCents" label="实退金额" width="130" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.refundCents" /></template>
        </el-table-column>
        <el-table-column prop="penaltyCents" label="违约金" width="120" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.penaltyCents" /></template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="180" sortable="custom" />
        <el-table-column prop="status" label="状态" width="130" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" min-width="220">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'PENDING_APPROVAL' && !row.approvalInstanceId"
              link
              type="success"
              :loading="acting === row.id"
              @click="review(row, true)"
            >
              复核通过
            </el-button>
            <el-button
              v-if="row.status === 'PENDING_APPROVAL' && !row.approvalInstanceId"
              link
              type="danger"
              :loading="acting === row.id"
              @click="review(row, false)"
            >
              驳回
            </el-button>
            <el-button
              v-if="row.status === 'APPROVED'"
              link
              type="primary"
              :loading="acting === row.id"
              @click="disburse(row)"
            >
              确认退款放款
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <DocumentPagination
        v-model:page="query.page"
        v-model:size="query.size"
        :total="total"
        @change="load"
      />
    </el-card>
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
.actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
}
</style>
