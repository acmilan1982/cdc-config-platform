# 数据源管理 Feature 入口（README）

## 页面与接口文档入口

[删除旧页面规格](./prompts/DATA-SOURCE-LEGACY-PAGE-REMOVAL-001.md)：已完成。页面规则见[需求](./REQUIREMENTS.md)和[界面设计](./UI.md)，分轮验收见[验收基线](./ACCEPTANCE.md)。

[删除旧接口稿](./prompts/DATA-SOURCE-LEGACY-API-REMOVAL-001.md)：已完成。当前接口契约见[功能 API 基线](./API.md)。

> 本文件是“数据源管理”（`data-source-management`）Feature 的**状态与导航入口**，不承载新的正式结论。
> 正式结论一律以本目录各专门文档为准；本文件与专门文档冲突时，以专门文档为准。
> 文档状态：`APPROVED`（本入口文档本身已随**上一轮**调整基线批准收口；其描述的既有基线（§2.1）为 `APPROVED`。**两组调整基线必须区分，不得笼统合称“本轮调整基线”**：①**上一轮调整基线（§2.2）**= 列表首页选择性接入查询列表页公共组件，`APPROVED`（需求、设计、API、UI 与验收标准定义已批准、已实现），实现状态 `IMPLEMENTED_PENDING_USER_REVIEW`，**正式验收尚未执行、`DS-AC-116~140`（25 条）仍全部 `NOT_RUN`**；②**当前调整基线（§2.3）**= 列表展示全部状态、启用/停用及视觉微调，`APPROVED`、已实现，**`DS-AC-141~182`（42 条）已于 2026-09-20 正式验收执行且全部 `PASS`**，并已于 2026-09-20 由项目负责人**最终验收接受**（实现状态 `IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`）。两组用例状态互相独立、不得合并统计）
> 建立任务：`DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-BASELINE-001`
> 建立日期：2026-09-19
> 批准任务：`DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-APPROVAL-CLOSEOUT-001`
> 批准日期：2026-09-19
> 批准人：项目负责人（用户）
> 批准依据：用户明确回复“批准这轮调整基线”
> 实现任务：`DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-IMPLEMENTATION-001`
> 实现日期：2026-09-19
> 实现状态：`IMPLEMENTED_PENDING_USER_REVIEW`（实现已完成，停在项目负责人页面目测与后续正式验收入口；未置为 `IMPLEMENTED_ACCEPTED`）
>
> **当前调整基线（已批准、已实现、正式验收已执行）**：`DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001`，状态 `APPROVED`（项目负责人 2026-09-19 明确回复“批准本轮调整基线”），已由 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-IMPLEMENTATION-001` 实现，并于 2026-09-20 由 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001` 在真实环境执行正式验收：`DS-AC-141~182`（42 条）`PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`，实现状态 `IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`（项目负责人 2026-09-20 最终验收接受），见 §2.3。本次 `ACCEPTED` **仅适用于当前调整** `DS-REQ-139~177`/`DS-AC-141~182`；该基线**不影响**上方既有基线（§2.1）与上一轮调整基线（§2.2）的已批准状态，**不改变**数据源管理 Feature 整体正式验收状态（既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 仍 `BLOCKED`、上一轮 `DS-AC-116~140` 仍全部 `NOT_RUN`）。
>
> **最新一轮调整基线（已批准、已实现、项目负责人页面目测已通过、正式验收已在本地真实环境执行且 17 条全部 `PASS`、已于 2026-09-20 经项目负责人最终验收接受）**：`DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001`，范围「`CDC_DATA_SOURCE` 新增/修改时间字段维护与列表默认排序」+「新增/编辑主弹窗标签对齐、标签文字样式、密码必填标识与创建/保存按钮视觉」，状态 `APPROVED`（项目负责人已在当前会话明确批准），已由本任务实现：`DS-REQ-178~188`（11 条）、`DS-AC-183~199`（17 条，**已于 2026-09-20 正式验收执行：`PASS=17/FAIL=0/BLOCKED=0/NOT_RUN=0`**），实现状态 `IMPLEMENTED_ACCEPTED`、正式验收执行状态 `EXECUTED_PASSED_LOCAL`、`new_adjustment_acceptance_status=PASS_17_OF_17`、项目负责人页面目测 `PASS`（2026-09-20）、`final_acceptance_status=ACCEPTED`（ChatGPT 从远程 Git 复审证据提交 `935478a...` 结论 `REVIEW_PASS`、`blocking_finding_count=0`，项目负责人据此于 2026-09-20 作出最终验收接受决定），见 §2.4。本次 `ACCEPTED` **严格只适用于 `DS-REQ-178~188`/`DS-AC-183~199` 当前调整**，**不代表**整个数据源管理 Feature 或系统生产可用。该基线**不影响** §2.1/§2.2/§2.3 的已批准与已接受状态，也**不改变**数据源管理 Feature 整体正式验收状态。
>
> **另有列表渲染性能优化（2026-11-13 已合入，未部署；非功能基线调整）**：操作列由每行一个 `el-dropdown` 改为整表唯一共享菜单，提交 `9ed7047`、键盘补丁 `49c968d`；仅减少渲染开销，不改变需求、UI 可见结论或 `DS-AC-*` 验收状态，见 §2.5。

---

## 1. 定位

| 项目 | 值 |
|---|---|
| Feature 中文名称 | 数据源管理 |
| Feature 标识 | `data-source-management` |
| 正式菜单 | 数据源管理（配置管理组） |
| 既有路由 | `/config/data-source`（name `DataSource`） |
| 页面组件 | `frontend/src/views/data-source/DataSourcePage.vue` |
| 后端包 | `com.bsoft.cdcconfig.datasource` |
| 主表 | `CDC_DATA_SOURCE`（主数据源）、`CDC_DATA_SOURCE_EXTEND`（源库到目标库的命名策略） |

“数据源管理”是对源库（`SOURCE`）与目标库（`TARGET`）连接配置进行增、删、改、查维护的**配置管理页面**，不是只读查询监控页。

## 2. 状态分层（必须严格区分，不得合并表述）

### 2.1 既有基线（`APPROVED`）

```text
feature_baseline_status=APPROVED
requirements_status=APPROVED            # DS-REQ-001~115
acceptance_criteria_status=APPROVED     # DS-AC-001~115
design_status=APPROVED                  # DESIGN.md / API.md / UI.md / DATABASE.md
implementation_status=IMPLEMENTED_PENDING_REVIEW
formal_acceptance_status=BLOCKED
feature_existing_acceptance_statistics=PASS_113_FAIL_0_BLOCKED_2_NOT_RUN_0
blocked_cases=DS-AC-104,DS-AC-108
```

- 既有正式验收历史必须原样保留：`PASS=113 / FAIL=0 / BLOCKED=2 / NOT_RUN=0`；`DS-AC-104`（MySQL 远程授权与 Doris 环境未具备）与 `DS-AC-108`（共享 Oracle 开发库无法安全构造“系统完全无数据”空状态）保持既有阻塞。
- 实现状态为 `IMPLEMENTED_PENDING_REVIEW`，**未**置为 `IMPLEMENTED_ACCEPTED`；不得把文档批准当作用例通过证据。

### 2.2 上一轮调整基线（列表首页选择性接入查询列表页公共组件）（`APPROVED`，已实现待目测）

```text
current_adjustment_task=DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-BASELINE-001
current_adjustment_document_status=APPROVED
adjustment_baseline_status=APPROVED
current_adjustment_implementation_status=IMPLEMENTED_PENDING_USER_REVIEW
current_adjustment_acceptance_status=ALL_NOT_RUN
implementation_authorization_status=GRANTED_IN_THIS_TASK
formal_acceptance_execution_status=NOT_RUN
new_adjustment_acceptance_status=ALL_NOT_RUN
```

- 本轮为 `/config/data-source` **第一个主列表页**的“列表首页调整基线”，性质为 `FEATURE_ADJUSTMENT_BASELINE_DRAFT`；已于 2026-09-19 由项目负责人批准（批准链：初版草案提交 `01680ee527b8e35cd4afd84c4789b862d34f7a77` → R1 修订提交 `c3fd460bea64a14ccc7b52a554194a133330e29d` → ChatGPT 远程 Git R1 复审结论 `REVIEW_PASS` → 项目负责人明确回复“批准这轮调整基线”；批准任务 `DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-APPROVAL-CLOSEOUT-001`）。
- 批准只代表需求、设计、API、UI 与验收标准定义正式成立，并随本轮调整基线一并批准 `DATABASE.md §8` 的“本轮无数据库变化声明”，**不代表**已实现、已测试、已验收或生产可用：本轮实现已由 `DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-IMPLEMENTATION-001` 完成（实现状态 `IMPLEMENTED_PENDING_USER_REVIEW`，实现授权 `GRANTED_IN_THIS_TASK`），但本轮新增 `DS-AC-116~140`（25 条）仍全部 `NOT_RUN`（`ALL_NOT_RUN`），正式验收执行状态为 `NOT_RUN`。
- **状态速览（与当前调整严格区分，R1 澄清）**：本节为**上一轮**调整基线，`DS-AC-116~140`（25 条）仍全部 `NOT_RUN`、正式验收执行状态 `NOT_RUN`，实现状态 `IMPLEMENTED_PENDING_USER_REVIEW`；与之相对的**当前**调整基线见 §2.3（`DS-AC-141~182`，42 条已于 2026-09-20 正式验收执行且全部 `PASS`，实现状态 `IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`）。两组状态互相独立、不得合并，也不得用“本轮”笼统指代本节。
- 本轮实现**未修改**公共查询列表组件、三个业务弹窗、其他路由/Feature、依赖或配置，**未修改**数据库对象、SQL 或数据库配置；**未**启动服务；**未**访问数据库 / ZooKeeper / Kafka。
- 下一步为 ChatGPT 从远程 Git 独立复审实现提交，再由项目负责人进行页面目测；此后另行决定是否正式执行 `DS-AC-116~140`。

### 2.3 当前调整基线（`APPROVED`，`IMPLEMENTED_ACCEPTED`，正式验收已执行且最终验收已通过 `PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`，`final_acceptance_status=ACCEPTED`）

```text
new_adjustment_task=DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001
new_adjustment_implementation_task=DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-IMPLEMENTATION-001
new_adjustment_formal_acceptance_task=DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001
adjustment_document_status=APPROVED
adjustment_baseline_status=APPROVED
implementation_status=IMPLEMENTED_ACCEPTED
final_acceptance_status=ACCEPTED
implementation_authorization_status=GRANTED_IN_THIS_TASK
formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL
new_adjustment_acceptance_status=PASS_42_OF_42
```

- 本轮为 `/config/data-source` **第一个主列表页**的调整基线，性质为 `FEATURE_ADJUSTMENT_BASELINE`；范围是「列表展示全部状态、逐行启用/停用、结果区头部与序号列、行高与字体、新增按钮视觉」。
- 新增需求 `DS-REQ-139~177`（39 条）、新增验收 `DS-AC-141~182`（42 条，**已于 2026-09-20 正式验收执行：`PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`**，并经项目负责人 2026-09-20 **最终验收接受** `final_acceptance_status=ACCEPTED`）；详见 [REQUIREMENTS.md](./REQUIREMENTS.md) §23 与 [ACCEPTANCE.md](./ACCEPTANCE.md) §4.17。
- 本轮调整基线已于 2026-09-19 获得项目负责人批准（批准原话“批准本轮调整基线”），并已由 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-IMPLEMENTATION-001` 完成实现（实现授权 `GRANTED_IN_THIS_TASK`）；随后由 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001`（2026-09-20）在真实后端 + 真实 Oracle 开发库 + 真实浏览器 + 受控验收数据（`RUN_TAG=FACC001`）下执行正式验收，42 条全部 `PASS`，实现状态 `IMPLEMENTED_ACCEPTED`。随后 ChatGPT 对远程证据提交 `30e902f7c2c3de62b7a7ff454fa25a4cef74fdfa` 作出正式验收 R1 复审结论 `REVIEW_PASS`（`blocking_finding_count=0`），项目负责人据此于 2026-09-20 作出**最终验收接受**决定（`final_acceptance_status=ACCEPTED`；收口任务 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FINAL-ACCEPTANCE-CLOSEOUT-001`，见 [reports/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FINAL-ACCEPTANCE-CLOSEOUT-001.md](./reports/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FINAL-ACCEPTANCE-CLOSEOUT-001.md)）；接受范围**仅限** `DS-REQ-139~177`/`DS-AC-141~182` 当前调整，被验收业务实现提交 `399cb224...`。
- 本轮正式验收使用的自建数据已按已批准清单精确白名单清理（主表/延伸表残留 `0`），既有 34 条主表与 10 条延伸表记录逐字节与验收前一致；证据与报告见 [reports/](./reports/) 与 `evidence/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001/`。
- §2.1 既有基线状态与既有正式复验统计 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` **逐字保留、未受影响**；上一轮调整验收 `DS-AC-116~140` 仍全部 `NOT_RUN`，**未混入**本轮新验收统计。
- **R1 修订链（2026-09-19）**：ChatGPT 对远程提交 `4ccd6610...` 复审返回 `CHANGES_REQUIRED`（3 类阻塞：`API.md` 引用不存在的需求编号 `DS-REQ-18x`、`disable` 无状态条件 `UPDATE` 与幂等约束冲突、启停失败后刷新列表与并发错误码留待实现期冻结）。本 R1 已定向修订：删除虚构需求引用（改用既有敏感信息保护需求 `DS-REQ-047`/`DS-REQ-107`，并并列 `DS-REQ-169`）；冻结统一启停方案（两个接口均**先读取**原始 `FG_ACTIVE`；**每次非幂等状态变更最多一条带原状态条件的 `UPDATE`**，`NULL` 正确匹配；影响行数 ≠ 1 → `50002` 回滚；并发冲突返回 `50002`；不引入重试/悲观锁/乐观版本/新错误码）；统一失败页面行为（**任何启停失败均不刷新列表**，只有成功才按已应用条件刷新）。详见 [reports/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001-R1.md](./reports/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001-R1.md)。R1 后本轮状态仍为 `DRAFT_PENDING_USER_REVIEW`、`NOT_STARTED`、`NOT_GRANTED_IN_THIS_TASK`、`ALL_NOT_RUN`——**未**获批准、**未**授权实现、**未**执行验收（该状态已被下方批准收口取代）。
- **R2 修订链（2026-09-19）**：ChatGPT 对远程 R1 提交 `c4e1048...` 复审仍返回 `CHANGES_REQUIRED`（唯一阻塞，位于 `DATABASE.md §9.2` 的两处关联表述错误）。本 R2 只做该处的极小修订：**停用**异常状态不再统一写成 `FG_ACTIVE IS NULL`，改为按 §9.3 的 NULL-safe 原状态匹配条件执行（`NULL` 用 `FG_ACTIVE IS NULL`，`'X'` 等**非空异常值**用 `FG_ACTIVE=:observedStatus`）；并把 `40250` 的适用范围收窄为**仅 `enable` 遇异常状态**，`disable` 遇异常状态**不**返回 `40250`，而是按原状态条件归一化为 `'0'`。R1 对总体方案的修订（先读、幂等不写、条件 `UPDATE`、并发 `50002`、失败不刷新）**继续有效**。详见 [reports/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001-R2.md](./reports/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001-R2.md)。R2 修订后本轮状态为 `DRAFT_PENDING_USER_REVIEW`、`NOT_STARTED`、`NOT_GRANTED_IN_THIS_TASK`、`ALL_NOT_RUN`（该状态已被下方批准收口取代）。
- **批准链（2026-09-19）**：初版草案提交 `4ccd6610...` → R1 修订提交 `c4e1048...` → R2 极小修订提交 `aa906c0...` → ChatGPT 从远程 Git 复审 R2 提交 `aa906c0...` 结论 `REVIEW_PASS`（`blocking_finding_count=0`）→ 项目负责人 2026-09-19 明确回复“批准本轮调整基线” → 批准收口任务 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-APPROVAL-CLOSEOUT-001`。批准对象为经初版、R1、R2 修订并由 ChatGPT 远程复审通过的**当前**调整基线，**非仅初版**；批准**不代表**已实现、已测试、已验收或生产可用，后续实现须**另行**授权并使用独立任务（该实现授权已由 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-IMPLEMENTATION-001` 取得并完成实现）。当前分层状态：`adjustment_document_status=APPROVED`、`adjustment_baseline_status=APPROVED`、`implementation_status=IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`、`implementation_authorization_status=GRANTED_IN_THIS_TASK`、`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL`、`new_adjustment_acceptance_status=PASS_42_OF_42`。

### 2.4 最新一轮调整基线（新增/修改时间字段维护、列表默认排序与主弹窗表单视觉调整）（`APPROVED`，`IMPLEMENTED_ACCEPTED`，正式验收已在本地真实环境执行且 17 条全部 `PASS`，`final_acceptance_status=ACCEPTED`）

```text
latest_adjustment_task=DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001
latest_adjustment_formal_acceptance_task=DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001
latest_adjustment_final_acceptance_closeout_task=DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FINAL-ACCEPTANCE-CLOSEOUT-001
adjustment_document_status=APPROVED
adjustment_baseline_status=APPROVED
implementation_status=IMPLEMENTED_ACCEPTED
implementation_authorization_status=GRANTED_IN_THIS_TASK
formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL
new_adjustment_acceptance_status=PASS_17_OF_17
final_acceptance_status=ACCEPTED
accepted_scope=DS-REQ-178~188 / DS-AC-183~199
accepted_business_implementation_commit=55e6273b74182c408e36b75e09ad21819f33d3e2
formal_acceptance_evidence_commit=935478a0966d2ec6fe157c3494d813427b1e05ff
chatgpt_remote_formal_acceptance_review=REVIEW_PASS
blocking_finding_count=0
project_owner_final_acceptance_date=2026-09-20
project_owner_visual_review_status=PASS
create_function_visual_review_status=PASS
edit_function_visual_review_status=PASS
password_false_required_defect_status=FIXED_CONFIRMED
chatgpt_remote_r1_code_review_status=REVIEW_PASS
chatgpt_remote_r1_overall_review_status=CHANGES_REQUIRED_DOCUMENTATION_ONLY
chatgpt_remote_r1_blocking_finding_count=1_RESOLVED_BY_R2
```

- 本轮为 `/config/data-source` 的调整基线，性质为 `APPROVED_FEATURE_ADJUSTMENT_IMPLEMENTATION`；范围是「`CDC_DATA_SOURCE` 新增/修改时间字段维护与列表默认排序」+「新增/编辑主弹窗标签对齐、标签文字样式、密码必填标识与创建/保存按钮视觉」。
- 新增需求 `DS-REQ-178~188`（11 条）、新增验收 `DS-AC-183~199`（17 条，**已于 2026-09-20 正式验收执行：`PASS=17/FAIL=0/BLOCKED=0/NOT_RUN=0`**）；详见 [REQUIREMENTS.md](./REQUIREMENTS.md) §24 与 [ACCEPTANCE.md](./ACCEPTANCE.md) §4.18。
- 本方案已由项目负责人在当前会话**明确批准**；实现已由 `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001` 完成（`implementation_authorization_status=GRANTED_IN_THIS_TASK`），实现状态为 `IMPLEMENTED_ACCEPTED`（**不是**已不准确的 `IMPLEMENTED_PENDING_USER_REVIEW`——项目负责人 2026-09-20 已完成页面目测/功能复测并通过，并在正式验收执行后作出最终验收接受决定）。被最终接受的业务实现提交为 `55e6273b74182c408e36b75e09ad21819f33d3e2`（完整实现链 `807a5a58... → 55e6273b...`；`807a5a58...` 为初始实现提交，存在已修复的密码误报必填缺陷，**不得**单独记作最终被接受实现）。
- **正式验收已在本地真实环境执行（2026-09-20）**：由 `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001` 在独立干净工作树（运行源 `db1cfda7...`）于真实后端 + 真实 Oracle 开发库 + 真实浏览器 + 受控验收数据（`RUN_TAG=FACC002`）下端到端执行，`DS-AC-183~199`（17 条）`PASS=17/FAIL=0/BLOCKED=0/NOT_RUN=0`；`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL`、`new_adjustment_acceptance_status=PASS_17_OF_17`。证据与报告见 [reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001.md](./reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001.md) 与 `evidence/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001/`。
- **状态速览（与 §2.2、§2.3 严格区分）**：本节为**最新一轮**调整基线，`DS-AC-183~199`（17 条）已全部 `PASS`、正式验收执行状态 `EXECUTED_PASSED_LOCAL`、`final_acceptance_status=ACCEPTED`（项目负责人 2026-09-20 最终验收接受）；§2.3（`DS-AC-141~182`，42 条 `PASS`、`IMPLEMENTED_ACCEPTED`）与 §2.2（`DS-AC-116~140`，25 条全部 `NOT_RUN`）状态**均未改变**。三组状态互相独立、不得合并，也不得用“本轮”笼统指代。本次 `ACCEPTED` **严格只适用于** `DS-REQ-178~188`/`DS-AC-183~199` 当前调整，**不代表**数据源管理 Feature 整体正式验收状态或系统生产可用。
- 本轮**零 DDL**、**零存量数据清洗**、**零新增索引**；排序语义替换不要求任何存量回填；**未访问**数据库 / ZooKeeper / Kafka / 业务源库 / 目标库；**未修改**公共查询列表组件、其他路由/Feature、依赖或配置。
- 正式验收复审链（2026-09-20）：ChatGPT 已从远程 Git 对本轮正式验收证据提交 `935478a0966d2ec6fe157c3494d813427b1e05ff` 完成正式验收复审，结论 `REVIEW_PASS`、`blocking_finding_count=0`、`nonblocking_finding_count=2`、`project_owner_final_acceptance_recommendation=ACCEPT`；项目负责人据此于 2026-09-20 作出**最终验收接受**决定，本组调整收口为 `IMPLEMENTED_ACCEPTED`/`final_acceptance_status=ACCEPTED`（收口任务 `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FINAL-ACCEPTANCE-CLOSEOUT-001`）。被接受的业务实现提交为 `55e6273b...`，正式验收证据提交为 `935478a...`。
- **项目负责人页面目测（2026-09-20，已通过）**：`project_owner_visual_review_status=PASS`、`create_function_visual_review_status=PASS`、`edit_function_visual_review_status=PASS`、`password_false_required_defect_status=FIXED_CONFIRMED`。
  - **过程**：项目负责人先于真实页面目测新增数据源弹窗时发现问题——密码**已填写**，点击“创建”仍被前端拦截，密码下方显示英文 `password is required`（`project_owner_visual_review_status=FAILED_FOUND_DEFECT_THEN_R1_FIXED_PENDING_RETEST`）。该缺陷已由 R1 定向修复（`DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R1`，详见 [UI.md](./UI.md) §13.3、§14.2、[DESIGN.md](./DESIGN.md) §15.5 与 `reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R1.md`），R2 已同步 `DESIGN.md` §15.4/§15.5 与最终代码的一致性。
  - **复测依据**：项目负责人于 2026-09-20 使用 R1 运行页面完成复测后明确回复“我试了，新增修改都没有问题了。”。据此记录新增与编辑功能目测均 `PASS`，密码误报必填缺陷状态 `FIXED_CONFIRMED`。
  - **边界**：`PASS` **仅**代表本轮项目负责人页面目测/功能复测通过，**不等于**正式验收执行（该目测时点 `DS-AC-183~199` 17 条**仍全部** `NOT_RUN`；其后已由 `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001` 于 2026-09-20 正式验收执行，17 条全部 `PASS`）。
- 本轮状态边界：`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL` 为**本地真实环境执行**结果（`PASS=17/FAIL=0/BLOCKED=0/NOT_RUN=0`，`new_adjustment_acceptance_status=PASS_17_OF_17`）——该分层值**逐字保留**，不得改写成模糊的 `PASS`。本轮已由项目负责人于 2026-09-20 作出最终验收接受决定，故实现状态置为 `IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`。该 `ACCEPTED` **严格只适用于** `DS-REQ-178~188`/`DS-AC-183~199` 当前调整，**不代表**数据源管理 Feature 整体正式验收状态（仍为既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`）或系统生产可用。
- **R2 文档纠偏（2026-09-20）**：ChatGPT 从远程 Git 复审 R1 提交 `55e6273b...` 结论为 `code_review_status=REVIEW_PASS`、`overall_review_status=CHANGES_REQUIRED`、`blocking_finding_count=1`（唯一阻塞 `DESIGN_DOCUMENT_INCONSISTENCY`：`DESIGN.md` §15.4/§15.5 残留已废止的旧方案）。已由 `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R2` 定向修订 `DESIGN.md` §15.4/§15.5 与本节状态块（纯文档，详见 [DESIGN.md](./DESIGN.md) §16.2 与 `reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R2.md`）。
- **残余状态已由 R3 统一（2026-09-20）**：R2 因授权范围仅含 `DESIGN.md`/`README.md`/`UI.md`/`ACCEPTANCE.md`，`REQUIREMENTS.md` §24、`API.md` §13、`DATABASE.md` §11 的 `implementation_status` 当时仍为 `IMPLEMENTED_PENDING_USER_REVIEW`。该残留已由 `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R3` 定向统一为 `IMPLEMENTED_PENDING_FORMAL_ACCEPTANCE`（详见下方 §5 变更记录与 `reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R3.md`）；七份核心文档对最新一轮调整的**当前状态**现已一致。上一轮（§2.2）的 `IMPLEMENTED_PENDING_USER_REVIEW` 属**另一组基线**的历史与当前状态，**未**被本次统一改动。

### 2.5 列表渲染性能优化（已合入，未部署；非功能基线调整）

```text
list_render_performance_status=MERGED_NOT_DEPLOYED
performance_commit=9ed70474b2c214b972468dd6b0fc932138ba8161
keyboard_followup_commit=49c968dc2021f712af9f7458bd94a77e6fff42c0
merged_origin_develop=49c968dc2021f712af9f7458bd94a77e6fff42c0
merged_date=2026-11-13
measured_rows=273
owner_windows_visual_feedback=PASS_SPEED_EXPECTED
optimization_formal_acceptance_execution_status=NOT_EXECUTED
```

- **变更**：操作列由每行一个 `el-dropdown`（273 个实例）改为页面级唯一共享下拉，用 `virtual-triggering` + `virtual-ref` 绑定被点击行；行内保留原“更多”文字触发器、`role=button`、`tabindex=0` 与 Enter/Space/ArrowDown 键盘入口。菜单项、顺序、禁用条件、确认框和命令分发保持不变；查询、启停、删除后的重载及切换行先关闭并重绑菜单，命令按 `dataSourceId` 回查当前行。
- **键盘补丁**：`49c968d` 在菜单内 Tab/Shift+Tab 时收起共享菜单，并把焦点交给触发行的后/前一个可聚焦项；Esc 仍回触发器；另补“切行后执行菜单命令只作用于新行”回归用例。该实现依赖 Element Plus 内部事件 `focus-trap.focus-after-released`，升级依赖时需回归。
- **测试与构建**：`dataSource.spec.ts` 116/116（`9ed7047`）、117/117（`49c968d`）；前端构建（含类型检查）成功。
- **性能**：服务端无头 Chrome 生产构建对照、1280×800、禁用缓存、基线与候选交替各 6 次；口径为“点击标记 → API responseEnd → 273 行可见且无 loading mask → 2 帧 rAF”，属**代理指标，非 Windows 真机毫秒**。首次进入 painted 中位 3974 → 1342 ms、最长长任务 3302 → 567 ms；二次进入 3635 → 1237 ms；查询刷新 1568 → 1068 ms；API 仅 20–68 ms。DOM 节点 12,558 → 8,482，每行下拉 273 → 1。键盘补丁**未重测**性能。
- **验收**：负责人 2026-11-12 在 Windows Chrome 试用候选版，确认响应速度达到预期；未采集精确毫秒。该反馈为体验验收，**未**因本优化新增或执行 `DS-AC-*` 正式验收（`optimization_formal_acceptance_execution_status=NOT_EXECUTED`），不改变 §2.1–§2.4 任何状态。
- **合入与边界**：`9ed7047` + `49c968d` 于 2026-11-13 以普通快进推送进入 `origin/develop`；**未部署**、未重启或停止服务、未写数据库/ZooKeeper。证据为数据源列表渲染交接、复审、补丁与合入记录（`README.md`、`REVIEW-001.md`、`FOLLOWUP-001.md`、`MERGE-001.md`），本轮交付报告列出所在目录。
- **复用参考**：整表共享行操作菜单的适用判断、复用验证清单与两页差异见 [`docs/baseline/list-management-page-template/README.md`](../../baseline/list-management-page-template/README.md) §12。

### 2.6 页面级视觉收口：水平三点入口与主列表单行高亮（已人工验收，本地候选）

```text
page_visual_closeout_task=DATA-SOURCE-ROW-SELECTION-4175-ACCEPTANCE-CLOSEOUT-001
page_visual_closeout_date=2026-11-23
three_dot_entry_status=ADOPTED_OWNER_ACCEPTED
single_row_highlight_status=ADOPTED_OWNER_ACCEPTED
accepted_preview=http://192.168.174.70:4175/config/data-source
windows_acceptance_status=PASS_OPERATIONAL_NO_MS
server_proxy_metric_status=RECORDED_SEPARATELY
reacceptance_required=NO
merge_status=NOT_PERFORMED
push_status=NOT_PERFORMED
```

- **页面级事实（两项）**：① 操作列唯一行操作入口由文字“更多”改为**水平三点**，保留原菜单项、顺序、禁用条件、点击区域、键盘打开与读屏“更多操作”名称；② 主列表显式采用公共**单行高亮**（`.lt-main-table` + `.lt-row-highlight` + 行级 `.lt-row-highlight__row`），单击固定一行、再点取消、点他行转移、双击编辑；查询/刷新清除高亮；普通列与固定操作列同色。
- **人工验收（2026-11-23，Windows Chrome）**：项目负责人在生产构建候选 `http://192.168.174.70:4175/config/data-source` 实际操作复验——首次选中/跨行切换/再次单击取消高亮一致；横向滚动高亮一致、查询后旧高亮清除；A 行选中时打开 B 行三点菜单仍操作 B，删除确认后取消、双击打开对应行编辑框。三项均无问题，记为该项目候选**人工验收通过**；Windows 未采集毫秒值。
- **性能依据（服务器无头 Chromium 代理指标，单独记录）**：数据源 273×10，首次选中 class 中位 385.8 → 0.6 ms、A→B 切换 367.8 → 0.6 ms、取消端到端 596.6 → 261.5 ms（约 260 ms 窗口外额外 336.6 → 1.5 ms）；探针页 97×6 数值与 250 ms 渐显保留。该指标**不是** Windows 实际帧时延。
- **收口与边界**：优化提交为 `526f33b74addd9ea237bc8806e79aa111d6bced8`（候选分支 `ui/data-source-row-action-ellipsis`，基于远端 `develop@4eac2b9`）；见报告 [`reports/DATA-SOURCE-ROW-SELECTION-4175-ACCEPTANCE-CLOSEOUT-001.md`](./reports/DATA-SOURCE-ROW-SELECTION-4175-ACCEPTANCE-CLOSEOUT-001.md)。**未合入、未推送、未部署**；不改变 §2.1–§2.5 及既有 `DS-AC-*` 正式验收统计；新增/编辑主弹窗接入 `ced-dialog` 另立任务。

### 2.7 新增／编辑主弹窗接入公共 `ced-dialog` 视觉模板（已人工验收，本地候选）

```text
ced_dialog_adoption_task=DATA-SOURCE-CREATE-EDIT-DIALOG-CED-ADOPTION-001
ced_dialog_visual_acceptance_closeout_task=DATA-SOURCE-CED-DIALOG-VISUAL-ACCEPTANCE-CLOSEOUT-001
ced_dialog_adoption_date=2026-11-25
ced_dialog_adoption_baseline_commit=bf5d32e500ee41f4beb660a0ddd6b72abbffd906
ced_dialog_adoption_implementation_commit=5738b0f31fe1d69b70e9427d6b12bf724e0bb9d8
ced_dialog_adoption_implementation_status=IMPLEMENTED_LOCAL_CANDIDATE
ced_dialog_adoption_remote_review_status=PENDING_REMOTE_REVIEW
ced_dialog_adoption_preview=http://192.168.174.70:5200/config/data-source
ced_dialog_adoption_owner_visual_acceptance_status=PASS
ced_dialog_adoption_owner_visual_acceptance_date=2026-11-25
ced_dialog_adoption_owner_visual_acceptance_scope=CREATE_EDIT_MAIN_DIALOG_VISUAL_AND_FORM_INTERACTION_ONLY
ced_dialog_adoption_backend_verification_status=NOT_EXECUTED_REAL_BACKEND_UNAVAILABLE
ced_dialog_adoption_existing_formal_acceptance_status=UNCHANGED
merge_status=NOT_PERFORMED
push_status=NOT_PERFORMED
```

- **接入事实**：新增／编辑主弹窗根元素由 `<el-dialog class="editor-dialog" width="620px">` 改为 `class="editor-dialog ced-dialog"`（保留 `editor-dialog` 供拖拽绑定与既有选择器）；密码表单项的必填星号局部类换为公共 `ced-required-mark`；提交按钮在保留 `editor-submit-button` 的同时挂公共 `ced-submit`。页面移除了私有的标签排版（`:deep(.editor-dialog .el-form-item__label)`）、密码星号伪元素与提交按钮常态／悬停／激活色序，改由公共模板 `frontend/src/styles/dialog/create-edit-dialog-visual.css` 单一提供视觉来源。**业务行为、字段集合与顺序、校验规则、请求时序、密码掩码、拖拽与子弹窗均不变**。
- **页面级布局例外（照旧保留）**：本页为 Element Plus `el-form`，标签列宽仍由 `label-width="120px"`／`label-position="right"` 承载，**不消费**标签列宽／间距令牌；“测试连接”按钮 `.test-bar { padding-left: 120px; }` 与全局 `.form-error`（`role="alert"`）保留；弹窗宽度 `620px` 不变，另声明 Feature 令牌 `--ced-dialog-safety-inset: 48px` 以启用公共 `max-width: calc(100vw - var(--ced-dialog-safety-inset))`。
- **人工验收（2026-11-25）**：项目负责人在 `http://192.168.174.70:5200/config/data-source` 试用并明确确认三项均符合预期：① 新增主弹窗标签、密码星号、黑色「创建」按钮与「测试连接」对齐符合预期，空表单校验提示符合预期；② 双击打开的编辑主弹窗回填与密码掩码符合预期，取消与窗口内操作符合预期；③ 从行尾三点打开的相关子弹窗（业务属性、目标库命名策略）维持原有视觉。记为该项目候选**人工视觉及表单交互验收通过**（`ced_dialog_adoption_owner_visual_acceptance_status=PASS`），**非**正式验收，**不**改变任何 `DS-AC-*` 状态。
- **验证分层（如实记录）**：预览使用只读 API 测试替身（GET 返回两条样例数据，所有非 GET 返回错误码 `50000`、不写任何库）。真实后端因开发 Oracle（`192.168.174.65:1521`）连接被拒未启动，**真实保存与真实连接测试仍未执行**（`ced_dialog_adoption_backend_verification_status=NOT_EXECUTED_REAL_BACKEND_UNAVAILABLE`）。候选实现阶段的**既有证据**为：定向测试 333 项通过、前端构建成功、Chrome 核对（`verify-results.json`：`el-dialog editor-dialog ced-dialog`、标签 `14px/500/#3f3f46` 右对齐 `120px`、提交按钮 `#09090b`／圆角 `6px`、密码 `ced-required-mark` 且无 `required` 属性、`max-width` 按 48px 动态生效、取消／测试连接保持白底、六个空字段中文提示），该证据为**候选实现阶段**的既有记录，本收口任务未重跑。
- **收口与边界**：候选提交 `5738b0f31fe1d69b70e9427d6b12bf724e0bb9d8` 基于远端 `develop@bf5d32e`，**可快进**；见报告 [`reports/DATA-SOURCE-CED-DIALOG-VISUAL-ACCEPTANCE-CLOSEOUT-001.md`](./reports/DATA-SOURCE-CED-DIALOG-VISUAL-ACCEPTANCE-CLOSEOUT-001.md) 与模板侧 [`docs/baseline/create-edit-dialog-visual-template/MIGRATION.md`](../../baseline/create-edit-dialog-visual-template/MIGRATION.md)。**未合入、未推送、未部署**；不改变 §2.1–§2.6 的状态、既有 `DS-AC-*` 正式验收统计或 Feature 整体正式验收状态。

## 3. 文档导航

| 文档 | 职责 | 当前状态 |
|---|---|---|
| [REQUIREMENTS.md](./REQUIREMENTS.md) | 需求基线；§22 为上一轮调整基线需求 `DS-REQ-116~138`；§23 为当前调整基线需求 `DS-REQ-139~177`；§24 为最新一轮调整基线需求 `DS-REQ-178~188` | 既有 `APPROVED`；§22 `APPROVED`，实现状态 `IMPLEMENTED_PENDING_USER_REVIEW`；§23 `APPROVED`，`IMPLEMENTED_ACCEPTED`；§24 `APPROVED`，`IMPLEMENTED_ACCEPTED`（`final_acceptance_status=ACCEPTED`） |
| [ACCEPTANCE.md](./ACCEPTANCE.md) | 验收基线；§4.16 为上一轮调整基线用例 `DS-AC-116~140`；§4.17 为当前调整基线验收标准 `DS-AC-141~182`；§4.18 为最新一轮调整基线验收标准 `DS-AC-183~199` | 既有 `APPROVED`；§4.16 `APPROVED`，全部 `NOT_RUN`；§4.17 `APPROVED`，42 条已正式验收执行：`PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`；§4.18 `APPROVED`，17 条已正式验收执行：`PASS=17/FAIL=0/BLOCKED=0/NOT_RUN=0` |
| [DESIGN.md](./DESIGN.md) | 设计基线；§11 为上一轮调整基线设计；§13 为当前调整基线设计；§15 为最新一轮调整基线设计 | 既有 `APPROVED`；§11 `APPROVED`；§13 `APPROVED`；§15 `APPROVED` |
| [API.md](./API.md) | API 设计基线；§9 为上一轮角色查询参数；§11 为当前启停接口与列表状态字段；§13 为最新一轮时间字段与排序的接口影响 | 既有 `APPROVED`；§9 `APPROVED`，实现状态 `IMPLEMENTED_PENDING_USER_REVIEW`；§11 `APPROVED`，`IMPLEMENTED_ACCEPTED`；§13 `APPROVED`，`IMPLEMENTED_ACCEPTED`（`final_acceptance_status=ACCEPTED`） |
| [UI.md](./UI.md) | UI 设计基线；§10 为上一轮列表首页设计；§11 为当前列表全部状态与启停视觉微调；§13 为最新一轮新增/编辑主弹窗表单视觉调整 | 既有 `APPROVED`；§10 `APPROVED`；§11 `APPROVED`；§13 `APPROVED`，`IMPLEMENTED_ACCEPTED`（`final_acceptance_status=ACCEPTED`） |
| [DATABASE.md](./DATABASE.md) | 数据库设计基线；§8 为上一轮无数据库变化声明；§9 为当前无数据库变化声明；§11 为最新一轮时间字段与排序的数据库变化声明 | 既有 `APPROVED`；§8 `APPROVED`，实现状态 `IMPLEMENTED_PENDING_USER_REVIEW`；§9 `APPROVED`，`IMPLEMENTED_ACCEPTED`；§11 `APPROVED`，实现后无数据库变化，`IMPLEMENTED_ACCEPTED`（`final_acceptance_status=ACCEPTED`） |
| [reports/](./reports/) | 执行 / 验收 / 复审报告 | 按各报告自身状态 |

项目级模板入口：[`docs/baseline/query-list-page-template/`](../../baseline/query-list-page-template/README.md)（迁移授权与逐页边界见该目录 `MIGRATION.md`）。

**当前调整基线（§2.3，`APPROVED`）对应章节**：[REQUIREMENTS.md](./REQUIREMENTS.md) §23（`DS-REQ-139~177`）、[ACCEPTANCE.md](./ACCEPTANCE.md) §4.17（`DS-AC-141~182`）、[DESIGN.md](./DESIGN.md) §13、[API.md](./API.md) §11、[UI.md](./UI.md) §11、[DATABASE.md](./DATABASE.md) §9，均已随当前调整基线批准为 `APPROVED` 并已实现（实现状态 `IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`），42 条用例已于 2026-09-20 正式验收执行且全部 `PASS`，并经项目负责人最终验收接受。上表“当前状态”列中既有基线（§2.1）与上一轮调整基线（§2.2）的状态未因当前调整基线的批准、实现、正式验收执行与最终验收接受而改变。

**最新一轮调整基线（§2.4，`APPROVED`，`IMPLEMENTED_ACCEPTED`，`final_acceptance_status=ACCEPTED`）对应章节**：[REQUIREMENTS.md](./REQUIREMENTS.md) §24（`DS-REQ-178~188`）、[ACCEPTANCE.md](./ACCEPTANCE.md) §4.18（`DS-AC-183~199`，17 条已于 2026-09-20 正式验收执行且全部 `PASS`）、[DESIGN.md](./DESIGN.md) §15、[API.md](./API.md) §13、[UI.md](./UI.md) §13、[DATABASE.md](./DATABASE.md) §11，均已随本轮调整基线批准为 `APPROVED` 并已实现（实现状态 `IMPLEMENTED_ACCEPTED`，正式验收执行状态 `EXECUTED_PASSED_LOCAL`、`new_adjustment_acceptance_status=PASS_17_OF_17`，项目负责人 2026-09-20 页面目测 `PASS`，ChatGPT 远程正式验收复审 `REVIEW_PASS`、`blocking_finding_count=0`，项目负责人 2026-09-20 最终验收接受 `final_acceptance_status=ACCEPTED`）。本次 `ACCEPTED` **严格只适用于** `DS-REQ-178~188`/`DS-AC-183~199` 当前调整，**不代表**数据源管理 Feature 整体正式验收状态或系统生产可用。上表“当前状态”列中既有基线（§2.1）、上一轮调整基线（§2.2）与当前调整基线（§2.3）的状态未因本轮的批准、实现、正式验收执行与最终验收接受而改变。

## 4. 上一轮调整的关键边界（速览，详版见各专门文档）

> 本节描述**上一轮**调整基线（`DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-BASELINE-001`，§2.2）的边界。**当前已批准**调整基线（§2.3）对其中**两条**作出**局部替代**，声明如下。

- **范围**：只调整 `/config/data-source` 第一个主列表页。新增/编辑数据源弹窗、业务属性弹窗、目标库命名策略弹窗及其内部表单/列表、测试连接行为、删除确认框、其他路由与其他 Feature **均不变**。
- **选择性接入公共组件**：`QueryListPageShell`（标题与说明）、`QueryListQueryPanel`（查询条件容器）、`QueryListActions`（查询 / 重置）、`QueryListResultPanel`（结果卡片，保留固定结构“头部 → 固定错误槽 → 固定分隔线 → `body`”；固定错误槽承载 `loadError` 的 `el-alert`，`toolbar` 槽承载“新增数据源”，`body` 槽承载 Feature 自有表格与行操作）。
- **不接入**：`QueryListRefreshToolbar`；稳定滚动条槽不自动启用。
- **不分页**：前后端继续不使用分页参数或分页交互（`DS-REQ-005` 保持）。
- **Tooltip 保留**：既有 `show-overflow-tooltip` 行为不得删除、弱化或改变。
- **编辑入口**：移除每行可见“编辑”按钮，编辑只保留双击行；页面不得显示“双击数据行可编辑”提示文案。
- **操作列**：只保留一个带文字的“更多”下拉；源库行菜单为“目标库命名策略 / 分隔线 / 红色危险项 删除”，目标库行菜单为“业务属性 / 分隔线 / 红色危险项 删除”；菜单不含“编辑”。
- **角色查询**：新增“角色”`el-select` 单选下拉框（选项顺序与文本：全部 / 源库 / 目标库，绑定值：空值 / `SOURCE` / `TARGET`），默认“全部”，宽度 `140px`；过滤使用规范化代码，不使用中文展示值，前端不静默纠正非法值。
- **重置语义**：保持既有 `DS-REQ-009`“重置后立即恢复全部有效记录”；不得套用模板默认“重置不查询”。

> **局部替代声明（本轮已批准调整基线 §2.3 对上一轮 §4 的替代）**：
> 1. **重置语义**：上条“保持既有 `DS-REQ-009`‘重置后立即恢复全部有效记录’；不得套用模板默认‘重置不查询’”被 `DS-REQ-139`/`DS-REQ-140` **局部替代**。替代后当前有效结论为：**重置只恢复查询控件缺省值（三个文本条件清空、角色恢复“全部”），零请求；不改变当前表格、结果总数、错误展示与已应用条件；只在用户点击“查询”时才发起查询**。被替代的仅是“重置即发起查询”的部分；`DS-REQ-009`/`DS-REQ-127` 关于“重置清空三个文本条件、角色恢复‘全部’”的控件清空结论**继续有效**。
> 2. **结果区头部**：上一轮“结果区头部左侧为‘数据源列表’与当前结果数量”被 `DS-REQ-141` **局部替代**；替代后**只显示 `共 n 条`**。`DS-REQ-123` 关于“保留 `QueryListResultPanel` 固定结构（头部 → 固定错误槽 → 固定分隔线 → `body`）”“`loadError` 映射固定错误槽”“不增加双击提示行或其他辅助说明行”的结论**继续有效**。
> 3. **操作列菜单**：上一轮“源库行菜单为‘目标库命名策略 / 分隔线 / 红色危险项 删除’、目标库行菜单为‘业务属性 / 分隔线 / 红色危险项 删除’”被 `DS-REQ-163`~`DS-REQ-167` **局部替代**：在既有业务入口与红色“删除”之间**插入**一个状态相关的启用/停用项，并把异常行的菜单收敛为只有用于归一化的“停用”。业务入口、删除为最后一项且红色危险、菜单不含“编辑”等结论**继续有效**。
> 本节其余边界（范围、公共组件接入、不接入刷新工具栏、不分页、Tooltip 保留、编辑入口只保留双击、“更多”下拉为唯一操作入口、角色查询 `el-select` 单选 `140px`）**不被替代，继续有效**。本轮已批准调整基线其余结论见 §2.3 与各专门文档。

## 5. 变更记录

| 日期 | 变更 | 依据 |
|---|---|---|
| 2026-09-19 | 创建本 Feature 入口文档（此前该 Feature 无 `README.md`）：建立状态分层、文档导航与本轮调整边界速览；本轮调整草案为 `DRAFT_PENDING_USER_REVIEW` / `NOT_STARTED` / 验收全部 `NOT_RUN`；既有基线状态与 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 逐字保留 | `DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-BASELINE-001`（列表首页调整基线草案；纯文档任务） |
| 2026-09-19 | R1 定向修订（ChatGPT 远程独立复审四项问题）：§4 速览同步——结果卡片补充“固定结构（头部 → 固定错误槽 → 固定分隔线 → `body`）”与 `loadError` 的错误槽承载；“角色查询”由“单选”改为 `el-select` 单选下拉框并补充选项顺序、绑定值与 `140px` 宽度、前端不静默纠正非法值。§2 状态分层、§3 文档导航与既有验收统计未修改 | `DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-BASELINE-001-R1`（ChatGPT 远程复审定向修订；纯文档任务） |
| 2026-09-19 | 本轮调整基线批准收口：本入口文档状态由 `DRAFT_PENDING_USER_REVIEW` 收口为 `APPROVED`，新增批准任务/批准日期/批准人/批准依据元数据；§2.2 由“本轮调整草案（`DRAFT_PENDING_USER_REVIEW`，未实现）”改为“本轮调整基线（`APPROVED`，未实现）”（`current_adjustment_document_status=APPROVED`，其余分层状态 `NOT_STARTED`/`ALL_NOT_RUN`/`NOT_GRANTED_IN_THIS_TASK` 不变）；§3 文档导航表六行的本轮状态统一改为 `APPROVED`；记录批准链（初版草案提交 `01680ee5...` → R1 修订提交 `c3fd460b...` → ChatGPT 远程 Git R1 复审 `REVIEW_PASS` → 项目负责人 2026-09-19 明确回复“批准这轮调整基线”）；§2.1 既有基线状态与 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；未修改业务代码/测试/依赖/配置/SQL，未访问数据库/ZK/Kafka，未启动服务 | `DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-APPROVAL-CLOSEOUT-001`（项目负责人批准驱动的调整基线批准收口；纯文档任务） |
| 2026-09-19 | **R1 勘误修订**：ChatGPT 从远程 Git 复审上一批准收口提交后返回 `CHANGES_REQUIRED`（唯一阻塞）：上一批准收口**遗漏** `DATABASE.md §8`（本轮无数据库变化声明）的状态收口，其标题仍为 `DRAFT_PENDING_USER_REVIEW`。该遗漏源于上一份批准收口提示词的**范围排除错误**，非上一 Agent 未执行。本 R1 将 `DATABASE.md §8` 收口为 `APPROVED`，并同步本入口 §3 文档导航 `DATABASE.md` 行当前状态为“§8 `APPROVED`（本轮无数据库变化声明）”、§2.2 批准范围补充“`DATABASE.md §8` 本轮无数据库变化声明”。§2.1 既有基线状态、§2.2 分层状态（`NOT_STARTED`/`ALL_NOT_RUN`/`NOT_GRANTED_IN_THIS_TASK`）、历史统计 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与两个 `BLOCKED` 逐字保留；未修改业务代码/测试/依赖/配置/SQL，未访问数据库/ZK/Kafka，未启动服务 | `DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-APPROVAL-CLOSEOUT-001-R1`（ChatGPT 批准收口复审 `CHANGES_REQUIRED` 定向修订；纯文档任务） |
| 2026-09-19 | 本轮调整实现状态回写：§2.2 由“本轮调整基线（`APPROVED`，未实现）”改为“（`APPROVED`，已实现待目测）”，分层状态由 `current_adjustment_implementation_status=NOT_STARTED`/`implementation_authorization_status=NOT_GRANTED_IN_THIS_TASK` 更新为 `IMPLEMENTED_PENDING_USER_REVIEW`/`GRANTED_IN_THIS_TASK`，并按统一状态补充 `adjustment_baseline_status=APPROVED`、`formal_acceptance_execution_status=NOT_RUN`、`new_adjustment_acceptance_status=ALL_NOT_RUN`；文档头部新增实现任务/实现日期/实现状态元数据；§4 边界速览正文未改；§2.1 既有基线状态与 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；本轮 25 条调整验收仍全部 `NOT_RUN`，未置 `IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用 | `DATA-SOURCE-LIST-PAGE-SELECTIVE-QUERY-LIST-INTEGRATION-IMPLEMENTATION-001`（已批准调整基线的前后端实现、自动化测试、构建与实现状态回写） |
| 2026-09-19 | 新增调整草案入口：文档头部增加当前调整草案指引；新增 §2.3「新调整草案（`DRAFT_PENDING_USER_REVIEW`）」，登记 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001` 的六个分层状态键（`adjustment_document_status`/`adjustment_baseline_status`/`implementation_status`/`implementation_authorization_status`/`formal_acceptance_execution_status`/`new_adjustment_acceptance_status`）、新增需求 `DS-REQ-139~177`（39 条）与新增验收 `DS-AC-141~182`（42 条，全部 `NOT_RUN`）；§3 增加本轮新草案对应章节指引；§4 标题明确为“上一轮调整”，并新增“局部替代声明”逐项说明本轮对“重置后立即查询”“结果区‘数据源列表’”“操作列菜单仅有业务入口与删除”三条的**局部**替代边界；§2.1 既有基线状态与 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留，上一轮 `DS-AC-116~140` 仍全部 `NOT_RUN` 且未混入本轮统计；本草案未获批准、未授权实现、未执行验收，未写为 `APPROVED`/已实现/已测试/已验收/生产可用；未修改业务代码/测试/依赖/配置/SQL，未访问数据库/ZK/Kafka，未启动服务 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001`（列表展示全部状态与启用/停用调整基线草案；纯文档任务） |
| 2026-09-19 | R1 定向修订（ChatGPT 对远程提交 `4ccd6610...` 的复审结论 `CHANGES_REQUIRED`，3 类阻塞问题）：§2.3 追加 R1 修订链并指向新 R1 报告；状态分层、文档导航与既有统计未改。本轮状态仍为 `DRAFT_PENDING_USER_REVIEW`、`NOT_STARTED`、`NOT_GRANTED_IN_THIS_TASK`、`ALL_NOT_RUN`，未获批准、未授权实现、未执行验收；未写为 `APPROVED`/已实现/已测试/已验收/生产可用 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001-R1`（ChatGPT 远程复审定向修订；纯文档任务） |
| 2026-09-19 | R2 极小修订（ChatGPT 对远程 R1 提交 `c4e1048...` 的复审结论 `CHANGES_REQUIRED`，唯一阻塞在 `DATABASE.md §9.2`）：§2.3 追加 R2 修订链并指向新 R2 报告；明确 R2 只修正异常状态条件匹配（`NULL` 用 `IS NULL`、非空异常值用 `FG_ACTIVE=:observedStatus`）与 `40250` 的适用范围（仅 `enable`；`disable` 异常归一化为 `'0'`）；状态分层、文档导航与既有统计未改。本轮状态仍为 `DRAFT_PENDING_USER_REVIEW`、`NOT_STARTED`、`NOT_GRANTED_IN_THIS_TASK`、`ALL_NOT_RUN`，未获批准、未授权实现、未执行验收；未写为 `APPROVED`/已实现/已测试/已验收/生产可用 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-BASELINE-001-R2`（ChatGPT 远程复审定向修订；纯文档任务） |
| 2026-09-19 | 本轮调整基线批准收口：文档头部“当前调整草案（尚待批准）”改为“当前调整基线（已批准、尚未实现）”；§2.3 标题由“新调整草案（`DRAFT_PENDING_USER_REVIEW`）”改为“本轮调整基线（`APPROVED`，尚未实现）”，分层状态 `adjustment_document_status`/`adjustment_baseline_status` 由 `DRAFT_PENDING_USER_REVIEW` 收口为 `APPROVED`（`implementation_status`/`implementation_authorization_status`/`formal_acceptance_execution_status`/`new_adjustment_acceptance_status` 保持 `NOT_STARTED`/`NOT_GRANTED_IN_THIS_TASK`/`NOT_RUN`/`ALL_NOT_RUN`）；§2.3 新增完整批准链（初版草案 `4ccd6610...` → R1 修订 `c4e1048...` → R2 极小修订 `aa906c0...` → ChatGPT 远程 Git 复审 R2 提交 `aa906c0...` 结论 `REVIEW_PASS`（`blocking_finding_count=0`）→ 项目负责人 2026-09-19 明确回复“批准本轮调整基线” → 批准收口任务 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-APPROVAL-CLOSEOUT-001`）；§3 文档导航 6 行补充当前调整基线章节（`REQUIREMENTS §23`/`ACCEPTANCE §4.17`/`DESIGN §13`/`API §11`/`UI §11`/`DATABASE §9`）均显示 `APPROVED`；§4 局部替代声明由“本轮新草案”改为“本轮已批准调整基线”；新增批准收口报告链接；§2.1 既有基线状态与历史统计 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、两个 `BLOCKED` 逐字保留；本轮 42 条验收仍全部 `NOT_RUN`、上一轮 25 条仍全部 `NOT_RUN`；未改业务代码/测试/依赖/配置/SQL，未访问数据库/ZK/Kafka，未启动服务；批准不代表已实现、已测试、已验收或生产可用 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-APPROVAL-CLOSEOUT-001`（项目负责人批准驱动的调整基线批准收口；纯文档任务） |
| 2026-09-19 | 本轮调整实现状态回写：§2.3 由“本轮调整基线（`APPROVED`，尚未实现）”改为“（`APPROVED`，已实现待目测）”，分层状态由 `implementation_status=NOT_STARTED`/`implementation_authorization_status=NOT_GRANTED_IN_THIS_TASK` 更新为 `IMPLEMENTED_PENDING_USER_REVIEW`/`GRANTED_IN_THIS_TASK`，并补充实现任务号 `new_adjustment_implementation_task`；`adjustment_document_status`/`adjustment_baseline_status` 保持 `APPROVED`，`formal_acceptance_execution_status=NOT_RUN`、`new_adjustment_acceptance_status=ALL_NOT_RUN` 保持；§2.3 批准链段与「本轮调整基线对应章节」段同步补充实现事实；§2.1 既有基线状态与 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；本轮 42 条验收仍全部 `NOT_RUN`、上一轮 25 条仍全部 `NOT_RUN`；未置 `IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-IMPLEMENTATION-001`（已批准调整基线的前后端实现、自动化测试、构建与实现状态回写） |
| 2026-09-20 | 实现 R1 复审整改：ChatGPT 对实现提交 `6b7ae04...` 的复审结论 `CHANGES_REQUIRED`（6 项阻塞），本 R1 按已批准契约整改实现与测试并按需回写受影响文档（`REQUIREMENTS.md` §23.1 新增 `DS-REQ-110` 空状态辅助提示语一致性勘误声明与 §21 记录；`ACCEPTANCE.md` §4.15 新增 `DS-AC-107` 措辞一致性勘误声明与 §7 记录；`UI.md` §9.1 辅助提示语勘误 + §12.4 记录；`API.md` §11.1 成功响应 `data.success=true`、§11.2 `fgActive` 显式 `null` 澄清 + §12.5 记录）。`DS-REQ-001~177` 编号与业务正文零变化；`DS-AC-001~182` 编号与业务正文零变化、`DS-AC-141~182`（42 条）仍全部 `NOT_RUN`、上一轮 `DS-AC-116~140`（25 条）仍全部 `NOT_RUN`；既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与两个 `BLOCKED` 逐字保留；实现状态保持 `IMPLEMENTED_PENDING_USER_REVIEW`，未置 `IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用；未访问数据库/ZK/Kafka，未启动/停止/重启任何服务，未做浏览器人工目测 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-IMPLEMENTATION-001-R1`（实现复审 R1 整改：`data.success` 成功响应、列表/详情类型拆分、菜单分隔线与警示色、空状态文案与 `DS-REQ-110` 一致性勘误、`fgActive` 全状态与显式 `null` JSON 契约、`undefined` 显示防护；前后端测试与构建） |
| 2026-09-20 | 部署核验判定 `BLOCKED`：本服务器**不存在** cdc-config 既有运行环境（无进程/服务单元/监听端口 8080·5173·80·443/已部署 jar/已发布静态目录/部署脚本/反向代理），且仓库对交付形态存在「开发验收临时运行（README、ENVIRONMENT §4.2）↔ 生产式 fat-jar serve SPA（ENVIRONMENT §4.3、ARCHITECTURE §8）」两种并存描述，§3.2 要求的部署目标、备份对象与回滚方式**无法唯一确认**，依 §3.2 停止并报告；未构建部署、未替换文件、未启停服务、未做接口核验与页面冒烟；`DS-AC-141~182`（42 条）仍全部 `NOT_RUN`，`implementation_status` 仍为 `IMPLEMENTED_PENDING_USER_REVIEW`，未置 `IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用；未访问数据库/ZK/Kafka，未调用写接口 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-DEPLOYMENT-VERIFY-001`（同提交部署及版本一致性核验：部署目标不可唯一确认，`BLOCKED`） |
| 2026-09-20 | 临时验收运行及只读核验（项目负责人决策 `TEMPORARY_ACCEPTANCE_RUNTIME`）：在独立干净工作树检出远程提交 `e6965dd...`（前后端业务代码与已复审 `399cb224...` 零差异），后端定向 147/0、同范围安全回归集 1019/0、`clean package` 成功，前端定向 108/0、全量 1032/0、`npm run build` 成功；临时后端（`127.0.0.1:8080`，profile `dev`）与 Vite（`0.0.0.0:5173`）从同一提交启动并**保持运行**供项目负责人目测；`GET /api/data-sources` 返回 34 条、每行含 `fgActive`（`'1'`=15、`'0'`=19、`null`=0、其他=0），页面渲染 34 行并对 19 条 `'0'` 显示“停用”，不再出现 `异常（原始值=undefined）`；`DS-AC-141~182`（42 条）仍全部 `NOT_RUN`，`implementation_status` 仍为 `IMPLEMENTED_PENDING_USER_REVIEW`，未置 `IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用；未直接访问数据库/执行 SQL/调用写接口/修改数据；未修改业务代码/测试/配置/依赖/锁文件/SQL；未做项目负责人目测结论与正式验收 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-TEMP-ACCEPTANCE-RUN-001`（临时验收运行与只读核验；服务保持运行待目测） |
| 2026-09-20 | 本轮调整基线正式验收执行与状态回写：§2.3 由“（`APPROVED`，已实现待目测）”改为“（`APPROVED`，已实现，正式验收已执行 `PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`）”，分层状态由 `implementation_status=IMPLEMENTED_PENDING_USER_REVIEW`/`formal_acceptance_execution_status=NOT_RUN`/`new_adjustment_acceptance_status=ALL_NOT_RUN` 更新为 `implementation_status=IMPLEMENTED_PENDING_FINAL_ACCEPTANCE`/`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL`/`new_adjustment_acceptance_status=PASS_42_OF_42`，并登记正式验收任务 `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001`；文档头部当前基线指引、§3 文档导航表 `ACCEPTANCE.md` 行与“本轮调整基线对应章节”说明同步更新。执行方式：真实后端 + 真实 Oracle 开发库 + 真实浏览器 + 受控验收数据（`RUN_TAG=FACC001`；主表累计创建 14 条、延伸表预置 2 条），数据库写操作经项目负责人明确批准（`GRANTED_FOR_R2`）；`DS-AC-175` 按任务 §9.4 以定向自动化测试 + 实现路径审计作为补充证据并明示证据层级。自建数据已按精确白名单清理（残留 `0`），既有 34 条主表与 10 条延伸表记录逐字节与验收前一致；`DS-REQ-138~177`/`DS-AC-001~182` 编号与正文零变化，仅 `DS-AC-141~182` 状态列由 `NOT_RUN` 更新为 `PASS`；既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与 `DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留、上一轮 `DS-AC-116~140`（25 条）仍全部 `NOT_RUN`；**未置** `IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用；未修改任何业务代码/测试/配置/依赖/锁文件/SQL/DDL；ZooKeeper 只读、无 Kafka、未访问业务源库/目标库 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001`（正式验收执行 + 状态回写） |
| 2026-09-20 | 正式验收 R1 复审修订（ChatGPT 对远程提交 `0a4200a30beff753de997bd5fc13a9ee982e8aa9` 的 R1 复审结论 `review_status=CHANGES_REQUIRED`、`blocking_finding_count=2`；其中数据库明文连接经项目负责人明确决定为 `database_connection_plaintext_status=ALLOWED_BY_PROJECT_OWNER`，**不列为缺陷或待整改项**）：**（一）消除 README 状态歧义**——文档头部原“本轮调整基线…正式验收未执行、新增验收全部 `NOT_RUN`”为**笼统**表述，其所指实为**上一轮**列表首页公共组件调整（`DS-AC-116~140`），已改为明确区分「**上一轮**调整基线（§2.2，`DS-AC-116~140` 25 条仍全部 `NOT_RUN`，实现状态 `IMPLEMENTED_PENDING_USER_REVIEW`）」与「**当前**调整基线（§2.3，`DS-AC-141~182` 42 条正式验收已执行且全部 `PASS`，实现状态 `IMPLEMENTED_PENDING_FINAL_ACCEPTANCE`）」；§2.2 标题由“本轮调整基线（…）”改为“上一轮调整基线（列表首页选择性接入查询列表页公共组件）（…）”；§2.3 标题由“本轮调整基线（…）”改为“当前调整基线（…）”；§2.2 增补“状态速览（与当前调整严格区分，R1 澄清）”条目；§3「当前调整基线（§2.3）对应章节」段与 §4 开头同步改用“当前 / 上一轮”措辞。**两组用例的实际状态未改动**（`DS-AC-116~140` 仍 25 条 `NOT_RUN`、实现状态仍 `IMPLEMENTED_PENDING_USER_REVIEW`；`DS-AC-141~182` 仍 42 条 `PASS`、实现状态仍 `IMPLEMENTED_PENDING_FINAL_ACCEPTANCE`）。**（二）正式验收报告数据库服务名拼写修正**——`reports/DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001.md` §1 由 `prod.enmengtech.com` 修正为实际值 `prod.enmotech.com`，并新增 R1 修订记录；数据库地址、端口、Schema、用户名与密码继续按项目负责人决定明文保留。既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与 `DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；未修改需求正文、用例正文、业务代码/测试/配置/依赖/锁文件；未访问数据库/ZK/Kafka/源库/目标库；未启动或重启服务；未重跑测试或构建；**未置** `IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001-R1`（正式验收 R1 复审定向修订：README 状态歧义消除 + 报告数据库服务名拼写修正；纯文档任务） |
| 2026-09-20 | 新增/修改时间字段维护、列表默认排序与主弹窗表单视觉调整：新增 §2.4「最新一轮调整基线（新增/修改时间字段维护、列表默认排序与主弹窗表单视觉调整）（`APPROVED`，`IMPLEMENTED_PENDING_USER_REVIEW`）」，登记 `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001` 的六个分层状态键（`adjustment_document_status=APPROVED`、`adjustment_baseline_status=APPROVED`、`implementation_status=IMPLEMENTED_PENDING_USER_REVIEW`、`implementation_authorization_status=GRANTED_IN_THIS_TASK`、`formal_acceptance_execution_status=NOT_RUN`、`new_adjustment_acceptance_status=ALL_NOT_RUN`）、新增需求 `DS-REQ-178~188`（11 条）与新增验收 `DS-AC-183~199`（17 条，全部 `NOT_RUN`）；文档头部新增“最新一轮调整基线（已批准、已实现、正式验收尚未执行）”段并以“最新一轮 / 当前 / 上一轮”明确区分三组状态；§3 文档导航表六行补充本轮对应章节（`REQUIREMENTS §24`/`ACCEPTANCE §4.18`/`DESIGN §15`/`API §13`/`UI §13`/`DATABASE §11`）并新增“最新一轮调整基线对应章节”段；§2.1 既有基线状态、§2.2（`DS-AC-116~140` 25 条全部 `NOT_RUN`、`IMPLEMENTED_PENDING_USER_REVIEW`）与 §2.3（`DS-AC-141~182` 42 条 `PASS`、`IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`）**均未改变**，既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与 `DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；本轮**不得**写为 `PASS`/`IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用 | `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001`（已批准调整基线的前后端实现、自动化测试、构建与文档状态回写；未访问数据库/ZK/Kafka/源库/目标库；未执行 DDL/存量清洗；从最终提交启动临时服务供项目负责人目测） |
| 2026-09-20 | 项目负责人**最终验收接受**（纯文档收口）：ChatGPT 对远程证据提交 `30e902f7c2c3de62b7a7ff454fa25a4cef74fdfa` 的正式验收 R1 复审结论为 `review_status=REVIEW_PASS`、`blocking_finding_count=0`；项目负责人据此作出最终验收决定，接受「数据源管理——列表展示全部状态、启用/停用及视觉微调」当前调整。**§2.3 由“（`APPROVED`，已实现，正式验收已执行 `PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`）”改为“（`APPROVED`，`IMPLEMENTED_ACCEPTED`，正式验收已执行且最终验收已通过 `PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`，`final_acceptance_status=ACCEPTED`）”；分层状态 `implementation_status` 由 `IMPLEMENTED_PENDING_FINAL_ACCEPTANCE` 更新为 `IMPLEMENTED_ACCEPTED`，并新增 `final_acceptance_status=ACCEPTED`；`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL`、`new_adjustment_acceptance_status=PASS_42_OF_42` 逐字保留。**接受范围**：`DS-REQ-139~177`、`DS-AC-141~182`、正式验收结果 `PASS=42/FAIL=0/BLOCKED=0/NOT_RUN=0`、被验收业务实现提交 `399cb2249f60411b52235a859a8ce95d9f6e4579`、证据链截至 `30e902f7c2c3de62b7a7ff454fa25a4cef74fdfa`（最终接受日期 2026-09-20）。**边界**：本次 `ACCEPTED` **仅**适用于该当前调整，**不**把数据源管理 Feature 整体正式验收状态改为 `ACCEPTED`；既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与 `DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；上一轮 `DS-AC-116~140`（25 条）仍全部 `NOT_RUN`、仍为 `IMPLEMENTED_PENDING_USER_REVIEW`，状态未改变；未修改需求正文、验收正文、业务代码/测试/配置/依赖/锁文件；未访问数据库/ZK/Kafka/源库/目标库；未启动服务；未重跑测试或构建；数据库连接信息按项目负责人决定继续明文保留 | `DATA-SOURCE-LIST-ALL-STATUS-ENABLE-DISABLE-UI-ADJUSTMENT-FINAL-ACCEPTANCE-CLOSEOUT-001`（最终验收接受与状态回写；纯文档任务） |
| 2026-09-20 | 最新一轮调整基线 **R1 定向修复（项目负责人真实页面目测发现缺陷）**：项目负责人在真实页面目测新增数据源弹窗时发现——密码**已填写**，点击“创建”仍被前端拦截，密码下方显示英文 `password is required`。根因：§13.3 初版在密码 `el-form-item` 上使用 `:required="!isEdit"`，Element Plus 据此生成针对 `prop="password"` 的隐式必填规则，该校验 `editorForm.password`；而密码输入实际绑定独立状态 `passwordInput`（不在 `editorForm` 内），故即使已输入密码仍被框架英文默认提示拦截。修复：删除该 `required` 属性，改为纯视觉局部类 `editor-password-required-mark` + 局部 CSS 伪元素星号，**未**改绑表单模型、**未**改动 `validatePassword()` 与既有密码安全逻辑。§2.4 状态块新增 `project_owner_visual_review_status=FAILED_FOUND_DEFECT_THEN_R1_FIXED_PENDING_RETEST` 并追加目测与修复说明；[UI.md](./UI.md) §13.3 按最终机制改写、§14.2 追加 R1 修复链；新增报告 `reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R1.md`。`implementation_status=IMPLEMENTED_PENDING_USER_REVIEW`、`formal_acceptance_execution_status=NOT_RUN`、`new_adjustment_acceptance_status=ALL_NOT_RUN` **保持不变**；`DS-REQ-178~188` 保持原批准内容、不新增需求/验收编号；`DS-AC-183~199`（17 条）仍全部 `NOT_RUN`；既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 两个 `BLOCKED`、`DS-AC-116~140`（25 条 `NOT_RUN`）与 `DS-AC-141~182`（42 条 `PASS`）逐字保留；数据源管理 Feature 整体正式验收状态**未**改为 `ACCEPTED`；未置 `PASS`/`ACCEPTED`/`IMPLEMENTED_ACCEPTED`/生产可用；未修改后端业务代码/数据库/接口契约/依赖/锁文件；未访问数据库/ZK/Kafka/源库/目标库；**修复后尚未重新目测**，等待项目负责人复测 | `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R1`（新增模式密码误报必填缺陷定向修复、回归测试与构建、文档状态回写；从最终提交重启临时前端供项目负责人复测） |
| 2026-09-20 | 最新一轮调整基线 **R2 设计文档纠偏与目测结果回写（纯文档）**：ChatGPT 从远程 Git 复审 R1 提交 `55e6273b...` 结论 `code_review_status=REVIEW_PASS`、`overall_review_status=CHANGES_REQUIRED`、`blocking_finding_count=1`（唯一阻塞 `DESIGN_DOCUMENT_INCONSISTENCY`：`DESIGN.md` §15.4 仍笼统写星号由 `is-required` 渲染、§15.5 仍要求密码表单项使用 `:required="!isEdit"`）。R2 修订：`DESIGN.md` §15.4 改为“普通必填字段仍可由 `is-required` 渲染、密码字段为明确例外”，§15.5 整节替换为 R1 已落地的最终方案（保留 `prop="password"` 并删除 `required`、新增模式挂载 `editor-password-required-mark` 局部类、scoped CSS `::before` 渲染星号、只控制视觉无校验副作用、空密码仍提示 `请输入密码`、编辑模式无星号且未修改可保存、掩码与请求体规则不变）并补充 R1 根因说明，另追加 §16.2 变更记录。**§2.4 状态块**按项目负责人 2026-09-20 复测通过更新：`implementation_status` 由 `IMPLEMENTED_PENDING_USER_REVIEW` 更新为 `IMPLEMENTED_PENDING_FORMAL_ACCEPTANCE`，`project_owner_visual_review_status` 由 `FAILED_FOUND_DEFECT_THEN_R1_FIXED_PENDING_RETEST` 更新为 `PASS`，新增 `create_function_visual_review_status=PASS`、`edit_function_visual_review_status=PASS`、`password_false_required_defect_status=FIXED_CONFIRMED` 及 ChatGPT 复审三项键；复测依据为项目负责人原话“我试了，新增修改都没有问题了。”。**目测通过不等于正式验收**：`DS-AC-183~199`（17 条）仍**全部** `NOT_RUN`、`formal_acceptance_execution_status=NOT_RUN`、`new_adjustment_acceptance_status=ALL_NOT_RUN`；`DS-REQ-178~188` 编号与正文零变化，`DS-AC-001~199` 编号、关联需求、前置条件、操作步骤、预期结果零变化；既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0`、`DS-AC-104`/`DS-AC-108` 两个 `BLOCKED`、上一轮 `DS-AC-116~140`（25 条全部 `NOT_RUN`）与已最终接受的 `DS-AC-141~182`（42 条 `PASS`）逐字保留；数据源管理 Feature 整体正式验收状态**未**改变；未置 `PASS_17_OF_17`/`ACCEPTED`/`IMPLEMENTED_ACCEPTED`/生产可用；未修改任何运行代码/测试/配置/依赖/锁文件/SQL；未访问数据库/ZK/Kafka/源库/目标库；未执行测试或构建；未启停任何服务；初版与 R1 报告作为历史证据逐字保留 | `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R2`（设计文档纠偏与项目负责人目测结果回写；纯文档任务） |
| 2026-09-20 | 最新一轮调整基线 **R3 核心文档状态统一（纯文档）**：ChatGPT 从远程 Git 复审 R2 提交 `f42aad0...` 结论 `CHANGES_REQUIRED`（唯一阻塞：七份核心文档对最新一轮调整的**当前状态**不统一——本入口文档、`ACCEPTANCE.md`、`DESIGN.md`、`UI.md` 为 `IMPLEMENTED_PENDING_FORMAL_ACCEPTANCE`，而 `REQUIREMENTS.md §24`、`API.md §13`、`DATABASE.md §11` 仍为 `IMPLEMENTED_PENDING_USER_REVIEW`；该残留源于 R2 授权范围未含后三份文档，非 R2 越权遗漏）。R3 修订：后三份文档的**当前章节**标题与分层状态块 `implementation_status` 统一为 `IMPLEMENTED_PENDING_FORMAL_ACCEPTANCE` 并补充 `project_owner_visual_review_status=PASS`、`password_false_required_defect_status=FIXED_CONFIRMED` 与“目测通过 ≠ 正式验收执行”边界，各自追加变更记录（`REQUIREMENTS.md` §21、`API.md` §14.2、`DATABASE.md` §12.2）；本入口 §2.4 原“范围边界（如实记录）”条目改为“残余状态已由 R3 统一”，§3 文档导航表 `REQUIREMENTS.md`/`API.md`/`DATABASE.md` 三行的最新一轮当前状态同步为 `IMPLEMENTED_PENDING_FORMAL_ACCEPTANCE`。`DS-REQ-178~188` 编号与正文零变化，`DS-AC-183~199` 编号、关联需求、前置条件、操作步骤、预期结果零变化且仍**全部 `NOT_RUN`**；`formal_acceptance_execution_status=NOT_RUN`、`new_adjustment_acceptance_status=ALL_NOT_RUN` 保持不变；上一轮 §2.2（`DS-AC-116~140` 25 条 `NOT_RUN`、`IMPLEMENTED_PENDING_USER_REVIEW`）与当前调整 §2.3（`DS-AC-141~182` 42 条 `PASS`、`IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`）**状态均未改变**；历史记录中描述当时状态的 `IMPLEMENTED_PENDING_USER_REVIEW` 逐字保留、未全局替换；既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与 `DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；未写为 `PASS_17_OF_17`/`IMPLEMENTED_ACCEPTED`/`ACCEPTED`/生产可用；数据源管理 Feature 整体正式验收状态未改变；未修改业务代码/测试/配置/依赖/锁文件/SQL；未测试、未构建、未访问数据库/ZK/Kafka/业务源库/目标库；未启停任何服务；R1/R2 报告作为历史证据保持原样 | `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-001-R3`（七份核心文档当前状态统一；纯文档任务） |
| 2026-09-20 | 最新一轮调整基线**正式验收执行与状态回写**：§2.4 标题由“（`APPROVED`，`IMPLEMENTED_PENDING_FORMAL_ACCEPTANCE`）”改为“（`APPROVED`，`IMPLEMENTED_PENDING_FINAL_ACCEPTANCE`，正式验收已在本地真实环境执行且 17 条全部 `PASS`）”，分层状态由 `implementation_status=IMPLEMENTED_PENDING_FORMAL_ACCEPTANCE`/`formal_acceptance_execution_status=NOT_RUN`/`new_adjustment_acceptance_status=ALL_NOT_RUN` 更新为 `implementation_status=IMPLEMENTED_PENDING_FINAL_ACCEPTANCE`/`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL`/`new_adjustment_acceptance_status=PASS_17_OF_17`，并新增 `latest_adjustment_formal_acceptance_task` 与 `final_acceptance_status=NOT_ACCEPTED_PENDING_PROJECT_OWNER`；文档头部“最新一轮调整基线”段、§2.4 各条目、§3 文档导航表与七份核心文档（`REQUIREMENTS.md §24`、`DESIGN.md §15`、`API.md §13`、`UI.md §13`、`DATABASE.md §11`、`ACCEPTANCE.md §4.18`）的**当前状态**同步回写。执行方式：真实后端 + 真实 Oracle 开发库 + 真实浏览器 + 受控验收数据（`RUN_TAG=FACC002`，运行源 `db1cfda7...`），`DS-AC-183~199`（17 条）`PASS=17/FAIL=0/BLOCKED=0/NOT_RUN=0`；数据库写操作经项目负责人明确批准（`GRANTED_BY_PROJECT_OWNER_FOR_AGENT_CREATED_DATA_ONLY`），自建数据已按精确主键白名单清理（残留 `0`），既有 36 条主表与 10 条延伸表记录规范化快照四个 SHA-256 **逐字节一致**；本轮**不给出**最终验收（`final_acceptance_status=NOT_ACCEPTED_PENDING_PROJECT_OWNER`，下一步为 ChatGPT 远程 Git 复审 → 项目负责人最终决定）。`DS-REQ-178~188`/`DS-AC-183~199` 编号、正文、前置条件、步骤与预期结果零变化，仅状态列由 `NOT_RUN` 更新为 `PASS`；§2.2（`DS-AC-116~140` 25 条 `NOT_RUN`、`IMPLEMENTED_PENDING_USER_REVIEW`）与 §2.3（`DS-AC-141~182` 42 条 `PASS`、`IMPLEMENTED_ACCEPTED`、`final_acceptance_status=ACCEPTED`）**状态均未改变**，既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与 `DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；**未置** `ACCEPTED`/`IMPLEMENTED_ACCEPTED`/`final_acceptance_status=ACCEPTED`/生产可用；未修改任何业务代码/测试/配置/依赖/锁文件/SQL；未执行 DDL/存量清洗；ZooKeeper 只读，未访问 Kafka/业务源库/目标库；`REQUIREMENTS.md §21` 变更记录表任务前已有的多余空行**未修复**、如实记录；证据与报告见 `reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001.md` 与 `evidence/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001/` | `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001`（正式验收执行 + 状态回写） |
| 2026-09-20 | 最新一轮调整基线**最终验收接受与收口（纯文档）**：ChatGPT 从远程 Git 对正式验收证据提交 `935478a0966d2ec6fe157c3494d813427b1e05ff` 作出正式验收复审结论 `status=REVIEW_PASS`、`acceptance_result=PASS_17_OF_17`、`blocking_finding_count=0`、`nonblocking_finding_count=2`、`project_owner_final_acceptance_recommendation=ACCEPT`；项目负责人据此于 2026-09-20 作出**最终验收接受**决定，接受范围**仅限**「`DS-REQ-178~188` / `DS-AC-183~199`」当前调整。§2.4 标题改为“（`APPROVED`，`IMPLEMENTED_ACCEPTED`，正式验收已在本地真实环境执行且 17 条全部 `PASS`，`final_acceptance_status=ACCEPTED`）”，分层状态 `implementation_status` 由 `IMPLEMENTED_PENDING_FINAL_ACCEPTANCE` 更新为 `IMPLEMENTED_ACCEPTED`、`final_acceptance_status` 由 `NOT_ACCEPTED_PENDING_PROJECT_OWNER` 更新为 `ACCEPTED`，并新增 `latest_adjustment_final_acceptance_closeout_task`、`accepted_scope`、`accepted_business_implementation_commit=55e6273b...`、`formal_acceptance_evidence_commit=935478a...`、`chatgpt_remote_formal_acceptance_review=REVIEW_PASS`、`blocking_finding_count=0`、`project_owner_final_acceptance_date=2026-09-20`；`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL`、`new_adjustment_acceptance_status=PASS_17_OF_17`、`project_owner_visual_review_status=PASS`、`password_false_required_defect_status=FIXED_CONFIRMED` **逐字保留**。文档头部“最新一轮调整基线”段、§2.4 各条目、§3 文档导航表与“最新一轮调整基线对应章节”段同步回写；被接受业务实现提交记录为 `55e6273b...`（完整链 `807a5a58... → 55e6273b...`，初始提交存在已修复的密码误报缺陷、**不得**单独记作最终被接受实现）。同时修正 ChatGPT 复审指出的两项**非阻断**文档问题：`evidence/…/00-pregate-automation-gates.md` 的“课程库写入之前”笔误改为“数据库写入之前”；`reports/DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FORMAL-ACCEPTANCE-001.md` 的 `result_commit_id=见提交后补记` 补记为 `935478a0966d2ec6fe157c3494d813427b1e05ff` 并追加最终收口说明。**边界**：本次 `ACCEPTED` **严格只适用于** `DS-REQ-178~188`/`DS-AC-183~199` 当前调整，数据源管理 Feature 整体正式验收状态**不得**改为 `ACCEPTED`；§2.2（`DS-AC-116~140` 25 条 `NOT_RUN`、`IMPLEMENTED_PENDING_USER_REVIEW`）与 §2.3（`DS-AC-141~182` 42 条 `PASS`、`IMPLEMENTED_ACCEPTED`）状态**均未改变**，既有 `PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 与 `DS-AC-104`/`DS-AC-108` 两个 `BLOCKED` 逐字保留；`DS-REQ-178~188`/`DS-AC-183~199` 编号、正文、前置条件、步骤、预期结果与 17 条 `PASS` 零变化；`REQUIREMENTS.md §21` 任务前已有的多余空行**未修复**；未修改业务代码/测试/配置/依赖/锁文件/SQL；未访问数据库/ZK/Kafka/业务源库/目标库；未测试、未构建、未启停服务 | `DATA-SOURCE-CREATE-EDIT-TIME-SORT-FORM-UI-ADJUSTMENT-FINAL-ACCEPTANCE-CLOSEOUT-001`（最终验收接受与状态回写 + 两项非阻断文档修正；纯文档任务） |
| 2026-11-17 | 补记列表渲染性能优化（非功能基线调整）：新增 §2.5，登记提交 `9ed7047`（273 个逐行下拉 → 1 个整表共享下拉）与键盘补丁 `49c968d`（Tab/Shift+Tab 收起并交接焦点、切行命令回归用例），记录 273 行服务端无头 Chrome 代理指标（首次进入 painted 3974 → 1342 ms、二次进入 3635 → 1237 ms、查询刷新 1568 → 1068 ms；键盘补丁未重测）、测试 116/116 与 117/117、负责人 2026-11-12 Windows Chrome 体验验收，以及“已合入未部署、`DS-AC-*` 正式验收未执行”；文档头部新增性能优化指引段，§3 导航与 §2.1–§2.4 状态、`PASS=113/FAIL=0/BLOCKED=2/NOT_RUN=0` 及全部验收编号**逐字保留**；未修改业务代码/测试/配置；未访问数据库/ZK；未启停服务；差异待文档审阅后再决定推送 | `CDC-LIST-PERFORMANCE-DOC-CLOSEOUT-001`（列表性能优化文档补记；纯文档任务） |
| 2026-11-23 | 页面级视觉收口（本地候选，未合入）：新增 §2.6，登记「操作列水平三点入口」与「主列表公共单行高亮」两项页面级事实；项目负责人 2026-11-23 在 Windows Chrome 对生产构建候选 `http://192.168.174.70:4175/config/data-source` 实际操作复验三项均无问题（选中/切换/取消高亮一致、滚动与查询、A 选中时 B 三点菜单与删除确认对象、双击编辑），记为该项目候选**人工验收通过**（`windows_acceptance_status=PASS_OPERATIONAL_NO_MS`，未采集毫秒）；服务器无头 Chromium 性能代理指标单独记录（首次选中 class 385.8 → 0.6 ms、A→B 切换 367.8 → 0.6 ms、取消端到端 596.6 → 261.5 ms）；收口优化提交 `526f33b`（候选分支 `ui/data-source-row-action-ellipsis`，基于远端 `develop@4eac2b9`），未合入/未推送/未部署，`reacceptance_required=NO`；不改变 §2.1–§2.5 及既有 `DS-AC-*` 正式验收统计；报告见 `reports/DATA-SOURCE-ROW-SELECTION-4175-ACCEPTANCE-CLOSEOUT-001.md`；未修改业务代码（代码优化提交与该文档提交分离）、未访问数据库/ZK、未发送业务写请求 | `DATA-SOURCE-ROW-SELECTION-4175-ACCEPTANCE-CLOSEOUT-001`（页面级视觉收口 + 行高亮性能优化；本地候选，文档独立提交） |
| 2026-11-25 | 新增/编辑主弹窗接入公共 `ced-dialog` 视觉模板并对人工验收收口（本地候选，未合入）：新增 §2.7，登记公共弹窗模板接入与页面级布局例外——主弹窗根类由 `editor-dialog` 改为 `editor-dialog ced-dialog`、密码星号改用公共 `ced-required-mark`、提交按钮挂公共 `ced-submit`，移除页私有标签排版／密码星号伪元素／提交按钮色序；保留 EP `label-width="120px"`／`right`、`.test-bar` 120px、全局 `.form-error`、`620px` 宽度，另声明 `--ced-dialog-safety-inset: 48px`。项目负责人 2026-11-25 在 `http://192.168.174.70:5200/config/data-source` 确认三项均符合预期（新增弹窗标签／星号／黑色「创建」／「测试连接」对齐与空表单校验；编辑弹窗回填与掩码、取消与窗口内操作；行尾三点子弹窗原视觉），记为候选**人工视觉及表单交互验收通过**（非正式验收）。预览使用只读 API 测试替身，真实后端因开发 Oracle 连接被拒未启动，真实保存／连接测试未执行；候选实现阶段既有证据为定向测试 333 项、前端构建、Chrome 核对。实现提交 `5738b0f`（基线 `bf5d32e`，可快进），**未合入/未推送/未部署**；§2.1–§2.6 状态、既有 `DS-AC-*` 正式验收统计与 Feature 整体正式验收状态不变；报告见 `reports/DATA-SOURCE-CED-DIALOG-VISUAL-ACCEPTANCE-CLOSEOUT-001.md`；未修改业务代码（代码提交与文档提交分离）、未访问数据库/ZK、未发送业务写请求 | `DATA-SOURCE-CED-DIALOG-VISUAL-ACCEPTANCE-CLOSEOUT-001`（主弹窗公共视觉模板接入收口 + 人工验收记录；本地候选，文档独立提交） |
