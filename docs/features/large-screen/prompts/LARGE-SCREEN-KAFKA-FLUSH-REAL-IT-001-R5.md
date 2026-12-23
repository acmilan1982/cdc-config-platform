# LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R5

步骤 6 · 第三轮真实 IT 失败后的离线修正

## 接手和范围

在项目 develop 读取 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[大屏进度](../README.md)、[验收基线](../ACCEPTANCE.md)及[第三轮记录对应的提示词](LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R4.md)。历史任务只供追溯，不执行其中命令。记录分支、工作区及同步前后 HEAD。启动指令指定的登记提交须为实时 origin/develop，唯一父提交为 `2ecf750974114bf6b6a9ea1eb2389d1657fe7e48`，差异仅本提示词和大屏 README。允许从该父提交安全快进至登记提交，已一致跳过。分叉、漂移或覆盖风险即停。既有 .claude/settings.local.json 不读取、不改动、不暂存。

本次授权仅限离线修正和只读核查 R4 已有脱敏证据。仅修改 backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/ 下 A03FlushDriver.java、A03TransactionRecoveryIT.java、A03FlushDriverTest.java，必要时修改 A03CommitBoundaryCommitter.java 以核实根因类型。另在 [EVIDENCE.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md) 追加 R5 记录。其他文件只读，不修改生产代码、依赖、配置、基线或既有证据。

## 现场及证据

按第三轮回传，T01 通过，T02 在第一个写操作后的异常断言处失败，T03～T08 跳过。本轮新增 T01 5 条、T02 3 条，三轮累计 18 条。T01 位点 15、汇总 13 行，T02 Kafka 末端 3、Oracle 位点 0、汇总 0 行。现场符合回滚预期，程序内回滚后独立断言未完成。完整一轮的计划数为 5 + 3 + 23 = 31，本次不投递。

只读核查 R4 受限目录中已脱敏的结果摘要和 T02 证据。分别记录顶层类型、原因链类型、根因、实际命中次数及可验证范围。若只有 MyBatisSystemException 顶层信息，明确标为内部原因链未证实。不得以模拟结果代替真实链，禁止读取凭据、导出原始日志或追加探测。若已有证据指向其他根因，单列阻塞并报告。

## 离线修正

1. 先用现有离线替身重现直接抛出注入异常可通过、经 MyBatisSystemException 包装后旧断言误拒绝。走真实测试驱动和 CallRecord 的异常记录路径，保留修正前失败位置。禁止连接外部系统。
2. 一次处理 A03FlushDriver.triggerFaultCommit（原 696 行）、A03TransactionRecoveryIT.assertFailedCommit（1805 行）及 assertFailedCommitRecord（1903 行）。优先共用一个断言，复用 A03ExceptionChain 和 CallRecord。顶层类型保留诊断，取消必须直接抛出 InjectedFaultException 的要求。不能仅凭外层类型、类名字符串或异常文本判定成功。
3. 要求真实 cause 链中拦截器注入异常按类型恰好命中一次，实际根因必须为该注入类型，排除验证自身失败。保留原有循环和深度保护，无法确认根因时不得放行。失败诊断只展示类型链、命中数及验证结果，不输出异常原文。保留注入位置和次数、事务状态、写入顺序、SQL、行数、连接身份、位点、独立账本、回滚及恢复断言。
4. 核查 T01～T08 全部相关调用，特别是 T07、T08A 重放后的首个失败记录和 T08B 重启路径。区分 T05 提交后钩子与 T07 恢复读取的直接注入，禁止笼统放宽异常断言。范围外问题只报告。
5. 回归覆盖直接注入、真实框架异常类包装、多层包装。负例至少覆盖无注入的相同外层、同名或仅文本匹配、重复注入、根因不符、验证失败混入。验证现有第 1、2、全部写入后故障路径仍检查回滚。明确哪些路径只做静态核查。

## 验证与停止点

在 backend 使用 JDK 8、Maven 离线执行，记录命令、退出码、测试总数及失败、错误、跳过数。

```bash
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03FlushDriverTest,A03ExceptionChainTest,A03MyBatisFaultInterceptorTest test
```

禁止 clean、package、全量测试、真实 IT、开启 a03it.enabled 或管理开关。禁止连接 Oracle、Kafka、ZooKeeper 或业务服务，禁止 SQL、夹具重置、消息收发、资源操作、清理和服务启停。保留全部历史现场。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。

执行 git diff --check、范围和敏感信息核查。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步记录、实际变更清单、三处断言处理、R4 证据结论、离线复现和回归结果、未验证项。保留工作区，禁止暂存、Commit 或 Push。等待复审及单独发布授权。
