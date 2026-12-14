# LARGE-SCREEN-B-UI-001 · 全息箭头版 B 整屏改版报告

## 1. 任务与现场

- 任务编号：`LARGE-SCREEN-B-UI-001`
- 分支：`develop`
- 任务开始前 Commit：`00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`
- 提示词来源提交：`8faa300fc501131a4bfd80ccfb05e21a23d22e60`（`docs/features/large-screen/prompts/LARGE-SCREEN-B-UI-001.md`）
- 依据：R13～R16、A13～A16、[UI](../../UI.md#全息箭头版-b-界面设计)、[DESIGN](../../DESIGN.md#全息箭头版-b-前端设计)、[B 版原稿](../../evidence/design-reference/large-screen-holographic-arrow-b.html)
- 状态：**实现与本地自测完成，待负责人复审与目测；未提交、未推送。**

`git diff 00bcd2d 8faa300 -- frontend backend` 为空，前端/后端源码与复审基线一致，本次在现有 `develop` 工作区实现。

## 2. 实现范围

### 2.1 变更文件

| 文件 | 说明 |
| --- | --- |
| `frontend/src/views/large-screen/LargeScreenPage.vue` | B 版整屏外壳：页头、三栏画布、配色切换与持久化、全屏、时钟；保留加载/失败/过期/60 秒刷新/隐藏暂停/防重。 |
| `frontend/src/views/large-screen/LargeScreenPanel.vue` | 新增通用倒梯形发光面板（标题 + 插槽），供三栏复用，避免重复 SVG。 |
| `frontend/src/views/large-screen/theme.ts` | 新增四套配色调色板（深蓝科技默认）、图表颜色取值与本地记忆键。 |
| `frontend/src/views/large-screen/LargeScreenLeft.vue` | 左栏：三层同心成功率环 + 成功量/错误量/出错机构数；接入机构（源库）清单线性条、橙点、悬停详情、超高循环滚动。 |
| `frontend/src/views/large-screen/LargeScreenCenter.vue` | 中栏：今日/累计同步量、三节点箭头流光链路、四项规模、目标库全量表格。 |
| `frontend/src/views/large-screen/LargeScreenRight.vue` | 右栏：近 7 天柱线组合、今日分时 24 位（当前优先、未来留空）。 |
| `frontend/src/views/large-screen/LargeScreenCenter.spec.ts`、`LargeScreenRight.spec.ts` | 按 B 版标题与图表形状更新断言。 |
| `frontend/src/assets/large-screen/b/topo-left.png`、`topo-mid.png`、`topo-right.png` | 从原稿提取的三节点视觉素材，纳入前端构建（`dist/assets` 生成带哈希文件）。 |

### 2.2 关键点

- **页头（R14）**：左侧日期、星期与北京时间实时钟；标题整屏居中；右侧配色下拉、全屏按钮、完整的最近统计更新时间（空值占位 `—`）。已删除原「采集服务正常」健康徽标（原实现本无该徽标，本次未引入）。时钟按 `UTC+8` 计算，避免服务器时区影响。
- **配色（R13/UI）**：深蓝科技（默认）、黑金商务、医疗青绿、赛博霓虹；选择写入 `localStorage['mirror-dashboard-theme']`，刷新后记忆；ECharts 与 CSS 变量随主题统一重绘。
- **全屏**：按钮文本随 `fullscreenchange` 在「全屏/退出」间同步；进入/退出失败被捕获，不破坏布局；尺寸变化后重新等比适配。
- **数据（R15/R16）**：继续复用 `GET /api/large-screen/dashboard`，字段映射严格按 DESIGN 表：`coreMetrics`、`coverageStats`、`todaySourceDatabases`、`todayTargetDatabases`、`sevenDayTrend`、`todayHourlyTrend`。未改接口契约、统计口径、DDL/DML、Kafka 配置或位点。
- **源库/机构清单**：按快照顺序渲染，线性条长按当日最大值缩放，零值为零宽，错误量大于零显橙点；溢出时循环滚动、末行停留、悬停暂停并显示三项详情，刷新按 `key` 续用有效悬停、移除后恢复滚动。
- **分时图**：固定 24 个位置，未来 `null` 留空无柱无零值提示；当前小时优先着色，当前与峰值重合时当前样式优先，当前为零也保留当前标识。
- **状态与节奏**：首次加载「数据加载中…」；首次失败错误提示；已有快照刷新失败保留整份快照与更新时间并提示过期，成功恢复后撤除；可见 60 秒刷新、隐藏暂停、恢复可见立即刷新、在途防重与退出清理均沿用并保留。

## 3. 自测结果

### 3.1 定向测试

```bash
cd frontend
npx vitest run src/views/large-screen
```

结果：4 个测试文件、30 个用例全部通过。

| 套件 | 用例数 | 结果 |
| --- | --- | --- |
| `LargeScreenPage.spec.ts` | 12 | PASS |
| `LargeScreenLeft.spec.ts` | 11 | PASS |
| `LargeScreenCenter.spec.ts` | 3 | PASS |
| `LargeScreenRight.spec.ts` | 4 | PASS |

覆盖 R05/R06/R08/R09/R10/R12 等受影响行为（A05～A11 回归项）：标题与零值、源库条宽/橙点/悬停/40 行溢出/刷新按 ID、目标库全量含零值、失败与过期恢复、可见性与 60 秒节奏、在途防重、跨午夜日期切换。

### 3.2 前端构建

```bash
cd frontend
npm run build   # vue-tsc --noEmit && vite build
```

结果：`vue-tsc` 类型检查通过，`vite build` 成功；三节点 PNG 输出为带哈希的 `dist/assets/topo-*.png`，**正式页面不访问外部图表 CDN**。构建仅有既有的 chunk 体积提示（ECharts 主包），无错误。

## 4. 专项验收证据（A13～A16）

证据目录：`docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001/evidence/`

### A13 1920×1080 视觉对照

同一套样例数据分别渲染 B 版原稿（本地 ECharts，1920×1080）与实现：

- 原稿：`b-prototype-1920.png`
- 实现：`b-impl-sample-1920.png`
- 配色：`b-impl-theme-obsidian-gold.png`、`b-impl-theme-medical-teal.png`、`b-impl-theme-cyber-neon.png`

已核对三栏比例、发光面板、三节点与箭头/流光、环形、柱线、表格与指标可读性；标题居中、左侧日期/星期/实时钟、右侧配色/全屏/完整更新时间，无健康徽标。长名称与大数未出现意外裁切。

小幅视觉差异（均属 R13/R14/R15 允许范围）：

1. 左侧信息按 R14 调整为「日期、星期、实时钟」，实时钟从原稿右侧移到左侧；右侧保留完整统计更新时间。
2. 源库条长按要求使用**线性**比例（原稿为平方根），数值较小时条更短，排序与准确条数不变。
3. 星期显示为全称（如「星期三」），沿用原有跨午夜快照切换语义。

### A14 源库与目标库

- 少量静止、40 家溢出循环滚动、零值零宽、错误橙点、悬停暂停与三项详情、刷新按 ID 续用：由 `LargeScreenLeft.spec.ts` 覆盖并通过。
- 目标库全量含零值可查看：真实快照渲染 16 行（`b-impl-real-1211.png`），零值行保留，长名称截断以详情提示。

### A15 开发环境页面/接口对账（2026-12-11 读取）

接口实查（经前端代理）：`code=200`。

| 项 | 值 |
| --- | --- |
| 今日同步量 | `0`（当日尚无消费写入，页面显示中性环「暂无今日数据」） |
| 累计同步量 | `32,792,690` |
| 成功率 | `0` |
| 四项规模 | 接入机构 `1`、订阅表 `9`、探针 `1`、目标库 `16` |
| 七日（含今日） | 12-05…12-10 逐日值，12-11 今日为 `0`（7 点齐全） |
| 当前小时 | 10 时，`count=0` 且 `isCurrent=true`（保留当前标识） |
| 未来时段 | 空位无柱、无零值提示 |

页面：`b-impl-real-1211.png`；DOM 核对 `today-zero=true`、目标库 16 行、源库 1 行、更新时间 `2026-12-10 12:13:08`。峰值与当前重合时当前优先、当日无数据中性态由定向单测覆盖。

### A16 入口、刷新与全屏

- **入口**：仍复用 `develop` 既有路由 `/large-screen` 与菜单「数据同步统计大屏」新标签入口；直达 URL 返回 200，未改路由/菜单。
- **刷新节奏**：可见 60 秒刷新、隐藏暂停、恢复立即刷新、在途合并一次待刷新、卸载/再次隐藏不补发——由 `LargeScreenPage.spec.ts` 全部通过。
- **全屏**：Playwright 实测点击进入后 `document.fullscreenElement` 为真且按钮变「退出」；点击「退出」后元素清空且按钮回「全屏」，文本与状态同步。
- **配色记忆**：选择「医疗青绿」后刷新，`data-theme` 与下拉均恢复为 `medical-teal`。
- **结论**：A16 通过。限制：无头 Chromium 下 `Esc` 未能退出全屏，属无头环境限制；程序化退出与 `fullscreenchange` 同步已验证，建议负责人在真实浏览器按 `Esc` 复核一次。

## 5. 运行环境（供目测）

| 服务 | 监听 | PID | 说明 |
| --- | --- | --- | --- |
| 大屏展示后端 | `0.0.0.0:8080` | java `3423` | 未设置 `CDC_KAFKA_BOOTSTRAP_SERVERS`，启动日志明确「暂停大屏 Kafka 消费」，不推进位点 |
| 前端开发服务 | `0.0.0.0:5173` | `3478`（npm 父进程 `3466`） | Vite，代理 `/api` → `127.0.0.1:8080` |

- 目测入口：**http://192.168.174.70:5173/large-screen**
- 外部核验：`curl --noproxy '*'` 访问页面与 `/api/large-screen/dashboard` 均返回 200；firewalld 已放行 5173/tcp。
- 停止命令：

```bash
kill 3423            # 后端
kill 3478 3466       # 前端
```

## 6. 约束与遗留

- 本次仅前端改动；未修改接口契约、统计口径、数据库、ZooKeeper、Kafka 配置或消费位点；未执行 40/41/43，未重置位点。
- 未提交、未推送；代码、报告、证据均停留在待复审状态。
- 无头环境无法验证真实 `Esc` 退出，已如实标注，待负责人实际浏览器复核。

## 证据精简说明（发布版）

按 LARGE-SCREEN-B-UI-001-PUBLISH 精简验收截图以控制仓库体积。本发布版随仓库保留下列代表性证据（相对本报告目录，链接有效）；其余过程性截图（多帧流光、修复前对照、2× 裁剪、缩放特写等）完整保留在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-B-UI-001-R4-20261214-144213/untracked/docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001/`。

- [b-prototype-1920.png](evidence/b-prototype-1920.png)
- [b-impl-sample-1920.png](evidence/b-impl-sample-1920.png)
- [b-impl-real-1211.png](evidence/b-impl-real-1211.png)
- [b-impl-theme-obsidian-gold.png](evidence/b-impl-theme-obsidian-gold.png)
- [b-impl-theme-medical-teal.png](evidence/b-impl-theme-medical-teal.png)
- [b-impl-theme-cyber-neon.png](evidence/b-impl-theme-cyber-neon.png)
