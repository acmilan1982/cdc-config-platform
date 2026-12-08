# LARGE-SCREEN-KAFKA-STATS-001-R2 · 第 2 步连续位点越界修订 · 实现报告

- 任务编号：`LARGE-SCREEN-KAFKA-STATS-001-R2`
- 复审对象：`36b1e617ae437e680b2083b33a4860757207be2a`
- 分支：`develop`
- 任务基准提交：`300200d15e746124fd8d4bd1035034b56f4af730`
- 提交/推送状态：未提交、未推送（等待本轮发布授权）；推送前结论仅代表本地工作区
- 数据库写操作：无（未执行任何 DML/DDL）
- ZooKeeper 操作：无

## 1. 下发与同步

- `git fetch origin` 后 `origin/develop = 300200d`，本地 `36b1e61` 落后一个提交，可 fast-forward。
- 按授权执行 `git merge --ff-only origin/develop`，`36b1e61 → 300200d`，快进不产生合并提交。
- 来向提交仅改动功能 README 并新增 R2 提示词；既有本地改动保留且未被覆盖：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`，与来向提交无重叠。

## 2. 连续位点越界修订

### 2.1 解除轮内递归重试

- 原实现的 `readBatch()` 捕获 `OffsetOutOfRangeException` 后调用 `handleOutOfRange()`，后者在重定位后又直接调用 `readBatch()`；连续异常会在同一轮内递归重试，绕过外层循环的退避。
- 现将 `handleOutOfRange()` 收敛为纯边界处理：重读 Oracle 已提交 `NEXT_OFFSET`、核对 Kafka `beginning`/`end`、必要时以空增量 CAS 推进缺口、重新 `seek`。处理完毕后**直接结束本轮**，由外层循环调度下一轮，本方法内不再 `poll`。
- 由此保证每轮最多一次 `poll`：越界在轮首检出时本轮零次 poll，`poll` 抛出越界异常时本轮即该次 poll，下一轮才会再次 poll。

### 2.2 有界、可中断退避

- 低于起点：记录任务、Topic、分区、旧位点、起点及跳过区间，以 CAS 只推进进度（空增量），`seek` 到可读起点后按 `retry-backoff-ms` 等待并结束本轮。
- 高于末端：保持暂停与既有周期告警，按 `retry-backoff-ms` 等待并结束本轮。
- 等于末端：等待，使用 `poll-timeout-ms` 的有界、可中断间隔。
- 库内位点落在可读区间内（含重定位后仍越界的竞态）：`seek` 后按 `retry-backoff-ms` 等待并结束本轮，下一轮再消费，消除紧循环。
- `Sleeper` 被中断时恢复中断标记并退出等待；`auto.offset.reset=none` 不变。

### 2.3 延续 R1 恢复约束

- `Oracle` 位点读取失败时保持恢复状态，按 `retry-backoff-ms` 有界退避后再重读；读到已提交位置之前不 poll、不解析、不重提，恢复成功前不重复计数。
- 进度保存、单批事务边界与坏消息跳过处理沿用批准基线，未改动。

## 3. 改动清单

- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngine.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngineTest.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/RetainingMockConsumer.java`（新增可控 `OffsetOutOfRangeException` 模拟）
- `docs/features/large-screen/README.md`（R2 状态回写）
- 本报告 `R2-REPORT.md`

## 4. 测试命令与结果

| 命令 | 结果 |
| --- | --- |
| `mvn test -Dtest='KafkaLogMessageParserTest,KafkaBatchAggregatorTest,KafkaStatsConfigLoaderTest,KafkaStatsTopicResolverTest,KafkaStatsResultWriterTest,KafkaStatsBatchServiceTest,KafkaStatsConsumerEngineTest'` | 72 通过，0 失败，`BUILD SUCCESS` |
| `mvn test -Dtest='LogQuery*'` | 108 通过，0 失败，`BUILD SUCCESS`（Oracle 日志查询回归） |
| `mvn clean test`（全量） | 994 用例，6 失败 + 2 错误，`BUILD FAILURE`（已知 7 项 + 1 项 ZK 时间抖动，见 §5） |
| `mvn -q -DskipTests package` | 成功，产出 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar` |

Kafka 定向分布：消费者引擎 23、解析 14、聚合 8、结果写入 4、配置 8、Topic 6、事务服务 9。较 R1（70）新增 2 项（引擎 21→23）。

## 5. 全量失败逐项对照（与已知 7 项）

全量 994 用例（R1 992，+2 新用例）结果为 6 失败 + 2 错误，共 8 个失败方法。其中 7 项为与基准 `3fa1528` 一致的既有开发库数据漂移，另 1 项为时间敏感抖动：

| # | 测试方法（行） | 本轮结果 | 与已知对照 |
| --- | --- | --- | --- |
| 1 | `OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly:43` | `expected <27> but was <30>` | 已知，既有 |
| 2 | `JobFailureServiceTest.existingClosedJobShouldReturnNormalStatus:98` | `expected <正常运行> but was <恢复中>` | 已知，既有 |
| 3 | `JobFailureServiceTest.failureDetail_eventNotInFaultProcess_shouldThrow:215` | `expected <40006> but was <40401>` | 已知，既有 |
| 4 | `JobFailureServiceTest.latestFaultShouldHaveCorrectRestartCount:125` | `expected <1> but was <0>` | 已知，既有 |
| 5 | `JobFailureServiceTest.summaryShouldReturnAllFgActiveLogicalJobs:41` | `expected <true> but was <false>`（≥2 条 `FG_ACTIVE=1`） | 已知，既有 |
| 6 | `JobFailureServiceTest.errorDetailByLogId_shouldReturnContent:235` | `MyBatisSystemException → JdbcType OTHER → Invalid column type: 1111` | 已知，既有 |
| 7 | `JobFailureServiceTest.failureDetailByEvent_shouldReturnContent:200` | `BusinessException: 故障过程不存在或已被排除: faultRootId=341473352776552448` | 已知，既有 |
| 8 | `ZooKeeperMonitorServiceTest.shouldNotSetScnStaleWhenExactlyAtThreshold:883` | `expected <null> but was <true>`（全量 71s 负载下） | 时间敏感抖动，单独重跑 `Tests run: 1, Failures: 0` 通过 |

结论：第 1～7 项与基准 `3fa1528` 及 R1 报告 §5 完全一致，均为开发库实时数据漂移；第 8 项在第 6 条链路之外，单独重跑即通过，属全量并行负载下的时钟抖动，非本轮引入。本轮两项新增引擎用例均通过，未新增确定性失败。构建真实状态保留为 `FAILED`。

## 6. 场景—用例证据

| 修订场景 | 用例 | 证据要点 |
| --- | --- | --- |
| 连续多轮 `OffsetOutOfRangeException` 分轮处理、每轮一次 poll、退避生效、恢复后首条与汇总仅一次 | `consecutiveOutOfRangeEndsRoundBeforeRetryAndAppliesOnce` | 两次 poll 抛越界各 1 次、每轮退避 7ms；第 3 轮投递 `0→3` 成功 3；下一轮不重复提交 |
| 重定位后仍越界分支 | 同上 | 重读到已提交 0 后 `seek` 再结束本轮，下一轮再 poll 仍越界，仍分轮且退避 |
| 保留起点单次前移分轮推进 | `rechecksBeginningWhenRetentionAdvancesAfterOpen` | 第 1 轮空增量 `(0,5)`、poll=0；第 2 轮 `(5,6)` 成功 1 |
| 保留起点连续前移仅空增量推进缺口 | `consecutiveRetentionAdvanceOnlyAdvancesProgressAcrossRounds` | `(0,3)`、`(3,5)` 两轮均空增量、poll=0；再消费 `(5,6)` 成功 1 |
| 恢复重读不 poll（延续 R1） | `recoveryRetriesDbReadWithoutPollingUntilSuccess` | 恢复成功前 `pollCount` 不变、无写；恢复后 `0→2` 成功 2 |
| 追平等待、越界周期告警、中断退出（延续 R1） | `boundedWaitAtEndUsesConfiguredInterval`、`outOfRangeRechecksAtControlledInterval`、`interruptExitsBoundedWait` | 间隔分别取 `poll-timeout-ms`、`retry-backoff-ms`；中断恢复标记并退出 |

## 7. 未验证事项（与 R1 一致，未扩大）

1. 真实 Kafka 端到端（Topic 存在性、分区归属、真实 `beginning/end`、再平衡）。
2. 生产者 JSON 契约/脱敏样例；当前仍按数据库列与项目时间约定推断。
3. 真实 Oracle 五表 MERGE 与进度初始化/CAS 的联调。
4. `LARGE_SCREEN_KAFKA_STATS` 配置行缺失（未补写）。
5. 时区跨端；维度值含分隔符的极端情况。

正式验收 A01～A12 维持 `NOT_RUN`。真实 Kafka 消费、共享开发库写入、配置补写、DDL 和生产操作留待单独授权。

## 8. 待办

- 本报告、代码、测试与 README 状态更新需按本轮发布授权提交并推送 `origin/develop` 供远端复审。授权前不提交、不推送，停在第 2 步等待本轮授权。
