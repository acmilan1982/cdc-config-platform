# 中心端配置数据库使用设计（DATABASE）

> **当前版本 · 2026-12-28**　项目负责人已正式批准[分类卡片改版 §19](#sc4-database)的实现及验收结果。文档 `APPROVED`，实现 `IMPLEMENTED_ACCEPTED`，正式验收 `ACCEPTED`，验收执行 `PASS`。
> 本轮[专项验收 §7](./ACCEPTANCE.md#sc-redesign-ac)为 24 PASS / 0 FAIL / 0 BLOCKED / 0 NOT_RUN。前文旧版状态与历史 66 项验收单独保留。规则冲突时以本轮章节为准。

## 1. 文档元数据与状态

| 项目 | 值 |
|---|---|
| 正式功能标识 | `server-config` |
| 目标文档 | `docs/features/server-config/DATABASE.md` |
| 文档状态 | `APPROVED` |
| 需求基线状态 | `APPROVED`（原已批准，本次调整已批准） |
| 验收基线状态 | `APPROVED`（原已批准，本次调整已批准） |
| 实现状态 | `IMPLEMENTED_ACCEPTED`（旧批准设计与本次两项已批准调整均已实现并验收接受，见 §18 变更记录） |
| 验收用例状态/正式验收状态 | `66 PASSED / 0 FAILED（ACCEPTED）` |
| 收口任务 | `SERVER-CONFIG-FORMAL-ACCEPTANCE-CLOSEOUT-001` |
| 收口日期 | 2026-08-29 |
| 验收证据提交 | `b5aeec28eaf29e20a56dd7012e4077dee8b891a4` |
| 项目负责人最终人工测试 | 保存、刷新、恢复均正常 |
| PENDING_USER_CONFIRMATION | 0 |
| 设计任务 | `SERVER-CONFIG-DESIGN-BASELINE-001` |
| 授权基线提交 | `c1a6d7dc38de261093383d7abf719f0834dd9bb3` |
| R1 修订任务 | `SERVER-CONFIG-DESIGN-BASELINE-001-R1` |
| R1 授权基线提交 | `53d74c19e31c4068963e7b3c50c12073e9ebad8f` |
| R2 修订任务 | `SERVER-CONFIG-DESIGN-BASELINE-001-R2` |
| R2 授权基线提交 | `8f8e1182896bdb71d52516a1f441ae611845b359` |
| 批准任务 | `SERVER-CONFIG-DESIGN-BASELINE-APPROVAL-001` |
| 批准日期 | 2026-08-27 |
| 批准人 | 项目负责人 |
| ChatGPT 复审通过提交 | `77a8c639911bee78a17f62d2ce8af2db53c44d29` |
| 依据需求 | `docs/features/server-config/REQUIREMENTS.md`（已批准） |
| 关联契约 | `docs/features/server-config/DESIGN.md`、`API.md`、`UI.md`（同一事务、字段与校验规则） |
| 创建日期 | 2026-08-27 |
| 候选调整任务 | `SERVER-CONFIG-PRE-ACCEPTANCE-ADJUSTMENT-BASELINE-001` |
| 候选调整授权基线提交 | `c0b9d4973e2b6bdd3e7b02a3748816ffc55362ba` |
| 候选调整批准任务 | `SERVER-CONFIG-PRE-ACCEPTANCE-ADJUSTMENT-BASELINE-APPROVAL-001` |
| 候选调整批准日期 | 2026-08-28 |
| 候选调整批准人 | 项目负责人 |
| ChatGPT 最终复审通过提交 | `b1c5349df43c73bc855b5ca8b3ea92acb6faa7ee` |

声明：本文档原为**已批准数据库使用设计**，由项目负责人于 2026-08-27 正式批准（`SERVER-CONFIG-DESIGN-BASELINE-APPROVAL-001`），ChatGPT 复审通过提交为 `77a8c639911bee78a17f62d2ce8af2db53c44d29`。旧批准设计已实现并经过 R1/R2 复审。本次为负责人在正式验收前提出的两项候选调整（查询顺序统一为 `ID_SERVER_CONFIG ASC`、明确 `CONFIG_DESC` 可含真实换行并只读原样展示），已获项目负责人批准（批准任务 `SERVER-CONFIG-PRE-ACCEPTANCE-ADJUSTMENT-BASELINE-APPROVAL-001`，批准日期 2026-08-28，ChatGPT 最终复审通过提交 `b1c5349df43c73bc855b5ca8b3ea92acb6faa7ee`）。当前有效状态：文档状态为 `APPROVED`，实现状态为 `IMPLEMENTED_ACCEPTED`（旧批准设计、两项已批准调整及后续显示缺陷修复均已实现并验收接受），正式验收 `66 PASSED / 0 FAILED / 0 BLOCKED / 0 NOT_RUN`，正式验收状态 `ACCEPTED`（2026-08-29 收口，收口任务 `SERVER-CONFIG-FORMAL-ACCEPTANCE-CLOSEOUT-001`）。设计批准不代表代码已实现，不代表验收已执行，但本 Feature 已完成正式验收收口。本文只描述本 Feature 如何读取与使用已批准数据库对象，**不复制项目级数据库基线，不设计 DDL，不新增索引/约束/外键**；`DDL_STATUS=NONE`（`SC-DB-120~123`）。本收口任务未连接数据库，未执行任何 SQL。

## 2. 权威数据库基线引用和事实/目标分层

| 编号 | 规则 |
|---|---|
| SC-DB-001 | 本 Feature 涉及两张表的物理结构、字段类型、长度、可空性、约束、当前行数与数据分布均引用已批准数据库基线，不重新查询数据库（`REQUIREMENTS.md` §4）：`docs/database/README.md`、`docs/database/SCHEMA.md`、`docs/database/RELATIONS.md`、`docs/database/tables/CDC_SERVER.md`、`docs/database/tables/CDC_SERVER_CONFIG.md`。 |
| SC-DB-002 | 事实分层：表结构/字段/约束/索引为 `OBSERVED_DATABASE`（已批准基线）；“当前开发库 1 行中心端、8 行配置、`IS_EDITABLE` 6 个 `'1'` 2 个 `'0'`”为数据快照，不得写成生产常态或数据库强制约束；旧批准的读取/写入路径已实现（`IMPLEMENTED_REVIEWED`：查询 `CDC_SERVER` 识别唯一中心端、查询 `CDC_SERVER_CONFIG` 全部配置、批量更新既有记录的 `CONFIG_VALUE`）；本次两项已批准数据库使用调整已实现并验收接受（`IMPLEMENTED_ACCEPTED`，原 `ADJUSTMENT_TARGET`）：查询排序已改为 `ORDER BY ID_SERVER_CONFIG ASC`（`SC-DB-034/054/091`）、`CONFIG_DESC` 真实换行已由 API 原样读取并前端按 `white-space: pre-line` 安全显示（无需数据库结构或写路径变化）。正式验收 `66/0` 通过，`DDL_STATUS` 仍为 `NONE`。 |
| SC-DB-003 | 本 Feature 不做任何数据库结构变更：不新增表/列/索引/唯一约束/Check/外键/触发器/序列，不做数据清洗或回填（`SC-NFR-05`、`SC-NONGOAL-04`）。 |

## 3. `CDC_SERVER`、`CDC_SERVER_CONFIG` 在本 Feature 中的用途

| 编号 | 规则 |
|---|---|
| SC-DB-010 | `CDC_SERVER`：中心端登记表，本 Feature 只用于**识别唯一中心端**（查询 `SERVER_ID`），不提供独立维护页面或写接口，不新增/修改/删除其记录（`SC-NONGOAL-01`）。 |
| SC-DB-011 | `CDC_SERVER_CONFIG`：中心端配置项表，本 Feature 查询全部既有记录，并只修改可编辑记录的 `CONFIG_VALUE`；禁止新增、删除记录（`SC-NONGOAL-02`）。 |

## 4. 读取字段、返回用途、写入字段和禁止写入字段矩阵

| 编号 | 表 | 字段 | 读/写 | 返回用途 |
|---|---|---|---|---|
| SC-DB-020 | `CDC_SERVER` | `SERVER_ID` | 读 | 页面顶部展示唯一中心端 ID；保存时归属校验依据（`SC-UI-01`） |
| SC-DB-021 | `CDC_SERVER_CONFIG` | `ID_SERVER_CONFIG` | 读 / 更新 `WHERE` | 查询响应 `idServerConfig`；保存请求主键 |
| SC-DB-022 | `CDC_SERVER_CONFIG` | `SERVER_ID` | 读（不可写） | 应用层归属校验：目标记录 `SERVER_ID` 必须等于唯一中心端 `SERVER_ID`（`SC-BATCH-04`） |
| SC-DB-023 | `CDC_SERVER_CONFIG` | `CONFIG_DESC` | 读（不可写） | 配置项说明（可含真实换行字符，应用只读并原样展示，`SC-DB-056`）；显示名称兜底输入（`SC-UI-18~22`） |
| SC-DB-024 | `CDC_SERVER_CONFIG` | `CONFIG_KEY` | 读（不可写） | Key Tooltip、白名单判定（不再承担排序职责，`SC-UI-15`、`SC-EDIT-01`、`SC-DB-034`） |
| SC-DB-025 | `CDC_SERVER_CONFIG` | `CONFIG_VALUE` | 读 / **唯一可写字段** | 查询响应当前值；批量保存新值（`SC-NFR-07`） |
| SC-DB-026 | `CDC_SERVER_CONFIG` | `IS_EDITABLE` | 读（不可写，不展示） | 应用层计算 `editable` 判定的输入之一；不返回前端展示（`SC-API-032`） |

| 编号 | 规则 |
|---|---|
| SC-DB-027 | 本 Feature 只允许修改 `CONFIG_VALUE`；`CONFIG_KEY`、`CONFIG_DESC`、`SERVER_ID`、`ID_SERVER_CONFIG`、`IS_EDITABLE` 均不可修改（`SC-NFR-07`）。 |

## 5. 唯一中心端查询规则以及 0/1/多条处理

| 编号 | 规则 |
|---|---|
| SC-DB-030 | 识别唯一中心端：查询 `CDC_SERVER` 全部行（小表），按 `COUNT`/列表数量判定：0 条 → `SERVER_NOT_REGISTERED`（`40210`）；恰 1 条 → 取其 `SERVER_ID`；>1 条 → `SERVER_MULTIPLE`（`40211`）（`SC-SERVER-01~04`、`SC-DESIGN-062`）。 |
| SC-DB-031 | 查询与保存两个入口各自独立执行上述识别，不在会话中缓存中心端（`SC-DESIGN-062`、`SC-AC-052~056`）。 |
| SC-DB-032 | 数据库不强制“单中心端”（`CDC_SERVER.md` §3）；0/多中心端按已批准异常行为处理，不自行选择第一条、不自动修复（`SC-SERVER-03/04`）。 |

## 6. 按唯一 `SERVER_ID` 查询全部配置并按 `ID_SERVER_CONFIG` 排序

| 编号 | 规则 |
|---|---|
| SC-DB-033 | 配置查询：按唯一中心端 `SERVER_ID` 等值过滤 `CDC_SERVER_CONFIG.SERVER_ID`，返回该中心端全部记录，无新增/删除/分页/筛选（`SC-UI-03`、`SC-NFR-08`）。 |
| SC-DB-034 | 排序：`ORDER BY ID_SERVER_CONFIG ASC`（按数据库字段自身的字符串排序语义升序，不数值转换；多次查询顺序确定不变）；返回全部记录（`SC-DISPLAY-02`、`SC-AC-017`、`API.md` `SC-API-034`）。不再按 `CONFIG_KEY` 排序，`CONFIG_KEY` 仍是 Key Tooltip、白名单与编辑控件匹配所需的技术标识。 |

## 7. 逻辑 1:N 关系、无物理外键及应用层归属校验

| 编号 | 规则 |
|---|---|
| SC-DB-040 | `CDC_SERVER` 与 `CDC_SERVER_CONFIG` 为应用层维护的逻辑一对多关系（`CDC_SERVER_CONFIG.SERVER_ID` → `CDC_SERVER.SERVER_ID`，关系 R16），**无物理外键**（项目架构决策，非缺陷）（`RELATIONS.md`、两表基线 §9）。 |
| SC-DB-041 | 因无物理外键，代码必须主动校验：目标配置记录的 `SERVER_ID` 必须等于唯一中心端 `SERVER_ID`；任一记录归属不符 → 整批拒绝（`SC-BATCH-04`、`SC-DB-072`）。 |
| SC-DB-042 | 不得把逻辑关系写成物理外键，不新增外键约束（`SC-NONGOAL-04`）。 |

## 8. `IS_EDITABLE` 可空、无 Check 的事实，以及应用层精确 `'1'` 判定

| 编号 | 规则 |
|---|---|
| SC-DB-050 | `IS_EDITABLE` 物理类型 `CHAR(1)`、可空、默认值 `'1'`，数据库无 Check 约束（`CDC_SERVER_CONFIG.md` §2/§3）；其合法值全集只能由本 Feature 应用层定义（旧批准版本已实现，属 `IMPLEMENTED_REVIEWED`），仍不是数据库约束。 |
| SC-DB-051 | 应用层可编辑判定：数据库真实记录 `IS_EDITABLE` 去除尾部填充后**精确等于字符 `'1'`** 且 `CONFIG_KEY` ∈ 白名单（`SC-EDIT-01`）；`'0'`、NULL、空白、任何非 `'1'` 值一律只读（`SC-EDIT-02`、`SC-AC-021`）。 |
| SC-DB-052 | `editable` 计算布尔只用于前端控件形态；后端保存时按主键重读真实 `IS_EDITABLE` 并独立重新判定（`SC-API-032`、`SC-NFR-01`）。 |

## 9. `(SERVER_ID, CONFIG_KEY)` 无唯一约束、`CONFIG_KEY` 可空的事实

| 编号 | 规则 |
|---|---|
| SC-DB-053 | `(SERVER_ID, CONFIG_KEY)` 无数据库唯一约束；`CONFIG_KEY` 可空（`CDC_SERVER_CONFIG.md` §2/§3）。不得假设数据库强制唯一或非空（`SC-DISPLAY-02`）。 |
| SC-DB-054 | 重复 Key 或空 Key：仍完整展示全部记录（按 `ID_SERVER_CONFIG ASC` 的稳定次序），显示名称兜底（空 Key 时 `CONFIG_DESC` 缺失则显示“未定义配置项”）；可编辑性按**每条记录独立判定**（`IS_EDITABLE='1'` 且 Key ∈ 白名单，`SC-EDIT-01`），**重复 Key 本身不导致只读**；空 Key 不在白名单 → 只读并返回 `CONFIG_KEY_NOT_SUPPORTED`（`40422`），不因空 Key 走到值校验；不新增数据库约束，不做数据清理（`SC-DISPLAY-02`、`SC-UI-DESIGN-042`、`SC-AC-022/023`）。 |
| SC-DB-055 | 当前开发库无重复/空 Key 属数据事实，不得写成永久保证（`CDC_SERVER_CONFIG.md` §10）。 |
| SC-DB-056 | `CONFIG_DESC`（`VARCHAR2(1024)`）中可存在真实换行字符（如 Oracle `CHR(10)`/CRLF）；应用层只读并原样展示（换行显示规则见 `UI.md` `SC-UI-DESIGN-035~038`）。本次候选调整不进行数据迁移、DDL、约束或索引变更，也不把换行显示规则描述为数据库强制约束。 |

## 10. `CONFIG_VALUE` 可空但业务保存值非空、物理长度 64 与应用层校验

| 编号 | 规则 |
|---|---|
| SC-DB-060 | `CONFIG_VALUE` 物理类型 `VARCHAR2(64)`、可空（`CDC_SERVER_CONFIG.md` §2）。数据库可空不代表业务允许空：保存值必须 trim 后非空（`SC-CFG-GEN-01`）。 |
| SC-DB-061 | 保存值长度口径：**原样提交长度**（未 trim 前）物理上限 64 字符，且规范化后最终可保存值必须非空并 ≤ 64，应用层在写库前按固定顺序校验（`SC-CFG-GEN-02`、`SC-DESIGN-076`）；不依赖数据库截断作为正常校验方式（`SC-AC-042`）。 |
| SC-DB-062 | 专门规则与通用规则（非空、长度 64）必须同时满足；任一不满足整条记录校验失败（`SC-CFG-GEN-03/04`）。 |
| SC-DB-063 | 查询返回的当前 `CONFIG_VALUE` 可能为 NULL/空白/非法；展示不脱敏、不掩码（`SC-NFR-03`、`SC-DISPLAY-05`）。 |

## 11. 批量保存事务边界、按主键重查、归属/编辑性/Key/值校验、整批回滚

| 编号 | 规则 |
|---|---|
| SC-DB-070 | 批量保存方法整体置于一个数据库事务（`@Transactional(rollbackFor = Exception.class)`）；唯一中心端识别、逐条按主键重读、全部校验、逐条更新都在同一事务内（`SC-BATCH-05`、`SC-DESIGN-100`）。 |
| SC-DB-071 | 逐条按主键 `ID_SERVER_CONFIG` 重新读取真实记录；不信任客户端提交的 Key、可编辑状态、原值或中心端归属（`SC-BATCH-02`、`SC-EDIT-05`）。 |
| SC-DB-072 | 逐条校验顺序：① 请求结构/契约检查（顶层 JSON object 仅 `items`、`items` 为 JSON array、元素为 JSON object、item 仅 `idServerConfig` + `configValue` 且均为 JSON 字符串；非数组/非对象结构错误 HTTP 400 + `ApiResponse.fail(400, "请求格式错误")`，不进入数据库；额外字段整批拒绝 `REQUEST_FIELD_NOT_ALLOWED` `40227`，`SC-API-042/050/051/055~057/076`）→ ② 记录存在（`40420`）→ ③ 归属等于唯一中心端（`40423`）→ ④ `IS_EDITABLE` 精确 `'1'`（`40421`）→ ⑤ Key 白名单（`40422`）→ ⑥ 值校验（`SC-API-052` 固定顺序：缺失/JSON null `40224` → 非 JSON 字符串类型 `40226` → trim 后非空 `40224` → 原样长度 ≤64 `40225` → Key 专门规则 `40226` → 规范化后非空且 ≤64）；任一失败 → 整批回滚（`SC-BATCH-03/06`）。 |
| SC-DB-073 | 更新按主键 `UPDATE CDC_SERVER_CONFIG SET CONFIG_VALUE = ? WHERE ID_SERVER_CONFIG = ?`；逐条核验更新行数恰为 1（`SC-DB-092`）。 |
| SC-DB-074 | 任一更新行数不符或抛异常 → 整批回滚，禁止部分成功（`SC-BATCH-06`、`SC-AC-058`）。 |
| SC-DB-075 | 事务边界只覆盖批量保存；查询为单次只读，无事务要求。 |
| SC-DB-076 | 保存成功后由前端重新查询展示最新值；后端不维护任何会话状态或缓存（`SC-STATE-01`）。 |

## 12. 并发不保护与最后成功提交覆盖语义

| 编号 | 规则 |
|---|---|
| SC-DB-080 | 本 Feature 不做并发保护：更新不使用旧值、版本号、时间戳或原值作为 `WHERE` 条件（`SC-BATCH-07`）。 |
| SC-DB-081 | 更新以本次合法提交值覆盖数据库当时值，即“最后一次成功保存生效”（`SC-BATCH-08`、`SC-AC-059`）。 |
| SC-DB-082 | 确认框原值仅用于用户确认展示，不参与数据库并发比较（`SC-BATCH-07`）。 |
| SC-DB-083 | 不引入乐观锁、版本列或幂等键；重复合法请求自然收敛（`SC-NONGOAL-08`、`SC-API-092`）。 |

## 13. 查询和更新 SQL 的逻辑形态、绑定参数要求

| 编号 | 规则 |
|---|---|
| SC-DB-090 | 唯一中心端识别（逻辑形态）：`SELECT SERVER_ID FROM CDC_SERVER ORDER BY SERVER_ID`，应用层统计行数并取唯一值；不依赖 `ROWNUM` 猜测第一条（0/多按异常处理，`SC-DB-030`）。 |
| SC-DB-091 | 配置查询（逻辑形态）：`SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE FROM CDC_SERVER_CONFIG WHERE SERVER_ID = ? ORDER BY ID_SERVER_CONFIG ASC`；`SERVER_ID` 为绑定参数，取自唯一中心端识别结果。 |
| SC-DB-092 | 更新（逻辑形态）：`UPDATE CDC_SERVER_CONFIG SET CONFIG_VALUE = ? WHERE ID_SERVER_CONFIG = ?`；两个参数均为绑定参数；主键为字符串。 |
| SC-DB-093 | 以上为参数化逻辑 SQL 形态（MyBatis/MyBatis-Plus 绑定参数风格），**不是可执行的 DDL**；所有用户输入一律走绑定参数，不使用字符串拼接，杜绝 SQL 注入（`SC-NFR` 通用安全约束）。 |
| SC-DB-094 | 查询/更新均通过 MyBatis-Plus `BaseMapper`（实体/`LambdaQueryWrapper`/`LambdaUpdateWrapper`）实现（同 `DataSourceMapper`/`DataSourceServiceImpl` 风格）；不新增动态表名或 `${}` 拼接。 |

## 14. 当前记录量下的性能判断；不新增索引、不分页、不缓存

| 编号 | 规则 |
|---|---|
| SC-DB-100 | 当前 `CDC_SERVER_CONFIG` 为小表（开发库 8 行），一次全量加载全部配置；不分页、不筛选、不搜索（`SC-NFR-08`、`SC-NONGOAL-09`）。 |
| SC-DB-101 | 查询链路为一次 `CDC_SERVER` 小表读 + 一次 `CDC_SERVER_CONFIG` 按 `SERVER_ID` 全量读，无 N+1、无大表 JOIN、无缓存（`SC-DESIGN-121`）。 |
| SC-DB-102 | **不新增任何索引**（`CDC_SERVER_CONFIG.md` §4 当前仅有主键索引；按 `SERVER_ID` 查询依赖全表扫描，小表可接受）；不做分区、不分页游标（`SC-NFR-05`）。 |
| SC-DB-103 | 批量保存单事务内逐条按主键更新，批量上限 200，事务短小；不引入批处理优化组件。 |
| SC-DB-104 | 不做服务端缓存、定时任务、异步刷新或消息推送（`SC-NONGOAL-09`）。 |

## 15. 数据库异常与行数校验

| 编号 | 规则 |
|---|---|
| SC-DB-110 | 更新行数与预期不符（应为 1）即视为异常，抛出并整批回滚（`SC-BATCH-06`、`SC-AC-058`）。 |
| SC-DB-111 | 保存阶段数据库连接/执行异常：统一转译为运行时 `BusinessException` 并整批回滚，映射为 `SAVE_FAILED`（`50030`），**不新增 `DATABASE_ACCESS_FAILED` 风格错误码，不提供“或”选项**；message 不泄露底层堆栈与 SQL（`SC-NFR-02`、`SC-DESIGN-109`、`API.md` `SC-API-053`）。 |
| SC-DB-112 | 查询阶段数据库异常不转译业务码，由 `GlobalExceptionHandler` 按未捕获异常映射为 HTTP 500、`code=500`、`message="服务器内部错误"`，前端进入 `LOAD_FAILED` 并提供“重试”；不写入、不修复节点（本 Feature 不涉及 ZooKeeper）。 |
| SC-DB-113 | 所有请求体结构与类型检查在数据库更新前完成：非数组/非对象结构错误唯一映射 HTTP 400 + `code=400`（`ApiResponse.fail(400, "请求格式错误")`）、额外字段唯一映射 `40227`，均不进入数据库处理；结构/类型校验通过后才进入唯一中心端识别、逐条按主键重读与值校验，任一环节失败整批不写（`API.md` `SC-API-050/051/055~057`、`DESIGN.md` `SC-DESIGN-057`）。 |

## 16. 明确 `DDL_STATUS=NONE`

| 编号 | 规则 |
|---|---|
| SC-DB-120 | `DDL_STATUS=NONE`：本 Feature 不需要任何数据库结构变更（无 CREATE/ALTER/DROP/TRUNCATE/COMMENT/GRANT/REVOKE），不新增索引/约束/外键/触发器/序列（`SC-NFR-05`、`SC-NONGOAL-04`）。 |
| SC-DB-121 | 本 Feature 不允许对 `CDC_SERVER` / `CDC_SERVER_CONFIG` 执行数据写入（INSERT/UPDATE/DELETE/MERGE）之外的任何数据库写操作；批量保存仅 `UPDATE CONFIG_VALUE`（`SC-DB-092`）。 |
| SC-DB-122 | 验收中需要构造数据库异常数据的场景（0/多中心端、空/异常 `IS_EDITABLE`、空/非法当前值等）只定义期望行为，不授权测试数据写入；任何写库需按项目数据库审批规则另行获得授权（`ACCEPTANCE.md` 重要声明）。 |
| SC-DB-123 | 本任务（设计与契约）不连接数据库、不执行任何 SQL；实现与验收阶段的数据库操作按 `CLAUDE.md` §12 审批规则执行。 |

## 17. 数据库规则到 API、DESIGN、需求与验收用例的可追溯矩阵

| 数据库设计编号 | 对应 API | 对应 DESIGN | 对应需求 | 验收用例 |
|---|---|---|---|---|
| `SC-DB-030~032` | `SC-API-060/061` | `SC-DESIGN-062` | `SC-SERVER-01~06` | `SC-AC-013~016` |
| `SC-DB-033/034`、`SC-DB-090/091` | `SC-API-023~025/034` | `SC-DESIGN-040~046` | `SC-UI-01~04`、`SC-DISPLAY-01~03` | `SC-AC-004/013/017/018` |
| `SC-DB-040~042` | `SC-API-072` | `SC-DESIGN-057` | `SC-BATCH-04` | `SC-AC-054` |
| `SC-DB-050~052` | `SC-API-030/032/070` | `SC-DESIGN-080` | `SC-EDIT-01~05` | `SC-AC-019~023`、`SC-AC-065` |
| `SC-DB-053~055` | `SC-API-071` | `SC-DESIGN-130~134` | `SC-DISPLAY-02`、`SC-EDIT-03` | `SC-AC-022/023` |
| `SC-DB-060~063` | `SC-API-066~068` | `SC-DESIGN-090~094` | `SC-CFG-GEN-01~04`、`SC-DISPLAY-04~08` | `SC-AC-041/042`、`SC-AC-065` |
| `SC-DB-070~076`、`SC-DB-110/111` | `SC-API-040~049` | `SC-DESIGN-057~060`、`SC-DESIGN-100~103` | `SC-BATCH-01~08`、`SC-STATE-01/02` | `SC-AC-052~061` |
| `SC-DB-080~083` | `SC-API-092` | `SC-DESIGN-102/103`、`SC-DESIGN-105` | `SC-BATCH-07/08`、`SC-NFR-04` | `SC-AC-059` |
| `SC-DB-100~104` | `SC-API-035/041` | `SC-DESIGN-120~123` | `SC-NFR-08`、`SC-NONGOAL-09` | `SC-AC-017` |
| `SC-DB-120~123` | — | `SC-DESIGN-150/151` | `SC-NFR-05`、`SC-NONGOAL-04` | `SC-AC-064` |

编号策略：本文档编号按章节分组、预留区间编号（章节内递增），不要求全文连续；每条编号唯一、引用可解析，章节内相邻编号保持递增，全局不保证无空隙。

## 18. 文档级变更记录

| 日期 | 变更 | 依据 |
|---|---|---|
| 2026-08-27 | 建立“中心端配置”Feature 候选数据库使用设计（DRAFT_PENDING_USER_REVIEW / NOT_STARTED；`DDL_STATUS=NONE`） | SERVER-CONFIG-DESIGN-BASELINE-001（阶段 4 设计与契约；纯文档任务；依据已批准数据库基线，未连接数据库） |
| 2026-08-27 | R1 修订：排序补充稳定次序 `CONFIG_KEY ASC NULLS LAST, ID_SERVER_CONFIG ASC`；重复 Key 按行独立判定可编辑、重复本身不导致只读；保存值长度口径明确（原样提交 ≤64、规范化后非空且 ≤64）；校验顺序增加请求契约检查 `40227` 与 `SC-API-052` 值校验顺序；保存异常唯一映射 `SAVE_FAILED 50030`（不新增 `DATABASE_ACCESS_FAILED`）、查询异常映射 HTTP 500 → `LOAD_FAILED`；保持 DRAFT_PENDING_USER_REVIEW / NOT_STARTED | SERVER-CONFIG-DESIGN-BASELINE-001-R1（REQUIRES_CHANGES 修订；纯文档任务） |
| 2026-08-27 | R2 修订：`SC-DB-072` 请求结构/契约检查统一为顶层 JSON object 仅 `items`、`items` 为 JSON array、元素为 JSON object、item 字段均为 JSON 字符串（非数组/非对象 → HTTP 400 + `code=400`，额外字段 → `40227`）；⑥ 值校验顺序修正为先缺失/null 后非字符串类型；新增 `SC-DB-113` 全部结构/类型检查在数据库更新前完成；错误码总数保持 15；保持 DRAFT_PENDING_USER_REVIEW / NOT_STARTED | SERVER-CONFIG-DESIGN-BASELINE-001-R2（REQUIRES_ONE_MICRO_FIX 修订；纯文档任务） |
| 2026-08-27 | 批准收口：文档状态由 `DRAFT_PENDING_USER_REVIEW` 迁移为 `APPROVED`（实现仍 `NOT_STARTED`、65 条验收仍全部 `NOT_RUN`）；补充批准元数据；声明由“候选设计、待复审”更新为“已批准设计”；DATABASE 处理顺序与 `否则→则` 文字修正无关（该修正仅在 `API.md` `SC-API-052` 与 `DESIGN.md` `SC-DESIGN-076`），无需修改 | SERVER-CONFIG-DESIGN-BASELINE-APPROVAL-001（阶段 4 设计批准收口；纯文档任务） |
| 2026-08-28 | 候选调整（预验收）：查询顺序统一为 `ORDER BY ID_SERVER_CONFIG ASC`（SC-DB-034/054/091）；`CONFIG_KEY` 职责移除排序用途（SC-DB-024）；新增 SC-DB-056 明确 `CONFIG_DESC` 可含真实换行、应用只读原样展示，且本次不进行数据迁移/DDL/约束/索引变更；文档状态迁移为 `DRAFT_ADJUSTMENT_PENDING_USER_REVIEW`、实现状态迁移为 `IMPLEMENTED_ADJUSTMENT_PENDING`，66 条验收保持 NOT_RUN | SERVER-CONFIG-PRE-ACCEPTANCE-ADJUSTMENT-BASELINE-001（纯文档候选基线任务；待用户复审） |
| 2026-08-28 | R1 实现事实修正：SC-DB-002 删除“本 Feature 全部读取/写入路径当前未实现”的旧事实，改为旧批准查询/保存/两表访问路径已实现（`IMPLEMENTED_REVIEWED`），本次数据库使用调整仅为查询排序改为 `ORDER BY ID_SERVER_CONFIG ASC`（`ADJUSTMENT_TARGET`），且 `CONFIG_DESC` 真实换行不需要数据库结构或写路径变化；SC-DB-050 的 `FUTURE_FEATURE_TARGET` 改为旧批准版本已实现的应用层规则；`DDL_STATUS=NONE`、数据库设计边界不变 | SERVER-CONFIG-PRE-ACCEPTANCE-ADJUSTMENT-BASELINE-001-R1（ChatGPT 远程复审发现跨文档实现前旧事实；纯文档 R1 精确修正，待用户复审） |
| 2026-08-28 | 批准收口（预验收调整基线）：文档状态由 `DRAFT_ADJUSTMENT_PENDING_USER_REVIEW` 迁移为 `APPROVED`；记录候选调整批准任务、批准日期、批准人（项目负责人）与 ChatGPT 最终复审通过提交 `b1c5349df43c73bc855b5ca8b3ea92acb6faa7ee`；两项调整内容不变（`ORDER BY ID_SERVER_CONFIG ASC`、`CONFIG_DESC` 真实换行只读原样展示）；实现状态保持 `IMPLEMENTED_ADJUSTMENT_PENDING`（两项已批准调整代码尚未实现），66 条验收保持 `NOT_RUN`；`PENDING_USER_CONFIRMATION=0`；保留初始候选、R1、R2 全部历史；`DDL_STATUS=NONE`、数据库设计边界不变 | SERVER-CONFIG-PRE-ACCEPTANCE-ADJUSTMENT-BASELINE-APPROVAL-001（项目负责人批准驱动的验收前调整基线收口；纯文档任务） |
| 2026-08-29 | 最终收口：实现状态由 `IMPLEMENTED_ADJUSTMENT_PENDING` 迁移为 `IMPLEMENTED_ACCEPTED`；SC-DB-002 当前有效正文同步更新为两项调整已实现并验收接受；新增元数据行（验收用例状态/正式验收状态 = `66 PASSED / 0 FAILED（ACCEPTED）`、收口任务、收口日期、验收证据提交 `b5aeec2...`、项目负责人最终人工测试、`PENDING_USER_CONFIRMATION=0`）。本行仅收口状态，不改动任何数据库使用规则、SQL 逻辑形态或编号，`DDL_STATUS` 仍为 `NONE`；历史变更记录中的 `NOT_STARTED`/`DRAFT_*`/`IMPLEMENTED_ADJUSTMENT_PENDING`/`ADJUSTMENT_TARGET` 等历史状态原样保留 | SERVER-CONFIG-FORMAL-ACCEPTANCE-CLOSEOUT-001（纯文档正式验收收口；不修改代码/测试，不连接数据库，不重新执行验收） |

<a id="sc4-database"></a>

## 19. 展示元数据与迁移（2026-12-24 已批准）

`APPROVED` · 依据 [需求 §21](./REQUIREMENTS.md#sc-redesign) 与 [验收 §7](./ACCEPTANCE.md#sc-redesign-ac)，批准记录 `d1a9606e7169ea401ba7006d1bb14dcad5340795`。本章记录已接受的实现，覆盖前文冲突条款，未涉及的契约延续。

2026-12-24，项目负责人批准[详细设计版本 429140a6](https://github.com/acmilan1982/cdc-config-platform/commit/429140a6b7005783ff353d12982bcf6269cb3aca)（`429140a6b7005783ff353d12982bcf6269cb3aca`）。批准任务为 `SERVER-CONFIG-REDESIGN-DESIGN-APPROVAL-001`。后续开发库迁移已单独获批并完成，见[迁移报告](./reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)。

### 19.1 目标结构与维护责任

原 §16 的无 DDL 结论适用于旧版本。新版本仅由独立授权迁移变更下列对象。运行程序不检查建表、不自动补列、不初始化、不提供元数据维护入口。沿用 Oracle 19c，字符串显式使用 BYTE 语义。

| 表 | 字段 | 类型 | 约束与用途 |
|---|---|---|---|
| CDC_SERVER_CONFIG_CATEGORY（新表） | CATEGORY_ID | VARCHAR2(32 BYTE) | 主键，分类编码 |
| 同上 | CATEGORY_NAME | VARCHAR2(128 BYTE) | NOT NULL，导航和表头共用 |
| 同上 | SORT_NO | NUMBER(5) | NOT NULL，分类序号 |
| CDC_SERVER_CONFIG（增列） | CATEGORY_ID | VARCHAR2(32 BYTE) | 可空，逻辑引用分类 |
| 同上 | CONFIG_NAME | VARCHAR2(128 BYTE) | 可空，标题 |
| 同上 | SORT_NO | NUMBER(5) | 可空，组内序号 |
| 同上 | CONTROL_TYPE | VARCHAR2(32 BYTE) | 可空，控件类型 |
| 同上 | CONTROL_CONFIG | VARCHAR2(4000 BYTE) | 可空，JSON 文本，应用层解析 |

五列不设默认值，补齐新表及新增字段中文注释。保留 CONFIG_DESC 的 VARCHAR2(1024 BYTE) 与物理注释，仅调整内容。无物理外键、额外唯一约束、JSON 检查约束、独立选项表或额外业务索引。新增主键所需索引除外。

### 19.2 读取与排序

唯一中心端 1:N 配置，分类 1:N 配置，每条配置至多关联一个有效分类。分别读取分类与该 SERVER_ID 下全部配置，不能用内连接过滤孤立项。按分类编码精确匹配，空白或无对应记录归 OTHER，若 OTHER 不存在则补虚拟“其他配置”（序号 90），不得写回。过滤空组后按分类 SORT_NO、CATEGORY_ID 升序，组内按配置 SORT_NO 升序（空值最后）、ID_SERVER_CONFIG 字符串升序。编码比较不转数字，配置主键不随分类改变。

### 19.3 初始化依据与复核

[需求 §21.2–21.3](./REQUIREMENTS.md#sc-redesign) 的两张对照表及五类清单是唯一初始化依据。将选项按行序写入对应配置的 options 数组，value 与 label 同值，description 取表中文字，“—”表示省略 tag、tagType。下表只列核对点。

| 分类 | 开发库 ID（按显示顺序） | 控件及核对点 |
|---|---|---|
| KAFKA | 001、002 | 两项 TEXT，只读 |
| PERFORMANCE | 003、008 | INTEGER 与 CHECKBOX，008 三个小写选项 |
| STORAGE | 004、005 | RADIO 分别三个、两个大写选项，保留推荐和慎用 |
| DDL | 006、007 | 两项 SWITCH |
| OTHER | 无 | 建字典行，空组隐藏 |

仅 004、005、008 初始化 JSON，其余五行 CONTROL_CONFIG 为 NULL。按目标库字符集核验 LENGTHB，超限停止，不截断。数据库内不保存颜色。页面日常写入依旧只允许 CONFIG_VALUE，禁止通过保存接口维护本节字段。

### 19.4 迁移、恢复与环境差异

1. **只读预检。** 开发库首次只读核验时一表五列均不存在，8 行均属 Server001，未读取值。执行前重新核对身份、对象、列定义、主键、依赖及写入方是否使用不带列名的 INSERT。按实际中心端与 Key 确认每条目标记录，记录主键映射。不能假定生产 ID 与开发库相同。缺失、多匹配、旧键差异或部分结构已存在时列差异，禁止盲目重跑。
2. **存量兼容。** 在另获授权的环境中检查 003 是否为 100～500 的合法整数，008 是否符合非空数据库类型集合及规范化规则。仅报告匹配数与异常原因。不能用默认值覆盖异常值。生产库由负责人安排人工执行。
3. **备份与结构。** 协调暂停元数据维护，保存原结构、目标行原始说明、归属、键及本次涉及字段的变更前镜像，核对可读和可恢复。按批准脚本分步建表、加列及注释。Oracle DDL 存在隐式提交，每步核对元数据，失败停在已核实位置。
4. **初始化。** 结构完成后单独开启 DML 事务，初始化五类及已核对目标记录。按主键、归属、Key 和变更前状态保护更新，每条必须命中一行。事务内复查映射、文案、排序、JSON 和非目标列不变，任一失败回滚 DML。提交后独立复查。除下述开发库 003 单次特批外，不得修改 CONFIG_VALUE、CONFIG_KEY、IS_EDITABLE、SERVER_ID 或原主键。
5. **恢复。** DML 提交后若需退回，先停止新版入口，检查是否有后续人工修改。按镜像只恢复本轮变更字段，避免覆盖后来保存的业务值。出现差异先核实。结构回退须单独审查依赖和授权，不自动删表删列。旧程序仍有 003 范围及 008 Key 差异，切回前复核可用性。

### 19.5 项目级数据库基线影响

2026-12-24，[开发库迁移](./reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)在执行 DDL 前通过 CTAS 备份全部 8 行并双向比对，交付时保留 `CDC_SERVER_CONFIG_BAK_R1`。迁移新增分类表、五列及九条注释。提交后核验通过，共 5 类、8 项，其中 3 项含控件 JSON，共 8 个选项。

003 存量整数越界，负责人单独批准在该次初始化事务内修正为 500。008 合法，其余七项值和非目标字段与备份一致。该结论只描述迁移提交后即时状态，后续页面保存可改变配置值。

[项目数据库基线](../../database/README.md)已随 [2bfdfca4](https://github.com/acmilan1982/cdc-config-platform/commit/2bfdfca4b3e9d4fc1dfc96b27f41c3b3e9387f61) 同步。生产迁移模板尚未执行，现场映射、备份、恢复方案及外部 sync-server 兼容性仍须独立核对。
