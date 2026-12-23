# LARGE-SCREEN-KAFKA-FLUSH-REAL-PRECHECK-001

## 本轮授权

2026-12-23 项目负责人明确授权本次开发环境只读预检及 K1 创建八个专用空 Topic。仅本任务本轮有效，完成、失败、中断或撤销即停止，禁止重发创建命令。O2-A 已在 `2ffec667980b89942b3416d9543938af3a0c5bbf` 完成并通过远程复审。以本轮授权和启动指令为准，[历史审批材料](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md)用于核对 §1、§5、§6 的资源、参数及隔离要求，历史授权不延续。

**唯一外部写入为 K1。** Oracle 仅限只读核对，禁止 DDL、DML、授权、迁移、清理及重建。禁止 O2-B、K2、O3、K3、A03TransactionRecoveryIT、收发消息、消费组或位点操作、删除或修改 Topic、修改 ACL、ZooKeeper、生产环境、服务启停及业务接口调用。禁止修改源码、配置、文档、暂存、提交或推送。

## 1. 接手与隔离

在 /agent/cdc-config-platform 的 develop 读取 CLAUDE.md、[大屏进度](../README.md)和上述审批材料。核对分支、工作区、本地和实时远端。允许从上述父提交安全快进至启动指令指定的登记提交，已一致跳过。登记提交须为实时 origin/develop，唯一父提交及仅含本提示词和大屏 README 的差异必须相符。分叉、漂移、覆盖风险即停。保护 .claude/settings.local.json，禁止读取、修改、暂存或复制。

使用 umask 077，在仓库外建立本轮独占的 0700 受限目录，文件 0600。记录唯一 RUN_ID（如 K1_日期时间_随机后缀，仅字母数字及下划线），新建空的 OWN 归属目录、EV 证据目录和 SRC 隔离源码目录，均用绝对路径。用 git archive HEAD 导出已提交源码至 SRC，不复制工作区。保留本轮 RUN_ID、OWN 及证据供后续单独授权的测试与清理核对，不覆盖旧记录。已有本轮执行或部分创建迹象时先停并回报。JDK 8、Maven 离线隔离编译，检查返回码和 BUILD SUCCESS。

```bash
timeout 300s mvn -o -f "$SRC/backend/pom.xml" -DskipTests test-compile
```

## 2. Oracle 只读预检

先查找已有 O1 建后复核证据，区分首次 ORA-20015 与其后只读复核结果，记录可核实来源，缺失则注明。无需重做已经完成的历史任务。仅使用项目既有安全连接方式，以开发库 CDC 新会话只读核实 192.168.174.65:1521/prod.enmotech.com、DB_NAME=PROD、账号和当前 Schema。不得在命令、输出或证据中暴露凭据。

对照 [SETUP.sql](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/SETUP.sql) 现行管理员段 C 检查隔离用户 LSA03TR01、创建时间、状态、权限与隔离、六张表结构、主键、索引、触发器及六表均为空。核对历史创建记录，无矛盾才可继续。若需运行段 C，必须只在仓库外提取从唯一的“管理员段 C（STEP 3/4）：必须重新”标题至文件末尾，先审阅确认纯只读，以独立 SQL*Plus 会话定义 expected_admin_user=CDC，保留错误退出和全部断言，核实退出码、明细、无 ORA-/PLS-/SP2- 及未解析变量。禁止调用完整脚本或段 A/B。当前检查必须有完整只读证据，身份、隔离、结构、空表或权限异常立即停止，不修库、不创建 Topic。

## 3. Kafka 只读预检与 K1

批准目标仅开发 Kafka 10.19.16.111:9092，SASL_PLAINTEXT/PLAIN，Cluster ID 精确为 `SlUPye50Q9i7z5QndLMe9A`，单 Broker。仅通过已审 A03KafkaAdminIT 和既有外部配置。禁止输出或复制配置、JAAS、凭据、原始日志及无关 Topic 清单。仅核对元数据，不读写正式 Topic cdc.sync.server.logs.v1 的消息。记录可确认的 Broker 版本与默认配置，未知项如实注明，不修改。

精确白名单如下。每个只允许 1 个分区（0）、副本因子 1、无自定义配置覆盖。禁止通配、改名或接管。

```text
cdc.a03tr01.t01
cdc.a03tr01.t02
cdc.a03tr01.t03
cdc.a03tr01.t04
cdc.a03tr01.t05
cdc.a03tr01.t06
cdc.a03tr01.t07
cdc.a03tr01.t08
```

核对源码白名单、目标及参数。以下为 Bash 单次命令模板。每次分别显式设置 CMD 和独立空的 PHASE_DIR（EV 下 0700），共用同一 RUN_ID、OWN 和 SRC。只允许 describe、create；禁止循环、自动重试或并行。确保无 Maven 自动重跑失败用例的设置。只在该次 Maven 命令传入开关。

```bash
timeout 60s mvn -o -f "$SRC/backend/pom.xml" -Dtest=A03KafkaAdminIT \
  -Da03it.enabled=true -Da03it.adminCommand="$CMD" \
  -Da03it.kafka.config=/agent/cdc-config-platform-config/application.yml \
  -Da03it.evidence.dir="$PHASE_DIR" -Da03it.topic.ownership.dir="$OWN" \
  -Da03it.topic.ownership.runId="$RUN_ID" test
```

1. CMD=describe。人工核对输出中八个名称全部不存在、无同名凭证、集群及 Broker 正确。单凭构建成功不够，任何一个已存在或无法确定均停止。
2. 以上全部通过后 CMD=create **仅调用一次**。由管理类逐个创建，核对响应 ID、查询 ID、结构和归属凭证回读。任一异常、超时、ID 不可用、未知结果、部分成功或权限不足立即停止。保留已确认、未确权、未尝试和未知对象清单。不得补建、重跑、删除、改配置或提权。
3. 创建全部成功后 CMD=describe 只读复核，逐个比对 8 个互异且非零的 ID、分区、副本、配置与本轮凭证。每次命令均须退出码 0、BUILD SUCCESS、指定测试实际执行 1 项且无失败、错误或跳过，并有对应脱敏证据。仅证明元数据、归属及本轮未投递，不以 describe 宣称已读取消息或验证消费。

## 4. 回传并停止

按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步前后 SHA、工作区、Oracle 只读结果和六表计数、各阶段结果、8 个名称及 ID/状态、首错和未知项、RUN_ID、OWN、EV 绝对路径。分别报告 database_write_status=NOT_REQUESTED、zookeeper_write_status=NOT_REQUESTED 和 Kafka 实际创建情况。不得上传凭据或证据原件。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。保留资源与证据，等待 GPT 复审，禁止自动进入事务测试。
