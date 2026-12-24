# SERVER-CONFIG-REDESIGN-FRONTEND-001-R1 · 第 4 步前端复审修正

## 1. 目标和版本

[前端首版 511cf808](https://github.com/acmilan1982/cdc-config-platform/commit/511cf808e6954db708309bd0c67e74a0677b9695) 远端复审结论为 CHANGES_REQUIRED。本轮只处理 P01～P03。最高状态为本地修正、测试及构建完成，待远端复审。

在 /agent/cdc-config-platform 遵守根目录 CLAUDE.md 和[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)。先核对 develop、HEAD、远端、索引、工作区及环境。工作基准为下发指令中的登记提交，其唯一父提交应为 `511cf808e6954db708309bd0c67e74a0677b9695`，仅新增本提示词和修改功能 README。仅在下发指令授权后允许 fetch 和快进到登记版。不得读取、暂存或覆盖预存的 .claude/settings.local.json。遇分叉、版本不符、工作区冲突或环境预检失败，停止报告。

阅读[功能入口](../README.md)、[首版提示词](./SERVER-CONFIG-REDESIGN-FRONTEND-001.md)与[首版报告](../reports/SERVER-CONFIG-REDESIGN-FRONTEND-001/REPORT.md)。依据[需求 §21](../REQUIREMENTS.md#sc-redesign)、[验收 §7](../ACCEPTANCE.md#sc-redesign-ac)、[总体设计 §20](../DESIGN.md#sc4-design)、[界面 §21](../UI.md#sc4-ui)、[接口 §12](../API.md#sc4-api)及 SC-API-041。其余批准行为及参考样式沿用首版。

## 2. 修改范围

- 仅按需修改 frontend/src/views/server-config/ 内的 ServerConfigPage.vue、ConfigValueEditor.vue、configRules.ts、ServerConfigPage.spec.ts 和 configRules.spec.ts。
- 仅更新功能 README 的第 4 步状态和 R1 任务行，新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-FRONTEND-001-R1/REPORT.md。保留首版报告、历史任务、提示词和验收记录。
- 不改整体布局、公共模块、API 契约、路由、后端、数据库、依赖、锁文件和构建配置。若需扩围，先说明原因并报审。禁止连接真实业务接口、数据库、Kafka、ZooKeeper，禁止启停服务、部署、迁移或进入第 5 步。

## 3. 修正与回归要求

### P01 非法当前值应能看到原文

定义正常但可编辑值非法时，在对应行显示原值、原因及修正入口。现有 INTEGER 保留原始输入。SWITCH 的“未确定”、RADIO 的未选中状态和 CHECKBOX 的勾选状态均不能替代非法原文。用原始字符串展示，不能从规范化结果或拆分后的 token 反推。空值明确标注，纯空白与空 token 可辨识，长文本折行。使用 Vue 纯文本插值，禁止 HTML 注入和日志输出。有效时不增加冗余原值行。

- 验证布尔 TRUE、单选 ZIP、多选 DORIS,Postgres、doris,,mysql、末尾逗号、空值和含 HTML 字样的输入。检查原有大小写、空格和分隔符未被静默改写。不得自动代选、自动修复或在加载和切换分类时产生修改。
- 只在用户主动修正后更新值和错误计数。修正后消除错误，撤销后恢复原值和非法状态。确认框仍能核对原值及规范新值。保留最后一项不能取消、未知类型不可提交和跨组定位行为。
- 严格区分定义异常。40212 仍整页阻断，仅展示批准的错误信息和重试入口，不得泄露配置值、原始 JSON 或旧表单。

### P02 保存上限按全页实际变更计算

对齐后端 200 条上限。以各组汇总后的实际变更行数为准，排除只读、未改及规范等价项。复用同一限制及判定，保存入口、确认动作和发起 POST 前均应受保护。超过上限时在页面明确显示当前变更数、上限以及减少修改的提示，不能仅置灰。保持切换、继续编辑、撤销可用，降回上限内后重新按全页校验决定能否保存。

- 模拟跨组 201 项可编辑记录，200 项实际变更允许确认，验证恰好一次 POST、200 个唯一主键且每项仅含 `idServerConfig` 和规范化的 `configValue`。201 项变更明确提示、不提交，不能截断或自动拆批。恢复一项后验证可再次提交。用另一组含未修改、只读或规范等价值的样例证明限制与总行数无关。
- 保持失败保留编辑、成功后只重载、防重复提交以及后端业务错误处理。不得改变整批事务语义。

### P03 主键必须作为普通字符串处理

将 ServerConfigPage.vue 的普通对象编辑缓存替换为响应式 Map<string, string>，按 idServerConfig 精确读写。覆盖初始化、取值、变更比较、删除、撤销、成功加载、保存、40212 及其他清空路径。区分没有编辑记录和编辑为空串，保留前导零，不按 Key 或数值主键合并。检查确认明细、请求载荷与错误定位均使用同一记录身份。

- 使用 constructor、toString、__proto__ 与普通字符串主键混合的模拟记录，包含重复配置 Key。首次加载不得误判修改或抛异常。验证跨分类独立编辑、清空输入、恢复单项、撤销全部、确认明细及 POST 主键原样返回，保存后重载无旧编辑残留。

## 4. 验证、报告与停止点

以现有 Vitest 和 Vue Test Utils 挂载真实页面及编辑控件，模拟请求边界。新增回归应验证用户可见内容及实际调用次数、载荷，避免只检查源码。保留原有未变行为测试。使用已安装工具，在 frontend 下依次执行以下命令。

```bash
npx vitest run src/views/server-config src/api/serverConfig.spec.ts
npm test
npm run build
```

不安装依赖、不跳测、不改测试配置。按 CLAUDE.md §17 处理失败。报告列实际基准、文件、三项修正及关键断言、命令与退出码、通过/失败/跳过统计、构建结果和未验证范围。检查新增及已有文件差异、敏感信息、格式及构建产物。保留 SC-RDAC-01～24 的 NOT_RUN 和历史 66 项结论，真实联调与视觉确认留至第 5 步。

仅保留本地工作副本，禁止 git add、commit、push。按 CLAUDE.md §22 回传结果简述、完整文件清单、报告路径、风险及 AGENT_TASK_RESULT。停止并等待复审及单独发布授权。
