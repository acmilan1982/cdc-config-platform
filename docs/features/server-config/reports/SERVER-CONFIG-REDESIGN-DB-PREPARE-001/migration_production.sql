-- ============================================================================
-- 任务：SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1（基于 -001 修订的生产模板）
-- 文件：migration_production.sql（生产环境人工审阅模板，仅生成未执行）
-- 状态：模板 / 待人工审阅；未接入生产库；本文件不构成任何执行授权。
-- 目标：按目标环境实际身份和现场映射执行，不硬编码开发库 ID_SERVER_CONFIG。
--       目标对象为当前会话 Schema 下的 CDC_SERVER_CONFIG、CDC_SERVER，
--       以及拟新建的 CDC_SERVER_CONFIG_CATEGORY（要求当前会话 Schema 与
--       EXPECTED_SCHEMA 一致）。不包含连接命令、密码或任何开发库凭据。
-- 参数：执行前人工输入 EXPECTED_USER、EXPECTED_SCHEMA、EXPECTED_DB_NAME、
--       EXPECTED_SERVICE_NAME、EXPECTED_INSTANCE_NAME、EXPECTED_CON_NAME；
--       以及 EXPECTED_DESC_SHA_001～008（逻辑项 001～008 旧 CONFIG_DESC
--       的 SHA-256，须由生产现场基于独立镜像逐行计算后输入；任一缺失、
--       空白或非 64 位十六进制即失败，禁止预置开发库摘要或原文）。
--       身份任一为空或与现场不符即失败。中心端 SERVER_ID 从唯一
--       CDC_SERVER 行读取，不预设 Server001。八个配置项按实际 CONFIG_KEY
--       唯一匹配，不预设开发库主键值。
-- 范围：新建分类表、为 CDC_SERVER_CONFIG 增加五列、补新表/新列中文注释；
--       单事务初始化五类及八项展示元数据（含 CONFIG_DESC 内容调整）。
-- 禁止：不修改 CONFIG_VALUE、CONFIG_KEY、IS_EDITABLE、SERVER_ID 或
--       ID_SERVER_CONFIG；不自动将生产 003 改为 500；不套用开发库备份或
--       开发数据；不删表删列；不建选项表、物理外键、JSON 检查约束或额外
--       业务索引；不得在未完成生产备份、漂移复核和审批前执行。
-- 前置：生产环境须另行完成任务授权的受限备份，并在停写窗口重新比对镜像
--       无漂移；003 存量值须为 100～500 合法十进制整数，008 实际键须为
--       realtime-batch-enabled-database-types 且值合法；旧键
--       realtime-insert-batch-enabled-database-types 不得存在。本模板不
--       预置任何环境的旧 CONFIG_DESC 原文或摘要；旧说明漂移以生产现场
--       输入的逐行摘要比对为准，缺失或不符即停。003/008 兼容性在 STEP 0
--       与 STEP 4 事务内复查；生产恢复方案尚未核实，外部 sync-server
--       兼容性尚未核实，均须另行人工确认与审批。SQL*Plus 出错即停、
--       未提交 DML 回滚；DDL 隐式提交，部分完成时停止；SET EXITCOMMIT OFF
--       防止正常退出顺带提交，成功标识仅在后置核对通过后输出。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 100
SET TRIMSPOOL ON
SET AUTOCOMMIT OFF
SET EXITCOMMIT OFF
WHENEVER OSERROR EXIT 2 ROLLBACK
WHENEVER SQLERROR EXIT 3 ROLLBACK

SET DEFINE ON
ACCEPT EXPECTED_USER CHAR DEFAULT ' ' PROMPT '目标环境会话 USER（精确）：'
ACCEPT EXPECTED_SCHEMA CHAR DEFAULT ' ' PROMPT '目标环境当前 Schema（精确）：'
ACCEPT EXPECTED_DB_NAME CHAR DEFAULT ' ' PROMPT '目标环境 DB_NAME（精确）：'
ACCEPT EXPECTED_SERVICE_NAME CHAR DEFAULT ' ' PROMPT '目标环境 SERVICE_NAME（精确）：'
ACCEPT EXPECTED_INSTANCE_NAME CHAR DEFAULT ' ' PROMPT '目标环境 INSTANCE_NAME（精确）：'
ACCEPT EXPECTED_CON_NAME CHAR DEFAULT ' ' PROMPT '目标环境 CON_NAME（精确）：'
ACCEPT EXPECTED_DESC_SHA_001 CHAR DEFAULT ' ' PROMPT '独立镜像 001 server-log-topic-name 旧 CONFIG_DESC SHA-256（64 hex）：'
ACCEPT EXPECTED_DESC_SHA_002 CHAR DEFAULT ' ' PROMPT '独立镜像 002 monitor-metric-topic-name 旧 CONFIG_DESC SHA-256（64 hex）：'
ACCEPT EXPECTED_DESC_SHA_003 CHAR DEFAULT ' ' PROMPT '独立镜像 003 snapshotBatchSize 旧 CONFIG_DESC SHA-256（64 hex）：'
ACCEPT EXPECTED_DESC_SHA_004 CHAR DEFAULT ' ' PROMPT '独立镜像 004 raw-message-storage-strategy 旧 CONFIG_DESC SHA-256（64 hex）：'
ACCEPT EXPECTED_DESC_SHA_005 CHAR DEFAULT ' ' PROMPT '独立镜像 005 tableRowDeleteStrategy 旧 CONFIG_DESC SHA-256（64 hex）：'
ACCEPT EXPECTED_DESC_SHA_006 CHAR DEFAULT ' ' PROMPT '独立镜像 006 auto-create-table 旧 CONFIG_DESC SHA-256（64 hex）：'
ACCEPT EXPECTED_DESC_SHA_007 CHAR DEFAULT ' ' PROMPT '独立镜像 007 auto-expand-column-length 旧 CONFIG_DESC SHA-256（64 hex）：'
ACCEPT EXPECTED_DESC_SHA_008 CHAR DEFAULT ' ' PROMPT '独立镜像 008 realtime-batch-enabled-database-types 旧 CONFIG_DESC SHA-256（64 hex）：'

VARIABLE P_EXP_USER VARCHAR2(128)
VARIABLE P_EXP_SCHEMA VARCHAR2(128)
VARIABLE P_EXP_DB_NAME VARCHAR2(128)
VARIABLE P_EXP_SERVICE_NAME VARCHAR2(128)
VARIABLE P_EXP_INSTANCE_NAME VARCHAR2(128)
VARIABLE P_EXP_CON_NAME VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_001 VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_002 VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_003 VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_004 VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_005 VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_006 VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_007 VARCHAR2(128)
VARIABLE P_EXPECTED_DESC_SHA_008 VARCHAR2(128)
BEGIN
  :P_EXP_USER := '&EXPECTED_USER';
  :P_EXP_SCHEMA := '&EXPECTED_SCHEMA';
  :P_EXP_DB_NAME := '&EXPECTED_DB_NAME';
  :P_EXP_SERVICE_NAME := '&EXPECTED_SERVICE_NAME';
  :P_EXP_INSTANCE_NAME := '&EXPECTED_INSTANCE_NAME';
  :P_EXP_CON_NAME := '&EXPECTED_CON_NAME';
  :P_EXPECTED_DESC_SHA_001 := '&EXPECTED_DESC_SHA_001';
  :P_EXPECTED_DESC_SHA_002 := '&EXPECTED_DESC_SHA_002';
  :P_EXPECTED_DESC_SHA_003 := '&EXPECTED_DESC_SHA_003';
  :P_EXPECTED_DESC_SHA_004 := '&EXPECTED_DESC_SHA_004';
  :P_EXPECTED_DESC_SHA_005 := '&EXPECTED_DESC_SHA_005';
  :P_EXPECTED_DESC_SHA_006 := '&EXPECTED_DESC_SHA_006';
  :P_EXPECTED_DESC_SHA_007 := '&EXPECTED_DESC_SHA_007';
  :P_EXPECTED_DESC_SHA_008 := '&EXPECTED_DESC_SHA_008';
END;
/
SET DEFINE OFF

PROMPT ============================================================
PROMPT STEP 0 - READ-ONLY PRECHECK (NO OBJECT CREATED, NO DML)
PROMPT ============================================================
DECLARE
  c_table CONSTANT VARCHAR2(128) := 'CDC_SERVER_CONFIG';
  c_server_tab CONSTANT VARCHAR2(128) := 'CDC_SERVER';
  v_exp_user VARCHAR2(128);
  v_exp_schema VARCHAR2(128);
  v_exp_db VARCHAR2(128);
  v_exp_service VARCHAR2(128);
  v_exp_instance VARCHAR2(128);
  v_exp_con VARCHAR2(128);
  v_owner VARCHAR2(128);
  v_server VARCHAR2(128);
  v_cnt INTEGER;
  v_def VARCHAR2(4000);
  v_val VARCHAR2(4000);
  v_reason_003 VARCHAR2(64);
  v_reason_008 VARCHAR2(64);
  v_sha_001 VARCHAR2(128);
  v_sha_002 VARCHAR2(128);
  v_sha_003 VARCHAR2(128);
  v_sha_004 VARCHAR2(128);
  v_sha_005 VARCHAR2(128);
  v_sha_006 VARCHAR2(128);
  v_sha_007 VARCHAR2(128);
  v_sha_008 VARCHAR2(128);

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20101, '[SC-REDESIGN-PROD-PRE] ' || p_msg);
  END;

  FUNCTION expect_sha(p_label IN VARCHAR2, p_sha IN VARCHAR2) RETURN VARCHAR2 IS
    v_sha VARCHAR2(128);
  BEGIN
    v_sha := UPPER(TRIM(p_sha));
    IF v_sha IS NULL OR NOT REGEXP_LIKE(v_sha, '^[0-9A-F]{64}$') THEN
      fail('缺少或格式无效的独立镜像 CONFIG_DESC SHA-256: ' || p_label);
    END IF;
    RETURN v_sha;
  END;

  FUNCTION trim_ws(p_txt IN VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_txt IS NULL THEN
      RETURN NULL;
    END IF;
    RETURN REGEXP_REPLACE(p_txt, '^[[:space:]]+|[[:space:]]+$', '');
  END;

  FUNCTION check_003(p_val IN VARCHAR2) RETURN VARCHAR2 IS
    v_t VARCHAR2(4000);
    v_sig VARCHAR2(4000);
  BEGIN
    IF p_val IS NULL THEN
      RETURN 'NULL_OR_BLANK';
    END IF;
    v_t := trim_ws(p_val);
    IF v_t IS NULL OR v_t = '' THEN
      RETURN 'NULL_OR_BLANK';
    END IF;
    IF NOT REGEXP_LIKE(v_t, '^[0-9]+$') THEN
      RETURN 'FORMAT_ERROR';
    END IF;
    v_sig := LTRIM(v_t, '0');
    IF v_sig IS NULL OR v_sig = '' THEN
      v_sig := '0';
    END IF;
    IF LENGTH(v_sig) <> 3 THEN
      RETURN 'OUT_OF_RANGE';
    END IF;
    IF v_sig < '100' OR v_sig > '500' THEN
      RETURN 'OUT_OF_RANGE';
    END IF;
    IF p_val <> v_t OR v_t <> v_sig THEN
      RETURN 'VALID_NORMALIZABLE';
    END IF;
    RETURN 'VALID_CANONICAL';
  END;

  FUNCTION check_008(p_val IN VARCHAR2) RETURN VARCHAR2 IS
    v_len INTEGER;
    v_pos INTEGER := 1;
    v_next INTEGER;
    v_tok VARCHAR2(4000);
    v_norm VARCHAR2(4000);
    v_has_doris BOOLEAN := FALSE;
    v_has_oracle BOOLEAN := FALSE;
    v_has_mysql BOOLEAN := FALSE;
    v_canon VARCHAR2(4000);
  BEGIN
    IF p_val IS NULL OR TRIM(p_val) IS NULL THEN
      RETURN 'NULL_OR_BLANK';
    END IF;
    v_len := LENGTH(p_val);
    LOOP
      v_next := INSTR(p_val, ',', v_pos);
      IF v_next = 0 THEN
        v_tok := SUBSTR(p_val, v_pos);
      ELSE
        v_tok := SUBSTR(p_val, v_pos, v_next - v_pos);
      END IF;
      v_norm := LOWER(TRIM(v_tok));
      IF v_norm IS NULL OR v_norm = '' THEN
        RETURN 'INVALID_EMPTY_TOKEN';
      END IF;
      IF v_norm NOT IN ('doris', 'oracle', 'mysql') THEN
        RETURN 'INVALID_UNKNOWN_TYPE';
      END IF;
      IF v_norm = 'doris' THEN
        v_has_doris := TRUE;
      ELSIF v_norm = 'oracle' THEN
        v_has_oracle := TRUE;
      ELSE
        v_has_mysql := TRUE;
      END IF;
      IF v_next = 0 THEN
        EXIT;
      END IF;
      v_pos := v_next + 1;
    END LOOP;
    v_canon := RTRIM(
      CASE WHEN v_has_doris THEN 'doris,' ELSE '' END ||
      CASE WHEN v_has_oracle THEN 'oracle,' ELSE '' END ||
      CASE WHEN v_has_mysql THEN 'mysql,' ELSE '' END,
      ','
    );
    IF p_val = v_canon THEN
      RETURN 'VALID_CANONICAL';
    ELSE
      RETURN 'VALID_NORMALIZABLE';
    END IF;
  END;

  PROCEDURE expect_col(
    p_owner IN VARCHAR2,
    p_table IN VARCHAR2,
    p_name IN VARCHAR2,
    p_type IN VARCHAR2,
    p_len IN NUMBER,
    p_char_used IN VARCHAR2,
    p_nullable IN VARCHAR2
  ) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO v_cnt
      FROM ALL_TAB_COLS
     WHERE OWNER = p_owner
       AND TABLE_NAME = p_table
       AND COLUMN_NAME = p_name
       AND HIDDEN_COLUMN = 'NO'
       AND DATA_TYPE = p_type
       AND DATA_LENGTH = p_len
       AND CHAR_LENGTH = p_len
       AND CHAR_USED = p_char_used
       AND NULLABLE = p_nullable;
    IF v_cnt <> 1 THEN
      fail('列定义与基线不符: ' || p_table || '.' || p_name);
    END IF;
  END;

  PROCEDURE expect_comment(
    p_owner IN VARCHAR2,
    p_col IN VARCHAR2,
    p_text IN VARCHAR2
  ) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO v_cnt
      FROM ALL_COL_COMMENTS
     WHERE OWNER = p_owner
       AND TABLE_NAME = c_table
       AND COLUMN_NAME = p_col
       AND COMMENTS = p_text;
    IF v_cnt <> 1 THEN
      fail('旧列注释与基线不符: ' || p_col);
    END IF;
  END;

  PROCEDURE check_key_baseline(
    p_key IN VARCHAR2,
    p_edit IN VARCHAR2,
    p_desc_sha IN VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_bad INTEGER;
    v_sha_mismatch INTEGER;
  BEGIN
    SELECT COUNT(*),
           NVL(SUM(CASE WHEN CONFIG_DESC IS NULL OR TRIM(CONFIG_DESC) IS NULL THEN 1 ELSE 0 END), 0),
           NVL(SUM(CASE WHEN CONFIG_DESC IS NOT NULL AND TRIM(CONFIG_DESC) IS NOT NULL
                          AND RAWTOHEX(STANDARD_HASH(CONFIG_DESC, 'SHA256')) = p_desc_sha
                        THEN 1 ELSE 0 END), 0)
      INTO v_cnt, v_bad, v_sha_mismatch
      FROM CDC_SERVER_CONFIG
     WHERE CONFIG_KEY = p_key;
    IF v_cnt <> 1 THEN
      fail('配置键映射不唯一或缺失: ' || p_key);
    END IF;
    IF v_bad <> 0 THEN
      fail('目标行 CONFIG_DESC 为空或空白: ' || p_key);
    END IF;
    IF v_sha_mismatch <> 1 THEN
      fail('目标行 CONFIG_DESC 与独立镜像预期摘要不符: ' || p_key);
    END IF;
    SELECT COUNT(*) INTO v_cnt
      FROM CDC_SERVER_CONFIG
     WHERE CONFIG_KEY = p_key
       AND SERVER_ID = v_server
       AND IS_EDITABLE = p_edit;
    IF v_cnt <> 1 THEN
      fail('配置项归属或编辑标志与基线不符: ' || p_key);
    END IF;
  END;

BEGIN
  v_exp_user := TRIM(:P_EXP_USER);
  v_exp_schema := TRIM(:P_EXP_SCHEMA);
  v_exp_db := TRIM(:P_EXP_DB_NAME);
  v_exp_service := TRIM(:P_EXP_SERVICE_NAME);
  v_exp_instance := TRIM(:P_EXP_INSTANCE_NAME);
  v_exp_con := TRIM(:P_EXP_CON_NAME);
  IF v_exp_user IS NULL OR v_exp_schema IS NULL OR v_exp_db IS NULL
     OR v_exp_service IS NULL OR v_exp_instance IS NULL OR v_exp_con IS NULL THEN
    fail('身份参数缺失或为空白，停止');
  END IF;
  IF USER <> v_exp_user THEN
    fail('会话 USER 与 EXPECTED_USER 不符');
  END IF;
  IF SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> v_exp_schema THEN
    fail('当前 Schema 与 EXPECTED_SCHEMA 不符');
  END IF;
  IF SYS_CONTEXT('USERENV', 'DB_NAME') <> v_exp_db THEN
    fail('DB_NAME 与 EXPECTED_DB_NAME 不符');
  END IF;
  IF SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> v_exp_service THEN
    fail('SERVICE_NAME 与 EXPECTED_SERVICE_NAME 不符');
  END IF;
  IF SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> v_exp_instance THEN
    fail('INSTANCE_NAME 与 EXPECTED_INSTANCE_NAME 不符');
  END IF;
  IF SYS_CONTEXT('USERENV', 'CON_NAME') <> v_exp_con THEN
    fail('CON_NAME 与 EXPECTED_CON_NAME 不符');
  END IF;
  v_sha_001 := expect_sha('001 server-log-topic-name', :P_EXPECTED_DESC_SHA_001);
  v_sha_002 := expect_sha('002 monitor-metric-topic-name', :P_EXPECTED_DESC_SHA_002);
  v_sha_003 := expect_sha('003 snapshotBatchSize', :P_EXPECTED_DESC_SHA_003);
  v_sha_004 := expect_sha('004 raw-message-storage-strategy', :P_EXPECTED_DESC_SHA_004);
  v_sha_005 := expect_sha('005 tableRowDeleteStrategy', :P_EXPECTED_DESC_SHA_005);
  v_sha_006 := expect_sha('006 auto-create-table', :P_EXPECTED_DESC_SHA_006);
  v_sha_007 := expect_sha('007 auto-expand-column-length', :P_EXPECTED_DESC_SHA_007);
  v_sha_008 := expect_sha('008 realtime-batch-enabled-database-types', :P_EXPECTED_DESC_SHA_008);
  v_owner := v_exp_schema;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES
   WHERE OWNER = v_owner AND TABLE_NAME = c_server_tab;
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER 表缺失或归属不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES
   WHERE OWNER = v_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER_CONFIG 表缺失或归属不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_OBJECTS
   WHERE OWNER = v_owner AND OBJECT_NAME = 'CDC_SERVER_CONFIG_CATEGORY';
  IF v_cnt <> 0 THEN
    fail('CDC_SERVER_CONFIG_CATEGORY 同名对象已存在，停止，不盲目套用');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = v_owner
     AND TABLE_NAME = c_table
     AND HIDDEN_COLUMN = 'NO'
     AND COLUMN_NAME IN ('CATEGORY_ID', 'CONFIG_NAME', 'SORT_NO', 'CONTROL_TYPE', 'CONTROL_CONFIG');
  IF v_cnt <> 0 THEN
    fail('五个目标列已有部分或全部存在，停止，不盲目套用');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = v_owner AND TABLE_NAME = c_table AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('旧列数量与基线不符');
  END IF;
  expect_col(v_owner, c_table, 'ID_SERVER_CONFIG', 'VARCHAR2', 32, 'B', 'N');
  expect_col(v_owner, c_table, 'SERVER_ID', 'VARCHAR2', 32, 'B', 'Y');
  expect_col(v_owner, c_table, 'CONFIG_DESC', 'VARCHAR2', 1024, 'B', 'Y');
  expect_col(v_owner, c_table, 'CONFIG_KEY', 'VARCHAR2', 64, 'B', 'Y');
  expect_col(v_owner, c_table, 'CONFIG_VALUE', 'VARCHAR2', 64, 'B', 'Y');
  expect_col(v_owner, c_table, 'IS_EDITABLE', 'CHAR', 1, 'B', 'Y');

  FOR r IN (
    SELECT COLUMN_NAME, DATA_DEFAULT
      FROM ALL_TAB_COLS
     WHERE OWNER = v_owner AND TABLE_NAME = c_table AND HIDDEN_COLUMN = 'NO'
  ) LOOP
    v_def := r.DATA_DEFAULT;
    IF r.COLUMN_NAME = 'IS_EDITABLE' THEN
      -- 开发库字典只读核实：DATA_DEFAULT 实际为无引号单字符 1；这里精确匹配，
      -- 不剥离引号、不忽略换行、不无条件放宽；若目标字典表示不同则停止复核。
      IF v_def IS NULL OR v_def <> '1' THEN
        fail('IS_EDITABLE 默认值与基线不符');
      END IF;
    ELSE
      IF v_def IS NOT NULL THEN
        fail('旧列存在非预期默认值');
      END IF;
    END IF;
  END LOOP;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COMMENTS
   WHERE OWNER = v_owner AND TABLE_NAME = c_table AND COMMENTS IS NOT NULL;
  IF v_cnt <> 0 THEN
    fail('CDC_SERVER_CONFIG 表注释与基线不符');
  END IF;
  expect_comment(v_owner, 'ID_SERVER_CONFIG', '记录id');
  expect_comment(v_owner, 'SERVER_ID', '服务端id');
  expect_comment(v_owner, 'CONFIG_DESC', '配置项描述');
  expect_comment(v_owner, 'CONFIG_KEY', '配置项key');
  expect_comment(v_owner, 'CONFIG_VALUE', '配置项value');
  expect_comment(v_owner, 'IS_EDITABLE', '当前配置项是否可编辑');

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = v_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 2 THEN
    fail('旧约束数量与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS c
    JOIN ALL_CONS_COLUMNS cc
      ON cc.OWNER = c.OWNER
     AND cc.TABLE_NAME = c.TABLE_NAME
     AND cc.CONSTRAINT_NAME = c.CONSTRAINT_NAME
   WHERE c.OWNER = v_owner AND c.TABLE_NAME = c_table
     AND c.CONSTRAINT_TYPE = 'P' AND c.STATUS = 'ENABLED' AND c.VALIDATED = 'VALIDATED'
     AND cc.COLUMN_NAME = 'ID_SERVER_CONFIG' AND cc.POSITION = 1;
  IF v_cnt <> 1 THEN
    fail('主键与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = v_owner AND TABLE_NAME = c_table
     AND CONSTRAINT_TYPE = 'C' AND GENERATED = 'GENERATED NAME'
     AND STATUS = 'ENABLED' AND VALIDATED = 'VALIDATED'
     AND SEARCH_CONDITION_VC = '"ID_SERVER_CONFIG" IS NOT NULL';
  IF v_cnt <> 1 THEN
    fail('NOT NULL 检查约束与基线不符');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES
   WHERE OWNER = v_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 1 THEN
    fail('旧索引数量与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES i
    JOIN ALL_IND_COLUMNS ic
      ON ic.INDEX_OWNER = i.OWNER
     AND ic.TABLE_NAME = i.TABLE_NAME
     AND ic.INDEX_NAME = i.INDEX_NAME
   WHERE i.OWNER = v_owner AND i.TABLE_NAME = c_table
     AND i.UNIQUENESS = 'UNIQUE' AND i.STATUS = 'VALID'
     AND ic.COLUMN_NAME = 'ID_SERVER_CONFIG' AND ic.COLUMN_POSITION = 1;
  IF v_cnt <> 1 THEN
    fail('主键索引与基线不符');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TRIGGERS
   WHERE OWNER = v_owner AND TABLE_NAME IN (c_server_tab, c_table);
  IF v_cnt <> 0 THEN
    fail('目标表存在触发器，停止核实');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_DEPENDENCIES
   WHERE REFERENCED_OWNER = v_owner AND REFERENCED_NAME IN (c_server_tab, c_table);
  IF v_cnt <> 0 THEN
    fail('目标表存在数据库依赖对象，停止核实');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER;
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER 不是唯一中心端');
  END IF;
  SELECT MAX(SERVER_ID) INTO v_server FROM CDC_SERVER;
  IF v_server IS NULL OR TRIM(v_server) IS NULL THEN
    fail('中心端 SERVER_ID 为空或空白');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('CDC_SERVER_CONFIG 总行数不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID IS NULL OR TRIM(SERVER_ID) IS NULL OR SERVER_ID <> v_server;
  IF v_cnt <> 0 THEN
    fail('存在非中心端归属或空归属记录');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'realtime-insert-batch-enabled-database-types';
  IF v_cnt <> 0 THEN
    fail('存在旧 008 键，环境映射与基线不符，停止');
  END IF;

  check_key_baseline('server-log-topic-name', '0', v_sha_001);
  check_key_baseline('monitor-metric-topic-name', '0', v_sha_002);
  check_key_baseline('snapshotBatchSize', '1', v_sha_003);
  check_key_baseline('raw-message-storage-strategy', '1', v_sha_004);
  check_key_baseline('tableRowDeleteStrategy', '1', v_sha_005);
  check_key_baseline('auto-create-table', '1', v_sha_006);
  check_key_baseline('auto-expand-column-length', '1', v_sha_007);
  check_key_baseline('realtime-batch-enabled-database-types', '1', v_sha_008);

  SELECT COUNT(*), MAX(CONFIG_VALUE)
    INTO v_cnt, v_val
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'snapshotBatchSize';
  IF v_cnt <> 1 THEN
    fail('snapshotBatchSize 记录不是唯一匹配');
  END IF;
  v_reason_003 := check_003(v_val);
  IF v_reason_003 NOT IN ('VALID_CANONICAL', 'VALID_NORMALIZABLE') THEN
    fail('snapshotBatchSize 存量值不兼容: ' || v_reason_003);
  END IF;

  SELECT COUNT(*), MAX(CONFIG_VALUE)
    INTO v_cnt, v_val
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'realtime-batch-enabled-database-types';
  IF v_cnt <> 1 THEN
    fail('008 实际 Key 记录不是唯一匹配');
  END IF;
  v_reason_008 := check_008(v_val);
  IF v_reason_008 NOT IN ('VALID_CANONICAL', 'VALID_NORMALIZABLE') THEN
    fail('008 存量值不兼容: ' || v_reason_008);
  END IF;

  DBMS_OUTPUT.PUT_LINE('STEP0_PRECHECK_OK: server_rows=1, config_rows=8, 003=' || v_reason_003 || ', 008=' || v_reason_008);
END;
/

PROMPT ============================================================
PROMPT STEP 1 - CREATE CDC_SERVER_CONFIG_CATEGORY (DDL)
PROMPT ============================================================
CREATE TABLE CDC_SERVER_CONFIG_CATEGORY (
  CATEGORY_ID   VARCHAR2(32 BYTE)  NOT NULL,
  CATEGORY_NAME VARCHAR2(128 BYTE) NOT NULL,
  SORT_NO       NUMBER(5)          NOT NULL,
  CONSTRAINT PK_CDC_SERVER_CONFIG_CATEGORY PRIMARY KEY (CATEGORY_ID)
);

DECLARE
  c_owner VARCHAR2(128) := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');
  v_cnt INTEGER;
  v_def VARCHAR2(4000);
  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20102, '[SC-REDESIGN-PROD-S1] ' || p_msg);
  END;
  PROCEDURE expect_col(
    p_name IN VARCHAR2,
    p_type IN VARCHAR2,
    p_len IN NUMBER,
    p_char_used IN VARCHAR2,
    p_nullable IN VARCHAR2,
    p_precision IN NUMBER DEFAULT NULL,
    p_scale IN NUMBER DEFAULT NULL
  ) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO v_cnt
      FROM ALL_TAB_COLS
     WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
       AND COLUMN_NAME = p_name AND HIDDEN_COLUMN = 'NO'
       AND DATA_TYPE = p_type AND NULLABLE = p_nullable
       AND (p_len IS NULL OR (DATA_LENGTH = p_len AND CHAR_LENGTH = p_len AND CHAR_USED = p_char_used))
       AND (p_precision IS NULL OR DATA_PRECISION = p_precision)
       AND (p_scale IS NULL OR DATA_SCALE = p_scale);
    IF v_cnt <> 1 THEN
      fail('新表列定义不符: ' || p_name);
    END IF;
  END;
BEGIN
  IF :P_EXP_USER IS NULL OR TRIM(:P_EXP_USER) IS NULL
     OR USER <> TRIM(:P_EXP_USER)
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> TRIM(:P_EXP_SCHEMA)
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> TRIM(:P_EXP_DB_NAME)
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> TRIM(:P_EXP_SERVICE_NAME)
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> TRIM(:P_EXP_INSTANCE_NAME)
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> TRIM(:P_EXP_CON_NAME) THEN
    fail('执行身份核验失败');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY';
  IF v_cnt <> 1 THEN
    fail('新表未按预期创建');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY' AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 3 THEN
    fail('新表列数量不是 3');
  END IF;
  expect_col('CATEGORY_ID', 'VARCHAR2', 32, 'B', 'N');
  expect_col('CATEGORY_NAME', 'VARCHAR2', 128, 'B', 'N');
  expect_col('SORT_NO', 'NUMBER', NULL, NULL, 'N', 5, 0);

  FOR r IN (
    SELECT COLUMN_NAME, DATA_DEFAULT
      FROM ALL_TAB_COLS
     WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
       AND HIDDEN_COLUMN = 'NO'
  ) LOOP
    v_def := r.DATA_DEFAULT;
    IF v_def IS NOT NULL THEN
      fail('新表列存在非预期默认值');
    END IF;
  END LOOP;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
     AND CONSTRAINT_NAME = 'PK_CDC_SERVER_CONFIG_CATEGORY'
     AND CONSTRAINT_TYPE = 'P' AND STATUS = 'ENABLED' AND VALIDATED = 'VALIDATED';
  IF v_cnt <> 1 THEN
    fail('新表主键不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
     AND CONSTRAINT_TYPE <> 'P' AND GENERATED = 'USER NAME';
  IF v_cnt <> 0 THEN
    fail('新表存在非预期用户命名约束');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY';
  IF v_cnt <> 1 THEN
    fail('新表索引数量不是 1');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
     AND INDEX_NAME = 'PK_CDC_SERVER_CONFIG_CATEGORY'
     AND UNIQUENESS = 'UNIQUE' AND STATUS = 'VALID';
  IF v_cnt <> 1 THEN
    fail('新表主键索引不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TRIGGERS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY';
  IF v_cnt <> 0 THEN
    fail('新表存在触发器');
  END IF;
  DBMS_OUTPUT.PUT_LINE('STEP1_CREATE_TABLE_OK');
END;
/

PROMPT ============================================================
PROMPT STEP 2 - ALTER CDC_SERVER_CONFIG ADD FIVE COLUMNS (DDL)
PROMPT ============================================================
ALTER TABLE CDC_SERVER_CONFIG ADD (
  CATEGORY_ID    VARCHAR2(32 BYTE),
  CONFIG_NAME    VARCHAR2(128 BYTE),
  SORT_NO        NUMBER(5),
  CONTROL_TYPE   VARCHAR2(32 BYTE),
  CONTROL_CONFIG VARCHAR2(4000 BYTE)
);

DECLARE
  c_owner VARCHAR2(128) := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');
  c_table CONSTANT VARCHAR2(128) := 'CDC_SERVER_CONFIG';
  v_cnt INTEGER;
  v_def VARCHAR2(4000);
  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20103, '[SC-REDESIGN-PROD-S2] ' || p_msg);
  END;
  PROCEDURE expect_col(
    p_name IN VARCHAR2,
    p_type IN VARCHAR2,
    p_len IN NUMBER,
    p_char_used IN VARCHAR2,
    p_nullable IN VARCHAR2,
    p_precision IN NUMBER DEFAULT NULL,
    p_scale IN NUMBER DEFAULT NULL
  ) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO v_cnt
      FROM ALL_TAB_COLS
     WHERE OWNER = c_owner AND TABLE_NAME = c_table
       AND COLUMN_NAME = p_name AND HIDDEN_COLUMN = 'NO'
       AND DATA_TYPE = p_type AND NULLABLE = p_nullable
       AND (p_len IS NULL OR (DATA_LENGTH = p_len AND CHAR_LENGTH = p_len AND CHAR_USED = p_char_used))
       AND (p_precision IS NULL OR DATA_PRECISION = p_precision)
       AND (p_scale IS NULL OR DATA_SCALE = p_scale);
    IF v_cnt <> 1 THEN
      fail('列定义不符: ' || p_name);
    END IF;
  END;
BEGIN
  IF :P_EXP_USER IS NULL OR TRIM(:P_EXP_USER) IS NULL
     OR USER <> TRIM(:P_EXP_USER)
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> TRIM(:P_EXP_SCHEMA)
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> TRIM(:P_EXP_DB_NAME)
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> TRIM(:P_EXP_SERVICE_NAME)
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> TRIM(:P_EXP_INSTANCE_NAME)
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> TRIM(:P_EXP_CON_NAME) THEN
    fail('执行身份核验失败');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 11 THEN
    fail('增列后可见列数量不是 11');
  END IF;
  expect_col('ID_SERVER_CONFIG', 'VARCHAR2', 32, 'B', 'N');
  expect_col('SERVER_ID', 'VARCHAR2', 32, 'B', 'Y');
  expect_col('CONFIG_DESC', 'VARCHAR2', 1024, 'B', 'Y');
  expect_col('CONFIG_KEY', 'VARCHAR2', 64, 'B', 'Y');
  expect_col('CONFIG_VALUE', 'VARCHAR2', 64, 'B', 'Y');
  expect_col('IS_EDITABLE', 'CHAR', 1, 'B', 'Y');
  expect_col('CATEGORY_ID', 'VARCHAR2', 32, 'B', 'Y');
  expect_col('CONFIG_NAME', 'VARCHAR2', 128, 'B', 'Y');
  expect_col('SORT_NO', 'NUMBER', NULL, NULL, 'Y', 5, 0);
  expect_col('CONTROL_TYPE', 'VARCHAR2', 32, 'B', 'Y');
  expect_col('CONTROL_CONFIG', 'VARCHAR2', 4000, 'B', 'Y');

  FOR r IN (
    SELECT COLUMN_NAME, DATA_DEFAULT
      FROM ALL_TAB_COLS
     WHERE OWNER = c_owner AND TABLE_NAME = c_table AND HIDDEN_COLUMN = 'NO'
       AND COLUMN_NAME IN ('CATEGORY_ID', 'CONFIG_NAME', 'SORT_NO', 'CONTROL_TYPE', 'CONTROL_CONFIG')
  ) LOOP
    v_def := r.DATA_DEFAULT;
    IF v_def IS NOT NULL THEN
      fail('新列存在非预期默认值');
    END IF;
  END LOOP;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 2 THEN
    fail('增列后旧约束数量变化');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS c
    JOIN ALL_CONS_COLUMNS cc
      ON cc.OWNER = c.OWNER
     AND cc.TABLE_NAME = c.TABLE_NAME
     AND cc.CONSTRAINT_NAME = c.CONSTRAINT_NAME
   WHERE c.OWNER = c_owner AND c.TABLE_NAME = c_table
     AND c.CONSTRAINT_TYPE = 'P' AND c.STATUS = 'ENABLED' AND c.VALIDATED = 'VALIDATED'
     AND cc.COLUMN_NAME = 'ID_SERVER_CONFIG' AND cc.POSITION = 1;
  IF v_cnt <> 1 THEN
    fail('增列后主键与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES
   WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 1 THEN
    fail('增列后索引数量变化');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_COL_COMMENTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table
     AND COLUMN_NAME = 'CONFIG_DESC' AND COMMENTS = '配置项描述';
  IF v_cnt <> 1 THEN
    fail('CONFIG_DESC 物理注释变化');
  END IF;
  DBMS_OUTPUT.PUT_LINE('STEP2_ADD_COLUMNS_OK');
END;
/

PROMPT ============================================================
PROMPT STEP 3 - COMMENTS (DDL)
PROMPT ============================================================
COMMENT ON TABLE CDC_SERVER_CONFIG_CATEGORY IS '中心端配置分类';
COMMENT ON COLUMN CDC_SERVER_CONFIG_CATEGORY.CATEGORY_ID IS '分类编码';
COMMENT ON COLUMN CDC_SERVER_CONFIG_CATEGORY.CATEGORY_NAME IS '分类名称';
COMMENT ON COLUMN CDC_SERVER_CONFIG_CATEGORY.SORT_NO IS '分类序号';
COMMENT ON COLUMN CDC_SERVER_CONFIG.CATEGORY_ID IS '配置分类编码';
COMMENT ON COLUMN CDC_SERVER_CONFIG.CONFIG_NAME IS '配置项名称';
COMMENT ON COLUMN CDC_SERVER_CONFIG.SORT_NO IS '配置项排序号';
COMMENT ON COLUMN CDC_SERVER_CONFIG.CONTROL_TYPE IS '控件类型';
COMMENT ON COLUMN CDC_SERVER_CONFIG.CONTROL_CONFIG IS '控件配置（JSON）';

DECLARE
  c_owner VARCHAR2(128) := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');
  v_cnt INTEGER;
  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20104, '[SC-REDESIGN-PROD-S3] ' || p_msg);
  END;
  PROCEDURE expect_tab_comment(p_table IN VARCHAR2, p_text IN VARCHAR2) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM ALL_TAB_COMMENTS
     WHERE OWNER = c_owner AND TABLE_NAME = p_table AND COMMENTS = p_text;
    IF v_cnt <> 1 THEN
      fail('表注释不符: ' || p_table);
    END IF;
  END;
  PROCEDURE expect_col_comment(p_table IN VARCHAR2, p_col IN VARCHAR2, p_text IN VARCHAR2) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*) INTO v_cnt
      FROM ALL_COL_COMMENTS
     WHERE OWNER = c_owner AND TABLE_NAME = p_table
       AND COLUMN_NAME = p_col AND COMMENTS = p_text;
    IF v_cnt <> 1 THEN
      fail('列注释不符: ' || p_table || '.' || p_col);
    END IF;
  END;
BEGIN
  IF :P_EXP_USER IS NULL OR TRIM(:P_EXP_USER) IS NULL
     OR USER <> TRIM(:P_EXP_USER)
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> TRIM(:P_EXP_SCHEMA)
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> TRIM(:P_EXP_DB_NAME)
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> TRIM(:P_EXP_SERVICE_NAME)
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> TRIM(:P_EXP_INSTANCE_NAME)
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> TRIM(:P_EXP_CON_NAME) THEN
    fail('执行身份核验失败');
  END IF;
  expect_tab_comment('CDC_SERVER_CONFIG_CATEGORY', '中心端配置分类');
  expect_col_comment('CDC_SERVER_CONFIG_CATEGORY', 'CATEGORY_ID', '分类编码');
  expect_col_comment('CDC_SERVER_CONFIG_CATEGORY', 'CATEGORY_NAME', '分类名称');
  expect_col_comment('CDC_SERVER_CONFIG_CATEGORY', 'SORT_NO', '分类序号');
  expect_col_comment('CDC_SERVER_CONFIG', 'CATEGORY_ID', '配置分类编码');
  expect_col_comment('CDC_SERVER_CONFIG', 'CONFIG_NAME', '配置项名称');
  expect_col_comment('CDC_SERVER_CONFIG', 'SORT_NO', '配置项排序号');
  expect_col_comment('CDC_SERVER_CONFIG', 'CONTROL_TYPE', '控件类型');
  expect_col_comment('CDC_SERVER_CONFIG', 'CONTROL_CONFIG', '控件配置（JSON）');
  expect_col_comment('CDC_SERVER_CONFIG', 'ID_SERVER_CONFIG', '记录id');
  expect_col_comment('CDC_SERVER_CONFIG', 'SERVER_ID', '服务端id');
  expect_col_comment('CDC_SERVER_CONFIG', 'CONFIG_DESC', '配置项描述');
  expect_col_comment('CDC_SERVER_CONFIG', 'CONFIG_KEY', '配置项key');
  expect_col_comment('CDC_SERVER_CONFIG', 'CONFIG_VALUE', '配置项value');
  expect_col_comment('CDC_SERVER_CONFIG', 'IS_EDITABLE', '当前配置项是否可编辑');
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COMMENTS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG' AND COMMENTS IS NOT NULL;
  IF v_cnt <> 0 THEN
    fail('CDC_SERVER_CONFIG 表注释被意外设置');
  END IF;
  DBMS_OUTPUT.PUT_LINE('STEP3_COMMENTS_OK');
END;
/

PROMPT ============================================================
PROMPT STEP 4 - SINGLE-TRANSACTION INITIALIZATION (DML, NO COMMIT HERE)
PROMPT ============================================================
DECLARE
  v_server VARCHAR2(128);
  v_owner VARCHAR2(128);
  v_cnt INTEGER;
  v_val VARCHAR2(4000);
  v_reason VARCHAR2(64);
  v_bad INTEGER;
  v_sha_001 VARCHAR2(128);
  v_sha_002 VARCHAR2(128);
  v_sha_003 VARCHAR2(128);
  v_sha_004 VARCHAR2(128);
  v_sha_005 VARCHAR2(128);
  v_sha_006 VARCHAR2(128);
  v_sha_007 VARCHAR2(128);
  v_sha_008 VARCHAR2(128);

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20105, '[SC-REDESIGN-PROD-S4] ' || p_msg);
  END;

  FUNCTION expect_sha(p_label IN VARCHAR2, p_sha IN VARCHAR2) RETURN VARCHAR2 IS
    v_sha VARCHAR2(128);
  BEGIN
    v_sha := UPPER(TRIM(p_sha));
    IF v_sha IS NULL OR NOT REGEXP_LIKE(v_sha, '^[0-9A-F]{64}$') THEN
      fail('缺少或格式无效的独立镜像 CONFIG_DESC SHA-256: ' || p_label);
    END IF;
    RETURN v_sha;
  END;

  FUNCTION trim_ws(p_txt IN VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_txt IS NULL THEN
      RETURN NULL;
    END IF;
    RETURN REGEXP_REPLACE(p_txt, '^[[:space:]]+|[[:space:]]+$', '');
  END;

  FUNCTION check_003(p_val IN VARCHAR2) RETURN VARCHAR2 IS
    v_t VARCHAR2(4000);
    v_sig VARCHAR2(4000);
  BEGIN
    IF p_val IS NULL THEN RETURN 'NULL_OR_BLANK'; END IF;
    v_t := trim_ws(p_val);
    IF v_t IS NULL OR v_t = '' THEN RETURN 'NULL_OR_BLANK'; END IF;
    IF NOT REGEXP_LIKE(v_t, '^[0-9]+$') THEN RETURN 'FORMAT_ERROR'; END IF;
    v_sig := LTRIM(v_t, '0');
    IF v_sig IS NULL OR v_sig = '' THEN v_sig := '0'; END IF;
    IF LENGTH(v_sig) <> 3 THEN RETURN 'OUT_OF_RANGE'; END IF;
    IF v_sig < '100' OR v_sig > '500' THEN RETURN 'OUT_OF_RANGE'; END IF;
    IF p_val <> v_t OR v_t <> v_sig THEN RETURN 'VALID_NORMALIZABLE'; END IF;
    RETURN 'VALID_CANONICAL';
  END;

  FUNCTION check_008(p_val IN VARCHAR2) RETURN VARCHAR2 IS
    v_len INTEGER;
    v_pos INTEGER := 1;
    v_next INTEGER;
    v_tok VARCHAR2(4000);
    v_norm VARCHAR2(4000);
    v_has_doris BOOLEAN := FALSE;
    v_has_oracle BOOLEAN := FALSE;
    v_has_mysql BOOLEAN := FALSE;
    v_canon VARCHAR2(4000);
  BEGIN
    IF p_val IS NULL OR TRIM(p_val) IS NULL THEN RETURN 'NULL_OR_BLANK'; END IF;
    v_len := LENGTH(p_val);
    LOOP
      v_next := INSTR(p_val, ',', v_pos);
      IF v_next = 0 THEN
        v_tok := SUBSTR(p_val, v_pos);
      ELSE
        v_tok := SUBSTR(p_val, v_pos, v_next - v_pos);
      END IF;
      v_norm := LOWER(TRIM(v_tok));
      IF v_norm IS NULL OR v_norm = '' THEN RETURN 'INVALID_EMPTY_TOKEN'; END IF;
      IF v_norm NOT IN ('doris', 'oracle', 'mysql') THEN RETURN 'INVALID_UNKNOWN_TYPE'; END IF;
      IF v_norm = 'doris' THEN v_has_doris := TRUE;
      ELSIF v_norm = 'oracle' THEN v_has_oracle := TRUE;
      ELSE v_has_mysql := TRUE;
      END IF;
      IF v_next = 0 THEN EXIT; END IF;
      v_pos := v_next + 1;
    END LOOP;
    v_canon := RTRIM(
      CASE WHEN v_has_doris THEN 'doris,' ELSE '' END ||
      CASE WHEN v_has_oracle THEN 'oracle,' ELSE '' END ||
      CASE WHEN v_has_mysql THEN 'mysql,' ELSE '' END,
      ','
    );
    IF p_val = v_canon THEN RETURN 'VALID_CANONICAL'; ELSE RETURN 'VALID_NORMALIZABLE'; END IF;
  END;

  PROCEDURE insert_category(p_id IN VARCHAR2, p_name IN VARCHAR2, p_sort IN NUMBER) IS
  BEGIN
    INSERT INTO CDC_SERVER_CONFIG_CATEGORY (CATEGORY_ID, CATEGORY_NAME, SORT_NO)
    VALUES (p_id, p_name, p_sort);
    IF SQL%ROWCOUNT <> 1 THEN
      fail('分类插入未命中一行: ' || p_id);
    END IF;
  END;

  PROCEDURE resolve_target(
    p_key IN VARCHAR2,
    p_edit IN VARCHAR2,
    p_desc_sha IN VARCHAR2,
    p_id OUT VARCHAR2
  ) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*), MAX(ID_SERVER_CONFIG)
      INTO v_cnt, p_id
      FROM CDC_SERVER_CONFIG
     WHERE CONFIG_KEY = p_key
       AND SERVER_ID = v_server;
    IF v_cnt <> 1 OR p_id IS NULL THEN
      fail('目标配置键映射不唯一或缺失: ' || p_key);
    END IF;
    SELECT COUNT(*) INTO v_cnt
      FROM CDC_SERVER_CONFIG
     WHERE ID_SERVER_CONFIG = p_id
       AND SERVER_ID = v_server
       AND CONFIG_KEY = p_key
       AND IS_EDITABLE = p_edit
       AND CONFIG_DESC IS NOT NULL
       AND TRIM(CONFIG_DESC) IS NOT NULL
       AND RAWTOHEX(STANDARD_HASH(CONFIG_DESC, 'SHA256')) = p_desc_sha
       AND CATEGORY_ID IS NULL
       AND CONFIG_NAME IS NULL
       AND SORT_NO IS NULL
       AND CONTROL_TYPE IS NULL
       AND CONTROL_CONFIG IS NULL;
    IF v_cnt <> 1 THEN
      fail('目标行前置状态或旧说明摘要与基线不符: ' || p_key);
    END IF;
  END;

  PROCEDURE update_target(
    p_key IN VARCHAR2,
    p_edit IN VARCHAR2,
    p_desc_sha IN VARCHAR2,
    p_cat IN VARCHAR2,
    p_name IN VARCHAR2,
    p_sort IN NUMBER,
    p_ctype IN VARCHAR2,
    p_cconfig IN VARCHAR2,
    p_desc IN VARCHAR2
  ) IS
    v_id VARCHAR2(32);
  BEGIN
    resolve_target(p_key, p_edit, p_desc_sha, v_id);
    UPDATE CDC_SERVER_CONFIG
       SET CATEGORY_ID = p_cat,
           CONFIG_NAME = p_name,
           SORT_NO = p_sort,
           CONTROL_TYPE = p_ctype,
           CONTROL_CONFIG = p_cconfig,
           CONFIG_DESC = p_desc
     WHERE ID_SERVER_CONFIG = v_id
       AND SERVER_ID = v_server
       AND CONFIG_KEY = p_key
       AND IS_EDITABLE = p_edit
       AND CONFIG_DESC IS NOT NULL
       AND TRIM(CONFIG_DESC) IS NOT NULL
       AND RAWTOHEX(STANDARD_HASH(CONFIG_DESC, 'SHA256')) = p_desc_sha
       AND CATEGORY_ID IS NULL
       AND CONFIG_NAME IS NULL
       AND SORT_NO IS NULL
       AND CONTROL_TYPE IS NULL
       AND CONTROL_CONFIG IS NULL;
    IF SQL%ROWCOUNT <> 1 THEN
      fail('目标行更新未恰好命中一行: ' || p_key);
    END IF;
  END;

BEGIN
  IF :P_EXP_USER IS NULL OR TRIM(:P_EXP_USER) IS NULL
     OR USER <> TRIM(:P_EXP_USER)
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> TRIM(:P_EXP_SCHEMA)
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> TRIM(:P_EXP_DB_NAME)
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> TRIM(:P_EXP_SERVICE_NAME)
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> TRIM(:P_EXP_INSTANCE_NAME)
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> TRIM(:P_EXP_CON_NAME) THEN
    fail('执行身份核验失败');
  END IF;
  v_sha_001 := expect_sha('001 server-log-topic-name', :P_EXPECTED_DESC_SHA_001);
  v_sha_002 := expect_sha('002 monitor-metric-topic-name', :P_EXPECTED_DESC_SHA_002);
  v_sha_003 := expect_sha('003 snapshotBatchSize', :P_EXPECTED_DESC_SHA_003);
  v_sha_004 := expect_sha('004 raw-message-storage-strategy', :P_EXPECTED_DESC_SHA_004);
  v_sha_005 := expect_sha('005 tableRowDeleteStrategy', :P_EXPECTED_DESC_SHA_005);
  v_sha_006 := expect_sha('006 auto-create-table', :P_EXPECTED_DESC_SHA_006);
  v_sha_007 := expect_sha('007 auto-expand-column-length', :P_EXPECTED_DESC_SHA_007);
  v_sha_008 := expect_sha('008 realtime-batch-enabled-database-types', :P_EXPECTED_DESC_SHA_008);
  v_owner := SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA');

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 0 THEN
    fail('初始化前分类表不是空表');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER;
  IF v_cnt <> 1 THEN
    fail('事务前 CDC_SERVER 不是唯一中心端');
  END IF;
  SELECT MAX(SERVER_ID) INTO v_server FROM CDC_SERVER;
  IF v_server IS NULL OR TRIM(v_server) IS NULL THEN
    fail('事务前中心端 SERVER_ID 为空');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('事务前配置总行数不是 8');
  END IF;
  SELECT COUNT(DISTINCT CONFIG_KEY) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('事务前配置键去重数量不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID = v_server
     AND CATEGORY_ID IS NULL AND CONFIG_NAME IS NULL AND SORT_NO IS NULL
     AND CONTROL_TYPE IS NULL AND CONTROL_CONFIG IS NULL;
  IF v_cnt <> 8 THEN
    fail('事务前存在非中心端归属或新列已非空的目标行');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'realtime-insert-batch-enabled-database-types';
  IF v_cnt <> 0 THEN
    fail('事务前存在旧 008 键');
  END IF;

  SELECT COUNT(*), MAX(CONFIG_VALUE)
    INTO v_cnt, v_val
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'snapshotBatchSize';
  IF v_cnt <> 1 THEN
    fail('事务前 snapshotBatchSize 记录不是唯一匹配');
  END IF;
  v_reason := check_003(v_val);
  IF v_reason NOT IN ('VALID_CANONICAL', 'VALID_NORMALIZABLE') THEN
    fail('事务前 003 存量值不兼容: ' || v_reason);
  END IF;

  SELECT COUNT(*), MAX(CONFIG_VALUE)
    INTO v_cnt, v_val
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'realtime-batch-enabled-database-types';
  IF v_cnt <> 1 THEN
    fail('事务前 008 实际 Key 记录不是唯一匹配');
  END IF;
  v_reason := check_008(v_val);
  IF v_reason NOT IN ('VALID_CANONICAL', 'VALID_NORMALIZABLE') THEN
    fail('事务前 008 存量值不兼容: ' || v_reason);
  END IF;

  WITH expsha(key, edit, sha) AS (
    SELECT 'server-log-topic-name', '0', v_sha_001 FROM dual
    UNION ALL SELECT 'monitor-metric-topic-name', '0', v_sha_002 FROM dual
    UNION ALL SELECT 'snapshotBatchSize', '1', v_sha_003 FROM dual
    UNION ALL SELECT 'realtime-batch-enabled-database-types', '1', v_sha_008 FROM dual
    UNION ALL SELECT 'raw-message-storage-strategy', '1', v_sha_004 FROM dual
    UNION ALL SELECT 'tableRowDeleteStrategy', '1', v_sha_005 FROM dual
    UNION ALL SELECT 'auto-create-table', '1', v_sha_006 FROM dual
    UNION ALL SELECT 'auto-expand-column-length', '1', v_sha_007 FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM expsha e
    LEFT JOIN CDC_SERVER_CONFIG c ON c.CONFIG_KEY = e.key
   WHERE c.CONFIG_KEY IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> v_server
      OR c.IS_EDITABLE IS NULL
      OR c.IS_EDITABLE <> e.edit
      OR c.CONFIG_DESC IS NULL
      OR TRIM(c.CONFIG_DESC) IS NULL
      OR RAWTOHEX(STANDARD_HASH(c.CONFIG_DESC, 'SHA256')) <> e.sha;
  IF v_bad <> 0 THEN
    fail('事务前 CONFIG_DESC 摘要与独立镜像预期不一致，异常行数=' || v_bad);
  END IF;

  insert_category('KAFKA', 'Kafka 通道配置', 10);
  insert_category('PERFORMANCE', '快照与写入性能', 20);
  insert_category('STORAGE', '数据存储与删除策略', 30);
  insert_category('DDL', '表结构自动化', 40);
  insert_category('OTHER', '其他配置', 90);

  update_target('server-log-topic-name', '0', v_sha_001,
                'KAFKA', '日志 Topic 名称', 10, 'TEXT', NULL,
                '用于上报中心端服务运行日志的 Kafka Topic。');
  update_target('monitor-metric-topic-name', '0', v_sha_002,
                'KAFKA', '监控指标 Topic 名称', 20, 'TEXT', NULL,
                '用于上报中心端服务监控指标的 Kafka Topic。');
  update_target('snapshotBatchSize', '1', v_sha_003,
                'PERFORMANCE', '全量快照每批次处理的记录数', 10, 'INTEGER', NULL,
                '关系型数据库取值范围为 100～500 条，默认 500 条。非关系型数据库不受此限制，系统将自动调整。');
  update_target('realtime-batch-enabled-database-types', '1', v_sha_008,
                'PERFORMANCE', '实时批量写入目标库类型', 20, 'CHECKBOX',
                q'!{"options":[{"value":"doris","label":"doris","description":"使用 HTTP Stream Load 批量写入数据。"},{"value":"oracle","label":"oracle","description":"使用 JDBC Batch 批量写入数据。"},{"value":"mysql","label":"mysql","description":"使用 JDBC Batch 批量写入数据。"}]}!',
                '指定实时新增数据时启用批量写入的目标数据库类型，至少选择一种。');
  update_target('raw-message-storage-strategy', '1', v_sha_004,
                'STORAGE', 'Kafka 原始消息存储策略', 10, 'RADIO',
                q'!{"options":[{"value":"NONE","label":"NONE","description":"不存储原始消息。"},{"value":"PLAIN","label":"PLAIN","description":"不压缩，直接存储原始文本。"},{"value":"COMPRESS","label":"COMPRESS","description":"压缩后存储，节省存储空间。","tag":"推荐","tagType":"success"}]}!',
                '指定 CDC_LOG_CORRECT 表中 Kafka 原始消息的存储方式。');
  update_target('tableRowDeleteStrategy', '1', v_sha_005,
                'STORAGE', '目标表数据删除策略', 20, 'RADIO',
                q'!{"options":[{"value":"DELETE","label":"DELETE","description":"删除目标表中的对应记录。"},{"value":"DELETE_FLAG","label":"DELETE_FLAG","description":"保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。","tag":"慎用","tagType":"warning"}]}!',
                '指定源表发生数据删除操作时，目标表对应数据的处理方式。');
  update_target('auto-create-table', '1', v_sha_006,
                'DDL', '自动创建目标表', 10, 'SWITCH', NULL,
                '目标表不存在时，是否自动创建目标表。默认开启。');
  update_target('auto-expand-column-length', '1', v_sha_007,
                'DDL', '自动扩充字段长度', 20, 'SWITCH', NULL,
                '多表合并时，是否自动扩充目标表字段长度。默认开启。');

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 5 THEN
    fail('事务内分类行数不是 5');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('事务内配置总行数不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE SERVER_ID = v_server;
  IF v_cnt <> 8 THEN
    fail('事务内中心端归属行数不是 8');
  END IF;
  SELECT COUNT(DISTINCT CONFIG_KEY) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('事务内配置键去重数量不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID = v_server
     AND CATEGORY_ID IS NOT NULL AND CONFIG_NAME IS NOT NULL
     AND SORT_NO IS NOT NULL AND CONTROL_TYPE IS NOT NULL;
  IF v_cnt <> 8 THEN
    fail('事务内存在未完成展示字段初始化的目标行');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CONTROL_CONFIG IS NOT NULL;
  IF v_cnt <> 3 THEN
    fail('事务内 CONTROL_CONFIG 非空行数不是 3');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CONTROL_CONFIG IS NULL;
  IF v_cnt <> 5 THEN
    fail('事务内 CONTROL_CONFIG 为空行数不是 5');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL AND CONTROL_CONFIG IS NOT JSON;
  IF v_cnt <> 0 THEN
    fail('事务内存在非法 JSON 的 CONTROL_CONFIG');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL AND CONTROL_CONFIG IS JSON;
  IF v_cnt <> 3 THEN
    fail('事务内合法 JSON 组数不是 3');
  END IF;
  SELECT NVL(SUM(REGEXP_COUNT(CONTROL_CONFIG, '"value":')), 0) INTO v_bad
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL;
  IF v_bad <> 8 THEN
    fail('事务内选项总数不是 8: ' || v_bad);
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE LENGTHB(CONFIG_NAME) > 128 OR LENGTHB(CONFIG_DESC) > 1024
      OR (CONTROL_CONFIG IS NOT NULL AND LENGTHB(CONTROL_CONFIG) > 4000);
  IF v_cnt <> 0 THEN
    fail('事务内存在 LENGTHB 超限');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG c
   WHERE c.CATEGORY_ID IS NULL
      OR NOT EXISTS (SELECT 1 FROM CDC_SERVER_CONFIG_CATEGORY k WHERE k.CATEGORY_ID = c.CATEGORY_ID);
  IF v_cnt <> 0 THEN
    fail('事务内存在无效分类引用');
  END IF;

  WITH exp(key, edit, cat, name, sort_no, ctype, cconfig, descr) AS (
    SELECT 'server-log-topic-name', '0', 'KAFKA', '日志 Topic 名称', 10, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务运行日志的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT 'monitor-metric-topic-name', '0', 'KAFKA', '监控指标 Topic 名称', 20, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务监控指标的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT 'snapshotBatchSize', '1', 'PERFORMANCE', '全量快照每批次处理的记录数', 10, 'INTEGER',
           CAST(NULL AS VARCHAR2(4000)), '关系型数据库取值范围为 100～500 条，默认 500 条。非关系型数据库不受此限制，系统将自动调整。' FROM dual
    UNION ALL
    SELECT 'realtime-batch-enabled-database-types', '1', 'PERFORMANCE', '实时批量写入目标库类型', 20, 'CHECKBOX',
           q'!{"options":[{"value":"doris","label":"doris","description":"使用 HTTP Stream Load 批量写入数据。"},{"value":"oracle","label":"oracle","description":"使用 JDBC Batch 批量写入数据。"},{"value":"mysql","label":"mysql","description":"使用 JDBC Batch 批量写入数据。"}]}!',
           '指定实时新增数据时启用批量写入的目标数据库类型，至少选择一种。' FROM dual
    UNION ALL
    SELECT 'raw-message-storage-strategy', '1', 'STORAGE', 'Kafka 原始消息存储策略', 10, 'RADIO',
           q'!{"options":[{"value":"NONE","label":"NONE","description":"不存储原始消息。"},{"value":"PLAIN","label":"PLAIN","description":"不压缩，直接存储原始文本。"},{"value":"COMPRESS","label":"COMPRESS","description":"压缩后存储，节省存储空间。","tag":"推荐","tagType":"success"}]}!',
           '指定 CDC_LOG_CORRECT 表中 Kafka 原始消息的存储方式。' FROM dual
    UNION ALL
    SELECT 'tableRowDeleteStrategy', '1', 'STORAGE', '目标表数据删除策略', 20, 'RADIO',
           q'!{"options":[{"value":"DELETE","label":"DELETE","description":"删除目标表中的对应记录。"},{"value":"DELETE_FLAG","label":"DELETE_FLAG","description":"保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。","tag":"慎用","tagType":"warning"}]}!',
           '指定源表发生数据删除操作时，目标表对应数据的处理方式。' FROM dual
    UNION ALL
    SELECT 'auto-create-table', '1', 'DDL', '自动创建目标表', 10, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '目标表不存在时，是否自动创建目标表。默认开启。' FROM dual
    UNION ALL
    SELECT 'auto-expand-column-length', '1', 'DDL', '自动扩充字段长度', 20, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '多表合并时，是否自动扩充目标表字段长度。默认开启。' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG c
      ON c.CONFIG_KEY = e.key
   WHERE c.CONFIG_KEY IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> v_server
      OR c.IS_EDITABLE IS NULL
      OR c.IS_EDITABLE <> e.edit
      OR c.CATEGORY_ID IS NULL
      OR c.CATEGORY_ID <> e.cat
      OR c.CONFIG_NAME IS NULL
      OR c.CONFIG_NAME <> e.name
      OR c.SORT_NO IS NULL
      OR c.SORT_NO <> e.sort_no
      OR c.CONTROL_TYPE IS NULL
      OR c.CONTROL_TYPE <> e.ctype
      OR (c.CONTROL_CONFIG IS NULL AND e.cconfig IS NOT NULL)
      OR (c.CONTROL_CONFIG IS NOT NULL AND e.cconfig IS NULL)
      OR (c.CONTROL_CONFIG IS NOT NULL AND e.cconfig IS NOT NULL
          AND c.CONTROL_CONFIG <> e.cconfig)
      OR c.CONFIG_DESC IS NULL
      OR c.CONFIG_DESC <> e.descr
      OR LENGTHB(c.CONFIG_NAME) <> LENGTHB(e.name)
      OR LENGTHB(c.CONFIG_DESC) <> LENGTHB(e.descr)
      OR (e.cconfig IS NOT NULL AND
          (c.CONTROL_CONFIG IS NULL OR c.CONTROL_CONFIG IS NOT JSON
           OR LENGTHB(c.CONTROL_CONFIG) <> LENGTHB(e.cconfig)));
  IF v_bad <> 0 THEN
    fail('事务内逐行初始化核对失败，异常行数=' || v_bad);
  END IF;

  WITH expcat(id, name, sort_no) AS (
    SELECT 'KAFKA', 'Kafka 通道配置', 10 FROM dual
    UNION ALL SELECT 'PERFORMANCE', '快照与写入性能', 20 FROM dual
    UNION ALL SELECT 'STORAGE', '数据存储与删除策略', 30 FROM dual
    UNION ALL SELECT 'DDL', '表结构自动化', 40 FROM dual
    UNION ALL SELECT 'OTHER', '其他配置', 90 FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM expcat e
    LEFT JOIN CDC_SERVER_CONFIG_CATEGORY c ON c.CATEGORY_ID = e.id
   WHERE c.CATEGORY_ID IS NULL
      OR c.CATEGORY_NAME IS NULL
      OR c.CATEGORY_NAME <> e.name
      OR c.SORT_NO IS NULL
      OR c.SORT_NO <> e.sort_no
      OR LENGTHB(c.CATEGORY_NAME) > 128;
  IF v_bad <> 0 THEN
    fail('事务内分类初始化核对失败，异常行数=' || v_bad);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'KAFKA';
  IF v_cnt <> 2 THEN fail('KAFKA 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'PERFORMANCE';
  IF v_cnt <> 2 THEN fail('PERFORMANCE 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'STORAGE';
  IF v_cnt <> 2 THEN fail('STORAGE 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'DDL';
  IF v_cnt <> 2 THEN fail('DDL 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'OTHER';
  IF v_cnt <> 0 THEN fail('OTHER 行数不是 0'); END IF;

  DBMS_OUTPUT.PUT_LINE('STEP4_IN_TX_VERIFY_OK: categories=5, rows=8, control_config_non_null=3');
END;
/

PROMPT ============================================================
PROMPT STEP 5 - EXPLICIT COMMIT (DML COMMIT STEP)
PROMPT ============================================================
COMMIT;

PROMPT ============================================================
PROMPT STEP 6 - POST-COMMIT READ-ONLY VERIFICATION
PROMPT ============================================================
DECLARE
  v_cnt INTEGER;
  v_bad INTEGER;
  v_server VARCHAR2(128);
  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20106, '[SC-REDESIGN-PROD-S6] ' || p_msg);
  END;
BEGIN
  IF :P_EXP_USER IS NULL OR TRIM(:P_EXP_USER) IS NULL
     OR USER <> TRIM(:P_EXP_USER)
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> TRIM(:P_EXP_SCHEMA)
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> TRIM(:P_EXP_DB_NAME)
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> TRIM(:P_EXP_SERVICE_NAME)
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> TRIM(:P_EXP_INSTANCE_NAME)
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> TRIM(:P_EXP_CON_NAME) THEN
    fail('提交后身份核验失败');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER;
  IF v_cnt <> 1 THEN fail('提交后 CDC_SERVER 不是唯一中心端'); END IF;
  SELECT MAX(SERVER_ID) INTO v_server FROM CDC_SERVER;
  IF v_server IS NULL OR TRIM(v_server) IS NULL THEN fail('提交后中心端 SERVER_ID 为空'); END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN fail('提交后配置总行数不是 8'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE SERVER_ID = v_server;
  IF v_cnt <> 8 THEN fail('提交后归属行数不是 8'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 5 THEN fail('提交后分类行数不是 5'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CATEGORY_ID IS NULL OR CONFIG_NAME IS NULL OR SORT_NO IS NULL OR CONTROL_TYPE IS NULL;
  IF v_cnt <> 0 THEN fail('提交后仍有展示字段为空'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL;
  IF v_cnt <> 3 THEN fail('提交后 CONTROL_CONFIG 非空行数不是 3'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL AND CONTROL_CONFIG IS NOT JSON;
  IF v_cnt <> 0 THEN fail('提交后存在非法 JSON'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL AND CONTROL_CONFIG IS JSON;
  IF v_cnt <> 3 THEN fail('提交后合法 JSON 组数不是 3'); END IF;
  SELECT NVL(SUM(REGEXP_COUNT(CONTROL_CONFIG, '"value":')), 0) INTO v_bad
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL;
  IF v_bad <> 8 THEN fail('提交后选项总数不是 8: ' || v_bad); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE LENGTHB(CONFIG_NAME) > 128 OR LENGTHB(CONFIG_DESC) > 1024
      OR (CONTROL_CONFIG IS NOT NULL AND LENGTHB(CONTROL_CONFIG) > 4000);
  IF v_cnt <> 0 THEN fail('提交后存在 LENGTHB 超限'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG c
   WHERE c.CATEGORY_ID IS NULL
      OR NOT EXISTS (SELECT 1 FROM CDC_SERVER_CONFIG_CATEGORY k WHERE k.CATEGORY_ID = c.CATEGORY_ID);
  IF v_cnt <> 0 THEN fail('提交后存在无效分类引用'); END IF;

  WITH exp(key, edit, cat, name, sort_no, ctype, cconfig, descr) AS (
    SELECT 'server-log-topic-name', '0', 'KAFKA', '日志 Topic 名称', 10, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务运行日志的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT 'monitor-metric-topic-name', '0', 'KAFKA', '监控指标 Topic 名称', 20, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务监控指标的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT 'snapshotBatchSize', '1', 'PERFORMANCE', '全量快照每批次处理的记录数', 10, 'INTEGER',
           CAST(NULL AS VARCHAR2(4000)), '关系型数据库取值范围为 100～500 条，默认 500 条。非关系型数据库不受此限制，系统将自动调整。' FROM dual
    UNION ALL
    SELECT 'realtime-batch-enabled-database-types', '1', 'PERFORMANCE', '实时批量写入目标库类型', 20, 'CHECKBOX',
           q'!{"options":[{"value":"doris","label":"doris","description":"使用 HTTP Stream Load 批量写入数据。"},{"value":"oracle","label":"oracle","description":"使用 JDBC Batch 批量写入数据。"},{"value":"mysql","label":"mysql","description":"使用 JDBC Batch 批量写入数据。"}]}!',
           '指定实时新增数据时启用批量写入的目标数据库类型，至少选择一种。' FROM dual
    UNION ALL
    SELECT 'raw-message-storage-strategy', '1', 'STORAGE', 'Kafka 原始消息存储策略', 10, 'RADIO',
           q'!{"options":[{"value":"NONE","label":"NONE","description":"不存储原始消息。"},{"value":"PLAIN","label":"PLAIN","description":"不压缩，直接存储原始文本。"},{"value":"COMPRESS","label":"COMPRESS","description":"压缩后存储，节省存储空间。","tag":"推荐","tagType":"success"}]}!',
           '指定 CDC_LOG_CORRECT 表中 Kafka 原始消息的存储方式。' FROM dual
    UNION ALL
    SELECT 'tableRowDeleteStrategy', '1', 'STORAGE', '目标表数据删除策略', 20, 'RADIO',
           q'!{"options":[{"value":"DELETE","label":"DELETE","description":"删除目标表中的对应记录。"},{"value":"DELETE_FLAG","label":"DELETE_FLAG","description":"保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。","tag":"慎用","tagType":"warning"}]}!',
           '指定源表发生数据删除操作时，目标表对应数据的处理方式。' FROM dual
    UNION ALL
    SELECT 'auto-create-table', '1', 'DDL', '自动创建目标表', 10, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '目标表不存在时，是否自动创建目标表。默认开启。' FROM dual
    UNION ALL
    SELECT 'auto-expand-column-length', '1', 'DDL', '自动扩充字段长度', 20, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '多表合并时，是否自动扩充目标表字段长度。默认开启。' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG c
      ON c.CONFIG_KEY = e.key
   WHERE c.CONFIG_KEY IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> v_server
      OR c.IS_EDITABLE IS NULL
      OR c.IS_EDITABLE <> e.edit
      OR c.CATEGORY_ID IS NULL
      OR c.CATEGORY_ID <> e.cat
      OR c.CONFIG_NAME IS NULL
      OR c.CONFIG_NAME <> e.name
      OR c.SORT_NO IS NULL
      OR c.SORT_NO <> e.sort_no
      OR c.CONTROL_TYPE IS NULL
      OR c.CONTROL_TYPE <> e.ctype
      OR (c.CONTROL_CONFIG IS NULL AND e.cconfig IS NOT NULL)
      OR (c.CONTROL_CONFIG IS NOT NULL AND e.cconfig IS NULL)
      OR (c.CONTROL_CONFIG IS NOT NULL AND e.cconfig IS NOT NULL
          AND c.CONTROL_CONFIG <> e.cconfig)
      OR c.CONFIG_DESC IS NULL
      OR c.CONFIG_DESC <> e.descr
      OR LENGTHB(c.CONFIG_NAME) <> LENGTHB(e.name)
      OR LENGTHB(c.CONFIG_DESC) <> LENGTHB(e.descr)
      OR (e.cconfig IS NOT NULL AND
          (c.CONTROL_CONFIG IS NULL OR c.CONTROL_CONFIG IS NOT JSON
           OR LENGTHB(c.CONTROL_CONFIG) <> LENGTHB(e.cconfig)));
  IF v_bad <> 0 THEN
    fail('提交后逐行初始化核对失败，异常行数=' || v_bad);
  END IF;

  WITH expcat(id, name, sort_no) AS (
    SELECT 'KAFKA', 'Kafka 通道配置', 10 FROM dual
    UNION ALL SELECT 'PERFORMANCE', '快照与写入性能', 20 FROM dual
    UNION ALL SELECT 'STORAGE', '数据存储与删除策略', 30 FROM dual
    UNION ALL SELECT 'DDL', '表结构自动化', 40 FROM dual
    UNION ALL SELECT 'OTHER', '其他配置', 90 FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM expcat e
    LEFT JOIN CDC_SERVER_CONFIG_CATEGORY c ON c.CATEGORY_ID = e.id
   WHERE c.CATEGORY_ID IS NULL
      OR c.CATEGORY_NAME IS NULL
      OR c.CATEGORY_NAME <> e.name
      OR c.SORT_NO IS NULL
      OR c.SORT_NO <> e.sort_no
      OR LENGTHB(c.CATEGORY_NAME) > 128;
  IF v_bad <> 0 THEN
    fail('提交后分类核对失败，异常行数=' || v_bad);
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'KAFKA';
  IF v_cnt <> 2 THEN fail('提交后 KAFKA 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'PERFORMANCE';
  IF v_cnt <> 2 THEN fail('提交后 PERFORMANCE 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'STORAGE';
  IF v_cnt <> 2 THEN fail('提交后 STORAGE 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'DDL';
  IF v_cnt <> 2 THEN fail('提交后 DDL 行数不是 2'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE CATEGORY_ID = 'OTHER';
  IF v_cnt <> 0 THEN fail('提交后 OTHER 行数不是 0'); END IF;

  DBMS_OUTPUT.PUT_LINE('STEP6_POST_COMMIT_VERIFY_OK');
END;
/

PROMPT === SERVER_CONFIG_REDESIGN_DB_PREPARE_001_PROD_TEMPLATE_SUCCESS_MARKER ===
EXIT 0
