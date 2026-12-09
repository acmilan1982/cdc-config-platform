# LARGE-SCREEN-ACCEPTANCE-001-R3 · 第一阶段受控测试审批包（修订 R1）

> 状态：**待人工批准**。本目录为阶段一（A01/A02/A03/A04/A12 受控 Kafka 测试）的完整 SQL 与执行计划。
> **尚未对 Oracle 执行任何写操作；尚未启用消费者写库。**
> 不创建 LSACC_R2、不启动 5202、不为页面造数（R3 顺序取代 R2）。
>
> 本次修订相对初稿：
> 1. 核对实现口径（启动解析一次、运行中固定、重启生效），说明与验收口径一致及代码位置；
> 2. `20/21/30/31` 全部改为“带校验、失败即回滚”的写入，并保存/校验写前原值；
> 3. 每个场景/变体/边界提供可独立执行的脚本入口；
> 4. A01 用**两个测试 Topic** 验证“改配置后原实例继续读旧 Topic，重启后读新 Topic”；
> 5. 修正 A02 逐条预期（原稿 12-09 日汇总与 23/09 小时项有误）；
> 6. A03 重启/边界、A12 同位点竞争补齐取证步骤；
> 7. 审批材料与命令示例中的数据库口令统一为占位符。

## 1. 实现口径核对（代码位置，未发现差异）

| 口径 | 实现 | 位置 |
|---|---|---|
| 启动时解析一次 `server-log-topic-name` | 启动器解析任务配置与 Topic 一次后构造引擎并起单线程；`runLoop` 内不再重解析 | `KafkaStatsConsumerStartup.java:69-103`、`105-123` |
| 运行中固定 Topic（仅分区 0） | 构造器固定 `new TopicPartition(topic, 0)`，`open/processOnce` 不读配置 | `KafkaStatsConsumerEngine.java:86-111`、`117-190` |
| 配置变更通过重启生效 | 每次进程启动重新走 `KafkaStatsTopicResolver` 唯一解析 | `KafkaStatsTopicResolver.java:30-62` |

结论：**与验收口径一致，无代码差异**。因此 A01 以“运行中改配置 + 追加消息仍读旧 Topic；重启后读新 Topic”取证。

## 2. 现场基线（2026-12-09 只读核对）

| 对象 | 现状 |
|---|---|
| CDC_SERVER | 1 行：`Server001`（FG_ACTIVE=1） |
| CDC_SERVER_CONFIG | 1 行：`001 / Server001 / server-log-topic-name / cdc.sync.server.logs.v1 / 0` |
| CDC_STATS_TASK_CONFIG | 仅 `LARGE_SCREEN_STATS`；**缺 `LARGE_SCREEN_KAFKA_STATS`** |
| 五张统计表 + CDC_STATS_KAFKA_OFFSET | **各任务均 0 行**（只读复核） |
| 现有 8080 后端（pid 7415） | 未设 `CDC_KAFKA_BOOTSTRAP_SERVERS`，消费者暂停，无并发写 |
| 测试 Broker | `10.19.16.111:9092` 连通，PLAINTEXT 无认证，单 Broker id=0 |

## 3. 测试 Topic（已创建并写入，保留）

单分区、RF=1，命名含唯一后缀，均不含真实日志：

| 用例 | Topic | 记录数 / 分区 0 |
|---|---|---|
| A01 主 | `lsacc-r3-a01-20261209t1500` | beginning=0，end=7 |
| A01 二段（两 Topic 验证） | `lsacc-r3-a01b-20261209t1500` | beginning=0，end=3 |
| A02 | `lsacc-r3-a02-20261209t1500` | beginning=0，end=10（含跨整点追加 2 条，offset8、9） |
| A03 | `lsacc-r3-a03-20261209t1500` | beginning=0，end=6（稍后追加 2 条） |
| A04 | `lsacc-r3-a04-20261209t1500` | beginning=0，end=8（全部坏消息） |
| A12 | `lsacc-r3-a12-20261209t1500` | 现有 10 条；竞态前 `delete-records` 清空（beginning=end=E），再于 E 处重投 10 条 |

全程**不读取、写入或改变真实 Topic `cdc.sync.server.logs.v1`**，不移动原有消费组与真实 Oracle 位点。

## 4. 写入模型（全部带校验，失败即在提交前回滚退出）

- **写前原值**：`00-snapshot.sql` 只读快照到 `/tmp/r3-prewrite-snapshot.txt`，作为整体写前原值留档。
- **启动前确认（仅“期望正常启动”场景）**：A01-1/2/3、v0、A02/A03/A04/A12 在启动前执行 `05-verify-topic-config.sql <本轮测试Topic>`，确认唯一中心端、唯一且非空的 Topic 配置**等于本轮测试 Topic**、任务 `ENABLED=1`；不满足则 `WHENEVER SQLERROR ... EXIT FAILURE`。
- **无效配置变体（A01 v1..v5）不走 `05`**：`05` 的正常口径校验会把无效配置提前拦下，导致看不到产品自身的暂停日志。这些变体由 `21` APPLY 建立无效状态后**直接启动进程**，通过条件是产品 WARN 暂停日志 + 位点/五表无增量（见 §6 A01-4）。
- **单步写入**：`10/20/21/31` 均为 PL/SQL 块：先校验“目标行数 / 写前原值”，执行后校验 `SQL%ROWCOUNT=1`，全部通过才 `COMMIT`；任一不符即 `ROLLBACK` 并 `RAISE`（SQL*Plus 以失败退出）。`20` 的 UPDATE 以 `WHERE ID_SERVER_CONFIG='001' AND SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name' AND CONFIG_VALUE=<旧值>` 做“主键+原值”双重 CAS，并在 COMMIT 前回读新值核对。
- **恢复前先停实例**：最终恢复真实 Topic 配置前，必须先停止 5200/5201 测试实例并确认端口无监听（运维前置，见 `30` 头部）。
- **恢复脚本**：`30-restore-all.sql` 在删除前校验“六表无其他任务数据、配置仅为测试值/空白/真实基线、无未知中心端/未知配置行”，任一不满足即整体回滚、不删任何数据；提交前再核对恢复结果（配置/中心端/任务配置/六表残留/v5 快照行），不符同样整体回滚。位点行仅删除 `lsacc-r3-%` 测试 Topic；非测试 Topic 残留会触发核对失败并整体回滚，不会误删真实 Topic 位点。

命令示例统一使用占位符（本地注入 `$DB_USER` / `$DB_PWD`）：

```bash
# 只读快照
sqlplus -S "$DB_USER/$DB_PWD@//192.168.174.65:1521/prod.enmotech.com" @00-snapshot.sql
# 启动前确认（示例 Topic 为 A02）
sqlplus -S "$DB_USER/$DB_PWD@//192.168.174.65:1521/prod.enmotech.com" \
  @05-verify-topic-config.sql lsacc-r3-a02-20261209t1500
# 单步写入（示例：切到 A01）
sqlplus -S "$DB_USER/$DB_PWD@//192.168.174.65:1521/prod.enmotech.com" @20-set-topic-a01.sql
```

## 5. 脚本清单与执行顺序（每步可独立执行）

| 阶段 | 入口 | 作用 | 影响 |
|---|---|---|---|
| 通用 | `00-snapshot.sql` | 写前只读快照 | 无写 |
| 通用 | `05-verify-topic-config.sql <Topic>` | 启动前口径确认 | 无写 |
| 初始化 | `10-insert-task-config.sql` | 补 `LARGE_SCREEN_KAFKA_STATS`（ENABLED=1,BATCH_SIZE=1000） | +1 行 |
| A01 | `20-set-topic-a01.sql` | 真实 → A01 主 Topic | 1 行 |
| A01 | `20-set-topic-a01b.sql` | A01 主 → A01b（运行中改配置） | 1 行 |
| A01 | `31 ... A01B_RESET 3` | 删 A01b 位点（非零最早位置用） | 1 行 |
| A01 | `21 ... v0..v5 APPLY/RESTORE` | 5 个异常配置变体，各自独立执行并即时恢复（v5 含快照行） | CDC_SERVER_CONFIG 0~2 行/次 |
| A02 | `20-set-topic-a02.sql` | A01b → A02 | 1 行 |
| A03 | `20-set-topic-a03.sql` | A02 → A03 | 1 行 |
| A03 | `31 ... A03_TO_0 8` / `A03_TO_100 8` / `A03_TO_8 100` | 低于最早 / 高于末端 / 复位 | 1 行/次 |
| A04 | `20-set-topic-a04.sql` | A03 → A04 | 1 行 |
| A12 | `20-set-topic-a12.sql` | A04 → A12 | 1 行 |
| A12 | `31 ... A12_RESET <旧位点>` | 清 A12 位点（重跑用；首次无行可跳过） | 1 行 |
| 收尾 | `30-restore-all.sql` | 恢复全部现场 | 删除测试行 |

> 说明：`21` 与 `31` 为“参数化的单入口”，每次调用只作用于一个变体/步骤，前置校验不符即回滚，因此每个场景都可独立执行。

## 6. 各用例逐步操作与预期

> 维度口径：`CDC_STATS_DIM_CUMULATIVE` / `CDC_STATS_DIM_DAILY` 按 `(DIM_TYPE, DIM_VALUE[, STAT_DATE])` 存行，`DIM_TYPE ∈ {SOURCE_DATA_SOURCE, TARGET_DB}`；**每条消息各向“源”与“目标”各贡献 +1**。`resultCode` 0=成功、1=错误。

### A01 · 起点、两 Topic 固定、非零最早位置、异常配置

**A01-1 基线消费（a01，5 条，offset 0..4）**
1. `20-set-topic-a01.sql`（真实→a01）；`05-verify-topic-config.sql lsacc-r3-a01-20261209t1500` 通过后启动 5201。
2. 预期：a01 位点 `0→5`；累计 +成功3/错误2；日 2026-12-09 (3,2,5)；小时 12-09 10 时 +5；
   维度累计：源 `R3S1(1,2,3)`、`R3S2(2,0,2)`；目标 `R3T1(1,1,2)`、`R3T2(2,1,3)`。

**A01-2 运行中改配置 + 追加消息仍读旧 Topic（两 Topic 验证）**
1. 保持 5201 运行；执行 `20-set-topic-a01b.sql`（配置改为 a01b，**不重启**）。
2. 向 **a01** 追加 2 条（offset 5 成功 S2→T1 10:40；offset 6 错误 S1→T2 10:45）。
3. 预期：旧实例仍读 **a01**，消费这 2 条，a01 位点 `5→7`；累计 +成功1/错误1 → 累计 成功4/错误3；小时 10 时累计 7。
   —— 若原实例改读 a01b，则本条不成立（即失败）。
4. 重启 5201（此时配置为 a01b）：新实例读 **a01b**，消费 3 条（11:00 成功、11:05 成功、11:10 错误），a01b 位点 `0→3`。
5. 预期总账：累计 成功6/错误4（共10）；小时 10 时=7、11 时=3；
   维度累计：源 `R3S1(1,3,4)`、`R3S2(3,0,3)`、`R3S3(2,1,3)`；目标 `R3T1(2,1,3)`、`R3T2(2,2,4)`、`R3T3(2,1,3)`。
   位点：a01=`7`、a01b=`3`。

**A01-3 非零最早位置（在 a01b 上做）**
1. 停 5201；对 a01b 执行 `delete-records before=1`（beginning 变 1）；执行 `31 ... A01B_RESET 3` 删除 a01b 位点行。
2. 启动 5201（配置仍为 a01b）。预期：无位点→按最早位置 1 初始化，日志记录“以最早位置 1 初始化”，消费 offset 1、2（成功 11:05、错误 11:10）→ 增量 成功1/错误1，a01b 位点 `1→3`。
3. 维度累计：源/目标 `R3S3`、`R3T3` 各再 +成功1/错误1 → `R3S3(3,2,5)`、`R3T3(3,2,5)`；累计总 成功7/错误5。

**A01-4 异常/孤立配置变体（每次：`21 ... APPLY` → 记录位点/计数基准 → **直接启动进程、不经 05** → 观察产品 WARN → 停进程 → `21 ... RESTORE`）**

关键：无效配置用例必须让**测试进程真正启动**，以产品自身暂停日志取证；启动前**不要执行 `05`**（否则会被正常口径校验提前拦下）。启动参数同 §7（bootstrap 指向开发 Broker，绑定 127.0.0.1:5201）。应用不会崩溃：`KafkaStatsConsumerStartup` 捕获后只 WARN 并暂停。

| 变体 | 入口 | 产品日志（逐字，前缀 `大屏 Kafka 消费未启动，原因：`） |
|---|---|---|
| v0 孤立配置（GHOST01） | `21 ... v0 APPLY` / `... v0 RESTORE` | 无暂停；应为 `大屏 Kafka 消费已启动：task=... topic=lsacc-r3-a01b-20261209t1500 ...`；产品不打印 `WAITING_END`，以“无 WARN + offsets/五表 S/E/N 不变”取证 |
| v1 配置缺失 | `21 ... v1 APPLY` / `... v1 RESTORE` | `中心端 Server001 缺少 CONFIG_KEY='server-log-topic-name' 配置` |
| v2 配置空白 | `21 ... v2 APPLY` / `... v2 RESTORE` | `中心端 Server001 的 CONFIG_KEY='server-log-topic-name' 配置为空白` |
| v3 配置重复 2 条 | `21 ... v3 APPLY` / `... v3 RESTORE` | `中心端 Server001 的 CONFIG_KEY='server-log-topic-name' 配置重复 2 条` |
| v4 CDC_SERVER 2 条 | `21 ... v4 APPLY` / `... v4 RESTORE` | `CDC_SERVER 登记了 2 个中心端，无法唯一确定日志 Topic` |
| v5 CDC_SERVER 0 条 | `21 ... v5 APPLY` / `... v5 RESTORE` | `CDC_SERVER 未登记任何中心端` |

> v5 APPLY 先把 Server001 原行快照到 `CDC_SERVER_CONFIG(ID=R3V5SNP1)`，再定点删除 `WHERE SERVER_ID='Server001'`；RESTORE 按快照原值还原并清理快照行（不再硬编码恢复值）。

**通过条件**：应用正常启动且出现上表对应 WARN；`21` 尾部 offsets 逐行、五表 `S/E/N` 三列相对 APPLY 快照**无增量**（行数不变不代表未更新）。APPLY 与 RESTORE 两次尾部输出对比（`SERVER_CNT`/`CFG_CNT` 在两者间本就不同，不参与比较）。若进程未真正启动（被外部校验拦截）或日志不符，则该项 **BLOCKED**。

> v1..v5 的 RESTORE 前置校验依赖各自 APPLY 后的状态；若中途停止，直接跑 `30-restore-all.sql`。`21` APPLY 本身不启动进程、也不会校验 Topic 正常性，故不会被 05 语义干扰。

**A01-5 日志查询回归**：对现有 8080 调用 `GET /api/log-query/status` 返回正常。

### A02 · 跨整点/跨午夜/时间回退/双空（a02，单批 10 条，offset 0..9）

先 `20-set-topic-a02.sql` → 停 5201 → `05-verify-topic-config.sql lsacc-r3-a02-20261209t1500` → 启动并消费 10 条（原 8 条 + 跨整点追加 2 条，位于 offset 8、9）。

| # | 输入 | 有效时间（规则） | 归类 |
|---|---|---|---|
| 1 | 成功 2026-12-08 23:59:59 | 12-08 23:59:59 | 日12-08 / 时12-08 23 |
| 2 | 错误 2026-12-09 00:00:00 | 12-09 00:00:00 | 日12-09 / 时12-09 00 |
| 3 | 成功 2026-12-09 10:15:30 | 10:15:30 | 日12-09 / 时10 |
| 4 | 错误 仅 insertTime 10:59:59 | 10:59:59 | 日12-09 / 时10 |
| 5 | 成功 targetTime 08:00（insertTime 12:00） | **取 targetTime 08:00** | 日12-09 / 时08 |
| 6 | 成功 无任何时间 | 无 | **仅累计 + 累计维度**（不进日/时/日维度） |
| 7 | 错误 targetTime 空白 + insertTime 11:30 | 取 insertTime 11:30 | 日12-09 / 时11 |
| 8 | 成功 12-09 23:59:59，无维度 | 23:59:59 | 日12-09 / 时23，维度归 `__UNIDENTIFIED_*__` |
| 9 | 成功 2026-12-09 09:59:59（跨整点追加，offset8） | 09:59:59 | 日12-09 / **时09** |
| 10 | 错误 2026-12-09 10:00:00（跨整点追加，offset9） | 10:00:00 | 日12-09 / **时10** |

> #9/#10 为跨整点样例：同一批次内 09:59:59→时09、10:00:00→时10，验证按小时截断而非按分钟聚合。

**逐条贡献（增量，用于复核）：**

- #1：累计 成功+1；日12-08 成功+1；时12-08 23 +1；维度源 `R3S1` 成功+1、目标 `R3T1` 成功+1；维度日12-08 源`R3S1`/目标`R3T1` 成功+1。
- #2：累计 错误+1；日12-09 错误+1；时12-09 00 +1；源/目标 `R3S1`/`R3T1` 错误+1；维度日12-09 同键错误+1。
- #3：累计 成功+1；日12-09 成功+1；时10 +1；源/目标 `R3S2`/`R3T2` 成功+1；维度日12-09 同键成功+1。
- #4：累计 错误+1；日12-09 错误+1；时10 +1；`R3S2`/`R3T2` 错误+1；维度日12-09 同键错误+1。
- #5：累计 成功+1；日12-09 成功+1；**时08** +1；`R3S1`/`R3T1` 成功+1；维度日12-09 同键成功+1。
- #6：累计 成功+1；**仅**维度累计 `R3S1`/`R3T1` 成功+1；**不**进日/时/维度日。
- #7：累计 错误+1；日12-09 错误+1；**时11** +1；`R3S2`/`R3T2` 错误+1；维度日12-09 同键错误+1。
- #8：累计 成功+1；日12-09 成功+1；**时23** +1；源 `__UNIDENTIFIED_SOURCE__`、目标 `__UNIDENTIFIED_TARGET__` 各成功+1；维度日12-09 同键成功+1。
- #9：累计 成功+1；日12-09 成功+1；**时09** +1；`R3S1`/`R3T1` 成功+1；维度日12-09 同键成功+1。
- #10：累计 错误+1；日12-09 错误+1；**时10** +1；`R3S2`/`R3T2` 错误+1；维度日12-09 同键错误+1。

**汇总预期（10 条）：**

- 累计：成功 6 / 错误 4（共 10）。
- 日：12-08 `(1,0,1)`；12-09 `(4,4,8)`（#6 无时间不计）。
- 小时：12-08 23=`1`；12-09 00=`1`、08=`1`、**09=`1`**、10=`3`、11=`1`、23=`1`。
- 维度累计（源）：`R3S1(4,1,5)`、`R3S2(1,3,4)`、`__UNIDENTIFIED_SOURCE__(1,0,1)`。
- 维度累计（目标）：`R3T1(4,1,5)`、`R3T2(1,3,4)`、`__UNIDENTIFIED_TARGET__(1,0,1)`。
- 维度日 12-08：源`R3S1(1,0,1)`、目标`R3T1(1,0,1)`。
- 维度日 12-09：源 `R3S1(2,1,3)`、`R3S2(1,3,4)`、`__UNIDENTIFIED_SOURCE__(1,0,1)`；目标 `R3T1(2,1,3)`、`R3T2(1,3,4)`、`__UNIDENTIFIED_TARGET__(1,0,1)`。

### A03 · 业务 offset 与 Kafka 位点分离、边界与重启

先 `20-set-topic-a03.sql` → 停 5201 → `05-verify-topic-config.sql lsacc-r3-a03-20261209t1500` → 启动。

**触发方式与通过条件：**

| 子项 | 触发方式 | 通过条件（可实测证据） |
|---|---|---|
| 正常消费 | a03 单批 6 条 | 消息体 `offset`(7000001…) 被忽略；位点=Kafka record+1；`NEXT_OFFSET=6`；增量 成功4/错误2 |
| 等于末端重启 | 停 → 同参数重启 | 产品不打印 `WAITING_END`；以“启动成功日志 + 无 WARN + 位点仍 6 + 五表 S/E/N 在观察窗内不变”取证 |
| 等于末端后追加 | 向 a03 追加 2 条（offset6 成功、offset7 错误），保持运行 | 位点 `6→8`；增量 成功1/错误1 |
| 低于最早位置 | 停；`31 ... A03_TO_0 8`；`KafkaTool delete-records a03 0 3`；`describe` 确认 beginning=3、end=8；启动 | 逐字 WARN `Kafka 进度 0 早于最早可读位置 3（缺口 3 条无法补算），条件推进到可读起点`；缺口不计统计；再消费 offset3..7（成功3/错误2）→ 位点 8 |
| 高于末端 | 停；`31 ... A03_TO_100 8`；启动 | 逐字 WARN `Kafka 进度 100 超出末尾位置 8，暂停大屏消费并等待人工核对`；不消费、位点不变；随后 `31 ... A03_TO_8 100` 复位 |
| 提交失败/结果未知 | 单实例 A03 无法确定性注入 → **BLOCKED** | 自动化证据：`KafkaStatsConsumerEngineTest.commitFailureReReadsProgressAndRetriesSameBatch`、`.unknownCommitResultDoesNotDoubleCount`；`KafkaStatsBatchServiceTest.zeroAffectedRowsThrowsConflictAndSkipsWrites`、`.moreThanOneAffectedRowThrowsConflict`。A12 实际竞争走同一 `enterRecovery` 路径，作为附加实测证据 |

**A03 回拨重放增量（单列，基于 a03 现有 8 条 offset0..7）**

`低于最早位置` 子项（`31 ... A03_TO_0 8` + `KafkaTool delete-records a03 0 3` + 重启）的统计增量单列如下，便于与“缺口不计统计”逐项核对：

- 缺口 offset0..2（3 条，已被 `delete-records` 删除）：**+0**（仅把位点条件推进到 3，不写五表）。
- 回拨重放 offset3..7（5 条）：累计增量 **成功+3 / 错误+2**；日 12-09 +(3,2,5)；小时 12-09 10 时 +5；维度累计 源 `R3S1(2,1,3)`、`R3S2(1,1,2)`，目标 `R3T1(2,0,2)`、`R3T2(1,2,3)`。
- 重放后总账：累计 成功5→8 / 错误3→5（共 8→13）；a03 位点 `0→8`（`A03_TO_0` 置 0 后经缺口推进到 3，再重放至 8）。

**BLOCKED 规则**：`低于最早位置`（delete-records 后 beginning 不为 3）或 `高于末端`（未出现上述逐字 WARN）若未被**实际触发**，对应子项记 **BLOCKED**，不以推断代替实测；`提交失败/结果未知` 在单实例 A03 中直接记 **BLOCKED**，附上表自动化用例，不得以推断冒充实测。

### A04 · 整批坏消息（a04，8 条全部不可解析）

`20-set-topic-a04.sql` → 停 5201 → `05 ... lsacc-r3-a04-20261209t1500` → 启动消费。
报文：非 JSON、`{}`、`resultCode=2`、`"x"`、`2^32`、非法时间、布尔时间、JSON 数组。
预期：五表**无任何变化**；位点 `0→8`；逐条 WARN（含主题/分区/offset/原因）；页头更新时间不变（8080/5173 页面核对）。

### A12 · 并发提交竞争（a12，两实例同起点，确定性触发）

`20-set-topic-a12.sql` → 停 5201/5200 → `05 ... lsacc-r3-a12-20261209t1500`。

**确定性触发步骤**（保证两实例都先读到同一起点，再出现迟到批次）：
1. 清空 a12：`KafkaTool describe` 记 `end=E`；`KafkaTool delete-records a12 0 E`；再 `describe` 确认 `beginning=end=E`（E 当前为 10）。
2. 若存在 a12 位点行（重跑），`31 ... A12_RESET <旧位点>` 删除；首次无行可跳过。
3. 启动 5201 与 5200（同 bootstrap、同配置、同分区 0）。等待两个进程均出现 `大屏 Kafka 消费已启动：task=LARGE_SCREEN_KAFKA_STATS topic=lsacc-r3-a12-...`，并确认 `CDC_STATS_KAFKA_OFFSET` 已有 `NEXT_OFFSET=E` 的行（空 Topic 上两实例均停在 E）。**此时记 `S0` 快照**：五表 `S/E/N` + a12 位点。
4. **此时再**向 a12 投递 10 条（成功 6：`#1,3,5,6,8,9` / 错误 4：`#2,4,7,10`），落到 offset `E..E+9`。
5. 两实例各自从 E 拉取同一批并聚合，随后竞争 `UPDATE ... WHERE NEXT_OFFSET=E`：一实例 CAS 成功（影响 1 行），另一实例影响 0 行并进入恢复分支。两实例停稳在 E+10 后**记 `S1` 快照**（同 S0 口径）。

**通过条件（每轮快照核对，仅以增量判定）**：
- **只比较 `S1−S0` 增量**：A01/A02/A03 已使五表累积，绝对总量不参与判定；`S0`/`S1` 均为（五表 `S/E/N` + a12 位点）。
- **增量恰好为 10 条一次**（`S1−S0`）：累计 成功+6/错误+4；日 12-09 +(6,4,10)；小时 12-09 11 时**唯一一行 +10**；维度累计 源 `R3S1(3,2,5)`、`R3S2(3,2,5)`，目标 `R3T1(3,2,5)`、`R3T2(3,2,5)`；a12 位点 `E→E+10`（E=10 时即 20）。若增量为翻倍（+12/+8）即判失败（重复累计）。
- **同位点 CAS 冲突实证**：失败实例日志必须出现 `Kafka 批次提交结果未知或失败，丢弃内存批次并重新读取库内已提交进度: ...Kafka offset CAS expected 1 row, got 0. task=... topic=lsacc-r3-a12-... partition=0, old=E, new=E+10...`，随后 `Kafka 进度恢复完成，按库内位置 E+10 继续消费`。
- 页面订阅数来源与接口无 `top.tables`（8080 API）。

**BLOCKED 规则**：若失败实例未出现上述“丢弃批次/恢复完成”日志，或该 WARN 为 `got 1`/`old≠E`（未证实同位点 CAS 竞争），则“并发 CAS 竞争”子项记 **BLOCKED**，附自动化证据 `KafkaStatsConsumerEngineTest.samePositionRaceRepositionsToCommittedValue`、`KafkaStatsBatchServiceTest.zeroAffectedRowsThrowsConflictAndSkipsWrites`；不得用单实例消费或仅“停在 E”的结果冒充竞争通过。

## 7. A03 / A12 取证步骤（日志侧）

测试实例启动参数（仅本机）：

```bash
CDC_KAFKA_BOOTSTRAP_SERVERS=10.19.16.111:9092 \
java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar \
  --server.address=127.0.0.1 --server.port=5201
```

- **A03 重启**：每步先 `kill` 再以相同参数重启；关键日志（启动成功、缺口推进 WARN、越界 WARN、丢弃批次/恢复完成）连同时间戳抓取到 `evidence/r3/`。`WAITING_END` 不打印，以“无 WARN + 位点/五表 S/E/N 不变”取证。
- **A03 边界**：`delete-records` 用 `/tmp/r3-kafka` 工具执行，记录前后 `describe` 的 beginning/end。
- **A12 确定性竞争**：先 `delete-records` 清空并确认 beginning=end=E，两个实例都启动并停在 E；投递前记 `S0`（五表 `S/E/N` + a12 位点），投递 10 条并停稳在 E+10 后记 `S1`，以 `S1−S0` 增量（累计+6/+4、时 11 时唯一行+10、位点 E→E+10）作为“仅一次累计”的量化证据；两进程 PID 与启动时间入证；抓取失败实例 WARN（含 `Kafka offset CAS expected 1 row, got 0 ... old=E, new=E+10`）与“按库内位置 E+10 恢复”日志，证实同位点 CAS 冲突。
- 所有 Kafka 侧操作用 `BOOTSTRAP=10.19.16.111:9092`，仅作用于 `lsacc-r3-*` 测试 Topic。

## 8. 风险与恢复

- **风险 1**：临时改/删 `CDC_SERVER`、`CDC_SERVER_CONFIG` 可能被其他实时读取功能短暂读到。负责人已确认（2026-12-09）开发环境未运行 sync-server、当前无其他程序使用这两张表；仍按窗口内独占、每步即时恢复执行。
- **风险 2**：消费者测试写入真实统计表；测试任务基线为 0 行，结束时按 `30-restore-all.sql` 按任务码精确删除并逐表核对 0；脚本在删除前校验“无其他任务数据”，防止误删。
- **风险 3**：测试实例端口 5201/5200 仅供本机；不触碰 8080/5173 与 5202。
- **回滚**：任一异常即停测试实例，先跑 `30-restore-all.sql`（前置：已停实例、端口无监听），再报告；测试 Topic 保留、不删除。

## 9. 请求批准

请批准：
1. 按 §5 执行 `10/20/21/31` 及消费者自动写入（测试窗口）；
2. 启动 5201/5200 测试实例（产品 jar，bootstrap 指向开发 Broker，仅绑定 127.0.0.1）；
3. 结束后按 `30-restore-all.sql` 恢复并核对。

批准后按 A01→A02→A03→A04→A12 顺序执行，逐项留证；阶段一五项均 PASS 且现场恢复后，再进入阶段二（真实日志，另行按 §12.2 提交启用真实日志写入的审批）。
