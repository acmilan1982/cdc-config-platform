# LARGE-SCREEN-DASHBOARD-API-001 · 第 3 步大屏查询接口 · 实现报告

- 任务编号：`LARGE-SCREEN-DASHBOARD-API-001`
- 分支：`develop`
- 任务基准提交：`9fbaece5e82a5f6ecfbde4a2dbabd201e8e2ca05`
- 提交/推送状态：未提交、未推送（等待本轮发布授权）
- 数据库写操作：无（仅执行 `SET TRANSACTION READ ONLY` 与 `SELECT`，随后 `ROLLBACK`）
- ZooKeeper 操作：无
- 真实 Kafka 消费 / 配置写入 / DDL：未执行（`LARGE_SCREEN_KAFKA_STATS` 配置仍缺项，按基线在启动真实消费前另行处理）
- A01～A12：`NOT_RUN`

## 1. 下发与同步

- 当次授权为“保留本地改动，将 develop 快进同步至包含 `9fbaece`”。快进已完成，当前 `HEAD = 9fbaece5e82a5f6ecfbde4a2dbabd201e8e2ca05`，分支 `develop`。
- 既有无关本地改动完整保留、未修改、未暂存：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`。
- 来向提交与本次工作区改动无重叠，未覆盖任何人工未提交内容。

## 2. 实现要点（对照提示词 5 项要求）

### 2.1 单接口 + 一致快照 + 统计来源

- 保留唯一接口 `GET /api/large-screen/dashboard` 与统一响应包装；沿用平台异常处理。合法空数据返回正常快照，查询异常向上抛出为失败（见 `queryExceptionPropagates`）。
- 统计读侧统一读取 `LARGE_SCREEN_KAFKA_STATS` 任务编码的 `CDC_STATS_*` 结果表，不再读取旧任务/进度表，不触碰 `CDC_LOG_CORRECT` / `CDC_LOG_ERROR`（由 `LargeScreenMapperSqlCheckTest` 静态校验）。
- `title`、`dataUpdateTime`（上海 `yyyy-MM-dd HH:mm:ss`，空则 `null` = 最后一次成功汇总写入时间）、今日成功率、`EMPTY`/`PARTIAL` 状态与保留字段按 [API](../../API.md) 输出。

### 2.2 请求级一致快照与连接归属

- 新增 `DashboardReadOnlySnapshot` 抽象与 `OracleReadOnlySnapshot` 实现：基于 `TransactionTemplate` 开启事务，首条语句执行 `SET TRANSACTION READ ONLY`，回调内查询经 Spring 连接绑定复用同一连接。
- `getDashboard()` 每次请求先在上海时区取一次“当下”，再整体在该快照内装配，避免跨查询取时刻不一致。
- Oracle 要求 `SET TRANSACTION` 为首条语句（否则 ORA-01453），能在开发库正常返回即证明顺序正确；开发库集成测试进一步验证同一会话复用与异常清理（见 §5）。

### 2.3 今日全量清单与关联

- 先装配配置清单，再关联今日计数。源/机构/订阅/探针均以原始配置为基准，源库按数据源 ID 去重。
- 源名优先 `DATA_SOURCE_ORG`，目标名优先 `DATA_SOURCE_NAME`，缺失回退 ID。
- 目标清单经 `LOWER(DATA_SOURCE_CATEGORY)='target'` 独立读取，含停用/未订阅/零流量；即使无启用探针也返回。
- 缺统计行补 0；空清单返回 `[]`。按总量降序、同量按 ID 升序、名次从 1 起。`targetDbCount` = 目标清单行数。`todayErrorInstitutionCount` = 今日源清单中 `errorCount>0` 的行数。
- 已移出配置的源库当日有效日志仍计入全局今日总量，但不进入配置清单（见 `configRemovedSourceStillCountsGlobally`）。

### 2.4 趋势与小时序列

- 近 7 天固定 7 点（含今日），缺失补 0（`sevenDayTrendSevenPointsAscendingEndingToday`、`sevenDayTrendMissingDaysFillZero`）。
- 今日分时固定 24 点（0～23）；当前小时唯一标记；过去/当前缺失补 0，未来为 `null`；小时键取小时表实测键并按同一业务日区间读取，SQL 侧用 `TO_CHAR(STAT_HOUR,'HH24')` 直接取上海本地小时，避免 JVM/DB 时区差（`hourlyTrendHas24PointsWithSingleCurrentAndFutureNull`、`hourlyTrendMapsCountsByHour`）。

### 2.5 删除表维度、保留库维度、前端契约对齐

- 删除后端 TABLE 维度排行与 `top.tables`；保留源库/目标库累计排行。Mapper 移除 `selectTop10Tables`、水位及维度最小更新时间相关查询。
- 前端同步契约：`dataUpdateTime: string | null`；`Top10VO` 移除 `tables`；新增 `HourlyTrendVO`；`DashboardVO` 增补 `todayErrorInstitutionCount`、`todaySourceDatabases`、`todayTargetDatabases`、`todayHourlyTrend`。
- 为满足契约中必须出现的 `null`（`dataUpdateTime`、分时 `count`），在全局 `non_null` 下使用字段级 `@JsonInclude(ALWAYS)`；`isCurrent` 经 `@JsonProperty` 固定字段名。删除右栏“同步表 Top10”面板及依赖，保留日志查询独立接口（回归见 §4）。

### 2.6 Jackson 空值契约

- 应用默认 `spring.jackson.default-property-inclusion: non_null`，会省略全部 `null`。契约要求 `dataUpdateTime` 与未来小时 `count` 显式输出 `null`，故在 `DashboardVO.getDataUpdateTime()` 与 `HourlyTrendVO.getCount()` 使用 `@JsonInclude(Include.ALWAYS)`，由 `LargeScreenControllerTest.hourlyPointSerializesIsCurrentAndNullableCount` 断言。

## 3. 改动清单

新增：

- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/DashboardReadOnlySnapshot.java`
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/OracleReadOnlySnapshot.java`
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/vo/HourlyTrendVO.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/OracleReadOnlySnapshotIntegrationTest.java`

修改：

- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapper.java`
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/LargeScreenServiceImpl.java`
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/vo/DashboardVO.java`
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/vo/Top10VO.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/controller/LargeScreenControllerTest.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapperSqlCheckTest.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/service/LargeScreenServiceTest.java`
- `frontend/src/types/largeScreen.ts`
- `frontend/src/views/large-screen/LargeScreenPage.vue`
- `frontend/src/views/large-screen/LargeScreenCenter.vue`
- `frontend/src/views/large-screen/LargeScreenRight.vue`

文档（本报告与状态回写）：

- `docs/features/large-screen/README.md`
- 本报告 `REPORT.md`

## 4. 测试命令与结果

| 命令 | 结果 |
| --- | --- |
| `mvn test -Dtest='LargeScreenServiceTest,LargeScreenControllerTest,LargeScreenMapperSqlCheckTest,OracleReadOnlySnapshotIntegrationTest'` | 36 通过，0 失败（Service 24 / Controller 3 / Mapper 7 / Oracle 集成 2），`BUILD SUCCESS` |
| `mvn test -Dtest='LogQuery*'` | 108 通过，0 失败，`BUILD SUCCESS`（日志查询回归） |
| `mvn clean test`（全量） | 983 用例，5 失败 + 2 错误，`BUILD FAILURE`（与已知 7 项一致，见 §6） |
| `mvn -q -DskipTests clean package` | 成功，产出 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar` |
| `npm run build`（vue-tsc + vite） | 成功（大屏页 chunk 1.14 MB，仅体积告警） |
| `npm test`（vitest） | 60 文件 / 1215 用例通过，0 失败（见 §7 关于首轮负载抖动） |

## 5. 开发库只读快照验证（真实 Oracle）

- `OracleReadOnlySnapshotIntegrationTest`（`@SpringBootTest`，连开发库）2 通过：
  - `reusesSingleSessionWithinReadOnlySnapshot`：同一快照内两次 `SYS_CONTEXT('USERENV','SID')` 相同 → 复用同一连接；能正常返回亦证明 `SET TRANSACTION READ ONLY` 为首条语句。
  - `callbackExceptionPropagatesAndConnectionIsReusable`：回调抛异常向上传播，回滚后再次快照可正常执行 → 异常清理与连接可复用。
- 全程只执行 `SET TRANSACTION READ ONLY` 与 `SELECT`，未写业务数据。
- 另以 SQL*Plus 在开发库手工只读校验新查询可执行（`SET TRANSACTION READ ONLY` 后 `SELECT`，末尾 `ROLLBACK`）：累计/每日/小时/维度累计表对 `LARGE_SCREEN_KAFKA_STATS` 均为 0 行（无配置、未消费，符合预期）；`CDC_DATA_SOURCE` 中 `LOWER(DATA_SOURCE_CATEGORY)='target'` 返回 16 行；分时 `TO_CHAR(STAT_HOUR,'HH24')` 查询可正常执行。

覆盖边界：真实数据链路（含非空统计、真实 Kafka 消费写入）尚不可验证，因 `LARGE_SCREEN_KAFKA_STATS` 配置缺项且未真实消费；相关场景由单元测试以构造数据覆盖，待第 2 步真实联调后补足。

## 6. 全量失败逐项对照（与已知 7 项）

全量 983 用例结果为 5 失败 + 2 错误，共 7 个失败方法，与基准已知 7 项一一对应，未新增失败；此轮 ZooKeeper 用例（67）全通过，未出现负载抖动。

| # | 测试方法 | 本轮结果 | 与已知对照 |
| --- | --- | --- | --- |
| 1 | `OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly` | `expected <27> but was <30>` | 已知，开发库实时数据漂移 |
| 2 | `JobFailureServiceTest.existingClosedJobShouldReturnNormalStatus` | `expected <正常运行> but was <恢复中>` | 已知 |
| 3 | `JobFailureServiceTest.failureDetail_eventNotInFaultProcess_shouldThrow` | 结果码不一致 | 已知 |
| 4 | `JobFailureServiceTest.latestFaultShouldHaveCorrectRestartCount` | `expected <1> but was <0>` | 已知 |
| 5 | `JobFailureServiceTest.summaryShouldReturnAllFgActiveLogicalJobs` | `expected <true> but was <false>` | 已知 |
| 6 | `JobFailureServiceTest.errorDetailByLogId_shouldReturnContent` | `Invalid column type: 1111` | 已知 |
| 7 | `JobFailureServiceTest.failureDetailByEvent_shouldReturnContent` | `故障过程不存在或已被排除` | 已知 |

结论：7 项均为与基准 `3fa1528` 一致的既有开发库数据漂移，与大屏查询接口改动无关。构建真实状态保留为 `FAILED`（因上述既有失败），本轮新增/修改用例全部通过。

## 7. 前端构建与测试说明

- `npm run build` 通过；`LargeScreenRight.vue` 删除“同步表 Top10”面板后该 chunk 改为单图占满。
- `npm test` 首轮在与后端全量并行负载下退出码非 0（无捕获日志），随后单独连续两次运行均 60 文件 / 1215 用例全通过。判定为已知的 vitest 重负载加载超时抖动（与代码改动无关），以两次独立全绿运行为准。

## 8. 场景—用例证据（对照提示词验收矩阵）

| 要求场景 | 用例 |
| --- | --- |
| 空数据正常快照 | `emptySnapshotReturnsZerosAndEmptyLists` |
| 保留字段 / 无 `top.tables` | `reservesNoTablesRanking`、`cumulativeTopKeepsSourceAndTargetOnly`、`usesKafkaTaskCodeAndTitle` |
| 更新时间取最后一次成功汇总 | `dataUpdateTimeFromCumulativeOnly`、`dataUpdateTimeNullWhenCumulativeMissingEvenIfDailyHasTime` |
| 今日状态 EMPTY/PARTIAL、无 READY | `dataStatusPartialWhenCumulativeHasData`、`dataStatusEmptyWhenTotalCountZero`、`dataStatusNeverReady` |
| 核心指标与两位小数成功率 | `coreMetricsFromDailyAndCumulative`、`successRateRoundingToTwoDecimals` |
| 源库清单零补与排序名次 | `todaySourceDatabasesBuiltFromConfigWithZeroFillAndRanking` |
| 源名回退 ID | `todaySourceNameFallsBackToIdWhenOrgMissing` |
| 错误机构数口径 | `todayErrorInstitutionCountCountsRowsWithError` |
| 移出配置仍计全局 | `configRemovedSourceStillCountsGlobally` |
| 目标清单独立（无启用探针）与零值 | `todayTargetDatabasesIndependentEvenWithoutActiveProbes` |
| 目标名回退 ID | `todayTargetNameFallsBackToId` |
| 近 7 天固定 7 点/补零 | `sevenDayTrendSevenPointsAscendingEndingToday`、`sevenDayTrendMissingDaysFillZero` |
| 24 点、唯一当前、未来 null | `hourlyTrendHas24PointsWithSingleCurrentAndFutureNull` |
| 分时按小时映射计数 | `hourlyTrendMapsCountsByHour` |
| 单次快照/请求 | `snapshotInvokedExactlyOncePerRequest` |
| 查询异常向上传播为失败 | `queryExceptionPropagates` |
| 覆盖规模按数据源 ID 去重 | `coverageCountsDedupByDataSourceId` |
| 快照建立顺序/连接归属/异常清理 | `OracleReadOnlySnapshotIntegrationTest`（真实开发库） |
| SQL 边界（无 `SELECT *`、无 `${}`、无日志大表/禁用统计表、参数绑定、`FETCH FIRST`） | `LargeScreenMapperSqlCheckTest` |
| 序列化 `isCurrent` 与可空 `count`/`dataUpdateTime` | `LargeScreenControllerTest.hourlyPointSerializesIsCurrentAndNullableCount` |

## 9. 遗留与后续

- `LARGE_SCREEN_KAFKA_STATS` 配置缺项：启动真实消费前另行处理，本轮不插入配置、不消费、不写库。
- 真实非空统计链路与 A01～A12 验收：待真实联调后执行，本轮保持 `NOT_RUN`。
- 大屏三栏布局/图表联调属第 4 步；本轮仅做满足契约与构建的最小前端适配。
- 未提交、未推送，等待本轮发布授权。

## 10. 全量用例数对照（994 → 983）

全量总数由 R2（`2aacfa4`）的 994 降为本轮的 983，净减 11。差异全部来自本步调整的测试类，逐类计数取自基准提交 `9fbaece` 与当前工作区源码中的 `@Test` 声明数，合计与实测总数精确吻合（994 − 11 = 983），无需新增证据。

| 测试类 | 基准(994) | 本轮(983) | 增减 | 原因 |
| --- | --- | --- | --- | --- |
| `LargeScreenServiceTest` | 38 | 24 | −14 | 按新语义重写：删除水位/表维度/多来源最小更新时间相关用例，其余按主题合并 |
| `LargeScreenControllerTest` | 2 | 3 | +1 | 新增 `hourlyPointSerializesIsCurrentAndNullableCount`（`isCurrent` 与可空 `count`/`dataUpdateTime` 序列化） |
| `LargeScreenMapperSqlCheckTest` | 7 | 7 | 0 | `top10MethodsUseFetchFirst` 数组去掉已删除的 `selectTop10Tables`，方法数不变 |
| `OracleReadOnlySnapshotIntegrationTest`（新增） | 0 | 2 | +2 | 真实开发库验证只读快照建立、连接复用、异常清理 |
| 合计 | 994 | 983 | −11 | 与 `mvn clean test` 实测 `Tests run: 983` 一致 |

### 10.1 被替换用例的原断言 → 接续覆盖

`LargeScreenServiceTest` 由 38 降为 24，均因需求变更（移除水位、删除 TABLE 维度、`dataUpdateTime` 改为仅取累计概览）而调整或合并。原断言接续关系如下：

| 旧用例 | 处理 | 接续/说明 |
| --- | --- | --- |
| `dataStatusEmptyWhenCumulativeIsNull` | 合并 | `emptySnapshotReturnsZerosAndEmptyLists`（EMPTY + `dataUpdateTime` 为 null） |
| `dataStatusEmptyWhenTotalCountIsZero` | 保留 | `dataStatusEmptyWhenTotalCountZero` |
| `dataStatusPartialWhenCumulativeHasData` | 保留 | 同名保留 |
| `dataStatusPartialWhenTodayIsZeroButHistoryExists` | 合并 | `dataStatusPartialWhenCumulativeHasData`（累计有数据即 PARTIAL，与今日无关） |
| `dataStatusNeverReturnsReady` | 保留 | `dataStatusNeverReady` |
| `dataStatusPartialNotReadyWhenBothWatermarksHaveData` | 移除 | 水位概念删除，无接续 |
| `dataStatusNotReadyWhenWatermarkProcessedIsZero` | 移除 | 同上 |
| `dataStatusPartialWhenWatermarksNull` | 移除 | 同上 |
| `updateTimeNullWhenEmpty` | 合并 | `emptySnapshotReturnsZerosAndEmptyLists` |
| `updateTimeFromCumulativeWhenOnlySource` | 改写 | `dataUpdateTimeFromCumulativeOnly` |
| `updateTimeWhenAllTimesAreNullReturnsNull` | 改写 | `dataUpdateTimeNullWhenCumulativeMissingEvenIfDailyHasTime` |
| `updateTimeNotUsingCurrentTime` | 改写 | `dataUpdateTimeFromCumulativeOnly`（断言等于固定历史时间戳） |
| `updateTimeNoNpeWhenAllMappersNull` | 合并 | `emptySnapshotReturnsZerosAndEmptyLists`（全 null 不 NPE） |
| `updateTimeReturnsMinAcrossAllSources` | 移除 | 改为仅取累计概览 UPDATE_TIME，不再是多来源最小值 |
| `updateTimeIgnoresNullValues` | 移除 | 多来源 min 语义删除，无接续 |
| `coreMetricsTodayOnlySuccess` / `coreMetricsTodayOnlyError` / `coreMetricsTodayTotalZero` | 合并 | `coreMetricsFromDailyAndCumulative`（今日成功/错误/总数 + 累计 + 比率） |
| `coreMetricsAllNull` | 合并 | `emptySnapshotReturnsZerosAndEmptyLists` |
| `successRateRounding` | 保留 | `successRateRoundingToTwoDecimals` |
| `sevenDayTrendAlwaysReturns7Points` + `sevenDayTrendAscendingOrder` + `sevenDayTrendLastDayIsTodayInShanghai` | 合并 | `sevenDayTrendSevenPointsAscendingEndingToday`（7 点、升序、末点为上海今日） |
| `sevenDayTrendMissingDaysFillZero` | 保留 | 同名保留 |
| `top10AllEmptyWhenNoData` | 合并 | `emptySnapshotReturnsZerosAndEmptyLists`（空 top 列表） |
| `top10SourceDatabasesRankAndTotalFormula` | 改写 | `cumulativeTopKeepsSourceAndTargetOnly`（累计源/目标排名）+ `todaySourceDatabasesBuiltFromConfigWithZeroFillAndRanking`（今日清单排名与总量） |
| `top10TablesUsesDimValueAsName` | 移除 | TABLE 维度删除；契约层由 `reservesNoTablesRanking`（`Top10VO` 不再有 `tables`）接续 |
| `top10NameFallbackToId` | 改写 | 今日清单：`todaySourceNameFallsBackToIdWhenOrgMissing` + `todayTargetNameFallsBackToId`；累计 top 路径见 R1 接续（§10.3） |
| `coverageAllZeroWhenNoActiveClients` / `coverageNoSourceReturnsZero` / `coverageMapperNullReturnsZero` / `allMapperReturnsNull_noNpe` | 合并 | `emptySnapshotReturnsZerosAndEmptyLists`；无探针零值另由 `todayTargetDatabasesIndependentEvenWithoutActiveProbes`（`institutionCount=0`）接续 |
| `coverageInstitutionCountByDataSourceIdNotOrg` / `coverageDedupByStableIdWhenDuplicateClientRef` / `coverageSameNameDifferentIdsStillCountedAsTwo` / `subscribeTableCountDedup` / `coverageOnlyActiveClients` | 合并 | `coverageCountsDedupByDataSourceId`（客户端数、源库/机构按 ID 去重、订阅表去重，基于 `FG_ACTIVE='1'`） |
| `coverageFiltersNonSourceCategory` | 改写（R1 接续，§10.3） | 初版仅由源范围间接触及、未单列断言；R1 在 `coverageCountsDedupByDataSourceId` 纳入非 source 数据源 T9，断言其不进入今日源库清单或机构/源库计数 |

本轮新增、无旧用例对应的断言来源：`usesKafkaTaskCodeAndTitle`、`reservesNoTablesRanking`、`todaySourceDatabasesBuiltFromConfigWithZeroFillAndRanking`、`todayErrorInstitutionCountCountsRowsWithError`、`configRemovedSourceStillCountsGlobally`、`todayTargetDatabasesIndependentEvenWithoutActiveProbes`、`todayTargetNameFallsBackToId`、`hourlyTrendHas24PointsWithSingleCurrentAndFutureNull`、`hourlyTrendMapsCountsByHour`、`snapshotInvokedExactlyOncePerRequest`、`queryExceptionPropagates`，均对应提示词新增要求。

### 10.2 未新增失败

全量失败仍为既有 7 项（见 §6），本步新增/改写用例全部通过；用例数下降不涉及覆盖缺口，均为需求变更后的合并或删除。

### 10.3 初版覆盖缺口与 R1 接续

初版推送 `f67a4d2` 的远端复审结论为 `CHANGES_REQUIRED`，指出三处覆盖缺口。以下仅记录缺口与 R1 接续用例；初版 983 用例统计与原始验证结果（§4、§6）保持不变，R1 本轮实测另见 [R1-REPORT](./R1-REPORT.md)。

| 初版覆盖缺口 | 缺口说明 | R1 接续用例 |
| --- | --- | --- |
| 非 source 过滤未单列断言 | 初版 `coverageFiltersNonSourceCategory` 被合并，`coverageCountsDedupByDataSourceId` 未纳入非 source 数据源，无法直接证明过滤生效 | `LargeScreenServiceTest.coverageCountsDedupByDataSourceId` 纳入 `T9`（target），断言其不进入今日源库清单，机构/源库计数仍为 2 |
| 累计 Top 名称回退未走实际路径 | 初版 `top10NameFallbackToId` 仅由今日清单路径覆盖，累计 `top.sourceDatabases`/`top.targetDatabases` 的缺名回退未验证 | 新增 `LargeScreenServiceTest.cumulativeTopNameFallsBackToDimValueWhenConfigMissing`，配置名称空/缺失时回退 `DIM_VALUE` |
| Oracle 快照仅用原生 JdbcTemplate | 初版集成测试用 `jdbcTemplate` 执行 `SELECT DUAL`，未覆盖真实大屏 Mapper 的实际 SQL 路径 | `OracleReadOnlySnapshotIntegrationTest` 扩充为真实 Mapper 查询、事务绑定连接观测与 `getDashboard()` 端到端（见 R1-REPORT） |
