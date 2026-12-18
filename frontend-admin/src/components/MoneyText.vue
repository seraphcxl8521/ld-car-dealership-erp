<script setup lang="ts">
import { formatCents } from '../utils/money'

defineProps<{ cents: number | string | null | undefined }>()
</script>

<template>
  <span class="money">{{ formatCents(cents) }}</span>
</template>

<style scoped>
.money {
  font-variant-numeric: tabular-nums;
}
</style>
