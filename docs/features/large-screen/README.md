# 数据同步统计大屏

[项目基线入口](../../baseline/README.md) → [功能总索引](../README.md) → 数据同步统计大屏

## 独立测试隔离修复（2026-12-29）

|步骤|任务|目的|状态与下一步|
|---|---|---|---|
|缺陷复现与修复|[LARGE-SCREEN-A03-TEST-ISOLATION-001](prompts/LARGE-SCREEN-A03-TEST-ISOLATION-001.md)|在独立基线复核普通 Spring 测试加载 A03 配置导致的 Bean 冲突，验证最小隔离修复并保护 CDC 在途工作副本|**已执行并保留工作副本（最高 IMPLEMENTED_PENDING_REVIEW）**。基准 [96af665](https://github.com/acmilan1982/cdc-config-platform/commit/96af665ed6abcf12c2a5b0314dc35c5a45555589)。复现：独立纯基线副本普通测试扫描触发 `kafkaStatsResultWriter` 定义冲突，五类 38 项错误，全量 `mvn clean test` 1177 项中 38 项错误（全部同一冲突）；基线加离线探针复现同一冲突。修复：仅将 `A03ItSpringConfig` 由 `@Configuration` 改为 `@TestConfiguration`，并新增离线定义级回归 `A03ItSpringConfigIsolationTest`（普通 Boot 扫描排除 A03 配置、生产 writer 定义唯一、显式注册路径仍解析配置、writer、事务服务定义及代理语义，2 项通过）。验证：修复副本与主工作副本隔离回归均通过；主工作副本 CDC 六个专项测试类 94 项通过，CDC 38 项工作副本文件哈希未变。负责人补充授权后，在独立修复副本与主工作副本串行执行 `mvn clean test`、`mvn clean package`：修复副本 1179 项（5 失败、2 错误、0 跳过），主工作副本 1196 项（5 失败、2 错误、0 跳过）；原五类 38 项 Bean 冲突错误全部消除，五类中三类通过；剩余失败均位于 `OracleDateMappingTest`（1 失败）和 `JobFailureServiceTest`（4 失败、2 错误），两现场结果一致，与 A03 修复及 CDC 改造无关，根因为开发库实时数据与测试硬编码期望不一致；两现场 `mvn clean package` 均在测试阶段因同一批失败失败。未暂存、未提交、未推送。|

## 当前阶段与验收边界（2026-12-24）

- **阶段与最终决定。** 2026-12-24 项目负责人接受大屏 Kafka 统计写入优化及展示优化当前实现，批准本次功能调整验收收口；本次功能调整实现状态记为 `IMPLEMENTED_ACCEPTED`。任务 `LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001` 已完成证据复核、基线修订与发布，记录见[验收收尾报告](reports/LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001/REPORT.md)与 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)。实现接受不等同于单项正式验收全部执行，也不代表已完成生产部署。
- **实现事实。** Kafka 跨批聚合与按时间写入已实现并合入；开发库统一迁移已完成，配置八列为单行任务 `LARGE_SCREEN_KAFKA_STATS`，最终配置为 `ENABLED=1`、`BATCH_SIZE=1000`、`FLUSH_INTERVAL_SECONDS=60`；沿用 Dashboard 接口与页面，未新增配置入口。B 版界面与展示优化已实现，展示实现状态为 `IMPLEMENTED_ACCEPTED`。
- **验收分类（24 项，互斥）。** 正式验收执行状态 `PASS` 3 项：A50、A58、A59。A03、A48、A49、A51、A52、A53、A54、A55、A56、A57、A60、A61、A63 共 13 项保持真实执行状态 `NOT_RUN`，负责人接受已有验证证据及剩余覆盖缺口，不再安排专项补测。A65～A70 共 6 项正式执行状态保持 `NOT_RUN`，负责人接受现有展示实现、自动化测试、浏览器验证及此前人工目测成果，不再安排补测。A62 仅取消真实 Oracle 并发竞争专项实测，保留已有模拟 CAS 冲突、重复提交保护及恢复测试证据，正式状态保持 `NOT_RUN`，不将整个 A62 描述为取消。A64 正式取消新旧版本性能对照，保留原编号及取消原因，正式状态保持 `NOT_RUN`，不计入 `PASS`。A03 历史子项 `BLOCKED` 保留为历史事实，不再作为当前必须执行的待办。缺少证据 0 项。
- **配置与只读现场观察。** 最终配置为 `ENABLED=1`、`BATCH_SIZE=1000`、`FLUSH_INTERVAL_SECONDS=60`。最近一次只读现场观察：Oracle `NEXT_OFFSET=207455460 → 207653903`；Kafka 采样 `end=207653903`；采样后位点与末端一致，积压距离 0；该观察仅代表该采样时点，不推断后续实时状态。
- **健康检查。** 使用 `/api/health` 核对后端健康状态并验证响应内容（JSON 返回 `status=UP` 等），不能仅依据 HTTP 200；`/actuator/health` 返回 SPA 页面，不能作为健康检查证据。
- **临时测试资源清理已完成。** 2026-12-24 经负责人分别授权，按[清理任务](prompts/LARGE-SCREEN-KAFKA-FLUSH-CLEANUP-001.md)依次执行 O3、K3，各一次。O3 删除开发环境隔离用户 `LSA03TR01` 的六张测试表及该用户，复核用户和对象均无残留。K3 按原 Topic ID 删除 `cdc.a03tr01.t01`～`t08` 八个专用 Topic 及其中 55 条合成消息，复核八个 Topic 均不存在，其余 18 个 Topic 清单不变。
- **保留项。** 清理后复核 CDC 七张正式表和四份迁移备份对象均存在且状态为 `VALID`，正式业务日志 Topic 仍存在。保留 K1 原始归属记录及其归档、清理前快照和历史受限证据。清理脚本段 D 未执行。本次清理不改变功能验收结论。
- **历史说明。** 下文各任务表保留当时回传与审批时点的记录；其中“待执行”“待回传”“正式判定待复核”等属于当时状态，当前状态以本节及 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)为准。文末早期建档章节中已被取代的旧统计链路与页面适配说明仅作追溯，现行实现见 Kafka 专项、B 版与展示优化章节。

## 大屏展示优化（2026-12-22）

**实现已接受（`IMPLEMENTED_ACCEPTED`）。** [初版](prompts/LARGE-SCREEN-DISPLAY-OPTIMIZATION-001.md) 与 [R1](prompts/LARGE-SCREEN-DISPLAY-OPTIMIZATION-001-R1.md) 合并于 `9432f74`，负责人已在开发环境目测并接受展示效果。[R2](prompts/LARGE-SCREEN-DISPLAY-OPTIMIZATION-001-R2.md) 修正分时峰值边界避让，最终代码 `7633bf82f99c9891313663461214364786a1a642` 已通过远程源码复审。此结论限前端展示，不代表生产发布。

- [R47～R51](REQUIREMENTS.md#display-optimization) 涵盖中央动态单位及居中、左侧两张机构卡、双图峰值和精确悬停、七日曲线及目标库整数错误量。详见[实现入口](DESIGN.md#display-design)与[现行界面](UI.md#display-ui)。沿用 `/large-screen`、`GET /api/large-screen/dashboard`、原刷新机制及数据源，未改变接口、表结构或统计事务。
- [A65～A70 证据与状态](ACCEPTANCE.md#display-checks) 已回写。R1 定向测试 130 项、浏览器检查 76 项及 R2 定向测试 40 项均通过。2026-12-24 负责人最终验收决定：接受现有展示实现、自动化测试、浏览器验证及此前人工目测成果，不再安排补测；正式执行状态保持 `NOT_RUN`，不记为 `PASS`，不重复累计各轮用例。既有最小布局高度 900px 限制保留。
- Kafka 专项步骤 5 测试适配 R3 已通过源码复审，环境预检及 K1 回传复审通过。首轮真实 IT 因测试驱动误报超时停止，超时修正 R1 已通过复审。第二轮在 T01 提交后的 SID 断言处失败，R3 已修正并通过源码复审。第三轮 T01 通过，T02 在异常类型断言处停止。R5 已通过源码复审。第四轮 T01～T07 通过，T08B 在新引擎提交时触发旧回调。R7 已通过源码复审。R8 单独补测 T08 通过。事务测试证据已整理。开发环境合并验证已回传。开发后端两次异常终止恢复的回传复审通过。步骤 7 [正式验收及基线收尾](prompts/LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001.md) 已于 2026-12-24 完成验收收口：[报告](reports/LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001/REPORT.md)与 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)记录 24 项证据索引与最终决定。正式状态：A50、A58、A59 为 `PASS`；其余 21 项保持 `NOT_RUN`（A03、A48、A49、A51～A57、A60、A61、A63 及 A65～A70 由负责人接受现有证据/实现及覆盖缺口、不再补测；A62 仅取消真实并发专项实测；A64 取消性能对照）；A03 历史子项 `BLOCKED` 保留为历史事实，不沿用历史写入授权。

## Kafka 跨批聚合与按时间写入（2026-12-21 修订）

负责人已批准[需求 R40～R46](REQUIREMENTS.md#flush-requirements)、[验收 A48～A64](ACCEPTANCE.md#flush-acceptance)、[技术设计](DESIGN.md#timed-flush-design)及[数据库设计](DATABASE.md#timed-flush-database)。12 月 18 日原需求批准记录见 `05009fc`，设计审阅版本为 `b7a81c5277c70a130adc5cf0bf4fb555d0ff622e`。开发库已完成跨批聚合、按时间提交改造及单实例联调；2026-12-24 最终验收：A50、A58、A59 正式 `PASS`，其余 14 项专项保持 `NOT_RUN` 并记录负责人接受决定或批准取消范围（见上节与 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)）。沿用 Dashboard 接口及页面，不新增配置入口。

**2026-12-21 已批准修订。** 退役 Oracle 日志扫描统计，清理其专属代码、对象和历史行。两个参数使用可空 `NUMBER(9,0)`，Java 用 Integer 接收并在启动时兜底。批量范围 100～10000，写入间隔 10～3600 秒。保留 Kafka 配置、统计结果和位点。

**旧 A/B 方案已被统一迁移取代。** 下方初版、R1、R2 及开发、生产四份脚本仅供追溯，禁止据此执行。原脚本要求保留旧任务行和旧约束，与新目标冲突。此次批准仅涉及五份文档，未授权数据库变更、程序实施或服务切换。

### 实施计划

| 步骤 | 工作与完成条件 | 状态 |
|---|---|---|
| 1 | 开发库原结构、配置及依赖只读核查。 | 已复审，新增范围转步骤 2 补核 |
| 2 | 开发库核查已复审。采用下方 Oracle 19c 简版脚本，执行时先备份。 | 简版已入库，步骤 4 已执行 |
| 3 | 清理旧链路残余代码，改造映射、启动校验、告警、跨批聚合、计时与恢复。隔离编译、测试及远程复审。 | R1 已发布，远程源码复审通过 |
| 4 | 停旧实例，按 01 → 02 → 03 完成开发迁移并核对八列、Kafka 五表和位点。单实例启动验证续读与 SQL。 | 已完成，见[真实消费联调报告](reports/LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md) |
| 5 | 适配 A03 测试与 O2-A 五项修正，完成离线验证和复审。后续真实操作按包另批。 | 测试适配 R3 已发布并通过源码复审，O2-A 离线阶段完成 |
| 6 | 按批准范围执行 A48～A64 和关联回归，留存故障恢复及性能对照证据。隔离资源清理另批，负责人批准后收口。 | R6 的 T01～T07 与 R8 的 T08 分轮通过；R1 合并验证与 A60 开发强杀完成；证据与验收缺口已整理，见[收尾报告](reports/LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001/REPORT.md)。2026-12-24 负责人已批准本次功能调整验收收口；临时测试资源清理列为独立后续运维事项，另批安排。 |

### 已下发任务

| 步骤 | 任务 | 目的 | 状态 |
|---|---|---|---|
| 1 | [LARGE-SCREEN-KAFKA-FLUSH-DB-PRECHECK-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-PRECHECK-001.md) | 新会话恢复现场，只读核查 CDC_STATS_TASK_CONFIG 及依赖。 | 2026-12-18 已完成只读核查，复审同意准备扩展材料。 |
| 2 | [LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001.md) | 离线准备间隔列、批量约束及配套备份、复核与恢复材料。 | [初版审批材料](reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/APPROVAL.md) 已发布（a47fc77），远程复审 CHANGES_REQUIRED，转 R1。 |
| 2 | [LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R1](prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R1.md) | 离线修订四份脚本及审批、备份恢复说明，复核执行顺序、约束和失败处理。 | 已发布（0a0f7ca），远程复审 CHANGES_REQUIRED，转 R2。 |
| 2 | [LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R2](prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R2.md) | 离线修正备份列长度、输出顺序、非空校验和包 B 额外约束识别。 | 已发布（15d2004），四项离线修订复审通过。Oracle 实测待下项执行。 |
| 2 | [LARGE-SCREEN-KAFKA-FLUSH-DB-BACKUP-VERIFY-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-BACKUP-VERIFY-001.md) | 新会话验证开发库配置备份、离线解码和逐字段一致性，记录六表快照并补核物化视图。 | 2026-12-18 已回传并复审通过，未执行恢复演练或数据库变更。 |
| 2 | [LARGE-SCREEN-KAFKA-FLUSH-LEGACY-AUDIT-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-LEGACY-AUDIT-001.md) | 只读补核旧代码、专用水位表、五表旧任务行数、依赖及备份缺口。 | 2026-12-21 已回传，核查通过，复审修正见下。 |
| 2 | [LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001.md) | 离线编制开发及生产统一迁移、验证、备份恢复材料。 | [初版报告](reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/REPORT.md) 已发布（`0715071`），远程静态复审 `CHANGES_REQUIRED`，禁止执行初版。 |
| 2 | [LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1](prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1.md) | 大幅精简三份 SQL，修正删除后校验、空确认、归属、变量及验证问题，更新恢复方案与报告。 | 已发布 `82b9d87`，复审 CHANGES_REQUIRED，停止使用。 |
| 3 | [LARGE-SCREEN-KAFKA-FLUSH-JAVA-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-JAVA-001.md) | 后端跨批聚合、按时间提交、配置兜底和故障恢复，隔离测试。 | 已发布 `5576280`，Agent 回传 132 项定向测试通过，远程复审 CHANGES_REQUIRED，转 R1。 |
| 3 | [LARGE-SCREEN-KAFKA-FLUSH-JAVA-001-R1](prompts/LARGE-SCREEN-KAFKA-FLUSH-JAVA-001-R1.md) | 提交失败后重放退避，恢复及越界时区分 Kafka 终止类异常与临时故障。 | 已发布 `2fe1706`，Agent 回传 142 项定向测试通过，远程源码复审通过。 |
| 4 | [LARGE-SCREEN-KAFKA-FLUSH-DEV-MIGRATION-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-DEV-MIGRATION-001.md) | 停旧后端，执行 dev19 三份 SQL，核对配置、备份、五表及位点。 | 2026-12-21 Agent 回传核验通过，配置八列、批量 1000、间隔 60 秒，四份备份保留，五表和位点逐值零差异，迁移后位点 119369278，后端当时未运行。 |
| 4 | [LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001.md) | 新版开发后端单实例续读，观察定时写入、积压及资源占用。 | 2026-12-21 [运行观察复审通过](reports/LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md)，9 次提交后追平，观察结束时后端保持运行。 |
| 5 | [LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001.md) | 适配跨批定时提交，修正 O2-A 五项问题，按 A03、A48～A70 复用证据并列出缺口。 | 2026-12-22 已发布 `96228ab`，[证据清单](reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)。初版回传 86 项离线单测通过，远程复审要求 R1 修正。 |
| 5 · R1 | [LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R1](prompts/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R1.md) | 消除固定 poll 条数假设，验证多批异常恢复，统一本轮 Topic 归属与按 ID 删除保护。 | 已发布 `a50a135`，回传 92 项离线单测通过。远程复审发现 T01 累计断言、空轮与短批、创建凭证问题，转 R2。 |
| 5 · R2 | [LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R2](prompts/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R2.md) | 修正 T01 累计断言、T01/T05/T06/T08B 读取时序和 Topic 创建 ID 核验，补充离线回归。 | 已发布 `0f3fc1d`，回传 26 项定向单测通过。远程复审遗留两项，转测试适配 R3。 |
| 5 · R3 | [LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R3](prompts/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001-R3.md) | 修正 T01 末条连续空轮及 Topic 逐个确权失败即停，补充离线回归。 | 2026-12-23 已发布 `2ffec66`，30 项定向单测通过，远程源码复审通过。见[证据清单](reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)。 |
| 6 · 预检及 K1 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-PRECHECK-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-PRECHECK-001.md) | 复核历史证据及 Oracle 隔离环境，只读检查 Kafka，K1 逐个创建并核验 8 个专用空 Topic。 | 2026-12-23 回传复审通过。历史 O1-C 复核及本轮只读检查通过，隔离六表为空，8 个 Topic 创建及归属核验通过。未投递消息，不重复创建。 |
| 6 · O2-B 与 K2 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001.md) | 在既有隔离资源上执行 T01～T08，验证定时提交、回滚、提交结果未知及恢复。 | 2026-12-23 `0fbb851` 首轮 FAILED。T01 首轮耗时约 184 ms，被误判超过 10000 ms。已发送 5 条，预置位点 0，五张汇总表均为空。现场保留，首轮授权结束。 |
| 6 · IT 修正 R1 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R1](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R1.md) | 统一测试驱动两处超时比较的时间单位，补充边界与诊断回归。 | 已发布 `306f37d`，20 项离线单测通过，源码复审通过。见[修正证据](reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)。 |
| 6 · 真实 IT R2 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R2](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R2.md) | 保留首轮 5 条消息，复用 K1 资源，核准现场后仅复跑一次 T01～T08。 | 2026-12-23 `75c00d7` 回传 FAILED。T01 新发 5 条，已提交到位点 10，汇总 13 行。基线与最终快照 SID 相同触发断言，尾批空闲检查未执行，T02～T08 跳过。现场保留，第二轮授权结束。 |
| 6 · 真实 IT 修正 R3 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R3](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R3.md) | 修正跨时段 SID 断言，保留同事务连接和独立只读快照校验，补充离线回归。 | 2026-12-23 已发布 `bcf29d9`，36 项离线测试通过，源码复审通过。 |
| 6 · 真实 IT R4 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R4](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R4.md) | 从第二轮 T01 位点 10、汇总 13 行的现场出发，保留既有消息，在隔离环境执行一次 T01～T08。 | 2026-12-23 `2ecf750` 回传 FAILED。T01 通过，T02 顶层异常类型断言失败，内部原因链待核，T03～T08 跳过。新增 8 条，累计 18 条。T01 位点 15、汇总 13 行，T02 位点 0、汇总 0 行。现场保留，第三轮授权结束。 |
| 6 · 真实 IT 修正 R5 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R5](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R5.md) | 核查 R4 脱敏证据，修正三处异常包装断言，补充离线回归。 | 2026-12-23 已发布 `b42b6bf`，44 项离线测试通过，源码复审通过。R4 内部异常链仍未证实。 |
| 6 · 真实 IT R6 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R6](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R6.md) | 保留历史 18 条消息，从 T01、T02 的 Oracle 位点 15、0 及 Kafka 末端 15、3 开始，按回执预置夹具并执行一次 T01～T08。 | 2026-12-23 `7b5e4bf` 回传 FAILED。T01～T07 通过，T08A 子场景通过，T08B-e1 回滚成功，e2 提交触发旧回调，T08 失败。累计 49 条消息、9 行位点、51 行汇总，第四轮授权结束。 |
| 6 · 真实 IT 修正 R7 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R7](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R7.md) | T08B 切换引擎前解除故障回调，补充离线验证并核查 R6 脱敏证据。 | 2026-12-23 已发布 `f1e412e`，40 项离线测试通过，源码复审通过。 |
| 6 · T08 专项补测 R8 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R8](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R8.md) | 保留 R6 的 T01～T07 结果，单独执行 T08A、T08B 串行恢复测试并比对其他任务快照。 | 2026-12-23 `bd998bb` 回传 T08 单方法 1/1 通过。新增 6 条、累计 55 条，T08A/B 位点 9/12，合计 9 行位点、58 行汇总。T01～T07 六表差异 0。授权结束，现场保留。 |
| 6 · 事务测试证据整理 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001.md) | 核对 R6、R8 脱敏证据，整理综合报告和 A03、A48～A70 证据清单。 | 已发布 `b6e123e`，见[综合报告](reports/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001/REPORT.md)和[证据清单](reports/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001/EVIDENCE.md)。R6、R8 分轮取证，未改变正式验收状态。 |
| 6 · 真实验证准备 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001.md) | A49/A50 配置生效、A60 隔离进程异常终止恢复、A63 页面刷新。 | 2026-12-24 [准备材料](reports/LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001/APPROVAL.md) 已发布 `1910351`。只读预检完成，原执行计划不直接采用。K1 ID 来自历史记录，未实时重取。 |
| 6 · 开发环境合并验证 | [LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001-R1](prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001-R1.md) | A49 代表性边界、A50 参数与重启、A63 页面刷新。直接使用开发 CDC 一行配置及业务积压，最终恢复配置，保留正常统计进度。 | 2026-12-24 `b8479d0` 执行回传已复审。99/3601 生效 100/3600，禁用时无消费。旧、新实例首提交分别约 60.083s、120.101s，位点 169546828→177434483→186537238。配置八列恢复，五表、API、页面终态一致。隐藏暂停、恢复与失败保留已观察。A49 非全矩阵、A63 连续可见周期及跨提交证据缺口已记录；2026-12-24 最终验收 A50 正式 `PASS`，A49、A63 保持 `NOT_RUN` 并由负责人接受现有证据及缺口、不再补测。 |
| 6 · 开发后端强杀恢复 | [LARGE-SCREEN-KAFKA-FLUSH-A60-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-A60-001.md) | 复用现有后端、开发 CDC 与日志 Topic，观察多批未提交和提交后两次真实异常退出及重启。 | 2026-12-24 `048c907` 回传复审通过。两次重启分别从 202755488、203500422 恢复，终止前后对应六表快照差异均为 0。已完成两次开发环境真实 SIGKILL 验证；开发实例自然流量，未做独立逐消息核算，与原隔离方案及独立逐消息账本差异保留；2026-12-24 最终验收 A60 保持 `NOT_RUN`，负责人接受现有证据及缺口、不再补测。 |
| 7 · 专项验收收尾 | [LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001](prompts/LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001.md) | 复核 A03、A48～A70 共 24 项，记录服务与积压快照，按需更新功能基线及一份报告。 | 2026-12-24 完成验收收口：[报告](reports/LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001/REPORT.md)、ACCEPTANCE 收尾记录及功能文档最终状态说明已发布。A50、A58、A59 正式 `PASS`；其余 21 项保持 `NOT_RUN` 并记录负责人接受决定或批准取消范围。未重复测试、写入或清理。 |

2026-12-24 负责人已确认不再安排离线测试，其他项目复用已有证据并接受缺口。A62 仅取消真实 Oracle 并发竞争专项实测，保留模拟 CAS 冲突、重复提交保护及恢复测试证据，不将整个 A62 描述为取消。A64 正式取消新旧版本性能对照，保留原编号及取消原因。取消项不计为通过。正式基线已统一回写，见 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)。

### 现行迁移入口（2026-12-21 负责人确认）

仅用于 Oracle 19c 开发库。旧 A/B、统一迁移初版及 R1 均只供追溯。生产尚无这些表，负责人后续从开发环境复制目标表结构及所需配置，不再准备生产原地升级脚本。不得将开发统计数据、位点或备份表带入生产。此决定取代旧方案中的生产脚本安排。

1. [01_precheck.sql](reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/dev19/01_precheck.sql) 只读核对现场。保留停服后五表 Kafka 行及位点的逐键逐值基准，脚本中的行数不能代替该基准。
2. [02_migrate.sql](reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/dev19/02_migrate.sql) 一次性 CTAS 备份配置和水位表，另存建表语句与注释，调整配置、删除旧任务及空水位表。不改共享五表和位点。固定备份表不得覆盖。DDL 失败保留现场，不直接重跑。
3. [03_verify.sql](reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/dev19/03_verify.sql) 只读核对结果，另将五表 Kafka 行及位点与停服基准对比。脚本入库不代表已执行或授权启停。

**2026-12-21 退役范围复审（登记版本 `062b698`）。** 据 Agent 开发库只读报告，旧配置 `LARGE_SCREEN_STATS` 1 行。累计、每日、维度累计、维度每日、小时五表旧任务均 0 行，Kafka 分别 1、9、3、20、35 行，仅为采样值。旧水位表为空，无可见依赖。负责人确认其他程序未直接使用旧配置行、五个旧调度字段或 `CDC_STATS_WATERMARK`，三者纳入退役范围。动态引用无法单凭字典排除，迁移前仍须核实依赖、配置备份时效并补齐水位表定义备份。生产另核。

**复审修正。** 保留批量字段及 Kafka 原值 1000，移除 `CK_CDC_STATS_CFG_BATCH` 及批量非空限制，不新增范围约束。用临时列无损迁移精度。旧版实体自动查询依赖旧列。新版已移除相关映射并完成开发库迁移。回退旧版前须恢复其依赖的结构和数据。

**2026-12-18 现场记录。** 据 Agent 回传，配置表 12 列、2 行，无间隔列。旧任务批量 100000，Kafka 任务批量 1000，原列默认 200000。保留旧任务的原决定已由本次修订取代。

**备份验证结果（登记提交 `38d939a`）。** Agent 报告身份核验 16/16，七份元数据和一份原值备份已受限保存在仓库外，正式导出解码通过，独立在线逐字段核对 24/24 一致。已留存六表一致语句快照，仅供观察。完整读取的 `CDC.MV_CDC_STATS` 未发现目标配置依赖，外部动态依赖仍未知。原配置核验不覆盖本次新增的历史行及专用对象清理，不能替代恢复演练或专项验收。

**A03 接续状态。** 下文原任务及 R1、R2 行记录各自当时的结果。按负责人转交的现场报告，O1 首次段 C 失败后，R2 修订及 O1-C 单独只读复核通过，O1 整体 PASSED，保留两次证据。O2-A 的 13 个测试文件已在 `14cf7fe` 提交，复审结论为 `CHANGES_REQUIRED`。原 A03 历史子项仍为 `BLOCKED`，真实 T01～T08 未执行。旧审批窗口不沿用。（2026-12-24 最终验收：历史 `BLOCKED` 保留为历史事实，不再作为当前必须执行的待办；R6/R8 已取得真实事务回滚、提交后异常及恢复证据，负责人接受现有验证证据及未覆盖缺口，不再安排专项补测。）

## Kafka SASL 认证适配

任务 `LARGE-SCREEN-KAFKA-SASL-001`。2026-12-14 负责人批准[需求 R29～R36](REQUIREMENTS.md#kafka-sasl-认证适配)、[验收标准 A29～A44](ACCEPTANCE.md#kafka-sasl-认证适配)及[技术设计](DESIGN.md#kafka-sasl-认证适配)（`APPROVED`）。开发 Broker 已启用认证，001 及 R1 已发布并通过远端代码复审；002 已通过真实认证及元数据只读验证；003 已完成 12 月 15 日积压恢复及 12 月 16 日实时增量观测，A41/A42 通过，A43 自动化及三面对账通过，12 月 17 日 R1 阶段 A 固定积压恢复完成，负责人认可 1K、2K 截图效果。早期执行情况见[历史执行补充记录](reports/LARGE-SCREEN-KAFKA-SASL-HISTORY.md)。技术设计以已发布的需求与验收基线 `4cc29f1` 为依据。

| 顺序 | 工作 | 完成条件 | 状态 |
| --- | --- | --- | --- |
| 1 | 需求与验收标准 | 确认公共配置、强制认证、暂停与恢复规则 | 已批准 |
| 2 | 技术设计 | 明确配置绑定、凭据保护、错误分类与恢复路径，完成设计复审 | 已批准 |
| 3 | [001 后端实施](prompts/LARGE-SCREEN-KAFKA-SASL-001.md) | 完成配置迁移、认证及异常处理，定向测试、构建和代码复审通过 | 已发布并复审通过，见 [001 报告](reports/LARGE-SCREEN-KAFKA-SASL-001/REPORT.md) 和 [R1 报告](reports/LARGE-SCREEN-KAFKA-SASL-001/REVIEW-R1.md) |
| 4 | [002 开发环境只读验证](prompts/LARGE-SCREEN-KAFKA-SASL-002.md) | 验证鉴权、Topic 元数据与分区边界，核对 Oracle 位点，不启动统计写入 | 2026-12-15 A30 通过，见 [002 报告](reports/LARGE-SCREEN-KAFKA-SASL-002/REPORT.md) |
| 5 | [003 恢复真实消费](prompts/LARGE-SCREEN-KAFKA-SASL-003.md) | 另获写入批准后，按现有位点规则启动唯一消费实例并核对增量 | 2026-12-15 已恢复并追平，A41/A42 通过。2026-12-17 R2 离线复核完成并经负责人复审，报告与证据随 `LARGE-SCREEN-KAFKA-SASL-003-R2-PUBLISH` 发布；整体正式验收未关闭，A03 子项仍 `BLOCKED`。 |
| 6 | 003 真实非零验证 | 完成 Oracle、API、B 版页面对账和负责人目测 | 12 月 15 日 R5 非零目测通过。12 月 16 日实时增量已有技术证据，负责人同意引用；12 月 17 日阶段 A 视觉确认仅适用于该次截图。 |
| 6 · R1 | [LARGE-SCREEN-KAFKA-SASL-003-R1](prompts/LARGE-SCREEN-KAFKA-SASL-003-R1.md) | 验证大屏停机期间跨日恢复、跨小时积压归属及追平后实时消费 | 12 月 17 日阶段 A 已追平，负责人认可 [1K、2K 页面截图](reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/screenshots/)。阶段 B 未执行，本轮不补测。 |
| 6 · R2 | [LARGE-SCREEN-KAFKA-SASL-003-R2](prompts/LARGE-SCREEN-KAFKA-SASL-003-R2.md) | 离线复核三天数据、修订自动刷新统计，整理报告和证据 | 2026-12-17 离线复核完成并经负责人复审，新增[综合复核报告](reports/LARGE-SCREEN-KAFKA-SASL-003-R2/REPORT.md)，随 `LARGE-SCREEN-KAFKA-SASL-003-R2-PUBLISH` 发布；阶段 B 保持 `NOT_RUN`，整体正式验收未关闭。 |
| 7 | 正式验收与基线收口 | 记录验收结果、遗留项及负责人决定，更新基线 | 待完成 |

12 月 17 日授权窗口结束前，服务和观测进程已停止。负责人同意引用 12 月 16 日从等待转为实时消费的证据。12 月 17 日同一进程追平后再接收新消息的连续过程未验证，阶段 B 保持 `NOT_RUN`。A03 历史子项及整体正式验收另行处理。

本轮采用单后端。真实消费获批后由 8080 同时提供管理、查询和消费，5173 提供前端，不再另启 5201。只展示历史数据时将公共 Broker 地址置空并重启。历史验收记录中的双实例启动命令仅供追溯。001 只做代码和隔离验证，002 已完成。003 先执行只读预检并提交完整写入审批材料，未经负责人明确批准不得启动正式应用。

## 当前调整 · 全息箭头版 B 视觉改版

B 版整屏、R1～R4 及 R4 补充修订均已在开发服务器实现并自测，并随本任务提交。2026-12-14 经负责人在 Windows、1K 普通最大化、Chrome 环境下完成零值页面视觉验收并通过，页面名称确认为「数据同步观测中心」。2026-12-15 项目负责人完成 R5 真实非零数据页面人工目测，确认页面效果符合预期，人工视觉验收通过，当前 B 版 UI 设计冻结；12 月 17 日负责人认可 R1 阶段 A 的 1K、2K 页面效果。2026-12-24 负责人已批准本次大屏 Kafka 写入优化及展示调整的功能调整验收收口，实现状态 `IMPLEMENTED_ACCEPTED`；A03 历史子项 `BLOCKED` 保留为历史事实，不再作为当前必须执行的待办；该收口不改变本句所述其他范围或生产部署状态。以[全息箭头版 B 原稿](evidence/design-reference/large-screen-holographic-arrow-b.html)为视觉参照，见[改版需求](REQUIREMENTS.md#全息箭头版-b-改版需求)、[专项验收](ACCEPTANCE.md#全息箭头版-b-专项验收)、[界面设计](UI.md#全息箭头版-b-界面设计)和[字段映射](DESIGN.md#全息箭头版-b-前端设计)。

| 步骤 | 任务 | 目的 | 状态 |
| --- | --- | --- | --- |
| B 版整屏实施与自测 | [LARGE-SCREEN-B-UI-001](prompts/LARGE-SCREEN-B-UI-001.md) | 在现有大屏路由实现 B 版整屏视觉、接入真实快照并验证 A13～A16 | 实现与本地自测已完成，见 [REPORT](reports/LARGE-SCREEN-B-UI-001/REPORT.md)；2026-12-14 零值视觉验收通过；已随本次发布提交 |
| B 版布局与可读性修正（R1） | [LARGE-SCREEN-B-UI-001-R1](prompts/LARGE-SCREEN-B-UI-001-R1.md) | 取消整画布等比缩放改用 CSS 布局、目标库表格只显示完整整行、源库名称截断与右栏刻度修正 | 实现与本地自测已完成，见 [REPORT](reports/LARGE-SCREEN-B-UI-001-R1/REPORT.md)；2026-12-14 零值视觉验收通过；已随本次发布提交 |
| B 版零值显示与机构清单修正（R2） | [LARGE-SCREEN-B-UI-001-R2](prompts/LARGE-SCREEN-B-UI-001-R2.md) | 按启用 SOURCE 配置生成接入机构清单与机构数（R17），统一六面板标题、微调拓扑间距并在分时图当前小时竖线直接标注时刻（R18） | 实现与真实零值自测已完成，见 [REPORT](reports/LARGE-SCREEN-B-UI-001-R2/REPORT.md)；2026-12-14 零值视觉验收通过；已随本次发布提交 |
| B 版链路、零值与万条展示修订（R3） | [LARGE-SCREEN-B-UI-001-R3](prompts/LARGE-SCREEN-B-UI-001-R3.md) | 对照 B 原稿放大拓扑可见主体约 25%～35% 并恢复双段流光（R19/R20）；机构名称限宽、横条扩展与目标库整行截取（R21）；提亮中性环与分时零值文案（R22/R23）；四面板统一万条换算、精确悬停与 A24 临界舍入（R24） | 实现与真实零值自测已完成，见 [REPORT](reports/LARGE-SCREEN-B-UI-001-R3/REPORT.md)；2026-12-14 零值视觉验收通过；已随本次发布提交 |
| B 版流光、零值与页头修订（R4） | [LARGE-SCREEN-B-UI-001-R4](prompts/LARGE-SCREEN-B-UI-001-R4.md) | 全息流光改为覆盖整段拓扑舞台、按节点可见净距 90% 绘制并均匀分散箭头/辅助曲线（R25）；分时零值隐藏纵轴与分割线并以不透明遮罩防止绿线穿字（R26）；七日纵轴固定整数万、峰值「…万」，分时纵轴整数万优先自适应（R27）；页头按方案 A 重排日期·星期·分隔线·时间（R28）；补充修订：趋势图单位移至左上、七日峰值标签动态避让边界 | 实现与真实零值自测已完成（含 R4 补充修订），见 [REPORT](reports/LARGE-SCREEN-B-UI-001-R4/REPORT.md)；2026-12-14 零值视觉验收通过；已随本次发布提交 |
| B 版非零页面细节（R5） | [LARGE-SCREEN-B-UI-001-R5](prompts/LARGE-SCREEN-B-UI-001-R5.md) | [R37～R39](REQUIREMENTS.md#b-版-r5-非零页面细节)、[A45～A47](ACCEPTANCE.md#b-版-r5-专项验收)。成功率字号、机构滚动停留、今日目标库名称取 ORG。 | 已实现并合入主工作区，随 `LARGE-SCREEN-B-UI-001-R5-PUBLISH` 正式发布并完成运行环境切换（8080/5173 运行最新发布），见 [REPORT](reports/LARGE-SCREEN-B-UI-001-R5/REPORT.md)；A45～A47 自动化/浏览器验证 PASS；2026-12-15 负责人真实非零页面视觉验收通过，当前 B 版 UI 设计冻结；切换后曾从 Oracle 位点 65142029 恢复等待（WAITING_END），后续验证见上方 SASL 任务表；2026-12-24 本次大屏 Kafka 写入优化及展示调整已由负责人批准功能调整验收收口；A03 历史子项 `BLOCKED` 保留为历史事实；整体其他范围与生产部署结论不变。 |

当前状态：

- B 版需求与设计：APPROVED。
- B 版实现：已完成（R1～R5 已合入并随 R5 PUBLISH 正式发布）。
- 正式运行环境：已由 R5 PUBLISH 优雅停止旧服务及隔离预览并重启，当前 8080 后端与 5173 前端运行最新正式发布；启动前满足 `beginningOffset <= NEXT_OFFSET <= endOffset`，启动后 8080 为唯一 Kafka 消费实例，从 Oracle 位点 `65142029` 恢复并处于 `WAITING_END`，三个采样周期位点与五表统计无异常变化（详见 [R5 报告](reports/LARGE-SCREEN-B-UI-001-R5/REPORT.md) §8）。
- B 版零值页面负责人视觉验收：2026-12-14 通过。
- B 版 R5 真实非零页面负责人视觉验收：2026-12-15 通过；当前 B 版 UI 设计冻结。
- 真实非零数据端到端复验：R5 真实非零页面人工目测已通过；12 月 16 日实时增量已完成技术核对，12 月 17 日固定积压恢复页面截图已获认可。
- Kafka SASL 认证适配：需求、验收标准和设计已批准；001（`572d570`）及 R1（`223c058`）已发布并复审通过。002（`e6505f3`）已通过 A30。003 已完成恢复及实时增量技术验证，R1 阶段 A 完成后已按期停机，阶段 B 未执行；R2 离线复核已完成并经负责人复审，报告与复核证据已随 `LARGE-SCREEN-KAFKA-SASL-003-R2-PUBLISH` 发布；整体正式验收尚未收口。
- 整体功能正式验收与基线收口：2026-12-24 负责人已批准本次大屏 Kafka 写入优化及展示调整的功能调整验收收口，实现状态 `IMPLEMENTED_ACCEPTED`；本次调整单项执行状态以 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)为准，A03 历史子项 `BLOCKED` 保留为历史事实，不宣称已完成生产部署。

## 当前调整 · Kafka 统计与页面内容

批准记录：2026-12-07，项目负责人审核通过，任务编号 `LARGE-SCREEN-KAFKA-BASELINE-APPROVAL-001`，审阅版本 `5b1803a417c4f0661af0f40a65c49c07b6323170`。

[需求](REQUIREMENTS.md)和[验收标准](ACCEPTANCE.md)已批准。[功能设计](DESIGN.md)、[接口契约](API.md)与[界面设计](UI.md)已批准。[数据库设计](DATABASE.md)已批准。2026-12-08 六份专项基线全部完成逐份审阅。本轮第 1～4 步已完成实现与远端复审，第 5 步已完成：A01～A12 案例级 `PASS` 12、`FAIL` 0、`BLOCKED` 0、`NOT_RUN` 0（A03「提交失败/结果未知」子项 `BLOCKED`）；阶段二真实日志页面与 Oracle/API 三面对账通过，见 [REPORT](reports/LARGE-SCREEN-ACCEPTANCE-001/REPORT.md)。

| 步骤 | 任务 | 状态 |
| --- | --- | --- |
| 需求与验收建档 | 登记 Kafka 消费、小时汇总、菜单与三栏内容的目标行为和验收用例 | 已批准 |
| 设计与契约 | 核对 Kafka 消费恢复、汇总与进度表、接口兼容和三栏展示 | 四份设计均已批准 |

2026-12-08 负责人确认本轮修订：唯一中心端配置日志 Topic、单分区、新任务编码、移除 Oracle 大屏统计和表维度统计、删除 top.tables、开发环境由 Agent 核表建表、生产环境由人工建表。 正式程序按 `LARGE_SCREEN_KAFKA_STATS` 运行。首个 Agent 任务仅连接开发环境，核对表结构并创建缺表；生产环境由人工执行建表 SQL。

### 本轮后续步骤

第 1 步开发库核验及建表已完成，R1 远端复审通过（`bb7488a`）。第 2 步 R2 远端代码复审通过（`2aacfa4`），真实 Kafka 与 Oracle 写入联调后续已完成。第 3 步 R2 远端复审通过（`4a6e5e7`），开发库已实测大屏查询和快照语句复用同一 Oracle 会话。第 4 步 R1 远端复审通过（`d09c36d`）。`LARGE_SCREEN_KAFKA_STATS` 配置缺项已在阶段二按授权补建。第 5 步已执行 A01～A12：`PASS` 12（A03 子项 `BLOCKED`），并完成阶段二真实开发日志端到端展示与 Oracle/API/页面三面对账；第 6 步负责人目测已确认。2026-12-24 已完成本次功能调整验收收口，现行状态见本节顶部及 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)。

| 顺序 | 步骤 | 完成条件 | 状态 |
| --- | --- | --- | --- |
| 1 | 开发库核表与建表 | 对照 [DATABASE](DATABASE.md) 核对相关表、约束与任务配置，创建并复核缺表，交付核验结果及供生产人工执行的建表 SQL。 | 开发库核验及建表已完成，R1 远端复审通过；`LARGE_SCREEN_KAFKA_STATS` 配置缺项后续已在阶段二按授权补建。 |
| 2 | Kafka 消费与汇总写入 | 按 [DESIGN](DESIGN.md) 实现配置取值、单分区消费、五表增量与进度同事务提交、异常恢复；移除 Oracle 日志大屏统计，验证日志查询仍可用。 | R2 远端代码复审通过（`2aacfa4`）；真实消费与写入联调后续已完成，配置缺项已补建（见本轮后续任务及上节验收状态）。 |
| 3 | 大屏查询接口 | 按 [API](API.md) 完成单接口一致快照查询，核对全量清单、零值、小时序列及字段调整。 | R2 远端复审通过（`4a6e5e7`） |
| 4 | 页面与菜单入口 | 按 [UI](UI.md) 完成新标签页入口、三栏展示、悬停滚动、刷新与异常状态，并完成前后端联调和自测。 | R1 远端复审通过（`d09c36d`） |
| 5 | 实现复审与验收 | 复核实际代码差异及测试证据，按 [ACCEPTANCE](ACCEPTANCE.md) 执行 A01～A12，记录各项结果，提交 1920 × 1080 实际页面供负责人目测。 | 已执行：`PASS` 12、`FAIL` 0、`BLOCKED` 0、`NOT_RUN` 0（A03 子项 `BLOCKED`）；见 [REPORT](reports/LARGE-SCREEN-ACCEPTANCE-001/REPORT.md)；负责人目测已确认 |
| 6 | 批准与基线收口 | 处理复审与验收发现，按实际复验结果取得负责人确认，更新功能状态及受影响的项目级基线，核对文档与实现一致性。 | 已完成：2026-12-24 负责人批准本次功能调整验收收口，状态与证据见 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)。 |

### 实施任务登记

| 步骤 | 任务编号与提示词 | 目的 | 状态 |
| --- | --- | --- | --- |
| 1 · 开发库核表与建表 | [LARGE-SCREEN-DEV-DB-001](./prompts/LARGE-SCREEN-DEV-DB-001.md) | 核实开发库结构、Topic 物理列与新任务配置，经明确批准后创建缺表，交付实测记录及生产人工建表 SQL。 | 开发库核验及建表已完成，R1 远端复审通过 |
| 1 · 开发库核表与建表（R1 修订） | [LARGE-SCREEN-DEV-DB-001-R1](./prompts/LARGE-SCREEN-DEV-DB-001-R1.md) | 修正生产建表脚本小时表 TASK_CODE 为 BYTE 语义，同步 README/DATABASE 状态说明，交付 [R1 报告](reports/LARGE-SCREEN-DEV-DB-001/R1-REPORT.md)。 | 远端复审通过（`bb7488a`） |
| 2 · Kafka 消费与汇总写入 | [LARGE-SCREEN-KAFKA-STATS-001](./prompts/LARGE-SCREEN-KAFKA-STATS-001.md) | 实现后端消费、进度与汇总原子提交及恢复，并交付自动化测试证据。 | 实现与自动化测试已完成，见 [REPORT](reports/LARGE-SCREEN-KAFKA-STATS-001/REPORT.md)；远端复审 `CHANGES_REQUIRED`（`55a0506`） |
| 2 · Kafka 消费与汇总写入（R1 修订） | [LARGE-SCREEN-KAFKA-STATS-001-R1](./prompts/LARGE-SCREEN-KAFKA-STATS-001-R1.md) | 修正运行中位点越界、提交后恢复、等待间隔及结果码校验。 | 实现与自动化测试已完成，见 [R1 报告](reports/LARGE-SCREEN-KAFKA-STATS-001/R1-REPORT.md)；远端复审 `CHANGES_REQUIRED`（`36b1e61`） |
| 2 · Kafka 消费与汇总写入（R2 修订） | [LARGE-SCREEN-KAFKA-STATS-001-R2](./prompts/LARGE-SCREEN-KAFKA-STATS-001-R2.md) | 解除连续位点越界时的递归重试，补充恢复回归测试。 | 实现与自动化测试已完成，见 [R2 报告](reports/LARGE-SCREEN-KAFKA-STATS-001/R2-REPORT.md)；远端代码复审通过（`2aacfa4`） |
| 3 · 大屏查询接口 | [LARGE-SCREEN-DASHBOARD-API-001](./prompts/LARGE-SCREEN-DASHBOARD-API-001.md) | 实现单接口一致快照、全量今日列表与趋势数据，交付接口契约和回归测试证据。 | 已实现并通过本地测试，见 [REPORT](reports/LARGE-SCREEN-DASHBOARD-API-001/REPORT.md)；远端复审 `CHANGES_REQUIRED`（`f67a4d2`） |
| 3 · 大屏查询接口（R1 补验） | [LARGE-SCREEN-DASHBOARD-API-001-R1](./prompts/LARGE-SCREEN-DASHBOARD-API-001-R1.md) | 验证 MyBatis 大屏查询复用 Oracle 快照，补回非源库过滤与累计排行名称回退断言。 | 已实现并通过本地测试，见 [R1-REPORT](reports/LARGE-SCREEN-DASHBOARD-API-001/R1-REPORT.md)；远端复审 `CHANGES_REQUIRED`（`69b9d9a`） |
| 3 · 大屏查询接口（R2 补验） | [LARGE-SCREEN-DASHBOARD-API-001-R2](./prompts/LARGE-SCREEN-DASHBOARD-API-001-R2.md) | 观测建立 Oracle 快照与实际 MyBatis 查询所用连接及执行顺序。 | 已实现并通过本地测试，见 [R2 报告](reports/LARGE-SCREEN-DASHBOARD-API-001/R2-REPORT.md)；远端复审通过（`4a6e5e7`） |
| 4 · 页面与菜单入口 | [LARGE-SCREEN-DASHBOARD-UI-001](./prompts/LARGE-SCREEN-DASHBOARD-UI-001.md) | 接入运行监控菜单，按批准界面设计完成大屏与刷新交互，交付浏览器验证证据。 | 已实现并通过本地测试，见 [REPORT](reports/LARGE-SCREEN-DASHBOARD-UI-001/REPORT.md)；远端复审 `CHANGES_REQUIRED`（`10b0457`） |
| 4 · 页面与菜单入口（R1 修订） | [LARGE-SCREEN-DASHBOARD-UI-001-R1](./prompts/LARGE-SCREEN-DASHBOARD-UI-001-R1.md) | 修正源库列表刷新后恢复滚动、可见性恢复刷新及全局概况文字遮挡。 | 已实现并通过本地定向测试，见 [R1 报告](reports/LARGE-SCREEN-DASHBOARD-UI-001/R1-REPORT.md)；远端复审通过（`d09c36d`） |
| 5 · 实现复审与验收 | [LARGE-SCREEN-ACCEPTANCE-001](./prompts/LARGE-SCREEN-ACCEPTANCE-001.md) | 按批准基线逐项执行 A01～A12，交付验收矩阵、证据及 1920 × 1080 页面供负责人目测。 | 首轮页面层 4 PASS、8 BLOCKED；结论已并入最终报告 |
| 5 · 实现复审与验收（R1 补验） | [LARGE-SCREEN-ACCEPTANCE-001-R1](./prompts/LARGE-SCREEN-ACCEPTANCE-001-R1.md) | 只读抽样现有开发 Kafka 日志，并在开发 Kafka 和 Oracle 中补验首轮 8 个阻断用例。 | A07/A09/A10 已回报通过；结论已并入最终报告 |
| 5 · Kafka 补验与页面目测准备 | [LARGE-SCREEN-ACCEPTANCE-001-R2](./prompts/LARGE-SCREEN-ACCEPTANCE-001-R2.md) | 使用[开发 Kafka](../../baseline/ENVIRONMENT.md)验证剩余五项，生成并保留非零大屏供负责人实际浏览。 | 审批材料已准备；由 R3 接续执行（方案 A，无需播种） |
| 5 · Kafka 补验及真实数据展示 | [LARGE-SCREEN-ACCEPTANCE-001-R3](./prompts/LARGE-SCREEN-ACCEPTANCE-001-R3.md) | 先验收剩余五项，通过后按真实进度消费开发日志，在现有页面供负责人目测。 | 已执行并通过：`PASS` 12（A03「提交失败/结果未知」子项 `BLOCKED`），阶段二真实日志页面三面对账通过，停机后续跑与跨日验证通过（2026-12-10），见 [REPORT](reports/LARGE-SCREEN-ACCEPTANCE-001/REPORT.md) |
| 5 · A03 事务恢复补验 | [LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001](./prompts/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001.md) | 在隔离 Oracle Schema 和专用 Kafka Topic 验证提交前回滚、提交后调用方收到异常及重启恢复，核对位点与五表。 | 2026-12-17 方案 B 已确认，第一阶段预检材料已发布；CDC 权限补充只读核查已完成并经 R1 修订材料，见 [PRECHECK](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/PRECHECK.md) 与 [APPROVAL](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md)，O1 已获批，A、B 成功，C 因 ORA-20015 中止，资源保留，O1 未通过。历史子项保持 `BLOCKED`，待专项证据复审。 |
| 5 · A03 事务恢复补验 | [LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R1](./prompts/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R1.md) | 更新 Oracle 权限、容量证据及 O1 输出设置，复核七包审批边界。 | 修订提交 `140d87f` 已通过 R1 远程复审，见 [PRECHECK](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/PRECHECK.md)、[APPROVAL](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md)、[SETUP.sql](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/SETUP.sql)、[TEST-WRITES.sql](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/TEST-WRITES.sql)、[CLEANUP.sql](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/CLEANUP.sql)。R1 发布时七包均为 `PENDING_APPROVAL`，A03 历史子项保持 `BLOCKED`。 |
| 5 · A03 事务恢复补验 | [LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R2](./prompts/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R2.md) | 修订 O1、O3 对默认用户继承授权的三处检查，保留删除后零残留断言。 | 2026-12-17 静态修订完成，待负责人远程复审，见 [PRECHECK](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/PRECHECK.md)、[APPROVAL](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md)、[SETUP.sql](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/SETUP.sql)、[CLEANUP.sql](reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/CLEANUP.sql)。仅离线修订与静态验证，未连接 Oracle/Kafka/ZooKeeper、未执行 SQL；O1 段 C 只读复核另行授权，O2-A、O2-B、O3、K1、K2、K3 未获批，A03 历史子项保持 `BLOCKED`。 |

后续修正任务单独登记。交付后在原任务行回写结果。

2026-12-24 最终验收决定：上述 A03 专项历史 `BLOCKED` 记录保留为历史事实，不再作为当前必须执行的待办；负责人接受 R6/R8 现有证据及未覆盖缺口，不再安排补测。

## 当前功能与验收范围

平台通过独立路由 `/large-screen` 展示数据同步统计，见[路由定义](../../../frontend/src/router/index.ts)和[大屏页面](../../../frontend/src/views/large-screen/LargeScreenPage.vue)。本轮已在[侧栏菜单配置](../../../frontend/src/config/menu.ts)「运行监控」下登记「数据同步统计大屏」，以新标签打开独立大屏；直接访问独立路由仍可进入。

功能总索引已记录页面实现和视觉验收通过。本轮建立文档导航。历史盘点列出的 AS-IS-R3 版 README、REQUIREMENTS 为服务器本地候选，待取得原件后独立复核；本页不改变其批准状态。

## 历史建档与资料整理进度

| 步骤 | 任务或完成条件 | 状态 |
|---|---|---|
| 建立功能入口 | [入口建档提示词](./prompts/LARGE-SCREEN-README-001.md)，登记现有资料并接入功能总索引 | 已完成 |
| 分组整理资料 | [迁移 TASK 3、4 报告](./prompts/LARGE-SCREEN-TASK3-4-REPORTS-001.md)，核对统计实现及归档引用 | 已完成 |
| 分组整理资料 | [整理 TASK 5～7 报告](./prompts/LARGE-SCREEN-TASK5-7-REPORTS-001.md) | 已完成 |

## 当前统计链路与后续调整

> 以下早期建档内容包含已被取代的历史说明：Oracle 日志表扫描统计及动态批量已由 2026-12-21 批准的 Kafka 跨批聚合与按时间写入取代；页面适配自 B 版 R1 起改为 CSS 布局，展示优化 R1/R2 更新了单位、图表与目标库错误量规则。本段及“当前日志表统计实现”“现行查询与页面规则”中与现状不一致处仅作历史追溯；现行实现以本文上方 Kafka 专项、B 版与展示优化章节及 [DESIGN](DESIGN.md)、[UI](UI.md) 为准。

早期方案中后台任务分别从 CDC_LOG_CORRECT 和 CDC_LOG_ERROR 读取日志并汇总，写入统计结果表。页面通过查询接口读取统计结果；覆盖规模还使用探针、数据源和订阅配置。

负责人已确认后续改由后台消费 Kafka 独立日志 Topic，汇总后写入统计表，供大屏查询。此项为计划调整。新任务位点和更新时间的目标规则见本轮设计。

## 当前日志表统计实现

- **统计维度。** TABLE 键由源数据源 ID、源 Schema、源表名去除首尾空白后用英文句点连接。任一项缺失时归入 `__UNIDENTIFIED_TABLE__`，组合键长度超过 256 时抛出异常。见[维度键实现](../../../backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/config/DimKeyBuilder.java)。
- **批次与恢复。** 正确日志和错误日志分别调整批大小。有积压且本轮成功跑满批次数时，在未超时的情况下增加批大小；超时结束时，仅对仍有积压、未失败且完成过非空批次的流减少批大小。统计结果写入和水位条件更新在同一批次事务中提交，恢复从已提交的水位继续。历史类 `DynamicBatchSizeManager`、`BatchTransactionExecutor` 已随旧统计链路退役删除，不再保留源码链接。
- **调度与告警。** 正常启动时按配置的启动延迟和固定间隔调度。启动配置加载失败时记录 ERROR，统计任务不启动，60 秒后开始按 60 秒固定延迟记录 WARN。历史类 `StatsScheduler` 已随旧统计链路退役删除，不再保留源码链接。

## 现行查询与页面规则

- 查询按上海时区计算今日及含今日的最近七天，返回核心指标、今日和累计占比、覆盖规模、趋势、排行及流向。接入机构数与源库数均按启用探针所关联的 source 类数据源 ID 去重；订阅表数按该范围内的源库 ID 和表名组合去重，目标库数按目标库统计维度去重。
- 累计概览缺失或总数为空、为零时，dataStatus 为 EMPTY；已有结果时返回 PARTIAL。当前没有可靠的追平判据，READY 为保留值。dataUpdateTime 取累计概览、今日及近七日概览、水位和累计／每日维度统计中有效 UPDATE_TIME 的最小值；EMPTY 或没有有效时间时为空。见[查询实现](../../../backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/LargeScreenServiceImpl.java)。
- 页面按 1920×1080 设计画布等比适配。今日总数为零时显示中性环和“暂无今日数据”。首次请求失败显示错误；已有数据时刷新失败保留上次快照和统计更新时间，显示过期提醒，成功恢复后撤除提醒。
- 2026-08-10 的 TASK 7 报告记录了 1366×768、1920×1080、2560×1440 三种视口的验证和当时版本的人工视觉验收。Kafka 统计链路需在实现后单独验收。

## 资料导航

| 资料 | 查阅目的 |
|---|---|
| [TASK 3 最终修订](./reports/task-3/TASK3_FINAL_REVISION_REPORT_20260806.md) | 追溯统计维度组合键的修订 |
| [TASK 4 执行报告](./reports/task-4/TASK4_EXECUTION_REPORT_20260807.md)、[周期 WARN 测试收尾](./reports/task-4/TASK4_WARN_TEST_FINAL_REPORT_20260807.md) | 追溯统计任务实现、调度与告警验证 |
| [TASK 6 日志表统计回归](reports/archive/TASK6_BOUNDARY_FIX_AND_FINAL_REGRESSION_20260810_103000.md) | 追溯日志 ID 水位边界及当时的 Oracle 验证范围。报告记录 12 项关闭条件中有 2 项待独立工作副本验证。 |
| [TASK 7 页面验收](reports/archive/TASK7_STAGE_A_VIEWPORT_FIX_20260810_142034/REPORT.md) | 追溯上述视口、零数据展示和刷新失败场景的历史验收。 |
| [项目数据库文档入口](../../database/README.md) | 查阅六张 `CDC_STATS_*` 表的单表物理基线 |
