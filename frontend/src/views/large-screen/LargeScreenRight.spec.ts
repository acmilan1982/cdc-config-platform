import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import LargeScreenRight from './LargeScreenRight.vue'
import type { DailyTrendVO, HourlyTrendVO } from '@/types/largeScreen'

const echartsMock = vi.hoisted(() => {
  const setOption = vi.fn()
  return {
    setOption,
    // 模拟分类轴中心等距分布（首类别中心 40，带宽 70），供峰值标签避让计算使用。
    init: vi.fn(() => ({
      setOption,
      dispose: vi.fn(),
      resize: vi.fn(),
      convertToPixel: vi.fn((finder: any, value: any) => {
        if (finder && typeof finder.xAxisIndex === 'number') return 40 + Number(value) * 70
        return 0
      }),
    })),
  }
})

vi.mock('echarts', () => ({
  init: echartsMock.init,
  graphic: { LinearGradient: class { constructor() {} } },
}))

function sevenDays(): DailyTrendVO[] {
  return Array.from({ length: 7 }, (_, i) => ({
    date: `2026-12-0${i + 2}`,
    weekday: `周${i + 1}`,
    count: i * 10,
  }))
}

function hourly(): HourlyTrendVO[] {
  return Array.from({ length: 24 }, (_, h) => {
    if (h < 10) return { hour: h, count: 0, isCurrent: false }
    if (h === 10) return { hour: h, count: 18, isCurrent: true }
    return { hour: h, count: null, isCurrent: false }
  })
}

function allSeries(): any[] {
  return echartsMock.setOption.mock.calls.flatMap((c) => (c[0] as any)?.series ?? [])
}
function trendBar(): any {
  return allSeries().find((s) => s.type === 'bar' && Array.isArray(s.data) && s.data.length === 7)
}
function trendLine(): any {
  return allSeries().find((s) => s.type === 'line' && Array.isArray(s.data) && s.data.length === 7)
}
function hourlyBar(): any {
  return allSeries().find((s) => s.type === 'bar' && Array.isArray(s.data) && s.data.length === 24)
}

beforeEach(() => {
  echartsMock.setOption.mockClear()
  echartsMock.init.mockClear()
  // jsdom 未实现 canvas 2d；用等宽测量替代，避免噪声并让标签宽度可预期。
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
    font: '',
    measureText: (t: string) => ({ width: t.length * 7 }),
  } as any)
})
afterEach(() => {
  vi.clearAllMocks()
  vi.restoreAllMocks()
})

describe('LargeScreenRight 右侧趋势（R10/R13）', () => {
  it('同时渲染近 7 天柱线组合与今日分时柱两幅图', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: hourly() },
    })
    await flushPromises()
    const text = wrapper.text()
    expect(text).toContain('近 7 天同步量趋势')
    expect(text).toContain('今日同步量分时趋势')
    expect(trendBar()).toBeTruthy()
    expect(trendLine()).toBeTruthy()
    expect(hourlyBar()).toBeTruthy()
    wrapper.unmount()
  })

  it('分时柱固定 24 点：过去无数据为 0、当前小时高亮、未来 null 留空', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: hourly() },
    })
    await flushPromises()

    const opt = hourlyBar()
    const data = opt.data
    expect(data).toHaveLength(24)
    expect(data[5]).toBe(0) // 过去无数据
    expect(data[10]).toBe(18) // 当前小时
    expect(data[11]).toBeNull() // 未来留空

    // 当前与峰值重合时当前样式优先（当前=绿色状态色）
    const colorFn = opt.itemStyle.color
    expect(colorFn({ dataIndex: 10 })).toBe('#00e676')
    expect(colorFn({ dataIndex: 9 })).not.toBe('#00e676')

    // 悬浮提示：未来时段不展示零流量，过去/当前显示准确条数
    const tooltip = echartsMock.setOption.mock.calls
      .map((c) => c[0] as any)
      .find((o) => o?.series?.[0]?.data?.length === 24)?.tooltip
    const formatter = tooltip.formatter
    expect(formatter([{ axisValue: '11', value: null }])).toBe('')
    expect(formatter([{ axisValue: '10', value: 18 }])).toBe('10时：18 条')
    expect(formatter([{ axisValue: '5', value: 0 }])).toBe('5时：0 条')

    // 当前小时竖线顶部直接标注时刻（R18）；position=end 表示竖线顶端，避免与底部横轴刻度重影。
    const markLine = opt.markLine
    expect(markLine).toBeTruthy()
    expect(markLine.label.show).toBe(true)
    expect(markLine.label.position).toBe('end')
    expect(markLine.label.formatter).toBe('10时')
    expect(markLine.data[0].xAxis).toBe('10')

    // 横轴只保留一套常规刻度：当前小时不再单独着色，避免与竖线顶部标注重影（R2）
    const hourlyOpt = echartsMock.setOption.mock.calls
      .map((c) => c[0] as any)
      .find((o) => o?.series?.[0]?.data?.length === 24)
    expect(typeof hourlyOpt.xAxis.axisLabel.color).toBe('string')
    expect(hourlyOpt.xAxis.axisLabel.formatter('10')).toBe('10时')

    wrapper.unmount()
  })

  it('当前小时为零时仍在竖线上直接标注时刻（R18）', async () => {
    const data = Array.from({ length: 24 }, (_, h) => {
      if (h === 13) return { hour: h, count: 0, isCurrent: true }
      if (h < 13) return { hour: h, count: 0, isCurrent: false }
      return { hour: h, count: null, isCurrent: false }
    })
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: data },
    })
    await flushPromises()
    const opt = hourlyBar()
    expect(opt.markLine.label.show).toBe(true)
    expect(opt.markLine.label.formatter).toBe('13时')
    expect(opt.markLine.data[0].xAxis).toBe('13')
    wrapper.unmount()
  })

  it('峰值在当前之前时用峰值暖色，当前小时仍用当前色', async () => {
    const data = Array.from({ length: 24 }, (_, h) => {
      if (h === 8) return { hour: h, count: 30, isCurrent: false }
      if (h === 10) return { hour: h, count: 5, isCurrent: true }
      if (h < 10) return { hour: h, count: 0, isCurrent: false }
      return { hour: h, count: null, isCurrent: false }
    })
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: data },
    })
    await flushPromises()
    const colorFn = hourlyBar().itemStyle.color
    expect(colorFn({ dataIndex: 8 })).toBe('#ffb300') // 峰值（深蓝主题暖色）
    expect(colorFn({ dataIndex: 10 })).toBe('#00e676') // 当前小时优先
    wrapper.unmount()
  })

  it('近 7 天柱与折线均按序保留 7 点', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: hourly() },
    })
    await flushPromises()
    expect(trendBar().data).toEqual([0, 10, 20, 30, 40, 50, 60])
    expect(trendLine().data).toEqual([0, 10, 20, 30, 40, 50, 60])
    wrapper.unmount()
  })
})

describe('LargeScreenRight R26/R27', () => {
  function lastOpt(len: number): any {
    const opts = echartsMock.setOption.mock.calls
      .map((c) => c[0] as any)
      .filter((o) => o?.series?.[0]?.data?.length === len)
    return opts[opts.length - 1]
  }

  it('R26 整日零同步：中央提示带不透明遮罩、整条纵轴隐藏、仍保留当前小时顶部标记', async () => {
    const zeroHourly: HourlyTrendVO[] = Array.from({ length: 24 }, (_, h) => ({
      hour: h, count: h <= 10 ? 0 : null, isCurrent: h === 10,
    }))
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: zeroHourly, todayZero: true },
    })
    await flushPromises()
    const opt = lastOpt(24)
    const g = opt.graphic?.[0]
    expect(g?.style?.text).toBe('今日暂无同步数据')
    // 不透明底色 + 横向内边距：绿色虚线被遮罩，不穿过文字
    expect(typeof g?.style?.backgroundColor).toBe('string')
    expect(g?.style?.backgroundColor).not.toContain('rgba')
    expect(Array.isArray(g?.style?.padding)).toBe(true)
    // 整条纵轴隐藏（而非仅隐藏标签），横向分割线随之消失
    expect(opt.yAxis.show).toBe(false)
    // 当前小时顶部标记仍在
    expect(opt.series[0].markLine.label.formatter).toBe('10时')
    expect(opt.series[0].markLine.label.position).toBe('end')
    wrapper.unmount()
  })

  it('R27 分时纵轴整数万优先、小流量自适应精度', async () => {
    // 峰值 2 万 → 0,0.5,1,1.5,2
    const big = Array.from({ length: 24 }, (_, h) =>
      h <= 10
        ? { hour: h, count: h === 6 ? 20000 : 0, isCurrent: h === 10 }
        : { hour: h, count: null, isCurrent: false })
    const w1 = mount(LargeScreenRight, { props: { sevenDayTrend: sevenDays(), hourlyTrend: big } })
    await flushPromises()
    let opt = lastOpt(24)
    expect(opt.yAxis.max).toBe(20000)
    expect(opt.yAxis.interval).toBe(5000)
    expect(opt.yAxis.axisLabel.formatter(5000)).toBe('0.5')
    expect(opt.yAxis.axisLabel.formatter(10000)).toBe('1')
    w1.unmount()

    // 峰值 9000 条 → 0.2 万台阶，整数刻度去尾零
    const small = Array.from({ length: 24 }, (_, h) =>
      h <= 10
        ? { hour: h, count: h === 6 ? 9000 : 0, isCurrent: h === 10 }
        : { hour: h, count: null, isCurrent: false })
    const w2 = mount(LargeScreenRight, { props: { sevenDayTrend: sevenDays(), hourlyTrend: small } })
    await flushPromises()
    opt = lastOpt(24)
    expect(opt.yAxis.interval).toBe(2000)
    expect(opt.yAxis.axisLabel.formatter(2000)).toBe('0.2')
    expect(opt.yAxis.axisLabel.formatter(10000)).toBe('1')
    w2.unmount()
  })

  it('R27 七日纵轴固定整数万、峰值显示为「…万」', async () => {
    const trend: DailyTrendVO[] = [
      { date: '2026-12-08', weekday: '周一', count: 15466500 },
      { date: '2026-12-09', weekday: '周二', count: 9292859 },
      { date: '2026-12-10', weekday: '周三', count: 4765734 },
      { date: '2026-12-11', weekday: '周四', count: 0 },
      { date: '2026-12-12', weekday: '周五', count: 0 },
      { date: '2026-12-13', weekday: '周六', count: 0 },
      { date: '2026-12-14', weekday: '周日', count: 0 },
    ]
    const wrapper = mount(LargeScreenRight, { props: { sevenDayTrend: trend, hourlyTrend: hourly() } })
    await flushPromises()
    const opt = lastOpt(7)
    expect(opt.yAxis.interval).toBe(3000000) // 300 万台阶
    expect(opt.yAxis.max).toBe(18000000) // 1800 万
    expect(opt.yAxis.axisLabel.formatter(3000000)).toBe('300')
    expect(opt.yAxis.axisLabel.formatter(12000000)).toBe('1,200')
    const peak = trendLine().markPoint
    expect(peak.data[0].type).toBe('max')
    expect(peak.label.formatter({ value: 15466500 })).toBe('1,546.65万')
    wrapper.unmount()
  })

  it('R27 七日小数据（<1 万条）纵轴仅 0、1', async () => {
    const trend: DailyTrendVO[] = sevenDays().map((d, i) => ({ ...d, count: i === 3 ? 8000 : 0 }))
    const wrapper = mount(LargeScreenRight, { props: { sevenDayTrend: trend, hourlyTrend: hourly() } })
    await flushPromises()
    const opt = lastOpt(7)
    expect(opt.yAxis.max).toBe(10000)
    expect(opt.yAxis.interval).toBe(10000)
    expect(opt.yAxis.axisLabel.formatter(0)).toBe('0')
    expect(opt.yAxis.axisLabel.formatter(10000)).toBe('1')
    expect(trendLine().markPoint.label.formatter({ value: 8000 })).toBe('0.80万')
    wrapper.unmount()
  })
})

describe('LargeScreenRight R4-补充', () => {
  // 从所有 setOption 调用中取出峰值标签的 offset（仅局部更新调用会带 offset）。
  function peakOffsets(): number[][] {
    return echartsMock.setOption.mock.calls
      .map((c) => c[0] as any)
      .filter((o) => Array.isArray(o?.series) && o.series[1]?.markPoint?.label?.offset)
      .map((o) => o.series[1].markPoint.label.offset)
  }

  function dailyWithPeakAt(index: number, peakVal = 15466500): DailyTrendVO[] {
    return sevenDays().map((d, i) => ({ ...d, count: i === index ? peakVal : (i + 1) * 1000 }))
  }

  it('两张趋势图「单位：万条」均移至左上角', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: hourly() },
    })
    await flushPromises()
    const units = wrapper.findAll('.bsp-panel-unit')
    expect(units).toHaveLength(2)
    for (const u of units) {
      expect(u.text()).toBe('单位：万条')
      expect(u.classes()).toContain('unit-left')
    }
    wrapper.unmount()
  })

  it('第一天为峰值：标签向右偏移以避让纵轴刻度', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: dailyWithPeakAt(0), hourlyTrend: hourly() },
    })
    await flushPromises()
    expect(peakOffsets().some((o) => o[0] > 0)).toBe(true)
    wrapper.unmount()
  })

  it('最后一天为峰值：标签向左偏移避免超出绘图区', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: dailyWithPeakAt(6), hourlyTrend: hourly() },
    })
    await flushPromises()
    expect(peakOffsets().some((o) => o[0] < 0)).toBe(true)
    wrapper.unmount()
  })

  it('中间日期为峰值：默认居中（偏移为 0）', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: dailyWithPeakAt(3), hourlyTrend: hourly() },
    })
    await flushPromises()
    const offsets = peakOffsets()
    expect(offsets.length).toBeGreaterThan(0)
    expect(offsets[offsets.length - 1][0]).toBe(0)
    wrapper.unmount()
  })

  it('数据刷新导致峰值日期变化后重新计算标签位置', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: dailyWithPeakAt(3), hourlyTrend: hourly() },
    })
    await flushPromises()
    const before = peakOffsets().length
    await wrapper.setProps({ sevenDayTrend: dailyWithPeakAt(0) })
    await flushPromises()
    const after = peakOffsets()
    expect(after.length).toBeGreaterThan(before)
    expect(after[after.length - 1][0]).toBeGreaterThan(0)
    wrapper.unmount()
  })
})
