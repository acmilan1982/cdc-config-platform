# LARGE-SCREEN-KAFKA-STATS-001 · 第 2 步 Kafka 消费与汇总写入 · 实现报告

- 任务编号：`LARGE-SCREEN-KAFKA-STATS-001`
- 分支：`develop`
- 任务开始前提交：`3fa152853ab09737bec095c6bb8d06f0f605e565`
- 提交/推送状态：未提交、未推送（等待本次发布授权）；推送前结论仅代表本地工作区
- 数据库写操作：无（本步未执行任何 DML/DDL，未动共享 Oracle）
- ZooKeeper 操作：无

## 1. 任务与范围

按 `docs/features/large-screen/prompts/LARGE-SCREEN-KAFKA-STATS-001.md` 实现第 2 步：

- 新任务编码 `LARGE_SCREEN_KAFKA_STATS` 的配置取值、Topic 解析；
- 单实例独占消费者，只消费分区 0，关闭自动提交与自动重置；
- `CDC_STATS_KAFKA_OFFSET` 进度表的初始化、边界处理与 CAS 推进；
- 五张结果表（累计概览、每日概览、小时概览、维度累计、维度每日）非零增量与进度同事务提交；
- 坏消息跳过、基础设施故障重试、提交失败/未知结果/重启后的恢复；
- 移除大屏专用 Oracle 日志统计调度、日志读表与旧水位更新路径，保留独立日志查询。

本步不涉及查询接口、`top.tables` 读侧改造（第 3 步）、菜单与前端（第 4 步）。

## 2. Git 现场

本任务开始前 `git status --short` 的无关既有改动保持原样、未修改、未暂存：

- `M .claude/settings.local.json`
- `?? docs/prompts/`
- `?? runtime-logs/`

## 3. 改动清单

### 3.1 依赖与配置

- `backend/pom.xml`：新增 `org.apache.kafka:kafka-clients`（版本由 Spring Boot BOM 管理，解析为 3.1.2，兼容 JDK 8）。
- `backend/src/main/resources/application.yml`：新增 `cdc.large-screen.kafka.*`：
  - `bootstrap-servers`（默认空，空时只记录原因并暂停，不连接任何默认 broker）
  - `client-id`、`poll-timeout-ms`、`alarm-interval-seconds`、`retry-backoff-ms`

### 3.2 新增源文件（`.../largescreen/stats/kafka/` 及映射）

- `config/KafkaStatsTaskConfig.java`、`config/KafkaStatsProperties.java`
- `config/KafkaStatsConfigLoader.java`（仅读 `TASK_CODE` 的开关与批大小）
- `config/KafkaStatsTopicResolver.java`（`CDC_SERVER` 唯一登记 → `server-log-topic-name`）
- `config/KafkaStatsStartupException.java`
- `message/ParsedKafkaLog.java`、`message/BadKafkaMessageException.java`、`message/KafkaLogMessageParser.java`
- `algorithm/KafkaBatchAggregationResult.java`、`algorithm/KafkaBatchAggregator.java`、`algorithm/KafkaStatsResultWriter.java`
- `progress/KafkaStatsBatchCommitter.java`、`progress/KafkaStatsBatchService.java`、`progress/KafkaOffsetConflictException.java`
- `consumer/KafkaConsumerFactory.java`、`consumer/DefaultKafkaConsumerFactory.java`
- `consumer/KafkaStatsConsumerEngine.java`、`consumer/KafkaStatsConsumerStartup.java`
- `mapper/KafkaOffsetMapper.java`、`mapper/HourlyOverviewMapper.java`

### 3.3 修改源文件

- `config/StatsConfig.java`：保留 `Clock` Bean；移除已无引用的 `ThreadPoolTaskScheduler` Bean。
- `mapper/CumulativeOverviewMapper.java`、`DailyOverviewMapper.java`、`HourlyOverviewMapper.java`、`DimCumulativeMapper.java`、`DimDailyMapper.java`：移除 `batchId/LAST_BATCH_ID`，改为单一批次时间 `#{batchTime}`，取消 `SYSDATE`；小时表 `UPDATE_TIME` 显式赋值。

### 3.4 删除旧 Oracle 大屏统计链路（仅写侧，查询侧未动）

`algorithm/{BatchAggregator,StatsResultWriter,WatermarkCasUpdater}`、`executor/{RoundExecutor,BatchTransactionExecutor}`、`reader/LogBatchReader`、`lifecycle/{StatsScheduler,StatsRoundRunner,RoundRunResult,RoundRunStatus,DynamicBatchSizeManager,SafeUpperIdProvider,StatsTaskConfigLoader,StatsConfigLoadException}`、`dto/{BatchAggregationResult,BatchResult,RoundResult,LogRecordProjection}`、`mapper/StatsWatermarkMapper`、`config/StatsTaskConfig`。

保留查询与公共读侧：`LargeScreenService(Impl)`、`LargeScreenMapper`、`StatsWatermarkEntity`、`DimKeyBuilder`、`DimType`、`LogQuery*`。

### 3.5 新增测试

`kafka/message/KafkaLogMessageParserTest`、`kafka/algorithm/{KafkaBatchAggregatorTest,KafkaStatsResultWriterTest}`、`kafka/config/{KafkaStatsConfigLoaderTest,KafkaStatsTopicResolverTest}`、`kafka/progress/KafkaStatsBatchServiceTest`、`kafka/consumer/{KafkaStatsConsumerEngineTest,RetainingMockConsumer}`。

### 3.6 删除旧测试

对应 §3.4 旧链路：`BatchAggregatorTest`、`StatsResultWriterTest`、`WatermarkCasUpdaterTest`、`StatsTaskConfigTest`、`BatchTransactionExecutorTest`、`RoundExecutorTest`、`DynamicBatchSizeManagerTest`、`SafeUpperIdProviderTest`、`StatsRoundRunnerTest`、`StatsSchedulerTest`、`StatsTaskConfigLoaderTest`、`LogBatchReaderTest`。

## 4. 关键实现说明

### 4.1 配置与 Topic（R01）

- 只读 `CDC_STATS_TASK_CONFIG.TASK_CODE='LARGE_SCREEN_KAFKA_STATS'` 的 `ENABLED`、`BATCH_SIZE`；缺失/多条/空值/非法 → 抛带原因异常并暂停。
- 先查 `CDC_SERVER` 必须唯一，再按该 `SERVER_ID` 查 `server-log-topic-name`；中心端数量异常、配置缺失/重复/空白 → 暂停。其他 `SERVER_ID` 的配置不参与选择。

### 4.2 消费者与进度（R03）

- `KafkaStatsConsumerEngine`：手动手动 `assign` 分区 0，`enable.auto.commit=false`，`auto.offset.reset=none`，`max.poll.records=batchSize`，String 反序列化。
- 启动以库内 `NEXT_OFFSET` 定位；无进度行时以 beginning 初始化，竞争时读取胜者。
- 边界：进度 < beginning 记录缺口并以空增量 CAS 推进到可读起点；== endOffset 等待；> endOffset 暂停并按 `alarm-interval-seconds` 周期 WARN。
- 保存位置取本批最后一条（含明确跳过）记录 `offset + 1`，非记录条数。
- 每批最多 `BATCH_SIZE` 条；剩余记录通过下一轮 `seek` 重新读取。

### 4.3 解析与聚合（R02/R10/R11）

- `KafkaLogMessageParser` 兼容 camelCase 与 UPPER_SNAKE_CASE；`resultCode` 0/1（整数或文本）；时间支持 `yyyy-MM-dd HH:mm:ss[.fff]`、ISO-8601、epoch 秒/毫秒，统一按 Asia/Shanghai 解释。
- 有效时间优先 `targetTime`，否则 `insertTime`；同一时点归日、归小时。双时间缺失的有效日志只进累计概览与累计维度。
- 维度仅 `SOURCE_DATA_SOURCE`、`TARGET_DB`，沿用 `DimKeyBuilder` 的未识别键口径；小时增量为成功+错误。

### 4.4 事务提交与恢复（R03/R05）

- `KafkaStatsBatchService.commitBatch` 为 `@Transactional(rollbackFor=Exception.class)`：先 CAS 推进进度（影响行数必须为 1，否则抛 `KafkaOffsetConflictException`），再按稳定键序写入非零增量；整批使用一次 `SELECT SYSDATE FROM DUAL` 的库时间。
- 空 poll 不调用提交；整批全部跳过时只提交进度（空增量）。
- 提交异常（回滚、CAS 冲突、结果未知）由引擎重读库内已提交位置并 `seek`，丢弃旧内存批次；重启以库内位置为唯一起点。

### 4.5 启动生命周期（R12 相关）

- `KafkaStatsConsumerStartup` 监听 `ApplicationReadyEvent`：`bootstrap-servers` 为空、任务停用或配置异常时只记录具体原因并暂停，不阻塞应用启动；正常则启动单守护线程循环 `processOnce()`。
- 启动路径不检查/创建表、不清理旧汇总、不重置进度。

## 5. 测试命令与结果

环境：JDK 8、Maven 3.8.8（`/usr/local/maven`），加载 `agent-env.sh`。

| 命令 | 结果 |
| --- | --- |
| `mvn test -Dtest='KafkaLogMessageParserTest,KafkaBatchAggregatorTest,KafkaStatsConfigLoaderTest,KafkaStatsTopicResolverTest,KafkaStatsResultWriterTest,KafkaStatsBatchServiceTest,KafkaStatsConsumerEngineTest'` | 62 通过，0 失败 |
| `mvn test -Dtest='LogQuery*'` | 108 通过，0 失败，`BUILD SUCCESS`（日志查询回归） |
| `mvn -q -DskipTests package` | 成功，产出 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar` |
| `mvn clean test`（全量） | 984 用例，5 失败 + 2 错误，全部位于本次未改动、依赖开发库实时数据的既有用例 |

新增用例分布：解析 13、聚合 8、配置 8、Topic 6、结果写入 4、事务服务 9、消费者引擎 14。

### 5.1 全量失败的全部分组（均与本次改动无关，未修复，未扩大范围）

- `com.bsoft.cdcconfig.monitor.jobfailure.compat.OracleDateMappingTest`：1 失败（`expected 27 but was 30`，日期映射读取开发库实时值）。
- `com.bsoft.cdcconfig.monitor.jobfailure.service.JobFailureServiceTest`：4 失败 + 2 错误（断言“至少 2 条 `FG_ACTIVE=1`”、重启次数、故障过程存在性等开发库实时数据；`MyBatis` 对 NULL 绑定 `JdbcType OTHER`）。

上述类与本次改动文件无引用关系，且属于开发库数据漂移型既有失败，按 CLAUDE.md §16 记录而不在本任务内修复。

### 5.2 基准提交 `3fa1528` 与当前实现的 7 项失败逐项对照

**既有同环境记录（前 4 项已登记）。** 以下记录均判定为任务开始前已存在的开发库数据漂移型失败：

- `docs/baseline/PROJECT_STATUS.md` §2.1：`575 run / 3 failures / 1 error`，列明 `OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly`、`JobFailureServiceTest.latestFaultShouldHaveCorrectRestartCount`、`JobFailureServiceTest.failureDetail_eventNotInFaultProcess_shouldThrow`、`JobFailureServiceTest.failureDetailByEvent_shouldReturnContent`，并注明“在干净 worktree 授权基线复现一致，判定为既有无关失败”；§8 另记“3 failures + 1 error，依赖开发库实时数据，根因待诊断”。
- `docs/baseline/reports/archive/ZK-COMPAT-001/02_READ_ONLY_COMPATIBILITY_VERIFICATION.md`（HEAD=`8822795`）：`OracleDateMappingTest` `expected: <27> but was: <30>`；`JobFailureServiceTest` 1× `FG_ACTIVE` 数据不足 + 9× `NoSuchElementException`；隔离 HEAD 复现一致，结论 `PRE-EXISTING_FAILURE`，且与 Curator/ZK 版本无关。
- `docs/features/job-failure-monitor/REQUIREMENTS.md`：全量后端测试 440 项中 4 项失败（`OracleDateMappingTest` 1 项、`JobFailureServiceTest` 3 项）为任务开始前已存在的开发库数据漂移。

上述记录仅明确覆盖当前 7 项中的 4 项，且未逐个绑定基准提交 `3fa1528`。为完整覆盖 7 项，按授权在隔离 worktree 对基准提交做一次只读复跑。

**复跑方法。**

- 隔离检出：`git worktree add --detach /tmp/base-3fa1528 3fa1528`，worktree HEAD=`3fa152853ab09737bec095c6bb8d06f0f605e565`，不含本任务任何未提交改动。
- 同环境：加载 `agent-env.sh`；JDK `1.8.0_202`（`JAVA_HOME=/usr/java/latest`）、Maven `3.8.8`、`LANG=en_US.UTF-8`、服务器时区 CST（Asia/Shanghai）、本地仓库 `${HOME}/.m2/repository`，与当前实现运行一致。
- 命令：`mvn test -Dtest='OracleDateMappingTest,JobFailureServiceTest' -DfailIfNoTests=false`。
- 只读性：两测试类均为 `@SpringBootTest`；`OracleDateMappingTest` 仅用 `JdbcTemplate` 对 `CDC_JOB_FAILURE_EVENT` 执行 `ROWNUM=1` 查询，`JobFailureServiceTest` 只调用只读 service 方法；对两文件检索 `INSERT/UPDATE/DELETE/MERGE/save/update/delete`、`@Sql`、`@BeforeEach` 写库均无命中。复跑期间未执行任何 DML/DDL，开发库保持只读。

**结果：** 基线 `30 tests, 5 failures + 2 errors`；当前实现同一命令/全量运行同为 `5 failures + 2 errors`。逐项方法名、行号、断言值与异常文本完全一致。

| # | 测试方法（行） | 基线 `3fa1528` 结果 | 当前实现结果 | 判定 |
| --- | --- | --- | --- | --- |
| 1 | `OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly:43` | `AssertionFailedError: expected <27> but was <30>` | 完全相同 | 相同、既有 |
| 2 | `JobFailureServiceTest.existingClosedJobShouldReturnNormalStatus:98` | `expected <正常运行> but was <恢复中>` | 完全相同 | 相同、既有 |
| 3 | `JobFailureServiceTest.failureDetail_eventNotInFaultProcess_shouldThrow:215` | `expected <40006> but was <40401>` | 完全相同 | 相同、既有 |
| 4 | `JobFailureServiceTest.latestFaultShouldHaveCorrectRestartCount:125` | `expected <1> but was <0>` | 完全相同 | 相同、既有 |
| 5 | `JobFailureServiceTest.summaryShouldReturnAllFgActiveLogicalJobs:41` | `expected <true> but was <false>`（要求 ≥2 条 `FG_ACTIVE=1`） | 完全相同 | 相同、既有 |
| 6 | `JobFailureServiceTest.errorDetailByLogId_shouldReturnContent:235` | `MyBatisSystemException → TypeException`：NULL 参数按 `JdbcType OTHER` 绑定 → `SQLException: Invalid column type: 1111` | 完全相同 | 相同、既有 |
| 7 | `JobFailureServiceTest.failureDetailByEvent_shouldReturnContent:200` | `BusinessException: 故障过程不存在或已被排除: faultRootId=341473352776552448` | 完全相同 | 相同、既有 |

**逐项根因（均为开发库实时数据漂移或既有夹具缺口，与本次改动无关）：**

1. 测试硬编码期望“27 日”，而 `CDC_JOB_FAILURE_EVENT` 实时首行日期已变为 30 日。数据漂移。
2. “已关闭任务”夹具对应的实时任务状态已由“正常运行”变为“恢复中”。数据漂移。
3. 实时数据下该事件返回 `40401`（故障过程缺失），而非期望的 `40006`（事件不在故障过程内）。数据形态变化。
4. 实时最新故障的 `RESTART_COUNT_TOTAL` 为 0，非期望的 1。
5. 开发库当前满足 `FG_ACTIVE=1` 的逻辑任务少于 2 条。
6. 测试以 NULL `id` 调用未声明 `jdbcType` 的映射参数，MyBatis 默认 `JdbcType OTHER` 被 Oracle 拒绝（1111）；与空值夹具相关，与本任务无引用关系。
7. `faultRootId=341473352776552448` 在实时库中已不存在或已被排除。

**结论：** 7 项在基准提交 `3fa1528` 与当前实现下逐项完全一致，全部于基准即可复现，本任务改动未引入任何一项，且 7 项均不引用本次新增/修改的 Kafka 类或文件。本任务按 CLAUDE.md §16 记录而不修复、不扩大范围；任务保持 `FAILED`，A01～A12 维持 `NOT_RUN`。隔离 worktree `/tmp/base-3fa1528` 仅用于本次只读复跑，复跑完成后清理，不影响 `develop` 工作区。

## 6. 事务与恢复证据（对应用例）

| 场景 | 用例 | 证据要点 |
| --- | --- | --- |
| 无进度行以 beginning 初始化并消费 | `initializesFromBeginningAndCommitsOffsets` | 初始 0，提交 `0→2`，成功/错误各 1 |
| 非零起点 | `resumesFromNonZeroProgress` | 从 150 起，提交 `150→151` |
| 低于起点缺口推进 | `advancesToBeginningWhenProgressIsBehindRetention` | 空增量 `80→100`，再消费 `100→101` |
| 等于末端等待/新消息 | `waitsAtEndThenConsumesNewRecord` | 等待不写；新消息后 `200→201` |
| 高于末端暂停告警 | `pausesWhenProgressExceedsEnd` | 保持 205，无提交 |
| 批量截断与重读余量 | `truncatesOversizedPollAndReReadsRemainder` | 批次 2：先 `→2`，再读剩余 `2→3` |
| Kafka 与业务 offset 不同 | `savedOffsetFollowsKafkaOffsetNotRecordCount` | 记录 100、105 → 保存 106 |
| 坏消息跳过 | `skipsBadMessageButAdvancesPastIt` | 跳过 offset 0，进度 `→2` |
| 整批跳过只推进位点 | `allSkippedBatchOnlyAdvancesProgress` | 空增量，进度 `→2` |
| 空 poll 不写 | `emptyPollWritesNothing` | 无提交 |
| 提交失败重读重试 | `commitFailureReReadsProgressAndRetriesSameBatch` | 失败留在 0，重试后 `→2` |
| 提交结果未知不重复 | `unknownCommitResultDoesNotDoubleCount` | 恢复采纳已提交 2，不重复 |
| 提交后重启 | `restartResumesFromCommittedProgress` | 新实例从 2 等待，不重复 |
| 同位点竞争 | `samePositionRaceRepositionsToCommittedValue` | 丢弃旧批次，重定位到已提交 3 |
| CAS 影响行数 | `KafkaStatsBatchServiceTest` | 行数 0/2 抛冲突且不写结果表；空增量只推进 |
| 稳定键序、零增量跳过、时间转换 | `KafkaStatsResultWriterTest` | TreeSet 顺序；`sql.Date/Timestamp`；小时=成功+错误 |

## 7. A01～A04、A12 覆盖（本步范围）

- **A01**：配置唯一中心端/Topic、缺失/空白/重复/数量异常、启动不核表不重置——由 `KafkaStatsConfigLoaderTest`、`KafkaStatsTopicResolverTest` 与启动类覆盖判定逻辑；真实库启动结果待联调。
- **A02**：跨小时/跨日、仅 insertTime、双时间缺失——`KafkaBatchAggregatorTest` 覆盖；时区端到端待真实消息验证。
- **A03**：三种位点边界、批次截断、offset 差异、失败不残留、成功不重复——`KafkaStatsConsumerEngineTest`、`KafkaStatsBatchServiceTest` 覆盖；真实 broker/库事务待联调。
- **A04**：整批不可解析——`allSkippedBatchOnlyAdvancesProgress`、坏消息日志覆盖诊断与进度前移；页头时间不变属第 3 步读侧。
- **A12**：重复提交/同位点竞争同一批仅生效一次、进度与成功批次一致——`samePositionRaceRepositionsToCommittedValue` 结合 CAS 语义覆盖消费侧；小时表唯一行依赖 MERGE 主键、维度仅源/目标已由聚合与用例覆盖。`top.tables` 移除属第 3 步，本步未覆盖。

正式验收 A01～A12 维持 `NOT_RUN`。

## 8. 未验证事项

1. **真实 Kafka 端到端**：未连接真实 broker；未验证 Topic 存在性、分区 0 归属、`beginning/end` 实际读取与再平衡行为。
2. **生产者 JSON 契约**：开发库 `CDC_LOG_ERROR` 的 `RAW_MESSAGE` 均为 NULL 且 `raw-message-storage-strategy=NONE`，无脱敏样例；字段名与时间格式按数据库列与项目时间约定推断，需以生产者契约或真实样例确认。
3. **真实 Oracle 写入**：五张结果表 MERGE、`CDC_STATS_KAFKA_OFFSET` 的初始化/CAS 未在真实库执行；SQL 与类型绑定（`java.sql.Date`/`Timestamp`/`util.Date`）待联调验证。
4. **任务配置缺项**：见 §9，未补写。
5. **时区**：假定生产者时间为上海本地时间，跨端未验证。
6. **维度值含分隔符 `|`** 的极端情况未处理（按接入标识不含该字符的约定）。

## 9. `LARGE_SCREEN_KAFKA_STATS` 配置缺项现状

第 1 步实测：`CDC_STATS_TASK_CONFIG` 仅存在 `LARGE_SCREEN_STATS`（`ENABLED=1`、`BATCH_SIZE=100000`），**不存在 `LARGE_SCREEN_KAFKA_STATS` 行**。按现状：启动会记录具体原因并暂停大屏消费，不推进进度、不连接 broker。本步不插入该配置行；需在启动真实消费前另行授权处理。

## 10. 差异检查

- 仅改动本任务范围内的后端 Kafka 写侧、必要依赖/配置、测试与交付文档。
- 删除均为旧 Oracle 大屏统计写侧，查询侧与 `LogQuery*` 未改，`LogQuery*` 回归 108 通过。
- 无关既有改动（`.claude/settings.local.json`、`docs/prompts/`、`runtime-logs/`）保持原样。

## 11. 后续联调前置条件

1. 经独立授权补写 `LARGE_SCREEN_KAFKA_STATS` 任务配置（开关、批大小）。
2. 提供 `CDC_KAFKA_BOOTSTRAP_SERVERS`（及可选 `CDC_KAFKA_*`），确认目标 Topic 与分区 0。
3. 提供生产者 JSON 字段/时间格式契约或脱敏样例，据以确认解析口径。
4. 对共享 Oracle 的真实写入与联调取得单独授权后，核对五表 MERGE 与进度 CAS。
5. 第 3 步完成查询接口与 `top.tables` 移除后，再覆盖 A05～A12 的读侧验收。

## 12. 待办

- 本报告、代码、测试与 README 状态更新需推送至 `origin/develop` 供远端复审；按 CLAUDE.md 先取得本次发布授权。授权前不提交、不推送，停在第 2 步等待复审。
