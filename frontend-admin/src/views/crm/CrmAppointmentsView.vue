<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { CrmAppointment } from '../../api/types'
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

const router = useRouter()
const appointments = ref<CrmAppointment[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const rescheduleVisible = ref(false)
const active = ref<CrmAppointment | null>(null)
const rescheduleForm = reactive({ appointedAt: '' })
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaultTimeField: 'appointedAt',
})
const hasNext = computed(() => appointments.value.length >= query.size)
const summaryMethod = createSummaryMethod({})
const statusOptions = [
  { label: '已确认', value: 'CONFIRMED' },
  { label: '已到店', value: 'ARRIVED' },
  { label: '已取消', value: 'CANCELLED' },
  { label: '未到店', value: 'NO_SHOW' },
]
const timeFieldOptions = [
  { label: '预约时间', value: 'appointedAt' },
  { label: '创建时间', value: 'createdAt' },
]

async function load() {
  loading.value = true
  try {
    const queryString = buildQueryParams().toString()
    const data = await api<PageResult<CrmAppointment>>(
      `/api/crm/appointments${queryString ? `?${queryString}` : ''}`,
    )
    appointments.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载预约失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const queryString = buildCountParams().toString()
    const result = await api<PageResult<CrmAppointment>>(
      `/api/crm/appointments${queryString ? `?${queryString}` : ''}`,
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
      `/api/crm/appointments/export${queryString ? `?${queryString}` : ''}`,
      'crm_appointments.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function action(row: CrmAppointment, name: string) {
  try {
    await api(`/api/crm/appointments/${row.id}/${name}`, { method: 'POST' })
    ElMessage.success('操作成功')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

function openReschedule(row: CrmAppointment) {
  active.value = row
  rescheduleForm.appointedAt = row.appointedAt
  rescheduleVisible.value = true
}

async function submitReschedule() {
  if (!active.value) return
  try {
    await api(`/api/crm/appointments/${active.value.id}/reschedule`, {
      method: 'PUT',
      body: JSON.stringify({ appointedAt: rescheduleForm.appointedAt }),
    })
    ElMessage.success('预约已改约')
    rescheduleVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '改约失败')
  }
}

function createReception(row: CrmAppointment) {
  router.push({ path: '/aftersales/work-orders', query: { appointmentId: row.id } })
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>CRM 预约</h2>
        <p>维保预约改约、取消、到店与转接车。</p>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-card class="table-card">
      <template #header>
        <div class="card-head">
          <span>预约列表</span>
        </div>
      </template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="车牌/VIN/客户"
        :status-options="statusOptions"
        :time-field-options="timeFieldOptions"
        :show-export="true"
        :exporting="exporting"
        @search="handleSearch"
        @reset="handleReset"
        @export="exportCsv"
      />
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="appointments"
        size="small"
        empty-text="暂无预约"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="apptNo" label="预约号" min-width="160" sortable="custom" />
        <el-table-column prop="vin" label="VIN" min-width="150" sortable="custom" />
        <el-table-column prop="plateNo" label="车牌" width="110" sortable="custom" />
        <el-table-column prop="appointedAt" label="预约时间" min-width="170" sortable="custom" />
        <el-table-column prop="serviceType" label="服务类型" width="110" sortable="custom" />
        <el-table-column prop="status" label="状态" width="100" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="receptionId" label="接车单 ID" min-width="150" sortable="custom" />
        <el-table-column label="操作" min-width="260">
          <template #default="{ row }">
            <el-button v-if="row.status === 'CONFIRMED'" link type="primary" @click="openReschedule(row)">
              改约
            </el-button>
            <el-button v-if="row.status === 'CONFIRMED'" link type="success" @click="action(row, 'arrive')">
              标记到店
            </el-button>
            <el-button v-if="row.status === 'CONFIRMED'" link @click="action(row, 'no-show')">未到店</el-button>
            <el-button v-if="row.status === 'CONFIRMED'" link type="danger" @click="action(row, 'cancel')">
              取消
            </el-button>
            <el-button v-if="row.status === 'CONFIRMED'" link type="primary" @click="createReception(row)">
              从预约接车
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

    <el-dialog v-model="rescheduleVisible" title="预约改约" width="420">
      <el-form label-width="86px">
        <el-form-item label="到店时间">
          <el-date-picker
            v-model="rescheduleForm.appointedAt"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rescheduleVisible = false">取消</el-button>
        <el-button type="primary" @click="submitReschedule">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; margin-bottom: 18px; }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
</style>
