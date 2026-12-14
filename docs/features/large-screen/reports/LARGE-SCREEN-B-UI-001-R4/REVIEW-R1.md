# LARGE-SCREEN-B-UI-001-PUBLISH-REVIEW-R1 · 远端代码复审修订报告

## 1. 任务与现场

- 任务编号：`LARGE-SCREEN-B-UI-001-PUBLISH-REVIEW-R1`
- 目标：修复大屏发布后远端代码复审发现的两处问题（七日趋势纵轴小数万刻度、机构清单首次为空后缺失尺寸监听），仅改前端，不改视觉设计、不碰后端。
- 实施基线：上次发布 `30ec0dd2ae165ac6e9bba5479aaa0239680bd9a2`。
- 实施位置：独立发布 worktree `/agent/cdc-prepublish-b-ui-001`（detached HEAD）。
- 本轮授权：本地实施、测试、报告编写。**未授权 Git 暂存 / Commit / Push，本轮未执行任何暂存、提交或推送。**

## 2. 开机后 Git 现场核对（只读 + fetch）

| 项 | 结果 |
|---|---|
| `git fetch origin develop` | 执行成功，远端无新增提交 |
| 主工作区 `/agent/cdc-config-platform` | branch `develop`，HEAD `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`，未提交改动 **31 项完整保留** |
| 独立 worktree `/agent/cdc-prepublish-b-ui-001` | detached HEAD `30ec0dd`，工作区干净（实施前 0 项） |
| `origin/develop` / `ls-remote` | 均 `30ec0dd2ae165ac6e9bba5479aaa0239680bd9a2` |
| `git worktree list` | 主工作区、发布 worktree 及其余历史 worktree 均在，无删除 |
| 备份 / 交接文件 | `/root/cdc-handoff/LARGE-SCREEN-B-UI-001-{R2-*,R4-*,PUBLISHED-*}` 均存在 |

结论：远端无新增提交，基于最新有效版本 `30ec0dd` 在干净 worktree 中实施；主工作区历史改动、备份、worktree 均未触碰。

## 3. 两项问题是否实际存在

均**实际存在**，均已独立复现：

- **问题 01（七日纵轴小数万刻度）**：`sevenDayAxis` 在 1 万～约 4 万条区间经 `niceScale` 产生小数万步长（0.2/0.3/0.5 万），违反 R27 与 DESIGN.md「整数万台阶」。
- **问题 02（空清单后无尺寸监听）**：`LargeScreenLeft.vue` 的 `onMounted` 仅在 `viewportRef.value` 已存在时才创建 `ResizeObserver`。首次机构清单为空时容器未渲染，观察器从未创建；后续清单恢复时 `watch(viewportRef)` 因 `resizeObserver` 为 `null` 而不会绑定，导致容器尺寸变化不再触发滚动重测。

## 4. 修订 01 · 七日趋势纵轴整数万约束（`format.ts`）

### 根因
`sevenDayAxis` 复用通用 `niceScale(maxRaw/10000, [1,2,3,5,10], 5)`，当目标台阶 < 1 万时 `base = 0.1`（或更小），`pickNice` 选出 0.2/0.3/0.5 等小数万步长，且伴随浮点误差（如 `3000.0000000000005`）。

### 修订方案
`sevenDayAxis` 改为在「万」单位上计算整洁台阶后，`Math.round` 取整并将下限钳到 1（`stepWan = max(1, round(rawStep))`），上限按整数万台阶向上取整（`ceil(maxWan/stepWan)*stepWan`），最后换算回原始条数：

```ts
export function sevenDayAxis(maxRaw: number): { interval: number; max: number } {
  if (!(maxRaw >= 10000)) return { interval: 10000, max: 10000 }
  const maxWan = maxRaw / 10000
  const target = maxWan / 5
  const exp = Math.floor(Math.log10(target))
  const base = Math.pow(10, exp)
  const rawStep = pickNice(target / base, [1, 2, 3, 5, 10]) * base
  const stepWan = Math.max(1, Math.round(rawStep))
  const maxWanCeil = Math.ceil(maxWan / stepWan) * stepWan
  return { interval: stepWan * 10000, max: maxWanCeil * 10000 }
}
```

- 步长恒为 10000 的正整数倍；上限覆盖实际最大值且为步长整数倍。
- 大数据量仍沿用 1/2/3/5×10^k 万整洁台阶（15,466,500 → 300 万台阶、1800 万上限不变）。
- `hourlyAxis`、`niceScale`、`formatWanTick`、峰值标签格式与边界避让均未改动；图形继续用原始精确条数。

### 修订前后对照（interval/max，单位：条；括号为万）

| maxRaw | 修订前 interval | 修订前 max | 修订后 interval | 修订后 max | 修订后刻度（万） |
|---|---|---|---|---|---|
| 0 | 10000(1万) | 10000(1万) | 10000(1万) | 10000(1万) | 0,1 |
| 1 | 10000(1万) | 10000(1万) | 10000(1万) | 10000(1万) | 0,1 |
| 9999 | 10000(1万) | 10000(1万) | 10000(1万) | 10000(1万) | 0,1 |
| 10000 | **2000(0.2万)** | 10000(1万) | 10000(1万) | 10000(1万) | 0,1 |
| 10001 | **2000(0.2万)** | 12000(1.2万) | 10000(1万) | 20000(2万) | 0,1,2 |
| 15000 | **3000(0.3万)** | 15000(1.5万) | 10000(1万) | 20000(2万) | 0,1,2 |
| 20000 | **3000(0.3万)** | 21000(2.1万) | 10000(1万) | 20000(2万) | 0,1,2 |
| 30000 | **5000(0.5万)** | 30000(3万) | 10000(1万) | 30000(3万) | 0,1,2,3 |
| 37500 | **5000(0.5万)** | 40000(4万) | 10000(1万) | 40000(4万) | 0,1,2,3,4 |
| 40000 | 10000(1万) | 40000(4万) | 10000(1万) | 40000(4万) | 0,1,2,3,4 |
| 50000 | 10000(1万) | 50000(5万) | 10000(1万) | 50000(5万) | 0,1,2,3,4,5 |
| 15466500 | 3000000(300万) | 18000000(1800万) | 3000000(300万) | 18000000(1800万) | 0,300,…,1800 |

修订后全部满足：`interval ≥ 10000`、`interval % 10000 == 0`、`max ≥ maxRaw`、`max % interval == 0`，且所有实际绘制刻度换算为万后均为整数（无小数万）。

### 新增测试（`format.spec.ts`，共 +14 项）
- `it.each([0,1,9999,10000,10001,15000,20000,30000,37500,40000,50000,15466500])` 逐项断言上述四条性质与「刻度均为整数万」。
- 显式断言 `sevenDayAxis(10000) === {10000,10000}`、`15000/20000/30000` 的 `interval === 10000`、`sevenDayAxis(30000) === {10000,30000}`。
- 保留原有用例（大值 300 万/1800 万、<1 万固定 0..1 万）与 `hourlyAxis` 小数万回归用例。

## 5. 修订 02 · 机构清单首次为空后的尺寸监听（`LargeScreenLeft.vue`）

### 根因
`onMounted` 中 `if (typeof ResizeObserver !== 'undefined' && viewportRef.value)` ——容器未渲染时观察器永不创建；后续 `watch(viewportRef)` 因 `resizeObserver === null` 无法绑定，尺寸变化（含全屏进入/退出）不再重测滚动。

### 修订方案
- `onMounted`：只要浏览器支持 `ResizeObserver` 就**无条件创建观察器**；若当前容器已存在则立即 `observe`。
- 复用既有 `watch(viewportRef)`：容器出现即 `observe(新容器)`、清空即 `unobserve(旧容器)`，避免重复创建观察器。
- 新增 `onWindowResize()`：窗口 `resize`（全屏进入/退出会触发）同时 `resizeChart()` 与 `measure()`，保证重新测量是否需要滚动；`<1` 万分支等行为不变。
- `onBeforeUnmount`：`resizeObserver.disconnect()`、`stopAnim()`、图表 `dispose`，完整释放。

### 生命周期验证（新增 2 项测试，`LargeScreenLeft.spec.ts`，共 +2 项）
以可控 `ResizeObserver` 替身记录观察目标并手动触发回调，验证：
1. **首次空清单**：容器未渲染，但观察器已创建（`instances.length === 1`，`targets.size === 0`）。
2. **刷新出现多家机构**：容器创建并被同一观察器 `observe`。
3. **容器尺寸变化**：观察器回调 → `measure` → 从「无需滚动」变为「需要滚动」(`data-scrolling=true`)。
4. **再次扩大容器**：无需滚动 (`data-scrolling=false`)。
5. **清空列表**：旧容器 `unobserve`（`targets.size === 0`），空态显示。
6. **重新填充**：绑定新容器（`targets.has(新容器)`）。
7. **卸载**：`disconnect`（`targets.size === 0`）且取消动画帧（`rafCb === null`）。

另加 1 项「窗口尺寸变化重新测量」测试：`window` 派发 `resize` 后按新尺寸正确切换 `data-scrolling`（覆盖全屏进入/退出场景）。既有自动循环、悬停暂停、按 ID 保持悬停、滚动位置与触底停留用例全部保持通过。

## 6. 定向测试与构建

- 修正前复现：见 §4 对照表「修订前」列（10000→0.2 万、15000/20000→0.3 万、30000/37500→0.5 万，含浮点误差）。
- 定向测试：`npx vitest run src/views/large-screen` → **6 个文件、78 个用例全部通过**（Right 14 / Left 15 / Page 14 / format 27 / Center 3 / peakLabel 5）。修订前基线 62 项，本轮新增 16 项（format +14、Left +2）。
- 前端构建：`npm run build` → **成功**（约 15.65s，仅既有 chunk-size 警告）。

## 7. 实际修改文件清单

- `frontend/src/views/large-screen/format.ts`（修订 01）
- `frontend/src/views/large-screen/format.spec.ts`（修订 01 测试）
- `frontend/src/views/large-screen/LargeScreenLeft.vue`（修订 02）
- `frontend/src/views/large-screen/LargeScreenLeft.spec.ts`（修订 02 测试）
- 本报告：`docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R4/REVIEW-R1.md`

未修改后端、视觉样式、接口或其他页面。

## 8. 独立 worktree 路径与当前 HEAD

- worktree：`/agent/cdc-prepublish-b-ui-001`
- 当前 HEAD：`30ec0dd2ae165ac6e9bba5479aaa0239680bd9a2`（detached，与 origin/develop 一致）
- 工作区：上述 4 个文件为未提交修改 + 本报告；**未暂存、未提交、未推送**。

## 9. 约束遵守

- 未调整已验收的页面视觉设计；未修改后端代码；未启动预览服务；未实施 Kafka SASL；未连接/操作 Kafka、Oracle、ZooKeeper；未执行 40/41/43 脚本；未触碰主工作区历史改动、备份与 worktree。
- 等待复审与发布授权。
