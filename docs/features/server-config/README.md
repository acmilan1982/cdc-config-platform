# 中心端配置

从「配置管理 → 中心端配置」进入页面，路由为 `/config/server`。运维人员可以查看中心端的配置说明和值，编辑允许修改的配置项，并通过“保存全部”统一提交。

## 当前版本与下一步

2026-08-29 已接受本版查询与保存功能。实现状态为 `IMPLEMENTED_ACCEPTED`，正式验收状态为 `ACCEPTED`。66 项验收用例全部通过，失败、阻断、未执行各 0 项。负责人最终人工测试确认的范围为“保存、刷新、恢复”。逐项结果及证据见[验收基线 §4、§6](./ACCEPTANCE.md)。

### 2026-12-24 分类卡片改版（待审）

本轮处于阶段 2，状态为 `DRAFT_PENDING_USER_REVIEW`。请先审阅[需求 §21](./REQUIREMENTS.md#sc-redesign)与[验收 §7](./ACCEPTANCE.md#sc-redesign-ac)。下方当前行为及原有任务记录仍对应已接受版本。

- 已收到开发库只读核验结果，8 条记录均属于 Server001。未读取配置值，003、008 的存量值兼容性尚未核验。
- 本轮拟增加分类表及五个展示字段，调整 003 上限和 008 配置键。任一控件配置异常时整页显示错误，禁止弹窗和部分展示。
- 下一步由负责人审阅并批准本轮需求与验收标准，再修订适用设计与项目数据库基线。尚未下发实施任务，未执行数据库变更或本轮验收。


| 所属步骤 | 任务 | 当前结果 |
|---|---|---|
| 建立功能入口 | [SERVER-CONFIG-README-001 · 补建功能 README](./prompts/SERVER-CONFIG-README-001.md) | 已补建功能入口并更新总索引，相对链接已核对。 |

## 当前行为与边界

- 页面从 `CDC_SERVER` 确定唯一中心端，按其 `SERVER_ID` 读取 `CDC_SERVER_CONFIG`，并按 `ID_SERVER_CONFIG` 升序展示。
- 只读配置仅展示；可编辑配置只允许修改 `CONFIG_VALUE`。具体配置键的编辑条件和允许值见[需求基线 §10–12](./REQUIREMENTS.md)。
- 保存时服务端逐项重查配置归属、可编辑性和值。整批在一个事务中保存，任一项失败则整批回滚。见[数据库设计 §11](./DATABASE.md)。

## 专项基线导航

| 要了解或调整的内容 | 入口 |
|---|---|
| 功能范围、配置键规则、校验条件 | [需求基线](./REQUIREMENTS.md) |
| 验收标准、已执行用例及证据 | [验收基线](./ACCEPTANCE.md) |
| 加载、编辑、保存及失败处理的完整流程 | [整体设计](./DESIGN.md) |
| 查询和保存的请求、响应与错误码 | [接口契约](./API.md) |
| 配置说明、编辑控件、确认框及交互状态 | [界面设计](./UI.md) |
| 两表的读取、关联、可写字段及事务边界 | [数据库设计](./DATABASE.md) |

## 代码入口

| 位置 | 用途 |
|---|---|
| [ServerConfigPage.vue](../../../frontend/src/views/server-config/ServerConfigPage.vue) | 页面展示、配置编辑与保存交互 |
| [serverConfig.ts](../../../frontend/src/api/serverConfig.ts) | 前端查询与保存请求 |
| [ServerConfigController.java](../../../backend/src/main/java/com/bsoft/cdcconfig/serverconfig/controller/ServerConfigController.java) | `GET /api/server-config` 和 `POST /api/server-config/save` |
| [ServerConfigServiceImpl.java](../../../backend/src/main/java/com/bsoft/cdcconfig/serverconfig/service/impl/ServerConfigServiceImpl.java) | 服务端加载、校验及事务保存 |
