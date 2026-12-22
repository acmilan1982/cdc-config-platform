# LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R1

步骤 5 · 远程复审修正（仅离线）

## 接手与授权

在 /agent/cdc-config-platform 的 develop 执行。先记录分支、工作区和同步前 HEAD，核对实时 origin/develop 为启动指令指定的登记提交，唯一父提交为 `96228abf54ed7e11e73a38e4bd8902e4778d28f9`，差异仅本提示词和大屏 README.md。允许从该父提交安全快进至登记提交，已一致就跳过。分叉、远端漂移或覆盖风险即停。保留既有个人修改，不读取、修改或暂存 .claude/settings.local.json。

阅读 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[大屏进度](../README.md)、[初版任务](LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001.md)、[验收要求](../ACCEPTANCE.md#flush-acceptance)和[证据清单](../reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)。继承初版技术断言和隔离要求，历史授权不延续。不要重做初版或启动历史任务。

允许修改 backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/ 内直接相关的 A03 测试、辅助类，按需新增离线单测和测试辅助类，更新上述 EVIDENCE.md。禁止改生产代码、前端、配置、依赖、SQL、基线及其他文档。不得连接真实数据库、Kafka、ZooKeeper 或运行中服务，不执行真实 IT、迁移、消息发送、资源创建或删除、服务启停。不得启用 a03it.enabled 或真实管理开关。仅用替身验证。禁止暂存、提交、推送。

## 三项修正

### 1. 允许空轮和不足一批的读取

检查 A03TransactionRecoveryIT 的 T01～T08 及共享方法，尤其是 processOnceDeferredPoll、processOnceAndVerifyCommittedBatch、triggerFaultBatch 和重放路径。max.poll.records 只规定上限。用有总轮次及超时上限的驱动按实际位置累计，等待数据期间冻结测试时钟。每轮最多一次 poll，空轮不制造进度，不重发消息。超限报告场景、P、Q、目标位置及实际轮次后失败。不能吞掉异常或重试已经触发的提交。

按每次实际返回的记录独立验证解析次数、位置及完整 [P,Q) 账本。未到期时核对数据库 P 和五表不变。到期且有积压增量时，批后、空 poll 或追平无 poll 均可提交一次。无增量不得写入。保留 T01 的 59/60 秒边界和尾条坏消息语义，必要时调整测试读取上限以控制阶段边界。离线覆盖首轮空、短批、连续空至超限、到期空轮和无 poll 尾批，验证缺失、重复或提前提交仍会失败。

### 2. A58、A59 必须先跨批再注入

T02～T04、T07、T08 中对应回滚故障的路径以及 T05 提交后异常路径，复用已有消息，降低测试批量上限。注入前确保同一提交区间至少两次非空 poll，尽量让两批都有有效贡献，记录各批位置并断言未提前写入。采用受控时钟推进至到期，以完整区间核对 CAS 和五表增量。故障回调不得依赖最后一次 poll 非空。保留 T06 和 T08 重启语义。

- A58 分别覆盖 CAS 后、首个 MERGE 后、全部写完提交前。保留同事务命中及写入前缀、独立快照确认回滚、恢复读失败两次期间退避且不 poll 不写、重放仅一次生效的断言。
- A59 先用独立快照确认 Q 和完整增量可见，再模拟调用方收到异常。确认重读 Q 不重复合并，追加可识别消息后只增加一次。
- 用离线替身走实际共用的测试驱动和断言，验证单批误触发、漏批、重复计算能够被识别。不得通过增加真实消息预算、删除断言或调用生产聚合器生成期望值来适配。

### 3. Topic 归属与删除

统一 A03KafkaAdminIT、A03TransactionRecoveryIT、A03KafkaTopicAdmin、A03FixtureProducer 与 A03KafkaTopicOwnership 的凭证解析。支持相同的 a03it.topic.ownership.dir 及默认规则。不同进程的证据目录可不同，必须能显式共享同一受限凭证目录。创建、使用、清理共用显式指定的本轮归属 ID，与各进程日志 ID 分离。禁止从旧凭证反推预期轮次。登记创建确证，核对批准集群、精确名称、本轮 ID 和真实 Topic ID，缺失、冲突、旧轮次或同名重建均拒绝。

检查现有 Kafka 客户端 API。删除请求必须绑定已核对的 Topic ID，逐 ID 核对结果。客户端或服务端不支持时停止并说明，禁止降级为按名删除。模拟跨实例共用、不同目录、过期凭证、错误集群、同名换 ID、核验后换名下对象及不支持按 ID 删除。断言拒绝时无未授权写删，删除请求不会指向替换对象。勿改依赖。

## 验证、回传和停止点

1. 优先以离线回归用例复现并记录修正前后结果。JDK 8 下使用 mvn -o -DskipTests test-compile，随后用 mvn -o -Dtest=显式类名列表 test，仅运行核实不触网的相关单测。不得 clean、package 或运行全量测试。静态核对所有真实 IT 默认关闭。无法离线证明的事项如实列出。
2. 在 EVIDENCE.md 保留初版历史，补充 R1 三项改动、测试命令和结果、实际覆盖与待验证差异。明确 A58/A59 的跨批证据。A61 对照现有 KafkaStatsConsumerEngineTest 的 80/200/205、未提交缓存越界及尾批用例，区分可复用单测与真实场景缺口。其余沿用既有证据，不重跑迁移、消费或页面测试。A03 历史子项仍 BLOCKED，A48～A70 正式验收仍 NOT_RUN。
3. 执行 git diff --check，另查新增文件、敏感信息与变更范围。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步前后 SHA、文件清单、三项正反例、测试数量、未验证项和任何阻塞。保留工作区等待 GPT 复审及单独发布授权。
