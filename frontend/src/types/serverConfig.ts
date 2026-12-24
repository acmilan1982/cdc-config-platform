/** 中心端配置分类字典（API.md §12.1）。 */
export interface ServerConfigCategoryVO {
  categoryId: string
  categoryName: string
  sortNo: number
}

/** 卡片选项控件定义（API.md §12.1）。 */
export interface ServerConfigOptionVO {
  value: string
  label: string
  description?: string | null
  tag?: string | null
  tagType?: string | null
}

/** 卡片类控件配置：后端返回校验后的 options 数组所在对象，禁止二次 JSON.parse。 */
export interface ServerConfigControlConfigVO {
  options?: ServerConfigOptionVO[] | null
}

/** 中心端配置项行（API.md §12.1）。 */
export interface ServerConfigItemVO {
  idServerConfig: string
  /**
   * 空值输出字段会被 JSON 省略（spring.jackson.default-property-inclusion=non_null）。
   * 所有可空属性缺失（undefined）与 null 等同处理。
   */
  configKey?: string | null
  configDesc?: string | null
  configValue?: string | null
  /** 服务端计算的可编辑布尔；前端仍需结合 Key 白名单与控件兼容性判定。 */
  editable: boolean
  categoryId?: string | null
  configName?: string | null
  sortNo?: number | null
  controlType?: string | null
  controlConfig?: ServerConfigControlConfigVO | null
}

/** 中心端配置页面查询响应 data（API.md §12.1）。 */
export interface ServerConfigPageVO {
  serverId: string
  configCount: number
  categories: ServerConfigCategoryVO[]
  items: ServerConfigItemVO[]
}

/** 40212 结构化错误中的单条配置项（API.md §12.2）。 */
export interface ServerConfigLoadErrorVO {
  idServerConfig: string
  displayName: string
  reasons: string[]
}

/** 40212 结构化错误 data，仅含非空 errors 数组。 */
export interface ServerConfigLoadErrorDataVO {
  errors: ServerConfigLoadErrorVO[]
}

/** GET /api/server-config 在功能 API 层按业务 code 归一化后的结果。 */
export type ServerConfigFetchResult =
  | { kind: 'success'; data: ServerConfigPageVO }
  | { kind: 'controlConfigInvalid'; errors: ServerConfigLoadErrorVO[] }
  | { kind: 'failure'; code: number; message: string }

/** 批量保存单条（API.md §12.3）。 */
export interface ServerConfigSaveItem {
  idServerConfig: string
  configValue: string
}

/** 批量保存请求体（仅 items）。 */
export interface ServerConfigSaveRequest {
  items: ServerConfigSaveItem[]
}
