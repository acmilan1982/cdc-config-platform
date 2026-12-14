# LARGE-SCREEN-B-UI-001-R1 · 全息箭头版 B 布局与可读性修正报告

## 1. 任务与现场

- 任务编号：`LARGE-SCREEN-B-UI-001-R1`
- 分支：`develop`
- 任务开始前 Commit：`00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`
- 提示词来源提交：`e0d56eb953c06d439889e9e8017c1c14ca222355`（`docs/features/large-screen/prompts/LARGE-SCREEN-B-UI-001-R1.md`）
- 依据：R17～R20、[UI](../../UI.md#全息箭头版-b-界面设计)、[DESIGN](../../DESIGN.md#全息箭头版-b-前端设计)、[B 版原稿](../../evidence/design-reference/large-screen-holographic-arrow-b.html)
- 状态：**实现与本地自测完成（含三轮细节修正），待负责人复审与目测；未提交、未推送。**

在上一任务 `LARGE-SCREEN-B-UI-001` 的未提交实现上继续修正，未改动接口契约、统计口径、DDL/DML、Kafka 配置或消费位点。本轮（第三轮）按负责人对 1K 普通最大化预览的目测反馈，修正全局采集链路、接入机构监控、近 7 天趋势、今日分时趋势四处可读性细节，见 §4.9。

## 2. 实现范围

### 2.1 变更文件

| 文件 | 说明 |
| --- | --- |
| `frontend/src/views/large-screen/LargeScreenPage.vue` | 取消整画布 `transform: scale`；改为 `100vw × 100vh` 的 CSS 布局，最小布局 `1440 × 900`，三栏按可用宽度以 fr 分配。 |
| `frontend/src/views/large-screen/LargeScreenCenter.vue` | 目标库表格取消滚动与 5 行上限，按可用高度只渲染完整整行；拓扑改为「节点—箭头—节点—箭头—节点」五列网格，节点按可用区高度完整显示，箭头固定在节点间隙（§4.9.1）。 |
| `frontend/src/views/large-screen/LargeScreenLeft.vue` | 源库行列位改为显式 `grid-column`，修复无错误点时名称落入 8px 列被截断；名称列加宽（§4.9.2）；环形图随视口尺寸重算。 |
| `frontend/src/views/large-screen/LargeScreenRight.vue` | 近 7 天与分时图刻度标签按可用宽度自动间隔/隐藏重叠；峰值改气泡标签防挤压、分时整数刻度与当前小时标识（§4.9.3、§4.9.4）；图表随视口重算。 |

### 2.2 关键点

- **取消等比缩放（R17）**：删除 `handleResize()` 中的 `translate + scale`，`.ls-container` 由固定 `1920 × 1080` 改为 `position: fixed; width: 100vw; height: 100vh; min-width: 1440px; min-height: 900px`。布局由 CSS 分配实际内容区宽高；窗口小于最小布局尺寸时，靠 `html/body` 的 `overflow: hidden` 从右侧与底部裁切，不出现滚动条。
- **三栏分配**：`grid-template-columns: minmax(330px, 1.35fr) minmax(560px, 2.55fr) minmax(400px, 1.75fr)`，在 1920 与 2560 均完整可见，右栏保留约 570～770px 的可读趋势空间。
- **目标库表格（R19）**：`.lsc-table-wrap` 由 `overflow-y: auto` 改为 `overflow: hidden`；不再设 5 行上限。用 `ResizeObserver` 度量可用高度并减去表头高度，按整行高度取整，仅渲染可**完整容纳**的行，超出部分按接口顺序省略，不截断半行、不滚动。零同步量行仍在可见范围内正常显示。中栏「目标库数量」读取 `coverageStats.targetDbCount`（总数），与 API 全量列表数量一致。
- **源库清单（R18）**：保留自动循环滚动，无溢出时静止，溢出时循环；约 50 家机构可滚动。保留线性条长、精确条数、错误橙点、悬停暂停与三项详情、刷新按 ID 续用。将行网格名称列由 `1fr` 提升为 `2.6fr`、条形列 `1fr`、计数列 72px，显著缓解名称过度截断。
- **右栏（R20）**：固定保留近 7 日与 24 小时位置；刻度标签改为 `interval: 'auto'` + `hideOverlap: true`，按可用宽度自动排布；分时仍用整数条数，保留当前小时标识与未来 `null` 留空。
- **尺寸自适应**：左右两栏图表在 `window.resize` 时调用 `chart.resize()`；源库 `ResizeObserver` 与目标库 `ResizeObserver` 共同保证布局变化后正确重算。
- **全屏**：保留全屏按钮与 `fullscreenchange` 文本同步，未改进入/退出逻辑。

## 3. 自测结果

### 3.1 定向测试

```bash
cd frontend
npx vitest run src/views/large-screen
```

结果：4 个测试文件、30 个用例全部通过（布局修复与三轮细节修正后均重跑通过）。

| 套件 | 用例数 | 结果 |
| --- | --- | --- |
| `LargeScreenPage.spec.ts` | 12 | PASS |
| `LargeScreenLeft.spec.ts` | 11 | PASS |
| `LargeScreenCenter.spec.ts` | 3 | PASS |
| `LargeScreenRight.spec.ts` | 4 | PASS |

表格裁定在无布局信息的测试环境（行高/高度为 0）时回退为渲染全部，因此 `targetList` 断言不受影响。

### 3.2 前端构建

```bash
cd frontend
npm run build   # vue-tsc --noEmit && vite build
```

结果：类型检查通过，`vite build` 成功；仅既有 ECharts 主包 chunk 体积提示，无错误（三轮细节修正后重跑仍通过）。

## 4. 验收证据

证据目录：`docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R1/evidence/`

### 4.1 普通最大化实际内容视口对照（本轮补拍，同一份非零样例）

说明：屏幕分辨率与浏览器普通最大化后的内容视口不同。下面按 Windows 100% 缩放的常见取值估算——任务栏约 40px、浏览器界面（标签栏＋地址栏＋书签栏＋窗框）约 93px——得到实际内容视口。此为本机无法直接读取用户浏览器时的代表性取值，若你的实际内容尺寸不同请告知，我可按实测值重拍。

| 屏幕分辨率 | 实际 `innerWidth × innerHeight` | 原稿 | 实现（修复后） | 实现内容区 | 缩放 | 完整目标库行 |
| --- | --- | --- | --- | --- | --- | --- |
| 1920×1080（1K） | **1920×947** | `r1-max-prototype-1920x947.png` | `r1-max-impl-1920x947-fixed.png` | 1920×947 | 无（`transform: none`） | **5 行**（第 6/7 行按整行裁定省略） |
| 2560×1440（2K） | **2560×1307** | `r1-max-prototype-2560x1307.png` | `r1-max-impl-2560x1307-fixed.png` | 2560×1307 | 无（`transform: none`） | **7 行**（样例目标库共 7 行，全部完整显示） |

修复前的实现截图（右栏未铺满，仅作前后对照）保留为 `r1-max-impl-1920x947.png`、`r1-max-impl-2560x1307.png`；根因与修复见 §4.8。

实测（`getBoundingClientRect` + `getComputedStyle`）：实现两档 `transform` 均为 `none`，内容区恰为视口尺寸；目标库 `overflowY: hidden`、`scrollHeight == clientHeight`（无内部滚动）；中栏「目标库数量」显示 `32`（取 `coverageStats.targetDbCount`）。**两档均完整显示 ≥5 行目标库**（1K 为 5 行，2K 为 7 行）。原稿按自身 `min(innerW/1920, innerH/1080)` 缩放并居中，1K 约 0.877×、2K 约 1.210×，因此原稿两侧留边，而实现按 R17 填满内容区宽度。

### 4.2 设计尺寸原稿对照（完整 1920×1080 / 2560×1440 内容视口）

| 视口 | 原稿 | 实现 | 内容区尺寸 | 缩放 | 三栏完整 |
| --- | --- | --- | --- | --- | --- |
| 1920×1080 | `r1-prototype-1920.png` | `r1-impl-sample-1920.png` | 1920×1080 | 无缩放（`transform: none`） | 是 |
| 2560×1440 | `r1-prototype-2560.png` | `r1-impl-sample-2560.png` | 2560×1440 | 无缩放（`transform: none`） | 是 |

该组为设计画布尺寸下的构图对照，用于确认三栏比例、面板、拓扑、图表、表格与指标层级一致。

差异（均属 R17 取消等比缩放的预期结果，如实记录）：

1. 取消整画布缩放的直接结果：2K 等大尺寸下文字等固定排版尺寸不放大，留白多于按比例缩放的原稿；但所有元素完整可见、可读，三栏比例与构图保持一致。这是 R17 明确要求的行为，而非缺陷。
2. 页头左侧按 R14 显示日期/星期/实时钟；右侧保留完整更新时间。
3. 源库条长沿用线性比例（原稿为平方根），数值较小时条更短。

### 4.3 零值页面（真实开发快照）

`r1-impl-real-zero-1920.png` / `r1-impl-real-zero-2560.png`

- 今日同步量为 `0`：左侧显示中性环「暂无今日数据」，无成功率数字。
- 累计同步量 `3279.27 万条`；四项规模 `接入机构 1 / 订阅表 9 / 探针 1 / 目标库 16`。
- 目标库由 API 返回 `16` 行，页面按可用高度仅显示完整整行（1080 显示 7 行，1440 显示 10 行），零值行保留；中栏「目标库数量」显示 `16`，与 API 总数一致。
- 当前小时 `12` 时 `count=0` 且保留当前标识；未来时段空位无柱。

### 4.4 目标库只显示完整整行、不滚动

- `overflowY = hidden`，`scrollHeight == clientHeight`（无内部滚动）。
- 样例数据 7 行在 1080/1440 均完整显示；真实 16 行在 1080 仅显示 7 行、1440 仅显示 10 行，超出部分省略。
- 表格区完整行容量：1080 为 7 行、最小布局 900 为 5 行，满足「不少于五个完整数据行」。

### 4.5 约 50 家机构循环滚动

`r1-impl-50-orgs-1920.png`

- 源库行数 `50`，`data-scrolling="true"`，`scrollHeight 1994 > clientHeight 460`。
- 1.5 秒内 `translateY` 由 `-65.33px` 推进至 `-107.8px`，确认循环滚动生效。

### 4.6 缩小到最小布局尺寸以下裁切

`r1-impl-shrink-1200x700.png`

- 视口 1200×700 时内容区保持 `1440×900`（最小布局），`transform: none`；`html.scrollWidth == clientWidth == 1200`，`body.overflow: hidden`。
- 截图显示右侧与底部被裁切、无滚动条，符合 R17。

### 4.7 全屏与退出

- 点击全屏：`document.fullscreenElement` 为真，按钮文本变「退出」。
- 无头 Chromium 下 `Esc` 未退出全屏（`fullscreenElement` 仍为真）——与上一任务一致，属无头环境限制；真实浏览器可用程序化「退出」验证状态同步。建议负责人在真实浏览器按 `Esc` 复核一次。

### 4.8 三栏铺满修复（本轮）

现象（负责人 1K 普通最大化实测）：页头几乎铺满，右栏两张图距屏幕右边仍有约 320px 空白。

**根因（浏览器实测，1920×947）**：`.ls-main` 网格本身正确（内容区 22–1898，宽 1876；三栏轨道 460 / 844 / 540，栏距 16、16），问题在**列容器到组件根节点这一级**：
- `.ls-col` 为 `display: flex`，其唯一子节点（组件根 `.lsr-container`）作为 flex 项是 `flex: 0 1 auto`，不会横向拉伸，宽度按内容收缩。
- 实测右栏轨道宽 571px，但 `.lsr-container` 只有 **271px**（左 1327），两张面板与 ECharts 画布同为 271 / 233px，内容右边界停在 1598，距屏幕右边 `1920 − 1598 = 322px`，与负责人所见一致。

**修复**：
1. `.ls-col` 由 `display: flex` 改为 `display: block`，组件根节点以 `width: auto` 铺满所在栏；布局不再按内容收缩，画布随容器重算（233 → 502px）。
2. 三栏轨道比例对齐原稿 `.main-grid: 460px 1fr 540px`（content 1876 时中栏恰为 844），用 `grid-template-columns: minmax(0,460fr) minmax(0,844fr) minmax(0,540fr)` 表达，随可用宽度等比铺满。

**修复前后边距（`getBoundingClientRect` 实测）**：

| 视口 | 左外边距 | 右外边距 | 栏距 1 / 2 | 三栏宽度 | 右栏两图左右边线 |
| --- | --- | --- | --- | --- | --- |
| 1K 1920×947 修复前 | 22 | 约 322（右栏内容止于 1598） | 16 / 16 | 441 / 832 / 571 | 1327–1598（271，未铺满） |
| 1K 1920×947 **修复后** | **22** | **22** | **16 / 16** | **460 / 844 / 540** | **1358–1898（540，共用边线）** |
| 2K 2560×1307 **修复后** | **22** | **22** | **16 / 16** | **620 / 1137 / 727** | **1811–2538（727，共用边线）** |

修复后左右外边距对称（22 / 22），两处栏距一致（16），右栏上下两图左右边线完全重合，三栏铺满页头下方可用宽度。1K 修复后整页截图：`r1-max-impl-1920x947-fixed.png`；2K：`r1-max-impl-2560x1307-fixed.png`。

### 4.9 四项细节修正（第三轮）

依据负责人对 1K 普通最大化预览的目测反馈，在保持已确认三栏布局的前提下修正四处可读性细节。改动仅前端展示，未触碰接口契约、统计口径、数据库、Kafka 或消费位点。

整页证据：`r1-fix-nonzero-1920x947.png`（1K 非零）、`r1-fix-zero-1920x947.png`（1K 全零）、`r1-fix-50orgs-1920x947.png`（1K 50 家）、`r1-fix-nonzero-2560x1307.png`（2K 非零）。

#### 4.9.1 全局采集链路（中栏上部）

- **根因**：原拓扑用一个 `viewBox="0 0 1600 360"` 且 `preserveAspectRatio="none"` 的 SVG 画管道/箭头，端点坐标写死（x≈355/620/980/1245）；三张节点图由响应式网格排布，二者坐标系不一致，箭头端点落在节点图内部而非间隙。同时节点行高被图片固有尺寸撑到 386px（1K）/535px（2K），远超可用区高度，被 `overflow:hidden` 裁掉下半部分，节点图形不完整。
- **修正**：改为「节点—箭头—节点—箭头—节点」五列网格，两条箭头各占一列独立间隙列，天然位于两节点之间；节点图改为 `max-height:100%; height:92%（中间 100%）; object-fit:contain`，网格行高锁定为可用区高度，节点按高度完整显示；标签移到独立下一行，不再与节点或底部指标卡重叠。
- **实测**（`getBoundingClientRect`）：
  - 1K：节点高 169 / 183 / 169，箭头列 714–821（在左节点右 697 与中间节点左 855 之间）、1019–1126（在中间节点右 985 与右节点左 1143 之间）。
  - 2K：节点高 361 / 392 / 361，箭头列 941–1089、1363–1511，均恰在相邻节点之间。
  - 两档 `nodesInside=true`、`linkBetween=true`；标签行 426–455（1K），底部指标卡自 461 起，无遮挡。

#### 4.9.2 接入机构监控（左栏）

- **根因**：行网格为 5 列，但错误橙点用 `v-if` 条件渲染；无错误点的行少一个子元素，机构名称自动落入第 2 列（8px 错误点列），被压成 8px 宽，几乎所有名称都被截断。
- **修正**：为名次/错误点/名称/条形/计数显式指定 `grid-column: 1..5`，条件渲染不再影响列位；名称列比例提为 `3fr`、条形 `0.85fr`，1K 名称可用宽度约 203px。
- **实测**（1K，24 家含一个刻意构造的 34 字超长名称）：除该超长名称外，其余 23 个普通名称 `scrollWidth == clientWidth`（203px）无截断；超长名称以省略号显示且带 `title` 悬停全名。
- **零值行与滚动**：零值机构正常显示（计数 0、条长 0）；50 家时 `scrollHeight 1994 > clientHeight 385`、`data-scrolling="true"`，1.3s 内 `translateY` 由 -80.7px 推进到 -127.4px；悬停可见行后 `data-paused="true"`、位移保持不变且显示提示框，移出后恢复。

#### 4.9.3 近 7 天趋势（右栏上）

- **根因**：峰值用 `symbol:'pin', symbolSize:44`，数值标签被限制在 pin 图形内部，长数字（如 1540万）被挤压截断成「540」。
- **修正**：峰值改为 10px 圆点标记 + 顶部自适应宽度气泡标签（`position:'top'`、暖色背景、`padding:[3,7]`、圆角），网格顶部留白由 30 提到 48 保证标签完整；峰值标签现完整显示「1540万」。
- **逐日核对**（同一非零样例，动画结束后悬停读取 ECharts tooltip）：12-04→0、12-05→0、12-06→0、12-07→1,200,000、12-08→15,400,000、12-09→9,293,000，与接口一致；柱与折线共用同一 `values = trend.map(count ?? 0)`，单元测试 `LargeScreenRight.spec.ts` 断言二者数组完全相等。
- **断线口径**：近 7 天不产生 `null` 点，缺失按既有口径取 0 连成实线；样例无断线，属真实数据而非渲染问题。

#### 4.9.4 今日分时趋势（右栏下）

- **整数刻度**：`yAxis.minInterval: 1`，零值/小计数场景刻度均为整数（全零为 0–1；小计数样例 0/2/4/6/8），无小数刻度。
- **当前小时为零可辨识**：横轴当前小时标签用状态绿着色，并在该小时画绿色虚线竖线；全零且当前小时（12 时）无柱时，仍可通过绿色「12时」标签与绿色虚线辨识当前位置。
- **未来时段**：保持 `null` 留空（样例 13–23 时无柱）。
- 证据：`r1-hourly-zero-current-zoom.png`、`r1-hourly-smallcount-zoom.png`。

## 5. 运行环境（供目测）

| 服务 | 监听 | PID | 说明 |
| --- | --- | --- | --- |
| 大屏展示后端 | `0.0.0.0:8080` | java `3423` | 未设置 `CDC_KAFKA_BOOTSTRAP_SERVERS`，启动即「暂停大屏 Kafka 消费」，不推进位点 |
| 前端开发服务 | `0.0.0.0:5173` | `3478`（npm 父进程 `3466`） | Vite，代理 `/api` → `127.0.0.1:8080` |

- 目测入口：**http://192.168.174.70:5173/large-screen**
- 外部核验：`curl --noproxy '*'` 访问页面与 `/api/large-screen/dashboard` 均返回 `200`；firewalld 已放行 `5173/tcp`。
- 停止命令：

```bash
kill 3423            # 后端
kill 3478 3466       # 前端
```

## 6. 约束与遗留

- 本任务仅前端修正；未修改接口契约、统计口径、数据库、ZooKeeper、Kafka 配置或消费位点；未执行 40/41/43，未重置位点。
- 未提交、未推送；代码、报告、证据均停留在待复审状态。
- 无头环境无法验证真实 `Esc` 退出，已如实标注，待负责人实际浏览器复核。
- 2K 下留白多于按比例缩放的原稿，属 R17 取消整画布缩放的预期结果，已如实说明。

## 证据精简说明（发布版）

按 LARGE-SCREEN-B-UI-001-PUBLISH 精简验收截图以控制仓库体积。本发布版随仓库保留下列代表性证据（相对本报告目录，链接有效）；其余过程性截图（多帧流光、修复前对照、2× 裁剪、缩放特写等）完整保留在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-B-UI-001-R4-20261214-144213/untracked/docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R1/`。

- [r1-max-impl-1920x947-fixed.png](evidence/r1-max-impl-1920x947-fixed.png)
- [r1-max-impl-2560x1307-fixed.png](evidence/r1-max-impl-2560x1307-fixed.png)
- [r1-fix-zero-1920x947.png](evidence/r1-fix-zero-1920x947.png)
- [r1-fix-nonzero-2560x1307.png](evidence/r1-fix-nonzero-2560x1307.png)
- [r1-fix-50orgs-1920x947.png](evidence/r1-fix-50orgs-1920x947.png)
