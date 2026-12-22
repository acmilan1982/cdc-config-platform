import { describe, it, expect } from 'vitest'
import { computePeakLabelDx, computeHourlyPeakLabelDx } from './peakLabel'

describe('computePeakLabelDx 峰值标签边界避让（R4-补充01）', () => {
  const plotLeft = 0
  const plotRight = 600
  const clear = 12

  it('第一天为峰值：中心贴左边界时向右偏移，标签左缘保留 clear 净距', () => {
    const dx = computePeakLabelDx(20, plotLeft, plotRight, 100, clear)
    expect(dx).toBeGreaterThan(0)
    expect(20 - 50 + dx).toBeCloseTo(plotLeft + clear)
  })

  it('最后一天为峰值：中心贴右边界时向左偏移，标签右缘保留 clear 净距', () => {
    const dx = computePeakLabelDx(580, plotLeft, plotRight, 100, clear)
    expect(dx).toBeLessThan(0)
    expect(580 + 50 + dx).toBeCloseTo(plotRight - clear)
  })

  it('中间日期为峰值：空间充足时默认居中（偏移为 0）', () => {
    expect(computePeakLabelDx(300, plotLeft, plotRight, 100, clear)).toBe(0)
  })

  it('中间日期但标签过宽触及边界时仍执行边界检查', () => {
    expect(computePeakLabelDx(40, plotLeft, plotRight, 100, clear)).toBeGreaterThan(0)
    expect(computePeakLabelDx(560, plotLeft, plotRight, 100, clear)).toBeLessThan(0)
  })

  it('非法几何或零宽绘图区返回 0', () => {
    expect(computePeakLabelDx(NaN, 0, 600, 100, 12)).toBe(0)
    expect(computePeakLabelDx(300, 600, 0, 100, 12)).toBe(0)
    expect(computePeakLabelDx(300, 0, 600, NaN, 12)).toBe(0)
  })
})

describe('computeHourlyPeakLabelDx 分时峰值标签避让（R49）', () => {
  const plotLeft = 0
  const plotRight = 600
  const clear = 12

  it('不与当前小时重合时沿用普通峰值边界避让', () => {
    expect(computeHourlyPeakLabelDx(20, plotLeft, plotRight, 100, null, clear))
      .toBe(computePeakLabelDx(20, plotLeft, plotRight, 100, clear))
    expect(computeHourlyPeakLabelDx(580, plotLeft, plotRight, 100, null, clear))
      .toBe(computePeakLabelDx(580, plotLeft, plotRight, 100, clear))
    expect(computeHourlyPeakLabelDx(300, plotLeft, plotRight, 40, null, clear)).toBe(0)
  })

  it('与当前小时重合时错开时间标记：中间及首小时优先放右侧，末小时放左侧', () => {
    const labelWidth = 40
    const markerWidth = 30
    const expected = markerWidth / 2 + 4 + labelWidth / 2

    const mid = computeHourlyPeakLabelDx(300, plotLeft, plotRight, labelWidth, markerWidth, clear)
    expect(mid).toBe(expected)
    // 峰值标签左缘在时间标记右缘之外，且保持在绘图区净距内
    expect(300 + mid - labelWidth / 2).toBeGreaterThanOrEqual(300 + markerWidth / 2)

    const first = computeHourlyPeakLabelDx(20, plotLeft, plotRight, labelWidth, markerWidth, clear)
    expect(first).toBe(expected)
    expect(20 + first - labelWidth / 2).toBeGreaterThanOrEqual(plotLeft + clear)

    const last = computeHourlyPeakLabelDx(580, plotLeft, plotRight, labelWidth, markerWidth, clear)
    expect(last).toBe(-expected)
    expect(580 + last + labelWidth / 2).toBeLessThanOrEqual(plotRight - clear)
  })

  it('非法几何返回 0', () => {
    expect(computeHourlyPeakLabelDx(NaN, 0, 600, 40, 30, 12)).toBe(0)
    expect(computeHourlyPeakLabelDx(300, 600, 0, 40, 30, 12)).toBe(0)
    expect(computeHourlyPeakLabelDx(300, 0, 600, NaN, 30, 12)).toBe(0)
  })

  it('相邻小时标记发生水平重叠时向远离标记一侧错开，并保留间隙', () => {
    const labelWidth = 44
    const markerWidth = 30
    const gap = 4

    // 当前小时在峰值右侧（10 时 vs 9 时）：峰值标签向左让开
    const markerRightOfPeak = computeHourlyPeakLabelDx(100, plotLeft, plotRight, labelWidth, markerWidth, clear, gap, 120)
    expect(markerRightOfPeak).toBeLessThan(0)
    expect(100 + markerRightOfPeak + labelWidth / 2).toBe(120 - markerWidth / 2 - gap)

    // 当前小时在峰值左侧（9 时 vs 10 时）：峰值标签向右让开
    const markerLeftOfPeak = computeHourlyPeakLabelDx(120, plotLeft, plotRight, labelWidth, markerWidth, clear, gap, 100)
    expect(markerLeftOfPeak).toBeGreaterThan(0)
    expect(120 + markerLeftOfPeak - labelWidth / 2).toBe(100 + markerWidth / 2 + gap)

    // 距离较远无水平重叠时保持普通边界避让
    expect(computeHourlyPeakLabelDx(100, plotLeft, plotRight, labelWidth, markerWidth, clear, gap, 300))
      .toBe(computePeakLabelDx(100, plotLeft, plotRight, labelWidth, clear))
  })
})
