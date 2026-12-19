<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { PaymentOrder, SalesOrderDetail, VehicleUnit } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const route = useRoute()
const router = useRouter()
const detail = ref<SalesOrderDetail | null>(null)
const vehicle = ref<VehicleUnit | null>(null)
const transfer = reactive({ amountCents: 0, voucherNote: '银行回单已上传（演示）' })
const creating = ref(false)
const pdiLoading = ref(false)
const approvalLoading = ref(false)

const orderId = route.params.id as string
const receivable = computed(() => detail.value?.receivables[0])
const outstandingCents = computed(() => {
  const ar = receivable.value
  return ar ? Number(ar.receivableCents) - Number(ar.receivedCents) : 0
})

async function load() {
  detail.value = await api<SalesOrderDetail>(`/api/sales-orders/${orderId}`)
  vehicle.value = detail.value.vehicle ?? null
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

onMounted(load)
</script>

<template>
  <div v-if="detail">
    <div class="page-head">
      <div>
        <h2>订单详情</h2>
        <p>{{ detail.order.orderNo }} · {{ detail.order.vin }}</p>
      </div>
      <el-button @click="router.push('/sales-orders')">返回列表</el-button>
    </div>

    <el-row :gutter="16">
      <el-col :span="15">
        <el-card>
          <template #header>订单与车辆</template>
          <el-descriptions :column="2" border>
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
            v-if="vehicle && vehicle.pdiStatus !== 'PASSED'"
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
      </el-col>
      <el-col :span="9">
        <el-card>
          <template #header>应收与收款</template>
          <div v-if="receivable" class="receivable">
            <div class="row"><span>应收单</span><strong>{{ receivable.arNo }}</strong></div>
            <div class="row"><span>应收</span><MoneyText :cents="receivable.receivableCents" /></div>
            <div class="row"><span>已收</span><MoneyText :cents="receivable.receivedCents" /></div>
            <div class="row"><span>状态</span><StatusTag :status="receivable.status" /></div>
          <div class="row"><span>未收</span><MoneyText :cents="outstandingCents" /></div>
          </div>
          <el-divider />
          <div v-if="outstandingCents > 0">
            <el-form label-position="top">
              <el-form-item label="本次转账金额（分）">
                <el-input-number v-model="transfer.amountCents" :min="1" :max="outstandingCents" style="width: 100%" />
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
            v-else
            title="应收已结清"
            type="success"
            description="可以继续 PDI 校验和交车。"
            :closable="false"
          />
          <div v-if="detail.specialDelivery" class="approval-box">
            <div class="row">
              <span>交车特批</span>
              <StatusTag :status="detail.specialDelivery.approved ? 'APPROVED' : 'PENDING_APPROVAL'" />
            </div>
            <p class="note">例外类型：{{ detail.specialDelivery.exceptionTypes.join(' / ') }}</p>
          </div>
          <el-button
            v-if="vehicle && (vehicle.certStatus === 'PLEDGED' || vehicle.certStatus === 'NOT_ARRIVED')
              && !detail.specialDelivery"
            class="full"
            :loading="approvalLoading"
            @click="requestSpecialDelivery(['CERT_DEFERRED'])"
          >
            申请合格证延期特批
          </el-button>
          <el-button
            class="full deliver"
            type="success"
            :disabled="!receivable || receivable.status !== 'PAID' || (vehicle?.certStatus === 'PLEDGED' && !detail.specialDelivery?.approved)"
            @click="router.push(`/delivery/${orderId}`)"
          >
            进入交车确认
          </el-button>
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
  margin-bottom: 18px;
}
h2 {
  margin: 0 0 4px;
}
.page-head p {
  margin: 0;
  color: #8a94a3;
}
.pdi-btn {
  margin-top: 14px;
}
.items-card {
  margin-top: 16px;
}
.receivable {
  display: grid;
  gap: 10px;
}
.row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  color: #566273;
}
.full {
  width: 100%;
}
.deliver {
  margin-top: 12px;
}
.note {
  color: #9aa4b2;
  font-size: 12px;
  line-height: 1.5;
  margin: 10px 0 0;
}
.approval-box {
  margin-top: 12px;
  padding: 10px;
  background: #f7f9fc;
  border-radius: 8px;
}
</style>
