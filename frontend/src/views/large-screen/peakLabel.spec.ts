import { describe, it, expect } from 'vitest'
import { computePeakLabelDx } from './peakLabel'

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
