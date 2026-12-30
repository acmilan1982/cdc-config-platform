import http from '@/services/http'
import type { AxiosRequestConfig } from 'axios'
import type {
  ApiResponse,
  ZooKeeperClientMonitorResponse,
  ZooKeeperHealthResponse
} from '@/types/monitor'

/** 重复 clientId 键序列化：`clientId=A&clientId=B`，不做逗号拆分，空列表不输出参数。 */
export function serializeClientIdParams(clientIds?: string[]): string {
  const pairs: string[] = []
  if (!clientIds) return ''
  for (const id of clientIds) {
    if (id === undefined || id === null) continue
    pairs.push(`clientId=${encodeURIComponent(id)}`)
  }
  return pairs.join('&')
}

export async function fetchClients(
  clientIds?: string[],
  signal?: AbortSignal
): Promise<ApiResponse<ZooKeeperClientMonitorResponse>> {
  const config: AxiosRequestConfig & { skipGlobalErrorPopup?: boolean } = {
    skipGlobalErrorPopup: true
  }
  if (signal) {
    config.signal = signal
  }
  const concrete = clientIds ? clientIds.filter((id) => id !== undefined && id !== null) : []
  if (concrete.length > 0) {
    config.params = { clientId: concrete }
    config.paramsSerializer = (raw: { clientId?: string[] }) =>
      serializeClientIdParams(raw.clientId)
  }
  const res = await http.get<ApiResponse<ZooKeeperClientMonitorResponse>>(
    '/api/monitor/zookeeper/clients',
    config
  )
  return res.data
}

export async function fetchZkHealth(): Promise<ApiResponse<ZooKeeperHealthResponse>> {
  const res = await http.get<ApiResponse<ZooKeeperHealthResponse>>('/api/monitor/zookeeper/health')
  return res.data
}
