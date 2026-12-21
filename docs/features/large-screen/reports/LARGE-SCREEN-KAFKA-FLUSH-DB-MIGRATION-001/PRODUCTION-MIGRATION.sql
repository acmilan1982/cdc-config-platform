-- ============================================================================
-- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001（步骤 2 离线交付件）
-- 文件：PRODUCTION-MIGRATION.sql（生产独立人工执行迁移脚本）
-- 状态：PENDING_APPROVAL（仅审批材料；本文件不构成数据库执行授权）
-- 材料版本：MIGRATION-001-PROD-R0-20261221
-- 目标：无默认目标、无开发库回退、不保存连接凭据、不控制服务。
--       实际连接目标只能由负责人在执行前另行批准，并在执行时于 SQL*Plus
--       显式输入下列身份参数；任一参数缺失、格式非法或与在线实际不符即失败停止。
--       脚本中不包含任何具体环境端点、实例名、库名、服务名、Schema/属主默认值。
-- 目的：旧统计任务 LARGE_SCREEN_STATS 退役及统一迁移（对象属主由参数指定）：
--       1) CDC_STATS_TASK_CONFIG 由 12 列调整为 8 列：
--          BATCH_SIZE NUMBER(9,0) 可空 DEFAULT 5000（临时列复制逐值替换），
--          新增 FLUSH_INTERVAL_SECONDS NUMBER(9,0) 可空 DEFAULT 60（存量行初始化 60），
--          删除旧五列及专属约束，移除 CK_CDC_STATS_CFG_BATCH 与批量 NOT NULL，
--          保留主键、CK_CDC_STATS_CFG_ENABLED、Kafka 行原任务名/开关/批量/审计值；
--       2) 五张共享表按 TASK_CODE 精确区分旧任务与 Kafka 任务：以执行时输入的
--          独立核准行数清单为准，旧任务行非零须先有逐键全列备份、核验与明确授权，
--          按表精确删除并逐步断言影响行数；清单为零则仅核实后跳过；
--       3) 删除 CDC_STATS_TASK_CONFIG 中 LARGE_SCREEN_STATS 一行（清单为 1 时授权后删除）；
--       4) 退役 CDC_STATS_WATERMARK（须核实专属、无其他依赖、已备份且行数符合核准清单；
--          有行时须先完成数据备份与授权）；
--       5) 停服窗口内对五张共享表 Kafka 行及 CDC_STATS_KAFKA_OFFSET 逐键逐值对比。
-- 风险：DDL 隐式提交且失败不可回滚；中间态（临时列残留/部分列/部分约束/
--       已删配置行/已删旧统计行/已删水位表）需按 BACKUP-RECOVERY.md 人工恢复；
--       禁止盲重试；清单参数错误或现场数据漂移即失败停止。
-- 恢复：详见同目录 BACKUP-RECOVERY.md；恢复写操作须单独审批。
-- 禁止：不连接未批准目标、不保存连接凭据、不控制服务；不修改
--       CDC_TOPIC_OFFSET、日志表、无关作业、视图、隔离 Schema 资源；
--       不清空共享表、不级联删除、不回拨 Kafka 位点、不覆盖后续新数据。
-- 前提（缺一不可，未满足脚本即失败停止）：
--       独立新 SQL*Plus 会话；人工核实的实际网络端点与输入的 EXPECTED_CONNECT_IDENTIFIER
--       一致；已获批准维护窗口；旧统计实现实例已停止且无并发写入；备份已核验通过；
--       新代码改造已完成（旧实体仍引用旧五列，改造完成前不得迁移）；
--       执行账号可读 V$DATABASE、V$INSTANCE、DBA_* 依赖核查视图。
-- 执行前须由负责人书面核准的现场参数（逐项输入，不得省略）：
--       EXPECTED_CONNECT_IDENTIFIER（规范化 host:port/service，可带或不带前导 //）；
--       EXPECTED_DB_NAME、EXPECTED_INSTANCE_NAME、EXPECTED_SERVICE_NAME、
--       EXPECTED_CON_NAME、EXPECTED_SESSION_USER、EXPECTED_CURRENT_SCHEMA、
--       EXPECTED_TABLE_OWNER（对象属主，须等于当前 Schema）、
--       EXPECTED_DB_VERSION_PREFIX（仅 19 系列数字版本前缀，如 19 或 19.0.0.0.0）；
--       EXPECTED_CONFIG_ROWS_BEFORE（迁移前配置表总行数，须等于 1 + 旧配置行数）；
--       EXPECTED_OLD_CONFIG_ROWS（配置表旧任务行数，仅允许 0 或 1）；
--       EXPECTED_OLD_CUM_ROWS、EXPECTED_OLD_DAILY_ROWS、EXPECTED_OLD_DIM_CUM_ROWS、
--       EXPECTED_OLD_DIM_DAILY_ROWS、EXPECTED_OLD_HOURLY_ROWS（五张共享表旧任务行数）；
--       EXPECTED_WATERMARK_ROWS（水位表行数）；
--       APPROVED_WINDOW_ID（批准窗口标识，字母数字点下划线连字符，1-64 位）。
-- 确认标志（仅字面 YES 生效；条件性标志不需要时须输入 NA）：
--       始终必须 YES：CONFIRM_OLD_INSTANCE_STOPPED、CONFIRM_NO_CONCURRENT_WRITER、
--         CONFIRM_BACKUP_VERIFIED、CONFIRM_NEW_CODE_READY、
--         CONFIRM_WATERMARK_BACKUP_VERIFIED、CONFIRM_WATERMARK_DROP_AUTHORIZED；
--       EXPECTED_WATERMARK_ROWS > 0 时必须 YES：CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED；
--       EXPECTED_OLD_CONFIG_ROWS = 1 时必须 YES：
--         CONFIRM_OLD_CONFIG_BACKUP_VERIFIED、CONFIRM_OLD_CONFIG_DELETE_AUTHORIZED；
--       任一共享表 EXPECTED_OLD_*_ROWS > 0 时必须 YES：
--         CONFIRM_OLD_DATA_BACKUP_VERIFIED、CONFIRM_OLD_DATA_DELETE_AUTHORIZED。
-- 调用方式（执行前由负责人单独授权；凭据不在脚本内）：
--       1) 以经批准账号按批准端点连接 SQL*Plus，设置 SPOOL 记录日志；
--       2) 在 SQL*Plus 中执行：@<本文件路径>/PRODUCTION-MIGRATION.sql
--       3) 按提示逐项输入上述参数与确认标志；
--       4) 记录退出码：0=成功；2=OS 错误；3=SQL/PLSQL 错误。
--       注意：ACCEPT 仅接受单行字面输入，不得输入含未转义单引号、& 或换行的值；
--       所有参数均只在严格校验后使用，身份/计数参数不直接拼接为任意 SQL 文本。
-- 成功判定（全部满足）：独立新会话；退出码 0；日志无 ORA-/PLS-/SP2- 错误；
--       末尾唯一成功标识 MIGRATION_001_PROD_SUCCESS_MARKER 恰好出现一次；
--       或完整目标状态复核通过并输出 ALREADY_COMPLETE_VERIFIED_NOOP。
-- 失败语义：WHENEVER SQLERROR EXIT 3 ROLLBACK 与 WHENEVER OSERROR EXIT 2 ROLLBACK
--       仅终止并回滚未提交 DML；此前 DDL 已隐式提交无法回滚；SQL*Plus 客户端
--       SP2- 错误不触发 WHENEVER，必须检查日志；失败后停止，不得自动重跑。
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
ACCEPT EXPECTED_CONNECT_IDENTIFIER CHAR PROMPT 'EXPECTED_CONNECT_IDENTIFIER (normalized host:port/service): '
ACCEPT EXPECTED_DB_NAME CHAR PROMPT 'EXPECTED_DB_NAME: '
ACCEPT EXPECTED_INSTANCE_NAME CHAR PROMPT 'EXPECTED_INSTANCE_NAME: '
ACCEPT EXPECTED_SERVICE_NAME CHAR PROMPT 'EXPECTED_SERVICE_NAME: '
ACCEPT EXPECTED_CON_NAME CHAR PROMPT 'EXPECTED_CON_NAME: '
ACCEPT EXPECTED_SESSION_USER CHAR PROMPT 'EXPECTED_SESSION_USER: '
ACCEPT EXPECTED_CURRENT_SCHEMA CHAR PROMPT 'EXPECTED_CURRENT_SCHEMA: '
ACCEPT EXPECTED_TABLE_OWNER CHAR PROMPT 'EXPECTED_TABLE_OWNER: '
ACCEPT EXPECTED_DB_VERSION_PREFIX CHAR PROMPT 'EXPECTED_DB_VERSION_PREFIX (e.g. 19): '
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
  c_task CONSTANT VARCHAR2(64) := 'LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001';
  c_mat_ver CONSTANT VARCHAR2(64) := 'MIGRATION-001-PROD-R0-20261221';
  c_table CONSTANT VARCHAR2(128) := 'CDC_STATS_TASK_CONFIG';
  c_kafka CONSTANT VARCHAR2(256) := 'LARGE_SCREEN_KAFKA_STATS';
  c_old CONSTANT VARCHAR2(256) := 'LARGE_SCREEN_STATS';
  c_wm CONSTANT VARCHAR2(128) := 'CDC_STATS_WATERMARK';
  c_pk_name CONSTANT VARCHAR2(128) := 'PK_CDC_STATS_TASK_CONFIG';
  c_table_comment CONSTANT VARCHAR2(4000) :=
    '大屏统计任务配置表（启动时读取一次，修改后重启生效）';
  c_batch_comment CONSTANT VARCHAR2(4000) :=
    'Kafka 单次消费最大条数，有效范围 100～10000，默认 5000，为空或小于 100 时使用 100，大于 10000 时使用 10000，重启生效';
  c_flush_comment CONSTANT VARCHAR2(4000) :=
    '统计数据写入数据库间隔（秒），有效范围 10～3600，默认 60，为空或小于 10 时使用 60，大于 3600 时使用 3600，重启生效';
  c_initial_seq CONSTANT VARCHAR2(4000) :=
    'TASK_CODE,TASK_NAME,ENABLED,STARTUP_DELAY_MINUTES,SCHEDULE_INTERVAL_MINUTES,' ||
    'SAFETY_DELAY_MINUTES,BATCH_SIZE,MAX_BATCHES_PER_RUN,MAX_RUN_DURATION_SECONDS,' ||
    'CREATE_TIME,UPDATE_TIME,UPDATED_BY';
  c_wm_seq CONSTANT VARCHAR2(4000) :=
    'TASK_CODE,LOG_TYPE,LAST_LOG_ID,LAST_BATCH_ID,LAST_BATCH_TIME,TOTAL_PROCESSED,' ||
    'CREATE_TIME,UPDATE_TIME';

  TYPE t_str_map IS TABLE OF VARCHAR2(4000) INDEX BY VARCHAR2(4000);
  TYPE t_num_map IS TABLE OF NUMBER INDEX BY VARCHAR2(4000);
  TYPE t_str_list IS TABLE OF VARCHAR2(128) INDEX BY PLS_INTEGER;

  v_owner VARCHAR2(128);
  v_window VARCHAR2(256) := TRIM('&APPROVED_WINDOW_ID');
  v_exp_conn_raw VARCHAR2(256) := TRIM('&EXPECTED_CONNECT_IDENTIFIER');
  v_exp_conn VARCHAR2(256);
  v_exp_db VARCHAR2(128) := TRIM('&EXPECTED_DB_NAME');
  v_exp_inst VARCHAR2(128) := TRIM('&EXPECTED_INSTANCE_NAME');
  v_exp_svc VARCHAR2(256) := TRIM('&EXPECTED_SERVICE_NAME');
  v_exp_con VARCHAR2(128) := TRIM('&EXPECTED_CON_NAME');
  v_exp_user VARCHAR2(128) := TRIM('&EXPECTED_SESSION_USER');
  v_exp_schema VARCHAR2(128) := TRIM('&EXPECTED_CURRENT_SCHEMA');
  v_exp_owner VARCHAR2(128) := TRIM('&EXPECTED_TABLE_OWNER');
  v_exp_ver VARCHAR2(32) := TRIM('&EXPECTED_DB_VERSION_PREFIX');
  v_cfg_rows_before INTEGER;
  v_old_cfg_rows INTEGER;
  v_wm_rows INTEGER;
  v_total_old_shared INTEGER;
  v_old_tbl_rows t_num_map;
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

  v_connect_norm VARCHAR2(4000);
  v_seq VARCHAR2(32767);
  v_state VARCHAR2(64);
  v_cols t_str_map;
  v_pk_name VARCHAR2(128);
  v_index_name VARCHAR2(128);
  v_wm_pk_name VARCHAR2(128);
  v_wm_index_name VARCHAR2(128);
  v_n INTEGER;
  v_n2 INTEGER;
  v_rows INTEGER;
  v_rows2 INTEGER;
  v_bad INTEGER;
  v_expected_rows INTEGER;
  v_preserved t_str_map;

  v_shared_tables t_str_list;
  v_shared_before t_str_map;
  v_shared_after t_str_map;
  v_shared_cnt_before t_num_map;
  v_shared_cnt_after t_num_map;
  v_old_cnt_before t_num_map;
  v_old_cnt_after t_num_map;
  v_fp_before t_str_map;
  v_fp_after t_str_map;
  v_offset_before t_str_map;
  v_offset_after t_str_map;
  v_offset_cnt_before INTEGER;
  v_offset_cnt_after INTEGER;
  v_fp_offset_before VARCHAR2(4000);
  v_fp_offset_after VARCHAR2(4000);
  v_kafka_cfg_before t_str_map;
  v_kafka_cfg_after t_str_map;
  v_old_cfg_before t_str_map;
  v_old_cfg_after t_str_map;
  v_wm_cnt INTEGER;

  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[PROD-MIGRATION-001] ' || SUBSTR(p_msg, 1, 1500));
  END;

  PROCEDURE stage(p_name VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE('STAGE ' || TO_CHAR(SYSDATE, 'YYYY-MM-DD HH24:MI:SS') ||
                         ' ' || p_name);
  END;

  FUNCTION norm_conn(p_txt VARCHAR2) RETURN VARCHAR2;

  FUNCTION parse_count(p_label VARCHAR2, p_raw VARCHAR2) RETURN NUMBER IS
    v_n NUMBER;
  BEGIN
    IF p_raw IS NULL OR NOT REGEXP_LIKE(p_raw, '^[0-9]{1,9}$') THEN
      fail(p_label || ' 缺失或格式非法（仅允许 0-999999999 的十进制非负整数）');
    END IF;
    v_n := TO_NUMBER(p_raw);
    RETURN v_n;
  END;

  FUNCTION version_prefix_match(p_prefix VARCHAR2, p_actual VARCHAR2) RETURN BOOLEAN IS
  BEGIN
    IF p_prefix IS NULL OR p_actual IS NULL THEN
      RETURN FALSE;
    END IF;
    IF NOT REGEXP_LIKE(p_prefix, '^19(\.[0-9]{1,2}){0,4}$') THEN
      RETURN FALSE;
    END IF;
    IF p_actual = p_prefix THEN
      RETURN TRUE;
    END IF;
    RETURN SUBSTR(p_actual, 1, LENGTH(p_prefix) + 1) = p_prefix || '.';
  END;

  PROCEDURE validate_inputs IS
  BEGIN
    IF v_window IS NULL OR NOT REGEXP_LIKE(v_window, '^[A-Za-z0-9._-]{1,64}$') THEN
      fail('APPROVED_WINDOW_ID 缺失或格式非法（仅允许字母数字点下划线连字符，1-64）');
    END IF;
    IF v_exp_conn_raw IS NULL
       OR NOT REGEXP_LIKE(v_exp_conn_raw, '^[A-Za-z0-9._:/@-]{3,256}$') THEN
      fail('EXPECTED_CONNECT_IDENTIFIER 缺失或格式非法');
    END IF;
    v_exp_conn := norm_conn(v_exp_conn_raw);
    IF v_exp_conn IS NULL OR NOT REGEXP_LIKE(v_exp_conn, '^[A-Z0-9._:-]+/[A-Z0-9._-]+$') THEN
      fail('EXPECTED_CONNECT_IDENTIFIER 规范化后格式非法（需 host:port/service）');
    END IF;
    IF v_exp_db IS NULL OR NOT REGEXP_LIKE(v_exp_db, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_DB_NAME 缺失或格式非法');
    END IF;
    IF v_exp_inst IS NULL OR NOT REGEXP_LIKE(v_exp_inst, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_INSTANCE_NAME 缺失或格式非法');
    END IF;
    IF v_exp_svc IS NULL OR NOT REGEXP_LIKE(v_exp_svc, '^[A-Za-z][A-Za-z0-9._-]{0,255}$') THEN
      fail('EXPECTED_SERVICE_NAME 缺失或格式非法');
    END IF;
    IF v_exp_con IS NULL OR NOT REGEXP_LIKE(v_exp_con, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_CON_NAME 缺失或格式非法');
    END IF;
    IF v_exp_user IS NULL OR NOT REGEXP_LIKE(v_exp_user, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_SESSION_USER 缺失或格式非法');
    END IF;
    IF v_exp_schema IS NULL OR NOT REGEXP_LIKE(v_exp_schema, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_CURRENT_SCHEMA 缺失或格式非法');
    END IF;
    IF v_exp_owner IS NULL OR NOT REGEXP_LIKE(v_exp_owner, '^[A-Za-z][A-Za-z0-9_$#]{0,127}$') THEN
      fail('EXPECTED_TABLE_OWNER 缺失或格式非法');
    END IF;
    IF UPPER(v_exp_owner) <> UPPER(v_exp_schema) THEN
      fail('EXPECTED_TABLE_OWNER 必须等于 EXPECTED_CURRENT_SCHEMA');
    END IF;
    IF v_exp_ver IS NULL OR NOT REGEXP_LIKE(v_exp_ver, '^19(\.[0-9]{1,2}){0,4}$') THEN
      fail('EXPECTED_DB_VERSION_PREFIX 缺失或格式非法（仅 19 系列数字版本前缀）');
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
    IF v_conf_stopped <> 'YES' THEN
      fail('前提未确认: CONFIRM_OLD_INSTANCE_STOPPED 必须为 YES');
    END IF;
    IF v_conf_nowriter <> 'YES' THEN
      fail('前提未确认: CONFIRM_NO_CONCURRENT_WRITER 必须为 YES');
    END IF;
    IF v_conf_backup <> 'YES' THEN
      fail('前提未确认: CONFIRM_BACKUP_VERIFIED 必须为 YES');
    END IF;
    IF v_conf_newcode <> 'YES' THEN
      fail('前提未确认: CONFIRM_NEW_CODE_READY 必须为 YES（新代码改造完成前不得迁移）');
    END IF;
    IF v_conf_wm_backup <> 'YES' THEN
      fail('前提未确认: CONFIRM_WATERMARK_BACKUP_VERIFIED 必须为 YES');
    END IF;
    IF v_conf_wm_drop <> 'YES' THEN
      fail('前提未确认: CONFIRM_WATERMARK_DROP_AUTHORIZED 必须为 YES');
    END IF;
    IF v_wm_rows > 0 THEN
      IF v_conf_wm_data <> 'YES' THEN
        fail('水位表非空但未确认 CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED=YES');
      END IF;
    ELSIF v_conf_wm_data NOT IN ('YES', 'NA') THEN
      fail('CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED 须为 YES 或 NA');
    END IF;
    IF v_old_cfg_rows = 1 THEN
      IF v_conf_oc_backup <> 'YES' THEN
        fail('旧配置行存在但未确认 CONFIRM_OLD_CONFIG_BACKUP_VERIFIED=YES');
      END IF;
      IF v_conf_oc_delete <> 'YES' THEN
        fail('旧配置行存在但未确认 CONFIRM_OLD_CONFIG_DELETE_AUTHORIZED=YES');
      END IF;
    ELSE
      IF v_conf_oc_backup NOT IN ('YES', 'NA') OR v_conf_oc_delete NOT IN ('YES', 'NA') THEN
        fail('旧配置确认标志须为 YES 或 NA');
      END IF;
    END IF;
    IF v_total_old_shared > 0 THEN
      IF v_conf_od_backup <> 'YES' THEN
        fail('共享表旧任务行非零但未确认 CONFIRM_OLD_DATA_BACKUP_VERIFIED=YES');
      END IF;
      IF v_conf_od_delete <> 'YES' THEN
        fail('共享表旧任务行非零但未确认 CONFIRM_OLD_DATA_DELETE_AUTHORIZED=YES');
      END IF;
    ELSE
      IF v_conf_od_backup NOT IN ('YES', 'NA') OR v_conf_od_delete NOT IN ('YES', 'NA') THEN
        fail('旧数据确认标志须为 YES 或 NA');
      END IF;
    END IF;
  END;

  FUNCTION norm_conn(p_txt VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := UPPER(TRIM(p_txt));
  BEGIN
    IF v IS NULL THEN
      RETURN NULL;
    END IF;
    IF SUBSTR(v, 1, 2) = '//' THEN
      v := SUBSTR(v, 3);
    END IF;
    RETURN v;
  END;

  FUNCTION enc(p_txt VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_txt IS NULL THEN
      RETURN 'N';
    END IF;
    RETURN 'V' || TO_CHAR(LENGTH(p_txt)) || ':' || p_txt;
  END;

  FUNCTION trim_ws(p_txt VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000);
  BEGIN
    IF p_txt IS NULL THEN
      RETURN NULL;
    END IF;
    v := REPLACE(REPLACE(REPLACE(p_txt, CHR(10), ' '), CHR(13), ' '), CHR(9), ' ');
    RETURN TRIM(v);
  END;

  FUNCTION default_is(p_txt VARCHAR2, p_expected VARCHAR2) RETURN BOOLEAN IS
    v VARCHAR2(4000) := trim_ws(p_txt);
  BEGIN
    IF v IS NULL THEN
      RETURN FALSE;
    END IF;
    RETURN UPPER(v) = UPPER(TRIM(p_expected));
  END;

  -- 保留词法边界的 CHECK 条件比较，与既有离线核查/前序迁移脚本一致。
  FUNCTION canon_cond(p_txt VARCHAR2) RETURN VARCHAR2 IS
    v_txt VARCHAR2(32767) := p_txt;
    v_len INTEGER := NVL(LENGTH(p_txt), 0);
    v_i INTEGER := 1;
    v_ch VARCHAR2(1);
    v_two VARCHAR2(2);
    v_tok VARCHAR2(32767);
    v_out VARCHAR2(32767);
    PROCEDURE emit(p_type VARCHAR2, p_val VARCHAR2) IS
    BEGIN
      v_out := v_out || p_type || NVL(TO_CHAR(LENGTH(p_val)), '0') || ':' || p_val || ';';
    END;
  BEGIN
    IF p_txt IS NULL THEN
      fail('CHECK 条件为空，无法可靠识别');
    END IF;
    IF LENGTH(p_txt) >= 4000 THEN
      fail('CHECK 条件达到 4000 字符上限，可能被截断，无法可靠识别');
    END IF;
    WHILE v_i <= v_len LOOP
      v_ch := SUBSTR(v_txt, v_i, 1);
      IF v_ch IN (' ', CHR(9), CHR(10), CHR(13)) THEN
        v_i := v_i + 1;
      ELSIF v_ch = '''' THEN
        v_tok := NULL;
        v_i := v_i + 1;
        LOOP
          IF v_i > v_len THEN
            fail('CHECK 条件字符串字面量未闭合（截断或无法可靠识别）');
          END IF;
          v_ch := SUBSTR(v_txt, v_i, 1);
          IF v_ch = '''' THEN
            IF v_i < v_len AND SUBSTR(v_txt, v_i + 1, 1) = '''' THEN
              v_tok := v_tok || '''';
              v_i := v_i + 2;
            ELSE
              v_i := v_i + 1;
              EXIT;
            END IF;
          ELSE
            v_tok := v_tok || v_ch;
            v_i := v_i + 1;
          END IF;
        END LOOP;
        emit('S', v_tok);
      ELSIF v_ch = '"' THEN
        v_tok := NULL;
        v_i := v_i + 1;
        LOOP
          IF v_i > v_len THEN
            fail('CHECK 条件带引号标识符未闭合（截断或无法可靠识别）');
          END IF;
          v_ch := SUBSTR(v_txt, v_i, 1);
          IF v_ch = '"' THEN
            IF v_i < v_len AND SUBSTR(v_txt, v_i + 1, 1) = '"' THEN
              v_tok := v_tok || '"';
              v_i := v_i + 2;
            ELSE
              v_i := v_i + 1;
              EXIT;
            END IF;
          ELSE
            v_tok := v_tok || v_ch;
            v_i := v_i + 1;
          END IF;
        END LOOP;
        IF v_tok IS NULL THEN
          fail('CHECK 条件存在空的带引号标识符');
        END IF;
        emit('I', v_tok);
      ELSIF REGEXP_LIKE(v_ch, '[A-Za-z]') THEN
        v_tok := NULL;
        WHILE v_i <= v_len
          AND REGEXP_LIKE(SUBSTR(v_txt, v_i, 1), '[A-Za-z0-9_$#]') LOOP
          v_tok := v_tok || SUBSTR(v_txt, v_i, 1);
          v_i := v_i + 1;
        END LOOP;
        emit('I', UPPER(v_tok));
      ELSIF REGEXP_LIKE(v_ch, '[0-9]') THEN
        v_tok := NULL;
        WHILE v_i <= v_len AND REGEXP_LIKE(SUBSTR(v_txt, v_i, 1), '[0-9]') LOOP
          v_tok := v_tok || SUBSTR(v_txt, v_i, 1);
          v_i := v_i + 1;
        END LOOP;
        IF v_i < v_len AND SUBSTR(v_txt, v_i, 1) = '.'
           AND REGEXP_LIKE(SUBSTR(v_txt, v_i + 1, 1), '[0-9]') THEN
          v_tok := v_tok || '.';
          v_i := v_i + 1;
          WHILE v_i <= v_len AND REGEXP_LIKE(SUBSTR(v_txt, v_i, 1), '[0-9]') LOOP
            v_tok := v_tok || SUBSTR(v_txt, v_i, 1);
            v_i := v_i + 1;
          END LOOP;
        END IF;
        emit('N', v_tok);
      ELSIF v_ch IN ('<', '>', '!') THEN
        v_two := SUBSTR(v_txt, v_i, 2);
        IF v_two IN ('<=', '>=', '<>', '!=') THEN
          IF v_two = '!=' THEN
            v_two := '<>';
          END IF;
          emit('O', v_two);
          v_i := v_i + 2;
        ELSIF v_ch = '!' THEN
          fail('CHECK 条件包含无法识别的操作符 !');
        ELSE
          emit('O', v_ch);
          v_i := v_i + 1;
        END IF;
      ELSIF v_ch IN ('(', ')', ',', '=', '+', '-', '*', '/', '.') THEN
        emit('O', v_ch);
        v_i := v_i + 1;
      ELSIF v_ch = '|' AND v_i < v_len AND SUBSTR(v_txt, v_i + 1, 1) = '|' THEN
        emit('O', '||');
        v_i := v_i + 2;
      ELSE
        fail('CHECK 条件包含无法识别字符: ' || v_ch);
      END IF;
    END LOOP;
    IF v_out IS NULL THEN
      fail('CHECK 条件为空，无法可靠识别');
    END IF;
    RETURN v_out;
  END;

  PROCEDURE verify_identity(p_phase VARCHAR2) IS
    v_cid VARCHAR2(4000) := '&_CONNECT_IDENTIFIER';
    v_dbn VARCHAR2(128);
    v_dbn_ctx VARCHAR2(128);
    v_mode VARCHAR2(128);
    v_role VARCHAR2(128);
    v_inst VARCHAR2(128);
    v_inst_ctx VARCHAR2(128);
    v_ver VARCHAR2(128);
    v_st VARCHAR2(64);
    v_svc VARCHAR2(256);
    v_con_s VARCHAR2(256);
    v_usr VARCHAR2(256);
    v_sch VARCHAR2(256);
    v_obj_any INTEGER;
    v_obj_tab INTEGER;
  BEGIN
    v_connect_norm := norm_conn(v_cid);
    IF v_connect_norm IS NULL OR v_connect_norm <> v_exp_conn THEN
      fail(p_phase || ' 连接标识与批准参数不符: _CONNECT_IDENTIFIER=' ||
           NVL(v_cid, '<NULL>') || ' expected=' || v_exp_conn);
    END IF;
    SELECT name, open_mode, database_role
      INTO v_dbn, v_mode, v_role
      FROM v$database;
    SELECT instance_name, version, status
      INTO v_inst, v_ver, v_st
      FROM v$instance;
    v_dbn_ctx := SYS_CONTEXT('USERENV', 'DB_NAME');
    v_inst_ctx := SYS_CONTEXT('USERENV', 'INSTANCE_NAME');
    v_svc := SYS_CONTEXT('USERENV', 'SERVICE_NAME');
    v_con_s := SYS_CONTEXT('USERENV', 'CON_NAME');
    v_usr := SYS_CONTEXT('USERENV', 'SESSION_USER');
    v_sch := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');
    IF v_dbn IS NULL OR v_dbn_ctx IS NULL
       OR UPPER(v_dbn) <> UPPER(v_exp_db) OR UPPER(v_dbn_ctx) <> UPPER(v_exp_db) THEN
      fail(p_phase || ' DB_NAME 与批准参数不符: v$database=' || NVL(v_dbn, '<NULL>') ||
           ', USERENV=' || NVL(v_dbn_ctx, '<NULL>') || ', expected=' || v_exp_db);
    END IF;
    IF v_inst IS NULL OR v_inst_ctx IS NULL
       OR UPPER(v_inst) <> UPPER(v_exp_inst) OR UPPER(v_inst_ctx) <> UPPER(v_exp_inst) THEN
      fail(p_phase || ' 实例名与批准参数不符: v$instance=' || NVL(v_inst, '<NULL>') ||
           ', USERENV=' || NVL(v_inst_ctx, '<NULL>') || ', expected=' || v_exp_inst);
    END IF;
    IF v_svc IS NULL OR UPPER(v_svc) <> UPPER(v_exp_svc) THEN
      fail(p_phase || ' SERVICE_NAME 与批准参数不符: ' || NVL(v_svc, '<NULL>') ||
           ' expected=' || v_exp_svc);
    END IF;
    IF v_con_s IS NULL OR UPPER(v_con_s) <> UPPER(v_exp_con) THEN
      fail(p_phase || ' CON_NAME 与批准参数不符: ' || NVL(v_con_s, '<NULL>') ||
           ' expected=' || v_exp_con);
    END IF;
    IF v_usr IS NULL OR v_sch IS NULL
       OR UPPER(v_usr) <> UPPER(v_exp_user) OR UPPER(v_sch) <> UPPER(v_exp_schema) THEN
      fail(p_phase || ' 会话用户或当前 Schema 与批准参数不符: user=' || NVL(v_usr, '<NULL>') ||
           ', schema=' || NVL(v_sch, '<NULL>'));
    END IF;
    IF v_mode IS NULL OR v_mode <> 'READ WRITE' THEN
      fail(p_phase || ' 数据库非 READ WRITE: ' || NVL(v_mode, '<NULL>'));
    END IF;
    IF v_role IS NULL OR v_role <> 'PRIMARY' THEN
      fail(p_phase || ' 数据库角色非 PRIMARY: ' || NVL(v_role, '<NULL>'));
    END IF;
    IF v_st IS NULL OR v_st <> 'OPEN' THEN
      fail(p_phase || ' 实例状态非 OPEN: ' || NVL(v_st, '<NULL>'));
    END IF;
    IF v_ver IS NULL OR NOT REGEXP_LIKE(v_ver, '^19(\.[0-9]+){0,4}$')
       OR NOT version_prefix_match(v_exp_ver, v_ver) THEN
      fail(p_phase || ' 数据库版本与批准参数不符: actual=' || NVL(v_ver, '<NULL>') ||
           ' expected_prefix=' || v_exp_ver);
    END IF;
    SELECT COUNT(*) INTO v_obj_any
      FROM all_objects
     WHERE owner = v_owner AND object_name = c_table;
    IF v_obj_any <> 1 THEN
      fail(p_phase || ' 目标同名对象数量异常: ' || v_obj_any);
    END IF;
    SELECT COUNT(*) INTO v_obj_tab
      FROM all_objects
     WHERE owner = v_owner AND object_name = c_table
       AND object_type = 'TABLE' AND status = 'VALID';
    IF v_obj_tab <> 1 THEN
      fail(p_phase || ' 目标表不存在、非 VALID 或对象类型冲突');
    END IF;
    DBMS_OUTPUT.PUT_LINE('IDENTITY_OK phase=' || p_phase || ' connect=' || v_cid ||
                         ' db=' || v_dbn || ' instance=' || v_inst ||
                         ' service=' || v_svc || ' con=' || v_con_s ||
                         ' user=' || v_usr || ' schema=' || v_sch ||
                         ' owner=' || v_owner || ' version=' || v_ver);
  END;

  PROCEDURE assert_table_valid(p_owner VARCHAR2, p_table VARCHAR2) IS
    v_obj_any INTEGER;
    v_obj_tab INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_obj_any
      FROM all_objects WHERE owner = p_owner AND object_name = p_table;
    IF v_obj_any <> 1 THEN
      fail('对象同名冲突或缺失: ' || p_table || ' count=' || v_obj_any);
    END IF;
    SELECT COUNT(*) INTO v_obj_tab
      FROM all_objects
     WHERE owner = p_owner AND object_name = p_table
       AND object_type = 'TABLE' AND status = 'VALID';
    IF v_obj_tab <> 1 THEN
      fail('对象不是 VALID TABLE: ' || p_table);
    END IF;
  END;

  PROCEDURE assert_hidden_zero(p_owner VARCHAR2, p_table VARCHAR2) IS
    v_h INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_h
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table AND hidden_column = 'YES';
    IF v_h <> 0 THEN
      fail('表存在隐藏/未使用列残留: ' || p_table || ' count=' || v_h);
    END IF;
  END;

  FUNCTION any_col_count(p_owner VARCHAR2, p_table VARCHAR2, p_col VARCHAR2) RETURN INTEGER IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table
       AND UPPER(column_name) = UPPER(p_col);
    RETURN v_c;
  END;

  PROCEDURE check_col_def(
    p_owner VARCHAR2, p_table VARCHAR2, p_col VARCHAR2, p_type VARCHAR2,
    p_len NUMBER, p_prec NUMBER, p_scale NUMBER, p_nullable VARCHAR2,
    p_default VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_type VARCHAR2(128);
    v_len NUMBER;
    v_prec NUMBER;
    v_scale NUMBER;
    v_null VARCHAR2(4);
    v_def VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table
       AND hidden_column = 'NO' AND column_name = p_col;
    IF v_cnt <> 1 THEN
      fail('列不存在或数量异常: ' || p_table || '.' || p_col || ' count=' || v_cnt);
    END IF;
    SELECT data_type, data_length, data_precision, data_scale, nullable, data_default
      INTO v_type, v_len, v_prec, v_scale, v_null, v_def
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table
       AND hidden_column = 'NO' AND column_name = p_col;
    IF v_type IS NULL OR v_type <> p_type THEN
      fail('列类型不符: ' || p_table || '.' || p_col || ' actual=' || NVL(v_type, '<NULL>'));
    END IF;
    IF p_type IN ('VARCHAR2', 'CHAR', 'NVARCHAR2', 'NCHAR') THEN
      IF p_len IS NOT NULL AND (v_len IS NULL OR v_len <> p_len) THEN
        fail('列长度不符: ' || p_table || '.' || p_col || ' actual=' ||
             NVL(TO_CHAR(v_len), '<NULL>') || ' expected=' || p_len);
      END IF;
    ELSIF p_type = 'NUMBER' THEN
      IF p_prec IS NOT NULL AND (v_prec IS NULL OR v_prec <> p_prec) THEN
        fail('列精度不符: ' || p_table || '.' || p_col || ' actual=' ||
             NVL(TO_CHAR(v_prec), '<NULL>') || ' expected=' || p_prec);
      END IF;
      IF p_scale IS NOT NULL AND (v_scale IS NULL OR v_scale <> p_scale) THEN
        fail('列小数位不符: ' || p_table || '.' || p_col || ' actual=' ||
             NVL(TO_CHAR(v_scale), '<NULL>') || ' expected=' || p_scale);
      END IF;
    END IF;
    IF v_null IS NULL OR v_null <> p_nullable THEN
      fail('列可空性不符: ' || p_table || '.' || p_col || ' actual=' ||
           NVL(v_null, '<NULL>') || ' expected=' || p_nullable);
    END IF;
    IF p_default IS NULL THEN
      IF v_def IS NOT NULL THEN
        fail('列默认值应为空但存在: ' || p_table || '.' || p_col || ' actual=' || v_def);
      END IF;
    ELSE
      IF NOT default_is(v_def, p_default) THEN
        fail('列默认值不符: ' || p_table || '.' || p_col || ' actual=' ||
             NVL(trim_ws(v_def), '<NULL>') || ' expected=' || p_default);
      END IF;
    END IF;
  END;

  PROCEDURE check_col_comment(
    p_owner VARCHAR2, p_table VARCHAR2, p_col VARCHAR2, p_comment VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_c VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_col_comments
     WHERE owner = p_owner AND table_name = p_table AND column_name = p_col;
    IF v_cnt <> 1 THEN
      fail('列注释记录数量异常: ' || p_table || '.' || p_col || ' count=' || v_cnt);
    END IF;
    SELECT comments INTO v_c
      FROM all_col_comments
     WHERE owner = p_owner AND table_name = p_table AND column_name = p_col;
    IF v_c IS NULL OR v_c <> p_comment THEN
      fail('列注释不符: ' || p_table || '.' || p_col || ' actual=' ||
           NVL(v_c, '<NULL>'));
    END IF;
  END;

  PROCEDURE check_table_comment(
    p_owner VARCHAR2, p_table VARCHAR2, p_comment VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_c VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_tab_comments WHERE owner = p_owner AND table_name = p_table;
    IF v_cnt <> 1 THEN
      fail('表注释记录数量异常: ' || p_table || ' count=' || v_cnt);
    END IF;
    SELECT comments INTO v_c
      FROM all_tab_comments WHERE owner = p_owner AND table_name = p_table;
    IF v_c IS NULL OR v_c <> p_comment THEN
      fail('表注释不符: ' || p_table || ' actual=' || NVL(v_c, '<NULL>'));
    END IF;
  END;

  FUNCTION constraint_count(p_owner VARCHAR2, p_table VARCHAR2) RETURN INTEGER IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c
      FROM all_constraints WHERE owner = p_owner AND table_name = p_table;
    RETURN v_c;
  END;

  PROCEDURE assert_constraint_count(
    p_owner VARCHAR2, p_table VARCHAR2, p_expected INTEGER
  ) IS
    v_c INTEGER;
  BEGIN
    v_c := constraint_count(p_owner, p_table);
    IF v_c <> p_expected THEN
      fail('约束总数不符: ' || p_table || ' actual=' || v_c || ' expected=' || p_expected);
    END IF;
  END;

  PROCEDURE assert_constraint_absent_by_name(
    p_owner VARCHAR2, p_table VARCHAR2, p_name VARCHAR2
  ) IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c
      FROM all_constraints
     WHERE owner = p_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_c <> 0 THEN
      fail('预期不存在的约束仍存在: ' || p_table || '.' || p_name);
    END IF;
  END;

  PROCEDURE check_named_check(
    p_owner VARCHAR2, p_table VARCHAR2, p_name VARCHAR2,
    p_cond VARCHAR2, p_col VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_type VARCHAR2(2);
    v_status VARCHAR2(16);
    v_val VARCHAR2(16);
    v_gen VARCHAR2(30);
    v_cond VARCHAR2(4000);
    v_cols VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_constraints
     WHERE owner = p_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_cnt <> 1 THEN
      fail('命名 CHECK 约束缺失或重复: ' || p_name || ' count=' || v_cnt);
    END IF;
    SELECT constraint_type, status, validated, generated, search_condition_vc
      INTO v_type, v_status, v_val, v_gen, v_cond
      FROM all_constraints
     WHERE owner = p_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_type <> 'C' OR v_status <> 'ENABLED' OR v_val <> 'VALIDATED'
       OR v_gen <> 'USER NAME' THEN
      fail('命名 CHECK 约束属性不符: ' || p_name || ' type=' || v_type ||
           ' status=' || NVL(v_status, '<NULL>') || ' validated=' || NVL(v_val, '<NULL>') ||
           ' generated=' || NVL(v_gen, '<NULL>'));
    END IF;
    IF v_cond IS NULL OR canon_cond(v_cond) <> canon_cond(p_cond) THEN
      fail('命名 CHECK 约束条件不符: ' || p_name || ' cond=' || NVL(v_cond, '<NULL>'));
    END IF;
    SELECT NVL(LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_name), '~')
      INTO v_cols
      FROM all_cons_columns
     WHERE owner = p_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_cols <> p_col OR p_name IS NULL THEN
      fail('命名 CHECK 约束引用列不符: ' || p_name || ' cols=' || v_cols || ' expected=' || p_col);
    END IF;
  END;

  PROCEDURE check_pk_def(
    p_owner VARCHAR2, p_table VARCHAR2, p_cols_csv VARCHAR2,
    p_expected_name VARCHAR2, p_name OUT VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_type VARCHAR2(2);
    v_status VARCHAR2(16);
    v_val VARCHAR2(16);
    v_gen VARCHAR2(30);
    v_cols VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_constraints
     WHERE owner = p_owner AND table_name = p_table AND constraint_type = 'P';
    IF v_cnt <> 1 THEN
      fail('主键约束数量异常: ' || p_table || ' count=' || v_cnt);
    END IF;
    SELECT constraint_name, constraint_type, status, validated, generated
      INTO p_name, v_type, v_status, v_val, v_gen
      FROM all_constraints
     WHERE owner = p_owner AND table_name = p_table AND constraint_type = 'P';
    IF v_status <> 'ENABLED' OR v_val <> 'VALIDATED' OR v_gen <> 'USER NAME' THEN
      fail('主键约束属性不符: ' || p_table || ' status=' || NVL(v_status, '<NULL>') ||
           ' validated=' || NVL(v_val, '<NULL>') || ' generated=' || NVL(v_gen, '<NULL>'));
    END IF;
    IF p_expected_name IS NOT NULL AND p_name <> p_expected_name THEN
      fail('主键约束名不符: ' || p_table || ' actual=' || p_name ||
           ' expected=' || p_expected_name);
    END IF;
    SELECT NVL(LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY position), '~')
      INTO v_cols
      FROM all_cons_columns
     WHERE owner = p_owner AND table_name = p_table AND constraint_name = p_name;
    IF v_cols <> p_cols_csv THEN
      fail('主键列不符: ' || p_table || ' actual=' || v_cols || ' expected=' || p_cols_csv);
    END IF;
  END;

  PROCEDURE check_sys_nn(p_owner VARCHAR2, p_table VARCHAR2, p_col VARCHAR2) IS
    v_cnt INTEGER;
    v_name VARCHAR2(128);
    v_status VARCHAR2(16);
    v_val VARCHAR2(16);
    v_cond VARCHAR2(4000);
    v_cols INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_constraints con
     WHERE con.owner = p_owner AND con.table_name = p_table
       AND con.constraint_type = 'C' AND con.generated = 'GENERATED NAME'
       AND EXISTS (
         SELECT 1 FROM all_cons_columns cc
          WHERE cc.owner = con.owner AND cc.table_name = con.table_name
            AND cc.constraint_name = con.constraint_name
            AND cc.column_name = p_col);
    IF v_cnt <> 1 THEN
      fail('系统 NOT NULL 约束数量异常: ' || p_table || '.' || p_col || ' count=' || v_cnt);
    END IF;
    SELECT con.constraint_name, con.status, con.validated, con.search_condition_vc
      INTO v_name, v_status, v_val, v_cond
      FROM all_constraints con
     WHERE con.owner = p_owner AND con.table_name = p_table
       AND con.constraint_type = 'C' AND con.generated = 'GENERATED NAME'
       AND EXISTS (
         SELECT 1 FROM all_cons_columns cc
          WHERE cc.owner = con.owner AND cc.table_name = con.table_name
            AND cc.constraint_name = con.constraint_name
            AND cc.column_name = p_col);
    IF v_status <> 'ENABLED' OR v_val <> 'VALIDATED' THEN
      fail('系统 NOT NULL 约束未启用或未验证: ' || p_table || '.' || p_col);
    END IF;
    IF v_cond IS NULL OR canon_cond(v_cond) <> canon_cond('"' || p_col || '" IS NOT NULL') THEN
      fail('系统 NOT NULL 约束条件不符: ' || p_table || '.' || p_col || ' cond=' || NVL(v_cond, '<NULL>'));
    END IF;
    SELECT COUNT(*) INTO v_cols
      FROM all_cons_columns
     WHERE owner = p_owner AND table_name = p_table AND constraint_name = v_name;
    IF v_cols <> 1 THEN
      fail('系统 NOT NULL 约束列数异常: ' || p_table || '.' || p_col);
    END IF;
  END;

  PROCEDURE assert_no_sys_nn(p_owner VARCHAR2, p_table VARCHAR2, p_col VARCHAR2) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO v_cnt
      FROM all_constraints con
     WHERE con.owner = p_owner AND con.table_name = p_table
       AND con.constraint_type = 'C' AND con.generated = 'GENERATED NAME'
       AND EXISTS (
         SELECT 1 FROM all_cons_columns cc
          WHERE cc.owner = con.owner AND cc.table_name = con.table_name
            AND cc.constraint_name = con.constraint_name
            AND cc.column_name = p_col);
    IF v_cnt <> 0 THEN
      fail('列不应存在系统 NOT NULL 约束: ' || p_table || '.' || p_col);
    END IF;
  END;

  PROCEDURE check_triggers_absent_db(p_owner VARCHAR2, p_table VARCHAR2) IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c
      FROM dba_triggers
     WHERE table_owner = p_owner AND table_name = p_table;
    IF v_c <> 0 THEN
      fail('表存在触发器，需人工核查: ' || p_table || ' count=' || v_c);
    END IF;
    SELECT COUNT(*) INTO v_c
      FROM all_triggers
     WHERE table_owner = p_owner AND table_name = p_table;
    IF v_c <> 0 THEN
      fail('表存在可见触发器: ' || p_table || ' count=' || v_c);
    END IF;
  END;

  PROCEDURE check_single_pk_index(
    p_owner VARCHAR2, p_table VARCHAR2, p_cols_csv VARCHAR2,
    p_expected_name VARCHAR2, p_name OUT VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_uniq VARCHAR2(16);
    v_type VARCHAR2(32);
    v_status VARCHAR2(16);
    v_cols VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_indexes WHERE table_owner = p_owner AND table_name = p_table;
    IF v_cnt <> 1 THEN
      fail('表索引数量异常（预期仅主键唯一索引其一）: ' || p_table || ' count=' || v_cnt);
    END IF;
    SELECT index_name, uniqueness, index_type, status
      INTO p_name, v_uniq, v_type, v_status
      FROM all_indexes WHERE table_owner = p_owner AND table_name = p_table;
    IF v_uniq <> 'UNIQUE' OR v_type <> 'NORMAL' OR v_status <> 'VALID' THEN
      fail('主键索引属性不符: ' || p_table || ' uniqueness=' || v_uniq ||
           ' type=' || v_type || ' status=' || v_status);
    END IF;
    IF p_expected_name IS NOT NULL AND p_name <> p_expected_name THEN
      fail('主键索引名不符: ' || p_table || ' actual=' || p_name ||
           ' expected=' || p_expected_name);
    END IF;
    SELECT NVL(LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_position), '~')
      INTO v_cols
      FROM all_ind_columns
     WHERE index_owner = p_owner AND index_name = p_name;
    IF v_cols <> p_cols_csv THEN
      fail('主键索引列不符: ' || p_table || ' actual=' || v_cols || ' expected=' || p_cols_csv);
    END IF;
  END;

  PROCEDURE verify_config_initial_shape(p_owner VARCHAR2) IS
    v_seq_v VARCHAR2(4000);
    v_cnt INTEGER;
    v_pk VARCHAR2(128);
    v_idx VARCHAR2(128);
  BEGIN
    assert_table_valid(p_owner, c_table);
    assert_hidden_zero(p_owner, c_table);
    SELECT LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_id)
      INTO v_seq_v
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = c_table AND hidden_column = 'NO';
    IF v_seq_v <> c_initial_seq THEN
      fail('初始列集合/顺序与基线不符: actual=' || v_seq_v);
    END IF;
    check_col_def(p_owner, c_table, 'TASK_CODE', 'VARCHAR2', 64, NULL, NULL, 'N', NULL);
    check_col_def(p_owner, c_table, 'TASK_NAME', 'VARCHAR2', 128, NULL, NULL, 'N', NULL);
    check_col_def(p_owner, c_table, 'ENABLED', 'NUMBER', NULL, 1, 0, 'N', '1');
    check_col_def(p_owner, c_table, 'STARTUP_DELAY_MINUTES', 'NUMBER', NULL, 6, 0, 'N', '10');
    check_col_def(p_owner, c_table, 'SCHEDULE_INTERVAL_MINUTES', 'NUMBER', NULL, 6, 0, 'N', '60');
    check_col_def(p_owner, c_table, 'SAFETY_DELAY_MINUTES', 'NUMBER', NULL, 6, 0, 'N', '30');
    check_col_def(p_owner, c_table, 'BATCH_SIZE', 'NUMBER', NULL, 10, 0, 'N', '200000');
    check_col_def(p_owner, c_table, 'MAX_BATCHES_PER_RUN', 'NUMBER', NULL, 6, 0, 'N', '10');
    check_col_def(p_owner, c_table, 'MAX_RUN_DURATION_SECONDS', 'NUMBER', NULL, 10, 0, 'N', '180');
    check_col_def(p_owner, c_table, 'CREATE_TIME', 'DATE', NULL, NULL, NULL, 'N', 'SYSDATE');
    check_col_def(p_owner, c_table, 'UPDATE_TIME', 'DATE', NULL, NULL, NULL, 'N', 'SYSDATE');
    check_col_def(p_owner, c_table, 'UPDATED_BY', 'VARCHAR2', 64, NULL, NULL, 'Y', NULL);

    check_col_comment(p_owner, c_table, 'TASK_CODE', '任务代码，主键');
    check_col_comment(p_owner, c_table, 'TASK_NAME', '任务中文名称');
    check_col_comment(p_owner, c_table, 'ENABLED', '启用标识：0=禁用 1=启用');
    check_col_comment(p_owner, c_table, 'STARTUP_DELAY_MINUTES', '应用启动后首次执行延迟（分钟）');
    check_col_comment(p_owner, c_table, 'SCHEDULE_INTERVAL_MINUTES', '两次执行的固定间隔（分钟）');
    check_col_comment(p_owner, c_table, 'SAFETY_DELAY_MINUTES',
      '数据安全延迟（分钟），本轮不处理生成时间位于最近N分钟内的雪花ID');
    check_col_comment(p_owner, c_table, 'BATCH_SIZE', '每张日志表单批最大处理条数');
    check_col_comment(p_owner, c_table, 'MAX_BATCHES_PER_RUN', '单轮最多执行批数（每张日志表各自上限）');
    check_col_comment(p_owner, c_table, 'MAX_RUN_DURATION_SECONDS', '单轮最长执行时间（秒），整轮共享');
    check_col_comment(p_owner, c_table, 'CREATE_TIME', '记录创建时间');
    check_col_comment(p_owner, c_table, 'UPDATE_TIME', '记录最后更新时间');
    check_col_comment(p_owner, c_table, 'UPDATED_BY', '修改人标识');
    check_table_comment(p_owner, c_table, c_table_comment);

    IF any_col_count(p_owner, c_table, 'BATCH_SIZE_NEW') <> 0 THEN
      fail('临时列 BATCH_SIZE_NEW 已存在，存在残留/部分完成状态');
    END IF;
    IF any_col_count(p_owner, c_table, 'FLUSH_INTERVAL_SECONDS') <> 0 THEN
      fail('新列 FLUSH_INTERVAL_SECONDS 已存在，目标状态不符');
    END IF;

    assert_constraint_count(p_owner, c_table, 19);
    check_pk_def(p_owner, c_table, 'TASK_CODE', c_pk_name, v_pk);
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCH',
      'BATCH_SIZE BETWEEN 1000 AND 1000000', 'BATCH_SIZE');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCHES',
      'MAX_BATCHES_PER_RUN BETWEEN 1 AND 100', 'MAX_BATCHES_PER_RUN');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_DELAY',
      'SAFETY_DELAY_MINUTES BETWEEN 1 AND 1440', 'SAFETY_DELAY_MINUTES');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_DURATION',
      'MAX_RUN_DURATION_SECONDS BETWEEN 10 AND 3600', 'MAX_RUN_DURATION_SECONDS');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_ENABLED',
      'ENABLED IN (0, 1)', 'ENABLED');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_INTERVAL',
      'SCHEDULE_INTERVAL_MINUTES BETWEEN 1 AND 1440', 'SCHEDULE_INTERVAL_MINUTES');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_START_DELAY',
      'STARTUP_DELAY_MINUTES BETWEEN 0 AND 1440', 'STARTUP_DELAY_MINUTES');
    check_sys_nn(p_owner, c_table, 'TASK_CODE');
    check_sys_nn(p_owner, c_table, 'TASK_NAME');
    check_sys_nn(p_owner, c_table, 'ENABLED');
    check_sys_nn(p_owner, c_table, 'STARTUP_DELAY_MINUTES');
    check_sys_nn(p_owner, c_table, 'SCHEDULE_INTERVAL_MINUTES');
    check_sys_nn(p_owner, c_table, 'SAFETY_DELAY_MINUTES');
    check_sys_nn(p_owner, c_table, 'BATCH_SIZE');
    check_sys_nn(p_owner, c_table, 'MAX_BATCHES_PER_RUN');
    check_sys_nn(p_owner, c_table, 'MAX_RUN_DURATION_SECONDS');
    check_sys_nn(p_owner, c_table, 'CREATE_TIME');
    check_sys_nn(p_owner, c_table, 'UPDATE_TIME');
    assert_no_sys_nn(p_owner, c_table, 'UPDATED_BY');

    FOR r IN (
      SELECT constraint_name, constraint_type, generated
        FROM all_constraints
       WHERE owner = p_owner AND table_name = c_table
    ) LOOP
      IF r.constraint_type = 'P' THEN
        IF r.constraint_name <> c_pk_name THEN
          fail('出现非预期主键约束: ' || r.constraint_name);
        END IF;
      ELSIF r.generated = 'USER NAME' THEN
        IF r.constraint_name NOT IN (
          'CK_CDC_STATS_CFG_BATCH', 'CK_CDC_STATS_CFG_BATCHES',
          'CK_CDC_STATS_CFG_DELAY', 'CK_CDC_STATS_CFG_DURATION',
          'CK_CDC_STATS_CFG_ENABLED', 'CK_CDC_STATS_CFG_INTERVAL',
          'CK_CDC_STATS_CFG_START_DELAY') THEN
          fail('出现非预期命名约束: ' || r.constraint_name);
        END IF;
      ELSE
        IF r.generated <> 'GENERATED NAME' THEN
          fail('出现非预期生成方式约束: ' || r.constraint_name);
        END IF;
        SELECT COUNT(*) INTO v_cnt
          FROM all_cons_columns cc
         WHERE cc.owner = p_owner AND cc.table_name = c_table
           AND cc.constraint_name = r.constraint_name
           AND cc.column_name IN (
             'TASK_CODE', 'TASK_NAME', 'ENABLED', 'STARTUP_DELAY_MINUTES',
             'SCHEDULE_INTERVAL_MINUTES', 'SAFETY_DELAY_MINUTES', 'BATCH_SIZE',
             'MAX_BATCHES_PER_RUN', 'MAX_RUN_DURATION_SECONDS', 'CREATE_TIME',
             'UPDATE_TIME');
        IF v_cnt <> 1 THEN
          fail('出现非预期系统约束: ' || r.constraint_name);
        END IF;
      END IF;
    END LOOP;

    check_single_pk_index(p_owner, c_table, 'TASK_CODE', c_pk_name, v_idx);
    check_triggers_absent_db(p_owner, c_table);
    DBMS_OUTPUT.PUT_LINE('CONFIG_SHAPE_OK state=INITIAL cols=12 constraints=19');
  END;

  PROCEDURE verify_config_final_shape(
    p_owner VARCHAR2, p_expected_pk VARCHAR2, p_expected_idx VARCHAR2
  ) IS
    v_seq_v VARCHAR2(4000);
    v_map t_str_map;
    v_cnt INTEGER;
    v_pk VARCHAR2(128);
    v_idx VARCHAR2(128);
  BEGIN
    assert_table_valid(p_owner, c_table);
    assert_hidden_zero(p_owner, c_table);
    v_map.DELETE;
    FOR r IN (
      SELECT column_name
        FROM all_tab_cols
       WHERE owner = p_owner AND table_name = c_table AND hidden_column = 'NO'
    ) LOOP
      v_map(r.column_name) := r.column_name;
    END LOOP;
    IF v_map.COUNT <> 8 THEN
      fail('最终列数不符: ' || v_map.COUNT);
    END IF;
    FOR r IN (
      SELECT column_value
        FROM TABLE(sys.odcivarchar2list(
          'TASK_CODE', 'TASK_NAME', 'ENABLED', 'BATCH_SIZE',
          'FLUSH_INTERVAL_SECONDS', 'CREATE_TIME', 'UPDATE_TIME', 'UPDATED_BY'))
    ) LOOP
      IF NOT v_map.EXISTS(r.column_value) THEN
        fail('最终缺少列: ' || r.column_value);
      END IF;
    END LOOP;

    check_col_def(p_owner, c_table, 'TASK_CODE', 'VARCHAR2', 64, NULL, NULL, 'N', NULL);
    check_col_def(p_owner, c_table, 'TASK_NAME', 'VARCHAR2', 128, NULL, NULL, 'N', NULL);
    check_col_def(p_owner, c_table, 'ENABLED', 'NUMBER', NULL, 1, 0, 'N', '1');
    check_col_def(p_owner, c_table, 'BATCH_SIZE', 'NUMBER', NULL, 9, 0, 'Y', '5000');
    check_col_def(p_owner, c_table, 'FLUSH_INTERVAL_SECONDS', 'NUMBER', NULL, 9, 0, 'Y', '60');
    check_col_def(p_owner, c_table, 'CREATE_TIME', 'DATE', NULL, NULL, NULL, 'N', 'SYSDATE');
    check_col_def(p_owner, c_table, 'UPDATE_TIME', 'DATE', NULL, NULL, NULL, 'N', 'SYSDATE');
    check_col_def(p_owner, c_table, 'UPDATED_BY', 'VARCHAR2', 64, NULL, NULL, 'Y', NULL);

    check_col_comment(p_owner, c_table, 'TASK_CODE', '任务代码，主键');
    check_col_comment(p_owner, c_table, 'TASK_NAME', '任务中文名称');
    check_col_comment(p_owner, c_table, 'ENABLED', '启用标识：0=禁用 1=启用');
    check_col_comment(p_owner, c_table, 'BATCH_SIZE', c_batch_comment);
    check_col_comment(p_owner, c_table, 'FLUSH_INTERVAL_SECONDS', c_flush_comment);
    check_col_comment(p_owner, c_table, 'CREATE_TIME', '记录创建时间');
    check_col_comment(p_owner, c_table, 'UPDATE_TIME', '记录最后更新时间');
    check_col_comment(p_owner, c_table, 'UPDATED_BY', '修改人标识');
    check_table_comment(p_owner, c_table, c_table_comment);

    IF any_col_count(p_owner, c_table, 'BATCH_SIZE_NEW') <> 0 THEN
      fail('最终状态仍存在临时列 BATCH_SIZE_NEW');
    END IF;
    IF any_col_count(p_owner, c_table, 'STARTUP_DELAY_MINUTES') <> 0
       OR any_col_count(p_owner, c_table, 'SCHEDULE_INTERVAL_MINUTES') <> 0
       OR any_col_count(p_owner, c_table, 'SAFETY_DELAY_MINUTES') <> 0
       OR any_col_count(p_owner, c_table, 'MAX_BATCHES_PER_RUN') <> 0
       OR any_col_count(p_owner, c_table, 'MAX_RUN_DURATION_SECONDS') <> 0 THEN
      fail('最终状态仍存在旧统计列');
    END IF;

    assert_constraint_count(p_owner, c_table, 7);
    check_pk_def(p_owner, c_table, 'TASK_CODE', p_expected_pk, v_pk);
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_ENABLED',
      'ENABLED IN (0, 1)', 'ENABLED');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCH');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCHES');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_DELAY');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_DURATION');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_INTERVAL');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_START_DELAY');
    check_sys_nn(p_owner, c_table, 'TASK_CODE');
    check_sys_nn(p_owner, c_table, 'TASK_NAME');
    check_sys_nn(p_owner, c_table, 'ENABLED');
    check_sys_nn(p_owner, c_table, 'CREATE_TIME');
    check_sys_nn(p_owner, c_table, 'UPDATE_TIME');
    assert_no_sys_nn(p_owner, c_table, 'BATCH_SIZE');
    assert_no_sys_nn(p_owner, c_table, 'FLUSH_INTERVAL_SECONDS');
    assert_no_sys_nn(p_owner, c_table, 'UPDATED_BY');
    FOR r IN (
      SELECT constraint_name, constraint_type, generated
        FROM all_constraints
       WHERE owner = p_owner AND table_name = c_table
    ) LOOP
      IF r.constraint_type = 'P' THEN
        IF p_expected_pk IS NOT NULL AND r.constraint_name <> p_expected_pk THEN
          fail('出现非预期主键约束: ' || r.constraint_name);
        END IF;
      ELSIF r.generated = 'USER NAME' THEN
        IF r.constraint_name <> 'CK_CDC_STATS_CFG_ENABLED' THEN
          fail('出现非预期命名约束: ' || r.constraint_name);
        END IF;
      ELSE
        IF r.generated <> 'GENERATED NAME' THEN
          fail('出现非预期生成方式约束: ' || r.constraint_name);
        END IF;
        SELECT COUNT(*) INTO v_cnt
          FROM all_cons_columns cc
         WHERE cc.owner = p_owner AND cc.table_name = c_table
           AND cc.constraint_name = r.constraint_name
           AND cc.column_name IN ('TASK_CODE', 'TASK_NAME', 'ENABLED', 'CREATE_TIME', 'UPDATE_TIME');
        IF v_cnt <> 1 THEN
          fail('出现非预期系统约束: ' || r.constraint_name);
        END IF;
      END IF;
    END LOOP;

    check_single_pk_index(p_owner, c_table, 'TASK_CODE', p_expected_idx, v_idx);
    check_triggers_absent_db(p_owner, c_table);
    DBMS_OUTPUT.PUT_LINE('CONFIG_SHAPE_OK state=FINAL cols=8 constraints=7');
  END;

  PROCEDURE check_no_dependencies(
    p_owner VARCHAR2, p_table VARCHAR2, p_label VARCHAR2
  ) IS
    v_n INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_n
      FROM dba_dependencies
     WHERE referenced_owner = p_owner AND referenced_name = p_table;
    IF v_n <> 0 THEN
      fail(p_label || ' 存在数据库对象依赖: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_triggers
     WHERE table_owner = p_owner AND table_name = p_table;
    IF v_n <> 0 THEN
      fail(p_label || ' 存在触发器: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_synonyms
     WHERE table_owner = p_owner AND table_name = p_table;
    IF v_n <> 0 THEN
      fail(p_label || ' 存在同义词: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_tab_privs
     WHERE owner = p_owner AND table_name = p_table AND grantee <> p_owner;
    IF v_n <> 0 THEN
      fail(p_label || ' 存在表级授权: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_col_privs
     WHERE owner = p_owner AND table_name = p_table AND grantee <> p_owner;
    IF v_n <> 0 THEN
      fail(p_label || ' 存在列级授权: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_mview_logs
     WHERE master = p_table;
    IF v_n <> 0 THEN
      fail(p_label || ' 存在物化视图日志: ' || p_table || ' count=' || v_n);
    END IF;
    BEGIN
      FOR r IN (SELECT owner, mview_name, query FROM dba_mviews) LOOP
        IF r.query IS NOT NULL AND UPPER(r.query) LIKE '%' || p_table || '%' THEN
          fail(p_label || ' 物化视图引用候选对象: ' || r.owner || '.' || r.mview_name);
        END IF;
      END LOOP;
    EXCEPTION
      WHEN OTHERS THEN
        fail(p_label || ' 物化视图定义读取/检查失败: ' || SQLERRM);
    END;
    SELECT COUNT(*) INTO v_n
      FROM dba_scheduler_jobs
     WHERE UPPER(NVL(job_action, ' ')) LIKE '%' || p_table || '%'
        OR UPPER(NVL(job_name, ' ')) LIKE '%' || p_table || '%';
    IF v_n <> 0 THEN
      fail(p_label || ' 调度作业引用候选对象: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_scheduler_programs
     WHERE UPPER(NVL(program_action, ' ')) LIKE '%' || p_table || '%'
        OR UPPER(NVL(program_name, ' ')) LIKE '%' || p_table || '%';
    IF v_n <> 0 THEN
      fail(p_label || ' 调度程序引用候选对象: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_scheduler_job_args
     WHERE UPPER(NVL(value, ' ')) LIKE '%' || p_table || '%';
    IF v_n <> 0 THEN
      fail(p_label || ' 调度作业参数引用候选对象: ' || p_table || ' count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM dba_jobs
     WHERE UPPER(NVL(what, ' ')) LIKE '%' || p_table || '%';
    IF v_n <> 0 THEN
      fail(p_label || ' DBMS_JOB 引用候选对象: ' || p_table || ' count=' || v_n);
    END IF;
    DBMS_OUTPUT.PUT_LINE('DEPS_OK label=' || p_label || ' table=' || p_table);
  END;

  PROCEDURE check_source_text(p_label VARCHAR2) IS
    v_n INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_n
      FROM dba_source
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
    IF v_n <> 0 THEN
      fail(p_label || ' DBA_SOURCE 存在候选对象/旧列引用行，需人工确认: count=' || v_n);
    END IF;
    DBMS_OUTPUT.PUT_LINE('SOURCE_SCAN_OK label=' || p_label || ' hits=0');
  END;

  PROCEDURE snapshot_config_preserved(
    p_owner VARCHAR2, p_task VARCHAR2, p_map IN OUT t_str_map
  ) IS
    v_sql VARCHAR2(4000);
    v_name VARCHAR2(4000);
    v_enabled VARCHAR2(4000);
    v_batch VARCHAR2(4000);
    v_ct VARCHAR2(4000);
    v_ut VARCHAR2(4000);
    v_by VARCHAR2(4000);
  BEGIN
    p_map.DELETE;
    v_sql := 'SELECT TASK_NAME, TO_CHAR(ENABLED), TO_CHAR(BATCH_SIZE), ' ||
             'TO_CHAR(CREATE_TIME, ''YYYY-MM-DD HH24:MI:SS''), ' ||
             'TO_CHAR(UPDATE_TIME, ''YYYY-MM-DD HH24:MI:SS''), UPDATED_BY ' ||
             'FROM ' || p_owner || '.' || c_table || ' WHERE TASK_CODE = :1';
    EXECUTE IMMEDIATE v_sql
      INTO v_name, v_enabled, v_batch, v_ct, v_ut, v_by
      USING p_task;
    p_map('TASK_NAME') := enc(v_name);
    p_map('ENABLED') := enc(v_enabled);
    p_map('BATCH_SIZE') := enc(v_batch);
    p_map('CREATE_TIME') := enc(v_ct);
    p_map('UPDATE_TIME') := enc(v_ut);
    p_map('UPDATED_BY') := enc(v_by);
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      fail('保留字段快照时任务行不存在: ' || p_task);
    WHEN TOO_MANY_ROWS THEN
      fail('保留字段快照时任务行重复: ' || p_task);
  END;

  PROCEDURE assert_maps_equal(
    p_before t_str_map, p_after t_str_map, p_label VARCHAR2
  ) IS
    v_k VARCHAR2(4000);
  BEGIN
    IF p_before.COUNT <> p_after.COUNT THEN
      fail(p_label || ' 条目数变化: before=' || p_before.COUNT ||
           ', after=' || p_after.COUNT);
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

  PROCEDURE assert_num_maps_equal(
    p_before t_num_map, p_after t_num_map, p_label VARCHAR2
  ) IS
    v_k VARCHAR2(4000);
  BEGIN
    IF p_before.COUNT <> p_after.COUNT THEN
      fail(p_label || ' 分类数变化');
    END IF;
    v_k := p_before.FIRST;
    WHILE v_k IS NOT NULL LOOP
      IF NOT p_after.EXISTS(v_k) THEN
        fail(p_label || ' 缺少分类: ' || v_k);
      END IF;
      IF p_after(v_k) <> p_before(v_k) THEN
        fail(p_label || ' 分类计数变化: ' || v_k || ' before=' ||
             p_before(v_k) || ' after=' || p_after(v_k));
      END IF;
      v_k := p_before.NEXT(v_k);
    END LOOP;
  END;

  FUNCTION build_pk_key_expr(p_owner VARCHAR2, p_table VARCHAR2) RETURN VARCHAR2 IS
    v_out VARCHAR2(32767);
    v_piece VARCHAR2(32767);
    v_val VARCHAR2(32767);
    v_q VARCHAR2(4000);
    v_first BOOLEAN := TRUE;
  BEGIN
    FOR c IN (
      SELECT cc.column_name, tc.data_type
        FROM all_constraints con
        JOIN all_cons_columns cc
          ON cc.owner = con.owner AND cc.table_name = con.table_name
         AND cc.constraint_name = con.constraint_name
        JOIN all_tab_cols tc
          ON tc.owner = cc.owner AND tc.table_name = cc.table_name
         AND tc.column_name = cc.column_name AND tc.hidden_column = 'NO'
       WHERE con.owner = p_owner AND con.table_name = p_table
         AND con.constraint_type = 'P'
       ORDER BY cc.position
    ) LOOP
      v_q := '"' || c.column_name || '"';
      IF c.data_type = 'DATE' THEN
        v_val := 'TO_CHAR(' || v_q || ', ''YYYY-MM-DD HH24:MI:SS'')';
      ELSIF c.data_type = 'NUMBER' THEN
        v_val := 'TO_CHAR(' || v_q || ')';
      ELSE
        v_val := v_q;
      END IF;
      v_piece := 'CASE WHEN ' || v_q || ' IS NULL THEN ''N'' ELSE ''V'' || ' ||
                 'TO_CHAR(LENGTH(' || v_val || ')) || '':'' || ' || v_val || ' END';
      IF v_first THEN
        v_out := v_piece;
        v_first := FALSE;
      ELSE
        v_out := v_out || '||''|''||' || v_piece;
      END IF;
    END LOOP;
    IF v_out IS NULL THEN
      fail('表缺少主键，无法建立逐键快照: ' || p_table);
    END IF;
    RETURN v_out;
  END;

  FUNCTION build_row_hash_expr(p_owner VARCHAR2, p_table VARCHAR2) RETURN VARCHAR2 IS
    v_out VARCHAR2(32767);
    v_piece VARCHAR2(32767);
    v_q VARCHAR2(4000);
    v_first BOOLEAN := TRUE;
  BEGIN
    FOR c IN (
      SELECT column_name
        FROM all_tab_cols
       WHERE owner = p_owner AND table_name = p_table AND hidden_column = 'NO'
       ORDER BY column_id
    ) LOOP
      v_q := '"' || c.column_name || '"';
      v_piece := q'[']' || c.column_name || q'[=']' ||
                 q'[||NVL(DUMP(]' || v_q || q'[),'<NULL>')]';
      IF v_first THEN
        v_out := v_piece;
        v_first := FALSE;
      ELSE
        v_out := v_out || q'[||'|'||]' || v_piece;
      END IF;
    END LOOP;
    IF v_out IS NULL THEN
      fail('表无可见列，无法建立行快照: ' || p_table);
    END IF;
    RETURN 'RAWTOHEX(STANDARD_HASH(' || v_out || q'[, 'SHA256'))]';
  END;

  PROCEDURE snapshot_table_rows(
    p_owner VARCHAR2, p_table VARCHAR2, p_task VARCHAR2,
    p_map IN OUT t_str_map, p_cnt OUT INTEGER
  ) IS
    v_key_expr VARCHAR2(32767);
    v_hash_expr VARCHAR2(32767);
    v_sql VARCHAR2(32767);
    v_cur SYS_REFCURSOR;
    v_k VARCHAR2(4000);
    v_h VARCHAR2(4000);
  BEGIN
    p_map.DELETE;
    p_cnt := 0;
    v_key_expr := build_pk_key_expr(p_owner, p_table);
    v_hash_expr := build_row_hash_expr(p_owner, p_table);
    IF p_task IS NULL THEN
      v_sql := 'SELECT ' || v_key_expr || ', ' || v_hash_expr ||
               ' FROM ' || p_owner || '.' || p_table || ' ORDER BY 1';
      OPEN v_cur FOR v_sql;
    ELSE
      v_sql := 'SELECT ' || v_key_expr || ', ' || v_hash_expr ||
               ' FROM ' || p_owner || '.' || p_table ||
               ' WHERE TASK_CODE = :1 ORDER BY 1';
      OPEN v_cur FOR v_sql USING p_task;
    END IF;
    LOOP
      FETCH v_cur INTO v_k, v_h;
      EXIT WHEN v_cur%NOTFOUND;
      IF v_k IS NULL THEN
        fail('行快照键为空: ' || p_table);
      END IF;
      IF p_map.EXISTS(v_k) THEN
        fail('行快照键重复: ' || p_table || ' key=' || SUBSTR(v_k, 1, 200));
      END IF;
      p_map(v_k) := v_h;
      p_cnt := p_cnt + 1;
    END LOOP;
    CLOSE v_cur;
    DBMS_OUTPUT.PUT_LINE('SNAPSHOT table=' || p_table ||
                         ' task=' || NVL(p_task, '<ALL>') || ' rows=' || p_cnt);
  EXCEPTION
    WHEN OTHERS THEN
      IF v_cur%ISOPEN THEN
        CLOSE v_cur;
      END IF;
      RAISE;
  END;

  FUNCTION count_task_rows(
    p_owner VARCHAR2, p_table VARCHAR2, p_task VARCHAR2
  ) RETURN INTEGER IS
    v_n INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || p_table ||
      ' WHERE TASK_CODE = :1'
      INTO v_n USING p_task;
    RETURN v_n;
  END;

  FUNCTION count_other_rows(p_owner VARCHAR2, p_table VARCHAR2) RETURN INTEGER IS
    v_n INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || p_table ||
      ' WHERE TASK_CODE IS NULL OR (TASK_CODE <> :1 AND TASK_CODE <> :2)'
      INTO v_n USING c_kafka, c_old;
    RETURN v_n;
  END;

  FUNCTION count_all_rows(p_owner VARCHAR2, p_table VARCHAR2) RETURN INTEGER IS
    v_n INTEGER;
  BEGIN
    EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM ' || p_owner || '.' || p_table INTO v_n;
    RETURN v_n;
  END;

  FUNCTION table_fingerprint(p_owner VARCHAR2, p_table VARCHAR2) RETURN VARCHAR2 IS
    v_cols VARCHAR2(32767);
    v_pk VARCHAR2(4000);
    v_cc INTEGER;
    v_ic INTEGER;
    v_tc INTEGER;
    v_hc INTEGER;
  BEGIN
    SELECT LISTAGG(column_name || ':' || data_type || ':' ||
                   NVL(TO_CHAR(data_precision), '-') || ':' ||
                   NVL(TO_CHAR(data_scale), '-') || ':' ||
                   TO_CHAR(data_length) || ':' || nullable, ',')
             WITHIN GROUP (ORDER BY column_id)
      INTO v_cols
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table AND hidden_column = 'NO';
    SELECT NVL(LISTAGG(cc.column_name, ',') WITHIN GROUP (ORDER BY cc.position), '~')
      INTO v_pk
      FROM all_constraints con
      JOIN all_cons_columns cc
        ON cc.owner = con.owner AND cc.table_name = con.table_name
       AND cc.constraint_name = con.constraint_name
     WHERE con.owner = p_owner AND con.table_name = p_table
       AND con.constraint_type = 'P';
    SELECT COUNT(*) INTO v_cc
      FROM all_constraints WHERE owner = p_owner AND table_name = p_table;
    SELECT COUNT(*) INTO v_ic
      FROM all_indexes WHERE table_owner = p_owner AND table_name = p_table;
    SELECT COUNT(*) INTO v_tc
      FROM dba_triggers WHERE table_owner = p_owner AND table_name = p_table;
    SELECT COUNT(*) INTO v_hc
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table AND hidden_column = 'YES';
    RETURN 'COLS=' || NVL(v_cols, '~') || '|PK=' || v_pk || '|CON=' || v_cc ||
           '|IDX=' || v_ic || '|TRG=' || v_tc || '|HID=' || v_hc;
  END;

  PROCEDURE check_col_basic(
    p_owner VARCHAR2, p_table VARCHAR2, p_col VARCHAR2, p_type VARCHAR2,
    p_prec NUMBER, p_scale NUMBER, p_nullable VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_type VARCHAR2(128);
    v_prec NUMBER;
    v_scale NUMBER;
    v_null VARCHAR2(4);
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table
       AND hidden_column = 'NO' AND column_name = p_col;
    IF v_cnt <> 1 THEN
      fail('共享表列缺失或重复: ' || p_table || '.' || p_col || ' count=' || v_cnt);
    END IF;
    SELECT data_type, data_precision, data_scale, nullable
      INTO v_type, v_prec, v_scale, v_null
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table
       AND hidden_column = 'NO' AND column_name = p_col;
    IF v_type IS NULL OR v_type <> p_type THEN
      fail('共享表列类型不符: ' || p_table || '.' || p_col || ' actual=' || NVL(v_type, '<NULL>'));
    END IF;
    IF p_type = 'NUMBER' THEN
      IF v_prec IS NULL OR v_prec <> p_prec OR v_scale IS NULL OR v_scale <> p_scale THEN
        fail('共享表列精度不符: ' || p_table || '.' || p_col);
      END IF;
    END IF;
    IF v_null IS NULL OR v_null <> p_nullable THEN
      fail('共享表列可空性不符: ' || p_table || '.' || p_col ||
           ' actual=' || NVL(v_null, '<NULL>'));
    END IF;
  END;

  PROCEDURE check_shared_table_shape(p_owner VARCHAR2, p_table VARCHAR2) IS
    v_seq_v VARCHAR2(4000);
    v_pk VARCHAR2(128);
  BEGIN
    assert_table_valid(p_owner, p_table);
    assert_hidden_zero(p_owner, p_table);
    SELECT LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_id)
      INTO v_seq_v
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = p_table AND hidden_column = 'NO';
    IF p_table = 'CDC_STATS_CUMULATIVE_OVERVIEW' THEN
      IF v_seq_v <> 'TASK_CODE,SUCCESS_COUNT,ERROR_COUNT,TOTAL_COUNT,LAST_BATCH_ID,CREATE_TIME,UPDATE_TIME' THEN
        fail('汇总表列结构不符: ' || p_table);
      END IF;
      check_col_basic(p_owner, p_table, 'TASK_CODE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'SUCCESS_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'ERROR_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'TOTAL_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'LAST_BATCH_ID', 'VARCHAR2', NULL, NULL, 'Y');
      check_col_basic(p_owner, p_table, 'CREATE_TIME', 'DATE', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'UPDATE_TIME', 'DATE', NULL, NULL, 'N');
      check_pk_def(p_owner, p_table, 'TASK_CODE', 'PK_CDC_STATS_CUM_OVERVIEW', v_pk);
    ELSIF p_table = 'CDC_STATS_DAILY_OVERVIEW' THEN
      IF v_seq_v <> 'TASK_CODE,STAT_DATE,SUCCESS_COUNT,ERROR_COUNT,TOTAL_COUNT,LAST_BATCH_ID,CREATE_TIME,UPDATE_TIME' THEN
        fail('汇总表列结构不符: ' || p_table);
      END IF;
      check_col_basic(p_owner, p_table, 'TASK_CODE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'STAT_DATE', 'DATE', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'SUCCESS_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'ERROR_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'TOTAL_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'LAST_BATCH_ID', 'VARCHAR2', NULL, NULL, 'Y');
      check_col_basic(p_owner, p_table, 'CREATE_TIME', 'DATE', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'UPDATE_TIME', 'DATE', NULL, NULL, 'N');
      check_pk_def(p_owner, p_table, 'TASK_CODE,STAT_DATE', 'PK_CDC_STATS_DAILY_OVERVIEW', v_pk);
    ELSIF p_table = 'CDC_STATS_DIM_CUMULATIVE' THEN
      IF v_seq_v <> 'TASK_CODE,DIM_TYPE,DIM_VALUE,SUCCESS_COUNT,ERROR_COUNT,TOTAL_COUNT,LAST_BATCH_ID,CREATE_TIME,UPDATE_TIME' THEN
        fail('汇总表列结构不符: ' || p_table);
      END IF;
      check_col_basic(p_owner, p_table, 'TASK_CODE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'DIM_TYPE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'DIM_VALUE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'SUCCESS_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'ERROR_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'TOTAL_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'LAST_BATCH_ID', 'VARCHAR2', NULL, NULL, 'Y');
      check_col_basic(p_owner, p_table, 'CREATE_TIME', 'DATE', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'UPDATE_TIME', 'DATE', NULL, NULL, 'N');
      check_pk_def(p_owner, p_table, 'TASK_CODE,DIM_TYPE,DIM_VALUE', 'PK_CDC_STATS_DIM_CUMULATIVE', v_pk);
    ELSIF p_table = 'CDC_STATS_DIM_DAILY' THEN
      IF v_seq_v <> 'TASK_CODE,DIM_TYPE,DIM_VALUE,STAT_DATE,SUCCESS_COUNT,ERROR_COUNT,TOTAL_COUNT,LAST_BATCH_ID,CREATE_TIME,UPDATE_TIME' THEN
        fail('汇总表列结构不符: ' || p_table);
      END IF;
      check_col_basic(p_owner, p_table, 'TASK_CODE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'DIM_TYPE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'DIM_VALUE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'STAT_DATE', 'DATE', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'SUCCESS_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'ERROR_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'TOTAL_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'LAST_BATCH_ID', 'VARCHAR2', NULL, NULL, 'Y');
      check_col_basic(p_owner, p_table, 'CREATE_TIME', 'DATE', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'UPDATE_TIME', 'DATE', NULL, NULL, 'N');
      check_pk_def(p_owner, p_table, 'TASK_CODE,DIM_TYPE,DIM_VALUE,STAT_DATE',
                   'PK_CDC_STATS_DIM_DAILY', v_pk);
    ELSIF p_table = 'CDC_STATS_HOURLY_OVERVIEW' THEN
      IF v_seq_v <> 'TASK_CODE,STAT_HOUR,TOTAL_COUNT,UPDATE_TIME' THEN
        fail('汇总表列结构不符: ' || p_table);
      END IF;
      check_col_basic(p_owner, p_table, 'TASK_CODE', 'VARCHAR2', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'STAT_HOUR', 'DATE', NULL, NULL, 'N');
      check_col_basic(p_owner, p_table, 'TOTAL_COUNT', 'NUMBER', 20, 0, 'N');
      check_col_basic(p_owner, p_table, 'UPDATE_TIME', 'DATE', NULL, NULL, 'N');
      check_pk_def(p_owner, p_table, 'TASK_CODE,STAT_HOUR',
                   'PK_CDC_STATS_HOURLY_OVERVIEW', v_pk);
    ELSE
      fail('未知共享表结构检查: ' || p_table);
    END IF;
    check_triggers_absent_db(p_owner, p_table);
    DBMS_OUTPUT.PUT_LINE('SHARED_SHAPE_OK table=' || p_table || ' pk=' || v_pk);
  END;

  PROCEDURE check_offset_shape(p_owner VARCHAR2) IS
    v_map t_str_map;
    v_pk VARCHAR2(128);
  BEGIN
    assert_table_valid(p_owner, 'CDC_STATS_KAFKA_OFFSET');
    assert_hidden_zero(p_owner, 'CDC_STATS_KAFKA_OFFSET');
    v_map.DELETE;
    FOR r IN (
      SELECT column_name
        FROM all_tab_cols
       WHERE owner = p_owner AND table_name = 'CDC_STATS_KAFKA_OFFSET'
         AND hidden_column = 'NO'
    ) LOOP
      v_map(r.column_name) := r.column_name;
    END LOOP;
    IF v_map.COUNT <> 6
       OR NOT v_map.EXISTS('TASK_CODE') OR NOT v_map.EXISTS('TOPIC_NAME')
       OR NOT v_map.EXISTS('PARTITION_ID') OR NOT v_map.EXISTS('NEXT_OFFSET')
       OR NOT v_map.EXISTS('CREATE_TIME') OR NOT v_map.EXISTS('UPDATE_TIME') THEN
      fail('CDC_STATS_KAFKA_OFFSET 列集合与基线不符: count=' || v_map.COUNT);
    END IF;
    check_pk_def(p_owner, 'CDC_STATS_KAFKA_OFFSET',
                 'TASK_CODE,TOPIC_NAME,PARTITION_ID',
                 'PK_CDC_STATS_KAFKA_OFFSET', v_pk);
    check_triggers_absent_db(p_owner, 'CDC_STATS_KAFKA_OFFSET');
    DBMS_OUTPUT.PUT_LINE('OFFSET_SHAPE_OK pk=' || v_pk);
  END;

  PROCEDURE verify_watermark_shape(p_owner VARCHAR2) IS
    v_seq_v VARCHAR2(4000);
    v_pk VARCHAR2(128);
    v_idx VARCHAR2(128);
    v_cnt INTEGER;
  BEGIN
    assert_table_valid(p_owner, c_wm);
    assert_hidden_zero(p_owner, c_wm);
    SELECT LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_id)
      INTO v_seq_v
      FROM all_tab_cols
     WHERE owner = p_owner AND table_name = c_wm AND hidden_column = 'NO';
    IF v_seq_v <> c_wm_seq THEN
      fail('水位表列集合/顺序与基线不符: actual=' || v_seq_v);
    END IF;
    check_col_def(p_owner, c_wm, 'TASK_CODE', 'VARCHAR2', 64, NULL, NULL, 'N', NULL);
    check_col_def(p_owner, c_wm, 'LOG_TYPE', 'VARCHAR2', 10, NULL, NULL, 'N', NULL);
    check_col_def(p_owner, c_wm, 'LAST_LOG_ID', 'NUMBER', NULL, 19, 0, 'N', '0');
    check_col_def(p_owner, c_wm, 'LAST_BATCH_ID', 'VARCHAR2', 64, NULL, NULL, 'Y', NULL);
    check_col_def(p_owner, c_wm, 'LAST_BATCH_TIME', 'DATE', NULL, NULL, NULL, 'Y', NULL);
    check_col_def(p_owner, c_wm, 'TOTAL_PROCESSED', 'NUMBER', NULL, 20, 0, 'N', '0');
    check_col_def(p_owner, c_wm, 'CREATE_TIME', 'DATE', NULL, NULL, NULL, 'N', 'SYSDATE');
    check_col_def(p_owner, c_wm, 'UPDATE_TIME', 'DATE', NULL, NULL, NULL, 'N', 'SYSDATE');
    check_col_comment(p_owner, c_wm, 'TASK_CODE', '任务代码');
    check_col_comment(p_owner, c_wm, 'LOG_TYPE', '日志类型：CORRECT=正确日志 ERROR=错误日志');
    check_col_comment(p_owner, c_wm, 'LAST_LOG_ID', '已成功统计到的最后一条CDC_LOG_ID');
    check_col_comment(p_owner, c_wm, 'LAST_BATCH_ID', '最后成功批次标识');
    check_col_comment(p_owner, c_wm, 'LAST_BATCH_TIME', '最后批次完成时间');
    check_col_comment(p_owner, c_wm, 'TOTAL_PROCESSED', '累计已处理日志条数');
    check_col_comment(p_owner, c_wm, 'CREATE_TIME', '记录创建时间');
    check_col_comment(p_owner, c_wm, 'UPDATE_TIME', '记录最后更新时间');
    check_table_comment(p_owner, c_wm, '大屏统计水位表（CORRECT/ERROR 独立水位）');

    assert_constraint_count(p_owner, c_wm, 10);
    check_pk_def(p_owner, c_wm, 'TASK_CODE,LOG_TYPE', NULL, v_pk);
    check_named_check(p_owner, c_wm, 'CK_CDC_STATS_WM_LAST_LOG_ID',
      'LAST_LOG_ID >= 0', 'LAST_LOG_ID');
    check_named_check(p_owner, c_wm, 'CK_CDC_STATS_WM_LOG_TYPE',
      'LOG_TYPE IN (''CORRECT'', ''ERROR'')', 'LOG_TYPE');
    check_named_check(p_owner, c_wm, 'CK_CDC_STATS_WM_TOTAL_PROC',
      'TOTAL_PROCESSED >= 0', 'TOTAL_PROCESSED');
    check_sys_nn(p_owner, c_wm, 'TASK_CODE');
    check_sys_nn(p_owner, c_wm, 'LOG_TYPE');
    check_sys_nn(p_owner, c_wm, 'LAST_LOG_ID');
    check_sys_nn(p_owner, c_wm, 'TOTAL_PROCESSED');
    check_sys_nn(p_owner, c_wm, 'CREATE_TIME');
    check_sys_nn(p_owner, c_wm, 'UPDATE_TIME');
    assert_no_sys_nn(p_owner, c_wm, 'LAST_BATCH_ID');
    assert_no_sys_nn(p_owner, c_wm, 'LAST_BATCH_TIME');
    FOR r IN (
      SELECT constraint_name, constraint_type, generated
        FROM all_constraints
       WHERE owner = p_owner AND table_name = c_wm
    ) LOOP
      IF r.constraint_type = 'P' THEN
        IF r.constraint_name <> v_pk THEN
          fail('水位表出现非预期主键约束: ' || r.constraint_name);
        END IF;
      ELSIF r.generated = 'USER NAME' THEN
        IF r.constraint_name NOT IN (
          'CK_CDC_STATS_WM_LAST_LOG_ID', 'CK_CDC_STATS_WM_LOG_TYPE',
          'CK_CDC_STATS_WM_TOTAL_PROC') THEN
          fail('水位表出现非预期命名约束: ' || r.constraint_name);
        END IF;
      ELSE
        IF r.generated <> 'GENERATED NAME' THEN
          fail('水位表出现非预期生成方式约束: ' || r.constraint_name);
        END IF;
        SELECT COUNT(*) INTO v_cnt
          FROM all_cons_columns cc
         WHERE cc.owner = p_owner AND cc.table_name = c_wm
           AND cc.constraint_name = r.constraint_name
           AND cc.column_name IN ('TASK_CODE', 'LOG_TYPE', 'LAST_LOG_ID',
                                  'TOTAL_PROCESSED', 'CREATE_TIME', 'UPDATE_TIME');
        IF v_cnt <> 1 THEN
          fail('水位表出现非预期系统约束: ' || r.constraint_name);
        END IF;
      END IF;
    END LOOP;

    check_single_pk_index(p_owner, c_wm, 'TASK_CODE,LOG_TYPE', v_pk, v_idx);
    check_triggers_absent_db(p_owner, c_wm);
    v_wm_pk_name := v_pk;
    v_wm_index_name := v_idx;
    DBMS_OUTPUT.PUT_LINE('WATERMARK_SHAPE_OK cols=8 constraints=10 pk=' || v_pk ||
                         ' index=' || v_idx);
  END;

  PROCEDURE check_protected_objects(p_owner VARCHAR2) IS
  BEGIN
    FOR r IN (
      SELECT column_value AS n
        FROM TABLE(sys.odcivarchar2list(
          'CDC_TOPIC_OFFSET', 'CDC_LOG_CORRECT', 'CDC_LOG_ERROR',
          'CDC_STATS_KAFKA_OFFSET'))
    ) LOOP
      assert_table_valid(p_owner, r.n);
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('PROTECTED_OBJECTS_OK');
  END;

  PROCEDURE init_shared_tables IS
  BEGIN
    v_shared_tables.DELETE;
    v_shared_tables(1) := 'CDC_STATS_CUMULATIVE_OVERVIEW';
    v_shared_tables(2) := 'CDC_STATS_DAILY_OVERVIEW';
    v_shared_tables(3) := 'CDC_STATS_DIM_CUMULATIVE';
    v_shared_tables(4) := 'CDC_STATS_DIM_DAILY';
    v_shared_tables(5) := 'CDC_STATS_HOURLY_OVERVIEW';
  END;

  PROCEDURE snapshot_all_shared_kafka(
    p_owner VARCHAR2, p_combined IN OUT t_str_map,
    p_counts IN OUT t_num_map
  ) IS
    v_tmp t_str_map;
    v_cnt INTEGER;
    v_k VARCHAR2(4000);
  BEGIN
    p_combined.DELETE;
    p_counts.DELETE;
    FOR i IN 1 .. 5 LOOP
      snapshot_table_rows(p_owner, v_shared_tables(i), c_kafka, v_tmp, v_cnt);
      p_counts(v_shared_tables(i)) := v_cnt;
      v_k := v_tmp.FIRST;
      WHILE v_k IS NOT NULL LOOP
        p_combined(v_shared_tables(i) || '#' || v_k) := v_tmp(v_k);
        v_k := v_tmp.NEXT(v_k);
      END LOOP;
    END LOOP;
  END;

  PROCEDURE snapshot_old_counts(
    p_owner VARCHAR2, p_counts OUT t_num_map
  ) IS
  BEGIN
    p_counts.DELETE;
    FOR i IN 1 .. 5 LOOP
      p_counts(v_shared_tables(i)) :=
        count_task_rows(p_owner, v_shared_tables(i), c_old);
    END LOOP;
  END;

  PROCEDURE snapshot_fingerprints(
    p_owner VARCHAR2, p_fps OUT t_str_map
  ) IS
  BEGIN
    p_fps.DELETE;
    FOR i IN 1 .. 5 LOOP
      p_fps(v_shared_tables(i)) := table_fingerprint(p_owner, v_shared_tables(i));
    END LOOP;
  END;

  PROCEDURE assert_fps_equal(
    p_before t_str_map, p_after t_str_map, p_label VARCHAR2
  ) IS
  BEGIN
    assert_maps_equal(p_before, p_after, p_label);
  END;

  PROCEDURE print_counts(p_counts t_num_map, p_label VARCHAR2) IS
    v_k VARCHAR2(4000);
  BEGIN
    v_k := p_counts.FIRST;
    WHILE v_k IS NOT NULL LOOP
      DBMS_OUTPUT.PUT_LINE('COUNT label=' || p_label || ' table=' || v_k ||
                           ' rows=' || p_counts(v_k));
      v_k := p_counts.NEXT(v_k);
    END LOOP;
  END;

  PROCEDURE verify_shared_baseline(p_owner VARCHAR2) IS
  BEGIN
    FOR i IN 1 .. 5 LOOP
      check_shared_table_shape(p_owner, v_shared_tables(i));
      check_no_dependencies(p_owner, v_shared_tables(i), 'PRECHECK_' || v_shared_tables(i));
    END LOOP;
    check_offset_shape(p_owner);
    check_no_dependencies(p_owner, 'CDC_STATS_KAFKA_OFFSET', 'PRECHECK_OFFSET');
  END;

  PROCEDURE assert_old_rows_zero(
    p_owner VARCHAR2, p_label VARCHAR2
  ) IS
    v_n INTEGER;
  BEGIN
    FOR i IN 1 .. 5 LOOP
      v_n := count_task_rows(p_owner, v_shared_tables(i), c_old);
      IF v_n <> 0 THEN
        fail(p_label || ' 共享表仍存在旧任务行: ' ||
             v_shared_tables(i) || ' rows=' || v_n);
      END IF;
      DBMS_OUTPUT.PUT_LINE('OLD_TASK_ROWS_ZERO table=' || v_shared_tables(i) ||
                           ' skipped_delete=YES');
    END LOOP;
  END;

  PROCEDURE assert_old_rows_match_manifest(
    p_owner VARCHAR2, p_label VARCHAR2
  ) IS
    v_n INTEGER;
    v_exp INTEGER;
  BEGIN
    FOR i IN 1 .. 5 LOOP
      v_n := count_task_rows(p_owner, v_shared_tables(i), c_old);
      v_exp := v_old_tbl_rows(v_shared_tables(i));
      IF v_n <> v_exp THEN
        fail(p_label || ' 共享表旧任务行数与核准清单不符（数据漂移/清单错误），停止: ' ||
             v_shared_tables(i) || ' actual=' || v_n || ' expected=' || v_exp);
      END IF;
      IF v_n > 0 THEN
        DBMS_OUTPUT.PUT_LINE('OLD_TASK_ROWS table=' || v_shared_tables(i) ||
                             ' rows=' || v_n || ' action=DELETE_AUTHORIZED');
      ELSE
        DBMS_OUTPUT.PUT_LINE('OLD_TASK_ROWS_ZERO table=' || v_shared_tables(i) ||
                             ' skipped_delete=YES');
      END IF;
    END LOOP;
  END;

  PROCEDURE delete_old_shared_rows(p_owner VARCHAR2) IS
    v_n INTEGER;
    v_exp INTEGER;
    v_other INTEGER;
    v_rows INTEGER;
    v_tbl VARCHAR2(128);
  BEGIN
    FOR i IN 1 .. 5 LOOP
      v_tbl := v_shared_tables(i);
      v_exp := v_old_tbl_rows(v_tbl);
      v_n := count_task_rows(p_owner, v_tbl, c_old);
      IF v_n <> v_exp THEN
        fail('删除前旧任务行数与核准清单不符（未执行删除）: ' || v_tbl ||
             ' actual=' || v_n || ' expected=' || v_exp);
      END IF;
      IF v_exp = 0 THEN
        DBMS_OUTPUT.PUT_LINE('OLD_TASK_DELETE_SKIPPED table=' || v_tbl ||
                             ' rows=0 no_authorization_needed=YES');
      ELSE
        v_other := count_other_rows(p_owner, v_tbl);
        IF v_other <> 0 THEN
          fail('删除前共享表存在未知/空任务行（未执行删除）: ' || v_tbl ||
               ' rows=' || v_other);
        END IF;
        EXECUTE IMMEDIATE
          'DELETE FROM ' || p_owner || '.' || v_tbl || ' WHERE TASK_CODE = :1'
          USING c_old;
        v_rows := SQL%ROWCOUNT;
        IF v_rows <> v_exp THEN
          fail('删除旧任务行影响行数不符（未提交，由失败退出回滚）: ' || v_tbl ||
               ' actual=' || v_rows || ' expected=' || v_exp);
        END IF;
        IF count_task_rows(p_owner, v_tbl, c_old) <> 0 THEN
          fail('删除后旧任务行仍存在（未提交）: ' || v_tbl);
        END IF;
        IF count_task_rows(p_owner, v_tbl, c_kafka)
           <> v_shared_cnt_before(v_tbl) THEN
          fail('删除旧任务行后 Kafka 行数变化（未提交）: ' || v_tbl);
        END IF;
        IF count_other_rows(p_owner, v_tbl) <> 0 THEN
          fail('删除后出现未知/空任务行（未提交）: ' || v_tbl);
        END IF;
        COMMIT;
        DBMS_OUTPUT.PUT_LINE('DML_COMMIT action=DELETE_OLD_TASK table=' || v_tbl ||
                             ' rows=' || v_rows);
        IF count_task_rows(p_owner, v_tbl, c_old) <> 0 THEN
          fail('提交后旧任务行仍存在: ' || v_tbl);
        END IF;
        DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C2 table=' || v_tbl || ' old_rows=0');
      END IF;
    END LOOP;
  END;

  PROCEDURE assert_other_rows_zero(p_owner VARCHAR2, p_label VARCHAR2) IS
    v_n INTEGER;
  BEGIN
    FOR i IN 1 .. 5 LOOP
      v_n := count_other_rows(p_owner, v_shared_tables(i));
      IF v_n <> 0 THEN
        fail(p_label || ' 共享表存在未知/空任务行: ' ||
             v_shared_tables(i) || ' rows=' || v_n);
      END IF;
    END LOOP;
  END;

  PROCEDURE assert_config_row_count(p_owner VARCHAR2, p_expected INTEGER) IS
    v_n INTEGER;
  BEGIN
    v_n := count_all_rows(p_owner, c_table);
    IF v_n <> p_expected THEN
      fail('配置表行数不符: actual=' || v_n || ' expected=' || p_expected);
    END IF;
  END;

  PROCEDURE assert_config_task_keys(p_owner VARCHAR2) IS
    v_n INTEGER;
    v_old_n INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE TASK_CODE IS NULL OR TASK_CODE NOT IN (:1, :2)'
      INTO v_n USING c_kafka, c_old;
    IF v_n <> 0 THEN
      fail('配置表存在未知任务行: count=' || v_n);
    END IF;
    IF count_task_rows(p_owner, c_table, c_kafka) <> 1 THEN
      fail('配置表 Kafka 任务行数量不为 1');
    END IF;
    v_old_n := count_task_rows(p_owner, c_table, c_old);
    IF v_old_n <> v_old_cfg_rows THEN
      fail('配置表旧统计任务行数与核准清单不符: actual=' || v_old_n ||
           ' expected=' || v_old_cfg_rows);
    END IF;
  END;

  PROCEDURE assert_batch_precision_fit(p_owner VARCHAR2) IS
    v_n INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE BATCH_SIZE IS NULL OR BATCH_SIZE <> TRUNC(BATCH_SIZE) ' ||
      'OR BATCH_SIZE < -999999999 OR BATCH_SIZE > 999999999'
      INTO v_n;
    IF v_n <> 0 THEN
      fail('BATCH_SIZE 存在空值/非整数/超出 NUMBER(9,0) 精度范围的行，禁止缩精度: count=' || v_n);
    END IF;
  END;

  PROCEDURE print_config_initial_values(p_owner VARCHAR2) IS
    v_sql VARCHAR2(4000);
    v_enabled VARCHAR2(64);
    v_batch VARCHAR2(64);
  BEGIN
    v_sql := 'SELECT TO_CHAR(ENABLED), TO_CHAR(BATCH_SIZE) FROM ' || p_owner ||
             '.' || c_table || ' WHERE TASK_CODE = :1';
    EXECUTE IMMEDIATE v_sql INTO v_enabled, v_batch USING c_kafka;
    DBMS_OUTPUT.PUT_LINE('CONFIG_KAFKA_OBSERVED ENABLED=' ||
      NVL(v_enabled, '<NULL>') || ' BATCH_SIZE=' || NVL(v_batch, '<NULL>'));
    IF v_old_cfg_rows = 1 THEN
      EXECUTE IMMEDIATE v_sql INTO v_enabled, v_batch USING c_old;
      DBMS_OUTPUT.PUT_LINE('CONFIG_OLD_OBSERVED ENABLED=' ||
        NVL(v_enabled, '<NULL>') || ' BATCH_SIZE=' || NVL(v_batch, '<NULL>'));
    END IF;
  END;

  PROCEDURE assert_config_flush_60(p_owner VARCHAR2, p_label VARCHAR2) IS
    v_n INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE FLUSH_INTERVAL_SECONDS IS NULL OR FLUSH_INTERVAL_SECONDS <> 60'
      INTO v_n;
    IF v_n <> 0 THEN
      fail(p_label || ' 配置表存在非 60 写入间隔行: count=' || v_n);
    END IF;
  END;

  PROCEDURE get_config_scalar(
    p_owner VARCHAR2, p_task VARCHAR2, p_col VARCHAR2,
    p_val OUT VARCHAR2
  ) IS
    v_sql VARCHAR2(4000);
  BEGIN
    v_sql := 'SELECT TO_CHAR("' || p_col || '") FROM ' || p_owner || '.' ||
             c_table || ' WHERE TASK_CODE = :1';
    EXECUTE IMMEDIATE v_sql INTO p_val USING p_task;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      fail('读取配置字段时任务行不存在: ' || p_task || '.' || p_col);
    WHEN TOO_MANY_ROWS THEN
      fail('读取配置字段时任务行重复: ' || p_task || '.' || p_col);
  END;

  PROCEDURE assert_config_preserved_equal(
    p_owner VARCHAR2, p_label VARCHAR2
  ) IS
    v_map t_str_map;
  BEGIN
    snapshot_config_preserved(p_owner, c_kafka, v_map);
    assert_maps_equal(v_kafka_cfg_before, v_map, p_label || '_KAFKA_CFG');
    IF v_old_cfg_before.COUNT > 0 THEN
      snapshot_config_preserved(p_owner, c_old, v_map);
      assert_maps_equal(v_old_cfg_before, v_map, p_label || '_OLD_CFG');
    END IF;
  END;

  PROCEDURE assert_config_final_data_migrated(p_owner VARCHAR2) IS
    v_n INTEGER;
    v_map t_str_map;
    v_val VARCHAR2(4000);
  BEGIN
    v_n := count_all_rows(p_owner, c_table);
    IF v_n <> 1 THEN
      fail('迁移后配置表行数不为 1: ' || v_n);
    END IF;
    IF count_task_rows(p_owner, c_table, c_old) <> 0 THEN
      fail('迁移后配置表仍存在旧统计任务行');
    END IF;
    IF count_task_rows(p_owner, c_table, c_kafka) <> 1 THEN
      fail('迁移后配置表 Kafka 任务行不为 1');
    END IF;
    snapshot_config_preserved(p_owner, c_kafka, v_map);
    assert_maps_equal(v_kafka_cfg_before, v_map, 'FINAL_KAFKA_CFG');
    assert_config_flush_60(p_owner, 'FINAL');
  END;

  PROCEDURE assert_config_final_data_noop(p_owner VARCHAR2) IS
    v_n INTEGER;
    v_val VARCHAR2(4000);
  BEGIN
    v_n := count_all_rows(p_owner, c_table);
    IF v_n <> 1 THEN
      fail('完整目标状态复核：配置表行数不为 1: ' || v_n);
    END IF;
    IF count_task_rows(p_owner, c_table, c_old) <> 0 THEN
      fail('完整目标状态复核：仍存在旧统计任务配置行');
    END IF;
    IF count_task_rows(p_owner, c_table, c_kafka) <> 1 THEN
      fail('完整目标状态复核：Kafka 任务配置行不为 1');
    END IF;
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE TASK_CODE IS NULL OR TASK_CODE <> :1'
      INTO v_n USING c_kafka;
    IF v_n <> 0 THEN
      fail('完整目标状态复核：存在非 Kafka 任务行');
    END IF;
    get_config_scalar(p_owner, c_kafka, 'TASK_NAME', v_val);
    DBMS_OUTPUT.PUT_LINE('NOOP_OBSERVE TASK_NAME=' || NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'ENABLED', v_val);
    DBMS_OUTPUT.PUT_LINE('NOOP_OBSERVE ENABLED=' || NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'BATCH_SIZE', v_val);
    DBMS_OUTPUT.PUT_LINE('NOOP_OBSERVE BATCH_SIZE=' || NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'FLUSH_INTERVAL_SECONDS', v_val);
    DBMS_OUTPUT.PUT_LINE('NOOP_OBSERVE FLUSH_INTERVAL_SECONDS=' || NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'UPDATED_BY', v_val);
    DBMS_OUTPUT.PUT_LINE('NOOP_OBSERVE UPDATED_BY=' || NVL(v_val, '<NULL>'));
  END;

  PROCEDURE assert_watermark_absent(p_owner VARCHAR2) IS
    v_n INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_n
      FROM all_objects WHERE owner = p_owner AND object_name = c_wm;
    IF v_n <> 0 THEN
      fail('CDC_STATS_WATERMARK 对象仍存在或同名对象冲突: count=' || v_n);
    END IF;
    SELECT COUNT(*) INTO v_n
      FROM all_tables WHERE owner = p_owner AND table_name = c_wm;
    IF v_n <> 0 THEN
      fail('CDC_STATS_WATERMARK 表仍存在');
    END IF;
    DBMS_OUTPUT.PUT_LINE('WATERMARK_ABSENT_OK');
  END;

  PROCEDURE assert_watermark_droppable(p_owner VARCHAR2) IS
    v_n INTEGER;
  BEGIN
    verify_watermark_shape(p_owner);
    v_wm_cnt := count_all_rows(p_owner, c_wm);
    IF v_wm_cnt <> v_wm_rows THEN
      fail('水位表行数与核准清单不符（数据漂移/清单错误），停止: actual=' ||
           v_wm_cnt || ' expected=' || v_wm_rows);
    END IF;
    check_no_dependencies(p_owner, c_wm, 'WATERMARK');
    check_source_text('WATERMARK');
    IF v_wm_rows > 0 THEN
      DBMS_OUTPUT.PUT_LINE('WATERMARK_DROPPABLE rows=' || v_wm_cnt ||
                           ' deps=0 data_backup_confirmed=YES');
    ELSE
      DBMS_OUTPUT.PUT_LINE('WATERMARK_DROPPABLE rows=0 deps=0');
    END IF;
  END;

  PROCEDURE ddl_step(p_sql VARCHAR2, p_step VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE p_sql;
    DBMS_OUTPUT.PUT_LINE('DDL_COMMITTED_IMPLICITLY step=' || p_step);
  EXCEPTION
    WHEN OTHERS THEN
      fail('DDL 失败 step=' || p_step || '（已执行 DDL 隐式提交，按恢复文档人工处置，不自动重试）: ' ||
           SQLERRM);
  END;

  PROCEDURE run_migration(p_owner VARCHAR2) IS
    v_sql VARCHAR2(32767);
    v_val VARCHAR2(4000);
    v_pk VARCHAR2(128);
    v_idx VARCHAR2(128);
  BEGIN
    -- ================= PRECHECK（首次写入前集中验证） =================
    stage('PRECHECK_CONFIG_SHAPE');
    verify_config_initial_shape(p_owner);

    stage('PRECHECK_CONFIG_DEPS');
    check_no_dependencies(p_owner, c_table, 'CONFIG');
    check_source_text('CONFIG');

    stage('PRECHECK_CONFIG_DATA');
    v_expected_rows := v_cfg_rows_before;
    assert_config_row_count(p_owner, v_expected_rows);
    assert_config_task_keys(p_owner);
    assert_batch_precision_fit(p_owner);
    print_config_initial_values(p_owner);
    snapshot_config_preserved(p_owner, c_kafka, v_kafka_cfg_before);
    IF v_old_cfg_rows = 1 THEN
      snapshot_config_preserved(p_owner, c_old, v_old_cfg_before);
    ELSE
      v_old_cfg_before.DELETE;
    END IF;
    FOR r IN (SELECT constraint_name, constraint_type, generated, status, validated, search_condition_vc
                FROM all_constraints
               WHERE owner = p_owner AND table_name = c_table
               ORDER BY constraint_name) LOOP
      DBMS_OUTPUT.PUT_LINE('PRECHECK_CONSTRAINT|' || r.constraint_name || '|' ||
        r.constraint_type || '|' || r.status || '|' || r.validated || '|' ||
        r.generated || '|' || NVL(r.search_condition_vc, '<NULL>'));
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('PRECHECK_CONFIG_OK rows=' || v_expected_rows ||
      ' cols=12 constraints=19 expected_after=rows1 cols8 constraints7');

    stage('PRECHECK_SHARED_TABLES');
    init_shared_tables;
    verify_shared_baseline(p_owner);
    assert_old_rows_match_manifest(p_owner, 'PRECHECK');
    assert_other_rows_zero(p_owner, 'PRECHECK');
    snapshot_old_counts(p_owner, v_old_cnt_before);
    snapshot_all_shared_kafka(p_owner, v_shared_before, v_shared_cnt_before);
    snapshot_fingerprints(p_owner, v_fp_before);
    print_counts(v_old_cnt_before, 'OLD_BEFORE');
    print_counts(v_shared_cnt_before, 'KAFKA_BEFORE');
    snapshot_table_rows(p_owner, 'CDC_STATS_KAFKA_OFFSET', NULL,
                        v_offset_before, v_offset_cnt_before);
    v_fp_offset_before := table_fingerprint(p_owner, 'CDC_STATS_KAFKA_OFFSET');
    DBMS_OUTPUT.PUT_LINE('OFFSET_BEFORE rows=' || v_offset_cnt_before);

    stage('PRECHECK_WATERMARK_AND_PROTECTED');
    assert_watermark_droppable(p_owner);
    check_protected_objects(p_owner);

    stage('PRECHECK_IDENTITY_RECHECK');
    verify_identity('PRE_WRITE');

    -- ================= 配置表 DDL（DDL 隐式提交，逐步断言） =================
    stage('MIGRATE_CONFIG_DDL_B1_DROP_CK_BATCH');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCH',
      'BATCH_SIZE BETWEEN 1000 AND 1000000', 'BATCH_SIZE');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH',
             'DROP_CK_CDC_STATS_CFG_BATCH');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCH');
    assert_constraint_count(p_owner, c_table, 18);
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B1 constraints=18');

    stage('MIGRATE_CONFIG_DDL_B2_ADD_TEMP_COL');
    IF any_col_count(p_owner, c_table, 'BATCH_SIZE_NEW') <> 0 THEN
      fail('临时列 BATCH_SIZE_NEW 冲突');
    END IF;
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' ADD (BATCH_SIZE_NEW NUMBER(9,0))',
             'ADD_BATCH_SIZE_NEW');
    check_col_def(p_owner, c_table, 'BATCH_SIZE_NEW', 'NUMBER', NULL, 9, 0, 'Y', NULL);
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM (SELECT column_name FROM all_tab_cols WHERE owner = :1 AND table_name = :2 AND hidden_column = ''NO'')'
      INTO v_n USING p_owner, c_table;
    IF v_n <> 13 THEN
      fail('B2 后可见列数不为 13: ' || v_n);
    END IF;
    assert_config_row_count(p_owner, v_expected_rows);
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B2 visible_cols=13 rows=' || v_expected_rows);

    stage('MIGRATE_CONFIG_DDL_B3_COPY_BATCH_SIZE');
    EXECUTE IMMEDIATE 'UPDATE ' || p_owner || '.' || c_table ||
                      ' SET BATCH_SIZE_NEW = BATCH_SIZE';
    v_rows := SQL%ROWCOUNT;
    IF v_rows <> v_expected_rows THEN
      fail('复制 BATCH_SIZE 影响行数不符: actual=' || v_rows ||
           ' expected=' || v_expected_rows);
    END IF;
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE BATCH_SIZE_NEW IS NULL OR BATCH_SIZE_NEW <> BATCH_SIZE'
      INTO v_bad;
    IF v_bad <> 0 THEN
      fail('逐值核对失败: BATCH_SIZE_NEW/BATCH_SIZE 不一致行数=' || v_bad);
    END IF;
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE BATCH_SIZE_NEW <> TRUNC(BATCH_SIZE_NEW) ' ||
      'OR BATCH_SIZE_NEW < -999999999 OR BATCH_SIZE_NEW > 999999999'
      INTO v_bad;
    IF v_bad <> 0 THEN
      fail('临时列数值精度/整数核对失败: count=' || v_bad);
    END IF;
    snapshot_config_preserved(p_owner, c_kafka, v_preserved);
    assert_maps_equal(v_kafka_cfg_before, v_preserved, 'B3_KAFKA_CFG');
    IF v_old_cfg_rows = 1 THEN
      snapshot_config_preserved(p_owner, c_old, v_preserved);
      assert_maps_equal(v_old_cfg_before, v_preserved, 'B3_OLD_CFG');
    END IF;
    COMMIT;
    DBMS_OUTPUT.PUT_LINE('DML_COMMIT action=COPY_BATCH_SIZE rows=' || v_rows);

    stage('MIGRATE_CONFIG_DDL_B4_DROP_OLD_BATCH_COLUMN');
    check_col_def(p_owner, c_table, 'BATCH_SIZE', 'NUMBER', NULL, 10, 0, 'N', '200000');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table || ' DROP COLUMN BATCH_SIZE',
             'DROP_OLD_BATCH_SIZE');
    IF any_col_count(p_owner, c_table, 'BATCH_SIZE') <> 0 THEN
      fail('B4 后旧 BATCH_SIZE 列仍存在');
    END IF;
    check_col_def(p_owner, c_table, 'BATCH_SIZE_NEW', 'NUMBER', NULL, 9, 0, 'Y', NULL);
    get_config_scalar(p_owner, c_kafka, 'BATCH_SIZE_NEW', v_val);
    IF enc(v_val) <> v_kafka_cfg_before('BATCH_SIZE') THEN
      fail('B4 后 Kafka BATCH 值不变性核对失败');
    END IF;
    IF v_old_cfg_rows = 1 THEN
      get_config_scalar(p_owner, c_old, 'BATCH_SIZE_NEW', v_val);
      IF enc(v_val) <> v_old_cfg_before('BATCH_SIZE') THEN
        fail('B4 后旧任务 BATCH 值不变性核对失败');
      END IF;
    END IF;
    assert_constraint_count(p_owner, c_table, 17);
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B4 constraints=17');

    stage('MIGRATE_CONFIG_DDL_B5_RENAME_TEMP_COLUMN');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' RENAME COLUMN BATCH_SIZE_NEW TO BATCH_SIZE',
             'RENAME_BATCH_SIZE_NEW');
    IF any_col_count(p_owner, c_table, 'BATCH_SIZE_NEW') <> 0 THEN
      fail('B5 后 BATCH_SIZE_NEW 列仍存在');
    END IF;
    check_col_def(p_owner, c_table, 'BATCH_SIZE', 'NUMBER', NULL, 9, 0, 'Y', NULL);
    get_config_scalar(p_owner, c_kafka, 'BATCH_SIZE', v_val);
    IF enc(v_val) <> v_kafka_cfg_before('BATCH_SIZE') THEN
      fail('B5 后 Kafka BATCH 值不变性核对失败');
    END IF;
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B5');

    stage('MIGRATE_CONFIG_DDL_B6_DEFAULT_AND_COMMENT_BATCH');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' MODIFY (BATCH_SIZE DEFAULT 5000)',
             'MODIFY_BATCH_SIZE_DEFAULT_5000');
    check_col_def(p_owner, c_table, 'BATCH_SIZE', 'NUMBER', NULL, 9, 0, 'Y', '5000');
    ddl_step('COMMENT ON COLUMN ' || p_owner || '.' || c_table ||
             '.BATCH_SIZE IS ''' || REPLACE(c_batch_comment, '''', '''''') || '''',
             'COMMENT_BATCH_SIZE');
    check_col_comment(p_owner, c_table, 'BATCH_SIZE', c_batch_comment);
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B6');

    stage('MIGRATE_CONFIG_DDL_B7_ADD_FLUSH_INTERVAL');
    IF any_col_count(p_owner, c_table, 'FLUSH_INTERVAL_SECONDS') <> 0 THEN
      fail('新增列 FLUSH_INTERVAL_SECONDS 已存在或冲突');
    END IF;
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' ADD (FLUSH_INTERVAL_SECONDS NUMBER(9,0) DEFAULT 60)',
             'ADD_FLUSH_INTERVAL_SECONDS');
    check_col_def(p_owner, c_table, 'FLUSH_INTERVAL_SECONDS', 'NUMBER', NULL, 9, 0, 'Y', '60');
    assert_config_flush_60(p_owner, 'B7');
    ddl_step('COMMENT ON COLUMN ' || p_owner || '.' || c_table ||
             '.FLUSH_INTERVAL_SECONDS IS ''' || REPLACE(c_flush_comment, '''', '''''') || '''',
             'COMMENT_FLUSH_INTERVAL_SECONDS');
    check_col_comment(p_owner, c_table, 'FLUSH_INTERVAL_SECONDS', c_flush_comment);
    assert_config_row_count(p_owner, v_cfg_rows_before);
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B7 rows=' || v_cfg_rows_before ||
                         ' flush_all_60=YES');

    stage('MIGRATE_CONFIG_DDL_B8_DROP_OLD_CHECKS');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_START_DELAY',
      'STARTUP_DELAY_MINUTES BETWEEN 0 AND 1440', 'STARTUP_DELAY_MINUTES');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' DROP CONSTRAINT CK_CDC_STATS_CFG_START_DELAY',
             'DROP_CK_CDC_STATS_CFG_START_DELAY');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_START_DELAY');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_INTERVAL',
      'SCHEDULE_INTERVAL_MINUTES BETWEEN 1 AND 1440', 'SCHEDULE_INTERVAL_MINUTES');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' DROP CONSTRAINT CK_CDC_STATS_CFG_INTERVAL',
             'DROP_CK_CDC_STATS_CFG_INTERVAL');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_INTERVAL');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_DELAY',
      'SAFETY_DELAY_MINUTES BETWEEN 1 AND 1440', 'SAFETY_DELAY_MINUTES');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' DROP CONSTRAINT CK_CDC_STATS_CFG_DELAY',
             'DROP_CK_CDC_STATS_CFG_DELAY');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_DELAY');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCHES',
      'MAX_BATCHES_PER_RUN BETWEEN 1 AND 100', 'MAX_BATCHES_PER_RUN');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' DROP CONSTRAINT CK_CDC_STATS_CFG_BATCHES',
             'DROP_CK_CDC_STATS_CFG_BATCHES');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_BATCHES');
    check_named_check(p_owner, c_table, 'CK_CDC_STATS_CFG_DURATION',
      'MAX_RUN_DURATION_SECONDS BETWEEN 10 AND 3600', 'MAX_RUN_DURATION_SECONDS');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' DROP CONSTRAINT CK_CDC_STATS_CFG_DURATION',
             'DROP_CK_CDC_STATS_CFG_DURATION');
    assert_constraint_absent_by_name(p_owner, c_table, 'CK_CDC_STATS_CFG_DURATION');
    assert_constraint_count(p_owner, c_table, 12);
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B8 constraints=12');

    stage('MIGRATE_CONFIG_DDL_B9_DROP_OLD_COLUMNS');
    check_col_def(p_owner, c_table, 'STARTUP_DELAY_MINUTES', 'NUMBER', NULL, 6, 0, 'N', '10');
    check_col_def(p_owner, c_table, 'SCHEDULE_INTERVAL_MINUTES', 'NUMBER', NULL, 6, 0, 'N', '60');
    check_col_def(p_owner, c_table, 'SAFETY_DELAY_MINUTES', 'NUMBER', NULL, 6, 0, 'N', '30');
    check_col_def(p_owner, c_table, 'MAX_BATCHES_PER_RUN', 'NUMBER', NULL, 6, 0, 'N', '10');
    check_col_def(p_owner, c_table, 'MAX_RUN_DURATION_SECONDS', 'NUMBER', NULL, 10, 0, 'N', '180');
    ddl_step('ALTER TABLE ' || p_owner || '.' || c_table ||
             ' DROP (STARTUP_DELAY_MINUTES, SCHEDULE_INTERVAL_MINUTES, ' ||
             'SAFETY_DELAY_MINUTES, MAX_BATCHES_PER_RUN, MAX_RUN_DURATION_SECONDS)',
             'DROP_OLD_FIVE_COLUMNS');
    verify_config_final_shape(p_owner, c_pk_name, c_pk_name);
    assert_config_row_count(p_owner, v_cfg_rows_before);
    assert_config_preserved_equal(p_owner, 'B9');
    assert_config_flush_60(p_owner, 'B9');
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=B9 cols=8 constraints=7 rows=' ||
                         v_cfg_rows_before);

    -- ================= 定向清理 =================
    stage('CLEANUP_PRECHECK');
    verify_identity('PRE_CLEANUP');
    assert_config_row_count(p_owner, v_cfg_rows_before);
    assert_config_task_keys(p_owner);
    assert_config_preserved_equal(p_owner, 'CLEANUP_PRE');
    assert_config_flush_60(p_owner, 'CLEANUP_PRE');
    FOR i IN 1 .. 5 LOOP
      check_shared_table_shape(p_owner, v_shared_tables(i));
    END LOOP;
    check_offset_shape(p_owner);
    assert_old_rows_match_manifest(p_owner, 'CLEANUP_PRE');
    assert_other_rows_zero(p_owner, 'CLEANUP_PRE');
    snapshot_all_shared_kafka(p_owner, v_shared_after, v_shared_cnt_after);
    assert_maps_equal(v_shared_before, v_shared_after, 'CLEANUP_PRE_SHARED_KAFKA');
    assert_num_maps_equal(v_shared_cnt_before, v_shared_cnt_after, 'CLEANUP_PRE_KAFKA_COUNTS');
    snapshot_fingerprints(p_owner, v_fp_after);
    assert_fps_equal(v_fp_before, v_fp_after, 'CLEANUP_PRE_FINGERPRINTS');
    snapshot_table_rows(p_owner, 'CDC_STATS_KAFKA_OFFSET', NULL,
                        v_offset_after, v_offset_cnt_after);
    assert_maps_equal(v_offset_before, v_offset_after, 'CLEANUP_PRE_OFFSET');
    v_fp_offset_after := table_fingerprint(p_owner, 'CDC_STATS_KAFKA_OFFSET');
    IF v_fp_offset_after <> v_fp_offset_before THEN
      fail('CLEANUP_PRE CDC_STATS_KAFKA_OFFSET 结构指纹变化');
    END IF;
    assert_watermark_droppable(p_owner);

    stage('CLEANUP_C1_DELETE_OLD_CONFIG_ROW');
    IF v_old_cfg_rows = 1 THEN
      EXECUTE IMMEDIATE
        'DELETE FROM ' || p_owner || '.' || c_table || ' WHERE TASK_CODE = :1'
        USING c_old;
      v_rows := SQL%ROWCOUNT;
      IF v_rows <> 1 THEN
        fail('删除旧配置行影响行数不为 1: actual=' || v_rows ||
             '（未提交，由失败退出回滚）');
      END IF;
      IF count_all_rows(p_owner, c_table) <> 1 THEN
        fail('删除旧配置行后配置表行数不为 1（未提交）');
      END IF;
      IF count_task_rows(p_owner, c_table, c_old) <> 0
         OR count_task_rows(p_owner, c_table, c_kafka) <> 1 THEN
        fail('删除旧配置行后任务键不符（未提交）');
      END IF;
      assert_config_preserved_equal(p_owner, 'C1');
      assert_config_flush_60(p_owner, 'C1');
      COMMIT;
      DBMS_OUTPUT.PUT_LINE('DML_COMMIT action=DELETE_CONFIG_OLD_TASK rows=' || v_rows);
      IF count_task_rows(p_owner, c_table, c_old) <> 0 THEN
        fail('C1 提交后旧配置行仍存在');
      END IF;
      DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C1 config_rows=1 old_config_deleted=1');
    ELSE
      IF count_task_rows(p_owner, c_table, c_old) <> 0 THEN
        fail('C1 前旧配置行核对应为 0（未执行删除）');
      END IF;
      IF count_all_rows(p_owner, c_table) <> 1 THEN
        fail('C1 前配置表行数应为 1（未执行删除）');
      END IF;
      assert_config_preserved_equal(p_owner, 'C1');
      assert_config_flush_60(p_owner, 'C1');
      DBMS_OUTPUT.PUT_LINE('OLD_CONFIG_DELETE_SKIPPED rows=0 expected_old_config_rows=0');
      DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C1 config_rows=1 old_config_deleted=0');
    END IF;

    stage('CLEANUP_C2_DELETE_OLD_SHARED_ROWS');
    delete_old_shared_rows(p_owner);
    assert_old_rows_zero(p_owner, 'C2');
    assert_other_rows_zero(p_owner, 'C2');
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C2 old_shared_rows=0');

    stage('CLEANUP_C3_DROP_WATERMARK');
    assert_watermark_droppable(p_owner);
    ddl_step('DROP TABLE ' || p_owner || '.' || c_wm, 'DROP_TABLE_CDC_STATS_WATERMARK');
    assert_watermark_absent(p_owner);
    DBMS_OUTPUT.PUT_LINE('ASSERT_OK step=C3 watermark_absent=YES');

    -- ================= 最终验证 =================
    stage('FINAL_VERIFY_IDENTITY');
    verify_identity('FINAL');
    stage('FINAL_VERIFY_CONFIG');
    verify_config_final_shape(p_owner, c_pk_name, c_pk_name);
    assert_config_final_data_migrated(p_owner);
    stage('FINAL_VERIFY_SHARED_AND_OFFSET');
    FOR i IN 1 .. 5 LOOP
      check_shared_table_shape(p_owner, v_shared_tables(i));
      check_no_dependencies(p_owner, v_shared_tables(i), 'FINAL_' || v_shared_tables(i));
    END LOOP;
    check_offset_shape(p_owner);
    assert_old_rows_zero(p_owner, 'FINAL');
    assert_other_rows_zero(p_owner, 'FINAL');
    snapshot_all_shared_kafka(p_owner, v_shared_after, v_shared_cnt_after);
    assert_maps_equal(v_shared_before, v_shared_after, 'FINAL_SHARED_KAFKA');
    assert_num_maps_equal(v_shared_cnt_before, v_shared_cnt_after, 'FINAL_KAFKA_COUNTS');
    snapshot_fingerprints(p_owner, v_fp_after);
    assert_fps_equal(v_fp_before, v_fp_after, 'FINAL_FINGERPRINTS');
    snapshot_table_rows(p_owner, 'CDC_STATS_KAFKA_OFFSET', NULL,
                        v_offset_after, v_offset_cnt_after);
    assert_maps_equal(v_offset_before, v_offset_after, 'FINAL_OFFSET');
    v_fp_offset_after := table_fingerprint(p_owner, 'CDC_STATS_KAFKA_OFFSET');
    IF v_fp_offset_after <> v_fp_offset_before THEN
      fail('FINAL CDC_STATS_KAFKA_OFFSET 结构指纹变化');
    END IF;
    assert_watermark_absent(p_owner);
    check_protected_objects(p_owner);
    check_source_text('FINAL');

    DBMS_OUTPUT.PUT_LINE('MIGRATION_001_PROD_IMPACT config_cols=12_to_8 ' ||
      'config_constraints=19_to_7 config_rows=' || v_cfg_rows_before || '_to_1 ' ||
      'old_config_deleted_rows=' || v_old_cfg_rows ||
      ' old_shared_deleted_rows=' || v_total_old_shared ||
      ' watermark_rows=' || v_wm_rows || '_dropped ' ||
      'shared_kafka_tables_compared=' || v_shared_before.COUNT ||
      ' offset_rows_compared=' || v_offset_cnt_before);
    print_counts(v_shared_cnt_after, 'KAFKA_AFTER_FINAL');
    DBMS_OUTPUT.PUT_LINE('OFFSET_AFTER_FINAL rows=' || v_offset_cnt_after);
    DBMS_OUTPUT.PUT_LINE('STATE=MIGRATED');
  END;

  PROCEDURE run_already_complete(p_owner VARCHAR2) IS
    v_tmp t_str_map;
    v_cnt INTEGER;
  BEGIN
    stage('VERIFY_ALREADY_COMPLETE');
    verify_config_final_shape(p_owner, c_pk_name, c_pk_name);
    assert_config_final_data_noop(p_owner);
    init_shared_tables;
    FOR i IN 1 .. 5 LOOP
      check_shared_table_shape(p_owner, v_shared_tables(i));
      check_no_dependencies(p_owner, v_shared_tables(i), 'NOOP_' || v_shared_tables(i));
    END LOOP;
    assert_old_rows_zero(p_owner, 'NOOP');
    assert_other_rows_zero(p_owner, 'NOOP');
    snapshot_all_shared_kafka(p_owner, v_shared_after, v_shared_cnt_after);
    print_counts(v_shared_cnt_after, 'KAFKA_NOOP');
    check_offset_shape(p_owner);
    snapshot_table_rows(p_owner, 'CDC_STATS_KAFKA_OFFSET', NULL, v_tmp, v_cnt);
    DBMS_OUTPUT.PUT_LINE('OFFSET_NOOP rows=' || v_cnt);
    check_no_dependencies(p_owner, c_table, 'NOOP_CONFIG');
    assert_watermark_absent(p_owner);
    check_protected_objects(p_owner);
    check_source_text('NOOP');
    verify_identity('FINAL_NOOP');
    DBMS_OUTPUT.PUT_LINE('STATE=ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES');
  END;

BEGIN
  validate_inputs;
  v_owner := UPPER(v_exp_owner);
  DBMS_OUTPUT.PUT_LINE('RUN task=' || c_task || ' material=' || c_mat_ver ||
                       ' window=' || v_window || ' owner=' || v_owner ||
                       ' expected_cfg_rows=' || v_cfg_rows_before ||
                       ' expected_old_cfg_rows=' || v_old_cfg_rows ||
                       ' expected_old_shared_rows=' || v_total_old_shared ||
                       ' expected_watermark_rows=' || v_wm_rows);
  FOR i IN 1 .. 5 LOOP
    DBMS_OUTPUT.PUT_LINE('APPROVED_EXPECTED_OLD_ROWS table=' ||
      CASE i
        WHEN 1 THEN 'CDC_STATS_CUMULATIVE_OVERVIEW'
        WHEN 2 THEN 'CDC_STATS_DAILY_OVERVIEW'
        WHEN 3 THEN 'CDC_STATS_DIM_CUMULATIVE'
        WHEN 4 THEN 'CDC_STATS_DIM_DAILY'
        ELSE 'CDC_STATS_HOURLY_OVERVIEW'
      END || ' rows=' ||
      v_old_tbl_rows(CASE i
        WHEN 1 THEN 'CDC_STATS_CUMULATIVE_OVERVIEW'
        WHEN 2 THEN 'CDC_STATS_DAILY_OVERVIEW'
        WHEN 3 THEN 'CDC_STATS_DIM_CUMULATIVE'
        WHEN 4 THEN 'CDC_STATS_DIM_DAILY'
        ELSE 'CDC_STATS_HOURLY_OVERVIEW'
      END));
  END LOOP;

  stage('PRECHECK_IDENTITY');
  verify_identity('PRE');

  stage('CLASSIFY_CONFIG_STATE');
  assert_table_valid(v_owner, c_table);
  assert_hidden_zero(v_owner, c_table);
  v_cols.DELETE;
  FOR r IN (
    SELECT column_name
      FROM all_tab_cols
     WHERE owner = v_owner AND table_name = c_table AND hidden_column = 'NO'
  ) LOOP
    v_cols(r.column_name) := r.column_name;
  END LOOP;
  IF v_cols.COUNT = 12
     AND v_cols.EXISTS('TASK_CODE') AND v_cols.EXISTS('TASK_NAME')
     AND v_cols.EXISTS('ENABLED') AND v_cols.EXISTS('STARTUP_DELAY_MINUTES')
     AND v_cols.EXISTS('SCHEDULE_INTERVAL_MINUTES') AND v_cols.EXISTS('SAFETY_DELAY_MINUTES')
     AND v_cols.EXISTS('BATCH_SIZE') AND v_cols.EXISTS('MAX_BATCHES_PER_RUN')
     AND v_cols.EXISTS('MAX_RUN_DURATION_SECONDS') AND v_cols.EXISTS('CREATE_TIME')
     AND v_cols.EXISTS('UPDATE_TIME') AND v_cols.EXISTS('UPDATED_BY') THEN
    v_state := 'INITIAL';
  ELSIF v_cols.COUNT = 8
     AND v_cols.EXISTS('TASK_CODE') AND v_cols.EXISTS('TASK_NAME')
     AND v_cols.EXISTS('ENABLED') AND v_cols.EXISTS('BATCH_SIZE')
     AND v_cols.EXISTS('FLUSH_INTERVAL_SECONDS') AND v_cols.EXISTS('CREATE_TIME')
     AND v_cols.EXISTS('UPDATE_TIME') AND v_cols.EXISTS('UPDATED_BY') THEN
    v_state := 'FINAL';
  ELSE
    fail('配置表处于部分完成/目标不符状态（可能临时列残留或旧列未删），' ||
         '按 BACKUP-RECOVERY.md 人工处置，不自动续删/重试; cols=' || v_cols.COUNT);
  END IF;
  DBMS_OUTPUT.PUT_LINE('STATE_CLASSIFIED=' || v_state || ' visible_cols=' || v_cols.COUNT);

  IF v_state = 'FINAL' THEN
    run_already_complete(v_owner);
  ELSE
    run_migration(v_owner);
  END IF;
END;
/

PROMPT === PRODUCTION MIGRATION SUCCESS MARKER (must appear exactly once) ===
PROMPT MIGRATION_001_PROD_SUCCESS_MARKER
EXIT 0
