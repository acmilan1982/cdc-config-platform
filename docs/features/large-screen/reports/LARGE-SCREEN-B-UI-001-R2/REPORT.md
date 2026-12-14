# LARGE-SCREEN-B-UI-001-R2 实施报告

- 任务：全息箭头版 B 第 2 轮修订（R17 后端机构口径 + R18 前端标题/拓扑/当前小时标识）
- 依据：提交 `cddd832` 中的 [R2 实施提示词](../../prompts/LARGE-SCREEN-B-UI-001-R2.md)
- 承接：在当前未提交的 B 版 + R1 实现之上继续
- 状态：**实现与本地自测已完成，真实零值验收已执行；另于 2026-12-11 下午完成四项显示调整与新标题（见 §10）；待负责人复审与目测；未提交、未推送**

---

## 1. Git 现场

| 项 | 值 |
|---|---|
| 分支 | `develop` |
| 任务开始前 HEAD | `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d` |
| 本任务结束时 HEAD | `00bcd2dfa2a9c90f6c3f6615f891b7ee1bfa936d`（未提交） |
| 工作区 | 未提交（B 版 + R1 + R2 均为工作区改动，另有任务前已存在的无关修改保持原样） |
| Commit / Push | 未执行（待另行授权） |

> 说明：`.claude/settings.local.json`、`docs/prompts/`、`evidence/`、`runtime-logs/` 等为任务开始前已存在或与本次无关的现场内容，未修改、未暂存。`runtime-logs/**` 一律不入库。

## 2. 环境预检

- `source /agent/cdc-config-platform/agent-env.sh` 已加载；JDK8 + Maven + Node + Oracle Instant Client 来自预装环境。
- 开发库：`CDC/CDC@//192.168.174.65:1521/prod.enmotech.com`（只读 SELECT 对账，无任何写操作）。
- 大屏 Kafka 消费者保持暂停：后端未设置 `CDC_KAFKA_BOOTSTRAP_SERVERS`，消费者不启动（未触碰 40/41/43、未重置位点）。

## 3. 变更文件

后端（实现 + 测试）
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapper.java`
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/service/impl/LargeScreenServiceImpl.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/mapper/LargeScreenMapperSqlCheckTest.java`
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/service/LargeScreenServiceTest.java`

前端（实现 + 测试/样式）
- `frontend/src/views/large-screen/LargeScreenPanel.vue`（R18 标题梯形）
- `frontend/src/views/large-screen/LargeScreenCenter.vue`（R18 拓扑节点/间距）
- `frontend/src/views/large-screen/LargeScreenRight.vue`（R18 当前小时标识）
- `frontend/src/views/large-screen/LargeScreenRight.spec.ts`（R18 断言）
- 说明：`LargeScreenCenter.spec.ts`、`LargeScreenLeft.vue`、`LargeScreenPage.vue` 为本轮承接的 R1/B 版工作区改动，非本 R2 新增逻辑。

文档
- `docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R2/`（本报告 + `evidence/`）
- `docs/features/large-screen/README.md`（回写 R2 任务状态）

## 4. R17 后端实现

### 4.1 口径拆分

- **接入机构清单 / `institutionCount` / `todayErrorInstitutionCount`**：独立查询 `CDC_DATA_SOURCE`，条件 `FG_ACTIVE='1' AND UPPER(DATA_SOURCE_CATEGORY)='SOURCE'`，以 `DATA_SOURCE_ID` 一家一行，仅取 `DATA_SOURCE_ID, DATA_SOURCE_ORG`。
  - `todaySourceDatabases` 由该清单驱动：按 ID 匹配今日 `SOURCE_DATA_SOURCE` 维度统计，缺失则补零（success/error），`total = success + error`；排序 total 降序、同值按 ID 升序。
  - `institutionCount` = 清单行数；`todayErrorInstitutionCount` = 今日 errorCount>0 的行数。
- **`clientCount` / `sourceDbCount` / `subscribeTableCount`**：保持既有探针关联口径不变。
- **目标库清单 / 目标库数量 / 总量**：保持不变。

### 4.2 新增/修改点

- Mapper 新增：
  ```sql
  SELECT DATA_SOURCE_ID, DATA_SOURCE_ORG FROM CDC_DATA_SOURCE
  WHERE FG_ACTIVE = '1' AND UPPER(DATA_SOURCE_CATEGORY) = 'SOURCE'
  ```
- Service：`loadEnabledSources()` 按 `DATA_SOURCE_ID` 去重保序；`buildTodaySourceItems(...)` 以清单驱动今日值并零填充；`buildCoverageStats(scope, enabledSourceCount, targetConfigCount)` 中 `institutionCount` 改用清单行数。
- 测试：新增「启用源未绑定探针仍在清单」「停用/非 SOURCE 被排除」「SQL 过滤大小写无关」；SQL 静态检查新增启用 SOURCE 清单断言，并将原过宽的 ORG 去重守卫收窄为仅禁止 `COUNT(DISTINCT DATA_SOURCE_ORG)` / `DISTINCT DATA_SOURCE_ORG` / `GROUP BY DATA_SOURCE_ORG`（R17 允许 SELECT ORG 用于按 ID 命名）。

### 4.3 开发库对账（真实零值，只读）

完整查询与结果见 [`evidence/db-crosscheck.txt`](evidence/db-crosscheck.txt)。

| 项 | 值 |
|---|---|
| 启用 SOURCE 行数 / 不同 ID 数 | 241 / 241（一家一行） |
| 类别字面量 | `SOURCE` 238 + `source` 3（UPPER 命中大小写） |
| 排除：停用 SOURCE | 14（13 + 1） |
| 排除：类别 `X` 的 SOURCE 行 | 1 |
| 排除：TARGET（大小写、启停） | 16 |
| 启用探针数 `clientCount` | 1（`112-source-19c`） |
| 探针关联 SOURCE `sourceDbCount` | 1（旧口径） |
| 探针关联订阅表 `subscribeTableCount` | 9（去重 sourceId+表名） |
| 目标库数 `targetDbCount` | 16 |
| API `institutionCount` == `todaySourceDatabases` 长度 | 241 == 241 ✅ |
| 今日各行 success/error/total | 全部 0 |
| `todayErrorInstitutionCount` | 0 |
| 今日 DIM_DAILY source/target 行 | 0 |
| 今日 DAILY_OVERVIEW / HOURLY_OVERVIEW | 0 行 / 0（合计 0） |
| 启用源但未绑定探针 | 240（仍进入清单） |
| 同名不同 ID（保留不去重） | `S3AC-ORG` 28 个 ID、空 ORG 3 个、`SAME-ORG-S2AC` 3 个、`一二三四五六七八九十` 2 个 |

**真实零值判定**：今日同步/DIM/小时统计在库中均为 0 行；同时 `sevenDayTrend` 前三日为 `15466500 / 9292859 / 4765734`，证明“今日为零”是真实数据状态而非接口异常。

## 5. R18 前端实现与实测

### 5.1 六面板标题（单个梯形、单行居中、完整内嵌）

- 梯形 SVG 加宽（top 230..770，bottom 268..732，viewBox 1000×44），标题字号 16px、`nowrap`、gap 6px。
- 1K/2K 实测六标题均 `lines=1`、`white-space: nowrap`、`font-size:16px`，文字左右边界落在该行梯形内边（`inside=true`）。逐条几何见 [`evidence/ui-measurements.json`](evidence/ui-measurements.json)。

### 5.2 中心拓扑

> 本节数值为下午续作前状态；节点放大、裁剪透明边距后的最终数值见 §10.2。

- 三节点适度放大（1K：左右 h≈179.9、中 h≈187.4；2K：左右 h≈380.4、中 h≈396.2），图标与名称行距收窄。
- 实测 `nodesInside=true`（三节点均在舞台上）、`linkBetween=true`（两条箭头恰位于相邻节点之间，不遮挡）。名称距节点底 1K 为 3.7 / 0 / 3.7px，2K 为 7.9 / 0 / 7.9px。

### 5.3 当前小时标识

> 本节为下午续作前状态；重影修正（标签改到竖线顶部）见 §10.3。

- 分时图在当前小时竖线顶部直接标注「N时」，即使当前小时为 0 或横轴省略该刻度仍可见；未来时段仍为 null 留空。
- 实时零值实测：当前小时 13，竖线顶部显示绿色「13时」，24 点非空合计 0，未来 10 点为 null。见 `evidence/1k-1920x947-hourly-panel.png`（仓库外完整备份）。

## 6. 截图与实际内容区尺寸

| 分辨率 | 视口（普通最大化内容区） | 整页 | 分时图 |
|---|---|---|---|
| 1K | 1920 × 947 | [`1k-1920x947-zero-full.png`](evidence/1k-1920x947-zero-full.png) | `1k-1920x947-hourly-panel.png`（仓库外完整备份） |
| 2K | 2560 × 1307 | [`2k-2560x1307-zero-full.png`](evidence/2k-2560x1307-zero-full.png) | `2k-2560x1307-hourly-panel.png`（仓库外完整备份） |

- 两种尺寸均 `document.scrollWidth == innerWidth`（无横向溢出）。
- 另附 2× 细节裁剪：`1k-center-chain.png`（中心链路，仓库外完整备份）、[`1k-left-column.png`](evidence/1k-left-column.png)（左栏概况）。
- 机构清单明细：[`institution-list.csv`](evidence/institution-list.csv)（241 行，rank,id,org,success,error,total）。
- API 实读汇总：[`dashboard-live-summary.json`](evidence/dashboard-live-summary.json)。

## 7. 命令与结果

| 命令 | 结果 |
|---|---|
| `mvn -Dtest='LargeScreenServiceTest,LargeScreenMapperSqlCheckTest' test` | `LargeScreenServiceTest` 28/28、`LargeScreenMapperSqlCheckTest` 8/8，共 36/36 通过 |
| `npx vitest run LargeScreenRight.spec.ts LargeScreenCenter.spec.ts` | 2 文件 8/8 通过 |
| `npx vitest run`（全量） | 65 文件 1251 测试全部通过 |
| `npm run build` | 成功（14.67s），仅有既有 ECharts chunk 体积告警 |
| Playwright 实测 1K/2K | 六标题/拓扑/箭头/KPI/分时标识全部符合，见上文 |

### 7.1 已知无关失败（未修复，报告）

全量 `mvn clean test` 仍会命中任务开始前即存在的、依赖当前开发库数据的失败，集中在大屏之外的模块，与本次改动无关：

- `monitor.jobfailure.JobFailureServiceTest` 若干用例、`OracleDateMappingTest.oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly`（27 vs 30）。
- 与 `docs/baseline/PROJECT_STATUS.md` §2.1 记录的“依赖开发库数据的已知失败”一致；本次未改动相关代码，未顺手修复。

## 8. 预览服务

| 服务 | 监听 | PID | 说明 |
|---|---|---|---|
| 后端 | `0.0.0.0:8080` | 3644 | `java -jar target/...jar --server.port=8080 --server.address=0.0.0.0`，未设置 Kafka 环境（消费者暂停） |
| 前端 | `0.0.0.0:5173` | 3680 | `vite`（dev） |

> PID 为 2026-12-11 下午重启后的进程（原 12992/3478 已退出）。`runtime-logs/b-ui-8080.pid`、`runtime-logs/b-ui-5173.pid` 记录同一组 PID。

- 验收入口：**http://192.168.174.70:5173/large-screen**
- 停止：`kill 3644 3680`
- 本机健康检查：`curl --noproxy '*' http://127.0.0.1:8080/api/large-screen/dashboard` 返回 `code=200`，数据与上文一致。外部可达性以负责人浏览器实测为准。

## 9. 待验项 / 遗留

1. 负责人远端复验本报告与 `evidence/` 全部证据。
2. 负责人跨日真实非零端到端目测（本轮仅提供真实零值；非零错误计数规则由单测覆盖）。
3. 代码与证据的提交/推送待另行明确授权（本任务未提交、未推送）。
4. 预览服务保持运行，待负责人目测后再决定停止。

---

## 10. 2026-12-11 下午续作：四项显示调整 + 主标题

- 承接未提交的 B 版 + R1 + R2 工作区，继续完成负责人提出的四项显示调整与主标题更换。
- 本轮仅改前端展示；**菜单名称、路由、API 契约均未改动**。
- 大屏 Kafka 消费继续暂停（后端未设置 `CDC_KAFKA_BOOTSTRAP_SERVERS`），未触碰 40/41/43、未重置位点。
- 本轮变更文件：
  - `frontend/src/views/large-screen/LargeScreenPage.vue`（主标题、页头日期/时钟）
  - `frontend/src/views/large-screen/LargeScreenPage.spec.ts`（标题断言）
  - `frontend/src/views/large-screen/LargeScreenCenter.vue`（节点放大、名称行距）
  - `frontend/src/views/large-screen/LargeScreenRight.vue`（当前小时标识去重影）
  - `frontend/src/views/large-screen/LargeScreenRight.spec.ts`（横轴单套刻度、标签位置断言）
  - `frontend/src/assets/large-screen/b/topo-{left,mid,right}.png`（原地裁掉透明边距）

### 10.1 主标题

- 大屏中央展示文案由「镜像数据采集统计」改为 **「数据同步观测中心」**，作为页面固定文案；不再使用接口快照中的 `title`。
- 标题居中与背景梯形/光效装饰保持不变（`.ls-topbar-title-wrap`、`.ls-title` 未动）。
- 单测：快照仍返回 `title='镜像数据采集统计'`，页面不再展示旧标题，确认接口 `title` 已被忽略。

### 10.2 拓扑三节点放大 + 名称收近

- 素材：以 1K 可见图形为基准，先用浏览器 canvas 读取三张 PNG 的 alpha 包围盒并加 3px 内边距原地裁剪透明留白：
  - `topo-left` / `topo-right`：403×474 → 390×446
  - `topo-mid`：388×550 → 377×516
  - 原图可从交接包 `untracked.tar.gz` 或 `/tmp/topo-orig/` 还原。
- 布局：`.lsc-topo-node-img` 高度 96% → 100%（保留 `object-fit:contain`、原比例与发光），中心面板行比例 `58fr/42fr` → `59fr/41fr`，名称行 `line-height:1.2`，名称紧贴节点底（行距 0）。两段箭头仍占独立网格列，位于相邻节点之间。
- 实测（普通最大化内容区）：
  - 1K：三节点元素框高均为 202.7px；因裁剪后图形几乎填满框，**可见图形约 200px**（约 162px → 约 200px，≈ **+23%**，接近 25% 目标）。
  - 2K：节点受栏宽限制（元素框 247.1 / 276.8 / 247.2 × 415.1），可见图形约 283px，与旧值约 290px 基本持平（±3%）；保持原比例，2K 不作同步放大。
  - 不遮挡：1K 节点底 441.7 → 名称 441.7–463.3 → KPI 卡片顶 469.3；2K 节点底 654.1 → 名称 654.1–675.7 → KPI 顶 681.7。图标、名称、KPI 三段均留有约 6px 间隔，无相互遮挡。
- 证据：同尺寸 2× 前后对照 [`r18-before-center-1k.png`](evidence/r18-before-center-1k.png) → [`r18-after-center-1k.png`](evidence/r18-after-center-1k.png)（均为 1688×1650，同一裁剪区域）；2K 为 `r18-before-center-2k.png` → `r18-after-center-2k.png`（仓库外完整备份）。

### 10.3 分时图当前小时去重影

- 问题定位：ECharts 竖向 markLine 的 `position:'start'` 端在**底部**，绿色「N时」标签与底部横轴刻度重叠，形成重影。
- 修正：标签改到竖线**顶部**（`position:'end'`），横轴只保留一套常规刻度（`axisLabel.color` 改回固定文本色，当前小时不再单独着色）。
- 实测（当前小时 18、今日全零）：竖线顶部绿色「18时」，底部「18时」为常规刻度色，无重叠；当前小时为零时竖线与标注仍清晰可见；未来时段仍为 null 留空（不画柱、悬浮不显示 0）。
- 单测锁定：断言 `markLine.label.position==='end'`、`axisLabel.color` 为字符串且 formatter 输出「N时」。
- 证据：`r2-post-1k-hourly-panel.png`（仓库外完整备份）。

### 10.4 页头日期与时钟

- 星期、日期、时间同一文本基线（`align-items:baseline`）；日期与时间数字同一字体栈、`font-variant-numeric: tabular-nums`。
- 时间字号略大于日期（23px vs 18px），字重与青色亮度适度降低（`font-weight:600`、`opacity:.86`），再加 `text-shadow` 柔光。
- 与页头装饰线（SVG 折线 y≈52）留出净空：整组 `translateY(-6px)`，实测左组文字底 60.4、装饰线绝对 y≈66，净空约 5.6px（字形底到线略大，约 6–8px 视觉净空）。秒数变化不引起位移（等宽数字 + 位置固定）。
- 证据：`r2-post-1k-header.png`（仓库外完整备份）。

### 10.5 本轮测试与构建

| 命令 | 结果 |
|---|---|
| `npx vitest run LargeScreenPage.spec.ts LargeScreenCenter.spec.ts LargeScreenRight.spec.ts` | 3 文件 **20/20** 通过（Page 12、Center 3、Right 5） |
| `npm run build` | 成功（26.07s），仅有既有 ECharts/LargeScreen chunk 体积告警 |

### 10.6 预览与实测尺寸

| 项 | 值 |
|---|---|
| 1K 内容区 | 1920 × 947 |
| 2K 内容区 | 2560 × 1307 |
| 后端 / 前端 PID | 3644 / 3680（`0.0.0.0:8080` / `0.0.0.0:5173`） |
| 验收入口 | http://192.168.174.70:5173/large-screen |

证据补充：`r2-post-1k-1920x947-zero-full.png`（1K 整页，仓库外完整备份）、[`r2-post-measurements.json`](evidence/r2-post-measurements.json)（节点/名称/KPI/页头几何实测）。

### 10.7 Kafka 认证方式（交接记录，口令不入库）

> 供负责人安排**真实非零验证**时续接；本轮消费保持暂停，未改后端代码。

- Broker：`10.19.16.111:9092`，现已启用 SASL 认证。
- 客户端参数：`security.protocol=SASL_PLAINTEXT`、`sasl.mechanism=PLAIN`。
- 账号：`cdc_app`；**口令由服务器本地受限配置注入，禁止写入 Git、报告、命令行或日志**。
- 现状核对（只读代码）：大屏消费者 `KafkaStatsConsumerEngine.buildConsumerProperties()` 目前**仅传** `bootstrap.servers`、`client.id`、`auto.offset.reset=none`、反序列化器、`max.poll.records`，**未传任何 SASL/安全参数**；直接连当前启用认证的 broker 会认证失败。
- 真实非零验证前需改造的位置：
  1. `KafkaStatsProperties`（`cdc.large-screen.kafka`）新增 `security-protocol`、`sasl-mechanism`、`sasl-username` 及口令配置（口令用环境变量/本地受限文件注入，勿写明文）。
  2. `application.yml` 增加对应键，口令用 `${...}` 占位。
  3. `KafkaStatsConsumerEngine.buildConsumerProperties()` 追加 `CommonClientConfigs.SECURITY_PROTOCOL_CONFIG`、`SaslConfigs.SASL_MECHANISM`、`SaslConfigs.SASL_JAAS_CONFIG`（PLAIN 的 JAAS 形如 `org.apache.kafka.common.security.plain.PlainLoginModule required username="cdc_app" password="***";`，口令运行时注入）。
  4. `DefaultKafkaConsumerFactory` 无需改动（透传 configs 即可生效）。
- 恢复消费沿用 Oracle 已保存位点：`auto.offset.reset=none` + 以库内进度为起点（`KafkaOffsetMapper`），本次不改该策略，也不重置位点。

## 证据精简说明（发布版）

按 LARGE-SCREEN-B-UI-001-PUBLISH 精简验收截图以控制仓库体积。本发布版随仓库保留下列代表性证据（相对本报告目录，链接有效）；其余过程性截图（多帧流光、修复前对照、2× 裁剪、缩放特写等）完整保留在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-B-UI-001-R4-20261214-144213/untracked/docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R2/`。

- [1k-1920x947-zero-full.png](evidence/1k-1920x947-zero-full.png)
- [2k-2560x1307-zero-full.png](evidence/2k-2560x1307-zero-full.png)
- [1k-left-column.png](evidence/1k-left-column.png)
- [r18-before-center-1k.png](evidence/r18-before-center-1k.png)
- [r18-after-center-1k.png](evidence/r18-after-center-1k.png)
