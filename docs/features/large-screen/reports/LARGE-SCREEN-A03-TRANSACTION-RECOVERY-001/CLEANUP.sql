-- ============================================================================
-- LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001
-- 审批包 O3：隔离 Schema 清理【清理】
-- 状态：仅审阅材料，禁止在第一阶段执行；必须在第三阶段经负责人对 O3 单独明确批准后执行，
--       O1/O2-A/O2-B 批准不得推定 O3 获批，且不得与 Kafka 清理（K3）相互推定。
-- 审批状态：PENDING_APPROVAL（O3 未获批；GitHub 发布仅用于远程复审，不构成执行授权）。
-- 目标库：192.168.174.65:1521/prod.enmotech.com（Oracle 19c 开发库）
-- 执行身份：严格分段执行，禁止以单一账号执行整份 CLEANUP.sql：
--   * 段 A：管理员账号（DBA 或负责人明确授权的具备 DROP USER/对象管理权限的管理员），
--     传入 &&expected_admin_user；执行身份/数据库/权限保护与清理前置硬断言；
--   * 段 B：以 O1 创建的 LSA03TR01 连接（新连接，最小权限），仅执行其自身 6 张表的
--     DROP TABLE；每张表删除前强制校验数据库身份（DB_NAME）、SESSION_USER、
--     CURRENT_SCHEMA、CURRENT_USER 及用户创建时间归属；
--   * 段 C：管理员新连接，传入 &&expected_admin_user；执行删除表后残留硬断言、DROP USER、
--     最终归零硬断言。
-- 权限核查（2026-12-17 补充只读核查摘要，基准 5986684）：CDC 直接系统权限仅
--   UNLIMITED TABLESPACE（ADMIN_OPTION=NO）；已启用角色 CONNECT/DBA/RESOURCE
--   （ADMIN_OPTION=NO）提供 DROP USER 等会话有效权限（角色派生），并按角色具备
--   SELECT ANY DICTIONARY/SELECT ANY TABLE 字典与跨 Schema 只读权限。管理员段 A/C
--   仍须在 SESSION_PRIVS 中硬校验 DROP USER；具备权限不等于获准执行，O3 仍为
--   PENDING_APPROVAL，须负责人单独明确批准；执行时仍须核对已批准开发库端点、身份与
--   角色，不能只凭库名辨别环境（详见 PRECHECK.md §5.1、APPROVAL.md §5.4）；若管理员
--   不满足段 A/段 C 身份与权限校验，脚本立即终止，不得自行提权、切换账号或扩大权限。
-- 凭据占位：无口令内嵌；仅删除精确用户名 LSA03TR01 及其自身 6 张精确表。
-- 归属校验占位：
--   * &&expected_o1_user_created：O1 建后复核证据中 DBA_USERS.CREATED 的精确值
--     （格式 YYYY-MM-DD HH24:MI:SS，执行前从 O1 复核输出填入），用于证明待删用户确为本次
--     O1 创建，而非同名历史/其他对象；不匹配立即终止；
--   * 段 A 额外校验所有对象 CREATED 均不早于该用户创建时间、对象仅 6 表/7 索引/68 约束、
--     无其他对象/同义词/DB 链接/触发器/授权，避免误删同名但不属于本次任务创建的对象。
-- 目的：仅删除本次任务创建并经确认的隔离用户 LSA03TR01 与其自身 Schema 下 6 张同构表。
-- 范围与影响量：
--   * 精确删除表 6 张（含自动删除其 7 个索引与全部约束），删除用户 1 个；
--   * 不删除其他用户/Schema/对象，不使用通配符，不使用 CASCADE，不触碰 CDC 业务 Schema；
--   * 保留所有外部证据与历史验收材料（证据目录另行按约定处置，不由本脚本删除）。
-- 部分成功保护（强制）：
--   * 若 O1 创建阶段仅部分成功（用户/表/索引/约束/对象数量或归属与完整 O1 预期不符），
--     不得直接套用本完整清理脚本；必须先停止并保留现场，回传实际残留清单，由负责人
--     另行单独申请/批准“精确清理残留”授权后再清理，不扩大删除范围。
-- SQL*Plus 失败处理说明：
--   * 各段开头均设置 WHENEVER OSERROR/SQLERROR EXIT FAILURE ROLLBACK、SET ECHO OFF、
--     SET VERIFY OFF；任何 SQL/PLSQL 错误立即以失败退出并停止后续语句，须检查退出码，
--     不得忽略错误继续执行；
--   * 注意：SQL*Plus 自身客户端命令错误（如错误的 SET/SPOOL/CONNECT 等）并非全部由
--     SQLERROR 捕获，执行者须核对每条命令输出与最终退出码；本脚本不内嵌 CONNECT；
--   * Oracle DDL（DROP TABLE/DROP USER）隐式提交，即使 SQL*Plus 执行 ROLLBACK 也无法
--     回滚已执行的 DDL；DDL 执行后不可 ROLLBACK。
-- 风险与不可回滚：
--   * DROP TABLE / DROP USER 均为 DDL，Oracle 隐式提交，执行后不可 ROLLBACK；
--   * 删除后隔离测试数据结构与数据永久丢失（仅测试夹具合成数据，不影响业务）；
--   * 若对象名/数量/归属/创建时间与预期有任何不符，立即中止，不执行删除，回传现场等待人工确认。
-- 失败处理与恢复：
--   * 预检断言失败：停止执行，保留现场，不删除任何对象；
--   * 中途失败：立即停止后续语句，保留剩余对象并记录精准残留，提交负责人复审，不扩大删除范围；
--   * 本脚本无回滚 SQL；如删除后确需恢复，只能按 O1 重新走审批创建，禁止靠备份/其他业务表替代。
-- ============================================================================

-- ============================================================================
-- 段 A：管理员前置保护与清理前硬断言（管理员连接执行；不得以 LSA03TR01 执行）
-- ============================================================================
WHENEVER OSERROR EXIT FAILURE ROLLBACK
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET ECHO OFF
SET VERIFY OFF

DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD' THEN
    RAISE_APPLICATION_ERROR(-20101, 'ABORT_O3_A: database mismatch, DB_NAME=' || SYS_CONTEXT('USERENV','DB_NAME'));
  END IF;

  IF TRIM('&&expected_admin_user') IS NULL OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> TRIM('&&expected_admin_user') THEN
    RAISE_APPLICATION_ERROR(-20102, 'ABORT_O3_A: admin identity mismatch, SESSION_USER=' || SYS_CONTEXT('USERENV', 'SESSION_USER'));
  END IF;

  IF SYS_CONTEXT('USERENV', 'SESSION_USER') = 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20103, 'ABORT_O3_A: LSA03TR01 cannot execute admin segment');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM SESSION_PRIVS
   WHERE PRIVILEGE = 'DROP USER';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20104, 'ABORT_O3_A: admin lacks DROP USER privilege');
  END IF;

  -- 用户存在且唯一
  SELECT COUNT(*) INTO v_cnt FROM DBA_USERS WHERE USERNAME = 'LSA03TR01';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20105, 'ABORT_O3_A: user LSA03TR01 count=' || v_cnt);
  END IF;

  -- 用户状态/表空间/创建时间归属（必须与 O1 复核记录精确一致）
  SELECT COUNT(*) INTO v_cnt
    FROM DBA_USERS
   WHERE USERNAME = 'LSA03TR01'
     AND ACCOUNT_STATUS = 'OPEN'
     AND DEFAULT_TABLESPACE = 'USERS'
     AND TEMPORARY_TABLESPACE = 'TEMP'
     AND CREATED = TO_DATE('&&expected_o1_user_created', 'YYYY-MM-DD HH24:MI:SS');
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20106, 'ABORT_O3_A: user LSA03TR01 status/tablespace/CREATED mismatch (expected created &&expected_o1_user_created)');
  END IF;

  -- 最小权限（必须与 O1 一致，否则视为非本次任务对象或不完整状态）
  SELECT COUNT(*) INTO v_cnt
    FROM DBA_SYS_PRIVS
   WHERE GRANTEE = 'LSA03TR01'
     AND PRIVILEGE IN ('CREATE SESSION', 'CREATE TABLE')
     AND ADMIN_OPTION = 'NO';
  IF v_cnt <> 2 THEN
    RAISE_APPLICATION_ERROR(-20107, 'ABORT_O3_A: expected exactly 2 sys privs (CREATE SESSION/CREATE TABLE, no admin option), got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_SYS_PRIVS
   WHERE GRANTEE = 'LSA03TR01'
     AND (PRIVILEGE NOT IN ('CREATE SESSION', 'CREATE TABLE') OR ADMIN_OPTION <> 'NO');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20108, 'ABORT_O3_A: unexpected sys privileges/admin option count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_ROLE_PRIVS WHERE GRANTEE = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20109, 'ABORT_O3_A: unexpected role grants=' || v_cnt);
  END IF;

  -- 对象授权（双向）。例外：Oracle 19c 新用户默认自动生成一条面向 PUBLIC 的
  -- INHERIT PRIVILEGES ON USER 授权（七列精确匹配见 CASE），保留不撤销；仅允许该精确行
  -- 出现 0 或 1 次，范围总数减去精确匹配数与 1 的较小值后仍须为 0。
  -- 段 C 删除用户后的 ORA-20166 不适用本例外，保持严格零残留。
  SELECT COUNT(*)
         - LEAST(COUNT(CASE
                         WHEN GRANTEE = 'PUBLIC'
                          AND OWNER = 'SYS'
                          AND TABLE_NAME = 'LSA03TR01'
                          AND GRANTOR = 'LSA03TR01'
                          AND PRIVILEGE = 'INHERIT PRIVILEGES'
                          AND GRANTABLE = 'NO'
                          AND TYPE = 'USER'
                         THEN 1 END), 1)
    INTO v_cnt
    FROM DBA_TAB_PRIVS
   WHERE GRANTEE = 'LSA03TR01' OR GRANTOR = 'LSA03TR01' OR OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20110, 'ABORT_O3_A: unexpected object grants=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_COL_PRIVS
   WHERE GRANTEE = 'LSA03TR01' OR GRANTOR = 'LSA03TR01' OR OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20111, 'ABORT_O3_A: unexpected column grants=' || v_cnt);
  END IF;

  -- 配额：仅 USERS 64M
  SELECT COUNT(*) INTO v_cnt FROM DBA_TS_QUOTAS WHERE USERNAME = 'LSA03TR01';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20112, 'ABORT_O3_A: expected 1 tablespace quota row, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TS_QUOTAS
   WHERE USERNAME = 'LSA03TR01' AND TABLESPACE_NAME = 'USERS' AND MAX_BYTES = 67108864;
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20113, 'ABORT_O3_A: quota is not exactly 64M on USERS');
  END IF;

  -- 精确 6 表，且全部位于 USERS，无额外表
  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TABLES
   WHERE OWNER = 'LSA03TR01'
     AND TABLE_NAME IN (
       'CDC_STATS_KAFKA_OFFSET',
       'CDC_STATS_CUMULATIVE_OVERVIEW',
       'CDC_STATS_DAILY_OVERVIEW',
       'CDC_STATS_DIM_CUMULATIVE',
       'CDC_STATS_DIM_DAILY',
       'CDC_STATS_HOURLY_OVERVIEW');
  IF v_cnt <> 6 THEN
    RAISE_APPLICATION_ERROR(-20114, 'ABORT_O3_A: expected 6 owned tables, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TABLES
   WHERE OWNER = 'LSA03TR01'
     AND TABLE_NAME NOT IN (
       'CDC_STATS_KAFKA_OFFSET',
       'CDC_STATS_CUMULATIVE_OVERVIEW',
       'CDC_STATS_DAILY_OVERVIEW',
       'CDC_STATS_DIM_CUMULATIVE',
       'CDC_STATS_DIM_DAILY',
       'CDC_STATS_HOURLY_OVERVIEW');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20115, 'ABORT_O3_A: unexpected owned tables=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TABLES
   WHERE OWNER = 'LSA03TR01' AND TABLESPACE_NAME <> 'USERS';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20116, 'ABORT_O3_A: owned tables outside USERS=' || v_cnt);
  END IF;

  -- 对象仅 6 表 + 7 索引，且全部创建时间不早于该用户创建时间（归属本次 O1 创建）
  SELECT COUNT(*) INTO v_cnt
    FROM DBA_OBJECTS
   WHERE OWNER = 'LSA03TR01'
     AND OBJECT_TYPE NOT IN ('TABLE', 'INDEX');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20117, 'ABORT_O3_A: unexpected non-table/index objects=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_OBJECTS
   WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 13 THEN
    RAISE_APPLICATION_ERROR(-20118, 'ABORT_O3_A: expected 13 owned objects (6 tables + 7 indexes), got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_OBJECTS
   WHERE OWNER = 'LSA03TR01'
     AND CREATED < (SELECT CREATED FROM DBA_USERS WHERE USERNAME = 'LSA03TR01');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20119, 'ABORT_O3_A: objects older than user creation, ownership mismatch=' || v_cnt);
  END IF;

  -- 精确 7 索引（6 主键唯一 + 1 非唯一），名称与唯一性/状态符合预期
  SELECT COUNT(*) INTO v_cnt FROM DBA_INDEXES WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 7 THEN
    RAISE_APPLICATION_ERROR(-20120, 'ABORT_O3_A: expected 7 owned indexes, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_INDEXES
   WHERE OWNER = 'LSA03TR01'
     AND INDEX_NAME NOT IN (
       'PK_CDC_STATS_KAFKA_OFFSET',
       'PK_CDC_STATS_CUM_OVERVIEW',
       'PK_CDC_STATS_DAILY_OVERVIEW',
       'PK_CDC_STATS_DIM_CUMULATIVE',
       'PK_CDC_STATS_DIM_DAILY',
       'PK_CDC_STATS_HOURLY_OVERVIEW',
       'IDX_CDS_DIM_DA_TYPE_DATE');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20121, 'ABORT_O3_A: unexpected owned indexes=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_INDEXES
   WHERE OWNER = 'LSA03TR01'
     AND INDEX_NAME IN (
       'PK_CDC_STATS_KAFKA_OFFSET',
       'PK_CDC_STATS_CUM_OVERVIEW',
       'PK_CDC_STATS_DAILY_OVERVIEW',
       'PK_CDC_STATS_DIM_CUMULATIVE',
       'PK_CDC_STATS_DIM_DAILY',
       'PK_CDC_STATS_HOURLY_OVERVIEW')
     AND UNIQUENESS = 'UNIQUE'
     AND STATUS = 'VALID';
  IF v_cnt <> 6 THEN
    RAISE_APPLICATION_ERROR(-20122, 'ABORT_O3_A: expected 6 unique VALID PK indexes, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_INDEXES
   WHERE OWNER = 'LSA03TR01'
     AND INDEX_NAME = 'IDX_CDS_DIM_DA_TYPE_DATE'
     AND UNIQUENESS = 'NONUNIQUE'
     AND STATUS = 'VALID';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20123, 'ABORT_O3_A: expected IDX_CDS_DIM_DA_TYPE_DATE NONUNIQUE VALID');
  END IF;

  -- 精确 68 个 ENABLED/VALIDATED P/C 约束及精确名称
  SELECT COUNT(*) INTO v_cnt FROM DBA_CONSTRAINTS WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 68 THEN
    RAISE_APPLICATION_ERROR(-20124, 'ABORT_O3_A: expected 68 owned constraints, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_CONSTRAINTS
   WHERE OWNER = 'LSA03TR01'
     AND CONSTRAINT_TYPE IN ('P', 'C')
     AND STATUS = 'ENABLED'
     AND VALIDATED = 'VALIDATED';
  IF v_cnt <> 68 THEN
    RAISE_APPLICATION_ERROR(-20125, 'ABORT_O3_A: expected 68 enabled validated P/C constraints, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_CONSTRAINTS
   WHERE OWNER = 'LSA03TR01'
     AND CONSTRAINT_TYPE NOT IN ('P', 'C');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20126, 'ABORT_O3_A: unexpected constraint types=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_CONSTRAINTS
   WHERE OWNER = 'LSA03TR01'
     AND CONSTRAINT_TYPE = 'P'
     AND CONSTRAINT_NAME IN (
       'PK_CDC_STATS_KAFKA_OFFSET',
       'PK_CDC_STATS_CUM_OVERVIEW',
       'PK_CDC_STATS_DAILY_OVERVIEW',
       'PK_CDC_STATS_DIM_CUMULATIVE',
       'PK_CDC_STATS_DIM_DAILY',
       'PK_CDC_STATS_HOURLY_OVERVIEW');
  IF v_cnt <> 6 THEN
    RAISE_APPLICATION_ERROR(-20127, 'ABORT_O3_A: expected 6 exact PK constraints, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_CONSTRAINTS
   WHERE OWNER = 'LSA03TR01'
     AND CONSTRAINT_TYPE = 'C'
     AND CONSTRAINT_NAME IN (
       'CK_CDC_STATS_KAFKA_PARTITION',
       'CK_CDC_STATS_KAFKA_NEXT',
       'CK_CDC_STATS_CUM_SUCCESS',
       'CK_CDC_STATS_CUM_ERROR',
       'CK_CDC_STATS_CUM_TOTAL',
       'CK_CDC_STATS_CUM_CONSISTENCY',
       'CK_CDC_STATS_DLY_SUCCESS',
       'CK_CDC_STATS_DLY_ERROR',
       'CK_CDC_STATS_DLY_TOTAL',
       'CK_CDC_STATS_DLY_CONSISTENCY',
       'CK_CDC_STATS_DC_SUCCESS',
       'CK_CDC_STATS_DC_ERROR',
       'CK_CDC_STATS_DC_TOTAL',
       'CK_CDC_STATS_DC_CONSISTENCY',
       'CK_CDC_STATS_DC_TYPE',
       'CK_CDC_STATS_DD_SUCCESS',
       'CK_CDC_STATS_DD_ERROR',
       'CK_CDC_STATS_DD_TOTAL',
       'CK_CDC_STATS_DD_CONSISTENCY',
       'CK_CDC_STATS_DD_TYPE',
       'CK_CDC_STATS_HO_TOTAL',
       'CK_CDC_STATS_HO_HOUR');
  IF v_cnt <> 22 THEN
    RAISE_APPLICATION_ERROR(-20128, 'ABORT_O3_A: expected 22 exact named check constraints, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_CONSTRAINTS
   WHERE OWNER = 'LSA03TR01'
     AND CONSTRAINT_TYPE = 'C'
     AND CONSTRAINT_NAME NOT LIKE 'SYS_%'
     AND CONSTRAINT_NAME NOT IN (
       'CK_CDC_STATS_KAFKA_PARTITION',
       'CK_CDC_STATS_KAFKA_NEXT',
       'CK_CDC_STATS_CUM_SUCCESS',
       'CK_CDC_STATS_CUM_ERROR',
       'CK_CDC_STATS_CUM_TOTAL',
       'CK_CDC_STATS_CUM_CONSISTENCY',
       'CK_CDC_STATS_DLY_SUCCESS',
       'CK_CDC_STATS_DLY_ERROR',
       'CK_CDC_STATS_DLY_TOTAL',
       'CK_CDC_STATS_DLY_CONSISTENCY',
       'CK_CDC_STATS_DC_SUCCESS',
       'CK_CDC_STATS_DC_ERROR',
       'CK_CDC_STATS_DC_TOTAL',
       'CK_CDC_STATS_DC_CONSISTENCY',
       'CK_CDC_STATS_DC_TYPE',
       'CK_CDC_STATS_DD_SUCCESS',
       'CK_CDC_STATS_DD_ERROR',
       'CK_CDC_STATS_DD_TOTAL',
       'CK_CDC_STATS_DD_CONSISTENCY',
       'CK_CDC_STATS_DD_TYPE',
       'CK_CDC_STATS_HO_TOTAL',
       'CK_CDC_STATS_HO_HOUR');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20129, 'ABORT_O3_A: unexpected named check constraints=' || v_cnt);
  END IF;

  -- 无同义词/DB 链接/触发器/跨 Schema 授权路径
  SELECT COUNT(*) INTO v_cnt
    FROM DBA_SYNONYMS
   WHERE OWNER = 'LSA03TR01' OR TABLE_OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20130, 'ABORT_O3_A: unexpected synonyms=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_DB_LINKS WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20131, 'ABORT_O3_A: unexpected db links=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TRIGGERS
   WHERE OWNER = 'LSA03TR01' OR TABLE_OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20132, 'ABORT_O3_A: unexpected triggers=' || v_cnt);
  END IF;
END;
/

-- 段 A 预检明细留证（只读）：
SELECT USERNAME, ACCOUNT_STATUS, DEFAULT_TABLESPACE, TEMPORARY_TABLESPACE,
       TO_CHAR(CREATED, 'YYYY-MM-DD HH24:MI:SS') AS USER_CREATED_YYYYMMDD_HH24MISS
  FROM DBA_USERS WHERE USERNAME = 'LSA03TR01';
SELECT TABLESPACE_NAME, MAX_BYTES FROM DBA_TS_QUOTAS WHERE USERNAME = 'LSA03TR01';
SELECT PRIVILEGE, ADMIN_OPTION FROM DBA_SYS_PRIVS WHERE GRANTEE = 'LSA03TR01' ORDER BY PRIVILEGE;
SELECT TABLE_NAME, TABLESPACE_NAME FROM DBA_TABLES WHERE OWNER = 'LSA03TR01' ORDER BY TABLE_NAME;
SELECT INDEX_NAME, UNIQUENESS, STATUS FROM DBA_INDEXES WHERE OWNER = 'LSA03TR01' ORDER BY INDEX_NAME;
SELECT OBJECT_TYPE, COUNT(*) AS OBJECT_COUNT FROM DBA_OBJECTS
 WHERE OWNER = 'LSA03TR01' GROUP BY OBJECT_TYPE ORDER BY OBJECT_TYPE;
SELECT CONSTRAINT_TYPE, COUNT(*) AS CONSTRAINT_COUNT FROM DBA_CONSTRAINTS
 WHERE OWNER = 'LSA03TR01' GROUP BY CONSTRAINT_TYPE ORDER BY CONSTRAINT_TYPE;

-- 段 A 任一项失败均会立即以失败退出且不删除任何对象。
-- 若因“部分创建/归属不符”失败：禁止继续，保留现场，回传实际状态，另行申请精确清理授权。

-- ============================================================================
-- 段 B：以 LSA03TR01 新连接执行，仅删除其自身精确 6 张表（PURGE，无 CASCADE，无通配）
-- 说明：禁止由管理员在段 A 直接执行本段；禁止以单一账号执行整份脚本。
--       DDL 隐式提交、不可回滚。
-- ============================================================================
WHENEVER OSERROR EXIT FAILURE ROLLBACK
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET ECHO OFF
SET VERIFY OFF

-- 段 B 身份与归属保护（LSA03TR01 自身可见视图）：建表/删表连接必须满足
-- DB_NAME=PROD、SESSION_USER/CURRENT_SCHEMA/CURRENT_USER=LSA03TR01 且用户创建时间匹配 O1。
DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD' THEN
    RAISE_APPLICATION_ERROR(-20140, 'ABORT_O3_B: database mismatch, DB_NAME=' || SYS_CONTEXT('USERENV','DB_NAME'));
  END IF;

  IF SYS_CONTEXT('USERENV', 'SESSION_USER') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_USER') <> 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20141, 'ABORT_O3_B: identity mismatch, SESSION_USER=' || SYS_CONTEXT('USERENV', 'SESSION_USER')
      || ', CURRENT_SCHEMA=' || SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') || ', CURRENT_USER=' || SYS_CONTEXT('USERENV', 'CURRENT_USER'));
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM USER_USERS
   WHERE USERNAME = 'LSA03TR01'
     AND ACCOUNT_STATUS = 'OPEN'
     AND CREATED = TO_DATE('&&expected_o1_user_created', 'YYYY-MM-DD HH24:MI:SS');
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20142, 'ABORT_O3_B: user creation time mismatch (expected &&expected_o1_user_created)');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM USER_TABLES
   WHERE TABLE_NAME IN (
     'CDC_STATS_KAFKA_OFFSET',
     'CDC_STATS_CUMULATIVE_OVERVIEW',
     'CDC_STATS_DAILY_OVERVIEW',
     'CDC_STATS_DIM_CUMULATIVE',
     'CDC_STATS_DIM_DAILY',
     'CDC_STATS_HOURLY_OVERVIEW');
  IF v_cnt <> 6 THEN
    RAISE_APPLICATION_ERROR(-20143, 'ABORT_O3_B: expected 6 own tables, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM USER_OBJECTS
   WHERE OBJECT_TYPE NOT IN ('TABLE', 'INDEX');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20144, 'ABORT_O3_B: unexpected own non-table/index objects=' || v_cnt);
  END IF;
END;
/

-- 每次 DROP TABLE 前重复身份与对象归属硬校验（防止连接被切换或对象漂移）
DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD'
     OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_USER') <> 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20145, 'ABORT_O3_B: identity guard before DROP TABLE CDC_STATS_KAFKA_OFFSET failed');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM USER_TABLES WHERE TABLE_NAME = 'CDC_STATS_KAFKA_OFFSET';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20146, 'ABORT_O3_B: table CDC_STATS_KAFKA_OFFSET missing before drop');
  END IF;
END;
/
DROP TABLE LSA03TR01.CDC_STATS_KAFKA_OFFSET PURGE;

DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD'
     OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_USER') <> 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20145, 'ABORT_O3_B: identity guard before DROP TABLE CDC_STATS_CUMULATIVE_OVERVIEW failed');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM USER_TABLES WHERE TABLE_NAME = 'CDC_STATS_CUMULATIVE_OVERVIEW';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20146, 'ABORT_O3_B: table CDC_STATS_CUMULATIVE_OVERVIEW missing before drop');
  END IF;
END;
/
DROP TABLE LSA03TR01.CDC_STATS_CUMULATIVE_OVERVIEW PURGE;

DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD'
     OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_USER') <> 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20145, 'ABORT_O3_B: identity guard before DROP TABLE CDC_STATS_DAILY_OVERVIEW failed');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM USER_TABLES WHERE TABLE_NAME = 'CDC_STATS_DAILY_OVERVIEW';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20146, 'ABORT_O3_B: table CDC_STATS_DAILY_OVERVIEW missing before drop');
  END IF;
END;
/
DROP TABLE LSA03TR01.CDC_STATS_DAILY_OVERVIEW PURGE;

DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD'
     OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_USER') <> 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20145, 'ABORT_O3_B: identity guard before DROP TABLE CDC_STATS_HOURLY_OVERVIEW failed');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM USER_TABLES WHERE TABLE_NAME = 'CDC_STATS_HOURLY_OVERVIEW';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20146, 'ABORT_O3_B: table CDC_STATS_HOURLY_OVERVIEW missing before drop');
  END IF;
END;
/
DROP TABLE LSA03TR01.CDC_STATS_HOURLY_OVERVIEW PURGE;

DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD'
     OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_USER') <> 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20145, 'ABORT_O3_B: identity guard before DROP TABLE CDC_STATS_DIM_CUMULATIVE failed');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM USER_TABLES WHERE TABLE_NAME = 'CDC_STATS_DIM_CUMULATIVE';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20146, 'ABORT_O3_B: table CDC_STATS_DIM_CUMULATIVE missing before drop');
  END IF;
END;
/
DROP TABLE LSA03TR01.CDC_STATS_DIM_CUMULATIVE PURGE;

DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD'
     OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'LSA03TR01'
     OR SYS_CONTEXT('USERENV', 'CURRENT_USER') <> 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20145, 'ABORT_O3_B: identity guard before DROP TABLE CDC_STATS_DIM_DAILY failed');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM USER_TABLES WHERE TABLE_NAME = 'CDC_STATS_DIM_DAILY';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20146, 'ABORT_O3_B: table CDC_STATS_DIM_DAILY missing before drop');
  END IF;
END;
/
DROP TABLE LSA03TR01.CDC_STATS_DIM_DAILY PURGE;

-- ============================================================================
-- 段 C：管理员新连接执行：删除表后残留硬断言、DROP USER、最终归零硬断言
-- ============================================================================
WHENEVER OSERROR EXIT FAILURE ROLLBACK
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET ECHO OFF
SET VERIFY OFF

DECLARE
  v_cnt NUMBER;
BEGIN
  IF UPPER(SYS_CONTEXT('USERENV','DB_NAME')) <> 'PROD' THEN
    RAISE_APPLICATION_ERROR(-20150, 'ABORT_O3_C: database mismatch, DB_NAME=' || SYS_CONTEXT('USERENV','DB_NAME'));
  END IF;

  IF TRIM('&&expected_admin_user') IS NULL OR SYS_CONTEXT('USERENV', 'SESSION_USER') <> TRIM('&&expected_admin_user') THEN
    RAISE_APPLICATION_ERROR(-20151, 'ABORT_O3_C: admin identity mismatch, SESSION_USER=' || SYS_CONTEXT('USERENV', 'SESSION_USER'));
  END IF;

  IF SYS_CONTEXT('USERENV', 'SESSION_USER') = 'LSA03TR01' THEN
    RAISE_APPLICATION_ERROR(-20152, 'ABORT_O3_C: LSA03TR01 cannot execute admin segment');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM SESSION_PRIVS
   WHERE PRIVILEGE = 'DROP USER';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20153, 'ABORT_O3_C: admin lacks DROP USER privilege');
  END IF;

  -- STEP 3（硬断言）：6 表删除后必须无任何残留对象；用户仍存在且归属一致
  SELECT COUNT(*) INTO v_cnt FROM DBA_TABLES WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20154, 'ABORT_O3_C: residual tables after drop=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_OBJECTS WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20155, 'ABORT_O3_C: residual objects after drop=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_INDEXES WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20156, 'ABORT_O3_C: residual indexes after drop=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_CONSTRAINTS WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20157, 'ABORT_O3_C: residual constraints after drop=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_USERS
   WHERE USERNAME = 'LSA03TR01'
     AND ACCOUNT_STATUS = 'OPEN'
     AND CREATED = TO_DATE('&&expected_o1_user_created', 'YYYY-MM-DD HH24:MI:SS');
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20158, 'ABORT_O3_C: user missing or creation time mismatch before DROP USER');
  END IF;
END;
/

-- STEP 4：删除精确隔离用户（不使用 CASCADE；若仍有对象 Oracle 会拒绝，需人工复核）
DROP USER LSA03TR01;

-- STEP 5（硬断言）：清理后最终核验必须全部为 0
DECLARE
  v_cnt NUMBER;
BEGIN
  SELECT COUNT(*) INTO v_cnt FROM DBA_USERS WHERE USERNAME = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20160, 'ABORT_O3_FINAL: user still present count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_OBJECTS WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20161, 'ABORT_O3_FINAL: residual objects count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_TABLES WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20162, 'ABORT_O3_FINAL: residual tables count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_INDEXES WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20163, 'ABORT_O3_FINAL: residual indexes count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_CONSTRAINTS WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20164, 'ABORT_O3_FINAL: residual constraints count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_SYNONYMS
   WHERE OWNER = 'LSA03TR01' OR TABLE_OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20165, 'ABORT_O3_FINAL: residual synonyms count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TAB_PRIVS
   WHERE GRANTEE = 'LSA03TR01' OR GRANTOR = 'LSA03TR01' OR OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20166, 'ABORT_O3_FINAL: residual object grants count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_COL_PRIVS
   WHERE GRANTEE = 'LSA03TR01' OR GRANTOR = 'LSA03TR01' OR OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20167, 'ABORT_O3_FINAL: residual column grants count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_ROLE_PRIVS WHERE GRANTEE = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20168, 'ABORT_O3_FINAL: residual role grants count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_TS_QUOTAS WHERE USERNAME = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20169, 'ABORT_O3_FINAL: residual quotas count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM DBA_DB_LINKS WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20170, 'ABORT_O3_FINAL: residual db links count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TRIGGERS
   WHERE OWNER = 'LSA03TR01' OR TABLE_OWNER = 'LSA03TR01';
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20171, 'ABORT_O3_FINAL: residual triggers count=' || v_cnt);
  END IF;
END;
/

-- 段 C 最终留证（只读；全部应为 0）
SELECT COUNT(*) AS REMAINING_USER_COUNT FROM DBA_USERS WHERE USERNAME = 'LSA03TR01';
SELECT COUNT(*) AS REMAINING_OBJECT_COUNT FROM DBA_OBJECTS WHERE OWNER = 'LSA03TR01';
SELECT COUNT(*) AS REMAINING_SYNONYM_COUNT
  FROM DBA_SYNONYMS WHERE OWNER = 'LSA03TR01' OR TABLE_OWNER = 'LSA03TR01';

-- 段 D（测试侧清理，不在数据库脚本内执行）：删除仓库外受限连接配置文件中的 LSA03TR01
-- 口令文件与临时构建副本事宜由第三阶段报告说明并单独记录；不得触碰仓库内历史材料。
