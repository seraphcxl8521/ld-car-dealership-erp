<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { BarChart, FunnelChart, LineChart, PieChart } from 'echarts/charts'
import {
  GridComponent,
  LegendComponent,
  TitleComponent,
  TooltipComponent,
} from 'echarts/components'
import { init, use, type ECharts } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'
import { getThemeMode } from '../utils/theme'

use([
  BarChart,
  LineChart,
  PieChart,
  FunnelChart,
  GridComponent,
  LegendComponent,
  TitleComponent,
  TooltipComponent,
  CanvasRenderer,
])

const props = defineProps<{
  option: EChartsOption
  height?: string
  ariaLabel?: string
}>()

const emit = defineEmits<{
  (event: 'chart-click', payload: { name?: string; seriesName?: string; dataIndex?: number; data?: unknown }): void
}>()

const container = ref<HTMLDivElement | null>(null)
let instance: ECharts | null = null
let themeObserver: MutationObserver | null = null
let resizeTimer: number | null = null
let lastWidth = 0
let lastHeight = 0

function token(name: string, fallback: string): string {
  if (typeof window === 'undefined') return fallback
  const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return value || fallback
}

function applyThemePalette(option: EChartsOption): EChartsOption {
  const textPrimary = token('--color-text-primary', '#1d1d1f')
  const textSecondary = token('--color-text-secondary', '#515154')
  const separator = token('--color-separator', 'rgba(60,60,67,0.12)')
  const surface = token('--color-bg-surface', '#ffffff')
  const accent = token('--el-color-primary', '#0071e3')
  const success = token('--color-success', '#1f7a3a')
  const warning = token('--color-warning', '#b25000')
  const danger = token('--color-danger', '#c7001b')
  const info = token('--color-info', '#6e6e73')
  const dark = getThemeMode() === 'dark'
  const axisLabel = { color: textSecondary, fontSize: 11 }
  const axisLine = { lineStyle: { color: separator } }
  const splitLine = { lineStyle: { color: separator, type: 'dashed' as const } }
  const tooltip = {
    backgroundColor: surface,
    borderColor: separator,
    textStyle: { color: textPrimary, fontSize: 12 },
  }
  const legend = { textStyle: { color: textSecondary, fontSize: 12 } }
  return {
    color: [accent, success, warning, danger, info],
    backgroundColor: 'transparent',
    textStyle: { color: textPrimary, fontFamily: token('--font-sans', 'sans-serif') },
    tooltip,
    legend,
    ...option,
    xAxis: mergeAxis(option.xAxis, axisLabel, axisLine, splitLine) as EChartsOption['xAxis'],
    yAxis: mergeAxis(option.yAxis, axisLabel, axisLine, splitLine) as EChartsOption['yAxis'],
  }
}

function mergeAxis(
  axis: unknown,
  axisLabel: Record<string, unknown>,
  axisLine: Record<string, unknown>,
  splitLine: Record<string, unknown>,
): unknown {
  if (!axis) return axis
  const merge = (item: Record<string, unknown>) => ({
    axisLabel,
    axisLine,
    splitLine,
    axisTick: { show: false },
    ...item,
  })
  if (Array.isArray(axis)) return axis.map((item) => merge(item as Record<string, unknown>))
  return merge(axis as Record<string, unknown>)
}

function render() {
  if (!container.value) return
  if (container.value.clientWidth === 0 || container.value.clientHeight === 0) {
    return
  }
  lastWidth = container.value.clientWidth
  lastHeight = container.value.clientHeight
  if (!instance) {
    instance = init(container.value, undefined, { renderer: 'canvas' })
    instance.on('click', (params) => {
      emit('chart-click', {
        name: params.name,
        seriesName: params.seriesName,
        dataIndex: params.dataIndex,
        data: params.data,
      })
    })
  }
  instance.setOption(applyThemePalette(props.option), { notMerge: true })
}

let resizeFrame: number | null = null
function resize() {
  if (resizeFrame !== null) return
  resizeFrame = window.requestAnimationFrame(() => {
    resizeFrame = null
    if (container.value && container.value.clientWidth > 0 && container.value.clientHeight > 0) {
      instance?.resize()
    }
  })
}

onMounted(async () => {
  await nextTick()
  render()
  resizeTimer = window.setInterval(() => {
    if (!container.value) return
    const width = container.value.clientWidth
    const height = container.value.clientHeight
    if (width === 0 || height === 0) return
    if (width === lastWidth && height === lastHeight) return
    lastWidth = width
    lastHeight = height
    if (!instance) {
      render()
    } else {
      resize()
    }
  }, 250)
  themeObserver = new MutationObserver(() => render())
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme', 'style'] })
  window.addEventListener('resize', resize)
})

watch(() => props.option, () => render(), { deep: true })

onBeforeUnmount(() => {
  if (resizeFrame !== null) window.cancelAnimationFrame(resizeFrame)
  if (resizeTimer !== null) window.clearInterval(resizeTimer)
  themeObserver?.disconnect()
  window.removeEventListener('resize', resize)
  instance?.dispose()
  instance = null
})
</script>

<template>
  <div
    ref="container"
    class="analytics-chart"
    role="img"
    :aria-label="ariaLabel || '数据分析图表'"
    :style="{ height: height || '280px' }"
  />
</template>

<style scoped>
.analytics-chart {
  width: 100%;
  min-height: 200px;
}
</style>
