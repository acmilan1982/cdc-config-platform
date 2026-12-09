# R3 阶段二 · 真实日志消费审批材料

- 关联任务：`LARGE-SCREEN-ACCEPTANCE-001-R3`（阶段二 · 条件触发）
- 分支：`develop`
- 状态：**待负责人明确批准后执行**。负责人已选定 **D1（A03「提交失败/结果未知」子项保持 `BLOCKED`，豁免推进阶段二）+ 方案 A（从最早可读位点全量开始，不执行 41 播种）**；本文件据此更新。**尚未写库、尚未启动真实消费**，等负责人明确批准 `40` 执行与 5201 启动后动手。
- 触发依据：`R3-APPROVAL/README.md` §9「阶段一五项均 PASS 且现场恢复后，再进入阶段二（真实日志，另行按 §12.2 提交启用真实日志写入的审批）」。
- 前置：阶段一已执行并恢复（A01/A02/A03/A04/A12，其中 A03「提交失败/结果未知」子项 `BLOCKED`，详见 §7）。现场已恢复到基线。

> 本文件不替代 `CLAUDE.md §12.2` 的人工逐步授权。`§3` 列出的每一条写操作，均需负责人明确回复同意后方可执行。

---

## 1. 本次只读侦察结果（点时刻快照，执行前需重新 describe 核对）

| 项 | 只读实测 | 说明 |
| --- | --- | --- |
| 真实 Topic | `cdc.sync.server.logs.v1` | 解析来源：`CDC_SERVER_CONFIG` 行 `001`（Server001 / server-log-topic-name），值即该 Topic |
| 分区 | 仅 `PARTITION 0` | 单分区 |
| 最早可读位点 beginning | `0` | |
| 末端位点 end（endOffset） | `27,830,786` | 即历史消息总量约 2783 万条 |
| broker | `10.19.16.111:9092` | 开发 Kafka |
| 任务配置 `LARGE_SCREEN_KAFKA_STATS` | **缺失**（0 行） | 阶段一恢复时按基线删除；需 40 补建 |
| 五张结果表（本任务） | 均 0 行 | CUMULATIVE/DAILY/HOURLY/DIM_CUMULATIVE/DIM_DAILY |
| 位点表 `CDC_STATS_KAFKA_OFFSET`（本任务） | 0 行 | 首次启用，无历史进度 |
| `CDC_SERVER_CONFIG` 行 001 | `cdc.sync.server.logs.v1` | 已是真实基线，**阶段二不改** |
| `CDC_SERVER` | 1 行（Server001） | 真实基线，**阶段二不改** |

结论：阶段二**不需要**改动 `CDC_SERVER_CONFIG` 与 `CDC_SERVER`（两者已是真实基线），写库范围仅为「任务配置 1 行」+ 可选的「位点 1 行」，其余为产品消费时的自写。

> 说明：`beginning=0 / end=27,830,786` 为本次点时刻值。执行前必须用 `/tmp/r3-kafka/kt.sh describe cdc.sync.server.logs.v1` 重新取当前 `beginning/end`，并以新值作为 §4/§5 的输入。

---

## 2. 消费机制（据源码核对，决定追赶方式）

- 启动入口：`KafkaStatsConsumerStartup` 在 `ApplicationReadyEvent` 后启动**单个守护线程**，进入 `KafkaStatsConsumerEngine.runLoop()` 持续 `processOnce()` 循环（`backend/src/main/java/.../consumer/KafkaStatsConsumerStartup.java`、`KafkaStatsConsumerEngine.java`）。
- **不是定时调度**：任务配置中仅有 `ENABLED`、`BATCH_SIZE` 被读取使用（`KafkaStatsConfigLoader`/`KafkaStatsTaskConfig`）；`STARTUP_DELAY_MINUTES / SCHEDULE_INTERVAL_MINUTES / MAX_BATCHES_PER_RUN / MAX_RUN_DURATION_SECONDS` **当前实现未使用**。
- 每轮：以库内 `NEXT_OFFSET` 为唯一起点，`poll` 最多 `BATCH_SIZE`(1000) 条 → 一批一个事务（`UPDATE ... WHERE NEXT_OFFSET=old` 必须影响 1 行 + 五表 `merge`）→ 立即循环下一批；只有在追平（`currentOffset==end`）时按 `pollTimeoutMs`(1000ms) 等待新消息。
- 初始化：无位点行时 `initializeOffset(..., beginning)`，即从**最早位置**开始。
- 容错：提交失败/结果未知 → `enterRecovery`，重读库内位点后按库内位置继续。

> 直接影响：若采用「方案 A（不播种）」，产品将从 `0` 开始**连续回补全部约 2783 万条**（约 2.78 万次批量事务），开发库写入量与耗时都很大，且大屏会展示该 Topic 全历史。故给出 §4 三方案由负责人选择。

---

## 3. 写操作清单（`§12.2` 逐项审批）

| 编号 | 脚本/动作 | 目标对象 | 目的 | 预计影响 | 风险 | 回滚 |
| --- | --- | --- | --- | --- | --- | --- |
| **W1** | `40-phase2-insert-task-config.sql` | `CDC_STATS_TASK_CONFIG` | 补建 `LARGE_SCREEN_KAFKA_STATS`（ENABLED=1, BATCH_SIZE=1000） | +1 行（带 v_cnt<>0 守卫） | 极低；守卫拒绝重复 | `43-phase2-restore.sql` |
| **W2**（方案 A 下**不执行**；仅 B/C 用） | `41-phase2-seed-offset.sql <NEXT_OFFSET> <beginning> <end>` | `CDC_STATS_KAFKA_OFFSET` | 调控真实 Topic 分区 0 首次消费起点 | +1 行；守卫：任务配置唯一且启用、五表与位点均 0 行、`beginning ≤ NEXT_OFFSET ≤ end` | 低；守卫拒绝在既有数据上播种 | `43-phase2-restore.sql` |
| **W3**（运行时，非手工 SQL） | 启动 5201 消费实例 | 五表 + `CDC_STATS_KAFKA_OFFSET` | 真实消费自身提交批次 | 视方案：方案 A≈2783 万条、方案 B 仅新增、方案 C≈N 条 + 新增 | 中：开发库写入量随方案 | 停实例 + `43-phase2-restore.sql` |
| **R** | `43-phase2-restore.sql` | 同上 | 删除任务配置、五表本任务行、真实 Topic 分区 0 位点 | 回到基线 | 守卫：六表无他任务行、位点仅真实 Topic 分区 0 | —— |
| **只读** | `42-phase2-observe.sql` | —— | 观测进度与非零数据 | 无 | 无 | —— |

**W1 关键 SQL（脱敏，占位符由本地环境注入；无凭据明文）**

```sql
-- 守卫：已存在行即拒绝（-20020）
SELECT COUNT(*) INTO v_cnt FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
INSERT INTO CDC_STATS_TASK_CONFIG (
  TASK_CODE, TASK_NAME, ENABLED,
  STARTUP_DELAY_MINUTES, SCHEDULE_INTERVAL_MINUTES, SAFETY_DELAY_MINUTES,
  BATCH_SIZE, MAX_BATCHES_PER_RUN, MAX_RUN_DURATION_SECONDS,
  CREATE_TIME, UPDATE_TIME, UPDATED_BY)
VALUES ('LARGE_SCREEN_KAFKA_STATS','CDC大屏Kafka统计任务',1,
        0,60,1, 1000,10,180, SYSDATE,SYSDATE,'ACCEPTANCE-R3-P2');
-- INSERT 后校验 SQL%ROWCOUNT=1 再 COMMIT，否则 ROLLBACK
```

**W2 关键 SQL（脱敏；仅当选择方案 B/C 时执行）**

```sql
-- 守卫：任务配置唯一且 ENABLED=1；001 配置=cdc.sync.server.logs.v1；
--       本任务五表+位点表均 0 行；beginning ≤ NEXT_OFFSET ≤ end
INSERT INTO CDC_STATS_KAFKA_OFFSET (
  TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, CREATE_TIME, UPDATE_TIME)
VALUES ('LARGE_SCREEN_KAFKA_STATS','cdc.sync.server.logs.v1',0,
        :NEXT_OFFSET, SYSDATE, SYSDATE);
-- INSERT 后校验 SQL%ROWCOUNT=1 再 COMMIT，否则 ROLLBACK
```

> 完整可执行、带全部前置校验与提交前核对语句见同目录 `40/41/43` 脚本；`42` 为只读观测。

---

## 4. 首次从哪里开始消费（负责人拍板）

**负责人已选定方案 A**：**不执行 W2**（不播种），产品 `open()` 在无位点时以 `beginning=0` 初始化、从最早可读位点**全量回补约 27,830,786 条**，随后转入实时尾巴。下表保留以供追溯。方案只影响「是否执行 W2」与 `NEXT_OFFSET` 取值；W1 三方案都执行。

| 方案 | 是否播 W2 | 取 值 | 首消费起点 | 回补量 | 优点 | 代价/注意 | 建议 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **A 最早全量** | 否 | —— | `beginning=0` | ≈27,830,786 条（全部历史） | 大屏=Topic 全历史 | 写入量/耗时最大；大屏语义变为「全量」 | 不推荐 |
| **B 仅增量** | 是 | `NEXT_OFFSET=end` | 当前末端，仅新消息 | 0（启动后新增） | 写入最轻、无历史 | 非零数据依赖启动后是否有新日志；验收时点不确定 | 备选 |
| **C 有界回补（推荐）** | 是 | `NEXT_OFFSET=end-N` | 末端前 N 条起 | ≈N 条（有界） | 秒~分钟级产生**确定性非零**真实数据，随后转实时尾巴 | 当日/当小时是否有行取决于这 N 条的时间戳 | **推荐** |

- 推荐 **方案 C**，`N` 建议 `5,000 ~ 100,000`（默认建议 `50,000`，约 50 批）；`N` 越大覆盖面越广、写入越多。
- `NEXT_OFFSET` 取值须用**执行前最新** `describe` 的 `end` 计算：`end - N`（方案 C）或 `end`（方案 B）。
- 若数据单位语义要求「只反映实时、不含历史」，选 B；若要求「确定性非零、可控」，选 C。

---

## 5. 单实例启停方式（仅一个消费实例）

**结论：只启动一个消费实例（5201），保留现有 8080 只读后端 + 5173 前端作为展示/取证栈。** 原因：大屏读侧 `LargeScreenServiceImpl` 统一按 `TASK_CODE='LARGE_SCREEN_KAFKA_STATS'` 从**共享开发库**读取（`backend/.../service/impl/LargeScreenServiceImpl.java:54,89-104`），消费实例把数据写入同一开发库后，现有 8080/5173 无需重启即可读到非零真实数据；8080 进程（pid 7415）启动时 `bootstrap-servers` 为空、**不消费**，不会与 5201 争用位点。

**前置确认（启动前）**
1. 阶段一的 5200/5201 已全部停止、无监听（`ss -ltnp | grep -E ':5200|:5201'` 为空）。
2. 现有只读后端 7415（`0.0.0.0:8080`）随时可用；前端 3904（`0.0.0.0:5173`）运行中。
3. 已执行 W1（必要时 W2），`42` 复核任务配置存在、位点符合所选方案。

**启动（单一消费实例，仅监听本机）**

```bash
cd /agent/cdc-config-platform
CDC_KAFKA_BOOTSTRAP_SERVERS=10.19.16.111:9092 \
  java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar \
  --server.address=127.0.0.1 --server.port=5201 \
  > /tmp/ls-r3-p2.log 2>&1 &
```

**启动成功标志**（日志逐字）

```
大屏 Kafka 消费已启动：task=LARGE_SCREEN_KAFKA_STATS topic=cdc.sync.server.logs.v1 partition=0 batchSize=1000
```

（若出现 `大屏 Kafka 消费未启动，原因：...` 或未配置 bootstrap 的 WARN，则未进入消费，须先排障。）

**PID 与停止**

```bash
pgrep -af 'java -jar backend/target/cdc-config-platform-backend'   # 取 5201 实例 PID
kill <5201_PID>                                                     # 停止；确认无 :5201 监听
```

> 5201 仅绑定 `127.0.0.1`，不对外暴露；对外展示仍走已运行的 `8080` 与 `5173`。如负责人另有 8080 替换偏好，可改为停 7415 后在 8080 启动消费实例，二者择一，**始终保持只有一个消费实例**。

---

## 6. 追赶观测与「何时可核对非零数据」

**追赶量观测**（并行两个来源，`lag = end - NEXT_OFFSET`）

```bash
# Kafka 末端位点（只读）
/tmp/r3-kafka/kt.sh describe cdc.sync.server.logs.v1
# 库内进度与五表合计（只读，可反复执行）
source /agent/cdc-config-platform/agent-env.sh
sqlplus -S 'CDC/CDC@//192.168.174.65:1521/prod.enmotech.com' \
  @docs/features/large-screen/reports/LARGE-SCREEN-ACCEPTANCE-001/R3-APPROVAL/42-phase2-observe.sql
```

- 追平判定：`NEXT_OFFSET = end`（`lag≈0`），此后实例进入 `WAITING_END`，等待新消息（日志不再频繁出现 `Kafka batch merged`）。
- 方案 C 回补 N 条期间，可连续执行 `42` 观察 `NEXT_OFFSET` 向 `end` 推进、五表计数与 S/E/N 增长。

**何时可通过真实 API 与页面核对非零**

- 触发时点：**首批提交成功后**（`CUMULATIVE` 的 `TOTAL_COUNT>0`；方案 C 通常启动后数秒内）。可用 `42` 的 `CUMULATIVE N>0` 判定库内已非零。
- 真实 API（只读，走现有 8080；本机用 `--noproxy '*'` 规避代理）：

```bash
curl --noproxy '*' -s http://127.0.0.1:8080/api/large-screen/dashboard
```

  预期：`code=200` 且 `dataStatus` 由 `EMPTY` 变为 `PARTIAL`，累计/成功/错误与排行非零（脱敏后留证）。

- 页面（现有前端 → 8080 → 共享库；页面 60 秒自动刷新）：

  入口 `http://192.168.174.70:5173/large-screen`。首批提交后最多等待一个 60 秒刷新周期，即应显示非零累计与排行。

- 口径注意：`CUMULATIVE` 非零在首批后即可保证；`DAILY`（今日/各日）与 `HOURLY` 是否有行、落在哪个日期/小时，取决于回补消息的时间戳——方案 C 回补的是末端 N 条（最新消息），一般落在近期日期；若为验证「今日/当前小时」非零，请以 `42` 的 DAILY/HOURLY 实际日期行为准记录，**不得以推断代替实测**。

**外部可达性**：5173/8080 已监听 `0.0.0.0`，负责人可经 `192.168.174.70` 访问；若受防火墙阻断，如实报告阻断点，不擅自改网络/防火墙。

---

## 7. 「五项均 PASS 后方可启用」门槛冲突（负责人已决策：D1）

> **负责人决策（本回合）**：选择 **D1（豁免并推进）**——A03「提交失败/结果未知」子项**继续保持 `BLOCKED`**，以其自动化用例 + A12 真实 CAS 覆盖作为可接受残余，允许进入阶段二；该残余在 §3A 与门槛说明中如实登记，不改为 PASS。

以下 D1/D2/D3 保留供追溯：

`R3-APPROVAL/README.md` §9 规定阶段二的前置是「阶段一**五项均 PASS** 且现场恢复后」。阶段一实际结论（已记入 `REPORT.md`）为：

| 用例 | 阶段一结论 |
| --- | --- |
| A01 | PASS（含起点/异常配置四变体） |
| A02 | PASS（跨时/跨日/回退/双空） |
| A03 | **PASS，但子项「提交失败/结果未知」= `BLOCKED`**（单实例无法确定性注入） |
| A04 | PASS（整批坏消息；页头时间未单独取证，以库证据佐证） |
| A12 | PASS（含真实同起点 CAS 冲突，走 `enterRecovery`） |

即：**严格意义上「五项均 PASS」未完全满足**——A03 的「提交失败/结果未知」子项仍为 `BLOCKED`，其证据为自动化用例 + A12 真实竞争：

- 单测：`KafkaStatsConsumerEngineTest.commitFailureReReadsProgressAndRetriesSameBatch`、`.unknownCommitResultDoesNotDoubleCount`；`KafkaStatsBatchServiceTest.zeroAffectedRowsThrowsConflictAndSkipsWrites`、`.moreThanOneAffectedRowThrowsConflict`；
- 实测：A12 两实例同起点竞争触发 `KafkaOffsetConflictException` → `enterRecovery`（与「提交失败/结果未知」同一恢复路径）。

**因此，是否启用阶段二真实消费，取决于负责人对以下之一明确选择：**

- **D1（豁免并推进）**：接受 A03「提交失败/结果未知」以「自动化用例 + A12 真实同路径竞争」覆盖，作为可接受的残余项，允许进入阶段二；本残余在报告中如实登记。
- **D2（先补齐再推进）**：不豁免，先另行审批并执行一次**可确定性注入提交失败**的受控测试（如双实例同起点竞争或故障注入），该子项转 PASS 后再进入阶段二（阶段二相应顺延）。
- **D3（暂不进入阶段二）**：保持停用，等待 D2 条件具备。

> Agent 不会把 A03 子项「自动视为 PASS」。在负责人明确选择 D1 之前，**不启动 5201 真实消费、不执行 W2**；W1/W2/R 均需 §12.2 逐步授权。

---

## 8. 建议执行顺序（获批准后）

1. 重新 `kt.sh describe cdc.sync.server.logs.v1` 取最新 `beginning/end`（**方案 A 不设置 `NEXT_OFFSET`**，用于核对全量回补规模）。
2. `§12.2` 审批 → 执行 **W1**（`40`）；`42` 复核任务配置存在且 ENABLED=1。
3. （方案 A：**跳过 W2**，不执行 `41`；无位点行时由产品 `open()` 以 `beginning=0` 初始化并从最早位置开始。）
4. §5 启动单一 5201 实例 → 见「消费已启动」日志。
5. §6 观测 `NEXT_OFFSET`/`lag` 与五表非零；`8080` API 与 `5173` 页面核对非零真实数据并脱敏留证。
6. 按需要停止 5201；执行 **R**（`43`）恢复基线；`43` 尾部核对全部回归 0 行、001 配置仍为真实 Topic、`CDC_SERVER` 唯一。

**回滚**：任一阶段异常，停 5201 后执行 `43-phase2-restore.sql`，即删除任务配置、五表本任务行与真实 Topic 分区 0 位点，回到基线（不改动配置/中心端）。

---

## 9. 待负责人明确批准的项（D1 + 方案 A 已定）

已定：**D1**（A03 子项保持 `BLOCKED`，豁免推进）、**方案 A**（最早可读位点全量开始，不执行 `41`）、取证入口沿用现有 8080 API 与 5173 `/large-screen`（5201 仅本机消费）。

仍需负责人在本回合**明确批准后**，Agent 才执行：

1. **W1**：执行 `40-phase2-insert-task-config.sql`（写 `CDC_STATS_TASK_CONFIG` 1 行）。
2. **启动真实消费**：按 §5 启动单一 5201 实例消费 `cdc.sync.server.logs.v1`（将产生全量回补）。
