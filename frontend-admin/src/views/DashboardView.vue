<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '../api/client'
import type { PageResult, SalesOrder, VehicleUnit } from '../api/types'
import { useSessionStore } from '../stores/session'
import StatusTag from '../components/StatusTag.vue'
import { isSalesConsultantOnly } from '../utils/access'

const session = useSessionStore()
const vehicles = ref<VehicleUnit[]>([])
const orders = ref<SalesOrder[]>([])

const available = computed(() => vehicles.value.filter((item) => item.status === 'IN_STOCK').length)
const locked = computed(() => vehicles.value.filter((item) => item.status === 'SALES_LOCKED').length)
const delivered = computed(() => vehicles.value.filter((item) => item.status === 'DELIVERED').length)
const paidOrders = computed(() => orders.value.filter((item) => item.status === 'FULL_PAID').length)
const isSalesConsultant = computed(() => isSalesConsultantOnly(session.user?.roles ?? []))

onMounted(async () => {
  try {
    ;[vehicles.value, orders.value] = await Promise.all([
      api<VehicleUnit[]>('/api/vehicles'),
      api<PageResult<SalesOrder>>('/api/sales-orders?page=1&size=100').then((res) => res.items),
    ])
  } catch {
    vehicles.value = []
    orders.value = []
  }
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>工作台</h2>
        <p>{{ session.user?.storeName }} · 当前登录 {{ session.user?.userName }}</p>
      </div>
      <el-tag>{{ session.user?.roles.join(' / ') }}</el-tag>
    </div>
    <el-row :gutter="16" class="metrics">
      <template v-if="!isSalesConsultant">
        <el-col :xs="12" :sm="6"><el-card><div class="metric">可售现车</div><strong>{{ available }}</strong></el-card></el-col>
        <el-col :xs="12" :sm="6"><el-card><div class="metric">已锁车</div><strong>{{ locked }}</strong></el-card></el-col>
        <el-col :xs="12" :sm="6"><el-card><div class="metric">已交车</div><strong>{{ delivered }}</strong></el-card></el-col>
      </template>
      <el-col :xs="12" :sm="6"><el-card><div class="metric">已结清订单</div><strong>{{ paidOrders }}</strong></el-card></el-col>
    </el-row>
    <el-card class="flow-card">
      <template #header>本轮演示的业务卡控</template>
      <el-steps :active="3" finish-status="success">
        <el-step title="入库" description="VIN 入库后才可锁车" />
        <el-step title="锁车" description="建单即锁车，避免一车多卖" />
        <el-step title="复核" description="线下转账未复核不计实收" />
        <el-step title="交车" description="PDI 合格 + 应收结清才可交车" />
      </el-steps>
    </el-card>
    <el-card>
      <template #header>最近订单</template>
      <el-table :data="orders" size="small">
        <el-table-column prop="orderNo" label="订单号" min-width="190" />
        <el-table-column prop="vin" label="VIN" min-width="140" />
        <el-table-column label="状态" width="130">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="180" />
      </el-table>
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
  font-size: var(--font-size-base);
}
.metric {
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
  margin-bottom: var(--space-2);
}
strong {
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: -0.02em;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
}
.flow-card {
  margin: var(--space-4) 0;
}
.metrics .el-col {
  margin-bottom: var(--space-4);
}

@media (max-width: 720px) {
  .metrics .el-col {
    margin-bottom: var(--space-3);
  }
  .metrics .el-col:nth-child(odd) {
    padding-right: 6px !important;
  }
  .metrics .el-col:nth-child(even) {
    padding-left: 6px !important;
  }
  .flow-card :deep(.el-step__title) {
    font-size: var(--font-size-sm);
    line-height: 28px;
  }
  .flow-card :deep(.el-step__description) {
    font-size: 11px;
    line-height: 1.4;
    padding-right: 6px;
    margin-top: -2px;
    white-space: normal;
  }
}
</style>
