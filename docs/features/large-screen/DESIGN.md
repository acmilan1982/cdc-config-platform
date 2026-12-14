# 数据同步观测中心 · 功能设计

状态：`APPROVED`。2026-12-07，依据 [R01～R12](REQUIREMENTS.md) 和 [A01～A12](ACCEPTANCE.md) 编制。2026-12-08 负责人确认功能设计无误，审阅版本 `551465e2a0bca97b5bc114ecad32ddd92b887f5f`。本文描述目标实现，现场核验和验收待执行。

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
- 排名、橙点、错误色、峰值、环形比例、横条和图表几何全部依赖原始数据。刻度从原始整数换算为万条，按间隔选取可区分相邻刻度的精度，最多四位。未来 null 保持空位且无零值提示。
- 分时空态随有效快照的 todaySync 切换。首次请求失败沿用错误提示，刷新失败保留原快照和过期提示，恢复或跨日后重新判定。零值标注与当前小时标注分层，避免竖线穿字。
- 在现有五列布局的两个连接区域内分别绘制局部 SVG，按节点可见主体中心对齐，使用独立渐变标识。按容器变化重算位置，避免全屏切换、刷新后丢失动画或叠加图层。
