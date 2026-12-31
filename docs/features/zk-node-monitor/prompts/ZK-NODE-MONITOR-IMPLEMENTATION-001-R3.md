# ZK-NODE-MONITOR-IMPLEMENTATION-001-R3

2026-12-31 · 阶段 8 定向修订 · develop · 保持 IMPLEMENTED_PENDING_REVIEW。正式验收 152 项 NOT_RUN。

## 1. 基准与范围

- B 为 [R2 实现 0f979b7547f6696a5d5561d808dcad61719c4229](https://github.com/acmilan1982/cdc-config-platform/commit/0f979b7547f6696a5d5561d808dcad61719c4229)。T 为负责人启动指令中的完整登记提交号。执行前在 /agent/cdc-config-platform 按 CLAUDE.md、agent-env.sh、docs/baseline/README.md、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) 与 DEVELOPMENT_RULES.md 完成预检，记录分支、HEAD、状态、索引、Java 8、Maven、Node、运行服务及版本。保护无关修改，.claude/settings.local.json 只记状态，不读取、复制或改动。
- 按启动授权 git fetch origin develop，核对实时远端及 FETCH_HEAD 为 T，唯一父提交为 B，仅修改本功能 README、REQUIREMENTS、ACCEPTANCE、API、UI、DESIGN 和新增本文件。develop 位于 B 且安全时 git merge --ff-only 至 T，已在 T 则跳过。漂移、分叉、冲突停报。不得覆盖工作区、reset、stash、clean、创建分支、暂存、Commit 或 Push。
- 从 [功能入口](../README.md) 进入 [需求 §11](../REQUIREMENTS.md)、[验收 §12](../ACCEPTANCE.md)、[设计](../DESIGN.md)、[接口](../API.md)、[页面](../UI.md)、[数据库](../DATABASE.md)。正文优先于历史附录和旧任务。核对[公共按钮规范](../../../baseline/primary-button-visual-template/README.md)。保留 R2 已正确实现的交互、原文诊断、异步缓存及调度约束。
- 允许改 backend 监控 zookeeper 包、前端 cdc-node-status、ClientCard、异常弹窗、monitor 类型与必要接口适配及相应测试，新增公共 PageErrorState 及测试，优先复用已有公共按钮样式。只接入该页，不改其他页面、全局布局或主题。文档只改本功能 README 当前进度和 R3 行。不得修改六份基线、配置、依赖或历史证据。

## 2. 先复现，再修订

1. B 中九个模拟探针无根，IP 和 status 缺失却触发 PARTIAL。先处理根存在性，成功查无根时直接生成离线卡片和未运行任务，零子路径访问。保持第五列可调度。区分局部存在性失败与全局故障，保留路径校验。根存在但探针离线仍读历史及任务，不能直接跳过。
2. 按需求 §11 逐字段容错。探针状态未知仅悬停文字显示具体原因，详细信息仅 status.detailInfo。移除重复全局、卡片及任务告警条。任务名称只取 DATA_SOURCE_ORG，取消读取任务根元数据，保留 ID 和信息图标。任务状态取自身 alive 和 description，状态获取失败统一用红色并悬停原因，不串到第五列。SCN 按有效值、严格时间及可配阈值判断，删除 running 限制，原动画及悬停不变。
3. B 中服务在 globalDown 后仍调用 getOrSchedule，且把单次 OperationTimeout 直接升级为全局。按 DESIGN §1～2 在首次及中途全局故障时终止本轮读取和新调度。局部异常不影响其他卡片。共享结果、令牌及已提交任务不动。配置库失败不碰 ZK。不要把单个源库错误升级到全页。
4. 按 UI §3 实现可复用公共错误组件和页面控制逻辑。公共组件只接收文案、按钮状态和重试事件。四类错误替换业务区，不显示旧数据或工具栏。清理计时器、草稿、结果、最后成功时间、滚动占位、浮层和弹窗，隔离迟到回调。错误页切回不重启计时。重新加载等价新进入，单请求不带 clientId，恢复全部、60 分钟、页顶，不重载浏览器。
5. B 中切页监听仅清计时器，详情弹窗 append-to-body。实测路由切换并清理弹层，防止遮罩残留。正常同范围刷新仍保持已打开快照。B 中第九行仅添加滚动类，实测 320px 未超过上限 360px。按八行可见高度修订，测量 8、9、12 项真实滚动及五列布局。

## 3. 验证与交付

- 替换与新口径冲突的断言并新增 R3-01～10 定向回归。模拟单项异常、连接正常的操作超时、全局失联、并发和迟到响应。不得通过断开真实服务、改库或写 ZK 制造异常。复用 R2 九探针及 42 项任务，不再造数，不操作 hosp-012 进程。
- 保护已运行的前后端和外部配置。使用隔离副本，依次运行 backend 的 mvn clean test、mvn clean package，frontend 的 npm test、npm run build。按既有测试范围核对外部访问，不启用重复 Kafka 消费者、真实 A03 IT 或未确认源库，不改其他模块测试。记录各命令退出码、用例数、跳过及构建结果。
- 使用真实浏览器和受控响应验证四种入口、全局故障、重载、跨页、弹窗、统计和滚动。记录路径调用次数、调度计数、错误页与恢复截图及实际滚动尺寸。自测可使用隔离临时实例，限本机，无新增 Kafka 消费，结束仅关闭本次临时实例。既有 8080 在上次报告中仍为 R1，核实版本，禁止将混合版本称为 R3 联调。实库、桩、自测及负责人目测分开记录。
- 核对实际文件与新增文件、限定路径 git diff --check、UTF-8、NUL。脚本、日志、截图留仓库外。按 CLAUDE.md §22 和流程 §13.4 回传每项改动、差异路径、外部操作、证据、未验证项及完整 AGENT_TASK_RESULT_BEGIN / AGENT_TASK_RESULT_END。task_code=ZK-NODE-MONITOR-IMPLEMENTATION-001-R3，result_commit_id 和 push_status 均为 NOT_APPLICABLE。保留工作区并停止等待复审，不标记复审通过或正式验收。
