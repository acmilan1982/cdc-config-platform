import { describe, it, expect } from 'vitest'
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

    // 零值行保留；数值列按 R24 万条规则显示为 0.00
    const zeroRow = rows[1].findAll('td')
    expect(zeroRow.map((td) => td.text())).toEqual(['目标库乙', '0.00', '0.00', '0.00'])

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
