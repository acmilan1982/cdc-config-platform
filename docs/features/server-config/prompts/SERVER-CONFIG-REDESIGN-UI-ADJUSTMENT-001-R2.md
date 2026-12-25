# SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2

2026-12-25 · 第 5 步 · P08 分类导航编辑状态布局修复

负责人在「快照与写入性能」取消勾选 oracle 时，左侧出现「1 项未保存」，将分类名末字「能」挤到下一行，下方分类跟着移动。仅在开发机现有 P01～P07 上修复这一问题，保持服务运行供目测。

## 版本与现场

1. 在 /agent/cdc-config-platform 核对 develop、HEAD、暂存区、工作区和服务。阅读 CLAUDE.md、docs/baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md、[界面设计](../UI.md)和[专项验收](../ACCEPTANCE.md)。允许 git fetch origin develop。核实 FETCH_HEAD 等于负责人指定的 R2 登记提交，唯一父提交为 1c8d5593c414f749929e26ccd0abd6c0c3763e40，本次仅改功能 README 和本提示词。用 git show 从登记提交查看[任务登记](../README.md)、[初版](./SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001.md)和[R1](./SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R1.md)，不重复执行历史任务。
2. 本地代码基准预计 a4abb9c635f67b0bd05985fe780f6a2e6a5c5963。确认从基准至登记提交的远端差异仅涉及功能 README 与三份视觉提示词。核对本地未提交的 ServerConfigPage.vue、ConfigValueEditor.vue、ServerConfigPage.spec.ts 和前两轮视觉报告。保留这些成果、本地 README、启动 R1 报告及运行日志。不读取或改动 .claude/settings.local.json。不合并、不清理、不覆盖既有改动。若前序成果缺失或目标文件有来源不明的改动，保留现场并报告。
3. 复用 5173 Vite 热更新和 8080 后端，允许已有 Kafka 消费按原配置运行。不重启或另开应用服务，不手工操作数据库、Kafka、ZooKeeper，不向真实接口提交保存。

## P08 实现

- 只增量修改 frontend/src/views/server-config/ 下 ServerConfigPage.vue 和 ServerConfigPage.spec.ts。宽屏将页内分类导航列从 240px 调为 280px，保持栏间距、分类配色、14px 分类名、最小行高 44px。保留容器窄屏布局，不改应用外壳 220px 主菜单。复核 960px、640px 容器断点两侧及右侧内容，防止横向溢出。
- 仅左侧 nav-dirty 改为蓝底白字数字徽标，单数字圆形，多位数可扩为圆角胶囊。显示真实组内未保存项数，零时不显示或播报。悬停显示「X 项未保存」，保留可访问名称。右端浅灰总数及其「共 X 项」语义不变，错误标记及其无效项数提示仍可与未保存数并存。保持分类按钮键盘操作、选中状态和焦点可见，不嵌套交互按钮。
- 给未保存数、错误图标和总数各留稳定位置。可用独立网格列，按组内总数最大位数为未保存数预留宽度。无标记时仍保留布局空间，不用可见的 0 占位。编辑不应改变名称可用宽度，错误出现也不得挤动总数。当前四个分类在常用视口完整单行，未来长名称可自然换行，前后行数稳定。禁止靠截断、缩字、隐藏错误或强制固定行高掩盖问题。
- 保留顶部摘要、右侧组标题、行内修改标记及底部提示，不改变计数规则、校验、保存、接口、依赖、公共样式或其他页面。保留 P01～P07，包括操作栏位置、只读框上限和卡片字号。

## 验证与交付

- 先复现，修复后在真实浏览器访问 http://192.168.174.70:5173/config/server。1920×920、1366×768、1024×768 分别在同一视口内比较初始、取消 oracle（至少保留一种）、重新勾选、再次编辑后撤销。若现场选择不同用隔离数据复现原组合。记录每行相对导航顶部的 Y、行高、名称行数和总数右边界，各状态最大位置及高度差不超过 1 CSS px。切换到其他分类后仍可识别原组未保存数。验证悬停、无障碍说明及按钮焦点。
- 仅用隔离模拟接口验证保存成功重载后徽标消失及布局恢复，不发送真实 POST。覆盖同组 1→2→0、跨组编辑、无效值和未保存同时出现、长分类名、9→10、多位总数及窄容器。检查无截断、重叠、横向溢出，长页末行可见。补充自动化行为断言，浏览器测量单独记录，不能用 DOM 测试冒充实测。
- 在 frontend 依次执行下列命令，记录统计和退出码。保持现有测试覆盖，不跳测。

~~~sh
npx vitest run src/views/server-config src/api/serverConfig.spec.ts
npm test
npm run build
~~~

执行 git diff --check，核对范围。仅新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2/REPORT.md，记录基准、登记 SHA、保留工作区原因、前后实测、测试、未验证项、服务状态和建议登记文字。保持本地 README 未动，留待发布时合并。返回结果简述、页面地址、文件清单及 AGENT_TASK_RESULT_BEGIN/END。等待负责人目测，不暂存、不提交、不推送。SC-RDAC-01～24 保持 NOT_RUN，历史 66 项不变。
