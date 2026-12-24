# 数据同步观测中心 · 功能设计

状态：`APPROVED`。2026-12-07，依据 [R01～R12](REQUIREMENTS.md) 和 [A01～A12](ACCEPTANCE.md) 编制。2026-12-08 负责人确认功能设计无误，审阅版本 `551465e2a0bca97b5bc114ecad32ddd92b887f5f`。该记录为初版设计。展示变更见[现行展示实现](#display-design)。

## 一条日志如何进入大屏

先从 `CDC_SERVER` 取得唯一登记的 `SERVER_ID`，再按该 ID 和 `CONFIG_KEY='server-log-topic-name'` 读取 `CDC_SERVER_CONFIG.CONFIG_VALUE`。登记为 0 条或多条、当前中心端配置缺失、重复或值为空白时，记录具体原因并暂停大屏消费。其他 SERVER_ID 的孤立配置不参与选择。 `LARGE_SCREEN_KAFKA_STATS` 在单实例下消费分区 0，业务消息内的 offset 与日志主题 Kafka record 的 offset 分开使用。日志查询仍走 Oracle。

1. 启动时读取任务开关及批大小，独占单个消费者实例的 poll/seek 操作，关闭自动提交。以 Oracle 中的 NEXT_OFFSET 作为恢复位置。首次定位取 Kafka beginning offset；用主键保护进度行初始化，遇并发创建重新读取胜者的位置。
2. 每批最多处理 BATCH_SIZE 条实际日志。解析 value，resultCode 0/1 分别累加成功/错误。优先采用 targetTime，其次 insertTime；统一转换为 Asia/Shanghai 后从同一时间计算自然日与整点。两者均缺失的有效消息仍更新累计及累计维度。无法解析或无法分类时记录原因、分区和 offset，跳过该条；基础设施故障重试，不能视作坏消息。
3. 按日期、小时及源库和目标库键聚合；累计与每日维度均只写 SOURCE_DATA_SOURCE 和 TARGET_DB。每条有效日志只计一次全局量，保留源库及目标库未识别值规则。
4. 开启 Oracle 事务，以任务、Topic、分区及预期旧位置为条件把 NEXT_OFFSET 推进至本批最后一条已处理或明确跳过的实际 offset 加一。影响行数须为一；随后按稳定键序合并五张结果表的非零增量。每个批次采用同一数据库写入时间戳。任一写入失败整体回滚。全批跳过仅提交进度；空 poll 无写入。
5. 提交后继续消费。回滚、竞争失败、提交结果未知或重启时，先重新读取库内已提交进度，再 seek 并重新聚合；丢弃上次内存批次。超时重试沿用有界退避，诊断日志只记录必要的键、范围和原因。

## 保留边界与运行状态

`NEXT_OFFSET` 是库内保存的下一待读位置。`beginningOffset` 和 `endOffset` 分别为该分区的起点和末端边界。例如最后一条消息的 offset 为 199、末端边界为 200 时，读完后正常保存 200。

| 数据库进度与 Kafka 的关系 | 已确认行为（2026-12-08） |
| --- | --- |
| 无进度行 | 从当前最早仍保留的位置起算，初始 offset 可以大于 0。 |
| `NEXT_OFFSET < beginningOffset` | 记录分区、旧位置、可读起点和丢失区间；以旧位置为条件推进至最早可读位置，再恢复读取。缺口不产生统计增量。 |
| `NEXT_OFFSET == endOffset` | 正常等待新消息，汇总更新时间保持原值。 |
| `NEXT_OFFSET > endOffset` | 暂停该分区并周期告警，等待核查 Topic 或进度记录。 |
| `beginningOffset <= NEXT_OFFSET < endOffset` | 从已保存位置读取。遇保留边界变化重新获取范围，禁止客户端自动重置静默覆盖库内进度。 |

## 首次准备与运行边界

首次 Agent 任务仅连接开发环境，核对大屏相关表、字段、主键、约束及任务配置。Agent 在开发库创建缺失的表并复核实际结构，提供建表 SQL 供生产环境人工执行。正式程序按新任务编码执行业务读写，启动时不检查表结构、不创建表。大屏所有结果查询和写入使用 `LARGE_SCREEN_KAFKA_STATS`；读取此任务在 CDC_STATS_TASK_CONFIG 的启停及批量配置。运行时以当前 Topic、分区 0 和任务编码定位消费进度，无记录即按最早位置初始化，有记录按上表续读。实现时移除专用于 Oracle 日志汇总的调度、读表和水位更新路径，保留日志查询使用的代码。无需迁移、停旧任务、检查或清除旧结果。详见 [DATABASE](DATABASE.md)。

## 请求与一致性

每次请求取一次上海业务时间，以同一日期和小时组装七日、分时和今日数据。采用 Oracle 同一事务级只读快照（例如事务开始时 SET TRANSACTION READ ONLY，所有查询使用同一连接），避免跨查询读到新旧两批。Spring 的 readOnly 提示本身不能证明快照一致。配置清单分别关联当日统计；无启用探针时仍单独查目标库。按接入源库清单中当天错误量大于零的行数产生出错机构数。配置中已移除的源或目标仍可贡献事件总量，清单不追加虚构机构。

## 验证边界

A01～A04、A12 重点验证起点、跨日、跳过、提交前后重启及并发回滚；A05～A11 联合验证接口、时间边界、全量列表和页面状态。位点过期、越过末尾及跨批查询一致性另作设计级测试。上线前核对消费吞吐与生产积压；浏览器刷新频率与后台消费频率独立。

## 全息箭头版 B 前端设计

状态：APPROVED。2026-12-10，负责人按 LARGE-SCREEN-B-DESIGN-APPROVAL-001 批准。视觉与交互见 [UI](UI.md#全息箭头版-b-界面设计)。

| 区域 | 数据来源 |
| --- | --- |
| 标题、当前时间、最近更新时间 | 前端固定标题「数据同步观测中心」、前端北京时间日期及时钟、dataUpdateTime。更新时间为接口值，空值使用占位符。 |
| 今日同步概况 | coreMetrics.todaySuccess、todayError、todaySuccessRate 和 todayErrorInstitutionCount。今日为零走中性环。 |
| 全局采集链路 | coreMetrics.todaySync、cumulativeSync，coverageStats.institutionCount、subscribeTableCount、clientCount、targetDbCount。链路节点和流光是视觉素材。 |
| 源库与目标库 | todaySourceDatabases、todayTargetDatabases 仍返回全量。key 识别行，name 显示名称，totalCount/successCount/errorCount 用于准确条数及详情。源库全量渲染，目标库由前端按视口能容纳的完整行数从头截取。coverageStats.targetDbCount 独立显示接入总数。 |
| 趋势 | sevenDayTrend.date/count，todayHourlyTrend.hour/count/isCurrent。当前与未来以同一份快照确定。 |

- 页面继续负责请求、完整快照替换、可见性和 60 秒轮询，复用在途防重及退出清理。主题及全屏切换只更新视图与图表尺寸。
- 复用项目内 ECharts、打包素材与 Vue 组件。动态图表和列表绑定真实快照，名称用 Vue 文本绑定。
- 本轮复用现有 API 和数据快照，无需 DDL、DML、Kafka 配置调整或统计重算。零值和异常用定向样例补验。
- 专项验收执行 A13～A16，回归 A05～A11 受影响行为。开发环境验证以读取现有快照为主。

## B 版 R2 接入机构清单设计

2026-12-11 负责人批准 R2 设计及契约（LARGE-SCREEN-B-UI-001-R2，审阅底本 e0d56eb953c06d439889e9e8017c1c14ca222355）。实现与验收待执行。

在现有 Oracle 事务级只读快照内独立查询 `CDC_DATA_SOURCE`。仅取 `DATA_SOURCE_ID`、`DATA_SOURCE_ORG`，使用 `FG_ACTIVE = '1' AND UPPER(DATA_SOURCE_CATEGORY) = 'SOURCE'`。复用今日源库明细、三项补零、机构名称回退、排序和排名。用同一清单计算 `institutionCount` 和 `todayErrorInstitutionCount`。

既有启用探针及绑定源库查询继续服务于 `clientCount`、兼容字段 `sourceDbCount` 和订阅表去重计数。订阅表数继续按旧范围与规则计算。R2 复用现有表、事务、接口和 DTO。

## B 版 R3 前端显示设计

- 页面主标题由前端显示「数据同步观测中心」。菜单、路由与 API 的 title 兼容字段沿用既有定义。
- 在大屏前端复用统一格式化函数。输入为接口整数条数，按原值判断 0 与 1～99。其余按每 100 条折算 0.01 万条并四舍五入，可用整数商和余数实现，避免浮点临界误差。固定两位并分组。悬停按原值加千分位和「条」。各项独立换算，合计取接口原值。
- 排名、橙点、错误色、峰值、环形比例、横条和图表几何全部依赖原始数据。刻度从原始整数换算为万条，按 R27 分图处理。未来 null 保持空位且无零值提示。
- 分时空态随有效快照的 todaySync 切换。首次请求失败沿用错误提示，刷新失败保留原快照和过期提示，恢复或跨日后重新判定。零值标注与当前小时标注分层，避免竖线穿字。
- 在现有五列布局的两个连接区域内分别绘制局部 SVG，按节点可见主体中心对齐，使用独立渐变标识。按容器变化重算位置，避免全屏切换、刷新后丢失动画或叠加图层。

## B 版 R4 前端设计

- 在 R3 五列布局中以节点可见主体边缘计算管道起止，排除透明边和光晕。检查独立箭头是否来自图片或 SVG，按实际来源修正。复用原稿动画节奏，处理容器宽度、主题与全屏切换。
- 以有效快照 todaySync 判定分时空态。将文字背景置于虚线上层或按文字实际边界截断线段，避免遮挡坐标或拦截悬停。刷新、跨日和尺寸变化时更新。区分加载、失败、过期快照与真实零值。
- 七日图按原始条数绘制，步长为 10,000 条的正整数倍。最大值低于 10,000 条时纵轴范围 0～10,000 条，仅标 0、1。峰值单独复用 R24 换算后加「万」，避免单位重复。峰值标签按实际标签宽度、峰值位置及绘图区边界动态偏移，使首日、末日与中间日期均完整落在绘图区内，与纵轴刻度净距至少 8px（目标 12px）；数据刷新、窗口缩放及全屏切换后重新计算。
- 分时图仅对有效小时取最大值。按绘图区高度选合适间隔，优先整数万，整数万过稀时选细分步长，最小 1 条。刻度按实际步长保留必要小数，最多四位，避免重复与浮点尾数。未来 null 保持空位。两图悬停均显示精确整数。
- 页头日期与星期取同一自然日（优先接口快照最后一个自然日，缺省星期按该日期推算），统一使用「周一」等星期简称；时间取上海时刻，复用现有计时器。跨日时日期与星期一起更新，避免显示上一自然日的星期。最近更新时间继续取快照 dataUpdateTime。

## Kafka SASL 认证适配

2026-12-14 负责人批准 `LARGE-SCREEN-KAFKA-SASL-001` 技术设计及单后端运行方式（`APPROVED`）。依据 [R29～R36](REQUIREMENTS.md#kafka-sasl-认证适配) 和 [A29～A44](ACCEPTANCE.md#kafka-sasl-认证适配)，实施入口见 [001 提示词](prompts/LARGE-SCREEN-KAFKA-SASL-001.md)。本节替代旧连接配置和双后端联调方式，原统计与进度规则继续有效。

### 配置与部署（R29～R32、R34）

仓库内 `backend/src/main/resources/application.yml` 的目标配置如下。合并到现有 `cdc` 节点，保留其他配置及四项大屏参数原有的环境变量覆盖能力。

```yaml
cdc:
  kafka:
    bootstrap-servers: ""
    security-protocol: SASL_PLAINTEXT
    sasl-mechanism: PLAIN
    username: ""
    password: ""
  large-screen:
    kafka:
      client-id: ${CDC_KAFKA_CLIENT_ID:cdc-config-large-screen-stats}
      poll-timeout-ms: ${CDC_KAFKA_POLL_TIMEOUT_MS:1000}
      alarm-interval-seconds: ${CDC_KAFKA_ALARM_INTERVAL_SECONDS:60}
      retry-backoff-ms: ${CDC_KAFKA_RETRY_BACKOFF_MS:5000}
```

运维在服务运行目录的外置 `config/application.yml` 中配置 `cdc.kafka` 五项，修改后重启。文件只允许服务账号及授权运维读取。若运行目录位于工作树内，实际配置应放到仓库外并使用明确的外置配置路径。真实密码不得进入 Git、命令行、日志或验收材料。SASL_PLAINTEXT 不加密传输。本轮限定该协议和 PLAIN 机制，不允许无认证回退。

移除 `cdc.large-screen.kafka.bootstrap-servers` 和旧的 `CDC_KAFKA_BOOTSTRAP_SERVERS` 占位配置。检查 Spring Boot 属性来源和宽松绑定是否会把旧变量解析为新键。必须用绑定测试证明仅遗留旧变量不会触发连接，必要时限定公共连接配置的属性来源，不能仅删除占位符。仅展示时确保最终地址为空，不使用默认 Broker。任务开关沿用数据库 ENABLED。

开发环境使用 5173 前端和唯一 8080 后端。获批恢复消费后，8080 同时承载管理、历史查询和统计消费，不启动 5201。外置配置变更后先确认没有旧消费者，再重启单实例。回退至只读展示时清空地址并重启，保留统计及位点。

### 类职责和启动顺序

| 组件 | 责任 |
| --- | --- |
| 公共 `KafkaConnectionProperties` | 绑定五项字符串。避免无条件 Bean 校验阻止平台启动，不生成含凭据的字符串表示。 |
| 公共 `KafkaClientPropertiesBuilder` | 按需校验，返回新的客户端属性集合。只组装连接参数，不涉及 Topic、任务或 Oracle。 |
| `KafkaStatsProperties` | 保留四项消费节奏与标识参数，移除地址和相关判断。 |
| `KafkaStatsConsumerStartup` | 按启动条件准备参数，管理单线程、异常分类、日志和资源释放。 |
| `KafkaStatsConsumerEngine` | 复制公共参数并追加专用参数。保留 `DefaultKafkaConsumerFactory`、手动分区 0、String 反序列化、`enable.auto.commit=false`、`auto.offset.reset=none` 及 `max.poll.records=BATCH_SIZE`。 |

1. 在 `ApplicationReadyEvent` 检查地址。空白则暂停，不校验认证、不创建客户端。加载任务配置并先判断 ENABLED，禁用时返回。
2. 校验非空字段和协议组合，保留非空凭据原始字符。使用 `PlainLoginModule` 构造每个客户端独立的 `sasl.jaas.config`，对用户名和密码先转义反斜杠、再转义双引号。不得使用 JVM 全局 JAAS 文件或输出整个属性集合。其余键为 `bootstrap.servers`、`security.protocol`、`sasl.mechanism`。
3. 沿用批大小校验及唯一中心端规则，启动时解析一次日志 Topic。条件满足后启动唯一工作线程。线程已启动、成功取得指定分区边界、位点就绪分别记日志。构造客户端或调用 assign 尚不能证明认证成功，超出末端时不能记录消费就绪。
4. 先成功读取分区 beginning 和 end，再按任务、Topic、分区读取 Oracle 进度。认证失败不初始化或推进位点。无记录、低于起点、等于末端、高于末端均沿用本文“保留边界与运行状态”。已保存位置有效时从该位置继续，禁止以历史快照数值播种。

### 异常、恢复与资源释放（R33～R36）

覆盖构造、分区访问、poll 和运行中重新认证。检查异常类型和包装原因链，优先识别明确的认证、授权及配置错误，避免统一退避循环反复提交错误凭据。

| 场景 | 处置 |
| --- | --- |
| 本地配置缺失、不支持的组合、客户端配置错误 | 只记录字段名和修正建议，暂停消费。 |
| 身份认证失败、SASL 机制不匹配 | 记录认证类别，停止重试，修正配置后重启。 |
| Topic 授权失败 | 指明访问被拒绝及 Topic，提示核对权限，暂停至重启。 |
| 临时网络故障、Broker 不可用、临时超时 | 保持原有退避及恢复机制，恢复时核对已提交进度。 |
| Oracle 提交失败或结果未知 | 沿用原恢复分支，丢弃不确定批次并重读库内位置。既有高位点周期告警不变。 |

工作线程退出时释放消费者，覆盖打开中途失败、正常停机、认证和授权终止路径。关闭可重复调用，停机中断优先退出。异常日志使用安全字段和固定原因，不直接输出可能含凭据的异常文本、堆栈或配置对象。异常只影响消费，不影响管理平台及历史查询。

五表与位点 CAS 同一事务、事件时间归属、坏消息处理、统计口径、Oracle 日志查询、Dashboard API 及 B 版页面不变。无表结构变更或初始化 SQL。001 仅用隔离测试，002 只读验证鉴权、分区边界和库内位点，003 另获批准后方可恢复真实消费及非零对账。

## B 版 R5 设计

- R37 仅修改 LargeScreenLeft.vue 的 `.lsl-center-pct` 字号。成功率计算、精度、零值分支和图表半径不变。
- R38 在现有动画循环内区分静止、顶部停留、上滚、底部停留。按实际可滚动高度判断溢出。悬停冻结位移和剩余停留时间，移出续接。刷新仍按 key 续用悬停，当前 ID 消失则解除暂停。位置仍有效时不因刷新或重复测量重置计时。空列表或不再溢出时归零并停止动画，再次溢出从顶部开始。保留 ResizeObserver、窗口变化重测及卸载清理，避免多个动画循环。
- R39 变更 LargeScreenMapper.selectTargetDataSources 的投影为 DATA_SOURCE_ID、DATA_SOURCE_ORG，保留原类别筛选。LargeScreenServiceImpl.buildTodayTargetItems 将非空白 ORG 写入 name，缺失时用 ID。统计映射与 key 仍用 ID，排序、排名、零值补齐不变。沿用前端 item.name 及 title。不得全局替换 resolveDataSourceName 或改变累计排行、dataFlows、其他模块的名称解析。无表结构、统计写入或 Kafka 配置变更。

<a id="timed-flush-design"></a>
## Kafka 跨批聚合与按时间提交（R40～R46）

2026-12-18 · `APPROVED` · 项目负责人批准 R40～R46 的技术与数据库设计。批准记录编号 `LARGE-SCREEN-KAFKA-FLUSH-DESIGN-APPROVAL-001`，审阅版本 `b7a81c5277c70a130adc5cf0bf4fb555d0ff622e`。实现、验收、开发库依赖核查和 A03 补验待执行。批准范围不含数据库操作或服务切换。

2026-12-21 · `APPROVED` · 负责人批准旧统计退役、统一迁移、参数精度及 Java 兜底规则。以下修订以 `38d939a` 为起点，取代此前冲突条款。实施与正式验收待执行，数据库及服务操作另批。

2026-12-24 最终状态（`LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001`）：本节设计已实现并合入，开发库迁移已完成，测试适配 R1～R3、真实 IT（R6/R8 分轮）、R1 合并验证与 A60 开发强杀已回传；上两句“待执行”为批准时点的历史记录。2026-12-24 负责人最终验收决定：本次功能调整实现状态记为 `IMPLEMENTED_ACCEPTED`，批准本次功能调整验收收口；正式状态以 [ACCEPTANCE](ACCEPTANCE.md#flush-acceptance) 及[收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)为准：A50、A58、A59 为 `PASS`，其余 14 项专项保持 `NOT_RUN`（A03、A48、A49、A51～A57、A60、A61、A63 接受现有验证证据及剩余覆盖缺口、不再安排专项补测；A62 仅取消真实 Oracle 并发竞争专项实测并保留模拟 CAS 等证据；A64 正式取消新旧版本性能对照）。A03 历史子项 `BLOCKED` 保留为历史事实，不再作为当前必须执行的待办；不宣称完成生产部署。

依据 [R40～R46](REQUIREMENTS.md#flush-requirements) 和 [A48～A64](ACCEPTANCE.md#flush-acceptance)，批准基准 `05009fc664eec66e614cca82a35e485fe9b01f3d`。本节取代前文“每个非空批次立即提交”和“空 poll 无写入”的相应语义。保留消息分类、SASL、单分区、边界处置和查询规则。配置及事务细节见[数据库设计](DATABASE.md#timed-flush-database)。

### 配置加载与旧链路清理（A48～A50）

1. 显式读取唯一的 `LARGE_SCREEN_KAFKA_STATS` 行。缺行、重复或 ENABLED 为空或超出 0/1 时记录脱敏错误，仅阻止该统计任务启动。禁用时不创建消费者。
2. 实体用可空 `Integer` 接收两个 `NUMBER(9,0)` 字段。以 Oracle 实际存储值为准，先判空再拆箱。批量为空用 100，否则限制在 100～10000。间隔为空或小于 10 用 60，否则最多 3600 秒。数据库省略列的默认值分别为 5000、60。
3. 加载器一次生成不可变运行配置，向 `max.poll.records` 和单调计时逻辑传入生效的 int 值。移除旧批量上限及遇空即拒绝的逻辑。每个调整项输出一次 WARN，含原值、字段、范围和生效值。成功加载后 INFO 输出任务编码、开关及两个生效值。禁止回写配置、循环内重复告警或打印凭据。
4. 只清理经核实属于旧扫描任务的残余调度、读取、映射、配置及测试。去掉五个旧列的实体属性，核验实际 SQL。保留共享统计逻辑、日志查询、Kafka 消费和 A03 隔离证据。迁移顺序见数据库设计。

### 运行模型

唯一消费线程持有一个待提交区间。P 为 Oracle 已确认的 NEXT_OFFSET，Q 为内存下一待读位置。正常状态下 P ≤ Q，五组增量仅对应已处理区间 [P,Q)。记录数从实际消息累计，不使用 Q−P 代替。即使所有消息均跳过，只要 Q>P 就有待提交进度。页面始终查询 Oracle 已提交快照。

| 组件 | 变更及责任 |
|---|---|
| StatsTaskConfigEntity、KafkaStatsConfigLoader、KafkaStatsTaskConfig | 按上节区分严格校验和参数兜底，重启后才重新加载。 |
| KafkaStatsConsumerStartup | 保持单线程，在工作线程开始时记录计时起点。关闭时停止循环、释放消费者，不新增提交回调。 |
| KafkaStatsConsumerEngine | 管理 P、Q、待提交增量、计时与恢复状态。原 currentOffset 的读位置语义对应 Q，CAS 只使用 P。重启从库内进度定位，禁用 Kafka 自动提交。 |
| KafkaBatchAggregator、KafkaBatchAggregationResult | 先聚合本次 poll，再将五组同键计数逐项相加，连同成功、错误和双空时间等计数一起累计。避免共享可变数组，跨批计数使用 long，检查溢出。跨小时和跨日不切断区间。 |
| KafkaStatsBatchService、KafkaStatsResultWriter | 复用现有 Spring 事务代理及稳定键序，提交整个区间一次。每个有增量的键在本次提交中仅合并一次，不引入异步写入或更换 JDBC 执行方式。 |

### 消费线程的一轮（A49～A57）

1. 使用可注入的单调时间源，生产使用 System.nanoTime() 的差值。计时起点为消费线程开始运行时，正常提交成功后取完成时刻。间隔按秒转换，事件时间、Oracle 写入时间和页面时钟均不参与到期判断。首次定位和过期缺口修正独立处理，不刷新统计计时。
2. 先处理恢复或暂停状态。正常时取得分区边界。Q 在可读范围内且小于末端时从 Q 读取，单轮至多一次 poll，最多 BATCH_SIZE 条。先完成本次解析和合并，再将 Q 推进到最后一条已处理或明确跳过的实际 Kafka offset 加一。异常中断导致增量完整性不确定时废弃整个待提交区间并恢复，禁止对半合并结果继续累加。
3. 非空批处理完成、空 poll、Q 等于末端均经过同一个到期检查点，然后才按原空闲规则等待。判断条件为 Q>P 且已过时间大于等于配置间隔。无进度变化不写库、不重置计时。到期时只提交一次，不按逾期次数补写。不增加定时器和数量阈值。
4. 同步调用 commitBatch(P,Q,增量)。成功返回后设 P=Q，清空已提交增量，重置计时，包括仅推进坏消息位点的成功提交。新一轮从 Q 继续。事务外不另行保存消费位点。

例如，P=100，前两批完成后 Q=115。第 59 秒依然只在内存中累计。若第 63 秒处理到 offset 119，首次到期检查提交 [100,120)。若一直没有新消息，则第 60 秒后首次空闲检查提交 [100,115)。若启动后已空闲两分钟，首个非空批处理完即可提交。

### 提交异常、重启与越界（A58～A62）

| 事件 | 后续行为 |
|---|---|
| CAS 未命中、事务回滚或提交结果未知 | 保存原 P、目标 Q 和失败阶段用于诊断，废弃未确认增量，进入 RECOVERING。不得把旧增量直接再次提交。先读 Oracle，失败则退避，恢复期间不 poll、不写统计。 |
| 恢复读返回 S | 重新核对分区范围。S=P 时从 P 重放；S=原 Q 时从原 Q 续读，先前区间不再合并，并以确认时刻恢复计时。其他有效位置也以库内 S 为准。统一令 P=Q=S 并重新定位；回滚本身不重置成功计时。位点缺失按原初始化规则处理。 |
| Q 等于末端且 P<Q | 这是追平但有待提交记录，仍执行到期检查。仅因 Kafka 起点越过 P 而 Q 仍有效时，不丢弃已在内存中完整聚合的记录。若此时进程终止，已过期的数据可能无法重放。 |
| Q 低于起点、高于末端或 poll 抛出位点越界 | 隔离旧增量，重读库内位置和分区边界，不在同一轮再次 poll。S 低于起点时记录缺口并 CAS 推进至起点，不给缺口补造统计。S 高于末端时暂停告警，禁止重置。等于末端等待。恢复或补位失败仍须先重读。 |
| 终止或重启 | 无关闭时强制提交。未提交内存状态随进程消失，新实例仅依赖 Oracle 位点和仍可读的 Kafka 数据。正常关闭与直接 kill 均不得主动提前推进进度。 |

### 验证和运行边界（A48～A64）

- 以可控时间和多轮消费测试到期前后、全坏消息、尾批、无数据及长时间空闲。用独立快照核对 CAS 和五表，覆盖提交前各失败点、提交后调用方异常、重启、保留边界移动及恢复读失败。不得把单元测试跳过当作真实验证通过。
- 对比同一组实际 poll 切片和输入，确认最终统计、位点一致且正常统计提交次数减少。记录 SQL 次数、耗时、吞吐量、实际消息数与不同键数量。内存受统计键基数影响，追赶跨多日积压时关注峰值和故障重放成本。每轮只保留本次解析数据和区间聚合，禁止跨轮保存原始消息列表。
- API 与 UI 核对结论：沿用 [Dashboard 接口](API.md) 与[页面行为](UI.md)。dataUpdateTime 仍取已提交汇总结果时间，单独推进位点不改变它。间隔不保证端到端延迟，页面可见时仍每 60 秒刷新，隐藏暂停、恢复立即刷新。无新接口、菜单或配置页面。
- 原 A03 R3 暂缓。后续将测试预期从单次 poll 改为完整提交区间，保留各次 poll 证据。先解决拦截时序、异常链、失败停止、Oracle 目标校验和 Kafka Topic 归属检查。真实验证与清理另批，不继承旧授权。（2026-12-24 最终验收：负责人接受 R6/R8 现有验证证据及未覆盖缺口，不再安排专项补测；A03 历史 `BLOCKED` 保留为历史事实，不再作为当前必须执行的待办；原暂缓、验证边界与不继承旧授权约束保留。）

<a id="display-design"></a>

## 现行展示实现（2026-12-22，R47～R51）

[展示需求](REQUIREMENTS.md#display-optimization) 适用于 `9432f74` 和 `7633bf8`。下述规则优先于历史版本同项描述。实现目录为 [frontend/src/views/large-screen](../../../frontend/src/views/large-screen/)。

1. `LargeScreenCenter.vue` 分别以 todaySync、cumulativeSync 调用 `formatSyncCount`。按原值选单位，万、亿按整数商余数四舍五入。精确悬停和目标库错误量调用 `formatRaw`。柱高、排序和错误判断使用原始值。
2. `LargeScreenLeft.vue` 从同一快照的完整 todaySourceDatabases 逐行统计 totalCount > 0，未同步数取总行数减已同步数。沿用 ID 口径，不按名称去重，不依赖可见行或滚动副本。
3. `LargeScreenRight.vue` 保留七日双系列，折线 smooth 为 0.2。两图取时间顺序第一个正最大值，忽略未来空值，全零无峰。标签复用 `formatPeakWan`，峰值提示绑定原始时间和整数，独立于偏移后的横坐标。刷新先隐藏旧提示再更新图表。
4. `peakLabel.ts` 先用 computePeakLabelDx 处理绘图区边界。分时图在峰值靠近顶部时按校正后的左右缘与当前小时标记比较；满足间隙即复用边界偏移，否则优先选择可容纳标签的一侧。返回相对原峰中心的总偏移，渲染时按 0.5px 取整。刷新、主题和尺寸变化后重算。

本次未修改服务端、API、数据库、刷新周期或 Kafka 消费逻辑。验证记录见 [A65～A70](ACCEPTANCE.md#display-checks)。
