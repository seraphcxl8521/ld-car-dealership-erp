<script setup lang="ts">
import { computed } from 'vue'
import { centsToYuanInput, yuanToCents } from '../utils/money'

const props = withDefaults(
  defineProps<{
    modelValue: number | null | undefined
    min?: number
    max?: number
    step?: number
    placeholder?: string
    disabled?: boolean
  }>(),
  {
    min: 0,
    max: undefined,
    step: 100,
    placeholder: undefined,
    disabled: false,
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: number | null]
}>()

const minYuan = computed(() => props.min / 100)
const maxYuan = computed(() =>
  props.max === undefined ? Number.MAX_SAFE_INTEGER / 100 : props.max / 100,
)
const stepYuan = computed(() => props.step / 100)

const yuanValue = computed({
  get: () => centsToYuanInput(props.modelValue),
  set: (value: number | null | undefined) =>
    emit('update:modelValue', yuanToCents(value) ?? props.min),
})
</script>

<template>
  <el-input-number
    v-model="yuanValue"
    class="money-input"
    :min="minYuan"
    :max="maxYuan"
    :step="stepYuan"
    :precision="2"
    :step-strictly="false"
    :placeholder="placeholder"
    :disabled="disabled"
    :controls="false"
  >
    <template #suffix>
      <span class="money-input__unit">元</span>
    </template>
  </el-input-number>
</template>

<style scoped>
.money-input {
  width: 180px;
}

.money-input__unit {
  color: var(--color-text-tertiary);
  font-size: var(--font-size-sm);
}
</style>
