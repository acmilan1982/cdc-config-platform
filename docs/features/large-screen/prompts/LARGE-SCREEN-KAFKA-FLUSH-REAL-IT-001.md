# LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001

## 本轮授权与停止点

2026-12-23 项目负责人明确批准 **O2-B 和 K2，首轮最多 31 条合成消息**。仅允许本次开发环境隔离验证，成功、失败、中断或结果未知即止。历史审批状态不延续。本轮依据为本提示词与负责人启动指令，技术范围见[审批材料](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md) §2～4、§6.3 和 [TEST-WRITES.sql](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/TEST-WRITES.sql)（仅核对，不单独执行）。[预检及 K1](LARGE-SCREEN-KAFKA-FLUSH-REAL-PRECHECK-001.md) 已完成。O1-C 复核、O2-A R3 复审、K1 创建和凭证回读均已通过。

- O2-B 仅允许 A03TransactionRecoveryIT 通过 LSA03TR01 自身连接执行夹具精确 DELETE、位点预置 INSERT、事务内 CAS UPDATE 及五表 MERGE、测试注入、回滚与独立连接只读核验。仅 CDC_STATS_KAFKA_OFFSET、CDC_STATS_CUMULATIVE_OVERVIEW、CDC_STATS_DAILY_OVERVIEW、CDC_STATS_HOURLY_OVERVIEW、CDC_STATS_DIM_CUMULATIVE、CDC_STATS_DIM_DAILY。TASK_CODE 仅 LSA03TR01_T01 至 LSA03TR01_T07、LSA03TR01_T08A、LSA03TR01_T08B 九个精确值，位点重置还须匹配 Topic 与分区 0。禁止人工补写或补删。
- K2 仅允许下表 8 个既有专用 Topic 的元数据及边界核验、指定合成消息发送、消费与用例内重读。禁止接触正式消息、CDC 业务表和位点、配置、消费组、提交 Kafka 位点、自动建 Topic。禁止 DDL、授权、资源创建或清理、ACL、ZooKeeper、生产环境、服务启停和进程强杀。不得重做 K1 或执行 O3/K3。

| 用例 | 精确 Topic 名 | 首轮数量 | 关键验证 |
|---|---|---:|---|
| T01 | cdc.a03tr01.t01 | 5 | 59 秒累计 4 条未写，到期覆盖尾条或先提交前缀再仅推进坏消息位点 |
| T02 | cdc.a03tr01.t02 | 3 | CAS 后回滚 |
| T03 | cdc.a03tr01.t03 | 3 | 首次 MERGE 后回滚 |
| T04 | cdc.a03tr01.t04 | 3 | 全部写完、提交前回滚 |
| T05 | cdc.a03tr01.t05 | 4 | 3+1，提交成功后调用方见异常，重读 Q 不重计 |
| T06 | cdc.a03tr01.t06 | 4 | 3+1，正常关闭及新引擎续读 |
| T07 | cdc.a03tr01.t07 | 3 | 恢复读失败两次，退避期间无 poll、无写，恢复后重放只生效一次 |
| T08 | cdc.a03tr01.t08 | 6 | A、B 各 3 条，两个任务码共用该 Topic 的连续不重叠区间，验证回滚、重试及重启 |

## 启动前一次性核对

1. 在 /agent/cdc-config-platform 的 develop 读取 CLAUDE.md、[大屏进度](../README.md)及本任务引用材料。核对工作区、本地 HEAD 与实时 origin/develop。允许从 `982f5ffc03258fe2163076d97b785441dead04eb` 安全快进到启动指令指定的登记提交，已一致跳过。登记提交须为远端头，唯一父提交为上述 SHA，差异仅本提示词和大屏 README。分叉、漂移或覆盖风险即停。不读取、不修改、不复制、不暂存 .claude/settings.local.json。不改仓库或外部业务配置，不提交推送。
2. umask 077，在仓库外新建独占 0700 工作目录及独立 SRC、EV 目录，文件 0600。用 git archive HEAD 导出干净源码至 SRC，JDK 8 执行 timeout 300s mvn -o -f "$SRC/backend/pom.xml" -DskipTests test-compile。保留 K1 原证据，不复用其输出目录。核对本轮无并发、无先前 IT 执行或中断迹象，记录首次启动标记防止二次投递。
3. **输出保护先于外部配置加载**。上轮 Maven 调试输出出现配置内容。仅在隔离测试 JVM 使用仓库外受限的日志配置关闭 Spring YAML、Kafka、JDBC 等调试和配置输出，必要时关闭测试 JVM 根日志，保留断言及测试自身脱敏证据。预先验证日志配置生效，禁用 shell 跟踪和 Maven 调试，不在参数、终端、日志、Surefire 报告或回传中暴露口令、JAAS、配置全文、消息正文。仅输出白名单摘要并保留真实退出码，无法保证则先停止。
4. DB_CFG 为仓库外受限 0600 属性文件绝对路径。仅用已有授权凭据，缺失不得猜测、重置、提权或改用 CDC。核对 a03it.db.url 为 jdbc:oracle:thin:@//192.168.174.65:1521/prod.enmotech.com，a03it.db.username 为 LSA03TR01，a03it.db.password 仅由安全文件提供。用该账号新连接只读核对实际库、服务、会话用户和当前 Schema、六表归属及空表状态，与 K1 证据一致。禁止执行 SETUP、迁移、清表或恢复脚本。
5. 复用 K1 归属参数，禁止新建、补造或覆盖旧凭证。以下为 Linux 本机路径，IT 内部时间戳不替代归属轮次。

```bash
K1_ROOT=/root/cdc-handoff/LARGE-SCREEN-KAFKA-FLUSH-REAL-PRECHECK-001-20261223_133130
OWN="$K1_ROOT/OWN"
RUN_ID=K1_20261223_133130_c59a
KAFKA_CFG=/agent/cdc-config-platform-config/application.yml
```

6. 只读核对 K1_ROOT/EV、OWN 八份归属记录和在线元数据。仅开发 Kafka 10.19.16.111:9092，Cluster ID 为 SlUPye50Q9i7z5QndLMe9A，单 Broker。可用隔离的只读 AdminClient 探针按精确名单 describe 和 listOffsets 查询 earliest/latest，不运行创建或删除入口，不读正文。逐个核对名称、集群、轮次、Topic ID 与 K1 记录一致且互异非零，单分区 0、副本 1、无自定义配置，首轮八个分区起止位点均为 0。存在旧数据、截断、替换、缺失、证据不符或无法确认则停止，禁止重置。真实结果按实际发送回执计算 P、Q。核对消费侧无 group.id、enable.auto.commit=false、auto.offset.reset=none、allow.auto.create.topics=false。

## 仅执行一次

确认以上全部通过。仅命令级启用下列测试，禁止并行、失败自动复跑、整套测试或管理类。LOG_CFG 为已核验生效的隔离 Logback 配置绝对路径。执行时采用上文输出保护，禁止直接透传原始输出。

```bash
timeout 300s mvn -o -f "$SRC/backend/pom.xml" \
  -Dtest=A03TransactionRecoveryIT -Da03it.enabled=true \
  -Da03it.db.config="$DB_CFG" -Da03it.kafka.config="$KAFKA_CFG" \
  -Da03it.evidence.dir="$EV" -Da03it.topic.ownership.dir="$OWN" \
  -Da03it.topic.ownership.runId="$RUN_ID" \
  -Dlogback.configurationFile="$LOG_CFG" \
  -Djunit.jupiter.execution.parallel.enabled=false -Dsurefire.rerunFailingTestsCount=0 test
```

每例沿用 30 秒超时，IT 总计不超过 240 秒，Maven 上限 300 秒。仅允许代码内设计好的故障注入、恢复读和消费重放。失败、超时、中断、断言异常或结果未知，保留首错并停止后续操作，不自动补发、重置、重跑或清理。只允许在身份与归属仍可信时只读核对实际影响。记录已执行及未执行用例、分 Topic 已确认数量与 offset、未知发送、Oracle 位点及五表现状、是否需要夹具重置和建议追加数量，等待另批。

## 结果与证据

保留脱敏证据及原 K1 凭证。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步前后 SHA、编译及 IT 退出码、实跑/失败/错误/跳过数量、各用例结论和证据位置。分 Topic 报告发送回执数量、偏移区间和末端；按九个任务码列出 Oracle 初末位点、五表行数及独立账本对照、注入命中与事务内外快照、退避和防重复结果。完整成功要求 8 项实跑、失败/错误/跳过均 0，回执合计 31，无额外投递；按审批 §2 核对 9 行位点及 58 行汇总。不得仅凭 BUILD SUCCESS 判定。分别报告 Oracle 和 Kafka 实际读写状态，部分成功如实标注。区分正常关闭与强杀，不自动标记 A03 或 A48～A70 正式验收通过。保持现场等待复审。
