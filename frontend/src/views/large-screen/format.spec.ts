import { describe, it, expect } from 'vitest'
import { formatWan, formatWanAxis, formatRaw, formatWanTick, hourlyAxis, sevenDayAxis, formatSyncCount, formatPeakWan } from './format'

describe('formatWan 万条规则（R24/A24）', () => {
  it('A24 临界值逐项匹配', () => {
    expect(formatWan(0)).toBe('0.00')
    expect(formatWan(1)).toBe('＜0.01')
    expect(formatWan(49)).toBe('＜0.01')
    expect(formatWan(50)).toBe('＜0.01')
    expect(formatWan(99)).toBe('＜0.01')
    expect(formatWan(100)).toBe('0.01')
    expect(formatWan(149)).toBe('0.01')
    expect(formatWan(150)).toBe('0.02')
    expect(formatWan(15466500)).toBe('1,546.65')
    expect(formatWan(32792690)).toBe('3,279.27')
  })

  it('整数半进位避免浮点误差：0.015万（150 条）进位到 0.02', () => {
    // 朴素 (150/10000).toFixed(2) 会得到 "0.01"；此处必须为 0.02。
    expect(formatWan(150)).toBe('0.02')
    expect(formatWan(250)).toBe('0.03')
  })

  it('空值按 0 处理', () => {
    expect(formatWan(null)).toBe('0.00')
    expect(formatWan(undefined)).toBe('0.00')
  })
})

describe('formatPeakWan 峰值标签统一后缀（R49/A67）', () => {
  it('千分位、两位小数并追加「万」，1～99 条为「＜0.01万」', () => {
    expect(formatPeakWan(34639725)).toBe('3,463.97万')
    expect(formatPeakWan(12156432)).toBe('1,215.64万')
    expect(formatPeakWan(80)).toBe('＜0.01万')
    expect(formatPeakWan(0)).toBe('0.00万')
    expect(formatPeakWan(null)).toBe('0.00万')
  })
})

describe('formatWanAxis 纵轴刻度（按量级自适应精度）', () => {
  it('零显示为 0，其它换算为万并保留可区分精度', () => {
    expect(formatWanAxis(0)).toBe('0')
    expect(formatWanAxis(10000)).toBe('1.00')
    expect(formatWanAxis(15466500)).toBe('1,546.65')
  })

  it('小量级提高小数位以区分相邻刻度（10/30/80 条）', () => {
    const a = formatWanAxis(10)
    const b = formatWanAxis(30)
    const c = formatWanAxis(80)
    expect(a).not.toBe(b)
    expect(b).not.toBe(c)
    // 10 条 => 0.0010 万，需 4 位小数才能与 30 条的 0.0030 区分
    expect(a).toBe('0.0010')
    expect(c).toBe('0.0080')
  })
})

describe('formatRaw 精确整数', () => {
  it('千分位且不含万换算', () => {
    expect(formatRaw(12345)).toBe('12,345')
    expect(formatRaw(1)).toBe('1')
    expect(formatRaw(0)).toBe('0')
  })
})

describe('formatSyncCount 中央动态单位（R47/A65）', () => {
  const cases: [number, string, string][] = [
    [0, '0', '条'],
    [9999, '9,999', '条'],
    [10000, '1.00', '万条'],
    [34639725, '3,463.97', '万条'],
    [99999999, '10,000.00', '万条'],
    [100000000, '1.00', '亿条'],
    [154009003, '1.54', '亿条'],
  ]
  it.each(cases)('%i → %s %s', (raw, value, unit) => {
    expect(formatSyncCount(raw)).toEqual({ value, unit })
  })

  it('亿级同样整数半进位，空值按 0 条处理', () => {
    expect(formatSyncCount(154500000)).toEqual({ value: '1.55', unit: '亿条' })
    expect(formatSyncCount(null)).toEqual({ value: '0', unit: '条' })
    expect(formatSyncCount(undefined)).toEqual({ value: '0', unit: '条' })
  })
})

describe('formatWanTick 自适应刻度标签（R27）', () => {
  it('整数万带千分位、半万及更小自适应并去尾零', () => {
    expect(formatWanTick(0)).toBe('0')
    expect(formatWanTick(3000000)).toBe('300')
    expect(formatWanTick(12000000)).toBe('1,200')
    expect(formatWanTick(5000)).toBe('0.5')       // 0.5 万
    expect(formatWanTick(15000)).toBe('1.5')
    expect(formatWanTick(2000)).toBe('0.2')
    expect(formatWanTick(10000)).toBe('1')        // 去尾零，不显示 1.00
    expect(formatWanTick(1)).toBe('0.0001')       // 最小 1 条
  })
})

describe('hourlyAxis 分时纵轴（整数万优先、小流量自适应，R27）', () => {
  it('峰值 2 万 → 0.5 万台阶', () => {
    expect(hourlyAxis(20000)).toEqual({ interval: 5000, max: 20000 })
  })
  it('峰值 500 万 → 100 万整数台阶', () => {
    expect(hourlyAxis(5000000)).toEqual({ interval: 1000000, max: 5000000 })
  })
  it('小流量自适应到 0.2 万台阶', () => {
    expect(hourlyAxis(9000)).toEqual({ interval: 2000, max: 10000 })
  })
  it('极小流量：间隔不低于 1 条', () => {
    const a = hourlyAxis(1)
    expect(a.interval).toBe(1)
    expect(a.max).toBeGreaterThanOrEqual(1)
  })
})

describe('sevenDayAxis 七日纵轴（固定整数万，R27）', () => {
  it('大值：300 万台阶、上限 1800 万', () => {
    expect(sevenDayAxis(15466500)).toEqual({ interval: 3000000, max: 18000000 })
  })
  it('小于 1 万条：固定 0..1 万（仅 0、1）', () => {
    expect(sevenDayAxis(8000)).toEqual({ interval: 10000, max: 10000 })
    expect(sevenDayAxis(0)).toEqual({ interval: 10000, max: 10000 })
  })

  // REVIEW-R1 修订01：步长必须是 1 万的正整数倍，覆盖实际最大值，上限为步长整数倍，显示刻度为整数万。
  const reviewCases = [0, 1, 9999, 10000, 10001, 15000, 20000, 30000, 37500, 40000, 50000, 15466500]
  it.each(reviewCases)('maxRaw=%i：步长 ≥1 万且为 1 万整数倍，上限覆盖最大值并为步长整数倍', (maxRaw) => {
    const { interval, max } = sevenDayAxis(maxRaw)
    expect(interval).toBeGreaterThanOrEqual(10000)
    expect(interval % 10000).toBe(0)
    expect(max).toBeGreaterThanOrEqual(maxRaw)
    expect(max % interval).toBe(0)
    // 实际绘制的每个刻度换算为万后必须为整数（无小数万刻度）。
    expect(interval / 10000).toBe(Math.round(interval / 10000))
    for (let t = 0; t <= max; t += interval) {
      expect(Number.isInteger(t / 10000)).toBe(true)
    }
  })

  it('10000 条走 0..1 万（不产生 0.2 万刻度）', () => {
    expect(sevenDayAxis(10000)).toEqual({ interval: 10000, max: 10000 })
  })
  it('15000/20000/30000 条不再出现 0.3/0.5 万小数刻度', () => {
    expect(sevenDayAxis(15000).interval).toBe(10000)
    expect(sevenDayAxis(20000).interval).toBe(10000)
    expect(sevenDayAxis(30000).interval).toBe(10000)
    expect(sevenDayAxis(30000)).toEqual({ interval: 10000, max: 30000 })
  })
})
