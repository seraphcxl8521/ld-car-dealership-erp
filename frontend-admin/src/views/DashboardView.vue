<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '../api/client'
import type { SalesOrder, VehicleUnit } from '../api/types'
import { useSessionStore } from '../stores/session'
import StatusTag from '../components/StatusTag.vue'

const session = useSessionStore()
const vehicles = ref<VehicleUnit[]>([])
const orders = ref<SalesOrder[]>([])

const available = computed(() => vehicles.value.filter((item) => item.status === 'IN_STOCK').length)
const locked = computed(() => vehicles.value.filter((item) => item.status === 'SALES_LOCKED').length)
const delivered = computed(() => vehicles.value.filter((item) => item.status === 'DELIVERED').length)
const paidOrders = computed(() => orders.value.filter((item) => item.status === 'FULL_PAID').length)

onMounted(async () => {
  try {
    ;[vehicles.value, orders.value] = await Promise.all([
      api<VehicleUnit[]>('/api/vehicles'),
      api<SalesOrder[]>('/api/sales-orders'),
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
    <el-row :gutter="16">
      <el-col :span="6"><el-card><div class="metric">可售现车</div><strong>{{ available }}</strong></el-card></el-col>
      <el-col :span="6"><el-card><div class="metric">已锁车</div><strong>{{ locked }}</strong></el-card></el-col>
      <el-col :span="6"><el-card><div class="metric">已交车</div><strong>{{ delivered }}</strong></el-card></el-col>
      <el-col :span="6"><el-card><div class="metric">已结清订单</div><strong>{{ paidOrders }}</strong></el-card></el-col>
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
  margin-bottom: 18px;
}
h2 {
  margin: 0 0 4px;
  color: #14243b;
}
.page-head p {
  margin: 0;
  color: #8a94a3;
}
.metric {
  color: #8a94a3;
  font-size: 13px;
  margin-bottom: 10px;
}
strong {
  font-size: 28px;
  color: #14243b;
}
.flow-card {
  margin: 16px 0;
}
</style>
