# LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001 · 第一阶段设计方案与审批材料

日期：2026-12-17（UTC+8）
阶段：第一阶段（只读预检与审批材料准备）；**本文件仅供负责人复审，不构成执行授权。**
审批状态：**首版/R1 发布时 O1、O2-A、O2-B、O3、K1、K2、K3 共七个审批包/子项均为 `PENDING_APPROVAL`（历史快照）；其后 O1 经负责人批准（批准版本 `140d87f96df8ec322971fa2ee1cb552aedf01b17`，授权窗口截至 2026-12-19 18:00），2026-12-17 首次执行结果为 FAILED（段 A、B 成功，段 C 因 ORA-20015 中止，资源保留，见 §5.1/§5.4）；O2-A、O2-B、O3、K1、K2、K3 仍未获批；O1 段 C 只读复核须在 R2 远程复审后另行明确授权。材料的 GitHub 发布与远程复审仅用于审阅，不构成任何包的执行授权。**
修订状态：首轮审批修订 `LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-APPROVAL-R1`（静态修订）；`LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R1` 补入 2026-12-17 只读权限核查结论并区分“具备权限”与“获准执行”；本任务 `LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R2` 同步 O1/O3 对 Oracle 19c 默认用户继承授权的授权断言（三处 `DBA_TAB_PRIVS` 检查仅允许精确行出现 0 或 1 次，删除用户后仍严格零残留）、O1 实际执行结果与复核待批状态，并记录修订历史（静态修订，未连接 Oracle/Kafka/ZooKeeper、未执行任何 SQL/命令）。
分支/版本：`develop` / 原审批材料首版发布 `35e4259c79e61717608bced393d99face460d9bd`（首轮修订基准 `25fa325abd532aa587601e86cd95eaa4d98f4ffb`，R1 补充核查基准 `5986684cfd181f5636b2a3e3a39ca0d8237e9b9c`，R2 静态修订基准 `140d87f96df8ec322971fa2ee1cb552aedf01b17`，SETUP.sql blob `b9269973da382df9c33de3f9cc613a7693ee1ad9`）
伴审文件（同为新增审阅材料，未执行）：
- `PRECHECK.md`：环境、Git、代码调用链、Oracle/Kafka 只读预检结论；
- `SETUP.sql`：审批包 O1 完整 DDL/PLSQL（含管理员/所有者分段与失败即停止）；
- `TEST-WRITES.sql`：审批包 O2-B 完整夹具/运行时 SQL 与绑定参数；
- `CLEANUP.sql`：审批包 O3 完整清理 SQL/PLSQL（含分段、归属校验与硬断言）。

## 1. 审批包总览与分别授权原则

| 包 | 性质 | 目标 | 主要操作 | 审阅材料 | 单独授权要求 | 当前状态 |
| --- | --- | --- | --- | --- | --- | --- |
| O1 | Oracle 环境创建 | 开发库 `192.168.174.65:1521/prod.enmotech.com`，新建 Schema `LSA03TR01` | 管理员段 A：CREATE USER/GRANT；`LSA03TR01` 段 B：CREATE TABLE×6/CREATE INDEX×1；管理员段 C：建后强制只读复核 | `SETUP.sql` | 必须单独明确批准 O1；未批准不得执行任何 DDL | 经负责人批准（2026-12-17 20:20 首次执行，批准版本 `140d87f`）；结果 **FAILED**：段 A/B 成功、段 C 因 ORA-20015 中止，资源保留；R2 已静态修订段 C 授权断言（见 §5.1/§5.4）；段 C 只读复核待 R2 远程复审后另行授权 |
| O2-A | 测试代码与离线构建 | 仅在隔离副本与测试源码范围 | 新增 §3.1 所列测试代码（含 Kafka 管理辅助程序 `A03KafkaTopicAdmin`/`A03KafkaAdminIT`）、隔离编译、默认禁用检查、无外部依赖定向回归；**不授权真实 Oracle/Kafka 连接或写入** | 本文件 §3.1/§3.3/§6.1 | 必须单独明确批准 O2-A；不授权任何真实数据库/Kafka 连接、SQL 执行、Topic 或消息操作 | `PENDING_APPROVAL` |
| O2-B | Oracle 测试写入与真实事务 IT | 同上，账号 `LSA03TR01` 自身六表 | 夹具精确 DELETE、预置 INSERT、事务内 CAS UPDATE、五表 MERGE；运行真实事务恢复 IT（与 A03KafkaAdminIT 的 Kafka 管理操作分离） | `TEST-WRITES.sql` + 本文件 §3–§4 | 必须单独明确批准 O2-B；O1/O2-A 获批不等于 O2-B 获批；真实 IT 还须满足 §1 运行前置 | `PENDING_APPROVAL` |
| O3 | Oracle 清理 | 同上，精确 `LSA03TR01` 及其 6 表 | 管理员段 A 前置硬断言、`LSA03TR01` 段 B 自身 DROP TABLE×6 PURGE、管理员段 C 残留硬断言 + DROP USER + 最终硬断言 | `CLEANUP.sql` | 必须单独明确批准 O3；O1/O2-A/O2-B 批准不得推定 O3 获批 | `PENDING_APPROVAL`；R2 已静态修订段 A ORA-20110 授权断言（允许精确自动继承授权行 0 或 1 次），段 C 删除后 ORA-20166 保持严格零残留（见 §5.3） |
| K1 | Kafka Topic 创建 | 开发 Kafka `10.19.16.111:9092`（SASL_PLAINTEXT/PLAIN），Cluster ID `SlUPye50Q9i7z5QndLMe9A` | 仅创建 8 个精确专用单分区 Topic（若不存在）；创建前 describe 复核白名单 | 本文件 §6.2 | 必须单独明确批准 K1；且须 O2-A 已完成（代码已新增并编译）；任何同名冲突停止 | `PENDING_APPROVAL` |
| K2 | Kafka 合成消息写入与消费 | 仅上述 8 个专用 Topic | 首轮授权范围仅 31 条合成消息（含 T05/T06 后续追加及 T08A/T08B 全部）、真实 SASL Consumer 消费；不提交 Kafka 位点、不设消费组；禁止自动复跑或追加新消息 | 本文件 §6.3 | 必须单独明确批准 K2；K1 获批不等于 K2 获批；复跑须先报告并按新授权执行 | `PENDING_APPROVAL` |
| K3 | Kafka 清理（删除） | 仅上述 8 个精确专用 Topic | 精确删除 8 个 Topic 及其内全部本任务消息；不动其他 Topic/正式 Topic | 本文件 §6.5 | 必须单独明确批准 K3；且须 O2-A 已完成（AdminClient 辅助程序已编译）；K1/K2 批准不得推定 K3 获批 | `PENDING_APPROVAL` |

**执行前置（分别授权，互不推定）：**
- **O1 单独授权 Oracle 隔离资源创建**；未获批不得执行任何 DDL。O1 建后复核通过是可进入真实 Oracle 测试/Fixture 写入（O2-B）与真实事务 IT 的必要条件之一。
- **O2-A 仅授权测试代码新增、Kafka 管理辅助程序、隔离编译、默认禁用检查与离线定向回归**，不授权任何真实 Oracle/Kafka 连接或写入。O2-A 与 K1 分别获批后，才允许执行创建 Topic 所需的精确 AdminClient 管理操作（含创建前 describe/校验与创建）；O2-A 与 K3 分别获批后，才允许执行批准的 Topic 清理管理操作（describe/删除），并须注意授权有效期。Kafka 管理辅助程序与真实事务恢复 IT 分开定义、分开授权。
- **K1 单独授权 Topic 创建**；K1 获批不等于 K2/K3 获批。**K2 单独授权合成消息写入/真实消费（首轮限 31 条）**；K2 获批不等于 K3 获批。
- **运行真实事务恢复 IT（`A03TransactionRecoveryIT`）必须同时满足：O1 建后复核通过 + O2-A 已完成 + K1 创建复核通过 + O2-B 明确获批 + K2 明确获批。**
- **清理阶段必须满足 O3 单独获批（Oracle）与 K3 单独获批（Kafka），两者互不推定。** 任一包/子项未批准，不执行对应操作并保持现场。
- **建议执行顺序：`O1 → O2-A → K1 → O2-B 与 K2 → O3 与 K3`**（其中 O2-A 可在 O1 获批后独立完成；O2-B 与 K2 可并行报批，真实事务测试必须满足上述全部前置条件后统一执行；O3 与 K3 互不推定）。
**本文件所有 SQL/PLSQL 的完整可审阅正文在 `SETUP.sql`、`TEST-WRITES.sql`、`CLEANUP.sql` 同目录文件中逐条列出；Kafka 完整消息样例、计数、命令与范围在本文件 §6 逐条列出，不以路径或伪代码代替。**

## 2. 测试标识、资源与数据设计

### 2.1 隔离资源

- 短名称 Schema / 用户：`LSA03TR01`（已核实不存在；不复用历史 LSACC/LSA03* 账号）。
- 数据库：使用已确认开发库 `192.168.174.65:1521/prod.enmotech.com`；`SETUP.sql`/`CLEANUP.sql` 严格分段：管理员段 A/段 C 以 `&&expected_admin_user` 按字典中的精确用户名核对身份（不能为空，普通用户名使用大写）、`DB_NAME` 与所需系统权限；建表/删表段 B 必须以 `LSA03TR01` 新连接执行，并在每次建表/建索引/删表前断言 `DB_NAME=PROD`、`SESSION_USER=LSA03TR01`、`CURRENT_SCHEMA=LSA03TR01`、`CURRENT_USER=LSA03TR01`；禁止以单一账号执行整份脚本。测试运行连接断言 `SESSION_USER=LSA03TR01`、`CURRENT_SCHEMA=LSA03TR01`、六表 OWNER=`LSA03TR01`、无同义词/DB 链接/触发器。
- 隔离表：6 张与生产 CDC 同构的表，全部为 `LSA03TR01` 自身拥有；无额外任务配置表（测试不加载 `KafkaStatsConsumerStartup`，不读取正式任务配置）。
- 运行标识：`A03TR01`；所有专用 Topic、TASK_CODE、DIM_VALUE、client.id、证据文件名均带该标识。
- 专用 Topic（共 8 个，单分区 `partition 0`，副本因子 `1`，无自定义配置覆盖，创建需 K1 单独批准）：
  - `cdc.a03tr01.t01`
  - `cdc.a03tr01.t02`
  - `cdc.a03tr01.t03`
  - `cdc.a03tr01.t04`
  - `cdc.a03tr01.t05`
  - `cdc.a03tr01.t06`
  - `cdc.a03tr01.t07`
  - `cdc.a03tr01.t08`（T08A 与 T08B 共用；按顺序分别使用互不重叠的连续 offset 区间与不同 TASK_CODE）
- 正式 Topic `cdc.sync.server.logs.v1` 禁止读写业务数据、禁止复用正式位点/消费组/配置行；测试客户端不设置 `group.id`、不调用 `commitSync/commitAsync`、`enable.auto.commit=false`、`auto.offset.reset=none`，并在测试侧 `clientProperties` 副本中显式加入 `allow.auto.create.topics=false`（不修改生产代码）。

### 2.2 TASK_CODE 与预期位点/持久化行

| 用例 | TASK_CODE | TOPIC_NAME | 全新环境 P | 全新环境 Q | 消息数（首轮） | 预期持久化统计行 | 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| T01 | `LSA03TR01_T01` | `cdc.a03tr01.t01` | 0 | 5 | 5 | 13 | 有效成功2、错误2、无效1 |
| T02 | `LSA03TR01_T02` | `cdc.a03tr01.t02` | 0 | 3（仅预期，故障回滚） | 3 | 0（仅位点 P） | CAS 后、首条统计写入前抛错 |
| T03 | `LSA03TR01_T03` | `cdc.a03tr01.t03` | 0 | 3（仅预期，故障回滚） | 3 | 0（仅位点 P） | 累计 MERGE 已执行后抛错 |
| T04 | `LSA03TR01_T04` | `cdc.a03tr01.t04` | 0 | 3（仅预期，故障回滚） | 3 | 0（仅位点 P） | 五表均写入后、实际提交前抛错 |
| T05 | `LSA03TR01_T05` | `cdc.a03tr01.t05` | 0 | 4 | 4（3+1 后续） | 12 | 代理提交后测试包装器抛错一次 |
| T06 | `LSA03TR01_T06` | `cdc.a03tr01.t06` | 0 | 4 | 4（3+1 后续） | 12 | 提交后关闭消费者/丢弃内存，新引擎恢复 |
| T07 | `LSA03TR01_T07` | `cdc.a03tr01.t07` | 0 | 3 | 3 | 7 | 提交异常后恢复读位点连续有限失败再放行 |
| T08A | `LSA03TR01_T08A` | `cdc.a03tr01.t08` | 0 | 3 | 3 | 7 | T03 型回滚后同进程重试；再次重启不重复 |
| T08B | `LSA03TR01_T08B` | `cdc.a03tr01.t08` | 3 | 6 | 3 | 7 | T04 型回滚后关闭旧实例，新引擎重读同一批；再次重启不重复 |

说明：
- 上表“全新环境 P/Q”用于审阅示意；实际执行以本次每条消息同步发送回执的 `topic/partition(0)/offset` 为准。首轮仅限 31 条；复跑须先按 §3.3/§6.3 向负责人报告并取得新的明确授权，获批后先按精确 TASK_CODE 重置夹具，再以本次实际首条 offset 作为 P、实际最后处理记录 offset+1 作为 Q，不假设全新为 0，也不假设一次 poll 必取满。
- 共 9 个 TASK_CODE、8 个 Topic、31 条合成消息（首轮）；单次完整运行持久化统计行最多 58 行 + 位点行 9 行 = 67 行。每次 `commitBatch` 事务内最多 1 次 CAS UPDATE 与按批次实际键数产生的 MERGE（紧凑夹具完整批固定 7 次：累计1、日1、小时1、维度累计2、维度每日2）；T02/T03/T04/T07/T08 的故障事务内写入随后由 Spring 回滚。
- 每例 TASK_CODE 可在隔离 Schema 中独立存在数据；测试按精确 TASK_CODE 读取/比对，不使用跨任务共享统计键，不触碰 CDC 正式任务码。

### 2.3 合成消息完整样例与数量（Kafka K2 审批）

所有消息体中的 `businessOffset` 均为业务字段，仅作为可识别合成标记，明显不同于实际 Kafka offset（例如 900001 对 0），不参与解析、聚合或统计（解析器忽略未知字段）。消息均为 UTF-8 JSON，Producer 使用 `StringSerializer`，无 key（key=null），同步 `send().get()` 保存回执。

1) T01（Topic `cdc.a03tr01.t01`，5 条）：
   - offset 0 有效成功：`{"resultCode":0,"targetTime":"2026-12-16 09:15:00","sourceDataSourceId":"A03TR01-SRC-A","targetDataSourceId":"A03TR01-TGT-A","businessOffset":900001}`
   - offset 1 有效错误：`{"resultCode":1,"targetTime":"2026-12-16 10:05:00","sourceDataSourceId":"A03TR01-SRC-A","targetDataSourceId":"A03TR01-TGT-B","businessOffset":900002}`
   - offset 2 有效成功（仅 insertTime）：`{"resultCode":0,"insertTime":"2026-12-16 10:20:00","sourceDataSourceId":"A03TR01-SRC-B","targetDataSourceId":"A03TR01-TGT-A","businessOffset":900003}`
   - offset 3 有效错误：`{"resultCode":1,"targetTime":"2026-12-16 11:00:00","sourceDataSourceId":"A03TR01-SRC-B","targetDataSourceId":"A03TR01-TGT-A","businessOffset":900004}`
   - offset 4 无效消息（最后一条无效）：`{"businessOffset":900005,"note":"A03TR01 invalid missing resultCode"}`
   - 预期：有效成功 2、有效错误 2、总有效 4；无效消息跳过不计数但推进位置；Q=5。

2) 紧凑夹具序列（3 条，用于 T02/T03/T04/T07/T08A/T08B；各 Topic 使用下列模板，仅 `businessOffset` 前缀按用例区分）：
   - 第 1 条有效成功：`{"resultCode":0,"targetTime":"2026-12-17 09:10:00","sourceDataSourceId":"A03TR01-SRC-F","targetDataSourceId":"A03TR01-TGT-F","businessOffset":<用例前缀>001}`
   - 第 2 条有效错误：`{"resultCode":1,"targetTime":"2026-12-17 09:25:00","sourceDataSourceId":"A03TR01-SRC-F","targetDataSourceId":"A03TR01-TGT-F","businessOffset":<用例前缀>002}`
   - 第 3 条无效消息（最后一条无效）：`{"businessOffset":<用例前缀>003,"note":"A03TR01 invalid missing resultCode"}`
   - T08A/B 使用以下明确列举的 6 位值（四位前缀接 01、02、03），其余前缀接 001、002、003。前缀取值：T02=912、T03=913、T04=914、T07=917、T08A=9181（即 918101/918102/918103）、T08B=9182（918201/918202/918203）；均仅作标记。
   - 预期有效成功 1、有效错误 1、总有效 2；有效时间 2026-12-17 09 时；Q=P+3（若一次轮询切片完整，见实际切片核算）。

3) T05（Topic `cdc.a03tr01.t05`，4 条）：
   - 初始 3 条紧凑模板，前缀 915（`businessOffset` 915001/915002/915003）；
   - 后续追加第 4 条有效成功（offset=P+3）：`{"resultCode":0,"targetTime":"2026-12-17 11:05:00","sourceDataSourceId":"A03TR01-SRC-FU","targetDataSourceId":"A03TR01-TGT-FU","businessOffset":915101}`
   - 预期先提交 3 条批（7 统计行），提交后包装器独立核对并抛错一次；恢复后不重复，追加记录成功提交后统计 12 行，Q=P+4。

4) T06（Topic `cdc.a03tr01.t06`，4 条）：
   - 初始 3 条紧凑模板，前缀 916（916001/916002/916003）；
   - 后续追加第 4 条有效成功（offset=P+3）：`{"resultCode":0,"targetTime":"2026-12-17 11:05:00","sourceDataSourceId":"A03TR01-SRC-FU","targetDataSourceId":"A03TR01-TGT-FU","businessOffset":916101}`
   - 预期提交初始批后关闭引擎/消费者并丢弃内存，新 Consumer/新 Engine 从库内 Q 恢复读取追加记录一次，最终统计 12 行，Q=P+4。

5) T08（Topic `cdc.a03tr01.t08`，6 条；**T08A 与 T08B 严格串行，不并发写入或消费**）：
   - T08A 连续 3 条紧凑模板，前缀 9181（实际 offset 区间由发送回执确定，全新为 0..2）；
   - **先完整执行并结束 T08A**（故障回滚、同进程重试提交 Q、再次重启不重复验证均完成），然后调用并确认 `engine.close()`、真实 Consumer 已关闭；在关闭确认后才向 `t08` 写入 T08B 的 3 条消息；
   - T08B 连续 3 条紧凑模板，前缀 9182，实际 offset 区间由发送回执确定，必须紧接 T08A 区间且不重叠（全新为 3..5）；`P_B` 取 T08B 首条发送回执 offset，并断言 `P_B` 等于 T08A 区间结束 offset、且 T08B 的 poll 切片 offset 集合仅落在 T08B 区间内；
   - 两个 TASK_CODE 分别预置位点到各自区间首 offset：T08A 的消费者只读取 T08A 区间，T08B 关闭前无 T08B 消息、T08B 从 `P_B` seek 起读且不会读到 T08A 区间；六表数据按不同 `TASK_CODE` 隔离，因此虽共用 Topic 但无消息交叉、无键污染。

合计：T01 5 + T02 3 + T03 3 + T04 3 + T05 4 + T06 4 + T07 3 + T08 6 = **31 条/首轮**（K2 首轮授权上限；其中 T05/T06 的第 4 条后续追加记录与 T08A/T08B 的全部 6 条均已计入本 31 条，不是额外消息）。**禁止自动重新执行整轮生产或追加新的测试消息**；如需复跑，须先向负责人报告：失败原因及已完成用例、各 Topic 已发送消息数量与实际 offset、Oracle 位点及隔离统计表状态、是否需要重置夹具、预计追加消息数量及影响范围，并取得新的明确授权后方可执行；清理 K3 删除精确 Topic 后归零。

## 3. 第二阶段测试代码、最小装配与隔离构建计划

### 3.1 允许新增的精确测试文件（审批包 O2-A 获批后才创建；本阶段均未创建）

目录：`backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/`

| 文件 | 职责 |
| --- | --- |
| `A03TransactionRecoveryIT.java` | T01～T08 专项集成测试入口；`*IT` 命名默认不被 Surefire 执行；`@EnabledIfSystemProperty(named="a03it.enabled", matches="true")` 显式启用，否则跳过且不连接任何外部资源 |
| `A03KafkaAdminIT.java` | Kafka 管理辅助测试入口（`describe/create/delete`），由 `-Da03it.adminCommand` 显式选择；精确 Topic 白名单、Cluster ID 校验、分区=1/副本=1 校验、脱敏结果落盘；默认跳过 |
| `A03ItSpringConfig.java` | 最小非 Web Spring 配置：`@Configuration @EnableTransactionManagement`；Hikari DataSource（仅 `LSA03TR01`，最大池 4、连接超时 10s）、`DataSourceTransactionManager`、`MybatisSqlSessionFactoryBean` + 六 Mapper、`JdbcTemplate`、真实 `KafkaStatsResultWriter`、真实 `KafkaStatsBatchService`（Spring 事务代理）；不注册 Web、不注册 `KafkaStatsConsumerStartup`、不加载正式配置监听器 |
| `A03ExternalConfigLoader.java` | 通过 Spring `YamlPropertySourceLoader` 读取仓库外 `application.yml`，用生产 `KafkaConnectionProperties` + `KafkaClientPropertiesBuilder` 构造客户端属性；读取仓库外 0600 DB 属性文件；不打印/不落盘任何口令、JAAS、全量配置 |
| `A03IndependentSnapshotVerifier.java` | 每次核对用 `DriverManager` 新建物理连接，先 `SET TRANSACTION READ ONLY`，记录 SESSION_USER/CURRENT_SCHEMA/SID 并断言 `LSA03TR01`，查询六表精确 TASK_CODE 的行级结果并比对预期账本，随后 ROLLBACK 并关闭连接 |
| `A03CountingConsumerFactory.java` | 包装生产 `DefaultKafkaConsumerFactory`，返回真实 `KafkaConsumer` 的动态代理；记录 assign/seek/beginningOffsets/endOffsets/poll/close 顺序与每次 poll 的真实切片（topic/partition/offset/value），断言无 group.id/无自动提交/禁用自动建 Topic |
| `A03CountingParser.java` | 继承生产 `KafkaLogMessageParser`，只计数 parse 调用（总数/有效/无效），解析逻辑仍调用生产实现 |
| `A03CommitBoundaryCommitter.java` | 实现 `KafkaStatsBatchCommitter` 并委托给 Spring 代理的 `KafkaStatsBatchService`；记录 read/init/commit 调用顺序、次数、入参与返回；实现 T05 提交后独立核对并一次性抛错、T07 恢复读有限失败注入与精确计数；断言自身不包裹测试方法级事务 |
| `A03MyBatisFaultInterceptor.java` | MyBatis `Interceptor`（拦截 `Executor.update` 与 `StatementHandler.prepare`）；记录每条真实写入的 statement id、绑定参数、影响行数、实际连接 SID、`TransactionSynchronizationManager.isActualTransactionActive()`；按测试侧一次性钩子在指定目标 SQL 执行后、事务提交前抛异常；捕获事务内同连接证据（读）并在钩子未命中时判失败而非跳过 |
| `A03FixtureProducer.java` | 真实 `KafkaProducer`（SASL 配置来自受限文件；`acks=all`、`max.in.flight.requests.per.connection=1`、`enable.idempotence=true`、每次同步 send `.get()`），返回每条消息的完整回执（topic/partition/offset/timestamp）；发送前精确校验 Topic 存在与分区数=1 |
| `A03ExpectedLedger.java` | 独立预期账本：仅由测试侧合成消息定义与实际 poll 切片（offset 集合）手工计算有效/无效、成功/错误、日/小时/两维度预期增量与行级快照，不使用生产解析器/聚合器/写入器计算预期值 |
| `A03KafkaTopicAdmin.java`（辅助类，可被 `A03KafkaAdminIT` 调用） | 仅对 8 个精确 Topic 白名单执行 AdminClient describe/create/delete；校验 Cluster ID/partition 1/replication 1；拒绝任何非白名单、通配符或已存在冲突对象；不输出凭据 |
| `A03TestMessages.java`（辅助类） | 集中定义 §2.3 有限合成消息文本/预期元数据；仅测试代码使用 |

说明：上述文件均为新增测试侧代码，属于 O2-A 授权范围（其中 `A03KafkaTopicAdmin.java`/`A03KafkaAdminIT.java` 为 Kafka 管理辅助程序，与 `A03TransactionRecoveryIT.java` 真实事务恢复 IT 分开定义、分开授权）；不修改生产代码、`pom.xml`、正式配置、既有测试、基线文档；若实际实现需要额外文件或依赖，停止并回报，不自行扩大范围。O2-A 不授权任何真实 Oracle/Kafka 连接或写入。

### 3.2 最小上下文与事务/注入关键断言

- 测试不启动 `SpringBootApplication` Web 上下文；用 `AnnotationConfigApplicationContext` 注册 `A03ItSpringConfig` 与真实 bean。不得注册 `KafkaStatsConsumerStartup`、`KafkaStatsConfigLoader`、正式 Topic 解析器或任何自动启动消费者。
- 真实 Spring 事务：`@EnableTransactionManagement` + `DataSourceTransactionManager(dataSource)`；`KafkaStatsBatchService` bean 由上下文通过 Spring 事务代理创建；断言 `AopUtils.isAopProxy(batchService)` 且其事务属性为 `REQUIRED/rollbackFor=Exception.class`；测试方法、包装器调用外层及独立核对均不持有包裹整个用例的事务；调用 `commitBatch` 前后断言 `TransactionSynchronizationManager.isActualTransactionActive()` 分别为 false/false（事务代理内部为 true）。
- 同数据源/同事务证据：`A03MyBatisFaultInterceptor` 对 CAS 与五表 MERGE 的每条真实写入记录 `StatementHandler.prepare` 传入的物理连接 SID、事务活动标记与 statement id；断言 CAS 与所有 MERGE 的 SID 相同、事务活动=true、所有语句均为测试 `LSA03TR01` 数据源；独立核对连接 SID 不同且处于 `SET TRANSACTION READ ONLY` 新快照。
- 真实写入点命中：每条关键 SQL 由真实 Mapper 执行并返回影响行数；故障钩子仅在 `proceed()` 返回后按精确 statement id/影响行数/序号触发，断言目标 SQL 实际执行次数与位置；禁止在代理调用外层或 Mockito 中伪造事务回滚。
- 提交异常/恢复语义：T02/T03/T04/T07/T08 在事务内部抛一次性测试异常，由 Spring 回滚；T05 在真实事务代理成功返回后、包装器返回引擎前，先用独立连接确认 Q 与五表已提交，再抛一次性异常，明确仅模拟“调用方观察到异常而数据库已提交”，不宣称 Oracle 网络确认包丢失。
- 独立核对：每次用全新物理连接，先 `SET TRANSACTION READ ONLY`（必须为事务首条语句），记录 SESSION_USER/CURRENT_SCHEMA/SID、时间与原始结果；查询位点与五表精确 TASK_CODE 行级数据；不在引擎内/同一连接/旧快照上核对；核对代码自身异常不得被引擎吞掉导致假阳性，测试外独立记录并断言注入次数、实际故障来源、前置条件与最终结果。
- 前置条件与防假阳性：
  - 每个故障批必须由实际 poll 切片确认至少包含一条有效记录（具备合法 `resultCode`、有效时间与两个维度，能触发五表写入）；未命中预定条件直接 fail，不判通过；
  - T01、T05、T06、T08 处理循环基于实际 poll 切片和发送回执计算每批 P/Q 与预期增量，循环有最大轮次/超时保护；
  - T05/T06/T07/T08 独立断言注入触发次数精确等于 1 或约定有限次数；未触发或触发多次 fail；
  - 每次重启/新引擎前断言旧引擎 `close()` 完成、消费者真实关闭；新实例从库内位点恢复。

### 3.3 隔离构建与测试命令（按 O2-A / O2-B 等授权分别执行；第一阶段禁止）

- 隔离副本：在仓库外受限目录（如 `/root/cdc-handoff/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-20261217-192236/build/`，目录 0700）以 `git archive HEAD` 导出干净源码，再复制已获批新增测试文件到对应目录；不影响/不生成主工作区 `target`；使用预装 JDK 8 `/usr/java/latest` 与 Maven `/usr/local/maven/bin/mvn`，本地仓库 `${HOME}/.m2/repository` 只读复用，不替换环境。不得跳过安全检查、不得修改 pom。
- 编译检查（O2-A 授权；JDK 8）：
  `timeout 300s mvn -f <隔离副本>/backend/pom.xml -DskipTests test-compile`
- 默认禁用验证（O2-A 授权；证明正常测试选择不访问外部资源）：
  `timeout 120s mvn -f <隔离副本>/backend/pom.xml -Dtest=A03TransactionRecoveryIT,A03KafkaAdminIT test`
  预期：两个 `*IT` 因未传 `-Da03it.enabled=true` 被跳过（Surefire 统计 skipped，不建立任何 DB/Kafka 连接；可在测试中加 `@BeforeAll` 二次断言系统属性并检查无外部连接）。
- 已批准的定向真实事务 IT（**必须同时满足：O1 建后复核通过 + O2-A 已完成 + K1 创建复核通过 + O2-B 明确获批 + K2 明确获批**）：
  `timeout 300s mvn -f <隔离副本>/backend/pom.xml -Dtest=A03TransactionRecoveryIT -Da03it.enabled=true -Da03it.db.config=<仓库外0600 DB属性文件> -Da03it.kafka.config=/agent/cdc-config-platform-config/application.yml -Da03it.evidence.dir=<仓库外0700证据目录> test`
- Kafka 管理辅助命令（`A03KafkaAdminIT`）：只读 describe 与 create 须同时满足 O2-A 已完成（已新增并编译）与 K1 单独获批；delete 及删除前 describe 须同时满足 O2-A 已完成与 K3 单独获批；两种情形均受对应授权有效期约束（详见 §6.1）。
- 不接外部系统的既有回归（O2-A 授权；不运行 `OracleReadOnlySnapshotIntegrationTest` 等外部集成）：
  `timeout 300s mvn -f <隔离副本>/backend/pom.xml -Dtest=KafkaStatsConsumerEngineTest,KafkaStatsBatchServiceTest,KafkaBatchAggregatorTest,KafkaStatsResultWriterTest,KafkaStatsSpringContextTest,KafkaLogMessageParserTest,KafkaStatsTopicResolverTest,KafkaStatsConfigLoaderTest,DimKeyBuilderTest test`
  预期仅现有单元/上下文测试，不连接外部系统；报告实际执行数/通过数/失败数/跳过数。
- 不运行全量集成测试；不启动应用、平台后端、前端、sync-server、Broker；任何未批准外部测试不得因构建默认行为运行。
- 上限与取消：每用例 JUnit `@Timeout` 30s，单个 IT 总计 ≤ 240s，Maven 总超时 300s；测试内 Kafka 属性使用 `pollTimeoutMs=1000`、`retryBackoffMs=50` 及记录型 `Sleeper`（仅测试参数，不改生产配置）；取消方式：Ctrl-C/`timeout` 终止 Maven 测试进程；用例 `finally`/`@AfterEach` 关闭真实 Consumer、Producer、AdminClient 与上下文，保留已提交隔离数据原状等待复审；不自动执行清理。超期/失败/身份异常立即停止本任务客户端并保留证据。
- 复跑限制：**禁止自动重新执行整轮生产或追加新的测试消息**。首轮 K2 授权仅覆盖 31 条合成消息（含 T05/T06 后续追加及 T08A/T08B 全部记录）。如需复跑，须先报告失败原因及已完成用例、各 Topic 已发送消息数量与实际 offset、Oracle 位点及隔离统计表状态、是否需要重置夹具、预计追加消息数量及影响范围，取得负责人新的明确授权后，才可在未超授权、隔离资源仍属本次任务、前置复核通过时执行：先按 O2-B 允许的精确 TASK_CODE 重置夹具，再以本次发送回执实际 offset 计算 P/Q；不复用旧结果快照。测试方案内部既定的消费重试、故障恢复、重启重读与“额外生产新消息”严格区分，不得以此影响 T05～T08 原定恢复验证。

### 3.4 与 A04 / A12 / A42 的关系

- 本专项针对 A03 遗留“提交失败、结果未知与重启恢复”子项补充真实 Oracle 事务级证据；不重做 A04/A12/A42 历史验收，不修改其状态或历史结论。
- A04（全批无效→诊断/推进/累计不变）：T01 包含最后一条无效消息，验证无效跳过不计数但推进位点；本专项不替代 A04 独立结论。
- A12（同一起始位点重复提交→仅生效一次/小时单行；CAS 冲突）：T02–T04 验证 CAS 与五表同事务回滚，T05/T06/T08 验证已提交 Q 恢复不重复累计；与 A12 的真实 CAS 竞争互补，但不重跑 A12。
- A42（前后快照与有效/跳过/时间/维度增量核算；CAS 冲突及提交异常恢复无重复）：本专项使用独立物理连接只读快照与独立预期账本支持同口径核算，并补充真实事务回滚/重启恢复证据；不更改 A42 正式判定。

## 4. T01～T08 实施方案

| 用例 | 真实执行步骤 | 注入/计数点与预期证据 | 核心断言（独立连接/事务与计数） |
| --- | --- | --- | --- |
| T01 | 预置 TASK_CODE 位点 P；真实引擎 `open()` 后受控循环 `processOnce()`，以 batchSize 适配 5 条消息，按实际 poll 切片逐批消费；每批前后独立只读快照；记录每批实际切片 offset/value 与发送回执 | 不注入故障；记录真实 poll 切片（不假设一次取满）、parse 计数（含坏消息异常）、CAS/MERGE 真实执行与行数、事务 SID | 最终库内位点 Q=实际最后处理记录 offset+1；有效 4（成功2/错误2）、无效 1 不计数但推进位点；五表逐键增量与独立账本一致（13 持久行：累计1/日1/小时3/维度累计4/维度每日4）；坏消息无对应统计行；每批 CAS 与 MERGE 同事务 SID |
| T02 | 预置 P；真实引擎处理紧凑批；测试拦截器在 `KafkaOffsetMapper.casAdvance` 真实执行返回 1 行后、第一条统计 MERGE 前抛一次性异常 | 记录 CAS 执行与影响行数=1、事务 active=true、连接 SID；断言注入触发 1 次、CAS 确实命中且统计 MERGE 执行 0 次；异常由 Spring 回滚，引擎进入恢复读库 | 独立新连接仍读 P；五表保持批前空基线（0 行；复跑重置后）；无残留新键/累计变化；恢复读库返回 P |
| T03 | 预置 P；真实批次执行 CAS + 累计统计 `CumulativeOverviewMapper.mergeIncrement` 真实 MERGE 返回 1 行后、其余表写入前抛一次性异常 | 断言 CAS 1 行、累计 MERGE 1 行已真实执行、其余四表 MERGE 未执行、同事务 active/SID；注入 1 次 | 独立新连接读 P；五表（包括已执行的累计表）全部回滚为空基线，无残留新键或累计变化 |
| T04 | 预置 P；真实事务内执行 CAS 与五表全部 MERGE（紧凑批 7 条：1/1/1/2/2）；在事务内通过同一绑定连接读取未提交行与位点留证后，在实际提交前抛一次性异常 | 断言全部 7 条 MERGE 与 CAS 均真实执行、事务 active、同 SID；事务内证据显示临时可见 Q 行与预期 7 行统计；注入 1 次；异常传出事务代理后 Spring 回滚 | 独立新连接（事务外）读 P 且五表全部为批前空基线（0 行），证明全部回滚无残留；记录事务内执行证据与事务外回滚结果 |
| T05 | 预置 P；真实引擎完成紧凑批事务（代理成功提交）；包装器在事务代理返回后、向引擎返回前，用独立只读连接确认库内 Q 与 7 行统计已提交，随后一次性抛异常；引擎同轮进入恢复读库；测试追加 FU 记录（offset=Q）后继续受控 `processOnce()` 直至消费 | 断言代理已提交（独立连接看到 Q/7 行）后才抛错且仅 1 次；恢复读 `readNextOffset` 返回 Q；后续解析/提交计数不重复累计 | 引擎按已提交 Q 恢复；下一轮不重复累计（独立快照仍 7 行）；追加的可辨识 FU 记录被续读一次，最终位点 Q_fu、统计 12 行与独立账本一致；注入来源为测试包装器且各计数精确 |
| T06 | 预置 P；真实引擎完成紧凑批成功提交（到达 Q、7 行）；调用旧引擎 `close()` 确认真实 Consumer 关闭并丢弃内存状态；追加 FU 消息（offset=Q）；新建真实 Consumer（新工厂实例）与新引擎从同一隔离库 `open()`/`processOnce()` | 断言旧 consumer 已关闭、新 consumer 从库内 Q 定位（seek(Q)）；记录新引擎实际 poll 仅含 FU 记录、解析 1 条、CAS 从 Q 到 Q+1；无旧数据重读 | 独立快照旧批不被重计；FU 仅计一次；最终位点 Q_fu、统计 12 行与独立账本一致；真实新客户端/新引擎证据齐全 |
| T07 | 预置 P；真实批次用 T03 型一次性故障使事务回滚并触发引擎恢复；包装器对后续恢复阶段 `readNextOffset` 连续注入 2 次有限失败后放行真实查询；每次失败后受控调用 `processOnce()` 记录恢复流程；恢复成功后下一轮重新消费 | 记录注入次数精确=2、失败来源与顺序：恢复失败期间 poll/parse/commit 计数保持不变（不增加）；第 3 次恢复读真实返回 P、状态 READY/seek(P)；随后真实批成功提交 Q | 恢复未成功期间无新增 poll/解析/提交；放行后从库内 P 继续，最终位点 Q、统计 7 行与一次成功等价；恢复读失败异常由测试侧可证实来源，非产品/Mock 假象 |
| T08 | 分两个子例（T08A、T08B **严格串行**，共用 `t08` 但独立 TASK_CODE/互不重叠 offset 区间）：先执行 T08A：从 T03 型已证明回滚现场（独立快照 P/0 行）在同一旧引擎同进程继续 `processOnce()` 重读同一批并提交 Q；随后再次新建引擎重启验证不重复；再调用并断言 `engine.close()` 与真实 Consumer 已关闭。确认关闭后才向 `t08` 生产 T08B 的 3 条消息（`P_B`=首条回执 offset=T08A 区间结束 offset）；随后执行 T08B：从 T04 型已证明回滚现场（独立快照 P_B/0 行）关闭旧引擎/消费者，新建消费者与新引擎从 `P_B` 重读 T08B 区间一批并提交 Q；随后第三次重启验证不重复 | 断言 T08A/T08B 各自的故障/回滚前置证据可追溯且独立重建；T08A 关闭 Consumer 后才生产 T08B，断言 T08A poll 切片只含 9181 前缀/其区间、T08B poll 切片只含 9182 前缀/其区间且 `P_B`=T08A 区间结束 offset、两区间无交叠；同进程重试与重启后均重新读取各自 P、重新解析/聚合并一次提交 Q；真实 CAS/MERGE 命中与预期 7 统计行一致；重启时无新增 CAS/统计变化 | T08A/T08B 五表结果均与一次成功等价（各 7 行，按各自 TASK_CODE 隔离），位点 Q（T08A=P+3，T08B=P_B+3）；无跨区间消息消费；再次重启位点/五表不变、无重复累计；T08A 同进程重试与 T08B 跨实例恢复分别有独立连接证据 |

### 4.1 关键故障点补充说明（T04 / T05 / T08）

**T04：如何确保五表 MERGE 已真实执行且异常发生在 COMMIT 之前**

- `A03MyBatisFaultInterceptor` 拦截真实 MyBatis `Executor.update`：对每条写入调用 `proceed()` 后记录 statement id、`taskCode` 绑定参数、实际影响行数、事务绑定连接 SID、`TransactionSynchronizationManager.isActualTransactionActive()` 与执行序号。
- 紧凑批预期精确执行序列为：`KafkaOffsetMapper.casAdvance`→`CumulativeOverviewMapper.mergeIncrement`×1→`DailyOverviewMapper.mergeIncrement`×1→`HourlyOverviewMapper.mergeIncrement`×1→`DimCumulativeMapper.mergeIncrement`×2→`DimDailyMapper.mergeIncrement`×2（共 1 次 CAS + 7 次 MERGE）。仅当全部语句均按该序列由真实 Mapper 执行且影响行数均为 1、全部处于 `isActualTransactionActive()==true` 且同一连接 SID 时，才在最后一条 `DimDailyMapper.mergeIncrement` 的 `proceed()` 返回之后抛出一次性测试异常。
- 若任一预期语句未命中、次数/顺序不符、影响行数不为 1 或事务非活动，测试直接失败，不判定为“五表全部执行后回滚”；禁止用 mock 或代理外层伪造。
- 抛错前在同一事务绑定连接/同一未提交事务内读取位点与五表，记录临时可见的下一版本 `NEXT_OFFSET=Q`（P+3）及 7 行预期统计行（累积/日/小时/维度累计 2/维度每日 2）；此时日志/断言确认 `isActualTransactionActive()==true` 且异常抛出时 `commitBatch` 尚未返回、Spring 事务代理尚未执行 commit（异常传出 `@Transactional(rollbackFor=Exception.class)` 方法后由 Spring 回滚）。
- 抛出异常后等待事务代理完成回滚，再由全新独立物理连接只读确认位点仍为 P、五表 0 行，作为“真实写入过但已回滚”的外部证据。

**T05：如何确保真实 Spring 事务已提交，并由独立物理连接确认后才抛出模拟异常**

- `A03ItSpringConfig` 使用 `@EnableTransactionManagement` + `DataSourceTransactionManager` 与真实 `KafkaStatsBatchService` bean；断言 `AopUtils.isAopProxy(batchService)` 为 true 且事务属性为 `PROPAGATION_REQUIRED`/`rollbackFor=Exception.class`。测试包装器与测试方法均不开启包裹整个用例的事务；包装器调用前断言 `TransactionSynchronizationManager.isActualTransactionActive()==false`。
- 包装器调用 Spring 事务代理的 `commitBatch(...)`：代理正常返回即表示真实事务已成功提交（无异常）。返回后立即断言 `isActualTransactionActive()==false`，随后才创建全新的 `DriverManager` 物理连接（与事务内记录 SID 不同，首条语句 `SET TRANSACTION READ ONLY`），读取并断言 `SESSION_USER`/`CURRENT_SCHEMA=LSA03TR01`、位点 `NEXT_OFFSET=Q`（P+3）及五表 7 行已持久可见；记录该独立连接 SID、时间与原始结果。
- 只有在独立物理连接确认已提交之后，包装器才向引擎抛出一次性模拟异常（异常位于事务边界之外，不会触发 Spring 回滚已提交数据，也不等同于 Oracle 网络确认包丢失）。若独立连接未看到 Q 与 7 行、或调用前后任一时点仍处于活动事务，测试先失败且不抛出该模拟异常，不得将未提交状态误记为“已提交后调用方异常”。

**T08：共用 Topic 时的串行消息隔离**

- 采用严格串行：先发送并完整执行 T08A（含故障回滚、同进程重试提交 Q、重启不重复验证），再调用 `engine.close()` 并断言 T08A 的真实 Consumer 已关闭；只有关闭确认之后才向 `cdc.a03tr01.t08` 写入 T08B 的 3 条消息，随后才创建/启动 T08B 的新 Consumer 与引擎。
- 消息按发送回执确定区间：T08A offset 区间 `[P, P+3)`，T08B 首条 offset 为 `P_B=P+3`、区间 `[P_B, P_B+3)`，两区间连续且不重叠；断言 T08A 收到的 poll 切片均落在 T08A 区间且 `businessOffset` 前缀 9181，T08B 的 poll 切片均落在 T08B 区间且前缀 9182，无跨区间消息。
- 两个子例使用独立 `TASK_CODE`（`LSA03TR01_T08A` / `LSA03TR01_T08B`）且位点分别预置到 `P` / `P_B`，六表数据与结果完全隔离；T08B 从 `P_B` seek 起读，不读取 T08A 区间消息；全流程不并发生产或消费。

## 5. Oracle 审批包详情

### 5.1 O1 · 环境创建（完整 SQL/PLSQL 见 `SETUP.sql`）

- 目标数据库与对象：`192.168.174.65:1521/prod.enmotech.com`；新建用户/Schema `LSA03TR01`；默认表空间 `USERS`、临时 `TEMP`、配额 `64M ON USERS`；仅 `CREATE SESSION`、`CREATE TABLE`；在 `LSA03TR01` 自身 Schema 创建 6 张同构表、7 个索引（6 主键唯一索引 + `IDX_CDS_DIM_DA_TYPE_DATE` 非唯一索引）、68 个启用且校验的 P/C 约束（6 主键 + 22 命名检查 + 40 非空自动检查）。
- 账号/用途/范围：执行用户/授权/清理等 DDL 的账号须具备相应管理权限（或由 DBA/负责人明确授权的管理员执行）；`LSA03TR01` 仅执行自身建表 DDL；不触碰 `CDC` 业务 Schema、正式位点或任何既有对象；不接管历史账号。当前开发库查询账号 `CDC` 经 2026-12-17 补充只读核查确认：直接系统权限仅 `UNLIMITED TABLESPACE`，已启用角色 `CONNECT`/`DBA`/`RESOURCE`（无 `ADMIN_OPTION`）提供 `CREATE USER`、`GRANT ANY PRIVILEGE`、`DROP USER`、`SELECT ANY DICTIONARY`、`SELECT ANY TABLE` 等会话有效权限；按已启用角色静态判断可作为 O1 管理员段 A/C 的候选账号。该核查为执行前快照；O1 其后经负责人批准并于 2026-12-17 首次执行（结果 FAILED，段 A/B 成功、段 C 因 ORA-20015 中止，见本节“实际执行结果”），本次 R2 材料修订不构成任何执行授权（详见 §5.4）。
- 影响量：1 用户 + 6 空表 + 7 索引；预计占用 USERS < 1 MB（配额 64 MB）；无数据行。
- 完整语句与分段执行：`SETUP.sql` 严格分三段，禁止以单一账号执行整份脚本：
  - 段 A（管理员新连接，传入 `&&expected_admin_user`、`&&lsa03tr01_password`）：数据库 `DB_NAME=PROD`、管理员 `SESSION_USER`、非 `LSA03TR01`、`SESSION_PRIVS` 含 `CREATE USER`/`GRANT ANY PRIVILEGE` 硬校验；前置不存在断言；`CREATE USER LSA03TR01 ... QUOTA 64M ON USERS`、`GRANT CREATE SESSION`/`GRANT CREATE TABLE`；输出并记录 `USER_CREATED_YYYYMMDD_HH24MISS`（供 O3 归属校验）；
  - 段 B（`LSA03TR01` 新连接）：每次 CREATE TABLE/CREATE INDEX 前强制校验 `DB_NAME=PROD`、`SESSION_USER=LSA03TR01`、`CURRENT_SCHEMA=LSA03TR01`、`CURRENT_USER=LSA03TR01`，随后执行六表完整 CREATE TABLE 与检查约束、CREATE INDEX；建后硬断言六表初始为空、精确 6 表/7 索引/68 启用校验 P/C 约束/无非预期对象；
  - 段 C（管理员新连接）：管理员身份/数据库硬校验，建后强制只读复核；`SETUP.sql` 原 STEP 4（同义词/DB 链接/触发器/对象授权等）已调整为强制硬断言，不满足即失败退出。
  - 建后复核硬断言包括：系统权限总数恰好为 2 且仅 `CREATE SESSION`/`CREATE TABLE`、无 `ADMIN OPTION`；无角色、无列授权；对象授权检查保留原 `DBA_TAB_PRIVS` 范围（`GRANTEE`/`GRANTOR`/`OWNER` 命中 `LSA03TR01`），仅允许 Oracle 19c 新用户默认自动生成的公开继承授权精确行（`PUBLIC`/`SYS`/`LSA03TR01`/`LSA03TR01`/`INHERIT PRIVILEGES`/`NO`/`USER`）出现 0 或 1 次，其余任何范围内记录（含重复精确行、字段不符或 NULL）均失败，使用同一聚合查询 `COUNT(*) - LEAST(COUNT(CASE 七列全等 THEN 1 END), 1)` 写入原 `v_cnt`，保留 ORA-20015/ORA-20055；仅 `USERS` 存在 64M 配额；精确六表七索引及 68 约束符合预期；六表初始为空；无非预期对象、触发器、同义词、数据库链接及跨 Schema 授权路径；并输出只读证据。所有列类型/长度/默认值/非空/约束表达式/索引与 PRECHECK §5.3 生产元数据一致。
- 实际执行结果（2026-12-17，负责人转交 O1 执行报告）：批准版本 `140d87f96df8ec322971fa2ee1cb552aedf01b17`、批准时 `SETUP.sql` blob `b9269973da382df9c33de3f9cc613a7693ee1ad9`、授权窗口截至 2026-12-19 18:00；段 A（CDC 管理员）退出 0，用户 `LSA03TR01` 创建于 `2026-12-17 20:20:37`；段 B（`LSA03TR01`）退出 0，六表为空、7 索引、68 约束已创建；段 C 退出 1，`ORA-20015 unexpected object grants=1`（现场原因：Oracle 19c 新用户默认自动生成一条面向 PUBLIC 的 `INHERIT PRIVILEGES ON USER` 授权，七列精确值见上），其后断言未完整执行；O1 本次执行结果 **FAILED**，A03 历史子项保持 `BLOCKED`。段 A/B 已执行 DDL 隐式提交，用户、六表、索引、约束及仓库外凭据保留现场，未做 `GRANT`/`REVOKE`/清理/重建。只读诊断不能替代段 C；本轮 R2 仅离线修订脚本与材料，未连接 Oracle/Kafka/ZooKeeper、未执行任何 SQL、未重跑 O1 任何段；段 C 只读复核须在 R2 远程复审后另行明确授权。修订后的脚本不视为已获执行授权。
- SQL*Plus 失败即停止：各段开头均设置 `WHENEVER OSERROR EXIT FAILURE ROLLBACK`、`WHENEVER SQLERROR EXIT FAILURE ROLLBACK`、`SET ECHO OFF`、`SET VERIFY OFF`；任何 SQL/PLSQL 错误立即失败退出且不继续执行后续语句；执行者必须核对 SQL*Plus 输出与退出码（SQL*Plus 自身客户端命令错误并非全部由 SQLERROR 捕获）。**Oracle DDL 隐式提交，SQL*Plus 的 ROLLBACK 无法回滚已执行 DDL**。
- 风险与不可回滚：DDL 隐式提交，执行后不可 ROLLBACK；密码使用占位 `&&lsa03tr01_password`，执行时从仓库外 0600 文件注入，不回显、不写入仓库；建表/建索引失败即停止。
- 失败处理与恢复：前置断言失败/中途失败停止并保留现场；任何残留仅经 O3 单独批准后按 `CLEANUP.sql` 精确删除，禁止通配/CASCADE/自行修复；若创建阶段仅部分成功，不得直接套用完整 `CLEANUP.sql`，须保留现场并另行申请精确清理授权；建后复核不通过不进入 O2-B/测试。

### 5.2 O2-B · Oracle 测试写入与真实事务 IT（完整 SQL/PLSQL 与绑定参数见 `TEST-WRITES.sql`）

- 授权拆分说明：原 O2 拆分为两个独立授权子项，保留 O2 审批包编号：
  - **O2-A**：仅允许新增 §3.1 已列明测试代码、Kafka 管理辅助程序、隔离编译、默认禁用检查及离线定向回归；**不授权任何真实 Oracle/Kafka 连接或写入**（见 §3.1/§3.3/§6.1）。
  - **O2-B**：隔离 Oracle 测试夹具写入及真实事务集成测试（本小节 + `TEST-WRITES.sql`）。
  - 两项必须分别明确批准，互不推定；真实事务恢复 IT 运行还须 O1 建后复核通过、K1 创建复核通过及 K2 获批。
- 目标数据库/账号/对象：`192.168.174.65:1521/prod.enmotech.com`，账号 `LSA03TR01`，仅其自身六表；严禁 `CDC` 业务 Schema、正式位点、正式 Topic。
- 目的：可重复测试夹具准备（精确 TASK_CODE 重置 + 位点预置 P）与 T01～T08 真实事务写入/回滚/恢复；真实事务恢复 IT 与 Kafka 管理辅助程序分开定义、分开授权。
- 完整写入清单与绑定参数：
  - 夹具重置 DELETE×6（`TEST-WRITES.sql` §1）：`WHERE TASK_CODE=:task_code`（仅 9 个白名单精确值），位点表另加 `TOPIC_NAME=:topic AND PARTITION_ID=0`；
  - 预置 INSERT（§2，`KafkaOffsetMapper.insertIfAbsent` 同构完整 SQL）：绑定 `:task_code/:topic/:partition=0/:next_offset=P`，预期 1 行；
  - 运行时只读语句（§3：`SELECT SYSDATE FROM DUAL`、`selectNextOffset`、独立只读核对快照语句）；
  - `casAdvance` UPDATE（§4.1）完整 SQL + 绑定 `:taskCode/:topic/:partition/:oldOffset/:newOffset/:batchTime`，预期影响 1 行；
  - 五表 MERGE（§4.2～§4.6）完整 SQL + 全部绑定参数与预期键/行数；紧凑批最多 7 次 MERGE/成功批，T01/T05/T06 按实际切片键数；
  - 无其他写入：不写任务配置表、不写序列/过程/触发器/视图、不写 `LAST_BATCH_ID`（保持 NULL）；`insertIfAbsent` 仅作测试位点预置，在故障注入窗口外执行并断言已有 P，避免引擎初始化干扰。
- 影响量：单次完整运行持久化最多 67 行（58 统计 + 9 位点，见 §2.2）；夹具重置最多删除精确 TASK_CODE 残留 67 行；失败事务内临时写入由 Spring 回滚（T02/T03/T04/T07/T08）；T04 事务内临时可见 7 行并记录证据，事务外回滚后 0 行。
- 风险与失败处理/恢复：见 `TEST-WRITES.sql` 文件头（身份/对象/白名单不符立即停止；不自动清理；已提交夹具保留原状，恢复只能经 O2-B 精确重置或 O3 批准后清理；DML 非隐式提交，无 DDL）；连接口令仅存仓库外 0600 文件，测试证据与日志不得出现口令/JAAS/全量配置。

### 5.3 O3 · 清理（完整 SQL/PLSQL 见 `CLEANUP.sql`）

- 目标数据库/对象：仅 `LSA03TR01` 用户与其自身精确 6 张表（含自动删除的 7 索引与约束）。
- 完整语句与分段执行：`CLEANUP.sql` 严格分三段（禁止以单一账号执行整份脚本），各段开头均设置 `WHENEVER OSERROR/SQLERROR EXIT FAILURE ROLLBACK`、`SET ECHO OFF`、`SET VERIFY OFF`，错误即失败退出：
  - 段 A（管理员新连接，传入 `&&expected_admin_user`、`&&expected_o1_user_created`）：数据库/管理员身份/非 `LSA03TR01`/`DROP USER` 权限硬校验；清理前硬断言：用户唯一且 OPEN、默认 `USERS`/临时 `TEMP`、`CREATED` 与 O1 复核记录精确一致；系统权限恰好 2 项仅 `CREATE SESSION`/`CREATE TABLE` 且无 `ADMIN_OPTION`；无角色/无列授权；对象授权检查保留原 `DBA_TAB_PRIVS` 范围，仅允许 Oracle 19c 默认公开继承授权精确行出现 0 或 1 次（R2 同步口径，使用同一聚合查询与 `LEAST(...,1)`，保留 ORA-20110），其余任何范围内记录均失败；仅 `USERS` 64M 配额；精确 6 表（全在 USERS）/7 索引（唯一性/状态符合）/68 启用校验 P/C 约束及精确名称/13 对象且无更早创建对象；无同义词/DB 链接/触发器；任一不符立即中止，不删除；
  - 段 B（`LSA03TR01` 新连接）：先整体校验数据库身份、`SESSION_USER/CURRENT_SCHEMA/CURRENT_USER=LSA03TR01`、用户 `CREATED` 与 O1 一致、6 张自有表；每次 `DROP TABLE LSA03TR01.<精确表名> PURGE` 前重复身份与表存在硬校验；无 CASCADE、无通配；DDL 隐式提交不可回滚；
  - 段 C（管理员新连接）：管理员身份/权限硬校验；删除表后残留硬断言（该用户表/对象/索引/约束必须为 0，用户仍存在且创建时间一致），随后 `DROP USER LSA03TR01`（无 CASCADE）；最终硬断言用户/对象/表/索引/约束/同义词/授权/角色/配额/DB 链接/触发器全部为 0；另输出只读留证。不满足即失败退出。**段 C 删除用户后的 ORA-20166 授权残留检查不适用自动继承授权例外，保持严格零残留且本次 R2 未修改**。
- 归属校验与部分成功保护：用户 `CREATED` 必须与 O1 复核记录精确一致且所有对象创建时间不早于该用户，避免误删同名但不属于本次任务创建的对象；**若 O1 创建阶段部分成功（与完整预期不符），不得直接套用本完整清理脚本，须保留现场并另行申请精确清理授权**。
- 影响量：删除 6 表/7 索引/全部约束 + 1 用户；仅隔离合成测试数据；不触碰 CDC 业务对象与历史证据。
- 风险与不可回滚：DROP 为 DDL 隐式提交不可回滚；对象名/数量/归属/创建时间不符立即中止，不删除；中途失败保留残留并报告，不扩大范围、不用通配/CASCADE；无 SQL 回滚，恢复只能按 O1 重新审批创建；不得在第三阶段前执行。

### 5.4 开发库账号权限现状与授权边界

- 权限核查来源：2026-12-17 Agent 在基准 `5986684` 回传、经负责人转交的只读核查摘要（本轮未重新采集原始查询输出，不伪造原始输出、时间戳或证据路径）；结论仅代表核查时点。执行时仍须在获批的 O1/O3 范围内核对已批准开发库端点、会话身份与角色，不能只凭库名辨别环境。
- 已核实权限（`CDC` 账号）：
  - 身份：`DB_NAME=PROD`、实例 `prod`、服务 `prod.enmotech.com`、Oracle 19c、`OPEN READ WRITE`，`USER`/`SESSION_USER`/`CURRENT_SCHEMA`/`CURRENT_USER` 均为 `CDC`。
  - 直接系统权限（`USER_SYS_PRIVS`）：仅 `UNLIMITED TABLESPACE`（`ADMIN_OPTION=NO`）；该项为直接授权，不归为角色派生。
  - 角色与角色来源权限：默认启用角色 `CONNECT`、`DBA`、`RESOURCE`，`ADMIN_OPTION=NO`。`DBA` 提供 `CREATE USER`、`ALTER USER`、`DROP USER`、`GRANT ANY PRIVILEGE`、`GRANT ANY OBJECT PRIVILEGE`、`CREATE SESSION`、`CREATE TABLE`、`SELECT ANY DICTIONARY`、`SELECT ANY TABLE`；`CONNECT` 另提供 `CREATE SESSION`；`RESOURCE` 另提供 `CREATE TABLE`。上述系统权限均在 `SESSION_PRIVS` 中有效（当前会话有效权限为角色派生）；未核实的 ANY 权限不写作已证实。
  - 数据字典与跨 Schema 读取：`DBA_*` 访问依据为角色提供的 `SELECT ANY DICTIONARY`，跨 Schema 读取依据为角色提供的 `SELECT ANY TABLE`；`CDC` 无直接字典授权（PUBLIC 仅对 `SESSION_PRIVS`/`USER_SYS_PRIVS`/`USER_USERS` 可读）。隔离用户尚不存在，未实测读取其六表。
- 已核实权限与脚本实际使用权限的对应关系：
  - O1 管理员段 A/C（`SETUP.sql`）：脚本在 `SESSION_PRIVS` 硬校验 `CREATE USER` 与 `GRANT ANY PRIVILEGE`；段 A 创建用户、配额并授予 `CREATE SESSION`/`CREATE TABLE`，段 C 查询 `DBA_*` 及跨 Schema 只读六表；`CDC` 会话有效权限覆盖上述系统权限与字典/跨 Schema 只读权限。段 B 的 6 表/7 索引 DDL 必须由 `LSA03TR01` 独立新连接执行（使用其自身 `CREATE SESSION`/`CREATE TABLE` 权限建表及在自身表上建索引），不得由管理员代为建表。
  - O3 管理员段 A/C（`CLEANUP.sql`）：脚本在 `SESSION_PRIVS` 硬校验 `DROP USER`，并查询 `DBA_*`/跨 Schema 执行归属与残留硬断言；`CDC` 会话有效权限覆盖。段 B 的 `DROP TABLE ... PURGE` 必须由 `LSA03TR01` 独立新连接执行自身对象删除，不使用 `DROP ANY TABLE` 代删。
  - 结论边界：按已启用角色静态判断，`CDC` 可作为 O1、O3 管理员段 A/C 的候选账号，按静态判断无需 DBA 介入，也无需追加直接授权（角色提供的权限已覆盖脚本实际使用的权限；`CDC` 无直接字典授权，访问依据为角色提供的 `SELECT ANY DICTIONARY`/`SELECT ANY TABLE`）。管理员段 A/C 在匿名 PL/SQL 块内访问角色权限；R1 材料修订时尚未实测。O1 首次执行（2026-12-17，负责人转交报告）已证明 `CDC` 以管理员段 A 创建用户成功、段 C 身份与权限硬校验通过后才在对象授权断言处因 `ORA-20015` 中止；段 C 其余建后断言未完整执行，完整建后复核与 O3 管理员段 A/C 仍须在执行时验证。
- 具备权限不等于获准执行：首版/R1 发布时 O1、O2-A、O2-B、O3、K1、K2、K3 七个审批包/子项均为 `PENDING_APPROVAL`（历史快照）；其后 O1 经负责人单独批准并于 2026-12-17 首次执行 FAILED（段 A/B 成功、段 C `ORA-20015`，资源保留，见 §5.1），O1 段 C 只读复核须在 R2 远程复审后另行明确授权；O2-A、O2-B、O3、K1、K2、K3 仍未获批，R2 对 `SETUP.sql` 两处与 `CLEANUP.sql` 段 A 一处检查的静态修订不构成任何执行授权。任何执行都必须先取得负责人的逐包明确批准并在授权有效期内进行，具备权限或材料发布均不能替代执行授权。
- 保留的执行限制：严格分段执行（管理员段 A/C 与 `LSA03TR01` 段 B 分连接），每段及每次 DDL 前做数据库/身份/归属硬校验，失败即停止并保留现场；DDL 隐式提交不可回滚；创建阶段部分成功时不得直接套用完整 `CLEANUP.sql`，须保留现场并另行申请精确清理授权；清理使用非 CASCADE 的 `DROP USER` 与精确表名 `DROP TABLE ... PURGE`，无通配；不得自行提权、修改角色、切换其他账号或复用历史账号。本次材料修订阶段不连接 Oracle、不执行任何 SQL。
- 未证实事项：Kafka Topic 创建/删除权限及生产/消费权限只读检查不能证明（见 §6）；O1 建后实际对象状态、匿名 PL/SQL 块内角色访问、表空间实际配额行为须在执行时验证。

## 6. Kafka 审批包详情（与 Oracle 包分别审批）

### 6.1 集群与前置

- 集群：`10.19.16.111:9092`；`SASL_PLAINTEXT` / `PLAIN`；Cluster ID `SlUPye50Q9i7z5QndLMe9A`；Broker 数 1（Controller 0）；配置经仓库外 0700/0600 `/agent/cdc-config-platform-config/application.yml` 由生产 `KafkaConnectionProperties` + `KafkaClientPropertiesBuilder` 加载，任何日志/证据不回显用户名/口令/JAAS/全量配置。
- 只读探测结果：8 个拟用 Topic 检查时均不存在；正式 Topic `cdc.sync.server.logs.v1` 存在但本专项禁止读写业务数据/消费组/正式位点。
- 管理命令形式（无 `kafka-topics.sh`；使用 O2-A 获批新增并隔离编译的 `A03KafkaAdminIT` + `A03KafkaTopicAdmin`，通过 Maven 测试类路径运行，不修改 pom）：
  - 只读 describe 与 K1 创建（**须同时满足 O2-A 已完成（已新增并编译）+ K1 单独获批，且在 K1 授权有效期内**；O2-A 本身不授权任何真实 Kafka 连接）：
    - describe：`timeout 60s mvn -f <隔离副本>/backend/pom.xml -Dtest=A03KafkaAdminIT -Da03it.enabled=true -Da03it.adminCommand=describe -Da03it.kafka.config=/agent/cdc-config-platform-config/application.yml -Da03it.evidence.dir=<仓库外证据目录> test`
    - create：`timeout 60s mvn -f <隔离副本>/backend/pom.xml -Dtest=A03KafkaAdminIT -Da03it.enabled=true -Da03it.adminCommand=create -Da03it.kafka.config=/agent/cdc-config-platform-config/application.yml -Da03it.evidence.dir=<仓库外证据目录> test`；仅对白名单 8 Topic 逐个 `AdminClient.createTopics(new NewTopic(name, 1, (short)1))`（无自定义 config 覆盖），返回脱敏 topic description/错误；若任一已存在或参数不符立即停止，不接管。
  - K3 删除（**须同时满足 O2-A 已完成 + K3 单独获批，且在 K3 授权有效期内**）：`-Da03it.adminCommand=delete`；仅对这 8 个精确 Topic 调用 `deleteTopics`；无通配、不动其他 Topic；删除前在 K3 授权内执行 describe 校验。
- 权限需求与未知：需要集群/Topic DESCRIBE（元数据）、专用 Topic READ（消费）与 WRITE（生产）；K1 需 CREATE、K3 需 DELETE；只读预检无法证明写/创建/删除权限；执行时如返回授权失败/TopicAuthorizationException/ClusterAuthorizationException 等立即停止、保留脱敏错误，不自动提权、不更换账号、不改 ACL、不操作 ZooKeeper。
- 禁用/停止范围：测试结束/失败在 finally 关闭真实 Producer、Consumer、AdminClient；不停止 Broker、sync-server、平台服务；不提交 Kafka offset、不设 group.id；不修改任何 Topic 配置/ACL。
- 已知条件：单 Broker → 副本因子只能为 1；Broker 版本未在只读探针采集，创建前 describe 记录实际版本/配置；Topic 默认保留策略等 broker 配置不修改；如自动建 Topic  broker 参数开启，测试仍显式先验证存在与 `allow.auto.create.topics=false`，不依赖自动建。

**K1 Java AdminClient 辅助类位置、执行方式与授权边界（补充说明）**

- 生成位置：仅计划在测试源码目录新增两个测试侧文件——辅助类 `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/A03KafkaTopicAdmin.java`、入口 `A03KafkaAdminIT.java`（见 §3.1）。它们是 **O2-A** 审批范围内的新增测试代码（Kafka 管理辅助程序），第一阶段均未创建；与真实事务恢复 IT（`A03TransactionRecoveryIT`，见 O2-B）分开定义、分开授权；不新增/修改生产源码、`pom.xml`、正式配置或既有测试。
- 授权先后关系：**O2-A 与 K1 是两个独立授权子项，须分别明确获批**。建议顺序为 `O1 → O2-A → K1`；O2-A 仅授权新增代码、隔离编译、默认禁用检查与离线定向回归，**不授权任何真实 Kafka 连接**；K1 单独授权 Topic 创建及其创建前 describe 复核。只有 **O2-A 已完成（代码已新增并编译）且 K1 单独获批** 后，才允许执行创建 Topic 所需的精确 AdminClient 管理操作；O2-A 与 K3 分别获批后才允许执行批准的 Topic 清理管理操作（describe/delete），且均须在对应授权有效期内。K1 批准本身不授权编写/编译测试代码或真实事务 IT；O2-A 批准本身不授权任何 Kafka 连接/Topic 操作；K1 获批不等于 K2（生产/消费）或 K3（删除）获批，K2/K3 均须分别批准。
- 执行方式：O2-A 获批后按 §3.3 在仓库外受限隔离副本（`git archive HEAD` 导出源码后复制已获批新增测试文件）中以预装 JDK 8/Maven 编译：`timeout 300s mvn -f <隔离副本>/backend/pom.xml -DskipTests test-compile`；K1 阶段 describe/create 命令及 K3 阶段 delete 命令见 §6.1 命令列表，执行前均须复核对应授权有效期与前置条件。
- 辅助类边界：仅支持 `describe`、`create`、`delete`（其中 `delete` 只能用于已单独获批的 K3，K1 阶段禁用）三个显式命令；仅接受 §6.2 中 8 个精确 Topic 名白名单，拒绝通配符、非白名单或名称近似匹配；创建前必须 `describeCluster`/`describeTopics` 校验 Cluster ID=`SlUPye50Q9i7z5QndLMe9A`、8 个 Topic 均不存在、分区数=1、副本因子=1、无自定义配置覆盖；任何冲突/已存在/参数不符/权限失败立即停止，不接管、不改名、不删除；不修改 ACL、不操作 ZooKeeper、不输出或落盘口令/JAAS/完整配置。

### 6.2 K1 · Topic 创建授权项（需单独批准）

| Topic 名 | 分区 | 副本因子 | 配置 | 预期影响 |
| --- | --- | --- | --- | --- |
| `cdc.a03tr01.t01` | 1 | 1 | 无覆盖（默认） | 新建 1 个空 Topic |
| `cdc.a03tr01.t02` | 1 | 1 | 无覆盖 | 同上 |
| `cdc.a03tr01.t03` | 1 | 1 | 无覆盖 | 同上 |
| `cdc.a03tr01.t04` | 1 | 1 | 无覆盖 | 同上 |
| `cdc.a03tr01.t05` | 1 | 1 | 无覆盖 | 同上 |
| `cdc.a03tr01.t06` | 1 | 1 | 无覆盖 | 同上 |
| `cdc.a03tr01.t07` | 1 | 1 | 无覆盖 | 同上 |
| `cdc.a03tr01.t08` | 1 | 1 | 无覆盖 | 同上 |

- 前置与有效期：K1 须单独明确获批，且须 O2-A 已完成（管理辅助程序已新增并编译）；仅在 K1 授权有效期内、且 O2-A 获批状态有效的条件下，才可执行创建前 describe 与创建操作。任何超出授权有效期即停止并需重新核对与授权。
- 创建前必须再次执行只读 `describe` 校验 8 个名字全部不存在且集群 ID 一致；如任一已存在、分区不是 1、集群 ID 不符或权限不足：停止，不删除、不接管、不创建其他名字；如中途部分创建失败，停止并回传已创建清单，不自动删除（K3 需单独批准）。
- 不创建其他 Topic，不设置 `--if-not-exists` 绕过冲突，不使用通配符。

### 6.3 K2 · 合成消息写入与真实消费授权项（需单独批准）

- 前置与有效期：K2 须单独明确获批（K1 获批不等于 K2 获批）；真实事务恢复 IT 运行还必须同时满足 O1 建后复核通过 + O2-A 已完成 + K1 创建复核通过 + O2-B 明确获批 + K2 明确获批，且均未超各自授权有效期；任何超期即停止并重新核对/授权。
- 授权消息范围（严格限定）：**K2 首轮授权范围仅限 31 条合成消息**，即 §2.3 全部精确消息：T01 5、T02 3、T03 3、T04 3、T05 4（3+1 后续追加）、T06 4（3+1 后续追加）、T07 3、T08 6（T08A 3 + T08B 3）；无其他主题/生产/消费；Producer 与 Consumer 使用专用 client.id（含 `A03TR01` 与运行时间戳），key=null，UTF-8 JSON。T05/T06 后续追加记录及 T08A/T08B 全部记录均包含在 31 条内，不属于额外生产。
- 禁止自动复跑/追加：**禁止自动重新执行整轮生产或追加任何新的测试消息**。测试方案内部既定的消费重试、故障恢复、重启重读不产生新的 Kafka 消息，不属于“额外生产新消息”，且不得因此影响 T05～T08 原定恢复验证。
- 复跑报告与再授权：如需复跑，须先向负责人报告以下五项，并取得新的明确授权后方可执行：
  1. 失败原因及已完成用例；
  2. 各 Topic 已发送消息数量与实际 offset；
  3. Oracle 位点及隔离统计表状态；
  4. 是否需要重置夹具；
  5. 预计追加消息数量及影响范围。
- 客户端权限：Producer 仅对白名单 Topic WRITE（`acks=all`、单 in-flight、幂等）；Consumer 仅对白名单 Topic READ（无 group.id，`enable.auto.commit=false`，`auto.offset.reset=none`，`allow.auto.create.topics=false`）；不访问 `cdc.sync.server.logs.v1`、不访问 ZooKeeper、不修改 ACL/配置；权限不足立即失败停止。
- 测试消费方式：真实 SASL Kafka Consumer 由生产 `DefaultKafkaConsumerFactory` 创建并经计数代理；真实生产 `KafkaStatsConsumerEngine`/`KafkaLogMessageParser`/`KafkaBatchAggregator`/`KafkaStatsResultWriter`/Spring 代理 `KafkaStatsBatchService`/真实 Mapper/Oracle 事务；每轮受控 `processOnce`，记录实际 poll 切片与完整回执；不复用正式消费组/正式位点/配置行。
- 回执与证据：每条消息同步发送回执（topic/partition/offset/timestamp）、实际 poll 切片、真实 SQL 命中顺序与影响行数、注入命中次数/来源、独立快照差异、时间与脱敏日志；原始脱敏证据写入仓库外 0700/0600 证据目录，后续经复审再按获批范围整理。
- 复跑消息增长：获批复跑后按新授权范围追加有限模板消息（实际 offset 连续增长），按测试当前 P/Q 处理；不复用旧数据；不自动删除任何消息。

### 6.4 Kafka 失败处理与停止线

- 创建/生产/消费期间出现 Topic 已存在冲突、分区≠1、集群 ID 不符、认证/授权失败、网络错误、Broker 数量异常、非白名单 Topic、投递回执异常、数据库身份/对象不符、真实产品缺陷、越界风险、授权超期：立即停止本任务客户端、关闭连接/Producer/Consumer/AdminClient，保留证据与脱敏错误，不自行修复、不扩大权限、不删除或重建 Topic、不操作 ZooKeeper/ACL；等待负责人复审。

### 6.5 K3 · Kafka 清理/删除授权项（需单独批准）

- 前置与有效期：K3 须单独明确获批，且须 O2-A 已完成（`A03KafkaTopicAdmin`/`A03KafkaAdminIT` 已新增并编译）；仅在 K3 授权有效期内执行；K1/K2 批准不得推定 K3 获批；O3（Oracle）与 K3（Kafka）相互独立、不得相互推定。
- 范围：仅删除以下 8 个精确 Topic 及其内全部本任务合成消息：
  `cdc.a03tr01.t01`、`cdc.a03tr01.t02`、`cdc.a03tr01.t03`、`cdc.a03tr01.t04`、`cdc.a03tr01.t05`、`cdc.a03tr01.t06`、`cdc.a03tr01.t07`、`cdc.a03tr01.t08`。
- 方式：`A03KafkaAdminIT -Da03it.adminCommand=delete`（通过 AdminClient `deleteTopics` 精确列表，无通配），删除前记录 describe 元数据与集群 ID 校验；不删除其他 Topic、不触及正式 Topic `cdc.sync.server.logs.v1`。
- 影响与不可逆：删除 Topic 将永久删除其内消息及位点/日志（仅本任务人工合成消息）；若创建权限未证明、权限不足或发现该名称非本任务创建，立即停止并上报，不删除；删除后残留核验（describe 确认 8 个均不存在，其他 Topic 列表未受影响），记录脱敏结果。
- 不应在第二阶段测试期间执行 K3；仅在第三阶段证据复审后另行获批执行。Oracle O3 与 K3 相互独立、不得相互推定。

## 7. 授权、建议期限与停止点

### 7.1 需负责人分别明确的授权

1. **Oracle 环境创建 O1**（`SETUP.sql`，管理员段 A/段 C + `LSA03TR01` 段 B）：批准创建 `LSA03TR01` 及六表/七索引；建议回复期限 2026-12-18 18:00（UTC+8），批准后执行窗口截至 2026-12-19 18:00。
2. **测试代码与离线构建 O2-A**（§3.1 测试文件、Kafka 管理辅助程序、隔离编译、默认禁用检查、离线定向回归）：不授权任何真实 Oracle/Kafka 连接或写入；建议回复期限 2026-12-19 18:00，获批执行窗口截至 2026-12-21 18:00。
3. **Kafka Topic 创建 K1**（§6.2，含创建前 describe）：须在 O2-A 已完成且单独获批后执行；建议回复期限 2026-12-20 18:00，批准后执行窗口截至 2026-12-22 18:00；K1 创建复核通过后方可运行真实事务恢复 IT。
4. **Oracle 测试写入与真实事务 IT O2-B**（`TEST-WRITES.sql` + §3–§4 真实事务 IT）：须在 O1 建后复核通过、O2-A 已完成、K1 创建复核通过且 K2 获批后运行；建议回复期限 2026-12-20 18:00，获批执行窗口截至 2026-12-22 18:00。
5. **Kafka 合成消息写入/真实消费 K2**（§6.3，首轮严格限 31 条合成消息，禁止自动复跑/追加；复跑须先报告五项并另行获批）：建议回复期限 2026-12-20 18:00，获批执行窗口截至 2026-12-22 18:00。
6. **Oracle 清理 O3**（`CLEANUP.sql`，管理员段 A/段 C + `LSA03TR01` 段 B）：第三阶段证据复审后另行明确批准；建议回复期限 2026-12-22 18:00，批准后执行窗口截至 2026-12-23 18:00。
7. **Kafka 清理/删除 K3**（§6.5，须 O2-A 已完成）：第三阶段另行明确批准，与 O3 互不推定；建议回复期限 2026-12-22 18:00，批准后执行窗口截至 2026-12-23 18:00。

说明：以上期限为建议值，由负责人决定；**建议执行顺序：`O1 → O2-A → K1 → O2-B 与 K2 → O3 与 K3`**。各授权仅在各自有效期内有效，任何授权逾期即停止执行并需重新只读核对环境/资源后再由负责人确认；O2-A 与 K1 分别获批、O2-A 与 K3 分别获批后才可执行对应 Kafka 管理操作；O2-B 与 K2 均获批且 O1/K1 复核通过后才可运行真实事务恢复 IT；命令执行时不得只带“环境已创建”或“继续”等推定表述，需明确到对应包/子项 ID 与范围。

### 7.2 第一阶段停止确认

- 本阶段已完成只读预检、方案设计与全部审批材料；**未执行 `SETUP.sql`/`TEST-WRITES.sql`/`CLEANUP.sql`，未创建 Schema/Topic，未写入数据库/Kafka/ZooKeeper，未启动服务/消费者，未运行构建或集成测试，未修改产品代码/既有测试/既有文档。**
- R1 修订仅对同目录五份已有审批材料做静态修订（失败即停止、执行身份分段强制保护、最小权限/隔离与归属硬断言、O2-A/O2-B 拆分与授权依赖、K2 首轮 31 条及复跑限制），未连接 Oracle/Kafka/ZooKeeper，未执行任何 SQL/管理命令/构建/测试，未修改代码/基线/功能 README/正式提示词/历史证据；R1 修订后 Git 暂存/提交/推送等待负责人另行授权。
- 本任务 R1（`LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R1`）按负责人转交的只读权限核查摘要更新 PRECHECK/APPROVAL 的权限与容量结论、三份 SQL 的过期权限注释与 `SETUP.sql` 管理员段 A 的输出设置，并更新功能 README 任务登记；未连接 Oracle/Kafka/ZooKeeper，未执行任何 SQL/管理命令/构建/测试，七包仍为 `PENDING_APPROVAL`；修订材料待负责人远程复审。
- 本任务 R2（`LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R2`，材料基准 `140d87f96df8ec322971fa2ee1cb552aedf01b17`，登记提交 `6a8a9de004e6f922985f93ed46b5201f64a7e055`）：仅离线修订 `SETUP.sql` 管理员段 C 的 ORA-20015/ORA-20055 与 `CLEANUP.sql` 段 A 的 ORA-20110 三处 `DBA_TAB_PRIVS` 检查及紧邻说明（保留原范围、原错误编号与失败退出，仅允许精确自动继承授权行 0 或 1 次；`CLEANUP.sql` 段 C 删除用户后 ORA-20166 原样保留严格零残留），同步 `PRECHECK.md`/`APPROVAL.md` 的 O1 现场记录与复核待批状态及功能 README 的 R2 行；未新增文件，未修改 `TEST-WRITES.sql`、提示词、业务代码、测试、正式基线或历史报告；未连接 Oracle/Kafka/ZooKeeper，未执行任何 SQL/管理命令/构建/测试，未读凭据，未重跑 O1 任何段；O2-A、O2-B、O3、K1、K2、K3 均未获批，O1 段 C 只读复核须在 R2 远程复审后另行明确授权；修订材料已提交推送待负责人远程复审；Git 发布按本任务显式 Commit/Push 授权执行。
- 仓库外受限目录保留预检证据与探针源/输出（0700/0600，无凭据）及 O1 仓库外凭据（保留未读）；仓库内仅本任务报告目录下 5 个文件。
- 当前状态：O1 已获批并首次执行 FAILED（段 A/B 成功、段 C `ORA-20015`，资源保留，段 C 只读复核待 R2 远程复审后另行授权）；O2-A、O2-B、O3、K1、K2、K3 仍为 `PENDING_APPROVAL`；此前及本次 GitHub 发布仅用于远程复审，不构成任何审批包的执行授权。
- 请负责人分别审阅并逐项批复；在收到对应包/子项明确授权前，不执行第二阶段任何操作，保持停止状态。
