<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { PaymentOrder } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const queue = ref<PaymentOrder[]>([])
const loading = ref(false)
const confirming = ref<string | null>(null)
const rejecting = ref<string | null>(null)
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
    queue.value = await api<PaymentOrder[]>(`/api/finance/cashier-queue${query ? `?${query}` : ''}`)
  } catch (error) {
    queue.value = []
    ElMessage.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function confirm(row: PaymentOrder) {
  confirming.value = row.id
  try {
    await api<PaymentOrder>(`/api/finance/payments/${row.id}/confirm`, { method: 'POST' })
    ElMessage.success('已确认到账，销售订单将推进为已结清')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '复核失败')
  } finally {
    confirming.value = null
  }
}

async function reject(row: PaymentOrder) {
  const reason = window.prompt('请输入驳回原因', '回单信息不完整')
  if (!reason || !reason.trim()) return
  rejecting.value = row.id
  try {
    await api<PaymentOrder>(`/api/finance/payments/${row.id}/reject`, {
      method: 'POST',
      body: JSON.stringify({ reason: reason.trim() }),
    })
    ElMessage.success('已驳回该线下收款单')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '驳回失败')
  } finally {
    rejecting.value = null
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>出纳复核</h2>
        <p>线下公户转账只有出纳确认后，才写入实收流水并推进销售订单。</p>
      </div>
      <div class="actions">
        <el-select v-model="filter.timeField" style="width: 130px" @change="load">
          <el-option label="创建时间" value="createdAt" />
          <el-option label="复核时间" value="confirmedAt" />
          <el-option label="支付成功时间" value="paidAt" />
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
        <el-button @click="load" :loading="loading">刷新队列</el-button>
      </div>
    </div>
    <el-table v-loading="loading" :data="queue" empty-text="当前没有待复核收款单">
      <el-table-column prop="payOrderNo" label="收款单号" min-width="200" />
      <el-table-column prop="bizId" label="订单 ID" min-width="170" />
      <el-table-column prop="payChannel" label="渠道" width="130" />
      <el-table-column label="金额" width="140">
        <template #default="{ row }"><MoneyText :cents="row.amountCents" /></template>
      </el-table-column>
      <el-table-column label="状态" width="150">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column prop="voucherNote" label="回单说明" min-width="200" />
      <el-table-column label="操作" width="190">
        <template #default="{ row }">
          <el-button
            type="primary"
            size="small"
            :loading="confirming === row.id"
            @click="confirm(row)"
          >
            确认到账
          </el-button>
          <el-button
            type="danger"
            plain
            size="small"
            :loading="rejecting === row.id"
            @click="reject(row)"
          >
            驳回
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
.actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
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
