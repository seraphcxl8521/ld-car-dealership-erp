<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { AftBatchView, AftStockView } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'

const stocks = ref<AftStockView[]>([])
const batches = ref<AftBatchView[]>([])
const selected = ref<string>('')
const loading = ref(false)
const router = useRouter()

async function loadBatches(partSkuId: string) {
  selected.value = partSkuId
  try {
    batches.value = await api<AftBatchView[]>(`/api/aftersales/parts/stocks/${partSkuId}/batches`)
  } catch (error) {
    batches.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载批次失败')
  }
}

onMounted(async () => {
  loading.value = true
  try {
    stocks.value = await api<AftStockView[]>('/api/aftersales/parts/stocks')
    if (stocks.value.length) {
      await loadBatches(stocks.value[0].partSkuId)
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载库存失败')
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>配件库存</h2>
        <p>只读查看本店配件汇总与 FIFO 批次（按入库时间升序）。</p>
      </div>
      <div class="head-actions">
        <el-button type="primary" @click="router.push('/aftersales/purchase-orders')">配件采购</el-button>
        <el-button @click="router.push('/aftersales/transfers')">配件调拨</el-button>
        <el-button @click="router.push('/aftersales/stocktakes')">配件盘点</el-button>
      </div>
    </div>
    <el-card v-loading="loading">
      <template #header>库存汇总</template>
      <el-table :data="stocks" size="small" @row-click="(row: AftStockView) => loadBatches(row.partSkuId)">
        <el-table-column prop="partCode" label="配件编码" min-width="150" />
        <el-table-column prop="partName" label="配件名称" min-width="160" />
        <el-table-column prop="onHandQty" label="在库" width="80" />
        <el-table-column prop="availableQty" label="可用" width="80" />
        <el-table-column v-if="stocks.some((item) => item.totalCostCents !== null && item.totalCostCents !== undefined)" label="批次成本" width="130">
          <template #default="{ row }"><MoneyText :cents="row.totalCostCents ?? '0'" /></template>
        </el-table-column>
      </el-table>
    </el-card>
    <el-card class="section">
      <template #header>FIFO 批次（配件 SKU {{ selected || '-' }}）</template>
      <el-table :data="batches" size="small" empty-text="该配件暂无剩余批次">
        <el-table-column prop="batchNo" label="批次号" min-width="170" />
        <el-table-column prop="sourceType" label="来源" width="120" />
        <el-table-column prop="remainingQty" label="剩余数量" width="100" />
        <el-table-column v-if="batches.some((item) => item.unitCostCents !== null && item.unitCostCents !== undefined)" label="单位成本" width="120">
          <template #default="{ row }"><MoneyText :cents="row.unitCostCents ?? '0'" /></template>
        </el-table-column>
        <el-table-column prop="receivedAt" label="入库时间" min-width="170" />
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.head-actions {
  display: flex;
  gap: var(--space-2);
}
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
</style>
