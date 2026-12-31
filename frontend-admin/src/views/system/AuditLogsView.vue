<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { AuditLogPage, AuditLogView } from '../../api/types'

const activeTab = ref<'list' | 'vin'>('list')
const loading = ref(false)
const records = ref<AuditLogView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const presets = [
  { key: 'ALL', label: '全部' },
  { key: 'FAIL', label: '失败异常' },
  { key: 'HIGH', label: '高危操作' },
  { key: 'SENSITIVE_READ', label: '敏感读' },
  { key: 'IMPERSONATED', label: '平台代登' },
]
const activePreset = ref('ALL')
const drawerVisible = ref(false)
const selected = ref<AuditLogView | null>(null)
const vin = ref('')
const vinRecords = ref<AuditLogView[]>([])
const vinLoading = ref(false)
const filter = reactive({
  startTime: '',
  endTime: '',
  storeId: '',
  operatorName: '',
  category: '',
  riskLevel: '',
  result: '',
  action: '',
  bizNo: '',
  vin: '',
  actorType: '',
  keyword: '',
})

const categoryLabels: Record<string, string> = {
  WRITE: '写操作',
  AUTH: '认证',
  APPROVAL: '审批',
  SENSITIVE_READ: '敏感读',
}
const riskLabels: Record<string, string> = {
  HIGH: '高危',
  NORMAL: '普通',
  SENSITIVE_READ: '敏感读',
}
const resultLabels: Record<string, string> = { SUCCESS: '成功', FAIL: '失败' }
const actorLabels: Record<string, string> = { HUMAN: '人工', AGENT: '代理', IMPERSONATED: '平台代登', SYSTEM: '系统' }
const presetActive = computed(() => (item: string) => activePreset.value === item)

async function load() {
  loading.value = true
  try {
    const params = new URLSearchParams()
    params.set('page', String(page.value))
    params.set('size', String(size.value))
    Object.entries(filter).forEach(([key, value]) => {
      if (value) params.set(key, value)
    })
    const data = await api<AuditLogPage>(`/api/audit-logs?${params.toString()}`)
    records.value = data.items
    total.value = data.total
  } catch (error) {
    records.value = []
    total.value = 0
    ElMessage.error(error instanceof Error ? error.message : '加载审计日志失败')
  } finally {
    loading.value = false
  }
}

async function applyPreset(preset: string) {
  activePreset.value = preset
  filter.riskLevel = ''
  filter.result = ''
  filter.category = ''
  filter.actorType = ''
  if (preset === 'FAIL') filter.result = 'FAIL'
  if (preset === 'HIGH') filter.riskLevel = 'HIGH'
  if (preset === 'SENSITIVE_READ') filter.riskLevel = 'SENSITIVE_READ'
  if (preset === 'IMPERSONATED') filter.actorType = 'IMPERSONATED'
  page.value = 1
  await load()
}

function search() {
  activePreset.value = 'ALL'
  page.value = 1
  load()
}

function resetFilter() {
  Object.keys(filter).forEach((key) => {
    ;(filter as Record<string, string>)[key] = ''
  })
  activePreset.value = 'ALL'
  page.value = 1
  load()
}

async function queryVin() {
  if (!vin.value.trim()) {
    ElMessage.warning('请输入 VIN')
    return
  }
  vinLoading.value = true
  try {
    vinRecords.value = await api<AuditLogView[]>(`/api/audit-logs/vin/${encodeURIComponent(vin.value.trim())}`)
  } catch (error) {
    vinRecords.value = []
    ElMessage.error(error instanceof Error ? error.message : '查询 VIN 时间轴失败')
  } finally {
    vinLoading.value = false
  }
}

function openDetail(row: AuditLogView) {
  selected.value = row
  drawerVisible.value = true
}

function tagType(value: string) {
  if (value === 'HIGH' || value === 'FAIL') return 'danger'
  if (value === 'SENSITIVE_READ') return 'warning'
  if (value === 'SUCCESS') return 'success'
  return 'info'
}

function timelineType(row: AuditLogView) {
  if (row.riskLevel === 'HIGH' || row.result === 'FAIL') return 'danger'
  if (row.riskLevel === 'SENSITIVE_READ') return 'warning'
  if (row.result === 'SUCCESS') return 'success'
  return 'primary'
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>操作审计日志</h2>
        <p>全链路记录写操作、认证、敏感读与安全拦截事件，支持 VIN 追溯与字段级对比。</p>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-tabs v-model="activeTab">
      <el-tab-pane label="操作审计列表" name="list">
        <el-card>
          <div class="preset-bar">
            <el-button
              v-for="item in presets"
              :key="item.key"
              size="small"
              :type="presetActive(item.key) ? 'primary' : 'default'"
              @click="applyPreset(item.key)"
            >
              {{ item.label }}
            </el-button>
          </div>
          <el-form class="filters" label-position="top" size="small">
            <el-form-item label="开始时间">
              <el-input v-model="filter.startTime" placeholder="YYYY-MM-DD HH:mm:ss" clearable />
            </el-form-item>
            <el-form-item label="结束时间">
              <el-input v-model="filter.endTime" placeholder="YYYY-MM-DD HH:mm:ss" clearable />
            </el-form-item>
            <el-form-item label="门店 ID">
              <el-input v-model="filter.storeId" placeholder="如 1101" clearable />
            </el-form-item>
            <el-form-item label="操作人">
              <el-input v-model="filter.operatorName" placeholder="姓名" clearable />
            </el-form-item>
            <el-form-item label="分类">
              <el-select v-model="filter.category" clearable placeholder="全部">
                <el-option label="写操作" value="WRITE" />
                <el-option label="认证" value="AUTH" />
                <el-option label="审批" value="APPROVAL" />
                <el-option label="敏感读" value="SENSITIVE_READ" />
              </el-select>
            </el-form-item>
            <el-form-item label="风险等级">
              <el-select v-model="filter.riskLevel" clearable placeholder="全部">
                <el-option label="高危" value="HIGH" />
                <el-option label="普通" value="NORMAL" />
                <el-option label="敏感读" value="SENSITIVE_READ" />
              </el-select>
            </el-form-item>
            <el-form-item label="结果">
              <el-select v-model="filter.result" clearable placeholder="全部">
                <el-option label="成功" value="SUCCESS" />
                <el-option label="失败" value="FAIL" />
              </el-select>
            </el-form-item>
            <el-form-item label="动作">
              <el-input v-model="filter.action" placeholder="动作编码" clearable />
            </el-form-item>
            <el-form-item label="单据号">
              <el-input v-model="filter.bizNo" placeholder="业务单号" clearable />
            </el-form-item>
            <el-form-item label="VIN">
              <el-input v-model="filter.vin" placeholder="车架号" clearable />
            </el-form-item>
            <el-form-item label="主体类型">
              <el-select v-model="filter.actorType" clearable placeholder="全部">
                <el-option label="人工" value="HUMAN" />
                <el-option label="代理" value="AGENT" />
                <el-option label="平台代登" value="IMPERSONATED" />
                <el-option label="系统" value="SYSTEM" />
              </el-select>
            </el-form-item>
            <el-form-item label="关键词">
              <el-input v-model="filter.keyword" placeholder="摘要/链路/单号" clearable @keyup.enter="search" />
            </el-form-item>
          </el-form>
          <div class="filter-actions">
            <el-button type="primary" @click="search">查询</el-button>
            <el-button @click="resetFilter">重置</el-button>
          </div>

          <el-table v-loading="loading" :data="records" size="small" empty-text="暂无审计记录">
            <el-table-column prop="createdAt" label="时间" min-width="160" />
            <el-table-column prop="operatorName" label="操作人" width="100" />
            <el-table-column prop="clientIp" label="IP" width="130" />
            <el-table-column prop="storeId" label="门店" width="90" />
            <el-table-column label="分类/风险" width="130">
              <template #default="{ row }">
                <el-tag size="small" type="info">{{ categoryLabels[row.category] ?? row.category }}</el-tag>
                <el-tag size="small" :type="tagType(row.riskLevel)">{{ riskLabels[row.riskLevel] ?? row.riskLevel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="action" label="动作" min-width="170" />
            <el-table-column label="单据号/VIN" min-width="170">
              <template #default="{ row }">
                <div>{{ row.bizNo || '-' }}</div>
                <div v-if="row.vin" class="muted">{{ row.vin }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="summary" label="摘要" min-width="220" show-overflow-tooltip />
            <el-table-column label="结果" width="80">
              <template #default="{ row }">
                <el-tag size="small" :type="tagType(row.result)">{{ resultLabels[row.result] ?? row.result }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openDetail(row)">详情 / Diff</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="pager">
            <span>共 {{ total }} 条</span>
            <el-button size="small" :disabled="page <= 1" @click="page -= 1; load()">上一页</el-button>
            <span>第 {{ page }} 页</span>
            <el-button size="small" :disabled="page * size >= total" @click="page += 1; load()">下一页</el-button>
          </div>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="VIN 整车追溯" name="vin">
        <el-card>
          <div class="vin-search">
            <el-input v-model="vin" placeholder="输入完整 VIN，例如 VIN-GEELY-XY-001" clearable @keyup.enter="queryVin" />
            <el-button type="primary" :loading="vinLoading" @click="queryVin">查询全生命周期</el-button>
          </div>
          <el-timeline v-if="vinRecords.length" class="vin-timeline">
            <el-timeline-item
              v-for="row in vinRecords"
              :key="row.id"
              :timestamp="row.createdAt"
              :type="timelineType(row)"
              placement="top"
            >
              <el-card shadow="never">
                <div class="timeline-head">
                  <strong>{{ row.action }}</strong>
                  <span>{{ row.operatorName }} · 门店 {{ row.storeId }}</span>
                </div>
                <p>{{ row.summary || '-' }}</p>
                <div class="timeline-tags">
                  <el-tag size="small" :type="tagType(row.category)">{{ categoryLabels[row.category] ?? row.category }}</el-tag>
                  <el-tag size="small" :type="tagType(row.riskLevel)">{{ riskLabels[row.riskLevel] ?? row.riskLevel }}</el-tag>
                  <el-tag size="small" :type="tagType(row.result)">{{ resultLabels[row.result] ?? row.result }}</el-tag>
                  <el-button link type="primary" size="small" @click="openDetail(row)">详情 / Diff</el-button>
                </div>
              </el-card>
            </el-timeline-item>
          </el-timeline>
          <el-empty v-else-if="!vinLoading" description="输入 VIN 查询整车全生命周期审计时间轴" />
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-drawer v-model="drawerVisible" title="审计详情 / 字段对比" direction="rtl" size="33%" class="detail-drawer">
      <template v-if="selected">
        <el-descriptions :column="2" border class="detail-descriptions">
          <el-descriptions-item label="时间">{{ selected.createdAt }}</el-descriptions-item>
          <el-descriptions-item label="操作人">{{ selected.operatorName }}（{{ selected.operatorId }}）</el-descriptions-item>
          <el-descriptions-item label="分类">{{ categoryLabels[selected.category] ?? selected.category }}</el-descriptions-item>
          <el-descriptions-item label="风险等级">{{ riskLabels[selected.riskLevel] ?? selected.riskLevel }}</el-descriptions-item>
          <el-descriptions-item label="结果">{{ resultLabels[selected.result] ?? selected.result }}</el-descriptions-item>
          <el-descriptions-item label="动作">{{ selected.action }}</el-descriptions-item>
          <el-descriptions-item label="门店 ID">{{ selected.storeId }}</el-descriptions-item>
          <el-descriptions-item label="来源 IP">{{ selected.clientIp || '-' }}</el-descriptions-item>
          <el-descriptions-item label="主体类型">{{ actorLabels[selected.actorType || ''] ?? selected.actorType ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="委托人工号">{{ selected.delegatedByUserId || '-' }}</el-descriptions-item>
          <el-descriptions-item label="链路追踪 ID" :span="2">{{ selected.traceId || '-' }}</el-descriptions-item>
          <el-descriptions-item label="单据号 / VIN" :span="2">{{ selected.bizNo || '-' }} / {{ selected.vin || '-' }}</el-descriptions-item>
          <el-descriptions-item label="摘要" :span="2">{{ selected.summary || '-' }}</el-descriptions-item>
        </el-descriptions>
        <h4 class="diff-title">高危变更字段前后对比</h4>
        <el-table v-if="selected.changedFields?.length" :data="selected.changedFields" size="small" border>
          <el-table-column prop="field" label="字段" min-width="130" />
          <el-table-column prop="label" label="中文标签" min-width="120" />
          <el-table-column prop="before" label="变更前" min-width="140" />
          <el-table-column prop="after" label="变更后" min-width="140" />
        </el-table>
        <el-empty v-else description="该操作无字段级变更对比" :image-size="60" />
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.page-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; margin-bottom: 18px; }
.page-head h2 { margin: 0 0 4px; font-size: var(--font-size-xl); }
.page-head p { margin: 0; color: var(--color-text-secondary); font-size: var(--font-size-sm); }
.preset-bar { display: flex; gap: 8px; margin-bottom: 12px; flex-wrap: wrap; }
.filters { display: grid; grid-template-columns: repeat(auto-fill, minmax(170px, 1fr)); gap: 10px; }
.filters :deep(.el-form-item) { margin-bottom: 0; }
.filter-actions { display: flex; gap: 8px; margin: 12px 0; }
.muted { color: var(--color-text-tertiary); font-size: var(--font-size-xs); }
.pager { display: flex; align-items: center; justify-content: flex-end; gap: 10px; margin-top: 12px; font-size: var(--font-size-sm); }
.vin-search { display: flex; gap: 10px; max-width: 620px; margin-bottom: 18px; }
.vin-timeline { padding-left: 6px; }
.timeline-head { display: flex; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.timeline-head span { color: var(--color-text-secondary); font-size: var(--font-size-xs); }
.timeline-tags { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.diff-title { margin: 18px 0 8px; font-size: var(--font-size-sm); }
</style>
