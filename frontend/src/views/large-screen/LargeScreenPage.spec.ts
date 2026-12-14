import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import LargeScreenPage from './LargeScreenPage.vue'
import type { DashboardVO } from '@/types/largeScreen'

vi.mock('@/api/largeScreen', () => ({ fetchDashboard: vi.fn() }))
vi.mock('echarts', () => ({
  // convertToPixel 返回 0 → 峰值标签避让在页面级用例中不施加偏移（几何无效时提前返回）。
  init: vi.fn(() => ({ setOption: vi.fn(), dispose: vi.fn(), resize: vi.fn(), convertToPixel: vi.fn(() => 0) })),
  graphic: { LinearGradient: class { constructor() {} } },
}))

import { fetchDashboard } from '@/api/largeScreen'
const mockedFetch = vi.mocked(fetchDashboard)

function trend7(lastDate = '2026-12-08', lastWeekday = '周一') {
  return Array.from({ length: 7 }, (_, i) => ({
    date: i === 6 ? lastDate : `2026-12-0${i + 2}`,
    weekday: i === 6 ? lastWeekday : '周一',
    count: i,
  }))
}

function snapshot(over: Partial<DashboardVO> = {}): DashboardVO {
  return {
    title: '镜像数据采集统计',
    subtitle: '',
    dataUpdateTime: '2026-12-08 10:20:30',
    dataStatus: 'PARTIAL',
    coreMetrics: { todaySync: 10, cumulativeSync: 100, todaySuccess: 8, todayError: 2, todaySuccessRate: 80 },
    coverageStats: { institutionCount: 2, clientCount: 3, sourceDbCount: 2, targetDbCount: 1, subscribeTableCount: 4 },
    cumulativeRatio: { successCount: 100, errorCount: 0 },
    todayRatio: { successCount: 8, errorCount: 2 },
    todayErrorInstitutionCount: 1,
    sevenDayTrend: trend7(),
    todayHourlyTrend: Array.from({ length: 24 }, (_, h) => ({
      hour: h, count: h < 10 ? 0 : h === 10 ? 5 : null, isCurrent: h === 10,
    })),
    todaySourceDatabases: [
      { rank: 1, key: 'S1', name: '机构甲', successCount: 8, errorCount: 2, totalCount: 10 },
    ],
    todayTargetDatabases: [
      { rank: 1, key: 'T1', name: '目标库甲', successCount: 8, errorCount: 2, totalCount: 10 },
    ],
    top: { sourceDatabases: [], targetDatabases: [] },
    orgDetails: [],
    dataFlows: [],
    ...over,
  }
}

function ok(data: DashboardVO) {
  return Promise.resolve({ code: 200, message: 'success', data, timestamp: '' })
}

function zeroSnapshot(): DashboardVO {
  return snapshot({
    dataUpdateTime: null,
    coreMetrics: { todaySync: 0, cumulativeSync: 0, todaySuccess: 0, todayError: 0, todaySuccessRate: 0 },
    todayRatio: { successCount: 0, errorCount: 0 },
    todayErrorInstitutionCount: 0,
    todaySourceDatabases: [
      { rank: 1, key: 'S1', name: '机构甲', successCount: 0, errorCount: 0, totalCount: 0 },
    ],
    todayTargetDatabases: [],
  })
}

function setHidden(value: boolean) {
  Object.defineProperty(document, 'hidden', { configurable: true, get: () => value })
  document.dispatchEvent(new Event('visibilitychange'))
}

const originalHidden = Object.getOwnPropertyDescriptor(document, 'hidden')

function restoreHidden() {
  // document.hidden 定义在原型上，setHidden 添加的是自有属性，需删除以恢复默认。
  if (originalHidden) Object.defineProperty(document, 'hidden', originalHidden)
  else delete (document as any).hidden
}

beforeEach(() => {
  // 清理上一用例可能残留的自有 hidden 覆盖
  if (!originalHidden) delete (document as any).hidden
  mockedFetch.mockReset()
})
afterEach(() => {
  vi.useRealTimers()
  vi.clearAllMocks()
  restoreHidden()
})

describe('LargeScreenPage 标题、更新时间与零值（R05/R06/R09/R12）', () => {
  it('首次加载展示「数据加载中…」，成功后标题为数据同步观测中心；更新时间空显示占位符', async () => {
    mockedFetch.mockReturnValue(ok(zeroSnapshot()))
    const wrapper = mount(LargeScreenPage)
    expect(wrapper.text()).toContain('数据加载中…')

    await flushPromises()
    expect(wrapper.text()).toContain('数据同步观测中心')
    // 展示标题为页面固定文案，接口快照中的旧 title 不再直接展示。
    expect(wrapper.text()).not.toContain('镜像数据采集统计')
    expect(wrapper.text()).not.toContain('部分数据')
    expect(wrapper.find('[data-testid="update-time"]').text()).toContain('—')
    wrapper.unmount()
  })

  it('有更新时间时在页头展示', async () => {
    mockedFetch.mockReturnValue(ok(snapshot()))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(wrapper.find('[data-testid="update-time"]').text()).toContain('2026-12-08 10:20:30')
    wrapper.unmount()
  })

  it('零同步显示中性环、暂无目标库，源库条宽为零', async () => {
    mockedFetch.mockReturnValue(ok(zeroSnapshot()))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(wrapper.find('[data-testid="donut-empty"]').text()).toBe('暂无今日数据')
    expect(wrapper.find('[data-testid="target-empty"]').text()).toBe('暂无目标库')
    const bar = wrapper.find('.lsl-bar')
    expect(bar.attributes('style')).toContain('0%')
    wrapper.unmount()
  })
})

describe('LargeScreenPage 失败与恢复（R12）', () => {
  it('首次请求失败显示错误提示', async () => {
    mockedFetch.mockRejectedValue(new Error('boom'))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(wrapper.find('[data-testid="load-error"]').exists()).toBe(true)
    wrapper.unmount()
  })

  it('已有快照时刷新失败保留整份快照与更新时间并提示过期，恢复后撤除提示', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const first = snapshot({ dataUpdateTime: '2026-12-08 10:20:30' })
    mockedFetch.mockReturnValueOnce(ok(first))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(wrapper.find('[data-testid="update-time"]').text()).toContain('2026-12-08 10:20:30')

    // 下一次刷新失败
    mockedFetch.mockRejectedValueOnce(new Error('timeout'))
    await vi.advanceTimersByTimeAsync(60_000)
    await flushPromises()
    expect(wrapper.find('[data-testid="stale-banner"]').exists()).toBe(true)
    // 快照仍在，更新时间保留
    expect(wrapper.find('[data-testid="update-time"]').text()).toContain('2026-12-08 10:20:30')
    expect(wrapper.text()).toContain('机构甲')

    // 再次成功，整体替换并撤除过期提示
    mockedFetch.mockReturnValueOnce(ok(snapshot({ dataUpdateTime: '2026-12-08 10:21:00' })))
    await vi.advanceTimersByTimeAsync(60_000)
    await flushPromises()
    expect(wrapper.find('[data-testid="stale-banner"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="update-time"]').text()).toContain('2026-12-08 10:21:00')
    wrapper.unmount()
  })
})

describe('LargeScreenPage 可见性与刷新节奏（R05/R12）', () => {
  it('页面隐藏时暂停定时刷新，恢复可见立即刷新', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    mockedFetch.mockReturnValue(ok(snapshot()))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    setHidden(true)
    await vi.advanceTimersByTimeAsync(120_000)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    setHidden(false)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    wrapper.unmount()
  })

  it('可见时每 60 秒刷新一次', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    mockedFetch.mockReturnValue(ok(snapshot()))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    await vi.advanceTimersByTimeAsync(60_000)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(2)

    await vi.advanceTimersByTimeAsync(60_000)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(3)
    wrapper.unmount()
  })

  it('同一时刻最多一个在途请求，在途期间恢复可见合并为一次待刷新', async () => {
    let resolveIt: (v: any) => void = () => {}
    const pending = new Promise((resolve) => { resolveIt = resolve })
    mockedFetch.mockReturnValueOnce(pending as any)
    mockedFetch.mockReturnValue(ok(snapshot()) as any)
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    // 在途期间恢复可见：合并为待刷新，不并发发起
    setHidden(false)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    // 首请求结束且页面仍可见：补发恰好一次
    resolveIt({ code: 200, message: 'success', data: snapshot(), timestamp: '' })
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    wrapper.unmount()
  })

  it('挂载时已隐藏：不请求、隐藏期不轮询，恢复可见立即刷新', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    setHidden(true)
    mockedFetch.mockReturnValue(ok(snapshot()))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(mockedFetch).not.toHaveBeenCalled()

    await vi.advanceTimersByTimeAsync(180_000)
    await flushPromises()
    expect(mockedFetch).not.toHaveBeenCalled()

    setHidden(false)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)
    wrapper.unmount()
  })

  it('在途期间恢复可见后再次隐藏，请求结束不补发', async () => {
    let resolveIt: (v: any) => void = () => {}
    const pending = new Promise((resolve) => { resolveIt = resolve })
    mockedFetch.mockReturnValueOnce(pending as any)
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    setHidden(false) // 请求补发
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    setHidden(true) // 请求结束前再次隐藏
    resolveIt({ code: 200, message: 'success', data: snapshot(), timestamp: '' })
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)
    wrapper.unmount()
  })

  it('在途期间恢复可见后卸载，请求结束不补发', async () => {
    let resolveIt: (v: any) => void = () => {}
    const pending = new Promise((resolve) => { resolveIt = resolve })
    mockedFetch.mockReturnValueOnce(pending as any)
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    setHidden(false) // 请求补发
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    wrapper.unmount()
    resolveIt({ code: 200, message: 'success', data: snapshot(), timestamp: '' })
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(1)
  })
})

describe('LargeScreenPage 跨午夜快照切换（R10/R12）', () => {
  it('新快照整体替换后页头日期随 last 自然日切换', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    mockedFetch.mockReturnValueOnce(ok(snapshot({ sevenDayTrend: trend7('2026-12-09', '周二') })))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(wrapper.find('.ls-date').text()).toBe('2026-12-09')

    mockedFetch.mockReturnValueOnce(ok(snapshot({ sevenDayTrend: trend7('2026-12-10', '周三') })))
    await vi.advanceTimersByTimeAsync(60_000)
    await flushPromises()
    expect(wrapper.find('.ls-date').text()).toBe('2026-12-10')
    expect(wrapper.find('.ls-weekday').text()).toBe('周三')
    wrapper.unmount()
  })

  it('接口缺省星期时按所显示日期推算，跨午夜也显示同一自然日的星期', async () => {
    // 模拟北京时间为 2026-12-15（周二），而快照最后自然日仍为 2026-12-14（周一）。
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] })
    vi.setSystemTime(new Date('2026-12-15T00:30:00Z'))
    const last = trend7('2026-12-14', '')
    mockedFetch.mockReturnValueOnce(ok(snapshot({ sevenDayTrend: last })))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    expect(wrapper.find('.ls-date').text()).toBe('2026-12-14')
    // 星期应随所显示日期（周一）而非当前日（周二）。
    expect(wrapper.find('.ls-weekday').text()).toBe('周一')
    wrapper.unmount()
  })
})

describe('LargeScreenPage 页头方案 A 布局（R28）', () => {
  it('按「日期 · 星期 · 分隔线 · 时间」顺序排列，时间保持等宽 HH:MM:SS', async () => {
    mockedFetch.mockReturnValue(ok(snapshot()))
    const wrapper = mount(LargeScreenPage)
    await flushPromises()
    const kids = wrapper.find('.ls-topbar-left').element.children
    expect(kids[0].classList.contains('ls-date')).toBe(true)
    expect(kids[1].classList.contains('ls-weekday')).toBe(true)
    expect(kids[2].classList.contains('ls-topbar-sep')).toBe(true)
    expect(kids[3].classList.contains('ls-live-clock')).toBe(true)
    const sep = wrapper.find('.ls-topbar-sep')
    expect(sep.attributes('aria-hidden')).toBe('true')
    expect(wrapper.find('.ls-live-clock').text()).toMatch(/^\d{2}:\d{2}:\d{2}$/)
    wrapper.unmount()
  })
})
