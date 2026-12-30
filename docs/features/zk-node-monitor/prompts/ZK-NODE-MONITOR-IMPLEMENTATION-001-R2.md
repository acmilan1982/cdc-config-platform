# ZK-NODE-MONITOR-IMPLEMENTATION-001-R2

2026-12-30 · 阶段 8 定向修订 · develop · 负责人已批准 [需求 §10](../REQUIREMENTS.md) 的 12 项和配套基线。执行实现、自测及开发数据准备。保留 IMPLEMENTED_PENDING_REVIEW 和 142 项 NOT_RUN，不执行正式验收。

## 1. 环境和同步

1. 在 /agent/cdc-config-platform 按 CLAUDE.md、agent-env.sh 和 [开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) 完成通用及双端环境预检，核对 JDK 8、Maven、Node、分支、起始 HEAD、状态、索引及运行服务。保护既有修改，.claude/settings.local.json 仅记状态，不读、不复制、不操作。不得 reset、stash、clean、覆盖工作区或强推。
2. B 为 R1 提交 [cd3312a8e21e5a468f50454f384a1b8469997a4a](https://github.com/acmilan1982/cdc-config-platform/commit/cd3312a8e21e5a468f50454f384a1b8469997a4a)，T 为负责人转发的完整登记提交号。按启动指令授权 git fetch origin develop，确认实时远端与 FETCH_HEAD 均为 T，唯一父提交 B，差异仅为本功能 README、REQUIREMENTS、ACCEPTANCE、DESIGN、API、UI、DATABASE 和新增本提示词。当前 develop 在 B 且无冲突时仅 git merge --ff-only T（替换为完整提交号），已在 T 则跳过。漂移、分叉或改动冲突时停报。
3. 经 [功能入口](../README.md) 读取 [需求](../REQUIREMENTS.md)、[验收](../ACCEPTANCE.md)、[设计](../DESIGN.md)、[接口](../API.md)、[页面](../UI.md)、[数据库](../DATABASE.md) 正文。按 docs/baseline/README.md 核对开发规则及 query-list-page-template 的 README、SHARED_COMPONENT_DESIGN、MIGRATION。以 T 的批准正文为准，旧任务和历史附录仅追溯。R1 P01、P02 按 RULE-01 替换，保留其余正确行为。
4. 后端限 monitor/zookeeper 包及对应测试。前端限 views/cdc-node-status、components/monitor/ClientCard 及必要的本页专用弹窗、types/monitor.ts、api/monitor.ts、本路由元数据及相应测试。文档仅更新本功能 README 的 R2 进度和任务行。不得改其他模块、公共组件、全局主题、依赖、配置、六份基线及提示词。造数脚本和证据留仓库外。无实现代码暂存、Commit 或 Push 授权。

## 2. 复现及修订

- R1 双列任务表列宽合计至少 910px，约 744px 可用时最后一列被挤出。UI-01 保持统一卡宽和原断点，按容器分配前三列，可省略看全文，两列时间完整。UI-09 仅删除卡内详细信息复制及无用逻辑，保留原全文悬停、空态和纵向滚动。
- R1 同范围加载临时插入提示、两个按钮共用 loading、点击缩放，跨范围清空导致高度变化。UI-04～06、UI-08 采用参考页按钮视觉、加载占位和标签样式，开启本路由 stableScrollbarGutter。按 UI §4.2 分离请求来源和在途禁用，避免加载位移，不能通过保留错误范围的旧数据消除抖动。保留真实告警和重试，不加重置、倒计时或搜索。
- UI-07 同一配置读取增加 CLIENT_DESC 和全量 clientDescriptions，保留 clientOptions 原类型，空白回退、长描述悬停。验证重复描述、特殊 ID、全选互斥、已选折叠、未提交草稿、失效纠正及关闭重开。无新增请求，不访问 CDC_DATA_SOURCE_RUN_STATE。
- RULE-01、UI-02～03 取消本模块诊断脱敏和固定 420px 长浮层。按 API §3 传递原始错误项、阶段、异常类型、消息和完整栈，真实异常记录完整日志。保留安全纯文本渲染，校验不伪造异常，禁止额外导出配置对象。替换旧遮蔽断言为原文一致性和标记不执行断言。单元格与悬停分层，链接可点击，详情锁定同次结果，支持滚动、折叠及复制全部。实际开发 HTTP 地址验证复制，必要时提供非安全上下文兼容处理，失败明确反馈。
- 保持配置三表只读、启用口径、范围内只读 ZK、全部解析成功才连接、每源库单任务、上次终态立即返回、无临时轮询。调度拒绝、错误覆盖、后续恢复、时间互斥和严格解析均回归。

## 3. 自测和开发数据

1. 先跑受影响定向测试，再串行执行 backend 的 mvn clean test、mvn clean package 和 frontend 的 npm test、npm run build。记录各自退出码、数量、跳过及构建结果，禁止跳过测试或放宽无关断言。先核实正在运行的开发服务和 Kafka 消费实例，使用仓库外独立副本构建以保护运行 JAR、Vite 和工作区。不为测试补配 Kafka，不启动重复消费者。沿用既有开发测试权限，ZK 只读。不得擅自启停既有服务、修改外置配置或操作 sync-client。若服务仍为 R1，明确区分版本，不能把混合版本当作 R2 联调。
2. DATA-01、DATA-02 已明确授权直接在开发 CDC 下造数，按 DATABASE §6 逐项执行，无需备份，成功后保留。仅三表新增九个模拟探针、42 个模拟源、隔离模拟目标及必要订阅，确保无真实引用和外部访问。先核对实际约束、现场身份、引用及幂等性。预检不符不写，失败回滚，报告具体阻点并继续独立验证。SQL 事务提交区别于 Git Commit。hosp-012 由负责人自行启动。不得改原配置或写 ZK。造数放在全量测试后，避免影响既有数据断言，随后只读复核实际关联。
3. 对照验收 §11 做开发自测。真实浏览器验证断点两侧和常见桌面宽度、短长卡、按钮和滚动条稳定性，记录加载前中后元素坐标、表格 scrollWidth/clientWidth 及截图。用隔离本地页面和受控响应覆盖多行错误、150 项、网络延迟、拒绝、嵌套异常、刷新后弹窗不变及复制，不往业务代码塞模拟数据。现场可用则核对真实开发数据。区分浏览器桩、实库和真实联调，缺环境明确列出未验证项；仅组件测试不能替代真实浏览器。
4. 按路径检查 git diff --check、未跟踪文件、UTF-8、NUL 和变更范围。不提交运行日志、实库凭据或造数材料。回传 12 项对照、文件清单、测试与截图证据路径、三表实际新增与复用数、事务结果、现场服务版本、外部操作、未验证项和工作区状态。按 CLAUDE.md §22 附完整 AGENT_TASK_RESULT_BEGIN 至 AGENT_TASK_RESULT_END，task_code=ZK-NODE-MONITOR-IMPLEMENTATION-001-R2，result_commit_id 和 push_status 均为 NOT_APPLICABLE，database_write_status 按实填写。停止等待 GPT 定向复审与负责人复验。
