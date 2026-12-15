# LARGE-SCREEN-B-UI-001-R5 · 非零页面细节修订

## 任务边界

2026-12-15 负责人批准方案。本文件登记不自动授权启动、停止服务或发布代码。收到实施指令后，先读 CLAUDE.md、docs/baseline/README.md、docs/features/README.md、[功能入口](../README.md)、[需求 R37～R39](../REQUIREMENTS.md#b-版-r5-非零页面细节)、[验收 A45～A47](../ACCEPTANCE.md#b-版-r5-专项验收)、[设计](../DESIGN.md)、[接口](../API.md)及[界面](../UI.md)。

在 /agent/cdc-config-platform 核实 develop、HEAD、远端、工作区及服务归属。允许 fetch，只有可安全快进且不覆盖现场时才用 merge --ff-only。保留个人配置、SASL-003 审批材料、未跟踪报告、快照、日志和原始截图。不改原验收记录。

## 实施范围

1. 在 LargeScreenLeft.vue 将成功率字号改为 27px。保留两位小数、字重、圆环及零值状态。
2. 复用现有滚动机制，按 R38 实现首次和回顶停留 3000ms、上滚 28px/s、底部停留 1500ms。不得新增第二套滚动循环。使用可控时间测试暂停、恢复、刷新、位置有效性及资源释放。核查既有触底测试，按新时序更新断言，保留原有覆盖。
3. 在 LargeScreenMapper.selectTargetDataSources 和 LargeScreenServiceImpl.buildTodayTargetItems 实施 R39。先核对调用方。只改今日目标库展示字段，不增 JSON 字段，不改统计归属。按实际 ID 对照 DATA_SOURCE_ORG、DATA_SOURCE_NAME、API key/name 和页面名称。缺失 ORG 直接回退 ID。不得硬编码样例或修改配置数据。

## 保护现有消费

SASL-003 的 8080 可能仍是唯一真实消费者，5173 可能启用热更新。先核对现场。如仍运行，保留原进程，使用独立源码副本及隔离端口复验，避免热更新和覆盖运行中的构建产物。若需要替换原服务，先报告并等待负责人明确安排。不得自行停止、重启或另启真实消费者。

新预览仅允许只读展示。不得加载外置 Kafka 认证文件，启动前确认有效 cdc.kafka 地址为空且没有外部覆盖，无法保证则先做隔离测试。启动后核对消费暂停日志、代理实际目标及端口，避免误连旧 API。仅允许开发库只读核对。禁止人工写库、Kafka 消息操作、修改位点或配置、ZooKeeper 写入、运行 sync-server 或 40/41/43。不得在报告中保存凭据。

## 测试及交付

- 前端在 frontend 执行 `npx vitest run src/views/large-screen` 和 `npm run build`。后端在 backend 执行 `mvn -Dtest=LargeScreenMapperSqlCheckTest,LargeScreenServiceTest test` 和 `mvn -DskipTests package`。核对新增测试确实覆盖 ORG 字段、空白回退和同名不同 ID。
- 逐项执行 A45～A47，复核 A08、A09、A14、A21、A24 受影响行为。1K、2K 普通最大化记录实际内容区，模拟尺寸明确标注。保存成功率前后对照、滚动计时、目标库三方映射和代表截图。5 家、50 家及边界数据只用隔离样例，区分真实与模拟结果。若当前无真实非零数据，记录待复验，禁止造数入库。
- 在 docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R5/ 写 REPORT.md 与 evidence/，更新功能 README 的 R5 行。记录修改清单、临时源码位置、可复核差异、服务状态、预览地址、测试结果、未验项和负责人目测待办。若使用独立副本，保留可恢复的修改及补丁，明确后续合入方式。
- 为负责人保留经授权的预览。不得自行暂存、提交、推送。不得判定 SASL-003、历史 A03 或整体功能正式验收通过。按 CLAUDE.md 回传结果后等待复审。
