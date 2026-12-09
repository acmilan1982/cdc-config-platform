<template>
  <div class="lsl-container">
    <!-- 今日同步概况 -->
    <div class="lsl-panel lsl-summary-panel">
      <div class="lsl-panel-header">今日同步概况</div>
      <div class="lsl-panel-body lsl-summary-body">
        <div class="lsl-chart-wrap">
          <div ref="ratioChartRef" class="lsl-chart"></div>
          <div class="lsl-chart-center">
            <template v-if="totalRatioCount === 0">
              <div class="lsl-center-empty" data-testid="donut-empty">暂无今日数据</div>
            </template>
            <template v-else>
              <div class="lsl-center-pct">{{ successRatePct }}%</div>
              <div class="lsl-center-sub">成功率</div>
            </template>
          </div>
        </div>
        <div class="lsl-summary-stats">
          <div class="lsl-summary-stat">
            <div class="lsl-stat-label">成功量</div>
            <div class="lsl-stat-value lsl-color-success">{{ fmtInt(successCount) }}</div>
          </div>
          <div class="lsl-summary-stat">
            <div class="lsl-stat-label">错误量</div>
            <div class="lsl-stat-value lsl-color-error">{{ fmtInt(errorCount) }}</div>
          </div>
          <div class="lsl-summary-stat">
            <div class="lsl-stat-label">出错机构数</div>
            <div class="lsl-stat-value lsl-color-warn" data-testid="error-institution">{{ fmtInt(errorInstitutionCount) }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 今日源库同步量（全量） -->
    <div class="lsl-panel lsl-source-panel">
      <div class="lsl-panel-header">今日源库同步量</div>
      <div class="lsl-panel-body lsl-source-body">
        <div v-if="sourceList.length === 0" class="lsl-empty">暂无源库数据</div>
        <div
          v-else
          ref="viewportRef"
          class="lsl-source-viewport"
          data-testid="source-list"
          :data-scrolling="scrolling ? 'true' : 'false'"
          :data-paused="paused ? 'true' : 'false'"
        >
          <div ref="trackRef" class="lsl-source-track">
            <div
              v-for="item in sourceList"
              :key="item.key"
              class="lsl-source-row"
              :data-source-id="item.key"
              @mouseenter="onRowEnter(item)"
              @mouseleave="onRowLeave"
            >
              <div class="lsl-row-main">
                <span v-if="(item.errorCount || 0) > 0" class="lsl-error-dot" data-testid="error-dot"></span>
                <span class="lsl-row-name" :title="item.name">{{ item.name }}</span>
                <div class="lsl-bar-wrap">
                  <div class="lsl-bar" :style="{ width: barWidth(item) }"></div>
                </div>
                <span class="lsl-row-count">{{ fmtInt(item.totalCount) }}</span>
              </div>
            </div>
          </div>
          <div v-if="hovered" class="lsl-tip" data-testid="source-tip">
            <div class="lsl-tip-name">{{ hovered.name }}</div>
            <div class="lsl-tip-line">同步量：{{ fmtInt(hovered.totalCount) }}</div>
            <div class="lsl-tip-line">成功量：<span class="lsl-color-success">{{ fmtInt(hovered.successCount) }}</span></div>
            <div class="lsl-tip-line">错误量：<span class="lsl-color-error">{{ fmtInt(hovered.errorCount) }}</span></div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, nextTick, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts'
import type { CoreMetricsVO, DataRatioVO, TopItemVO } from '@/types/largeScreen'

const props = defineProps<{
  coreMetrics: CoreMetricsVO | null
  todayRatio: DataRatioVO | null
  todayErrorInstitutionCount: number
  sourceDatabases: TopItemVO[]
}>()

const ratioChartRef = ref<HTMLElement | null>(null)
let ratioChart: echarts.ECharts | null = null

const sourceList = computed(() => props.sourceDatabases)

const successCount = computed(
  () => props.todayRatio?.successCount ?? props.coreMetrics?.todaySuccess ?? 0,
)
const errorCount = computed(
  () => props.todayRatio?.errorCount ?? props.coreMetrics?.todayError ?? 0,
)
const totalRatioCount = computed(() => successCount.value + errorCount.value)
const errorInstitutionCount = computed(() => props.todayErrorInstitutionCount ?? 0)

const successRatePct = computed(() => {
  if (props.coreMetrics && typeof props.coreMetrics.todaySuccessRate === 'number') {
    return props.coreMetrics.todaySuccessRate.toFixed(2)
  }
  if (totalRatioCount.value === 0) return '0.00'
  return ((successCount.value / totalRatioCount.value) * 100).toFixed(2)
})

const maxTotal = computed(() =>
  sourceList.value.reduce((m, item) => Math.max(m, item.totalCount || 0), 0),
)

function barWidth(item: TopItemVO): string {
  if (maxTotal.value <= 0) return '0%'
  const pct = Math.max(0, Math.min(100, ((item.totalCount || 0) / maxTotal.value) * 100))
  return pct + '%'
}

function fmtInt(v: number | undefined | null): string {
  if (v == null) return '0'
  return v.toLocaleString()
}

// ---- 环形图 ----
function buildChartOption(): echarts.EChartsOption {
  const s = successCount.value
  const e = errorCount.value
  if (totalRatioCount.value === 0) {
    return {
      series: [{
        type: 'pie', radius: ['58%', '74%'], center: ['50%', '50%'],
        silent: true,
        label: { show: false },
        data: [{ value: 1, name: '', itemStyle: { color: 'rgba(120,150,180,0.22)' } }],
      }],
    } as echarts.EChartsOption
  }
  return {
    tooltip: {
      trigger: 'item',
      formatter: (p: any) => {
        const pct = totalRatioCount.value > 0 ? ((p.value / totalRatioCount.value) * 100).toFixed(2) : '0.00'
        return `${p.name}: ${Number(p.value).toLocaleString()} (${pct}%)`
      },
      textStyle: { color: '#fff', fontSize: 12 },
    },
    legend: { bottom: 2, textStyle: { color: '#b0c8e0', fontSize: 11 } },
    series: [{
      type: 'pie', radius: ['58%', '74%'], center: ['50%', '46%'],
      avoidLabelOverlap: false,
      itemStyle: { borderColor: 'transparent', borderWidth: 0 },
      label: { show: false },
      data: [
        { value: s, name: '成功', itemStyle: { color: '#00e5ff' } },
        { value: e, name: '错误', itemStyle: { color: '#ff6b6b' } },
      ],
    }],
  } as echarts.EChartsOption
}

function initChart() {
  if (!ratioChartRef.value) return
  ratioChart = echarts.init(ratioChartRef.value)
  ratioChart.setOption(buildChartOption())
}

watch([successCount, errorCount], () => { ratioChart?.setOption(buildChartOption()) })

// ---- 源库清单自动循环滚动 ----
const viewportRef = ref<HTMLElement | null>(null)
const trackRef = ref<HTMLElement | null>(null)
const offset = ref(0)
const paused = ref(false)
const scrolling = ref(false)
const hovered = ref<TopItemVO | null>(null)

const SCROLL_SPEED = 28 // px / 秒
// 到达末行后停留，确保末行完整出现再回到开头，而不是刚触底就跳转。
const BOTTOM_HOLD_MS = 700
let rafId = 0
let lastTs = 0
let holdUntil = 0
let resizeObserver: ResizeObserver | null = null

function canAnimate(): boolean {
  return typeof requestAnimationFrame === 'function'
}

function applyOffset() {
  if (trackRef.value) {
    trackRef.value.style.transform = `translateY(${-offset.value}px)`
  }
}

function maxScroll(): number {
  const vp = viewportRef.value
  const tr = trackRef.value
  return vp && tr ? Math.max(0, tr.scrollHeight - vp.clientHeight) : 0
}

function stopAnim() {
  if (rafId && typeof cancelAnimationFrame === 'function') cancelAnimationFrame(rafId)
  rafId = 0
  lastTs = 0
  holdUntil = 0
}

function tick(ts: number) {
  if (!rafId) return
  if (!lastTs) lastTs = ts
  const dt = Math.min(0.1, Math.max(0, (ts - lastTs) / 1000))
  lastTs = ts
  if (!paused.value && scrolling.value) {
    const max = maxScroll()
    if (max > 0) {
      if (holdUntil) {
        // 末行完整停留结束后回到开头。
        if (ts >= holdUntil) {
          holdUntil = 0
          offset.value = 0
          applyOffset()
        }
      } else {
        offset.value += SCROLL_SPEED * dt
        if (offset.value >= max) {
          offset.value = max
          holdUntil = ts + BOTTOM_HOLD_MS
        }
        applyOffset()
      }
    }
  }
  rafId = requestAnimationFrame(tick)
}

function startAnim() {
  if (rafId || !canAnimate()) return
  lastTs = 0
  rafId = requestAnimationFrame(tick)
}

function measure() {
  const vp = viewportRef.value
  const tr = trackRef.value
  if (!vp || !tr) return
  const max = maxScroll()
  scrolling.value = max > 0 && sourceList.value.length > 0
  if (max === 0 || offset.value > max) {
    offset.value = 0
    holdUntil = 0
  }
  applyOffset()
  if (scrolling.value) startAnim()
  else stopAnim()
}

function resetScrollState() {
  hovered.value = null
  paused.value = false
  scrolling.value = false
  offset.value = 0
  holdUntil = 0
  stopAnim()
  applyOffset()
}

function onRowEnter(item: TopItemVO) {
  paused.value = true
  hovered.value = item
}

function onRowLeave() {
  paused.value = false
  hovered.value = null
}

watch(sourceList, (list) => {
  // 列表变空：取消动画并重置滚动态，重新有数据后按实际高度重新测量。
  if (list.length === 0) {
    resetScrollState()
    return
  }
  // 以 ID 识别行：仍存在的悬停行保留并显示新数值；消失时清除浮层并解除暂停，溢出时恢复滚动。
  if (hovered.value) {
    const still = list.find((i) => i.key === hovered.value!.key) ?? null
    hovered.value = still
    if (!still) paused.value = false
  }
  nextTick(measure)
}, { deep: true })

// 视口在「空列表 → 有数据」之间重建时重新绑定尺寸观察。
watch(viewportRef, (el, prev) => {
  if (prev && resizeObserver) resizeObserver.unobserve(prev)
  if (el && resizeObserver) resizeObserver.observe(el)
})

onMounted(() => {
  initChart()
  nextTick(measure)
  if (typeof ResizeObserver !== 'undefined' && viewportRef.value) {
    resizeObserver = new ResizeObserver(() => measure())
    resizeObserver.observe(viewportRef.value)
  }
})

onBeforeUnmount(() => {
  ratioChart?.dispose()
  ratioChart = null
  stopAnim()
  resizeObserver?.disconnect()
  resizeObserver = null
})
</script>

<style scoped>
.lsl-container { height: 100%; display: flex; flex-direction: column; gap: 16px; min-height: 0; }

.lsl-panel {
  display: flex; flex-direction: column;
  border: 1px solid rgba(0, 210, 255, 0.3); background: rgba(5, 22, 52, 0.85); position: relative;
}
.lsl-panel::before {
  content: ''; position: absolute; top: -1px; left: 15px; right: 15px; height: 1px;
  background: linear-gradient(90deg, transparent, rgba(0, 240, 255, 0.5), transparent);
}
.lsl-panel-header {
  height: 34px; line-height: 34px; text-align: center; font-size: 14px; font-weight: 700;
  color: #e0f4ff; background: url('@/assets/large-screen/source/panel_bg.png') no-repeat center;
  background-size: 100% 100%;
}
.lsl-panel-body { flex: 1; min-height: 0; position: relative; }

/* 今日同步概况 */
.lsl-summary-panel { flex: 2.2; min-height: 0; }
.lsl-summary-body { display: flex; flex-direction: column; padding: 2px 10px 6px; }
.lsl-chart-wrap { position: relative; flex: 1; min-height: 0; }
.lsl-chart { width: 100%; height: 100%; }
.lsl-chart-center { position: absolute; top: 44%; left: 50%; transform: translate(-50%, -50%); text-align: center; pointer-events: none; }
.lsl-center-pct { font-size: 22px; font-weight: 700; color: #00f4ff; text-shadow: 0 0 14px rgba(0,244,255,0.6); }
.lsl-center-sub { font-size: 11px; color: #7bd8f7; margin-top: 2px; }
.lsl-center-empty { font-size: 13px; color: #8aa0b8; white-space: nowrap; }

.lsl-summary-stats { display: flex; gap: 6px; padding-top: 4px; }
.lsl-summary-stat { flex: 1; text-align: center; }
.lsl-stat-label { font-size: 11px; color: #a0b8d0; margin-bottom: 2px; }
.lsl-stat-value { font-size: 18px; font-weight: 700; color: #00f0ff; text-shadow: 0 0 10px rgba(0,240,255,0.4); }
.lsl-color-success { color: #69f0ae; text-shadow: 0 0 10px rgba(105,240,174,0.4); }
.lsl-color-error { color: #ff6b6b; text-shadow: 0 0 10px rgba(255,107,107,0.4); }
.lsl-color-warn { color: #ffd54f; text-shadow: 0 0 10px rgba(255,213,79,0.4); }

/* 今日源库同步量 */
.lsl-source-panel { flex: 3; min-height: 0; }
.lsl-source-body { overflow: hidden; }
.lsl-empty { text-align: center; padding-top: 24px; color: #8aa0b8; font-size: 13px; }
.lsl-source-viewport { position: relative; height: 100%; overflow: hidden; padding: 4px 10px; }
.lsl-source-track { will-change: transform; }
.lsl-source-row { border-bottom: 1px solid rgba(0, 200, 255, 0.06); }
.lsl-source-row:last-child { border-bottom: none; }
.lsl-row-main { display: flex; align-items: center; height: 30px; font-size: 12px; }
.lsl-row-main:hover { background: rgba(0, 200, 255, 0.06); }
.lsl-error-dot { width: 7px; height: 7px; border-radius: 50%; background: #ff8f2e; box-shadow: 0 0 6px rgba(255,143,46,0.8); flex-shrink: 0; margin-right: 6px; }
.lsl-row-name { width: 108px; flex-shrink: 0; color: #d8e8f8; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.lsl-bar-wrap { flex: 1; min-width: 0; height: 8px; margin: 0 8px; background: rgba(0, 200, 255, 0.08); border-radius: 4px; overflow: hidden; }
.lsl-bar { height: 100%; background: linear-gradient(90deg, rgba(0,229,255,0.5), #00e5ff); border-radius: 4px; transition: width 0.4s ease; }
.lsl-row-count { width: 68px; flex-shrink: 0; text-align: right; color: #00f4ff; font-weight: 700; font-variant-numeric: tabular-nums; }

.lsl-tip {
  position: absolute; top: 6px; right: 10px; z-index: 20;
  background: rgba(4, 20, 50, 0.96); border: 1px solid rgba(0, 229, 255, 0.6);
  border-radius: 4px; padding: 8px 12px; min-width: 180px; max-width: 300px;
  box-shadow: 0 4px 16px rgba(0,0,0,0.5); pointer-events: none;
}
.lsl-tip-name { font-size: 13px; font-weight: 700; color: #f0f8ff; margin-bottom: 4px; word-break: break-all; }
.lsl-tip-line { font-size: 12px; color: #c0d0e0; line-height: 1.6; }
</style>
