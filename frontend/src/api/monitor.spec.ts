import { describe, it, expect, vi, afterEach } from 'vitest'
import http from '@/services/http'
import { fetchClients, fetchZkHealth, serializeClientIdParams } from '@/api/monitor'
import type { ApiResponse, ZooKeeperClientMonitorResponse } from '@/types/monitor'

function okClients(): ApiResponse<ZooKeeperClientMonitorResponse> {
  return {
    code: 200,
    message: 'success',
    timestamp: '2026-12-29T10:00:00',
    data: {
      refreshedAt: '2026-12-29 10:00:00',
      source: '/bsoft-cdc/clients',
      partialFailure: false,
      zkUnavailable: false,
      selectionReset: false,
      warnings: [],
      clientOptions: ['hosp-006', 'hosp-007'],
      clientDescriptions: {},
      appliedClientIds: [],
      clients: []
    }
  }
}

afterEach(() => {
  vi.restoreAllMocks()
})

describe('serializeClientIdParams 重复 clientId 序列化（API.md §1）', () => {
  it('重复键拼接，不做逗号拆分，不输出括号或 CSV/JSON 形式', () => {
    const result = serializeClientIdParams(['A', 'B'])
    expect(result).toBe('clientId=A&clientId=B')
    expect(result).not.toContain('clientId[]')
    expect(result).not.toContain('A,B')
    expect(result).not.toContain('["A"')
  })

  it('每项单独 encodeURIComponent 编码，逗号不拆分', () => {
    const result = serializeClientIdParams(['A,B', 'C D'])
    expect(result).toBe('clientId=A%2CB&clientId=C%20D')
  })

  it('空列表或未提供时不输出任何参数', () => {
    expect(serializeClientIdParams([])).toBe('')
    expect(serializeClientIdParams(undefined)).toBe('')
  })

  it('真实探针端 ID __ALL__ 按普通具体 ID 原样序列化，不做保留值过滤', () => {
    expect(serializeClientIdParams(['__ALL__'])).toBe('clientId=__ALL__')
    expect(serializeClientIdParams(['__ALL__', 'A'])).toBe('clientId=__ALL__&clientId=A')
  })
})

describe('fetchClients 请求契约', () => {
  it('“全部”不传 clientId 参数（省略键），并设置 skipGlobalErrorPopup', async () => {
    const getSpy = vi.spyOn(http, 'get').mockResolvedValue({ data: okClients() } as never)

    const res = await fetchClients([])

    expect(getSpy).toHaveBeenCalledTimes(1)
    const [url, config] = getSpy.mock.calls[0] as unknown as [
      string,
      {
        skipGlobalErrorPopup?: boolean
        params?: unknown
        paramsSerializer?: unknown
        signal?: AbortSignal
        timeout?: number
      }
    ]
    expect(url).toBe('/api/monitor/zookeeper/clients')
    expect(config.skipGlobalErrorPopup).toBe(true)
    expect(config.params).toBeUndefined()
    expect(config.paramsSerializer).toBeUndefined()
    expect(config.timeout).toBeUndefined()
    expect(res.data.clientOptions).toEqual(['hosp-006', 'hosp-007'])
  })

  it('具体选择使用重复 clientId 键序列化，并透传 AbortSignal', async () => {
    const getSpy = vi.spyOn(http, 'get').mockResolvedValue({ data: okClients() } as never)
    const controller = new AbortController()

    await fetchClients(['hosp-006', 'hosp-007'], controller.signal)

    const [, config] = getSpy.mock.calls[0] as unknown as [
      string,
      {
        skipGlobalErrorPopup?: boolean
        params?: { clientId: string[] }
        paramsSerializer?: (raw: { clientId?: string[] }) => string
        signal?: AbortSignal
      }
    ]
    expect(config.skipGlobalErrorPopup).toBe(true)
    expect(config.signal).toBe(controller.signal)
    expect(config.params).toEqual({ clientId: ['hosp-006', 'hosp-007'] })
    expect(config.paramsSerializer?.({ clientId: ['hosp-006', 'hosp-007'] })).toBe(
      'clientId=hosp-006&clientId=hosp-007'
    )
  })

  it('真实 ID __ALL__ 作为具体选择发送重复参数，不被当作“全部”省略', async () => {
    const getSpy = vi.spyOn(http, 'get').mockResolvedValue({ data: okClients() } as never)

    await fetchClients(['__ALL__'])

    const [, config] = getSpy.mock.calls[0] as unknown as [
      string,
      {
        params?: { clientId: string[] }
        paramsSerializer?: (raw: { clientId?: string[] }) => string
      }
    ]
    expect(config.params).toEqual({ clientId: ['__ALL__'] })
    expect(config.paramsSerializer?.({ clientId: ['__ALL__'] })).toBe('clientId=__ALL__')
  })

  it('全局 http 默认超时保持 10000，节点请求无额外覆盖', async () => {
    const getSpy = vi.spyOn(http, 'get').mockResolvedValue({ data: okClients() } as never)
    await fetchClients()
    const [, config] = getSpy.mock.calls[0] as unknown as [string, { timeout?: number }]
    expect(http.defaults.timeout).toBe(10000)
    expect(config.timeout).toBeUndefined()
  })
})

describe('fetchZkHealth 保留既有契约（故障监控使用）', () => {
  it('GET /api/monitor/zookeeper/health 请求路径与参数不变', async () => {
    const getSpy = vi.spyOn(http, 'get').mockResolvedValue({
      data: {
        code: 200,
        message: 'success',
        timestamp: '',
        data: {
          connected: true,
          connectString: 'localhost:2181',
          rootPath: '/bsoft-cdc',
          checkedAt: '2026-12-29 10:00:00',
          errorMessage: null
        }
      }
    } as never)

    const res = await fetchZkHealth()

    expect(getSpy).toHaveBeenCalledTimes(1)
    expect(getSpy.mock.calls[0]).toEqual(['/api/monitor/zookeeper/health'])
    expect(res.data.connected).toBe(true)
  })
})
