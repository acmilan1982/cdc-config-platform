# LARGE-SCREEN-KAFKA-SASL-003 · 第一阶段只读预检与 Oracle 写入审批材料

## 0. 审批状态

- 任务编号：`LARGE-SCREEN-KAFKA-SASL-003`
- 当前阶段：第一阶段只看只读预检，已到达强制暂停点
- **database_write_status=PENDING_APPROVAL**
- 本阶段未启动正式 Spring Boot 应用、8080/5173/5201 服务或真实 Kafka 统计消费者；未调用 poll/subscribe/commit 读取真实消息；未执行任何 Oracle 写入、位点初始化/推进、Kafka Topic/ACL/消费组操作或 ZooKeeper 操作；未修改产品代码、外置配置或 Git 提交/暂存/推送。
- 分支：`develop`
- 任务开始前 HEAD：`e6505f35b41b6da94a20f331a27af167ce6f0b09`
- 授权快进同步后/当前 HEAD：`9558779bc0e97bec35aebe5f621860718cdb97c7`
- 任务开始前工作区仅有既有个人修改：`M .claude/settings.local.json`，保持原样，未触碰。

## 1. 现场、版本与环境预检

- 执行日期：2026-12-15；时区：系统与 SQL*Plus 会话均为 `+08:00`（上海）。
- 已按 `CLAUDE.md` 加载 `/agent/cdc-config-platform/agent-env.sh`，确认开发分支 `develop`，执行 `git fetch origin develop` 后仅作授权范围内 `git merge --ff-only origin/develop`；本地从 `e6505f35b41b6da94a20f331a27af167ce6f0b09` 快进到 `9558779bc0e97bec35aebe5f621860718cdb97c7`，变更仅为本次任务提示词及 README 登记，无分叉、无覆盖风险。
- 2026-12-15 13:45:59 +0800 检查：
  - 本机未发现 `java` / `node` / `npm` / `kafka` / `sync-server` / `cdc-config` 业务进程（仅有内核线程名 `kworker` 的 grep 匹配，不是业务进程）。
  - 8080、5173、5201 均无监听。
  - 未停止任何他人进程。
- 并发消费核实：
  - 本机进程与端口均无其他统计消费者或平台实例。
  - 只读查询 `V$SESSION` 显示 `USERNAME='CDC'` 仅有 2 个来自 `WORKGROUP\SNOOPY-OMEN-4` 的 `plsqldev.exe` 空闲会话（10:38 登录）及本次预检查的 `sqlplus` 会话，未发现 JDBC/Java 应用消费会话。
  - 但不能仅凭本机进程和当前可见会话绝对排除其他主机上的部署并发消费；**请负责人在第二阶段前确认无其他部署/实例并发消费同一任务与 Topic**。另外 `CDC_STATS_TASK_CONFIG` 中存在另一条 `LARGE_SCREEN_STATS` 配置行（`ENABLED=1`、`BATCH_SIZE=100000`），但当前仓库代码扫描未发现其自动启动实现；请确认无外部服务使用该配置写入统计表。
- 环境：JDK 8 / Maven 预装环境可用；普通环境预检通过（无构建任务，本轮未改动产品代码）。

## 2. 外置配置文件复核

- 路径：`/agent/cdc-config-platform-config/application.yml`
- 目录权限：`0700 root:root`；文件权限：`0600 root:root`；文件大小 169 字节，mtime `2026-12-15 13:35:23 +0800`。
- 本轮只读复核，未重新创建、未改写、未复制到仓库；未回显任何凭据。
- 使用实际生产类与 Spring Boot 最小非 Web 上下文（`WebApplicationType.NONE`，`--spring.config.location=file:/agent/cdc-config-platform-config/application.yml`）复核：
  - 加载到外置配置来源：`CONFIG_SOURCE_FOUND=true`
  - `bootstrap-servers=10.19.16.111:9092`、`security-protocol=SASL_PLAINTEXT`、`sasl-mechanism=PLAIN`
  - 用户名、密码均已绑定且非空（不记录具体值）
  - 由实际 `KafkaClientPropertiesBuilder` 生成 JAAS 后核对用户名/密码匹配：`JAAS_USERNAME_MATCH=true`、`JAAS_PASSWORD_MATCH=true`
  - 两次独立最小上下文重建绑定结果一致：`RELOAD_IDENTICAL=true`
- 未加载 `KafkaStatsConsumerStartup`、未调用引擎 `open`/`processOnce`、未启动任何服务或写入路径；临时验证程序位于仓库外 `/tmp/sasl003-verify`，结束时已关闭 Spring 上下文与消费者并清理。

## 3. 当前 Kafka 只读边界与 Oracle 位点（同一观测窗口）

### 3.1 真实 Kafka 只读复核

使用实际 `KafkaConnectionProperties`、`KafkaClientPropertiesBuilder`、`DefaultKafkaConsumerFactory` 创建一次性 `KafkaConsumer`；参数沿用生产 String 反序列化，明确 `enable.auto.commit=false`、`auto.offset.reset=none`、`allow.auto.create.topics=false`，使用独立 client-id、有限超时、**未设置 group.id**；只调用 `partitionsFor`、`beginningOffsets`、`endOffsets`，未调用 `subscribe`/`poll`/`commit`。

- 鉴权及元数据结果：`SUCCESS`
- Topic：`cdc.sync.server.logs.v1`
- 分区集合：`[0]`
- 分区 0 `beginningOffset`：`3,267,597`
- 分区 0 `endOffset`：`65,142,029`
- Kafka 观测时间：`2026-12-15T13:46:53.209+08:00` ～ `13:46:53.239+08:00`
- 消费者关闭：`CONSUMER_CLOSED=true`；Spring 上下文关闭：`CONTEXT_CLOSED=true`；`VERIFY_STATUS=SUCCESS`

### 3.2 Oracle 身份与任务配置（只读）

- 连接目标：开发库 `192.168.174.65:1521/prod.enmotech.com`
- 身份：`CURRENT_USER=CDC`、`CURRENT_SCHEMA=CDC`、`DB_NAME=prod`、`SERVER_HOST=snoopy-linux`、`INSTANCE_NAME=prod`、`SERVICE_NAME=prod.enmotech.com`
- 时区：`DBTIMEZONE=+00:00`、`SESSIONTIMEZONE=+08:00`
- 时钟：SQL*Plus 取到的 `SYSDATE` 比本机 `date` 约快 1 分钟；已记录原始观测时间，未修改数据库时钟。上海日期：`2026-12-15`。
- `CDC_STATS_TASK_CONFIG`：`LARGE_SCREEN_KAFKA_STATS` 唯一 1 行，`ENABLED=1`，`BATCH_SIZE=1000`，`UPDATE_TIME=2026-12-09 16:31:49`
- `CDC_SERVER`：唯一 1 行 `Server001`
- `CDC_SERVER_CONFIG`：`Server001` 的 `CONFIG_KEY='server-log-topic-name'` 唯一 1 行，`CONFIG_VALUE=cdc.sync.server.logs.v1`
- 以上配置与观察窗口前后核对一致。

### 3.3 当前消费位点与续跑判断

`CDC_STATS_KAFKA_OFFSET` 同一任务/Topic/分区 0：

| 项目 | 当前实测 | 说明 |
| --- | --- | --- |
| 行数 | 1 | 唯一行 |
| TASK_CODE | LARGE_SCREEN_KAFKA_STATS | 与配置一致 |
| TOPIC_NAME | cdc.sync.server.logs.v1 | 与中心端日志 Topic 配置一致 |
| PARTITION_ID | 0 | 与 Kafka 分区集合一致 |
| NEXT_OFFSET (P) | **32,792,690** | 现场实测当前值，未改写 |
| CREATE_TIME | 2026-12-09 16:32:01 | 历史创建时间 |
| UPDATE_TIME | 2026-12-10 12:13:08 | 历史最后更新时间 |

同一观测窗口比对：

- `beginningOffset = 3,267,597`
- `NEXT_OFFSET (P) = 32,792,690`
- `endOffset = 65,142,029`
- 满足 `beginning ≤ P < end`：**可续读**，当前位点距离 `end − P = 32,349,339`（仅 Kafka 位点距离，不等同有效消息/统计记录数）。
- `P = end` 不成立；位点唯一、无重复、未越界、未被初始化或推进。
- Oracle 在 Kafka 观测前（DB 时间 13:47:51）与观测后（DB 时间 13:47:53）两次读取 `NEXT_OFFSET` 均为 `32,792,690`，前后一致。
- 历史 002 快照值仅作人工比较，本轮不将历史值写入或作为启动参数；阶段二将重新按当前实测值核验后启动。

## 4. 五表写前基线快照摘要

在 Oracle 只读一致性事务（`SET TRANSACTION READ ONLY`，数据库时间 `2026-12-15 13:48:50` 开始并结束）中对任务五表及位点等做完整行级导出，原始数据保存在仓库外受限目录：

- 目录：`/agent/cdc-config-platform-sasl003-snapshot`（权限 `0700`，文件 `0600`）
- 实际只读查询 SQL：`/agent/cdc-config-platform-sasl003-snapshot/snapshot_queries.sql`（不含数据库凭据）
- 校验清单：`/agent/cdc-config-platform-sasl003-snapshot/SHA256SUMS.txt`
- 行级原始数据未提交 Git、未复制到仓库。

| 表 | 行数 | SUCCESS 合计 | ERROR 合计 | TOTAL 合计 | 最小 UPDATE_TIME | 最大 UPDATE_TIME |
| --- | ---: | ---: | ---: | ---: | --- | --- |
| CDC_STATS_CUMULATIVE_OVERVIEW | 1 | 32,722,290 | 70,400 | 32,792,690 | 2026-12-10 12:13:08 | 2026-12-10 12:13:08 |
| CDC_STATS_DAILY_OVERVIEW | 5 | 32,722,290 | 70,400 | 32,792,690 | 2026-12-09 16:33:03 | 2026-12-10 12:13:08 |
| CDC_STATS_HOURLY_OVERVIEW | 16 | — | — | 32,792,690 | 2026-12-09 16:32:16 | 2026-12-10 12:13:08 |
| CDC_STATS_DIM_CUMULATIVE | 3 | 65,444,580 | 140,800 | 65,585,380 | 2026-12-09 16:33:10 | 2026-12-10 12:13:08 |
| CDC_STATS_DIM_DAILY | 12 | 65,444,580 | 140,800 | 65,585,380 | 2026-12-09 16:33:01 | 2026-12-10 12:13:08 |

补充：

- 每日分布：2026-11-11（3,048,717/0/3,048,717）、2026-11-12（218,880/0/218,880）、2026-12-08（15,396,100/70,400/15,466,500）、2026-12-09（9,292,859/0/9,292,859）、2026-12-10（4,765,734/0/4,765,734）。
- 维度累计：SOURCE_DATA_SOURCE 112-source-19c（32,722,290/70,400/32,792,690）；TARGET_DB 112-target-19c（292,864/70,400/363,264）、TARGET_DB company-target-doris-v4（32,429,426/0/32,429,426）。完整每日/小时/维度行级明细见外部 CSV（`cumulative_overview.csv`、`daily_overview.csv`、`hourly_overview.csv`、`dim_cumulative.csv`、`dim_daily.csv`、`kafka_offset.csv`、`task_config.csv`、`server_config.csv`）。
- 对六张主表主键/业务键唯一性核对：行数 = 不同键数（累计 1/1、每日 5/5、小时 16/16、维度累计 3/3、维度每日 12/12、位点 1/1）。
- 主要文件 SHA-256：
  - `cumulative_overview.csv`：`58f2613261186c1cb44baad4fcc1763d6ce782c12edb8912db913564d0b37db7`
  - `daily_overview.csv`：`6a8c91e48d6e925d31b0d2460cc09f846815870e418b8e9844a4597b158bfe09`
  - `dim_cumulative.csv`：`93f716755171da7a0c4f615de05b809c984cbe30df3e43d7757a8d7680f7ed9f`
  - `dim_daily.csv`：`6289acf9aad683134044a2071033fe2b9979bf8f5f8d2046ae5e8639c6f415ac`
  - `hourly_overview.csv`：`7f58c60b363bdf2da3a0e4e86bc05c3d24967bb4b52abf02c4446a749dda7ea7`
  - `kafka_offset.csv`：`f6a035ee2d44e9db69c46bf7220291dd9ac065333b4e7ccc8aa31712a0ab6b34`
  - `snapshot_meta.txt`：`4b4f314ecba3d0c4d6a6e3538b71dc4731ee812212c36e8ff80381746b7a8269`
  - `kafka_and_precheck_observation.txt`：`4e6ce6e4b3ca6a95bc55deeab74782b81b9c99852c56d14506ca9ed45250bfd8`
  - 完整清单见 `SHA256SUMS.txt`。

## 5. 生产写入 SQL 提取与分支说明

完整审阅 SQL 见同目录 [WRITE-SQL.sql](WRITE-SQL.sql)（**仅供审阅，未执行**）。来源均为当前生产代码 Mapper 注解：

| 写入对象 | 方法/来源 | 语句类型 | 本轮申请 |
| --- | --- | --- | --- |
| `CDC_STATS_KAFKA_OFFSET` | `KafkaOffsetMapper.casAdvance` | 按 `TASK_CODE+TOPIC_NAME+PARTITION_ID+NEXT_OFFSET` 条件 UPDATE 唯一行，影响行数必须为 1 | 授权（仅现有唯一行 CAS 更新） |
| `CDC_STATS_CUMULATIVE_OVERVIEW` | `CumulativeOverviewMapper.mergeIncrement` | MERGE ON TASK_CODE 累计成功/错误/总量，插入或更新 | 授权 |
| `CDC_STATS_DAILY_OVERVIEW` | `DailyOverviewMapper.mergeIncrement` | MERGE ON TASK_CODE+STAT_DATE | 授权 |
| `CDC_STATS_HOURLY_OVERVIEW` | `HourlyOverviewMapper.mergeIncrement` | MERGE ON TASK_CODE+STAT_HOUR，只累加总量 | 授权 |
| `CDC_STATS_DIM_CUMULATIVE` | `DimCumulativeMapper.mergeIncrement` | MERGE ON TASK_CODE+DIM_TYPE+DIM_VALUE | 授权 |
| `CDC_STATS_DIM_DAILY` | `DimDailyMapper.mergeIncrement` | MERGE ON TASK_CODE+DIM_TYPE+DIM_VALUE+STAT_DATE | 授权 |
| `CDC_STATS_KAFKA_OFFSET` | `KafkaOffsetMapper.insertIfAbsent` | `INSERT ... SELECT ... WHERE NOT EXISTS` 无位点初始化 | **禁止触发** |

写入路径与事务顺序（`KafkaStatsConsumerEngine` → `KafkaStatsBatchCommitter`/`KafkaStatsBatchService` → `KafkaStatsResultWriter`）：

1. 消费引擎以库内 `NEXT_OFFSET` 为唯一起点；每个 poll 周期读取 beginning/end，定位/等待/越界判断后，最多读取 `BATCH_SIZE=1000` 条记录。
2. 逐条解析；坏消息跳过并告警，但仍推进最后处理 offset；有效消息聚合。
3. `KafkaStatsBatchService.commitBatch` 标注 `@Transactional(rollbackFor = Exception.class)`：
   - 先执行 `SELECT SYSDATE FROM DUAL` 取同一批次 `batchTime`；
   - 再执行 `casAdvance(oldOffset, newOffset)`；影响行数必须为 1，否则抛 `KafkaOffsetConflictException`，整个事务回滚；
   - 若 `result.hasIncrements()`（本批有效成功或错误数 > 0），依次写入累计、每日、小时、维度累计、维度每日五表；各表按键的 `TreeSet` 稳定序遍历；
   - 同一批次进度 CAS 与五表增量在同一个 Oracle 事务提交/回滚。
4. 提交失败或结果未知：引擎丢弃内存批次，进入 `RECOVERING`，先重读 Oracle 已提交位点；读取成功前不 poll、不解析、不重提。重读位点为 null 时走无位点初始化分支（本轮禁止）。

需列明的分支及本轮边界：

- **正常批次（有效且有有效时间）**：解析 `resultCode=0` 记成功，`resultCode=1`（及字符串 `"0"/"1"`）记错误；`targetTime` 优先，其次 `insertTime`，按上海本地时间归属自然日/小时；写五表并 CAS 推进位点。
- **时间缺失分支**：有效记录 `targetTime` 与 `insertTime` 均为 null/空白时，只写累计概览与维度累计，不写每日、小时、维度每日；`dualNullTimeRecords` 仅用于日志/统计；位点正常推进。
- **坏消息分支**：空消息、非法 JSON、非对象、缺少或无法分类 `resultCode`、非法时间字段等抛出 `BadKafkaMessageException`，记录告警并跳过，不计入成功/错误；若整批全为坏消息，`hasIncrements()==false`，只执行位点 CAS，不写五表；有效消息存在时坏消息也不产生计数，但位点仍推进到最后记录 offset+1。
- **缺口分支**：
  - 启动打开或运行中若库内位点 `< beginningOffset`，生产代码会以空增量调用 `commitBatch(base, beginning)` 仅条件推进位点并在日志报告跳过区间条数（不写五表）；这意味着无法补算被保留策略删除的消息。当前 `P=32,792,690` 远高于 `beginning=3,267,597`，预期不触发；**本轮申请不授权该自动跳过行为作为验收通过依据；若实际运行中 `beginningOffset` 推进超过位点，应暂停服务、保留证据并报告，等待负责人决定。**
  - `base == end` 为 `WAITING_END` 等待，不写；`base > end` 或 `start > end` 为 `OUT_OF_RANGE` 告警暂停，不写，等待人工核对。
- **无位点初始化分支（禁止触发）**：启动或恢复重读时 `CDC_STATS_KAFKA_OFFSET` 无对应行，调用 `insertIfAbsent` 以 `beginningOffset` 插入新行（`INSERT`）。本轮只读现场已存在唯一行；**本阶段及第二阶段均不授权任何 `INSERT INTO CDC_STATS_KAFKA_OFFSET`、不授权重建/删除位点行**。如检查发现位点行缺失、重复或异常，停止并报告，不得初始化。
- **启动前置分支**：bootstrap 为空、任务配置缺失/重复/非法、`ENABLED=0`、认证配置不完整、中心端或 Topic 配置不唯一/空白，均只记录安全日志并暂停消费，不创建消费者、不写库；认证/授权/配置异常停止消费线程，临时异常按 `retryBackoffMs=5000` 等有界退避重试；空 poll、等待和越界不写库。
- **迟到消息**：`targetTime`/`insertTime` 可落入历史日期，合法按历史日期更新每日/小时/维度每日（属产品预期，但会更新历史行）。
- **其他自动启动写入任务核查**：扫描当前 `backend/src/main/java` 中 `ApplicationReadyEvent`、`@Scheduled`、`CommandLineRunner`、`ApplicationRunner`、`@PostConstruct`、`@KafkaListener` 及写入 Mapper 使用点，仅发现 `KafkaStatsConsumerStartup` 在应用就绪后启动本统计消费线程；`KafkaStatsBatchService`/`KafkaStatsResultWriter` 是唯一统计写入调用链。其他写入 Mapper（如数据源/订阅配置）仅由用户调用 Controller 触发，不随应用自动启动；运行期间禁止调用任何配置写接口。未发现其他随应用自动启动的写任务。

## 6. 申请审批的写入范围、影响与运行方案

### 6.1 申请授权范围

- 目标开发库：`192.168.174.65:1521/prod.enmotech.com`，Schema/用户 `CDC`。
- 用途：批准 `LARGE-SCREEN-KAFKA-SASL-003` 第二阶段启动正式单后端/前端，由产品代码从当前唯一有效位点续跑真实消费，完成 A41～A43 及大屏页面目测/对账。
- 授权写入对象与键范围：
  - 仅任务 `TASK_CODE=LARGE_SCREEN_KAFKA_STATS`、`TOPIC_NAME=cdc.sync.server.logs.v1`、`PARTITION_ID=0` 对应的五张统计表产品增量 MERGE（包括按新日期/小时/维度键由产品 MERGE 插入新行），以及 `CDC_STATS_KAFKA_OFFSET` 中该任务/Topic/分区 0 的**唯一现有行** CAS UPDATE。
  - 明确排除：不授权 `CDC_STATS_KAFKA_OFFSET` 的 `INSERT`（无位点初始化，包括启动/恢复分支）、不授权任何其他任务代码（如 `LARGE_SCREEN_STATS`）、不授权其他表、不授权删除/清库、不授权位点单独回拨或手工重置、不授权执行 40/41/43 历史脚本、不授权手工 DML/DDL、不授权 Kafka Topic/ACL/消费组写入、不授权 ZooKeeper 写操作。
- 以现有现场为前提：当前唯一有效位点 `P=32,792,690`，`beginning=3,267,597 ≤ P < end=65,142,029`，五表快照已保存；若第二阶段启动前/运行中前提变化（位点缺失/重复/越界、配置身份异常、出现并发消费者、beginning 推进产生缺口），按任务要求停止并报告。

### 6.2 预计受影响行数与范围

- 位点行：`CDC_STATS_KAFKA_OFFSET` 固定 1 行（唯一现有行），每批执行 1 次 CAS UPDATE，反复更新该行；不新增位点行。
- 当前起始位点距离 `32,349,339` 个 offset 位置；该距离**不等同于有效消息数或统计增量行数**，因为里程包括坏消息、缺失时间记录或潜在非连续消息；本轮禁止读取消息，无法提前精确计算消息数与新增键数。
- 批次大小固定 1000（来自任务配置），若按满批估算最多约 32,350 个批次（实际因空轮询/坏消息/尾部不足会不同）。每正常批次理论上最多：
  - 累计概览：1 个键（1 行 MERGE）；
  - 每日概览：最多本批有效记录涉及的日期数（≤ min(有效数, 1000)）行 MERGE；
  - 小时概览：最多本批有效记录涉及的小时数（≤ min(有效数, 1000)）行 MERGE；
  - 维度累计：每个有效记录 2 个维度键，批次聚合后最多 ≤ min(2×有效数, 2000) 行 MERGE；
  - 维度每日：每个有效记录×日期最多 2 个维度键，批次聚合后最多 ≤ min(2×有效数, 2000) 行 MERGE；
  - 另加 1 行位点 CAS UPDATE。
- 五表基线为 1 / 5 / 16 / 3 / 12 行；随真实消息日期/小时/维度值变化，可能新增日期、小时及维度键行，或更新已有 2026-11-11/12、12-08/09/10 等历史日期行；新写入行数无法在只读阶段精确预估，以上为单批上限与预估范围。
- 持续新消息：开发 Topic 仍在写入（历史观测 `endOffset` 持续较高），追平期间 `endOffset` 可能继续增长；阶段二需持续记录同窗 beginning/end/NEXT_OFFSET 距离，区分启动时积压与实时 lag。
- 资源与负载：每批一个短事务，含 1 次 SYSDATE 查询、1 次 CAS UPDATE、若干 MERGE；批大小 1000 控制事务规模；Oracle 会承受持续小事务与批量 MERGE 的日志/undo 及行锁负载；具体吞吐受 Oracle 响应和 Kafka 可用性影响；不会执行批量 DDL/全表删除。应用为单实例单线程消费，避免同任务并发 CAS 冲突。
- 运行期限申请：建议批准本次第二阶段运行窗口为**审批后至 2026-12-15 18:00（上海时间）**，或在此前追平并完成负责人目测后提前优雅停止，以先到者为准；若到期仍未追平，按批准范围停止并保留已提交统计与位点、回传证据，不无限期运行。**如负责人希望更长/更短期限，请在审批中明确。**
- 追平后是否保留服务目测：**申请获准追平后保留后端 8080 与前端 5173 服务运行供负责人目测预览页**，直到负责人目测完成或期限届满；目测前不自行停止、不宣告验收通过。前端 5201 不启动。

### 6.3 事务、停止与恢复方案

- 未提交批次：事务内任一语句失败或 CAS 影响行数不为 1，整个事务回滚，不留下部分统计或部分位点；已提交批次不会因后续停止/异常撤销。
- 正常停止：记录后端/前端实际 PID 与日志；优先对后端发送优雅停止信号使其执行 Spring `@PreDestroy`（停止标志 + 中断工作线程 + join 5 秒 + 关闭消费者），确认线程退出、8080 端口释放；再停止 5173 前端进程；保留独立受限日志、快照和证据。停止前已提交统计与位点保持原样。
- 异常处理：若出现连续无进展、CAS 冲突、越界、认证/授权失败、缺口分支或位点/配置变化，先停止本任务消费（停止后端进程）、保留原始日志及现场证据，不反复重启、不修改 ACL/Topic/凭据/位点；若发现提交结果未知，先核对 Oracle 已提交位点与已提交批次。
- 恢复（仅另行审批）：若确需恢复，先排除并发写入；以写前快照（`/agent/cdc-config-platform-sasl003-snapshot`）与新消息/新快照对比，另行提交一致的“五表 + 位点”恢复方案并获负责人明确批准后执行；**禁止单独回拨位点、禁止使用清库脚本、禁止在未审批下手工修正五表**。
- 回滚方式：单批未提交由事务自动回滚；已提交批次无自动撤销，需按上述恢复审批处理。任何手工回滚/补偿 SQL 均不在本轮授权内。

### 6.4 第二阶段准备（批准后执行，本轮不执行）

- 启动前复查：版本/工作区、外置配置来源与权限、端口与唯一消费者、数据库身份、当前 `P` 与 Kafka beginning/end、五表快照；确认与本次一致且无授权前提变化。
- 正式后端（从项目根目录唯一实例，8080 提供 API 与消费，追加加载外置配置保留内置数据库默认配置；使用独立受限日志并记录 PID）：

```bash
java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar \
  --spring.config.additional-location=file:/agent/cdc-config-platform-config/application.yml \
  --server.address=0.0.0.0 --server.port=8080
```

- 前端（另开进程，独立受限日志，5173）：

```bash
cd frontend
npm run dev -- --host 0.0.0.0 --port 5173 --strictPort
```

- 不启动 5201；不修改防火墙或其他平台配置。第二阶段需按任务提示词记录认证/分区、按 P 定位、首次 Fetch/首批事务提交证据，约每 30～60 秒记录边界/位点/距离/速率，完成 A41～A43 对账与真实截图；负责人目测前不判 A43 全部通过。

## 7. 需负责人确认/审批事项

请对以下事项明确回复同意或调整，**收到负责人明确批准前不进入第二阶段**：

1. 是否批准上述写入范围：仅 `LARGE_SCREEN_KAFKA_STATS` 任务五表产品增量 MERGE（含新键插入）与 `CDC_STATS_KAFKA_OFFSET` 唯一现有行的 CAS UPDATE（目标开发库 `192.168.174.65:1521/prod.enmotech.com`，Schema `CDC`）？
2. 是否确认本阶段禁止触发无位点初始化 `INSERT`、缺口自动跳过（如发生则停止报告）、任何手工 DML/DDL、40/41/43 脚本、其他任务或表写入？
3. 请确认无其他部署/服务与本次共用该任务/Topic 进行并发消费（本机及当前 DB 会话未见，但无法绝对排除其他主机/外部服务；`LARGE_SCREEN_STATS` 配置行亦请确认无外部写入者）。
4. 请明确批准运行期限（建议 2026-12-15 18:00 前，或追平/目测后停止）以及是否批准追平后保留 8080/5173 服务供目测。
5. 是否授权按 6.4 的正式启动/停止方案执行第二阶段 A41～A43；以及异常停止与恢复须另行审批的约定。

```text
APPROVAL_CHECKLIST
database_write_status=PENDING_APPROVAL
scope=five_stats_tables_incremental_merge_plus_existing_offset_cas
forbidden=offset_insert,manual_dml_ddl,gap_skip_auto_acceptance,other_tasks_tables,40_41_43_scripts
snapshot_dir=/agent/cdc-config-platform-sasl003-snapshot
snapshot_checksum_manifest=/agent/cdc-config-platform-sasl003-snapshot/SHA256SUMS.txt
approval_files=docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/APPROVAL.md,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/WRITE-SQL.sql
```
