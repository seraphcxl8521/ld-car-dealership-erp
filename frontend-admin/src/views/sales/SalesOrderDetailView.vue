<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { AuditLogView, PaymentOrder, SalesOrderDetail, VehicleUnit } from '../../api/types'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { useSessionStore } from '../../stores/session'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const { id, embedded = false } = defineProps<{ id?: string; embedded?: boolean }>()
const canMarkPdi = computed(() => {
  const roles = session.user?.roles ?? []
  return ['GROUP_ADMIN', 'AFTERSALES_MANAGER', 'QC_INSPECTOR', 'STORE_GM', 'SERVICE_ADVISOR'].some((role) => roles.includes(role))
})
const detail = ref<SalesOrderDetail | null>(null)
const vehicle = ref<VehicleUnit | null>(null)
const timeline = ref<AuditLogView[]>([])
const transfer = reactive({ amountCents: 0, voucherNote: '银行回单已上传（演示）' })
const creating = ref(false)
const pdiLoading = ref(false)
const approvalLoading = ref(false)

const orderId = id ?? (route.params.id as string)
const receivable = computed(() =>
  detail.value?.receivables.find((ar) => ar.status !== 'PAID')
  ?? detail.value?.receivables[0])
const outstandingCents = computed(() => {
  const ar = receivable.value
  return ar ? Number(ar.receivableCents) - Number(ar.receivedCents) : 0
})
const allReceivablesPaid = computed(() =>
  (detail.value?.receivables ?? []).every((ar) => ar.status === 'PAID'))
const pendingReceivables = computed(() =>
  (detail.value?.receivables ?? []).filter((ar) => ar.status !== 'PAID'))
const certDeferred = computed(() =>
  vehicle.value?.certStatus === 'PLEDGED' || vehicle.value?.certStatus === 'NOT_ARRIVED')
const financeDeferred = computed(() =>
  (detail.value?.receivables ?? []).some(
    (ar) => ar.feeCategory === 'LOAN_BALANCE' && ar.status !== 'PAID'))
const specialDeliveryApproved = computed(() =>
  detail.value?.specialDelivery?.approved === true)
const deliverableStatuses = ['SIGNED', 'DEPOSIT_PAID', 'FULL_PAID', 'DELIVERY_APPROVED']
const isDelivered = computed(() => detail.value?.order.status === 'DELIVERED')
const canRequestSpecialDelivery = computed(() =>
  !isDelivered.value
  && !detail.value?.specialDelivery
  && (certDeferred.value
    || (detail.value?.order.paymentMethod === 'FINANCE' && financeDeferred.value)))
const currentTask = computed(() =>
  (detail.value?.specialDelivery?.tasks ?? []).find((task) => task.action === 'PENDING'))
const canDeliver = computed(() =>
  deliverableStatuses.includes(detail.value?.order.status ?? '')
  && vehicle.value?.pdiStatus === 'PASSED'
  && (detail.value?.order.paymentMethod === 'FINANCE'
    ? allReceivablesPaid.value || (financeDeferred.value && specialDeliveryApproved.value)
    : allReceivablesPaid.value)
  && (!certDeferred.value || specialDeliveryApproved.value))

async function load() {
  detail.value = await api<SalesOrderDetail>(`/api/sales-orders/${orderId}`)
  vehicle.value = detail.value.vehicle ?? null
  try {
    timeline.value = await api<AuditLogView[]>(
      `/api/audit-logs/target?targetType=SALES_ORDER&targetId=${orderId}`,
    )
  } catch {
    timeline.value = []
  }
  if (outstandingCents.value > 0) {
    transfer.amountCents = outstandingCents.value
  }
}

async function submitTransfer() {
  creating.value = true
  try {
    const payment = await api<PaymentOrder>('/api/finance/transfers', {
      method: 'POST',
      body: JSON.stringify({
        arId: receivable.value?.id,
        amountCents: transfer.amountCents,
        voucherNote: transfer.voucherNote,
      }),
    })
    ElMessage.success(`收款单 ${payment.payOrderNo} 已提交，等待出纳复核`)
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交失败')
  } finally {
    creating.value = false
  }
}

async function markPdi() {
  if (!vehicle.value) return
  pdiLoading.value = true
  try {
    await api(`/api/vehicles/${vehicle.value.id}/pdi?status=PASSED`, { method: 'POST' })
    ElMessage.success('PDI 已标记为合格')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : 'PDI 操作失败')
  } finally {
    pdiLoading.value = false
  }
}

async function requestSpecialDelivery(exceptionTypes: string[]) {
  approvalLoading.value = true
  try {
    await api(`/api/sales-orders/${orderId}/special-delivery`, {
      method: 'POST',
      body: JSON.stringify({ exceptionTypes }),
    })
    ElMessage.success('特批申请已提交，等待店长与财务审批')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '提交特批失败')
  } finally {
    approvalLoading.value = false
  }
}

async function requestCurrentExceptions() {
  const exceptions: string[] = []
  if (certDeferred.value) exceptions.push('CERT_DEFERRED')
  if (financeDeferred.value) exceptions.push('FINANCE_BALANCE')
  if (exceptions.length) {
    await requestSpecialDelivery(exceptions)
  }
}

async function actSpecialDelivery(approve: boolean) {
  const instanceId = detail.value?.specialDelivery?.instanceId
  if (!instanceId) return
  approvalLoading.value = true
  try {
    await api(`/api/sales-orders/special-delivery/${instanceId}/${approve ? 'approve' : 'reject'}`, {
      method: 'POST',
      body: JSON.stringify({ comment: approve ? 'approved in demo' : 'rejected in demo' }),
    })
    ElMessage.success(approve ? '特批已通过当前步骤' : '特批已驳回')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '审批操作失败')
  } finally {
    approvalLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-if="detail">
    <div class="page-head">
      <div>
        <h2>订单详情</h2>
        <p>{{ detail.order.orderNo }} · {{ detail.order.vin }}</p>
      </div>
      <el-button v-if="!embedded" @click="router.push('/sales-orders')">返回列表</el-button>
    </div>

    <el-row :gutter="16" :class="{ 'is-embedded': embedded }">
      <el-col :xs="24" :md="15">
        <el-card>
          <template #header>订单与车辆</template>
          <el-descriptions v-focusable-scroll :column="2" border>
            <el-descriptions-item label="订单状态">
              <StatusTag :status="detail.order.status" />
            </el-descriptions-item>
            <el-descriptions-item label="成交价">
              <MoneyText :cents="detail.order.vehicleSalePriceCents" />
            </el-descriptions-item>
            <el-descriptions-item label="客户 ID">{{ detail.order.customerId }}</el-descriptions-item>
            <el-descriptions-item label="销售顾问 ID">{{ detail.order.salesConsultantId }}</el-descriptions-item>
            <el-descriptions-item label="车辆状态">
              <StatusTag :status="vehicle?.status ?? 'UNKNOWN'" />
            </el-descriptions-item>
            <el-descriptions-item label="PDI">
              <StatusTag :status="vehicle?.pdiStatus ?? 'UNKNOWN'" />
            </el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ detail.order.createdAt }}</el-descriptions-item>
            <el-descriptions-item label="交车时间">{{ detail.order.deliveredAt ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="付款方式">
              {{ detail.order.paymentMethod === 'FINANCE' ? '按揭' : '全款' }}
            </el-descriptions-item>
            <el-descriptions-item label="合格证">
              <StatusTag :status="vehicle?.certStatus ?? 'UNKNOWN'" />
            </el-descriptions-item>
          </el-descriptions>
          <el-button
            v-if="vehicle && vehicle.pdiStatus !== 'PASSED' && canMarkPdi"
            class="pdi-btn"
            :loading="pdiLoading"
            @click="markPdi"
          >
            标记 PDI 合格
          </el-button>
        </el-card>
        <el-card class="items-card">
          <template #header>订单明细</template>
          <el-table :data="detail.items" size="small">
            <el-table-column prop="itemType" label="类型" width="100" />
            <el-table-column prop="itemName" label="项目" min-width="160" />
            <el-table-column label="金额" width="140">
              <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
            </el-table-column>
            <el-table-column label="赠送" width="80">
              <template #default="{ row }">{{ row.gift ? '是' : '否' }}</template>
            </el-table-column>
          </el-table>
        </el-card>
        <el-card class="items-card">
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
      <el-col :xs="24" :md="9">
        <el-card>
          <template #header>应收与收款</template>
          <div v-if="receivable" class="receivable">
            <div class="row"><span>应收单</span><strong>{{ receivable.arNo }}</strong></div>
            <div class="row"><span>应收</span><MoneyText :cents="receivable.receivableCents" /></div>
            <div class="row"><span>已收</span><MoneyText :cents="receivable.receivedCents" /></div>
            <div class="row"><span>状态</span><StatusTag :status="receivable.status" /></div>
          <div class="row"><span>未收</span><MoneyText :cents="outstandingCents" /></div>
          </div>
          <div v-if="detail.receivables.length > 1" class="receivable-list">
            <div v-for="ar in detail.receivables" :key="ar.id" class="receivable-item">
              <span>{{ ar.feeCategory }}</span>
              <span><MoneyText :cents="ar.receivedCents" /> / <MoneyText :cents="ar.receivableCents" /></span>
              <StatusTag :status="ar.status" />
            </div>
          </div>
          <el-divider />
          <div v-if="outstandingCents > 0">
            <el-form label-position="top">
              <el-form-item label="本次转账金额">
                <MoneyInput v-model="transfer.amountCents" :min="1" :max="outstandingCents" :step="10000" style="width: 100%" />
              </el-form-item>
              <el-form-item label="回单说明">
                <el-input v-model="transfer.voucherNote" type="textarea" :rows="2" />
              </el-form-item>
            </el-form>
            <el-button type="primary" class="full" :loading="creating" @click="submitTransfer">
              提交线下转账收款单
            </el-button>
            <p class="note">提交后仅进入待复核队列，未复核前不计实收、不放车。</p>
          </div>
          <el-alert
            v-else-if="allReceivablesPaid"
            title="应收已结清"
            type="success"
            description="可以继续 PDI 校验和交车。"
            :closable="false"
          />
          <div v-else-if="pendingReceivables.length" class="pending-ar">
            <span v-for="ar in pendingReceivables" :key="ar.id">
              {{ ar.feeCategory }}：<StatusTag :status="ar.status" />
            </span>
          </div>
          <div v-if="detail.specialDelivery" class="approval-box">
            <div class="row">
              <span>交车特批</span>
              <StatusTag :status="detail.specialDelivery.status ?? (detail.specialDelivery.approved ? 'APPROVED' : 'PENDING_APPROVAL')" />
            </div>
            <p class="note">例外类型：{{ detail.specialDelivery.exceptionTypes.join(' / ') }}</p>
            <div v-for="task in detail.specialDelivery.tasks ?? []" :key="task.id" class="approval-task">
              <span>步骤 {{ task.stepNo }} · {{ task.roleName ?? task.roleCode }}</span>
              <StatusTag :status="task.action === 'PENDING' ? 'PENDING' : task.action === 'APPROVE' ? 'APPROVED' : 'REJECTED'" />
            </div>
            <div v-if="currentTask" class="approval-actions">
              <span class="approval-hint">当前步骤：{{ currentTask.roleName ?? currentTask.roleCode }}</span>
              <el-button size="small" type="primary" :loading="approvalLoading" @click="actSpecialDelivery(true)">
                通过当前步骤
              </el-button>
              <el-button size="small" :loading="approvalLoading" @click="actSpecialDelivery(false)">
                驳回
              </el-button>
            </div>
          </div>
          <el-button
            v-if="canRequestSpecialDelivery"
            class="full"
            :loading="approvalLoading"
            @click="requestCurrentExceptions"
          >
            申请交车特批
          </el-button>
          <el-button
            v-if="!isDelivered"
            class="full deliver"
            type="success"
            :disabled="!canDeliver"
            @click="router.push(`/delivery/${orderId}`)"
          >
            进入交车确认
          </el-button>
          <el-alert
            v-if="isDelivered"
            class="full"
            type="success"
            title="订单已交车"
            description="车辆已完成交付，无需重复确认。"
            :closable="false"
          />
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
.pdi-btn {
  margin-top: 14px;
}
.items-card {
  margin-top: var(--space-4);
}
.receivable {
  display: grid;
  gap: 10px;
}
.row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  color: var(--color-text-secondary);
}
.full {
  width: 100%;
}
.deliver {
  margin-top: 12px;
}
.note {
  color: var(--color-text-tertiary);
  font-size: var(--font-size-xs);
  line-height: 1.5;
  margin: 10px 0 0;
}
.approval-box {
  margin-top: 12px;
  padding: 10px;
  background: var(--color-bg-subtle);
  border-radius: var(--radius-sm);
}
.pending-ar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.receivable-list {
  display: grid;
  gap: 6px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--color-separator-strong);
}
.receivable-item,
.approval-task {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
}
.approval-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}
.approval-hint {
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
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
  .items-card {
    margin-bottom: var(--space-4);
  }
}
</style>
