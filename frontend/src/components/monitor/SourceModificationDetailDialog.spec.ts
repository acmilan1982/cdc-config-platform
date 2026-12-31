import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { nextTick } from 'vue'
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import ElementPlus, { ElMessage } from 'element-plus'
import SourceModificationDetailDialog from './SourceModificationDetailDialog.vue'
import type {
  SourceModificationDetailSnapshot,
  SourceModificationErrorVO,
  SourceModificationVO
} from '@/types/monitor'

vi.mock('@/api/monitor', () => ({
  fetchClients: vi.fn(),
  fetchZkHealth: vi.fn()
}))

import { fetchClients, fetchZkHealth } from '@/api/monitor'

const wrappers: VueWrapper[] = []
let originalClipboard: PropertyDescriptor | undefined
let originalExecCommand: PropertyDescriptor | undefined

function sm(overrides: Partial<SourceModificationVO> = {}): SourceModificationVO {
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

function snapshot(
  sourceModification: SourceModificationVO,
  jobName = 'S01'
): SourceModificationDetailSnapshot {
  return { jobName, sourceModification }
}

function makeError(index: number): SourceModificationErrorVO {
  return {
    sourceId: `S${index + 1}`,
    subscriptionId: `SUB${index + 1}`,
    field: 'DATA_SOURCE_TABLE',
    position: index + 1,
    code: 'DATA_SOURCE_TABLE',
    excerpt: `原文 ${index + 1}`,
    reason: `原因 ${index + 1}`
  }
}

async function mountDialog(
  options: { snapshot?: SourceModificationDetailSnapshot | null; modelValue?: boolean } = {}
): Promise<VueWrapper> {
  const wrapper = mount(SourceModificationDetailDialog, {
    props: {
      modelValue: options.modelValue ?? true,
      snapshot: options.snapshot ?? null
    },
    global: { plugins: [ElementPlus] },
    attachTo: document.body
  })
  wrappers.push(wrapper)
  await flushPromises()
  await nextTick()
  return wrapper
}

function bodyText(): string {
  return document.body.textContent ?? ''
}

function findEl<T extends Element = HTMLElement>(selector: string): T | null {
  return document.body.querySelector(selector) as T | null
}

function copyButton(): HTMLButtonElement {
  const btn = findEl<HTMLButtonElement>('.sm-detail-copy-btn')
  if (!btn) throw new Error('copy button not found')
  return btn
}

async function clickCopy(): Promise<void> {
  copyButton().click()
  await flushPromises()
  await nextTick()
}

function setClipboard(value: unknown): void {
  Object.defineProperty(navigator, 'clipboard', {
    value,
    configurable: true,
    writable: true
  })
}

function stubExecCommand(impl: ((command: string) => boolean) | null): void {
  if (impl === null) {
    Reflect.deleteProperty(document, 'execCommand')
    return
  }
  Object.defineProperty(document, 'execCommand', {
    value: impl,
    configurable: true,
    writable: true
  })
}

function unmountOne(wrapper: VueWrapper): void {
  wrapper.unmount()
  const idx = wrappers.indexOf(wrapper)
  if (idx >= 0) wrappers.splice(idx, 1)
  document.body.innerHTML = ''
}

beforeEach(() => {
  originalClipboard = Object.getOwnPropertyDescriptor(navigator, 'clipboard')
  originalExecCommand = Object.getOwnPropertyDescriptor(document, 'execCommand')
  vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
  vi.spyOn(ElMessage, 'error').mockImplementation(() => undefined as never)
})

afterEach(() => {
  while (wrappers.length > 0) wrappers.pop()?.unmount()
  document.body.innerHTML = ''
  if (originalClipboard) {
    Object.defineProperty(navigator, 'clipboard', originalClipboard)
  } else {
    Reflect.deleteProperty(navigator, 'clipboard')
  }
  if (originalExecCommand) {
    Object.defineProperty(document, 'execCommand', originalExecCommand)
  } else {
    Reflect.deleteProperty(document, 'execCommand')
  }
  vi.restoreAllMocks()
  vi.clearAllMocks()
})

describe('SourceModificationDetailDialog：解析失败与查询失败正文', () => {
  it('解析失败：完整展示 150 项错误，字段为空按约定回退，原始 HTML 仅作纯文本展示不执行', async () => {
    const errors: SourceModificationErrorVO[] = Array.from({ length: 150 }, (_, i) => ({
      sourceId: `S${i + 1}`,
      subscriptionId: `SUB${i + 1}`,
      field: 'DATA_SOURCE_TABLE',
      position: i === 149 ? null : i + 1,
      code: 'DATA_SOURCE_TABLE',
      excerpt:
        i === 149 ? null : `<img src=x onerror="window.__smXss=1"> 第 ${i + 1} 行原文`,
      reason: i === 0 ? '<script>window.__smXss2=1</script>非法内容' : `原因 ${i + 1}`
    }))
    await mountDialog({
      snapshot: snapshot(
        sm({
          status: 'PARSE_FAILED',
          failedAt: '2026-12-29 10:11:12',
          errors
        })
      )
    })

    const body = findEl('.sm-detail-body')
    expect(body).not.toBeNull()
    expect(body?.textContent).toContain('共 150 项订阅配置错误')
    expect(document.body.querySelectorAll('.sm-detail-error-item').length).toBe(150)

    const text = bodyText()
    expect(text).toContain('失败时间：')
    expect(text).toContain('2026-12-29 10:11:12')
    expect(text).toContain('源库 ID：S150')
    expect(text).toContain('订阅记录 ID：SUB150')
    expect(text).toContain('(整条为空)')
    expect(text).toContain('原位置：')
    expect(text).toContain('DATA_SOURCE_TABLE')
    expect(text).toContain('原始内容：<img src=x onerror="window.__smXss=1"> 第 1 行原文')
    expect(text).toContain('<script>window.__smXss2=1</script>非法内容')
    expect(text).toContain('原因：原因 150')

    expect(body?.querySelector('img')).toBeNull()
    expect(body?.querySelector('script')).toBeNull()
    expect((window as unknown as Record<string, unknown>).__smXss).toBeUndefined()
    expect((window as unknown as Record<string, unknown>).__smXss2).toBeUndefined()
  })

  it('查询失败：多行原因逐行展示，失败分类、异常类型与消息完整保留，堆栈默认折叠可展开与收起', async () => {
    const stack = [
      'java.lang.RuntimeException: query failed',
      '\tat com.bsoft.SourceQuery.run(SourceQuery.java:10)',
      'Caused by: java.net.ConnectException: Connection refused',
      '\tat java.net.Socket.connect(Socket.java:1)'
    ].join('\n')
    await mountDialog({
      snapshot: snapshot(
        sm({
          status: 'FAILED',
          failedAt: '2026-12-29 10:20:00',
          queryEndedAt: '2026-12-29 10:20:05',
          reason: '第一行原因\n\n  第二行原因  \n第三行原因',
          failureStage: 'QUERY',
          exceptionType: 'java.sql.SQLTimeoutException',
          exceptionMessage: 'ORA-01013: user requested cancel',
          stackTrace: stack
        })
      )
    })

    const text = bodyText()
    expect(text).toContain('查询结束时间：')
    expect(text).toContain('2026-12-29 10:20:05')
    const reasonLines = Array.from(document.body.querySelectorAll('.sm-detail-reason-line')).map(
      (el) => el.textContent
    )
    expect(reasonLines).toEqual(['第一行原因', '第二行原因', '第三行原因'])
    expect(text).toContain('源库查询失败（QUERY）')
    expect(text).toContain('java.sql.SQLTimeoutException')
    expect(text).toContain('ORA-01013: user requested cancel')

    // 默认折叠：不渲染堆栈正文
    expect(text).not.toContain('Caused by: java.net.ConnectException')
    const toggle = findEl<HTMLButtonElement>('.sm-detail-toggle')
    expect(toggle).not.toBeNull()
    expect(toggle?.getAttribute('aria-expanded')).toBe('false')
    expect(toggle?.textContent?.trim()).toBe('展开堆栈')

    toggle?.click()
    await nextTick()
    const expandedToggle = findEl<HTMLButtonElement>('.sm-detail-toggle')
    expect(expandedToggle?.getAttribute('aria-expanded')).toBe('true')
    expect(expandedToggle?.textContent?.trim()).toBe('收起堆栈')
    const pre = findEl('.sm-detail-stack')
    expect(pre).not.toBeNull()
    expect(pre?.textContent).toBe(stack)
    expect(pre?.textContent).toContain('Caused by: java.net.ConnectException: Connection refused')
    expect(pre?.textContent).toContain('at com.bsoft.SourceQuery.run(SourceQuery.java:10)')

    expandedToggle?.click()
    await nextTick()
    expect(findEl('.sm-detail-stack')).toBeNull()
    expect(findEl('.sm-detail-toggle')?.getAttribute('aria-expanded')).toBe('false')
  })

  it('队列满保留原文；五类失败分类均展示中文标签与阶段码', async () => {
    const stages: Array<[SourceModificationVO['failureStage'], string]> = [
      ['CONFIG', '数据源配置错误'],
      ['SUBMIT', '后台任务提交失败'],
      ['CONNECT', '源库连接失败'],
      ['QUERY', '源库查询失败'],
      ['UNKNOWN', '未知阶段']
    ]
    for (const [stage, label] of stages) {
      const wrapper = await mountDialog({
        snapshot: snapshot(
          sm({
            status: 'FAILED',
            failedAt: '2026-12-29 10:30:00',
            reason: stage === 'SUBMIT' ? '后台查询任务队列已满' : '数据源查询失败',
            failureStage: stage
          })
        )
      })
      const text = bodyText()
      expect(text).toContain(`${label}（${stage}）`)
      if (stage === 'SUBMIT') {
        expect(text).toContain('后台查询任务队列已满')
      }
      unmountOne(wrapper)
    }
  })

  it('无堆栈或不适用堆栈时不显示展开入口；无查询结束时间时回退失败时间标签', async () => {
    for (const stackTrace of [null, '', '   \n  ']) {
      const wrapper = await mountDialog({
        snapshot: snapshot(
          sm({
            status: 'FAILED',
            failedAt: '2026-12-29 10:31:00',
            queryEndedAt: null,
            reason: '后台查询任务提交失败',
            failureStage: 'SUBMIT',
            stackTrace
          })
        )
      })
      const text = bodyText()
      expect(text).toContain('失败时间：')
      expect(text).toContain('2026-12-29 10:31:00')
      expect(text).not.toContain('展开堆栈')
      expect(findEl('.sm-detail-toggle')).toBeNull()
      expect(findEl('.sm-detail-stack')).toBeNull()
      unmountOne(wrapper)
    }
  })

  it('无快照时正文不渲染且复制按钮禁用，点击不写剪贴板，不产生额外请求', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    setClipboard({ writeText })
    await mountDialog({ snapshot: null })

    expect(findEl('.sm-detail-body')).toBeNull()
    const btn = copyButton()
    expect(btn.disabled).toBe(true)
    btn.click()
    await flushPromises()
    expect(writeText).not.toHaveBeenCalled()
    expect(fetchClients).not.toHaveBeenCalled()
    expect(fetchZkHealth).not.toHaveBeenCalled()
  })
})

describe('SourceModificationDetailDialog：复制全部与弹窗交互', () => {
  it('解析失败复制全部包含完整错误列表并提示成功', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    setClipboard({ writeText })
    const success = vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
    const errors: SourceModificationErrorVO[] = [
      makeError(0),
      makeError(1),
      {
        sourceId: 'S3',
        subscriptionId: 'SUB3',
        field: 'DATA_SOURCE_TABLE',
        position: null,
        code: 'DATA_SOURCE_TABLE',
        excerpt: null,
        reason: '原因 3'
      }
    ]
    await mountDialog({
      snapshot: snapshot(
        sm({ status: 'PARSE_FAILED', failedAt: '2026-12-29 11:00:00', errors }),
        'JOB-9'
      )
    })

    await clickCopy()
    expect(writeText).toHaveBeenCalledTimes(1)
    const text = writeText.mock.calls[0][0] as string
    expect(text).toContain('源库 ID：JOB-9')
    expect(text).toContain('失败时间：2026-12-29 11:00:00')
    expect(text).toContain('共 3 项订阅配置错误')
    expect(text).toContain('源库 ID：S1')
    expect(text).toContain('订阅记录 ID：SUB1')
    expect(text).toContain('原位置：1')
    expect(text).toContain('原始内容：原文 1')
    expect(text).toContain('原始内容：(整条为空)')
    expect(text).toContain('原因：原因 3')
    expect(success).toHaveBeenCalledWith('已复制到剪贴板')
    expect(fetchClients).not.toHaveBeenCalled()
  })

  it('查询失败复制全部在堆栈折叠时仍包含完整异常因果链与全部原因行', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    setClipboard({ writeText })
    const success = vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
    const stack = [
      'java.lang.RuntimeException: outer',
      '\tat A.b(A.java:1)',
      'Caused by: java.io.IOException: inner',
      '\tat C.d(C.java:2)'
    ].join('\n')
    await mountDialog({
      snapshot: snapshot(
        sm({
          status: 'FAILED',
          failedAt: '2026-12-29 11:10:00',
          queryEndedAt: '2026-12-29 11:10:02',
          reason: '第一行\n第二行',
          failureStage: 'CONNECT',
          exceptionType: 'java.net.ConnectException',
          exceptionMessage: 'Connection refused',
          stackTrace: stack
        })
      )
    })

    expect(findEl('.sm-detail-stack')).toBeNull()
    await clickCopy()
    const text = writeText.mock.calls[0][0] as string
    expect(text).toContain('查询结束时间：2026-12-29 11:10:02')
    expect(text).toContain('原因：\n第一行\n第二行')
    expect(text).toContain('失败分类：源库连接失败（CONNECT）')
    expect(text).toContain('异常类型：java.net.ConnectException')
    expect(text).toContain('异常消息：\nConnection refused')
    expect(text).toContain('堆栈：\n' + stack)
    expect(text).toContain('Caused by: java.io.IOException: inner')
    expect(success).toHaveBeenCalledWith('已复制到剪贴板')
  })

  it('clipboard 缺失时回退隐藏 textarea 复制；回退失败明确提示复制失败并清理临时节点', async () => {
    setClipboard(undefined)
    const captured: string[] = []
    stubExecCommand((command) => {
      const ta = document.querySelector('textarea') as HTMLTextAreaElement | null
      if (command === 'copy' && ta) captured.push(ta.value)
      return true
    })
    const success = vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
    const error = vi.spyOn(ElMessage, 'error').mockImplementation(() => undefined as never)
    await mountDialog({
      snapshot: snapshot(
        sm({ status: 'PARSE_FAILED', failedAt: '2026-12-29 11:20:00', errors: [makeError(0)] })
      )
    })

    await clickCopy()
    expect(captured.length).toBe(1)
    expect(captured[0]).toContain('源库 ID：S01')
    expect(captured[0]).toContain('原因：原因 1')
    expect(success).toHaveBeenCalledWith('已复制到剪贴板')
    expect(document.querySelectorAll('textarea').length).toBe(0)

    stubExecCommand(() => false)
    await clickCopy()
    expect(error).toHaveBeenCalledWith('复制失败')
    expect(document.querySelectorAll('textarea').length).toBe(0)
  })

  it('navigator.clipboard.writeText 被拒绝时回退传统复制并提示成功', async () => {
    setClipboard({ writeText: vi.fn().mockRejectedValue(new Error('denied')) })
    stubExecCommand(() => true)
    const success = vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
    await mountDialog({
      snapshot: snapshot(
        sm({ status: 'PARSE_FAILED', failedAt: '2026-12-29 11:25:00', errors: [] })
      )
    })

    await clickCopy()
    expect(success).toHaveBeenCalledWith('已复制到剪贴板')
    expect(document.querySelectorAll('textarea').length).toBe(0)
  })

  it('快照变化时重置堆栈折叠状态；弹窗关闭事件向上透传，不产生额外请求', async () => {
    const wrapper = await mountDialog({
      snapshot: snapshot(
        sm({
          status: 'FAILED',
          failedAt: '2026-12-29 11:30:00',
          reason: '后台查询任务提交失败',
          failureStage: 'SUBMIT',
          exceptionType: 'java.lang.IllegalStateException',
          exceptionMessage: 'state',
          stackTrace: 'java.lang.IllegalStateException: state\n\tat X.y(X.java:1)'
        })
      )
    })
    const dialog = wrapper.findComponent({ name: 'ElDialog' })
    expect(dialog.exists()).toBe(true)

    const toggle = findEl<HTMLButtonElement>('.sm-detail-toggle')
    toggle?.click()
    await nextTick()
    expect(findEl('.sm-detail-stack')).not.toBeNull()

    await wrapper.setProps({
      snapshot: snapshot(
        sm({
          status: 'FAILED',
          failedAt: '2026-12-29 11:35:00',
          reason: '后台查询任务队列已满',
          failureStage: 'SUBMIT',
          exceptionType: 'java.lang.IllegalStateException',
          exceptionMessage: 'state2',
          stackTrace: 'java.lang.IllegalStateException: state2\n\tat X.y(X.java:2)'
        }),
        'JOB-2'
      )
    })
    await nextTick()
    expect(findEl('.sm-detail-stack')).toBeNull()
    expect(findEl('.sm-detail-toggle')?.getAttribute('aria-expanded')).toBe('false')
    expect(bodyText()).toContain('JOB-2')
    expect(bodyText()).toContain('后台查询任务队列已满')

    dialog.vm.$emit('update:modelValue', false)
    dialog.vm.$emit('closed')
    await flushPromises()
    await nextTick()
    expect(wrapper.emitted('update:modelValue')).toEqual([[false]])
    expect(wrapper.emitted('closed')).toHaveLength(1)
    expect(fetchClients).not.toHaveBeenCalled()
    expect(fetchZkHealth).not.toHaveBeenCalled()
  })

  it('弹窗正文样式支持滚动与换行纯文本展示，不引入 v-html', () => {
    const source = readFileSync(
      resolve(process.cwd(), 'src/components/monitor/SourceModificationDetailDialog.vue'),
      'utf8'
    )
    expect(source).not.toContain('v-html')

    const bodyStart = source.indexOf('.sm-detail-body {')
    expect(bodyStart).toBeGreaterThan(-1)
    const bodyBlock = source.slice(bodyStart, source.indexOf('}', bodyStart) + 1)
    expect(bodyBlock).toContain('max-height: 65vh;')
    expect(bodyBlock).toContain('overflow-y: auto;')

    const preStart = source.indexOf('.sm-detail-pre {')
    expect(preStart).toBeGreaterThan(-1)
    const preBlock = source.slice(preStart, source.indexOf('}', preStart) + 1)
    expect(preBlock).toContain('white-space: pre-wrap;')

    const stackStart = source.indexOf('.sm-detail-stack {')
    expect(stackStart).toBeGreaterThan(-1)
    const stackBlock = source.slice(stackStart, source.indexOf('}', stackStart) + 1)
    expect(stackBlock).toContain('white-space: pre-wrap;')
  })
})
