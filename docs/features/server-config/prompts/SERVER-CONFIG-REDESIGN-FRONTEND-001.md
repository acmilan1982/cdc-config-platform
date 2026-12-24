# SERVER-CONFIG-REDESIGN-FRONTEND-001 · 中心端配置分类卡片改版第 4 步

## 1. 目标、依据和现场

改造原菜单“配置管理 → 中心端配置”下的 /config/server。交付前端本地实现、自动化测试、构建和复审报告，最高状态为本地实现完成、待远端复审。第 5 步才进行真实联调与负责人视觉确认。

在 /agent/cdc-config-platform 遵守根目录 CLAUDE.md 和[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)。核对 develop、索引、工作区、远端和环境。实际工作基准为下发指令中的登记提交，其唯一父提交应为 `835180914f3b98d1eb08393f2cd1c257e3a1b694`，差异仅本提示词和功能 README。仅当下发指令授权才允许 fetch 和快进到登记版。不得读取、暂存或覆盖预存的 .claude/settings.local.json。遇分叉、版本不符、工作区冲突或环境不满足，停止报告。

阅读[功能入口](../README.md)、[需求 §21](../REQUIREMENTS.md#sc-redesign)、[验收 §7](../ACCEPTANCE.md#sc-redesign-ac)、[总体设计 §20](../DESIGN.md#sc4-design)、[界面 §21](../UI.md#sc4-ui)、[接口 §12](../API.md#sc4-api)、[数据库 §19](../DATABASE.md#sc4-database)。改版按上述批准章节，未变行为沿用既有契约。迁移和后端 R1 已完成，见[后端报告](../reports/SERVER-CONFIG-REDESIGN-BACKEND-001/REPORT.md)及[R1 报告](../reports/SERVER-CONFIG-REDESIGN-BACKEND-001-R1/REPORT.md)。只读核对现有后端 VO、Controller、校验器及序列化测试。不重复执行历史任务。

## 2. 修改范围

- frontend/src/views/server-config/ 内的 ServerConfigPage.vue、ConfigValueEditor.vue、SaveConfirmDialog.vue、configRules.ts、types.ts 和相关测试，可在该目录按需拆分局部组件、样式及纯函数。
- frontend/src/api/serverConfig.ts、frontend/src/api/serverConfig.spec.ts、frontend/src/types/serverConfig.ts。沿用现有 Vue 3、TypeScript、Element Plus、图标和公共能力。先核对页面实际滚动容器、系统侧栏折叠及确认框实现。
- 仅更新功能 README 的第 4 步进度和本任务行，新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-FRONTEND-001/REPORT.md。
- 不改后端、全局 HTTP 拦截器、公共组件、菜单、路由、系统外壳、其他页面、依赖或锁文件、其他基线及历史材料。若确需扩围，列出原因报审。禁止连接真实数据库、Kafka、ZooKeeper 或真实业务接口，禁止启动或停止服务、部署、迁移及执行第 5 步。

## 3. 视觉实现

已从负责人提供的 server-config-redesign.zip 中提取以下参考细节。无需在服务器寻找压缩包。参考中的 ServerConfigPage.vue 含部分转义标记，configCategories.ts 按旧 Key 分组，ConfigValueEditor.vue 使用多选小标签。仅复用视觉语言，以下要求与 UI §21 共同指导实现，差异以批准设计为准。

| 区域 | 参考细节（尺寸单位 px） |
|---|---|
| 整体 | 现有系统外壳内，摘要与工作区间距 20。白色卡片、圆角 12、1px #e2e8f0 边框、轻阴影 0 1px 2px rgba(15,23,42,.04)。样式局部生效 |
| 摘要 | 内边距 16×20。左侧“中心端参数配置”17px/600，有改动时跟浅蓝色“N 项未保存”胶囊。右侧灰色 12px 信息间距 16，中心端 ID 用等宽浅灰底，显示总数、可编辑、只读，均为全页计数 |
| 分类导航 | 240px + 20px 间距 + minmax(0,1fr)。左栏 sticky 距顶部 16，内边距 10。“配置分类”小标题，按钮间距 4、内边距 10×12、圆角 8，名称 13px/500，右侧显示未保存数、条数及错误标记。选中用浅底、细边框、深色文字，无左竖线 |
| 当前分类 | 右侧只展示当前组。表头统一 #e6ecf3，左侧 4px 分类色条，内边距 14×24。左侧标题 15px/600 与导航同名，旁边按需显示组内未保存数，右侧显示项目数。不加编号、圆点或副标题 |
| 行 | 内边距 18×24，分隔线 #f1f5f9。标题 14px/500，灰色说明 13px，标题旁有只读或已修改标签、Key 信息图标。修改行 #f0f7ff 加内侧 3px 蓝线。普通控件靠右；两类卡片控件均在说明下方铺满，间距 12 |
| 选项 | 按选项数排两列或三列，间距 8，内边距 10×12，圆角 8，浅灰细框。顶部 14px 选择标记、等宽英文 label 和常显标签，下方中文说明。选中蓝框 #2563eb 配 #eff6ff，慎用选中用 #d97706 配 #fffbeb。单选圆点、多选方勾，整卡可点击且一次只切换一次 |
| 操作栏 | 内容区吸底，白色轻透背景和顶部细边框，参考高度 60，左右内边距 24。按实际栏高预留空间，始终可见，禁止直接按视口 left:0 覆盖系统菜单。适配侧栏折叠、短页、最后一行与多行提示 |
| 窄屏 | 以实际内容宽度为准，≤960 导航移至上方、解除侧栏吸附、行控件另起。更窄时选项单列，摘要、底栏和按钮可折行。长 ID、中文说明、无空格长串、错误原因和确认框不得撑破页面 |

| 分类 ID | 导航选中底色 | 边框 | 文字 | 表头色条 |
|---|---|---|---|---|
| KAFKA | #eff6ff | #bfdbfe | #1e40af | #2563eb |
| PERFORMANCE | #fffbeb | #fde68a | #92400e | #d97706 |
| STORAGE | #eef2ff | #c7d2fe | #3730a3 | #4f46e5 |
| DDL | #ecfdf5 | #a7f3d0 | #065f46 | #059669 |
| OTHER 及未知分类 | #f1f5f9 | #cbd5e1 | #334155 | #64748b |

## 4. 数据、控件和校验

1. 复用 GET /api/server-config（15 秒）。首次一次请求，先按业务 code 区分成功、40212、其他错误。局部类型准确表达 categories、扁平 items 的新增字段及可省略属性。controlConfig 已是对象，不二次 JSON.parse。禁止硬编码配置行、名称、说明、分类归属或选项展示内容。
2. 按 categoryId 精确匹配字典。空白和失效引用并入同一个 OTHER，缺字典行时按需补“其他配置”（90），不写回。保留有效新分类，隐藏空组。分类按 sortNo、categoryId 升序，组内按 sortNo 升序（空值最后）、idServerConfig 字符串升序。用主键区分重复和空 Key，禁止按 Key 去重。首次选第一个非空组。
3. 标题按 configName → configDesc → configKey → “未定义配置项”取首个非空白值，兼顾全角空格、NBSP 和混合空白。说明为空或已用作标题时不重复。保留 LF、CRLF 并折行，字面量反斜线 n 不转换。所有文案按纯文本渲染，禁止 v-html 或执行动态样式。Key 有值才显示信息图标，悬停或键盘聚焦可读全文。正常行不显示主键、原始编辑标记。
4. 仅 editable 为真且 Key 在前端白名单、控件类型兼容才可编辑。未知或不兼容降只读。两个 Topic 的 TEXT 只读，等宽胶囊可查看完整长值，空值“（空值）”。不得提供通用文本编辑后门。选项仅决定展示，保存值域独立校验。
5. snapshotBatchSize 用 INTEGER，保留原始字符串，十进制整数 100～500 含端点，步进 100，越界方向禁用，手输 150、399 有效。校验后按后端规范化，禁止输入或失焦时截断、舍入、吸附或自动填 500。非法原值可见可修。
6. raw-message-storage-strategy 与 tableRowDeleteStrategy 用 RADIO，业务值域分别为 NONE/PLAIN/COMPRESS 和 DELETE/DELETE_FLAG。auto-create-table、auto-expand-column-length 用 SWITCH，正常显示“已开启”“已关闭”，提交小写 true/false。非法布尔保留原值且呈未确定态，可明确修正为任一合法值。
7. 008 仅支持 realtime-batch-enabled-database-types，移除旧 realtime-insert-batch-enabled-database-types 的编辑资格。CHECKBOX 至少一种，用户取消最后一项时维持选中并就地提示“至少选择一种”。空值不代选、不提示默认 Doris。各 token 去首尾空格、转小写、去重，空 token 或未知类型非法。按 doris,oracle,mysql 固定相对顺序提交。
8. 两类选项严格依 options 数组顺序，显示 label、description、tag，按白名单映射 tagType，提交 value。保留推荐与慎用标签，无额外弹窗。使用原生分组控件或等效键盘交互，显示焦点，选中、变更和错误不能只靠颜色表达。

## 5. 跨组编辑、异常和提交

- 页面持有原始快照、按主键索引的输入、当前组和请求序号。只接受最新一次有效响应。切换不请求、不确认、不丢修改。合法值比较规范值，任一不合法按原文比较，等价集合不算修改。全局、分组、行、确认框和请求共享同一份状态。沿用长度及校验顺序。
- 正常底栏左侧“暂无未保存的修改”或“有 N 项配置未保存”，右侧仅“撤销修改”“保存全部”。无变化时均禁用。撤销恢复全组原值并重新校验。无恢复默认、查看变更明细链接、复制、搜索、分页、自动刷新和元数据维护入口。
- 定义正常但可编辑值非法时保留原文与修正入口，不默认关闭、不选首项、不丢非法 token。行内报错，导航标记，底部“共 N 项配置值无效，定位错误”。点击先切到按显示顺序首个错误组，待渲染后滚动并聚焦错误控件。全部合法前禁保存，不妨碍跨组修正。
- 仅有实际变更且全页可提交时打开现有 SaveConfirmDialog，列出所有变更的标题、Key 提示、原值和规范新值。取消保留编辑。确认时锁定，显示“保存中…”，防双击。POST /api/server-config/save（30 秒），根仅 items，最多 200 条，仅提交变化的 idServerConfig 与字符串 configValue。失败保留编辑，禁止自动重放。
- POST 成功立即清除已提交编辑、关闭确认框并锁住旧数据，重新 GET，成功后优先保留仍存在的当前组。网络重载失败明确已保存，禁止再次提交或编辑，重试仅 GET。按设计 §20.2 区分保存拒绝、重载失败与控件定义错误。
- HTTP 200 业务码 40212 时丢弃旧表单、编辑集和确认框，功能区仅显示“中心端配置加载失败”、“请检查 CDC_SERVER_CONFIG 表的 CONTROL_CONFIG 字段，修复后重新加载。”和 data.errors 全部 ID、名称、逐行原因，以及唯一操作“重新加载”。保留系统外壳，隐藏摘要、分类、正常项和底栏。无弹窗或错误气泡，不暴露原始 JSON、配置值、SQL 或堆栈。保存后发生时另显示“修改已保存，最新配置加载失败。”重试中禁重复点击，仍失败更新列表，修复后恢复。40210、40211、普通查询失败各自独立；正常空配置保留摘要和“暂无配置项”，无空组，禁用两按钮。

## 6. 验证和停止点

使用现有 Vitest、Vue Test Utils 和隔离模拟数据。模拟 HTTP 或 API 边界，关键交互挂载真实子组件，不能只测纯函数或用桩绕过输入、确认和重载。保留未变行为回归，旧断言仅按批准差异更新。至少覆盖以下内容。

| 对应 SC-RDAC | 验证重点 |
|---|---|
| 01～06、11 | 三类空态和查询失败、五类八项样例（四个非空组各两项，6 可编辑、2 只读）、乱序、同序、空序、重复键、孤立项、虚拟 OTHER、未知键与控件、Unicode 回退及纯文本 |
| 07～08、10、24 | 跨组编辑三项、切换请求次数、撤销、取消、重复确认、严格载荷、拒绝保留、成功后重载失败与恢复、过期响应不覆盖新数据 |
| 12～17 | 实际输入及失焦、100/150/399/500 与 99/501/10000/小数/指数/符号/空值、步进、八个选项的顺序与描述、整卡和键盘、最后一项限制、新旧 Key、等价集合、未知 token |
| 18～23 | 业务码分支、多项多因、无旧内容或弹窗、逐次重试、保存后 40212 不重复写、跨组非法原值与定位修正。模拟后端响应，无需在前端重建 JSON 定义校验 |

在 frontend 目录先执行覆盖本功能全部测试的定向命令，再执行 npm test 及 npm run build（含 vue-tsc --noEmit 与 Vite）。使用已装依赖，不安装、不跳测、不改测试配置。按 CLAUDE.md §17 处理失败。检查差异、未跟踪新增文件、敏感信息及构建产物。报告记录实际基准、文件、命令、退出码、通过/失败/跳过数、关键断言、未验证项与风险。真实宽窄屏、侧栏折叠、吸底遮挡和负责人视觉确认留第 5 步；DOM 测试不代表浏览器视觉验收。

24 项专项验收保持 NOT_RUN，历史 66 项结论不动。不得 git add、commit、push。按 CLAUDE.md §22 回传结果简述、完整文件清单、报告路径、风险及 AGENT_TASK_RESULT，完成后停在待复审状态，等待独立发布授权。
