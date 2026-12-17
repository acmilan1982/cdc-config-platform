# LARGE-SCREEN-KAFKA-SASL-003-R1 · 第一阶段只读预检报告

日期：2026-12-17（上海时间 +0800）。本轮仅完成第一阶段只读预检与写入审批材料准备，**未进入第二阶段**。未启动前后端或真实消费者，未写数据库/Kafka/ZooKeeper，未执行 Git 暂存、提交、推送，未操作 sync-server，未修改产品代码或任何原 003 材料。

## 1. Git 与版本现场

- 分支：`develop`。
- 任务开始前 HEAD：`4c4c28f58254f7872cd86c195a0a217def6b19b5`。
- 经明确授权执行 `git fetch origin develop`，确认仅落后指定三份文档提交 `4a35dffced56d89d78d05b50b7c9fb86719404ae` 且无覆盖风险，执行 `git merge --ff-only` 快进。
- 当前 HEAD 与 `origin/develop`：`4a35dffced56d89d78d05b50b7c9fb86719404ae`，ahead/behind = 0/0，暂存区为空。
- 既有未提交内容保持原样：`M .claude/settings.local.json`；未跟踪原报告目录 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/`（45 个文件，未改动）。本任务仅新增 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/`。
- 产品代码核对：当前 HEAD 相对基线 `223c058` 未改变 Kafka 统计消费/写入代码；`73be6cc`（R5）仅修改大屏查询展示相关两处（`LargeScreenMapper.java`、`LargeScreenServiceImpl.java`）。

## 2. 交接包与原报告完整性

- 交接目录：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-HANDOFF-20261216-142034/` 只读核对，未修改。
- `HANDOFF.md`、`pending-tasks.md`、`VERIFY.txt` 已读取；`SHA256SUMS` 校验 98/98 OK。
- `sasl003-report/` 与本地原 003 报告目录逐文件对比：两侧均为 45 个文件，文件清单一致，逐字节 SHA256 无差异（差异文件列表为空），目录树校验值 `c70536e9e7eba985e84e9b47900237a8817ab907a913dce89e06170b3b9d1f3d`。
- 原 003 `REPORT.md`、`APPROVAL.md`、`WRITE-SQL.sql` 及 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/` 原始观测均未修改。
- 本轮原始快照、探针、脚本与日志另存仓库外目录 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R1-20261217-131019/`（目录 0700、文件 0600），共 32 个文件，已生成并验证 `SHA256SUMS.txt`。
- 凭据与输出卫生：外置配置 `/agent/cdc-config-platform-config/application.yml`（0600，169 字节）未复制、未回显、未提交。一次探针输出重定向文件发现包含 Spring/ConsumerConfig 调试信息后已立即删除并全目录复扫，未发现凭据/完整 JAAS/原始业务消息残留；后续探针标准输出丢弃、标准错误仅保留脱敏绑定日志。报告、文档与终端均未写入凭据、完整 JAAS 或原始业务消息。

## 3. 主机、服务与并发排查

- 主机时间与运行环境：2026-12-17 13:11～13:12 +0800；主机因关机后重新启动约 13 分钟（13:12:06 uptime 13 min），负载低，内存可用约 5.8 GB，根分区 37G/已用 22G/可用 16G（60%）。
- 自动拉起服务：未发现 java/node/npm/vite/sync-server/kafka/zookeeper 相关进程；8080、8081、5173、5174、5201 均无监听；仅见系统 sshd/cupsd/mihomo/openclaw-gateway 监听。
- 本机无既有消费者或统计写入者；无重复进程、无端口冲突。
- Oracle `V$SESSION WHERE USERNAME='CDC'`：4 个来自 `WORKGROUP\SNOOPY-OMEN-4` 的 `plsqldev.exe` 会话（均 INACTIVE，登录时间 09:15:11、09:15:27、10:20:49、10:29:06）及 1 个本任务 `sqlplus@Red-Hat-01` ACTIVE 会话；未见 JDBC/应用消费者会话。快照后复查（13:12:26）一致。
- **审批前提（未能排除）**：无法确认本机以外是否另有部署/服务共用 `LARGE_SCREEN_KAFKA_STATS` / `cdc.sync.server.logs.v1` 消费或写入；`CDC_STATS_TASK_CONFIG` 中另存在 `LARGE_SCREEN_STATS`（ENABLED=1、BATCH_SIZE=100000）行，其是否有外部写入者同样无法从本机确认。需负责人确认无并发部署/写入者后再进入第二阶段。

## 4. 时钟与 Oracle 身份

- 主机时钟与数据库时钟存在约 +60 秒偏移：主机 13:11:11 时 `DB_TIME=2026-12-17 13:12:11`（快照事务开始/结束均为 13:12:11）；快照后复查 `DB_TIME=2026-12-17 13:12:26`。后续对账须标注同一窗口与时钟偏移。
- Oracle 只读一致事务（`SET TRANSACTION READ ONLY`）身份：DB `prod`，实例 `prod`，服务 `prod.enmotech.com`，主机 `snoopy-linux`，用户/Schema `CDC`，`DBTIMEZONE=+00:00`，`SESSIONTIMEZONE=+08:00`，上海日期 `2026-12-17`。
- 目标为已核实的开发库 `192.168.174.65:1521/prod.enmotech.com`，未切换数据库/用户/Schema。

## 5. Oracle 配置、位点与五表完整行级快照（只读）

完整行级快照 CSV 与汇总保存在外置目录，校验清单见 `SHA256SUMS.txt`；仓库内仅保留精简汇总。

- 任务配置：`CDC_STATS_TASK_CONFIG` 中 `LARGE_SCREEN_KAFKA_STATS` 1 行，`ENABLED=1`、`BATCH_SIZE=1000`（`STARTUP_DELAY_MINUTES=0`、`SCHEDULE_INTERVAL_MINUTES=60`、`SAFETY_DELAY_MINUTES=1`、`MAX_BATCHES_PER_RUN=10`、`MAX_RUN_DURATION_SECONDS=180`、`UPDATE_TIME=2026-12-09 16:31:49`）。
- Server/Topic：`CDC_SERVER` 共 1 行且 `SERVER_ID=Server001`；`CDC_SERVER_CONFIG` 中 `Server001` 的 `server-log-topic-name` 1 行，唯一值 `cdc.sync.server.logs.v1`。
- 位点：`CDC_STATS_KAFKA_OFFSET` 全表 1 行；键 `LARGE_SCREEN_KAFKA_STATS / cdc.sync.server.logs.v1 / PARTITION_ID=0` 唯一；`NEXT_OFFSET=91,334,104`；`CREATE_TIME=2026-12-09 16:32:01`，`UPDATE_TIME=2026-12-16 13:10:05`。与停机记录 `P=91,334,104` 一致，无意外变化；位点未缺失/重复，且位于 Kafka `beginning` 与 `end` 之间。
- 累计概览：1 行，成功 91,263,704 / 错误 70,400 / 总量 91,334,104，`UPDATE_TIME=2026-12-16 13:10:05`，与停机记录一致。
- 每日概览：8 行，合计成功 91,263,704 / 错误 70,400 / 总量 91,334,104；历史日期行保留。
  - 昨日 `2026-12-16`：成功 26,192,075 / 错误 0 / 总量 26,192,075（`CREATE_TIME=2026-12-16 09:56:20`，`UPDATE_TIME=2026-12-16 13:10:05`）。
  - 今日 `2026-12-17`：当前快照无行（**不预设后续一定为零**）。
- 小时概览：30 行，合计总量 91,334,104；昨日 5 行合计 26,192,075（09 时 1,700,097；10 时 3,943,782；11 时 12,027,817；12 时 4,908,731；13 时 3,611,648）；今日当前无行。
- 维度累计：3 行，合计成功 182,527,408 / 错误 140,800 / 总量 182,668,208（SOURCE 与 TARGET 分列，非业务总量）：
  - `SOURCE_DATA_SOURCE / 112-source-19c`：91,263,704 / 70,400 / 91,334,104
  - `TARGET_DB / 112-target-19c`：292,864 / 70,400 / 363,264
  - `TARGET_DB / company-target-doris-v4`：90,970,840 / 0 / 90,970,840
- 维度每日：18 行，合计与维度累计一致；昨日 2 行合计 52,384,150 / 0 / 52,384,150；今日当前无行。
- 一致性结论：五表与位点写前基线自洽，昨日数据完整保留，今日当前为空；行级快照已落外置目录并封存校验值。

## 6. Kafka 只读边界复核

- 方式：使用正式配置类 `KafkaConnectionProperties` / `KafkaClientPropertiesBuilder` 与受限外置配置，仅执行 SASL 认证、分区查询与 beginning/end 查询；不设置消费组、`enable.auto.commit=false`、`auto.offset.reset=none`、`allow.auto.create.topics=false`；未启动 Spring 应用/消费者监听器/页面；未 poll、subscribe、commit 或创建 Topic；探针结束关闭 Consumer 与上下文。
- 配置来源存在（`CONFIG_SOURCE_FOUND=true`），`SECURITY_PROTOCOL=SASL_PLAINTEXT`、`SASL_MECHANISM=PLAIN`（凭据仅检查存在性，未输出）；bootstrap `10.19.16.111:9092`（按既有配置）。
- 三次采样均为 `KAFKA_AUTH_AND_METADATA_STATUS=SUCCESS`、`TOPIC=cdc.sync.server.logs.v1`、`PARTITIONS=[0]`、`BEGINNING_OFFSET=3,267,597`、`END_OFFSET=119,369,278`、`CONSUMER_CLOSED=true`、`CONTEXT_CLOSED=true`、`PROBE_STATUS=SUCCESS`：
  - 采样 1：13:11:25.964～13:11:26.872（主机前后 13:11:25/26）
  - 采样 2：13:11:39.586～13:11:40.353（主机前后 13:11:38/40）
  - 采样 3：13:11:46.786～13:11:47.492（主机前后 13:11:46/47）
- 与停机记录对比：Oracle 位点 `P=91,334,104` 与停机记录一致；Kafka `end` 从 91,334,104 增至 119,369,278，增加 28,035,174；约 22 秒采样窗口内 `end` 未再变化，`beginning` 保持 3,267,597。
- 实时积压：`end - P = 119,369,278 - 91,334,104 = 28,035,174` 个位点距离（以 1,000 条/批估算约 28,036 个满批次；实际批次与消息数须第二阶段按偏移/解析实证）。
- 保留期提示：当前 `beginning=3,267,597` 远低于 `P=91,334,104`（`P - beginning = 88,066,507`），本次采样未观测到保留期逼近 `P`；因服务器关机与采样窗口有限，仍应在进入第二阶段前复查 `beginning`，若发现 `beginning` 逼近/超过 `P` 立即停止并提示负责人。
- 结论边界：`P < end` 仅证明存在位点距离，**元数据不能证明这批消息覆盖多个小时或多个自然日**；真实时间分布、跨小时/跨日归属与追平后增量须在第二阶段以实际 Fetch/解析/Oracle 变更验证。本轮未观测到任何积压消费或位点推进。

## 7. 生产代码与写入 SQL 核对

- 当前 HEAD 的生产 Mapper 与事务代码已复核，和原 003 审批材料一致：`KafkaStatsBatchService.commitBatch` 为 `@Transactional(rollbackFor = Exception.class)`，顺序为 `SELECT SYSDATE FROM DUAL` → `KafkaOffsetMapper.casAdvance`（CAS UPDATE，影响行数必须 = 1，否则 `KafkaOffsetConflictException` 回滚）→ 若有增量则 `KafkaStatsResultWriter.mergeAll` 按累计、每日、小时、维度累计、维度每日（TreeSet 键序）执行五表 MERGE。
- 启动副作用仅有 `KafkaStatsConsumerStartup` 监听 `ApplicationReadyEvent`；`open()` 使用库内已有位点，`start < beginning` 走空增量推进（缺口分支，**不作为验收授权**）、`start > end` 为 OUT_OF_RANGE、`start == end` 为 WAITING_END；坏消息跳过但位点前进；`insertIfAbsent` 仅在无位点行时触发（**本轮及第二阶段均禁止**）。
- 已在 R1 目录生成 `APPROVAL.md` 与 `WRITE-SQL.sql`（完整可审阅 SQL、目标库/Schema、绑定参数、触发条件、预计影响范围、风险与恢复方案）。`WRITE-SQL.sql` **仅审阅，未执行**。
- 写入授权申请范围仅含：五张统计表增量 MERGE（含新键 INSERT）与 `CDC_STATS_KAFKA_OFFSET` 唯一现有行的 CAS UPDATE。明确禁止：无位点初始化 INSERT、缺口自动跳过、手工 DML/DDL、40/41/43 脚本、其他任务/表写入、位点回拨、清库。已提交批次不会随停机撤销；恢复须另批五表+位点一致方案。

## 8. 第二阶段计划（未执行，待批准）

- 启动方案与停止/恢复方案见 `APPROVAL.md` §3.3～§3.4：批准后复查基线/位点/配置/JAR/端口，采样 E0/P0，启动唯一 8080 后端与 5173 前端（不启 5201），分段取证并核对 A41～A43；按批准期限与目测保留范围停止。
- 待负责人明确：写入审批、无并发部署/写入者确认、第二阶段**上海时间截止点**、**追平后等待新增的观测范围/时长**、**人工目测保留范围/截止时间**及第二阶段授权。
- 未执行项：第二阶段全部内容；A41～A43 验收结论本轮均未产生（不提前宣告任何通过）。原 003 历史 A03 BLOCKED 状态保持不变。

## 9. 精简证据索引

- 仓库内：`evidence/phase1_kafka_boundary.txt`、`evidence/phase1_oracle_snapshot_summary.txt`、`evidence/phase1_external_snapshot_checksums.txt`、`evidence/phase1_integrity.txt`。
- 仓库外原始材料：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R1-20261217-131019/`（`snapshot_full.sql`、`snapshot_meta.txt`、五表 CSV、`kafka_offset.csv`、`task_config.csv`、`server_config.csv`、`kafka_probe*.txt`、`post_probe_check.*`、`host_state_snapshot.txt`、`handoff_verify.txt`、`probe/`、`SHA256SUMS.txt` 等）。

```text
PHASE1_RESULT
task_code=LARGE-SCREEN-KAFKA-SASL-003-R1
phase=PHASE1_READONLY_PRECHECK_COMPLETE
database_write_status=PENDING_APPROVAL
kafka_beginning_offset=3267597
kafka_end_offset=119369278
oracle_next_offset=91334104
offset_distance=28035174
a41=NOT_EXECUTED
a42=NOT_EXECUTED
a43=NOT_EXECUTED
phase2_authorization=PENDING_APPROVAL
```
