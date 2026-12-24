-- ============================================================================
-- 任务：SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1
-- 文件：verify_readonly.sql（迁移前只读检查独立入口）
-- 用途：仅在迁移前执行阶段 0 与阶段 1 只读查询；不引用尚未创建的
--       CDC_SERVER_CONFIG_CATEGORY、五个新列或备份表。
-- 约束：绝不输出 CONFIG_VALUE 或 CONFIG_DESC 原文；003、008 仅在查询内部
--       聚合判断合法性并只返回计数与原因类别。禁止使用 SELECT *。
--       脚本不含连接命令或密码。
-- 执行边界：本文件只读；不执行 DDL/DML/CTAS/匿名块/过程调用。
--       迁移后检查使用独立文件 verify_post_readonly.sql，本文件不会落入后检。
--       正常退出不提交（SET AUTOCOMMIT OFF + SET EXITCOMMIT OFF），任何
--       SQL/OS 错误非零退出，末尾断言失败时不打印成功标志。
-- ============================================================================
SET ECHO OFF
SET DEFINE OFF
SET FEEDBACK OFF
SET HEADING ON
SET PAGESIZE 200
SET LINESIZE 400
SET LONG 4000
SET LONGCHUNKSIZE 4000
SET TRIMSPOOL ON
SET COLSEP '|'
SET AUTOCOMMIT OFF
SET EXITCOMMIT OFF
WHENEVER OSERROR EXIT 2 ROLLBACK
WHENEVER SQLERROR EXIT 3 ROLLBACK

PROMPT ============================================================
PROMPT PHASE 0 - IDENTITY / ENVIRONMENT / OBJECT PRESENCE
PROMPT ============================================================
SELECT USER AS SESSION_USER,
       SYS_CONTEXT('USERENV','CURRENT_SCHEMA') AS CURRENT_SCHEMA,
       SYS_CONTEXT('USERENV','DB_NAME') AS DB_NAME,
       SYS_CONTEXT('USERENV','SERVICE_NAME') AS SERVICE_NAME,
       SYS_CONTEXT('USERENV','INSTANCE_NAME') AS INSTANCE_NAME,
       SYS_CONTEXT('USERENV','CON_NAME') AS CON_NAME,
       SYS_CONTEXT('USERENV','SERVER_HOST') AS SERVER_HOST
  FROM dual;

SELECT o.OWNER, o.OBJECT_NAME, o.OBJECT_TYPE, o.STATUS
  FROM ALL_OBJECTS o
 WHERE o.OWNER = 'CDC'
   AND o.OBJECT_NAME IN ('CDC_SERVER',
                         'CDC_SERVER_CONFIG',
                         'CDC_SERVER_CONFIG_CATEGORY',
                         'CDC_SERVER_CONFIG_BAK_R1')
 ORDER BY o.OBJECT_NAME, o.OBJECT_TYPE;

SELECT 'CDC_SERVER_TABLE' AS CHECK_NAME, COUNT(*) AS CNT
  FROM ALL_TABLES
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER'
UNION ALL
SELECT 'CDC_SERVER_CONFIG_TABLE', COUNT(*)
  FROM ALL_TABLES
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG'
UNION ALL
SELECT 'CDC_SERVER_CONFIG_CATEGORY_TABLE', COUNT(*)
  FROM ALL_TABLES
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
UNION ALL
SELECT 'CDC_SERVER_CONFIG_BAK_R1_TABLE', COUNT(*)
  FROM ALL_TABLES
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_BAK_R1'
UNION ALL
SELECT 'TARGET_CATEGORY_COLUMN_COUNT', COUNT(*)
  FROM ALL_TAB_COLS
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG_CATEGORY'
UNION ALL
SELECT 'TARGET_NEW_CONFIG_COLUMN_COUNT', COUNT(*)
  FROM ALL_TAB_COLS
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG'
   AND COLUMN_NAME IN ('CATEGORY_ID','CONFIG_NAME','SORT_NO','CONTROL_TYPE','CONTROL_CONFIG');

PROMPT ============================================================
PROMPT PHASE 1 - PRE-MIGRATION READ-ONLY CHECKS (OLD OBJECTS ONLY)
PROMPT ============================================================
PROMPT -- 1.1 旧列定义（默认值单列查询以避免 LONG 拼接限制）
SELECT COLUMN_ID, COLUMN_NAME, DATA_TYPE, DATA_LENGTH, CHAR_LENGTH, CHAR_USED, NULLABLE
  FROM ALL_TAB_COLUMNS
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG'
 ORDER BY COLUMN_ID;

SELECT COLUMN_NAME, DATA_DEFAULT
  FROM ALL_TAB_COLUMNS
 WHERE OWNER = 'CDC' AND TABLE_NAME = 'CDC_SERVER_CONFIG'
 ORDER BY COLUMN_ID;

SELECT TABLE_NAME, COMMENTS
  FROM ALL_TAB_COMMENTS
 WHERE OWNER = 'CDC' AND TABLE_NAME IN ('CDC_SERVER','CDC_SERVER_CONFIG')
 ORDER BY TABLE_NAME;

SELECT TABLE_NAME, COLUMN_NAME, COMMENTS
  FROM ALL_COL_COMMENTS
 WHERE OWNER = 'CDC' AND TABLE_NAME IN ('CDC_SERVER','CDC_SERVER_CONFIG')
 ORDER BY TABLE_NAME, COLUMN_NAME;

PROMPT -- 1.2 约束与约束列
SELECT c.CONSTRAINT_NAME, c.CONSTRAINT_TYPE, c.GENERATED, c.STATUS, c.VALIDATED,
       c.SEARCH_CONDITION_VC,
       cc.POSITION, cc.COLUMN_NAME
  FROM ALL_CONSTRAINTS c
  LEFT JOIN ALL_CONS_COLUMNS cc
    ON cc.OWNER = c.OWNER
   AND cc.TABLE_NAME = c.TABLE_NAME
   AND cc.CONSTRAINT_NAME = c.CONSTRAINT_NAME
 WHERE c.OWNER = 'CDC'
   AND c.TABLE_NAME IN ('CDC_SERVER','CDC_SERVER_CONFIG')
 ORDER BY c.TABLE_NAME, c.CONSTRAINT_NAME, cc.POSITION;

PROMPT -- 1.3 索引
SELECT i.TABLE_NAME, i.INDEX_NAME, i.UNIQUENESS, i.INDEX_TYPE, i.STATUS,
       ic.COLUMN_NAME, ic.COLUMN_POSITION
  FROM ALL_INDEXES i
  LEFT JOIN ALL_IND_COLUMNS ic
    ON ic.INDEX_OWNER = i.OWNER
   AND ic.INDEX_NAME = i.INDEX_NAME
 WHERE i.OWNER = 'CDC'
   AND i.TABLE_NAME IN ('CDC_SERVER','CDC_SERVER_CONFIG')
 ORDER BY i.TABLE_NAME, i.INDEX_NAME, ic.COLUMN_POSITION;

PROMPT -- 1.4 触发器与依赖对象
SELECT 'TRIGGER_COUNT' AS CHECK_NAME, COUNT(*) AS CNT
  FROM ALL_TRIGGERS
 WHERE OWNER = 'CDC' AND TABLE_NAME IN ('CDC_SERVER','CDC_SERVER_CONFIG')
UNION ALL
SELECT 'DEPENDENCY_COUNT', COUNT(*)
  FROM ALL_DEPENDENCIES
 WHERE REFERENCED_OWNER = 'CDC'
   AND REFERENCED_NAME IN ('CDC_SERVER','CDC_SERVER_CONFIG');

PROMPT -- 1.5 数据完整性（只统计，不输出任何配置值）
SELECT (SELECT COUNT(*) FROM CDC_SERVER) AS SERVER_ROWS,
       (SELECT COUNT(DISTINCT SERVER_ID) FROM CDC_SERVER) AS SERVER_DISTINCT_IDS,
       (SELECT COUNT(*) FROM CDC_SERVER_CONFIG) AS CONFIG_ROWS,
       (SELECT COUNT(DISTINCT ID_SERVER_CONFIG) FROM CDC_SERVER_CONFIG) AS CONFIG_DISTINCT_PKS,
       (SELECT COUNT(*) FROM CDC_SERVER_CONFIG WHERE CONFIG_KEY IS NULL OR TRIM(CONFIG_KEY) IS NULL) AS NULL_OR_BLANK_KEY,
       (SELECT COUNT(*) FROM CDC_SERVER_CONFIG WHERE SERVER_ID IS NULL OR TRIM(SERVER_ID) IS NULL) AS NULL_OR_BLANK_SERVER,
       (SELECT COUNT(*) FROM CDC_SERVER_CONFIG c WHERE NOT EXISTS (SELECT 1 FROM CDC_SERVER s WHERE s.SERVER_ID = c.SERVER_ID)) AS ORPHAN_SERVER_ROWS
  FROM dual;

SELECT 'DUP_SERVER_KEY_ROWS' AS CHECK_NAME, COUNT(*) AS CNT
  FROM (SELECT SERVER_ID, CONFIG_KEY
          FROM CDC_SERVER_CONFIG
         GROUP BY SERVER_ID, CONFIG_KEY
        HAVING COUNT(*) > 1)
UNION ALL
SELECT 'DUP_GLOBAL_KEY_ROWS', COUNT(*)
  FROM (SELECT CONFIG_KEY
          FROM CDC_SERVER_CONFIG
         GROUP BY CONFIG_KEY
        HAVING COUNT(*) > 1)
UNION ALL
SELECT 'LEGACY_008_KEY_ROWS', COUNT(*)
  FROM CDC_SERVER_CONFIG
 WHERE CONFIG_KEY = 'realtime-insert-batch-enabled-database-types'
UNION ALL
SELECT 'OLD_KEY_008_KEY_ROWS', COUNT(*)
  FROM CDC_SERVER_CONFIG
 WHERE CONFIG_KEY = 'realtime-batch-enabled-database-types';

PROMPT -- 1.6 配置键分布、归属与主键映射（不输出 CONFIG_VALUE/CONFIG_DESC 原文）
SELECT CONFIG_KEY, COUNT(*) AS ROW_CNT
  FROM CDC_SERVER_CONFIG
 GROUP BY CONFIG_KEY
 ORDER BY CONFIG_KEY;

SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_KEY, IS_EDITABLE,
       CASE WHEN CONFIG_DESC IS NULL THEN 1 ELSE 0 END AS DESC_IS_NULL,
       CASE WHEN CONFIG_DESC IS NOT NULL AND TRIM(CONFIG_DESC) IS NULL THEN 1 ELSE 0 END AS DESC_IS_BLANK,
       LENGTHB(CONFIG_DESC) AS DESC_BYTES,
       (LENGTH(CONFIG_DESC) - LENGTH(REPLACE(CONFIG_DESC, CHR(10), ''))) AS LF_COUNT,
       (LENGTH(CONFIG_DESC) - LENGTH(REPLACE(CONFIG_DESC, CHR(13), ''))) AS CR_COUNT,
       RAWTOHEX(STANDARD_HASH(CONFIG_DESC, 'SHA256')) AS DESC_SHA256
  FROM CDC_SERVER_CONFIG
 ORDER BY ID_SERVER_CONFIG;

PROMPT -- 1.7 003 兼容性：只输出匹配数、有效性与原因类别（禁止输出原值/规范化结果）
WITH src AS (
  SELECT CASE
           WHEN CONFIG_VALUE IS NULL THEN NULL
           ELSE REGEXP_REPLACE(CONFIG_VALUE, '^[[:space:]]+|[[:space:]]+$', '')
         END AS tv,
         CONFIG_VALUE AS raw_value
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'snapshotBatchSize'
),
t2 AS (
  SELECT raw_value, tv,
         CASE WHEN tv IS NOT NULL AND REGEXP_LIKE(tv, '^[0-9]+$') THEN 1 ELSE 0 END AS is_digits,
         LTRIM(NVL(tv, ''), '0') AS raw_sig
    FROM src
),
t3 AS (
  SELECT raw_value, tv, is_digits,
         CASE WHEN raw_sig IS NULL THEN '0' ELSE raw_sig END AS sig
    FROM t2
),
t4 AS (
  SELECT raw_value, tv, is_digits, sig,
         CASE
           WHEN raw_value IS NULL OR tv IS NULL THEN 'NULL_OR_BLANK'
           WHEN is_digits = 0 THEN 'FORMAT_ERROR'
           WHEN LENGTH(sig) <> 3 THEN 'OUT_OF_RANGE'
           WHEN sig < '100' OR sig > '500' THEN 'OUT_OF_RANGE'
           WHEN raw_value <> tv OR tv <> sig THEN 'VALID_NORMALIZABLE'
           ELSE 'VALID_CANONICAL'
         END AS class_code,
         CASE WHEN raw_value IS NOT NULL AND tv IS NOT NULL AND raw_value <> tv THEN 1 ELSE 0 END AS ws_pad,
         CASE WHEN is_digits = 1 AND tv IS NOT NULL AND tv <> sig THEN 1 ELSE 0 END AS leading_zero
    FROM t3
)
SELECT 'SNAPSHOT_BATCH_SIZE_003' AS CHECK_NAME,
       COUNT(*) AS MATCHING_ROWS,
       CASE WHEN COUNT(*) = 0 THEN 1 ELSE 0 END AS MISSING_ROW,
       NVL(SUM(CASE WHEN class_code = 'VALID_CANONICAL' THEN 1 ELSE 0 END), 0) AS VALID_CANONICAL,
       NVL(SUM(CASE WHEN class_code = 'VALID_NORMALIZABLE' THEN 1 ELSE 0 END), 0) AS VALID_NORMALIZABLE,
       NVL(SUM(CASE WHEN class_code = 'NULL_OR_BLANK' THEN 1 ELSE 0 END), 0) AS NULL_OR_BLANK,
       NVL(SUM(CASE WHEN class_code = 'FORMAT_ERROR' THEN 1 ELSE 0 END), 0) AS FORMAT_ERROR,
       NVL(SUM(CASE WHEN class_code = 'OUT_OF_RANGE' THEN 1 ELSE 0 END), 0) AS OUT_OF_RANGE,
       NVL(SUM(ws_pad), 0) AS WHITESPACE_PADDED,
       NVL(SUM(leading_zero), 0) AS LEADING_ZERO
  FROM t4;

PROMPT -- 1.8 008 兼容性：保留首尾/连续空 token；只输出计数与原因类别
WITH src AS (
  SELECT ID_SERVER_CONFIG AS rid, CONFIG_VALUE AS raw_value
    FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY = 'realtime-batch-enabled-database-types'
),
base AS (
  SELECT rid, raw_value,
         CASE WHEN raw_value IS NULL OR TRIM(raw_value) IS NULL THEN 1 ELSE 0 END AS blank_raw
    FROM src
),
bounds AS (
  SELECT rid, raw_value,
         LENGTH(raw_value) AS raw_len,
         LENGTH(raw_value) - LENGTH(REPLACE(raw_value, ',', '')) + 1 AS token_cnt
    FROM base
   WHERE blank_raw = 0
),
tok AS (
  SELECT b.rid, b.raw_value,
         SUBSTR(
           b.raw_value,
           CASE WHEN LEVEL = 1 THEN 1 ELSE INSTR(b.raw_value, ',', 1, LEVEL - 1) + 1 END,
           CASE WHEN INSTR(b.raw_value, ',', 1, LEVEL) = 0
                THEN LENGTH(b.raw_value) + 1
                ELSE INSTR(b.raw_value, ',', 1, LEVEL)
           END
           - CASE WHEN LEVEL = 1 THEN 1 ELSE INSTR(b.raw_value, ',', 1, LEVEL - 1) + 1 END
         ) AS token
    FROM bounds b
  CONNECT BY LEVEL <= b.token_cnt
         AND PRIOR b.rid = b.rid
         AND PRIOR SYS_GUID() IS NOT NULL
),
tnorm AS (
  SELECT rid, raw_value, token,
         CASE WHEN token IS NULL OR TRIM(token) IS NULL THEN NULL ELSE LOWER(TRIM(token)) END AS nt
    FROM tok
),
flags AS (
  SELECT rid, raw_value, token, nt,
         CASE WHEN token IS NULL OR TRIM(token) IS NULL THEN 1 ELSE 0 END AS empty_tok,
         CASE WHEN token IS NOT NULL AND TRIM(token) IS NOT NULL
                   AND LOWER(TRIM(token)) NOT IN ('doris','oracle','mysql') THEN 1 ELSE 0 END AS unknown_tok
    FROM tnorm
),
per_row AS (
  SELECT rid, raw_value,
         MAX(empty_tok) AS has_empty,
         MAX(unknown_tok) AS has_unknown,
         MAX(CASE WHEN nt = 'doris' THEN 1 ELSE 0 END) AS has_doris,
         MAX(CASE WHEN nt = 'oracle' THEN 1 ELSE 0 END) AS has_oracle,
         MAX(CASE WHEN nt = 'mysql' THEN 1 ELSE 0 END) AS has_mysql
    FROM flags
   GROUP BY rid, raw_value
),
canon AS (
  SELECT p.rid, p.raw_value, p.has_empty, p.has_unknown,
         RTRIM(
           CASE WHEN p.has_doris = 1 THEN 'doris,' ELSE '' END ||
           CASE WHEN p.has_oracle = 1 THEN 'oracle,' ELSE '' END ||
           CASE WHEN p.has_mysql = 1 THEN 'mysql,' ELSE '' END,
           ','
         ) AS canon_str
    FROM per_row p
),
row_class AS (
  SELECT b.rid,
         CASE
           WHEN b.blank_raw = 1 THEN 'NULL_OR_BLANK'
           WHEN NVL(c.has_empty, 0) = 1 THEN 'INVALID_EMPTY_TOKEN'
           WHEN NVL(c.has_unknown, 0) = 1 THEN 'INVALID_UNKNOWN_TYPE'
           WHEN b.raw_value = c.canon_str THEN 'VALID_CANONICAL'
           ELSE 'VALID_NORMALIZABLE'
         END AS class_code,
         NVL(c.has_empty, 0) AS has_empty,
         NVL(c.has_unknown, 0) AS has_unknown
    FROM base b
    LEFT JOIN canon c ON c.rid = b.rid
)
SELECT 'REALTIME_BATCH_DATABASE_TYPES_008' AS CHECK_NAME,
       COUNT(*) AS MATCHING_ROWS,
       CASE WHEN COUNT(*) = 0 THEN 1 ELSE 0 END AS MISSING_ROW,
       NVL(SUM(CASE WHEN class_code = 'VALID_CANONICAL' THEN 1 ELSE 0 END), 0) AS VALID_CANONICAL,
       NVL(SUM(CASE WHEN class_code = 'VALID_NORMALIZABLE' THEN 1 ELSE 0 END), 0) AS VALID_NORMALIZABLE,
       NVL(SUM(CASE WHEN class_code = 'NULL_OR_BLANK' THEN 1 ELSE 0 END), 0) AS NULL_OR_BLANK,
       NVL(SUM(has_empty), 0) AS EMPTY_TOKEN_ROWS,
       NVL(SUM(has_unknown), 0) AS UNKNOWN_TYPE_ROWS,
       NVL(SUM(CASE WHEN class_code = 'INVALID_EMPTY_TOKEN' THEN 1 ELSE 0 END), 0) AS INVALID_EMPTY_TOKEN_ROWS,
       NVL(SUM(CASE WHEN class_code = 'INVALID_UNKNOWN_TYPE' THEN 1 ELSE 0 END), 0) AS INVALID_UNKNOWN_TYPE_ROWS
  FROM row_class;

PROMPT ============================================================
PROMPT PRE-CHECK ASSERTION (FAILS WITH SQL ERROR BEFORE MARKER)
PROMPT 预期：8 行/8 键/唯一 Server001；003 唯一纯整数 OUT_OF_RANGE；
PROMPT 008 实际 Key 唯一且为 VALID_CANONICAL 或 VALID_NORMALIZABLE。
PROMPT ============================================================
WITH c AS (
  SELECT (SELECT COUNT(*) FROM CDC_SERVER) AS server_rows,
         (SELECT COUNT(*) FROM CDC_SERVER WHERE SERVER_ID = 'Server001') AS server001_entity_rows,
         (SELECT COUNT(*) FROM CDC_SERVER_CONFIG) AS config_rows,
         (SELECT COUNT(*) FROM CDC_SERVER_CONFIG WHERE SERVER_ID = 'Server001') AS server001_rows,
         (SELECT COUNT(DISTINCT ID_SERVER_CONFIG) FROM CDC_SERVER_CONFIG) AS distinct_pks,
         (SELECT COUNT(DISTINCT CONFIG_KEY) FROM CDC_SERVER_CONFIG) AS distinct_keys,
         (SELECT COUNT(*) FROM CDC_SERVER_CONFIG WHERE CONFIG_KEY = 'realtime-insert-batch-enabled-database-types') AS legacy_008,
         (SELECT COUNT(*) FROM CDC_SERVER_CONFIG WHERE CONFIG_KEY = 'snapshotBatchSize') AS k003_rows,
         (SELECT COUNT(*) FROM CDC_SERVER_CONFIG
           WHERE CONFIG_KEY = 'snapshotBatchSize'
             AND CONFIG_VALUE IS NOT NULL
             AND REGEXP_LIKE(CONFIG_VALUE, '^[0-9]+$')
             AND (LENGTH(NVL(LTRIM(CONFIG_VALUE, '0'), '0')) <> 3
                  OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') < '100'
                  OR NVL(LTRIM(CONFIG_VALUE, '0'), '0') > '500')) AS k003_pure_out_of_range,
         (SELECT COUNT(*) FROM CDC_SERVER_CONFIG WHERE CONFIG_KEY = 'realtime-batch-enabled-database-types') AS k008_rows,
         (SELECT COUNT(*) FROM CDC_SERVER_CONFIG
           WHERE CONFIG_KEY = 'realtime-batch-enabled-database-types'
             AND CONFIG_VALUE IS NOT NULL
             AND REGEXP_LIKE(CONFIG_VALUE,
                   '^[[:space:]]*(doris|oracle|mysql)[[:space:]]*(,[[:space:]]*(doris|oracle|mysql)[[:space:]]*)*$',
                   'i')) AS k008_valid
    FROM dual
)
SELECT CASE
         WHEN 1 / CASE
                WHEN c.server_rows = 1
                 AND c.server001_entity_rows = 1
                 AND c.config_rows = 8
                 AND c.server001_rows = 8
                 AND c.distinct_pks = 8
                 AND c.distinct_keys = 8
                 AND c.legacy_008 = 0
                 AND c.k003_rows = 1
                 AND c.k003_pure_out_of_range = 1
                 AND c.k008_rows = 1
                 AND c.k008_valid = 1
                THEN 1 ELSE 0 END = 1
         THEN 'PRE_CHECK_ASSERT_OK'
         ELSE 'UNEXPECTED'
       END AS ASSERT_RESULT
  FROM c;

PROMPT === VERIFY_READONLY_PRE_SUCCESS_MARKER ===
EXIT 0
