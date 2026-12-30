<script setup lang="ts">
const props = withDefaults(
  defineProps<{
    count: number | null
    loading?: boolean
  }>(),
  { loading: false },
)

const emit = defineEmits<{
  request: []
}>()
</script>

<template>
  <span class="document-count-hint">
    共
    <el-button
      v-if="props.count === null"
      link
      type="primary"
      size="small"
      class="count-trigger"
      :loading="props.loading"
      title="点击查询总条数"
      @click="emit('request')"
    >
      ?
    </el-button>
    <span v-else class="count-value tabular-nums">{{ props.count }}</span>
    条
  </span>
</template>

<style scoped>
.document-count-hint {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
  white-space: nowrap;
}
.count-trigger {
  padding: 0 2px;
  min-width: 18px;
  height: 20px;
  font-weight: var(--font-weight-semibold);
}
.count-value {
  color: var(--color-text-primary);
  font-weight: var(--font-weight-medium);
}
.tabular-nums {
  font-variant-numeric: tabular-nums;
}
</style>
