-- ============================================================================
-- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001（步骤 2 离线交付件）
-- 文件：VERIFY.sql（迁移前/迁移后只读核验脚本）
-- 状态：PENDING_APPROVAL（仅审批材料；本文件仅执行 SELECT/字典查询与只读判断）
-- 材料版本：MIGRATION-001-VERIFY-R0-20261221
-- 只读声明：本脚本不含 INSERT/UPDATE/DELETE/MERGE/DDL/COMMIT/ROLLBACK，
--       不调用写库过程，不连接其他环境，不保存连接凭据，不控制服务。
-- 调用方式（不保存凭据）：
--       1) 以经批准账号按批准端点连接 SQL*Plus（独立新会话），建议 SPOOL 记录日志；
--       2) 执行：@<本文件路径>/VERIFY.sql
--       3) 按提示输入 VERIFY_MODE、身份参数与期望行数（PRE/POST 均需完整输入）；
--       4) 退出码：0=核验通过；2=OS 错误；3=SQL/PLSQL 错误；
--          任一核验失败会抛 ORA-20001 并由 WHENEVER SQLERROR 非零退出且不输出 PASS 标识。
-- 输入参数：
--       VERIFY_MODE：PRE 或 POST。
--       身份参数（必须与在线实际一致，任一不符即失败）：
--         EXPECTED_CONNECT_IDENTIFIER（规范化 host:port/service，可带或不带前导 //）、
--         EXPECTED_DB_NAME、EXPECTED_INSTANCE_NAME、EXPECTED_SERVICE_NAME、
--         EXPECTED_CON_NAME、EXPECTED_SESSION_USER、EXPECTED_CURRENT_SCHEMA、
--         EXPECTED_TABLE_OWNER（须等于当前 Schema）、
--         EXPECTED_DB_VERSION_PREFIX（19 系列数字版本前缀，如 19 或 19.0.0.0.0）。
--       期望行数参数（按独立核准清单）：
--         EXPECTED_OLD_CONFIG_ROWS（0 或 1）、EXPECTED_OLD_CUM_ROWS、
--         EXPECTED_OLD_DAILY_ROWS、EXPECTED_OLD_DIM_CUM_ROWS、
--         EXPECTED_OLD_DIM_DAILY_ROWS、EXPECTED_OLD_HOURLY_ROWS、EXPECTED_WATERMARK_ROWS。
--       POST 模式要求上述旧配置/五表旧任务/水位期望值全部为 0，否则输入校验失败。
-- 模式期望与判定：
--       PRE（迁移前只读核验；不引用 FLUSH_INTERVAL_SECONDS、BATCH_SIZE_NEW 或已删水位表）：
--         - 身份/版本/PRIMARY/READ WRITE/OPEN；
--         - 配置表初始 12 列定义/默认/注释、19 约束、7 命名 CHECK、11 系统 NOT NULL、
--           主键索引、无临时列/新列/隐藏列/触发器；
--         - 配置表总行数 = 1 + EXPECTED_OLD_CONFIG_ROWS，Kafka 行 1 行，
--           旧任务行 = 期望值，无未知任务行；BATCH_SIZE 非空整数且在 NUMBER(9,0) 范围内；
--         - 五张共享表结构/主键/无触发器/无依赖，旧任务行数逐表等于核准期望，
--           无未知任务行；打印 Kafka 行数观察值；
--         - 配置表与水位表无对象依赖，DBA_SOURCE 无相关引用；
--         - 水位表完整 8 列/默认/注释、10 约束、主键唯一索引、行数 = EXPECTED_WATERMARK_ROWS；
--         - 受保护对象存在；
--         - 全部通过输出 MIGRATION_001_VERIFY_PRE_PASS_MARKER 恰好一次。
--       POST（迁移后只读核验；不引用旧五列、旧命名约束或水位表数据）：
--         - 身份/版本/PRIMARY/READ WRITE/OPEN；
--         - 配置表最终 8 列定义/默认/精确注释、7 约束、主键索引，
--           无旧列/临时列/隐藏列/触发器；
--         - 配置表 1 行且仅 Kafka 行，旧配置行 0，无未知任务行；打印观察值但不重置；
--         - 五张共享表结构/主键/无触发器/无依赖，旧任务行 0，无未知任务行；
--         - 配置表无对象依赖，DBA_SOURCE 无相关引用；
--         - 水位表已不存在（字典视图确认）；受保护对象存在；
--         - 全部通过输出 MIGRATION_001_VERIFY_POST_PASS_MARKER 恰好一次。
-- 失败语义：任一断言失败抛 ORA-20001；SQL*Plus 客户端 SP2- 错误不触发 WHENEVER，
--       必须同时检查日志；失败后停止，不得省略参数或改写脚本绕过。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 100
SET TRIMSPOOL ON
SET DEFINE ON
WHENEVER OSERROR EXIT 2
WHENEVER SQLERROR EXIT 3

ACCEPT VERIFY_MODE CHAR PROMPT 'VERIFY_MODE (PRE or POST): '
ACCEPT EXPECTED_CONNECT_IDENTIFIER CHAR PROMPT 'EXPECTED_CONNECT_IDENTIFIER (normalized host:port/service): '
ACCEPT EXPECTED_DB_NAME CHAR PROMPT 'EXPECTED_DB_NAME: '
ACCEPT EXPECTED_INSTANCE_NAME CHAR PROMPT 'EXPECTED_INSTANCE_NAME: '
ACCEPT EXPECTED_SERVICE_NAME CHAR PROMPT 'EXPECTED_SERVICE_NAME: '
ACCEPT EXPECTED_CON_NAME CHAR PROMPT 'EXPECTED_CON_NAME: '
ACCEPT EXPECTED_SESSION_USER CHAR PROMPT 'EXPECTED_SESSION_USER: '
ACCEPT EXPECTED_CURRENT_SCHEMA CHAR PROMPT 'EXPECTED_CURRENT_SCHEMA: '
ACCEPT EXPECTED_TABLE_OWNER CHAR PROMPT 'EXPECTED_TABLE_OWNER: '
ACCEPT EXPECTED_DB_VERSION_PREFIX CHAR PROMPT 'EXPECTED_DB_VERSION_PREFIX (e.g. 19): '
ACCEPT EXPECTED_OLD_CONFIG_ROWS CHAR PROMPT 'EXPECTED_OLD_CONFIG_ROWS (0 or 1): '
ACCEPT EXPECTED_OLD_CUM_ROWS CHAR PROMPT 'EXPECTED_OLD_CUM_ROWS: '
ACCEPT EXPECTED_OLD_DAILY_ROWS CHAR PROMPT 'EXPECTED_OLD_DAILY_ROWS: '
ACCEPT EXPECTED_OLD_DIM_CUM_ROWS CHAR PROMPT 'EXPECTED_OLD_DIM_CUM_ROWS: '
ACCEPT EXPECTED_OLD_DIM_DAILY_ROWS CHAR PROMPT 'EXPECTED_OLD_DIM_DAILY_ROWS: '
ACCEPT EXPECTED_OLD_HOURLY_ROWS CHAR PROMPT 'EXPECTED_OLD_HOURLY_ROWS: '
ACCEPT EXPECTED_WATERMARK_ROWS CHAR PROMPT 'EXPECTED_WATERMARK_ROWS: '

DECLARE
  c_task CONSTANT VARCHAR2(64) := 'LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001';
  c_mat_ver CONSTANT VARCHAR2(64) := 'MIGRATION-001-VERIFY-R0-20261221';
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
  v_mode VARCHAR2(16) := UPPER(TRIM('&VERIFY_MODE'));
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
  v_connect_norm VARCHAR2(4000);
  v_old_cfg_rows INTEGER;
  v_wm_rows INTEGER;
  v_total_old_shared INTEGER;
  v_old_tbl_rows t_num_map;
  v_shared_tables t_str_list;
  v_wm_pk_name VARCHAR2(128);
  v_wm_index_name VARCHAR2(128);
  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[VERIFY-001] ' || SUBSTR(p_msg, 1, 1500));
  END;

  PROCEDURE stage(p_name VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE('STAGE ' || TO_CHAR(SYSDATE, 'YYYY-MM-DD HH24:MI:SS') ||
                         ' ' || p_name);
  END;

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


  PROCEDURE validate_verify_inputs IS
  BEGIN
    IF v_mode IS NULL OR NOT REGEXP_LIKE(v_mode, '^(PRE|POST)$') THEN
      fail('VERIFY_MODE 缺失或非法（仅允许 PRE 或 POST）');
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
    v_old_cfg_rows := parse_count('EXPECTED_OLD_CONFIG_ROWS', TRIM('&EXPECTED_OLD_CONFIG_ROWS'));
    IF v_old_cfg_rows NOT IN (0, 1) THEN
      fail('EXPECTED_OLD_CONFIG_ROWS 仅允许 0 或 1');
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
    IF v_mode = 'POST' THEN
      IF v_old_cfg_rows <> 0 OR v_total_old_shared <> 0 OR v_wm_rows <> 0 THEN
        fail('POST 模式要求 EXPECTED_OLD_CONFIG_ROWS/五表 EXPECTED_OLD_*_ROWS/' ||
             'EXPECTED_WATERMARK_ROWS 全部为 0');
      END IF;
    END IF;
  END;

  PROCEDURE verify_pre_config_data(p_owner VARCHAR2) IS
    v_exp_rows INTEGER;
    v_n INTEGER;
  BEGIN
    v_exp_rows := 1 + v_old_cfg_rows;
    v_n := count_all_rows(p_owner, c_table);
    IF v_n <> v_exp_rows THEN
      fail('PRE 配置表行数不符: actual=' || v_n || ' expected=' || v_exp_rows);
    END IF;
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE TASK_CODE IS NULL OR TASK_CODE NOT IN (:1, :2)'
      INTO v_n USING c_kafka, c_old;
    IF v_n <> 0 THEN
      fail('PRE 配置表存在未知任务行: count=' || v_n);
    END IF;
    IF count_task_rows(p_owner, c_table, c_kafka) <> 1 THEN
      fail('PRE 配置表 Kafka 任务行数量不为 1');
    END IF;
    v_n := count_task_rows(p_owner, c_table, c_old);
    IF v_n <> v_old_cfg_rows THEN
      fail('PRE 配置表旧统计任务行数与核准期望不符: actual=' || v_n ||
           ' expected=' || v_old_cfg_rows);
    END IF;
    assert_batch_precision_fit(p_owner);
    print_config_initial_values(p_owner);
    DBMS_OUTPUT.PUT_LINE('PRE_CONFIG_DATA_OK rows=' || v_exp_rows ||
                         ' old_cfg_rows=' || v_old_cfg_rows || ' precision_fit=YES');
  END;

  PROCEDURE verify_post_config_data(p_owner VARCHAR2) IS
    v_n INTEGER;
    v_val VARCHAR2(4000);
  BEGIN
    v_n := count_all_rows(p_owner, c_table);
    IF v_n <> 1 THEN
      fail('POST 配置表行数不为 1: ' || v_n);
    END IF;
    IF count_task_rows(p_owner, c_table, c_old) <> 0 THEN
      fail('POST 配置表仍存在旧统计任务配置行');
    END IF;
    IF count_task_rows(p_owner, c_table, c_kafka) <> 1 THEN
      fail('POST 配置表 Kafka 任务配置行不为 1');
    END IF;
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || p_owner || '.' || c_table ||
      ' WHERE TASK_CODE IS NULL OR TASK_CODE <> :1'
      INTO v_n USING c_kafka;
    IF v_n <> 0 THEN
      fail('POST 配置表存在非 Kafka 任务行: count=' || v_n);
    END IF;
    get_config_scalar(p_owner, c_kafka, 'TASK_NAME', v_val);
    DBMS_OUTPUT.PUT_LINE('POST_CONFIG_OBSERVED TASK_NAME=' || NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'ENABLED', v_val);
    DBMS_OUTPUT.PUT_LINE('POST_CONFIG_OBSERVED ENABLED=' || NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'BATCH_SIZE', v_val);
    DBMS_OUTPUT.PUT_LINE('POST_CONFIG_OBSERVED BATCH_SIZE=' || NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'FLUSH_INTERVAL_SECONDS', v_val);
    DBMS_OUTPUT.PUT_LINE('POST_CONFIG_OBSERVED FLUSH_INTERVAL_SECONDS=' ||
                         NVL(v_val, '<NULL>'));
    get_config_scalar(p_owner, c_kafka, 'UPDATED_BY', v_val);
    DBMS_OUTPUT.PUT_LINE('POST_CONFIG_OBSERVED UPDATED_BY=' || NVL(v_val, '<NULL>'));
    DBMS_OUTPUT.PUT_LINE('POST_CONFIG_DATA_OK rows=1 old_cfg_rows=0 values_not_reset=YES');
  END;

  PROCEDURE print_shared_kafka_observations(p_owner VARCHAR2) IS
    v_n INTEGER;
  BEGIN
    FOR i IN 1 .. 5 LOOP
      v_n := count_task_rows(p_owner, v_shared_tables(i), c_kafka);
      DBMS_OUTPUT.PUT_LINE('SHARED_KAFKA_COUNT table=' || v_shared_tables(i) ||
                           ' rows=' || v_n);
    END LOOP;
  END;

BEGIN
  validate_verify_inputs;
  v_owner := UPPER(v_exp_owner);
  DBMS_OUTPUT.PUT_LINE('VERIFY_RUN task=' || c_task || ' material=' || c_mat_ver ||
                       ' mode=' || v_mode || ' owner=' || v_owner ||
                       ' expected_old_cfg_rows=' || v_old_cfg_rows ||
                       ' expected_old_shared_rows=' || v_total_old_shared ||
                       ' expected_watermark_rows=' || v_wm_rows);
  stage('VERIFY_IDENTITY');
  verify_identity('VERIFY_' || v_mode);
  init_shared_tables;
  IF v_mode = 'PRE' THEN
    stage('PRE_CONFIG_SHAPE');
    verify_config_initial_shape(v_owner);
    stage('PRE_CONFIG_DATA');
    verify_pre_config_data(v_owner);
    stage('PRE_CONFIG_DEPS');
    check_no_dependencies(v_owner, c_table, 'PRE_CONFIG');
    stage('PRE_SHARED_TABLES');
    verify_shared_baseline(v_owner);
    assert_old_rows_match_manifest(v_owner, 'PRE');
    assert_other_rows_zero(v_owner, 'PRE');
    print_shared_kafka_observations(v_owner);
    DBMS_OUTPUT.PUT_LINE('OFFSET_OBSERVED rows=' ||
                         count_all_rows(v_owner, 'CDC_STATS_KAFKA_OFFSET'));
    stage('PRE_WATERMARK');
    verify_watermark_shape(v_owner);
    IF count_all_rows(v_owner, c_wm) <> v_wm_rows THEN
      fail('PRE 水位表行数与核准期望不符: actual=' ||
           count_all_rows(v_owner, c_wm) || ' expected=' || v_wm_rows);
    END IF;
    check_no_dependencies(v_owner, c_wm, 'PRE_WATERMARK');
    stage('PRE_PROTECTED_AND_SOURCE');
    check_protected_objects(v_owner);
    check_source_text('PRE');
    DBMS_OUTPUT.PUT_LINE('VERIFY_PRE_SUMMARY config_cols=12 constraints=19 ' ||
      'config_old_rows=' || v_old_cfg_rows || ' watermark_rows=' || v_wm_rows ||
      ' old_shared_manifest_rows=' || v_total_old_shared);
    DBMS_OUTPUT.PUT_LINE('MIGRATION_001_VERIFY_PRE_PASS_MARKER');
  ELSE
    stage('POST_CONFIG_SHAPE');
    verify_config_final_shape(v_owner, c_pk_name, c_pk_name);
    stage('POST_CONFIG_DATA');
    verify_post_config_data(v_owner);
    stage('POST_CONFIG_DEPS');
    check_no_dependencies(v_owner, c_table, 'POST_CONFIG');
    stage('POST_SHARED_TABLES');
    verify_shared_baseline(v_owner);
    assert_old_rows_zero(v_owner, 'POST');
    assert_other_rows_zero(v_owner, 'POST');
    print_shared_kafka_observations(v_owner);
    DBMS_OUTPUT.PUT_LINE('OFFSET_OBSERVED rows=' ||
                         count_all_rows(v_owner, 'CDC_STATS_KAFKA_OFFSET'));
    stage('POST_WATERMARK_ABSENT');
    assert_watermark_absent(v_owner);
    stage('POST_PROTECTED_AND_SOURCE');
    check_protected_objects(v_owner);
    check_source_text('POST');
    DBMS_OUTPUT.PUT_LINE('VERIFY_POST_SUMMARY config_cols=8 constraints=7 ' ||
      'config_rows=1 old_cfg_rows=0 old_shared_rows=0 watermark_absent=YES');
    DBMS_OUTPUT.PUT_LINE('MIGRATION_001_VERIFY_POST_PASS_MARKER');
  END IF;
END;
/

PROMPT === VERIFY completed without PASS marker means FAILED (inspect errors) ===
EXIT 0
