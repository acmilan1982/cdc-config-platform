/**
 * 中心端配置项规则（与后端 ServerConfigValueValidator / ServerConfigEditableKey 一致）。
 * 校验顺序固定：trim 非空 → 原样提交长度 ≤64 → Key 专门规则 → 规范化后非空且 ≤64。
 * 新增可编辑 Key 必须前后端同步扩展。
 */
import type {
  ServerConfigCategoryVO,
  ServerConfigItemVO,
} from '@/types/serverConfig'

export type EditorType = 'SWITCH' | 'RADIO' | 'CHECKBOX' | 'INTEGER'

export interface EditorMeta {
  type: EditorType
}

export interface ValidateResult {
  ok: boolean
  canonical?: string
  reason?: string
}

export interface DisplayFieldSource {
  configName?: string | null
  configDesc?: string | null
  configKey?: string | null
}

export interface ConfigCategoryGroup {
  categoryId: string
  categoryName: string
  sortNo: number
  items: ServerConfigItemVO[]
}

export interface RequestSequence {
  begin(): number
  isCurrent(seq: number): boolean
  invalidate(): void
}

export const CONFIG_KEY_NOT_SUPPORTED = '配置Key不受支持'
export const VALUE_EMPTY = '配置值为空'
export const VALUE_LENGTH_EXCEEDED = '配置值超过 64 字符上限'
export const VALUE_FORMAT_INVALID = '配置值不符合该配置项的专门规则'

export const OTHER_CATEGORY_ID = 'OTHER'
export const OTHER_CATEGORY_NAME = '其他配置'
export const OTHER_CATEGORY_SORT_NO = 90

/** 单次保存批量上限（与后端 MAX_BATCH_SIZE 一致，SC-API-041）。 */
export const MAX_SAVE_ITEMS = 200

/** 全页实际变更数是否超过保存上限；刚好 200 允许，201 起拒绝。 */
export function exceedsSaveLimit(count: number): boolean {
  return count > MAX_SAVE_ITEMS
}

export const DB_TYPE_ORDER: readonly string[] = ['doris', 'oracle', 'mysql']
const RAW_MESSAGE_STRATEGIES: readonly string[] = ['NONE', 'PLAIN', 'COMPRESS']
const TABLE_DELETE_STRATEGIES: readonly string[] = ['DELETE', 'DELETE_FLAG']

const EXPECTED_CONTROL_TYPES: Record<string, EditorType> = {
  'auto-create-table': 'SWITCH',
  'auto-expand-column-length': 'SWITCH',
  'raw-message-storage-strategy': 'RADIO',
  'realtime-batch-enabled-database-types': 'CHECKBOX',
  'snapshotBatchSize': 'INTEGER',
  'tableRowDeleteStrategy': 'RADIO',
}

/** 已支持可编辑 Key 白名单（含 008 新键，不含旧键）。 */
export const SUPPORTED_KEYS: ReadonlySet<string> = new Set(Object.keys(EXPECTED_CONTROL_TYPES))

const MAX_VALUE_LENGTH = 64
const UNICODE_BLANK_RE = /^[\s\u00A0\u3000]*$/

/** 统一空白判断：覆盖普通空白、全角空格 U+3000、NBSP U+00A0 及混合空白。 */
export function isBlank(value: string | null | undefined): boolean {
  return value == null || UNICODE_BLANK_RE.test(value)
}

/** Key 期望的控件类型；不在白名单返回 null。 */
export function expectedControlType(configKey: string | null | undefined): EditorType | null {
  if (configKey == null) {
    return null
  }
  return EXPECTED_CONTROL_TYPES[configKey] ?? null
}

/** 编辑器元数据（控件类型）。 */
export function editorMeta(configKey: string | null | undefined): EditorMeta | null {
  const type = expectedControlType(configKey)
  return type === null ? null : { type }
}

/** 控件类型必须与 Key 期望类型精确一致；缺失或未知类型均不兼容。 */
export function isControlCompatible(
  configKey: string | null | undefined,
  controlType: string | null | undefined,
): boolean {
  const expected = expectedControlType(configKey)
  return expected !== null && controlType === expected
}

/** 可编辑三条件：editable 为真、Key 在前端白名单、控件类型兼容。 */
export function isItemEditable(
  item: Pick<ServerConfigItemVO, 'editable' | 'configKey' | 'controlType'>,
): boolean {
  return item.editable === true && isControlCompatible(item.configKey, item.controlType)
}

/**
 * 标题回退（SC-RD-04）：非空白 configName → configDesc → configKey → 未定义配置项。
 * 选中的非空白文本保留原文（含首尾空白），不做修剪。
 */
export function resolveDisplayName(source: DisplayFieldSource): string {
  if (!isBlank(source.configName)) {
    return source.configName as string
  }
  if (!isBlank(source.configDesc)) {
    return source.configDesc as string
  }
  if (!isBlank(source.configKey)) {
    return source.configKey as string
  }
  return '未定义配置项'
}

/** 展示说明：为空或与标题重复时返回空串（不渲染空行、不重复）。 */
export function resolveDisplayDescription(source: DisplayFieldSource): string {
  const desc = source.configDesc
  if (isBlank(desc)) {
    return ''
  }
  if (desc === resolveDisplayName(source)) {
    return ''
  }
  return desc as string
}

/**
 * 分类分组与排序（SC-RD-03）：
 * - 分类按 sortNo、categoryId 升序；空白/失效关联归入唯一 OTHER（缺字典时补虚拟“其他配置” 90）；
 * - 仅返回非空组；组内按 sortNo 升序（空值最后）、idServerConfig 字符串升序；
 * - 按记录保留全部项，不按 Key 去重。
 */
export function groupConfigItems(
  categories: readonly ServerConfigCategoryVO[],
  items: readonly ServerConfigItemVO[],
): ConfigCategoryGroup[] {
  const categoryMap = new Map<string, ServerConfigCategoryVO>()
  for (const category of categories ?? []) {
    if (category && typeof category.categoryId === 'string' && category.categoryId !== '') {
      categoryMap.set(category.categoryId, category)
    }
  }

  const groups = new Map<string, ConfigCategoryGroup>()
  const ensureGroup = (category: ServerConfigCategoryVO): ConfigCategoryGroup => {
    const existing = groups.get(category.categoryId)
    if (existing) {
      return existing
    }
    const group: ConfigCategoryGroup = {
      categoryId: category.categoryId,
      categoryName: category.categoryName,
      sortNo: category.sortNo,
      items: [],
    }
    groups.set(category.categoryId, group)
    return group
  }

  for (const item of items ?? []) {
    const cid = item.categoryId
    const matched = !isBlank(cid) ? categoryMap.get(cid as string) : undefined
    const target =
      matched ??
      categoryMap.get(OTHER_CATEGORY_ID) ?? {
        categoryId: OTHER_CATEGORY_ID,
        categoryName: OTHER_CATEGORY_NAME,
        sortNo: OTHER_CATEGORY_SORT_NO,
      }
    ensureGroup(target).items.push(item)
  }

  const result = Array.from(groups.values())
  for (const group of result) {
    group.items.sort(compareItems)
  }
  result.sort(compareCategories)
  return result
}

function compareCategories(a: ConfigCategoryGroup, b: ConfigCategoryGroup): number {
  const bySort = compareNumberNullLast(a.sortNo, b.sortNo)
  if (bySort !== 0) {
    return bySort
  }
  return compareStrings(a.categoryId, b.categoryId)
}

function compareItems(a: ServerConfigItemVO, b: ServerConfigItemVO): number {
  const bySort = compareNumberNullLast(a.sortNo, b.sortNo)
  if (bySort !== 0) {
    return bySort
  }
  return compareStrings(a.idServerConfig, b.idServerConfig)
}

function compareNumberNullLast(
  a: number | null | undefined,
  b: number | null | undefined,
): number {
  const aMissing = a == null || Number.isNaN(a)
  const bMissing = b == null || Number.isNaN(b)
  if (aMissing && bMissing) {
    return 0
  }
  if (aMissing) {
    return 1
  }
  if (bMissing) {
    return -1
  }
  if (a === b) {
    return 0
  }
  return a < b ? -1 : 1
}

function compareStrings(a: string | null | undefined, b: string | null | undefined): number {
  const left = a == null ? '' : String(a)
  const right = b == null ? '' : String(b)
  if (left === right) {
    return 0
  }
  return left < right ? -1 : 1
}

/** 对 configValue 执行通用校验 + Key 专门规则校验并返回规范化值（与后端顺序一致）。 */
export function validateAndNormalize(
  configKey: string | null | undefined,
  submittedValue: string | null | undefined,
): ValidateResult {
  if (configKey == null || !SUPPORTED_KEYS.has(configKey)) {
    return { ok: false, reason: CONFIG_KEY_NOT_SUPPORTED }
  }
  if (submittedValue == null || isBlank(submittedValue)) {
    return { ok: false, reason: VALUE_EMPTY }
  }
  if (submittedValue.length > MAX_VALUE_LENGTH) {
    return { ok: false, reason: VALUE_LENGTH_EXCEEDED }
  }
  const canonical = normalizeForKey(configKey, submittedValue)
  if (canonical === null || canonical === '' || canonical.length > MAX_VALUE_LENGTH) {
    return { ok: false, reason: VALUE_FORMAT_INVALID }
  }
  return { ok: true, canonical }
}

/** 规范化后的值；不可编辑 Key 或规范化失败返回 null。 */
export function canonicalOrNull(
  configKey: string | null | undefined,
  value: string | null | undefined,
): string | null {
  if (configKey == null || !SUPPORTED_KEYS.has(configKey)) {
    return null
  }
  const result = validateAndNormalize(configKey, value)
  return result.ok ? (result.canonical as string) : null
}

/** 008 展示用 token 拆分：去首尾空格、转小写、去重；不丢弃未知 token 供提示。 */
export function splitDbTypeTokens(value: string | null | undefined): string[] {
  if (value == null || value === '') {
    return []
  }
  const tokens: string[] = []
  for (const part of value.split(',')) {
    const token = part.trim().toLowerCase()
    if (token !== '' && !tokens.includes(token)) {
      tokens.push(token)
    }
  }
  return tokens
}

/** 008 按业务固定相对顺序 doris,oracle,mysql 输出。 */
export function orderDbTypes(tokens: Iterable<string>): string {
  const selected = new Set(tokens)
  return DB_TYPE_ORDER.filter((db) => selected.has(db)).join(',')
}

/** 最新请求序号守卫：只接纳当前序号的响应（SC-RD §5）。 */
export function createRequestSequence(): RequestSequence {
  let current = 0
  return {
    begin: () => ++current,
    isCurrent: (seq: number) => seq === current,
    invalidate: () => {
      current += 1
    },
  }
}

function normalizeForKey(configKey: string, value: string): string | null {
  switch (configKey) {
    case 'auto-create-table':
    case 'auto-expand-column-length':
      return normalizeBool(value)
    case 'raw-message-storage-strategy':
      return normalizeEnum(value, RAW_MESSAGE_STRATEGIES)
    case 'realtime-batch-enabled-database-types':
      return normalizeDbTypes(value)
    case 'snapshotBatchSize':
      return normalizeInteger(value)
    case 'tableRowDeleteStrategy':
      return normalizeEnum(value, TABLE_DELETE_STRATEGIES)
    default:
      return null
  }
}

function normalizeBool(value: string): string | null {
  const trimmed = value.trim()
  if (trimmed === 'true' || trimmed === 'false') {
    return trimmed
  }
  return null
}

function normalizeEnum(value: string, allowed: readonly string[]): string | null {
  const trimmed = value.trim()
  return allowed.includes(trimmed) ? trimmed : null
}

function normalizeDbTypes(value: string): string | null {
  const tokens = value.split(',')
  const selected = new Set<string>()
  for (const token of tokens) {
    const normalized = token.trim().toLowerCase()
    if (!DB_TYPE_ORDER.includes(normalized)) {
      return null
    }
    selected.add(normalized)
  }
  if (selected.size === 0) {
    return null
  }
  return orderDbTypes(selected)
}

function normalizeInteger(value: string): string | null {
  const trimmed = value.trim()
  if (!/^[0-9]+$/.test(trimmed)) {
    return null
  }
  let canonical = trimmed.replace(/^0+(?=\d)/, '')
  if (canonical === '') {
    canonical = '0'
  }
  const num = Number(canonical)
  if (!Number.isSafeInteger(num) || num < 100 || num > 500) {
    return null
  }
  return String(num)
}
