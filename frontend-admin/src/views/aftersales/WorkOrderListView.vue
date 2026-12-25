<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { AftWorkOrder, CrmAppointment, Customer } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const router = useRouter()
const route = useRoute()
const workOrders = ref<AftWorkOrder[]>([])
const customers = ref<Customer[]>([])
const appointments = ref<CrmAppointment[]>([])
const creating = ref(false)
const filter = reactive({ timeField: 'createdAt', dateRange: [] as string[] })
const form = reactive({
  vin: '',
  plateNo: '',
  appointmentId: '',
  customerId: '6001',
  mileageKm: 18000,
  fuelLevelPct: 60,
  customerComplaint: '常规保养',
  repairType: 'MAINTENANCE',
  origWoId: '',
  laborCode: 'MAINTENANCE_BASIC',
  laborName: '基础保养工时',
  stdHours: 1,
  hourPriceCents: 15000,
  partSkuId: '4301',
  partQty: 1,
})

async function load() {
  const params = new URLSearchParams()
  if (filter.timeField) params.set('timeField', filter.timeField)
  if (filter.dateRange.length === 2) {
    params.set('startDate', filter.dateRange[0])
    params.set('endDate', filter.dateRange[1])
  }
  const query = params.toString()
  ;[workOrders.value, customers.value, appointments.value] = await Promise.all([
    api<AftWorkOrder[]>(`/api/aftersales/work-orders${query ? `?${query}` : ''}`),
    api<Customer[]>('/api/master/customers'),
    api<CrmAppointment[]>('/api/crm/appointments?status=CONFIRMED').catch(() => []),
  ])
  if (route.query.appointmentId) {
    form.appointmentId = String(route.query.appointmentId)
    syncAppointment(form.appointmentId)
  }
}

function syncAppointment(appointmentId: string) {
  const matched = appointments.value.find((item) => item.id === appointmentId)
  if (matched) {
    form.vin = matched.vin
    form.plateNo = matched.plateNo ?? ''
    form.customerId = matched.customerId
  }
}

async function createReceptionAndOrder() {
  if (!form.appointmentId && !form.vin.trim()) {
    ElMessage.warning('请填写 VIN')
    return
  }
  creating.value = true
  try {
    const reception = await api<{ id: string }>('/api/aftersales/receptions', {
      method: 'POST',
      body: JSON.stringify({
        vin: form.vin,
        plateNo: form.plateNo,
        customerId: form.customerId,
        appointmentId: form.appointmentId || null,
        mileageKm: form.mileageKm,
        fuelLevelPct: form.fuelLevelPct,
        customerComplaint: form.customerComplaint,
      }),
    })
    const order = await api<{ id: string; woNo: string }>('/api/aftersales/work-orders', {
      method: 'POST',
      body: JSON.stringify({
        receptionId: reception.id,
        repairType: form.repairType,
        origWoId: form.origWoId ? Number(form.origWoId) : null,
        labors: [
          {
            laborCode: form.laborCode,
            laborName: form.laborName,
            stdHours: form.stdHours,
            hourPriceCents: form.hourPriceCents,
            payerType: 'CUSTOMER',
          },
        ],
        parts: form.partSkuId
          ? [{ partSkuId: Number(form.partSkuId), qty: form.partQty, payerType: 'CUSTOMER' }]
          : [],
      }),
    })
    ElMessage.success(`接车单已创建，工单 ${order.woNo} 已生成`)
    form.vin = ''
    form.plateNo = ''
    form.appointmentId = ''
    await router.push(`/aftersales/work-orders/${order.id}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '开单失败')
  } finally {
    creating.value = false
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>售后工单</h2>
        <p>接车环检 → 报价 → 电子签章 → 派工/领料 → 质检 → 拆单结算 → 离厂。</p>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-card>
      <template #header>新建接车 / 开单</template>
      <el-form :inline="true" :model="form" @submit.prevent="createReceptionAndOrder">
        <el-form-item label="预约接车">
          <el-select v-model="form.appointmentId" clearable placeholder="可选：已确认预约" style="width: 220px" @change="syncAppointment">
            <el-option
              v-for="item in appointments"
              :key="item.id"
              :label="`${item.apptNo} / ${item.vin} / ${item.appointedAt}`"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="VIN">
          <el-input v-model="form.vin" placeholder="例如 VIN-AFT-DEMO-001" style="width: 190px" />
        </el-form-item>
        <el-form-item label="车牌">
          <el-input v-model="form.plateNo" placeholder="可选" style="width: 120px" />
        </el-form-item>
        <el-form-item label="客户">
          <el-select v-model="form.customerId" style="width: 170px">
            <el-option
              v-for="customer in customers"
              :key="customer.id"
              :label="`${customer.customerName} / ${customer.mobile}`"
              :value="customer.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="里程(km)">
          <el-input-number v-model="form.mileageKm" :min="0" />
        </el-form-item>
        <el-form-item label="油量%">
          <el-input-number v-model="form.fuelLevelPct" :min="0" :max="100" />
        </el-form-item>
        <el-form-item label="维修类型">
          <el-select v-model="form.repairType" style="width: 140px">
            <el-option label="保养" value="MAINTENANCE" />
            <el-option label="维修" value="REPAIR" />
            <el-option label="事故" value="ACCIDENT" />
            <el-option label="索赔" value="WARRANTY" />
            <el-option label="PDI装潢" value="PDI_INSTALL" />
            <el-option label="返修" value="REWORK" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.repairType === 'REWORK'" label="原工单 ID">
          <el-input v-model="form.origWoId" placeholder="已关闭的原工单 ID" style="width: 190px" />
        </el-form-item>
        <el-form-item label="主诉">
          <el-input v-model="form.customerComplaint" style="width: 180px" />
        </el-form-item>
        <el-form-item label="工时">
          <el-select v-model="form.laborCode" style="width: 150px">
            <el-option label="基础保养工时" value="MAINTENANCE_BASIC" />
            <el-option label="更换刹车片工时" value="BRAKE_REPLACE" />
            <el-option label="故障诊断工时" value="DIAGNOSIS" />
          </el-select>
        </el-form-item>
        <el-form-item label="配件">
          <el-select v-model="form.partSkuId" style="width: 160px">
            <el-option label="原厂机油滤清器" value="4301" />
            <el-option label="原厂前刹车片" value="4302" />
            <el-option label="原厂空调滤芯" value="4303" />
          </el-select>
        </el-form-item>
        <el-form-item label="数量">
          <el-input-number v-model="form.partQty" :min="1" :max="20" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="createReceptionAndOrder">
            接车并开单
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="list-card">
      <template #header>
        <div class="card-head">
          <span>工单列表</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 150px" @change="load">
              <el-option label="创建时间" value="createdAt" />
              <el-option label="结算时间" value="settledAt" />
              <el-option label="关闭时间" value="closedAt" />
              <el-option label="承诺交车时间" value="promisedFinishAt" />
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
      <el-table :data="workOrders" size="small" empty-text="暂无售后工单">
        <el-table-column prop="woNo" label="工单号" min-width="190" />
        <el-table-column prop="vin" label="VIN" min-width="150" />
        <el-table-column prop="repairType" label="类型" width="110" />
        <el-table-column label="应收" width="130">
          <template #default="{ row }"><MoneyText :cents="row.receivableTotalCents" /></template>
        </el-table-column>
        <el-table-column label="已收" width="120">
          <template #default="{ row }"><MoneyText :cents="row.paidTotalCents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="140">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="170" />
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="primary" @click="router.push(`/aftersales/work-orders/${row.id}`)">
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
