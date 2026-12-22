<template>
  <div class="lsc-container">
    <LargeScreenPanel title="全局采集链路" body-class="lsc-chain-body">
      <div class="lsc-center-hero-kpis">
        <div class="lsc-hero-kpi">
          <div class="lsc-hero-kpi-label">今日同步量</div>
          <div class="lsc-hero-kpi-num" :title="`${formatRaw(metrics.todaySync)} 条`">
            <span>{{ todaySyncDisplay.value }}</span><span class="lsc-hero-kpi-unit">{{ todaySyncDisplay.unit }}</span>
          </div>
        </div>
        <div class="lsc-hero-divider"></div>
        <div class="lsc-hero-kpi right-kpi">
          <div class="lsc-hero-kpi-label">累计同步量</div>
          <div class="lsc-hero-kpi-num warm" :title="`${formatRaw(metrics.cumulativeSync)} 条`">
            <span>{{ cumulativeSyncDisplay.value }}</span><span class="lsc-hero-kpi-unit">{{ cumulativeSyncDisplay.unit }}</span>
          </div>
        </div>
      </div>

      <div class="lsc-topology-stage">
        <LargeScreenTopoPipe />
        <div class="lsc-topology-img-wrap">
          <img class="lsc-topo-node-img left" src="@/assets/large-screen/b/topo-left.png" alt="源端机构" />
          <img class="lsc-topo-node-img mid" src="@/assets/large-screen/b/topo-mid.png" alt="采集节点" />
          <img class="lsc-topo-node-img right" src="@/assets/large-screen/b/topo-right.png" alt="目标库集群" />
        </div>
        <div class="lsc-topology-labels">
          <div class="lsc-topology-label-item lsc-label-1">源端机构</div>
          <div class="lsc-topology-label-item lsc-label-2">采集节点</div>
          <div class="lsc-topology-label-item lsc-label-3">目标库集群</div>
        </div>
      </div>

      <div class="lsc-triple-kpi-row">
        <div class="lsc-triple-box dual">
          <div>
            <div class="lsc-triple-label">接入机构数</div>
            <div class="lsc-triple-num">{{ fmtNum(coverage.institutionCount) }}</div>
          </div>
          <div class="lsc-triple-divider"></div>
          <div>
            <div class="lsc-triple-label">订阅表数</div>
            <div class="lsc-triple-num">{{ fmtNum(coverage.subscribeTableCount) }}</div>
          </div>
        </div>
        <div class="lsc-triple-box probe">
          <div>
            <div class="lsc-triple-label">探针数量</div>
            <div class="lsc-triple-num">{{ fmtNum(coverage.clientCount) }}</div>
          </div>
        </div>
        <div class="lsc-triple-box target">
          <div>
            <div class="lsc-triple-label">目标库数量</div>
            <div class="lsc-triple-num" data-testid="target-db-count">{{ fmtNum(coverage.targetDbCount) }}</div>
          </div>
        </div>
      </div>
    </LargeScreenPanel>

    <LargeScreenPanel title="今日目标库同步量" body-class="lsc-table-body">
      <div v-if="targetList.length === 0" class="lsc-empty" data-testid="target-empty">暂无目标库</div>
      <div v-else ref="tableWrapRef" class="lsc-table-wrap">
        <table class="lsc-table" data-testid="target-list">
          <colgroup>
            <col class="lsc-col-name" />
            <col class="lsc-col-num" />
            <col class="lsc-col-num" />
            <col class="lsc-col-num" />
          </colgroup>
          <thead ref="theadRef">
            <tr>
              <th>目标库名称</th>
              <th class="num">成功量（万条）</th>
              <th class="num">错误量（条）</th>
              <th class="num">同步量（万条）</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="item in visibleTargetList"
              :key="item.key"
              :data-target-id="item.key"
              :class="{ 'lsc-active-row': item.key === activeKey }"
            >
              <td class="lsc-td-name" :title="item.name">{{ item.name }}</td>
              <td class="num lsc-td-success" :title="`${formatRaw(item.successCount)} 条`">{{ formatWan(item.successCount) }}</td>
              <td class="num" :class="{ 'lsc-td-error': (item.errorCount || 0) > 0 }" :title="`${formatRaw(item.errorCount)} 条`">{{ formatRaw(item.errorCount) }}</td>
              <td class="num lsc-td-total" :title="`${formatRaw(item.totalCount)} 条`">{{ formatWan(item.totalCount) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </LargeScreenPanel>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, nextTick, onMounted, onBeforeUnmount } from 'vue'
import LargeScreenPanel from './LargeScreenPanel.vue'
import LargeScreenTopoPipe from './LargeScreenTopoPipe.vue'
import { formatWan, formatRaw, formatSyncCount } from './format'
import type { ThemeKey } from './theme'
import type { CoreMetricsVO, CoverageStatsVO, TopItemVO } from '@/types/largeScreen'

const props = defineProps<{
  coreMetrics: CoreMetricsVO | null
  coverageStats: CoverageStatsVO | null
  targetDatabases: TopItemVO[]
  theme?: ThemeKey
}>()

const metrics = computed(() => props.coreMetrics || {
  todaySync: 0, cumulativeSync: 0, todaySuccess: 0, todayError: 0, todaySuccessRate: 0,
} as CoreMetricsVO)

const todaySyncDisplay = computed(() => formatSyncCount(metrics.value.todaySync))
const cumulativeSyncDisplay = computed(() => formatSyncCount(metrics.value.cumulativeSync))

const coverage = computed(() => props.coverageStats || {
  institutionCount: 0, clientCount: 0, sourceDbCount: 0, targetDbCount: 0, subscribeTableCount: 0,
} as CoverageStatsVO)

const targetList = computed(() => props.targetDatabases)

// 高亮当日同步量最大的目标库（与原稿 active-row 一致）。
const activeKey = computed(() => {
  let best: TopItemVO | null = null
  for (const item of targetList.value) {
    if ((item.totalCount || 0) > 0 && (!best || (item.totalCount || 0) > (best.totalCount || 0))) best = item
  }
  return best?.key ?? ''
})

// ---- 目标库表格：不滚动、不设 5 行上限；仅渲染按接口顺序可完整容纳的整行 ----
const tableWrapRef = ref<HTMLElement | null>(null)
const theadRef = ref<HTMLElement | null>(null)
// null 表示未能度量（如无布局的测试环境）：渲染全部，避免误裁；有布局时按可用高度裁定完整行数。
const visibleCount = ref<number | null>(null)
let ro: ResizeObserver | null = null

const visibleTargetList = computed(() => {
  const list = targetList.value
  if (visibleCount.value == null) return list
  return list.slice(0, Math.max(0, visibleCount.value))
})

function measure() {
  const wrap = tableWrapRef.value
  if (!wrap) return
  const avail = wrap.clientHeight
  const headH = theadRef.value?.offsetHeight ?? 0
  const firstRow = wrap.querySelector('tbody tr') as HTMLElement | null
  const rowH = firstRow?.offsetHeight ?? 0
  if (avail <= 0 || rowH <= 0) {
    visibleCount.value = null
    return
  }
  // 只显示可完整容纳的整行；超出部分省略，不滚动、不截断半行。
  visibleCount.value = Math.max(0, Math.floor((avail - headH) / rowH))
}

watch(targetList, () => { nextTick(measure) }, { deep: true })
watch(tableWrapRef, (el, prev) => {
  if (prev && ro) ro.unobserve(prev)
  if (el && ro) { ro.observe(el); nextTick(measure) }
})

onMounted(() => {
  if (typeof ResizeObserver !== 'undefined') {
    ro = new ResizeObserver(() => measure())
    if (tableWrapRef.value) ro.observe(tableWrapRef.value)
  }
  nextTick(measure)
})

onBeforeUnmount(() => {
  ro?.disconnect()
  ro = null
})

function fmtNum(v: number | undefined | null): string { return v == null ? '0' : v.toLocaleString() }

</script>

<style scoped>
.lsc-container { height: 100%; display: grid; grid-template-rows: 59fr 41fr; gap: 16px; min-height: 0; }

.lsc-chain-body { padding-top: 2px; }
.lsc-center-hero-kpis { display: grid; grid-template-columns: minmax(0, 1fr) 1px minmax(0, 1fr); column-gap: 30px; align-items: center; width: 100%; padding: 0; flex-shrink: 0; }
.lsc-hero-divider { width: 1px; height: 46px; background: rgba(140, 195, 255, 0.28); }
.lsc-hero-kpi { display: flex; flex-direction: column; align-items: center; justify-content: center; min-width: 0; text-align: center; }
.lsc-hero-kpi-label { font-size: 15px; color: var(--ls-text-sub); margin-bottom: 2px; }
.lsc-hero-kpi-num { display: inline-flex; align-items: baseline; justify-content: center; font-size: 40px; font-weight: 800; color: var(--ls-primary); text-shadow: 0 0 20px var(--ls-primary-soft); font-variant-numeric: tabular-nums; line-height: 1.05; }
.lsc-hero-kpi-num.warm { color: var(--ls-accent-warm); text-shadow: 0 0 20px var(--ls-accent-warm-soft); }
.lsc-hero-kpi-num :deep(.lsc-hero-kpi-unit) { font-size: 16px; font-weight: 500; color: var(--ls-text-sub); margin-left: 6px; }

/* 拓扑区：图像铺满整段，名称绝对定位叠在底部，收紧名称与节点的间距，
   并把腾出的行高让给可见主体（R19）。三节点与两条流光分列在同一网格里。 */
.lsc-topology-stage {
  position: relative; flex: 1; min-height: 0;
  --lsc-link-w: clamp(44px, 5%, 100px);
  --lsc-topo-cols: minmax(0, 1fr) var(--lsc-link-w) minmax(0, 1.12fr) var(--lsc-link-w) minmax(0, 1fr);
}
.lsc-topology-img-wrap {
  position: absolute; inset: 0; z-index: 2; display: grid;
  grid-template-columns: var(--lsc-topo-cols);
  grid-template-rows: 100%;
  align-items: center; justify-items: center; padding: 0 6px;
}
.lsc-topo-node-img {
  position: relative; z-index: 2;
  max-width: 100%; max-height: 100%; height: 100%; width: auto;
  object-fit: contain;
  filter: var(--ls-topo-filter) brightness(1.06) drop-shadow(0 0 18px var(--ls-primary-soft));
  transition: filter 0.35s ease; pointer-events: none;
}
.lsc-topo-node-img.left { grid-column: 1; }
.lsc-topo-node-img.mid { grid-column: 3; height: 100%; }
.lsc-topo-node-img.right { grid-column: 5; filter: var(--ls-topo-filter) brightness(1.06) drop-shadow(0 0 18px var(--ls-accent-cluster-soft)); }

/* 两段连线由覆盖整个拓扑舞台的 SVG 绘制（R25），按节点可见边缘横跨净距；
   网格第 2、4 列仅作节点间距保留，节点尺寸与位置维持 R3 不变。 */

.lsc-topology-labels {
  position: absolute; left: 0; right: 0; bottom: 2px; z-index: 3;
  display: grid;
  grid-template-columns: var(--lsc-topo-cols);
  padding: 0 6px; text-align: center; pointer-events: none;
}
.lsc-topology-label-item { font-size: 18px; line-height: 1.1; font-weight: 700; letter-spacing: 1.5px; color: var(--ls-text-main); text-shadow: 0 2px 10px rgba(0, 0, 0, 0.95); white-space: nowrap; }
.lsc-label-1 { grid-column: 1 / 2; }
.lsc-label-2 { grid-column: 3 / 4; }
.lsc-label-3 { grid-column: 5 / 6; }

.lsc-triple-kpi-row { display: grid; grid-template-columns: repeat(3, 1fr); gap: 16px; margin-top: 4px; flex-shrink: 0; }
.lsc-triple-box { background: var(--ls-bg-card-inner); border: 1px solid var(--ls-border-panel); border-radius: 10px; padding: 7px 16px; display: flex; align-items: center; justify-content: center; text-align: center; }
.lsc-triple-box.dual { display: grid; grid-template-columns: 1fr 1px 1fr; align-items: center; }
.lsc-triple-divider { width: 1px; height: 38px; background: rgba(255, 255, 255, 0.16); }
.lsc-triple-box.probe { border-color: var(--ls-border-glow); box-shadow: inset 0 0 22px var(--ls-primary-soft); }
.lsc-triple-box.target { border-color: var(--ls-accent-cluster); background: var(--ls-accent-cluster-soft); box-shadow: inset 0 0 22px var(--ls-accent-cluster-soft); }
.lsc-triple-label { font-size: 14px; color: var(--ls-text-sub); margin-bottom: 2px; }
.lsc-triple-num { font-size: 26px; font-weight: 800; color: var(--ls-primary); font-variant-numeric: tabular-nums; }
.lsc-triple-box.target .lsc-triple-num { color: var(--ls-accent-cluster); }

.lsc-table-body { padding-top: 0; }
/* 表格不滚动：超出可视高度的行由渲染层省略，不用滚动条。 */
.lsc-table-wrap { flex: 1; min-height: 0; overflow: hidden; }
.lsc-empty { text-align: center; padding-top: 20px; color: var(--ls-text-muted); font-size: 14px; }
.lsc-table { width: 100%; table-layout: fixed; border-collapse: collapse; font-size: 15px; }
.lsc-col-name { width: 36%; }
.lsc-col-num { width: 21.3333%; }
.lsc-table th { position: sticky; top: 0; z-index: 1; text-align: left; padding: 8px 14px; font-size: 14px; font-weight: 600; color: var(--ls-text-sub); background: var(--ls-bg-card-inner); border-bottom: 1px solid var(--ls-border-panel); white-space: nowrap; }
.lsc-table th.num, .lsc-table td.num { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
.lsc-table td { padding: 8px 14px; border-bottom: 1px solid rgba(255, 255, 255, 0.05); color: var(--ls-text-sub); }
.lsc-table tr:hover { background: rgba(255, 255, 255, 0.04); }
.lsc-table tr.lsc-active-row { background: linear-gradient(90deg, var(--ls-primary-soft), var(--ls-accent-cluster-soft)); outline: 1px solid var(--ls-border-glow); outline-offset: -1px; }
.lsc-table tr.lsc-active-row td { color: var(--ls-text-main); font-weight: 700; }
.lsc-td-name { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.lsc-td-success { color: var(--ls-status-ok); }
.lsc-table td.lsc-td-error { color: var(--ls-status-err); }
.lsc-table tr.lsc-active-row td.lsc-td-error { color: var(--ls-status-err); }
.lsc-td-total { color: var(--ls-primary); font-weight: 700; }
</style>
