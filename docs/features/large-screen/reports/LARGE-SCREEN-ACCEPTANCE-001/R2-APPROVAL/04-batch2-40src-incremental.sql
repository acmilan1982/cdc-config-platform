-- =====================================================================
-- LARGE-SCREEN-ACCEPTANCE-001-R2  审批包 04 · 【40 源库滚动场景 · 增量】
-- 目标库：CDC/CDC@//192.168.174.65:1521/prod.enmotech.com
-- 执行账号：LSACC_R2（写入本 Schema 自有表）
-- 前置：已执行 01/02/03（首批 3 源库）
-- 作用：在首批基础上，增量补 37 个惰性源库（无今日流量），使源库列表达到 40 行、
--       触发大屏左侧源库列表溢出滚动（A08）。不改动核心指标与趋势数值。
--   新增：源库 R1S4..R1S40（机构4..机构40）、探针 R1C5..R1C41（启用）、
--         订阅 R1SUB3..R1SUB39（R1S_i → R1T1, 表 TAB_A）。
--   不新增：DIM_CUMULATIVE / DIM_DAILY 行（新源库今日流量为 0）。
-- 幂等：按 ID 判存，可重复执行不报主键冲突。
-- 影响：仅写 LSACC_R2 自有表；不触碰 CDC 现有数据。
-- 回滚：见脚本尾部注释（删除 R1S4..R1S40 / R1C5..R1C41 / R1SUB3..R1SUB39），
--       或整体 DROP USER LSACC_R2 CASCADE;。
-- 执行：sqlplus 'LSACC_R2/<pwd>@...' @04-batch2-40src-incremental.sql
-- 预期：见 README.md「40 源库场景 · 预期页面数值」。
-- 编码：脚本 UTF-8；执行时建议 NLS_LANG=AMERICAN_AMERICA.AL32UTF8
-- =====================================================================
SET PAGESIZE 200
SET LINESIZE 200
SET FEEDBACK ON
SET ECHO OFF
ALTER SESSION SET TIME_ZONE = '+08:00';

DECLARE
  v_exists NUMBER;
BEGIN
  FOR i IN 4..40 LOOP
    -- 源库（惰性，无今日流量）
    SELECT COUNT(*) INTO v_exists FROM CDC_DATA_SOURCE WHERE DATA_SOURCE_ID = 'R1S' || i;
    IF v_exists = 0 THEN
      INSERT INTO CDC_DATA_SOURCE
        (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT,
         DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME,
         DATA_SOURCE_CATEGORY, FG_ACTIVE)
      VALUES
        ('R1S' || i, '机构' || i, '源库' || i, '127.0.0.1', '1521',
         'r1_dummy', 'r1_dummy', 'ORACLE', 'r1service', 'source', '1');
    END IF;

    -- 探针（启用；ID = R1C5..R1C41 对应 i=4..40）
    SELECT COUNT(*) INTO v_exists FROM CDC_CLIENT_MULTIPLE WHERE CLIENT_ID = 'R1C' || (i + 1);
    IF v_exists = 0 THEN
      INSERT INTO CDC_CLIENT_MULTIPLE (CLIENT_ID, CLIENT_DESC, DATA_SOURCE_ID, FG_ACTIVE)
      VALUES ('R1C' || (i + 1), '探针' || i, 'R1S' || i, '1');
    END IF;

    -- 订阅（R1SUB3..R1SUB39：R1S_i 同步 TAB_A 到 R1T1）
    SELECT COUNT(*) INTO v_exists FROM CDC_DATA_SUBSCRIBE WHERE DATA_SUB_ID = 'R1SUB' || (i - 1);
    IF v_exists = 0 THEN
      INSERT INTO CDC_DATA_SUBSCRIBE
        (DATA_SUB_ID, DATA_FROM_SOURCE_ID, DATA_TO_SOURCE_ID, DATA_SOURCE_TABLE, FG_ACTIVE)
      VALUES
        ('R1SUB' || (i - 1), 'R1S' || i, 'R1T1', TO_CLOB('TAB_A'), '1');
    END IF;
  END LOOP;
  COMMIT;
END;
/

PROMPT ===== batch2 post-fixture row counts =====
SELECT 'CDC_DATA_SOURCE' AS TABLE_NAME, COUNT(*) AS CNT FROM CDC_DATA_SOURCE
UNION ALL SELECT 'CDC_CLIENT_MULTIPLE',           COUNT(*) FROM CDC_CLIENT_MULTIPLE
UNION ALL SELECT 'CDC_DATA_SUBSCRIBE',            COUNT(*) FROM CDC_DATA_SUBSCRIBE
UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW', COUNT(*) FROM CDC_STATS_CUMULATIVE_OVERVIEW
UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW',      COUNT(*) FROM CDC_STATS_DAILY_OVERVIEW
UNION ALL SELECT 'CDC_STATS_HOURLY_OVERVIEW',     COUNT(*) FROM CDC_STATS_HOURLY_OVERVIEW
UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE',      COUNT(*) FROM CDC_STATS_DIM_CUMULATIVE
UNION ALL SELECT 'CDC_STATS_DIM_DAILY',           COUNT(*) FROM CDC_STATS_DIM_DAILY
ORDER BY 1;

PROMPT ===== batch2 expected coverage inputs =====
SELECT
  (SELECT COUNT(*) FROM CDC_DATA_SOURCE WHERE LOWER(DATA_SOURCE_CATEGORY) = 'source')    AS SRC_CNT,
  (SELECT COUNT(*) FROM CDC_DATA_SOURCE WHERE LOWER(DATA_SOURCE_CATEGORY) = 'target')    AS TGT_CNT,
  (SELECT COUNT(*) FROM CDC_CLIENT_MULTIPLE WHERE FG_ACTIVE = '1')                       AS ACTIVE_CLIENT_CNT
FROM DUAL;

-- ---------------------------------------------------------------------
-- 回滚（如需撤销 40 源库增量，单独确认后执行）：
-- DELETE FROM CDC_DATA_SUBSCRIBE WHERE DATA_SUB_ID LIKE 'R1SUB%'
--   AND TO_NUMBER(REGEXP_SUBSTR(DATA_SUB_ID,'[0-9]+$')) BETWEEN 3 AND 39;
-- DELETE FROM CDC_CLIENT_MULTIPLE WHERE CLIENT_ID LIKE 'R1C%'
--   AND TO_NUMBER(REGEXP_SUBSTR(CLIENT_ID,'[0-9]+$')) BETWEEN 5 AND 41;
-- DELETE FROM CDC_DATA_SOURCE WHERE DATA_SOURCE_ID LIKE 'R1S%'
--   AND TO_NUMBER(REGEXP_SUBSTR(DATA_SOURCE_ID,'[0-9]+$')) BETWEEN 4 AND 40;
-- COMMIT;
-- ---------------------------------------------------------------------
EXIT
