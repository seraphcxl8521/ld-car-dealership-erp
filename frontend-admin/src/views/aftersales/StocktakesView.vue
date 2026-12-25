<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { AftStocktakeOrder } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const stocktakes = ref<AftStocktakeOrder[]>([])
const loading = ref(false)
const creating = ref(false)
const form = reactive({ warehouseId: '5501', scopeType: 'FULL', blind: true })
const countVisible = ref(false)
const countTarget = ref<AftStocktakeOrder | null>(null)
const countItems = ref<Array<{ itemId: string; countedQty: number; remark: string }>>([])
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
    stocktakes.value = await api<AftStocktakeOrder[]>(`/api/aftersales/stocktakes${query ? `?${query}` : ''}`)
  } catch (error) {
    stocktakes.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载盘点单失败')
  } finally {
    loading.value = false
  }
}

async function create() {
  creating.value = true
  try {
    await api('/api/aftersales/stocktakes', {
      method: 'POST',
      body: JSON.stringify({
        warehouseId: Number(form.warehouseId),
        scopeType: form.scopeType,
        blind: form.blind,
      }),
    })
    ElMessage.success('盘点单已创建，库存已冻结')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建失败')
  } finally {
    creating.value = false
  }
}

async function openCount(row: AftStocktakeOrder) {
  try {
    const detail = await api<{ items: Array<Record<string, unknown>> }>(`/api/aftersales/stocktakes/${row.id}`)
    countItems.value = detail.items.map((item) => ({
      itemId: String(item.id),
      countedQty: item.counted_qty === null || item.counted_qty === undefined ? 0 : Number(item.counted_qty),
      remark: '',
    }))
    countTarget.value = row
    countVisible.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载盘点明细失败')
  }
}

async function submitCount() {
  if (!countTarget.value) return
  try {
    await api(`/api/aftersales/stocktakes/${countTarget.value.id}/count`, {
      method: 'POST',
      body: JSON.stringify({ items: countItems.value }),
    })
    ElMessage.success('实盘数已保存')
    countVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存失败')
  }
}

async function action(row: AftStocktakeOrder, name: string) {
  try {
    await api(`/api/aftersales/stocktakes/${row.id}/${name}`, { method: 'POST' })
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
        <h2>配件盘点</h2>
        <p>创建盘点单 → 录入实盘 → 提交审批 → 审批后按 FIFO 盘亏/最新成本盘盈调整。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>

    <el-card>
      <template #header>创建盘点单</template>
      <el-form :inline="true" :model="form" @submit.prevent="create">
        <el-form-item label="仓库 ID"><el-input v-model="form.warehouseId" style="width: 100px" /></el-form-item>
        <el-form-item label="范围">
          <el-select v-model="form.scopeType" style="width: 120px">
            <el-option label="全盘" value="FULL" />
            <el-option label="按品类" value="CATEGORY" />
            <el-option label="抽盘" value="SPOT" />
          </el-select>
        </el-form-item>
        <el-form-item label="盲盘"><el-switch v-model="form.blind" /></el-form-item>
        <el-form-item><el-button type="primary" :loading="creating" @click="create">创建盘点单</el-button></el-form-item>
      </el-form>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="card-head">
          <span>盘点单列表</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 140px" @change="load">
              <el-option label="创建时间" value="createdAt" />
              <el-option label="盘点基准日" value="stocktakeDate" />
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
      <el-table v-loading="loading" :data="stocktakes" size="small" empty-text="暂无盘点单">
        <el-table-column prop="stocktake_no" label="盘点单号" min-width="170" />
        <el-table-column prop="scope_type" label="范围" width="100" />
        <el-table-column prop="warehouse_id" label="仓库" width="100" />
        <el-table-column label="差异成本" width="130">
          <template #default="{ row }"><MoneyText :cents="row.total_diff_cost_cents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="260">
          <template #default="{ row }">
            <el-button v-if="row.status === 'IN_PROGRESS'" link type="primary" @click="openCount(row)">录入实盘</el-button>
            <el-button v-if="row.status === 'IN_PROGRESS'" link type="success" @click="action(row, 'submit')">提交审批</el-button>
            <el-button v-if="['IN_PROGRESS', 'PENDING_APPROVAL'].includes(row.status)" link type="danger" @click="action(row, 'cancel')">取消</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="countVisible" title="录入实盘数量" width="640px">
      <el-table :data="countItems" size="small">
        <el-table-column prop="itemId" label="明细 ID" min-width="170" />
        <el-table-column label="实盘数量">
          <template #default="{ row }"><el-input-number v-model="row.countedQty" :min="0" /></template>
        </el-table-column>
        <el-table-column label="备注">
          <template #default="{ row }"><el-input v-model="row.remark" /></template>
        </el-table-column>
      </el-table>
      <template #footer><el-button type="primary" @click="submitCount">保存实盘</el-button></template>
    </el-dialog>
  </div>
</template>

<style scoped>
.section { margin-top: var(--space-4); }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.filter-row { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
</style>
