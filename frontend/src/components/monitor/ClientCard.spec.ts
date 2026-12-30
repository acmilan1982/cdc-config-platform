import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'
import ElementPlus from 'element-plus'
import ClientCard from './ClientCard.vue'
import type {
  SourceModificationVO,
  ZooKeeperClientVO,
  ZooKeeperJobVO
} from '@/types/monitor'

import { ElMessage } from 'element-plus'

const successSpy = vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
vi.spyOn(ElMessage, 'error').mockImplementation(() => undefined as never)
vi.spyOn(ElMessage, 'warning').mockImplementation(() => undefined as never)
vi.spyOn(ElMessage, 'info').mockImplementation(() => undefined as never)

function smSuccess(time: string | null = '2026-12-29 09:30:00'): SourceModificationVO {
  return {
    status: 'SUCCESS',
    latestModifiedTime: time,
    queryEndedAt: '2026-12-29 09:31:00',
    failedAt: null,
    reason: null,
    errors: []
  }
}

function baseJob(overrides: Partial<ZooKeeperJobVO> = {}): ZooKeeperJobVO {
  return {
    jobName: 'my-19c',
    jobPath: '/bsoft-cdc/clients/hosp-006/jobs/my-19c',
    displayName: '生产库',
    running: true,
    statusCode: '1101',
    statusMessage: '正常运行',
    detailInfo: 'java.sql.SQLException: detail',
    scn: '31120290432',
    scnUpdateTime: '2026-12-29 09:00:00',
    scnStale: false,
    scnStaleThresholdHours: 24,
    scnStaleDurationSeconds: 0,
    readStatus: 'OK',
    warnings: null,
    sourceModification: smSuccess(),
    ...overrides
  }
}

function baseClient(overrides: Partial<ZooKeeperClientVO> = {}): ZooKeeperClientVO {
  return {
    clientName: 'hosp-006',
    clientPath: '/bsoft-cdc/clients/hosp-006',
    online: true,
    ip: '10.16.18.86:10003',
    statusCode: '1002',
    statusMessage: '正常',
    detailInfo: 'java.sql.SQLException: detail',
    updateTime: '2026-12-29 09:00:00',
    pid: '12345',
    instanceId: 'inst-1',
    startTime: '2026-12-28 08:00:00',
    readStatus: 'OK',
    warnings: null,
    jobs: [baseJob()],
    ...overrides
  }
}

const wrappers: VueWrapper[] = []

async function mountCard(client: ZooKeeperClientVO): Promise<VueWrapper> {
  const wrapper = mount(ClientCard, {
    props: { client },
    global: { plugins: [ElementPlus] },
    attachTo: document.body
  })
  wrappers.push(wrapper)
  await flushPromises()
  await nextTick()
  await flushPromises()
  return wrapper
}

async function hoverSmCell(wrapper: VueWrapper, index = 0): Promise<HTMLElement> {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  const cells = wrapper.findAll('.sm-cell')
  await cells[index].trigger('mouseenter')
  await vi.advanceTimersByTimeAsync(450)
  await nextTick()
  const contents = Array.from(document.querySelectorAll('.sm-popover-content')) as HTMLElement[]
  const visible = contents.filter((el) => {
    const popper = el.closest('.el-popper') as HTMLElement | null
    return !popper || popper.style.display !== 'none'
  })
  return visible[visible.length - 1]
}

beforeEach(() => {
  vi.clearAllMocks()
})

afterEach(() => {
  vi.useRealTimers()
  while (wrappers.length > 0) {
    wrappers.pop()?.unmount()
  }
  document.body.innerHTML = ''
})

describe('ClientCard 探针三态与基本字段', () => {
  it('online=true 展示在线样式，不出现离线或未知类', async () => {
    const wrapper = await mountCard(baseClient({ online: true }))
    expect(wrapper.text()).toContain('在线')
    expect(wrapper.find('.online-dot').classes()).toContain('online')
    expect(wrapper.find('.client-card').classes()).not.toContain('offline')
    expect(wrapper.find('.client-card').classes()).not.toContain('unknown')
  })

  it('online=false 展示离线样式与红色呼吸圆点', async () => {
    const wrapper = await mountCard(baseClient({ online: false, detailInfo: 'offline detail' }))
    expect(wrapper.text()).toContain('离线')
    expect(wrapper.find('.online-dot').classes()).toContain('offline')
    expect(wrapper.find('.client-card').classes()).toContain('offline')
    expect(wrapper.find('.client-card').classes()).not.toContain('unknown')
    expect(wrapper.find('.detail-content').classes()).toContain('terminal-text--error')
  })

  it('online=null 展示未知文字、浅橙卡片与 unknown 圆点，不归为离线', async () => {
    const wrapper = await mountCard(baseClient({ online: null }))
    expect(wrapper.text()).toContain('未知')
    expect(wrapper.find('.online-dot').classes()).toContain('unknown')
    expect(wrapper.find('.client-card').classes()).toContain('unknown')
    expect(wrapper.find('.client-card').classes()).not.toContain('offline')
    expect(wrapper.find('.detail-content').classes()).not.toContain('terminal-text--error')
  })

  it('缺失字段使用占位符，路径展示在卡头提示内容中', async () => {
    const wrapper = await mountCard(
      baseClient({
        ip: null,
        statusCode: null,
        statusMessage: null,
        updateTime: null,
        pid: '--',
        startTime: '--'
      })
    )
    const text = wrapper.text()
    expect(text).toContain('IP')
    expect(text).toContain('—')
    expect(text).toContain('--')
    expect(wrapper.find('.card-header').text()).toContain('hosp-006')
  })

  it('客户端告警与任务告警就近显示且不覆盖已知状态', async () => {
    const wrapper = await mountCard(
      baseClient({
        warnings: ['alive 读取失败'],
        jobs: [baseJob({ warnings: ['SCN 读取失败'], sourceModification: smSuccess() })]
      })
    )
    const text = wrapper.text()
    expect(text).toContain('alive 读取失败')
    expect(text).toContain('SCN 读取失败')
    expect(text).toContain('在线')
  })

  it('readStatus=ERROR 且无告警时显示读取异常', async () => {
    const wrapper = await mountCard(baseClient({ readStatus: 'ERROR', warnings: [] }))
    expect(wrapper.text()).toContain('读取异常')
  })
})

describe('ClientCard 详情复制与空态', () => {
  it('空 detailInfo 显示占位符，复制不写剪贴板', async () => {
    const writeText = vi.fn()
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true
    })
    const wrapper = await mountCard(baseClient({ detailInfo: null }))
    expect(wrapper.find('.detail-content').text()).toContain('(无详细信息)')
    const copyBtn = wrapper.find('.detail-header button')
    await copyBtn.trigger('click')
    expect(writeText).not.toHaveBeenCalled()
  })

  it('复制完整脱敏详情并提示成功', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true
    })
    const wrapper = await mountCard(baseClient({ detailInfo: 'line1\nline2' }))
    await wrapper.find('.detail-header button').trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenCalledWith('line1\nline2')
    expect(successSpy).toHaveBeenCalledWith('已复制到剪贴板')
  })

  it('复制后端脱敏后的多行诊断文本，保留安全错误码且不额外改写内容', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true
    })
    const safeText =
      'SQLException: ORA-00257: [异常详情已脱敏]\narchive log full\n[SQL 已脱敏]\n[异常位置已省略]'
    const wrapper = await mountCard(baseClient({ detailInfo: safeText }))
    const rendered = wrapper.find('.detail-content').text()
    expect(rendered).toContain('ORA-00257')
    expect(rendered).toContain('archive log full')
    expect(rendered).not.toContain('jdbc:')
    expect(rendered).not.toContain('SELECT ')

    await wrapper.find('.detail-header button').trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenCalledWith(safeText)
    expect(writeText.mock.calls[0][0]).not.toContain('password')
    expect(successSpy).toHaveBeenCalledWith('已复制到剪贴板')
  })
})

describe('ClientCard 任务表与第五列', () => {
  it('列顺序为任务名称、状态描述、SCN、SCN 更新时间、订阅表最近修改时间', async () => {
    const wrapper = await mountCard(baseClient())
    const headers = wrapper.findAll('.el-table__header-wrapper th').map((th) => th.text().trim())
    expect(headers).toEqual(['任务名称', '状态描述', 'SCN', 'SCN 更新时间', '订阅表最近修改时间'])
    // 第五列表头不带触发节点
    const headerCells = wrapper.findAll('.el-table__header-wrapper th')
    expect(headerCells[4].find('.sm-cell').exists()).toBe(false)
  })

  it('任务按 jobName 升序，displayName 缺失时回退 jobName', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({ jobName: 'job-b', displayName: '' }),
          baseJob({ jobName: 'job-a', displayName: '展示A' })
        ]
      })
    )
    const names = wrapper.findAll('.job-name-text').map((el) => el.text())
    expect(names).toEqual(['展示A', 'job-b'])
  })

  it('空 SCN 显示“—”；仅 scnStale=true 突出 SCN 更新时间', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({ jobName: 'a', scn: null, scnUpdateTime: null, scnStale: null }),
          baseJob({ jobName: 'b', scnStale: true }),
          baseJob({ jobName: 'c', scnStale: false })
        ]
      })
    )
    expect(wrapper.findAll('.scn-value--empty').length).toBe(1)
    expect(wrapper.findAll('.scn-value--empty')[0].text()).toBe('—')
    const stale = wrapper.findAll('.scn-time-stale')
    expect(stale.length).toBe(1)
    expect(stale[0].text()).toBe('2026-12-29 09:00:00')
  })

  it('无任务保留卡片且计数为 0；超过 8 项任务区可滚动', async () => {
    const empty = await mountCard(baseClient({ jobs: [] }))
    expect(empty.text()).toContain('采集任务 (0)')
    expect(empty.find('.jobs-table-wrap').classes()).not.toContain('scrollable')

    const manyJobs = Array.from({ length: 9 }, (_, i) =>
      baseJob({ jobName: `job-${String(i).padStart(2, '0')}`, displayName: `任务${i}` })
    )
    const many = await mountCard(baseClient({ jobs: manyJobs }))
    expect(many.text()).toContain('采集任务 (9)')
    expect(many.find('.jobs-table-wrap').classes()).toContain('scrollable')
  })

  it('SUCCESS 有值展示时间，悬停显示源库查询完成时间', async () => {
    const wrapper = await mountCard(baseClient())
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('2026-12-29 09:30:00')
    expect(cell.classes()).toContain('sm-text--normal')
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    expect(pop.textContent).toContain('源库查询完成时间：2026-12-29 09:31:00')
  })

  it('SUCCESS 无修改记录展示灰色文字，悬停仍显示查询完成时间', async () => {
    const wrapper = await mountCard(
      baseClient({ jobs: [baseJob({ sourceModification: smSuccess(null) })] })
    )
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('暂无修改监控记录')
    expect(cell.classes()).toContain('sm-text--muted')
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    expect(pop.textContent).toContain('源库查询完成时间：2026-12-29 09:31:00')
  })

  it('PENDING 展示灰色“查询中”，悬停无查询时间', async () => {
    const sm: SourceModificationVO = {
      status: 'PENDING',
      latestModifiedTime: null,
      queryEndedAt: null,
      failedAt: null,
      reason: null,
      errors: []
    }
    const wrapper = await mountCard(baseClient({ jobs: [baseJob({ sourceModification: sm })] }))
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('查询中')
    expect(cell.classes()).toContain('sm-text--muted')
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    expect(pop.textContent).toContain('无查询时间')
  })

  it('NO_SUBSCRIPTION 展示灰色“暂无订阅表”，悬停无查询时间', async () => {
    const sm: SourceModificationVO = {
      status: 'NO_SUBSCRIPTION',
      latestModifiedTime: null,
      queryEndedAt: null,
      failedAt: null,
      reason: null,
      errors: []
    }
    const wrapper = await mountCard(baseClient({ jobs: [baseJob({ sourceModification: sm })] }))
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('暂无订阅表')
    expect(cell.classes()).toContain('sm-text--muted')
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    expect(pop.textContent).toContain('无查询时间')
  })

  it('PARSE_FAILED 展示红色纯文字与逐项定位，整条为空显示 DATA_SOURCE_TABLE，无查询时间', async () => {
    const sm: SourceModificationVO = {
      status: 'PARSE_FAILED',
      latestModifiedTime: null,
      queryEndedAt: null,
      failedAt: '2026-12-29 10:02:03',
      reason: null,
      errors: [
        {
          sourceId: 'S1',
          subscriptionId: 'SUB1',
          field: 'DATA_SOURCE_TABLE',
          position: null,
          code: 'E24',
          excerpt: '',
          reason: '订阅表清单为空'
        },
        {
          sourceId: 'S1',
          subscriptionId: 'SUB2',
          field: 'DATA_SOURCE_TABLE',
          position: 3,
          code: 'E29',
          excerpt: 'S1.***.',
          reason: '缺少表名'
        }
      ]
    }
    const wrapper = await mountCard(baseClient({ jobs: [baseJob({ sourceModification: sm })] }))
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('订阅表解析失败')
    expect(cell.classes()).toContain('sm-text--error')
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    const text = pop.textContent ?? ''
    expect(text).toContain('失败时间：2026-12-29 10:02:03')
    expect(text).toContain('源库 ID：S1')
    expect(text).toContain('订阅记录 ID：SUB1')
    expect(text).toContain('原位置：DATA_SOURCE_TABLE')
    expect(text).toContain('原因：订阅表清单为空')
    expect(text).toContain('订阅记录 ID：SUB2')
    expect(text).toContain('原位置：3')
    expect(text).toContain('脱敏内容：S1.***.')
    expect(text).toContain('原因：缺少表名')
    expect(text).not.toContain('查询结束时间')
  })

  it('PARSE_FAILED 弹层仅展示脱敏摘要，不泄露错误前缀或敏感表名', async () => {
    const sm: SourceModificationVO = {
      status: 'PARSE_FAILED',
      latestModifiedTime: null,
      queryEndedAt: null,
      failedAt: '2026-12-29 10:02:03',
      reason: null,
      errors: [
        {
          sourceId: 'S1',
          subscriptionId: 'SUB1',
          field: 'DATA_SOURCE_TABLE',
          position: 1,
          code: 'E28',
          excerpt: '***.***.***',
          reason: '表项前缀与源库 ID 不匹配'
        },
        {
          sourceId: 'S1',
          subscriptionId: 'SUB2',
          field: 'DATA_SOURCE_TABLE',
          position: 2,
          code: 'E27',
          excerpt: 'S1.***',
          reason: '源表格式错误，应为源库ID.Schema.表名'
        }
      ]
    }
    const wrapper = await mountCard(baseClient({ jobs: [baseJob({ sourceModification: sm })] }))
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    const text = pop.textContent ?? ''
    expect(text).toContain('脱敏内容：***.***.***')
    expect(text).toContain('脱敏内容：S1.***')
    expect(text).toContain('表项前缀与源库 ID 不匹配')
    expect(text).not.toContain('S2.')
    expect(text).not.toContain('SECRET')
    expect(pop.querySelector('img')).toBeNull()
  })

  it('FAILED 已访问源库展示查询结束时间，原因按换行逐条展示且按纯文本安全渲染', async () => {
    const sm: SourceModificationVO = {
      status: 'FAILED',
      latestModifiedTime: null,
      queryEndedAt: '2026-12-29 10:05:00',
      failedAt: null,
      reason: '地址无效：连接地址缺失\n<img src=x onerror=alert(1)>',
      errors: []
    }
    const wrapper = await mountCard(baseClient({ jobs: [baseJob({ sourceModification: sm })] }))
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('查询失败')
    expect(cell.classes()).toContain('sm-text--error')
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    const text = pop.textContent ?? ''
    expect(text).toContain('查询结束时间：2026-12-29 10:05:00')
    expect(text).not.toContain('失败时间：')
    expect(text).toContain('地址无效：连接地址缺失')
    expect(text).toContain('<img src=x onerror=alert(1)>')
    expect(pop.querySelector('img')).toBeNull()
  })

  it('FAILED 未访问源库展示失败时间与队列满原因', async () => {
    const sm: SourceModificationVO = {
      status: 'FAILED',
      latestModifiedTime: null,
      queryEndedAt: null,
      failedAt: '2026-12-29 10:06:00',
      reason: '后台查询任务队列已满',
      errors: []
    }
    const wrapper = await mountCard(baseClient({ jobs: [baseJob({ sourceModification: sm })] }))
    const pop = await hoverSmCell(wrapper)
    expect(pop).toBeTruthy()
    const text = pop.textContent ?? ''
    expect(text).toContain('失败时间：2026-12-29 10:06:00')
    expect(text).not.toContain('查询结束时间')
    expect(text).toContain('后台查询任务队列已满')
  })

  it('多行任务各自第五列独立渲染，无旧值拼接', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({ jobName: 'a', sourceModification: smSuccess('2026-12-29 09:00:00') }),
          baseJob({
            jobName: 'b',
            sourceModification: {
              status: 'PENDING',
              latestModifiedTime: null,
              queryEndedAt: null,
              failedAt: null,
              reason: null,
              errors: []
            }
          })
        ]
      })
    )
    const cells = wrapper.findAll('.sm-cell')
    expect(cells[0].text()).toBe('2026-12-29 09:00:00')
    expect(cells[1].text()).toBe('查询中')
  })
})
