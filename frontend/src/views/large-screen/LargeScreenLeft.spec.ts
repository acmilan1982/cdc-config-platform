import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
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

function offsetOf(track: HTMLElement): number {
  const m = /translateY\((-?[\d.]+)px\)/.exec(track.style.transform)
  if (!m) return 0
  const v = Number(m[1])
  return v === 0 ? 0 : -v
}

async function mountOverflow(count: number, clientH: number, scrollH: number) {
  const list = Array.from({ length: count }, (_, i) =>
    item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0),
  )
  const wrapper = mountLeft({ sourceDatabases: list })
  await flushPromises()
  const sizes = defineSizes(wrapper, clientH, scrollH)
  await wrapper.setProps({ sourceDatabases: list.map((x) => ({ ...x })) })
  await nextTick()
  await flushPromises()
  return { wrapper, list, ...sizes }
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

  it('成功率字号 27px、字重 700，保留两位小数与零值提示（R37）', async () => {
    const source = readFileSync(
      resolve(process.cwd(), 'src/views/large-screen/LargeScreenLeft.vue'),
      'utf8',
    )
    expect(source).toMatch(/\.lsl-center-pct\s*\{[^}]*font-size:\s*27px/)
    expect(source).not.toMatch(/\.lsl-center-pct\s*\{[^}]*font-size:\s*30px/)
    expect(source).toMatch(/\.lsl-center-pct\s*\{[^}]*font-weight:\s*700/)

    const full = mountLeft({
      coreMetrics: metrics({ todaySync: 100, todaySuccess: 100, todayError: 0, todaySuccessRate: 100 }),
      todayRatio: ratio(100, 0),
    })
    await flushPromises()
    expect(full.find('.lsl-center-pct').text()).toBe('100.00%')
    expect(full.find('.lsl-center-sub').text()).toBe('成功率')
    full.unmount()

    const partial = mountLeft({
      coreMetrics: metrics({ todaySync: 3, todaySuccess: 2, todayError: 1, todaySuccessRate: 66.67 }),
      todayRatio: ratio(2, 1),
    })
    await flushPromises()
    expect(partial.find('.lsl-center-pct').text()).toBe('66.67%')
    partial.unmount()

    const zero = mountLeft({})
    await flushPromises()
    expect(zero.find('[data-testid="donut-empty"]').text()).toBe('暂无今日数据')
    expect(zero.find('.lsl-center-pct').exists()).toBe(false)
    zero.unmount()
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
    driveFrame(0)
    for (let ts = 100; ts <= 4000; ts += 100) driveFrame(ts)
    expect(track.style.transform).not.toBe(before)
    expect(offsetOf(track)).toBeGreaterThan(0)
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
    const track = wrapper.find('[data-testid="source-list"] .lsl-source-track').element as HTMLElement
    driveFrame(0)
    for (let ts = 100; ts <= 3000; ts += 100) driveFrame(ts)
    expect(offsetOf(track)).toBe(0)
    driveFrame(3100)
    expect(offsetOf(track)).toBeCloseTo(2.8, 5)
    wrapper.unmount()
  })

  it('40 行完整滚动周期：首次/回顶停留 3 秒、28px/秒、触底停留 1.5 秒后回顶', async () => {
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

    const samples = new Map<number, number>()
    driveFrame(0)
    samples.set(0, offsetOf(track))
    for (let ts = 100; ts <= 12000; ts += 100) {
      driveFrame(ts)
      samples.set(ts, offsetOf(track))
    }

    // 首次溢出顶部停留 3000ms
    for (let ts = 0; ts <= 3000; ts += 100) expect(samples.get(ts)).toBe(0)
    expect(samples.get(3100)).toBeCloseTo(2.8, 5)

    let bottomTs = -1
    for (let ts = 3000; ts <= 12000; ts += 100) {
      if ((samples.get(ts) ?? 0) >= 100) {
        bottomTs = ts
        break
      }
    }
    expect(bottomTs).toBeGreaterThan(0)
    expect(samples.get(bottomTs)).toBe(100)
    // 触底停留 1500ms 后回到顶部
    for (let ts = bottomTs; ts <= bottomTs + 1400; ts += 100) {
      expect(samples.get(ts)).toBe(100)
    }
    expect(samples.get(bottomTs + 1500)).toBe(0)
    // 回顶后再次停留 3000ms 再开始下一轮
    const backTop = bottomTs + 1500
    for (let ts = backTop; ts <= backTop + 3000; ts += 100) {
      expect(samples.get(ts)).toBe(0)
    }
    expect(samples.get(backTop + 3100)).toBeCloseTo(2.8, 5)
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
    driveFrame(0)
    for (let t = 100; t <= 4000; t += 100) { ts = t; driveFrame(t) }
    const before = track.style.transform
    expect(before).not.toBe('translateY(0px)')
    expect(ts).toBe(4000)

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

describe('LargeScreenLeft 机构汇总（R48/A66）', () => {
  it('241 行仅 1 行有同步时只显示 1 和 240，不含重复总数，列表仍完整渲染', async () => {
    const list = Array.from({ length: 241 }, (_, i) =>
      i === 120 ? item('S' + (i + 1), '机构同名', 5, 0) : item('S' + (i + 1), '机构同名', 0, 0),
    )
    const wrapper = mountLeft({ sourceDatabases: list })
    await flushPromises()
    const summary = wrapper.find('[data-testid="source-summary"]')
    expect(summary.findAll('.lsl-summary-item')).toHaveLength(2)
    expect(summary.findAll('.lsl-summary-label').map((el) => el.text())).toEqual(['今日有同步', '今日无同步'])
    expect(summary.text()).not.toContain('接入机构')
    expect(wrapper.find('[data-testid="source-total"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="source-synced"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="source-unsynced"]').text()).toBe('240')
    expect(wrapper.findAll('[data-source-id]')).toHaveLength(241)
    wrapper.unmount()
  })

  it('空清单、全零、全有与仅错误均按完整行准确统计', async () => {
    const empty = mountLeft({ sourceDatabases: [] })
    await flushPromises()
    expect(empty.find('[data-testid="source-synced"]').text()).toBe('0')
    expect(empty.find('[data-testid="source-unsynced"]').text()).toBe('0')
    expect(empty.find('[data-testid="source-total"]').exists()).toBe(false)
    expect(empty.text()).toContain('暂无源库数据')
    empty.unmount()

    const allZero = mountLeft({
      sourceDatabases: [item('S1', '甲', 0, 0), item('S2', '乙', 0, 0), item('S3', '丙', 0, 0)],
    })
    await flushPromises()
    expect(allZero.find('[data-testid="source-synced"]').text()).toBe('0')
    expect(allZero.find('[data-testid="source-unsynced"]').text()).toBe('3')
    allZero.unmount()

    const allSynced = mountLeft({
      sourceDatabases: [item('S1', '甲', 10, 0), item('S2', '乙', 5, 2)],
    })
    await flushPromises()
    expect(allSynced.find('[data-testid="source-synced"]').text()).toBe('2')
    expect(allSynced.find('[data-testid="source-unsynced"]').text()).toBe('0')
    allSynced.unmount()

    const errorOnly = mountLeft({
      sourceDatabases: [item('S1', '仅错误机构', 0, 7), item('S2', '无同步机构', 0, 0)],
    })
    await flushPromises()
    expect(errorOnly.find('[data-testid="source-synced"]').text()).toBe('1')
    expect(errorOnly.find('[data-testid="source-unsynced"]').text()).toBe('1')
    errorOnly.unmount()
  })

  it('同名不同 ID 分行计数且刷新后汇总更新', async () => {
    const wrapper = mountLeft({
      sourceDatabases: [
        item('S1', '同名机构', 10, 0),
        item('S2', '同名机构', 0, 0),
      ],
    })
    await flushPromises()
    expect(wrapper.find('[data-testid="source-synced"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="source-unsynced"]').text()).toBe('1')

    await wrapper.setProps({
      sourceDatabases: [
        item('S1', '同名机构', 20, 0),
        item('S2', '同名机构', 0, 3),
        item('S3', '新增机构', 0, 0),
      ],
    })
    await nextTick()
    expect(wrapper.find('[data-testid="source-synced"]').text()).toBe('2')
    expect(wrapper.find('[data-testid="source-unsynced"]').text()).toBe('1')
    wrapper.unmount()
  })

  it('两张等宽等高卡片固定在滚动区外，汇总区高度与滚动容器净高规则不变', async () => {
    const list = Array.from({ length: 20 }, (_, i) => item('S' + (i + 1), '机构' + (i + 1), i + 1, 0))
    const wrapper = mountLeft({ sourceDatabases: list })
    await flushPromises()
    const summary = wrapper.find('[data-testid="source-summary"]')
    expect(summary.exists()).toBe(true)
    expect(summary.findAll('.lsl-summary-item')).toHaveLength(2)
    const viewport = wrapper.find('[data-testid="source-list"]')
    expect(viewport.exists()).toBe(true)
    expect(summary.element.parentElement).toBe(viewport.element.parentElement)
    // 汇总在视口之前且不在滚动轨道内
    expect(summary.element.previousElementSibling).toBeNull()
    expect(viewport.element.previousElementSibling).toBe(summary.element)
    expect(viewport.find('[data-testid="source-summary"]').exists()).toBe(false)
    expect(viewport.find('.lsl-source-track [data-testid="source-summary"]').exists()).toBe(false)

    const source = readFileSync(
      resolve(process.cwd(), 'src/views/large-screen/LargeScreenLeft.vue'),
      'utf8',
    )
    expect(source).toMatch(/\.lsl-source-summary\s*\{[^}]*grid-template-columns:\s*repeat\(2,\s*minmax\(0,\s*1fr\)\)/)
    expect(source).toMatch(/\.lsl-source-summary\s*\{[^}]*align-items:\s*stretch/)
    expect(source).toMatch(/\.lsl-source-summary\s*\{[^}]*flex-shrink:\s*0/)
    expect(source).toMatch(/\.lsl-source-viewport\s*\{[^}]*flex:\s*1/)
    expect(source).toMatch(/\.lsl-source-viewport\s*\{[^}]*min-height:\s*0/)
    expect(source).toMatch(/\.lsl-summary-synced\s*\{[^}]*color:\s*var\(--ls-status-ok\)/)
    expect(source).toMatch(/\.lsl-summary-unsynced\s*\{[^}]*color:\s*var\(--ls-text-main\)/)
    wrapper.unmount()
  })
})

describe('LargeScreenLeft 机构清单滚动时序（R38）', () => {
  it('5 家或等高可容纳时静止，不启动滚动动画', async () => {
    const five = Array.from({ length: 5 }, (_, i) =>
      item('S' + (i + 1), '机构' + (i + 1), 100 - i, 0),
    )
    const wrapper = mountLeft({ sourceDatabases: five })
    await flushPromises()
    defineSizes(wrapper, 500, 200)
    await wrapper.setProps({ sourceDatabases: five.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('false')
    expect(rafCb).toBeNull()

    defineSizes(wrapper, 200, 200)
    await wrapper.setProps({ sourceDatabases: five.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('false')
    expect(rafCb).toBeNull()
    wrapper.unmount()
  })

  it('首次溢出顶部停留 3000ms，随后以 28px/s 连续上滚', async () => {
    const { wrapper, track } = await mountOverflow(50, 300, 600)
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')
    driveFrame(0)
    for (let ts = 100; ts <= 3000; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(0)
    }
    driveFrame(3100)
    const p1 = offsetOf(track)
    expect(p1).toBeCloseTo(2.8, 5)
    for (let ts = 3200; ts <= 4100; ts += 100) driveFrame(ts)
    const p2 = offsetOf(track)
    expect(p2 - p1).toBeCloseTo(28, 5)
    wrapper.unmount()
  })

  it('触底停留 1500ms 后回顶，再次停留 3000ms 后开始下一轮', async () => {
    const { wrapper, track } = await mountOverflow(50, 300, 328) // 最大滚动 28px
    driveFrame(0)
    const offs = new Map<number, number>()
    offs.set(0, offsetOf(track))
    for (let ts = 100; ts <= 9000; ts += 100) {
      driveFrame(ts)
      offs.set(ts, offsetOf(track))
    }
    expect(offs.get(4000)).toBe(28)
    for (let ts = 4000; ts <= 5400; ts += 100) expect(offs.get(ts)).toBe(28)
    expect(offs.get(5500)).toBe(0)
    for (let ts = 5500; ts <= 8500; ts += 100) expect(offs.get(ts)).toBe(0)
    expect(offs.get(8600)).toBeCloseTo(2.8, 5)
    wrapper.unmount()
  })

  it('顶部停留时悬停冻结剩余时长，移出后按剩余时长续接，不重复计时', async () => {
    const { wrapper, track } = await mountOverflow(50, 300, 328)
    driveFrame(0)
    for (let ts = 100; ts <= 1000; ts += 100) driveFrame(ts)
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseenter')
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-paused')).toBe('true')
    for (let ts = 1100; ts <= 9000; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(0)
    }
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseleave')
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-paused')).toBe('false')
    for (let ts = 9100; ts <= 11000; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(0)
    }
    driveFrame(11100)
    expect(offsetOf(track)).toBeCloseTo(2.8, 5)
    wrapper.unmount()
  })

  it('触底停留时悬停冻结剩余时长，移出后按时回顶', async () => {
    const { wrapper, track } = await mountOverflow(50, 300, 328)
    driveFrame(0)
    for (let ts = 100; ts <= 4000; ts += 100) driveFrame(ts)
    expect(offsetOf(track)).toBe(28)
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseenter')
    for (let ts = 4100; ts <= 10000; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(28)
    }
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseleave')
    for (let ts = 10100; ts <= 11400; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(28)
    }
    driveFrame(11500)
    expect(offsetOf(track)).toBe(0)
    wrapper.unmount()
  })

  it('上滚时悬停冻结位移，移出后从原位移继续，无跳变', async () => {
    const { wrapper, track } = await mountOverflow(50, 300, 600)
    driveFrame(0)
    for (let ts = 100; ts <= 4000; ts += 100) driveFrame(ts)
    const before = offsetOf(track)
    expect(before).toBeCloseTo(28, 5)
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseenter')
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-paused')).toBe('true')
    for (let ts = 4100; ts <= 9000; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(before)
    }
    await wrapper.findAll('[data-source-id]')[0].trigger('mouseleave')
    driveFrame(9100)
    expect(offsetOf(track)).toBeCloseTo(before + 2.8, 5)
    wrapper.unmount()
  })

  it('刷新保留有效位置与剩余计时，不跳回也不重置停留', async () => {
    const { wrapper, track, list } = await mountOverflow(50, 300, 600)
    driveFrame(0)
    for (let ts = 100; ts <= 1000; ts += 100) driveFrame(ts)
    // 顶部停留阶段刷新：剩余 2 秒不重置
    await wrapper.setProps({ sourceDatabases: list.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    for (let ts = 1100; ts <= 3000; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(0)
    }
    driveFrame(3100)
    expect(offsetOf(track)).toBeCloseTo(2.8, 5)

    // 上滚阶段刷新：位置保留且继续滚动
    for (let ts = 3200; ts <= 4000; ts += 100) driveFrame(ts)
    const before = offsetOf(track)
    expect(before).toBeCloseTo(28, 5)
    await wrapper.setProps({ sourceDatabases: list.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    expect(offsetOf(track)).toBe(before)
    driveFrame(4100)
    expect(offsetOf(track)).toBeCloseTo(before + 2.8, 5)
    wrapper.unmount()
  })

  it('位置超出新的最大滚动高度时归零并重新从顶部停留 3 秒', async () => {
    const { wrapper, track } = await mountOverflow(50, 300, 600)
    driveFrame(0)
    for (let ts = 100; ts <= 4000; ts += 100) driveFrame(ts)
    expect(offsetOf(track)).toBeCloseTo(28, 5)

    Object.defineProperty(track, 'scrollHeight', { configurable: true, value: 320 })
    const ro = MockResizeObserver.instances[0]
    ro.trigger()
    await nextTick()
    expect(offsetOf(track)).toBe(0)
    expect(wrapper.find('[data-testid="source-list"]').attributes('data-scrolling')).toBe('true')
    for (let ts = 4100; ts <= 7000; ts += 100) {
      driveFrame(ts)
      expect(offsetOf(track)).toBe(0)
    }
    driveFrame(7100)
    expect(offsetOf(track)).toBeCloseTo(2.8, 5)
    wrapper.unmount()
  })

  it('重复测量不启动第二套循环，卸载释放观察器与动画', async () => {
    const { wrapper, list } = await mountOverflow(50, 300, 600)
    expect(rafSeq).toBe(1)
    await wrapper.setProps({ sourceDatabases: list.map((x) => ({ ...x })) })
    await nextTick()
    await flushPromises()
    MockResizeObserver.instances[0].trigger()
    window.dispatchEvent(new Event('resize'))
    await nextTick()
    expect(rafSeq).toBe(1)
    wrapper.unmount()
    expect(rafCb).toBeNull()
    expect(MockResizeObserver.instances[0].targets.size).toBe(0)
  })
})
