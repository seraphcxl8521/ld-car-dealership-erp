<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { useSessionStore } from '../../stores/session'

interface SyncConfig {
  id?: string | number
  providerType: string
  corpId?: string
  appKey?: string
  appSecretConfigured?: boolean
  appSecretMasked?: string
  syncEnabled?: boolean
  autoSyncCron?: string
  lastSyncAt?: string
}

interface SyncLog {
  id: string | number
  storeId: string | number
  providerType: string
  syncType: string
  startDate?: string
  endDate?: string
  status: string
  totalCount: number
  successCount: number
  failedCount: number
  skippedAdjustedCount: number
  errorSummary?: string
  triggeredBy: string
  startedAt?: string
  finishedAt?: string
}

interface AttendanceRecord {
  id: string | number
  storeId: string | number
  departmentId: string | number
  employeeId: string | number
  workDate: string
  attendanceStatus: string
  lateMinutes: number
  earlyLeaveMinutes: number
  leaveType?: string
  leaveHours: number
  overtimeHours: number
  workDayValue: number
  sourceType: string
  rawSnapshotJson?: unknown
  adjustStatus: string
  adjustReason?: string
  adjustedBy?: string | number
  adjustedAt?: string
}

interface PeriodLock {
  id: string | number
  storeId: string | number
  yearMonth: string
  lockStatus: string
  lockedBy?: string | number
  lockedAt?: string
  unlockReason?: string
  unlockedBy?: string | number
  unlockedAt?: string
}

interface EmployeeOption {
  id: string | number
  employeeNo: string
  employeeName: string
  storeId: string | number
}

const session = useSessionStore()
const roles = computed(() => new Set(session.user?.roles ?? []))
const isHrAdmin = computed(() => ['GROUP_ADMIN', 'HR_ADMIN'].some((role) => roles.value.has(role)))
const canManageAttendance = computed(() => ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR'].some((role) => roles.value.has(role)))
const canUnlock = computed(() => ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_GM'].some((role) => roles.value.has(role)))

const config = ref<SyncConfig | null>(null)
const configForm = reactive({
  providerType: 'MOCK',
  corpId: '',
  appKey: '',
  appSecret: '',
  syncEnabled: false,
  autoSyncCron: '0 2 * * *',
})
const logs = ref<SyncLog[]>([])
const attendance = ref<AttendanceRecord[]>([])
const locks = ref<PeriodLock[]>([])
const employees = ref<EmployeeOption[]>([])
const loading = ref(false)
const syncing = ref(false)
const filter = reactive({
  storeId: '',
  employeeId: '',
  startDate: '2026-12-01',
  endDate: '2026-12-31',
  adjustStatus: '',
})
const syncRange = reactive({ storeId: String(session.user?.storeId ?? ''), startDate: '2026-12-01', endDate: '2026-12-10' })
const lockForm = reactive({ storeId: String(session.user?.storeId ?? ''), yearMonth: '2026-12' })

const adjustDialog = ref(false)
const adjustForm = reactive({
  id: '',
  attendanceStatus: 'NORMAL',
  lateMinutes: 0,
  earlyLeaveMinutes: 0,
  leaveType: '',
  leaveHours: 0,
  overtimeHours: 0,
  workDayValue: 1,
  reason: '',
})

const statusLabels: Record<string, string> = {
  NORMAL: '正常',
  LATE: '迟到',
  EARLY_LEAVE: '早退',
  MISSING_CARD: '缺卡',
  ABSENT: '旷工',
  LEAVE: '请假',
  BUSINESS_TRIP: '出差',
  REST: '休息',
}

async function load() {
  loading.value = true
  try {
    const [cfg, logList, lockList, employeeList] = await Promise.all([
      api<SyncConfig | null>('/api/hr/sync-config'),
      api<SyncLog[]>('/api/hr/sync-logs'),
      api<PeriodLock[]>('/api/hr/attendance/locks'),
      api<EmployeeOption[]>('/api/hr/employees'),
    ])
    config.value = cfg
    if (cfg) {
      configForm.providerType = cfg.providerType
      configForm.corpId = cfg.corpId ?? ''
      configForm.appKey = cfg.appKey ?? ''
      configForm.appSecret = ''
      configForm.syncEnabled = Boolean(cfg.syncEnabled)
      configForm.autoSyncCron = cfg.autoSyncCron ?? '0 2 * * *'
    }
    logs.value = logList
    locks.value = lockList
    employees.value = employeeList
    await loadAttendance()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载考勤数据失败')
  } finally {
    loading.value = false
  }
}

async function loadAttendance() {
  const params = new URLSearchParams()
  if (filter.storeId) params.set('storeId', filter.storeId)
  if (filter.employeeId) params.set('employeeId', filter.employeeId)
  if (filter.startDate) params.set('startDate', filter.startDate)
  if (filter.endDate) params.set('endDate', filter.endDate)
  if (filter.adjustStatus) params.set('adjustStatus', filter.adjustStatus)
  attendance.value = await api<AttendanceRecord[]>(`/api/hr/attendance?${params.toString()}`)
}

async function saveSyncConfig() {
  try {
    const payload: Record<string, unknown> = {
      providerType: configForm.providerType,
      corpId: configForm.corpId || null,
      appKey: configForm.appKey || null,
      syncEnabled: configForm.syncEnabled,
      autoSyncCron: configForm.autoSyncCron || null,
    }
    if (configForm.appSecret) payload.appSecret = configForm.appSecret
    config.value = await api<SyncConfig>('/api/hr/sync-config', {
      method: 'POST',
      body: JSON.stringify(payload),
    })
    configForm.appSecret = ''
    ElMessage.success('同步配置已保存（密钥已加密存储，不回显明文）')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存同步配置失败')
  }
}

async function triggerAttendanceSync() {
  syncing.value = true
  try {
    const result = await api<SyncLog>('/api/hr/sync/attendance', {
      method: 'POST',
      body: JSON.stringify({
        storeId: syncRange.storeId ? Number(syncRange.storeId) : 0,
        startDate: syncRange.startDate,
        endDate: syncRange.endDate,
      }),
    })
    ElMessage.success(
      `同步完成：成功 ${result.successCount}，跳过人工修正 ${result.skippedAdjustedCount}，失败 ${result.failedCount}`,
    )
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '考勤同步失败')
  } finally {
    syncing.value = false
  }
}

async function triggerOrgSync() {
  syncing.value = true
  try {
    await api('/api/hr/sync/organization', {
      method: 'POST',
      body: JSON.stringify({ storeId: syncRange.storeId ? Number(syncRange.storeId) : 0 }),
    })
    ElMessage.success('组织同步批次已执行')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '组织同步失败')
  } finally {
    syncing.value = false
  }
}

function openAdjust(record: AttendanceRecord) {
  adjustForm.id = String(record.id)
  adjustForm.attendanceStatus = record.attendanceStatus
  adjustForm.lateMinutes = record.lateMinutes ?? 0
  adjustForm.earlyLeaveMinutes = record.earlyLeaveMinutes ?? 0
  adjustForm.leaveType = record.leaveType ?? ''
  adjustForm.leaveHours = record.leaveHours ?? 0
  adjustForm.overtimeHours = record.overtimeHours ?? 0
  adjustForm.workDayValue = record.workDayValue ?? 1
  adjustForm.reason = ''
  adjustDialog.value = true
}

async function saveAdjust() {
  if (!adjustForm.reason.trim()) {
    ElMessage.warning('请填写人工修正原因')
    return
  }
  try {
    await api(`/api/hr/attendance/${adjustForm.id}/adjust`, {
      method: 'POST',
      body: JSON.stringify({
        attendanceStatus: adjustForm.attendanceStatus,
        lateMinutes: adjustForm.lateMinutes,
        earlyLeaveMinutes: adjustForm.earlyLeaveMinutes,
        leaveType: adjustForm.leaveType || null,
        leaveHours: adjustForm.leaveHours,
        overtimeHours: adjustForm.overtimeHours,
        workDayValue: adjustForm.workDayValue,
        reason: adjustForm.reason,
      }),
    })
    ElMessage.success('考勤已人工修正并写入审计')
    adjustDialog.value = false
    await loadAttendance()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '修正考勤失败')
  }
}

async function lockPeriod() {
  try {
    await api('/api/hr/attendance/locks', {
      method: 'POST',
      body: JSON.stringify({
        storeId: Number(lockForm.storeId),
        yearMonth: lockForm.yearMonth,
      }),
    })
    ElMessage.success('考勤月度已锁定')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '锁定考勤失败')
  }
}

async function unlockPeriod(lock: PeriodLock) {
  const reason = window.prompt(`解锁 ${lock.yearMonth}（门店 ${lock.storeId}）的原因：`)
  if (!reason) return
  try {
    await api('/api/hr/attendance/locks/unlock', {
      method: 'POST',
      body: JSON.stringify({ storeId: lock.storeId, yearMonth: lock.yearMonth, reason }),
    })
    ElMessage.success('考勤月度已解锁并写入审计')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '解锁考勤失败')
  }
}

function employeeName(employeeId: string | number) {
  return employees.value.find((item) => String(item.id) === String(employeeId))?.employeeName ?? String(employeeId)
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>考勤管理与同步</h2>
        <p>配置钉钉/企微/模拟同步源、触发考勤同步、核对日结并执行人工修正与月度锁定。</p>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-card v-if="isHrAdmin" class="section">
      <template #header>外部同步配置</template>
      <el-form label-width="110px" class="config-form">
        <el-form-item label="同步源">
          <el-select v-model="configForm.providerType" style="width: 220px">
            <el-option label="Mock 模拟适配器" value="MOCK" />
            <el-option label="钉钉（DINGTALK）" value="DINGTALK" />
            <el-option label="企业微信（WECOM）" value="WECOM" />
            <el-option label="本地手工（MANUAL）" value="MANUAL" />
          </el-select>
        </el-form-item>
        <el-form-item label="CorpId">
          <el-input v-model="configForm.corpId" style="width: 280px" />
        </el-form-item>
        <el-form-item label="AppKey">
          <el-input v-model="configForm.appKey" style="width: 280px" />
        </el-form-item>
        <el-form-item label="AppSecret">
          <el-input
            v-model="configForm.appSecret"
            type="password"
            show-password
            style="width: 280px"
            :placeholder="config?.appSecretConfigured ? `已配置（${config.appSecretMasked}），留空不修改` : '输入应用密钥'"
          />
        </el-form-item>
        <el-form-item label="自动同步">
          <el-switch v-model="configForm.syncEnabled" />
          <el-input v-model="configForm.autoSyncCron" placeholder="Cron" style="width: 180px; margin-left: 12px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="saveSyncConfig">保存配置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card v-if="isHrAdmin" class="section">
      <template #header>同步触发</template>
      <div class="sync-bar">
        <el-select v-model="syncRange.storeId" placeholder="全集团" clearable style="width: 140px">
          <el-option label="全集团（0）" value="0" />
          <el-option v-for="id in session.user?.allowedStores ?? []" :key="id" :label="`门店 ${id}`" :value="String(id)" />
        </el-select>
        <el-date-picker v-model="syncRange.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" />
        <el-date-picker v-model="syncRange.endDate" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" />
        <el-button type="primary" :loading="syncing" @click="triggerAttendanceSync">同步考勤日结</el-button>
        <el-button :loading="syncing" @click="triggerOrgSync">同步组织员工</el-button>
      </div>
      <el-table :data="logs" size="small" class="mt-12" empty-text="暂无同步日志">
        <el-table-column prop="providerType" label="数据源" width="100" />
        <el-table-column prop="syncType" label="批次类型" width="110" />
        <el-table-column label="日期区间" min-width="190">
          <template #default="{ row }">{{ row.startDate || '-' }} ~ {{ row.endDate || '-' }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="120" />
        <el-table-column prop="totalCount" label="总数" width="70" />
        <el-table-column prop="successCount" label="成功" width="70" />
        <el-table-column prop="skippedAdjustedCount" label="跳过修正" width="90" />
        <el-table-column prop="failedCount" label="失败" width="70" />
        <el-table-column prop="errorSummary" label="错误摘要" min-width="180" show-overflow-tooltip />
        <el-table-column prop="triggeredBy" label="触发人" width="110" />
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="card-head">
          <span>考勤日结</span>
          <div class="head-actions">
            <el-select v-model="filter.storeId" clearable placeholder="门店" size="small" style="width: 120px">
              <el-option v-for="id in session.user?.allowedStores ?? []" :key="id" :label="`门店 ${id}`" :value="String(id)" />
            </el-select>
            <el-select v-model="filter.employeeId" clearable placeholder="员工" size="small" style="width: 150px">
              <el-option
                v-for="employee in employees"
                :key="String(employee.id)"
                :label="`${employee.employeeName}（${employee.employeeNo}）`"
                :value="String(employee.id)"
              />
            </el-select>
            <el-select v-model="filter.adjustStatus" clearable placeholder="修正状态" size="small" style="width: 130px">
              <el-option label="原始" value="ORIGINAL" />
              <el-option label="人工修正" value="MANUALLY_ADJUSTED" />
            </el-select>
            <el-date-picker v-model="filter.startDate" type="date" value-format="YYYY-MM-DD" size="small" style="width: 140px" />
            <el-date-picker v-model="filter.endDate" type="date" value-format="YYYY-MM-DD" size="small" style="width: 140px" />
            <el-button size="small" @click="loadAttendance">查询</el-button>
          </div>
        </div>
      </template>
      <el-table :data="attendance" size="small" empty-text="暂无考勤记录">
        <el-table-column prop="workDate" label="日期" width="110" />
        <el-table-column label="员工" width="120">
          <template #default="{ row }">{{ employeeName(row.employeeId) }}</template>
        </el-table-column>
        <el-table-column prop="storeId" label="门店" width="80" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">{{ statusLabels[row.attendanceStatus] ?? row.attendanceStatus }}</template>
        </el-table-column>
        <el-table-column prop="lateMinutes" label="迟到(分)" width="80" />
        <el-table-column prop="earlyLeaveMinutes" label="早退(分)" width="80" />
        <el-table-column prop="leaveHours" label="请假(时)" width="80" />
        <el-table-column prop="overtimeHours" label="加班(时)" width="80" />
        <el-table-column prop="workDayValue" label="折算天数" width="90" />
        <el-table-column label="调整状态" width="110">
          <template #default="{ row }">
            <el-tag :type="row.adjustStatus === 'MANUALLY_ADJUSTED' ? 'warning' : 'info'">
              {{ row.adjustStatus === 'MANUALLY_ADJUSTED' ? '人工修正' : '原始' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="adjustReason" label="修正原因" min-width="140" show-overflow-tooltip />
        <el-table-column v-if="canManageAttendance" label="操作" width="100">
          <template #default="{ row }">
            <el-button link type="primary" @click="openAdjust(row)">人工修正</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="card-head">
          <span>考勤月度锁定</span>
          <div v-if="canManageAttendance" class="head-actions">
            <el-select v-model="lockForm.storeId" style="width: 120px" size="small">
              <el-option v-for="id in session.user?.allowedStores ?? []" :key="id" :label="`门店 ${id}`" :value="String(id)" />
            </el-select>
            <el-input v-model="lockForm.yearMonth" size="small" style="width: 110px" placeholder="YYYY-MM" />
            <el-button size="small" type="primary" @click="lockPeriod">锁定月份</el-button>
          </div>
        </div>
      </template>
      <el-table :data="locks" size="small" empty-text="暂无锁定记录">
        <el-table-column prop="storeId" label="门店" width="90" />
        <el-table-column prop="yearMonth" label="月份" width="100" />
        <el-table-column prop="lockStatus" label="状态" width="100" />
        <el-table-column prop="lockedBy" label="锁定人" width="100" />
        <el-table-column prop="lockedAt" label="锁定时间" min-width="160" />
        <el-table-column prop="unlockReason" label="解锁原因" min-width="160" />
        <el-table-column v-if="canUnlock" label="操作" width="90">
          <template #default="{ row }">
            <el-button v-if="row.lockStatus === 'LOCKED'" link type="warning" @click="unlockPeriod(row)">解锁</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="adjustDialog" title="考勤人工修正" width="520px">
      <el-form label-width="110px">
        <el-form-item label="考勤状态">
          <el-select v-model="adjustForm.attendanceStatus" style="width: 100%">
            <el-option v-for="(label, key) in statusLabels" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="迟到分钟">
          <el-input-number v-model="adjustForm.lateMinutes" :min="0" />
        </el-form-item>
        <el-form-item label="早退分钟">
          <el-input-number v-model="adjustForm.earlyLeaveMinutes" :min="0" />
        </el-form-item>
        <el-form-item label="请假小时">
          <el-input-number v-model="adjustForm.leaveHours" :min="0" :step="0.5" />
        </el-form-item>
        <el-form-item label="加班小时">
          <el-input-number v-model="adjustForm.overtimeHours" :min="0" :step="0.5" />
        </el-form-item>
        <el-form-item label="折算天数">
          <el-input-number v-model="adjustForm.workDayValue" :min="0" :max="1" :step="0.5" />
        </el-form-item>
        <el-form-item label="修正原因">
          <el-input v-model="adjustForm.reason" type="textarea" placeholder="必填，写入审计日志" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjustDialog = false">取消</el-button>
        <el-button type="primary" @click="saveAdjust">提交修正</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--space-3); margin-bottom: 18px; flex-wrap: wrap; }
.page-head h2 { margin: 0 0 4px; font-size: var(--font-size-xl); }
.page-head p { margin: 0; color: var(--color-text-secondary); font-size: var(--font-size-sm); }
.section { margin-bottom: var(--space-4); }
.config-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(340px, 1fr)); gap: 0 16px; }
.sync-bar { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.head-actions { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
.mt-12 { margin-top: 12px; }
</style>
