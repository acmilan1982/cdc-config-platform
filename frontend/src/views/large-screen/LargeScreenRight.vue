<template>
  <div class="lsr-container">
    <!-- 近7天同步量趋势 -->
    <div class="lsr-panel lsr-chart-panel">
      <div class="lsr-panel-header">近 7 天同步量趋势</div>
      <div class="lsr-panel-body">
        <div ref="trendChartRef" class="lsr-chart"></div>
      </div>
    </div>

    <!-- 今日同步量分时趋势 -->
    <div class="lsr-panel lsr-chart-panel">
      <div class="lsr-panel-header">今日同步量分时趋势</div>
      <div class="lsr-panel-body">
        <div ref="hourlyChartRef" class="lsr-chart"></div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts'
import type { DailyTrendVO, HourlyTrendVO } from '@/types/largeScreen'

const props = defineProps<{
  sevenDayTrend: DailyTrendVO[]
  hourlyTrend: HourlyTrendVO[]
}>()

const trendChartRef = ref<HTMLElement | null>(null)
const hourlyChartRef = ref<HTMLElement | null>(null)
let trendChart: echarts.ECharts | null = null
let hourlyChart: echarts.ECharts | null = null

function buildTrendOption(): echarts.EChartsOption {
  const trend = props.sevenDayTrend
  const dates = trend.map((d) => (d.date ? d.date.slice(5) : ''))
  const values = trend.map((d) => d.count ?? 0)
  return {
    tooltip: {
      trigger: 'axis',
      textStyle: { color: '#fff', fontSize: 11 },
      backgroundColor: 'rgba(4,20,50,0.9)',
      borderColor: '#00e5ff',
      formatter: (params: any) => {
        const p = Array.isArray(params) ? params[0] : params
        const idx = p.dataIndex
        const t = trend[idx]
        return t ? `${t.date} ${t.weekday}<br/>同步量: ${Number(p.value).toLocaleString()}` : p.axisValue
      },
    },
    grid: { left: 12, right: 12, top: 20, bottom: 10, containLabel: true },
    xAxis: { type: 'category', data: dates, axisLine: { lineStyle: { color: 'rgba(0,200,255,0.25)' } }, axisTick: { show: false }, axisLabel: { color: '#8aa0b8', fontSize: 10 } },
    yAxis: { type: 'value', splitLine: { lineStyle: { color: 'rgba(0,200,255,0.08)' } }, axisLabel: { color: '#8aa0b8', fontSize: 10, formatter: (v: number) => (v >= 10000 ? (v / 10000).toFixed(0) + '万' : String(v)) } },
    series: [{
      type: 'line', data: values, smooth: true, symbol: 'circle', symbolSize: 6,
      lineStyle: { color: '#00e5ff', width: 2 },
      itemStyle: { color: '#00e5ff', borderColor: '#fff', borderWidth: 1 },
      areaStyle: { color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [{ offset: 0, color: 'rgba(0,229,255,0.25)' }, { offset: 1, color: 'rgba(0,229,255,0.02)' }]) },
    }],
  } as echarts.EChartsOption
}

function buildHourlyOption(): echarts.EChartsOption {
  const byHour = new Map<number, HourlyTrendVO>()
  for (const point of props.hourlyTrend) byHour.set(point.hour, point)
  const hours = Array.from({ length: 24 }, (_, i) => i)
  // 未来时段 count 为 null → 保留空位（不画柱）；当前及过去无数据为 0。
  const values = hours.map((h) => {
    const p = byHour.get(h)
    return p ? p.count : null
  })
  const currentHour = props.hourlyTrend.find((p) => p.isCurrent)?.hour ?? -1
  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      textStyle: { color: '#fff', fontSize: 11 },
      backgroundColor: 'rgba(4,20,50,0.9)',
      borderColor: '#00e5ff',
      formatter: (params: any) => {
        const p = Array.isArray(params) ? params[0] : params
        const v = p?.value
        if (v == null) return ''
        return `${p.axisValue}时：${Number(v).toLocaleString()} 条`
      },
    },
    grid: { left: 12, right: 12, top: 18, bottom: 8, containLabel: true },
    xAxis: {
      type: 'category',
      data: hours.map((h) => String(h)),
      axisLine: { lineStyle: { color: 'rgba(0,200,255,0.25)' } },
      axisTick: { show: false },
      axisLabel: { color: '#8aa0b8', fontSize: 10, interval: 2, formatter: (v: string) => `${v}时` },
    },
    yAxis: { type: 'value', splitLine: { lineStyle: { color: 'rgba(0,200,255,0.08)' } }, axisLabel: { color: '#8aa0b8', fontSize: 10, formatter: (v: number) => (v >= 10000 ? (v / 10000).toFixed(0) + '万' : String(v)) } },
    series: [{
      type: 'bar',
      data: values,
      barMaxWidth: 18,
      itemStyle: {
        color: (params: any) => (params.dataIndex === currentHour ? '#00f0ff' : 'rgba(0,200,255,0.38)'),
        borderRadius: [2, 2, 0, 0],
      },
    }],
  } as echarts.EChartsOption
}

function initCharts() {
  if (trendChartRef.value) {
    trendChart = echarts.init(trendChartRef.value)
    trendChart.setOption(buildTrendOption())
  }
  if (hourlyChartRef.value) {
    hourlyChart = echarts.init(hourlyChartRef.value)
    hourlyChart.setOption(buildHourlyOption())
  }
}

watch(() => props.sevenDayTrend, () => { trendChart?.setOption(buildTrendOption()) }, { deep: true })
watch(() => props.hourlyTrend, () => { hourlyChart?.setOption(buildHourlyOption()) }, { deep: true })

onMounted(() => { initCharts() })
onBeforeUnmount(() => {
  trendChart?.dispose(); trendChart = null
  hourlyChart?.dispose(); hourlyChart = null
})
</script>

<style scoped>
.lsr-container { height: 100%; display: flex; flex-direction: column; gap: 16px; min-height: 0; }

.lsr-panel {
  display: flex; flex-direction: column;
  border: 1px solid rgba(0, 210, 255, 0.3); background: rgba(5, 22, 52, 0.85); position: relative;
}
.lsr-panel::before {
  content: ''; position: absolute; top: -1px; left: 15px; right: 15px; height: 1px;
  background: linear-gradient(90deg, transparent, rgba(0, 240, 255, 0.5), transparent);
}
.lsr-panel-header {
  height: 34px; line-height: 34px; text-align: center; font-size: 14px; font-weight: 700;
  color: #e0f4ff; background: url('@/assets/large-screen/source/panel_bg.png') no-repeat center;
  background-size: 100% 100%;
}
.lsr-panel-body { flex: 1; min-height: 0; }

.lsr-chart-panel { flex: 1; min-height: 0; }
.lsr-chart { width: 100%; height: 100%; }
</style>
