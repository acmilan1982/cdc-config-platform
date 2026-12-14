import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import LargeScreenLeft from './LargeScreenLeft.vue'
import type { CoreMetricsVO, DataRatioVO, TopItemVO } from '@/types/largeScreen'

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

// 可控的 ResizeObserver 替身：记录被观察元素，并允许测试手动触发回调。
class MockResizeObserver {
  static instances: MockResizeObserver[] = []
  cb: ResizeObserverCallback
  targets = new Set<Element>()
  constructor(cb: ResizeObserverCallback) {
    this.cb = cb
    MockResizeObserver.instances.push(this)
  }
  observe(t: Element) { this.targets.add(t) }
  unobserve(t: Element) { this.targets.delete(t) }
  disconnect() { this.targets.clear() }
  trigger() { this.cb([], this as unknown as ResizeObserver) }
}

function metrics(over: Partial<CoreMetricsVO> = {}): CoreMetricsVO {
  return { todaySync: 0, cumulativeSync: 0, todaySuccess: 0, todayError: 0, todaySuccessRate: 0, ...over }
}
function ratio(successCount: number, errorCount: number): DataRatioVO {
  return { successCount, errorCount }
}
function item(key: string, name: string, success: number, error: number): TopItemVO {
  return { rank: 0, key, name, successCount: success, errorCount: error, totalCount: success + error }
}

function mountLeft(props: {
  coreMetrics?: CoreMetricsVO
  todayRatio?: DataRatioVO
  todayErrorInstitutionCount?: number
  sourceDatabases?: TopItemVO[]
}) {
  return mount(LargeScreenLeft, {
    props: {
      coreMetrics: props.coreMetrics ?? metrics(),
      todayRatio: props.todayRatio ?? ratio(0, 0),
      todayErrorInstitutionCount: props.todayErrorInstitutionCount ?? 0,
      sourceDatabases: props.sourceDatabases ?? [],
    },
  })
}

// 可控的动画帧调度：测试中手动驱动，避免依赖 jsdom 真实 rAF。
let rafCb: FrameRequestCallback | null = null
let rafSeq = 0
function driveFrame(ts: number) {
  const cb = rafCb
  rafCb = null
  if (cb) cb(ts)
}

function defineSizes(wrapper: ReturnType<typeof mountLeft>, clientH: number, scrollH: number) {
  const vp = wrapper.find('[data-testid="source-list"]').element as HTMLElement
  const track = vp.querySelector('.lsl-source-track') as HTMLElement
  Object.defineProperty(vp, 'clientHeight', { configurable: true, value: clientH })
  Object.defineProperty(track, 'scrollHeight', { configurable: true, value: scrollH })
  return { vp, track }
}

beforeEach(() => {
  rafCb = null
  rafSeq = 0
  vi.stubGlobal('requestAnimationFrame', (cb: FrameRequestCallback) => {
    rafCb = cb
    return ++rafSeq
  })
  vi.stubGlobal('cancelAnimationFrame', () => { rafCb = null })
  MockResizeObserver.instances = []
  vi.stubGlobal('ResizeObserver', MockResizeObserver)
  echartsMock.setOption.mockClear()
  echartsMock.init.mockClear()
})
afterEach(() => {
  vi.unstubAllGlobals()
  vi.clearAllMocks()
})

describe('LargeScreenLeft 今日同步概况（R06）', () => {
  it('零同步显示中性环与“暂无今日数据”', async () => {
    const wrapper = mountLeft({})
    await flushPromises()
    expect(wrapper.find('[data-testid="donut-empty"]').text()).toBe('暂无今日数据')
    wrapper.unmount()
  })

  it('有数据时圆心显示成功率并展示成功量、错误量、出错机构数', async () => {
    const wrapper = mountLeft({
      coreMetrics: metrics({ todaySync: 10, todaySuccess: 8, todayError: 2, todaySuccessRate: 80 }),
      todayRatio: ratio(8, 2),
      todayErrorInstitutionCount: 1,
    })
    await flushPromises()
    const text = wrapper.text()
    expect(text).toContain('80.00%')
    expect(text).toContain('成功率')
    expect(wrapper.find('[data-testid="error-institution"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="donut-empty"]').exists()).toBe(false)
    wrapper.unmount()
  })

  it('今日同步概况保留精确整数（A22：成功 12,345 / 错误 1）', async () => {
    const wrapper = mountLeft({
      coreMetrics: metrics({ todaySync: 12346, todaySuccess: 12345, todayError: 1, todaySuccessRate: 99.99 }),
      todayRatio: ratio(12345, 1),
      todayErrorInstitutionCount: 1,
    })
    await flushPromises()
    const text = wrapper.text()
    expect(text).toContain('12,345')
    expect(text).toContain('成功率')
    // 错误量精确为 1，不换算成万条
    const kpis = wrapper.findAll('.lsl-stat-value')
    expect(kpis.some((k) => k.text() === '1')).toBe(true)
    wrapper.unmount()
  })
})

describe('LargeScreenLeft 今日源库同步量（R08）', () => {
  it('按接口顺序全量渲染，横条按当日最大值缩放，零值条宽为零', async () => {
    const list = [item('S1', '机构甲', 80, 0), item('S2', '机构乙', 20, 0), item('S3', '机构丙', 0, 0)]
    const wrapper = mountLeft({ sourceDatabases: list })
    await flushPromises()

    const rows = wrapper.findAll('[data-source-id]')
    expect(rows).toHaveLength(3)
    expect(rows.map((r) => r.attributes('data-source-id'))).toEqual(['S1', 'S2', 'S3'])

    const bars = wrapper.findAll('.lsl-bar')
    expect(bars[0].attributes('style')).toContain('100%')
    expect(bars[1].attributes('style')).toContain('25%')
    expect(bars[2].attributes('style')).toContain('0%')
    wrapper.unmount()
  })

  it('源库行同步量按万条显示（R24），悬停仍给出精确整数', async () => {
    const wrapper = mountLeft({ sourceDatabases: [item('S1', '机构甲', 15466000, 500)] })
    await flushPromises()
    expect(wrapper.find('.lsl-row-count').text()).toBe('1,546.65')
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseenter')
    const tip = wrapper.find('[data-testid="source-tip"]')
    expect(tip.text()).toContain('同步量：15,466,500 条')
    expect(tip.text()).toContain('成功量：15,466,000 条')
    expect(tip.text()).toContain('错误量：500 条')
    wrapper.unmount()
  })

  it('全部为零时所有条宽为零', async () => {
    const wrapper = mountLeft({ sourceDatabases: [item('S1', '甲', 0, 0), item('S2', '乙', 0, 0)] })
    await flushPromises()
    for (const bar of wrapper.findAll('.lsl-bar')) {
      expect(bar.attributes('style')).toContain('0%')
    }
    wrapper.unmount()
  })

  it('错误量大于零的行标橙点，悬停暂停并展示完整名称与三项数值', async () => {
    const wrapper = mountLeft({
      sourceDatabases: [item('S1', '机构甲', 80, 2), item('S2', '机构乙', 20, 0)],
    })
    await flushPromises()

    const rows = wrapper.findAll('[data-source-id]')
    expect(rows[0].find('[data-testid="error-dot"]').exists()).toBe(true)
    expect(rows[1].find('[data-testid="error-dot"]').exists()).toBe(false)

    const viewport = wrapper.find('[data-testid="source-list"]')
    expect(viewport.attributes('data-paused')).toBe('false')
    await rows[0].trigger('mouseenter')
    expect(viewport.attributes('data-paused')).toBe('true')
    const tip = wrapper.find('[data-testid="source-tip"]')
    expect(tip.exists()).toBe(true)
    expect(tip.text()).toContain('机构甲')
    expect(tip.text()).toContain('同步量：82')
    expect(tip.text()).toContain('成功量：80')
    expect(tip.text()).toContain('错误量：2')

    await rows[0].trigger('mouseleave')
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-paused')).toBe('false')
    expect(wrapper.find('[data-testid="source-tip"]').exists()).toBe(false)
    wrapper.unmount()
  })

  it('40 家机构超出可视高度时进入滚动，未超出时静止', async () => {
    const forty = Array.from({ length: 40 }, (_, i) =>
      item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0),
    )
    const wrapper = mountLeft({ sourceDatabases: forty })
    await flushPromises()
    expect(wrapper.findAll('[data-source-id]')).toHaveLength(40)

    const viewportEl = wrapper.find('[data-testid="source-list"]').element as HTMLElement
    const trackEl = viewportEl.querySelector('.lsl-source-track') as HTMLElement
    Object.defineProperty(viewportEl, 'clientHeight', { configurable: true, value: 300 })
    Object.defineProperty(trackEl, 'scrollHeight', { configurable: true, value: 1200 })

    // 触发重新度量（数据变化 → watch → measure）
    await wrapper.setProps({ sourceDatabases: [...forty] })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')

    // 收缩到可完全显示：静止
    Object.defineProperty(trackEl, 'scrollHeight', { configurable: true, value: 200 })
    await wrapper.setProps({ sourceDatabases: forty.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('false')

    wrapper.unmount()
  })

  it('刷新时以 ID 识别行：仍存在的悬停行保留并更新数值，移除的行清除悬停', async () => {
    const wrapper = mountLeft({ sourceDatabases: [item('S1', '机构甲', 10, 0), item('S2', '机构乙', 5, 0)] })
    await flushPromises()
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseenter')
    expect(wrapper.find('[data-testid="source-tip"]').text()).toContain('同步量：10')

    // S1 仍在，数值更新
    await wrapper.setProps({ sourceDatabases: [item('S1', '机构甲', 30, 1), item('S2', '机构乙', 5, 0)] })
    await nextTick()
    const tip = wrapper.find('[data-testid="source-tip"]')
    expect(tip.exists()).toBe(true)
    expect(tip.text()).toContain('同步量：31')

    // S1 被移除：悬停清除
    await wrapper.setProps({ sourceDatabases: [item('S2', '机构乙', 5, 0)] })
    await nextTick()
    expect(wrapper.find('[data-testid="source-tip"]').exists()).toBe(false)
    wrapper.unmount()
  })

  it('悬停项被移除后清除浮层、解除暂停，仍溢出时恢复滚动', async () => {
    const forty = Array.from({ length: 40 }, (_, i) =>
      item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0),
    )
    const wrapper = mountLeft({ sourceDatabases: forty })
    await flushPromises()
    defineSizes(wrapper, 300, 1200)
    await wrapper.setProps({ sourceDatabases: forty.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()

    const viewport = () => wrapper.find('[data-testid="source-list"]')
    expect(viewport().attributes('data-scrolling')).toBe('true')

    await wrapper.findAll('[data-source-id]')[0].trigger('mouseenter')
    expect(viewport().attributes('data-paused')).toBe('true')
    expect(wrapper.find('[data-testid="source-tip"]').exists()).toBe(true)

    // 移除悬停行，列表仍溢出：浮层消失、暂停解除、滚动恢复
    await wrapper.setProps({ sourceDatabases: forty.slice(1).map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-tip"]').exists()).toBe(false)
    expect(viewport().attributes('data-paused')).toBe('false')
    expect(viewport().attributes('data-scrolling')).toBe('true')

    const track = viewport().element.querySelector('.lsl-source-track') as HTMLElement
    const before = track.style.transform
    driveFrame(100)
    driveFrame(200)
    expect(track.style.transform).not.toBe(before)
    wrapper.unmount()
  })

  it('清空列表取消动画并重置滚动态，重新有数据后按实际高度恢复滚动', async () => {
    const forty = Array.from({ length: 40 }, (_, i) =>
      item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0),
    )
    const wrapper = mountLeft({ sourceDatabases: forty })
    await flushPromises()
    defineSizes(wrapper, 300, 1200)
    await wrapper.setProps({ sourceDatabases: forty.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')

    // 清空：动画取消，列表显示空态
    await wrapper.setProps({ sourceDatabases: [] })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('暂无源库数据')
    expect(rafCb).toBeNull()

    // 重新填充：按实际高度重新测量，溢出则恢复滚动
    const refilled = [item('S1', '甲', 5, 0), item('S2', '乙', 3, 0)]
    await wrapper.setProps({ sourceDatabases: refilled })
    await nextTick()
    await flushPromises()
    defineSizes(wrapper, 300, 400)
    await wrapper.setProps({ sourceDatabases: refilled.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')
    wrapper.unmount()
  })

  it('40 行完整滚动周期：触底停留使末行完整出现后再回到开头', async () => {
    const forty = Array.from({ length: 40 }, (_, i) =>
      item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0),
    )
    const wrapper = mountLeft({ sourceDatabases: forty })
    await flushPromises()
    const { track } = defineSizes(wrapper, 300, 400) // 最大可滚动 100px
    await wrapper.setProps({ sourceDatabases: forty.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')

    const seq: string[] = []
    let ts = 0
    for (let i = 0; i < 120 && rafCb; i++) {
      ts += 100
      driveFrame(ts)
      seq.push(track.style.transform)
    }

    // 曾到达末行完整位置
    const bottom = seq.indexOf('translateY(-100px)')
    expect(bottom).toBeGreaterThanOrEqual(0)
    // 触底后连续停留若干帧，使末行完整出现后再回到开头
    let hold = 0
    for (let i = bottom; i < seq.length && seq[i] === 'translateY(-100px)'; i++) hold++
    expect(hold).toBeGreaterThanOrEqual(5)
    expect(seq.slice(bottom)).toContain('translateY(0px)')
    wrapper.unmount()
  })

  it('刷新时保留滚动位置，悬停行仍存在则以新数值更新浮层', async () => {
    const forty = Array.from({ length: 40 }, (_, i) =>
      item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0),
    )
    const wrapper = mountLeft({ sourceDatabases: forty })
    await flushPromises()
    const { track } = defineSizes(wrapper, 300, 1200)
    await wrapper.setProps({ sourceDatabases: forty.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()

    let ts = 0
    for (let i = 0; i < 10; i++) { ts += 100; driveFrame(ts) }
    const before = track.style.transform
    expect(before).not.toBe('translateY(0px)')

    // 悬停第 8 行
    await wrapper.findAll('[data-source-id]')[7].trigger('mouseenter')
    expect(wrapper.find('[data-testid="source-tip"]').exists()).toBe(true)

    // 刷新：S8 仍在且数值变化
    const updated = forty.map((x, i) => (i === 7 ? item('S8', '机构8', 999, 1) : { ...x }))
    await wrapper.setProps({ sourceDatabases: updated })
    await nextTick()
    await flushPromises()

    expect(track.style.transform).toBe(before) // 滚动位置保留
    const tip = wrapper.find('[data-testid="source-tip"]')
    expect(tip.exists()).toBe(true)
    expect(tip.text()).toContain('同步量：1,000')
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-paused')).toBe('true')
    wrapper.unmount()
  })

  // REVIEW-R1 修订02：首次空清单也必须建立尺寸监听，并在容器出现/清空/重填/卸载时正确绑定与释放。
  it('首次空清单即创建观察器：容器出现后绑定，溢出与扩大正确切换，清空/重填/卸载正确解绑释放', async () => {
    // 1) 首屏空清单：容器未渲染，但观察器应已创建（无容器可观察）
    const wrapper = mountLeft({ sourceDatabases: [] })
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').exists()).toBe(false)
    expect(MockResizeObserver.instances.length).toBe(1)
    const ro = MockResizeObserver.instances[0]
    expect(ro.targets.size).toBe(0)

    // 2) 刷新出现多家机构：容器创建并被绑定到同一观察器
    const many = Array.from({ length: 12 }, (_, i) => item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0))
    await wrapper.setProps({ sourceDatabases: many })
    await nextTick()
    await flushPromises()
    const vp = wrapper.find('[data-testid="source-list"]').element as HTMLElement
    expect(ro.targets.has(vp)).toBe(true)

    // 3) 容器尺寸使内容溢出：由观察器回调触发 measure → 需要滚动
    const track = vp.querySelector('.lsl-source-track') as HTMLElement
    Object.defineProperty(vp, 'clientHeight', { configurable: true, value: 200 })
    Object.defineProperty(track, 'scrollHeight', { configurable: true, value: 600 })
    ro.trigger()
    await nextTick()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')

    // 4) 扩大容器至可完全显示：无需滚动
    Object.defineProperty(vp, 'clientHeight', { configurable: true, value: 800 })
    ro.trigger()
    await nextTick()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('false')

    // 5) 清空：容器移除并解除旧容器监听
    await wrapper.setProps({ sourceDatabases: [] })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').exists()).toBe(false)
    expect(ro.targets.size).toBe(0)

    // 6) 重新填充：绑定新容器
    await wrapper.setProps({ sourceDatabases: many })
    await nextTick()
    await flushPromises()
    const vp2 = wrapper.find('[data-testid="source-list"]').element as HTMLElement
    expect(ro.targets.has(vp2)).toBe(true)

    // 7) 卸载：断开观察器并取消动画
    wrapper.unmount()
    expect(ro.targets.size).toBe(0)
    expect(rafCb).toBeNull()
  })

  // 浏览器尺寸变化 / 全屏进入退出：窗口 resize 应重新测量是否需要滚动。
  it('窗口尺寸变化时重新测量滚动（覆盖全屏进入/退出）', async () => {
    const many = Array.from({ length: 12 }, (_, i) => item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0))
    const wrapper = mountLeft({ sourceDatabases: many })
    await flushPromises()
    const vp = wrapper.find('[data-testid="source-list"]').element as HTMLElement
    const track = vp.querySelector('.lsl-source-track') as HTMLElement

    Object.defineProperty(vp, 'clientHeight', { configurable: true, value: 200 })
    Object.defineProperty(track, 'scrollHeight', { configurable: true, value: 600 })
    window.dispatchEvent(new Event('resize'))
    await nextTick()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')

    Object.defineProperty(vp, 'clientHeight', { configurable: true, value: 800 })
    window.dispatchEvent(new Event('resize'))
    await nextTick()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('false')
    wrapper.unmount()
  })
})
