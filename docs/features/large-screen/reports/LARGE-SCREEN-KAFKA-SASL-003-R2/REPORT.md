# LARGE-SCREEN-KAFKA-SASL-003-R2 · 三阶段验收报告离线复核与发布准备

复核日期：2026-12-17
任务编号：`LARGE-SCREEN-KAFKA-SASL-003-R2`
分支：`develop`
基线提交：`86772cffd9b51d81de98545ff98a059047145f6d`
执行提交：`882f57854b5f713995cc8639a08c6a7d6f641847`（由基线 ff-only 快进，仅新增本任务提示词并更新功能 README）
状态：**离线复核完成；负责人已复审并授权发布（任务编号 `LARGE-SCREEN-KAFKA-SASL-003-R2-PUBLISH`），报告与证据随该任务提交发布。整体正式验收未关闭，阶段 B 仍 `NOT_RUN`，历史 A03 子项仍 `BLOCKED`。**

本报告依据 `docs/features/large-screen/prompts/LARGE-SCREEN-KAFKA-SASL-003-R2.md` 执行，对 2026-12-15 历史积压、2026-12-16 零积压启动后实时新增、2026-12-17 跨日重启后固定积压三个阶段做离线复算与交叉核对，修订既有报告与派生统计中的矛盾文字，并完成发布前模拟检查。原始观测记录、审批材料、SQL、历史校验单、已提交截图、产品代码及其他基线均未修改。

## 1. 范围、负责人决定与执行边界

- **负责人决定**：
  - 认可 2026-12-17 固定积压追平后 1K、2K 阶段 A 静态页面截图效果；B 版 UI 保持冻结；2026-12-15 R5 非零目测结论保留。
  - 分别记录截图复审、实机目测和自动化结果，不补签 2026-12-16 单独人工结论，也不将 2026-12-17 静态截图认可写成实机目测。
  - 2026-12-17 阶段 B 保持 `NOT_RUN`，本轮不补测；允许引用 2026-12-16 同版本产品从 `WAITING_END` 转入真实消费的已有证据；2026-12-17 同一进程消化积压后再接收新增消息的完整过程未覆盖；两天位点与时间窗口独立列示。
- **本轮边界**：
  - 仅执行离线复核、统计修订、证据整理及发布前检查；不执行性能优化，不解决历史 A03 提交失败或结果未知子项（仍为 `BLOCKED`），不宣告整体正式验收通过。
  - 未启动前后端、探针、浏览器验收或 sync-server；未连接 Oracle、Kafka、ZooKeeper 或业务接口；未读取外置密钥；未执行 SQL、40/41/43 脚本、构建、测试或重放。
  - 未执行 `git add`、`git commit`、`git push`、reset、clean、stash、restore 或强制操作；个人配置未修改。
- **只读引用文档**：`CLAUDE.md`、项目级基线、功能索引、本功能七份基线、功能 [README](../../README.md)、[需求 R29～R39](../../REQUIREMENTS.md)、[验收 A41～A43](../../ACCEPTANCE.md)、[003 任务提示词](../../prompts/LARGE-SCREEN-KAFKA-SASL-003.md)、[R1 任务提示词](../../prompts/LARGE-SCREEN-KAFKA-SASL-003-R1.md)、[R2 任务提示词](../../prompts/LARGE-SCREEN-KAFKA-SASL-003-R2.md)、[003 原始报告](../LARGE-SCREEN-KAFKA-SASL-003/REPORT.md)、[R1 阶段 A 报告](../LARGE-SCREEN-KAFKA-SASL-003-R1/STAGE-A-REPORT.md)、[历史补充记录](../LARGE-SCREEN-KAFKA-SASL-HISTORY.md)、[002 报告](../LARGE-SCREEN-KAFKA-SASL-002/REPORT.md)、[B 版 R5 报告](../LARGE-SCREEN-B-UI-001-R5/REPORT.md)。

## 2. 现场、备份与材料核对

### 2.1 Git 前后状态

| 项目 | 任务开始 | 任务结束（报告定稿前） |
|---|---|---|
| 分支 | `develop` | `develop` |
| HEAD | `86772cffd9b51d81de98545ff98a059047145f6d` | `882f57854b5f713995cc8639a08c6a7d6f641847` |
| origin/develop / `git ls-remote` | 允许 fetch 后仅领先基线与指定文档提交 | 与 `882f57854b5f713995cc8639a08c6a7d6f641847` 一致 |
| 暂存区 | 空 | 空（本轮未暂存） |
| 工作区既有修改 | `.claude/settings.local.json`（个人配置，保留未动） | 同左，未修改、未暂存 |
| 未跟踪报告材料 | 003 目录 45 文件；R1 未跟踪 26 文件（另 17 张 PNG 已入库） | 同左；新增 R2 目录 `REPORT.md`、`SHA256SUMS.txt` |
| 本轮修改的已跟踪文件 | — | `docs/features/large-screen/README.md`（仅任务进度文字） |

- 快进前核对：本地为基线 `86772cffd9b51d81de98545ff98a059047145f6d`，指定提交仅新增 R2 提示词并修改功能 README，无覆盖风险；执行 `git fetch origin develop` 后使用 `git merge --ff-only` 快进。
- 本轮未使用 reset、clean、stash、restore 或强制操作；`.claude/settings.local.json` 的既有修改保持原样，不属于本任务，未纳入拟发布清单。

### 2.2 修改前备份与校验

- 仓库外备份目录：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-20261217-181711`（目录权限 `0700`，文件 `0600`）。
- 备份内容：003 目录 45 文件、R1 目录 43 文件、功能 `README.md` 1 文件，共 89 文件；另生成 `BACKUP-SHA256SUMS.txt`，备份目录共 90 文件。
- 校验：`sha256sum -c BACKUP-SHA256SUMS.txt` 89/89 `OK`；`BACKUP-SHA256SUMS.txt` 自身 SHA-256 `22a8b3538d3007e6e31da3522b2a0c984f8c453609bb11b2ef59ef11c0d5e249`。
- 备份与原始证据均未被覆盖或删除；旧校验单与原件保留。

### 2.3 原始材料与交接核对

- 12 月 16 日交接目录 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-HANDOFF-20261216-142034/`：读取 `HANDOFF.md`、`pending-tasks.md`、`VERIFY.txt`；`SHA256SUMS` 98/98 `OK`；`sasl003-report/` 45 文件与仓库 003 目录逐文件一致，目录树哈希 `c70536e9e7eba985e84e9b47900237a8817ab907a913dce89e06170b3b9d1f3d`。
- R1 预检与审批材料：[PHASE1-PRECHECK.md](../LARGE-SCREEN-KAFKA-SASL-003-R1/PHASE1-PRECHECK.md)、[APPROVAL.md](../LARGE-SCREEN-KAFKA-SASL-003-R1/APPROVAL.md)、[WRITE-SQL.sql](../LARGE-SCREEN-KAFKA-SASL-003-R1/WRITE-SQL.sql)（只读核对，195 行，6 条 MERGE 与 1 条 CAS UPDATE 同事务；第 7 项位点 INSERT 已注释禁用；本轮未执行任何 SQL）。
- 原始观测优先读取：
  - 12 月 15 日：`/agent/cdc-config-platform-sasl003-snapshot/`、`/agent/cdc-config-platform-sasl003-snapshot-s1/`、`/agent/cdc-config-platform-sasl003-logs/backend.log`（299,686,326 B）。
  - 12 月 16 日：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-REALTIME-20261216/`（`browser/` 267 份响应文件与 `auto-refresh-log.jsonl`；`t0/`、`t1/`；`logs/backend-8080.log` 251,268,268 B / 736,918 行，SHA-256 `b762940e…`；`longrun/` 242 个原始重试目录约 388 MB、3,388 文件，保留于仓库外）。
  - 12 月 17 日：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R1-PHASE2-20261217-132200/`（`browser/` 275 份响应文件、`auto-refresh-log.jsonl`、`stage-a-verify.json`、`first-new-data.json`、`chart-hover-all.json`；`logs/backend-8080.log` 263,673,169 B / 762,515 行；`snapshots/S0`、`S1`；`observation/observations.tsv` 512 样本；`metrics/metrics.tsv`；`screenshots/`；`scripts/`）。
  - 复核脚本与摘要：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-RECALC-20261217-181711/`（`recalc_refresh_stats.py/.json`、`recalc_batch_logs.py/.json`，目录 `0700`、文件 `0600`）。
- 关键差异：未发现与原有观测日期或数值结论冲突的事实；发现的是既有报告中的文字/口径矛盾与统计口径补充（见 §4、§6），已按原始证据修订。所有历史观测日期和原结论保留。

### 2.4 修订前后哈希对应（允许修订的 4 份已存在文件 + 功能 README，含发布前复核修订）

| 文件 | 修订前大小 / SHA-256 | 修订后大小 / SHA-256 | 修订摘要 |
|---|---|---|---|
| `reports/LARGE-SCREEN-KAFKA-SASL-003/REPORT.md` | 50,557 B / `3e3b6fdf079d7ae5f7c4bcfa9c43a9f8034d38752185937e0b5aed56a56778d7` | 52,310 B / `515a7306d416c6b7ec21f36c88f29c8a5da571e385e51368d3e6719c9a9c5bab` | §15 修正第 6 项矛盾表述，拆分为“业务载荷完全未变 195”与“统计数值未变 196”，单列 seq267 整点结构变化；补充 R2 修订说明；发布前补充历史日期合法补统计口径区分并限定 12-16 阶段表述 |
| `reports/LARGE-SCREEN-KAFKA-SASL-003/evidence/20261216-realtime/realtime-browser-auto-refresh-final-stats.json` | 26,272 B / `a6eaab54ca174dce62e4b21b9c9ef10c2f3f5508abcde0e84584f2e7309915ab` | 28,105 B / `61b10a628534cd4478886fd99540b6941b5b25d6026e9981db34d1d3812b6641` | 追加 `adjacentClassification`、`statisticsUnchangedCount=196`、`completelyIdenticalAutoRefreshCount=195`、变化序号列表与 `r2ReviewNote`；原字段与数值保持不变 |
| `reports/LARGE-SCREEN-KAFKA-SASL-003-R1/STAGE-A-REPORT.md` | 39,060 B / `2a0d2740df6df6801f72f86daca92c2540e94f833823da60cdfe452fdccc71d4` | 42,865 B / `e5647c18ecbcd337b866ea8cc6f9293a4b3582afbb0e1d637ec55fb709b27557` | 修正请求/响应间隔误标；补充统计数值未变 265 与分类说明；更新 A43 负责人截图认可边界；补充 R2 修订说明；发布前补充历史日期口径区分及历史/新版校验单校验说明 |
| `reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-auto-refresh-stats.json` | 962,266 B / `9713e120be060a554b5861d056e93d1c3aa652e2e0db2a2a7fbfae75f3b423ea` | 963,509 B / `c9969b70cbe83fda43cd02cfbbc2fafbf6f1f3bcd7e161fce241291805c2bcd7` | 追加 `other_change: 0`、请求/响应间隔汇总、`statistics_unchanged: 265`、`completely_identical: 261` 与 `r2ReviewNote`；原字段与数值保持不变 |
| `docs/features/large-screen/README.md` | 23,803 B / `6aba9ea233e04e5f4f3cdf21717da8d4a8d84f203ff540690fbbdbfedb07e049` | 24,233 B / `43e191cd7ceb2981f69f3c3907739ca58be5ff72e065e58a28156056ee93829d` | 更新 003、R2 任务表状态与 Kafka SASL 状态说明为经负责人复审并随 `LARGE-SCREEN-KAFKA-SASL-003-R2-PUBLISH` 发布，保持整体正式验收未关闭 |

### 2.5 历史校验单与 R2 新版校验清单对应关系

- R1 历史清单 `reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/SHA256SUMS.txt`（SHA-256 `c60ae0bcf63a2301a788f469dc7dd706f22a7b66378fc36991463d2d91129ee8`，34 项：17 张 PNG + 17 个数据文件，清单自身不参与哈希）保持原文未修改，**适用于 R2 修订前的原始版本**。
- **唯一预期差异**为 `stage-a-auto-refresh-stats.json`：
  - 修订前：962,266 B / SHA-256 `9713e120be060a554b5861d056e93d1c3aa652e2e0db2a2a7fbfae75f3b423ea`；
  - 修订后：963,509 B / SHA-256 `c9969b70cbe83fda43cd02cfbbc2fafbf6f1f3bcd7e161fce241291805c2bcd7`；
  - 修订原因：R2 授权范围内仅追加派生统计与说明（`other_change: 0`、请求/响应间隔汇总、`statistics_unchanged: 265`、`completely_identical: 261`、`r2ReviewNote`），原字段与数值保持不变。
- 历史原件（R2 修订前的 003/R1 报告、旧 `stage-a-auto-refresh-stats.json`、旧清单与 README）保存在仓库外备份 `/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-20261217-181711/`（目录 `0700`、文件 `0600`，89/89 OK；其中对应文件位于 `reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/`）。
- 对历史清单的校验结果：
  - 对备份旧版对应文件：34/34 `OK`；
  - 对修订后工作区：33/34 `OK`，唯一失败项 `stage-a-auto-refresh-stats.json` 即上述预期差异；
  - 17 张已入库 PNG 保持不变，仍与历史清单一致。
- 003 目录不在 R1 清单覆盖范围；003 与交接 `sasl003-report/` 45/45 一致状态在修订前已核对并记录。
- **当前发布版本采用 R2 新版校验清单** `reports/LARGE-SCREEN-KAFKA-SASL-003-R2/SHA256SUMS.txt`，覆盖新增与修改文件共 73 项（003 目录 45 文件 + R1 未跟踪 26 文件 + R2 `REPORT.md` + 功能 README），不覆盖清单自身；已入库的 17 张 PNG 仅作为已发布引用，不再重复列入。
- 新旧清单各自的正确校验方法：
  - 旧清单校验修订前原件：`cd /root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-20261217-181711/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a && sha256sum -c SHA256SUMS.txt`，预期 34/34 OK；
  - 旧清单校验当前工作区：`cd docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a && sha256sum -c SHA256SUMS.txt`，预期 33 OK + `stage-a-auto-refresh-stats.json` 1 项 FAILED（唯一预期差异）；
  - 新清单校验当前发布树：在仓库根目录执行 `sha256sum -c docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R2/SHA256SUMS.txt`，预期 73/73 OK（需保持 LF 换行，避免换行符转换，且清单不参与自身哈希）。

### 2.6 已发布 17 张 PNG 的区分

- R1 `evidence/stage-a/screenshots/` 下 17 张 PNG 在基线提交 `882f57854b5f713995cc8639a08c6a7d6f641847` 中已是已跟踪文件（原发布提交后未再修改），合计 4,823,559 B。
- 本轮仅引用这些已发布文件，不重复列入新增文件，不重新校验为待发布对象、不再次暂存。
- 003 目录内 23 张 PNG（45 文件中的视觉证据）与 R1 17 张 PNG 均随各自报告材料发布；总 PNG 校验见 §9。

## 3. 三阶段三面对账与日志复算

### 3.1 复核锚点（原始证据复算结果与提示词锚点一致）

| 上海日期 | 场景 | 起止 `NEXT_OFFSET` | 概览增量 | 特别核对 |
| --- | --- | --- | ---: | --- |
| 2026-12-15 | 历史积压 | 32,792,690 → 65,142,029 | 32,349,339 | 32,602 批，增量分别归入 12-10、12-14、12-15，当日 14,816,787 |
| 2026-12-16 | 零积压启动后实时新增 | 65,142,029 → 91,334,104 | 26,192,075 | 09～13 时依次 1,700,097、3,943,782、12,027,817、4,908,731、3,611,648 |
| 2026-12-17 | 跨日重启后固定积压 | 91,334,104 → 119,369,278 | 28,035,174 | 09～13 时依次 1,877,138、1,886,855、9,579,117、10,207,455、4,484,609 |

- 三阶段均有 `offset 增量 = 有效消息数 = 累计总量增量`；`resultCode=0` 计成功、`resultCode=1` 计错误、无法分类单列。三天增量全部为成功（错误增量 0、无法分类/坏消息 0），故总量增量 = 成功增量 + 错误增量核对通过。
- 原始整数与展示单位：
  - 12-15：今日 `14,816,787`（UI `1,481.68万条`，四舍五入两位）、累计 `65,142,029`（UI `6,514.20万条`），最近更新 `2026-12-15 14:06:42`。
  - 12-16：今日 `26,192,075`（UI `2,619.21万条`）、累计 `91,334,104`（UI `9,133.41万条`），最近更新 `2026-12-16 13:10:05`。
  - 12-17：今日 `28,035,174`（UI `2,803.52万条`）、累计 `119,369,278`（UI `11,936.93万条`），最近更新 `2026-12-17 13:34:20`。
  - 展示为 `原始整数 / 10000` 四舍五入保留两位；悬停 title 显示精确整数。分时、七日趋势与目标库单元格同样以万条显示、title 保留整数。

### 3.2 2026-12-15（S0 → S1，原始记录见 003 报告 `../LARGE-SCREEN-KAFKA-SASL-003/evidence/a42_snapshot_delta.txt`）

- S0：位点 `32,792,690`；累计概览 `32,722,290 / 70,400 / 32,792,690`；每日概览 5 行（其中 `12-10` `4,765,734`）；小时概览 16 行；维度累计 SOURCE `112-source-19c` `32,722,290 / 70,400 / 32,792,690`、TARGET `112-target-19c` `292,864 / 70,400 / 363,264`、TARGET `company-target-doris-v4` `32,429,426 / 0 / 32,429,426`；维度每日 12 行。
- S1（位点 UPDATE `2026-12-15 14:06:42`）：位点 `65,142,029`；累计 `65,071,629 / 70,400 / 65,142,029`；每日 12 行：`12-10` `5,772,560`（+1,006,826），新增 `12-14` `16,525,726`、新增 `12-15` `14,816,787`，合计 +32,349,339。
- 小时增量：`12-10 20:00` 1,006,826；`12-14 14:00` 5,027,402、`15:00` 4,561,942、`16:00` 1,041,066、`17:00` 2,810,282、`18:00` 3,085,034；`12-15 10:00` 992,905、`11:00` 12,845,640、`13:00` 978,242；合计 32,349,339。
- 维度累计：SOURCE `112-source-19c` `65,071,629 / 70,400 / 65,142,029`（成功与总量 +32,349,339）；TARGET `company-target-doris-v4` `64,778,765 / 0 / 64,778,765`（+32,349,339）；`112-target-19c` 不变；两类维度合计 +64,698,678 = 2 × 32,349,339。
- 维度每日：SOURCE 与 TARGET doris 在 `12-10 / 12-14 / 12-15` 分别新增相同日增量（1,006,826 / 16,525,726 / 14,816,787），两类合计 +64,698,678。
- 以上对 `12-10` 既有行的 +1,006,826 以及新增 `12-14`、`12-15` 行，是消化历史积压时按消息业务时间归属产生的合法历史日期补统计，不是异常覆盖或清零（区分说明见 §3.5）。
- 归属与跳过：每日合计 = 小时合计；未观察到双空时间记录（双空仅计入相应累计，本阶段推断 0 条）；坏消息/跳过 0；无偏移缺口。原 SQL 注释若被理解为“仅按累计增量”，以逐表逐键对账结果为准，此处仅作复核说明，不改原 SQL。
- 日志独立复算：32,602 次 CAS 全部 `Updates: 1`；首批 `13:56:08.325` 位点 `32,792,690→32,793,690`；末批 `14:05:41.951` 位点 `65,141,029→65,142,029`；连续性 `true`，断点 0；满批 32,106、部分批 496，单批最小 1、最大 1000；满批估算 `ceil(32,349,339/1000)=32,350`（仅估算，不是实际批次数）；`hourly=2` 的跨小时批 6 个（其余 32,596 批 `hourly=1`，`daily` 全部为 1），`hourly` 合并调用 32,608 = 32,602 + 6；`dimCum`/`dimDaily` 各 65,204 = 2 × 32,602；首个 `batch merged` `13:56:08.395`，末个 `14:05:41.956`。日志级别覆盖完整保留日志：INFO 37,653、DEBUG 816,798、WARN 11、ERROR 1（唯一 ERROR 为 `13:58:31.634` 本 Agent 自身提前断开的 `ClientAbortException`，非消费线程错误）。

### 3.3 2026-12-16（T0 → T1，原始记录见 003 报告 `evidence/20261216-realtime/`）

- T0（主机 `09:34:20`，Oracle DB `09:35:22`）：Kafka beginning `3,267,597`、end `65,142,029`；位点 `65,142,029`；累计 `65,071,629 / 70,400 / 65,142,029`；每日 7 行、小时 25 行、维度累计 3 行、维度每日 16 行；`2026-12-16` 当日无统计行。
- T1（主机 `13:27:07`，Oracle DB `13:28:07`）：Kafka end `91,334,104`（beginning 不变）；位点 `91,334,104`，UPDATE `2026-12-16 13:10:05`；累计 `91,263,704 / 70,400 / 91,334,104`；每日新增 `2026-12-16` `26,192,075 / 0 / 26,192,075`（CREATE `09:56:20`，UPDATE `13:10:05`）；小时新增 09～13 时 `1,700,097 / 3,943,782 / 12,027,817 / 4,908,731 / 3,611,648`，合计 26,192,075；维度累计 SOURCE `112-source-19c` `91,263,704 / 70,400 / 91,334,104`（+26,192,075），`112-target-19c` 不变，TARGET `company-target-doris-v4` `90,970,840 / 0 / 90,970,840`（+26,192,075）；维度每日新增 SOURCE 与 TARGET 各 1 行 `26,192,075 / 0 / 26,192,075`（两类合计 52,384,150）；历史行值与 `UPDATE_TIME` 未变化；API 与 Oracle 28 项检查全部 `true`，双空差异 0，跳过/无法分类 0。
- 日志独立复算：26,533 次 CAS 全部 `Updates: 1`；首批 `09:55:20.281` 位点 `65,142,029→65,143,029`；末批 `13:09:05.072` 位点 `91,333,104→91,334,104`；连续性 `true`；满批 25,857、部分批 676，最小 2、最大 1000；满批估算 `ceil(26,192,075/1000)=26,193`；`hourly=2` 跨小时批 2 个（`11:10:40.579` 686/314、`11:10:43.701` 55/945；其余 26,531 批 `hourly=1`，`daily` 全为 1）；`hourly` 合并调用 26,535 = 26,533 + 2；`dimCum`/`dimDaily` 各 53,066；首个 `batch merged` `09:55:20.344`，末个 `13:09:05.076`。日志级别：INFO 41,317、DEBUG 695,481、WARN 10（启动期 MyBatis 主键提示）、ERROR 0。
- 位点与时间窗口独立列示：12 月 16 日从 `WAITING_END` 转入真实消费的已有证据保留；12 月 17 日同一进程消化积压后再接收新增消息的完整过程未覆盖。

### 3.4 2026-12-17（S0 → S1，原始记录见 R1 证据目录）

- S0（主机 `13:23:09`，Oracle 事务 `13:24:08`）：Kafka beginning `3,267,597`、end `119,369,278`；位点 `91,334,104`（UPDATE `2026-12-16 13:10:05`）；累计 `91,263,704 / 70,400 / 91,334,104`；每日 8 行、小时 30 行；维度累计 3 行（合计 `182,527,408 / 140,800 / 182,668,208`）；维度每日 18 行；无 `2026-12-17` 行。
- S1（主机 `13:34:19`，Oracle 事务 `13:35:18`）：位点 `119,369,278`，UPDATE `2026-12-17 13:34:20`；累计 `119,298,878 / 70,400 / 119,369,278`（成功 +28,035,174、错误 0、总量 +28,035,174）；每日 9 行，新增 `2026-12-17` `28,035,174 / 0 / 28,035,174`（CREATE `13:25:23`，UPDATE `13:34:20`），`2026-12-16` 保持 `26,192,075 / 0 / 26,192,075`；小时 35 行，新增 `12-17` 09 时 `1,877,138`（UPDATE `13:26:04`）、10 时 `1,886,855`（`13:26:40`）、11 时 `9,579,117`（`13:29:43`）、12 时 `10,207,455`（`13:32:58`）、13 时 `4,484,609`（`13:34:20`），合计 28,035,174；维度累计 SOURCE `112-source-19c` `119,298,878 / 70,400 / 119,369,278`（+28,035,174），`112-target-19c` 保持 `292,864 / 70,400 / 363,264`，TARGET `company-target-doris-v4` `119,006,014 / 0 / 119,006,014`（+28,035,174）；维度每日 20 行，新增今日 2 行各 `28,035,174 / 0 / 28,035,174`（两类合计 56,070,348），维度合计 `238,597,756 / 140,800 / 238,738,556`；历史行未变化；API 与 S1 自动检查全部 `true`；双空消息 0；坏消息/无法分类 0。
- 日志独立复算：28,278 次 CAS 全部 `Updates: 1`；首批 `13:24:24.579` 位点 `91,334,104→91,335,104`；末批 `13:33:21.765` 位点 `119,368,504→119,369,278`；连续性 `true`；满批 27,801、部分批 477，最小 1、最大 1000；满批估算 `ceil(28,035,174/1000)=28,036`（仅估算，不是最大批次数）；`hourly=2` 跨小时批 13 个（其余 28,265 批 `hourly=1`，`daily` 全部为 1），`hourly` 合并调用 28,291 = 28,278 + 13；`dimCum`/`dimDaily` 各 56,556；首个 `batch merged` `13:24:24.672`，末个 `13:33:21.771`。日志级别：INFO 43,964、DEBUG 718,001、WARN 34、ERROR 26（其中 26 条 ERROR 出现在 17:01～17:12 网络异常窗口，见 §3.6）。

### 3.5 跨日、跨小时、满批估算与追赶中间快照边界

- **跨日**：三天 `daily=1` 且每日仅 1 个日桶，批日志未观察到单批跨日拆分；12-17 积压跨越持久化时刻与消息业务日差异，但所有消息均归属 `2026-12-17` 业务日，12-17 未改写历史日期行（该日新增今日行；12-15 的合法历史日期补统计见下条，两者不混同）。未观测到的“单批跨日”情况本报告不作断言，仅记录现有日志证据未出现。
- **历史日期统计变化的区分（合法增量补统计 ≠ 异常覆盖/清零）**：
  - 12-15：**存在合法历史日期补统计**。S0→S1 `CDC_STATS_DAILY_OVERVIEW` 中既有 `2026-12-10` 行由 `4,765,734` 增至 `5,772,560`（+1,006,826），新增 `2026-12-14` 行 `16,525,726`、新增 `2026-12-15` 行 `14,816,787`，合计 +32,349,339；小时与两类维度每日增量一致，归属按消息业务时间（见 §3.2 与 003 报告 §4）。
  - 12-16：实际证据显示 T0→T1 历史 7 个每日行、25 个小时行、16 个维度每日行及历史 `UPDATE_TIME` 均未变化（`historicalDateBackfill=false`），全部 26,192,075 归入 `2026-12-16`（见 §3.3）。
  - 12-17：实际证据显示 S0→S1 历史日期行（含 12-16）统计值与 `UPDATE_TIME` 均未变化，全部 28,035,174 归入 `2026-12-17`（见 §3.4）。
  - 三天均未观察到对历史日期行的异常覆盖、清零或删除；12-15 对既有 12-10 行的合法增量补统计与异常改写性质不同。
- **跨小时**：三阶段分别 6 / 2 / 13 个批次出现 `hourly=2`；`HOURLY` 合并调用数分别精确等于批次数 + 跨小时批次数（32,608 / 26,535 / 28,291）；各小时桶增量之和均精确等于总增量。
- **时间归属**：按消息 `targetTime`、其次 `insertTime` 的上海时间归属；双空记录仅计入相应累计。三阶段未观察到无法归类的双空有效消息（推断 0 条；坏消息/无法分类 0），故有效消息均进入日/小时与维度统计。
- **来源与目标维度分开核对**：SOURCE 维度仅 `112-source-19c` 三阶段均非零；TARGET 维度 `company-target-doris-v4` 三阶段均非零、`112-target-19c` 保持历史值。两类维度合计增量 = 2 × 总增量，不将 SOURCE 与 TARGET 合计与累计总量混淆。
- **12-17 追平证据**：连续两次 `lag=0` 采样 `13:33:27`、`13:33:59`（`NEXT_OFFSET=end=119,369,278`）；`13:34:12` jstack 线程 `large-screen-kafka-stats` 为 `TIMED_WAITING`，栈 `KafkaStatsConsumerEngine.processOnce(KafkaStatsConsumerEngine.java:197)` → `pause(KafkaStatsConsumerEngine.java:354)`，与 `WAITING_END` 分支一致；追平后每秒 `Seeking to offset 119369278`，无新增 CAS/MERGE，状态保持至停止。
- **中间快照限制**：追赶过程中未创建五表一致性只读快照（仅 S0 与 S1 两个完整一致性快照）；追赶期间以 30 秒 observer 样本、Dashboard API 响应与批次日志为辅助证据，S1 在停止写窗口后与日志、API 核对一致。不得将 30 秒采样或 API 响应当作五表一致性快照。

### 3.6 12-17 追平后观测、网络异常与到期停止

- 追平后 observer 采样 494 个（13:33:27～17:58:35）：成功 489 个全部 `lag=0`、`NEXT_OFFSET=kafka_end=119,369,278`、今日 `28,035,174`；失败 5 个（`17:01:10`、`17:07:42`、`17:08:54`、`17:10:02`、`17:11:11`，`probe_status=FAIL`、`observer_status=DEGRADED`）；`17:12:23` 恢复 `SUCCESS`。总样本 512（含启动前与追赶期 18 个，其中启动前 `13:23:48` 因后端未启动为 `DEGRADED`）。追平后至停止无任何位点推进或统计写入（`cas_lines=0`、`batch_merged_lines=0`）。
- 17:01～17:12 后端日志 26 ERROR、24 WARN：ERROR 分类为 Curator/ZK 连接超时 16、Curator 后台重试放弃 8、消费者临时失败 `TimeoutException` 2；WARN 为 ZK 会话超时/过期 15（7 + 8）、Kafka broker 不可达 9。消费者在 `17:08:39.910`、`17:12:13.489` 记录退避 `5000ms` 重试；`17:12:27.860` 恢复 `Seeking to offset 119369278` 并回到 `WAITING_END`。
- **恢复能力边界**：异常期间上游无新增流量（end 恒 119,369,278），恢复后仅证明回到空队列等待状态；**不能推断有流量时的重试/恢复能力**，原因亦未进一步定位（不假设根因）。
- **jstat 列纠正**：外部只读 `metrics.sh` 的 `jstat -gc` 标签/列映射有误（`heap_used_mb` 实为 KB；`heap_max_mb` 实为已提交容量 KB；`gc_ygc_count`/`gc_ygc_time_s` 实为 CCSC/CCSU；`gc_fgc_count`/`gc_fgc_time_s` 实为 YGC/YGCT）；分析时按真实列还原，并以 `13:38:12` 手工 `jstat -gc` 快照补充真实 FGC/FGCT：`S0C=5120 S1C=5120 S0U=0 S1U=1344.1 EC=585728 EU=537217.9 OC=132608 OU=30613.8 MC=74112 MU=70423 CCSC=9344 CCSU=8609.3 YGC=1047 YGCT=3.715 FGC=4 FGCT=0.307 GCT=4.022`，Old 23.09%。
- **辅助观测脚本历史重试**：12 月 16 日 `longrun-observer.py` 因 `evaluate_hourly` 缺少 `hour/date` 字段产生 `KeyError: 'date'`，累积 242 个重试目录（约 388 MB）与 `hourly_snapshot_error` 241 条；原始脚本、重试目录与异常记录保留于仓库外，本轮未修复、未重跑、未删除。12 月 17 日只读 observer 与 `metrics.sh` 未再出现同类重试累积；其列映射问题已按上条纠正。
- **资源与速率（实测描述，不作性能结论）**：追赶窗口 13:24:49～13:33:28 共 18 采样：CPU 59.6%～160.0%（均值 77.68%）、RSS 544,344～921,452 KB（均值 701,516.67 KB）、线程 40～42、堆已用约 60,625～597,719 KB、已提交堆容量 302,592～752,128 KB、Old Gen 3.6%～29.3%（均值 12.93%）；实际 YGC 32→1047 次、YGCT 0.433→3.715 s；日志增长启动前 8,993 B → 追赶末 258,064,433 B（约 246.1 MB，窗口平均约 468.9 KB/s）→ 停止前 263,673,169 B（约 251.5 MB，总 762,515 行）；磁盘可用 15,072～15,365 MB、使用率 60%→61%；可用内存 4,386～4,838 MB；load1 1.03～2.4（均值 1.83）；17:58 空闲样本 CPU 2.2%、RSS 953,760 KB、线程 41，WAITING_END `Seeking` 日志约 0.35 KB/s。消费耗时 537.426 s、按窗口平均消费速率 52,165.645 条/s（观测器 30 秒窗口速率均值 51,217.3 条/s），均为实测窗口计算，不是极限吞吐量。
- **到期停止**：到期守护 `STOP_AT_EPOCH=1797501540`（17:59:00）触发，17:59:00～17:59:04 按 backend 5400 → frontend 5419 → browser-watcher 5795 → observer 5127 → metrics 5128 依次 TERM 优雅停止；18:01:47 核验全部 PID 不存在、无残留进程组、日志保留完整；早于授权截止 18:00，无超期运行。Stage B 未执行，服务当前全部停止。

## 4. 自动刷新统计复核

### 4.1 方法与口径

- 数据源：12-16 `browser/auto-refresh-log.jsonl` 与 267 份 `api-response-*.json`；12-17 同结构日志与 275 份响应文件。按请求编号与主机时间（+0800）关联，核对每个响应文件与日志 `summary` 一致、序号连续、HTTP 200。
- 只排除响应顶层外层 `timestamp`（每次请求变化、无业务含义），比较 `data` 对象规范化 JSON；对相邻两次成功响应，按互斥优先级分类：
  1. `statistics_changed`：除 `todayHourlyTrend` 整点结构字段外存在统计数值/业务载荷变化（含 `dataUpdateTime` 变化；仅当统计与时间字段变化时归入此类）；
  2. `only_hour_change`：只有 `data.todayHourlyTrend` 中 `isCurrent` 切换与未来小时占位 `null→0` 变化，其余业务字段完全相同；
  3. `other_change`：仅外层 timestamp 之外、既非统计变化也非整点结构变化的其他变化；
  4. `identical`：规范化 `data` 完全一致。
- 统计数值未变 = `only_hour_change + identical`；业务载荷完全相同 = `identical`；业务载荷变化（含整点结构）= `statistics_changed + only_hour_change + other_change`。首次加载（基线）不计入相邻对；可见性恢复、失败请求与停机连接日志单列，不混入成功自动刷新分类。
- 复算脚本：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-RECALC-20261217-181711/recalc_refresh_stats.py`，输出 `recalc_refresh_stats.json`；原始 267 / 275 份响应与日志保留在各自仓库外目录，未复制入仓库。

### 4.2 2026-12-16 结果

- 请求 267 次、响应 267 次（序号 1～267 连续），1 次首次加载（seq1，响应主机 `09:35:03.776`，`dataUpdateTime=2026-12-15 14:06:42`）+ 266 次自动刷新；全部 HTTP 200，267 份响应文件与日志一致；可见性恢复事件 0；失败业务请求 0（`watcher_sigterm` 于 `14:01:03.921`）。
- 间隔：请求间隔最小 59.186 s、最大 60.761 s、均值 60.0 s；响应间隔最小 52.466 s、最大 62.547 s、均值 59.972 s（266 个间隔）。
- 相邻 266 对互斥分类：`statistics_changed=70`、`only_hour_change=1`、`other_change=0`、`identical=195`；**统计数值未变 196 = 仅整点结构变化 1 + 完全相同 195**；业务载荷完全未变 195；业务载荷变化 71（70 + 1）。
- 首次业务变化：seq21→22，seq22 响应主机 `09:55:56.278`，`dataUpdateTime=2026-12-16 09:56:56`、`todaySync=194,097`、`cumulativeSync=65,336,126`；变化响应序号区间 seq22–33、83–115、145–159、207–216（按变化后的响应序号列示，共 70 对）。整点结构变化：seq266→267，seq267 响应主机 `14:00:56.230`，差异仅 `todayHourlyTrend[13].isCurrent`、`[14].count`（null→0）、`[14].isCurrent`（共 3 个路径），`dataUpdateTime` 仍 `2026-12-16 13:10:05`、`todaySync=26,192,075`、`cumulativeSync=91,334,104` 未变。最终响应 seq267 与 T1 Oracle/API 一致。`dataUpdateTime` 共 71 个状态（含基线）。
- 修订：003 原报告 §15 第 6 项“响应 data 未变（含 1 次仅整点切换结构变化，其余 194 次统计值完全相同）”自相矛盾；已改为“业务载荷完全未变 195”并单列“统计数值未变 196”，原 70 / 71 / 195 / 196 数值不变；派生 JSON 追加分类计数与说明，旧字段保留。

### 4.3 2026-12-17 结果

- 请求 275 次、响应 275 次（序号 1～275 连续），1 次首次加载（seq1，响应主机 `13:24:46.208`，`dataUpdateTime=2026-12-17 13:25:44`，`todaySync=936,145`、`cumulativeSync=92,270,249`）+ 274 次自动刷新；全部 HTTP 200，275 份响应文件与日志一致；可见性恢复事件 0；无业务请求失败；仅 `17:59:02～17:59:03` 两条 `console_error`（`ERR_CONNECTION_RESET`、`ERR_CONNECTION_REFUSED`）发生在到期停止前后端时，非运行期刷新失败；`watcher_sigterm` 于 `17:59:03.122`。
- 间隔：请求间隔最小 59.944 s、最大 60.057 s、均值 60.000 s（中位 60.000 s）；响应间隔最小 59.557 s、最大 60.149 s、均值 59.998 s（中位 60.001 s，274 个间隔）。
- 相邻 274 对互斥分类：`statistics_changed=9`、`only_hour_change=4`、`other_change=0`、`identical=261`；**统计数值未变 265 = 仅整点结构变化 4 + 完全相同 261**；业务载荷完全未变 261；业务载荷变化 13（9 + 4）。派生 JSON 旧字段 `business_value_changed=9` 与本报告 `statistics_changed=9` 为同一类别。
- 首次业务变化：seq1→2，seq2 响应主机 `13:25:45.765`（`FIRST_NEW_DATA` 事件 `13:25:46.331`），`dataUpdateTime=2026-12-17 13:26:44`、`todaySync=3,993,535`、`cumulativeSync=95,327,639`；变化对 seq1→2 … seq9→10（共 9 对，对应响应序号 2～10），之后 `13:34:45～17:58:45` 业务数值不变。整点结构变化 4 对：36→37、96→97、156→157、216→217，差异均仅 3 个路径（当前小时 `isCurrent` 切换 + 下一小时 `count` null→0 + `isCurrent`），分别对应 14、15、16、17 时整点切换；业务数值未变。最终响应 seq275 主机 `17:58:45.728`，`dataUpdateTime=2026-12-17 13:34:20`、`todaySync=28,035,174`、`cumulativeSync=119,369,278`，与 S1 Oracle/API 一致。`dataUpdateTime` 共 10 个状态（含基线）。
- 修订：R1 原报告 §9 将响应间隔范围误写为请求间隔；已分列请求/响应间隔并补充统计数值未变 265、业务载荷完全相同 261、仅整点结构变化 4，明确 `business_value_changed=9` 即统计变化类别；9 / 4 / 0 / 261 不变。派生 JSON 追加间隔汇总与分类说明，旧字段保留。

### 4.4 首次变化截图时序与 Oracle 时钟

- 12-17 首次变化截图页头时钟 `13:25:45`，而 API 数据时间 `13:26:44`（`dataUpdateTime`）。原因：Oracle 数据库时间约快主机时钟 60 秒（S0/S1 摘要中 DB 时间与主机时间亦差约 60 秒）；`dataUpdateTime` 来自数据库时间，页面刷新/页头时钟来自主机时间，两者相差约 60 秒属时钟差异，不是数据未来时间或页面错误。
- 区分“数据更新时间”（Oracle `UPDATE_TIME` / API `dataUpdateTime`）与“页面刷新时间”（浏览器请求/截图 `verifiedAt`、`liveClock`）：前者表达最近一次库内统计写入时间，后者表达浏览器观察/刷新时刻。本报告所有刷新统计引用浏览器日志主机时间；数据库时间以快照/API 原值为准并注明来源。

### 4.5 其他观测与边界

- 12-17 首次加载基线 `todaySync=936,145`、`cumulativeSync=92,270,249`（13:25:44 数据时间），随后首次新增 `3,993,535` / `95,327,639`（13:26:44）；追平过程共 10 个 `dataUpdateTime` 状态，16:00 后无新业务变化，自然小时切换 14～17 时仅体现 `only_hour_change`（无真实新增业务数据，因 sync-server 停止，属阶段 B 待验证边界）。
- 12-16 与 12-17 的请求编号、响应文件、日志都完整保留；未观察到日志 summary 不一致或响应缺失。

## 5. 页面截图与自动化核对

### 5.1 12-17 R1 已提交 17 张截图（`verifiedAt` 为准，不以文件 mtime 冒充拍摄时间）

- 17 张 PNG 已入库于 `reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/screenshots/`（基线中已跟踪，本轮仅引用）。`stage-a-browser-summary.json` / `stage-a-verify.json` 记录：
  - 1K 整页 `1920×947`：`verifiedAt=2026-12-17T05:35:59.588Z`（主机 `13:35:59`），`liveClock=13:35:54`，日期 `2026-12-17 周四`；2K `2560×1307`：`verifiedAt=2026-12-17T05:36:07.129Z`（`13:36:07`），`liveClock=13:36:02`。
  - 最近更新 `2026-12-17 13:34:20`；Hero 今日 `2,803.52万条`（title `28,035,174 条`）、累计 `11,936.93万条`（title `119,369,278 条`）；成功量 `28,035,174`、错误量 `0`、出错机构数 `0`；成功率环 `100.00%`；覆盖 `241 / 9`、探针 1、目标库 16。
  - 来源机构 241 行唯一、`data-scrolling=true`；仅 `112-source-19c 孝感市第一人民医院` 今日非零 `2,803.52`；source-tip 文本 `孝感市第一人民医院` / `同步量：28,035,174 条` / `成功量：28,035,174 条` / `错误量：0 条`，悬停暂停 `pausedAfterHover=true`、移出恢复 `false`。
  - 目标库 16 项、1K 可见 5 行 / 2K 可见 9 行；首行 `company-target-doris-v4` 展示名 `10.19.16.105-doris库`，成功/错误/同步 `2,803.52 / 0.00 / 2,803.52`，title `28,035,174 / 0 / 28,035,174 条`。
  - 趋势悬停 `2026-12-17 周四同步量：28,035,174 条`；小时悬停 `13时：4,484,609 条`；七日趋势 7 个点 `0 / 0 / 0 / 16,525,726 / 14,816,787 / 26,192,075 / 28,035,174`；小时 09～13 时与 Oracle/API 一致，8 时 `0 条`，未来小时空。
- **左栏局部截图限制**：1K/2K 来源机构左栏局部截图已滚过首行，画面不能证明非零横条长度；`data-scrolling=true` 与 DOM/悬停测量（`112-source-19c` 宽条与 title）作为非零展示证据，左栏局部截图仅作滚动/局部视觉参考，不据此宣称首行静态条长。
- 文件 mtime 因归档解压统一显示为提取时刻（18:00 左右），不能用 mtime 推断拍摄时间；应以 `verifiedAt` / 日志时间 / 文件名时间戳为准。
- 负责人 2026-12-17 仅认可本次 1K、2K 阶段 A 静态页面截图效果；不等于实机目测、不补签 12 月 16 日人工结论、不代表阶段 B 或整体验收。

### 5.2 全量 PNG 可解码性

- 拟发布报告目录合计 40 张 PNG（003 目录 23 张 + R1 已提交 17 张；R2 目录自身无 PNG），在仓库外模拟树中逐张用 PNG 签名、IHDR、全部 chunk CRC、IDAT `zlib.decompress` 与扫描线字节长度校验：40/40 格式与解压完整（8-bit RGB 非隔行），总大小 13,043,741 B；R1 17 张已提交 PNG 文件哈希与旧清单一致。

## 6. A41～A43 逐项核对与建议结论

| 验收项 | 需求要求 | 证据路径 | 适用版本 | 本轮执行 | 历史证据引用 | 限制 | 建议结论 |
|---|---|---|---|---|---|---|---|
| A41 | 核对同任务/Topic/分区库内位点与 Kafka 边界，唯一实例从有效位点续读，不重复全量回补；缺失/越界隔离测试回归 | [003 报告 §3～4](../LARGE-SCREEN-KAFKA-SASL-003/REPORT.md)；[R1 阶段 A 报告 §3～5](../LARGE-SCREEN-KAFKA-SASL-003-R1/STAGE-A-REPORT.md)；`a41_first_batch_excerpt.txt`、`a41_log_analysis_summary.txt`、`stage-a-startup-first-batch.txt`、`stage-a-reconciliation.json`、`stage-a-log-analysis.json`、`a42_isolated_regression_tests.txt` | 12-15、12-16 版本（003）；12-17 版本（R1） | 离线复算通过；未重跑隔离测试 | 12-15：72 测试/7 类 Failures=0 Errors=0 Skipped=0；12-16 启动位点/边界吻合、`WAITING_END` 转入真实消费；12-17 从 `91,334,104` 续读至 `119,369,278`，CAS 连续 28,278 次、`Updates: 1`、无缺口/越界/缺失位点插入 | 12-17 固定积压不是“真实新增”；缺失位点/越界仅隔离测试覆盖，无真实缺位生产场景；R2 未重跑测试 | `PASS`（技术验证 + 历史隔离回归；不替代正式整体验收） |
| A42 | 对比消费前后五表及位点快照，按有效消息、跳过记录、时间和维度归属核算增量；回归 CAS 冲突及提交异常恢复，确认无重复计数 | [003 报告 §4、§11～13](../LARGE-SCREEN-KAFKA-SASL-003/REPORT.md)；[R1 阶段 A 报告 §6～7](../LARGE-SCREEN-KAFKA-SASL-003-R1/STAGE-A-REPORT.md)；`realtime-final-reconciliation.json`、`a42_snapshot_delta.txt`、`stage-a-reconciliation.json`、`stage-a-s0-summary.txt`、`stage-a-s1-summary.txt`、`a42_isolated_regression_tests.txt` | 12-15、12-16、12-17 版本 | 离线五表/日志复算通过；未写库、未重跑测试 | 三天五表增量与位点推进/日/小时/维度逐键一致；CAS 冲突与提交异常由历史隔离回归覆盖（`zeroAffectedRowsThrowsConflictAndSkipsWrites`、`moreThanOneAffectedRowThrowsConflict`、`recoversFromDbPositionAfterAdvanceConflict`、`samePositionRaceRepositionsToCommittedValue`、`commitFailureReReadsProgressAndRetriesSameBatch`、`unknownCommitResultDoesNotDoubleCount`、`recoveryRetriesDbReadWithoutPollingUntilSuccess` 等） | 12-17 追赶中间无五表一致性快照（仅 S0/S1；30s 采样/API 为辅助证据）；运行时提交异常边界未在日志直接观测；历史 A03 真实故障注入保持 `BLOCKED`；R1/R2 未重跑隔离回归 | `PASS`（三阶段五表与增量核对；隔离回归为历史引用；A03 仍 `BLOCKED`） |
| A43 | 以真实非零数据核对 Oracle、Dashboard API 和 B 版页面的今日与累计量、更新时间、分时及七日趋势；按既有精度换算，保留截图及负责人目测结果 | [003 报告 §5](../LARGE-SCREEN-KAFKA-SASL-003/REPORT.md)；[R1 阶段 A 报告 §8～9](../LARGE-SCREEN-KAFKA-SASL-003-R1/STAGE-A-REPORT.md)；`a43_reconciliation.txt`、`realtime-three-way-reconciliation.json`、`stage-a-verify.json`、`stage-a-api-summary.json`、`stage-a-auto-refresh-stats.json`、R1 `screenshots/`（17 张）及 003 `evidence/` 截图 | 12-15、12-16、12-17 版本；R5 B 版 UI 冻结 | 离线核对三面数值、精度换算、截图元数据；未启动页面、未实机目测 | 12-15 Oracle/API/UI 三面对账通过（R5 目测通过记录保留）；12-16 Oracle/API/页面 24 项检查通过、267 次刷新复算；12-17 S1/API/1K/2K 页面数值一致、275 次刷新复算、负责人认可本次 1K/2K 截图；12-16 单独人工结论未补签 | 2026-12-17 认可仅限静态截图、非实机目测；阶段 B 未执行；12-16 人工结论不补签；A03 `BLOCKED`；整体正式验收未关闭 | `PASS_AUTOMATED_AND_SCREENSHOT_REVIEW`（自动化与负责人静态截图认可；不宣告整体验收） |

### 6.1 隔离回归覆盖核对（源码/历史结果只读核对）

- 历史 12-15 运行 7 个测试类共 72 测试，Failures=0、Errors=0、Skipped=0（`a42_isolated_regression_tests.txt`）。对照四类要求核对命名与方法覆盖：
  - 缺失位点：`initializesFromBeginningAndCommitsOffsets`、`initializeInsertsBeginningWhenAbsent`、`initializeReturnsExistingWinnerWhenRowPresent`、`initializeHandlesConcurrentDuplicateKey`、`initializeFailsWhenWinnerMissing`、`advancesToBeginningWhenProgressIsBehindRetention`；
  - 越界：`pausesWhenProgressExceedsEnd`、`outOfRangeRechecksAtControlledInterval`、`truncatesOversizedPollAndReReadsRemainder`、`rechecksBeginningWhenRetentionAdvancesAfterOpen`、`consecutiveRetentionAdvanceOnlyAdvancesProgressAcrossRounds`、`consecutiveOutOfRangeEndsRoundBeforeRetryAndAppliesOnce`；
  - CAS 冲突：`zeroAffectedRowsThrowsConflictAndSkipsWrites`、`moreThanOneAffectedRowThrowsConflict`、`recoversFromDbPositionAfterAdvanceConflict`、`samePositionRaceRepositionsToCommittedValue`；
  - 提交异常：`commitFailureReReadsProgressAndRetriesSameBatch`、`unknownCommitResultDoesNotDoubleCount`、`recoveryRetriesDbReadWithoutPollingUntilSuccess`。
- 以上为历史测试结果引用；R1 与 R2 均未重新执行隔离回归（本轮禁止测试/构建）。历史 A03 “提交失败/结果未知”真实故障注入子项仍 `BLOCKED`；阶段 B 仍 `NOT_RUN`；不将缺失证据或历史阻断项标为通过。

## 7. 证据缺口与未覆盖项

1. 12-17 追赶过程缺少五表一致性中间快照（仅有 S0、S1 一致快照；30 秒样本、275 份 API 响应及批日志为辅助）。
2. 12-17 阶段 B 未执行：同一进程追平后再接收真实新增、新增跨自然小时刷新均未覆盖；14～17 时仅 `only_hour_change` 占位变化。
3. 12-17 17:01～17:12 网络异常为环境事实，异常根因未定位；恢复时无流量，不能推断有流量时恢复能力。
4. 12-16 单独人工目测结论未补签；2026-12-17 负责人认可仅针对 1K/2K 静态截图，不替代实机目测/阶段 B/整体验收。
5. 12-17 1K/2K 左栏局部截图已滚过首行，不能证明非零横条长度；以 DOM/悬停/整页数据为证并保留限制说明。
6. 历史 A03 提交失败/结果未知真实故障注入子项保持 `BLOCKED`；R1/R2 未重跑隔离回归与构建。
7. 12-16 辅助观测脚本 242 个重试目录（约 388 MB）保留于仓库外，未清理、未修复运行脚本；如后续需要小时级辅助观测，需另行确认修复版本与授权。
8. 外置配置文件仅作元数据存在性核对，未读取或复制内容；本轮无凭据泄露。
9. 不宣告整体正式验收通过；正式基线状态回写与整体关闭需负责人另行决策和独立任务授权。

## 8. 基线差异与建议（本轮仅记录，不越权修改）

- 已按授权更新 `docs/features/large-screen/README.md` 中 003、R2 任务进度及 Kafka SASL 状态说明；`REQUIREMENTS.md`、`ACCEPTANCE.md`、`docs/baseline/` 六份正式基线、产品代码、测试代码、配置均未修改。
- 观察到的既有基线差异（未修改，建议负责人决定后续维护任务）：
  - `docs/features/README.md` 第 57 行功能总索引中 large-screen 状态仍为早期描述（“首个实施任务尚未下发，12 项验收用例均为 NOT_RUN”），与实际进展不一致；
  - `docs/features/large-screen/README.md` 中 3 条历史旧链接指向基线中不存在的 Java 路径（`DynamicBatchSizeManager.java`、`BatchTransactionExecutor.java`、`StatsScheduler.java`），为基线既有内容，本轮未改动；
  - 功能 README 中“12 项验收用例均为 NOT_RUN”等旧状态文字与当前实际状态存在历史滞后，正式确认与关闭应由负责人复审后另行处理。
- A41～A43 正式验收状态是否回写至 `ACCEPTANCE.md`、整体正式验收与基线关闭，待负责人复审本报告及发布后另行授权；本轮不擅自更新正式基线。

## 9. 发布前模拟检查（仓库外临时副本）

- 模拟树：`/root/cdc-handoff/LARGE-SCREEN-KAFKA-SASL-003-R2-PREPUBLISH-20261217-182243`：以 `git archive 882f57854b5f713995cc8639a08c6a7d6f641847` 解出基线树，叠加拟发布的 003 目录 45 文件、R1 未跟踪 26 文件、修改后的功能 README 及 R2 新目录 2 文件，未改动真实工作区与索引。基线树共 3,099 文件。
- 检查结果：
  - Markdown 链接：脚本扫描 003/R1/R2 报告与功能 README 共 **113** 条相对链接；断链 **3**（仅既有的 3 条旧 Java 路径：`DynamicBatchSizeManager.java`、`BatchTransactionExecutor.java`、`StatsScheduler.java`，R2 新报告内链接全部可解析）。
  - 图片可解码性：40/40 PNG（003 23 + R1 17）通过签名/IHDR/CRC/zlib 解压校验，总大小 13,043,741 B；无损坏。
  - 证据引用：具体证据路径引用 **49** 条（仓库内可解析 **40** 条、外部原始路径或简写 **9** 条），仓库内缺失 **0** 条。
  - 敏感凭据扫描：对拟发布报告/JSON/README 扫描口令赋值、JAAS 配置键、内置账号名、JDBC 连接串、私钥标记与 GitHub 令牌前缀等模式，**0 处匹配**（如发现仅报位置不回显内容）。
  - 禁用文件检查：拟发布报告中无 `.log`、`.gz`、`.zip`、`.jar` 或完整观测日志/浏览器响应目录/重复截图/个人配置；目录仅报告与精选证据结构。
  - 旧 R1 清单在模拟树校验：33/34 OK + 1 预期差异（修订派生 JSON），与 §2.5 一致；新 `SHA256SUMS.txt` 在模拟树根执行 `sha256sum -c` 验证 **73/73 OK**（0 失败、0 缺失）。
- 拟发布文件分类（相对仓库根）：

| 分类 | 路径 | 文件数 | 总大小 | 说明 / 排除原因 |
|---|---|---:|---:|---|
| 需要新增 | `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/` | 45 | 8,541,657 B | 含修订后的 `REPORT.md`、派生 JSON、23 张 PNG、审批/WRITE-SQL 与证据文件 |
| 需要新增 | `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/`（未跟踪部分） | 26 | 1,299,682 B | `APPROVAL.md`、`PHASE1-PRECHECK.md`、`STAGE-A-REPORT.md`、`WRITE-SQL.sql`、4 个 phase1 证据、18 个 stage-a 文件（含历史 `SHA256SUMS.txt`） |
| 需要新增 | `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R2/` | 2 | 63,626 B（报告 51,032 B + 清单 12,594 B） | 新增综合复核报告 `REPORT.md` 与本清单 `SHA256SUMS.txt` |
| 需要修改 | `docs/features/large-screen/README.md` | 1 | 24,233 B | 仅任务进度与状态说明 |
| 已发布引用（不重复发布） | `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/screenshots/*.png` | 17 | 4,823,559 B | 基线已跟踪、未改动；仅引用，旧历史清单覆盖；不再次暂存 |
| 仓库外保留（排除） | 12-15 快照/日志、12-16 realtime 原始目录、12-17 PHASE2 原始目录、交接目录、备份、复算脚本、模拟树 | — | — | 完整日志（如 251～264 MB 后端日志）、267/275 份响应、242 个重试目录、原始快照/脚本等不进入仓库；个人 `.claude/settings.local.json` 与非本任务配置保留原状；外置配置未读取/未复制 |

- 合计拟发布（新增 + 修改，不含清单自身时 73 项；含清单自身 74 文件）：不含清单 73 项合计 **9,916,604 B**，含清单 74 文件合计 **9,929,198 B**。
- 发布提交信息（负责人复审后授权，任务编号 `LARGE-SCREEN-KAFKA-SASL-003-R2-PUBLISH`）：`docs(large-screen): 发布SASL-003三阶段验收报告及复核证据`。

## 10. 本轮交付物与停止点

- 本轮实际修改/新增文件（仅以下范围）：
  - 修改：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/REPORT.md`
  - 修改：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/evidence/20261216-realtime/realtime-browser-auto-refresh-final-stats.json`
  - 修改：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/STAGE-A-REPORT.md`
  - 修改：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R1/evidence/stage-a/stage-a-auto-refresh-stats.json`
  - 修改：`docs/features/large-screen/README.md`
  - 新增：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R2/REPORT.md`
  - 新增：`docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003-R2/SHA256SUMS.txt`
- 未重跑隔离回归/测试/构建，未连接数据库/Kafka/ZooKeeper/业务接口，未写库，未执行 SQL/40/41/43/重放/性能优化，未启动任何服务。
- R2 离线复核阶段未暂存、未提交、未推送；负责人复审后另按 `LARGE-SCREEN-KAFKA-SASL-003-R2-PUBLISH` 授权完成发布前复核修订、提交与推送。整体正式验收状态不因发布关闭；阶段 B 仍 `NOT_RUN`，历史 A03 子项仍 `BLOCKED`。
