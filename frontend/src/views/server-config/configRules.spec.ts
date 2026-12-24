import { describe, it, expect } from 'vitest'
import type {
  ServerConfigCategoryVO,
  ServerConfigItemVO,
} from '@/types/serverConfig'
import {
  canonicalOrNull,
  CONFIG_KEY_NOT_SUPPORTED,
  createRequestSequence,
  DB_TYPE_ORDER,
  editorMeta,
  exceedsSaveLimit,
  expectedControlType,
  groupConfigItems,
  isBlank,
  isControlCompatible,
  isItemEditable,
  MAX_SAVE_ITEMS,
  orderDbTypes,
  OTHER_CATEGORY_ID,
  OTHER_CATEGORY_NAME,
  OTHER_CATEGORY_SORT_NO,
  resolveDisplayDescription,
  resolveDisplayName,
  splitDbTypeTokens,
  SUPPORTED_KEYS,
  validateAndNormalize,
  VALUE_EMPTY,
  VALUE_FORMAT_INVALID,
  VALUE_LENGTH_EXCEEDED,
} from './configRules'

function valid(key: string | null | undefined, value: string, canonical: string) {
  const r = validateAndNormalize(key, value)
  expect(r.ok).toBe(true)
  expect(r.canonical).toBe(canonical)
}

function invalid(
  key: string | null | undefined,
  value: string | null | undefined,
  reason: string,
) {
  const r = validateAndNormalize(key, value)
  expect(r.ok).toBe(false)
  expect(r.reason).toBe(reason)
}

function cat(categoryId: string, categoryName: string, sortNo: number): ServerConfigCategoryVO {
  return { categoryId, categoryName, sortNo }
}

function cfg(
  id: string,
  overrides: Partial<ServerConfigItemVO> = {},
): ServerConfigItemVO {
  return { idServerConfig: id, editable: false, ...overrides }
}

describe('空白与标题回退（SC-RD-04）', () => {
  it('isBlank 覆盖空串、普通空白、NBSP、全角空格及混合空白', () => {
    expect(isBlank(null)).toBe(true)
    expect(isBlank(undefined)).toBe(true)
    expect(isBlank('')).toBe(true)
    expect(isBlank('   \t\n')).toBe(true)
    expect(isBlank(' ')).toBe(true)
    expect(isBlank('　')).toBe(true)
    expect(isBlank('  　\t ')).toBe(true)
    expect(isBlank(' x ')).toBe(false)
    expect(isBlank(' x')).toBe(false)
  })

  it('resolveDisplayName 按 configName → configDesc → configKey → 占位回退，保留原文', () => {
    expect(
      resolveDisplayName({ configName: '名称', configDesc: '说明', configKey: 'key' }),
    ).toBe('名称')
    expect(
      resolveDisplayName({ configName: '   ', configDesc: '说明', configKey: 'key' }),
    ).toBe('说明')
    expect(
      resolveDisplayName({ configName: '　 ', configDesc: ' 说明 ', configKey: 'key' }),
    ).toBe(' 说明 ')
    expect(
      resolveDisplayName({ configName: null, configDesc: '  ', configKey: ' key ' }),
    ).toBe(' key ')
    expect(
      resolveDisplayName({ configName: undefined, configDesc: undefined, configKey: undefined }),
    ).toBe('未定义配置项')
    expect(resolveDisplayName({})).toBe('未定义配置项')
  })

  it('resolveDisplayDescription 为空或与标题重复时返回空串', () => {
    expect(resolveDisplayDescription({ configName: '名称', configDesc: '说明' })).toBe('说明')
    expect(resolveDisplayDescription({ configName: '名称', configDesc: '  ' })).toBe('')
    expect(resolveDisplayDescription({ configName: null, configDesc: '说明' })).toBe('')
    expect(resolveDisplayDescription({ configName: '名称', configDesc: '名称' })).toBe('')
    expect(resolveDisplayDescription({ configName: '　', configDesc: '说明' })).toBe('')
    expect(resolveDisplayDescription({ configKey: 'k', configDesc: 'k' })).toBe('')
  })
})

describe('编辑资格三重条件', () => {
  it('SUPPORTED_KEYS 仅含 008 新键，不含旧键', () => {
    expect(SUPPORTED_KEYS.has('realtime-batch-enabled-database-types')).toBe(true)
    expect(SUPPORTED_KEYS.has('realtime-insert-batch-enabled-database-types')).toBe(false)
    expect(SUPPORTED_KEYS.size).toBe(6)
  })

  it('expectedControlType 与编辑元数据映射', () => {
    expect(expectedControlType('auto-create-table')).toBe('SWITCH')
    expect(expectedControlType('auto-expand-column-length')).toBe('SWITCH')
    expect(expectedControlType('raw-message-storage-strategy')).toBe('RADIO')
    expect(expectedControlType('tableRowDeleteStrategy')).toBe('RADIO')
    expect(expectedControlType('realtime-batch-enabled-database-types')).toBe('CHECKBOX')
    expect(expectedControlType('snapshotBatchSize')).toBe('INTEGER')
    expect(expectedControlType('monitor-metric-topic-name')).toBeNull()
    expect(expectedControlType(null)).toBeNull()
    expect(editorMeta('snapshotBatchSize')).toEqual({ type: 'INTEGER' })
    expect(editorMeta('unknown')).toBeNull()
  })

  it('控件类型必须精确兼容', () => {
    expect(isControlCompatible('auto-create-table', 'SWITCH')).toBe(true)
    expect(isControlCompatible('auto-create-table', 'TEXT')).toBe(false)
    expect(isControlCompatible('auto-create-table', null)).toBe(false)
    expect(isControlCompatible('monitor-metric-topic-name', 'TEXT')).toBe(false)
  })

  it('isItemEditable 同时要求 editable=true、白名单 Key、控件兼容', () => {
    expect(
      isItemEditable({
        editable: true,
        configKey: 'auto-create-table',
        controlType: 'SWITCH',
      }),
    ).toBe(true)
    expect(
      isItemEditable({
        editable: false,
        configKey: 'auto-create-table',
        controlType: 'SWITCH',
      }),
    ).toBe(false)
    expect(
      isItemEditable({
        editable: true,
        configKey: 'auto-create-table',
        controlType: 'TEXT',
      }),
    ).toBe(false)
    expect(
      isItemEditable({
        editable: true,
        configKey: 'realtime-insert-batch-enabled-database-types',
        controlType: 'CHECKBOX',
      }),
    ).toBe(false)
    expect(
      isItemEditable({
        editable: true,
        configKey: 'realtime-batch-enabled-database-types',
        controlType: 'CHECKBOX',
      }),
    ).toBe(true)
    expect(
      isItemEditable({
        editable: true,
        configKey: 'unknown-key',
        controlType: 'SWITCH',
      }),
    ).toBe(false)
  })
})

describe('值校验与规范化（validateAndNormalize）', () => {
  it('未知 Key 拒绝为 CONFIG_KEY_NOT_SUPPORTED，旧 008 Key 不再支持', () => {
    invalid('monitor-metric-topic-name', 'cdc', CONFIG_KEY_NOT_SUPPORTED)
    invalid('realtime-insert-batch-enabled-database-types', 'doris', CONFIG_KEY_NOT_SUPPORTED)
    invalid(undefined, 'true', CONFIG_KEY_NOT_SUPPORTED)
    invalid(null, 'true', CONFIG_KEY_NOT_SUPPORTED)
  })

  it('空值与超长按固定顺序先于 Key 专门规则拒绝', () => {
    invalid('auto-create-table', '', VALUE_EMPTY)
    invalid('auto-create-table', '   ', VALUE_EMPTY)
    invalid('auto-create-table', '　 ', VALUE_EMPTY)
    invalid('auto-create-table', undefined, VALUE_EMPTY)
    invalid('auto-create-table', null, VALUE_EMPTY)
    invalid('auto-create-table', 't'.repeat(65), VALUE_LENGTH_EXCEEDED)
    invalid('unknown-key', 't'.repeat(65), CONFIG_KEY_NOT_SUPPORTED)
  })

  it('布尔 Key 仅接受 trim 后的 true/false', () => {
    valid('auto-create-table', 'true', 'true')
    valid('auto-create-table', ' false ', 'false')
    valid('auto-expand-column-length', ' true ', 'true')
    invalid('auto-create-table', 'TRUE', VALUE_FORMAT_INVALID)
    invalid('auto-create-table', 'False', VALUE_FORMAT_INVALID)
    invalid('auto-create-table', '1', VALUE_FORMAT_INVALID)
    invalid('auto-create-table', '0', VALUE_FORMAT_INVALID)
    invalid('auto-expand-column-length', 'yes', VALUE_FORMAT_INVALID)
  })

  it('RADIO 枚举 Key 精确值域', () => {
    valid('raw-message-storage-strategy', 'NONE', 'NONE')
    valid('raw-message-storage-strategy', ' PLAIN ', 'PLAIN')
    valid('raw-message-storage-strategy', 'COMPRESS', 'COMPRESS')
    invalid('raw-message-storage-strategy', 'none', VALUE_FORMAT_INVALID)
    invalid('raw-message-storage-strategy', 'OTHER', VALUE_FORMAT_INVALID)
    valid('tableRowDeleteStrategy', 'DELETE', 'DELETE')
    valid('tableRowDeleteStrategy', ' DELETE_FLAG ', 'DELETE_FLAG')
    invalid('tableRowDeleteStrategy', 'delete', VALUE_FORMAT_INVALID)
    invalid('tableRowDeleteStrategy', 'FLAG', VALUE_FORMAT_INVALID)
  })

  it('snapshotBatchSize 接受 100～500 含端点与非整百十进制整数（SC-RD-09）', () => {
    valid('snapshotBatchSize', '100', '100')
    valid('snapshotBatchSize', '150', '150')
    valid('snapshotBatchSize', '399', '399')
    valid('snapshotBatchSize', '500', '500')
    valid('snapshotBatchSize', ' 250 ', '250')
    valid('snapshotBatchSize', '0100', '100')
    valid('snapshotBatchSize', '00399', '399')
  })

  it('snapshotBatchSize 拒绝越界、小数、指数、符号、空白和非安全整数', () => {
    invalid('snapshotBatchSize', '99', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '501', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '10000', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '100.5', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '1e2', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '+100', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '-100', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '0', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', 'abc', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '99999999999999999999999', VALUE_FORMAT_INVALID)
    invalid('snapshotBatchSize', '', VALUE_EMPTY)
  })

  it('008 仅识别新 Key，token 去空格转小写去重并按固定顺序输出', () => {
    valid('realtime-batch-enabled-database-types', 'doris', 'doris')
    valid('realtime-batch-enabled-database-types', 'mysql,doris', 'doris,mysql')
    valid('realtime-batch-enabled-database-types', ' MYSQL , oracle ,doris ', 'doris,oracle,mysql')
    valid('realtime-batch-enabled-database-types', 'oracle,DORIS,doris', 'doris,oracle')
    invalid('realtime-batch-enabled-database-types', 'postgres', VALUE_FORMAT_INVALID)
    invalid('realtime-batch-enabled-database-types', 'doris,postgres', VALUE_FORMAT_INVALID)
    invalid('realtime-batch-enabled-database-types', 'doris,,oracle', VALUE_FORMAT_INVALID)
    invalid('realtime-batch-enabled-database-types', ',doris', VALUE_FORMAT_INVALID)
    invalid('realtime-batch-enabled-database-types', '', VALUE_EMPTY)
  })

  it('canonicalOrNull 等价于合法规范化结果', () => {
    expect(canonicalOrNull('auto-create-table', 'true')).toBe('true')
    expect(canonicalOrNull('snapshotBatchSize', ' 150 ')).toBe('150')
    expect(canonicalOrNull('realtime-batch-enabled-database-types', 'mysql,doris')).toBe(
      'doris,mysql',
    )
    expect(canonicalOrNull('auto-create-table', 'TRUE')).toBeNull()
    expect(canonicalOrNull('unknown', 'x')).toBeNull()
    expect(canonicalOrNull(undefined, 'true')).toBeNull()
  })
})

describe('008 展示 token 工具', () => {
  it('splitDbTypeTokens 去首尾空格、转小写、去重并保留未知 token', () => {
    expect(splitDbTypeTokens('oracle, DORIS ,doris, postgres ,')).toEqual([
      'oracle',
      'doris',
      'postgres',
    ])
    expect(splitDbTypeTokens(' , ')).toEqual([])
    expect(splitDbTypeTokens('')).toEqual([])
    expect(splitDbTypeTokens(null)).toEqual([])
  })

  it('orderDbTypes 按 doris,oracle,mysql 固定相对顺序输出', () => {
    expect(DB_TYPE_ORDER).toEqual(['doris', 'oracle', 'mysql'])
    expect(orderDbTypes(['mysql', 'oracle', 'doris'])).toBe('doris,oracle,mysql')
    expect(orderDbTypes(['mysql'])).toBe('mysql')
    expect(orderDbTypes(new Set(['oracle', 'doris']))).toBe('doris,oracle')
    expect(orderDbTypes(['doris', 'oracle', 'mysql', 'unknown'])).toBe('doris,oracle,mysql')
    expect(orderDbTypes([])).toBe('')
  })
})

describe('分组与排序（SC-RD-03）', () => {
  it('分类按 sortNo、categoryId 升序，空分类隐藏，组内按 sortNo 升序空值最后、主键字符串升序', () => {
    const categories = [
      cat('STORAGE', '存储', 3),
      cat('KAFKA', 'Kafka', 1),
      cat('DDL', 'DDL', 2),
      cat('EMPTY', '空组', 2),
    ]
    const items = [
      cfg('20', { categoryId: 'KAFKA', sortNo: null }),
      cfg('2', { categoryId: 'KAFKA', sortNo: 5 }),
      cfg('10', { categoryId: 'KAFKA', sortNo: 5 }),
      cfg('1', { categoryId: 'KAFKA', sortNo: 1 }),
      cfg('b', { categoryId: 'DDL', sortNo: 2 }),
      cfg('a', { categoryId: 'DDL', sortNo: 2 }),
      cfg('s', { categoryId: 'STORAGE', sortNo: 0 }),
    ]
    const groups = groupConfigItems(categories, items)

    expect(groups.map((g) => g.categoryId)).toEqual(['KAFKA', 'DDL', 'STORAGE'])
    expect(groups[0].items.map((i) => i.idServerConfig)).toEqual(['1', '10', '2', '20'])
    expect(groups[1].items.map((i) => i.idServerConfig)).toEqual(['a', 'b'])
    expect(groups[2].items.map((i) => i.idServerConfig)).toEqual(['s'])
  })

  it('分类同 sortNo 按 categoryId 字符串升序', () => {
    const categories = [cat('B', 'B', 1), cat('A', 'A', 1), cat('C', 'C', 0)]
    const items = [
      cfg('1', { categoryId: 'B' }),
      cfg('2', { categoryId: 'A' }),
      cfg('3', { categoryId: 'C' }),
    ]
    expect(groupConfigItems(categories, items).map((g) => g.categoryId)).toEqual([
      'C',
      'A',
      'B',
    ])
  })

  it('空白和失效关联归入唯一 OTHER，显式 OTHER 优先', () => {
    const categories = [cat('KAFKA', 'Kafka', 1), cat('OTHER', '自定义其他', 88)]
    const items = [
      cfg('1', { categoryId: 'KAFKA' }),
      cfg('2', { categoryId: null }),
      cfg('3', { categoryId: '   ' }),
      cfg('4', { categoryId: 'GONE' }),
      cfg('5', { categoryId: 'OTHER' }),
    ]
    const groups = groupConfigItems(categories, items)
    expect(groups.map((g) => g.categoryId)).toEqual(['KAFKA', 'OTHER'])
    const other = groups.find((g) => g.categoryId === OTHER_CATEGORY_ID)
    expect(other?.categoryName).toBe('自定义其他')
    expect(other?.items.map((i) => i.idServerConfig)).toEqual(['2', '3', '4', '5'])
  })

  it('缺少 OTHER 字典时补虚拟“其他配置”90 且不写回输入', () => {
    const categories = [cat('KAFKA', 'Kafka', 1)]
    const items = [cfg('1', { categoryId: 'KAFKA' }), cfg('2', { categoryId: 'MISSING' })]
    const groups = groupConfigItems(categories, items)

    expect(groups.map((g) => g.categoryId)).toEqual(['KAFKA', OTHER_CATEGORY_ID])
    expect(groups[1].categoryName).toBe(OTHER_CATEGORY_NAME)
    expect(groups[1].sortNo).toBe(OTHER_CATEGORY_SORT_NO)
    expect(categories).toHaveLength(1)
    expect(items[1].categoryId).toBe('MISSING')
  })

  it('保留有效新分类，按主键保留重复 Key 与空 Key，不按 Key 去重', () => {
    const categories = [cat('NEW_CAT', '新分类', 1), cat('KAFKA', 'Kafka', 2)]
    const items = [
      cfg('1', { categoryId: 'NEW_CAT', configKey: 'auto-create-table' }),
      cfg('2', { categoryId: 'NEW_CAT', configKey: 'auto-create-table' }),
      cfg('3', { categoryId: 'NEW_CAT', configKey: null }),
      cfg('4', { categoryId: 'NEW_CAT', configKey: '' }),
    ]
    const groups = groupConfigItems(categories, items)
    expect(groups.map((g) => g.categoryId)).toEqual(['NEW_CAT'])
    expect(groups[0].items.map((i) => i.idServerConfig)).toEqual(['1', '2', '3', '4'])
  })

  it('空输入返回空组数组', () => {
    expect(groupConfigItems([], [])).toEqual([])
  })
})

describe('请求序号守卫（SC-RD §5）', () => {
  it('仅接纳最新序号；invalidate 后旧请求失效', () => {
    const seq = createRequestSequence()
    const first = seq.begin()
    expect(seq.isCurrent(first)).toBe(true)
    const second = seq.begin()
    expect(seq.isCurrent(first)).toBe(false)
    expect(seq.isCurrent(second)).toBe(true)
    seq.invalidate()
    expect(seq.isCurrent(second)).toBe(false)
    const third = seq.begin()
    expect(seq.isCurrent(third)).toBe(true)
  })
})

describe('保存批量上限（SC-API-041 · R1 P02）', () => {
  it('单次保存上限为 200，刚好 200 允许，201 起拒绝', () => {
    expect(MAX_SAVE_ITEMS).toBe(200)
    expect(exceedsSaveLimit(0)).toBe(false)
    expect(exceedsSaveLimit(1)).toBe(false)
    expect(exceedsSaveLimit(200)).toBe(false)
    expect(exceedsSaveLimit(201)).toBe(true)
    expect(exceedsSaveLimit(1000)).toBe(true)
  })
})
