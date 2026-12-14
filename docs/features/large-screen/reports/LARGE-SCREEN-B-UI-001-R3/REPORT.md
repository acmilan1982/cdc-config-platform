# LARGE-SCREEN-B-UI-001-R3 · 实施与自测报告

## 1. 任务与现场

- 任务编号：`LARGE-SCREEN-B-UI-001-R3`
- 提示词：`docs/features/large-screen/prompts/LARGE-SCREEN-B-UI-001-R3.md`（文档基线提交 `3beb7d227c3e4eac1a62a4eab71f86d573e71672`）
- 目标：在保留现有三栏布局与交互的前提下，完成 R19～R24，并执行 A19～A24 定向验收、大屏定向测试与前端构建。
- 现状：主工作区保留 B、R1、R2 全部未提交实现，本任务直接在其上继续开发；未覆盖工作区、未丢弃既有代码与证据。
- 本轮授权：实施与本地验证、`git fetch origin develop`。**未授权 Git 提交与推送**，本轮未执行任何暂存、提交或推送。

## 2. 环境预检

| 项 | 结果 |
|---|---|
| git | 2.47.3 |
| node / npm | v24.17.0 / 11.13.0 |
| java（任务类型为前端，仅供参考） | 1.8.0_202 |
| maven | 3.8.8 |
| 分支 | develop |
| 本地 HEAD | `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d` |
| origin/develop（已 fetch） | `3beb7d227c3e4eac1a62a4eab71f86d573e71672`（文档基线提交） |

文档基线通过 `git show <提交>:<路径>` 只读读取；未合并、未拉取 origin 的代码变更。

## 3. 变更文件清单（本任务涉及）

新增：

- `frontend/src/views/large-screen/format.ts` —— 万条格式化公共函数（`formatWan` / `formatWanAxis` / `formatRaw`，R24）。
- `frontend/src/views/large-screen/format.spec.ts` —— A24 临界值、整数半进位、纵轴精度单元测试。
- `frontend/src/views/large-screen/LargeScreenTopoPipe.vue` —— 拓扑双段流光 SVG 组件（R20）。

修改：

- `frontend/src/views/large-screen/LargeScreenCenter.vue` —— 拓扑节点放大与五列网格调参（R19）、流光接入（R20）、目标库表万条与单位（R24）、概况指标万条（R24）。
- `frontend/src/views/large-screen/LargeScreenLeft.vue` —— 名称限宽、横条扩展、中性环提亮、今日同步概况精确整数、悬停精确整数（R21/R22/R24）。
- `frontend/src/views/large-screen/LargeScreenRight.vue` —— 分时零值文案、纵轴精度、峰值与提示万条化（R23/R24）。
- `frontend/src/views/large-screen/LargeScreenPage.vue` —— 向右侧传入 `today-zero`（R23）。
- `frontend/src/views/large-screen/LargeScreenPanel.vue` —— 面板标题右侧「单位」插槽（R24）。
- `frontend/src/views/large-screen/LargeScreenCenter.spec.ts` / `LargeScreenLeft.spec.ts` / `LargeScreenRight.spec.ts` / `LargeScreenPage.spec.ts` —— 定向测试补充（R19～R24）。
- `docs/features/large-screen/README.md` —— 在原 B 版登记表新增 R3 行（保留既有 B/R1/R2 登记）。

本任务交付材料：

- `docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R3/REPORT.md`（本文件）与 `evidence/`。

> 说明：B/R1/R2 的未提交改动与 `frontend/src/assets/large-screen/b/`、`theme.ts`、`LargeScreenPanel.vue` 等仍属既有工作区，本轮未回退。完整 `git status --short` 见 §11。

## 4. 实施要点

- **R19 拓扑节点放大**：拓扑区改为「图像铺满整段 + 名称绝对定位叠底」，收紧名称与节点间距，把腾出的行高让给可见主体；五列网格收紧连线列宽（`clamp(44px,5%,100px)`）、中间节点列 `1.12fr`。1K 受高度约束、2K 受宽度约束，分别调参达到放大约 26%。
- **R20 双段流光**：`LargeScreenTopoPipe.vue` 以 SVG 还原原稿链路——渐变光带（10px、透明度 0.22/0.24）、中央 2.5px 流动虚线（1.2s）、上下两条收拢/扩散辅助曲线（1.4px）、三枚箭头（0.85/0.95/1）、1.7s 循环流光点；用 CSS 变量取色，配色切换与全屏恢复后自动重着色。
- **R21 机构名称与横条**：名称列限宽省略（含 `title` 完整名称），横条轨道扩宽；目标库表按可见整行截取、表内无滚动，总数取接入目标库总数。
- **R22/R23 零值**：中性环提亮（双环更亮）、「暂无今日数据」加大加亮度；分时图今日为零时中央显示「今日暂无同步数据」、弱化/隐藏纵轴刻度，保留时间轴与当前小时竖线顶部标注、未来留空。
- **R24 万条换算**：新增 `format.ts`，四面板统一「单位：万条」；零为 `0.00`，1～99 为 `＜0.01`（全角），其余整数半进位、两位小数、千分位；今日同步概况（成功率/成功量/错误量/出错机构数）保留精确整数；悬停与 `title` 显示原始整数条数；纵轴按量级自适应精度。

## 5. 节点可见主体尺寸测量（A19）

> 浏览器自动化以 `1920×947`、`2560×1307` 两个视口模拟 1K、2K 普通最大化。可见主体按图像 alpha 包围盒换算 `object-fit: contain` 实际绘制尺寸（非元素框）。

| 视口 | 节点 | 容器(宽×高) | 可见主体 前(R2) | 可见主体 后(R3) | 宽增长 | 面积增长 |
|---|---|---|---|---|---|---|
| 1920×947 | 左(源端机构) | 223.3×255.3 | 166.3×189.5 | 209.5×238.7 | +26.0% | +58.7% |
| 1920×947 | 中(采集节点) | 186.5×255.3 | 141×189.7 | 177.6×239 | +26.0% | +58.7% |
| 1920×947 | 右(目标库集群) | 222.7×255.3 | 166.3×189.1 | 209.5×238.1 | +26.0% | +58.6% |
| 2560×1307 | 左(源端机构) | 313.5×467.7 | 231.9×264.2 | 294.2×335.2 | +26.9% | +61.0% |
| 2560×1307 | 中(采集节点) | 341.7×467.7 | 263.6×354.6 | 325.4×437.8 | +23.4% | +52.4% |
| 2560×1307 | 右(目标库集群) | 313.5×467.7 | 232.6×264.4 | 295×335.3 | +26.8% | +60.8% |

名称与横条宽度（左侧「接入机构监控」行）：

| 视口 | 名称列宽 | 横条轨道宽 | 计数列宽 |
|---|---|---|---|
| 1920×947 | 144 | 114 | 74 |
| 2560×1307 | 190 | 222 | 80 |

原始数据见 `evidence/measure/before-measurements.json`、`after-measurements.json`，汇总见 `evidence/measure/NODE-MEASUREMENTS.md`。

## 6. 验收结果 A19～A24

数据来源标注：**真实零值**＝当前开发环境只读接口快照（今日同步量为 0）；**模拟**＝隔离浏览器路由响应（`mock-1k-*`，仅用于小流量/长名称/错误/临界样例，已标明）。

| 编号 | 结果 | 证据与要点 |
|---|---|---|
| A19 | PASS（含说明） | 1K 三节点均 +26.0%（区间 25%～35%）；2K 两侧 +26.8%/+26.9%、中央 +23.4%。名称省略不裁切、箭头与卡片互不遮挡。中央节点 2K 未达 25%，见 §8。证据：`real-zero/before-1k-topology-*`、`after-1k-topology-*`、`before-2k-topology-*`、`after-2k-topology-*`、整屏截图。 |
| A20 | PASS | 对照原稿：两段渐变光带、中央虚线、收拢/扩散曲线、三箭头、流光点连续向右；三帧多帧截图可见光点位移。配色切换经 CSS 变量重着色。证据：`real-zero/after-1k-pipe-f0..2-*`、`after-2k-pipe-f0..2-*`。 |
| A21 | PASS | 名称限宽省略、横条扩展：1K 名称 144/横条 114，2K 名称 190/横条 222。模拟长名截断并悬停显示完整名称与精确整数；错误行橙点；横条按当日最大值线性缩放（最大行满格、其余成比例）；目标库表整行截取、无滚动、总数取 16。证据：`mock/mock-1k-left-*`、`mock-1k-left-hover-*`、`mock-1k-center-*`。 |
| A22 | PASS | 真实零值：中性环提亮、「暂无今日数据」可读。模拟 成功 12,345 / 错误 1 / 出错机构 1 显示精确整数。证据：`real-zero/after-1k-left-*`、`mock/mock-1k-left-*`。 |
| A23 | PASS | 真实零值：分时图中央「今日暂无同步数据」、保留时间轴与当前小时竖线顶部标注、未来留空。当前小时取 0/10/13 等由右侧单元测试覆盖（含零值、顶部标注、未来 null）。证据：`real-zero/after-1k-right-*`、`after-2k-right-*`；`LargeScreenRight.spec.ts`。 |
| A24 | PASS | 0/1/49/50/99/100/149/150/15,466,500/32,792,690 条分别显示 0.00／＜0.01／＜0.01／＜0.01／＜0.01／0.01／0.01／0.02／1,546.65／3,279.27（`format.spec.ts` 全部通过，模拟页实际渲染一致）。10/30/80 条纵轴刻度 0.0010/0.0030/0.0080 可区分。四面板「单位：万条」，悬停与 `title` 精确整数。证据：`evidence/measure/mock-checks.json`（含全部 `title` 与行计数）、`mock/mock-1k-*`。 |

mock-checks 关键项：`units` 四项均为「单位：万条」；hero `title` 为「12,346 条」「32,792,690 条」；目标库单元格 `title` 为「15,466,500 条」「80 条」「2 条」「82 条」「150 条」「0 条」；S1 悬停 `source-tip` 为「…同步量：82 条 成功量：80 条 错误量：2 条」。

## 7. 测试与构建

- 定向测试：`npx vitest run src/views/large-screen` → **5 个文件、41 个用例全部通过**（Right 7 / Left 13 / Page 12 / Center 3 / format 6）。
- 前端构建：`npm run build` → **成功**（约 12.8s；仅存在既有 chunk-size 警告，与本任务无关）。
- 本轮仅运行大屏相关测试，未运行全量套件。

## 8. 未达目标逐项说明

- **A19 / R19 · 2K 中央节点放大 +23.4%（低于 25%）**：2K 下拓扑区高度约 467.7px 为固定值，中央节点为宽高比较大的主体，加宽列后即触达「高度上限」（`object-fit: contain` 以高度封顶），继续加宽只会压缩两侧而不增加中央可见主体。两侧节点为宽度约束，已达 +26.8%/+26.9%。中央节点为三节点中绝对值最大者，1K 下亦达 +26.0%。如需 2K 中央节点 ≥25%，需增大拓扑区高度（会影响中栏纵向布局与卡片/指标卡空间），超出本轮「保留三栏布局」范围，留待负责人评估。
- 其余 A19～A24 各项均达成；无其他未达目标项。

## 9. 服务与访问

- 后端：`java -jar … --server.port=8080 --server.address=0.0.0.0`，PID **3157**，监听 `0.0.0.0:8080`。
- 前端：`vite --host 0.0.0.0 --port 5173`，PID **3289**，监听 `0.0.0.0:5173`。
- 访问 URL：**http://192.168.174.70:5173/large-screen**
- 本机与服务器侧核验：`192.168.174.70:5173/large-screen` → 200；`192.168.174.70:8080/api/large-screen/dashboard` → 200。用户侧网络可达性未在浏览器端实测，请负责人在 Windows 侧打开确认。
- 停止命令：`kill 3289 3157`（或分别停止前端/后端）。
- 未启动 5201 端口。

## 10. 数据库 / ZooKeeper / Kafka 写状态

- 数据库：仅只读查询，无 DML/DDL，`database_write_status=NOT_REQUESTED`。
- ZooKeeper：只读，无写操作。
- Kafka：大屏消费保持**暂停**（后端进程无 `CDC_KAFKA_*` 环境变量）；本轮未修改消费代码/配置、未启动真实消费、未改 Topic、未重置位点、未执行 40/41/43 脚本。

## 11. Git 现场（只读记录）

- 分支 `develop`，HEAD `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`，origin/develop `3beb7d227c3e4eac1a62a4eab71f86d573e71672`。
- 工作区保留 B/R1/R2/R3 全部未提交改动（M/?? 混合，见 §3）。**本轮未暂存、未提交、未推送**，亦未 reset/clean/stash/checkout 覆盖既有修改。

## 12. 待负责人目测项

1. 1K、2K 下拓扑三节点放大比例与名称间距（含 2K 中央节点 23.4% 的取舍意见）。
2. 双段流光方向、强度与配色切换后的一致性。
3. 左侧长名称省略、横条比例、错误橙点与悬停详情。
4. 分时零值文案与当前小时顶部标注位置。
5. 四面板万条单位、千分位与悬停精确整数的整体观感。

## 13. 证据索引

> 下列为原始全量证据索引；发布版按文末〈证据精简说明（发布版）〉仅随仓库保留代表性证据，其余完整保留于仓库外备份。

- 真实零值整屏：`evidence/real-zero/before-1k-full-1920x947.png`、`after-1k-full-1920x947.png`、`before-2k-full-2560x1307.png`、`after-2k-full-2560x1307.png`。
- 节点前后等比例：`evidence/real-zero/{before,after}-{1k,2k}-topology-*.png`。
- 连线多帧：`evidence/real-zero/after-{1k,2k}-pipe-f0..2-*.png`。
- 左/右面板：`evidence/real-zero/after-{1k,2k}-{left,right}-*.png`。
- 模拟（长名/错误/临界/悬停）：`evidence/mock/mock-1k-full|left|left-hover|center-1920x947.png`。
- 测量与 DOM 证据：`evidence/measure/{before,after}-measurements.json`、`mock-checks.json`、`NODE-MEASUREMENTS.md`。

## 证据精简说明（发布版）

按 LARGE-SCREEN-B-UI-001-PUBLISH 精简验收截图以控制仓库体积。本发布版随仓库保留下列代表性证据（相对本报告目录，链接有效）；其余过程性截图（多帧流光、修复前对照、2× 裁剪、缩放特写等）完整保留在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-B-UI-001-R4-20261214-144213/untracked/docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R3/`。

- [after-1k-full-1920x947.png](evidence/real-zero/after-1k-full-1920x947.png)
- [after-2k-full-2560x1307.png](evidence/real-zero/after-2k-full-2560x1307.png)
- [after-1k-pipe-f0-1920x947.png](evidence/real-zero/after-1k-pipe-f0-1920x947.png)
- [mock-1k-left-hover-1920x947.png](evidence/mock/mock-1k-left-hover-1920x947.png)
- [mock-1k-full-1920x947.png](evidence/mock/mock-1k-full-1920x947.png)
