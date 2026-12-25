<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { VehicleTransferOrder, VehicleUnit } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const transfers = ref<VehicleTransferOrder[]>([])
const vehicles = ref<VehicleUnit[]>([])
const loading = ref(false)
const creating = ref(false)
const form = reactive({ toStoreId: '1102', vehicleId: '', blindCountVins: '' })
const stocktakes = ref<Array<Record<string, unknown>>>([])
const selectedStocktake = ref<string | null>(null)
const filter = reactive({ timeField: 'createdAt', dateRange: [] as string[] })

async function load() {
  loading.value = true
  try {
    const params = new URLSearchParams()
    if (filter.timeField) params.set('timeField', filter.timeField)
    if (filter.dateRange.length === 2) {
      params.set('startDate', filter.dateRange[0])
      params.set('endDate', filter.dateRange[1])
    }
    const query = params.toString()
    ;[transfers.value, vehicles.value, stocktakes.value] = await Promise.all([
      api<VehicleTransferOrder[]>(`/api/vehicle-operations/transfers${query ? `?${query}` : ''}`),
      api<VehicleUnit[]>('/api/vehicles'),
      api<Array<Record<string, unknown>>>('/api/vehicle-operations/stocktakes'),
    ])
    const available = vehicles.value.find((item) => item.status === 'IN_STOCK')
    if (available && !form.vehicleId) {
      form.vehicleId = available.id
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载整车调拨数据失败')
  } finally {
    loading.value = false
  }
}

async function createTransfer() {
  creating.value = true
  try {
    await api('/api/vehicle-operations/transfers', {
      method: 'POST',
      body: JSON.stringify({
        toStoreId: Number(form.toStoreId),
        vehicleUnitIds: form.vehicleId ? [Number(form.vehicleId)] : [],
      }),
    })
    ElMessage.success('整车调拨单已创建')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建调拨单失败')
  } finally {
    creating.value = false
  }
}

async function action(row: VehicleTransferOrder, name: string) {
  try {
    await api(`/api/vehicle-operations/transfers/${row.id}/${name}`, { method: 'POST' })
    ElMessage.success('操作成功')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

async function markDamage(vinId: string, status: string) {
  try {
    await api(`/api/vehicles/${vinId}/damage?status=${status}`, { method: 'POST' })
    ElMessage.success('车辆质损状态已更新')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '更新质损状态失败')
  }
}

async function createStocktake() {
  try {
    const result = await api<{ order: { id: string } }>('/api/vehicle-operations/stocktakes', {
      method: 'POST',
    })
    selectedStocktake.value = result.order.id
    ElMessage.success('盲盘单已创建，账面 VIN 已隐蔽')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建盲盘单失败')
  }
}

async function countStocktake() {
  if (!selectedStocktake.value) return
  const vins = form.blindCountVins.split(/[\n,]/).map((item) => item.trim()).filter(Boolean)
  try {
    await api(`/api/vehicle-operations/stocktakes/${selectedStocktake.value}/count`, {
      method: 'POST',
      body: JSON.stringify({ countedVins: vins }),
    })
    ElMessage.success('实盘 VIN 已保存')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存实盘失败')
  }
}

async function completeStocktake() {
  if (!selectedStocktake.value) return
  try {
    await api(`/api/vehicle-operations/stocktakes/${selectedStocktake.value}/complete`, {
      method: 'POST',
    })
    ElMessage.success('盲盘已完成，盘盈盘亏结果已输出')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '完成盘点失败')
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>整车跨店调拨</h2>
        <p>创建调拨单、提交门店审批、调出方发车、调入方收车并生成集团内部往来。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>

    <el-card>
      <template #header>创建调拨单与质损隔离</template>
      <el-form :inline="true" :model="form" @submit.prevent="createTransfer">
        <el-form-item label="调入门店">
          <el-input v-model="form.toStoreId" style="width: 110px" />
        </el-form-item>
        <el-form-item label="在库车辆">
          <el-select v-model="form.vehicleId" style="width: 240px">
            <el-option
              v-for="vehicle in vehicles.filter((item) => item.status === 'IN_STOCK')"
              :key="vehicle.id"
              :label="`${vehicle.vin} / ${vehicle.damageStatus}`"
              :value="vehicle.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="createTransfer">创建调拨单</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="card-head">
          <span>调拨单列表</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 140px" @change="load">
              <el-option label="创建时间" value="createdAt" />
              <el-option label="发车时间" value="shippedAt" />
              <el-option label="收车时间" value="receivedAt" />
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
      <el-table v-loading="loading" :data="transfers" size="small" empty-text="暂无整车调拨单">
        <el-table-column prop="transferNo" label="调拨单号" min-width="170" />
        <el-table-column prop="fromStoreId" label="调出店" width="90" />
        <el-table-column prop="toStoreId" label="调入店" width="90" />
        <el-table-column label="调拨成本" width="140">
          <template #default="{ row }"><MoneyText :cents="row.totalCostCents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" min-width="240">
          <template #default="{ row }">
            <el-button v-if="row.status === 'DRAFT'" link type="primary" @click="action(row, 'submit')">
              提交审批
            </el-button>
            <el-button v-if="row.status === 'APPROVED'" link type="primary" @click="action(row, 'ship')">
              调出方发车
            </el-button>
            <el-button v-if="row.status === 'SHIPPED'" link type="success" @click="action(row, 'receive')">
              调入方收车
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>车辆质损隔离</template>
      <el-table :data="vehicles" size="small">
        <el-table-column prop="vin" label="VIN" min-width="170" />
        <el-table-column label="库存状态" width="120">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="质损状态" width="130">
          <template #default="{ row }"><StatusTag :status="row.damageStatus" /></template>
        </el-table-column>
        <el-table-column label="操作" width="230">
          <template #default="{ row }">
            <el-button
              v-if="row.damageStatus !== 'DAMAGED_LOCKED'"
              link
              type="danger"
              @click="markDamage(row.id, 'DAMAGED_LOCKED')"
            >
              标记质损
            </el-button>
            <el-button
              v-if="row.damageStatus === 'DAMAGED_LOCKED'"
              link
              type="success"
              @click="markDamage(row.id, 'REPAIRED')"
            >
              修复解禁
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>整车盲盘</template>
      <div class="row">
        <el-button type="primary" @click="createStocktake">创建盲盘单</el-button>
        <el-select v-model="selectedStocktake" placeholder="选择盘点单" style="width: 240px">
          <el-option
            v-for="item in stocktakes"
            :key="String(item.id)"
            :label="`${item.stocktake_no} / ${item.status}`"
            :value="String(item.id)"
          />
        </el-select>
      </div>
      <el-input
        v-model="form.blindCountVins"
        type="textarea"
        :rows="2"
        class="count-input"
        placeholder="录入实盘 VIN（逗号或换行分隔）"
      />
      <div class="row">
        <el-button @click="countStocktake">录入实盘 VIN</el-button>
        <el-button type="success" @click="completeStocktake">完成盘点并输出差异</el-button>
      </div>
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
.section {
  margin-top: var(--space-4);
}
.row {
  display: flex;
  gap: var(--space-2);
  flex-wrap: wrap;
  align-items: center;
}
.count-input {
  margin: var(--space-3) 0;
}
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.filter-row { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
</style>
