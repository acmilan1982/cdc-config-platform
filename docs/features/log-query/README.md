# 日志查询

从「运行监控 → 日志查询」进入 `/monitor/log-query`。功能开放时默认查询当天的错误日志；首次切换到正确日志时显示默认条件和查询引导，由用户点击“查询”发起请求。列表每页 100 条，使用游标向前、向后翻页。

## 当前实现与验收范围

| 项目 | 仓库记录 |
|---|---|
| 功能实现 | 前后端已实现并执行开发阶段验收。后续游标翻页与正确日志首次查询行为已调整并完成 R1 专项测试，调整报告记录为 `IMPLEMENTED_PENDING_REVIEW`。见[开发阶段验收](./reports/LOG-QUERY-DEVELOPMENT-ACCEPTANCE-EXECUTION-001.md)和[调整及 R1 报告](./reports/LOG-QUERY-CURSOR-CORRECT-TAB-ADJUSTMENT-001.md)。 |
| 负责人视觉补验 | 2026-08-25，负责人在开发页面确认五项操作：正确日志首次切换显示未查询引导、手动查询显示加载态、查询成功后表格替换引导、切回 Tab 保留结果且不重复查询、错误日志超过 100 条时可翻到下一页。见[视觉补验报告 §2](./reports/LOG-QUERY-USER-VISUAL-ACCEPTANCE-SUPPLEMENT-001.md)。 |
| 验收用例与最终接受 | 补验结合人工确认、组件和接口模拟测试等证据，17 项从未执行转为通过，另有 3 项解除阻断后仍待执行。补验后的 184 项中，130 项通过、44 项未执行、5 项阻断、5 项延期至物理设计阶段。功能整体正式验收尚未完成最终接受收口。 |
| 后续入口 | 补验报告记录的下一步是复审补验证据。生产启用另需满足物理设计、性能验收及审批条件；按现行基线，生产开关 `CDC_LOG_QUERY_ENABLED` 应保持 `false`。 |

## 专项基线与代码入口

| 查阅目的 | 入口 |
|---|---|
| 页面范围、双 Tab 查询行为和开放条件 | [需求基线](./REQUIREMENTS.md) |
| 用例定义与逐项执行状态 | [验收基线](./ACCEPTANCE.md) |
| 查询流程、游标及数据库访问设计 | [整体设计](./DESIGN.md) |
| 请求参数、响应和错误码 | [接口契约](./API.md) |
| 筛选、列表、详情与交互状态 | [界面设计](./UI.md) |
| 前端页面与接口调用 | [LogQueryPage.vue](../../../frontend/src/views/log-query/LogQueryPage.vue)、[logQuery.ts](../../../frontend/src/api/logQuery.ts) |
| 后端请求入口与查询实现 | [LogQueryController.java](../../../backend/src/main/java/com/bsoft/cdcconfig/logquery/controller/LogQueryController.java)、[LogQueryServiceImpl.java](../../../backend/src/main/java/com/bsoft/cdcconfig/logquery/service/impl/LogQueryServiceImpl.java) |

## 本轮文档任务

| 步骤 | 任务 | 状态 |
|---|---|---|
| 建立功能入口 | [LOG-QUERY-README-001 · 补建 README](./prompts/LOG-QUERY-README-001.md) | 已补建入口并接通总索引 |
