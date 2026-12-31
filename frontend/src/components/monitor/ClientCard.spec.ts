import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'
import ElementPlus from 'element-plus'
import ClientCard from './ClientCard.vue'
import SourceModificationDetailDialog from './SourceModificationDetailDialog.vue'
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

function sm(overrides: Partial<SourceModificationVO> = {}): SourceModificationVO {
  return {
    status: 'SUCCESS',
    latestModifiedTime: '2026-12-29 09:30:00',
    queryEndedAt: '2026-12-29 09:31:00',
    failedAt: null,
    reason: null,
    failureStage: null,
    exceptionType: null,
    exceptionMessage: null,
    stackTrace: null,
    errors: [],
    ...overrides
  }
}

function smSuccess(time: string | null = '2026-12-29 09:30:00'): SourceModificationVO {
  return sm({ latestModifiedTime: time })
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

function visibleSmPopover(): HTMLElement | null {
  const contents = Array.from(document.querySelectorAll('.sm-popover-content')) as HTMLElement[]
  const visible = contents.filter((el) => {
    const popper = el.closest('.el-popper') as HTMLElement | null
    return !popper || popper.style.display !== 'none'
  })
  return visible[visible.length - 1] ?? null
}

function visibleReasonTooltipTexts(): string[] {
  return (Array.from(document.querySelectorAll('.el-popper.zk-reason-tooltip')) as HTMLElement[])
    .filter((el) => el.style.display !== 'none')
    .map((el) => {
      const content = el.querySelector('.el-popper__content') as HTMLElement | null
      return (content ?? el).textContent?.trim() ?? ''
    })
    .filter((text) => text.length > 0)
}

async function hoverElementAndWait(target: { trigger: (event: string) => Promise<void> }, ms = 350): Promise<void> {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  await target.trigger('mouseenter')
  await vi.advanceTimersByTimeAsync(ms)
  await nextTick()
  await flushPromises()
}

async function hoverSmCell(wrapper: VueWrapper, index = 0): Promise<HTMLElement> {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  const cells = wrapper.findAll('.sm-cell')
  await cells[index].trigger('mouseenter')
  await vi.advanceTimersByTimeAsync(450)
  await nextTick()
  const pop = visibleSmPopover()
  if (!pop) throw new Error('sm popover not visible')
  return pop
}

async function clickSmDetailLink(wrapper: VueWrapper, index = 0): Promise<HTMLElement> {
  const pop = await hoverSmCell(wrapper, index)
  const link = pop.querySelector('.sm-detail-link') as HTMLButtonElement | null
  if (!link) throw new Error('detail link not found')
  link.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  vi.useRealTimers()
  await flushPromises()
  await nextTick()
  await flushPromises()
  const body = document.querySelector('.sm-detail-body') as HTMLElement | null
  if (!body) throw new Error('detail dialog body not rendered')
  return body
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

  it('R3-04 缺失或空白字段统一使用 -- 占位，路径展示在卡头提示内容中', async () => {
    const wrapper = await mountCard(
      baseClient({
        ip: '   ',
        statusCode: null,
        statusMessage: '',
        updateTime: null,
        pid: '',
        startTime: '  '
      })
    )
    const contents = wrapper.findAll('.el-descriptions__content').map((el) => el.text().trim())
    expect(contents).toEqual(['--', '--', '--', '--', '--', '--'])
    expect(wrapper.find('.card-header').text()).toContain('hosp-006')
  })

  it('R3 移除卡片与任务告警条，告警不在卡片文本中展示且不覆盖已知状态', async () => {
    const wrapper = await mountCard(
      baseClient({
        readStatus: 'PARTIAL',
        warnings: ['alive 读取失败'],
        jobs: [
          baseJob({
            readStatus: 'PARTIAL',
            warnings: ['SCN 读取失败'],
            sourceModification: smSuccess()
          })
        ]
      })
    )
    const text = wrapper.text()
    expect(text).toContain('在线')
    expect(wrapper.find('.el-alert').exists()).toBe(false)
    expect(wrapper.find('.card-alert').exists()).toBe(false)
    expect(wrapper.find('.jobs-alert').exists()).toBe(false)
    expect(text).not.toContain('alive 读取失败')
    expect(text).not.toContain('SCN 读取失败')
    expect(text).not.toContain('读取异常')
  })

  it('R4 P01 未知文字悬停显示本探针警告，圆点与在线离线无提示，详情和正文不写原因', async () => {
    const probeReason =
      '检查探针 alive 节点存在性失败：节点路径=/bsoft-cdc/clients/hosp-006/alive；异常类型=org.apache.zookeeper.KeeperException$OperationTimeoutException；异常消息=为空'
    const jobReason =
      '读取任务 status 节点失败：节点路径=/bsoft-cdc/clients/hosp-006/jobs/my-19c/status；原因=节点内容不是合法 JSON'
    const wrapper = await mountCard(
      baseClient({
        online: null,
        readStatus: 'ERROR',
        warnings: ['客户端 hosp-006 存在读取异常', probeReason],
        detailInfo: '探针 status.detailInfo 原文',
        jobs: [
          baseJob({
            readStatus: 'PARTIAL',
            warnings: [jobReason],
            sourceModification: sm({
              status: 'FAILED',
              failedAt: '2026-12-29 10:08:00',
              reason: '第五列独立错误'
            })
          })
        ]
      })
    )
    expect(wrapper.find('.online-text--unknown').text()).toBe('未知')
    expect(wrapper.find('.online-dot').classes()).toContain('unknown')
    expect(wrapper.find('.path-icon').exists()).toBe(true)
    expect(wrapper.find('.el-alert').exists()).toBe(false)
    expect(wrapper.find('.detail-content').text()).toBe('探针 status.detailInfo 原文')
    expect(wrapper.text()).not.toContain(probeReason)
    expect(wrapper.text()).not.toContain(jobReason)
    expect(wrapper.text()).not.toContain('客户端 hosp-006 存在读取异常')
    expect(wrapper.find('.online-dot').classes()).not.toContain('zk-reason-tooltip')

    await hoverElementAndWait(wrapper.find('.online-text--unknown'))
    const tooltips = visibleReasonTooltipTexts()
    expect(tooltips).toEqual([probeReason])
    expect(tooltips[0]).not.toContain(jobReason)
    expect(tooltips[0]).not.toContain('第五列独立错误')
    expect(tooltips[0]).not.toContain('存在读取异常')
  })

  it('R4 P01 未知且无警告时悬停显示兜底原因，圆点不触发提示', async () => {
    const wrapper = await mountCard(baseClient({ online: null, warnings: null, detailInfo: null }))
    await hoverElementAndWait(wrapper.find('.online-dot'))
    expect(visibleReasonTooltipTexts()).toEqual([])

    await hoverElementAndWait(wrapper.find('.online-text--unknown'))
    expect(visibleReasonTooltipTexts()).toEqual(['状态未知'])
  })

  it('R4 P01 在线与离线文字的悬停均不显示未知原因提示', async () => {
    const online = await mountCard(
      baseClient({ clientName: 'online-probe', online: true, warnings: ['不应出现的在线提示'] })
    )
    await hoverElementAndWait(online.find('.online-dot'))
    await hoverElementAndWait(online.find('.online-text'))
    expect(visibleReasonTooltipTexts()).toEqual([])
    expect(online.find('.online-text--unknown').exists()).toBe(false)

    const offline = await mountCard(
      baseClient({
        clientName: 'offline-probe',
        online: false,
        warnings: ['不应出现的离线提示']
      })
    )
    await hoverElementAndWait(offline.find('.online-dot'))
    await hoverElementAndWait(offline.find('.online-text'))
    expect(visibleReasonTooltipTexts()).toEqual([])
    expect(offline.find('.online-text--unknown').exists()).toBe(false)
  })
})

describe('ClientCard 详细信息：取消卡片复制（UI-09）并保留原文悬停与空态', () => {
  it('卡片内不存在任何复制按钮与复制逻辑，空 detailInfo 显示占位符', async () => {
    const wrapper = await mountCard(baseClient({ detailInfo: null }))
    expect(wrapper.find('.detail-content').text()).toContain('(无详细信息)')
    expect(wrapper.find('.detail-section button').exists()).toBe(false)
    expect(wrapper.find('.client-card button').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('复制')
    expect(successSpy).not.toHaveBeenCalled()
  })

  it('多行 detailInfo 保留三行省略与悬停全文（原文不被改写）', async () => {
    const rawDetail =
      'SQLException: ORA-00257: <img src=x onerror=alert(1)>\n第二行 archive log full\n第三行\n第四行 password=secret'
    const wrapper = await mountCard(baseClient({ detailInfo: rawDetail }))
    const content = wrapper.find('.detail-content')
    expect(content.text()).toBe(rawDetail)
    expect(content.classes()).not.toContain('empty')

    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    await content.trigger('mouseenter')
    await vi.advanceTimersByTimeAsync(400)
    await nextTick()
    const popover = Array.from(document.querySelectorAll('.detail-popover-content')) as HTMLElement[]
    const visible = popover.filter((el) => {
      const popper = el.closest('.el-popper') as HTMLElement | null
      return !popper || popper.style.display !== 'none'
    })
    expect(visible.length).toBeGreaterThan(0)
    const pop = visible[visible.length - 1]
    expect(pop.textContent).toBe(rawDetail)
    expect(pop.querySelector('img')).toBeNull()
  })
})

describe('ClientCard 任务表结构与列约束（UI-01）', () => {
  it('列顺序为任务名称、状态描述、SCN、SCN 更新时间、订阅表最近修改时间，表头第五列无触发节点', async () => {
    const wrapper = await mountCard(baseClient())
    const headers = wrapper.findAll('.el-table__header-wrapper th').map((th) => th.text().trim())
    expect(headers).toEqual(['任务名称', '状态描述', 'SCN', 'SCN 更新时间', '订阅表最近修改时间'])
    const headerCells = wrapper.findAll('.el-table__header-wrapper th')
    expect(headerCells[4].find('.sm-cell').exists()).toBe(false)
  })

  it('前三列弹性（min-width 90/55/80），两个时间列固定 160/170，状态列使用自定义单行渲染', async () => {
    const wrapper = await mountCard(baseClient())
    const columns = wrapper.findAllComponents({ name: 'ElTableColumn' })
    expect(columns.length).toBe(5)
    expect(columns[0].props('width')).toBeFalsy()
    expect(columns[0].props('minWidth')).toBe('90')
    expect(columns[1].props('width')).toBeFalsy()
    expect(columns[1].props('minWidth')).toBe('55')
    expect(columns[1].props('showOverflowTooltip')).toBeFalsy()
    expect(columns[2].props('width')).toBeFalsy()
    expect(columns[2].props('minWidth')).toBe('80')
    expect(columns[3].props('width')).toBe('160')
    expect(columns[4].props('width')).toBe('170')
    expect(wrapper.find('.status-col .status-text').exists()).toBe(true)
  })

  it('长任务名称、长状态描述与长 SCN 提供完整悬停内容', async () => {
    const longName = '这是一个非常非常长的生产数据库采集任务名称用于验证省略与完整悬停'
    const longStatus = '运行状态描述非常长需要能够省略并且悬停查看完整状态信息'
    const longScn = '99999999999999999999999999999'
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            jobName: 'job-long',
            displayName: longName,
            statusMessage: longStatus,
            scn: longScn
          })
        ]
      })
    )
    expect(wrapper.find('.job-name-text').text()).toBe(longName)
    const contentProps = wrapper
      .findAllComponents({ name: 'ElTooltip' })
      .map((tooltip) => tooltip.props('content'))
    expect(contentProps).toContain(longName)
    expect(contentProps).toContain(longStatus)
    expect(contentProps).toContain(longScn)
  })

  it('R3-06/R3-10 任务按 jobName 升序，任务名称仅取 displayName，空白显示 --；无任务计数 0；8/9/12 项滚动类边界', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({ jobName: 'job-b', displayName: '' }),
          baseJob({ jobName: 'job-c', displayName: '   ' }),
          baseJob({ jobName: 'job-a', displayName: ' 展示A ' })
        ]
      })
    )
    const names = wrapper.findAll('.job-name-text').map((el) => el.text())
    expect(names).toEqual(['展示A', '--', '--'])
    expect(wrapper.findAll('.job-name-text--empty').length).toBe(2)
    expect(wrapper.find('.job-name-text').text()).not.toContain('job-')
    expect(wrapper.findAll('.path-icon-small').length).toBe(3)
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    await wrapper.find('.path-icon-small').trigger('mouseenter')
    await vi.advanceTimersByTimeAsync(600)
    await nextTick()
    expect(document.body.textContent).toContain('任务标识：job-a')
    expect(document.body.textContent).toContain('节点路径：')
    vi.useRealTimers()

    const empty = await mountCard(baseClient({ jobs: [] }))
    expect(empty.text()).toContain('采集任务 (0)')
    expect(empty.find('.jobs-table-wrap').classes()).not.toContain('scrollable')

    const makeJobs = (count: number) =>
      Array.from({ length: count }, (_, i) =>
        baseJob({ jobName: `job-${String(i).padStart(2, '0')}`, displayName: `任务${i}` })
      )
    const eight = await mountCard(baseClient({ jobs: makeJobs(8) }))
    expect(eight.text()).toContain('采集任务 (8)')
    expect(eight.find('.jobs-table-wrap').classes()).not.toContain('scrollable')
    const many = await mountCard(baseClient({ jobs: makeJobs(9) }))
    expect(many.text()).toContain('采集任务 (9)')
    expect(many.find('.jobs-table-wrap').classes()).toContain('scrollable')
    const twelve = await mountCard(baseClient({ jobs: makeJobs(12) }))
    expect(twelve.text()).toContain('采集任务 (12)')
    expect(twelve.find('.jobs-table-wrap').classes()).toContain('scrollable')
  })

  it('R4 P04 displayName 真实 null 显示 -- 不回退 jobName，空格任务名亦不回退', async () => {
    const nullJob: ZooKeeperJobVO = baseJob({ jobName: 'job-null-name', displayName: null })
    const blankJob: ZooKeeperJobVO = baseJob({ jobName: 'job-blank-name', displayName: '   ' })
    const wrapper = await mountCard(baseClient({ jobs: [nullJob, blankJob] }))
    const names = wrapper.findAll('.job-name-text').map((el) => el.text())
    expect(names).toEqual(['--', '--'])
    expect(wrapper.findAll('.job-name-text--empty').length).toBe(2)
    expect(wrapper.text()).not.toContain('job-null-name')
    expect(wrapper.text()).not.toContain('job-blank-name')
  })

  it('R4 P02 长诊断警告按纯文本完整展示，不新增弹窗或改写详情与第五列', async () => {
    const longReason =
      '检查任务 alive 节点存在性失败：节点路径=/bsoft-cdc/clients/hosp-006/jobs/my-19c/alive；异常类型=org.apache.zookeeper.KeeperException$OperationTimeoutException；异常消息=为空；底层原因=java.util.concurrent.TimeoutException：无法在指定时间内完成读取且这是一段用于验证长行换行的超长诊断原因'
    const wrapper = await mountCard(
      baseClient({
        detailInfo: '探针详情原文保持不变',
        jobs: [
          baseJob({
            jobName: 'a',
            running: null,
            statusMessage: '状态获取失败',
            warnings: [longReason],
            readStatus: 'ERROR',
            sourceModification: smSuccess('2026-12-29 09:30:00')
          })
        ]
      })
    )
    expect(wrapper.find('.detail-content').text()).toBe('探针详情原文保持不变')
    expect(wrapper.findAll('.sm-cell')[0].text()).toBe('2026-12-29 09:30:00')
    expect(document.querySelector('.el-dialog')).toBeNull()
    await hoverElementAndWait(wrapper.find('.status-text'), 550)
    expect(visibleReasonTooltipTexts()).toEqual([longReason])
    expect(document.querySelector('.el-dialog')).toBeNull()
    const popper = document.querySelector('.el-popper.zk-reason-tooltip') as HTMLElement | null
    expect(popper).not.toBeNull()
  })

  it('R3-08 SCN 缺失或无效时两列均为 --；SCN 有效但时间无效仅时间占位；不依赖 running', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({ jobName: 'a', scn: null, scnUpdateTime: null, scnStale: null }),
          baseJob({
            jobName: 'b',
            scn: '  ',
            scnUpdateTime: '2026-12-29 09:00:00',
            scnStale: true
          }),
          baseJob({
            jobName: 'c',
            running: false,
            scn: '12345',
            scnUpdateTime: null,
            scnStale: true
          }),
          baseJob({
            jobName: 'd',
            running: false,
            scn: '67890',
            scnUpdateTime: '2026-12-29 09:00:00',
            scnStale: true,
            scnStaleThresholdHours: 24,
            scnStaleDurationSeconds: 90000
          })
        ]
      })
    )
    expect(wrapper.findAll('.scn-value--empty').length).toBe(2)
    expect(wrapper.findAll('.scn-value--empty').map((el) => el.text())).toEqual(['--', '--'])
    expect(wrapper.findAll('.scn-time-value--empty').length).toBe(3)
    expect(wrapper.findAll('.scn-time-value--empty').map((el) => el.text())).toEqual(['--', '--', '--'])
    expect(wrapper.findAll('.scn-value').map((el) => el.text())).toEqual(['--', '--', '12345', '67890'])
    expect(wrapper.findAll('.scn-time-value').map((el) => el.text())).toEqual([
      '--',
      '--',
      '--',
      '2026-12-29 09:00:00'
    ])
    const stale = wrapper.findAll('.scn-time-stale')
    expect(stale.length).toBe(1)
    expect(stale[0].text()).toBe('2026-12-29 09:00:00')
  })
})

describe('ClientCard R3 状态描述列', () => {
  it('R3-07 alive 确认存在且 description 有效时展示原描述', async () => {
    const wrapper = await mountCard(
      baseClient({ jobs: [baseJob({ running: true, statusMessage: '采集运行中' })] })
    )
    const status = wrapper.find('.status-col .status-text')
    expect(status.text()).toBe('采集运行中')
    expect(status.classes()).not.toContain('status-text--error')
  })

  it('R3-07 alive 确认不存在显示未运行，不使用红色错误', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            running: false,
            statusCode: '--',
            statusMessage: '未运行',
            warnings: ['job status 节点不存在']
          })
        ]
      })
    )
    const status = wrapper.find('.status-col .status-text')
    expect(status.text()).toBe('未运行')
    expect(status.classes()).not.toContain('status-text--error')
  })

  it('R3-07/R4 P03 其余局部状态异常统一红色状态获取失败并悬停具体原因，不串到第五列', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            jobName: 'a',
            running: null,
            statusCode: '--',
            statusMessage: '状态获取失败',
            warnings: ['job alive 检查失败'],
            readStatus: 'ERROR',
            sourceModification: smSuccess('2026-12-29 09:30:00')
          }),
          baseJob({
            jobName: 'b',
            running: true,
            statusCode: '--',
            statusMessage: '状态获取失败',
            warnings: ['job status 描述', 'job status description 不可用'],
            readStatus: 'PARTIAL',
            sourceModification: smSuccess('2026-12-29 08:00:00')
          }),
          baseJob({
            jobName: 'c',
            running: true,
            statusMessage: '',
            warnings: null,
            readStatus: 'OK'
          }),
          baseJob({
            jobName: 'd',
            running: null,
            statusCode: '--',
            statusMessage: '状态获取失败',
            warnings: null,
            readStatus: 'ERROR'
          })
        ]
      })
    )
    const statuses = wrapper.findAll('.status-col .status-text')
    expect(statuses.length).toBe(4)
    for (const el of statuses) {
      expect(el.text()).toBe('状态获取失败')
      expect(el.classes()).toContain('status-text--error')
    }
    const tooltipContents = wrapper
      .findAllComponents({ name: 'ElTooltip' })
      .map((tooltip) => tooltip.props('content'))
    expect(tooltipContents).toContain('job alive 检查失败')
    expect(tooltipContents).toContain('job status 描述；job status description 不可用')
    expect(tooltipContents).toContain('任务状态描述缺失')
    expect(tooltipContents).toContain('任务运行状态无法判定')
    const cells = wrapper.findAll('.sm-cell')
    expect(cells[0].text()).toBe('2026-12-29 09:30:00')
    expect(cells[1].text()).toBe('2026-12-29 08:00:00')
  })

  it('R4 P03 正常同文案保持普通样式，真实读取失败并列异常并悬停详细原因', async () => {
    const statusReason =
      '读取任务 status 节点失败：节点路径=/bsoft-cdc/clients/hosp-006/jobs/b/status；原因=节点内容不是合法 JSON'
    const descriptionReason =
      '读取任务 status 节点失败：节点路径=/bsoft-cdc/clients/hosp-006/jobs/c/status；原因=description 为空'
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            jobName: 'a',
            running: true,
            statusCode: '1101',
            statusMessage: '状态获取失败',
            warnings: null,
            readStatus: 'OK'
          }),
          baseJob({
            jobName: 'b',
            running: true,
            statusCode: '--',
            statusMessage: '状态获取失败',
            warnings: [statusReason],
            readStatus: 'PARTIAL'
          }),
          baseJob({
            jobName: 'c',
            running: true,
            statusCode: '--',
            statusMessage: '状态获取失败',
            warnings: [descriptionReason],
            readStatus: 'PARTIAL'
          }),
          baseJob({
            jobName: 'd',
            running: true,
            statusCode: '1101',
            statusMessage: '正常运行',
            warnings: [statusReason],
            readStatus: 'OK'
          }),
          baseJob({
            jobName: 'e',
            running: true,
            statusCode: '1101',
            statusMessage: '正常运行',
            warnings: null,
            readStatus: 'OK',
            scnStale: true,
            scnUpdateTime: '2026-12-29 09:00:00',
            sourceModification: sm({
              status: 'FAILED',
              latestModifiedTime: null,
              queryEndedAt: null,
              failedAt: '2026-12-29 10:08:00',
              reason: '第五列错误不影响状态'
            })
          }),
          baseJob({
            jobName: 'f',
            running: true,
            statusCode: '1101',
            statusMessage: '正常运行',
            warnings: null,
            readStatus: 'ERROR'
          })
        ]
      })
    )
    const statuses = wrapper.findAll('.status-col .status-text')
    expect(statuses.length).toBe(6)
    expect(statuses[0].text()).toBe('状态获取失败')
    expect(statuses[0].classes()).not.toContain('status-text--error')
    for (const index of [1, 2, 3, 5]) {
      expect(statuses[index].text()).toBe('状态获取失败')
      expect(statuses[index].classes()).toContain('status-text--error')
    }
    expect(statuses[4].text()).toBe('正常运行')
    expect(statuses[4].classes()).not.toContain('status-text--error')

    const tooltipContents = wrapper
      .findAllComponents({ name: 'ElTooltip' })
      .map((tooltip) => tooltip.props('content'))
    expect(tooltipContents).toContain(statusReason)
    expect(tooltipContents).toContain(descriptionReason)
    expect(tooltipContents).toContain('任务状态读取异常')

    await hoverElementAndWait(wrapper.findAll('.status-col .status-text')[1], 550)
    expect(visibleReasonTooltipTexts()).toContain(statusReason)
    const tooltipProps = wrapper
      .findAllComponents({ name: 'ElTooltip' })
      .map((tooltip) => tooltip.props('popperClass'))
    expect(tooltipProps).toContain('zk-reason-tooltip')

    expect(wrapper.findAll('.sm-cell')[4].text()).toBe('查询失败')
    expect(wrapper.findAll('.sm-cell')[4].classes()).toContain('sm-text--error')
    expect(wrapper.find('.scn-time-stale').text()).toBe('2026-12-29 09:00:00')
  })

  it('R4 P03/P02 正常读取且描述为状态获取失败文案时不按文案误判', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            jobName: 'a',
            running: true,
            statusMessage: '状态获取失败',
            warnings: null,
            readStatus: 'OK'
          })
        ]
      })
    )
    const status = wrapper.find('.status-col .status-text')
    expect(status.text()).toBe('状态获取失败')
    expect(status.classes()).not.toContain('status-text--error')
    const hovered = wrapper.find('.status-col .status-text')
    await hoverElementAndWait(hovered, 550)
    expect(visibleReasonTooltipTexts()).toEqual(['状态获取失败'])
  })
})

describe('ClientCard 第五列状态与悬停分层（UI-02/UI-03）', () => {
  it('SUCCESS 有值展示时间，悬停一行显示源库查询完成时间', async () => {
    const wrapper = await mountCard(baseClient())
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('2026-12-29 09:30:00')
    expect(cell.classes()).toContain('sm-text--normal')
    const pop = await hoverSmCell(wrapper)
    expect(pop.querySelectorAll('.sm-popover-line').length).toBe(1)
    expect(pop.textContent).toContain('源库查询完成时间：2026-12-29 09:31:00')
    expect(pop.querySelector('.sm-detail-link')).toBeNull()
  })

  it('SUCCESS 无修改记录展示灰色文字，悬停仍显示查询完成时间', async () => {
    const wrapper = await mountCard(
      baseClient({ jobs: [baseJob({ sourceModification: smSuccess(null) })] })
    )
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('暂无修改监控记录')
    expect(cell.classes()).toContain('sm-text--muted')
    const pop = await hoverSmCell(wrapper)
    expect(pop.textContent).toContain('源库查询完成时间：2026-12-29 09:31:00')
  })

  it('PENDING 展示灰色“查询中”，悬停无查询时间', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            sourceModification: sm({
              status: 'PENDING',
              latestModifiedTime: null,
              queryEndedAt: null
            })
          })
        ]
      })
    )
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('查询中')
    expect(cell.classes()).toContain('sm-text--muted')
    const pop = await hoverSmCell(wrapper)
    expect(pop.textContent).toContain('无查询时间')
    expect(pop.querySelector('.sm-detail-link')).toBeNull()
  })

  it('NO_SUBSCRIPTION 展示灰色“暂无订阅表”，悬停无查询时间', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            sourceModification: sm({
              status: 'NO_SUBSCRIPTION',
              latestModifiedTime: null,
              queryEndedAt: null
            })
          })
        ]
      })
    )
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('暂无订阅表')
    expect(cell.classes()).toContain('sm-text--muted')
    const pop = await hoverSmCell(wrapper)
    expect(pop.textContent).toContain('无查询时间')
  })

  it('PARSE_FAILED 悬停仅三行：失败时间、错误总数、查看详情链接；原始错误不在悬停摘要中', async () => {
    const longExcerpt = 'SECRET_SCHEMA.SECRET_TABLE_RAW_PAYLOAD'
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            sourceModification: sm({
              status: 'PARSE_FAILED',
              latestModifiedTime: null,
              queryEndedAt: null,
              failedAt: '2026-12-29 10:02:03',
              errors: [
                {
                  sourceId: 'S1',
                  subscriptionId: 'SUB1',
                  field: 'DATA_SOURCE_TABLE',
                  position: null,
                  code: 'E24',
                  excerpt: null,
                  reason: '订阅表清单为空'
                },
                {
                  sourceId: 'S1',
                  subscriptionId: 'SUB2',
                  field: 'DATA_SOURCE_TABLE',
                  position: 3,
                  code: 'E29',
                  excerpt: longExcerpt,
                  reason: '缺少表名'
                }
              ]
            })
          })
        ]
      })
    )
    const cell = wrapper.find('.sm-cell')
    expect(cell.text()).toBe('订阅表解析失败')
    expect(cell.classes()).toContain('sm-text--error')
    const pop = await hoverSmCell(wrapper)
    const lines = pop.querySelectorAll('.sm-popover-line')
    expect(lines.length).toBe(3)
    expect(lines[0].textContent).toContain('失败时间：2026-12-29 10:02:03')
    expect(lines[1].textContent).toContain('共 2 项订阅配置错误')
    expect(lines[2].querySelector('.sm-detail-link')?.textContent).toContain('查看详情')
    expect(pop.textContent).not.toContain(longExcerpt)
    expect(pop.textContent).not.toContain('订阅表清单为空')
    expect(pop.textContent).not.toContain('查询结束时间')
    expect(pop.querySelector('img')).toBeNull()
  })

  it('点击查看详情打开弹窗并传递原始错误项：整条为空显示 DATA_SOURCE_TABLE，原始内容不脱敏，标记不执行', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            sourceModification: sm({
              status: 'PARSE_FAILED',
              latestModifiedTime: null,
              queryEndedAt: null,
              failedAt: '2026-12-29 10:02:03',
              errors: [
                {
                  sourceId: 'S1',
                  subscriptionId: 'SUB1',
                  field: 'DATA_SOURCE_TABLE',
                  position: null,
                  code: 'E24',
                  excerpt: null,
                  reason: '订阅表清单为空'
                },
                {
                  sourceId: 'S1',
                  subscriptionId: 'SUB2',
                  field: 'DATA_SOURCE_TABLE',
                  position: 3,
                  code: 'E27',
                  excerpt: 'S1..SECRET_<img src=x onerror=alert(1)>',
                  reason: '源表格式错误，应为源库ID.Schema.表名'
                }
              ]
            })
          })
        ]
      })
    )
    const body = await clickSmDetailLink(wrapper)
    const text = body.textContent ?? ''
    expect(text).toContain('源库 ID：S1')
    expect(text).toContain('失败时间：2026-12-29 10:02:03')
    expect(text).toContain('共 2 项订阅配置错误')
    expect(text).toContain('订阅记录 ID：SUB1')
    expect(text).toContain('原位置：DATA_SOURCE_TABLE')
    expect(text).toContain('原始内容：(整条为空)')
    expect(text).toContain('原因：订阅表清单为空')
    expect(text).toContain('订阅记录 ID：SUB2')
    expect(text).toContain('原位置：3')
    expect(text).toContain('原始内容：S1..SECRET_<img src=x onerror=alert(1)>')
    expect(text).toContain('原因：源表格式错误，应为源库ID.Schema.表名')
    expect(text).not.toContain('查询结束时间')
    expect(body.querySelector('img')).toBeNull()
  })

  it('FAILED 已访问源库显示查询结束时间；单行原因直出，多行原因显示计数且不塞原文', async () => {
    const single = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            sourceModification: sm({
              status: 'FAILED',
              latestModifiedTime: null,
              queryEndedAt: '2026-12-29 10:05:00',
              failedAt: null,
              failureStage: 'CONFIG',
              reason: '地址无效：连接地址缺失'
            })
          })
        ]
      })
    )
    const singleCell = single.find('.sm-cell')
    expect(singleCell.text()).toBe('查询失败')
    expect(singleCell.classes()).toContain('sm-text--error')
    const singlePop = await hoverSmCell(single)
    const singleLines = singlePop.querySelectorAll('.sm-popover-line')
    expect(singleLines.length).toBe(3)
    expect(singleLines[0].textContent).toContain('查询结束时间：2026-12-29 10:05:00')
    expect(singleLines[1].textContent).toContain('地址无效：连接地址缺失')
    expect(singleLines[1].textContent).not.toContain('共 ')
    expect(singleLines[2].querySelector('.sm-detail-link')?.textContent).toContain('查看详情')
    expect(singlePop.textContent).not.toContain('失败时间：')

    const multi = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            sourceModification: sm({
              status: 'FAILED',
              latestModifiedTime: null,
              queryEndedAt: null,
              failedAt: '2026-12-29 10:06:00',
              failureStage: 'CONFIG',
              reason: '连接地址缺失\n<img src=x onerror=alert(1)>\n端口无效',
              exceptionType: 'java.lang.IllegalArgumentException',
              exceptionMessage: 'RAW_EXCEPTION_NOT_IN_SUMMARY',
              stackTrace: 'java.lang.IllegalArgumentException: RAW_EXCEPTION_NOT_IN_SUMMARY\n\tat A.b(A.java:1)'
            })
          })
        ]
      })
    )
    const multiPop = await hoverSmCell(multi)
    const multiLines = multiPop.querySelectorAll('.sm-popover-line')
    expect(multiLines.length).toBe(3)
    expect(multiLines[0].textContent).toContain('失败时间：2026-12-29 10:06:00')
    expect(multiLines[1].textContent).toContain('共 3 项数据源配置错误')
    expect(multiPop.textContent).not.toContain('连接地址缺失')
    expect(multiPop.textContent).not.toContain('RAW_EXCEPTION_NOT_IN_SUMMARY')
    expect(multiPop.textContent).not.toContain('java.lang.IllegalArgumentException')
    expect(multiPop.querySelector('img')).toBeNull()
  })

  it('FAILED 队列满显示可控短语；点击链接打开详情保留完整原因、异常类与折叠堆栈', async () => {
    const stack = 'java.util.concurrent.RejectedExecutionException: queue full\n\tat ThreadPoolExecutor.execute(ThreadPoolExecutor.java:1)'
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            sourceModification: sm({
              status: 'FAILED',
              latestModifiedTime: null,
              queryEndedAt: null,
              failedAt: '2026-12-29 10:07:00',
              failureStage: 'SUBMIT',
              reason: '后台查询任务队列已满',
              exceptionType: 'java.util.concurrent.RejectedExecutionException',
              exceptionMessage: 'queue full',
              stackTrace: stack
            })
          })
        ]
      })
    )
    const pop = await hoverSmCell(wrapper)
    expect(pop.textContent).toContain('失败时间：2026-12-29 10:07:00')
    expect(pop.textContent).toContain('后台查询任务队列已满')
    expect(pop.textContent).not.toContain('查询结束时间')

    vi.useRealTimers()
    const body = await clickSmDetailLink(wrapper)
    const text = body.textContent ?? ''
    expect(text).toContain('失败分类：后台任务提交失败（SUBMIT）')
    expect(text).toContain('异常类型：java.util.concurrent.RejectedExecutionException')
    expect(text).toContain('queue full')
    expect(body.querySelector('.sm-detail-stack')).toBeNull()
    const toggle = body.querySelector('.sm-detail-toggle') as HTMLButtonElement
    expect(toggle.textContent).toContain('展开堆栈')
    toggle.click()
    await nextTick()
    expect(body.querySelector('.sm-detail-stack')?.textContent).toContain('RejectedExecutionException')
  })

  it('详情弹窗锁定打开时的同次结果：刷新替换行数据不改变已打开内容，关闭后可打开新结果', async () => {
    const smV1 = sm({
      status: 'FAILED',
      latestModifiedTime: null,
      queryEndedAt: null,
      failedAt: '2026-12-29 10:08:00',
      failureStage: 'CONNECT',
      reason: 'V1_REASON',
      exceptionType: 'java.sql.SQLException',
      exceptionMessage: 'V1_MESSAGE',
      stackTrace: 'V1_STACK'
    })
    const wrapper = await mountCard(
      baseClient({ jobs: [baseJob({ jobName: 'a', sourceModification: smV1 })] })
    )
    const bodyV1 = await clickSmDetailLink(wrapper)
    expect(bodyV1.textContent).toContain('V1_REASON')
    // 堆栈默认折叠，展开后可查看完整内容
    expect(bodyV1.querySelector('.sm-detail-stack')).toBeNull()
    const stackToggle = bodyV1.querySelector('.sm-detail-toggle') as HTMLButtonElement
    expect(stackToggle).not.toBeNull()
    stackToggle.click()
    await nextTick()
    expect(bodyV1.querySelector('.sm-detail-stack')?.textContent).toContain('V1_STACK')

    const smV2 = sm({
      status: 'FAILED',
      latestModifiedTime: null,
      queryEndedAt: null,
      failedAt: '2026-12-29 10:09:00',
      failureStage: 'QUERY',
      reason: 'V2_REASON',
      exceptionType: 'java.sql.SQLException',
      exceptionMessage: 'V2_MESSAGE',
      stackTrace: 'V2_STACK'
    })
    await wrapper.setProps({
      client: baseClient({ jobs: [baseJob({ jobName: 'a', sourceModification: smV2 })] })
    })
    await flushPromises()
    await nextTick()
    const dialog = wrapper.findComponent(SourceModificationDetailDialog)
    expect(dialog.props('snapshot')?.sourceModification.reason).toBe('V1_REASON')
    expect(document.querySelector('.sm-detail-body')?.textContent).toContain('V1_REASON')
    expect(document.querySelector('.sm-detail-body')?.textContent).not.toContain('V2_REASON')

    dialog.vm.$emit('closed')
    await nextTick()
    expect(dialog.props('snapshot')).toBeNull()

    const bodyV2 = await clickSmDetailLink(wrapper)
    expect(bodyV2.textContent).toContain('V2_REASON')
    expect(bodyV2.textContent).not.toContain('V1_REASON')
  })

  it('多行任务各自第五列独立渲染，无旧值拼接', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({ jobName: 'a', sourceModification: smSuccess('2026-12-29 09:00:00') }),
          baseJob({
            jobName: 'b',
            sourceModification: sm({
              status: 'PENDING',
              latestModifiedTime: null,
              queryEndedAt: null
            })
          })
        ]
      })
    )
    const cells = wrapper.findAll('.sm-cell')
    expect(cells[0].text()).toBe('2026-12-29 09:00:00')
    expect(cells[1].text()).toBe('查询中')
  })

  it('R3-09 closeOverlays 关闭详情弹窗、详细信息浮层与第五列浮层并清空快照', async () => {
    const wrapper = await mountCard(
      baseClient({
        jobs: [
          baseJob({
            jobName: 'a',
            sourceModification: sm({
              status: 'FAILED',
              latestModifiedTime: null,
              queryEndedAt: null,
              failedAt: '2026-12-29 10:08:00',
              failureStage: 'CONNECT',
              reason: 'R3_CLOSE_OVERLAY'
            })
          })
        ]
      })
    )
    const pop = await hoverSmCell(wrapper)
    const link = pop.querySelector('.sm-detail-link') as HTMLButtonElement
    link.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    vi.useRealTimers()
    await flushPromises()
    await nextTick()
    expect(document.querySelector('.sm-detail-body')).not.toBeNull()

    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    const detailContent = wrapper.find('.detail-content')
    await detailContent.trigger('mouseenter')
    await vi.advanceTimersByTimeAsync(400)
    await nextTick()
    const detailPoppers = Array.from(document.querySelectorAll('.detail-popover-content'))
    const visibleDetail = detailPoppers.filter((el) => {
      const popper = el.closest('.el-popper') as HTMLElement | null
      return !popper || popper.style.display !== 'none'
    })
    expect(visibleDetail.length).toBeGreaterThan(0)

    ;(wrapper.vm as unknown as { closeOverlays: () => void }).closeOverlays()
    await vi.advanceTimersByTimeAsync(500)
    await nextTick()
    await flushPromises()
    vi.useRealTimers()
    await nextTick()

    const dialog = wrapper.findComponent(SourceModificationDetailDialog)
    expect(dialog.props('modelValue')).toBe(false)
    expect(dialog.props('snapshot')).toBeNull()
    const visibleAfter = Array.from(document.querySelectorAll('.sm-popover-content')).filter((el) => {
      const popper = el.closest('.el-popper') as HTMLElement | null
      return !popper || popper.style.display !== 'none'
    })
    expect(visibleAfter.length).toBe(0)
    const visibleDetailAfter = Array.from(
      document.querySelectorAll('.detail-popover-content')
    ).filter((el) => {
      const popper = el.closest('.el-popper') as HTMLElement | null
      return !popper || popper.style.display !== 'none'
    })
    expect(visibleDetailAfter.length).toBe(0)
  })
})
