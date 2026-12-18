<script setup lang="ts">
const props = defineProps<{ status: string }>()

const map: Record<string, { label: string; type: 'success' | 'warning' | 'danger' | 'info' }> = {
  IN_STOCK: { label: '在库', type: 'success' },
  SALES_LOCKED: { label: '已锁车', type: 'warning' },
  DELIVERED: { label: '已交车', type: 'info' },
  PENDING: { label: '待处理', type: 'warning' },
  COMPLETED: { label: '已完成', type: 'success' },
  RECEIVED: { label: '已收货', type: 'success' },
  PASSED: { label: '已合格', type: 'success' },
  FAILED: { label: '不合格', type: 'danger' },
  SIGNED: { label: '已签约', type: 'warning' },
  FULL_PAID: { label: '已结清', type: 'success' },
  PENDING_CASHIER_CONFIRM: { label: '待出纳复核', type: 'warning' },
  SUCCESS: { label: '已入账', type: 'success' },
  UNPAID: { label: '未收款', type: 'danger' },
  PAID: { label: '已收款', type: 'success' },
}

const current = map[props.status] ?? { label: props.status, type: 'info' as const }
</script>

<template>
  <el-tag :type="current.type" effect="light">
    {{ current.label }}
  </el-tag>
</template>
