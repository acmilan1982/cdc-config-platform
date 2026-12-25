# SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001

2026-12-25 · 第 5 步 · 中心端配置视觉调整与开发机预览

## 目标和依据

负责人已确认按四张 Chrome 截图调整视觉表现。阅读根目录 CLAUDE.md、docs/baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md、[功能登记](../README.md)、[界面设计](../UI.md)、[专项验收](../ACCEPTANCE.md)、[应用外壳](../../app-shell/README.md)及实际组件。以下尺寸用于本轮预览，涉及 UI §21.1 示例尺寸的调整待负责人目测后再回写。保持分类、数据来源、权限、校验、交互及 API 契约。

## 保留现场

- 工作目录 /agent/cdc-config-platform，分支 develop，代码基准 a4abb9c635f67b0bd05985fe780f6a2e6a5c5963。先核对分支、HEAD、暂存区、工作区和现有服务。保留既有 .claude/settings.local.json，不读取其内容。保留上次启动任务的 README 修改、未跟踪的 R1 启动报告及运行日志。
- 允许 git fetch origin develop。核实 FETCH_HEAD 与负责人下发的 P03 修订提交相同，唯一父提交为原登记提交 4ea04210ad7baf2bd0f70b1861178d943c1d0f72，修订仅涉及本提示词。原登记提交应以上述代码基准为唯一父提交，仅变更本提示词和功能 README。通过 git show FETCH_HEAD:docs/features/server-config/README.md 查看登记。若本地仍在基准且 README 有未提交修改，直接在同一份前端代码上预览，不合并、不清理、不覆盖 README。本地在原登记或 P03 修订提交也可直接执行。若已按原提示完成本地预览且能确认改动来源，保留现场，仅补齐 P03 并按下文复验、更新原报告。出现其他代码差异或目标文件有未知改动时先报告冲突。
- 复用 5173 Vite 热更新和 8080 后端，保持正常运行，允许已有 Kafka 消费按原配置继续。无需重启、重复启动或手工操作数据库、Kafka、ZooKeeper。不得发起真实保存。

## 实施范围

仅在 frontend/src/views/server-config/ 下调整 ServerConfigPage.vue、ConfigValueEditor.vue，按需更新 ServerConfigPage.spec.ts。新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001/REPORT.md。登记已在远端完成，本轮不写本地 README，在报告中给出待合并的任务状态。保持公共布局、后端、依赖和构建配置不变。

1. **P01 操作栏位置稳定。** 截图中按钮中心随分类在约 480～622 px 间移动。短页操作栏贴齐内容白卡底部内边距，四组切换保持同一位置。核对 MainLayout 和实际 DOM，避免两层 min-height:100% 依赖不确定父高。可用仅命中当前页的 :global(.content-card:has(> .server-config-page)) 建立纵向 flex，根节点 flex:1 0 auto、min-height:0，操作栏 margin-top:auto、sticky、bottom:0、不透明底色。验证缓存切页无样式外溢。沿用 .content-area 单滚动区，长页末项、校验提示及焦点能滚到栏上方。不得写死视口扣减高度、固定侧栏偏移或新增滚动层。仅保留撤销修改和保存全部，40212 仍只显示错误。
2. **P02 缩短标题与控件距离。** 宽内容区普通行采用 minmax(0,58fr) minmax(0,42fr)，间距约 24px。TEXT、INTEGER、SWITCH 从第二列同一起点左对齐，清除开关右推间距。只读值用浅灰弱边框、13px 等宽字，长值可读。数字步进器约 180px，减号、居中 14px 输入和加号连成一体。保留原步长与边界。单选、多选仍在说明下通栏排布。按容器可用宽度收窄和堆叠，避免横向溢出。
3. **P03 提升文字层次。** 页面标题保持 18px / 600，分类表头 17px / 600。配置项标题 .row-title 使用 16px、字重 600、颜色 #0f172a、行高 1.5，描述 .row-desc 保持 14px / 400，标题与描述间距由 6px 增至 8px。不增加装饰线或底色。选项英文等宽 13px、字重 600，描述 13px，标签 11～12px，卡片内边距 12～14px。保留推荐、慎用、只读、修改、错误及键盘焦点状态。
4. **P04 摘要分组。** 中心端 ID、共 8 项、可编辑 6 项、只读 2 项为当前示例。使用接口动态值，13px、数字加粗，组间细竖线，窄屏自然换行，无孤立分隔符。
5. **P05 分类导航。** 宽屏约 240px，栏目标题 13px，分类名 14px，行高至少 44px，数量用浅灰圆角徽标。保留分类色与选中态，不加额外左竖条，保留右侧表头色条。空组仍隐藏，修改数与总数可区分。

## 验证和交付

在 frontend 依次运行以下命令，记录结果和退出码。仅按实际变化更新布局断言，保留行为覆盖，不跳测。

~~~sh
npx vitest run src/views/server-config src/api/serverConfig.spec.ts
npm test
npm run build
~~~

检查 git diff --check 和变更范围。回归非法原值、跨分类编辑、按字符串 ID 缓存、200 项上限、撤销、保存明细取消与 40212。真实浏览器可用时访问 http://192.168.174.70:5173/config/server，在 1920×920 记录四组保存按钮中心 Y（最大差不超过 1 CSS px）和普通控件起点。检查 1366×768、窄容器、侧栏宽度变化（如支持）、长内容末行及切离页面。只用隔离数据测试异常或长内容。实际环境不可测时如实列待测项，DOM 测试和 HTTP 200 不能代替目测。

报告记录代码基准、登记 SHA、未合并原因、改动、测试、真实浏览器覆盖、服务状态、待确认事项与建议登记文字。返回页面地址、结果简述、文件清单及 AGENT_TASK_RESULT_BEGIN/END。保留服务和工作副本供负责人刷新查看，不暂存、提交或推送。SC-RDAC-01～24 保持 NOT_RUN，历史 66 项结论不变，不进入下一步。
