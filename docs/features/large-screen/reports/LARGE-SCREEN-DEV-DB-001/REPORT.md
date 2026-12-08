# LARGE-SCREEN-DEV-DB-001 · 第 1 步 开发库核表结果（待复审）

状态：`WAITING_REVIEW`（只读核验完成；`CDC_STATS_HOURLY_OVERVIEW` 建表及注释已获批准并执行，建后元数据已复核；等待负责人复审）
日期：2026-12-08
基准提交：`b5bfe89a86ed8b7d9112f20b0c177438eb80ec1d`（develop，与 origin/develop 一致）
任务提示词：`docs/features/large-screen/prompts/LARGE-SCREEN-DEV-DB-001.md`
相关基线：`docs/features/large-screen/DATABASE.md`（APPROVED）、`docs/database/`（APPROVED 单表物理基线）

---

## 1. 环境与身份

| 项 | 实测值 | 结论 |
|---|---|---|
| 数据库 | Oracle Database 19c Enterprise Edition 19.0.0.0.0 | 与项目基线一致 |
| 服务名 | `prod.enmotech.com` | 与 CLAUDE.md §11 配置的开发库一致 |
| 主机（SERVER_HOST） | `snoopy-linux` | 开发服务器 |
| DB_NAME | `prod` | 实例名（该环境固定配置的服务名即 prod.enmotech.com） |
| 当前会话用户 / 当前 Schema | `CDC` / `CDC` | 目标 owner 一致 |
| 数据库时间（核验时） | 2026-12-08 16:16:38 +08:00 | 上海时区 |
| 环境预检 | sqlplus 19.31.0.0.0（`/opt/oracle/instantclient`） | 通过 |
| 凭据 | 未在本报告/脚本中回显连接串或密码 | 符合任务要求 |

> 身份判定：连接串、服务名、Schema 与项目已批准的开发库配置一致，未连接生产库、未切换其他用户/Schema。

---

## 2. 只读核验方式

- 核验阶段仅执行 `SELECT`、`WITH`、Oracle 数据字典查询；该阶段未执行 DDL/DML。经单独批准后的建表执行情况见 §9。
- 查询清单见同目录 [`verify_readonly.sql`](./verify_readonly.sql)；关键输出摘录见 §4～§8。
- 未连接 Kafka、未启动前后端服务、未读写 ZooKeeper；A01～A12 保持 `NOT_RUN`。

---

## 3. 核验矩阵（期望 vs 实测）

### 3.1 已有结果/配置表（复用判定）

| 对象 | 期望（已批准基线） | 实测 | 差异 | 读写兼容性 |
|---|---|---|---|---|
| CDC_STATS_CUMULATIVE_OVERVIEW | TASK_CODE PK；SUCCESS/ERROR/TOTAL NUMBER(20,0) NN；校验 TOTAL=SUCCESS+ERROR、各计数 ≥0；含 LAST_BATCH_ID、CREATE_TIME、UPDATE_TIME | 完全匹配；PK `PK_CDC_STATS_CUM_OVERVIEW` TASK_CODE；CHECK 同基线；CREATE_TIME/UPDATE_TIME NOT NULL（默认 SYSDATE） | 仅 LAST_DDL 由基线记录 2026-08-06 变为 2026-10-22；默认值 SYSDATE 为文档未列细节 | **兼容，直接复用** |
| CDC_STATS_DAILY_OVERVIEW | 复合主键 `(TASK_CODE, STAT_DATE)`；计数列与校验同上 | 完全匹配；PK `PK_CDC_STATS_DAILY_OVERVIEW` 列序 TASK_CODE(1), STAT_DATE(2) | 同上 LAST_DDL/默认值差异 | **兼容，直接复用**（日概览 `(TASK_CODE, STAT_DATE)` 已核实） |
| CDC_STATS_DIM_CUMULATIVE | PK `(TASK_CODE, DIM_TYPE, DIM_VALUE)`；**无 STAT_DATE**；DIM_TYPE 限 SOURCE_DATA_SOURCE/TARGET_DB/TABLE | 完全匹配，实表无 STAT_DATE；PK 列序一致 | 无结构差异 | **兼容，直接复用**（累计维度按无 STAT_DATE 实表） |
| CDC_STATS_DIM_DAILY | PK `(TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE)`；另有普通索引 `IDX_CDS_DIM_DA_TYPE_DATE(TASK_CODE, DIM_TYPE, STAT_DATE)` | 完全匹配，PK 与普通索引均存在 | 无结构差异 | **兼容，直接复用** |
| CDC_STATS_TASK_CONFIG | 主键 TASK_CODE；配置项字段及 CHECK（批大小 1000～1000000 等） | 结构完全匹配；当前仅 1 行 `LARGE_SCREEN_STATS` | **缺少 `LARGE_SCREEN_KAFKA_STATS` 配置行**（见 §7） | 表结构兼容；配置缺项需单独处理 |

### 3.2 重点两张表

| 对象 | 实测结论 |
|---|---|
| **CDC_STATS_HOURLY_OVERVIEW** | **核验时缺失**。`ALL_OBJECTS`/`ALL_TABLES`/同义词/视图均未找到，任意可访问 owner 下无 `%HOURLY%` 对象。经负责人 2026-12-08 明确批准后已创建，建后结构见 §9。 |
| **CDC_STATS_KAFKA_OFFSET** | **已存在，可直接复用**。详见 §5。 |

---

## 4. 兼容对象与缺表汇总

- **兼容可复用（开发库已存在且结构匹配）**：
  1. CDC_STATS_CUMULATIVE_OVERVIEW
  2. CDC_STATS_DAILY_OVERVIEW
  3. CDC_STATS_DIM_CUMULATIVE
  4. CDC_STATS_DIM_DAILY
  5. CDC_STATS_KAFKA_OFFSET（含 §5 的兼容映射差异说明）
  6. CDC_STATS_TASK_CONFIG（表结构兼容，但缺任务配置行）
- **核验时缺失、已批准创建**：CDC_STATS_HOURLY_OVERVIEW（2026-12-08 执行，建后 0 行）
- **不兼容对象**：无。Kafka 进度表存在 CHAR/BYTE 与额外审计列的差异，但为兼容超集，已核实可复用（见 §5）。
- **待决事项**：`CDC_STATS_TASK_CONFIG` 的 `LARGE_SCREEN_KAFKA_STATS` 配置行缺失（§7）。

---

## 5. CDC_STATS_KAFKA_OFFSET 实测物理映射（写入功能 DATABASE.md）

| # | 列 | 实测类型 | BYTE/CHAR | 可空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| 1 | TASK_CODE | VARCHAR2(64) | CHAR（DATA_LENGTH 256 / CHAR_LENGTH 64 / CHAR_USED=C） | N | — | 主键第 1 列 |
| 2 | TOPIC_NAME | VARCHAR2(249) | **CHAR**（DATA_LENGTH 996 / CHAR_LENGTH 249 / CHAR_USED=C） | N | — | 主键第 2 列；**实际列名即 TOPIC_NAME**，与拟定一致 |
| 3 | PARTITION_ID | NUMBER(10,0) | — | N | — | 主键第 3 列 |
| 4 | NEXT_OFFSET | NUMBER(19,0) | — | N | — | 下一待读 Kafka offset |
| 5 | CREATE_TIME | DATE | — | N | SYSDATE | **额外必填审计列**（DATABASE.md 拟定未列） |
| 6 | UPDATE_TIME | DATE | — | N | SYSDATE | 进度写入时间 |

- 主键：`PK_CDC_STATS_KAFKA_OFFSET (TASK_CODE, TOPIC_NAME, PARTITION_ID)`，列序一致。
- CHECK：`CK_CDC_STATS_KAFKA_PARTITION (PARTITION_ID >= 0)`、`CK_CDC_STATS_KAFKA_NEXT (NEXT_OFFSET >= 0)`，均 ENABLED。
- 现有行：`COUNT(*) = 0`；新任务 `LARGE_SCREEN_KAFKA_STATS` + `PARTITION_ID=0` 行数 = 0。**全表无任何进度行，新任务分区 0 也无既有进度**。
- 与 DATABASE.md 拟定的差异及判定：
  - `TOPIC_NAME` 实测 249 **CHAR**，拟定 249 **BYTE**；AL32UTF8 下 249 CHAR 可容纳至多 996 字节，对 ASCII Kafka Topic 名行为一致，属**兼容超集**。
  - `TASK_CODE` 实测 64 CHAR（其余结果表为 BYTE 语义）；ASCII 任务编码内容一致，属**兼容超集**。
  - 多出 `CREATE_TIME DATE NOT NULL DEFAULT SYSDATE`，为额外必填审计列；插入不显式提供时由默认值填充，不影响读写。
- 结论：**结构兼容，采用现存表，不重建、不改名、不 ALTER**；已按实测将映射回写 `DATABASE.md`。

---

## 6. CDC_STATS_KAFKA_OVERVIEW 以外的原统计水位/进度表（仅上下文，不使用）

- `CDC_STATS_WATERMARK` 存在（0 行），`CDC_TOPIC_OFFSET` 存在（`NUM_ROWS` 统计值 5017）。
- 按任务要求，**不以** `CDC_TOPIC_OFFSET` 或旧 `CDC_STATS_WATERMARK` 代替本功能 Kafka 消费进度；本功能仅使用 `CDC_STATS_KAFKA_OFFSET`。

---

## 7. 任务配置与中心端配置核验

### 7.1 CDC_STATS_TASK_CONFIG

| 项 | 实测 |
|---|---|
| 表内总行数 | 1 |
| 现有行 | `TASK_CODE=LARGE_SCREEN_STATS`，`TASK_NAME=CDC大屏增量统计任务`，`ENABLED=1`，`STARTUP_DELAY_MINUTES=10`，`SCHEDULE_INTERVAL_MINUTES=60`，`SAFETY_DELAY_MINUTES=30`，`BATCH_SIZE=100000`，`MAX_BATCHES_PER_RUN=10`，`MAX_RUN_DURATION_SECONDS=180` |
| `LARGE_SCREEN_KAFKA_STATS` 精确匹配行数 | **0** |

- **配置缺项（独立报告，未补写）**：新任务编码无配置行。按 DESIGN/DATABASE，运行时应按 `LARGE_SCREEN_KAFKA_STATS` 读取启用标识与批大小；缺失时第 2 步消费启动将无法取得配置。
- 影响：不阻塞第 1 步建表；但第 2 步实现前必须由负责人决定该行取值（`ENABLED`、`BATCH_SIZE` 等）并单独授权写入。本报告不猜测取值、不提供未定值的 INSERT。
- 现有 `LARGE_SCREEN_STATS` 行为旧 Oracle 日志统计任务配置，本轮移除其调度链路，但**未删除、未修改**该行。

### 7.2 中心端与日志 Topic

| 项 | 实测 |
|---|---|
| CDC_SERVER 行数 | 1（唯一登记：`Server001`，`FG_ACTIVE=1`） |
| `server-log-topic-name` 行数 | 1（归属 `Server001`，`IS_EDITABLE=0`） |
| 值状态 | 非空、非空白，长度 23，取值 `cdc.sync.server.logs.v1` |
| 重复/孤立 | 无重复 key；无孤立 SERVER_ID 配置 |

- 结论：当前唯一中心端及其日志 Topic 配置可作为第 2 步消费目标来源；与 DESIGN/DATABASE 的取值路径（先 CDC_SERVER 唯一 SERVER_ID，再按 ID + CONFIG_KEY 取 CONFIG_VALUE）一致。

---

## 8. 实际执行记录

| 项 | 结果 |
|---|---|
| 只读查询执行 | 是（2026-12-08 16:16、18:02，开发库，仅 SELECT/数据字典） |
| DDL 执行 | **是**。2026-12-08 18:02:56（+08:00），经负责人明确批准，执行 1 条 `CREATE TABLE CDC_STATS_HOURLY_OVERVIEW` + 5 条 `COMMENT`；逐条成功（Table created / Comment created ×5）。 |
| 执行前复核 | 服务名 `prod.enmotech.com`、`SERVER_HOST=snoopy-linux`、`CURRENT_SCHEMA=CDC`、`USER=CDC`；目标表在 `ALL_TABLES`、`ALL_OBJECTS` 中计数均为 0。 |
| DML/配置写入 | **否**。任务配置缺项仅报告，未补写。 |
| Kafka 连接 | 否 |
| 前后端服务启动 | 否 |
| ZooKeeper 操作 | 否 |
| 写入数据库对象 | 新建 `CDC_STATS_HOURLY_OVERVIEW`（含主键、2 个 CHECK、5 条 COMMENT） |
| 回滚 | 未执行；如需回退须另获批准。 |

---

## 9. 已批准并执行的 SQL（开发库）

负责人 2026-12-08 明确批准本次展示的 1 条建表 + 5 条注释；Agent 于 2026-12-08 18:02:56 在开发库 Schema `CDC` 执行，逐条成功。执行记录见 [`EXECUTED_DEV_DDL.sql`](./EXECUTED_DEV_DDL.sql)。`CDC_STATS_KAFKA_OFFSET` 开发库已存在，未执行；其完整定义仅保留在 `PRODUCTION_DDL.sql` 供生产可能缺失时人工使用。

实际执行 SQL（6 条）：

```sql
CREATE TABLE CDC_STATS_HOURLY_OVERVIEW (
    TASK_CODE    VARCHAR2(64)   NOT NULL,
    STAT_HOUR    DATE           NOT NULL,
    TOTAL_COUNT  NUMBER(20,0)   NOT NULL,
    UPDATE_TIME  DATE           NOT NULL,
    CONSTRAINT PK_CDC_STATS_HOURLY_OVERVIEW PRIMARY KEY (TASK_CODE, STAT_HOUR),
    CONSTRAINT CK_CDC_STATS_HO_TOTAL CHECK (TOTAL_COUNT >= 0),
    CONSTRAINT CK_CDC_STATS_HO_HOUR  CHECK (STAT_HOUR = TRUNC(STAT_HOUR,'HH24'))
);

COMMENT ON TABLE  CDC_STATS_HOURLY_OVERVIEW             IS '大屏小时汇总结果表';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.TASK_CODE   IS '任务代码';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.STAT_HOUR   IS '统计小时（Asia/Shanghai本地整点，STAT_HOUR = TRUNC(STAT_HOUR,''HH24'')）';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.TOTAL_COUNT IS '该小时总条数（大于等于0，库内原子累加）';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.UPDATE_TIME IS '最近更新时间';
```

§12.2 审批要素：
1. **目标数据库与对象**：开发库 `192.168.174.65:1521/prod.enmotech.com`，Schema `CDC`，对象 `CDC_STATS_HOURLY_OVERVIEW`（批准执行前复核不存在）。
2. **目的**：为 Kafka 大屏统计提供“每任务每上海自然小时一行”的小时汇总结果表。
3. **影响范围**：新增 1 张空表及 3 个约束（1 个主键、2 个 CHECK）、1 条表注释与 4 条列注释（共 5 条 COMMENT）；不修改任何既有对象/数据。
4. **风险**：Oracle DDL 隐式提交，普通 ROLLBACK 无法撤销；若生产/开发误连或同名对象已存在会报错。执行前将复查对象仍缺失。
5. **回滚方式**：仅在确认“本任务新建且无业务数据”前提下，单独批准执行 `DROP TABLE CDC_STATS_HOURLY_OVERVIEW PURGE;`；回退方案不混入执行脚本。

### 9.1 逐条执行结果

| # | 语句 | 结果 |
|---|---|---|
| S1 | `CREATE TABLE CDC_STATS_HOURLY_OVERVIEW` | `Table created.` |
| S2 | `COMMENT ON TABLE` | `Comment created.` |
| S3 | `COMMENT ON COLUMN TASK_CODE` | `Comment created.` |
| S4 | `COMMENT ON COLUMN STAT_HOUR` | `Comment created.` |
| S5 | `COMMENT ON COLUMN TOTAL_COUNT` | `Comment created.` |
| S6 | `COMMENT ON COLUMN UPDATE_TIME` | `Comment created.` |

全部 6 条成功，无失败、无重跑；未执行授权范围外的 DDL/DML。

### 9.2 建后数据字典复核

| 项 | 实测 |
|---|---|
| 对象 | `CDC.CDC_STATS_HOURLY_OVERVIEW`，TABLE，VALID；CREATED/LAST_DDL_TIME = 2026-12-08 18:02:56；表空间 USERS |
| 字段 | TASK_CODE VARCHAR2(64 BYTE) NOT NULL；STAT_HOUR DATE NOT NULL；TOTAL_COUNT NUMBER(20,0) NOT NULL；UPDATE_TIME DATE NOT NULL（无默认值） |
| 主键 | `PK_CDC_STATS_HOURLY_OVERVIEW`，ENABLED，列序 TASK_CODE(1)、STAT_HOUR(2)；唯一索引 VALID |
| CHECK | `CK_CDC_STATS_HO_TOTAL (TOTAL_COUNT >= 0)`、`CK_CDC_STATS_HO_HOUR (STAT_HOUR = TRUNC(STAT_HOUR,'HH24'))`，均 ENABLED |
| NOT NULL 约束 | 4 个系统约束均 ENABLED，覆盖全部字段 |
| 注释 | 表注释“大屏小时汇总结果表”；4 条列注释与执行 SQL 一致 |
| 行数 | 0 |
| 触发器/依赖视图/关联序列 | 均为 0 |

注：`VARCHAR2(64)` 未显式声明 CHAR，实测按 `CHAR_USED=B`（BYTE 语义）。

---

## 10. 生产环境建表 SQL

见 [`PRODUCTION_DDL.sql`](./PRODUCTION_DDL.sql)，按对象分段：
- A. `CDC_STATS_HOURLY_OVERVIEW`（开发库曾缺失，已于 2026-12-08 按批准定义创建；生产若缺失可人工执行）；
- B. `CDC_STATS_KAFKA_OFFSET`（开发库已存在，按实测兼容映射给出完整定义；生产若已存在须先比对，不得覆盖）。

人工执行前须核对：生产 Schema/owner、对象是否已存在、表空间与权限。Oracle DDL 隐式提交。

---

## 11. 边界与遗留

- 本步止于第 1 步，等待复审；未进入第 2 步实现。
- 未实现启动时核表/建表逻辑；未修改前后端业务代码。
- 未清理旧汇总、未重置进度、未启动 Kafka 消费。
- 待决：① `LARGE_SCREEN_KAFKA_STATS` 配置行取值与写入授权；② Kafka 进度表 CHAR/BYTE 兼容差异是否接受（当前判定兼容复用，如需严格对齐 BYTE 需另立迁移任务）；③ 新建小时表的项目级单表文档目前为候选稿，正式批准与 `docs/database` 索引/SCHEMA/CHANGELOG 登记待负责人复审。
- A01～A12：`NOT_RUN`。

---

## 12. 文件清单

| 文件 | 用途 |
|---|---|
| `docs/features/large-screen/reports/LARGE-SCREEN-DEV-DB-001/REPORT.md` | 本核验报告 |
| `docs/features/large-screen/reports/LARGE-SCREEN-DEV-DB-001/verify_readonly.sql` | 只读核验查询（脱敏） |
| `docs/features/large-screen/reports/LARGE-SCREEN-DEV-DB-001/EXECUTED_DEV_DDL.sql` | 开发库已批准并实际执行的 6 条 SQL 及逐条结果记录 |
| `docs/features/large-screen/reports/LARGE-SCREEN-DEV-DB-001/PRODUCTION_DDL.sql` | 供生产人工执行的建表 SQL（拟议，未执行） |
| `docs/features/large-screen/DATABASE.md` | 回写 Kafka 进度表与小时表实测物理映射 |
| `docs/features/large-screen/README.md` | 任务行回写交付状态 |
| `docs/database/tables/CDC_STATS_HOURLY_OVERVIEW.md` | 新建小时表项目级单表物理文档（候选，待批准） |
