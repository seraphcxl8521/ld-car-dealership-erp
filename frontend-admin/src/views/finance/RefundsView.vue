<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { RefundOrder } from '../../api/types'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const refunds = ref<RefundOrder[]>([])
const loading = ref(false)
const acting = ref<string | null>(null)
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
    refunds.value = await api<RefundOrder[]>(`/api/finance/refunds${query ? `?${query}` : ''}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载退款单失败')
  } finally {
    loading.value = false
  }
}

async function disburse(row: RefundOrder) {
  const extRefundNo = window.prompt('请输入退款流水号（可选）', '') || undefined
  acting.value = row.id
  try {
    await api(`/api/finance/refunds/${row.id}/disburse`, {
      method: 'POST',
      body: JSON.stringify({ extRefundNo }),
    })
    ElMessage.success('退款已放款，VIN 锁与销售订单将同步更新')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '退款放款失败')
  } finally {
    acting.value = null
  }
}

async function review(row: RefundOrder, approve: boolean) {
  acting.value = row.id
  try {
    await api(`/api/finance/refunds/${row.id}/review`, {
      method: 'POST',
      body: JSON.stringify({ approve, reason: approve ? undefined : '复核驳回' }),
    })
    ElMessage.success(approve ? '退款复核已通过' : '退款复核已驳回')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '退款复核失败')
  } finally {
    acting.value = null
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>退款单复核与放款</h2>
        <p>新车退订与售后反结算共用统一退款单；出纳放款后写入 OUT 流水并通知业务域回写。</p>
      </div>
      <div class="actions">
        <el-select v-model="filter.timeField" style="width: 130px" @change="load">
          <el-option label="创建时间" value="createdAt" />
          <el-option label="退款完成时间" value="refundedAt" />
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
    <el-table v-loading="loading" :data="refunds" size="small" empty-text="暂无退款单">
      <el-table-column prop="refundNo" label="退款单号" min-width="180" />
      <el-table-column prop="bizType" label="业务类型" width="130" />
      <el-table-column prop="bizId" label="业务单据 ID" min-width="170" />
      <el-table-column label="实退金额" width="130">
        <template #default="{ row }"><MoneyText :cents="row.refundCents" /></template>
      </el-table-column>
      <el-table-column label="违约金" width="120">
        <template #default="{ row }"><MoneyText :cents="row.penaltyCents" /></template>
      </el-table-column>
      <el-table-column prop="reason" label="原因" min-width="180" />
      <el-table-column label="状态" width="130">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="操作" min-width="220">
        <template #default="{ row }">
          <el-button
            v-if="row.status === 'PENDING_APPROVAL' && !row.approvalInstanceId"
            link
            type="success"
            :loading="acting === row.id"
            @click="review(row, true)"
          >
            复核通过
          </el-button>
          <el-button
            v-if="row.status === 'PENDING_APPROVAL' && !row.approvalInstanceId"
            link
            type="danger"
            :loading="acting === row.id"
            @click="review(row, false)"
          >
            驳回
          </el-button>
          <el-button
            v-if="row.status === 'APPROVED'"
            link
            type="primary"
            :loading="acting === row.id"
            @click="disburse(row)"
          >
            确认退款放款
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
.actions { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
</style>
