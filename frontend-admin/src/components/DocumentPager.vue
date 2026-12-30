<script setup lang="ts">
import { ref, watch } from 'vue'
import { ArrowLeft, ArrowRight } from '@element-plus/icons-vue'
import { DOCUMENT_PAGE_SIZES } from '../composables/useDocumentQuery'

const page = defineModel<number>('page', { default: 1 })
const size = defineModel<number>('size', { default: 20 })

const props = withDefaults(
  defineProps<{
    hasNext?: boolean
    loading?: boolean
  }>(),
  {
    hasNext: false,
    loading: false,
  },
)

const emit = defineEmits<{
  change: [payload: { page: number; size: number }]
}>()

const jumpPage = ref<number>(page.value)

watch(page, (value) => {
  jumpPage.value = value
})

function goPage(next: number) {
  page.value = next
  emit('change', { page: next, size: size.value })
}

function onPrev() {
  if (props.loading || page.value <= 1) return
  goPage(page.value - 1)
}

function onNext() {
  if (props.loading || !props.hasNext) return
  goPage(page.value + 1)
}

function onSizeChange(nextSize: number | string) {
  const value = Number(nextSize)
  size.value = value
  page.value = 1
  emit('change', { page: 1, size: value })
}

function onJump() {
  const target = Number(jumpPage.value)
  if (!Number.isFinite(target) || target < 1) return
  goPage(Math.floor(target))
}
</script>

<template>
  <div class="document-pager">
    <el-button
      size="small"
      :disabled="props.loading || page <= 1"
      :icon="ArrowLeft"
      @click="onPrev"
    >
      上一页
    </el-button>
    <span class="pager-current tabular-nums">第 {{ page }} 页</span>
    <el-button
      size="small"
      :disabled="props.loading || !props.hasNext"
      @click="onNext"
    >
      下一页
      <el-icon class="el-icon--right"><ArrowRight /></el-icon>
    </el-button>
    <span class="pager-size">
      每页
      <el-select
        :model-value="size"
        size="small"
        class="page-size-select"
        @change="onSizeChange"
      >
        <el-option v-for="item in DOCUMENT_PAGE_SIZES" :key="item" :label="String(item)" :value="item" />
      </el-select>
      条
    </span>
    <span class="pager-jump">
      跳至
      <el-input-number
        v-model="jumpPage"
        size="small"
        :min="1"
        :controls="false"
        class="page-jump-input"
        @keyup.enter="onJump"
      />
      页
      <el-button size="small" @click="onJump">跳转</el-button>
    </span>
  </div>
</template>

<style scoped>
.document-pager {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 12px;
  max-width: 100%;
  overflow-x: auto;
}
.pager-current {
  min-width: 64px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
  text-align: center;
}
.pager-size,
.pager-jump {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
  white-space: nowrap;
}
.page-size-select {
  width: 76px;
}
.page-jump-input {
  width: 64px;
}
.tabular-nums {
  font-variant-numeric: tabular-nums;
}
</style>
