<script setup lang="ts">
interface FilterOption {
  label: string
  value: string
}

const props = withDefaults(
  defineProps<{
    keywordPlaceholder?: string
    statusOptions?: FilterOption[]
    timeFieldOptions?: FilterOption[]
    showExport?: boolean
    exporting?: boolean
  }>(),
  {
    showExport: false,
    exporting: false,
  },
)

const emit = defineEmits<{
  search: []
  reset: []
  export: []
}>()

const keyword = defineModel<string>('keyword', { default: '' })
const status = defineModel<string>('status', { default: '' })
const timeField = defineModel<string>('timeField', { default: '' })
const dateRange = defineModel<[string, string] | null>('dateRange', { default: null })

const shortcuts = [
  {
    text: '今日',
    value: () => {
      const now = new Date()
      return [now, now]
    },
  },
  {
    text: '昨日',
    value: () => {
      const now = new Date()
      const yesterday = new Date(now)
      yesterday.setDate(now.getDate() - 1)
      return [yesterday, yesterday]
    },
  },
  {
    text: '近 7 天',
    value: () => {
      const end = new Date()
      const start = new Date()
      start.setDate(start.getDate() - 6)
      return [start, end]
    },
  },
  {
    text: '近 30 天',
    value: () => {
      const end = new Date()
      const start = new Date()
      start.setDate(start.getDate() - 29)
      return [start, end]
    },
  },
  {
    text: '本月',
    value: () => {
      const now = new Date()
      return [new Date(now.getFullYear(), now.getMonth(), 1), now]
    },
  },
  {
    text: '上月',
    value: () => {
      const now = new Date()
      return [new Date(now.getFullYear(), now.getMonth() - 1, 1), new Date(now.getFullYear(), now.getMonth(), 0)]
    },
  },
]
</script>

<template>
  <el-form class="document-filter-bar" :inline="true" @submit.prevent>
    <el-form-item v-if="props.keywordPlaceholder">
      <el-input
        v-model="keyword"
        :placeholder="props.keywordPlaceholder"
        clearable
        style="width: 220px"
        @keyup.enter="emit('search')"
      />
    </el-form-item>

    <el-form-item v-if="props.statusOptions?.length">
      <el-select v-model="status" placeholder="状态" clearable style="width: 130px">
        <el-option
          v-for="option in props.statusOptions"
          :key="option.value"
          :label="option.label"
          :value="option.value"
        />
      </el-select>
    </el-form-item>

    <template v-if="props.timeFieldOptions?.length">
      <el-form-item>
        <el-select v-model="timeField" placeholder="时间维度" style="width: 130px">
          <el-option
            v-for="option in props.timeFieldOptions"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          clearable
          unlink-panels
          :shortcuts="shortcuts"
          style="width: 260px"
        />
      </el-form-item>
    </template>

    <slot name="extra" />

    <el-form-item class="filter-actions">
      <el-button type="primary" @click="emit('search')">查询</el-button>
      <el-button @click="emit('reset')">重置</el-button>
      <el-button v-if="props.showExport" :loading="props.exporting" @click="emit('export')">
        导出 CSV
      </el-button>
    </el-form-item>
  </el-form>
</template>

<style scoped>
.document-filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 var(--space-2);
  margin-bottom: var(--space-3);
}
.document-filter-bar :deep(.el-form-item) {
  margin-right: 0;
  margin-bottom: var(--space-2);
}
.filter-actions {
  margin-left: auto;
}
</style>
