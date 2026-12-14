# LARGE-SCREEN-B-UI-001-R4 · 实施与自测报告

## 1. 任务与现场

- 任务编号：`LARGE-SCREEN-B-UI-001-R4`
- 提示词：`docs/features/large-screen/prompts/LARGE-SCREEN-B-UI-001-R4.md`（文档基线提交 `872a35c5ea33853febbf7b81b437420d93961ba4`）
- 目标：在保留现有三栏布局、拓扑节点大小/位置与机构截断方式的前提下，完成 R25～R28，并执行 A25～A28 定向验收、大屏定向测试与前端构建。
- 现状：主工作区保留 B、R1、R2、R3 全部未提交实现，本任务直接在其上继续开发；未覆盖工作区、未丢弃既有代码与证据。
- 本轮授权：实施与本地验证、`git fetch origin develop`。**未授权 Git 提交与推送**，本轮未执行任何暂存、提交或推送。

## 2. 环境预检

| 项 | 结果 |
|---|---|
| git | 2.47.3 |
| node / npm | v24.17.0 / 11.13.0 |
| branch | develop |
| 本地 HEAD | `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d` |
| origin/develop（已 fetch） | `872a35c5ea33853febbf7b81b437420d93961ba4`（文档基线提交） |
| 前端 dev server | vite PID 3289，监听 `0.0.0.0:5173` |
| 后端 | java PID 3157，监听 `0.0.0.0:8080`，无 `CDC_KAFKA_*` 环境变量（消费保持暂停） |

## 3. 变更文件清单（本任务涉及）

修改：

- `frontend/src/views/large-screen/LargeScreenTopoPipe.vue` —— 重写为覆盖整段拓扑舞台的单块 SVG 覆盖层，按节点可见净距 90% 绘制两段流光；箭头置于主体中段（0.25/0.5/0.75）均匀分布、收窄箭头体量；上下收拢/扩散辅助曲线加粗提亮（R25）。
- `frontend/src/views/large-screen/LargeScreenCenter.vue` —— 拓扑区改为「一处覆盖层 + 三节点网格」结构，三节点显式列位；图像容器提升为 `z-index:2` 使节点位于流光之上；移除已废弃的 R3 窄列连线规则（R25）。
- `frontend/src/views/large-screen/LargeScreenRight.vue` —— 分时零值态整条纵轴隐藏、中央文案加不透明遮罩（R26）；七日纵轴固定整数万、峰值「…万」，分时纵轴整数万优先/小流量自适应（R27）。
- `frontend/src/views/large-screen/LargeScreenPage.vue` —— 页头按方案 A 重排为「日期 · 星期 · 分隔线 · 时间」并调整字号/配色/等宽数字（R28）。
- `frontend/src/views/large-screen/theme.ts` —— 调色板新增不透明 `bgPanelSolid`，供零值遮罩使用（R26）。
- `frontend/src/views/large-screen/format.ts` —— 新增 `formatWanTick`、`hourlyAxis`、`sevenDayAxis`（R27）；保留既有 `formatWan/formatWanAxis/formatRaw`。
- 定向测试补充：`format.spec.ts`、`LargeScreenRight.spec.ts`、`LargeScreenPage.spec.ts`（R25～R28）。
- `docs/features/large-screen/README.md` —— 在原 B 版登记表新增 R4 行（保留既有 B/R1/R2/R3 登记）。

本任务交付材料：

- `docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R4/REPORT.md`（本文件）与 `evidence/`。

> 说明：B/R1/R2/R3 的未提交改动与 `frontend/src/assets/large-screen/b/`、`theme.ts`、`LargeScreenPanel.vue` 等仍属既有工作区，本轮未回退。完整 `git status --short` 见 §11。

## 4. 实施要点

- **R25 全息流光**：拓扑区由「每侧固定在窄列内的连线」改为覆盖整个舞台的单块 SVG。运行时用离屏 canvas 取三张节点图的 alpha 包围盒，算出各节点*可见主体*的左右边缘，两段管道按相邻节点可见净距的 90% 绘制（两端各内缩 5%）。渐变光带 12px；中央流动虚线 3px（1.2s）；上下两条收拢（左）/扩散（右）辅助曲线 1.8px、透明度 0.7（更明显）；三枚箭头置于主体中段 0.25/0.5/0.75 均匀分布、箭头宽 `clamp(6, 12%长度, 11)`，避开两端节点光晕与流光点起点，消除「管道过短 / 箭头集中 / 辅助曲线不明显 / 孤立箭头」。1.7s 循环流光点贯穿整段。**拓扑三节点元素矩形（尺寸与位置）与 R3 完全一致**（见 §5）。
- **R26 分时零值**：整日零同步时整条纵轴 `show:false`，横向分割线随之消失；保留 24 点位时间轴、当前小时绿色虚线竖线与顶部「NN时」标注。中央文案「今日暂无同步数据」加不透明面板底色（各主题 `bgPanelSolid`）+ 约 10px 横向内边距作为遮罩，z 置顶，使当前小时绿色虚线在文字处断开、不穿过文字（真实环境当前小时=13 时为原复现场景）。非零态恢复纵轴与网格。
- **R27 纵轴万条**：七日纵轴固定整数万台阶（`1/2/3/5×10^k` 万，目标约 5 段），真实数据得 `0,300,600,900,1,200,1,500,1,800`；峰值气泡显示 `formatWan(值)+'万'`（如 `1,546.65万`、`0.80万`），小数据（<1 万条）固定 `0..1 万`、仅显示 `0`、`1`。分时纵轴整数万优先，小流量自适应精度（台阶取 `1/2/5×10^n` 条），最小 1 条=0.0001 万，最多 4 位小数并去尾零；柱高与悬浮提示始终用原始条数。
- **R28 页头方案 A**：顺序改为「日期 · 星期 · 分隔线 · 时间」；日期 18px/500 `#f2f8ff`，星期 16px `#7195bf` 灰蓝，1px×16px 低亮青色分隔线，时间 22px/500 柔和青色；统一基线、`tabular-nums` 等宽数字，整组垂直居中并上移与装饰线留出 ≥6px 净空；标题严格屏幕水平居中；秒级刷新不引起位移抖动。

## 5. 拓扑链路覆盖测量（A25）

> 浏览器自动化以 `1920×947`、`2560×1307` 两个视口模拟 1K、2K 普通最大化。净距＝相邻节点可见主体边缘之间的距离（alpha 包围盒换算 `object-fit: contain` 实际绘制尺寸）。

| 视口 | 段 | 节点可见净距 | R3 管道宽（占比） | R4 管道宽（占比） | 覆盖提升 |
|---|---|---|---|---|---|
| 1920×947 | 左→中 | 90.3px | 44.0px（48.7%） | 81.3px（90.0%） | +37.3px |
| 1920×947 | 中→右 | 90.3px | 44.0px（48.7%） | 81.3px（90.0%） | +37.3px |
| 2560×1307 | 左→中 | 76.9px | 54.3px（70.6%） | 69.2px（90.0%） | +14.9px |
| 2560×1307 | 中→右 | 76.5px | 54.3px（71.0%） | 68.8px（89.9%） | +14.5px |

三节点元素矩形（前后一致，证明「保留节点大小和位置」）：

| 视口 | 左 rect(x,w,h) | 中 rect(x,w,h) | 右 rect(x,w,h) |
|---|---|---|---|
| 1920×947 | 524.5 / 223.3 / 255.3 | 826.7 / 186.5 / 255.3 | 1092.5 / 222.7 / 255.3 |
| 2560×1307 | 682.6 / 313.5 / 467.7 | 1055.2 / 341.7 / 467.7 | 1456.0 / 313.5 / 467.7 |

原始数据见 `evidence/measure/before-measurements.json`、`after-measurements.json`。

## 6. 验收结果 A25～A28

数据来源标注：**真实零值**＝当前开发环境只读接口快照（今日同步量为 0，当前小时=13，`dataUpdateTime=2026-12-10 12:13:08`）；**模拟**＝隔离浏览器路由响应（`r27mock-*`，仅用于非零/小流量/大流量/小数据样例，已标明）。

| 编号 | 结果 | 证据与要点 |
|---|---|---|
| A25 | PASS | 两段管道均覆盖节点可见净距的 90%（1K 81.3px / 90.3px，2K 69.2px、68.8px / 76.9px、76.5px），较 R3 显著加长；三枚箭头在主体中段 0.25/0.5/0.75 均匀分布、无孤立箭头；收拢/扩散辅助曲线清晰；1.7s 流光点贯穿全程（8 帧≥2 周期）。三节点矩形前后完全一致。证据：`evidence/real-zero/{before,after}-{1k,2k}-topology.png`、`zoom-{1k,2k}-{left,right}pipe.png`、`evidence/pipe-cycle/pipe-cycle-{1k,2k}-f0..7.png`。 |
| A26 | PASS | 真实零值（当前 13 时）：纵轴与横向分割线整体隐藏；24 点位时间轴、当前小时绿虚线竖线及顶部「13时」标注保留；中央「今日暂无同步数据」带不透明遮罩，绿色虚线在文字处断开、未穿字。证据：`evidence/r26-zero/r26-{1k,2k}-hourly.png`。 |
| A27 | PASS | 七日纵轴固定整数万 `0,300,600,900,1,200…`（真实数据 0～1,800 万）；峰值气泡 `1,546.65万`；大流量分时 `0,100,…,500` 整数万、2 万样例 `0,0.5,1,1.5,2`、小流量 `0,0.2,…,1`；小数据七日 `0,1`、峰值 `0.80万`。证据：`evidence/r27-axis/r27real-1k-chart0.png`、`r27mock-hourly{2w,small,large}-chart1.png`、`r27mock-7dsmall-chart0.png`；单元测试见 §7。 |
| A28 | PASS | 页头顺序「2026-12-14 周一 ｜ 13:37:xx」；实测日期 18px/500 `rgb(242,248,255)`、星期 16px `rgb(113,149,191)`、分隔线 1×16px、时间 22px/500 `rgb(0,229,255)`；标题中心与屏幕中心重合（960=960 / 1280=1280）；连续 3 次秒跳时钟左缘 x 恒为 225.63（无抖动）。证据：`evidence/real-zero/r28-{1k,2k}-header-left.png`、`after-{1k,2k}-header.png`。 |

## 7. 测试与构建

- 定向测试：`npx vitest run src/views/large-screen` → **5 个文件、51 个用例全部通过**（Right 9 / Left 13 / Page 13 / Center 3 / format 13）。较 R3 新增 10 例（R26 遮罩与隐藏纵轴、R27 七日整数万/峰值「万」/分时自适应与小数据、R28 页头顺序、`formatWanTick/hourlyAxis/sevenDayAxis`）。
- 前端构建：`npm run build` → **成功**（约 16.9s；仅存在既有 chunk-size 警告，与本任务无关）。
- 本轮仅运行大屏相关测试，未运行全量套件。R3 受影响行为已复测：机构名称截断与横条长度未改动（Left.vue 未改）；分时零值文案改为带遮罩版本（R26）；四面板「单位：万条」保留，今日同步概况仍用精确整数。

## 8. 未达目标逐项说明

- 无未达目标项。A25～A28 均达成。
- 说明：分时纵轴在 R27 改为「整数万优先、自适应精度」后，取代了 R24 的固定 2/3/4 位小数刻度（`formatWanAxis` 函数保留但右栏不再调用，其单测仍通过）；这是 R27 的预期行为变更，非回归。

## 9. 服务与访问

- 后端：`java -jar … --server.port=8080 --server.address=0.0.0.0`，PID **3157**，监听 `0.0.0.0:8080`。
- 前端：`vite --host 0.0.0.0 --port 5173`，PID **3289**，监听 `0.0.0.0:5173`。
- 访问 URL：**http://192.168.174.70:5173/large-screen**
- 本机核验：`127.0.0.1:5173/large-screen` 与 `/api/large-screen/dashboard` 均 200（`curl --noproxy '*'`）。用户侧网络可达性未在浏览器端实测，请负责人在 Windows 侧打开确认。
- 停止命令：`kill 3289 3157`（或分别停止前端/后端）。未启动 5201 端口。

## 10. 数据库 / ZooKeeper / Kafka 写状态

- 数据库：仅只读查询，无 DML/DDL，`database_write_status=NOT_REQUESTED`。
- ZooKeeper：只读，无写操作。
- Kafka：大屏消费保持**暂停**（后端进程无 `CDC_KAFKA_*` 环境变量，已核验 `/proc/3157/environ`）；本轮未修改消费代码/配置、未启动真实消费、未改 Topic、未重置位点、未执行 40/41/43 脚本。真实零值预览环境保持不变。

## 11. Git 现场（只读记录）

- 分支 `develop`，HEAD `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`，origin/develop `872a35c5ea33853febbf7b81b437420d93961ba4`。
- 工作区保留 B/R1/R2/R3/R4 全部未提交改动（M/?? 混合，见 §3）。**本轮未暂存、未提交、未推送**，亦未 reset/clean/stash/checkout 覆盖既有修改。
- 已清理本轮产生的临时截图脚本（`frontend/*.cjs`），未留在工作区。

## 12. 待负责人目测项

1. 1K、2K 下两段流光相对节点的长度、三箭头分布与收拢/扩散辅助曲线的整体动态观感（对照全息箭头版 B 原稿）。
2. 分时真实零值下绿色虚线在「今日暂无同步数据」处断开的效果（当前小时=13）。
3. 七日纵轴整数万刻度与峰值「1,546.65万」、分时纵轴大/小流量自适应刻度的可读性。
4. 页头「日期 · 星期 ｜ 时间」的排列、字号配色与相对装饰线的净空。

## 13. 证据索引

> 下列为原始全量证据索引；发布版按文末〈证据精简说明（发布版）〉仅随仓库保留代表性证据，其余完整保留于仓库外备份。

- 真实零值整屏：`evidence/real-zero/{before,after}-{1k,2k}-full.png`。
- 节点前后等比例：`evidence/real-zero/{before,after}-{1k,2k}-topology.png`；管道特写：`zoom-{1k,2k}-{left,right}pipe.png`。
- 流光多帧（≥2 周期）：`evidence/pipe-cycle/pipe-cycle-{1k,2k}-f0..7.png`。
- 右栏分时零值：`evidence/r26-zero/r26-{1k,2k}-hourly.png`；前后右栏整屏：`evidence/real-zero/{before,after}-{1k,2k}-right.png`。
- 纵轴样例：`evidence/r27-axis/r27real-1k-chart0.png`、`r27mock-hourly{2w,small,large}-chart1.png`、`r27mock-7dsmall-chart0.png`。
- 页头：`evidence/real-zero/r28-{1k,2k}-header-left.png`、`after-{1k,2k}-header.png`。
- 测量：`evidence/measure/{before,after}-measurements.json`。

---

# 补充修订（R4-补充：峰值标签边界避让 + 趋势图单位左对齐）

## 14. 任务与授权

- 编号：`LARGE-SCREEN-B-UI-001-R4`（补充修订，承接第一轮 R4 未提交实现）。
- 背景：项目负责人已完成 R4 第一轮 Windows 视觉复核，整体布局、拓扑节点、流光动画、日期时间、零值状态与计量规则均保留；本轮仅调整两项视觉细节。
- 授权：本地实施、验证与报告补充。**未授权 Git 提交及推送**，本轮未暂存、未提交、未推送。
- Kafka 消费保持暂停；未执行数据库写入、Kafka 操作、ZooKeeper 写入；未执行 40/41/43 脚本。

## 15. R4-补充01：近 7 天趋势峰值标签动态边界避让

### 15.1 实现方式

- 新增纯函数 `frontend/src/views/large-screen/peakLabel.ts`：`computePeakLabelDx(peakX, plotLeft, plotRight, labelWidth, clear=12)`。默认以峰值数据点为水平中心；当中心布局侵入绘图区左右边界时返回水平像素偏移（正=右移、负=左移、0=居中），优先保证贴近纵轴一侧的净距。
- `LargeScreenRight.vue` 在趋势图渲染后调用 `applyPeakLabelOffset()`：
  - 以 `chart.convertToPixel({xAxisIndex:0}, 0/1/n-1)` 取分类轴首/次/末类别中心，据「中心等距、半带宽」还原实际绘图区 `plotLeft/plotRight` 与峰值 `peakX`；
  - 用 canvas `measureText`（字体 `700 12px`，加 label 水平 padding 14px）实测标签宽度；
  - 以 `clear=12px` 计算偏移，0.5px 取整后通过 `setOption({series:[{},{markPoint:{label:{offset:[dx,0]}}}]})` 局部更新（保留黄色气泡、黑色文字、千分位两位小数及「万」后缀的 formatter，不修改统计值、不隐藏标签、不压缩绘图区、不缩小字号）；
  - 幂等守卫 `lastPeakDx` 避免重复 setOption。
- 重算时机：初始化、窗口尺寸变化、全屏切换（触发 window resize）、数据/主题刷新（`watch`）后均重新计算。首次/末日峰值分别右移/左移，中间日期默认居中但仍执行边界检查。

### 15.2 实测净距（真实环境与隔离 mock）

> 视口：1K=1920×947，2K=2560×1307（`deviceScaleFactor=1`，canvas 像素=CSS 像素）。净距基于 canvas 像素扫描：黄色气泡左/右缘 vs 纵轴刻度文字（textSub 色）最右缘；绘图区边界由 `convertToPixel` 还原。原始数据见 `evidence/supplement/measure/supplement-measurements.json`。

| 场景 | 峰值位置 | 标签宽 | plotLeft | 标签左缘 | 与刻度净距 | 留白(plotLeft侧) | 在绘图区内 |
|---|---|---|---|---|---|---|---|
| 真实 1K「修正前」* | 第 1 天 | 73 | 52 | 46 | **3.0px** | **-6.0px** | 否 |
| 真实 1K「修正后」 | 第 1 天 | 72 | 52 | 64 | **21.0px** | **12.0px** | 是 |
| 真实 2K「修正前」* | 第 1 天 | 72 | 52 | 60 | 17.0px | 8.0px | 是 |
| 真实 2K「修正后」 | 第 1 天 | 72 | 52 | 64 | **21.0px** | **12.0px** | 是 |
| mock 第 1 天 | 第 1 天 | 72 | 52 | 64 | 21.0px | 12.0px | 是 |
| mock 第 4 天 | 第 4 天（居中） | 73 | 52 | 232 | 189.0px | 180.0px | 是 |
| mock 第 7 天 | 第 7 天 | 72 | 52 | 401 | 358.0px | 右缘留白 13.0px | 是 |
| mock 长标签 98,765.43万 | 第 1 天 | 79 | 65.4 | 77 | 21.0px | 11.6px | 是 |
| mock 刷新后换峰 | 4→1 | — | 52 | 232→64 | 189→21 | 180→12 | 是 |

\* 「修正前」为在真实首日峰值上临时把 `offset` 归零，模拟旧版居中效果，用于前后对比（非线上行为）。

结论：修正前 1K 下标签左缘越过绘图区（-6px）且与「1,800」刻度仅 3px；修正后 1K/2K 均保持绘图区内侧 12px、与刻度文字约 20px 净距，满足「≥8px、建议 12px」，标签完整、不越界、不被裁切。末日在右缘保留 13px，长标签（第 1 天）仍保持 11.6px 且 21px 刻度净距。刷新由第 4 天峰值切换为第 1 天后标签位置自动重算。

## 16. R4-补充02：右栏两张趋势图单位移至左上角

- `LargeScreenPanel.vue` 新增 `unitAlign?: 'left' | 'right'`（默认 `right`）；新增 `.bsp-panel-unit.unit-left { left:22px; right:auto; }`，垂直位置/字号(13px)/字重(500)/颜色延续原样式；标题仍居中、梯形与两侧斜杠装饰不变。
- `LargeScreenRight.vue` 两面板（近 7 天同步量趋势、今日同步量分时趋势）改 `unit-align="left"`；单位随面板渲染一次，无重复。

实测（`evidence/supplement/.../supplement-measurements.json`）：

| 视口 | 面板宽 | 单位左缘(相对 header) | 单位宽 | 与左斜杠净距 | 对齐 |
|---|---|---|---|---|---|
| 1K | 540 | 22px | 67.5 | 9.5px | 左上 |
| 2K | 727.4 | 22px | 67.5 | 44px | 左上 |

两张图单位左边距、字号、字重、垂直位置一致；与纵轴刻度区域同处左侧、无重叠；今日分时全零、纵轴隐藏时左上角「单位：万条」仍显示。其他面板不变：接入机构监控（左栏）、今日目标库同步量（中栏）仍为右上角（实测 `leftAligned=false`）；全局采集链路数值右侧不变。

## 17. 测试与构建

- 定向测试：`npx vitest run src/views/large-screen` → **6 个文件、61 个用例全部通过**（Right 14 / Left 13 / Page 13 / Center 3 / format 13 / peakLabel 5）。较第一轮新增 10 例：`peakLabel.spec.ts` 5 例（首/末/中/过宽标签/非法几何），Right 新增 5 例（单位左对齐、首日右移、末日左移、中间居中、刷新换峰重算）；Page 的 echarts mock 增补 `convertToPixel` 以适配新逻辑。
- 前端构建：`npm run build` → **成功**（约 14.9s；仅既有 chunk-size 警告，与本任务无关）。
- 本轮仅运行大屏相关测试，未运行全量套件。

## 18. 本轮变更文件清单

修改：
- `frontend/src/views/large-screen/LargeScreenPanel.vue`（`unitAlign` prop + `unit-left` 样式）
- `frontend/src/views/large-screen/LargeScreenRight.vue`（峰值标签避让逻辑；两面板 `unit-align="left"`）
- `frontend/src/views/large-screen/LargeScreenRight.spec.ts`（R4-补充用例 + canvas 测量桩 + `convertToPixel` mock）
- `frontend/src/views/large-screen/LargeScreenPage.spec.ts`（echarts mock 增补 `convertToPixel`）
- `docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R4/REPORT.md`（本节）

新增：
- `frontend/src/views/large-screen/peakLabel.ts`
- `frontend/src/views/large-screen/peakLabel.spec.ts`
- `evidence/supplement/**`（real/mock/measure，共 19 个文件，约 2.6MB）

## 19. 服务与访问

- 后端：`java -jar … --server.port=8080 --server.address=0.0.0.0`，PID **3157**，监听 `0.0.0.0:8080`。
- 前端：`vite --host 0.0.0.0 --port 5173`，PID **3289**，监听 `0.0.0.0:5173`。
- 访问 URL：**http://192.168.174.70:5173/large-screen**（保持运行，等待最终目测）。停止命令：`kill 3289 3157`。

## 20. Git 现场与安全状态（只读记录）

- 分支 `develop`，HEAD `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`，origin/develop（已 fetch）`872a35c5ea33853febbf7b81b437420d93961ba4`。
- 工作区保留 B/R1/R2/R3/R4/补充 全部未提交改动；**本轮未暂存、未提交、未推送**，未 reset/clean/stash/checkout。
- 数据库 `database_write_status=NOT_REQUESTED`；ZooKeeper 只读；Kafka 消费保持暂停（后端无 `CDC_KAFKA_*`）。

## 21. 证据索引（补充）

> 下列为原始全量证据索引；发布版按文末〈证据精简说明（发布版）〉仅随仓库保留代表性证据，其余完整保留于仓库外备份。

- 真实 1K/2K：`evidence/supplement/real/{1k,2k}-full.png`、`-right.png`、`-trend.png`、`-header-trend.png`、`-header-hourly.png`。
- 峰值标签修正前后对比（7 日图）：`evidence/supplement/real/{1k,2k}-trend-before.png`（居中旧态）vs `.../1k-trend.png`（修正后）。
- 首/中/末日峰值与长标签：`evidence/supplement/mock/{first,middle,last,long}-trend.png`。
- 刷新换峰（复用首/中峰值图，去重后各保留一份）：`evidence/supplement/mock/middle-trend.png`（刷新前＝中间峰值）、`first-trend.png`（刷新后＝首日峰值）。
- 测量原始数据：`evidence/supplement/measure/supplement-measurements.json`。

## 22. 负责人零值页面视觉验收记录（2026-12-14）

- 验收时间：2026-12-14（CST）。
- 验收环境：Windows、1K 分辨率、Chrome、普通最大化窗口。
- 验收范围：全息箭头版 B 初版及 R1、R2、R3、R4、R4 补充修订的**零值页面**视觉表现。
- 验收结论：**零值页面视觉验收通过**。
- 页面名称：负责人确认为「数据同步观测中心」。
- 未覆盖项（待后续）：真实非零数据端到端、Kafka SASL 认证适配、正式功能验收与基线收口。
- 说明：本条仅记录零值页面的视觉验收结论，**不代表整个功能正式验收完成**；正式验收与基线收口另行执行。

## 证据精简说明（发布版）

按 LARGE-SCREEN-B-UI-001-PUBLISH 精简验收截图以控制仓库体积。本发布版随仓库保留下列代表性证据（相对本报告目录，链接有效）；其余过程性截图（多帧流光、修复前对照、2× 裁剪、缩放特写等）完整保留在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-B-UI-001-R4-20261214-144213/untracked/docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R4/`。

- [after-1k-full.png](evidence/real-zero/after-1k-full.png)
- [after-2k-full.png](evidence/real-zero/after-2k-full.png)
- [pipe-cycle-1k-f0.png](evidence/pipe-cycle/pipe-cycle-1k-f0.png)
- [r26-1k-hourly.png](evidence/r26-zero/r26-1k-hourly.png)
- [r28-1k-header-left.png](evidence/real-zero/r28-1k-header-left.png)
- [1k-trend-before.png](evidence/supplement/real/1k-trend-before.png)
- [1k-trend.png](evidence/supplement/real/1k-trend.png)
- [first-trend.png](evidence/supplement/mock/first-trend.png)
- [middle-trend.png](evidence/supplement/mock/middle-trend.png)
- [last-trend.png](evidence/supplement/mock/last-trend.png)
