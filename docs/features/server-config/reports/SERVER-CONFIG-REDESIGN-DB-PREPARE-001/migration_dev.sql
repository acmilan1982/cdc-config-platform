-- ============================================================================
-- 任务：SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1
-- 文件：migration_dev.sql（开发库完整分段审批 SQL，仅生成未执行）
-- 状态：待复审 / 待第 2 步单独授权；本文件不构成数据库写权限。
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com，实例/DB_NAME=prod，
--       会话用户/Schema=CDC；对象 CDC.CDC_SERVER_CONFIG、新建
--       CDC.CDC_SERVER_CONFIG_CATEGORY、CTAS 备份表 CDC.CDC_SERVER_CONFIG_BAK_R1。
-- 范围：在任何原表变更前 CTAS 全表备份原六列全部数据（含 CONFIG_VALUE）；
--       新建分类表、为 CDC_SERVER_CONFIG 增加五列、补新表/新列中文注释；
--       单事务初始化五类及八项展示元数据（含 CONFIG_DESC 内容调整），并在
--       同一初始化事务内将仍越界的 003 snapshotBatchSize 由原纯整数越界值
--       定向修正为字符串 '500'；提交后独立复查并保留备份表。
-- 禁止：不执行任何其他 DDL/DML/授权；除批准的单次 003 修正外不修改其余
--       七个 CONFIG_VALUE，不修改 CONFIG_KEY、IS_EDITABLE、SERVER_ID 或
--       ID_SERVER_CONFIG；不删表删列；不建选项表、物理外键、JSON 检查约束
--       或额外业务索引；不包含连接命令或密码；不得整脚本盲重跑。
-- 前置：已核对本任务备份镜像与现场无漂移；仅接受 003 唯一匹配且原值为
--       纯整数且越界（100～500 之外）的本次修正路径；若已合法或变为其他
--       异常则停止并报告，不得覆盖。008 按实际 Key 检查且值保持不变。
--       CTAS 备份表名 CDC_SERVER_CONFIG_BAK_R1 必须不存在，同名即停，禁止
--       覆盖、删表或自动复用。DML 以 CONFIG_DESC 变更前 SHA-256（仅摘要、
--       不含原文）与备份表保护状态；SQL*Plus 出错即停、未提交 DML 回滚；
--       DDL/CTAS 隐式提交，部分完成时停止并人工评估，不得盲重跑。
--       CTAS 全表备份与 003 改值均为未来单独审批事项。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 100
SET TRIMSPOOL ON
SET DEFINE OFF
SET AUTOCOMMIT OFF
SET EXITCOMMIT OFF
WHENEVER OSERROR EXIT 2 ROLLBACK
WHENEVER SQLERROR EXIT 3 ROLLBACK
-- 成功判定：独立新会话、退出码 0、无 ORA-/PLS-/SP2- 错误，且末尾唯一成功标识
-- 恰好出现一次；中间输出不代表完成。DDL/CTAS 已隐式提交部分无法靠 ROLLBACK 撤销。

PROMPT ============================================================
PROMPT STEP 0 - READ-ONLY PRECHECK (NO OBJECT CREATED, NO DML)
PROMPT ============================================================
DECLARE
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  c_table CONSTANT VARCHAR2(128) := 'CDC_SERVER_CONFIG';
  c_server CONSTANT VARCHAR2(64) := 'Server001';
  c_bak CONSTANT VARCHAR2(128) := 'CDC_SERVER_CONFIG_BAK_R1';

  v_cnt INTEGER;
  v_def VARCHAR2(4000);
  v_val VARCHAR2(4000);
  v_reason VARCHAR2(64);
  v_reason_003 VARCHAR2(64);
  v_reason_008 VARCHAR2(64);

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[SC-REDESIGN-DEV-PRE] ' || p_msg);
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
     WHERE OWNER = c_owner
       AND TABLE_NAME = c_table
       AND COLUMN_NAME = p_name
       AND HIDDEN_COLUMN = 'NO'
       AND DATA_TYPE = p_type
       AND DATA_LENGTH = p_len
       AND CHAR_LENGTH = p_len
       AND CHAR_USED = p_char_used
       AND NULLABLE = p_nullable;
    IF v_cnt <> 1 THEN
      fail('列定义与基线不符: ' || p_name);
    END IF;
  END;

  PROCEDURE expect_comment(p_col IN VARCHAR2, p_text IN VARCHAR2) IS
    v_cnt INTEGER;
  BEGIN
    SELECT COUNT(*)
      INTO v_cnt
      FROM ALL_COL_COMMENTS
     WHERE OWNER = c_owner
       AND TABLE_NAME = c_table
       AND COLUMN_NAME = p_col
       AND COMMENTS = p_text;
    IF v_cnt <> 1 THEN
      fail('旧列注释与基线不符: ' || p_col);
    END IF;
  END;

  PROCEDURE check_row_baseline(
    p_id IN VARCHAR2,
    p_key IN VARCHAR2,
    p_edit IN VARCHAR2,
    p_desc_sha IN VARCHAR2
  ) IS
    v_cnt INTEGER;
    v_bad INTEGER;
    v_sha_bad INTEGER;
  BEGIN
    SELECT COUNT(*),
           NVL(SUM(CASE WHEN CONFIG_DESC IS NULL OR TRIM(CONFIG_DESC) IS NULL THEN 1 ELSE 0 END), 0),
           NVL(SUM(CASE WHEN RAWTOHEX(STANDARD_HASH(CONFIG_DESC, 'SHA256')) = p_desc_sha THEN 1 ELSE 0 END), 0)
      INTO v_cnt, v_bad, v_sha_bad
      FROM CDC_SERVER_CONFIG
     WHERE ID_SERVER_CONFIG = p_id
       AND SERVER_ID = c_server
       AND CONFIG_KEY = p_key
       AND IS_EDITABLE = p_edit;
    IF v_cnt <> 1 THEN
      fail('目标行映射不唯一或缺失: ' || p_id);
    END IF;
    IF v_bad <> 0 THEN
      fail('目标行 CONFIG_DESC 为空或空白: ' || p_id);
    END IF;
    IF v_sha_bad <> v_cnt THEN
      fail('目标行 CONFIG_DESC 与备份镜像摘要不符: ' || p_id);
    END IF;
  END;

BEGIN
  IF USER <> 'CDC' THEN
    fail('会话用户不是 CDC');
  END IF;
  IF SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC' THEN
    fail('当前 Schema 不是 CDC');
  END IF;
  IF SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod' THEN
    fail('DB_NAME 不是 prod');
  END IF;
  IF SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com' THEN
    fail('SERVICE_NAME 不是 prod.enmotech.com');
  END IF;
  IF SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod' THEN
    fail('INSTANCE_NAME 不是 prod');
  END IF;
  IF SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('CON_NAME 不是 prod');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM ALL_TABLES WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER';
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER 表缺失或归属不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM ALL_TABLES WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER_CONFIG 表缺失或归属不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_OBJECTS
   WHERE OWNER = c_owner AND OBJECT_NAME = 'CDC_SERVER_CONFIG_CATEGORY';
  IF v_cnt <> 0 THEN
    fail('CDC_SERVER_CONFIG_CATEGORY 同名对象已存在，停止，不盲目套用');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_OBJECTS
   WHERE OWNER = c_owner AND OBJECT_NAME = c_bak;
  IF v_cnt <> 0 THEN
    fail('备份表名 CDC_SERVER_CONFIG_BAK_R1 已存在同名对象，停止，禁止覆盖、删表或自动复用');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES
   WHERE OWNER = c_owner AND TABLE_NAME = c_bak;
  IF v_cnt <> 0 THEN
    fail('备份表名 CDC_SERVER_CONFIG_BAK_R1 已存在同名表，停止，禁止覆盖、删表或自动复用');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner
     AND TABLE_NAME = c_table
     AND COLUMN_NAME IN ('CATEGORY_ID', 'CONFIG_NAME', 'SORT_NO', 'CONTROL_TYPE', 'CONTROL_CONFIG');
  IF v_cnt <> 0 THEN
    fail('五个目标列已有部分或全部存在，停止，不盲目套用');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('旧列数量与基线不符');
  END IF;
  expect_col('ID_SERVER_CONFIG', 'VARCHAR2', 32, 'B', 'N');
  expect_col('SERVER_ID', 'VARCHAR2', 32, 'B', 'Y');
  expect_col('CONFIG_DESC', 'VARCHAR2', 1024, 'B', 'Y');
  expect_col('CONFIG_KEY', 'VARCHAR2', 64, 'B', 'Y');
  expect_col('CONFIG_VALUE', 'VARCHAR2', 64, 'B', 'Y');
  expect_col('IS_EDITABLE', 'CHAR', 1, 'B', 'Y');

  FOR r IN (
    SELECT COLUMN_NAME, DATA_DEFAULT
      FROM ALL_TAB_COLS
     WHERE OWNER = c_owner AND TABLE_NAME = c_table AND HIDDEN_COLUMN = 'NO'
  ) LOOP
    v_def := r.DATA_DEFAULT;
    IF r.COLUMN_NAME = 'IS_EDITABLE' THEN
      -- 开发库字典只读核实：DATA_DEFAULT 实际为无引号 '1'（长度 1）；
      -- 必须精确匹配，禁止剥离引号或无条件放宽。
      IF v_def IS NULL OR v_def <> '1' THEN
        fail('IS_EDITABLE 默认值与基线不符（要求精确无引号 1）');
      END IF;
    ELSE
      IF v_def IS NOT NULL THEN
        fail('旧列存在非预期默认值: ' || r.COLUMN_NAME);
      END IF;
    END IF;
  END LOOP;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COMMENTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table AND COMMENTS IS NOT NULL;
  IF v_cnt <> 0 THEN
    fail('CDC_SERVER_CONFIG 表注释与基线不符');
  END IF;
  expect_comment('ID_SERVER_CONFIG', '记录id');
  expect_comment('SERVER_ID', '服务端id');
  expect_comment('CONFIG_DESC', '配置项描述');
  expect_comment('CONFIG_KEY', '配置项key');
  expect_comment('CONFIG_VALUE', '配置项value');
  expect_comment('IS_EDITABLE', '当前配置项是否可编辑');

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 2 THEN
    fail('旧约束数量与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table
     AND CONSTRAINT_NAME = 'PK_CDC_SERVER_CONFIG'
     AND CONSTRAINT_TYPE = 'P' AND STATUS = 'ENABLED' AND VALIDATED = 'VALIDATED';
  IF v_cnt <> 1 THEN
    fail('主键 PK_CDC_SERVER_CONFIG 与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONS_COLUMNS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table
     AND CONSTRAINT_NAME = 'PK_CDC_SERVER_CONFIG'
     AND COLUMN_NAME = 'ID_SERVER_CONFIG' AND POSITION = 1;
  IF v_cnt <> 1 THEN
    fail('主键列与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table
     AND CONSTRAINT_TYPE = 'C' AND GENERATED = 'GENERATED NAME'
     AND STATUS = 'ENABLED' AND VALIDATED = 'VALIDATED'
     AND SEARCH_CONDITION_VC = '"ID_SERVER_CONFIG" IS NOT NULL';
  IF v_cnt <> 1 THEN
    fail('NOT NULL 检查约束与基线不符');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES
   WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 1 THEN
    fail('旧索引数量与基线不符');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES
   WHERE OWNER = c_owner AND TABLE_NAME = c_table
     AND INDEX_NAME = 'PK_CDC_SERVER_CONFIG' AND UNIQUENESS = 'UNIQUE' AND STATUS = 'VALID';
  IF v_cnt <> 1 THEN
    fail('主键索引与基线不符');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TRIGGERS
   WHERE OWNER = c_owner AND TABLE_NAME IN ('CDC_SERVER', c_table);
  IF v_cnt <> 0 THEN
    fail('目标表存在触发器，停止核实');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_DEPENDENCIES
   WHERE REFERENCED_OWNER = c_owner AND REFERENCED_NAME IN ('CDC_SERVER', c_table);
  IF v_cnt <> 0 THEN
    fail('目标表存在数据库依赖对象，停止核实');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER;
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER 不是唯一中心端');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER WHERE SERVER_ID = c_server;
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER 中不存在唯一 Server001');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('CDC_SERVER_CONFIG 总行数不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE SERVER_ID = c_server;
  IF v_cnt <> 8 THEN
    fail('归属 Server001 的行数不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID IS NULL OR TRIM(SERVER_ID) IS NULL OR SERVER_ID <> c_server;
  IF v_cnt <> 0 THEN
    fail('存在非 Server001 或空归属记录');
  END IF;

  check_row_baseline('001', 'server-log-topic-name', '0',
                     'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20');
  check_row_baseline('002', 'monitor-metric-topic-name', '0',
                     '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2');
  check_row_baseline('003', 'snapshotBatchSize', '1',
                     'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96');
  check_row_baseline('004', 'raw-message-storage-strategy', '1',
                     '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A');
  check_row_baseline('005', 'tableRowDeleteStrategy', '1',
                     '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C');
  check_row_baseline('006', 'auto-create-table', '1',
                     'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66');
  check_row_baseline('007', 'auto-expand-column-length', '1',
                     '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097');
  check_row_baseline('008', 'realtime-batch-enabled-database-types', '1',
                     '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25');

  SELECT COUNT(*), MAX(CONFIG_VALUE)
    INTO v_cnt, v_val
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'snapshotBatchSize';
  IF v_cnt <> 1 THEN
    fail('003 snapshotBatchSize 记录不是唯一匹配');
  END IF;
  v_reason_003 := check_003(v_val);
  IF v_reason_003 <> 'OUT_OF_RANGE'
     OR v_val IS NULL
     OR NOT REGEXP_LIKE(v_val, '^[0-9]+$') THEN
    fail('003 存量值不是预期的纯整数越界修正路径: ' || NVL(v_reason_003, 'NULL'));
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

  DBMS_OUTPUT.PUT_LINE('STEP0_PRECHECK_OK: 8 rows, backup_name_free=1, 003=OUT_OF_RANGE_FIX_PATH, 008=' || v_reason_008);
END;
/

PROMPT ============================================================
PROMPT STEP 0B - CTAS FULL-TABLE BACKUP (DDL, IMPLICIT COMMIT)
PROMPT 备份表：CDC.CDC_SERVER_CONFIG_BAK_R1，原六列全部数据（含 CONFIG_VALUE）
PROMPT 同名即停；禁止覆盖、删表或自动复用；备份表保留且后续恢复按授权使用。
PROMPT ============================================================
CREATE TABLE CDC_SERVER_CONFIG_BAK_R1 AS
SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
  FROM CDC_SERVER_CONFIG;

DECLARE
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  c_table CONSTANT VARCHAR2(128) := 'CDC_SERVER_CONFIG';
  c_bak CONSTANT VARCHAR2(128) := 'CDC_SERVER_CONFIG_BAK_R1';
  v_cnt INTEGER;
  v_bad_ab INTEGER;
  v_bad_ba INTEGER;
  v_orig_cnt INTEGER;
  v_bak_cnt INTEGER;
  v_orig_pk INTEGER;
  v_bak_pk INTEGER;

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20007, '[SC-REDESIGN-DEV-BAK] ' || p_msg);
  END;
BEGIN
  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('备份校验身份核验失败');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES
   WHERE OWNER = c_owner AND TABLE_NAME = c_bak;
  IF v_cnt <> 1 THEN
    fail('备份表未按预期创建');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = c_bak AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('备份表可见列数不是 6');
  END IF;
  SELECT COUNT(*) INTO v_orig_cnt FROM CDC_SERVER_CONFIG;
  SELECT COUNT(*) INTO v_bak_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  SELECT COUNT(*) INTO v_orig_pk FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG IS NOT NULL;
  SELECT COUNT(*) INTO v_bak_pk FROM CDC_SERVER_CONFIG_BAK_R1 WHERE ID_SERVER_CONFIG IS NOT NULL;
  IF v_orig_cnt <> 8 OR v_bak_cnt <> 8 THEN
    fail('备份行数与基线不符');
  END IF;
  IF v_orig_pk <> 8 OR v_bak_pk <> 8 THEN
    fail('备份主键非空计数与基线不符');
  END IF;
  SELECT COUNT(DISTINCT ID_SERVER_CONFIG) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('备份表主键不唯一');
  END IF;
  SELECT COUNT(*) INTO v_bad_ab
    FROM (SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG
          MINUS
          SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG_BAK_R1);
  SELECT COUNT(*) INTO v_bad_ba
    FROM (SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG_BAK_R1
          MINUS
          SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG);
  IF v_bad_ab <> 0 OR v_bad_ba <> 0 THEN
    fail('备份六列双向一致性核验失败: ab=' || v_bad_ab || ', ba=' || v_bad_ba);
  END IF;
  -- 原结构、默认、索引与注释已按 STEP 0 结构记录核对，CTAS 未改变原表。
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('CTAS 后原表可见列数变化');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 2 THEN
    fail('CTAS 后原表约束数量变化');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_INDEXES
   WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 1 THEN
    fail('CTAS 后原表索引数量变化');
  END IF;
  DBMS_OUTPUT.PUT_LINE('STEP0B_CTAS_BACKUP_VERIFY_OK: rows=8, distinct_pks=8, mismatch_ab=0, mismatch_ba=0');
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
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  v_cnt INTEGER;
  v_def VARCHAR2(4000);

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20002, '[SC-REDESIGN-DEV-S1] ' || p_msg);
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
      fail('新表列存在非预期默认值: ' || r.COLUMN_NAME);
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
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  c_table CONSTANT VARCHAR2(128) := 'CDC_SERVER_CONFIG';
  v_cnt INTEGER;
  v_def VARCHAR2(4000);

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20003, '[SC-REDESIGN-DEV-S2] ' || p_msg);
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
      fail('新列存在非预期默认值: ' || r.COLUMN_NAME);
    END IF;
  END LOOP;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table;
  IF v_cnt <> 2 THEN
    fail('增列后旧约束数量变化');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_CONSTRAINTS
   WHERE OWNER = c_owner AND TABLE_NAME = c_table
     AND CONSTRAINT_NAME = 'PK_CDC_SERVER_CONFIG'
     AND CONSTRAINT_TYPE = 'P' AND STATUS = 'ENABLED' AND VALIDATED = 'VALIDATED';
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
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  v_cnt INTEGER;

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20004, '[SC-REDESIGN-DEV-S3] ' || p_msg);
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
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  c_server CONSTANT VARCHAR2(64) := 'Server001';
  v_cnt INTEGER;
  v_val VARCHAR2(4000);
  v_orig VARCHAR2(4000);
  v_reason VARCHAR2(64);
  v_bad INTEGER;
  v_bak_mismatch INTEGER;
  v_bak_rows INTEGER;

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20005, '[SC-REDESIGN-DEV-S4] ' || p_msg);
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

  PROCEDURE update_target(
    p_id IN VARCHAR2,
    p_key IN VARCHAR2,
    p_edit IN VARCHAR2,
    p_cat IN VARCHAR2,
    p_name IN VARCHAR2,
    p_sort IN NUMBER,
    p_ctype IN VARCHAR2,
    p_cconfig IN VARCHAR2,
    p_desc IN VARCHAR2,
    p_desc_sha IN VARCHAR2
  ) IS
  BEGIN
    UPDATE CDC_SERVER_CONFIG
       SET CATEGORY_ID = p_cat,
           CONFIG_NAME = p_name,
           SORT_NO = p_sort,
           CONTROL_TYPE = p_ctype,
           CONTROL_CONFIG = p_cconfig,
           CONFIG_DESC = p_desc
     WHERE ID_SERVER_CONFIG = p_id
       AND SERVER_ID = c_server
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
      fail('目标行更新未恰好命中一行: ' || p_id);
    END IF;
  END;

  PROCEDURE correct_003_value(
    p_id IN VARCHAR2,
    p_key IN VARCHAR2,
    p_edit IN VARCHAR2,
    p_orig IN VARCHAR2
  ) IS
    v_bak_cnt INTEGER;
    v_bak_val VARCHAR2(4000);
    v_cur_cnt INTEGER;
    v_cur_val VARCHAR2(4000);
    v_rc INTEGER;
    v_orig_reason VARCHAR2(64);
  BEGIN
    IF p_orig IS NULL OR TRIM(p_orig) IS NULL
       OR NOT REGEXP_LIKE(p_orig, '^[0-9]+$') THEN
      fail('备份中 003 原值不是纯整数');
    END IF;
    v_orig_reason := check_003(p_orig);
    IF v_orig_reason <> 'OUT_OF_RANGE' THEN
      fail('备份中 003 原值不是越界值: ' || v_orig_reason);
    END IF;

    SELECT COUNT(*), MAX(CONFIG_VALUE)
      INTO v_bak_cnt, v_bak_val
      FROM CDC_SERVER_CONFIG_BAK_R1
     WHERE ID_SERVER_CONFIG = p_id
       AND SERVER_ID = c_server
       AND CONFIG_KEY = p_key
       AND IS_EDITABLE = p_edit;
    IF v_bak_cnt <> 1 OR v_bak_val IS NULL OR v_bak_val <> p_orig THEN
      fail('备份中 003 行不唯一或原值不一致');
    END IF;

    SELECT COUNT(*), MAX(CONFIG_VALUE)
      INTO v_cur_cnt, v_cur_val
      FROM CDC_SERVER_CONFIG
     WHERE ID_SERVER_CONFIG = p_id
       AND SERVER_ID = c_server
       AND CONFIG_KEY = p_key
       AND IS_EDITABLE = p_edit;
    IF v_cur_cnt <> 1 OR v_cur_val IS NULL OR v_cur_val <> p_orig THEN
      fail('当前 003 行不唯一或原值与备份不一致');
    END IF;
    v_orig_reason := check_003(v_cur_val);
    IF v_orig_reason <> 'OUT_OF_RANGE' THEN
      fail('当前 003 已不处于纯整数越界修正路径: ' || v_orig_reason);
    END IF;

    UPDATE CDC_SERVER_CONFIG t
       SET CONFIG_VALUE = '500'
     WHERE t.ID_SERVER_CONFIG = p_id
       AND t.SERVER_ID = c_server
       AND t.CONFIG_KEY = p_key
       AND t.IS_EDITABLE = p_edit
       AND t.CONFIG_VALUE = p_orig
       AND REGEXP_LIKE(t.CONFIG_VALUE, '^[0-9]+$')
       AND (LENGTH(NVL(LTRIM(t.CONFIG_VALUE, '0'), '0')) <> 3
            OR NVL(LTRIM(t.CONFIG_VALUE, '0'), '0') < '100'
            OR NVL(LTRIM(t.CONFIG_VALUE, '0'), '0') > '500')
       AND EXISTS (
         SELECT 1
           FROM CDC_SERVER_CONFIG_BAK_R1 b
          WHERE b.ID_SERVER_CONFIG = t.ID_SERVER_CONFIG
            AND b.SERVER_ID = t.SERVER_ID
            AND b.CONFIG_KEY = t.CONFIG_KEY
            AND b.IS_EDITABLE = t.IS_EDITABLE
            AND b.CONFIG_VALUE = t.CONFIG_VALUE
       );
    v_rc := SQL%ROWCOUNT;
    IF v_rc <> 1 THEN
      fail('003 越界值修正未恰好命中一行');
    END IF;
  END;

BEGIN
  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('事务前身份核验失败');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 0 THEN
    fail('初始化前分类表不是空表');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER;
  IF v_cnt <> 1 THEN
    fail('事务前 CDC_SERVER 不是唯一中心端');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER WHERE SERVER_ID = c_server;
  IF v_cnt <> 1 THEN
    fail('事务前 CDC_SERVER 中无 Server001');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('事务前配置总行数不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID = c_server
     AND CATEGORY_ID IS NULL AND CONFIG_NAME IS NULL AND SORT_NO IS NULL
     AND CONTROL_TYPE IS NULL AND CONTROL_CONFIG IS NULL;
  IF v_cnt <> 8 THEN
    fail('事务前存在非 Server001 或新列已非空的目标行');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1';
  IF v_cnt <> 1 THEN
    fail('事务前备份表不存在');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('事务前备份表可见列数不是 6');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND COLUMN_NAME IN ('ID_SERVER_CONFIG','SERVER_ID','CONFIG_DESC',
                         'CONFIG_KEY','CONFIG_VALUE','IS_EDITABLE');
  IF v_cnt <> 6 THEN
    fail('事务前备份表列名与预期不一致');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('事务前备份行数不是 8');
  END IF;
  SELECT COUNT(DISTINCT ID_SERVER_CONFIG) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('事务前备份主键不唯一');
  END IF;
  SELECT COUNT(*) INTO v_bad
    FROM (SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG
          MINUS
          SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG_BAK_R1);
  IF v_bad <> 0 THEN
    fail('事务前备份与原表一致核验失败(ab): ' || v_bad);
  END IF;
  SELECT COUNT(*) INTO v_bad
    FROM (SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG_BAK_R1
          MINUS
          SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE
            FROM CDC_SERVER_CONFIG);
  IF v_bad <> 0 THEN
    fail('事务前备份与原表一致核验失败(ba): ' || v_bad);
  END IF;

  SELECT COUNT(*), MAX(CONFIG_VALUE)
    INTO v_cnt, v_val
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'snapshotBatchSize';
  IF v_cnt <> 1 THEN
    fail('事务前 003 记录不是唯一匹配');
  END IF;
  IF v_val IS NULL OR TRIM(v_val) IS NULL
     OR NOT REGEXP_LIKE(v_val, '^[0-9]+$')
     OR v_val <> TRIM(v_val) THEN
    fail('事务前 003 原值不是可修正的纯整数');
  END IF;
  v_reason := check_003(v_val);
  IF v_reason <> 'OUT_OF_RANGE' THEN
    fail('事务前 003 已不处于纯整数越界修正路径: ' || v_reason);
  END IF;
  v_orig := v_val;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE = v_orig;
  IF v_cnt <> 1 THEN
    fail('事务前 003 归属/主键/可编辑性与预期不一致');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG_BAK_R1
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE = v_orig;
  IF v_cnt <> 1 THEN
    fail('事务前 003 原值与备份唯一匹配失败');
  END IF;

  SELECT COUNT(*), MAX(CONFIG_VALUE)
    INTO v_cnt, v_val
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'realtime-batch-enabled-database-types';
  IF v_cnt <> 1 THEN
    fail('事务前 008 记录不是唯一匹配');
  END IF;
  IF v_val IS NULL OR TRIM(v_val) IS NULL THEN
    fail('事务前 008 原值为空');
  END IF;
  v_reason := check_008(v_val);
  IF v_reason NOT IN ('VALID_CANONICAL', 'VALID_NORMALIZABLE') THEN
    fail('事务前 008 存量值不兼容: ' || v_reason);
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'realtime-insert-batch-enabled-database-types';
  IF v_cnt <> 0 THEN
    fail('事务前存在旧 008 键记录');
  END IF;

  insert_category('KAFKA', 'Kafka 通道配置', 10);
  insert_category('PERFORMANCE', '快照与写入性能', 20);
  insert_category('STORAGE', '数据存储与删除策略', 30);
  insert_category('DDL', '表结构自动化', 40);
  insert_category('OTHER', '其他配置', 90);

  correct_003_value('003', 'snapshotBatchSize', '1', v_orig);

  update_target('001', 'server-log-topic-name', '0',
                'KAFKA', '日志 Topic 名称', 10, 'TEXT', NULL,
                '用于上报中心端服务运行日志的 Kafka Topic。',
                'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20');
  update_target('002', 'monitor-metric-topic-name', '0',
                'KAFKA', '监控指标 Topic 名称', 20, 'TEXT', NULL,
                '用于上报中心端服务监控指标的 Kafka Topic。',
                '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2');
  update_target('003', 'snapshotBatchSize', '1',
                'PERFORMANCE', '全量快照每批次处理的记录数', 10, 'INTEGER', NULL,
                '关系型数据库取值范围为 100～500 条，默认 500 条。非关系型数据库不受此限制，系统将自动调整。',
                'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96');
  update_target('008', 'realtime-batch-enabled-database-types', '1',
                'PERFORMANCE', '实时批量写入目标库类型', 20, 'CHECKBOX',
                q'!{"options":[{"value":"doris","label":"doris","description":"使用 HTTP Stream Load 批量写入数据。"},{"value":"oracle","label":"oracle","description":"使用 JDBC Batch 批量写入数据。"},{"value":"mysql","label":"mysql","description":"使用 JDBC Batch 批量写入数据。"}]}!',
                '指定实时新增数据时启用批量写入的目标数据库类型，至少选择一种。',
                '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25');
  update_target('004', 'raw-message-storage-strategy', '1',
                'STORAGE', 'Kafka 原始消息存储策略', 10, 'RADIO',
                q'!{"options":[{"value":"NONE","label":"NONE","description":"不存储原始消息。"},{"value":"PLAIN","label":"PLAIN","description":"不压缩，直接存储原始文本。"},{"value":"COMPRESS","label":"COMPRESS","description":"压缩后存储，节省存储空间。","tag":"推荐","tagType":"success"}]}!',
                '指定 CDC_LOG_CORRECT 表中 Kafka 原始消息的存储方式。',
                '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A');
  update_target('005', 'tableRowDeleteStrategy', '1',
                'STORAGE', '目标表数据删除策略', 20, 'RADIO',
                q'!{"options":[{"value":"DELETE","label":"DELETE","description":"删除目标表中的对应记录。"},{"value":"DELETE_FLAG","label":"DELETE_FLAG","description":"保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。","tag":"慎用","tagType":"warning"}]}!',
                '指定源表发生数据删除操作时，目标表对应数据的处理方式。',
                '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C');
  update_target('006', 'auto-create-table', '1',
                'DDL', '自动创建目标表', 10, 'SWITCH', NULL,
                '目标表不存在时，是否自动创建目标表。默认开启。',
                'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66');
  update_target('007', 'auto-expand-column-length', '1',
                'DDL', '自动扩充字段长度', 20, 'SWITCH', NULL,
                '多表合并时，是否自动扩充目标表字段长度。默认开启。',
                '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097');

  -- In-transaction recheck before explicit COMMIT.
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 5 THEN
    fail('事务内分类行数不是 5');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('事务内配置总行数不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID = c_server
     AND CATEGORY_ID IS NOT NULL AND CONFIG_NAME IS NOT NULL
     AND SORT_NO IS NOT NULL AND CONTROL_TYPE IS NOT NULL;
  IF v_cnt <> 8 THEN
    fail('事务内存在未完成展示字段初始化的目标行');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NOT NULL;
  IF v_cnt <> 3 THEN
    fail('事务内 CONTROL_CONFIG 非空行数不是 3');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CONTROL_CONFIG IS NULL;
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

  WITH exp(id, key, edit, cat, name, sort_no, ctype, cconfig, descr) AS (
    SELECT '001', 'server-log-topic-name', '0', 'KAFKA', '日志 Topic 名称', 10, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务运行日志的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT '002', 'monitor-metric-topic-name', '0', 'KAFKA', '监控指标 Topic 名称', 20, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务监控指标的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT '003', 'snapshotBatchSize', '1', 'PERFORMANCE', '全量快照每批次处理的记录数', 10, 'INTEGER',
           CAST(NULL AS VARCHAR2(4000)), '关系型数据库取值范围为 100～500 条，默认 500 条。非关系型数据库不受此限制，系统将自动调整。' FROM dual
    UNION ALL
    SELECT '008', 'realtime-batch-enabled-database-types', '1', 'PERFORMANCE', '实时批量写入目标库类型', 20, 'CHECKBOX',
           q'!{"options":[{"value":"doris","label":"doris","description":"使用 HTTP Stream Load 批量写入数据。"},{"value":"oracle","label":"oracle","description":"使用 JDBC Batch 批量写入数据。"},{"value":"mysql","label":"mysql","description":"使用 JDBC Batch 批量写入数据。"}]}!',
           '指定实时新增数据时启用批量写入的目标数据库类型，至少选择一种。' FROM dual
    UNION ALL
    SELECT '004', 'raw-message-storage-strategy', '1', 'STORAGE', 'Kafka 原始消息存储策略', 10, 'RADIO',
           q'!{"options":[{"value":"NONE","label":"NONE","description":"不存储原始消息。"},{"value":"PLAIN","label":"PLAIN","description":"不压缩，直接存储原始文本。"},{"value":"COMPRESS","label":"COMPRESS","description":"压缩后存储，节省存储空间。","tag":"推荐","tagType":"success"}]}!',
           '指定 CDC_LOG_CORRECT 表中 Kafka 原始消息的存储方式。' FROM dual
    UNION ALL
    SELECT '005', 'tableRowDeleteStrategy', '1', 'STORAGE', '目标表数据删除策略', 20, 'RADIO',
           q'!{"options":[{"value":"DELETE","label":"DELETE","description":"删除目标表中的对应记录。"},{"value":"DELETE_FLAG","label":"DELETE_FLAG","description":"保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。","tag":"慎用","tagType":"warning"}]}!',
           '指定源表发生数据删除操作时，目标表对应数据的处理方式。' FROM dual
    UNION ALL
    SELECT '006', 'auto-create-table', '1', 'DDL', '自动创建目标表', 10, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '目标表不存在时，是否自动创建目标表。默认开启。' FROM dual
    UNION ALL
    SELECT '007', 'auto-expand-column-length', '1', 'DDL', '自动扩充字段长度', 20, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '多表合并时，是否自动扩充目标表字段长度。默认开启。' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG c ON c.ID_SERVER_CONFIG = e.id
   WHERE c.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> c_server
      OR c.CONFIG_KEY IS NULL
      OR c.CONFIG_KEY <> e.key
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
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE = '500';
  IF v_cnt <> 1 THEN
    fail('事务内 003 精确值不是字符串 500');
  END IF;

  SELECT COUNT(*) INTO v_bak_rows FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_bak_rows <> 8 THEN
    fail('事务内备份行数变化');
  END IF;
  SELECT COUNT(DISTINCT ID_SERVER_CONFIG) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('事务内备份主键不唯一');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG_BAK_R1
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE IS NOT NULL
     AND REGEXP_LIKE(CONFIG_VALUE, '^[0-9]+$')
     AND (LENGTH(NVL(LTRIM(CONFIG_VALUE, '0'), '0')) <> 3
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') < '100'
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') > '500');
  IF v_cnt <> 1 THEN
    fail('事务内备份 003 原值不再是纯整数越界');
  END IF;

  SELECT COUNT(*) INTO v_bak_mismatch
    FROM CDC_SERVER_CONFIG c
    LEFT JOIN CDC_SERVER_CONFIG_BAK_R1 b
      ON b.ID_SERVER_CONFIG = c.ID_SERVER_CONFIG
   WHERE b.ID_SERVER_CONFIG IS NULL
      OR (c.SERVER_ID IS NULL AND b.SERVER_ID IS NOT NULL)
      OR (c.SERVER_ID IS NOT NULL AND b.SERVER_ID IS NULL)
      OR c.SERVER_ID <> b.SERVER_ID
      OR (c.CONFIG_KEY IS NULL AND b.CONFIG_KEY IS NOT NULL)
      OR (c.CONFIG_KEY IS NOT NULL AND b.CONFIG_KEY IS NULL)
      OR c.CONFIG_KEY <> b.CONFIG_KEY
      OR (c.IS_EDITABLE IS NULL AND b.IS_EDITABLE IS NOT NULL)
      OR (c.IS_EDITABLE IS NOT NULL AND b.IS_EDITABLE IS NULL)
      OR c.IS_EDITABLE <> b.IS_EDITABLE
      OR (c.ID_SERVER_CONFIG <> '003' AND (
            (c.CONFIG_VALUE IS NULL AND b.CONFIG_VALUE IS NOT NULL)
            OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NULL)
            OR c.CONFIG_VALUE <> b.CONFIG_VALUE
          ));
  IF v_bak_mismatch <> 0 THEN
    fail('事务内备份非目标字段或其余七项值比对失败，异常行数=' || v_bak_mismatch);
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
  c_owner CONSTANT VARCHAR2(128) := 'CDC';
  c_server CONSTANT VARCHAR2(64) := 'Server001';
  v_cnt INTEGER;
  v_bad INTEGER;
  v_bak_mismatch INTEGER;
  v_bak_rows INTEGER;

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20006, '[SC-REDESIGN-DEV-S6] ' || p_msg);
  END;
BEGIN
  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('提交后身份核验失败');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1';
  IF v_cnt <> 1 THEN fail('提交后备份表不存在'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN fail('提交后备份表可见列数不是 6'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = c_owner AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND COLUMN_NAME IN ('ID_SERVER_CONFIG','SERVER_ID','CONFIG_DESC',
                         'CONFIG_KEY','CONFIG_VALUE','IS_EDITABLE');
  IF v_cnt <> 6 THEN fail('提交后备份表列名与预期不一致'); END IF;
  SELECT COUNT(*) INTO v_bak_rows FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_bak_rows <> 8 THEN fail('提交后备份行数不是 8'); END IF;
  SELECT COUNT(DISTINCT ID_SERVER_CONFIG) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN fail('提交后备份主键不唯一'); END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN fail('提交后配置总行数不是 8'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG WHERE SERVER_ID = c_server;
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
   WHERE LENGTHB(CONFIG_NAME) > 128 OR LENGTHB(CONFIG_DESC) > 1024
      OR (CONTROL_CONFIG IS NOT NULL AND LENGTHB(CONTROL_CONFIG) > 4000);
  IF v_cnt <> 0 THEN fail('提交后存在 LENGTHB 超限'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG c
   WHERE c.CATEGORY_ID IS NULL
      OR NOT EXISTS (SELECT 1 FROM CDC_SERVER_CONFIG_CATEGORY k WHERE k.CATEGORY_ID = c.CATEGORY_ID);
  IF v_cnt <> 0 THEN fail('提交后存在无效分类引用'); END IF;

  WITH exp(id, key, edit, cat, name, sort_no, ctype, cconfig, descr) AS (
    SELECT '001', 'server-log-topic-name', '0', 'KAFKA', '日志 Topic 名称', 10, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务运行日志的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT '002', 'monitor-metric-topic-name', '0', 'KAFKA', '监控指标 Topic 名称', 20, 'TEXT',
           CAST(NULL AS VARCHAR2(4000)), '用于上报中心端服务监控指标的 Kafka Topic。' FROM dual
    UNION ALL
    SELECT '003', 'snapshotBatchSize', '1', 'PERFORMANCE', '全量快照每批次处理的记录数', 10, 'INTEGER',
           CAST(NULL AS VARCHAR2(4000)), '关系型数据库取值范围为 100～500 条，默认 500 条。非关系型数据库不受此限制，系统将自动调整。' FROM dual
    UNION ALL
    SELECT '008', 'realtime-batch-enabled-database-types', '1', 'PERFORMANCE', '实时批量写入目标库类型', 20, 'CHECKBOX',
           q'!{"options":[{"value":"doris","label":"doris","description":"使用 HTTP Stream Load 批量写入数据。"},{"value":"oracle","label":"oracle","description":"使用 JDBC Batch 批量写入数据。"},{"value":"mysql","label":"mysql","description":"使用 JDBC Batch 批量写入数据。"}]}!',
           '指定实时新增数据时启用批量写入的目标数据库类型，至少选择一种。' FROM dual
    UNION ALL
    SELECT '004', 'raw-message-storage-strategy', '1', 'STORAGE', 'Kafka 原始消息存储策略', 10, 'RADIO',
           q'!{"options":[{"value":"NONE","label":"NONE","description":"不存储原始消息。"},{"value":"PLAIN","label":"PLAIN","description":"不压缩，直接存储原始文本。"},{"value":"COMPRESS","label":"COMPRESS","description":"压缩后存储，节省存储空间。","tag":"推荐","tagType":"success"}]}!',
           '指定 CDC_LOG_CORRECT 表中 Kafka 原始消息的存储方式。' FROM dual
    UNION ALL
    SELECT '005', 'tableRowDeleteStrategy', '1', 'STORAGE', '目标表数据删除策略', 20, 'RADIO',
           q'!{"options":[{"value":"DELETE","label":"DELETE","description":"删除目标表中的对应记录。"},{"value":"DELETE_FLAG","label":"DELETE_FLAG","description":"保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。","tag":"慎用","tagType":"warning"}]}!',
           '指定源表发生数据删除操作时，目标表对应数据的处理方式。' FROM dual
    UNION ALL
    SELECT '006', 'auto-create-table', '1', 'DDL', '自动创建目标表', 10, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '目标表不存在时，是否自动创建目标表。默认开启。' FROM dual
    UNION ALL
    SELECT '007', 'auto-expand-column-length', '1', 'DDL', '自动扩充字段长度', 20, 'SWITCH',
           CAST(NULL AS VARCHAR2(4000)), '多表合并时，是否自动扩充目标表字段长度。默认开启。' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG c ON c.ID_SERVER_CONFIG = e.id
   WHERE c.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> c_server
      OR c.CONFIG_KEY IS NULL
      OR c.CONFIG_KEY <> e.key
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
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE = '500';
  IF v_cnt <> 1 THEN fail('提交后 003 精确值不是字符串 500'); END IF;

  WITH expbak(id, sha) AS (
    SELECT '001', 'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20' FROM dual
    UNION ALL SELECT '002', '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2' FROM dual
    UNION ALL SELECT '003', 'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96' FROM dual
    UNION ALL SELECT '008', '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25' FROM dual
    UNION ALL SELECT '004', '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A' FROM dual
    UNION ALL SELECT '005', '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C' FROM dual
    UNION ALL SELECT '006', 'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66' FROM dual
    UNION ALL SELECT '007', '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM expbak e
    LEFT JOIN CDC_SERVER_CONFIG_BAK_R1 b ON b.ID_SERVER_CONFIG = e.id
   WHERE b.ID_SERVER_CONFIG IS NULL
      OR b.CONFIG_DESC IS NULL
      OR TRIM(b.CONFIG_DESC) IS NULL
      OR RAWTOHEX(STANDARD_HASH(b.CONFIG_DESC, 'SHA256')) <> e.sha;
  IF v_bad <> 0 THEN
    fail('提交后备份原说明摘要核对失败，异常行数=' || v_bad);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG_BAK_R1
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE IS NOT NULL
     AND REGEXP_LIKE(CONFIG_VALUE, '^[0-9]+$')
     AND (LENGTH(NVL(LTRIM(CONFIG_VALUE, '0'), '0')) <> 3
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') < '100'
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') > '500');
  IF v_cnt <> 1 THEN
    fail('提交后备份 003 原值不再是纯整数越界');
  END IF;

  SELECT COUNT(*) INTO v_bak_mismatch
    FROM CDC_SERVER_CONFIG c
    LEFT JOIN CDC_SERVER_CONFIG_BAK_R1 b
      ON b.ID_SERVER_CONFIG = c.ID_SERVER_CONFIG
   WHERE b.ID_SERVER_CONFIG IS NULL
      OR (c.SERVER_ID IS NULL AND b.SERVER_ID IS NOT NULL)
      OR (c.SERVER_ID IS NOT NULL AND b.SERVER_ID IS NULL)
      OR c.SERVER_ID <> b.SERVER_ID
      OR (c.CONFIG_KEY IS NULL AND b.CONFIG_KEY IS NOT NULL)
      OR (c.CONFIG_KEY IS NOT NULL AND b.CONFIG_KEY IS NULL)
      OR c.CONFIG_KEY <> b.CONFIG_KEY
      OR (c.IS_EDITABLE IS NULL AND b.IS_EDITABLE IS NOT NULL)
      OR (c.IS_EDITABLE IS NOT NULL AND b.IS_EDITABLE IS NULL)
      OR c.IS_EDITABLE <> b.IS_EDITABLE
      OR (c.ID_SERVER_CONFIG <> '003' AND (
            (c.CONFIG_VALUE IS NULL AND b.CONFIG_VALUE IS NOT NULL)
            OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NULL)
            OR c.CONFIG_VALUE <> b.CONFIG_VALUE
          ));
  IF v_bak_mismatch <> 0 THEN
    fail('提交后备份非目标字段或其余七项值比对失败，异常行数=' || v_bak_mismatch);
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

PROMPT === SERVER_CONFIG_REDESIGN_DB_PREPARE_001_DEV_MIGRATION_SUCCESS_MARKER ===
EXIT 0
