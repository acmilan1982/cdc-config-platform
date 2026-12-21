# LARGE-SCREEN-DISPLAY-OPTIMIZATION-001

## 任务与现场

在 /agent/cdc-config-platform 的 develop 按 CLAUDE.md、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)与[大屏进度](../README.md)接手。按启动指令安全快进到登记提交，父提交 `b7075a97a106576fea45f71c6d33b52a026fb81e`，登记差异仅本提示词、README、REQUIREMENTS、ACCEPTANCE。核对分支、SHA、工作区，分叉或覆盖风险即停，保留既有修改，不读写 .claude/settings.local.json。

阅读六份大屏基线，按[展示需求 R47～R51](../REQUIREMENTS.md#display-optimization)和[验收 A65～A70](../ACCEPTANCE.md#display-checks)执行。仅在 frontend 大屏组件、直接相关格式化和布局工具及测试内实现。旧界面基线的局部差异按本次已批准条款处理，其他行为保留。不要重跑 Kafka 任务。

## 实施

1. 从 frontend/src/views/large-screen/LargeScreenPage.vue 核对传参。LargeScreenCenter.vue 两个核心量分别按原始条数选单位，复用 format.ts，保留精确悬停。避免全局修改 formatWan 影响其他图表。
2. LargeScreenLeft.vue 在标题与滚动区之间固定三项机构汇总。使用本次快照完整 sourceDatabases，按 totalCount > 0 计数。不要读取滚动副本、可见行或 sourceDbCount。重测滚动容器净高，保持 R38 的停留、回顶、悬停与完整行显示。
3. LargeScreenRight.vue 沿用现有正峰值定位，绘制一个分时数值标签。当前小时与峰值重合时保留绿色和时间标记，标签错开，首尾、缩放和换主题后仍完整可读。七日折线仅将 smooth 从 true 调至 0.2，不改变柱、节点、坐标口径和七日峰值逻辑。
4. LargeScreenCenter.vue 目标库表格按列标明单位，错误量复用 formatRaw。核对表头、列宽、数字对齐及长名称省略，不改变行排序、峰值行高亮和滚动。
5. 不改最近更新时间、成功率、刷新、接口、后端、配置、数据库、Kafka 或 ZooKeeper。禁止改 backend 静态包、依赖、文档、SQL 或重启服务。不新增筛选、图例或状态指标。

## 验证与停止点

使用项目既有前端工具运行相关定向测试和 npm run build，覆盖 A65～A70，补齐边界用例，保留未受影响的断言。先确认构建输出不覆盖受控后端资源。使用已有 5173 开发前端的 /large-screen 检查热更新，使用本地模拟快照覆盖线上没有的场景，禁止改真实数据。按 1920×1080 并兼顾宽屏、缩放、全屏及主题切换检查遮挡和裁切。若无法浏览器验证，记录未验证项，保留人工目测入口。不额外启停服务。

检查 git diff --check、文件范围及敏感信息。按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、文件清单、测试命令及结果、页面 URL、可验证的展示样例、截图或受限证据位置及未验证项。不得将原始数据或截图提交仓库。保留工作区等待负责人目测、单独发布授权和远程复审，不暂存、不提交、不推送。不得自行宣告正式验收通过。
