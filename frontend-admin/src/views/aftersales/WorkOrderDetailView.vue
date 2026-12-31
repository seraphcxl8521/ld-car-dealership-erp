<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type {
  AftLaborCatalogItem,
  AftWorkOrderDetail,
  AuditLogView,
  PaymentOrder,
} from '../../api/types'
import { useSessionStore } from '../../stores/session'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const { id, embedded = false } = defineProps<{ id?: string; embedded?: boolean }>()
const detail = ref<AftWorkOrderDetail | null>(null)
const laborCatalog = ref<AftLaborCatalogItem[]>([])
const timeline = ref<AuditLogView[]>([])
const busy = ref(false)
const woId = id ?? (route.params.id as string)
const addendum = reactive({
  laborCode: 'BRAKE_REPLACE',
  laborName: '更换刹车片工时',
  stdHours: 1.5,
  hourPriceCents: 20000,
  partSkuId: '4302',
  partQty: 1,
})
const discount = reactive({ discountCents: 3000, reason: '演示折让' })
const claimFileId = ref('99001')
const reversal = reactive({ newDiscountCents: 5000, reason: '计费修正' })
const reversals = computed(() => detail.value?.reversals ?? [])

const roles = computed(() => session.user?.roles ?? [])
const can = (role: string) => roles.value.includes(role) || roles.value.includes('GROUP_ADMIN')
const wo = computed(() => detail.value?.workOrder)
const signedMain = computed(() =>
  detail.value?.contracts.some((c) => c.contractType === 'MAIN' && c.signStatus === 'SIGNED') ?? false,
)
const signedSupplement = computed(() =>
  detail.value?.contracts.some((c) => c.contractType === 'SUPPLEMENT' && c.signStatus === 'SIGNED') ?? false,
)
const pendingAddendum = computed(() =>
  (detail.value?.labors.some((l) => l.isAddendum && !l.addendumConfirmed) ?? false) ||
  (detail.value?.parts.some((p) => p.isAddendum && !p.addendumConfirmed) ?? false),
)
const customerReceivable = computed(() =>
  detail.value?.receivables.find((r) => r.arNo.includes('-CUSTOMER-')),
)
const pendingCashier = ref<PaymentOrder | null>(null)

async function load() {
  detail.value = await api<AftWorkOrderDetail>(`/api/aftersales/work-orders/${woId}`)
  pendingCashier.value = null
  try {
    timeline.value = await api<AuditLogView[]>(
      `/api/audit-logs/target?targetType=WORK_ORDER&targetId=${woId}`,
    )
  } catch {
    timeline.value = []
  }
}

async function run(action: () => Promise<unknown>, success: string) {
  busy.value = true
  try {
    await action()
    ElMessage.success(success)
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  } finally {
    busy.value = false
  }
}

const post = (path: string, body?: unknown) =>
  api(path, {
    method: 'POST',
    body: body === undefined ? undefined : JSON.stringify(body),
  })

function quote() {
  return run(() => post(`/api/aftersales/work-orders/${woId}/quote`), '报价已提交')
}
function createContract(type: 'MAIN' | 'SUPPLEMENT') {
  return run(
    () => post(`/api/aftersales/work-orders/${woId}/contracts?contractType=${type}`),
    '委托书已发起（演示电子签章）',
  )
}
function signContract(type: 'MAIN' | 'SUPPLEMENT') {
  return run(
    () => post(`/api/aftersales/work-orders/${woId}/contracts/sign?contractType=${type}`),
    '委托书已模拟签署',
  )
}
function dispatch() {
  return run(
    () => post(`/api/aftersales/work-orders/${woId}/dispatch`, { technicianId: 3012 }),
    '已派工',
  )
}
function start() {
  return run(() => post(`/api/aftersales/work-orders/${woId}/start`), '技师已开工')
}
function issue(partLineId: string, qty: number) {
  return run(
    () =>
      post(`/api/aftersales/work-orders/${woId}/issue`, [{ partLineId, qty }]),
    `已按 FIFO 发料 ${qty}`,
  )
}
function returnPart(partLineId: string, qty: number) {
  return run(
    () => post(`/api/aftersales/work-orders/${woId}/return`, [{ partLineId, qty }]),
    `已退料 ${qty} 并回冲原批次`,
  )
}
function addAddendum() {
  return run(
    () =>
      post(`/api/aftersales/work-orders/${woId}/addenda`, {
        labors: [
          {
            laborCode: addendum.laborCode,
            laborName: addendum.laborName,
            stdHours: addendum.stdHours,
            hourPriceCents: addendum.hourPriceCents,
            payerType: 'CUSTOMER',
          },
        ],
        parts: [{ partSkuId: Number(addendum.partSkuId), qty: addendum.partQty, payerType: 'CUSTOMER' }],
      }),
    '增项已提交，等待客户确认',
  )
}
function confirmAddendum() {
  return run(
    () => post(`/api/aftersales/work-orders/${woId}/addenda/confirm`),
    '客户已确认增项',
  )
}
function completeLabor(laborId: string) {
  return run(
    () => post(`/api/aftersales/work-orders/${woId}/labor/${laborId}/complete`),
    '工时已完工',
  )
}
function requestDiscount() {
  return run(
    () =>
      post(`/api/aftersales/work-orders/${woId}/discount`, {
        discountCents: discount.discountCents,
        reason: discount.reason,
      }),
    '折让审批已提交，等待售后经理审批',
  )
}
function approveDiscount() {
  const instanceId = wo.value?.discountApprovalId
  if (!instanceId) return
  return run(
    () => post(`/api/aftersales/approvals/${instanceId}/approve`, { comment: '售后经理同意' }),
    '折让审批已通过',
  )
}
function requestReversal() {
  return run(
    () =>
      post(`/api/aftersales/work-orders/${woId}/reversal`, {
        newDiscountCents: reversal.newDiscountCents,
        reason: reversal.reason,
      }),
    '反结算申请已提交，等待售后经理与财务审批',
  )
}
function qc() {
  return run(() => post(`/api/aftersales/work-orders/${woId}/qc`), '质检通过')
}
function settle() {
  return run(() => post(`/api/aftersales/work-orders/${woId}/settle`), '已拆单结算')
}
function attachClaimDoc() {
  return run(
    () => post(`/api/aftersales/work-orders/${woId}/claim-doc`, { fileId: Number(claimFileId.value) }),
    '定损单已上传（演示）',
  )
}
function close() {
  return run(() => post(`/api/aftersales/work-orders/${woId}/close`), '工单已放行离厂')
}
async function submitCustomerTransfer() {
  const ar = customerReceivable.value
  if (!ar) return
  busy.value = true
  try {
    const outstanding = Number(ar.receivableCents) - Number(ar.receivedCents)
    pendingCashier.value = await api<PaymentOrder>('/api/finance/transfers', {
      method: 'POST',
      body: JSON.stringify({
        arId: ar.id,
        amountCents: outstanding,
        voucherNote: '售后客户自费转账（演示）',
      }),
    })
    ElMessage.success(`收款单 ${pendingCashier.value.payOrderNo} 已提交，请出纳复核`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交收款失败')
  } finally {
    busy.value = false
  }
}

onMounted(async () => {
  await load()
  try {
    laborCatalog.value = await api<AftLaborCatalogItem[]>('/api/aftersales/labor-catalog')
  } catch {
    laborCatalog.value = []
  }
})
</script>

<template>
  <div v-if="detail && wo">
    <div class="page-head">
      <div>
        <h2>售后工单详情</h2>
        <p>{{ wo.woNo }} · {{ wo.vin }} · {{ wo.plateNo ?? '-' }}</p>
      </div>
      <el-button v-if="!embedded" @click="router.push('/aftersales/work-orders')">返回列表</el-button>
    </div>

    <el-row :gutter="16" :class="{ 'is-embedded': embedded }">
      <el-col :xs="24" :md="15">
        <el-card>
          <template #header>工单信息</template>
          <el-descriptions v-focusable-scroll :column="2" border>
            <el-descriptions-item label="状态">
              <StatusTag :status="wo.status" />
            </el-descriptions-item>
            <el-descriptions-item label="维修类型">{{ wo.repairType }}</el-descriptions-item>
            <el-descriptions-item label="客户 ID">{{ wo.customerId }}</el-descriptions-item>
            <el-descriptions-item label="接车里程">{{ detail.reception?.mileageKm ?? '-' }} km</el-descriptions-item>
            <el-descriptions-item label="主诉">{{ detail.reception?.customerComplaint ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="待确认增项">
              {{ wo.hasPendingAddendum ? '是' : '否' }}
            </el-descriptions-item>
            <el-descriptions-item label="工时合计">
              <MoneyText :cents="wo.laborTotalCents" />
            </el-descriptions-item>
            <el-descriptions-item label="配件合计">
              <MoneyText :cents="wo.partTotalCents" />
            </el-descriptions-item>
            <el-descriptions-item label="折让">
              <MoneyText :cents="wo.discountCents" />
            </el-descriptions-item>
            <el-descriptions-item label="应收总额">
              <MoneyText :cents="wo.receivableTotalCents" />
            </el-descriptions-item>
            <el-descriptions-item label="已收">
              <MoneyText :cents="wo.paidTotalCents" />
            </el-descriptions-item>
            <el-descriptions-item label="定损/索赔文件">
              {{ wo.claimDocFileId ?? '-' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.origWorkOrder" label="返修原工单">
              {{ detail.origWorkOrder.woNo }}（{{ detail.origWorkOrder.status }}）
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.reworkOrders?.length" label="关联返修单">
              {{ detail.reworkOrders.map((item) => item.woNo).join(' / ') }}
            </el-descriptions-item>
          </el-descriptions>
        </el-card>

        <el-card class="section">
          <template #header>电子签章（维保委托书）</template>
          <div v-if="wo.repairType === 'PDI_INSTALL'" class="note">
            PDI_INSTALL 为店内整备工单，无需车主签署委托书。
          </div>
          <template v-else>
            <div class="contract-row">
              <el-tag :type="signedMain ? 'success' : 'warning'">
                主委托书：{{ signedMain ? '已签署' : '未签署' }}
              </el-tag>
              <el-tag v-if="signedSupplement" type="success">补充委托书：已签署</el-tag>
              <span class="note">未签署前禁止派工与领料。</span>
            </div>
            <div class="actions">
              <el-button
                v-if="wo.status === 'ESTIMATED'"
                :loading="busy"
                @click="createContract('MAIN')"
              >
                发起主委托书
              </el-button>
              <el-button
                v-if="detail.contracts.some((c) => c.contractType === 'MAIN' && c.signStatus !== 'SIGNED')"
                type="primary"
                :loading="busy"
                @click="signContract('MAIN')"
              >
                模拟签署主委托书
              </el-button>
              <el-button v-if="pendingAddendum && !signedSupplement" :loading="busy" @click="createContract('SUPPLEMENT')">
                发起补充委托书
              </el-button>
              <el-button
                v-if="pendingAddendum && !signedSupplement"
                type="primary"
                :loading="busy"
                @click="signContract('SUPPLEMENT')"
              >
                模拟签署补充委托书
              </el-button>
            </div>
            <el-table v-if="detail.contracts.length" :data="detail.contracts" size="small" class="sub-table">
              <el-table-column prop="contractNo" label="合同号" min-width="200" />
              <el-table-column prop="contractType" label="类型" width="110" />
              <el-table-column prop="signStatus" label="状态" width="100" />
            </el-table>
          </template>
        </el-card>

        <el-card class="section">
          <template #header>工时明细</template>
          <el-table :data="detail.labors" size="small">
            <el-table-column prop="laborName" label="项目" min-width="140" />
            <el-table-column prop="stdHours" label="工时" width="70" />
            <el-table-column label="单价" width="110">
              <template #default="{ row }"><MoneyText :cents="row.hourPriceCents" /></template>
            </el-table-column>
            <el-table-column label="金额" width="110">
              <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
            </el-table-column>
            <el-table-column prop="payerType" label="付费方" width="120" />
            <el-table-column label="增项" width="100">
              <template #default="{ row }">
                {{ row.isAddendum ? (row.addendumConfirmed ? '已确认' : '待确认') : '-' }}
              </template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="110" />
            <el-table-column label="操作" width="110">
              <template #default="{ row }">
                <el-button
                  v-if="wo.status === 'IN_REPAIR' && row.status !== 'COMPLETED'"
                  link
                  type="primary"
                  :disabled="row.isAddendum && !row.addendumConfirmed"
                  @click="completeLabor(row.id)"
                >
                  完工
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>

        <el-card class="section">
          <template #header>配件明细（FIFO 成本）</template>
          <el-table :data="detail.parts" size="small">
            <el-table-column prop="partName" label="配件" min-width="140" />
            <el-table-column prop="reqQty" label="申请" width="60" />
            <el-table-column prop="issuedQty" label="已领" width="60" />
            <el-table-column prop="returnedQty" label="已退" width="60" />
            <el-table-column v-if="detail.parts.some((part) => part.fifoCostTotalCents !== null && part.fifoCostTotalCents !== undefined)" label="FIFO 成本" width="110">
              <template #default="{ row }"><MoneyText :cents="row.fifoCostTotalCents ?? '0'" /></template>
            </el-table-column>
            <el-table-column label="金额" width="110">
              <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
            </el-table-column>
            <el-table-column prop="payerType" label="付费方" width="120" />
            <el-table-column label="增项" width="100">
              <template #default="{ row }">
                {{ row.isAddendum ? (row.addendumConfirmed ? '已确认' : '待确认') : '-' }}
              </template>
            </el-table-column>
            <el-table-column label="操作" width="150">
              <template #default="{ row }">
                <el-button
                  v-if="['DISPATCHED', 'IN_REPAIR'].includes(wo.status) && row.issuedQty < row.reqQty"
                  link
                  type="primary"
                  :disabled="row.isAddendum && !row.addendumConfirmed"
                  @click="issue(row.id, row.reqQty - row.issuedQty)"
                >
                  发料
                </el-button>
                <el-button
                  v-if="row.issuedQty > row.returnedQty"
                  link
                  type="warning"
                  @click="returnPart(row.id, row.issuedQty - row.returnedQty)"
                >
                  退料
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>

        <el-card class="section">
          <template #header>库存流水（不可变）</template>
          <el-table :data="detail.stockTxns" size="small" empty-text="暂无流水">
            <el-table-column prop="txn_type" label="类型" width="120" />
            <el-table-column prop="qty" label="数量" width="70" />
            <el-table-column v-if="detail.stockTxns.some((txn) => txn.unit_cost_cents !== null && txn.unit_cost_cents !== undefined)" label="单位成本" width="110">
              <template #default="{ row }"><MoneyText :cents="row.unit_cost_cents ?? '0'" /></template>
            </el-table-column>
            <el-table-column v-if="detail.stockTxns.some((txn) => txn.total_cost_cents !== null && txn.total_cost_cents !== undefined)" label="总成本" width="120">
              <template #default="{ row }"><MoneyText :cents="row.total_cost_cents ?? '0'" /></template>
            </el-table-column>
            <el-table-column prop="balance_after_qty" label="批次余额" width="90" />
            <el-table-column prop="batch_id" label="批次 ID" min-width="170" />
            <el-table-column prop="created_at" label="时间" min-width="170" />
          </el-table>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="9">
        <el-card>
          <template #header>流程动作</template>
          <div class="actions vertical">
            <el-button
              v-if="wo.status === 'RECEPTION' && can('SERVICE_ADVISOR')"
              type="primary"
              :loading="busy"
              @click="quote"
            >
              提交报价
            </el-button>
            <el-button
              v-if="wo.status === 'ESTIMATED' && can('SERVICE_ADVISOR')"
              type="primary"
              :loading="busy"
              @click="dispatch"
            >
              派工（需先签章）
            </el-button>
            <el-button
              v-if="wo.status === 'DISPATCHED' && can('TECHNICIAN')"
              type="primary"
              :loading="busy"
              @click="start"
            >
              技师开工
            </el-button>
            <el-button
              v-if="wo.status === 'IN_REPAIR' && (can('SERVICE_ADVISOR') || can('TECHNICIAN'))"
              :loading="busy"
              @click="addAddendum"
            >
              提交增项（刹车片 1 套 + 工时）
            </el-button>
            <el-button
              v-if="pendingAddendum && can('SERVICE_ADVISOR')"
              type="warning"
              :loading="busy"
              @click="confirmAddendum"
            >
              模拟客户确认增项
            </el-button>
            <el-button
              v-if="['DISPATCHED', 'IN_REPAIR', 'QC_PASSED'].includes(wo.status) && can('SERVICE_ADVISOR')"
              :loading="busy"
              @click="requestDiscount"
            >
              申请折让 ¥30（售后经理审批）
            </el-button>
            <el-button
              v-if="detail.discountApproval && detail.discountApproval.status === 'PENDING' && can('AFTERSALES_MANAGER')"
              type="warning"
              :loading="busy"
              @click="approveDiscount"
            >
              售后经理通过折让
            </el-button>
            <el-button
              v-if="wo.status === 'IN_REPAIR' && can('QC_INSPECTOR')"
              type="primary"
              :loading="busy"
              @click="qc"
            >
              质检通过
            </el-button>
            <el-button
              v-if="wo.status === 'QC_PASSED' && (can('SERVICE_ADVISOR') || can('AFTERSALES_MANAGER'))"
              type="primary"
              :loading="busy"
              @click="settle"
            >
              拆单结算
            </el-button>
            <el-button
              v-if="wo.status === 'SETTLED' && (can('SERVICE_ADVISOR') || can('AFTERSALES_MANAGER'))"
              type="success"
              :loading="busy"
              @click="close"
            >
              放行离厂
            </el-button>
            <template v-if="['SETTLED', 'CLOSED'].includes(wo.status) && (can('SERVICE_ADVISOR') || can('AFTERSALES_MANAGER'))">
              <el-form-item label="反结算折让" class="reversal-input">
                <MoneyInput v-model="reversal.newDiscountCents" :min="0" :step="1000" />
              </el-form-item>
              <el-button type="warning" :loading="busy" @click="requestReversal">
                申请反结算
              </el-button>
            </template>
          </div>
          <p class="note">按钮仅按当前登录角色显示；服务端始终硬校验角色与状态。</p>
        </el-card>

        <el-card class="section">
          <template #header>应收与收款</template>
          <div v-if="detail.receivables.length">
            <div v-for="ar in detail.receivables" :key="ar.id" class="receivable">
              <div class="row"><span>{{ ar.arNo }}</span><StatusTag :status="ar.status" /></div>
              <div class="row"><span>应收</span><MoneyText :cents="ar.receivableCents" /></div>
              <div class="row"><span>已收</span><MoneyText :cents="ar.receivedCents" /></div>
            </div>
            <el-divider />
            <template v-if="customerReceivable && customerReceivable.status !== 'PAID'">
              <el-button type="primary" class="full" :loading="busy" @click="submitCustomerTransfer">
                提交客户自费线下转账
              </el-button>
              <p v-if="pendingCashier" class="note">
                收款单 {{ pendingCashier.payOrderNo }} 已提交，请出纳在“出纳复核”中确认到账。
              </p>
            </template>
            <el-alert
              v-else-if="customerReceivable"
              title="客户自费已结清"
              type="success"
              :closable="false"
            />
          </div>
          <p v-else class="note">质检后拆单结算将按付费方生成应收。</p>
          <div class="claim-box">
            <el-input v-model="claimFileId" placeholder="定损单文件 ID（演示）" style="width: 180px" />
            <el-button
              :disabled="!['QC_PASSED', 'SETTLED'].includes(wo.status) || !can('SERVICE_ADVISOR')"
              :loading="busy"
              @click="attachClaimDoc"
            >
              上传定损/索赔凭证（演示）
            </el-button>
          </div>
        </el-card>

        <el-card class="section">
          <template #header>反结算记录</template>
          <el-table v-if="reversals.length" :data="reversals" size="small">
            <el-table-column prop="status" label="状态" width="120" />
            <el-table-column prop="reason" label="原因" min-width="140" />
            <el-table-column label="应退" width="110">
              <template #default="{ row }"><MoneyText :cents="row.refund_cents" /></template>
            </el-table-column>
            <el-table-column label="应补收" width="110">
              <template #default="{ row }"><MoneyText :cents="row.supplement_cents" /></template>
            </el-table-column>
          </el-table>
          <p v-else class="note">暂无反结算记录。</p>
        </el-card>

        <el-card class="section">
          <template #header>操作时间轴</template>
          <el-timeline v-if="timeline.length" class="audit-timeline">
            <el-timeline-item
              v-for="row in timeline"
              :key="row.id"
              :timestamp="row.createdAt"
              :type="row.result === 'FAIL' || row.riskLevel === 'HIGH' ? 'danger' : 'primary'"
              placement="top"
            >
              <div class="audit-line">
                <strong>{{ row.action }}</strong>
                <span>{{ row.operatorName }}</span>
              </div>
              <p class="note">{{ row.summary || '-' }}</p>
              <ul v-if="row.changedFields?.length" class="diff-list">
                <li v-for="diff in row.changedFields" :key="diff.field">
                  {{ diff.label || diff.field }}：{{ diff.before ?? '-' }} → {{ diff.after ?? '-' }}
                </li>
              </ul>
            </el-timeline-item>
          </el-timeline>
          <p v-else class="note">暂无操作记录。</p>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: var(--space-6);
}
h2 {
  margin: 0 0 6px;
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
}
.page-head p {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.section {
  margin-top: var(--space-4);
}
.actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin: var(--space-3) 0;
}
.actions.vertical {
  flex-direction: column;
  align-items: stretch;
}
.actions.vertical .el-button {
  margin-left: 0;
}
.reversal-input {
  margin-bottom: 0;
}
.contract-row {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
}
.sub-table {
  margin-top: var(--space-3);
}
.note {
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
  margin: 6px 0 0;
}
.receivable {
  display: grid;
  gap: 6px;
  padding: 8px 0;
  border-bottom: 1px dashed var(--color-separator-strong);
}
.row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.full {
  width: 100%;
}
.claim-box {
  display: flex;
  gap: var(--space-2);
  margin-top: var(--space-3);
  flex-wrap: wrap;
}
.audit-timeline {
  padding-left: 4px;
}
.audit-line {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  font-size: var(--font-size-sm);
}
.audit-line span {
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
}
.diff-list {
  margin: 6px 0 0;
  padding-left: 16px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
}

@media (max-width: 1024px) {
  .section:first-of-type {
    margin-bottom: var(--space-4);
  }
}
</style>
