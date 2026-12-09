-- =====================================================================
-- LARGE-SCREEN-ACCEPTANCE-001-R1 · §12.2 写操作审批清单（PROPOSED — 尚未执行）
-- 目标：开发 Oracle 19c（service prod.enmotech.com, Schema CDC）与开发 Kafka。
-- 说明：本文件仅为待审批方案，未执行。所有口令占位由批准时人工提供，不提交真实口令。
-- 执行前提：负责人 (1) 提供开发 Kafka Broker 地址；(2) 明确批准对应部分。
-- =====================================================================


-- =====================================================================
-- PART A · Kafka 路径（条件：需 Broker 地址）
-- 仅用于 A01/A02/A03/A04/A12 与 §1.3 抽样。非 SQL，列出将执行的操作：
--   A-1 创建唯一命名单分区测试 Topic（示例名 ls-acc-r1-<YYYYMMDDHHMI>）：
--       kafka-topics.sh --bootstrap-server <BROKER> --create \
--         --topic ls-acc-r1-<YYYYMMDDHHMI> --partitions 1 --replication-factor 1
--       （若 Broker 禁用自动建 Topic，则由创建命令显式建；replication 依据 Broker 集群而定）
--   A-2 仅向该测试 Topic 发送合成日志（不向 cdc.sync.server.logs.v1 追加）。
--   A-3 抽样/验收消费仅手动分配分区 0、关闭自动提交、记录起止位点；不加入现有消费组。
--   A-4 收尾：kafka-topics.sh --bootstrap-server <BROKER> --delete --topic ls-acc-r1-<...>
-- 影响：仅新增/删除独立测试 Topic；不触碰既有 Topic、保留策略、消费组位点、生产环境。
-- =====================================================================


-- =====================================================================
-- PART B · Oracle：LARGE_SCREEN_KAFKA_STATS 任务配置行（先行必需）
-- 连接：CDC/****@//192.168.174.65:1521/prod.enmotech.com
-- 目的：解除真实消费因任务配置缺失而暂停（代码 KafkaStatsConfigLoader 缺失即抛异常）。
-- 影响：新增 1 行；不改动既有 LARGE_SCREEN_STATS 行。
-- =====================================================================
INSERT INTO CDC_STATS_TASK_CONFIG
  (TASK_CODE, TASK_NAME, ENABLED, BATCH_SIZE, CREATE_TIME, UPDATE_TIME, UPDATED_BY)
VALUES
  ('LARGE_SCREEN_KAFKA_STATS', '大屏 Kafka 增量统计（验收）', 1, 10, SYSDATE, SYSDATE, 'LS-ACC-R1');
COMMIT;

-- 回滚（恢复“无此行”原状态）：
-- DELETE FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
-- COMMIT;


-- =====================================================================
-- PART C · Oracle：A07/A09/A10 隔离测试数据（方案 A：专用 Schema LSACC）
--   ★ 修订版 R1-C3（2026-12-09）· 仅审批材料，未执行任何操作 ★
--
--   本版按负责人第 2 轮四项要求修订：
--     (1) C-1/C-13：取消 UNLIMITED TABLESPACE，改为 USERS 表空间 50M 小额配额；
--         8090 启动不再用命令行口令，改用 0600 临时属性文件（口令服务器本地随机生成，
--         清理时删除，不发送给负责人）。
--     (2) C-3：R1T1 类别改为大写 'TARGET'，R1T2~R1T5 保持小写 'target'，用于验证 A09
--         的 `LOWER(DATA_SOURCE_CATEGORY)='target'` 大小写兼容。
--     (3) C-10/C-12：R1T1/R1T2/R1T3 当日成功/错误/总量改为 30/10/40、25/5/30、25/5/30；
--         使目标维度、源维度、当日总表三者均为 80 成功 / 20 错误 / 100 条。
--     (4) C-6~C-12：统一用“上海时间基准 CURRENT_DATE”生成夹具日期/近七日/更新时间，
--         不再固定 2026-12-09 13:xx；当前小时与未来 null 按“实际请求时刻”断言；
--         并补充 CTAS 后必填列与各表 INSERT 列的核对结果（C-2c / C-2b）。
--     (5) 第 3 轮定点修订：C-3 按实际列名/类型为 CDC_DATA_SOURCE 的 8 个必填列补齐合成值；
--         C-2b 改为逐列核对 INSERT 是否覆盖 CDC 实际必填列（ALL_TAB_COLUMNS）；
--         C-14 用请求前后上海时间独立判定当前小时、成功率数值比较、未来小时断言 count 存在且为 null；
--         C-17 删除 PART B 清理项，仅清理本轮新建的 LSACC 与临时进程/文件。
--
--   依赖权限（已只读确认存在）：CREATE USER / ALTER USER / DROP USER / GRANT /
--     GRANT ANY PRIVILEGE / CREATE SESSION / CREATE TABLE。
--   已核实（2026-12-09 只读）：CDC 默认表空间 USERS、临时表空间 TEMP；
--     SESSIONTIMEZONE=+08:00，SYSDATE 与上海时间一致；LSACC 不存在（ALL_USERS 计数 0）。
--   目标：不修改 CDC 现有数据；用独立后端进程（8090，数据源指向 LSACC）经真实
--         /api/large-screen/dashboard 校验。
--   A07/A09/A10 只读 8 张表，不读 CDC_STATS_TASK_CONFIG，故可独立推进，不依赖 PART B/Kafka。
-- =====================================================================


-- ---- C-0 前置（连接 CDC；只读快照 + 固定上海会话时区；不改状态） ----
ALTER SESSION SET TIME_ZONE = '+08:00';   -- 仅会话级，用于后续日期/时间按上海
SELECT COUNT(*) AS LSACC_EXISTS FROM ALL_USERS WHERE UPPER(USERNAME) = 'LSACC';   -- 期望 0

-- C-0a 清理前 CDC 8 表行数基线（用于清理后逐表核对；期望与 C-11 无关，仅记录原值）
SELECT 'CDC_DATA_SOURCE' AS TABLE_NAME, COUNT(*) AS CNT FROM CDC.CDC_DATA_SOURCE
UNION ALL SELECT 'CDC_CLIENT_MULTIPLE',           COUNT(*) FROM CDC.CDC_CLIENT_MULTIPLE
UNION ALL SELECT 'CDC_DATA_SUBSCRIBE',            COUNT(*) FROM CDC.CDC_DATA_SUBSCRIBE
UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW', COUNT(*) FROM CDC.CDC_STATS_CUMULATIVE_OVERVIEW
UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW',      COUNT(*) FROM CDC.CDC_STATS_DAILY_OVERVIEW
UNION ALL SELECT 'CDC_STATS_HOURLY_OVERVIEW',     COUNT(*) FROM CDC.CDC_STATS_HOURLY_OVERVIEW
UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE',      COUNT(*) FROM CDC.CDC_STATS_DIM_CUMULATIVE
UNION ALL SELECT 'CDC_STATS_DIM_DAILY',           COUNT(*) FROM CDC.CDC_STATS_DIM_DAILY
ORDER BY 1;   -- 该环境 UNION 中 ORDER BY TABLE_NAME 报 ORA-00904，改用列位置

-- C-0b 基线表 NOT NULL 列（只读；用于核对“为何必须插克隆表而非基线表”）
SELECT TABLE_NAME, COLUMN_NAME
FROM USER_TAB_COLUMNS
WHERE TABLE_NAME IN ('CDC_DATA_SOURCE','CDC_CLIENT_MULTIPLE','CDC_DATA_SUBSCRIBE',
  'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW','CDC_STATS_HOURLY_OVERVIEW',
  'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY') AND NULLABLE='N'
ORDER BY TABLE_NAME, COLUMN_ID;


-- ---- C-1 连接 CDC：创建隔离 Schema（小额配额，不用 UNLIMITED TABLESPACE） ----
-- 口令 <LSACC_PWD> 执行时本地随机生成，仅写入 /tmp 的 0600 属性文件，不提交、不外发。
CREATE USER LSACC IDENTIFIED BY "<LSACC_PWD>"
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA 50M ON USERS;
GRANT CREATE SESSION, CREATE TABLE TO LSACC;
GRANT SELECT ON CDC.CDC_DATA_SOURCE                TO LSACC;
GRANT SELECT ON CDC.CDC_CLIENT_MULTIPLE            TO LSACC;
GRANT SELECT ON CDC.CDC_DATA_SUBSCRIBE             TO LSACC;
GRANT SELECT ON CDC.CDC_STATS_CUMULATIVE_OVERVIEW  TO LSACC;
GRANT SELECT ON CDC.CDC_STATS_DAILY_OVERVIEW       TO LSACC;
GRANT SELECT ON CDC.CDC_STATS_DIM_CUMULATIVE       TO LSACC;
GRANT SELECT ON CDC.CDC_STATS_DIM_DAILY            TO LSACC;
GRANT SELECT ON CDC.CDC_STATS_HOURLY_OVERVIEW      TO LSACC;


-- ---- C-2 连接 LSACC：固定上海会话时区 + 克隆空表结构（不复制约束/数据） ----
ALTER SESSION SET TIME_ZONE = '+08:00';   -- 与 API 的 Asia/Shanghai 对齐
CREATE TABLE CDC_DATA_SOURCE               AS SELECT * FROM CDC.CDC_DATA_SOURCE               WHERE 1=0;
CREATE TABLE CDC_CLIENT_MULTIPLE           AS SELECT * FROM CDC.CDC_CLIENT_MULTIPLE           WHERE 1=0;
CREATE TABLE CDC_DATA_SUBSCRIBE            AS SELECT * FROM CDC.CDC_DATA_SUBSCRIBE            WHERE 1=0;
CREATE TABLE CDC_STATS_CUMULATIVE_OVERVIEW AS SELECT * FROM CDC.CDC_STATS_CUMULATIVE_OVERVIEW WHERE 1=0;
CREATE TABLE CDC_STATS_DAILY_OVERVIEW      AS SELECT * FROM CDC.CDC_STATS_DAILY_OVERVIEW      WHERE 1=0;
CREATE TABLE CDC_STATS_DIM_CUMULATIVE      AS SELECT * FROM CDC.CDC_STATS_DIM_CUMULATIVE      WHERE 1=0;
CREATE TABLE CDC_STATS_DIM_DAILY           AS SELECT * FROM CDC.CDC_STATS_DIM_DAILY           WHERE 1=0;
CREATE TABLE CDC_STATS_HOURLY_OVERVIEW     AS SELECT * FROM CDC.CDC_STATS_HOURLY_OVERVIEW     WHERE 1=0;

-- C-2b-0 记录克隆表实际 NOT NULL 列（可能为空；仅记录实况，不预设为 0）：
--   Oracle CTAS 通常不复制 NOT NULL/约束；是否允许写入夹具以 C-2b 覆盖核对为准。
SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, DATA_LENGTH
FROM USER_TAB_COLUMNS
WHERE NULLABLE='N' AND TABLE_NAME IN ('CDC_DATA_SOURCE','CDC_CLIENT_MULTIPLE','CDC_DATA_SUBSCRIBE',
  'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW','CDC_STATS_HOURLY_OVERVIEW',
  'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY')
ORDER BY TABLE_NAME, COLUMN_ID;

-- C-2b 逐列核对：下列 INSERT 的列是否覆盖 CDC 基线表的“实际必填列”。
--   以 ALL_TAB_COLUMNS(OWNER='CDC', NULLABLE='N') 为基准；期望每行 STATUS=COVERED、无 MISSING。
--   这样即使克隆表因某种原因继承了 NOT NULL，也能证明 INSERT 列覆盖实际必填列。
WITH ins_cols (TABLE_NAME, COLUMN_NAME) AS (
  SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_ID' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_ORG' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_HOST' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_PORT' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_USER_NAME' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_PASSWORD' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_TYPE' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SOURCE','DATA_SOURCE_SERVICE_NAME' FROM DUAL
  UNION ALL SELECT 'CDC_CLIENT_MULTIPLE','CLIENT_ID' FROM DUAL
  UNION ALL SELECT 'CDC_CLIENT_MULTIPLE','FG_ACTIVE' FROM DUAL
  UNION ALL SELECT 'CDC_DATA_SUBSCRIBE','DATA_SUB_ID' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW','TASK_CODE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW','SUCCESS_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW','ERROR_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW','TOTAL_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW','CREATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW','UPDATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW','TASK_CODE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW','STAT_DATE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW','SUCCESS_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW','ERROR_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW','TOTAL_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW','CREATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW','UPDATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','TASK_CODE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','DIM_TYPE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','DIM_VALUE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','SUCCESS_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','ERROR_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','TOTAL_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','CREATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE','UPDATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','TASK_CODE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','DIM_TYPE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','DIM_VALUE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','STAT_DATE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','SUCCESS_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','ERROR_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','TOTAL_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','CREATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_DIM_DAILY','UPDATE_TIME' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_HOURLY_OVERVIEW','TASK_CODE' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_HOURLY_OVERVIEW','STAT_HOUR' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_HOURLY_OVERVIEW','TOTAL_COUNT' FROM DUAL
  UNION ALL SELECT 'CDC_STATS_HOURLY_OVERVIEW','UPDATE_TIME' FROM DUAL
)
SELECT b.TABLE_NAME, b.COLUMN_ID, b.COLUMN_NAME, b.DATA_TYPE, b.DATA_LENGTH,
       CASE WHEN i.COLUMN_NAME IS NOT NULL THEN 'COVERED' ELSE 'MISSING' END AS STATUS
FROM ALL_TAB_COLUMNS b
LEFT JOIN ins_cols i ON i.TABLE_NAME = b.TABLE_NAME AND i.COLUMN_NAME = b.COLUMN_NAME
WHERE b.OWNER = 'CDC' AND b.NULLABLE = 'N'
  AND b.TABLE_NAME IN ('CDC_DATA_SOURCE','CDC_CLIENT_MULTIPLE','CDC_DATA_SUBSCRIBE',
    'CDC_STATS_CUMULATIVE_OVERVIEW','CDC_STATS_DAILY_OVERVIEW','CDC_STATS_HOURLY_OVERVIEW',
    'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY')
ORDER BY b.TABLE_NAME, b.COLUMN_ID;

-- C-2c 实际必填列（2026-12-09 只读实测 USER_TAB_COLUMNS.NULLABLE='N'）与 INSERT 覆盖结论：
--  CDC_DATA_SOURCE（8 个，均 VARCHAR2）：
--     DATA_SOURCE_ID            VARCHAR2(32)   ← 'R1S1' 等
--     DATA_SOURCE_ORG           VARCHAR2(64)   ← '机构甲' 等
--     DATA_SOURCE_HOST          VARCHAR2(64)   ← '127.0.0.1'
--     DATA_SOURCE_PORT          VARCHAR2(64)   ← '1521'（注意：列为 VARCHAR2，非 NUMBER）
--     DATA_SOURCE_USER_NAME     VARCHAR2(64)   ← 'r1_dummy'
--     DATA_SOURCE_PASSWORD      VARCHAR2(64)   ← 'r1_dummy'
--     DATA_SOURCE_TYPE          VARCHAR2(32)   ← 'ORACLE'
--     DATA_SOURCE_SERVICE_NAME  VARCHAR2(64)   ← 'r1service'
--     → C-3 的 INSERT 写 11 列，完整覆盖上述 8 个必填列；NAME/CATEGORY/FG_ACTIVE 为可空或展示列。
--  CDC_CLIENT_MULTIPLE：CLIENT_ID VARCHAR2(32)、FG_ACTIVE VARCHAR2(1)；INSERT 含之 → 覆盖。
--  CDC_DATA_SUBSCRIBE：DATA_SUB_ID VARCHAR2(32)；INSERT 含之 → 覆盖。
--  CDC_STATS_CUMULATIVE_OVERVIEW：TASK_CODE VARCHAR2(64)、SUCCESS/ERROR/TOTAL_COUNT NUMBER(20,0)、
--     CREATE_TIME/UPDATE_TIME DATE；INSERT 列全含 → 覆盖。
--  CDC_STATS_DAILY_OVERVIEW：TASK_CODE、STAT_DATE DATE、SUCCESS/ERROR/TOTAL_COUNT NUMBER(20,0)、
--     CREATE_TIME/UPDATE_TIME DATE；INSERT 列全含 → 覆盖。
--  CDC_STATS_DIM_CUMULATIVE：TASK_CODE、DIM_TYPE VARCHAR2(20)、DIM_VALUE VARCHAR2(256)、
--     SUCCESS/ERROR/TOTAL_COUNT NUMBER(20,0)、CREATE_TIME/UPDATE_TIME DATE；INSERT 列全含 → 覆盖。
--  CDC_STATS_DIM_DAILY：同 DIM_CUMULATIVE 加 STAT_DATE DATE；INSERT 列全含 → 覆盖。
--  CDC_STATS_HOURLY_OVERVIEW：TASK_CODE、STAT_HOUR DATE、TOTAL_COUNT NUMBER(20,0)、UPDATE_TIME DATE；INSERT 列全含 → 覆盖。
--  结论：C-2b 逐列核对期望全部 COVERED、无 MISSING（有 MISSING 则停止写入并回报）；C-2b-0 仅记录克隆表实际必填列。


-- ---- C-3 夹具：数据源（3 source + 5 target；T4 停用、T5 未订阅，均零同步） ----
-- R1T1 用大写 'TARGET'，其余 target 小写，用于验证 A09 的 LOWER(...) 大小写兼容。
-- 按实际必填列补齐 CDC_DATA_SOURCE 的 8 个 NOT NULL 列；下列 HOST/PORT/USER/PWD/TYPE/SERVICE
-- 均为夹具专用合成值，非真实凭据（PORT 列为 VARCHAR2，故用字符串 '1521'）。
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1S1','机构甲','源库甲','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','source','1');
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1S2','机构乙','源库乙','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','source','1');
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1S3','机构丙','源库丙','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','source','1');
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1T1','目标一','目标库一','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','TARGET','1');
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1T2','目标二','目标库二','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','target','1');
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1T3','目标三','目标库三','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','target','1');
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1T4','目标四','目标库四','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','target','0'); -- 停用、零同步
INSERT INTO CDC_DATA_SOURCE (DATA_SOURCE_ID, DATA_SOURCE_ORG, DATA_SOURCE_NAME, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD, DATA_SOURCE_TYPE, DATA_SOURCE_SERVICE_NAME, DATA_SOURCE_CATEGORY, FG_ACTIVE) VALUES ('R1T5','目标五','目标库五','127.0.0.1','1521','r1_dummy','r1_dummy','ORACLE','r1service','target','1'); -- 未订阅、零同步

-- ---- C-4 夹具：启用探针（3 个各引用一个 source；另设 1 个停用探针验证 FG_ACTIVE 过滤） ----
INSERT INTO CDC_CLIENT_MULTIPLE (CLIENT_ID, CLIENT_DESC, DATA_SOURCE_ID, FG_ACTIVE) VALUES ('R1C1','探针1','R1S1','1');
INSERT INTO CDC_CLIENT_MULTIPLE (CLIENT_ID, CLIENT_DESC, DATA_SOURCE_ID, FG_ACTIVE) VALUES ('R1C2','探针2','R1S2','1');
INSERT INTO CDC_CLIENT_MULTIPLE (CLIENT_ID, CLIENT_DESC, DATA_SOURCE_ID, FG_ACTIVE) VALUES ('R1C3','探针3','R1S3','1');
INSERT INTO CDC_CLIENT_MULTIPLE (CLIENT_ID, CLIENT_DESC, DATA_SOURCE_ID, FG_ACTIVE) VALUES ('R1C4','停用探针','R1S1','0');

-- ---- C-5 夹具：启用订阅（去重 source+表 = 3：(R1S1,TAB_A)(R1S1,TAB_B)(R1S2,TAB_A)） ----
INSERT INTO CDC_DATA_SUBSCRIBE (DATA_SUB_ID, DATA_FROM_SOURCE_ID, DATA_TO_SOURCE_ID, DATA_SOURCE_TABLE, FG_ACTIVE)
  VALUES ('R1SUB1','R1S1','R1T1', TO_CLOB('TAB_A')||CHR(10)||TO_CLOB('TAB_B'), '1');
INSERT INTO CDC_DATA_SUBSCRIBE (DATA_SUB_ID, DATA_FROM_SOURCE_ID, DATA_TO_SOURCE_ID, DATA_SOURCE_TABLE, FG_ACTIVE)
  VALUES ('R1SUB2','R1S2','R1T2', TO_CLOB('TAB_A'), '1');

-- ---- C-6 夹具：累计概览（累计 1100；UPDATE_TIME=CURRENT_DATE → dataUpdateTime 回读该值） ----
INSERT INTO CDC_STATS_CUMULATIVE_OVERVIEW
  (TASK_CODE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME)
VALUES ('LARGE_SCREEN_KAFKA_STATS', 1000, 100, 1100, 'R1',
        TRUNC(CURRENT_DATE) - 7, CURRENT_DATE);

-- ---- C-7 夹具：每日概览（以 CURRENT_DATE 为今天，近 7 日；今日 total=100/success=80/error=20） ----
INSERT INTO CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) - 6, 110, 10, 120, 'R1', CURRENT_DATE, CURRENT_DATE);
INSERT INTO CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) - 5, 120, 10, 130, 'R1', CURRENT_DATE, CURRENT_DATE);
INSERT INTO CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) - 4, 130, 10, 140, 'R1', CURRENT_DATE, CURRENT_DATE);
INSERT INTO CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) - 3, 140, 10, 150, 'R1', CURRENT_DATE, CURRENT_DATE);
INSERT INTO CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) - 2, 150, 10, 160, 'R1', CURRENT_DATE, CURRENT_DATE);
INSERT INTO CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) - 1, 160, 10, 170, 'R1', CURRENT_DATE, CURRENT_DATE);
INSERT INTO CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE),      80, 20, 100, 'R1', CURRENT_DATE, CURRENT_DATE);

-- ---- C-8 夹具：当日分时（今天 0..13 时；合计=100，与日表今日自洽；未来时段由 API 置空） ----
-- 小时: 0  1  2  3  4  5  6  7  8   9  10  11  12  13
-- 计数: 2  2  2  2  3  3  4  6  8  10  12  14  17  15   （合计 100）
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 0/24,  2, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 1/24,  2, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 2/24,  2, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 3/24,  2, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 4/24,  3, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 5/24,  3, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 6/24,  4, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 7/24,  6, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 8/24,  8, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 9/24, 10, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 10/24, 12, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 11/24, 14, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 12/24, 17, CURRENT_DATE);
INSERT INTO CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS', TRUNC(CURRENT_DATE) + 13/24, 15, CURRENT_DATE);

-- ---- C-9 夹具：维度累计（SOURCE/TARGET 各 500+300+200=1000成 / 50+30+20=100错；UPDATE_TIME=CURRENT_DATE） ----
INSERT INTO CDC_STATS_DIM_CUMULATIVE (TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','SOURCE_DATA_SOURCE','R1S1',500,50,550,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_CUMULATIVE (TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','SOURCE_DATA_SOURCE','R1S2',300,30,330,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_CUMULATIVE (TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','SOURCE_DATA_SOURCE','R1S3',200,20,220,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_CUMULATIVE (TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','TARGET_DB','R1T1',600,60,660,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_CUMULATIVE (TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','TARGET_DB','R1T2',300,30,330,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_CUMULATIVE (TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','TARGET_DB','R1T3',100,10,110,'R1',CURRENT_DATE,CURRENT_DATE);

-- ---- C-10 夹具：维度每日（今天；SOURCE 合计 80/20=100；TARGET 合计亦 80/20=100；T4/T5 无行→0） ----
-- 目标维度成功/错误/总量：R1T1 30/10/40、R1T2 25/5/30、R1T3 25/5/30 → 合计 80/20/100。
INSERT INTO CDC_STATS_DIM_DAILY (TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','SOURCE_DATA_SOURCE','R1S1',TRUNC(CURRENT_DATE),50,10,60,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_DAILY (TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','SOURCE_DATA_SOURCE','R1S2',TRUNC(CURRENT_DATE),30, 0,30,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_DAILY (TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','SOURCE_DATA_SOURCE','R1S3',TRUNC(CURRENT_DATE), 0,10,10,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_DAILY (TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','TARGET_DB','R1T1',TRUNC(CURRENT_DATE),30,10,40,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_DAILY (TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','TARGET_DB','R1T2',TRUNC(CURRENT_DATE),25, 5,30,'R1',CURRENT_DATE,CURRENT_DATE);
INSERT INTO CDC_STATS_DIM_DAILY (TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME) VALUES ('LARGE_SCREEN_KAFKA_STATS','TARGET_DB','R1T3',TRUNC(CURRENT_DATE),25, 5,30,'R1',CURRENT_DATE,CURRENT_DATE);
COMMIT;


-- =====================================================================
-- C-11 夹具后按表行数断言（连接 LSACC；执行后立即核对，作为“夹具就绪”证据）
--   期望（TABLE_NAME = CNT）：
--     CDC_DATA_SOURCE=8, CDC_CLIENT_MULTIPLE=4, CDC_DATA_SUBSCRIBE=2,
--     CDC_STATS_CUMULATIVE_OVERVIEW=1, CDC_STATS_DAILY_OVERVIEW=7,
--     CDC_STATS_HOURLY_OVERVIEW=14, CDC_STATS_DIM_CUMULATIVE=6, CDC_STATS_DIM_DAILY=6
--   合计 48 行。
-- =====================================================================
SELECT 'CDC_DATA_SOURCE' AS TABLE_NAME, COUNT(*) AS CNT FROM CDC_DATA_SOURCE
UNION ALL SELECT 'CDC_CLIENT_MULTIPLE',           COUNT(*) FROM CDC_CLIENT_MULTIPLE
UNION ALL SELECT 'CDC_DATA_SUBSCRIBE',            COUNT(*) FROM CDC_DATA_SUBSCRIBE
UNION ALL SELECT 'CDC_STATS_CUMULATIVE_OVERVIEW', COUNT(*) FROM CDC_STATS_CUMULATIVE_OVERVIEW
UNION ALL SELECT 'CDC_STATS_DAILY_OVERVIEW',      COUNT(*) FROM CDC_STATS_DAILY_OVERVIEW
UNION ALL SELECT 'CDC_STATS_HOURLY_OVERVIEW',     COUNT(*) FROM CDC_STATS_HOURLY_OVERVIEW
UNION ALL SELECT 'CDC_STATS_DIM_CUMULATIVE',      COUNT(*) FROM CDC_STATS_DIM_CUMULATIVE
UNION ALL SELECT 'CDC_STATS_DIM_DAILY',           COUNT(*) FROM CDC_STATS_DIM_DAILY
ORDER BY 1;   -- 该环境 UNION 中 ORDER BY TABLE_NAME 报 ORA-00904，改用列位置

-- C-11b 回读动态基准（供 API 断言比对，不硬编码）
SELECT TO_CHAR(TRUNC(CURRENT_DATE),'YYYY-MM-DD') AS TODAY,
       TO_CHAR((SELECT MAX(UPDATE_TIME) FROM CDC_STATS_CUMULATIVE_OVERVIEW
                WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'),'YYYY-MM-DD HH24:MI:SS') AS DATA_UPDATE_TIME
FROM DUAL;


-- =====================================================================
-- C-12 逐项预期值（8090 真实 API `/api/large-screen/dashboard` 的 data 字段）
--   响应封装：{ code:200, message:"success", data:{...}, timestamp }。
--   时间基准：夹具以“上海 CURRENT_DATE”生成；以下日期/时间为相对描述，不硬编码某日。
-- ---------------------------------------------------------------------
-- [A07 覆盖规模 + 核心指标]（与时间无关，固定）
--   coverageStats.clientCount          = 3      （启用探针 R1C1/R1C2/R1C3；R1C4 停用不计）
--   coverageStats.institutionCount     = 3
--   coverageStats.sourceDbCount        = 3
--   coverageStats.subscribeTableCount  = 3      （(R1S1,TAB_A)(R1S1,TAB_B)(R1S2,TAB_A)）
--   coverageStats.targetDbCount        = 5      （含大写 R1T1、停用 R1T4、未订阅 R1T5）
--   coreMetrics.todaySync              = 100
--   coreMetrics.todaySuccess           = 80
--   coreMetrics.todayError             = 20
--   coreMetrics.todaySuccessRate       = 80.00  （断言按数值：abs(float(v)-80.0) < 1e-9，不按字符串比较）
--   coreMetrics.cumulativeSync         = 1100
--   cumulativeRatio.successCount/error = 1000 / 100
--   todayRatio.successCount/error      = 80 / 20
--   dataStatus                         = "PARTIAL"
--   dataUpdateTime                     = C-11b 回读的 DATA_UPDATE_TIME（即 C-6 UPDATE_TIME）
--   todayErrorInstitutionCount         = 2      （R1S1 错10 + R1S3 错10；按源机构）
--   todaySourceDatabases（3 行，total 降序）:
--       1 机构甲/R1S1 50/10/60；2 机构乙/R1S2 30/0/30；3 机构丙/R1S3 0/10/10
-- ---------------------------------------------------------------------
-- [A09 目标库清单]（大小写兼容：R1T1 类别 'TARGET' 仍应被 LOWER(...)='target' 命中）
--   targetDbCount = 5；todayTargetDatabases 恰 5 行（total 降序、同值按 key 升序）：
--       1 目标库一/R1T1  success=30 error=10 total=40
--       2 目标库二/R1T2  success=25 error=5  total=30
--       3 目标库三/R1T3  success=25 error=5  total=30
--       4 目标库四/R1T4  success=0  error=0  total=0   ← 停用(FG_ACTIVE=0)，仍应在清单
--       5 目标库五/R1T5  success=0  error=0  total=0   ← 未订阅、零同步
--   校验：目标维度合计 80/20/100 = 源维度合计 = 当日总表 100，三者一致。
-- ---------------------------------------------------------------------
-- [A10 趋势]（日期/小时均相对请求时刻）
--   sevenDayTrend = 7 点（升序，末点=请求日；日期=请求日-6 .. 请求日）：
--       counts = 120,130,140,150,160,170,100；weekday 由日期计算。
--   todayHourlyTrend = 24 点（hour 0..23）：
--       夹具值：hour 0..13 = 2,2,2,2,3,3,4,6,8,10,12,14,17,15；hour 14..23 无行。
--       当前小时由“请求前 T0 / 请求后 T1 的上海时间”独立判定（不读响应反推预期）：
--         设 H0=T0.hour、H1=T1.hour（同一上海日期内，H0<=H1）：
--         - hour <  H0：count = 夹具值（0..13）或 0（14..23 无行）
--         - H0 <= hour <= H1：count = 夹具值或 null（请求恰好跨整点时的边界小时）
--         - hour >  H1：count 字段必须存在且为 null（VO 对 count 用 JsonInclude.ALWAYS）
--       isCurrent 仅作结构校验：全响应恰 1 个 isCurrent=true，且其 hour 落在 [H0,H1]。
-- ---------------------------------------------------------------------
-- [辅助字段（非 A07/A09/A10 主断言，供页面一致性）]
--   top.sourceDatabases（累计，name=DATA_SOURCE_NAME）：源库甲500/50/550；源库乙300/30/330；源库丙200/20/220
--   top.targetDatabases（累计，name=DATA_SOURCE_NAME）：目标库一600/60/660；目标库二300/30/330；目标库三100/10/110
--   orgDetails（按累计 total 降序，name=DATA_SOURCE_ORG）：
--       机构甲 今日60(50/10,83.33%) 累计550；机构乙 今日30(30/0,100.00%) 累计330；机构丙 今日10(0/10,0.00%) 累计220
--       lastDataTime = 各机构 DIM_CUMULATIVE 行 UPDATE_TIME（回读，不硬编码）
--   dataFlows（按 tableCount 降序）：源库甲(机构甲)→目标库一 =2；源库乙(机构乙)→目标库二 =1
-- =====================================================================


-- =====================================================================
-- C-13 独立验收进程（端口 8090；不修改业务代码；现有 8080 服务保持不动）
--   口令与启动（执行时在服务器本地完成，口令不落仓库、不外发、不上命令行）：
--     umask 077
--     LSACC_PWD="$(openssl rand -base64 32 | tr -dc 'A-Za-z0-9' | cut -c1-24)"
--     # 用该值执行 C-1 的 CREATE USER（通过 SQL*Plus 变量传入，不 echo、不写入日志）
--     cat > /tmp/lsacc-8090.properties <<EOF
--     server.port=8090
--     server.address=127.0.0.1
--     spring.datasource.url=jdbc:oracle:thin:@//192.168.174.65:1521/prod.enmotech.com
--     spring.datasource.username=LSACC
--     spring.datasource.password=$LSACC_PWD
--     EOF
--     chmod 600 /tmp/lsacc-8090.properties
--     nohup java -jar backend/target/cdc-config-platform-*.jar \
--       --spring.config.additional-location=file:/tmp/lsacc-8090.properties \
--       > /tmp/lsacc-8090.log 2>&1 &
--     echo $! > /tmp/lsacc-8090.pid
--   要点：
--     - 命令行**不含** --spring.datasource.password；口令仅在 0600 属性文件中。
--     - 保持 CDC_KAFKA_BOOTSTRAP_SERVERS 为空（默认）→ 消费暂停，不连接任何 broker。
--     - **不动 8080**：现有后端（pid 7415，数据源=CDC）与 Vite 代理（5173→8080）均不动。
--     - 8090 绑定 127.0.0.1，仅本机取证，不新开对外端口、不改防火墙。
-- =====================================================================


-- =====================================================================
-- C-14 API 对照验证（本机请求 8090；请求前后取上海时间独立判定当前小时）
--   脚本自带请求（ProxyHandler({}) 绕过服务器代理）；若请求跨整点，只读重发一次；
--   重发后仍跨整点则停止并回报。同一小时内要求唯一当前小时=独立观测的上海小时。
--     import json, datetime, urllib.request
--     TZ = datetime.timezone(datetime.timedelta(hours=8))
--     opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
--     def fetch():
--         t0 = datetime.datetime.now(TZ)
--         with opener.open('http://127.0.0.1:8090/api/large-screen/dashboard', timeout=10) as r:
--             raw = r.read().decode('utf-8')
--         return t0, datetime.datetime.now(TZ), raw
--     t0, t1, raw = fetch()
--     if t0.hour != t1.hour:                       # 跨整点：只读重发一次
--         t0, t1, raw = fetch()
--     assert t0.date() == t1.date() and t0.hour == t1.hour, '仍跨整点，停止并回报'
--     H = t0.hour                                  # 独立观测的上海当前小时
--     d = json.loads(raw)['data']
--     cs, cm = d['coverageStats'], d['coreMetrics']
--     assert (cs['clientCount'],cs['institutionCount'],cs['sourceDbCount'],
--             cs['subscribeTableCount'],cs['targetDbCount'])==(3,3,3,3,5)
--     assert (cm['todaySync'],cm['todaySuccess'],cm['todayError'],cm['cumulativeSync'])==(100,80,20,1100)
--     assert abs(float(cm['todaySuccessRate']) - 80.0) < 1e-9        # 成功率按数值比较
--     assert d['dataStatus']=='PARTIAL'; assert d['todayErrorInstitutionCount']==2
--     tg = d['todayTargetDatabases']; assert len(tg)==5
--     assert [(x['key'],x['successCount'],x['errorCount'],x['totalCount']) for x in tg]==[
--         ('R1T1',30,10,40),('R1T2',25,5,30),('R1T3',25,5,30),('R1T4',0,0,0),('R1T5',0,0,0)]
--     sd = d['sevenDayTrend']; assert len(sd)==7
--     assert [x['count'] for x in sd]==[120,130,140,150,160,170,100]
--     today = t1.date()
--     assert [x['date'] for x in sd]==[(today-datetime.timedelta(days=i)).isoformat() for i in range(6,-1,-1)]
--     ht = d['todayHourlyTrend']; assert len(ht)==24
--     assert [p['hour'] for p in ht] == list(range(24))              # 小时序列依次 0..23
--     fixture={0:2,1:2,2:2,3:2,4:3,5:3,6:4,7:6,8:8,9:10,10:12,11:14,12:17,13:15}
--     cur=[p['hour'] for p in ht if p.get('isCurrent')]
--     assert cur == [H]                                              # 唯一当前小时=独立观测值
--     for p in ht:
--         assert 'count' in p                                       # ALWAYS 序列化，键必须存在
--         h = p['hour']
--         if h < H:      assert p['count'] == fixture.get(h, 0)     # 过去小时=夹具值
--         elif h == H:   assert p['count'] == fixture.get(h, 0)     # 当前小时=夹具值（无行则 0）
--         else:          assert p['count'] is None                  # 仅未来小时显式 null
--     # dataUpdateTime 与 C-11b 的 DATA_UPDATE_TIME 比对（读 /tmp/lsacc-baseline.txt）
--   留存：断言通过输出（脱敏）；不保存含业务值的响应体。
-- =====================================================================


-- =====================================================================
-- C-15 页面验证（真实路径，非 mock；沿用现有 5173 页面）
--   Playwright 对 **/api/large-screen/dashboard 做网络路由重写 → http://127.0.0.1:8090 并回填响应；
--   页面 HTML/JS 仍由 5173 提供。不修改 vite.config.ts、不重启 5173、不影响 8080。
--   采集 1920×1080 截屏（覆盖规模/核心指标/七日趋势/当日分时/目标库清单），值应与 C-12 一致。
--   注：负责人手动目测入口仍为 5173（8080，当前空态）；8090 夹具视图仅供 Agent 取证。
-- =====================================================================


-- =====================================================================
-- C-16 Kafka 消费停用验证（8090 验收进程侧；证明 A07/A09/A10 不依赖 Kafka）
--   1) grep -F '暂停大屏 Kafka 消费' /tmp/lsacc-8090.log
--      启动日志须出现逐字：未配置 cdc.large-screen.kafka.bootstrap-servers，暂停大屏 Kafka 消费，不连接任何默认 broker
--   2) tr '\0' '\n' < /proc/$(cat /tmp/lsacc-8090.pid)/environ | grep -F 'CDC_KAFKA_BOOTSTRAP_SERVERS' || echo ABSENT
--   3) jstack $(cat /tmp/lsacc-8090.pid) | grep -i -E 'kafka|consumer' || echo NO_KAFKA_THREAD
--      ss -tnp 2>/dev/null | grep "pid=$(cat /tmp/lsacc-8090.pid)" || echo NO_OUTBOUND
--   pause 判断在读取任务配置之前，故 8090 不读 CDC_STATS_TASK_CONFIG、不连 broker。
-- =====================================================================


-- =====================================================================
-- C-17 清理与清理前后核对（验收完成后；仅清理本轮新建的 LSACC 与临时进程/文件）
--   1) 停止 8090 并删除临时口令文件（只停 8090；8080 继续运行）：
--      kill "$(cat /tmp/lsacc-8090.pid)"; rm -f /tmp/lsacc-8090.pid /tmp/lsacc-8090.properties
--   2) 连接 CDC 执行清理：DROP USER LSACC CASCADE;
--   3) 清理后核对：
--      a. SELECT COUNT(*) FROM ALL_USERS WHERE UPPER(USERNAME)='LSACC';   -- 期望 0
--      b. 重跑 C-0a 的 8 表 COUNT，与清理前基线逐表比对，期望完全一致。
--   报告记录：清理前基线、清理后实测、是否一致；LSACC 消失；口令文件已删；8090 停止、8080 仍在。
-- =====================================================================
