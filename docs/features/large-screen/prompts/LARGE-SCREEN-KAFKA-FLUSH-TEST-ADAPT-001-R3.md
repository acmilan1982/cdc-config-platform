# LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R3

步骤 5 · 仅修正 R2 复审遗留的两个测试问题

## 接手

在 /agent/cdc-config-platform 的 develop 核对工作区、分支、远端和同步前后 HEAD。启动指令中的登记提交须为 origin/develop 实时头，唯一父提交为 `0f3fc1d51ef027bbf104df72ebfa656bd0d78edf`，差异仅本提示词与大屏 README.md。允许从该父提交安全快进至登记提交，已一致则跳过。若分叉、远端漂移或有覆盖风险则停止回报。保留个人改动，不读取、修改或暂存 .claude/settings.local.json。

阅读 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[大屏进度](../README.md)、[R2](LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R2.md)和[证据清单](../reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)。本任务仅限测试适配，不执行历史 A03 任务，不继承任何真实环境授权。

## 修改范围

仅允许修改 backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/ 下的 A03TransactionRecoveryIT.java、A03FlushDriverTest.java、A03KafkaTopicAdmin.java、A03KafkaTopicOwnershipTest.java，以及在 docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md 追加 R3 证据。复用现有驱动和替身，不增加框架、消息或资源预算。其他文件不改。

1. **T01 末条连续空轮**。保留 0、59、60 秒断言及一次提交完整区间的路径。若到期空轮先提交前四条，继续沿用原计时规则推进一个间隔，在 T01-remaining-batch 复用 T05 的 commitToTarget，目标为原始 P+5，使用既有轮次与时间上限。该阶段起点满足已提交位点与内存位点同为原始 P+4。允许多次空轮，期间不重复写入或重置计时。只允许一个剩余提交计划，末条无效消息仅 CAS 推进一位，五表不再增长。保留最终位点、连续提交链、解析数、独立快照与空闲不重复提交断言。离线用例模拟前缀提交后再连续至少两次空 poll 才返回末条；持续为空达到上限须明确失败，禁止无限重试。
2. **Topic 逐个创建，核验失败即停**。保留全量创建前检查。对当前名称依次确认创建结果、响应 ID、查询所得 ID 和预期结构、批准集群、当前轮次凭证登记和回读，全部成功才能发出下一次创建请求。异常、超时、中断、ID 缺失或无效、不支持、同名替换、凭证失败均停止后续创建，保留首错、已确认对象与未确权或结果未知对象记录，其余标为 NOT_ATTEMPTED。未确权对象不得被视为可用，不写消息、不自动删除、不回退按名删除、不覆盖旧凭证。保留成功路径与既有按 ID 删除保护。更新旧测试中预期全部创建的错误断言，用模拟管理端验证首个失败只调用一次创建、中途失败不再创建后续对象、先前有效凭证保留、未确权对象不可使用、全成功时白名单完整。按实际请求序列断言。

## 离线验证与停止点

优先用针对性用例复现修正前行为。在 backend 使用 JDK 8 执行 mvn -o -DskipTests test-compile 和 mvn -o -Dtest=A03FlushDriverTest,A03KafkaTopicOwnershipTest test。真实 IT 仅静态检查，禁止启用 a03it.enabled 或真实管理开关。禁止 clean、package、全量测试、数据库及 Kafka、ZooKeeper 连接、SQL、业务服务访问、真实资源操作、服务启停。

保留历史证据，追加两项前后对照、命令、结果及未实测范围。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。执行 git diff --check，核对文件范围及敏感信息。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步记录、文件清单、测试数量、空轮和创建调用顺序证据。保留工作区等待复审及单独发布授权，禁止暂存、Commit、Push。
