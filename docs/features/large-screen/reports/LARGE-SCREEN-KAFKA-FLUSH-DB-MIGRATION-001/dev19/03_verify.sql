-- 只读。首次迁移后、新实例启动前核对。预期仅 Kafka 一行，原启停值、批量 1000、间隔 60。
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
WHENEVER OSERROR EXIT FAILURE ROLLBACK
SET LINESIZE 220
SET LONG 200
COLUMN data_default FORMAT A18
SELECT task_code, enabled, batch_size, flush_interval_seconds FROM cdc.cdc_stats_task_config;

-- 原 Kafka 记录的七个保留字段应完全一致，预期无返回。
SELECT task_code, task_name, enabled, batch_size, create_time, update_time, updated_by
FROM cdc.bak_cfg_20261221 WHERE task_code = 'LARGE_SCREEN_KAFKA_STATS'
MINUS
SELECT task_code, task_name, enabled, batch_size, create_time, update_time, updated_by
FROM cdc.cdc_stats_task_config;

-- 应有八列。两个数值参数均为 NUMBER(9,0)，可空，默认 5000 和 60。
SELECT column_name, data_type, data_precision, data_scale, nullable, data_default
FROM user_tab_columns WHERE table_name = 'CDC_STATS_TASK_CONFIG' ORDER BY column_id;
SELECT constraint_name, status FROM user_constraints
WHERE table_name = 'CDC_STATS_TASK_CONFIG' AND generated = 'USER NAME';
-- 仅保留主键与 CK_CDC_STATS_CFG_ENABLED。旧水位表计数应为 0。
SELECT COUNT(*) AS watermark_tables FROM user_tables WHERE table_name = 'CDC_STATS_WATERMARK';
SELECT task_code, topic_name, partition_id, next_offset FROM cdc.cdc_stats_kafka_offset;
