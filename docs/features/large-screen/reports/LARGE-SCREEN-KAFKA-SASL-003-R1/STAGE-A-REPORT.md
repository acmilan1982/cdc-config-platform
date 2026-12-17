# LARGE-SCREEN-KAFKA-SASL-003-R1 第二阶段阶段 A 报告（固定积压恢复）

- 任务编号：`LARGE-SCREEN-KAFKA-SASL-003-R1`
- 阶段：第二阶段 阶段 A（固定积压恢复，授权写入实际执行）
- 任务分支：`develop`
- 任务开始前 HEAD：`4a35dffced56d89d78d05b50b7c9fb86719404ae`
- 报告时间：2026-12-17（上海时间）
- 阶段 A 运行窗口：2026-12-17 13:24:12 ～ 17:59:04 +0800
- 授权截止时间：2026-12-17 18:00:00 +0800（epoch `1797501600`）
- 实际到期停止时间：2026-12-17 17:59:01 ～ 17:59:04 +0800（到期守护进程 `deadline-stop.sh` 于 17:59:00 触发）
- 当前状态：阶段 A 完成；阶段 B 未执行（负责人尚未启动 sync-server 并发出继续指令；服务已按批准期限在 18:00 前停止）

## 1. 阶段 A 强制反馈

```text
BACKLOG_CATCHUP_COMPLETED=YES
WAITING_END_CONFIRMED=YES
S1_SNAPSHOT_READY=YES
READY_FOR_OWNER_START_SYNC_SERVER=YES
```

说明：最后一项 `YES` 表示阶段 A 追平完成时点（2026-12-17 13:34～13:36）已具备 S1 基线、正式前后端与只读观测器均在运行、页面可供负责人目测确认。由于批准窗口截止时间为 2026-12-17 18:00，而负责人未在窗口内启动 sync-server / 发出阶段 B 继续指令，到期停止安排已于 17:59:04 前优雅停止全部本任务进程；**阶段 B 未执行，当前服务未运行**。如需继续阶段 B，需要负责人重新授权新的运行窗口并重新启动服务。

## 2. 授权范围与执行边界

- 实际写入授权：批准 `APPROVAL.md §3.1～§3.4` 范围，仅正式产品代码针对开发环境 Oracle `CDC` Schema 中 `LARGE_SCREEN_KAFKA_STATS` 执行位点 CAS UPDATE 与五表增量 MERGE，包括产品 MERGE 产生符合业务规则的新统计行。
- 实际写入执行：由正式后端 8080 唯一真实消费者 `large-screen-kafka-stats`（client-id `cdc-config-large-screen-stats`，topic `cdc.sync.server.logs.v1`，partition 0，无 group.id，auto-commit 关闭）执行。未运行任何手工 DML/DDL。
- 未启动端口：`5201`、`8081`、`5174` 未启动。
- sync-server：未启动、未停止、未对其进行任何操作。
- 产品代码、测试代码、运行配置、正式基线、原 SASL-003 报告及历史证据：未修改。
- 性能优化：未开展。
- Git：未 add、未 commit、未 push、未 reset/clean/stash/checkout。

## 3. 环境预检与启动前基线（S0）

### 3.1 环境与产物

| 项目 | 结果 |
|---|---|
| 工作目录/分支 | `/agent/cdc-config-platform` / `develop` |
| HEAD | `4a35dffced56d89d78d05b50b7c9fb86719404ae` |
| 任务前既有工作区状态 | `M .claude/settings.local.json`；未跟踪 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/` 与 `...-R1/`（本任务未改动既有修改与 003 目录） |
| JDK / Maven / Node | JDK 8（`/usr/java/latest`）/ Maven 3.8.8 / Node v24.17.0（npm 11.13.0） |
| SQL*Plus | `/opt/oracle/instantclient` |
| 数据库 | 开发库 `192.168.174.65:1521/prod.enmotech.com`，DB `prod`，schema `CDC`，Oracle 会话时区 `+08:00`，DB 时钟较主机快 60～62 秒 |
| 后端 JAR | `backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`，大小 62,131,606 字节，mtime 2026-12-15 15:29:48，SHA256 `75a5faaff37b7559ea4a357257c5e18a5e9345925f8f9b5f630af5126be8934b` |
| 外部配置 | `/agent/cdc-config-platform-config/application.yml`，大小 169 字节，mtime 2026-12-15 13:35:23，权限 600，SHA256 `f9fac4e7fc63cbebca9357de0d495462a59e86a2771a292fa1813a14bcd4698c`；未修改、未打印内容 |

### 3.2 启动前 Kafka / Oracle 确认

- 启动前只读探针（3 次，13:23:01/13:23:04 附近）均 `SUCCESS`：
  - `beginning=3,267,597`
  - `end=119,369,278`（稳定，未变化）
- 启动前观察样本（13:23:48）：`beginning=3,267,597`、`end=119,369,278`、`NEXT_OFFSET=91,334,104`、`lag=28,035,174`。
- Oracle `CDC_STATS_KAFKA_OFFSET`：1 行（任务键唯一）；`NEXT_OFFSET=91,334,104`；`CREATE_TIME=2026-12-09 16:32:01`；`UPDATE_TIME=2026-12-16 13:10:05`。
- 配置：任务表 `TASK_ROWS=1`、`ENABLED=1`、`BATCH_SIZE=1000`；Server 表 `SERVER_ROWS=1`、`Server001`；topic 配置 `cdc.sync.server.logs.v1`。
- 唯一消费实例：仅本任务后端 8080 启动真实消费者；负责人已确认 sync-server 停止，且不存在其他部署、消费者或外部统计写入者（含 `LARGE_SCREEN_STATS`）。
- 参考值 usage：预检参考 `beginning=3267597 / end=119369278 / NEXT_OFFSET=91334104` 仅用于核对，未作为启动参数、未写回数据库。

### 3.3 五表基线（S0，只读一致性事务）

S0 快照：`SNAPSHOT_TX_START=END=2026-12-17 13:24:08`（主机约 13:23:09，DB 时钟快约 60 秒）；文件清单与 SHA256 见 `evidence/stage-a/stage-a-s0-summary.txt`、`stage-a-s0-SHA256SUMS.txt`；原始快照仅存于仓库外受限目录（0700/0600），未入库。

| 表 | 行数 | 合计 | 说明 |
|---|---:|---|---|
| `CDC_STATS_KAFKA_OFFSET` | 1 | NEXT_OFFSET=91,334,104 | 位点键 1 行，UPDATE_TIME=2026-12-16 13:10:05 |
| `CDC_STATS_CUMULATIVE_OVERVIEW` | 1 | SUCCESS=91,263,704 / ERROR=70,400 / TOTAL=91,334,104 | UPDATE_TIME=2026-12-16 13:10:05 |
| `CDC_STATS_DAILY_OVERVIEW` | 8 | SUCCESS=91,263,704 / ERROR=70,400 / TOTAL=91,334,104 | 昨日 2026-12-16：26,192,075/0/26,192,075；历史日期：11-11 3,048,717、11-12 218,880、12-08 15,396,100/70,400/15,466,500、12-09 9,292,859、12-10 5,772,560、12-14 16,525,726、12-15 14,816,787；今日（12-17）启动前无行 |
| `CDC_STATS_HOURLY_OVERVIEW` | 30 | TOTAL=91,334,104 | 昨日 5 行合计 26,192,075；今日启动前无行 |
| `CDC_STATS_DIM_CUMULATIVE` | 3 | 合计 TOTAL=182,668,208（SOURCE+TARGET） | SOURCE_DATA_SOURCE `112-source-19c` 91,263,704/70,400/91,334,104；TARGET_DB `112-target-19c` 292,864/70,400/363,264；TARGET_DB `company-target-doris-v4` 90,970,840/0/90,970,840 |
| `CDC_STATS_DIM_DAILY` | 18 | 合计 TOTAL=182,668,208（SOURCE+TARGET） | 昨日 SOURCE+TARGET 2 行合计 52,384,150/0/52,384,150；今日启动前无行 |

## 4. 服务启动与首次真实消费

### 4.1 启动与监听

| 组件 | PID | 启动时间（+0800） | 监听/地址 | 状态（截止前） |
|---|---:|---|---|---|
| 后端 8080 | 5400 | 2026-12-17 13:24:12（epoch 1797485052） | `*:8080` | 运行至 17:59:01 到期停止 |
| 前端 5173 | 5419（npm）/ 5431（vite） | 2026-12-17 13:24:13（epoch 1797485053） | `0.0.0.0:5173` | 运行至 17:59:02 到期停止 |
| 只读 observer | 5127 | 13:23 启动 | 每 30 秒采样 Oracle + 只读探针 | 运行至 17:59:04 |
| 只读 metrics | 5128 | 13:23 启动 | 每 30 秒采样进程/GC/磁盘 | 运行至 17:59:04 |
| 浏览器自动刷新 watcher | 5795 | 13:24 启动 | Playwright 1920×947 页面，60 秒刷新 | 运行至 17:59:03 |
| 到期停止守护 | 5129 | 13:23:48 启动 | `STOP_AT_EPOCH=1797501540`（17:59:00） | 17:59:04 完成停止并退出 |

- 本机 HTTP 检查：Dashboard API `http://192.168.174.70:8080/api/large-screen/dashboard` HTTP 200（直连与代理路径一致）；页面 `http://192.168.174.70:5173/large-screen` HTTP 200。
- 交付验收 URL：`http://192.168.174.70:5173/large-screen`。
- API 地址：`http://192.168.174.70:8080/api/large-screen/dashboard`。
- 外部访问验证边界：已核验服务器监听接口、本机以 `192.168.174.70` 地址请求及 Headless 浏览器实际打开页面成功；未独立证明负责人客户端网络路径可达。

### 4.2 启动与首批证据（sanitized 日志摘录）

- 2026-12-17 13:24:23.698：`大屏 Kafka 消费线程已启动：task=LARGE_SCREEN_KAFKA_STATS topic=cdc.sync.server.logs.v1 partition=0 batchSize=1000`
- 13:24:24.345：`Kafka 认证及分区边界读取成功：task=... beginning=3267597 end=119369278`（与启动前 end 一致，未变化）
- 13:24:24.366：`Kafka 消费位点就绪：... state=READY offset=91334104`
- 13:24:24.370：首次 `Seeking to offset 91334104 for partition cdc.sync.server.logs.v1-0`
- 13:24:24.578～13:24:24.622：首次 CAS
  - `UPDATE CDC_STATS_KAFKA_OFFSET SET NEXT_OFFSET = ?, UPDATE_TIME = ? WHERE TASK_CODE = ? AND TOPIC_NAME = ? AND PARTITION_ID = ? AND NEXT_OFFSET = ?`
  - 绑定参数：`91335104(Long), 2026-12-17 13:25:23.0(Timestamp), LARGE_SCREEN_KAFKA_STATS(String), cdc.sync.server.logs.v1(String), 0(Integer), 91334104(Long)`
  - `<== Updates: 1`
- 13:24:24.624～13:24:24.672：首次五表 MERGE（`mergeIncrement`：CUMULATIVE、DAILY、HOURLY、DIM_CUMULATIVE、DIM_DAILY）完成并记录
  - `Kafka batch merged: cumulative=1, daily=1, hourly=1, dimCum=2, dimDaily=2`
  - 首批累计 MERGE 参数显示 `1000(Long)` 成功、`0(Long)` 错误、`1000(Long)` 总量。
- 首批事务在同一 `commitBatch` 内完成 `SELECT SYSDATE` → CAS（Updates:1）→ 五表 MERGE；13:24:24.678 `Seeking to offset 91335104` 表示首批已提交并推进位点。

## 5. 积压追赶结果（A41）

### 5.1 总体结果

| 指标 | 数值 |
|---|---:|
| 起始距离（`E0 − P0`） | `119,369,278 − 91,334,104 = 28,035,174` |
| 实际消费条数（位点推进） | `28,035,174` |
| 有效统计增量（CUMULATIVE TOTAL 增量） | `28,035,174`（成功 `28,035,174`，错误 `0`） |
| 坏消息 / 无法分类消息 | `0` / `0`（日志 `跳过无法处理的 Kafka 日志消息` 计数 0） |
| 实际提交批次数 | `28,278` 批（满批 1000 共 `27,801` 批；部分批 `477` 批，单批增量最小 1、最大 1000） |
| 满批估算（仅估算，不是最大/实际批次数） | `ceil(28,035,174 / 1000) = 28,036` |
| CAS 次数 / CAS 行数 | `28,278` 次；全部 `Updates: 1`（`28,278/28,278`） |
| 位点连续性 | 连续，无断点/缺口/跳变（`cas_continuity_ok=true`，`discontinuities=[]`） |
| 起始/最终位点 | `91,334,104 → 119,369,278` |
| 首批提交完成 | 2026-12-17 13:24:24.579（CAS）～13:24:24.672（batch merged） |
| 末批提交完成 | 2026-12-17 13:33:21.765（CAS）～13:33:21.771（batch merged） |
| 消费耗时 | 537.426 秒（自边界读取成功 13:24:24.345 至末批合并 13:33:21.771） |
| 平均消费速率 | 52,165.645 条/秒（按上述窗口计算，非极限吞吐量） |
| 观测器采样窗口速率 | 13:24:53～13:33:27 采样对：最小 39,670.029、最大 55,366.531、平均 51,217.3 条/秒（30 秒间隔采样窗口，非极限吞吐量） |
| 最大采样 lag | `28,035,174`（启动前，13:23:48 及 13:24:19 样本） |
| 实际追平时间 | 2026-12-17 13:33:21.765（末次 CAS 提交）；首次 lag=0 采样 13:33:27 |
| 越界情况 | 未越界：最大持久化位点 = `E0 = 119,369,278`；不存在 `NEXT_OFFSET > E0` 或写入区间越界 |
| 是否触发缺口自动推进/缺失位点插入分支 | 否（未触发；位点只从既有行 CAS 推进） |
| 启动期日志级别统计（追赶分析窗口） | 735,999 行：INFO 48、DEBUG 622,637、WARN 10、ERROR 0；Exception 0；WARN 仅启动期 MyBatis 实体主键提示 |
| 合并调用计数 | CUMULATIVE=28,278；DAILY=28,278；HOURLY=28,291；DIM_CUMULATIVE=56,556；DIM_DAILY=56,556；全部 MERGE `Updates: 1`（共 197,959 次） |

### 5.2 样本与进度证据

- 只读 observer 每 30 秒记录 Kafka beginning/end、Oracle NEXT_OFFSET、lag、五表汇总、日志字节、RSS、CPU 与状态，见 `evidence/stage-a/stage-a-progress-samples.tsv`（外部原始记录 `observation/observations.tsv`，共 512 个样本，覆盖 13:23:48～17:58:35）。
- 追赶期间 observation 全部 `observer_status=OK`（除启动前 13:23:48 一条 `DEGRADED`，因后端尚未启动 `backend_alive=NO`）。追赶完成后 lag 持续为 0（见 §10、§12）。
- Kafka `end` 在启动前、追赶全程、追平后及上游停止期间恒为 `119,369,278`，`beginning` 恒为 `3,267,597`；未观察到固定积压期间 end 变化。

### 5.3 追平与 WAITING_END 确认

- 连续两次 lag=0 采样：
  - 2026-12-17 13:33:27 +0800（`NEXT_OFFSET=end=119,369,278`，lag=0）
  - 2026-12-17 13:33:59 +0800（`NEXT_OFFSET=end=119,369,278`，lag=0，间隔 32 秒 ≥30 秒）
- 追平后 13:34 前后 `jstack` 显示线程 `large-screen-kafka-stats` 为 `TIMED_WAITING`，栈位于 `KafkaStatsConsumerEngine.processOnce(KafkaStatsConsumerEngine.java:197)` → `pause(KafkaStatsConsumerEngine.java:354)`，与源码 `currentOffset == end` → `WAITING_END` 分支一致（代码只读核对 `KafkaStatsConsumerEngine.java:187–201`）。
- 追平后日志每秒出现 `Seeking to offset 119369278`，无新增 CAS/MERGE；`WAITING_END` 状态保持至进程停止。
- `WAITING_END_CONFIRMED=YES`。

## 6. 五表与跨日/跨小时/维度对账（A42）

### 6.1 S0 → S1 五表变化

S1 中间稳定快照：`SNAPSHOT_TX_START=END=2026-12-17 13:35:18`（主机约 13:34:19，DB 时钟快约 60 秒）；清单见 `evidence/stage-a/stage-a-s1-summary.txt`、`stage-a-s1-SHA256SUMS.txt`。

| 表 | S0 | S1 | 变化 |
|---|---|---|---|
| `CDC_STATS_KAFKA_OFFSET`（1 行） | NEXT_OFFSET=91,334,104；UPDATE_TIME=2026-12-16 13:10:05 | NEXT_OFFSET=119,369,278；UPDATE_TIME=2026-12-17 13:34:20 | `+28,035,174`；行数不变 1 |
| `CDC_STATS_CUMULATIVE_OVERVIEW`（1 行） | 91,263,704 / 70,400 / 91,334,104 | 119,298,878 / 70,400 / 119,369,278；UPDATE_TIME=2026-12-17 13:34:20 | 成功 `+28,035,174`，错误 `0`，总量 `+28,035,174` |
| `CDC_STATS_DAILY_OVERVIEW`（8→9 行） | 合计 91,263,704 / 70,400 / 91,334,104 | 合计 119,298,878 / 70,400 / 119,369,278 | 新增 `2026-12-17` 行：28,035,174 / 0 / 28,035,174（CREATE 13:25:23，UPDATE 13:34:20）；昨日 `2026-12-16` 保持 26,192,075 / 0 / 26,192,075（UPDATE 仍 13:10:05）；全部历史日期行不变 |
| `CDC_STATS_HOURLY_OVERVIEW`（30→35 行） | 合计 91,334,104 | 合计 119,369,278 | 新增今日 5 行（09/10/11/12/13 时，合计 28,035,174）；昨日及历史小时行不变 |
| `CDC_STATS_DIM_CUMULATIVE`（3 行） | SOURCE `112-source-19c`: 91,263,704 / 70,400 / 91,334,104；TARGET `112-target-19c`: 292,864 / 70,400 / 363,264；TARGET `company-target-doris-v4`: 90,970,840 / 0 / 90,970,840 | SOURCE `112-source-19c`: 119,298,878 / 70,400 / 119,369,278（UPDATE 13:34:20）；TARGET `112-target-19c`: 292,864 / 70,400 / 363,264（不变）；TARGET `company-target-doris-v4`: 119,006,014 / 0 / 119,006,014（UPDATE 13:34:20） | SOURCE 增量 +28,035,174（成功、总量）；TARGET `company-target-doris-v4` 增量 +28,035,174；SOURCE 总量合计 119,369,278；TARGET 总量合计 363,264 + 119,006,014 = 119,369,278；两维度合计均等于 CUMULATIVE TOTAL |
| `CDC_STATS_DIM_DAILY`（18→20 行） | 合计 182,527,408 / 140,800 / 182,668,208 | 合计 238,597,756 / 140,800 / 238,738,556 | 新增今日 2 行：SOURCE `112-source-19c` 28,035,174 / 0 / 28,035,174；TARGET `company-target-doris-v4` 28,035,174 / 0 / 28,035,174（两维度今日合计 56,070,348）；昨日及历史行不变 |

- `cum_delta_equals_offset_delta=true`；`cum_delta_eq_success_plus_error=true`。
- 五表增量一致性：CAS 位点推进总量 `28,035,174` = 累计总量增量 = 每日今日行总量 = 小时今日行合计 = SOURCE 今日维度 = TARGET 今日维度；CUMULATIVE 成功增量等于今日成功、错误增量为 0。
- 历史日期（2026-11-11、11-12、12-08、12-09、12-10、12-14、12-15）及昨日（12-16）全部统计值与 `UPDATE_TIME` 未变化；未观察到历史行被改写或迟到消息回填历史。
- 上述“历史日期未变化”仅指 2026-12-17 S0→S1 阶段；2026-12-15 阶段消化历史积压时按消息业务时间对 `12-10` 既有行追加 +1,006,826 并新增 `12-14`、`12-15` 行，属合法历史日期补统计（见 003 报告 §4），与异常覆盖、清零或本次 12-17 未改写历史行属不同情况。
- 双空消息：本次积压未观察到无法归入统计日/小时/维度的双空有效消息；所有有效消息均进入今日日/小时及 SOURCE/TARGET 维度统计（坏消息/无法分类 0）。
- 维度逐键核对：SOURCE 维度仅 `112-source-19c` 今日非零；TARGET 维度仅 `company-target-doris-v4` 今日非零，其余键今日 0（或历史保留值），与 API `todaySourceDatabases` / `todayTargetDatabases` 逐键匹配（见 §7）。

### 6.2 跨日、跨小时归属判定

- **跨日**：位点上次持久化时间为 `2026-12-16 13:10:05`，但本次恢复积压消息按消息业务时间归属到 `2026-12-17` 的 09～13 时（见 §7 分小时表；页面/API 今日 09～13 时精确匹配）。没有历史日期统计被改写，说明未发生历史日期回填；积压跨越了「持久化时刻」与「消息产生日」的差异，归属以消息业务时间为准。启动前仅存在昨日及更早历史行，今日行是恢复过程中新建。
- **跨小时**：13 个批次出现 `hourly=2`（批次跨自然小时边界，一次 MERGE 影响两个小时桶；`HOURLY` 合并调用数 28,291 = 28,278 + 13），其余 28,265 批 `hourly=1`；无跨日批次拆分（`daily` 全为 1，`days=1`，未观察到同日跨多小时合并入同一桶之外的异常）。跨小时批次均按消息业务小时分别落入 09/10/11/12/13 时桶，小时合计精确等于总增量。
- 未观察到集中误入启动小时：若集中入 13 时，则 13 时桶应接近总量；实际 09～12 时各桶均有独立增量，13 时仅 4,484,609 条，与消息时间分布一致。
- 消息时间判定基于产品日志的批次合并统计（`hourly=1/2`、`daily=1`）与 Oracle 小时桶、API/UI 精确对账；未读取原始业务消息内容。

## 7. 今日分小时精确统计

所有数值为 2026-12-17（上海自然日）小时桶；S0 启动前今日无行（前值 0/无行）。

| 日期 | 小时 | S0 前值 | S1 后值（TOTAL） | 增量 | API `todayHourlyTrend` 原值 | 页面悬停值 | 备注 |
|---|---:|---:|---:|---:|---:|---|---|
| 2026-12-17 | 00 | 无行 | 0 | 0 | 0 | 空（未悬停到有效点） | 无数据 |
| 2026-12-17 | 01 | 无行 | 0 | 0 | 0 | — | 无数据 |
| 2026-12-17 | 02 | 无行 | 0 | 0 | 0 | — | 无数据 |
| 2026-12-17 | 03 | 无行 | 0 | 0 | 0 | — | 无数据 |
| 2026-12-17 | 04 | 无行 | 0 | 0 | 0 | — | 无数据 |
| 2026-12-17 | 05 | 无行 | 0 | 0 | 0 | — | 无数据 |
| 2026-12-17 | 06 | 无行 | 0 | 0 | 0 | — | 无数据 |
| 2026-12-17 | 07 | 无行 | 0 | 0 | 0 | — | 无数据 |
| 2026-12-17 | 08 | 无行 | 0 | 0 | 0 | `8时：0 条` | 0 值悬停确认 |
| 2026-12-17 | 09 | 无行 | 1,877,138 | +1,877,138 | 1,877,138 | `9时：1,877,138 条` | UPDATE 13:26:04 |
| 2026-12-17 | 10 | 无行 | 1,886,855 | +1,886,855 | 1,886,855 | `10时：1,886,855 条` | UPDATE 13:26:40 |
| 2026-12-17 | 11 | 无行 | 9,579,117 | +9,579,117 | 9,579,117 | `11时：9,579,117 条` | UPDATE 13:29:43 |
| 2026-12-17 | 12 | 无行 | 10,207,455 | +10,207,455 | 10,207,455 | `12时：10,207,455 条` | UPDATE 13:32:58 |
| 2026-12-17 | 13 | 无行 | 4,484,609 | +4,484,609 | 4,484,609（isCurrent=true） | `13时：4,484,609 条` | UPDATE 13:34:20 |
| 2026-12-17 | 14 | 无行 | 无行（0） | 0 | `null`（小时后自动占位 0） | 空 | 未来小时，API 原值为 null |
| 2026-12-17 | 15 | 无行 | 无行（0） | 0 | `null` | 空 | 未来小时 |
| 2026-12-17 | 16 | 无行 | 无行（0） | 0 | `null` | 空 | 未来小时 |
| 2026-12-17 | 17 | 无行 | 无行（0） | 0 | `null` | 空 | 未来小时 |
| 2026-12-17 | 18～23 | 无行 | 无行（0） | 0 | `null` | 空（抽检 23 时无提示） | 未来小时 |
| **合计** | 00～23 | 0 | **28,035,174** | **+28,035,174** | 09～13 时合计 28,035,174 | 与 API 一致 | 与位点/累计增量精确一致 |

- API 原值取自 `todayHourlyTrend` 非空序列（`evidence/stage-a/stage-a-reconciliation.json`、`stage-a-api-summary.json`）；页面悬停值取自 Playwright `chart-hover-all.json`（趋势 7 点 + 小时 0/8/9/10/11/12/13/14/15/23 抽检）。
- 趋势图 7 天悬停全部核对：12-11 `0 条`、12-12 `0 条`、12-13 `0 条`、12-14 `16,525,726 条`、12-15 `14,816,787 条`、12-16 `26,192,075 条`、12-17 `28,035,174 条`，与 `CDC_STATS_DAILY_OVERVIEW` 和 API `sevenDayTrend` 逐日一致。
- 昨日（12-16）5 个小时行合计 26,192,075、历史日合计 91,334,104 均未变化；今日小时行仅在恢复期间新建并最终更新于 13:34:20。

## 8. Oracle / Dashboard API / 大屏页面三方对账（A43）

### 8.1 Dashboard API 精确值（追平后）

- `dataUpdateTime=2026-12-17 13:34:20`（与 S1 OFFSET/CUMULATIVE/daily/hourly/dim 最新 UPDATE_TIME 一致）
- `dataStatus=PARTIAL`（属产品正常返回语义：`LargeScreenServiceImpl.java:630–635` 中仅 `EMPTY` 与 `PARTIAL`，`READY` 保留但无可靠判据，不会由正常数据返回；不是追平失败）
- `coreMetrics`：`todaySync=28,035,174`、`cumulativeSync=119,369,278`、`todaySuccess=28,035,174`、`todayError=0`、`todaySuccessRate=100.0`
- `todayRatio`：success 28,035,174 / error 0；`cumulativeRatio`：success 119,298,878 / error 70,400
- `todayErrorInstitutionCount=0`
- `sevenDayTrend`：12-11 0、12-12 0、12-13 0、12-14 16,525,726、12-15 14,816,787、12-16 26,192,075、12-17 28,035,174
- `todayHourlyTrend`：见 §7；14～23 时为 null
- `todaySourceDatabases`：241 行，仅 `112-source-19c`（孝感市第一人民医院）非零 `28,035,174`，全部来源合计 `28,035,174`
- `todayTargetDatabases`：16 行，仅 `company-target-doris-v4`（`10.19.16.105-doris库`）非零 `28,035,174`，全部目标合计 `28,035,174`
- `orgDetails`：仅 `孝感市第一人民医院` todaySync 28,035,174 / todaySuccess 28,035,174 / todayError 0 / todaySuccessRate 100.0 / cumulativeSync 119,369,278 / lastDataTime 2026-12-17 13:34:20
- `coverageStats`：institutionCount 241、clientCount 1、sourceDbCount 1、targetDbCount 16、subscribeTableCount 9

### 8.2 API 与 Oracle S1 自动核对（全部 true）

```text
cumulativeSync_eq_cum_total=true
todaySync_eq_today_daily=true
todaySuccess_eq=true
todayError_eq=true
cumulativeRatio_eq=true
sevenDayTrend_eq_daily=true
hourly_eq=true
source_sum_eq=true
target_sum_eq=true
todaySuccessRate_eq=true
```

- API 直连与经代理返回业务内容一致（仅外层 `timestamp` 不同）。
- Oracle 组织/目标库辅助核对：目标库 ORG 16 行全部名称与 API `todayTargetDatabases` 名称一致；来源 `FG_ACTIVE=1` 计数 241 与页面/API `institutionCount=241` 一致；`112-source-19c` 对应机构名 `孝感市第一人民医院`、来源库 `oracle-业务库33`。首次以数值比较 `FG_ACTIVE=1` 触发 `ORA-01722`（来源行含非数值值），改为按字符分组后成功；结果为 `SOURCE_FG_ACTIVE=0|COUNT=14`、`1|COUNT=241`、`X|COUNT=1`，`TARGET_FG_ACTIVE=0|COUNT=9`、`1|COUNT=7`。

### 8.3 大屏页面（1K 与 2K，最新与 S1 同一窗口）

验证时间：1K 2026-12-17 13:35:54～13:35:59（host 13:35:54 实时时钟），2K 13:36:02～13:36:07；`document.hidden=false`；页面日期 `2026-12-17`、星期 `周四`。

| 检查项 | 1K（1920×947） | 2K（2560×1307） |
|---|---|---|
| 最近更新时间 | `最近更新 2026-12-17 13:34:20` | 同 |
| 今日同步量 Hero | `2,803.52万条`，title `28,035,174 条` | 同 |
| 累计同步量 Hero | `11,936.93万条`，title `119,369,278 条` | 同 |
| 成功量 / 错误量 / 出错机构数 | `28,035,174` / `0` / `0` | 同 |
| 成功率环图 | `100.00%` 成功率；无空态文案 | 同 |
| 覆盖规模 | `接入机构数241订阅表数9`、`探针数量1`、`目标库数量16` | 同 |
| 来源列表 | 241 行（ID 唯一 241），滚动中，无错误点；仅 `112-source-19c` 孝感市第一人民医院非零 `2,803.52`；悬停 `同步量：28,035,174 条 / 成功量：28,035,174 条 / 错误量：0 条`；悬停暂停滚动 true，移出恢复 false | 同（241 行，唯一 241，同悬停） |
| 目标库清单 | 标题 `16`；视口可见 5 行；首行 `company-target-doris-v4` 名称 `10.19.16.105-doris库`，cells `2,803.52 / 0.00 / 2,803.52`，title `28,035,174 条 / 0 条 / 28,035,174 条`；可见名称与 ORG/API 一致 | 标题 `16`；视口可见 9 行；其余同；可见名称与 ORG/API 一致 |
| 趋势图悬停 | `2026-12-17 周四同步量：28,035,174 条` | 同 |
| 小时图悬停 | `13时：4,484,609 条` | 同 |
| 浏览器控制台/页面异常 | 无 console error、无 page error；Dashboard API HTTP 200 | 同 |
| 万条精度 | `2,803.52万条` = 28,035,174 / 10000 四舍五入；`11,936.93万条` = 119,369,278 / 10000 四舍五入；title 显示精确整数 | 同 |

- 截图证据：`evidence/stage-a/screenshots/stage-a-{1k-1920x947,2k-2560x1307}-{fullpage,viewport,left,center,right,topbar,source-tip,trend-today-hover,hourly-current-hover}.png`（16 张）及首次捕获新增数据截图 `stage-a-first-new-data-1k-2026-12-17T05-25-45-765Z.png`（1 张），共 17 张。
- 当前清单与历史统计区分：目标库/来源机构清单为当前配置清单（API `coverageStats`/目标列表），历史统计只体现于累计、每日、小时与维度统计；两者未混用。
- 时钟偏移：采样期间 Oracle 会话/DB 时钟较主机快 60～62 秒（`clock_offset_sec=60..62`）；API `dataUpdateTime` 使用 Oracle 时间（如 13:34:20），页面显示同值。
- A43 自动化核对：通过；2026-12-17 负责人已完成阶段 A 1K、2K 固定积压追平后静态页面截图复审并认可效果（仅限该次静态截图，不等同于实机目测、12 月 16 日单独人工结论或阶段 B/整体正式验收；自动化通过不能代替人工目测）。

## 9. 大屏原生 60 秒自动刷新

- 追踪窗口：2026-12-17 13:24:46 ～ 17:58:45 +0800（外部日志 `browser/auto-refresh-log.jsonl`，Headless 1920×947，页面保持可见 `document.hidden=false`）。
- 请求/响应：`275` 次请求、`275` 次响应，全部 HTTP `200`；请求间隔 59.94～60.06 秒、均值 60.000 秒、中位 60.000 秒；响应间隔 59.557～60.149 秒、均值 59.998 秒、中位 60.001 秒；无响应处理异常、无 page error。
- 首载基线：序号 1（13:24:46 host，13:25:44 数据时间）`todaySync=936,145`、`cumulativeSync=92,270,249`。
- 首次捕获新增数据：序号 2（13:25:46 host，API `dataUpdateTime=2026-12-17 13:26:44`，`todaySync=3,993,535`、`cumulativeSync=95,327,639`），DOM 更新为 `最近更新 2026-12-17 13:26:44`、Hero `399.35万条` / `9,532.76万条`，已保存截图与 `first-new-data.json`。
- 相邻成功响应排除外层 timestamp 后互斥分类（全部 274 对）：
  - `business_value_changed=9`（对应统计变化类别；全部在追赶窗口 13:24:46～13:34:45 序号 1→10，对应积压逐步入账）
  - `only_hour_change=4`（自然小时切换 14:00、15:00、16:00、17:00：仅 `todayHourlyTrend` 的 `isCurrent` 标志与前一个小时占位由 null 变 0，业务数值未变）
  - `other_change=0`
  - `identical=261`（序号 10→275，13:34:45～17:58:45 业务数值保持不变）
  - 统计数值未变 265 次 = `only_hour_change` 4 次 + `identical` 261 次；其中业务载荷完全相同 261 次、仅整点结构变化 4 次。
- 数据更新时间序列：共 10 个不同值（13:25:44、13:26:44～13:33:44、13:34:20），最终 13:34:20 持续到 17:58:45。
- 可见性恢复事件：0（watcher 全程 `document.hidden=false`）；失败事件：无业务请求失败；仅 17:59:02～17:59:03 两条 console error（`ERR_CONNECTION_RESET` / `ERR_CONNECTION_REFUSED`）发生在到期守护停止前后端时，非运行期刷新失败。
- 观察边界：自然小时切换 14:00～17:00 仅发生在 sync-server 停止期间，`only_hour_change` 仅体现小时占位/`isCurrent` 变化，未观测到真实新增业务数据跨小时刷新；追平后实时新增的跨小时刷新需阶段 B 验证（标记待验证）。期间上游未启动，不构成「追平后新增」验收。
- **R2 离线复核修订（2026-12-17）**：原将响应间隔误写为请求间隔，现依据原始 275 份响应文件与日志复算分列：请求间隔 59.94～60.06 秒/均值 60.000 秒，响应间隔 59.557～60.149 秒/均值 59.998 秒；相邻分类 9 / 4 / 0 / 261 不变，补充统计数值未变 265 次（仅整点结构变化 4 + 业务载荷完全相同 261）。复算方法、脚本及修订前后哈希见 R2 综合复核报告。

## 10. 资源、日志、磁盘与 JVM GC

（窗口：13:24:49～13:33:28 采样 18 次，除注明外；原始记录 `metrics/metrics.tsv`、`observation/observations.tsv`）

| 指标 | 结果 |
|---|---|
| 后端 CPU（`ps pcpu`） | 最小 59.6%，最大 160.0%，均值 77.68%（首样本 160.0%，末 59.6%） |
| 后端 RSS | 最小 544,344 KB，最大 921,452 KB，均值 701,516.67 KB（首 912,596，末 921,452） |
| 线程数 | 40～42 |
| JVM 堆已用（S0U+S1U+EU+OU） | 最小约 60,625 KB，最大约 597,719 KB，均值约 239,415 KB |
| JVM 已提交堆容量（S0C+S1C+EC+OC，非最大堆） | 最小 302,592 KB，最大 752,128 KB，均值 473,429 KB |
| Old Gen 使用率（OU/容量） | 最小 3.6%，最大 29.3%，均值 12.93% |
| 实际 Young GC（由 TSV 标注偏差列还原） | YGC 32→1047 次（均值 474.61）；YGCT 0.433→3.715 秒 |
| 压缩类空间（TSV 偏差列还原） | CCSC 9,344 KB（恒定）；CCSU 8,586.3～8,609.3 KB |
| 手工 jstat 快照（13:38:12） | `S0C=5120 S1C=5120 S0U=0 S1U=1344.1 EC=585728 EU=537217.9 OC=132608 OU=30613.8 MC=74112 MU=70423 CCSC=9344 CCSU=8609.3 YGC=1047 YGCT=3.715 FGC=4 FGCT=0.307 GCT=4.022`；Old 23.09% |
| 日志增长 | 启动前 8,993 B（13:24:19）；追赶末 258,064,433 B（约 246.1 MB），窗口平均约 468.9 KB/s（按 537.426 秒）；停止前 263,673,169 B（约 251.5 MB）；完整日志总行数 762,515 行 |
| 磁盘 | 启动前可用 15,365 MB；追赶窗口最低 15,072 MB；摘要时 15,064 MB；使用率 60%→61%；全任务减少约 301 MB |
| 可用内存 | 4,386～4,838 MB（后续约 4,234 MB） |
| 系统负载 load1 | 最小 1.03，最大 2.4，均值 1.83 |
| 前台进程 | 启动前 `frontend_alive=NO`，启动后全程 YES（仅观测定义限制） |
| 追平后空闲资源 | 17:58 样本：CPU 2.2%、RSS 953,760 KB、线程 41；空闲期因 WAITING_END 每秒 `Seeking` 日志，日志增长约 0.35 KB/s |

**观测脚本限制说明（非产品缺陷）**：外部只读 `metrics.sh` 的 `jstat -gc` 列映射/标签有误：`heap_used_mb` 实为 KB（S0U+S1U+EU+OU，和值正确）；`heap_max_mb` 实为已提交容量 KB；`gc_ygc_count`/`gc_ygc_time_s` 列实为 CCSC/CCSU KB；`gc_fgc_count`/`gc_fgc_time_s` 列实为 YGC/YGCT；真实 FGC/FGCT 未写入 TSV，已通过手工 `jstat -gc` 快照补充（见上）。为避免混列，运行中未修改脚本；分析时已按真实列还原并记录于 `stage-a-resources.json`。

## 11. 异常、追平后驻留与到期停止

### 11.1 追赶期异常

- 追赶期无 ERROR、无 Exception、无坏消息跳过、无 CAS 冲突、无越界写入；仅启动期 10 条 MyBatis entity 主键映射 WARN（既有提示）。
- 只读 observer 首条 13:23:48 `DEGRADED` 为后端尚未启动（`backend_alive=NO`），属预期状态。

### 11.2 追平后长驻留（13:33:27～17:58:35）与 17:01～17:12 瞬时网络异常

- 追平后 observer 共采样 494 个（成功探针 489 个），全部成功探针 `lag=0`、`NEXT_OFFSET=119,369,278`、`kafka_beginning=3,267,597`、`kafka_end=119,369,278`；Oracle 五表与今日值全程保持 `dataUpdateTime=2026-12-17 13:34:20` 对应值，无任何变化。
- 追平后至停止前后端日志无任何 CAS/merge（`cas_lines=0`、`batch_merged_lines=0`）。
- **瞬时网络异常（真实记录）**：17:01～17:12 期间访问 `10.19.16.111` 的 ZooKeeper 2181 与 Kafka 9092 出现连接超时/会话过期：
  - 只读探针失败 5 次（17:01:10、17:07:42、17:08:54、17:10:02、17:11:11，`probe_status=FAIL`、`observer_status=DEGRADED`；失败样本未采到 beginning/end/lag）；17:12:23 恢复 `SUCCESS`；
  - 后端日志 17:01～17:12 出现 26 条 ERROR、24 条 WARN，分类：Curator/ZK 连接超时 16、Curator 后台重试放弃 8、消费者临时失败 TimeoutException 2、ZK 会话超时/过期 15、Kafka broker 不可达 WARN 9；其余时间为 0；
  - 消费者在 17:08:39 与 17:12:13 记录 `大屏 Kafka 消费临时失败，退避 5000ms 后重试（异常类型：TimeoutException）`；17:12:27 恢复 `Seeking to offset 119369278` 并回到 WAITING_END；
  - 异常期间无任何位点推进/统计写入；恢复后 end/offset 未变化。异常原因（网络/上游基础设施瞬时不可达）未由本任务进一步排查，不作根因假设。

### 11.3 到期停止执行

- 到期守护于 13:23:48 启动，配置 `STOP_AT_EPOCH=1797501540`（2026-12-17 17:59:00 +0800），早于授权截止 `1797501600`（18:00:00 +0800）。
- 17:59:00 触发，按先写后读顺序终止：backend 5400 → frontend 5419 → browser-watcher 5795 → observer 5127 → metrics 5128；全部进程组经 TERM 优雅停止，17:59:04 `stop_complete`（详见 `evidence/stage-a/stage-a-deadline-stop.txt`）。
- 停止后核验（18:01:47）：6 个 PID 全部不存在；无残留进程组；日志完整保留。授权截止前无超期运行。
- 阶段 B 状态：负责人尚未在窗口内启动 sync-server/发出继续指令；**阶段 B 未执行**。后续如需阶段 B，需要新的授权窗口并重新启动正式前后端及观测/到期停止安排；S1 快照与全部监测数据已保留。

## 12. 证据与校验

全部新证据位于 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/`（权限已收紧为 600/700）；原始快照、脚本与原始日志位于仓库外受限目录 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R1-PHASE2-20261217-132200/`（0700/0600）。

- `stage-a-s0-summary.txt`、`stage-a-s0-SHA256SUMS.txt` — S0 五表基线摘要与原始文件校验清单
- `stage-a-s1-summary.txt`、`stage-a-s1-SHA256SUMS.txt` — S1 追平后稳定快照摘要与校验清单
- `stage-a-startup-first-batch.txt` — 启动/边界/位点/首批 CAS/MERGE 脱敏摘录
- `stage-a-progress-samples.tsv` — 只读 observer 采样（含追赶与追平后）
- `stage-a-log-analysis.json` — 追赶期日志/批次数/CAS/连续性/合并统计
- `stage-a-reconciliation.json` — S0/S1/API 对账与逐项布尔检查
- `stage-a-api-summary.json` — API 追平后完整摘要
- `stage-a-browser-summary.json` — 1K/2K 页面 DOM/悬停/截图验证摘要与全图表悬停
- `stage-a-auto-refresh-stats.json` — 275 次自动刷新统计与相邻响应互斥分类
- `stage-a-resources.json` — 资源/GC/日志/磁盘统计与指标列偏差说明
- `stage-a-gc-snapshot.txt` — 手工 jstat 快照
- `stage-a-org-check.json` — 目标库 ORG 及来源机构计数核对
- `stage-a-post-catchup-stability.json` — 追平后长期驻留稳定性摘要
- `stage-a-post-catchup-anomaly.json` — 17:01～17:12 瞬时网络异常与追平后零写入记录
- `stage-a-deadline-stop.txt` — 到期停止执行日志
- `screenshots/` — 17 张截图（1K/2K 整页、关键区域、悬停、首次新增数据）
- `SHA256SUMS.txt` — 本目录证据文件历史校验清单（生成于报告定稿后）

### 12.1 历史校验单与 R2 修订后校验说明

- 本目录 `SHA256SUMS.txt`（SHA-256 `c60ae0bcf63a2301a788f469dc7dd706f22a7b66378fc36991463d2d91129ee8`，34 项：17 张 PNG + 17 个数据文件，清单自身不参与哈希）为历史清单，保持原文未修改，**适用于 R2 修订前的原始版本**。
- R2 离线复核按授权仅修订派生统计 `stage-a-auto-refresh-stats.json`：追加 `other_change: 0`、请求/响应间隔汇总、`statistics_unchanged: 265`、`completely_identical: 261` 与 `r2ReviewNote`，原字段与数值保持不变。该文件是历史清单覆盖范围内**唯一预期差异**：修订前 962,266 B / SHA-256 `9713e120be060a554b5861d056e93d1c3aa652e2e0db2a2a7fbfae75f3b423ea`；修订后 963,509 B / SHA-256 `c9969b70cbe83fda43cd02cfbbc2fafbf6f1f3bcd7e161fce241291805c2bcd7`。其余 16 个数据文件与 17 张 PNG 保持不变。
- 修订前原始版本（含旧 `stage-a-auto-refresh-stats.json` 与旧清单）保存在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-20261217-181711/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/`（目录 `0700`、文件 `0600`；备份总清单 89/89 OK，备份清单 SHA-256 `22a8b3538d3007e6e31da3522b2a0c984f8c453609bb11b2ef59ef11c0d5e249`）。
- 当前发布版本采用 R2 新版校验清单 `reports/LARGE-SCREEN-KAFKA-SASL-003-R2/SHA256SUMS.txt`（覆盖 003 目录 45 文件、R1 未跟踪 26 文件、R2 报告及功能 README 共 73 项，不覆盖清单自身与已发布的 17 张 PNG）；旧清单仅保留作历史追溯，不用于当前发布版本完整性判定。
- 校验方法：
  - 历史清单校验 R2 修订前原件：`cd /root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-20261217-181711/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a && sha256sum -c SHA256SUMS.txt`，预期 34/34 OK（清单内路径为 `./` 相对路径）。
  - 历史清单校验当前工作区：`cd docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a && sha256sum -c SHA256SUMS.txt`，预期 33 OK + `stage-a-auto-refresh-stats.json` 1 项 FAILED（唯一预期差异）。
  - 新版清单校验当前发布树：在仓库根目录执行 `sha256sum -c docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R2/SHA256SUMS.txt`，预期 73/73 OK（需保持 LF 换行，避免换行符转换，且清单不参与自身哈希）。

敏感信息校验：报告与精简证据未包含数据库口令、完整 JAAS、外部配置原文、原始业务消息或探针未脱敏输出；外部配置未被复制或打印。

## 13. 限制、未执行项与待负责人确认

1. **关键中间快照限制**：追赶中间过程以 30 秒 observer 样本、自动刷新保存的 275 份 Dashboard API 响应及日志批次统计为证；未额外创建追赶过程中的五表一致性只读快照（仅有 S0 与 S1 两个完整一致性快照）。五表增量与 S0/S1 在停止写窗口后核对一致。
2. **隔离 CAS/提交异常回归证据**：本轮未执行新的隔离 CAS 冲突/提交异常回归测试（本轮禁止修改测试代码，且原审批范围未要求），标记为缺失；历史 A03 保持 BLOCKED。
3. **A43 人工目测与截图复审**：自动化 1K/2K 页面、悬停、整数/万条精度、刷新核对通过；2026-12-17 负责人已认可本次阶段 A 1K、2K 静态页面截图效果，未补签 12 月 16 日单独人工结论，也不等同于实机目测。
4. **阶段 B 待验证项**：追平后真实新增（`[E0,E1)` 后的 `[E1,P1)` / end 再增长）、真实新增跨自然小时刷新、页面实时刷新新增均未验证；需负责人启动 sync-server 并授权新窗口后在阶段 B 执行。历史 `[E0,E1)=0`（追平过程中 end 未增长）。
5. **瞬时网络异常**：17:01～17:12 ZK/Kafka 不可达为环境/网络事实，已如实记录；未产生写入损失或数据变化，但原因未进一步定位。
6. **指标采集脚本偏差**：`metrics.tsv` 列标签与 jstat 实际列不符（见 §10），已透明记录；GC 精确值以手工快照补充。
7. **结果分类规则**：有效消息中 `resultCode=0` 计成功、`resultCode=1` 计错误、无法分类单独统计；本轮积压 `28,035,174` 条均成功、错误 0、坏消息/无法分类 0。`28,036` 批仅为满批估算（`ceil(28,035,174/1000)`），不是最大批次数；实际提交 `28,278` 批。
8. 本报告为阶段 A 报告；整体阶段 B 尚未执行，不宣告整体正式验收通过，不改写原 SASL-003 报告与历史证据，不自动更新正式基线状态。

## 14. 阶段 A 结构化结果块

```text
AGENT_TASK_RESULT_BEGIN
status=SUCCESS
task_code=LARGE-SCREEN-KAFKA-SASL-003-R1
stage=PHASE2_STAGE_A
branch=develop
base_commit_id=4a35dffced56d89d78d05b50b7c9fb86719404ae
result_commit_id=NOT_APPLICABLE
env_check_status=SUCCESS
backend_build_status=NOT_APPLICABLE
frontend_build_status=NOT_APPLICABLE
database_write_status=APPROVED_AND_EXECUTED
zookeeper_write_status=NOT_REQUESTED
push_status=NOT_APPLICABLE
changed_files=docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/STAGE-A-REPORT.md,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-api-summary.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-auto-refresh-stats.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-browser-summary.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-deadline-stop.txt,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-gc-snapshot.txt,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-log-analysis.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-org-check.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-post-catchup-anomaly.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-post-catchup-stability.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-progress-samples.tsv,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-reconciliation.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-resources.json,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-s0-SHA256SUMS.txt,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-s0-summary.txt,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-s1-SHA256SUMS.txt,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-s1-summary.txt,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-startup-first-batch.txt,docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/screenshots/ (17 PNG)
error=
AGENT_TASK_RESULT_END
```

- 阶段 B 尚未执行；负责人待办：完成阶段 A 目测/反馈，并在新的授权窗口内启动 sync-server 后发出阶段 B 继续指令（届时需重新启动正式前后端与只读观测/到期停止安排，并以 S1 为基线）。
