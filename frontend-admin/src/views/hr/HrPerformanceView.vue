<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { useSessionStore } from '../../stores/session'
import { createSummaryMethod } from '../../utils/tableSummary'

interface PlanItem {
  id?: string | number
  itemCode: string
  itemName: string
  sourceType: string
  scoringMode: string
  direction: string
  weight: number
  defaultTarget?: number | null
  capScore: number
  deductionRuleJson?: string | null
  sortOrder?: number
}

interface Plan {
  id: string | number
  storeId: string | number
  departmentId?: string | number
  jobTitle?: string
  planCode: string
  planName: string
  periodType: string
  enableSelfEval: boolean
  gradeRulesJson: string
  status: string
}

interface PlanView {
  plan: Plan
  items?: PlanItem[]
}

interface Review {
  id: string | number
  storeId: string | number
  departmentId: string | number
  planId: string | number
  periodType: string
  periodKey: string
  employeeId: string | number
  reviewNo: string
  status: string
  approvalInstanceId?: string | number
  selfEvalScore?: number
  selfEvalComment?: string
  systemTotalScore: number
  systemGrade?: string
  finalGrade?: string
  calibrationReason?: string
  snapshotFrozen: boolean
  confirmedAt?: string
}

interface ReviewItem {
  id: string | number
  itemCode: string
  itemName: string
  sourceType: string
  scoringMode: string
  direction: string
  weight: number
  targetValue?: number
  actualValue?: number
  score: number
  capScore: number
  weightedScore: number
  deductionScore: number
  manualComment?: string
  snapshotFlag: boolean
}

interface ReviewView {
  review: Review
  items: ReviewItem[]
  employee?: { id: string | number; employeeName: string; employeeNo: string; jobTitle?: string }
  plan?: Plan
}

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

const session = useSessionStore()
const roles = computed(() => new Set(session.user?.roles ?? []))
const canConfigPlan = computed(() => ['GROUP_ADMIN', 'HR_ADMIN'].some((role) => roles.value.has(role)))
const canGenerate = computed(() => ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR'].some((role) => roles.value.has(role)))
const canScore = computed(() =>
  ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR', 'STORE_GM', 'SALES_MANAGER', 'AFTERSALES_MANAGER'].some((role) =>
    roles.value.has(role),
  ),
)

const plans = ref<PlanView[]>([])
const reviews = ref<ReviewView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const selectedReview = ref<ReviewView | null>(null)
const loading = ref(false)
const exporting = ref(false)
const activeTab = ref('reviews')
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaults: { periodKey: '', employeeId: '' },
  defaultTimeField: 'createdAt',
})
const hasNext = computed(() => reviews.value.length >= query.size)
const summaryMethod = createSummaryMethod({})

const planDialog = ref(false)
const planForm = reactive({
  id: '',
  storeId: '1101',
  jobTitle: '',
  planCode: '',
  planName: '',
  periodType: 'MONTHLY',
  enableSelfEval: true,
  gradeRulesJson:
    '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
  status: 'ACTIVE',
  items: [] as PlanItem[],
})

const generateDialog = ref(false)
const generateForm = reactive({ planId: '', periodKey: '2026-12' })

const scoreDialog = ref(false)
const scoreForm = reactive({
  reviewId: '',
  scores: {} as Record<string, { score: number; comment: string }>,
})

const selfDialog = ref(false)
const selfForm = reactive({ reviewId: '', score: 90, comment: '' })
const calibrateDialog = ref(false)
const calibrateForm = reactive({ reviewId: '', finalGrade: 'A', reason: '' })

const statusLabels: Record<string, string> = {
  DRAFT: '草稿',
  SELF_EVAL: '待自评',
  MANAGER_EVAL: '主管评分',
  PENDING_APPROVAL: '待定档审批',
  CONFIRMED: '已定档',
}
const statusOptions = Object.entries(statusLabels).map(([value, label]) => ({ value, label }))
const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '定档确认时间', value: 'confirmedAt' },
]

async function load() {
  loading.value = true
  try {
    const params = buildQueryParams().toString()
    const [planList, reviewPage] = await Promise.all([
      api<PlanView[]>('/api/hr/performance/plans'),
      api<PageResult<ReviewView>>(`/api/hr/performance/reviews?${params}`),
    ])
    plans.value = planList
    reviews.value = reviewPage.items
    if (selectedReview.value) {
      const refreshed = reviews.value.find((item) => String(item.review.id) === String(selectedReview.value?.review.id))
      selectedReview.value = refreshed ?? null
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载绩效数据失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const params = buildCountParams().toString()
    const result = await api<PageResult<ReviewView>>(`/api/hr/performance/reviews?${params}`)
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
    const params = buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/hr/performance/reviews/export${params ? `?${params}` : ''}`,
      'hr_performance_reviews.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

function newPlanItem(): PlanItem {
  return {
    itemCode: '',
    itemName: '',
    sourceType: 'MANUAL',
    scoringMode: 'WEIGHTED',
    direction: 'POSITIVE',
    weight: 0,
    defaultTarget: 100,
    capScore: 100,
    deductionRuleJson: '',
    sortOrder: planForm.items.length + 1,
  }
}

function openPlanDialog(view?: PlanView) {
  const plan = view?.plan
  planForm.id = plan ? String(plan.id) : ''
  planForm.storeId = String(plan?.storeId ?? '1101')
  planForm.jobTitle = plan?.jobTitle ?? ''
  planForm.planCode = plan?.planCode ?? ''
  planForm.planName = plan?.planName ?? ''
  planForm.periodType = plan?.periodType ?? 'MONTHLY'
  planForm.enableSelfEval = plan?.enableSelfEval ?? true
  planForm.gradeRulesJson =
    plan?.gradeRulesJson ||
    '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]'
  planForm.status = plan?.status ?? 'ACTIVE'
  planForm.items = view?.items?.length
    ? view.items.map((item) => ({ ...item }))
    : [newPlanItem()]
  planDialog.value = true
}

async function savePlan() {
  try {
    const payload = {
      storeId: Number(planForm.storeId),
      departmentId: null,
      jobTitle: planForm.jobTitle || null,
      planCode: planForm.planCode,
      planName: planForm.planName,
      periodType: planForm.periodType,
      enableSelfEval: planForm.enableSelfEval,
      gradeRulesJson: planForm.gradeRulesJson,
      status: planForm.status,
      items: planForm.items.map((item, index) => ({
        ...item,
        weight: Number(item.weight),
        defaultTarget: item.defaultTarget === null || item.defaultTarget === undefined ? null : Number(item.defaultTarget),
        capScore: Number(item.capScore),
        sortOrder: index + 1,
      })),
    }
    await api(planForm.id ? `/api/hr/performance/plans/${planForm.id}` : '/api/hr/performance/plans', {
      method: planForm.id ? 'PUT' : 'POST',
      body: JSON.stringify(payload),
    })
    ElMessage.success('考核方案已保存')
    planDialog.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存考核方案失败')
  }
}

function openGenerate(view?: PlanView) {
  generateForm.planId = String(view?.plan.id ?? plans.value[0]?.plan.id ?? '')
  generateForm.periodKey = '2026-12'
  generateDialog.value = true
}

async function generateReviews() {
  try {
    const results = await api<ReviewView[]>('/api/hr/performance/reviews/generate', {
      method: 'POST',
      body: JSON.stringify({
        planId: Number(generateForm.planId),
        periodKey: generateForm.periodKey,
      }),
    })
    ElMessage.success(`已生成/返回 ${results.length} 张考核单`)
    generateDialog.value = false
    activeTab.value = 'reviews'
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '生成考核单失败')
  }
}

async function selectReview(view: ReviewView) {
  try {
    selectedReview.value = await api<ReviewView>(`/api/hr/performance/reviews/${view.review.id}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载考核单详情失败')
  }
}

async function refreshMetrics(review: Review) {
  try {
    selectedReview.value = await api<ReviewView>(`/api/hr/performance/reviews/${review.id}/refresh`, {
      method: 'POST',
    })
    ElMessage.success('已重新拉取业务与考勤指标')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '刷新指标失败')
  }
}

function openSelfEval(view: ReviewView) {
  selfForm.reviewId = String(view.review.id)
  selfForm.score = Number(view.review.selfEvalScore ?? 90)
  selfForm.comment = view.review.selfEvalComment ?? ''
  selfDialog.value = true
}

async function submitSelfEval() {
  try {
    await api(`/api/hr/performance/reviews/${selfForm.reviewId}/self-eval`, {
      method: 'POST',
      body: JSON.stringify({ selfEvalScore: selfForm.score, selfEvalComment: selfForm.comment }),
    })
    ElMessage.success('自评已提交')
    selfDialog.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交自评失败')
  }
}

function openScore(view: ReviewView) {
  scoreForm.reviewId = String(view.review.id)
  const scores: Record<string, { score: number; comment: string }> = {}
  for (const item of view.items) {
    if (item.sourceType === 'MANUAL') {
      scores[item.itemCode] = {
        score: Number(item.actualValue ?? 0),
        comment: item.manualComment ?? '',
      }
    }
  }
  scoreForm.scores = scores
  scoreDialog.value = true
}

async function submitScore() {
  try {
    const manualScores = Object.entries(scoreForm.scores).map(([itemCode, value]) => ({
      itemCode,
      score: Number(value.score),
      comment: value.comment,
    }))
    selectedReview.value = await api<ReviewView>(
      `/api/hr/performance/reviews/${scoreForm.reviewId}/manager-eval`,
      { method: 'POST', body: JSON.stringify({ manualScores }) },
    )
    ElMessage.success('主管评分已保存并重新计算总分')
    scoreDialog.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交主管评分失败')
  }
}

async function submitApproval(review: Review) {
  try {
    selectedReview.value = await api<ReviewView>(`/api/hr/performance/reviews/${review.id}/submit`, {
      method: 'POST',
    })
    ElMessage.success('已提交定档审批，指标快照已固化')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交审批失败')
  }
}

function openCalibrate(review: Review) {
  calibrateForm.reviewId = String(review.id)
  calibrateForm.finalGrade = review.finalGrade || review.systemGrade || 'A'
  calibrateForm.reason = ''
  calibrateDialog.value = true
}

async function submitCalibrate() {
  try {
    selectedReview.value = await api<ReviewView>(
      `/api/hr/performance/reviews/${calibrateForm.reviewId}/calibrate`,
      { method: 'POST', body: JSON.stringify({ finalGrade: calibrateForm.finalGrade, reason: calibrateForm.reason }) },
    )
    ElMessage.success('定档等级已校准并写入审计')
    calibrateDialog.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '校准定档失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>绩效考核管理</h2>
        <p>配置月/季考核方案，自动汇总交车、售后、CRM 与考勤指标，支持自评、主管评分与定档审批。</p>
      </div>
      <div class="head-actions">
        <el-button v-if="canConfigPlan" type="primary" @click="openPlanDialog()">新建考核方案</el-button>
        <el-button v-if="canGenerate" @click="openGenerate()">生成考核单</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-tabs v-model="activeTab">
      <el-tab-pane label="考核单与定档" name="reviews">
        <el-card class="table-card">
          <template #header>
            <div class="card-head">
              <span>绩效考核单</span>
            </div>
          </template>
          <DocumentFilterBar
            v-model:keyword="query.keyword"
            v-model:status="query.status"
            v-model:time-field="query.timeField"
            v-model:date-range="query.dateRange"
            keyword-placeholder="员工姓名"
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
                <el-input v-model="query.periodKey" clearable placeholder="周期如 2026-12" style="width: 140px" />
              </el-form-item>
              <el-form-item>
                <el-input v-model="query.employeeId" clearable placeholder="员工 ID" style="width: 110px" />
              </el-form-item>
            </template>
          </DocumentFilterBar>
          <el-table
            ref="tableRef"
            v-loading="loading"
            :data="reviews"
            size="small"
            empty-text="暂无考核单"
            show-summary
            :summary-method="summaryMethod"
            :default-sort="sortDefault(query.sortField, query.sortOrder)"
            @row-click="selectReview"
            @sort-change="handleSortChange"
          >
            <el-table-column prop="review.reviewNo" label="考核单号" min-width="180" sortable="custom" />
            <el-table-column prop="review.employeeId" label="员工" width="120">
              <template #default="{ row }">{{ row.employee?.employeeName ?? row.review.employeeId }}</template>
            </el-table-column>
            <el-table-column prop="review.periodKey" label="周期" width="100" sortable="custom" />
            <el-table-column prop="review.storeId" label="门店" width="80" sortable="custom" />
            <el-table-column prop="review.systemTotalScore" label="总分" width="90" sortable="custom">
              <template #default="{ row }">{{ Number(row.review.systemTotalScore).toFixed(2) }}</template>
            </el-table-column>
            <el-table-column prop="review.systemGrade" label="系统定档 / 最终定档" width="160" sortable="custom">
              <template #default="{ row }">
                {{ row.review.systemGrade || '-' }} / {{ row.review.finalGrade || '-' }}
              </template>
            </el-table-column>
            <el-table-column prop="review.status" label="状态" width="120" sortable="custom">
              <template #default="{ row }">
                <el-tag :type="row.review.status === 'CONFIRMED' ? 'success' : row.review.status === 'PENDING_APPROVAL' ? 'warning' : 'info'">
                  {{ statusLabels[row.review.status] ?? row.review.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="review.snapshotFrozen" label="快照" width="80" sortable="custom">
              <template #default="{ row }">{{ row.review.snapshotFrozen ? '已固化' : '可刷新' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="280">
              <template #default="{ row }">
                <el-button
                  v-if="canGenerate && ['DRAFT', 'SELF_EVAL', 'MANAGER_EVAL'].includes(row.review.status)"
                  link
                  type="primary"
                  @click.stop="refreshMetrics(row.review)"
                >
                  刷新指标
                </el-button>
                <el-button
                  v-if="row.review.status === 'SELF_EVAL'"
                  link
                  type="primary"
                  @click.stop="openSelfEval(row)"
                >
                  员工自评
                </el-button>
                <el-button
                  v-if="canScore && ['DRAFT', 'MANAGER_EVAL'].includes(row.review.status)"
                  link
                  type="primary"
                  @click.stop="openScore(row)"
                >
                  主管评分
                </el-button>
                <el-button
                  v-if="canGenerate && row.review.status === 'MANAGER_EVAL'"
                  link
                  type="success"
                  @click.stop="submitApproval(row.review)"
                >
                  提交审批
                </el-button>
                <el-button
                  v-if="row.review.status === 'PENDING_APPROVAL'"
                  link
                  type="warning"
                  @click.stop="openCalibrate(row.review)"
                >
                  校准定档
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

        <el-card v-if="selectedReview" class="section">
          <template #header>
            <div class="card-head">
              <span>考核单详情：{{ selectedReview.review.reviewNo }}</span>
              <div class="head-actions">
                <el-tag type="info">周期 {{ selectedReview.review.periodKey }}</el-tag>
                <el-tag :type="selectedReview.review.status === 'CONFIRMED' ? 'success' : 'warning'">
                  {{ statusLabels[selectedReview.review.status] ?? selectedReview.review.status }}
                </el-tag>
                <el-tag v-if="selectedReview.review.approvalInstanceId" type="info">
                  审批实例 {{ selectedReview.review.approvalInstanceId }}
                </el-tag>
              </div>
            </div>
          </template>
          <el-descriptions :column="4" border size="small" class="mb-12">
            <el-descriptions-item label="员工">
              {{ selectedReview.employee?.employeeName }}（{{ selectedReview.employee?.employeeNo }}）
            </el-descriptions-item>
            <el-descriptions-item label="岗位">{{ selectedReview.employee?.jobTitle || '-' }}</el-descriptions-item>
            <el-descriptions-item label="系统总分">{{ Number(selectedReview.review.systemTotalScore).toFixed(2) }}</el-descriptions-item>
            <el-descriptions-item label="系统定档 / 最终定档">
              {{ selectedReview.review.systemGrade || '-' }} / {{ selectedReview.review.finalGrade || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="自评分数">{{ selectedReview.review.selfEvalScore ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="自评说明" :span="3">{{ selectedReview.review.selfEvalComment || '-' }}</el-descriptions-item>
            <el-descriptions-item v-if="selectedReview.review.calibrationReason" label="校准理由" :span="4">
              {{ selectedReview.review.calibrationReason }}
            </el-descriptions-item>
          </el-descriptions>
          <el-table :data="selectedReview.items" size="small">
            <el-table-column prop="itemName" label="指标" min-width="130" sortable />
            <el-table-column prop="sourceType" label="来源" width="130" sortable />
            <el-table-column prop="scoringMode" label="计分模式" width="110" sortable />
            <el-table-column prop="weight" label="权重%" width="80" sortable />
            <el-table-column prop="targetValue" label="目标值" width="90" sortable />
            <el-table-column prop="actualValue" label="实际值" width="90" sortable />
            <el-table-column prop="score" label="得分" width="80" sortable />
            <el-table-column prop="weightedScore" label="加权分" width="90" sortable />
            <el-table-column prop="deductionScore" label="扣分" width="80" sortable />
            <el-table-column prop="manualComment" label="说明" min-width="160" sortable show-overflow-tooltip />
            <el-table-column prop="snapshotFlag" label="快照" width="80" sortable>
              <template #default="{ row }">{{ row.snapshotFlag ? '已固化' : '未固化' }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="考核方案" name="plans">
        <el-card class="table-card">
          <el-table v-loading="loading" :data="plans" size="small" empty-text="暂无考核方案">
            <el-table-column prop="plan.planCode" label="方案编码" min-width="150" sortable />
            <el-table-column prop="plan.planName" label="方案名称" min-width="180" sortable />
            <el-table-column prop="plan.periodType" label="周期" width="100" sortable />
            <el-table-column prop="plan.storeId" label="适用门店" width="100" sortable />
            <el-table-column prop="plan.jobTitle" label="适用岗位" width="130" sortable />
            <el-table-column prop="plan.enableSelfEval" label="自评" width="80" sortable>
              <template #default="{ row }">{{ row.plan.enableSelfEval ? '开启' : '关闭' }}</template>
            </el-table-column>
            <el-table-column
              label="指标项"
              width="80"
              sortable
              :sort-method="(a: PlanView, b: PlanView) => (a.items?.length ?? 0) - (b.items?.length ?? 0)"
            >
              <template #default="{ row }">{{ row.items?.length ?? 0 }}</template>
            </el-table-column>
            <el-table-column prop="plan.status" label="状态" width="90" sortable />
            <el-table-column v-if="canConfigPlan" label="操作" width="210">
              <template #default="{ row }">
                <el-button link type="primary" @click="openPlanDialog(row)">编辑</el-button>
                <el-button v-if="canGenerate" link @click="openGenerate(row)">生成考核单</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="planDialog" :title="planForm.id ? '编辑考核方案' : '新建考核方案'" width="900px">
      <el-form label-width="100px">
        <div class="two-col">
          <el-form-item label="方案编码">
            <el-input v-model="planForm.planCode" :disabled="Boolean(planForm.id)" />
          </el-form-item>
          <el-form-item label="方案名称">
            <el-input v-model="planForm.planName" />
          </el-form-item>
          <el-form-item label="适用门店">
            <el-input v-model="planForm.storeId" placeholder="0 表示集团通用" />
          </el-form-item>
          <el-form-item label="适用岗位">
            <el-input v-model="planForm.jobTitle" placeholder="留空表示不限" />
          </el-form-item>
          <el-form-item label="周期类型">
            <el-select v-model="planForm.periodType" style="width: 100%">
              <el-option label="月度（MONTHLY）" value="MONTHLY" />
              <el-option label="季度（QUARTERLY）" value="QUARTERLY" />
            </el-select>
          </el-form-item>
          <el-form-item label="员工自评">
            <el-switch v-model="planForm.enableSelfEval" />
          </el-form-item>
        </div>
        <el-form-item label="定档区间 JSON">
          <el-input v-model="planForm.gradeRulesJson" type="textarea" :rows="2" />
        </el-form-item>
        <div class="card-head mb-8">
          <span>指标项（加权项权重合计必须为 100）</span>
          <el-button size="small" @click="planForm.items.push(newPlanItem())">新增指标</el-button>
        </div>
        <el-table :data="planForm.items" size="small">
          <el-table-column label="编码" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.itemCode" size="small" placeholder="如 SALES_DELIVERED_COUNT" />
            </template>
          </el-table-column>
          <el-table-column label="名称" min-width="120">
            <template #default="{ row }"><el-input v-model="row.itemName" size="small" /></template>
          </el-table-column>
          <el-table-column label="来源" width="140">
            <template #default="{ row }">
              <el-select v-model="row.sourceType" size="small">
                <el-option label="业务自动" value="BIZ_AUTO" />
                <el-option label="考勤自动" value="ATTENDANCE_AUTO" />
                <el-option label="人工打分" value="MANUAL" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="计分" width="120">
            <template #default="{ row }">
              <el-select v-model="row.scoringMode" size="small">
                <el-option label="加权得分" value="WEIGHTED" />
                <el-option label="扣分项" value="DEDUCTION" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="权重" width="90">
            <template #default="{ row }"><el-input-number v-model="row.weight" size="small" :min="0" :max="100" /></template>
          </el-table-column>
          <el-table-column label="目标值" width="100">
            <template #default="{ row }"><el-input-number v-model="row.defaultTarget" size="small" :min="0" /></template>
          </el-table-column>
          <el-table-column label="扣分规则" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.deductionRuleJson" size="small" placeholder='{"per_unit":2,"cap":20}' />
            </template>
          </el-table-column>
          <el-table-column label="" width="60">
            <template #default="{ $index }">
              <el-button link type="danger" size="small" @click="planForm.items.splice($index, 1)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-form>
      <template #footer>
        <el-button @click="planDialog = false">取消</el-button>
        <el-button type="primary" @click="savePlan">保存方案</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="generateDialog" title="生成绩效考核单" width="460px">
      <el-form label-width="100px">
        <el-form-item label="考核方案">
          <el-select v-model="generateForm.planId" style="width: 100%">
            <el-option
              v-for="plan in plans"
              :key="String(plan.plan.id)"
              :label="plan.plan.planName"
              :value="String(plan.plan.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="周期键">
          <el-input v-model="generateForm.periodKey" placeholder="YYYY-MM 或 YYYY-Qn" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="generateDialog = false">取消</el-button>
        <el-button type="primary" @click="generateReviews">生成考核单</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="selfDialog" title="员工自评" width="460px">
      <el-form label-width="100px">
        <el-form-item label="自评分">
          <el-input-number v-model="selfForm.score" :min="0" :max="100" />
        </el-form-item>
        <el-form-item label="自评说明">
          <el-input v-model="selfForm.comment" type="textarea" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="selfDialog = false">取消</el-button>
        <el-button type="primary" @click="submitSelfEval">提交自评</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="scoreDialog" title="主管评分" width="520px">
      <el-form v-for="(value, code) in scoreForm.scores" :key="code" label-width="140px">
        <el-form-item :label="String(code)">
          <el-input-number v-model="value.score" :min="0" :max="100" />
          <el-input v-model="value.comment" placeholder="评价" style="margin-left: 8px; width: 180px" />
        </el-form-item>
      </el-form>
      <el-empty v-if="Object.keys(scoreForm.scores).length === 0" description="本方案无人工打分项" :image-size="60" />
      <template #footer>
        <el-button @click="scoreDialog = false">取消</el-button>
        <el-button type="primary" @click="submitScore">保存评分</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="calibrateDialog" title="定档校准" width="460px">
      <el-form label-width="100px">
        <el-form-item label="最终等级">
          <el-select v-model="calibrateForm.finalGrade" style="width: 140px">
            <el-option v-for="grade in ['S', 'A', 'B', 'C', 'D']" :key="grade" :label="grade" :value="grade" />
          </el-select>
        </el-form-item>
        <el-form-item label="校准理由">
          <el-input v-model="calibrateForm.reason" type="textarea" placeholder="必填，写入审计日志" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="calibrateDialog = false">取消</el-button>
        <el-button type="primary" @click="submitCalibrate">确认校准</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--space-3); margin-bottom: 18px; flex-wrap: wrap; }
.page-head h2 { margin: 0 0 4px; font-size: var(--font-size-xl); }
.page-head p { margin: 0; color: var(--color-text-secondary); font-size: var(--font-size-sm); }
.head-actions { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
.section { margin-top: var(--space-4); }
.two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 0 16px; }
.mb-8 { margin-bottom: 8px; }
.mb-12 { margin-bottom: 12px; }
</style>
