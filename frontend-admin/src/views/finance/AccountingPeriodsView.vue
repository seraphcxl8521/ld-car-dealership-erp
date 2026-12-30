<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { AccountingPeriod } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { createSummaryMethod } from '../../utils/tableSummary'

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

const periods = ref<AccountingPeriod[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const acting = ref<string | null>(null)
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaults: { periodMonth: '' },
  defaultTimeField: 'createdAt',
})
const hasNext = computed(() => periods.value.length >= query.size)
const summaryMethod = createSummaryMethod({})
const statusOptions = [
  { label: '开放', value: 'OPEN' },
  { label: '已关账', value: 'CLOSED' },
  { label: '已反关账', value: 'REOPENED' },
]
const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '关账时间', value: 'closedAt' },
]

async function load() {
  loading.value = true
  try {
    const data = await api<PageResult<AccountingPeriod>>(
      `/api/finance/accounting-periods?${buildQueryParams().toString()}`,
    )
    periods.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载账期失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await api<PageResult<AccountingPeriod>>(
      `/api/finance/accounting-periods?${buildCountParams().toString()}`,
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
      `/api/finance/accounting-periods/export${queryString ? `?${queryString}` : ''}`,
      'finance_accounting_periods.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function closePeriod(period: AccountingPeriod) {
  acting.value = period.id
  try {
    await api(`/api/finance/accounting-periods/${period.periodMonth}/close`, { method: 'POST' })
    ElMessage.success(`${period.periodMonth} 已关账`)
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '关账失败')
  } finally {
    acting.value = null
  }
}

async function reopenPeriod(period: AccountingPeriod) {
  const reason = window.prompt('请输入反关账原因', '账务调整')
  if (!reason?.trim()) return
  acting.value = period.id
  try {
    await api(`/api/finance/accounting-periods/${period.periodMonth}/reopen`, {
      method: 'POST',
      body: JSON.stringify({ reason: reason.trim() }),
    })
    ElMessage.success('反关账审批已提交')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '反关账申请失败')
  } finally {
    acting.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>会计账期管理</h2>
        <p>存在待出纳复核或 OPEN 对账差异时禁止关账；历史账期反关账需集团财务审批。</p>
      </div>
      <div class="actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <template #header>账期列表</template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="账期 YYYY-MM"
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
              v-model="query.periodMonth"
              clearable
              placeholder="精确账期 YYYY-MM"
              style="width: 150px"
            />
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="periods"
        size="small"
        empty-text="暂无账期"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="storeId" label="门店" width="100" sortable="custom" />
        <el-table-column prop="periodMonth" label="账期" width="120" sortable="custom" />
        <el-table-column prop="status" label="状态" width="130" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="closedAt" label="关账时间" min-width="180" sortable="custom" />
        <el-table-column prop="reopenReason" label="反关账原因" min-width="180" sortable="custom" />
        <el-table-column label="操作" width="200">
          <template #default="{ row }">
            <el-button
              v-if="['OPEN', 'REOPENED'].includes(row.status)"
              link
              type="primary"
              :loading="acting === row.id"
              @click="closePeriod(row)"
            >
              关账
            </el-button>
            <el-button
              v-if="row.status === 'CLOSED'"
              link
              type="warning"
              :loading="acting === row.id"
              @click="reopenPeriod(row)"
            >
              申请反关账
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
