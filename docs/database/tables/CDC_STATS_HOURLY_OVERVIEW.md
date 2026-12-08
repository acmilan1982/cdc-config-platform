# CDC_STATS_HOURLY_OVERVIEW — 大屏小时汇总结果表

> 文档状态：`DRAFT_PENDING_USER_REVIEW`
> 建立任务：LARGE-SCREEN-DEV-DB-001（开发库核表与建表）
> 核验/建表日期：2026-12-08
> 基准提交：b5bfe89a86ed8b7d9112f20b0c177438eb80ec1d
> 数据库：Oracle 19c 开发库（192.168.174.65:1521/prod.enmotech.com）
> Schema：CDC
> 元数据来源：建表后真实数据库只读核验（ALL_TABLES / ALL_TAB_COLUMNS / ALL_COL_COMMENTS / ALL_CONSTRAINTS / ALL_INDEXES / ALL_OBJECTS）
> 关联代码模块 / Feature：大屏统计（`largescreen`，Kafka 消费统计）
> 数据维护方：待第 2 步实现；当前无代码读写

---

## 1. 基本信息

| 项 | 值 |
|---|---|
| 表用途 | 大屏小时汇总结果表：按任务代码 + 上海自然小时保存该小时总条数 |
| 表类型 | 普通堆表（NON-PARTITIONED） |
| 主键 | `PK_CDC_STATS_HOURLY_OVERVIEW`（`TASK_CODE`, `STAT_HOUR`） |
| 外键 | 无 |
| 分区 | 无 |
| LOB | 无 |
| 当前读写属性 | 暂无代码读写；建表后 0 行 |
| 表注释 | 大屏小时汇总结果表 |
| CREATED / LAST_DDL_TIME | 2026-12-08 18:02:56 |

---

## 2. 字段结构

| # | 字段名 | Oracle类型 | 字符长度 | 精度/小数 | 可空 | 默认值 | 字段注释 |
|---|---|---|---|---|---|---|---|
| 1 | TASK_CODE | VARCHAR2 | 64（BYTE 语义） | — | N | — | 任务代码 |
| 2 | STAT_HOUR | DATE | 7 | — | N | — | 统计小时（Asia/Shanghai本地整点，STAT_HOUR = TRUNC(STAT_HOUR,'HH24')） |
| 3 | TOTAL_COUNT | NUMBER | 22 | 20/0 | N | — | 该小时总条数（大于等于0，库内原子累加） |
| 4 | UPDATE_TIME | DATE | 7 | — | N | — | 最近更新时间（由写入方显式提供） |

---

## 3. 约束

| 类型 | 名称 | 字段 / 条件 | 状态 |
|---|---|---|---|
| PRIMARY KEY | PK_CDC_STATS_HOURLY_OVERVIEW | TASK_CODE (1), STAT_HOUR (2) | ENABLED |
| CHECK | CK_CDC_STATS_HO_TOTAL | TOTAL_COUNT >= 0 | ENABLED |
| CHECK | CK_CDC_STATS_HO_HOUR | STAT_HOUR = TRUNC(STAT_HOUR,'HH24') | ENABLED |
| CHECK (NOT NULL) | SYS_C007749 | TASK_CODE | ENABLED |
| CHECK (NOT NULL) | SYS_C007750 | STAT_HOUR | ENABLED |
| CHECK (NOT NULL) | SYS_C007751 | TOTAL_COUNT | ENABLED |
| CHECK (NOT NULL) | SYS_C007752 | UPDATE_TIME | ENABLED |

无 UNIQUE（主键索引除外）、无 FOREIGN KEY 约束。

## 4. 索引

| 名称 | 唯一性 | 类型 | 字段（顺序） | 状态 |
|---|---|---|---|---|
| PK_CDC_STATS_HOURLY_OVERVIEW | UNIQUE | NORMAL | TASK_CODE (1), STAT_HOUR (2) | VALID |

## 5. 分区

本次核验未发现分区。

## 6. LOB

无 LOB 字段。

## 7. 触发器 / 序列 / 视图 / 依赖对象

- 触发器：0。
- 关联序列：0。
- 依赖视图：0。
- 物理外键：无。

---

## 8. 当前代码访问入口与读写边界

第 1 步未实现业务代码；本表暂无访问入口。Kafka 消费与汇总写入在后续步骤按功能设计实现。

---

## 9. 已知结构差异、历史兼容与待确认项

- 本表为 2026-12-08 经负责人批准新建，无历史结构差异。
- `UPDATE_TIME` 不设数据库默认值，写入方必须显式提供该列值。
- `TASK_CODE` 弱逻辑引用 CDC_STATS_TASK_CONFIG.TASK_CODE；无物理外键。
- 本文件尚未登记到 `docs/database/README.md` §4 索引（该索引当前按 16 张已批准基线计数），批准与索引/SCHEMA/CHANGELOG 更新待负责人复审后另行处理。

## 10. 文档级变更记录

| 日期 | 变更 | 依据 |
|---|---|---|
| 2026-12-08 | 根据开发库建表后实测建立单表物理文档（DRAFT_PENDING_USER_REVIEW） | LARGE-SCREEN-DEV-DB-001 核验与建表执行 |
