<script setup lang="ts">
import { computed } from 'vue'
import { formatCents } from '../utils/money'

export interface DocumentSummaryItem {
  label: string
  value: string | number | null | undefined
  isMoney?: boolean
}

const props = defineProps<{
  items?: DocumentSummaryItem[]
}>()

const visibleItems = computed(() =>
  (props.items ?? []).filter((item) => item.value !== null && item.value !== undefined && item.value !== ''),
)
</script>

<template>
  <div v-if="visibleItems.length" class="document-summary-bar">
    <span v-for="item in visibleItems" :key="item.label" class="summary-item">
      <span class="summary-label">{{ item.label }}</span>
      <span class="summary-value">{{ item.isMoney ? formatCents(item.value) : item.value }}</span>
    </span>
  </div>
</template>

<style scoped>
.document-summary-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2) var(--space-4);
  padding: 8px 14px;
  margin-bottom: var(--space-3);
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-separator);
  border-radius: var(--radius-sm);
  font-size: var(--font-size-sm);
  color: var(--color-text-secondary);
}
.summary-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
}
.summary-label {
  color: var(--color-text-tertiary);
}
.summary-value {
  font-weight: var(--font-weight-semibold);
  color: var(--color-text-primary);
  font-variant-numeric: tabular-nums;
}
</style>
