-- ============================================================================
-- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001
-- 文件：DEV-BATCH-CHECK.sql（开发库包 B）
-- 状态：PENDING_APPROVAL（仅审批材料；本文件不构成数据库执行授权）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com
--       实例 prod、DB_NAME=PROD、会话用户 CDC、Schema CDC
--       对象 CDC.CDC_STATS_TASK_CONFIG
-- 目的：仅调整 BATCH_SIZE 的任务区分范围约束：
--       LARGE_SCREEN_KAFKA_STATS 允许 1-1000000；
--       其他任务保持 1000-1000000。
--       新增 CK_CDC_STATS_CFG_BATCH_TASK 并启用/验证后，
--       才移除原 CK_CDC_STATS_CFG_BATCH，保证不存在无约束窗口。
-- 影响量：开发库预检 2 行；新增 1 个 CHECK、移除 1 个原 CHECK；
--         不修改任何行、不修改列定义/NOT NULL/默认值/原值。
-- 说明：BATCH_SIZE 为 NUMBER(10,0)，Oracle 在写入/比较前按标度舍入；
--       本 CHECK 只能约束已存储的整数值，不能识别原始小数输入。
--       若需改变列类型，属于待决事项，不在本脚本范围。
-- 结论：状态区分 未执行/双约束中间态/已完成/异常；异常即停止报告。
-- 风险：DDL 隐式提交；失败可能停留在双约束中间态（无无约束窗口）。
-- 恢复：详见 BACKUP-VERIFY-RECOVERY.md；恢复旧约束前必须检查
--       是否已出现小于 1000 的值，冲突即停止。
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
  c_target_task CONSTANT VARCHAR2(128) := 'LARGE_SCREEN_KAFKA_STATS';
  c_old_ck CONSTANT VARCHAR2(128) := 'CK_CDC_STATS_CFG_BATCH';
  c_new_ck CONSTANT VARCHAR2(128) := 'CK_CDC_STATS_CFG_BATCH_TASK';
  c_old_cond CONSTANT VARCHAR2(4000) := 'BATCH_SIZE BETWEEN 1000 AND 1000000';
  c_new_cond CONSTANT VARCHAR2(4000) :=
    'BATCH_SIZE >= CASE WHEN TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'' THEN 1 ELSE 1000 END AND BATCH_SIZE <= 1000000';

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

  v_owner VARCHAR2(128) := 'CDC';

  v_obj_any_c INTEGER;
  v_obj_table_c INTEGER;
  v_visible_col_cnt INTEGER;
  v_baseline_col_cnt INTEGER;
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
  v_bad_data_cnt INTEGER;
  v_other_check_cnt INTEGER;
  v_old_rows INTEGER;
  v_target_rows INTEGER;
  v_low_target_rows INTEGER;
  v_k VARCHAR2(4000);

  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[DEV-BATCH-CHECK] ' || p_msg);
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
             (SELECT LISTAGG(cc.column_name, ',') WITHIN GROUP (ORDER BY cc.column_name)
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
    IF v_actual_name <> p_name THEN
      fail('约束名大小写不一致: ' || v_actual_name);
    END IF;
    IF v_type <> 'C' THEN
      fail('约束不是 CHECK: ' || p_name);
    END IF;
    IF v_status <> 'ENABLED' THEN
      fail('约束未启用: ' || p_name || ' status=' || NVL(v_status, '<NULL>'));
    END IF;
    IF v_validated <> 'VALIDATED' THEN
      fail('约束未验证: ' || p_name || ' validated=' || NVL(v_validated, '<NULL>'));
    END IF;
    IF NVL(v_generated, '~') <> 'USER NAME' THEN
      fail('约束不是用户命名约束: ' || p_name || ' generated=' || NVL(v_generated, '<NULL>'));
    END IF;
    IF norm_cond(v_cond) <> norm_cond(p_expected_cond) THEN
      fail('约束条件不符合预期: ' || p_name || ' cond=' || NVL(v_cond, '<NULL>'));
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
      'SELECT COUNT(*) FROM CDC.CDC_STATS_TASK_CONFIG ' ||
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

BEGIN
  -- 1) 连接端点与身份核验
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

  -- 2) 对象与基线定义断言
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
    fail('原有 12 列基线不完整，匹配列数=' || v_baseline_col_cnt);
  END IF;
  IF v_visible_col_cnt NOT IN (12, 13) THEN
    fail('可见列数异常（应为 12 或包 A 完成后的 13）: ' || v_visible_col_cnt);
  END IF;

  SELECT data_type, nullable
    INTO v_task_code_type, v_task_code_null
    FROM all_tab_cols
   WHERE owner = c_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name = 'TASK_CODE';
  IF NVL(v_task_code_type, '~') NOT IN ('VARCHAR2', 'CHAR') OR v_task_code_null <> 'N' THEN
    fail('TASK_CODE 基线定义不符: ' || v_task_code_type || ' nullable=' || v_task_code_null);
  END IF;

  SELECT data_type, data_precision, data_scale, nullable, data_default
    INTO v_data_type, v_precision, v_scale, v_nullable, v_default
    FROM all_tab_cols
   WHERE owner = c_owner
     AND table_name = c_table
     AND hidden_column = 'NO'
     AND column_name = 'BATCH_SIZE';
  IF NVL(v_data_type, '~') <> 'NUMBER' OR v_precision <> 10 OR v_scale <> 0 OR v_nullable <> 'N' THEN
    fail('BATCH_SIZE 基线定义不符（应为 NUMBER(10,0) NOT NULL）: ' ||
         v_data_type || '(' || v_precision || ',' || v_scale || ') nullable=' || v_nullable);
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

  -- 3) 旧/新约束状态分类
  validate_named_check(c_old_ck, c_old_cond, 'BATCH_SIZE', v_old_state);
  validate_named_check(c_new_ck, c_new_cond, 'BATCH_SIZE,TASK_CODE', v_new_state);
  SELECT COUNT(*)
    INTO v_other_check_cnt
    FROM all_constraints con
    JOIN all_cons_columns cc
      ON cc.owner = con.owner
     AND cc.table_name = con.table_name
     AND cc.constraint_name = con.constraint_name
   WHERE con.owner = c_owner
     AND con.table_name = c_table
     AND con.constraint_type = 'C'
     AND con.generated = 'USER NAME'
     AND con.constraint_name NOT IN (c_old_ck, c_new_ck)
     AND cc.column_name = 'BATCH_SIZE';
  IF v_other_check_cnt > 0 THEN
    fail('BATCH_SIZE 存在其他用户 CHECK 约束冲突，数量=' || v_other_check_cnt);
  END IF;

  IF v_old_state = 'EXISTS_VALID' AND v_new_state = 'ABSENT' THEN
    v_final_state := 'INITIAL_UNEXECUTED';
  ELSIF v_old_state = 'EXISTS_VALID' AND v_new_state = 'EXISTS_VALID' THEN
    v_final_state := 'DUAL_CONSTRAINT_INTERMEDIATE';
  ELSIF v_old_state = 'ABSENT' AND v_new_state = 'EXISTS_VALID' THEN
    v_final_state := 'COMPLETED_NEW_ONLY';
  ELSE
    fail('约束状态异常: old=' || v_old_state || ', new=' || v_new_state);
  END IF;
  DBMS_OUTPUT.PUT_LINE('PRE_STATE=' || v_final_state ||
                       ' old=' || v_old_state || ' new=' || v_new_state ||
                       ' visible_cols=' || v_visible_col_cnt ||
                       ' rows=' || v_row_before_cnt ||
                       ' constraints=' || v_cons_before_cnt);

  -- 4) 数据校验（任何状态在执行/完成校验前均检查）
  assert_data_valid;
  EXECUTE IMMEDIATE
    'SELECT COUNT(*) FROM CDC.CDC_STATS_TASK_CONFIG WHERE TASK_CODE = ''LARGE_SCREEN_STATS'''
    INTO v_old_rows;
  EXECUTE IMMEDIATE
    'SELECT COUNT(*) FROM CDC.CDC_STATS_TASK_CONFIG WHERE TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'''
    INTO v_target_rows;
  EXECUTE IMMEDIATE
    'SELECT COUNT(*) FROM CDC.CDC_STATS_TASK_CONFIG ' ||
    'WHERE TASK_CODE = ''LARGE_SCREEN_KAFKA_STATS'' AND BATCH_SIZE < 1000'
    INTO v_low_target_rows;
  DBMS_OUTPUT.PUT_LINE('DATA_CHECK_OK rows_total=' || v_row_before_cnt ||
                       ' deprecated_task_rows=' || v_old_rows ||
                       ' target_task_rows=' || v_target_rows ||
                       ' target_batch_lt_1000=' || v_low_target_rows);

  -- 5) 按状态执行（始终保持至少一个已启用且已验证的 BATCH_SIZE 范围约束）
  IF v_final_state = 'INITIAL_UNEXECUTED' THEN
    BEGIN
      EXECUTE IMMEDIATE
        'ALTER TABLE CDC.CDC_STATS_TASK_CONFIG ' ||
        'ADD CONSTRAINT CK_CDC_STATS_CFG_BATCH_TASK CHECK (' || c_new_cond || ') ENABLE VALIDATE';
      DBMS_OUTPUT.PUT_LINE('DDL_ADD_NEW_CONSTRAINT_COMMITTED_IMPLICITLY');
    EXCEPTION
      WHEN OTHERS THEN
        fail('新增约束失败（DDL 原子且隐式提交；原约束仍在，按恢复文档核查）: ' || SQLERRM);
    END;
    validate_named_check(c_old_ck, c_old_cond, 'BATCH_SIZE', v_old_state);
    validate_named_check(c_new_ck, c_new_cond, 'BATCH_SIZE,TASK_CODE', v_new_state);
    IF v_old_state <> 'EXISTS_VALID' OR v_new_state <> 'EXISTS_VALID' THEN
      fail('新增后约束状态异常: old=' || v_old_state || ', new=' || v_new_state);
    END IF;
    assert_data_valid;
    snapshot_columns(c_owner, c_table, v_col_after, v_col_after_cnt);
    assert_cols_identical(v_col_before, v_col_after);
    snapshot_rows(c_owner, c_table, v_row_expr, v_row_after, v_row_after_cnt);
    assert_rows_same(v_row_before, v_row_after);
    snapshot_constraints(c_owner, c_table, v_cons_after, v_cons_after_cnt);
    assert_other_constraints_same(v_cons_before, v_cons_after);
    DBMS_OUTPUT.PUT_LINE('NEW_CONSTRAINT_VERIFIED dual_state_before_drop=YES');
    BEGIN
      EXECUTE IMMEDIATE
        'ALTER TABLE CDC.CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH';
      DBMS_OUTPUT.PUT_LINE('DDL_DROP_OLD_CONSTRAINT_COMMITTED_IMPLICITLY');
    EXCEPTION
      WHEN OTHERS THEN
        fail('删除原约束失败；当前为双约束中间态且无无约束窗口，按恢复文档处置: ' || SQLERRM);
    END;
  ELSIF v_final_state = 'DUAL_CONSTRAINT_INTERMEDIATE' THEN
    DBMS_OUTPUT.PUT_LINE('RESUME_FROM_DUAL: 新约束已启用并验证，继续移除原约束');
    BEGIN
      EXECUTE IMMEDIATE
        'ALTER TABLE CDC.CDC_STATS_TASK_CONFIG DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH';
      DBMS_OUTPUT.PUT_LINE('DDL_DROP_OLD_CONSTRAINT_COMMITTED_IMPLICITLY');
    EXCEPTION
      WHEN OTHERS THEN
        fail('删除原约束失败；当前仍为双约束中间态且无无约束窗口，按恢复文档处置: ' || SQLERRM);
    END;
  ELSE
    DBMS_OUTPUT.PUT_LINE('SKIP_ALREADY_COMPLETED: 新约束存在且有效，原约束不存在');
  END IF;

  -- 6) 最终状态与不变量复核
  validate_named_check(c_old_ck, c_old_cond, 'BATCH_SIZE', v_old_state);
  validate_named_check(c_new_ck, c_new_cond, 'BATCH_SIZE,TASK_CODE', v_new_state);
  IF v_old_state <> 'ABSENT' OR v_new_state <> 'EXISTS_VALID' THEN
    fail('最终约束状态异常: old=' || v_old_state || ', new=' || v_new_state);
  END IF;
  assert_data_valid;
  snapshot_columns(c_owner, c_table, v_col_after, v_col_after_cnt);
  assert_cols_identical(v_col_before, v_col_after);
  snapshot_rows(c_owner, c_table, v_row_expr, v_row_after, v_row_after_cnt);
  assert_rows_same(v_row_before, v_row_after);
  snapshot_constraints(c_owner, c_table, v_cons_after, v_cons_after_cnt);
  assert_other_constraints_same(v_cons_before, v_cons_after);
  DBMS_OUTPUT.PUT_LINE('FINAL_STATE=COMPLETED_NEW_ONLY old=' || v_old_state ||
                       ' new=' || v_new_state ||
                       ' rows=' || v_row_after_cnt ||
                       ' visible_cols=' || v_col_after_cnt ||
                       ' constraints=' || v_cons_after_cnt);
END;
/

PROMPT === POST CHECK: BATCH CONSTRAINTS ===
SELECT constraint_name, constraint_type, status, validated, generated, search_condition_vc
  FROM all_constraints
 WHERE owner = 'CDC'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
   AND constraint_name IN ('CK_CDC_STATS_CFG_BATCH', 'CK_CDC_STATS_CFG_BATCH_TASK', 'CK_CDC_STATS_CFG_BATCHES')
 ORDER BY constraint_name;

PROMPT === POST CHECK: BATCH_SIZE COLUMN METADATA ===
SELECT column_name, data_type, data_precision, data_scale, nullable, data_default
  FROM all_tab_cols
 WHERE owner = 'CDC'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
   AND column_name = 'BATCH_SIZE';

PROMPT === POST CHECK: CONFIG ROWS (READ ONLY) ===
SELECT task_code, enabled, batch_size
  FROM cdc.cdc_stats_task_config
 ORDER BY task_code;
