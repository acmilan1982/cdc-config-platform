# LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001 验收证据清单

- 任务编号：`LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001`
- 分支：`develop`
- 任务开始 HEAD：`9722c3169accdb70950146514970eb3370a2e736`
- 交付方式：仅工作区修改与新增，未暂存、未提交、未推送；等待 GPT 复审及单独发布授权
- 执行边界：本任务仅执行离线测试代码修改、隔离编译、定向离线单测与静态检查。未连接真实数据库、Kafka、ZooKeeper；未执行 SQL、迁移、真实集成测试或业务消息重放；未启动或停止任何前后端服务；未启用 `a03it.enabled` 或任何真实管理开关。

## 证据类型与状态口径

| 标记 | 含义 |
|---|---|
| 已核实 | 本任务实际执行的离线编译、定向单测结果，或本任务完成的静态核对 |
| 仅有回传 | 历史任务在仓库内报告 / 接受记录中的回传结论；本任务未重复执行原始环境操作，原始日志与截图未提交仓库 |
| 待补测 | 仍可离线补充、但本轮未完成的最小验证缺口 |
| 需另批真实操作 | 需要真实隔离 Oracle / Kafka / 进程终止 / 运行中服务 / 页面人工目测，必须先取得负责人单独审批与隔离资源 |

状态口径：

- 原 A03 历史子项仍为 `BLOCKED`；真实 T01～T08 未执行。
- A48～A70 正式验收执行状态仍为 `NOT_RUN`；本清单只描述证据覆盖与缺口，不改写 `ACCEPTANCE.md` 状态列。
- 已有回传、台账收敛项或实现接受记录不得冒充正式验收通过。

## 一、代码变更与隔离验证记录

### 1. 复用并修改的已有 A03 文件（9 个）

- `A03TransactionRecoveryIT.java`：适配 60 秒定时提交边界，保留 T01～T08 真实事务代理、独立连接快照、回滚、提交成功后调用方异常、重启与恢复断言；全部 `@Test` 均保留 `@EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")`。
- `A03ExpectedLedger.java`：新增跨批提交区间 `previewCommitRange`、`commitPreview`、预期快照等独立账本能力；不调用生产解析器 / 聚合器生成期望值。
- `A03CommitBoundaryCommitter.java`：记录提交边界调用、提交后钩子异常链、验证自身失败与注入故障区分。
- `A03MyBatisFaultInterceptor.java`：改为 `Executor.update` 调用级独立上下文、`StatementHandler.prepare` 捕获、执行后核对影响行数与对应关系、`finally` 清理。
- `A03ExternalConfigLoader.java`：新增精确数据库目标校验（主机、端口、服务名、账号）及受限目录约束辅助。
- `A03FixtureProducer.java`：写入前核对批准集群、Topic 形状与实际 Topic ID 归属凭证。
- `A03KafkaTopicAdmin.java`：创建后登记实际 Topic ID 归属；删除前核对凭证与 Topic ID。
- `A03ItSpringConfig.java`：注入精确数据库目标校验；保留同事务连接身份核对。
- `A03KafkaAdminIT.java`：接入 Topic 归属凭证与创建后实际 Topic ID 校验；保留 `a03it.enabled` 默认关闭。

### 2. 复用的未修改已有 A03 文件（4 个）

`A03CountingConsumerFactory.java`、`A03CountingParser.java`、`A03IndependentSnapshotVerifier.java`、`A03TestMessages.java`。

### 3. 新增测试辅助与离线单测（9 个）

`A03ExceptionChain.java`、`A03ExceptionChainTest.java`、`A03ExpectedLedgerRangeTest.java`、`A03ExternalConfigLoaderTest.java`、`A03KafkaTopicOwnership.java`、`A03KafkaTopicOwnershipTest.java`、`A03MyBatisFaultInterceptorTest.java`、`A03RunFailureGuard.java`、`A03RunFailureGuardTest.java`。

### 4. 其他修改

- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngineTest.java`：新增 `pendingOffsetsCommitOnExpiredEmptyPollOnlyOnceAndResetTimer`，验证到期空 poll 仅提交一次并重置计时，不修改生产引擎。

### 5. 隔离编译与定向离线单测

- 隔离编译：`mvn -o -DskipTests test-compile`（JDK 8 / 预装 Maven，未执行 `clean`、未执行 `package`，不覆盖运行产物）。
- 定向离线单测命令：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -Dtest=A03MyBatisFaultInterceptorTest,A03ExceptionChainTest,A03RunFailureGuardTest,A03ExternalConfigLoaderTest,A03KafkaTopicOwnershipTest,A03ExpectedLedgerRangeTest,KafkaStatsConsumerEngineTest,KafkaStatsConfigLoaderTest test
```

- 结果：`Tests run: 86, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。
  - `A03MyBatisFaultInterceptorTest`：13 项通过
  - `A03ExceptionChainTest`：5 项通过
  - `A03RunFailureGuardTest`：3 项通过
  - `A03ExternalConfigLoaderTest`：4 项通过
  - `A03KafkaTopicOwnershipTest`：5 项通过
  - `A03ExpectedLedgerRangeTest`：4 项通过
  - `KafkaStatsConsumerEngineTest`：42 项通过
  - `KafkaStatsConfigLoaderTest`：10 项通过（既有离线测试，仅复用执行）
- 真实 IT 静态核对：`A03TransactionRecoveryIT` 的 T01～T08 共 9 个 `@Test` 与 `A03KafkaAdminIT.runAdminCommand` 均带 `@EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")`；本任务未启用、未执行。
- 测试限制：以上均为替身 / Mockito / `RetainingMockConsumer` / 临时文件与模拟管理客户端测试；没有真实 Oracle、Kafka、ZooKeeper 连接，也没有真实事务或进程终止证据。

## 二、O2-A 五项修正与提交边界适配证据

| 修正项 | 实现与正反例 | 验证方式与结果 |
|---|---|---|
| 1. 拦截时序独立上下文 | `A03MyBatisFaultInterceptor` 每次 `Executor.update` 独立 `ThreadLocal` 上下文；`StatementHandler.prepare` 捕获连接与 SQL；执行后校验连接身份、Schema、事务仍有效、SQL 与 statementId 对应、影响行数必须为 1；异常与回调异常均在 `finally` 清理 | `A03MyBatisFaultInterceptorTest` 13 项全部通过：正常单写、未捕获 prepare、错误身份 / Schema / 空 SID、执行前后身份变化、非活动事务、无 update 上下文的 prepare、SQL 与 statementId 不匹配、单次调用重复捕获、非 1 影响行数、执行失败不记命中、prepare 失败不记命中、回调失败仍记录写且清理上下文 |
| 2. 异常链处理 | `A03ExceptionChain` 循环 cause 安全遍历与描述；`A03CommitBoundaryCommitter` 分别记录提交 / 读 / 提交后钩子的异常链、注入故障命中次数与验证自身失败 | `A03ExceptionChainTest` 5 项全部通过：包装注入故障与错误 cause 区分、循环 cause 终止、验证失败与注入区分、提交与提交后钩子异常链接线 |
| 3. 跨用例失败停止 | `A03RunFailureGuard`（`BeforeEachCallback` + `TestWatcher`）同轮任一失败后阻止后续用例与外部操作进入，保留首错；`A03TransactionRecoveryIT` 标注 `@ExtendWith(A03RunFailureGuard.class)` | `A03RunFailureGuardTest` 3 项全部通过：首错后下一例为零外部调用、直接检查点阻止外部操作执行、重置恢复健康状态 |
| 4. 数据库目标精确校验 | `A03ExternalConfigLoader.validateDbTarget` 精确匹配批准主机、端口、服务名、账号；`A03ItSpringConfig` 与 IT 启动前调用；IT 首写前校验 `SELECT USER FROM DUAL` 与当前 Schema 身份，并保留同事务连接身份核对 | `A03ExternalConfigLoaderTest` 4 项全部通过：精确目标接受、相似但错误 URL / 主机 / 端口 / 服务拒绝、错误账号与空密码拒绝、受限路径必须在仓库外且仅属主权限 |
| 5. Topic 归属核验 | `A03KafkaTopicOwnership` 记录本轮创建的实际 Topic ID 凭证并跨实例校验；`A03KafkaTopicAdmin` 创建后记录 Topic ID、删除前核对；`A03FixtureProducer` 写入前核对批准集群、精确 Topic 与 Topic ID 归属 | `A03KafkaTopicOwnershipTest` 5 项全部通过：凭证跨实例可复核、篡改 / 畸形凭证拒绝、模拟管理客户端创建记录归属并拒绝零 Topic ID、删除要求匹配凭证与 Topic ID、生产者核对集群 / 实际 Topic ID / 凭证；仅使用模拟管理客户端，未连接真实 Kafka |
| 提交边界适配 | `A03ExpectedLedger` 以实际消息位置、坏消息跳过与跨批同键增量独立构造 `[P,Q)` 预期；`A03TransactionRecoveryIT` 以受控单调时钟替代真实等待，区分已提交位置 P 与内存下一位置 Q；保留每轮最多一次 poll；去掉“每个非空 poll 必提交、空 poll 必不提交”假设 | `A03ExpectedLedgerRangeTest` 4 项全部通过：跨 poll 合并与坏消息跳过、跨 poll 同键合并、缺口 / 重复 / 回退 / 已提交 / 错误消息文本 / 错误起点拒绝、单切片兼容；`KafkaStatsConsumerEngineTest` 新增到期空 poll 提交一次并重置计时用例，全部 42 项通过 |

## 三、A03 与 A48～A70 逐项证据

### A03（原事务恢复专项历史子项，仍 BLOCKED）

- 已覆盖断言：已输出 T01～T08 离线适配后的真实事务测试（T02～T04、T07、T08 对照 A58；T05 对照 A59；T06、T08 对照 A60）；T01 覆盖跨批累计、到期一次提交与完整账本；T02 / T03 / T04 分别覆盖 CAS 后、累计 MERGE 后、全部写完提交前回滚；T05 覆盖事务已提交但调用方见异常、恢复读 Q 不重复合并、追加消息仅新增一次；T06 覆盖正常关闭后新引擎按已提交位点续读；T07 覆盖恢复读有限失败期间退避、不 poll、不写，恢复后重放仅生效一次；T08 串联回滚重试重启及新引擎续读。以上场景保留真实事务代理、独立连接快照、回滚与重启断言。O2-A 五项离线正反例（30 项）与跨批独立账本（4 项）、引擎定时提交（42 项含新增用例）、配置加载器（10 项）均已实际通过；真实 IT 默认关闭已静态确认。
- 来源：工作区 `A03TransactionRecoveryIT`、`A03ExpectedLedger`、`A03CommitBoundaryCommitter`、`A03MyBatisFaultInterceptor`、`A03ExternalConfigLoader`、`A03KafkaTopicOwnership`、`A03RunFailureGuard`、`A03ExceptionChain` 及对应 7 个离线单测类；历史基线 `docs/features/large-screen/prompts/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001.md` 与 `docs/features/large-screen/reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md`。
- 证据类型：已核实（离线编译 / 单测 / 静态检查）；需另批真实操作（T01～T08 真实 IT）。
- 未覆盖部分及最小后续操作：真实 Oracle / Kafka 下的 T01～T08、O2-B、K1、K2 未批准且未运行；`a03it.enabled` 未启用；O2-A 五项修正待 GPT 复审。最小后续操作：先完成复审，再按正式 A03 提示词申请隔离资源与 `a03it.enabled` 配置，分批执行并留存独立连接快照证据。

### A48（R40）迁移清单与前后快照

- 已覆盖断言：开发库迁移核验有回传（配置八列、批量 1000、间隔 60、四份备份保留、五表与位点逐值零差异、迁移后位点 119369278）；本任务离线运行 `KafkaStatsConfigLoaderTest.entityMapsEightTargetColumnsAndGeneratesSqlWithoutLegacyColumns` 通过，核对实体仅映射八列、生成 SELECT 含 `BATCH_SIZE` / `FLUSH_INTERVAL_SECONDS`，且不含旧五列（`STARTUP_DELAY_MINUTES`、`SCHEDULE_INTERVAL_MINUTES`、`SAFETY_DELAY_MINUTES`、`MAX_BATCHES_PER_RUN`、`MAX_RUN_DURATION_SECONDS`）。
- 来源：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/REPORT.md`（R1 离线材料 `PENDING_APPROVAL`，未执行 SQL）、`docs/features/large-screen/README.md` 中 `LARGE-SCREEN-KAFKA-FLUSH-DEV-MIGRATION-001` 回传登记、`KafkaStatsConfigLoaderTest`（本次 10 项通过）。
- 证据类型：已核实（实体 / 生成 SQL 离线断言）；仅有回传（开发库迁移核验，本任务未连接数据库）；待补测（迁移脚本保护分支离线模拟、旧代码残留静态核查）；需另批真实操作（实库迁移前后快照复核）。
- 未覆盖部分及最小后续操作：旧五列、专属约束、旧配置、各表旧任务行及水位表移除的实库清单核对；日志表和查询正常；未知任务或未解依赖时停止且无误删的模拟保护分支；全仓旧扫描代码与测试残留静态核查。最小后续操作：离线补充旧列 / 旧扫描静态检查与未知任务保护分支单测；实库前后快照需单独批准只读查询核验。

### A49（R40、R41）参数矩阵、存储与 Java 生效边界

- 已覆盖断言：`KafkaStatsConfigLoaderTest`（10 项通过）覆盖批量和间隔全部兜底边界（批量 NULL / −1 / 0 / 1 / 99 采用 100，100 / 1000 / 10000 原样，10001 / 999999999 采用 10000；间隔 NULL / −1 / 0 / 9 采用 60，10 / 60 / 3600 原样，3601 / 999999999 采用 3600），每个被调整字段启动 WARN 一次且含字段、原值、范围、生效值；正常值无告警；INFO 含任务、开关与两个生效值；原值不回写；缺行、重复行、开关 NULL 或 2 拒绝启动。`A03ExternalConfigLoaderTest` 覆盖精确目标与相似错误目标拒绝、权限约束。
- 来源：`KafkaStatsConfigLoaderTest`（既有离线测试，本次执行）；`A03ExternalConfigLoaderTest`；`docs/features/large-screen/ACCEPTANCE.md` A49 矩阵；开发库迁移核验回传（仅有配置八列 / 批量 1000 / 间隔 60 事实）。
- 证据类型：已核实（离线加载器兜底、告警、拒绝与日志断言）；仅有回传（开发库列定义核验事实）；需另批真实操作（隔离库列定义 / 存储舍入 / 真实启动生效值）。
- 未覆盖部分及最小后续操作：`NUMBER(9,0)` 可空、无 CHECK、注释含范围 / 默认 / 兜底 / 重启规则；隔离新增省略两列得到 5000、60；显式 NULL 保持为空；100.2、100.8 存储舍入为 100、101 并按存储值生效；真实启动日志与多轮 poll 无重复告警；开关 0 / 1 的真实启停行为。最小后续操作：在隔离库获批后执行列定义查询、插入可选列样例与启动日志核对。

### A50（R41）重启生效与开关

- 已覆盖断言：仅有既有离线配置加载测试证明 `enabled=0` 配置可加载且不创建消费依赖（`KafkaStatsConfigLoaderTest.acceptsDisabledTask`，以及仓库已有 `KafkaStatsConsumerStartupTest` 中停用 / 重启校验场景，本任务未重复执行后者）。
- 来源：`KafkaStatsConfigLoaderTest`（本次通过）；`KafkaStatsConsumerStartupTest`（既有源码，本任务未执行）；开发库迁移回传（间隔 60 / 批量 1000 配置值事实）。
- 证据类型：已核实（仅配置加载离线语义）；待补测（进程级重启流程离线模拟）；需另批真实操作（运行中改 60→120、5000→1000、重启生效、开关 0 不启动、恢复 1 续读）。
- 未覆盖部分及最小后续操作：运行中原实例仍用旧值、重启后使用新间隔和 poll 上限；开关改 0 后重启不启动消费；恢复 1 并重启按库内位点续读。最小后续操作：获批后启动隔离服务执行配置变更与两次重启，记录加载日志、poll 上限和续读位点。

### A51（R42～R44）期限内不提交

- 已覆盖断言：`KafkaStatsConsumerEngineTest.doesNotCommitAtFiftyNineSecondsAndCommitsOnceAtSixtyOrSixtyThree` 验证从 P=100 读取 100～109、110～114 两批并在第 10、59 秒处理完后，内存 Q=115、库内仍为 100、提交次数 0；`doesNotCommitAtFiftyNineSeconds...` 与 `timerResetsAfterSuccessfulCommitCompletion` 同时核对计时起点。
- 来源：`KafkaStatsConsumerEngineTest`（本次 42 项通过，使用 `RetainingMockConsumer` 与 `FakeCommitter` / 受控单调时钟）；`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md`（开发联调中约 60.6 秒间隔观察）。
- 证据类型：已核实（离线引擎替身）；需另批真实操作（隔离 Oracle 独立连接快照实测）；仅有回传（开发联调观察）。
- 未覆盖部分及最小后续操作：真实 Oracle 五表、更新时间与独立连接快照在期限内不变；真实 Kafka 批次位置。最小后续操作：在获批隔离环境用独立连接快照复测期限内无写与 P 不变。

### A52（R42～R44）到期一次提交与计时重置

- 已覆盖断言：`doesNotCommitAtFiftyNineSecondsAndCommitsOnceAtSixtyOrSixtyThree` 验证加入 offset 115～119（同键跨批重复）后，在 t=60 或 t=63 检查时各只提交一次，P 从 100 到 120，独立预期成功增量为 20 且无重复；`timerResetsAfterSuccessfulCommitCompletion` 验证成功后从本次完成时刻重新起算一个完整间隔。
- 来源：`KafkaStatsConsumerEngineTest`（本次通过）；`A03ExpectedLedgerRangeTest.previewCommitRangeAcrossPollsMergesKeysAndSkipsBadMessages`（跨批同键合并独立预期，4 项通过）。
- 证据类型：已核实（离线引擎 / 独立账本）；需另批真实操作（真实事务与五表独立预期核对）。
- 未覆盖部分及最小后续操作：真实 Oracle 五表 20 条输入独立预期一致性与真实提交后计时。最小后续操作：获批后在隔离 Oracle / Kafka 执行同输入并留存独立连接快照。

### A53（R42、R43）超过 50 万条不提前提交

- 已覆盖断言：`KafkaStatsConsumerEngineTest.overHalfMillionMessagesDoNotCommitEarlyThenCommitOnce` 验证固定时钟期限内连续处理超过 50 万条有效消息、跨多次满批均未提前提交，到期检查后一次提交全部增量且无遗漏或重复。
- 来源：`KafkaStatsConsumerEngineTest`（本次通过）。
- 证据类型：已核实（离线引擎替身）；需另批真实操作（真实大批量隔离环境）。
- 未覆盖部分及最小后续操作：真实 MySQL/Oracle 大批量事务耗时与跨批位置下完整独立快照。最小后续操作：获批后在隔离环境以受控时钟或明确间隔执行大批量场景并记录批数、提交次数和五表增量。

### A54（R43、R44）追平与空闲后首次提交

- 已覆盖断言：`tailBatchAtEndDoesNotCommitEarlyAndIdleDoesNotRewrite` 验证第 20 秒处理末批后不提前写，到期首次空闲检查提交一次；`emptyIdleDoesNotWriteOrResetTimerAndFirstBatchCommitsAfterIdle` 验证启动后持续空闲超过间隔，首个非空批处理结束时即可提交；新增 `pendingOffsetsCommitOnExpiredEmptyPollOnlyOnceAndResetTimer` 验证 Q>P 时到期空 poll 可提交一次并重置计时，随后一个间隔内不重复提交，追加记录到期后再次提交。
- 来源：`KafkaStatsConsumerEngineTest`（本次通过，含新增用例）。
- 证据类型：已核实（离线引擎替身 / 受控单调时钟，无真实睡眠）；需另批真实操作（真实 Kafka 追平与空 poll 时序）。
- 未覆盖部分及最小后续操作：真实 Kafka 追平后的 `WAITING_END` 空 poll 与超时等待；真实五表与更新时间核对。最小后续操作：获批后以真实消费会话在追平状态下验证一次到期空检查提交。

### A55（R43）纯空闲无写入

- 已覆盖断言：`emptyIdleDoesNotWriteOrResetTimerAndFirstBatchCommitsAfterIdle` 验证无待提交进度连续空闲三个间隔无提交、无暂存调用；`tailBatchAtEndDoesNotCommitEarlyAndIdleDoesNotRewrite` 验证提交尾批后继续空闲两个间隔不重复写。
- 来源：`KafkaStatsConsumerEngineTest`（本次通过）；开发联调报告（追平后无额外写观察，仅有回传）。
- 证据类型：已核实（离线引擎）；仅有回传（开发联调观察）；需另批真实操作（真实事务计数与更新时间快照）。
- 未覆盖部分及最小后续操作：真实环境连续空闲三个间隔无统计写事务、位点更新、五表 MERGE 或更新时间变化。最小后续操作：获批后在隔离环境记录空闲三轮前后的位点与五表更新时间。

### A56（R42～R44）全坏与混合批次

- 已覆盖断言：`allBadBatchOnlyAdvancesOffsetAtExpiry` 验证多个全坏批次跳过后到期只把位点推进到最后实际 offset 加一；`mixedValidAndBadBatchCoversAllOffsets` 验证业务 offset 与 Kafka offset 不同时仅有效消息贡献增量且位点覆盖全部已处理消息。
- 来源：`KafkaStatsConsumerEngineTest`（本次通过）。
- 证据类型：已核实（离线引擎）；需另批真实操作（真实坏消息跳过与位点核对）。
- 未覆盖部分及最小后续操作：真实环境坏消息诊断内容、跳过数量与位点覆盖；真实 Oracle 位点只推进到最后实际 offset 加一。最小后续操作：获批后在隔离 Kafka 投递坏 / 好混合样本并核对位点与日志。

### A57（R42、R46）跨 poll 合并与时间 / 维度口径

- 已覆盖断言：`crossDayOutOfOrderInsertTimeAndDualNullAggregateInOneCommit` 验证一次提交跨多个 poll 覆盖上海时区整点、午夜、乱序、仅 `insertTime` 与双时间缺失样本，双空只计累计及累计维度；`A03ExpectedLedgerRangeTest` 独立核算每日、小时、累计及源库 / 目标库维度键。
- 来源：`KafkaStatsConsumerEngineTest`（42 项通过）；`A03ExpectedLedgerRangeTest`（4 项通过）；`A03ExpectedLedger` 独立预期逻辑。
- 证据类型：已核实（离线引擎 / 独立账本）；需另批真实操作（真实 Oracle 五表与上海时区口径核对）。
- 未覆盖部分及最小后续操作：真实 Oracle 时区会话、五表行值与独立预期逐键核对。最小后续操作：获批后在隔离库使用时区样本执行并比对五表与账本。

### A58（R44、R45）事务内故障注入与恢复读失败

- 已覆盖断言：`A03MyBatisFaultInterceptorTest` 离线验证故障阶段命中、连接身份、对应关系、影响行数与失败清理；`A03TransactionRecoveryIT` T02 / T03 / T04 / T07 / T08 已按到期提交边界适配（CAS 后、首个 MERGE 后、全部写完提交前回滚，恢复读失败有限次退避且不 poll 不写、恢复后重放仅生效一次）；`KafkaStatsConsumerEngineTest` 的 `commitFailureDiscardsCacheBacksOffOnReadFailuresAndReplaysOnce`、`recoveryReadFailureBacksOffOnceForReadAndOnceBeforeReplayWithoutTimerReset` 等离线覆盖失败丢弃、退避与不重复计数。
- 来源：工作区 `A03TransactionRecoveryIT`、`A03MyBatisFaultInterceptor` / 其 13 项测试；`KafkaStatsConsumerEngineTest`（42 项通过）。
- 证据类型：已核实（离线拦截器 / 引擎替身）；需另批真实操作（真实 Oracle 事务回滚与注入命中）。
- 未覆盖部分及最小后续操作：真实事务中三个失败阶段的同事务命中、库内仍为 P、五表无部分增量与真实连接快照；真实恢复读失败两次的退避时序。最小后续操作：待 O2-A 复审与 O2-B / K1 / K2 审批完成后，在隔离环境按 T02～T04、T07、T08 执行并留存故障命中证据。

### A59（R44、R45）已提交但调用方异常

- 已覆盖断言：`A03TransactionRecoveryIT.t05PostCommitCallerFailureThenFollowUpRecord` 已适配为到期尾检查提交 `[P,Q)` 后在提交后钩子抛出异常；断言独立快照已见提交后 Q 与全部增量、重读 Q 不重复合并原增量、追加可辨识消息后仅新增一次、异常来源与恢复读记录；`A03ExceptionChainTest` 覆盖提交与提交后钩子的异常链及验证自身失败区分；`KafkaStatsConsumerEngineTest.unknownCommitResultConfirmsQResetsTimerAndDoesNotDoubleCount` 等离线覆盖未知提交结果确认 Q 后不重复计数。
- 来源：工作区 `A03TransactionRecoveryIT`（T05）、`A03CommitBoundaryCommitter`；`A03ExceptionChainTest`（5 项通过）；`KafkaStatsConsumerEngineTest`（42 项通过）。
- 证据类型：已核实（离线异常链 / 引擎替身）；需另批真实操作（真实提交后异常与独立快照）。
- 未覆盖部分及最小后续操作：真实事务已提交、独立连接快照见 Q 与增量、调用方见异常后真实重读不重复及后续新增仅一次。最小后续操作：与 A03 审批包一并申请，在隔离环境执行 T05 适配场景。

### A60（R43～R45）终止与重启

- 已覆盖断言：`A03TransactionRecoveryIT.t06ConsumerCloseAndNewEngineResumeFromCommittedOffset` 与 `t08SerialT08ARollbackRetryRestartThenT08BNewEngineResume` 已适配，覆盖正常关闭后新引擎从已提交位点续读及未提交区间重放；`KafkaStatsConsumerEngineTest.restartReplaysUncommittedRangeFromCommittedP`、`resumesFromNonZeroProgressAndRestartResumesCommittedProgress`、`closeNeverForceCommitsPendingRange` 离线验证重启从 P 重放从 Q 续读及正常关闭不强制提交。
- 来源：工作区 `A03TransactionRecoveryIT`（T06、T08）；`KafkaStatsConsumerEngineTest`（42 项通过）。
- 证据类型：已核实（离线关闭 / 重启替身）；需另批真实操作（进程级强制终止与重启）。
- 未覆盖部分及最小后续操作：正常关闭不等同于强杀。真实集群中在多批未提交与提交完成后强制终止隔离进程并重启、前者从 P 重放后者从 Q 续读且最终统计相同、正常停止无新增强制提交路径，均未验证；当前 IT 只验证正常关闭与新建引擎恢复。最小后续操作：另行申请进程终止测试授权与隔离运行方案，补充强制终止场景及证据。

### A61（R44、R45）越界与缓存边界

- 已覆盖断言：`KafkaStatsConsumerEngineTest` 离线覆盖越界 / 保留期缺口边界模拟：`initializationResumesRetentionGapEndAndAboveEndBoundaries`、`retentionAdvanceAcrossRoundsAdvancesGapThenConsumesOnce`、`consecutiveRetentionAdvanceOnlyAdvancesProgressAcrossRounds`、`consecutiveOutOfRangeEndsRoundBeforeRetryAndAppliesOnce`、`outOfRangeRecoveryReadFailuresBackOffWithoutPollOrWrite`、`recoversFromDbPositionAfterAdvanceConflict`、`pendingCacheIsKeptWhenBeginningPassesPWhileQRemainsValid`、`tailPendingIsKeptWhenBeginningPassesPAndQEqualsEnd`、`outOfRangeDiscardsPendingCacheSoReplayIsNotDoubled` 等。
- 来源：`KafkaStatsConsumerEngineTest`（本次通过）。
- 证据类型：已核实（离线引擎边界模拟）；待补测（A03 边界 80 / 200 / 205 与带未提交缓存越界的专项场景适配）；需另批真实操作（真实隔离 Kafka / Oracle 越界恢复）。
- 未覆盖部分及最小后续操作：A03 边界 100～200 下已提交位点 80（过期缺口从 100 恢复）、200（等于边界正常等待）、205（高于边界暂停告警）的真实证据；带未提交缓存的越界场景未纳入现有 T01～T08 适配，未核实真实旧缓存不与重放重复合并；内存已追平且位点未越界时按 A54 写入尾批仅由离线模拟覆盖。最小后续操作：先评估是否需新增 A03 越界测试场景及其消息 / 资源差异并提交审批，再在隔离环境执行。

### A62（R44、R45）重复提交与竞争事务

- 已覆盖断言：`KafkaStatsConsumerEngineTest.casConflictOnSameTargetQAdoptsCommittedQWithoutDuplicateMerge`、`samePositionRaceRepositionsToCommittedValueAndContinues`、`confirmedCommitAndCasConflictResetTimerWithoutReplayBackoff`、`recoveryBoundaryTerminalErrorsPropagateWithoutRetryWriteOrOffsetAdvance` 等离线模拟同 P 重复提交、CAS 冲突及冲突后按已提交位点继续，不重复小时 / 维度键；`A03ExpectedLedgerRangeTest` 独立核对同键合并与已提交偏移拒绝再进入预期。
- 来源：`KafkaStatsConsumerEngineTest`（本次通过）；`A03ExpectedLedgerRangeTest`（4 项通过）。
- 证据类型：已核实（离线引擎 / 独立账本模拟）；需另批真实操作（真实 Oracle 竞争事务）。
- 未覆盖部分及最小后续操作：真实 Oracle 中同一 P 的两事务并发提交、CAS 冲突事务不留增量、重读后继续且小时 / 维度键不重复；该竞争事务场景不在现有 T01～T08 适配范围，属于明确缺口。最小后续操作：评估新增受控并发事务场景及资源差异并单独审批后执行。

### A63（R41、R46）页面与 Dashboard 对照

- 已覆盖断言：仅回传开发联调启动服务期间的观察（未启动前端）；展示优化接受记录覆盖展示页面改动，但不覆盖按时间写入刷新行为。
- 来源：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md`（明确未启动前端）；`docs/features/large-screen/ACCEPTANCE.md` 2026-12-22 展示接受记录。
- 证据类型：仅有回传（运行服务观察）；待补测（离线接口契约可补充）；需另批真实操作（运行中页面与 Dashboard 对照）。
- 未覆盖部分及最小后续操作：迁移前历史快照与相同输入提交后五表、Dashboard 和页面口径对照；可见 60 秒刷新、隐藏暂停与恢复、首次加载、零值、失败保留与恢复；确认无新配置页面或入口、日志查询及 Topic 来源不变。最小后续操作：另批启动前后端服务并执行页面验收；不要以展示优化测试代替本项。

### A64（R42～R44、R46）旧版与新版同输入对照

- 已覆盖断言：无真实旧版对照。仅有离线引擎证据：`equivalentInputsProduceSameStatsAndOffsetWithFewerCommits` 校验同一引擎在不同计时间隔下输入统计与位点等价且提交次数更少；开发联调报告记录 9 次 CAS 提交、约 60.6 秒间隔、追平后无额外写。
- 来源：`KafkaStatsConsumerEngineTest`（42 项通过）；`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md`（明确无旧版对照、无精确 SQL 次数、无耗时吞吐）。
- 证据类型：已核实（离线引擎不同计时间隔对比）；仅有回传（开发联调观察）；需另批真实操作（真实旧版对照）。
- 未覆盖部分及最小后续操作：对旧版和新版使用相同初始数据、批量、非空 poll 切片和消息顺序（含同一间隔多批重复键），比较最后一次提交完成时位点与五表业务值，分别报告 SQL 执行次数、耗时与吞吐量。相同引擎不同计时间隔不能代替真实旧版对照；9 次提交不等于 SQL 执行次数，也不能直接换算 SQL 降幅。最小后续操作：另批隔离环境与旧版实现对照方案（不得为对比擅自重复投递），分别采集位点、五表值、SQL 次数、耗时与吞吐。

### A65（R47）指标格式化与对齐

- 已覆盖断言：展示实现接受记录回传真实页面今日 1,553.78 万条、累计 1.70 亿条，两区标题居中；定向验证覆盖单位边界、零值、仅错误、同名不同 ID 和列表滚动。实现提交 R1 `9432f74`。
- 来源：`docs/features/large-screen/ACCEPTANCE.md` 2026-12-22 展示实现接受记录；受限证据目录 `/root/ls-display-evidence-20261221`（负责人转交，本任务未读取原始截图 / 日志）；前端实现提交 `9432f74`。
- 证据类型：仅有回传（接受记录与受限证据）；需另批正式验收（A65 正式执行状态仍 `NOT_RUN`）。
- 未覆盖部分及最小后续操作：正式逐值验收（0、9,999、10,000、34,639,725、99,999,999、100,000,000、154,009,003）、独立换单位与原数悬停、长短值互换、两区等宽中线不移、各标题与数字整体中心对齐的正式验收记录。最小后续操作：按展示验收计划单独执行并登记正式结果；本任务不重跑页面测试。

### A66（R48）机构双卡汇总

- 已覆盖断言：展示实现接受记录回传中央总数 241、左侧 1 和 240；定向验证覆盖空清单 0/0、全零、全有、仅有错误、同名不同 ID、刷新及滚动，两数之和等于中央总数、列表完整无重复计数或半行裁切。实现提交 R1 `9432f74`。
- 来源：`docs/features/large-screen/ACCEPTANCE.md` 2026-12-22 展示实现接受记录；`/root/ls-display-evidence-20261221`（仅有受限证据位置）。
- 证据类型：仅有回传；需另批正式验收。
- 未覆盖部分及最小后续操作：A66 正式验收记录（两卡等宽、汇总高度不变、241 行仅 1 行同步场景的正式验证）仍为 `NOT_RUN`。最小后续操作：按展示验收计划单独执行并登记。

### A67（R49）峰值标签精确悬停

- 已覆盖断言：展示实现接受记录回传七日 3,463.97万、分时 661.52万，真实页面 12 时悬停显示 6,615,196 条；模拟验证覆盖小值、并列、全零、错位悬停和刷新撤峰。R2 提交 `7633bf8` 修正左右边界几何重叠，回传峰值工具 12 项与右侧组件 28 项通过，1920×1080、1600×900、2133×1200 及全屏实测间隙 3.75～3.93px 无重叠。
- 来源：`docs/features/large-screen/ACCEPTANCE.md` 2026-12-22 展示实现接受记录及 R2 说明；提交 `9432f74`、`7633bf8`；受限证据目录 `/root/ls-display-evidence-20261221`、`/root/ls-r2-evidence-20261222`。
- 证据类型：仅有回传；需另批正式验收（A67 正式状态仍 `NOT_RUN`）。
- 未覆盖部分及最小后续操作：正式逐场景验收记录（首尾、当前小时重合或相邻、未来空值、缩放及全屏、标签移位不串值）和人工目测留档仍缺。最小后续操作：按展示验收计划单独执行并登记；本任务不重跑 R1/R2 页面测试。

### A68（R50）七日平滑度

- 已覆盖断言：展示实现接受记录回传七日平滑度为 0.2，保留柱、节点、坐标、精确悬停及首末日峰值避让；定向验证覆盖平滑度与峰值保留。实现提交 `9432f74`。
- 来源：`docs/features/large-screen/ACCEPTANCE.md` 2026-12-22 展示实现接受记录；`/root/ls-display-evidence-20261221`。
- 证据类型：仅有回传；需另批正式验收。
- 未覆盖部分及最小后续操作：连续零日和陡升陡降数据的正式验收核对与目测留档。最小后续操作：按展示验收计划单独执行并登记。

### A69（R51）目标库表格与错误量

- 已覆盖断言：展示实现接受记录回传四列表头和单位、错误 0 / 1 / 12 / 1,234 精确显示，正数红色、零普通色，同行的成功量与同步量仍为万条并悬停原始条数；模拟数据已核对。实现提交 `9432f74`。
- 来源：`docs/features/large-screen/ACCEPTANCE.md` 2026-12-22 展示实现接受记录；`/root/ls-display-evidence-20261221`。
- 证据类型：仅有回传；需另批正式验收。
- 未覆盖部分及最小后续操作：A69 正式验收执行与留档仍为 `NOT_RUN`。最小后续操作：按展示验收计划单独执行并登记。

### A70（R47～R51）多视口、全屏与交互回归

- 已覆盖断言：展示实现接受记录回传多视口、全屏、主题、缩放、刷新失败保留与恢复检查，负责人目测覆盖开发环境实际页面；低于 900px 的视口仍受原最小高度限制。R1 回传定向 Vitest 130/130、Chromium 检查 76/76、前端构建成功；R2 回传峰值工具 12 项与右侧组件 28 项通过、构建成功。
- 来源：`docs/features/large-screen/ACCEPTANCE.md` 2026-12-22 展示实现接受记录；提交 `9432f74`、`7633bf8`；受限证据目录 `/root/ls-display-evidence-20261221`、`/root/ls-r2-evidence-20261222`。
- 证据类型：仅有回传；需另批正式验收（A70 正式状态仍 `NOT_RUN`）。
- 未覆盖部分及最小后续操作：1920×1080、宽屏、全屏切换、缩放及主题切换的正式验收记录、最近更新时间 / 成功率 / 刷新 / 滚动 / 加载 / 失败保留与恢复不变核对及人工目测结果留档。最小后续操作：按展示验收计划单独执行并保留人工目测记录；本任务不重跑整套页面测试。

## 四、剩余缺口汇总与最小后续操作

| 范围 | 缺口 | 最小后续操作 |
|---|---|---|
| A03 | 真实 T01～T08 未执行；O2-A 待 GPT 复审；O2-B / K1 / K2 未批准；真实 IT 默认关闭 | 复审通过后按正式 A03 提示词分批申请隔离资源与 `a03it.enabled`，执行并留存独立连接快照 |
| A48 | 实库迁移清单与前后快照仅有回传；未知任务 / 未解依赖保护分支未模拟；旧扫描代码残留未独立静态核查 | 离线补静态检查与保护分支单测；实库快照另批只读核验 |
| A49 | 列定义、存储舍入、省略列默认值、真实启动日志与开关行为未实测 | 隔离库获批后查询列定义、插入可选列样例并核对启动日志 |
| A50 | 运行中改配置与重启生效、开关 0 / 1 重启行为未实测 | 另批重启隔离服务并记录加载日志、poll 上限与续读位点 |
| A51～A57 | 真实 Oracle 独立连接快照、真实五表与更新时间、真实并发输入未实测；仅有离线替身与开发联调观察 | 另批隔离 Oracle / Kafka 按受控时钟或受控间隔复测并核对五表与独立账本 |
| A58～A60 | 真实事务回滚 / 提交后异常 / 恢复读失败未执行；正常关闭不等同于强杀，强制终止场景未覆盖 | 待审批后执行 T02～T08 真实 IT；另批进程强杀重启方案 |
| A61 | A03 边界 80 / 200 / 205 与带未提交缓存越界的专项场景未纳入现有适配，属明确缺口 | 评估新增场景与消息 / 资源差异并单独审批后执行 |
| A62 | 真实 Oracle 竞争事务重复提交 / CAS 冲突未覆盖，属明确缺口 | 评估受控并发事务场景与资源差异并单独审批后执行 |
| A63 | 页面与 Dashboard 未做定时刷新、暂停恢复等对照 | 另批启动前后端执行页面验收 |
| A64 | 无真实旧版同输入对照；9 次提交不等于 SQL 次数；不同计时间隔不能代替旧版对照 | 另批隔离环境旧版对照方案，分别采集位点、五表值、SQL 次数、耗时与吞吐 |
| A65～A70 | 已有展示实现接受记录与受限证据，但正式验收状态仍 `NOT_RUN`，人工目测留档与正式记录未完成 | 按展示验收计划单独执行；本任务不重跑整套页面测试 |

## 五、敏感信息与仓库边界

- 本清单不包含数据库口令、Kafka JAAS、令牌、原始日志或完整截图；仅引用仓库内报告路径、提交号、测试方法名及受限证据目录位置。
- 工作区仅包含授权范围内的测试代码与新增本清单；`.claude/settings.local.json` 保留任务开始前状态，未读写；未触碰生产代码、前端、依赖、配置、SQL、旧报告与正式基线；无暂存、提交或推送。

## 六、R1 远程复审修正补充记录（LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R1）

- R1 任务编号：`LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R1`
- 分支：`develop`
- R1 开始登记提交：`d2273b3db224844558420b48e1cef1c23add6a41`（本轮从 `96228abf54ed7e11e73a38e4bd8902e4778d28f9` 安全快进同步至该提交，保留既有个人修改）
- 交付方式：仅工作区修改与新增，未暂存、未提交、未推送；等待 GPT 复审及单独发布授权
- 执行边界：本轮仅执行测试代码修正、测试辅助类调整、离线编译、定向离线单测与静态检查；未连接真实数据库、Kafka、ZooKeeper；未运行任何真实 IT、SQL、迁移、消息发送、资源创建或删除、服务启停；未启用 `a03it.enabled` 或任何真实管理开关；未修改生产代码、前端、配置、依赖、SQL、基线及其他文档。
- 本节补充 R1 三项改动、测试命令与结果、实际覆盖与待验证差异；上文初版历史记录保持不变。其余条目沿用初版既有证据，本轮未重跑迁移、消费联调或页面测试；原 A03 历史子项仍为 `BLOCKED`，A48～A70 正式验收执行状态仍为 `NOT_RUN`，不改写 `ACCEPTANCE.md` 状态列。

### 1. R1 三项改动

#### （1）累计读取驱动与离线覆盖（A03FlushDriver）

- `A03FlushDriver.accumulateTo(label,targetQ[,maxRounds,maxElapsedMillis])` 支持空轮与不足一批的读取：冻结时钟、每轮最多一次 poll；空轮不睡眠、无进度不重发；非空轮保持 READY、不睡眠、不触发提交。
- 累计受总轮次与墙钟超时上限约束：超限时诊断信息包含场景、`P`、`Q`、`pendingQ`、`target`、实际轮次与已耗时（`exceeded maxRounds=...` 或 `exceeded timeout=...ms`），不静默继续。
- 新增离线单测 `A03FlushDriverTest`（13 项），使用本地假 broker / 假 consumer / 假事务存储 / 受控单调时钟与墙钟 / 记录型 Sleeper，驱动真实 `KafkaStatsConsumerEngine` 与共用 `A03FlushDriver` 断言，不触网。

#### （2）A58 / A59 跨批前置与离线共用断言验证

- `A03FlushDriver.assertCrossBatchBeforeExpiry` 要求在注入故障前至少完成两次非空 poll 且至少两批有有效贡献；单批 poll 或仅单批有效时直接拒绝（错误信息含 `at least two non-empty polls; actual=...` / `at least two batches with valid contributions; actual=...`）。
- `A03TransactionRecoveryIT` 重构为基于 `A03FlushDriver`：A58 对应 T02～T04、T07、T08，A59 对应 T05；故障注入前必须跨批累计到目标 Q 并保留写入前缀、同事务命中、独立快照回滚、恢复读失败两次退避且不 poll 不写、重放仅一次生效等断言；A59 先用独立快照确认 Q 与完整增量可见，再模拟调用方收到提交后异常，确认重读 Q 不重复合并、追加 FU 后仅增加一次。
- 通过离线替身走实际共用测试驱动与断言，验证以下错误能够被识别：
  - 单批误触发：单次 poll 或单批有效贡献触发跨批前置断言失败；
  - 漏批 / 位点缺口与重复：跳过或重复 offset 的 poll 切片被账本连续区间校验拒绝；
  - 缺失或重复写入：跳过第 N 条写（实际 7 条，期望 8 条）或重复第 N 条写（实际 9 条）被共用写入断言拒绝；
  - 重复计算或缺失持久化：增量双倍应用触发累计成功 / 错误增量不一致；提交未落库触发写入数量不符；
  - 提前提交：未到间隔先累计再 poll 触发 `before expiry` 失败。
- A58 / A59 跨批证据：`a58RollbackPrefixesAfterCasFirstMergeAndAllWritesThenReplayOnce` 与 `a59PostCommitHookSeesIndependentSnapshotAndFollowUpAddsOnce` 在故障 / 异常注入前均先经 `accumulateTo` 跨两个非空批次达到 Q=13（批大小 1），并通过 `assertCrossBatchBeforeExpiry` 校验至少两次非空 poll 与至少两批有效贡献后才进入到期提交与故障注入；A58 分别覆盖 CAS 后（写入前缀 1 条）、首个 MERGE 后（前缀 2 条）、全部 8 条写完提交前回滚，并断言独立快照仍为基线、重放 3 批提交后仅生效一次；A59 在提交后钩子中核对 8 条写入、库内 offset=newQ、独立快照 7 行与账本一致且验证查询使用独立 SID，随后的到期空 / 尾检查与追加 FU 均不重复合并。

#### （3）Topic 归属校验与删除（R1 前序已完成部分）

- `A03KafkaTopicOwnership`、`A03KafkaTopicAdmin`、`A03KafkaAdminIT` 与 `A03KafkaTopicOwnershipTest` 完成 Topic 归属凭证、实际 Topic ID 绑定、创建后登记、删除前核对及同批其他 Topic 与官方 Topic 不变的校验；`A03KafkaAdminIT` 保留 `describe/create/delete` 白名单与默认关闭。
- `A03KafkaTopicOwnershipTest` 本轮通过 8 项（含新增归属 / 拒绝用例），仅使用模拟管理客户端，未连接真实 Kafka。

### 2. R1 离线编译与定向单测结果

- 隔离编译（JDK 8 / 预装 Maven，未执行 `clean` 或 `package`）：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -DskipTests test-compile
```

结果：`BUILD SUCCESS`（99 个测试源文件编译通过）。首次编译发现新增测试缺 `assertFalse` 导入与 `FakeBroker.values` 声明为 `Map` 导致无法调用 `lastKey()`，已修正后重新编译通过。

- 定向离线单测命令：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -Dtest=A03MyBatisFaultInterceptorTest,A03ExpectedLedgerRangeTest,A03KafkaTopicOwnershipTest,A03FlushDriverTest,A03ExceptionChainTest,A03RunFailureGuardTest,A03ExternalConfigLoaderTest,KafkaStatsConsumerEngineTest test
```

结果：`Tests run: 92, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

| 测试类 | 通过数量 | 说明 |
|---|---|---|
| `A03FlushDriverTest` | 13 | 本轮新增离线驱动与共用断言正反例 |
| `A03KafkaTopicOwnershipTest` | 8 | R1 归属凭证与模拟管理客户端正反例 |
| `A03MyBatisFaultInterceptorTest` | 13 | 拦截器独立上下文与写入核对正反例 |
| `A03ExpectedLedgerRangeTest` | 4 | 跨批独立账本与区间校验 |
| `A03ExceptionChainTest` | 5 | 异常链与验证自身失败区分 |
| `A03RunFailureGuardTest` | 3 | 失败后阻止后续外部调用 |
| `A03ExternalConfigLoaderTest` | 4 | 精确数据库目标与受限路径校验 |
| `KafkaStatsConsumerEngineTest` | 42 | 既有离线引擎定时提交 / 恢复 / 边界模拟（含初版新增用例） |

- `A03FlushDriverTest` 13 项覆盖明细：
  1. 首轮空 poll、不足一批短批、到期无 poll 尾批提交与后续空闲尾检查不再重复提交；
  2. 到期批 poll 仅提交一次；无待提交的到期空 poll 不提交；
  3. 连续空 poll 达到最大轮次停止并输出场景 / P / Q / pendingQ / target / 实际轮次 / 耗时诊断，无写、无提交、无解析；
  4. 连续空 poll 达到墙钟超时停止并输出诊断；
  5. 单次 poll 或单批有效贡献被跨批前置校验拒绝；
  6. 跳过或重复 offset 的 poll 切片被连续区间校验拒绝；
  7. A58 三种写入前缀回滚、独立快照确认、恢复后重放仅生效一次；
  8. A58 恢复读连续失败两次退避且不 poll 不解析不写不提交，成功后重放一次；
  9. A59 提交后调用方异常、独立快照可见 Q 与完整增量、重读 Q 不重复、追加 FU 仅增加一次；
  10. 缺失或多写一条写事件被共用断言识别；
  11. 增量重复计算与提交未持久化被共用断言识别；
  12. 未到期提前提交被识别拒绝；
  13. 共用写入断言正例与各类负例（statementId、影响行数、事务状态、USER / SESSION_USER / CURRENT_SCHEMA、连接 SID、batchTime 缺失或空白、参数键集合、参数值、同事务前缀 SID / batchTime 一致性）。

- 真实 IT 静态核对：`A03TransactionRecoveryIT` 的 8 个 `@Test`（T01～T08）与 `A03KafkaAdminIT.runAdminCommand` 均带 `@EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")`，默认关闭；本轮未启用、未执行。
- `git diff --check` 无输出；变更仅限授权测试代码与本证据文件。

### 3. 实际覆盖与待验证差异

- 实际已核实：上述离线编译与 92 项定向单测；A03FlushDriver 与共用断言对单批误触发、漏批、重复计算、缺失 / 重复 / 提前提交的正反例识别；Topic 归属 8 项；真实 IT 默认关闭静态检查。
- 仍待验证（需真实环境或另批授权）：
  - 真实 Oracle 事务内 CAS 后 / 首个 MERGE 后 / 全部写完提交前故障注入命中、连接身份、影响行数、回滚后五表无部分增量与库内位点仍为 P；独立真实连接快照；真实 Kafka 跨批 poll 时序；
  - A58 恢复读真实失败两次的退避与无 poll / 无写；A59 真实事务已提交后调用方见异常、真实重读 Q 不重复及追加 FU 仅一次；
  - 进程强制终止与重启（正常关闭不等于强杀）、真实竞争事务、页面与 Dashboard 对照、旧版同输入对照均未在本轮覆盖。

### 4. A61 对照与缺口区分

- 可复用单测：`KafkaStatsConsumerEngineTest` 已包含 A61 相关的离线边界与缓存用例，包括边界位点 80（过期缺口从保留期起点恢复）、200（等于边界正常等待）、205（高于边界暂停告警）语义的 `initializationResumesRetentionGapEndAndAboveEndBoundaries`、`retentionAdvanceAcrossRoundsAdvancesGapThenConsumesOnce`、`consecutiveRetentionAdvanceOnlyAdvancesProgressAcrossRounds`、`consecutiveOutOfRangeEndsRoundBeforeRetryAndAppliesOnce`、`outOfRangeRecoveryReadFailuresBackOffWithoutPollOrWrite`、`recoversFromDbPositionAfterAdvanceConflict`，以及未提交缓存越界与尾批相关的 `pendingCacheIsKeptWhenBeginningPassesPWhileQRemainsValid`、`tailPendingIsKeptWhenBeginningPassesPAndQEqualsEnd`、`outOfRangeDiscardsPendingCacheSoReplayIsNotDoubled`。这些用例使用引擎替身验证引擎语义，可继续复用，但不能替代 A03 真实场景。
- 真实场景缺口：A03 隔离环境中基于真实消息夹具与独立快照的 80 / 200 / 205 位点边界场景尚未纳入 `A03TransactionRecoveryIT`（T01～T08）适配；带未提交缓存越界的真实 Oracle 场景未适配；内存已追平且位点未越界时尾批写入仅有离线模拟；上述真实场景均未执行，需先评估新增场景与消息 / 资源差异并单独审批后再在隔离环境执行，不因存在可复用单测而关闭 A61 缺口。

### 5. R1 敏感信息与仓库边界

- 本轮未引入数据库口令、Kafka JAAS、令牌、原始堆栈或截图；仅修改授权范围内 A03 测试代码与新增离线测试。
- `.claude/settings.local.json` 保持任务开始前既有个人修改，未读取、修改或暂存；未触碰生产代码、前端、依赖、配置、SQL、旧报告与正式基线；无暂存、提交或推送。

## 七、R2 离线修正补充记录（LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R2）

- R2 任务编号：`LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R2`
- 分支：`develop`
- R2 登记提交：`76faed6c3b40e584e9036e3d0bcfb12670101ae3`（唯一父提交 `a50a135ba8bc566973626ea8e97cce94d10c8a5f`）；恢复核对时本地 HEAD 与 `origin/develop`、实时远端一致，无需同步
- 交付方式：仅工作区修改，未暂存、未提交、未推送；等待 GPT 复审及单独发布授权
- 执行边界：仅修改授权范围内 A03 测试及辅助类（`A03TransactionRecoveryIT`、`A03FlushDriver`、`A03FlushDriverTest`、`A03TestMessages`、`A03KafkaTopicAdmin`、`A03KafkaTopicOwnershipTest`）并追加本节证据；仅执行离线 JDK 8 编译与定向单测；未执行 `clean`、`package`、全量测试、真实 IT 或任何真实管理开关；未连接数据库、Kafka、ZooKeeper 或业务服务；未修改生产代码、前端、配置、依赖、SQL、其他文档与正式基线。
- 前情：虚拟机异常中断后核对工作区无 R2 修改残留、无锁文件或截断/冲突标记；`.claude/settings.local.json` 保持既有个人修改未读写；R2 三项修正均在本轮按正式提示词完成。

### 1. R2 三项修正前后对照

#### （1）T01 累计口径

- 修正前问题：R1 的 `A03TransactionRecoveryIT` 原第 238 行把未到期预览的累计 `validCount=4` 误当作本轮增量期望 2，离线亦无共用阶段断言。
- 修正后实现：
  - `A03FlushDriver` 新增共用 `assertPendingStage(label, expectedP, expectedQ, expectedValid, expectedInvalid)`，按实际 `[P,Q)` 区间预览整个累计增量并核对有效/无效数量、P/Q 位置及未提前写库或提交；IT T01 与离线测试共用同一断言。
  - `A03TestMessages` 新增 `t01Messages(topic)` 重载，保持原五条消息内容（4 有效、1 末条坏消息）；`t01Messages()` 委托该重载。
  - IT T01：0 秒累计 2 条有效（`T01-stage-0`），59 秒累计 4 条有效、0 条坏消息（`T01-stage-59`）；两次独立快照均核对 P 与五表未变。60 秒在受控末条坏消息场景下核对整个区间 `[P,P+5)` 共 4 有效、1 无效，成功 2、错误 2，位点 P+5，CAS 与五表写入计划 14 条仅提交一次；后续空闲尾轮不重提。
- 修正前失败复现：在离线 `t01StagesUseSharedCumulativeAssertionAndControlledExpiryCommitsOnce` 的 59 秒阶段临时使用旧期望 2 并单独执行，结果：
  `T01OFF-stage-59: cumulative stage valid count ==> expected: <2> but was: <4>`（Tests run: 1, Failures: 1）。
- 修正后结果：恢复共用断言期望为累计 4 后，该用例通过；离线同时验证 0 秒 2 有效、59 秒 4 有效且无写库/提交、60 秒整段 4 有效 1 无效一次提交、空闲尾轮无重复提交。

#### （2）空轮与短批

- T01：IT 引擎 `batchSize` 降至 1 并同步会话断言（`assertEngineOpenedAt(..., 1)`），阶段目标 P+2、P+4 不被合法短批跨过；区分受控末条到期与真实到期空轮：若到期空轮先提交 P+4（4 有效 0 无效、14 写），剩余坏消息另计时单独提交 `[P+4,P+5)`，仅推进位点（仅 1 条 CAS、无增量合并、`hasIncrements=false`、五表不变），不假定已提交 P+5 也不重复提交；两路径统一核对 5 个连续位点、解析 5/4/1、提交链及最终 13 行与累计 2/2/4。
- T05：追加 FU 后使用 `commitToTarget` 允许首轮到期空 poll，仍要求最终恰好一次提交；断言首轮空 poll 不睡眠、不写库、不提交，随后一次提交 `[Q,Q+1)`，提交后无睡眠。
- T06 初始三条与 T08B 重启三条：先用冻结时钟 `accumulateTo` 有界累计到目标后 `assertPendingStage` 核对累计增量，再显式推进一个到期间隔并 `commitDueRound` 尾批提交；核对尾批 `WAITING_END`、等待记录 `[pollTimeoutMs]`、计时重置、后续空闲尾轮不再提交、提交链与解析计数无重复。
- 离线新增 4 项覆盖（保留每轮至多一次 poll、时间与轮次上限、异常即停及位点/防重断言）：
  1. `t01StagesUseSharedCumulativeAssertionAndControlledExpiryCommitsOnce`：首轮空 poll + 批大小 1 短批拆分 + 累计阶段 + 受控末条到期一次提交 + 空闲尾轮；
  2. `t01ExpiryEmptyPollCommitsPrefixThenRemainingOffsetOnlyOnce`：到期空轮提交前缀 `[10,14)` 后，剩余 `[14,15)` 仅无效消息另计时提交，只发 CAS、`hasIncrements=false`、五表不变、仅推进位点；
  3. `followUpCommitAllowsFirstEmptyExpiryPollThenCommitsOnce`：FU 到期首轮空 poll 后仍恰好提交一次；
  4. `frozenAccumulateTailCommitSettlesWaitingEndAndResetsTimer`：冻结时钟累计、尾批提交进入 `WAITING_END`、1 秒后 FU 不提交（计时已重置）、再满 59 秒后尾批提交一次。

#### （3）Topic 创建返回 ID 与查询 ID 交叉核验

- 核对 kafka-clients 3.1.2 `CreateTopicsResult.topicId(String)` API 后，`A03KafkaTopicAdmin.create()` 对每个创建成功的 Topic 读取创建响应中的 Topic ID，与随后按名称查询的 `TopicDescription.topicId()` 交叉核验；仅当响应 ID 合法且与查询 ID 一致后，才调用 `ownership.recordCreated` 与 `ownership.requireOwned` 登记凭证。
- 失败路径：响应 ID 缺失（访问器返回 null 或 future 值为 null）、非法/全零、无法读取（同步异常或 future 异常）、不支持（`UnsupportedVersionException`）或不一致（同名替换）均判失败；不得登记凭证、写入、删除或仅凭名称认领；`CreateResult` 记录 `createResponseTopicIds` 与 `unconfirmedCreated` 供人工处理，不自动清理；保留本轮 ID、批准集群、精确 Topic 名与按 ID 删除校验。
- 离线 `A03KafkaTopicOwnershipTest` 新增 `mockedAdminCreateRequiresResponseTopicIdAndRejectsUnconfirmedObjects` 并增补现有创建/零 ID 断言，覆盖：
  - 响应 ID 正常匹配：响应 ID 等于查询 ID，8 个 Topic 均登记凭证，`unconfirmedCreated` 为空；
  - 响应 ID 缺失（访问器 null、future 值 null）：创建 8 个对象均保留供人工处理，无任何凭证，未触发按名称或按 ID 删除；
  - 响应 ID 全零：沿用并强化零 ID 负例，无凭证且无删除调用；
  - 响应 ID 无法读取：无凭证、无删除；
  - 响应 ID 不支持：无凭证、无删除；
  - 创建后同名替换：查询 ID 与响应 ID 不一致，替换对象无凭证且后续 `delete()` 预检直接拒绝，按名与按 ID 删除调用均为空、对象保留；其余 7 个匹配对象仍按响应 ID 登记凭证。

### 2. R2 离线编译与定向单测结果

- 离线编译（JDK 8 / 预装 Maven，未执行 `clean` 或 `package`）：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -DskipTests test-compile
```

结果：`BUILD SUCCESS`（99 个测试源文件编译通过）。

- 定向离线单测命令：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -Dtest=A03FlushDriverTest,A03KafkaTopicOwnershipTest test
```

结果：`Tests run: 26, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

| 测试类 | 通过数量 | 说明 |
|---|---|---|
| `A03FlushDriverTest` | 17 | 原 13 项 + R2 新增 4 项（累计阶段、到期空轮前缀与剩余位点、FU 首轮空 poll、尾批计时重置） |
| `A03KafkaTopicOwnershipTest` | 9 | 原 8 项 + R2 新增 1 项（创建响应 ID 交叉核验及未确权对象保护） |

- 真实 IT 静态核对：`A03TransactionRecoveryIT` 的 8 个 `@Test`（T01～T08）均带 `@EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")`，默认关闭；本轮未启用、未执行。
- `git diff --check` 无输出；变更范围仅限授权测试代码与本节证据。

### 3. 限制与未验证项

- 本轮仅离线验证：真实 Oracle / Kafka / ZooKeeper 未连接，未执行真实 IT、SQL、迁移、消息发送、资源创建或删除、服务启停；T01 的受控末条到期与真实到期空轮分支仅通过离线替身与 IT 静态代码适配验证，真实 Kafka poll 时序、真实 Oracle 独立连接快照与五表事务仍需按正式 A03 审批流程在隔离环境执行。
- A03 历史子项仍为 `BLOCKED`；A48～A70 正式验收执行状态仍为 `NOT_RUN`，不改写 `ACCEPTANCE.md` 状态列。
- 本轮未引入数据库口令、Kafka JAAS、令牌、原始堆栈或截图；`.claude/settings.local.json` 保持任务开始前既有个人修改，未读取、修改或暂存；无暂存、提交或推送。

## 八、R3 离线修正补充记录（LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R3）

### 1. R3 两项修正前后对照

#### （1）T01 末条连续空轮

- 修正前问题：IT 与离线 T01 在到期空轮先提交前四条 `[P,P+4)` 后，剩余坏消息仍调用 `commitDueRound`；该驱动要求每轮必须产生提交，若真实 Kafka 连续返回空 poll，会在第一次空 poll 立即失败（`due round committed no pending range; P=14, Q=14, poll=EMPTY`），无法表达“前缀提交后允许多次空轮再返回末条”的合法时序。
- 修正前失败复现：在离线 `t01ExpiryEmptyPollCommitsPrefixThenRemainingOffsetOnlyOnce` 的前缀提交后设置 `rig.broker.setInitialEmptyPolls(2)`（连续两次空 poll 后才返回末条无效消息），沿用旧 `commitDueRound("T01EMPTY-remaining-expiry", false, false)` 单独执行，结果：
  `T01EMPTY-remaining-expiry: due round committed no pending range; P=14, Q=14, poll=EMPTY`（Tests run: 1, Failures: 1）。
- 修正后实现：
  - `A03TransactionRecoveryIT` T01 保留 0/59/60 秒断言与一次提交完整区间路径；到期空轮前缀提交后，显式核对阶段起点已提交位点与内存位点同为 `P+4`，沿用原计时规则推进一个间隔，在 `T01-remaining-batch` 复用 T05 的 `driver.commitToTarget("T01-remaining-batch", q, MAX_BATCH_ROUNDS, DRIVER_MAX_ELAPSED_MILLIS, false)`，目标为原始 `P+5`，沿用既有轮次上限 20 与时间上限；断言恰好产生 1 个剩余提交计划，并保留旧位点/新位点、有效 0 无效 1、仅 CAS、五表不增长、5 个连续位点、解析 5/4/1、提交链、独立快照与空闲尾轮不重复提交断言。
  - 离线 `t01ExpiryEmptyPollCommitsPrefixThenRemainingOffsetOnlyOnce` 在到期空轮前缀提交（未提交位点与内存位点均 14）后，模拟连续两次空 poll 才返回末条无效消息（`setInitialEmptyPolls(2)`），推进一个间隔后使用 `commitToTarget(..., 15L, A03FlushDriver.DEFAULT_MAX_ROUNDS, A03FlushDriver.DEFAULT_MAX_ELAPSED_MILLIS, false)`；断言仅 1 个剩余计划、`[14,15)` 仅 1 条 CAS、无增量、总写入 15（前缀 14 + 剩余 1，空轮不重复写入）、13 行与累计 2/2/4 不变、解析 5/4/1、poll 次数 8（4 次累计 + 前缀空到期 1 + 连续空轮 2 + 末条 1）、无睡眠、空闲尾轮不重提不 poll。`commitToTarget` 在空轮中冻结时钟且不重置计时（空轮起始且 P=Q 时引擎提交检查直接返回，不写库、不重置计时），只有末条返回后才完成唯一剩余提交计划。
  - 新增离线 `t01ExpiryRemainingPersistentEmptyPollsFailAtBound`：前缀提交后持续空 poll，调用 `commitToTarget` 设置轮次上限 3，明确抛出 `AssertionError`（`exceeded maxRounds=3 ... P=14, Q=14 ... target=15 ... actualRounds=3`）；仅执行 3 次有界空轮 poll，无额外提交/写入，P=Q=14、状态 READY、快照不变，禁止无限重试。

#### （2）Topic 逐个创建，核验失败即停

- 修正前问题：`A03KafkaTopicAdmin.create()` 先循环发出全部 8 个白名单 Topic 的创建请求，再统一查询与核验；若首个或中途核验失败，后续 Topic 已被创建，旧测试也据此断言“失败时 8 个对象均已创建”。
- 修正前失败复现：用更新后的离线管理端用例对旧实现单独执行：
  - `mockedAdminCreateStopsAtMidSequenceFailureAndPreservesConfirmedObjects`（第 3 个 Topic 创建后同名替换失败）：失败信息 `mid-sequence verification failure must stop further create requests ==> expected: <3> but was: <8>`；
  - `mockedAdminCreateWritesOwnershipAndRejectsZeroTopicId`（成功路径请求序列）：实际序列为预检 8 次 describe 后连续 8 次 create，再统一 describe/describeConfigs，而非逐 Topic 的 create → describe → describeConfigs；
  - 该次运行 `Tests run: 2, Failures: 2`。
- 修正后实现：
  - 保留全量创建前检查：`validateCluster` + 逐白名单 describe + 既有 Topic/既有凭证冲突检查；任一冲突仍不调用任何创建请求并保留旧凭证。
  - 逐 Topic 顺序处理：仅当当前 Topic 的创建结果、创建响应 ID、按名查询所得 Topic ID 与预期结构、响应 ID 与查询 ID 一致性（防止同名替换）、批准集群、本轮凭证登记与 `requireOwned` 回读全部成功后，才发出下一个 Topic 的创建请求。
  - 失败即停：创建调用同步异常、future 返回缺失/超时/中断/执行异常、响应 ID 缺失或无效/不受支持/不可读、查询结构或 ID 异常、同名替换、集群不匹配、凭证登记或回读失败均立即停止后续创建；保留首错（`errors` 第一条及抛出消息）、已确认对象记录（`statuses=CREATED`、`postDescribe`、本轮凭证）、未确权或结果未知对象记录（`unconfirmedCreated`，含创建结果异常/超时的对象），其余未请求的名称标记 `NOT_ATTEMPTED`；不写消息、不自动删除、不回退按名删除、不覆盖旧凭证，未确权对象不得视为可用。
  - 保留成功路径与既有按 ID 删除保护（`delete()` 逻辑未改）。
- 离线 `A03KafkaTopicOwnershipTest` 更新与新增断言（`FakeAdmin` 新增实际请求序列 `requestSequence`，记录 `describe`、`describeConfigs`、`create`，并支持构造结果失败与描述期凭证注入）：
  - 更新成功路径：创建请求严格按白名单顺序且每次仅 1 个；实际请求序列为“全量预检 describe 8 次”后逐 Topic `create → describe → describeConfigs`，白名单 8 个全部 CREATED、响应 ID 与查询 ID 一致且本轮凭证齐全；
  - 更新既有失败路径（零/缺失/空值/不可读/不支持/同名替换）：改为断言首个失败只发出 1 次创建请求、仅该 Topic 留存为未确权对象、`unconfirmedCreated=[首失败 Topic]`、实际请求序列在失败点停止、其余 7 个 `NOT_ATTEMPTED` 且未创建未登记凭证、按名与按 ID 删除调用均为空；替换场景追加 `A03FixtureProducer.verifyTopicReady` 拒绝，证明未确权对象不可使用；
  - 新增 `mockedAdminCreateStopsAtMidSequenceFailureAndPreservesConfirmedObjects`：第 3 个 Topic 同名替换失败，断言实际创建调用恰为前 3 个且按序、请求序列逐 Topic 核对、前 2 个已确认对象及其有效凭证保留、第 3 个替换对象保留但 `requireOwned`/生产发送前核验拒绝、后 5 个 `NOT_ATTEMPTED` 且未创建、无删除调用；
  - 新增 `mockedAdminCreateStopsOnCreateResultFailures`：覆盖创建调用同步 `UnsupportedVersionException` 异常（第 3 个，前 2 个确认且凭证保留）、创建 future 超时（首个，结果未知对象保留、无凭证）、创建 future 执行异常（第 2 个，后续不创建）、创建 future 中断（首个，恢复线程中断标记后清理、仅 1 次创建），均断言请求序列、首错、`unconfirmedCreated`、`NOT_ATTEMPTED` 与无删除；
  - 新增 `mockedAdminCreateStopsOnOwnershipCredentialFailureAndPreservesOldCredential`：在预检后通过 describe 钩子为第 3 个 Topic 注入旧凭证使登记冲突失败，断言 3 次创建按序停止、前 2 个有效凭证保留、旧凭证未被覆盖、该对象以实际 Topic ID 校验被拒绝、其余 `NOT_ATTEMPTED`、无删除。

### 2. R3 离线编译与定向单测结果

- 离线编译（JDK 8 / 预装 Maven，未执行 `clean` 或 `package`）：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -DskipTests test-compile
```

结果：`BUILD SUCCESS`（99 个测试源文件编译通过）。

- 定向离线单测命令：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -Dtest=A03FlushDriverTest,A03KafkaTopicOwnershipTest test
```

结果：`Tests run: 30, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

| 测试类 | 通过数量 | 说明 |
|---|---|---|
| `A03FlushDriverTest` | 18 | R2 原 17 项 + R3 新增 1 项（持续空轮到上限明确失败）；更新 T01 到期空轮用例为前缀提交后连续 ≥2 次空 poll + 有界 `commitToTarget` |
| `A03KafkaTopicOwnershipTest` | 12 | R2 原 9 项 + R3 新增 3 项（中段同名替换失败即停、创建结果失败变体、凭证失败不覆盖旧凭证）；更新既有失败断言与请求序列断言 |

- 真实 IT 静态核对：`A03TransactionRecoveryIT` 的 8 个 `@Test`（T01～T08）均带 `@EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")`，默认关闭；本轮未启用、未执行真实 IT，未开启任何真实管理开关。
- `git diff --check` 无输出；变更范围仅限授权测试文件（`A03TransactionRecoveryIT.java`、`A03FlushDriverTest.java`、`A03KafkaTopicAdmin.java`、`A03KafkaTopicOwnershipTest.java`）与本节证据；敏感信息扫描无命中。

### 3. 限制与未验证项

- 本轮仅离线验证：未连接真实 Oracle / Kafka / ZooKeeper，未执行真实 IT、SQL、迁移、消息发送、资源创建或删除、服务启停；IT 的 T01 剩余提交与 Topic 管理端顺序核验仅做静态代码适配检查，真实 Kafka 空 poll 时序、真实 Admin 创建/响应 ID 行为与真实 Oracle 快照仍需按正式 A03 流程在隔离环境审批后执行。
- A03 历史子项仍为 `BLOCKED`；A48～A70 正式验收执行状态仍为 `NOT_RUN`，不改写 `ACCEPTANCE.md` 状态列。
- `.claude/settings.local.json` 保持任务开始前既有个人修改，未读取、修改或暂存；无暂存、提交或推送，工作区等待复审及单独发布授权。

## 九、R1 离线修正补充记录（LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R1）

### 1. 首轮真实 IT 失败回传与本次离线实测区分

- 首轮真实 IT（`LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001`，**仅有回传**，本轮未重复执行，现场与原始证据保留）：结果 `FAILED_STOPPED_PRESERVED_SCENE`，来源提交 `0fbb85161700f9005dd37cd9b6f6e3070260026e`；T01 已发送 5 条（offset 0～4），读取首条后 `P=0`、`Q=1`，在累计第一轮以 `elapsedMs=184` 被误判超过 `10000ms`：`T01-deferred-0: accumulate exceeded timeout=10000ms; scenario=T01, P=0, Q=1, pendingQ=1, target=2, actualRounds=1, elapsedMs=184`（`A03TransactionRecoveryIT.java:223`）；`Tests run: 8, Failures: 1, Errors: 0, Skipped: 7`（T02～T08 跳过）；Oracle 仅预置 T01 位点行 `NEXT_OFFSET=0`，五张汇总表均为空；未发生提交或统计写入。已发 5 条与原预算差额不构成后续授权。
- 首轮根因：`A03FlushDriver.accumulateTo` / `commitToTarget` 将 `port.wallNanos() - startWall` 的纳秒差值直接与 `maxElapsedMillis`（10000，毫秒）比较；真实 IT 端口 `wallNanos()` 返回 `System.nanoTime()`（纳秒），184 ms 为 184000000 ns，大于 10000 后误判超时。
- 本次 R1（**已核实，离线实测**）：仅修改测试代码与本节证据，使用离线替身复现并修正；未连接 Oracle / Kafka / ZooKeeper，未执行真实 IT，未启用 `a03it.enabled`，未执行 SQL、夹具重置、消息收发、资源创建或清理、服务启停；未改动首轮现场、原始证据与 K1 凭证。

### 2. 修正内容与真实 IT 端口单位静态核对

- `A03FlushDriver.java`：引入 `java.util.concurrent.TimeUnit`；`accumulateTo` 与 `commitToTarget` 在 `requirePositiveBounds` 参数检查后、循环外计算 `long timeoutNanos = TimeUnit.MILLISECONDS.toNanos(maxElapsedMillis);`；循环内差值改名为 `elapsedNanos`，使用 `elapsedNanos > timeoutNanos` 严格大于比较；保留原有检查时点（每轮开始、轮次检查在前、超时检查在后）与失败优先级；差值及传给 `boundFailure` 的实参仍为纳秒，仅在 `boundFailure` 输出 `elapsedMs` 时按 `elapsedNanos / 1_000_000L` 转换，无重复换算，不先将耗时截断为整毫秒；业务提交时钟（`clockNanos` / `monotonicClock`）与测试执行耗时（`wallNanos`）保持独立。未修改任何生产代码、生产计时或上限值，未引入新框架。
- 真实 IT 端口静态核对：`A03TransactionRecoveryIT` 的 `wallNanos()` 直接返回 `System.nanoTime()`（纳秒，第 1502～1503 行）；T01～T08 调用 `accumulateTo` / `commitToTarget` 时上限均传入 `DEFAULT_MAX_ELAPSED_MILLIS = 10_000L`（毫秒，第 65～66 行及各调用点），与修正后的纳秒阈值单位一致；离线替身 `OfflinePort.wallNanos()` 返回 `FakeWallClock.nanoTime()`，`advanceMillis` 按 `millis * 1_000_000L` 推进纳秒，同样一致。本轮未启用或执行真实 IT。

### 3. 修正前离线失败复现（已核实）

在新增边界用例、尚未修改 `A03FlushDriver` 时执行：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -Dtest=A03FlushDriverTest test
```

结果：退出码 `1`，`BUILD FAILURE`，`Tests run: 20, Failures: 2, Errors: 0, Skipped: 0`。两条失败分别复现真实失败症状：

- `accumulateTo`：`P25A-184: accumulate exceeded timeout=10000ms; scenario=acc-boundary-184, P=10, Q=10, pendingQ=10, target=11, actualRounds=1, elapsedMs=184`
- `commitToTarget`：`P25C-184: commitToTarget exceeded timeout=10000ms; scenario=commit-boundary-184, P=10, Q=10, pendingQ=10, target=11, actualRounds=1, elapsedMs=184`

两处均在 184 ms 边界被误判超过 10000 ms，与首轮真实 IT 的 `elapsedMs=184` 误判症状一致；由于用例循环在首个 184 ms 用例失败，修正前该次运行未继续到 9999 / 10000 / 10001 边界。

### 4. 修正后两方法边界矩阵（已核实，10000 ms 上限，确定性时间推进）

两方法均以首轮模拟空 poll，`FakeWallClock` 在每轮 `processOnce()` 后确定性推进对应毫秒数，使第二轮开始时实际耗时恰为边界值；`FakeMonotonicClock` 业务计时保持独立且不使用真实长时间睡眠。

| 方法 | 实际耗时 | 结果 | 校验要点 |
|---|---|---|---|
| `accumulateTo` | 184 ms | 继续并完成目标 | 1 个数据批次，2 次 poll（1 空 + 1 数据），Q=11、P=10，0 写入、0 提交，业务时钟不变 |
| `accumulateTo` | 9999 ms | 继续并完成目标 | 同上 |
| `accumulateTo` | 10000 ms | 继续并完成目标 | 同上（严格大于，等于上限仍继续） |
| `accumulateTo` | 10001 ms | 下一次 poll 前超时停止 | 完整失败消息精确等于 `P25B: accumulate exceeded timeout=10000ms; scenario=acc-boundary-10001, P=10, Q=10, pendingQ=10, target=11, actualRounds=1, elapsedMs=10001`；仅 1 次 poll，0 写入、0 提交、0 解析，P=Q=10，业务时钟不变 |
| `commitToTarget` | 184 ms | 继续并完成目标 | 1 个提交计划 `[10,11)`，2 次 poll（1 空 + 1 数据），1 次提交，P=Q=11 |
| `commitToTarget` | 9999 ms | 继续并完成目标 | 同上 |
| `commitToTarget` | 10000 ms | 继续并完成目标 | 同上（严格大于，等于上限仍继续） |
| `commitToTarget` | 10001 ms | 下一次 poll 前超时停止 | 完整失败消息精确等于 `P25D: commitToTarget exceeded timeout=10000ms; scenario=commit-boundary-10001, P=10, Q=10, pendingQ=10, target=11, actualRounds=1, elapsedMs=10001`；仅 1 次 poll，0 写入、0 提交、0 解析，P=Q=10 |

### 5. 超时诊断精确断言与既有断言保留

- 修正 `continuousEmptyPollsStopAtWallTimeoutWithDiagnostics`（2000 ms 步进、1500 ms 上限）：由原先前缀匹配 `contains("elapsedMs=2")` 改为 `endsWith(", elapsedMs=2000")`，并断言失败原因不含 `exceeded maxRounds=`；失败消息仍为超时，实际轮次 1。
- 收紧 `continuousEmptyPollsStopAtMaxRoundsWithDiagnostics`：`endsWith(", elapsedMs=0")`，并断言失败原因不含 `exceeded timeout=`，避免把达到轮次上限当作超时。
- 新增 10001 ms 用例对完整失败消息做精确相等校验，字段含场景、P、Q、pendingQ、目标、实际轮次与 `elapsedMs=10001`，同时验证未发生后续 poll、写入或提交。
- 保留原有持续空轮、轮次上限、首轮空 poll、计时重置与瞬时/时钟不变断言，全部继续通过；未引入真实长时间睡眠。

### 6. 最终离线编译与定向单测结果（已核实）

```bash
cd /agent/cdc-config-platform/backend
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03FlushDriverTest test
```

- 离线编译：退出码 `0`，`BUILD SUCCESS`（99 个测试源文件编译通过；JDK 8 / 预装 Maven，未执行 `clean` 或 `package`）。
- 定向单测：退出码 `0`，`BUILD SUCCESS`，`Tests run: 20, Failures: 0, Errors: 0, Skipped: 0`（原 18 项全部保留通过 + 新增 2 项边界矩阵用例）。

### 7. 限制与未验证项

- 本轮仅离线验证：未连接 Oracle / Kafka / ZooKeeper 或业务服务，未执行真实 IT、`a03it.enabled`、SQL、夹具重置、消息收发、资源创建或清理、服务启停、`clean`、`package` 或全量测试；首轮真实 IT 已发 5 条消息、Oracle 位点行、空汇总表与 T02～T08 跳过现场及原始证据均未改动。真实 IT 的 T01～T08 恢复执行仍需负责人单独审批与授权。
- A03 历史子项仍为 `BLOCKED`；A48～A70 正式验收执行状态仍为 `NOT_RUN`，不改写 `ACCEPTANCE.md` 状态列。
- 仅修改授权的三个文件；未修改生产代码；`.claude/settings.local.json` 保持任务开始前既有个人修改，未读取、修改或暂存；未暂存、Commit 或 Push，工作区保留等待 GPT 复审及单独发布授权。

---

## 十、R3 离线修正记录（LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R3）

### 1. 接手、范围与现场保留

- 分支 `develop`；同步前 HEAD `75c00d780090b8ba78e71662b2a895578525338e`，登记提交 `8e782a725f0c676a2f8d3cc502abae3af639d09a` 为实时 `origin/develop`，唯一父提交为 `75c00d7...`，差异仅本任务提示词与大屏 README；已按授权安全快进至登记提交，工作区保留既有 `.claude/settings.local.json` 个人修改（未读取、未修改、未暂存）。
- 仅修改 `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/` 下的 `A03TransactionRecoveryIT.java`、`A03FlushDriver.java`、`A03FlushDriverTest.java`，以及本证据文件追加 R3 记录。未改生产代码、未增加数据库权限或字典查询、未扩充通用测试框架。
- 第二轮真实 IT 现场与证据全部保留：R2 回传状态为 `FAILED_STOPPED_PRESERVED_SCENE`，仅 T01 新发 5 条消息（`cdc.a03tr01.t01` partition 0 offsets 5～9，两轮累计 10 条），Oracle 位点行 `LSA03TR01_T01` `NEXT_OFFSET=10`，五张汇总表共 13 行；T01 已通过提交链、独立账本、位点与行数断言，在 `A03TransactionRecoveryIT.java:328` 因基线与最终独立快照 SID 均为 27 失败；T01 尾批空闲检查未执行，T02～T08 全部 `SKIPPED_NOT_EXECUTED`；R2 未重置夹具、未清理、未复跑。本轮未连接数据库、Kafka、ZooKeeper 或业务服务，未启用 `a03it.enabled`，未执行真实 IT、SQL、消息收发、夹具重置或服务启停。

### 2. SID 断言分类与处理依据

Oracle 允许已结束会话的 SID 被复用，连接池也可让不同事务先后复用同一会话；仅凭先后读取的 SID 相等不能证明复用了同一连接（参考 Oracle 19c `V$SESSION` 关于 `SERIAL#` 的说明）。按实际连接生命周期分类如下：

- **删除的跨时段硬不相等断言**（无法证明会话同时存活）：
  - `A03FlushDriver.java`：`triggerFaultCommit` 中 `pre.preSid != txSid`、`txSid != postSid`；`finishSuccessfulCommit` 中 `pre.preSid != txSid`、`txSid != postSid`。改为 `assertNonBlankSid` 断言非空且保留 `txSid` / `postSnapSid` 诊断记录。
  - `A03TransactionRecoveryIT.java`：T01 基线与最终快照 SID 不等（原第 328 行）；T02、T03、T04、T07、T08A 回滚后快照与事务 SID 不等；T07 最终快照与事务 SID 不等；T05 提交后钩子独立快照、初始提交后快照、最终快照与事务 SID 不等；T08B 回滚后快照与事务 SID 不等及与事务内快照 SID 不等。均保留全部快照读取调用与 `sid=` 证据记录，不跳过任何快照或账本校验；T01 仍执行基线 `readBaseline("T01-baseline", ...)`，T07 / T08A 结果证据补充记录 `txSid`。
  - `A03FlushDriverTest.java`：P9 提交后钩子独立快照不再要求与事务 SID 不同，改为断言快照 SID 非空非空白并记录；P9 后续事务 SID 不再假设必须更换，改为断言事务 SID 非空非空白并记录。
- **保留的同连接 / 同事务一致性校验**：`assertWritePrefixConsistency` 要求同一事务内所有写入 SID 与 `batchTime` 一致；IT T04、T08B 校验同一事务 8 次写入 SID 一致；T04、T08B 事务内快照（`isNewPhysicalConnection=false`、`isReadOnlyTransaction=false`）SID 必须等于事务写入 SID；`assertWriteMatchesExpected` 继续校验语句 ID、影响行数 1、事务活动、USER / SESSION_USER / CURRENT_SCHEMA、参数集合、参数值、`batchTime` 及写入连接 SID 非空非空白。
- **保留的独立快照隔离证据**：只读核查 `A03IndependentSnapshotVerifier`（未修改）：`readSnapshot` 每次新建 `DriverManager` 连接、关闭自动提交、`SET TRANSACTION READ ONLY`、执行用户 / `SESSION_USER` / Schema / `CURRENT_USER` 身份校验与非空白 SID 校验，读取位点与五张汇总表后在 `finally` 中回滚并关闭连接；`readInTransaction` 复用调用方事务连接且不关闭。`verifyPersisted`、独立账本、回滚无残留、提交可见性、位点、五表逐键断言全部保留，未用对象引用不等、固定布尔值或伪造 SID 替代隔离证据。
- **保留并执行的负例**：同一事务内 SID 被改变（`P13-prefix-sid`）；写入连接 SID 缺失（`null-sid`，新增）或空白（`blank-sid`）；事务未激活（`tx-inactive`）；`A03MyBatisFaultInterceptorTest` 中事务外写入与空白 SID 负例。

### 3. 修正前离线误拒绝复现（已核实，仅离线替身）

先为离线替身补充可复用 SID 能力并在未修改 `A03FlushDriver.java` 时执行新增的三个用例：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -Dtest='A03FlushDriverTest#reusedSidAcrossSequentialSnapshotsAndTransactionsIsAccepted+t01SameSidSnapshotsContinueToIdleTailWithoutDuplicateCommit+reusedSidDoesNotMaskWrongDataOffsetOrRollbackResidue' test
```

结果：退出码 `1`，`BUILD FAILURE`，`Tests run: 3, Failures: 2, Errors: 0, Skipped: 0`。具体失败路径：

- `reusedSidAcrossSequentialSnapshotsAndTransactionsIsAccepted`：`P26A-commit: transaction SID must differ from pre-round snapshot SID ==> expected: not equal but was: <FAKE-REUSED-27>`
- `t01SameSidSnapshotsContinueToIdleTailWithoutDuplicateCommit`：`T01SID-expiry: transaction SID must differ from pre-round snapshot SID ==> expected: not equal but was: <FAKE-REUSED-27>`
- `reusedSidDoesNotMaskWrongDataOffsetOrRollbackResidue` 在修正前即通过，因为错误数据 / 位点 / 回滚残留断言分别先于或独立于 SID 不等比较触发。

该复现对应 R2 中「先后独立快照 SID 相等被误拒绝」的同类缺陷；仅离线替身执行，不代表真实 IT 已复跑。

### 4. 离线 SID 复用回归用例与替身支持

- `OfflinePort.verifyPersisted` 新增可选 `forcedSnapshotSid`，`FakeStore` 新增可选 `forcedTransactionSid`、`committedOffsetDelta` 与 `leaveResidueOnInjectedFailure`（仅测试替身，不涉及生产代码与通用框架）。
- `reusedSidAcrossSequentialSnapshotsAndTransactionsIsAccepted`：所有快照与两个先后事务均返回同一 SID `FAKE-REUSED-27`；正常提交 10→13（8 写入、7 行）、后续提交 13→14（8 写入、12 行）全部写入 SID 一致且均为复用 SID，空闲尾轮无重复提交；另一场景在相同 SID 下注入故障回滚（提交前缀 2 次写入、位点保持 10、统计行 0），恢复后重放提交到 13（3 个计划、7 行、累计 4 次提交含 1 次失败）且全部写入仍为复用 SID。
- `reusedSidDoesNotMaskWrongDataOffsetOrRollbackResidue`：在复用 SID 下分别注入重复累加（断言触发 `cumulative success mismatch`，位点 13、行数 7）、位点偏移（触发 `nextOffset mismatch`，库内位点 14）与回滚残留（触发 `cumulative presence mismatch`，位点 10、存在残留行），证明相同 SID 不会掩盖错误数据、位点或回滚残留。
- `t01SameSidSnapshotsContinueToIdleTailWithoutDuplicateCommit`：离线模拟 T01 尾批路径，基线 10、5 条消息（offsets 10～14，4 有效 1 无效），快照与事务均返回 `FAKE-REUSED-27`；两个累计阶段后在到期提交 10→15（14 次写入、13 行、累计成功 2 / 错误 2），证据中多次出现 `sid=FAKE-REUSED-27`；随后 `idleTailExpiryRound` 保持 `WAITING_END`、无 poll、无写入、提交次数仍为 1、仅休眠 `pollTimeoutMs`，确认同号快照不会导致重复提交。
- 负例保留并执行：`P13-prefix-sid`（同一事务内 SID 改变）、`tx-inactive`、`null-sid`、`blank-sid` 均按预期失败；`A03MyBatisFaultInterceptorTest` 对应负例继续通过。

### 5. 最终离线编译与定向单测结果（已核实）

```bash
cd /agent/cdc-config-platform/backend
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03FlushDriverTest,A03MyBatisFaultInterceptorTest test
```

- 离线编译：退出码 `0`，`BUILD SUCCESS`（JDK 8 / 预装 Maven，未执行 `clean`、`package` 或全量测试）。
- 定向单测：退出码 `0`，`BUILD SUCCESS`，`Tests run: 36, Failures: 0, Errors: 0, Skipped: 0`（`A03FlushDriverTest` 23 项、`A03MyBatisFaultInterceptorTest` 13 项）。
- `git diff --check` 退出码 `0`；变更范围核对为提示词允许的三个测试文件与本证据文件追加，另存在任务开始前既有的 `.claude/settings.local.json` 修改（未读取、未修改、未暂存）。

### 6. 限制、仅静态核查项与未验证项

- 本轮全部结果为离线编译与离线单测结果，未连接 Oracle / Kafka / ZooKeeper 或业务服务，未执行真实 IT；T02～T08 真实路径仍为 `SKIPPED_NOT_EXECUTED`，T01 真实尾批空闲检查仍未执行，真实库中「基线/最终快照 SID 相同后继续至空闲尾轮且无重复提交」尚未在真实 IT 中验证；仅由离线用例 `t01SameSidSnapshotsContinueToIdleTailWithoutDuplicateCommit` 覆盖离线替身路径。
- `A03IndependentSnapshotVerifier` 的独立连接创建、只读事务、身份校验、非空白 SID 与关闭路径仅做只读静态核查，未修改、未新增数据库权限或字典查询；未为证明不同时刻 SID 相同而接入实库。
- R2 已提交的 T01 事务不被误记为已回滚或验收通过；A03 历史子项仍为 `BLOCKED`，A48～A70 正式验收执行状态仍为 `NOT_RUN`，未修改 `ACCEPTANCE.md`。
- 工作区保留，未暂存、Commit 或 Push，等待 GPT 复审及单独发布授权。

---

## 十一、R5 离线修正记录（LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R5）

### 1. 接手、同步与范围

- 分支 `develop`；同步前 HEAD `2ecf750974114bf6b6a9ea1eb2389d1657fe7e48`，登记提交 `092e64b01a70be121d57ba49fe854e146459787a` 为实时 `origin/develop`，唯一父提交为 `2ecf750...`，差异仅 R5 提示词与大屏 README；已按授权安全快进至登记提交，工作区仅保留任务开始前既有 `.claude/settings.local.json` 个人修改（未读取、未修改、未暂存）。
- 仅修改 `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/` 下的 `A03FlushDriver.java`、`A03TransactionRecoveryIT.java`、`A03FlushDriverTest.java`、`A03CommitBoundaryCommitter.java`（仅补充核实根因类型的只读访问方法），以及本证据文件追加 R5 记录。未修改生产代码、依赖、配置、基线、既有证据或测试现场。
- 本轮严格离线：未连接 Oracle / Kafka / ZooKeeper 或业务服务，未启用 `a03it.enabled` 或管理开关，未执行真实 IT、SQL、夹具重置、消息发送、资源操作、清理或服务启停。

### 2. R4 脱敏证据只读核查结论

- 只读核查 R4 受限工作区已脱敏的 `EV/07-run-summary.txt`、T02 证据文件（24 行，止于 `T02-cross-batch` 与 `T02-pre`）及 surefire 结果摘要；未读取凭据、未导出原始日志、未追加探测。
- 可证实的顶层类型：T02 首个失败提交的顶层异常类型为 `MyBatisSystemException`；R4 摘要与 surefire 均记录原断言 `expected: <InjectedFaultException> but was: <MyBatisSystemException>`（原 `A03TransactionRecoveryIT.java:370` / `A03FlushDriver.java:696`）。
- 可证实的现场与范围：T01 通过（位点 15、汇总 13 行、空闲尾轮无重复提交）；T02 已生产并消费 offsets 0～2，夹具基线 0，写入故障注入点写索引 1（CAS 前缀），Oracle T02 位点 0、汇总 0 行，符合程序内回滚成功预期，但程序内回滚后的独立断言未执行到；T03～T08 跳过；`tests_run=8, failures=1, errors=0, skipped=6`；三轮累计 18 条消息，完整一轮计划数 31，本轮未投递。
- 内部原因链：R4 脱敏证据仅提供顶层 `MyBatisSystemException` 与断言失败信息，未提供失败 `CallRecord` 的类型链、根因类型或命中次数字段；因此 **原因链类型、根因、实际命中次数均无原始证据支持，明确标为内部原因链未证实**。R4 摘要 `root_cause` 中的包装描述属于文字推断，不能替代真实异常链证据。
- 其他根因：现有脱敏证据未指向其他根因，不另列阻塞；真实内部原因链仍待后续获授权复跑确认。

### 3. 三处异常类型断言的一次处理

- 共用断言：在 `A03FlushDriver` 新增 `assertInjectedFaultCommitRecord(String label, CallRecord record)`，统一复用 `A03ExceptionChain` 与 `CallRecord`：
  - 取消“顶层异常类必须直接等于 `InjectedFaultException`”的要求；顶层类型 `getExceptionClass()` 仅保留在失败诊断中。
  - 要求 `CallRecord.failureDetail` 真实存在；按类型（`isInstance`，非类名字符串或异常文本）在真实 cause 链中统计 `A03MyBatisFaultInterceptor.InjectedFaultException` 恰好命中 1 次。
  - 要求真实根因按类型为 `InjectedFaultException`；要求 cause 链完整（末节点无后续 cause，循环链、截断链或读取 cause 失败均不得放行），沿用 `A03ExceptionChain` 的循环与深度保护。
  - 排除验证自身失败：真实链不得含 `AssertionError` 或 `org.opentest4j.*`，不得含 `Error`（`isInjectedFaultOnly(1)` 为真），记录的 `verificationFailure`/命中字段需与真实链一致。
  - 失败诊断仅展示 `top`、类型链 `chain`、`hits`、`rootIsInjected`、`chainComplete`、`verificationFailure`、`injectedOnly`，不输出异常原文或异常消息。
- `A03CommitBoundaryCommitter.CallRecord`：补充 `hasFailureDetail`、`countExceptionType`、`exceptionRootCauseIs`、`exceptionChainComplete`、`exceptionChainHasVerificationFailure`、`exceptionChainIsInjectedFaultOnly`、`exceptionTypeChain`，均委托既有 `A03ExceptionChain` 检查真实失败 cause 链；未改变原记录语义。
- `A03FlushDriver.triggerFaultCommit`（原 696 行）：以共用断言替换原 7 条类型相等/链检查；保留失败记录、写入前缀、SQL、行数、连接 SID、位点、独立账本、恢复读、回滚持久化等全部断言。
- `A03TransactionRecoveryIT.assertFailedCommit`（原 1805 行）：移除 `expectedExceptionClass` 参数，改为调用共用断言；调用点 T02、T03、T04、T07、T08A、T08B 同步更新，其余事务状态、恢复、独立快照与回滚断言不变。
- `A03TransactionRecoveryIT.assertFailedCommitRecord`（原 1903 行）：改为调用共用断言；`assertSingleFailedCommit`（T02/T03/T04）与 `assertCommitChainAfterFailure`（T07/T08A 重放后的首个失败记录）继续复用。

### 4. T01～T08 异常路径全面核查

- T01：无故障注入异常断言，未改动。
- T02/T03/T04：首个失败提交均为 MyBatis 拦截器注入经框架包装路径，统一走共用断言；T04 事务内快照、T08B 事务内快照与回滚断言保留。
- T07：首个失败提交走共用断言；恢复读取直接注入 `InjectedRecoveryReadException` 仍严格按直接类型断言（IT 932/953 行、Driver 763 行），未放宽；`assertCommitChainAfterFailure` 对重放后首个失败记录调用共用断言，后续成功提交要求 `getExceptionClass()` 为空。
- T08A：首个失败提交及重放后首个失败记录走共用断言；成功重放链与重启到 `WAITING_END` 无故障断言保持不变。
- T08B：首个失败提交走共用断言；重启实例 `engineB2` 仅走 `assertSuccessfulCommitChain`（要求成功、无异常类），`engineB3` 重启在 `WAITING_END` 无 poll/写入/提交，异常断言未放宽。
- T05：提交后钩子 `PostCommitInjectedException` 由测试钩子直接抛出，不经 MyBatis；`assertPostCommitChain` 仍严格断言钩子异常类与链名，未与 MyBatis 注入混用或放宽。
- T07 恢复读取直接注入与 T05 提交后钩子严格保持原断言；本轮未发现范围外问题。

### 5. 修正前离线复现与回归覆盖（已核实）

- 修正前复现（真实 `A03FlushDriver` + `KafkaStatsConsumerEngine` + `A03CommitBoundaryCommitter.CallRecord` 异常记录路径，仅离线替身，FakeStore 支持可配置包装）：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -Dtest='A03FlushDriverTest#a58RollbackPrefixesAfterCasFirstMergeAndAllWritesThenReplayOnce+frameworkWrappedInjectedFaultCommitIsAccepted' test
```

  结果：退出码 `1`，`Tests run: 2, Failures: 1, Errors: 0, Skipped: 0`。直接抛出注入异常的 `a58RollbackPrefixes...`（前缀 1、2、全部 8 次写入）通过；经 `org.mybatis.spring.MyBatisSystemException` 包装的用例失败于旧断言，失败消息保留为 `P7W: unexpected commit exception class ==> expected: <InjectedFaultException> but was: <MyBatisSystemException>`（旧 `A03FlushDriver.java:696`，对应 R4 T02 症状）。
- 新增/更新离线回归：
  - `frameworkWrappedInjectedFaultCommitIsAccepted`：真实驱动故障提交注入 `MyBatisSystemException -> InjectedFaultException`，断言顶层类型保留 `MyBatisSystemException`、根因命中 1 次、回滚位点 10/0 行，并完成恢复与重放到 13/7 行。
  - `multiLayerWrappedInjectedFaultCommitIsAccepted`：真实驱动注入 `MyBatisSystemException -> PersistenceException -> IllegalStateException -> InjectedFaultException` 多层包装，验证通过及回滚/恢复。
  - `sharedAssertionRejectsMissingOrMalformedInjectedFaultChains`：经真实 `A03CommitBoundaryCommitter` 记录 `CallRecord`，负例覆盖无注入相同外层、同名简单类名、仅异常文本匹配、重复注入、根因不符、验证失败混入、循环 cause 链、超过深度保护的截断链；均被共用断言拒绝，且失败诊断包含类型链/命中数/验证结果字段，不含哨兵异常原文。
  - 既有 `a58RollbackPrefixesAfterCasFirstMergeAndAllWritesThenReplayOnce`（前缀 1、2、全部 8 次写入）继续通过，仍检查写入前缀、SQL 顺序、位点保持 10、统计 0 行及恢复重放；`a58RecoveryReadFailsTwiceWithoutPollOrWriteThenReplay` 与 `a59PostCommitHookSeesIndependentSnapshotAndFollowUpAddsOnce` 继续通过，分别覆盖 T07 恢复读取直接注入与 T05 提交后钩子路径。
- 最终离线编译与定向单测：

```bash
cd /agent/cdc-config-platform/backend
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03FlushDriverTest,A03ExceptionChainTest,A03MyBatisFaultInterceptorTest test
```

  - 离线编译：退出码 `0`，`BUILD SUCCESS`（99 个测试源文件编译，JDK 8 / 预装 Maven，未执行 `clean`、`package` 或全量测试）。
  - 定向单测：退出码 `0`，`BUILD SUCCESS`，`Tests run: 44, Failures: 0, Errors: 0, Skipped: 0`（`A03FlushDriverTest` 26 项、`A03ExceptionChainTest` 5 项、`A03MyBatisFaultInterceptorTest` 13 项）。
- `git diff --check` 退出码 `0`；变更范围仅限提示词允许的四个测试文件与本证据文件追加，另存在任务开始前既有 `.claude/settings.local.json` 修改（未读取、未修改、未暂存）。

### 6. 仅静态核查路径与未验证项

- 本轮未执行真实 IT；`A03TransactionRecoveryIT` 的 T01～T08 保持 `@EnabledIfSystemProperty(a03it.enabled=true)` 默认跳过。T02/T03/T04/T07/T08A/T08B 的共用异常断言在真实 Spring/MyBatis 事务链路中的行为仅完成静态核查与离线等价包装验证。
- T07 恢复读取直接注入、T05 提交后钩子直接注入及 T08A/T08B 重启/重放路径的 IT 断言仅作静态核查；T08B 完整重启现场未在真实环境复验。
- R4 真实内部异常原因链仍为未证实；本轮离线包装复现不代表 R4 原始链已获证实，真实链需后续单独授权的真实 IT 复跑确认。
- A03 历史子项仍为 `BLOCKED`；A48～A70 正式验收执行状态仍为 `NOT_RUN`，未修改 `ACCEPTANCE.md` 状态列。
- 工作区保留，未暂存、Commit 或 Push，等待 GPT 复审及单独发布授权。

---

## 十二、R7 离线修正记录（LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R7）

### 1. 接手、同步与范围

- 分支 `develop`；同步前 HEAD `7b5e4bf9f851239a768ed63d241298b4cce3469e`。登记提交 `db8f191462f58bc8513193e46239c8f6eb653b08` 为实时 `origin/develop`，唯一父提交为 `7b5e4bf9f851239a768ed63d241298b4cce3469e`，差异仅 R7 提示词与大屏 README；已按授权安全快进至登记提交。工作区保留任务开始前既有 `.claude/settings.local.json` 个人修改（未读取、未修改、未暂存）。
- 仅修改 `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/` 下的 `A03TransactionRecoveryIT.java`、`A03MyBatisFaultInterceptorTest.java`，并追加本证据记录。未修改生产代码、依赖、配置、基线、既有证据或测试现场。
- 本轮严格离线：未连接 Oracle / Kafka / ZooKeeper 或业务服务，未启用 `a03it.enabled` 或管理开关，未执行真实 IT、SQL、夹具重置、消息发送、资源操作、清理或服务启停。

### 2. R6 已有脱敏证据只读核查

- 只读核查 R6 受限工作区已脱敏的 `EV/07-run-summary.txt`、T07 与 T08 逐例证据文件，以及相关后置 Kafka/Oracle 状态摘要；未读取凭据、未导出原始日志、未执行补跑或额外探测。
- R6 已有摘要是 8 例、7 通过、1 失败、0 错误、0 跳过；T01～T07 通过，T08 失败于 T08B-e2。失败为 `java.lang.AssertionError`，消息 `T08B: fault callback invoked after trigger`；R6 摘要记录 surefire 顶层位置为 `A03TransactionRecoveryIT.java:1226`、抛出位置为 `FaultCallback.onWrite` 的 `A03TransactionRecoveryIT.java:2249`。该摘要是 R6 已有证据，本轮未在真实环境复现该失败，仅作为核对依据。
- R6 现场与回传一致：历史消息 18 条，R6 新增消息 31 条，累计消息 49 条；T08 topic 末端 6；Oracle 共 9 行位点、51 行汇总（完整成功预期 58 行）；T08A 位点 3、汇总 7 行，T08B 位点 3、汇总 0 行；故障提交共享断言 T02/T03/T04/T07/T08A/T08B 均已通过。上述数字均来自已有脱敏摘要，本轮未修改现场。
- T08 逐例脱敏证据显示 T08A 完整通过；T08B-e1 记录事务内快照 `sid=147 tentativeNextOffset=6 rows=7 txActive=true`、回滚位点 3/0 行、失败轮询 `[3, 4, 5]`、关闭后 T08A 仍保留 7 行；T08B-e2 记录到 `T08B-e2-expiry-pre nextOffset=3 rows=0 sid=19` 为止，没有到期提交完成记录。e2 到期提交内的实际写尝试次数未在已有脱敏证据中输出，**不推断，标为未证实**；该失败与事务未持久化由后续 Oracle/Kafka 现场（T08B 位点 3、汇总 0 行，Kafka 末端 6）相互印证。
- T07 退回核对存在口径差异：R6 摘要与逐例证据的最终行为 `T07_result ... injectedReadFailures=2 sleeps=[50, 50, 50]`；逐条证据为 `faultCommit ... sleeps=[50]`、`replay-r1 ... sleeps=[50]`、`replay-r2/r3 ... sleeps=[]`。源码当前断言为 `[RETRY_BACKOFF_MS, RETRY_BACKOFF_MS, RETRY_BACKOFF_MS]`，并注明恢复读失败退避两次、重放再退避一次。先前回传中的“单次退避”仅对应故障提交后的中间阶段，不能代表 T07 最终 sleeps 序列；最终序列为 3 次 50ms 退避。
- 分类结论：8 例统计、异常消息、T08B 现场状态与 T07 sleeps 序列属于已有脱敏证据；R6 摘要把根因归为“T08B 故障回调在 e1 后未清除并被 e2 首次写入再次触发”与当前源码机制相符，属于源码核查结论；e2 实际写尝试次数属于未证实项，本轮未据此补跑或改写 R6 现场。

### 3. 故障回调生命周期核查

- 拦截器 `A03MyBatisFaultInterceptor`：`callback` 为 volatile 字段（191 行），`setCallback`（473 行）只替换引用，`reset`（477～481 行）才会清空事件、序列与回调。`intercept` 在记录 `WriteEvent` 与 `events` 后清理本次调用上下文，再读取当前 `callback` 并调用 `onWrite`（300～325 行）；回调抛异常不会清除 `callback`，也不会回滚已记录的写入事件，因此未解除的回调会在下一次写入再次触发。
- `A03TransactionRecoveryIT.FaultCallback`（2201 行起）：`install()` 调用 `faultInterceptor.setCallback(this)`（2234～2235 行）；`onWrite` 首先检查 `triggered`，已触发时直接抛出 `AssertionError(label + ": fault callback invoked after trigger")`（2250 行）；命中目标写入后设置 `triggered=true`、`triggerCount++`，并在需要时捕获事务内快照，随后抛出 `InjectedFaultException`（2270～2301 行）。每个测试方法在 `initialize()`（117 行）新建拦截器；`@AfterEach tearDown`（144～149 行）兜底执行 `faultInterceptor.setCallback(null)`，但它只在整个测试方法结束后运行，无法覆盖同一测试方法内后续实例的写入。
- 各用例安装、触发与解除点：
  - T02（366～367 行安装，目标写索引 1）、T03（427～428 行安装，目标写索引 2）、T04（489～490 行安装，目标写索引 0 且捕获事务内快照）：故障回滚后该方法内无后续业务写入，回调由 `@AfterEach` 结束时兜底解除。
  - T07（903～904 行安装，目标写索引 2）：已在恢复读取并回到 `READY` 后、`syncAfterRecovery` 与重放写入前显式执行 `faultInterceptor.setCallback(null)`（986 行），并保留此前写入历史。
  - T08A（1050～1051 行安装，目标写索引 2）：已在回滚与独立基线核对后、T08A 重放写入前显式执行 `faultInterceptor.setCallback(null)`（1075 行），并保留此前写入历史。
  - T08B（1161～1162 行安装，目标写索引 0 且捕获事务内快照）：修正前在 T08B-e1 关闭后创建 T08B-e2 前缺少解除回调，导致 e2 到期提交首次写入命中旧回调的 `triggered` 断言；`@AfterEach` 无法在此前生效。本轮按最小修正补上显式解除。
- T01、T05、T06 未安装 `FaultCallback`；本轮未发现其他范围外问题，不修改其他用例行为。

### 4. 最小修正与离线回归

- `A03TransactionRecoveryIT.java`（当前 1210 行）：在 T08B-e1 已完成故障命中、事务内快照、回滚、关闭及关闭后的 T08B/T08A 两项快照核对之后，创建 T08B-e2（1212 行）之前，仅执行 `faultInterceptor.setCallback(null);`。未清空拦截器、未替换实例、未放宽重复触发断言，保留写入历史与既有 T08B 断言；T08B-e2 到期单次提交、独立账本与 7 行汇总、空闲尾轮、T08B-e3 重启无重复及 T08A 不受影响检查均保留。
- `A03MyBatisFaultInterceptorTest.java`：复用既有连接、执行器、SQL/参数与 `interceptUnwrapped` 等替身，在现有 `callbackFailureStillRecordsWriteButCleansContextForNextCall` 之后新增 `staleCallbackTriggersAgainOnNextWriteUntilExplicitlyCleared`：
  - 反例：首次写入触发注入故障回调并抛出 `InjectedFaultException`，写入事件计数为 1；未解除回调时，新连接的下一次写入再次触发旧回调并抛出 `AssertionError`（包含 `stale callback invoked again`），写入事件计数增至 2，证明写入先记录、旧回调会重复触发。
  - 正例：显式 `setCallback(null)` 后，第三个新连接正常写入并返回 1；回调调用次数保持 2，写入事件计数为 3，三条历史写入的连接 SID `111`、`222`、`333` 均保留，证明解除回调不丢失历史记录。
  - 该测试仅验证拦截器离线生命周期行为；IT 中 T08B 调用位置属于静态核查，未新增测试框架或重复既有清理上下文测试。

### 5. 离线验证结果

```bash
cd /agent/cdc-config-platform/backend
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03MyBatisFaultInterceptorTest,A03FlushDriverTest test
```

- 离线编译：退出码 `0`，`BUILD SUCCESS`（testCompile 编译 99 个测试源文件；JDK 8 / 预装 Maven，未执行 `clean`、`package` 或全量测试）。
- 定向单测：退出码 `0`，`BUILD SUCCESS`，`Tests run: 40, Failures: 0, Errors: 0, Skipped: 0`（`A03MyBatisFaultInterceptorTest` 14 项、`A03FlushDriverTest` 26 项）；surefire 报告已列出新增用例 `staleCallbackTriggersAgainOnNextWriteUntilExplicitlyCleared`。
- 未执行真实 IT，未启用 `a03it.enabled` 或管理开关；未连接数据库、Kafka、ZooKeeper 或业务服务，未执行 SQL、消息收发、夹具重置、资源清理或服务启停。

### 6. 静态核查、未验证项与停止点

- 新增用例仅证明拦截器在离线替身下的回调重复触发与显式解除行为；T08B 调用位置、T07/T08A 已有解除位置及其他用例生命周期完成静态核查，未做真实 IT 执行。
- R6 中 T08B-e2 的实际写尝试次数仍为未证实；本轮最小修正后的真实 T08 串行行为（T08A、T08B）尚未在真实环境补测，需另批授权后执行，且不得据此重跑 T01～T07。
- R6 全部历史现场与证据保留，未做资源清理。A03 历史子项仍为 `BLOCKED`；A48～A70 正式验收执行状态仍为 `NOT_RUN`，未修改 `ACCEPTANCE.md`。
- `git diff --check` 退出码 `0`；变更范围仅提示词允许的两个测试文件与本证据文件追加，另存在任务开始前既有 `.claude/settings.local.json` 修改（未读取、未修改、未暂存）。工作区保留，未暂存、Commit 或 Push，等待 GPT 复审及单独发布授权。
