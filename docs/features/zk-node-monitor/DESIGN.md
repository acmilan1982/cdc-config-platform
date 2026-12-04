# ZooKeeper 节点监控详细设计

本文按仓库版本 `c8fc18c` 记录管理平台读取 ZooKeeper 的行为。连接和根路径由[环境基线](../../baseline/ENVIRONMENT.md)定义。平台仅查询节点，监控范围为根路径下的 `clients`。本功能排除 `servers`，已废弃的 Job `signals` 节点也不参与查询。

## 路径与字段

下表以 `/bsoft-cdc/clients/{client}` 为相对路径起点。后端枚举实际客户端和任务子节点，使用节点名作为标识。采样中的实例名、节点数和状态码仅是历史观测值。

| 相对路径 | 用途与读取行为 |
|---|---|
| 当前客户端节点 | 每个直接子节点表示一个客户端进程，名称来自目录枚举。 |
| `alive` | 客户端会话临时节点。先独立检查是否存在，存在时再读取 JSON 中的 pid、instanceId、startTime。 |
| `ip` | 读取 JSON 的 ip 字段。节点缺失或内容无法解析时附客户端告警。 |
| `status` | 读取 code、description、detailInfo、updateTime。状态码取上报值，detailInfo 可为普通文本或多行堆栈，其内容不参与客户端或任务运行状态判定。 |
| `jobs` | 枚举该客户端的采集任务。允许列表为空。 |
| `jobs/{job}` | 任务自身的 JSON 可包含 dataSourceOrg。去除首尾空白后用作展示名；缺失、空白或解析失败时使用任务节点名，标识仍为原节点名。 |
| `jobs/{job}/alive` | 单独检查任务临时节点是否存在，据此判断任务运行状态。判断无需读取其内容。 |
| `jobs/{job}/status` | 任务运行时取 code 和 description；持久化的 detailInfo 在离线时仍可读取。 |
| `jobs/{job}/scn` | 持久化进度。快照阶段允许空对象，增量进度使用 scn 和 updateTime。平台读到非空 scn 后才取其更新时间；即使任务已停止，也可展示最后记录的值。 |

上报约定中，alive 随 ZooKeeper 会话生效和消失，无需周期更新。SCN 字段名为 scn，状态码示例不构成完整枚举。读取端对空内容、无效 JSON 或缺字段可能返回空值，具体回退与告警按节点处理。例如 Job 元数据无效时回退展示名，客户端 status 无法解析时附告警。读取端容错不改变上报约定。原始字段说明和样例见[历史数据格式](reports/archive/node-data-format.md)。

## 在线、离线和未知

客户端与任务各检查自己的 alive。仅在查询成功且确认节点不存在时判定离线。检查抛错时保留未知状态并记录告警。状态判定不依赖 status.code、时间戳、任务数量或 SCN 是否存在。已上报的 SCN 和异常详情与当前运行状态分别返回。

| 检查结果 | 客户端 online 或任务 running | 当前状态字段 |
|---|---|---|
| 存在 | true | 从相应 status 读取 code 和 description |
| 确认不存在 | false | 状态码为双短横线，说明为“未运行” |
| 检查抛错 | null | 状态码为双短横线，说明为“状态未知”，附读取告警 |

[需求基线](REQUIREMENTS.md)规定了判定依据，[接口基线](API.md)记录响应字段和 SCN 时间告警逻辑。当前前端卡片按 online 的布尔值显示和计数，未知客户端可能显示为离线，详见[界面基线](UI.md)。SCN 更新时间提示按需求 §5.3 执行：只对已确认在线的任务计算时间差，超过阈值时提示，任务在线状态仍由其 alive 节点决定。

## 实现与验证依据

- [只读客户端](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/client/ZooKeeperReadOnlyClient.java)、[服务聚合](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/service/impl/ZooKeeperMonitorServiceImpl.java)和[JSON 解析器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/parser/NodeDataParser.java)。
- [服务测试](../../../backend/src/test/java/com/bsoft/cdcconfig/monitor/zookeeper/service/ZooKeeperMonitorServiceTest.java)包含 alive 缺失、任务 alive 检查失败、空 SCN、展示名回退及详情保留等用例。
