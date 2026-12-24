# SERVER-CONFIG-REDESIGN-BACKEND-001 · 中心端配置分类卡片改版第 3 步

## 1. 目标与起点

仅实现后端查询、编辑判定和事务保存，补充自动化测试并提交本地复审材料。第 2 步已完成，禁止重跑。任务登记前的 develop 为 `2bfdfca4b3e9d4fc1dfc96b27f41c3b3e9387f61`。实际工作基准是下发指令给出的登记提交，核对其父提交为上述版本，差异仅为本提示词和功能 README。

遵循根目录 CLAUDE.md 及项目开发流程。先核对分支、工作区、索引、HEAD 与远端。只有下发指令明确允许时才可 fetch 与快进同步到登记版。保护既有 .claude/settings.local.json 修改，不读取、不覆盖、不纳入任务。出现分叉、范围冲突、远端版本不符或环境预检失败时停止报告。

阅读[功能入口](../README.md)、[需求 §21](../REQUIREMENTS.md#sc-redesign)、[验收 §7](../ACCEPTANCE.md#sc-redesign-ac)、[总体设计 §20](../DESIGN.md#sc4-design)、[接口 §12](../API.md#sc4-api)、[数据库 §19](../DATABASE.md#sc4-database)、[界面 §21](../UI.md#sc4-ui)、[迁移报告](../reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)和[项目数据库入口](../../../database/README.md)及相关三表基线。改版章节优先，未变行为沿用原契约。历史核验待办以迁移报告为准。不得按开发库记录 ID、示例中心端或固定行数编码。

## 2. 修改范围

- backend/src/main/java/com/bsoft/cdcconfig/serverconfig/ 下必要的生产代码，及 backend/src/test/java/com/bsoft/cdcconfig/serverconfig/ 下相关测试。可在这两个包内新增类。先追踪 Controller、Service、Converter、Mapper、实体、VO、枚举、校验器、事务及错误映射。只读排查其他模块对配置键或返回类型的依赖。
- 仅更新功能 README 的本步骤进度和任务行，新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-BACKEND-001/REPORT.md。记录本地完成或阻断，保留待复审状态。
- 不改公共响应或全局异常处理、其他业务模块、前端、依赖、构建配置、SQL、基线正文、历史材料及本提示词。确需扩围先报告依据。禁止访问真实数据库和备份表、Kafka、ZooKeeper 或启停服务。无迁移、恢复、发布或正式验收授权。测试使用隔离模拟数据，不启动会连接外部资源的上下文。

## 3. 实现要求

### GET /api/server-config

1. 保留唯一中心端判断和 40210、40211。按 SERVER_ID 一次查全配置，另取全量分类字典。禁止逐行查询、内连接丢行、按 Key 合并或把查询异常转成空结果。重复键、空键、空白或失效分类都保留。按 ID_SERVER_CONFIG 字符串稳定传输。
2. 成功响应沿用 serverId、configCount、items，新增 categories（categoryId、categoryName、sortNo）。无记录时相应数组为空。items 保留原字段，增加原始 categoryId、configName、sortNo、controlType 和校验后的 controlConfig 对象。遵循接口 §12.1 的可空规则，不透出 IS_EDITABLE 或原始 JSON。分类回退、空组隐藏和展示排序交给前端。
3. 每次查询全量校验，含只读及所有分类。按严格 JSON 对象解析非空 CONTROL_CONFIG，拒绝残缺、尾随垃圾和错误根类型。普通控件允许 NULL，有定义也须检查对象格式，不下发该定义。RADIO、CHECKBOX 必须有非空 options 数组。逐项检查对象、非空白字符串 value 和 label、组内 value 精确唯一及对应 Key 值域。不可用类型强转绕过校验。可选 description、tag、tagType 必须是字符串，tagType 仅 success、warning、danger、info。按原顺序输出允许字段，忽略其他属性。禁止用 label 作为保存值。
4. 同次聚合所有异常记录，同一记录汇总可定位的中文原因，父节点无法解析时仅报该层。按记录 ID 字符串升序，每条仅一项。HTTP 200、业务码 40212 CONTROL_CONFIG_INVALID、message 为“中心端配置加载失败”，保留 timestamp，data 仅含非空 errors。每项含 idServerConfig、displayName、非空 reasons 数组。名称依次取非空白 CONFIG_NAME、CONFIG_DESC、CONFIG_KEY、“未定义配置项”。采用功能局部的结构化错误响应，核实实际序列化。不得附带成功数据、原始 JSON、配置值、解析器异常、SQL 或堆栈。普通故障走原错误路径。
5. 定义合法时，当前 CONFIG_VALUE 即使非法也原样返回，允许有权限者修正。不得自动填默认值。editable 须同时满足标记为 1、键在白名单中、控件兼容。两个 Topic、未知键、缺失或不兼容控件均只读。定义校验独立于权限判定。

### POST /api/server-config/save

- 保留既有严格请求解码、错误优先级和 200 项上限。根仅 items，每项仅 idServerConfig、字符串 configValue，夹带展示字段或 editable 等整批 40227。按数据库重查归属、标记、白名单及控件兼容性。只读标记或不兼容控件按 40421，旧键不作为别名，按原白名单失败路径 40422。空值 40224，格式或范围错误 40226。不得依赖客户端权限或 options 授权。
- snapshotBatchSize 对应 INTEGER，仅接受 100～500 的十进制整数，含非整百。不得舍入、截断、自动补值或按步进限制。realtime-batch-enabled-database-types 对应 CHECKBOX，替换旧 realtime-insert-batch-enabled-database-types。按需求 §11.3、§21.3 去空格、转小写、去重、拒绝未知类型，至少一种，按 doris,oracle,mysql 的固定相对顺序保存所选集合。
- 两个 RADIO 分别校验 raw-message-storage-strategy 的 NONE、PLAIN、COMPRESS 和 tableRowDeleteStrategy 的 DELETE、DELETE_FLAG。两个 SWITCH 对应 auto-create-table、auto-expand-column-length，保存小写 true 或 false。沿用既有规范化、长度、重复 ID 及不存在记录处理。
- 仅更新已通过校验的既有记录 CONFIG_VALUE。保留整批事务、逐行影响数检查和失败回滚，禁止新增、删除、写元数据、运行期 DDL、跨请求缓存、额外全表锁或自动重放。GET 的 40212 不得改变先前成功的 POST 结论。

## 4. 验证及完成标准

按 CLAUDE.md §15～16 使用 JDK 8 和预装 Maven。先检查测试隔离，再执行本功能定向测试，继而在 backend 执行 `mvn clean test`、`mvn clean package`，按仓库规则遇阻停止。不得跳测、吞掉失败、修改无关测试或把未执行写为通过。无关失败须列出用例与证据，未经证实不得断言为历史问题。前端构建不适用。

| 测试组 | 必须覆盖的结果 |
|---|---|
| 查询与权限 | 唯一中心端及零/多个、空配置/空字典、字典失败、缺失关联、重复及空 Key、只读与不匹配控件、正常选项顺序和字段类型、非法当前值不触发 40212 |
| 定义与 HTTP | 真实控制器及序列化链路，覆盖 §12.1–12.2 全部错误类型、只读坏 JSON、跨组多错、同项多因、标题回退、排序、无泄漏，逐次修复后重新 GET 恢复。验证 data.errors 存在且无部分成功字段 |
| 003 与 008 | 100、150、399、500 成功，99、501、10000、小数、指数、符号、负数、空值及溢出拒绝。008 覆盖新旧键、单选、多选、空集合、混合大小写、空格、去重、未知类型、固定顺序 |
| 保存回归 | 严格字段、白名单、归属重查、控件变化、批量边界、布尔及单选值域、更新列和影响行数、前项成功后后项失败的回滚路径。通过事务代理和隔离替身观察提交/回滚，区分模拟验证与真实 Oracle 验证 |

报告列出基准、文件与行为变化、命令和退出码、用例统计、对应 SC-RDAC 编号、实际响应结构的脱敏断言、事务证据、未验证范围和前端衔接风险。含新增文件一起检查差异、格式和敏感信息。旧页面与新键及上限不匹配，勿部署。24 项专项验收保持 NOT_RUN，不改变历史 66 项结论。

## 5. 停止与回传

仅完成本地工作副本。禁止 git add、commit、push 或自行进入第 4 步。按 CLAUDE.md §22 回传简述、完整文件清单、报告路径、风险及 AGENT_TASK_RESULT 结果块。构建失败或条件未满足须如实报告 FAILED。等待复审与独立发布授权。
