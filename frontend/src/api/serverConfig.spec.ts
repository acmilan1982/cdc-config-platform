import { describe, it, expect, vi, afterEach } from 'vitest'
import http from '@/services/http'
import { fetchServerConfigPage, saveServerConfig } from '@/api/serverConfig'
import type { ApiResponse } from '@/types/monitor'
import type {
  ServerConfigLoadErrorDataVO,
  ServerConfigPageVO,
} from '@/types/serverConfig'

function okPage(): ApiResponse<ServerConfigPageVO> {
  return {
    code: 200,
    message: 'success',
    timestamp: '',
    data: {
      serverId: 'S1',
      configCount: 0,
      categories: [{ categoryId: 'KAFKA', categoryName: 'Kafka 配置', sortNo: 1 }],
      items: [],
    },
  }
}

function okSave(): ApiResponse<null> {
  return { code: 200, message: 'success', timestamp: '', data: null }
}

afterEach(() => {
  vi.restoreAllMocks()
})

describe('server-config API 请求契约（API.md §12）', () => {
  it('GET 使用 15 秒超时，成功响应归一化为 success 并保留完整页面数据', async () => {
    const getSpy = vi.spyOn(http, 'get').mockResolvedValue({ data: okPage() } as never)

    const result = await fetchServerConfigPage()
    expect(getSpy).toHaveBeenCalledTimes(1)
    expect(getSpy.mock.calls[0]).toEqual(['/api/server-config', { timeout: 15000 }])
    expect(result).toEqual({ kind: 'success', data: okPage().data })
  })

  it('GET 业务码 40212 归一化为 controlConfigInvalid，不把 errors 误作页面数据', async () => {
    const errorsData: ServerConfigLoadErrorDataVO = {
      errors: [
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
      ],
    }
    vi.spyOn(http, 'get').mockResolvedValue({
      data: {
        code: 40212,
        message: '中心端配置加载失败',
        timestamp: '',
        data: errorsData,
      },
    } as never)

    const result = await fetchServerConfigPage()
    expect(result).toEqual({
      kind: 'controlConfigInvalid',
      errors: errorsData.errors,
    })
  })

  it('GET 40212 的 data 缺失或 errors 非数组时归一化为空错误数组', async () => {
    const getSpy = vi.spyOn(http, 'get')
    getSpy.mockResolvedValueOnce({
      data: { code: 40212, message: '中心端配置加载失败', timestamp: '', data: null },
    } as never)
    expect(await fetchServerConfigPage()).toEqual({
      kind: 'controlConfigInvalid',
      errors: [],
    })

    getSpy.mockResolvedValueOnce({
      data: { code: 40212, message: '', timestamp: '', data: { errors: 'bad' } },
    } as never)
    expect(await fetchServerConfigPage()).toEqual({
      kind: 'controlConfigInvalid',
      errors: [],
    })
  })

  it('其他业务码归一化为 failure，保留 code 与 message，空 message 使用默认文案', async () => {
    const getSpy = vi.spyOn(http, 'get')
    getSpy.mockResolvedValueOnce({
      data: { code: 40210, message: '中心端尚未注册', timestamp: '', data: null },
    } as never)
    expect(await fetchServerConfigPage()).toEqual({
      kind: 'failure',
      code: 40210,
      message: '中心端尚未注册',
    })

    getSpy.mockResolvedValueOnce({
      data: { code: 40211, message: '', timestamp: '', data: null },
    } as never)
    expect(await fetchServerConfigPage()).toEqual({
      kind: 'failure',
      code: 40211,
      message: '加载失败',
    })
  })

  it('POST /api/server-config/save 精确 30 秒超时，请求体仅 items 且原样提交', async () => {
    const postSpy = vi.spyOn(http, 'post').mockResolvedValue({ data: okSave() } as never)

    const request = { items: [{ idServerConfig: '0001', configValue: 'true' }] }
    const res = await saveServerConfig(request)

    expect(postSpy).toHaveBeenCalledTimes(1)
    expect(postSpy.mock.calls[0]).toEqual([
      '/api/server-config/save',
      { items: [{ idServerConfig: '0001', configValue: 'true' }] },
      { timeout: 30000 },
    ])
    expect(Object.keys(postSpy.mock.calls[0][1] as object)).toEqual(['items'])
    expect(res).toEqual(okSave())
  })

  it('全局 http.ts 默认超时保持 10000，请求级覆盖不修改全局', () => {
    expect(http.defaults.timeout).toBe(10000)
  })
})
