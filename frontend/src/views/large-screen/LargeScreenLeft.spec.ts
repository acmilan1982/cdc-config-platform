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

beforeEach(() => {
  echartsMock.setOption.mockClear()
  echartsMock.init.mockClear()
})
afterEach(() => {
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
})
