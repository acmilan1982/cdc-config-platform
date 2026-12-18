-- ============================================================================
-- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001
-- 文件：DEV-INTERVAL.sql（开发库包 A）
-- 状态：PENDING_APPROVAL（仅审批材料；本文件不构成数据库执行授权）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com
--       实例 prod、DB_NAME=PROD、会话用户 CDC、Schema CDC
--       对象 CDC.CDC_STATS_TASK_CONFIG
-- 目的：仅新增 FLUSH_INTERVAL_SECONDS（NUMBER DEFAULT 60 NOT NULL，
--       命名 CHECK 同时限制 10-3600 且为整数）及列注释。
-- 影响量：开发库预检 12 列、2 行；新增 1 列、1 个用户命名 CHECK 及系统
--         NOT NULL 约束；不修改原有 12 列及原值，不修改原约束，不执行 DML。
-- 风险：DDL 隐式提交；列已存在但不完全符合时停止；部分完成需人工处置。
-- 恢复：优先保留兼容新增列，不自动删列；详见 BACKUP-VERIFY-RECOVERY.md。
-- 禁止：无 UPDATE/INSERT/DELETE/MERGE/TRUNCATE；不删旧列、不禁用旧任务、
--       不调整 Kafka 位点、不授权、不切换服务；不包含连接命令或密码。
-- 执行前须另行获得人工明确同意，并已完成只读身份核验与备份。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 100
SET TRIMSPOOL ON
SET DEFINE ON
WHENEVER SQLERROR EXIT SQL.SQLCODE
WHENEVER OSERROR EXIT FAILURE

DECLARE
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  c_table CONSTANT VARCHAR2(128) := 'CDC_STATS_TASK_CONFIG';
  c_col CONSTANT VARCHAR2(128) := 'FLUSH_INTERVAL_SECONDS';
  c_ck CONSTANT VARCHAR2(128) := 'CK_CDC_STATS_CFG_FLUSH_INTERVAL';
  c_comment CONSTANT VARCHAR2(4000) := '写入间隔（秒），范围 10-3600 的整数；修改后重启生效';
  c_expected_cond CONSTANT VARCHAR2(4000) :=
    'FLUSH_INTERVAL_SECONDS BETWEEN 10 AND 3600 AND FLUSH_INTERVAL_SECONDS = TRUNC(FLUSH_INTERVAL_SECONDS)';

  TYPE t_str_map IS TABLE OF VARCHAR2(32767) INDEX BY VARCHAR2(4000);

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

  v_owner_s VARCHAR2(128) := c_owner;
  v_owner VARCHAR2(128) := 'CDC';

  v_obj_any_c INTEGER;
  v_obj_table_c INTEGER;
  v_visible_col_cnt INTEGER;
  v_baseline_col_cnt INTEGER;
  v_col_any_cnt INTEGER;
  v_old_ck_cnt INTEGER;
  v_pk_cnt INTEGER;

  v_actual_col VARCHAR2(128);
  v_hidden VARCHAR2(3);
  v_data_type VARCHAR2(128);
  v_precision NUMBER;
  v_scale NUMBER;
  v_nullable VARCHAR2(4);
  v_default VARCHAR2(4000);
  v_comment VARCHAR2(4000);
  v_actual_ck VARCHAR2(128);
  v_ck_type VARCHAR2(2);
  v_ck_status VARCHAR2(16);
  v_ck_validated VARCHAR2(16);
  v_ck_generated VARCHAR2(30);
  v_ck_cond VARCHAR2(4000);
  v_ck_member_cnt INTEGER;
  v_ck_total_cols INTEGER;
  v_ck_name_global_cnt INTEGER;
  v_ck_other_user_cnt INTEGER;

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
  v_need_alter BOOLEAN := FALSE;
  v_state VARCHAR2(64);
  v_k VARCHAR2(4000);
  v_extra_cnt INTEGER := 0;
  v_has_new_ck BOOLEAN := FALSE;
  v_gen_ok INTEGER;
  v_gen_total INTEGER;
  v_gen_member_ok INTEGER;
  v_gen_other_ok INTEGER;
  v_gen_cond VARCHAR2(4000);
  v_bad_val_cnt INTEGER;
  v_not60_cnt INTEGER;
  v_after_total_rows INTEGER;
  v_after_kafka_row VARCHAR2(4000);

  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[DEV-INTERVAL] ' || p_msg);
  END;

  FUNCTION norm_cond(p_txt VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := UPPER(NVL(p_txt, ''));
  BEGIN
    v := REPLACE(v, '"', '');
    v := REPLACE(v, ' ', '');
    v := REPLACE(v, CHR(9), '');
    v := REPLACE(v, CHR(10), '');
    v := REPLACE(v, CHR(13), '');
    v := REPLACE(v, '(', '');
    v := REPLACE(v, ')', '');
    v := REPLACE(v, '!=', '<>');
    RETURN v;
  END;

  FUNCTION norm_default(p_txt VARCHAR2) RETURN VARCHAR2 IS
    v VARCHAR2(4000) := UPPER(NVL(p_txt, ''));
  BEGIN
    v := REPLACE(v, ' ', '');
    v := REPLACE(v, CHR(9), '');
    v := REPLACE(v, CHR(10), '');
    v := REPLACE(v, CHR(13), '');
    v := REPLACE(v, '(', '');
    v := REPLACE(v, ')', '');
    RETURN v;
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
    v_cur SYS_REFCURSOR;
    v_code VARCHAR2(4000);
    v_fp VARCHAR2(32767);
    v_sql VARCHAR2(32767);
  BEGIN
    p_map.DELETE;
    p_cnt := 0;
    v_sql := 'SELECT TASK_CODE, ' || p_expr || ' FROM ' || p_owner || '.' || p_table ||
             ' ORDER BY TASK_CODE';
    OPEN v_cur FOR v_sql;
    LOOP
      FETCH v_cur INTO v_code, v_fp;
      EXIT WHEN v_cur%NOTFOUND;
      IF v_code IS NULL THEN
        fail('TASK_CODE 存在 NULL，停止行快照');
      END IF;
      IF p_map.EXISTS(v_code) THEN
        fail('TASK_CODE 重复，停止行快照: ' || v_code);
      END IF;
      p_map(v_code) := v_fp;
      p_cnt := p_cnt + 1;
    END LOOP;
    CLOSE v_cur;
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
      p_map(c.column_name) := c.data_type || '|' || TO_CHAR(c.data_length) || '|' ||
        NVL(TO_CHAR(c.data_precision), '~') || '|' || NVL(TO_CHAR(c.data_scale), '~') || '|' ||
        c.nullable || '|' || norm_default(v_def);
      p_cnt := p_cnt + 1;
    END LOOP;
  END;

  PROCEDURE assert_cols_preserved(p_before t_str_map, p_after t_str_map) IS
    v_key VARCHAR2(4000);
  BEGIN
    v_key := p_before.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF NOT p_after.EXISTS(v_key) THEN
        fail('原有列缺失: ' || v_key);
      END IF;
      IF p_after(v_key) <> p_before(v_key) THEN
        fail('原有列定义变化: ' || v_key);
      END IF;
      v_key := p_before.NEXT(v_key);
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
             (SELECT LISTAGG(cc.column_name, ',') WITHIN GROUP (ORDER BY cc.position)
                FROM all_cons_columns cc
               WHERE cc.owner = con.owner
                 AND cc.table_name = con.table_name
                 AND cc.constraint_name = con.constraint_name) AS cons_cols
        FROM all_constraints con
       WHERE con.owner = p_owner
         AND con.table_name = p_table
    ) LOOP
      p_map(c.constraint_name) := c.constraint_type || '|' || c.status || '|' ||
        c.validated || '|' || c.generated || '|' ||
        norm_cond(c.search_condition_vc) || '|' || NVL(c.cons_cols, '~');
      p_cnt := p_cnt + 1;
    END LOOP;
  END;

  PROCEDURE assert_constraints_preserved(p_before t_str_map, p_after t_str_map) IS
    v_key VARCHAR2(4000);
  BEGIN
    v_key := p_before.FIRST;
    WHILE v_key IS NOT NULL LOOP
      IF NOT p_after.EXISTS(v_key) THEN
        fail('原有约束缺失: ' || v_key);
      END IF;
      IF p_after(v_key) <> p_before(v_key) THEN
        fail('原有约束定义或状态变化: ' || v_key);
      END IF;
      v_key := p_before.NEXT(v_key);
    END LOOP;
  END;

  PROCEDURE assert_new_column_complete IS
    v_cnt INTEGER;
    v_col VARCHAR2(128);
    v_hidden_col VARCHAR2(3);
    v_type VARCHAR2(128);
    v_prec NUMBER;
    v_sc NUMBER;
    v_null VARCHAR2(4);
    v_def VARCHAR2(4000);
    v_com VARCHAR2(4000);
    v_ck_name VARCHAR2(128);
    v_ck_t VARCHAR2(2);
    v_ck_s VARCHAR2(16);
    v_ck_v VARCHAR2(16);
    v_ck_g VARCHAR2(30);
    v_ck_c VARCHAR2(4000);
    v_cols_total INTEGER;
    v_cols_member INTEGER;
    v_name_elsewhere INTEGER;
    v_other_check INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO v_cnt
      FROM all_tab_cols
     WHERE owner = v_owner
       AND table_name = c_table
       AND UPPER(column_name) = c_col;
    IF v_cnt <> 1 THEN
      fail('新列不存在或存在同名冲突列，数量=' || v_cnt);
    END IF;
    SELECT column_name, hidden_column, data_type, data_precision, data_scale, nullable, data_default
      INTO v_col, v_hidden_col, v_type, v_prec, v_sc, v_null, v_def
      FROM all_tab_cols
     WHERE owner = v_owner
       AND table_name = c_table
       AND UPPER(column_name) = c_col;
    IF v_col <> c_col THEN
      fail('同名异构列（大小写不一致）: ' || v_col);
    END IF;
    IF v_hidden_col <> 'NO' THEN
      fail('同名列为隐藏列，状态异常');
    END IF;
    IF NVL(v_type, '~') <> 'NUMBER' THEN
      fail('新列类型应为 NUMBER，实际=' || NVL(v_type, '<NULL>'));
    END IF;
    IF v_prec IS NOT NULL OR v_sc IS NOT NULL THEN
      fail('新列应为无精度/无标度 NUMBER');
    END IF;
    IF NVL(v_null, '~') <> 'N' THEN
      fail('新列必须 NOT NULL');
    END IF;
    IF norm_default(v_def) <> '60' THEN
      fail('新列默认值应为 60，实际=' || NVL(v_def, '<NULL>'));
    END IF;
    BEGIN
      SELECT comments
        INTO v_com
        FROM all_col_comments
       WHERE owner = v_owner
         AND table_name = c_table
         AND column_name = c_col;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        v_com := NULL;
    END;
    IF NVL(v_com, '<NULL>') <> c_comment THEN
      fail('新列注释缺失或不一致');
    END IF;
    SELECT COUNT(*)
      INTO v_name_elsewhere
      FROM all_constraints
     WHERE UPPER(constraint_name) = c_ck
       AND NOT (owner = v_owner AND table_name = c_table);
    IF v_name_elsewhere > 0 THEN
      fail('同名约束已存在于其他表或模式对象: ' || c_ck);
    END IF;
    SELECT COUNT(*)
      INTO v_cnt
      FROM all_constraints
     WHERE owner = v_owner
       AND table_name = c_table
       AND UPPER(constraint_name) = c_ck;
    IF v_cnt <> 1 THEN
      fail('命名 CHECK 约束不存在或数量异常: ' || c_ck);
    END IF;
    SELECT constraint_name, constraint_type, status, validated, generated, search_condition_vc
      INTO v_ck_name, v_ck_t, v_ck_s, v_ck_v, v_ck_g, v_ck_c
      FROM all_constraints
     WHERE owner = v_owner
       AND table_name = c_table
       AND UPPER(constraint_name) = c_ck;
    IF v_ck_name <> c_ck THEN
      fail('约束名大小写不一致: ' || v_ck_name);
    END IF;
    IF v_ck_t <> 'C' THEN
      fail('目标约束不是 CHECK 约束');
    END IF;
    IF v_ck_s <> 'ENABLED' THEN
      fail('目标约束未启用: ' || NVL(v_ck_s, '<NULL>'));
    END IF;
    IF v_ck_v <> 'VALIDATED' THEN
      fail('目标约束未验证: ' || NVL(v_ck_v, '<NULL>'));
    END IF;
    IF NVL(v_ck_g, '~') <> 'USER NAME' THEN
      fail('目标约束不是用户命名约束: ' || NVL(v_ck_g, '<NULL>'));
    END IF;
    IF norm_cond(v_ck_c) <> norm_cond(c_expected_cond) THEN
      fail('目标约束条件不一致: ' || NVL(v_ck_c, '<NULL>'));
    END IF;
    SELECT COUNT(*)
      INTO v_cols_total
      FROM all_cons_columns
     WHERE owner = v_owner
       AND table_name = c_table
       AND constraint_name = c_ck;
    SELECT COUNT(*)
      INTO v_cols_member
      FROM all_cons_columns
     WHERE owner = v_owner
       AND table_name = c_table
       AND constraint_name = c_ck
       AND column_name = c_col;
    IF v_cols_total <> 1 OR v_cols_member <> 1 THEN
      fail('目标约束列范围异常，total=' || v_cols_total || ', member=' || v_cols_member);
    END IF;
    SELECT COUNT(*)
      INTO v_other_check
      FROM all_constraints con
      JOIN all_cons_columns cc
        ON cc.owner = con.owner
       AND cc.table_name = con.table_name
       AND cc.constraint_name = con.constraint_name
     WHERE con.owner = v_owner
       AND con.table_name = c_table
       AND con.constraint_type = 'C'
       AND con.generated = 'USER NAME'
       AND con.constraint_name <> c_ck
       AND cc.column_name = c_col;
    IF v_other_check > 0 THEN
      fail('新列存在其他用户 CHECK 约束冲突');
    END IF;
  END;

BEGIN
  -- 1) 连接端点与身份核验（库名本身不足以辨别环境）
  v_connect_norm := UPPER(TRIM(v_connect_id));
  IF SUBSTR(v_connect_norm, 1, 2) = '//' THEN
    v_connect_norm := SUBSTR(v_connect_norm, 3);
  END IF;
  IF v_connect_norm <> '192.168.174.65:1521/PROD.ENMOTECH.COM' THEN
    fail('开发库连接标识不符: _CONNECT_IDENTIFIER=' || v_connect_id);
  END IF;

  SELECT name, open_mode, database_role
    INTO v_db_name, v_open_mode, v_db_role
    FROM v$database;
  SELECT instance_name, version, status
    INTO v_instance, v_version, v_status
    FROM v$instance;
  v_db_name_ctx := SYS_CONTEXT('USERENV', 'DB_NAME');
  v_instance_ctx := SYS_CONTEXT('USERENV', 'INSTANCE_NAME');
  v_service := SYS_CONTEXT('USERENV', 'SERVICE_NAME');
  v_con := SYS_CONTEXT('USERENV', 'CON_NAME');
  v_user := SYS_CONTEXT('USERENV', 'SESSION_USER');
  v_schema := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');

  IF UPPER(NVL(v_db_name, '~')) <> 'PROD' OR UPPER(NVL(v_db_name_ctx, '~')) <> 'PROD' THEN
    fail('DB_NAME 不符: v$database=' || v_db_name || ', USERENV=' || v_db_name_ctx);
  END IF;
  IF UPPER(NVL(v_instance, '~')) <> 'PROD' OR UPPER(NVL(v_instance_ctx, '~')) <> 'PROD' THEN
    fail('实例名不符: v$instance=' || v_instance || ', USERENV=' || v_instance_ctx);
  END IF;
  IF UPPER(NVL(v_service, '~')) <> 'PROD.ENMOTECH.COM' THEN
    fail('SERVICE_NAME 不符: ' || NVL(v_service, '<NULL>'));
  END IF;
  IF UPPER(NVL(v_con, '~')) <> 'PROD' THEN
    fail('CON_NAME 不符: ' || NVL(v_con, '<NULL>'));
  END IF;
  IF UPPER(NVL(v_user, '~')) <> 'CDC' OR UPPER(NVL(v_schema, '~')) <> 'CDC' THEN
    fail('会话用户或当前 Schema 不符: user=' || v_user || ', schema=' || v_schema);
  END IF;
  IF v_open_mode <> 'READ WRITE' THEN
    fail('数据库非 READ WRITE: ' || NVL(v_open_mode, '<NULL>'));
  END IF;
  IF v_db_role <> 'PRIMARY' THEN
    fail('数据库角色非 PRIMARY: ' || NVL(v_db_role, '<NULL>'));
  END IF;
  IF v_status <> 'OPEN' THEN
    fail('实例状态非 OPEN: ' || NVL(v_status, '<NULL>'));
  END IF;
  IF v_version NOT LIKE '19.%' THEN
    fail('数据库版本非 19.x: ' || NVL(v_version, '<NULL>'));
  END IF;
  DBMS_OUTPUT.PUT_LINE('IDENTITY_OK connect=' || v_connect_id || ' db=' || v_db_name ||
                       ' instance=' || v_instance || ' service=' || v_service ||
                       ' user=' || v_user || ' schema=' || v_schema || ' version=' || v_version);

  -- 2) 对象、基线列与行数前置断言
  SELECT COUNT(*)
    INTO v_obj_any_c
    FROM all_objects
   WHERE owner = c_owner
     AND object_name = c_table;
  IF v_obj_any_c <> 1 THEN
    fail('目标同名对象数量异常: ' || v_obj_any_c);
  END IF;
  SELECT COUNT(*)
    INTO v_obj_table_c
    FROM all_objects
   WHERE owner = c_owner
     AND object_name = c_table
     AND object_type = 'TABLE'
     AND status = 'VALID';
  IF v_obj_table_c <> 1 THEN
    fail('目标表不存在、非 VALID 或对象类型冲突');
  END IF;

  SELECT COUNT(*)
    INTO v_visible_col_cnt
    FROM all_tab_cols
   WHERE owner = c_owner
     AND table_name = c_table
     AND hidden_column = 'NO';
  SELECT COUNT(*)
    INTO v_baseline_col_cnt
    FROM all_tab_cols
   WHERE owner = c_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name IN (
       'TASK_CODE', 'TASK_NAME', 'ENABLED', 'STARTUP_DELAY_MINUTES',
       'SCHEDULE_INTERVAL_MINUTES', 'SAFETY_DELAY_MINUTES', 'BATCH_SIZE',
       'MAX_BATCHES_PER_RUN', 'MAX_RUN_DURATION_SECONDS', 'CREATE_TIME',
       'UPDATE_TIME', 'UPDATED_BY'
     );
  IF v_baseline_col_cnt <> 12 THEN
    fail('原有 12 列基线不完整，实际匹配列数=' || v_baseline_col_cnt);
  END IF;
  SELECT COUNT(*)
    INTO v_col_any_cnt
    FROM all_tab_cols
   WHERE owner = c_owner
     AND table_name = c_table
     AND UPPER(column_name) = c_col;
  IF v_col_any_cnt > 1 THEN
    fail('FLUSH_INTERVAL_SECONDS 同名冲突列数量=' || v_col_any_cnt);
  END IF;
  IF v_col_any_cnt = 0 AND v_visible_col_cnt <> 12 THEN
    fail('新列不存在但可见列数非 12: ' || v_visible_col_cnt);
  END IF;
  IF v_col_any_cnt = 1 AND v_visible_col_cnt <> 13 THEN
    fail('新列存在但可见列数非 13: ' || v_visible_col_cnt);
  END IF;

  SELECT COUNT(*)
    INTO v_old_ck_cnt
    FROM all_constraints
   WHERE owner = c_owner
     AND table_name = c_table
     AND constraint_type = 'C'
     AND status = 'ENABLED'
     AND validated = 'VALIDATED'
     AND constraint_name IN (
       'CK_CDC_STATS_CFG_BATCH', 'CK_CDC_STATS_CFG_BATCHES', 'CK_CDC_STATS_CFG_DELAY',
       'CK_CDC_STATS_CFG_DURATION', 'CK_CDC_STATS_CFG_ENABLED',
       'CK_CDC_STATS_CFG_INTERVAL', 'CK_CDC_STATS_CFG_START_DELAY'
     );
  IF v_old_ck_cnt <> 7 THEN
    fail('原有 7 个用户 CHECK 约束缺失或状态异常，匹配数=' || v_old_ck_cnt);
  END IF;
  SELECT COUNT(*)
    INTO v_pk_cnt
    FROM all_constraints
   WHERE owner = c_owner
     AND table_name = c_table
     AND constraint_type = 'P'
     AND status = 'ENABLED'
     AND validated = 'VALIDATED';
  IF v_pk_cnt <> 1 THEN
    fail('主键缺失或状态异常，数量=' || v_pk_cnt);
  END IF;

  SELECT data_type, data_precision, data_scale, nullable, data_default
    INTO v_data_type, v_precision, v_scale, v_nullable, v_default
    FROM all_tab_cols
   WHERE owner = c_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name = 'BATCH_SIZE';
  IF NVL(v_data_type, '~') <> 'NUMBER' OR v_precision <> 10 OR v_scale <> 0 OR v_nullable <> 'N' THEN
    fail('BATCH_SIZE 基线定义不符: ' || v_data_type || '(' || v_precision || ',' || v_scale || ') nullable=' || v_nullable);
  END IF;
  IF norm_default(v_default) <> '200000' THEN
    fail('BATCH_SIZE 共享默认值基线不符: ' || NVL(v_default, '<NULL>'));
  END IF;

  snapshot_columns(c_owner, c_table, v_col_before, v_col_before_cnt);
  v_row_expr := build_row_expr(c_owner, c_table);
  snapshot_rows(c_owner, c_table, v_row_expr, v_row_before, v_row_before_cnt);
  IF v_row_before_cnt <> 2 THEN
    fail('开发库行数预检基线应为 2，实际=' || v_row_before_cnt);
  END IF;
  IF NOT v_row_before.EXISTS('LARGE_SCREEN_KAFKA_STATS')
     OR NOT v_row_before.EXISTS('LARGE_SCREEN_STATS') THEN
    fail('开发库预检任务代码基线不符');
  END IF;
  snapshot_constraints(c_owner, c_table, v_cons_before, v_cons_before_cnt);
  DBMS_OUTPUT.PUT_LINE('PRECHECK_OK visible_cols=' || v_visible_col_cnt ||
                       ' rows=' || v_row_before_cnt ||
                       ' constraints=' || v_cons_before_cnt ||
                       ' flush_col_present=' || v_col_any_cnt);

  -- 3) 状态判定与 DDL
  IF v_col_any_cnt = 1 THEN
    -- 已存在：必须完全符合才跳过，任何部分完成/异构/冲突均停止
    assert_new_column_complete;
    v_state := 'SKIP_ALREADY_COMPLIANT';
    DBMS_OUTPUT.PUT_LINE('STATE=' || v_state || '; 不覆盖已有合法值');
  ELSE
    SELECT COUNT(*)
      INTO v_ck_name_global_cnt
      FROM all_constraints
     WHERE UPPER(constraint_name) = c_ck;
    IF v_ck_name_global_cnt > 0 THEN
      fail('新列不存在但约束名已被占用: ' || c_ck);
    END IF;
    v_need_alter := TRUE;
    v_state := 'ADD_COLUMN';
    DBMS_OUTPUT.PUT_LINE('STATE=' || v_state);
    BEGIN
      EXECUTE IMMEDIATE
        'ALTER TABLE CDC.CDC_STATS_TASK_CONFIG ADD (' ||
        'FLUSH_INTERVAL_SECONDS NUMBER DEFAULT 60 NOT NULL ' ||
        'CONSTRAINT CK_CDC_STATS_CFG_FLUSH_INTERVAL ' ||
        'CHECK (FLUSH_INTERVAL_SECONDS BETWEEN 10 AND 3600 ' ||
        'AND FLUSH_INTERVAL_SECONDS = TRUNC(FLUSH_INTERVAL_SECONDS)) ' ||
        'ENABLE VALIDATE)';
      DBMS_OUTPUT.PUT_LINE('DDL_ADD_COLUMN_COMMITTED_IMPLICITLY');
    EXCEPTION
      WHEN OTHERS THEN
        fail('ADD 列失败（DDL 原子且隐式提交；按恢复文档核查，不自动重试）: ' || SQLERRM);
    END;
    BEGIN
      EXECUTE IMMEDIATE
        'COMMENT ON COLUMN CDC.CDC_STATS_TASK_CONFIG.FLUSH_INTERVAL_SECONDS IS ''' ||
        REPLACE(c_comment, '''', '''''') || '''';
      DBMS_OUTPUT.PUT_LINE('DDL_COMMENT_COMMITTED_IMPLICITLY');
    EXCEPTION
      WHEN OTHERS THEN
        fail('列已新增但注释失败，DDL 已隐式提交，当前为部分完成状态；按恢复文档人工处置: ' || SQLERRM);
    END;
  END IF;

  -- 4) 建后复核：列定义/约束/注释、原字段与原行不变、新列值合法
  assert_new_column_complete;

  snapshot_columns(c_owner, c_table, v_col_after, v_col_after_cnt);
  assert_cols_preserved(v_col_before, v_col_after);
  IF v_need_alter THEN
    IF v_col_after_cnt <> v_col_before_cnt + 1 THEN
      fail('新增列后列数异常: before=' || v_col_before_cnt || ', after=' || v_col_after_cnt);
    END IF;
  ELSE
    IF v_col_after_cnt <> v_col_before_cnt THEN
      fail('跳过路径列数变化: before=' || v_col_before_cnt || ', after=' || v_col_after_cnt);
    END IF;
  END IF;

  snapshot_rows(c_owner, c_table, v_row_expr, v_row_after, v_row_after_cnt);
  assert_rows_same(v_row_before, v_row_after);

  snapshot_constraints(c_owner, c_table, v_cons_after, v_cons_after_cnt);
  assert_constraints_preserved(v_cons_before, v_cons_after);
  v_k := v_cons_after.FIRST;
  WHILE v_k IS NOT NULL LOOP
    IF NOT v_cons_before.EXISTS(v_k) THEN
      v_extra_cnt := v_extra_cnt + 1;
      IF v_k = c_ck THEN
        v_has_new_ck := TRUE;
      ELSE
        v_gen_ok := 0;
        v_gen_total := 0;
        v_gen_member_ok := 0;
        v_gen_other_ok := 0;
        v_gen_cond := NULL;
        BEGIN
          SELECT COUNT(*)
            INTO v_gen_ok
            FROM all_constraints con
           WHERE con.owner = v_owner
             AND con.table_name = c_table
             AND con.constraint_name = v_k
             AND con.constraint_type = 'C'
             AND con.generated = 'GENERATED NAME'
             AND con.status = 'ENABLED'
             AND con.validated = 'VALIDATED';
          IF v_gen_ok = 1 THEN
            SELECT con.search_condition_vc
              INTO v_gen_cond
              FROM all_constraints con
             WHERE con.owner = v_owner
               AND con.table_name = c_table
               AND con.constraint_name = v_k;
            SELECT COUNT(*),
                   NVL(SUM(CASE WHEN cc.column_name = c_col THEN 1 ELSE 0 END), 0),
                   NVL(SUM(CASE WHEN cc.column_name <> c_col THEN 1 ELSE 0 END), 0)
              INTO v_gen_total, v_gen_member_ok, v_gen_other_ok
              FROM all_cons_columns cc
             WHERE cc.owner = v_owner
               AND cc.table_name = c_table
               AND cc.constraint_name = v_k;
          END IF;
        EXCEPTION
          WHEN NO_DATA_FOUND THEN
            v_gen_ok := 0;
        END;
        IF NOT (
          v_gen_ok = 1
          AND (
            (v_gen_total = 1 AND v_gen_member_ok = 1 AND v_gen_other_ok = 0)
            OR norm_cond(v_gen_cond) = UPPER(c_col) || 'ISNOTNULL'
          )
        ) THEN
          fail('出现非预期新增约束: ' || v_k);
        END IF;
      END IF;
    END IF;
    v_k := v_cons_after.NEXT(v_k);
  END LOOP;
  IF v_need_alter THEN
    IF NOT v_has_new_ck THEN
      fail('新增列后未发现目标命名约束');
    END IF;
  ELSE
    IF v_extra_cnt <> 0 THEN
      fail('跳过路径出现非预期约束变化，extra=' || v_extra_cnt);
    END IF;
  END IF;

  EXECUTE IMMEDIATE
    'SELECT COUNT(*) FROM CDC.CDC_STATS_TASK_CONFIG ' ||
    'WHERE FLUSH_INTERVAL_SECONDS IS NULL ' ||
    'OR FLUSH_INTERVAL_SECONDS NOT BETWEEN 10 AND 3600 ' ||
    'OR FLUSH_INTERVAL_SECONDS <> TRUNC(FLUSH_INTERVAL_SECONDS)'
    INTO v_bad_val_cnt;
  IF v_bad_val_cnt <> 0 THEN
    fail('新列存在非法值数量=' || v_bad_val_cnt);
  END IF;
  IF v_need_alter THEN
    EXECUTE IMMEDIATE
      'SELECT COUNT(*) FROM CDC.CDC_STATS_TASK_CONFIG WHERE FLUSH_INTERVAL_SECONDS <> 60'
      INTO v_not60_cnt;
    IF v_not60_cnt <> 0 THEN
      fail('新增列后存在非 60 初始值数量=' || v_not60_cnt);
    END IF;
  END IF;

  EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM CDC.CDC_STATS_TASK_CONFIG'
    INTO v_after_total_rows;
  EXECUTE IMMEDIATE
    'SELECT TO_CHAR(FLUSH_INTERVAL_SECONDS) FROM CDC.CDC_STATS_TASK_CONFIG ' ||
    'WHERE TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'''
    INTO v_after_kafka_row;

  DBMS_OUTPUT.PUT_LINE('POSTCHECK_OK state=' || v_state ||
                       ' rows=' || v_after_total_rows ||
                       ' visible_cols=' || v_col_after_cnt ||
                       ' constraints=' || v_cons_after_cnt ||
                       ' kafka_flush_interval=' || v_after_kafka_row);
END;
/

PROMPT === POST CHECK: FLUSH_INTERVAL_SECONDS COLUMN ===
SELECT column_name, data_type, data_precision, data_scale, nullable, data_default
  FROM all_tab_cols
 WHERE owner = 'CDC'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
   AND column_name = 'FLUSH_INTERVAL_SECONDS';

PROMPT === POST CHECK: COLUMN COMMENT ===
SELECT comments
  FROM all_col_comments
 WHERE owner = 'CDC'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
   AND column_name = 'FLUSH_INTERVAL_SECONDS';

PROMPT === POST CHECK: TARGET AND KEY CONSTRAINTS ===
SELECT constraint_name, constraint_type, status, validated, generated, search_condition_vc
  FROM all_constraints
 WHERE owner = 'CDC'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
   AND constraint_name IN ('CK_CDC_STATS_CFG_FLUSH_INTERVAL', 'CK_CDC_STATS_CFG_BATCH', 'CK_CDC_STATS_CFG_BATCHES')
 ORDER BY constraint_name;

PROMPT === POST CHECK: CONFIG ROWS (READ ONLY) ===
SELECT task_code, enabled, batch_size, schedule_interval_minutes,
       max_batches_per_run, max_run_duration_seconds, flush_interval_seconds
  FROM cdc.cdc_stats_task_config
 ORDER BY task_code;
