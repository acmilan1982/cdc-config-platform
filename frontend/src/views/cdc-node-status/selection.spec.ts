import { describe, it, expect } from 'vitest'
import {
  ALL_OPTION,
  concreteIds,
  fromOptionValue,
  normalizeProbeSelection,
  reconcileAfterSuccess,
  scopeKey,
  selectionFromConcrete,
  toOptionValue
} from './selection'

describe('selection 编码与解码', () => {
  it('真实 ID 编码可逆且不与“全部”哨兵碰撞，覆盖 __ALL__/all/id: 前缀/Unicode', () => {
    const ids = ['__ALL__', 'all', 'id:foo', 'hosp-006', '医院-01', 'A,B', 'A B', 'a\u0000b']
    for (const id of ids) {
      const encoded = toOptionValue(id)
      expect(encoded).not.toBe(ALL_OPTION)
      expect(encoded.startsWith('id:')).toBe(true)
      expect(fromOptionValue(encoded)).toBe(id)
    }
    expect(toOptionValue('__ALL__')).toBe('id:__ALL__')
    expect(toOptionValue('all')).toBe('id:all')
    expect(toOptionValue('id:foo')).toBe('id:id:foo')
    expect(fromOptionValue(ALL_OPTION)).toBeNull()
    expect(fromOptionValue('__ALL__')).toBeNull()
    expect(fromOptionValue('A')).toBeNull()
  })

  it('concreteIds 仅在 UI 边界解码并忽略“全部”与非法值', () => {
    expect(concreteIds([ALL_OPTION])).toEqual([])
    expect(concreteIds([])).toEqual([])
    expect(
      concreteIds([
        toOptionValue('__ALL__'),
        ALL_OPTION,
        toOptionValue('A'),
        toOptionValue('id:foo'),
        toOptionValue('__ALL__')
      ])
    ).toEqual(['__ALL__', 'A', 'id:foo', '__ALL__'])
  })

  it('selectionFromConcrete 空列表还原为“全部”，具体 ID 全部编码', () => {
    expect(selectionFromConcrete([])).toEqual([ALL_OPTION])
    expect(selectionFromConcrete(['__ALL__', 'A'])).toEqual([
      toOptionValue('__ALL__'),
      toOptionValue('A')
    ])
  })
})

describe('selection 多选归一化', () => {
  const A = toOptionValue('A')
  const B = toOptionValue('B')
  const REAL_ALL = toOptionValue('__ALL__')

  it('“全部”与具体值互斥，清空恢复“全部”，具体值去重', () => {
    expect(normalizeProbeSelection([ALL_OPTION], [ALL_OPTION, A])).toEqual([A])
    expect(normalizeProbeSelection([A], [A, ALL_OPTION])).toEqual([ALL_OPTION])
    expect(normalizeProbeSelection([A, B], [A, B, ALL_OPTION])).toEqual([ALL_OPTION])
    expect(normalizeProbeSelection([ALL_OPTION], [])).toEqual([ALL_OPTION])
    expect(normalizeProbeSelection([A], [A, B, A])).toEqual([A, B])
    expect(normalizeProbeSelection([ALL_OPTION], [REAL_ALL])).toEqual([REAL_ALL])
    expect(normalizeProbeSelection([REAL_ALL], [REAL_ALL, ALL_OPTION])).toEqual([ALL_OPTION])
  })
})

describe('selection scopeKey 与生效范围比较', () => {
  it('顺序无关、去重、使用 JSON 编码，无 NUL 且避免分隔符碰撞', () => {
    expect(scopeKey([])).toBe('[]')
    expect(scopeKey(['__ALL__'])).toBe('["__ALL__"]')
    expect(scopeKey(['B', 'A', 'B'])).toBe('["A","B"]')
    expect(scopeKey(['A', 'B'])).toBe(scopeKey(['B', 'A']))
    expect(scopeKey(['A B'])).not.toBe(scopeKey(['A', 'B']))
    expect(scopeKey(['A,B'])).not.toBe(scopeKey(['A', 'B']))
    expect(scopeKey(['A\u0000B'])).not.toBe(scopeKey(['A', 'B']))
    expect(scopeKey(['A', 'B'])).not.toContain('\u0000')
    expect(scopeKey(['A', 'B'])).not.toContain(' ')
  })

  it('reconcileAfterSuccess 未另改草稿时同步为后端生效范围（编码后），真实 __ALL__ 保留', () => {
    const result = reconcileAfterSuccess({
      requestScope: ['__ALL__', 'A'],
      draft: [toOptionValue('__ALL__'), toOptionValue('A')],
      appliedClientIds: ['__ALL__'],
      clientOptions: ['__ALL__', 'A']
    })
    expect(result.applied).toEqual(['__ALL__'])
    expect(result.draft).toEqual([toOptionValue('__ALL__')])
  })

  it('reconcileAfterSuccess 草稿另改时按原始 ID 过滤无效候选，清空恢复“全部”', () => {
    const result = reconcileAfterSuccess({
      requestScope: ['A'],
      draft: [toOptionValue('__ALL__'), toOptionValue('B'), toOptionValue('A')],
      appliedClientIds: ['A'],
      clientOptions: ['A', '__ALL__']
    })
    expect(result.applied).toEqual(['A'])
    expect(result.draft).toEqual([toOptionValue('__ALL__'), toOptionValue('A')])

    const allInvalid = reconcileAfterSuccess({
      requestScope: ['A'],
      draft: [toOptionValue('B'), toOptionValue('C')],
      appliedClientIds: ['A'],
      clientOptions: ['A']
    })
    expect(allInvalid.draft).toEqual([ALL_OPTION])
  })

  it('reconcileAfterSuccess 生效范围为空时草稿还原为“全部”，不把真实 __ALL__ 当哨兵', () => {
    const result = reconcileAfterSuccess({
      requestScope: ['A'],
      draft: [toOptionValue('A')],
      appliedClientIds: [],
      clientOptions: ['A', '__ALL__']
    })
    expect(result.applied).toEqual([])
    expect(result.draft).toEqual([ALL_OPTION])
  })
})
