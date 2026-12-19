<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { CrmAppointment } from '../../api/types'
import StatusTag from '../../components/StatusTag.vue'

const router = useRouter()
const appointments = ref<CrmAppointment[]>([])
const loading = ref(false)
const rescheduleVisible = ref(false)
const active = ref<CrmAppointment | null>(null)
const rescheduleForm = reactive({ apptTime: '' })

async function load() {
  loading.value = true
  try {
    appointments.value = await api<CrmAppointment[]>('/api/crm/appointments')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载预约失败')
  } finally {
    loading.value = false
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
  rescheduleForm.apptTime = row.apptTime
  rescheduleVisible.value = true
}

async function submitReschedule() {
  if (!active.value) return
  try {
    await api(`/api/crm/appointments/${active.value.id}/reschedule`, {
      method: 'PUT',
      body: JSON.stringify({ apptTime: rescheduleForm.apptTime }),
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
  <div>
    <div class="page-head">
      <div>
        <h2>CRM 预约</h2>
        <p>维保预约改约、取消、到店与转接车。</p>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-card>
      <template #header>预约列表</template>
      <el-table v-loading="loading" :data="appointments" size="small" empty-text="暂无预约">
        <el-table-column prop="apptNo" label="预约号" min-width="160" />
        <el-table-column prop="vin" label="VIN" min-width="150" />
        <el-table-column prop="plateNo" label="车牌" width="110" />
        <el-table-column prop="apptTime" label="预约时间" min-width="170" />
        <el-table-column prop="serviceType" label="服务类型" width="110" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="receptionId" label="接车单 ID" min-width="150" />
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
    </el-card>

    <el-dialog v-model="rescheduleVisible" title="预约改约" width="420">
      <el-form label-width="86px">
        <el-form-item label="到店时间">
          <el-date-picker
            v-model="rescheduleForm.apptTime"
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
</style>
