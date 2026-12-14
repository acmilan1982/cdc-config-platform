<template>
  <div class="lsr-container">
    <LargeScreenPanel title="近 7 天同步量趋势" unit="单位：万条" unit-align="left" body-class="lsr-chart-body">
      <div ref="trendChartRef" class="lsr-chart"></div>
    </LargeScreenPanel>

    <LargeScreenPanel title="今日同步量分时趋势" unit="单位：万条" unit-align="left" body-class="lsr-chart-body">
      <div ref="hourlyChartRef" class="lsr-chart"></div>
    </LargeScreenPanel>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts'
import LargeScreenPanel from './LargeScreenPanel.vue'
import { chartColorsOf, paletteOf } from './theme'
import { formatWan, formatWanTick, hourlyAxis, sevenDayAxis } from './format'
import { computePeakLabelDx } from './peakLabel'
import type { ThemeKey } from './theme'
import type { DailyTrendVO, HourlyTrendVO } from '@/types/largeScreen'

const props = defineProps<{
  sevenDayTrend: DailyTrendVO[]
  hourlyTrend: HourlyTrendVO[]
  theme?: ThemeKey
  todayZero?: boolean
}>()

const trendChartRef = ref<HTMLElement | null>(null)
const hourlyChartRef = ref<HTMLElement | null>(null)
let trendChart: echarts.ECharts | null = null
let hourlyChart: echarts.ECharts | null = null

function buildTrendOption(): echarts.EChartsOption {
  const c = chartColorsOf(props.theme)
  const trend = props.sevenDayTrend
  const dates = trend.map((d) => (d.date ? d.date.slice(5) : ''))
  const values = trend.map((d) => d.count ?? 0)
  // R27：纵轴固定为整数万台阶（0,300,600,900,1,200…）；少于 1 万条时固定 0..1 万（仅 0、1）。
  const axis = sevenDayAxis(values.reduce((m, v) => (v > m ? v : m), 0))
  return {
    tooltip: {
      trigger: 'axis',
      textStyle: { color: c.textMain, fontSize: 12 },
      backgroundColor: 'rgba(6,14,30,0.94)',
      borderColor: c.primary,
      formatter: (params: any) => {
        const p = Array.isArray(params) ? params[0] : params
        const idx = p.dataIndex
        const t = trend[idx]
        return t ? `${t.date} ${t.weekday}<br/>同步量：${Number(p.value).toLocaleString()} 条` : p.axisValue
      },
    },
    grid: { left: 14, right: 16, top: 48, bottom: 12, containLabel: true },
    xAxis: {
      type: 'category', data: dates,
      axisLine: { lineStyle: { color: c.gridLine } },
      axisTick: { show: false },
      axisLabel: { color: c.textSub, fontSize: 12, interval: 'auto', hideOverlap: true },
    },
    yAxis: {
      type: 'value', min: 0, max: axis.max, interval: axis.interval,
      splitLine: { lineStyle: { color: c.gridLine, type: 'dashed' } },
      axisLabel: { color: c.textSub, fontSize: 12, formatter: (v: number) => formatWanTick(v) },
    },
    series: [
      {
        name: '每日同步量', type: 'bar', barMaxWidth: 20, data: values,
        itemStyle: {
          borderRadius: [4, 4, 0, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: c.primary },
            { offset: 1, color: 'rgba(0,40,90,0.08)' },
          ]),
          opacity: 0.48,
        },
      },
      {
        name: '同步趋势', type: 'line', smooth: true, symbol: 'circle', symbolSize: 8, data: values,
        lineStyle: { width: 2.8, color: c.cluster, shadowBlur: 12, shadowColor: c.cluster },
        itemStyle: { color: c.cluster, borderColor: '#fff', borderWidth: 1 },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: c.cluster },
            { offset: 1, color: 'transparent' },
          ]),
          opacity: 0.18,
        },
        markPoint: {
          // 用小圆点标记峰值，数值放进自适应宽度的气泡标签，避免长数字被 pin 图形挤压截断。
          symbol: 'circle', symbolSize: 10,
          itemStyle: { color: c.warm, borderColor: '#fff', borderWidth: 1 },
          label: {
            show: true, position: 'top', distance: 10,
            color: '#1a1300', fontSize: 12, fontWeight: 700,
            backgroundColor: c.warm, padding: [3, 7], borderRadius: 5,
            formatter: (p: any) => `${formatWan(Number(p.value))}万`,
          },
          data: [{ type: 'max', name: '峰值' }],
        },
      },
    ],
  } as echarts.EChartsOption
}

function buildHourlyOption(): echarts.EChartsOption {
  const c = chartColorsOf(props.theme)
  const pal = paletteOf(props.theme)
  const byHour = new Map<number, HourlyTrendVO>()
  for (const point of props.hourlyTrend) byHour.set(point.hour, point)
  const hours = Array.from({ length: 24 }, (_, i) => i)
  // 未来时段 count 为 null → 保留空位（不画柱）；当前及过去无数据为 0。
  const values = hours.map((h) => {
    const p = byHour.get(h)
    return p ? p.count : null
  })
  // R27：分时纵轴整数万优先、小流量自适应精度（原始条数单位，绘制真实柱高）。
  const maxRaw = values.reduce((m: number, v) => (v != null && v > m ? v : m), 0)
  const hourAxis = hourlyAxis(maxRaw)
  const currentHour = props.hourlyTrend.find((p) => p.isCurrent)?.hour ?? -1
  // 峰值仅在过去/当前有值的小时中比较；当前与峰值重合时当前样式优先。
  let peakHour = -1
  let peakVal = -1
  for (const p of props.hourlyTrend) {
    if (p.count != null && p.count > peakVal) { peakVal = p.count; peakHour = p.hour }
  }
  return {
    // R26：整日零同步的有效快照，在图区中央提示；中心文本使用不透明面板底色 + 横向内边距
    // 作为遮罩，使当前小时的绿色虚线不会穿过文字；时间轴 24 点位、当前小时顶部标记与未来留空保持不变。
    ...(props.todayZero ? {
      graphic: [{
        type: 'text', left: 'center', top: 'middle', silent: true, z: 10,
        style: {
          text: '今日暂无同步数据', fill: c.textSub, fontSize: 16, fontWeight: 600,
          backgroundColor: pal.bgPanelSolid, padding: [6, 10],
        },
      }],
    } : {}),
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      textStyle: { color: c.textMain, fontSize: 12 },
      backgroundColor: 'rgba(6,14,30,0.94)',
      borderColor: c.primary,
      formatter: (params: any) => {
        const p = Array.isArray(params) ? params[0] : params
        const v = p?.value
        if (v == null) return ''
        return `${p.axisValue}时：${Number(v).toLocaleString()} 条`
      },
    },
    grid: { left: 14, right: 16, top: 26, bottom: 10, containLabel: true },
    xAxis: {
      type: 'category',
      // 24 个位置固定保留；刻度标签按可用宽度自动间隔与隐藏重叠，避免窄栏时拥挤。
      data: hours.map((h) => String(h)),
      axisLine: { lineStyle: { color: c.gridLine } },
      axisTick: { show: false },
      // 横轴只保留一套常规刻度；当前小时仅由竖线顶部的绿色时刻标注，避免与刻度重复成重影。
      axisLabel: {
        color: c.textSub,
        fontSize: 11, interval: 'auto', hideOverlap: true,
        formatter: (v: string) => `${v}时`,
      },
    },
    // 零同步快照下纵轴与横向分割线均无意义：整条纵轴隐藏；
    // 其余按 hourAxis 显式设定整数万/自适应刻度（单位：万条）。
    yAxis: props.todayZero
      ? { type: 'value', show: false }
      : {
          type: 'value', min: 0, max: hourAxis.max, interval: hourAxis.interval,
          splitLine: { lineStyle: { color: c.gridLine, type: 'dashed' } },
          axisLabel: { color: c.textSub, fontSize: 12, formatter: (v: number) => formatWanTick(v) },
        },
    series: [{
      type: 'bar',
      data: values,
      barMaxWidth: 14,
      itemStyle: {
        color: (params: any) => {
          const idx = params.dataIndex
          if (idx === currentHour) return c.ok
          if (idx === peakHour && peakVal > 0) return c.warm
          return c.primary
        },
        borderRadius: [3, 3, 0, 0],
      },
      // 当前小时用绿色虚线竖线标出；竖线顶部直接标注时刻（如「13时」），
      // 即使当前小时为零、或横轴省略了该刻度，仍能看清当前小时。
      markLine: currentHour >= 0 ? {
        silent: true, symbol: ['none', 'none'],
        lineStyle: { color: c.ok, type: 'dashed', width: 1, opacity: 0.8 },
        label: {
          // 竖线的 start 端在底部（与横轴刻度重叠），标签放 end 端即竖线顶部，避免与新刻重影。
          show: true, position: 'end', distance: 2,
          formatter: `${currentHour}时`,
          color: c.ok, fontSize: 11, fontWeight: 700,
          backgroundColor: 'rgba(6,14,30,0.85)', padding: [2, 5], borderRadius: 4,
        },
        data: [{ xAxis: String(currentHour) }],
      } : undefined,
    }],
  } as echarts.EChartsOption
}

// 与峰值气泡 label 保持一致的字体，用于实测标签宽度（含水平 padding）。
const PEAK_LABEL_FONT = '700 12px sans-serif'
const PEAK_LABEL_HPAD = 14 // label padding [3, 7] 的左右各 7px
const PEAK_LABEL_CLEAR = 12 // 标签与绘图区边界净距（要求 ≥8px，取 12px）
let measureCtx: CanvasRenderingContext2D | null = null
let measureCtxInited = false
let lastPeakDx = NaN

function measurePeakLabel(text: string): number {
  if (!measureCtxInited) {
    measureCtxInited = true
    try {
      measureCtx = document.createElement('canvas').getContext('2d')
    } catch {
      measureCtx = null
    }
  }
  let textWidth = text.length * 7 // 无 canvas（如单测环境）时的保守回退
  if (measureCtx) {
    measureCtx.font = PEAK_LABEL_FONT
    textWidth = measureCtx.measureText(text).width
  }
  return textWidth + PEAK_LABEL_HPAD
}

// R4-补充01：根据峰值所在位置、标签实际宽度与绘图区可用空间，动态计算水平偏移，
// 首日峰值向右、末日峰值向左、其他日期居中并仍执行边界检查；标签始终留在绘图区内。
function applyPeakLabelOffset(force = false) {
  if (!trendChart) return
  const trend = props.sevenDayTrend
  const n = trend.length
  if (n < 2) return
  let peakIdx = 0
  let peakVal = trend[0].count ?? 0
  for (let i = 1; i < n; i++) {
    const v = trend[i].count ?? 0
    if (v > peakVal) { peakVal = v; peakIdx = i }
  }
  if (!Number.isFinite(peakVal)) return
  const x0 = trendChart.convertToPixel({ xAxisIndex: 0 }, 0) as number
  const x1 = trendChart.convertToPixel({ xAxisIndex: 0 }, 1) as number
  const xLast = trendChart.convertToPixel({ xAxisIndex: 0 }, n - 1) as number
  if (![x0, x1, xLast].every((v) => Number.isFinite(v)) || x1 <= x0) return
  const band = x1 - x0
  // 分类轴（boundaryGap）下相邻类别中心等距，据首/末中心与半带宽还原绘图区左右边界。
  const plotLeft = x0 - band / 2
  const plotRight = xLast + band / 2
  const peakX = x0 + band * peakIdx
  const labelWidth = measurePeakLabel(`${formatWan(peakVal)}万`)
  const raw = computePeakLabelDx(peakX, plotLeft, plotRight, labelWidth, PEAK_LABEL_CLEAR)
  const dx = Math.round(raw * 2) / 2 // 0.5px 取整，减少无意义抖动
  if (!force && dx === lastPeakDx) return
  lastPeakDx = dx
  // 仅局部更新峰值标签 offset，保留既有黄色气泡样式与 formatter。
  trendChart.setOption({ series: [{}, { markPoint: { label: { offset: [dx, 0] } } }] })
}

function refreshTrendChart() {
  if (!trendChart) return
  trendChart.setOption(buildTrendOption(), true)
  lastPeakDx = NaN
  applyPeakLabelOffset(true)
}

function initCharts() {
  if (trendChartRef.value) {
    trendChart = echarts.init(trendChartRef.value)
    refreshTrendChart()
  }
  if (hourlyChartRef.value) {
    hourlyChart = echarts.init(hourlyChartRef.value)
    hourlyChart.setOption(buildHourlyOption())
  }
}

watch([() => props.sevenDayTrend, () => props.theme], () => {
  refreshTrendChart()
}, { deep: true })
watch([() => props.hourlyTrend, () => props.theme, () => props.todayZero], () => {
  hourlyChart?.setOption(buildHourlyOption(), true)
}, { deep: true })

// 页面改为 CSS 布局后，图表容器随视口宽度变化，需要跟随重算尺寸、刻度排布与峰值标签位置。
function resizeCharts() {
  trendChart?.resize()
  hourlyChart?.resize()
  // 尺寸变化后绘图区与峰值像素位置改变，重新计算标签避让（含全屏切换）。
  applyPeakLabelOffset()
}

onMounted(() => {
  initCharts()
  window.addEventListener('resize', resizeCharts)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeCharts)
  trendChart?.dispose(); trendChart = null
  hourlyChart?.dispose(); hourlyChart = null
})
</script>

<style scoped>
.lsr-container { height: 100%; display: grid; grid-template-rows: 44fr 56fr; gap: 16px; min-height: 0; }
.lsr-chart-body { padding: 0 2px 2px; }
.lsr-chart { flex: 1; min-height: 0; width: 100%; height: 100%; }
</style>
