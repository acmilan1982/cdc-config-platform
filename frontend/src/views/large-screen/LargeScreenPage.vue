<template>
  <div class="ls-container" :data-theme="themeKey" :style="rootStyle">
    <header class="ls-topbar">
      <svg class="ls-topbar-bg" viewBox="0 0 1920 76" preserveAspectRatio="none" xmlns="http://www.w3.org/2000/svg">
        <defs>
          <linearGradient id="lsTopCenterGrad" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stop-color="var(--ls-primary)" stop-opacity="0.24" />
            <stop offset="100%" stop-color="var(--ls-primary)" stop-opacity="0.04" />
          </linearGradient>
          <linearGradient id="lsTopLineGrad" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stop-color="var(--ls-border-glow)" stop-opacity="0.1" />
            <stop offset="28%" stop-color="var(--ls-border-glow)" stop-opacity="0.65" />
            <stop offset="50%" stop-color="var(--ls-primary)" stop-opacity="1" />
            <stop offset="72%" stop-color="var(--ls-border-glow)" stop-opacity="0.65" />
            <stop offset="100%" stop-color="var(--ls-border-glow)" stop-opacity="0.1" />
          </linearGradient>
        </defs>
        <polygon points="620,0 1300,0 1230,68 690,68" fill="url(#lsTopCenterGrad)" />
        <polyline points="0,52 610,52 675,69 1245,69 1310,52 1920,52" fill="none" stroke="url(#lsTopLineGrad)" stroke-width="2" />
        <g stroke="var(--ls-primary)" stroke-opacity="0.48" stroke-width="3.5">
          <line x1="560" y1="16" x2="576" y2="38" />
          <line x1="576" y1="16" x2="592" y2="38" />
          <line x1="592" y1="16" x2="608" y2="38" />
          <line x1="608" y1="16" x2="624" y2="38" />
          <line x1="1360" y1="16" x2="1344" y2="38" />
          <line x1="1344" y1="16" x2="1328" y2="38" />
          <line x1="1328" y1="16" x2="1312" y2="38" />
          <line x1="1312" y1="16" x2="1296" y2="38" />
        </g>
      </svg>

      <div class="ls-topbar-left">
        <span class="ls-date">{{ currentDate }}</span>
        <span class="ls-weekday">{{ currentWeekday }}</span>
        <span class="ls-topbar-sep" aria-hidden="true"></span>
        <span class="ls-live-clock">{{ currentTime }}</span>
      </div>

      <div class="ls-topbar-title-wrap">
        <h1 class="ls-title">{{ DISPLAY_TITLE }}</h1>
      </div>

      <div class="ls-topbar-right">
        <label class="ls-theme-control" title="切换大屏配色">
          <span>配色:</span>
          <select v-model="themeKey" data-testid="theme-select" aria-label="切换大屏配色">
            <option v-for="opt in themeOptions" :key="opt.value" :value="opt.value">{{ opt.label }}</option>
          </select>
        </label>
        <button class="ls-btn-ghost" type="button" data-testid="fullscreen-btn" @click="toggleFullscreen">
          {{ isFullscreen ? '退出' : '全屏' }}
        </button>
        <span class="ls-update-time" data-testid="update-time">最近更新 {{ dataUpdateTime || '—' }}</span>
      </div>
    </header>

    <div v-if="pageState === 'loading'" class="ls-state-overlay">
      <div class="ls-state-text">数据加载中…</div>
    </div>

    <div v-else-if="pageState === 'error'" class="ls-state-overlay">
      <div class="ls-state-text ls-state-error" data-testid="load-error">数据加载失败，请稍后刷新页面</div>
    </div>

    <template v-else>
      <div v-if="dataStale" class="ls-stale-banner" data-testid="stale-banner">
        数据刷新失败，当前数据可能已过期
      </div>

      <main class="ls-main">
        <div class="ls-col">
          <LargeScreenLeft
            :core-metrics="dashboardData?.coreMetrics ?? null"
            :today-ratio="dashboardData?.todayRatio ?? null"
            :today-error-institution-count="dashboardData?.todayErrorInstitutionCount ?? 0"
            :source-databases="dashboardData?.todaySourceDatabases ?? []"
            :theme="themeKey"
          />
        </div>
        <div class="ls-col">
          <LargeScreenCenter
            :core-metrics="dashboardData?.coreMetrics ?? null"
            :coverage-stats="dashboardData?.coverageStats ?? null"
            :target-databases="dashboardData?.todayTargetDatabases ?? []"
            :theme="themeKey"
          />
        </div>
        <div class="ls-col">
          <LargeScreenRight
            :seven-day-trend="dashboardData?.sevenDayTrend ?? []"
            :hourly-trend="dashboardData?.todayHourlyTrend ?? []"
            :theme="themeKey"
            :today-zero="(dashboardData?.coreMetrics?.todaySync ?? 0) === 0"
          />
        </div>
      </main>
    </template>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import LargeScreenLeft from './LargeScreenLeft.vue'
import LargeScreenCenter from './LargeScreenCenter.vue'
import LargeScreenRight from './LargeScreenRight.vue'
import { fetchDashboard } from '@/api/largeScreen'
import {
  THEME_OPTIONS, DEFAULT_THEME, THEME_STORAGE_KEY, paletteOf,
} from './theme'
import type { ThemeKey } from './theme'
import type { DashboardVO } from '@/types/largeScreen'

type PageState = 'loading' | 'ready' | 'error'

// 页面展示标题。菜单名称、路由与 API 契约保持不变，仅调整大屏中央展示文案。
const DISPLAY_TITLE = '数据同步观测中心'
const themeOptions = THEME_OPTIONS

const dataUpdateTime = ref<string | null>(null)
const dataStale = ref(false)
const pageState = ref<PageState>('loading')
const dashboardData = ref<DashboardVO | null>(null)

const currentDate = ref('')
const currentTime = ref('')
const currentWeekday = ref('')

const isFullscreen = ref(false)
const themeKey = ref<ThemeKey>(loadTheme())

const weekDays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
let timeTimer: ReturnType<typeof setInterval> | null = null
let pollTimer: ReturnType<typeof setInterval> | null = null
let pollActive = true
let fetchInFlight = false
// 在途期间再次要求刷新时合并为最多一次待刷新，待当前请求结束且页面仍可见时发出。
let pendingRefresh = false
let disposed = false

function loadTheme(): ThemeKey {
  try {
    const saved = localStorage.getItem(THEME_STORAGE_KEY)
    if (saved && THEME_OPTIONS.some((o) => o.value === saved)) return saved as ThemeKey
  } catch { /* localStorage 不可用时回退默认主题 */ }
  return DEFAULT_THEME
}

const rootStyle = computed<Record<string, string>>(() => {
  const p = paletteOf(themeKey.value)
  return {
    '--ls-bg-page': p.bgPage,
    '--ls-bg-panel': p.bgPanel,
    '--ls-bg-card-inner': p.bgCardInner,
    '--ls-border-panel': p.borderPanel,
    '--ls-border-glow': p.borderGlow,
    '--ls-primary': p.primary,
    '--ls-primary-soft': p.primarySoft,
    '--ls-accent-warm': p.accentWarm,
    '--ls-accent-warm-soft': p.accentWarmSoft,
    '--ls-accent-cluster': p.accentCluster,
    '--ls-accent-cluster-soft': p.accentClusterSoft,
    '--ls-status-ok': p.statusOk,
    '--ls-status-err': p.statusErr,
    '--ls-text-main': p.textMain,
    '--ls-text-sub': p.textSub,
    '--ls-text-muted': p.textMuted,
    '--ls-grid-line': p.gridLine,
    '--ls-panel-inset': p.panelInset,
    '--ls-title-grad': p.titleGrad,
    '--ls-topo-filter': p.topoFilter,
  }
})

// 北京时间：以 UTC+8 墙钟为准，避免服务器时区影响大屏时钟。
function beijingNow(): Date {
  const d = new Date()
  return new Date(d.getTime() + (d.getTimezoneOffset() + 480) * 60_000)
}

// 由自然日字符串推算星期（按 UTC 计算，避免服务器时区影响），保证星期与所显示日期同属一日。
function weekdayOfDate(dateStr: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(dateStr)
  if (!m) return ''
  const d = new Date(Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3])))
  return weekDays[d.getUTCDay()]
}

function updateClock() {
  const now = beijingNow()
  // 日期与星期优先取接口快照的最后一个自然日，保证跨午夜时与新快照同步切换。
  const trend = dashboardData.value?.sevenDayTrend
  const last = trend && trend.length > 0 ? trend[trend.length - 1] : null
  if (last && last.date) {
    currentDate.value = last.date
    // 接口缺省星期时按所显示日期推算，避免与上一自然日的星期错配。
    currentWeekday.value = last.weekday || weekdayOfDate(last.date)
  } else {
    currentDate.value = now.getFullYear() + '-' +
      String(now.getMonth() + 1).padStart(2, '0') + '-' +
      String(now.getDate()).padStart(2, '0')
    currentWeekday.value = weekDays[now.getDay()]
  }
  currentTime.value = String(now.getHours()).padStart(2, '0') + ':' +
    String(now.getMinutes()).padStart(2, '0') + ':' +
    String(now.getSeconds()).padStart(2, '0')
}

function applySnapshot(data: DashboardVO) {
  dashboardData.value = data
  dataUpdateTime.value = data.dataUpdateTime ?? null
  dataStale.value = false
  pageState.value = 'ready'
  updateClock()
}

async function loadData() {
  if (disposed) return
  if (fetchInFlight) {
    pendingRefresh = true
    return
  }
  fetchInFlight = true
  try {
    const res = await fetchDashboard()
    if (disposed) return
    // 业务 code 非 200 或缺失 data 与网络失败同等对待，不保留伪全零成功快照。
    if (!res || res.code !== 200 || !res.data) {
      throw new Error('invalid response')
    }
    applySnapshot(res.data)
  } catch {
    if (disposed) return
    if (!dashboardData.value) {
      pageState.value = 'error'
    } else {
      dataStale.value = true
    }
  } finally {
    fetchInFlight = false
    if (pendingRefresh) {
      pendingRefresh = false
      // 页面仍在可见、未卸载时才补发；再次隐藏或卸载后不补发。
      if (!disposed && !document.hidden) loadData()
    }
  }
}

function handleVisibilityChange() {
  if (document.hidden) {
    pollActive = false
  } else {
    pollActive = true
    loadData()
  }
}

function syncFullscreen() {
  isFullscreen.value = !!document.fullscreenElement
}

async function toggleFullscreen() {
  try {
    if (!document.fullscreenElement) {
      await document.documentElement.requestFullscreen?.()
    } else {
      await document.exitFullscreen?.()
    }
  } catch {
    // 进入/退出失败不改变当前布局，按钮文本由 fullscreenchange 校正。
  }
  syncFullscreen()
}

watch(themeKey, (val) => {
  try { localStorage.setItem(THEME_STORAGE_KEY, val) } catch { /* 忽略持久化失败 */ }
})

onMounted(() => {
  // Reset body/html for full-viewport dark background (standalone page only)
  const htmlEl = document.documentElement
  const bodyEl = document.body
  htmlEl.style.cssText = 'margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:#020612'
  bodyEl.style.cssText = 'margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:#020612'

  updateClock()
  timeTimer = setInterval(updateClock, 1000)
  document.addEventListener('fullscreenchange', syncFullscreen)
  document.addEventListener('visibilitychange', handleVisibilityChange)

  // 挂载时已隐藏则先不请求，恢复可见时再刷新；隐藏期不轮询。
  pollActive = !document.hidden
  if (pollActive) loadData()
  pollTimer = setInterval(() => {
    if (pollActive) loadData()
  }, 60_000)
})

onBeforeUnmount(() => {
  disposed = true
  // Restore body/html styles
  document.documentElement.style.cssText = ''
  document.body.style.cssText = ''

  if (timeTimer) { clearInterval(timeTimer); timeTimer = null }
  if (pollTimer) { clearInterval(pollTimer); pollTimer = null }
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  document.removeEventListener('fullscreenchange', syncFullscreen)
  pollActive = false
})
</script>

<style scoped>
.ls-container {
  box-sizing: border-box;
  width: 100vw;
  height: 100vh;
  /* 最小布局尺寸：窗口小于该尺寸时由 html/body 的 overflow:hidden 从右侧和底部裁切。 */
  min-width: 1440px;
  min-height: 900px;
  padding: 14px 22px 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  overflow: hidden;
  position: fixed;
  top: 0;
  left: 0;
  background-color: var(--ls-bg-page);
  background-image:
    radial-gradient(ellipse 65% 35% at 50% 0%, var(--ls-primary-soft), transparent 70%),
    radial-gradient(ellipse 45% 30% at 50% 42%, var(--ls-accent-cluster-soft), transparent 75%),
    linear-gradient(var(--ls-grid-line) 1px, transparent 1px),
    linear-gradient(90deg, var(--ls-grid-line) 1px, transparent 1px);
  background-size: 100% 100%, 100% 100%, 48px 48px, 48px 48px;
  font-family: 'Inter', 'PingFang SC', 'Microsoft YaHei', system-ui, sans-serif;
  color: var(--ls-text-main);
  transition: background-color 0.35s ease;
}

.ls-topbar {
  position: relative;
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  height: 76px;
  padding: 0 14px;
  flex-shrink: 0;
}
.ls-topbar-bg { position: absolute; inset: 0; width: 100%; height: 100%; pointer-events: none; z-index: 0; }
.ls-topbar-left, .ls-topbar-title-wrap, .ls-topbar-right { position: relative; z-index: 1; }

/* 方案 A：日期 · 星期 · 分隔线 · 时间，统一基线、等宽数字，整组垂直居中并上移，
   与下方装饰线（SVG y≈52）留出 ≥6px 净空；秒数变化不引起任何位移抖动。 */
.ls-topbar-left {
  display: flex; align-items: baseline; gap: 12px;
  align-self: center;
  padding-left: 10px; white-space: nowrap;
  font-variant-numeric: tabular-nums;
  transform: translateY(-6px);
}
.ls-date { font-size: 18px; font-weight: 500; color: var(--ls-text-main); letter-spacing: 0.5px; }
.ls-weekday { font-size: 16px; font-weight: 400; color: var(--ls-text-muted); letter-spacing: 0.5px; }
.ls-topbar-sep { align-self: center; width: 1px; height: 16px; background: var(--ls-border-glow); opacity: 0.45; border-radius: 1px; }
.ls-live-clock { font-size: 22px; font-weight: 500; line-height: 1; color: var(--ls-primary); text-shadow: 0 0 8px var(--ls-primary-soft); letter-spacing: 0.5px; opacity: 0.92; }

.ls-topbar-title-wrap { display: flex; align-items: center; justify-content: center; padding: 0 60px; height: 68px; margin-top: -8px; }
.ls-title {
  font-size: 36px; font-weight: 800; letter-spacing: 6px; line-height: 1; margin: 0; white-space: nowrap;
  background: var(--ls-title-grad); -webkit-background-clip: text; background-clip: text; color: transparent;
  filter: drop-shadow(0 0 16px var(--ls-primary-soft));
}

.ls-topbar-right { display: flex; align-items: center; justify-content: flex-end; gap: 14px; padding-right: 10px; white-space: nowrap; }
.ls-theme-control { display: inline-flex; align-items: center; gap: 6px; padding: 6px 14px; border-radius: 8px; background: var(--ls-bg-card-inner); border: 1px solid var(--ls-border-panel); color: var(--ls-text-sub); font-size: 15px; transition: all 0.2s; white-space: nowrap; }
.ls-theme-control:hover { border-color: var(--ls-border-glow); box-shadow: 0 0 12px var(--ls-primary-soft); }
.ls-theme-control select { background: transparent; border: none; color: var(--ls-text-main); font-size: 15px; font-weight: 600; outline: none; cursor: pointer; }
.ls-theme-control select option { background: #0a1730; color: #f0f7ff; }
.ls-btn-ghost { padding: 6px 14px; border-radius: 8px; background: var(--ls-bg-card-inner); border: 1px solid var(--ls-border-panel); color: var(--ls-text-sub); font-size: 14px; cursor: pointer; transition: all 0.2s; white-space: nowrap; }
.ls-btn-ghost:hover { border-color: var(--ls-border-glow); color: var(--ls-text-main); box-shadow: 0 0 12px var(--ls-primary-soft); }
.ls-update-time { font-size: 15px; color: var(--ls-text-sub); white-space: nowrap; }

.ls-state-overlay { flex: 1; display: flex; align-items: center; justify-content: center; z-index: 5; }
.ls-state-text { font-size: 20px; color: var(--ls-text-sub); }
.ls-state-error { color: var(--ls-status-err); }

.ls-stale-banner { width: 100%; text-align: center; padding: 4px 0; font-size: 13px; color: var(--ls-accent-warm); background: var(--ls-accent-warm-soft); border-bottom: 1px solid var(--ls-accent-warm); z-index: 5; }

.ls-main {
  flex: 1;
  min-height: 0;
  display: grid;
  /* 三栏比例取自 B 版原稿 .main-grid 的 460 / 1fr / 540（content 1876 时中栏恰为 844）；
     用 fr 表达同一比例，随可用宽度等比铺满。 */
  grid-template-columns: minmax(0, 460fr) minmax(0, 844fr) minmax(0, 540fr);
  gap: 16px;
  position: relative;
  z-index: 5;
}
/* 块级容器让子组件根节点以 width:auto 铺满对应栏宽（此前 display:flex 使
   子组件按内容宽度收缩，右栏图表只占约 271px、右侧留白）。 */
.ls-col { min-width: 0; min-height: 0; display: block; }
</style>
