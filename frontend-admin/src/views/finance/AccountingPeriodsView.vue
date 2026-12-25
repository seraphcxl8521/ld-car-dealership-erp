<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { AccountingPeriod } from '../../api/types'
import StatusTag from '../../components/StatusTag.vue'

const periods = ref<AccountingPeriod[]>([])
const loading = ref(false)
const acting = ref<string | null>(null)
const form = reactive({ periodMonth: '', reopenReason: '' })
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
    periods.value = await api<AccountingPeriod[]>(
      `/api/finance/accounting-periods${query ? `?${query}` : ''}`,
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载账期失败')
  } finally {
    loading.value = false
  }
}

async function closePeriod(period: AccountingPeriod) {
  acting.value = period.id
  try {
    await api(`/api/finance/accounting-periods/${period.periodMonth}/close`, { method: 'POST' })
    ElMessage.success(`${period.periodMonth} 已关账`)
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '关账失败')
  } finally {
    acting.value = null
  }
}

async function reopenPeriod(period: AccountingPeriod) {
  const reason = window.prompt('请输入反关账原因', form.reopenReason || '账务调整')
  if (!reason?.trim()) return
  acting.value = period.id
  try {
    await api(`/api/finance/accounting-periods/${period.periodMonth}/reopen`, {
      method: 'POST',
      body: JSON.stringify({ reason: reason.trim() }),
    })
    ElMessage.success('反关账审批已提交')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '反关账申请失败')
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
        <h2>会计账期管理</h2>
        <p>存在待出纳复核或 OPEN 对账差异时禁止关账；历史账期反关账需集团财务审批。</p>
      </div>
      <div class="actions">
        <el-select v-model="filter.timeField" style="width: 130px" @change="load">
          <el-option label="创建时间" value="createdAt" />
          <el-option label="关账时间" value="closedAt" />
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
    <el-table v-loading="loading" :data="periods" size="small" empty-text="暂无账期">
      <el-table-column prop="storeId" label="门店" width="100" />
      <el-table-column prop="periodMonth" label="账期" width="120" />
      <el-table-column label="状态" width="130">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column prop="closedAt" label="关账时间" min-width="180" />
      <el-table-column prop="reopenReason" label="反关账原因" min-width="180" />
      <el-table-column label="操作" width="200">
        <template #default="{ row }">
          <el-button
            v-if="['OPEN', 'REOPENED'].includes(row.status)"
            link
            type="primary"
            :loading="acting === row.id"
            @click="closePeriod(row)"
          >
            关账
          </el-button>
          <el-button
            v-if="row.status === 'CLOSED'"
            link
            type="warning"
            :loading="acting === row.id"
            @click="reopenPeriod(row)"
          >
            申请反关账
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
