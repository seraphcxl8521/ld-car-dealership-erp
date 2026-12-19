<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { VehicleUnit } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { useSessionStore } from '../../stores/session'

const vehicles = ref<VehicleUnit[]>([])
const loading = ref(false)
const route = useRoute()
const session = useSessionStore()
const canMarkPdi = computed(() => {
  const roles = session.user?.roles ?? []
  return ['GROUP_ADMIN', 'AFTERSALES_MANAGER', 'QC_INSPECTOR', 'STORE_GM', 'SERVICE_ADVISOR'].some((role) => roles.includes(role))
})

async function load() {
  loading.value = true
  try {
    vehicles.value = await api<VehicleUnit[]>('/api/vehicles')
  } finally {
    loading.value = false
  }
}

async function markPdi(row: VehicleUnit, status: 'PASSED' | 'FAILED') {
  try {
    await api<VehicleUnit>(`/api/vehicles/${row.id}/pdi?status=${status}`, { method: 'POST' })
    ElMessage.success(`VIN ${row.vin} PDI 已标记为 ${status}`)
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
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
        <h2>整车库存</h2>
        <p>当前门店在库商品车，锁车与 PDI 状态实时来自后端。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>
    <el-table v-loading="loading" :data="vehicles">
      <el-table-column prop="vin" label="VIN" min-width="150" />
      <el-table-column prop="vehicleSkuId" label="SKU ID" width="100" />
      <el-table-column v-if="vehicles.some((item) => item.purchasePriceCents !== null && item.purchasePriceCents !== undefined)" label="采购价" width="140">
        <template #default="{ row }"><MoneyText :cents="row.purchasePriceCents ?? '0'" /></template>
      </el-table-column>
      <el-table-column label="状态" width="130">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="质损" width="150">
        <template #default="{ row }"><StatusTag :status="row.damageStatus" /></template>
      </el-table-column>
      <el-table-column label="PDI" width="120">
        <template #default="{ row }"><StatusTag :status="row.pdiStatus" /></template>
      </el-table-column>
      <el-table-column prop="lockExpireAt" label="锁车到期" min-width="180" />
      <el-table-column v-if="canMarkPdi" label="操作" width="210">
        <template #default="{ row }">
          <el-button size="small" :disabled="row.pdiStatus === 'PASSED'" @click="markPdi(row, 'PASSED')">
            PDI 合格
          </el-button>
          <el-button size="small" type="danger" plain @click="markPdi(row, 'FAILED')">
            PDI 不合格
          </el-button>
        </template>
      </el-table-column>
    </el-table>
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
</style>
