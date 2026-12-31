import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createMemoryHistory, type Router } from 'vue-router'
import ElementPlus from 'element-plus'
import CdcNodeStatusPage from './CdcNodeStatusPage.vue'
import { ALL_OPTION, fromOptionValue, toOptionValue } from './selection'
import type {
  ApiResponse,
  SourceModificationVO,
  ZooKeeperClientMonitorResponse,
  ZooKeeperClientVO,
  ZooKeeperJobVO
} from '@/types/monitor'

vi.mock('@/api/monitor', () => ({
  fetchClients: vi.fn(),
  fetchZkHealth: vi.fn()
}))

import { fetchClients, fetchZkHealth } from '@/api/monitor'
import { ElMessage } from 'element-plus'

const mockedFetchClients = vi.mocked(fetchClients)
const mockedFetchZkHealth = vi.mocked(fetchZkHealth)
const mockedWarning = vi.spyOn(ElMessage, 'warning').mockImplementation(() => undefined as never)
vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
vi.spyOn(ElMessage, 'error').mockImplementation(() => undefined as never)
vi.spyOn(ElMessage, 'info').mockImplementation(() => undefined as never)

function client(
  name: string,
  online: boolean | null,
  overrides: Partial<ZooKeeperClientVO> = {}
): ZooKeeperClientVO {
  return {
    clientName: name,
    clientPath: `/bsoft-cdc/clients/${name}`,
    online,
    ip: null,
    statusCode: null,
    statusMessage: null,
    detailInfo: null,
    updateTime: null,
    pid: '--',
    instanceId: '--',
    startTime: '--',
    readStatus: 'OK',
    warnings: null,
    jobs: [],
    ...overrides
  }
}

function pendingSm(overrides: Partial<SourceModificationVO> = {}): SourceModificationVO {
  return {
    status: 'PENDING',
    latestModifiedTime: null,
    queryEndedAt: null,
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

function pageJob(overrides: Partial<ZooKeeperJobVO> = {}): ZooKeeperJobVO {
  return {
    jobName: 'J1',
    jobPath: '/bsoft-cdc/clients/A/jobs/J1',
    displayName: '机构A',
    running: false,
    statusCode: '--',
    statusMessage: '未运行',
    detailInfo: null,
    scn: null,
    scnUpdateTime: null,
    scnStale: null,
    scnStaleThresholdHours: 24,
    scnStaleDurationSeconds: null,
    readStatus: 'OK',
    warnings: null,
    sourceModification: pendingSm(),
    ...overrides
  }
}

function makeResponse(
  overrides: Partial<ZooKeeperClientMonitorResponse> = {}
): ZooKeeperClientMonitorResponse {
  return {
    refreshedAt: '2026-12-29 10:00:00',
    source: '/bsoft-cdc/clients',
    partialFailure: false,
    zkUnavailable: false,
    selectionReset: false,
    warnings: [],
    clientOptions: ['A', 'B', 'C'],
    clientDescriptions: {},
    appliedClientIds: [],
    clients: [],
    ...overrides
  }
}

function apiRes(data: ZooKeeperClientMonitorResponse): ApiResponse<ZooKeeperClientMonitorResponse> {
  return { code: 200, message: 'success', timestamp: '', data }
}

interface Deferred<T> {
  promise: Promise<T>
  resolve: (value: T) => void
  reject: (reason?: unknown) => void
}

function deferred<T>(): Deferred<T> {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function httpError(status: number, code: number): unknown {
  return {
    response: { status, data: { code, message: 'error', data: null } },
    message: 'Request failed'
  }
}

function timeoutError(): unknown {
  return { code: 'ECONNABORTED', message: 'timeout of 10000ms exceeded' }
}

function makeRouter(): Router {
  const Stub = { template: '<div />' }
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/monitor/cdc-node', component: Stub, meta: { title: 'CDC 节点状态' } },
      { path: '/config/client', component: Stub, meta: { title: '探针端管理' } }
    ]
  })
}

const wrappers: VueWrapper[] = []

async function mountPage(): Promise<{ wrapper: VueWrapper; router: Router }> {
  const router = makeRouter()
  await router.push('/monitor/cdc-node')
  await router.isReady()
  const wrapper = mount(CdcNodeStatusPage, {
    global: { plugins: [createPinia(), router, ElementPlus] },
    attachTo: document.body
  })
  wrappers.push(wrapper)
  await flushAsync()
  return { wrapper, router }
}

async function flushAsync(): Promise<void> {
  for (let i = 0; i < 4; i++) await Promise.resolve()
  await nextTick()
  for (let i = 0; i < 4; i++) await Promise.resolve()
  await nextTick()
}

function findButton(wrapper: VueWrapper, text: string) {
  const btn = wrapper.findAll('button').find((b) => b.text().replace(/\s+/g, '').includes(text))
  if (!btn) throw new Error(`button not found: ${text}`)
  return btn
}

function spinnerVisible(wrapper: VueWrapper, buttonSelector: string): boolean {
  const spinner = wrapper.find(`${buttonSelector} .ql-btn-spinner`)
  return spinner.exists() && spinner.classes().includes('is-visible')
}

function lastRefreshActual(wrapper: VueWrapper): string {
  const el = wrapper.find('.last-refresh-actual')
  return el.exists() ? el.text() : ''
}

async function clickButton(wrapper: VueWrapper, text: string): Promise<void> {
  await findButton(wrapper, text).trigger('click')
  await flushAsync()
}

function probeSelect(wrapper: VueWrapper) {
  return wrapper.findAllComponents({ name: 'ElSelect' })[0]
}

function intervalSelect(wrapper: VueWrapper) {
  return wrapper.findAllComponents({ name: 'ElSelect' })[1]
}

async function changeProbe(wrapper: VueWrapper, next: string[]): Promise<void> {
  const uiNext = next.map((value) => (value === ALL_OPTION ? ALL_OPTION : toOptionValue(value)))
  probeSelect(wrapper).vm.$emit('change', uiNext)
  await nextTick()
  await flushAsync()
}

async function changeInterval(wrapper: VueWrapper, value: number): Promise<void> {
  const sel = intervalSelect(wrapper)
  sel.vm.$emit('update:modelValue', value)
  sel.vm.$emit('change', value)
  await nextTick()
  await flushAsync()
}

function rawProbeModel(wrapper: VueWrapper): string[] {
  return probeSelect(wrapper).props('modelValue') as string[]
}

function probeModel(wrapper: VueWrapper): string[] {
  return rawProbeModel(wrapper).map((value) => {
    if (value === ALL_OPTION) return ALL_OPTION
    return fromOptionValue(value) ?? value
  })
}

function visibleProbeOptions(): string[] {
  const intervalLabels = ['1 分钟', '30 分钟', '60 分钟']
  return (Array.from(document.querySelectorAll('.el-select-dropdown__item')) as HTMLElement[])
    .filter((item) => {
      const popper = item.closest('.el-popper') as HTMLElement | null
      return !popper || popper.style.display !== 'none'
    })
    .map((item) => item.textContent?.trim() ?? '')
    .filter((text) => text.length > 0 && !intervalLabels.includes(text))
}

async function openProbeDropdown(wrapper: VueWrapper): Promise<void> {
  if (visibleProbeOptions().length === 0) {
    const wrapperEl = probeSelect(wrapper).find('.el-select__wrapper')
    if (!wrapperEl.exists()) throw new Error('probe select wrapper not found')
    await wrapperEl.trigger('click')
    await flushAsync()
  }
}

async function clickProbeOption(wrapper: VueWrapper, label: string): Promise<void> {
  await openProbeDropdown(wrapper)
  const item = (Array.from(document.querySelectorAll('.el-select-dropdown__item')) as HTMLElement[])
    .find((el) => el.textContent?.trim() === label)
  if (!item) {
    throw new Error(`probe option not found: ${label}; available=${visibleProbeOptions().join(',')}`)
  }
  item.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await flushAsync()
}

function statText(wrapper: VueWrapper): string {
  return wrapper.find('.toolbar-left').text().replace(/\s+/g, ' ')
}

function errorTitle(wrapper: VueWrapper): string {
  const el = wrapper.find('.page-error-title')
  return el.exists() ? el.text() : ''
}

function connectionError(): unknown {
  return { isAxiosError: true, code: 'ERR_NETWORK', message: 'Network Error' }
}

function visibleSmPopoverCount(): number {
  return Array.from(document.querySelectorAll('.sm-popover-content')).filter((el) => {
    const popper = el.closest('.el-popper') as HTMLElement | null
    return !popper || popper.style.display !== 'none'
  }).length
}

function visibleDialogOverlayCount(): number {
  return Array.from(document.querySelectorAll('.el-overlay')).filter((el) => {
    const overlay = el as HTMLElement
    return overlay.style.display !== 'none'
  }).length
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

function cardByName(wrapper: VueWrapper, name: string) {
  const card = wrapper
    .findAll('.client-card')
    .find((el) => el.find('.client-name').text() === name)
  if (!card) throw new Error(`client card not found: ${name}`)
  return card
}

async function hoverTarget(
  target: { trigger: (event: string) => Promise<void> },
  ms = 350
): Promise<void> {
  await target.trigger('mouseenter')
  await vi.advanceTimersByTimeAsync(ms)
  await nextTick()
  await flushAsync()
}

async function leaveTarget(
  target: { trigger: (event: string) => Promise<void> },
  ms = 600
): Promise<void> {
  await target.trigger('mouseleave')
  await vi.advanceTimersByTimeAsync(ms)
  await nextTick()
  await flushAsync()
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  mockedFetchClients.mockReset()
  mockedFetchZkHealth.mockReset()
  mockedWarning.mockReset()
  mockedFetchZkHealth.mockResolvedValue({
    code: 200,
    message: 'success',
    timestamp: '',
    data: {
      connected: true,
      connectString: 'localhost:2181',
      rootPath: '/bsoft-cdc',
      checkedAt: '',
      errorMessage: null
    }
  })
})

afterEach(() => {
  vi.useRealTimers()
  while (wrappers.length > 0) {
    wrappers.pop()?.unmount()
  }
  document.body.innerHTML = ''
  vi.clearAllMocks()
})

describe('CDC 节点状态页面：首次进入、工具栏与统计', () => {
  it('首次进入自动以“全部”查询一次，不请求 health；初始加载不显示成功空态', async () => {
    const d = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(d.promise)
    const router = makeRouter()
    await router.push('/monitor/cdc-node')
    await router.isReady()
    const wrapper = mount(CdcNodeStatusPage, {
      global: { plugins: [createPinia(), router, ElementPlus] },
      attachTo: document.body
    })
    wrappers.push(wrapper)
    await flushAsync()

    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
    expect(mockedFetchClients.mock.calls[0][0]).toEqual([])
    expect(wrapper.text()).toContain('正在加载')
    expect(wrapper.text()).not.toContain('暂无客户端数据')
    expect(mockedFetchZkHealth).not.toHaveBeenCalled()
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])

    d.resolve(
      apiRes(
        makeResponse({
          clients: [client('C', null), client('A', true), client('B', false)]
        })
      )
    )
    await flushAsync()

    const stats = statText(wrapper)
    expect(stats).toContain('客户端 3')
    expect(stats).toContain('在线 1')
    expect(stats).toContain('离线 1')
    expect(stats).toContain('未知 1')
    expect(wrapper.findAll('.client-name').map((el) => el.text())).toEqual(['A', 'B', 'C'])
    expect(mockedFetchZkHealth).not.toHaveBeenCalled()
  })

  it('统计仅按当前 clients 计算，保留全部候选；未知为 0 时仍常驻显示', async () => {
    mockedFetchClients.mockResolvedValue(
      apiRes(
        makeResponse({
          clientOptions: ['J', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I'],
          clients: [
            client('A', true),
            client('B', true),
            client('C', true),
            client('D', false),
            client('E', false)
          ]
        })
      )
    )
    const { wrapper } = await mountPage()
    const stats = statText(wrapper)
    expect(stats).toContain('客户端 5')
    expect(stats).toContain('在线 3')
    expect(stats).toContain('离线 2')
    expect(stats).toContain('未知 0')
    expect(wrapper.find('.summary-tag--unknown').exists()).toBe(true)
    expect(wrapper.text()).not.toContain('重置')
  })

  it('探针端多选首项“全部”，具体 ID 升序，“全部”与具体项互斥，清空恢复“全部”，选择不发请求', async () => {
    mockedFetchClients.mockResolvedValue(
      apiRes(
        makeResponse({
          clientOptions: ['B', 'A', 'C'],
          clients: [client('A', true)]
        })
      )
    )
    const { wrapper } = await mountPage()
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)

    // 打开下拉验证候选项顺序（首项“全部”，其后按 ID 升序）
    const sel = probeSelect(wrapper)
    const wrapperEl = sel.find('.el-select__wrapper')
    if (wrapperEl.exists()) {
      await wrapperEl.trigger('click')
      await flushAsync()
    }
    const intervalLabels = ['1 分钟', '30 分钟', '60 分钟']
    const options = Array.from(document.querySelectorAll('.el-select-dropdown__item'))
      .map((el) => el.textContent?.trim())
      .filter((t): t is string => Boolean(t))
      .filter((t) => !intervalLabels.includes(t))
    if (options.length > 0) {
      expect(options).toEqual(['全部', 'A', 'B', 'C'])
    }

    // 从全部开始：勾选 A -> 仅 A
    await changeProbe(wrapper, [ALL_OPTION, 'A'])
    expect(probeModel(wrapper)).toEqual(['A'])
    // 再勾选 B -> A 和 B
    await changeProbe(wrapper, ['A', 'B'])
    expect(probeModel(wrapper)).toEqual(['A', 'B'])
    // 选择“全部” -> 仅全部
    await changeProbe(wrapper, ['A', 'B', ALL_OPTION])
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])
    // 从全部选 A -> A
    await changeProbe(wrapper, [ALL_OPTION, 'A'])
    expect(probeModel(wrapper)).toEqual(['A'])
    // 清空 -> 恢复全部
    await changeProbe(wrapper, [])
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])
    // 选择过程无查询请求
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
  })
})

describe('CDC 节点状态页面：草稿与生效条件隔离、查询与刷新', () => {
  it('草稿改动不改变生效范围；查询复制草稿，刷新只复制生效范围', async () => {
    mockedFetchClients.mockImplementation((scope) =>
      Promise.resolve(
        apiRes(
          makeResponse({
            appliedClientIds: [...(scope ?? [])],
            clients: [client('A', true)]
          })
        )
      )
    )
    const { wrapper } = await mountPage()
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
    expect(mockedFetchClients.mock.calls[0][0]).toEqual([])

    await changeProbe(wrapper, ['B'])
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    expect(mockedFetchClients.mock.calls[1][0]).toEqual([])
    expect(probeModel(wrapper)).toEqual(['B'])

    await clickButton(wrapper, '查询')
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['B'])
    expect(probeModel(wrapper)).toEqual(['B'])

    // 清空草稿恢复全部；刷新仍取已生效的 B
    await changeProbe(wrapper, [])
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[3][0]).toEqual(['B'])

    // 点击查询才恢复全部（省略参数）
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[4][0]).toEqual([])
  })

  it('跨范围查询开始即清除旧结果；失败时不把旧卡片归给新条件', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clients: [client('A', true)] }))
    )
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()
    expect(wrapper.findAll('.client-card').length).toBe(1)

    await changeProbe(wrapper, ['B'])
    // 直接触发查询（点击后挂起）
    await findButton(wrapper, '查询').trigger('click')
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.text()).toContain('正在加载')

    pending.reject(httpError(500, 500))
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.page-error-state').exists()).toBe(true)
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.find('.result-area').exists()).toBe(false)
    expect(findButton(wrapper, '重新加载').exists()).toBe(true)
  })

  it('同范围刷新失败进入公共错误页清除旧结果与最后成功时间；重新加载等价首次进入', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          refreshedAt: '2026-12-29 10:00:00',
          clients: [client('A', true)]
        })
      )
    )
    const failPending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(failPending.promise)
    const retryPending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(retryPending.promise)
    const { wrapper } = await mountPage()
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 10:00:00')

    await findButton(wrapper, '刷新').trigger('click')
    await flushAsync()
    // 同范围刷新在途时保留旧结果且不插入临时加载行，仅刷新按钮显示加载动画
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(wrapper.find('.state-box').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('正在加载')
    expect(spinnerVisible(wrapper, '.zk-refresh-btn')).toBe(true)
    expect(spinnerVisible(wrapper, '.zk-query-btn')).toBe(false)

    failPending.reject(timeoutError())
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(errorTitle(wrapper)).toBe('请求超时')
    expect(wrapper.find('.page-error-description').text()).toContain('页面请求超时')
    expect(lastRefreshActual(wrapper)).toBe('')
    expect(findButton(wrapper, '重新加载').exists()).toBe(true)

    await clickButton(wrapper, '重新加载')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual([])
    retryPending.resolve(
      apiRes(
        makeResponse({
          refreshedAt: '2026-12-29 10:05:00',
          clients: [client('A', true)]
        })
      )
    )
    await flushAsync()
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 10:05:00')
  })

  it('加载时禁用查询、刷新与选择仍可编辑，选择不带入刷新范围', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A'], clients: [client('A', true)] }))
    )
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()

    await findButton(wrapper, '刷新').trigger('click')
    await flushAsync()
    expect((findButton(wrapper, '查询').element as HTMLButtonElement).disabled).toBe(true)
    expect((findButton(wrapper, '刷新').element as HTMLButtonElement).disabled).toBe(true)
    expect(probeSelect(wrapper).props('disabled')).toBeFalsy()

    await changeProbe(wrapper, [ALL_OPTION, 'A'])
    expect(probeModel(wrapper)).toEqual(['A'])

    pending.resolve(apiRes(makeResponse({ clientOptions: ['A'], clients: [client('A', true)] })))
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    expect(mockedFetchClients.mock.calls[1][0]).toEqual([])
    expect((findButton(wrapper, '查询').element as HTMLButtonElement).disabled).toBe(false)
    expect((findButton(wrapper, '刷新').element as HTMLButtonElement).disabled).toBe(false)
    // 刷新响应未改动已独立编辑的草稿
    expect(probeModel(wrapper)).toEqual(['A'])
  })
})

describe('CDC 节点状态页面：配置失败、请求失败与判定边界', () => {
  it('只有 HTTP 503 且业务码 50301 判为配置失败：错误页替换业务内容，重新加载按首次进入恢复', async () => {
    const successAll = (time = '2026-12-29 10:00:00') =>
      apiRes(
        makeResponse({
          refreshedAt: time,
          clientOptions: ['A', 'B', 'C'],
          clients: [client('A', true), client('B', false), client('C', null)]
        })
      )
    mockedFetchClients.mockResolvedValueOnce(successAll())
    const queryPending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(queryPending.promise)
    const { wrapper } = await mountPage()

    await changeProbe(wrapper, [ALL_OPTION, 'B'])
    await findButton(wrapper, '查询').trigger('click')
    await flushAsync()
    queryPending.resolve(
      apiRes(
        makeResponse({
          refreshedAt: '2026-12-29 10:01:00',
          appliedClientIds: ['B'],
          clients: [client('B', false)]
        })
      )
    )
    await flushAsync()
    expect(statText(wrapper)).toContain('客户端 1')

    // 503 但业务码非 50301：不是配置失败，进入普通加载失败错误页
    mockedFetchClients.mockRejectedValueOnce(httpError(503, 500))
    await clickButton(wrapper, '刷新')
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.page-error-title').text()).not.toContain('配置数据加载失败')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)

    mockedFetchClients.mockResolvedValueOnce(successAll('2026-12-29 10:02:00'))
    await clickButton(wrapper, '重新加载')
    expect(mockedFetchClients.mock.calls[3][0]).toEqual([])
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])

    // 50301 但 HTTP 非 503：也不是配置失败
    mockedFetchClients.mockRejectedValueOnce(httpError(500, 50301))
    await clickButton(wrapper, '刷新')
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)

    mockedFetchClients.mockResolvedValueOnce(successAll('2026-12-29 10:03:00'))
    await clickButton(wrapper, '重新加载')
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])

    // 准备非默认条件与间隔，验证错误页清空、重载按新进入恢复
    await changeProbe(wrapper, ['B'])
    await changeInterval(wrapper, 60)

    // HTTP 503 + 业务码 50301：配置失败
    mockedFetchClients.mockRejectedValueOnce(httpError(503, 50301))
    await clickButton(wrapper, '刷新')
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(errorTitle(wrapper)).toBe('配置数据加载失败')
    expect(wrapper.find('.page-error-description').text()).toBe(
      '无法读取监控配置数据，请稍后重新加载。'
    )
    expect(wrapper.find('.page-error-suggestion').text()).toBe(
      '如持续失败，请联系管理员检查配置数据库连接。'
    )
    expect(findButton(wrapper, '重新加载').exists()).toBe(true)

    const reloadPending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(reloadPending.promise)
    await findButton(wrapper, '重新加载').trigger('click')
    await flushAsync()
    expect(mockedFetchClients.mock.calls[7][0]).toEqual([])
    reloadPending.resolve(successAll('2026-12-29 10:10:00'))
    await flushAsync()
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
    expect(wrapper.findAll('.client-card').length).toBe(3)
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])
    expect(intervalSelect(wrapper).props('modelValue')).toBe(3600)
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 10:10:00')
  })

  it('首次请求超时显示“请求超时”公共错误页；重新加载成功显示空候选文案', async () => {
    mockedFetchClients.mockRejectedValueOnce(timeoutError())
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [] })))
    const { wrapper } = await mountPage()
    expect(errorTitle(wrapper)).toBe('请求超时')
    expect(wrapper.find('.page-error-description').text()).toBe('页面请求超时，请稍后重新加载。')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('暂无客户端数据')
    expect(findButton(wrapper, '重新加载').exists()).toBe(true)

    await clickButton(wrapper, '重新加载')
    expect(wrapper.text()).toContain('暂无客户端数据')
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
  })

  it('首次普通请求失败显示“加载失败”公共错误页；重新加载成功清除错误', async () => {
    mockedFetchClients.mockRejectedValueOnce(new Error('boom'))
    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clients: [client('A', true)] })))
    const { wrapper } = await mountPage()
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.page-error-description').text()).toBe('页面请求失败，请稍后重新加载。')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)

    await clickButton(wrapper, '重新加载')
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
  })

  it('R4 P04 ZK 整体不可用 refreshedAt 为 null 进入错误页不合成刷新时间，重新加载恢复', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          refreshedAt: null,
          zkUnavailable: true,
          partialFailure: true,
          warnings: ['节点读取异常（脱敏）'],
          clients: [client('A', null), client('B', false)]
        })
      )
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          refreshedAt: '2026-12-29 12:00:00',
          clients: [client('A', true)]
        })
      )
    )
    const { wrapper } = await mountPage()
    expect(errorTitle(wrapper)).toBe('ZooKeeper 连接失败')
    expect(wrapper.find('.page-error-description').text()).toContain('ZooKeeper 整体不可用')
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.find('.last-refresh-actual').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('节点读取异常（脱敏）')
    expect(wrapper.text()).not.toContain('未知')
    expect(mockedFetchClients.mock.calls[0][0]).toEqual([])

    await clickButton(wrapper, '重新加载')
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    expect(mockedFetchClients.mock.calls[1][0]).toEqual([])
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 12:00:00')
  })

  it('R4 P04 成功响应 refreshedAt 为 null 时不合成当前时间', async () => {
    mockedFetchClients.mockResolvedValue(
      apiRes(makeResponse({ refreshedAt: null, clients: [client('A', true)] }))
    )
    const { wrapper } = await mountPage()
    expect(wrapper.find('.page-toolbar').exists()).toBe(true)
    expect(lastRefreshActual(wrapper)).toBe('')
    expect(wrapper.findAll('.client-card').length).toBe(1)
  })
})

describe('CDC 节点状态页面：候选校正与 selectionReset', () => {
  it('selectionReset 为真仅提示一次，生效范围按 appliedClientIds 校正为全部，草稿同步校正', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A', 'B'], clients: [client('A', true)] }))
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['A', 'B'],
          appliedClientIds: ['A'],
          clients: [client('A', true)]
        })
      )
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['B'],
          appliedClientIds: [],
          selectionReset: true,
          clients: [client('B', true)]
        })
      )
    )
    const { wrapper } = await mountPage()
    await changeProbe(wrapper, [ALL_OPTION, 'A'])
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['A'])

    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['A'])
    expect(mockedWarning).toHaveBeenCalledTimes(1)
    expect(mockedWarning).toHaveBeenCalledWith('所选探针端已失效，已切换为全部')
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])

    // 下一次刷新使用校正后的全部范围，不再重复提示
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['B'], appliedClientIds: [], clients: [client('B', true)] }))
    )
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[3][0]).toEqual([])
    expect(mockedWarning).toHaveBeenCalledTimes(1)
  })

  it('草稿另改时仅移除失效项，清空后恢复“全部”，不改变已生效范围', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A', 'B', 'C'], clients: [client('A', true)] }))
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['A', 'B', 'C'],
          appliedClientIds: ['A'],
          clients: [client('A', true)]
        })
      )
    )
    const { wrapper } = await mountPage()
    await changeProbe(wrapper, [ALL_OPTION, 'A'])
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['A'])

    // 草稿独立改为 A、B；刷新仍取 A，最新候选只剩 C 时移除失效项后恢复“全部”
    await changeProbe(wrapper, ['A', 'B'])
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['C'],
          appliedClientIds: ['A'],
          clients: [client('A', false)]
        })
      )
    )
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['A'])
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])
    expect(mockedWarning).not.toHaveBeenCalled()
  })

  it('部分失效时按 appliedClientIds 校正生效范围与未另改的草稿', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A', 'B'], clients: [client('A', true)] }))
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['A', 'B'],
          appliedClientIds: ['A', 'B'],
          clients: [client('A', true), client('B', false)]
        })
      )
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['A'],
          appliedClientIds: ['A'],
          clients: [client('A', true)]
        })
      )
    )
    const { wrapper } = await mountPage()
    await changeProbe(wrapper, ['A', 'B'])
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['A', 'B'])
    expect(probeModel(wrapper)).toEqual(['A', 'B'])

    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['A', 'B'])
    expect(probeModel(wrapper)).toEqual(['A'])
    // 下一次刷新基于校正后的生效范围 A
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A'], appliedClientIds: ['A'], clients: [client('A', true)] }))
    )
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[3][0]).toEqual(['A'])
  })
})

describe('CDC 节点状态页面：探针端真实下拉交互与编码边界', () => {
  it('真实点击弹层可区分“全部”与真实 ID __ALL__/all/id:foo，互斥移除清空均生效且选择不发请求', async () => {
    mockedFetchClients.mockImplementation((scope) =>
      Promise.resolve(
        apiRes(
          makeResponse({
            clientOptions: ['id:foo', 'all', '__ALL__', 'A'],
            appliedClientIds: [...(scope ?? [])],
            clients: [client('A', true)]
          })
        )
      )
    )
    const { wrapper } = await mountPage()
    expect(rawProbeModel(wrapper)).toEqual([ALL_OPTION])
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)

    await openProbeDropdown(wrapper)
    expect(visibleProbeOptions()).toEqual(['全部', 'A', '__ALL__', 'all', 'id:foo'])

    await clickProbeOption(wrapper, '__ALL__')
    expect(rawProbeModel(wrapper)).toEqual([toOptionValue('__ALL__')])
    expect(probeModel(wrapper)).toEqual(['__ALL__'])
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)

    await clickProbeOption(wrapper, 'A')
    expect(rawProbeModel(wrapper)).toEqual(
      expect.arrayContaining([toOptionValue('__ALL__'), toOptionValue('A')])
    )
    expect(rawProbeModel(wrapper)).toHaveLength(2)
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)

    await clickProbeOption(wrapper, '全部')
    expect(rawProbeModel(wrapper)).toEqual([ALL_OPTION])

    await clickProbeOption(wrapper, 'all')
    expect(rawProbeModel(wrapper)).toEqual([toOptionValue('all')])
    await clickProbeOption(wrapper, 'id:foo')
    expect(rawProbeModel(wrapper)).toEqual(
      expect.arrayContaining([toOptionValue('all'), toOptionValue('id:foo')])
    )
    expect(rawProbeModel(wrapper)).toHaveLength(2)

    await clickProbeOption(wrapper, 'id:foo')
    expect(rawProbeModel(wrapper)).toEqual([toOptionValue('all')])
    await clickProbeOption(wrapper, 'all')
    expect(rawProbeModel(wrapper)).toEqual([ALL_OPTION])
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
  })

  it('真实 __ALL__ 选中后查询与刷新发送原始参数，选择“全部”省略参数且未提交草稿不改变刷新范围', async () => {
    mockedFetchClients.mockImplementation((scope) =>
      Promise.resolve(
        apiRes(
          makeResponse({
            clientOptions: ['__ALL__', 'A'],
            appliedClientIds: [...(scope ?? [])],
            clients: [client('A', true)]
          })
        )
      )
    )
    const { wrapper } = await mountPage()

    await clickProbeOption(wrapper, '__ALL__')
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['__ALL__'])

    // 草稿另选 A 未提交：刷新仍使用已生效的原始 __ALL__
    await clickProbeOption(wrapper, 'A')
    expect(probeModel(wrapper)).toEqual(expect.arrayContaining(['__ALL__', 'A']))
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['__ALL__'])
    expect(probeModel(wrapper)).toEqual(expect.arrayContaining(['__ALL__', 'A']))

    // 提交查询后发送两个原始 ID，不二次过滤 __ALL__
    await clickButton(wrapper, '查询')
    expect(Array.from(mockedFetchClients.mock.calls[3][0] ?? []).sort()).toEqual(['A', '__ALL__'])

    // 草稿切到“全部”未提交：刷新仍使用已生效范围
    await clickProbeOption(wrapper, '全部')
    expect(rawProbeModel(wrapper)).toEqual([ALL_OPTION])
    await clickButton(wrapper, '刷新')
    expect(Array.from(mockedFetchClients.mock.calls[4][0] ?? []).sort()).toEqual(['A', '__ALL__'])

    // 提交“全部”：省略 clientId 参数
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[5][0]).toEqual([])
    expect(mockedFetchClients.mock.calls[5][0] as string[]).not.toContain(ALL_OPTION)
    expect(mockedFetchClients.mock.calls[5][0] as string[]).not.toContain('__ALL__')
  })

  it('请求失败进入公共错误页；重新加载发送单次无参请求并恢复全部，不沿用旧 __ALL__ 范围', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['__ALL__', 'A'], clients: [client('A', true)] }))
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['__ALL__', 'A'],
          appliedClientIds: ['__ALL__'],
          clients: [client('A', true)]
        })
      )
    )
    const failPending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(failPending.promise)
    const reloadPending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(reloadPending.promise)
    const { wrapper } = await mountPage()

    await clickProbeOption(wrapper, '__ALL__')
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['__ALL__'])

    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['__ALL__'])
    failPending.reject(httpError(500, 500))
    await flushAsync()
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(findButton(wrapper, '重新加载').exists()).toBe(true)

    await clickButton(wrapper, '重新加载')
    expect(mockedFetchClients.mock.calls[3][0]).toEqual([])
    reloadPending.resolve(
      apiRes(
        makeResponse({
          clientOptions: ['__ALL__', 'A'],
          appliedClientIds: [],
          clients: [client('A', true)]
        })
      )
    )
    await flushAsync()
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])
    expect(wrapper.findAll('.client-card').length).toBe(1)
  })

  it('候选变化后草稿校正保留真实 __ALL__，不误判为本地“全部”', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['__ALL__', 'A'],
          clients: [client('A', true)]
        })
      )
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['__ALL__', 'A'],
          appliedClientIds: ['__ALL__', 'A'],
          clients: [client('A', true)]
        })
      )
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['__ALL__', 'B'],
          appliedClientIds: ['__ALL__'],
          clients: [client('A', true)]
        })
      )
    )
    const { wrapper } = await mountPage()

    await clickProbeOption(wrapper, '__ALL__')
    await clickProbeOption(wrapper, 'A')
    await clickButton(wrapper, '查询')
    expect(Array.from(mockedFetchClients.mock.calls[1][0] ?? []).sort()).toEqual(['A', '__ALL__'])

    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['__ALL__', 'A'])
    expect(probeModel(wrapper)).toEqual(['__ALL__'])
    expect(rawProbeModel(wrapper)).toEqual([toOptionValue('__ALL__')])
    expect(mockedWarning).not.toHaveBeenCalled()
  })
})

describe('CDC 节点状态页面：定时器与常驻生命周期', () => {
  it('默认 60 分钟且仅一个一次性计时器；自动刷新使用已生效范围；切走暂停切回恢复且不额外加载', async () => {
    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clients: [] })))
    const { wrapper, router } = await mountPage()
    expect(intervalSelect(wrapper).props('modelValue')).toBe(3600)
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)

    // 默认 60 分钟到点触发一次自动刷新
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    expect(mockedFetchClients.mock.calls[1][0]).toEqual([])

    // 切走暂停计时器
    await router.push('/config/client')
    await flushAsync()
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    // 切回恢复计时且不额外加载
    await router.push('/monitor/cdc-node')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)
  })

  it('切回保留草稿、条件、间隔与结果；切换间隔后按新间隔计时', async () => {
    mockedFetchClients.mockImplementation((scope) =>
      Promise.resolve(
        apiRes(
          makeResponse({
            refreshedAt: '2026-12-29 10:00:00',
            appliedClientIds: [...(scope ?? [])],
            clients: [client('A', true)]
          })
        )
      )
    )
    const { wrapper, router } = await mountPage()
    await changeProbe(wrapper, [ALL_OPTION, 'A'])
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['A'])
    const callsBefore = mockedFetchClients.mock.calls.length

    await router.push('/config/client')
    await flushAsync()
    await router.push('/monitor/cdc-node')
    await flushAsync()
    expect(mockedFetchClients.mock.calls.length).toBe(callsBefore)
    expect(probeModel(wrapper)).toEqual(['A'])
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 10:00:00')
    expect(wrapper.findAll('.client-card').length).toBe(1)

    await changeInterval(wrapper, 60)
    await vi.advanceTimersByTimeAsync(60 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(callsBefore + 1)
    expect(mockedFetchClients.mock.calls[callsBefore][0]).toEqual(['A'])
  })

  it('请求开始取消计时；在途变更间隔等请求结束后生效', async () => {
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [] })))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clients: [] })))
    const { wrapper } = await mountPage()
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)

    await findButton(wrapper, '刷新').trigger('click')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    // 请求在途时原 60 分钟计时器已被取消，不会额外触发
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    // 在途变更间隔为 1 分钟，请求结束前不生效
    await changeInterval(wrapper, 60)
    await vi.advanceTimersByTimeAsync(60 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    pending.resolve(apiRes(makeResponse({ clients: [] })))
    await flushAsync()
    // 结束后按新间隔 1 分钟重新计时
    await vi.advanceTimersByTimeAsync(59 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    await vi.advanceTimersByTimeAsync(1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)
  })

  it('隐藏时在途响应可更新状态但不启动隐藏页计时，切回后恢复计时', async () => {
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [] })))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clients: [] })))
    const { wrapper, router } = await mountPage()

    await findButton(wrapper, '刷新').trigger('click')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    await router.push('/config/client')
    await flushAsync()
    pending.resolve(
      apiRes(makeResponse({ refreshedAt: '2026-12-29 10:30:00', clients: [] }))
    )
    await flushAsync()
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 10:30:00')

    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    await router.push('/monitor/cdc-node')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)
  })

  it('卸载时清计时器、中止前端请求并使实例失效，迟到响应被丢弃', async () => {
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [] })))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clients: [] })))
    const { wrapper } = await mountPage()
    const before = mockedFetchClients.mock.calls.length

    await findButton(wrapper, '刷新').trigger('click')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(before + 1)
    const signal = mockedFetchClients.mock.calls[before + 1 - 1][1] as AbortSignal
    expect(signal.aborted).toBe(false)

    wrapper.unmount()
    wrappers.pop()
    expect(signal.aborted).toBe(true)

    pending.resolve(
      apiRes(makeResponse({ refreshedAt: '2026-12-29 11:00:00', selectionReset: true, clients: [] }))
    )
    await flushAsync()
    expect(mockedWarning).not.toHaveBeenCalled()

    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(before + 1)
  })

  it('关闭重开（卸载后重新挂载）重新初始化草稿为全部并自动查询一次', async () => {
    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clientOptions: ['A'], clients: [client('A', true)] })))
    const first = await mountPage()
    await changeProbe(first.wrapper, [ALL_OPTION, 'A'])
    await clickButton(first.wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['A'])
    first.wrapper.unmount()
    wrappers.pop()
    mockedFetchClients.mockClear()

    const second = await mountPage()
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
    expect(mockedFetchClients.mock.calls[0][0]).toEqual([])
    expect(probeModel(second.wrapper)).toEqual([ALL_OPTION])
  })
})

function probeOptionTitles(): string[] {
  return (
    Array.from(document.querySelectorAll('.zk-probe-popper .zk-option-label')) as HTMLElement[]
  ).map((el) => el.getAttribute('title') ?? '')
}

function mockResultAreaHeight(wrapper: VueWrapper, height: number): void {
  const area = wrapper.find('.result-area').element as HTMLElement
  Object.defineProperty(area, 'getBoundingClientRect', {
    configurable: true,
    value: () => ({ height } as DOMRect)
  })
}

describe('CDC 节点状态页面：R2 按钮外观、加载来源与结果区稳定（UI-04～UI-06）', () => {
  it('查询/刷新按钮结构固定、无图标、无重置/倒计时/搜索；初始加载两个按钮均不显示动画', async () => {
    const initial = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(initial.promise)
    const { wrapper } = await mountPage()

    const queryBtn = wrapper.find('.zk-query-btn')
    const refreshBtn = wrapper.find('.zk-refresh-btn')
    expect(queryBtn.exists()).toBe(true)
    expect(refreshBtn.exists()).toBe(true)
    expect(queryBtn.find('.ql-action-label').text()).toBe('查询')
    expect(refreshBtn.find('.ql-action-label').text()).toBe('刷新')
    expect(queryBtn.find('.ql-btn-spinner').exists()).toBe(true)
    expect(refreshBtn.find('.ql-btn-spinner').exists()).toBe(true)
    expect(queryBtn.findAll('svg').length).toBe(0)
    expect(refreshBtn.findAll('svg').length).toBe(0)

    expect(wrapper.find('.probe-label').text()).toContain('探针端')
    expect(wrapper.find('.refresh-label').text()).toContain('自动刷新:')
    expect(wrapper.text()).not.toContain('重置')
    expect(wrapper.text()).not.toContain('倒计时')
    expect(wrapper.find('input[type="search"]').exists()).toBe(false)
    expect(wrapper.findAllComponents({ name: 'ElSelect' }).length).toBe(2)

    expect(spinnerVisible(wrapper, '.zk-query-btn')).toBe(false)
    expect(spinnerVisible(wrapper, '.zk-refresh-btn')).toBe(false)
    expect(queryBtn.attributes('aria-busy')).toBeUndefined()
    expect(refreshBtn.attributes('aria-busy')).toBeUndefined()
    expect(queryBtn.attributes('aria-disabled')).toBe('true')
    expect(refreshBtn.attributes('aria-disabled')).toBe('true')
    expect((queryBtn.element as HTMLButtonElement).disabled).toBe(true)
    expect((refreshBtn.element as HTMLButtonElement).disabled).toBe(true)

    initial.resolve(apiRes(makeResponse({ clients: [client('A', true)] })))
    await flushAsync()
    expect(spinnerVisible(wrapper, '.zk-query-btn')).toBe(false)
    expect(spinnerVisible(wrapper, '.zk-refresh-btn')).toBe(false)
    expect(wrapper.find('.zk-query-btn').attributes('aria-disabled')).toBeUndefined()
    expect(wrapper.find('.zk-refresh-btn').attributes('aria-disabled')).toBeUndefined()
    expect((queryBtn.element as HTMLButtonElement).disabled).toBe(false)
    expect((refreshBtn.element as HTMLButtonElement).disabled).toBe(false)
  })

  it('查询按钮仅在主动查询时显示动画，刷新按钮不显示；完成后清除', async () => {
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [client('A', true)] })))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()

    await changeProbe(wrapper, ['B'])
    await findButton(wrapper, '查询').trigger('click')
    await flushAsync()
    expect(spinnerVisible(wrapper, '.zk-query-btn')).toBe(true)
    expect(spinnerVisible(wrapper, '.zk-refresh-btn')).toBe(false)
    expect(wrapper.find('.zk-query-btn').attributes('aria-busy')).toBe('true')
    expect(wrapper.find('.zk-refresh-btn').attributes('aria-busy')).toBeUndefined()
    expect(wrapper.find('.zk-refresh-btn').attributes('aria-disabled')).toBe('true')
    expect((findButton(wrapper, '刷新').element as HTMLButtonElement).disabled).toBe(true)

    pending.resolve(
      apiRes(makeResponse({ appliedClientIds: ['B'], clients: [client('B', true)] }))
    )
    await flushAsync()
    expect(spinnerVisible(wrapper, '.zk-query-btn')).toBe(false)
    expect(spinnerVisible(wrapper, '.zk-refresh-btn')).toBe(false)
    expect(wrapper.find('.zk-query-btn').attributes('aria-busy')).toBeUndefined()
    expect(wrapper.find('.zk-refresh-btn').attributes('aria-disabled')).toBeUndefined()
  })

  it('自动刷新时不显示任一按钮动画，结果保留且按钮禁用', async () => {
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [client('A', true)] })))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()

    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(wrapper.find('.state-box').exists()).toBe(false)
    expect(spinnerVisible(wrapper, '.zk-query-btn')).toBe(false)
    expect(spinnerVisible(wrapper, '.zk-refresh-btn')).toBe(false)
    expect(wrapper.find('.zk-query-btn').attributes('aria-busy')).toBeUndefined()
    expect(wrapper.find('.zk-refresh-btn').attributes('aria-busy')).toBeUndefined()
    expect((findButton(wrapper, '查询').element as HTMLButtonElement).disabled).toBe(true)
    expect((findButton(wrapper, '刷新').element as HTMLButtonElement).disabled).toBe(true)

    pending.resolve(apiRes(makeResponse({ clients: [client('A', true)] })))
    await flushAsync()
    expect((findButton(wrapper, '查询').element as HTMLButtonElement).disabled).toBe(false)
    expect((findButton(wrapper, '刷新').element as HTMLButtonElement).disabled).toBe(false)
  })

  it('重新加载仅错误页主按钮显示加载态并禁用，业务工具栏不渲染', async () => {
    mockedFetchClients.mockRejectedValueOnce(new Error('boom'))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()
    expect(errorTitle(wrapper)).toBe('加载失败')

    await findButton(wrapper, '重新加载').trigger('click')
    await flushAsync()
    const reloadBtn = wrapper.find('.page-error-retry')
    expect(reloadBtn.classes()).toContain('is-loading')
    expect((reloadBtn.element as HTMLButtonElement).disabled).toBe(true)
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.zk-query-btn').exists()).toBe(false)
    expect(wrapper.find('.zk-refresh-btn').exists()).toBe(false)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)

    pending.resolve(apiRes(makeResponse({ clients: [client('A', true)] })))
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
  })

  it('同范围刷新保留旧结果且不预留结果区高度；结果区容器在状态切换间保持同一节点', async () => {
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [client('A', true)] })))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()
    const area = wrapper.find('.result-area').element as HTMLElement
    mockResultAreaHeight(wrapper, 480)

    await findButton(wrapper, '刷新').trigger('click')
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(area.style.minHeight).toBe('')

    pending.resolve(apiRes(makeResponse({ clients: [client('A', true)] })))
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(wrapper.find('.result-area').element).toBe(area)
    expect(area.style.minHeight).toBe('')
  })

  it('跨范围查询清除旧结果并临时预留结果区高度，完成后释放；失败同样释放且旧卡片不归新条件', async () => {
    mockedFetchClients.mockResolvedValueOnce(apiRes(makeResponse({ clients: [client('A', true)] })))
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()
    const area = wrapper.find('.result-area').element as HTMLElement
    mockResultAreaHeight(wrapper, 480)

    await changeProbe(wrapper, ['B'])
    await findButton(wrapper, '查询').trigger('click')
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.state-box').exists()).toBe(true)
    expect(area.style.minHeight).toBe('480px')

    pending.resolve(
      apiRes(makeResponse({ appliedClientIds: ['B'], clients: [client('B', true)] }))
    )
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(wrapper.find('.result-area').element).toBe(area)
    expect(area.style.minHeight).toBe('')

    const failing = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(failing.promise)
    await changeProbe(wrapper, ['C'])
    await findButton(wrapper, '查询').trigger('click')
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(area.style.minHeight).toBe('480px')

    failing.reject(httpError(500, 500))
    await flushAsync()
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(findButton(wrapper, '重新加载').exists()).toBe(true)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.find('.result-area').exists()).toBe(false)
  })

  it('最后刷新时间使用固定占位，首屏无值时也不改变工具栏宽度', async () => {
    const initial = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(initial.promise)
    const { wrapper } = await mountPage()
    expect(wrapper.find('.last-refresh-prefix').text()).toContain('最后刷新:')
    expect(wrapper.find('.last-refresh-reserve').text()).toBe('2026-12-29 10:00:00')
    expect(wrapper.find('.last-refresh-reserve').attributes('aria-hidden')).toBe('true')
    expect(lastRefreshActual(wrapper)).toBe('')

    initial.resolve(
      apiRes(
        makeResponse({ refreshedAt: '2026-12-29 10:08:09', clients: [client('A', true)] })
      )
    )
    await flushAsync()
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 10:08:09')
    expect(wrapper.find('.last-refresh-reserve').text()).toBe('2026-12-29 10:00:00')
  })
})

describe('CDC 节点状态页面：R2 探针端标签与 clientDescriptions（UI-07）', () => {
  it('展示 ID（描述）：去首尾空白、空/空白/缺失不加括号、长描述保留全文 title、重复描述按 ID 独立', async () => {
    const longDesc = '很长的医院描述'.repeat(15)
    mockedFetchClients.mockResolvedValue(
      apiRes(
        makeResponse({
          clientOptions: ['hosp-001', 'hosp-001b', 'hosp-002', 'hosp-003', 'hosp-004', 'hosp-005'],
          clientDescriptions: {
            'hosp-001': '  厦门医院  ',
            'hosp-001b': '厦门医院',
            'hosp-002': '',
            'hosp-003': '   ',
            'hosp-004': null,
            'hosp-005': longDesc,
            ghost: '不在候选中的描述'
          },
          clients: [client('hosp-001', true)]
        })
      )
    )
    const { wrapper } = await mountPage()
    await openProbeDropdown(wrapper)

    const titles = probeOptionTitles()
    expect(titles).toEqual([
      '全部',
      'hosp-001（厦门医院）',
      'hosp-001b（厦门医院）',
      'hosp-002',
      'hosp-003',
      'hosp-004',
      'hosp-005（' + longDesc + '）'
    ])
    for (const title of titles) {
      expect(title).not.toContain('（）')
    }
    expect(titles.join('\n')).not.toContain('ghost')
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
  })

  it('折叠多选显示 ID（描述），勾选不增请求，查询按原始 ID 提交，未提交草稿不影响刷新', async () => {
    mockedFetchClients.mockImplementation((scope) =>
      Promise.resolve(
        apiRes(
          makeResponse({
            clientOptions: ['hosp-001', 'hosp-002', 'hosp-003'],
            clientDescriptions: {
              'hosp-001': '厦门医院',
              'hosp-002': '福州医院',
              'hosp-003': '泉州医院'
            },
            appliedClientIds: [...(scope ?? [])],
            clients: [client('hosp-001', true)]
          })
        )
      )
    )
    const { wrapper } = await mountPage()
    expect(probeSelect(wrapper).props('collapseTags')).toBeTruthy()

    await clickProbeOption(wrapper, 'hosp-001（厦门医院）')
    await clickProbeOption(wrapper, 'hosp-002（福州医院）')
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
    expect(probeModel(wrapper)).toEqual(['hosp-001', 'hosp-002'])

    const tags = wrapper.findAll('.probe-select .zk-tag-label')
    expect(tags.length).toBe(1)
    expect(tags[0].attributes('title')).toBe('hosp-001（厦门医院）')
    expect(tags[0].text()).toBe('hosp-001（厦门医院）')
    expect(wrapper.find('.probe-select').text()).toContain('+ 1')

    await clickButton(wrapper, '查询')
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['hosp-001', 'hosp-002'])

    await changeProbe(wrapper, ['hosp-003'])
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['hosp-001', 'hosp-002'])
  })

  it('特殊 ID 与缺失/非字符串描述安全组合，不污染原型并保留原始 ID 提交', async () => {
    const descriptions = JSON.parse(
      '{"__proto__":"原型描述","constructor":"构造描述","hasOwnProperty":"自有属性描述","normal":"正常","toString":"字符串描述","valueOf":123}'
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['__proto__', 'constructor', 'hasOwnProperty', 'normal', 'toString', 'valueOf'],
          clientDescriptions: descriptions,
          clients: [client('normal', true)]
        })
      )
    )
    mockedFetchClients.mockResolvedValue(
      apiRes(makeResponse({ appliedClientIds: ['__proto__', 'constructor'], clients: [client('normal', true)] }))
    )
    const { wrapper } = await mountPage()
    await openProbeDropdown(wrapper)
    expect(probeOptionTitles()).toEqual([
      '全部',
      '__proto__（原型描述）',
      'constructor（构造描述）',
      'hasOwnProperty（自有属性描述）',
      'normal（正常）',
      'toString（字符串描述）',
      'valueOf'
    ])

    await changeProbe(wrapper, [ALL_OPTION, '__proto__', 'constructor'])
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['__proto__', 'constructor'])
  })

  it('描述随每次成功响应更新，缺失描述字段回退原始 ID，配置失败进入错误页并在重新加载后恢复', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['A'],
          clientDescriptions: { A: '旧描述' },
          clients: [client('A', true)]
        })
      )
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['A'],
          clientDescriptions: { A: '新描述' },
          appliedClientIds: [],
          clients: [client('A', true)]
        })
      )
    )
    const legacy = makeResponse({ clientOptions: ['A'], clients: [client('A', true)] })
    delete (legacy as unknown as Record<string, unknown>).clientDescriptions
    mockedFetchClients.mockResolvedValueOnce(apiRes(legacy))
    mockedFetchClients.mockRejectedValueOnce(httpError(503, 50301))
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          clientOptions: ['A'],
          clientDescriptions: { A: '恢复描述' },
          clients: [client('A', true)]
        })
      )
    )
    const { wrapper } = await mountPage()
    await openProbeDropdown(wrapper)
    expect(probeOptionTitles()).toEqual(['全部', 'A（旧描述）'])

    await clickButton(wrapper, '刷新')
    expect(probeOptionTitles()).toEqual(['全部', 'A（新描述）'])

    await clickButton(wrapper, '刷新')
    expect(probeOptionTitles()).toEqual(['全部', 'A'])

    await clickButton(wrapper, '刷新')
    expect(wrapper.text()).toContain('配置数据加载失败')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.find('.probe-select').exists()).toBe(false)

    await clickButton(wrapper, '重新加载')
    await openProbeDropdown(wrapper)
    expect(probeOptionTitles()).toEqual(['全部', 'A（恢复描述）'])
  })
})

describe('CDC 节点状态页面：R3 定向回归（R3-01～R3-10）', () => {
  it('R3-01 根不存在结果展示离线卡片与未运行任务占位，保留第五列且无告警条', async () => {
    mockedFetchClients.mockResolvedValue(
      apiRes(
        makeResponse({
          clientOptions: ['A'],
          clients: [
            client('A', false, {
              statusCode: '--',
              statusMessage: '未运行',
              jobs: [
                pageJob({
                  jobName: 'J1',
                  displayName: '机构A',
                  running: false,
                  statusCode: '--',
                  statusMessage: '未运行',
                  sourceModification: pendingSm({
                    status: 'SUCCESS',
                    latestModifiedTime: '2026-12-29 09:30:00'
                  })
                })
              ]
            })
          ]
        })
      )
    )
    const { wrapper } = await mountPage()
    const card = wrapper.find('.client-card')
    expect(card.exists()).toBe(true)
    expect(card.classes()).toContain('offline')
    expect(card.find('.el-alert').exists()).toBe(false)
    expect(statText(wrapper)).toContain('客户端 1')
    expect(statText(wrapper)).toContain('离线 1')
    expect(card.find('.status-col .status-text').text()).toBe('未运行')
    expect(card.find('.status-text--error').exists()).toBe(false)
    expect(card.findAll('.scn-value--empty').map((el) => el.text())).toEqual(['--'])
    expect(card.findAll('.scn-time-value--empty').map((el) => el.text())).toEqual(['--'])
    expect(card.find('.sm-cell').text()).toBe('2026-12-29 09:30:00')
  })

  it('R3-02 连接失败入口显示服务器连接失败公共错误页', async () => {
    mockedFetchClients.mockRejectedValueOnce(connectionError())
    const { wrapper } = await mountPage()
    expect(errorTitle(wrapper)).toBe('服务器连接失败')
    expect(wrapper.find('.page-error-description').text()).toBe(
      '无法连接后端服务，请检查服务状态后重新加载。'
    )
    expect(wrapper.find('.page-error-suggestion').exists()).toBe(false)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.find('.result-area').exists()).toBe(false)
    expect(findButton(wrapper, '重新加载').exists()).toBe(true)
  })

  it('R3-02 查询入口失败进入公共错误页，旧业务内容与工具栏隐藏', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A', 'B'], clients: [client('A', true)] }))
    )
    mockedFetchClients.mockRejectedValueOnce(httpError(500, 500))
    const { wrapper } = await mountPage()
    await changeProbe(wrapper, ['B'])
    await clickButton(wrapper, '查询')
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
  })

  it('R3-02 刷新入口遇 ZK 整体失联进入 ZooKeeper 连接失败错误页', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A'], clients: [client('A', true)] }))
    )
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          zkUnavailable: true,
          partialFailure: true,
          warnings: ['ZooKeeper 不可用'],
          clients: []
        })
      )
    )
    const { wrapper } = await mountPage()
    await clickButton(wrapper, '刷新')
    expect(errorTitle(wrapper)).toBe('ZooKeeper 连接失败')
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('ZooKeeper 不可用')
  })

  it('R3-02 自动刷新入口失败进入公共错误页并停止后续计时', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A'], clients: [client('A', true)] }))
    )
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper } = await mountPage()
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    pending.reject(timeoutError())
    await flushAsync()
    expect(errorTitle(wrapper)).toBe('请求超时')
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
  })

  it('R3-03 失败清理状态、弹层与计时；切页返回停留错误页；重载单次无参恢复全部、60 分钟、页顶与新时间', async () => {
    const contentArea = document.createElement('div')
    contentArea.className = 'content-area'
    document.body.appendChild(contentArea)
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          refreshedAt: '2026-12-29 10:00:00',
          clientOptions: ['A', 'B', 'C'],
          clients: [client('A', true), client('B', false)]
        })
      )
    )
    const { wrapper, router } = await mountPage()
    contentArea.appendChild(wrapper.element)
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(
        makeResponse({
          refreshedAt: '2026-12-29 10:01:00',
          appliedClientIds: ['B'],
          clientOptions: ['A', 'B', 'C'],
          clients: [client('B', false)]
        })
      )
    )
    await changeProbe(wrapper, ['B'])
    await clickButton(wrapper, '查询')
    expect(mockedFetchClients.mock.calls[1][0]).toEqual(['B'])

    await changeProbe(wrapper, ['C'])
    await changeInterval(wrapper, 60)
    contentArea.scrollTop = 240
    mockedFetchClients.mockRejectedValueOnce(httpError(500, 500))
    await clickButton(wrapper, '刷新')
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(wrapper.find('.result-area').exists()).toBe(false)
    expect(wrapper.findAll('.client-card').length).toBe(0)
    expect(contentArea.scrollTop).toBe(0)
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)
    expect(mockedFetchClients.mock.calls[2][0]).toEqual(['B'])

    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)

    await router.push('/config/client')
    await flushAsync()
    await router.push('/monitor/cdc-node')
    await flushAsync()
    expect(errorTitle(wrapper)).toBe('加载失败')
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)
    await vi.advanceTimersByTimeAsync(60 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(3)

    const reloadPending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(reloadPending.promise)
    await wrapper.find('.page-error-retry').trigger('click')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(4)
    expect(mockedFetchClients.mock.calls[3][0]).toEqual([])
    const reloadBtn = wrapper.find('.page-error-retry')
    expect(reloadBtn.classes()).toContain('is-loading')
    expect((reloadBtn.element as HTMLButtonElement).disabled).toBe(true)
    expect(errorTitle(wrapper)).toBe('加载失败')
    await reloadBtn.trigger('click')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(4)

    contentArea.scrollTop = 180
    reloadPending.resolve(
      apiRes(
        makeResponse({
          refreshedAt: '2026-12-29 11:00:00',
          clientOptions: ['A', 'B'],
          appliedClientIds: [],
          clients: [client('A', true)]
        })
      )
    )
    await flushAsync()
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
    expect(wrapper.find('.page-toolbar').exists()).toBe(true)
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(probeModel(wrapper)).toEqual([ALL_OPTION])
    expect(intervalSelect(wrapper).props('modelValue')).toBe(3600)
    expect(lastRefreshActual(wrapper)).toBe('2026-12-29 11:00:00')
    expect(contentArea.scrollTop).toBe(0)

    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clients: [] })))
    await vi.advanceTimersByTimeAsync(60 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(4)
    await vi.advanceTimersByTimeAsync(3540 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(5)
    expect(mockedFetchClients.mock.calls[4][0]).toEqual([])
  })

  it('R3-03 重新加载失败更新错误内容并停留，只有成功才恢复计时', async () => {
    mockedFetchClients.mockRejectedValueOnce(new Error('boom'))
    const failReload = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(failReload.promise)
    const { wrapper } = await mountPage()
    expect(errorTitle(wrapper)).toBe('加载失败')

    await wrapper.find('.page-error-retry').trigger('click')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    failReload.reject(timeoutError())
    await flushAsync()
    expect(errorTitle(wrapper)).toBe('请求超时')
    expect(wrapper.find('.page-error-state').exists()).toBe(true)
    expect(wrapper.find('.page-toolbar').exists()).toBe(false)
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ refreshedAt: '2026-12-29 11:00:00', clients: [client('A', true)] }))
    )
    await clickButton(wrapper, '重新加载')
    expect(wrapper.find('.page-error-state').exists()).toBe(false)
    expect(wrapper.findAll('.client-card').length).toBe(1)
    mockedFetchClients.mockResolvedValue(apiRes(makeResponse({ clients: [] })))
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(4)
  })

  it('R3-03 隐藏时迟到响应判 ZK 全局失败进入错误页，切回仍停留且不启动隐藏计时', async () => {
    mockedFetchClients.mockResolvedValueOnce(
      apiRes(makeResponse({ clientOptions: ['A'], clients: [client('A', true)] }))
    )
    const pending = deferred<ApiResponse<ZooKeeperClientMonitorResponse>>()
    mockedFetchClients.mockReturnValueOnce(pending.promise)
    const { wrapper, router } = await mountPage()
    await clickButton(wrapper, '刷新')
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    await router.push('/config/client')
    await flushAsync()
    pending.resolve(
      apiRes(makeResponse({ zkUnavailable: true, partialFailure: true, clients: [] }))
    )
    await flushAsync()
    expect(errorTitle(wrapper)).toBe('ZooKeeper 连接失败')
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)

    await router.push('/monitor/cdc-node')
    await flushAsync()
    expect(errorTitle(wrapper)).toBe('ZooKeeper 连接失败')
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
    await vi.advanceTimersByTimeAsync(3600 * 1000)
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(2)
  })

  it('R4 P01 工具栏未知不再汇总悬停，仅各卡片未知文字悬停显示本探针原因', async () => {
    const probeReasonU =
      '检查探针根节点存在性失败：节点路径=/bsoft-cdc/clients/U；异常类型=org.apache.zookeeper.KeeperException$OperationTimeoutException；异常消息=为空'
    const jobReasonU =
      '读取任务 status 节点失败：节点路径=/bsoft-cdc/clients/U/jobs/J1/status；原因=节点内容不是合法 JSON'
    mockedFetchClients.mockResolvedValue(
      apiRes(
        makeResponse({
          clients: [
            client('U', null, {
              readStatus: 'ERROR',
              warnings: ['客户端 U 存在读取异常', probeReasonU],
              detailInfo: 'U探针详情原文',
              jobs: [
                pageJob({
                  jobName: 'J1',
                  jobPath: '/bsoft-cdc/clients/U/jobs/J1',
                  running: true,
                  statusMessage: '状态获取失败',
                  readStatus: 'PARTIAL',
                  warnings: [jobReasonU],
                  sourceModification: pendingSm({
                    status: 'FAILED',
                    failedAt: '2026-12-29 10:08:00',
                    failureStage: 'CONNECT',
                    reason: 'U第五列错误'
                  })
                })
              ]
            }),
            client('V', null, { warnings: null }),
            client('A', true, { warnings: null }),
            client('B', false, { warnings: null })
          ]
        })
      )
    )
    const { wrapper } = await mountPage()
    expect(wrapper.find('.summary-tag--unknown').text()).toBe('未知 2')
    expect(wrapper.find('.summary-tag--online').text()).toBe('在线 1')
    expect(wrapper.find('.summary-tag--offline').text()).toBe('离线 1')
    expect(wrapper.find('.el-alert').exists()).toBe(false)
    expect(document.querySelectorAll('.unknown-reason-line').length).toBe(0)

    await hoverTarget(wrapper.find('.summary-tag--unknown'))
    expect(visibleReasonTooltipTexts()).toEqual([])
    expect(document.querySelectorAll('.unknown-reason-line').length).toBe(0)

    const cardU = cardByName(wrapper, 'U')
    const cardV = cardByName(wrapper, 'V')
    const cardA = cardByName(wrapper, 'A')
    const cardB = cardByName(wrapper, 'B')
    expect(cardU.text()).toContain('U探针详情原文')
    expect(cardU.text()).not.toContain(probeReasonU)
    expect(cardU.text()).not.toContain(jobReasonU)
    expect(cardU.text()).not.toContain('存在读取异常')
    expect(cardU.text()).not.toContain('U第五列错误')
    expect(cardU.findAll('.sm-cell')[0].text()).toBe('查询失败')
    expect(cardV.text()).not.toContain('状态未知')
    expect(wrapper.text()).not.toContain(probeReasonU)
    expect(wrapper.text()).not.toContain(jobReasonU)

    await hoverTarget(cardU.find('.online-text--unknown'))
    expect(visibleReasonTooltipTexts()).toEqual([probeReasonU])
    expect(visibleReasonTooltipTexts()[0]).not.toContain(jobReasonU)
    await leaveTarget(cardU.find('.online-text--unknown'))
    expect(visibleReasonTooltipTexts()).toEqual([])

    await hoverTarget(cardA.find('.online-text'))
    await hoverTarget(cardA.find('.online-dot'))
    expect(visibleReasonTooltipTexts()).toEqual([])
    expect(cardA.find('.online-text--unknown').exists()).toBe(false)
    await leaveTarget(cardA.find('.online-dot'))

    await hoverTarget(cardB.find('.online-text'))
    await hoverTarget(cardB.find('.online-dot'))
    expect(visibleReasonTooltipTexts()).toEqual([])
    expect(cardB.find('.online-text--unknown').exists()).toBe(false)
    await leaveTarget(cardB.find('.online-dot'))

    await hoverTarget(cardV.find('.online-text--unknown'))
    expect(visibleReasonTooltipTexts()).toEqual(['状态未知'])
    await leaveTarget(cardV.find('.online-text--unknown'))
    expect(visibleReasonTooltipTexts()).toEqual([])
  })

  it('R4 P04 真实 null 契约：displayName 为 null 显示 --，不回退任务 ID', async () => {
    const nullNameJob: ZooKeeperJobVO = pageJob({
      jobName: 'JNULL',
      displayName: null,
      running: false
    })
    mockedFetchClients.mockResolvedValue(
      apiRes(
        makeResponse({
          clients: [client('A', true, { jobs: [nullNameJob] })]
        })
      )
    )
    const { wrapper } = await mountPage()
    expect(wrapper.find('.job-name-text').text()).toBe('--')
    expect(wrapper.find('.job-name-text').classes()).toContain('job-name-text--empty')
    expect(wrapper.find('.job-name-cell').text()).not.toContain('JNULL')
  })

  it('R3-09 路由切走关闭详情弹窗、遮罩与第五列浮层，切回保留列表且不恢复旧快照', async () => {
    mockedFetchClients.mockResolvedValue(
      apiRes(
        makeResponse({
          clients: [
            client('A', true, {
              jobs: [
                pageJob({
                  jobName: 'J1',
                  running: true,
                  statusCode: '1101',
                  statusMessage: '正常运行',
                  sourceModification: pendingSm({
                    status: 'FAILED',
                    failedAt: '2026-12-29 10:08:00',
                    failureStage: 'CONNECT',
                    reason: 'R3_09_REASON'
                  })
                })
              ]
            })
          ]
        })
      )
    )
    const { wrapper, router } = await mountPage()
    await wrapper.find('.sm-cell').trigger('mouseenter')
    await vi.advanceTimersByTimeAsync(400)
    await nextTick()
    const links = Array.from(
      document.querySelectorAll('.sm-popover-content .sm-detail-link')
    ) as HTMLElement[]
    expect(links.length).toBeGreaterThan(0)
    links[links.length - 1].dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushAsync()
    expect(document.querySelector('.sm-detail-body')).not.toBeNull()

    await router.push('/config/client')
    await flushAsync()
    await vi.advanceTimersByTimeAsync(500)
    await nextTick()
    await flushAsync()
    expect(visibleSmPopoverCount()).toBe(0)
    expect(visibleDialogOverlayCount()).toBe(0)
    expect(document.querySelector('.sm-detail-body')).toBeNull()

    await router.push('/monitor/cdc-node')
    await flushAsync()
    expect(mockedFetchClients).toHaveBeenCalledTimes(1)
    expect(wrapper.findAll('.client-card').length).toBe(1)
    expect(document.querySelector('.sm-detail-body')).toBeNull()
  })
})

describe('CDC 节点状态页面：R2 路由与样式边界', () => {
  const pageSource = (): string =>
    readFileSync(resolve(process.cwd(), 'src/views/cdc-node-status/CdcNodeStatusPage.vue'), 'utf8')
  const routerSource = (): string =>
    readFileSync(resolve(process.cwd(), 'src/router/index.ts'), 'utf8')

  it('仅本路由与既有源库快照状态路由启用 stableScrollbarGutter，不修改其他路由', () => {
    const source = routerSource()
    const matches = source.match(/stableScrollbarGutter:\s*true/g) ?? []
    expect(matches.length).toBe(2)
    const cdcBlock = source.slice(
      source.indexOf("path: '/monitor/cdc-node'"),
      source.indexOf("path: '/monitor/data-source-state'")
    )
    expect(cdcBlock).toContain('stableScrollbarGutter: true')
    const runStateBlock = source.slice(
      source.indexOf("path: '/monitor/data-source-state'"),
      source.indexOf("path: '/monitor/topic-offset'")
    )
    expect(runStateBlock).toContain('stableScrollbarGutter: true')
  })

  it('按钮复现参考页配色并取消渐变、投影和缩放，标签与固定弹层宽度符合 UI-04～UI-06/UI-08', () => {
    const source = pageSource()
    expect(source).toContain(
      '<style scoped src="../../components/query-list/query-list-spinner.css"></style>'
    )
    expect(source).not.toContain('v-html')
    expect(source).not.toContain('CDC_DATA_SOURCE_RUN_STATE')

    const queryStart = source.indexOf('.zk-query-btn {')
    const refreshStart = source.indexOf('.zk-refresh-btn {')
    const selectStart = source.indexOf('.probe-select :deep')
    expect(queryStart).toBeGreaterThan(-1)
    expect(refreshStart).toBeGreaterThan(queryStart)
    expect(selectStart).toBeGreaterThan(refreshStart)
    const queryBlock = source.slice(queryStart, refreshStart)
    const refreshBlock = source.slice(refreshStart, selectStart)

    expect(queryBlock).toContain('background: #09090b;')
    expect(queryBlock).toContain('border: 1px solid #09090b;')
    expect(queryBlock).toContain('color: #ffffff;')
    expect(queryBlock).toContain('box-shadow: none;')
    expect(queryBlock).toContain('transform: none;')
    expect(queryBlock).toContain('width: 62px;')
    expect(queryBlock).toContain('height: 30px;')
    expect(queryBlock).not.toContain('gradient')

    expect(refreshBlock).toContain('background: #ffffff;')
    expect(refreshBlock).toContain('border: 1px solid #e4e4e7;')
    expect(refreshBlock).toContain('color: #3f3f46;')
    expect(refreshBlock).toContain('background: #f4f4f5;')
    expect(refreshBlock).toContain('box-shadow: none;')
    expect(refreshBlock).toContain('transform: none;')
    expect(refreshBlock).toContain('width: 62px;')
    expect(refreshBlock).not.toContain('gradient')

    const labelStart = source.indexOf('.probe-label,\n.refresh-label {')
    expect(labelStart).toBeGreaterThan(-1)
    const labelBlock = source.slice(labelStart, source.indexOf('}', labelStart) + 1)
    expect(labelBlock).toContain('font-size: 14px;')
    expect(labelBlock).toContain('font-weight: 600;')
    expect(labelBlock).toContain('color: #3f3f46;')

    expect(source).toContain('.el-popper.zk-probe-popper {')
    expect(source).toContain('width: min(360px, calc(100vw - 16px));')
    expect(source).toContain('min-width: min(360px, calc(100vw - 16px));')
    expect(source).toContain('max-width: min(360px, calc(100vw - 16px));')

    const reserveStart = source.indexOf('.last-refresh-reserve {')
    expect(reserveStart).toBeGreaterThan(-1)
    const reserveBlock = source.slice(reserveStart, source.indexOf('}', reserveStart) + 1)
    expect(reserveBlock).toContain('visibility: hidden;')

    const resultAreaStart = source.indexOf('.result-area {')
    expect(resultAreaStart).toBeGreaterThan(-1)
    expect(source.slice(resultAreaStart, source.indexOf('}', resultAreaStart) + 1)).toContain(
      'min-width: 0;'
    )
  })
})
