<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

interface Payable {
  id: string
  payable_no: string
  store_id: string
  supplier_name?: string
  po_no?: string
  receipt_no?: string
  original_amount_cents: string
  adjusted_amount_cents: string
  paid_amount_cents: string
  status: string
  due_date?: string
  paid_at?: string
  closed_at?: string
  created_at: string
  payments?: Array<Record<string, unknown>>
}

const payables = ref<Payable[]>([])
const loading = ref(false)
const selected = ref<Payable | null>(null)
const detailVisible = ref(false)
const payVisible = ref(false)
const form = reactive({ amountCents: 1, voucherNote: '', voucherFileId: '' })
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
    payables.value = await api<Payable[]>(`/api/finance/payables${query ? `?${query}` : ''}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载应付失败')
  } finally {
    loading.value = false
  }
}

async function openDetail(row: Payable) {
  try {
    selected.value = await api<Payable>(`/api/finance/payables/${row.id}`)
    detailVisible.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载详情失败')
  }
}

function openPay(row: Payable) {
  selected.value = row
  form.amountCents = Number(row.adjusted_amount_cents) - Number(row.paid_amount_cents)
  form.voucherNote = ''
  form.voucherFileId = ''
  payVisible.value = true
}

async function submitPayment() {
  if (!selected.value) return
  try {
    await api(`/api/finance/payables/${selected.value.id}/payments`, {
      method: 'POST',
      body: JSON.stringify({
        amountCents: form.amountCents,
        voucherNote: form.voucherNote,
        voucherFileId: form.voucherFileId ? Number(form.voucherFileId) : null,
      }),
    })
    ElMessage.success('付款已登记，已写入资金流水')
    payVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '付款登记失败')
  }
}

function outstanding(row: Payable) {
  return Number(row.adjusted_amount_cents) - Number(row.paid_amount_cents)
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>应付管理</h2>
        <p>配件采购收货生成应付；财务登记对公付款并写入实付流水。</p>
      </div>
      <div class="actions">
        <el-select v-model="filter.timeField" style="width: 130px" @change="load">
          <el-option label="创建时间" value="createdAt" />
          <el-option label="到期日" value="dueDate" />
          <el-option label="付清时间" value="paidAt" />
        </el-select>
        <el-date-picker
          v-model="filter.dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="width: 240px"
          @change="load"
        />
        <el-button @click="load" :loading="loading">刷新</el-button>
      </div>
    </div>
    <el-table v-loading="loading" :data="payables" size="small" empty-text="暂无应付单">
      <el-table-column prop="payable_no" label="应付单号" min-width="190" />
      <el-table-column prop="store_id" label="归属门店" width="100" />
      <el-table-column prop="supplier_name" label="供应商" min-width="160" />
      <el-table-column prop="po_no" label="采购单号" min-width="180" />
      <el-table-column label="应付金额" width="130">
        <template #default="{ row }"><MoneyText :cents="row.adjusted_amount_cents" /></template>
      </el-table-column>
      <el-table-column label="已付" width="120">
        <template #default="{ row }"><MoneyText :cents="row.paid_amount_cents" /></template>
      </el-table-column>
      <el-table-column label="未付" width="120">
        <template #default="{ row }"><MoneyText :cents="outstanding(row)" /></template>
      </el-table-column>
      <el-table-column label="状态" width="130">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="操作" width="190">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button v-if="['UNPAID', 'PARTIAL_PAID'].includes(row.status)" link type="success" @click="openPay(row)">登记付款</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="detailVisible" title="应付详情" width="680px">
      <template v-if="selected">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="应付单号">{{ selected.payable_no }}</el-descriptions-item>
          <el-descriptions-item label="状态"><StatusTag :status="selected.status" /></el-descriptions-item>
          <el-descriptions-item label="供应商">{{ selected.supplier_name }}</el-descriptions-item>
          <el-descriptions-item label="采购单">{{ selected.po_no }}</el-descriptions-item>
          <el-descriptions-item label="收货单">{{ selected.receipt_no }}</el-descriptions-item>
          <el-descriptions-item label="原始应付"><MoneyText :cents="selected.original_amount_cents" /></el-descriptions-item>
          <el-descriptions-item label="退货冲减后"><MoneyText :cents="selected.adjusted_amount_cents" /></el-descriptions-item>
          <el-descriptions-item label="已付"><MoneyText :cents="selected.paid_amount_cents" /></el-descriptions-item>
        </el-descriptions>
        <el-table :data="selected.payments ?? []" size="small" class="dialog-table">
          <el-table-column prop="pay_order_no" label="付款单号" min-width="180" />
          <el-table-column label="金额" width="120">
            <template #default="{ row }"><MoneyText :cents="row.amount_cents" /></template>
          </el-table-column>
          <el-table-column prop="voucher_note" label="回单备注" min-width="160" />
          <el-table-column prop="created_at" label="登记时间" min-width="170" />
        </el-table>
      </template>
    </el-dialog>

    <el-dialog v-model="payVisible" title="登记对公付款" width="480px">
      <el-form label-width="110px">
        <el-form-item label="付款金额"><MoneyInput v-model="form.amountCents" :min="1" /></el-form-item>
        <el-form-item label="回单备注"><el-input v-model="form.voucherNote" /></el-form-item>
        <el-form-item label="回单文件 ID"><el-input v-model="form.voucherFileId" placeholder="可选" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="payVisible = false">取消</el-button>
        <el-button type="primary" @click="submitPayment">确认登记</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.dialog-table {
  margin-top: var(--space-3);
}
</style>
