# LARGE-SCREEN-KAFKA-SASL-003-R1 · 第一阶段只读预检与 Oracle 写入审批材料

## 0. 审批状态

- 任务编号：`LARGE-SCREEN-KAFKA-SASL-003-R1`
- 当前阶段：第一阶段开机后只读预检完成，已到达强制暂停点
- **database_write_status=PENDING_APPROVAL**
- 本阶段未启动正式 Spring Boot 应用、8080/5173/5201 服务或真实 Kafka 统计消费者；未调用 `poll`/`subscribe`/`commit` 读取真实消息；未执行任何 Oracle 写入、位点初始化/推进、Kafka Topic/ACL/消费组操作或 ZooKeeper 操作；未修改产品代码、外置配置或 Git 暂存/提交/推送。
- 分支：`develop`
- 任务开始前 HEAD：`4c4c28f58254f7872cd86c195a0a217def6b19b5`
- 负责人授权 `git fetch origin develop` 并确认仅落后三份任务文档且无覆盖风险后，已使用 `git merge --ff-only` 快进至指定提交：`4a35dffced56d89d78d05b50b7c9fb86719404ae`（当前 HEAD 与 `origin/develop` 一致，ahead 0 / behind 0）
- 工作区保持：`M .claude/settings.local.json`（任务开始前既有个人修改，未触碰）、未跟踪 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/`（原有 45 个文件，未改动）、暂存区空；仅新增本 R1 目录文件。

## 1. 第一阶段只读预检结果（2026-12-17，主机 +0800）

### 1.1 现场、服务与并发排查

- 主机时间采样：`2026-12-17 13:11:11 +0800`（Oracle 快照前）；主机刚开机（`uptime` 13:10 显示 up 11 min）。
- 进程与端口：本机无 `java` / `node` / `npm` / `vite` / `sync-server` / `kafka` / `zookeeper` 业务进程；目标端口 8080、8081、5173、5174、5201 均未监听；全部监听端口仅为系统/无关服务（`sshd`、`cupsd`、`mihomo`、`openclaw-gateway`）。未发现自动拉起的平台服务或统计写入者；未停止任何他人进程。
- 磁盘与内存：`/` 37G 总量，已用 22G，可用 16G（使用率 60%）；内存可用约 5.8GB。
- Oracle 会话排查（`V$SESSION WHERE USERNAME='CDC'`）：仅 4 个来自 `WORKGROUP\SNOOPY-OMEN-4` 的 `plsqldev.exe` `INACTIVE` 会话，以及本次预检自己的 `sqlplus@Red-Hat-01` `ACTIVE` 会话；未发现 JDBC/Java 应用消费会话。
- 本地以外部署无法仅凭本机进程与当前可见会话绝对排除；**请负责人在第二阶段前确认无其他部署/实例并发消费同一任务与 Topic**。
- `CDC_STATS_TASK_CONFIG` 另存在 `LARGE_SCREEN_STATS`（`ENABLED=1`、`BATCH_SIZE=100000`）配置行；当前仓库代码扫描未发现其自动启动实现；请确认无外部服务使用该配置写入统计表。
- 外置配置元数据：`/agent/cdc-config-platform-config`（目录 `0700 root:root`，size 29，mtime `2026-12-15 13:35:26 +0800`）；`/agent/cdc-config-platform-config/application.yml`（普通文件 `0600 root:root`，size 169，mtime `2026-12-15 13:35:23 +0800`）。仅核对元数据与可读性，未读取输出内容、未复制、未修改。
- 交接完整性复核：交接备份 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-HANDOFF-20261216-142034/` 的 `SHA256SUMS` 全量校验 98/98 OK；`sasl003-report/` 与仓库原 `LARGE-SCREEN-KAFKA-SASL-003/` 均为 45 个文件且逐文件 SHA256 完全一致（`REPORT_SHA_LISTS_IDENTICAL`，目录树哈希 `c70536e9e7eba985e84e9b47900237a8817ab907a913dce89e06170b3b9d1f3d`）；原报告、审批、SQL、交接、证据和日志未修改、未覆盖。

### 1.2 Kafka 只读复核（正式配置类 + 受限外置文件）

使用实际生产类 `KafkaConnectionProperties`、`KafkaClientPropertiesBuilder` 与一次性 `KafkaConsumer`，读取外置配置 `/agent/cdc-config-platform-config/application.yml`；参数明确 `enable.auto.commit=false`、`auto.offset.reset=none`、`allow.auto.create.topics=false`，**未设置 group.id**，有限超时；只调用 `partitionsFor`、`beginningOffsets`、`endOffsets`，**未调用 `subscribe`/`poll`/`commit`**；结束时关闭消费者。探针源码与输出存于仓库外受限目录；未输出凭据或完整 JAAS。

- 配置绑定：`CONFIG_SOURCE_FOUND=true`；`bootstrap-servers=10.19.16.111:9092`；`security-protocol=SASL_PLAINTEXT`；`sasl-mechanism=PLAIN`；用户名、密码均存在（不记录具体值）。
- 鉴权及元数据：`KAFKA_AUTH_AND_METADATA_STATUS=SUCCESS`；`TOPIC=cdc.sync.server.logs.v1`；`PARTITIONS=[0]`；`QUERIED_PARTITION=0`；`CONSUMER_CLOSED=true`；`PROBE_STATUS=SUCCESS`。
- 三次同窗口采样（均已关闭消费者）：

| 采样 | SAMPLE_START | SAMPLE_END | BEGINNING_OFFSET | END_OFFSET |
|---|---|---|---:|---:|
| 探针 1 | 2026-12-17T13:11:25.964+08:00 | 13:11:26.872+08:00 | 3,267,597 | 119,369,278 |
| 探针 2 | 2026-12-17T13:11:39.586+08:00 | 13:11:40.353+08:00 | 3,267,597 | 119,369,278 |
| 探针 3 | 2026-12-17T13:11:46.786+08:00 | 13:11:47.492+08:00 | 3,267,597 | 119,369,278 |

- 上游情况：12-16 停机记录末尾 `END_OFFSET=91,334,104`；当前 `END_OFFSET=119,369,278`，期间增加 `28,035,174`。三次探针间隔约 22 秒内 `END_OFFSET` 未再变化（未在本窗口观察到新增）；本任务未启动、停止或操作 sync-server。
- 位点关系：Oracle `NEXT_OFFSET (P)=91,334,104`，`beginning=3,267,597 ≤ P < end=119,369,278`；当前位点距离 `end − P = 28,035,174`（仅 Kafka 位点距离，**不等同有效消息数/统计增量**）。
- `P = end` 不成立，存在积压；但仅凭元数据不能断言积压消息覆盖多个小时或跨日，需第二阶段真实消费并核对批次/时间归属后才能判定。
- 保留期提示：`beginning` 仍为 `3,267,597`（与 12-15/12-16 观测一致），`P − beginning = 88,066,507`；当前未观察到保留期推进逼近 P。如第二阶段发现 `beginning` 推进至接近或超过 P，应立即提示负责人并按规则停止/报告。

### 1.3 Oracle 身份、配置、位点与五表写前基线（只读一致事务）

- 连接目标：开发库 `192.168.174.65:1521/prod.enmotech.com`；身份：`CURRENT_USER=CDC`、`CURRENT_SCHEMA=CDC`、`DB_NAME=prod`、`SERVER_HOST=snoopy-linux`、`INSTANCE_NAME=prod`、`SERVICE_NAME=prod.enmotech.com`；时区：`SESSIONTIMEZONE=+08:00`、`DBTIMEZONE=+00:00`。
- 时钟：快照主机时间 `13:11:11 +0800`，Oracle `DB_TIME=2026-12-17 13:12:11`（数据库时钟较主机快约 60 秒）；探针后复核 `DB_TIME=2026-12-17 13:12:26`，业务值未变化。未修改数据库时钟。
- 配置核对（只读一致事务内）：
  - `CDC_STATS_TASK_CONFIG`：`LARGE_SCREEN_KAFKA_STATS` 唯一 1 行，`ENABLED=1`，`BATCH_SIZE=1000`，`STARTUP_DELAY_MINUTES=0`，`SCHEDULE_INTERVAL_MINUTES=60`，`SAFETY_DELAY_MINUTES=1`，`MAX_BATCHES_PER_RUN=10`，`MAX_RUN_DURATION_SECONDS=180`，`UPDATE_TIME=2026-12-09 16:31:49`。
  - `CDC_SERVER`：全表 1 行，`Server001` 唯一 1 行。
  - `CDC_SERVER_CONFIG`（`Server001` + `CONFIG_KEY='server-log-topic-name'`）：唯一 1 行，`CONFIG_VALUE=cdc.sync.server.logs.v1`；全表该配置键不同值数量为 1。
- `CDC_STATS_KAFKA_OFFSET`：全表 1 行，且该任务/Topic/分区 0 唯一 1 行：
  - `TASK_CODE=LARGE_SCREEN_KAFKA_STATS`、`TOPIC_NAME=cdc.sync.server.logs.v1`、`PARTITION_ID=0`、`NEXT_OFFSET=91,334,104`、`CREATE_TIME=2026-12-09 16:32:01`、`UPDATE_TIME=2026-12-16 13:10:05`。
  - 与 12-16 停机记录 `P=91,334,104`、累计成功 `91,263,704`、错误 `70,400`、总量 `91,334,104` 完全一致；探针前/后 Oracle 读取值一致，未发现位点意外变化。
- 五表完整行级快照（`SET TRANSACTION READ ONLY`，DB_TIME `2026-12-17 13:12:11`，事务开始/结束同为 13:12:11；原始行级 CSV 保存在仓库外受限目录）：

| 表 | 行数 | 成功合计 | 错误合计 | 总量合计 | 最小 UPDATE_TIME | 最大 UPDATE_TIME |
|---|---:|---:|---:|---:|---|---|
| `CDC_STATS_CUMULATIVE_OVERVIEW` | 1 | 91,263,704 | 70,400 | 91,334,104 | 2026-12-16 13:10:05 | 2026-12-16 13:10:05 |
| `CDC_STATS_DAILY_OVERVIEW` | 8 | 91,263,704 | 70,400 | 91,334,104 | 2026-12-09 16:33:03 | 2026-12-16 13:10:05 |
| `CDC_STATS_HOURLY_OVERVIEW` | 30 | — | — | 91,334,104 | 2026-12-09 16:32:16 | 2026-12-16 13:10:05 |
| `CDC_STATS_DIM_CUMULATIVE` | 3 | 182,527,408 | 140,800 | 182,668,208 | 2026-12-09 16:33:10 | 2026-12-16 13:10:05 |
| `CDC_STATS_DIM_DAILY` | 18 | 182,527,408 | 140,800 | 182,668,208 | 2026-12-09 16:33:01 | 2026-12-16 13:10:05 |

- 昨日/今日核对（上海自然日）：
  - 昨日 `2026-12-16`：每日行 `26,192,075 / 0 / 26,192,075`（create `2026-12-16 09:56:20`，update `2026-12-16 13:10:05`）；小时行 5 行合计 `26,192,075`（09时 1,700,097 / 10时 3,943,782 / 11时 12,027,817 / 12时 4,908,731 / 13时 3,611,648）；维度每日 2 行（`SOURCE_DATA_SOURCE|112-source-19c` 与 `TARGET_DB|company-target-doris-v4`）均为 `26,192,075 / 0 / 26,192,075`，两行合计 `52,384,150 / 0 / 52,384,150`。
  - 今日 `2026-12-17`：每日 0 行、小时 0 行、维度每日 0 行（断言今日一定为零仅限当前未启动消费的现场事实，不预设后续保持为零）。
  - 历史日期行（11-11、11-12、12-08、12-09、12-10、12-14、12-15）与 12-16 停机记录一致，未见意外修改。
  - 维度累计 3 行：`SOURCE_DATA_SOURCE|112-source-19c` = `91,263,704 / 70,400 / 91,334,104`；`TARGET_DB|112-target-19c` = `292,864 / 70,400 / 363,264`；`TARGET_DB|company-target-doris-v4` = `90,970,840 / 0 / 90,970,840`；两类维度合计均为 `182,668,208 = 2 × 91,334,104`。
- 外部快照与校验：受限目录 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R1-20261217-131019`（目录 0700、文件 0600；`SHA256SUMS.txt` 覆盖 32 个文件且校验全部通过）；含 `snapshot_full.sql`、`snapshot_meta.txt`、`cumulative_overview.csv`、`daily_overview.csv`、`hourly_overview.csv`、`dim_cumulative.csv`、`dim_daily.csv`、`kafka_offset.csv`、`task_config.csv`、`server_config.csv`、`post_probe_check.sql`、`post_probe_check.txt`、`kafka_probe*.txt`、`host_state_snapshot.txt`、`probe/` 等。仓库内仅保留精简摘要与关键校验值，不复制原始快照或探针日志。

## 2. 当前生产代码与写入 SQL 核对

完整审阅 SQL 见同目录 [WRITE-SQL.sql](WRITE-SQL.sql)（**仅供审阅，未执行**）。当前产品代码与原 003 审批材料一致：

- `git diff --stat 223c058..HEAD -- backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats backend/src/main/java/com/bsoft/cdcconfig/common/kafka` 仅显示 `LargeScreenMapper.java` / `LargeScreenServiceImpl.java` 的 R5 改动（提交 `73be6cc`）；Kafka 消费、批次事务、位点与五表 Mapper 文件自 `223c058` 后无变更（相关文件 mtime 为 2026-12-08）。
- `KafkaOffsetMapper`（`insertIfAbsent`、`casAdvance`、`selectNextOffset`）、五表 `mergeIncrement` Mapper、`KafkaStatsBatchService`（`@Transactional(rollbackFor = Exception.class)`，先 `SELECT SYSDATE FROM DUAL`，再 CAS UPDATE，影响行数必须为 1，随后五表 MERGE）、`KafkaStatsResultWriter`（按 `TreeSet` 稳定键序写入累计、每日、小时、维度累计、维度每日）、`KafkaStatsConsumerStartup`（`ApplicationReadyEvent` 后启动单实例消费线程）均与 003 审批核对版本一致。
- 自动启动副作用扫描：`ApplicationReadyEvent` / `@Scheduled` / `CommandLineRunner` / `ApplicationRunner` / `@PostConstruct` / `@KafkaListener` 仅命中 `KafkaStatsConsumerStartup`；未发现其他随应用自动启动的统计写入任务；其他写 Mapper 仍由用户调用控制器触发（第二阶段运行期间禁止调用配置写接口）。
- 构建产物：`backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar` 存在（62,131,606 字节，mtime `2026-12-15 15:29:48 +0800`，晚于 R5 提交 `73be6cc` 的 `2026-12-15 15:27:52 +0800`）；第二阶段启动前仍按提示词复查 JAR 来源/版本，若无法确认则按项目规范隔离构建验证，未改源码无需全量重测。

### 2.1 写入对象与方法

| 写入对象 | 方法/来源 | 语句类型 | 本轮申请 |
|---|---|---|---|
| `CDC_STATS_KAFKA_OFFSET` | `KafkaOffsetMapper.casAdvance` | 按 `TASK_CODE+TOPIC_NAME+PARTITION_ID+NEXT_OFFSET` 条件 UPDATE 唯一行，影响行数必须为 1 | 授权（仅现有唯一行 CAS 更新） |
| `CDC_STATS_CUMULATIVE_OVERVIEW` | `CumulativeOverviewMapper.mergeIncrement` | MERGE ON TASK_CODE 累计成功/错误/总量，插入或更新 | 授权（增量 MERGE） |
| `CDC_STATS_DAILY_OVERVIEW` | `DailyOverviewMapper.mergeIncrement` | MERGE ON TASK_CODE+STAT_DATE | 授权（增量 MERGE） |
| `CDC_STATS_HOURLY_OVERVIEW` | `HourlyOverviewMapper.mergeIncrement` | MERGE ON TASK_CODE+STAT_HOUR，只累加总量 | 授权（增量 MERGE） |
| `CDC_STATS_DIM_CUMULATIVE` | `DimCumulativeMapper.mergeIncrement` | MERGE ON TASK_CODE+DIM_TYPE+DIM_VALUE | 授权（增量 MERGE） |
| `CDC_STATS_DIM_DAILY` | `DimDailyMapper.mergeIncrement` | MERGE ON TASK_CODE+DIM_TYPE+DIM_VALUE+STAT_DATE | 授权（增量 MERGE） |
| `CDC_STATS_KAFKA_OFFSET` | `KafkaOffsetMapper.insertIfAbsent` | `INSERT ... SELECT ... WHERE NOT EXISTS` 无位点初始化 | **禁止触发** |

### 2.2 事务顺序、分支与禁止项（沿用原 003）

1. 消费引擎以库内 `NEXT_OFFSET` 为唯一起点；每轮读取 beginning/end 后定位/等待/越界判断，最多读取 `BATCH_SIZE=1000` 条记录。
2. 逐条解析；坏消息跳过并告警，但仍推进最后处理 offset；有效消息聚合。
3. `KafkaStatsBatchService.commitBatch` 在同一 `@Transactional(rollbackFor = Exception.class)` 事务内：先 `SELECT SYSDATE FROM DUAL` 取批次时间 → `casAdvance(oldOffset, newOffset)`（影响行数必须 = 1，否则抛 `KafkaOffsetConflictException` 回滚）→ 若 `result.hasIncrements()` 依次写累计、每日、小时、维度累计、维度每日五表（各键按 `TreeSet` 稳定序遍历）。
4. 提交失败或结果未知：引擎丢弃内存批次进入 `RECOVERING`，重读 Oracle 已提交位点前不 poll、不解析、不重提；重读为 null 时走初始化分支（本轮禁止）。

需明确的分支和边界：

- 正常批次：`resultCode=0` 记成功，`resultCode=1` 记错误；`targetTime` 优先、`insertTime` 回退，按上海本地时间归属自然日/小时；写五表并 CAS 推进位点。
- 时间缺失分支：有效记录 `targetTime` 与 `insertTime` 均 null/空白时，只写累计概览与维度累计，不写每日、小时、维度每日；位点正常推进。
- 坏消息分支：空消息、非法 JSON、非对象、缺少/无法分类 `resultCode`、非法时间字段等，记录告警并跳过，不计入成功/错误；全批坏消息时不写五表，仅条件推进位点。
- 缺口分支：若库内位点 `< beginningOffset`，生产代码会以空增量调用 `commitBatch(base, beginning)` 仅推进位点并跳过缺口；**本轮申请不授权该自动跳过行为作为验收通过依据；若实际发生，应暂停服务、保留证据并报告，等待负责人决定。**
- 越界分支：`base == end` 等待不写；`base > end` 或 `start > end` 为 `OUT_OF_RANGE` 告警暂停，不写，等待人工核对。
- 无位点初始化分支（禁止触发）：启动或恢复重读时位点行缺失会调用 `insertIfAbsent` 向 `CDC_STATS_KAFKA_OFFSET` 插入 `beginningOffset`；**本阶段及第二阶段均不授权任何 `INSERT INTO CDC_STATS_KAFKA_OFFSET`、不授权重建/删除位点行**。若检查发现位点行缺失、重复或异常，停止并报告，不得初始化。
- 启动前置分支：bootstrap 为空、任务配置缺失/重复/非法、`ENABLED=0`、认证配置不完整、中心端或 Topic 配置不唯一/空白，均只记录安全日志并暂停消费，不写库。
- 迟到消息：`targetTime`/`insertTime` 可落入历史日期，合法按历史日期更新每日/小时/维度每日（属产品预期，但会更新历史行）；第二阶段需如实记录历史日期补写情况。
- 其他自动启动写入任务：已扫描当前生产代码，仅发现 `KafkaStatsConsumerStartup` 在应用就绪后启动本统计消费线程；`KafkaStatsBatchService`/`KafkaStatsResultWriter` 是唯一统计写入调用链；未发现其他自动启动写任务；运行期间禁止调用任何配置写接口。

## 3. 申请审批的写入范围、影响与运行方案

### 3.1 申请授权范围

- 目标开发库：`192.168.174.65:1521/prod.enmotech.com`，Schema/用户 `CDC`。
- 用途：批准 `LARGE-SCREEN-KAFKA-SASL-003-R1` 第二阶段启动唯一正式后端/前端，由产品代码从当前唯一有效位点 `P=91,334,104` 续跑真实消费，完成跨日恢复、跨小时积压归属与实时衔接验收（A41～A43）。
- 授权写入对象与键范围：
  - 仅任务 `TASK_CODE=LARGE_SCREEN_KAFKA_STATS`、`TOPIC_NAME=cdc.sync.server.logs.v1`、`PARTITION_ID=0` 对应的五张统计表产品增量 MERGE（包括按新日期/小时/维度键由产品 MERGE 插入新行），以及 `CDC_STATS_KAFKA_OFFSET` 中该任务/Topic/分区 0 的**唯一现有行** CAS UPDATE。
  - 明确排除：不授权 `CDC_STATS_KAFKA_OFFSET` 的 `INSERT`（含无位点初始化）、不授权任何其他任务代码（如 `LARGE_SCREEN_STATS`）、不授权其他表、不授权删除/清库、不授权位点单独回拨或手工重置、不授权执行 40/41/43 历史脚本、不授权手工 DML/DDL、不授权 Kafka Topic/ACL/消费组写入、不授权 ZooKeeper 写操作、不授权修改外置配置/凭据、不授权操作 sync-server。
- 以当前现场为前提：位点唯一 `P=91,334,104`，`beginning=3,267,597 ≤ P < end=119,369,278`，五表写前快照已保存；若第二阶段启动前或运行中前提变化（位点缺失/重复/越界、`beginning` 推进形成缺口、配置身份异常、出现并发消费者、位点意外变化），按任务要求停止并报告。

### 3.2 预计受影响行数与范围

- 位点行：`CDC_STATS_KAFKA_OFFSET` 固定 1 行（唯一现有行），每批执行 1 次 CAS UPDATE，反复更新该行；不新增位点行。
- 当前起始位点距离 `28,035,174` 个 offset 位置；该距离**不等同于有效消息数或统计增量行数**（可能包含坏消息、双空时间记录、非连续消息等）；本轮禁止读取消息，无法提前精确计算消息数与新增键数。
- 批次大小固定 1000（来自任务配置）；若按满批估算最多约 `28,036` 个批次（实际因空轮询/坏消息/尾部不足会不同）。每正常批次理论上最多：
  - 累计概览：1 个键（1 行 MERGE）；
  - 每日概览：最多本批有效记录涉及日期数（≤ min(有效数, 1000)）行 MERGE；
  - 小时概览：最多本批有效记录涉及的小时数（≤ min(有效数, 1000)）行 MERGE；
  - 维度累计：每个有效记录 2 个维度键，批次聚合后最多 ≤ min(2×有效数, 2000) 行 MERGE；
  - 维度每日：每个有效记录×日期最多 2 个维度键，批次聚合后最多 ≤ min(2×有效数, 2000) 行 MERGE；
  - 另加 1 行位点 CAS UPDATE。
- 五表当前基线行数为 1 / 8 / 30 / 3 / 18 行；随真实消息日期/小时/维度值变化，可能新增日期、小时及维度键行（包括 2026-12-16、2026-12-17 或其他历史日期），或更新已有行；新写入行数无法在只读阶段精确预估，以上为单批上限与预估范围。今日 `2026-12-17` 当前各日/小时/维度每日表为 0 行，但不预设追平后一定按当前日期归属。
- 积压可能包含跨日、跨小时消息；仅元数据无法证明覆盖哪些日期/小时，第二阶段必须以实际消费批次、时间字段与五表增量逐项核实，不能凭运行时长或图形推断。
- 持续新消息：上游 sync-server 由负责人管理，`endOffset` 可能继续增长；第二阶段需持续记录同窗 beginning/end/NEXT_OFFSET 距离，区分启动前积压 [P0,E0)、追平段 [E0,E1) 与追平后新增 [E1,P1)。
- 资源与负载：每批一个短事务，含 1 次 SYSDATE 查询、1 次 CAS UPDATE、若干 MERGE；批大小 1000 控制事务规模；Oracle 承受持续小事务与批量 MERGE 的日志/undo 及行锁负载；应用为单实例单线程消费，避免同任务并发 CAS 冲突；若发现资源风险（磁盘/日志/内存/GPU 异常）优先安全停止并报告。

### 3.3 事务、停止与恢复方案

- 未提交批次：事务内任一语句失败或 CAS 影响行数不为 1，整个事务回滚，不留下部分统计或部分位点；**已提交批次不会因后续停止/异常撤销**。
- 正常停止：记录后端/前端实际 PID、cwd、cmdline、启动时间与日志；优先对后端发送优雅 SIGTERM 使其执行 `@PreDestroy`（停止标志 + 中断工作线程 + join 5 秒 + 关闭消费者），确认线程退出、8080 端口释放；再停止 5173 前端进程；保留独立受限日志、快照和证据。停止前已提交统计与位点保持原样。
- 异常处理：若出现认证/授权失败、CAS 冲突、连续无进展、越界、缺口（`beginning` 推进）、位点/配置意外变化、并发消费者、资源风险或超范围写入，优先安全停止本任务消费（停止后端进程）、保留原始日志及现场证据，不反复重启、不修改 ACL/Topic/凭据/配置/位点；若发现提交结果未知，先核对 Oracle 已提交位点与已提交批次。
- 恢复（仅另行审批）：若确需恢复，先排除并发写入；以本次写前快照与最新快照/新消息对比，另行提交一致的“五表 + 位点”恢复方案并获负责人明确批准后执行；**禁止单独回拨位点、禁止清库、禁止未审批下手工修正五表或执行补偿 SQL**。
- 回滚方式：单批未提交由事务自动回滚；已提交批次无自动撤销，需按上述恢复审批处理。任何手工回滚/补偿 SQL 均不在本轮授权内。

### 3.4 第二阶段启动/停止准备（仅批准后执行，本轮不执行）

- 启动前复查：版本/工作区、JAR 来源、外置配置来源与权限、端口与唯一消费者、数据库身份、当前 `P` 与 Kafka beginning/end、五表写前快照；确认与本次一致且无授权前提变化；记录启动前采样 end 为 E0、Oracle 位点为 P0；P0 意外变化或越界等须停下重审。
- 正式后端（从项目根目录唯一实例，8080 提供 API 与消费，追加加载外置配置，保留内置数据库默认配置；使用独立受限日志并记录 PID）：

```bash
source /agent/cdc-config-platform/agent-env.sh
java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar \
  --spring.config.additional-location=file:/agent/cdc-config-platform-config/application.yml \
  --server.address=0.0.0.0 --server.port=8080
```

- 前端（另开进程，独立受限日志，5173）：

```bash
cd /agent/cdc-config-platform/frontend
npm run dev -- --host 0.0.0.0 --port 5173 --strictPort
```

- 不启动 5201；不修改防火墙或其他平台配置；不启动/停止/操作 sync-server。
- 第二阶段需按提示词记录认证/分区、按 P 定位、首批 Fetch、CAS、合并与提交证据；尽量在启动前准备只读观测，按半开区间划分分区 0 位点范围并记录跨界批次可证实粒度；追平后观察 `end` 再增长、真实 Fetch、CAS 成功、五表有效增量与页面自然刷新；记录首次稳定追平位点 E1、最终稳定快照 T1；完成 A41～A43 核对与截图；负责人目测前不判 A43 全部通过。

## 4. 需负责人确认/审批事项

请对以下事项明确回复同意或调整，**收到负责人明确批准前不进入第二阶段**：

1. 是否批准上述写入范围：仅 `LARGE_SCREEN_KAFKA_STATS` 任务五表产品增量 MERGE（含新键插入）与 `CDC_STATS_KAFKA_OFFSET` 唯一现有行的 CAS UPDATE（目标开发库 `192.168.174.65:1521/prod.enmotech.com`，Schema `CDC`）？
2. 是否确认本阶段禁止触发无位点初始化 `INSERT`、缺口自动跳过（如发生则停止报告）、任何手工 DML/DDL、40/41/43 脚本、其他任务或表写入、位点回拨、清库？
3. 请确认无其他部署/服务与本次共用该任务/Topic 进行并发消费（本机及当前 DB 会话未见，但无法绝对排除其他主机/外部服务；`LARGE_SCREEN_STATS` 配置行亦请确认无外部写入者）。
4. 请明确批准第二阶段执行的**上海时间截止点**（建议例如批准后至 2026-12-17 18:00，或由负责人指定；到期未追平亦按批准范围停止并保留已提交统计与位点）。
5. 请明确**追平后等待新增的观测范围/时长**：追平后需要等待多久或等待何种真实业务新增消息，以便观测 `end` 再增长、真实 Fetch、CAS 成功及五表增量；如上游无新增，是否由负责人安排真实业务（本任务禁止自行制造数据、模拟、重放或延长授权）。
6. 请明确**追平后人工目测的保留范围/截止时间**：是否批准追平后保留后端 8080 与前端 5173 供负责人目测（前端 5201 不启动），以及保留到何上海时间点或负责人确认时点。
7. 是否授权按 3.4 的正式启动/停止方案执行第二阶段 A41～A43；确认异常停止与恢复须另行审批、已提交批次不随停机撤销。

```text
APPROVAL_CHECKLIST
task_code=LARGE-SCREEN-KAFKA-SASL-003-R1
phase=PHASE1_READONLY_PRECHECK_COMPLETE
database_write_status=PENDING_APPROVAL
scope=five_stats_tables_incremental_merge_plus_existing_offset_cas
forbidden=offset_insert,manual_dml_ddl,gap_skip_auto_acceptance,other_tasks_tables,40_41_43_scripts,offset_rollback
target_db=192.168.174.65:1521/prod.enmotech.com
target_schema=CDC
kafka_beginning_offset=3267597
kafka_end_offset=119369278
oracle_next_offset=91334104
offset_distance=28035174
snapshot_dir=/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R1-20261217-131019
snapshot_checksum_manifest=/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R1-20261217-131019/SHA256SUMS.txt
approval_files=docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/APPROVAL.md,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/WRITE-SQL.sql
cutoff_shanghai=OWNER_TO_SPECIFY
post_catchup_wait=OWNER_TO_SPECIFY
visual_retention=OWNER_TO_SPECIFY
```
