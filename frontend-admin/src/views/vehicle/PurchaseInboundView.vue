<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { PageResult, PurchaseOrder, VehicleSku, VehicleUnit } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { createSummaryMethod } from '../../utils/tableSummary'

const vehicleSkus = ref<VehicleSku[]>([])
const purchases = ref<PurchaseOrder[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const saving = ref(false)
const exporting = ref(false)
const createVisible = ref(false)
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaultTimeField: 'createdAt',
})
const hasNext = computed(() => purchases.value.length >= query.size)
const summaryMethod = createSummaryMethod({ moneyProps: ['totalAmountCents'] })
const form = reactive({
  vin: '',
  vehicleSkuId: '4001',
  purchasePriceCents: 18000000,
})

const statusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '待审批', value: 'PENDING_APPROVAL' },
  { label: '已批准', value: 'APPROVED' },
  { label: '部分收货', value: 'PARTIAL_RECEIVED' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已取消', value: 'CANCELLED' },
]
const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '审批通过时间', value: 'approvedAt' },
  { label: '预计到车日', value: 'expectedArrivalDate' },
  { label: '完成时间', value: 'completedAt' },
]
async function load() {
  loading.value = true
  try {
    const queryString = buildQueryParams().toString()
    const [page, skuList] = await Promise.all([
      api<PageResult<PurchaseOrder>>(`/api/purchases${queryString ? `?${queryString}` : ''}`),
      api<VehicleSku[]>('/api/master/vehicle-skus'),
    ])
    purchases.value = page.items
    vehicleSkus.value = skuList
  } catch (error) {
    purchases.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载采购单失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const params = buildCountParams()
    const result = await api<PageResult<PurchaseOrder>>(`/api/purchases?${params.toString()}`)
    count.value = Number(result.total)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '查询总条数失败')
  } finally {
    countLoading.value = false
  }
}

async function handleSearch() {
  count.value = null
  await search()
  await load()
}

async function handleReset() {
  count.value = null
  await reset()
  await nextTick()
  tableRef.value?.clearSort()
  await load()
}

async function handleSortChange({ prop, order }: TableSortChange) {
  await setSort(prop, order ?? null)
  await load()
}

async function exportCsv() {
  exporting.value = true
  try {
    const queryString = buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/purchases/export${queryString ? `?${queryString}` : ''}`,
      'veh_purchases.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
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
    createVisible.value = false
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
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>采购入库</h2>
        <p>模拟板车到店扫码验收：录入 VIN 后生成在库车辆与采购单。</p>
      </div>
      <div class="head-actions">
        <el-tag type="info">PC 扫码模拟</el-tag>
        <el-button type="primary" @click="createVisible = true">新建</el-button>
      </div>
    </div>
    <el-card class="list-card table-card">
      <template #header>
        <div class="card-head">
          <span>本店采购单</span>
        </div>
      </template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="采购单号/供应商"
        :status-options="statusOptions"
        :time-field-options="timeFieldOptions"
        :show-export="true"
        :exporting="exporting"
        @search="handleSearch"
        @reset="handleReset"
        @export="exportCsv"
      />
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="purchases"
        size="small"
        empty-text="暂无采购单"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="poNo" label="采购单号" min-width="190" sortable="custom" />
        <el-table-column prop="supplierName" label="供应商" min-width="150" sortable="custom" />
        <el-table-column prop="totalAmountCents" label="金额" width="140" sortable="custom">
          <template #default="{ row }"><MoneyText :cents="row.totalAmountCents" /></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="120" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="180" sortable="custom" />
      </el-table>
      <div class="table-footer">
        <DocumentCountHint :count="count" :loading="countLoading" @request="loadCount" />
        <DocumentPager
          v-model:page="query.page"
          v-model:size="query.size"
          :has-next="hasNext"
          :loading="loading"
          @change="load"
        />
      </div>
    </el-card>

    <el-drawer v-model="createVisible" title="新建采购入库" size="480px">
      <el-form label-position="top" :model="form" @submit.prevent="submit">
        <el-form-item label="VIN">
          <el-input v-model="form.vin" placeholder="例如 VIN-LYNKCO-03-003" />
        </el-form-item>
        <el-form-item label="车型 SKU">
          <el-select v-model="form.vehicleSkuId" style="width: 100%">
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
    </el-drawer>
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
.head-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
}
.list-card {
  margin-top: var(--space-4);
}
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
</style>
