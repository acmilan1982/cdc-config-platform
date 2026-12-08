# LARGE-SCREEN-KAFKA-STATS-001-R1 · 第 2 步远端复审修订 · 实现报告

- 任务编号：`LARGE-SCREEN-KAFKA-STATS-001-R1`
- 复审对象：`55a050612cae5b01fc91becd2ea046475d5827db`
- 分支：`develop`
- 任务基准提交：`63ac5a1199f880b96e4b5ba56fec4277acd28f28`
- 提交/推送状态：未提交、未推送（等待本轮发布授权）；推送前结论仅代表本地工作区
- 数据库写操作：无（未执行任何 DML/DDL）
- ZooKeeper 操作：无

## 1. 下发与同步

- `git fetch origin` 后 `origin/develop = 63ac5a1`，本地 `55a0506` 落后一个提交，可 fast-forward。
- 按授权执行 `git merge --ff-only origin/develop`，`55a0506 → 63ac5a1`，快进不产生合并提交。
- 既有本地改动保留且未被覆盖：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`；来向提交仅改动功能 README 与 R1 提示词，与本地改动无重叠。
- 执行环境：JDK `1.8.0_202`（`JAVA_HOME=/usr/java/latest`）、Maven `3.8.8`、`LANG=en_US.UTF-8`、服务器时区 CST（Asia/Shanghai）。

## 2. 四项修订实现

### 2.1 运行中保留起点变化

- `processOnce` 每轮重新读取 Kafka `beginningOffsets`/`endOffsets`。
- 当前位点低于最早或高于末端时进入 `handleOutOfRange`：先重读 Oracle 已提交 `NEXT_OFFSET`，以其为基准按边界处理。
- 低于最早位置：记录任务、Topic、分区、旧位点、起点及跳过区间，以 CAS 只推进进度（空增量），再从新起点读取；推进 CAS 冲突时进入恢复并重读库内位点重定位。
- 等于末端：等待；高于末端：保持暂停与周期告警。`auto.offset.reset=none` 不变；`poll` 抛出 `OffsetOutOfRangeException` 时同样走越界重核对。

### 2.2 提交结果未知或失败

- 提交失败或结果未知时进入 `RECOVERING`，丢弃内存批次。
- 重读 Oracle 已提交位点失败时保持恢复状态，按 `retry-backoff-ms` 有界退避后再重读，恢复成功前**不 poll、不解析、不重提**。成功后按库内位置 `seek` 并回到 `READY`。
- 保留回滚重读与同位点竞争行为；结果未知时采纳库内已提交位置，不重复计数。

### 2.3 等待与告警

- 追平（等于末端）时使用可中断的有界间隔（`poll-timeout-ms`）后再查 Kafka；高于末端时保持暂停和既有周期告警，并以受控间隔（`retry-backoff-ms`）复查，避免紧循环。
- 新增 `Sleeper` 抽象，默认 `Thread::sleep`；被中断时恢复中断标记并退出本轮，消费线程据此退出等待。启动线程循环未改。

### 2.4 结果码精确校验

- 数值型 `resultCode` 先判 `canConvertToInt()` 再按原始整数匹配 0/1；超出 int 范围（如 `2^32`、`2^32+1`、`-2^32`）即使截断后为 0/1 也判为坏消息。字符串 `"0"/"1"` 口径保留。

## 3. 改动清单

- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngine.java`
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/message/KafkaLogMessageParser.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngineTest.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/RetainingMockConsumer.java`（新增 `pollCount`）
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/message/KafkaLogMessageParserTest.java`
- `docs/features/large-screen/README.md`（R1 状态回写）
- 本报告 `R1-REPORT.md`

## 4. 测试命令与结果

| 命令 | 结果 |
| --- | --- |
| `mvn test -Dtest='KafkaLogMessageParserTest,KafkaBatchAggregatorTest,KafkaStatsConfigLoaderTest,KafkaStatsTopicResolverTest,KafkaStatsResultWriterTest,KafkaStatsBatchServiceTest,KafkaStatsConsumerEngineTest'` | 70 通过，0 失败，`BUILD SUCCESS` |
| `mvn test -Dtest='LogQuery*'` | 108 通过，0 失败，`BUILD SUCCESS`（Oracle 日志查询回归） |
| `mvn clean test`（全量） | 992 用例，5 失败 + 2 错误，`BUILD FAILURE`（均为既有开发库数据漂移，见 §5） |
| `mvn -q -DskipTests package` | 成功，产出 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar` |

Kafka 定向分布：消费者引擎 21、解析 14、聚合 8、结果写入 4、配置 8、Topic 6、事务服务 9。较初版（62）新增 8 项（引擎 +7、解析 +1）。

## 5. 全量失败逐项对照（基准 `3fa1528` 与上轮）

全量失败仍为同样两类、同样 7 项；用例总数由初版 984 增至 992（+8 新用例），失败项未增加：

| # | 测试方法（行） | 本轮结果 | 与基准/上轮 |
| --- | --- | --- | --- |
| 1 | `OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly:43` | `expected <27> but was <30>` | 相同、既有 |
| 2 | `JobFailureServiceTest.existingClosedJobShouldReturnNormalStatus:98` | `expected <正常运行> but was <恢复中>` | 相同、既有 |
| 3 | `JobFailureServiceTest.failureDetail_eventNotInFaultProcess_shouldThrow:215` | `expected <40006> but was <40401>` | 相同、既有 |
| 4 | `JobFailureServiceTest.latestFaultShouldHaveCorrectRestartCount:125` | `expected <1> but was <0>` | 相同、既有 |
| 5 | `JobFailureServiceTest.summaryShouldReturnAllFgActiveLogicalJobs:41` | `expected <true> but was <false>`（≥2 条 `FG_ACTIVE=1`） | 相同、既有 |
| 6 | `JobFailureServiceTest.errorDetailByLogId_shouldReturnContent:235` | `MyBatisSystemException → JdbcType OTHER → Invalid column type: 1111` | 相同、既有 |
| 7 | `JobFailureServiceTest.failureDetailByEvent_shouldReturnContent:200` | `BusinessException: 故障过程不存在或已被排除: faultRootId=341473352776552448` | 相同、既有 |

结论：本轮未新增失败；失败集合与基准 `3fa1528` 及初版报告 §5.2 完全一致，均为开发库实时数据漂移。构建真实状态保留为 `FAILED`。

## 6. 场景—用例证据

| 修订场景 | 用例 | 证据要点 |
| --- | --- | --- |
| 运行中保留起点前移 | `rechecksBeginningWhenRetentionAdvancesAfterOpen` | 起点 0→5 后空增量推进 `(0,5)` 再消费 `(5,6)`，成功 1，位点 6 |
| 推进冲突后按库内位置恢复 | `recoversFromDbPositionAfterAdvanceConflict` | CAS 冲突后采纳库内 7，下一轮 `7→8` 成功 1 |
| 提交未知、首次重读失败、再次成功 | `recoveryRetriesDbReadWithoutPollingUntilSuccess` | 进入 `RECOVERING`，成功前 `pollCount` 不变、无写；恢复后 `0→2` 成功 2，无重复 |
| 回滚重读（保留） | `commitFailureReReadsProgressAndRetriesSameBatch` | 失败留 0，重试后 `→2` |
| 同位点竞争（保留） | `samePositionRaceRepositionsToCommittedValue` | 丢弃旧批次，重定位到已提交 3 |
| 未知结果不重复（保留） | `unknownCommitResultDoesNotDoubleCount` | 采纳已提交 2，不重复 |
| 追平有界等待 | `boundedWaitAtEndUsesConfiguredInterval` | 以 `poll-timeout-ms` 间隔等待，无提交、位点不变 |
| 越界受控间隔 | `outOfRangeRechecksAtControlledInterval` | 以 `retry-backoff-ms` 复查，位点保持、无提交 |
| 停止可退出等待 | `interruptExitsBoundedWait` | 中断标记恢复，本轮返回，无提交 |
| 追平后新消息不丢首条 | `waitsAtEndThenConsumesNewRecord` | 新消息到达后 `200→201`，成功 1 |
| 结果码越界截断 | `rejectsIntegralResultCodeWhoseTruncationWouldBeZeroOrOne`、`skipsOversizedResultCodeAsBadMessage` | 超 int 范围判坏消息；引擎跳过且不计入成功 |

## 7. 未验证事项（与初版一致，未扩大）

1. 真实 Kafka 端到端（Topic 存在性、分区归属、真实 `beginning/end`、再平衡）。
2. 生产者 JSON 契约/脱敏样例；当前仍按数据库列与项目时间约定推断。
3. 真实 Oracle 五表 MERGE 与进度初始化/CAS 的联调。
4. `LARGE_SCREEN_KAFKA_STATS` 配置行缺失（未补写）。
5. 时区跨端；维度值含分隔符的极端情况。

正式验收 A01～A12 维持 `NOT_RUN`。真实 Kafka 消费、共享开发库写入、配置补写、DDL 和生产操作留待单独授权。

## 8. 待办

- 本报告、代码、测试与 README 状态更新需按本轮发布授权提交并推送 `origin/develop` 供远端复审。初版的一次性发布例外不覆盖 R1；授权前不提交、不推送，停在第 2 步等待本轮授权。
