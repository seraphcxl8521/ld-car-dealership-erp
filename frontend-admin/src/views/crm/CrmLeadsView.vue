<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, downloadCsv } from '../../api/client'
import type { CrmCampaign, CrmChannel, CrmLeadView } from '../../api/types'
import DocumentFilterBar from '../../components/DocumentFilterBar.vue'
import DocumentCountHint from '../../components/DocumentCountHint.vue'
import DocumentPager from '../../components/DocumentPager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { sortDefault, useDocumentQuery, type TableSortChange } from '../../composables/useDocumentQuery'
import { createSummaryMethod } from '../../utils/tableSummary'

interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

const router = useRouter()
const leads = ref<CrmLeadView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const channels = ref<CrmChannel[]>([])
const campaigns = ref<CrmCampaign[]>([])
const loading = ref(false)
const saving = ref(false)
const exporting = ref(false)
const createVisible = ref(false)
const tableRef = ref<{ clearSort: () => void } | null>(null)
const {
  query,
  search,
  reset,
  buildQueryParams,
  buildCountParams,
  setSort,
} = useDocumentQuery({
  defaults: { channelId: '', campaignId: '', ownerUserId: '' },
  defaultTimeField: 'createdAt',
})
const hasNext = computed(() => leads.value.length >= query.size)
const summaryMethod = createSummaryMethod({})
const statusOptions = [
  { label: '新建', value: 'NEW' },
  { label: '跟进中', value: 'FOLLOWING' },
  { label: '已试驾', value: 'TEST_DRIVEN' },
  { label: '已成交', value: 'ORDERED' },
  { label: '已战败', value: 'LOST' },
]
const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '下次跟进', value: 'nextFollowAt' },
  { label: '最近跟进', value: 'lastFollowedAt' },
  { label: '成交转化', value: 'convertedAt' },
]
const form = reactive({
  customerName: '',
  mobile: '',
  channelId: '',
  campaignId: '',
  intentionVehicleSkuId: '',
  intentionLevel: 'B',
  nextFollowAt: '',
})
const activeLead = ref<CrmLeadView | null>(null)
const drawerVisible = ref(false)
const followUpForm = reactive({ followType: 'PHONE', content: '', nextFollowAt: '' })
const revealMobile = ref('')

async function load() {
  loading.value = true
  try {
    const queryString = buildQueryParams().toString()
    const [data, channelList, campaignList] = await Promise.all([
      api<PageResult<CrmLeadView>>(`/api/crm/leads?${queryString}`),
      api<CrmChannel[]>('/api/crm/channels'),
      api<CrmCampaign[]>('/api/crm/campaigns'),
    ])
    leads.value = data.items
    channels.value = channelList
    campaigns.value = campaignList
    if (!form.channelId && channels.value.length) {
      form.channelId = channels.value.find((item) => item.channelLevel === 2)?.id ?? channels.value[0].id
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载线索失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const queryString = buildCountParams().toString()
    const result = await api<PageResult<CrmLeadView>>(`/api/crm/leads?${queryString}`)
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
    await downloadCsv(`/api/crm/leads/export${queryString ? `?${queryString}` : ''}`, 'crm_leads.csv')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

async function createLead() {
  if (!form.customerName.trim() || !form.mobile.trim()) {
    ElMessage.warning('请填写姓名和手机号')
    return
  }
  saving.value = true
  try {
    const created = await api<CrmLeadView>('/api/crm/leads', {
      method: 'POST',
      body: JSON.stringify({
        customerName: form.customerName,
        mobile: form.mobile,
        channelId: form.channelId,
        campaignId: form.campaignId || null,
        intentionVehicleSkuId: form.intentionVehicleSkuId || null,
        intentionLevel: form.intentionLevel,
        nextFollowAt: form.nextFollowAt || null,
      }),
    })
    if (created.duplicates.length > 0) {
      ElMessage.warning(`已建档；发现 ${created.duplicates.length} 条集团撞单提示`)
    } else {
      ElMessage.success(`线索 ${created.lead.leadNo} 已创建`)
    }
    form.customerName = ''
    form.mobile = ''
    createVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建线索失败')
  } finally {
    saving.value = false
  }
}

function openLead(view: CrmLeadView) {
  activeLead.value = view
  drawerVisible.value = true
  revealMobile.value = ''
  followUpForm.content = ''
  followUpForm.followType = 'PHONE'
  followUpForm.nextFollowAt = ''
}

async function refreshActive(leadId: string) {
  const detail = await api<CrmLeadView>(`/api/crm/leads/${leadId}`)
  activeLead.value = detail
  await load()
}

async function addFollowUp() {
  if (!activeLead.value || !followUpForm.content.trim()) {
    ElMessage.warning('请填写跟进内容')
    return
  }
  try {
    await api(`/api/crm/leads/${activeLead.value.lead.id}/follow-ups`, {
      method: 'POST',
      body: JSON.stringify({
        followType: followUpForm.followType,
        content: followUpForm.content,
        nextFollowAt: followUpForm.nextFollowAt || null,
      }),
    })
    ElMessage.success('跟进记录已保存')
    followUpForm.content = ''
    await refreshActive(activeLead.value.lead.id)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存跟进失败')
  }
}

async function advance(status: string) {
  if (!activeLead.value) return
  try {
    await api(`/api/crm/leads/${activeLead.value.lead.id}/status`, {
      method: 'POST',
      body: JSON.stringify({ status }),
    })
    ElMessage.success('线索状态已更新')
    await refreshActive(activeLead.value.lead.id)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '状态更新失败')
  }
}

async function loseLead() {
  if (!activeLead.value) return
  const reason = window.prompt('请输入战败原因')
  if (!reason) return
  try {
    await api(`/api/crm/leads/${activeLead.value.lead.id}/lose`, {
      method: 'POST',
      body: JSON.stringify({ reason }),
    })
    ElMessage.success('线索已标记战败')
    await refreshActive(activeLead.value.lead.id)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '标记失败')
  }
}

async function showMobile() {
  if (!activeLead.value) return
  try {
    const result = await api<{ mobile: string }>(`/api/crm/leads/${activeLead.value.lead.id}/pii`)
    revealMobile.value = result.mobile
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '无权查看明文')
  }
}

function createOrderFromLead() {
  if (!activeLead.value) return
  router.push({
    path: '/sales-orders',
    query: { leadId: activeLead.value.lead.id, customerId: activeLead.value.lead.customerId },
  })
}

onMounted(load)
</script>

<template>
  <div class="document-page">
    <div class="page-head">
      <div>
        <h2>CRM 线索</h2>
        <p>门店线索建档、集团撞单提示、跟进与成交归因。</p>
      </div>
      <div class="actions">
        <el-button type="primary" @click="createVisible = true">新建线索</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card class="table-card">
      <template #header>
        <div class="card-head">
          <span>线索列表</span>
        </div>
      </template>
      <DocumentFilterBar
        v-model:keyword="query.keyword"
        v-model:status="query.status"
        v-model:time-field="query.timeField"
        v-model:date-range="query.dateRange"
        keyword-placeholder="姓名/手机号/编号"
        :status-options="statusOptions"
        :time-field-options="timeFieldOptions"
        :show-export="true"
        :exporting="exporting"
        @search="handleSearch"
        @reset="handleReset"
        @export="exportCsv"
      >
        <template #extra>
          <el-form-item>
            <el-select v-model="query.channelId" clearable placeholder="渠道" style="width: 140px">
              <el-option v-for="c in channels" :key="c.id" :label="c.channelName" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-select v-model="query.campaignId" clearable placeholder="活动" style="width: 160px">
              <el-option v-for="c in campaigns" :key="c.id" :label="c.campaignName" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-input v-model="query.ownerUserId" clearable placeholder="负责人 ID" style="width: 110px" />
          </el-form-item>
        </template>
      </DocumentFilterBar>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="leads"
        size="small"
        empty-text="暂无线索"
        show-summary
        :summary-method="summaryMethod"
        :default-sort="sortDefault(query.sortField, query.sortOrder)"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="lead.leadNo" label="线索编号" min-width="170" sortable="custom" />
        <el-table-column prop="lead.customerName" label="客户" min-width="100" sortable="custom" />
        <el-table-column prop="maskedMobile" label="手机号" min-width="130" sortable="custom" />
        <el-table-column prop="lead.isGroupDuplicate" label="撞单" width="100" sortable="custom">
          <template #default="{ row }">
            <el-tag v-if="row.lead.isGroupDuplicate" type="warning" effect="light">撞单提示</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="lead.intentionLevel" label="意向" width="70" sortable="custom" />
        <el-table-column prop="lead.status" label="状态" width="100" sortable="custom">
          <template #default="{ row }"><StatusTag :status="row.lead.status" /></template>
        </el-table-column>
        <el-table-column prop="lead.nextFollowAt" label="下次跟进" min-width="160" sortable="custom" />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button link type="primary" @click="openLead(row)">详情</el-button>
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

    <el-drawer v-model="createVisible" :size="480" title="新建线索">
      <el-form label-width="86px" @submit.prevent="createLead">
        <el-form-item label="姓名">
          <el-input v-model="form.customerName" placeholder="客户姓名" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="form.mobile" placeholder="11 位手机号" />
        </el-form-item>
        <el-form-item label="渠道">
          <el-select v-model="form.channelId" style="width: 100%">
            <el-option v-for="c in channels" :key="c.id" :label="c.channelName" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="活动">
          <el-select v-model="form.campaignId" clearable placeholder="可选" style="width: 100%">
            <el-option v-for="c in campaigns" :key="c.id" :label="c.campaignName" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="意向车型 ID">
          <el-input v-model="form.intentionVehicleSkuId" placeholder="可选" />
        </el-form-item>
        <el-form-item label="意向级别">
          <el-select v-model="form.intentionLevel" style="width: 120px">
            <el-option label="H" value="H" />
            <el-option label="A" value="A" />
            <el-option label="B" value="B" />
            <el-option label="C" value="C" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!form.channelId" @click="createLead">
          创建线索
        </el-button>
      </template>
    </el-drawer>

    <el-drawer v-model="drawerVisible" title="线索详情" direction="rtl" size="33%" class="detail-drawer">
      <template v-if="activeLead">
        <el-descriptions :column="1" border size="small" class="detail-descriptions">
          <el-descriptions-item label="线索编号">{{ activeLead.lead.leadNo }}</el-descriptions-item>
          <el-descriptions-item label="客户">{{ activeLead.lead.customerName }}</el-descriptions-item>
          <el-descriptions-item label="手机号">
            {{ revealMobile || activeLead.maskedMobile }}
            <el-button link type="primary" @click="showMobile">查看明文</el-button>
          </el-descriptions-item>
          <el-descriptions-item label="状态"><StatusTag :status="activeLead.lead.status" /></el-descriptions-item>
          <el-descriptions-item label="撞单提示">
            <div v-if="activeLead.duplicates.length">
              <div v-for="(dup, idx) in activeLead.duplicates" :key="idx">
                {{ dup.kind }} · 门店 {{ dup.storeId }} · 负责人 {{ dup.ownerUserId }} · {{ dup.maskedMobile }}
              </div>
            </div>
            <span v-else>无</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="action-row">
          <el-button v-if="activeLead.lead.status === 'NEW'" @click="advance('FOLLOWING')">开始跟进</el-button>
          <el-button v-if="['NEW', 'FOLLOWING'].includes(activeLead.lead.status)" @click="advance('TEST_DRIVEN')">
            标记已试驾
          </el-button>
          <el-button
            v-if="['NEW', 'FOLLOWING', 'TEST_DRIVEN'].includes(activeLead.lead.status)"
            type="primary"
            @click="createOrderFromLead"
          >
            转销售订单
          </el-button>
          <el-button
            v-if="['NEW', 'FOLLOWING', 'TEST_DRIVEN'].includes(activeLead.lead.status)"
            type="danger"
            plain
            @click="loseLead"
          >
            标记战败
          </el-button>
        </div>

        <h4>登记跟进</h4>
        <el-form label-width="76px" @submit.prevent="addFollowUp">
          <el-form-item label="方式">
            <el-select v-model="followUpForm.followType" style="width: 150px">
              <el-option label="电话" value="PHONE" />
              <el-option label="企业微信" value="WECOM" />
              <el-option label="到店" value="VISIT" />
              <el-option label="试驾" value="TEST_DRIVE" />
            </el-select>
          </el-form-item>
          <el-form-item label="内容">
            <el-input v-model="followUpForm.content" type="textarea" :rows="2" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="addFollowUp">保存跟进</el-button>
          </el-form-item>
        </el-form>

        <h4>跟进记录</h4>
        <el-timeline v-if="activeLead.followUps.length">
          <el-timeline-item
            v-for="item in activeLead.followUps"
            :key="item.id"
            :timestamp="item.createdAt"
          >
            {{ item.followType }}：{{ item.content }}
          </el-timeline-item>
        </el-timeline>
        <p v-else class="muted">暂无跟进记录</p>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.actions { display: flex; gap: var(--space-2); }
.action-row { display: flex; flex-wrap: wrap; gap: var(--space-2); margin: var(--space-4) 0; }
.muted { color: var(--color-text-secondary); font-size: var(--font-size-sm); }
h4 { margin: var(--space-4) 0 var(--space-2); color: var(--color-text-primary); }
</style>
