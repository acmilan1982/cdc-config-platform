import http from '@/services/http'
import type { ApiResponse } from '@/types/monitor'
import type {
  ServerConfigFetchResult,
  ServerConfigLoadErrorDataVO,
  ServerConfigPageVO,
  ServerConfigSaveRequest,
} from '@/types/serverConfig'

/**
 * 中心端配置 API 封装（API.md §12）。
 * 请求级超时覆盖全局 http.ts 默认 10 秒，不修改全局默认值：
 * GET 查询 15000ms；POST 批量保存 30000ms。
 */
const GET_TIMEOUT = 15000
const POST_TIMEOUT = 30000

export const CONFIG_CONTROL_INVALID_CODE = 40212

type ServerConfigPageResponseData = ServerConfigPageVO | ServerConfigLoadErrorDataVO | null

/**
 * GET /api/server-config（API.md §12.1/12.2）。
 * 先按业务 code 区分成功、40212 定义错误和其他错误，避免把 40212 的 errors 误作页面数据。
 */
export async function fetchServerConfigPage(): Promise<ServerConfigFetchResult> {
  const res = await http.get<ApiResponse<ServerConfigPageResponseData>>(
    '/api/server-config',
    { timeout: GET_TIMEOUT },
  )
  const body = res.data
  if (body.code === 200) {
    return { kind: 'success', data: body.data as ServerConfigPageVO }
  }
  if (body.code === CONFIG_CONTROL_INVALID_CODE) {
    const errors = (body.data as ServerConfigLoadErrorDataVO | null)?.errors
    return {
      kind: 'controlConfigInvalid',
      errors: Array.isArray(errors) ? errors : [],
    }
  }
  return {
    kind: 'failure',
    code: body.code,
    message: body.message || '加载失败',
  }
}

/** POST /api/server-config/save（API.md §12.3，仅 items，不含其他字段）。 */
export async function saveServerConfig(
  request: ServerConfigSaveRequest,
): Promise<ApiResponse<null>> {
  const res = await http.post<ApiResponse<null>>(
    '/api/server-config/save',
    request,
    { timeout: POST_TIMEOUT },
  )
  return res.data
}
