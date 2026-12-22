# LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R2

步骤 5 · R1 远程复审后的三项离线修正

## 恢复与范围

在 /agent/cdc-config-platform 的 develop 接手。只读查看 /root/ls-session-backup-20261222/SESSION-HANDOFF.md，核对分支、工作区、端口状态和实时远端。记录同步前后 HEAD。启动指令指定的登记提交须为远端 develop，唯一父提交为 `a50a135ba8bc566973626ea8e97cce94d10c8a5f`，变更仅本提示词和大屏 README.md。允许从该父提交安全快进至登记提交，已一致即跳过。遇远端漂移、分叉或覆盖风险即停并回报。保留个人修改，不读取、不修改、不暂存 .claude/settings.local.json。无需启停服务。

阅读 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[进度](../README.md)、[R1](LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R1.md)、[验收要求](../ACCEPTANCE.md#flush-acceptance)和[证据清单](../reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)。保留 R1 的隔离和技术断言，不重做历史任务。

只允许修改 backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/ 内直接相关的既有 A03 测试及辅助类，重点是 A03TransactionRecoveryIT、A03FlushDriverTest、A03KafkaTopicAdmin、A03KafkaTopicOwnershipTest，必要时小改 A03FlushDriver。仅在上述 EVIDENCE.md 追加 R2 证据。复用现有驱动和替身，不新增通用框架，不扩大消息或资源预算。不改生产代码、前端、配置、依赖、SQL、其他文档或正式基线。

## 修正与回归

1. **T01 累计口径**。R1 的 A03TransactionRecoveryIT 第 238 行误把整段预览当作本轮增量。用原五条消息复现，尽量共用 IT 和离线测试的阶段断言，避免另一份独立正确的断言掩盖 IT 错误。0 秒累计 2 条有效，59 秒累计 4 条有效、0 条坏消息，两次独立快照均证明 P 和五表未变。60 秒在受控末条坏消息场景下核对整个区间 4 有效、1 无效，成功和错误各 2，位点到 P+5，CAS 与五表写入计划仅提交一次。保留空闲不重提。记录修正前失败和修正后结果。
2. **空轮和短批**。T01 阶段目标 P+2、P+4 不能被合法短批跨过，可把测试读取上限降至 1 并同步会话断言。区分受控的末条到期场景与真实空轮。若到期空轮已提交 P+4，按实际区间核对，余下一条另计时、仅推进位点，禁止假定已经提交 P+5 或重复提交。T05 追加消息后允许首轮空，不要求一次调用即读到。T06 初始三条和 T08B 重启三条若要求单次提交，用冻结时钟有界累计到目标后再推进到期，核对尾批 WAITING_END、等待记录和计时重置，联动检查后续状态、提交链和解析数。保留每轮至多一次 poll、时间与轮次上限、异常即停。离线覆盖首轮空、短批拆分、到期空轮及正常路径，不放松总数、位点和防重断言。
3. **创建归属**。核对项目当前 Kafka 客户端 API，从每个创建成功的响应取得对应 Topic ID，与随后按名称查询的 ID 交叉验证后才能登记。若响应 ID 缺失、全零、无法读取、不支持或不一致，必须失败，禁止为该对象登记凭证、写入、删除或仅凭名称认领。保留本轮 ID、集群、精确名称和按 ID 删除校验。记录已创建但未确权对象供人工处理，不自动清理。模拟匹配、缺失及创建后同名替换，断言错误对象无凭证且不会被操作。不得升级依赖或降级校验。

## 验证与停止点

- 仅离线使用 JDK 8，在 backend 执行 mvn -o -DskipTests test-compile 和 mvn -o -Dtest=A03FlushDriverTest,A03KafkaTopicOwnershipTest test。可显式追加核实不触网的受影响单测。禁止 clean、package、全量测试、真实 IT 及任何真实管理开关。静态核对 IT 默认关闭。
- 不连接数据库、Kafka、ZooKeeper 或运行中的业务服务，不执行 SQL、迁移、重放、真实资源操作或服务启停。不继承历史写入授权。
- 保留既有证据，追加三项前后对照、测试命令、实际结果及限制。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。核对 git diff --check、文件范围和敏感信息。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、变更清单、同步记录及未验证项。保留工作区，禁止暂存、Commit 或 Push，等待复审及单独发布授权。
