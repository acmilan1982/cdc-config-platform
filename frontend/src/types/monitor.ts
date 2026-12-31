export type SourceModificationStatus =
  | 'PENDING'
  | 'NO_SUBSCRIPTION'
  | 'SUCCESS'
  | 'PARSE_FAILED'
  | 'FAILED'

export type SourceModificationFailureStage =
  | 'CONFIG'
  | 'SUBMIT'
  | 'CONNECT'
  | 'QUERY'
  | 'UNKNOWN'

export interface SourceModificationErrorVO {
  sourceId: string
  subscriptionId: string
  field: string
  position: number | null
  code: string
  excerpt: string | null
  reason: string
}

export interface SourceModificationVO {
  status: SourceModificationStatus
  latestModifiedTime: string | null
  queryEndedAt: string | null
  failedAt: string | null
  reason: string | null
  failureStage: SourceModificationFailureStage | null
  exceptionType: string | null
  exceptionMessage: string | null
  stackTrace: string | null
  errors: SourceModificationErrorVO[]
}

export interface ZooKeeperJobVO {
  jobName: string
  jobPath: string
  displayName: string | null
  running: boolean | null
  statusCode: string | null
  statusMessage: string | null
  detailInfo: string | null
  scn: string | null
  scnUpdateTime: string | null
  scnStale: boolean | null
  scnStaleThresholdHours: number | null
  scnStaleDurationSeconds: number | null
  readStatus: string
  warnings: string[] | null
  sourceModification: SourceModificationVO | null
}

export interface SourceModificationDetailSnapshot {
  jobName: string
  sourceModification: SourceModificationVO
}

export interface ZooKeeperClientVO {
  clientName: string
  clientPath: string
  online: boolean | null
  ip: string | null
  statusCode: string | null
  statusMessage: string | null
  detailInfo: string | null
  updateTime: string | null
  pid: string
  instanceId: string
  startTime: string
  readStatus: string
  warnings: string[] | null
  jobs: ZooKeeperJobVO[]
}

export interface ZooKeeperClientMonitorResponse {
  refreshedAt: string | null
  source: string
  partialFailure: boolean
  zkUnavailable: boolean
  selectionReset: boolean
  warnings: string[]
  clientOptions: string[]
  clientDescriptions: Record<string, string | null>
  appliedClientIds: string[]
  clients: ZooKeeperClientVO[]
}

export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  timestamp: string
}

export interface ZooKeeperHealthResponse {
  connected: boolean
  connectString: string
  rootPath: string
  checkedAt: string
  errorMessage: string | null
}
