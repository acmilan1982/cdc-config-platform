# LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R3

步骤 6 · 第二轮真实 IT 失败后的离线修正

## 接手和范围

在项目 develop 读取 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[大屏进度](../README.md)、[验收基线](../ACCEPTANCE.md)及[第二轮记录对应的提示词](LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R2.md)。历史任务只供追溯，不执行其中命令。记录分支、工作区及同步前后 HEAD。启动指令指定的登记提交须为实时 origin/develop，唯一父提交为 `75c00d780090b8ba78e71662b2a895578525338e`，差异仅本提示词和大屏 README。允许从该父提交安全快进至登记提交，已一致跳过。分叉、漂移或覆盖风险即停。既有 .claude/settings.local.json 不读取、不改动、不暂存。

仅允许修改 backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/ 下 A03TransactionRecoveryIT.java、A03FlushDriver.java、A03FlushDriverTest.java，以及在 docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md 追加 R3 证据。其他文件只读。复用现有测试替身，不扩充通用测试框架。

## 复现和修正

第二轮回传显示 T01 已完成提交链、独立账本、位点及行数断言，在 A03TransactionRecoveryIT 第 328 行因两个先后读取的快照 SID 均为 27 而失败。Oracle 允许已结束会话的 SID 被复用，连接池也能让不同事务先后使用同一会话。不能仅凭 SID 相等推断先后两次读取复用了同一连接。参考 [Oracle 19c V$SESSION 的 SERIAL# 说明](https://docs.oracle.com/en/database/oracle/oracle-database/19/refrn/V-SESSION.html)。

1. 核查 T01～T08、共用驱动和离线测试中所有 SID 比较，按实际连接生命周期分类。优先在离线替身复现旧断言误拒绝相同 SID，记录具体失败路径。不要声称已离线执行真实 IT。
2. 删除 T01 基线与最终快照必须不同 SID 的断言。检查 T02～T08 中先后发生的事务、回滚后或提交后快照、T05 提交后钩子，以及 A03FlushDriver 的 triggerFaultCommit 和 finishSuccessfulCommit 中 pre/tx/post SID 比较、离线 P9 追加事务必须更换 SID 的假设。仅在无法证明会话同时存活的跨时段比较中取消 SID 必须不同的硬条件。不要用快照对象引用不等、固定布尔值或伪造 SID 代替隔离证据。SID 仍须非空并保留诊断记录。
3. 保留同一事务的 CAS、MERGE 与事务内快照 SID 一致性、实际连接身份、事务活动、用户及 Schema、SQL 顺序与影响行数。保留对确实同时持有的独立连接的隔离校验。只读核查 A03IndependentSnapshotVerifier 的独立连接创建、只读事务、身份校验及关闭路径。不得移除 verifyPersisted、独立账本、回滚无残留、提交可见性、位点或五表逐键断言，不得因移除比较而跳过快照调用。不得增加数据库权限或字典查询。若发现范围外的实质阻塞，记录位置和影响，不扩大修改。
4. 使用现有离线替身让不同时间的快照返回相同 SID，覆盖正常提交和故障回滚路径，验证重复 SID 不会掩盖错误的数据、位点或回滚结果。覆盖不同事务复用同一会话的情形。保留并执行同一事务内 SID 被改变、缺失或事务未激活应失败的负例。核查 T01 两次快照同号可以继续至空闲尾轮且无重复提交，明确哪些仅做了静态核查。无需为证明两个不同时刻的 SID 可相同而接入实库。

## 验证与停止点

在 backend 使用 JDK 8 和 Maven 离线编译、定向单测，禁止 clean、package、全量测试与真实 IT。

```bash
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03FlushDriverTest,A03MyBatisFaultInterceptorTest test
```

保留历史证据并区分第二轮回传和 R3 离线结果。按回传，第二轮仅 T01 新发 5 条，offset 5～9，两轮累计 10 条；Oracle 位点 10、五张汇总表共 13 行。T01 尾批空闲检查未执行，T02～T08 跳过。不得将已提交误记为已回滚或验收通过。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。

禁止开启 a03it.enabled 或管理开关，禁止连接数据库、Kafka、ZooKeeper 或业务服务，禁止 SQL、消息收发、重置夹具、复跑、资源操作及服务启停。保留两轮现场与 K1 凭证。执行 git diff --check，核对范围及敏感信息。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、变更清单、各类 SID 断言处理依据、复现和验证结果、命令退出码及未验证项。保留工作区，禁止暂存、Commit、Push，等待复审和单独发布授权。
