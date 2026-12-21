-- Oracle 19c / SQL*Plus / CDC 开发库。只读。先停旧统计实例，保持配置无人修改。
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
WHENEVER OSERROR EXIT FAILURE ROLLBACK
SET LINESIZE 220
SELECT USER, SYS_CONTEXT('USERENV','SERVER_HOST') host,
       SYS_CONTEXT('USERENV','SERVICE_NAME') service_name FROM dual;

SELECT task_code, enabled, batch_size FROM cdc.cdc_stats_task_config;
SELECT COUNT(*) AS watermark_rows FROM cdc.cdc_stats_watermark;

-- 下列查询应只出现 LARGE_SCREEN_KAFKA_STATS；某表为空时该表不返回行。
SELECT 'CUM' src, task_code, COUNT(*) n FROM cdc.cdc_stats_cumulative_overview GROUP BY task_code
UNION ALL SELECT 'DAILY', task_code, COUNT(*) FROM cdc.cdc_stats_daily_overview GROUP BY task_code
UNION ALL SELECT 'DIM_CUM', task_code, COUNT(*) FROM cdc.cdc_stats_dim_cumulative GROUP BY task_code
UNION ALL SELECT 'DIM_DAY', task_code, COUNT(*) FROM cdc.cdc_stats_dim_daily GROUP BY task_code
UNION ALL SELECT 'HOUR', task_code, COUNT(*) FROM cdc.cdc_stats_hourly_overview GROUP BY task_code;

SELECT task_code, topic_name, partition_id, next_offset FROM cdc.cdc_stats_kafka_offset;
