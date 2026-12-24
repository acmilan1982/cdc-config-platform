-- ============================================================================
-- 任务：SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1
-- 文件：recovery.sql（开发库迁移恢复脚本与条件，R1 修订；仅生成未执行）
-- 状态：待复审；本文件不构成数据库写权限或执行授权。
-- 适用范围：仅针对本次开发库 192.168.174.65:1521/prod.enmotech.com
--           （DB_NAME/SERVICE_NAME/INSTANCE_NAME/CON_NAME 见下方身份核验）
--           的迁移现场。生产环境不得直接套用；生产恢复须按生产镜像、
--           身份和审批另行准备。
-- 备份依赖：开发库迁移 STEP0B 在任何原表变更前以 CTAS 生成并校验的
--           CDC.CDC_SERVER_CONFIG_BAK_R1（原表六列全部数据，含 CONFIG_VALUE）。
--           备份表仅供恢复读取，不得覆盖、删除、复用或整表覆盖回原表；
--           如缺失或结构、行数、主键、原说明摘要、003 原值不符即停止。
-- 使用原则：
--   1. 本文件按场景分为 A/B/C 三段。禁止整文件无差别执行；整文件执行
--      只会执行公共只读检查与场景 A，并在 EXIT 0 停止，不会执行 B/C。
--      如需执行 B 或 C，必须确认场景后仅复制对应段落为独立脚本执行。
--   2. A = DDL 部分完成（结构/注释未完整或状态不明）：只读诊断，停止；
--      结构回退（DROP 表/列/回退注释）须单独评审和授权，不自动删表删列。
--   3. B = DML 未提交（含失败自动回滚、尚未执行或原会话仍打开）：只读核对；
--      必须在新的独立会话执行，本段不执行 ROLLBACK 或任何写操作，未提交事务
--      由原迁移会话处理（原会话已断开时由 Oracle 自动回滚）。
--   4. C = DML 已提交：仅当现场仍匹配批准后像时，按 CTAS 备份还原 8 行原说明
--      及 003 原值，清除本轮五列展示初始化，删除本轮五条分类；不整表覆盖，
--      不恢复其他七个 CONFIG_VALUE，不覆盖后来人工修改；结构、注释保留，
--      不删表删列。若原 003 越界，恢复后的版本兼容性风险需另行评估和审批。
-- 参数与校验（仅场景 C）：
--   - 不使用外部参数文件，不通过绑定参数传入原 CONFIG_DESC；原说明与 003
--     原值仅从 CTAS 备份 CDC_SERVER_CONFIG_BAK_R1 读取，且不输出其原文。
--   - 执行前先在独立只读块核验身份及备份表存在，再提示输入确认词；确认词
--     为空、仅空白或不是 DML_COMMITTED 时停止，不执行任何写入。
--   - 主事务前校验现场匹配批准后像：分类、展示字段、003 精确值、其他七个
--     值及非目标字段与备份一致；任一不符即 ROLLBACK/退出，不进行恢复写入。
-- 失败处理：WHENEVER SQLERROR/OSERROR 退出并 ROLLBACK；各场景设置
--       SET EXITCOMMIT OFF，正常 EXIT 0 不顺带提交；仅场景 C 在事务内校验
--       通过后显式 COMMIT，提交后独立只读复查。
-- ============================================================================

-- ============================================================================
-- 场景 A：DDL 部分完成（只读诊断，停止；不执行任何 DDL/DML）
-- 说明：以下包含公共只读检查与 A 场景诊断，结束后 EXIT 0。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 200
SET TRIMSPOOL ON
SET AUTOCOMMIT OFF
SET EXITCOMMIT OFF
WHENEVER OSERROR EXIT 2 ROLLBACK
WHENEVER SQLERROR EXIT 3 ROLLBACK

PROMPT ============================================================
PROMPT RECOVERY SCENARIO A - DDL_PARTIAL READ-ONLY DIAGNOSIS
PROMPT ============================================================
DECLARE
  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20201, '[SC-REDESIGN-REC-A] ' || p_msg);
  END;
BEGIN
  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('身份或环境与本次开发库不符，停止');
  END IF;
END;
/

SELECT USER AS SESSION_USER,
       SYS_CONTEXT('USERENV','CURRENT_SCHEMA') AS CURRENT_SCHEMA,
       SYS_CONTEXT('USERENV','DB_NAME') AS DB_NAME,
       SYS_CONTEXT('USERENV','SERVICE_NAME') AS SERVICE_NAME,
       SYS_CONTEXT('USERENV','INSTANCE_NAME') AS INSTANCE_NAME,
       SYS_CONTEXT('USERENV','CON_NAME') AS CON_NAME
  FROM dual;

SELECT 'CATEGORY_TABLE_COUNT' AS CHECK_NAME, COUNT(*) AS CNT
  FROM ALL_TABLES WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
UNION ALL
SELECT 'CATEGORY_COLUMN_COUNT', COUNT(*)
  FROM ALL_TAB_COLS WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
   AND HIDDEN_COLUMN = 'NO'
UNION ALL
SELECT 'CONFIG_NEW_COLUMN_COUNT', COUNT(*)
  FROM ALL_TAB_COLS WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG'
   AND HIDDEN_COLUMN = 'NO'
   AND COLUMN_NAME IN ('CATEGORY_ID','CONFIG_NAME','SORT_NO','CONTROL_TYPE','CONTROL_CONFIG')
UNION ALL
SELECT 'CONFIG_VISIBLE_COLUMN_COUNT', COUNT(*)
  FROM ALL_TAB_COLS WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG'
   AND HIDDEN_COLUMN = 'NO'
UNION ALL
SELECT 'BACKUP_TABLE_COUNT', COUNT(*)
  FROM ALL_TABLES WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
UNION ALL
SELECT 'BACKUP_VISIBLE_COLUMN_COUNT', COUNT(*)
  FROM ALL_TAB_COLS WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
   AND HIDDEN_COLUMN = 'NO';

SELECT TABLE_NAME, COLUMN_NAME, COMMENTS
  FROM ALL_COL_COMMENTS
 WHERE OWNER = 'CDC'
   AND TABLE_NAME IN ('CDC_SERVER_CONFIG_CATEGORY','CDC_SERVER_CONFIG')
 ORDER BY TABLE_NAME, COLUMN_NAME;

PROMPT -- 若 CDC_SERVER_CONFIG_CATEGORY 尚不存在，上一条查询不会引用该表，安全；
PROMPT -- 按 DDL_PARTIAL 停止，不建对象、不删对象、不补注释，提交人工评审。
PROMPT -- CTAS 备份 CDC_SERVER_CONFIG_BAK_R1 应已在任何原表变更前完成并保留；
PROMPT -- 本段只查询字典，不读取备份数据值，也不删除或覆盖备份。

PROMPT --- SCENARIO A STOP: 不执行任何修改；结构回退/补齐需单独评审和授权 ---
EXIT 0

-- ============================================================================
-- 场景 B：DML 未提交（只读核对；不执行写操作）
-- 使用方式：必须在新的独立会话执行。仅当确认 DDL 与注释已完成且 DML 尚未
-- 提交（含失败自动回滚、尚未执行或原会话仍打开）时，复制本段为独立脚本
-- 执行（或手动逐句执行本段）。不要与场景 C 同时执行。
-- 说明：本段不代替原迁移会话回滚；未提交事务由原会话处理。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 200
SET TRIMSPOOL ON
SET AUTOCOMMIT OFF
SET EXITCOMMIT OFF
WHENEVER OSERROR EXIT 2 ROLLBACK
WHENEVER SQLERROR EXIT 3 ROLLBACK

PROMPT ============================================================
PROMPT RECOVERY SCENARIO B - DML_UNCOMMITTED READ-ONLY CHECK
PROMPT ============================================================
DECLARE
  v_cnt INTEGER;
  v_bad INTEGER;

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20202, '[SC-REDESIGN-REC-B] ' || p_msg);
  END;
BEGIN
  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('身份或环境与本次开发库不符，停止');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1';
  IF v_cnt <> 1 THEN
    fail('CTAS 备份表 CDC_SERVER_CONFIG_BAK_R1 不存在，停止核实');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('CTAS 备份表可见列数不是 6，停止核实');
  END IF;
  EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM CDC_SERVER_CONFIG_BAK_R1' INTO v_cnt;
  IF v_cnt <> 8 THEN
    fail('CTAS 备份表行数不是 8，停止核实');
  END IF;
  EXECUTE IMMEDIATE 'SELECT COUNT(DISTINCT ID_SERVER_CONFIG) FROM CDC_SERVER_CONFIG_BAK_R1' INTO v_cnt;
  IF v_cnt <> 8 THEN
    fail('CTAS 备份表主键不完整或不唯一，停止核实');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY';
  IF v_cnt <> 1 THEN
    fail('分类表不存在，属 DDL_PARTIAL，请按场景 A 停止并重新评估');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
     AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 3 THEN
    fail('分类表可见列数不是 3，属 DDL_PARTIAL，请按场景 A 停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG' AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 11 THEN
    fail('CDC_SERVER_CONFIG 可见列数不是 11，属 DDL_PARTIAL，请按场景 A 停止');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 0 THEN
    fail('已存在已提交分类行，疑似 DML 已提交，请按场景 C 处理');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CATEGORY_ID IS NOT NULL OR CONFIG_NAME IS NOT NULL OR SORT_NO IS NOT NULL
      OR CONTROL_TYPE IS NOT NULL OR CONTROL_CONFIG IS NOT NULL;
  IF v_cnt <> 0 THEN
    fail('已存在已提交展示元数据，疑似 DML 已提交，请按场景 C 处理');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = 'Server001'
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE IS NOT NULL
     AND REGEXP_LIKE(CONFIG_VALUE, '^[0-9]+))
     AND (LENGTH(NVL(LTRIM(CONFIG_VALUE, '0'), '0')) <> 3
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') < '100'
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') > '500');
  IF v_cnt <> 1 THEN
    fail('未提交场景下 003 不是预期的纯整数越界原值，请重新评估场景');
  END IF;

  WITH exp(id, len, sha) AS (
    SELECT '001', 24, 'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20' FROM dual
    UNION ALL SELECT '002', 24, '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2' FROM dual
    UNION ALL SELECT '003', 195, 'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96' FROM dual
    UNION ALL SELECT '004', 188, '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A' FROM dual
    UNION ALL SELECT '005', 246, '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C' FROM dual
    UNION ALL SELECT '006', 43, 'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66' FROM dual
    UNION ALL SELECT '007', 63, '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097' FROM dual
    UNION ALL SELECT '008', 265, '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG c ON c.ID_SERVER_CONFIG = e.id
   WHERE c.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> 'Server001'
      OR c.CONFIG_DESC IS NULL
      OR TRIM(c.CONFIG_DESC) IS NULL
      OR LENGTHB(c.CONFIG_DESC) <> e.len
      OR RAWTOHEX(STANDARD_HASH(c.CONFIG_DESC, 'SHA256')) <> e.sha;
  IF v_bad <> 0 THEN
    fail('当前 CONFIG_DESC 与原始备份镜像不一致或已提交初始化，异常行数=' || v_bad
         || '，停止并重新评估场景');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('配置总行数不是 8，停止核实');
  END IF;

  DBMS_OUTPUT.PUT_LINE('SCENARIO_B_READONLY_OK: 独立会话未检测到已提交 DML。');
  DBMS_OUTPUT.PUT_LINE('诊断限定在新独立会话；本段不执行 ROLLBACK 或任何写操作。');
  DBMS_OUTPUT.PUT_LINE('若原迁移会话仍存活，未提交事务由原会话处理并执行 ROLLBACK；若原会话已断开，Oracle 已自动回滚。');
  DBMS_OUTPUT.PUT_LINE('回滚后请重新执行只读核对，确认结构与备份仍完整并另行审批重跑。');
END;
/

PROMPT --- SCENARIO B STOP: 只读核对完成；不在本会话执行回滚写操作 ---
EXIT 0

-- ============================================================================
-- 场景 C：DML 已提交（受控恢复；单事务 + 显式 COMMIT）
-- 使用方式：仅当确认 DDL/注释完整且本轮初始化已提交时，复制本段为独立
-- 脚本执行；须已获单独恢复授权。原说明与 003 原值来自 CTAS 备份
-- CDC_SERVER_CONFIG_BAK_R1，不使用外部参数文件。
-- 警告：本段会恢复本轮说明/展示字段并删除五条分类行；在任何现场不符、
-- 备份不符、确认无效或后来修改时停止，不进行写入。
-- ============================================================================
SET ECHO OFF
SET VERIFY OFF
SET FEEDBACK ON
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 300
SET PAGESIZE 200
SET TRIMSPOOL ON
SET AUTOCOMMIT OFF
SET EXITCOMMIT OFF
WHENEVER OSERROR EXIT 2 ROLLBACK
WHENEVER SQLERROR EXIT 3 ROLLBACK

PROMPT ============================================================
PROMPT RECOVERY SCENARIO C - PRE-PROMPT IDENTITY / BACKUP CHECK (READ-ONLY)
PROMPT ============================================================
DECLARE
  v_cnt INTEGER;

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20203, '[SC-REDESIGN-REC-C] ' || p_msg);
  END;
BEGIN
  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('身份或环境与本次开发库不符，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1';
  IF v_cnt <> 1 THEN
    fail('CTAS 备份表 CDC_SERVER_CONFIG_BAK_R1 不存在，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('CTAS 备份表可见列数不是 6，停止');
  END IF;
END;
/

SET DEFINE ON
ACCEPT CONFIRM_RECOVERY CHAR DEFAULT ' ' PROMPT '仅当确认执行 DML_COMMITTED 恢复时输入 DML_COMMITTED：'
VARIABLE P_CONFIRM VARCHAR2(64)
BEGIN
  :P_CONFIRM := '&CONFIRM_RECOVERY';
END;
/
SET DEFINE OFF

PROMPT ============================================================
PROMPT RECOVERY SCENARIO C - DML_COMMITTED RESTORE (SINGLE TRANSACTION)
PROMPT ============================================================
DECLARE
  c_server CONSTANT VARCHAR2(128) := 'Server001';
  v_cnt INTEGER;
  v_bad INTEGER;
  v_orig_003 VARCHAR2(4000);

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20203, '[SC-REDESIGN-REC-C] ' || p_msg);
  END;

  PROCEDURE restore_target(
    p_id IN VARCHAR2,
    p_key IN VARCHAR2,
    p_edit IN VARCHAR2,
    p_cat IN VARCHAR2,
    p_name IN VARCHAR2,
    p_sort IN NUMBER,
    p_ctype IN VARCHAR2,
    p_cconfig IN VARCHAR2,
    p_init_desc IN VARCHAR2,
    p_len IN NUMBER,
    p_sha IN VARCHAR2,
    p_is_003 IN NUMBER
  ) IS
    v_bak_cnt INTEGER;
    v_orig_desc VARCHAR2(4000);
    v_orig_val VARCHAR2(4000);
    v_sha VARCHAR2(64);
    v_norm VARCHAR2(4000);
  BEGIN
    SELECT COUNT(*) INTO v_bak_cnt
      FROM CDC_SERVER_CONFIG_BAK_R1
     WHERE ID_SERVER_CONFIG = p_id
       AND SERVER_ID = c_server
       AND CONFIG_KEY = p_key
       AND IS_EDITABLE = p_edit;
    IF v_bak_cnt <> 1 THEN
      fail('CTAS 备份中目标行不唯一或字段不一致: ' || p_id);
    END IF;
    SELECT CONFIG_DESC, CONFIG_VALUE
      INTO v_orig_desc, v_orig_val
      FROM CDC_SERVER_CONFIG_BAK_R1
     WHERE ID_SERVER_CONFIG = p_id
       AND SERVER_ID = c_server
       AND CONFIG_KEY = p_key
       AND IS_EDITABLE = p_edit;
    IF v_orig_desc IS NULL OR TRIM(v_orig_desc) IS NULL THEN
      fail('CTAS 备份中原说明为空: ' || p_id);
    END IF;
    IF LENGTHB(v_orig_desc) <> p_len THEN
      fail('CTAS 备份中原说明长度与批准基线不符: ' || p_id);
    END IF;
    SELECT RAWTOHEX(STANDARD_HASH(v_orig_desc, 'SHA256')) INTO v_sha FROM dual;
    IF v_sha IS NULL OR v_sha <> p_sha THEN
      fail('CTAS 备份中原说明 SHA-256 与批准基线不符: ' || p_id);
    END IF;

    IF p_is_003 = 1 THEN
      IF v_orig_val IS NULL OR TRIM(v_orig_val) IS NULL
         OR NOT REGEXP_LIKE(v_orig_val, '^[0-9]+) THEN) THEN
        fail('CTAS 备份中 003 原值不是纯整数，停止');
      END IF;
      v_norm := NVL(LTRIM(v_orig_val, '0'), '0');
      IF LENGTH(v_norm) = 3 AND v_norm >= '100' AND v_norm <= '500' THEN
        fail('CTAS 备份中 003 原值并非越界值，与本次修正后像不符，停止');
      END IF;
      UPDATE CDC_SERVER_CONFIG
         SET CATEGORY_ID = NULL,
             CONFIG_NAME = NULL,
             SORT_NO = NULL,
             CONTROL_TYPE = NULL,
             CONTROL_CONFIG = NULL,
             CONFIG_DESC = v_orig_desc,
             CONFIG_VALUE = v_orig_val
       WHERE ID_SERVER_CONFIG = p_id
         AND SERVER_ID = c_server
         AND CONFIG_KEY = p_key
         AND IS_EDITABLE = p_edit
         AND CATEGORY_ID = p_cat
         AND CONFIG_NAME = p_name
         AND SORT_NO = p_sort
         AND CONTROL_TYPE = p_ctype
         AND ((CONTROL_CONFIG IS NULL AND p_cconfig IS NULL)
              OR (CONTROL_CONFIG IS NOT NULL AND p_cconfig IS NOT NULL
                  AND CONTROL_CONFIG = p_cconfig))
         AND CONFIG_DESC = p_init_desc
         AND CONFIG_VALUE = '500';
      IF SQL%ROWCOUNT <> 1 THEN
        fail('003 恢复更新未恰好命中一行（现场变化或后来修改）: ' || p_id);
      END IF;
      v_orig_003 := v_orig_val;
    ELSE
      UPDATE CDC_SERVER_CONFIG
         SET CATEGORY_ID = NULL,
             CONFIG_NAME = NULL,
             SORT_NO = NULL,
             CONTROL_TYPE = NULL,
             CONTROL_CONFIG = NULL,
             CONFIG_DESC = v_orig_desc
       WHERE ID_SERVER_CONFIG = p_id
         AND SERVER_ID = c_server
         AND CONFIG_KEY = p_key
         AND IS_EDITABLE = p_edit
         AND CATEGORY_ID = p_cat
         AND CONFIG_NAME = p_name
         AND SORT_NO = p_sort
         AND CONTROL_TYPE = p_ctype
         AND ((CONTROL_CONFIG IS NULL AND p_cconfig IS NULL)
              OR (CONTROL_CONFIG IS NOT NULL AND p_cconfig IS NOT NULL
                  AND CONTROL_CONFIG = p_cconfig))
         AND CONFIG_DESC = p_init_desc
         AND ((CONFIG_VALUE IS NULL AND v_orig_val IS NULL)
              OR (CONFIG_VALUE IS NOT NULL AND v_orig_val IS NOT NULL
                  AND CONFIG_VALUE = v_orig_val));
      IF SQL%ROWCOUNT <> 1 THEN
        fail('恢复更新未恰好命中一行（现场变化或后来修改）: ' || p_id);
      END IF;
    END IF;
  END;

  PROCEDURE delete_category(
    p_id IN VARCHAR2,
    p_name IN VARCHAR2,
    p_sort IN NUMBER
  ) IS
  BEGIN
    DELETE FROM CDC_SERVER_CONFIG_CATEGORY
     WHERE CATEGORY_ID = p_id
       AND CATEGORY_NAME = p_name
       AND SORT_NO = p_sort;
    IF SQL%ROWCOUNT <> 1 THEN
      fail('分类恢复删除未恰好命中一行（现场变化或后来修改）: ' || p_id);
    END IF;
  END;
BEGIN
  v_orig_003 := NULL;

  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('身份或环境与本次开发库不符，停止');
  END IF;
  IF :P_CONFIRM IS NULL
     OR TRIM(:P_CONFIRM) IS NULL
     OR TRIM(:P_CONFIRM) <> 'DML_COMMITTED' THEN
    fail('未确认 DML_COMMITTED 场景（含空白确认），停止；本段不执行任何写入');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 6 THEN
    fail('CTAS 备份表可见列数不是 6，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
     AND HIDDEN_COLUMN = 'NO'
     AND COLUMN_NAME IN ('ID_SERVER_CONFIG','SERVER_ID','CONFIG_DESC',
                         'CONFIG_KEY','CONFIG_VALUE','IS_EDITABLE');
  IF v_cnt <> 6 THEN
    fail('CTAS 备份表列名与本轮六列不符，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('CTAS 备份表行数不是 8，停止');
  END IF;
  SELECT COUNT(DISTINCT ID_SERVER_CONFIG) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('CTAS 备份表主键不完整或不唯一，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG_BAK_R1
   WHERE ID_SERVER_CONFIG IS NULL
      OR SERVER_ID IS NULL OR SERVER_ID <> c_server
      OR CONFIG_KEY IS NULL
      OR IS_EDITABLE IS NULL;
  IF v_cnt <> 0 THEN
    fail('CTAS 备份表存在空主键、非中心端归属或目标字段为空，停止');
  END IF;

  WITH exp(id, len, sha) AS (
    SELECT '001', 24, 'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20' FROM dual
    UNION ALL SELECT '002', 24, '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2' FROM dual
    UNION ALL SELECT '003', 195, 'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96' FROM dual
    UNION ALL SELECT '004', 188, '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A' FROM dual
    UNION ALL SELECT '005', 246, '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C' FROM dual
    UNION ALL SELECT '006', 43, 'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66' FROM dual
    UNION ALL SELECT '007', 63, '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097' FROM dual
    UNION ALL SELECT '008', 265, '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG_BAK_R1 b ON b.ID_SERVER_CONFIG = e.id
   WHERE b.ID_SERVER_CONFIG IS NULL
      OR b.SERVER_ID IS NULL
      OR b.SERVER_ID <> c_server
      OR b.CONFIG_DESC IS NULL
      OR TRIM(b.CONFIG_DESC) IS NULL
      OR LENGTHB(b.CONFIG_DESC) <> e.len
      OR RAWTOHEX(STANDARD_HASH(b.CONFIG_DESC, 'SHA256')) <> e.sha;
  IF v_bad <> 0 THEN
    fail('CTAS 备份原说明与批准基线不符，异常行数=' || v_bad || '，停止');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG_BAK_R1
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE IS NOT NULL
     AND REGEXP_LIKE(CONFIG_VALUE, '^[0-9]+))
     AND (LENGTH(NVL(LTRIM(CONFIG_VALUE, '0'), '0')) <> 3
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') < '100'
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') > '500');
  IF v_cnt <> 1 THEN
    fail('CTAS 备份中 003 原值不是唯一纯整数越界值，停止');
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TABLES WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY';
  IF v_cnt <> 1 THEN
    fail('分类表不存在，属 DDL_PARTIAL，停止并转场景 A');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
     AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 3 THEN
    fail('分类表可见列数不是 3，结构未完整，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM ALL_TAB_COLS
   WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG' AND HIDDEN_COLUMN = 'NO';
  IF v_cnt <> 11 THEN
    fail('配置表可见列数不是 11，结构未完整，停止');
  END IF;

  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER;
  IF v_cnt <> 1 THEN
    fail('CDC_SERVER 不是唯一中心端，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER WHERE SERVER_ID = c_server;
  IF v_cnt <> 1 THEN
    fail('中心端不是 Server001，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('配置总行数不是 8，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID IS NULL OR SERVER_ID <> c_server;
  IF v_cnt <> 0 THEN
    fail('存在空归属或非 Server001 归属，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 5 THEN
    fail('分类行数不是 5，现场不是本轮已提交初始化状态，停止');
  END IF;
  SELECT COUNT(DISTINCT CATEGORY_ID) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 5 THEN
    fail('分类主键不唯一，现场不是本轮已提交初始化状态，停止');
  END IF;

  WITH exp(id, key, edit, cat, name, sort_no, ctype, cconfig, init_descr) AS (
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
    LEFT JOIN CDC_SERVER_CONFIG_BAK_R1 b ON b.ID_SERVER_CONFIG = e.id
   WHERE c.ID_SERVER_CONFIG IS NULL
      OR b.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL OR c.SERVER_ID <> c_server
      OR c.CONFIG_KEY IS NULL OR c.CONFIG_KEY <> e.key
      OR c.IS_EDITABLE IS NULL OR c.IS_EDITABLE <> e.edit
      OR b.SERVER_ID IS NULL OR b.SERVER_ID <> c_server
      OR b.CONFIG_KEY IS NULL OR b.CONFIG_KEY <> e.key
      OR b.IS_EDITABLE IS NULL OR b.IS_EDITABLE <> e.edit
      OR c.SERVER_ID <> b.SERVER_ID
      OR c.CONFIG_KEY <> b.CONFIG_KEY
      OR c.IS_EDITABLE <> b.IS_EDITABLE
      OR c.CATEGORY_ID IS NULL OR c.CATEGORY_ID <> e.cat
      OR c.CONFIG_NAME IS NULL OR c.CONFIG_NAME <> e.name
      OR c.SORT_NO IS NULL OR c.SORT_NO <> e.sort_no
      OR c.CONTROL_TYPE IS NULL OR c.CONTROL_TYPE <> e.ctype
      OR ((c.CONTROL_CONFIG IS NULL AND e.cconfig IS NOT NULL)
          OR (c.CONTROL_CONFIG IS NOT NULL AND e.cconfig IS NULL)
          OR (c.CONTROL_CONFIG IS NOT NULL AND e.cconfig IS NOT NULL
              AND c.CONTROL_CONFIG <> e.cconfig))
      OR c.CONFIG_DESC IS NULL OR c.CONFIG_DESC <> e.init_descr
      OR (e.id = '003' AND (c.CONFIG_VALUE IS NULL OR c.CONFIG_VALUE <> '500'))
      OR (e.id <> '003' AND
          ((c.CONFIG_VALUE IS NULL AND b.CONFIG_VALUE IS NOT NULL)
           OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NULL)
           OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NOT NULL
               AND c.CONFIG_VALUE <> b.CONFIG_VALUE)));
  IF v_bad <> 0 THEN
    fail('现场不是本轮已提交后像、存在后来修改或非目标字段/其他七个值变化，异常行数=' || v_bad || '，停止');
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
      OR c.CATEGORY_NAME IS NULL OR c.CATEGORY_NAME <> e.name
      OR c.SORT_NO IS NULL OR c.SORT_NO <> e.sort_no;
  IF v_bad <> 0 THEN
    fail('分类现场不是本轮初始化状态或存在后来修改，异常行数=' || v_bad || '，停止');
  END IF;

  restore_target('001', 'server-log-topic-name', '0',
                 'KAFKA', '日志 Topic 名称', 10, 'TEXT',
                 CAST(NULL AS VARCHAR2(4000)),
                 '用于上报中心端服务运行日志的 Kafka Topic。',
                 24, 'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20', 0);
  restore_target('002', 'monitor-metric-topic-name', '0',
                 'KAFKA', '监控指标 Topic 名称', 20, 'TEXT',
                 CAST(NULL AS VARCHAR2(4000)),
                 '用于上报中心端服务监控指标的 Kafka Topic。',
                 24, '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2', 0);
  restore_target('003', 'snapshotBatchSize', '1',
                 'PERFORMANCE', '全量快照每批次处理的记录数', 10, 'INTEGER',
                 CAST(NULL AS VARCHAR2(4000)),
                 '关系型数据库取值范围为 100～500 条，默认 500 条。非关系型数据库不受此限制，系统将自动调整。',
                 195, 'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96', 1);
  restore_target('008', 'realtime-batch-enabled-database-types', '1',
                 'PERFORMANCE', '实时批量写入目标库类型', 20, 'CHECKBOX',
                 q'!{"options":[{"value":"doris","label":"doris","description":"使用 HTTP Stream Load 批量写入数据。"},{"value":"oracle","label":"oracle","description":"使用 JDBC Batch 批量写入数据。"},{"value":"mysql","label":"mysql","description":"使用 JDBC Batch 批量写入数据。"}]}!',
                 '指定实时新增数据时启用批量写入的目标数据库类型，至少选择一种。',
                 265, '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25', 0);
  restore_target('004', 'raw-message-storage-strategy', '1',
                 'STORAGE', 'Kafka 原始消息存储策略', 10, 'RADIO',
                 q'!{"options":[{"value":"NONE","label":"NONE","description":"不存储原始消息。"},{"value":"PLAIN","label":"PLAIN","description":"不压缩，直接存储原始文本。"},{"value":"COMPRESS","label":"COMPRESS","description":"压缩后存储，节省存储空间。","tag":"推荐","tagType":"success"}]}!',
                 '指定 CDC_LOG_CORRECT 表中 Kafka 原始消息的存储方式。',
                 188, '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A', 0);
  restore_target('005', 'tableRowDeleteStrategy', '1',
                 'STORAGE', '目标表数据删除策略', 20, 'RADIO',
                 q'!{"options":[{"value":"DELETE","label":"DELETE","description":"删除目标表中的对应记录。"},{"value":"DELETE_FLAG","label":"DELETE_FLAG","description":"保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。","tag":"慎用","tagType":"warning"}]}!',
                 '指定源表发生数据删除操作时，目标表对应数据的处理方式。',
                 246, '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C', 0);
  restore_target('006', 'auto-create-table', '1',
                 'DDL', '自动创建目标表', 10, 'SWITCH',
                 CAST(NULL AS VARCHAR2(4000)),
                 '目标表不存在时，是否自动创建目标表。默认开启。',
                 43, 'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66', 0);
  restore_target('007', 'auto-expand-column-length', '1',
                 'DDL', '自动扩充字段长度', 20, 'SWITCH',
                 CAST(NULL AS VARCHAR2(4000)),
                 '多表合并时，是否自动扩充目标表字段长度。默认开启。',
                 63, '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097', 0);

  delete_category('KAFKA', 'Kafka 通道配置', 10);
  delete_category('PERFORMANCE', '快照与写入性能', 20);
  delete_category('STORAGE', '数据存储与删除策略', 30);
  delete_category('DDL', '表结构自动化', 40);
  delete_category('OTHER', '其他配置', 90);

  -- In-transaction recheck before explicit COMMIT.
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN
    fail('事务内配置总行数不是 8');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID IS NULL OR SERVER_ID <> c_server
      OR CATEGORY_ID IS NOT NULL OR CONFIG_NAME IS NOT NULL OR SORT_NO IS NOT NULL
      OR CONTROL_TYPE IS NOT NULL OR CONTROL_CONFIG IS NOT NULL;
  IF v_cnt <> 0 THEN
    fail('事务内仍有空归属、非中心端归属或本轮字段未清空');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 0 THEN
    fail('事务内分类表未清空');
  END IF;

  WITH exp(id, len, sha) AS (
    SELECT '001', 24, 'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20' FROM dual
    UNION ALL SELECT '002', 24, '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2' FROM dual
    UNION ALL SELECT '003', 195, 'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96' FROM dual
    UNION ALL SELECT '004', 188, '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A' FROM dual
    UNION ALL SELECT '005', 246, '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C' FROM dual
    UNION ALL SELECT '006', 43, 'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66' FROM dual
    UNION ALL SELECT '007', 63, '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097' FROM dual
    UNION ALL SELECT '008', 265, '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG c ON c.ID_SERVER_CONFIG = e.id
   WHERE c.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> c_server
      OR c.CONFIG_DESC IS NULL
      OR TRIM(c.CONFIG_DESC) IS NULL
      OR LENGTHB(c.CONFIG_DESC) <> e.len
      OR RAWTOHEX(STANDARD_HASH(c.CONFIG_DESC, 'SHA256')) <> e.sha;
  IF v_bad <> 0 THEN
    fail('事务内原说明恢复核对失败，异常行数=' || v_bad);
  END IF;

  SELECT COUNT(*) INTO v_bad
    FROM CDC_SERVER_CONFIG c
    LEFT JOIN CDC_SERVER_CONFIG_BAK_R1 b ON b.ID_SERVER_CONFIG = c.ID_SERVER_CONFIG
   WHERE b.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL OR b.SERVER_ID IS NULL OR c.SERVER_ID <> b.SERVER_ID
      OR c.CONFIG_KEY IS NULL OR b.CONFIG_KEY IS NULL OR c.CONFIG_KEY <> b.CONFIG_KEY
      OR c.IS_EDITABLE IS NULL OR b.IS_EDITABLE IS NULL OR c.IS_EDITABLE <> b.IS_EDITABLE
      OR (c.CONFIG_VALUE IS NULL AND b.CONFIG_VALUE IS NOT NULL)
      OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NULL)
      OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NOT NULL
          AND c.CONFIG_VALUE <> b.CONFIG_VALUE);
  IF v_bad <> 0 THEN
    fail('事务内目标字段或配置值与 CTAS 备份不一致，异常行数=' || v_bad);
  END IF;

  IF v_orig_003 IS NULL THEN
    fail('事务内 003 原值恢复标记为空，停止');
  END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = c_server
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE IS NOT NULL
     AND REGEXP_LIKE(CONFIG_VALUE, '^[0-9]+))
     AND (LENGTH(NVL(LTRIM(CONFIG_VALUE, '0'), '0')) <> 3
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') < '100'
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') > '500');
  IF v_cnt <> 1 THEN
    fail('事务内 003 原值恢复或越界特性核对失败');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('事务内 CTAS 备份表行数不是 8，停止');
  END IF;
  SELECT COUNT(DISTINCT ID_SERVER_CONFIG) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN
    fail('事务内 CTAS 备份表主键不完整或不唯一，停止');
  END IF;

  DBMS_OUTPUT.PUT_LINE('DML_COMMITTED_RESTORE_IN_TX_VERIFY_OK');
  DBMS_OUTPUT.PUT_LINE('WARNING: 003 CONFIG_VALUE 已按备份恢复为原始越界纯整数（未打印具体值）；恢复后超出新版本 100～500 范围，版本兼容性风险需另行评估和审批。');
  DBMS_OUTPUT.PUT_LINE('CTAS 备份表 CDC_SERVER_CONFIG_BAK_R1 保留，不删除；结构回退须另行评审和授权。');
END;
/

PROMPT ============================================================
PROMPT EXPLICIT COMMIT (ONLY AFTER IN-TX VERIFY OK)
PROMPT ============================================================
COMMIT;

PROMPT ============================================================
PROMPT POST-COMMIT READ-ONLY VERIFICATION
PROMPT ============================================================
DECLARE
  v_cnt INTEGER;
  v_bad INTEGER;

  PROCEDURE fail(p_msg IN VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20204, '[SC-REDESIGN-REC-C-POST] ' || p_msg);
  END;
BEGIN
  IF USER <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') <> 'CDC'
     OR SYS_CONTEXT('USERENV', 'DB_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'SERVICE_NAME') <> 'prod.enmotech.com'
     OR SYS_CONTEXT('USERENV', 'INSTANCE_NAME') <> 'prod'
     OR SYS_CONTEXT('USERENV', 'CON_NAME') <> 'prod' THEN
    fail('提交后身份或环境核验失败');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG;
  IF v_cnt <> 8 THEN fail('提交后配置总行数不是 8'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID IS NULL OR SERVER_ID <> 'Server001';
  IF v_cnt <> 0 THEN fail('提交后存在空归属或非 Server001 归属'); END IF;
  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE CATEGORY_ID IS NOT NULL OR CONFIG_NAME IS NOT NULL OR SORT_NO IS NOT NULL
      OR CONTROL_TYPE IS NOT NULL OR CONTROL_CONFIG IS NOT NULL;
  IF v_cnt <> 0 THEN fail('提交后仍有本轮字段未清空'); END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_CATEGORY;
  IF v_cnt <> 0 THEN fail('提交后分类表未清空'); END IF;

  WITH exp(id, len, sha) AS (
    SELECT '001', 24, 'DFA9159B9632895DE7D76D4D0E5AAFA765336E8498E019EA5E3A08D4D591FA20' FROM dual
    UNION ALL SELECT '002', 24, '762A815D79B6F99F5FE7A805C1A26969F332F3B06F9EE2C3E74D919CF1DDFCF2' FROM dual
    UNION ALL SELECT '003', 195, 'E4AE7AAEEF85E0989CBB434A7AB54410F8561BB0CD782940C9478C9C4AEBAE96' FROM dual
    UNION ALL SELECT '004', 188, '8EA5E22FEB08D5D44B0DFE161FD1FA42443E6C079AA8F0935222AE2D04A0857A' FROM dual
    UNION ALL SELECT '005', 246, '31958F9F6839E1CD5661FCF911C954F64A62B5ED7B4918950F0FC5202670D24C' FROM dual
    UNION ALL SELECT '006', 43, 'BAA6D6533CD542D82E28DB5FFFC13594979D8337A6258303C0FCF3B5FD31FD66' FROM dual
    UNION ALL SELECT '007', 63, '4B383B898ADA32A8BCDFE2429A13801AAEC7F9E010178D67139FC7256403A097' FROM dual
    UNION ALL SELECT '008', 265, '612871FA81EED9D067D73AD249E0BA4B047008584DCA4A7FD8FB72DB2CC97B25' FROM dual
  )
  SELECT COUNT(*) INTO v_bad
    FROM exp e
    LEFT JOIN CDC_SERVER_CONFIG c ON c.ID_SERVER_CONFIG = e.id
   WHERE c.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL
      OR c.SERVER_ID <> 'Server001'
      OR c.CONFIG_DESC IS NULL
      OR TRIM(c.CONFIG_DESC) IS NULL
      OR LENGTHB(c.CONFIG_DESC) <> e.len
      OR RAWTOHEX(STANDARD_HASH(c.CONFIG_DESC, 'SHA256')) <> e.sha;
  IF v_bad <> 0 THEN
    fail('提交后原说明恢复核对失败，异常行数=' || v_bad);
  END IF;

  SELECT COUNT(*) INTO v_bad
    FROM CDC_SERVER_CONFIG c
    LEFT JOIN CDC_SERVER_CONFIG_BAK_R1 b ON b.ID_SERVER_CONFIG = c.ID_SERVER_CONFIG
   WHERE b.ID_SERVER_CONFIG IS NULL
      OR c.SERVER_ID IS NULL OR b.SERVER_ID IS NULL OR c.SERVER_ID <> b.SERVER_ID
      OR c.CONFIG_KEY IS NULL OR b.CONFIG_KEY IS NULL OR c.CONFIG_KEY <> b.CONFIG_KEY
      OR c.IS_EDITABLE IS NULL OR b.IS_EDITABLE IS NULL OR c.IS_EDITABLE <> b.IS_EDITABLE
      OR (c.CONFIG_VALUE IS NULL AND b.CONFIG_VALUE IS NOT NULL)
      OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NULL)
      OR (c.CONFIG_VALUE IS NOT NULL AND b.CONFIG_VALUE IS NOT NULL
          AND c.CONFIG_VALUE <> b.CONFIG_VALUE);
  IF v_bad <> 0 THEN
    fail('提交后目标字段或配置值与 CTAS 备份不一致，异常行数=' || v_bad);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM CDC_SERVER_CONFIG
   WHERE ID_SERVER_CONFIG = '003'
     AND SERVER_ID = 'Server001'
     AND CONFIG_KEY = 'snapshotBatchSize'
     AND IS_EDITABLE = '1'
     AND CONFIG_VALUE IS NOT NULL
     AND REGEXP_LIKE(CONFIG_VALUE, '^[0-9]+))
     AND (LENGTH(NVL(LTRIM(CONFIG_VALUE, '0'), '0')) <> 3
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') < '100'
          OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') > '500');
  IF v_cnt <> 1 THEN
    fail('提交后 003 原值恢复或越界特性核对失败');
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN fail('提交后 CTAS 备份表行数不是 8'); END IF;
  SELECT COUNT(DISTINCT ID_SERVER_CONFIG) INTO v_cnt FROM CDC_SERVER_CONFIG_BAK_R1;
  IF v_cnt <> 8 THEN fail('提交后 CTAS 备份表主键不完整或不唯一'); END IF;

  DBMS_OUTPUT.PUT_LINE('DML_COMMITTED_RESTORE_POST_COMMIT_VERIFY_OK');
  DBMS_OUTPUT.PUT_LINE('WARNING: 003 CONFIG_VALUE 维持恢复后的原始越界纯整数（未打印具体值）；版本兼容性风险需另行评估和审批。');
  DBMS_OUTPUT.PUT_LINE('CTAS 备份表 CDC_SERVER_CONFIG_BAK_R1 保留，不删除；结构回退须另行评审和授权。');
END;
/

PROMPT === SERVER_CONFIG_REDESIGN_DB_PREPARE_001_RECOVERY_DML_COMMITTED_SUCCESS_MARKER ===
EXIT 0
