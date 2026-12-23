# LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R8

## 本轮授权

2026-12-23 负责人批准一次开发环境 T08 专项补测。仅执行下文指定的一个 JUnit 方法，T08A、T08B 严格串行。O2-B 只允许隔离六表中这两个任务码的内置夹具重置及事务写入。K2 只允许向 `cdc.a03tr01.t08` 分区 0 新增最多 6 条合成消息并按用例消费。T01～T07 保留 R6 通过结果，只读核对，不重跑、不重置。授权随本次结束而终止。

## 接手及隔离

1. 在 develop 阅读 CLAUDE.md、[大屏进度](../README.md)、[审批材料](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md) §2～4、§6.3、[首轮隔离参数](LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001.md)、[R6](LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R6.md) 和 [R7 证据](../reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)。历史命令和写入授权不沿用。R6 在 T08B-e2 触发旧回调失败，R7 在创建新引擎前解除回调，已通过源码复审。
2. 核对分支、工作区、同步前后 HEAD、实时 origin/develop。只允许从 `f1e412e7130b326b37ed80c995d565077910039b` 安全快进至启动指令指定的登记提交，已一致跳过。登记提交须为实时远端，唯一父提交为上述 SHA，差异仅本提示词和大屏 README。漂移、分叉、覆盖风险即停。既有 .claude/settings.local.json 不读取、不复制、不改动、不暂存。禁止修改仓库文件、配置、提交或推送。
3. 复用首轮受限配置路径、K1 原始 RUN_ID、OWN 和身份校验方法。保留历史现场。仓库外以 umask 077 新建独占的 R8 工作区、SRC 和 EV，目录 0700、文件 0600。用 git archive 导出登记提交，确认 T08 方法唯一且 e1 关闭及两项快照核对后、e2 创建前已解除故障回调。用 JDK 8、Maven 离线 test-compile。先验证隔离 JVM 根日志 OFF 再加载外部配置。禁止 shell 跟踪、调试及原始输出透传。凭据、完整配置、消息体、原始日志不得回传或入库。

## 写入前只读核对

核实原批准隔离账号、Schema 和六表，逐一校验批准集群、单 Broker、8 个精确 Topic 名及 K1 归属 ID、单分区 0、单副本、无自定义覆盖。仅查询 Kafka 元数据和边界，禁止取消息正文探测。以 R6 脱敏证据及下表核对，分区起点均为 0。位点逐一核对任务码、Topic、分区和 NEXT_OFFSET；汇总按任务码合计五表。

| 任务 | 补测前 Kafka 末端 | Oracle 位点 | 汇总行数 |
|---|---:|---:|---:|
| T01 | 20 | 20 | 13 |
| T02 | 6 | 3 | 0 |
| T03、T04 | 各 3 | 各 0 | 各 0 |
| T05、T06 | 各 4 | 各 4 | 各 12 |
| T07 | 3 | 3 | 7 |
| T08A | 共享 6 | 3 | 7 |
| T08B | 共享 6 | 3 | 0 |

起点为 49 条历史消息、9 行位点、51 行汇总，无其他任务。保存重置前六表独立只读快照，T01～T07 按主键排序，全列无损保留 NULL 和时间精度，仅存受限目录。任何漂移、归属不明、并发、编译失败、日志保护失败、R8 已启动或无法确认方法选择时，投递前停止。

## 单方法执行一次

预检通过后，在仓库外固定受限证据父目录按 R8 完整任务编号原子独占创建固定启动标记。已有标记即停，不得更换路径复跑。仅使用下列命令，变量含义沿用首轮，SRC、EV 指向本轮新目录，LOG_CFG 指向已验证的隔离日志配置。按上述保护捕获输出与真实退出码。保留方法 30 秒、IT 总计 240 秒及 Maven 300 秒上限。禁止退回整类执行、并行、补投或重试。

```bash
timeout 300s mvn -o -f "$SRC/backend/pom.xml" \
  '-Dtest=A03TransactionRecoveryIT#t08SerialT08ARollbackRetryRestartThenT08BNewEngineResume' -Dsurefire.failIfNoSpecifiedTests=true -Da03it.enabled=true \
  -Da03it.db.config="$DB_CFG" -Da03it.kafka.config="$KAFKA_CFG" \
  -Da03it.evidence.dir="$EV" -Da03it.topic.ownership.dir="$OWN" \
  -Da03it.topic.ownership.runId="$RUN_ID" \
  -Dlogback.configurationFile="$LOG_CFG" \
  -Djunit.jupiter.execution.parallel.enabled=false -Dsurefire.rerunFailingTestsCount=0 test
```

- 按已审方法逐段投递并用真实回执确定区间，由 resetAndPreseed 按精确任务码重置，禁止手工预清理。T08A 重置原 7 行汇总和 1 行位点，T08B 原有 1 行位点、无汇总。只允许内置精确 DELETE、位点 INSERT、CAS UPDATE、五表 MERGE 和规定的故障注入、恢复与独立快照。
- T08A 新增 3 条，预期 [6,9)。验证写入前缀 2/8 后回滚至 6、零汇总，再重放提交至 9、7 行汇总，重启到末端无重复。A 完成后才进入 B。
- T08B 新增 3 条，预期 [9,12)，起点等于 A 终点。验证 e1 在 8/8 写入后事务内可见 7 行，回滚至 9、零汇总。确认 e2 重读并到期成功提交一次至 12、7 行汇总，空闲尾轮及 e3 重启无额外写入或提交。B 全程不得改变 A 的结果。
- 禁止操作业务对象、DDL、建删资源、ACL、消费组、Kafka 位点提交、ZooKeeper、服务启停或清理。遇意外失败、超时、中断或结果未知立即停止，保留首错和现场，不得再执行或重置。仅在身份及归属可信时只读核对影响。

## 复核及回传

核对 Surefire 仅运行上述 T08 方法，1 项通过、0 失败、0 错误、0 跳过。核对 6 条回执、未知发送 0、T08 末端 12、累计 55 条，其他 Topic 边界不变。独立只读核对两任务账本、位点 9 和 12、各 7 行汇总，全套 9 行位点和 58 行汇总。T01～T07 六表快照逐键逐值差异必须为 0。任一未满足不得宣告通过。

按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步记录、编译和 IT 退出码、实际方法名、各阶段结果、故障及恢复证据、实际新增与未知发送、前后位点和汇总、差异统计、未验证项及脱敏证据位置。分列 R6 七例和 R8 一例，保留 R6 失败历史。正常关闭不代替强杀。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN，保留现场等待复审。
