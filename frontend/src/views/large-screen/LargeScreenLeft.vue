<template>
  <div class="lsl-container">
    <LargeScreenPanel title="今日同步概况" body-class="lsl-summary-body">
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
      <div class="lsl-overview-kpis">
        <div class="lsl-mini-kpi">
          <span class="lsl-stat-label">成功量</span>
          <span class="lsl-stat-value lsl-color-success">{{ fmtInt(successCount) }}</span>
        </div>
        <div class="lsl-mini-kpi">
          <span class="lsl-stat-label">错误量</span>
          <span class="lsl-stat-value lsl-color-error">{{ fmtInt(errorCount) }}</span>
        </div>
        <div class="lsl-mini-kpi">
          <span class="lsl-stat-label">出错机构数</span>
          <span class="lsl-stat-value lsl-color-warn" data-testid="error-institution">{{ fmtInt(errorInstitutionCount) }}</span>
        </div>
      </div>
    </LargeScreenPanel>

    <LargeScreenPanel title="接入机构监控" unit="单位：万条" body-class="lsl-source-body">
      <div class="lsl-source-summary" data-testid="source-summary">
        <div class="lsl-summary-item">
          <span class="lsl-summary-label">今日有同步</span>
          <span class="lsl-summary-num lsl-summary-synced" data-testid="source-synced">{{ fmtInt(sourceSummary.synced) }}</span>
        </div>
        <div class="lsl-summary-item">
          <span class="lsl-summary-label">今日无同步</span>
          <span class="lsl-summary-num lsl-summary-unsynced" data-testid="source-unsynced">{{ fmtInt(sourceSummary.unsynced) }}</span>
        </div>
      </div>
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
            v-for="(item, idx) in sourceList"
            :key="item.key"
            class="lsl-source-row"
            :class="{ 'is-error': (item.errorCount || 0) > 0 }"
            :data-source-id="item.key"
            @mouseenter="onRowEnter(item)"
            @mouseleave="onRowLeave"
          >
            <div class="lsl-row-main">
              <span class="lsl-rank">{{ item.rank || idx + 1 }}</span>
              <span v-if="(item.errorCount || 0) > 0" class="lsl-error-dot" data-testid="error-dot"></span>
              <span class="lsl-row-name" :title="item.name">{{ item.name }}</span>
              <div class="lsl-bar-track">
                <div class="lsl-bar" :style="{ width: barWidth(item) }"></div>
              </div>
              <span class="lsl-row-count">{{ formatWan(item.totalCount) }}</span>
            </div>
          </div>
        </div>
        <div v-if="hovered" class="lsl-tip" data-testid="source-tip">
          <div class="lsl-tip-name">{{ hovered.name }}</div>
          <div class="lsl-tip-line">同步量：{{ fmtInt(hovered.totalCount) }} 条</div>
          <div class="lsl-tip-line">成功量：<span class="lsl-color-success">{{ fmtInt(hovered.successCount) }} 条</span></div>
          <div class="lsl-tip-line">错误量：<span class="lsl-color-error">{{ fmtInt(hovered.errorCount) }} 条</span></div>
        </div>
      </div>
    </LargeScreenPanel>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, nextTick, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts'
import LargeScreenPanel from './LargeScreenPanel.vue'
import { chartColorsOf } from './theme'
import { formatWan } from './format'
import type { ThemeKey } from './theme'
import type { CoreMetricsVO, DataRatioVO, TopItemVO } from '@/types/largeScreen'

const props = defineProps<{
  coreMetrics: CoreMetricsVO | null
  todayRatio: DataRatioVO | null
  todayErrorInstitutionCount: number
  sourceDatabases: TopItemVO[]
  theme?: ThemeKey
}>()

const ratioChartRef = ref<HTMLElement | null>(null)
let ratioChart: echarts.ECharts | null = null

const sourceList = computed(() => props.sourceDatabases)

// R48：汇总基于同一快照的完整 sourceDatabases 行，按 ID 逐行统计，totalCount > 0 视为今日有同步。
const sourceSummary = computed(() => {
  const rows = props.sourceDatabases ?? []
  let synced = 0
  for (const item of rows) {
    if ((item.totalCount ?? 0) > 0) synced += 1
  }
  return { synced, unsynced: rows.length - synced }
})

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
const successRateValue = computed(() => Number(successRatePct.value) || 0)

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

// ---- 环形图（B 版三层同心环：外细环 + 垂直渐变主环 + 内细环）----
function buildChartOption(): echarts.EChartsOption {
  const c = chartColorsOf(props.theme)
  if (totalRatioCount.value === 0) {
    // R22：零值中性环提亮，叠加内外两条淡蓝灰环，避免整块过暗。
    return {
      series: [
        {
          type: 'pie', radius: ['58%', '74%'], center: ['50%', '50%'],
          silent: true,
          label: { show: false },
          data: [{ value: 1, name: '', itemStyle: { color: 'rgba(176,206,240,0.46)' } }],
        },
        {
          type: 'pie', radius: ['62.5%', '64%'], center: ['50%', '50%'],
          silent: true,
          label: { show: false },
          data: [{ value: 100, itemStyle: { color: 'rgba(176,206,240,0.5)' } }],
        },
      ],
    } as echarts.EChartsOption
  }
  return {
    series: [
      {
        type: 'pie', center: ['50%', '50%'], radius: ['87%', '88.8%'], silent: true,
        label: { show: false },
        data: [{ value: 100, itemStyle: { color: c.primary, opacity: 0.68 } }],
      },
      {
        type: 'gauge', center: ['50%', '50%'], startAngle: 90, endAngle: -270, radius: '81%',
        pointer: { show: false },
        progress: {
          show: true, roundCap: true, clip: false,
          itemStyle: {
            shadowBlur: 10,
            shadowColor: c.primary,
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: c.ok },
              { offset: 1, color: c.primary },
            ]),
          },
        },
        axisLine: { lineStyle: { width: 17, color: [[1, 'rgba(255,255,255,0.07)']] } },
        splitLine: { show: false },
        axisTick: { show: false },
        axisLabel: { show: false },
        title: { show: false },
        detail: { show: false },
        data: [{ value: successRateValue.value, name: '成功率' }],
      },
      {
        type: 'pie', center: ['50%', '50%'], radius: ['62.5%', '64%'], silent: true,
        label: { show: false },
        data: [{ value: 100, itemStyle: { color: c.primary, opacity: 0.5 } }],
      },
    ],
  } as echarts.EChartsOption
}

function initChart() {
  if (!ratioChartRef.value) return
  ratioChart = echarts.init(ratioChartRef.value)
  ratioChart.setOption(buildChartOption())
}

// 页面改为 CSS 布局后，容器随视口变化，需要让图表跟随重算尺寸。
function resizeChart() {
  ratioChart?.resize()
}

// 视口尺寸变化（含全屏进入/退出）：重算图表并重新测量是否需要滚动。
function onWindowResize() {
  resizeChart()
  measure()
}

watch([successRateValue, totalRatioCount, () => props.theme], () => {
  ratioChart?.setOption(buildChartOption(), true)
})

// ---- 源库清单自动循环滚动 ----
const viewportRef = ref<HTMLElement | null>(null)
const trackRef = ref<HTMLElement | null>(null)
const offset = ref(0)
const paused = ref(false)
const scrolling = ref(false)
const hovered = ref<TopItemVO | null>(null)

const SCROLL_SPEED = 28 // px / 秒
const TOP_HOLD_MS = 3000
const BOTTOM_HOLD_MS = 1500
type ScrollPhase = 'top' | 'scroll' | 'bottom'
let rafId = 0
let lastTs: number | null = null
let scrollPhase: ScrollPhase = 'top'
let remainingHoldMs = 0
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
  lastTs = null
}

function enterTopHold() {
  offset.value = 0
  scrollPhase = 'top'
  remainingHoldMs = TOP_HOLD_MS
}

function tick(ts: number) {
  if (!rafId) return
  if (lastTs === null) lastTs = ts
  const rawDtMs = Math.max(0, ts - lastTs)
  const dt = Math.min(0.1, rawDtMs / 1000)
  lastTs = ts
  if (!paused.value && scrolling.value) {
    const max = maxScroll()
    if (max > 0) {
      if (scrollPhase === 'scroll') {
        offset.value += SCROLL_SPEED * dt
        if (offset.value >= max) {
          offset.value = max
          scrollPhase = 'bottom'
          remainingHoldMs = BOTTOM_HOLD_MS
        }
        applyOffset()
      } else {
        // 顶部/底部停留：悬停时不递减，移出后从剩余时长续接。
        remainingHoldMs -= rawDtMs
        if (remainingHoldMs <= 0) {
          if (scrollPhase === 'top') {
            scrollPhase = 'scroll'
            remainingHoldMs = 0
          } else {
            enterTopHold()
            applyOffset()
          }
        }
      }
    }
  }
  rafId = requestAnimationFrame(tick)
}

function startAnim() {
  if (rafId || !canAnimate()) return
  lastTs = null
  rafId = requestAnimationFrame(tick)
}

function measure() {
  const vp = viewportRef.value
  const tr = trackRef.value
  if (!vp || !tr) return
  const max = maxScroll()
  const shouldScroll = max > 0 && sourceList.value.length > 0
  if (!shouldScroll) {
    scrolling.value = false
    offset.value = 0
    scrollPhase = 'top'
    remainingHoldMs = 0
    applyOffset()
    stopAnim()
    return
  }
  if (!scrolling.value) {
    // 首次溢出或静止/清空后的再次溢出：从顶部开始，先停留 3 秒。
    scrolling.value = true
    enterTopHold()
    applyOffset()
    startAnim()
    return
  }
  // 已滚动时位置仍有效则不重置位移与剩余计时；位置失效才从顶部重新计时。
  if (offset.value > max) {
    enterTopHold()
    applyOffset()
  }
  startAnim()
}

function resetScrollState() {
  hovered.value = null
  paused.value = false
  scrolling.value = false
  offset.value = 0
  scrollPhase = 'top'
  remainingHoldMs = 0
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
  if (list.length === 0) {
    resetScrollState()
    return
  }
  if (hovered.value) {
    const still = list.find((i) => i.key === hovered.value!.key) ?? null
    hovered.value = still
    if (!still) paused.value = false
  }
  nextTick(measure)
}, { deep: true })

watch(viewportRef, (el, prev) => {
  if (prev && resizeObserver) resizeObserver.unobserve(prev)
  if (el && resizeObserver) resizeObserver.observe(el)
})

onMounted(() => {
  initChart()
  nextTick(measure)
  window.addEventListener('resize', onWindowResize)
  // 即使首次机构清单为空（容器尚未渲染），也预先创建观察器；
  // 容器随后由 watch(viewportRef) 绑定，清空时解绑，重新填充后再绑定。
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => measure())
    if (viewportRef.value) resizeObserver.observe(viewportRef.value)
  }
})

onBeforeUnmount(() => {
  ratioChart?.dispose()
  ratioChart = null
  stopAnim()
  window.removeEventListener('resize', onWindowResize)
  resizeObserver?.disconnect()
  resizeObserver = null
})
</script>

<style scoped>
.lsl-container { height: 100%; display: grid; grid-template-rows: 44fr 56fr; gap: 16px; min-height: 0; }

.lsl-summary-body { padding-top: 2px; }
.lsl-chart-wrap { position: relative; flex: 1; min-height: 0; }
.lsl-chart { width: 100%; height: 100%; }
.lsl-chart-center { position: absolute; top: 50%; left: 50%; transform: translate(-50%, -50%); text-align: center; pointer-events: none; }
.lsl-center-pct { font-size: 27px; font-weight: 700; color: var(--ls-status-ok); text-shadow: 0 0 14px var(--ls-primary-soft); font-variant-numeric: tabular-nums; }
.lsl-center-sub { font-size: 13px; color: var(--ls-text-sub); margin-top: 4px; }
.lsl-center-empty { font-size: 16px; font-weight: 600; color: var(--ls-text-sub); white-space: nowrap; text-shadow: 0 0 12px var(--ls-primary-soft); }

.lsl-overview-kpis { display: grid; grid-template-columns: 1.75fr 0.85fr 1fr; border-top: 1px solid rgba(110, 160, 220, 0.16); flex-shrink: 0; padding: 10px 4px 2px; }
.lsl-mini-kpi { position: relative; display: flex; flex-direction: column; gap: 6px; padding: 4px 14px; }
.lsl-mini-kpi:not(:last-child)::after { content: ''; position: absolute; right: 0; top: 14%; height: 72%; width: 1px; background: rgba(110, 160, 220, 0.25); }
.lsl-stat-label { font-size: 14px; color: var(--ls-text-sub); white-space: nowrap; }
.lsl-stat-value { font-size: 24px; font-weight: 700; color: var(--ls-primary); font-variant-numeric: tabular-nums; white-space: nowrap; }
.lsl-color-success { color: var(--ls-status-ok); }
.lsl-color-error { color: var(--ls-status-err); }
.lsl-color-warn { color: var(--ls-accent-warm); }

.lsl-source-body { overflow: hidden; padding-top: 2px; }
.lsl-source-summary { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); align-items: stretch; gap: 8px; padding: 0 2px 8px; flex-shrink: 0; }
.lsl-summary-item { display: flex; flex-direction: column; align-items: center; justify-content: center; min-width: 0; gap: 2px; padding: 4px 6px; border-radius: 6px; background: var(--ls-bg-card-inner); border: 1px solid var(--ls-border-panel); }
.lsl-summary-label { font-size: 12px; color: var(--ls-text-sub); white-space: nowrap; }
.lsl-summary-num { font-size: 20px; line-height: 1.1; font-weight: 800; font-variant-numeric: tabular-nums; white-space: nowrap; }
.lsl-summary-synced { color: var(--ls-status-ok); }
.lsl-summary-unsynced { color: var(--ls-text-main); }
.lsl-empty { padding-top: 24px; text-align: center; color: var(--ls-text-muted); font-size: 14px; }
.lsl-source-viewport { position: relative; flex: 1; min-height: 0; overflow: hidden; }
.lsl-source-track { will-change: transform; }
.lsl-source-row { padding: 0 2px; }
.lsl-row-main {
  display: grid;
  /* R21：机构名称列固定宽度并单行省略，横条轨道占剩余宽度且加宽，数值列固定保证完整。 */
  grid-template-columns: 26px 8px 144px minmax(0, 1fr) 74px;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding: 0 10px;
  margin-bottom: 6px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.03);
  font-size: 14px;
}
/* 2K 普通最大化：名称列 180–200px、横条轨道 ≥180px（R21）。 */
@media (min-width: 2200px) {
  .lsl-row-main { grid-template-columns: 26px 8px 190px minmax(0, 1fr) 80px; }
}
/* 显式列位置：无错误点时该行少一个子元素，若依赖自动排布名称会落进 8px 的错误点列被压成窄条。 */
.lsl-rank { grid-column: 1; text-align: center; font-weight: 700; color: var(--ls-text-muted); }
.lsl-error-dot { grid-column: 2; width: 8px; height: 8px; border-radius: 50%; background: var(--ls-status-err); box-shadow: 0 0 8px var(--ls-status-err); }
.lsl-row-name { grid-column: 3; min-width: 0; color: var(--ls-text-main); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.lsl-bar-track { grid-column: 4; height: 9px; border-radius: 999px; background: rgba(255, 255, 255, 0.09); overflow: hidden; }
.lsl-bar { height: 100%; border-radius: 999px; background: linear-gradient(90deg, var(--ls-primary), var(--ls-status-ok)); box-shadow: 0 0 10px var(--ls-primary-soft); transition: width 0.4s ease; }
.lsl-source-row.is-error .lsl-bar { background: var(--ls-status-err); }
.lsl-row-count { grid-column: 5; text-align: right; font-weight: 700; color: var(--ls-text-main); font-variant-numeric: tabular-nums; }

.lsl-tip {
  position: absolute; top: 6px; right: 6px; z-index: 20;
  background: rgba(4, 20, 50, 0.96); border: 1px solid var(--ls-border-glow);
  border-radius: 6px; padding: 8px 12px; min-width: 180px; max-width: 300px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.5); pointer-events: none;
}
.lsl-tip-name { font-size: 13px; font-weight: 700; color: var(--ls-text-main); margin-bottom: 4px; word-break: break-all; }
.lsl-tip-line { font-size: 12px; color: var(--ls-text-sub); line-height: 1.6; }
</style>
