# LARGE-SCREEN-DASHBOARD-UI-001-R1 · 第 4 步页面定向修订 · 实现报告

- 任务编号：`LARGE-SCREEN-DASHBOARD-UI-001-R1`
- 复审对象：`10b0457204403d15ffd28ae10071193897ed1b26`
- 分支：`develop`
- 任务基准提交：`c159a6325f8589a72dcc308cca5a2bcea06be623`（按授权保留本地改动快进同步至含 R1 提示词的提交）
- 提交/推送状态：未提交、未推送（等待本轮发布授权）
- 数据库写操作：无
- ZooKeeper 写操作：无
- 真实 Kafka 消费：保持停用
- A01～A12：`NOT_RUN`
- 产品缺陷：未发现

## 1. 修订事项与实现

范围仅限大屏三个相关组件及其测试与交付文档；未改动菜单、路由、右栏与后端代码。

### 1.1 源库滚动与悬停（`LargeScreenLeft.vue`）

- 刷新时以 `key` 识别行：仍存在的悬停行保留浮层并以新数值更新，滚动偏移动画不中断。
- 悬停 ID 消失时清除浮层（`hovered=null`）并解除暂停（`paused=false`）；列表仍溢出时恢复滚动。
- 列表变空时 `resetScrollState()`：清除悬停、解除暂停、取消 `requestAnimationFrame`、偏移归零、`data-scrolling=false`；重新有数据后按实际 `scrollHeight - clientHeight` 重新测量。
- 滚动循环增加末行停留：偏移到达 `maxScroll()` 后置 `holdUntil = ts + 700ms`，停留结束后回到开头，保证末行完整出现再跳转，避免刚触底即回卷。
- 视口在「空列表 → 有数据」之间重建时，watcher 重新绑定/解绑 `ResizeObserver`。

### 1.2 可见性与单在途刷新（`LargeScreenPage.vue`）

- 恢复可见立即触发刷新；同一时刻最多一个在途请求。
- 在途期间再次要求刷新（定时或可见性变化）时合并为最多一次 `pendingRefresh`；当前请求结束的 `finally` 中，且页面未卸载、仍可见时补发恰好一次。
- 在途期间恢复可见后又再次隐藏或卸载：不补发。
- 挂载时已隐藏：不发起首请求，隐藏期定时器不轮询；恢复可见立即刷新。
- 保留首次失败显示错误、已有快照失败保留整份快照与更新时间并提示过期、成功恢复后撤除、跨午夜页头日期随新快照切换等既有断言。

### 1.3 全局概况可读性（`LargeScreenCenter.vue`）

- 以初版截图 `evidence/02-rich-40-orgs-1920x1080.png` 为依据，今日同步量、累计同步量卡片改为 `box-sizing: border-box`，左侧为装饰图标预留 `86px` 内边距，文字/数字/单位与图标有明确间距。
- 实测卡片宽 300px，标签与数值左边距 86px、右侧余量 14px、标签与数值垂直间距 3px（见 `evidence/r1/checks.json` 的 `center`），图标、标签、数值与单位无重叠，保留既有中栏素材与布局。

## 2. 改动清单

- `frontend/src/views/large-screen/LargeScreenLeft.vue`
- `frontend/src/views/large-screen/LargeScreenLeft.spec.ts`
- `frontend/src/views/large-screen/LargeScreenPage.vue`
- `frontend/src/views/large-screen/LargeScreenPage.spec.ts`
- `frontend/src/views/large-screen/LargeScreenCenter.vue`
- `docs/features/large-screen/README.md`（R1 任务状态回写）
- 本报告与证据目录 `reports/LARGE-SCREEN-DASHBOARD-UI-001/evidence/r1/`

无后端产品代码改动。

## 3. 测试与构建

按负责人确认的验证范围，仅执行本轮直接相关的大屏组件定向测试、前端类型检查与构建；其他功能与全量测试本轮暂缓。

| 命令 | 结果 |
| --- | --- |
| 定向 `npx vitest run` 四个大屏 spec | 4 文件、29 用例全部通过（Left 11、Page 12、Center 3、Right 3） |
| `npm run build`（`vue-tsc --noEmit && vite build`） | 类型检查通过，构建成功（仅既有 chunk > 500kB 提示，非错误） |

新增/调整用例：

- Left：悬停项被移除后清除浮层、解除暂停、仍溢出时恢复滚动；清空列表取消动画并重置后重新测量；40 行完整滚动周期（断言到达 `translateY(-100px)`、触底连续停留 ≥5 帧、之后回到 `translateY(0px)`）；刷新保留滚动位置且悬停行以新数值更新。
- Page：在途期间恢复可见合并为一次待刷新（共 2 次请求）；挂载即隐藏不请求、隐藏期不轮询、恢复可见刷新；在途恢复可见后再次隐藏不补发；在途恢复可见后卸载不补发。修复测试夹具：`document.hidden` 定义在原型上，新增 `restoreHidden()` 在 `beforeEach/afterEach` 清理自有覆盖，避免隐藏状态跨用例泄漏。

## 4. 浏览器证据（1920 × 1080）

证据目录：`docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-UI-001/evidence/r1/`。页面与接口均通过隔离测试响应驱动（Playwright `page.route` 拦截 `/api/large-screen/dashboard`）；可见性与在途场景使用 `page.clock` 快进 61s 触发 60 秒定时刷新。

| 截图 | 场景 | 数据来源 | 关键实测 |
| --- | --- | --- | --- |
| `01-center-overview-readable-1920x1080.png` | 全局概况非零数据可读性 | 隔离测试响应 | 两张卡片标签/数值左边距 86px、垂直间距 3px、右余量 14px；「今日同步量 12.3 万条」「累计同步量 987.7 万条」清晰无遮挡 |
| `02-source-hover-preserved-after-refresh-1920x1080.png` | 悬停行刷新后保留并更新数值 | 隔离测试响应（61s 后 S8 改为 2,222） | 浮层保留，同步/成功/错误更新为 2,222/2,222/0；`data-scrolling=true`、`data-paused=true`、40 行 |
| `03-source-hover-removed-resume-1920x1080.png` | 悬停行被移除后恢复 | 隔离测试响应（移除 S8） | 浮层消失，`data-paused=false`、`data-scrolling=true`、39 行 |
| `04-source-empty-1920x1080.png` | 源库清空 | 隔离测试响应（`todaySourceDatabases=[]`） | 显示「暂无源库数据」，视口与滚动容器不存在 |
| `05-source-refilled-scroll-1920x1080.png` | 清空后重新填充 | 隔离测试响应（重新填充 40 行） | 视口重建，`data-scrolling=true`、`data-paused=false`、40 行，按实际高度恢复滚动 |
| `06-visible-refresh-loaded-1920x1080.png` | 挂载即隐藏→恢复可见加载 | 隔离测试响应 | 挂载隐藏请求数 0；恢复可见后请求数 1，正常渲染三栏 |

机读断言见 `evidence/r1/checks.json`：

- `visibility`：`mountedHiddenRequests=0`、`afterVisibleRequests=1`。
- `inflight`：`beforeRelease=1`、`duringInflight=1`、`afterRelease=2`、`maxConcurrent=1`。

## 5. 未验证事项与边界

- A01～A12 正式验收：`NOT_RUN`。
- 真实 Kafka 消费与真实非零端到端：保持停用，未验证；非零/悬停/可见性以隔离测试响应覆盖，已分别标注数据来源。
- 共享开发库写入、`LARGE_SCREEN_KAFKA_STATS` 配置补写、DDL、启动真实 Kafka：未执行，需另行授权。
- 全量测试与其他功能测试：按本轮验证范围暂缓。
- 跨午夜真实时钟切换：由自动化用例覆盖，未在真实午夜窗口观测。
- 用户侧网络可达性：前端监听 `0.0.0.0:5173`，服务器本机使用 `192.168.174.70:5173` 请求返回 200；用户终端实际可达性未在本环境验证。

## 6. 服务与停止

- 前端：`npm run dev`（PID 3904，监听 `0.0.0.0:5173`，日志 `/tmp/ls-r1-frontend.log`）。
- 验收入口：`http://192.168.174.70:5173/large-screen`
- 停止：`kill 3904`

## 7. 拟提交文件清单（等待发布授权）

- `frontend/src/views/large-screen/LargeScreenLeft.vue`
- `frontend/src/views/large-screen/LargeScreenLeft.spec.ts`
- `frontend/src/views/large-screen/LargeScreenPage.vue`
- `frontend/src/views/large-screen/LargeScreenPage.spec.ts`
- `frontend/src/views/large-screen/LargeScreenCenter.vue`
- `docs/features/large-screen/README.md`
- `docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-UI-001/R1-REPORT.md`
- `docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-UI-001/evidence/r1/`（6 张截图 + checks.json）

不包含：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`（与本任务无关，保持原样）。
