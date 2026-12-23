# LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001 真实环境只读预检与执行审批材料

- 日期：2026-12-24
- 分支：`develop`
- 登记提交：`36d922f73378da25c1869d3e6512dcda4c833ce9`
- 基准提交：`b6e123ea3917bde627fb25648c5e78005e670d21`

> 本文件是真实开发环境只读预检结果与后续执行的审批材料。**最高状态为“准备完成、待执行审批”**；除只读预检外，本轮未执行任何数据库写入、消息投递、服务启停、进程终止、资源清理、暂存、提交或推送。文中所有执行命令、SQL、Topic 创建与消息投递、进程强杀、服务启动均为**待批计划**，不构成执行授权，也不继承历史授权。[任务提示词](../../prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001.md)

## 1. 现场与只读预检结果

### 1.1 Git 与任务现场

| 项目 | 结果 |
|---|---|
| 分支 | `develop` |
| 预检开始前 HEAD | `36d922f73378da25c1869d3e6512dcda4c833ce9` |
| 工作区 | 仅既有 `M .claude/settings.local.json`，本轮未读取、修改、复制或暂存 |
| 远端同步 | 按提示词从基准提交安全快进至登记提交，登记提交为实时 `origin/develop`，唯一父提交为基准，差异仅本提示词和大屏 README |
| 本轮仓库变更 | 仅新增本文件；未修改其他文件、验收状态或基线 |

### 1.2 工具、进程与端口

| 检查项 | 结果 |
|---|---|
| 基础工具 | `git`、`claude`、JDK 8（`1.8.0_202`，`/usr/java/latest`）、Maven `3.8.8`（`/usr/local/maven`）、SQL*Plus `19.0.0.0.0`（`/opt/oracle/instantclient`）、Node `v24.17.0` 可用 |
| 项目进程 | 未发现项目后端、前端、Vite、Maven 或 Spring Boot 运行进程 |
| 端口 `8080`、`5173` | 均未监听 |
| 健康检查/Dashboard | 因服务未运行，未请求健康检查和 Dashboard；未拉起任何服务，未沿用旧 PID |
| 浏览器工具 | 既有 Chrome、Firefox 与 Chromium 缓存存在；A63 执行仍需单独服务启动及浏览器授权 |
| 受限证据 | 预检输出保存在仓库外独立受限工作区，目录 `0700`、文件 `0600`；未读取或输出凭据、完整配置、消息体、原始日志或敏感端点 |

### 1.3 Oracle 开发库 CDC（只读）

连接身份：`SESSION_USER`、`CURRENT_SCHEMA`、`CURRENT_USER` 均为 `CDC`，使用批准的内网开发库只读查询。

- `CDC_STATS_TASK_CONFIG` 存在，共 8 列：`TASK_CODE VARCHAR2(64) NOT NULL`、`TASK_NAME VARCHAR2(128) NOT NULL`、`ENABLED NUMBER(1,0) DEFAULT 1 NOT NULL`、`CREATE_TIME DATE DEFAULT SYSDATE NOT NULL`、`UPDATE_TIME DATE DEFAULT SYSDATE NOT NULL`、`UPDATED_BY VARCHAR2(64)`、`BATCH_SIZE NUMBER(9,0) DEFAULT 5000`、`FLUSH_INTERVAL_SECONDS NUMBER(9,0) DEFAULT 60`。
- 约束：主键 `PK_CDC_STATS_TASK_CONFIG`、`CK_CDC_STATS_CFG_ENABLED CHECK (ENABLED IN (0, 1))` 及非空检查；两数值列无范围 CHECK。列注释与批准口径一致（含范围、默认、兜底、重启生效）。
- 当前任务行：`LARGE_SCREEN_KAFKA_STATS`，`ENABLED=1`、`BATCH_SIZE=1000`、`FLUSH_INTERVAL_SECONDS=60`，创建/更新时间为 `2026-12-09 16:31:49`，`UPDATED_BY='ACCEPTANCE-R3-P2'`。
- 中心端与 Topic 来源：`CDC_SERVER` 1 行，`SERVER_ID='Server001'`；`CDC_SERVER_CONFIG` 中 `CONFIG_KEY='server-log-topic-name'` 的值唯一为 `cdc.sync.server.logs.v1`。
- 位点：`CDC_STATS_KAFKA_OFFSET` 中 `LARGE_SCREEN_KAFKA_STATS` / `cdc.sync.server.logs.v1` / 分区 `0`，`NEXT_OFFSET=169546828`，`UPDATE_TIME=2026-12-22 12:19:34`。
- 汇总行数：五表合计 88 行，`CUMULATIVE=1`、`DAILY=11`、`DIM_CUMULATIVE=3`、`DIM_DAILY=24`、`HOURLY=49`；按任务仅 `LARGE_SCREEN_KAFKA_STATS`。
- 其他结构：`CDC_DATA_SOURCE`、`CDC_PROBE` 存在；`CDC_SERVER`（4 列，主键 `PK_CDC_SERVER`）与 `CDC_SERVER_CONFIG`（6 列，主键 `PK_CDC_SERVER_CONFIG`，`IS_EDITABLE CHAR(1) DEFAULT 1`，`CONFIG_VALUE VARCHAR2(64)`）元数据已核对。

### 1.4 Oracle 隔离账号 LSA03TR01（只读）

| 检查项 | 结果 |
|---|---|
| 身份 | `SESSION_USER`、`CURRENT_SCHEMA`、`CURRENT_USER` 均为 `LSA03TR01`，账号 `OPEN`，创建于 `17-DEC-26` |
| 对象归属 | 仅 6 张表、7 个索引；六表 OWNER 均为 `LSA03TR01`；无配置表、无同义词或越权对象 |
| 配置表 | `CDC_STATS_TASK_CONFIG`、`CDC_SERVER`、`CDC_SERVER_CONFIG` 在隔离 Schema 中均不存在（配置表计数 `0`） |
| 行数 | `CUMULATIVE=6`、`DAILY=6`、`DIM_CUMULATIVE=18`、`DIM_DAILY=18`、`HOURLY=10`、`KAFKA_OFFSET=9`；汇总合计 58 行 |
| 位点 | `LSA03TR01_T01=20`、`T02=3`、`T03=0`、`T04=0`、`T05=4`、`T06=4`、`T07=3`、`T08A=9`、`T08B=12` |
| 汇总按任务 | `T01=13`、`T05=12`、`T06=12`、`T07=7`、`T08A=7`、`T08B=7`；`T02～T04` 仅位点行，与历史一致 |
| 约束/索引 | 六表约束全部 `ENABLED/VALIDATED`；`CDC_STATS_DIM_DAILY` 含非唯一索引 `IDX_CDS_DIM_DA_TYPE_DATE`，其余为唯一主键索引 |
| 与 R8 终态对比 | 9 行位点、58 行汇总、T08A/T08B 位点 9/12，完全一致，无漂移 |

### 1.5 Kafka、ZooKeeper 与业务 Topic（只读）

| 项目 | 结果 |
|---|---|
| 集群与 Broker | 批准的单一开发 Kafka Broker；K1 记录的 `clusterId` 与本次只读元数据探针返回一致 |
| K1 归属 | K1 RUN_ID `K1_20261223_133130_c59a`；8 个 Topic 的归属文件均存在，Topic ID 与创建时间已核对（见下表） |
| 分区/保留范围 | 8 个 Topic 均为分区 `0`、单分区；起点均为 `0`；末端依次为 `20、6、3、3、4、4、3、12`，消息数一致，合计 55，与 R8 末端完全一致，无边界漂移 |
| 工具缺口 | R8 `KafkaReadOnlyProbe` 硬编码 `expectedLatest` 且 T08 期望为 6（当前实际 12），按提示词不得编译、修改工具，本轮未使用该工具；改用既有 `KafkaStateProbe` 获取实时边界，并只读核对 K1 归属与描述记录，未重新获取实时 Topic ID（如实记录缺口） |
| 业务 Topic | `cdc.sync.server.logs.v1`：分区 `[0]`，`BEGINNING_OFFSET=3267597`、`END_OFFSET=186537238`；已保存位点 `169546828` 位于可读区间内，落后 `16990410`；仅读取元数据与边界，未拉取正文、未加入消费组、未提交位点 |
| ZooKeeper | 只读连接成功；`/bsoft-cdc/clients` 为 `[hosp-012]`；根节点为 `[zookeeper, bsoft-cdc, kafka]`；未修改任何节点 |

| Topic | 分区 | earliest | latest | K1 归属 Topic ID |
|---|---:|---:|---:|---|
| `cdc.a03tr01.t01` | 0 | 0 | 20 | `eCdXyrgNTuqSXhkEZCVfKQ` |
| `cdc.a03tr01.t02` | 0 | 0 | 6 | `sppc76VmSM2Sp_dW2OpfhA` |
| `cdc.a03tr01.t03` | 0 | 0 | 3 | `W5c6jYHCRt6KzMOvbUO51w` |
| `cdc.a03tr01.t04` | 0 | 0 | 3 | `RsvyQQK1QxCDn6HnSzWXOQ` |
| `cdc.a03tr01.t05` | 0 | 0 | 4 | `wsOz7tbjQASQX1URdkjzNA` |
| `cdc.a03tr01.t06` | 0 | 0 | 4 | `tIPkTNB5S7OckNXr0eNQzQ` |
| `cdc.a03tr01.t07` | 0 | 0 | 3 | `8uhhn1sPQFirpsSIvDR0rw` |
| `cdc.a03tr01.t08` | 0 | 0 | 12 | `meWAYY33QJKuyuV6mRsNuQ` |

### 1.6 预检结论

1. 隔离库 `LSA03TR01` 六表现场与 R8 终态一致，可安全作为后续夹具写入目标，但**当前不具备加载真实任务配置的条件**：隔离 Schema 没有 `CDC_STATS_TASK_CONFIG`、`CDC_SERVER`、`CDC_SERVER_CONFIG`，而真实加载器、启动入口与 Topic 解析器只读这三张表；既有 `A03ItSpringConfig` 也刻意不装配加载器、Topic 解析器、启动入口和配置表 Mapper。不能因为六表存在就认为隔离服务已具备启动条件。
2. 开发 CDC 配置、Topic 来源、位点与汇总行均只读核对完成；本轮未修改 CDC 任何对象或数据，后续方案优先继续不触碰 CDC 配置与业务数据。
3. 应用服务当前均未运行，A63 无现成页面/接口可读；后续需单独服务启停与浏览器授权。
4. Kafka K1 八 Topic 归属及边界无漂移；业务 Topic 已保存位点在可读边界内，可读但当前不消费。

## 2. 可复用证据、缺口与阻塞

### 2.1 A49/A50/A60/A63 证据复用与缺口

| 验收项 | 可复用证据 | 缺口（本轮仍保留） |
|---|---|---|
| A49 | 离线 `KafkaStatsConfigLoaderTest` 全部边界/告警/拒绝语义；`A03ExternalConfigLoaderTest`；开发 CDC 列定义、约束、注释与配置行事实；参考 [TEST-ADAPT 证据](../LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md) 与 [CLOSEOUT 证据](../LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001/EVIDENCE.md) | 隔离库列定义/注释/可空/无范围 CHECK、省略列默认、显式 NULL、存储舍入、真实启动日志（WARN 一次、INFO、多轮 poll 不重复）、不回写、开关与真实启动均未执行 |
| A50 | 离线 `KafkaStatsConfigLoaderTest` 停用配置加载语义；开发配置基线事实；离线引擎定时与续读语义 | 运行中 5000/60→1000/120、重启生效、poll 上限与实际返回量、开关 0/1 重启不启动/按库内位点续读，均无真实执行证据 |
| A60 | R6 T06 正常关闭后新引擎从已提交位点续读；R8 T08A/T08B 正常关闭重启与未提交区间重放；离线 `KafkaStatsConsumerEngineTest` 正常关闭不强制提交断言；[A03 审批材料](../LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md) 的独立连接/账本设计 | 无操作系统级强制终止（SIGKILL）真实记录；无多批未提交强杀后从 P 重放与提交完成后强杀从 Q 续读的独立账本/五表核对；无强杀专用子进程工具 |
| A63 | 2026-12-22 展示实现接受记录（仅页面呈现背景）；[DEV-RUNTIME 报告](../LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md)（仅后端运行观察，未启动前端）；迁移五表零差异背景 | A63 全部核心对照缺失：首次加载、60 秒刷新、隐藏暂停与恢复、更新时间、零值、失败保留与恢复、五表/历史快照/Dashboard/页面口径对照、无新配置入口、日志查询与 Topic 来源不变 |

取消项 A62 真实并发专项实测、A64 新旧版本性能对照按负责人决定不纳入本方案，也不记为通过；不重跑 T01～T08，不重复已完成的离线测试、迁移或历史任务。

### 2.2 阻塞与待确认事项（不申请笼统执行授权）

| 编号 | 阻塞/待确认 | 影响 | 最小必要准备/需要决策 |
|---|---|---|---|
| B1 | 隔离环境无配置夹具表与配置行 | A49/A50 无法在隔离环境走真实加载器/启动入口/Topic 解析路径 | 待批在 `LSA03TR01` 创建三张配置夹具表并种子 1 行配置；不触碰 CDC |
| B2 | 缺少真实执行工具 | 现有 A03 Spring 配置未装配真实加载器/启动/Topic 解析；无进程启动/强杀驱动；无新 Topic 管理辅助（现有 `A03KafkaAdminIT` 硬编码 8 个 K1 Topic） | 待批新增独立测试侧最小文件（见 §3、§5），不修改生产代码、`pom.xml`、正式配置或基线；后续还需编译/测试授权 |
| B3 | Kafka 新 Topic 创建、归属记录与合成消息投递未授权 | A50/A60 需要专用可控消息量；不得污染 K1 八 Topic 或业务 Topic | 待批创建 3 个专用 Topic（见 §5.1），按单分区、单副本、新归属 RUN_ID 记录；不可逆，需单独确认 |
| B4 | 进程强制终止未授权 | A60 需要 SIGKILL 专用隔离子进程 | 待批仅对专属 worker 精确 PID 执行 `kill -9`/`Process.destroyForcibly()`；不得操作业务进程 |
| B5 | A63 服务启停与浏览器未授权，且当前无运行服务 | A63 无法采集真实页面/接口证据 | 待批启动后端/前端并保持运行供负责人验收；推荐先用 Kafka 禁用运行参数避免业务消费写入；服务停止命令与 PID 留档 |
| B6 | A63“相同输入提交后五表/Dashboard 更新”缺少安全可观察条件 | 仅当前已提交快照无法验证新提交后的更新时间/刷新变化 | 需负责人选择：允许正常开发后端消费业务 Topic（存在大量积压、位点推进与统计写入，风险大）或批准其他受控最小数据条件；本轮将该范围标为阻塞，不申请笼统授权 |
| B7 | 日志查询默认停用配置 | 运行态只能验证默认停用状态与路由/菜单未变 | 不修改 `CDC_LOG_QUERY_ENABLED`；如需启用日志查询功能验证，另批决策 |
| B8 | 约束禁止的非法输入无法在真实库写入 | `ENABLED=NULL/2`、重复任务码受 PK/NOT NULL/CK 阻止；不得拆约束 | 沿用离线加载器证据与真实字典约束核对；保留“真实库非法写入未执行”的缺口 |
| B9 | A63 零值自然样本尚未在预检确认 | 页面零值展示可能缺少真实样本 | 执行时先读取真实 Dashboard 响应/五表；若自然无零值，记录为缺可观察条件或另批受控数据，不用模拟页面替代 |
| B10 | Kafka 只读探针工具不足 | R8 探针硬编码旧边界，无法复用；新 Topic 缺少现成管理/实时 ID 核对辅助 | 如实记录边界漂移检查通过；后续新 Topic 管理需新增最小测试辅助或另行授权工具扩展，本轮不编译/修改 |

## 3. 待批最小执行方案

通用原则：仅使用批准的内网开发目标与受限凭据；所有隔离工作区目录 `0700`、文件 `0600`；不输出凭据、完整配置、原始日志、消息正文或敏感端点；身份、归属、边界任一不符立即停止并保留现场，不自动清理。以下所有步骤均为待批计划。

### 3.1 A49/A50 配置生效与运行时参数

#### 3.1.1 真实代码路径与当前结论

- 加载器：`KafkaStatsConfigLoader.load()` 固定 `TASK_CODE='LARGE_SCREEN_KAFKA_STATS'`，通过 `StatsTaskConfigMapper` 查询 `CDC_STATS_TASK_CONFIG` 唯一行，校验缺行/重复/开关空或非 0/1；对 `BATCH_SIZE`、`FLUSH_INTERVAL_SECONDS` 按批准范围兜底，每个调整字段加载时 `WARN` 一次，随后 `INFO` 记录任务、开关和生效值，不回写。固定提交源码定位：`backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/config/KafkaStatsConfigLoader.java:17-101`。
- Topic 解析：`KafkaStatsTopicResolver.resolveTopic()` 从 `CDC_SERVER` 取唯一 `SERVER_ID`，再按该 ID 与 `CONFIG_KEY='server-log-topic-name'` 从 `CDC_SERVER_CONFIG` 取唯一、非空白 Topic。固定提交定位：`backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/config/KafkaStatsTopicResolver.java:29-63`。
- 启动入口：`KafkaStatsConsumerStartup.startIfConfigured()` 在 `ApplicationReadyEvent` 调用；关闭/未配置/配置异常时安全记录并暂停；`ENABLED=0` 时 INFO 后不启动消费；启用时创建真实引擎并启动单 daemon 线程 `large-screen-kafka-stats`，日志包含任务、开关、Topic、分区、批量、间隔。固定提交定位：`backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerStartup.java:96-169`。
- 结论：隔离库当前缺少三张配置表，且既有 A03 上下文未装配加载器/启动/解析器，**不能直接加载真实配置**。最小方案是在 `LSA03TR01` 自身 Schema 建立与开发库目标定义一致的配置夹具表，并用新增测试侧最小上下文装配真实加载器、真实 Topic 解析器、真实启动入口和真实引擎；不修改 CDC 业务配置。

#### 3.1.2 最小新增测试文件范围（本轮不实现）

新增文件均位于 `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/`，不改生产代码、`pom.xml`、正式配置或既有 A03 文件：

| 文件（拟新增） | 职责 |
|---|---|
| `LSVAL01IsolatedContext.java` | 非 Web 最小 Spring 上下文：Hikari 仅连接 `LSA03TR01`（复用受限配置并断言账号/库）、六张统计表 Mapper + `StatsTaskConfigMapper`/`CdcServerMapper`/`CdcServerConfigMapper`、真实 `KafkaStatsConfigLoader`、真实 `KafkaStatsTopicResolver`、真实 `KafkaStatsConsumerStartup`、真实 `KafkaStatsBatchService`/`KafkaStatsResultWriter`、真实解析器/聚合器、可记录配置与 poll 切片的真实消费者工厂（复用/包装 `A03CountingConsumerFactory` 语义，强制无 `group.id`、禁用自动提交与自动建 Topic） |
| `LSVAL01ConfigMatrixIT.java` | 单进程真实连接隔离库：按批准 SQL 更新隔离配置行，调用真实加载器，捕获脱敏日志事件并核对存储值、NULL、舍入、上下限、WARN 次数、INFO、生效值与不回写 |
| `LSVAL01A49A50Worker.java` | 进程主入口，模式 `A49-startup` / `A50-runtime` / `A50-disabled` / `A50-resume`；通过真实 Spring 启动事件走真实加载器/Topic 解析/启动入口/引擎；写入脱敏进度标记与受限证据，不输出消息正文与配置 |
| 独立前端结果核对 | 若 A03 既有独立连接/账本类可参数化任务码/Topic 则直接复用；否则新增最小只读核对辅助（独立物理连接、`SET TRANSACTION READ ONLY`、断言 `LSA03TR01`），不改既有 A03 文件 |

#### 3.1.3 A49 参数与日志核对计划

1. 写入前先执行只读守卫：确认隔离库身份 `LSA03TR01`、库 `PROD`、三张配置夹具表不存在、CDC 目标定义与注释/约束与预检一致；保存 T01～T08 既有行快照。
2. 按 §4.3 创建隔离夹具表（待批），按 §4.4 种子 1 行任务配置与 1 组中心端/Topic 配置；专用 Topic 为 `cdc.lsval01.a50`。
3. 分别核对真实数据库定义：列类型/可空/默认值/注释/无范围 CHECK/主键/ENABLED 检查约束（只读字典查询，不影响数据）。
4. 默认值与存储：先以省略 `BATCH_SIZE`、`FLUSH_INTERVAL_SECONDS` 的 INSERT 创建任务行，查询存储值应为 `5000/60`；再显式更新为 `NULL/NULL`，查询仍为 NULL；分别更新 `BATCH_SIZE=100.2` 与 `100.8`，查询 Oracle 存储值为 `100` 与 `101`（按存储值校验）。
5. 边界矩阵（参数化 UPDATE 每次影响 1 行，值列表见 §4.5）：批量按 `NULL、-1、0、1、99、100、1000、10000、10001、999999999`；间隔按 `NULL、-1、0、9、10、60、3600、3601、999999999`；调用真实加载器核对每个调整字段 WARN 恰好一次、字段/原值/范围/生效值齐全；正常值无告警；INFO 含任务、开关和两个生效值且无凭据；核对存储原值未被回写。
6. 真实启动复核：对代表性状态执行真实启动入口（省略列默认、双 NULL、单项异常如 `99/120`、双项异常如 `10001/3601` 或 `NULL/NULL`）；确认任务可启动、消费者配置的 `max.poll.records` 与启动 INFO 等于生效值；真实计时以 A50 的 60→120 场景实测，其余超长边界只核对加载值/启动属性，不等待 3600 秒。多轮 poll 场景在偏移位于专题末端时运行多个空轮，确认 WARN 不重复、INFO 仅一次、位点不推进、无汇总写入。
7. 缺行核对：删除隔离任务配置行后执行真实加载/启动，确认安全拒绝、不启动消费、不推进位点；随后按批准 SQL 恢复该行。
8. 约束禁止输入：`ENABLED=NULL`（NOT NULL）、`ENABLED=2`（CHECK）、重复 `TASK_CODE`（PK）不在真实库写入或拆约束，沿用离线 `KafkaStatsConfigLoaderTest`/`A03ExternalConfigLoaderTest` 证据并记录真实库缺口。
9. 不回写核对：每次加载/启动后执行只读 SELECT 比对任务行存储值、时间戳与 NULL 状态；除批准 SQL 显式修改外不得变化。

#### 3.1.4 A50 运行中改配置、重启生效、开关与续读计划

前置：`cdc.lsval01.a50` 为新建专用 Topic（单分区 0），初始空；隔离任务行 `ENABLED=1、BATCH_SIZE=5000、FLUSH_INTERVAL_SECONDS=60`；位点行 `LARGE_SCREEN_KAFKA_STATS`/`cdc.lsval01.a50`/0 种子为 `0`；五表无该任务行；保存 T01～T08 快照。

1. **阶段一：5000/60 运行时改配置不热生效**
   - 向 `cdc.lsval01.a50` 投递首批 1,200 条确定性合成消息（offset 0～1199，格式沿用已有 `A03TestMessages` 成功/业务错误/坏消息样例，不投递到 K1/业务 Topic），记录回执。
   - 启动 `A50-runtime` worker；记录启动 INFO `batchSize=5000 interval=60`；消费者配置 `max.poll.records=5000`；记录实际 poll 切片及待提交总量：1,200 条在 60 秒到期前全部进入待提交，待处理量 >1000 且单次 poll 不超过 5000，从而区分“poll 上限 5000”与“实际返回量”。
   - 在首次提交期限前（由测试驱动器在确认已 poll 且位点仍为 0 后）执行隔离配置 UPDATE 为 `BATCH_SIZE=1000、FLUSH_INTERVAL_SECONDS=120`。原实例仍应按旧 60 秒计时提交（记录启动到提交约 60 秒、无重新加载日志），并提交 `NEXT_OFFSET=1200`；用独立只读连接核对位点与五表结果。正常关闭该 worker（不以正常关闭替代 A60 强杀）。
2. **阶段二：开关 0 重启不启动消费**
   - UPDATE `ENABLED=0`；启动 `A50-disabled` worker；核对停用日志、消费者会话数 0、poll/解析/提交计数均 0、位点保持 1200、五表不变；正常关闭。
3. **阶段三：恢复 1 重启按库内位点续读并验证新批大小/间隔**
   - 向同一 Topic 追加第二批 1,200 条（offset 1200～2399，Topic 总计 2,400 条，达到授权上限）；UPDATE `ENABLED=1`（保持 `1000/120`）。
   - 启动 `A50-resume` worker；核对启动 INFO 为 `1000/120`；从库内 `1200` 续读而非重读 0～1199；消费者配置 `max.poll.records=1000`；实际 poll 切片记录（首次 1,000、余 200；若 Kafka 返回切片更小则记录实际值并断言累计与上限）；约 120 秒到期提交至 `NEXT_OFFSET=2400`。
   - 独立只读连接核对位点 2400、五表与独立账本（2,400 条输入）逐键逐值一致，无漏记、无重复合并（0～1199 未被再次累计）；正常关闭。
4. 全程核对 T01～T08 隔离任务行与 `cdc.a03tr01.*` 边界不变；不改变 CDC 配置。

### 3.2 A60 隔离子进程异常终止与恢复

#### 3.2.1 最小新增测试文件范围（本轮不实现）

| 文件（拟新增） | 职责 |
|---|---|
| `LSVAL01A60Worker.java` | 独立进程主入口；参数仅接受批准的隔离账号受限配置、任务码、Topic；断言 Oracle 身份与 Kafka 归属后装配真实 `KafkaStatsConsumerEngine`、真实 Spring 事务 `KafkaStatsBatchService`、真实五表 Mapper、真实解析/聚合与真实 Kafka Consumer（无 `group.id`、禁用自动提交、`auto.offset.reset=none`、`allow.auto.create.topics=false`、`max.poll.records=100`）；使用真实时钟与 `Thread.sleep`，不安装强制提交关闭钩子；输出脱敏启动/进度/提交标记 |
| `LSVAL01A60LauncherIT.java` | 拉起/监控/终止专属 worker；记录 PID、主类与唯一标记、`/proc/<pid>/cmdline` 校验、Oracle 会话/身份核对；用 `ProcessBuilder` + `destroyForcibly()`（或精确 PID `kill -9`）实施强杀；独立连接确认终止前后状态；限制进程数并拒绝宽泛 `pkill/killall` |
| `LSVAL01KafkaAdminIT.java` + `LSVAL01TopicOwnership.java` | 新 Topic 专用最小管理/归属辅助；仅允许精确三个新 Topic 的 describe/create；创建前验证不存在、无同名归属文件；记录 clusterId/topicId/runId/createdAt 到受限目录；不修改既有 A03 管理类 |

#### 3.2.2 进程身份、账号、任务码、Topic 与资源

- 隔离账号：仅 `LSA03TR01`；worker 与 launcher 均断言 `DB_NAME=PROD`、`SESSION_USER=CURRENT_SCHEMA=CURRENT_USER=LSA03TR01`，禁止连接到 `CDC` 或其他 Schema。
- 进程身份：worker 在开始任何消费前输出唯一标记（主类 + 本次运行标识 + 任务码），并记录 JVM PID；launcher 核对 `/proc/<pid>/cmdline` 含该标记与 `LSVAL01A60Worker`、进程唯一、无其他 worker 匹配；只对确认后的精确 PID 执行强杀；Oracle 侧仅查看 `LSA03TR01` 会话，不干扰既有会话。
- 任务码与 Topic（均为本任务独占）：
  - `LSVAL01_A60P` → `cdc.lsval01.a60p`（分区 0），`batchSize=100`、`flushIntervalSeconds=60`。
  - `LSVAL01_A60Q` → `cdc.lsval01.a60q`（分区 0），`batchSize=100`、`flushIntervalSeconds=60`。
- Kafka Consumer 仅分配对应 Topic 分区 0，不加入消费组、不提交 Kafka 位点；新 Topic 创建前执行只读 describe 校验不存在同名冲突，创建后记录归属文件并校验 Topic ID，禁止自动建 Topic。

#### 3.2.3 场景与判定

**场景 P：多批未提交后强杀，从 P 重放**

1. 复位 `LSVAL01_A60P`：删除该任务码在五表与位点表的既有行（仅精确任务码，不动 T01～T08）；位点表插入 `(LSVAL01_A60P, cdc.lsval01.a60p, 0, 0, SYSDATE, SYSDATE)`；Topic 已有 300 条确定性合成消息（offset 0～299，批次 100，可形成至少 3 个非空 poll）。
2. 启动 `A60P-e1` worker；待脱敏进度标记显示已累计至少 2 个非空 poll（批量 100，待提交量 ≥200）且未到 60 秒提交期限；独立只读连接确认数据库位点仍为 `0`、五表该任务 0 行。
3. 核对 PID/身份后对 `A60P-e1` 执行一次 SIGKILL；确认进程异常退出且已消失；独立连接再次确认位点仍 `0`、五表 0 行（未提交增量未落库）。
4. 重启 `A60P-e2`（同任务/同 Topic）；其从数据库 `0` 重放 0～299；等待 60 秒到期提交 `NEXT_OFFSET=300`；独立只读连接核对五表与独立账本（300 条）逐键逐值完全一致，无漏、无重；记录已提交后正常收尾停止（不替代强杀证据）。

**场景 Q：提交完成后强杀，从 Q 续读**

1. 复位 `LSVAL01_A60Q`：清理精确任务码行、位点种子 `0`；Topic 初始 300 条消息（offset 0～299）。
2. 启动 `A60Q-e1`；等待 60 秒到期完成提交；**在确认提交后**用全新的独立物理连接（首条 `SET TRANSACTION READ ONLY`，断言 `LSA03TR01`）读取并确认位点 `NEXT_OFFSET=300`、五表与独立账本（300 条）一致；只有独立连接确认后才执行强杀。
3. 核对 PID/身份后对 `A60Q-e1` 执行一次 SIGKILL；确认进程死亡；独立连接再次确认位点 300 与五表已提交结果保持；随后向 `cdc.lsval01.a60q` 追加 100 条消息（offset 300～399，Topic 总计 400 条，达到上限），记录回执。
4. 启动 `A60Q-e2`；从库内 `300` 续读，断言实际 poll offsets 均 ≥300（不重读 0～299）；等待 60 秒到期提交 `NEXT_OFFSET=400`；独立只读连接核对五表与 400 条独立账本一致，0～299 增量未被重复累计，300～399 增量恰好生效一次。

**历史保护与收尾**：A60 前后分别独立只读快照核对 `LSA03TR01_T01～T08B` 六表逐键逐值差异必须为 0；核对 K1 八 Topic 边界保持 `20、6、3、3、4、4、3、12` 且未追加消息；不停止、不操作系统业务进程；强杀仅针对专属 worker 的已确认 PID；任一场景失败即停并保留全部资源与证据，不清理、不自动重试。

### 3.3 A63 真实浏览器 Dashboard、五表与刷新对照

#### 3.3.1 现状与最小条件

- 当前无后端/前端运行（8080/5173 未监听），本轮未启动；现有证据仅展示视觉背景与后端写观察背景，不覆盖 A63 核心。
- 执行前需单独批准：
  1. 构建后端/前端并启动服务，绑定外部可访问地址；记录 PID/日志、本机健康检查与用户 URL（按要求使用主机 `192.168.174.70` 和实际端口/路径，主要页面 `/large-screen`）；保留服务直至负责人完成验收或明确要求停止；给出停止命令；不擅自修改防火墙/代理/网络配置。
  2. 真实浏览器（既有 Chrome/Chromium 工具）访问；外部访问需实际核验并如实标注边界，不得仅本地成功即宣称外部可达。
- **推荐无业务写入阶段（Tier 1）**：后端使用现有开发配置启动，但通过命令行运行参数显式关闭 Kafka 统计消费（覆盖 `cdc.kafka.bootstrap-servers` 为空），不修改仓库/外部配置文件；启动日志应显示未配置并暂停消费，确保不消费 `cdc.sync.server.logs.v1`、不写 CDC 统计表。前端 `npm run dev` 启动并以真实浏览器访问。该阶段只读 CDC 用于验证页面、接口、五表口径、刷新、失败保留等。
- **新提交观察（Tier 2，阻塞 B6）**：若必须验证“相同输入提交后五表/Dashboard 更新时间”变化，需新的可观察数据条件。方案一：批准真实开发后端按正常配置启动并消费业务 Topic（将从已保存位点 `169546828` 继续，当前可读末端 `186537238`，潜在消费量约 1699 万条且会推进业务位点与写 CDC 汇总，风险大、消息数无法用当前机制预先小幅封顶）；方案二：批准其他受控最小数据条件（如需写入 CDC 统计表须另行给出精确 SQL、影响行数、恢复方式并单独审批）。本轮不把该范围并入笼统授权，保留为阻塞。

#### 3.3.2 计划核对内容（真实浏览器 + 独立只读数据库快照）

1. **基线快照**：采集并保存（受限目录）隔离/CDC 相关只读快照：CDC 五表 `LARGE_SCREEN_KAFKA_STATS` 全部行逐键逐值、位点、配置行、`CDC_SERVER_CONFIG` Topic 来源；同时记录历史参考快照（既有文档/受限证据）。执行前 T01～T08 及当前 CDC 数据不修改。
2. **首次加载**：新开浏览器页面访问 `/large-screen`；核对 loading→ready、`GET /api/large-screen/dashboard` 返回 HTTP 200/code 200、DOM 数据填充，页面展示指标与响应 `data` 一致；记录初始更新时间。
3. **五表与 Dashboard/页面口径**：用独立只读 SQL 连接断言 `LSA03TR01`/CDC 只读，按契约从五表聚合（累计、今日、七日、分时、源/目标维度、列表）与 Dashboard 响应逐项比对；核对 `dataUpdateTime` 等于累计概览更新时间；页面展示值与响应/五表一致；核对源库/目标库统计以同一快照为准。
4. **60 秒刷新**：页面保持可见，记录 `/dashboard` 请求间隔约 60 秒至少 2 次；验证请求成功时页面按新响应更新（在 Tier 1 数据不变时更新时间保持且无异常/无重复累计）；核对刷新不改变五表/位点。
5. **隐藏暂停与恢复**：通过真实浏览器标签页切换使页面进入 hidden，等待超过一个刷新周期，确认隐藏期间不发起新轮询（仅可能有进行中请求）；切回可见后确认立即刷新一次并恢复 60 秒周期；记录请求时间线。
6. **失败保留与恢复（不制造业务故障）**：仅通过浏览器层网络拦截/中止对 `/dashboard` 的请求：首次加载失败场景验证错误态与后续恢复加载；已有快照后失败场景验证保留旧快照并显示 stale 提示，解除拦截后下一次刷新成功清除 stale 并恢复更新时间显示。不得通过停止服务、写坏数据或业务故障制造失败。
7. **零值**：从真实响应/页面查找实际零值指标（如无错误量、空列表等）；核对页面零值格式化与列表空态；若当前真实数据不存在自然零值样本，记录缺口与最小条件（需受控数据，另行审批），不以模拟替换。
8. **无新配置入口**：对照登记提交核对菜单与路由：`frontend/src/config/menu.ts` 仅原有配置管理 4 项与运行监控项，`/large-screen` 为独立新标签页入口；`frontend/src/router/index.ts` 无新增配置页面/菜单；运行态检查页面菜单 DOM 与 API 路由无新配置入口。
9. **日志查询、Topic 来源不变**：静态核对 `LogQueryController`、前端 `/monitor/log-query` 路由与菜单、`KafkaStatsTopicResolver` 与 `LargeScreenMapper` 未变更；运行态在默认 `CDC_LOG_QUERY_ENABLED=false` 下读取 `/api/log-query/status` 并核对页面/菜单仍存在但按配置停用，不擅自启用；只读核对 CDC_SERVER_CONFIG 中 `server-log-topic-name` 仍为 `cdc.sync.server.logs.v1`，大屏统计 Topic 来源路径未变。
10. **对照记录**：保存脱敏结果（接口字段摘要、DB 五表计算结果、请求时间线、页面截图/目测记录由负责人转交或受限目录保存；不提交原始日志/消息体/凭据/敏感端点）。

## 4. 数据库操作清单（CLAUDE.md §12）

### 4.1 目标、目的、影响与恢复总览

| 包/操作 | 目标 | 目的 | 影响范围/行数上限 | 风险 | 恢复方式 |
|---|---|---|---|---|---|
| DB-LSVAL-FIXTURE-DDL（待批） | 隔离 Schema `LSA03TR01` 自身 | 创建 `CDC_STATS_TASK_CONFIG`、`CDC_SERVER`、`CDC_SERVER_CONFIG` 夹具表 | 新建 3 表；DDL 隐式提交，影响元数据；不触碰 CDC | DDL 不可回滚；对象名与业务同名但仅隔离 Schema；误连其他 Schema 风险 | 保留现场；后续如清理需单独授权 `DROP TABLE`；执行前强制身份断言 |
| DB-LSVAL-FIXTURE-SEED（待批） | `LSA03TR01` 三张夹具表 | 种子 1 个任务配置行、1 个中心端、1 条 Topic 配置 | INSERT/DELETE/UPDATE 各 ≤1 行；仅隔离夹具表 | 重复执行引起唯一约束或重复行；配置错误影响启动 | 按精确 `TASK_CODE`/`SERVER_ID`/`ID_SERVER_CONFIG` 恢复/重建快照；禁止影响 T01～T08 任务码 |
| DB-LSVAL-A49-A50（待批） | `LSA03TR01.CDC_STATS_TASK_CONFIG` 及隔离五表/位点 | 参数矩阵、运行中更新、开关 0/1、A50 复位种子 | 配置更新每次 ≤1 行；任务码 `LARGE_SCREEN_KAFKA_STATS` 在五表/位点复位 DELETE ≤6 行/次；不写 CDC | 改写隔离配置/复位任务行；误删历史任务风险 | 执行前保存隔离六表快照；按精确任务码恢复；历史 `LSA03TR01_T*` 不得删除 |
| DB-LSVAL-A60（待批） | `LSA03TR01` 五表/位点表 | A60P/A60Q 精确任务码复位与 P=0 种子 | 每任务码 DELETE ≤6 行、INSERT 位点 1 行；应用事务 CAS/MERGE 每提交 ≤1 位点行 + 按批最多 7 条 MERGE | 强杀留下未提交/已提交状态；错误任务码影响历史 | 由真实事务/独立快照核对；失败保留现场；不自动清理；不删除 T01～T08 |
| DB-CDC-READONLY（已执行/只读） | CDC 与 `LSA03TR01` 字典/数据 | 预检、快照、核对 | 仅 SELECT；不改变任何行/对象 | 无写入风险 | 不需要恢复 |
| APP-SQL（应用既有） | 隔离六表 | 真实引擎/事务写入 | 见 §4.7 绑定范围；每事务至多 1 次 CAS + 各表 MERGE | 与应用生产同语义；仅允许在隔离 Schema 执行 | Spring 事务回滚或独立快照核对；失败保留 |

### 4.2 只读守卫与前核对 SQL

以下为执行前必须运行的只读断言（不改变状态）：

```sql
-- G1 隔离写操作身份守卫（每次新连接先执行）
SELECT SYS_CONTEXT('USERENV','DB_NAME')     AS DB_NAME,
       SYS_CONTEXT('USERENV','SESSION_USER') AS SESSION_USER,
       SYS_CONTEXT('USERENV','CURRENT_SCHEMA') AS CURRENT_SCHEMA,
       SYS_CONTEXT('USERENV','CURRENT_USER') AS CURRENT_USER
  FROM DUAL;
-- 断言：DB_NAME='PROD'，且三个用户上下文均为 'LSA03TR01'

-- G2 夹具表存在性前置（首次 DDL 前断言 0 行）
SELECT COUNT(*) AS EXISTING_FIXTURE_TABLES
  FROM USER_TABLES
 WHERE TABLE_NAME IN ('CDC_STATS_TASK_CONFIG','CDC_SERVER','CDC_SERVER_CONFIG');

-- G3 隔离六表对象与历史任务归属（只读）
SELECT OBJECT_TYPE, COUNT(*) AS CNT FROM USER_OBJECTS GROUP BY OBJECT_TYPE ORDER BY OBJECT_TYPE;
SELECT TABLE_NAME, COUNT(*) AS CNT FROM USER_TABLES
 WHERE TABLE_NAME IN ('CDC_STATS_KAFKA_OFFSET','CDC_STATS_CUMULATIVE_OVERVIEW',
                      'CDC_STATS_DAILY_OVERVIEW','CDC_STATS_HOURLY_OVERVIEW',
                      'CDC_STATS_DIM_CUMULATIVE','CDC_STATS_DIM_DAILY')
 GROUP BY TABLE_NAME ORDER BY TABLE_NAME;

-- G4 CDC 目标定义/配置只读基线（实际执行时复核）
SELECT COLUMN_ID, COLUMN_NAME, DATA_TYPE, DATA_LENGTH, DATA_PRECISION, DATA_SCALE,
       NULLABLE, DATA_DEFAULT
  FROM ALL_TAB_COLUMNS
 WHERE OWNER='CDC' AND TABLE_NAME='CDC_STATS_TASK_CONFIG'
 ORDER BY COLUMN_ID;
SELECT CONSTRAINT_NAME, CONSTRAINT_TYPE, SEARCH_CONDITION, STATUS, VALIDATED
  FROM ALL_CONSTRAINTS
 WHERE OWNER='CDC' AND TABLE_NAME='CDC_STATS_TASK_CONFIG'
 ORDER BY CONSTRAINT_NAME;
SELECT TASK_CODE, TASK_NAME, ENABLED, BATCH_SIZE, FLUSH_INTERVAL_SECONDS,
       TO_CHAR(CREATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS CREATE_TIME,
       TO_CHAR(UPDATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS UPDATE_TIME, UPDATED_BY
  FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
SELECT COUNT(*) AS CDC_SERVER_COUNT FROM CDC_SERVER;
SELECT SERVER_ID, CONFIG_KEY, CONFIG_VALUE
  FROM CDC_SERVER_CONFIG WHERE CONFIG_KEY='server-log-topic-name';
```

### 4.3 隔离夹具 DDL（待批，全部执行于 LSA03TR01）

```sql
CREATE TABLE CDC_STATS_TASK_CONFIG (
  TASK_CODE              VARCHAR2(64)  NOT NULL,
  TASK_NAME              VARCHAR2(128) NOT NULL,
  ENABLED                NUMBER(1,0)   DEFAULT 1 NOT NULL,
  CREATE_TIME            DATE          DEFAULT SYSDATE NOT NULL,
  UPDATE_TIME            DATE          DEFAULT SYSDATE NOT NULL,
  UPDATED_BY             VARCHAR2(64),
  BATCH_SIZE             NUMBER(9,0)   DEFAULT 5000,
  FLUSH_INTERVAL_SECONDS NUMBER(9,0)   DEFAULT 60,
  CONSTRAINT PK_CDC_STATS_TASK_CONFIG PRIMARY KEY (TASK_CODE),
  CONSTRAINT CK_CDC_STATS_CFG_ENABLED CHECK (ENABLED IN (0, 1))
);

COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.TASK_CODE IS '任务代码，主键';
COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.TASK_NAME IS '任务中文名称';
COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.ENABLED IS '启用标识：0=禁用 1=启用';
COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.CREATE_TIME IS '记录创建时间';
COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.UPDATE_TIME IS '记录最后更新时间';
COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.UPDATED_BY IS '修改人标识';
COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.BATCH_SIZE IS 'Kafka 单次消费最大条数，有效范围 100～10000，默认 5000，为空或小于 100 时使用 100，大于 10000 时使用 10000，重启生效';
COMMENT ON COLUMN CDC_STATS_TASK_CONFIG.FLUSH_INTERVAL_SECONDS IS '统计数据写入数据库间隔（秒），有效范围 10～3600，默认 60，为空或小于 10 时使用 60，大于 3600 时使用 3600，重启生效';

CREATE TABLE CDC_SERVER (
  SERVER_ID      VARCHAR2(32)  NOT NULL,
  SERVER_DESC    VARCHAR2(256),
  DATA_SOURCE_ID VARCHAR2(32),
  FG_ACTIVE      VARCHAR2(1),
  CONSTRAINT PK_CDC_SERVER PRIMARY KEY (SERVER_ID)
);

CREATE TABLE CDC_SERVER_CONFIG (
  ID_SERVER_CONFIG VARCHAR2(32)   NOT NULL,
  SERVER_ID        VARCHAR2(32),
  CONFIG_DESC      VARCHAR2(1024),
  CONFIG_KEY       VARCHAR2(64),
  CONFIG_VALUE     VARCHAR2(64),
  IS_EDITABLE      CHAR(1) DEFAULT '1',
  CONSTRAINT PK_CDC_SERVER_CONFIG PRIMARY KEY (ID_SERVER_CONFIG)
);
```

说明：与开发 CDC 目标元数据一致；两数值列有意不设范围 CHECK，以保留批准语义；不含任何 CDC 对象修改。DDL 隐式提交，执行后对象保留，后续清理另批。

### 4.4 隔离夹具初始化与复位 DML（待批）

```sql
-- 仅在身份守卫 G1 通过且夹具表归属为 LSA03TR01 后执行
DELETE FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG = 'LSVAL01_TOPIC';
DELETE FROM CDC_SERVER        WHERE SERVER_ID = 'LSVAL01';
DELETE FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';

INSERT INTO CDC_SERVER (SERVER_ID, SERVER_DESC, DATA_SOURCE_ID, FG_ACTIVE)
VALUES ('LSVAL01', '隔离大屏验证中心端', NULL, '1');

INSERT INTO CDC_SERVER_CONFIG
  (ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE)
VALUES ('LSVAL01_TOPIC', 'LSVAL01', '隔离验证日志Topic',
        'server-log-topic-name', 'cdc.lsval01.a50', '0');

-- 省略 BATCH_SIZE/FLUSH_INTERVAL_SECONDS，核对数据库默认值 5000/60
INSERT INTO CDC_STATS_TASK_CONFIG (TASK_CODE, TASK_NAME, ENABLED, UPDATED_BY)
VALUES ('LARGE_SCREEN_KAFKA_STATS', '隔离大屏 Kafka 统计验证', 1, 'LSVAL01');
```

A50/A60 精确任务复位（仅隔离 Schema；不得触碰 `LSA03TR01_T01`～`LSA03TR01_T08B`）：

```sql
-- 任务码集合：A50 使用 'LARGE_SCREEN_KAFKA_STATS'；A60 使用 'LSVAL01_A60P'、'LSVAL01_A60Q'
DELETE FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_DAILY_OVERVIEW      WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_HOURLY_OVERVIEW     WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_DIM_CUMULATIVE      WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_DIM_DAILY           WHERE TASK_CODE = :task_code;
DELETE FROM CDC_STATS_KAFKA_OFFSET        WHERE TASK_CODE = :task_code
  AND TOPIC_NAME = :topic AND PARTITION_ID = 0;

INSERT INTO CDC_STATS_KAFKA_OFFSET
  (TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, CREATE_TIME, UPDATE_TIME)
VALUES (:task_code, :topic, 0, :start_offset, SYSDATE, SYSDATE);
-- 绑定值：
-- ('LARGE_SCREEN_KAFKA_STATS','cdc.lsval01.a50',0)
-- ('LSVAL01_A60P','cdc.lsval01.a60p',0)
-- ('LSVAL01_A60Q','cdc.lsval01.a60q',0)
```

### 4.5 A49/A50 参数 SQL（待批）

参数矩阵更新模板（每个取值执行 1 次，影响本任务行 ≤1 行；`NULL` 显式绑定）：

```sql
UPDATE CDC_STATS_TASK_CONFIG
   SET BATCH_SIZE = :batch_value,
       FLUSH_INTERVAL_SECONDS = :interval_value,
       UPDATE_TIME = SYSDATE,
       UPDATED_BY = 'LSVAL01'
 WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';
```

| 场景 | `BATCH_SIZE` 绑定序列 | `FLUSH_INTERVAL_SECONDS` 绑定序列 | 预期存储/生效 |
|---|---|---|---|
| 省略列默认 | 插入时省略两列 | 插入时省略两列 | 存储 `5000/60`；生效 `5000/60`；WARN 0 |
| 显式双 NULL | `NULL` | `NULL` | 存储 `NULL/NULL`；生效 `100/60`；两字段各 WARN 1 次 |
| 舍入 | `100.2`，再 `100.8` | `60` | 存储 `100`、`101`；按存储值生效，无调整 WARN |
| 批量边界 | `NULL,-1,0,1,99,100,1000,10000,10001,999999999` | 固定 `60` | 调整值生效 `100` 或 `10000`；保留值原样；仅调整字段 WARN 1 次 |
| 间隔边界 | 固定 `1000` | `NULL,-1,0,9,10,60,3600,3601,999999999` | 调整值生效 `60` 或 `3600`；保留值原样；仅调整字段 WARN 1 次 |
| 单项异常启动 | `99` | `120` | 生效 `100/120`；仅批量 WARN 1 次；真实启动 INFO |
| 单项异常启动 | `1000` | `NULL` | 生效 `1000/60`；仅间隔 WARN 1 次；真实启动 INFO |
| 双项异常启动 | `10001` | `3601` | 生效 `10000/3600`；两字段各 WARN 1 次；真实启动 INFO |
| 缺行拒绝 | 先 DEL 任务行 | — | 加载/启动拒绝，不建消费者、不推进位点；随后恢复行 |

A50 运行期显式 SQL：

```sql
-- A50 阶段一初始（实际由 §4.4 省略列插入后核对 5000/60，或显式复位）
UPDATE CDC_STATS_TASK_CONFIG
   SET ENABLED = 1, BATCH_SIZE = 5000, FLUSH_INTERVAL_SECONDS = 60,
       UPDATE_TIME = SYSDATE, UPDATED_BY = 'LSVAL01'
 WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';

-- 运行中（阶段一首次到期前，事务独立提交；原实例不重启）
UPDATE CDC_STATS_TASK_CONFIG
   SET BATCH_SIZE = 1000, FLUSH_INTERVAL_SECONDS = 120,
       UPDATE_TIME = SYSDATE, UPDATED_BY = 'LSVAL01'
 WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';

-- 阶段二停用
UPDATE CDC_STATS_TASK_CONFIG
   SET ENABLED = 0, UPDATE_TIME = SYSDATE, UPDATED_BY = 'LSVAL01'
 WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';

-- 阶段三恢复启用（仍为 1000/120）
UPDATE CDC_STATS_TASK_CONFIG
   SET ENABLED = 1, UPDATE_TIME = SYSDATE, UPDATED_BY = 'LSVAL01'
 WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';
```

核对与不回写只读 SQL：

```sql
SELECT TASK_CODE, ENABLED, BATCH_SIZE, FLUSH_INTERVAL_SECONDS,
       TO_CHAR(UPDATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS UPDATE_TIME, UPDATED_BY
  FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS';

SELECT TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET,
       TO_CHAR(UPDATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS UPDATE_TIME
  FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE IN ('LARGE_SCREEN_KAFKA_STATS','LSVAL01_A60P','LSVAL01_A60Q')
 ORDER BY TASK_CODE, TOPIC_NAME, PARTITION_ID;
```

### 4.6 核对 SELECT 清单（只读）

```sql
-- 隔离五表精确任务结果（按主键顺序；用于 A50/A60 独立账本核对）
SELECT TASK_CODE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
       TO_CHAR(UPDATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS UPDATE_TIME
  FROM CDC_STATS_CUMULATIVE_OVERVIEW
 WHERE TASK_CODE IN ('LARGE_SCREEN_KAFKA_STATS','LSVAL01_A60P','LSVAL01_A60Q');
SELECT TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_DAILY_OVERVIEW
 WHERE TASK_CODE IN ('LARGE_SCREEN_KAFKA_STATS','LSVAL01_A60P','LSVAL01_A60Q')
 ORDER BY TASK_CODE, STAT_DATE;
SELECT TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_HOURLY_OVERVIEW
 WHERE TASK_CODE IN ('LARGE_SCREEN_KAFKA_STATS','LSVAL01_A60P','LSVAL01_A60Q')
 ORDER BY TASK_CODE, STAT_HOUR;
SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_DIM_CUMULATIVE
 WHERE TASK_CODE IN ('LARGE_SCREEN_KAFKA_STATS','LSVAL01_A60P','LSVAL01_A60Q')
 ORDER BY TASK_CODE, DIM_TYPE, DIM_VALUE;
SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_DIM_DAILY
 WHERE TASK_CODE IN ('LARGE_SCREEN_KAFKA_STATS','LSVAL01_A60P','LSVAL01_A60Q')
 ORDER BY TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE;

-- T01～T08 历史保护快照（执行前后比对；只读）
SELECT TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET,
       TO_CHAR(CREATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS CREATE_TIME,
       TO_CHAR(UPDATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS UPDATE_TIME
  FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE LIKE 'LSA03TR01_T%'
 ORDER BY TASK_CODE, TOPIC_NAME, PARTITION_ID;

-- CDC 大屏历史/当前快照（A63，只读；按各表主键全列排序）
SELECT TASK_CODE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT,
       TO_CHAR(UPDATE_TIME,'YYYY-MM-DD HH24:MI:SS') AS UPDATE_TIME
  FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
SELECT TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
 ORDER BY STAT_DATE;
SELECT TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
 ORDER BY STAT_HOUR;
SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
 ORDER BY DIM_TYPE, DIM_VALUE;
SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, UPDATE_TIME
  FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
 ORDER BY DIM_TYPE, DIM_VALUE, STAT_DATE;
SELECT TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, UPDATE_TIME
  FROM CDC_STATS_KAFKA_OFFSET WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
```

### 4.7 已有应用 SQL 固定提交定位与绑定范围

以下应用 SQL 在真实引擎/事务中执行，不新写替代 SQL；固定提交均为 `36d922f73378da25c1869d3e6512dcda4c833ce9`，完整内容可据路径与行号在固定提交查阅。应用 SQL 在实际执行时仍须经独立事务与隔离 Schema 身份校验，确保数据源为 `LSA03TR01`。

| 固定提交源码定位 | SQL/用途 | 绑定范围与影响 |
|---|---|---|
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/KafkaOffsetMapper.java:18-53` | `selectNextOffset`、`insertIfAbsent`、`casAdvance` | 绑定 `taskCode`、`topic`、`partition`；`insertIfAbsent` 仅当无行时插入 1 行；`casAdvance` 以 `NEXT_OFFSET=oldOffset` 条件更新且要求恰好 1 行，否则抛出冲突并回滚 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/progress/KafkaStatsBatchService.java:35-84` | 初始化/读取进度、`commitBatch` 事务方法 | `SELECT SYSDATE FROM DUAL` 取批次时间；CAS UPDATE 与五表 MERGE 同一 `@Transactional` 事务；异常回滚；任务/主题/分区由调用方绑定 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/algorithm/KafkaStatsResultWriter.java:45` | `mergeAll(taskCode, result, batchTime)` | 按稳定键顺序写入增量；仅非零增量写入对应表 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/CumulativeOverviewMapper.java:14-31` | 累计概览 MERGE | 键 `TASK_CODE`；每次 MERGE 至多影响 1 行 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/DailyOverviewMapper.java:14-32` | 每日概览 MERGE | 键 `TASK_CODE, STAT_DATE`；每键至多 1 行 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/HourlyOverviewMapper.java:15-28` | 小时概览 MERGE | 键 `TASK_CODE, STAT_HOUR`；每键至多 1 行 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/DimCumulativeMapper.java:14-35` | 维度累计 MERGE | 键 `TASK_CODE, DIM_TYPE, DIM_VALUE`；每键至多 1 行 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/DimDailyMapper.java:14-38` | 维度每日 MERGE | 键 `TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE`；每键至多 1 行 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/StatsTaskConfigMapper.java` 与 `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/entity/StatsTaskConfigEntity.java:1-19` | MyBatis-Plus `BaseMapper` + `selectList` 按 `TASK_CODE` 查询配置 | 只读，无自定义 SQL；由真实 `KafkaStatsConfigLoader` 绑定 `LARGE_SCREEN_KAFKA_STATS` |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/config/KafkaStatsConfigLoader.java:17-101` | 配置读取/校验/兜底/WARN/INFO | 任务码常量 `LARGE_SCREEN_KAFKA_STATS`；只读配置表，不回写 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/config/KafkaStatsTopicResolver.java:29-63` | `CDC_SERVER`/`CDC_SERVER_CONFIG` 读取 Topic | 只读；唯一中心端与 `server-log-topic-name`；孤立配置不参与 |
| `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapper.java:22-108`、`backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/LargeScreenServiceImpl.java:78-134`、`backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/controller/LargeScreenController.java:25-27` | `GET /api/large-screen/dashboard` 只读查询与装配 | 只读 SELECT；绑定 `TASK_CODE='LARGE_SCREEN_KAFKA_STATS'` 与日期/小时/维度类型；不写数据库 |
| `backend/src/main/java/com/bsoft/cdcconfig/logquery/controller/LogQueryController.java:39-73` | 日志查询状态/列表/详情只读接口 | 只读；默认受 `CDC_LOG_QUERY_ENABLED=false` 控制；不修改 |

### 4.8 不可逆与需单独授权的操作

1. **Oracle 隔离夹具 DDL**：`CREATE TABLE` 隐式提交，无法回滚；执行后保留，清理需另批授权 `DROP TABLE` 及前置/后置断言。
2. **隔离 DML 与真实事务写入**：配置 UPDATE/DELETE、位点 INSERT、五表复位及真实引擎 CAS/MERGE 提交后不可通过应用自动撤销；按快照/精确任务码核对，失败保留现场，不自动清理。
3. **Kafka Topic 创建与消息投递**：Topic 创建和消息追加不可撤销（无删除授权、无消息撤回）；仅允许新建 3 个专用 Topic 与表内上限消息，不触碰 K1 八 Topic 和业务 Topic；后续删除需另批。
4. **A60 强制终止**：SIGKILL 立即终止专属 worker，未提交内存增量丢失并按 P 重放；仅对已核对 PID 的专属 worker 执行，操作业务进程永久禁止。
5. **A63 服务启动**：启动服务后端口/进程对外可见；按授权绑定外部地址并保留至验收结束；不得擅自改防火墙/代理。若采用 Tier 2 业务 Topic 消费，将不可逆推进业务位点并写 CDC 统计，风险需单独明确批准。

## 5. Kafka、进程与运行操作清单

### 5.1 Topic 与消息上限

| Topic | 性质 | 新增消息上限 | 消费范围与任务码 | 核对方法 |
|---|---|---:|---|---|
| `cdc.lsval01.a50`（新建） | A49/A50 专用，分区 0，单副本 | 2,400 条（offset 0～2399；首批 1,200 + 阶段三追加 1,200） | 任务码 `LARGE_SCREEN_KAFKA_STATS`；仅隔离 worker 消费，从 DB 位点 0→1200→2400，不加入消费组、不提交 Kafka 位点 | 投递回执/边界元数据；真实 poll 切片与 `max.poll.records`；独立 Oracle 账本/五表核对；T01～T08/K1 边界不变 |
| `cdc.lsval01.a60p`（新建） | A60P 专用，分区 0，单副本 | 300 条（offset 0～299） | 任务码 `LSVAL01_A60P`；仅 A60P worker 消费，P=0 重放至 300 | 投递回执；两次启动（强杀前后）；独立账本/五表/位点；强杀后进程死亡证据 |
| `cdc.lsval01.a60q`（新建） | A60Q 专用，分区 0，单副本 | 400 条（首批 300：offset 0～299；强杀后追加 100：offset 300～399） | 任务码 `LSVAL01_A60Q`；仅 A60Q worker 消费，提交至 300 后强杀、从 300 续读至 400 | 独立连接确认 Q 与五表后才强杀；投递回执；最终位点/五表/账本；不重读 0～299 |
| K1 八 Topic `cdc.a03tr01.t01`～`t08` | 历史隔离 Topic | 0（只读核对） | 不消费、不投递、不改归属；仅元数据/边界只读检查 | 边界保持 20、6、3、3、4、4、3、12；归属 ID 不变；不自动建 Topic |
| `cdc.sync.server.logs.v1` | 开发业务 Topic | 0（本方案不投递） | 默认不消费（A63 Tier 1 关闭 Kafka 统计消费）；仅在 Tier 2 另行明确批准时按实际边界消费 | 只读元数据/边界与已保存位点可读；A63 仅核对 Topic 来源配置未变 |

新 Topic 创建参数：分区数 `1`、分区 `0`、副本因子 `1`，不设置自定义 Topic 覆盖；创建前 describe 确认不存在同名 Topic/归属文件，创建后记录 `clusterId/topicId/runId/createdAt` 归属文件到受限目录；禁止自动创建 Topic。新归属 RUN_ID 建议按执行时生成并记录，不复用 K1 RUN_ID。

### 5.2 进程命令、次数、停止条件与失败保留

命令仅为计划模板（凭据/完整配置路径运行时以受限环境注入，不回显、不入库、不打印）：

| 阶段 | 计划进程/命令（模板） | 次数 | 停止/失败条件 |
|---|---|---:|---|
| A49 加载器矩阵 | `java -cp <隔离测试classpath> -Dlsval01.mode=config-matrix LSVAL01ConfigMatrixIT <受限配置路径>` | 1 个进程 | 身份/表归属/值/日志断言不符即失败退出；失败保留隔离行与受限证据 |
| A49 真实启动复核 | `java ... -Dlsval01.mode=A49-startup LSVAL01A49A50Worker <受限配置路径>`（默认、双 NULL、单项异常、双项异常） | 4 次进程启动 | 配置无法加载、WARN/INFO 次数或生效值不符、意外写入/位点推进即停 |
| A50 运行阶段 | 同上 `A50-runtime`、`A50-disabled`、`A50-resume` | 3 次进程启动 | poll 上限/实际切片/时间点/位点/五表/开关行为不符即停；等待超时（阶段一约 90s、阶段三约 150s）即停 |
| A60 强杀阶段 | `java ... LSVAL01A60Worker <受限配置> <TASK_CODE> <TOPIC>` 由 `LSVAL01A60LauncherIT` 拉起 | 4 次启动（P-e1/P-e2/Q-e1/Q-e2）；2 次 SIGKILL；3 次消息投递（300+300+100） | PID/身份/归属/边界/独立连接核对不符即停；强杀仅精确 PID；绝不使用宽泛 kill/pkill |
| A63 服务 | 后端（禁用 Kafka 运行参数）、前端 `npm run dev`，记录 PID/URL/检查 | 各 1 次启动（Tier 2 另批） | 端口冲突、身份/配置异常、外部访问失败或测试失败即停并报告；不擅自改网络/防火墙 |

**失败保留**：任一身份（Oracle `PROD/LSA03TR01`）、对象归属、Kafka 归属/边界、历史 T01～T08 快照差异、编译、日志保护、PID 确认、独立连接快照或断言失败时立即停止；保留全部新建 Topic、消息、隔离行、进程退出证据与受限工作区，不自动清理、不回滚、不重试、不删除历史资源。受限证据目录 `0700`、文件 `0600`；脱敏摘要才可进入后续报告，原始日志/消息正文/完整配置/凭据/端点不得输出。

### 5.3 日志与脱敏核对

- 仅记录结构化脱敏标记：启动/加载 INFO 的任务/开关/生效值（不含凭据）、WARN 次数与字段/原值/范围/生效值、消费者配置断言（无 `group.id`、自动提交关闭、`auto.offset.reset=none`、`allow.auto.create.topics=false`、`max.poll.records`）、实际 poll offset 范围/slice 统计、CAS/提交换算摘要、独立连接账号断言。
- 不记录完整外部配置、连接串、密码、消息体、原始堆栈或敏感端点；仓库内不放原始日志/证据，按既有规则仅提交脱敏摘要与路径引用。

## 6. A63 详情与验收边界

- 页面/接口固定提交定位：`frontend/src/views/large-screen/LargeScreenPage.vue`（`pageState` 初始失败、`dataStale` 保留、`visibilitychange` 暂停/恢复、`setInterval(...60_000)` 等行 57-310）、`frontend/src/api/largeScreen.ts`、`frontend/src/config/menu.ts:30-33`、`frontend/src/router/index.ts:61-105`；后端 `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/controller/LargeScreenController.java:25-27`、`backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/LargeScreenServiceImpl.java:54-134`、`backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapper.java:22-108`；日志查询 `backend/src/main/java/com/bsoft/cdcconfig/logquery/controller/LogQueryController.java:39-73` 与 `CDC_LOG_QUERY_ENABLED:false`（`backend/src/main/resources/application-dev.yml:23-25`）。
- 已确认的静态事实：无 Kafka 参数配置页面/菜单/刷新设置；`/large-screen` 为独立新标签页路由；日志查询入口与接口既有；Topic 来源仍由 `CDC_SERVER_CONFIG` 的 `server-log-topic-name` 解析。
- 执行边界：Tier 1 可在不消费业务 Topic、不写 CDC 的前提下读取真实已提交快照，完成首次加载、60 秒轮询、隐藏暂停恢复、失败保留恢复、更新时间、口径对照、无新配置入口与日志查询默认状态复核；Tier 2 的“新提交后五表/Dashboard 更新”缺少安全可观察条件，保持阻塞 B6；零值若无自然样本保持缺口，不造数/不造业务故障。
- 服务启动后按 CLAUDE.md §19 提供实际监听地址、PID、本机健康检查、用户访问 URL 与停止命令；外部可达性按实际验证标注边界。

## 7. 结论与等待动作

1. 本轮只读预检完成，未执行任何写入、投递、服务启停、强杀、清理或 Git 暂存/提交/推送；工作区保留，唯一交付件为本文件。
2. 下一步等待 GPT 远程复审及负责人的**单独执行授权**：分别明确 B1（隔离夹具 DDL/DML）、B2（测试侧新增文件与构建）、B3（新 Topic 创建/归属与消息上限）、B4（专属进程强杀）、B5（A63 服务启停/浏览器）、B6（A63 新提交数据条件）及其他相应包；未逐项批准前不执行对应操作。
3. 历史证据、T01～T08 隔离结果、K1 Topic 与已保存现场全部保留；取消项 A62/A64 不记 PASS，未覆盖缺口保持记录。

## 8. 关联材料

- [任务提示词](../../prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001.md)
- [大屏进度](../../README.md)
- [需求](../../REQUIREMENTS.md)
- [验收矩阵](../../ACCEPTANCE.md)
- [设计](../../DESIGN.md)
- [数据库设计](../../DATABASE.md)
- [接口契约](../../API.md)
- [事务测试综合报告](../LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001/REPORT.md)
- [事务测试验收证据](../LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001/EVIDENCE.md)
- [A03 审批材料](../LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md)
- [R8 提示词（只读参考，不继承授权）](../../prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R8.md)
- [TEST-ADAPT 证据清单](../LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)
- [DEV-RUNTIME 报告](../LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md)
