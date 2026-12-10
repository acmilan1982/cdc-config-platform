# LARGE-SCREEN-ACCEPTANCE-001 · 第 5 步实现复审与正式验收 · 报告

- 任务编号：`LARGE-SCREEN-ACCEPTANCE-001`
- 分支：`develop`
- 任务基准提交：`00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`（第 2/3/4 步复审通过实现截至 `2aacfa4`、`4a6e5e7`、`d09c36d`；`00bcd2d` 为第 5 步登记提交，仅在 `d09c36d` 之上新增验收提示词与 README 登记，无代码变化）。本地 `develop` 落后 `origin/develop` 3 个提交，本轮发布基于最新 `origin/develop` 的独立工作区整理，主工作区保持不变
- 结果提交号：本任务发布提交（完整提交号见本轮交付回传与 `origin/develop` 最新提交）
- 数据库写操作：阶段一按负责人 EXECUTE 授权执行受控写库（补建任务配置、测试 Topic 位点、结果表批次提交），结束后已执行 `30-restore-all.sql` 恢复基线；阶段二经负责人再次授权执行 `40` 补建任务配置并启动 5201 真实消费（方案 A，从最早位点全量回补），消费自身向五表与位点提交；`43` 清理**未执行**，真实数据保留
- ZooKeeper 写操作：无（仅后端启动时只读连接 `/bsoft-cdc`）
- 真实 Kafka 消费：阶段一仅在测试 Topic `lsacc-r3-*` 上启用，测试后已停止并恢复；阶段二在真实 Topic `cdc.sync.server.logs.v1` 上启用（方案 A 全量回补至追平），随后优雅停止 5201（详见 §3B、§3C）；2026-12-10 重启 5201 自位点 `28,026,956` 续跑并追平至 `32,792,690`（§3D）
- A01～A12 汇总：`PASS` 12、`FAIL` 0、`BLOCKED` 0、`NOT_RUN` 0（A07/A09/A10 采用 R1 PART C 隔离夹具结论，见 §3A.7；A03「提交失败/结果未知」**子项**仍为 `BLOCKED`，见 §3A）
- 人工视觉与业务确认：**待负责人实际确认**（本报告 PASS 仅代表 Agent 执行结果，不等于正式批准）；阶段二页面与续跑/跨日证据已固化（§3B、§3D），等待负责人目测

> 说明：本报告汇总三轮证据并按 `ACCEPTANCE.md` 基线结项。**首轮只读 / 隔离响应**：页面/接口层确定 UI 行为（A05、A06、A08、A11）在 1920×1080 实际页面执行并记 `PASS`（A08 含完整滚动周期实测；A10 UI 子项通过）。**R1 PART C（2026-12-09）**：在隔离 Schema `LSACC` + 独立 8090 后端上以真实 API/页面完成 A07、A09、A10，取证后 `DROP USER LSACC CASCADE` 清理（见 §3A.7）。**R3 阶段一（2026-12-09）**：在开发库 + 受控 Kafka 测试 Topic（`lsacc-r3-*`）上补做并 `PASS` A01、A02、A03、A04、A12（A03「提交失败/结果未知」子项 `BLOCKED`，以自动化用例 + A12 真实 CAS 覆盖）。三轮后 A01～A12 案例级全部 `PASS`，仅 A03 一子项 `BLOCKED`。**阶段二（2026-12-09）**：经负责人批准 D1 + 方案 A，在真实 Topic `cdc.sync.server.logs.v1` 上端到端展示，完成 Oracle / 8080 API / 大屏页面三面对账（§3B），随后优雅停机并记录续跑点（§3C）。**续跑与跨日（2026-12-10）**：重启 5201 自 `28,026,956` 续跑并追平至 `32,792,690`，12-10 今日量与 Oracle/API/页面一致，12-09 仍作历史日期展示（§3D）。

## 1. 验证环境与数据来源

- 运行时：JDK 8（1.8.0_202）、Maven 3.8.8、Node.js + npm（项目预装，未更换）。
- 真实只读库：Oracle 开发库 `CDC@//192.168.174.65:1521/prod.enmotech.com`，全程仅 `SELECT`。
- 后端：以任务基准源码打包产物启动（端口 8080），空 Kafka `bootstrap-servers` → 启动日志明确暂停大屏消费、不连接默认 broker；全仓无 `@Scheduled`/`@EnableScheduling`，唯一启动钩子为 `KafkaStatsConsumerStartup`，启动不写库。
- 前端：复用既有 dev server（`0.0.0.0:5173`，源码与 HEAD 一致）；隔离响应通过 Playwright `page.route('**/api/large-screen/dashboard')` 注入并标注数据来源。
- 真实只读 API：`GET http://192.168.174.70:8080/api/large-screen/dashboard` → HTTP 200，`code=200`，`dataStatus=EMPTY`，`top` 存在但无 `top.tables`，`todayHourlyTrend` 24 点，未来小时为 `null`（脱敏证据见 `evidence/real-api-empty-snapshot.json`）。
- 隔离设施：未提供隔离 Kafka 与隔离 Oracle；`LARGE_SCREEN_KAFKA_STATS` 任务配置在开发库仍缺失（`CDC_STATS_TASK_CONFIG` 仅 `LARGE_SCREEN_STATS`，`ENABLED=1`），该项配置补写不在本任务范围。

## 2. 运行命令与结果

| 项 | 命令 | 退出码 | 结果 |
| --- | --- | --- | --- |
| 后端打包 | `cd backend && mvn -q -DskipTests clean package` | 0 | 生成 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`（62,119,619 B，2026-12-09 13:11） |
| 后端定向测试 | `mvn -q -DfailIfNoTests=false -Dtest='<大屏 Kafka/查询/一致性/LogQuery 定向类>' test` | 0 | 18 类 **239** 用例，0 失败 / 0 错误 / 0 跳过 |
| 前端类型检查+构建 | `cd frontend && npm run build`（`vue-tsc --noEmit && vite build`） | 0 | 类型检查通过，构建成功；仅既有 chunk > 500 kB 提示（非错误） |
| 前端定向用例 | `npx vitest run src/views/large-screen src/config/menu.spec.ts src/layouts/Sidebar.spec.ts` | 0 | 6 文件 **38** 用例全部通过 |

后端定向类及数量：DimKeyBuilderTest(19)、KafkaBatchAggregatorTest(8)、KafkaLogMessageParserTest(14)、KafkaStatsBatchServiceTest(9)、KafkaStatsConfigLoaderTest(8)、KafkaStatsConsumerEngineTest(23)、KafkaStatsResultWriterTest(4)、KafkaStatsTopicResolverTest(6)、LargeScreenControllerTest(3)、LargeScreenMapperSqlCheckTest(7)、LargeScreenServiceTest(25)、OracleReadOnlySnapshotIntegrationTest(5，真实只读库)、LogQueryConfigTest(9)、LogQueryControllerTest(13)、LogQueryFingerprintTest(10)、LogQueryMapperXmlCheckTest(13)、LogQueryServiceImplTest(53)、LogQueryStaticCheckTest(10)。

前端定向文件：LargeScreenCenter(3)、LargeScreenPage(12)、LargeScreenLeft(11)、LargeScreenRight(3)、menu(7)、Sidebar(2)。

后端测试日志中出现的 `ERROR` 行均为负向用例的预期日志（`KafkaStatsConsumerEngine`「simulated read failure」、`LogQueryServiceImpl`「database access failed」），对应用例断言通过。任务开始前已存在的 `monitor.jobfailure` 无关失败类（`JobFailureServiceTest`、`OracleDateMappingTest`）本轮未纳入定向范围，未运行、未修改。

## 3. A01～A12 验收矩阵

| 用例 | 需求 | 结果 | 数据来源 | 实测结果 | 证据 | 未覆盖 / 阻断条件 |
| --- | --- | --- | --- | --- | --- | --- |
| A01 | R01、R04 | **PASS** | 受控 Kafka 测试 Topic（开发环境）+ 开发库 | 仅消费指定 Topic 分区 0 且从最早非零位点开始（a01 beginning=7、a01b `delete-records` 后 beginning=1 均正确初始化）；正常批 `cumulative=1,daily=1,hourly=1,dimCum=4,dimDaily=4`；异常配置 v1~v5（配置缺失/空白/重复2条/中心端2个/中心端0个）均「消费未启动」仅暂停、位点不推进；`GET /api/log-query/status` 返回 200（`enabled=false`，服务可用）；建表/结构只读子项见前轮 | §3A 摘录、`R3-APPROVAL` 脚本 | 日志查询功能回归引用既有 18 类 239 用例（`LogQueryControllerTest(13)`、`LogQueryServiceImplTest(53)` 等；详见 §3A） |
| A02 | R02、R10 | **PASS** | 受控 Kafka 测试 Topic + 开发库 | 增量 +6S/+4E/+10：与 pre(7/5/12)→post(13/9/22) 一致；小时桶跨日/跨时正确（12-08 23、12-09 00/08/09/10/11/23 各自独立）；逐日 hourly 之和=daily（12-08 1=1、12-09 20=20，合计 21=21）；双空时间消息仅计入累计（以 `__UNIDENTIFIED_SOURCE/TARGET__` 维度各 1 体现），不进日/小时 | §3A（`a02-pre/a02-post` 摘录） | — |
| A03 | R03 | **PASS**（子项「提交失败/结果未知」= `BLOCKED`） | 受控 Kafka + 可设置位点的开发库 | 混合有效/无效批：无效跳过、有效计数、进度=最后处理+1；边界① 位点0<起点3：`早于最早可读位置…缺口3条…推进到可读起点`，过期区间不计数；边界② 位点==end：等待后追加1条计1次、进度+1；边界③ 位点100>end 8：`超出末尾位置…暂停…等待人工核对`，位点与汇总量不变；提交前后重启=每场景独立实例启动+恢复重读（A12 真实走 `enterRecovery`）。**子项 BLOCKED**：单实例无法确定性注入「提交失败/结果未知」，以自动化用例+A12 真实 CAS 覆盖 | §3A、`a03-*-run.log`、`a12-*-run.log` | 「提交失败/结果未知」确定性注入未实测（见 §3A 说明） |
| A04 | R03、R05 | **PASS**（页头时间未单独取证） | 受控 Kafka + 开发库 | 整批 8 条不可解析：逐条 `跳过无法处理…原因=…`（JSON/缺resultCode/无法分类resultCode/time格式/非对象等）；进度前移至 8；汇总量 pre+post 均为 21/14/35 不变（无任何 merge）；**页头「最近更新时间」本轮未单独截图取证**，以库侧「累计/日/小时行数与值不变、仅位点前移」佐证 | §3A（`a04-pre/a04-post` 摘录） | 页头时间展示未单独取证（DB 证据已证「最近更新时间不变」口径） |
| A05 | R05 | **PASS**（UI 层） | 真实菜单新标签 + 真实只读 API + 隔离响应 | 点「运行监控 → 数据同步统计大屏」在**新标签**打开 `/large-screen`，原标签 URL 不变且可用（窗口页数 2）；新标签标题「镜像数据采集统计」，真实空库显示空态。隔离响应下：标题正确、显示「最近更新时间 2026-12-09 13:10:00」、全文无「部分数据」、可见页面 60 秒刷新（请求 1→2） | `evidence/A05-01-menu-sidebar-1920x1080.png`、`A05-02-newtab-real-empty-1920x1080.png`、`A05-03-title-writetime-1920x1080.png`、`checks.a05_menu/a05_content` | 真实库为空的端到端写入时间未产生（空态） |
| A06 | R06、R08 | **PASS**（UI 层） | 隔离响应 | 环形图成功率「80.00%」；出错机构数 1；成功量 8、错误量 2；错误机构行橙点 1 个；悬浮显示「同步量 10 / 成功量 8 / 错误量 2」 | `evidence/A06-successrate-80-1920x1080.png`、`checks.a06` | 日志→计数派生的真实消费链路由 A02/A03/A12（R3 阶段一）实测佐证，不影响本 UI 层 PASS |
| A07 | R07、R11 | **PASS** | R1 PART C：隔离 Schema `LSACC` + 独立 8090 后端真实 API | `coverageStats=(3,3,3,3,5)`、`todaySync=100/80/20`、成功率 80.00（数值比较）、`cumulativeSync=1100`、`dataStatus=PARTIAL`、`todayErrorInstitutionCount=2` 全部符合预期；`dataUpdateTime`=夹具 `UPDATE_TIME`；今日同步量=日表、累计含较早日期 | R1-REPORT.md §4/§6.6、`evidence/r1-exec/c14-api.txt` | 隔离夹具取证后 `DROP USER LSACC CASCADE`（共享库未改） |
| A08 | R08、R12 | **PASS**（UI 层） | 隔离响应（40 行） | 40 家全部渲染；按量降序（1200→1175→…→275→0→0）；横条宽度单调递减与条数一致；2 个零值机构可识别；**完整滚动周期实测**：视口 487px、轨道 1239px、`maxScroll=752px`，约 25.6s 匀速滚到 `offset=752px`（触底），触底后在 `offset≈max` 处停留（80ms 采样平台约 586ms、到达→回卷采样跨度约 669ms；代码常量 `BOTTOM_HOLD_MS=700`，前端单测断言触底连续停留 ≥5 帧），随后回卷到 `offset≈0.5px` 并继续滚动（`fullCycleObserved=true`）；悬浮暂停（`data-paused=true`）并显示三项「同步量 1,200 / 成功量 1,200 / 错误量 0」 | `evidence/A08-40-sources-scroll-1920x1080.png`、`A08-cycle-01-top-1920x1080.png`、`A08-cycle-02-bottom-1920x1080.png`、`A08-cycle-03-wrap-1920x1080.png`、`checks.a08`、`a08-cycle-checks.json` | 滚动/悬停 UI 判定完整；真实消费写入链路由 A12（R3 阶段一）实测佐证，不影响本 UI 层 PASS |
| A09 | R09 | **PASS** | R1 PART C：隔离夹具 + 8090 后端真实 API/页面 | `targetDbCount=5`；`todayTargetDatabases` 恰 5 行 `40/30/30/0/0`；R1T1（大写 `TARGET`）仍命中、R1T4 停用与 R1T5 未订阅仍入清单；目标维度合计=源维度合计=当日总表=`80/20/100` | R1-REPORT.md §4/§6.4、`evidence/r1-exec/c14-api.txt`、`c15-page.txt` | 隔离夹具取证后已清理 |
| A10 | R10 | **PASS** | R1 PART C 日/小时表逐点对照（叠加首轮 UI 子项） | `sevenDayTrend` 7 点 `120/130/140/150/160/170/100` 以请求日结尾；`todayHourlyTrend` 24 点 hour 0..23、唯一 `isCurrent`=上海小时 `H=14`、过去/当前=夹具（无行则 0）、未来 `count` 显式 `null`；首轮 UI 子项（7 日期/24 点/当前高亮/未来留空）保留 | R1-REPORT.md §4/§6.6、`evidence/r1-exec/c14-api.txt`；首轮 `evidence/A10-trends-1920x1080.png` | 隔离夹具取证后已清理 |
| A11 | R06、R12 | **PASS**（真实空态 + 隔离响应） | 真实只读 API（空态）+ 隔离响应（失败/过期/恢复） | 真实空库：中性环「暂无今日数据」；首次失败：「数据加载失败，请稍后刷新页面」；刷新失败：保留快照（成功量 8）与更新时间 10:20:30 并显示过期提示；恢复后撤除提示、更新时间更新为 10:21:00 | `A11-01-empty-ring-real-1920x1080.png`、`A11-02-first-fail-1920x1080.png`、`A11-03-refresh-fail-stale-1920x1080.png`、`A11-04-recovered-1920x1080.png`、`checks.a11_empty/a11_firstFail/a11_stale` | — |
| A12 | R03、R11 | **PASS** | 受控 Kafka 双实例（5200/5201 同起点10）+ 开发库 | 两实例同起点竞争：一份 10→20 提交成功，另一份 CAS `expected 1 row, got 0` → `提交结果未知或失败…重新读取库内进度` → `恢复完成，按库内位置20继续`；结果表 S0(21/14/35)→S1(27/18/45) 增量恰为 +6S/+4E/+10（仅一次）；小时表同任务同小时仅 1 行；维度表仅源/目标；接口 `dataStatus=PARTIAL`、`top` 仅 `sourceDatabases/targetDatabases`（无 `top.tables`）、`subscribeTableCount=9` 来自配置 | §3A、`a12-5200/5201-run.log`、`a12-S0/S1.txt`、`dashboard.json` | — |

### 结果统计

| 结果 | 数量 | 用例 |
| --- | --- | --- |
| PASS | 12 | A01、A02、A03（含 1 个 `BLOCKED` 子项）、A04、A05、A06、A07、A08、A09、A10、A11、A12 |
| FAIL | 0 | — |
| BLOCKED | 0 | 无（案例级）；A03「提交失败/结果未知」子项仍 `BLOCKED`，见 §3A |
| NOT_RUN | 0 | — |

> 说明：案例级已全部结项——A05/A06/A08/A11 为首轮 UI PASS；**A07/A09/A10 采用 R1 PART C**（隔离 Schema `LSACC` + 8090 真实 API，已清理）结论（见 §3A.7）；**A01/A02/A03/A04/A12 为 R3 阶段一**（开发库 + 受控 Kafka 测试 Topic，见 §3A）结论。唯一未实测为 A03「提交失败/结果未知」**子项**（单实例无法确定性注入，以自动化用例 + A12 真实 CAS 覆盖）。按负责人指示，该子项继续保持 `BLOCKED`。

## 3A. R3 阶段一执行结果（受控 Kafka · 开发环境 · 2026-12-09）

### 3A.1 执行范围与环境

- 环境：开发库 `CDC@//192.168.174.65:1521/prod.enmotech.com` + 开发 Kafka `10.19.16.111:9092`；产品 jar `backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`。
- 仅使用测试 Topic `lsacc-r3-{a01,a01b,a02,a03,a04,a12}-20261209t1500`（单分区 0），**未读、未写、未改**真实 Topic `cdc.sync.server.logs.v1`。
- 受控写库经负责人 EXECUTE 授权，按 A01→A02→A03→A04→A12 顺序；每用例后以 `30-restore-all.sql` 回基线再进入下一用例；全程结束后再次恢复并只读复核（§3A.5）。
- 消费实例：单实例 5201（A12 额外并行 5200 制造同起点竞争），均绑定 `127.0.0.1`；取证接口经既有只读后端 8080（读同一开发库）与前端 5173。
- 启动/停止日志与库快照原始文件位于 `/tmp/r3-run/*-run.log`、`*-pre/post.txt`、`a12-S0/S1.txt`、`dashboard.json`（临时目录，脱敏摘录如下，报告以摘录为准）。

### 3A.2 逐用例子项状态

| 用例 | 子项 | 状态 | 证据要点 |
| --- | --- | --- | --- |
| A01 | 正常样例：单分区、最早非零起点 | PASS | `以最早位置 7 初始化`；批次 `cumulative=1,daily=1,hourly=1,dimCum=4,dimDaily=4` |
| A01 | `delete-records` 后非零最早位置 | PASS | `以最早位置 1 初始化`；仅消费可读区间 |
| A01 | v1 配置缺失 | PASS | WARN `中心端 Server001 缺少 CONFIG_KEY='server-log-topic-name' 配置`，未启动 |
| A01 | v2 配置空白 | PASS | WARN `…配置为空白`，未启动 |
| A01 | v3 配置重复 2 条 | PASS | WARN `…配置重复 2 条`，未启动 |
| A01 | v4 中心端 2 个 | PASS | WARN `CDC_SERVER 登记了 2 个中心端，无法唯一确定日志 Topic`，未启动 |
| A01 | v5 中心端 0 个 | PASS | WARN `CDC_SERVER 未登记任何中心端`，未启动 |
| A01 | 日志查询可用 | PASS | 实际核对 `GET /api/log-query/status` → 200 `{"code":200,...,"data":{"enabled":false}}`；功能回归引用既有 18 类 239 用例（`LogQueryControllerTest(13)`、`LogQueryServiceImplTest(53)`、`LogQueryMapperXmlCheckTest(13)` 等） |
| A02 | 08:59/09:00 小时边界 | PASS | 小时桶 `08`、`09` 各自独立 |
| A02 | 跨午夜 | PASS | `12-08 23`、`12-09 00` 分列日/小时 |
| A02 | 仅 `insertTime` | PASS | 正常入桶 |
| A02 | 双空时间仅计累计 | PASS | 仅出现 `__UNIDENTIFIED_SOURCE/TARGET__` 各 1（累计维度），不进日/小时 |
| A02 | 逐日小时之和=日总量 | PASS | 12-09 各小时合计 20=daily 12-09 的 20；12-08 小时 1=daily 12-08 的 1（合计 21=21，见 §3A.4） |
| A03 | 混合有效/无效、进度=最后处理+1 | PASS | `a03→NEXT_OFFSET 8`，有效计数、无效跳过 |
| A03 | 边界① 位点<最早位置（实测 0<3） | PASS | `Kafka 进度 0 早于最早可读位置 3（缺口 3 条无法补算），条件推进到可读起点` |
| A03 | 边界② 位点==endOffset | PASS | 等待后追加 1 条计 1 次、进度 +1 |
| A03 | 边界③ 位点>endOffset（实测 100>8） | PASS | `Kafka 进度 100 超出末尾位置 8，暂停大屏消费并等待人工核对`，位点/汇总量不变 |
| A03 | 提交失败/结果未知 | **BLOCKED** | 单实例无法确定性注入；以 `KafkaStatsConsumerEngineTest.commitFailureReReadsProgressAndRetriesSameBatch`、`.unknownCommitResultDoesNotDoubleCount`、`KafkaStatsBatchServiceTest.zeroAffectedRowsThrowsConflictAndSkipsWrites`、`.moreThanOneAffectedRowThrowsConflict` + A12 真实 CAS 覆盖 |
| A04 | 整批不可解析：诊断 | PASS | 逐条 `跳过无法处理…原因=JSON 无法解析/缺少 resultCode/无法分类的 resultCode/targetTime 时间格式无法解析/…` |
| A04 | 进度前移 | PASS | `a04→NEXT_OFFSET 8` |
| A04 | 汇总量不变 | PASS | pre/post 累计均 21/14/35（无 merge） |
| A04 | 页头最近更新时间 | 未单独取证 | 本轮未单独截图，以库侧「汇总量/行数不变、仅位点前移」佐证 |
| A12 | 结果表增量仅一次 | PASS | S0(21/14/35)→S1(27/18/45)，增量 +6S/+4E/+10 |
| A12 | 小时表同任务同小时单行 | PASS | `12-09 11` 由 6→16（+10，单行） |
| A12 | 进度与成功批次一致 | PASS | 竞争失败方 CAS `expected 1 row, got 0`→`恢复完成，按库内位置20继续`；进度 20=成功批次末 |
| A12 | 维度表仅源/目标 | PASS | 维度仅 `SOURCE_DATA_SOURCE`/`TARGET_DB` |
| A12 | 接口无 `top.tables` | PASS | `dashboard.json` 的 `top` 仅含 `sourceDatabases/targetDatabases` |
| A12 | 订阅表数来自配置 | PASS | `subscribeTableCount=9`（配置口径） |

### 3A.3 脱敏日志摘录（关键行）

启动（各用例）：

```
大屏 Kafka 消费已启动：task=LARGE_SCREEN_KAFKA_STATS topic=lsacc-r3-a01-20261209t1500 partition=0 batchSize=1000
Kafka 进度表无记录，以最早位置 7 初始化任务 LARGE_SCREEN_KAFKA_STATS
Kafka batch merged: cumulative=1, daily=1, hourly=1, dimCum=4, dimDaily=4
```

A01 异常配置（仅暂停、位点不推进）：

```
WARN 大屏 Kafka 消费未启动，原因：中心端 Server001 缺少 CONFIG_KEY='server-log-topic-name' 配置
WARN 大屏 Kafka 消费未启动，原因：中心端 Server001 的 CONFIG_KEY='server-log-topic-name' 配置为空白
WARN 大屏 Kafka 消费未启动，原因：中心端 Server001 的 CONFIG_KEY='server-log-topic-name' 配置重复 2 条
WARN 大屏 Kafka 消费未启动，原因：CDC_SERVER 登记了 2 个中心端，无法唯一确定日志 Topic
WARN 大屏 Kafka 消费未启动，原因：CDC_SERVER 未登记任何中心端
```

A03 位点边界：

```
WARN Kafka 进度 0 早于最早可读位置 3（缺口 3 条无法补算），条件推进到可读起点
WARN Kafka 进度 100 超出末尾位置 8，暂停大屏消费并等待人工核对
```

A04 整批坏消息（逐条跳过）：

```
WARN 跳过无法处理的 Kafka 日志消息 topic=lsacc-r3-a04-20261209t1500 partition=0 offset=0 原因=JSON 无法解析
WARN 跳过无法处理的 Kafka 日志消息 topic=lsacc-r3-a04-20261209t1500 partition=0 offset=1 原因=缺少 resultCode
WARN 跳过无法处理的 Kafka 日志消息 topic=lsacc-r3-a04-20261209t1500 partition=0 offset=2 原因=无法分类的 resultCode
…（offset=3/4 无法分类；offset=5 targetTime 时间格式无法解析；offset=6 targetTime 不是有效时间；offset=7 消息体不是 JSON 对象）
```

A12 同起点竞争（CAS 冲突→恢复）：

```
WARN Kafka 批次提交结果未知或失败，丢弃内存批次并重新读取库内已提交进度: com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaOffsetConflictException: Kafka offset CAS expected 1 row, got 0. task=LARGE_SCREEN_KAFKA_STATS, topic=lsacc-r3-a12-20261209t1500, partition=0, old=10, new=20
INFO Kafka 进度恢复完成，按库内位置 20 继续消费
```

### 3A.4 数据库快照摘录（前后对照）

A02（累计 pre(7/5/12)→post(13/9/22)，增量 +6S/+4E/+10）：

| 维度 | 值 | pre | post 增量 |
| --- | --- | --- | --- |
| CUMULATIVE S/E/N | — | 7/5/12 | 13/9/22 |
| DAILY | 12-08 / 12-09 | 0 / 12 | 1 / 20 |
| HOURLY | 12-08 23、12-09 00/08/09/10/11/23 | 仅 10、11 有值 | 1、1、1、1、10、6、1（合计 21=当日 daily 20+跨日 1） |
| DIM_CUMULATIVE | `__UNIDENTIFIED_SOURCE/TARGET__` | — | 各 1（双空仅计累计） |

A04（offset 前移、累计不变）：

| 项 | pre | post |
| --- | --- | --- |
| a04 `NEXT_OFFSET` | （无行） | 8 |
| CUMULATIVE S/E/N | 21/14/35 | 21/14/35（不变） |
| DAILY / HOURLY / DIM | 不变 | 不变 |

A12（S0→S1，同批仅生效一次）：

| 项 | S0 | S1 | 增量 |
| --- | --- | --- | --- |
| a12 `NEXT_OFFSET` | 10 | 20 | +10（一次） |
| CUMULATIVE S/E/N | 21/14/35 | 27/18/45 | +6/+4/+10 |
| HOURLY 12-09 11 | 6 | 16 | +10（单行） |
| `dashboard.json.dataStatus` | — | `PARTIAL` | 接口已反映真实数据 |

### 3A.5 恢复证据（`30-restore-all.sql` + 当前只读复核）

阶段一全部用例后执行 `30-restore-all.sql`（提交前自带基线核对，异常整体回滚），输出 `OK: restore committed`。**报告编写时再次只读复核（SELECT）**结果：

```
T               C
CUM             0
DAILY           0
DIMCUM          0
DIMDAILY        0
HOURLY          0
KAFKA_TASK_CFG  0
OFFSET          0
OTHER_TASK_CFG  1        -- LARGE_SCREEN_STATS ENABLED=1 BATCH_SIZE=100000（及时基线，未动）
SERVER          1
TOPIC_CFG       1
TOPIC_CFG_VAL   1        -- Server001/server-log-topic-name = cdc.sync.server.logs.v1
V5_SNAPSHOT     0
-- Server001 FG_ACTIVE=1 DATA_SOURCE_ID=a31a1a6e542747ea8bcbfb12bd43b6b9
```

恢复结果：本任务五表/位点/任务配置均回 0 行；真实基线 `server-log-topic-name=cdc.sync.server.logs.v1`、`Server001` 唯一有效；`R3*` 测试夹具（R3DUP01/R3OTH01/R3SVR2/R3V5SNP1）零残留；5200/5201 均已停止、无监听。真实 Topic 仍为 `beginning=0 / end=27,830,786`（未消费、未改动）。

### 3A.6 特别说明

- **A04 页头时间**：验收要求「最近更新时间不变」。本轮以库侧证据（累计/日/小时行数与值全部不变、仅 `NEXT_OFFSET` 前移至 8，未触发任何 `merge`）证明「最近更新时间」口径不变；页头时间未单独截图取证，故在 §3A.2 单列该子项为「未单独取证」，**未重跑**（依负责人指示保留现状）。
- **A01 日志查询**：本轮实际核对的是 `GET /api/log-query/status`（返回 200、`enabled=false`，服务可用、当前未启用）；日志查询功能正确性引用既有回归证据（`LARGE-SCREEN-ACCEPTANCE-001` 前轮 18 类 239 用例中的 LogQuery 系列），不在本轮重复执行。
- **A03 子项 BLOCKED**：`提交失败/结果未知` 在单实例 A03 中无法确定性注入，按 `ACCEPTANCE.md`/审批包规则记 `BLOCKED`，不以推断冒充实测；其恢复语义已由自动化用例与 A12 真实同起点 CAS（`enterRecovery`）覆盖。该 `BLOCKED` 子项是否满足阶段二「五项均 PASS」门槛，须负责人明确决策（见 `R3-APPROVAL/PHASE2-APPROVAL.md` §7）。

### 3A.7 R1 PART C（A07/A09/A10）引用

依据 `R1-REPORT.md` §4/§6.6 与 `evidence/r1-exec/`（`c11-fixtures.txt`、`c14-api.txt`、`c15-page.txt`、`c17-cleanup.txt`），R1 以受控隔离夹具完成 A07/A09/A10：

- 方法：新建隔离 Schema `LSACC`，`CREATE TABLE ... AS SELECT WHERE 1=0` 克隆 8 张表，写入 48 行夹具；启动独立后端（端口 8090，数据源=`LSACC`，bootstrap 空）经真实 `/api/large-screen/dashboard` + Playwright 页面取证；取证后 `DROP USER LSACC CASCADE`。
- A07：`coverageStats=(3,3,3,3,5)`、`today=100/80/20`、成功率 `80.00`（数值比较）、`cumulativeSync=1100`、`dataStatus=PARTIAL`、`todayErrorInstitutionCount=2`；`dataUpdateTime`=夹具 `UPDATE_TIME`；今日同步=日表、累计含较早日期。
- A09：`targetDbCount=5`；`todayTargetDatabases` 恰 5 行 `40/30/30/0/0`；R1T1（大写 `TARGET`）仍命中、R1T4 停用与 R1T5 未订阅仍入清单；目标维度合计=源维度合计=当日总表=`80/20/100`。
- A10：`sevenDayTrend` 7 点 `120/130/140/150/160/170/100` 以请求日结尾；`todayHourlyTrend` 24 点 hour 0..23、唯一 `isCurrent`=上海小时 `H=14`、过去/当前=夹具（无行则 0）、未来 `count` 显式 `null`。
- 清理：`DROP USER LSACC CASCADE` 后 `ALL_USERS` 无 LSACC；共享 `CDC` 8 表行数（273/97/14/0/0/0/0/0）与清理前逐表一致；8090 停、8080(7415)/5173(3904) 保留。

> A07/A09/A10 不依赖真实 Kafka；结论来自 R1，本轮不重跑。

### 3B. 阶段二真实 Topic 端到端验收与三面对账（2026-12-09）

- **授权与执行**：负责人批准 **D1 + 方案 A**。执行 `40-phase2-insert-task-config.sql` 补建 `LARGE_SCREEN_KAFKA_STATS`（`ENABLED=1`，`BATCH_SIZE=1000`）；**不执行 `41`**（不播种）；启动单一 5201 消费实例（`127.0.0.1:5201`，bootstrap `10.19.16.111:9092`），产品 `open()` 以 `beginning=0` 从最早可读位点全量回补后追平。启动标志：`大屏 Kafka 消费已启动：task=LARGE_SCREEN_KAFKA_STATS topic=cdc.sync.server.logs.v1 partition=0 batchSize=1000`。
- **追平**：`NEXT_OFFSET = end = 28,026,956`，`lag = 0`（自 16:41:56 起 Topic 静止）。
- **三面对账（同一时刻 2026-12-09 16:41:56）**：

| 项目 | Oracle | 8080 API | 大屏页面 |
| --- | --- | --- | --- |
| 今日同步量 | `DAILY 2026-12-09 TOTAL_COUNT = 9,292,859` | `todaySync = 9,292,859` | 「今日同步量 **929.3万条**」 |
| 页头更新时间 | `CUMULATIVE UPDATE_TIME = 16:41:56` | `dataUpdateTime = 2026-12-09 16:41:56` | 「最近更新时间 **2026-12-09 16:41:56**」 |
| 今日分时趋势 | HOURLY 09/10/11/13/16 = `426,602 / 3,181,138 / 5,272,631 / 216,318 / 196,170`，合计 `9,292,859` | `todayHourlyTrend` hour 9/10/11/13/16 同值，合计 `9,292,859`，唯一 `isCurrent` = hour 16 | 分时图在这 5 个小时出现柱点，当前小时高亮 |
| 累计同步量 | `CUMULATIVE TOTAL_COUNT = 28,026,956`（成功 27,956,556 / 错误 70,400） | `cumulativeSync = 28,026,956` | 「累计同步量 **2802.7万条**」 |

- 今日错误 `todayError = 0`；累计错误 `70,400` 均落在更早日期，非今日。近 7 天趋势中 12-08=`15,466,500`、12-09=`9,292,859`。
- **截图（无需脱敏，按负责人指示）**：
  - `evidence/p2-live-2026-12-09T08-41-37-832Z.png`（追平后首次页面）
  - `evidence/p2-live-2026-12-09T09-16-16-170Z.png`（停机前最终页面，页头时间 `16:41:56`）
- **结论**：页面今日同步量、今日分时趋势、页头更新时间与 Oracle、8080 API 一致；页面端到端验证通过。A03「提交失败/结果未知」子项按 D1 保持 `BLOCKED`，不改写为 `PASS`。

### 3C. 关机前交接：停止与续跑点（2026-12-09）

- **进程归属核实**：`26127` = 本轮 5201 消费实例（`--server.address=127.0.0.1 --server.port=5201`）；`7415` = 只读后端 `0.0.0.0:8080`；`3904` = 前端 `0.0.0.0:5173`。
- **优雅停止 5201**：SIGTERM `26127`，约 2s 退出；日志确认 Kafka consumer 注销、ZooKeeper 会话关闭、Hikari 关闭；`ss` 确认无 `:5201` 监听。
- **最终位点（只读，5201 退出后记录）**：
  - `CDC_STATS_KAFKA_OFFSET.NEXT_OFFSET = 28,026,956`（分区 0，`cdc.sync.server.logs.v1`）
  - Kafka 末端 `end = 28,026,956`（`beginning=0`，`count=end`）
  - 积压 `lag = 0`
  - 观测时间：`2026-12-09 17:16:43 CST`（DB `SYSDATE=17:17:42`，两机存在约 1 分钟时钟差，以库内位点与 Kafka 值为准）
- **随后停止 5173/8080**：SIGTERM `7415`、`3904`，各约 2s 退出；`ss` 确认 `5201/8080/5173` 均无监听。
- **保留（未清理）**：`CDC_STATS_TASK_CONFIG` 本任务配置（`ENABLED=1`）、五张结果表统计、`CDC_STATS_KAFKA_OFFSET` 位点、测试 Topic `lsacc-r3-*`。
- **未执行**：`43-phase2-restore.sql`（真实数据保留，待负责人另行批准后再清理）。
- **续跑方法**：重启 5201 后，因 `ENABLED=1` 且已有位点 `28,026,956`，产品从该位点继续消费、不会重复全量回补；无需再次执行 `40`。

### 3D. 停机后续跑与跨日验证（2026-12-10）

- **时间来源与真实顺序（防倒序）**：开发库 `SYSDATE` 比运行主机 OS/JVM 日志时钟快约 60 秒（实测同一时刻 `OS 12:15:34` / `DB 12:16:34`）。因此"启动前只读核对"的库内时间 `2026-12-10 12:10:55` 对应主机约 `12:09:55`，**早于** 5201 的 JVM 启动 `12:10:22` 与首批提交 `12:10:35`。本节按真实执行顺序记录，不按字面时钟先后。启动前与首批提交的对应证据：启动前库内位点 `NEXT_OFFSET=28,026,956`；消费者首条 `Seeking to offset 28026956`（JVM `12:10:34.866`）；首批 `Kafka batch merged`（JVM `12:10:35.513`）。
- **启动前只读核对**：任务配置 `LARGE_SCREEN_KAFKA_STATS` 存在，`ENABLED=1`、`BATCH_SIZE=1000`；Oracle 位点 `NEXT_OFFSET=28,026,956`，`UPDATE_TIME=2026-12-09 16:41:56`，与 §3C 停机记录一致（该任务仅 1 条位点行）；Kafka `cdc.sync.server.logs.v1` 分区 0 `beginning=0 / end=32,792,690`；位点落在可读区间内，启动前积压 = `4,765,734`。启动前 `5201/8080/5173` 均无监听，无其他大屏消费者。本轮**未执行** `40/41/43`。
- **三服务启动**：5201 单实例续跑（`127.0.0.1:5201`，PID 3316，从已有位点 `28,026,956` 继续，不重复全量回补）；8080 展示后端（`*:8080`，PID 3432，启动日志 `未配置 cdc.large-screen.kafka.bootstrap-servers，暂停大屏 Kafka 消费`，**不消费**）；5173 前端（`0.0.0.0:5173`，PID 3487）。
- **位点推进**：启动前 `28,026,956`（积压 4,765,734）→ 首批提交 `28,027,956`（+1,000，归属 `2026-12-10 10:00`）→ 追平 `NEXT_OFFSET = end = 32,792,690`（积压 0，JVM `12:12:19`）。本次增量 `32,792,690 − 28,026,956 = 4,765,734` 条。
- **三面对账（同一时刻，统计 `UPDATE_TIME = 2026-12-10 12:13:08`）**：

| 项目 | Oracle | 8080 API | 大屏页面 |
| --- | --- | --- | --- |
| 12-10 今日同步量 | `DAILY 2026-12-10 TOTAL_COUNT = 4,765,734`（成功 4,765,734 / 错误 0） | `todaySync = 4,765,734`，成功率 `100.0` | 「今日同步量 **476.6万条**」 |
| 页头更新时间 | `CUMULATIVE UPDATE_TIME = 2026-12-10 12:13:08` | `dataUpdateTime = 2026-12-10 12:13:08` | 「最近更新时间 **2026-12-10 12:13:08**」 |
| 今日分时趋势 | HOURLY `12-10 10:00 = 4,765,734`，其余小时无新值 | `todayHourlyTrend` hour 10 = 4,765,734，唯一 `isCurrent` = hour 12 | 分时图 10 时单柱 ≈476万 |
| 近 7 天趋势 | DAILY：12-08 = 15,466,500、12-09 = 9,292,859、12-10 = 4,765,734 | `sevenDayTrend` 12-04…12-10 一致 | 折线图 12-04→12-10，含 12-09、12-10 |
| 累计同步量 | `CUMULATIVE = 32,722,290 / 70,400 / 32,792,690` | `cumulativeSync = 32,792,690` | 「累计同步量 **3279.3万条**」 |

- **跨日确认**：12-09 仍作为历史日期展示，数值不变（`DAILY 2026-12-09 = 9,292,859`，`UPDATE_TIME` 仍为 `12-09 16:41:56`）；12-09 各小时桶（09/10/11/13/16）保持不变；12-10 作为新日期出现。
- **累计增量 vs 有效日志口径**：消费区间 `[28,026,956, 32,792,690)` = `4,765,734` 条；无法解析/无法分类而跳过的消息 = **0**（日志无 `跳过无法处理的 Kafka 日志消息`）。有效计入：成功 `4,765,734` / 错误 `0`；累计成功 `27,956,556 → 32,722,290`（+4,765,734），错误数保持 `70,400`，总数 +4,765,734，与 `DAILY 2026-12-10` 完全一致，无重复计数。
- **统计日期归属**：本次增量日志全部归入 `2026-12-10 10:00` 小时（统计日期 `2026-12-10`）。追平后首条新消息（offset 28,026,956）即落入 12-10 10:00，说明 12-09 17:16 之后到 12-10 之间无 12-09 的新增日志批次，故今日量非零且集中在 10 时，与跨日预期一致。
- **截图（无需脱敏）**：
  - `evidence/r4-resume-2026-12-10T04-13-13-835Z.png`（整页 1920×1080）
  - `evidence/r4-panel-7day.png`（近 7 天趋势：12-04…12-10，含 12-09）
  - `evidence/r4-panel-hourly.png`（今日分时：10 时单柱 ≈476万）
- **A03 子项**：仍为 `BLOCKED`，本轮未改变。
- **服务状态**：三服务保持运行供负责人目测（5201 PID 3316 / 8080 PID 3432 / 5173 PID 3487）；服务器关机由负责人手动执行；`43` 未执行，真实数据、位点、任务配置保留。

## 4. 解锁路径记录（A01～A12 已全部结项）

案例级 A01～A12 已全部 `PASS`：A05/A06/A08/A11 首轮 UI；A07/A09/A10 为 R1 PART C（§3A.7）；A01/A02/A03/A04/A12 为 R3 阶段一（§3A）；仅 A03「提交失败/结果未知」子项 `BLOCKED`。以下为历史解锁说明，保留以便追溯：

> **R3 阶段一更新（2026-12-09）**：A01、A02、A03、A04、A12 已在**开发库 + 受控 Kafka 测试 Topic（`lsacc-r3-*`）**上执行并 `PASS`（A03 子项「提交失败/结果未知」`BLOCKED`，见 §3A）；A07/A09/A10 已由 R1 PART C 覆盖（§3A.7）。真实 Topic `cdc.sync.server.logs.v1` 的端到端展示另见阶段二审批（`R3-APPROVAL/PHASE2-APPROVAL.md`）。

### 4.1 必须使用隔离 Kafka（历史说明：R3 阶段一已覆盖 A01/A02/A03/A04/A12）

- **A01（实时样例部分）**：唯一中心端、有效单分区 Topic、目标分区最早位置 > 0；启动正常样例与登记 0/多条、配置缺失/空白/重复样例，验证仅消费指定分区、从最早位置开始、异常仅暂停且进度不推进。需 Kafka broker 提供真实 `beginning/last` 位点与消息。
- **A02**：同批含北京时间 08:59/09:00、跨午夜、仅 `insertTime`、双空消息，经真实消费后比对累计/每日/小时增量。
- **A03**：三种位点边界（`NEXT_OFFSET`=80<起点、200==endOffset、205>endOffset）及提交前后重启；需真实 Kafka 位点。
- **A04**：整批不可解析消息经真实消费，观察诊断、进度前移、汇总量不变。
- **A12**：同一批次模拟重复提交，验证 5 张结果表增量仅一次、小时表同任务同小时单行、进度与成功批次一致；需真实消费—提交事务路径。

### 4.2 仅需隔离 Oracle 测试数据（历史：A07/A09/A10 已由 R1 PART C 覆盖）

- **A07**：在隔离 Oracle 结果表（累计/日/小时/维度）写入跨日成功/错误测试数据并配置接入机构、探针、订阅表清单，对照「四项规模=配置口径、今日同步量=日表、累计含较早日期」。查询映射可直接由结果表种子数据验证。
- **A09**：在隔离 Oracle 配置与结果表准备**5 个目标库**（类别含 `TARGET`、`target`；其中 2 个当天无数据；含停用与未订阅项），请求接口对照配置清单核对目标库数量=5、列表 5 行、零同步 2 行三项均为 0。**不需要 Kafka**，仅需受控配置/结果种子数据。
- **A10**：在隔离 Oracle `CDC_STATS_DAILY_OVERVIEW`/`CDC_STATS_HOURLY_OVERVIEW` 写入近七日与当日已过小时数据，逐点对照右栏两张趋势图（未来小时留空、当前小时高亮）。**不需要 Kafka**，仅需结果表种子数据。

> 备注：A10 的 UI 子项（7 日期含今日、24 点、当前高亮、未来留空）已通过隔离响应验证并保留，仅「日表/小时表逐点对照」因共享库结果表为空而阻断。A06/A08 的「日志→计数派生」「真实 40 家数据」分别由 A02/A03/A12 覆盖，不影响其 UI 层 PASS。

- `LARGE_SCREEN_KAFKA_STATS` 任务配置补写由阶段二审批（`R3-APPROVAL/40-*`，待负责人批准）处理；唯一 `SERVER_ID` 与 Topic 绑定已是真实基线（`Server001 → cdc.sync.server.logs.v1`），无需改动。

## 5. 变更清单

- 新增 `docs/features/large-screen/reports/LARGE-SCREEN-ACCEPTANCE-001/REPORT.md`（本文件）。
- 新增 `docs/features/large-screen/reports/LARGE-SCREEN-ACCEPTANCE-001/evidence/`：
  - `A05-01-menu-sidebar-1920x1080.png`、`A05-02-newtab-real-empty-1920x1080.png`、`A05-03-title-writetime-1920x1080.png`
  - `A06-successrate-80-1920x1080.png`
  - `A08-40-sources-scroll-1920x1080.png`、`A08-cycle-01-top-1920x1080.png`、`A08-cycle-02-bottom-1920x1080.png`、`A08-cycle-03-wrap-1920x1080.png`
  - `A10-trends-1920x1080.png`
  - `A11-01-empty-ring-real-1920x1080.png`、`A11-02-first-fail-1920x1080.png`、`A11-03-refresh-fail-stale-1920x1080.png`、`A11-04-recovered-1920x1080.png`
  - `acceptance-checks.json`（机读断言）、`a08-cycle-checks.json`（A08 完整滚动周期采样与停留/回卷）、`real-api-empty-snapshot.json`（真实只读 API 脱敏快照）、`a01-devdb-verification.txt`（只读库核验输出）
  - `p2-live-2026-12-09T08-41-37-832Z.png`、`p2-live-2026-12-09T09-16-16-170Z.png`（阶段二真实 Topic 页面，追平后与停机前最终截图，按负责人指示未脱敏）
  - `r4-resume-2026-12-10T04-13-13-835Z.png`、`r4-panel-7day.png`、`r4-panel-hourly.png`（2026-12-10 停机后续跑与跨日验证：整页、近 7 天趋势、今日分时，按负责人指示未脱敏）
- 回写 `docs/features/large-screen/README.md` 第 5 步与本任务行的真实进度；R3 任务行登记「停机后续跑与跨日验证通过（2026-12-10）」。
- 新增 `docs/features/large-screen/reports/LARGE-SCREEN-ACCEPTANCE-001/R3-APPROVAL/`：
  - 阶段一审批与脚本：`00-snapshot.sql`、`05-verify-topic-config.sql`、`10-insert-task-config.sql`、`20-set-topic-{a01,a01b,a02,a03,a04,a12}.sql`、`21-a01-config-variants.sql`、`30-restore-all.sql`、`31-a03-offset-fixtures.sql`、`README.md`（阶段一审批包）。
  - 阶段二审批与脚本：`40-phase2-insert-task-config.sql`（已执行）、`41-phase2-seed-offset.sql`（方案 A 未执行）、`42-phase2-observe.sql`（只读观测，已执行）、`43-phase2-restore.sql`（未执行，数据保留）、`PHASE2-APPROVAL.md`（D1 + 方案 A）。
- 本报告补充 §3A（阶段一逐项结果、脱敏日志与库快照摘录、恢复证据）、§3B（阶段二真实 Topic 三面对账与页面证据）、§3C（关机前交接与续跑点）、§3D（2026-12-10 停机后续跑与跨日验证，含时间来源说明），并更新 §3 矩阵/统计、§4 解锁说明、§6/§7/§8。
- 未改动代码、测试、现行专项基线或第 6 步状态。真实只读 API 截图已对开发库数据源**显示名做了模糊脱敏**；未包含凭据、原始业务样本或敏感日志。

## 6. 人工确认与待办

- **待负责人目测确认**：A05、A06、A08、A11 的页面表现与阶段二真实页面证据（截图 + §3B 三面对账）需负责人实际确认后方可视为验收通过；2026-12-10 续跑/跨日页面证据（§3D）亦需目测确认；A10 的 UI 子项与 R1 日/小时表对照均 `PASS`，建议一并目测。
- **阶段一已完成（2026-12-09）**：A01、A02、A03、A04、A12 已在开发库 + 受控 Kafka 测试 Topic 上执行并 `PASS`（A03「提交失败/结果未知」子项 `BLOCKED`，见 §3A）；现场已恢复基线。
- **A07/A09/A10**：已由 R1 PART C 隔离夹具覆盖（§3A.7，已清理），无需复验。
- **阶段二已完成（2026-12-09）**：按 **D1 + 方案 A** 执行 `40` 并启动 5201 真实消费，从最早位点全量回补至 `NEXT_OFFSET = end = 28,026,956`（lag 0），页面与 Oracle/API 三面对账一致（§3B）；随后优雅停止 5201/8080/5173（§3C）。真实数据、位点与任务配置保留，`43` 未执行。
- **续跑与跨日验证已完成（2026-12-10）**：重启 5201 自 `28,026,956` 续跑并追平至 `32,792,690`（积压 0）；12-10 今日量 4,765,734 与 Oracle/API/页面一致，12-09 保留历史展示（§3D）。三服务保持运行，待负责人目测；`43` 未执行，真实数据保留。
- **服务器关机**：由负责人手动执行；本任务只负责停止上述三个进程并核对端口。
- 产品缺陷：本任务执行范围内未发现产品缺陷。停在第 5 步，等待复审与负责人目测；产品修订另行立项。

## 7. 验收服务、URL 与运行状态

**当前（2026-12-10 续跑，运行中）**：

| 服务 | PID | 监听 | 日志 |
| --- | --- | --- | --- |
| 大屏真实消费（5201，本轮启动） | 3316 | `127.0.0.1:5201` | `/tmp/ls-r3-p2-resume.log` |
| 后端（展示，不消费） | 3432 | `*:8080` | `/tmp/ls-r4-8080.log` |
| 前端 dev server | 3487 | `0.0.0.0:5173` | `/tmp/ls-r4-5173.log` |

- 验收入口（运行中）：`http://192.168.174.70:5173/large-screen`
- 真实 API：`http://192.168.174.70:8080/api/large-screen/dashboard`
- 运行期核验：页面与 API 均返回 HTTP 200，三面对账一致（§3D）。
- 8080 运行日志含 `未配置 cdc.large-screen.kafka.bootstrap-servers，暂停大屏 Kafka 消费`，确认展示后端不消费。
- 停止命令（负责人执行或另行授权）：`kill 3316 3432 3487`。服务器关机由负责人手动执行。

**2026-12-09 阶段二（已停止，历史记录）**：`26127`（5201）/`7415`（8080）/`3904`（5173）均以 SIGTERM 优雅停止，`ss` 确认 `5201/8080/5173` 无监听（详见 §3C）。

## 8. 发布文件清单（本轮获授权提交并推送到 `origin/develop`）

- `docs/features/large-screen/reports/LARGE-SCREEN-ACCEPTANCE-001/REPORT.md`
- `docs/features/large-screen/reports/LARGE-SCREEN-ACCEPTANCE-001/evidence/`（15 张截图：A05×3、A06×1、A08×4、A10×1、A11×4、阶段二×2；+ `acceptance-checks.json`、`a08-cycle-checks.json`、`real-api-empty-snapshot.json`、`a01-devdb-verification.txt`、`r1/`、`r1-exec/`）
- `docs/features/large-screen/reports/LARGE-SCREEN-ACCEPTANCE-001/R1-REPORT.md`、`R1-APPROVAL-PLAN.sql`、`R2-APPROVAL/`、`R3-APPROVAL/`（阶段一审批与脚本；阶段二 `40/41/42/43` 与 `PHASE2-APPROVAL.md`）
- `docs/features/large-screen/README.md`（第 5 步与本任务行回写）

不包含：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`、`?? evidence/`（仓库根，与本任务无关）、原始运行日志与凭据（保持原样，不提交）。

> 2026-12-10 续跑/跨日验收新增的 §3D、三张 `r4-*` 截图与 README R3 行登记随本次提交一并推送 `origin/develop`（授权范围仅此 5 个文件）。
