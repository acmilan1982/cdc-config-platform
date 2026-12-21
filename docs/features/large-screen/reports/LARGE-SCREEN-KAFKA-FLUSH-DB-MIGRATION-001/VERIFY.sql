-- ============================================================================
-- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1（步骤 2 离线修订交付件）
-- 文件：VERIFY.sql（独立只读核验脚本，R1 精简版：PRE / POST_FIRST / RECHECK）
-- 状态：PENDING_APPROVAL（仅审批材料；本文件仅执行 SELECT/字典查询与只读判断）
-- 材料版本：MIGRATION-001-VERIFY-R1-20261221
-- 只读声明：本脚本不含 INSERT/UPDATE/DELETE/MERGE/DDL/COMMIT/ROLLBACK，
--       不调用写库过程，不连接其他环境，不保存连接凭据，不控制服务，不重置业务值。
-- 模式（必须明确输入其一，其他文本/空值/空白一律失败）：
--       PRE         迁移前只读核验：初始 12 列结构、依赖集中核查、配置/共享表/水位表
--                   归属与清单、精度适配、打印迁移前配置基准、可选导出有序无损快照。
--                   仅证明迁移前只读状态，不证明迁移已完成，不输出整体 PASS。
--       POST_FIRST  首次迁移后只读核验：最终 8 列结构、旧行/水位表不存在、五表旧任务
--                   0、写入间隔=60，并将 Kafka 行保留字段与“独立核准的迁移前基准”
--                   实际逐字段比对（开发库批量必须 1000）；要求外部快照比对已确认 YES，
--                   输出 POST_FIRST 通过标识。该通过依赖输入基准与外部证据真实性。
--       RECHECK     日常只读复核：最终结构/归属/旧行 0/水位表不存在，仅观察并打印
--                   当前 Kafka 配置与写入间隔，允许运维后续调整，不比对基准、不重置，
--                   不输出整体 PASS。
-- 输入参数（全部必填；先拒绝 NULL/空白/首尾空白/非法字符/非法格式）：
--       VERIFY_MODE：PRE 或 POST_FIRST 或 RECHECK。
--       身份参数（须与在线实际一致，任一不符即失败）：
--         EXPECTED_CONNECT_IDENTIFIER（host:port/service，可带或不带前导 //）、
--         EXPECTED_DB_NAME、EXPECTED_INSTANCE_NAME、EXPECTED_SERVICE_NAME、
--         EXPECTED_CON_NAME、EXPECTED_SESSION_USER、EXPECTED_CURRENT_SCHEMA、
--         EXPECTED_TABLE_OWNER（须等于 EXPECTED_CURRENT_SCHEMA，对象按当前 Schema
--         无限定名访问）、EXPECTED_DB_VERSION_PREFIX（19 系列数字版本前缀）。
--       独立核准清单（非负整数 0-999999999）：
--         EXPECTED_OLD_CONFIG_ROWS（0 或 1）、EXPECTED_OLD_CUM_ROWS、
--         EXPECTED_OLD_DAILY_ROWS、EXPECTED_OLD_DIM_CUM_ROWS、
--         EXPECTED_OLD_DIM_DAILY_ROWS、EXPECTED_OLD_HOURLY_ROWS、EXPECTED_WATERMARK_ROWS。
--         POST_FIRST/RECHECK 要求上述旧行/水位清单全部为 0；
--         开发库连接标识下五表旧任务与水位清单必须为 0，PRE 旧配置清单必须为 1。
--       迁移前基准期望（仅 POST_FIRST 必填，PRE/RECHECK 必须明确输入 NA）：
--         EXPECTED_KAFKA_TASK_NAME、EXPECTED_KAFKA_ENABLED（0/1）、
--         EXPECTED_KAFKA_BATCH_SIZE（整数，开发库必须 1000）、
--         EXPECTED_KAFKA_CREATE_TIME、EXPECTED_KAFKA_UPDATE_TIME
--         （YYYY-MM-DD HH24:MI:SS）、EXPECTED_KAFKA_UPDATED_BY（无值用 <NULL>）。
--       外部证据：
--         CONFIRM_EXTERNAL_SNAPSHOT_MATCH：PRE 必须 NA；POST_FIRST 必须 YES；
--         RECHECK 为 YES 或 NA。
--         EXTERNAL_SNAPSHOT_COMPARE_REF：受限目录内相对路径引用（无前导/、无..）；
--         confirm=YES 时必填有效引用，PRE 或 confirm=NA 时必须明确输入 NA。
--         SNAPSHOT_EXPORT：YES 或 NO；YES 时向 SPOOL 输出有序无损快照行：
--         SNAP_CONFIG|KAFKA|...、PRE 旧配置存在时 SNAP_CONFIG|OLD|...、
--         SNAP_KAFKA|<表>|...（五表 Kafka 行按主键排序，全列编码）、
--         SNAP_OFFSET|CDC_STATS_KAFKA_OFFSET|...（按主键排序，全列编码）。
--         离线 diff/cmp 操作与失败判定见 BACKUP-RECOVERY.md。
-- 变量约定：ACCEPT 定义替换变量，仅在严格校验后作为字面值读入 PL/SQL；
--       所有 SQL 均为固定文本，不把输入或属主拼接为动态 SQL（flush/水位/元数据
--       动态查询均为固定字面量）；直接执行时不出现 Enter value for 误提示。
-- 成功判定（全部满足）：独立新会话；退出码 0；日志无 ORA-/PLS-/SP2- 错误且无
--       未定义变量/Enter value for 提示；对应模式成功标识恰好出现一次：
--       PRE: MIGRATION_001_VERIFY_PRE_OK_MARKER
--       POST_FIRST: MIGRATION_001_VERIFY_POST_FIRST_PASS_MARKER
--       RECHECK: MIGRATION_001_VERIFY_RECHECK_OK_MARKER
-- 证明边界：只读核验只能证明当前库内结构与数据；前后快照的逐键逐值一致性由
--       外部受限目录离线比对证明，操作者必须据实确认；缺少基准或外部证据时
--       不得认定 POST_FIRST 通过。SP2- 客户端错误不触发 WHENEVER，必须检查日志。
-- 失败语义：任一断言失败抛 ORA-20001，由 WHENEVER SQLERROR 非零退出且不输出标识。
-- 调用方式（不保存凭据）：以批准账号按批准端点连接 SQL*Plus 独立新会话并 SPOOL，
--       执行 @<本文件路径>/VERIFY.sql，按提示输入上述参数；退出码 0=成功，
--       2=OS 错误，3=SQL/PLSQL 错误；失败后停止，不得省略参数或改写脚本绕过。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 4000
SET PAGESIZE 100
SET TRIMSPOOL ON
SET DEFINE ON
WHENEVER OSERROR EXIT 2
WHENEVER SQLERROR EXIT 3

ACCEPT VERIFY_MODE CHAR PROMPT 'VERIFY_MODE (PRE/POST_FIRST/RECHECK): '
ACCEPT EXPECTED_CONNECT_IDENTIFIER CHAR PROMPT 'EXPECTED_CONNECT_IDENTIFIER (host:port/service): '
ACCEPT EXPECTED_DB_NAME CHAR PROMPT 'EXPECTED_DB_NAME: '
ACCEPT EXPECTED_INSTANCE_NAME CHAR PROMPT 'EXPECTED_INSTANCE_NAME: '
ACCEPT EXPECTED_SERVICE_NAME CHAR PROMPT 'EXPECTED_SERVICE_NAME: '
ACCEPT EXPECTED_CON_NAME CHAR PROMPT 'EXPECTED_CON_NAME: '
ACCEPT EXPECTED_SESSION_USER CHAR PROMPT 'EXPECTED_SESSION_USER: '
ACCEPT EXPECTED_CURRENT_SCHEMA CHAR PROMPT 'EXPECTED_CURRENT_SCHEMA: '
ACCEPT EXPECTED_TABLE_OWNER CHAR PROMPT 'EXPECTED_TABLE_OWNER (must equal current schema): '
ACCEPT EXPECTED_DB_VERSION_PREFIX CHAR PROMPT 'EXPECTED_DB_VERSION_PREFIX (e.g. 19 or 19.3.0): '
ACCEPT EXPECTED_OLD_CONFIG_ROWS CHAR PROMPT 'EXPECTED_OLD_CONFIG_ROWS (0 or 1): '
ACCEPT EXPECTED_OLD_CUM_ROWS CHAR PROMPT 'EXPECTED_OLD_CUM_ROWS: '
ACCEPT EXPECTED_OLD_DAILY_ROWS CHAR PROMPT 'EXPECTED_OLD_DAILY_ROWS: '
ACCEPT EXPECTED_OLD_DIM_CUM_ROWS CHAR PROMPT 'EXPECTED_OLD_DIM_CUM_ROWS: '
ACCEPT EXPECTED_OLD_DIM_DAILY_ROWS CHAR PROMPT 'EXPECTED_OLD_DIM_DAILY_ROWS: '
ACCEPT EXPECTED_OLD_HOURLY_ROWS CHAR PROMPT 'EXPECTED_OLD_HOURLY_ROWS: '
ACCEPT EXPECTED_WATERMARK_ROWS CHAR PROMPT 'EXPECTED_WATERMARK_ROWS: '
ACCEPT EXPECTED_KAFKA_TASK_NAME CHAR PROMPT 'EXPECTED_KAFKA_TASK_NAME (POST_FIRST only, else NA): '
ACCEPT EXPECTED_KAFKA_ENABLED CHAR PROMPT 'EXPECTED_KAFKA_ENABLED (0/1, POST_FIRST only, else NA): '
ACCEPT EXPECTED_KAFKA_BATCH_SIZE CHAR PROMPT 'EXPECTED_KAFKA_BATCH_SIZE (POST_FIRST only, else NA): '
ACCEPT EXPECTED_KAFKA_CREATE_TIME CHAR PROMPT 'EXPECTED_KAFKA_CREATE_TIME (YYYY-MM-DD HH24:MI:SS, else NA): '
ACCEPT EXPECTED_KAFKA_UPDATE_TIME CHAR PROMPT 'EXPECTED_KAFKA_UPDATE_TIME (YYYY-MM-DD HH24:MI:SS, else NA): '
ACCEPT EXPECTED_KAFKA_UPDATED_BY CHAR PROMPT 'EXPECTED_KAFKA_UPDATED_BY (value or <NULL>, else NA): '
ACCEPT CONFIRM_EXTERNAL_SNAPSHOT_MATCH CHAR PROMPT 'CONFIRM_EXTERNAL_SNAPSHOT_MATCH (YES/NA): '
ACCEPT EXTERNAL_SNAPSHOT_COMPARE_REF CHAR PROMPT 'EXTERNAL_SNAPSHOT_COMPARE_REF (relative ref or NA): '
ACCEPT SNAPSHOT_EXPORT CHAR PROMPT 'SNAPSHOT_EXPORT (YES/NO): '

DECLARE
  c_task CONSTANT VARCHAR2(64) := 'LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1';
  c_mat_ver CONSTANT VARCHAR2(64) := 'MIGRATION-001-VERIFY-R1-20261221';
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  c_dev_conn CONSTANT VARCHAR2(256) := '192.168.174.65:1521/PROD.ENMOTECH.COM';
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

  TYPE t_num_map IS TABLE OF NUMBER INDEX BY VARCHAR2(4000);
  TYPE t_str_list IS TABLE OF VARCHAR2(128) INDEX BY BINARY_INTEGER;

  v_mode VARCHAR2(32);
  v_is_dev BOOLEAN := FALSE;
  v_owner VARCHAR2(128);
  v_exp_conn_raw VARCHAR2(512);
  v_exp_conn VARCHAR2(512);
  v_exp_db VARCHAR2(128);
  v_exp_inst VARCHAR2(128);
  v_exp_svc VARCHAR2(256);
  v_exp_con VARCHAR2(128);
  v_exp_user VARCHAR2(128);
  v_exp_schema VARCHAR2(128);
  v_exp_ver VARCHAR2(64);
  v_old_cfg_rows NUMBER;
  v_old_tbl_rows t_num_map;
  v_total_old_shared NUMBER;
  v_wm_rows NUMBER;
  v_base_task_name VARCHAR2(4000);
  v_base_enabled VARCHAR2(4000);
  v_base_batch VARCHAR2(4000);
  v_base_ct VARCHAR2(4000);
  v_base_ut VARCHAR2(4000);
  v_base_ub VARCHAR2(4000);
  v_base_line VARCHAR2(4000);
  v_conf_snapshot VARCHAR2(16);
  v_snap_ref VARCHAR2(4000);
  v_snap_ref_raw VARCHAR2(4000);
  v_snapshot_export VARCHAR2(16);
  v_shared_tables t_str_list;
  v_actual VARCHAR2(4000);
  v_flush NUMBER;
  v_n NUMBER;

  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[VERIFY-001] ' || SUBSTR(p_msg, 1, 1500));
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

  FUNCTION check_clean(p_label VARCHAR2, p_raw VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_raw IS NULL OR TRIM(p_raw) IS NULL THEN
      fail(p_label || ' 缺失或空白（不接受 NULL/空串/纯空白）');
    END IF;
    IF p_raw <> TRIM(p_raw) THEN
      fail(p_label || ' 含首尾空白');
    END IF;
    IF INSTR(p_raw, CHR(10)) > 0 OR INSTR(p_raw, CHR(13)) > 0
       OR INSTR(p_raw, CHR(9)) > 0 OR INSTR(p_raw, '''') > 0 THEN
      fail(p_label || ' 含非法字符（单引号/换行/回车/制表符）');
    END IF;
    RETURN p_raw;
  END;

  FUNCTION check_token(p_label VARCHAR2, p_raw VARCHAR2, p_regex VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := UPPER(check_clean(p_label, p_raw));
  BEGIN
    IF NOT REGEXP_LIKE(v, p_regex) THEN
      fail(p_label || ' 格式非法');
    END IF;
    RETURN v;
  END;

  FUNCTION parse_count(p_label VARCHAR2, p_raw VARCHAR2) RETURN NUMBER IS
    v VARCHAR2(4000) := check_clean(p_label, p_raw);
  BEGIN
    IF NOT REGEXP_LIKE(v, '^[0-9]{1,9}$') THEN
      fail(p_label || ' 格式非法（仅允许 0-999999999 的十进制非负整数）');
    END IF;
    RETURN TO_NUMBER(v);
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

  FUNCTION exp_enc(p_txt VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_txt IS NULL THEN RETURN 'N'; END IF;
    RETURN 'V' || TO_CHAR(LENGTH(p_txt)) || ':' || p_txt;
  END;

  PROCEDURE req_na(p_label VARCHAR2, p_raw VARCHAR2) IS
  BEGIN
    IF p_raw IS NULL OR p_raw <> 'NA' THEN
      fail(p_label || ' 当前模式必须明确输入 NA（拒绝 NULL/空白/其他值）');
    END IF;
  END;

  FUNCTION norm_batch(p_label VARCHAR2, p_raw VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := check_clean(p_label, p_raw);
    n NUMBER;
  BEGIN
    IF UPPER(v) = 'NA' OR UPPER(v) = '<NULL>' THEN
      fail(p_label || ' 必须为整数，不允许 NA 或 <NULL> 哨兵');
    END IF;
    IF NOT REGEXP_LIKE(v, '^-?[0-9]{1,9}$') THEN
      fail(p_label || ' 格式非法（仅允许十进制整数）');
    END IF;
    n := TO_NUMBER(v);
    IF n < -999999999 OR n > 999999999 THEN
      fail(p_label || ' 超出 NUMBER(9,0) 范围');
    END IF;
    RETURN TO_CHAR(n);
  END;

  FUNCTION norm_datetime(p_label VARCHAR2, p_raw VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := check_clean(p_label, p_raw);
    v_dt DATE;
  BEGIN
    IF UPPER(v) = 'NA' OR UPPER(v) = '<NULL>' THEN
      fail(p_label || ' 必须为日期时间，不允许 NA 或 <NULL> 哨兵');
    END IF;
    IF NOT REGEXP_LIKE(v, '^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}$') THEN
      fail(p_label || ' 格式非法（需 YYYY-MM-DD HH24:MI:SS）');
    END IF;
    BEGIN
      v_dt := TO_DATE(v, 'YYYY-MM-DD HH24:MI:SS');
    EXCEPTION
      WHEN OTHERS THEN
        fail(p_label || ' 非法日期时间');
    END;
    IF TO_CHAR(v_dt, 'YYYY-MM-DD HH24:MI:SS') <> v THEN
      fail(p_label || ' 日期时间非规范往返格式');
    END IF;
    RETURN v;
  END;

  FUNCTION norm_enabled(p_label VARCHAR2, p_raw VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := check_clean(p_label, p_raw);
  BEGIN
    IF v <> '0' AND v <> '1' THEN
      fail(p_label || ' 仅允许 0 或 1');
    END IF;
    RETURN v;
  END;

  FUNCTION norm_text(p_label VARCHAR2, p_raw VARCHAR2, p_max_len NUMBER) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := check_clean(p_label, p_raw);
  BEGIN
    IF UPPER(v) = 'NA' THEN
      fail(p_label || ' 必填基准值不允许 NA');
    END IF;
    IF LENGTH(v) > p_max_len THEN
      fail(p_label || ' 长度超出 ' || p_max_len);
    END IF;
    RETURN v;
  END;

  FUNCTION norm_updated_by(p_label VARCHAR2, p_raw VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000);
  BEGIN
    IF p_raw IS NULL OR TRIM(p_raw) IS NULL OR p_raw <> TRIM(p_raw) THEN
      fail(p_label || ' 缺失/空白/含首尾空白（无值请明确输入 <NULL>）');
    END IF;
    IF p_raw = '<NULL>' THEN RETURN NULL; END IF;
    v := check_clean(p_label, p_raw);
    IF UPPER(v) = 'NA' THEN
      fail(p_label || ' 必填基准值不允许 NA');
    END IF;
    IF LENGTH(v) > 64 THEN
      fail(p_label || ' 长度超出 64');
    END IF;
    RETURN v;
  END;

  FUNCTION valid_snapshot_ref(p_label VARCHAR2, p_raw VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := check_clean(p_label, p_raw);
  BEGIN
    IF UPPER(v) = 'NA' THEN
      fail(p_label || ' confirm=YES 时必须提供有效相对路径引用，不能为 NA');
    END IF;
    IF LENGTH(v) > 200 THEN
      fail(p_label || ' 长度超出 200');
    END IF;
    IF SUBSTR(v, 1, 1) = '/' OR INSTR(v, '..') > 0 OR INSTR(v, '//') > 0
       OR SUBSTR(v, LENGTH(v), 1) = '/' THEN
      fail(p_label || ' 必须为受限目录内相对路径（无前导/、无..、无//、无尾/）');
    END IF;
    IF NOT REGEXP_LIKE(v, '^[A-Za-z0-9._/-]+$') THEN
      fail(p_label || ' 仅允许字母数字点下划线连字符斜杠');
    END IF;
    RETURN v;
  END;

  PROCEDURE init_shared IS
  BEGIN
    v_shared_tables(1) := 'CDC_STATS_CUMULATIVE_OVERVIEW';
    v_shared_tables(2) := 'CDC_STATS_DAILY_OVERVIEW';
    v_shared_tables(3) := 'CDC_STATS_DIM_CUMULATIVE';
    v_shared_tables(4) := 'CDC_STATS_DIM_DAILY';
    v_shared_tables(5) := 'CDC_STATS_HOURLY_OVERVIEW';
  END;

  PROCEDURE validate_inputs IS
  BEGIN
    v_mode := check_token('VERIFY_MODE', '&VERIFY_MODE', '^(PRE|POST_FIRST|RECHECK)$');
    v_exp_conn_raw := check_clean('EXPECTED_CONNECT_IDENTIFIER', '&EXPECTED_CONNECT_IDENTIFIER');
    IF NOT REGEXP_LIKE(v_exp_conn_raw, '^[A-Za-z0-9._:/@-]{3,256}$') THEN
      fail('EXPECTED_CONNECT_IDENTIFIER 格式非法');
    END IF;
    v_exp_conn := norm_conn(v_exp_conn_raw);
    IF v_exp_conn IS NULL OR NOT REGEXP_LIKE(v_exp_conn, '^[A-Z0-9._:-]+/[A-Z0-9._-]+$') THEN
      fail('EXPECTED_CONNECT_IDENTIFIER 规范化后格式非法（需 host:port/service）');
    END IF;
    v_exp_db := check_token('EXPECTED_DB_NAME', '&EXPECTED_DB_NAME',
      '^[A-Z][A-Z0-9_$#]{0,127}$');
    v_exp_inst := check_token('EXPECTED_INSTANCE_NAME', '&EXPECTED_INSTANCE_NAME',
      '^[A-Z][A-Z0-9_$#]{0,127}$');
    v_exp_svc := check_token('EXPECTED_SERVICE_NAME', '&EXPECTED_SERVICE_NAME',
      '^[A-Z][A-Z0-9._-]{0,255}$');
    v_exp_con := check_token('EXPECTED_CON_NAME', '&EXPECTED_CON_NAME',
      '^[A-Z][A-Z0-9_$#]{0,127}$');
    v_exp_user := check_token('EXPECTED_SESSION_USER', '&EXPECTED_SESSION_USER',
      '^[A-Z][A-Z0-9_$#]{0,127}$');
    v_exp_schema := check_token('EXPECTED_CURRENT_SCHEMA', '&EXPECTED_CURRENT_SCHEMA',
      '^[A-Z][A-Z0-9_$#]{0,127}$');
    v_owner := check_token('EXPECTED_TABLE_OWNER', '&EXPECTED_TABLE_OWNER',
      '^[A-Z][A-Z0-9_$#]{0,127}$');
    IF v_owner <> v_exp_schema THEN
      fail('EXPECTED_TABLE_OWNER 必须等于 EXPECTED_CURRENT_SCHEMA');
    END IF;
    v_exp_ver := check_clean('EXPECTED_DB_VERSION_PREFIX', '&EXPECTED_DB_VERSION_PREFIX');
    IF NOT REGEXP_LIKE(v_exp_ver, '^19(\.[0-9]{1,2}){0,4}$') THEN
      fail('EXPECTED_DB_VERSION_PREFIX 格式非法（仅 19 系列数字版本前缀）');
    END IF;

    v_old_cfg_rows := parse_count('EXPECTED_OLD_CONFIG_ROWS', '&EXPECTED_OLD_CONFIG_ROWS');
    IF v_old_cfg_rows NOT IN (0, 1) THEN
      fail('EXPECTED_OLD_CONFIG_ROWS 仅允许 0 或 1');
    END IF;
    v_old_tbl_rows.DELETE;
    v_old_tbl_rows('CDC_STATS_CUMULATIVE_OVERVIEW') :=
      parse_count('EXPECTED_OLD_CUM_ROWS', '&EXPECTED_OLD_CUM_ROWS');
    v_old_tbl_rows('CDC_STATS_DAILY_OVERVIEW') :=
      parse_count('EXPECTED_OLD_DAILY_ROWS', '&EXPECTED_OLD_DAILY_ROWS');
    v_old_tbl_rows('CDC_STATS_DIM_CUMULATIVE') :=
      parse_count('EXPECTED_OLD_DIM_CUM_ROWS', '&EXPECTED_OLD_DIM_CUM_ROWS');
    v_old_tbl_rows('CDC_STATS_DIM_DAILY') :=
      parse_count('EXPECTED_OLD_DIM_DAILY_ROWS', '&EXPECTED_OLD_DIM_DAILY_ROWS');
    v_old_tbl_rows('CDC_STATS_HOURLY_OVERVIEW') :=
      parse_count('EXPECTED_OLD_HOURLY_ROWS', '&EXPECTED_OLD_HOURLY_ROWS');
    v_wm_rows := parse_count('EXPECTED_WATERMARK_ROWS', '&EXPECTED_WATERMARK_ROWS');
    v_total_old_shared := v_old_tbl_rows('CDC_STATS_CUMULATIVE_OVERVIEW') +
                          v_old_tbl_rows('CDC_STATS_DAILY_OVERVIEW') +
                          v_old_tbl_rows('CDC_STATS_DIM_CUMULATIVE') +
                          v_old_tbl_rows('CDC_STATS_DIM_DAILY') +
                          v_old_tbl_rows('CDC_STATS_HOURLY_OVERVIEW');

    IF v_mode IN ('POST_FIRST', 'RECHECK') THEN
      IF v_old_cfg_rows <> 0 OR v_total_old_shared <> 0 OR v_wm_rows <> 0 THEN
        fail('POST_FIRST/RECHECK 清单要求旧配置行/五表旧任务行/水位行全部为 0');
      END IF;
    END IF;
    v_is_dev := (v_exp_conn = c_dev_conn);
    IF v_is_dev THEN
      IF v_total_old_shared <> 0 THEN
        fail('开发库五张共享表旧任务行清单必须为 0（非零即停）');
      END IF;
      IF v_wm_rows <> 0 THEN
        fail('开发库水位表只允许空表，清单必须为 0');
      END IF;
      IF v_mode = 'PRE' AND v_old_cfg_rows <> 1 THEN
        fail('开发库 PRE 清单要求 EXPECTED_OLD_CONFIG_ROWS=1');
      END IF;
    END IF;

    v_conf_snapshot := check_token('CONFIRM_EXTERNAL_SNAPSHOT_MATCH',
      '&CONFIRM_EXTERNAL_SNAPSHOT_MATCH', '^(YES|NA)$');
    v_snap_ref_raw := '&EXTERNAL_SNAPSHOT_COMPARE_REF';
    IF v_mode = 'PRE' THEN
      IF v_conf_snapshot <> 'NA' THEN
        fail('PRE 模式 CONFIRM_EXTERNAL_SNAPSHOT_MATCH 必须为 NA');
      END IF;
      IF v_snap_ref_raw IS NULL OR v_snap_ref_raw <> 'NA' THEN
        fail('PRE 模式 EXTERNAL_SNAPSHOT_COMPARE_REF 必须明确输入 NA');
      END IF;
      v_snap_ref := 'NA';
    ELSIF v_mode = 'POST_FIRST' THEN
      IF v_conf_snapshot <> 'YES' THEN
        fail('POST_FIRST 必须确认外部快照比对结果为 YES（缺少证据不得通过）');
      END IF;
      v_snap_ref := valid_snapshot_ref('EXTERNAL_SNAPSHOT_COMPARE_REF',
        '&EXTERNAL_SNAPSHOT_COMPARE_REF');
    ELSE
      IF v_conf_snapshot = 'YES' THEN
        v_snap_ref := valid_snapshot_ref('EXTERNAL_SNAPSHOT_COMPARE_REF',
          '&EXTERNAL_SNAPSHOT_COMPARE_REF');
      ELSE
        IF v_snap_ref_raw IS NULL OR v_snap_ref_raw <> 'NA' THEN
          fail('RECHECK confirm=NA 时 EXTERNAL_SNAPSHOT_COMPARE_REF 必须明确输入 NA');
        END IF;
        v_snap_ref := 'NA';
      END IF;
    END IF;
    v_snapshot_export := check_token('SNAPSHOT_EXPORT', '&SNAPSHOT_EXPORT', '^(YES|NO)$');

    IF v_mode = 'POST_FIRST' THEN
      v_base_task_name := norm_text('EXPECTED_KAFKA_TASK_NAME',
        '&EXPECTED_KAFKA_TASK_NAME', 128);
      v_base_enabled := norm_enabled('EXPECTED_KAFKA_ENABLED', '&EXPECTED_KAFKA_ENABLED');
      v_base_batch := norm_batch('EXPECTED_KAFKA_BATCH_SIZE', '&EXPECTED_KAFKA_BATCH_SIZE');
      IF v_is_dev AND v_base_batch <> '1000' THEN
        fail('开发库 POST_FIRST 基准批量必须为 1000');
      END IF;
      v_base_ct := norm_datetime('EXPECTED_KAFKA_CREATE_TIME', '&EXPECTED_KAFKA_CREATE_TIME');
      v_base_ut := norm_datetime('EXPECTED_KAFKA_UPDATE_TIME', '&EXPECTED_KAFKA_UPDATE_TIME');
      v_base_ub := norm_updated_by('EXPECTED_KAFKA_UPDATED_BY', '&EXPECTED_KAFKA_UPDATED_BY');
      v_base_line := 'TASK_NAME=' || exp_enc(v_base_task_name) ||
        '|ENABLED=' || exp_enc(v_base_enabled) ||
        '|BATCH_SIZE=' || exp_enc(v_base_batch) ||
        '|CREATE_TIME=' || exp_enc(v_base_ct) ||
        '|UPDATE_TIME=' || exp_enc(v_base_ut) ||
        '|UPDATED_BY=' || exp_enc(v_base_ub);
    ELSE
      req_na('EXPECTED_KAFKA_TASK_NAME', '&EXPECTED_KAFKA_TASK_NAME');
      req_na('EXPECTED_KAFKA_ENABLED', '&EXPECTED_KAFKA_ENABLED');
      req_na('EXPECTED_KAFKA_BATCH_SIZE', '&EXPECTED_KAFKA_BATCH_SIZE');
      req_na('EXPECTED_KAFKA_CREATE_TIME', '&EXPECTED_KAFKA_CREATE_TIME');
      req_na('EXPECTED_KAFKA_UPDATE_TIME', '&EXPECTED_KAFKA_UPDATE_TIME');
      req_na('EXPECTED_KAFKA_UPDATED_BY', '&EXPECTED_KAFKA_UPDATED_BY');
      v_base_line := NULL;
    END IF;
    DBMS_OUTPUT.PUT_LINE('INPUTS_OK mode=' || v_mode || ' owner=' || v_owner ||
      ' old_cfg=' || v_old_cfg_rows || ' old_shared=' || v_total_old_shared ||
      ' wm=' || v_wm_rows || ' snapshot_export=' || v_snapshot_export ||
      ' confirm=' || v_conf_snapshot || ' ref=' || v_snap_ref);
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
    v_mode_db VARCHAR2(128);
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
    SELECT name, open_mode, database_role INTO v_dbn, v_mode_db, v_role FROM v$database;
    SELECT instance_name, version, status INTO v_inst, v_ver, v_st FROM v$instance;
    v_dbn_ctx := SYS_CONTEXT('USERENV', 'DB_NAME');
    v_inst_ctx := SYS_CONTEXT('USERENV', 'INSTANCE_NAME');
    v_svc := SYS_CONTEXT('USERENV', 'SERVICE_NAME');
    v_con := SYS_CONTEXT('USERENV', 'CON_NAME');
    v_usr := SYS_CONTEXT('USERENV', 'SESSION_USER');
    v_sch := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');
    IF v_dbn IS NULL OR v_dbn_ctx IS NULL
       OR UPPER(v_dbn) <> v_exp_db OR UPPER(v_dbn_ctx) <> v_exp_db THEN
      fail('DB_NAME 不符: v$database=' || NVL(v_dbn, '<NULL>') ||
           ' USERENV=' || NVL(v_dbn_ctx, '<NULL>') || ' expected=' || v_exp_db);
    END IF;
    IF v_inst IS NULL OR v_inst_ctx IS NULL
       OR UPPER(v_inst) <> v_exp_inst OR UPPER(v_inst_ctx) <> v_exp_inst THEN
      fail('实例名不符: v$instance=' || NVL(v_inst, '<NULL>') ||
           ' USERENV=' || NVL(v_inst_ctx, '<NULL>') || ' expected=' || v_exp_inst);
    END IF;
    IF v_svc IS NULL OR UPPER(v_svc) <> v_exp_svc THEN
      fail('SERVICE_NAME 不符: ' || NVL(v_svc, '<NULL>') || ' expected=' || v_exp_svc);
    END IF;
    IF v_con IS NULL OR UPPER(v_con) <> v_exp_con THEN
      fail('CON_NAME 不符: ' || NVL(v_con, '<NULL>') || ' expected=' || v_exp_con);
    END IF;
    IF v_usr IS NULL OR UPPER(v_usr) <> v_exp_user THEN
      fail('会话用户不符: ' || NVL(v_usr, '<NULL>') || ' expected=' || v_exp_user);
    END IF;
    IF v_sch IS NULL OR UPPER(v_sch) <> v_owner THEN
      fail('当前 Schema 与属主不符: current=' || NVL(v_sch, '<NULL>') ||
           ' owner=' || v_owner);
    END IF;
    IF v_mode_db IS NULL OR v_mode_db <> 'READ WRITE' THEN fail('数据库非 READ WRITE'); END IF;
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

  PROCEDURE assert_watermark_absent IS
    v_c INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_c FROM all_objects WHERE owner = v_owner AND object_name = c_wm;
    IF v_c <> 0 THEN fail('CDC_STATS_WATERMARK 对象仍存在: count=' || v_c); END IF;
    SELECT COUNT(*) INTO v_c FROM all_tables WHERE owner = v_owner AND table_name = c_wm;
    IF v_c <> 0 THEN fail('CDC_STATS_WATERMARK 表仍存在: count=' || v_c); END IF;
    DBMS_OUTPUT.PUT_LINE('WATERMARK_ABSENT_OK');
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
    WHEN NO_DATA_FOUND THEN fail('配置行不存在: ' || p_task);
    WHEN TOO_MANY_ROWS THEN fail('配置行重复: ' || p_task);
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

  PROCEDURE check_shared_ownership(p_label VARCHAR2) IS
    v_total INTEGER;
    v_old_n INTEGER;
    v_kafka_n INTEGER;
    v_unknown INTEGER;
  BEGIN
    FOR i IN 1 .. 5 LOOP
      shared_counts(v_shared_tables(i), v_total, v_old_n, v_kafka_n, v_unknown);
      IF v_unknown <> 0 THEN
        fail(p_label || ' 共享表存在空/未知任务行: ' || v_shared_tables(i) ||
             ' rows=' || v_unknown);
      END IF;
      IF v_old_n <> v_old_tbl_rows(v_shared_tables(i)) THEN
        fail(p_label || ' 共享表旧任务行与核准清单不符: ' || v_shared_tables(i) ||
             ' actual=' || v_old_n || ' expected=' || v_old_tbl_rows(v_shared_tables(i)));
      END IF;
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
      fail('BATCH_SIZE 存在空值/非整数/超出 NUMBER(9,0) 精度范围的行: count=' || v_c);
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

  PROCEDURE assert_shared_and_offset(p_label VARCHAR2) IS
    v_c INTEGER;
  BEGIN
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
    check_shared_ownership(p_label);
    SELECT COUNT(*) INTO v_c FROM CDC_STATS_KAFKA_OFFSET;
    DBMS_OUTPUT.PUT_LINE('OFFSET_ROWS label=' || p_label || ' total=' || v_c);
  END;

  PROCEDURE emit_snapshots(p_phase VARCHAR2, p_include_old BOOLEAN) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE('SNAPSHOT_BEGIN|' || p_phase);
    DBMS_OUTPUT.PUT_LINE('SNAP_CONFIG|KAFKA|' || cfg_line(c_kafka));
    IF p_include_old THEN
      DBMS_OUTPUT.PUT_LINE('SNAP_CONFIG|OLD|' || cfg_line(c_old));
    END IF;
    FOR r IN (
      SELECT 'TASK_CODE=' || enc(TASK_CODE) ||
             '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) ||
             '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_CUMULATIVE_OVERVIEW
       WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
       ORDER BY TASK_CODE
    ) LOOP
      DBMS_OUTPUT.PUT_LINE('SNAP_KAFKA|CDC_STATS_CUMULATIVE_OVERVIEW|' || r.ln);
    END LOOP;
    FOR r IN (
      SELECT 'TASK_CODE=' || enc(TASK_CODE) ||
             '|STAT_DATE=' || enc(TO_CHAR(STAT_DATE, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) ||
             '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_DAILY_OVERVIEW
       WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
       ORDER BY TASK_CODE, STAT_DATE
    ) LOOP
      DBMS_OUTPUT.PUT_LINE('SNAP_KAFKA|CDC_STATS_DAILY_OVERVIEW|' || r.ln);
    END LOOP;
    FOR r IN (
      SELECT 'TASK_CODE=' || enc(TASK_CODE) ||
             '|DIM_TYPE=' || enc(DIM_TYPE) ||
             '|DIM_VALUE=' || enc(DIM_VALUE) ||
             '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) ||
             '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_DIM_CUMULATIVE
       WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
       ORDER BY TASK_CODE, DIM_TYPE, DIM_VALUE
    ) LOOP
      DBMS_OUTPUT.PUT_LINE('SNAP_KAFKA|CDC_STATS_DIM_CUMULATIVE|' || r.ln);
    END LOOP;
    FOR r IN (
      SELECT 'TASK_CODE=' || enc(TASK_CODE) ||
             '|DIM_TYPE=' || enc(DIM_TYPE) ||
             '|DIM_VALUE=' || enc(DIM_VALUE) ||
             '|STAT_DATE=' || enc(TO_CHAR(STAT_DATE, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|SUCCESS_COUNT=' || enc(TO_CHAR(SUCCESS_COUNT)) ||
             '|ERROR_COUNT=' || enc(TO_CHAR(ERROR_COUNT)) ||
             '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|LAST_BATCH_ID=' || enc(LAST_BATCH_ID) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_DIM_DAILY
       WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
       ORDER BY TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE
    ) LOOP
      DBMS_OUTPUT.PUT_LINE('SNAP_KAFKA|CDC_STATS_DIM_DAILY|' || r.ln);
    END LOOP;
    FOR r IN (
      SELECT 'TASK_CODE=' || enc(TASK_CODE) ||
             '|STAT_HOUR=' || enc(TO_CHAR(STAT_HOUR, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|TOTAL_COUNT=' || enc(TO_CHAR(TOTAL_COUNT)) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_HOURLY_OVERVIEW
       WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'
       ORDER BY TASK_CODE, STAT_HOUR
    ) LOOP
      DBMS_OUTPUT.PUT_LINE('SNAP_KAFKA|CDC_STATS_HOURLY_OVERVIEW|' || r.ln);
    END LOOP;
    FOR r IN (
      SELECT 'TASK_CODE=' || enc(TASK_CODE) ||
             '|TOPIC_NAME=' || enc(TOPIC_NAME) ||
             '|PARTITION_ID=' || enc(TO_CHAR(PARTITION_ID)) ||
             '|NEXT_OFFSET=' || enc(TO_CHAR(NEXT_OFFSET)) ||
             '|CREATE_TIME=' || enc(TO_CHAR(CREATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) ||
             '|UPDATE_TIME=' || enc(TO_CHAR(UPDATE_TIME, 'YYYY-MM-DD HH24:MI:SS')) AS ln
        FROM CDC_STATS_KAFKA_OFFSET
       ORDER BY TASK_CODE, TOPIC_NAME, PARTITION_ID
    ) LOOP
      DBMS_OUTPUT.PUT_LINE('SNAP_OFFSET|CDC_STATS_KAFKA_OFFSET|' || r.ln);
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('SNAPSHOT_END|' || p_phase);
  END;

  PROCEDURE run_pre IS
  BEGIN
    stage('PRE_IDENTITY');
    verify_identity;
    stage('PRE_CONFIG_SHAPE');
    assert_config_initial_shape;
    stage('PRE_DEPS');
    check_deps_once;
    stage('PRE_CONFIG_DATA');
    check_config_keys('PRE', v_old_cfg_rows);
    assert_batch_precision_fit;
    DBMS_OUTPUT.PUT_LINE('PRE_CONFIG_BASELINE_KAFKA ' || cfg_line(c_kafka));
    IF v_old_cfg_rows = 1 THEN
      DBMS_OUTPUT.PUT_LINE('PRE_CONFIG_BASELINE_OLD ' || cfg_line(c_old));
    END IF;
    stage('PRE_SHARED_AND_OFFSET');
    assert_shared_and_offset('PRE');
    stage('PRE_WATERMARK_PROTECTED');
    assert_watermark_shape;
    check_watermark_rows('PRE');
    assert_protected_objects;
    IF v_snapshot_export = 'YES' THEN
      emit_snapshots('PRE', v_old_cfg_rows = 1);
    END IF;
    DBMS_OUTPUT.PUT_LINE('PRE_SCOPE=READ_ONLY_PRE_MIGRATION_STATE_ONLY_NO_WRITE_NO_MIGRATION_PROOF');
    DBMS_OUTPUT.PUT_LINE('MIGRATION_001_VERIFY_PRE_OK_MARKER');
  END;

  PROCEDURE run_post_first IS
  BEGIN
    stage('POST_FIRST_IDENTITY');
    verify_identity;
    stage('POST_FIRST_SHAPE_AND_VALUES');
    assert_config_final_shape;
    check_config_keys('POST_FIRST', 0);
    v_actual := cfg_line(c_kafka);
    IF v_actual <> v_base_line THEN
      fail('POST_FIRST Kafka 保留字段与迁移前核准基准不一致: actual=' ||
           v_actual || ' expected=' || v_base_line);
    END IF;
    assert_flush_60('POST_FIRST');
    DBMS_OUTPUT.PUT_LINE('POST_FIRST_RETAINED_FIELDS_MATCH=YES');
    DBMS_OUTPUT.PUT_LINE('POST_FIRST_OBSERVE ' || v_actual);
    stage('POST_FIRST_SHARED_OFFSET_WATERMARK');
    assert_shared_and_offset('POST_FIRST');
    assert_watermark_absent;
    assert_protected_objects;
    IF v_snapshot_export = 'YES' THEN
      emit_snapshots('POST_FIRST', FALSE);
    END IF;
    DBMS_OUTPUT.PUT_LINE('EXTERNAL_SNAPSHOT_EVIDENCE confirm=YES ref=' || v_snap_ref);
    DBMS_OUTPUT.PUT_LINE('POST_FIRST_SCOPE=READ_ONLY_POST_STATE_PLUS_APPROVED_BASELINE_VALUES_PLUS_EXTERNAL_SNAPSHOT_CONFIRMED');
    DBMS_OUTPUT.PUT_LINE('MIGRATION_001_VERIFY_POST_FIRST_PASS_MARKER');
  END;

  PROCEDURE run_recheck IS
  BEGIN
    stage('RECHECK_IDENTITY');
    verify_identity;
    stage('RECHECK_SHAPE_AND_STATE');
    assert_config_final_shape;
    check_config_keys('RECHECK', 0);
    v_actual := cfg_line(c_kafka);
    EXECUTE IMMEDIATE
      'SELECT FLUSH_INTERVAL_SECONDS FROM CDC_STATS_TASK_CONFIG ' ||
      'WHERE TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'''
      INTO v_flush;
    DBMS_OUTPUT.PUT_LINE('RECHECK_OBSERVE ' || v_actual ||
      '|FLUSH_INTERVAL_SECONDS=' || enc(TO_CHAR(v_flush)));
    DBMS_OUTPUT.PUT_LINE('RECHECK_NO_RESET=YES BASELINE_COMPARED=NO');
    stage('RECHECK_SHARED_OFFSET_WATERMARK');
    assert_shared_and_offset('RECHECK');
    assert_watermark_absent;
    assert_protected_objects;
    IF v_snapshot_export = 'YES' THEN
      emit_snapshots('RECHECK', FALSE);
    END IF;
    IF v_conf_snapshot = 'YES' THEN
      DBMS_OUTPUT.PUT_LINE('EXTERNAL_SNAPSHOT_EVIDENCE confirm=YES ref=' || v_snap_ref);
    ELSE
      DBMS_OUTPUT.PUT_LINE('EXTERNAL_SNAPSHOT_EVIDENCE confirm=NA ref=NA');
    END IF;
    DBMS_OUTPUT.PUT_LINE('RECHECK_SCOPE=READ_ONLY_STATE_ONLY_VALUES_NOT_COMPARED_NOT_RESET_NO_OVERALL_PASS');
    DBMS_OUTPUT.PUT_LINE('MIGRATION_001_VERIFY_RECHECK_OK_MARKER');
  END;

BEGIN
  init_shared;
  validate_inputs;
  DBMS_OUTPUT.PUT_LINE('VERIFY_RUN task=' || c_task || ' material=' || c_mat_ver ||
    ' mode=' || v_mode || ' owner=' || v_owner ||
    ' snapshot_export=' || v_snapshot_export);
  IF v_mode = 'PRE' THEN
    run_pre;
  ELSIF v_mode = 'POST_FIRST' THEN
    run_post_first;
  ELSE
    run_recheck;
  END IF;
END;
/

PROMPT === VERIFY R1 completed; absent mode OK/PASS marker means FAILED (inspect ORA-/SP2- errors) ===
EXIT 0
