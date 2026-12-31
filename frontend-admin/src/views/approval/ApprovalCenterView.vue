<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { ApprovalInstance } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { useSessionStore } from '../../stores/session'
import { createSummaryMethod } from '../../utils/tableSummary'

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

const session = useSessionStore()
const isGroupAdmin = computed(() => (session.user?.roles ?? []).includes('GROUP_ADMIN'))
const tab = ref<'todo' | 'mine'>('todo')
const items = ref<ApprovalInstance[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const acting = ref<string | null>(null)
const selected = ref<ApprovalInstance | null>(null)
const detailVisible = ref(false)
const rules = ref<Array<Record<string, unknown>>>([])
const rulesVisible = ref(false)
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaults: { bizType: '' },
  defaultTimeField: 'createdAt',
})
const hasNext = computed(() => items.value.length >= query.size)
const summaryMethod = createSummaryMethod({})
const statusOptions = [
  { label: '待审批', value: 'PENDING' },
  { label: '已通过', value: 'APPROVED' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '已取消', value: 'CANCELLED' },
]
const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '完成时间', value: 'finishedAt' },
]

async function load() {
  loading.value = true
  try {
    const params = buildQueryParams().toString()
    const data = await api<PageResult<ApprovalInstance>>(
      `/api/approvals/${tab.value}?${params}`,
    )
    items.value = data.items
  } catch (error) {
    items.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载审批列表失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const params = buildCountParams().toString()
    const result = await api<PageResult<ApprovalInstance>>(
      `/api/approvals/${tab.value}?${params}`,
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

async function switchTab(next: string | number) {
  tab.value = next === 'mine' ? 'mine' : 'todo'
  query.page = 1
  count.value = null
  await load()
}

async function exportCsv() {
  exporting.value = true
  try {
    const params = buildQueryParams({ includePaging: false })
    params.set('scope', tab.value)
    await downloadCsv(`/api/approvals/export?${params.toString()}`, `approvals_${tab.value}.csv`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function openDetail(row: ApprovalInstance) {
  selected.value = await api<ApprovalInstance>(`/api/approvals/${row.instanceId}`)
  detailVisible.value = true
}

async function act(row: ApprovalInstance, action: 'approve' | 'reject' | 'withdraw') {
  acting.value = `${row.instanceId}:${action}`
  try {
    await api(`/api/approvals/${row.instanceId}/${action}`, {
      method: 'POST',
      body: JSON.stringify({ comment: action === 'approve' ? '同意' : '操作', reason: '审批中心操作' }),
    })
    ElMessage.success(action === 'approve' ? '已通过' : action === 'reject' ? '已驳回' : '已撤回')
    detailVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '审批操作失败')
  } finally {
    acting.value = null
  }
}

async function openRules() {
  try {
    rules.value = await api<Array<Record<string, unknown>>>('/api/approvals/rules')
    rulesVisible.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载审批规则失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>审批中心</h2>
        <p>处理当前账号可审批的待办，或查看自己发起的审批。</p>
      </div>
      <div class="head-actions">
        <el-button v-if="isGroupAdmin" @click="openRules">审批规则</el-button>
        <el-button @click="load" :loading="loading">刷新</el-button>
      </div>
    </div>

    <el-tabs :model-value="tab" class="doc-tabs" @tab-change="switchTab">
      <el-tab-pane label="我的待办" name="todo" />
      <el-tab-pane label="我发起的" name="mine" />
    </el-tabs>

    <el-card class="table-card">
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="单号/摘要"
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
            <el-input v-model="query.bizType" clearable placeholder="业务类型" style="width: 140px" />
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="items"
        size="small"
        empty-text="暂无审批"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="title" label="标题" min-width="180" sortable="custom" />
        <el-table-column prop="bizType" label="业务类型" width="150" sortable="custom" />
        <el-table-column prop="bizNo" label="业务单号" min-width="150" sortable="custom" />
        <el-table-column prop="status" label="状态" width="110" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="currentStep" label="进度" width="90" sortable="custom">
          <template #default="{ row }">{{ row.currentStep }} / {{ row.totalSteps }}</template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="160" sortable="custom" />
        <el-table-column label="操作" width="250">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <template v-if="row.status === 'PENDING'">
              <el-button
                v-if="tab === 'todo'"
                link
                type="success"
                :loading="acting === `${row.instanceId}:approve`"
                @click="act(row, 'approve')"
              >
                通过
              </el-button>
              <el-button
                v-if="tab === 'todo'"
                link
                type="danger"
                :loading="acting === `${row.instanceId}:reject`"
                @click="act(row, 'reject')"
              >
                驳回
              </el-button>
              <el-button
                v-if="tab === 'mine'"
                link
                type="warning"
                :loading="acting === `${row.instanceId}:withdraw`"
                @click="act(row, 'withdraw')"
              >
                撤回
              </el-button>
            </template>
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

    <el-drawer v-model="detailVisible" title="审批详情" direction="rtl" size="66%">
      <template v-if="selected">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="标题">{{ selected.title }}</el-descriptions-item>
          <el-descriptions-item label="业务类型">{{ selected.bizType }}</el-descriptions-item>
          <el-descriptions-item label="业务单号">{{ selected.bizNo ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态"><StatusTag :status="selected.status" /></el-descriptions-item>
          <el-descriptions-item label="进度">{{ selected.currentStep }} / {{ selected.totalSteps }}</el-descriptions-item>
          <el-descriptions-item label="申请人 ID">{{ selected.applicantId }}</el-descriptions-item>
        </el-descriptions>
        <el-table class="tasks" :data="selected.tasks" size="small">
          <el-table-column prop="stepNo" label="步骤" width="70" sortable />
          <el-table-column prop="roleName" label="审批角色" min-width="130" sortable>
            <template #default="{ row }">{{ row.roleName ?? row.roleCode ?? '-' }}</template>
          </el-table-column>
          <el-table-column prop="action" label="动作" width="110" sortable />
          <el-table-column prop="comment" label="意见" min-width="140" sortable />
        </el-table>
      </template>
    </el-drawer>

    <el-dialog v-model="rulesVisible" title="审批规则（只读）" width="760px">
      <el-table :data="rules" size="small" empty-text="暂无规则">
        <el-table-column prop="bizType" label="业务类型" width="150" sortable />
        <el-table-column prop="storeId" label="门店" width="90" sortable />
        <el-table-column prop="ruleName" label="规则名称" min-width="160" sortable />
        <el-table-column prop="priority" label="优先级" width="80" sortable />
        <el-table-column prop="status" label="状态" width="100" sortable />
        <el-table-column prop="stepsJson" label="审批步骤" min-width="200" sortable />
      </el-table>
    </el-dialog>
  </div>
</template>

<style scoped>
.head-actions {
  display: flex;
  gap: var(--space-2);
}
.tasks {
  margin-top: var(--space-4);
}
</style>
