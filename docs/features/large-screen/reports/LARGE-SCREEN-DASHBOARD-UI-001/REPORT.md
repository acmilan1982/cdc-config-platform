# LARGE-SCREEN-DASHBOARD-UI-001 · 第 4 步页面与菜单入口 · 实现报告

- 任务编号：`LARGE-SCREEN-DASHBOARD-UI-001`
- 前序复审基准：`4a6e5e70f9c2d174b4a47ea903225cd106922382`
- 分支：`develop`
- 任务基准提交：`41a4da8c52f09447f5c2a26367a9be987d30cf32`（同步前本地 `4a6e5e7`，按授权快进至任务下发提交 `41a4da8`）
- 提交/推送状态：未提交、未推送（等待本轮发布授权）
- 数据库写操作：无（仅开发库只读接口联调）
- ZooKeeper 写操作：无
- 真实 Kafka 消费：保持停用（`bootstrap-servers` 为空）
- A01～A12：`NOT_RUN`
- 产品缺陷：未发现

## 1. 下发与同步

- 按授权“保留本地改动，将 develop 快进同步至包含 `41a4da8`”：`git fetch origin` 后 `git merge --ff-only 41a4da8`，`4a6e5e7 → 41a4da8`，快进无合并提交。
- 来向提交仅新增本步提示词并更新功能 README 登记；既有本地改动保留、未覆盖：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`。

## 2. 实现

### 2.1 入口与菜单

- `frontend/src/config/menu.ts`：「运行监控」下新增「数据同步统计大屏」，`MenuItem` 增加可选 `newTab` 标记（仅大屏为 `true`）。
- `frontend/src/layouts/Sidebar.vue`：菜单改为 `:router="false"` 后统一在 `onMenuSelect` 处理导航——`newTab` 项用 `router.resolve(index).href` 解析实际地址并以 `window.open(href, '_blank', 'noopener')` 新标签打开；其余项在当前标签内 `router.push`；再次点击当前「日志查询」仍触发既有重新初始化。
- `frontend/src/router/index.ts`：`/large-screen` 保持 `standalone`，路由标题对齐为「数据同步统计大屏」；直接访问独立路由仍进入大屏，原管理页路由与标签状态不受影响。

### 2.2 页面结构与三栏（按 [UI.md](../../UI.md)）

- `LargeScreenPage.vue`：页头标题「镜像数据采集统计」，「最近更新时间」为空时显示占位符「—」，移除「部分数据」标签；旧表级排行、`top.tables`、原错误占比独立面板均不再使用。
- 左栏 `LargeScreenLeft.vue`：
  - 「今日同步概况」成功/错误环形图，圆心成功率；图下成功量、错误量、出错机构数；零同步时为中性环与「暂无今日数据」。
  - 「今日源库同步量」按接口顺序全量渲染 `todaySourceDatabases`；统一满刻度为当日最大值（全零时条宽为 0）；名称截断并保留完整 `title`；行尾准确条数带千分位；错误量 > 0 标橙点；可全部显示时静止，溢出时自动循环滚动，悬停整行暂停并展示完整名称与同步/成功/错误；刷新以 `key` 识别行，保留仍有效悬停。
- 中栏 `LargeScreenCenter.vue`：「全局概况」并列今日与累计同步量，四项规模为接入机构数、订阅表数、探针数量（`clientCount`）、目标库数量（`targetDbCount`）；「今日目标库同步量」全量渲染 `todayTargetDatabases`，零值行保留、空清单显示「暂无目标库」，行数与 `targetDbCount` 一致，标题不带 Top10。
- 右栏 `LargeScreenRight.vue`：上「近 7 天同步量趋势」折线；下「今日同步量分时趋势」0～23 点柱图，`todayHourlyTrend` 固定 24 点，当前小时高亮、未来 `count=null` 留空，悬浮展示小时与准确条数（未来不展示零流量）。
- 刷新与异常：首次加载「数据加载中…」；页面可见时每 60 秒刷新且同一时刻最多一个在途请求；隐藏暂停、恢复可见立即刷新；离开清理定时器、监听和在途结果；首次失败显示错误；已有快照失败保留整份快照与更新时间并提示可能过期，成功后整体替换并撤除；页头日期/星期取快照最后一个自然日，跨午夜随新快照切换。

## 3. 改动清单

- `frontend/src/config/menu.ts`
- `frontend/src/config/menu.spec.ts`
- `frontend/src/layouts/Sidebar.vue`
- `frontend/src/layouts/Sidebar.spec.ts`（新增）
- `frontend/src/router/index.ts`
- `frontend/src/views/large-screen/LargeScreenPage.vue`
- `frontend/src/views/large-screen/LargeScreenLeft.vue`
- `frontend/src/views/large-screen/LargeScreenCenter.vue`
- `frontend/src/views/large-screen/LargeScreenRight.vue`
- `frontend/src/views/large-screen/LargeScreenPage.spec.ts`（新增）
- `frontend/src/views/large-screen/LargeScreenLeft.spec.ts`（新增）
- `frontend/src/views/large-screen/LargeScreenCenter.spec.ts`（新增）
- `frontend/src/views/large-screen/LargeScreenRight.spec.ts`（新增）
- `docs/features/large-screen/README.md`（第 4 步状态回写）
- 本报告与证据目录 `reports/LARGE-SCREEN-DASHBOARD-UI-001/`

无后端产品代码改动。

## 4. 测试命令与结果

| 命令 | 结果 |
| --- | --- |
| `npm run build`（`vue-tsc --noEmit && vite build`） | 类型检查通过，构建成功 |
| `npm test`（`vitest run`，全量） | 65 个测试文件、1242 用例全部通过 |
| 定向：`npx vitest run` 菜单 / Sidebar / 四个大屏 spec | 31 用例通过（menu 7、Sidebar 2、Left 7、Center 3、Right 3、Page 9） |

新增测试覆盖：菜单入口与新标签（Sidebar/menu）、独立路由直接访问、可见性与 60 秒刷新与单在途、首次失败与刷新失败恢复、零值（中性环/零条宽/暂无目标库）、40 家机构超出时的滚动与悬停暂停、源库行按 ID 保留悬停、目标库全量与目标库数量一致、分时当前小时高亮与未来留空、跨午夜日期切换。

## 5. 后端只读接口联调

- `mvn -q -DskipTests package` 构建后端成功（`target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`）。
- 启动后端（dev 配置，连 Oracle 开发库），`GET /api/large-screen/dashboard` 返回 HTTP 200；开发库统计为空（`dataUpdateTime=null`、`dataStatus=EMPTY`），真实返回 `todaySourceDatabases=1`、`todayTargetDatabases=16`、`todayHourlyTrend=24`，页面走通真实空数据路径。
- 全程只读；未写入共享开发库、未补写 `LARGE_SCREEN_KAFKA_STATS` 配置、未执行 DDL、未启动真实 Kafka。

## 6. 浏览器证据（1920 × 1080）

证据目录：`docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-UI-001/evidence/`。

| 截图 | 场景 | 数据来源 | 关键实测 |
| --- | --- | --- | --- |
| `01-real-empty-1920x1080.png` | 真实开发库空数据路径 | 真实接口 | 标题、更新时间「—」、中性环「暂无今日数据」、目标库 16 行、源库 1 行 |
| `02-rich-40-orgs-1920x1080.png` | 40 家机构、非零、目标库全量 | 隔离测试响应 | 源库 40 行、滚动 `true`、橙点/出错机构数 5、目标库 5 行且等于目标库数量 |
| `03-source-hover-paused-1920x1080.png` | 悬停源库行 | 隔离测试响应 | `data-paused=true`，浮层显示完整名称与同步/成功/错误 |
| `04-zero-state-1920x1080.png` | 零同步、零目标库 | 隔离测试响应 | 中性环「暂无今日数据」、目标库「暂无目标库」、条宽 `0%` |
| `05-first-load-failure-1920x1080.png` | 首次请求失败 | 隔离测试响应（500） | 错误提示可见 |
| `06-recovered-1920x1080.png` | 失败后恢复成功 | 隔离测试响应 | 错误消失、正常三栏、源库 40 行 |
| `07-refresh-failure-stale-1920x1080.png` | 已有快照后刷新失败 | 隔离测试响应（先成功后 500，clock 快进 61s） | 过期横幅可见、更新时间保留 |
| `08-menu-newtab-largescreen-1920x1080.png` | 菜单新标签打开 | 真实管理页 + 真实接口 | 新标签 URL `/large-screen`，原标签仍为 `/config/data-source` |

机读断言见 `evidence/checks.json`。

## 7. 未验证事项与边界

- 真实 Kafka 消费写入与统计非零的真实端到端：保持停用，未验证；非零/40 家/失败恢复以隔离测试响应覆盖，报告已分别标注数据来源。
- A01～A12 正式验收：`NOT_RUN`。
- 共享开发库写入、`LARGE_SCREEN_KAFKA_STATS` 配置补写、DDL、启动真实 Kafka：未执行，需另行授权。
- 跨午夜真实时钟切换：由自动化用例覆盖，未在真实午夜窗口观测。
- 用户侧网络可达性：服务监听 `0.0.0.0:5173`／`*:8080`，服务器本机使用 `192.168.174.70` 请求返回 200，firewalld 已放行 5173/8080；用户终端实际可达性未在本环境验证。
- 大屏配色/字重/滚动速度的最终视觉定稿以负责人 1920×1080 目测为准。

## 8. 服务与停止

- 后端：`java -jar target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`（PID 25428，监听 `*:8080`，日志 `/tmp/ls-backend.log`）。
- 前端：`npm run dev`（PID 25581，监听 `0.0.0.0:5173`，日志 `/tmp/ls-frontend.log`）。
- 验收入口：`http://192.168.174.70:5173/large-screen`
- 停止：`kill 25581 25428`

## 9. 拟提交文件清单（等待发布授权）

- `frontend/src/config/menu.ts`
- `frontend/src/config/menu.spec.ts`
- `frontend/src/layouts/Sidebar.vue`
- `frontend/src/layouts/Sidebar.spec.ts`
- `frontend/src/router/index.ts`
- `frontend/src/views/large-screen/LargeScreenPage.vue`
- `frontend/src/views/large-screen/LargeScreenLeft.vue`
- `frontend/src/views/large-screen/LargeScreenCenter.vue`
- `frontend/src/views/large-screen/LargeScreenRight.vue`
- `frontend/src/views/large-screen/LargeScreenPage.spec.ts`
- `frontend/src/views/large-screen/LargeScreenLeft.spec.ts`
- `frontend/src/views/large-screen/LargeScreenCenter.spec.ts`
- `frontend/src/views/large-screen/LargeScreenRight.spec.ts`
- `docs/features/large-screen/README.md`
- `docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-UI-001/REPORT.md`
- `docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-UI-001/evidence/`（8 张截图 + checks.json）

不包含：`M .claude/settings.local.json`、`?? docs/prompts/`、`?? runtime-logs/`（与本任务无关，保持原样）。
