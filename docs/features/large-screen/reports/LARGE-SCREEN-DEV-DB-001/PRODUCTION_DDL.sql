-- LARGE-SCREEN-DEV-DB-001 生产环境人工建表 SQL（拟议稿）
-- 状态：等待项目负责人批准；本文件未在任何数据库执行。
-- 目标：Oracle 19c，Schema 由执行人按生产实际 owner 核对；本项目开发/生产逻辑 Schema 为 CDC。
-- 执行前请人工核对：
--   1) 当前连接库是否为生产库、当前用户是否有目标 Schema 建表权限；
--   2) 目标对象是否已存在，已存在时先比对结构，不得盲目重跑；
--   3) 表空间是否需显式指定（以下未写 TABLESPACE，使用执行用户默认表空间）。
-- 注意：Oracle DDL 隐式提交，普通 ROLLBACK 无法撤销建表。
--       回退须单独批准，建议为 DROP TABLE <表名> PURGE（仅在确认新建且无业务数据时）。
-- 本文件按对象分段。仅包含第 1 步核验确认的“重点两张表”：
--   A. CDC_STATS_HOURLY_OVERVIEW —— 核验时缺失，现已获批建表；按已批准 DATABASE.md 定义。
--   B. CDC_STATS_KAFKA_OFFSET   —— 开发库已存在，按开发库实测兼容映射给出完整定义；
--                                  生产若缺失可使用本段，若已存在请先比对，不得覆盖。

--------------------------------------------------------------------------------
-- A. CDC_STATS_HOURLY_OVERVIEW（小时汇总表）
--    来源：docs/features/large-screen/DATABASE.md（APPROVED）拟定物理结构。
--    开发库现状：核验时缺失，现已获批建表（2026-12-08；建后结构见核验报告 §9）。
--------------------------------------------------------------------------------
CREATE TABLE CDC_STATS_HOURLY_OVERVIEW (
    TASK_CODE    VARCHAR2(64 BYTE) NOT NULL,
    STAT_HOUR    DATE           NOT NULL,
    TOTAL_COUNT  NUMBER(20,0)   NOT NULL,
    UPDATE_TIME  DATE           NOT NULL,
    CONSTRAINT PK_CDC_STATS_HOURLY_OVERVIEW PRIMARY KEY (TASK_CODE, STAT_HOUR),
    CONSTRAINT CK_CDC_STATS_HO_TOTAL CHECK (TOTAL_COUNT >= 0),
    CONSTRAINT CK_CDC_STATS_HO_HOUR  CHECK (STAT_HOUR = TRUNC(STAT_HOUR,'HH24'))
);

COMMENT ON TABLE  CDC_STATS_HOURLY_OVERVIEW             IS '大屏小时汇总结果表';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.TASK_CODE   IS '任务代码';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.STAT_HOUR   IS '统计小时（Asia/Shanghai本地整点，STAT_HOUR = TRUNC(STAT_HOUR,''HH24'')）';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.TOTAL_COUNT IS '该小时总条数（大于等于0，库内原子累加）';
COMMENT ON COLUMN CDC_STATS_HOURLY_OVERVIEW.UPDATE_TIME IS '最近更新时间';

--------------------------------------------------------------------------------
-- B. CDC_STATS_KAFKA_OFFSET（大屏 Kafka 消费进度表）
--    来源：开发库 2026-12-08 只读实测结构（CHAR 语义；含额外审计列 CREATE_TIME）。
--    开发库现状：已存在，0 行；结构与读写兼容，直接复用，不重建。
--    与 DATABASE.md 拟定的差异（已核实兼容）：
--      - TASK_CODE  : 实测 VARCHAR2(64 CHAR)（拟定 64，未注明 CHAR/BYTE）
--      - TOPIC_NAME : 实测 VARCHAR2(249 CHAR)（拟定 249 BYTE）；ASCII Topic 名兼容
--      - 额外列     : CREATE_TIME DATE DEFAULT SYSDATE NOT NULL（拟定未列，属额外必填审计列）
--------------------------------------------------------------------------------
CREATE TABLE CDC_STATS_KAFKA_OFFSET (
    TASK_CODE    VARCHAR2(64 CHAR)  NOT NULL,
    TOPIC_NAME   VARCHAR2(249 CHAR) NOT NULL,
    PARTITION_ID NUMBER(10,0)       NOT NULL,
    NEXT_OFFSET  NUMBER(19,0)       NOT NULL,
    CREATE_TIME  DATE               DEFAULT SYSDATE NOT NULL,
    UPDATE_TIME  DATE               DEFAULT SYSDATE NOT NULL,
    CONSTRAINT PK_CDC_STATS_KAFKA_OFFSET PRIMARY KEY (TASK_CODE, TOPIC_NAME, PARTITION_ID),
    CONSTRAINT CK_CDC_STATS_KAFKA_PARTITION CHECK (PARTITION_ID >= 0),
    CONSTRAINT CK_CDC_STATS_KAFKA_NEXT      CHECK (NEXT_OFFSET >= 0)
);

COMMENT ON TABLE  CDC_STATS_KAFKA_OFFSET             IS '大屏Kafka消费进度表';
COMMENT ON COLUMN CDC_STATS_KAFKA_OFFSET.TASK_CODE   IS '任务代码';
COMMENT ON COLUMN CDC_STATS_KAFKA_OFFSET.TOPIC_NAME  IS 'Kafka日志Topic';
COMMENT ON COLUMN CDC_STATS_KAFKA_OFFSET.PARTITION_ID IS '分区号（>=0，本期固定0）';
COMMENT ON COLUMN CDC_STATS_KAFKA_OFFSET.NEXT_OFFSET IS '下一条待读取的Kafka offset；不是消息JSON内的业务offset';
COMMENT ON COLUMN CDC_STATS_KAFKA_OFFSET.CREATE_TIME IS '记录创建时间';
COMMENT ON COLUMN CDC_STATS_KAFKA_OFFSET.UPDATE_TIME IS '记录最后更新时间';

--------------------------------------------------------------------------------
-- 说明：其余五张结果/配置表（CDC_STATS_CUMULATIVE_OVERVIEW、CDC_STATS_DAILY_OVERVIEW、
-- CDC_STATS_DIM_CUMULATIVE、CDC_STATS_DIM_DAILY、CDC_STATS_TASK_CONFIG）在开发库已存在且
-- 与已批准项目数据库基线兼容。按第 1 步范围，本文件不为其生成建表 SQL；如生产缺失，
-- 应以其已批准单表物理基线为准另行核对，不在本任务擅自复制。
-- 另：CDC_STATS_TASK_CONFIG 缺少 TASK_CODE='LARGE_SCREEN_KAFKA_STATS' 配置行，
-- 属配置缺项，不是建表；须由负责人另行决定取值并单独授权后处理，本文件不包含该 DML。
--------------------------------------------------------------------------------
