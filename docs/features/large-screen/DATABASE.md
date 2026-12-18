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

对应 [R40～R46](REQUIREMENTS.md#flush-requirements)、[A48～A64](ACCEPTANCE.md#flush-acceptance) 和[消费设计](DESIGN.md#timed-flush-design)。需求批准基准 `05009fc664eec66e614cca82a35e485fe9b01f3d`。本节描述目标结构，尚未核对本轮开发库现场，不是执行脚本。本节替代前文仅加载启停和批量的规则。原位点表和五张结果表结构不变。

### CDC_STATS_TASK_CONFIG 目标结构（A48～A50）

调整后共八列，其中七列沿用既有物理定义并核对兼容性。只对任务 `LARGE_SCREEN_KAFKA_STATS` 应用新运行规则。不得重命名或删除旧任务 `LARGE_SCREEN_STATS`，不得用旧任务的历史水位代替 Kafka 进度。

| 字段 | 目标规则 |
|---|---|
| TASK_CODE | 保留既有任务标识和唯一性约束；启动必须恰好匹配一行。 |
| TASK_NAME | 保留原名称及列定义。 |
| ENABLED | 保留 0 停用、1 启用规则，禁止迁移时将停用任务改为启用。 |
| BATCH_SIZE | 保留合法值，范围 1～1000000 的整数。新建统计任务配置默认 5000，控制单次 poll 上限。先核实现有列默认值及其他任务依赖；如有共享影响，使用显式初始化值，不擅改其他任务默认行为。 |
| FLUSH_INTERVAL_SECONDS | 新增，建议 Oracle NUMBER，默认 60，NOT NULL，CHECK 限定 10～3600 且值等于 TRUNC(值)。不指定零位小数精度，避免小数在检查前被舍入。已有任务行初始化为 60，其他任务不读取该参数。 |
| CREATE_TIME、UPDATE_TIME、UPDATED_BY | 保留三列和原审计规则，禁止迁移覆盖历史创建信息。 |

删除列为 `STARTUP_DELAY_MINUTES`、`SCHEDULE_INTERVAL_MINUTES`、`SAFETY_DELAY_MINUTES`、`MAX_BATCHES_PER_RUN`、`MAX_RUN_DURATION_SECONDS`。不新增数量阈值。运维人员直接按任务编码维护启停、批量、写入间隔，重启平台后端生效。启动只读取并校验，校验失败不自动修表、补行或改值。避免先转整数截断非法小数；核查 BATCH_SIZE、ENABLED 的实际列精度及约束后确定输入校验边界。Topic 仍取 CDC_SERVER_CONFIG，Kafka 凭据不入表。

### 迁移与恢复顺序

1. **只读核查。** 核对库、服务、Schema、表、列类型、默认值、可空性、注释、约束、索引、触发器、视图和存储程序依赖。按任务列出记录数与有效性，排查旧版任务、实体映射、动态 SQL、外部作业和未列字段名的 INSERT。确认旧列数据留存与回退要求。记录位点及五表核对基准，运行中自然变化与迁移影响分开核算。
2. **独立审批。** 形成开发库变更清单、影响行数、脱敏备份及恢复方法、生产人工迁移脚本。缺行、重名、同名异构列、非法值及未解除依赖均须报告，不自动覆盖或删除。数据库写入、服务切换分别按权限执行，正式后端不得在启动时执行 DDL。
3. **先扩展。** 核对新增列不存在后再添加，确保默认、非空、整数范围和注释有效。检查历史行数、启停、合法批量及审计字段。重复部署时逐项比对已完成步骤，不重复初始化运维已设置的合法间隔。保留旧列供旧版本读取。
4. **再切换。** 新版显式读取所需字段，移除旧列实体映射及查询引用。核对生成 SQL 不再包含旧列。按批准窗口停旧启新，保持唯一消费实例；用原进度验证续读。旧版本仍可能运行时不得删列。
5. **最后收缩。** 确认所有读写方已兼容、备份可恢复并取得删列授权后再移除五列。仅处理已审明的依赖，不级联删除其他对象。复核最终八列、约束、配置值、启动读取、进度与统计。依赖未清时保留旧列并报告迁移未完成。
6. **失败停止。** Oracle DDL 隐式提交，保留实际完成步骤和元数据。删列前回退旧程序须先确认旧版与扩展表兼容；删列后若回退，先按另批方案恢复列定义、原值、约束及依赖再切旧版本。不得通过回退配置恢复旧统计快照、回拨位点或清空结果表。开发库由 Agent 按授权执行，生产只交付人工脚本。

### 提交区间的数据库约束（A51～A64）

- 仅使用 `CDC_STATS_KAFKA_OFFSET` 的 TASK_CODE、TOPIC_NAME、PARTITION_ID=0 作为进度键。不要写中心端 CDC_TOPIC_OFFSET 或旧 CDC_STATS_WATERMARK。首次初始化、过期缺口按原规则独立处理，不纳入正常统计提交次数。
- 正常提交使用同一数据源、连接和 Spring 事务。取一次 Oracle 时间，以完整进度键及 NEXT_OFFSET=P 为条件更新至 Q，影响行数必须为 1。随后按累计、每日、小时、维度累计、维度每日及各自稳定键序执行非零增量 MERGE，使用统一时间。任一失败整笔回滚，CAS 冲突不得继续合并。
- Q=P 时无统计写事务。Q>P 且整个区间无有效增量时仅提交进度，不能改变汇总更新时间。有效记录跨 poll、日期或小时仍按原键分别汇总。只减少提交和重复键写入，不改变五表主键、查询快照或对外时间语义。
- 提交结果未知时以独立读取的已提交位置为准，不用原增量盲重试。验证采用不同连接核对提交前后进度和五表，记录每次实际提交的 P、Q、SQL 数及耗时，不记录口令、完整连接配置或原始消息正文。
