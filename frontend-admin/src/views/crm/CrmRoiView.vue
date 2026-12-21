<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { CrmCampaign, CrmChannel, CrmRoiRow } from '../../api/types'
import MoneyInput from '../../components/MoneyInput.vue'
import MoneyText from '../../components/MoneyText.vue'
import { formatConversionRate } from '../../utils/crm'

const rows = ref<CrmRoiRow[]>([])
const channels = ref<CrmChannel[]>([])
const campaigns = ref<CrmCampaign[]>([])
const loading = ref(false)
const filter = reactive({ channelId: '', campaignId: '' })
const channelVisible = ref(false)
const campaignVisible = ref(false)
const channelForm = reactive({
  parentId: '0',
  channelLevel: 1,
  channelCode: '',
  channelName: '',
  channelType: 'ONLINE_MEDIA',
})
const campaignForm = reactive({
  campaignCode: '',
  campaignName: '',
  channelId: '',
  budgetCents: 0,
  actualCostCents: 0,
})

async function load() {
  loading.value = true
  try {
    const params = new URLSearchParams()
    if (filter.channelId) params.set('channelId', filter.channelId)
    if (filter.campaignId) params.set('campaignId', filter.campaignId)
    const query = params.toString()
    ;[rows.value, channels.value, campaigns.value] = await Promise.all([
      api<CrmRoiRow[]>(`/api/crm/roi${query ? `?${query}` : ''}`),
      api<CrmChannel[]>('/api/crm/channels'),
      api<CrmCampaign[]>('/api/crm/campaigns'),
    ])
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载 ROI 失败')
  } finally {
    loading.value = false
  }
}

async function createChannel() {
  if (!channelForm.channelCode.trim() || !channelForm.channelName.trim()) {
    ElMessage.warning('请填写渠道编码和名称')
    return
  }
  try {
    await api('/api/crm/channels', {
      method: 'POST',
      body: JSON.stringify({
        parentId: channelForm.parentId,
        channelLevel: channelForm.channelLevel,
        channelCode: channelForm.channelCode,
        channelName: channelForm.channelName,
        channelType: channelForm.channelType,
      }),
    })
    ElMessage.success('渠道已创建')
    channelVisible.value = false
    channelForm.channelCode = ''
    channelForm.channelName = ''
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建渠道失败')
  }
}

async function createCampaign() {
  if (!campaignForm.campaignCode.trim() || !campaignForm.campaignName.trim() || !campaignForm.channelId) {
    ElMessage.warning('请填写活动编码、名称和渠道')
    return
  }
  try {
    await api('/api/crm/campaigns', {
      method: 'POST',
      body: JSON.stringify({
        campaignCode: campaignForm.campaignCode,
        campaignName: campaignForm.campaignName,
        channelId: campaignForm.channelId,
        budgetCents: campaignForm.budgetCents,
        actualCostCents: campaignForm.actualCostCents,
      }),
    })
    ElMessage.success('活动已创建')
    campaignVisible.value = false
    campaignForm.campaignCode = ''
    campaignForm.campaignName = ''
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建活动失败')
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>CRM 渠道 ROI</h2>
        <p>按渠道/活动统计线索、试驾、成交、CPL 与 CAC。</p>
      </div>
      <div class="actions">
        <el-button @click="channelVisible = true">新增渠道</el-button>
        <el-button @click="campaignVisible = true">新增活动</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card>
      <template #header>
        <div class="card-head">
          <span>ROI 汇总</span>
          <el-form :inline="true" class="filter-form" @submit.prevent="load">
            <el-form-item>
              <el-select v-model="filter.channelId" clearable placeholder="渠道" style="width: 150px">
                <el-option v-for="c in channels" :key="c.id" :label="c.channelName" :value="c.id" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-select v-model="filter.campaignId" clearable placeholder="活动" style="width: 190px">
                <el-option v-for="c in campaigns" :key="c.id" :label="c.campaignName" :value="c.id" />
              </el-select>
            </el-form-item>
            <el-form-item><el-button @click="load">筛选</el-button></el-form-item>
          </el-form>
        </div>
      </template>
      <el-table v-loading="loading" :data="rows" size="small" empty-text="暂无 ROI 数据">
        <el-table-column prop="name" label="渠道/活动" min-width="180" />
        <el-table-column prop="leadCount" label="线索数" width="90" />
        <el-table-column prop="testDriveCount" label="试驾数" width="90" />
        <el-table-column prop="orderCount" label="成交数" width="90" />
        <el-table-column label="成交率" width="100">
          <template #default="{ row }">{{ formatConversionRate(row.conversionRate) }}</template>
        </el-table-column>
        <el-table-column label="实际花费" width="130">
          <template #default="{ row }"><MoneyText :cents="row.actualCostCents" /></template>
        </el-table-column>
        <el-table-column label="CPL" width="110">
          <template #default="{ row }">
            <MoneyText v-if="row.cplCents !== null && row.cplCents !== undefined" :cents="row.cplCents" />
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="CAC" width="110">
          <template #default="{ row }">
            <MoneyText v-if="row.cacCents !== null && row.cacCents !== undefined" :cents="row.cacCents" />
            <span v-else>-</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="channelVisible" title="新增渠道" width="440">
      <el-form label-width="90px">
        <el-form-item label="层级">
          <el-select v-model="channelForm.channelLevel" style="width: 160px">
            <el-option label="一级渠道" :value="1" />
            <el-option label="二级渠道" :value="2" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="channelForm.channelLevel === 2" label="上级渠道">
          <el-select v-model="channelForm.parentId" style="width: 220px">
            <el-option
              v-for="c in channels.filter((item) => item.channelLevel === 1)"
              :key="c.id"
              :label="c.channelName"
              :value="c.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="渠道编码">
          <el-input v-model="channelForm.channelCode" />
        </el-form-item>
        <el-form-item label="渠道名称">
          <el-input v-model="channelForm.channelName" />
        </el-form-item>
        <el-form-item label="渠道类型">
          <el-select v-model="channelForm.channelType" style="width: 200px">
            <el-option label="线上垂媒" value="ONLINE_MEDIA" />
            <el-option label="短视频" value="SHORT_VIDEO" />
            <el-option label="自然进店" value="WALK_IN" />
            <el-option label="老客转介绍" value="REFERRAL" />
            <el-option label="线下活动" value="OFFLINE_EVENT" />
            <el-option label="厂家下发" value="OEM_ASSIGN" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="channelVisible = false">取消</el-button>
        <el-button type="primary" @click="createChannel">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="campaignVisible" title="新增活动" width="440">
      <el-form label-width="90px">
        <el-form-item label="活动编码">
          <el-input v-model="campaignForm.campaignCode" />
        </el-form-item>
        <el-form-item label="活动名称">
          <el-input v-model="campaignForm.campaignName" />
        </el-form-item>
        <el-form-item label="关联渠道">
          <el-select v-model="campaignForm.channelId" style="width: 220px">
            <el-option v-for="c in channels" :key="c.id" :label="c.channelName" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="预算">
          <MoneyInput v-model="campaignForm.budgetCents" :min="0" :step="10000" />
        </el-form-item>
        <el-form-item label="实际花费">
          <MoneyInput v-model="campaignForm.actualCostCents" :min="0" :step="10000" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="campaignVisible = false">取消</el-button>
        <el-button type="primary" @click="createCampaign">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; margin-bottom: 18px; }
.actions { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; }
.filter-form { margin: 0; }
</style>
