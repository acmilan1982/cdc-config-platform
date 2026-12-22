// 大屏「万条」显示工具（R24）。仅用于展示；图形绘制与告警判断一律使用原始条数。
// 规则：0 → 0.00；1～99 条 → ＜0.01；其余四舍五入到两位小数（每 100 条 = 0.01 万）并加千分位。
// 为避免浮点误差（如 0.015.toFixed(2) = "0.01"），全程用整数「百分之一万」为单位做半进位。

const FULLWIDTH_LT = '＜' // U+FF1C，全角小于号，符合需求文案「＜0.01」

export function formatWan(raw: number | null | undefined): string {
  if (raw == null || !Number.isFinite(raw)) return '0.00'
  const n = Math.trunc(raw)
  if (n === 0) return '0.00'
  const sign = n < 0 ? '-' : ''
  const abs = Math.abs(n)
  // 1～99 条：不足 0.01 万，统一显示为「＜0.01」。
  if (abs < 100) return `${sign}${FULLWIDTH_LT}0.01`
  // 以「0.01 万」= 100 条 为整数单位做半进位；先取整百商与余数。
  const q = Math.floor(abs / 100)
  const r = abs % 100
  let hundredths = q
  if (r >= 50) hundredths += 1
  const whole = Math.floor(hundredths / 100)
  const frac = hundredths % 100
  const wholeStr = whole.toLocaleString('en-US')
  const fracStr = String(frac).padStart(2, '0')
  return `${sign}${wholeStr}.${fracStr}`
}

// R49：峰值标签统一格式：万条两位小数并追加「万」，1～99 条显示「＜0.01万」。
export function formatPeakWan(raw: number | null | undefined): string {
  return `${formatWan(raw)}万`
}

// 纵轴刻度：把原始条数换算成「万」并带单位前缀（单位由面板标题标注，刻度不带单位）。
// 按量级自适应小数位，最多 4 位，保证相邻刻度可区分（DESIGN R3）。
export function formatWanAxis(raw: number | null | undefined): string {
  if (raw == null || !Number.isFinite(raw)) return '0'
  if (raw === 0) return '0'
  const v = raw / 10000
  const a = Math.abs(v)
  let d: number
  if (a >= 1) d = 2
  else if (a >= 0.1) d = 3
  else if (a >= 0.01) d = 4
  else d = 4
  const rounded = Number(v.toFixed(d))
  return rounded.toLocaleString('en-US', {
    minimumFractionDigits: d,
    maximumFractionDigits: d,
  })
}

// 原始整数条数的精确显示（悬停/今日同步概况保留精确值），千分位 + 条。
export function formatRaw(raw: number | null | undefined): string {
  if (raw == null || !Number.isFinite(raw)) return '0'
  return Math.trunc(raw).toLocaleString('en-US')
}

export interface FormattedSyncCount {
  value: string
  unit: '条' | '万条' | '亿条'
}

// R47：中央核心指标按原始非负整数各自选单位：<1 万 → 条；1 万～99,999,999 → 万条；≥1 亿 → 亿条。
export function formatSyncCount(raw: number | null | undefined): FormattedSyncCount {
  const n = raw == null || !Number.isFinite(raw) ? 0 : Math.trunc(raw)
  const abs = Math.abs(n)
  if (abs < 10000) return { value: formatRaw(n), unit: '条' }
  if (abs < 100000000) return { value: formatWan(n), unit: '万条' }
  const sign = n < 0 ? '-' : ''
  const q = Math.floor(abs / 1000000)
  const r = abs % 1000000
  const hundredths = q + (r >= 500000 ? 1 : 0)
  const whole = Math.floor(hundredths / 100)
  const frac = hundredths % 100
  return {
    value: `${sign}${whole.toLocaleString('en-US')}.${String(frac).padStart(2, '0')}`,
    unit: '亿条',
  }
}

// 纵轴刻度标签（R27）：原始条数 → 万，按刻度值自适应小数位（最多 4 位，最小 1 条 = 0.0001 万），
// 去除末尾多余 0，整数部分带千分位。整数万刻度显示为「300 / 1,200」，半万刻度显示为「0.5 / 1.5」。
export function formatWanTick(raw: number | null | undefined): string {
  if (raw == null || !Number.isFinite(raw) || raw === 0) return '0'
  const v = raw / 10000
  return Number(v.toFixed(4)).toLocaleString('en-US', { maximumFractionDigits: 4 })
}

// 在给定「整洁乘子」集合中选取最接近目标比值者，用于生成不跳变的等距刻度。
function pickNice(mult: number, opts: number[]): number {
  let best = opts[0]
  let bestD = Infinity
  for (const o of opts) {
    const d = Math.abs(o - mult)
    if (d < bestD) { bestD = d; best = o }
  }
  return best
}

// 以 base = 10^exp 量级、目标约 targetTicks 段，生成 {interval, max}（单位与 maxVal 一致）。
function niceScale(maxVal: number, opts: number[], targetTicks: number): { interval: number; max: number } {
  const target = maxVal / targetTicks
  const exp = Math.floor(Math.log10(target))
  const base = Math.pow(10, exp)
  const step = pickNice(target / base, opts) * base
  const max = Math.ceil(maxVal / step) * step
  return { interval: step, max }
}

// 分时趋势纵轴（R27）：间隔取 1/2/5 × 10^n 条，数值较大时天然为整数万，小流量时自适应到 0.5、0.2…
// 直至 1 条（0.0001 万，最多 4 位小数）。返回原始条数单位的 {interval, max}，用于绘制真实柱高。
export function hourlyAxis(maxRaw: number): { interval: number; max: number } {
  if (!(maxRaw > 0) || !Number.isFinite(maxRaw)) return { interval: 1, max: 1 }
  const s = niceScale(maxRaw, [1, 2, 5, 10], 5)
  // 最小刻度 1 条，避免出现 0.0001 万以下的刻度。
  if (s.interval < 1) return { interval: 1, max: Math.max(1, Math.ceil(maxRaw)) }
  return s
}

// 七日趋势纵轴（R27）：步长必须是 1 万条（10000）的正整数倍，上限覆盖实际最大值且为步长整数倍。
// 少于或等于 1 万条时固定 0..1 万（步长 1 万，仅显示 0、1）。
// 大数据量沿用 1/2/3/5 × 10^k 万的整洁台阶；小数据量把不足 1 万的台阶取整为 1 万，避免出现小数万刻度。
export function sevenDayAxis(maxRaw: number): { interval: number; max: number } {
  if (!(maxRaw >= 10000)) return { interval: 10000, max: 10000 }
  const maxWan = maxRaw / 10000
  const target = maxWan / 5
  const exp = Math.floor(Math.log10(target))
  const base = Math.pow(10, exp)
  // 先取整洁台阶（万），再规整为 ≥1 的整数万，确保 interval 为 1 万的正整数倍。
  const rawStep = pickNice(target / base, [1, 2, 3, 5, 10]) * base
  const stepWan = Math.max(1, Math.round(rawStep))
  const maxWanCeil = Math.ceil(maxWan / stepWan) * stepWan
  return { interval: stepWan * 10000, max: maxWanCeil * 10000 }
}
