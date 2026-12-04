# CDC 节点状态接口

本文按仓库 `c76364e` 的控制器、服务和响应对象记录现行接口。两个 GET 都无请求体和查询参数，返回公共 `ApiResponse<T>`（`code`、`message`、`data`、`timestamp`）。正常返回的业务码为 200，连接状态和读取告警位于 `data` 内。

## GET /api/monitor/zookeeper/clients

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

## GET /api/monitor/zookeeper/health

节点状态页和故障监控页均调用本接口检查平台与 ZooKeeper 的连接。返回 `connected`、`connectString`、`rootPath`、`checkedAt` 和 `errorMessage`。检查返回未连接时，`connected=false`，错误说明为“ZooKeeper 未连接”；检查抛错时也返回 false，并携带异常消息。调用方应读取 `data.connected` 判断连接状态。

## 实现依据

- [控制器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/controller/ZooKeeperMonitorController.java)、[聚合与状态判定](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/service/impl/ZooKeeperMonitorServiceImpl.java)、[后端响应对象](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/vo)
- [前端请求](../../../frontend/src/api/monitor.ts)、[前端类型](../../../frontend/src/types/monitor.ts)。前端当前把 `online` 声明为 `boolean`，后端实际允许 `null`；消费方需保留未知状态。
