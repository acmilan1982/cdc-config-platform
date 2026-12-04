# 故障监控只读接口

以下七项均使用 GET，路径相对于 `/api/job-failure`。成功响应使用公共 `ApiResponse<T>`，业务内容位于 `data`，外层含 `code`、`message`、`timestamp`。下表依据[后端控制器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/controller/JobFailureController.java)、[前端调用](../../../frontend/src/api/jobFailure.ts)和[响应类型](../../../frontend/src/types/jobFailure.ts)。

| 接口 | 路径 | 参数与返回的 data |
|---|---|---|
| API-1 当前概览 | `/summary` | 无参数。返回 `JobFailureSummaryVO[]`，包括客户端、数据源标识及展示信息、在线状态、最近故障和恢复时间、重启次数。页面使用当前配置行和 ZK 状态快照。 |
| API-2 最近故障 | `/latest/{clientId}/{dataSourceId}` | 两个路径参数指定逻辑 Job。返回最近的 `FaultProcessDetailVO`；没有可用过程时报业务错误。 |
| API-3 分页历史 | `/history/{clientId}/{dataSourceId}` | 路径指定逻辑 Job。可选查询参数 `startTime`、`endTime` 格式为 `yyyy-MM-dd'T'HH:mm:ss`，按首次故障时间筛选，包含指定端点。返回 `PageResult<FaultProcessSummaryVO>`，按首次故障时间倒序；默认 `pageNum=1`、`pageSize=20`，超过末页返回空 records。 |
| API-4 指定过程 | `/process/{faultRootId}` | 路径传根事件 ID。返回 `FaultProcessDetailVO`，含 `jobChain`、`mainChainEvents`、`excludedEvents`、`handleTimeline`、过程结果及 `anomalies`。 |
| API-5 长文本 | `/clob/{faultRootId}/{clobField}/{recordId}` | `FAILURE_EVENT_FAILURE_DETAIL` 对应事件 ID，`FAILURE_HANDLE_LOG_ERROR_DETAIL` 对应处理日志 ID。校验记录属于该过程后返回 `ClobDetailVO`；`contentLength` 是原文的 Java 字符串长度，超过 65535 时正文截断并设置 `truncated`。 |
| API-6 历史概览 | `/history/summary` | 可选查询参数 `clientId`。返回当前启用客户端配置下的 `FaultHistorySummaryVO[]`，含今日、近 7 天、近 30 天次数、最近故障时间和处理结果。仅读数据库。 |
| API-7 完整历史列表 | `/history/list` | 查询参数 `clientId`、`dataSourceId`、`range`。页面传 `TODAY`、`LAST_7_DAYS` 或 `LAST_30_DAYS`；服务端对空范围默认今日。校验当前配置归属，返回窗口内全部 `FaultProcessSummaryVO[]`，无分页参数或分页包装。首次故障时间倒序，同时间按根 ID 升序。 |

## 下钻与失败处理

详情和历史摘要保留数值 ID，并提供精确文本字段。页面使用 `faultRootIdText` 下钻到指定过程；长文本按记录类型使用 `eventIdText` 或 `logIdText`，避免大整数经 JavaScript 数值转换丢失精度。历史列表只需摘要，长文本由 API-5 按需读取。

下列为响应中的业务码。详细定义见[错误码](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/exception/JobFailureErrorCode.java)。历史列表与分页接口的查询模型分别见[自然日列表查询](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/query/FaultHistoryListQuery.java)和[分页历史查询](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/query/HistoryQuery.java)。

| 业务码 | 触发条件 |
|---|---|
| 40402 | 最近故障查询找不到指定逻辑 Job 的故障记录 |
| 40401 | 指定故障根不存在或已被排除 |
| 40005 / 40006 | 长文本字段类型不支持 / 指定记录不属于该过程 |
| 40007 / 40403 | 自然日范围非法 / 数据源不在该客户端当前配置中 |
| 50010 | 当前概览依赖的 ZooKeeper 状态不可用；页面进入重试流程 |

各页面如何选用接口见[功能 README §8–9](./README.md)，历史窗口及过程计算见[详细设计](./DESIGN.md)。
