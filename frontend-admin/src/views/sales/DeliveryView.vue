<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { DeliveryResult, SalesOrderDetail, VehicleUnit } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const route = useRoute()
const router = useRouter()
const orderId = route.params.orderId as string
const detail = ref<SalesOrderDetail | null>(null)
const vehicle = ref<VehicleUnit | null>(null)
const result = ref<DeliveryResult | null>(null)
const delivering = ref(false)
const certificateLoading = ref(false)
const handingOver = ref(false)

const allReceivablesPaid = computed(() =>
  (detail.value?.receivables ?? []).every((ar) => ar.status === 'PAID'))
const pendingReceivables = computed(() =>
  (detail.value?.receivables ?? []).filter((ar) => ar.status !== 'PAID'))
const receivedCents = computed(() =>
  (detail.value?.receivables ?? []).reduce((sum, ar) => sum + Number(ar.receivedCents), 0))
const certDeferred = computed(() =>
  vehicle.value?.certStatus === 'PLEDGED' || vehicle.value?.certStatus === 'NOT_ARRIVED')
const financeDeferred = computed(() =>
  (detail.value?.receivables ?? []).some(
    (ar) => ar.feeCategory === 'LOAN_BALANCE' && ar.status !== 'PAID'))
const specialDeliveryApproved = computed(() =>
  detail.value?.specialDelivery?.approved === true)
const alreadyDelivered = computed(() => detail.value?.order.status === 'DELIVERED')
const readyForDelivery = computed(() =>
  !alreadyDelivered.value
  && vehicle.value?.pdiStatus === 'PASSED'
  && (detail.value?.order.paymentMethod === 'FINANCE'
    ? allReceivablesPaid.value || (financeDeferred.value && specialDeliveryApproved.value)
    : allReceivablesPaid.value)
  && (!certDeferred.value || specialDeliveryApproved.value))

async function load() {
  detail.value = await api<SalesOrderDetail>(`/api/sales-orders/${orderId}`)
  vehicle.value = detail.value.vehicle ?? null
}

async function deliver() {
  delivering.value = true
  try {
    result.value = await api<DeliveryResult>(`/api/sales-orders/${orderId}/deliver`, { method: 'POST' })
    ElMessage.success('交车完成，VIN 已转入客户车辆档案')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '交车失败')
  } finally {
    delivering.value = false
  }
}

async function redeemCertificate() {
  if (!vehicle.value) return
  certificateLoading.value = true
  try {
    await api(`/api/vehicles/${vehicle.value.id}/certificate/redeem`, { method: 'POST' })
    ElMessage.success('合格证已登记为已赎回')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '合格证登记失败')
  } finally {
    certificateLoading.value = false
  }
}

async function handoverCertificate() {
  if (!vehicle.value) return
  handingOver.value = true
  try {
    await api(`/api/vehicles/${vehicle.value.id}/certificate/handover`, { method: 'POST' })
    ElMessage.success('合格证已移交给车主')
    await load()
    if (result.value && vehicle.value) {
      result.value = { ...result.value, vehicle: vehicle.value }
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '合格证移交失败')
  } finally {
    handingOver.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-if="detail">
    <div class="page-head">
      <div>
        <h2>交车确认</h2>
        <p>{{ detail.order.orderNo }} · {{ detail.order.vin }}</p>
      </div>
      <el-button @click="router.push(`/sales-orders/${orderId}`)">返回订单</el-button>
    </div>
    <el-card v-if="!result">
      <template #header>交车前检查</template>
      <el-descriptions v-focusable-scroll :column="2" border>
        <el-descriptions-item label="订单状态"><StatusTag :status="detail.order.status" /></el-descriptions-item>
        <el-descriptions-item label="车辆状态"><StatusTag :status="vehicle?.status ?? 'UNKNOWN'" /></el-descriptions-item>
        <el-descriptions-item label="PDI"><StatusTag :status="vehicle?.pdiStatus ?? 'UNKNOWN'" /></el-descriptions-item>
        <el-descriptions-item label="应收">
          <StatusTag :status="allReceivablesPaid ? 'PAID' : 'UNPAID'" />
        </el-descriptions-item>
        <el-descriptions-item v-if="pendingReceivables.length" label="未结应收">
          <div v-for="ar in pendingReceivables" :key="ar.id">
            {{ ar.feeCategory }} <StatusTag :status="ar.status" />
          </div>
        </el-descriptions-item>
        <el-descriptions-item label="合格证">
          <StatusTag :status="vehicle?.certStatus ?? 'UNKNOWN'" />
        </el-descriptions-item>
        <el-descriptions-item label="成交价">
          <MoneyText :cents="detail.order.vehicleSalePriceCents" />
        </el-descriptions-item>
        <el-descriptions-item label="已收">
          <MoneyText :cents="receivedCents" />
        </el-descriptions-item>
      </el-descriptions>
      <el-alert
        v-if="alreadyDelivered"
        class="alert"
        type="success"
        title="订单已交车"
        description="车辆已完成交付，无需重复确认。"
        :closable="false"
      />
      <el-alert
        v-else-if="!readyForDelivery"
        class="alert"
        type="warning"
        title="交车条件未满足"
        description="必须 PDI 合格、应收结清且合格证在店/已赎回；例外需店长与财务特批。"
        :closable="false"
      />
      <el-alert
        v-if="detail.specialDelivery"
        class="alert"
        type="info"
        :title="`交车特批：${detail.specialDelivery.exceptionTypes.join(' / ')}`"
        :description="`状态：${detail.specialDelivery.status ?? (detail.specialDelivery.approved ? 'APPROVED' : 'PENDING_APPROVAL')}`"
        :closable="false"
      />
      <el-button
        v-if="vehicle && certDeferred"
        class="cert-btn"
        :loading="certificateLoading"
        @click="redeemCertificate"
      >
        登记合格证已赎回
      </el-button>
      <el-button
        v-if="!alreadyDelivered"
        type="success"
        class="deliver-btn"
        :loading="delivering"
        @click="deliver"
      >
        确认交车
      </el-button>
    </el-card>
    <el-card v-else>
      <template #header>交车完成</template>
      <el-result icon="success" title="车辆已交付" :sub-title="`VIN ${result.order.vin}`">
        <template #extra>
          <el-descriptions v-focusable-scroll :column="1" border class="result">
            <el-descriptions-item label="订单状态"><StatusTag :status="result.order.status" /></el-descriptions-item>
            <el-descriptions-item label="车辆状态"><StatusTag :status="result.vehicle.status" /></el-descriptions-item>
            <el-descriptions-item label="应收">
              <div v-for="ar in result.receivables" :key="ar.id">
                {{ ar.feeCategory }} <StatusTag :status="ar.status" />
              </div>
            </el-descriptions-item>
            <el-descriptions-item label="合格证">
              <StatusTag :status="vehicle?.certStatus ?? result.vehicle.certStatus" />
            </el-descriptions-item>
            <el-descriptions-item label="客户车辆档案 ID">{{ result.customerVehicleId }}</el-descriptions-item>
            <el-descriptions-item v-if="result.margin" label="双口径毛利（快照 / 动态）">
              <MoneyText :cents="result.margin.snapshotGrossMarginCents" /> /
              <MoneyText :cents="result.margin.dynamicGrossMarginCents" />
            </el-descriptions-item>
          </el-descriptions>
          <el-button
            v-if="vehicle?.certStatus === 'PLEDGED' || vehicle?.certStatus === 'NOT_ARRIVED'"
            class="cert-btn"
            :loading="certificateLoading"
            @click="redeemCertificate"
          >
            登记合格证已赎回
          </el-button>
          <el-button
            v-if="vehicle?.certStatus === 'REDEEMED'"
            class="cert-btn"
            :loading="handingOver"
            @click="handoverCertificate"
          >
            登记合格证已移交车主
          </el-button>
        </template>
      </el-result>
    </el-card>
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
.alert {
  margin-top: 16px;
}
.deliver-btn {
  margin-top: 16px;
}
.cert-btn {
  margin-top: 12px;
}
.result {
  width: min(520px, 100%);
}
</style>
