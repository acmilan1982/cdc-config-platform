-- 一次性开发库迁移。用独立 SQL*Plus 会话，以 CDC 登录 192.168.174.65:1521/prod.enmotech.com。
-- 先看 01 结果。停旧实例、暂停配置修改，确保新版已去掉旧字段映射。
-- DDL 会隐式提交，失败后保留备份并检查已完成步骤，不要直接重跑。
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
WHENEVER OSERROR EXIT FAILURE ROLLBACK
SET DEFINE OFF

-- 1. 限定本次已核实的开发环境和数据。
DECLARE
  n NUMBER;
BEGIN
  IF USER <> 'CDC' OR SYS_CONTEXT('USERENV','CURRENT_SCHEMA') <> 'CDC'
     OR NVL(LOWER(SYS_CONTEXT('USERENV','SERVER_HOST')), '?') <> 'snoopy-linux'
     OR NVL(LOWER(SYS_CONTEXT('USERENV','SERVICE_NAME')), '?') <> 'prod.enmotech.com'
     OR DBMS_DB_VERSION.VERSION <> 19 THEN
    RAISE_APPLICATION_ERROR(-20001, 'Unexpected database or user');
  END IF;
  SELECT COUNT(*) INTO n FROM cdc.cdc_stats_task_config;
  IF n <> 2 THEN RAISE_APPLICATION_ERROR(-20002, 'Expected two config rows'); END IF;
  SELECT COUNT(*) INTO n FROM cdc.cdc_stats_task_config
   WHERE (task_code = 'LARGE_SCREEN_KAFKA_STATS' AND batch_size = 1000)
      OR task_code = 'LARGE_SCREEN_STATS';
  IF n <> 2 THEN RAISE_APPLICATION_ERROR(-20003, 'Unexpected tasks or batch size'); END IF;
  SELECT COUNT(*) INTO n FROM cdc.cdc_stats_watermark;
  IF n <> 0 THEN RAISE_APPLICATION_ERROR(-20004, 'Watermark table not empty'); END IF;
END;
/

-- 2. 数据备份。固定名称防止重跑覆盖原备份。另存两表原始建表语句和注释。
CREATE TABLE cdc.bak_cfg_20261221 AS SELECT * FROM cdc.cdc_stats_task_config;
CREATE TABLE cdc.bak_wm_20261221 AS SELECT * FROM cdc.cdc_stats_watermark;
CREATE TABLE cdc.bak_ddl_20261221 (object_name VARCHAR2(128) PRIMARY KEY, ddl_text CLOB NOT NULL);
INSERT INTO cdc.bak_ddl_20261221 VALUES
  ('CDC_STATS_TASK_CONFIG', DBMS_METADATA.GET_DDL('TABLE','CDC_STATS_TASK_CONFIG','CDC'));
INSERT INTO cdc.bak_ddl_20261221 VALUES
  ('CDC_STATS_WATERMARK', DBMS_METADATA.GET_DDL('TABLE','CDC_STATS_WATERMARK','CDC'));
COMMIT;
CREATE TABLE cdc.bak_comments_20261221 AS
SELECT table_name, column_name, comments FROM user_col_comments
 WHERE table_name IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK')
UNION ALL
SELECT table_name, NULL, comments FROM user_tab_comments
 WHERE table_name IN ('CDC_STATS_TASK_CONFIG','CDC_STATS_WATERMARK');

DECLARE
  n NUMBER;
BEGIN
  SELECT COUNT(*) INTO n FROM cdc.bak_cfg_20261221;
  IF n <> 2 THEN RAISE_APPLICATION_ERROR(-20009, 'Backup count mismatch'); END IF;
  SELECT COUNT(*) INTO n FROM cdc.bak_ddl_20261221 WHERE DBMS_LOB.GETLENGTH(ddl_text) > 0;
  IF n <> 2 THEN RAISE_APPLICATION_ERROR(-20010, 'Incomplete DDL backup'); END IF;
END;
/

-- 3. 先复制再删列，避免直接缩小非空列精度。原批量 1000 不被默认值覆盖。
ALTER TABLE cdc.cdc_stats_task_config ADD (
  batch_size_new NUMBER(9,0) DEFAULT 5000,
  flush_interval_seconds NUMBER(9,0) DEFAULT 60
);
DECLARE
  n NUMBER;
BEGIN
  DELETE FROM cdc.cdc_stats_task_config WHERE task_code = 'LARGE_SCREEN_STATS';
  IF SQL%ROWCOUNT <> 1 THEN RAISE_APPLICATION_ERROR(-20005, 'Unexpected delete count'); END IF;
  UPDATE cdc.cdc_stats_task_config SET batch_size_new = batch_size
   WHERE task_code = 'LARGE_SCREEN_KAFKA_STATS';
  IF SQL%ROWCOUNT <> 1 THEN RAISE_APPLICATION_ERROR(-20006, 'Unexpected copy count'); END IF;
  SELECT COUNT(*) INTO n FROM cdc.cdc_stats_task_config
   WHERE task_code = 'LARGE_SCREEN_KAFKA_STATS' AND batch_size_new = batch_size
     AND batch_size_new = 1000 AND flush_interval_seconds = 60;
  IF n <> 1 THEN RAISE_APPLICATION_ERROR(-20007, 'Config copy failed'); END IF;
END;
/
COMMIT;

-- 4. 同时移除原批量列、旧调度列及各自的单列约束。主键和 ENABLED 约束保留。
ALTER TABLE cdc.cdc_stats_task_config DROP (
  batch_size, startup_delay_minutes, schedule_interval_minutes,
  safety_delay_minutes, max_batches_per_run, max_run_duration_seconds
);
ALTER TABLE cdc.cdc_stats_task_config RENAME COLUMN batch_size_new TO batch_size;
COMMENT ON COLUMN cdc.cdc_stats_task_config.batch_size IS
  'Kafka 单次消费最大条数，有效范围 100～10000，默认 5000，为空或小于 100 时使用 100，大于 10000 时使用 10000，重启生效';
COMMENT ON COLUMN cdc.cdc_stats_task_config.flush_interval_seconds IS
  '统计数据写入数据库间隔（秒），有效范围 10～3600，默认 60，为空或小于 10 时使用 60，大于 3600 时使用 3600，重启生效';

-- 5. 只删除空的旧日志水位表。不修改任何共享汇总表和 Kafka 位点。
DECLARE
  n NUMBER;
BEGIN
  SELECT COUNT(*) INTO n FROM cdc.cdc_stats_watermark;
  IF n <> 0 THEN RAISE_APPLICATION_ERROR(-20008, 'Watermark table changed'); END IF;
  EXECUTE IMMEDIATE 'DROP TABLE CDC.CDC_STATS_WATERMARK';
END;
/
PROMPT DEV migration finished. Run 03_verify.sql before starting the new instance.
