# LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001

步骤 5 · 定时提交测试适配与验收证据整理（仅离线）

## 接手和边界

在 /agent/cdc-config-platform 的 develop 按 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)和[大屏进度](../README.md)接手。记录同步前后 HEAD、分支和工作区。允许安全快进至启动指令指定的登记提交，父提交 `5632fe5943ba77c70402efefe8e091774fd49bcf`，登记差异仅本提示词和大屏 README。若已到登记提交则跳过同步。分叉或覆盖风险即停，保护个人改动，不读写 .claude/settings.local.json。

对照[需求 R40～R46](../REQUIREMENTS.md#flush-requirements)、[定时提交设计](../DESIGN.md#timed-flush-design)、[A48～A64](../ACCEPTANCE.md#flush-acceptance)、[A65～A70](../ACCEPTANCE.md#display-checks)、[原 A03 的 T01～T08](LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001.md)和[历史隔离方案](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md)。原材料仅用于追溯，O1 已完成，不重建资源，不重启旧 R3。

负责人仅批准本轮修改 backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/ 内直接相关的 A03 测试、测试辅助类及必要离线单测，新增 docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md。复用已有 13 个 A03 文件，按需修改。不得改生产代码、前端、依赖、配置、SQL、旧报告或正式基线。若发现生产代码问题，记录最小复现和影响，继续可独立完成部分。

全程禁止连接真实数据库、Kafka、ZooKeeper 或调用运行中服务，禁止执行 SQL、迁移、真实 IT、创建或清理资源、启停服务、重放业务消息。所有外部操作仅通过替身模拟。严禁启用 a03it.enabled 或任何真实管理开关。禁止暂存、提交和推送。

## 适配提交边界

- 重点核对 A03TransactionRecoveryIT、A03ExpectedLedger、计数器、故障拦截器和提交包装器。去除「每个非空 poll 必提交、空 poll 必不提交」假设。通过现有单调时钟注入控制时间，不用真实睡眠凑间隔。区分 Oracle 已提交位置 P 和内存下一位置 Q，以实际消息位置、坏消息跳过及跨批同键增量独立构造预期，不调用生产聚合器生成期望值。
- 保留每轮最多一次 poll。未到期时五表和 P 不变；到期且 Q>P 时，批后、空 poll 或追平检查均可提交一次。按整个区间验证 CAS、写入顺序、同键合并和成功后计时。失败丢弃未确认增量，重读失败期间不 poll、不写，确认已提交不重计，重放前按已有规则退避。
- 保留 T01～T08 的真实事务代理、独立连接快照、回滚、已提交但调用方见异常、重启和恢复断言。将 T02～T04、T07、T08 与 A58，T05 与 A59，T06/T08 与 A60 对照。正常关闭不等同于强杀。另列 A61 越界及 A62 竞争事务缺口。保留原消息与授权范围，若新场景需增加消息或资源，只列差异供后续审批。

## O2-A 五项必修

| 问题 | 修正及离线核验 |
|---|---|
| 拦截时序 | Executor.update 进入时建立本次调用上下文，在 proceed 内捕获 StatementHandler.prepare 的事务与连接信息，执行返回后核对实际影响行及对应关系，再按阶段触发故障。异常也在 finally 清理，防止串用上次证据。验证无捕获、错误连接、执行失败均不能记为成功命中。 |
| 异常链 | 处理框架包装及原因链循环。按注入点、类型、实际命中次数和独立快照判定，区分真实注入与验证代码自身失败；错误原因或未命中必须失败。 |
| 跨用例停止 | 同轮任一用例或前后置校验失败，阻止后续用例继续产生真实操作，保留首错并释放本轮本地资源。验证失败后下一例外部调用为零；不依赖仅排序。 |
| 数据库目标 | 淘汰 URL 子串匹配，精确核准隔离目标、主机、端口、服务及账号。首次写前校验真实会话身份和当前 Schema，保留同事务连接核对。用离线样例验证相似但错误的目标均被拒绝。 |
| Topic 归属 | 核对批准集群、精确名称和本轮创建凭证，优先绑定实际 Topic ID，跨进程可复核。仅名称、分区数或副本数相同不足以证明归属。同名重建、证据缺失或无法确认须拒绝写入或删除，不得放宽原限制。仅用模拟管理客户端验证。 |

## 交付与停止点

1. EVIDENCE.md 逐行覆盖 A03 和 A48～A70 共 24 项。每项列出已覆盖断言、来源（提交、测试方法、报告或受限证据位置）、证据类型、未覆盖部分及最小后续操作。区分已核实、仅有回传、待补测和需另批真实操作。引用[开发联调报告](../reports/LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md)、迁移及展示验证记录，不复制敏感数据或原始日志。
2. 优先复用已有结果，勿重新跑历史任务。重点核对 A48 保护分支、A49 存储与 Java 边界、A50 重启生效、A51～A57 计时与统计、A58～A62 故障、A63 页面及 A64 对照。相同引擎不同计时间隔不能代替真实旧版对照，9 次提交不等于 SQL 次数。A65～A70 引用已接受实现与现有验证，不重跑整套页面测试。
3. 按 JDK 8、Maven 隔离编译测试代码，不用 clean 或 package 覆盖运行产物；仅显式选择经检查不触网的相关单测。对五项修正和新提交边界提供正反例，静态核对真实 IT 默认关闭，不执行真实 IT。记录命令、数量、失败和限制。不得靠删除断言或跳过失败项求绿。
4. 执行 git diff --check，核对新增文件和敏感信息。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、变更清单、五项修正证据、测试结果、复用项和待审批缺口。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。保留工作区等待复审及单独发布授权。
