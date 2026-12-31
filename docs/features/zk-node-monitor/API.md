# CDC 节点状态｜节点列表接口契约

> 2026-12-31 · R3 负责人批准修订 · 基线 `APPROVED` · 当前实现 `IMPLEMENTED_PENDING_REVIEW` · R3 待执行 · 正式验收 `NOT_RUN`
>
> 项目负责人已批准[阶段 4 草案](https://github.com/acmilan1982/cdc-config-platform/commit/622b058abd561ff7581d932a4b07c97f0c05d84f)及 D01～D05 修订。依据 [已批准需求](REQUIREMENTS.md) 和 [验收清单](ACCEPTANCE.md)，基准 [1f8051c](https://github.com/acmilan1982/cdc-config-platform/commit/1f8051cc289e3ab1dd5f3f1904420ce8cd296b51)。返回[功能入口](README.md)。

## 1. GET /api/monitor/zookeeper/clients

沿用监控访问权限。无请求体，响应 Cache-Control 为 no-store。可选参数 clientId 为重复字符串键，每项单独 URL 编码。例如 `?clientId=A&clientId=B`。读取原始参数数组，按解码后的 ID 精确去重，不做逗号拆分。全部省略该键，禁止用空串或特殊 ID 表示全部。显式空白项返回 400。未命中启用配置的非空 ID 按 R72～73 处理，绝不直接用请求值拼 ZK 路径。

首次、查询、手动、自动、重试采用相同契约。只读且无业务写入，重复调用可触发下一轮异步采样。前端沿用 10 秒 HTTP 超时，无透明重试。超时不撤销已提交任务。节点页不再请求 GET /api/monitor/zookeeper/health，保留其现有契约供故障监控使用。无新增轮询接口。

## 2. 响应

沿用 ApiResponse，code 是整数，message 为字符串，timestamp 为平台 LocalDateTime 的 ISO 字符串。成功 HTTP 200、code 200、message 为 success。所有 ID、PID、SCN 为字符串，时间展示到秒，布尔值不得按真假简写丢弃 null。成功 data 如下。

|字段|类型与含义|
|---|---|
|clientOptions|保留字符串数组，所有启用探针 ID 升序，前端另加“全部”|
|clientDescriptions|新增必返对象，键为全部候选的原始 CLIENT_ID，值为 CLIENT_DESC 字符串或 null。无候选返回 `{}`。按自有键读取，空白或缺失时只显示 ID。不得把描述拼入请求值|
|appliedClientIds|字符串数组，具体选择返回有效交集的升序列表，空数组代表动态全部|
|selectionReset|布尔，传入具体选择且全部失效时为 true，含空候选场景|
|clients|实际范围内的卡片数组，按 clientName 升序。统计由前端据此计算|
|source、refreshedAt|字符串，前者只标识 ZK clients 根路径，后者为本轮成功聚合时间|
|zkUnavailable、partialFailure、warnings|整体故障时两标志为真，clients 为空，refreshedAt 为 null，前端优先转错误页。局部状态错误可汇总 partialFailure，仅在对应文字提示。源库错误独立放在对应行|

clientName 和 jobName 保留原始 ID。任务 displayName 只取配置 DATA_SOURCE_ORG，空白或无值返回 null。jobs 按 jobName 升序。保留节点路径、ip、状态码、说明、detailInfo 及上报时间等原字段。探针 detailInfo 只取探针 status.detailInfo。pid、instanceId、startTime 缺失用 `--`。online 与 running 取 true、false 或 null，分别代表确认存在、确认不存在、局部无法判定。

- 复用各自的 warnings 字符串数组传递具体原因。探针或任务存在性无法判断时该对象 readStatus=ERROR，探针前端显示未知，任务 statusMessage 为“状态获取失败”。确认存在但任务 description 不可用时 running=true、readStatus=PARTIAL、statusMessage 为“状态获取失败”。以状态及错误字段判别，不能仅按文案匹配。
- 确认任务未运行返回“未运行”。探针根正常缺失时 online=false、任务 running=false，均 OK、warnings=[]。普通字段缺失、SCN 解析失败等按需求 §11 占位，不单独触发 PARTIAL、warnings 或 partialFailure。任务错误不得污染探针详情。

scn、scnUpdateTime 可空。无 SCN 两者均空，时间无效只清时间。超时计算不受 online 或 running 限制。scnStale 仅 true 提示，false 或 null 不提示。scnStaleThresholdHours 和 scnStaleDurationSeconds 为可空整数，单位分别为小时和秒。每项任务增加必返对象 sourceModification。保留无参调用，列表成员来源和失联语义改变，前后端配套发布。

## 3. sourceModification

status 必填，其他标量无值返回 null，errors 无错误返回空数组。只传同一结果的字段。latestModifiedTime、queryEndedAt、failedAt、refreshedAt 统一为 yyyy-MM-dd HH:mm:ss，时间来源见 [DATABASE](DATABASE.md)。

|status|非空业务字段|含义|
|---|---|---|
|PENDING|无|无终态且已占用|
|NO_SUBSCRIPTION|无|没有有效订阅记录|
|SUCCESS|queryEndedAt|latestModifiedTime 有值为匹配最大时间，null 为成功无记录|
|PARSE_FAILED|failedAt、errors|清单异常，未接触源库|
|FAILED|reason 及一个事件时间|已尝试连接或执行取 queryEndedAt，参数、提交等前置失败取 failedAt|

reason 为简短分类原因，区分地址、端口、服务名、凭据类型、类型不支持、连接、权限、执行、超时和提交失败。D03-04 要求连接参数校验一次返回全部原因，沿用 reason 字符串，每条独占一行，以 LF 分隔，errors 保持空数组。队列满返回“后台查询任务队列已满”。连接、读取及 SQL 超时按可识别的阶段给出原因，无法确定时说明超时，不猜测。解析失败的 errors 按订阅记录 ID 和原位置排序。每项含字符串 sourceId、subscriptionId、field、code、reason，另含可空字符串 excerpt（原始错误项）及可空整数 position。整条清单为空时 position 为 null，excerpt 保留原字段（数据库 NULL 对应 null，其他原样），展示时注明整条为空。

R2 新增字段均随当前 sourceModification 返回，未适用时为 null。FAILED 必填 failureStage，取 CONFIG（参数）、SUBMIT（调度）、CONNECT（连接）或 QUERY（执行），无法判断阶段时用 UNKNOWN。PARSE_FAILED 继续使用 errors。配置项数由非空 reason 行数确定，解析项数由 errors.length 确定，均不按堆栈换行计数。

exceptionType、exceptionMessage、stackTrace 为可空字符串。实际捕获的调度、连接、查询异常分别给出完整类名、原始消息、完整堆栈（含 Caused by）。校验结果无异常时不得模拟堆栈。源库标识取任务 jobName，解析行另含 sourceId。无独立详情请求。R2 取消本模块诊断文本替换，注重保留原文和换行，不另加密码等连接配置列。全局 HTTP 错误仍按 §4，行内失败不转成请求失败。

解析失败的任务字段示例

```json
{
  "status": "PARSE_FAILED",
  "latestModifiedTime": null,
  "queryEndedAt": null,
  "failedAt": "2026-12-29 10:02:03",
  "reason": null,
  "failureStage": null,
  "exceptionType": null,
  "exceptionMessage": null,
  "stackTrace": null,
  "errors": [
    {
      "sourceId": "S",
      "subscriptionId": "SUB1",
      "field": "DATA_SOURCE_TABLE",
      "position": 3,
      "code": "E29",
      "excerpt": "S.HIS.",
      "reason": "缺少表名"
    }
  ]
}
```

## 4. 失败与验收

|HTTP / code|返回与调用方行为|
|---|---|
|200 / 200|配置读取成功。先判 zkUnavailable，为真则按 ZK-R02 处理，不应用候选、结果或成功时间。正常空态、局部异常及源库失败按字段展示|
|400 / 400|参数无效，data 为 null，不访问配置或下游|
|503 / 50301|配置数据加载失败，data 为 null，进入公共错误页并停止计时|
|500 / 500|其他未预期错误，data 为 null，仅给安全摘要|

配置失败由专用异常映射，前端核对 HTTP 和业务码，不能把网关 503 或网络中断误判为配置异常。请求设置 skipGlobalErrorPopup，由页面统一反馈。连接后端失败或 HTTP 超时也进入错误页。重新加载只发一次无 clientId 请求。请求和错误恢复见 [UI](UI.md)，快照与准入见 [DESIGN](DESIGN.md)。

对应 AC01～10、AC15～32、AC62～79、AC83～86、EX13～17、EX24～34、G-E～J。核对重复键、缺省与失效、布尔空值、失败时间互斥、描述映射及诊断原文一致性。

---

## 附录 变更前实现记录

以下保留旧版原文以便追溯。本轮目标以附录前的批准正文为准，旧记录不作为本轮验收依据。

## CDC 节点状态接口

本文按仓库 `c76364e` 的控制器、服务和响应对象记录现行接口。两个 GET 都无请求体和查询参数，返回公共 `ApiResponse<T>`（`code`、`message`、`data`、`timestamp`）。正常返回的业务码为 200，连接状态和读取告警位于 `data` 内。

### GET /api/monitor/zookeeper/clients

CDC 节点状态页调用本接口，只读聚合客户端及其采集任务。客户端按名称升序，各客户端的任务按任务名升序。

| 层级 | 字段与语义 |
|---|---|
| 响应 | `refreshedAt` 为本次查询时间，`source` 标识 `/bsoft-cdc/clients`；`clients` 是客户端数组，`partialFailure` 和 `warnings` 描述整体读取情况。 |
| 客户端 | `clientName`、`clientPath`、`online`、`ip`、`statusCode`、`statusMessage`、`detailInfo`、`updateTime`、`pid`、`instanceId`、`startTime`、`jobs`。离线或 alive 检查失败时后三个进程字段返回 `--`。 |
| 任务 | `jobName`、`jobPath`、`displayName`、`running`、`statusCode`、`statusMessage`、`detailInfo` 及下述 SCN 字段。展示名优先使用去除首尾空白的 `dataSourceOrg`，缺失时回退为任务名。 |
| 局部读取 | 客户端和任务各自携带 `readStatus`（`OK`、`PARTIAL`、`ERROR`）及 `warnings`。根下的客户端路径不存在或整体读取抛错时，返回空列表、`partialFailure=true` 和告警。单项构造失败时保留该项的错误记录并继续读取同级项；调用者也应查看任务自身的告警。 |

**当前运行状态**由各自的 alive 节点决定。客户端字段为 `online`，任务字段为 `running`。

| alive 检查结果 | 布尔字段 | 状态码与说明 |
|---|---|---|
| 存在 | `true` | 读取持久化 status 节点中的 code 和 description，字段可能为空。 |
| 不存在 | `false` | `--`、未运行 |
| 检查抛错 | `null` | `--`、状态未知，并记录告警 |

`detailInfo` 和 SCN 可在离线时展示上次上报值。快照阶段 SCN 为空时，`scn` 和 `scnUpdateTime` 均为空。运行中的任务有可解析的更新时间时，后端以秒计算 `scnStaleDurationSeconds`；非负耗时严格超过 `scnStaleThresholdHours` 对应的秒数时才将 `scnStale` 设为 true。其余路径允许该标记为空。

### GET /api/monitor/zookeeper/health

节点状态页和故障监控页均调用本接口检查平台与 ZooKeeper 的连接。返回 `connected`、`connectString`、`rootPath`、`checkedAt` 和 `errorMessage`。检查返回未连接时，`connected=false`，错误说明为“ZooKeeper 未连接”；检查抛错时也返回 false，并携带异常消息。调用方应读取 `data.connected` 判断连接状态。

### 实现依据

- [控制器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/controller/ZooKeeperMonitorController.java)、[聚合与状态判定](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/service/impl/ZooKeeperMonitorServiceImpl.java)、[后端响应对象](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/vo)
- [前端请求](../../../frontend/src/api/monitor.ts)、[前端类型](../../../frontend/src/types/monitor.ts)。前端当前把 `online` 声明为 `boolean`，后端实际允许 `null`；消费方需保留未知状态。
