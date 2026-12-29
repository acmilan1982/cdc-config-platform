# ZK-NODE-MONITOR-IMPLEMENTATION-001

2026-12-29 · CDC 节点状态 · 阶段 7 前后端实现与自测 · develop

## 1. 目标和停止点

按批准基线一次完成探针端多选、配置驱动的卡片与任务、ZK 三态、订阅表最近修改时间、异步防重与测试。保留原监控能力。工作副本完成后交负责人和 GPT 复审。全部规定自测通过时最高为 IMPLEMENTED_PENDING_REVIEW。人工目测、实现批准、正式验收及生产启用均未执行，不改变 130 项 NOT_RUN。

## 2. 启动与版本

- 设计批准基线 B 为 `1998ece3d6e2b0658c1d696495d20982018e378f`。登记提交 T 以负责人启动指令中的完整 SHA 为准。T 必须以 B 为唯一父提交，差异仅为新增 `docs/features/zk-node-monitor/prompts/ZK-NODE-MONITOR-IMPLEMENTATION-001.md` 和修改同功能 README.md。核对 T 中本文件及任务行。实际实现以 T 为起点，不能直接在 B 开发。
- 按 CLAUDE.md §3、§5～10，在 /agent/cdc-config-platform 加载 agent-env.sh，记录原始 HEAD、分支、状态、远端及环境预检，确认 develop。若启动指令明确授权同步，可执行 `git fetch origin develop`，核对 FETCH_HEAD、实时远端与 T 一致。仅在本地落后且为 T 的祖先、不会覆盖既有改动时执行 `git merge --ff-only <T的完整SHA>`。已在 T 时跳过合并。分叉、超前、远端漂移或版本无法核实时报告并停止，禁止自行换版本。
- 区分既有、任务及重叠修改。保护无关文件，尤其 .claude/settings.local.json 只记状态，不读内容、不复制。重叠且无法安全分离时停止受影响操作。禁止 reset、checkout 覆盖、clean、stash、rebase、强推及删除既有文件。不得擅装依赖或调整环境。

## 3. 必读资料与现状

1. 从根 CLAUDE.md、docs/baseline/README.md 读完规定的项目级基线及 FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md，特别是开发规则 §11、流程 §§12～14、20。按 §3.4 读取 query-list-page-template 的 README、SHARED_COMPONENT_DESIGN、MIGRATION，评估适用的表格规则。保留监控卡片，不迁移公共模板。
2. 经 docs/features/README.md 进入[功能入口](../README.md)。完整读取 [REQUIREMENTS](../REQUIREMENTS.md)、[ACCEPTANCE](../ACCEPTANCE.md)、[DESIGN](../DESIGN.md)、[API](../API.md)、[UI](../UI.md)、[DATABASE](../DATABASE.md)。目标以批准正文为准，附录记录旧实现。读 docs/database/README.md 及相关三表定义、关联和码值，核对[订阅协议](../../data-subscription/DATABASE.md)。
3. 核对当前控制器、只读客户端、服务、VO、异常处理、连接工厂、配置和原测试。检查前端 monitor API 与类型、节点页、ClientCard、DataSourceSnapshotQueryBar、常驻页和故障监控调用。现行列表从 ZK 枚举，节点页首次先打 health，无法涵盖尚无节点的配置，也没有源库结果。先列出与批准目标的差距。发现必须修改业务规则或基线冲突时暂停相关实现并提供证据，禁止自行重定规则。

## 4. 允许变更

- 后端限 backend/src/main/java/com/bsoft/cdcconfig/monitor/zookeeper/ 内的实现及该功能专用新增类、对应 backend/src/test 测试、backend/src/main/resources/application.yml 本功能配置段。复用现有连接工厂和公共响应，异常映射限定本控制器。不得改变全局异常、驱动或连接池行为。
- 前端限 frontend/src 下 views/cdc-node-status/、components/monitor/ClientCard.vue 及必要的本页专用组件、api/monitor.ts、types/monitor.ts、stores/tabs.ts、layouts/InDocumentPageHost.vue 及相应测试。常驻页改动仅限本路由注册和必要映射。沿用项目已有测试位置和依赖。
- 文档仅在交付时更新功能 README 本任务行，写实际交付、自测、问题与下一步。禁止改六份批准基线、提示词、其他业务模块、依赖清单、公共样式和历史证据。确需越界先报告原因及最小范围。

## 5. 实现检查点

### 配置与范围

- 每次进入、查询、刷新、重试通过同一 clients GET。用重复 clientId 键，全部省略，校验、失效回退、完整候选及结构按 API。节点页移除前置 health，保留故障监控原契约。禁止任何路径读取 CDC_DATA_SOURCE_RUN_STATE。
- 同一干净连接、关闭自动提交、事务第一句 SET TRANSACTION READ ONLY，批量完整读取 CDC_CLIENT_MULTIPLE、CDC_DATA_SOURCE、CDC_DATA_SUBSCRIBE，含完整 CLOB 独立原文。释放资源后才访问下游。不可仅靠 Spring readOnly。三表或流读取失败返回 HTTP 503 / 50301，不读 ZK、不调度、不清历史缓存。内容异常按 E01～E29 局部处理。
- 启用配置决定候选和骨架，按原 ID 精确关联，筛选后只访问范围内 ZK、结果和新任务。保留零任务卡片，忽略 ZK 独有项。探针与任务独立检查 alive，区分确认缺失与检查异常。未知用 null，保留可读字段。ZK 故障不阻止源库调度。保持 SCN 原值、秒差及严格超过阈值才提示。

### 源库任务

- 严格采用 DESIGN §4 的六个 application.yml 固定值，线程 10、队列 200、连接 5000 ms、读取 10000 ms、SQL 5 秒、每批 500 对。不加环境变量占位符或新配置入口。
- 本次请求先按源库去重，单例按 DATA_SOURCE_ID 原子取得上次终态并占位，排队和执行合计最多一个。锁外提交，拒绝立即写失败并释放，不在请求线程执行。返回旧快照或 PENDING，不等待。实际退出后按令牌原子替换并释放，NULL、失败、超时均覆盖。旧配置任务允许写回。无配置或解析缓存、最小间隔、主动重试、推送和临时轮询。
- 异步按 DATABASE §§3～4 先筛有效订阅，再校验全部清单，再查连接参数。任一清单错误必须零连接、零 SQL，保留全部错误、原位置与脱敏摘要。连接错误按 reason 换行汇总。成对绑定字典名，去重后同连接同只读事务串行分批，查询 ALL_TAB_MODIFICATIONS 最大时间。任一批失败终止并丢弃部分值。资源和线程池可清理，超时不能提前放开仍在执行的任务。

### 页面

- 对齐 API 的布尔空值、错误码、事件时间与五种 sourceModification 状态。工具栏默认全部，仅查询，无搜索、重置或吸顶。草稿与已生效条件隔离，手动和自动刷新均沿用已生效条件。仅统计当前卡片，未知橙色常驻。配置失败清结果与统计，保留重试和计时。
- 保留单/双列、复制及任务滚动。第五列仅单元格悬停，解析失败显示红色“订阅表解析失败”，全部定位可滚动，未访问源库不显示查询时间。其他文案严格按 UI。保留源库时间及原 SCN 语义，平台用北京时间，无跨时钟差值告警。不得泄露凭据、连接串、SQL、原始异常或敏感详情。
- 常驻页切走停计时，切回保留条件和结果，关闭重开或 F5 重置。只用一个定时器，防并发提交、晚到响应和隐藏页重启计时。

## 6. 验证与权限

本轮使用隔离桩、模拟 JDBC、可控任务和前端模拟响应。实现只读访问代码，执行自测时禁止连接真实配置库、医院源库、目标库、ZooKeeper、Kafka 或生产系统。无 DDL、DML、统计刷新、写入、迁移、生产开关和业务服务启停授权。先核对测试配置避免意外外连。真实 G-C、运行环境联调及负责人目测待另行安排。不能以桩测试代替实库证据。

|自测范围|最低检查点|
|---|---|
|AC01～11、AC65～79、G-E～H|10 选 5、失效回退、无节点、整体及局部 ZK 错误、未知计数、草稿隔离、关闭重开、迟到响应、配置失败前置拦截|
|AC12～26、AC48～64、AC80～86、EX30～34|阻塞后并发请求验证排队和运行防重、快速返回、拒绝与超时释放、共享源库、旧配置写回、一致快照、脱离连接的长 CLOB、成功值回退或被 NULL 覆盖|
|AC27～47、EX01～29、G-B、G-D、G-I、G-J|149 合法加 1 非法、整条空、多处定位、无订阅、跨 Schema、500/501/1200 对、第二批失败不执行第三批、三类超时、同类参数错误、24 小时及多 1 秒|
|G-A、相邻回归|用组件测试检查单元格及浮层、复制、空态、滚动、时间展示与定时器。回归故障监控 health 和既有常驻页。真实视觉效果留给人工目测|

在自测中断言路径、参数、连接及 SQL 次数、线程与队列峰值、资源释放和脱敏。按 CLAUDE.md §§15～17 分别在 backend 运行 `mvn clean test`、`mvn clean package`，在 frontend 运行 `npm test`、`npm run build`，执行其余适用已有检查。记录命令、退出码、通过/失败/跳过数，避免重复计数。修复本任务引入的问题并重跑。既有无关失败或外部依赖阻断按仓库规则停报，列明可复现依据，不能跳过后宣称成功。

## 7. 交付与复审

- 以 T 为基准检查工作副本，分别核对已跟踪差异和新增文件，执行限定任务路径的 git diff --check，另查新增文件、编码、敏感数据与范围。比对前后 git status，列出每个文件归属。保留修改供复审。无实现代码暂存、Commit、Push 或 force push 授权，登记提交不授权发布实现。干净提交验证待获准提交后按流程补做，不报告为已完成。
- 按开发流程 §13.4 和开发规则 §11 返回可复核的脱敏差异材料、实现与用例对应、测试构建证据、风险及待验证项。区分启动前 HEAD、B、T、结束 HEAD、远端与 ahead/behind。说明真实访问、写入、服务操作、工作区保护及未执行项。更新 README 原任务行，不新建仓库报告。
- 最后逐字段输出 CLAUDE.md §22 的 AGENT_TASK_RESULT_BEGIN 至 AGENT_TASK_RESULT_END 完整结果块。task_code=ZK-NODE-MONITOR-IMPLEMENTATION-001，base_commit_id 记录启动前实际 HEAD，result_commit_id 与 push_status 为 NOT_APPLICABLE，数据库和 ZK 写入均为 NOT_REQUESTED。未满足规定条件时如实报告 FAILED 和原因。
- 报告后停止。等待代码复审、负责人目测及下一步授权，不自行进入正式验收。
