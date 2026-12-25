<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { AftTransferOrder } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const transfers = ref<AftTransferOrder[]>([])
const loading = ref(false)
const creating = ref(false)
const filter = reactive({ timeField: 'createdAt', dateRange: [] as string[] })
const form = reactive({
  fromStoreId: '1102',
  fromWarehouseId: '5502',
  toStoreId: '1101',
  toWarehouseId: '5501',
  partSkuId: '4301',
  qty: 1,
})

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
    transfers.value = await api<AftTransferOrder[]>(`/api/aftersales/transfers${query ? `?${query}` : ''}`)
  } catch (error) {
    transfers.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载调拨单失败')
  } finally {
    loading.value = false
  }
}

async function create() {
  creating.value = true
  try {
    await api('/api/aftersales/transfers', {
      method: 'POST',
      body: JSON.stringify({
        fromStoreId: Number(form.fromStoreId),
        fromWarehouseId: Number(form.fromWarehouseId),
        toStoreId: Number(form.toStoreId),
        toWarehouseId: Number(form.toWarehouseId),
        items: [{ partSkuId: Number(form.partSkuId), qty: form.qty }],
      }),
    })
    ElMessage.success('调拨单已创建')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建失败')
  } finally {
    creating.value = false
  }
}

async function action(row: AftTransferOrder, name: string) {
  try {
    await api(`/api/aftersales/transfers/${row.id}/${name}`, { method: 'POST' })
    ElMessage.success('操作成功')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>配件调拨</h2>
        <p>跨门店配件调拨：发起 → 审批 → 调出店发货 → 调入店收货，保持集团成本守恒。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>

    <el-card>
      <template #header>发起调拨</template>
      <el-form :inline="true" :model="form" @submit.prevent="create">
        <el-form-item label="调出店"><el-input v-model="form.fromStoreId" style="width: 90px" /></el-form-item>
        <el-form-item label="调出仓"><el-input v-model="form.fromWarehouseId" style="width: 90px" /></el-form-item>
        <el-form-item label="调入店"><el-input v-model="form.toStoreId" style="width: 90px" /></el-form-item>
        <el-form-item label="调入仓"><el-input v-model="form.toWarehouseId" style="width: 90px" /></el-form-item>
        <el-form-item label="配件 SKU"><el-input v-model="form.partSkuId" style="width: 100px" /></el-form-item>
        <el-form-item label="数量"><el-input-number v-model="form.qty" :min="1" /></el-form-item>
        <el-form-item><el-button type="primary" :loading="creating" @click="create">创建调拨单</el-button></el-form-item>
      </el-form>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="card-head">
          <span>调拨单列表</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 140px" @change="load">
              <el-option label="创建时间" value="createdAt" />
              <el-option label="发货时间" value="shippedAt" />
              <el-option label="收货时间" value="receivedAt" />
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
      <el-table v-loading="loading" :data="transfers" size="small" empty-text="暂无调拨单">
        <el-table-column prop="transfer_no" label="调拨单号" min-width="170" />
        <el-table-column prop="from_store_id" label="调出店" width="90" />
        <el-table-column prop="to_store_id" label="调入店" width="90" />
        <el-table-column label="总成本" width="130">
          <template #default="{ row }"><MoneyText :cents="row.total_cost_cents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="300">
          <template #default="{ row }">
            <el-button v-if="row.status === 'DRAFT'" link type="primary" @click="action(row, 'approve')">提交审批</el-button>
            <el-button v-if="row.status === 'APPROVED'" link type="primary" @click="action(row, 'ship')">发货</el-button>
            <el-button v-if="row.status === 'SHIPPED'" link type="success" @click="action(row, 'receive')">收货</el-button>
            <el-button v-if="['DRAFT', 'APPROVED'].includes(row.status)" link type="danger" @click="action(row, 'cancel')">取消</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.section { margin-top: var(--space-4); }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.filter-row { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
</style>
