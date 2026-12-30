<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { CrmCareTask, CrmTouchLog } from '../../api/types'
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

const tasks = ref<CrmCareTask[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const touchLogs = ref<CrmTouchLog[]>([])
const loading = ref(false)
const exporting = ref(false)
const activeTask = ref<CrmCareTask | null>(null)
const resultVisible = ref(false)
const touchVisible = ref(false)
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaults: { storeId: '', assigneeUserId: '' },
  defaultTimeField: 'dueDate',
})
const hasNext = computed(() => tasks.value.length >= query.size)
const summaryMethod = createSummaryMethod({})
const statusOptions = [
  { label: '待联系', value: 'PENDING' },
  { label: '已预约', value: 'APPOINTED' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已跳过', value: 'SKIPPED' },
]
const timeFieldOptions = [
  { label: '到期日', value: 'dueDate' },
  { label: '创建时间', value: 'createdAt' },
  { label: '完成时间', value: 'completedAt' },
]
const resultForm = reactive({
  followResult: 'APPOINTED',
  remark: '',
  appointedAt: '',
  serviceType: 'MAINTENANCE',
})
const touchForm = reactive({
  channel: 'SMS',
  templateCode: 'CARE_FOLLOW',
  contentSummary: '关怀提醒',
})
const closedStatuses = ['COMPLETED', 'CLOSED', 'SKIPPED']
const isTaskClosed = (task: CrmCareTask) => closedStatuses.includes(task.status)

async function load() {
  loading.value = true
  try {
    const queryString = buildQueryParams().toString()
    const [taskPage, logs] = await Promise.all([
      api<PageResult<CrmCareTask>>(`/api/crm/care-tasks?${queryString}`),
      api<CrmTouchLog[]>('/api/crm/touch-logs'),
    ])
    tasks.value = taskPage.items
    touchLogs.value = logs
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载关怀任务失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const queryString = buildCountParams().toString()
    const result = await api<PageResult<CrmCareTask>>(`/api/crm/care-tasks?${queryString}`)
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
      `/api/crm/care-tasks/export${queryString ? `?${queryString}` : ''}`,
      'crm_care_tasks.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

function openResult(task: CrmCareTask) {
  if (isTaskClosed(task)) return
  activeTask.value = task
  resultForm.followResult = 'APPOINTED'
  resultForm.remark = ''
  resultForm.appointedAt = ''
  resultForm.serviceType = 'MAINTENANCE'
  resultVisible.value = true
}

function openTouch(task: CrmCareTask) {
  activeTask.value = task
  touchVisible.value = true
}

async function submitResult() {
  if (!activeTask.value) return
  try {
    await api(`/api/crm/care-tasks/${activeTask.value.id}/result`, {
      method: 'POST',
      body: JSON.stringify({
        followResult: resultForm.followResult,
        remark: resultForm.remark,
        appointedAt: resultForm.followResult === 'APPOINTED' ? resultForm.appointedAt : null,
        serviceType: resultForm.followResult === 'APPOINTED' ? resultForm.serviceType : null,
      }),
    })
    ElMessage.success(resultForm.followResult === 'APPOINTED' ? '已登记并创建预约' : '已登记跟进结果')
    resultVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '登记失败')
  }
}

async function submitTouch() {
  if (!activeTask.value) return
  try {
    const result = await api<CrmTouchLog>(`/api/crm/care-tasks/${activeTask.value.id}/touch`, {
      method: 'POST',
      body: JSON.stringify({
        channel: touchForm.channel,
        templateCode: touchForm.templateCode,
        contentSummary: touchForm.contentSummary,
      }),
    })
    if (result.sendStatus.startsWith('BLOCKED')) {
      ElMessage.warning(`触达被拦截：${result.sendStatus}`)
    } else {
      ElMessage.success('触达已发送')
    }
    touchVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '触达失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>CRM 关怀任务</h2>
        <p>交车回访、离厂回访与周期提醒；登记结果、一键预约与触达留痕。</p>
      </div>
      <div class="actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <template #header>任务列表</template>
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
      >
        <template #extra>
          <el-form-item>
            <el-input v-model="query.storeId" clearable placeholder="门店 ID" style="width: 110px" />
          </el-form-item>
          <el-form-item>
            <el-input v-model="query.assigneeUserId" clearable placeholder="负责人 ID" style="width: 120px" />
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="tasks"
        size="small"
        empty-text="暂无关怀任务"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="taskNo" label="任务编号" min-width="160" sortable="custom" />
        <el-table-column prop="careType" label="类型" min-width="160" sortable="custom" />
        <el-table-column prop="vin" label="VIN" min-width="140" sortable="custom" />
        <el-table-column prop="dueDate" label="到期日" width="110" sortable="custom" />
        <el-table-column prop="assigneeUserId" label="负责人" width="100" sortable="custom" />
        <el-table-column prop="status" label="状态" width="100" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" min-width="200">
          <template #default="{ row }">
            <el-button v-if="!isTaskClosed(row)" link type="primary" @click="openResult(row)">登记结果</el-button>
            <el-button link type="primary" @click="openTouch(row)">触达</el-button>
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

    <el-card class="section">
      <template #header>触达记录</template>
      <el-table :data="touchLogs" size="small" empty-text="暂无触达记录">
        <el-table-column prop="channel" label="渠道" width="140" sortable />
        <el-table-column prop="contentSummary" label="内容摘要" min-width="180" sortable />
        <el-table-column prop="sendStatus" label="状态" width="130" sortable>
          <template #default="{ row }">
            <el-tag v-if="row.sendStatus === 'DELIVERED'" type="success" effect="light">已送达</el-tag>
            <StatusTag v-else :status="row.sendStatus" />
          </template>
        </el-table-column>
        <el-table-column prop="extMsgId" label="外部消息号" min-width="180" sortable />
        <el-table-column prop="failReason" label="失败/拦截原因" min-width="200" sortable />
        <el-table-column prop="createdAt" label="时间" min-width="160" sortable />
      </el-table>
    </el-card>

    <el-dialog v-model="resultVisible" title="登记跟进结果" width="460">
      <el-form label-width="86px">
        <el-form-item label="结果">
          <el-select v-model="resultForm.followResult" style="width: 200px">
            <el-option label="已预约" value="APPOINTED" />
            <el-option label="暂不需要" value="NOT_NEEDED" />
            <el-option label="无人接听" value="NO_ANSWER" />
            <el-option label="战败流失" value="LOST" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="resultForm.followResult === 'APPOINTED'" label="预约时间">
          <el-date-picker
            v-model="resultForm.appointedAt"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="选择到店时间"
          />
        </el-form-item>
        <el-form-item v-if="resultForm.followResult === 'APPOINTED'" label="服务类型">
          <el-select v-model="resultForm.serviceType" style="width: 200px">
            <el-option label="保养" value="MAINTENANCE" />
            <el-option label="维修" value="REPAIR" />
            <el-option label="保险" value="INSURANCE" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="resultForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resultVisible = false">取消</el-button>
        <el-button type="primary" @click="submitResult">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="touchVisible" title="发送关怀触达" width="460">
      <el-form label-width="86px">
        <el-form-item label="渠道">
          <el-select v-model="touchForm.channel" style="width: 200px">
            <el-option label="短信" value="SMS" />
            <el-option label="企业微信" value="WECOM_EXTERNAL" />
          </el-select>
        </el-form-item>
        <el-form-item label="模板编码">
          <el-input v-model="touchForm.templateCode" />
        </el-form-item>
        <el-form-item label="内容摘要">
          <el-input v-model="touchForm.contentSummary" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="touchVisible = false">取消</el-button>
        <el-button type="primary" @click="submitTouch">发送</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; margin-bottom: 18px; }
.actions { display: flex; align-items: center; gap: var(--space-2); }
.section { margin-top: var(--space-4); }
</style>
