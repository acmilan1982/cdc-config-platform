import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import LargeScreenRight from './LargeScreenRight.vue'
import type { DailyTrendVO, HourlyTrendVO } from '@/types/largeScreen'

const echartsMock = vi.hoisted(() => {
  const setOption = vi.fn()
  return {
    setOption,
    init: vi.fn(() => ({ setOption, dispose: vi.fn(), resize: vi.fn() })),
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

function barOption(): any {
  return echartsMock.setOption.mock.calls
    .map((c) => c[0] as any)
    .find((o) => o?.series?.[0]?.type === 'bar')
}

function lineOption(): any {
  return echartsMock.setOption.mock.calls
    .map((c) => c[0] as any)
    .find((o) => o?.series?.[0]?.type === 'line')
}

beforeEach(() => {
  echartsMock.setOption.mockClear()
  echartsMock.init.mockClear()
})
afterEach(() => {
  vi.clearAllMocks()
})

describe('LargeScreenRight 右侧趋势（R10）', () => {
  it('同时渲染近 7 天折线与今日分时柱两幅图', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: hourly() },
    })
    await flushPromises()
    const text = wrapper.text()
    expect(text).toContain('近 7 天同步量趋势')
    expect(text).toContain('今日同步量分时趋势')
    expect(lineOption()).toBeTruthy()
    expect(barOption()).toBeTruthy()
    wrapper.unmount()
  })

  it('分时柱固定 24 点：过去无数据为 0、当前小时高亮、未来 null 留空', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: hourly() },
    })
    await flushPromises()

    const opt = barOption()
    const data = opt.series[0].data
    expect(data).toHaveLength(24)
    expect(data[5]).toBe(0) // 过去无数据
    expect(data[10]).toBe(18) // 当前小时
    expect(data[11]).toBeNull() // 未来留空

    // 当前小时不同亮度
    const colorFn = opt.series[0].itemStyle.color
    expect(colorFn({ dataIndex: 10 })).toBe('#00f0ff')
    expect(colorFn({ dataIndex: 9 })).not.toBe('#00f0ff')

    // 悬浮提示：未来时段不展示零流量，过去/当前显示准确条数
    const formatter = opt.tooltip.formatter
    expect(formatter([{ axisValue: '11', value: null }])).toBe('')
    expect(formatter([{ axisValue: '10', value: 18 }])).toBe('10时：18 条')
    expect(formatter([{ axisValue: '5', value: 0 }])).toBe('5时：0 条')

    wrapper.unmount()
  })

  it('近 7 天折线数据按序保留 7 点', async () => {
    const wrapper = mount(LargeScreenRight, {
      props: { sevenDayTrend: sevenDays(), hourlyTrend: hourly() },
    })
    await flushPromises()
    const opt = lineOption()
    expect(opt.series[0].data).toEqual([0, 10, 20, 30, 40, 50, 60])
    wrapper.unmount()
  })
})
