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
