# 项目级基线（docs/baseline/）

> 文档状态：`APPROVED`（六份项目级基线）
> 批准任务：PROJECT-BASELINE-APPROVAL-CLOSEOUT-001
> 批准日期：2026-08-27
> 批准内容提交：b054718130bbe922f2e26b79b3ee946290949ef1
> 批准依据：ChatGPT 第二轮复审 PASS + 用户明确正式批准
> 恢复任务：PROJECT-BASELINE-AND-DOCUMENTATION-RECOVERY-001
> 恢复日期：2026-08-27
> 恢复任务执行基线：6dc22ecd67b7268ae3ee4761f5412c1e7b50ce5c
> 恢复草案首次入库提交：a6f51f8a8ff984bc946a4e2ccaccbf56692722fe
> 本轮修订任务：PROJECT-BASELINE-DOCUMENTATION-REVIEW-FIX-001（结果提交见本轮实施报告）

## 用途与导航

本目录承载**项目级基线**：当前有效的项目级结论性事实，新会话应优先读取（CLAUDE.md §3.1）。任何开始分析、设计、开发、修复、测试、验收、文档或运维准备的任务前，Agent 必须完整读取六份正式项目级基线。

## 六份项目级基线

| 文件 | 职责 |
|---|---|
| [PROJECT.md](./PROJECT.md) | 项目总览：定位、业务范围、技术边界、关键约束、文档体系 |
| [ENVIRONMENT.md](./ENVIRONMENT.md) | 环境配置：服务器基础环境、数据库/ZK 连接、构建配置、连接性状态 |
| [ARCHITECTURE.md](./ARCHITECTURE.md) | 系统架构：技术架构、模块关系、数据架构（对象清单/访问层/逻辑关系/维护边界）、ZK 监控模型、Job 故障监控模型、前端路由与布局、部署形态 |
| [DEVELOPMENT_RULES.md](./DEVELOPMENT_RULES.md) | 开发规则：规则优先级、Git 铁律、提交规范、数据库/ZK 操作规则、构建验证规则、安全配置规则、数据库映射与逻辑关系规则、功能任务提示词及报告留存规则 |
| [PROJECT_STATUS.md](./PROJECT_STATUS.md) | 项目状态快照：代码实现状态、测试状态、大屏验证状态、历史验收状态、运行验证状态、未提交现场概况、Git 仓库状态、已知待处理事项、数据库基线状态、项目级基线状态 |
| [DOMAIN_GLOSSARY.md](./DOMAIN_GLOSSARY.md) | 领域词汇表：基础概念、ZK 节点模型、数据库核心概念、同步链路术语、Job 故障监控领域、大屏增量统计领域、统计表体系、数据库—代码映射核心术语、文档体系术语 |

## 通用流程入口

- [FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md](./FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) — Feature 开发与调整标准流程（含功能目录、分步实施、任务登记、验收回写和新会话接手）。

- 交接长篇审批材料和报告时，先按[开发规则 §11](./DEVELOPMENT_RULES.md)确定留存范围，再按[开发流程 §20.4](./FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md#git-review-handoff)发布与复审。
- 新 Agent 会话接手已有任务时，使用[续接模板 §21.5](./FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md#agent-session-handoff)，按[CLAUDE.md](../../CLAUDE.md) §3、§5、§6 核对现场与授权。

## 数据库基线与 Feature 基线入口

- 数据库基线：[docs/database/](../database/README.md) — 已批准（APPROVED，PROJECT-DATABASE-BASELINE-APPROVAL-001）：14 张表、15 条逻辑关系（已确认 12、高度可信 3、待确认 0）、4 项候选物理设计 PENDING_DECISION。
- Feature 基线：[docs/features/](../features/README.md) — Feature 总索引与各 Feature 基线目录。

## 按页面或区域选择公共模板

新建页面或调整既有 UI 时，按本次涉及的区域选择入口。同一页面可以组合使用多套模板，例如管理页的查询栏、主表格和新增／编辑主弹窗可分别评估。

| 本次涉及的页面或区域 | 先读文档 | 重点核对 |
|---|---|---|
| 管理列表页的查询栏、结果计数、新增按钮和行操作 | [公共列表管理页模板](./list-management-page-template/README.md) | §2–§3 说明已有能力如何组合，§5–§6 记录已实现的样式及复用范围，§12 给出行操作菜单的实现参考。逐项评估可查[能力矩阵](./list-management-page-template/INVENTORY-AND-SCOPE.md)。 |
| 只读查询列表页的布局、查询、刷新和公共交互 | [查询列表页模板](./query-list-page-template/README.md) | 命中 [CLAUDE.md](../../CLAUDE.md) §3.4 时，还须完整读取[公共组件设计](./query-list-page-template/SHARED_COMPONENT_DESIGN.md)和[迁移清单](./query-list-page-template/MIGRATION.md)。 |
| 页面主表格的表头、行高、间距和长文本 | [列表表格视觉模板](./list-table-visual-template/README.md) | 按表格区域评估视觉规则和可选样式，适用于管理页或查询页的主表格。 |
| 新增／编辑业务主弹窗的标签、主提交按钮和字段错误提示 | [新增／编辑弹窗视觉模板](./create-edit-dialog-visual-template/README.md) | 核对主弹窗的适用范围。删除确认框和业务子弹窗另行评估。 |
| 页面主操作、业务确认弹窗主按钮或异常页主重试操作 | [公共主操作按钮样式](./primary-button-visual-template/README.md) | 显式引入 CSS 并为目标按钮添加 `.app-primary-button`。当前仅中心端配置接入。既有新增、编辑按钮沿用各自模板，扩展前核对接入范围测试。 |

管理列表模板的整体基线状态为 `NOT_APPROVED`。探针端管理与数据源管理主列表各自接入的指定样式已通过负责人视觉验收。其他页面接入前，须单独评估适用项并取得负责人授权。

## 查询列表页模板基线入口

查询列表页模板基线（**项目级已批准**）：[docs/baseline/query-list-page-template/](./query-list-page-template/README.md)。
该模板面向只读查询列表页：模板文档已完成设计并获批准；其阶段一公共组件已实现、通过正式验收，并由项目负责人于 `2026-09-17` 最终接受收口；模板页面迁移实现**尚未开始**。

主要入口：

- 目标、适用范围、参考实现与当前状态：[query-list-page-template/README.md](./query-list-page-template/README.md)
- 公共组件详细设计（已批准；阶段一已实现并接受）：[query-list-page-template/SHARED_COMPONENT_DESIGN.md](./query-list-page-template/SHARED_COMPONENT_DESIGN.md)
- 逐页迁移评估清单、推荐顺序与已接受页保护：[query-list-page-template/MIGRATION.md](./query-list-page-template/MIGRATION.md)
- 其余文档：[DESIGN.md](./query-list-page-template/DESIGN.md)、[UI.md](./query-list-page-template/UI.md)

当前状态（**权威状态块以模板目录 `README.md` §9 最终接受收口段落为准**，本节不另立定义）：

```text
query_list_page_template_document_status=APPROVED
query_list_page_template_implementation_status=NOT_STARTED
shared_component_status=FINAL_ACCEPTED_AND_CLOSED
reference_page=源库快照状态
reference_page_status=IMPLEMENTED_ACCEPTED
page_migration_status=NOT_STARTED
page_migration_authorization_status=NOT_GRANTED
pilot_page_selection_status=NOT_DECIDED
```

- **参考页**：“源库快照状态”（`/monitor/data-source-state`）是**已接受的参考页等价接入**，
  其查询字段、列定义、状态标签语义、接口与分页策略仍属该 Feature 专属，**不是**可直接复制的业务页面。
- **使用触发条件**：新建查询列表页、对查询列表页做结构性调整、修改公共交互，
  或评估既有页面迁移时，必须先阅读上述三份入口文档，并优先评估复用该模板与公共组件；
  若业务差异确实不适用，必须记录差异与理由，不得静默复制一套平行实现。
- **授权边界**：模板文档批准与公共组件最终接受**不等同于**页面迁移授权，也**不等于**其他页面已迁移。既有页面是否迁移必须**单独评估**，
  并经项目负责人**明确授权**；当前**未授权**其他页面迁移，**未选择**试点页面。
- **计数口径**：原正式验收 17 项、补充正式验收 21 项；补充 21 项**包含**原 17 项在纠正后提交上的
  重新重放，两者是**包含关系而非并列关系**，**不得**把两者相加累计为“独立用例总数”；权威验收覆盖为补充验收 `21/21` PASS。

## 新增／编辑弹窗公共视觉模板基线入口（**设计基线已批准；公共 CSS 已实现、代码复审通过；首个页面已接入并通过远程复审，负责人已反馈人工测试无问题**）

新增／编辑业务弹窗公共视觉模板设计基线**已批准**（`approval_status=APPROVED_BY_PROJECT_OWNER`）：[docs/baseline/create-edit-dialog-visual-template/](./create-edit-dialog-visual-template/README.md)。
该模板面向**新增／编辑业务主弹窗**的视觉层（配置项标签排版、黑色主提交按钮、字段错误呈现的视觉规格、
弹窗容器安全边距与内容滚动原则、基础可访问性视觉）。由纯文档任务 `CREATE-EDIT-DIALOG-VISUAL-TEMPLATE-BASELINE-DRAFT-001`（R0）
建立、经 R1／R2 定向纠错后由项目负责人于 `2026-09-30` 批准（**批准范围只覆盖文档设计契约**）；
**公共 CSS 预设已由独立实现任务落地并已通过远程代码复审**、**Vue 组件未创建**；
项目负责人**仅**批准 `/config/client`（探针端管理）**新增／编辑业务主弹窗**首个接入（该接入**已实现并通过远程代码复审**，负责人已作人工测试无问题反馈，**非**正式验收）；**其余页面未授权**。

```text
create_edit_dialog_visual_template_document_status=APPROVED
create_edit_dialog_visual_template_baseline_status=APPROVED
create_edit_dialog_visual_template_approval_status=APPROVED_BY_PROJECT_OWNER
create_edit_dialog_visual_template_approval_date=2026-09-30
create_edit_dialog_visual_template_approved_reviewed_commit=45ce16dffbf2747abeb75d4d6c43bc57165043c8
implementation_status=PUBLIC_CSS_IMPLEMENTED_VUE_NOT_CREATED
public_css_status=IMPLEMENTED_FIRST_PAGE_ADOPTED_REVIEW_APPROVED
public_css_code_review_status=APPROVED
public_css_code_review_date=2026-09-30
public_css_code_review_objects=c8785e18dc3014396cf45534315ab0f10dbbe94d,8434b884904a34bed51a2d8364e217efb605f06c
public_vue_component_status=NOT_CREATED
formal_acceptance_execution_status=NOT_EXECUTED
page_adoption_authorization_status=PAGE_ADOPTION_AUTHORIZED_CLIENT_CONFIG_CREATE_EDIT_MAIN_DIALOG_ONLY
page_adoption_decision_status=DECIDED_AND_GRANTED_FOR_CLIENT_CONFIG_CREATE_EDIT_MAIN_DIALOG_ONLY
page_adoption_implementation_status=IMPLEMENTED
page_adoption_code_review_status=APPROVED
page_adoption_code_review_date=2026-09-30
page_adoption_code_review_approved_objects=d878c3d7c95b482ee47b2d08571531cbad3b06fd,bc22adab7a655d9587049dea0318e8a64869652f
page_adoption_code_review_r0_range=ab4d49766d089c741159c2c86861f6af7e74b29b..d878c3d7c95b482ee47b2d08571531cbad3b06fd
page_adoption_code_review_r0_conclusion=CHANGES_REQUIRED
page_adoption_owner_manual_test_feedback=NO_ISSUE_REPORTED
page_adoption_owner_manual_test_feedback_date=2026-09-30
page_adoption_owner_manual_test_feedback_scope=CLIENT_CONFIG_CREATE_EDIT_MAIN_DIALOG_MANUAL_TEST_ONLY
page_adoption_owner_manual_test_feedback_is_formal_acceptance=NO
migrated_page_count=1
migrated_page_count_scope=REAL_BUSINESS_PAGES_WITH_CED_DIALOG_ROOT_CLASS_OPT_IN
registered_token_count=17
current_next_entry=CHATGPT_REMOTE_CREATE_EDIT_DIALOG_CLIENT_CONFIG_FIRST_ADOPTION_REVIEW_AND_OWNER_FEEDBACK_CLOSEOUT_REVIEW
```

- **当前状态**：**设计基线已批准**；**公共 CSS 预设已实现并已通过远程代码复审**
  （`public_css_status=IMPLEMENTED_FIRST_PAGE_ADOPTED_REVIEW_APPROVED`、`public_css_code_review_status=APPROVED`，
  复审对象 R0 `c8785e1`／R1 `8434b88`）、**公共 Vue 组件未创建**（`NOT_CREATED`）、
  **已授权并接入首个页面**（`/config/client` 新增／编辑主弹窗；
  `page_adoption_authorization_status=PAGE_ADOPTION_AUTHORIZED_CLIENT_CONFIG_CREATE_EDIT_MAIN_DIALOG_ONLY`、
  `page_adoption_implementation_status=IMPLEMENTED`、`page_adoption_code_review_status=APPROVED`、
  `page_adoption_owner_manual_test_feedback=NO_ISSUE_REPORTED`（`2026-09-30`，**非**正式验收）、
  `migrated_page_count=1`）、**其余任何页面仍未授权**、**未做正式验收**（`formal_acceptance_execution_status=NOT_EXECUTED`）；
  本节仅为**导航补充**，权威状态块以模板目录 `README.md` 文首为准。
- **与其它模板的关系**：与 `list-table-visual-template`（表格层）、`query-list-page-template`（页面层）
  **正交**（弹窗层），三者不互相并入、不复用彼此标记／类名／令牌命名空间。
- **排除范围**：启用／停用／删除确认框、数据源业务属性与命名策略子弹窗、表格模板、API／后端／数据库、
  现行业务校验与提交关闭时序。
- **页面接入代码复审时序**：R0 接入提交 `d878c3d7c95b482ee47b2d08571531cbad3b06fd` 经 ChatGPT 从远程 Git
  复审（区间 `ab4d49766d089c741159c2c86861f6af7e74b29b..d878c3d7c95b482ee47b2d08571531cbad3b06fd`）结论为
  `CHANGES_REQUIRED`——**产品代码接入、测试与只读浏览器证据未发现需改代码的阻塞项**，但模板设计契约仍留有
  「页面接入未授权」等过时**现行**表述；该纯文档口径矛盾已由 R1 定向纠错任务
  `CREATE-EDIT-DIALOG-CLIENT-CONFIG-FIRST-ADOPTION-001-R1`（提交 `bc22ada`）修正，
  该 R1 纠错经 ChatGPT 从远程 Git 独立复审（区间 `d878c3d7c95b482ee47b2d08571531cbad3b06fd..bc22adab7a655d9587049dea0318e8a64869652f`）
  结论 **`APPROVED`**——**本次首个页面接入及 R1 文档纠错已通过远程复审**。
  **R0 复审 `CHANGES_REQUIRED` 为历史事实，不改写为 `APPROVED`。**
- **负责人反馈（2026-09-30）**：项目负责人原话「我人工测试过了，没有问题」——
  **范围仅**本次 `/config/client` 新增／编辑主弹窗接入后的**实际页面人工测试**；
  **不**推断其逐一覆盖任何 AC、视口、数据样本、数据库写入路径或其他页面，**不**构成 157 条整体正式验收通过。
  此前主列表行高／单行高亮等反馈属**其他时点与任务**，不作本次证明。
- **下一入口**：`CHATGPT_REMOTE_CREATE_EDIT_DIALOG_CLIENT_CONFIG_FIRST_ADOPTION_REVIEW_AND_OWNER_FEEDBACK_CLOSEOUT_REVIEW`
  ——由 ChatGPT 从远程 Git 对**本次文档收口**作独立只读复审（R1 代码／文档复审已完成，**不再**作为现行待办）；
  其余页面接入仍须**单独评估与授权**，模板级批量迁移与试点**未作出**。
  **本次文档推送成功 ≠ 文档收口远程复审通过；远程复审通过 + 负责人反馈无问题 ≠ 157 条整体正式验收通过，也不授权其他页面接入。**
- **公共 CSS 代码复审时序**：R0 提交 `c8785e18dc3014396cf45534315ab0f10dbbe94d` 远程代码复审
  `CHANGES_REQUIRED`——**三处发现**：①令牌 17 vs 15 口径不一致（已批准设计登记表中的 2 个 Feature 令牌 `--ced-label-gap`、`--ced-submit-bg-loading` 在 R0 未登记、未被消费）；
  ②现行文档自相矛盾（状态块称已实现，正文仍标 `NOT_CREATED`）；③真实 EP 各状态浏览器证据不足
  （夹具未加载 `element-plus/dist/index.css`，禁用态取自浏览器默认样式）。
  已由 `CREATE-EDIT-DIALOG-VISUAL-TEMPLATE-PUBLIC-CSS-IMPLEMENTATION-001-R1` 定向纠错：
  **补齐 `ced-label-row`／`--ced-label-gap` 与加载态 `--ced-submit-bg-loading` 的真实消费点，令牌登记回归批准的 17 个**；
  **逐项收敛现行文档时态**；**重建加载真实 Element Plus 样式与真实 Vue/EP 组件 DOM 的隔离夹具证据**；
  R1 提交 `8434b884904a34bed51a2d8364e217efb605f06c` 远程代码复审 **`APPROVED`**（时点 `2026-09-30`）。
- **设计基线复审与批准时序**：R0 提交 `ad7a4b741714a229a8a8a250f8ee960447e33355` 远程复审 `CHANGES_REQUIRED`
  （两处阻塞：差异值缺省口径、回退路径）；R1 提交 `b8ba2f6cab713326a1fdd70a875b743c5190cbe4` 定向纠错后
  远程复审 `CHANGES_REQUIRED`（仅导航不一致）；R2 提交 `45ce16dffbf2747abeb75d4d6c43bc57165043c8`
  远程复审 **`APPROVED`**；项目负责人随后于 **`2026-09-30`** 批准设计基线。
  **设计基线批准 ≠ 公共 CSS 代码复审通过 ≠ Vue 组件已存在 ≠ 页面已接入 ≠ 正式验收通过**；
  `CHANGES_REQUIRED`／提交成功均**不等于**获批。

## 列表表格视觉模板基线入口

列表表格视觉模板基线（**基线内容已批准**）：[docs/baseline/list-table-visual-template/](./list-table-visual-template/README.md)。
该模板面向**页面主列表表格**：表头、正文、间距、边框、行高策略、长文本与扩展边界。
由纯文档任务 `LIST-TABLE-VISUAL-TEMPLATE-BASELINE-001` 建立、R1 定向修订后，
经 ChatGPT 远程 Git R1 复审（`REVIEW_PASS`）并由项目负责人于 2026-09-21 批准
（`approval_scope=BASELINE_CONTENT_ONLY`）。批准**只**覆盖**基线内容**；
公共代码与数据源管理**主列表**的等价接入随后由独立实施任务实现，
经项目负责人于 2026-09-22 目测通过，已完成本地正式验收，
并由项目负责人于 2026-09-22 **最终接受并关闭**
（`IMPLEMENTED_ACCEPTED`，`final_acceptance_status=ACCEPTED_BY_PROJECT_OWNER`）；
**未**迁移任何页面。

主要入口：

- 目标、适用范围、参考实现与状态：[list-table-visual-template/README.md](./list-table-visual-template/README.md)
- 模板职责与候选实现方案（基线当时未定案；下游已定案并落地）：[list-table-visual-template/DESIGN.md](./list-table-visual-template/DESIGN.md)
- 参考实现视觉事实与可提取规则：[list-table-visual-template/UI.md](./list-table-visual-template/UI.md)
- 全量 `el-table` 盘点矩阵与候选分类：[list-table-visual-template/MIGRATION.md](./list-table-visual-template/MIGRATION.md)
- 公共实现详细设计（**已批准**；实现已落地、目测通过并通过本地正式验收）：[list-table-visual-template/SHARED_COMPONENT_DESIGN.md](./list-table-visual-template/SHARED_COMPONENT_DESIGN.md)

当前状态：

```text
list_table_visual_template_document_status=APPROVED
list_table_visual_template_design_status=BASELINE_APPROVED
project_owner_approval_status=APPROVED
project_owner_approval_date=2026-09-21
approval_scope=BASELINE_CONTENT_ONLY
approved_baseline_source_commit=575379895c4c57fd3df7e0d0ce27c1f6841d2f17
shared_implementation_design_status=APPROVED
shared_implementation_design_approval_status=APPROVED
shared_implementation_status=IMPLEMENTED_ACCEPTED
reference_page=数据源管理
reference_page_integration_status=IMPLEMENTED_ACCEPTED
project_owner_visual_review_status=PASS
project_owner_visual_review_date=2026-09-22
formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL
formal_acceptance_pass_count=14
formal_acceptance_fail_count=0
formal_acceptance_blocked_count=0
formal_acceptance_not_run_count=0
chatgpt_remote_formal_acceptance_review_status=REVIEW_PASS
chatgpt_remote_formal_acceptance_review_blocking_finding_count=0
chatgpt_remote_formal_acceptance_reviewed_commit=8501416e750c7eb8547c7f922b1bed3545c7cb17
shared_implementation_project_owner_acceptance_status=APPROVED
final_acceptance_status=ACCEPTED_BY_PROJECT_OWNER
shared_implementation_completion_status=COMPLETED
project_owner_final_acceptance_decision=APPROVED
project_owner_final_acceptance_date=2026-09-22
pending_project_owner_acceptance=NO
page_migration_status=NOT_STARTED
page_migration_authorization_status=NOT_GRANTED
candidate_inventory_status=COMPLETED_APPROVED_AS_BASELINE_INVENTORY
final_acceptance_scope=SHARED_IMPLEMENTATION_AND_DATA_SOURCE_REFERENCE_PAGE_INTEGRATION_ONLY
current_next_entry=NONE_SHARED_IMPLEMENTATION_FINAL_ACCEPTED_AND_CLOSED_NO_PAGE_MIGRATION_AUTHORIZED
```

**批准基线 ≠ 批准详细设计 ≠ 批准实现 ≠ 通过正式验收 ≠ 项目负责人最终接受 ≠ 批准页面迁移**：
公共实现详细设计已**获批**（ChatGPT 远程 R2 复审 `REVIEW_PASS`、
`blocking_finding_count=0`，项目负责人于 2026-09-21 批准，
`approval_scope=SHARED_IMPLEMENTATION_DETAILED_DESIGN_ONLY`）；
公共实现与数据源管理**主列表**的等价接入已**实现**、经项目负责人于 2026-09-22 目测**通过**，
由独立正式验收任务 `LIST-TABLE-VISUAL-TEMPLATE-SHARED-IMPLEMENTATION-FORMAL-ACCEPTANCE-001`
完成**本地正式验收**（`formal_acceptance_execution_status=EXECUTED_PASSED_LOCAL`，
14/14 PASS，`fail=0 / blocked=0 / not_run=0`），
再由独立收口任务 `LIST-TABLE-VISUAL-TEMPLATE-SHARED-IMPLEMENTATION-FINAL-ACCEPTANCE-CLOSEOUT-001`
记录 ChatGPT 对正式验收提交 `8501416e750c7eb8547c7f922b1bed3545c7cb17` 的复审结论
（`REVIEW_PASS`、`blocking_finding_count=0`），并由项目负责人于 2026-09-22
**最终接受并关闭**该实现
（`shared_implementation_status` / `reference_page_integration_status` 均为
`IMPLEMENTED_ACCEPTED`，`final_acceptance_status=ACCEPTED_BY_PROJECT_OWNER`）。
**本次最终接受范围仅限**公共实现与数据源管理参考页等价接入，
**不**代表批准探针端管理、数据订阅或其他任何业务页面迁移；
任何页面迁移**未授权**（`page_migration_authorization_status=NOT_GRANTED`）。
**未经项目负责人再次明确批准不得修改任何代码、不得迁移任何页面**。

- **参考实现**：数据源管理主列表（`/config/data-source`）是**参考实现事实来源**，
  **不是**可直接复制的业务页面；其列定义、状态标签语义、行操作与固定列均属该 Feature 专属。
- **与查询列表页模板的关系**：两层**正交、可组合**——查询列表页模板覆盖**页面层**
  （标题 / 查询区 / 结果区 / 刷新工具栏 / 请求交互），本模板覆盖**表格层**
  （表头 / 正文 / 间距 / 边框 / 行高 / 长文本 / 扩展边界）。本模板**不并入**前者、
  **不**扩大前者适用范围、**不**改写其已批准规范。
- **授权边界**：本模板**基线内容已批准**，公共实现**详细设计已批准**（仅设计文档），
  公共实现与数据源管理参考页接入**已实现、目测通过、本地正式验收通过，并经项目负责人最终接受**
  （`IMPLEMENTED_ACCEPTED`，`final_acceptance_status=ACCEPTED_BY_PROJECT_OWNER`）；
  本次最终接受范围**仅限**公共实现与数据源管理参考页等价接入，
  **任何其他页面迁移均未授权**。
  未来每个页面需**独立评估、独立授权、独立实现、独立目测、独立验收**。

## 文档权威边界

- 项目级基线（本目录）与 Feature 级基线（docs/features/）承载正式结论；[项目基线报告](reports/)等过程材料不冒充正式基线（CLAUDE.md §3.3）。
- 正式下发的功能任务提示词存入该功能的 `prompts/`，纳入 Git，并由功能 README 链接。其他提示词及执行报告按[开发规则](./DEVELOPMENT_RULES.md) §11 分类留存。

## 新会话必读顺序

1. 本文件（docs/baseline/README.md）定位导航；
2. 六份项目级基线（PROJECT → ENVIRONMENT → ARCHITECTURE → DEVELOPMENT_RULES → PROJECT_STATUS → DOMAIN_GLOSSARY）；
3. 接手具体功能时，进入[功能总索引](../features/README.md)，打开目标功能 README，确认当前进度、待确认事项和下一步，再按任务读取专项基线；
4. 已批准数据库基线（docs/database/）按需读取。

## 修改边界

项目级基线只能通过**独立基线维护任务**修改，并由**用户批准**；普通业务任务不得顺手修改。修改需遵守 CLAUDE.md §7 与 DEVELOPMENT_RULES.md。

## 当前状态与核验提交

- 六份项目级基线状态：`APPROVED`（ChatGPT 第二轮复审 PASS + 用户于 2026-08-27 明确正式批准，批准任务 PROJECT-BASELINE-APPROVAL-CLOSEOUT-001，批准内容提交 `b054718`）。
- 恢复任务执行基线：`6dc22ecd67b7268ae3ee4761f5412c1e7b50ce5c`。
- 恢复草案首次入库提交：`a6f51f8a8ff984bc946a4e2ccaccbf56692722fe`（六份草案首次进入 Git）。
- 本轮修订结果提交：见 `docs/baseline/reports/PROJECT-BASELINE-DOCUMENTATION-REVIEW-FIX-001.md` 及 Git 历史。
- 批准收口结果提交：见 `docs/baseline/reports/PROJECT-BASELINE-APPROVAL-CLOSEOUT-001.md` 及 Git 历史。
- 批准流程状态：ChatGPT 第二轮复审通过 → 用户正式批准 → Git 状态已收口。
- Feature 总索引（docs/features/README.md）与具体 Feature 未随项目级基线批准，仍按各自状态处理；Feature 总索引仍为 `DRAFT_PENDING_USER_REVIEW`。
