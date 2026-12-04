# 数据订阅

从「配置管理 → 数据订阅」进入，路由为 `/config/subscribe`。每条订阅配置一个源库、一组源表及一个或多个目标库。

## 当前版本与下一步

正式验收已接受（`IMPLEMENTED_ACCEPTED`、`ACCEPTED`）。现行基线覆盖 107 条需求，126 项验收全部通过，失败、阻断、未执行各 0 项。负责人独立上机试用的范围与结论，在本功能基线和收口报告中尚无单独记录。见[验收标准与结果](./ACCEPTANCE.md)和[正式验收收口报告](./reports/DATA-SUBSCRIPTION-FORMAL-ACCEPTANCE-CLOSEOUT-001.md)。

本轮工作为补建文档入口。后续功能调整待负责人确定具体目标，再登记步骤与任务。

| 步骤 | 任务 | 状态 |
|---|---|---|
| 建立功能入口 | [DATA-SUBSCRIPTION-README-001 · 补建 README](./prompts/DATA-SUBSCRIPTION-README-001.md) | 已补建功能入口并更新总索引 |

## 页面行为与生效边界

- 列表展示有效订阅（`FG_ACTIVE='1'`），可按源库、目标库筛选。详情从已保存的配置读取；新增和编辑时可按 Schema 选择源表。
- 平台将新增、编辑写入 `CDC_DATA_SUBSCRIBE`，删除经二次确认后按主键物理删除。
- **配置变更需重启相关 `sync-client` 后才生效。** 页面提示重启要求；重启由运行维护环节执行，页面仅能确认配置库的操作结果。

## 专项基线

| 要了解的内容 | 入口 |
|---|---|
| 列表、新增、编辑、删除及异常数据处理 | [需求基线](./REQUIREMENTS.md) |
| 验收用例、执行结果与证据 | [验收基线](./ACCEPTANCE.md) |
| 前后端协作、源表校验与保存流程 | [整体设计](./DESIGN.md) |
| 接口参数、响应及错误处理 | [接口契约](./API.md) |
| 列表、弹窗、控件及交互状态 | [界面设计](./UI.md) |
| 订阅表与数据源表的读取、写入及事务 | [数据库设计](./DATABASE.md) |

## 关键代码入口

| 入口 | 用途 |
|---|---|
| [DataSubscribePage.vue](../../../frontend/src/views/data-subscribe/DataSubscribePage.vue) | 列表与操作入口 |
| [subscription.ts](../../../frontend/src/api/subscription.ts) | 前端 API 调用 |
| [SubscriptionController.java](../../../backend/src/main/java/com/bsoft/cdcconfig/subscription/controller/SubscriptionController.java) | 后端请求入口 |
| [SubscriptionServiceImpl.java](../../../backend/src/main/java/com/bsoft/cdcconfig/subscription/service/impl/SubscriptionServiceImpl.java) | 订阅配置的查询与维护 |
| [SourceMetadataServiceImpl.java](../../../backend/src/main/java/com/bsoft/cdcconfig/subscription/service/impl/SourceMetadataServiceImpl.java) | 源库元数据读取 |
