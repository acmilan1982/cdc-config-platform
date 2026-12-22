import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { mount, flushPromises } from '@vue/test-utils'
import LargeScreenCenter from './LargeScreenCenter.vue'
import type { CoreMetricsVO, CoverageStatsVO, TopItemVO } from '@/types/largeScreen'

function metrics(over: Partial<CoreMetricsVO> = {}): CoreMetricsVO {
  return { todaySync: 0, cumulativeSync: 0, todaySuccess: 0, todayError: 0, todaySuccessRate: 0, ...over }
}
function coverage(over: Partial<CoverageStatsVO> = {}): CoverageStatsVO {
  return { institutionCount: 0, clientCount: 0, sourceDbCount: 0, targetDbCount: 0, subscribeTableCount: 0, ...over }
}
function item(key: string, name: string, success: number, error: number): TopItemVO {
  return { rank: 0, key, name, successCount: success, errorCount: error, totalCount: success + error }
}

function mountCenter(props: {
  coreMetrics?: CoreMetricsVO
  coverageStats?: CoverageStatsVO
  targetDatabases?: TopItemVO[]
}) {
  return mount(LargeScreenCenter, {
    props: {
      coreMetrics: props.coreMetrics ?? metrics(),
      coverageStats: props.coverageStats ?? coverage(),
      targetDatabases: props.targetDatabases ?? [],
    },
  })
}

describe('LargeScreenCenter 全局概况（R07）', () => {
  it('并列展示今日与累计同步量，以及四项规模', async () => {
    const wrapper = mountCenter({
      coreMetrics: metrics({ todaySync: 1234, cumulativeSync: 9876543 }),
      coverageStats: coverage({
        institutionCount: 12,
        subscribeTableCount: 34,
        clientCount: 7,
        targetDbCount: 5,
      }),
    })
    await flushPromises()
    const text = wrapper.text()
    expect(text).toContain('全局采集链路')
    expect(text).toContain('今日同步量')
    expect(text).toContain('累计同步量')
    expect(text).toContain('接入机构数')
    expect(text).toContain('订阅表数')
    expect(text).toContain('探针数量')
    expect(text).toContain('目标库数量')
    expect(wrapper.find('[data-testid="target-db-count"]').text()).toBe('5')
    wrapper.unmount()
  })
})

describe('LargeScreenCenter 今日目标库同步量（R09）', () => {
  it('全量列出目标库，零值行保留三个 0，标题不带 Top10，行数与目标库数量一致', async () => {
    const targets = [
      item('T1', '目标库甲', 40, 0),
      item('T2', '目标库乙', 0, 0),
      item('T3', '目标库丙', 0, 0),
      item('T4', '目标库丁', 9, 1),
      item('T5', '目标库戊', 0, 0),
    ]
    const wrapper = mountCenter({
      coverageStats: coverage({ targetDbCount: 5 }),
      targetDatabases: targets,
    })
    await flushPromises()

    const html = wrapper.text()
    expect(html).toContain('今日目标库同步量')
    expect(html).not.toContain('Top10')

    const rows = wrapper.findAll('[data-target-id]')
    expect(rows).toHaveLength(5)
    expect(rows.map((r) => r.attributes('data-target-id'))).toEqual(['T1', 'T2', 'T3', 'T4', 'T5'])

    // 零值行保留；成功、同步按 R24 万条显示为 0.00，错误量按 R51 显示普通色 0
    const zeroRow = rows[1].findAll('td')
    expect(zeroRow.map((td) => td.text())).toEqual(['目标库乙', '0.00', '0', '0.00'])

    expect(wrapper.find('[data-testid="target-db-count"]').text()).toBe('5')
    wrapper.unmount()
  })

  it('空清单显示“暂无目标库”', async () => {
    const wrapper = mountCenter({ coverageStats: coverage({ targetDbCount: 0 }), targetDatabases: [] })
    await flushPromises()
    expect(wrapper.find('[data-testid="target-empty"]').text()).toBe('暂无目标库')
    expect(wrapper.find('[data-testid="target-list"]').exists()).toBe(false)
    wrapper.unmount()
  })
})

describe('LargeScreenCenter 中央动态单位（R47/A65）', () => {
  it.each([
    [0, '0', '条'],
    [9999, '9,999', '条'],
    [10000, '1.00', '万条'],
    [34639725, '3,463.97', '万条'],
    [99999999, '10,000.00', '万条'],
    [100000000, '1.00', '亿条'],
    [154009003, '1.54', '亿条'],
  ])('原始 %i → %s %s，且悬停为精确整数', async (raw, value, unit) => {
    const wrapper = mountCenter({
      coreMetrics: metrics({ todaySync: raw, cumulativeSync: raw }),
    })
    await flushPromises()
    const nums = wrapper.findAll('.lsc-hero-kpi-num')
    expect(nums).toHaveLength(2)
    for (const num of nums) {
      expect(num.findAll('span')[0].text()).toBe(value)
      expect(num.find('.lsc-hero-kpi-unit').text()).toBe(unit)
      expect(num.attributes('title')).toBe(`${raw.toLocaleString('en-US')} 条`)
    }
    wrapper.unmount()
  })

  it('今日与累计各自按原始条数独立换单位', async () => {
    const wrapper = mountCenter({
      coreMetrics: metrics({ todaySync: 9999, cumulativeSync: 154009003 }),
    })
    await flushPromises()
    const nums = wrapper.findAll('.lsc-hero-kpi-num')
    expect(nums[0].findAll('span')[0].text()).toBe('9,999')
    expect(nums[0].find('.lsc-hero-kpi-unit').text()).toBe('条')
    expect(nums[0].attributes('title')).toBe('9,999 条')
    expect(nums[1].findAll('span')[0].text()).toBe('1.54')
    expect(nums[1].find('.lsc-hero-kpi-unit').text()).toBe('亿条')
    expect(nums[1].attributes('title')).toBe('154,009,003 条')
    wrapper.unmount()
  })

  it('两指标区等宽、中线固定居中，标题与数值含单位各自水平居中', async () => {
    const wrapper = mountCenter({
      coreMetrics: metrics({ todaySync: 9999, cumulativeSync: 154009003 }),
    })
    await flushPromises()
    const kpis = wrapper.findAll('.lsc-hero-kpi')
    expect(kpis).toHaveLength(2)
    expect(wrapper.findAll('.lsc-hero-divider')).toHaveLength(1)
    for (const kpi of kpis) {
      expect(kpi.find('.lsc-hero-kpi-label').exists()).toBe(true)
      expect(kpi.find('.lsc-hero-kpi-num').exists()).toBe(true)
    }
    const source = readFileSync(
      resolve(process.cwd(), 'src/views/large-screen/LargeScreenCenter.vue'),
      'utf8',
    )
    expect(source).toMatch(
      /\.lsc-center-hero-kpis\s*\{[^}]*grid-template-columns:\s*minmax\(0,\s*1fr\)\s+1px\s+minmax\(0,\s*1fr\)/,
    )
    expect(source).toMatch(/\.lsc-hero-kpi\s*\{[^}]*align-items:\s*center/)
    expect(source).toMatch(/\.lsc-hero-kpi\s*\{[^}]*text-align:\s*center/)
    expect(source).not.toMatch(/\.lsc-hero-kpi\s*\{[^}]*align-items:\s*flex-end/)
    expect(source).not.toMatch(/\.lsc-hero-kpi\.right-kpi\s*\{[^}]*align-items:\s*flex-start/)
    wrapper.unmount()
  })
})

describe('LargeScreenCenter 目标库单位与错误量（R51/A69）', () => {
  it('四列表头与单位正确，取消标题栏统一单位', async () => {
    const wrapper = mountCenter({ targetDatabases: [item('T1', '目标库甲', 100, 1)] })
    await flushPromises()
    const headers = wrapper.findAll('thead th').map((th) => th.text())
    expect(headers).toEqual(['目标库名称', '成功量（万条）', '错误量（条）', '同步量（万条）'])
    expect(wrapper.text()).not.toContain('单位：万条')
    wrapper.unmount()
  })

  it('错误量 0、1、12、1,234 精确整数显示，正数红色、零普通色；成功与同步保留万条及精确悬停', async () => {
    const wrapper = mountCenter({
      targetDatabases: [
        item('T1', '零错误库', 10000, 0),
        item('T2', '一错误库', 100, 1),
        item('T3', '十二错误库', 1000, 12),
        item('T4', '千错误库', 20000, 1234),
      ],
    })
    await flushPromises()
    const rows = wrapper.findAll('[data-target-id]')
    expect(rows).toHaveLength(4)

    const cells = rows.map((r) => r.findAll('td'))
    const texts = cells.map((tds) => tds.map((td) => td.text()))
    expect(texts[0]).toEqual(['零错误库', '1.00', '0', '1.00'])
    expect(texts[1][2]).toBe('1')
    expect(texts[2][2]).toBe('12')
    expect(texts[3][2]).toBe('1,234')
    expect(texts[1][1]).toBe('0.01')
    expect(texts[1][3]).toBe('0.01')
    expect(texts[3][1]).toBe('2.00')
    expect(texts[3][3]).toBe('2.12')

    expect(cells[0][2].classes()).not.toContain('lsc-td-error')
    for (const i of [1, 2, 3]) {
      expect(cells[i][2].classes()).toContain('lsc-td-error')
      expect(cells[i][2].attributes('title')).toBe(`${texts[i][2]} 条`)
    }
    // 峰值行（T4）错误量同为红色（CSS 规则不因高亮行被覆盖）
    expect(rows[3].classes()).toContain('lsc-active-row')
    // 成功与同步量悬停保留原始条数
    expect(cells[0][1].attributes('title')).toBe('10,000 条')
    expect(cells[0][3].attributes('title')).toBe('10,000 条')
    expect(cells[3][1].attributes('title')).toBe('20,000 条')
    expect(cells[3][3].attributes('title')).toBe('21,234 条')
    // 长名称省略依赖单行省略样式与完整 title
    expect(cells[0][0].classes()).toContain('lsc-td-name')
    wrapper.unmount()
  })
})
