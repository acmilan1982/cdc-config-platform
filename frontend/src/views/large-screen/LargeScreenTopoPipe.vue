<template>
  <svg
    ref="elRef"
    class="lsc-topo-links"
    :viewBox="`0 0 ${w} ${h}`"
    preserveAspectRatio="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden="true"
    :data-left-span="spanAttr(model.left)"
    :data-right-span="spanAttr(model.right)"
    :data-net-left="model.left ? (model.left.x1 - model.left.x0 + model.left.inset * 2).toFixed(1) : ''"
    :data-net-right="model.right ? (model.right.x1 - model.right.x0 + model.right.inset * 2).toFixed(1) : ''"
  >
    <defs>
      <linearGradient id="lscLinkGradL" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1600" y2="0">
        <stop offset="0%" stop-color="var(--ls-primary)" stop-opacity="0.18" />
        <stop offset="50%" stop-color="var(--ls-primary)" stop-opacity="0.85" />
        <stop offset="100%" stop-color="var(--ls-primary)" stop-opacity="0.35" />
      </linearGradient>
      <linearGradient id="lscLinkGradR" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1600" y2="0">
        <stop offset="0%" stop-color="var(--ls-primary)" stop-opacity="0.45" />
        <stop offset="55%" stop-color="var(--ls-accent-cluster)" stop-opacity="0.9" />
        <stop offset="100%" stop-color="var(--ls-accent-cluster)" stop-opacity="0.22" />
      </linearGradient>
    </defs>
    <g v-if="ready">
      <g v-if="model.left">
        <template v-for="(p, i) in pipeParts('left', model.left)" :key="'l' + i">
          <line
            v-if="p.kind === 'band'"
            :x1="p.x1" :y1="p.y" :x2="p.x2" :y2="p.y"
            stroke="url(#lscLinkGradL)" stroke-width="12" stroke-linecap="round" opacity="0.24"
          />
          <line
            v-else-if="p.kind === 'dash'"
            :x1="p.x1" :y1="p.y" :x2="p.x2" :y2="p.y"
            stroke="var(--ls-primary)" stroke-width="3" class="lsc-pipe-dash"
          />
          <path
            v-else-if="p.kind === 'curve'"
            :d="p.d" fill="none" stroke="var(--ls-primary)" stroke-width="1.8"
            :opacity="0.7" class="lsc-pipe-dash"
          />
          <path
            v-else-if="p.kind === 'arrow'"
            :d="p.d" fill="none" stroke="var(--ls-primary)" stroke-width="3"
            stroke-linecap="round" stroke-linejoin="round" :opacity="p.opacity"
          />
          <circle
            v-else-if="p.kind === 'dot'"
            r="5.5" :cy="p.y" fill="var(--ls-primary)"
          >
            <animate attributeName="cx" :from="p.x1" :to="p.x2" dur="1.7s" repeatCount="indefinite" />
          </circle>
        </template>
      </g>
      <g v-if="model.right">
        <template v-for="(p, i) in pipeParts('right', model.right)" :key="'r' + i">
          <line
            v-if="p.kind === 'band'"
            :x1="p.x1" :y1="p.y" :x2="p.x2" :y2="p.y"
            stroke="url(#lscLinkGradR)" stroke-width="12" stroke-linecap="round" opacity="0.26"
          />
          <line
            v-else-if="p.kind === 'dash'"
            :x1="p.x1" :y1="p.y" :x2="p.x2" :y2="p.y"
            stroke="var(--ls-accent-cluster)" stroke-width="3" class="lsc-pipe-dash"
          />
          <path
            v-else-if="p.kind === 'curve'"
            :d="p.d" fill="none" stroke="var(--ls-accent-cluster)" stroke-width="1.8"
            :opacity="0.7" class="lsc-pipe-dash"
          />
          <path
            v-else-if="p.kind === 'arrow'"
            :d="p.d" fill="none" stroke="var(--ls-accent-cluster)" stroke-width="3"
            stroke-linecap="round" stroke-linejoin="round" :opacity="p.opacity"
          />
          <circle
            v-else-if="p.kind === 'dot'"
            r="5.5" :cy="p.y" fill="var(--ls-accent-cluster)"
          >
            <animate attributeName="cx" :from="p.x1" :to="p.x2" dur="1.7s" repeatCount="indefinite" />
          </circle>
        </template>
      </g>
    </g>
  </svg>
</template>

<script setup lang="ts">
import { reactive, ref, computed, onMounted, onBeforeUnmount } from 'vue'

// 单块 SVG 覆盖整个拓扑舞台，按三节点「可见主体」的实际边缘绘制两段管道。
// 覆盖率按净距 90% 计算（两端各内缩 5%），拉长并加粗光带、均匀分散三枚箭头，
// 消除 R3 中管道被局限在窄列内造成的「管道过短 / 箭头集中 / 节点旁孤立箭头」。
interface Span { x0: number; x1: number; inset: number }
interface Model { left: Span | null; right: Span | null }

const elRef = ref<SVGSVGElement | null>(null)
const w = ref(0)
const h = ref(0)
const ready = ref(false)
const model = reactive<Model>({ left: null, right: null })
let ro: ResizeObserver | null = null

// 节点图片透明包围盒缓存（按 src），避免每次 resize 重复扫描大图。
const alphaCache = new Map<string, { visW: number; natW: number }>()
function alphaOf(img: HTMLImageElement) {
  const key = img.currentSrc || img.src
  const cached = alphaCache.get(key)
  if (cached) return cached
  const nW = img.naturalWidth, nH = img.naturalHeight
  if (!nW || !nH) return null
  const cv = document.createElement('canvas'); cv.width = nW; cv.height = nH
  const ctx = cv.getContext('2d')
  if (!ctx) return null
  ctx.drawImage(img, 0, 0)
  const data = ctx.getImageData(0, 0, nW, nH).data
  let minX = nW, maxX = -1
  const TH = 16
  for (let y = 0; y < nH; y++) for (let x = 0; x < nW; x++) {
    if (data[(y * nW + x) * 4 + 3] > TH) { if (x < minX) minX = x; if (x > maxX) maxX = x }
  }
  if (maxX < 0) return null
  const res = { visW: maxX - minX + 1, natW: nW }
  alphaCache.set(key, res)
  return res
}

// 返回节点可见主体在舞台坐标系下的左右边缘。
function visibleEdges(img: HTMLImageElement, originX: number) {
  const a = alphaOf(img)
  if (!a) return null
  const rect = img.getBoundingClientRect()
  const boxA = rect.width / rect.height, imgA = img.naturalWidth / img.naturalHeight
  const paintedW = boxA > imgA ? rect.height * imgA : rect.width
  const scale = paintedW / img.naturalWidth
  const vw = a.visW * scale
  const centerRel = rect.x - originX + rect.width / 2
  return { left: centerRel - vw / 2, right: centerRel + vw / 2 }
}

function compute() {
  const svg = elRef.value
  if (!svg) return
  const host = svg.parentElement
  if (!host) return
  const stageRect = svg.getBoundingClientRect()
  const originX = stageRect.x
  const Limg = host.querySelector<HTMLImageElement>('.lsc-topo-node-img.left')
  const Mimg = host.querySelector<HTMLImageElement>('.lsc-topo-node-img.mid')
  const Rimg = host.querySelector<HTMLImageElement>('.lsc-topo-node-img.right')
  if (!Limg || !Mimg || !Rimg) return
  const L = visibleEdges(Limg, originX)
  const M = visibleEdges(Mimg, originX)
  const R = visibleEdges(Rimg, originX)
  if (!L || !M || !R) return
  const INSET = 0.05
  const mk = (a: number, b: number): Span => {
    const gap = b - a
    const inset = gap * INSET
    return { x0: a + inset, x1: b - inset, inset }
  }
  model.left = mk(L.right, M.left)
  model.right = mk(M.right, R.left)
  w.value = Math.max(1, Math.round(stageRect.width))
  h.value = Math.max(1, Math.round(stageRect.height))
  ready.value = true
}

function spanAttr(s: Span | null) {
  return s ? `${s.x0.toFixed(1)}-${s.x1.toFixed(1)}` : ''
}

const cy = computed(() => h.value / 2)
const outer = computed(() => Math.max(10, Math.min(30, h.value * 0.061)))
const inner = computed(() => outer.value * 0.36)

interface Part {
  kind: 'band' | 'dash' | 'curve' | 'arrow' | 'dot'
  x1?: number; x2?: number; y?: number; d?: string; opacity?: number
}

function pipeParts(side: 'left' | 'right', s: Span): Part[] {
  const Y = cy.value
  const o = outer.value
  const i = inner.value
  const len = s.x1 - s.x0
  const aw = Math.max(6, Math.min(11, len * 0.12))
  const ah = aw * 0.9
  const parts: Part[] = [
    { kind: 'band', x1: s.x0, x2: s.x1, y: Y },
    { kind: 'dash', x1: s.x0, x2: s.x1, y: Y },
  ]
  if (side === 'left') {
    // 左段：由上/下外侧向中线收敛
    parts.push({ kind: 'curve', d: `M ${s.x0} ${Y - o} C ${s.x0 + len * 0.32} ${Y - o} ${s.x1 - len * 0.3} ${Y - i * 1.4} ${s.x1} ${Y - i}` })
    parts.push({ kind: 'curve', d: `M ${s.x0} ${Y + o} C ${s.x0 + len * 0.32} ${Y + o} ${s.x1 - len * 0.3} ${Y + i * 1.4} ${s.x1} ${Y + i}` })
  } else {
    // 右段：由中线向上下外侧扩散
    parts.push({ kind: 'curve', d: `M ${s.x0} ${Y - i} C ${s.x0 + len * 0.35} ${Y - i * 0.6} ${s.x1 - len * 0.32} ${Y - o} ${s.x1} ${Y - o}` })
    parts.push({ kind: 'curve', d: `M ${s.x0} ${Y + i} C ${s.x0 + len * 0.35} ${Y + i * 0.6} ${s.x1 - len * 0.32} ${Y + o} ${s.x1} ${Y + o}` })
  }
  // 三枚箭头沿主体中段均匀分布（0.25 / 0.5 / 0.75），避开两端节点光晕与流光点起点，
  // 解决 R3 中箭头挤在短管道中央、首尾出现孤立箭头的问题。
  const fr = [0.25, 0.5, 0.75]
  const op = [0.85, 0.95, 1]
  fr.forEach((f, k) => {
    const x = s.x0 + len * f
    parts.push({ kind: 'arrow', d: `M ${x - aw} ${Y - ah} L ${x} ${Y} L ${x - aw} ${Y + ah}`, opacity: op[k] })
  })
  parts.push({ kind: 'dot', x1: s.x0, x2: s.x1, y: Y })
  return parts
}

function measure() { compute() }

onMounted(() => {
  const svg = elRef.value
  // 等待三张节点图加载后再测量可见边缘。
  const imgs = svg?.parentElement?.querySelectorAll('img')
  imgs?.forEach((img) => {
    if (!img.complete) img.addEventListener('load', measure, { once: true })
  })
  measure()
  if (typeof ResizeObserver !== 'undefined' && svg?.parentElement) {
    ro = new ResizeObserver(() => measure())
    ro.observe(svg.parentElement)
  }
  window.addEventListener('resize', measure)
})

onBeforeUnmount(() => {
  ro?.disconnect(); ro = null
  window.removeEventListener('resize', measure)
})
</script>

<style scoped>
.lsc-topo-links {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  z-index: 1;
  pointer-events: none;
  overflow: visible;
}
.lsc-pipe-dash {
  stroke-dasharray: 12 12;
  animation: lscPipeFlow 1.2s linear infinite;
}
@keyframes lscPipeFlow {
  to { stroke-dashoffset: -48; }
}
</style>
