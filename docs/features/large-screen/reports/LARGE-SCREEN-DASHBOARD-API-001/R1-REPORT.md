# LARGE-SCREEN-DASHBOARD-API-001-R1 · 第 3 步远端复审补验 · 实现报告

- 任务编号：`LARGE-SCREEN-DASHBOARD-API-001-R1`
- 复审对象：`f67a4d22c7facb1509cf52e08dc1fd63c727579d`
- 分支：`develop`
- 任务起点提交：`f67a4d2`；快进后基准 `34d3a1fe5a014b304f4461afef33d54a69422f6b`
- 提交/推送状态：未提交、未推送（等待本轮发布授权）
- 数据库写操作：无（仅开发库只读 `SELECT` 与 `SET TRANSACTION READ ONLY`）
- ZooKeeper 操作：无
- 真实 Kafka / 配置写入 / DDL / 页面改造：未执行
- A01～A12：`NOT_RUN`
- 产品缺陷：未发现；本轮未修改产品代码，仅补齐测试与文档

## 1. 下发与同步

- 当次授权为“保留本地改动，将 develop 快进同步至包含 `34d3a1f`”。已 `git fetch origin` 后 `git merge --ff-only 34d3a1f`，`f67a4d2 → 34d3a1f`，快进无合并提交。
- 来向提交仅改动功能 README 并新增 R1 提示词；既有本地改动保留、未覆盖：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`。

## 2. Oracle 只读快照与 MyBatis 实际路径（补验事项 1）

扩充 `OracleReadOnlySnapshotIntegrationTest`，在已配置的开发库上通过真实大屏 Mapper 与 `getDashboard()` 验证查询路径。全程只执行 `SET TRANSACTION READ ONLY` 与 `SELECT`，未写业务数据；材料不含连接串等敏感信息。

### 2.1 SET TRANSACTION 先于首条业务查询

- `DashboardReadOnlySnapshot` 实现先在事务内执行 `SET TRANSACTION READ ONLY`，再调用回调。
- Oracle 要求该语句为事务首条语句，否则后续业务查询会抛 `ORA-01453`。集成测试在快照回调内直接执行真实 Mapper 查询（`selectCumulativeOverview`、`selectTargetDataSources`、`selectTop10SourceDatabases`），全部正常返回；`mapperQueriesRunOnSingleReadOnlySession` 并断言回调处于真实事务（`TransactionSynchronizationManager.isActualTransactionActive()`）。真实 Mapper 查询能成功即证明 `SET TRANSACTION READ ONLY` 已先于业务查询执行（无 `ORA-01453`）。

### 2.2 同一事务绑定连接 / 同一 Oracle 会话

- `mapperQueriesUseTransactionBoundConnection`：在快照回调内取 `DataSourceUtils.getConnection(dataSource)`，断言 `DataSourceUtils.isConnectionTransactional(bound, dataSource)` 为真（快照连接为 Spring 事务绑定连接）；记录该连接 `SYS_CONTEXT('USERENV','SID')`，执行真实 Mapper 查询后，经 `JdbcTemplate` 观测到的 SID 与事务绑定连接的 SID 前后一致。
- 机制：`TransactionTemplate` 绑定单一连接；`JdbcTemplate` 与 mybatis-spring 均经 `DataSourceUtils.getConnection` 取用同一事务连接，故真实 Mapper SQL 与观测在同一 Oracle 会话上执行。
- `mapperQueriesRunOnSingleReadOnlySession`：真实 Mapper 查询前后的 SID 相同，证明查询未切换到新会话。

### 2.3 端到端真实路径

- `getDashboardRunsUnderReadOnlySnapshot`：在开发库上直接调用 `LargeScreenService.getDashboard()`，只读快照内跑通全部真实 Mapper SQL；断言返回核心指标、排行榜非空，近 7 天固定 7 点、今日分时固定 24 点。

### 2.4 异常传播与事务清理

- `callbackExceptionPropagatesAndConnectionIsReusable`：回调抛 `IllegalStateException` 向上传播；回滚后再次建立新快照执行 `SELECT 1 FROM DUAL` 成功，证明异常清理后连接可复用。

## 3. 补回两项原有断言（补验事项 2）

### 3.1 非 source 数据源过滤

- `LargeScreenServiceTest.coverageCountsDedupByDataSourceId` 扩充：启用探针同时引用 source（S1、S2）与非 source（T9，category=target）数据源。
- 断言 T9 不进入今日源库清单（`todaySourceDatabases` 无 T9、数量为 2），机构数与源库数仍为 2；同时保留同名不同 ID（S1/S2 同为 Org-A 仍计 2）与订阅表去重（S1 重复表 + S2 表 → 2）断言。

### 3.2 累计 Top 名称回退维度 ID

- 新增 `LargeScreenServiceTest.cumulativeTopNameFallsBackToDimValueWhenConfigMissing`：对累计 `top.sourceDatabases`、`top.targetDatabases` 走真实路径，配置名称缺失（S1 名称空、T1 无配置）时名称回退 `DIM_VALUE`（"S1"/"T1"）。
- 今日清单名称回退仍由既有 `todaySourceNameFallsBackToIdWhenOrgMissing`、`todayTargetNameFallsBackToId` 各自覆盖。

## 4. 修订覆盖说明（补验事项 3）

- 更新初版 `REPORT.md` §10.1：`coverageFiltersNonSourceCategory` 与 `top10NameFallbackToId` 两行标注为“R1 接续”，并新增 §10.3 区分初版覆盖缺口与 R1 接续用例。
- 初版 §4（983 用例统计）与 §6（原始失败对照）保持不变，作为初版历史证据。

## 5. 改动清单

- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/service/LargeScreenServiceTest.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/OracleReadOnlySnapshotIntegrationTest.java`
- `docs/features/large-screen/README.md`（R1 状态回写）
- `docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-API-001/REPORT.md`（§10.1/§10.3 修订）
- 本报告 `R1-REPORT.md`

无产品代码改动。

## 6. 测试命令与结果

| 命令 | 结果 |
| --- | --- |
| `mvn test -Dtest='LargeScreenServiceTest,LargeScreenControllerTest,LargeScreenMapperSqlCheckTest,OracleReadOnlySnapshotIntegrationTest'` | 39 通过，0 失败（Service 25 / Controller 3 / Mapper 7 / Oracle 集成 4），`BUILD SUCCESS` |
| `mvn test -Dtest='LogQuery*'` | 108 通过，0 失败，`BUILD SUCCESS` |
| `mvn -q -DskipTests clean package` | 成功，产出 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar` |
| `mvn clean test`（全量） | 986 用例，5 失败 + 2 错误，`BUILD FAILURE`（与已知 7 项一致，无新增，见 §8） |

## 7. Oracle 实测记录

- `OracleReadOnlySnapshotIntegrationTest`（`@SpringBootTest`，连开发库）4 通过；`HikariPool` 正常启动，无 `ORA-01453`。
- 观测来自实际执行的 Mapper SQL：回调内运行真实 `LargeScreenMapper` 方法与 `getDashboard()`，经事务绑定连接的 `SYS_CONTEXT('USERENV','SID')` 前后一致。
- 开发库统计表对 `LARGE_SCREEN_KAFKA_STATS` 当前为空（无配置、未消费），`getDashboard()` 走通空数据路径，返回 7 点趋势与 24 点分时。

## 8. 全量测试结果

`mvn clean test` 全量 986 用例，结果为 5 失败 + 2 错误（共 7 个失败方法），与已知 7 项一一对应，无新增；ZooKeeper 用例（67）全通过，无负载抖动。

| 测试类 | 初版 983 | 本轮 986 | 增减 | 原因 |
| --- | --- | --- | --- | --- |
| `LargeScreenServiceTest` | 24 | 25 | +1 | 新增 `cumulativeTopNameFallsBackToDimValueWhenConfigMissing`（另将非 source 断言扩充进既有 `coverageCountsDedupByDataSourceId`，方法数不变） |
| `OracleReadOnlySnapshotIntegrationTest` | 2 | 4 | +2 | 新增真实 Mapper 会话/事务绑定连接观测与 `getDashboard()` 端到端；原异常清理用例保留 |
| 其他类 | — | — | 0 | 未改动 |

失败逐项对照（与初版 §6 一致）：

| # | 测试方法 | 结果 | 与已知对照 |
| --- | --- | --- | --- |
| 1 | `OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly` | `expected <27> but was <30>` | 已知，开发库数据漂移 |
| 2 | `JobFailureServiceTest.existingClosedJobShouldReturnNormalStatus` | 状态不符 | 已知 |
| 3 | `JobFailureServiceTest.failureDetail_eventNotInFaultProcess_shouldThrow` | 结果码不符 | 已知 |
| 4 | `JobFailureServiceTest.latestFaultShouldHaveCorrectRestartCount` | `expected <1> but was <0>` | 已知 |
| 5 | `JobFailureServiceTest.summaryShouldReturnAllFgActiveLogicalJobs` | `expected <true> but was <false>` | 已知 |
| 6 | `JobFailureServiceTest.errorDetailByLogId_shouldReturnContent` | `Invalid column type: 1111` | 已知 |
| 7 | `JobFailureServiceTest.failureDetailByEvent_shouldReturnContent` | `故障过程不存在或已被排除` | 已知 |

结论：7 项均为既有开发库实时数据漂移，与本轮补验无关；`backend_build_status=FAILED` 仅因上述既有失败，本轮新增/改写用例全部通过。
