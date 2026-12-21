<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

interface CatalogData {
  vehicleSkus: Array<Record<string, unknown>>
  partSkus: Array<Record<string, unknown>>
  storePrices: Array<Record<string, unknown>>
}

const catalog = ref<CatalogData>({ vehicleSkus: [], partSkus: [], storePrices: [] })
const stores = ref<Array<Record<string, unknown>>>([])
const loading = ref(false)
const saving = ref(false)
const dialog = ref(false)
const form = reactive({
  storeId: '1101',
  skuType: 'VEHICLE_SKU',
  skuId: '',
  storeRetailPriceCents: 0,
  status: 'ACTIVE',
})

async function load() {
  loading.value = true
  try {
    ;[catalog.value, stores.value] = await Promise.all([
      api<CatalogData>('/api/master/catalog'),
      api<Array<Record<string, unknown>>>('/api/iam/stores').catch(() => []),
    ])
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载目录失败')
  } finally {
    loading.value = false
  }
}

async function updateVehicleStatus(id: string, status: string) {
  try {
    await api(`/api/master/vehicle-skus/${id}/status`, {
      method: 'POST',
      body: JSON.stringify({ status }),
    })
    ElMessage.success('车型 SKU 状态已更新')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '车型状态更新失败')
  }
}

async function updatePartStatus(id: string, status: string) {
  try {
    await api(`/api/master/part-skus/${id}/status`, {
      method: 'POST',
      body: JSON.stringify({ status }),
    })
    ElMessage.success('配件 SKU 状态已更新')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '配件状态更新失败')
  }
}

function openPrice(row?: Record<string, unknown>, skuType = 'VEHICLE_SKU') {
  form.storeId = String(row?.store_id ?? stores.value[0]?.id ?? '1101')
  form.skuType = String(row?.sku_type ?? skuType)
  form.skuId = String(row?.sku_id ?? '')
  form.storeRetailPriceCents = Number(row?.store_retail_price_cents ?? 0)
  form.status = String(row?.status ?? 'ACTIVE')
  dialog.value = true
}

async function savePrice() {
  saving.value = true
  try {
    await api('/api/master/store-sku-prices', {
      method: 'PUT',
      body: JSON.stringify({
        storeId: Number(form.storeId),
        skuType: form.skuType,
        skuId: Number(form.skuId),
        storeRetailPriceCents: form.storeRetailPriceCents,
        status: form.status,
      }),
    })
    ElMessage.success('门店限价已保存')
    dialog.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存门店限价失败')
  } finally {
    saving.value = false
  }
}

async function deletePrice(id: string) {
  try {
    await api(`/api/master/store-sku-prices/${id}`, { method: 'DELETE' })
    ElMessage.success('门店限价已删除')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除门店限价失败')
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>目录上下架与门店限价</h2>
        <p>在库车或未结单据引用时禁止下架；门店自主定价必须在集团限价区间内。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>

    <el-card>
      <template #header>整车 SKU</template>
      <el-table v-loading="loading" :data="catalog.vehicleSkus" size="small">
        <el-table-column prop="skuCode" label="SKU 编码" min-width="160" />
        <el-table-column prop="skuName" label="车型" min-width="220" />
        <el-table-column label="指导价" width="130">
          <template #default="{ row }"><MoneyText :cents="row.msrpCents" /></template>
        </el-table-column>
        <el-table-column label="限价区间" min-width="190">
          <template #default="{ row }">
            <MoneyText :cents="row.minRetailPriceCents" /> ~ <MoneyText :cents="row.maxRetailPriceCents" />
          </template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="260">
          <template #default="{ row }">
            <el-button link type="primary" @click="openPrice(undefined, 'VEHICLE_SKU')">配置限价</el-button>
            <el-button
              v-if="row.status !== 'INACTIVE'"
              link
              type="danger"
              @click="updateVehicleStatus(String(row.id), 'INACTIVE')"
            >
              下架
            </el-button>
            <el-button
              v-if="row.status !== 'ACTIVE'"
              link
              type="success"
              @click="updateVehicleStatus(String(row.id), 'ACTIVE')"
            >
              上架
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>配件 SKU</template>
      <el-table :data="catalog.partSkus" size="small">
        <el-table-column prop="sku_code" label="SKU 编码" min-width="160" />
        <el-table-column prop="sku_name" label="配件名称" min-width="200" />
        <el-table-column label="建议零售价" width="130">
          <template #default="{ row }"><MoneyText :cents="row.retail_price_cents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="240">
          <template #default="{ row }">
            <el-button
              v-if="row.status !== 'INACTIVE'"
              link
              type="danger"
              @click="updatePartStatus(String(row.id), 'INACTIVE')"
            >
              下架
            </el-button>
            <el-button
              v-if="row.status !== 'ACTIVE'"
              link
              type="success"
              @click="updatePartStatus(String(row.id), 'ACTIVE')"
            >
              上架
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>门店限价配置</template>
      <el-table :data="catalog.storePrices" size="small" empty-text="暂无门店限价">
        <el-table-column prop="store_id" label="门店" width="100" />
        <el-table-column prop="sku_type" label="SKU 类型" width="140" />
        <el-table-column prop="sku_id" label="SKU ID" min-width="170" />
        <el-table-column label="门店零售价" width="140">
          <template #default="{ row }"><MoneyText :cents="row.store_retail_price_cents" /></template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="操作" width="180">
          <template #default="{ row }">
            <el-button link type="primary" @click="openPrice(row)">编辑</el-button>
            <el-button link type="danger" @click="deletePrice(String(row.id))">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialog" title="配置门店限价" width="480px">
      <el-form label-width="120px">
        <el-form-item label="门店">
          <el-select v-model="form.storeId" style="width: 200px">
            <el-option label="门店 1101" value="1101" />
            <el-option label="门店 1102" value="1102" />
            <el-option label="门店 1103" value="1103" />
          </el-select>
        </el-form-item>
        <el-form-item label="SKU 类型">
          <el-select v-model="form.skuType" style="width: 200px">
            <el-option label="整车 SKU" value="VEHICLE_SKU" />
            <el-option label="配件 SKU" value="PART_SKU" />
          </el-select>
        </el-form-item>
        <el-form-item label="SKU ID"><el-input v-model="form.skuId" /></el-form-item>
        <el-form-item label="门店零售价">
          <MoneyInput v-model="form.storeRetailPriceCents" :min="1" :step="10000" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width: 200px">
            <el-option label="生效" value="ACTIVE" />
            <el-option label="停用" value="INACTIVE" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePrice">保存限价</el-button>
      </template>
    </el-dialog>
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
</style>
