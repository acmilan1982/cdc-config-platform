import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import type { MockInstance } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { mount, flushPromises } from '@vue/test-utils'
import ElementPlus, { ElMessage } from 'element-plus'
import type { ApiResponse } from '@/types/monitor'
import type {
  ServerConfigCategoryVO,
  ServerConfigFetchResult,
  ServerConfigItemVO,
  ServerConfigLoadErrorVO,
  ServerConfigOptionVO,
  ServerConfigPageVO,
} from '@/types/serverConfig'

vi.mock('@/api/serverConfig', () => ({
  fetchServerConfigPage: vi.fn(),
  saveServerConfig: vi.fn(),
}))

import { fetchServerConfigPage, saveServerConfig } from '@/api/serverConfig'
import ServerConfigPage from '@/views/server-config/ServerConfigPage.vue'
import SaveConfirmDialog from '@/views/server-config/SaveConfirmDialog.vue'

const mockedFetch = vi.mocked(fetchServerConfigPage)
const mockedSave = vi.mocked(saveServerConfig)

function success(data: ServerConfigPageVO): ServerConfigFetchResult {
  return { kind: 'success', data }
}

function controlInvalid(errors: ServerConfigLoadErrorVO[]): ServerConfigFetchResult {
  return { kind: 'controlConfigInvalid', errors }
}

function failure(code: number, message: string): ServerConfigFetchResult {
  return { kind: 'failure', code, message }
}

function okSave(): ApiResponse<null> {
  return { code: 200, message: 'success', timestamp: '', data: null }
}

function failSave(code: number, message: string): ApiResponse<null> {
  return { code, message, timestamp: '', data: null }
}

function cat(categoryId: string, categoryName: string, sortNo: number): ServerConfigCategoryVO {
  return { categoryId, categoryName, sortNo }
}

function cfg(overrides: Partial<ServerConfigItemVO> & { idServerConfig: string }): ServerConfigItemVO {
  return { editable: false, ...overrides }
}

const storageOptions: ServerConfigOptionVO[] = [
  { value: 'NONE', label: 'NONE', description: '不存储原始消息', tag: '推荐', tagType: 'success' },
  { value: 'PLAIN', label: 'PLAIN', description: '明文存储' },
  { value: 'COMPRESS', label: 'COMPRESS', description: '压缩存储', tag: '慎用', tagType: 'warning' },
]

const deleteOptions: ServerConfigOptionVO[] = [
  { value: 'DELETE', label: 'DELETE', description: '直接删除数据行' },
  { value: 'DELETE_FLAG', label: 'DELETE_FLAG', description: '标记删除状态', tag: '推荐', tagType: 'success' },
]

const dbOptions: ServerConfigOptionVO[] = [
  { value: 'mysql', label: 'mysql', description: 'MySQL 数据库' },
  { value: 'doris', label: 'doris', description: 'Doris 数据库', tag: '推荐', tagType: 'success' },
  { value: 'oracle', label: 'oracle', description: 'Oracle 数据库' },
]

function sampleCategories(): ServerConfigCategoryVO[] {
  return [
    cat('KAFKA', 'Kafka 配置', 1),
    cat('PERFORMANCE', '性能配置', 2),
    cat('STORAGE', '存储配置', 3),
    cat('DDL', 'DDL 配置', 4),
    cat('OTHER', '其他配置', 90),
  ]
}

function sampleItems(): ServerConfigItemVO[] {
  return [
    cfg({
      idServerConfig: '001',
      configKey: 'auto-create-table',
      configName: '自动建表',
      configDesc: '是否自动创建目标表',
      configValue: 'true',
      editable: true,
      categoryId: 'KAFKA',
      sortNo: 1,
      controlType: 'SWITCH',
    }),
    cfg({
      idServerConfig: '002',
      configKey: 'auto-expand-column-length',
      configName: '自动扩展字段长度',
      configDesc: '是否自动扩展列长度',
      configValue: 'false',
      editable: true,
      categoryId: 'KAFKA',
      sortNo: 2,
      controlType: 'SWITCH',
    }),
    cfg({
      idServerConfig: '003',
      configKey: 'snapshotBatchSize',
      configName: '快照批次大小',
      configDesc: '快照读取批次大小',
      configValue: '500',
      editable: true,
      categoryId: 'PERFORMANCE',
      sortNo: 1,
      controlType: 'INTEGER',
    }),
    cfg({
      idServerConfig: '004',
      configKey: 'realtime-batch-enabled-database-types',
      configName: '实时批量写入目标库类型',
      configDesc: '实时批量写入启用的数据库类型',
      configValue: 'doris,oracle',
      editable: true,
      categoryId: 'PERFORMANCE',
      sortNo: 2,
      controlType: 'CHECKBOX',
      controlConfig: { options: dbOptions },
    }),
    cfg({
      idServerConfig: '005',
      configKey: 'raw-message-storage-strategy',
      configName: '原始消息存储策略',
      configDesc: '原始消息的存储方式',
      configValue: 'COMPRESS',
      editable: true,
      categoryId: 'STORAGE',
      sortNo: 1,
      controlType: 'RADIO',
      controlConfig: { options: storageOptions },
    }),
    cfg({
      idServerConfig: '006',
      configKey: 'tableRowDeleteStrategy',
      configName: '表行删除策略',
      configDesc: '同步删除时的行处理方式',
      configValue: 'DELETE',
      editable: true,
      categoryId: 'STORAGE',
      sortNo: 2,
      controlType: 'RADIO',
      controlConfig: { options: deleteOptions },
    }),
    cfg({
      idServerConfig: '007',
      configKey: 'monitor-metric-topic-name',
      configDesc: '监控指标 Topic 名称',
      configValue: 'cdc-metric-topic',
      editable: false,
      categoryId: 'DDL',
      sortNo: 1,
      controlType: 'TEXT',
    }),
    cfg({
      idServerConfig: '008',
      configKey: 'monitor-log-topic-name',
      configDesc: '监控日志 Topic 名称',
      configValue: 'cdc-log-topic',
      editable: false,
      categoryId: 'DDL',
      sortNo: 2,
      controlType: 'TEXT',
    }),
  ]
}

function samplePage(): ServerConfigPageVO {
  const items = sampleItems()
  return {
    serverId: 'Server001',
    configCount: items.length,
    categories: sampleCategories(),
    items,
  }
}

function singleGroupPage(items: ServerConfigItemVO[], name = 'Kafka 配置'): ServerConfigPageVO {
  return {
    serverId: 'Server001',
    configCount: items.length,
    categories: [cat('KAFKA', name, 1)],
    items,
  }
}

type PageWrapper = ReturnType<typeof mount>

const activeWrappers: PageWrapper[] = []
const scrollIntoViewMock = vi.fn()

async function mountPage() {
  const wrapper = mount(ServerConfigPage, {
    attachTo: document.body,
    global: {
      plugins: [ElementPlus],
    },
  })
  activeWrappers.push(wrapper)
  await flushPromises()
  return wrapper
}

const dialogOf = (w: PageWrapper) => w.findComponent(SaveConfirmDialog)
const navItems = (w: PageWrapper) => w.findAll('.category-nav-item')
const rows = (w: PageWrapper) => w.findAll('.config-row')

function rowById(w: PageWrapper, id: string) {
  const row = w.find(`.config-row[data-row-id="${id}"]`)
  expect(row.exists()).toBe(true)
  return row
}

function navByName(w: PageWrapper, name: string) {
  const item = navItems(w).find((btn) => btn.text().includes(name))
  expect(item).toBeTruthy()
  return item!
}

async function selectCategory(w: PageWrapper, name: string) {
  await navByName(w, name).trigger('click')
  await flushPromises()
}

async function clickSaveAll(w: PageWrapper) {
  await w.find('.save-btn').trigger('click')
  await flushPromises()
}

async function clickConfirm(w: PageWrapper) {
  const btn = dialogOf(w).find('.confirm-ok')
  expect(btn.exists()).toBe(true)
  await btn.trigger('click')
  await flushPromises()
}

async function setCheckbox(w: PageWrapper, id: string, value: string, checked: boolean) {
  const input = rowById(w, id).find(`input[type="checkbox"][value="${value}"]`)
  expect(input.exists()).toBe(true)
  await input.setValue(checked)
  await flushPromises()
}

async function setRadio(w: PageWrapper, id: string, value: string) {
  const input = rowById(w, id).find(`input[type="radio"][value="${value}"]`)
  expect(input.exists()).toBe(true)
  await input.setValue(true)
  await flushPromises()
}

/** 同步触发当前可见行的 SWITCH 点击，避免大批量用例逐行等待渲染。 */
async function toggleSwitches(w: PageWrapper, limit?: number) {
  const buttons = w.findAll('.switch-control')
  const count = limit === undefined ? buttons.length : Math.min(limit, buttons.length)
  for (let i = 0; i < count; i += 1) {
    const el = buttons[i].element as HTMLElement
    el.click()
  }
  await flushPromises()
}

let successSpy: MockInstance
let errorSpy: MockInstance

beforeEach(() => {
  mockedFetch.mockReset()
  mockedSave.mockReset()
  scrollIntoViewMock.mockClear()
  Object.defineProperty(Element.prototype, 'scrollIntoView', {
    configurable: true,
    writable: true,
    value: scrollIntoViewMock,
  })
  successSpy = vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
  errorSpy = vi.spyOn(ElMessage, 'error').mockImplementation(() => undefined as never)
})

afterEach(() => {
  while (activeWrappers.length > 0) {
    activeWrappers.pop()?.unmount()
  }
  vi.restoreAllMocks()
  document.body.innerHTML = ''
})

describe('加载、空态与基础状态（SC-RDAC-01/02）', () => {
  it('首次加载只发一次 GET，展示摘要全页计数与四个非空分类，默认选中首组并隐藏空 OTHER', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    const w = await mountPage()

    expect(mockedFetch).toHaveBeenCalledTimes(1)
    expect(w.find('.summary-title').text()).toBe('中心端参数配置')
    const summary = w.find('.summary-card').text()
    expect(summary).toContain('Server001')
    expect(summary).toContain('共 8 项')
    expect(summary).toContain('可编辑 6')
    expect(summary).toContain('只读 2')
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)

    expect(navItems(w).map((n) => n.find('.nav-name').text())).toEqual([
      'Kafka 配置',
      '性能配置',
      '存储配置',
      'DDL 配置',
    ])
    expect(w.find('.category-nav-item.is-active').text()).toContain('Kafka 配置')
    expect(w.find('.category-title').text()).toBe('Kafka 配置')
    expect(rows(w)).toHaveLength(2)
    expect(rows(w).map((r) => r.find('.row-title').text())).toEqual([
      '自动建表',
      '自动扩展字段长度',
    ])
    expect(w.find('.footer-status').text()).toBe('暂无未保存的修改')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.revert-btn').attributes('disabled')).toBeDefined()
  })

  it('中心端未注册（40210）展示独立阻断页且无操作按钮', async () => {
    mockedFetch.mockResolvedValue(failure(40210, '中心端尚未注册，请先启动 sync-server'))
    const w = await mountPage()

    expect(w.text()).toContain('中心端尚未注册')
    expect(w.text()).toContain('sync-server')
    expect(w.find('.server-config-page button').exists()).toBe(false)
    expect(w.find('.summary-card').exists()).toBe(false)
    expect(w.find('.definition-error-page').exists()).toBe(false)
  })

  it('多个中心端（40211）展示独立阻断页', async () => {
    mockedFetch.mockResolvedValue(failure(40211, '检测到多个中心端'))
    const w = await mountPage()

    expect(w.text()).toContain('检测到多个中心端')
    expect(w.find('.summary-card').exists()).toBe(false)
    expect(w.find('.server-config-page button').exists()).toBe(false)
  })

  it('普通查询失败展示失败页并支持重试，重试成功恢复页面', async () => {
    mockedFetch.mockRejectedValueOnce(new Error('network'))
    const w = await mountPage()

    expect(w.text()).toContain('配置加载失败')
    expect(w.text()).toContain('network')
    expect(w.find('.summary-card').exists()).toBe(false)

    mockedFetch.mockResolvedValue(success(samplePage()))
    await w.find('.page-state .retry-load-btn').trigger('click')
    await flushPromises()

    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.summary-title').text()).toBe('中心端参数配置')
  })

  it('非 40210/40211 的业务失败按普通加载失败展示，重试可重新查询', async () => {
    mockedFetch.mockResolvedValueOnce(failure(500, '服务暂时不可用'))
    const w = await mountPage()

    expect(w.text()).toContain('配置加载失败')
    expect(w.text()).toContain('服务暂时不可用')

    mockedFetch.mockResolvedValue(success(samplePage()))
    await w.find('.page-state .retry-load-btn').trigger('click')
    await flushPromises()

    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.summary-card').exists()).toBe(true)
  })

  it('正常空配置保留摘要与暂无配置项，不显示空分类，保存与撤销禁用', async () => {
    mockedFetch.mockResolvedValue(
      success({ serverId: 'Server001', configCount: 0, categories: sampleCategories(), items: [] }),
    )
    const w = await mountPage()

    const summary = w.find('.summary-card').text()
    expect(summary).toContain('共 0 项')
    expect(summary).toContain('可编辑 0')
    expect(summary).toContain('只读 0')
    expect(w.find('.empty-config-text').text()).toBe('暂无配置项')
    expect(w.find('.category-nav').exists()).toBe(false)
    expect(rows(w)).toHaveLength(0)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.revert-btn').attributes('disabled')).toBeDefined()
  })

  it('加载中展示加载文案，响应前不渲染操作栏', async () => {
    let resolveFetch!: (v: ServerConfigFetchResult) => void
    mockedFetch.mockImplementationOnce(
      () =>
        new Promise<ServerConfigFetchResult>((res) => {
          resolveFetch = res
        }),
    )
    const w = await mountPage()

    expect(w.text()).toContain('正在加载中心端配置')
    expect(w.find('.page-footer').exists()).toBe(false)

    resolveFetch(success(samplePage()))
    await flushPromises()
    expect(w.find('.summary-card').exists()).toBe(true)
  })

  it('卸载后请求序号失效，过期响应不写入页面', async () => {
    let resolveFetch!: (v: ServerConfigFetchResult) => void
    mockedFetch.mockImplementationOnce(
      () =>
        new Promise<ServerConfigFetchResult>((res) => {
          resolveFetch = res
        }),
    )
    const w = await mountPage()
    expect(mockedFetch).toHaveBeenCalledTimes(1)
    expect(w.find('.page-state').exists()).toBe(true)

    w.unmount()
    const idx = activeWrappers.indexOf(w)
    if (idx >= 0) {
      activeWrappers.splice(idx, 1)
    }
    resolveFetch(success(samplePage()))
    await flushPromises()

    expect(document.body.querySelector('.server-config-page')).toBeNull()
    expect(document.body.querySelector('.summary-card')).toBeNull()
    expect(mockedSave).not.toHaveBeenCalled()
  })
})

describe('分组、排序、回退与只读展示（SC-RDAC-04/05/06/11）', () => {
  it('乱序分类与行按批准规则排序，同序按分类 ID 与主键字符串升序，空排序最后', async () => {
    mockedFetch.mockResolvedValue(
      success({
        serverId: 'S',
        configCount: 6,
        categories: [cat('B', 'B 组', 1), cat('A', 'A 组', 1), cat('C', 'C 组', 0)],
        items: [
          cfg({ idServerConfig: '20', categoryId: 'A', sortNo: null, configName: 'A-null' }),
          cfg({ idServerConfig: '2', categoryId: 'A', sortNo: 5, configName: 'A-2' }),
          cfg({ idServerConfig: '10', categoryId: 'A', sortNo: 5, configName: 'A-10' }),
          cfg({ idServerConfig: '1', categoryId: 'A', sortNo: 1, configName: 'A-1' }),
          cfg({ idServerConfig: 'b', categoryId: 'B', sortNo: 0, configName: 'B-b' }),
          cfg({ idServerConfig: 'a', categoryId: 'C', sortNo: 0, configName: 'C-a' }),
        ],
      }),
    )
    const w = await mountPage()

    expect(navItems(w).map((n) => n.find('.nav-name').text())).toEqual([
      'C 组',
      'A 组',
      'B 组',
    ])
    expect(w.find('.category-title').text()).toBe('C 组')
    await selectCategory(w, 'A 组')
    expect(rows(w).map((r) => r.find('.row-title').text())).toEqual([
      'A-1',
      'A-10',
      'A-2',
      'A-null',
    ])
  })

  it('空白和失效关联归唯一 OTHER，缺 OTHER 字典时补虚拟其他配置 90 且不写回', async () => {
    const categories = [cat('KAFKA', 'Kafka 配置', 1)]
    const items = [
      cfg({ idServerConfig: '1', categoryId: 'KAFKA', configName: 'K1', configKey: 'k1' }),
      cfg({ idServerConfig: '2', categoryId: null, configName: '空关联', configKey: 'k2' }),
      cfg({ idServerConfig: '3', categoryId: '  ', configName: '空白关联', configKey: 'k3' }),
      cfg({ idServerConfig: '4', categoryId: 'GONE', configName: '失效关联', configKey: 'k4' }),
    ]
    mockedFetch.mockResolvedValue(
      success({ serverId: 'S', configCount: 4, categories, items }),
    )
    const w = await mountPage()

    expect(navItems(w).map((n) => n.find('.nav-name').text())).toEqual([
      'Kafka 配置',
      '其他配置',
    ])
    expect(categories).toHaveLength(1)
    await selectCategory(w, '其他配置')
    expect(rows(w).map((r) => r.find('.row-title').text())).toEqual([
      '空关联',
      '空白关联',
      '失效关联',
    ])
    expect(w.find('.category-panel').classes()).toContain('category--OTHER')
    expect(navItems(w)[1].classes()).toContain('category--OTHER')
  })

  it('未知 Key、旧 008 Key、未知控件或不兼容控件、editable=false 均降为只读，不提供文本后门', async () => {
    const items = [
      cfg({
        idServerConfig: '1',
        configKey: 'monitor-metric-topic-name',
        configName: '未知 Key',
        configValue: 'v1',
        editable: true,
        controlType: 'TEXT',
      }),
      cfg({
        idServerConfig: '2',
        configKey: 'auto-create-table',
        configName: '不兼容控件',
        configValue: 'true',
        editable: true,
        controlType: 'TEXT',
      }),
      cfg({
        idServerConfig: '3',
        configKey: 'auto-create-table',
        configName: '只读标志',
        configValue: 'false',
        editable: false,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: '4',
        configKey: 'realtime-insert-batch-enabled-database-types',
        configName: '旧 008 Key',
        configValue: 'doris,oracle',
        editable: true,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
      cfg({
        idServerConfig: '5',
        configKey: 'auto-create-table',
        configName: '正常可编辑',
        configValue: 'true',
        editable: true,
        controlType: 'SWITCH',
      }),
    ]
    mockedFetch.mockResolvedValue(success(singleGroupPage(items)))
    const w = await mountPage()

    expect(w.findAll('.row-tag--readonly')).toHaveLength(4)
    expect(w.findAll('.raw-value')).toHaveLength(4)
    expect(w.find('.switch-control').exists()).toBe(true)
    expect(w.findAll('input[type="checkbox"]')).toHaveLength(0)
    expect(w.findAll('.raw-value').map((r) => r.text())).toEqual([
      'v1',
      'true',
      'false',
      'doris,oracle',
    ])
    expect(w.find('.summary-meta').text()).toContain('可编辑 1')
    expect(w.find('.summary-meta').text()).toContain('只读 4')

    // 只读项即使程序化发出 update:value 也不得进入编辑集
    const editors = w.findAllComponents({ name: 'ConfigValueEditor' })
    editors[0].vm.$emit('update:value', 'hack')
    await flushPromises()
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
  })

  it('只读 TEXT 长值等宽胶囊完整保留原文并可通过 Tooltip 读取全文，空值显示（空值）', async () => {
    const longValue = 'x'.repeat(120)
    const items = [
      cfg({
        idServerConfig: '1',
        configKey: 'monitor-metric-topic-name',
        configName: '长值',
        configValue: longValue,
        editable: false,
        controlType: 'TEXT',
      }),
      cfg({
        idServerConfig: '2',
        configKey: 'monitor-log-topic-name',
        configName: '空值',
        configValue: null,
        editable: false,
        controlType: 'TEXT',
      }),
    ]
    mockedFetch.mockResolvedValue(success(singleGroupPage(items)))
    const w = await mountPage()

    const editors = w.findAllComponents({ name: 'ConfigValueEditor' })
    const longRaw = editors[0].find('.raw-value')
    expect(longRaw.text()).toBe(longValue)
    expect(longRaw.text()).toHaveLength(120)
    expect(longRaw.classes()).toContain('raw-pill')
    const longTip = editors[0].findComponent({ name: 'ElTooltip' })
    expect(longTip.props('content')).toBe(longValue)
    expect(longTip.props('disabled')).toBe(false)

    const emptyRaw = editors[1].find('.raw-value')
    expect(emptyRaw.text()).toBe('（空值）')
    const emptyTip = editors[1].findComponent({ name: 'ElTooltip' })
    expect(emptyTip.props('disabled')).toBe(true)
  })

  it('标题按 configName → configDesc → configKey → 未定义配置项回退，Unicode 空白不生效，说明不重复', async () => {
    const items = [
      cfg({
        idServerConfig: '1',
        configName: '　 ',
        configDesc: '由说明回退',
        configKey: 'k1',
        editable: false,
      }),
      cfg({
        idServerConfig: '2',
        configName: ' 　 ',
        configDesc: ' ',
        configKey: 'key-fallback',
        editable: false,
      }),
      cfg({
        idServerConfig: '3',
        configName: '　',
        configDesc: '　',
        configKey: ' ',
        editable: false,
      }),
      cfg({
        idServerConfig: '4',
        configName: '标题与说明相同',
        configDesc: '标题与说明相同',
        configKey: 'k4',
        editable: false,
      }),
      cfg({
        idServerConfig: '5',
        configName: ' 名称保留 ',
        configDesc: '独立说明',
        configKey: 'k5',
        editable: false,
      }),
    ]
    mockedFetch.mockResolvedValue(success(singleGroupPage(items)))
    const w = await mountPage()

    expect(rows(w).map((r) => r.find('.row-title').text())).toEqual([
      '由说明回退',
      'key-fallback',
      '未定义配置项',
      '标题与说明相同',
      '名称保留',
    ])
    expect(rows(w)[4].find('.row-title').element.textContent).toBe(' 名称保留 ')
    expect(rows(w)[0].find('.row-desc').exists()).toBe(false)
    expect(rows(w)[1].find('.row-desc').exists()).toBe(false)
    expect(rows(w)[3].find('.row-desc').exists()).toBe(false)
    expect(rows(w)[4].find('.row-desc').text()).toBe('独立说明')
  })

  it('标题与说明保留 LF/CRLF 与字面量 \\n，HTML 按纯文本展示不执行', async () => {
    const items = [
      cfg({ idServerConfig: '1', configName: '第一行\n第二行', editable: false }),
      cfg({ idServerConfig: '2', configName: '第一行\r\n第二行', editable: false }),
      cfg({ idServerConfig: '3', configName: '第一段\\n第二段', editable: false }),
      cfg({ idServerConfig: '4', configName: '<b>加粗</b>说明', editable: false }),
      cfg({
        idServerConfig: '5',
        configName: '卡片说明',
        configDesc: '第一段<br>第二段',
        editable: false,
      }),
    ]
    mockedFetch.mockResolvedValue(success(singleGroupPage(items)))
    const w = await mountPage()

    expect(rows(w)[0].find('.row-title').text()).toContain('第一行\n第二行')
    expect(rows(w)[1].find('.row-title').text()).toContain('第一行\r\n第二行')
    const literal = rows(w)[2].find('.row-title')
    expect(literal.text()).toContain('第一段\\n第二段')
    expect(literal.text()).not.toContain('\n')
    const htmlRow = rows(w)[3].find('.row-title')
    expect(htmlRow.find('b').exists()).toBe(false)
    expect(htmlRow.html()).toContain('&lt;b&gt;')
    expect(htmlRow.text()).toBe('<b>加粗</b>说明')
    const descRow = rows(w)[4].find('.row-desc')
    expect(descRow.find('br').exists()).toBe(false)
    expect(descRow.text()).toBe('第一段<br>第二段')
  })

  it('Key 有值才显示信息图标且 Tooltip 精确为配置Key：{key}，正常行不展示主键', async () => {
    const items = [
      cfg({ idServerConfig: 'ID-001', configName: '有 Key', configKey: 'snapshotBatchSize', editable: false }),
      cfg({ idServerConfig: 'ID-002', configName: '空白 Key', configKey: '   ', editable: false }),
    ]
    mockedFetch.mockResolvedValue(success(singleGroupPage(items)))
    const w = await mountPage()

    expect(w.findAll('.key-icon')).toHaveLength(1)
    const keyTip = w
      .findAllComponents({ name: 'ElTooltip' })
      .find((t) => t.props('content') === '配置Key：snapshotBatchSize')
    expect(keyTip).toBeTruthy()
    expect(keyTip!.props('trigger')).toEqual(['hover', 'focus'])
    const contents = w
      .findAllComponents({ name: 'ElTooltip' })
      .map((t) => t.props('content'))
    expect(contents).not.toContain('snapshotBatchSize')
    expect(rows(w)[0].text()).not.toContain('ID-001')
    expect(rows(w)[1].find('.key-icon').exists()).toBe(false)
  })

  it('按主键保留重复 Key 记录，均展示且计数不合并', async () => {
    const items = [
      cfg({
        idServerConfig: '1',
        configKey: 'auto-create-table',
        configName: '重复一',
        configValue: 'true',
        editable: true,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: '2',
        configKey: 'auto-create-table',
        configName: '重复二',
        configValue: 'false',
        editable: true,
        controlType: 'SWITCH',
      }),
    ]
    mockedFetch.mockResolvedValue(success(singleGroupPage(items)))
    const w = await mountPage()

    expect(rows(w)).toHaveLength(2)
    expect(w.find('.summary-meta').text()).toContain('共 2 项')
    expect(w.find('.summary-meta').text()).toContain('可编辑 2')
  })

  it('只读值含 HTML/脚本时按文本展示，不生成可执行元素', async () => {
    const raw = '<b>bold</b><script>alert(1)</script>'
    mockedFetch.mockResolvedValue(
      success(
        singleGroupPage([
          cfg({
            idServerConfig: '1',
            configName: '安全文本',
            configKey: 'monitor-metric-topic-name',
            configValue: raw,
            editable: false,
            controlType: 'TEXT',
          }),
        ]),
      ),
    )
    const w = await mountPage()

    const editor = w.findComponent({ name: 'ConfigValueEditor' })
    expect(editor.find('b').exists()).toBe(false)
    expect(editor.find('script').exists()).toBe(false)
    expect(editor.find('.raw-value').text()).toBe(raw)
    expect(editor.findComponent({ name: 'ElTooltip' }).props('content')).toBe(raw)
  })
})

describe('跨组编辑、撤销与分组标记（SC-RDAC-07）', () => {
  it('两个分类共改三项并切换分组：不发起请求、不弹确认、标记与计数一致，撤销恢复全部', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    expect(rowById(w, '001').find('.switch-text').text()).toBe('已关闭')
    expect(rowById(w, '001').classes()).toContain('is-dirty')
    expect(rowById(w, '001').find('.row-tag--dirty').text()).toBe('已修改')
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    expect(w.find('.group-dirty').text()).toBe('1 项未保存')
    expect(navByName(w, 'Kafka 配置').find('.nav-dirty').text()).toBe('1 项未保存')
    expect(w.find('.footer-status').text()).toBe('有 1 项配置未保存')

    await selectCategory(w, '性能配置')
    expect(w.find('.category-title').text()).toBe('性能配置')
    expect(rows(w).map((r) => r.find('.row-title').text())).toEqual([
      '快照批次大小',
      '实时批量写入目标库类型',
    ])
    expect(mockedFetch).toHaveBeenCalledTimes(1)

    await setCheckbox(w, '004', 'mysql', true)
    await selectCategory(w, '存储配置')
    await setRadio(w, '005', 'PLAIN')

    expect(mockedFetch).toHaveBeenCalledTimes(1)
    expect(dialogOf(w).props('visible')).toBe(false)
    expect(w.find('.summary-dirty-pill').text()).toBe('3 项未保存')
    expect(navByName(w, 'Kafka 配置').find('.nav-dirty').text()).toBe('1 项未保存')
    expect(navByName(w, '性能配置').find('.nav-dirty').text()).toBe('1 项未保存')
    expect(navByName(w, '存储配置').find('.nav-dirty').text()).toBe('1 项未保存')
    expect(w.find('.footer-status').text()).toBe('有 3 项配置未保存')
    expect(w.findAll('.row-tag--dirty')).toHaveLength(1)

    await selectCategory(w, 'Kafka 配置')
    expect(rowById(w, '001').find('.switch-text').text()).toBe('已关闭')

    await w.find('.revert-btn').trigger('click')
    await flushPromises()
    expect(rowById(w, '001').find('.switch-text').text()).toBe('已开启')
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
    expect(w.find('.footer-status').text()).toBe('暂无未保存的修改')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.revert-btn').attributes('disabled')).toBeDefined()
    expect(navItems(w).every((n) => !n.find('.nav-dirty').exists())).toBe(true)
    expect(mockedFetch).toHaveBeenCalledTimes(1)
  })
})

describe('确认框与保存提交（SC-RDAC-08）', () => {
  it('仅保存全部打开明细，列出全部变更标题、Key 提示、原值与规范新值；取消保留编辑', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    await selectCategory(w, '性能配置')
    const input = rowById(w, '003').find('.integer-input')
    await input.setValue(' 150 ')
    await flushPromises()
    await setCheckbox(w, '004', 'mysql', true)

    await clickSaveAll(w)
    expect(dialogOf(w).props('visible')).toBe(true)
    const items = w.findAll('.change-item')
    expect(items).toHaveLength(3)
    expect(items[0].find('.change-name').text()).toBe('自动建表')
    expect(items[0].find('.change-from').text()).toBe('true')
    expect(items[0].find('.change-to').text()).toBe('false')
    expect(items[1].find('.change-name').text()).toBe('快照批次大小')
    expect(items[1].find('.change-from').text()).toBe('500')
    expect(items[1].find('.change-to').text()).toBe('150')
    expect(items[2].find('.change-name').text()).toBe('实时批量写入目标库类型')
    expect(items[2].find('.change-from').text()).toBe('doris,oracle')
    expect(items[2].find('.change-to').text()).toBe('doris,oracle,mysql')
    const tooltipContents = w
      .findAllComponents({ name: 'ElTooltip' })
      .map((t) => t.props('content'))
    expect(tooltipContents).toContain('配置Key：auto-create-table')
    expect(tooltipContents).toContain('配置Key：snapshotBatchSize')
    expect(tooltipContents).toContain('配置Key：realtime-batch-enabled-database-types')

    await dialogOf(w).find('.confirm-cancel').trigger('click')
    await flushPromises()
    expect(dialogOf(w).props('visible')).toBe(false)
    expect(mockedSave).not.toHaveBeenCalled()
    expect(w.find('.summary-dirty-pill').text()).toBe('3 项未保存')
    expect(rowById(w, '003').find('.integer-input').element).toHaveProperty('value', ' 150 ')
  })

  it('跨组改动确认保存仅提交变更的 ID 与规范值，根对象仅 items，成功后重载并保留当前组', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    await selectCategory(w, '性能配置')
    await rowById(w, '003').find('.integer-input').setValue(' 150 ')
    await flushPromises()
    await setCheckbox(w, '004', 'mysql', true)
    await selectCategory(w, '存储配置')
    await setRadio(w, '005', 'PLAIN')

    await clickSaveAll(w)
    await clickConfirm(w)

    expect(mockedSave).toHaveBeenCalledTimes(1)
    const request = mockedSave.mock.calls[0][0]
    expect(Object.keys(request)).toEqual(['items'])
    expect(request).toEqual({
      items: [
        { idServerConfig: '001', configValue: 'false' },
        { idServerConfig: '003', configValue: '150' },
        { idServerConfig: '004', configValue: 'doris,oracle,mysql' },
        { idServerConfig: '005', configValue: 'PLAIN' },
      ],
    })
    for (const item of request.items) {
      expect(Object.keys(item).sort()).toEqual(['configValue', 'idServerConfig'])
    }
    expect(successSpy).toHaveBeenCalledTimes(1)
    expect(successSpy).toHaveBeenCalledWith('保存成功')
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(dialogOf(w).props('visible')).toBe(false)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.category-nav-item.is-active').text()).toContain('存储配置')
    expect(w.find('.footer-status').text()).toBe('暂无未保存的修改')
  })

  it('保存成功后重载若当前组不再存在，回退到首个非空组', async () => {
    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    const reloaded: ServerConfigPageVO = {
      serverId: 'Server001',
      configCount: 2,
      categories: [cat('KAFKA', 'Kafka 配置', 1), cat('STORAGE', '存储配置', 3)],
      items: [
        sampleItems()[0],
        sampleItems()[4],
      ],
    }
    mockedFetch.mockResolvedValueOnce(success(reloaded))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await selectCategory(w, '性能配置')
    await rowById(w, '003').find('.integer-input').setValue('200')
    await flushPromises()
    await clickSaveAll(w)
    await clickConfirm(w)

    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.category-nav-item.is-active').text()).toContain('Kafka 配置')
    expect(w.find('.category-title').text()).toBe('Kafka 配置')
  })

  it('保存前无修改时不打开确认框、不提交', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    const w = await mountPage()

    expect(dialogOf(w).props('visible')).toBe(false)
    await clickSaveAll(w)
    expect(dialogOf(w).props('visible')).toBe(false)
    expect(mockedSave).not.toHaveBeenCalled()
  })

  it('确认时锁定、显示保存中…、防双击与关闭，保存期间编辑被拒绝', async () => {
    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    let resolveSave!: (v: ApiResponse<null>) => void
    mockedSave.mockReturnValue(
      new Promise<ApiResponse<null>>((res) => {
        resolveSave = res
      }),
    )
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    await clickSaveAll(w)

    // 快速重复确认
    const ok = dialogOf(w).find('.confirm-ok')
    await ok.trigger('click')
    await ok.trigger('click')
    await flushPromises()

    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(dialogOf(w).props('saving')).toBe(true)
    expect(dialogOf(w).props('visible')).toBe(true)
    expect(dialogOf(w).find('.confirm-ok').text()).toBe('保存中…')
    expect(dialogOf(w).find('.confirm-ok').attributes('disabled')).toBeDefined()
    expect(dialogOf(w).find('.confirm-cancel').attributes('disabled')).toBeDefined()
    expect(w.find('.save-btn').text()).toBe('保存中…')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.revert-btn').attributes('disabled')).toBeDefined()
    expect(navItems(w)[0].attributes('disabled')).toBeDefined()
    expect(w.findAllComponents({ name: 'ConfigValueEditor' })[0].props('disabled')).toBe(true)

    await dialogOf(w).vm.$emit('update:visible', false)
    await flushPromises()
    expect(dialogOf(w).props('visible')).toBe(true)

    // 保存期间程序化编辑 / 再次确认均不生效
    await w.findAllComponents({ name: 'ConfigValueEditor' })[0].vm.$emit('update:value', 'true')
    await dialogOf(w).find('.confirm-ok').trigger('click')
    await flushPromises()
    expect(mockedSave).toHaveBeenCalledTimes(1)

    resolveSave(okSave())
    await flushPromises()

    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(dialogOf(w).props('visible')).toBe(false)
    expect(w.find('.save-btn').text()).toBe('保存全部')
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
  })

  it('保存业务失败保留编辑与安全原因，不自动重放，可手动再次保存', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    mockedSave.mockResolvedValueOnce(failSave(40226, '配置值不符合要求'))
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    await clickSaveAll(w)
    await clickConfirm(w)

    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(mockedFetch).toHaveBeenCalledTimes(1)
    expect(dialogOf(w).props('visible')).toBe(false)
    expect(w.find('.save-error').text()).toContain('保存失败：配置值不符合要求')
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    expect(rowById(w, '001').find('.switch-text').text()).toBe('已关闭')
    expect(w.find('.save-btn').attributes('disabled')).toBeUndefined()

    // 不自动重放
    await flushPromises()
    expect(mockedSave).toHaveBeenCalledTimes(1)

    mockedSave.mockResolvedValueOnce(okSave())
    await clickSaveAll(w)
    await clickConfirm(w)
    expect(mockedSave).toHaveBeenCalledTimes(2)
    expect(w.find('.save-error').exists()).toBe(false)
  })

  it('保存网络异常保留编辑并展示安全原因', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    mockedSave.mockRejectedValueOnce(new Error('timeout'))
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    await clickSaveAll(w)
    await clickConfirm(w)

    expect(w.find('.save-error').text()).toContain('保存失败：timeout')
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    expect(mockedFetch).toHaveBeenCalledTimes(1)
    expect(mockedSave).toHaveBeenCalledTimes(1)
  })

  it('保存成功但重载网络失败：明确已保存，锁定编辑与重提，仅可重试 GET；重试失败更新消息，恢复后解锁', async () => {
    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    await clickSaveAll(w)

    mockedFetch.mockRejectedValueOnce(new Error('network down'))
    await clickConfirm(w)

    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.save-reload-error').text()).toContain('修改已保存，最新配置加载失败')
    expect(w.find('.save-reload-error').text()).toContain('network down')
    expect(w.find('.page-state').exists()).toBe(false)
    expect(w.find('.save-error').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.revert-btn').attributes('disabled')).toBeDefined()
    expect(navItems(w)[0].attributes('disabled')).toBeDefined()
    expect(w.findAllComponents({ name: 'ConfigValueEditor' })[0].props('disabled')).toBe(true)
    expect(w.find('.save-reload-error .retry-load-btn').exists()).toBe(true)

    // 重试再次失败：更新消息，保持锁定，不重复 POST
    mockedFetch.mockRejectedValueOnce(new Error('network again'))
    await w.find('.save-reload-error .retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(3)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(w.find('.save-reload-error').text()).toContain('network again')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()

    // 重试返回普通失败码仍保持该阻断横幅
    mockedFetch.mockResolvedValueOnce(failure(40210, '中心端尚未注册'))
    await w.find('.save-reload-error .retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(4)
    expect(w.find('.save-reload-error').text()).toContain('中心端尚未注册')
    expect(w.find('.page-state').exists()).toBe(false)

    // 重试成功恢复
    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    await w.find('.save-reload-error .retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(5)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(w.find('.save-reload-error').exists()).toBe(false)
    expect(w.find('.summary-card').exists()).toBe(true)
    expect(w.findAllComponents({ name: 'ConfigValueEditor' })[0].props('disabled')).toBe(false)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
  })
})

describe('003 INTEGER 数值编辑器（SC-RDAC-12/13）', () => {
  it('手输 100/150/399/500 有效、不吸附，失焦不改写，保存规范值', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()
    await selectCategory(w, '性能配置')

    const input = rowById(w, '003').find('.integer-input')
    for (const [typed, expected] of [
      ['100', '100'],
      ['150', '150'],
      ['399', '399'],
      ['500', '500'],
    ] as const) {
      await input.setValue(typed)
      await input.trigger('blur')
      await flushPromises()
      expect((input.element as HTMLInputElement).value).toBe(expected)
      expect(rowById(w, '003').find('.invalid-hint').exists()).toBe(false)
    }
    // 500 与原始值一致，当前等价不修改
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)

    await input.setValue('150')
    await input.trigger('blur')
    await flushPromises()
    expect((input.element as HTMLInputElement).value).toBe('150')
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    await clickSaveAll(w)
    expect(w.findAll('.change-to')).toHaveLength(1)
    expect(w.findAll('.change-to')[0].text()).toBe('150')
    await clickConfirm(w)
    expect(mockedSave.mock.calls[0][0]).toEqual({
      items: [{ idServerConfig: '003', configValue: '150' }],
    })
  })

  it('非法输入保留原文、行内报错并阻止保存，不截断/舍入/自动填 500', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    const w = await mountPage()
    await selectCategory(w, '性能配置')
    const input = rowById(w, '003').find('.integer-input')

    for (const bad of ['99', '501', '10000', '100.5', '1e2', '+100', '-100', '', 'abc']) {
      await input.setValue(bad)
      await input.trigger('blur')
      await flushPromises()
      expect((input.element as HTMLInputElement).value).toBe(bad)
      expect(rowById(w, '003').find('.invalid-hint').exists()).toBe(true)
      expect(rowById(w, '003').find('.invalid-hint').text()).toContain('当前值无效')
      expect(navByName(w, '性能配置').find('.nav-error').exists()).toBe(true)
      expect(w.find('.invalid-locate').text()).toContain('共 1 项配置值无效')
      expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    }

    await input.setValue('399')
    await flushPromises()
    expect(rowById(w, '003').find('.invalid-hint').exists()).toBe(false)
    expect(w.find('.invalid-locate').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeUndefined()
  })

  it('步进 100，边界方向禁用，回到原始值等价撤销修改', async () => {
    const page = samplePage()
    page.items[2] = { ...page.items[2], configValue: '100' }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()
    await selectCategory(w, '性能配置')

    const row = rowById(w, '003')
    const minus = row.find('.integer-step--minus')
    const plus = row.find('.integer-step--plus')
    expect(minus.attributes('disabled')).toBeDefined()
    expect(plus.attributes('disabled')).toBeUndefined()

    await plus.trigger('click')
    await flushPromises()
    expect((rowById(w, '003').find('.integer-input').element as HTMLInputElement).value).toBe('200')
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')

    await minus.trigger('click')
    await flushPromises()
    expect((rowById(w, '003').find('.integer-input').element as HTMLInputElement).value).toBe('100')
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
  })

  it('500 时增加按钮禁用，减少回到 400；非法原值 10000 保留可修且不自动替换', async () => {
    const page = samplePage()
    page.items[2] = { ...page.items[2], configValue: '500' }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()
    await selectCategory(w, '性能配置')

    let row = rowById(w, '003')
    expect(row.find('.integer-step--plus').attributes('disabled')).toBeDefined()
    await row.find('.integer-step--minus').trigger('click')
    await flushPromises()
    expect((rowById(w, '003').find('.integer-input').element as HTMLInputElement).value).toBe('400')

    // 非法原值场景
    const invalidPage = samplePage()
    invalidPage.items[2] = { ...invalidPage.items[2], configValue: '10000' }
    mockedFetch.mockResolvedValue(success(invalidPage))
    const w2 = await mountPage()
    await selectCategory(w2, '性能配置')
    row = rowById(w2, '003')
    expect((row.find('.integer-input').element as HTMLInputElement).value).toBe('10000')
    expect(row.find('.invalid-hint').exists()).toBe(true)
    expect(w2.find('.save-btn').attributes('disabled')).toBeDefined()
    await row.find('.integer-input').setValue('500')
    await flushPromises()
    expect(rowById(w2, '003').find('.invalid-hint').exists()).toBe(false)
    expect(w2.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    expect(w2.find('.save-btn').attributes('disabled')).toBeUndefined()
  })
})

describe('006/007 SWITCH、RADIO 与 008 CHECKBOX（SC-RDAC-14/15/16）', () => {
  it('SWITCH 显示已开启/已关闭，非法布尔显示未确定且保留原值，可修正为任一合法值', async () => {
    const page = samplePage()
    page.items[0] = { ...page.items[0], configValue: 'TRUE' }
    mockedFetch.mockResolvedValue(success(page))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    let row = rowById(w, '001')
    expect(row.find('.switch-text').text()).toBe('未确定')
    expect(row.find('.switch-control').attributes('aria-checked')).toBe('mixed')
    expect(row.find('.invalid-hint').text()).toContain('当前值无效')
    expect(row.find('.row-tag--dirty').exists()).toBe(false)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()

    // 修正为 true
    await row.find('.switch-control').trigger('click')
    await flushPromises()
    row = rowById(w, '001')
    expect(row.find('.switch-text').text()).toBe('已开启')
    expect(row.find('.switch-control').attributes('aria-checked')).toBe('true')
    expect(row.find('.invalid-hint').exists()).toBe(false)
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')

    // 再切到 false 仍合法
    await row.find('.switch-control').trigger('click')
    await flushPromises()
    row = rowById(w, '001')
    expect(row.find('.switch-text').text()).toBe('已关闭')
    expect(row.find('.row-tag--dirty').text()).toBe('已修改')

    await clickSaveAll(w)
    expect(w.findAll('.change-to')[0].text()).toBe('false')
    await clickConfirm(w)
    expect(mockedSave.mock.calls[0][0]).toEqual({
      items: [{ idServerConfig: '001', configValue: 'false' }],
    })
  })

  it('RADIO 按 options 顺序展示全部选项、标签与说明，整卡可点、单选互斥、慎用选中样式', async () => {
    mockedFetch.mockResolvedValue(success(samplePage()))
    const w = await mountPage()
    await selectCategory(w, '存储配置')

    const radioRow = rowById(w, '005')
    expect(radioRow.classes()).toContain('is-card-row')
    expect(radioRow.find('.row-control').classes()).toContain('row-control--full')
    expect(radioRow.findAll('.option-label').map((e) => e.text())).toEqual([
      'NONE',
      'PLAIN',
      'COMPRESS',
    ])
    expect(radioRow.findAll('.option-desc').map((e) => e.text())).toEqual([
      '不存储原始消息',
      '明文存储',
      '压缩存储',
    ])
    expect(radioRow.findAll('.option-tag').map((e) => e.text())).toEqual(['推荐', '慎用'])
    expect(radioRow.findAll('.option-card')[0].classes()).not.toContain('is-selected')
    expect(radioRow.findAll('.option-card')[2].classes()).toContain('is-selected')
    expect(radioRow.findAll('.option-card')[2].classes()).toContain('is-caution-selected')
    expect(radioRow.findAll('.option-tag')[1].classes()).toContain('option-tag--warning')
    expect(radioRow.findAll('.option-tag')[0].classes()).toContain('option-tag--success')
    const names = radioRow
      .findAll('input[type="radio"]')
      .map((i) => i.attributes('name'))
    expect(new Set(names).size).toBe(1)
    expect(radioRow.findAll('input[type="radio"]').filter((i) => (i.element as HTMLInputElement).checked)).toHaveLength(1)

    // 整卡点击（label 包裹原生 input）
    const plainCard = radioRow.findAll('.option-card')[1]
    await plainCard.trigger('click')
    await flushPromises()
    if (!((rowById(w, '005').find('input[value="PLAIN"]').element as HTMLInputElement).checked)) {
      await setRadio(w, '005', 'PLAIN')
    }
    expect(rowById(w, '005').findAll('.option-card')[1].classes()).toContain('is-selected')
    expect(rowById(w, '005').findAll('.option-card')[2].classes()).not.toContain('is-selected')
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')

    // 另一单选行互斥且标签独立
    const deleteRow = rowById(w, '006')
    expect(deleteRow.findAll('.option-label').map((e) => e.text())).toEqual([
      'DELETE',
      'DELETE_FLAG',
    ])
    expect(deleteRow.findAll('.option-card')[0].classes()).toContain('is-selected')
    await setRadio(w, '006', 'DELETE_FLAG')
    expect(rowById(w, '006').findAll('.option-card')[0].classes()).not.toContain('is-selected')
    expect(rowById(w, '006').findAll('.option-card')[1].classes()).toContain('is-selected')
    // 本页两组单选加多选共 8 个选项
    expect(rowById(w, '005').findAll('.option-card')).toHaveLength(3)
    expect(rowById(w, '006').findAll('.option-card')).toHaveLength(2)
  })

  it('008 CHECKBOX 按 options 顺序展示 3 个选项，空值不代选不提示 Doris，可多选并提交固定顺序', async () => {
    const page = samplePage()
    page.items[3] = { ...page.items[3], configValue: '' }
    mockedFetch.mockResolvedValue(success(page))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()
    await selectCategory(w, '性能配置')

    const row = rowById(w, '004')
    expect(row.classes()).toContain('is-card-row')
    expect(row.findAll('.option-label').map((e) => e.text())).toEqual([
      'mysql',
      'doris',
      'oracle',
    ])
    expect(row.findAll('.option-desc').map((e) => e.text())).toEqual([
      'MySQL 数据库',
      'Doris 数据库',
      'Oracle 数据库',
    ])
    expect(row.findAll('input[type="checkbox"]').every((i) => !(i.element as HTMLInputElement).checked)).toBe(true)
    expect(row.find('.invalid-hint').text()).toBe('至少选择一种')
    expect(w.find('.invalid-locate').text()).toContain('共 1 项配置值无效')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()

    await setCheckbox(w, '004', 'oracle', true)
    expect(rowById(w, '004').find('.invalid-hint').exists()).toBe(false)
    await setCheckbox(w, '004', 'mysql', true)
    await setCheckbox(w, '004', 'doris', true)
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')

    await clickSaveAll(w)
    expect(w.findAll('.change-to')[0].text()).toBe('doris,oracle,mysql')
    await clickConfirm(w)
    expect(mockedSave.mock.calls[0][0]).toEqual({
      items: [{ idServerConfig: '004', configValue: 'doris,oracle,mysql' }],
    })
    // 换行后选项数仍为 3（008）+ 3（005）+ 2（006）= 8
    await selectCategory(w, '存储配置')
    expect(rows(w).flatMap((r) => r.findAll('.option-card'))).toHaveLength(5)
    expect(w.findAll('.option-card')).toHaveLength(5)
  })

  it('008 取消最后一项维持选中并就地提示至少选择一种，不提交修改', async () => {
    const page = samplePage()
    page.items[3] = { ...page.items[3], configValue: 'doris' }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()
    await selectCategory(w, '性能配置')

    await setCheckbox(w, '004', 'doris', false)
    const row = rowById(w, '004')
    expect(row.find('.invalid-hint').text()).toBe('至少选择一种')
    const dorisInput = row.find('input[type="checkbox"][value="doris"]')
    expect((dorisInput.element as HTMLInputElement).checked).toBe(true)
    expect(row.findAll('.option-card')[1].classes()).toContain('is-selected')
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()

    // 添加另一项后提示消失
    await setCheckbox(w, '004', 'mysql', true)
    expect(rowById(w, '004').find('.invalid-hint').exists()).toBe(false)
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
  })

  it('008 等价集合不算修改，展示大小写/空格/重复 token 规范化后的选中状态', async () => {
    const page = samplePage()
    page.items[3] = { ...page.items[3], configValue: ' Oracle , DORIS ,doris ' }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()
    await selectCategory(w, '性能配置')

    const row = rowById(w, '004')
    expect((row.find('input[value="doris"]').element as HTMLInputElement).checked).toBe(true)
    expect((row.find('input[value="oracle"]').element as HTMLInputElement).checked).toBe(true)
    expect((row.find('input[value="mysql"]').element as HTMLInputElement).checked).toBe(false)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)

    await setCheckbox(w, '004', 'mysql', true)
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    expect(rowById(w, '004').findAll('.option-card')[0].classes()).toContain('is-selected')

    await setCheckbox(w, '004', 'mysql', false)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
  })

  it('008 未知 token 保留提示与非法状态，补齐已知 token 后规范化移除未知值', async () => {
    const page = samplePage()
    page.items[3] = { ...page.items[3], configValue: 'doris,postgres' }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()
    await selectCategory(w, '性能配置')

    const row = rowById(w, '004')
    expect(row.find('.unknown-tokens').text()).toContain('未知类型：postgres')
    expect(row.find('.invalid-hint').exists()).toBe(true)
    expect((row.find('input[value="doris"]').element as HTMLInputElement).checked).toBe(true)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()

    await setCheckbox(w, '004', 'mysql', true)
    expect(rowById(w, '004').find('.unknown-tokens').exists()).toBe(false)
    expect(rowById(w, '004').find('.invalid-hint').exists()).toBe(false)
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    await clickSaveAll(w)
    expect(w.findAll('.change-to')[0].text()).toBe('doris,mysql')
  })

  it('选项 tagType 仅白名单映射，未知标签类型降级为默认样式', async () => {
    const options: ServerConfigOptionVO[] = [
      { value: 'NONE', label: 'NONE', tag: '未知', tagType: 'evil' },
      { value: 'PLAIN', label: 'PLAIN', tag: '信息', tagType: 'info' },
      { value: 'COMPRESS', label: 'COMPRESS', tag: '危险', tagType: 'danger' },
    ]
    const page = samplePage()
    page.items[4] = { ...page.items[4], controlConfig: { options } }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()
    await selectCategory(w, '存储配置')
    const tags = rowById(w, '005').findAll('.option-tag')
    expect(tags[0].classes()).toContain('option-tag--default')
    expect(tags[1].classes()).toContain('option-tag--info')
    expect(tags[2].classes()).toContain('option-tag--danger')
  })
})

describe('40212 控件定义错误整页阻断（SC-RDAC-18/19/20/21）', () => {
  const initialErrors: ServerConfigLoadErrorVO[] = [
    {
      idServerConfig: '004',
      displayName: 'Kafka 原始消息存储策略',
      reasons: ['JSON 格式错误'],
    },
    {
      idServerConfig: '008',
      displayName: '实时批量写入目标库类型',
      reasons: ['第 2 个选项缺少 label', '第 3 个选项的 value 重复'],
    },
  ]

  it('首次进入即 40212：只显示阻断错误页、全部 ID/名称/逐行原因与唯一重新加载，无摘要分类行底栏弹窗或气泡', async () => {
    mockedFetch.mockResolvedValue(controlInvalid(initialErrors))
    const w = await mountPage()

    expect(w.find('.definition-error-page').exists()).toBe(true)
    expect(w.find('.definition-error-title').text()).toBe('中心端配置加载失败')
    expect(w.find('.definition-error-desc').text()).toBe(
      '请检查 CDC_SERVER_CONFIG 表的 CONTROL_CONFIG 字段，修复后重新加载。',
    )
    const items = w.findAll('.definition-error-item')
    expect(items).toHaveLength(2)
    expect(items[0].text()).toContain('004')
    expect(items[0].text()).toContain('Kafka 原始消息存储策略')
    expect(items[0].findAll('.definition-error-reason').map((r) => r.text())).toEqual([
      'JSON 格式错误',
    ])
    expect(items[1].text()).toContain('008')
    expect(items[1].text()).toContain('实时批量写入目标库类型')
    expect(items[1].findAll('.definition-error-reason').map((r) => r.text())).toEqual([
      '第 2 个选项缺少 label',
      '第 3 个选项的 value 重复',
    ])
    expect(w.find('.definition-saved-notice').exists()).toBe(false)
    expect(w.find('.summary-card').exists()).toBe(false)
    expect(w.find('.category-nav').exists()).toBe(false)
    expect(w.find('.config-row').exists()).toBe(false)
    expect(w.find('.page-footer').exists()).toBe(false)
    expect(w.find('.el-dialog').exists()).toBe(false)
    expect(w.find('.el-message').exists()).toBe(false)
    expect(w.findAll('.definition-error-page button')).toHaveLength(1)
    expect(w.find('.definition-error-page button').text()).toBe('重新加载')
    expect(errorSpy).not.toHaveBeenCalled()
  })

  it('重新加载期间禁用按钮防重复点击；仍失败更新错误清单；修复后恢复页面', async () => {
    mockedFetch.mockResolvedValueOnce(controlInvalid(initialErrors))
    const w = await mountPage()

    let resolveRetry!: (v: ServerConfigFetchResult) => void
    mockedFetch.mockImplementationOnce(
      () =>
        new Promise<ServerConfigFetchResult>((res) => {
          resolveRetry = res
        }),
    )
    const btn = w.find('.definition-error-page .retry-load-btn')
    await btn.trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(btn.attributes('disabled')).toBeDefined()
    await btn.trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(2)

    resolveRetry(
      controlInvalid([
        { idServerConfig: '009', displayName: '新异常项', reasons: ['选项数组为空'] },
      ]),
    )
    await flushPromises()
    expect(w.findAll('.definition-error-item')).toHaveLength(1)
    expect(w.find('.definition-error-item').text()).toContain('009')
    expect(w.find('.definition-error-item').text()).toContain('选项数组为空')
    expect(w.text()).not.toContain('Kafka 原始消息存储策略')
    expect(w.find('.retry-load-btn').attributes('disabled')).toBeUndefined()

    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    await w.find('.retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(3)
    expect(w.find('.definition-error-page').exists()).toBe(false)
    expect(w.find('.summary-card').exists()).toBe(true)
    expect(mockedSave).not.toHaveBeenCalled()
  })

  it('重新加载普通失败展示安全失败原因并保留清单，仍可再次重试', async () => {
    mockedFetch.mockResolvedValueOnce(controlInvalid(initialErrors))
    const w = await mountPage()

    mockedFetch.mockRejectedValueOnce(new Error('timeout'))
    await w.find('.retry-load-btn').trigger('click')
    await flushPromises()
    expect(w.find('.definition-retry-error').text()).toBe('重新加载失败：timeout')
    expect(w.findAll('.definition-error-item')).toHaveLength(2)
    expect(w.find('.retry-load-btn').attributes('disabled')).toBeUndefined()

    mockedFetch.mockResolvedValueOnce(failure(500, '数据库异常'))
    await w.find('.retry-load-btn').trigger('click')
    await flushPromises()
    expect(w.find('.definition-retry-error').text()).toBe('重新加载失败：数据库异常')
    expect(w.findAll('.definition-error-item')).toHaveLength(2)
  })

  it('保存成功后查询返回 40212：保留已保存提示、丢弃旧内容、仅重新 GET，重试中保持提示与清单', async () => {
    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    await clickSaveAll(w)

    mockedFetch.mockResolvedValueOnce(controlInvalid(initialErrors))
    await clickConfirm(w)

    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.definition-error-page').exists()).toBe(true)
    expect(w.find('.definition-saved-notice').text()).toBe('修改已保存，最新配置加载失败。')
    expect(w.findAll('.definition-error-item')).toHaveLength(2)
    expect(w.find('.summary-card').exists()).toBe(false)
    expect(w.find('.PageFooter').exists()).toBe(false)
    expect(w.find('.page-footer').exists()).toBe(false)
    expect(w.find('.config-row').exists()).toBe(false)
    expect(w.find('.el-dialog').exists()).toBe(false)
    expect(w.findAll('.definition-error-page button')).toHaveLength(1)
    expect(w.find('.definition-error-page button').text()).toBe('重新加载')

    // 重试仍返回 40212：更新清单、保留已保存提示、不重复 POST
    mockedFetch.mockResolvedValueOnce(
      controlInvalid([
        { idServerConfig: '010', displayName: '另一项', reasons: ['根类型错误'] },
      ]),
    )
    await w.find('.retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(3)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(w.find('.definition-saved-notice').text()).toBe('修改已保存，最新配置加载失败。')
    expect(w.find('.definition-error-item').text()).toContain('另一项')

    // 重试网络失败保留提示
    mockedFetch.mockRejectedValueOnce(new Error('offline'))
    await w.find('.retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(4)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(w.find('.definition-retry-error').text()).toBe('重新加载失败：offline')
    expect(w.find('.definition-saved-notice').text()).toBe('修改已保存，最新配置加载失败。')

    // 重试成功恢复页面并清除提示
    mockedFetch.mockResolvedValueOnce(success(samplePage()))
    await w.find('.retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(5)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(w.find('.definition-error-page').exists()).toBe(false)
    expect(w.find('.summary-card').exists()).toBe(true)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.text()).not.toContain('修改已保存，最新配置加载失败')
  })
})

describe('非法当前值、跨组定位与修正（SC-RDAC-23）', () => {
  function invalidValuePage(): ServerConfigPageVO {
    const page = samplePage()
    page.items[0] = { ...page.items[0], configValue: 'TRUE' }
    page.items[2] = { ...page.items[2], configValue: '600' }
    page.items[3] = { ...page.items[3], configValue: '' }
    return page
  }

  it('定义合法但当前值非法：保留原文与修正入口，分组标记与全局计数正确，不静默替换', async () => {
    mockedFetch.mockResolvedValue(success(invalidValuePage()))
    const w = await mountPage()

    // 首个组 KAFKA 的非法布尔值可见可修
    const switchRow = rowById(w, '001')
    expect(switchRow.find('.switch-text').text()).toBe('未确定')
    expect(switchRow.find('.invalid-hint').text()).toContain('当前值无效')
    expect(w.find('.summary-meta').text()).toContain('可编辑 6')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.revert-btn').attributes('disabled')).toBeDefined()
    expect(w.findAll('.nav-error')).toHaveLength(2)
    expect(navByName(w, 'Kafka 配置').find('.nav-error').exists()).toBe(true)
    expect(navByName(w, '性能配置').find('.nav-error').exists()).toBe(true)
    expect(navByName(w, '存储配置').find('.nav-error').exists()).toBe(false)
    expect(w.find('.invalid-locate').text()).toContain('共 3 项配置值无效，定位错误')
    expect(w.find('.footer-status').exists()).toBe(false)

    // 切到其他组不丢非法状态
    await selectCategory(w, '存储配置')
    expect(w.find('.invalid-locate').text()).toContain('共 3 项配置值无效，定位错误')
    expect(navByName(w, 'Kafka 配置').find('.nav-error').exists()).toBe(true)

    // 定位：切回首个错误组 KAFKA 并聚焦首个错误控件、滚动
    await w.find('.invalid-locate').trigger('click')
    await flushPromises()
    expect(w.find('.category-title').text()).toBe('Kafka 配置')
    expect(document.activeElement).toBe(rowById(w, '001').find('.switch-control').element)
    expect(scrollIntoViewMock).toHaveBeenCalled()

    // 修正 KAFKA 非法布尔值
    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    expect(rowById(w, '001').find('.switch-text').text()).toBe('已开启')
    expect(rowById(w, '001').find('.invalid-hint').exists()).toBe(false)
    expect(navByName(w, 'Kafka 配置').find('.nav-error').exists()).toBe(false)
    expect(w.find('.invalid-locate').text()).toContain('共 2 项配置值无效，定位错误')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()

    // 再次定位到 PERFORMANCE 首个错误项（快照批次大小）
    await w.find('.invalid-locate').trigger('click')
    await flushPromises()
    expect(w.find('.category-title').text()).toBe('性能配置')
    expect(document.activeElement).toBe(rowById(w, '003').find('.integer-input').element)
    expect((rowById(w, '003').find('.integer-input').element as HTMLInputElement).value).toBe('600')
    expect(rowById(w, '003').find('.invalid-hint').exists()).toBe(true)

    // 修正 003
    await rowById(w, '003').find('.integer-input').setValue('399')
    await flushPromises()
    // 008 仍为空非法：仍不能保存
    expect(w.find('.invalid-locate').text()).toContain('共 1 项配置值无效，定位错误')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()

    // 修正 008 空值：不预选、不默认 Doris；点击 MySQL 后合法
    const checkRow = rowById(w, '004')
    expect(checkRow.find('.invalid-hint').text()).toBe('至少选择一种')
    expect(checkRow.findAll('input[type="checkbox"]').every((i) => !(i.element as HTMLInputElement).checked)).toBe(true)
    expect(checkRow.text()).not.toContain('默认 Doris')
    await setCheckbox(w, '004', 'mysql', true)
    await flushPromises()

    expect(w.find('.invalid-locate').exists()).toBe(false)
    expect(w.findAll('.nav-error')).toHaveLength(0)
    expect(w.find('.footer-status').text()).toBe('有 3 项配置未保存')
    expect(w.find('.save-btn').attributes('disabled')).toBeUndefined()

    mockedSave.mockResolvedValue(okSave())
    await clickSaveAll(w)
    expect(w.findAll('.change-item')).toHaveLength(3)
    await clickConfirm(w)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(mockedSave.mock.calls[0][0]).toEqual({
      items: [
        { idServerConfig: '001', configValue: 'true' },
        { idServerConfig: '003', configValue: '399' },
        { idServerConfig: '004', configValue: 'mysql' },
      ],
    })
  })

  it('非法值未修完且无其他改动时定位到当前组错误控件，不产生脏值', async () => {
    const page = samplePage()
    page.items[2] = { ...page.items[2], configValue: '99' }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()
    await selectCategory(w, '存储配置')
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.invalid-locate').text()).toContain('共 1 项配置值无效，定位错误')

    await w.find('.invalid-locate').trigger('click')
    await flushPromises()
    expect(w.find('.category-title').text()).toBe('性能配置')
    expect(document.activeElement).toBe(rowById(w, '003').find('.integer-input').element)
    expect((rowById(w, '003').find('.integer-input').element as HTMLInputElement).value).toBe('99')
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
  })
})

describe('R1 P01 非法当前值原文回显与修正（SC-RDAC-23 补充）', () => {
  function invalidEchoPage(): ServerConfigPageVO {
    const items: ServerConfigItemVO[] = [
      cfg({
        idServerConfig: '001',
        configKey: 'auto-create-table',
        configName: '非法布尔',
        configValue: 'TRUE',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 1,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: '002',
        configKey: 'raw-message-storage-strategy',
        configName: '非法单选',
        configValue: 'ZIP',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 2,
        controlType: 'RADIO',
        controlConfig: { options: storageOptions },
      }),
      cfg({
        idServerConfig: '003',
        configKey: 'realtime-batch-enabled-database-types',
        configName: '多选大小写与未知值',
        configValue: 'DORIS,Postgres',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 3,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
      cfg({
        idServerConfig: '004',
        configKey: 'realtime-batch-enabled-database-types',
        configName: '多选空 token',
        configValue: 'doris,,mysql',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 4,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
      cfg({
        idServerConfig: '005',
        configKey: 'realtime-batch-enabled-database-types',
        configName: '多选末尾逗号',
        configValue: 'doris,oracle,',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 5,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
      cfg({
        idServerConfig: '006',
        configKey: 'realtime-batch-enabled-database-types',
        configName: '多选空值',
        configValue: '',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 6,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
      cfg({
        idServerConfig: '007',
        configKey: 'realtime-batch-enabled-database-types',
        configName: '多选纯空白',
        configValue: '   ',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 7,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
      cfg({
        idServerConfig: '008',
        configKey: 'realtime-batch-enabled-database-types',
        configName: '多选 HTML 字样',
        configValue: '<b>x</b>',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 8,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
      cfg({
        idServerConfig: '009',
        configKey: 'auto-create-table',
        configName: '布尔长文本',
        configValue: 'x'.repeat(120),
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 9,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: '010',
        configKey: 'tableRowDeleteStrategy',
        configName: '存储合法项',
        configValue: 'DELETE',
        editable: true,
        categoryId: 'STORAGE',
        sortNo: 1,
        controlType: 'RADIO',
        controlConfig: { options: deleteOptions },
      }),
    ]
    return {
      serverId: 'Server001',
      configCount: items.length,
      categories: [cat('KAFKA', 'Kafka 配置', 1), cat('STORAGE', '存储配置', 2)],
      items,
    }
  }

  it('非法原值按原始字符串展示且不改写，空值/纯空白/空 token/HTML/长文本可辨识，不产生脏值', async () => {
    mockedFetch.mockResolvedValue(success(invalidEchoPage()))
    const w = await mountPage()

    expect(mockedFetch).toHaveBeenCalledTimes(1)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
    expect(w.find('.revert-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.invalid-locate').text()).toContain('共 9 项配置值无效')

    const raw001 = rowById(w, '001')
    expect(raw001.find('.switch-text').text()).toBe('未确定')
    expect(raw001.find('.switch-control').attributes('aria-checked')).toBe('mixed')
    expect(raw001.find('.invalid-hint').text()).toContain('当前值无效')
    expect(raw001.find('.invalid-raw-value').text()).toBe('TRUE')

    const raw002 = rowById(w, '002')
    expect(raw002.findAll('.option-card.is-selected')).toHaveLength(0)
    expect(raw002.find('.invalid-hint').exists()).toBe(true)
    expect(raw002.find('.invalid-raw-value').text()).toBe('ZIP')

    const raw003 = rowById(w, '003')
    expect(raw003.find('.unknown-tokens').text()).toContain('未知类型：postgres')
    expect((raw003.find('input[value="doris"]').element as HTMLInputElement).checked).toBe(true)
    expect(raw003.find('.invalid-raw-value').text()).toBe('DORIS,Postgres')

    const raw004 = rowById(w, '004')
    expect((raw004.find('input[value="doris"]').element as HTMLInputElement).checked).toBe(true)
    expect((raw004.find('input[value="mysql"]').element as HTMLInputElement).checked).toBe(true)
    expect(raw004.find('.unknown-tokens').exists()).toBe(false)
    expect(raw004.find('.invalid-raw-value').text()).toBe('doris,,mysql')

    const raw005 = rowById(w, '005')
    expect((raw005.find('input[value="doris"]').element as HTMLInputElement).checked).toBe(true)
    expect((raw005.find('input[value="oracle"]').element as HTMLInputElement).checked).toBe(true)
    expect(raw005.find('.invalid-raw-value').text()).toBe('doris,oracle,')

    const raw006 = rowById(w, '006')
    expect(raw006.find('.invalid-hint').text()).toBe('至少选择一种')
    expect(raw006.find('.invalid-raw-value').classes()).toContain('is-empty')
    expect(raw006.find('.invalid-raw-value').text()).toBe('（空值）')
    expect(
      raw006
        .findAll('input[type="checkbox"]')
        .every((i) => !(i.element as HTMLInputElement).checked),
    ).toBe(true)

    const raw007 = rowById(w, '007')
    expect(raw007.find('.invalid-raw-value').classes()).not.toContain('is-empty')
    expect(raw007.find('.invalid-raw-value').element.textContent).toBe('   ')
    expect(raw007.find('.invalid-raw-note').text()).toBe('（纯空白字符）')

    const raw008 = rowById(w, '008')
    expect(raw008.find('.invalid-raw-value b').exists()).toBe(false)
    expect(raw008.find('.invalid-raw-value').element.textContent).toBe('<b>x</b>')

    const raw009 = rowById(w, '009')
    expect(raw009.find('.invalid-raw-value').text()).toBe('x'.repeat(120))

    // 切换分类不产生修改，返回后原文与非法状态保持不变
    await selectCategory(w, '存储配置')
    expect(w.find('.invalid-raw').exists()).toBe(false)
    await selectCategory(w, 'Kafka 配置')
    expect(rowById(w, '001').find('.switch-text').text()).toBe('未确定')
    expect(rowById(w, '003').find('.invalid-raw-value').text()).toBe('DORIS,Postgres')
    expect(rowById(w, '004').find('.invalid-raw-value').text()).toBe('doris,,mysql')
    expect(rowById(w, '005').find('.invalid-raw-value').text()).toBe('doris,oracle,')
    expect(rowById(w, '006').find('.invalid-raw-value').text()).toBe('（空值）')
    expect(rowById(w, '007').find('.invalid-raw-value').element.textContent).toBe('   ')
    expect(rowById(w, '008').find('.invalid-raw-value').element.textContent).toBe('<b>x</b>')
    expect(rowById(w, '009').find('.invalid-raw-value').text()).toBe('x'.repeat(120))
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
    expect(w.find('.invalid-locate').text()).toContain('共 9 项配置值无效')
  })

  it('仅在用户主动修正后更新值与错误计数；确认框核对原值与规范新值；撤销恢复非法原值与错误', async () => {
    const page = samplePage()
    page.items[0] = { ...page.items[0], configValue: 'TRUE' }
    page.items[3] = { ...page.items[3], configValue: 'DORIS,Postgres' }
    mockedFetch.mockResolvedValue(success(page))
    const w = await mountPage()

    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.invalid-locate').text()).toContain('共 2 项配置值无效')
    expect(rowById(w, '001').find('.invalid-raw-value').text()).toBe('TRUE')
    expect(rowById(w, '001').find('.switch-text').text()).toBe('未确定')

    await rowById(w, '001').find('.switch-control').trigger('click')
    await flushPromises()
    expect(rowById(w, '001').find('.switch-text').text()).toBe('已开启')
    expect(rowById(w, '001').find('.invalid-raw').exists()).toBe(false)
    expect(rowById(w, '001').find('.invalid-hint').exists()).toBe(false)
    expect(rowById(w, '001').find('.row-tag--dirty').exists()).toBe(true)
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    expect(w.find('.invalid-locate').text()).toContain('共 1 项配置值无效')

    await selectCategory(w, '性能配置')
    expect(rowById(w, '004').find('.invalid-raw-value').text()).toBe('DORIS,Postgres')
    await setCheckbox(w, '004', 'mysql', true)
    expect(rowById(w, '004').find('.invalid-raw').exists()).toBe(false)
    expect(rowById(w, '004').find('.invalid-hint').exists()).toBe(false)
    expect(rowById(w, '004').find('.unknown-tokens').exists()).toBe(false)
    expect(w.find('.invalid-locate').exists()).toBe(false)
    expect(w.find('.summary-dirty-pill').text()).toBe('2 项未保存')
    expect(w.find('.save-btn').attributes('disabled')).toBeUndefined()

    await clickSaveAll(w)
    expect(dialogOf(w).props('visible')).toBe(true)
    const changes = w.findAll('.change-item')
    expect(changes).toHaveLength(2)
    expect(changes[0].find('.change-name').text()).toBe('自动建表')
    expect(changes[0].find('.change-from').text()).toBe('TRUE')
    expect(changes[0].find('.change-to').text()).toBe('true')
    expect(changes[1].find('.change-name').text()).toBe('实时批量写入目标库类型')
    expect(changes[1].find('.change-from').text()).toBe('DORIS,Postgres')
    expect(changes[1].find('.change-to').text()).toBe('doris,mysql')
    await dialogOf(w).find('.confirm-cancel').trigger('click')
    await flushPromises()
    expect(mockedSave).not.toHaveBeenCalled()

    await w.find('.revert-btn').trigger('click')
    await flushPromises()
    expect(rowById(w, '004').find('.invalid-raw-value').text()).toBe('DORIS,Postgres')
    expect(rowById(w, '004').find('.invalid-hint').exists()).toBe(true)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.invalid-locate').text()).toContain('共 2 项配置值无效')
    await selectCategory(w, 'Kafka 配置')
    expect(rowById(w, '001').find('.switch-text').text()).toBe('未确定')
    expect(rowById(w, '001').find('.invalid-raw-value').text()).toBe('TRUE')
    expect(rowById(w, '001').find('.row-tag--dirty').exists()).toBe(false)
  })
})

describe('R1 P02 保存上限按全页实际变更计算（SC-API-041）', () => {
  function bulkEditablePage(): ServerConfigPageVO {
    const items: ServerConfigItemVO[] = []
    for (let i = 1; i <= 101; i += 1) {
      const id = `A-${String(i).padStart(3, '0')}`
      items.push(
        cfg({
          idServerConfig: id,
          configKey: 'auto-create-table',
          configName: `A 开关 ${i}`,
          configValue: 'false',
          editable: true,
          categoryId: 'KAFKA',
          sortNo: i,
          controlType: 'SWITCH',
        }),
      )
    }
    for (let i = 1; i <= 99; i += 1) {
      const id = `P-${String(i).padStart(3, '0')}`
      items.push(
        cfg({
          idServerConfig: id,
          configKey: 'auto-create-table',
          configName: `P 开关 ${i}`,
          configValue: 'false',
          editable: true,
          categoryId: 'PERFORMANCE',
          sortNo: i,
          controlType: 'SWITCH',
        }),
      )
    }
    items.push(
      cfg({
        idServerConfig: 'P-100',
        configKey: 'snapshotBatchSize',
        configName: 'P 批次大小',
        configValue: '500',
        editable: true,
        categoryId: 'PERFORMANCE',
        sortNo: 100,
        controlType: 'INTEGER',
      }),
    )
    return {
      serverId: 'Server001',
      configCount: items.length,
      categories: [cat('KAFKA', 'Kafka 配置', 1), cat('PERFORMANCE', '性能配置', 2)],
      items,
    }
  }

  it('跨组 201 项可编辑记录中 200 项实际变更允许确认，恰好一次 POST 且每项仅含主键与规范值', async () => {
    mockedFetch.mockResolvedValue(success(bulkEditablePage()))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await toggleSwitches(w, 100)
    await selectCategory(w, '性能配置')
    await toggleSwitches(w)
    await rowById(w, 'P-100').find('.integer-input').setValue(' 150 ')
    await flushPromises()

    expect(w.find('.summary-dirty-pill').text()).toBe('200 项未保存')
    expect(w.find('.save-limit-warning').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeUndefined()

    await clickSaveAll(w)
    expect(dialogOf(w).props('visible')).toBe(true)
    expect(w.findAll('.change-item')).toHaveLength(200)
    await clickConfirm(w)

    expect(mockedSave).toHaveBeenCalledTimes(1)
    const request = mockedSave.mock.calls[0][0]
    expect(Object.keys(request)).toEqual(['items'])
    expect(request.items).toHaveLength(200)
    const ids = request.items.map((item) => item.idServerConfig)
    expect(new Set(ids).size).toBe(200)
    expect(ids).not.toContain('A-101')
    for (const item of request.items) {
      expect(Object.keys(item).sort()).toEqual(['configValue', 'idServerConfig'])
    }
    expect(request.items.find((item) => item.idServerConfig === 'P-100')).toEqual({
      idServerConfig: 'P-100',
      configValue: '150',
    })
    expect(
      request.items
        .filter((item) => item.idServerConfig !== 'P-100')
        .every((item) => item.configValue === 'true'),
    ).toBe(true)
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
  }, 20000)

  it('201 项实际变更明确提示当前数、上限与减少修改；不打开确认不提交；切换编辑可用，恢复一项后可提交', async () => {
    mockedFetch.mockResolvedValue(success(bulkEditablePage()))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await toggleSwitches(w)
    await selectCategory(w, '性能配置')
    await toggleSwitches(w)
    await rowById(w, 'P-100').find('.integer-input').setValue(' 150 ')
    await flushPromises()

    const warning = w.find('.save-limit-warning')
    expect(warning.exists()).toBe(true)
    expect(warning.text()).toContain('201')
    expect(warning.text()).toContain('200')
    expect(warning.text()).toContain('减少修改')
    expect(w.find('.summary-dirty-pill').text()).toBe('201 项未保存')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(w.find('.revert-btn').attributes('disabled')).toBeUndefined()
    expect(w.findAllComponents({ name: 'ConfigValueEditor' })[0].props('disabled')).toBe(false)

    const saveEl = w.find('.save-btn').element as HTMLButtonElement
    saveEl.click()
    await flushPromises()
    expect(dialogOf(w).props('visible')).toBe(false)
    await dialogOf(w).vm.$emit('confirm')
    await flushPromises()
    expect(mockedSave).not.toHaveBeenCalled()
    expect(w.find('.save-btn').text()).toBe('保存全部')

    await selectCategory(w, 'Kafka 配置')
    expect(w.find('.category-title').text()).toBe('Kafka 配置')
    expect(w.find('.save-limit-warning').exists()).toBe(true)
    await selectCategory(w, '性能配置')
    expect(w.find('.category-title').text()).toBe('性能配置')

    await rowById(w, 'P-001').find('.switch-control').trigger('click')
    await flushPromises()
    expect(w.find('.save-limit-warning').exists()).toBe(false)
    expect(w.find('.summary-dirty-pill').text()).toBe('200 项未保存')
    expect(w.find('.save-btn').attributes('disabled')).toBeUndefined()

    await clickSaveAll(w)
    expect(dialogOf(w).props('visible')).toBe(true)
    await clickConfirm(w)

    expect(mockedSave).toHaveBeenCalledTimes(1)
    const request = mockedSave.mock.calls[0][0]
    expect(request.items).toHaveLength(200)
    const ids = request.items.map((item) => item.idServerConfig)
    expect(new Set(ids).size).toBe(200)
    expect(ids).not.toContain('P-001')
    expect(ids).toContain('A-101')
    expect(request.items.find((item) => item.idServerConfig === 'P-100')).toEqual({
      idServerConfig: 'P-100',
      configValue: '150',
    })
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
  }, 20000)

  it('上限只按实际变更计算：总行数 205 含只读、未改与规范等价项时仍允许提交 3 项', async () => {
    const items: ServerConfigItemVO[] = [
      cfg({
        idServerConfig: 'D-1',
        configKey: 'auto-create-table',
        configName: '变更一',
        configValue: 'false',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 1,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: 'D-2',
        configKey: 'auto-create-table',
        configName: '变更二',
        configValue: 'false',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 2,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: 'D-3',
        configKey: 'auto-create-table',
        configName: '变更三',
        configValue: 'false',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 3,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: 'I-1',
        configKey: 'snapshotBatchSize',
        configName: '规范等价整数',
        configValue: '150',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 4,
        controlType: 'INTEGER',
      }),
      cfg({
        idServerConfig: 'C-1',
        configKey: 'realtime-batch-enabled-database-types',
        configName: '规范等价多选',
        configValue: 'mysql,doris',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 5,
        controlType: 'CHECKBOX',
        controlConfig: { options: dbOptions },
      }),
    ]
    for (let i = 1; i <= 200; i += 1) {
      items.push(
        cfg({
          idServerConfig: `R-${String(i).padStart(3, '0')}`,
          configKey: 'monitor-metric-topic-name',
          configName: `只读 ${i}`,
          configValue: `read-${i}`,
          editable: false,
          categoryId: 'KAFKA',
          sortNo: 100 + i,
          controlType: 'TEXT',
        }),
      )
    }
    mockedFetch.mockResolvedValue(success(singleGroupPage(items)))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await toggleSwitches(w)
    await rowById(w, 'I-1').find('.integer-input').setValue(' 150 ')
    await flushPromises()
    expect(w.find('.summary-dirty-pill').text()).toBe('3 项未保存')
    expect(rowById(w, 'I-1').classes()).not.toContain('is-dirty')
    expect(rowById(w, 'I-1').find('.invalid-hint').exists()).toBe(false)

    await setCheckbox(w, 'C-1', 'mysql', false)
    expect(w.find('.summary-dirty-pill').text()).toBe('4 项未保存')
    await setCheckbox(w, 'C-1', 'mysql', true)
    expect(w.find('.summary-dirty-pill').text()).toBe('3 项未保存')
    expect(rowById(w, 'C-1').classes()).not.toContain('is-dirty')

    expect(w.find('.summary-meta').text()).toContain('共 205 项')
    expect(w.find('.save-limit-warning').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeUndefined()

    await clickSaveAll(w)
    expect(w.findAll('.change-item')).toHaveLength(3)
    await clickConfirm(w)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(mockedSave.mock.calls[0][0].items).toEqual([
      { idServerConfig: 'D-1', configValue: 'true' },
      { idServerConfig: 'D-2', configValue: 'true' },
      { idServerConfig: 'D-3', configValue: 'true' },
    ])
  }, 20000)
})

describe('R1 P03 主键按普通字符串处理（响应式 Map）', () => {
  function specialKeyPage(): ServerConfigPageVO {
    const items: ServerConfigItemVO[] = [
      cfg({
        idServerConfig: 'constructor',
        configKey: 'auto-create-table',
        configName: '主键 constructor',
        configValue: 'false',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 1,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: 'toString',
        configKey: 'auto-create-table',
        configName: '主键 toString',
        configValue: 'true',
        editable: true,
        categoryId: 'KAFKA',
        sortNo: 2,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: '__proto__',
        configKey: 'snapshotBatchSize',
        configName: '主键 __proto__',
        configValue: '300',
        editable: true,
        categoryId: 'STORAGE',
        sortNo: 1,
        controlType: 'INTEGER',
      }),
      cfg({
        idServerConfig: '007',
        configKey: 'auto-expand-column-length',
        configName: '前导零 007',
        configValue: 'false',
        editable: true,
        categoryId: 'STORAGE',
        sortNo: 2,
        controlType: 'SWITCH',
      }),
      cfg({
        idServerConfig: '7',
        configKey: 'auto-expand-column-length',
        configName: '普通 7',
        configValue: 'false',
        editable: true,
        categoryId: 'STORAGE',
        sortNo: 3,
        controlType: 'SWITCH',
      }),
    ]
    return {
      serverId: 'Server001',
      configCount: items.length,
      categories: [cat('KAFKA', 'A 组', 1), cat('STORAGE', 'B 组', 2)],
      items,
    }
  }

  it('特殊主键、前导零与重复 Key 混合：首次加载无脏无异常，跨分类独立编辑、清空输入、恢复单项、错误定位及撤销全部', async () => {
    mockedFetch.mockResolvedValue(success(specialKeyPage()))
    const w = await mountPage()

    expect(mockedFetch).toHaveBeenCalledTimes(1)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
    expect(w.find('.invalid-locate').exists()).toBe(false)
    expect(w.find('.summary-meta').text()).toContain('共 5 项')
    expect(rows(w).map((r) => r.attributes('data-row-id'))).toEqual([
      'constructor',
      'toString',
    ])
    expect(rowById(w, 'constructor').find('.switch-text').text()).toBe('已关闭')
    expect(rowById(w, 'toString').find('.switch-text').text()).toBe('已开启')

    await rowById(w, 'constructor').find('.switch-control').trigger('click')
    await flushPromises()
    expect(w.find('.summary-dirty-pill').text()).toBe('1 项未保存')
    expect(rowById(w, 'toString').find('.switch-text').text()).toBe('已开启')
    expect(rowById(w, 'toString').classes()).not.toContain('is-dirty')
    await rowById(w, 'constructor').find('.switch-control').trigger('click')
    await flushPromises()
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(rowById(w, 'constructor').find('.switch-text').text()).toBe('已关闭')
    expect(rowById(w, 'constructor').classes()).not.toContain('is-dirty')

    await rowById(w, 'constructor').find('.switch-control').trigger('click')
    await flushPromises()
    await rowById(w, 'toString').find('.switch-control').trigger('click')
    await flushPromises()
    expect(w.find('.summary-dirty-pill').text()).toBe('2 项未保存')

    await selectCategory(w, 'B 组')
    expect(rows(w).map((r) => r.attributes('data-row-id'))).toEqual([
      '__proto__',
      '007',
      '7',
    ])
    expect(
      (rowById(w, '__proto__').find('.integer-input').element as HTMLInputElement).value,
    ).toBe('300')
    expect(rowById(w, '007').find('.switch-text').text()).toBe('已关闭')
    expect(rowById(w, '7').find('.switch-text').text()).toBe('已关闭')
    expect(navByName(w, 'A 组').find('.nav-dirty').text()).toBe('2 项未保存')

    await rowById(w, '__proto__').find('.integer-input').setValue('')
    await flushPromises()
    expect(
      (rowById(w, '__proto__').find('.integer-input').element as HTMLInputElement).value,
    ).toBe('')
    expect(rowById(w, '__proto__').find('.invalid-hint').exists()).toBe(true)
    expect(rowById(w, '__proto__').classes()).toContain('is-dirty')
    expect(w.find('.summary-dirty-pill').text()).toBe('3 项未保存')

    await selectCategory(w, 'A 组')
    expect(w.find('.invalid-locate').text()).toContain('共 1 项配置值无效')
    await w.find('.invalid-locate').trigger('click')
    await flushPromises()
    expect(w.find('.category-title').text()).toBe('B 组')
    expect(document.activeElement).toBe(
      rowById(w, '__proto__').find('.integer-input').element,
    )
    expect(scrollIntoViewMock).toHaveBeenCalled()

    await rowById(w, '__proto__').find('.integer-input').setValue('300')
    await flushPromises()
    expect(rowById(w, '__proto__').find('.invalid-hint').exists()).toBe(false)
    expect(rowById(w, '__proto__').classes()).not.toContain('is-dirty')
    expect(w.find('.summary-dirty-pill').text()).toBe('2 项未保存')
    expect(w.find('.invalid-locate').exists()).toBe(false)

    await rowById(w, '007').find('.switch-control').trigger('click')
    await flushPromises()
    expect(rowById(w, '007').find('.switch-text').text()).toBe('已开启')
    expect(rowById(w, '7').find('.switch-text').text()).toBe('已关闭')
    expect(rowById(w, '7').classes()).not.toContain('is-dirty')
    expect(navByName(w, 'A 组').find('.nav-dirty').text()).toBe('2 项未保存')
    expect(navByName(w, 'B 组').find('.nav-dirty').text()).toBe('1 项未保存')
    expect(w.find('.summary-dirty-pill').text()).toBe('3 项未保存')

    await w.find('.revert-btn').trigger('click')
    await flushPromises()
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
    expect(rowById(w, '007').find('.switch-text').text()).toBe('已关闭')
    expect(rowById(w, '7').find('.switch-text').text()).toBe('已关闭')
    await selectCategory(w, 'A 组')
    expect(rowById(w, 'constructor').find('.switch-text').text()).toBe('已关闭')
    expect(rowById(w, 'toString').find('.switch-text').text()).toBe('已开启')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
  })

  it('确认明细与 POST 使用同一字符串主键原样返回，保存重载后清除旧编辑且不残留空格编辑', async () => {
    const initial = specialKeyPage()
    const reloaded: ServerConfigPageVO = {
      ...initial,
      items: initial.items.map((item) => {
        if (item.idServerConfig === 'constructor') {
          return { ...item, configValue: 'true' }
        }
        if (item.idServerConfig === '__proto__') {
          return { ...item, configValue: '150' }
        }
        if (item.idServerConfig === '007') {
          return { ...item, configValue: 'true' }
        }
        return item
      }),
    }
    mockedFetch.mockResolvedValueOnce(success(initial))
    mockedFetch.mockResolvedValueOnce(success(reloaded))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await rowById(w, 'constructor').find('.switch-control').trigger('click')
    await flushPromises()
    await selectCategory(w, 'B 组')
    await rowById(w, '__proto__').find('.integer-input').setValue(' 150 ')
    await flushPromises()
    await rowById(w, '007').find('.switch-control').trigger('click')
    await flushPromises()

    expect(w.find('.summary-dirty-pill').text()).toBe('3 项未保存')
    await clickSaveAll(w)
    const changes = w.findAll('.change-item')
    expect(changes).toHaveLength(3)
    expect(changes.map((c) => c.find('.change-name').text())).toEqual([
      '主键 constructor',
      '主键 __proto__',
      '前导零 007',
    ])
    expect(changes.map((c) => c.find('.change-from').text())).toEqual([
      'false',
      '300',
      'false',
    ])
    expect(changes.map((c) => c.find('.change-to').text())).toEqual([
      'true',
      '150',
      'true',
    ])

    await clickConfirm(w)
    expect(mockedSave).toHaveBeenCalledTimes(1)
    const request = mockedSave.mock.calls[0][0]
    expect(Object.keys(request)).toEqual(['items'])
    expect(request).toEqual({
      items: [
        { idServerConfig: 'constructor', configValue: 'true' },
        { idServerConfig: '__proto__', configValue: '150' },
        { idServerConfig: '007', configValue: 'true' },
      ],
    })
    for (const item of request.items) {
      expect(Object.keys(item).sort()).toEqual(['configValue', 'idServerConfig'])
    }

    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
    expect(
      (rowById(w, '__proto__').find('.integer-input').element as HTMLInputElement).value,
    ).toBe('150')
    expect(rowById(w, '007').find('.switch-text').text()).toBe('已开启')
    expect(rowById(w, '7').find('.switch-text').text()).toBe('已关闭')
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
    await selectCategory(w, 'A 组')
    expect(rowById(w, 'constructor').find('.switch-text').text()).toBe('已开启')
    expect(rowById(w, 'toString').find('.switch-text').text()).toBe('已开启')
    expect(w.findAll('.row-tag--dirty')).toHaveLength(0)
  })

  it('保存后重载返回 40212 时整页阻断并清空旧编辑，重试恢复正常页无残留', async () => {
    const initial = specialKeyPage()
    const reloaded: ServerConfigPageVO = {
      ...initial,
      items: initial.items.map((item) =>
        item.idServerConfig === 'constructor'
          ? { ...item, configValue: 'true' }
          : item,
      ),
    }
    mockedFetch.mockResolvedValueOnce(success(initial))
    mockedSave.mockResolvedValue(okSave())
    const w = await mountPage()

    await rowById(w, 'constructor').find('.switch-control').trigger('click')
    await flushPromises()
    await clickSaveAll(w)

    mockedFetch.mockResolvedValueOnce(
      controlInvalid([
        {
          idServerConfig: 'constructor',
          displayName: '主键 constructor',
          reasons: ['控件定义异常'],
        },
      ]),
    )
    await clickConfirm(w)

    expect(mockedSave).toHaveBeenCalledTimes(1)
    expect(mockedFetch).toHaveBeenCalledTimes(2)
    expect(w.find('.definition-error-page').exists()).toBe(true)
    expect(w.find('.summary-card').exists()).toBe(false)
    expect(w.find('.config-row').exists()).toBe(false)
    expect(w.find('.save-limit-warning').exists()).toBe(false)
    expect(w.findAll('.definition-error-item')).toHaveLength(1)
    expect(w.find('.definition-error-item').text()).toContain('constructor')
    expect(w.find('.definition-saved-notice').text()).toBe('修改已保存，最新配置加载失败。')

    mockedFetch.mockResolvedValueOnce(success(reloaded))
    await w.find('.retry-load-btn').trigger('click')
    await flushPromises()
    expect(mockedFetch).toHaveBeenCalledTimes(3)
    expect(w.find('.definition-error-page').exists()).toBe(false)
    expect(w.find('.summary-card').exists()).toBe(true)
    expect(w.find('.summary-dirty-pill').exists()).toBe(false)
    expect(rowById(w, 'constructor').find('.switch-text').text()).toBe('已开启')
    expect(w.find('.save-btn').attributes('disabled')).toBeDefined()
  })
})

describe('样式结构与安全静态约束', () => {
  const pageSrc = readFileSync(
    resolve(process.cwd(), 'src/views/server-config/ServerConfigPage.vue'),
    'utf8',
  )
  const editorSrc = readFileSync(
    resolve(process.cwd(), 'src/views/server-config/ConfigValueEditor.vue'),
    'utf8',
  )
  const dialogSrc = readFileSync(
    resolve(process.cwd(), 'src/views/server-config/SaveConfirmDialog.vue'),
    'utf8',
  )

  it('页面与子组件不包含 v-html 或动态 style 绑定', () => {
    for (const src of [pageSrc, editorSrc, dialogSrc]) {
      expect(src).not.toMatch(/v-html/)
      expect(src).not.toMatch(/:style\b/)
      expect(src).not.toMatch(/v-bind:style/)
    }
  })

  it('页面实现批准的关键布局与视觉 token，吸底栏不使用 fixed 或视口 left:0', () => {
    expect(pageSrc).toMatch(/container-type:\s*inline-size/)
    expect(pageSrc).toMatch(/container-name:\s*server-config/)
    expect(pageSrc).toMatch(/grid-template-columns:\s*240px minmax\(0, 1fr\)/)
    expect(pageSrc).toMatch(/\.category-nav\s*\{[^}]*position:\s*sticky;[^}]*top:\s*16px;/s)
    expect(pageSrc).toMatch(/background:\s*#e6ecf3/)
    expect(pageSrc).toMatch(/width:\s*4px/)
    expect(pageSrc).toMatch(/padding:\s*18px 24px/)
    expect(pageSrc).toMatch(/border-bottom:\s*1px solid #f1f5f9/)
    expect(pageSrc).toMatch(/background:\s*#f0f7ff/)
    expect(pageSrc).toMatch(/inset 3px 0 0 #2563eb/)
    expect(pageSrc).toMatch(/min-height:\s*60px/)
    expect(pageSrc).toMatch(/padding:\s*12px 24px/)
    expect(pageSrc).toMatch(/@container server-config \(max-width:\s*960px\)/)
    expect(pageSrc).toMatch(/@container server-config \(max-width:\s*640px\)/)
    expect(pageSrc).toMatch(/--cat-bg:\s*#eff6ff/)
    expect(pageSrc).toMatch(/--cat-bg:\s*#fffbeb/)
    expect(pageSrc).toMatch(/--cat-bg:\s*#eef2ff/)
    expect(pageSrc).toMatch(/--cat-bg:\s*#ecfdf5/)
    expect(pageSrc).toMatch(/--cat-bg:\s*#f1f5f9/)
    expect(pageSrc).toMatch(/--cat-stripe:\s*#2563eb/)
    expect(pageSrc).toMatch(/--cat-stripe:\s*#d97706/)
    expect(pageSrc).toMatch(/--cat-stripe:\s*#4f46e5/)
    expect(pageSrc).toMatch(/--cat-stripe:\s*#059669/)
    expect(pageSrc).toMatch(/--cat-stripe:\s*#64748b/)

    const footerBlock = pageSrc.match(/\.page-footer\s*\{[^}]*\}/s)?.[0] ?? ''
    expect(footerBlock).toMatch(/position:\s*sticky/)
    expect(footerBlock).toMatch(/bottom:\s*0/)
    expect(footerBlock).not.toMatch(/position:\s*fixed/)
    expect(footerBlock).not.toMatch(/left:\s*0/)
    expect(pageSrc).not.toMatch(/position:\s*fixed/)
  })

  it('编辑器实现选项两列/三列、焦点可见、选中与慎用配色及最窄屏单列', () => {
    expect(editorSrc).toMatch(/\.option-grid--two\s*\{[^}]*repeat\(2, minmax\(0, 1fr\)\)/s)
    expect(editorSrc).toMatch(/\.option-grid--three\s*\{[^}]*repeat\(3, minmax\(0, 1fr\)\)/s)
    expect(editorSrc).toMatch(/\.option-card\.is-selected\s*\{[^}]*border-color:\s*#2563eb;[^}]*background:\s*#eff6ff;/s)
    expect(editorSrc).toMatch(/\.option-card\.is-selected\.is-caution-selected\s*\{[^}]*border-color:\s*#d97706;[^}]*background:\s*#fffbeb;/s)
    expect(editorSrc).toMatch(/\.option-card:focus-within/)
    expect(editorSrc).toMatch(/\.option-input\s*\{[^}]*position:\s*absolute/s)
    expect(editorSrc).not.toMatch(/\.option-input\s*\{[^}]*display:\s*none/s)
    expect(editorSrc).toMatch(/@container server-config \(max-width:\s*640px\)/)
    expect(editorSrc).toMatch(/grid-template-columns:\s*minmax\(0, 1fr\)/)
  })

  it('确认框限制宽度、列表滚动并支持长文本折行和保存锁定', () => {
    expect(dialogSrc).toMatch(/width="min\(680px, calc\(100vw - 32px\)\)"/)
    expect(dialogSrc).toMatch(/max-height:\s*50vh/)
    expect(dialogSrc).toMatch(/overflow-y:\s*auto/)
    expect(dialogSrc).toMatch(/overflow-wrap:\s*anywhere/)
    expect(dialogSrc).toMatch(/close-on-click-modal="!saving"/)
    expect(dialogSrc).toMatch(/:disabled="saving"/)
  })

  it('R1 P01：非法原值回显使用纯文本插值、长文本折行且不输出日志', () => {
    expect(editorSrc).toMatch(/class="invalid-raw"/)
    expect(editorSrc).toContain('{{ rawEchoText }}')
    expect(editorSrc).not.toMatch(/v-html/)
    expect(editorSrc).toMatch(
      /\.invalid-raw-value\s*\{[^}]*white-space:\s*pre-wrap;[^}]*overflow-wrap:\s*anywhere;[^}]*word-break:\s*break-word;/s,
    )
    for (const src of [pageSrc, editorSrc, dialogSrc]) {
      expect(src).not.toMatch(/\bconsole\./)
    }
  })

  it('R1 P02：保存上限提示样式与统一判定常量存在', () => {
    expect(pageSrc).toMatch(/\.save-limit-warning\s*\{/)
    expect(pageSrc).toMatch(/exceedsSaveLimit\(dirtyCount\.value\)/)
    expect(pageSrc).toMatch(/exceedsSaveLimit\(payload\.length\)/)
  })

  it('R1 P03：页面编辑缓存使用响应式 Map 并按字符串主键读写', () => {
    expect(pageSrc).toContain('ref<Map<string, string>>(new Map())')
    expect(pageSrc).not.toMatch(/\bedits\.value\s*=/)
    expect(pageSrc).not.toMatch(/\bedits\.value\[/)
    expect(pageSrc).toMatch(/edits\.value\.get\(/)
    expect(pageSrc).toMatch(/edits\.value\.set\(/)
    expect(pageSrc).toMatch(/edits\.value\.delete\(/)
    expect(pageSrc).toMatch(/edits\.value\.clear\(/)
  })
})
