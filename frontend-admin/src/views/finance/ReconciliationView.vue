<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { useSessionStore } from '../../stores/session'
import type { ReconciliationBatch, ReconciliationDiff } from '../../api/types'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'

const batches = ref<ReconciliationBatch[]>([])
const loading = ref(false)
const creating = ref(false)
const exporting = ref(false)
const session = useSessionStore()
const filter = reactive({ timeField: 'billDate', dateRange: [] as string[] })
const form = reactive({
  billDate: new Date().toISOString().slice(0, 10),
  payChannel: 'BANK_TRANSFER',
  channelPayOrderNo: '',
  channelAmountCents: 0,
  exportPeriod: new Date().toISOString().slice(0, 7),
  template: 'KINGDEE',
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
    batches.value = await api<ReconciliationBatch[]>(
      `/api/finance/reconciliation-batches${query ? `?${query}` : ''}`,
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载对账批次失败')
  } finally {
    loading.value = false
  }
}

async function createBatch() {
  creating.value = true
  try {
    const channelBills = form.channelPayOrderNo.trim()
      ? [{ payOrderNo: form.channelPayOrderNo.trim(), extTradeNo: 'EXT-DEMO', amountCents: form.channelAmountCents }]
      : []
    await api('/api/finance/reconciliation-batches', {
      method: 'POST',
      body: JSON.stringify({
        billDate: form.billDate,
        payChannel: form.payChannel,
        channelBills,
      }),
    })
    ElMessage.success('日终对账批次已生成')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '对账批次生成失败')
  } finally {
    creating.value = false
  }
}

async function resolveDiff(diff: ReconciliationDiff, action: string) {
  try {
    await api(`/api/finance/reconciliation-diffs/${diff.id}/resolve`, {
      method: 'POST',
      body: JSON.stringify({ action, remark: `前端核销 ${action}` }),
    })
    ElMessage.success('对账差异已处理')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '差异处理失败')
  }
}

function downloadBlob(content: BlobPart, filename: string) {
  const url = URL.createObjectURL(new Blob([content], { type: 'text/csv;charset=utf-8' }))
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.click()
  URL.revokeObjectURL(url)
}

async function exportVouchers() {
  exporting.value = true
  try {
    const response = await fetch(
      `/api/finance/exports/vouchers?period=${encodeURIComponent(form.exportPeriod)}&template=${encodeURIComponent(form.template)}`,
      {
        headers: {
          Authorization: `Bearer ${session.token}`,
          'X-Store-Id': String(session.user?.storeId ?? '1101'),
        },
      },
    )
    if (!response.ok) {
      throw new Error(`导出失败（HTTP ${response.status}）`)
    }
    const text = await response.text()
    downloadBlob(text, `vouchers-${form.exportPeriod}-${form.template}.csv`)
    ElMessage.success('凭证底稿已导出并写入敏感读审计')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '凭证导出失败')
  } finally {
    exporting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>日终对账与凭证导出</h2>
        <p>生成日终对账批次、识别长短款差异并核销，导出金蝶 / 用友凭证底稿 CSV。</p>
      </div>
      <el-button @click="load" :loading="loading">刷新</el-button>
    </div>

    <el-card>
      <template #header>生成日终对账批次</template>
      <el-form :inline="true" :model="form" @submit.prevent="createBatch">
        <el-form-item label="账单日期"><el-input v-model="form.billDate" style="width: 140px" /></el-form-item>
        <el-form-item label="支付渠道">
          <el-select v-model="form.payChannel" style="width: 180px">
            <el-option label="银行转账" value="BANK_TRANSFER" />
            <el-option label="POS" value="POS" />
            <el-option label="微信聚合" value="AGG_WECHAT" />
            <el-option label="支付宝聚合" value="AGG_ALIPAY" />
          </el-select>
        </el-form-item>
        <el-form-item label="通道单号"><el-input v-model="form.channelPayOrderNo" placeholder="可选：通道侧支付单号" style="width: 220px" /></el-form-item>
        <el-form-item label="通道金额"><MoneyInput v-model="form.channelAmountCents" :min="0" /></el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="creating" @click="createBatch">生成对账批次</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="section">
      <template #header>凭证底稿导出</template>
      <el-form :inline="true" :model="form" @submit.prevent="exportVouchers">
        <el-form-item label="账期"><el-input v-model="form.exportPeriod" style="width: 120px" /></el-form-item>
        <el-form-item label="模板">
          <el-select v-model="form.template" style="width: 140px">
            <el-option label="金蝶 KINGDEE" value="KINGDEE" />
            <el-option label="用友 YONYOU" value="YONYOU" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="exporting" @click="exportVouchers">导出凭证 CSV</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="card-head">
          <span>对账批次与差异</span>
          <div class="filter-row">
            <el-select v-model="filter.timeField" style="width: 130px" @change="load">
              <el-option label="账单日期" value="billDate" />
              <el-option label="创建时间" value="createdAt" />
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
            <el-button @click="load">筛选</el-button>
          </div>
        </div>
      </template>
      <el-table v-loading="loading" :data="batches" size="small" empty-text="暂无对账批次">
        <el-table-column type="expand">
          <template #default="{ row }">
            <el-table :data="row.diffs" size="small" empty-text="该批次无差异">
              <el-table-column prop="diffType" label="差异类型" width="160" />
              <el-table-column prop="payOrderNo" label="支付单号" min-width="180" />
              <el-table-column label="通道金额" width="120">
                <template #default="{ row: diff }"><MoneyText :cents="diff.channelAmountCents" /></template>
              </el-table-column>
              <el-table-column label="本地金额" width="120">
                <template #default="{ row: diff }"><MoneyText :cents="diff.localAmountCents" /></template>
              </el-table-column>
              <el-table-column label="处理状态" width="110">
                <template #default="{ row: diff }"><StatusTag :status="diff.handleStatus" /></template>
              </el-table-column>
              <el-table-column label="操作" min-width="180">
                <template #default="{ row: diff }">
                  <template v-if="diff.handleStatus === 'OPEN'">
                    <el-button
                      v-if="diff.diffType === 'CHANNEL_ONLY'"
                      link
                      type="primary"
                      @click="resolveDiff(diff, 'SUPPLEMENT')"
                    >
                      长款补单
                    </el-button>
                    <el-button link type="success" @click="resolveDiff(diff, 'RESOLVE')">核销</el-button>
                    <el-button link type="danger" @click="resolveDiff(diff, 'CLOSE')">关闭</el-button>
                  </template>
                </template>
              </el-table-column>
            </el-table>
          </template>
        </el-table-column>
        <el-table-column prop="batch.batchNo" label="批次号" min-width="180" />
        <el-table-column prop="batch.billDate" label="账单日期" width="120" />
        <el-table-column prop="batch.payChannel" label="渠道" width="150" />
        <el-table-column prop="batch.localCount" label="本地笔数" width="90" />
        <el-table-column prop="batch.channelCount" label="通道笔数" width="90" />
        <el-table-column prop="batch.diffCount" label="差异笔数" width="90" />
        <el-table-column label="状态" width="130">
          <template #default="{ row }"><StatusTag :status="row.batch.status" /></template>
        </el-table-column>
      </el-table>
    </el-card>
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
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.filter-row { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
</style>
