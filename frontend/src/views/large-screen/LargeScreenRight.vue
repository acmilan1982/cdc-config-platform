<template>
  <div class="lsr-container">
    <!-- 近7天同步量趋势 -->
    <div class="lsr-panel lsr-chart-panel">
      <div class="lsr-panel-header">近 7 天同步量趋势</div>
      <div class="lsr-panel-body">
        <div ref="trendChartRef" class="lsr-chart"></div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts'
import type { DailyTrendVO } from '@/types/largeScreen'

const props = defineProps<{
  sevenDayTrend: DailyTrendVO[]
}>()

const trendChartRef = ref<HTMLElement | null>(null)
let trendChart: echarts.ECharts | null = null

function buildChartOption() {
  const trend = props.sevenDayTrend
  const dates = trend.map(d => d.date ? d.date.slice(5) : '')
  const values = trend.map(d => d.count ?? 0)
  return {
    tooltip: {
      trigger: 'axis',
      textStyle: { color: '#fff', fontSize: 11 },
      backgroundColor: 'rgba(4,20,50,0.9)',
      borderColor: '#00e5ff',
      formatter: (params: any) => {
        const p = params[0]; const idx = p.dataIndex; const t = trend[idx]
        return t ? `${t.date} ${t.weekday}<br/>同步量: ${p.value.toLocaleString()}` : p.axisValue
      }
    },
    grid: { left: 12, right: 12, top: 20, bottom: 10, containLabel: true },
    xAxis: { type: 'category', data: dates, axisLine: { lineStyle: { color: 'rgba(0,200,255,0.25)' } }, axisTick: { show: false }, axisLabel: { color: '#8aa0b8', fontSize: 10 } },
    yAxis: { type: 'value', splitLine: { lineStyle: { color: 'rgba(0,200,255,0.08)' } }, axisLabel: { color: '#8aa0b8', fontSize: 10, formatter: (v: number) => v >= 10000 ? (v / 10000).toFixed(0) + '万' : String(v) } },
    series: [{
      type: 'line', data: values, smooth: true, symbol: 'circle', symbolSize: 6,
      lineStyle: { color: '#00e5ff', width: 2 },
      itemStyle: { color: '#00e5ff', borderColor: '#fff', borderWidth: 1 },
      areaStyle: { color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [{ offset: 0, color: 'rgba(0,229,255,0.25)' }, { offset: 1, color: 'rgba(0,229,255,0.02)' }]) }
    }]
  } as echarts.EChartsOption
}

function initChart() {
  if (!trendChartRef.value) return
  trendChart = echarts.init(trendChartRef.value)
  trendChart.setOption(buildChartOption())
}

watch(() => props.sevenDayTrend, () => { trendChart?.setOption(buildChartOption()) }, { deep: true })

onMounted(() => { initChart() })
onBeforeUnmount(() => { trendChart?.dispose(); trendChart = null })
</script>

<style scoped>
.lsr-container { height: 100%; display: flex; flex-direction: column; gap: 16px; }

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

/* 折线图 */
.lsr-chart-panel { flex: 1; min-height: 0; }
.lsr-chart { width: 100%; height: 100%; }
</style>
