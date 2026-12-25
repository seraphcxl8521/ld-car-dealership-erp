<script setup lang="ts">
import { DOCUMENT_PAGE_SIZES } from '../composables/useDocumentQuery'

const page = defineModel<number>('page', { default: 1 })
const size = defineModel<number>('size', { default: 20 })

defineProps<{
  total: number
}>()

const emit = defineEmits<{
  change: [payload: { page: number; size: number }]
}>()

let sizeChanging = false

function onUpdatePageSize(nextSize: number) {
  sizeChanging = true
  size.value = nextSize
  page.value = 1
  emit('change', { page: 1, size: nextSize })
  queueMicrotask(() => {
    sizeChanging = false
  })
}

function onUpdateCurrentPage(nextPage: number) {
  if (sizeChanging) return
  page.value = nextPage
  emit('change', { page: nextPage, size: size.value })
}
</script>

<template>
  <div class="document-pagination">
    <el-pagination
      :current-page="page"
      :page-size="size"
      :page-sizes="[...DOCUMENT_PAGE_SIZES]"
      :total="total"
      layout="total, sizes, prev, pager, next, jumper"
      @update:current-page="onUpdateCurrentPage"
      @update:page-size="onUpdatePageSize"
    />
  </div>
</template>

<style scoped>
.document-pagination {
  display: flex;
  justify-content: flex-end;
  padding-top: var(--space-4);
  max-width: 100%;
  overflow-x: auto;
}
</style>
