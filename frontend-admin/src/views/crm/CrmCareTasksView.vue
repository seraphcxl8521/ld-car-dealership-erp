<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { CrmCareTask, CrmTouchLog } from '../../api/types'
import StatusTag from '../../components/StatusTag.vue'

const tasks = ref<CrmCareTask[]>([])
const touchLogs = ref<CrmTouchLog[]>([])
const loading = ref(false)
const statusFilter = ref('')
const filter = reactive({ timeField: 'dueDate', dateRange: [] as string[] })
const activeTask = ref<CrmCareTask | null>(null)
const resultVisible = ref(false)
const touchVisible = ref(false)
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

async function load() {
  loading.value = true
  try {
    const params = new URLSearchParams()
    if (statusFilter.value) params.set('status', statusFilter.value)
    if (filter.timeField) params.set('timeField', filter.timeField)
    if (filter.dateRange.length === 2) {
      params.set('startDate', filter.dateRange[0])
      params.set('endDate', filter.dateRange[1])
    }
    const query = params.toString()
    ;[tasks.value, touchLogs.value] = await Promise.all([
      api<CrmCareTask[]>(`/api/crm/care-tasks${query ? `?${query}` : ''}`),
      api<CrmTouchLog[]>('/api/crm/touch-logs'),
    ])
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载关怀任务失败')
  } finally {
    loading.value = false
  }
}

function openResult(task: CrmCareTask) {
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
  <div>
    <div class="page-head">
      <div>
        <h2>CRM 关怀任务</h2>
        <p>交车回访、离厂回访与周期提醒；登记结果、一键预约与触达留痕。</p>
      </div>
      <div class="actions">
        <el-select v-model="filter.timeField" style="width: 130px" @change="load">
          <el-option label="到期日" value="dueDate" />
          <el-option label="创建时间" value="createdAt" />
          <el-option label="完成时间" value="completedAt" />
        </el-select>
        <el-date-picker
          v-model="filter.dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="width: 240px"
          @change="load"
        />
        <el-select v-model="statusFilter" clearable placeholder="状态" style="width: 130px" @change="load">
          <el-option label="待联系" value="PENDING" />
          <el-option label="已预约" value="APPOINTED" />
          <el-option label="已完成" value="COMPLETED" />
          <el-option label="已跳过" value="SKIPPED" />
        </el-select>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card>
      <template #header>任务列表</template>
      <el-table v-loading="loading" :data="tasks" size="small" empty-text="暂无关怀任务">
        <el-table-column prop="taskNo" label="任务编号" min-width="160" />
        <el-table-column prop="careType" label="类型" min-width="160" />
        <el-table-column prop="vin" label="VIN" min-width="140" />
        <el-table-column prop="dueDate" label="到期日" width="110" />
        <el-table-column prop="assigneeUserId" label="负责人" width="100" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" min-width="200">
          <template #default="{ row }">
            <el-button link type="primary" @click="openResult(row)">登记结果</el-button>
            <el-button link type="primary" @click="openTouch(row)">触达</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>触达记录</template>
      <el-table :data="touchLogs" size="small" empty-text="暂无触达记录">
        <el-table-column prop="channel" label="渠道" width="140" />
        <el-table-column prop="contentSummary" label="内容摘要" min-width="180" />
        <el-table-column label="状态" width="130">
          <template #default="{ row }">
            <el-tag v-if="row.sendStatus === 'DELIVERED'" type="success" effect="light">已送达</el-tag>
            <StatusTag v-else :status="row.sendStatus" />
          </template>
        </el-table-column>
        <el-table-column prop="extMsgId" label="外部消息号" min-width="180" />
        <el-table-column prop="failReason" label="失败/拦截原因" min-width="200" />
        <el-table-column prop="createdAt" label="时间" min-width="160" />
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
