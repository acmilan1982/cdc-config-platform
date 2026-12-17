# LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001 · 第一阶段只读预检

日期：2026-12-17（UTC+8）
阶段：第一阶段 · 只读环境预检、专项方案设计与审批材料准备
任务文档基准版本：`35e4259c79e61717608bced393d99face460d9bd`
分支：`develop`
任务状态（第一阶段历史快照）：第一阶段完成只读预检与设计；**当时未执行任何数据库写入、Kafka 写入、ZooKeeper 写入、服务启动、消费者运行、集成测试、构建或 Git 暂存/提交/推送。** 其后 O1 经负责人单独批准并于 2026-12-17 首次执行（结果 FAILED，段 A/B 成功、段 C 因 ORA-20015 中止，资源保留，见 §5.5）；O2-A、O2-B、O3、K1、K2、K3 均未获批。
材料发布状态：**首版/R1 发布时 O1、O2-A、O2-B、O3、K1、K2、K3 共七个审批包/子项均为 `PENDING_APPROVAL`（历史快照）；其后 O1 经负责人批准（批准版本 `140d87f96df8ec322971fa2ee1cb552aedf01b17`，授权窗口截至 2026-12-19 18:00），于 2026-12-17 首次执行结果为 FAILED（段 A、B 成功，段 C 因 ORA-20015 中止，资源保留，见 §5.5）；O2-A、O2-B、O3、K1、K2、K3 仍未获批。此前 GitHub 发布仅用于远程复审，不构成任何审批包的执行授权。**
修订状态：首轮审批修订 `LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-APPROVAL-R1`；`LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R1` 补入 2026-12-17 负责人转交的只读权限核查摘要（基准 `5986684`）并更新容量与过期说明；本任务 `LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R2` 根据负责人转交的 O1 现场报告记录 O1 实际执行现场与历史快照的区别、更新建后授权检查口径（三处 `DBA_TAB_PRIVS` 检查允许 Oracle 19c 默认用户继承授权精确行出现 0 或 1 次，删除用户后仍严格零残留），静态修订，未连接 Oracle/Kafka/ZooKeeper、未执行任何 SQL/命令/构建/测试。

## 1. 阶段边界与结论

- 本阶段仅执行只读检查、代码调用链核对、Oracle 元数据与权限查询、Kafka 认证/集群/拟用 Topic 元数据读取，以及审批材料编写。
- 历史 A03 案例级结论与提交异常子项保持原判，不重做历史积压、页面、性能验收，不改需求、验收基线或历史报告。
- 现有 `FakeCommitter`、`Mockito`、A12 真实 CAS 竞争及正常消费可作辅助证据，但不能单独证明“写入一半后 Oracle 回滚”；本专项以隔离 Schema + 专用 Topic + 真实 Spring 事务 + 确定性测试侧异常注入补验。
- 当前未决授权：O1（Oracle 环境创建）已由负责人单独批准（批准版本 `140d87f96df8ec322971fa2ee1cb552aedf01b17`，窗口截至 2026-12-19 18:00），2026-12-17 首次执行结果为 FAILED（段 A、B 成功，段 C 因 ORA-20015 中止，资源保留；段 C 只读复核待 R2 远程复审后另行明确授权，见 §5.5）；测试代码与离线构建（O2-A）、Oracle 测试写入与真实事务 IT（O2-B）、Oracle 清理（O3）、Kafka Topic 创建（K1）、Kafka 合成消息写入/真实消费（K2，首轮限 31 条）、Kafka Topic 删除（K3）共六个包/子项仍待负责人分别明确批准；任一包/子项获批不得推定其他包/子项获批。O2-A 仅允许新增列明测试代码、Kafka 管理辅助程序、隔离编译、默认禁用检查及离线定向回归，不授权真实 Oracle/Kafka 连接或写入。建议执行顺序：`O1 → O2-A → K1 → O2-B 与 K2 → O3 与 K3`。
- 第一阶段实际外部操作：Oracle 开发库 `CDC` 账号仅执行 `SELECT` 查询数据字典、身份、权限、对象与约束元数据；Kafka 仅执行 `AdminClient.describeCluster()` 与 `listTopics()` 读取认证/集群/Topic 元数据，已关闭 AdminClient；未连接 ZooKeeper；未写入仓库外其他位置（仓库外仅受限证据目录）。

## 2. Git 与工作区预检

任务开始前记录：

| 项目 | 结果 |
| --- | --- |
| 项目目录 | `/agent/cdc-config-platform` |
| 当前分支 | `develop` |
| 任务开始前 HEAD | `41904cc625c22e520a50f2a2f7d5bffb64f7b44e` |
| 指定任务提交 | `35e4259c79e61717608bced393d99face460d9bd` |
| `git fetch origin develop` | 已按用户授权执行 |
| 本地/远程关系 | 任务开始时本地仅落后指定提交；`41904cc..35e4259` 仅包含 1 个提交，涉及 2 个文档：`docs/features/large-screen/README.md`、`docs/features/large-screen/prompts/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001.md` |
| 快进操作 | 按用户明确授权执行 `git merge --ff-only` 至 `35e4259c79e61717608bced393d99face460d9bd` |
| 当前 HEAD / `origin/develop` | 均为 `35e4259c79e61717608bced393d99face460d9bd` |
| 暂存区 | 空（未暂存任何文件） |
| 未跟踪/修改项 | `M .claude/settings.local.json`（任务开始前已存在的个人配置修改，任务全过程未读取内容用于发布、未修改、未暂存、未提交） |
| 本任务新增文件 | 仅 `docs/features/large-screen/reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/` 下 5 个新文件 |

未执行 git reset/rebase/clean/stash/checkout/switch、分支创建/切换/删除、暂存、提交、推送或强推。

## 3. 环境预检（只读）

统一先执行 `source /agent/cdc-config-platform/agent-env.sh`，未安装、替换或修改任何基础环境。

| 检查项 | 结果 |
| --- | --- |
| git | 可用，`git version 2.47.3` |
| claude | 可用，`claude 2.1.143` |
| locale | `en_US.UTF-8` |
| JDK | `java` / `javac` 可用，均为 `1.8.0_202`；`JAVA_HOME=/usr/java/latest` |
| Maven | `/usr/local/maven/bin/mvn`，Apache Maven `3.8.8`，实际使用 JDK 8 |
| SQL*Plus | `/opt/oracle/instantclient` 提供，版本 `19.31.0.0.0` |
| ZooKeeper 客户端 | `${ZOOKEEPER_HOME}/bin/zkCli.sh` 可执行（本阶段未连接） |
| Node/npm（仅记录，本任务不涉及前端） | node `v24.17.0`，npm `11.13.0` |
| Python/系统 | Linux `5.14.0-611.47.1.el9_7.x86_64` |

本阶段未运行任何 Maven 构建或测试（正式提示词第一阶段禁止全量构建、集成测试、启动应用/消费者）。

## 4. 真实调用链与测试注入可行性核对

已按真实调用链读取并核对以下生产类（未修改）：

- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngine.java`
  - 构造器接受 `taskCode, topic, batchSize, clientProperties, KafkaStatsProperties, KafkaConsumerFactory, KafkaStatsBatchCommitter, KafkaLogMessageParser, KafkaBatchAggregator, Clock[, Sleeper]`；`implements AutoCloseable`，提供 `open()`、`synchronized processOnce()`、`close()`、`getCurrentOffset()`、`getState()`。
  - `buildConsumerProperties()` 设置独立 `client.id`、`enable.auto.commit=false`、`auto.offset.reset=none`、String 序列化器、`max.poll.records=batchSize`；保留传入 `clientProperties` 中其他键，可在测试侧追加 `allow.auto.create.topics=false` 而无需修改生产代码。
  - `open()`：创建真实 Consumer，`assign(partition 0)`，读取 beginning/end，读取库内 `readNextOffset`；无记录时 `initializeOffset(beginning)`；`start < beginning` 以空增量 CAS 推进到 beginning；`start > end` 进入 OUT_OF_RANGE；`start == end` 进入 WAITING_END；否则 READY 并 `seek(start)`。
  - `processOnce()`：若 `recovering` 则仅执行 `attemptRecovery()` 并返回；否则刷新边界、处理 WAITING_END/OUT_OF_RANGE，再 `readBatch()`。
  - `readBatch()`：`seek(currentOffset)` → 真实 `poll(pollTimeoutMs)` → 取 `min(records.size(), batchSize)` 实际切片 → 逐条解析（`BadKafkaMessageException` 跳过但推进 `lastProcessedOffset`）→ 聚合 → `commitBatch(taskCode, topic, 0, currentOffset, newOffset, result)`；成功后 `currentOffset = newOffset`；任何 `RuntimeException` 进入 `enterRecovery(e)`。空 poll 不写任何结果。
  - `enterRecovery(e)`：设置 `recovering=true`、state=RECOVERING，并**立即调用 `attemptRecovery()`**；`attemptRecovery` 重读库内位点，读失败时记录错误、暂停 `retryBackoffMs` 并保持 RECOVERING；成功后设置 currentOffset、READY、`seek(stored)`。
  - 结论：可在同一轮内触发恢复读库；测试必须在重试写入前通过独立连接保存数据库证据；T05 的“事务代理已提交后抛错”会被引擎按已提交位点恢复，不会引用内存回滚。
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/progress/KafkaStatsBatchService.java`
  - `implements KafkaStatsBatchCommitter`，`@Service`；`readNextOffset` → `offsetMapper.selectNextOffset`；`initializeOffset` → `insertIfAbsent` 后处理 0/1 或并发 `DuplicateKeyException`，再 `selectNextOffset` 取赢家；`commitBatch` 标注 `@Transactional(rollbackFor = Exception.class)`。
  - `commitBatch` 内：`jdbcTemplate.queryForObject("SELECT SYSDATE FROM DUAL", Date.class)` 取 `batchTime` → `offsetMapper.casAdvance(expectedOldOffset, newOffset, batchTime)`，影响行数必须为 1，否则抛 `KafkaOffsetConflictException` → 若 `result.hasIncrements()` 则 `resultWriter.mergeAll(taskCode, result, batchTime)`。
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/algorithm/KafkaStatsResultWriter.java`
  - `mergeAll` 顺序：累计表 → 日表 → 小时表 → 维度累计表 → 维度日表；每个键一次 MERGE，按 TreeSet 稳定键序遍历，同一 `batchTime`；零增量跳过。
- 六个 Mapper（全部为注解 SQL，无 XML）：
  - `KafkaOffsetMapper`：`selectNextOffset`、`insertIfAbsent`、`casAdvance`；
  - `CumulativeOverviewMapper`、`DailyOverviewMapper`、`HourlyOverviewMapper`、`DimCumulativeMapper`、`DimDailyMapper`：各自 `mergeIncrement`。
  - 完整 SQL 原文已在 `TEST-WRITES.sql` 中逐条列出。
- `KafkaLogMessageParser`：Jackson 解析 JSON 对象；兼容 `resultCode`/`RESULT_CODE`（仅整数或字符串 `0`/`1`）、`targetTime`/`TARGET_TIME`、`insertTime`/`INSERT_TIME`（epoch 数字、`yyyy-MM-dd HH:mm:ss[.fraction]` 或 ISO）、`sourceDataSourceId`/`SOURCE_DATA_SOURCE_ID`、`targetDataSourceId`/`TARGET_DATA_SOURCE_ID`；空值、非 JSON、非对象、缺失或非法 `resultCode` 抛 `BadKafkaMessageException`；未知扩展字段（如 `businessOffset`）被忽略。
- `KafkaBatchAggregator`：每条有效日志累计总量、`SOURCE_DATA_SOURCE` 与 `TARGET_DB` 两个维度累计；有效时间非空时增加日/小时/两个维度日；时间为空仅累计与维度累计；每条有效记录均计入 total。
- `KafkaConnectionProperties` / `KafkaClientPropertiesBuilder`：仅从非系统环境属性源绑定 `cdc.kafka` 五项；仅允许 `SASL_PLAINTEXT` + `PLAIN`；校验四项配置非空并构造每客户端独立 JAAS；`toString` 不输出凭据。可直接读取仓库外受限 `application.yml` 构造连接属性，无需修改生产配置。
- `DefaultKafkaConsumerFactory`：返回真实 `new KafkaConsumer<>(configs)`；`KafkaConsumerFactory` 为函数式接口，测试可用计数包装工厂包裹真实工厂。
- `KafkaStatsConsumerStartup`：正式启动监听器；最小非 Web 测试装配不加载该 bean，不读取正式任务配置，不启动任何消费者线程。
- `MyBatisPlusConfig`：`@MapperScan("com.bsoft.cdcconfig.**.mapper")`；最小测试上下文只需显式装配六个 Mapper 的 SqlSessionFactory 与 Spring 事务管理器，不加载正式启动监听器/Web 层。
- 现有测试核对：
  - `KafkaStatsSpringContextTest` 使用 `AnnotationConfigApplicationContext` 手工注册 bean，证明最小上下文装配方式可行；
  - `KafkaStatsConsumerEngineTest` 使用 `RetainingMockConsumer` 和 `FakeCommitter`（仅辅助证据，本专项不使用 Mock 代替真实事务/真实 Kafka）；
  - `KafkaStatsBatchServiceTest` 使用 Mockito（同上，仅辅助）；
  - `OracleReadOnlySnapshotIntegrationTest` 使用 `@SpringBootTest` + MyBatis StatementHandler 观测 + `SET TRANSACTION READ ONLY`，证明 `SET TRANSACTION READ ONLY` 必须为事务首条语句、可通过真实连接 SID 核对会话归属；该测试为只读快照测试，不覆盖本专项提交异常回滚。

### 4.1 可行性结论

| 评估点 | 结论 |
| --- | --- |
| 独立 Oracle Schema | 可行：当前无同名用户/Schema；设计新建短名称 `LSA03TR01`；需 O1 审批后创建 |
| 同构位点+五表 | 可行：已获取六表精确列、默认值、主键、检查约束、索引元数据；DDL 见 `SETUP.sql` |
| 真实 Spring 事务 | 可行：`KafkaStatsBatchService` 为 Spring `@Service`，`@Transactional(rollbackFor=Exception.class)`；测试用非 Web 最小 Spring 上下文注册真实 DataSource/DataSourceTransactionManager/SqlSessionFactory 与代理 bean，方法外不持有包裹用例事务 |
| 确定性异常注入 | 可行：测试侧 MyBatis `Interceptor` 拦截 `Executor.update` 与 `StatementHandler.prepare`，在目标 SQL 真实执行并取得影响行数后按一次性钩子抛异常；可精确命中 T02/T03/T04 及 T07/T08 场景 |
| 独立提交态核对 | 可行：每次核对使用 DriverManager 新建物理连接，先 `SET TRANSACTION READ ONLY`，记录 `SESSION_USER`/`CURRENT_SCHEMA`/SID，读取隔离 Schema 六表与行级差异，不复用旧快照/连接 |
| 专用 Kafka Topic | 可行但待 O2-A/K1 审批：SASL 元数据连接成功；单 Broker；8 个拟用 Topic 均不存在；O2-A 完成代码新增/编译且 K1 单独获批后才允许 AdminClient describe/create；创建/生产/消费/删除权限只读检查不能证明，需执行时验证 |
| 认证配置隔离 | 可行：读取仓库外 `/agent/cdc-config-platform-config/application.yml`（目录 0700/文件 0600），经生产 `KafkaConnectionProperties`/`KafkaClientPropertiesBuilder` 加载；不回显口令/JAAS/全量配置，不写入仓库 |
| 不修改生产代码/既有测试 | 可行：仅计划新增 `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/` 下 `*IT` 与辅助类；正常构建默认不选择、不连接外部资源 |

## 5. Oracle 只读元数据预检

只使用 CLAUDE.md 允许的开发库账号进行 `SELECT` 元数据查询；未切换账号、未提权、未创建资源、未执行 DML/DDL。

### 5.1 连接与身份

| 项目 | 结果 |
| --- | --- |
| 目标开发库 | `192.168.174.65:1521/prod.enmotech.com` |
| 当前只读查询账号 | `CDC`（`USER`/`SESSION_USER`/`CURRENT_SCHEMA` 均为 `CDC`） |
| 数据库版本 | Oracle 19c Enterprise `19.0.0.0.0`；DB_NAME/INSTANCE_NAME `prod`；host `snoopy-linux` |
| 数据库字符集 | `AL32UTF8`；NLS_NCHAR `AL16UTF16` |
| 角色 | `CONNECT`、`DBA`、`RESOURCE`（来自已保存 `ROLE_PRIVS` 只读查询输出；本任务未授予/回收/切换） |
| 历史直接系统权限证据（第一阶段预检快照） | 第一阶段预检证据未包含 `SESSION_PRIVS`/`USER_SYS_PRIVS` 查询输出，当时将 `UNLIMITED TABLESPACE`、`CREATE USER`、`ALTER USER`、`DROP USER`、`CREATE ANY TABLE`、`DROP ANY TABLE` 等直接系统权限记为**未确认（UNKNOWN）**；该结论仅为历史快照，已被下方 2026-12-17 补充只读核查更新 |
| 2026-12-17 补充只读核查摘要（基准 `5986684`，经负责人转交） | 本轮未重新采集原始查询输出，不伪造原始输出、时间戳或证据路径；以下仅代表核查时点。已确认开发库 `DB_NAME=PROD`、实例 `prod`、服务 `prod.enmotech.com`、Oracle 19c、`OPEN READ WRITE`，`USER`/`SESSION_USER`/`CURRENT_SCHEMA`/`CURRENT_USER` 均为 `CDC`。执行时仍须核对已批准开发库端点、身份与角色，不能只凭库名辨别环境 |
| 直接系统权限（`USER_SYS_PRIVS`，补充核查） | 仅 `UNLIMITED TABLESPACE` 直接授予，`ADMIN_OPTION=NO`；该项为直接授权，**不归为角色派生** |
| 已启用角色与角色来源权限（补充核查） | 默认启用角色 `CONNECT`、`DBA`、`RESOURCE`，`ADMIN_OPTION=NO`。`DBA` 提供 `CREATE USER`、`ALTER USER`、`DROP USER`、`GRANT ANY PRIVILEGE`、`GRANT ANY OBJECT PRIVILEGE`、`CREATE SESSION`、`CREATE TABLE`、`SELECT ANY DICTIONARY`、`SELECT ANY TABLE`；`CONNECT` 另提供 `CREATE SESSION`；`RESOURCE` 另提供 `CREATE TABLE`。上述系统权限均在 `SESSION_PRIVS` 中有效（当前会话有效权限为角色派生）；未核实的 ANY 权限不写作已证实 |
| 数据字典与跨 Schema 读取依据（补充核查） | `CDC` 访问 `DBA_*` 与跨 Schema 数据的权限依据分别为角色提供的 `SELECT ANY DICTIONARY`、`SELECT ANY TABLE`（无直接字典授权；PUBLIC 仅对 `SESSION_PRIVS`/`USER_SYS_PRIVS`/`USER_USERS` 可读）。隔离用户尚不存在，未实测读取其六表 |
| 建库/建表权限结论（补充核查更新） | 按已启用角色与 `SESSION_PRIVS` 静态判断，`CDC` 当前会话有效具备 `CREATE USER`、`ALTER USER`、`DROP USER`、`GRANT ANY PRIVILEGE` 及向隔离用户授予 `CREATE SESSION`、`CREATE TABLE` 的权限，并具备 SETUP/CLEANUP 管理员段所需字典与跨 Schema 只读权限；管理员段 A/C 匿名 PL/SQL 块内角色访问本轮未实测（禁止执行匿名块），需在执行时确认。比照原结论，按已启用角色静态判断无需 DBA 介入；具备权限不等于获准执行，O1/O3 在补充核查时点仍为 `PENDING_APPROVAL`，须负责人逐包明确批准（O1 其后已获批并首次执行，结果见 §5.5）。不自行提权、不切换连接、不复用历史账号 |

### 5.2 隔离对象与既有对象核查

| 检查 | 结果 |
| --- | --- |
| 拟用短名称用户 `LSA03TR01` | 不存在（`DBA_USERS` 查询无记录）；2026-12-17 补充只读核查（基准 `5986684`）时点仍为 0 行，仅代表核查时点 |
| 类似 `LSA03%`/`LSACC%` 用户 | 0 行（历史 LSACC 账号当前不存在，不复用）；补充核查时点 `LSA03%` 与 `LSACC%` 计数同为 0 |
| 拟用 Schema 表/对象 | 无；补充核查时点目标用户对象数为 0，仅代表核查时点；无冲突对象需接管 |
| 正式六表所有者 | 全部为 `CDC`，表空间 `USERS`，状态 VALID |
| 同义词 | 六表无同义词 |
| 数据库链路 | 无 DB_LINK |
| 触发器 | 六表无触发器 |
| 外键/依赖/授权路径 | 无外键引用六表；无依赖对象；无对六表的对象授权（仅查询到 `SYS` 给 `CDC` 的 `INHERIT PRIVILEGES`，与六表数据无关） |
| 业务表风险 | 禁止对 `CDC` 业务 Schema 或正式消费位点写入；本方案全部对象归属新建 `LSA03TR01` |

注：本节及 §5.1～§5.4 除 §5.5 外均为 O1 执行前的历史快照（第一阶段预检与 2026-12-17 补充只读核查）；O1 执行后现场见 §5.5。

### 5.3 六表精确元数据（用于同构复制）

表空间与容量（2026-12-17 补充只读核查，基准 `5986684`）：`USERS` 在线，数据文件 30 MB，块大小 8192 字节，已用约 65%，自动扩展增量约 1.25 MB，最大约 32 GB；`TEMP` 在线，131 MB，可扩至约 32 GB。旧值 `0.068%` 与 `160 KB` 已过时，不再作为当前值。64 MB 是隔离用户配额上限；表空间文件当前空闲量与可扩展上限分列，不承诺底层磁盘可用量。CDC 在 USERS 配额 `-1`（unlimited）。`LSA03TR01` 计划配额 64 MB 足够（预计总量 < 1 MB）。

1) `CDC_STATS_KAFKA_OFFSET`

- 列：
  - `TASK_CODE VARCHAR2(64 CHAR) NOT NULL`
  - `TOPIC_NAME VARCHAR2(249 CHAR) NOT NULL`
  - `PARTITION_ID NUMBER(10,0) NOT NULL`
  - `NEXT_OFFSET NUMBER(19,0) NOT NULL`
  - `CREATE_TIME DATE DEFAULT SYSDATE NOT NULL`
  - `UPDATE_TIME DATE DEFAULT SYSDATE NOT NULL`
- 主键：`PK_CDC_STATS_KAFKA_OFFSET (TASK_CODE, TOPIC_NAME, PARTITION_ID)`
- 检查约束：`CK_CDC_STATS_KAFKA_PARTITION (PARTITION_ID >= 0)`、`CK_CDC_STATS_KAFKA_NEXT (NEXT_OFFSET >= 0)`
- 索引：仅主键唯一索引 `PK_CDC_STATS_KAFKA_OFFSET`

2) `CDC_STATS_CUMULATIVE_OVERVIEW`

- 列：`TASK_CODE VARCHAR2(64 BYTE) NOT NULL`；`SUCCESS_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`ERROR_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`TOTAL_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`LAST_BATCH_ID VARCHAR2(64 BYTE)`（可空）；`CREATE_TIME DATE DEFAULT SYSDATE NOT NULL`；`UPDATE_TIME DATE DEFAULT SYSDATE NOT NULL`
- 主键：`PK_CDC_STATS_CUM_OVERVIEW (TASK_CODE)`
- 检查约束：`CK_CDC_STATS_CUM_CONSISTENCY (TOTAL_COUNT = SUCCESS_COUNT + ERROR_COUNT)`、`CK_CDC_STATS_CUM_ERROR (ERROR_COUNT >= 0)`、`CK_CDC_STATS_CUM_SUCCESS (SUCCESS_COUNT >= 0)`、`CK_CDC_STATS_CUM_TOTAL (TOTAL_COUNT >= 0)`
- 索引：仅主键唯一索引

3) `CDC_STATS_DAILY_OVERVIEW`

- 列：`TASK_CODE VARCHAR2(64 BYTE) NOT NULL`；`STAT_DATE DATE NOT NULL`；`SUCCESS_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`ERROR_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`TOTAL_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`LAST_BATCH_ID VARCHAR2(64 BYTE)`；`CREATE_TIME DATE DEFAULT SYSDATE NOT NULL`；`UPDATE_TIME DATE DEFAULT SYSDATE NOT NULL`
- 主键：`PK_CDC_STATS_DAILY_OVERVIEW (TASK_CODE, STAT_DATE)`
- 检查约束：`CK_CDC_STATS_DLY_CONSISTENCY`、`CK_CDC_STATS_DLY_ERROR`、`CK_CDC_STATS_DLY_SUCCESS`、`CK_CDC_STATS_DLY_TOTAL`（表达式同累计表一致性/非负）
- 索引：仅主键唯一索引

4) `CDC_STATS_DIM_CUMULATIVE`

- 列：`TASK_CODE VARCHAR2(64 BYTE) NOT NULL`；`DIM_TYPE VARCHAR2(20 BYTE) NOT NULL`；`DIM_VALUE VARCHAR2(256 BYTE) NOT NULL`；`SUCCESS_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`ERROR_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`TOTAL_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`LAST_BATCH_ID VARCHAR2(64 BYTE)`；`CREATE_TIME DATE DEFAULT SYSDATE NOT NULL`；`UPDATE_TIME DATE DEFAULT SYSDATE NOT NULL`
- 主键：`PK_CDC_STATS_DIM_CUMULATIVE (TASK_CODE, DIM_TYPE, DIM_VALUE)`
- 检查约束：`CK_CDC_STATS_DC_CONSISTENCY`、`CK_CDC_STATS_DC_ERROR`、`CK_CDC_STATS_DC_SUCCESS`、`CK_CDC_STATS_DC_TOTAL`、`CK_CDC_STATS_DC_TYPE (DIM_TYPE IN ('SOURCE_DATA_SOURCE', 'TARGET_DB', 'TABLE'))`
- 索引：仅主键唯一索引

5) `CDC_STATS_DIM_DAILY`

- 列：`TASK_CODE VARCHAR2(64 BYTE) NOT NULL`；`DIM_TYPE VARCHAR2(20 BYTE) NOT NULL`；`DIM_VALUE VARCHAR2(256 BYTE) NOT NULL`；`STAT_DATE DATE NOT NULL`；`SUCCESS_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`ERROR_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`TOTAL_COUNT NUMBER(20,0) DEFAULT 0 NOT NULL`；`LAST_BATCH_ID VARCHAR2(64 BYTE)`；`CREATE_TIME DATE DEFAULT SYSDATE NOT NULL`；`UPDATE_TIME DATE DEFAULT SYSDATE NOT NULL`
- 主键：`PK_CDC_STATS_DIM_DAILY (TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE)`
- 检查约束：`CK_CDC_STATS_DD_CONSISTENCY`、`CK_CDC_STATS_DD_ERROR`、`CK_CDC_STATS_DD_SUCCESS`、`CK_CDC_STATS_DD_TOTAL`、`CK_CDC_STATS_DD_TYPE (DIM_TYPE IN ('SOURCE_DATA_SOURCE', 'TARGET_DB', 'TABLE'))`
- 索引：主键唯一索引 `PK_CDC_STATS_DIM_DAILY`；非唯一索引 `IDX_CDS_DIM_DA_TYPE_DATE (TASK_CODE, DIM_TYPE, STAT_DATE)`

6) `CDC_STATS_HOURLY_OVERVIEW`

- 列：`TASK_CODE VARCHAR2(64 BYTE) NOT NULL`；`STAT_HOUR DATE NOT NULL`；`TOTAL_COUNT NUMBER(20,0) NOT NULL`（无默认值）；`UPDATE_TIME DATE NOT NULL`（无默认值）
- 主键：`PK_CDC_STATS_HOURLY_OVERVIEW (TASK_CODE, STAT_HOUR)`
- 检查约束：`CK_CDC_STATS_HO_TOTAL (TOTAL_COUNT >= 0)`、`CK_CDC_STATS_HO_HOUR (STAT_HOUR = TRUNC(STAT_HOUR,'HH24'))`
- 索引：仅主键唯一索引

### 5.4 最小权限与 DBA 依赖

- 拟建隔离账号 `LSA03TR01` 最小权限：`CREATE SESSION`、`CREATE TABLE`、默认表空间 `USERS`、临时表空间 `TEMP`、`QUOTA 64M ON USERS`；不授予 `DBA`、`RESOURCE`、`CREATE ANY TABLE`、`CREATE ANY PROCEDURE`、`UNLIMITED TABLESPACE` 等。
- 测试运行账号直接以 `LSA03TR01` 连接，使用自身 Schema 对象；不访问 `CDC` 业务 Schema，不使用同义词/跨库链接/触发器/对象授权。
- 执行 `SETUP.sql`（`CREATE USER`、`GRANT`、`CREATE TABLE`）与 `CLEANUP.sql`（`DROP TABLE`、`DROP USER`）需要 `CREATE USER`、`GRANT ANY PRIVILEGE`、`DROP USER` 及字典/跨 Schema 只读权限等管理权限；第一阶段历史预检仅证明 `CDC` 拥有 `CONNECT`/`DBA`/`RESOURCE` 角色，曾将具体系统权限记为 `UNKNOWN`。2026-12-17 补充只读核查（见 §5.1）已确认：上述所需权限在 `SESSION_PRIVS` 中有效（角色派生，无 `ADMIN_OPTION`），`DBA` 角色提供 `CREATE USER`、`GRANT ANY PRIVILEGE`、`DROP USER`、`SELECT ANY DICTIONARY`、`SELECT ANY TABLE` 等；`CDC` 唯一直接系统权限为 `UNLIMITED TABLESPACE`。按已启用角色静态判断，无需 DBA 介入，`CDC` 可作为 O1/O3 管理员段 A/C 候选账号；管理员段匿名 PL/SQL 块内角色访问未实测，需执行时确认。
- 执行前处理：仍需负责人对 O1、O3 分别明确批准（具备权限不等于获准执行）；执行时仍须核对已批准开发库端点、身份与角色，不能只凭库名辨别环境。两脚本均严格分段、禁止以单一账号执行整份脚本：管理员段 A/段 C 以 `&&expected_admin_user` 校验 `DB_NAME=PROD`、执行身份与所需系统权限；建表/删表段 B 必须以 `LSA03TR01` 新连接执行，并在每次 DDL 前校验 `DB_NAME=PROD`、`SESSION_USER/CURRENT_SCHEMA/CURRENT_USER=LSA03TR01`；各段启用 `WHENEVER OSERROR/SQLERROR EXIT FAILURE ROLLBACK` 失败即停止，且 DDL 隐式提交不可回滚；不自行提权、改角色或切换连接，不退回 CDC 业务表实验。
- 建后硬断言与复核清单（O1 首轮执行前为尚未创建项；`SETUP.sql` 已逐项硬断言）：`LSA03TR01` 用户存在且 OPEN；默认/临时表空间；**系统权限总数恰好为 2 且仅 `CREATE SESSION`/`CREATE TABLE`、无 `ADMIN_OPTION`**；无角色/对象授权/列授权（对象授权检查保留原范围，仅允许 Oracle 19c 默认用户继承授权精确行出现 0 或 1 次，见 §5.5）；仅 USERS 64M 配额；精确 6 张表、7 个索引（6 主键唯一索引 + 1 非唯一索引）、68 个启用且校验 P/C 约束；无同义词/DB 链接/触发器/视图/序列/过程；`SESSION_USER`/`CURRENT_SCHEMA` 校验通过；六表初始为空；位点与五表同构差异核对；原 STEP 4 可选检查已调整为强制检查。
- 只读局限/未知项：未执行任何 DDL/DML，因此建库可行性仅在权限元数据层面确认；实际创建结果、对象编译/约束状态、账号登录会话身份须在 O1 获批创建后只读复核；表空间自动扩展上限与配额行为以实际创建结果为准。

### 5.5 O1 实际执行现场与建后授权检查口径（2026-12-17，R2 补充）

- 以下为负责人批准的 O1 首轮执行现场（批准版本 `140d87f96df8ec322971fa2ee1cb552aedf01b17`，授权窗口截至 2026-12-19 18:00，实际执行于 2026-12-17 20:20 前后；来源为负责人转交的 O1 执行报告，仅代表该次执行时点；本轮 R2 未连接 Oracle、未执行任何 SQL，未重新查询数据库），与 §5.1～§5.4 的执行前历史快照分列。
- 执行结果：管理员段 A（`CDC`）退出 0，创建用户 `LSA03TR01`（CREATED `2026-12-17 20:20:37`，OPEN，默认表空间 USERS、临时表空间 TEMP，配额 64M，仅 `CREATE SESSION`/`CREATE TABLE`）且建前校验通过；隔离账号段 B（`LSA03TR01`）退出 0，六表初始为空、7 索引、68 约束创建且段内断言全部通过；管理员段 C（`CDC`）退出 1，`ORA-20015: CHECK_O1_FAIL: unexpected object grants=1` 中止，其后断言未完整执行。O1 首轮执行结果 **FAILED**。段 A/B 已创建的 `LSA03TR01` 用户、六表、七索引、68 约束及仓库外凭据保留现场（未重试、未删除、未清理）。只读诊断不能替代段 C 复核；O1 段 C 只读复核须在 R2 远程复审后另行明确授权。A03 历史子项保持 `BLOCKED`。
- 现场根因：`DBA_TAB_PRIVS` 检查范围内命中 1 行 Oracle 19c 新用户默认自动生成的面向 PUBLIC 的 `INHERIT PRIVILEGES ON USER` 授权：`GRANTEE=PUBLIC`、`OWNER=SYS`、`TABLE_NAME=LSA03TR01`、`GRANTOR=LSA03TR01`、`PRIVILEGE=INHERIT PRIVILEGES`、`GRANTABLE=NO`、`TYPE=USER`（`CDC` 同样存在该自动行；该行涉及调用者权限过程，不是六张表的读写授权）。现场行因 `GRANTOR` 命中检查范围。保留该授权，不做 GRANT、REVOKE 或重建。
- 建后授权检查口径（R2 静态修订）：保留 `DBA_TAB_PRIVS` 原始范围 `(GRANTEE = 'LSA03TR01' OR GRANTOR = 'LSA03TR01' OR OWNER = 'LSA03TR01')`，以同一条聚合查询计算范围内总数与七列精确匹配数：`v_cnt = COUNT(*) - LEAST(COUNT(CASE WHEN 七列全部相等 THEN 1 END), 1)`；仅允许上述精确行出现 0 或 1 次（空集通过、仅一条精确行通过；仅一条异常行、精确行与异常行混合、重复精确行、范围内任一字段不符或 NULL 均失败）。`SETUP.sql` 管理员段 C 的 ORA-20015、ORA-20055 与 `CLEANUP.sql` 段 A 的 ORA-20110 适用该口径；`CLEANUP.sql` 段 C 删除用户后的 ORA-20166 不适用例外，保持严格零残留。身份、权限、配额、表、索引、约束、行数、列授权、同义词、链接、触发器及全部 DDL、脚本分段和执行顺序不变。本口径为静态推演，非数据库实测。

## 6. Kafka 只读元数据预检

使用仓库外独立受限编译/运行目录与只读探针 `KafkaMetadataProbe.java`（仅 `AdminClient` 的 `describeCluster`/`listTopics`；`allow.auto.create.topics=false`、`enable.auto.commit=false`；无 poll/subscribe/produce/commit/创建/ACL/ZooKeeper 操作）。探针通过生产 `KafkaConnectionProperties` + `KafkaClientPropertiesBuilder` 读取 `/agent/cdc-config-platform-config/application.yml`，输出仅包含配置是否存在与脱敏元数据。

| 项目 | 结果 |
| --- | --- |
| 外置配置路径 | `/agent/cdc-config-platform-config/application.yml`（目录 0700、文件 0600、root:root） |
| 配置加载 | `CONFIG_SOURCE_FOUND=true`；bootstrap、security、mechanism、username/password 存在性检查通过；**未输出/未写入仓库口令、JAAS 或全量配置** |
| Bootstrap | `10.19.16.111:9092` |
| 安全协议/机制 | `SASL_PLAINTEXT` / `PLAIN` |
| 认证与集群元数据 | `KAFKA_AUTH_AND_CLUSTER_METADATA_STATUS=SUCCESS` |
| Cluster ID | `SlUPye50Q9i7z5QndLMe9A` |
| Broker 数/Controller | `BROKER_COUNT=1`，`CONTROLLER_ID=0` |
| 观测 Topic 总数 | `18` |
| 正式 Topic `cdc.sync.server.logs.v1` | 存在（`FORMAL_TOPIC_PRESENT=true`）；本专项禁止读写其业务数据/正式位点/消费组 |
| 拟用专用 Topic（均需创建） | `cdc.a03tr01.t01`、`cdc.a03tr01.t02`、`cdc.a03tr01.t03`、`cdc.a03tr01.t04`、`cdc.a03tr01.t05`、`cdc.a03tr01.t06`、`cdc.a03tr01.t07`、`cdc.a03tr01.t08`：8 个全部 `EXISTS=false`，`PROPOSED_TOPIC_PRESENT_COUNT=0` |
| AdminClient | 已正常关闭（`ADMIN_CLOSED=true`），探针 `PROBE_STATUS=SUCCESS` |
| 采样时间 | 2026-12-17T19:23:52.882+08:00 至 19:23:53.869+08:00 |
| Kafka CLI | 服务器未发现 `kafka-topics.sh` 等可执行脚本；Kafka 管理命令计划由测试目录审核通过的 Java AdminClient 辅助类执行（需 K1/K3 授权） |
| 外部条件/版本 | 单 Broker；SASL PLAIN 认证成功；Broker 版本未在只读探针中采集，执行前以 AdminClient/describe 结果记录；未启动/停止任何 Broker、sync-server、平台后端、前端或其他服务 |
| 资源冲突 | 检查时 8 个拟用 Topic 全部不存在；执行创建前必须再次精确校验，如出现同名 Topic 立即停止，不接管、不删除既有对象 |
| 权限未知项 | 只读元数据检查只能证明认证、集群描述与 Topic 列表权限；**不能证明生产消息、消费、创建 Topic、删除 Topic、修改配置/ACL 的权限**；执行前以 O2-A 完成且 K1/K2 分别获批（K3 清理时 O2-A+K3）后的实际管理/收发调用验证，任何权限失败或 UnexpectedTopic 状态立即停止并保留脱敏错误 |
| 客户端权限需求 | 测试 Consumer（真实 Kafka Consumer）：集群/Topic 元数据读取（`DESCRIBE`）与专用 Topic `READ`；测试 Producer：专用 Topic `WRITE`（`acks=all`，禁用自动建 Topic 依赖）；AdminClient 辅助：集群/Topic 描述、K1 创建/校验专用 Topic（`CREATE`）、K3 删除专用 Topic（`DELETE`）；不设置消费组、不提交 Kafka 位点、不修改 ACL、不操作 ZooKeeper；`client.id` 使用本任务运行标识 |

只读探针未发现残留进程。

## 7. 仓库外受限证据与脱敏

仓库外受限目录：`/root/cdc-handoff/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-20261217-192236/`（目录 0700，文件 0600）。证据文件：

- `oracle_metadata.txt`、`oracle_metadata_extra.txt`、`oracle_metadata_extra2.txt`、`oracle_tablespace.txt`：身份/权限/对象/六表结构/约束/索引/表空间只读查询输出（含已更正查询错误记录）；
- `KafkaMetadataProbe.java`、`probe-classes/`、`probe-compile.log`、`kafka_metadata_probe.txt`、`probe-stderr.log`：只读探针源码、编译与运行输出；`probe-stderr.log` 仅 3 行 SLF4J NOP 提示，无凭据；
- 以上文件已扫描未包含口令/JAAS/全量配置；本阶段未将任何凭据写入仓库。

## 8. 未决条件与停止点

1. 七个审批包/子项当前状态均为 `PENDING_APPROVAL`：Oracle 环境创建（O1）、测试代码与离线构建（O2-A）、Oracle 测试写入与真实事务 IT（O2-B）、Oracle 清理（O3）；Kafka Topic 创建（K1）、合成消息写入/真实消费（K2，首轮限 31 条、禁止自动复跑/追加）、Topic 删除（K3）均未获批；测试代码新增、Kafka 管理辅助程序、隔离编译、默认禁用检查与离线定向回归纳入 O2-A；真实 Oracle 夹具写入与真实事务 IT 纳入 O2-B；两者分别授权。
2. `LSA03TR01` 建后复核、实际权限/配额/约束验证尚未执行（需 O1 获批）；O1 建后复核通过是真实事务 IT 的前提之一。K1 创建复核通过亦为真实事务 IT 前提；真实事务 IT 还须 O2-A 已完成、O2-B 与 K2 均明确获批。
3. Kafka 创建/生产/消费/删除权限尚未证明（只读限制）；专用 Topic 创建前需再次精确确认不存在；Kafka Topic 创建须 `O2-A 已完成 + K1 获批`，删除须 `O2-A 已完成 + K3 获批`；K2 首轮仅 31 条合成消息，禁止自动复跑或追加，复跑须先报告五项状态并取得新授权。
4. 第二阶段执行前需重新核对：分支/HEAD/工作区、外置配置不可变/0600、Schema 身份与对象精确白名单、Token/Topic 白名单、无既有冲突对象、授权未超期。
5. 若 O1/O2-A/O2-B/O3/K1/K2/K3 中任一未获明确批准，或执行时出现身份不符、资源冲突、真实产品缺陷、错误身份、越界风险、超期，立即停止并保留证据，不自行修复、不扩大权限、不接手既有对象；创建阶段部分成功时不得直接套用完整 `CLEANUP.sql`，须保留现场并另行申请精确清理授权。

**第一阶段到此停止，等待负责人复审与各审批包分别批准。**
