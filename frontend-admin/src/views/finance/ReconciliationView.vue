<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import { useSessionStore } from '../../stores/session'
import type { ReconciliationBatch, ReconciliationDiff } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { createSummaryMethod } from '../../utils/tableSummary'

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

const batches = ref<ReconciliationBatch[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const loading = ref(false)
const exporting = ref(false)
const exportingBatches = ref(false)
const creating = ref(false)
const session = useSessionStore()
const tableRef = ref<{ clearSort: () => void } | null>(null)
const { query, search, reset, buildQueryParams, buildCountParams, setSort } = useDocumentQuery({
  defaults: { billDate: '', month: '' },
  defaultTimeField: 'billDate',
})
const hasNext = computed(() => batches.value.length >= query.size)
const summaryMethod = createSummaryMethod({
  countProps: ['batch.localCount', 'batch.channelCount', 'batch.diffCount'],
})
const statusOptions = [
  { label: '对账一致', value: 'MATCHED' },
  { label: '有差异', value: 'HAS_DIFF' },
  { label: '已核销', value: 'RESOLVED' },
]
const timeFieldOptions = [
  { label: '账单日期', value: 'billDate' },
  { label: '创建时间', value: 'createdAt' },
]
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
    const data = await api<PageResult<ReconciliationBatch>>(
      `/api/finance/reconciliation-batches?${buildQueryParams().toString()}`,
    )
    batches.value = data.items
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载对账批次失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await api<PageResult<ReconciliationBatch>>(
      `/api/finance/reconciliation-batches?${buildCountParams().toString()}`,
    )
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

async function exportBatches() {
  exportingBatches.value = true
  try {
    const queryString = buildQueryParams({ includePaging: false }).toString()
    await downloadCsv(
      `/api/finance/reconciliation-batches/export${queryString ? `?${queryString}` : ''}`,
      'finance_reconciliation_batches.csv',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exportingBatches.value = false
  }
}

async function createBatch() {
  creating.value = true
  try {
    const channelBills = form.channelPayOrderNo.trim()
      ? [
          {
            payOrderNo: form.channelPayOrderNo.trim(),
            extTradeNo: 'EXT-DEMO',
            amountCents: form.channelAmountCents,
          },
        ]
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
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>日终对账与凭证导出</h2>
        <p>生成日终对账批次、识别长短款差异并核销，导出金蝶 / 用友凭证底稿 CSV。</p>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-card>
      <template #header>
        <div class="card-head">
          <span>生成日终对账批次</span>
          <el-button type="primary" :loading="creating" @click="createBatch">生成对账批次</el-button>
        </div>
      </template>
      <el-form :inline="true" :model="form" @submit.prevent="createBatch">
        <el-form-item label="账单日期">
          <el-input v-model="form.billDate" style="width: 140px" />
        </el-form-item>
        <el-form-item label="支付渠道">
          <el-select v-model="form.payChannel" style="width: 180px">
            <el-option label="银行转账" value="BANK_TRANSFER" />
            <el-option label="POS" value="POS" />
            <el-option label="微信聚合" value="AGG_WECHAT" />
            <el-option label="支付宝聚合" value="AGG_ALIPAY" />
          </el-select>
        </el-form-item>
        <el-form-item label="通道单号">
          <el-input
            v-model="form.channelPayOrderNo"
            placeholder="可选：通道侧支付单号"
            style="width: 220px"
          />
        </el-form-item>
        <el-form-item label="通道金额">
          <MoneyInput v-model="form.channelAmountCents" :min="0" />
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="section">
      <template #header>凭证底稿导出</template>
      <el-form :inline="true" :model="form" @submit.prevent="exportVouchers">
        <el-form-item label="账期">
          <el-input v-model="form.exportPeriod" style="width: 120px" />
        </el-form-item>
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

    <el-card class="section table-card">
      <template #header>对账批次与差异</template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        :status-options="statusOptions"
        :time-field-options="timeFieldOptions"
        :show-export="true"
        :exporting="exportingBatches"
        @search="handleSearch"
        @reset="handleReset"
        @export="exportBatches"
      >
        <template #extra>
          <el-form-item>
            <el-input
              v-model="query.billDate"
              clearable
              placeholder="账单日期 YYYY-MM-DD"
              style="width: 170px"
            />
          </el-form-item>
          <el-form-item>
            <el-input
              v-model="query.month"
              clearable
              placeholder="月份 YYYY-MM"
              style="width: 130px"
            />
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="batches"
        size="small"
        empty-text="暂无对账批次"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column type="expand">
          <template #default="{ row }">
            <el-table :data="row.diffs" size="small" empty-text="该批次无差异">
              <el-table-column prop="diffType" label="差异类型" width="160" sortable />
              <el-table-column prop="payOrderNo" label="支付单号" min-width="180" sortable />
              <el-table-column prop="channelAmountCents" label="通道金额" width="120" sortable>
                <template #default="{ row: diff }">
                  <MoneyText :cents="diff.channelAmountCents" />
                </template>
              </el-table-column>
              <el-table-column prop="localAmountCents" label="本地金额" width="120" sortable>
                <template #default="{ row: diff }">
                  <MoneyText :cents="diff.localAmountCents" />
                </template>
              </el-table-column>
              <el-table-column prop="handleStatus" label="处理状态" width="110" sortable>
                <template #default="{ row: diff }">
                  <StatusTag :status="diff.handleStatus" />
                </template>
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
        <el-table-column prop="batch.batchNo" label="批次号" min-width="180" sortable="custom" />
        <el-table-column prop="batch.billDate" label="账单日期" width="120" sortable="custom" />
        <el-table-column prop="batch.payChannel" label="渠道" width="150" sortable="custom" />
        <el-table-column prop="batch.localCount" label="本地笔数" width="90" sortable="custom" />
        <el-table-column prop="batch.channelCount" label="通道笔数" width="90" sortable="custom" />
        <el-table-column prop="batch.diffCount" label="差异笔数" width="90" sortable="custom" />
        <el-table-column prop="batch.status" label="状态" width="130" sortable="custom">
          <template #default="{ row }">
            <StatusTag :status="row.batch.status" />
          </template>
        </el-table-column>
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
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
}
</style>
