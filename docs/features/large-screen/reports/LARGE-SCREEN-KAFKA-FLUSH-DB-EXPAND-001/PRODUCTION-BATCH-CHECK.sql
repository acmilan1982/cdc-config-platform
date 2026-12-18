-- ============================================================================
-- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R2（R2 修订工作副本）
-- 文件：PRODUCTION-BATCH-CHECK.sql（生产人工包 B）
-- 状态：PENDING_APPROVAL（R2 工作副本，仅审批材料；本文件不构成数据库执行授权）
-- 检查：遍历所有涉及 BATCH_SIZE 的 CHECK（含系统命名、匿名及成员缺失），仅放行
--       经当前阶段验证的目标旧/新约束和语义/状态/列归属可确认的合法系统 NOT NULL。
-- 目标：生产库（生产端点、服务、实例、DB_NAME、用户、Schema、对象属主、
--       版本均由人工在执行前显式提供并核对，缺失/冲突即停止）。
--       本文件禁止默认指向开发库，不包含任何开发库端点或开发快照常量。
--       目标对象：<EXPECTED_TABLE_OWNER>.CDC_STATS_TASK_CONFIG
-- 目的：仅调整 BATCH_SIZE 的任务区分范围约束：
--       LARGE_SCREEN_KAFKA_STATS 允许 1-1000000；
--       其他任务保持 1000-1000000。
--       仅旧约束有效时：验证数据后新增 CK_CDC_STATS_CFG_BATCH_TASK，
--       确认本次新增成功、新旧均 ENABLED/VALIDATED、语义和列正确、
--       数据及列/行/约束快照无异常后，才在同次正常流程中移除旧约束。
--       仅新约束有效时：完整复核后跳过。启动即双约束并存必须报错停止并
--       保留现场，正向完成和回退均另批；均缺失或任一异常也停止。
-- 影响量：生产实际行数、原值、原约束定义均以脚本只读校验和快照为准，
--         不引用开发库快照；新增 1 个 CHECK、移除 1 个原 CHECK；
--         不修改任何行、不修改列定义/NOT NULL/默认值/原值。
-- 说明：BATCH_SIZE 为 NUMBER(10,0)，Oracle 在写入/比较前按标度舍入；
--       本 CHECK 只能约束已存储的整数值，不能识别原始小数输入。
--       若需改变列类型，属于待决事项，不在本脚本范围。
-- 结论：状态区分 仅旧有效未执行/仅新有效已完成/双约束停止/异常停止；
--       不允许出现无有效约束窗口，不自动续删，不自动重试。
-- 风险：DDL 隐式提交；失败可能停留在双约束中间态（无无约束窗口）。
-- 恢复：详见 BACKUP-VERIFY-RECOVERY.md；双约束仅作诊断并另批处理；
--       恢复旧约束前必须检查 NULL、小于 1000 或大于 1000000 的数据，
--       冲突即停止，不修改数据。
-- 禁止：无 UPDATE/INSERT/DELETE/MERGE/TRUNCATE；不删旧列、不禁用旧任务、
--       不调整 Kafka 位点、不授权、不切换服务；不包含连接命令或密码。
-- 执行前须再次获得人工明确同意，并已完成生产只读身份核验与备份。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 100
SET TRIMSPOOL ON
SET DEFINE ON
WHENEVER OSERROR EXIT FAILURE ROLLBACK
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
-- 成功判定：独立新会话、退出码 0、无 ORA-/PLS-/SP2- 错误，且末尾唯一成功标识恰好一次。
-- 中间输出不代表完成；DDL 已隐式提交部分无法 ROLLBACK，失败留证停止且不得自动重试。
-- _CONNECT_IDENTIFIER 是 SQL*Plus 连接标识（连接时实际传入的文本），不等同于网络端点；
-- 人工须另行核实实际端点。ACCEPT CHAR 仅接收单行字面输入，受 DEFINE 字符与单引号限制，
-- 不得输入含未转义单引号或 & 的值；输入后用脚本只读比对数据库内部身份。
-- EXPECTED_DB_VERSION_PREFIX 仅接受 19 系列数字版本段（如 19 或 19.21），拒绝通配符、空段和越界前缀，按版本段匹配。

ACCEPT EXPECTED_CONNECT_IDENTIFIER CHAR PROMPT 'EXPECTED_CONNECT_IDENTIFIER (_CONNECT_IDENTIFIER, production; not network endpoint): '
ACCEPT EXPECTED_DB_NAME CHAR PROMPT 'EXPECTED_DB_NAME (v$database.NAME / DB_NAME): '
ACCEPT EXPECTED_INSTANCE_NAME CHAR PROMPT 'EXPECTED_INSTANCE_NAME: '
ACCEPT EXPECTED_SERVICE_NAME CHAR PROMPT 'EXPECTED_SERVICE_NAME: '
ACCEPT EXPECTED_CON_NAME CHAR PROMPT 'EXPECTED_CON_NAME: '
ACCEPT EXPECTED_SESSION_USER CHAR PROMPT 'EXPECTED_SESSION_USER: '
ACCEPT EXPECTED_CURRENT_SCHEMA CHAR PROMPT 'EXPECTED_CURRENT_SCHEMA: '
ACCEPT EXPECTED_TABLE_OWNER CHAR PROMPT 'EXPECTED_TABLE_OWNER (unquoted owner identifier): '
ACCEPT EXPECTED_DB_VERSION_PREFIX CHAR PROMPT 'EXPECTED_DB_VERSION_PREFIX (approved numeric 19-series segment, e.g. 19 or 19.21): '

DECLARE
  c_table CONSTANT VARCHAR2(128) := 'CDC_STATS_TASK_CONFIG';
  c_target_task CONSTANT VARCHAR2(128) := 'LARGE_SCREEN_KAFKA_STATS';
  c_old_ck CONSTANT VARCHAR2(128) := 'CK_CDC_STATS_CFG_BATCH';
  c_new_ck CONSTANT VARCHAR2(128) := 'CK_CDC_STATS_CFG_BATCH_TASK';
  c_old_cond CONSTANT VARCHAR2(4000) := 'BATCH_SIZE BETWEEN 1000 AND 1000000';
  c_new_cond CONSTANT VARCHAR2(4000) :=
    'BATCH_SIZE >= CASE WHEN TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'' THEN 1 ELSE 1000 END AND BATCH_SIZE <= 1000000';

  TYPE t_str_map IS TABLE OF VARCHAR2(32767) INDEX BY VARCHAR2(4000);

  v_expected_conn VARCHAR2(4000) := '&EXPECTED_CONNECT_IDENTIFIER';
  v_expected_db VARCHAR2(4000) := '&EXPECTED_DB_NAME';
  v_expected_inst VARCHAR2(4000) := '&EXPECTED_INSTANCE_NAME';
  v_expected_svc VARCHAR2(4000) := '&EXPECTED_SERVICE_NAME';
  v_expected_con VARCHAR2(4000) := '&EXPECTED_CON_NAME';
  v_expected_user VARCHAR2(4000) := '&EXPECTED_SESSION_USER';
  v_expected_schema VARCHAR2(4000) := '&EXPECTED_CURRENT_SCHEMA';
  v_expected_owner VARCHAR2(4000) := '&EXPECTED_TABLE_OWNER';
  v_expected_ver VARCHAR2(4000) := '&EXPECTED_DB_VERSION_PREFIX';

  v_connect_id VARCHAR2(4000) := '&_CONNECT_IDENTIFIER';
  v_connect_norm VARCHAR2(4000);
  v_db_name VARCHAR2(128);
  v_db_name_ctx VARCHAR2(128);
  v_open_mode VARCHAR2(128);
  v_db_role VARCHAR2(128);
  v_instance VARCHAR2(128);
  v_instance_ctx VARCHAR2(128);
  v_version VARCHAR2(128);
  v_status VARCHAR2(64);
  v_service VARCHAR2(256);
  v_con VARCHAR2(256);
  v_user VARCHAR2(256);
  v_schema VARCHAR2(256);
  v_owner VARCHAR2(128);

  v_visible_col_cnt INTEGER;
  v_baseline_col_cnt INTEGER;
  v_flush_col_cnt INTEGER;
  v_data_type VARCHAR2(128);
  v_precision NUMBER;
  v_scale NUMBER;
  v_nullable VARCHAR2(4);
  v_default VARCHAR2(4000);
  v_task_code_type VARCHAR2(128);
  v_task_code_null VARCHAR2(4);

  v_col_before t_str_map;
  v_col_after t_str_map;
  v_row_before t_str_map;
  v_row_after t_str_map;
  v_cons_before t_str_map;
  v_cons_after t_str_map;
  v_col_before_cnt INTEGER;
  v_col_after_cnt INTEGER;
  v_row_before_cnt INTEGER;
  v_row_after_cnt INTEGER;
  v_cons_before_cnt INTEGER;
  v_cons_after_cnt INTEGER;

  v_row_expr VARCHAR2(32767);
  v_old_state VARCHAR2(32);
  v_new_state VARCHAR2(32);
  v_final_state VARCHAR2(64);
  v_cur SYS_REFCURSOR;
  v_task_code VARCHAR2(4000);
  v_batch_val VARCHAR2(4000);

  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[PRODUCTION-BATCH-CHECK] ' || p_msg);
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
    RETURN UPPER(v) = p_expected;
  END;

  -- 保留词法边界的条件比较：字符串字面量保留大小写和空格，带引号标识符保留大小写，
  -- 未加引号标识符/关键字按 Oracle 规则大写；括号与操作符均作为独立 token 比较。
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

  FUNCTION version_segments_match(p_expected VARCHAR2, p_actual VARCHAR2) RETURN BOOLEAN IS
    v_exp VARCHAR2(128) := TRIM(p_expected);
    v_act VARCHAR2(128) := TRIM(p_actual);
    v_exp_cnt INTEGER;
    v_act_cnt INTEGER;
    v_e VARCHAR2(32);
    v_a VARCHAR2(32);
    PROCEDURE split_next(p_s IN OUT VARCHAR2, p_seg OUT VARCHAR2) IS
      v_pos INTEGER;
    BEGIN
      IF p_s IS NULL THEN
        p_seg := NULL;
        RETURN;
      END IF;
      v_pos := INSTR(p_s, '.');
      IF v_pos = 0 THEN
        p_seg := p_s;
        p_s := NULL;
      ELSE
        p_seg := SUBSTR(p_s, 1, v_pos - 1);
        p_s := SUBSTR(p_s, v_pos + 1);
      END IF;
    END;
  BEGIN
    IF v_exp IS NULL OR v_act IS NULL THEN
      RETURN FALSE;
    END IF;
    -- 仅接受 19 系列、1-2 位数字段、最多 5 段；拒绝通配符、空段、空串与越界前缀
    IF NOT REGEXP_LIKE(v_exp, '^19(\.[0-9]{1,2}){0,4}$') THEN
      RETURN FALSE;
    END IF;
    IF NOT REGEXP_LIKE(v_act, '^[0-9]+(\.[0-9]+){0,4}$') THEN
      RETURN FALSE;
    END IF;
    v_exp_cnt := REGEXP_COUNT(v_exp, '\.') + 1;
    v_act_cnt := REGEXP_COUNT(v_act, '\.') + 1;
    IF v_exp_cnt > v_act_cnt THEN
      RETURN FALSE;
    END IF;
    FOR i IN 1 .. v_exp_cnt LOOP
      split_next(v_exp, v_e);
      split_next(v_act, v_a);
      IF v_e IS NULL OR v_a IS NULL THEN
        RETURN FALSE;
      END IF;
      IF TO_NUMBER(v_a) <> TO_NUMBER(v_e) THEN
        RETURN FALSE;
      END IF;
    END LOOP;
    RETURN TRUE;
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
    v_cid_norm VARCHAR2(4000);
    v_exp_conn_norm VARCHAR2(4000);
  BEGIN
    IF TRIM(NVL(v_expected_conn, '')) IS NULL
       OR TRIM(NVL(v_expected_db, '')) IS NULL
       OR TRIM(NVL(v_expected_inst, '')) IS NULL
       OR TRIM(NVL(v_expected_svc, '')) IS NULL
       OR TRIM(NVL(v_expected_con, '')) IS NULL
       OR TRIM(NVL(v_expected_user, '')) IS NULL
       OR TRIM(NVL(v_expected_schema, '')) IS NULL
       OR TRIM(NVL(v_expected_owner, '')) IS NULL
       OR TRIM(NVL(v_expected_ver, '')) IS NULL THEN
      fail(p_phase || ' 缺少生产目标参数；任一显式参数为空即停止');
    END IF;
    v_cid_norm := norm_conn(v_cid);
    v_exp_conn_norm := norm_conn(v_expected_conn);
    IF v_cid_norm IS NULL OR v_exp_conn_norm IS NULL THEN
      fail(p_phase || ' 连接标识规范化后为空');
    END IF;
    IF v_cid_norm <> v_exp_conn_norm THEN
      fail(p_phase || ' 连接标识与显式期望不符: _CONNECT_IDENTIFIER=' || v_cid);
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
       OR UPPER(v_dbn) <> UPPER(TRIM(v_expected_db))
       OR UPPER(v_dbn_ctx) <> UPPER(TRIM(v_expected_db)) THEN
      fail(p_phase || ' DB_NAME 与显式期望不符: actual=' ||
           NVL(v_dbn, '<NULL>') || '/' || NVL(v_dbn_ctx, '<NULL>') ||
           ', expected=' || v_expected_db);
    END IF;
    IF v_inst IS NULL OR v_inst_ctx IS NULL
       OR UPPER(v_inst) <> UPPER(TRIM(v_expected_inst))
       OR UPPER(v_inst_ctx) <> UPPER(TRIM(v_expected_inst)) THEN
      fail(p_phase || ' 实例名与显式期望不符: actual=' ||
           NVL(v_inst, '<NULL>') || '/' || NVL(v_inst_ctx, '<NULL>') ||
           ', expected=' || v_expected_inst);
    END IF;
    IF v_svc IS NULL OR UPPER(v_svc) <> UPPER(TRIM(v_expected_svc)) THEN
      fail(p_phase || ' SERVICE_NAME 与显式期望不符: actual=' || NVL(v_svc, '<NULL>'));
    END IF;
    IF v_con_s IS NULL OR UPPER(v_con_s) <> UPPER(TRIM(v_expected_con)) THEN
      fail(p_phase || ' CON_NAME 与显式期望不符: actual=' || NVL(v_con_s, '<NULL>'));
    END IF;
    IF v_usr IS NULL OR UPPER(v_usr) <> UPPER(TRIM(v_expected_user)) THEN
      fail(p_phase || ' SESSION_USER 与显式期望不符: actual=' || NVL(v_usr, '<NULL>'));
    END IF;
    IF v_sch IS NULL OR UPPER(v_sch) <> UPPER(TRIM(v_expected_schema)) THEN
      fail(p_phase || ' CURRENT_SCHEMA 与显式期望不符: actual=' || NVL(v_sch, '<NULL>'));
    END IF;
    IF NOT version_segments_match(v_expected_ver, v_ver) THEN
      fail(p_phase || ' 数据库版本与显式期望版本段不符: actual=' || NVL(v_ver, '<NULL>') ||
           ', expected=' || NVL(v_expected_ver, '<NULL>'));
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
    SELECT COUNT(*)
      INTO v_obj_any
      FROM all_objects
     WHERE owner = v_owner
       AND object_name = c_table;
    IF v_obj_any <> 1 THEN
      fail(p_phase || ' 目标同名对象数量异常: ' || v_obj_any);
    END IF;
    SELECT COUNT(*)
      INTO v_obj_tab
      FROM all_objects
     WHERE owner = v_owner
       AND object_name = c_table
       AND object_type = 'TABLE'
       AND status = 'VALID';
    IF v_obj_tab <> 1 THEN
      fail(p_phase || ' 目标表不存在、非 VALID 或对象类型冲突');
    END IF;
    DBMS_OUTPUT.PUT_LINE('IDENTITY_OK phase=' || p_phase || ' connect=' || v_cid ||
                         ' db=' || v_dbn || ' instance=' || v_inst ||
                         ' service=' || v_svc || ' con=' || v_con_s ||
                         ' user=' || v_usr || ' schema=' || v_sch ||
                         ' owner=' || v_owner || ' version=' || v_ver ||
                         ' version_expected=' || v_expected_ver);
  END;

  FUNCTION build_row_expr(p_owner VARCHAR2, p_table VARCHAR2) RETURN VARCHAR2 IS
    v_out VARCHAR2(32767);
    v_piece VARCHAR2(32767);
    v_val VARCHAR2(32767);
    v_term VARCHAR2(32767);
    v_qcol VARCHAR2(4000);
  BEGIN
    FOR c IN (
      SELECT column_name, data_type
        FROM all_tab_cols
       WHERE owner = p_owner
         AND table_name = p_table
         AND hidden_column = 'NO'
       ORDER BY column_id
    ) LOOP
      v_qcol := '"' || REPLACE(c.column_name, '"', '""') || '"';
      IF c.data_type = 'DATE' THEN
        v_val := 'TO_CHAR(' || v_qcol || ', ''YYYY-MM-DD HH24:MI:SS'')';
      ELSIF c.data_type = 'NUMBER' THEN
        v_val := 'TO_CHAR(' || v_qcol || ')';
      ELSIF c.data_type IN ('VARCHAR2', 'NVARCHAR2', 'CHAR', 'NCHAR') THEN
        v_val := v_qcol;
      ELSE
        fail('行快照不支持的数据类型: ' || c.column_name || ':' || c.data_type);
      END IF;
      v_piece := 'CASE WHEN ' || v_qcol || ' IS NULL THEN ''N'' ELSE ''V'' || ' ||
                 'TO_CHAR(LENGTH(' || v_val || ')) || '':'' || ' || v_val || ' END';
      v_term := '''' || REPLACE(c.column_name, '''', '''''') || '='' || (' || v_piece || ')';
      IF v_out IS NULL THEN
        v_out := v_term;
      ELSE
        v_out := v_out || ' || ''|'' || ' || v_term;
      END IF;
    END LOOP;
    IF v_out IS NULL THEN
      fail('表无可见列，无法建立行快照');
    END IF;
    RETURN v_out;
  END;

  PROCEDURE snapshot_rows(
    p_owner VARCHAR2,
    p_table VARCHAR2,
    p_expr IN VARCHAR2,
    p_map IN OUT t_str_map,
    p_cnt OUT INTEGER
  ) IS
    v_rc SYS_REFCURSOR;
    v_code VARCHAR2(4000);
    v_fp VARCHAR2(32767);
    v_sql VARCHAR2(32767);
  BEGIN
    p_map.DELETE;
    p_cnt := 0;
    v_sql := 'SELECT TASK_CODE, ' || p_expr || ' FROM ' || p_owner || '.' || p_table ||
             ' ORDER BY TASK_CODE';
    OPEN v_rc FOR v_sql;
    LOOP
      FETCH v_rc INTO v_code, v_fp;
      EXIT WHEN v_rc%NOTFOUND;
      IF v_code IS NULL THEN
        fail('TASK_CODE 存在 NULL，停止行快照');
      END IF;
      IF p_map.EXISTS(v_code) THEN
        fail('TASK_CODE 重复，停止行快照: ' || v_code);
      END IF;
      p_map(v_code) := v_fp;
      p_cnt := p_cnt + 1;
    END LOOP;
    CLOSE v_rc;
  END;

  PROCEDURE assert_rows_same(p_before t_str_map, p_after t_str_map) IS
    v_key VARCHAR2(4000);
  BEGIN
    IF p_after.COUNT <> p_before.COUNT THEN
      fail('行数发生变化: before=' || p_before.COUNT || ', after=' || p_after.COUNT);
    END IF;
    v_key := p_before.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF NOT p_after.EXISTS(v_key) THEN
        fail('原有行缺失: ' || v_key);
      END IF;
      IF p_after(v_key) <> p_before(v_key) THEN
        fail('原有字段值发生变化: ' || v_key);
      END IF;
      v_key := p_before.NEXT(v_key);
    END LOOP;
  END;

  PROCEDURE snapshot_columns(
    p_owner VARCHAR2,
    p_table VARCHAR2,
    p_map IN OUT t_str_map,
    p_cnt OUT INTEGER
  ) IS
    v_def VARCHAR2(4000);
  BEGIN
    p_map.DELETE;
    p_cnt := 0;
    FOR c IN (
      SELECT column_name, data_type, data_length, data_precision, data_scale, nullable, data_default
        FROM all_tab_cols
       WHERE owner = p_owner
         AND table_name = p_table
         AND hidden_column = 'NO'
       ORDER BY column_name
    ) LOOP
      v_def := c.data_default;
      p_map(c.column_name) := enc(c.data_type) || '|' || enc(TO_CHAR(c.data_length)) || '|' ||
        enc(TO_CHAR(c.data_precision)) || '|' || enc(TO_CHAR(c.data_scale)) || '|' ||
        enc(c.nullable) || '|' || enc(v_def);
      p_cnt := p_cnt + 1;
    END LOOP;
  END;

  PROCEDURE assert_cols_identical(p_before t_str_map, p_after t_str_map) IS
    v_key VARCHAR2(4000);
  BEGIN
    IF p_after.COUNT <> p_before.COUNT THEN
      fail('列数量变化: before=' || p_before.COUNT || ', after=' || p_after.COUNT);
    END IF;
    v_key := p_before.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF NOT p_after.EXISTS(v_key) OR p_after(v_key) <> p_before(v_key) THEN
        fail('列定义或默认值变化: ' || v_key);
      END IF;
      v_key := p_before.NEXT(v_key);
    END LOOP;
    v_key := p_after.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF NOT p_before.EXISTS(v_key) THEN
        fail('出现非预期新增列: ' || v_key);
      END IF;
      v_key := p_after.NEXT(v_key);
    END LOOP;
  END;

  PROCEDURE snapshot_constraints(
    p_owner VARCHAR2,
    p_table VARCHAR2,
    p_map IN OUT t_str_map,
    p_cnt OUT INTEGER
  ) IS
  BEGIN
    p_map.DELETE;
    p_cnt := 0;
    FOR c IN (
      SELECT con.constraint_name, con.constraint_type, con.status, con.validated, con.generated,
             con.search_condition_vc,
             (SELECT LISTAGG(cc.position || ':' || cc.column_name, ',')
                     WITHIN GROUP (ORDER BY cc.position)
                FROM all_cons_columns cc
               WHERE cc.owner = con.owner
                 AND cc.table_name = con.table_name
                 AND cc.constraint_name = con.constraint_name) AS cons_cols
        FROM all_constraints con
       WHERE con.owner = p_owner
         AND con.table_name = p_table
    ) LOOP
      p_map(c.constraint_name) := enc(c.constraint_type) || '|' || enc(c.status) || '|' ||
        enc(c.validated) || '|' || enc(c.generated) || '|' ||
        enc(c.search_condition_vc) || '|' || enc(c.cons_cols);
      p_cnt := p_cnt + 1;
    END LOOP;
  END;

  PROCEDURE assert_constraints_identical(p_before t_str_map, p_after t_str_map) IS
    v_key VARCHAR2(4000);
  BEGIN
    IF p_after.COUNT <> p_before.COUNT THEN
      fail('约束数量变化: before=' || p_before.COUNT || ', after=' || p_after.COUNT);
    END IF;
    v_key := p_before.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF NOT p_after.EXISTS(v_key) OR p_after(v_key) <> p_before(v_key) THEN
        fail('约束定义或状态变化: ' || v_key);
      END IF;
      v_key := p_before.NEXT(v_key);
    END LOOP;
    v_key := p_after.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF NOT p_before.EXISTS(v_key) THEN
        fail('出现非预期新增约束: ' || v_key);
      END IF;
      v_key := p_after.NEXT(v_key);
    END LOOP;
  END;

  PROCEDURE assert_other_constraints_same(p_before t_str_map, p_after t_str_map) IS
    v_key VARCHAR2(4000);
  BEGIN
    v_key := p_before.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF v_key <> c_old_ck AND v_key <> c_new_ck THEN
        IF NOT p_after.EXISTS(v_key) OR p_after(v_key) <> p_before(v_key) THEN
          fail('其他原有约束变化: ' || v_key);
        END IF;
      END IF;
      v_key := p_before.NEXT(v_key);
    END LOOP;
    v_key := p_after.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF v_key <> c_old_ck AND v_key <> c_new_ck THEN
        IF NOT p_before.EXISTS(v_key) THEN
          fail('出现非预期新增约束: ' || v_key);
        END IF;
      END IF;
      v_key := p_after.NEXT(v_key);
    END LOOP;
  END;

  PROCEDURE validate_named_check(
    p_name VARCHAR2,
    p_expected_cond VARCHAR2,
    p_expected_cols VARCHAR2,
    p_state OUT VARCHAR2
  ) IS
    v_elsewhere INTEGER;
    v_cnt INTEGER;
    v_actual_name VARCHAR2(128);
    v_type VARCHAR2(2);
    v_status VARCHAR2(16);
    v_validated VARCHAR2(16);
    v_generated VARCHAR2(30);
    v_cond VARCHAR2(4000);
    v_cols VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*)
      INTO v_elsewhere
      FROM all_constraints
     WHERE UPPER(constraint_name) = p_name
       AND NOT (owner = v_owner AND table_name = c_table);
    IF v_elsewhere > 0 THEN
      fail('同名约束存在于其他对象: ' || p_name);
    END IF;
    SELECT COUNT(*)
      INTO v_cnt
      FROM all_constraints
     WHERE owner = v_owner
       AND table_name = c_table
       AND UPPER(constraint_name) = p_name;
    IF v_cnt = 0 THEN
      p_state := 'ABSENT';
      RETURN;
    END IF;
    IF v_cnt <> 1 THEN
      fail('约束数量异常: ' || p_name || ' count=' || v_cnt);
    END IF;
    SELECT constraint_name, constraint_type, status, validated, generated, search_condition_vc
      INTO v_actual_name, v_type, v_status, v_validated, v_generated, v_cond
      FROM all_constraints
     WHERE owner = v_owner
       AND table_name = c_table
       AND UPPER(constraint_name) = p_name;
    IF v_actual_name IS NULL OR v_actual_name <> p_name THEN
      fail('约束名大小写不一致: ' || NVL(v_actual_name, '<NULL>'));
    END IF;
    IF v_type IS NULL OR v_type <> 'C' THEN
      fail('约束不是 CHECK: ' || p_name);
    END IF;
    IF v_status IS NULL OR v_status <> 'ENABLED' THEN
      fail('约束未启用: ' || p_name || ' status=' || NVL(v_status, '<NULL>'));
    END IF;
    IF v_validated IS NULL OR v_validated <> 'VALIDATED' THEN
      fail('约束未验证: ' || p_name || ' validated=' || NVL(v_validated, '<NULL>'));
    END IF;
    IF v_generated IS NULL OR v_generated <> 'USER NAME' THEN
      fail('约束不是用户命名约束: ' || p_name || ' generated=' || NVL(v_generated, '<NULL>'));
    END IF;
    IF v_cond IS NULL THEN
      fail('约束条件为空: ' || p_name);
    END IF;
    IF canon_cond(v_cond) <> canon_cond(p_expected_cond) THEN
      fail('约束条件不符合预期: ' || p_name || ' cond=' || v_cond);
    END IF;
    SELECT NVL(LISTAGG(column_name, ',') WITHIN GROUP (ORDER BY column_name), '~')
      INTO v_cols
      FROM all_cons_columns
     WHERE owner = v_owner
       AND table_name = c_table
       AND constraint_name = p_name;
    IF v_cols <> p_expected_cols THEN
      fail('约束引用列不符合预期: ' || p_name || ' cols=' || v_cols || ' expected=' || p_expected_cols);
    END IF;
    p_state := 'EXISTS_VALID';
  END;

  PROCEDURE assert_data_valid IS
    v_cnt INTEGER;
  BEGIN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM ' || v_owner || '.' || c_table || ' ' ||
      'WHERE TASK_CODE IS NULL ' ||
      'OR (TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'' ' ||
      '    AND (BATCH_SIZE IS NULL OR BATCH_SIZE < 1 OR BATCH_SIZE > 1000000)) ' ||
      'OR (TASK_CODE <> ''LARGE_SCREEN_KAFKA_STATS'' ' ||
      '    AND (BATCH_SIZE IS NULL OR BATCH_SIZE < 1000 OR BATCH_SIZE > 1000000))'
      INTO v_cnt;
    IF v_cnt <> 0 THEN
      fail('数据不满足目标约束，非法行数=' || v_cnt || '；停止，不修改数据');
    END IF;
  END;

  PROCEDURE validate_batch_related_constraints IS
    v_expected_nn VARCHAR2(32767);
    v_batch_ident VARCHAR2(64);
    v_canon VARCHAR2(32767);
    v_related_cnt INTEGER := 0;
    v_cc_total INTEGER;
    v_cc_member INTEGER;
    v_cc_other INTEGER;
    v_cond_related BOOLEAN;
    v_member_related BOOLEAN;
    v_related BOOLEAN;
  BEGIN
    v_expected_nn := canon_cond('BATCH_SIZE IS NOT NULL');
    v_batch_ident := 'I' || TO_CHAR(LENGTH('BATCH_SIZE')) || ':BATCH_SIZE;';
    FOR r IN (
      SELECT con.constraint_name, con.constraint_type, con.status, con.validated,
             con.generated, con.search_condition_vc
        FROM all_constraints con
       WHERE con.owner = v_owner
         AND con.table_name = c_table
         AND con.constraint_type = 'C'
       ORDER BY con.constraint_name
    ) LOOP
      IF r.constraint_name <> c_old_ck AND r.constraint_name <> c_new_ck THEN
        IF r.search_condition_vc IS NULL THEN
          fail('CHECK 约束条件为空，无法判断与 BATCH_SIZE 的关系: ' || r.constraint_name);
        END IF;
        v_canon := canon_cond(r.search_condition_vc);
        v_cond_related := (INSTR(v_canon, v_batch_ident) > 0);
        SELECT COUNT(*),
               NVL(SUM(CASE WHEN column_name = 'BATCH_SIZE' THEN 1 ELSE 0 END), 0),
               NVL(SUM(CASE WHEN column_name <> 'BATCH_SIZE' THEN 1 ELSE 0 END), 0)
          INTO v_cc_total, v_cc_member, v_cc_other
          FROM all_cons_columns
         WHERE owner = v_owner
           AND table_name = c_table
           AND constraint_name = r.constraint_name;
        v_member_related := (v_cc_member > 0);
        IF v_cc_total > 0 THEN
          IF v_member_related AND NOT v_cond_related THEN
            fail('CHECK 约束列成员包含 BATCH_SIZE 但条件未引用，关系冲突: ' ||
                 r.constraint_name);
          END IF;
          IF v_cond_related AND NOT v_member_related THEN
            fail('CHECK 约束条件引用 BATCH_SIZE 但列成员不含该列，关系冲突: ' ||
                 r.constraint_name);
          END IF;
        END IF;
        v_related := v_cond_related OR v_member_related;
        IF v_related THEN
          v_related_cnt := v_related_cnt + 1;
          IF r.status IS NULL OR r.status <> 'ENABLED' THEN
            fail('BATCH_SIZE 相关 CHECK 约束未启用: ' || r.constraint_name ||
                 ' status=' || NVL(r.status, '<NULL>'));
          END IF;
          IF r.validated IS NULL OR r.validated <> 'VALIDATED' THEN
            fail('BATCH_SIZE 相关 CHECK 约束未验证: ' || r.constraint_name ||
                 ' validated=' || NVL(r.validated, '<NULL>'));
          END IF;
          IF v_canon <> v_expected_nn THEN
            fail('BATCH_SIZE 存在额外 CHECK 限制或条件冲突: ' || r.constraint_name ||
                 ' cond=' || r.search_condition_vc);
          END IF;
          IF r.generated IS NULL OR r.generated <> 'GENERATED NAME' THEN
            fail('BATCH_SIZE 相关 CHECK 不是系统生成 NOT NULL，停止: ' ||
                 r.constraint_name || ' generated=' || NVL(r.generated, '<NULL>'));
          END IF;
          IF v_cc_total <> 0 AND NOT (v_cc_total = 1 AND v_cc_member = 1 AND v_cc_other = 0) THEN
            fail('BATCH_SIZE 系统 NOT NULL 约束列成员矛盾: ' || r.constraint_name ||
                 ' total=' || v_cc_total || ' member=' || v_cc_member ||
                 ' other=' || v_cc_other);
          END IF;
          DBMS_OUTPUT.PUT_LINE('RELATED_BATCH_CHECK_ALLOWED|' || r.constraint_name ||
                               '|members=' || v_cc_total || '|generated=' || r.generated);
        END IF;
      END IF;
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('BATCH_RELATED_CHECK_COUNT=' || v_related_cnt ||
                         ' (仅放行合法系统 NOT NULL，无额外限制)');
  END;

BEGIN
  -- 0) 生产参数显式性与格式校验
  IF TRIM(NVL(v_expected_conn, '')) IS NULL
     OR TRIM(NVL(v_expected_db, '')) IS NULL
     OR TRIM(NVL(v_expected_inst, '')) IS NULL
     OR TRIM(NVL(v_expected_svc, '')) IS NULL
     OR TRIM(NVL(v_expected_con, '')) IS NULL
     OR TRIM(NVL(v_expected_user, '')) IS NULL
     OR TRIM(NVL(v_expected_schema, '')) IS NULL
     OR TRIM(NVL(v_expected_owner, '')) IS NULL
     OR TRIM(NVL(v_expected_ver, '')) IS NULL THEN
    fail('缺少生产目标参数；任一显式参数为空即停止');
  END IF;
  v_owner := UPPER(TRIM(v_expected_owner));
  IF NOT REGEXP_LIKE(v_owner, '^[A-Z][A-Z0-9_$#]{0,127}$') THEN
    fail('EXPECTED_TABLE_OWNER 非简单未加引号标识符: ' || v_expected_owner);
  END IF;

  -- 1) 连接端点与身份核验（执行前；建后再次核验）
  verify_identity('PRE');

  -- 2) 对象与基线定义断言（按生产实际元数据校验，不使用开发行快照）
  SELECT COUNT(*)
    INTO v_visible_col_cnt
    FROM all_tab_cols
   WHERE owner = v_owner
     AND table_name = c_table
     AND hidden_column = 'NO';
  SELECT COUNT(*)
    INTO v_baseline_col_cnt
    FROM all_tab_cols
   WHERE owner = v_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name IN (
       'TASK_CODE', 'TASK_NAME', 'ENABLED', 'STARTUP_DELAY_MINUTES',
       'SCHEDULE_INTERVAL_MINUTES', 'SAFETY_DELAY_MINUTES', 'BATCH_SIZE',
       'MAX_BATCHES_PER_RUN', 'MAX_RUN_DURATION_SECONDS', 'CREATE_TIME',
       'UPDATE_TIME', 'UPDATED_BY'
     );
  IF v_baseline_col_cnt <> 12 THEN
    fail('原有 12 列基线不完整，匹配列数=' || v_baseline_col_cnt);
  END IF;
  SELECT COUNT(*)
    INTO v_flush_col_cnt
    FROM all_tab_cols
   WHERE owner = v_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name = 'FLUSH_INTERVAL_SECONDS';
  IF v_flush_col_cnt NOT IN (0, 1) THEN
    fail('FLUSH_INTERVAL_SECONDS 列数量异常: ' || v_flush_col_cnt);
  END IF;
  IF v_visible_col_cnt <> 12 + v_flush_col_cnt THEN
    fail('可见列数异常（应为 12 或包 A 完成后的 13）: ' || v_visible_col_cnt ||
         ', flush_col=' || v_flush_col_cnt);
  END IF;

  SELECT data_type, nullable
    INTO v_task_code_type, v_task_code_null
    FROM all_tab_cols
   WHERE owner = v_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name = 'TASK_CODE';
  IF v_task_code_type IS NULL OR v_task_code_type NOT IN ('VARCHAR2', 'CHAR')
     OR v_task_code_null IS NULL OR v_task_code_null <> 'N' THEN
    fail('TASK_CODE 基线定义不符: ' || NVL(v_task_code_type, '<NULL>') ||
         ' nullable=' || NVL(v_task_code_null, '<NULL>'));
  END IF;

  SELECT data_type, data_precision, data_scale, nullable, data_default
    INTO v_data_type, v_precision, v_scale, v_nullable, v_default
    FROM all_tab_cols
   WHERE owner = v_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name = 'BATCH_SIZE';
  IF v_data_type IS NULL OR v_data_type <> 'NUMBER'
     OR v_precision IS NULL OR v_precision <> 10
     OR v_scale IS NULL OR v_scale <> 0
     OR v_nullable IS NULL OR v_nullable <> 'N' THEN
    fail('BATCH_SIZE 基线定义不符（应为 NUMBER(10,0) NOT NULL）: ' ||
         NVL(v_data_type, '<NULL>') || '(' ||
         NVL(TO_CHAR(v_precision), '<NULL>') || ',' ||
         NVL(TO_CHAR(v_scale), '<NULL>') || ') nullable=' || NVL(v_nullable, '<NULL>'));
  END IF;
  IF v_default IS NULL THEN
    fail('BATCH_SIZE 共享默认值缺失，无法按生产实际基线无损比对');
  END IF;
  DBMS_OUTPUT.PUT_LINE('BASE_BATCH_SIZE_META actual_default_enc=' || enc(v_default));

  snapshot_columns(v_owner, c_table, v_col_before, v_col_before_cnt);
  v_row_expr := build_row_expr(v_owner, c_table);
  snapshot_rows(v_owner, c_table, v_row_expr, v_row_before, v_row_before_cnt);
  snapshot_constraints(v_owner, c_table, v_cons_before, v_cons_before_cnt);

  -- 3) 旧/新约束状态分类（双约束并存启动即停止，不自动续删）
  validate_named_check(c_old_ck, c_old_cond, 'BATCH_SIZE', v_old_state);
  validate_named_check(c_new_ck, c_new_cond, 'BATCH_SIZE,TASK_CODE', v_new_state);
  IF v_old_state = 'EXISTS_VALID' AND v_new_state = 'ABSENT' THEN
    v_final_state := 'OLD_ONLY_UNEXECUTED';
  ELSIF v_old_state = 'EXISTS_VALID' AND v_new_state = 'EXISTS_VALID' THEN
    fail('启动即双约束并存（旧/新均 ENABLED/VALIDATED），包 B 本轮停止并保留现场；正向完成或回退须另行审批');
  ELSIF v_old_state = 'ABSENT' AND v_new_state = 'EXISTS_VALID' THEN
    v_final_state := 'COMPLETED_NEW_ONLY';
  ELSE
    fail('约束状态异常（均缺失或任一异常）: old=' || v_old_state || ', new=' || v_new_state);
  END IF;

  validate_batch_related_constraints;

  DBMS_OUTPUT.PUT_LINE('PRE_STATE=' || v_final_state ||
                       ' old=' || v_old_state || ' new=' || v_new_state ||
                       ' owner=' || v_owner ||
                       ' visible_cols=' || v_visible_col_cnt ||
                       ' rows=' || v_row_before_cnt ||
                       ' constraints=' || v_cons_before_cnt);

  -- 4) 数据校验（按生产实际行数据，不引用开发快照）
  assert_data_valid;
  DBMS_OUTPUT.PUT_LINE('DATA_CHECK_OK rows=' || v_row_before_cnt ||
                       ' (state=' || v_final_state || ')');

  -- 5) 按状态执行（始终保持至少一个已启用且已验证的 BATCH_SIZE 范围约束）
  IF v_final_state = 'OLD_ONLY_UNEXECUTED' THEN
    IF v_new_state <> 'ABSENT' OR v_old_state <> 'EXISTS_VALID' THEN
      fail('新增前状态与预期不符: old=' || v_old_state || ', new=' || v_new_state);
    END IF;
    BEGIN
      EXECUTE IMMEDIATE
        'ALTER TABLE ' || v_owner || '.' || c_table ||
        ' ADD CONSTRAINT CK_CDC_STATS_CFG_BATCH_TASK CHECK (' || c_new_cond || ') ENABLE VALIDATE';
      DBMS_OUTPUT.PUT_LINE('DDL_ADD_NEW_CONSTRAINT_COMMITTED_IMPLICITLY');
    EXCEPTION
      WHEN OTHERS THEN
        fail('新增约束失败（DDL 原子且隐式提交；原约束仍在，按恢复文档核查，不自动重试）: ' || SQLERRM);
    END;
    -- 确认本次新增成功：新增前无新约束、新增后新旧均有效且语义/列正确
    validate_named_check(c_old_ck, c_old_cond, 'BATCH_SIZE', v_old_state);
    validate_named_check(c_new_ck, c_new_cond, 'BATCH_SIZE,TASK_CODE', v_new_state);
    IF v_old_state <> 'EXISTS_VALID' OR v_new_state <> 'EXISTS_VALID' THEN
      fail('新增后约束状态异常: old=' || v_old_state || ', new=' || v_new_state);
    END IF;
    assert_data_valid;
    snapshot_columns(v_owner, c_table, v_col_after, v_col_after_cnt);
    assert_cols_identical(v_col_before, v_col_after);
    snapshot_rows(v_owner, c_table, v_row_expr, v_row_after, v_row_after_cnt);
    assert_rows_same(v_row_before, v_row_after);
    snapshot_constraints(v_owner, c_table, v_cons_after, v_cons_after_cnt);
    IF NOT v_cons_after.EXISTS(c_old_ck)
       OR v_cons_after(c_old_ck) <> v_cons_before(c_old_ck) THEN
      fail('新增后原批量约束定义或状态发生变化');
    END IF;
    IF NOT v_cons_after.EXISTS(c_new_ck) THEN
      fail('新增后约束快照缺少新约束');
    END IF;
    IF v_cons_after_cnt <> v_cons_before_cnt + 1 THEN
      fail('新增后约束数量异常: before=' || v_cons_before_cnt ||
           ', after=' || v_cons_after_cnt);
    END IF;
    assert_other_constraints_same(v_cons_before, v_cons_after);
    DBMS_OUTPUT.PUT_LINE('NEW_CONSTRAINT_VERIFIED dual_state_before_drop=YES');
    BEGIN
      EXECUTE IMMEDIATE
        'ALTER TABLE ' || v_owner || '.' || c_table ||
        ' DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH';
      DBMS_OUTPUT.PUT_LINE('DDL_DROP_OLD_CONSTRAINT_COMMITTED_IMPLICITLY');
    EXCEPTION
      WHEN OTHERS THEN
        fail('删除原约束失败；当前为双约束中间态且无无约束窗口，按恢复文档处置，不自动重试: ' || SQLERRM);
    END;
  ELSE
    -- 仅新约束有效：完整复核后跳过，不执行任何 DDL
    IF v_old_state <> 'ABSENT' OR v_new_state <> 'EXISTS_VALID' THEN
      fail('跳过前状态异常: old=' || v_old_state || ', new=' || v_new_state);
    END IF;
    assert_data_valid;
    snapshot_columns(v_owner, c_table, v_col_after, v_col_after_cnt);
    assert_cols_identical(v_col_before, v_col_after);
    snapshot_rows(v_owner, c_table, v_row_expr, v_row_after, v_row_after_cnt);
    assert_rows_same(v_row_before, v_row_after);
    snapshot_constraints(v_owner, c_table, v_cons_after, v_cons_after_cnt);
    assert_constraints_identical(v_cons_before, v_cons_after);
    DBMS_OUTPUT.PUT_LINE('SKIP_ALREADY_COMPLETED: 新约束存在且有效，原约束不存在；完整复核通过');
  END IF;

  -- 6) 最终状态与不变量复核
  validate_named_check(c_old_ck, c_old_cond, 'BATCH_SIZE', v_old_state);
  validate_named_check(c_new_ck, c_new_cond, 'BATCH_SIZE,TASK_CODE', v_new_state);
  IF v_old_state <> 'ABSENT' OR v_new_state <> 'EXISTS_VALID' THEN
    fail('最终约束状态异常: old=' || v_old_state || ', new=' || v_new_state);
  END IF;
  assert_data_valid;
  snapshot_columns(v_owner, c_table, v_col_after, v_col_after_cnt);
  assert_cols_identical(v_col_before, v_col_after);
  snapshot_rows(v_owner, c_table, v_row_expr, v_row_after, v_row_after_cnt);
  assert_rows_same(v_row_before, v_row_after);
  snapshot_constraints(v_owner, c_table, v_cons_after, v_cons_after_cnt);
  assert_other_constraints_same(v_cons_before, v_cons_after);
  IF v_cons_after_cnt <> v_cons_before_cnt THEN
    fail('最终约束数量异常: before=' || v_cons_before_cnt ||
         ', after=' || v_cons_after_cnt);
  END IF;
  IF NOT v_cons_after.EXISTS(c_new_ck) OR v_cons_after.EXISTS(c_old_ck) THEN
    fail('最终约束快照与预期不符');
  END IF;
  verify_identity('POST');

  DBMS_OUTPUT.PUT_LINE('FINAL_STATE=COMPLETED_NEW_ONLY old=' || v_old_state ||
                       ' new=' || v_new_state ||
                       ' owner=' || v_owner ||
                       ' rows=' || v_row_after_cnt ||
                       ' visible_cols=' || v_col_after_cnt ||
                       ' constraints=' || v_cons_after_cnt);
  DBMS_OUTPUT.PUT_LINE('=== POST CHECK: CONSTRAINTS / BATCH_SIZE / ROWS (READ ONLY) ===');
  FOR r IN (
    SELECT constraint_name, constraint_type, status, validated, generated, search_condition_vc
      FROM all_constraints
     WHERE owner = v_owner
       AND table_name = c_table
       AND constraint_name IN ('CK_CDC_STATS_CFG_BATCH', 'CK_CDC_STATS_CFG_BATCH_TASK', 'CK_CDC_STATS_CFG_BATCHES')
     ORDER BY constraint_name
  ) LOOP
    DBMS_OUTPUT.PUT_LINE('CONSTRAINT|' || r.constraint_name || '|' || r.constraint_type || '|' ||
      r.status || '|' || r.validated || '|' || r.generated || '|' ||
      NVL(r.search_condition_vc, '<NULL>'));
  END LOOP;
  FOR r IN (
    SELECT column_name, data_type, data_precision, data_scale, nullable, data_default
      FROM all_tab_cols
     WHERE owner = v_owner
       AND table_name = c_table
       AND column_name = 'BATCH_SIZE'
  ) LOOP
    DBMS_OUTPUT.PUT_LINE('COLUMN|' || r.column_name || '|' || r.data_type || '|' ||
      NVL(TO_CHAR(r.data_precision), '<NULL>') || '|' ||
      NVL(TO_CHAR(r.data_scale), '<NULL>') || '|' || r.nullable || '|' ||
      NVL(r.data_default, '<NULL>'));
  END LOOP;
  OPEN v_cur FOR 'SELECT TASK_CODE, TO_CHAR(BATCH_SIZE) FROM ' || v_owner || '.' || c_table ||
                 ' ORDER BY TASK_CODE';
  LOOP
    FETCH v_cur INTO v_task_code, v_batch_val;
    EXIT WHEN v_cur%NOTFOUND;
    DBMS_OUTPUT.PUT_LINE('ROW|' || v_task_code || '|' || v_batch_val);
  END LOOP;
  CLOSE v_cur;
END;
/

PROMPT === R2 SUCCESS MARKER (must appear exactly once) ===
PROMPT LSKAFKA_FLUSH_DB_EXPAND_001_PROD_BATCH_CHECK_SUCCESS_MARKER
EXIT 0
