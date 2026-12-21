# LARGE-SCREEN-KAFKA-FLUSH-JAVA-001-R1

步骤 3 远程复审修正，仅处理以下两处异常路径。

## 接手与范围

在 /agent/cdc-config-platform 的 develop 分支按 CLAUDE.md 和[大屏进度](../README.md)接手。核对登记提交父提交为 `55762801a82925c9aae461de85fccfdb97c90024`，差异仅本提示词与大屏 README。按启动指令安全快进，记录前后 SHA。遇分叉、覆盖风险或范围不明即停。保留既有修改，不读写 .claude/settings.local.json。

参照[原任务](LARGE-SCREEN-KAFKA-FLUSH-JAVA-001.md)、[需求 R33、R35、R45](../REQUIREMENTS.md)及[设计](../DESIGN.md#timed-flush-design)。原任务已发布，不重复实施。仅改 KafkaStatsConsumerEngine.java 及直接相关的 KafkaStatsConsumerEngineTest.java、KafkaStatsConsumerStartupTest.java 和必要的模拟消费者。复用现有分类器、计时器及退避机制，不新增配置，不改变正常提交策略、事务或统计口径。

## 两项修正

1. **写失败且重读成功时避免立即反复写。** 检查 checkExpiryAndCommit → enterRecovery → attemptRecovery。提交异常后仍先废弃未确认增量，重读库内位点及分区边界。若库内仍为原 P 且需要重放，下一次 poll 或重试写入前按 retryBackoffMs 可中断退避，避免连续失败时空转。不要重置到期计时，不要重复等待。重读失败沿用既有退避，确认库内已到目标 Q 时沿用成功计时且不重放。保留缺口修正、越界分轮和关闭语义。
2. **恢复与越界读取边界时保留异常分类。** 检查 attemptRecovery 和 handleOutOfRange 对 beginningOffset、endOffset 的捕获。使用 KafkaConsumerFailureClassifier.classify（含包装原因链）。认证、授权、配置错误立即向外抛给现有 runLoop 分类处理并停止消费，不再次读取边界、不初始化或推进位点，不输出敏感异常原文。临时故障保持恢复状态并退避，恢复前不 poll、不写入。避免在外层再次吞掉终止类异常。

## 隔离验证与停止点

- 用模拟提交器、可控时钟和记录等待的 sleeper 验证连续两次写失败但重读一直成功，每次重放前均有退避，成功后只计一次。覆盖重读失败后恢复、已提交但结果未知、CAS 冲突和中断，检查无重复等待及计时重置错误。
- 覆盖恢复和越界两条路径，在非首次定位时注入认证、授权、配置错误（含包装异常）及临时超时。断言终止类无后续重试、无额外写入、日志脱敏，临时类退避后可恢复。保留原有断言，使用 JDK 8、Maven 运行原 11 个定向测试类及新增用例，执行 mvn clean package -DskipTests。不得运行依赖真实环境的测试。
- 不连接数据库、Kafka 或 ZooKeeper，不执行 SQL、迁移、服务操作、A03 实操或历史清理。不改文档、SQL、依赖和其他模块。A03 仍 BLOCKED，A48～A64 正式验收仍 NOT_RUN。
- 核对差异、空白和敏感信息，按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、变更文件、修复及测试证据、命令、构建结果与未验证项。保留工作区，停止等待单独发布授权，不暂存、不提交、不推送。
