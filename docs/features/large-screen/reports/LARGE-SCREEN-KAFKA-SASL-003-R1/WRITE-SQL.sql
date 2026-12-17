-- ============================================================================
-- LARGE-SCREEN-KAFKA-SASL-003-R1 · Oracle 写入语句审阅文件
-- 仅供负责人审阅；本文件未被也不会在第一阶段预检中执行。
-- 目标库：开发 Oracle 192.168.174.65:1521/prod.enmotech.com，用户/Schema：CDC
-- 来源：当前生产代码 Mapper 注解（MyBatis #{} 绑定参数保持原样），
--       已按 LARGE-SCREEN-KAFKA-SASL-003-R1 当前 HEAD 核对，与基线 223c058 后无变更。
-- 写前基线（2026-12-17 只读快照，详见 APPROVAL.md / 外置快照目录）：
--   Oracle NEXT_OFFSET = 91,334,104（唯一已有位点行）
--   五表行数：累计 1 / 每日 8 / 小时 30 / 维度累计 3 / 维度每日 18
--   Kafka beginning = 3,267,597；end = 119,369,278；位点距离 = 28,035,174
-- 本轮授权申请仅包含：五张统计表的产品增量合并（含新键 INSERT）
--                      + CDC_STATS_KAFKA_OFFSET 唯一现有行的 CAS UPDATE
-- 明确禁止：无位点初始化 INSERT、缺口自动跳过、手工 DML/DDL、
--           40/41/43 脚本、其他任务/表写入、位点回拨、清库。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 事务内先执行的只读语句（KafkaStatsBatchService.java:65）
-- batchTime 由数据库时间取得，同一批次所有写语句共用同一个 batchTime。
-- SELECT SYSDATE FROM DUAL;   -- 读：jdbcTemplate.queryForObject(..., Date.class)

-- ----------------------------------------------------------------------------
-- 1. 进度 CAS 更新（本轮申请授权）
-- 来源：KafkaOffsetMapper.java:44-53 casAdvance
-- 触发：每个非空批次 / 位点缺口只推进分支 / 正常批次
-- 绑定参数：
--   taskCode  = 任务代码，预期固定 LARGE_SCREEN_KAFKA_STATS（来自 CDC_STATS_TASK_CONFIG）
--   topic     = 日志 Topic，预期固定 cdc.sync.server.logs.v1（来自 CDC_SERVER_CONFIG）
--   partition = 分区号，固定 0
--   oldOffset = 本批消费前引擎内存中的预期旧位点（必须是库内当前 NEXT_OFFSET）
--   newOffset = 本批实际处理到的最后一条记录 offset + 1（空结果缺口推进时为 beginning）
--   batchTime = 本事务内 SELECT SYSDATE FROM DUAL 取得的时间
-- 约束：影响行数必须 = 1；否则抛出 KafkaOffsetConflictException，整个事务回滚。
-- ----------------------------------------------------------------------------
UPDATE CDC_STATS_KAFKA_OFFSET SET
NEXT_OFFSET = #{newOffset}, UPDATE_TIME = #{batchTime}
WHERE TASK_CODE = #{taskCode} AND TOPIC_NAME = #{topic}
AND PARTITION_ID = #{partition} AND NEXT_OFFSET = #{oldOffset};

-- ----------------------------------------------------------------------------
-- 2. 累计概览增量合并（本轮申请授权）
-- 来源：CumulativeOverviewMapper.java:14-28 mergeIncrement
-- 触发：批次存在有效记录且 result.hasIncrements() == true（successInc>0 或 errorInc>0），
--       且该键增量非零；每批每键 1 次。
-- 键：TASK_CODE（预期 LARGE_SCREEN_KAFKA_STATS）
-- 绑定：successInc=本批该键 resultCode==0 的条数；errorInc=resultCode!=0 的条数；
--       batchTime=事务内数据库时间。
-- 影响：键已存在则更新 1 行；不存在则插入 1 行（LAST_BATCH_ID 不写入）。
-- ----------------------------------------------------------------------------
MERGE INTO CDC_STATS_CUMULATIVE_OVERVIEW t
USING (SELECT #{taskCode} AS task_code FROM DUAL) s
ON (t.TASK_CODE = s.task_code)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + #{successInc},
  ERROR_COUNT = ERROR_COUNT + #{errorInc},
  TOTAL_COUNT = TOTAL_COUNT + #{successInc} + #{errorInc},
  UPDATE_TIME = #{batchTime}
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
  CREATE_TIME, UPDATE_TIME
) VALUES (
  #{taskCode}, #{successInc}, #{errorInc}, #{successInc} + #{errorInc},
  #{batchTime}, #{batchTime}
);

-- ----------------------------------------------------------------------------
-- 3. 每日概览增量合并（本轮申请授权）
-- 来源：DailyOverviewMapper.java:14-28 mergeIncrement
-- 触发：有效记录存在有效时间（targetTime，其次 insertTime），按上海本地自然日归属；
--       该键 successInc/errorInc 非零；每批每个日期键 1 次。
-- 键：TASK_CODE + STAT_DATE（STAT_DATE 由 java.sql.Date.valueOf(day) 传入）
-- 绑定：statDate=上海本地自然日；successInc/errorInc/batchTime 同上。
-- 影响：键已存在则更新 1 行；不存在则插入 1 行。迟到消息可更新历史日期。
-- ----------------------------------------------------------------------------
MERGE INTO CDC_STATS_DAILY_OVERVIEW t
USING (SELECT #{taskCode} AS task_code, #{statDate} AS stat_date FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.STAT_DATE = s.stat_date)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + #{successInc},
  ERROR_COUNT = ERROR_COUNT + #{errorInc},
  TOTAL_COUNT = TOTAL_COUNT + #{successInc} + #{errorInc},
  UPDATE_TIME = #{batchTime}
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
  CREATE_TIME, UPDATE_TIME
) VALUES (
  #{taskCode}, #{statDate}, #{successInc}, #{errorInc},
  #{successInc} + #{errorInc}, #{batchTime}, #{batchTime}
);

-- ----------------------------------------------------------------------------
-- 4. 小时概览增量合并（本轮申请授权）
-- 来源：HourlyOverviewMapper.java:15-25 mergeIncrement
-- 触发：有效记录存在有效时间，按上海本地整点归属；该键增量 > 0；每批每小时键 1 次。
-- 键：TASK_CODE + STAT_HOUR（STAT_HOUR 由 java.sql.Timestamp.valueOf(hour) 传入）
-- 绑定：statHour=上海本地整点；increment=successInc+errorInc；
--       batchTime=事务内数据库时间。
-- 影响：键已存在则更新 1 行；不存在则插入 1 行。
-- ----------------------------------------------------------------------------
MERGE INTO CDC_STATS_HOURLY_OVERVIEW t
USING (SELECT #{taskCode} AS task_code, #{statHour} AS stat_hour FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.STAT_HOUR = s.stat_hour)
WHEN MATCHED THEN UPDATE SET
  TOTAL_COUNT = TOTAL_COUNT + #{increment},
  UPDATE_TIME = #{batchTime}
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME
) VALUES (
  #{taskCode}, #{statHour}, #{increment}, #{batchTime}
);

-- ----------------------------------------------------------------------------
-- 5. 维度累计增量合并（本轮申请授权）
-- 来源：DimCumulativeMapper.java:14-30 mergeIncrement
-- 触发：每个有效记录均产生两个维度键（SOURCE_DATA_SOURCE、TARGET_DB），
--       按批次聚合后该键增量非零；每批每维度键 1 次。
-- 键：TASK_CODE + DIM_TYPE + DIM_VALUE
-- 绑定：dimType 仅 SOURCE_DATA_SOURCE / TARGET_DB；
--       dimValue 来自 sourceDataSourceId/targetDataSourceId（trim 后为空用保留键
--       __UNIDENTIFIED_SOURCE__ / __UNIDENTIFIED_TARGET__）；
--       successInc=resultCode==0 条数；errorInc=resultCode!=0 条数；batchTime 同上。
-- 影响：键已存在则更新 1 行；不存在则插入 1 行。
-- ----------------------------------------------------------------------------
MERGE INTO CDC_STATS_DIM_CUMULATIVE t
USING (SELECT #{taskCode} AS task_code, #{dimType} AS dim_type,
  #{dimValue} AS dim_value FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.DIM_TYPE = s.dim_type
  AND t.DIM_VALUE = s.dim_value)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + #{successInc},
  ERROR_COUNT = ERROR_COUNT + #{errorInc},
  TOTAL_COUNT = TOTAL_COUNT + #{successInc} + #{errorInc},
  UPDATE_TIME = #{batchTime}
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT,
  TOTAL_COUNT, CREATE_TIME, UPDATE_TIME
) VALUES (
  #{taskCode}, #{dimType}, #{dimValue}, #{successInc}, #{errorInc},
  #{successInc} + #{errorInc}, #{batchTime}, #{batchTime}
);

-- ----------------------------------------------------------------------------
-- 6. 维度每日增量合并（本轮申请授权）
-- 来源：DimDailyMapper.java:14-32 mergeIncrement
-- 触发：有效记录存在有效时间，按上海本地自然日归属；每个有效记录产生两个维度键，
--       批次聚合后该键增量非零；每批每个 (维度,日期) 键 1 次。
-- 键：TASK_CODE + DIM_TYPE + DIM_VALUE + STAT_DATE
-- 绑定：dimType/dimValue/statDate/successInc/errorInc/batchTime 同上。
-- 影响：键已存在则更新 1 行；不存在则插入 1 行。
-- ----------------------------------------------------------------------------
MERGE INTO CDC_STATS_DIM_DAILY t
USING (SELECT #{taskCode} AS task_code, #{dimType} AS dim_type,
  #{dimValue} AS dim_value, #{statDate} AS stat_date FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.DIM_TYPE = s.dim_type
  AND t.DIM_VALUE = s.dim_value AND t.STAT_DATE = s.stat_date)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + #{successInc},
  ERROR_COUNT = ERROR_COUNT + #{errorInc},
  TOTAL_COUNT = TOTAL_COUNT + #{successInc} + #{errorInc},
  UPDATE_TIME = #{batchTime}
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE,
  SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
  CREATE_TIME, UPDATE_TIME
) VALUES (
  #{taskCode}, #{dimType}, #{dimValue}, #{statDate},
  #{successInc}, #{errorInc}, #{successInc} + #{errorInc},
  #{batchTime}, #{batchTime}
);

-- ----------------------------------------------------------------------------
-- 7. 位点无记录初始化 INSERT（本轮明确禁止触发）
-- 来源：KafkaOffsetMapper.java:28-39 insertIfAbsent / KafkaStatsBatchService.java:41-58
-- 触发：仅当 CDC_STATS_KAFKA_OFFSET 无该任务/Topic/分区行时；或以 beginning 初始化。
-- 当前现场已存在唯一行，且本轮授权不包含任何 INSERT 到 CDC_STATS_KAFKA_OFFSET。
-- 若发现无位点、重复位点、位点缺失或恢复重读为 null，应停止并报告，禁止初始化。
-- ----------------------------------------------------------------------------
-- INSERT INTO CDC_STATS_KAFKA_OFFSET (
--   TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, CREATE_TIME, UPDATE_TIME
-- ) SELECT #{taskCode}, #{topic}, #{partition}, #{nextOffset}, SYSDATE, SYSDATE
-- FROM DUAL WHERE NOT EXISTS (
--   SELECT 1 FROM CDC_STATS_KAFKA_OFFSET
--   WHERE TASK_CODE = #{taskCode} AND TOPIC_NAME = #{topic}
--   AND PARTITION_ID = #{partition}
-- );

-- ----------------------------------------------------------------------------
-- 其他说明：
-- 1) 当前代码中本消费链路没有 DELETE / TRUNCATE / CREATE / ALTER / DROP / 匿名 PL/SQL。
-- 2) 上述 1~6 在同一 Spring @Transactional(rollbackFor = Exception.class) 事务内执行；
--    顺序：SELECT SYSDATE → 进度 CAS UPDATE → 五表 MERGE（按累计、每日、小时、
--    维度累计、维度每日，键按 TreeSet 稳定序遍历；空增量只执行进度 CAS）。
-- 3) 任一步失败或 CAS 影响行数不为 1，整个事务回滚，不提交部分统计或位点。
-- 4) 已提交批次不会因后续停止或异常撤销；恢复须另行提交五表+位点一致方案并获批准。
-- ============================================================================
