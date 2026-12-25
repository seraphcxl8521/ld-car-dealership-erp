<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { CrmLeadView, Customer, SalesOrder, VehicleUnit } from '../../api/types'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { useSessionStore } from '../../stores/session'

const router = useRouter()
const route = useRoute()
const session = useSessionStore()
const orders = ref<SalesOrder[]>([])
const customers = ref<Customer[]>([])
const vehicles = ref<VehicleUnit[]>([])
const leads = ref<CrmLeadView[]>([])
const saving = ref(false)
const filter = reactive({ timeField: 'createdAt', dateRange: [] as string[] })
const form = reactive({
  customerId: '6001',
  leadId: '',
  vehicleId: '',
  salePriceCents: 20000000,
  paymentMethod: 'FULL',
  financeApprovalFileId: '',
})

async function load() {
  const params = new URLSearchParams()
  if (filter.timeField) params.set('timeField', filter.timeField)
  if (filter.dateRange.length === 2) {
    params.set('startDate', filter.dateRange[0])
    params.set('endDate', filter.dateRange[1])
  }
  const query = params.toString()
  ;[orders.value, customers.value, vehicles.value, leads.value] = await Promise.all([
    api<SalesOrder[]>(`/api/sales-orders${query ? `?${query}` : ''}`),
    api<Customer[]>('/api/master/customers'),
    api<VehicleUnit[]>('/api/vehicles'),
    api<CrmLeadView[]>('/api/crm/leads').catch(() => []),
  ])
  const available = vehicles.value.find((item) => item.status === 'IN_STOCK')
  if (available && !form.vehicleId) {
    form.vehicleId = available.id
  }
  if (route.query.leadId) {
    form.leadId = String(route.query.leadId)
  }
  if (route.query.customerId) {
    form.customerId = String(route.query.customerId)
  }
}

async function submit() {
  saving.value = true
  try {
    const order = await api<SalesOrder>('/api/sales-orders', {
      method: 'POST',
      body: JSON.stringify({
        ...form,
        leadId: form.leadId || null,
      }),
    })
    ElMessage.success(`订单 ${order.orderNo} 已创建并锁车`)
    await router.push(`/sales-orders/${order.id}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '建单失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
watch(
  () => route.query.store,
  () => load(),
)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>销售订单</h2>
        <p>选择可售现车创建订单，服务端同时锁车并生成应收。</p>
      </div>
    </div>
    <el-card v-if="!session.user?.roles.includes('STORE_FINANCE')">
      <template #header>新建现车订单</template>
      <el-form :inline="true" :model="form" @submit.prevent="submit">
        <el-form-item label="客户">
          <el-select v-model="form.customerId" style="width: 200px">
            <el-option
              v-for="customer in customers"
              :key="customer.id"
              :label="`${customer.customerName} / ${customer.mobile}`"
              :value="customer.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="关联线索">
          <el-select v-model="form.leadId" clearable placeholder="可选：门店活跃线索" style="width: 220px">
            <el-option
              v-for="item in leads.filter((row) => ['NEW', 'FOLLOWING', 'TEST_DRIVEN'].includes(row.lead.status))"
              :key="item.lead.id"
              :label="`${item.lead.customerName} / ${item.maskedMobile} / ${item.lead.leadNo}`"
              :value="item.lead.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="现车">
          <el-select v-model="form.vehicleId" style="width: 220px">
            <el-option
              v-for="vehicle in vehicles.filter((item) => item.status === 'IN_STOCK')"
              :key="vehicle.id"
              :label="vehicle.vin"
              :value="vehicle.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="成交价">
          <MoneyInput v-model="form.salePriceCents" :min="1" :step="10000" />
        </el-form-item>
        <el-form-item label="付款方式">
          <el-select v-model="form.paymentMethod" style="width: 160px">
            <el-option label="全款" value="FULL" />
            <el-option label="按揭" value="FINANCE" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.paymentMethod === 'FINANCE'" label="批复函文件 ID">
          <el-input v-model="form.financeApprovalFileId" placeholder="可选：文件 ID" style="width: 160px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="submit">
            建单并锁车
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>
    <el-card class="list-card">
      <template #header>
        <div class="card-head">
          <span>订单列表</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 150px" @change="load">
              <el-option label="创建时间" value="createdAt" />
              <el-option label="签约时间" value="signedAt" />
              <el-option label="交车时间" value="deliveredAt" />
              <el-option label="约定交车日" value="expectedDeliveryDate" />
            </el-select>
            <el-date-picker
              v-model="filter.dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              style="width: 260px"
              @change="load"
            />
            <el-button @click="load">筛选</el-button>
          </div>
        </div>
      </template>
      <el-table :data="orders" size="small">
        <el-table-column prop="orderNo" label="订单号" min-width="190" />
        <el-table-column prop="vin" label="VIN" min-width="140" />
        <el-table-column label="成交价" width="140">
          <template #default="{ row }"><MoneyText :cents="row.vehicleSalePriceCents" /></template>
        </el-table-column>
        <el-table-column label="已收" width="130">
          <template #default="{ row }"><MoneyText :cents="row.paidAmountCents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button link type="primary" @click="router.push(`/sales-orders/${row.id}`)">
              详情
            </el-button>
          </template>
        </el-table-column>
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
.list-card {
  margin-top: var(--space-4);
}
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.filter-row { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
</style>
