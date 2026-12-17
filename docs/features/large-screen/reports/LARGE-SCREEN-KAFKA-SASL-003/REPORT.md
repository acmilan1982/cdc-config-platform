# LARGE-SCREEN-KAFKA-SASL-003 第二阶段执行报告

- 任务编号：`LARGE-SCREEN-KAFKA-SASL-003`
- 分支：`develop`
- 任务开始前 HEAD：`e6505f35b41b6da94a20f331a27af167ce6f0b09`
- 执行前 HEAD：`9558779bc0e97bec35aebe5f621860718cdb97c7`（已与 `origin/develop` 同步，含 003 正式任务文档）
- 执行期间未修改产品代码、未修改审批材料/S0 快照/校验和文件、未执行 Git 暂存/提交/推送
- 状态：`SUCCESS`（A43 页面目测确认前保留“人工确认待完成”；历史 A03“提交失败/结果未知”真实故障注入子项仍为 `BLOCKED`）

## 1. 预启动最终核对

| 检查项 | 结果 |
|---|---|
| 工作区 | 仅任务开始前已存在的 `M .claude/settings.local.json`（未触碰）与未跟踪报告目录 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/` |
| 代码状态 | HEAD `9558779` 与 `origin/develop` 一致；产品代码自 `223c058` 后无变更；JAR/classes 含预期 `@Autowired` 修复 |
| 外部运行配置 | `Probe003 --verify-config`（两次重新绑定）：`CONFIG_SOURCE_FOUND=true`，bootstrap `10.19.16.111:9092`，`SASL_PLAINTEXT` + `PLAIN`，用户名/密码存在，JAAS 用户名/密码匹配，`RELOAD_IDENTICAL=true` |
| Kafka SASL 与 Topic | 真实鉴权与元数据读取成功；`TOPIC=cdc.sync.server.logs.v1`，`PARTITIONS=[0]`；现场 live 重查 `BEGINNING_OFFSET_0=3267597`，`END_OFFSET_0=65142029` |
| Oracle 现场 | 任务配置 `LARGE_SCREEN_KAFKA_STATS` 启用、批大小 1000；中心 Topic 配置 `cdc.sync.server.logs.v1`；`CDC_STATS_KAFKA_OFFSET` 唯一行 `NEXT_OFFSET=32,792,690`（UPDATE `2026-12-10 12:13:08`），与 S0 基线一致；五表基线与 S0 一致 |
| 快照校验 | S0 目录 `SHA256SUMS.txt` 全部 OK；S1 目录 `SHA256SUMS.txt` 全部 OK |
| 并发与环境 | 无其他部署实例，无并发写 `CDC_STATS_KAFKA_OFFSET` 的外部任务/会话；启动前无 8080/5173 占用、无 5201 进程、无残留 Java/Node 业务进程 |
| 审批材料 | `APPROVAL.md`、`WRITE-SQL.sql` 原样保留（`WRITE-SQL.sql` 仅作审阅对照，未直接执行） |

## 2. 实际数据库写范围

由产品正式消费逻辑在授权范围内执行（授权：五张统计表增量 MERGE + `CDC_STATS_KAFKA_OFFSET` 现有唯一行 CAS UPDATE）：

- `CDC_STATS_KAFKA_OFFSET`：仅唯一现有行的 CAS UPDATE（每个非空批次 1 次，影响行数均 = 1），共 32,602 次；
- `CDC_STATS_CUMULATIVE_OVERVIEW`：增量 MERGE，32,602 次调用；
- `CDC_STATS_DAILY_OVERVIEW`：增量 MERGE（含新日期行 2026-12-14、2026-12-15），32,602 次调用；
- `CDC_STATS_HOURLY_OVERVIEW`：增量 MERGE（含新整点行），32,608 次调用；
- `CDC_STATS_DIM_CUMULATIVE`：增量 MERGE（SOURCE/TARGET 两维度），65,204 次调用；
- `CDC_STATS_DIM_DAILY`：增量 MERGE（SOURCE/TARGET 两维度，含新日期行），65,204 次调用。

未触发且未执行：位点初始化 INSERT、位点缺口空推进、越界暂停/恢复、手动 DML/DDL、统计表清理、任务/中心配置修改、Kafka 认证/ACL/Topic 修改、消费者组位点修改、ZooKeeper 写、40/41/43 脚本、产品代码修改、启动 5201 或 sync-server。

## 3. A41 真实消费与积压追平

### 3.1 启动与首批次证据

- 后端启动日志：`2026-12-15 13:56:06.090` Started；消费线程启动 `13:56:07.255`；SASL 鉴权与边界读取成功 `13:56:08.073`（beginning=3267597，end=65142029）；`READY offset=32792690` `13:56:08.099`；
- 首个真实 Fetch 后首批次 CAS 参数：`new=32793690, old=32792690`，时间 `13:56:08.325`；首批次首条统计 MERGE `13:56:08.332`；`Kafka batch merged` 日志 `13:56:08.395`（后续 `Updates: 1` 确认提交成功）；
- 首批次 Oracle 观测：offset 由 `32,792,690` 推进至 `32,793,690`，五表按首批次增量更新；
- 首批次摘录见 `evidence/a41_first_batch_excerpt.txt`（已脱敏，仅日志时间/位点/SQL 参数摘要）。

### 3.2 采样与追平过程

采样脚本每 45s 记录一次（beginning/end 全程稳定为 3,267,597 / 65,142,029，probe 状态均 `SUCCESS`，异常分支计数 0，跳过坏消息计数 0；`error_or_exception=11` 经核查为本 Agent 自身对 dashboard API 使用 `curl | head -c 3000` 提前断开连接产生的 `ClientAbortException: Broken pipe`，非消费线程错误；消费线程日志 WARN/ERROR 精确级别统计为 0）：

| 采样时间 (+0800) | NEXT_OFFSET | lag | 速率 (msg/s) | ETA (s) |
|---|---:|---:|---:|---:|
| 13:58:28 | 40,145,194 | 24,996,835 | NA（首轮） | NA |
| 13:59:18 | 42,656,327 | 22,485,702 | 50,222.7 | 447 |
| 14:00:06 | 45,415,386 | 19,726,643 | 57,480.4 | 343 |
| 14:00:55 | 48,205,208 | 16,936,821 | 56,935.1 | 297 |
| 14:01:43 | 50,981,850 | 14,160,179 | 57,846.7 | 244 |
| 14:02:30 | 53,806,767 | 11,335,262 | 60,104.6 | 188 |
| 14:03:18 | 56,644,654 | 8,497,375 | 59,122.6 | 143 |
| 14:04:06 | 59,528,584 | 5,613,445 | 60,081.9 | 93 |
| 14:04:55 | 62,417,813 | 2,724,216 | 58,963.9 | 46 |
| 14:05:43 | 65,142,029 | 0 | 56,754.5 | 0 |
| 14:06:31 | 65,142,029 | 0 | 0.0 | NA |

- 完整采样见 `evidence/a41_consumption_samples.tsv`；
- 追平确认：连续两次采样 `lag=0`（14:05:43 与 14:06:31）；此后消费者处于 `WAITING_END`，定期 seek 65,142,029 等待新消息（sync-server 已停，无新消息）；
- 实际消费时长与平均速率：首批次 CAS `13:56:08.325` 至末批次 CAS `14:05:41.951`，约 `573.6s`；真实处理 offset 跨度 `32,349,339`，平均约 `56,394 msg/s`（区间采样吞吐 50k–60k msg/s）。
- 消费者日志独立分析（`evidence/a41_log_analysis_summary.txt`）：32,602 个批次，CAS 连续无缺口（`CONTIGUOUS_CAS=True`），`Updates != 1` 次数 0；`Kafka batch merged` 汇总与各 Mapper 调用次数逐一匹配；跳过坏消息 0、跳过原因 `{}`、其他 WARN/ERROR 0。

## 4. A42 五表增量对账（S0 → S1）

S0 快照目录：`/agent/cdc-config-platform-sasl003-snapshot`（0700，内含 `SHA256SUMS.txt`，全文件校验 OK）；S1 一致快照目录：`/agent/cdc-config-platform-sasl003-snapshot-s1`（0700，`SET TRANSACTION READ ONLY`，`SHA256SUMS.txt` 全文件 OK）。完整程序化差异见 `evidence/a42_snapshot_delta.txt`。

- S1 快照元数据：DB 时间 `2026-12-15 14:11:17`，DB `SESSIONTIMEZONE=+08:00`、`DBTIMEZONE=+00:00`，实例 `prod`，Schema `CDC`，任务/中心 Topic 配置未变；
- 位点：`32,792,690 → 65,142,029`（+32,349,339），S1 UPDATE `2026-12-15 14:06:42`；
- 累计概览：`32,722,290 → 65,071,629`（成功 +32,349,339），错误 `70,400` 不变，总量 `32,792,690 → 65,142,029`（+32,349,339）；
- 每日概览：`2026-12-10` `4,765,734 → 5,772,560`（+1,006,826）；新增 `2026-12-14` `16,525,726`；新增 `2026-12-15` `14,816,787`；合计 +32,349,339；
- 小时概览：新增/增量行与每日一致：`12-10 20:00` 1,006,826；`12-14 14:00..18:00` 5,027,402 / 4,561,942 / 1,041,066 / 2,810,282 / 3,085,034；`12-15 10:00` 992,905 / `11:00` 12,845,640 / `13:00` 978,242；合计 +32,349,339；
- 维度累计（分别对账，不合并两种维度类型与累计总量对比）：
  - `SOURCE_DATA_SOURCE | 112-source-19c`：`32,722,290/70,400/32,792,690 → 65,071,629/70,400/65,142,029`（成功 +32,349,339，总量 +32,349,339）；
  - `TARGET_DB | company-target-doris-v4`：`32,429,426/0/32,429,426 → 64,778,765/0/64,778,765`（成功 +32,349,339，总量 +32,349,339）；
  - `TARGET_DB | 112-target-19c`：`292,864/70,400/363,264` 未变化；
  - 维度累计两类合计增量 `64,698,678 = 2 × 32,349,339`；
- 维度每日：`SOURCE_DATA_SOURCE | 112-source-19c` 与 `TARGET_DB | company-target-doris-v4` 在 `12-10 / 12-14 / 12-15` 三日分别新增相同日增量（1,006,826 / 16,525,726 / 14,816,787），每类型合计 +32,349,339，两类合计 +64,698,678；
- 逻辑核对：`offset 跨度 32,349,339 = 有效消息数 32,349,339 = 累计总量增量`；`双空时间记录推断 = 0`；`每日合计 = 小时合计`；`维度累计增量 = 2 × 累计增量`；`维度每日增量 = 2 × 每日增量`。无偏移缺口、无跳过记录、无异常分支，故 offset 差值与有效消息数一致。
- 历史日期口径说明：本阶段对 `2026-12-10` 既有行的 +1,006,826 以及新增 `2026-12-14`、`2026-12-15` 行，是消化历史积压时按消息业务时间（`targetTime`，其次 `insertTime`）归属产生的**合法历史日期补统计**，与异常覆盖、清零或改写性质不同；2026-12-16 阶段（§13）T0→T1 历史日期行未变化，两者分属不同日期和不同事实。

隔离回归测试（未改代码，仅运行现有测试类）：7 个 Kafka/统计相关测试类共 72 个测试，Failures=0，Errors=0，Skipped=0（见 `evidence/a42_isolated_regression_tests.txt`），覆盖 CAS 冲突/影响行数非 1、恢复与提交失败不重复计数、位点缺失/越界/坏消息跳过等分支。历史 A03“提交失败/结果未知”真实故障注入子项仍按任务要求保持 `BLOCKED`。

## 5. A43 真实非零大屏验收

页面 `http://192.168.174.70:5173/large-screen`；API `http://192.168.174.70:8080/api/large-screen/dashboard`（实测 HTTP 200；页面经 5173 代理请求同为 200）。三面对账详见 `evidence/a43_reconciliation.txt`，完整 API 响应见 `evidence/a43_api_dashboard_after_catchup.json`，浏览器 DOM/交互测量见 `evidence/a43_browser_measurements.json` 与 `evidence/a43_source_hover_measurements.json`。

- 三面核心数据一致：
  - 今日（2026-12-15）：Oracle `14,816,787/0/14,816,787`；API `todaySync=14,816,787, todaySuccess=14,816,787, todayError=0, todaySuccessRate=100.0`；UI 成功率 `100.00%`、成功量 `14,816,787`、错误量 `0`、出错机构数 `0`；
  - 累计：Oracle `65,071,629/70,400/65,142,029`；API `cumulativeSync=65,142,029, cumulativeRatio={65,071,629, 70,400}, dataUpdateTime=2026-12-15 14:06:42`；UI 今日 `1,481.68万条`（hover title `14,816,787 条`）、累计 `6,514.20万条`（hover title `65,142,029 条`）、`最近更新 2026-12-15 14:06:42`；
  - `dataStatus=PARTIAL` 为产品对非零累计的设计值（见 `LargeScreenServiceImpl.determineDataStatus`），非异常；
- 规模指标：接入机构数 `241`（Oracle 启用 SOURCE 数据源 241 行）、订阅表数 `9`、探针数量 `1`、目标库数量 `16`；
- 接入机构清单：241 行全部渲染，`data-scrolling=true`，滚动位移实测变化（1K 两次采样 `-52.2648px → -97.5268px`；2K `-48.5324px → -93.3296px`）；今日非零行为 `112-source-19c 孝感市第一人民医院`（Oracle/API/UI 均为 14,816,787，其余 240 家为 0）；悬停首行时显示 tooltip `孝感市第一人民医院同步量：14,816,787 条 成功量：14,816,787 条 错误量：0 条`，同时滚动暂停 `data-paused=true`，移出后恢复滚动；
- 今日目标库同步量：Oracle 今日仅 `company-target-doris-v4` 非零 14,816,787，`112-target-19c` 无今日行；API 返回 16 项目标库配置（仅一项非零）；UI 首行 `mysql-192.168.1.11` 成功 `1,481.68` / 错误 `0.00` / 同步 `1,481.68`，单元格 title 为 `14,816,787 条` / `0 条` / `14,816,787 条`；1K 视口可见完整行 5 行、2K 可见 9 行；
- 七日趋势：Oracle/API `12-09 9,292,859`、`12-10 5,772,560`、`12-11..13 0`、`12-14 16,525,726`、`12-15 14,816,787`；ECharts tooltip 实测显示日期/星期与精确整数（如 `2026-12-15 周二 同步量：14,816,787 条`），纵轴为整数万刻度 `0,300,...,1,800`；
- 今日分时趋势：Oracle/API 10时 `992,905`、11时 `12,845,640`、12时 `0`、13时 `978,242`、14时当前 `0`；tooltip 实测 `10时：992,905 条`、`11时：12,845,640 条`、`12时：0 条`、`13时：978,242 条`；
- 自动刷新：1K 页面保持可见，60s 轮询再次发起 `GET /api/large-screen/dashboard`（实测 200），更新时间保持 `2026-12-15 14:06:42`（sync-server 已停无新消息），无 stale banner、无 load error；
- 今日存在真实非零数据：是。来源为现有积压消化出的 `2026-12-15` 等日期消息，非伪造、非回放；无需为此要求负责人启动 sync-server。负责人后续手动启动 sync-server 用于另行实时增量验证的约定不变；
- 浏览器验证覆盖 1K `1920×947` 与 2K `2560×1307` 完整截图及各列局部截图、悬停提示与 tooltip 局部截图，全部保存在同目录 `evidence/`。

### A43 结论

- 自动化/接口/数据库三面对账部分通过；页面真实非零数据已呈现并留存截图。
- **A43 保留“人工确认待完成”**，等待项目负责人目测确认（页面与服务保持运行）。

## 6. 当前运行服务与访问信息

| 服务 | PID | 监听 | 访问地址 | 日志 |
|---|---|---|---|---|
| 后端（含唯一 Kafka 消费者） | `12545` | `*:8080` | `http://192.168.174.70:8080/api/large-screen/dashboard` | `/agent/cdc-config-platform-sasl003-logs/backend.log` |
| 前端 npm 进程 | `12702` | 由 vite 监听 | — | `/agent/cdc-config-platform-sasl003-logs/frontend.log` |
| 前端 vite 进程 | `12716` | `0.0.0.0:5173` | `http://192.168.174.70:5173/large-screen` | `/agent/cdc-config-platform-sasl003-logs/frontend.log` |

- 服务按任务要求保持运行，等待负责人目测及后续实时增量验证授权；未启动 5201、未启动 sync-server；
- 停止命令（仅在负责人明确要求时执行）：`kill 12545 12702 12716`；
- 运行日志目录 `/agent/cdc-config-platform-sasl003-logs`（0700）；后端日志约 298MB（含 MyBatis DEBUG 级批次 SQL 独立证据），后续如需清理需负责人确认。

## 7. 最终 Oracle 状态（DB 时间 2026-12-15 14:17:39）

- `CDC_STATS_KAFKA_OFFSET`：`NEXT_OFFSET=65,142,029`，`UPDATE_TIME=2026-12-15 14:06:42`，追平后无新增写入；
- `CDC_STATS_CUMULATIVE_OVERVIEW`：`65,071,629 / 70,400 / 65,142,029`，`UPDATE_TIME=2026-12-15 14:06:42`；
- 数据库 `SYSDATE` 较服务器墙钟快约 1 分钟（已如实记录，未调整）。

## 8. 证据文件清单（均位于同目录 `evidence/`）

- A41：`a41_first_batch_excerpt.txt`、`a41_consumption_samples.tsv`、`a41_log_analysis_summary.txt`
- A42：`a42_snapshot_delta.txt`、`a42_isolated_regression_tests.txt`
- A43：`a43_api_dashboard_after_catchup.json`、`a43_reconciliation.txt`、`a43_browser_measurements.json`、`a43_source_hover_measurements.json`，以及以下截图：
  - `a43-1k-full-1920x947.png`、`a43-2k-full-2560x1307.png`
  - `a43-1k-left.png`、`a43-1k-center.png`、`a43-1k-right.png`
  - `a43-2k-left.png`、`a43-2k-center.png`、`a43-2k-right.png`
  - `a43-1k-source-hover-112.png`、`a43-1k-left-source-hover.png`
  - `a43-1k-right-trend-tooltip.png`、`a43-1k-right-hourly-tooltip.png`
  - `a43-1k-after-auto-refresh.png`

外部受限留存（不在仓库、不提交、不包含于证据目录）：S0 快照 `/agent/cdc-config-platform-sasl003-snapshot`、S1 快照 `/agent/cdc-config-platform-sasl003-snapshot-s1`、运行日志 `/agent/cdc-config-platform-sasl003-logs`。本报告与证据中未写入原始数据库全量快照、真实密码、完整 JAAS 或原始 Kafka 消息内容。

## 9. 遗留问题与需负责人关注事项

1. A43 页面目测确认待完成（负责人打开 `http://192.168.174.70:5173/large-screen` 确认）；
2. 历史 A03“提交失败/结果未知”真实故障注入子项仍为 `BLOCKED`，未作为本轮验收依据，也未据此宣布整体功能正式验收通过；
3. 后续实时增量验证由负责人手动启动 sync-server 后另行开展，本轮未自行启动；
4. 数据库时钟较服务器快约 1 分钟，更新时间以数据库 `SYSDATE` 为准；
5. 后端日志约 298MB 且持续以等待态少量输出，后续是否需要轮转或清理待负责人决定；
6. 本 Agent 未执行任何 Git 暂存/提交/推送，报告与证据保留在工作区未跟踪目录中。

---

# 2026-12-16 实时增量最终验收续篇（LARGE-SCREEN-KAFKA-SASL-003）

> 上文 §1～§9 为 2026-12-15 第二阶段报告内容，原样保留。本续篇记录 2026-12-16 实时增量最终对账、空闲稳定性验证、跨小时证据修复、三面对账与验收报告整理结果。本轮未修改产品代码/业务配置，未执行人工数据库写入、未操作 ZooKeeper、未启动或停止 sync-server，未执行 Git 暂存/提交/推送。

## 10. 执行现场与证据范围

- 工作目录：`/agent/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/`（目录权限 0700，证据文件 0600）；
- 保留并沿用：`s0/`、`t0/`、`midrun/20261216-130613/`、`observation/`、`browser/`、`longrun/`、`logs/`、`scripts/`、`screenshots/` 等全部原始记录，未覆盖历史快照/日志/截图；
- 新增独立目录：`t1/`（最终一致快照）、`final/analysis/`（最终分析与对账机读结果）、`aux-script-fix/`（仓库外观测脚本副本修复与离线回放）；
- 仓库外完整原始快照、完整后端日志、完整浏览器响应文件、重复截图、原始 `longrun` 重试目录等不进入仓库；仓库内仅新增本续篇及 `evidence/20261216-realtime/` 精选机读证据与截图；
- 凭据与敏感内容：未将真实密码、完整 JAAS、原始业务消息或外置认证配置原始内容写入报告/证据；Kafka 探针只保留脱敏后的 `TOPIC/PARTITIONS/BEGINNING_OFFSET/END_OFFSET/PROBE_STATUS` 等字段。

## 11. 跨日零点与最终基线（T0 / T1）

### 11.1 跨日零点状态（T0，2026-12-16 09:34～09:35）

- 主机采样时间 `2026-12-16 09:34:20 +0800`，Oracle `DB_TIME=2026-12-16 09:35:22`（数据库时钟较主机快约 61 秒）；
- Kafka：`TOPIC=cdc.sync.server.logs.v1`、`PARTITIONS=[0]`、`BEGINNING_OFFSET=3,267,597`、`END_OFFSET=65,142,029`、`PROBE_STATUS=SUCCESS`；
- Oracle：
  - `CDC_STATS_KAFKA_OFFSET`：`NEXT_OFFSET=65,142,029`，`UPDATE_TIME=2026-12-15 14:06:42`；
  - `CDC_STATS_CUMULATIVE_OVERVIEW`：`65,071,629 / 70,400 / 65,142,029`，`UPDATE_TIME=2026-12-15 14:06:42`；
  - 跨日零点核对：`2026-12-16` 当日 `CDC_STATS_DAILY_OVERVIEW` 0 行、`CDC_STATS_HOURLY_OVERVIEW` 当日 0 行、`CDC_STATS_DIM_DAILY` 当日 0 行，累计表与位点表未变化；Dashboard API 返回 `todaySync=0, cumulativeSync=65,142,029, dataUpdateTime=2026-12-15 14:06:42`；
- 零点结论：2026-12-16 新消息开始前，今日统计为 0、累计/位点保持 2026-12-15 结束值，无跨日提前写入或历史回填。

### 11.2 最终一致快照（T1，2026-12-16 13:27～13:31）

- T1 目录：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/t1/`，共 41 个文件，`SHA256SUMS` 40 条（不含自身），`sha256sum -c` 全部 OK；
- Oracle 一致只读事务快照：`oracle-pre.txt`（主机 13:27:07 / DB_TIME 13:28:07）、`oracle-post.txt`、`oracle-after-browser.txt`（主机 13:30:09 / DB_TIME 13:31:10）；三次快照除 `DB_TIME` 外业务行逐行一致；`SESSION_CONTEXT=+08:00|+00:00|CDC|prod`；
- Kafka 最终边界：`BEGINNING_OFFSET=3,267,597`、`END_OFFSET=91,334,104`、`PARTITIONS=[0]`、`PROBE_STATUS=SUCCESS`（探针时间 13:27:09）；
- Oracle 最终五表完整行级快照：
  - `CDC_STATS_KAFKA_OFFSET`：`NEXT_OFFSET=91,334,104`，`CREATE_TIME=2026-12-09 16:32:01`，`UPDATE_TIME=2026-12-16 13:10:05`；
  - `CDC_STATS_CUMULATIVE_OVERVIEW`：`91,263,704 / 70,400 / 91,334,104`（成功/错误/总量），`LAST_BATCH_ID=<NULL>`，`UPDATE_TIME=2026-12-16 13:10:05`；
  - `CDC_STATS_DAILY_OVERVIEW`：8 行（7 个历史日期 + 2026-12-16）；今日行 `26,192,075 / 0 / 26,192,075`，`CREATE_TIME=2026-12-16 09:56:20`，`UPDATE_TIME=2026-12-16 13:10:05`；历史 7 行与 T0 完全一致；
  - `CDC_STATS_HOURLY_OVERVIEW`：30 行；今日 5 行：09时 `1,700,097`、10时 `3,943,782`、11时 `12,027,817`、12时 `4,908,731`、13时 `3,611,648`；历史 25 行与 T0 完全一致；
  - `CDC_STATS_DIM_CUMULATIVE`：3 行合计 `182,527,408 / 140,800 / 182,668,208`（两类维度分别合计均等于累计总量）；`SOURCE_DATA_SOURCE|112-source-19c` 为 `91,263,704 / 70,400 / 91,334,104`；`TARGET_DB|company-target-doris-v4` 为 `90,970,840 / 0 / 90,970,840`；`TARGET_DB|112-target-19c` 保持 `292,864 / 70,400 / 363,264` 不变；
  - `CDC_STATS_DIM_DAILY`：18 行；历史 16 行与 T0 一致；今日 2 行（`SOURCE_DATA_SOURCE|112-source-19c|2026-12-16` 与 `TARGET_DB|company-target-doris-v4|2026-12-16`）均为 `26,192,075 / 0 / 26,192,075`，`CREATE_TIME=09:56:20`、`UPDATE_TIME=13:10:05`；
- Dashboard API 完整响应 `t1/api/dashboard-api-8080.json`：HTTP 200，`dataUpdateTime=2026-12-16 13:10:05`，`dataStatus=PARTIAL`，`todaySync=26,192,075`，`cumulativeSync=91,334,104`，`todaySuccess=26,192,075`，`todayError=0`，`todaySuccessRate=100.0`，`todayRatio={26,192,075, 0}`，`cumulativeRatio={91,263,704, 70,400}`，`todayErrorInstitutionCount=0`，`coverageStats={institutionCount:241, clientCount:1, sourceDbCount:1, targetDbCount:16, subscribeTableCount:9}`；当日分时 0–8 时为 0、9–13 时同上且 13 时为 `isCurrent=true`、14–23 时为 null；七日趋势 `12-10 5,772,560`、`12-11..13 0`、`12-14 16,525,726`、`12-15 14,816,787`、`12-16 26,192,075`；
- T1 浏览器正式页面证据（1K 1920×947、2K 2560×1307）：无 console/page error；页面 API 响应与直连 8080 的 `data` 逐字段一致（仅顶层 `timestamp` 不同）；完整 DOM/交互、截图与校验和见 `t1/`。

## 12. 最终消费追平与空闲稳定性

### 12.1 追平与稳定窗口证据

- 负责人确认 sync-server 已停止；本端不编造其具体停止时刻。可核查的本端时间链：
  - 首批次：`Seeking` 起点后首个 CAS 主机日志时间 `2026-12-16 09:55:20.281`，Java `dbTs=09:56:20.0`；
  - 末批次：最后 CAS 主机日志时间 `2026-12-16 13:09:05.072`，最后 `Kafka batch merged` `13:09:05.076`，Java `dbTs=13:10:05.0`；Oracle 五表 `UPDATE_TIME=13:10:05`；
- 最终边界/位点：Kafka `END_OFFSET=91,334,104`，Oracle `NEXT_OFFSET=91,334,104`，`lag=0`；`END_OFFSET` 自 T1（13:27）至观测程序停止前最后采样（2026-12-16 14:00:33 +0800）保持 `91,334,104`，`NEXT_OFFSET` 保持 `91,334,104`，`offset_delta=0`、`lag=0`、五表无新增写入；
- 稳定窗口：自最后批次主机时间 `13:09:05` 至辅助观测停止 `14:01`，约 52 分钟无新增批次/无统计变化，满足 ≥15 分钟稳定窗口要求；T0→T1 对账与观测记录均证明 Oracle 位点已追平且消费者保持等待结束态；
- 消费者状态：正式后端唯一 Kafka 消费线程 `een-kafka-stats`（clientId `cdc-config-large-screen-stats`）持续 `Seeking to offset 91334104 ...` 等待新消息，日志最新至 14:01:09 仍为等待态；未启动第二个业务消费者，未修改消费位点；
- 最终统计更新：`CDC_STATS_CUMULATIVE_OVERVIEW`、`CDC_STATS_DAILY_OVERVIEW(2026-12-16)`、`CDC_STATS_HOURLY_OVERVIEW(13时)`、`CDC_STATS_DIM_CUMULATIVE`（SOURCE 与 TARGET）、`CDC_STATS_DIM_DAILY(2026-12-16)` 的 `UPDATE_TIME` 均为 `2026-12-16 13:10:05`；观测程序记录该值自 13:10 后未再变化。

### 12.2 独立于位点差值的批次日志证据

对正式后端 8080 日志（只读解析，未修改日志）逐行解析得到：

- 共 `26,533` 个完成批次（首个批次主机时间 `09:55:20.344`，最后批次 `13:09:05.076`）；无未闭合残留批次；
- CAS 链连续无缺口：首个 `old=65,142,029`，末个 `new=91,334,104`，逐批 `old == 前批 new`，链校验 0 断裂；所有 CAS `Updates: 1`（非 1 次数 0），合计位点增量 `26,192,075`；单批大小最小 2、最大 1000；
- 批次内统计增量：成功合计 `26,192,075`，错误合计 `0`，每日总量合计 `26,192,075`，小时总量合计 `26,192,075`，维度累计总量合计 `52,384,150`（两维度×累计），维度每日总量合计 `52,384,150`；各批次 SQL 参数解析失败 0、各批次时间戳与 CAS/merge 匹配异常 0、汇总不匹配项 0；
- 跨小时批次拆分实测 2 批（主机 11:10:40.579 与 11:10:43.701）：分别拆分 10时/11时增量 `686/314` 与 `55/945`，每批小时合计均等于该批 CAS 增量 1000 及累计成功增量 1000；
- 日志级别与异常关键词：ERROR 0；WARN 10 均为启动期 MyBatis 元数据提示；无认证失败、CAS 冲突、越界、回滚、坏消息跳过等错误；汇总 `Updates` 行数 `212,266 = 26,533 CAS + 185,733 MERGE`（每批 7 条通用 MERGE + 2 条额外小时 MERGE）；
- 结论：实际有效消息数 `26,192,075` 由“批次日志独立证据 + 位点连续 CAS 链 + 五表增量”共同支持，并非仅由 offset 差值推断；
- 核查边界（如实记录）：① 日志不能直接暴露数据库事务 commit 边界，事务一致性依据逐批参数时间戳匹配、所有 `Updates: 1`、无回滚/错误日志及最终汇总一致推断；② 未读取/存储逐条原始 Kafka 消息载荷，消息级 effectiveTime 归属仅通过批次级小时拆分（含上述 2 个跨小时批次）验证。

## 13. T0 → T1 最终增量对账

完整机读结果见 `evidence/20261216-realtime/realtime-final-reconciliation.json`（28 项检查全部通过）。

| 指标 | T0（2026-12-16 09:35） | T1（2026-12-16 13:28） | 增量 / 结论 |
|---|---:|---:|---|
| Kafka END_OFFSET | 65,142,029 | 91,334,104 | +26,192,075 |
| Oracle NEXT_OFFSET | 65,142,029 | 91,334,104 | +26,192,075 |
| 累计成功 | 65,071,629 | 91,263,704 | +26,192,075 |
| 累计错误 | 70,400 | 70,400 | 0 |
| 累计总量 | 65,142,029 | 91,334,104 | +26,192,075 |
| 今日成功/错误/总量（2026-12-16） | 0 / 0 / 0 | 26,192,075 / 0 / 26,192,075 | +26,192,075 |
| 今日 09 时 | 0 | 1,700,097 | +1,700,097 |
| 今日 10 时 | 0 | 3,943,782 | +3,943,782 |
| 今日 11 时 | 0 | 12,027,817 | +12,027,817 |
| 今日 12 时 | 0 | 4,908,731 | +4,908,731 |
| 今日 13 时 | 0 | 3,611,648 | +3,611,648 |
| 今日分时合计 | 0 | 26,192,075 | +26,192,075 |
| DIM_CUMULATIVE SOURCE_DATA_SOURCE（112-source-19c） | 65,071,629 / 70,400 / 65,142,029 | 91,263,704 / 70,400 / 91,334,104 | 成功/总量 +26,192,075 |
| DIM_CUMULATIVE TARGET_DB（company-target-doris-v4） | 64,778,765 / 0 / 64,778,765 | 90,970,840 / 0 / 90,970,840 | 成功/总量 +26,192,075 |
| DIM_CUMULATIVE TARGET_DB（112-target-19c） | 292,864 / 70,400 / 363,264 | 292,864 / 70,400 / 363,264 | 不变 |
| DIM_DAILY 今日 SOURCE_DATA_SOURCE | 0 | 26,192,075 / 0 / 26,192,075 | +26,192,075 |
| DIM_DAILY 今日 TARGET_DB（company-target-doris-v4） | 0 | 26,192,075 / 0 / 26,192,075 | +26,192,075 |

- 历史完整性：`CDC_STATS_DAILY_OVERVIEW` 历史 7 行（11-11、11-12、12-08、12-09、12-10、12-14、12-15）、`CDC_STATS_HOURLY_OVERVIEW` 历史 25 行、`CDC_STATS_DIM_DAILY` 历史 16 行在 T0 与 T1 完全一致，无新增/删除/修改；`historicalDateBackfill=false`（仅指 2026-12-16 T0→T1；2026-12-15 合法历史日期补统计见 §4）；
- 双空时间消息归属：累计总量增量 `26,192,075 = 每日总量增量 26,192,075 = 小时总量增量 26,192,075`，差值 0；未观测到双空时间消息导致的额外增量或跳过；
- 维度合计：`DIM_CUMULATIVE` 两类维度分别合计均等于累计总量 `91,334,104`，两类合计 `182,668,208 = 2 × 91,334,104`；`DIM_DAILY` 两类维度分别合计亦均等于累计总量 `91,334,104`，两类合计 `182,668,208`；历史行未回填；
- 中段参考一致性：midrun 快照（`midrun/20261216-130613/`，Oracle 采样 13:11～13:14）与 T1 五表关键值一致（`midrun_to_t1_no_change=true`），说明最终统计在 midrun 采样前已稳定在最终值，之后无新业务批次；
- API 与 Oracle：`todaySync=26,192,075`、`cumulativeSync=91,334,104`、`todayRatio`、`cumulativeRatio`、`dataUpdateTime=13:10:05` 与 Oracle T1 完全一致。

## 14. 分时数据与跨小时观测脚本缺陷修复

### 14.1 最终分时数据

- 今日（2026-12-16）Oracle/API/页面三面一致：09时 `1,700,097`、10时 `3,943,782`、11时 `12,027,817`、12时 `4,908,731`、13时 `3,611,648`（当前小时为 14 时后历史行不变），分时合计 `26,192,075`；
- 与 midrun 参考值一致：09时 1,700,097、10时 3,943,782、11时 12,027,817、12时 4,908,731、13时 3,611,648；最终无变化；
- 历史 25 个小时行与 T0 完全一致。

### 14.2 辅助观测脚本 `longrun-observer.py` 跨小时缺陷

- 现象：原脚本 `evaluate_hourly` 报告 `KeyError: 'date'`，导致每轮重试目录与 `hourly_snapshot_error` 异常不断累积；
- 根因定位：`evaluate_hourly` 仅对 pre-snapshot 的 `oc['hourlyTodayRows']` 补全 `hour/date`，而 post-snapshot 的 `oc_post['hourlyTodayRows']` 缺少 `hour/date` 字段；随后对 `oc['hourlyTodayRows'] + oc_post['hourlyTodayRows']` 做归属校验访问 `r['date']` 时抛出 `KeyError: 'date'`；原始文件在评估前已完整落盘，因此异常只阻止 hourly 汇总/state/hourly-checks 更新，主循环仍继续创建新的重试目录；
- 修复方式：仅在仓库外独立目录复制原脚本并最小修改（+4 行，对 `oc_post['hourlyTodayRows']` 同样解析 `statHour` 填入 `hour/date`），不修改原运行脚本、不覆盖原始观测目录/异常记录；
- 修复材料位置：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/aux-script-fix/`：
  - `longrun-observer.original.py`（与原始脚本 SHA256 一致 `7c58c48b...`）、`longrun-observer.fixed.py`、`fix.diff`；
  - `offline_eval.py`、`offline-results/offline-results.json`、各小时离线汇总、`raw-evidence-sha256.txt`（37 项原始证据校验和）；
- 离线验证（使用原始历史快照，未重写任何原始文件；回放时钟固定为各 `hourly-evidence.json` 的原始拍摄时间，未硬编码预期值、未删除失败记录、未放宽验收标准）：
  - 修复前回放：10/11/12/13 时均稳定复现 `KeyError: 'date'`；
  - 修复后顺序回放 10→11→12→13 时（使用各小时目录首个完整有效原始快照：10时 10:00:41、11时 11:01:09、12时 12:00:52、13时 13:01:00），4/4 小时 `allChecksPassed=true`、`failedChecks=[]`、`skippedPreviousChecks=[]`；
  - 各小时原始快照关键值（Oracle/API 当时点）：10时 `1,860,097/0/1,860,097`（update 10:01:24，lag 10,000）；11时 `4,589,803/0/4,589,803`（update 11:01:26，lag 1,325,335）；12时 `17,869,696/0/17,869,696`（update 12:01:26，lag 42,000）；13时 `22,627,863/0/22,627,863`（update 13:01:26，lag 58,931）；每个时点 `oracleHourlySum == todayDaily` 均通过；
  - `backfillDetected=true` 属于信息项：10时检测到 09时行从无到 1,700,097；11时检测到 10时行 160,000→2,889,706；12时检测到 10时 2,889,706→3,943,782、11时行新增 12,027,817；13时检测到 12时 198,000→4,908,731。这些是积压追平过程中上一小时行在随后采样时继续增长（按需延迟归属），不是历史日期回填；T0→T1 对账已证明历史日期行全部不变；
  - 采样时间偏差说明：辅助观测脚本抓取 Oracle、Kafka、API、页面存在秒级时间差，且 Oracle/Java 更新时间约领先主机时钟 60 秒；离线回放以原始快照拍摄时间为基准，已记录该边界；
- 原始运行脚本至本任务停止前仍保持原样运行并继续产生重试目录/异常（最终 `hourly/` 目录 242 个、约 387MB；`anomalies.jsonl` 261 条中 `hourly_snapshot_error` 241 条），原始记录均保留未删除；本任务只停止该辅助观测进程，不重启、不改写其状态；修复副本与离线证据独立保存，明确标记为“辅助观测脚本问题”，不作为产品代码变更；
- 告警/异常最终计数（全部原始文件保留）：17 条告警（10 条 `LOG_GROWTH_URGENT`、6 条 `LOG_GROWTH_ABNORMAL`、1 条 `MEMORY_GROWTH_ABNORMAL`）；261 条异常（241 `hourly_snapshot_error`、10 `log_growth_urgent`、6 `log_growth_abnormal`、3 `sustained_backlog`、1 `memory_growth_abnormal`）；`sustained_backlog` 采样点：11:00:25 lag 1,188,972、12:03:26 lag 20,000、13:03:26 lag 459,529，最终 lag=0；无 `observer-errors.log` 文件生成（observer 状态记录均 OK）。

## 15. 浏览器自动刷新最终统计与口径修正

完整机读结果见 `evidence/20261216-realtime/realtime-browser-auto-refresh-final-stats.json`；完整请求/响应日志与 267 个完整响应文件保留在仓库外 `browser/`。

### 15.1 覆盖与运行窗口

- 运行窗口（主机时间，日志 `at` 为 UTC，已统一换算）：首次请求 `09:34:56.150`，最后响应 `14:00:56.230`，watcher SIGTERM `14:01:03.921`；
- 请求 267 次、响应 267 次，序号 1～267 连续无缺失；基线 1 次（`isBaseline=true`，首次加载），后续自动刷新 266 次；全部响应 HTTP 200；267 个响应文件全部存在且与日志 `summary` 字段逐条一致（缺失/不一致 0）；
- 自动刷新请求间隔：最小 59.186s、最大 60.761s、平均/中位 60.0s；响应间隔：最小 52.466s、最大 62.547s、平均 59.972s、中位 59.999s；
- 请求→响应延迟：全部 267 次最小 0.024s、最大 7.626s（基线首屏加载）、平均 0.319s、中位 0.072s；266 次自动刷新最小 0.024s、最大 4.640s（seq93）、平均 0.292s、中位 0.071s；
- 并发/重复/卡死检查：无“上一请求未响应即发下一请求”、无间隔 <1s 的重复请求、无响应先于请求、无失败/超时/中断；无 console_error、page_error、uncaught_exception、unhandled_rejection、response_handler_error 记录。

### 15.2 修正后的统计口径与结果

midrun 报告中的 `hashChanged/dataChanged` 将响应顶层 `timestamp` 纳入哈希，且 `dataUpdateTimeChanged/cumulativeChanged` 是相对基线而非相对前一个响应，因此不能直接表述为业务统计变化。最终按以下独立口径重算：

| 口径 | 结果 | 定义 |
|---|---:|---|
| 1. 整包 HTTP 响应变化次数 | 266 / 266 次后续响应 | 顶层 `timestamp` 每次请求都变化，全部响应完整 JSON 哈希不同（267 个唯一哈希） |
| 2. 业务载荷变化次数（排除顶层 timestamp） | 71 | 对 `data` 做规范化后与前一响应比较；其中 70 次为统计状态变化，1 次为跨整点结构变化 |
| 3. `dataUpdateTime` 实际变化次数 | 70 | `data.dataUpdateTime` 与前一响应不同；共 71 个不同状态（含基线） |
| 4. `todaySync` 实际变化次数 | 70 | `data.coreMetrics.todaySync` 与前一响应不同 |
| 5. `cumulativeSync` 实际变化次数 | 70 | `data.coreMetrics.cumulativeSync` 与前一响应不同 |
| 6. 业务载荷完全未变的成功自动刷新次数 | 195 | 266 次自动刷新中响应 `data` 规范化后与前一响应完全相同；统计变化及 seq267 仅整点结构变化均不计入 |
| 7. 统计数值未变的成功自动刷新次数 | 196 | `266 - 70 = 196`；其中 195 次业务载荷完全相同，1 次为 seq267 仅跨整点结构变化（业务数值未变） |

- 第 2 项多出的 1 次为 seq267（响应主机时间 `14:00:56.230`）：`todayHourlyTrend` 的 `isCurrent` 由 13 时切换到 14 时、14 时 `count` 由 null 变为数值 0，而 `dataUpdateTime` 仍为 `13:10:05`、`todaySync`/`cumulativeSync` 未变化；属于页面/API 自然整点时间结构变化，不是新业务统计变化；因此 seq267 计入业务载荷变化 71 次，但不计入统计数值变化 70 次，也不计入业务载荷完全未变 195 次；
- 业务状态变化序号区间：seq22–33、83–115、145–159、207–216（共 70 次；按变化后的响应序号列示，对应相邻对为 21→22、32→33 等），另 seq267 为整点结构变化；
- 最长 `dataUpdateTime` 不变的连续响应：
  - 同步期最长：10:07:26，seq33–82，50 个响应，2939.98s（49.0 分钟）；
  - 全程（含停止后空闲）最长：13:10:05，seq216–267，52 个响应，3060.01s（51.0 分钟）；
  - 其他较长：12:13:46 48 个响应 47.0 分钟；11:29:53 30 个响应 29.0 分钟；基线 12-15 14:06:42 21 个响应 19.87 分钟；
- 修正 midrun 表述：不应写“221 个后续响应均存在数据变化/201 次 updateTime 变化/70 个不同 updateTime 状态/最长约 49 分钟更新时间不变”；应按上述七项口径分别表述：整包响应变化 266 次（仅因 timestamp），业务载荷变化 71 次（其中统计变化 70 次 + 整点结构变化 1 次），业务载荷完全相同 195 次，统计数值未变 196 次（195 完全相同 + 1 仅整点结构变化），`dataUpdateTime`/`todaySync`/`cumulativeSync` 各实际变化 70 次，`dataUpdateTime` 共 71 个状态（含基线），同步期最长 49.0 分钟、停止后空闲期 13:10:05 持续 51.0 分钟至观测停止；
- 首次非零数据时间链：
  - 请求 seq22：`2026-12-16 09:55:56.158 +0800`；
  - 响应 seq22：`09:55:56.278 +0800`，`dataUpdateTime=2026-12-16 09:56:56`（DB/Java 时间约领先主机 60 秒），`todaySync=194,097`，`cumulativeSync=65,336,126`；
  - `FIRST_NEW_DATA` 事件：`09:55:57.364 +0800`；
  - 首批次 CAS/merge 主机时间 `09:55:20.281/09:55:20.344`，与首个非零轮询（09:55:56）顺序一致；
- 最终响应 seq267：`14:00:56.230 +0800`，`dataUpdateTime=2026-12-16 13:10:05`，`todaySync=26,192,075`，`cumulativeSync=91,334,104`，与 T1 Oracle/API 一致；
- 时间基准说明：浏览器 watcher 日志 `at` 为 UTC ISO 时间，已统一换算为主机 `+0800`；Oracle/Java 更新时间为数据库时钟（约领先主机 60 秒），未修改、未换算覆盖原始值，比较时按同一来源逐项核对；
- **R2 离线复核修订（2026-12-17）**：依据原始 267 份响应文件与日志独立复算，确认相邻 266 次自动刷新互斥分类为统计变化 70 / 仅整点结构变化 1 / 其他变化 0 / 完全相同 195；统计数值未变 196 = 仅整点结构变化 1 + 完全相同 195。原第 6 项“data 未变（含 1 次仅整点切换结构变化，其余 194 次统计值完全相同）”表述矛盾，已更正为“业务载荷完全未变 195 次”并单列统计数值未变 196 次；原 70/71/195/196 数值与历史观测日期保持不变。复算方法、脚本及修订前后哈希见 R2 综合复核报告。

## 16. 停止同步后资源与日志验证

机读结果见 `evidence/20261216-realtime/realtime-resource-analysis-final.json`（52 个采样，覆盖 09:46:13～14:00:41；采样间隔约 5 分钟）。

### 16.1 分阶段对比

| 阶段（主机时间） | 采样数 | CPU%（1s） | RSS（MB） | 堆（MB） | Old（MB） | Metaspace（MB） | 线程 | 主机可用内存（MB） | 磁盘可用（GB） | 日志增长（B/s） |
|---|---:|---|---|---|---|---|---:|---|---|---|
| 启动/消费恢复前基线 09:46–09:50 | 2 | 0–1 | 586.5–608.1 | 357.81–384.91 | 23.39 | 54.91 | 40–42 | 4721.9–4749.6 | 15.608–15.609 | 345.27（09:50 样本） |
| 增量消费与积压追平 09:55–13:10 | 40 | 0–61.0（均 8.32） | 389.5–985.7（均 481.8） | 42.42–347.75 | 23.4–78.61 | 68.49–70.80 | 40–41 | 4120.0–4975.3 | 15.048–15.623 | 586.6–216,677.0（均 20,778.36） |
| 停止后空闲 13:15–14:00 | 10 | 0–1（均 0.5） | 985.8–986.8 | 104.42–659.58 | 31.23–31.24 | 70.56–70.57 | 40 | 3939.9–4145.3 | 14.912–15.036 | 614.54–796.18（均 714.78） |

- 峰值：CPU 峰值 `61.0%`（11:20:46，RSS 542.9MB）；日志增长峰值 `216,677.0 B/s`（11:20:46，区间 291.8s 增长 63,226,348 字节）；Old 峰值 `78.61MB`（13:01:00，FGC 前）；堆峰值 `659.58MB`（13:30:45，空闲期 Eden 分配后未发生 FGC，Old 仍 31.23MB）；
- GC：消费期 YGC 从 13 增至 2056（+2043 次），仅在 `13:05:01` 发生 1 次 Full GC（FGC 3→4，FGCT +0.474s，Old 78.61→30.13MB，堆 90.65MB，RSS 684.3MB）；停止后空闲 10 个样本 YGC 仅 +1（约 13:35）、FGC +0、GCT +0.004s；
- 内存增长告警：`13:10:40` 出现 `MEMORY_GROWTH_ABNORMAL`（RSS 985.7MB，RSS 间隔增量 308,672KB > 256MB 阈值；绝对阈值 2,097,152KB 未超），对应停止前后 RSS 由约 684MB 升至约 986MB；之后 RSS 稳定在 985.8–986.8MB（45 分钟 +1.0MB），Old/Metaspace 基本不变，属于分配器/堆外驻留平台期而非持续泄漏；
- 结论：停止后 CPU 已回落至 0–1%；RSS/Old 保持稳定；无持续内存增长或频繁 Full GC；线程数稳定 40；主机可用内存约 3.9–4.1GB，无内存压力；后端日志跟踪 ERROR 行数 0。

### 16.2 日志增长与磁盘风险

- 后端日志大小：停止时（13:10 采样）约 `248,779,340` 字节，最后采样（14:00:41）`250,908,813` 字节（约 `239.29 MiB`）；空闲期增长速率降至平均 `714.78 B/s`（约 `0.203 MB/5min`），告警文件中停止后无新增告警（空闲期 alerts 0）；
- 磁盘：根分区可用空间 15.036GB→14.912GB（45 分钟减少 0.124GB；其中后端日志仅约 1.9MB，主要占用来自辅助 longrun 观测脚本因缺陷累积的 242 个重试目录约 387MB 等仓库外现场文件）；最新 `projectedMinutesTo5Gb=752.2` 分钟（约 12.5 小时，基于包含上述辅助观测目录的最近区间，停止观测后占用将回落）；
- 日志轮转/保留策略：本次只读分析未发现已配置的日志轮转，未修改日志配置、未执行人工 GC、未清理历史日志/重测目录；建议后续由负责人另行评估后端日志轮转/保留策略（当前日志含 MyBatis DEBUG 批次 SQL，约 239MB 且空闲仍缓慢增长），以及仓库外辅助观测目录的保留/清理方式；
- 遗留风险：① 若无轮转/清理，长周期 DEBUG 日志会持续占用磁盘；② 辅助观测脚本缺陷产生的 242 个原始目录（约 387MB）需在负责人确认后按证据保留要求另行处置，本任务未删除。

## 17. 最终 Oracle/API/页面三面对账

机读结果见 `evidence/20261216-realtime/realtime-three-way-reconciliation.json`（24 项检查全部通过）。

- 核心指标：Oracle T1 今日 `26,192,075/0/26,192,075`、累计 `91,263,704/70,400/91,334,104`、位点 `91,334,104`、`UPDATE_TIME=2026-12-16 13:10:05`；API `todaySync=26,192,075, todaySuccess=26,192,075, todayError=0, todaySuccessRate=100.0, cumulativeSync=91,334,104, cumulativeRatio={91,263,704,70,400}, todayRatio={26,192,075,0}, dataUpdateTime=2026-12-16 13:10:05, todayErrorInstitutionCount=0`；页面成功率 `100.00%`、成功量 `26,192,075`、错误量 `0`、出错机构数 `0`、`最近更新 2026-12-16 13:10:05`；
- 规模指标：接入机构数 `241`、订阅表数 `9`、探针数量 `1`、目标库数量 `16`，Oracle/API/页面覆盖区一致；
- 万条换算与悬停精确值：页面今日 `2,619.21万条`（title `26,192,075 条`）、累计 `9,133.41万条`（title `91,334,104 条`）；目标库首行 `10.19.16.105-doris库` 成功/错误/同步 `2,619.21 / 0.00 / 2,619.21`，单元格 title `26,192,075 条 / 0 条 / 26,192,075 条`；
- 目标库名称（R5 修复后）：API 全部 16 项目标库 `key` 与 Oracle 启用目标源映射一致，名称均取非空 `DATA_SOURCE_ORG`（16/16 匹配）；1K 可见 5 行、2K 可见 9 行且无内部滚动，可见行名称与 ORG 映射逐一匹配（1K：`10.19.16.105-doris库`、`doirs库`、`目标库-oracle`、`杭州市第一人民医院`、`22`；2K 额外：`CCFG005 Target Category Org`、`X02 Category Target Org`、`台州医院东院区`、`mysql库`），可见行数值与 API 一致；
- 分时/七日：API 24 小时结构与 Oracle 当日 5 行及历史 25 行一致，13 时为唯一 `isCurrent=true`；页面分时 hover 实测 `13时：3,611,648 条`、历史 hover `11时：12,027,817 条`、未来小时无 tooltip；七日趋势 API/Oracle 一致，悬停精确整数 `2026-12-10 5,772,560 条`、`12-14 16,525,726 条`、`12-15 14,816,787 条`、`12-16 26,192,075 条`（12-11..13 为 0 条）；
- 接入机构/滚动：241 行全部渲染，`data-scrolling=true`、`paused=false`；仅 `112-source-19c 孝感市第一人民医院` 非零 `2,619.21`，其余为 0，错误点 0；滚动、悬停暂停与移出恢复、tooltip 在 1K/2K 均实测通过；
- 页面 API 与直连 8080：1K/2K 页面捕获响应与 T1 直连 API 的 `data` 完全一致（仅顶层 `timestamp` 不同，属正常每次响应时间戳）；无 console/page error；
- 1K/2K 正式页面完整截图、各面板截图、分时/七日悬停截图及 DOM 测量见 `t1/browser/`；精选副本见 `evidence/20261216-realtime/`；
- R5 正式显示确认：页面 R5 成功率样式（27px/700/`100.00%`）、机构滚动、目标库 ORG 映射名称显示均命中；此前 2026-12-15 项目负责人已完成 R5 真实非零页面人工目测并确认视觉验收通过、B 版 UI 设计冻结（记录见 `docs/features/large-screen/reports/LARGE-SCREEN-B-UI-001-R5/REPORT.md`），本次 2026-12-16 实时增量最终人工验收等待项目负责人另行确认。

## 18. A41 / A42 / A43 验收判断（本次实时增量）

- **A41 真实消费与积压追平：PASS（本次实时增量）**。依据：T0→T1 位点由 65,142,029 推进至 91,334,104；26,533 个批次连续 CAS、全部 `Updates: 1`、无认证/CAS/越界/回滚/跳过错误；末尾批次后 lag=0 持续约 52 分钟；消费者保持 `Seeking to offset 91334104` 等待态；证据见 §12～§13、`realtime-final-reconciliation.json`、`realtime-backend-log-batch-analysis.json`、`realtime-batch-integrity.json`。
- **A42 五表增量最终对账：PASS（含已声明核查边界）**。依据：T0→T1 累计/每日/小时/两类维度增量与批次日志逐项一致，2026-12-16 当日历史日期行零变化、无迟到消息回填（2026-12-15 阶段合法历史日期补统计见 §4）、双空时间差值为 0、API/Oracle 一致；核查边界见 §12.2 与机读 `verificationLimitations`（事务 commit 边界与逐条原始消息不可直接观测，已以批次级证据交叉验证）；证据见 §13、`realtime-final-reconciliation.json`。
- **A43 页面与三面对账：自动化/浏览器验证 PASS；本次实时增量最终人工验收待负责人确认**。依据：Oracle/API/页面三面 24 项检查全部通过，R5 正式页面 1K/2K 显示正确，无 console/page error，自动刷新统计口径已修正；证据见 §15、§17、`realtime-three-way-reconciliation.json`、`realtime-browser-auto-refresh-final-stats.json` 与精选 1K/2K 截图。
- **不提前宣布整体功能正式验收通过**；第二次实时增量最终人工验收等待项目负责人确认；历史 A03“提交失败/结果未知”真实故障注入子项继续保持 `BLOCKED`，未作为本轮通过依据。

## 19. 辅助观测程序收尾与最终服务状态

### 19.1 辅助观测程序停止结果

- 停止前核实进程归属（均通过 `/proc/<pid>/cmdline` 与启动时间核对，不仅凭旧 PID）：
  - PID `5079`：`bash /root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/scripts/observer.sh`；
  - PID `5240`：`node /root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/scripts/browser-auto-refresh.mjs`；
  - PID `9124`：`python3 /root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/longrun/scripts/longrun-observer.py`；
- `2026-12-16 14:01:03 +0800` 向三者发送 SIGTERM；均在 `14:01:05` 前退出，无残留子进程/Chromium/探针/sqlplus 进程；
- 最终记录完整性核验：
  - browser watcher：`watcher_sigterm` 事件已写入（`2026-12-16T06:01:03.921Z`），日志共 538 行，最后响应 seq267 文件完整，267 个响应文件齐全；
  - longrun observer：写入 `signal=15` 与 `longrun_stop {pid:9124}` 于 14:01:05；最后资源样本 `14:00:41` 已完整落盘；共 52 个资源样本、261 条异常、17 条告警；原始脚本状态/重试目录保留未删除；
  - Kafka/Oracle observer：最后采样 `14:00:33 +0800`，共 482 行（含表头），状态均 OK（lag=0、offset 91,334,104），无 error log；
- 未停止 8080 正式后端、5173 正式前端，未启动/停止 sync-server。

### 19.2 最终正式服务与日志

| 服务 | PID | 启动时间 | 监听 | 状态 |
|---|---|---|---|---|
| 后端（含唯一 Kafka 消费者） | `3667` | 2026-12-16 09:30:42 | `*:8080` | 运行中 |
| 前端 npm 进程 | `3775` | 2026-12-16 09:30:54 | 由 vite 监听 | 运行中 |
| 前端 vite 进程 | `3791` | 2026-12-16 09:30:54 | `0.0.0.0:5173` | 运行中 |

- 验收页面：`http://192.168.174.70:5173/large-screen`；API：`http://192.168.174.70:8080/api/large-screen/dashboard`；
- 唯一 Kafka 消费者等待态：14:01:09 后端日志仍输出 `Seeking to offset 91334104 for partition cdc.sync.server.logs.v1`；无第二个业务消费者；`END_OFFSET` 与 Oracle `NEXT_OFFSET` 均为 `91,334,104`，lag=0；
- 后端日志：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/logs/backend-8080.log`（约 250.9MB，ERROR 跟踪 0 行）；前端日志/运行日志见该任务目录；
- 停止命令（仅在负责人明确要求时执行）：`kill 3667 3775 3791`；未自行停止正式服务；
- 同步服务（sync-server）：负责人已确认停止，本任务未启动/停止/修改。

## 20. 本轮新增精选证据清单

仓库内精选证据目录：`evidence/20261216-realtime/`，共 20 个文件、约 2.6MB：

- 机读对账/分析：
  - `realtime-final-reconciliation.json`（已脱敏：不含凭据、完整 JAAS、原始业务消息、外置配置原文）
  - `realtime-three-way-reconciliation.json`
  - `realtime-browser-auto-refresh-final-stats.json`
  - `realtime-resource-analysis-final.json`
  - `realtime-backend-log-batch-analysis.json`
  - `realtime-batch-integrity.json`
  - `realtime-aux-offline-results.json`、`realtime-aux-fix.diff`
  - `realtime-dashboard-api-8080.json`
  - `realtime-kafka-boundary.txt`
- 精选截图（1K/2K 正式页及面板/悬停）：
  - `realtime-final-page-full-1k-1920x947.png`、`realtime-final-page-full-2k-2560x1307.png`
  - `realtime-final-today-sync-overview-1k.png`、`realtime-final-today-sync-overview-2k.png`
  - `realtime-final-target-db-stats-1k.png`、`realtime-final-target-db-stats-2k.png`
  - `realtime-final-hourly-current-hover-1k.png`、`realtime-final-hourly-current-hover-2k.png`
  - `realtime-final-seven-day-peak-hover-1k.png`、`realtime-final-seven-day-peak-hover-2k.png`

仓库外留存（不纳入本次 Git 更改、不复制到仓库）：`t0/`、`t1/` 完整原始快照（含 `SHA256SUMS`）、`midrun/`、`aux-script-fix/`、`observation/`、`browser/`（含 267 个完整响应 JSON 与全部截图）、`longrun/`（含 242 个原始重试目录、资源/告警/异常记录）、`logs/backend-8080.log`、`scripts/`、`screenshots/`。

## 21. 后续建议与遗留事项

1. 本次实时增量最终人工验收等待项目负责人打开正式页面确认；在此之前不宣布整体功能正式验收通过；
2. 历史 A03“提交失败/结果未知”真实故障注入子项保持 `BLOCKED`，另行安排；
3. 后端日志已约 239MiB 且含 DEBUG 批次 SQL，建议另行评估日志级别/轮转/保留策略；本次未修改日志配置、未执行人工 GC、未清理历史日志；
4. 辅助观测原脚本跨小时 `KeyError: 'date'` 已定位并在仓库外独立副本完成最小修复与离线回放验证；原始观测脚本/目录/异常记录保留；如后续需要继续小时级观测，可经负责人确认后使用修复版本（需另行授权），本次未替换运行脚本；
5. 辅助观测脚本缺陷期间累积的 242 个重试目录约 387MB 位于仓库外任务现场，建议负责人在保留必要证据后决定是否另行清理（本次未删除）；
6. 运行时保持 8080 后端与 5173 前端运行；辅助观测程序已全部停止；sync-server 保持停止状态，禁止本任务启动/停止 sync-server；
7. 本轮未执行任何 Git 暂存、提交或推送，等待项目负责人复审与另行发布授权。
