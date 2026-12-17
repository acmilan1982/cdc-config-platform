-- ============================================================================
-- LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001
-- 审批包 O2-B：隔离 Schema 测试夹具写入与真实事务集成测试【测试写入】
-- 授权拆分：原 O2 拆分为 O2-A 与 O2-B 两个独立子项并分别授权（保留 O2 编号）：
--   * O2-A：仅允许按审批材料新增已列明测试代码、Kafka 管理辅助程序、隔离编译、
--     默认禁用检查及离线定向回归；不授权任何真实 Oracle/Kafka 连接或写入；
--   * O2-B：本文件定义的隔离 Oracle 测试夹具写入及真实事务集成测试（A03TransactionRecoveryIT）。
--   O2-A 与 O2-B 互不推定；Kafka 管理辅助程序（A03KafkaAdminIT/A03KafkaTopicAdmin）与
--   真实事务恢复 IT 分开定义、分开授权。
-- 状态：仅审阅材料，禁止在第一阶段执行；O1 未完成建后复核、O2-A 未完成、K1 未完成创建复核、
--       O2-B 或 K2 未单独明确批准的，不得执行本文件所述任何写操作，也不得运行真实事务集成测试。
-- 运行真实事务恢复 IT 必须同时满足：O1 建后复核通过 + O2-A 已完成 + K1 创建复核通过 +
--       O2-B 明确获批 + K2 明确获批，且均未超各自授权有效期。
-- 审批状态：PENDING_APPROVAL（O2-B 未获批；GitHub 发布仅用于远程复审，不构成执行授权）。
-- 目标库：192.168.174.65:1521/prod.enmotech.com（Oracle 19c 开发库）
-- 目标账号/Schema：LSA03TR01（仅访问其自身 Schema 的 6 张同构表；不访问 CDC 业务 Schema）
-- 凭据：测试通过仓库外 0600 受限配置文件提供 LSA03TR01 连接信息；文件不写入仓库、
--       测试日志/证据不输出口令；JDBC URL/用户必须在运行前断言为 LSA03TR01。
-- 执行者：获批后的 A03TransactionRecoveryIT（通过真实 Spring 代理的 KafkaStatsBatchService、
--         真实 Mapper、真实 Oracle 事务）；夹具重置/预置由测试辅助类执行。
-- 目的：仅对隔离 Schema 中 9 个固定 TASK_CODE 的测试数据做可重复夹具准备与 T01～T08
--       真实事务写入/回滚/恢复验证；不触碰正式消费位点、业务表、正式 Topic。
-- 影响范围：
--   * 表：仅 LSA03TR01 所有的 CDC_STATS_KAFKA_OFFSET 与 5 张 CDC_STATS_* 结果表；
--   * 键：仅白名单 TASK_CODE：
--       LSA03TR01_T01、LSA03TR01_T02、LSA03TR01_T03、LSA03TR01_T04、
--       LSA03TR01_T05、LSA03TR01_T06、LSA03TR01_T07、
--       LSA03TR01_T08A、LSA03TR01_T08B；
--     以及精确 TOPIC_NAME（cdc.a03tr01.t01～t08，PARTITION_ID=0）；
--   * 影响量（单次完整运行，全新环境）：
--       - 夹具重置 DELETE：仅按上述 9 个 TASK_CODE 精确删除，最多删除残留 67 行；
--       - 位点预置 INSERT：9 条（每 TASK_CODE 1 行，PARTITION_ID=0）；
--       - 事务内 CAS UPDATE：每个成功/失败批次 1 行（失败事务回滚后无净影响）；
--       - 五表 MERGE：仅由有效记录与维度键产生，持久化结果行最多 58 行统计行 + 9 行位点 = 67 行；
--       - 无需复跑时总持久化行数仍 <= 67 行；复跑须先报告并取得负责人新的明确授权后，
--         先按精确 TASK_CODE 重置夹具（Kafka 消息首轮上限与复跑限制见 K2）。
-- Kafka 首轮消息上限与复跑限制（K2）：
--   * K2 首轮授权范围严格限定为 31 条合成消息：T01 5、T02 3、T03 3、T04 3、T05 4（3+1）、
--     T06 4（3+1）、T07 3、T08 6（T08A 3 + T08B 3）；T05/T06 后续追加记录与 T08A/T08B 全部
--     记录均已计入本 31 条，禁止自动重新执行整轮生产或追加新的测试消息。
--   * 如需复跑，须先报告：失败原因及已完成用例；各 Topic 已发送消息数量与实际 offset；
--     Oracle 位点及隔离统计表状态；是否需要重置夹具；预计追加消息数量及影响范围；
--     取得新的明确授权后方可复跑。
--   * 测试方案内部既定的消费重试、故障恢复、重启重读不产生新的 Kafka 消息，属于既有测试
--     设计，不属于“额外生产新消息”；不得因此影响 T05～T08 原定恢复验证。
-- 风险说明：
--   * 本批 SQL 若误连 CDC 业务 Schema 将污染业务数据；因此测试在连接后、任何读写前必须断言
--     SESSION_USER=LSA03TR01、CURRENT_SCHEMA=LSA03TR01、六表 OWNER=LSA03TR01、且无同义词；
--     否则立即失败停止，不执行任何写语句。
--   * CAS 与五表 MERGE 由同一个 @Transactional(rollbackFor=Exception.class) 方法在同一
--     DataSourceTransactionManager 事务内执行；T02/T03/T04/T07/T08 的测试侧故障注入在目标
--     SQL 真正执行之后、事务提交之前抛异常，由 Spring 回滚 CAS 与五表写入。
--   * T04 具体保证：MyBatis 拦截器在真实 Executor.update 的 proceed() 返回后计数，仅当精确
--     的 1 次 CAS + 7 次 MERGE（累计1/日1/小时1/维度累计2/维度每日2）全部按序真实执行、
--     每行影响=1、同事务连接 SID 且 isActualTransactionActive()==true 后，才在最后一条
--     DimDailyMapper.mergeIncrement 返回后抛一次性异常（仍在提交前）；未全部命中即测试失败，
--     不得判为通过。抛错前在同一绑定连接读取未提交的 Q 与 7 行作为临时可见证据。
--   * T05 的异常发生在事务代理成功提交返回之后，数据库已提交；包装器在调用前断言无外层事务，
--     代理返回后断言 isActualTransactionActive()==false，再由全新独立物理连接（不同 SID、
--     SET TRANSACTION READ ONLY 为首语句）确认位点 Q 与五表 7 行已提交可见后才抛一次性异常；
--     该异常只用于模拟“调用方观察到提交异常而数据库实际已提交”，不宣称真实 Oracle 网络
--     确认包丢失；若独立连接未看到已提交结果则先失败且不抛模拟异常；测试不得回滚已提交状态。
-- 失败处理与恢复：
--   * 任何身份/对象/白名单不符：立即停止全部客户端与连接，保留脱敏证据，不自动清理、不扩大权限。
--   * 测试中途失败：已提交的隔离测试夹具/位点保留原状等待复审；未提交事务由 Spring 回滚；
--     不执行自动清理脚本；恢复可选为“获批的 O2-B 夹具重置（精确 TASK_CODE）”或“O3 清理包批准后清理”。
--   * 本文件所有 DELETE/INSERT/UPDATE/MERGE 均为 DML，可在显式事务中回滚；测试夹具重置在独立
--     事务/自动提交中执行并记录影响行数，不做 DDL，不隐式提交业务对象。
-- 凭据占位：无真实凭据；连接由测试从受限配置文件读取，SQL 执行账号为 LSA03TR01。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 0. 精确白名单与夹具参数（测试侧常量；任何 SQL 均不得使用通配符）
-- ----------------------------------------------------------------------------
-- TASK_CODE / TOPIC / 用例 / 预置 P / 预期提交 Q（全新 Topic 消息 offset 从 0 开始的示例；
-- 复跑须先报告并按新授权范围执行；复跑时 P 取本次 Kafka 发送回执的实际首条 offset，Q = 本次批最后处理记录 offset + 1）：
--   LSA03TR01_T01  cdc.a03tr01.t01  T01   P=0  Q=5   （5 条消息：有效4 + 无效1）
--   LSA03TR01_T02  cdc.a03tr01.t02  T02   P=0  Q=3   （3 条紧凑夹具；故障事务回滚，无结果行）
--   LSA03TR01_T03  cdc.a03tr01.t03  T03   P=0  Q=3   （3 条；累计 MERGE 后故障回滚）
--   LSA03TR01_T04  cdc.a03tr01.t04  T04   P=0  Q=3   （3 条；五表全部写入后提交前故障回滚）
--   LSA03TR01_T05  cdc.a03tr01.t05  T05   P=0  Q=4   （3 条首次批 + 1 条后续追加消息）
--   LSA03TR01_T06  cdc.a03tr01.t06  T06   P=0  Q=4   （3 条首次批 + 1 条后续追加消息）
--   LSA03TR01_T07  cdc.a03tr01.t07  T07   P=0  Q=3   （3 条；提交异常后恢复读位点有限失败）
--   LSA03TR01_T08A cdc.a03tr01.t08  T08A  P=0  Q=3   （T03 型回滚后同进程重试）
--   LSA03TR01_T08B cdc.a03tr01.t08  T08B  P=3  Q=6   （T04 型回滚后关闭旧实例，新引擎重读）
-- 说明：T08A/T08B 共用 cdc.a03tr01.t08，但各自使用独立 TASK_CODE 与互不重叠的消息 offset 区间；
--       必须严格串行：先发送并完整执行 T08A（含故障回滚、同进程重试提交及重启不重复验证），
--       调用 engine.close() 并确认其真实 Consumer 已关闭后，才向 Topic 写入 T08B 的 3 条消息，
--       再创建/启动 T08B 的新 Consumer 与引擎；禁止并发生产或消费。
--       T08B 的 P_B 取 T08B 首条发送回执 offset（全新=3，必须等于 T08A 区间结束 offset），
--       区间连续且不重叠；断言 T08A poll 仅含 9181 前缀/其区间、T08B poll 仅含 9182 前缀/
--       其区间，无跨区间消息。P 由实际发送回执计算，兼容获批复跑后的累积 offset。
--       若实际 poll 切片小于批量，引擎按实际切片提交；测试按实际收到记录的 offset 区间计算
--       每一批的 Q 与预期增量，不假设一次 poll 必取满，也不使用固定 Q 代替实际结果。

-- ----------------------------------------------------------------------------
-- 1. 每次运行前的夹具重置（测试辅助类在真实事务外执行；精确 TASK_CODE 绑定）
--    绑定参数：:task_code VARCHAR2（只能取上方 9 个白名单值之一）
--              :topic     VARCHAR2（只能取该 TASK_CODE 对应的精确 TOPIC_NAME）
--    影响量：每个 TASK_CODE 至多删除 6 表历史行（正常空环境为 0 行）；无其他键受影响。
-- ----------------------------------------------------------------------------
DELETE FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_DAILY_OVERVIEW      WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_HOURLY_OVERVIEW     WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_DIM_CUMULATIVE      WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_DIM_DAILY           WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE = :task_code
   AND TOPIC_NAME = :topic
   AND PARTITION_ID = 0;

-- ----------------------------------------------------------------------------
-- 2. 隔离位点预置（真实 Mapper KafkaOffsetMapper.insertIfAbsent，等价 SQL）
--    绑定参数：:task_code VARCHAR2（白名单）
--              :topic     VARCHAR2（精确专用 Topic）
--              :partition NUMBER(10,0) = 0
--              :next_offset NUMBER(19,0) = P（本次该用例首条消息的实际 Kafka offset，
--                          由同步 send 回执 topic/partition/offset 取得；全新环境为 0）
--    预期影响：1 行（若已存在同键 0 行，测试断言行值为 P；不存在则停止）。
--    说明：预置在故障注入窗口外完成，随后断言 selectNextOffset 返回 P，避免 open() 的
--          初始化 insertIfAbsent 干扰故障批；引擎 open() 读到 P 后按该位点 seek。
-- ----------------------------------------------------------------------------
INSERT INTO CDC_STATS_KAFKA_OFFSET (
  TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, CREATE_TIME, UPDATE_TIME
)
SELECT :task_code, :topic, :partition, :next_offset, SYSDATE, SYSDATE
  FROM DUAL
 WHERE NOT EXISTS (
   SELECT 1 FROM CDC_STATS_KAFKA_OFFSET
    WHERE TASK_CODE = :task_code
      AND TOPIC_NAME = :topic
      AND PARTITION_ID = :partition
 );

-- ----------------------------------------------------------------------------
-- 3. 运行时读取语句（只读；不改变数据库状态）
-- ----------------------------------------------------------------------------
-- 3.1 批次数据库时间（KafkaStatsBatchService.commitBatch 内 JdbcTemplate 查询）：
SELECT SYSDATE FROM DUAL;

-- 3.2 恢复/初始化读取位点（KafkaOffsetMapper.selectNextOffset）：
SELECT NEXT_OFFSET
  FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE = :task_code
   AND TOPIC_NAME = :topic
   AND PARTITION_ID = :partition;

-- 3.3 独立核对连接（每次新建物理连接；SET TRANSACTION READ ONLY 必须为该事务首条语句）：
SET TRANSACTION READ ONLY;
SELECT USER AS SESSION_USER,
       SYS_CONTEXT('USERENV', 'SESSION_USER') AS SESSION_USER_CTX,
       SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') AS CURRENT_SCHEMA,
       SYS_CONTEXT('USERENV', 'SID') AS SID
  FROM DUAL;
SELECT NEXT_OFFSET
  FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE = :task_code
   AND TOPIC_NAME = :topic
   AND PARTITION_ID = 0;
SELECT TASK_CODE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID,
       CREATE_TIME, UPDATE_TIME
  FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE = :task_code;
SELECT TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID,
       CREATE_TIME, UPDATE_TIME
  FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE = :task_code ORDER BY STAT_DATE;
SELECT TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE = :task_code ORDER BY STAT_HOUR;
SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
       LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME
  FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE = :task_code
 ORDER BY DIM_TYPE, DIM_VALUE;
SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
       LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME
  FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE = :task_code
 ORDER BY DIM_TYPE, DIM_VALUE, STAT_DATE;
-- 核对后 ROLLBACK/关闭该独立连接；不写任何数据。

-- ----------------------------------------------------------------------------
-- 4. 批次提交事务内实际写入语句（来源：生产 Mapper 注解 SQL 原文；均为 JDBC 绑定参数）
--    Spring 代理：KafkaStatsBatchService.commitBatch @Transactional(rollbackFor=Exception.class)
--    同一事务内按顺序执行：3.1 SELECT SYSDATE → 4.1 CAS UPDATE → 4.2～4.6 五表 MERGE。
--    若 result.hasIncrements()==false（全为无效消息或空结果），仅执行 4.1 CAS。
-- ----------------------------------------------------------------------------

-- 4.1 CAS 推进位点：KafkaOffsetMapper.casAdvance
-- 绑定参数：
--   :taskCode VARCHAR2(64) 白名单；:topic VARCHAR2(249) 精确 Topic；:partition NUMBER=0
--   :oldOffset NUMBER(19,0) = 引擎当前内存位点（预期库内旧位置 P/上一批 Q）
--   :newOffset NUMBER(19,0) = 本批最后处理记录 offset + 1（占位无效消息也推进）
--   :batchTime DATE = 3.1 查询所得同一批次数据库时间
-- 预期影响：恰好 1 行；若返回 0 行则抛 KafkaOffsetConflictException 并回滚整个事务。
UPDATE CDC_STATS_KAFKA_OFFSET
   SET NEXT_OFFSET = :newOffset,
       UPDATE_TIME = :batchTime
 WHERE TASK_CODE = :taskCode
   AND TOPIC_NAME = :topic
   AND PARTITION_ID = :partition
   AND NEXT_OFFSET = :oldOffset;

-- 4.2 累计总览 MERGE：CumulativeOverviewMapper.mergeIncrement
-- 绑定参数：:taskCode；:successInc NUMBER；:errorInc NUMBER；:batchTime DATE
-- 每条有效成功记录 successInc+1，errorInc 不变；有效错误记录 errorInc+1，successInc 不变；
-- 无效消息不产生 MERGE。预期影响 1 行（不存在则 INSERT，存在则 UPDATE 累加）。
MERGE INTO CDC_STATS_CUMULATIVE_OVERVIEW t
USING (SELECT :taskCode AS task_code FROM DUAL) s
ON (t.TASK_CODE = s.task_code)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + :successInc,
  ERROR_COUNT = ERROR_COUNT + :errorInc,
  TOTAL_COUNT = TOTAL_COUNT + :successInc + :errorInc,
  UPDATE_TIME = :batchTime
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
  CREATE_TIME, UPDATE_TIME
) VALUES (
  :taskCode, :successInc, :errorInc, :successInc + :errorInc,
  :batchTime, :batchTime
);

-- 4.3 每日总览 MERGE：DailyOverviewMapper.mergeIncrement
-- 绑定参数：:taskCode；:statDate DATE（按有效时间 Asia/Shanghai 取日，仅有效时间非空记录）；
--           :successInc；:errorInc；:batchTime
-- 预期影响 1 行/键（TASK_CODE + STAT_DATE）。
MERGE INTO CDC_STATS_DAILY_OVERVIEW t
USING (SELECT :taskCode AS task_code, :statDate AS stat_date FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.STAT_DATE = s.stat_date)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + :successInc,
  ERROR_COUNT = ERROR_COUNT + :errorInc,
  TOTAL_COUNT = TOTAL_COUNT + :successInc + :errorInc,
  UPDATE_TIME = :batchTime
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
  CREATE_TIME, UPDATE_TIME
) VALUES (
  :taskCode, :statDate, :successInc, :errorInc,
  :successInc + :errorInc, :batchTime, :batchTime
);

-- 4.4 小时总览 MERGE：HourlyOverviewMapper.mergeIncrement
-- 绑定参数：:taskCode；:statHour DATE（上海本地整点 TRUNC 到小时，仅有效时间非空记录）；
--           :increment NUMBER = 该小时成功+错误记录数；:batchTime
-- 预期影响 1 行/键（TASK_CODE + STAT_HOUR）；小时表无 LAST_BATCH_ID/CREATE_TIME。
MERGE INTO CDC_STATS_HOURLY_OVERVIEW t
USING (SELECT :taskCode AS task_code, :statHour AS stat_hour FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.STAT_HOUR = s.stat_hour)
WHEN MATCHED THEN UPDATE SET
  TOTAL_COUNT = TOTAL_COUNT + :increment,
  UPDATE_TIME = :batchTime
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME
) VALUES (
  :taskCode, :statHour, :increment, :batchTime
);

-- 4.5 维度累计 MERGE：DimCumulativeMapper.mergeIncrement
-- 绑定参数：:taskCode；:dimType（仅 'SOURCE_DATA_SOURCE' 或 'TARGET_DB'）；
--           :dimValue（来源/目标机构标识；缺失时聚合器回退占位值）；:successInc；:errorInc；
--           :batchTime
-- 每条有效记录写 2 个维度键；无效消息不产生 MERGE；预期影响 1 行/（TASK_CODE,DIM_TYPE,DIM_VALUE）。
MERGE INTO CDC_STATS_DIM_CUMULATIVE t
USING (SELECT :taskCode AS task_code, :dimType AS dim_type,
              :dimValue AS dim_value FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.DIM_TYPE = s.dim_type
    AND t.DIM_VALUE = s.dim_value)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + :successInc,
  ERROR_COUNT = ERROR_COUNT + :errorInc,
  TOTAL_COUNT = TOTAL_COUNT + :successInc + :errorInc,
  UPDATE_TIME = :batchTime
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT,
  TOTAL_COUNT, CREATE_TIME, UPDATE_TIME
) VALUES (
  :taskCode, :dimType, :dimValue, :successInc, :errorInc,
  :successInc + :errorInc, :batchTime, :batchTime
);

-- 4.6 维度每日 MERGE：DimDailyMapper.mergeIncrement
-- 绑定参数：:taskCode；:dimType；:dimValue；:statDate（仅有效时间非空记录）；:successInc；
--           :errorInc；:batchTime
-- 每条有效且有效时间非空记录写 2 个维度键；预期影响 1 行/
-- （TASK_CODE,DIM_TYPE,DIM_VALUE,STAT_DATE）。
MERGE INTO CDC_STATS_DIM_DAILY t
USING (SELECT :taskCode AS task_code, :dimType AS dim_type,
              :dimValue AS dim_value, :statDate AS stat_date FROM DUAL) s
ON (t.TASK_CODE = s.task_code AND t.DIM_TYPE = s.dim_type
    AND t.DIM_VALUE = s.dim_value AND t.STAT_DATE = s.stat_date)
WHEN MATCHED THEN UPDATE SET
  SUCCESS_COUNT = SUCCESS_COUNT + :successInc,
  ERROR_COUNT = ERROR_COUNT + :errorInc,
  TOTAL_COUNT = TOTAL_COUNT + :successInc + :errorInc,
  UPDATE_TIME = :batchTime
WHEN NOT MATCHED THEN INSERT (
  TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE,
  SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
  CREATE_TIME, UPDATE_TIME
) VALUES (
  :taskCode, :dimType, :dimValue, :statDate,
  :successInc, :errorInc, :successInc + :errorInc,
  :batchTime, :batchTime
);

-- 说明：以上 Mapper MERGE 均不写 LAST_BATCH_ID，该列在隔离 Schema 中保持 NULL；测试快照按
--       实际列值核对（NULL），不假设其被赋值。无其他表/序列/过程/触发器写入。

-- ----------------------------------------------------------------------------
-- 5. 各用例预期绑定值与持久化结果（单次完整运行，全新 Topic；获批复跑以实际回执 offset 为准）
-- ----------------------------------------------------------------------------
-- 紧凑夹具（T02/T03/T04/T07/T08A/T08B；3 条消息：有效成功1、有效错误1、无效1）
--   有效记录：resultCode=0/1，targetTime=2026-12-17 09:10:00 / 09:25:00，
--             sourceDataSourceId=A03TR01-SRC-F，targetDataSourceId=A03TR01-TGT-F
--   消息累计成功/错误：successInc=1, errorInc=1, total=2
--   成功提交后的 MERGE 绑定：
--     累计： taskCode, successInc=1, errorInc=1, batchTime=SYSDATE绑定值
--     日：   statDate=2026-12-17 00:00:00, successInc=1, errorInc=1
--     小时： statHour=2026-12-17 09:00:00, increment=2
--     维度累计：SOURCE_DATA_SOURCE / A03TR01-SRC-F (1,1)；
--               TARGET_DB / A03TR01-TGT-F (1,1)
--     维度每日：SOURCE_DATA_SOURCE / A03TR01-SRC-F / 2026-12-17 (1,1)；
--               TARGET_DB / A03TR01-TGT-F / 2026-12-17 (1,1)
--   持久化最多 7 统计行 + 1 位点行（T02/T03/T04 失败回滚后仅保留预置位点行 P，统计 0 行）。
--
-- T01 夹具（5 条消息：有效成功2、有效错误2、无效1）：
--   有效总增量：success=2, error=2, total=4；无效消息不计数但推进位点；
--   预期持久化 13 统计行 + 1 位点行：
--     累计 1；日(2026-12-16) 1；小时行 3（09:00=1, 10:00=2, 11:00=1）；
--     维度累计 4（SRC-A 1/1/2，SRC-B 1/1/2，TGT-A 2/1/3，TGT-B 0/1/1，按 DIM_TYPE/DIM_VALUE 精确绑定）；
--     维度每日 4（同上 4 键，STAT_DATE=2026-12-16）。
--   实际 poll 可能分成多批；每批按实际切片独立计算绑定/增量并逐批核对独立快照，最终合计如上。
--
-- T05/T06 后续追加消息（1 条有效成功，offset 紧随首批之后）：
--   有效记录：resultCode=0, targetTime=2026-12-17 11:05:00,
--             source=A03TR01-SRC-FU, target=A03TR01-TGT-FU
--   追加后合并绑定：累计 total (2,1)；日 2026-12-17 (2,1)；小时 09:00=2 与 11:00=1；
--     维度累计 4 键（SRC-F 1/1/2，TGT-F 1/1/2，SRC-FU 1/0/1，TGT-FU 1/0/1）；
--     维度每日 4 键（同上，2026-12-17）。
--   最终持久化 12 统计行 + 1 位点行（Q=P+4）。
--
-- 单次完整运行持久化总计（9 个 TASK_CODE）：
--   T01 13 + T02 0 + T03 0 + T04 0 + T05 12 + T06 12 + T07 7 + T08A 7 + T08B 7 = 58 统计行
--   位点行 9（每个 TASK_CODE 1 行） => 最多 67 行；T04 事务内临时可见 7 行在回滚后不持久化。
--   每次 commitBatch 事务内最多 1 次 CAS UPDATE + 7 次 MERGE（紧凑夹具）或按 T01 实际切片键数；
--   全流程消息数 31 条（Kafka Topic 见 APPROVAL.md K2）。
