# LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001 · 备份、校验与失败恢复

状态：PENDING_APPROVAL（仅审批材料，不构成数据库执行授权）。本轮未连接数据库、未执行任何 SQL、未进行真实备份或迁移。以下命令均由人工在获得相应执行授权后经批准的连接方式执行；不包含连接命令、密码或密钥。生产执行时必须将 `<OWNER>` 等占位符替换为已核对的生产实际值，禁止把开发库值当作生产默认值。

## 1. 配置定义与原值备份（包 A / 包 B 执行前均需完成）

### 1.1 备份内容

对目标表 `<OWNER>.CDC_STATS_TASK_CONFIG` 至少备份：

1. 表 DDL 与对象元数据：列定义、默认值、注释、约束、约束列、索引及主键。
2. 全部任务配置行的全部可见列原值（不得只导出部分列；若包 A 已执行，导出列中同时包含 `FLUSH_INTERVAL_SECONDS`）。
3. 备份时的只读计数与对象状态快照，用于核对备份完整性。

### 1.2 参考只读导出脚本（人工执行，非自动执行）

```sql
-- 在已核验身份的只读会话中执行；请将 <OWNER> 与 <SECURE_PATH> 替换为经批准的值。
SET ECHO OFF
SET FEEDBACK OFF
SET PAGESIZE 0
SET LINESIZE 32767
SET LONG 1000000
SET LONGCHUNKSIZE 32767
SET TRIMSPOOL ON
SET HEADING ON
SET COLSEP '|'

-- 1) 表 DDL
SPOOL <SECURE_PATH>/CDC_STATS_TASK_CONFIG_ddl_before.txt
SELECT DBMS_METADATA.GET_DDL('TABLE', 'CDC_STATS_TASK_CONFIG', '<OWNER>') FROM dual;
SPOOL OFF

-- 2) 列定义与默认值
SPOOL <SECURE_PATH>/CDC_STATS_TASK_CONFIG_columns_before.txt
SELECT column_id, column_name, data_type, data_length, data_precision, data_scale,
       nullable, data_default
  FROM all_tab_cols
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
   AND hidden_column = 'NO'
 ORDER BY column_id;
SPOOL OFF

-- 3) 列注释
SPOOL <SECURE_PATH>/CDC_STATS_TASK_CONFIG_comments_before.txt
SELECT column_name, comments
  FROM all_col_comments
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY column_name;
SPOOL OFF

-- 4) 约束与约束列
SPOOL <SECURE_PATH>/CDC_STATS_TASK_CONFIG_constraints_before.txt
SELECT constraint_name, constraint_type, status, validated, generated,
       search_condition_vc, r_constraint_name, delete_rule
  FROM all_constraints
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY constraint_name;
SPOOL OFF

SPOOL <SECURE_PATH>/CDC_STATS_TASK_CONFIG_cons_columns_before.txt
SELECT constraint_name, column_name, position
  FROM all_cons_columns
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY constraint_name, position;
SPOOL OFF

-- 5) 索引信息
SPOOL <SECURE_PATH>/CDC_STATS_TASK_CONFIG_indexes_before.txt
SELECT i.index_name, i.uniqueness, i.status, i.index_type,
       ic.column_name, ic.column_position
  FROM all_indexes i
  LEFT JOIN all_ind_columns ic
    ON ic.index_owner = i.owner
   AND ic.index_name = i.index_name
 WHERE i.table_owner = '<OWNER>'
   AND i.table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY i.index_name, ic.column_position;
SPOOL OFF
```

原值导出（全部可见列；以下为原始 12 列模板；若 `FLUSH_INTERVAL_SECONDS` 已存在，必须在 SELECT 列表中追加该列）：

```sql
SET ECHO OFF
SET FEEDBACK OFF
SET PAGESIZE 0
SET LINESIZE 32767
SET TRIMSPOOL ON
SET HEADING OFF
SET COLSEP '|'

SPOOL <SECURE_PATH>/CDC_STATS_TASK_CONFIG_rows_before.txt
SELECT TASK_CODE,
       TASK_NAME,
       ENABLED,
       STARTUP_DELAY_MINUTES,
       SCHEDULE_INTERVAL_MINUTES,
       SAFETY_DELAY_MINUTES,
       BATCH_SIZE,
       MAX_BATCHES_PER_RUN,
       MAX_RUN_DURATION_SECONDS,
       TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS'),
       TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS'),
       NVL(UPDATED_BY, '<NULL>')
  FROM <OWNER>.CDC_STATS_TASK_CONFIG
 ORDER BY TASK_CODE;
SPOOL OFF

-- 计数核对（只读）
SELECT COUNT(*) AS TOTAL_ROWS, COUNT(DISTINCT TASK_CODE) AS DISTINCT_TASK_CODES
  FROM <OWNER>.CDC_STATS_TASK_CONFIG;
```

要求：

- 备份文件存放在受控目录，限制访问权限；不包含数据库密码或连接凭据。
- 导出完成后在操作系统层面核对文件非空、行数/列数与只读计数一致，并计算校验值（如 `sha256sum`）另行记录。
- 开发库与生产库的备份文件分开标识环境、时间与审批轮次，禁止混用。
- 不得用历史日志/历史报表替代配置表原值备份。

## 2. 恢复可用性校验（与备份动作分开执行）

在依赖备份进行任何恢复之前，人工核对：

1. 备份文件可读、非空，行数与备份时只读计数一致；列定义文件中的列名/类型/默认值可完整解析。
2. DDL 导出可读，包含目标表及约束定义；约束清单中能定位 `CK_CDC_STATS_CFG_BATCH`（以及已完成包 A 时的 `CK_CDC_STATS_CFG_FLUSH_INTERVAL`）。
3. 备份内容与当前在线元数据在备份时间点一致（只读比对）；如备份后已发生其他变更，重新备份并记录差异。
4. 恢复演练必须在独立、经批准的非生产环境进行，并确认演练不会回写生产；生产环境禁止以“测试恢复”名义执行破坏性操作。
5. 恢复配置表数据属于数据写操作（`UPDATE`/`INSERT` 等），必须另行审批并限定最小行、最小列；本任务脚本不执行任何配置数据修改。恢复前先保留当前数据备份，禁止覆盖新数据而不比对。
6. 包 A 新增列优先保留（向前兼容），恢复可用性不以自动删列为前提；任何 `DROP COLUMN` 都是独立破坏性操作，须另行明确审批。

## 3. Kafka 位点与五张统计表的一致语句快照（单独说明）

用途：仅作为只读观察与故障时的证据对照；**不是回滚点，不得用于回拨位点或恢复历史统计覆盖新数据**。必须与配置定义/原值备份分开记录、分开存放。

以下为**单条 SQL 语句**（同一语句级读取一致性/SCN，覆盖位点表与五张结果表），由人工在批准后只读执行；不写死也不断言 `NEXT_OFFSET=119369278`，只记录当时实际观察值：

```sql
SELECT SYSTIMESTAMP AS SNAPSHOT_TS,
       (SELECT COUNT(*)
          FROM CDC.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_ROWS,
       (SELECT SUM(NEXT_OFFSET)
          FROM CDC.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_SUM_NEXT,
       (SELECT MAX(NEXT_OFFSET)
          FROM CDC.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_MAX_NEXT,
       (SELECT MAX(UPDATE_TIME)
          FROM CDC.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM CDC.CDC_STATS_CUMULATIVE_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS CUM_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM CDC.CDC_STATS_CUMULATIVE_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS CUM_SUM_TOTAL,
       (SELECT MAX(UPDATE_TIME)
          FROM CDC.CDC_STATS_CUMULATIVE_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS CUM_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM CDC.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM CDC.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_SUM_TOTAL,
       (SELECT MIN(STAT_DATE)
          FROM CDC.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_MIN_DATE,
       (SELECT MAX(STAT_DATE)
          FROM CDC.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_MAX_DATE,
       (SELECT MAX(UPDATE_TIME)
          FROM CDC.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM CDC.CDC_STATS_DIM_CUMULATIVE
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_CUM_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM CDC.CDC_STATS_DIM_CUMULATIVE
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_CUM_SUM_TOTAL,
       (SELECT MAX(UPDATE_TIME)
          FROM CDC.CDC_STATS_DIM_CUMULATIVE
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_CUM_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM CDC.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM CDC.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_SUM_TOTAL,
       (SELECT MIN(STAT_DATE)
          FROM CDC.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_MIN_DATE,
       (SELECT MAX(STAT_DATE)
          FROM CDC.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_MAX_DATE,
       (SELECT MAX(UPDATE_TIME)
          FROM CDC.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM CDC.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM CDC.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_SUM_TOTAL,
       (SELECT MIN(STAT_HOUR)
          FROM CDC.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_MIN_HOUR,
       (SELECT MAX(STAT_HOUR)
          FROM CDC.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_MAX_HOUR,
       (SELECT MAX(UPDATE_TIME)
          FROM CDC.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_MAX_UPDATE
  FROM dual;
```

说明：

- 单条语句内的各标量子查询共享同一读取一致性，用于同时观察位点六表状态；如需明细行，应另起只读查询并明确其为额外快照，不应拼成跨语句“回滚脚本”。
- 禁止通过 `UPDATE`/`INSERT`/`DELETE`/`MERGE` 回拨 `NEXT_OFFSET`、回填或覆盖五张统计结果表；不得以历史快照覆盖新数据。
- 本任务任何脚本均不修改位点表或统计结果表。

## 4. 分阶段失败恢复方案

通用原则：

- 所有 SQL 脚本设置 `WHENEVER SQLERROR EXIT SQL.SQLCODE` 与 `WHENEVER OSERROR EXIT FAILURE`；任何数据库错误立即停止。
- Oracle DDL 会隐式提交前后事务，不能依靠 `ROLLBACK` 撤销已完成的 `ALTER`/`COMMENT`/`DROP CONSTRAINT`；失败后不得盲目重跑。
- 失败后先保留 SQL*Plus 日志/报错，再用只读查询确认对象、约束、默认值、注释、数据与状态分类，提交报告后再决定是否需要另行审批的纠正操作。
- 以下命令均为人工、分阶段、另行审批后的参考步骤，不会由脚本自动执行；不含默认自动执行的破坏性恢复。

### 4.1 包 A（新增 FLUSH_INTERVAL_SECONDS）

| 阶段 | 现象 | 处置 |
|---|---|---|
| A0 前置核验失败 | 身份/端点/版本/对象/基线不符，或列/约束同名冲突 | 无 DDL 执行；不绕过检查；修正参数或对象冲突后重新审批。 |
| A1 单条 `ALTER TABLE ADD` 失败 | 报错退出 | 单条 DDL 原子，核查列是否出现；不得立即重跑；如无列则仍为未变更状态，需重新审批。 |
| A2 列已新增、注释失败 | 列/默认值/约束可能已隐式提交，注释缺失/不一致 | 当前为部分完成；脚本重跑会检测并停止。首选人工核验后，经单独审批仅执行 `COMMENT ON COLUMN <OWNER>.CDC_STATS_TASK_CONFIG.FLUSH_INTERVAL_SECONDS IS '写入间隔（秒），范围 10-3600 的整数；修改后重启生效'`，随后重新只读校验。不得自动删列，不覆盖已有合法值。 |
| A3 列已存在但不完全符合 | 类型/精度/默认值/NOT NULL/约束条件/状态/注释/约束名冲突 | 停止并报告；不自动修改或删除；单独评估后另行审批，优先保留兼容列。 |
| A4 建后复核失败 | 原列定义/原行值/原约束出现非预期变化 | 停止并保留证据；先排查并发写入、触发器或其他操作人。本脚本不执行 DML；如需恢复配置原值，必须比对已校验备份并另行审批，不得回拨位点或恢复历史统计。 |

包 A 默认恢复策略：**保留已新增的兼容列**（当前实体仍映射旧列，新列不破坏旧代码）；`DROP COLUMN` 属破坏性操作，未获单独明确审批不得执行。

### 4.2 包 B（BATCH_SIZE 任务区分约束）

| 阶段/状态 | 现象 | 处置 |
|---|---|---|
| 未执行（INITIAL） | 原约束存在且有效，新约束不存在 | 校验数据后新增新约束并确认启用/已验证，再删除原约束；新约束验证通过前不删除原约束。 |
| 新增失败 | `ADD CONSTRAINT` 报错退出 | 单条 DDL 原子，原约束仍在、新约束未生效；无无约束窗口；核查错误后重新审批。 |
| 双约束中间态（DUAL） | 新旧约束同时存在且均启用/已验证；删除原约束失败或中断 | 无无约束窗口。经复核与审批后，正向继续：确认新旧约束均有效、数据合法后执行 `ALTER TABLE <OWNER>.CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH;` 并复核；或回退：确认原约束有效、数据合法后经单独审批移除新约束。两种方向都不得在未经复核时自动执行。 |
| 已完成（COMPLETED） | 原约束不存在，新约束存在且启用/已验证 | 脚本复核后跳过，不重复 DDL；不得删除新约束除非另有审批。 |
| 异常（ABNORMAL） | 新旧约束均不存在、定义不符、未启用、未验证、引用列异常、同名冲突或其他用户 CHECK 冲突 | 立即停止报告；人工查明根因，依据备份与只读核验结果另行审批恢复，不猜测、不自动建约束/删约束、不修改数据。 |
| 原约束删除后需恢复旧范围 | 已进入新约束单约束状态，需要回到旧约束 | 先只读检查是否存在小于 1000 的值（见下）；只要存在冲突立即停止，不得更新/删除数据。无冲突后再另行审批手工恢复。 |

恢复原约束前的强制只读检查（任何行存在 NULL/小于 1000/大于 1000000 即冲突停止）：

```sql
SELECT COUNT(*) AS OUT_OF_OLD_RANGE_ROWS
  FROM <OWNER>.CDC_STATS_TASK_CONFIG
 WHERE BATCH_SIZE IS NULL
    OR BATCH_SIZE < 1000
    OR BATCH_SIZE > 1000000;
```

仅当上述计数为 0、且已获得单独审批时，人工执行旧约束恢复（非自动执行，示例）：

```sql
ALTER TABLE <OWNER>.CDC_STATS_TASK_CONFIG
  ADD CONSTRAINT CK_CDC_STATS_CFG_BATCH
  CHECK (BATCH_SIZE BETWEEN 1000 AND 1000000) ENABLE VALIDATE;
```

说明：

- 若已有目标任务 `BATCH_SIZE` 小于 1000（新约束允许），旧约束无法在不修改数据的前提下恢复；必须停止并上报，是否调整数据或保留新约束由负责人另行决策，禁止脚本修改数据。
- 恢复旧约束并经只读确认其启用/已验证后，新约束 `CK_CDC_STATS_CFG_BATCH_TASK` 与旧约束同时存在时等价于旧范围；如需完全回到原始单约束结构，是否删除新约束需另批审批，不作为默认步骤。
- 包 B 失败恢复不得清表、不得修改配置原值、不得回拨 Kafka 位点、不得恢复历史统计覆盖新数据。

## 5. 上线前提与待核实项

执行任何数据库变更前至少满足：

1. 对应审批包获得人工明确执行授权（开发包 A/B 与生产包 A/B 分别审批；生产包不存在默认目标）。
2. 只读身份核验通过：端点、服务、实例、`DB_NAME`、`CON_NAME`、会话用户、当前 Schema、对象属主、数据库版本、`READ WRITE` 与 `PRIMARY` 状态。
3. 已完成第 1 节备份并按第 2 节验证恢复可用性；备份文件与校验值可被审批人核对。
4. 已依据第 3 节单独记录位点/五表一致快照（仅作观察证据，不作为回滚目标）。
5. 已确认当前表结构、约束、默认值与数据满足脚本前置断言；开发库确认仍为预检基线。
6. 已确认无并发结构迁移、无其他会话同时修改配置表；安排维护窗口并明确失败时人工响应人。
7. 已理解当前 `StatsTaskConfigEntity` 仍映射旧五列、新列对现有程序开关无影响；任何换版/收缩旧列/服务切换均为后续独立任务，不在本批执行。
8. 负责人已确认：旧任务 `LARGE_SCREEN_STATS` 永久废弃但保留历史配置行及原值，不修改 `ENABLED`、不删行、不恢复调度；当前 Kafka 任务 `BATCH_SIZE` 保持 1000；新 Kafka 配置默认 5000 通过显式列名和值初始化，不在本批对既有行执行 `INSERT`/`UPDATE`。
9. 已知静态盲区已关闭或由负责人明确接受：前序只读预检未能读取 `DBA_MVIEWS.QUERY`（LONG 类型比较报 `ORA-00932`），外部依赖仍未知。后续只读补核方法（本轮不执行、不连接）：

```sql
-- 方法 1：仅只读导出所有物化视图 DDL，再离线全文检索目标表/列引用
SET LONG 1000000
SET PAGESIZE 0
SET LINESIZE 32767
SET LONGCHUNKSIZE 32767
SET TRIMSPOOL ON
SPOOL <SECURE_PATH>/mviews_ddl.txt
SELECT DBMS_METADATA.GET_DDL('MATERIALIZED_VIEW', mview_name, owner)
  FROM dba_mviews
 ORDER BY owner, mview_name;
SPOOL OFF
```

```sql
-- 方法 2：PL/SQL 只读逐行读取 LONG 文本并检索（需相应数据字典权限）
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  v_q VARCHAR2(32767);
BEGIN
  FOR r IN (SELECT owner, mview_name FROM dba_mviews ORDER BY owner, mview_name) LOOP
    BEGIN
      SELECT query INTO v_q
        FROM dba_mviews
       WHERE owner = r.owner AND mview_name = r.mview_name;
      IF UPPER(v_q) LIKE '%CDC_STATS_TASK_CONFIG%'
         OR UPPER(v_q) LIKE '%FLUSH_INTERVAL_SECONDS%'
         OR UPPER(v_q) LIKE '%BATCH_SIZE%' THEN
        DBMS_OUTPUT.PUT_LINE('MATCH ' || r.owner || '.' || r.mview_name);
      ELSE
        DBMS_OUTPUT.PUT_LINE('NO_MATCH ' || r.owner || '.' || r.mview_name);
      END IF;
    EXCEPTION
      WHEN OTHERS THEN
        DBMS_OUTPUT.PUT_LINE('READ_FAIL ' || r.owner || '.' || r.mview_name || ' ' || SQLERRM);
    END;
  END LOOP;
END;
/
```

若 `DBA_MVIEWS` 权限不足，改用 `ALL_MVIEWS` 并记录权限边界；若方法 2 因 LONG 长度失败，使用方法 1 导出后离线检索。还应检查视图/同义词/调度作业参数等潜在动态依赖；前序只读预检的 `DBA_DEPENDENCIES`、触发器、调度作业及源码匹配均为空，但该结论不替代上述 LONG 文本补核。

10. 生产环境参数（端点、服务、实例、DB_NAME、CON_NAME、用户、Schema、对象属主、版本前缀）必须由人工显式提供并在生产脚本中逐项核对；缺失或冲突脚本立即停止。
11. `BATCH_SIZE NUMBER(10,0)` 的小数输入舍入问题未在本批改变：Oracle 先按列标度舍入再检查，CHECK 不能识别原始小数输入。是否需要列类型/应用层整数校验变更属于待决事项，需另行评审，不得在本批扩大脚本范围。
12. 本任务静态检查结论与正式验收（`A48`–`A64` 尚未执行）分开记录；静态检查不能替代真实环境执行与验收。
