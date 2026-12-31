# ZK-NODE-MONITOR-IMPLEMENTATION-001-R4

2026-12-31 · develop · 阶段 8 定向修订 · 负责人已同意 P01～P04。只做本轮四项，保持 IMPLEMENTED_PENDING_REVIEW，152 项正式验收均为 NOT_RUN。

## 1. 现场及范围

- B 为 [R3 实现 1afa1dc07dd8989e4e5126ba58f236496a18bb09](https://github.com/acmilan1982/cdc-config-platform/commit/1afa1dc07dd8989e4e5126ba58f236496a18bb09)，T 为启动指令给出的 R4 登记提交。按 CLAUDE.md、agent-env.sh、docs/baseline/README.md、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) 及 DEVELOPMENT_RULES.md 预检，核对分支、工作区、索引、工具链及运行版本。保护既有修改，.claude/settings.local.json 只记状态，不读、不复制、不改动。
- 按启动指令 git fetch origin develop，核对实时远端和 FETCH_HEAD 为 T，T 唯一父提交为 B，差异仅本提示词及功能 README。develop 在 B 且可安全快进时 git merge --ff-only 至 T，已在 T 则跳过。漂移、分叉、冲突停报，不覆盖工作区。
- 从[功能入口](../README.md)复核[需求 §11](../REQUIREMENTS.md)、[验收 §12](../ACCEPTANCE.md)、[设计](../DESIGN.md)、[接口 §2](../API.md)、[页面 §3](../UI.md)及 [R3](ZK-NODE-MONITOR-IMPLEMENTATION-001-R3.md)。本次明确“顶部未知”指每张卡片标题行。保留 R3 其余行为。
- 允许修改后端 monitor/zookeeper 的 ZooKeeperMonitorServiceImpl 及必要的局部诊断辅助逻辑、相应服务及接口测试，前端 ClientCard.vue、CdcNodeStatusPage.vue、src/types/monitor.ts 及对应测试。文档只更新本功能 README 当前进度和 R4 行。不改六份基线、公共组件、配置、依赖、其他页面或模块。

## 2. 先复现，再修订

### P01 未知原因的位置（R3-05）

当前 CdcNodeStatusPage 把多个探针原因汇总在工具栏，ClientCard 的 online-text 没有提示。移除汇总悬停和相关计算，保留橙色未知计数（含零）。仅各卡片标题行的橙色“未知”文字可悬停显示本探针原因，圆点、在线、离线均无该提示。保留路径图标。原因不写入详情、卡片正文或全局告警，详情仅取探针 status.detailInfo。不得混入其他探针、任务或第五列错误。

### P02 局部错误定位（R3-05、07）

当前固定的“client alive 检查失败”等只说明步骤。复用各自 warnings，对探针根、探针 alive、任务 alive 的局部存在性异常及任务运行时 status 读取异常，提供操作、实际节点路径、可定位的异常类型及简短具体原因。保留有效底层原因，异常消息为空时仍能定位。无异常对象的缺失、空内容、非法 JSON、description 不可用按可辨识事实说明，读取接口无法区分缺失和空时合并说明，不虚构原因。通过纯文本展示，长行可换行，不加入完整 Java 栈或新弹窗。无效路径不发请求，不误报已访问。
保持全局故障优先，连接正常的单次 OperationTimeout 仍局部处理。已确认根不存在仍离线无警告、零子路径访问，普通 IP、探针 status、alive 内容或 SCN 局部异常保持原占位规则。任务异常仅在状态列提示。

### P03 任务状态判定（R3-07）

ClientCard.jobStatusInfo 移除按中文文案相等判断失败的逻辑。running=false 显示未运行，null 显示红色“状态获取失败”。true 且读取正常、描述有效时展示原文，即使原文恰为“状态获取失败”也保持普通样式。true 且状态读取失败（按 readStatus 及状态错误信息判定，含 PARTIAL）或描述缺失时才按异常展示并悬停具体原因。不用其他列错误推断状态，不改变 SCN 及源库查询结果。

### P04 接口空值（R3-02、06）

将 ZooKeeperJobVO.displayName、ZooKeeperClientMonitorResponse.refreshedAt 定义为 string | null，字段保持必有。核对实际响应序列化及消费处。机构空白或缺失返回 null，名称显示 --，不回退 ID。ZK 整体不可用时 refreshedAt 为 null，直接进入错误页，不合成成功时间。用真实类型构造测试数据，不以 any、强制断言或放宽编译选项绕过。

## 3. 验证与停止点

1. 替换 R3 中绑定工具栏的旧断言。新增后端和前端定向回归，覆盖两张未知卡片不同原因、在线离线对照、局部超时及连接丢失、无异常消息、任务状态缺失及解析错误、正常同文案与真实失败并列、两个真实 null 契约。核对警告归属、详情、第五列和原 SCN 告警不受影响。
2. 真实浏览器用受控响应逐个悬停工具栏、卡片文字及任务状态，记录触发元素、可见内容、截图及切换后清理情况。检查长原因不撑宽卡片，错误页重载正常。区分受控响应、后端测试、实际联调与负责人目测。
3. 保护既有服务和模拟数据。使用隔离副本依次运行 backend 的 mvn clean test、mvn clean package 及 frontend 的 npm test、npm run build，记录退出码、通过/失败/跳过及重跑原因。禁止跳测、放宽断言、启用真实 A03 IT、重复 Kafka 消费、写库或写 ZK、断开真实服务或操作 hosp-012。仅可按需启动本机隔离自测实例，结束关闭本轮实例。不得部署或启停既有服务。
4. 核对实际修改及新增文件、限定路径 diff --check、UTF-8 和 NUL，日志截图留仓库外。按 CLAUDE.md §22 和流程 §13.4 返回 P01～P04 改动与证据、文件清单、外部操作、未验证项及完整 AGENT_TASK_RESULT_BEGIN / AGENT_TASK_RESULT_END。task_code=ZK-NODE-MONITOR-IMPLEMENTATION-001-R4，result_commit_id 和 push_status 为 NOT_APPLICABLE。保留工作区等待 GPT 复审，不暂存、不 Commit、不 Push，不改验收状态。
