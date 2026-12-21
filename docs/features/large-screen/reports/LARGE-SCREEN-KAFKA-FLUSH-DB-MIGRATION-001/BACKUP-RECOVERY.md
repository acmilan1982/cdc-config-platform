# LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1 备份与恢复方案

- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1（步骤 2 离线修订交付件）
- 状态：PENDING_APPROVAL（仅方案与送审 SQL；本文件不构成任何执行、备份、恢复或服务操作授权）
- 材料版本：MIGRATION-001-BACKUP-RECOVERY-R1-20261221
- 适用范围：开发库与生产库分别执行；两环境均未执行，A03 仍 BLOCKED，A48～A64 仍 NOT_RUN
- 关联脚本：同目录 `DEV-MIGRATION.sql`、`PRODUCTION-MIGRATION.sql`、`VERIFY.sql`
- 关键原则：
  1. 恢复写操作（DDL/DML/建表/重建约束/回填）必须单独审批，不得沿用迁移执行授权。
  2. DDL 隐式提交且失败不可回滚；任一步失败立即停手、留证并标出所在阶段，禁止盲目重试、禁止自动续删；部分 DDL 已成功时，恢复作为另批单独审批处理。
  3. 不得用历史观察快照恢复明细；不得恢复过期统计快照覆盖后续新数据；不得回拨 Kafka 位点；不得覆盖 Kafka 五表结果与 `CDC_STATS_KAFKA_OFFSET` 后续状态。
  4. 备份、导出的原始数据与证据保存在受限目录（目录 700 / 文件 600，不在仓库、聊天或日志中扩散明文），仅保留 SHA-256 清单与脱敏结论。
  5. 水位表与旧任务行归属必须逐键核实：拒绝空任务键、未知任务及与批准清单不符内容（即使总数一致也要识别混入其他任务）；非空须先有逐键全列备份、校验及专项授权。开发库只允许空表，五张共享表旧任务行必须为 0，非零即停；禁止清空共享表、级联或变更 Kafka 数据。

## 1. 备份内容与分环境基线

### 1.1 开发库（DEV）

- 目标仅 `192.168.174.65:1521/prod.enmotech.com`（CDC / CDC，实例与容器 prod，DB_NAME PROD）。
- 复用 2026-12-18 配置备份及核验方法（见 `../LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/BACKUP-VERIFY-RECOVERY.md`）：
  - 备份包含 `CDC_STATS_TASK_CONFIG` 的 8 份元数据/原值文件，摘要清单中 `metadata_matches=true`、`overall_pass=true`；
  - 执行前必须重新比对：备份时效、各文件 SHA-256、在线元数据（列定义/默认/注释/约束/索引）与在线原值是否与备份一致；任一项不一致即停报，按审批刷新备份后重新核验；
  - 2026-12-18 的六表快照仅用于只读观察（含行数/和值），**不能恢复明细**，不得当作行级备份使用。
- 开发库需在 12-18 配置备份之外**补齐**：
  1. `CDC_STATS_TASK_CONFIG` 迁移前在线原值重导出（2 行全列，token 无损格式）及摘要，确认与 12-18 原值一致；
  2. `CDC_STATS_WATERMARK` 完整建表定义、列默认、约束、索引、表列注释及空表证明（当前基线 0 行，仍须在执行前重新证明为 0 行；非零即停）；
  3. 五张共享表与 `CDC_STATS_KAFKA_OFFSET` 的迁移前只读结构检查与 Kafka 行基线；旧任务行开发基线只允许 0，`VERIFY.sql PRE` 逐表复核为 0，非零即停报，不得删除；
  4. 受保护对象（`CDC_TOPIC_OFFSET`、`CDC_LOG_CORRECT`、`CDC_LOG_ERROR`、`CDC_STATS_KAFKA_OFFSET`）存在性及结构不变记录；
  5. 开发批量基线 1000、写入间隔基线 60（迁移前无该列，新增后为 60），与 `VERIFY.sql PRE` 打印的 `PRE_CONFIG_BASELINE_KAFKA` 及独立备份核对。

### 1.2 生产库（PROD）

- 连接端点、实例、库名、服务名、容器、会话用户、Schema/属主、版本前缀全部由负责人另行批准并在执行时显式输入；`PRODUCTION-MIGRATION.sql` 无默认目标、无开发库回退、无凭据；对象按已验证的 `CURRENT_SCHEMA`（必须等于 `EXPECTED_TABLE_OWNER`）无限定名访问。
- 生产备份须按**独立核准的对象与行数清单**准备，至少包含：
  1. `CDC_STATS_TASK_CONFIG` 完整元数据与全表原值（迁移前总行数 = 1 + 核准旧配置行数；旧配置行仅允许 0 或 1 行；旧行存在时才允许备份旧行）；
  2. `CDC_STATS_WATERMARK` 完整定义与逐键全列数据：先核实实际 `TASK_CODE` 与行数，拒绝空键、未知任务或与批准清单不符的行；核准行数可为 0 或非零；非零时必须先完成逐键全列数据备份、回放校验与专项授权（`CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED=YES`、`CONFIRM_WATERMARK_DROP_AUTHORIZED=YES`），总数相同但混入其他任务同样拒绝；
  3. 五张共享表旧任务 `LARGE_SCREEN_STATS` 行数核准清单；任一表非零时必须先完成逐键全列备份、核验与明确删除授权（`CONFIRM_OLD_DATA_BACKUP_VERIFIED=YES`、`CONFIRM_OLD_DATA_DELETE_AUTHORIZED=YES`），再执行迁移；清单为 0 时核实后跳过；
  4. 五张共享表 Kafka 行与 `CDC_STATS_KAFKA_OFFSET` 迁移前有序无损快照（用于离线逐键逐值比对，不得代替持久备份）；
  5. 生产备份文件另存受限目录并记录 SHA-256 清单，原始数据不进入 Git、聊天或普通日志。
- 生产若清单（配置行数/旧配置行数/五表旧任务行数/水位行数）与现场不符即数据漂移，脚本在首次写入前失败停止。
- 生产 `BATCH_SIZE` 迁移前核准原值用于 `VERIFY.sql POST_FIRST` 的逐字段基准比对，新增 `FLUSH_INTERVAL_SECONDS` 必须为 60（旧值不得被重置）。

## 2. SQL*Plus 变量与成功判定

### 2.1 替换变量（replacement variable，`&`）

- 迁移与核验脚本的输入均以 `ACCEPT 变量名 CHAR PROMPT '...'` 定义；脚本中 `'&变量名'` 仅在 PL/SQL 严格校验后作为字面值读入，不把输入或属主拼接进动态 SQL；动态查询仅使用固定字面量。
- 默认 `SET DEFINE ON` 且 `SET CONCAT '.'`（点号）。在 SQL*Plus 中，`&OWNER..表名` 会展开为 `属主.表名`（第一个点被 `CONCAT` 消耗，第二个点为字面点号）；**必须写两个点**。本文件所有对象 SQL 示例均使用 `&OWNER..表名`；R0 使用的 `&OWNER.表名` 写法错误（展开后会粘连为 `属主表名`），已全部撤回并修正。
- 使用前须在本会话定义：`ACCEPT OWNER CHAR PROMPT 'OWNER (approved table owner): '`（或交互式 `DEFINE OWNER = <已批准属主>`；开发库为 `CDC`，生产不得使用任何默认值）。验证展开：`SET VERIFY ON` 临时观察，或执行 `SELECT '&OWNER..CDC_STATS_WATERMARK' FROM dual;` 应得到 `CDC.CDC_STATS_WATERMARK`（仅开发示例）。
- 未定义替换变量会触发 `Enter value for <name>:` 交互提示；任何非预期 `Enter value for` 行均视为执行失败，不得把脚本或日志中的误提示当作正常输入。迁移/核验脚本的全部 `&` 仅对应本脚本 `ACCEPT` 项与 SQL*Plus 内置 `&_CONNECT_IDENTIFIER`，直接执行时不应出现 `Enter value for`。
- 输入不得包含单引号、换行、回车或制表符；脚本会显式拒绝 NULL、空串、纯空白、首尾空白与非法格式。确认项须明确输入 `YES`；仅确实不适用的条件分支按提示输入 `NA`，其他文本一律失败。

### 2.2 绑定变量（bind variable，`:`）

- 本文件元数据查询示例中的 `:owner`、`:table_name` 为绑定变量，不是替换变量；必须在同一会话先声明赋值：
  ```sql
  VARIABLE owner VARCHAR2(128)
  VARIABLE table_name VARCHAR2(128)
  EXEC :owner := 'CDC'            -- 仅开发示例；生产输入已批准属主
  EXEC :table_name := 'CDC_STATS_TASK_CONFIG'
  ```
  未声明即报 `SP2-0552: Bind variable "OWNER" not declared`。绑定变量不触发 `Enter value for`，若日志出现未声明绑定错误立即失败。
- 替换变量用于对象名/属主 SQL 示例（`&OWNER..表名`），绑定变量用于谓词值示例（`:owner`、`:table_name`）；二者不可混写。生产操作者须把 `:owner`、`:table_name` 赋值为已批准值。

### 2.3 错误与成功判定（不能只看退出码）

每次执行必须同时保存 SPOOL 日志与退出码，并逐项检查：
1. 退出码：`0` 成功；`2` OS 错误；`3` SQL/PLSQL 错误。
2. 日志不得出现 `ORA-`、`PLS-`、`SP2-` 错误（含 `ORA-20001`、`SP2-0552`、`SP2-0332` 等）；SP2- 客户端错误不触发 `WHENEVER SQLERROR`，必须单独检查日志。
3. 日志不得出现任何非预期 `Enter value for` 提示（未定义替换变量）。
4. 成功标识必须恰好出现一次：迁移为 `MIGRATION_001_DEV_SUCCESS_MARKER` 或 `MIGRATION_001_PROD_SUCCESS_MARKER`（重复运行完整目标态为 `STATE=ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES`，不重置运维值）；仅核验为 `MIGRATION_001_VERIFY_PRE_OK_MARKER`、`MIGRATION_001_VERIFY_POST_FIRST_PASS_MARKER` 或 `MIGRATION_001_VERIFY_RECHECK_OK_MARKER`，并与模式一致。
5. 核验模式还要检查对应 SCOPE 行（PRE 仅迁移前状态、RECHECK 不作整体通过）；`POST_FIRST` 还须检查 `POST_FIRST_RETAINED_FIELDS_MATCH=YES` 与 `EXTERNAL_SNAPSHOT_EVIDENCE confirm=YES ref=...`，并附对应外部快照比对证据。
6. 失败后立即停止；DDL 已隐式提交的部分按第 5 节人工处置，禁止改写脚本绕过断言或重复运行。

## 3. 备份提取与核验（只读，执行前审批窗口内人工执行）

### 3.1 通用元数据导出（只读）

在已获批准的只读会话中，对目标 Schema 的指定对象逐项导出；中文注释必须使用正确字符集环境，若出现乱码即停止并修正客户端环境，不得基于乱码判读。结果附带 `SPOOL` 与时间戳并计算 SHA-256。以下 SQL 中的 `:owner`/`:table_name` 按 2.2 节绑定变量输入；对象属主占位使用 `&OWNER..`（按 2.1 节定义并核对展开结果为 `属主.对象名`）。

```sql
-- 对象存在性与类型
SELECT owner, object_name, object_type, status
  FROM all_objects
 WHERE owner = :owner
   AND object_name IN (
     'CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK',
     'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW',
     'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY',
     'CDC_STATS_HOURLY_OVERVIEW','CDC_STATS_KAFKA_OFFSET',
     'CDC_TOPIC_OFFSET','CDC_LOG_CORRECT','CDC_LOG_ERROR')
 ORDER BY object_name, object_type;

-- 列定义（含隐藏列检查）
SELECT column_id, column_name, data_type, data_length, data_precision, data_scale,
       nullable, data_default, hidden_column
  FROM all_tab_cols
 WHERE owner = :owner AND table_name = :table_name
 ORDER BY column_id;

-- 表列注释
SELECT 'TABLE' AS kind, table_name AS name, comments
  FROM all_tab_comments
 WHERE owner = :owner AND table_name = :table_name
UNION ALL
SELECT 'COLUMN', column_name, comments
  FROM all_col_comments
 WHERE owner = :owner AND table_name = :table_name
 ORDER BY 1, 2;

-- 约束（含条件文本与生成方式）
SELECT con.constraint_name, con.constraint_type, con.status, con.validated, con.generated,
       con.search_condition_vc,
       (SELECT LISTAGG(cc.column_name, ',') WITHIN GROUP (ORDER BY cc.position)
          FROM all_cons_columns cc
         WHERE cc.owner = con.owner AND cc.table_name = con.table_name
           AND cc.constraint_name = con.constraint_name) AS cols
  FROM all_constraints con
 WHERE con.owner = :owner AND con.table_name = :table_name
 ORDER BY con.constraint_name;

-- 索引与索引列
SELECT i.index_name, i.uniqueness, i.index_type, i.status,
       (SELECT LISTAGG(ic.column_name, ',') WITHIN GROUP (ORDER BY ic.column_position)
          FROM all_ind_columns ic
         WHERE ic.index_owner = i.owner AND ic.index_name = i.index_name) AS cols
  FROM all_indexes i
 WHERE i.table_owner = :owner AND i.table_name = :table_name
 ORDER BY i.index_name;

-- 完整建表/索引/注释 DDL（与上述字典结果交叉核验）
SELECT DBMS_METADATA.GET_DDL('TABLE', :table_name, :owner) FROM dual;
SELECT DBMS_METADATA.GET_DDL('INDEX', index_name, owner)
  FROM all_indexes
 WHERE table_owner = :owner AND table_name = :table_name;
SELECT DBMS_METADATA.GET_DDL('COMMENT', table_name, owner)
  FROM all_tab_comments
 WHERE owner = :owner AND table_name = :table_name;
```

注：`DBMS_METADATA.GET_DDL` 结果与字典结果若不一致，以现场实际为准并停止执行；未获权限时不得绕过，缺失备份即停止。

### 3.2 水位表专项备份（空表证明或逐键全列有行备份）

执行前须同时取得并审阅以下结果（`&OWNER..CDC_STATS_WATERMARK` 已在会话中按 2.1 节定义属主并核对展开）：

```sql
-- 水位表行数、任务归属与非法行检查（拒绝空键/未知/混入任务，即使总数一致）
SELECT COUNT(*) AS row_count,
       NVL(SUM(CASE WHEN TASK_CODE IS NULL OR TRIM(TASK_CODE) IS NULL THEN 1 ELSE 0 END), 0) AS empty_key,
       NVL(SUM(CASE WHEN TASK_CODE IS NOT NULL AND TRIM(TASK_CODE) IS NOT NULL
                     AND TASK_CODE <> 'LARGE_SCREEN_STATS' THEN 1 ELSE 0 END), 0) AS unknown_task,
       NVL(SUM(CASE WHEN LOG_TYPE IS NULL OR LOG_TYPE NOT IN ('CORRECT','ERROR')
                     THEN 1 ELSE 0 END), 0) AS bad_log_type
  FROM &OWNER..CDC_STATS_WATERMARK;

-- 有行时逐键全列明细（按主键有序）
SELECT task_code, log_type, last_log_id, last_batch_id,
       TO_CHAR(last_batch_time, 'YYYY-MM-DD HH24:MI:SS') AS last_batch_time,
       total_processed,
       TO_CHAR(create_time, 'YYYY-MM-DD HH24:MI:SS') AS create_time,
       TO_CHAR(update_time, 'YYYY-MM-DD HH24:MI:SS') AS update_time
  FROM &OWNER..CDC_STATS_WATERMARK
 ORDER BY task_code, log_type;

-- 专属与依赖检查（任一非零即停止，不得退役）
SELECT 'DBA_DEPENDENCIES' AS chk, COUNT(*) AS cnt
  FROM dba_dependencies
 WHERE referenced_owner = :owner AND referenced_name = 'CDC_STATS_WATERMARK'
UNION ALL
SELECT 'DBA_TRIGGERS', COUNT(*) FROM dba_triggers
 WHERE table_owner = :owner AND table_name = 'CDC_STATS_WATERMARK'
UNION ALL
SELECT 'DBA_SYNONYMS', COUNT(*) FROM dba_synonyms
 WHERE table_owner = :owner AND table_name = 'CDC_STATS_WATERMARK'
UNION ALL
SELECT 'DBA_TAB_PRIVS', COUNT(*) FROM dba_tab_privs
 WHERE owner = :owner AND table_name = 'CDC_STATS_WATERMARK' AND grantee <> :owner
UNION ALL
SELECT 'DBA_COL_PRIVS', COUNT(*) FROM dba_col_privs
 WHERE owner = :owner AND table_name = 'CDC_STATS_WATERMARK' AND grantee <> :owner
UNION ALL
SELECT 'DBA_MVIEW_LOGS', COUNT(*) FROM dba_mview_logs
 WHERE master = 'CDC_STATS_WATERMARK'
UNION ALL
SELECT 'DBA_SOURCE_HITS', COUNT(*) FROM dba_source
 WHERE UPPER(text) LIKE '%CDC_STATS_WATERMARK%';
```

- 空表证明：`row_count = 0`、`empty_key = 0`、`unknown_task = 0`、`bad_log_type = 0` 且以上依赖检查全为 0，并保存查询输出与时间戳；执行前脚本仍在线复核这些条件（含归属/混入任务检查）。
- 有行时：必须按第 3.3 节生成逐键全列 token 备份文件、解码回放校验与 SHA-256 清单，并在 `PRODUCTION-MIGRATION.sql` 中填写 `EXPECTED_WATERMARK_ROWS > 0` 且确认 `CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED=YES`、`CONFIRM_WATERMARK_DROP_AUTHORIZED=YES`。开发库基线为 0 行，若现场非零立即停止，不得删除或清空。

### 3.3 行数据无损 token 备份（配置表、水位表、旧统计行）

- 复用 2026-12-18 备份的 token 无损导出方法：逐行 `ROW_BEGIN` / `FIELD` / `ROW_END` / `COUNT` / `TABLE_END`，字段按 `N`（NULL）、`T<len>:<hex>`（字符）、`M<len>:<hex>`（数值）、`D<len>:<hex>`（日期格式化的无损编码）记录；导出后使用配套 Python 解码器回放解析并校验字段数与行数。
- 数据导出列清单必须由字典视图动态取得（不得手写漏列）；以水位表为例的导出输入查询（所有对象访问使用 `&OWNER..表名`）：

```sql
SELECT column_name, data_type, data_length, data_precision, data_scale, nullable,
       data_default, column_id
  FROM all_tab_cols
 WHERE owner = :owner AND table_name = 'CDC_STATS_WATERMARK'
   AND hidden_column = 'NO'
 ORDER BY column_id;

SELECT task_code, log_type, last_log_id, last_batch_id, last_batch_time,
       total_processed, create_time, update_time
  FROM &OWNER..CDC_STATS_WATERMARK
 ORDER BY task_code, log_type;
```

- 旧任务共享行导出（仅当核准清单非零时）：逐表按 `WHERE TASK_CODE = 'LARGE_SCREEN_STATS'` 全列导出，并同时核对空键/未知任务/混入行；导出总数须等于核准值且仅含该任务键；Kafka 行不得混入该备份。开发库只允许各表旧任务行为 0，非零即停。

```sql
SELECT COUNT(*) FROM &OWNER..CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
SELECT COUNT(*) FROM &OWNER..CDC_STATS_DAILY_OVERVIEW      WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
SELECT COUNT(*) FROM &OWNER..CDC_STATS_DIM_CUMULATIVE      WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
SELECT COUNT(*) FROM &OWNER..CDC_STATS_DIM_DAILY           WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
SELECT COUNT(*) FROM &OWNER..CDC_STATS_HOURLY_OVERVIEW     WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
```

- 旧配置 `LARGE_SCREEN_STATS` 行仅在核准 `EXPECTED_OLD_CONFIG_ROWS=1` 时存在：删除前保存原值（含任务名/开关/批量/审计值）与旧五列原值；删除后脚本不再读取旧行，回退时按备份重建。
- 文件保存：受限目录权限 700、文件权限 600，无凭据、无明文日志外泄；每份文件生成 SHA-256 清单并由保管人复核；恢复前重新核对摘要与解码结果，任何不一致即停止。
- 12-18 已核验的 8 份文件及摘要沿用；新导出的水位表/旧任务行/在线配置原值须追加到本次备份清单并记录生成时间、来源对象、行数与 SHA-256。

### 3.4 有序无损前后快照与离线比对（Kafka 五表、位点、保留值）

- 导出方式：在受限目录（700/600）中，以独立新会话分别执行 `VERIFY.sql`（`PRE` 与 `POST_FIRST`；日常可选 `RECHECK`），输入 `SNAPSHOT_EXPORT=YES`，并用 SQL*Plus `SPOOL` 保存完整日志（`SET LINESIZE 4000`、`SET SERVEROUTPUT ON SIZE UNLIMITED`、`SET TRIMSPOOL ON`）。快照行由脚本按固定表顺序与各表主键 `ORDER BY` 输出，字段全列无损编码（`N` 或 `V<长度>:<值>`），不使用总数代替逐键逐值：`SNAP_CONFIG|KAFKA|...`（保留字段）、`SNAP_KAFKA|<表>|...`（五张共享表 Kafka 行）、`SNAP_OFFSET|CDC_STATS_KAFKA_OFFSET|...`（位点全列）。PRE 还可能输出 `SNAP_CONFIG|OLD|...`（旧配置行，仅作删除前留档，不参与前后一致性 diff）。
- 离线比对（在受限目录执行，不连接数据库）：
  ```bash
  awk -F'|' '($1=="SNAP_CONFIG" && $2=="KAFKA") || $1=="SNAP_KAFKA" || $1=="SNAP_OFFSET"' pre.log  > pre.snap
  awk -F'|' '($1=="SNAP_CONFIG" && $2=="KAFKA") || $1=="SNAP_KAFKA" || $1=="SNAP_OFFSET"' post.log > post.snap
  diff -u pre.snap post.snap > snap.diff
  test ! -s snap.diff && echo SNAPSHOT_DIFF_EMPTY
  sha256sum pre.log post.log pre.snap post.snap > snapshot.sha256
  ```
  同时人工核对完整日志中各恰有一次 `SNAPSHOT_BEGIN|PRE`/`SNAPSHOT_END|PRE` 与 `SNAPSHOT_BEGIN|POST_FIRST`/`SNAPSHOT_END|POST_FIRST`，且两条 `SNAP_CONFIG|KAFKA|` 行存在并逐字节一致。
- 失败判定（任一即不得通过，必须停止并留证）：快照未导出或缺少 BEGIN/END 标记；`SNAP_CONFIG|KAFKA|` 行缺失；`diff` 非空（缺行、多行或任意字段/列值变化）；文件不可读、日志截断、SHA-256 与清单不符；仅用行数/总数相同替代逐键逐值比较；`CONFIRM_EXTERNAL_SNAPSHOT_MATCH=YES` 但无对应引用文件与证据。`POST_FIRST` 缺少外部快照比对确认或证据时不得给出整体 PASS。
- 证明范围：库内只读核验证明当下结构、归属、旧行 0/水位表不存在、写入间隔 60，并将 Kafka 保留字段与独立核准的迁移前基准逐字段比对（开发批量 1000）；外部快照离线比对证明快照窗口内 Kafka 五表与位点逐键逐值未变。二者均需要；缺少任一项证据不得认定整体通过。`RECHECK` 仅观察当前状态，允许运维后续调整，不比对基准、不重置、不作整体通过。

## 4. 完整性与可恢复性核验清单

- [ ] 备份生成时间在批准窗口内，现场无写入（旧实例已停止、无并发写入）。
- [ ] 备份目录/文件权限符合 700/600；不含连接凭据或原始数据外泄；清单可审查；`&OWNER..` 展开已核对为 `属主.对象名`，无未定义变量/`Enter value for` 误提示。
- [ ] 配置表元数据（列/默认/注释/约束/索引）与在线重导出完全一致；原值逐行一致；批量原值在 `NUMBER(9,0)` 可表示范围内。
- [ ] 水位表完整定义、默认、约束、索引、表列注释齐备；实际 `TASK_CODE`/行数与核准清单一致且无空键/未知/混入任务；空表证明或有行逐键全列备份齐备且可解码。
- [ ] 五表旧任务行开发基线为 0（非零即停）；生产核准清单与现场逐表计数、任务归属及备份行数一致。
- [ ] `CDC_STATS_KAFKA_OFFSET` 与五表 Kafka 行为只读对比基线，不替代数据备份；PRE/POST_FIRST 快照已导出、摘要已记录并可离线 diff。
- [ ] 已演练/推演恢复顺序与审批点；恢复写操作授权、维护窗口与执行账户权限均已明确。
- [ ] 已确认新代码改造完成（旧实体仍引用旧五列时不得迁移）。

## 5. 失败阶段识别与恢复顺序

> 恢复前先记录当前现场（结构、行数、每表 Kafka 行摘要、offset 当前值、已执行阶段与退出码），不得自动重跑或自动续删。任一步失败立即停止并留证；部分 DDL 已隐式提交时，恢复作为另批单独审批处理。恢复写操作须单独审批。

### 5.1 配置表各阶段状态与对应处置

| 阶段 | 现场特征（脚本阶段标识） | 已完成副作用 | 恢复要点 |
|---|---|---|---|
| 预检失败 | `PRECHECK_*` / `CLASSIFY_CONFIG_STATE` | 无写入 | 修正数据/权限/备份/输入或查清漂移后重新审批执行；不得跳过断言 |
| 完整目标态复核 | `VERIFY_ALREADY_COMPLETE` | 无写入 | 只读复核并输出 `STATE=ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES`，不重置运维值；不视为失败 |
| B1 后 | `DROP_CK_CDC_STATS_CFG_BATCH`；约束 18 | 删除 `CK_CDC_STATS_CFG_BATCH`（仅约束 `BATCH_SIZE` 的批量范围，区别于 `CK_CDC_STATS_CFG_BATCHES`） | 重新添加同名 CHECK `BATCH_SIZE BETWEEN 1000 AND 1000000`，恢复 19 约束；`CK_CDC_STATS_CFG_BATCHES` 属 `MAX_BATCHES_PER_RUN`，此时仍应存在；数据未动 |
| B2 后 | `ADD_BATCH_SIZE_NEW`；13 可见列 | 新增可空无默认 `BATCH_SIZE_NEW NUMBER(9,0)` | 确认无复制值需保留后 `DROP COLUMN BATCH_SIZE_NEW`，恢复 12 列；原列未动 |
| B3 后 | `COPY_BATCH_SIZE` 已提交；临时列有值 | 临时列复制原值（原 `BATCH_SIZE` 仍在） | 核对临时列值等于原列后删除临时列；原表数据未改 |
| B4 后 | `DROP_OLD_BATCH_SIZE`；约束 17 | 旧 `BATCH_SIZE` 已删，临时列保留原值 | 需按 5.2 恢复 `BATCH_SIZE NUMBER(10,0) DEFAULT 200000 NOT NULL` 与原值；临时列作为值来源，逐值核对后替换并删临时列；重建原 CHECK |
| B5 后 | `RENAME_BATCH_SIZE_NEW` | `BATCH_SIZE` 为可空 `NUMBER(9,0)` 无默认 | 先验证所有值适配 `NUMBER(10,0)`，再以临时列方式恢复 `NUMBER(10,0) NOT NULL DEFAULT 200000`，补原 CHECK 与注释 |
| B6 后 | `MODIFY_BATCH_SIZE_DEFAULT_5000` / `COMMENT_BATCH_SIZE` | 默认 5000 与新注释 | 恢复默认 200000 与原注释；其余随 B5 一并还原 |
| B7 后 | `ADD_FLUSH_INTERVAL_SECONDS` | 新增可空 `NUMBER(9,0) DEFAULT 60` 且存量行为 60、新注释 | 先备份该列当前值（若运维已调整），再删除该列并恢复配置表注释；不得丢失运维值 |
| B8 后 | `DROP_CK_CDC_STATS_CFG_START_DELAY/INTERVAL/DELAY/BATCHES/DURATION`（可能部分已删） | 部分旧命名 CHECK 已删 | 仅重建缺失的旧命名 CHECK（逐项核对存在性，条件按基线），恢复至 19 约束；`CK_CDC_STATS_CFG_BATCHES` 作用于 `MAX_BATCHES_PER_RUN`，勿与 `CK_CDC_STATS_CFG_BATCH` 混淆 |
| B9 后 | `DROP_OLD_FIVE_COLUMNS` | 旧五列已删，配置表为最终 8 列形态、仍有 1 或 2 行 | 按 5.2 重建旧五列及默认/NOT NULL/原 CHECK/注释，并按备份逐行恢复旧列原值；恢复前先做当前状态备份 |
| C1 后 | `DELETE_CONFIG_OLD_TASK` 已提交（或 PROD 旧行清单为 0 的合法跳过） | 配置表旧任务行已删，剩 Kafka 1 行 | 先完成结构恢复（若也处于 B9），再按备份逐列插入 `LARGE_SCREEN_STATS` 原行；检查主键冲突；删除后校验只断言旧行 0/Kafka 1/保留字段不变，恢复须依赖备份而非旧行读取 |
| C2 后 | `DELETE_OLD_TASK` 逐表提交（可能部分表已删）或 DEV 零行跳过 | 五表中部分/全部旧任务行已删 | 按逐表审批的逐键全列备份恢复缺失旧任务行（仅旧任务键，不触碰 Kafka 行）；主键冲突即停止人工核对；禁止清空共享表 |
| C3 后 | `DROP_TABLE_CDC_STATS_WATERMARK` | 水位表已删 | 按备份定义重建水位表（初始空表或有行按备份插入）；重建约束/索引/注释并核对 10 约束与结构；不得用过期快照或省略任务归属核验 |
| 最终验证失败 | `FINAL_VERIFY` | 迁移主体已完成但核验不通过 | 停止对外启动，重新取证；按差异定位是数据漂移、依赖、权限还是结构不符；不得盲目回滚或重跑，必要时按 5.2 审批回退旧程序 |

### 5.2 回退旧程序的恢复顺序（须单独审批）

前提：决定回退旧程序时，先停止新程序实例（单独审批），确认无并发写入，并对当前状态重新做完整备份（保留迁移后运维调整值、Kafka 五表当前状态与 offset 当前值；**不得**回拨 `CDC_STATS_KAFKA_OFFSET` 或 Kafka 位点）。部分 DDL 已成功时，恢复本批另案审批，禁止在失败会话中自动续做剩余 DDL。

1. **冻结与备份**：记录当前各表结构/行数/摘要；备份配置表当前 8 列全量数据（含运维新值）、水位表当前状态（若存在）、五表 Kafka 行当前状态；不恢复过期统计快照。
2. **恢复配置表结构到迁移前 12 列**（按当前阶段最小变更）：
   - 若处于 B1～B3：按 5.1 最小步骤退回；
   - 若已到 B4 及以后：先以临时列方式将 `BATCH_SIZE` 恢复为 `NUMBER(10,0) DEFAULT 200000 NOT NULL`（先验证所有值在 `NUMBER(10,0)` 范围内，不满足即停），逐值核对后替换；如 `FLUSH_INTERVAL_SECONDS` 仍存在，先备份其当前值再删除该列；按基线补回五个旧列（`STARTUP_DELAY_MINUTES NUMBER(6,0) DEFAULT 10 NOT NULL`、`SCHEDULE_INTERVAL_MINUTES NUMBER(6,0) DEFAULT 60 NOT NULL`、`SAFETY_DELAY_MINUTES NUMBER(6,0) DEFAULT 30 NOT NULL`、`MAX_BATCHES_PER_RUN NUMBER(6,0) DEFAULT 10 NOT NULL`、`MAX_RUN_DURATION_SECONDS NUMBER(10,0) DEFAULT 180 NOT NULL`）；按迁移前快照逐行恢复 Kafka 行（及旧配置行若存在）旧列原值，严禁以默认值/Java 兜底值覆盖原配置；重建 7 个旧命名 CHECK（含 `CK_CDC_STATS_CFG_BATCH` 与 `CK_CDC_STATS_CFG_BATCHES`）与注释，恢复 19 约束、12 列、主键与索引。
   - 恢复后核对：12 列定义/默认/注释、19 约束、2 行（若旧配置行已删则先按第 3 步补回旧行）、Kafka 保留字段与迁移前一致。
3. **恢复旧配置行**：若 C1 已执行，先从备份读取 `LARGE_SCREEN_STATS` 原行，按完整 12 列原值插入；检查主键冲突（冲突即停）；随后核对两行原值。
4. **恢复旧任务统计行**：若 C2 已执行，仅按各表旧任务逐键全列备份恢复 `LARGE_SCREEN_STATS` 行；不得触碰或覆盖 Kafka 行；任一主键冲突或有新任务行存在即停止人工核对；禁止清空共享表。DEV 零行跳过无需恢复。
5. **恢复水位表**：若 C3 已执行，按备份重建 `CDC_STATS_WATERMARK`（见 5.3 重建参照）并恢复备份行（空则保持空）；核对 8 列/默认/注释、10 约束、主键唯一索引、行数与备份一致。**注意**：若回退后旧统计任务 `ENABLED=1` 且水位为空/偏旧，重启旧程序可能重新扫描或重算统计，须由负责人评估是否在旧程序启动前保持停用或调整开关（修改属写操作，需单独审批）。
6. **启动旧程序与验证**：经审批启动旧程序；按既有大屏只读查询/日志验证续读正常；检查未出现重复统计或异常写入；保留日志与恢复记录。恢复过程禁止恢复过期统计快照覆盖现有结果，禁止回拨 Kafka 位点。
7. **若仅需修复新程序而非回退**：禁止重跑迁移脚本；按失败阶段和当前结构人工补齐缺失目标对象/约束/数据（逐项核对与审批），修复后运行 `VERIFY.sql` 对应模式（修复后首次运行使用 `POST_FIRST` 并完成基准比对与外部快照核验；日常使用 `RECHECK`，不重置值）。

### 5.3 水位表重建参照（仅方案，执行需单独审批）

以下定义依据迁移前基线（生产须以获批的实际备份元数据为准，先比对再重建）；`&OWNER..表名` 按第 2.1 节定义属主并核对展开为 `属主.表名`：

```sql
CREATE TABLE &OWNER..CDC_STATS_WATERMARK (
  TASK_CODE         VARCHAR2(64)   NOT NULL,
  LOG_TYPE          VARCHAR2(10)   NOT NULL,
  LAST_LOG_ID       NUMBER(19,0)   DEFAULT 0 NOT NULL,
  LAST_BATCH_ID     VARCHAR2(64),
  LAST_BATCH_TIME   DATE,
  TOTAL_PROCESSED   NUMBER(20,0)   DEFAULT 0 NOT NULL,
  CREATE_TIME       DATE           DEFAULT SYSDATE NOT NULL,
  UPDATE_TIME       DATE           DEFAULT SYSDATE NOT NULL,
  CONSTRAINT PK_CDC_STATS_WATERMARK PRIMARY KEY (TASK_CODE, LOG_TYPE),
  CONSTRAINT CK_CDC_STATS_WM_LAST_LOG_ID CHECK (LAST_LOG_ID >= 0),
  CONSTRAINT CK_CDC_STATS_WM_LOG_TYPE CHECK (LOG_TYPE IN ('CORRECT', 'ERROR')),
  CONSTRAINT CK_CDC_STATS_WM_TOTAL_PROC CHECK (TOTAL_PROCESSED >= 0)
);

COMMENT ON TABLE &OWNER..CDC_STATS_WATERMARK IS '大屏统计水位表（CORRECT/ERROR 独立水位）';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.TASK_CODE IS '任务代码';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.LOG_TYPE IS '日志类型：CORRECT=正确日志 ERROR=错误日志';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.LAST_LOG_ID IS '已成功统计到的最后一条CDC_LOG_ID';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.LAST_BATCH_ID IS '最后成功批次标识';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.LAST_BATCH_TIME IS '最后批次完成时间';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.TOTAL_PROCESSED IS '累计已处理日志条数';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.CREATE_TIME IS '记录创建时间';
COMMENT ON COLUMN &OWNER..CDC_STATS_WATERMARK.UPDATE_TIME IS '记录最后更新时间';
```

重建后必须验证：8 列顺序/类型/默认/可空、10 约束（主键 + 3 命名 CHECK + 6 系统 NOT NULL）、主键唯一索引、表列注释；若系统 NOT NULL 约束名与基线不同不视为失败（脚本按列匹配系统 NOT NULL 且不硬编码名称），但结构/条件必须一致。若生产备份显示水位表索引名/定义不同，以获批备份并重新核验为准。

## 6. 审批点与禁止事项

- 审批点：
  1. 迁移执行：开发库、生产库分别单独审批（当前均为 PENDING_APPROVAL；材料发布与复审结论不替代写入授权）。
  2. 补备份/新导出操作：属只读查询，按数据库访问规则执行；备份与快照文件写入受限目录（700/600）并用 SHA-256 清单保管。
  3. 恢复/回退写操作：单独审批（含完整 SQL、目标对象、影响行数、风险、回滚方式）；部分 DDL 已提交后的恢复另批审批。
  4. 服务停止/启动：单独审批。
- R1 撤回的 R0 结论：撤回 R0 关于 POST 无基准比对即可整体通过、空确认/空白输入可被阻断、`&OWNER.表名` 占位可直接使用、删除后仍读取旧行以及水位表仅核对总数即可退役等不成立结论；以本 R1 脚本与本节规则为准。
- 禁止事项：
  - 不得把 12-18 或任何历史观察快照当明细恢复；
  - 不得恢复过期统计快照覆盖后续新数据或 Kafka 结果；
  - 不得修改/回拨 `CDC_STATS_KAFKA_OFFSET` 位点，不得改动 `CDC_TOPIC_OFFSET`、日志表、无关作业、视图或隔离 Schema 资源；
  - 不得清空五张共享表、不得级联删除、不得扩大删除范围；
  - 不得在未经单独审批的情况下执行本文件中的任何恢复 SQL；
  - 不得在仓库、日志或聊天中复制凭据、原始数据或受限证据。
