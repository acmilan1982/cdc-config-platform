# LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R7

步骤 6 · 第四轮真实 IT 失败后的离线修正

## 接手和范围

在项目 develop 读取 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[大屏进度](../README.md)、[验收基线](../ACCEPTANCE.md)及[第四轮记录对应的提示词](LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R6.md)。历史任务只供追溯，不执行其中命令。记录分支、工作区及同步前后 HEAD。启动指令指定的登记提交须为实时 origin/develop，唯一父提交为 `7b5e4bf9f851239a768ed63d241298b4cce3469e`，差异仅本提示词和大屏 README。允许从该父提交安全快进至登记提交，已一致跳过。分叉、漂移或覆盖风险即停。既有 .claude/settings.local.json 不读取、不改动、不暂存。

本次授权限于离线修正、定向验证及只读核查 R6 已有脱敏证据。仅允许修改 backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/ 下的 A03TransactionRecoveryIT.java、A03MyBatisFaultInterceptorTest.java，并在 [EVIDENCE.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md) 追加 R7 记录。其他文件只读。

## 核对 R6

R6 共 8 例，7 通过、1 失败、0 错误、0 跳过。T08A 已通过子场景检查。T08B-e1 注入后完整回滚，T08B-e2 正常提交遇到旧回调抛出的 AssertionError，T08 整体失败。现场为历史 18 条加本轮 31 条，T08 末端 6，T08A、T08B 位点均为 3，分别有 7、0 行汇总；全套 9 行位点、51 行汇总。故障提交共享断言已通过。不要推断 e2 实际写尝试次数。

只读核对 R6 脱敏逐例证据及摘要，区分回传、已有证据、源码推断和本轮离线结果。顺带核对 T07 最终 sleeps 序列与回传中单次退避的区别。证据缺失则标为未证实，禁止补跑、读取凭据或上传原始证据。

## 最小修正

1. 核查各 FaultCallback 的安装、触发、清除及 @AfterEach 兜底。T08A 和 T08B 同属一个测试方法，多个引擎使用同一拦截器。核对 T07、T08A 在恢复写入前已显式解除回调。
2. 在 T08B-e1 已完成故障命中、事务内快照、回滚、关闭及关闭后的两项快照核对之后，创建 T08B-e2 之前，执行 `faultInterceptor.setCallback(null);`。仅解除回调，保留写入历史。不得清空拦截器、替换实例、放宽重复触发断言或改变其他用例行为。保留 e2 到期单次提交、独立账本和 7 行汇总、空闲尾轮、e3 重启无重复及 T08A 不受影响的检查。
3. 复用 A03MyBatisFaultInterceptorTest 现有替身和 callbackFailureStillRecordsWriteButCleansContextForNextCall。补足未解除回调时下一次写入会再次触发的反例，对照显式解除后新连接正常写入、旧回调不再命中且历史记录保留的正例。避免重复已有测试或新增测试框架。区分拦截器离线行为验证与 IT 调用位置静态核查。发现范围外问题只记录。

## 验证与停止点

在 backend 使用 JDK 8 离线执行并记录退出码和测试统计。

```bash
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03MyBatisFaultInterceptorTest,A03FlushDriverTest test
```

不得运行 clean、package、全量测试或真实 IT，不启用 a03it.enabled 或管理开关。禁止连接数据库、Kafka、ZooKeeper 或业务服务，禁止 SQL、消息收发、夹具重置、资源清理、服务启停。保留历史现场。负责人同意后续仅补跑完整 T08（A、B 串行），不重跑 T01～T07。真实补测、O2-B、K2 均须另批，本轮不执行。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。

检查 git diff --check、变更范围及敏感信息。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步记录、变更清单、回调生命周期、正反例结果、R6 证据核对及未验证项。禁止暂存、Commit、Push，保留工作区等待复审和单独发布授权。
