# 中心端配置

从「配置管理 → 中心端配置」进入页面，路由为 `/config/server`。运维人员可以查看中心端的配置说明和值，编辑允许修改的配置项，并通过“保存全部”统一提交。

## 当前版本与下一步

2026-08-29 已接受本版查询与保存功能。实现状态为 `IMPLEMENTED_ACCEPTED`，正式验收状态为 `ACCEPTED`。66 项验收用例全部通过，失败、阻断、未执行各 0 项。负责人最终人工测试确认的范围为“保存、刷新、恢复”。逐项结果及证据见[验收基线 §4、§6](./ACCEPTANCE.md)。

### 2026-12-24 分类卡片改版（需求、验收标准与详细设计已批准）

阶段 5 已完成。本轮需求与验收依据为[需求 §21](./REQUIREMENTS.md#sc-redesign)与[验收 §7](./ACCEPTANCE.md#sc-redesign-ac)。下方当前行为及原有任务记录仍对应已接受版本。

- 已收到开发库只读核验结果，8 条记录均属于 Server001。未读取配置值，003、008 的存量值兼容性尚未核验。
- 本轮需求包括增加分类表及五个展示字段，调整 003 上限和 008 配置键。任一控件配置异常时整页显示错误，禁止弹窗和部分展示。
- 2026-12-24，项目负责人批准提交 [a51e19eb](https://github.com/acmilan1982/cdc-config-platform/commit/a51e19eb53bfc62a679e505b0e3e730590cc4beb)（`a51e19eb53bfc62a679e505b0e3e730590cc4beb`）中的需求 §21 和验收标准 §7。批准任务为 `SERVER-CONFIG-REDESIGN-BASELINE-APPROVAL-001`。本次批准仅覆盖需求与验收标准，详细设计待审，实施未开始，24 项专项验收均为 `NOT_RUN`。
- 2026-12-24，项目负责人批准[详细设计版本 429140a6](https://github.com/acmilan1982/cdc-config-platform/commit/429140a6b7005783ff353d12982bcf6269cb3aca)（`429140a6b7005783ff353d12982bcf6269cb3aca`）。批准任务为 `SERVER-CONFIG-REDESIGN-DESIGN-APPROVAL-001`。批准范围（`APPROVED`）包括[总体设计 §20](./DESIGN.md#sc4-design)、[数据库 §19](./DATABASE.md#sc4-database)、[接口 §12](./API.md#sc4-api)和[界面 §21](./UI.md#sc4-ui)。项目级基线影响见数据库 §19.5，尚未改写物理现状。
- 下一步进入阶段 6，登记实施步骤，准备 003、008 存量兼容性核验与迁移脚本任务。尚未下发实施任务，数据库变更需单独授权。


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
