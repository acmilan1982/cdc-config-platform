# CDC 节点状态｜聚合与异步调度

> 2026-12-29 · ZK-NODE-MONITOR-DESIGN-APPROVAL-001 · 设计基线 `APPROVED` · 本轮实现 `NOT_STARTED` · 验收执行 `NOT_RUN`
>
> 项目负责人已批准[阶段 4 草案](https://github.com/acmilan1982/cdc-config-platform/commit/622b058abd561ff7581d932a4b07c97f0c05d84f)及 D01～D05 修订。依据 [已批准需求](REQUIREMENTS.md) 和 [验收清单](ACCEPTANCE.md)，基准 [1f8051c](https://github.com/acmilan1982/cdc-config-platform/commit/1f8051cc289e3ab1dd5f3f1904420ce8cd296b51)。返回[功能入口](README.md)。

## 1. 一次页面请求

管理平台单实例负责查询。沿用现有监控访问权限、路由和只读客户端，不修改同步进程、Kafka 或故障监控。四个入口及重试共用 [clients 接口](API.md)，节点页取消前置 health 调用。同步耗时由配置读取、范围内 ZK 访问及组装决定，医院 Oracle 查询不在请求线程执行。

1. 校验重复键参数，按 [数据库设计](DATABASE.md) 在同一快照内完整取出三表数据。读取或释放事务失败立即返回配置失败，不访问 ZK、不读写结果槽、不提交新任务。先前工作照常结束。
2. 配置服务构造全部启用候选，求生效范围，生成有序卡片与任务骨架。没有启用探针时直接成功返回空列表。无任务的探针仍取自身状态。
3. 只对骨架中的原始 ID 读取 ZK。捕获整体及局部异常后继续组装。即使全局失联，也按同一骨架取修改时间。
4. 按源库 ID 在本次请求内去重，每个源库取一次结果并尝试调度。将同一份不可变展示结果分发至对应各行。ZK 的任务状态仍按各自路径独立读取。
5. 写入本次响应的刷新时间，返回候选、生效条件、卡片与告警。[页面](UI.md)只在下一次正式请求取新结果。无定时采集、配置变更通知、临时轮询或推送。

## 2. ZK 补充状态

在配置根下拼接 clients/{clientName} 及 jobs/{jobName}，每个 ID 必须是合法单路径段。非法段禁止拼接访问，受影响状态未知。忽略额外 ZK 节点。路径、ip、alive、status、SCN 的原字段对应见附录。保留任务 dataSourceOrg，缺失用配置机构、名称，再回退 jobName。

探针和任务各自用能传递异常的 nodeExists 检查 alive，避免把异常折成 false。确认缺失才返回 false，存在为 true，失联、超时或检查失败为 null。普通字段读取失败只附脱敏告警，保留已判断的状态和可读的历史值。全局不可用时停止重复探测，未能判断的项为未知。父级离线不代替任务判断。状态、SCN、源库结果相互独立。

保留原 SCN 字符串和上报时间。仅 running 为 true、有 SCN 且更新时间可解析时计算秒差。严格超过 CDC_MONITOR_SCN_STALE_THRESHOLD_HOURS × 3600 才提示，默认 24 小时。未来、相等及无效输入不提示。

## 3. 共享结果和防重

单例调度器用 ConcurrentHashMap 按 DATA_SOURCE_ID 保存最近终态和可空占用令牌。令牌仅标识任务归属，不是配置版本。无最小间隔、TTL 或上次成功副本。重启丢弃全部。配置和解析结果均不进入共享缓存。

|事件|原子操作与返回|
|---|---|
|请求发现已有占用|取最近终态，无终态返回 PENDING。无需等待，也不登记后续任务。|
|空闲|在 compute 内同时保存旧结果引用和占用令牌。退出临界区再提交。提交成功返回取得的旧结果或 PENDING，即使任务已快速完成。|
|提交拒绝或抛错|持令牌将失败及时间写入并释放，当前请求直接返回该失败。其他源库继续。不原地重试。|
|排队、解析、连接及执行|保持占用。仅任务本身持有所需配置副本与清单原文，按数据库设计处理。|
|任务结束|关闭资源后在 finally 中核对令牌并一次替换为新终态和空令牌。异常路径也生成失败结果，防止永久占用。|

队列等待也计入占用。锁内不做 I/O。并发请求到达的先后不保证得到相同快照。终态含无订阅、解析失败、查询失败、空值和有值，全部覆盖旧结果。无历史最大值。停用、删除或改连不会取消在途任务。相同 ID 可能暂显原库结果，下一次取得执行机会才用新配置。跨实例防重不在本轮范围。

## 4. 容量、恢复和诊断

D01-01～04、D02-01～05、D04-03。实施时在后端 application.yml 的现有层级下合并以下固定值，不增加环境变量占位符、热更新或页面入口。修改后重启生效。仅作用于本功能的异步源库任务。

```yaml
cdc:
  monitor:
    source-modification:
      pool-size: 10
      queue-capacity: 200
      connect-timeout-ms: 5000
      read-timeout-ms: 10000
      query-timeout-seconds: 5
      table-batch-size: 500
```

核心与最大线程数均取 pool-size，线程名前缀为 cdc-source-modification-。采用专用固定 10 个工作线程、容量 200 的有界队列、AbortPolicy。典型 50 个独立源库约五批，最多同时占用 10 个源库连接。大量测试数据可能拒绝提交，按 E30～E34 提示。禁止请求线程代跑。连接、读取和 SQL 限制见 [DATABASE](DATABASE.md)。遇到阻塞记录耗时，即使前端超时或取消也要等实际任务结束再释放。

停机先停止接收、限时等待，再取消未启动工作并按令牌清理，运行项在退出时清理。回退时前后端配套恢复旧版本并重启，内存结果自然消失，无库表回滚。沿用现有日志，记录请求标识、各阶段耗时、范围计数、脱敏源库标识、队列深度、去重及拒绝次数、失败阶段。禁止凭据、连接串、清单原文、原始异常和 SQL 外泄。

## 5. 复核和验证入口

- AC01～11、AC65～79、G-A、G-D～H 核对访问范围、三态及页签生命周期。
- AC12～26、AC48～64、AC80～86、EX30～34 用可阻塞任务验证原子准入、失败释放和旧配置写回。
- AC27～47、EX01～29、G-B、G-C、G-I、G-J 核对关联、严格解析、零连接和浮层定位。

补充验证按批准设计执行，正式验收状态保持不变。

- D01、D02。阻塞工作线程并填满队列，验证拒绝、失败覆盖及释放。分别模拟连接、读取和 SQL 超时，确认不自动重试且实际结束前不重入。
- D03。空订阅、坏清单和多项连接错误交叉组合，核对优先级、零连接和同类错误完整展示。
- D04。按去重后 500、501、1200 对核对 1、2、3 批。模拟第二批失败，确认第三批未执行，首批结果丢弃。
- D05。使用存在时差的样本验证无换算、无新增告警及 SCN 阈值边界。现场核对见 [数据库设计](DATABASE.md)。

---

## 附录 变更前实现记录

以下保留旧版原文以便追溯。本轮目标以附录前的批准正文为准，旧记录不作为本轮验收依据。

## ZooKeeper 节点监控详细设计

本文按仓库版本 `c8fc18c` 记录管理平台读取 ZooKeeper 的行为。连接和根路径由[环境基线](../../baseline/ENVIRONMENT.md)定义。平台仅查询节点，监控范围为根路径下的 `clients`。本功能排除 `servers`，已废弃的 Job `signals` 节点也不参与查询。

### 路径与字段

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

### 在线、离线和未知

客户端与任务各检查自己的 alive。仅在查询成功且确认节点不存在时判定离线。检查抛错时保留未知状态并记录告警。状态判定不依赖 status.code、时间戳、任务数量或 SCN 是否存在。已上报的 SCN 和异常详情与当前运行状态分别返回。

| 检查结果 | 客户端 online 或任务 running | 当前状态字段 |
|---|---|---|
| 存在 | true | 从相应 status 读取 code 和 description |
| 确认不存在 | false | 状态码为双短横线，说明为“未运行” |
| 检查抛错 | null | 状态码为双短横线，说明为“状态未知”，附读取告警 |

[需求基线](REQUIREMENTS.md)规定了判定依据，[接口基线](API.md)记录响应字段和 SCN 时间告警逻辑。当前前端卡片按 online 的布尔值显示和计数，未知客户端可能显示为离线，详见[界面基线](UI.md)。SCN 更新时间提示按需求 §5.3 执行：只对已确认在线的任务计算时间差，超过阈值时提示，任务在线状态仍由其 alive 节点决定。

### 实现与验证依据

- [只读客户端](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/client/ZooKeeperReadOnlyClient.java)、[服务聚合](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/service/impl/ZooKeeperMonitorServiceImpl.java)和[JSON 解析器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/parser/NodeDataParser.java)。
- [服务测试](../../../backend/src/test/java/com/bsoft/cdcconfig/monitor/zookeeper/service/ZooKeeperMonitorServiceTest.java)包含 alive 缺失、任务 alive 检查失败、空 SCN、展示名回退及详情保留等用例。
