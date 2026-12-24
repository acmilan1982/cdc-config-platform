# 镜像数据采集统计 · 数据库设计

状态：`APPROVED`。2026-12-07，依据 [R01～R12](REQUIREMENTS.md) 和 [A01～A12](ACCEPTANCE.md) 编制。2026-12-08 负责人确认数据库设计无误，审阅版本 `4d2d82fafd9b18da4439379c2101dcbfb443d140`。本文描述目标实现。2026-12-08 开发库核验及建表已完成（`CDC_STATS_HOURLY_OVERVIEW` 经批准创建，其余对象结构兼容复用）；正式验收仍待执行，A01～A12 保持 `NOT_RUN`。

## 结果表与页面用途

任务键、数据库时间及事务按 [功能设计](DESIGN.md) 处理。已有结构以[项目数据库基线](../../database/README.md)为依据。

| 对象 | 写入粒度与查询用途 |
| --- | --- |
| CDC_STATS_CUMULATIVE_OVERVIEW | 每任务一行；每个有有效增量的批次更新计数及 UPDATE_TIME。查询累计同步量和最近更新时间。首次有效结果前时间为空。 |
| CDC_STATS_DAILY_OVERVIEW | 保留复合主键 `(TASK_CODE, STAT_DATE)`。每任务每自然日一行；每日成功、错误、总量。按日期范围取今日及近七天。 |
| CDC_STATS_DIM_CUMULATIVE | 按源库、目标库写入累计维度；实表无 STAT_DATE。 |
| CDC_STATS_DIM_DAILY | 每任务、日期、维度类型及键一行；读当天 SOURCE_DATA_SOURCE、TARGET_DB，与配置清单关联，缺行补 0。仅写源库和目标库维度。 |
| CDC_STATS_HOURLY_OVERVIEW | 每任务每上海自然小时一行；同小时增量更新，支持迟到消息。仅统计有归属时间的有效日志；按任务和当天半开时间区间查询，最多 24 行。 |
| CDC_STATS_KAFKA_OFFSET | 每任务、Topic、分区一行；保存下一待读位置。首次取 beginning offset，重试依据该行恢复。 |

## 两张表的拟定物理结构（Oracle 19c）

下列字段均为 NOT NULL，沿用项目逻辑关联方式。两张表各自的主键同时支持本期读写；暂不增设二级索引。

| 对象 | 列 | 类型 | 约束或语义 |
| --- | --- | --- | --- |
| 小时 | TASK_CODE | VARCHAR2(64) | 主键第 1 列，与已有汇总表一致 |
| 小时 | STAT_HOUR | DATE | 主键第 2 列。保存上海本地整点，约束 STAT_HOUR = TRUNC(STAT_HOUR,'HH24') |
| 小时 | TOTAL_COUNT | NUMBER(20,0) | 大于等于 0。同一键首次插入本批增量，此后在库内原子累加 |
| 小时 | UPDATE_TIME | DATE | 最近一个更新该行的批次写入时间 |
| 进度 | TASK_CODE | VARCHAR2(64) | 主键第 1 列 |
| 进度 | TOPIC_NAME | VARCHAR2(249 BYTE) | 主键第 2 列，Kafka 日志 Topic |
| 进度 | PARTITION_ID | NUMBER(10,0) | 主键第 3 列，大于等于 0 |
| 进度 | NEXT_OFFSET | NUMBER(19,0) | 大于等于 0，保存下次读取位置 |
| 进度 | UPDATE_TIME | DATE | 进度最近写入时间，可独立于汇总更新时间 |

进度表历史上可能已经创建。实施前将上述列名（特别是 TOPIC_NAME 与可能已有的 KAFKA_TOPIC）、类型、主键顺序、约束、必填审计字段和现有行与实际元数据逐项核对。若兼容，采用现存表并将物理映射回写本文；如有差异，复核迁移影响后再定稿 DDL。同步进度页使用的 CDC_TOPIC_OFFSET 由中心端维护。旧 CDC_STATS_WATERMARK 属于按 Oracle 日志 ID 统计的任务，两者均不承担本功能 Kafka 位点写入。

### 进度表开发库实测物理映射（2026-12-08）

来源：[LARGE-SCREEN-DEV-DB-001 核验报告](reports/LARGE-SCREEN-DEV-DB-001/REPORT.md)（只读数据字典实测）。开发库 `CDC.CDC_STATS_KAFKA_OFFSET` 已存在、0 行，结构可复用；以上“进度”各行为拟定结构，下表为实测物理结构：

| 列 | 实测类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| TASK_CODE | VARCHAR2(64 CHAR) | N | — | 主键第 1 列 |
| TOPIC_NAME | VARCHAR2(249 CHAR) | N | — | 主键第 2 列；实际列名即 TOPIC_NAME |
| PARTITION_ID | NUMBER(10,0) | N | — | 主键第 3 列 |
| NEXT_OFFSET | NUMBER(19,0) | N | — | 下一待读 Kafka offset |
| CREATE_TIME | DATE | N | SYSDATE | 实测额外必填审计列（拟定结构未列） |
| UPDATE_TIME | DATE | N | SYSDATE | 进度最近写入时间 |

主键 `PK_CDC_STATS_KAFKA_OFFSET (TASK_CODE, TOPIC_NAME, PARTITION_ID)` 列序一致；CHECK `CK_CDC_STATS_KAFKA_PARTITION (PARTITION_ID >= 0)`、`CK_CDC_STATS_KAFKA_NEXT (NEXT_OFFSET >= 0)` 均 ENABLED。与拟定的差异为 VARCHAR2 采用 CHAR 语义及多出 CREATE_TIME 必填审计列；ASCII 任务编码与 Topic 名下两者为兼容超集，直接复用现存表，不重建、不改名、不 ALTER。CDC_STATS_HOURLY_OVERVIEW 核验时缺失，经负责人批准于 2026-12-08 在开发库建表，实测映射见下。

### 小时表开发库实测物理映射（2026-12-08，已按批准建表）

来源：同目录[核验报告](reports/LARGE-SCREEN-DEV-DB-001/REPORT.md)及[执行记录](reports/LARGE-SCREEN-DEV-DB-001/EXECUTED_DEV_DDL.sql)。建后 0 行。

| 列 | 实测类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| TASK_CODE | VARCHAR2(64 BYTE) | N | — | 主键第 1 列 |
| STAT_HOUR | DATE | N | — | 主键第 2 列；上海本地整点 |
| TOTAL_COUNT | NUMBER(20,0) | N | — | 大于等于 0 |
| UPDATE_TIME | DATE | N | — | 由写入方显式提供，无数据库默认值 |

主键 `PK_CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR)` 列序一致，唯一索引 VALID；CHECK `CK_CDC_STATS_HO_TOTAL (TOTAL_COUNT >= 0)`、`CK_CDC_STATS_HO_HOUR (STAT_HOUR = TRUNC(STAT_HOUR,'HH24'))` 均 ENABLED。项目级单表物理文档见 [CDC_STATS_HOURLY_OVERVIEW.md](../../database/tables/CDC_STATS_HOURLY_OVERVIEW.md)（候选，待批准）。

## 接入规模与事务

机构取启用探针所关联的 source 类数据源，按 DATA_SOURCE_ID 去重；订阅表按现有启用订阅范围，以源库 ID 和订阅表名组合去重。探针数量沿用启用探针统计。目标清单在 CDC_DATA_SOURCE 中按 LOWER(DATA_SOURCE_CATEGORY) = 'target' 独立读取，保留停用、未订阅及零流量项。机构和目标同名时保留不同 ID 的行。

进度条件更新和结果 MERGE 使用同一数据源连接、同一事务。带日期的有效记录同时进入日表与小时表；所有按维度的增量仍归同一事务。仅跳过消息不更新累计行。统一使用 `LARGE_SCREEN_KAFKA_STATS`，在 CDC_STATS_TASK_CONFIG 中读取对应任务行的启停和批大小。配置来源：先从 `CDC_SERVER` 取得唯一登记的 `SERVER_ID`，再按该 ID 和 `CONFIG_KEY='server-log-topic-name'` 读取 `CDC_SERVER_CONFIG.CONFIG_VALUE`。登记为 0 条或多条、当前中心端配置缺失、重复或值为空白时，记录具体原因并暂停大屏消费。其他 SERVER_ID 的孤立配置不参与选择。 进度表的 PARTITION_ID 固定为 0。

首次 Agent 任务仅连接开发环境，核对大屏相关表、字段、主键、约束及任务配置。Agent 在开发库创建缺失的表并复核实际结构，提供建表 SQL 供生产环境人工执行。正式程序按新任务编码执行业务读写，启动时不检查表结构、不创建表。实际建表后核对物理结构并更新项目级单表文档。关联 R01～R04、R06～R11。

<a id="timed-flush-database"></a>
## Kafka 按时间写入的配置与事务（R40～R46）

2026-12-18 · `APPROVED` · 项目负责人批准 R40～R46 的技术与数据库设计。批准记录编号 `LARGE-SCREEN-KAFKA-FLUSH-DESIGN-APPROVAL-001`，审阅版本 `b7a81c5277c70a130adc5cf0bf4fb555d0ff622e`。实现、验收、开发库依赖核查和 A03 补验待执行。批准范围不含数据库操作或服务切换。

2026-12-21 · `APPROVED` · 负责人批准旧统计退役、统一迁移、参数精度及 Java 兜底规则。以下修订以 `38d939a` 为起点，取代此前冲突条款。实施与正式验收待执行，数据库及服务操作另批。

对应 [R40～R46](REQUIREMENTS.md#flush-requirements)、[A48～A64](ACCEPTANCE.md#flush-acceptance) 和[消费设计](DESIGN.md#timed-flush-design)。需求批准基准 `05009fc664eec66e614cca82a35e485fe9b01f3d`。本节描述目标结构。开发库已完成原配置核查及统一迁移，历史清理与隔离资源事项另批。本节替代前文仅加载启停和批量的规则。原位点表和五张结果表结构不变。

2026-12-24 最终状态（`LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001`）：开发库统一迁移已执行并回传配置八列、五表与位点逐值零差异，四份备份对象保留；上句“待补核”及前文“待执行”为批准时点的历史记录。最近只读核对现行开发库配置为单行 `LARGE_SCREEN_KAFKA_STATS`、`ENABLED=1`、`BATCH_SIZE=1000`、`FLUSH_INTERVAL_SECONDS=60`。2026-12-24 负责人最终验收：A50 正式 `PASS`；A48、A49 保持 `NOT_RUN`，负责人接受现有验证证据及剩余覆盖缺口，不再安排专项补测。本次功能调整实现状态记为 `IMPLEMENTED_ACCEPTED`，批准验收收口；不宣称完成生产部署。目标结构、迁移规则与清理范围另行审批的约束不变；临时测试资源清理列为独立后续运维事项，不作为本次功能实现接受的阻塞条件。

### CDC_STATS_TASK_CONFIG 目标结构（A48～A50）

最终八列，仅保留 `LARGE_SCREEN_KAFKA_STATS` 配置。保留其任务名、开关、审计值和原批量（开发库 1000），初始化新增间隔为 60 秒。不得用旧水位替代 Kafka 位点。

| 字段 | 目标规则 |
|---|---|
| TASK_CODE | 保留既有任务标识和唯一性约束；启动必须恰好匹配一行。 |
| TASK_NAME | 保留原名称及列定义。 |
| ENABLED | 保留 0 停用、1 启用规则，禁止迁移时将停用任务改为启用。 |
| BATCH_SIZE | `NUMBER(9,0) DEFAULT 5000`，允许 NULL。列注释为“Kafka 单次消费最大条数，有效范围 100～10000，默认 5000，为空或小于 100 时使用 100，大于 10000 时使用 10000，重启生效”。 |
| FLUSH_INTERVAL_SECONDS | `NUMBER(9,0) DEFAULT 60`，允许 NULL。列注释为“统计数据写入数据库间隔（秒），有效范围 10～3600，默认 60，为空或小于 10 时使用 60，大于 3600 时使用 3600，重启生效”。 |
| CREATE_TIME、UPDATE_TIME、UPDATED_BY | 保留三列和原审计规则，禁止迁移覆盖历史创建信息。 |

删除列为 `STARTUP_DELAY_MINUTES`、`SCHEDULE_INTERVAL_MINUTES`、`SAFETY_DELAY_MINUTES`、`MAX_BATCHES_PER_RUN`、`MAX_RUN_DURATION_SECONDS`。不新增数量阈值。运维人员直接按任务编码维护启停、批量、写入间隔，重启平台后端生效。启动只读取并校验，校验失败不自动修表、补行或改值。两列均不设范围 CHECK。省略列使用数据库默认值，显式 NULL 保留，接受零位小数的存储舍入，Java 按存储值兜底。Topic 仍取 CDC_SERVER_CONFIG，凭据不入表。

### 迁移与恢复顺序

1. **补核清单。** 复用开发库已验证的配置备份，执行前复核时效与完整性。逐表核对任务键、待删行数、主外键、约束、触发器、视图、作业、动态 SQL 和外部读写方。发现未知任务、归属不清、备份不全或未解依赖即停。补备份旧任务行、历史汇总明细、旧水位表数据及对象定义并验证可恢复性。六表汇总快照不能用于恢复明细。
2. **统一迁移。** 原 A/B 脚本停止使用。开发与生产分别编制分阶段脚本，列明目标、影响量、校验和恢复办法。生产独立核查、备份并由人工执行。取得对应操作授权后，在维护窗口停旧实例并确认无并发写入，记录 Kafka 任务五表及位点基准。
3. **配置调整。** 核对后删除 `CK_CDC_STATS_CFG_BATCH`，取消批量非空限制，不新增任务区分约束或间隔 CHECK。对原 `NUMBER(10,0)` 先检查保留值可无损容纳，采用临时列复制、逐值核对再替换等方式缩小精度，防止丢值。核对默认、注释及依赖，添加间隔列，删除上述五列及专属约束。
4. **定向清理。** 按依赖顺序仅删除五张汇总表中 `TASK_CODE='LARGE_SCREEN_STATS'` 的行和该任务配置行。确认 `CDC_STATS_WATERMARK` 仅供已废弃任务且无其他依赖后删除该表。禁止整表清空共享表或级联误删。保留 `CDC_LOG_CORRECT`、`CDC_LOG_ERROR`、`CDC_TOPIC_OFFSET`、`CDC_STATS_KAFKA_OFFSET` 和所有 Kafka 统计结果。
5. **切换验证。** 启动前核对八列、唯一配置、清理行数、Kafka 五表逐键结果及位点与停服基准一致。获批后启动唯一新实例，核对有效参数、生成 SQL、原位点续读和日志查询。
6. **失败停止。** Oracle DDL 隐式提交。分段留证，失败立即停止，不自动重跑。按已完成阶段另批恢复受影响定义、原值及依赖，确认结构兼容后才可回退程序。禁止恢复旧快照覆盖 Kafka 结果或回拨位点。

### 提交区间的数据库约束（A51～A64）

- 仅使用 `CDC_STATS_KAFKA_OFFSET` 的 TASK_CODE、TOPIC_NAME、PARTITION_ID=0 作为进度键。不要写中心端 CDC_TOPIC_OFFSET 或旧 CDC_STATS_WATERMARK。首次初始化、过期缺口按原规则独立处理，不纳入正常统计提交次数。
- 正常提交使用同一数据源、连接和 Spring 事务。取一次 Oracle 时间，以完整进度键及 NEXT_OFFSET=P 为条件更新至 Q，影响行数必须为 1。随后按累计、每日、小时、维度累计、维度每日及各自稳定键序执行非零增量 MERGE，使用统一时间。任一失败整笔回滚，CAS 冲突不得继续合并。
- Q=P 时无统计写事务。Q>P 且整个区间无有效增量时仅提交进度，不能改变汇总更新时间。有效记录跨 poll、日期或小时仍按原键分别汇总。只减少提交和重复键写入，不改变五表主键、查询快照或对外时间语义。
- 提交结果未知时以独立读取的已提交位置为准，不用原增量盲重试。验证采用不同连接核对提交前后进度和五表，记录每次实际提交的 P、Q、SQL 数及耗时，不记录口令、完整连接配置或原始消息正文。
