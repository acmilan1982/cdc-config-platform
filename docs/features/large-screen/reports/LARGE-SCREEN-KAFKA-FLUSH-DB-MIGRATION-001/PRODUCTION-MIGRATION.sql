-- ============================================================================
-- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1（步骤 2 离线修订交付件）
-- 文件：PRODUCTION-MIGRATION.sql（生产独立人工执行迁移脚本，R1 精简版）
-- 状态：PENDING_APPROVAL（仅审批材料；本文件不构成数据库执行授权）
-- 材料版本：MIGRATION-001-PROD-R1-20261221
-- 目标：无默认目标、无开发库回退、不保存连接凭据、不控制服务。
--       实际连接目标只能由负责人在执行前另行批准，并在执行时于 SQL*Plus
--       显式输入身份与清单参数；任一参数缺失、空白、格式非法或与在线实际不符
--       即失败停止。脚本中不包含任何具体环境端点、实例名、库名、服务名默认值。
-- 目的：旧统计任务 LARGE_SCREEN_STATS 退役及统一迁移（对象属主由参数指定）：
--       1) CDC_STATS_TASK_CONFIG 由 12 列调整为 8 列：
--          BATCH_SIZE 经临时列 BATCH_SIZE_NEW 无损复制为 NUMBER(9,0) 可空
--          DEFAULT 5000（原值保存并通过基准比对），新增 FLUSH_INTERVAL_SECONDS
--          NUMBER(9,0) 可空 DEFAULT 60（存量行初始化为 60），删除旧五列及专属约束，
--          保留主键、CK_CDC_STATS_CFG_ENABLED、Kafka 行原任务名/开关/批量/审计值；
--       2) 五张共享表按 TASK_CODE 精确区分旧任务与 Kafka 任务：以执行时输入的
--          独立核准行数清单为准，拒绝空键、未知任务及与清单不符内容；旧任务行
--          非零须先有逐键全列备份、核验与专项授权（确认项约束），按表静态精确
--          删除并逐步断言影响行数；清单为零则核实后跳过；不清空共享表、不级联；
--       3) 删除 CDC_STATS_TASK_CONFIG 中 LARGE_SCREEN_STATS 一行（清单为 1 时删除
--          前核对原值，删除后只断言旧行 0、Kafka 行恰好 1 且保留字段不变，不读旧行；
--          清单为 0 时走合法跳过分支）；
--       4) 退役 CDC_STATS_WATERMARK（核实专属、无其他依赖、实际 TASK_CODE/行数
--          与批准清单一致；有行时须先完成逐键全列数据备份、核验与专项授权）；
--       5) 停服窗口内对五张共享表 Kafka 行及 CDC_STATS_KAFKA_OFFSET 逐键逐值对比。
-- 风险：DDL 隐式提交且不可回滚；任一步失败立即停止并留证，按 BACKUP-RECOVERY.md
--       人工恢复（部分 DDL 成功时恢复另批），禁止盲重试；清单错误或数据漂移即停。
-- 恢复：详见同目录 BACKUP-RECOVERY.md；恢复写操作须单独审批。
-- 禁止：不连接未批准目标、不保存连接凭据、不控制服务；不修改 CDC_TOPIC_OFFSET、
--       日志表、无关作业、视图、隔离 Schema 资源；不清空共享表、不级联删除、
--       不回拨 Kafka 位点、不覆盖后续新数据；不把输入或属主拼接为动态 SQL。
-- 调用方式（执行前由负责人单独授权；凭据不在脚本内）：
--   1) 以获批账号连接获批生产端点（须与 EXPECTED_* 一致），设置 SPOOL 记录日志；
--   2) 执行：@<本文件路径>/PRODUCTION-MIGRATION.sql
--   3) 按提示输入：APPROVED_WINDOW_ID、EXPECTED_*（实际连接标识/库/实例/服务/
--      CON_NAME/会话用户/当前 Schema/对象属主/版本前缀、配置与各表核准行数）、
--      CONFIRM_*（必须明确输入 YES；仅确实不适用的条件分支按提示输入 NA）。
--      不接受空行、空白或其他文本；输入不得包含单引号或换行。
--   4) 记录退出码：0=成功；2=OS 错误；3=SQL/PLSQL 错误。
-- 变量约定：ACCEPT 定义替换变量；脚本仅在严格校验后作为字面值读入 PL/SQL；
--   所有 SQL 均为固定文本，不拼接输入或属主；对象按已验证的 CURRENT_SCHEMA
--   （必须等于 EXPECTED_TABLE_OWNER）无限定名访问；不会出现 Enter value for
--   误提示（&_CONNECT_IDENTIFIER 为内置变量）。
-- 成功判定（全部满足）：独立新会话；退出码 0；日志无 ORA-/PLS-/SP2- 错误且无
--   未定义变量/Enter value for 提示；唯一成功标识 MIGRATION_001_PROD_SUCCESS_MARKER
--   恰好出现一次；或完整目标状态只读复核输出 STATE=ALREADY_COMPLETE_VERIFIED_NOOP。
-- 失败语义：WHENEVER SQLERROR EXIT 3 ROLLBACK 与 WHENEVER OSERROR EXIT 2 ROLLBACK
--   仅终止并回滚未提交 DML；此前 DDL 已隐式提交无法回滚；SP2- 客户端错误不触发
--   WHENEVER，必须检查日志；任一步失败立即停止，禁止重跑。
-- 前提（缺一不可，未满足即失败）：独立新会话；实际连接与所有 EXPECTED_* 一致；
--   批准维护窗口；旧实例已停止且无并发写入；备份已核验；新代码改造完成；
--   会话账号可读 V$DATABASE、V$INSTANCE、DBA_* 依赖核查视图。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 100
SET TRIMSPOOL ON
SET DEFINE ON
WHENEVER OSERROR EXIT 2 ROLLBACK
WHENEVER SQLERROR EXIT 3 ROLLBACK

ACCEPT APPROVED_WINDOW_ID CHAR PROMPT 'APPROVED_WINDOW_ID (approved maintenance window id): '
ACCEPT EXPECTED_CONNECT_IDENTIFIER CHAR PROMPT 'EXPECTED_CONNECT_IDENTIFIER (host:port/service): '
ACCEPT EXPECTED_DB_NAME CHAR PROMPT 'EXPECTED_DB_NAME: '
ACCEPT EXPECTED_INSTANCE_NAME CHAR PROMPT 'EXPECTED_INSTANCE_NAME: '
ACCEPT EXPECTED_SERVICE_NAME CHAR PROMPT 'EXPECTED_SERVICE_NAME: '
ACCEPT EXPECTED_CON_NAME CHAR PROMPT 'EXPECTED_CON_NAME: '
ACCEPT EXPECTED_SESSION_USER CHAR PROMPT 'EXPECTED_SESSION_USER: '
ACCEPT EXPECTED_CURRENT_SCHEMA CHAR PROMPT 'EXPECTED_CURRENT_SCHEMA: '
ACCEPT EXPECTED_TABLE_OWNER CHAR PROMPT 'EXPECTED_TABLE_OWNER (must equal current schema): '
ACCEPT EXPECTED_DB_VERSION_PREFIX CHAR PROMPT 'EXPECTED_DB_VERSION_PREFIX (19 series, e.g. 19.3.0): '
ACCEPT EXPECTED_CONFIG_ROWS_BEFORE CHAR PROMPT 'EXPECTED_CONFIG_ROWS_BEFORE: '
ACCEPT EXPECTED_OLD_CONFIG_ROWS CHAR PROMPT 'EXPECTED_OLD_CONFIG_ROWS (0 or 1): '
ACCEPT EXPECTED_OLD_CUM_ROWS CHAR PROMPT 'EXPECTED_OLD_CUM_ROWS: '
ACCEPT EXPECTED_OLD_DAILY_ROWS CHAR PROMPT 'EXPECTED_OLD_DAILY_ROWS: '
ACCEPT EXPECTED_OLD_DIM_CUM_ROWS CHAR PROMPT 'EXPECTED_OLD_DIM_CUM_ROWS: '
ACCEPT EXPECTED_OLD_DIM_DAILY_ROWS CHAR PROMPT 'EXPECTED_OLD_DIM_DAILY_ROWS: '
ACCEPT EXPECTED_OLD_HOURLY_ROWS CHAR PROMPT 'EXPECTED_OLD_HOURLY_ROWS: '
ACCEPT EXPECTED_WATERMARK_ROWS CHAR PROMPT 'EXPECTED_WATERMARK_ROWS: '
ACCEPT CONFIRM_OLD_INSTANCE_STOPPED CHAR PROMPT 'CONFIRM_OLD_INSTANCE_STOPPED (YES/NO): '
ACCEPT CONFIRM_NO_CONCURRENT_WRITER CHAR PROMPT 'CONFIRM_NO_CONCURRENT_WRITER (YES/NO): '
ACCEPT CONFIRM_BACKUP_VERIFIED CHAR PROMPT 'CONFIRM_BACKUP_VERIFIED (YES/NO): '
ACCEPT CONFIRM_NEW_CODE_READY CHAR PROMPT 'CONFIRM_NEW_CODE_READY (YES/NO): '
ACCEPT CONFIRM_WATERMARK_BACKUP_VERIFIED CHAR PROMPT 'CONFIRM_WATERMARK_BACKUP_VERIFIED (YES/NO): '
ACCEPT CONFIRM_WATERMARK_DROP_AUTHORIZED CHAR PROMPT 'CONFIRM_WATERMARK_DROP_AUTHORIZED (YES/NO): '
ACCEPT CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED CHAR PROMPT 'CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED (YES/NA): '
ACCEPT CONFIRM_OLD_CONFIG_BACKUP_VERIFIED CHAR PROMPT 'CONFIRM_OLD_CONFIG_BACKUP_VERIFIED (YES/NA): '
ACCEPT CONFIRM_OLD_CONFIG_DELETE_AUTHORIZED CHAR PROMPT 'CONFIRM_OLD_CONFIG_DELETE_AUTHORIZED (YES/NA): '
ACCEPT CONFIRM_OLD_DATA_BACKUP_VERIFIED CHAR PROMPT 'CONFIRM_OLD_DATA_BACKUP_VERIFIED (YES/NA): '
ACCEPT CONFIRM_OLD_DATA_DELETE_AUTHORIZED CHAR PROMPT 'CONFIRM_OLD_DATA_DELETE_AUTHORIZED (YES/NA): '

DECLARE
  c_task CONSTANT VARCHAR2(64) := 'LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1';
  c_mat_ver CONSTANT VARCHAR2(64) := 'MIGRATION-001-PROD-R1-20261221';
  c_table CONSTANT VARCHAR2(128) := 'CDC_STATS_TASK_CONFIG';
  c_kafka CONSTANT VARCHAR2(256) := 'LARGE_SCREEN_KAFKA_STATS';
  c_old CONSTANT VARCHAR2(256) := 'LARGE_SCREEN_STATS';
  c_wm CONSTANT VARCHAR2(128) := 'CDC_STATS_WATERMARK';
  c_offset CONSTANT VARCHAR2(128) := 'CDC_STATS_KAFKA_OFFSET';
  c_pk_name CONSTANT VARCHAR2(128) := 'PK_CDC_STATS_TASK_CONFIG';
  c_table_comment CONSTANT VARCHAR2(4000) :=
    '大屏统计任务配置表（启动时读取一次，修改后重启生效）';
  c_batch_comment CONSTANT VARCHAR2(4000) :=
    'Kafka 单次消费最大条数，有效范围 100～10000，默认 5000，为空或小于 100 时使用 100，大于 10000 时使用 10000，重启生效';
  c_flush_comment CONSTANT VARCHAR2(4000) :=
    '统计数据写入数据库间隔（秒），有效范围 10～3600，默认 60，为空或小于 10 时使用 60，大于 3600 时使用 3600，重启生效';
  c_task_name_comment CONSTANT VARCHAR2(4000) := '任务中文名称';
  c_enabled_comment CONSTANT VARCHAR2(4000) := '启用标识：0=禁用 1=启用';
  c_task_code_comment CONSTANT VARCHAR2(4000) := '任务代码，主键';
  c_ct_comment CONSTANT VARCHAR2(4000) := '记录创建时间';
  c_ut_comment CONSTANT VARCHAR2(4000) := '记录最后更新时间';
  c_by_comment CONSTANT VARCHAR2(4000) := '修改人标识';

  -- 列定义签名格式：名称:类型:字符长度或-:精度或-:小数位或-:可空:默认或-
  c_cfg_initial_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:64:-:-:N:-|TASK_NAME:VARCHAR2:128:-:-:N:-|' ||
    'ENABLED:NUMBER:-:1:0:N:1|STARTUP_DELAY_MINUTES:NUMBER:-:6:0:N:10|' ||
    'SCHEDULE_INTERVAL_MINUTES:NUMBER:-:6:0:N:60|SAFETY_DELAY_MINUTES:NUMBER:-:6:0:N:30|' ||
    'BATCH_SIZE:NUMBER:-:10:0:N:200000|MAX_BATCHES_PER_RUN:NUMBER:-:6:0:N:10|' ||
    'MAX_RUN_DURATION_SECONDS:NUMBER:-:10:0:N:180|CREATE_TIME:DATE:-:-:-:N:SYSDATE|' ||
    'UPDATE_TIME:DATE:-:-:-:N:SYSDATE|UPDATED_BY:VARCHAR2:64:-:-:Y:-';
  c_cfg_final_sig CONSTANT VARCHAR2(4000) :=
    'BATCH_SIZE:NUMBER:-:9:0:Y:5000|CREATE_TIME:DATE:-:-:-:N:SYSDATE|' ||
    'ENABLED:NUMBER:-:1:0:N:1|FLUSH_INTERVAL_SECONDS:NUMBER:-:9:0:Y:60|' ||
    'TASK_CODE:VARCHAR2:64:-:-:N:-|TASK_NAME:VARCHAR2:128:-:-:N:-|' ||
    'UPDATED_BY:VARCHAR2:64:-:-:Y:-|UPDATE_TIME:DATE:-:-:-:N:SYSDATE';
  c_wm_full_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:64:-:-:N:-|LOG_TYPE:VARCHAR2:10:-:-:N:-|' ||
    'LAST_LOG_ID:NUMBER:-:19:0:N:0|LAST_BATCH_ID:VARCHAR2:64:-:-:Y:-|' ||
    'LAST_BATCH_TIME:DATE:-:-:-:Y:-|TOTAL_PROCESSED:NUMBER:-:20:0:N:0|' ||
    'CREATE_TIME:DATE:-:-:-:N:SYSDATE|UPDATE_TIME:DATE:-:-:-:N:SYSDATE';
  -- 共享表基本签名格式：名称:类型:精度或-:小数位或-:可空
  c_cum_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:-:-:N|SUCCESS_COUNT:NUMBER:20:0:N|ERROR_COUNT:NUMBER:20:0:N|' ||
    'TOTAL_COUNT:NUMBER:20:0:N|LAST_BATCH_ID:VARCHAR2:-:-:Y|' ||
    'CREATE_TIME:DATE:-:-:N|UPDATE_TIME:DATE:-:-:N';
  c_daily_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:-:-:N|STAT_DATE:DATE:-:-:N|SUCCESS_COUNT:NUMBER:20:0:N|' ||
    'ERROR_COUNT:NUMBER:20:0:N|TOTAL_COUNT:NUMBER:20:0:N|' ||
    'LAST_BATCH_ID:VARCHAR2:-:-:Y|CREATE_TIME:DATE:-:-:N|UPDATE_TIME:DATE:-:-:N';
  c_dim_cum_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:-:-:N|DIM_TYPE:VARCHAR2:-:-:N|DIM_VALUE:VARCHAR2:-:-:N|' ||
    'SUCCESS_COUNT:NUMBER:20:0:N|ERROR_COUNT:NUMBER:20:0:N|TOTAL_COUNT:NUMBER:20:0:N|' ||
    'LAST_BATCH_ID:VARCHAR2:-:-:Y|CREATE_TIME:DATE:-:-:N|UPDATE_TIME:DATE:-:-:N';
  c_dim_daily_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:-:-:N|DIM_TYPE:VARCHAR2:-:-:N|DIM_VALUE:VARCHAR2:-:-:N|' ||
    'STAT_DATE:DATE:-:-:N|SUCCESS_COUNT:NUMBER:20:0:N|ERROR_COUNT:NUMBER:20:0:N|' ||
    'TOTAL_COUNT:NUMBER:20:0:N|LAST_BATCH_ID:VARCHAR2:-:-:Y|' ||
    'CREATE_TIME:DATE:-:-:N|UPDATE_TIME:DATE:-:-:N';
  c_hourly_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:-:-:N|STAT_HOUR:DATE:-:-:N|TOTAL_COUNT:NUMBER:20:0:N|' ||
    'UPDATE_TIME:DATE:-:-:N';
  c_offset_sig CONSTANT VARCHAR2(4000) :=
    'TASK_CODE:VARCHAR2:-:-:N|TOPIC_NAME:VARCHAR2:-:-:N|PARTITION_ID:NUMBER:10:0:N|' ||
    'NEXT_OFFSET:NUMBER:19:0:N|CREATE_TIME:DATE:-:-:N|UPDATE_TIME:DATE:-:-:N';

  TYPE t_str_map IS TABLE OF VARCHAR2(4000) INDEX BY VARCHAR2(4000);
  TYPE t_num_map IS TABLE OF NUMBER INDEX BY VARCHAR2(4000);
  TYPE t_str_list IS TABLE OF VARCHAR2(128) INDEX BY BINARY_INTEGER;

  v_owner VARCHAR2(128) := UPPER(TRIM('&EXPECTED_TABLE_OWNER'));
  v_window VARCHAR2(256) := TRIM('&APPROVED_WINDOW_ID');
  v_exp_conn_raw VARCHAR2(512) := TRIM('&EXPECTED_CONNECT_IDENTIFIER');
  v_exp_conn VARCHAR2(512);
  v_exp_db VARCHAR2(128) := TRIM('&EXPECTED_DB_NAME');
  v_exp_inst VARCHAR2(128) := TRIM('&EXPECTED_INSTANCE_NAME');
  v_exp_svc VARCHAR2(256) := TRIM('&EXPECTED_SERVICE_NAME');
  v_exp_con VARCHAR2(128) := TRIM('&EXPECTED_CON_NAME');
  v_exp_user VARCHAR2(128) := TRIM('&EXPECTED_SESSION_USER');
  v_exp_schema VARCHAR2(128) := TRIM('&EXPECTED_CURRENT_SCHEMA');
  v_exp_ver VARCHAR2(64) := TRIM('&EXPECTED_DB_VERSION_PREFIX');
  v_cfg_rows_before NUMBER;
  v_old_cfg_rows NUMBER;
  v_old_tbl_rows t_num_map;
  v_wm_rows NUMBER;
  v_total_old_shared NUMBER;
  v_conf_stopped VARCHAR2(16) := UPPER(TRIM('&CONFIRM_OLD_INSTANCE_STOPPED'));
  v_conf_nowriter VARCHAR2(16) := UPPER(TRIM('&CONFIRM_NO_CONCURRENT_WRITER'));
  v_conf_backup VARCHAR2(16) := UPPER(TRIM('&CONFIRM_BACKUP_VERIFIED'));
  v_conf_newcode VARCHAR2(16) := UPPER(TRIM('&CONFIRM_NEW_CODE_READY'));
  v_conf_wm_backup VARCHAR2(16) := UPPER(TRIM('&CONFIRM_WATERMARK_BACKUP_VERIFIED'));
  v_conf_wm_drop VARCHAR2(16) := UPPER(TRIM('&CONFIRM_WATERMARK_DROP_AUTHORIZED'));
  v_conf_wm_data VARCHAR2(16) := UPPER(TRIM('&CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED'));
  v_conf_oc_backup VARCHAR2(16) := UPPER(TRIM('&CONFIRM_OLD_CONFIG_BACKUP_VERIFIED'));
  v_conf_oc_delete VARCHAR2(16) := UPPER(TRIM('&CONFIRM_OLD_CONFIG_DELETE_AUTHORIZED'));
  v_conf_od_backup VARCHAR2(16) := UPPER(TRIM('&CONFIRM_OLD_DATA_BACKUP_VERIFIED'));
  v_conf_od_delete VARCHAR2(16) := UPPER(TRIM('&CONFIRM_OLD_DATA_DELETE_AUTHORIZED'));
  v_kafka_base VARCHAR2(4000);
  v_old_base VARCHAR2(4000);
  v_shared_before t_str_map;
  v_shared_after t_str_map;
  v_offset_before t_str_map;
  v_offset_after t_str_map;
  v_counts_before t_num_map;
  v_counts_after t_num_map;
  v_zero_counts t_num_map;
  v_shared_tables t_str_list;
  v_offset_cnt INTEGER;
  v_offset_cnt2 INTEGER;
  v_rows INTEGER;
  v_n INTEGER;
  v_bad INTEGER;
  v_state VARCHAR2(32);
  v_cols t_str_map;

  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[PROD-MIGRATION-001] ' || SUBSTR(p_msg, 1, 1500));
  END;

  PROCEDURE stage(p_name VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE('STAGE ' || TO_CHAR(SYSDATE, 'YYYY-MM-DD HH24:MI:SS') || ' ' || p_name);
  END;

  FUNCTION norm_conn(p_txt VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := UPPER(TRIM(p_txt));
  BEGIN
    IF v IS NULL THEN RETURN NULL; END IF;
    IF SUBSTR(v, 1, 2) = '//' THEN v := SUBSTR(v, 3); END IF;
    RETURN v;
  END;

  FUNCTION parse_count(p_label VARCHAR2, p_raw VARCHAR2) RETURN NUMBER IS
  BEGIN
    IF p_raw IS NULL OR TRIM(p_raw) IS NULL OR p_raw <> TRIM(p_raw)
       OR NOT REGEXP_LIKE(p_raw, '^[0-9]{1,9}$') THEN
      fail(p_label || ' 缺失/空白/格式非法（仅允许 0-999999999 的十进制非负整数）');
    END IF;
    RETURN TO_NUMBER(p_raw);
  END;

  FUNCTION version_prefix_match(p_prefix VARCHAR2, p_actual VARCHAR2) RETURN BOOLEAN IS
  BEGIN
    IF p_prefix IS NULL OR p_actual IS NULL THEN RETURN FALSE; END IF;
    IF NOT REGEXP_LIKE(p_prefix, '^19(\.[0-9]{1,2}){0,4}$') THEN RETURN FALSE; END IF;
    IF p_actual = p_prefix THEN RETURN TRUE; END IF;
    RETURN SUBSTR(p_actual, 1, LENGTH(p_prefix) + 1) = p_prefix || '.';
  END;

  FUNCTION enc(p_txt VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_txt IS NULL THEN RETURN 'N'; END IF;
    RETURN 'V' || TO_CHAR(LENGTH(p_txt)) || ':' || p_txt;
  END;

  PROCEDURE req_yes(p_val VARCHAR2, p_name VARCHAR2) IS
  BEGIN
    IF p_val IS NULL THEN
      fail('前提未确认: ' || p_name || ' 为空（必须明确输入 YES）');
    ELSIF p_val <> 'YES' THEN
      fail('前提未确认: ' || p_name || ' 必须为 YES，实际=' || p_val);
    END IF;
  END;

  PROCEDURE req_yes_or_na(p_val VARCHAR2, p_name VARCHAR2) IS
  BEGIN
    IF p_val IS NULL THEN
      fail('前提未确认: ' || p_name || ' 为空（须明确输入 YES 或 NA）');
    ELSIF p_val <> 'YES' AND p_val <> 'NA' THEN
      fail('前提未确认: ' || p_name || ' 须为 YES 或 NA，实际=' || p_val);
    END IF;
  END;

  PROCEDURE init_shared IS
  BEGIN
    v_shared_tables(1) := 'CDC_STATS_CUMULATIVE_OVERVIEW';
    v_shared_tables(2) := 'CDC_STATS_DAILY_OVERVIEW';
    v_shared_tables(3) := 'CDC_STATS_DIM_CUMULATIVE';
    v_shared_tables(4) := 'CDC_STATS_DIM_DAILY';
    v_shared_tables(5) := 'CDC_STATS_HOURLY_OVERVIEW';
    v_zero_counts.DELETE;
    FOR i IN 1 .. 5 LOOP
      v_zero_counts(v_shared_tables(i)) := 0;
    END LOOP;
  END;

  PROCEDURE validate_inputs IS
  BEGIN
    IF v_window IS NULL OR NOT REGEXP_LIKE(v_window, '^[A-Za-z0-9._-]{1,64}$') THEN
      fail('APPROVED_WINDOW_ID 缺失/空白/格式非法（仅允许字母数字点下划线连字符，1-64）');
    END IF;
    IF v_exp_conn_raw IS NULL
       OR NOT REGEXP_LIKE(v_exp_conn_raw, '^[A-Za-z0-9._:/@-]{3,256}$') THEN
      fail('EXPECTED_CONNECT_IDENTIFIER 缺失/空白/格式非法');
    END IF;
    v_exp_conn := norm_conn(v_exp_conn_raw);
    IF v_exp_conn IS NULL OR NOT REGEXP_LIKE(v_exp_conn, '^[A-Z0-9._:-]+/[A-Z0-9._-]+$') THEN
      fail('EXPECTED_CONNECT_IDENTIFIER 规范化后格式非法（需 host:port/service）');
    END IF;
    IF v_exp_db IS NULL OR NOT REGEXP_LIKE(v_exp_db, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_DB_NAME 缺失/空白/格式非法');
    END IF;
    IF v_exp_inst IS NULL OR NOT REGEXP_LIKE(v_exp_inst, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_INSTANCE_NAME 缺失/空白/格式非法');
    END IF;
    IF v_exp_svc IS NULL OR NOT REGEXP_LIKE(v_exp_svc, '^[A-Za-z][A-Za-z0-9._-]{0,255}$') THEN
      fail('EXPECTED_SERVICE_NAME 缺失/空白/格式非法');
    END IF;
    IF v_exp_con IS NULL OR NOT REGEXP_LIKE(v_exp_con, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_CON_NAME 缺失/空白/格式非法');
    END IF;
    IF v_exp_user IS NULL OR NOT REGEXP_LIKE(v_exp_user, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_SESSION_USER 缺失/空白/格式非法');
    END IF;
    IF v_exp_schema IS NULL OR NOT REGEXP_LIKE(v_exp_schema, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_CURRENT_SCHEMA 缺失/空白/格式非法');
    END IF;
    IF v_owner IS NULL OR NOT REGEXP_LIKE(v_owner, '^[A-Z][A-Z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_TABLE_OWNER 缺失/空白/格式非法');
    END IF;
    IF v_owner <> UPPER(v_exp_schema) THEN
      fail('EXPECTED_TABLE_OWNER 必须等于 EXPECTED_CURRENT_SCHEMA');
    END IF;
    IF v_exp_ver IS NULL OR NOT REGEXP_LIKE(v_exp_ver, '^19(\.[0-9]{1,2}){0,4}$') THEN
      fail('EXPECTED_DB_VERSION_PREFIX 缺失/空白/格式非法（仅 19 系列数字版本前缀）');
    END IF;

    v_cfg_rows_before := parse_count('EXPECTED_CONFIG_ROWS_BEFORE', TRIM('&EXPECTED_CONFIG_ROWS_BEFORE'));
    v_old_cfg_rows := parse_count('EXPECTED_OLD_CONFIG_ROWS', TRIM('&EXPECTED_OLD_CONFIG_ROWS'));
    IF v_old_cfg_rows NOT IN (0, 1) THEN
      fail('EXPECTED_OLD_CONFIG_ROWS 仅允许 0 或 1');
    END IF;
    IF v_cfg_rows_before <> 1 + v_old_cfg_rows THEN
      fail('EXPECTED_CONFIG_ROWS_BEFORE 必须等于 1 + EXPECTED_OLD_CONFIG_ROWS');
    END IF;
    v_old_tbl_rows.DELETE;
    v_old_tbl_rows('CDC_STATS_CUMULATIVE_OVERVIEW') :=
      parse_count('EXPECTED_OLD_CUM_ROWS', TRIM('&EXPECTED_OLD_CUM_ROWS'));
    v_old_tbl_rows('CDC_STATS_DAILY_OVERVIEW') :=
      parse_count('EXPECTED_OLD_DAILY_ROWS', TRIM('&EXPECTED_OLD_DAILY_ROWS'));
    v_old_tbl_rows('CDC_STATS_DIM_CUMULATIVE') :=
      parse_count('EXPECTED_OLD_DIM_CUM_ROWS', TRIM('&EXPECTED_OLD_DIM_CUM_ROWS'));
    v_old_tbl_rows('CDC_STATS_DIM_DAILY') :=
      parse_count('EXPECTED_OLD_DIM_DAILY_ROWS', TRIM('&EXPECTED_OLD_DIM_DAILY_ROWS'));
    v_old_tbl_rows('CDC_STATS_HOURLY_OVERVIEW') :=
      parse_count('EXPECTED_OLD_HOURLY_ROWS', TRIM('&EXPECTED_OLD_HOURLY_ROWS'));
    v_wm_rows := parse_count('EXPECTED_WATERMARK_ROWS', TRIM('&EXPECTED_WATERMARK_ROWS'));
    v_total_old_shared := v_old_tbl_rows('CDC_STATS_CUMULATIVE_OVERVIEW') +
                          v_old_tbl_rows('CDC_STATS_DAILY_OVERVIEW') +
                          v_old_tbl_rows('CDC_STATS_DIM_CUMULATIVE') +
                          v_old_tbl_rows('CDC_STATS_DIM_DAILY') +
                          v_old_tbl_rows('CDC_STATS_HOURLY_OVERVIEW');

    req_yes(v_conf_stopped, 'CONFIRM_OLD_INSTANCE_STOPPED');
    req_yes(v_conf_nowriter, 'CONFIRM_NO_CONCURRENT_WRITER');
    req_yes(v_conf_backup, 'CONFIRM_BACKUP_VERIFIED');
    req_yes(v_conf_newcode, 'CONFIRM_NEW_CODE_READY');
    req_yes(v_conf_wm_backup, 'CONFIRM_WATERMARK_BACKUP_VERIFIED');
    req_yes(v_conf_wm_drop, 'CONFIRM_WATERMARK_DROP_AUTHORIZED');
    IF v_wm_rows > 0 THEN
      req_yes(v_conf_wm_data, 'CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED');
    ELSE
      req_yes_or_na(v_conf_wm_data, 'CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED');
    END IF;
    IF v_old_cfg_rows = 1 THEN
      req_yes(v_conf_oc_backup, 'CONFIRM_OLD_CONFIG_BACKUP_VERIFIED');
      req_yes(v_conf_oc_delete, 'CONFIRM_OLD_CONFIG_DELETE_AUTHORIZED');
    ELSE
      req_yes_or_na(v_conf_oc_backup, 'CONFIRM_OLD_CONFIG_BACKUP_VERIFIED');
      req_yes_or_na(v_conf_oc_delete, 'CONFIRM_OLD_CONFIG_DELETE_AUTHORIZED');
    END IF;
    IF v_total_old_shared > 0 THEN
      req_yes(v_conf_od_backup, 'CONFIRM_OLD_DATA_BACKUP_VERIFIED');
      req_yes(v_conf_od_delete, 'CONFIRM_OLD_DATA_DELETE_AUTHORIZED');
    ELSE
      req_yes_or_na(v_conf_od_backup, 'CONFIRM_OLD_DATA_BACKUP_VERIFIED');
      req_yes_or_na(v_conf_od_delete, 'CONFIRM_OLD_DATA_DELETE_AUTHORIZED');
    END IF;
    DBMS_OUTPUT.PUT_LINE('INPUTS_OK window=' || v_window || ' manifest=' ||
      'cfg_rows=' || v_cfg_rows_before || ' old_cfg=' || v_old_cfg_rows ||
      ' old_cum=' || v_old_tbl_rows('CDC_STATS_CUMULATIVE_OVERVIEW') ||
      ' old_daily=' || v_old_tbl_rows('CDC_STATS_DAILY_OVERVIEW') ||
      ' old_dim_cum=' || v_old_tbl_rows('CDC_STATS_DIM_CUMULATIVE') ||
      ' old_dim_daily=' || v_old_tbl_rows('CDC_STATS_DIM_DAILY') ||
      ' old_hourly=' || v_old_tbl_rows('CDC_STATS_HOURLY_OVERVIEW') ||
      ' wm_rows=' || v_wm_rows);
  END;

  PROCEDURE assert_object(p_table VARCHAR2) IS
    v_any INTEGER;
    v_tab INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_any FROM all_objects WHERE owner = v_owner AND object_name = p_table;
    IF v_any <> 1 THEN fail('对象同名冲突或缺失: ' || p_table || ' count=' || v_any); END IF;
    SELECT COUNT(*) INTO v_tab FROM all_objects
     WHERE owner = v_owner AND object_name = p_table AND object_type = 'TABLE' AND status = 'VALID';
    IF v_tab <> 1 THEN fail('对象不是 VALID TABLE: ' || p_table); END IF;
    SELECT COUNT(*) INTO v_n FROM all_tab_cols
     WHERE owner = v_owner AND table_name = p_table AND hidden_column = 'YES';
    IF v_n <> 0 THEN fail('存在隐藏/未使用列残留: ' || p_table || ' count=' || v_n); END IF;
  END;

  FUNCTION column_count(p_table VARCHAR2, p_col VARCHAR2) RETURN INTEGER IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_tab_cols
     WHERE owner = v_owner AND table_name = p_table AND column_name = p_col;
    RETURN v_c;
  END;

  PROCEDURE assert_cols_ordered(p_table VARCHAR2, p_sig VARCHAR2, p_full BOOLEAN) IS
    v_sig VARCHAR2(4000);
  BEGIN
    IF p_full THEN
      SELECT LISTAGG(column_name || ':' || data_type || ':' ||
               CASE WHEN data_type IN ('VARCHAR2','CHAR','NVARCHAR2','NCHAR')
                    THEN TO_CHAR(data_length) ELSE '-' END || ':' ||
               NVL(TO_CHAR(data_precision), '-') || ':' || NVL(TO_CHAR(data_scale), '-') || ':' ||
               nullable || ':' ||
               UPPER(TRIM(REPLACE(REPLACE(REPLACE(NVL(data_default, '-'), CHR(10), ' '), CHR(13), ' '), CHR(9), ' '))),
             '|') WITHIN GROUP (ORDER BY column_id)
        INTO v_sig FROM all_tab_cols
       WHERE owner = v_owner AND table_name = p_table AND hidden_column = 'NO';
    ELSE
      SELECT LISTAGG(column_name || ':' || data_type || ':' ||
               NVL(TO_CHAR(data_precision), '-') || ':' || NVL(TO_CHAR(data_scale), '-') || ':' || nullable,
             '|') WITHIN GROUP (ORDER BY column_id)
        INTO v_sig FROM all_tab_cols
       WHERE owner = v_owner AND table_name = p_table AND hidden_column = 'NO';
    END IF;
    IF v_sig IS NULL OR v_sig <> p_sig THEN
      fail('列定义签名不符: ' || p_table || ' actual=' || NVL(v_sig, '<NULL>'));
    END IF;
  END;

  PROCEDURE assert_cols_sorted(p_table VARCHAR2, p_sig VARCHAR2) IS
    v_sig VARCHAR2(4000);
  BEGIN
    SELECT LISTAGG(column_name || ':' || data_type || ':' ||
             CASE WHEN data_type IN ('VARCHAR2','CHAR','NVARCHAR2','NCHAR')
                  THEN TO_CHAR(data_length) ELSE '-' END || ':' ||
             NVL(TO_CHAR(data_precision), '-') || ':' || NVL(TO_CHAR(data_scale), '-') || ':' ||
             nullable || ':' ||
             UPPER(TRIM(REPLACE(REPLACE(REPLACE(NVL(data_default, '-'), CHR(10), ' '), CHR(13), ' '), CHR(9), ' '))),
           '|') WITHIN GROUP (ORDER BY column_name)
      INTO v_sig FROM all_tab_cols
     WHERE owner = v_owner AND table_name = p_table AND hidden_column = 'NO';
    IF v_sig IS NULL OR v_sig <> p_sig THEN
      fail('列定义集合不符: ' || p_table || ' actual=' || NVL(v_sig, '<NULL>'));
    END IF;
  END;

  PROCEDURE assert_pk(p_table VARCHAR2, p_exp_name VARCHAR2, p_cols VARCHAR2) IS
    v_c INTEGER;
    v_name VARCHAR2(128);
    v_status VARCHAR2(16);
    v_val VARCHAR2(16);
    v_gen VARCHAR2(30);
    v_cols VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_constraints
     WHERE owner = v_owner AND table_name = p_table AND constraint_type = 'P';
    IF v_c <> 1 THEN fail('主键约束数量异常: ' || p_table || ' count=' || v_c); END IF;
    SELECT constraint_name, status, validated, generated
      INTO v_name, v_status, v_val, v_gen
      FROM all_constraints
     WHERE owner = v_owner AND table_name = p_table AND constraint_type = 'P';
    IF v_status <> 'ENABLED' OR v_val <> 'VALIDATED' OR v_gen <> 'USER NAME' THEN
      fail('主键约束属性不符: ' || p_table);
    END IF;
    IF p_exp_name IS NOT NULL AND v_name <> p_exp_name THEN
      fail('主键约束名不符: ' || p_table || ' actual=' || v_name || ' expected=' || p_exp_name);
    END IF;
    SELECT NVL(LISTAGG(cc.column_name, ',') WITHIN GROUP (ORDER BY cc.position), '~')
      INTO v_cols
      FROM all_constraints con
      JOIN all_cons_columns cc
        ON cc.owner = con.owner AND cc.table_name = con.table_name
       AND cc.constraint_name = con.constraint_name
     WHERE con.owner = v_owner AND con.table_name = p_table AND con.constraint_type = 'P';
    IF v_cols <> p_cols THEN
      fail('主键列不符: ' || p_table || ' actual=' || v_cols || ' expected=' || p_cols);
    END IF;
  END;

  PROCEDURE assert_single_index(p_table VARCHAR2, p_exp_name VARCHAR2, p_cols VARCHAR2) IS
    v_c INTEGER;
    v_name VARCHAR2(128);
    v_uniq VARCHAR2(16);
    v_type VARCHAR2(32);
    v_status VARCHAR2(16);
    v_cols VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_indexes WHERE table_owner = v_owner AND table_name = p_table;
    IF v_c <> 1 THEN fail('表索引数量异常: ' || p_table || ' count=' || v_c); END IF;
    SELECT index_name, uniqueness, index_type, status
      INTO v_name, v_uniq, v_type, v_status
      FROM all_indexes WHERE table_owner = v_owner AND table_name = p_table;
    IF v_uniq <> 'UNIQUE' OR v_type <> 'NORMAL' OR v_status <> 'VALID' THEN
      fail('主键索引属性不符: ' || p_table);
    END IF;
    IF p_exp_name IS NOT NULL AND v_name <> p_exp_name THEN
      fail('主键索引名不符: ' || p_table || ' actual=' || v_name || ' expected=' || p_exp_name);
    END IF;
    SELECT NVL(LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_position), '~')
      INTO v_cols FROM all_ind_columns
     WHERE index_owner = v_owner AND index_name = v_name;
    IF v_cols <> p_cols THEN fail('主键索引列不符: ' || p_table || ' actual=' || v_cols); END IF;
  END;

  PROCEDURE assert_named_check(
    p_table VARCHAR2, p_name VARCHAR2, p_cond_norm VARCHAR2, p_col VARCHAR2
  ) IS
    v_c INTEGER;
    v_type VARCHAR2(2);
    v_status VARCHAR2(16);
    v_val VARCHAR2(16);
    v_gen VARCHAR2(30);
    v_cond VARCHAR2(4000);
    v_cols VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_constraints
     WHERE owner = v_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_c <> 1 THEN fail('命名 CHECK 约束缺失或重复: ' || p_name || ' count=' || v_c); END IF;
    SELECT constraint_type, status, validated, generated,
           REGEXP_REPLACE(UPPER(NVL(search_condition_vc, ' ')), '[[:space:]"]', '')
      INTO v_type, v_status, v_val, v_gen, v_cond
      FROM all_constraints
     WHERE owner = v_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_type <> 'C' OR v_status <> 'ENABLED' OR v_val <> 'VALIDATED' OR v_gen <> 'USER NAME' THEN
      fail('命名 CHECK 属性不符: ' || p_name);
    END IF;
    IF v_cond <> p_cond_norm THEN
      fail('命名 CHECK 条件不符: ' || p_name || ' actual=' || v_cond);
    END IF;
    SELECT NVL(LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_name), '~')
      INTO v_cols FROM all_cons_columns
     WHERE owner = v_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_cols <> p_col THEN
      fail('命名 CHECK 引用列不符: ' || p_name || ' actual=' || v_cols || ' expected=' || p_col);
    END IF;
  END;

  PROCEDURE assert_named_subset(p_table VARCHAR2, p_allowed_csv VARCHAR2) IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_constraints
     WHERE owner = v_owner AND table_name = p_table AND constraint_type = 'C'
       AND generated = 'USER NAME'
       AND ',' || p_allowed_csv || ',' NOT LIKE '%,' || constraint_name || ',%';
    IF v_c <> 0 THEN fail('存在非预期命名约束: ' || p_table || ' count=' || v_c); END IF;
  END;

  PROCEDURE assert_nn_columns(p_table VARCHAR2, p_expected_csv VARCHAR2) IS
    v_c INTEGER;
  BEGIN
    FOR r IN (
      SELECT REGEXP_SUBSTR(p_expected_csv, '[^,]+', 1, LEVEL) AS col
        FROM dual
       CONNECT BY LEVEL <= REGEXP_COUNT(p_expected_csv, ',') + 1
    ) LOOP
      SELECT COUNT(*) INTO v_c
        FROM all_constraints con
        JOIN all_cons_columns cc
          ON cc.owner = con.owner AND cc.table_name = con.table_name
         AND cc.constraint_name = con.constraint_name
       WHERE con.owner = v_owner AND con.table_name = p_table
         AND con.constraint_type = 'C' AND con.generated = 'GENERATED NAME'
         AND cc.column_name = r.col
         AND con.status = 'ENABLED' AND con.validated = 'VALIDATED'
         AND REGEXP_REPLACE(UPPER(NVL(con.search_condition_vc, ' ')), '[[:space:]"]', '')
             = UPPER(r.col) || 'ISNOTNULL';
      IF v_c <> 1 THEN
        fail('系统 NOT NULL 约束异常: ' || p_table || '.' || r.col || ' count=' || v_c);
      END IF;
    END LOOP;
    SELECT COUNT(*) INTO v_c FROM all_constraints
     WHERE owner = v_owner AND table_name = p_table
       AND constraint_type = 'C' AND generated = 'GENERATED NAME';
    IF v_c <> REGEXP_COUNT(p_expected_csv, ',') + 1 THEN
      fail('系统 NOT NULL 约束数量不符: ' || p_table || ' actual=' || v_c);
    END IF;
  END;

  PROCEDURE assert_no_triggers(p_table VARCHAR2) IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c FROM dba_triggers
     WHERE table_owner = v_owner AND table_name = p_table;
    IF v_c <> 0 THEN fail('表存在触发器: ' || p_table || ' count=' || v_c); END IF;
  END;

  PROCEDURE assert_table_comment(p_table VARCHAR2, p_comment VARCHAR2) IS
    v_c INTEGER;
    v_txt VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_tab_comments
     WHERE owner = v_owner AND table_name = p_table;
    IF v_c <> 1 THEN fail('表注释记录数量异常: ' || p_table); END IF;
    SELECT comments INTO v_txt FROM all_tab_comments
     WHERE owner = v_owner AND table_name = p_table;
    IF v_txt IS NULL OR v_txt <> p_comment THEN
      fail('表注释不符: ' || p_table || ' actual=' || NVL(v_txt, '<NULL>'));
    END IF;
  END;

  PROCEDURE assert_col_comment(p_table VARCHAR2, p_col VARCHAR2, p_comment VARCHAR2) IS
    v_c INTEGER;
    v_txt VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_col_comments
     WHERE owner = v_owner AND table_name = p_table AND column_name = p_col;
    IF v_c <> 1 THEN fail('列注释记录数量异常: ' || p_table || '.' || p_col); END IF;
    SELECT comments INTO v_txt FROM all_col_comments
     WHERE owner = v_owner AND table_name = p_table AND column_name = p_col;
    IF v_txt IS NULL OR v_txt <> p_comment THEN
      fail('列注释不符: ' || p_table || '.' || p_col || ' actual=' || NVL(v_txt, '<NULL>'));
    END IF;
  END;

  PROCEDURE verify_identity IS
    v_cid VARCHAR2(4000) := '&_CONNECT_IDENTIFIER';
    v_cnorm VARCHAR2(4000);
    v_dbn VARCHAR2(128);
    v_dbn_ctx VARCHAR2(128);
    v_mode VARCHAR2(128);
    v_role VARCHAR2(128);
    v_inst VARCHAR2(128);
    v_inst_ctx VARCHAR2(128);
    v_ver VARCHAR2(128);
    v_st VARCHAR2(64);
    v_svc VARCHAR2(256);
    v_con VARCHAR2(256);
    v_usr VARCHAR2(256);
    v_sch VARCHAR2(256);
  BEGIN
    v_cnorm := norm_conn(v_cid);
    IF v_cnorm IS NULL OR v_cnorm <> v_exp_conn THEN
      fail('连接标识不符: _CONNECT_IDENTIFIER=' || NVL(v_cid, '<NULL>') ||
           ' expected=' || v_exp_conn);
    END IF;
    SELECT name, open_mode, database_role INTO v_dbn, v_mode, v_role FROM v$database;
    SELECT instance_name, version, status INTO v_inst, v_ver, v_st FROM v$instance;
    v_dbn_ctx := SYS_CONTEXT('USERENV', 'DB_NAME');
    v_inst_ctx := SYS_CONTEXT('USERENV', 'INSTANCE_NAME');
    v_svc := SYS_CONTEXT('USERENV', 'SERVICE_NAME');
    v_con := SYS_CONTEXT('USERENV', 'CON_NAME');
    v_usr := SYS_CONTEXT('USERENV', 'SESSION_USER');
    v_sch := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');
    IF v_dbn IS NULL OR v_dbn_ctx IS NULL
       OR UPPER(v_dbn) <> UPPER(v_exp_db) OR UPPER(v_dbn_ctx) <> UPPER(v_exp_db) THEN
      fail('DB_NAME 不符: v$database=' || NVL(v_dbn, '<NULL>') ||
           ' USERENV=' || NVL(v_dbn_ctx, '<NULL>') || ' expected=' || v_exp_db);
    END IF;
    IF v_inst IS NULL OR v_inst_ctx IS NULL
       OR UPPER(v_inst) <> UPPER(v_exp_inst) OR UPPER(v_inst_ctx) <> UPPER(v_exp_inst) THEN
      fail('实例名不符: v$instance=' || NVL(v_inst, '<NULL>') ||
           ' USERENV=' || NVL(v_inst_ctx, '<NULL>') || ' expected=' || v_exp_inst);
    END IF;
    IF v_svc IS NULL OR UPPER(v_svc) <> UPPER(v_exp_svc) THEN
      fail('SERVICE_NAME 不符: ' || NVL(v_svc, '<NULL>') || ' expected=' || v_exp_svc);
    END IF;
    IF v_con IS NULL OR UPPER(v_con) <> UPPER(v_exp_con) THEN
      fail('CON_NAME 不符: ' || NVL(v_con, '<NULL>') || ' expected=' || v_exp_con);
    END IF;
    IF v_usr IS NULL OR UPPER(v_usr) <> UPPER(v_exp_user) THEN
      fail('会话用户不符: ' || NVL(v_usr, '<NULL>') || ' expected=' || v_exp_user);
    END IF;
    IF v_sch IS NULL OR UPPER(v_sch) <> v_owner THEN
      fail('当前 Schema 与属主不符: current=' || NVL(v_sch, '<NULL>') ||
           ' owner=' || v_owner);
    END IF;
    IF v_mode IS NULL OR v_mode <> 'READ WRITE' THEN fail('数据库非 READ WRITE'); END IF;
    IF v_role IS NULL OR v_role <> 'PRIMARY' THEN fail('数据库角色非 PRIMARY'); END IF;
    IF v_st IS NULL OR v_st <> 'OPEN' THEN fail('实例状态非 OPEN'); END IF;
    IF v_ver IS NULL OR NOT REGEXP_LIKE(v_ver, '^19(\.[0-9]+){0,4}$') THEN
      fail('数据库版本非 19 系列数字版本: ' || NVL(v_ver, '<NULL>'));
    END IF;
    IF NOT version_prefix_match(v_exp_ver, v_ver) THEN
      fail('数据库版本与 EXPECTED_DB_VERSION_PREFIX 不符: actual=' || v_ver ||
           ' expected_prefix=' || v_exp_ver);
    END IF;
    assert_object(c_table);
    DBMS_OUTPUT.PUT_LINE('IDENTITY_OK connect=' || v_cid || ' db=' || v_dbn ||
      ' instance=' || v_inst || ' service=' || v_svc || ' con=' || v_con ||
      ' user=' || v_usr || ' schema=' || v_sch || ' owner=' || v_owner ||
      ' version=' || v_ver);
  END;

  PROCEDURE assert_config_initial_shape IS
  BEGIN
    assert_object(c_table);
    assert_cols_ordered(c_table, c_cfg_initial_sig, TRUE);
    assert_pk(c_table, c_pk_name, 'TASK_CODE');
    assert_single_index(c_table, c_pk_name, 'TASK_CODE');
    assert_named_subset(c_table,
      'CK_CDC_STATS_CFG_BATCH,CK_CDC_STATS_CFG_BATCHES,CK_CDC_STATS_CFG_DELAY,' ||
      'CK_CDC_STATS_CFG_DURATION,CK_CDC_STATS_CFG_ENABLED,CK_CDC_STATS_CFG_INTERVAL,' ||
      'CK_CDC_STATS_CFG_START_DELAY');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_BATCH',
      'BATCH_SIZEBETWEEN1000AND1000000', 'BATCH_SIZE');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_BATCHES',
      'MAX_BATCHES_PER_RUNBETWEEN1AND100', 'MAX_BATCHES_PER_RUN');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_DELAY',
      'SAFETY_DELAY_MINUTESBETWEEN1AND1440', 'SAFETY_DELAY_MINUTES');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_DURATION',
      'MAX_RUN_DURATION_SECONDSBETWEEN10AND3600', 'MAX_RUN_DURATION_SECONDS');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_ENABLED', 'ENABLEDIN(0,1)', 'ENABLED');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_INTERVAL',
      'SCHEDULE_INTERVAL_MINUTESBETWEEN1AND1440', 'SCHEDULE_INTERVAL_MINUTES');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_START_DELAY',
      'STARTUP_DELAY_MINUTESBETWEEN0AND1440', 'STARTUP_DELAY_MINUTES');
    assert_nn_columns(c_table,
      'TASK_CODE,TASK_NAME,ENABLED,STARTUP_DELAY_MINUTES,SCHEDULE_INTERVAL_MINUTES,' ||
      'SAFETY_DELAY_MINUTES,BATCH_SIZE,MAX_BATCHES_PER_RUN,MAX_RUN_DURATION_SECONDS,' ||
      'CREATE_TIME,UPDATE_TIME');
    assert_no_triggers(c_table);
    DBMS_OUTPUT.PUT_LINE('CONFIG_SHAPE_OK state=INITIAL cols=12 constraints=19');
  END;

  PROCEDURE assert_config_final_shape IS
  BEGIN
    assert_object(c_table);
    assert_cols_sorted(c_table, c_cfg_final_sig);
    assert_pk(c_table, c_pk_name, 'TASK_CODE');
    assert_single_index(c_table, c_pk_name, 'TASK_CODE');
    assert_named_subset(c_table, 'CK_CDC_STATS_CFG_ENABLED');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_ENABLED', 'ENABLEDIN(0,1)', 'ENABLED');
    assert_nn_columns(c_table, 'TASK_CODE,TASK_NAME,ENABLED,CREATE_TIME,UPDATE_TIME');
    assert_no_triggers(c_table);
    assert_table_comment(c_table, c_table_comment);
    assert_col_comment(c_table, 'TASK_CODE', c_task_code_comment);
    assert_col_comment(c_table, 'TASK_NAME', c_task_name_comment);
    assert_col_comment(c_table, 'ENABLED', c_enabled_comment);
    assert_col_comment(c_table, 'BATCH_SIZE', c_batch_comment);
    assert_col_comment(c_table, 'FLUSH_INTERVAL_SECONDS', c_flush_comment);
    assert_col_comment(c_table, 'CREATE_TIME', c_ct_comment);
    assert_col_comment(c_table, 'UPDATE_TIME', c_ut_comment);
    assert_col_comment(c_table, 'UPDATED_BY', c_by_comment);
    DBMS_OUTPUT.PUT_LINE('CONFIG_SHAPE_OK state=FINAL cols=8 constraints=7');
  END;

  PROCEDURE assert_shared_shape(p_table VARCHAR2, p_sig VARCHAR2,
                                p_pk_name VARCHAR2, p_pk_cols VARCHAR2) IS
  BEGIN
    assert_object(p_table);
    assert_cols_ordered(p_table, p_sig, FALSE);
    assert_pk(p_table, p_pk_name, p_pk_cols);
    assert_no_triggers(p_table);
  END;

  PROCEDURE assert_offset_shape IS
  BEGIN
    assert_object(c_offset);
    assert_cols_ordered(c_offset, c_offset_sig, FALSE);
    assert_pk(c_offset, 'PK_CDC_STATS_KAFKA_OFFSET', 'TASK_CODE,TOPIC_NAME,PARTITION_ID');
    assert_no_triggers(c_offset);
  END;

  PROCEDURE assert_watermark_shape IS
  BEGIN
    assert_object(c_wm);
    assert_cols_ordered(c_wm, c_wm_full_sig, TRUE);
    assert_pk(c_wm, NULL, 'TASK_CODE,LOG_TYPE');
    assert_single_index(c_wm, NULL, 'TASK_CODE,LOG_TYPE');
    assert_named_subset(c_wm,
      'CK_CDC_STATS_WM_LAST_LOG_ID,CK_CDC_STATS_WM_LOG_TYPE,CK_CDC_STATS_WM_TOTAL_PROC');
    assert_named_check(c_wm, 'CK_CDC_STATS_WM_LAST_LOG_ID', 'LAST_LOG_ID>=0', 'LAST_LOG_ID');
    assert_named_check(c_wm, 'CK_CDC_STATS_WM_LOG_TYPE',
      'LOG_TYPEIN(''CORRECT'',''ERROR'')', 'LOG_TYPE');
    assert_named_check(c_wm, 'CK_CDC_STATS_WM_TOTAL_PROC', 'TOTAL_PROCESSED>=0', 'TOTAL_PROCESSED');
    assert_nn_columns(c_wm, 'TASK_CODE,LOG_TYPE,LAST_LOG_ID,TOTAL_PROCESSED,CREATE_TIME,UPDATE_TIME');
    assert_no_triggers(c_wm);
    DBMS_OUTPUT.PUT_LINE('WATERMARK_SHAPE_OK cols=8 constraints=10');
  END;

  PROCEDURE assert_protected_objects IS
  BEGIN
    assert_object('CDC_TOPIC_OFFSET');
    assert_object('CDC_LOG_CORRECT');
    assert_object('CDC_LOG_ERROR');
    assert_object(c_offset);
    DBMS_OUTPUT.PUT_LINE('PROTECTED_OBJECTS_OK');
  END;

  PROCEDURE check_deps_once IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c FROM dba_dependencies
     WHERE referenced_owner = v_owner
       AND referenced_name IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK',
         'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW',
         'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY','CDC_STATS_HOURLY_OVERVIEW',
         'CDC_STATS_KAFKA_OFFSET');
    IF v_c <> 0 THEN fail('存在数据库对象依赖: count=' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM dba_triggers
     WHERE table_owner = v_owner
       AND table_name IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK',
         'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW',
         'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY','CDC_STATS_HOURLY_OVERVIEW',
         'CDC_STATS_KAFKA_OFFSET');
    IF v_c <> 0 THEN fail('存在触发器: count=' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM dba_synonyms
     WHERE table_owner = v_owner
       AND table_name IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK',
         'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW',
         'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY','CDC_STATS_HOURLY_OVERVIEW',
         'CDC_STATS_KAFKA_OFFSET');
    IF v_c <> 0 THEN fail('存在同义词: count=' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM dba_tab_privs
     WHERE owner = v_owner AND grantee <> v_owner
       AND table_name IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK',
         'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW',
         'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY','CDC_STATS_HOURLY_OVERVIEW',
         'CDC_STATS_KAFKA_OFFSET');
    IF v_c <> 0 THEN fail('存在表级授权: count=' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM dba_col_privs
     WHERE owner = v_owner AND grantee <> v_owner
       AND table_name IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK',
         'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW',
         'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY','CDC_STATS_HOURLY_OVERVIEW',
         'CDC_STATS_KAFKA_OFFSET');
    IF v_c <> 0 THEN fail('存在列级授权: count=' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM dba_mview_logs
     WHERE master IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK',
         'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW',
         'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY','CDC_STATS_HOURLY_OVERVIEW',
         'CDC_STATS_KAFKA_OFFSET');
    IF v_c <> 0 THEN fail('存在物化视图日志: count=' || v_c); END IF;
    FOR r IN (SELECT owner, mview_name, query FROM dba_mviews) LOOP
      IF r.query IS NOT NULL AND (
           INSTR(UPPER(r.query), 'CDC_STATS_TASK_CONFIG') > 0 OR
           INSTR(UPPER(r.query), 'CDC_STATS_WATERMARK') > 0 OR
           INSTR(UPPER(r.query), 'CDC_STATS_CUMULATIVE_OVERVIEW') > 0 OR
           INSTR(UPPER(r.query), 'CDC_STATS_DAILY_OVERVIEW') > 0 OR
           INSTR(UPPER(r.query), 'CDC_STATS_DIM_CUMULATIVE') > 0 OR
           INSTR(UPPER(r.query), 'CDC_STATS_DIM_DAILY') > 0 OR
           INSTR(UPPER(r.query), 'CDC_STATS_HOURLY_OVERVIEW') > 0 OR
           INSTR(UPPER(r.query), 'CDC_STATS_KAFKA_OFFSET') > 0) THEN
        fail('物化视图引用候选对象: ' || r.owner || '.' || r.mview_name);
      END IF;
    END LOOP;
    FOR r IN (
      SELECT 'SCHED_JOB' AS src, job_name AS obj, job_action AS txt FROM dba_scheduler_jobs
      UNION ALL SELECT 'SCHED_PROG', program_name, program_action FROM dba_scheduler_programs
      UNION ALL SELECT 'SCHED_ARG', job_name, value FROM dba_scheduler_job_args
      UNION ALL SELECT 'DBMS_JOB', TO_CHAR(job), what FROM dba_jobs
    ) LOOP
      IF INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_TASK_CONFIG') > 0 OR
         INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_WATERMARK') > 0 OR
         INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_CUMULATIVE_OVERVIEW') > 0 OR
         INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_DAILY_OVERVIEW') > 0 OR
         INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_DIM_CUMULATIVE') > 0 OR
         INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_DIM_DAILY') > 0 OR
         INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_HOURLY_OVERVIEW') > 0 OR
         INSTR(UPPER(NVL(r.txt, ' ')), 'CDC_STATS_KAFKA_OFFSET') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_TASK_CONFIG') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_WATERMARK') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_CUMULATIVE_OVERVIEW') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_DAILY_OVERVIEW') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_DIM_CUMULATIVE') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_DIM_DAILY') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_HOURLY_OVERVIEW') > 0 OR
         INSTR(UPPER(NVL(r.obj, ' ')), 'CDC_STATS_KAFKA_OFFSET') > 0 THEN
        fail('调度对象引用候选对象: ' || r.src || ' ' || NVL(r.obj, '<NULL>'));
      END IF;
    END LOOP;
    SELECT COUNT(*) INTO v_c FROM dba_source
     WHERE UPPER(text) LIKE '%CDC_STATS_TASK_CONFIG%'
        OR UPPER(text) LIKE '%CDC_STATS_WATERMARK%'
        OR UPPER(text) LIKE '%LARGE_SCREEN_STATS%'
        OR UPPER(text) LIKE '%CDC_STATS_CUMULATIVE_OVERVIEW%'
        OR UPPER(text) LIKE '%CDC_STATS_DAILY_OVERVIEW%'
        OR UPPER(text) LIKE '%CDC_STATS_DIM_CUMULATIVE%'
        OR UPPER(text) LIKE '%CDC_STATS_DIM_DAILY%'
        OR UPPER(text) LIKE '%CDC_STATS_HOURLY_OVERVIEW%'
        OR UPPER(text) LIKE '%STARTUP_DELAY_MINUTES%'
        OR UPPER(text) LIKE '%SCHEDULE_INTERVAL_MINUTES%'
        OR UPPER(text) LIKE '%SAFETY_DELAY_MINUTES%'
        OR UPPER(text) LIKE '%MAX_BATCHES_PER_RUN%'
        OR UPPER(text) LIKE '%MAX_RUN_DURATION_SECONDS%';
    IF v_c <> 0 THEN fail('DBA_SOURCE 存在候选对象/旧列引用: count=' || v_c); END IF;
    DBMS_OUTPUT.PUT_LINE('DEPS_SOURCE_OK objects=8 source_hits=0');
  END;

  FUNCTION cfg_line(p_task VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000);
  BEGIN
    SELECT 'TASK_NAME=' || enc(TASK_NAME) || '|ENABLED=' || enc(TO_CHAR(ENABLED)) ||
           '|BATCH_SIZE=' || enc(TO_CHAR(BATCH_SIZE)) ||
           '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
           '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
           '|UPDATED_BY=' || enc(UPDATED_BY)
      INTO v FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = p_task;
    RETURN v;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN fail('保留字段行不存在: ' || p_task);
    WHEN TOO_MANY_ROWS THEN fail('保留字段行重复: ' || p_task);
  END;

  PROCEDURE assert_maps_equal(p_before t_str_map, p_after t_str_map, p_label VARCHAR2) IS
    v_k VARCHAR2(4000);
  BEGIN
    IF p_before.COUNT <> p_after.COUNT THEN
      fail(p_label || ' 条目数变化: before=' || p_before.COUNT || ' after=' || p_after.COUNT);
    END IF;
    v_k := p_before.FIRST;
    WHILE v_k IS NOT NULL LOOP
      IF NOT p_after.EXISTS(v_k) THEN
        fail(p_label || ' 缺少键: ' || SUBSTR(v_k, 1, 200));
      END IF;
      IF p_after(v_k) <> p_before(v_k) THEN
        fail(p_label || ' 键值变化: ' || SUBSTR(v_k, 1, 200));
      END IF;
      v_k := p_before.NEXT(v_k);
    END LOOP;
  END;

  PROCEDURE shared_counts(p_tbl VARCHAR2, p_total OUT INTEGER, p_old OUT INTEGER,
                          p_kafka OUT INTEGER, p_unknown OUT INTEGER) IS
  BEGIN
    IF p_tbl = 'CDC_STATS_CUMULATIVE_OVERVIEW' THEN
      SELECT COUNT(*), NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE IS NULL OR
                           TASK_CODE NOT IN ('LARGE_SCREEN_KAFKA_STATS','LARGE_SCREEN_STATS')
                      THEN 1 ELSE 0 END), 0)
        INTO p_total, p_old, p_kafka, p_unknown FROM CDC_STATS_CUMULATIVE_OVERVIEW;
    ELSIF p_tbl = 'CDC_STATS_DAILY_OVERVIEW' THEN
      SELECT COUNT(*), NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE IS NULL OR
                           TASK_CODE NOT IN ('LARGE_SCREEN_KAFKA_STATS','LARGE_SCREEN_STATS')
                      THEN 1 ELSE 0 END), 0)
        INTO p_total, p_old, p_kafka, p_unknown FROM CDC_STATS_DAILY_OVERVIEW;
    ELSIF p_tbl = 'CDC_STATS_DIM_CUMULATIVE' THEN
      SELECT COUNT(*), NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE IS NULL OR
                           TASK_CODE NOT IN ('LARGE_SCREEN_KAFKA_STATS','LARGE_SCREEN_STATS')
                      THEN 1 ELSE 0 END), 0)
        INTO p_total, p_old, p_kafka, p_unknown FROM CDC_STATS_DIM_CUMULATIVE;
    ELSIF p_tbl = 'CDC_STATS_DIM_DAILY' THEN
      SELECT COUNT(*), NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE IS NULL OR
                           TASK_CODE NOT IN ('LARGE_SCREEN_KAFKA_STATS','LARGE_SCREEN_STATS')
                      THEN 1 ELSE 0 END), 0)
        INTO p_total, p_old, p_kafka, p_unknown FROM CDC_STATS_DIM_DAILY;
    ELSIF p_tbl = 'CDC_STATS_HOURLY_OVERVIEW' THEN
      SELECT COUNT(*), NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS' THEN 1 ELSE 0 END), 0),
             NVL(SUM(CASE WHEN TASK_CODE IS NULL OR
                           TASK_CODE NOT IN ('LARGE_SCREEN_KAFKA_STATS','LARGE_SCREEN_STATS')
                      THEN 1 ELSE 0 END), 0)
        INTO p_total, p_old, p_kafka, p_unknown FROM CDC_STATS_HOURLY_OVERVIEW;
    ELSE
      fail('未知共享表: ' || SUBSTR(p_tbl, 1, 128));
    END IF;
  END;

  PROCEDURE snapshot_shared_kafka(p_map OUT t_str_map, p_counts OUT t_num_map) IS
    v_k VARCHAR2(4000);
  BEGIN
    p_map.DELETE;
    p_counts.DELETE;
    FOR r IN (
      SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW' AS tbl,
             'TASK_CODE=' || enc(TASK_CODE) AS pk,
             'TASK_CODE=' || enc(TASK_CODE) || '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) || '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
      UNION ALL
      SELECT 'CDC_STATS_DAILY_OVERVIEW',
             'TASK_CODE=' || enc(TASK_CODE) || '|STAT_DATE=' ||
               enc(TO_CHAR(STAT_DATE, 'YYYY-MM-DD HH24:MI:SS')),
             'TASK_CODE=' || enc(TASK_CODE) || '|STAT_DATE=' ||
               enc(TO_CHAR(STAT_DATE, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) || '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS'))
        FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
      UNION ALL
      SELECT 'CDC_STATS_DIM_CUMULATIVE',
             'TASK_CODE=' || enc(TASK_CODE) || '|DIM_TYPE=' || enc(DIM_TYPE) ||
               '|DIM_VALUE=' || enc(DIM_VALUE),
             'TASK_CODE=' || enc(TASK_CODE) || '|DIM_TYPE=' || enc(DIM_TYPE) ||
               '|DIM_VALUE=' || enc(DIM_VALUE) ||
             '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) || '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS'))
        FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
      UNION ALL
      SELECT 'CDC_STATS_DIM_DAILY',
             'TASK_CODE=' || enc(TASK_CODE) || '|DIM_TYPE=' || enc(DIM_TYPE) ||
               '|DIM_VALUE=' || enc(DIM_VALUE) || '|STAT_DATE=' ||
               enc(TO_CHAR(STAT_DATE, 'YYYY-MM-DD HH24:MI:SS')),
             'TASK_CODE=' || enc(TASK_CODE) || '|DIM_TYPE=' || enc(DIM_TYPE) ||
               '|DIM_VALUE=' || enc(DIM_VALUE) || '|STAT_DATE=' ||
               enc(TO_CHAR(STAT_DATE, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) || '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS'))
        FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
      UNION ALL
      SELECT 'CDC_STATS_HOURLY_OVERVIEW',
             'TASK_CODE=' || enc(TASK_CODE) || '|STAT_HOUR=' ||
               enc(TO_CHAR(STAT_HOUR, 'YYYY-MM-DD HH24:MI:SS')),
             'TASK_CODE=' || enc(TASK_CODE) || '|STAT_HOUR=' ||
               enc(TO_CHAR(STAT_HOUR, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS'))
        FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
    ) LOOP
      v_k := r.tbl || '#' || r.pk;
      IF p_map.EXISTS(v_k) THEN fail('Kafka 行快照键重复: ' || SUBSTR(v_k, 1, 200)); END IF;
      p_map(v_k) := r.ln;
      IF p_counts.EXISTS(r.tbl) THEN
        p_counts(r.tbl) := p_counts(r.tbl) + 1;
      ELSE
        p_counts(r.tbl) := 1;
      END IF;
    END LOOP;
    FOR i IN 1 .. 5 LOOP
      IF NOT p_counts.EXISTS(v_shared_tables(i)) THEN p_counts(v_shared_tables(i)) := 0; END IF;
      DBMS_OUTPUT.PUT_LINE('SNAPSHOT table=' || v_shared_tables(i) || ' task=' || c_kafka ||
                           ' rows=' || p_counts(v_shared_tables(i)));
    END LOOP;
  END;

  PROCEDURE snapshot_offset(p_map OUT t_str_map, p_cnt OUT INTEGER) IS
    v_k VARCHAR2(4000);
  BEGIN
    p_map.DELETE;
    p_cnt := 0;
    FOR r IN (
      SELECT 'TASK_CODE=' || enc(TASK_CODE) || '|TOPIC_NAME=' || enc(TOPIC_NAME) ||
             '|PARTITION_ID=' || enc(TO_CHAR(PARTITION_ID)) AS pk,
             'TASK_CODE=' || enc(TASK_CODE) || '|TOPIC_NAME=' || enc(TOPIC_NAME) ||
             '|PARTITION_ID=' || enc(TO_CHAR(PARTITION_ID)) ||
             '|NEXT_OFFSET=' || enc(TO_CHAR(NEXT_OFFSET)) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_KAFKA_OFFSET
    ) LOOP
      v_k := r.pk;
      IF p_map.EXISTS(v_k) THEN fail('offset 行快照键重复: ' || SUBSTR(v_k, 1, 200)); END IF;
      p_map(v_k) := r.ln;
      p_cnt := p_cnt + 1;
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('SNAPSHOT table=CDC_STATS_KAFKA_OFFSET task=<ALL> rows=' || p_cnt);
  END;

  PROCEDURE check_shared_ownership(
    p_label VARCHAR2, p_expected_old t_num_map, p_kafka_counts OUT t_num_map
  ) IS
    v_total INTEGER;
    v_old_n INTEGER;
    v_kafka_n INTEGER;
    v_unknown INTEGER;
  BEGIN
    p_kafka_counts.DELETE;
    FOR i IN 1 .. 5 LOOP
      shared_counts(v_shared_tables(i), v_total, v_old_n, v_kafka_n, v_unknown);
      IF v_unknown <> 0 THEN
        fail(p_label || ' 共享表存在空/未知任务行: ' || v_shared_tables(i) ||
             ' rows=' || v_unknown);
      END IF;
      IF NOT p_expected_old.EXISTS(v_shared_tables(i)) THEN
        fail(p_label || ' 缺少共享表旧任务清单项: ' || v_shared_tables(i));
      END IF;
      IF v_old_n <> p_expected_old(v_shared_tables(i)) THEN
        fail(p_label || ' 共享表旧任务行与核准清单不符: ' || v_shared_tables(i) ||
             ' actual=' || v_old_n || ' expected=' || p_expected_old(v_shared_tables(i)));
      END IF;
      p_kafka_counts(v_shared_tables(i)) := v_kafka_n;
      DBMS_OUTPUT.PUT_LINE('SHARED_ROWS label=' || p_label ||
        ' table=' || v_shared_tables(i) || ' total=' || v_total ||
        ' old=' || v_old_n || ' kafka=' || v_kafka_n || ' unknown=0');
    END LOOP;
  END;

  PROCEDURE check_config_keys(p_label VARCHAR2, p_old_expected INTEGER) IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c FROM CDC_STATS_TASK_CONFIG;
    IF v_c <> 1 + p_old_expected THEN
      fail(p_label || ' 配置表行数不符: actual=' || v_c || ' expected=' || (1 + p_old_expected));
    END IF;
    SELECT COUNT(*) INTO v_c FROM CDC_STATS_TASK_CONFIG
     WHERE TASK_CODE IS NULL
        OR TASK_CODE NOT IN ('LARGE_SCREEN_KAFKA_STATS','LARGE_SCREEN_STATS');
    IF v_c <> 0 THEN fail(p_label || ' 配置表存在空/未知任务行: count=' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM CDC_STATS_TASK_CONFIG
     WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';
    IF v_c <> 1 THEN fail(p_label || ' 配置表 Kafka 任务行数量不为 1: ' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM CDC_STATS_TASK_CONFIG
     WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
    IF v_c <> p_old_expected THEN
      fail(p_label || ' 配置表旧任务行数量不符: actual=' || v_c || ' expected=' || p_old_expected);
    END IF;
  END;

  PROCEDURE assert_batch_precision_fit IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c FROM CDC_STATS_TASK_CONFIG
     WHERE BATCH_SIZE IS NULL OR BATCH_SIZE <> TRUNC(BATCH_SIZE)
        OR BATCH_SIZE < -999999999 OR BATCH_SIZE > 999999999;
    IF v_c <> 0 THEN
      fail('BATCH_SIZE 存在空值/非整数/超出 NUMBER(9,0) 精度范围的行，禁止缩精度: count=' || v_c);
    END IF;
  END;

  PROCEDURE assert_flush_60(p_label VARCHAR2) IS
    v_c INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM CDC_STATS_TASK_CONFIG WHERE FLUSH_INTERVAL_SECONDS IS NULL OR FLUSH_INTERVAL_SECONDS <> 60'
      INTO v_c;
    IF v_c <> 0 THEN fail(p_label || ' 配置表存在非 60 写入间隔行: count=' || v_c); END IF;
  END;

  PROCEDURE check_watermark_rows(p_label VARCHAR2) IS
    v_total INTEGER;
    v_empty INTEGER;
    v_unknown INTEGER;
    v_bad_log INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*), ' ||
      'NVL(SUM(CASE WHEN TASK_CODE IS NULL OR TRIM(TASK_CODE) IS NULL THEN 1 ELSE 0 END), 0), ' ||
      'NVL(SUM(CASE WHEN TASK_CODE IS NOT NULL AND TRIM(TASK_CODE) IS NOT NULL ' ||
      'AND TASK_CODE <> ''LARGE_SCREEN_STATS'' THEN 1 ELSE 0 END), 0), ' ||
      'NVL(SUM(CASE WHEN LOG_TYPE IS NULL OR LOG_TYPE NOT IN (''CORRECT'',''ERROR'') ' ||
      'THEN 1 ELSE 0 END), 0) ' ||
      'FROM CDC_STATS_WATERMARK'
      INTO v_total, v_empty, v_unknown, v_bad_log;
    IF v_empty <> 0 THEN fail(p_label || ' 水位表存在空任务键: count=' || v_empty); END IF;
    IF v_unknown <> 0 THEN fail(p_label || ' 水位表存在未知/混入任务行: count=' || v_unknown); END IF;
    IF v_bad_log <> 0 THEN fail(p_label || ' 水位表存在非法 LOG_TYPE 行: count=' || v_bad_log); END IF;
    IF v_total <> v_wm_rows THEN
      fail(p_label || ' 水位表行数与核准清单不符: actual=' || v_total ||
           ' expected=' || v_wm_rows);
    END IF;
    DBMS_OUTPUT.PUT_LINE('WATERMARK_ROWS_OK label=' || p_label || ' rows=' || v_total ||
                         ' task=' || c_old || ' empty=0 unknown=0 bad_log=0');
  END;

  PROCEDURE ddl_step(p_sql VARCHAR2, p_step VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE p_sql;
    DBMS_OUTPUT.PUT_LINE('DDL_COMMITTED_IMPLICITLY step=' || p_step);
  EXCEPTION
    WHEN OTHERS THEN
      fail('DDL 失败 step=' || p_step || '（此前 DDL 已隐式提交，按恢复文档人工处置，不自动重试）: ' ||
           SQLERRM);
  END;

  PROCEDURE assert_preserved(p_label VARCHAR2, p_include_old BOOLEAN) IS
  BEGIN
    IF cfg_line(c_kafka) <> v_kafka_base THEN
      fail(p_label || ' Kafka 配置保留字段发生变化');
    END IF;
    IF p_include_old AND v_old_cfg_rows = 1 THEN
      IF cfg_line(c_old) <> v_old_base THEN
        fail(p_label || ' 旧配置行保留字段发生变化');
      END IF;
    END IF;
  END;

  PROCEDURE delete_shared_old_one(p_tbl VARCHAR2, p_exp INTEGER) IS
    v_total INTEGER;
    v_old_n INTEGER;
    v_kafka_n INTEGER;
    v_unknown INTEGER;
  BEGIN
    shared_counts(p_tbl, v_total, v_old_n, v_kafka_n, v_unknown);
    IF v_unknown <> 0 THEN
      fail('C2 删除前共享表存在未知/空任务行（未执行删除）: ' || p_tbl || ' rows=' || v_unknown);
    END IF;
    IF v_old_n <> p_exp THEN
      fail('C2 删除前旧任务行数与核准清单不符（未执行删除）: ' || p_tbl ||
           ' actual=' || v_old_n || ' expected=' || p_exp);
    END IF;
    IF v_kafka_n <> v_counts_before(p_tbl) THEN
      fail('C2 删除前 Kafka 行数与停服基准不符: ' || p_tbl ||
           ' actual=' || v_kafka_n || ' expected=' || v_counts_before(p_tbl));
    END IF;
    IF p_tbl = 'CDC_STATS_CUMULATIVE_OVERVIEW' THEN
      DELETE FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
    ELSIF p_tbl = 'CDC_STATS_DAILY_OVERVIEW' THEN
      DELETE FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
    ELSIF p_tbl = 'CDC_STATS_DIM_CUMULATIVE' THEN
      DELETE FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
    ELSIF p_tbl = 'CDC_STATS_DIM_DAILY' THEN
      DELETE FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
    ELSIF p_tbl = 'CDC_STATS_HOURLY_OVERVIEW' THEN
      DELETE FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
    ELSE
      fail('未知共享表: ' || SUBSTR(p_tbl, 1, 128));
    END IF;
    v_rows := SQL%ROWCOUNT;
    IF v_rows <> p_exp THEN
      fail('C2 删除旧任务行影响行数不符（未提交，由失败退出回滚）: ' || p_tbl ||
           ' actual=' || v_rows || ' expected=' || p_exp);
    END IF;
    shared_counts(p_tbl, v_total, v_old_n, v_kafka_n, v_unknown);
    IF v_old_n <> 0 THEN
      fail('C2 删除后旧任务行仍存在（未提交）: ' || p_tbl);
    END IF;
    IF v_unknown <> 0 THEN
      fail('C2 删除后出现未知/空任务行（未提交）: ' || p_tbl || ' rows=' || v_unknown);
    END IF;
    IF v_kafka_n <> v_counts_before(p_tbl) THEN
      fail('C2 删除后 Kafka 行数变化（未提交）: ' || p_tbl ||
           ' actual=' || v_kafka_n || ' expected=' || v_counts_before(p_tbl));
    END IF;
    COMMIT;
    DBMS_OUTPUT.PUT_LINE('DML_COMMIT action=DELETE_OLD_TASK table=' || p_tbl ||
                         ' rows=' || v_rows);
    shared_counts(p_tbl, v_total, v_old_n, v_kafka_n, v_unknown);
    IF v_old_n <> 0 THEN fail('C2 提交后旧任务行仍存在: ' || p_tbl); END IF;
    IF v_unknown <> 0 THEN fail('C2 提交后存在未知任务行: ' || p_tbl); END IF;
    IF v_kafka_n <> v_counts_before(p_tbl) THEN
      fail('C2 提交后 Kafka 行数变化: ' || p_tbl);
    END IF;
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C2 table=' || p_tbl || ' old_rows=0');
  END;

  PROCEDURE delete_old_shared_rows IS
    v_tbl VARCHAR2(128);
    v_exp INTEGER;
    v_total INTEGER;
    v_old_n INTEGER;
    v_kafka_n INTEGER;
    v_unknown INTEGER;
  BEGIN
    FOR i IN 1 .. 5 LOOP
      v_tbl := v_shared_tables(i);
      v_exp := v_old_tbl_rows(v_tbl);
      IF v_exp = 0 THEN
        shared_counts(v_tbl, v_total, v_old_n, v_kafka_n, v_unknown);
        IF v_old_n <> 0 THEN
          fail('C2 跳过前旧任务行应为 0: ' || v_tbl || ' actual=' || v_old_n);
        END IF;
        IF v_unknown <> 0 THEN
          fail('C2 跳过前共享表存在未知/空任务行: ' || v_tbl || ' rows=' || v_unknown);
        END IF;
        IF v_kafka_n <> v_counts_before(v_tbl) THEN
          fail('C2 跳过前 Kafka 行数与停服基准不符: ' || v_tbl ||
               ' actual=' || v_kafka_n || ' expected=' || v_counts_before(v_tbl));
        END IF;
        DBMS_OUTPUT.PUT_LINE('OLD_TASK_DELETE_SKIPPED table=' || v_tbl ||
                             ' rows=0 expected_old_rows=0');
      ELSE
        delete_shared_old_one(v_tbl, v_exp);
      END IF;
    END LOOP;
  END;

  PROCEDURE run_migration IS
    v_tbl VARCHAR2(128);
  BEGIN
    stage('PRECHECK_CONFIG_SHAPE');
    assert_config_initial_shape;
    stage('PRECHECK_CONFIG_DEPS_SOURCE');
    check_deps_once;
    stage('PRECHECK_CONFIG_DATA');
    check_config_keys('PRECHECK', v_old_cfg_rows);
    assert_batch_precision_fit;
    v_kafka_base := cfg_line(c_kafka);
    DBMS_OUTPUT.PUT_LINE('PRECHECK_KAFKA_BASE ' || v_kafka_base);
    IF v_old_cfg_rows = 1 THEN
      v_old_base := cfg_line(c_old);
      DBMS_OUTPUT.PUT_LINE('PRECHECK_OLD_BASE ' || v_old_base);
    END IF;

    stage('PRECHECK_SHARED_AND_OFFSET');
    assert_shared_shape('CDC_STATS_CUMULATIVE_OVERVIEW', c_cum_sig,
      'PK_CDC_STATS_CUM_OVERVIEW', 'TASK_CODE');
    assert_shared_shape('CDC_STATS_DAILY_OVERVIEW', c_daily_sig,
      'PK_CDC_STATS_DAILY_OVERVIEW', 'TASK_CODE,STAT_DATE');
    assert_shared_shape('CDC_STATS_DIM_CUMULATIVE', c_dim_cum_sig,
      'PK_CDC_STATS_DIM_CUMULATIVE', 'TASK_CODE,DIM_TYPE,DIM_VALUE');
    assert_shared_shape('CDC_STATS_DIM_DAILY', c_dim_daily_sig,
      'PK_CDC_STATS_DIM_DAILY', 'TASK_CODE,DIM_TYPE,DIM_VALUE,STAT_DATE');
    assert_shared_shape('CDC_STATS_HOURLY_OVERVIEW', c_hourly_sig,
      'PK_CDC_STATS_HOURLY_OVERVIEW', 'TASK_CODE,STAT_HOUR');
    assert_offset_shape;
    check_shared_ownership('PRECHECK', v_old_tbl_rows, v_counts_before);
    snapshot_shared_kafka(v_shared_before, v_counts_before);
    snapshot_offset(v_offset_before, v_offset_cnt);

    stage('PRECHECK_WATERMARK_PROTECTED');
    assert_watermark_shape;
    check_watermark_rows('PRECHECK');
    assert_protected_objects;

    stage('B1_DROP_CK_CDC_STATS_CFG_BATCH');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_BATCH',
      'BATCH_SIZEBETWEEN1000AND1000000', 'BATCH_SIZE');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH',
             'DROP_CK_CDC_STATS_CFG_BATCH');
    SELECT COUNT(*) INTO v_n FROM all_constraints
     WHERE owner = v_owner AND table_name = c_table
       AND constraint_name = 'CK_CDC_STATS_CFG_BATCH';
    IF v_n <> 0 THEN fail('B1 后旧批量 CHECK 仍存在'); END IF;

    stage('B2_ADD_TEMP_BATCH_SIZE_NEW');
    IF column_count(c_table, 'BATCH_SIZE_NEW') <> 0 THEN fail('临时列 BATCH_SIZE_NEW 冲突'); END IF;
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG ADD (BATCH_SIZE_NEW NUMBER(9,0))',
             'ADD_BATCH_SIZE_NEW');
    SELECT COUNT(*) INTO v_n FROM all_tab_cols
     WHERE owner = v_owner AND table_name = c_table AND column_name = 'BATCH_SIZE_NEW'
       AND data_type = 'NUMBER' AND data_precision = 9 AND data_scale = 0
       AND nullable = 'Y' AND data_default IS NULL;
    IF v_n <> 1 THEN fail('B2 后临时列定义不符'); END IF;
    IF column_count(c_table, 'BATCH_SIZE') <> 1 THEN fail('B2 后原 BATCH_SIZE 列不存在'); END IF;
    check_config_keys('B2', v_old_cfg_rows);

    stage('B3_COPY_BATCH_SIZE');
    EXECUTE IMMEDIATE 'UPDATE CDC_STATS_TASK_CONFIG SET BATCH_SIZE_NEW = BATCH_SIZE';
    v_rows := SQL%ROWCOUNT;
    IF v_rows <> v_cfg_rows_before THEN
      fail('复制 BATCH_SIZE 影响行数不符: actual=' || v_rows ||
           ' expected=' || v_cfg_rows_before);
    END IF;
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM CDC_STATS_TASK_CONFIG ' ||
      'WHERE BATCH_SIZE_NEW IS NULL OR BATCH_SIZE_NEW <> BATCH_SIZE ' ||
      'OR BATCH_SIZE_NEW <> TRUNC(BATCH_SIZE_NEW) ' ||
      'OR BATCH_SIZE_NEW < -999999999 OR BATCH_SIZE_NEW > 999999999'
      INTO v_bad;
    IF v_bad <> 0 THEN fail('B3 逐值/精度核对失败: count=' || v_bad); END IF;
    assert_preserved('B3', TRUE);
    COMMIT;
    DBMS_OUTPUT.PUT_LINE('DML_COMMIT action=COPY_BATCH_SIZE rows=' || v_rows);

    stage('B4_DROP_OLD_BATCH_SIZE_COLUMN');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP COLUMN BATCH_SIZE',
             'DROP_OLD_BATCH_SIZE');
    IF column_count(c_table, 'BATCH_SIZE') <> 0 THEN fail('B4 后旧 BATCH_SIZE 列仍存在'); END IF;
    IF column_count(c_table, 'BATCH_SIZE_NEW') <> 1 THEN fail('B4 后临时列缺失'); END IF;
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM CDC_STATS_TASK_CONFIG WHERE BATCH_SIZE_NEW IS NULL ' ||
      'OR BATCH_SIZE_NEW <> TRUNC(BATCH_SIZE_NEW) ' ||
      'OR BATCH_SIZE_NEW < -999999999 OR BATCH_SIZE_NEW > 999999999'
      INTO v_bad;
    IF v_bad <> 0 THEN fail('B4 后临时列数值异常: count=' || v_bad); END IF;
    SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG;
    IF v_n <> v_cfg_rows_before THEN
      fail('B4 后配置表行数不符: actual=' || v_n || ' expected=' || v_cfg_rows_before);
    END IF;

    stage('B5_RENAME_TEMP_TO_BATCH_SIZE');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG RENAME COLUMN BATCH_SIZE_NEW TO BATCH_SIZE',
             'RENAME_BATCH_SIZE_NEW');
    IF column_count(c_table, 'BATCH_SIZE_NEW') <> 0 THEN fail('B5 后 BATCH_SIZE_NEW 仍存在'); END IF;
    SELECT COUNT(*) INTO v_n FROM all_tab_cols
     WHERE owner = v_owner AND table_name = c_table AND column_name = 'BATCH_SIZE'
       AND data_type = 'NUMBER' AND data_precision = 9 AND data_scale = 0
       AND nullable = 'Y' AND data_default IS NULL;
    IF v_n <> 1 THEN fail('B5 后 BATCH_SIZE 列定义不符'); END IF;
    assert_preserved('B5', TRUE);

    stage('B6_BATCH_DEFAULT_AND_COMMENT');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG MODIFY (BATCH_SIZE DEFAULT 5000)',
             'MODIFY_BATCH_SIZE_DEFAULT_5000');
    SELECT COUNT(*) INTO v_n FROM all_tab_cols
     WHERE owner = v_owner AND table_name = c_table AND column_name = 'BATCH_SIZE'
       AND TRIM(REPLACE(REPLACE(REPLACE(NVL(data_default, ' '), CHR(10), ' '),
                                CHR(13), ' '), CHR(9), ' ')) = '5000';
    IF v_n <> 1 THEN fail('B6 后 BATCH_SIZE 默认值不符'); END IF;
    ddl_step(q'[COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.BATCH_SIZE IS 'Kafka 单次消费最大条数，有效范围 100～10000，默认 5000，为空或小于 100 时使用 100，大于 10000 时使用 10000，重启生效']',
             'COMMENT_BATCH_SIZE');
    assert_col_comment(c_table, 'BATCH_SIZE', c_batch_comment);

    stage('B7_ADD_FLUSH_INTERVAL_SECONDS');
    IF column_count(c_table, 'FLUSH_INTERVAL_SECONDS') <> 0 THEN
      fail('新增列 FLUSH_INTERVAL_SECONDS 已存在或冲突');
    END IF;
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG ADD (FLUSH_INTERVAL_SECONDS NUMBER(9,0) DEFAULT 60)',
             'ADD_FLUSH_INTERVAL_SECONDS');
    SELECT COUNT(*) INTO v_n FROM all_tab_cols
     WHERE owner = v_owner AND table_name = c_table AND column_name = 'FLUSH_INTERVAL_SECONDS'
       AND data_type = 'NUMBER' AND data_precision = 9 AND data_scale = 0
       AND nullable = 'Y'
       AND TRIM(REPLACE(REPLACE(REPLACE(NVL(data_default, ' '), CHR(10), ' '),
                                CHR(13), ' '), CHR(9), ' ')) = '60';
    IF v_n <> 1 THEN fail('B7 后 FLUSH_INTERVAL_SECONDS 定义不符'); END IF;
    assert_flush_60('B7');
    check_config_keys('B7', v_old_cfg_rows);
    ddl_step(q'[COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.FLUSH_INTERVAL_SECONDS IS '统计数据写入数据库间隔（秒），有效范围 10～3600，默认 60，为空或小于 10 时使用 60，大于 3600 时使用 3600，重启生效']',
             'COMMENT_FLUSH_INTERVAL_SECONDS');
    assert_col_comment(c_table, 'FLUSH_INTERVAL_SECONDS', c_flush_comment);

    stage('B8_DROP_OLD_NAMED_CHECKS');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_START_DELAY',
      'STARTUP_DELAY_MINUTESBETWEEN0AND1440', 'STARTUP_DELAY_MINUTES');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_INTERVAL',
      'SCHEDULE_INTERVAL_MINUTESBETWEEN1AND1440', 'SCHEDULE_INTERVAL_MINUTES');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_DELAY',
      'SAFETY_DELAY_MINUTESBETWEEN1AND1440', 'SAFETY_DELAY_MINUTES');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_BATCHES',
      'MAX_BATCHES_PER_RUNBETWEEN1AND100', 'MAX_BATCHES_PER_RUN');
    assert_named_check(c_table, 'CK_CDC_STATS_CFG_DURATION',
      'MAX_RUN_DURATION_SECONDSBETWEEN10AND3600', 'MAX_RUN_DURATION_SECONDS');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_START_DELAY',
             'DROP_CK_CDC_STATS_CFG_START_DELAY');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_INTERVAL',
             'DROP_CK_CDC_STATS_CFG_INTERVAL');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_DELAY',
             'DROP_CK_CDC_STATS_CFG_DELAY');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_BATCHES',
             'DROP_CK_CDC_STATS_CFG_BATCHES');
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_DURATION',
             'DROP_CK_CDC_STATS_CFG_DURATION');
    SELECT COUNT(*) INTO v_n FROM all_constraints
     WHERE owner = v_owner AND table_name = c_table
       AND constraint_name IN ('CK_CDC_STATS_CFG_START_DELAY','CK_CDC_STATS_CFG_INTERVAL',
         'CK_CDC_STATS_CFG_DELAY','CK_CDC_STATS_CFG_BATCHES','CK_CDC_STATS_CFG_DURATION');
    IF v_n <> 0 THEN fail('B8 后旧命名 CHECK 仍存在: count=' || v_n); END IF;

    stage('B9_DROP_OLD_FIVE_COLUMNS');
    SELECT COUNT(*) INTO v_n FROM all_tab_cols
     WHERE owner = v_owner AND table_name = c_table
       AND column_name IN ('STARTUP_DELAY_MINUTES','SCHEDULE_INTERVAL_MINUTES',
         'SAFETY_DELAY_MINUTES','MAX_BATCHES_PER_RUN','MAX_RUN_DURATION_SECONDS');
    IF v_n <> 5 THEN fail('B9 前旧五列数量不符: ' || v_n); END IF;
    ddl_step('ALTER TABLE CDC_STATS_TASK_CONFIG DROP (STARTUP_DELAY_MINUTES, SCHEDULE_INTERVAL_MINUTES, SAFETY_DELAY_MINUTES, MAX_BATCHES_PER_RUN, MAX_RUN_DURATION_SECONDS)',
             'DROP_OLD_FIVE_COLUMNS');
    assert_config_final_shape;
    check_config_keys('B9', v_old_cfg_rows);
    assert_preserved('B9', TRUE);
    assert_flush_60('B9');

    -- 定向清理（破坏性操作前再次核对清单、归属与基准）
    stage('CLEANUP_PRECHECK');
    check_config_keys('CLEANUP', v_old_cfg_rows);
    assert_preserved('CLEANUP', TRUE);
    assert_flush_60('CLEANUP');
    check_shared_ownership('CLEANUP', v_old_tbl_rows, v_counts_after);
    assert_watermark_shape;
    check_watermark_rows('CLEANUP');

    stage('C1_DELETE_OLD_CONFIG_ROW');
    IF v_old_cfg_rows = 1 THEN
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG
       WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
      IF v_n <> 1 THEN fail('C1 删除前旧配置行数量不为 1: ' || v_n); END IF;
      IF cfg_line(c_old) <> v_old_base THEN fail('C1 删除前旧配置行原值核对失败'); END IF;
      IF cfg_line(c_kafka) <> v_kafka_base THEN fail('C1 删除前 Kafka 保留字段核对失败'); END IF;
      DELETE FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
      v_rows := SQL%ROWCOUNT;
      IF v_rows <> 1 THEN fail('删除旧配置行影响行数不为 1: ' || v_rows); END IF;
      -- 删除后只断言旧行 0、Kafka 行恰好 1 且保留字段不变，不再读取旧行
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
      IF v_n <> 0 THEN fail('C1 删除后旧配置行仍存在（未提交）'); END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';
      IF v_n <> 1 THEN fail('C1 删除后 Kafka 配置行不为 1（未提交）'); END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG;
      IF v_n <> 1 THEN fail('C1 删除后配置表行数不为 1（未提交）'); END IF;
      IF cfg_line(c_kafka) <> v_kafka_base THEN
        fail('C1 删除后 Kafka 保留字段变化（未提交）');
      END IF;
      assert_flush_60('C1_PRE_COMMIT');
      COMMIT;
      DBMS_OUTPUT.PUT_LINE('DML_COMMIT action=DELETE_CONFIG_OLD_TASK rows=' || v_rows);
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
      IF v_n <> 0 THEN fail('C1 提交后旧配置行仍存在'); END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';
      IF v_n <> 1 THEN fail('C1 提交后 Kafka 配置行不为 1'); END IF;
      IF cfg_line(c_kafka) <> v_kafka_base THEN fail('C1 提交后 Kafka 保留字段变化'); END IF;
      assert_flush_60('C1_POST_COMMIT');
      DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C1 config_rows=1 old_config_deleted=1');
    ELSE
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_STATS';
      IF v_n <> 0 THEN fail('C1 前旧配置行核对应为 0（未执行删除）'); END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG;
      IF v_n <> 1 THEN fail('C1 前配置表行数应为 1（未执行删除）'); END IF;
      IF cfg_line(c_kafka) <> v_kafka_base THEN fail('C1 前 Kafka 保留字段核对失败'); END IF;
      assert_flush_60('C1_SKIP');
      DBMS_OUTPUT.PUT_LINE('OLD_CONFIG_DELETE_SKIPPED rows=0 expected_old_config_rows=0');
      DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C1 config_rows=1 old_config_deleted=0');
    END IF;

    stage('C2_DELETE_OLD_SHARED_ROWS');
    delete_old_shared_rows;
    check_shared_ownership('C2_FINAL', v_zero_counts, v_counts_after);
    snapshot_shared_kafka(v_shared_after, v_counts_after);
    assert_maps_equal(v_shared_before, v_shared_after, 'C2_SHARED_KAFKA');
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C2 old_shared_rows=0 kafka_rows_unchanged=YES');

    stage('C3_DROP_WATERMARK');
    assert_object(c_wm);
    assert_watermark_shape;
    check_watermark_rows('PRE_DROP');
    ddl_step('DROP TABLE CDC_STATS_WATERMARK', 'DROP_TABLE_CDC_STATS_WATERMARK');
    SELECT COUNT(*) INTO v_n FROM all_objects WHERE owner = v_owner AND object_name = c_wm;
    IF v_n <> 0 THEN fail('C3 后 CDC_STATS_WATERMARK 对象仍存在'); END IF;
    SELECT COUNT(*) INTO v_n FROM all_tables WHERE owner = v_owner AND table_name = c_wm;
    IF v_n <> 0 THEN fail('C3 后 CDC_STATS_WATERMARK 表仍存在'); END IF;
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C3 watermark_absent=YES');

    stage('FINAL_VERIFY');
    verify_identity;
    assert_config_final_shape;
    check_config_keys('FINAL', 0);
    IF cfg_line(c_kafka) <> v_kafka_base THEN fail('FINAL Kafka 配置保留字段发生变化'); END IF;
    assert_flush_60('FINAL');
    check_shared_ownership('FINAL', v_zero_counts, v_counts_after);
    snapshot_shared_kafka(v_shared_after, v_counts_after);
    assert_maps_equal(v_shared_before, v_shared_after, 'FINAL_SHARED_KAFKA');
    snapshot_offset(v_offset_after, v_offset_cnt2);
    assert_maps_equal(v_offset_before, v_offset_after, 'FINAL_OFFSET');
    SELECT COUNT(*) INTO v_n FROM all_objects WHERE owner = v_owner AND object_name = c_wm;
    IF v_n <> 0 THEN fail('FINAL CDC_STATS_WATERMARK 仍存在'); END IF;
    assert_protected_objects;
    DBMS_OUTPUT.PUT_LINE('MIGRATION_001_PROD_IMPACT config_cols=12_to_8 ' ||
      'config_constraints=19_to_7 config_rows=' || v_cfg_rows_before || '_to_1 ' ||
      'old_config_deleted_rows=' || v_old_cfg_rows ||
      ' old_shared_deleted_rows=' || v_total_old_shared ||
      ' watermark_rows=' || v_wm_rows || '_dropped ' ||
      'shared_kafka_tables_compared=5 offset_rows_compared=' || v_offset_cnt);
    DBMS_OUTPUT.PUT_LINE('STATE=MIGRATED');
  END;

  PROCEDURE run_already_complete IS
    v_flush VARCHAR2(4000);
  BEGIN
    stage('VERIFY_ALREADY_COMPLETE');
    assert_config_final_shape;
    check_config_keys('NOOP', 0);
    DBMS_OUTPUT.PUT_LINE('NOOP_OBSERVE ' || cfg_line(c_kafka));
    EXECUTE IMMEDIATE
      'SELECT TO_CHAR(FLUSH_INTERVAL_SECONDS) FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'''
      INTO v_flush;
    DBMS_OUTPUT.PUT_LINE('NOOP_OBSERVE FLUSH_INTERVAL_SECONDS=' || enc(v_flush));
    assert_shared_shape('CDC_STATS_CUMULATIVE_OVERVIEW', c_cum_sig,
      'PK_CDC_STATS_CUM_OVERVIEW', 'TASK_CODE');
    assert_shared_shape('CDC_STATS_DAILY_OVERVIEW', c_daily_sig,
      'PK_CDC_STATS_DAILY_OVERVIEW', 'TASK_CODE,STAT_DATE');
    assert_shared_shape('CDC_STATS_DIM_CUMULATIVE', c_dim_cum_sig,
      'PK_CDC_STATS_DIM_CUMULATIVE', 'TASK_CODE,DIM_TYPE,DIM_VALUE');
    assert_shared_shape('CDC_STATS_DIM_DAILY', c_dim_daily_sig,
      'PK_CDC_STATS_DIM_DAILY', 'TASK_CODE,DIM_TYPE,DIM_VALUE,STAT_DATE');
    assert_shared_shape('CDC_STATS_HOURLY_OVERVIEW', c_hourly_sig,
      'PK_CDC_STATS_HOURLY_OVERVIEW', 'TASK_CODE,STAT_HOUR');
    assert_offset_shape;
    check_shared_ownership('NOOP', v_zero_counts, v_counts_after);
    snapshot_shared_kafka(v_shared_after, v_counts_after);
    snapshot_offset(v_offset_after, v_offset_cnt2);
    SELECT COUNT(*) INTO v_n FROM all_objects WHERE owner = v_owner AND object_name = c_wm;
    IF v_n <> 0 THEN fail('CDC_STATS_WATERMARK 对象仍存在或同名对象冲突'); END IF;
    assert_protected_objects;
    DBMS_OUTPUT.PUT_LINE('STATE=ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES');
  END;

BEGIN
  validate_inputs;
  init_shared;
  stage('PRECHECK_IDENTITY');
  verify_identity;

  stage('CLASSIFY_CONFIG_STATE');
  assert_object(c_table);
  v_cols.DELETE;
  FOR r IN (SELECT column_name FROM all_tab_cols
             WHERE owner = v_owner AND table_name = c_table AND hidden_column = 'NO') LOOP
    v_cols(r.column_name) := 'Y';
  END LOOP;
  IF v_cols.COUNT = 12 AND v_cols.EXISTS('TASK_CODE') AND v_cols.EXISTS('TASK_NAME')
     AND v_cols.EXISTS('ENABLED') AND v_cols.EXISTS('STARTUP_DELAY_MINUTES')
     AND v_cols.EXISTS('SCHEDULE_INTERVAL_MINUTES') AND v_cols.EXISTS('SAFETY_DELAY_MINUTES')
     AND v_cols.EXISTS('BATCH_SIZE') AND v_cols.EXISTS('MAX_BATCHES_PER_RUN')
     AND v_cols.EXISTS('MAX_RUN_DURATION_SECONDS') AND v_cols.EXISTS('CREATE_TIME')
     AND v_cols.EXISTS('UPDATE_TIME') AND v_cols.EXISTS('UPDATED_BY') THEN
    v_state := 'INITIAL';
  ELSIF v_cols.COUNT = 8 AND v_cols.EXISTS('TASK_CODE') AND v_cols.EXISTS('TASK_NAME')
     AND v_cols.EXISTS('ENABLED') AND v_cols.EXISTS('BATCH_SIZE')
     AND v_cols.EXISTS('FLUSH_INTERVAL_SECONDS') AND v_cols.EXISTS('CREATE_TIME')
     AND v_cols.EXISTS('UPDATE_TIME') AND v_cols.EXISTS('UPDATED_BY') THEN
    v_state := 'FINAL';
  ELSE
    fail('配置表处于部分完成/目标不符状态，按 BACKUP-RECOVERY.md 人工处置，不自动续删/续改: cols=' ||
         v_cols.COUNT);
  END IF;
  DBMS_OUTPUT.PUT_LINE('STATE_CLASSIFIED=' || v_state || ' visible_cols=' || v_cols.COUNT);

  IF v_state = 'FINAL' THEN
    run_already_complete;
    RETURN;
  END IF;
  DBMS_OUTPUT.PUT_LINE('RUN task=' || c_task || ' material=' || c_mat_ver ||
    ' window=' || v_window || ' owner=' || v_owner || ' confirm_manifest=YES');
  run_migration;
END;
/

PROMPT === PRODUCTION MIGRATION SUCCESS MARKER (must appear exactly once) ===
PROMPT MIGRATION_001_PROD_SUCCESS_MARKER
EXIT 0
