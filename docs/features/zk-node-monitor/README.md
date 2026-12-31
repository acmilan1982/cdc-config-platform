# ZooKeeper 节点监控（zk-node-monitor）

## 本轮进度 · 2026-12-31

> 2026-12-31 · R3 修订 `APPROVED` · 当前实现 `IMPLEMENTED_PENDING_REVIEW` · 正式验收 `NOT_RUN`
>
> 修订批准任务 `ZK-NODE-MONITOR-STRICT-PARSE-APPROVAL-001`。2026-12-29 项目负责人正式批准严格解析规则和对应验收修订，基准 [b6512f0ce6c3ffcaa868ff0b79ef8c20ea1cf976](https://github.com/acmilan1982/cdc-config-platform/commit/b6512f0ce6c3ffcaa868ff0b79ef8c20ea1cf976)。同源库任一有效订阅解析失败即停止本轮源库访问。此前允许部分查询的条款已被替代。其余批准范围及验收执行状态不变。
>
> 历史批准任务 `ZK-NODE-MONITOR-REQUIREMENTS-ACCEPTANCE-APPROVAL-001`。项目负责人正式批准 [4fe8e8922223b88f0fae1e23312f820220a14698](https://github.com/acmilan1982/cdc-config-platform/commit/4fe8e8922223b88f0fae1e23312f820220a14698) 中的本轮需求及验收标准，其中原部分解析后查询的处理仅供追溯。本次批准不含设计、实现或验收通过。现行实现核对基准为 `918b543890a5d61c14c3c4b04e90061f6b75be76`。

|范围|进度与下一步|
|---|---|
|上一轮|原节点监控已实现并有历史验收记录，范围见 §11。历史验收不覆盖本轮变更。|
|本轮目标|按启用配置展示卡片和任务，增加探针端多选与订阅表最近修改时间，区分在线、离线及未知。|
|需求与验收|[需求基线](REQUIREMENTS.md) 86 条业务规则、34 条异常规则及 §10 的 12 项增量、§11 节点与错误页规则。[验收基线](ACCEPTANCE.md) 152 项全部 NOT_RUN。已核对编号、映射与文档一致性。|
|阶段 3 已完成|严格解析修订已批准。没有有效订阅记录时显示“暂无订阅表”。任一有效记录清单整体为空或任一表项非法时，该源库不连接、不执行 SQL，修改时间列显示红色“订阅表解析失败”，悬停看摘要、弹窗定位错误（R2）。|
|阶段 5 已完成|2026-12-29 · ZK-NODE-MONITOR-DESIGN-APPROVAL-001 · 四份设计基线 `APPROVED`。项目负责人正式批准[阶段 4 草案](https://github.com/acmilan1982/cdc-config-platform/commit/622b058abd561ff7581d932a4b07c97f0c05d84f)及 D01～D05 共 28 条修订。|
|设计复审结论|D01 线程池、D02 超时、D03 异常优先级和同类错误汇总、D04 分批取最大值、D05 时间展示均已确认。参数见 DESIGN §4，旧版行为见各附录。|
|阶段 8 代码复审|初版 CHANGES_REQUIRED，R1 [cd3312a](https://github.com/acmilan1982/cdc-config-platform/commit/cd3312a8e21e5a468f50454f384a1b8469997a4a) 已发布并完成定向复审。服务已启动，负责人试用发现双列第五列需横滚、加载抖动等问题，要求 R2 调整。|
|下一步|R2 [0f979b7](https://github.com/acmilan1982/cdc-config-platform/commit/0f979b7547f6696a5d5561d808dcad61719c4229) 静态复审 CHANGES_REQUIRED。负责人确认 ZK 规则调整，R3 [1afa1dc](https://github.com/acmilan1982/cdc-config-platform/commit/1afa1dc07dd8989e4e5126ba58f236496a18bb09) 定向复审 CHANGES_REQUIRED，负责人同意 R4 修订 P01～P04；R4 已完成修订并保留工作区等待 GPT 定向复审，之后安排版本一致的联调及负责人复验。|

|所属步骤|任务与提示词|目的|状态与结果|
|---|---|---|---|
|阶段 7 实现与自测|[ZK-NODE-MONITOR-IMPLEMENTATION-001](prompts/ZK-NODE-MONITOR-IMPLEMENTATION-001.md)|探针筛选、配置驱动卡片、源库修改时间及自动化测试|批准基准 [1998ece](https://github.com/acmilan1982/cdc-config-platform/commit/1998ece3d6e2b0658c1d696495d20982018e378f)。初测 38 项上下文错误及后续 7 项历史测试问题已由 [b20a9f9](https://github.com/acmilan1982/cdc-config-platform/commit/b20a9f9a6514a74a3128afbd2bfb89716e216104) 修复。初版 [28e2119](https://github.com/acmilan1982/cdc-config-platform/commit/28e211925f4ae4a23dabdb4f2a71881647829239) 已推送，干净提交后端 1196 项、前端 1445 项测试及双端构建通过。|
|阶段 8 定向修订|[ZK-NODE-MONITOR-IMPLEMENTATION-001-R1](prompts/ZK-NODE-MONITOR-IMPLEMENTATION-001-R1.md)|修订详情与错误摘要脱敏、多选冲突、NUL、节点异常提示、严格时间解析及进度记录|已执行并完成定向复审（P01、P02 的脱敏规则由 R2 取代）。完成 P01～P07：新增诊断文本脱敏及按源库 ID 脱敏错误摘要；真实 ID `__ALL__` 采用无碰撞 UI 编码，移除 scopeKey NUL；区分节点缺失、允许空快照与非法 JSON 告警；源库与 SCN 时间严格日历解析。后端 1208 项、前端 1461 项测试全部通过，双端构建通过。该次自测未包含启动及正式验收。后续负责人已试用并提出 R2。|
|阶段 8 定向修订|[ZK-NODE-MONITOR-IMPLEMENTATION-001-R2](prompts/ZK-NODE-MONITOR-IMPLEMENTATION-001-R2.md)|UI-01～09 工具栏、卡片与诊断弹窗，RULE-01 原文，DATA-01～02 开发造数|已推送。按 Agent 报告记录以下自测。完成 UI-01～09、RULE-01、DATA-01～02：探针端多选与失效重置、诊断原文展示、工具栏按钮与间距、卡片列与任务详情弹窗、150 项错误弹窗及复制、稳定滚动条预留。后端 1211 项、前端 1486 项测试及双端构建通过；开发库新增模拟探针 9、数据源 43（42 源、1 目标）、订阅 40 项并保留，完成真实浏览器桩自测与实库联调核对。未执行正式验收，当时 142 项均为 NOT_RUN。|
|阶段 8 定向修订|[ZK-NODE-MONITOR-IMPLEMENTATION-001-R3](prompts/ZK-NODE-MONITOR-IMPLEMENTATION-001-R3.md)|修复九张未启动卡片误报，落实 ZK-R01、02、03-01～06 和公共错误页，验证常驻页叠层清理及九任务实际滚动|[1afa1dc](https://github.com/acmilan1982/cdc-config-platform/commit/1afa1dc07dd8989e4e5126ba58f236496a18bb09) 已发布，定向复审 CHANGES_REQUIRED。R3 自测的未知悬停位于工具栏，尚未覆盖卡片文字，具体原因、任务判定及类型见 R4。完成根节点不存在优先处理、字段逐项容错、未知原因仅悬停展示、detailInfo 仅 status.detailInfo、去重告警、任务名仅展示名、统一红色“状态获取失败”、SCN 严格校验与可配阈值；新增公共 `PageErrorState` 并首次接入本页，四类错误替换业务区，重载等价新进入，切页清理弹层，正常同范围刷新保留打开快照，按 8 行 288px 实测 8/9/12 项滚动与五列布局。隔离副本后端 1214 项测试及打包、前端 1503 项测试及构建通过；真实浏览器受控响应自测覆盖基线、未知悬停、字段状态 SCN、各错误入口与查询失败、刷新错误及重载、弹窗跨页和滚动，全部通过，临时实例已关闭。复用 R2 模拟数据，未重复造数；未执行正式验收，152 项仍均为 NOT_RUN。|
|阶段 8 定向修订|[ZK-NODE-MONITOR-IMPLEMENTATION-001-R4](prompts/ZK-NODE-MONITOR-IMPLEMENTATION-001-R4.md)|将未知原因移至各探针卡片，补足局部异常定位，按结构化状态判定任务异常，对齐两项可空类型|已执行，保留工作区待 GPT 定向复审（未暂存、未 Commit、未 Push）。完成 P01～P04：移除工具栏未知汇总悬停，仅各卡片标题行未知文字悬停显示本探针原因；探针根、alive 及任务 alive/status 局部异常见 warnings 提供操作、节点路径、异常类型及底层原因，缺失/空内容/非法 JSON/description 不可用按可辨识事实说明；任务状态按 running、readStatus 与状态错误信息判定，正常同文案不误报，不以其他列错误推断；`displayName` 与 `refreshedAt` 对齐 `string | null` 并保持字段序列化，ZK 整体不可用直接进入错误页不合成刷新时间。隔离副本后端 1217 项测试及打包、前端 1511 项测试及构建通过；真实浏览器受控响应自测覆盖工具栏与两未知卡片不同原因、在线离线对照、长原因换行且不撑宽卡片、正常同文案与真实失败并列、状态缺失/解析错误及 ZK 错误页重载，悬停切换后清理正常，临时实例已关闭。未执行正式验收，维持 IMPLEMENTED_PENDING_REVIEW，152 项仍均为 NOT_RUN。|

改造前只读 ZK。初版已引入配置库三表只读快照，每次查询或刷新重新读取。管理平台按源库异步解析订阅并查询 Oracle，仅共享最近结果和任务占用状态。没有全局配置缓存、解析缓存、后台轮询或新写入。旧报告和下方历史记录不能用作本轮验收证据。

## 1. 功能名称

**ZooKeeper 节点监控**。

## 2. 功能定位

属于 CDC 配置管理平台"运行监控"模块下的**只读状态监控**功能。不执行配置变更，不控制 CDC 客户端启停。

## 3. 业务背景和用途

CDC 同步客户端进程在运行时将自身状态信息注册到 ZooKeeper 的 `/bsoft-cdc/clients` 路径下，包括在线标识、IP 地址、采集任务列表、SCN 进度等。

运维和开发人员通过本功能查看上述信息，了解：
- 哪些 CDC 客户端正在运行；
- 各客户端下有哪些采集任务及其 SCN 采集进度；
- 客户端和采集任务的在线/离线状态。

客户端和采集任务均通过对应的 `alive` 临时节点判断在线状态。成功查询后，节点存在表示在线，节点不存在表示离线；查询失败或无法确认节点状态时，应显示未知或读取异常。普通身份、描述、SCN 等数据节点缺失不得用于推断离线。

## 4. 数据来源

初版由启用配置决定可见范围，ZooKeeper 补充运行信息，平台异步读取源库字典。数据来源见 [需求 §2](REQUIREMENTS.md)。

监控路径：`/bsoft-cdc/clients`（当前有效配置见 [ENVIRONMENT.md](../../baseline/ENVIRONMENT.md) §3）。

节点结构、数据格式和在线判定流程见[详细设计](DESIGN.md)。

## 5. 数据操作边界

**监控程序严格只读。** 开发环境独立造数授权仅限 [DATABASE §6](DATABASE.md)，不改运行权限。

- 不创建 ZooKeeper 节点；
- 不修改节点数据；
- 不删除节点；
- 不向数据库写入任何业务数据；
- 不提供客户端启停或其他控制操作。

后端通过 `ZooKeeperReadOnlyClient` 封装只读访问，按配置路径检查节点是否存在并读取数据。详见 [CLAUDE.md](../../../CLAUDE.md) §14。

## 6. 与其他功能的职责关系

| 功能 | 职责 | 与本功能的关系 |
|---|---|---|
| **job-failure-monitor**（故障监控） | Job 故障事件追踪、自动重启和恢复过程 | 职责分离：本功能展示 ZK 实时在线状态和 SCN，故障监控关注数据库中的故障事件和处理链路 |
| **large-screen**（数据同步统计大屏） | 基于 CDC 日志的增量统计可视化 | 职责分离：本功能展示 ZK 节点级运行信息，大屏展示数据库中的统计聚合数据 |
| **数据源/客户端/订阅配置管理** | CDC 配置数据的 CRUD 维护 | 职责分离：本功能只读监控，配置管理读写数据库 |

## 7. 关键代码位置

### 后端

以下路径用于帮助后续 Session 定位当前实现，不表示其中的页面结构、接口或可调整的实现算法已经成为最终基线。

| 层次 | 文件 | 说明 |
|---|---|---|
| Controller | `backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/controller/ZooKeeperMonitorController.java` | 提供当前 ZooKeeper 监控查询入口 |
| Service 接口 | `backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/service/ZooKeeperMonitorService.java` | `getClients()`、`isZooKeeperConnected()` |
| Service 实现 | `backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/service/impl/ZooKeeperMonitorServiceImpl.java` | 客户端和采集任务监控信息的只读读取与组装 |
| 只读客户端 | `backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/client/ZooKeeperReadOnlyClient.java` | ZooKeeper 只读访问封装（当前技术实现，不构成不可替换的功能基线） |
| 配置 | `backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/config/ZooKeeperConfig.java` | ZK 连接配置（connectString、rootPath、超时等） |
| VO | `backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/vo/` | `ZooKeeperClientMonitorResponse`、`ZooKeeperClientVO`、`ZooKeeperJobVO` |
| 解析器 | `backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/parser/NodeDataParser.java` | ZK 节点 JSON 数据解析 |

### 前端

| 层次 | 文件 | 说明 |
|---|---|---|
| 页面 | `frontend/src/views/cdc-node-status/CdcNodeStatusPage.vue` | 主页面：工具栏、自动刷新、卡片网格 |
| 组件 | `frontend/src/components/monitor/ClientCard.vue` | 客户端卡片：状态、IP、PID、Job 表格、SCN 展示 |
| API | `frontend/src/api/monitor.ts` | `fetchClients()`、`fetchZkHealth()` |
| 类型 | `frontend/src/types/monitor.ts` | 前端类型定义，对应后端 VO |
| 路由 | `frontend/src/router/index.ts` | 当前实现入口，仅供代码定位，不构成最终路由基线 |
| 菜单 | `frontend/src/config/menu.ts` | 当前实现入口，仅供代码定位，不构成最终菜单基线 |

## 8. 相关配置位置

| 配置 | 文件 |
|---|---|
| ZK 连接串、根路径 | `backend/src/main/resources/application-dev.yml`（`cdc.zookeeper.*`） |
| 环境变量默认值 | `agent-env.sh`（`CDC_ZK_CONNECT`、`CDC_ZK_ROOT`） |
| 项目级 ZK 环境配置 | [ENVIRONMENT.md](../../baseline/ENVIRONMENT.md) §3 |

## 9. 文档导航

| 文档 | 说明 |
|---|---|
| `README.md`（本文件） | 功能入口、定位、边界、代码位置 |
| [REQUIREMENTS.md](REQUIREMENTS.md) | 本轮目标及保留规则（已批准） |
| [ACCEPTANCE.md](ACCEPTANCE.md) | 本轮验收标准已批准，执行状态见清单 |
| [PROJECT.md](../../baseline/PROJECT.md) | 项目总览 |
| [ENVIRONMENT.md](../../baseline/ENVIRONMENT.md) | ZooKeeper 连接信息、地址、版本 |
| [ARCHITECTURE.md](../../baseline/ARCHITECTURE.md) | ZK 监控数据模型（§5） |
| [DEVELOPMENT_RULES.md](../../baseline/DEVELOPMENT_RULES.md) | ZooKeeper 操作规则（§5） |
| [DESIGN.md](DESIGN.md) | 聚合顺序、ZK 三态、缓存与有界调度（已批准） |
| [API.md](API.md) | 多选参数、响应字段和错误契约（已批准） |
| [UI.md](UI.md) | 查询、刷新、页签及任务字段（已批准） |
| [DATABASE.md](DATABASE.md) | 三表一致性快照、严格解析与源库查询（已批准） |
| [CLAUDE.md](../../../CLAUDE.md) | Agent 开发规范（§14 ZooKeeper 规则） |

## 10. 当前阶段的基线说明

本轮需求与验收标准已批准。四份目标设计已批准。本轮实现为 IMPLEMENTED_PENDING_REVIEW，152 项验收均为 NOT_RUN。旧版接口、页面和节点读取记录见 API、UI、DESIGN 的变更前实现附录。

## 11. 历史验收记录

[验收报告归档任务](./prompts/ZK-MONITOR-ACCEPTANCE-ARCHIVE-001.md)：已完成。

2026-07-20 的[集成验收报告](./reports/archive/zk-client-monitor-integration.md)记录了当时对 `/monitor/cdc-node` 页面的验证，涵盖两个只读 API、在线状态映射、刷新及异常处理。报告结论为 18 项收尾条件通过，后端 73 项测试全部通过。当前基线范围见 §10。

## 12. 接口文档整理

[接口建档任务](./prompts/ZK-MONITOR-API-001.md)：已完成。

## 13. 页面文档整理

[页面建档与旧稿整理](./prompts/ZK-MONITOR-UI-001.md)（已完成）：已按实现补建 [UI.md](UI.md)，删除候选稿，并归档 [2026-07-17 页面定稿](reports/archive/zk-client-monitor.md)。

## 14. 连接资料整理

[连接旧稿清理](prompts/ZK-MONITOR-CONNECTION-CLEANUP-001.md)（已完成）：已删除 2026-07-17 的旧环境连接记录，修复两处历史引用。现行连接配置见[环境基线](../../baseline/ENVIRONMENT.md) §3，只读约束见[开发规则](../../baseline/DEVELOPMENT_RULES.md) §5。

## 15. 节点读取设计整理

[节点读取设计建档](prompts/ZK-MONITOR-NODE-DESIGN-001.md)（已完成）：已补建[详细设计](DESIGN.md)，归档[节点树快照](reports/archive/node-tree.md)和[数据格式](reports/archive/node-data-format.md)，清理两份旧规则稿并更新引用。

## 16. SCN 更新时间提示

[SCN 更新时间提示需求修订](prompts/ZK-MONITOR-SCN-STALE-BASELINE-001.md)（已完成）。[需求 §5.3](REQUIREMENTS.md#53-scn-采集进度) 已按现行实现明确默认 24 小时、严格超过阈值才提示，以及提示与任务在线状态的关系。

## 17. 节点分析资料收尾

[分析资料收尾](prompts/ZK-MONITOR-ANALYSIS-CLOSEOUT-001.md)（已完成）：已核对八项决定并归档[负责人原始答复](reports/archive/open-questions.md)，删除早期候选字段映射和分析摘要。节点读取及状态判定见[详细设计](DESIGN.md)。
