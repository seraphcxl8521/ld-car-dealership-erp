<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ status: string }>()

const map: Record<string, { label: string; type: 'success' | 'warning' | 'danger' | 'info' }> = {
  IN_STOCK: { label: '在库', type: 'success' },
  SALES_LOCKED: { label: '已锁车', type: 'warning' },
  PENDING: { label: '待处理', type: 'warning' },
  COMPLETED: { label: '已完成', type: 'success' },
  RECEIVED: { label: '已收货', type: 'success' },
  PASSED: { label: '已合格', type: 'success' },
  FAILED: { label: '不合格', type: 'danger' },
  SIGNED: { label: '已签约', type: 'warning' },
  FULL_PAID: { label: '已结清', type: 'success' },
  DEPOSIT_PAID: { label: '已付定金', type: 'warning' },
  DELIVERY_APPROVED: { label: '放车审批通过', type: 'success' },
  DELIVERED: { label: '已交车', type: 'info' },
  PENDING_APPROVAL: { label: '待审批', type: 'warning' },
  APPROVED: { label: '已通过', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
  CANCELLED: { label: '已取消', type: 'info' },
  OPEN: { label: '开放', type: 'success' },
  CLOSED: { label: '已关账', type: 'info' },
  REOPENED: { label: '已反关账', type: 'warning' },
  IN_STORE: { label: '合格证在店', type: 'success' },
  PLEDGED: { label: '合格证质押', type: 'danger' },
  REDEEMED: { label: '已赎证', type: 'warning' },
  HANDED_OVER: { label: '已交证', type: 'success' },
  NOT_ARRIVED: { label: '合格证未到', type: 'danger' },
  NONE: { label: '无质损', type: 'success' },
  PENDING_CASHIER_CONFIRM: { label: '待出纳复核', type: 'warning' },
  SUCCESS: { label: '已入账', type: 'success' },
  UNPAID: { label: '未收款', type: 'danger' },
  PAID: { label: '已收款', type: 'success' },
  RECEPTION: { label: '已接车', type: 'info' },
  ESTIMATED: { label: '已估价', type: 'warning' },
  DISPATCHED: { label: '已派工', type: 'warning' },
  IN_REPAIR: { label: '维修中', type: 'warning' },
  QC_PASSED: { label: '质检通过', type: 'success' },
  SETTLED: { label: '已结算', type: 'success' },
  SUSPENDED: { label: '已暂停', type: 'danger' },
  EXPIRED: { label: '已到期', type: 'info' },
  ACTIVE: { label: '正常', type: 'success' },
  DRAFT: { label: '草稿', type: 'info' },
  SHIPPED: { label: '已发货', type: 'warning' },
  IN_PROGRESS: { label: '盘点中', type: 'warning' },
  REVERSAL: { label: '反结算', type: 'warning' },
  WITHDRAWN: { label: '已撤回', type: 'info' },
  PARTIAL_RECEIVED: { label: '部分收货', type: 'warning' },
  PARTIAL_PAID: { label: '部分付款', type: 'warning' },
  RED_DASHED: { label: '已红冲', type: 'danger' },
  VOIDED: { label: '已作废', type: 'info' },
  REGISTERED: { label: '已登记', type: 'success' },
  NEW: { label: '新建', type: 'info' },
  FOLLOWING: { label: '跟进中', type: 'warning' },
  TEST_DRIVEN: { label: '已试驾', type: 'warning' },
  ORDERED: { label: '已成交', type: 'success' },
  LOST: { label: '已战败', type: 'danger' },
  CONTACTED: { label: '已联系', type: 'warning' },
  APPOINTED: { label: '已预约', type: 'warning' },
  SKIPPED: { label: '已跳过', type: 'info' },
  CONFIRMED: { label: '已确认', type: 'success' },
  ARRIVED: { label: '已到店', type: 'success' },
  NO_SHOW: { label: '未到店', type: 'danger' },
  SENT: { label: '已发送', type: 'success' },
  BLOCKED_DND: { label: '免打扰拦截', type: 'danger' },
  BLOCKED_FREQ: { label: '频控拦截', type: 'warning' },
  INACTIVE: { label: '已停用', type: 'info' },
  DEAD_LETTER: { label: '死信', type: 'danger' },
}

const current = computed(
  () => map[props.status] ?? { label: props.status, type: 'info' as const },
)
</script>

<template>
  <el-tag :type="current.type" effect="light">
    {{ current.label }}
  </el-tag>
</template>
