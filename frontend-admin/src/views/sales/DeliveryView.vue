<script setup lang="ts">
import { onMounted, ref } from 'vue'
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
      <el-descriptions :column="2" border>
        <el-descriptions-item label="订单状态"><StatusTag :status="detail.order.status" /></el-descriptions-item>
        <el-descriptions-item label="车辆状态"><StatusTag :status="vehicle?.status ?? 'UNKNOWN'" /></el-descriptions-item>
        <el-descriptions-item label="PDI"><StatusTag :status="vehicle?.pdiStatus ?? 'UNKNOWN'" /></el-descriptions-item>
        <el-descriptions-item label="应收">
          <StatusTag :status="detail.receivables[0]?.status ?? 'UNKNOWN'" />
        </el-descriptions-item>
        <el-descriptions-item label="合格证">
          <StatusTag :status="vehicle?.certStatus ?? 'UNKNOWN'" />
        </el-descriptions-item>
        <el-descriptions-item label="成交价">
          <MoneyText :cents="detail.order.vehicleSalePriceCents" />
        </el-descriptions-item>
        <el-descriptions-item label="已收">
          <MoneyText :cents="detail.receivables[0]?.receivedCents" />
        </el-descriptions-item>
      </el-descriptions>
      <el-alert
        v-if="vehicle?.pdiStatus !== 'PASSED' || detail.receivables[0]?.status !== 'PAID'
          || vehicle?.certStatus === 'PLEDGED' || vehicle?.certStatus === 'NOT_ARRIVED'"
        class="alert"
        type="warning"
        title="交车条件未满足"
        description="必须 PDI 合格、应收结清且合格证在店/已赎回；例外需店长与财务特批。"
        :closable="false"
      />
      <el-button
        v-if="vehicle && (vehicle.certStatus === 'PLEDGED' || vehicle.certStatus === 'NOT_ARRIVED')"
        class="cert-btn"
        :loading="certificateLoading"
        @click="redeemCertificate"
      >
        登记合格证已赎回
      </el-button>
      <el-button type="success" class="deliver-btn" :loading="delivering" @click="deliver">
        确认交车
      </el-button>
    </el-card>
    <el-card v-else>
      <template #header>交车完成</template>
      <el-result icon="success" title="车辆已交付" :sub-title="`VIN ${result.order.vin}`">
        <template #extra>
          <el-descriptions :column="1" border class="result">
            <el-descriptions-item label="订单状态"><StatusTag :status="result.order.status" /></el-descriptions-item>
            <el-descriptions-item label="车辆状态"><StatusTag :status="result.vehicle.status" /></el-descriptions-item>
            <el-descriptions-item label="应收">
              <StatusTag :status="result.receivable.status" />
            </el-descriptions-item>
            <el-descriptions-item label="客户车辆档案 ID">{{ result.customerVehicleId }}</el-descriptions-item>
          </el-descriptions>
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
  margin-bottom: 18px;
}
h2 {
  margin: 0 0 4px;
}
.page-head p {
  margin: 0;
  color: #8a94a3;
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
  width: min(520px, 80vw);
}
</style>
