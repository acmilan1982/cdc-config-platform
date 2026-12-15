# LARGE-SCREEN-B-UI-001-R5 实施、隔离验证与正式发布报告

## 0. 当前状态

- 任务编号：`LARGE-SCREEN-B-UI-001-R5`（实施、隔离验证）；`LARGE-SCREEN-B-UI-001-R5-PUBLISH`（正式发布、运行环境切换及消费续跑验证）。
- R5 实现：**完成**；定向测试、构建及隔离只读验证通过；6 个正式代码/测试文件已按 PUBLISH 授权合入主工作区并提交推送（`73be6ccb24a083b1f0d896b32ffeafc38707120c`，父提交 `25612dd123a987da4602363ca0880affa0a449df`，`origin/develop` 与 `git ls-remote` 一致）。
- 运行环境切换：已按授权优雅停止旧正式与隔离服务（8080/8081/5173/5174 均无监听、无残留消费者），主仓库最终后端构建成功后以最新正式发布重新启动 8080 后端与 5173 前端；启动前只读核对 `beginningOffset=3267597 <= NEXT_OFFSET=65142029 <= endOffset=65142029`。启动后 Kafka SASL 认证、分区访问、位点恢复及 `WAITING_END` 状态已验证，三个采样周期位点与五表统计无异常变化，详见 §8.5～§8.8。
- A45～A47 实际验收结果：自动化测试与浏览器隔离验证均为 **PASS**，详见 §5；完整原始证据保留在仓库外备份。
- 相关回归测试结果：前端 88 项定向测试、后端 40 项定向测试、Kafka 认证/消费/Spring 装配 111 项回归测试全部通过，前后端构建成功，主仓库最终后端打包成功，详见 §4 与 §8.3、§8.6。
- 2026-12-15 项目负责人完成 R5 真实非零数据页面人工目测，确认页面效果符合预期，**人工视觉验收通过，当前 B 版 UI 设计冻结**。该项为负责人人工验收结论（在 PUBLISH 任务提示词中确认），与自动化测试分开记录；未将未实际执行的人工操作写成已执行。
- SASL-003：写入审批已获批准并完成真实消费恢复；**SASL-003 实时增量验证仍待执行**（待负责人手动启动 sync-server 后核对真实新增消息续跑）。
- **整体功能正式验收尚未收口**；历史 A03「提交失败/结果未知」子项仍为 **BLOCKED**。
- 本轮 PUBLISH 允许的文档提交范围为 README、本报告及 evidence 下精选证据；未修改 `ACCEPTANCE.md` 等未授权文件，实际验收结果记录于本报告。

## 1. 任务与执行边界

- 任务编号：`LARGE-SCREEN-B-UI-001-R5`
- 提示词：[LARGE-SCREEN-B-UI-001-R5](../../prompts/LARGE-SCREEN-B-UI-001-R5.md)（提交 `25612dd123a987da4602363ca0880affa0a449df`）
- 分支：`develop`；任务开始前现场 HEAD 为 `9558779bc0e97bec35aebe5f621860718cdb97c7`，按提示词同步文档后执行基线为 `25612dd123a987da4602363ca0880affa0a449df`
- 结论状态：R5 实现、定向测试、构建及隔离只读验证完成；A45～A47 自动化/浏览器验证 PASS；2026-12-15 负责人人工视觉验收通过，B 版 UI 设计冻结；正式发布与运行切换记录见 §8。不判定 SASL-003 实时增量验证、历史 A03 或整体功能正式验收通过。
- R5 实施阶段未执行 Git 暂存、提交、推送；主仓库当时仅新增本报告目录并更新 README 的 R5 行；正式合入、提交与推送在 PUBLISH 阶段按授权执行，见 §8。
- 数据库只执行 `SELECT` 只读核对；未做任何数据库写入、Kafka 消息操作、位点修改、配置修改、ZooKeeper 写入，未运行 sync-server 或 40/41/43。
- R5 隔离验证期间保留 8080 真实消费者（PID 12545）与 5173 预览（PID 12716）原进程及 SASL-003 全部未提交报告、审批材料、快照、日志与证据；正式切换记录见 §8。

## 2. 隔离源码副本、补丁与合入方式

- 隔离源码副本：`/agent/cdc-config-platform-r5-isolated`（R5 实施与隔离预览来源，保留未删除）。
- 6 个 R5 源码/测试文件的完整 unified diff 原始补丁保存在仓库外备份 `LARGE-SCREEN-B-UI-001-R5-PUBLISH-20261215-152401/r5-patch/LARGE-SCREEN-B-UI-001-R5.patch`（以及 `r5-report/evidence/` 中完整历史副本），已在主仓库执行 `git apply --check` 验证可干净应用；按 PUBLISH 要求**该补丁副本不纳入正式提交**。
- 预览专用配置 `vite.config.r5-preview.ts`（5174 端口、`/api` 代理到 127.0.0.1:8081）仅用于隔离副本，**不包含在 R5 正式合入及提交范围**；原始副本保留在仓库外备份。
- 正式合入方式：PUBLISH 阶段按授权逐个复制 6 个正式文件到主仓库（未整体复制隔离仓库），并确认与隔离副本逐一 `cmp` 一致；测试与构建结果见 §8.3。

修改文件清单（R5 实施阶段在隔离副本修改，PUBLISH 阶段合入主仓库）：

1. `frontend/src/views/large-screen/LargeScreenLeft.vue` — R37 成功率字号 30px→27px；R38 滚动时序状态机（首次/回顶停留 3000ms、28px/s、触底停留 1500ms、悬停冻结续接、刷新保留有效位置与剩余计时、无第二套循环）。
2. `frontend/src/views/large-screen/LargeScreenLeft.spec.ts` — 更新既有触底时序测试并新增 R37/R38 可控时间测试（含暂停/恢复/刷新/位置失效归零/重复测量/卸载释放）。
3. `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapper.java` — `selectTargetDataSources` 投影改为 `DATA_SOURCE_ID, DATA_SOURCE_ORG`，保留 `LOWER(DATA_SOURCE_CATEGORY) = 'target'`。
4. `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/LargeScreenServiceImpl.java` — `buildTodayTargetItems` 名称取非空白 `DATA_SOURCE_ORG`，否则回退实际 ID；key/统计/排序/排名/零值补全不变；未改 `resolveDataSourceName` 与累计排行。
5. `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapperSqlCheckTest.java` — 新增 `targetDataSourceListProjectsOrgWithoutActiveFilter` SQL 投影断言。
6. `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/service/LargeScreenServiceTest.java` — 新增 ORG 与 NAME 不同、ORG 缺失/空/纯空白回退 ID、同 ORG 不同 ID 稳定顺序与统计、累计排行仍用 NAME 等测试；更新目标库夹具为 `DATA_SOURCE_ORG`。

调用方核对：`selectTargetDataSources` 业务调用方仅 `LargeScreenServiceImpl.assemble`；测试直接调用方为 `LargeScreenServiceTest` 与 `OracleReadOnlySnapshotIntegrationTest`，投影兼容，未发现其他调用方。

## 3. 隔离服务、预览地址与保护措施

| 项目 | 值 |
| --- | --- |
| 隔离源码 | `/agent/cdc-config-platform-r5-isolated` |
| 后端监听与 PID | `*:8081`，java PID `18452`（父包装 PID `18449`） |
| 后端启动命令 | 于隔离副本 `backend` 目录：`java -jar target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar --server.address=0.0.0.0 --server.port=8081` |
| 后端日志 | `/agent/cdc-config-platform-r5-isolated/logs/backend-r5.log`（PID 文件未生成，实际 PID 以 `ss/ps` 为准） |
| 前端监听与 PID | `0.0.0.0:5174`，vite/node PID `18496`（包装 PID `18494`） |
| 前端启动命令 | 于隔离副本 `frontend` 目录：`node ./node_modules/.bin/vite --config vite.config.r5-preview.ts`（配置禁缓存代理到 `127.0.0.1:8081`） |
| 前端日志 | `/agent/cdc-config-platform-r5-isolated/logs/frontend-r5.log`；`logs/frontend-r5.pid` 记录包装 PID `18494`，实际监听进程 `18496` |
| 预览地址（给负责人） | **http://192.168.174.70:5174/large-screen**（历史隔离预览地址；PUBLISH 切换后停止，见 §8） |
| 本机核验 | `http://127.0.0.1:5174/large-screen` 200；`http://192.168.174.70:5174/large-screen` 200；`http://192.168.174.70:5174/api/large-screen/dashboard` 200（本机发起，不证明用户侧网络可达） |
| 代理目标核验 | 经 5174 代理取得响应与 8081 直连响应内容一致（除 `timestamp` 字段毫秒级差异外其余字段语义一致），与 8080 旧接口响应不同（旧接口今日目标库名称为 `DATA_SOURCE_NAME`），未误连旧 API |
| Kafka 消费暂停 | 后端启动日志第 62 行：`未配置 cdc.kafka.bootstrap-servers，暂停大屏 Kafka 消费，不连接任何默认 broker`；进程环境无 `CDC_KAFKA*`/`SPRING*` 覆盖；未加载外置 Kafka 认证文件；未产生第二个消费者 |
| 原服务保护 | 8080 java PID `12545`（原真实消费者）、5173 vite PID `12716` 保持运行未重启；原 5173 仅被只读打开取“改前”字号对照 |
| 停止隔离预览命令（历史记录） | `kill 18496 18452 18494 18449 2>/dev/null \|\| true`（PUBLISH 阶段已按端口/进程归属核实后优雅停止，见 §8） |

服务状态证据见 [service-state.txt](evidence/services/service-state.txt)。防火墙已放行 5174，无需修改系统配置。

## 4. 自动化测试与构建（R5 隔离实施阶段）

均在隔离副本对应目录执行（环境：JDK 8、Maven 3.8.8、Node.js、Vite 5.4.21、Vitest 1.6.1）。PUBLISH 合入主仓库后的复验结果见 §8.3。

| 项目 | 命令 | 结果 | 证据 |
| --- | --- | --- | --- |
| 前端定向测试 | `npx vitest run src/views/large-screen` | 6 文件、**88 tests passed**（LargeScreenLeft 25，format 27，Page 14，Right 14，peakLabel 5，Center 3） | [tests/frontend-vitest.txt](evidence/tests/frontend-vitest.txt) |
| 前端构建 | `npm run build` | `vue-tsc --noEmit && vite build` 成功（13.67s，仅既有 chunk 体积提示） | [tests/frontend-build.txt](evidence/tests/frontend-build.txt) |
| 后端定向测试 | `mvn -Dtest=LargeScreenMapperSqlCheckTest,LargeScreenServiceTest test` | **40 tests passed**（SqlCheck 9，ServiceTest 31） | [tests/backend-test.txt](evidence/tests/backend-test.txt) |
| 后端打包 | `mvn -DskipTests package` | BUILD SUCCESS，生成隔离后端 jar | [tests/backend-package.txt](evidence/tests/backend-package.txt) |

新增测试覆盖确认：

- 后端：`todayTargetNameUsesOrgInsteadOfName`、`todayTargetNameFallsBackToIdWhenOrgMissingOrBlank`（null/空串/纯空白且保留 NAME 时仍回退 ID）、`todayTargetSameOrgDifferentIdsStaySeparateWithStableOrderAndStats`（同 ORG 不同 ID 各自统计/排序/零值库）、`cumulativeTopNameStillUsesDataSourceNameNotOrg`；SQL 测试覆盖 ORG 字段投影、保留 `LOWER(...)='target'`、不选 NAME/不加 FG_ACTIVE/DISTINCT。
- 前端：R37 源码字号 27px/700 与居中/零值渲染；R38 5 家及等高静止、首次 3000ms→28px/s、触底 1500ms→回顶再停 3000ms、顶部/触底/上滚悬停冻结与剩余时长续接、刷新保留有效位置和剩余计时、位置失效归零重新停留 3 秒、重复测量不产生第二循环、卸载释放观察器与 rAF；既有触底测试按新时序更新并保留覆盖。

## 5. 验收执行记录（A45～A47 与复核项）

### 5.1 视口与模拟数据说明

- 1K/2K 均为**模拟普通最大化浏览器内容区**：Playwright headless viewport `1920×947`、`2560×1307`（非 Windows 实际浏览器外框尺寸；真实内容区请负责人在 Windows 复核）。
- 真实数据来自开发库只读快照：今日成功 `14,816,787`、错误 `0`、成功率 `100.00%`、接入源库 `241` 家、目标库 `16` 个、数据时间 `2026-12-15 14:06:42`。
- 5 家、50 家、12 家、部分成功、全零、精确整数及目标库空白 ORG/同 ORG 等边界样例均通过浏览器 `route` 隔离拦截响应构造，**仅用于页面验证，未写入数据库，均明确标注为模拟**；脚本见 [evidence/scripts/](evidence/scripts/)。

### 5.2 A45（R37 成功率字号与既有显示复核）— 自动化/浏览器 PASS；负责人视觉验收 2026-12-15 通过

| 场景 | 视口 | 实测 | 证据 |
| --- | --- | --- | --- |
| 改前（保留的 5173）真实 100.00% | 1K/2K | `.lsl-center-pct` 字号 **30px**、字重 700、居中在图表容器内 | `screenshots/before-1k.png` |
| 改后（5174）真实 100.00% | 1K/2K | 文本 `100.00%`，字号 **27px**、字重 700、颜色 `rgb(0,230,118)`，中心 x 与容器一致（1K 252/252，2K 332/332），完整位于容器内无遮挡 | `screenshots/real-1k.png`、`screenshots/real-2k.png` |
| 模拟部分成功（成功 2/错误 1/出错机构 1） | 1K/2K | `66.67%`、27px、居中；KPI `成功量2`、`错误量1`、`出错机构数1` | `screenshots/sim-partial-1k.png`、[a45-results.json](evidence/a45-results.json) |
| 模拟精确整数（成功 12,345/错误 1） | 1K/2K | `99.99%`、27px；KPI 显示 `成功量12,345`、`错误量1`、`出错机构数1`（整数计数不变） | [a45-results.json](evidence/a45-results.json)（完整截图见仓库外备份） |
| 模拟全零 | 1K/2K | 无百分比元素，显示 `暂无今日数据`；KPI `成功量0`、`错误量0`、`出错机构数0`，无错误点 | `screenshots/sim-zero-1k.png`、[a45-results.json](evidence/a45-results.json) |

原始结果：[a45-results.json](evidence/a45-results.json)。2026-12-15 负责人已对真实非零页面完成人工目测并确认 R5 页面效果符合预期（人工视觉验收通过），该结论与上述自动化/隔离浏览器证据分开记录。

### 5.3 A46（R38 机构滚动时序、悬停、刷新与资源）— 自动化/浏览器 PASS；负责人视觉验收 2026-12-15 通过

| 检查项 | 数据性质 | 实测 | 结果 |
| --- | --- | --- | --- |
| 5 家可容纳静止 | 模拟 5 家 | 1K：viewport 385、track 194、5 行、`data-scrolling=false`，0ms 与 3500ms 位移均为 0、transform 不变；2K 同样静止 | PASS |
| 等高静止 | 单元测试 | scrollHeight=clientHeight=200 时 `scrolling=false`、无 rAF 回调 | PASS |
| 50 家完整一轮（1K） | 模拟 50 家 | 50 行、viewport 385、track 1994、最大滚动 1609；首次位移相对首次出现 `data-scrolling=true` 测 3046.1ms（锚点复测，见 [a46-anchor.json](evidence/a46-anchor.json)）；单轮记录中首次属性观测到首位移 2846.7ms（初始渲染/属性刷新存在约 0.15s 观测差）；上滚速度线性回归 **27.972 px/s**（60.66px/2.167s）；触底停留 **1515.8ms**；触底后回顶；回顶停留 **3033.2ms** 后开始下一轮 | PASS |
| 12 家触底停留悬停（1K） | 模拟 12 家 | 触底 y=89；悬停冻结 2553.5ms 内位移变化 0，超过 1500ms 仍保持底部；移出后返回顶部；活动停留合计约 1516ms（45.2ms+1471.1ms） | PASS |
| 顶部停留悬停（50 家） | 模拟 50 家 | y=0 悬停 2600ms 位移保持 0，`data-paused=true`；移出后按剩余计时继续，未重新计时；活动顶部停留合计约 2840ms+观测差（单测精确为 3000ms） | PASS |
| 上滚中悬停（50 家） | 模拟 50 家 | 上滚到位移 40.60px 时悬停 1207ms，位移变化 <0.05px；移出后无跳变（离开样本 41.06px），恢复后约 0.64s 内继续前进 16.79px（≈28px/s） | PASS |
| 刷新保留有效位置与剩余计时 | 单元测试+浏览器旁证 | 单元测试覆盖顶部停留刷新与上滚刷新均不跳回/不重置；50 家真实浏览器单轮约 60s 间页面 60 秒轮询刷新后继续到触底，未跳回（触底时刻 61.03s 与 3.60s+1609/28≈61.06s 吻合） | PASS |
| 位置超出新最大高度 | 单元测试 | 高度收缩导致 offset>max 时归零并重新顶部停留 3000ms 后开始上滚 | PASS |
| 同量 ID 升序、零值、错误点、空清单重填、缩放、卸载与无第二循环 | 单元测试+模拟页面 | 单测覆盖；模拟 5 家页面错误点 1、零值显示 `0.00`；模拟 50 家含错误点与零值行；重复测量/ResizeObserver/窗口 resize 始终单套 rAF，卸载释放观察器与动画 | PASS |

原始计时与代表截图证据：[a46-results.json](evidence/a46-results.json)、[a46-anchor.json](evidence/a46-anchor.json)；代表截图 `screenshots/sim-50-mid.png`、`screenshots/sim-12-hover-bottom.png`（其余模拟过程截图与完整原始集合保留在仓库外备份）。

### 5.4 A47（R39 今日目标库名称 ORG 映射与不变项）— 自动化/浏览器 PASS；负责人视觉验收 2026-12-15 通过

只读数据库核对（`CDC_DATA_SOURCE`，`lower(DATA_SOURCE_CATEGORY)='target'`，16 行）：见 [db-target-sources.txt](evidence/db-target-sources.txt) 与 [target-source-query.sql](evidence/target-source-query.sql)。当前开发库无目标库空白 ORG（`blank_org_target=0`），16 个目标库 ORG 与 NAME 全部不同；含大小写类别 `TARGET` 行 ID `66`、`CCFG005-DS-CAT`、`s-dssr1-0906-4`；停用 `FG_ACTIVE='0'` 9 行；今日零同步 15 行；同名不同 ID 实测分组：`doirs库` 5 个 ID、`杭州市第一人民医院` 2 个 ID、`mysql库` 2 个 ID。

接口对照（旧 8080 快照 [api-8080.json](evidence/api-8080.json) vs 新 8081 快照 [api-8081.json](evidence/api-8081.json)）：

- 16 行目标库顺序、key、rank、成功量/错误量/同步量逐 ID 完全一致；`coverageStats.targetDbCount=16` 且规模统计一致；`top.targetDatabases` 累计排行名称不变（仍为 `mysql-192.168.1.11` / `oracle-业务库33`）；`dataFlows` 不变；除今日目标库名称与时间戳外其余响应负载一致。
- 新接口 16 行名称全部等于非空白 `DATA_SOURCE_ORG`（否则 ID）：例如 `company-target-doris-v4` `mysql-192.168.1.11`→`doirs库`；`112-target-19c` `oracle-业务库33`→`目标库-oracle`；`66` `77`→`22`；`CCFG005-DS-CAT`→`CCFG005 Target Category Org`；`s-dssr1-0906-4`→`SNAPSHOT-TEST-目标侧某中心源库-DONOTUSE`。
- 真实页面 DOM（1K 显示 5 个完整行，2K 显示 9 个完整行）：行顺序、ID、名称与 API 前缀一致；名称与 `title` 均为 ORG；表内无内部滚动（`scrollHeight == clientHeight`，overflow hidden）；零同步行三列均为 `0.00`；中栏目标库数量 `16`。1K 可见：`doirs库`（1,481.68/0.00/1,481.68）、`doirs库`、`目标库-oracle`、`杭州市第一人民医院`、`22`。2K 追加 `CCFG005 Target Category Org`、`X02 Category Target Org`、`台州医院东院区`、`mysql库`。
- 模拟隔离响应（5 行）：同 ORG `同名机构` 的 `SIM-B`/`SIM-C`/`SIM-D` 三个不同 ID 分行显示、同量按 ID 升序；`SIM-D` 错误列带 `lsc-td-error`；`SIM-LONG` 超长名称 CSS 省略且 `title` 保留完整名称；空白 ORG 的 `SIM-A` 回退显示 ID 且三列为 `0.00`，`targetDbCount=5`。1K/2K 均验证，明确为模拟数据。
- 逐 ID 映射与完整结果见 [a47-results.json](evidence/a47-results.json)；代表截图 `screenshots/real-target-table-1k.png`、`screenshots/real-target-table-2k.png`、`screenshots/sim-target-table-1k.png`。

### 5.5 受影响行为复核（A08、A09、A14、A21、A24）

原始结果：[recheck-results.json](evidence/recheck-results.json)（完整浏览器截图与原始 JSON 集合保留在仓库外备份）。

- **A08（源库清单）**：真实数据 241 家（远超 40 家样例），API 按总量降序排序违规 0，其中零同步 240 家；1K/2K 全部 241 行渲染，`data-scrolling=true`；悬停首行弹出完整三项数值 `同步量：14,816,787 条 / 成功量：14,816,787 条 / 错误量：0 条`，与 API 完全一致且 `data-paused=true`；移出后暂停解除、提示消失。真实数据今日无错误记录（错误点 0），错误点由模拟 5 家/50 家样例及单测覆盖。5 家静止与 50 家完整循环见 A46。
- **A09（目标库数量与零值）**：真实数据 16 个目标库（含大小写类别、停用与未订阅语义行），今日 15 个零同步；接口与页面目标库数量 16，1K/2K 表格渲染 5/9 完整行，零同步行三值为 `0.00`。原验收 5 库夹具未在开发库造数，改用模拟 5 行样例（含零值、错误、空白 ORG）验证，单测覆盖接口级同场景。
- **A14（综合展示）**：源库少量静止（模拟 5 家）、50 家溢出自动循环且全量可达、零值/错误点/悬停暂停/刷新保留均验证；目标库普通最大化 1K 5 行、2K 9 行完整可见，表内无滚动且按接口顺序，保留可见零值，中栏仍显示接入目标库总数 16。
- **A21（列宽、横条与滚动续用）**：1K 名称列 144px、横条轨道 114px；2K 名称列 190px（180–200 区间）、横条轨道 222px（≥180）；模拟 8M/3M/1M 对应条宽 100%/37.5%/12.5%（114/42.75/14.25px，比例 8:3:1 线性）；悬停提示完整，错误点、零值、滚动暂停真实/模拟验证，刷新续用由单测覆盖；目标库整行展示与总数取自接入总数不变。
- **A24（单位与精确悬停）**：1K/2K 标题单位位置：接入机构监控右上、今日目标库同步量右上、近 7 天左上、今日分时左上；两核心指标单位紧随数值：`1,481.68万条`（title `14,816,787 条`）、`6,514.20万条`（title `65,142,029 条`）；目标库表格单元格 title 为精确整数条数（如 `4,000,000 条`）；格式边界值由 `format.spec.ts` 27 项单测通过，本轮未改动格式逻辑。

## 6. 验收结论、未验证项与边界

1. **负责人目测**：2026-12-15 项目负责人已完成 R5 真实非零数据页面人工目测，确认页面效果符合预期、人工视觉验收通过，**当前 B 版 UI 设计冻结**。该人工验收结论与自动化验证分开记录。
2. 1K/2K 内容区为 Playwright headless 模拟视口 `1920×947`/`2560×1307`，非 Windows 实际最大化浏览器内容区；真实外框尺寸由负责人目测确认。
3. 隔离预览地址 `http://192.168.174.70:5174/large-screen` 的用户侧网络可达性仅在服务器本机请求验证 200，未从负责人终端验证；防火墙已放行 5174。
4. 部分成功、全零、精确整数、5 家/50 家/12 家及目标库空白 ORG/同 ORG 不同 ID 均为隔离模拟样例，未造数入库；当前开发库真实数据中目标库无空白 ORG（0 行），该分支由单元测试与模拟页面覆盖。
5. 刷新场景中“剩余计时续接”由可控时间单元测试验证；浏览器 50 家单轮仅旁证滚动中 60 秒轮询刷新不跳回，未做暂停与刷新组合的浏览器级精确计时。
6. 等高边界（scrollHeight==clientHeight）为单元测试覆盖，未单独构造浏览器等高页面。
7. 未执行全量回归 `mvn clean test`、`npm test` 全项目或全站人工回归；本轮仅按任务要求执行定向测试与构建。
8. **SASL-003 实时增量验证仍待执行**：P=end 正常等待状态不得记录为已完成新增消息 Fetch 验证；待负责人手动启动 sync-server 后按实际消费增量对账。
9. **整体功能正式验收尚未收口**；历史 A03「提交失败/结果未知」子项仍为 `BLOCKED`。
10. 按 PUBLISH 允许范围未更新 `docs/features/large-screen/ACCEPTANCE.md` 等未授权基线文件，实际验收记录以本报告及功能 README 为准。

## 7. 证据索引

- 精选证据目录：`evidence/`（入库范围）；完整原始 R5 报告与全部证据（含全部原始截图、脚本、补丁及隔离预览配置副本）保存在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-B-UI-001-R5-PUBLISH-20261215-152401/` 的 `r5-report/`、`r5-full-evidence/` 与 `r5-patch/`，不纳入正式提交。
- 机读结果：[a45-results.json](evidence/a45-results.json)、[a46-results.json](evidence/a46-results.json)、[a46-anchor.json](evidence/a46-anchor.json)、[a47-results.json](evidence/a47-results.json)、[recheck-results.json](evidence/recheck-results.json)、[api-8080.json](evidence/api-8080.json)、[api-8081.json](evidence/api-8081.json)
- 数据库只读核对：[target-source-query.sql](evidence/target-source-query.sql)、[db-target-sources.txt](evidence/db-target-sources.txt)
- 测试与构建日志：R5 隔离阶段 [tests/](evidence/tests/)；PUBLISH 预切换阶段 [publish/](evidence/publish/)
- 服务状态：隔离预览阶段 [services/service-state.txt](evidence/services/service-state.txt)，PUBLISH 切换前快照 [publish/service-state-pre-switch.txt](evidence/publish/service-state-pre-switch.txt)
- 切换前消费现场：[kafka-pre-switch.txt](evidence/publish/kafka-pre-switch.txt)、[oracle-pre-switch.txt](evidence/publish/oracle-pre-switch.txt)
- 切换停机与重启后证据：停机后最终位点 [kafka-post-stop.txt](evidence/publish/kafka-post-stop.txt)、[oracle-post-stop.txt](evidence/publish/oracle-post-stop.txt)；启动前只读核对 [kafka-pre-start.txt](evidence/publish/kafka-pre-start.txt)、[oracle-pre-start.txt](evidence/publish/oracle-pre-start.txt)；启动后三个采样周期 [kafka-post-S1.txt](evidence/publish/kafka-post-S1.txt)/[oracle-post-S1.txt](evidence/publish/oracle-post-S1.txt)、[kafka-post-S2.txt](evidence/publish/kafka-post-S2.txt)/[oracle-post-S2.txt](evidence/publish/oracle-post-S2.txt)、[kafka-post-S3.txt](evidence/publish/kafka-post-S3.txt)/[oracle-post-S3.txt](evidence/publish/oracle-post-S3.txt)；服务状态 [service-state-post-switch.txt](evidence/publish/service-state-post-switch.txt)；正式 API [api-8080-post-start.json](evidence/publish/api-8080-post-start.json) 与 5173 代理对比 [api-5173-proxy-compare.txt](evidence/publish/api-5173-proxy-compare.txt)；页面浏览器复核 [formal-browser-check.json](evidence/publish/formal-browser-check.json)；主仓库最终打包 [backend-package-final.txt](evidence/publish/backend-package-final.txt)；最新正式页面截图 [screenshots/formal-post-start-1k.png](evidence/screenshots/formal-post-start-1k.png)
- 验证脚本：[scripts/](evidence/scripts/)
- 代表截图：`screenshots/`（`before-1k.png`、`real-1k.png`、`real-2k.png`、`sim-partial-1k.png`、`sim-zero-1k.png`、`sim-50-mid.png`、`sim-12-hover-bottom.png`、`real-target-table-1k.png`、`real-target-table-2k.png`、`sim-target-table-1k.png`、`formal-post-start-1k.png`）

## 8. LARGE-SCREEN-B-UI-001-R5-PUBLISH 正式发布与运行环境切换

### 8.1 负责人授权与现场保护

- 2026-12-15 项目负责人确认 R5 真实非零数据页面人工目测通过、人工视觉验收通过、当前 B 版 UI 设计冻结，并授权执行 `LARGE-SCREEN-B-UI-001-R5-PUBLISH`（正式代码合入、文档更新、测试构建、Git 发布、服务切换及 SASL-003 授权范围内消费续跑）。
- 仓库外备份目录：`/root/cdc-handoff/LARGE-SCREEN-B-UI-001-R5-PUBLISH-20261215-152401/`，包含 6 个 R5 正式代码/测试文件（隔离副本来源及主仓库合入前副本）、R5 原始补丁、R5 完整报告及全部证据（含完整原始证据集）、SASL-003 尚未提交的报告/审批材料/证据、Git 现场与文件清单、服务运行信息、切换前 Kafka 位点与 Oracle 五表摘要、`SHA256SUMS`（143 个文件，`sha256sum -c` 全部 OK）及恢复说明 `README.md`。明确未纳入外置认证配置及真实凭据；既有 SASL-003 原始快照与日志、历史备份均保留未删除。

### 8.2 代码复审与合入

- 对隔离副本中 6 个正式文件逐文件复审差异，确认全部 11 项要点：成功率字号 27px；机构列表首次及回顶停留 3000ms；底部停留 1500ms；连续滚动 28px/s；悬停、恢复、刷新、尺寸变化及卸载行为正确；今日目标库名称优先 `DATA_SOURCE_ORG`；ORG 缺失或纯空白回退 `DATA_SOURCE_ID`；同名不同 ID 分别保留且统计按 ID 关联；目标库数量、排序、零值及完整行展示规则不变；累计排行及其他模块名称解析规则不变；Kafka 认证、消费事务、统计口径及位点逻辑未改动。
- 仅合入以下 6 个正式文件到主仓库：`LargeScreenLeft.vue`、`LargeScreenLeft.spec.ts`、`LargeScreenMapper.java`、`LargeScreenServiceImpl.java`、`LargeScreenMapperSqlCheckTest.java`、`LargeScreenServiceTest.java`；主仓库 `git diff --stat` 为 6 files changed, 439 insertions(+), 50 deletions(-)，`git diff --check` 无输出，逐文件与隔离副本 `cmp` 一致。
- 未整体复制隔离仓库；未纳入 `vite.config.r5-preview.ts`、隔离端口/临时配置、`R5.patch` 补丁副本、`.claude/settings.local.json`、SASL-003 报告及证据、外置认证配置、原始运行日志、`target`、`dist`、`node_modules` 及其他任务文件。
- Kafka 认证、五表统计口径、事务及位点逻辑未改动；切换前只读核对确认 `CDC_STATS_KAFKA_OFFSET` 唯一行 `NEXT_OFFSET=65,142,029`（UPDATE `2026-12-15 14:06:42`），Kafka Topic `cdc.sync.server.logs.v1` Partition `0` `beginningOffset=3,267,597`、`endOffset=65,142,029`，lag=0；切换前仅 8080 为正式 Kafka 消费实例。

### 8.3 正式合入后的测试与构建（切换前）

| 项目 | 命令 | 结果 | 证据 |
| --- | --- | --- | --- |
| 前端定向测试 | `cd /agent/cdc-config-platform/frontend && npx vitest run src/views/large-screen` | 6 文件、**88 tests passed**（LargeScreenLeft 25，format 27，Page 14，Right 14，peakLabel 5，Center 3） | [publish/frontend-vitest.txt](evidence/publish/frontend-vitest.txt) |
| 前端构建 | `npm run build` | `vue-tsc --noEmit && vite build` 成功（13.81s，仅既有 chunk 体积提示） | [publish/frontend-build.txt](evidence/publish/frontend-build.txt) |
| 后端定向测试 | `mvn -Dtest=LargeScreenMapperSqlCheckTest,LargeScreenServiceTest test` | **40 tests passed**（SqlCheck 9，ServiceTest 31） | [publish/backend-targeted-test.txt](evidence/publish/backend-targeted-test.txt) |
| Kafka 认证/消费者/Spring 装配回归 | `mvn -Dtest='com.bsoft.cdcconfig.common.kafka.*Test,com.bsoft.cdcconfig.largescreen.stats.kafka.**.*Test' test` | 12 个测试类、**111 tests passed** | [publish/backend-kafka-regression.txt](evidence/publish/backend-kafka-regression.txt) |
| 独立目录打包验证 | 复制当前 `backend/pom.xml` 与 `src/` 至独立临时构建目录执行 `mvn -DskipTests clean package` | BUILD SUCCESS（避免覆盖 8080 正在使用的 JAR；主仓库最终打包在旧服务停止后执行） | [publish/backend-package-independent.txt](evidence/publish/backend-package-independent.txt) |

- 切换前只读现场证据（2026-12-15 15:23～15:24 +0800）：Kafka SASL 认证与元数据读取成功，`beginningOffset=3267597`、`endOffset=65142029`（见 [publish/kafka-pre-switch.txt](evidence/publish/kafka-pre-switch.txt)）；Oracle `NEXT_OFFSET=65142029`，五表累计/每日摘要见 [publish/oracle-pre-switch.txt](evidence/publish/oracle-pre-switch.txt)；服务进程与端口快照见 [publish/service-state-pre-switch.txt](evidence/publish/service-state-pre-switch.txt)。
- 切换前五表摘要（`CDC_STATS_*`）：累计概览 1 行，成功 `65,071,629` / 错误 `70,400` / 总量 `65,142,029`；每日概览 7 行，合计同累计概览；小时概览 25 行，合计总量 `65,142,029`；维度累计 3 行（`SOURCE_DATA_SOURCE` 1 + `TARGET_DB` 2），维度每日 16 行，维度合计成功 `130,143,258` / 错误 `140,800` / 总量 `130,284,058`（为累计口径两倍）；`MIN/MAX UPDATE_TIME=2026-12-15 14:06:42`（日概览最早 `2026-12-09 16:33:03`）。

### 8.4 正式发布提交与远端一致性

- 正式提交：`73be6ccb24a083b1f0d896b32ffeafc38707120c`，父提交 `25612dd123a987da4602363ca0880affa0a449df`，分支 `develop`；提交范围包含 6 个 R5 正式代码/测试文件、功能 README、本报告及 evidence 精选证据，共 45 files changed, 5558 insertions(+), 59 deletions(-)。
- 提交前 `git diff --cached --check` 无输出；逐文件暂存，未使用 `git add .`/`git add -A`，未纳入 `.claude/settings.local.json`、SASL-003 报告与证据、外置认证配置、原始日志、补丁副本、隔离预览配置、`target`、`dist`、`node_modules` 及其他任务文件。
- 推送：`25612dd..73be6cc develop -> develop` 正常快进推送至 `origin/develop`；推送后核对 `HEAD`、`origin/develop` 与 `git ls-remote origin refs/heads/develop` 一致，ahead/behind 为 `0/0`。使用常规推送，未使用 force、force-with-lease、amend、rebase、reset --hard、clean 或 stash。

### 8.5 停机核对与优雅停止

- 切换前通过端口、`cmdline`、`cwd` 及进程树重新核实归属（2026-12-15 15:28:26 CST）：8080→java PID 12545（cwd 主仓库）、8081→java PID 18452（cwd 隔离仓库 backend）、5173→vite PID 12716（cwd 主仓库 frontend）、5174→vite PID 18496（cwd 隔离仓库 frontend），均与预期一致，未仅凭历史 PID 终止进程。
- 依次对隔离服务 5174（PID 18496）、8081（PID 18452）及正式服务 5173（PID 12716）、8080（PID 12545）发送 `SIGTERM` 优雅停止；相关 bash/npm 包装进程（18449、18494、12539、12702）及 esbuild 子进程（18504、12724）均退出。
- 正式后端日志确认优雅关闭：Kafka 消费指标调度关闭、reporter 关闭、`App info kafka.consumer for cdc-config-large-screen-stats unregistered`、Curator/ZooKeeper 会话关闭、`HikariPool-1 - Shutdown initiated...` 与 `Shutdown completed.`；隔离后端同样确认 Hikari 关闭。原始日志保留未删除（正式历史日志 `/agent/cdc-config-platform-sasl003-logs/`，隔离日志 `/agent/cdc-config-platform-r5-isolated/logs/`）。
- 停后核对 8080、8081、5173、5174、5201 均无监听，无残留大屏消费者进程（`pgrep -a java` 无结果）。
- 停机后只读最终核对：Kafka `beginningOffset=3267597`、`endOffset=65142029`（[publish/kafka-post-stop.txt](evidence/publish/kafka-post-stop.txt)）；Oracle `NEXT_OFFSET=65142029`，lag=0，五表摘要与切换前完全一致（[publish/oracle-post-stop.txt](evidence/publish/oracle-post-stop.txt)）。

### 8.6 主仓库最终后端构建

- 旧 8080 停止后在主仓库执行 `cd /agent/cdc-config-platform/backend && mvn -DskipTests clean package`：**BUILD SUCCESS**，总耗时 11.046s，完成时间 `2026-12-15 15:29:48 +0800`，生成 `backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`（62,131,606 字节），未覆盖运行中 JAR。证据：[publish/backend-package-final.txt](evidence/publish/backend-package-final.txt)。

### 8.7 启动前 SASL-003 只读核对与重新启动

- 启动前（2026-12-15 15:29:53～15:30:54 +0800）再次只读核对：外部 Kafka 配置加载成功，SASL 认证与元数据读取成功，`beginningOffset=3267597`、`endOffset=65142029`；Oracle `NEXT_OFFSET=65142029`，满足 `beginningOffset <= NEXT_OFFSET <= endOffset`（P=end 属正常等待状态，允许启动）；任务启用、Topic 配置一致、无其他消费者进程。证据：[publish/kafka-pre-start.txt](evidence/publish/kafka-pre-start.txt)、[publish/oracle-pre-start.txt](evidence/publish/oracle-pre-start.txt)。
- 使用主仓库真实启动命令重启，新日志目录 `/agent/cdc-config-platform-r5-publish-logs/`（目录 700、文件 600）：
  - 后端（cwd `/agent/cdc-config-platform`）：`java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar --spring.config.additional-location=file:/agent/cdc-config-platform-config/application.yml --server.address=0.0.0.0 --server.port=8080`，PID **25071**，日志 `backend.log`。
  - 前端（cwd `/agent/cdc-config-platform/frontend`）：`npm run dev -- --host 0.0.0.0 --port 5173 --strictPort`，包装 PID 25128、npm PID 25131、vite PID **25143**（esbuild 子进程 25151），日志 `frontend.log`。
- 重启后 8080 为唯一 Java 进程及唯一 Kafka 消费实例；未启动 5201 或第二个消费者，未启动 sync-server。服务状态证据：[publish/service-state-post-switch.txt](evidence/publish/service-state-post-switch.txt)。

### 8.8 重启后 11 项核对与采样观察

1. **正常启动**：日志确认 `Started CdcConfigPlatformApplication in 6.439 seconds`，`Tomcat started on port(s): 8080 (http)`，HikariPool 启动完成。
2. **外部 Kafka 配置加载**：启动命令显式附加外置 `file:/agent/cdc-config-platform-config/application.yml`（profile `dev`），Kafka 客户端生效配置为 `SASL_PLAINTEXT` + `PLAIN`，`sasl.jaas.config=[hidden]`；未打印任何凭据值。
3. **SASL 认证与分区访问**：`Successfully logged in.`；`Subscribed to partition(s): cdc.sync.server.logs.v1-0`；`Kafka 认证及分区边界读取成功：... beginning=3267597 end=65142029`。
4. **从 Oracle 位点恢复**：日志 `selectNextOffset` 返回 1 行，随后 `Seeking to offset 65142029 for partition cdc.sync.server.logs.v1-0`，与 Oracle `CDC_STATS_KAFKA_OFFSET.NEXT_OFFSET=65142029` 一致。
5. **P=end 进入等待**：日志明确 `state=WAITING_END offset=65142029`；因无新增消息，仅记录为正常等待状态，**不记为已完成新增消息 Fetch 验证**。
6. **无重复历史消费/异常统计增长**：启动后三个采样周期（S1 2026-12-15 15:30:17～15:31:18、S2 15:30:44～15:31:45、S3 15:31:34～15:32:36，+0800）Kafka `endOffset` 恒为 `65142029`，Oracle `NEXT_OFFSET` 恒为 `65142029`，五表行数/合计/`UPDATE_TIME` 均保持不变（累计概览成功 `65,071,629` / 错误 `70,400` / 总量 `65,142,029`；每日 7 行、小时 25 行、维度累计 3 行、维度每日 16 行，合计均与切换前一致）；后端日志 `ERROR` 计数为 0，未出现 Fetch、统计 MERGE 或位点 UPDATE 记录。证据：[publish/kafka-post-S1.txt](evidence/publish/kafka-post-S1.txt)～[publish/kafka-post-S3.txt](evidence/publish/kafka-post-S3.txt)、[publish/oracle-post-S1.txt](evidence/publish/oracle-post-S1.txt)～[publish/oracle-post-S3.txt](evidence/publish/oracle-post-S3.txt)。
7. **8080 API**：`http://127.0.0.1:8080/api/large-screen/dashboard` 返回 HTTP 200（31,220 字节，约 0.41s），`code=200`、`dataStatus=PARTIAL`、`dataUpdateTime=2026-12-15 14:06:42`；证据：[publish/api-8080-post-start.json](evidence/publish/api-8080-post-start.json)。
8. **5173 代理**：`http://127.0.0.1:5173/api/large-screen/dashboard` 返回 HTTP 200（31,220 字节），与 8080 响应语义一致，仅 `timestamp` 毫秒值不同（[publish/api-5173-proxy-compare.txt](evidence/publish/api-5173-proxy-compare.txt)）；本机使用 `http://192.168.174.70:5173/large-screen` 与 `http://192.168.174.70:8080/api/large-screen/dashboard` 请求均返回 HTTP 200。
9. **正式页面包含 R5 改动**：Playwright 于 1920×947 打开正式页（`http://127.0.0.1:5173/large-screen`），中心成功率 `100.00%` 计算样式为 `font-size: 27px; font-weight: 700`；机构列表 `data-scrolling=true`、`paused=false`，6 秒内启动位移（`translateY(-1.4028px)`）；无 console error / page error。截图：[screenshots/formal-post-start-1k.png](evidence/screenshots/formal-post-start-1k.png)，机读结果：[publish/formal-browser-check.json](evidence/publish/formal-browser-check.json)。
10. **最新正式页目标库名称使用 `DATA_SOURCE_ORG`**：API 返回 16 条今日目标库记录，非零行为 `10.19.16.105-doris库`（`totalCount=14816787`）；页面渲染首屏 5 行名称为 `10.19.16.105-doris库`、`doirs库`、`目标库-oracle`、`杭州市第一人民医院`、`22`，完整清单中可见 `SNAPSHOT-TEST-目标侧某中心源库-DONOTUSE` 等 ORG 名称，非 ID 展示；目标库数量显示 `16`。
11. **唯一消费者**：`pgrep -a java` 仅 PID 25071；8080/5173 正常监听，8081/5174/5201 无监听；正式日志仅出现单一 `cdc-config-large-screen-stats` 消费者（`groupId=null`），无第二消费实例。

### 8.9 工作区残留、SASL-003 完整性与后续

- 正式发布后主工作区保留任务开始前既有状态：`.claude/settings.local.json` 为既有修改（未修改、未暂存、未提交），`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/` 为未跟踪目录（完整保留、未暂存、未提交）。切换后补充的 README/报告/证据由独立文档提交入库，不包含上述两项。
- SASL-003 未提交报告、审批材料、证据及原仓库外快照/日志均完整保留、未改动；仓库外备份 `SHA256SUMS` 143 个文件校验全部 OK（备份未包含外置认证配置及真实凭据）。
- 依据 PUBLISH 授权，本任务仅执行 SASL-003 已批准的正式产品增量 MERGE/位点 CAS UPDATE 逻辑范围内续跑观察；本轮未发生任何手工数据库写入、DDL、位点修改、Kafka 写入、ZooKeeper 写入或配置修改，也未启动 sync-server、40/41/43 脚本或 5201。
- 当前 8080（PID 25071）与 5173（PID 25143，npm 25131）保持运行，等待负责人手动启动 sync-server 并核对真实新增消息的实时增量消费；整体功能正式验收尚未收口，历史 A03「提交失败/结果未知」子项仍为 `BLOCKED`。
