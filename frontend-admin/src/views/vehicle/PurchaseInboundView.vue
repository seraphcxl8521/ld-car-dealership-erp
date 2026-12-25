<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { PurchaseOrder, VehicleSku, VehicleUnit } from '../../api/types'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const vehicleSkus = ref<VehicleSku[]>([])
const purchases = ref<PurchaseOrder[]>([])
const saving = ref(false)
const filter = reactive({ timeField: 'createdAt', dateRange: [] as string[] })
const form = reactive({
  vin: '',
  vehicleSkuId: '4001',
  purchasePriceCents: 18000000,
})

async function load() {
  const params = new URLSearchParams()
  if (filter.timeField) params.set('timeField', filter.timeField)
  if (filter.dateRange.length === 2) {
    params.set('startDate', filter.dateRange[0])
    params.set('endDate', filter.dateRange[1])
  }
  const query = params.toString()
  ;[vehicleSkus.value, purchases.value] = await Promise.all([
    api<VehicleSku[]>('/api/master/vehicle-skus'),
    api<PurchaseOrder[]>(`/api/purchases${query ? `?${query}` : ''}`),
  ])
}

async function submit() {
  saving.value = true
  try {
    const vehicle = await api<VehicleUnit>('/api/purchases/inbound', {
      method: 'POST',
      body: JSON.stringify(form),
    })
    ElMessage.success(`VIN ${vehicle.vin} 已入库，销售可锁车`)
    form.vin = ''
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '入库失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>采购入库</h2>
        <p>模拟板车到店扫码验收：录入 VIN 后生成在库车辆与采购单。</p>
      </div>
      <el-tag type="info">PC 扫码模拟</el-tag>
    </div>
    <el-card>
      <template #header>验收入库</template>
      <el-form :inline="true" :model="form" @submit.prevent="submit">
        <el-form-item label="VIN">
          <el-input v-model="form.vin" placeholder="例如 VIN-LYNKCO-03-003" style="width: 240px" />
        </el-form-item>
        <el-form-item label="车型 SKU">
          <el-select v-model="form.vehicleSkuId" style="width: 220px">
            <el-option
              v-for="sku in vehicleSkus"
              :key="sku.id"
              :label="`${sku.skuName} / ${sku.skuCode}`"
              :value="sku.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="采购价">
          <MoneyInput v-model="form.purchasePriceCents" :min="1" :step="10000" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" :disabled="!form.vin" @click="submit">
            扫码验收入库
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>
    <el-card class="list-card">
      <template #header>
        <div class="card-head">
          <span>本店采购单</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 150px" @change="load">
              <el-option label="创建时间" value="createdAt" />
              <el-option label="审批通过时间" value="approvedAt" />
              <el-option label="预计到车日" value="expectedArrivalDate" />
              <el-option label="完成时间" value="completedAt" />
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
      <el-table :data="purchases" size="small">
        <el-table-column prop="poNo" label="采购单号" min-width="190" />
        <el-table-column prop="supplierName" label="供应商" min-width="150" />
        <el-table-column label="金额" width="140">
          <template #default="{ row }"><MoneyText :cents="row.totalAmountCents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="120">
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
