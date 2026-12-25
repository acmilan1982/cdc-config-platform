# SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R1

2026-12-25 · 第 5 步 · 中心端配置视觉微调与本地复验

负责人查看四个分类的新版截图后同意追加 P06、P07。在开发机未提交的 P01～P05 成果上增量修改。保留现有分类、配色、留白、操作栏、摘要、标题和控件起点。仅交付本地预览。

## 现场与版本

1. 在 /agent/cdc-config-platform 核对 develop、HEAD、暂存区、工作区及运行状态。读取 CLAUDE.md、docs/baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md、[界面设计](../UI.md)和[专项验收](../ACCEPTANCE.md)。允许 git fetch origin develop。用负责人指定的完整 SHA 核对 FETCH_HEAD，唯一父提交须为 1e6c429a6dc9420c2ec5cd3e3195f0e166e51892，本次差异仅为本提示词和功能 README。用 git show 从该登记提交读取[登记](../README.md)和[上一轮提示词](./SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001.md)，上一轮只作核对，无需重做。
2. 本地代码基准预计 a4abb9c635f67b0bd05985fe780f6a2e6a5c5963。确认从该基准到登记提交仅涉及功能 README 和两份视觉提示词。保留开发机未提交的三个前端文件、功能 README、启动 R1 报告、视觉初版报告和运行日志。不读取或改动 .claude/settings.local.json。不合并、不清理、不覆盖本地改动。核对上一轮报告及实际差异，若缺失 P01～P05 或目标文件有无法辨认的修改，保留现场并报告。
3. 复用 5173 Vite 热更新和 8080 后端，保留正常运行的 Kafka 消费。无需重启或新开服务，不手工操作数据库、Kafka、ZooKeeper，不发起真实保存。

## 两项修改

- **P06 只读文本。** 只针对只读 TEXT 值展示框，宽度随控件列收缩，含边框的最大宽度为 400 CSS px。保留第二列左对齐起点、等宽字体和浅色底。允许长连续字符串在框内换行，完整可读、可复制，不截断或横向溢出。不要限制通用控件列、可编辑输入、异常原值、卡片和开关。
- **P07 单选和多选卡片。** 枚举名称 14px、字重 600、等宽，描述 14px，推荐和慎用标签 12px。保留原英文大小写、选中及风险样式、键盘操作。长描述与标签可换行，卡片高度随内容增长，保留同行等高，不设固定高度。保持配置项标题 16px / 600、标题与说明间距 8px、分类表头 17px / 600。

优先只改 frontend/src/views/server-config/ConfigValueEditor.vue 的局部样式。按需调整同目录 ServerConfigPage.vue 和 ServerConfigPage.spec.ts，保留原行为断言。不改业务逻辑、API、后端、公共样式、依赖或构建配置。仅新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R1/REPORT.md，保留本地 README，待发布时合并登记。

## 验证与交付

在 frontend 依次执行并记录统计和退出码。

~~~sh
npx vitest run src/views/server-config src/api/serverConfig.spec.ts
npm test
npm run build
~~~

- 浏览器核验 http://192.168.174.70:5173/config/server，覆盖 1920×920、1366×768、1024×768。记录两条只读值框实测宽度、宽屏普通控件左边界、两种卡片文字与两种标签的计算字号。逐视口检查四组保存按钮中心 Y 最大差不超过 1 CSS px，无横向溢出。
- 使用隔离模拟数据验证窄容器、连续长文本、长描述及慎用标签换行、末行不被吸底栏遮挡。确认切换分类、撤销、打开保存明细后取消和 40212 整页阻断行为不变。无法实测的项目明确写待测。
- 执行 git diff --check，复核变更范围。报告区分前次成果与本次增量，记录基准、登记 SHA、未合并原因、实测数据、服务状态及建议登记文字，不附真实配置值。返回页面地址、文件清单、待确认事项及 AGENT_TASK_RESULT_BEGIN/END。保持服务运行，等待负责人目测，不暂存、不提交、不推送。SC-RDAC-01～24 仍为 NOT_RUN，历史 66 项不变。
