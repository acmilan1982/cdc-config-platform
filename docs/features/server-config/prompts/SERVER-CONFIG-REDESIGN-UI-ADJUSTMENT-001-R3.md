# SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3

2026-12-25 · 第 5 步 · 保存确认弹窗与公共主操作按钮（方案 B）

负责人确认采用两列表格，右列上方原值、下方新值。新增可显式复用的公共按钮样式，仅在中心端配置使用。保留 P01～P08 的未提交成果，本轮只做增量实现、测试和开发机预览。

## 现场与依据

1. 在 /agent/cdc-config-platform 核对 develop、HEAD、暂存区、工作区及服务。阅读 CLAUDE.md、docs/baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md、[项目模板入口](../../baseline/README.md)、[功能 UI](../UI.md) §13、§21、[验收](../ACCEPTANCE.md)及实际组件。对照管理列表、新增编辑弹窗和列表表格模板及其 CSS。本任务明确新增一个公共样式文件，不授权迁移任何其他页面或改写正式基线。
2. 允许 git fetch origin develop。核实 FETCH_HEAD 等于负责人指定的 R3 登记提交，唯一父提交为 ffe7a6ea60b46c84dd65ab43838961eb17acd512，本次仅变更本提示词与功能 README。通过 git show 从登记提交读取[登记](../README.md)、[初版](./SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001.md)、[R1](./SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R1.md)、[R2](./SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2.md)，不重复执行历史任务。
3. 开发机代码基准预计 a4abb9c635f67b0bd05985fe780f6a2e6a5c5963。确认基准到登记提交的远端差异仅含功能 README 和四份视觉提示词。核对未提交的 ServerConfigPage.vue、ConfigValueEditor.vue、ServerConfigPage.spec.ts 及前三轮视觉报告。保留全部已有改动、本地 README、启动报告与日志，不读取或修改 .claude/settings.local.json。不合并、不清理、不覆盖。若前序成果缺失或有无法辨认的目标文件改动，保留现场并报告。
4. 复用 5173 Vite 热更新与 8080 后端，保持已有 Kafka 消费正常运行，不重复启动或重启应用，不手工操作数据库、Kafka 或 ZooKeeper，不向真实接口发送保存请求。

## 实施范围

- 新增 frontend/src/styles/buttons/app-primary-button.css。仅修改 frontend/src/views/server-config/ 下的 ServerConfigPage.vue、SaveConfirmDialog.vue、ServerConfigPage.spec.ts，必要时同目录新增 SaveConfirmDialog.spec.ts。仅新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3/REPORT.md。保持本地 README 不动，待发布时合并。
- **P09 两列变更明细。** 用有语义的表格替代独立卡片。「配置项」约 40%，名称 15px/600、垂直居中，保留 Key 图标及悬停、键盘焦点提示。「变更内容」约 60%，同一单元格内原值在上、新值在下，固定标签列宽，两行值从同一横坐标开始，换行也对齐。原值灰色等宽 14px，新值蓝色等宽 14px 加粗。沿用 changes 实际变更项及既有顺序、显示名称、原始值及规范化新值，保留空值占位、空白、换行、特殊字符与空列表处理，不额外规范化或重排。无分类列，不截断。
- **P10 尺寸与滚动。** 标题「确认保存」18px/600。提示「即将保存以下 X 项配置修改，请核对变更内容。」数量来自实际明细。弹窗宽 860px，窄屏保留安全边距。按视口限高，标题、汇总、表头、底部按钮保持可见，过长时仅明细区纵向滚动。普通行最小 64px，自然增高。1920×920 下以当前六项常规示例完整可见为目标，不压缩字号或裁剪长内容。兼顾窄屏和低高度，保证末行、焦点与按钮可达。
- **P11 公共主按钮。** 定义独立 .app-primary-button，在需要的组件显式引入并仅给目标按钮挂类，兼容 Element Plus 弹窗传送。样式仅命中该类，不依赖功能祖先，不覆盖全局 .el-button、主题变量或默认主色，不修改 main.ts 和既有模板。文件注释说明接入及状态。正常背景及边框 #09090b、白字、圆角 6px、字重 500，悬停 #27272a，按下 #18181b，键盘焦点清晰。禁用浅灰底搭配清晰灰字，加载深灰白字。兼容 loading 与 disabled 同时存在，加载优先，禁用或加载不响应悬停按下。保留原禁用、加载、事件和防重复提交语义。应用到「保存全部」「确认保存」，「撤销修改」「取消」保持白底次按钮。
- **P12 异常操作。** 「重新加载」「重试」显式接入同一公共样式。「重试加载」保持次按钮，不能按三者共用的 retry-load-btn 批量染色。保持 40212 整页阻断规则。保留现有蓝色选中、未保存、开关、已修改、分类色和风险提示。
- **P13 表格视觉。** 白色不透明表头、深色 14px/600、浅灰分隔线、普通行悬停 #f4f4f5。仅在该弹窗实现双行明细所需样式，不直接套用主列表固定行高、截断规则或新增编辑表单模板。保持现有取消、关闭、确认、保存异常与重载行为。不得改变业务逻辑、API、后端、依赖及公共布局。

## 验证与交付

在 frontend 依次运行并记录统计与退出码。调整受布局影响的断言，保留行为覆盖，不跳测。

~~~sh
npx vitest run src/views/server-config src/api/serverConfig.spec.ts
npm test
npm run build
~~~

- 浏览器访问 http://192.168.174.70:5173/config/server。在 1920×920、1366×768、1024×768 及窄容器复验，记录弹窗宽度、六项可见性、原新值起点差、表头和底栏滚动前后位置、长内容和末行。检查 Key 焦点、取消后保留编辑且无 POST。回归 P08 跨组徽标及吸底栏。
- 仅用隔离模拟接口测试长连续文本、空值、换行、特殊字符、200 项滚动与 201 项拦截、确认仅一次提交、加载与异常重试。核对四个主按钮及三个次按钮状态、计算颜色和键盘焦点。对比接入前后数据源管理、探针端管理的新增、主提交和普通按钮，确认首次进入和切离本页后均无污染。不能实测的项目明确标待测，禁止把模拟结果写作真实保存。
- 执行 git diff --check 并单独检查新增文件。报告区分原有成果与本轮增量，记录基准、登记 SHA、未合并原因、公共样式用法与影响范围、实测和未测项、后续 UI 与项目模板文档同步建议。不得写入真实配置值或凭据。返回页面地址、结果、文件清单和 AGENT_TASK_RESULT_BEGIN/END。保留运行现场供负责人目测，不暂存、提交、推送，不进入下一步。SC-RDAC-01～24 保持 NOT_RUN，历史 66 项结论不变。
