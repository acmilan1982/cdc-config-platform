# LARGE-SCREEN-DASHBOARD-API-001-R2 · 第 3 步 Oracle 快照连接补验 · 实现报告

- 任务编号：`LARGE-SCREEN-DASHBOARD-API-001-R2`
- 复审对象：`69b9d9adbf74c31a7eb1b46a72477cf2df9f09fc`
- 分支：`develop`
- 基准提交：`039cc2e06674ffb0be5fc95a85d2762b46fe909d`（复审对象 `69b9d9a` 快进后）
- 提交/推送状态：未提交、未推送（等待本轮发布授权）
- 数据库写操作：无（仅开发库只读 `SELECT` 与 `SET TRANSACTION READ ONLY`）
- ZooKeeper 操作：无写操作（仅应用启动时的只读会话）
- 真实 Kafka / 配置写入 / DDL / 页面改造：未执行
- A01～A12：`NOT_RUN`
- 产品缺陷：未发现；本轮未修改产品代码，仅扩展集成测试与观测代码

## 1. 下发与同步

- 按授权“保留本地改动，将 develop 快进同步至包含 `039cc2e`”：`git fetch origin` 后 `git merge --ff-only 039cc2e`，`69b9d9a → 039cc2e`，快进无合并提交。
- 来向提交仅新增 R2 提示词并更新功能 README 登记；既有本地改动保留、未覆盖：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`。

## 2. 观测实现（仅集成测试启用）

R1 复审指出“Oracle 快照仍待实际连接证据”。本轮在集成测试内新增语句级观测，直接从**执行语句的实际连接**取得 Oracle SID，而非仅依赖外层 `JdbcTemplate` 的 SID 对照。

### 2.1 SET TRANSACTION 的 JDBC 语句观测

- 测试配置通过 `BeanPostProcessor` 把 `JdbcTemplate` bean 包装为 `ObservingJdbcTemplate`，仅在录制窗口内拦截 `execute(String)`。
- 当 SQL 为 `SET TRANSACTION READ ONLY` 时，以自定义 `StatementCallback` 取得执行该语句的 JDBC `Statement`，并通过 `Statement.getConnection()` 取得**真实连接**；语句执行完成后在同一连接上执行 `SELECT SYS_CONTEXT('USERENV','SID') FROM DUAL`。
- 因此 SET TRANSACTION 的 SID 采集发生在只读事务已经建立之后。

### 2.2 Mapper 查询的 prepare 参数观测

- 通过仅测试启用的 MyBatis `Interceptor` 拦截 `StatementHandler.prepare(Connection, Integer)`。
- 直接取 `invocation.getArgs()[0]`（MyBatis 实际传入的 `Connection`），并在该连接上执行 SID 诊断 SQL；同时从 `BoundSql` 仅取 SQL 语义类别用于分类，不记录 SQL 文本或业务行内容。
- 该拦截发生在 SET TRANSACTION 之后、Mapper 语句执行之前，SID 采集同样位于只读事务内。

### 2.3 顺序与连接同一性断言

- 断言一次 `getDashboard()` 只执行一次 `SET TRANSACTION READ ONLY`。
- 断言 SET TRANSACTION 事件序号 < 首条 Mapper 事件序号，即只读语句先于首条 Mapper 业务查询成功执行（`getDashboard()` 正常返回即证明其执行成功，否则后续业务查询会触发 `ORA-01453` 或直接抛出）。
- 因代理封装（`Statement.getConnection()` 返回底层物理连接，而 `prepare` 参数为 Spring / MyBatis 管理的连接）导致对象不可直接比较，按任务要求改为**在各自实际连接上取 Oracle SID 并断言相等**，证明同一 Oracle 会话。
- 仅记录当前测试线程、当前录制窗口内的事件，避免后台线程噪声。

### 2.4 代表性查询覆盖断言

- 断言语义类别集合必须包含：累计概览（`CUMULATIVE`）、今日 / 每日概览（`DAILY`）、小时概览（`HOURLY`）、配置清单（`CONFIG_DATA_SOURCE` 或 `CONFIG_CLIENT`）。
- 同时断言事件集合非空、Mapper 事件非空，避免空事件集合误通过。

## 3. 实测证据（脱敏）

对开发库执行 `largeScreenService.getDashboard()` 的实测事件摘要（一次录制窗口，仅含序号、类别、SID；不含 SQL 文本与业务行内容）：

```text
1:SET_TRANSACTION@sid=21
2:MAPPER/CUMULATIVE@sid=21        3:MAPPER/DAILY@sid=21           4:MAPPER/DAILY@sid=21
5:MAPPER/HOURLY@sid=21            6:MAPPER/CONFIG_CLIENT@sid=21   7:MAPPER/CONFIG_DATA_SOURCE@sid=21
8:MAPPER/CONFIG_DATA_SOURCE@sid=21  9:MAPPER/DIM_DAILY@sid=21     10:MAPPER/DIM_DAILY@sid=21
11:MAPPER/CONFIG_SUBSCRIBE@sid=21  12:MAPPER/DIM_CUMULATIVE@sid=21 13:MAPPER/DIM_CUMULATIVE@sid=21
14:MAPPER/DIM_CUMULATIVE@sid=21    15:MAPPER/CONFIG_DATA_SOURCE@sid=21
```

- 共 15 个事件：1 个 `SET TRANSACTION READ ONLY` + 14 个实际 Mapper 查询。
- `SET TRANSACTION` 序号为 1，先于序号 2 起的全部 Mapper 查询执行。
- 全部 15 个事件 SID 均为 `21`：执行 SET TRANSACTION 的 JDBC Statement 连接与每条 Mapper prepare 连接属同一 Oracle 会话。
- 代表性类别齐备：累计（2）、今日 / 每日（3、4）、小时（5）、配置清单（6、7、8、11、15），另有维度每日 / 维度累计查询。

## 4. 保留 R1 用例

集成测试保留 R1 的四项用例，未删除或放宽：

- `mapperQueriesRunOnSingleReadOnlySession`：快照内真实 Mapper 查询前后 SID 不变（辅助证据）。
- `mapperQueriesUseTransactionBoundConnection`：快照连接为 Spring 事务绑定连接，Mapper 查询后会话不变（辅助证据）。
- `getDashboardRunsUnderReadOnlySnapshot`：端到端业务断言，近 7 天 7 点、今日分时 24 点。
- `callbackExceptionPropagatesAndConnectionIsReusable`：异常向上传播，回滚后连接可复用。

业务断言（非 source 过滤、累计 Top 名称回退等）仍由 `LargeScreenServiceTest` 覆盖，本轮未改动。

## 5. 改动清单

- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/OracleReadOnlySnapshotIntegrationTest.java`
- `docs/features/large-screen/README.md`（R2 状态回写）
- 本报告 `R2-REPORT.md`

无产品代码改动。

## 6. 测试命令与结果

| 命令 | 结果 |
| --- | --- |
| `mvn -q -Dtest='LargeScreenServiceTest,LargeScreenControllerTest,LargeScreenMapperSqlCheckTest,OracleReadOnlySnapshotIntegrationTest' test` | 40 通过，0 失败（Service 25 / Controller 3 / Mapper 7 / Oracle 集成 5），`BUILD SUCCESS` |
| `mvn -q -Dtest='LogQuery*' test` | 108 通过，0 失败，`BUILD SUCCESS` |
| `mvn -q -DskipTests clean package` | 成功，产出 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`（62,119,619 字节） |
| `mvn clean test`（全量） | 987 用例，5 失败 + 2 错误（共 7 个失败方法），与已知 7 项一致，`BUILD FAILURE` |

## 7. Oracle 实测记录

- `OracleReadOnlySnapshotIntegrationTest`（`@SpringBootTest`，连开发库）5 通过；`HikariPool` 正常启动，无 `ORA-01453`。
- 观测自实际执行路径：`LargeScreenService.getDashboard()` 内先执行 `SET TRANSACTION READ ONLY`，随后运行真实 `LargeScreenMapper` 与方法查询；SID 诊断均在实际连接上、只读事务内执行。
- 开发库统计表对 `LARGE_SCREEN_KAFKA_STATS` 当前为空（无配置、未消费），`getDashboard()` 走通空数据路径，返回 7 点趋势与 24 点分时。
- 真实 Kafka 消费保持停用（`bootstrap-servers` 为空）。

## 8. 全量测试结果

`mvn clean test` 全量 987 用例，结果为 5 失败 + 2 错误（共 7 个失败方法），与已知 7 项一一对应，无新增。总数由 R1 的 986 增至 987，增量 1 为本轮新增的观测用例。

| 测试类 | R1 | 本轮 | 增减 | 原因 |
| --- | --- | --- | --- | --- |
| `OracleReadOnlySnapshotIntegrationTest` | 4 | 5 | +1 | 新增 `readOnlyStatementAndMapperQueriesShareOneObservedOracleSession`（语句级连接 / SID 与顺序断言） |
| 其他类 | — | — | 0 | 未改动 |

失败逐项对照（与 R1 §8 一致，均为既有开发库实时数据漂移）：

| # | 测试方法 | 结果 | 与已知对照 |
| --- | --- | --- | --- |
| 1 | `OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly` | `expected <27> but was <30>` | 已知，开发库数据漂移 |
| 2 | `JobFailureServiceTest.existingClosedJobShouldReturnNormalStatus` | `expected <正常运行> but was <恢复中>` | 已知 |
| 3 | `JobFailureServiceTest.failureDetail_eventNotInFaultProcess_shouldThrow` | `expected <40006> but was <40401>` | 已知 |
| 4 | `JobFailureServiceTest.latestFaultShouldHaveCorrectRestartCount` | `expected <1> but was <0>` | 已知 |
| 5 | `JobFailureServiceTest.summaryShouldReturnAllFgActiveLogicalJobs` | `expected <true> but was <false>` | 已知 |
| 6 | `JobFailureServiceTest.errorDetailByLogId_shouldReturnContent` | `MyBatisSystemException` | 已知 |
| 7 | `JobFailureServiceTest.failureDetailByEvent_shouldReturnContent` | `BusinessException`（故障过程不存在或已被排除） | 已知 |

结论：7 项均为既有开发库实时数据漂移，与本轮补验无关；本轮新增 / 改动用例全部通过。`backend_build_status=FAILED` 仅因上述既有失败。
