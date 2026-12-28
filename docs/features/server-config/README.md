# 中心端配置

从「配置管理 → 中心端配置」进入页面，路由为 `/config/server`。运维人员可以查看中心端的配置说明和值，编辑允许修改的配置项，并通过“保存全部”统一提交。

## 当前版本与下一步

2026-12-28，项目负责人正式批准中心端配置分类卡片改版的实现及验收结果。文档 `APPROVED`，实现 `IMPLEMENTED_ACCEPTED`，正式验收 `ACCEPTED`，验收执行 `PASS`。第 1～7 步已完成。

- [本轮验收 §7](./ACCEPTANCE.md#sc-redesign-ac) 共 24 PASS / 0 FAIL / 0 BLOCKED / 0 NOT_RUN。2026-12-25 完成专项验收，2026-12-28 完成[定向复核](./reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1/REPORT.md#summary)，最后验收材料提交 [8323828e](https://github.com/acmilan1982/cdc-config-platform/commit/8323828edf6df358e96a0266c2aff1252679f76a) 已通过远端复审。
- 2026-08-29 旧版 66 项全部通过，负责人确认范围为保存、刷新、恢复。详见[历史验收 §4、§6](./ACCEPTANCE.md)。两轮分开统计。
- 本轮功能已收口。生产启用需另行批准，需先核对外部 sync-server 兼容性及生产迁移、备份与恢复方案。

### 分类卡片改版历程

- 2026-12-24，项目负责人批准提交 [a51e19eb](https://github.com/acmilan1982/cdc-config-platform/commit/a51e19eb53bfc62a679e505b0e3e730590cc4beb)（`a51e19eb53bfc62a679e505b0e3e730590cc4beb`）中的需求 §21 和验收标准 §7。批准任务为 `SERVER-CONFIG-REDESIGN-BASELINE-APPROVAL-001`。当时仅批准需求与验收标准，详细设计待审，实施未开始，24 项专项验收均为 `NOT_RUN`。
- 2026-12-24，项目负责人批准[详细设计版本 429140a6](https://github.com/acmilan1982/cdc-config-platform/commit/429140a6b7005783ff353d12982bcf6269cb3aca)（`429140a6b7005783ff353d12982bcf6269cb3aca`）。批准任务为 `SERVER-CONFIG-REDESIGN-DESIGN-APPROVAL-001`。批准范围（`APPROVED`）包括[总体设计 §20](./DESIGN.md#sc4-design)、[数据库 §19](./DATABASE.md#sc4-database)、[接口 §12](./API.md#sc4-api)和[界面 §21](./UI.md#sc4-ui)。项目级基线影响见数据库 §19.5，批准设计时尚未改写物理现状。
- 第 1 步材料已通过静态复审。第 2 步开发库迁移已于 2026-12-24 执行完成，前检、CTAS 备份、结构变更、初始化及 003 修正、显式提交与后检均通过，备份表 `CDC_SERVER_CONFIG_BAK_R1` 保留。当时尚未执行专项验收。

- 第 2 步[执行报告](./reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)已发布并通过复审（515eb755）。[项目数据库基线](../../database/README.md)已同步至 [2bfdfca4](https://github.com/acmilan1982/cdc-config-platform/commit/2bfdfca4b3e9d4fc1dfc96b27f41c3b3e9387f61)。第 3 步后端 R1 已通过远端复审。第 4 步前端 R1 已通过远端复审。第 5 步开发环境 R1 已完成正常启动与只读接口/代理核验，运行报告已发布，交付时服务保持运行。视觉调整初版、R1、R2、R3 均已完成，P01～P13 已由负责人人工目测确认通过，代码及五份报告随本次交付提交。新增公共主按钮样式（方案 B），仅在中心端配置页面显式接入；保存确认弹窗采用两列布局，原值与新值纵向排列。负责人在页面执行过一次保存并观察到保存成功提示及页面状态恢复，该观察不得扩大为数据库事务专项验收通过。
- 2026-12-25，[c7f72061](https://github.com/acmilan1982/cdc-config-platform/commit/c7f720616ab66f0c046e8cb84b8a24f545bb4141) 远端复审通过（`REVIEW_PASS`）。已同步[本轮界面规则](./UI.md#sc4-ui)及[公共主按钮使用规范](../../baseline/primary-button-visual-template/README.md)。本次复审核对代码、五份报告及引用，未重跑测试。第 6 步执行与复核结果见下表。

#### 本轮实施计划

| 步骤 | 范围 | 完成条件 | 状态 |
|---|---|---|---|
| 1 | 存量兼容、受限备份与迁移脚本 | 只读核验和备份范围可追溯，完整脚本经复审，明确执行前置条件 | 材料静态复审通过 |
| 2 | 开发库迁移与初始化 | 单独批准后先完成开发库 CTAS 全表备份并核对，再完成结构、文案、JSON、003 定向修正及其余原值未变复核 | 已完成（2026-12-24），见执行报告 |
| 3 | 后端查询、编辑校验与保存 | 40212 汇总、003 范围、008 键、事务及接口测试通过并复审 | R1 远端复审通过（2026-12-24），联调见第 5 步 |
| 4 | 前端分类卡片改造 | 页面、跨组编辑、异常阻断与重载完成，构建测试通过并复审 | R1 远端复审通过（2026-12-25） |
| 5 | 联调与视觉确认 | 接口与真实页面联调，负责人确认交互和视觉范围 | 开发环境 R1 已完成，P01～P13 视觉调整已完成（2026-12-25），负责人人工目测通过；远端复审通过，界面与公共主按钮文档已同步 |
| 6 | 专项验收 | 对 SC-RDAC-01～24 逐项记录结果与证据，处理失败及阻断 | 2026-12-25 已执行完成：24 PASS / 0 FAIL / 0 BLOCKED / 0 NOT_RUN；初版材料已发布，2026-12-28 R1 已完成 12 复测与 17 补证（两项维持 PASS），远端复审 `REVIEW_PASS`，负责人已接受。见[执行报告](./reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#summary)与 [R1 报告](./reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1/REPORT.md#summary) |
| 7 | 实现批准与基线收口 | 负责人接受后同步功能及受影响项目基线，完成一致性检查 | 2026-12-28 负责人正式批准，七份功能级基线已同步 |

#### 已登记任务

| 所属步骤 | 任务 | 各任务交付时的记录 |
|---|---|---|
| 1 | [SERVER-CONFIG-REDESIGN-DB-PREPARE-001](./prompts/SERVER-CONFIG-REDESIGN-DB-PREPARE-001.md) | [首版报告](./reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/REPORT.md)已发布（[9563a920](https://github.com/acmilan1982/cdc-config-platform/commit/9563a920d6acf834fab10f5d902b90b52d70d6bb)）。静态复审 CHANGES_REQUIRED，详见 R1 §2。未执行迁移。 |
| 1 | [SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1](./prompts/SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1.md) | [R1 报告](./reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/R1-REPORT.md)已发布（[ce554449](https://github.com/acmilan1982/cdc-config-platform/commit/ce554449fd54a47d460ea6f399084a2f2447c750)）。恢复脚本数字前缀误匹配已由 R2 修正。 |
| 1 | [SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R2 · 直接修订与复核](./reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/R2-REPORT.md) | 负责人授权直接修正恢复脚本 5 处，未下发独立 Agent 任务。静态复核通过，未运行迁移、后检或恢复。 |
| 2 | [SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001](./prompts/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001.md) | 2026-12-24 按 30507d63 执行完成：前检通过，CTAS 备份表 `CDC_SERVER_CONFIG_BAK_R1` 保留（8 行），分类表、五列及九条注释完成，003 修正为 500，八行展示信息初始化，显式提交，独立后检通过。见[执行报告](./reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)。未执行恢复或生产操作。 |
| 3 | [SERVER-CONFIG-REDESIGN-BACKEND-001](./prompts/SERVER-CONFIG-REDESIGN-BACKEND-001.md) | 2026-12-24 完成本地后端实现、自动化测试与[执行报告](./reports/SERVER-CONFIG-REDESIGN-BACKEND-001/REPORT.md)。定向与排除外部资源上下文的全量测试通过；未操作真实数据库、Kafka、ZooKeeper，未改前端。[首版 18e65db3](https://github.com/acmilan1982/cdc-config-platform/commit/18e65db3336e0f89dd6e630992daaa02f1f50c9f) 已推送，复审 CHANGES_REQUIRED，见 R1。24 项专项验收保持 NOT_RUN。 |
| 3 | [SERVER-CONFIG-REDESIGN-BACKEND-001-R1](./prompts/SERVER-CONFIG-REDESIGN-BACKEND-001-R1.md) | 2026-12-24 完成本地空白判断及 008 大小写转换修正、回归测试与隔离构建，见 [R1 报告](./reports/SERVER-CONFIG-REDESIGN-BACKEND-001-R1/REPORT.md)。[83518091](https://github.com/acmilan1982/cdc-config-platform/commit/835180914f3b98d1eb08393f2cd1c257e3a1b694) 远端复审 REVIEW_PASS。定向 111 项通过，隔离套件共 1148 项（1139 通过、9 跳过），另排除 5 个外部资源测试类。24 项专项验收保持 NOT_RUN。 |
| 4 | [SERVER-CONFIG-REDESIGN-FRONTEND-001](./prompts/SERVER-CONFIG-REDESIGN-FRONTEND-001.md) | 2026-12-24 完成本地前端实现、自动化测试与[执行报告](./reports/SERVER-CONFIG-REDESIGN-FRONTEND-001/REPORT.md)。定向 77 项及全量 1364 项测试通过，`npm run build` 通过；未接真实库/接口、未启停服务，未改后端及公共模块。[首版 511cf808](https://github.com/acmilan1982/cdc-config-platform/commit/511cf808e6954db708309bd0c67e74a0677b9695) 远端复审 CHANGES_REQUIRED，见 R1。24 项专项验收保持 NOT_RUN。 |
| 4 | [SERVER-CONFIG-REDESIGN-FRONTEND-001-R1](./prompts/SERVER-CONFIG-REDESIGN-FRONTEND-001-R1.md) | 2026-12-24 完成本地 P01～P03 修正、回归测试、全量测试与构建，见 [R1 报告](./reports/SERVER-CONFIG-REDESIGN-FRONTEND-001-R1/REPORT.md)。定向 89 项、全量 1376 项测试通过，`npm run build` 通过；未接真实库/接口、未启停服务，未改后端及公共模块。2026-12-25 [b44f99ee](https://github.com/acmilan1982/cdc-config-platform/commit/b44f99eec6341c62475975c40895dc7575308baf) 远端复审 REVIEW_PASS，24 项专项验收保持 NOT_RUN。 |
| 5 | [SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001](./prompts/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001.md) | 2026-12-25 初版未执行，已由下方 R1 完整替代，不再下发。 |
| 5 | [SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1](./prompts/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1.md) | 2026-12-25 已按现有开发配置正常启动本项目前后端并保持运行（后端 Java PID 28870，前端 Vite PID 29195），大屏 Kafka 单实例消费运行中且处于末尾等待，未观察到统计提交或位点写入。直连与代理只读核验通过：5 类、8 项、6 可编辑、2 只读，003 为 INTEGER，008 为新键 CHECKBOX。已完成，未代负责人保存，见 [R1 报告](./reports/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1/REPORT.md)。 |
| 5 | [SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001](./prompts/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001.md) | 2026-12-25 完成 P01～P05。Agent 回报定向 94 项、全量 1381 项及构建通过，三种视口四组按钮中心 Y 最大差均为 0。代码已随本次交付发布，见[执行报告](./reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001/REPORT.md)。负责人查看四组截图后同意追加下方 R1，并已人工目测确认 P01～P13 通过。 |
| 5 | [SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R1](./prompts/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R1.md) | 2026-12-25 完成 P06、P07。Agent 回报定向 96 项、全量 1383 项及构建通过，三个视口已核验只读框宽度、卡片字号及操作栏位置。代码及报告已随本次交付发布，负责人已人工目测通过；见 [R1 报告](./reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R1/REPORT.md)。 |
| 5 | [SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2](./prompts/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2.md) | 2026-12-25 完成 P08。Agent 回报定向 102 项、全量 1389 项及构建通过，三个视口编辑前后分类行高及位置最大差为 0，保存成功重载仅隔离模拟。代码和报告已随本次交付发布，负责人已人工目测通过；见 [R2 报告](./reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2/REPORT.md)。 |
| 5 | [SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3](./prompts/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3.md) | 2026-12-25 完成 P09～P13：保存确认弹窗采用两列布局（配置项/变更内容），原值与新值纵向排列；按方案 B 新增显式接入的公共主按钮样式，仅在中心端配置使用。Agent 回报定向 111 项、全量 1398 项及构建通过，见 [R3 报告](./reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3/REPORT.md)。代码及报告已随本次交付发布，P01～P13 负责人人工目测确认通过；负责人在页面执行过一次保存并观察到保存成功提示及页面状态恢复，不扩大为数据库事务专项验收通过。24 项专项验收仍为 NOT_RUN。 |
| 6 | [SERVER-CONFIG-REDESIGN-ACCEPTANCE-001](./prompts/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001.md) | 2026-12-25 已按提示词执行完成：SC-RDAC-01～24 共 24 项全部 PASS（24 PASS / 0 FAIL / 0 BLOCKED / 0 NOT_RUN）。负责人确认 03 按固定菜单复验，09 按迁移时点核实 003 特批修正；开发现场只读，保存与异常场景隔离验证，逐项记录证据，未修改业务代码，服务保持运行。见[执行报告](./reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#summary)。[发布版本 6b6b37b2](https://github.com/acmilan1982/cdc-config-platform/commit/6b6b37b2fb631083be2dac045c35ee7574056ebc) 远端复审为 `CHANGES_REQUIRED`，两项证据已由 R1 补齐并通过复审。 |
| 6 | [SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1](./prompts/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1.md) | 2026-12-28 已完成定向复核：SC-RDAC-12 真实浏览器复测 7 个手输值及 150/450 步进边界，150 减号实测为禁用，初版报告该行已就地勘误并保留原记录；SC-RDAC-17 补充 `ServerConfigServiceImplTest#save_doesNotRelyOnControlConfigOptionsOrJson` 的独立服务层 `BOGUS` 保存拒绝证据。两项维持 PASS，24 项统计与历史 66 项不变；未改业务代码、未重跑全部验收、未启停服务。见 [R1 报告](./reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1/REPORT.md#summary)。[8323828e](https://github.com/acmilan1982/cdc-config-platform/commit/8323828edf6df358e96a0266c2aff1252679f76a) 远端复审 `REVIEW_PASS`，负责人已正式接受。 |
| 建立功能入口 | [SERVER-CONFIG-README-001 · 补建功能 README](./prompts/SERVER-CONFIG-README-001.md) | 已补建功能入口并更新总索引，相对链接已核对。 |

## 当前行为与边界

- **查询与展示**　`GET /api/server-config` 根据 `CDC_SERVER` 中唯一中心端加载 `CDC_SERVER_CONFIG` 和 `CDC_SERVER_CONFIG_CATEGORY`。分类按排序号和分类 ID 排列，空组隐藏，缺失或无效关联归入 OTHER。组内按排序号（空值最后）及主键字符串排序。展示信息由人工在库中维护，见[数据库 §19](./DATABASE.md#sc4-database)。
- **编辑**　按[需求 §21](./REQUIREMENTS.md#sc-redesign)控制权限。003 允许手输 100～500 的整数，步长 100。008 使用 `realtime-batch-enabled-database-types`，至少选择一种。控件定义异常时返回 40212，整页仅显示错误和重试入口。当前值非法时保留原值并允许修正，全部合法后方可保存。
- **跨组操作**　切换分类保留编辑。底栏仅提供“撤销修改”和“保存全部”，撤销恢复最近成功加载的快照。确认框逐项纵向展示原值和新值，取消保留编辑。见[界面 §21](./UI.md#sc4-ui)。
- **提交与失败处理**　`POST /api/server-config/save` 仅提交实际变更的主键及字符串新值，最多 200 项。服务端重查归属、权限、控件及值，只更新 `CONFIG_VALUE`，单事务内任一更新失败整批回滚。无版本锁，页面防重复提交。保存被拒绝时保留编辑，响应不明时不自动重发。成功后重新查询，重载失败锁定编辑，仅重试查询。见[设计 §20](./DESIGN.md#sc4-design)和[接口 §12](./API.md#sc4-api)。
- **验证范围**　专项验收证据包括前后端各 111 项定向测试及 10 项独立后端夹具结果。现场只读，保存和异常场景隔离验证。SC-RDAC-10 使用模拟事务管理器和 mock Mapper，未在真实 Oracle 验证回滚。

## 专项基线导航

| 要了解或调整的内容 | 入口 |
|---|---|
| 功能范围、配置键规则、校验条件 | [需求基线](./REQUIREMENTS.md) |
| 验收标准、已执行用例及证据 | [验收基线](./ACCEPTANCE.md) |
| 加载、编辑、保存及失败处理的完整流程 | [整体设计](./DESIGN.md) |
| 查询和保存的请求、响应与错误码 | [接口契约](./API.md) |
| 配置说明、编辑控件、确认框及交互状态 | [界面设计](./UI.md) |
| 中心端、配置项和分类的读取、关联、可写字段及事务边界 | [数据库设计](./DATABASE.md) |

## 代码入口

| 位置 | 用途 |
|---|---|
| [ServerConfigPage.vue](../../../frontend/src/views/server-config/ServerConfigPage.vue) | 页面展示、配置编辑与保存交互 |
| [ConfigValueEditor.vue](../../../frontend/src/views/server-config/ConfigValueEditor.vue) | 只读值、开关、数字及选项卡片 |
| [SaveConfirmDialog.vue](../../../frontend/src/views/server-config/SaveConfirmDialog.vue) | 两列变更明细、原值与新值纵向对齐 |
| [公共主按钮](../../baseline/primary-button-visual-template/README.md) | 接入方式、视觉状态及后续复用检查 |
| [serverConfig.ts](../../../frontend/src/api/serverConfig.ts) | 前端查询与保存请求 |
| [ServerConfigController.java](../../../backend/src/main/java/com/bsoft/cdcconfig/serverconfig/controller/ServerConfigController.java) | `GET /api/server-config` 和 `POST /api/server-config/save` |
| [ServerConfigServiceImpl.java](../../../backend/src/main/java/com/bsoft/cdcconfig/serverconfig/service/impl/ServerConfigServiceImpl.java) | 服务端加载、校验及事务保存 |
