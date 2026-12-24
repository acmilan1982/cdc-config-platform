# CDC_SERVER_CONFIG — 中心端配置项表（项目数据库物理基线）

> 文档状态：`APPROVED`
> 批准任务：DATABASE-BASELINE-SERVER-CONFIG-APPROVAL-001
> 批准日期：2026-08-27
> 候选事实来源提交：175558173ce6703542e4b626aace5ceef2841ece
> 批准依据：ChatGPT 复审“有条件通过” + 用户/负责人批准收口
> 候选基线任务：DATABASE-BASELINE-SERVER-CONFIG-001（真实数据库只读核验 + 文档基线）
> 初始核验时间：2026-08-27。2026-12-24 增量见[开发库迁移报告](../../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)，未重查的对象属性及依赖仍为初始记录。
> 数据库：Oracle 19c 开发库（192.168.174.65:1521/prod.enmotech.com）
> Schema：CDC
> 元数据来源：真实数据库只读核验（ALL_TABLES / ALL_TAB_COLUMNS / ALL_COL_COMMENTS / ALL_CONSTRAINTS / ALL_INDEXES / ALL_OBJECTS / ALL_DEPENDENCIES / COUNT(*) 等）
> 关联功能：[中心端配置](../../features/server-config/README.md)
> 数据维护方：中心端配置功能受控更新配置值。

> 已批准单表物理基线。按中心端 ID 查询配置，保存时只更新通过校验的既有记录的 `CONFIG_VALUE`。

---

## 1. 基本信息

| 项 | 值 |
|---|---|
| 表用途 | 中心端配置项表：存放中心端进程的配置项（键值、可编辑标记、分类与展示定义） |
| 表类型 | 普通堆表（NON-PARTITIONED） |
| 主键 | `PK_CDC_SERVER_CONFIG`（`ID_SERVER_CONFIG`） |
| 外键 | 无（本项目不使用物理外键；通过 `SERVER_ID` 与 `CDC_SERVER` 构成逻辑关系，分类引用见 §9） |
| 分区 | 无（本次核验 `ALL_TAB_PARTITIONS` 未发现，`ALL_TABLES.PARTITIONED=NO`） |
| LOB | 无 |
| 当前读写属性 | 读取并受控更新既有配置的 `CONFIG_VALUE` |
| 表注释 | 无（`ALL_TAB_COMMENTS` 未返回注释） |
| 对象状态 | TABLE / VALID |
| LAST_DDL_TIME | 初始快照为 2026-08-27，增列后精确时间未摘录 |

---

## 2. 字段结构

| # | 字段名 | Oracle类型 | 字符长度 | 精度/小数 | 可空 | 默认值 | 字段注释 |
|---|---|---|---|---|---|---|---|
| 1 | ID_SERVER_CONFIG | VARCHAR2 | 32 | — | N | — | 记录id |
| 2 | SERVER_ID | VARCHAR2 | 32 | — | Y | — | 服务端id |
| 3 | CONFIG_DESC | VARCHAR2 | 1024 | — | Y | — | 配置项描述 |
| 4 | CONFIG_KEY | VARCHAR2 | 64 | — | Y | — | 配置项key |
| 5 | CONFIG_VALUE | VARCHAR2 | 64 | — | Y | — | 配置项value |
| 6 | IS_EDITABLE | CHAR | 1 | — | Y | 1 | 当前配置项是否可编辑 |
| 7 | CATEGORY_ID | VARCHAR2 | 32 | — | Y | — | 配置分类编码 |
| 8 | CONFIG_NAME | VARCHAR2 | 128 | — | Y | — | 配置项名称 |
| 9 | SORT_NO | NUMBER | — | 5/0 | Y | — | 配置项排序号 |
| 10 | CONTROL_TYPE | VARCHAR2 | 32 | — | Y | — | 控件类型 |
| 11 | CONTROL_CONFIG | VARCHAR2 | 4000 | — | Y | — | 控件配置（JSON） |

新增字段见[开发库迁移报告](../../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)。字符列均按 BYTE 计长。CONFIG_NAME 存标题，CONFIG_DESC 保留原列定义并存说明，CONFIG_VALUE 仍为配置值。SORT_NO 仅决定组内顺序。CONTROL_CONFIG 为 JSON 文本，无 JSON 约束。分类和展示定义仅人工维护。

- 字段顺序为 `ALL_TAB_COLUMNS.COLUMN_ID` 顺序。
- 只有 `ID_SERVER_CONFIG` 为 NOT NULL（主键及非空约束）；其余字段均可空、无默认值（`IS_EDITABLE` 除外，见下）。
- `IS_EDITABLE` 物理类型为 `CHAR(1)`、可空、默认值 `1`（`DATA_DEFAULT='1'`），字段注释“当前配置项是否可编辑”。数据库未对其建立 CHECK 约束（见 §3）；不得仅凭当前取值分布推断其合法值全集。

---

## 3. 约束

| 类型 | 名称 | 字段 | 状态 |
|---|---|---|---|
| PRIMARY KEY | PK_CDC_SERVER_CONFIG | ID_SERVER_CONFIG | ENABLED |
| CHECK (NOT NULL) | 系统生成（初始快照 SYS_C0043138，名称以现场为准） | ID_SERVER_CONFIG | ENABLED |

- 无 UNIQUE（除主键外）、无 FOREIGN KEY。
- 无其他 CHECK 约束；`IS_EDITABLE` 不受数据库 Check 约束，保存时由应用层检查其值为 `1`。
- 数据库不存在 `(SERVER_ID, CONFIG_KEY)` 唯一约束；当前数据无重复配置项 key，属数据事实（`OBSERVED_DATABASE`），不是数据库强制唯一。

---

## 4. 索引

| 名称 | 唯一性 | 类型 | 字段（顺序） | 状态 |
|---|---|---|---|---|
| PK_CDC_SERVER_CONFIG | UNIQUE | NORMAL | ID_SERVER_CONFIG (1) | VALID |

- 无表达式索引（`ALL_IND_EXPRESSIONS` 未发现）。
- 无 `SERVER_ID`、`CONFIG_KEY` 上的普通索引；按 `SERVER_ID` 关联查询时依赖全表扫描（当前表为小表，本次核验 8 行）。

---

## 5. 分区

本次核验未发现分区（`ALL_TAB_PARTITIONS` 无记录，`ALL_TABLES.PARTITIONED=NO`）。

## 6. LOB

无 LOB 字段。

## 7. 触发器 / 序列 / 视图 / 依赖对象

- 触发器：本次核验未发现。
- 序列：本次核验未发现。
- 视图：本次核验未发现。
- 其他依赖对象：本次核验未发现。
- 无数据库层自动插入时间、自动更新时间等触发器行为。

---

## 8. 当前代码访问入口与读写边界

按中心端 ID 查询配置，保存时只更新通过校验的既有记录的 `CONFIG_VALUE`。保存时按主键重读记录，核对中心端归属、可编辑标记、配置键和值后，在同一事务内更新。功能提供查询与保存，不提供新增或删除。

代码入口见 [ServerConfigServiceImpl](../../../backend/src/main/java/com/bsoft/cdcconfig/serverconfig/service/impl/ServerConfigServiceImpl.java)，字段和错误处理见[功能数据库设计](../../features/server-config/DATABASE.md)。

---

## 9. 逻辑关系

R17 通过 CATEGORY_ID 多对一引用[分类表](CDC_SERVER_CONFIG_CATEGORY.md)。允许缺失，改版按[数据库设计 §19](../../features/server-config/DATABASE.md#sc4-database)保留原关联并在页面回退。以下为 R16。

| 项 | 值 |
|---|---|
| 关系 | 多对一（多条配置属于一个中心端），负责人确认（`CONFIRMED_BY_OWNER`） |
| 关联字段 | `CDC_SERVER_CONFIG.SERVER_ID` ↔ `CDC_SERVER.SERVER_ID` |
| 物理外键 | 无（`ALL_CONSTRAINTS` 中两表均无类型 `R` 约束） |
| 关系性质 | 仅逻辑关系，无物理外键强制（项目架构决策，非缺陷） |
| 配置项标识 | 物理唯一标识为主键 `ID_SERVER_CONFIG`（`OBSERVED_DATABASE`）；业务语义标识为 `CONFIG_KEY`（字段注释“配置项key”，`OBSERVED_DATABASE`） |
| 重复与孤立核验 | 当前 8 条记录全部归属 `Server001`；无孤儿引用、无重复 `CONFIG_KEY`（见 §10） |

---

## 10. 当前数据画像（开发库快照，`OBSERVED_DATABASE`）

2026-12-24 迁移前后核验结果见[数据画像 §1.4](../DATA_PROFILE.md)。以下记录反映开发库本次快照。

| 项 | 值 |
|---|---|
| 总记录数 | 8 |
| 归属中心端 | 全部为 `Server001`（按 `SERVER_ID` 分组：`Server001` → 8） |
| `SERVER_ID` 为 NULL 的记录 | 0 |
| 找不到对应中心端的孤立引用 | 0（所有 `SERVER_ID` 均能在 `CDC_SERVER` 中找到） |
| 同一中心端下重复 `CONFIG_KEY` | 0（数据库无对应唯一约束，当前无重复为数据事实） |
| `CONFIG_KEY` 为 NULL 的记录 | 0 |

`IS_EDITABLE` 当前取值分布：

| IS_EDITABLE | 记录数 |
|---|---|
| 1 | 6 |
| 0 | 2 |

配置项 key 清单（与 `IS_EDITABLE` 编辑标记，仅列对编辑规则有价值的信息，未复制全部 `CONFIG_VALUE` 内容）：

| CONFIG_KEY | IS_EDITABLE |
|---|---|
| auto-create-table | 1 |
| auto-expand-column-length | 1 |
| monitor-metric-topic-name | 0 |
| raw-message-storage-strategy | 1 |
| realtime-batch-enabled-database-types | 1 |
| server-log-topic-name | 0 |
| snapshotBatchSize | 1 |
| tableRowDeleteStrategy | 1 |

历史快照中的 `realtime-insert-batch-enabled-database-types` 已不适用。迁移前 008 即为上表实际键，本次未改键。仅 003 经专项授权修正为 500，另外七项值不变。004、005、008 含控件 JSON，共 8 个选项。

> 以上全部为开发库当前数据快照，不代表生产常态，也不代表数据库允许值全集。

---

## 11. 已知结构差异、待确认项与观察项

- `IS_EDITABLE` 无数据库 Check 约束：应用层仅允许修改标记为 `1` 的记录；当前数据仅出现 `0/1`（`OBSERVED_DATABASE`），不得写成数据库允许值全集。
- `SERVER_ID`、`CONFIG_KEY`、`CONFIG_VALUE`、`CONFIG_DESC` 均无 NOT NULL 约束；应用层校验见功能数据库设计。
- `(SERVER_ID, CONFIG_KEY)` 无数据库唯一约束；若未来业务要求配置项 key 在中心端内唯一，需由需求确认后走独立收口任务（`FUTURE_SCOPE_RECONFIRMATION`，未来边界，非当前待确认项）。
- 当前 `PENDING_USER_CONFIRMATION` 数量为 0；以上均为未来边界前瞻说明，不构成本基线的当前待确认项。

---

## 12. 文档级变更记录

| 日期 | 变更 | 依据 |
|---|---|---|
| 2026-08-27 | 建立单表候选补充基线（DRAFT_PENDING_USER_REVIEW） | DATABASE-BASELINE-SERVER-CONFIG-001 真实数据库只读核验 |
| 2026-08-27 | 批准：纳入项目级数据库物理基线（APPROVED） | DATABASE-BASELINE-SERVER-CONFIG-APPROVAL-001 批准收口（ChatGPT 复审有条件通过） |
| 2026-12-24 | 补充五列、分类引用及当前键清单。 | [开发库迁移报告](../../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md) |

> 批准收口与事实分层见 `docs/database/reports/DATABASE-BASELINE-SERVER-CONFIG-APPROVAL-001.md` 与 `docs/database/reports/DATABASE-BASELINE-SERVER-CONFIG-001.md`。
