<script setup lang="ts">
import { ref } from 'vue'
import { getThemeMode, toggleThemeMode } from '../utils/theme'

const mode = ref(getThemeMode())

function toggle() {
  mode.value = toggleThemeMode()
}
</script>

<template>
  <el-button
    link
    class="theme-toggle"
    :aria-label="mode === 'dark' ? '切换到浅色模式' : '切换到暗色模式'"
    :title="mode === 'dark' ? '切换到浅色模式' : '切换到暗色模式'"
    @click="toggle"
  >
    {{ mode === 'dark' ? '浅色' : '暗色' }}
  </el-button>
</template>

<style scoped>
.theme-toggle {
  color: var(--color-text-secondary);
  font-size: var(--font-size-xs);
}
.theme-toggle:hover {
  color: var(--color-text-primary);
}
</style>
