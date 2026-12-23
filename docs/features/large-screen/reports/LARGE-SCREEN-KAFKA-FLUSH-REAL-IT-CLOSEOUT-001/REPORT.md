# LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-CLOSEOUT-001 综合报告

状态：只读核查完成。本任务仅新增本报告与 [EVIDENCE.md](EVIDENCE.md)，未执行正式验收、未重新运行任何历史任务、未变更正式状态。A03 历史子项仍为 `BLOCKED`，A48～A70 正式执行仍为 `NOT_RUN`；隔离资源未清理，历史写入授权不延续。

## 1. 授权范围与 Git 现场

- 负责人于 2026-12-23 批准整理真实事务恢复测试证据，并对 A03、A48～A70 提出复用与补测建议。本任务只读核查既有材料并编写两份脱敏文档。
- 分支：`develop`。恢复后工作区 HEAD 为 `8a4d7f5789a82afe5bfdebce2f663cfd6c7fd2d4`，唯一父提交为 `bd998bb01c84763fbdce45240af5c384a9eee58f`，与 `origin/develop` 一致；未执行快进或任何会改变引用、工作区、暂存区的 Git 命令。
- 工作区仅保留任务开始前已存在的 `.claude/settings.local.json` 修改；未读取、复制、修改或暂存该文件。除此之外无其他改动。
- 未编译、未构建、未运行测试、未执行 SQL、未连接数据库、Kafka 或 ZooKeeper、未调用业务接口、未收发消息、未变更资源、未启停服务、未暂存、未提交、未推送。

## 2. 证据核对口径与覆盖分类

历史证据仅只读核对服务器受限目录中的脱敏摘要、逐例记录、退出码、预检与终态、快照差异文件，以及既有仓库材料和实际执行提交的测试源码。未读取凭据、完整配置、消息体、未脱敏日志或导出原件；本报告与 EVIDENCE 不包含服务器绝对路径、数据库端点、资源凭证或原始数据。

| 核对类别 | 本次结论 |
| --- | --- |
| 受限脱敏证据原件已核（只读） | R1、R2、R4 的 `EV/07-run-summary.txt` 及 R4 T02 逐例记录；R6 的 `EV/07-run-summary.txt`、`EV/01-oracle-readonly-precheck.log`、`EV/02-kafka-readonly-probe.txt`、`EV/03-first-start-marker.txt`、`EV/05-kafka-post-state.txt`、`EV/06-oracle-post-state.log` 及 T01～T08 逐例记录；R8 的 `EV/07-run-summary.txt`、`EV/03-first-start-marker.txt`、`EV/08-snapshot-diff.txt`、T08 逐例记录及 `SNAPSHOT/pre-six-tables.tsv`、`SNAPSHOT/post-six-tables.tsv`。 |
| 仅有回传 | R4 内部异常原因链、根因及实际命中次数；R6 T08B-e2 实际写入尝试次数；R1/R2/R4 未查阅的逐例细节；开发库迁移与开发联调观察值；展示实现接受记录中的负责人目测结果。 |
| 源码静态推断 | R4 顶层异常类型断言与 MyBatis 包装关系；R6 旧回调根因与 R7 修正位置；R8 与 R6 测试源码版本差异；T01～T07 复用依据；既有离线单测的覆盖语义。 |
| 无法核实 | 原校验清单（经检查各轮受限目录均未发现校验清单文件，故只能确认文件存在与内容自洽，无法给出校验和匹配结论）；R4 内部异常链与实际命中次数；R6 T08B-e2 写入尝试次数；强杀场景行为（历史测试均为正常关闭，未做强杀验证）；未读取的原始日志、凭据、完整配置与导出原件。 |

轮次区分依据任务号、执行提交、`EV/03-first-start-marker.txt` 启动标记与执行时间；R6 与 R8 均各自独立成轮。R6 摘要中历史累计字段写作 `R1 5 + R2 5 + R4 8`，其“R1”指首轮真实 IT（`0fbb851`，5 条），不是修正任务 R1；与首轮 5 条 + R2 5 条 + R4 8 条合计 18 条一致，属命名差异，不影响计数；修正任务 R1、R3、R5、R7 未发送 Kafka 消息。

## 3. 失败轮次与修正链

| 轮次/任务 | 提交 | 结果 | 关键观测 | 证据定位 |
| --- | --- | --- | --- | --- |
| 首轮真实 IT | `0fbb851` | `FAILED` | T01 首轮约 184 ms 被误判超过 10000 ms；发送 5 条；8 例中 1 失败、7 跳过 | `EV/07-run-summary.txt` |
| 修正 R1 | `306f37d` | 修正通过（离线） | 统一两处超时比较时间单位，补充边界和诊断回归；20 项离线单测通过 | TEST-ADAPT EVIDENCE §9 |
| 真实 IT R2 | `75c00d7` | `FAILED` | T01 新发 5 条，提交到位点 10、汇总 13 行；跨时段 SID 断言失败；尾批空闲未执行，T02～T08 跳过 | `EV/07-run-summary.txt` |
| 修正 R3 | `bcf29d9` | 修正通过（离线） | 移除跨时段 SID 不等断言，保留同事务 SID 相等与非空及独立快照；36 项离线测试通过 | TEST-ADAPT EVIDENCE §10 |
| 真实 IT R4 | `2ecf750` | `FAILED` | T01 通过（位点 15、13 行）；T02 顶层异常类型断言失败；T03～T08 跳过；累计 18 条 | `EV/07-run-summary.txt`、T02 逐例 |
| 修正 R5 | `b42b6bf` | 修正通过（离线） | 共享断言核查真实 cause 链中的注入异常；44 项离线测试通过；R4 内部异常链仍未证实 | TEST-ADAPT EVIDENCE §11 |
| 真实 IT R6 | `7b5e4bf` | `FAILED` | 8 例运行、7 通过、1 失败、0 错误、0 跳过；T01～T07 通过，T08 在 T08B-e2 触发旧回调失败；累计 49 条、9 行位点、51 行汇总 | R6 `EV/07-run-summary.txt` 及 T01～T08 逐例 |
| 修正 R7 | `f1e412e` | 修正通过（离线） | T08B 切换引擎前解除故障回调，补充离线验证；40 项离线测试通过 | TEST-ADAPT EVIDENCE §12 |
| 真实 IT R8 | `bd998bb` | `SUCCESS` | 仅执行 T08 单方法一次，1 例通过；新增 6 条，累计 55 条，T08A/T08B 位点 9/12，9 行位点、58 行汇总 | R8 `EV/07-run-summary.txt`、T08 逐例、快照差异 |

### 3.1 首轮：超时单位误判

- 场景：T01 发送 5 条，offset 0～4；实际观测到首轮 `T01-deferred-0` 在约 184 ms 时被判定超过 `timeout=10000ms`，断言失败位于 `A03TransactionRecoveryIT.java:223`。8 例运行、1 失败、7 跳过；Oracle T01 位点为 0、无汇总行。
- 原因：`A03FlushDriver.accumulateTo/commitToTarget` 将 `wallNanos()` 纳秒值与 `maxElapsedMillis` 毫秒值直接比较，单位不一致。属于测试驱动缺陷，不是已证明的业务计时行为；失败时仅能确认 T01 已消费消息且未形成提交，不能据此判定业务提前或延迟提交。
- 修正 R1（`306f37d`）：两处比较统一为 `TimeUnit` 转换，改为严格大于，并补充边界与诊断离线回归；20 项离线单测通过。首轮现场保留，未重跑该轮。

### 3.2 R2：跨时段 SID 断言

- 场景：保留首轮 5 条，T01 新发 5 条（offset 5～9）。T01 到期提交成功，位点 10、汇总 13 行；随后空闲尾批检查前，测试断言“独立快照必须使用新连接”导致 `expected: not equal but was: <27>`，失败位于 `A03TransactionRecoveryIT.java:328`。尾批空闲检查未执行，T02～T08 跳过。
- 原因：测试缺陷把 `SID` 跨时间不相等当作新连接证明；Oracle 会话 SID 会复用，跨时段 SID 相等是正常数据库行为。属于测试断言缺陷，不是业务写入失败；R2 已观测 T01 提交与汇总可见，但不能据此替代尾批空闲与其他场景。
- 修正 R3（`bcf29d9`）：移除跨时段 SID 不等断言，保留同事务连接 SID 相等、非空、读只读快照与独立连接身份校验；36 项离线测试通过。R2 现场保留。

### 3.3 R4：异常包装类型断言

- 场景：从 R2 现场继续，T01 发送新 5 条（offset 10～14）并通过，位点 15、汇总 13 行；T02 发送 3 条（offset 0～2），故障注入写前缀 1/8，回滚后位点 0、汇总 0 行；顶层断言期望 `InjectedFaultException` 但实际为 `MyBatisSystemException`，失败位于 `A03TransactionRecoveryIT.java:370 / A03FlushDriver.java:696`。T03～T08 跳过；8 例运行、1 失败、6 跳过，实际执行 2 例；累计 18 条。
- 原因与限制：静态对照源码可解释为 MyBatis 将注入异常包装为 `MyBatisSystemException`，原断言只比较顶层类型；但 R4 内部异常原因链、根因与实际注入命中次数在脱敏证据中未输出，不能确认内部链。仅能确认顶层异常类型断言失败，且 T02 回滚后位点 0、汇总 0 行。
- 修正 R5（`b42b6bf`）：新增共享断言 `A03FlushDriver.assertInjectedFaultCommitRecord`，检查真实 cause 链中存在且仅存在一次注入异常类型、链完整，并排除 `AssertionError`、`opentest4j`、`Error` 与验证自身失败；44 项离线测试通过。R4 内部原因链仍未证实，R4 现场保留。

### 3.4 R6：T08B-e2 旧故障回调

- 场景：从历史 18 条及 T01、T02 现场出发，T01～T07 全部通过，T08 失败。失败位于 T08B 子场景：T08B-e1 回滚后关闭，新引擎 T08B-e2 重新读取 offset 3～5 并进入到期提交阶段，首次写入时触发旧 `FaultCallback`，抛出 `AssertionError: T08B: fault callback invoked after trigger`；surefire 顶帧 `A03TransactionRecoveryIT.java:1226`，抛出点 `FaultCallback.onWrite` 位于 `A03TransactionRecoveryIT.java:2249`。cause 链为空。
- 原因：R7 修正前，T08B-e1 回滚后未清除回调和 `triggered` 标记；T08B-e2 使用新引擎提交时旧回调仍被调用并拒绝第二次触发。T08B-e2 内部实际写入尝试次数在脱敏证据中未输出（仅有 pending stage 计划写入 8 次与失败记录），确定为未证实；Oracle T08B 最终 `NEXT_OFFSET=3`、汇总 0 行，Kafka 末端 6，证实该次提交未持久化。属于测试夹具回调生命周期缺陷；已证明的业务行为包括 T01～T07 通过、T08A 通过、T08B-e1 同事务全部写入后回滚无部分增量。
- 修正 R7（`f1e412e`）：在 `A03TransactionRecoveryIT.java:1210`（T08B-e1 关闭及两次快照核对之后、创建新引擎之前）增加 `faultInterceptor.setCallback(null);`，并补充拦截器测试 `staleCallbackTriggersAgainOnNextWriteUntilExplicitlyCleared`；40 项离线测试通过。R6 现场保留，未重跑 T01～T07。

## 4. T01～T08 实际结果与版本差异

### 4.1 执行轮次与版本差异

- R6（`7b5e4bf`）执行一次完整类，8 例中 T01～T07 通过、T08 失败（T08A 通过，T08B-e1 回滚成功，T08B-e2 旧回调失败）。
- R8（`bd998bb`）只执行一次单方法 `t08SerialT08ARollbackRetryRestartThenT08BNewEngineResume`，1 例通过；T08A 与 T08B 为该方法的两个串行子场景，不是同一轮 8 例全部通过。
- 源码差异：R6 `7b5e4bf` 到 R8 `bd998bb`（含 R7 `f1e412e` 修正）在测试代码中仅新增 `A03TransactionRecoveryIT.java:1210` 的 `faultInterceptor.setCallback(null);`，位置在 T08B-e1 关闭与两次快照核对之后、新引擎 B2 创建之前；T01～T07 以及 T08 的输入、断言与执行路径未变。差异只影响 T08B-e2 的回调生命周期。R8 前后对 T01～T07 六表逐键逐值比对差异为 0，支持直接复用 R6 的 T01～T07 结果，但仍是分轮结果，不是同一轮结果。

### 4.2 场景结果

下表数值均来自受限脱敏证据；T08A 以 R8 结果为主，R6 同子场景在 `7b5e4bf` 下使用 offset 0～2 且同样通过。五表汇总行数按 `CUMULATIVE/DAILY/HOURLY/DIM_CUMULATIVE/DIM_DAILY` 顺序记录。

| 场景 | 输入与基线 | 故障点/阶段 | 事务内外快照与 P/Q | 回滚与恢复读 | 重放与防重复 | 最终位点与五表 |
| --- | --- | --- | --- | --- | --- | --- |
| T01（R6） | offset 15～19（5 条，有效 4、无效 1）；基线 15 | 无故障；两次延迟累计后到期批 | 累计阶段 P=15，Q 依次 17、19，库内不动；到期提交范围 `[15,20)`，写 14 次，txSid=147，提交后独立快照 rows=13 | 无回滚；无恢复读 | 到期一次提交；随后空闲尾批 P=20 不再写入或提交，sleeps=`[1000]` | 位点 20，rows=13（1/1/3/4/4） |
| T02（R6） | offset 3～5（3 条，有效 2、无效 1）；基线 3 | CAS 成功后、首条统计 MERGE 前注入 | 故障写前缀 1/8，txSid=147，P=3、Q=6；事务内未单独记录额外快照行数 | 回滚后 `NEXT_OFFSET=3`、rows=0；recoveryReadFailure=false，sleeps=`[]` | 故障后本场景无重放提交 | 位点 3，rows=0 |
| T03（R6） | offset 0～2（3 条，有效 2、无效 1）；基线 0 | 累计 MERGE 执行后、其余表前注入 | 写前缀 2/8，txSid=147；累计 MERGE 已在事务内执行 | 回滚后位点 0、rows=0；recoveryReadFailure=false | 无重放提交 | 位点 0，rows=0 |
| T04（R6） | offset 0～2（3 条，有效 2、无效 1）；基线 0 | 五表全部写入后、实际提交前注入 | 事务内快照 sid=147、`tentativeNextOffset=3`、rows=7、txActive=true；写前缀 8/8 | 回滚后位点 0、rows=0；recoveryReadFailure=false | 无重放提交 | 位点 0，rows=0 |
| T05（R6） | 初始 offset 0～2（3 条，有效 2、无效 1）加追加 offset 3（1 条）；基线 0 | 到期提交成功后、代理返回前钩子抛异常一次 | 到期提交范围 `[0,3)`、写 8 次、newOffset=3、txSid=147、hookException=true；提交后独立快照 `planNew=3`、snapshotSid=19，看到位点 3 与 7 行全部增量 | 不涉及回滚；提交后钩子异常不撤销已提交事务 | 追加记录 `[3,4)` 提交一次、写 8 次、newOffset=4、rows=12，钩子未再次触发 | 位点 4，rows=12 |
| T06（R6） | 初始 offset 0～2（3 条）加追加 offset 3（1 条）；基线 0 | 正常关闭旧引擎后新引擎续读；无故障注入 | 引擎 e1 到期提交 `[0,3)`、写 8 次、newOffset=3、rows=7、sleeps=`[1000]`；空闲尾批 P=3 无重复；关闭后 e2 从 3 续读 | 正常关闭非强杀，无未提交回滚 | e2 追加提交 `[3,4)`、写 8 次、rows=12；无重复 | 位点 4，rows=12 |
| T07（R6） | offset 0～2（3 条，有效 2、无效 1）；基线 0 | 累计 MERGE 后注入；恢复读阶段注入有限失败两次 | 故障写前缀 2/8、txSid=147、P=0；故障记录 `recoveryReadFailure=true sleeps=[50]`；恢复同步 `P=0 Q=0` | 回滚后位点 0、rows=0；恢复读期间退避不 poll 不写入（由共享断言通过） | 重放 r1 `[0,1)` 写 8 次 rows=7 sleeps=`[50]`，r2 `[1,2)` 写 8 次 rows=7，r3 `[2,3)` 写 1 次 rows=7；最终 sleeps=`[50,50,50]`，无重复 | 位点 3，rows=7 |
| T08A（R8；R6 同子场景通过） | offset 6～8（3 条，有效 2、无效 1）；基线 6 | 累计 MERGE 后注入（T03 型） | 故障写前缀 2/8、txSid=147；恢复同步 `P=6 Q=6` | 回滚后位点 6、rows=0；recoveryReadFailure=false | 重试 r1 `[6,7)` 写 8 次 newOffset=7 rows=7 sleeps=`[50]`，r2 `[7,8)` 写 8 次 rows=7，r3 `[8,9)` 写 1 次 rows=7；随后 e2 重启 WAITING_END offset=9，无 poll/写入/提交 | 位点 9，rows=7；`pA=6 qA=9` |
| T08B（R8；R6 同子场景 e1 回滚成功、e2 旧回调失败） | offset 9～11（3 条，有效 2、无效 1）；基线 9 | T04 型：五表全部写入后、提交前注入 | 事务内快照 sid=147、`tentativeNextOffset=12`、rows=7、txActive=true；故障写前缀 8/8、txSid=147 | 回滚后位点 9、rows=0；失败 poll offsets=`[9,10,11]`；T08A 行保持 7；e1 正常关闭且回调已清除 | e2 重新读取 `[9,12)`、计划写 8 次，到期提交一次、`poll=NONE`、newOffset=12、rows=7、sleeps=`[1000]`、hookException=false；尾批空闲 P=12 无写入/提交；e3 重启 WAITING_END offset=12 无 poll/写入/提交 | 位点 12，rows=7；`pB=9 qB=12`；T08A/B 各 7 行 |

说明：R6 T08B-e2 失败时脱敏记录显示 pending stage 计划写入 8 次、旧回调断言失败、最终 Oracle T08B 位点 3、汇总 0 行；实际写入尝试次数未证实，不得推断为 8 次已写入。R8 T08B-e2 的提交证据显示一次成功提交、rows=7，与 R6 的失败状态区分。

## 5. 消息数、位点与快照核对

### 5.1 消息与提交计数

- 历史消息：首轮 5 条（T01 offset 0～4）+ R2 5 条（T01 offset 5～9）+ R4 8 条（T01 10～14、T02 0～2）= 18 条。
- R6 新增 31 条：T01 offset 15～19（5 条）；T02 3～5（3 条）；T03 0～2（3 条）；T04 0～2（3 条）；T05 0～3（4 条）；T06 0～3（4 条）；T07 0～2（3 条）；T08 0～5（6 条，T08A 0～2、T08B 3～5）。确认发送 31 条，未知 0。
- R8 新增 6 条：T08 offset 6～8（T08A 3 条）与 9～11（T08B 3 条），确认发送 6 条，未知 0。
- 累计发送：18 + 31 + 6 = 55 条。该计数是 Kafka 已发送消息数，不等于 Oracle 已提交处理位置或汇总增量行数，后者须按各任务实际提交的位点与行数核对。

### 5.2 R6 与 R8 终态

| 项目 | R6（`7b5e4bf`，失败收口） | R8（`bd998bb`，T08 补测后） |
| --- | --- | --- |
| Kafka 末端（T01～T08） | 20/6/3/3/4/4/3/6，合计 49 | 20/6/3/3/4/4/3/12，合计 55；仅 T08 从 6 到 12，其他 Topic 不变 |
| Oracle 位点行 | 9 行：T01=20、T02=3、T03=0、T04=0、T05=4、T06=4、T07=3、T08A=3、T08B=3 | 9 行：T01=20、T02=3、T03=0、T04=0、T05=4、T06=4、T07=3、T08A=9、T08B=12；全部为分区 0 |
| T08 子场景 | T08A 最终位点 3、rows=7；T08B 回滚后位点 3、rows=0（未完成 e2 提交） | T08A 范围 `[6,9)`、回滚基线 6、最终 9、rows=7；T08B 范围 `[9,12)`、回滚基线 9、最终 12、rows=7；`T08A/B` 各 7 行 |
| 五表汇总行 | 51 行；按表 CUMULATIVE=5、DAILY=5、HOURLY=9、DIM_CUMULATIVE=16、DIM_DAILY=16；按任务 T01=13、T05=12、T06=12、T07=7、T08A=7、T08B=0，T02～T04=0 | 58 行；按表 CUMULATIVE=6、DAILY=6、HOURLY=10、DIM_CUMULATIVE=18、DIM_DAILY=18；按任务 T01=13、T05=12、T06=12、T07=7、T08A=7、T08B=7，T02～T04=0 |
| Snapshot 行数 | R6 运行摘要记录终态 9 行位点、51 行汇总 | `SNAPSHOT/pre-six-tables.tsv` 60 行、`post-six-tables.tsv` 67 行（行含表头外的数据行） |

Kafka 末端是 Topic 的末端写位置（下一可写 offset），Oracle `CDC_STATS_KAFKA_OFFSET.NEXT_OFFSET` 是该任务已提交成功的处理位置。两者在故障回滚或未消费区间上不同是预期行为：例如 R6 中 T02/T03/T04 的 Kafka 末端分别为 6/3/3，而 Oracle 位点为 3/0/0；T08A/T08B 共用 Topic `cdc.a03tr01.t08`，R8 末端为 12，Oracle 位点分别为 9 与 12。不能用 Kafka 末端替代 Oracle 位点，也不能用已发送消息数替代已提交统计行数。

### 5.3 快照比对与幂等

- R8 对 T01～T07 的六表快照（`SNAPSHOT/pre-six-tables.tsv` 与 `SNAPSHOT/post-six-tables.tsv`）按主键筛选比对：前后各 51 行（7 行位点 + 44 行汇总），逐键逐值差异 0；`EV/08-snapshot-diff.txt` 记录各表差异 0。此为对受限脱敏快照的原地只读比较，未连接数据库。
- R8 快照行增量对应 T08B 新增汇总 7 行：`pre-six-tables.tsv` 已含 T08A 位点 1 行与汇总 7 行、T08B 位点 1 行，共 60 行；`post-six-tables.tsv` 增加 T08B 汇总 7 行，共 67 行。
- T07 最终三次 50 ms 退避：`T07_result ... injectedReadFailures=2 sleeps=[50, 50, 50]`，与故障记录及重放路径一致；R6 终态行仍为位点 3、rows=7。
- T08B 幂等：R8 中 T08B-e2 的到期提交仅一次，其后尾批空闲 `idleTail P=12 sleeps=[1000]` 不再写入或提交；e3 再启动为 `WAITING_END offset=12`，无 poll、无写入、无提交，T08A rows=7 始终保持。
- 正常关闭与强杀的证据差别：上述 T06、T08A/e2、T08B/e1-e2-e3 均通过引擎 `close()` 正常关闭与重新创建引擎重启，属于正常停止；没有任何历史轮次执行操作系统级强杀或 SIGKILL 终止进程。正常关闭后可证明未提交区间重放、已提交区间续读和正常关闭不强制提交，但不能证明强杀场景下的同一行为；A60 强杀子条件仍缺真实证据。

## 6. 隔离资源、归属与后续处置建议

### 6.1 Oracle 隔离资源

- 账号/Schema：`LSA03TR01`（2026-12-17 20:20:37 由 O1 创建；O1 段 A/B 成功、段 C 因 `ORA-20015 unexpected object grants=1` 中止，资源保留）。
- 归属对象：`LSA03TR01` 自有的六张同构表：`CDC_STATS_KAFKA_OFFSET`、`CDC_STATS_CUMULATIVE_OVERVIEW`、`CDC_STATS_DAILY_OVERVIEW`、`CDC_STATS_HOURLY_OVERVIEW`、`CDC_STATS_DIM_CUMULATIVE`、`CDC_STATS_DIM_DAILY`；无任务配置表。O1 记录精确 6 表、7 索引、68 约束、13 对象；连接凭据保存在受限外部位置，本任务未读取。
- 当前证据状态（历史回传/脱敏终态，不是本次现场采集，也不推断重启后在线状态）：R8 结束时位点 9 行、汇总 58 行，具体值见 §5.2。
- 复用需求：若后续获准补测 A03 边界、A61 越界缓存、A50～A57 真实定时场景或 A63 页面/接口对照，仍需保留 `LSA03TR01` 及其六表与相关数据，除非另行批准精确重置或清理。

### 6.2 Kafka 隔离资源

- 八个测试 Topic：`cdc.a03tr01.t01`、`cdc.a03tr01.t02`、`cdc.a03tr01.t03`、`cdc.a03tr01.t04`、`cdc.a03tr01.t05`、`cdc.a03tr01.t06`、`cdc.a03tr01.t07`、`cdc.a03tr01.t08`；其中 `cdc.a03tr01.t08` 由 T08A 与 T08B 串行共用、offset 区间不重叠。
- 归属：K1 创建并记录归属运行 ID `K1_20261223_133130_c59a`，8 个 Topic 的归属记录文件与 Topic 元数据在受限目录保留；单分区、副本 1、无自定义配置；未创建消费组、未提交消费组位移、未开启自动创建；正式 Topic 未被操作。
- 当前状态（R6/R8 脱敏终态）：Kafka 末端合计 55 条，T08 末端 12；其他 Topic 与 R6 一致。该状态不用于推断重启后 broker 在线状态。

### 6.3 保留证据的后续处置建议

- R1、R2、R4、R6、R8 的受限证据目录及其脱敏摘要、逐例记录、预检、终态与 R8 快照应保留至负责人完成复审及后续清理决定；其中 R6/R8 是 A03、A58、A59 及 T08 证据的唯一来源，不应在复核前删除。
- 禁止将凭据文件、完整配置、消息体、未脱敏日志或导出原件复制到仓库；如需长期留档，仅保留已脱敏摘要、逐例、快照差异与校验说明。
- 经 O3/K3 清理后，如仍需审计，可在负责人批准下归档上述脱敏证据；归档不恢复资源，也不改变正式验收状态。

### 6.4 O3 与 K3 的授权、清理前复核及复用资源

- O3（Oracle 清理）：须另行获得负责人对 O3 的明确批准，不能由 O1/O2-A/O2-B 批准推定。执行前须由具备相应管理权限的账号核对数据库身份与归属：用户唯一且 OPEN、创建时间与 O1 记录一致、系统权限恰好为 `CREATE SESSION` 和 `CREATE TABLE` 且无 `ADMIN_OPTION`、无角色和列授权、仅允许 Oracle 19c 默认公开继承授权的精确行出现 0 或 1 次、仅 `USERS` 64M 配额、精确 6 表/7 索引/68 启用约束/13 对象且无更早对象、无同义词/数据库链接/触发器；任一不符即停止。段 B 必须以 `LSA03TR01` 自身连接执行精确 `DROP TABLE ... PURGE`（6 表，无 CASCADE、无通配）；段 C 再做残留硬断言、`DROP USER LSA03TR01`（无 CASCADE）及最终零残留断言。O1 仅为部分成功的历史现场，不得直接套用完整清理脚本；本任务不生成、不执行清理脚本。
- K3（Kafka 清理）：须另行获得负责人对 K3 的明确批准，且须以 O2-A 已完成（管理辅助程序已构建）为前置；K3 与 O3 互相独立、互不推定。清理前须核对归属运行 ID 与 Topic 元数据/归属记录、集群与 Topic 精确匹配，仅删除上述 8 个精确 Topic，不得触碰其他 Topic 或正式 Topic；删除通过批准的 `A03KafkaAdminIT -Da03it.adminCommand=delete` 管理命令执行，删除后做残留核验。清理前必须先确认不再需要复用这些 Topic 及其消息；本任务不推断清理后的在线状态，也不生成或执行清理命令。
- 尚需复用的资源：若规划 A03 边界/A61、A50～A57 真实定时场景、A63 页面与 Dashboard 对照，需继续保留 `LSA03TR01` 六表、8 个测试 Topic 及当前数据与归属记录；若仅补测离线/展示验收，则可先保留现场，待负责人批准 O3/K3 后再清理。任何后续操作前须重新核对现场身份、归属与是否仍在线，不能仅凭历史回传判断。

## 7. 证据限制、缺失与待确认

- 未发现校验清单文件：R1、R2、R4、R6、R8 受限证据目录中未定位到原校验清单，因此只能确认已查阅文件存在、内容与各摘要自洽（如 R6 终态 9/51、R8 终态 9/58、快照 60/67 行及 T01～T07 51/51 差异 0），不能声明校验和匹配。
- R4 内部原因链与命中次数未证实：脱敏记录仅含顶层异常类型、消息和 T02 预检/回滚状态；R5 的共享断言是修正后的离线验证，不能反推 R4 当时内部链完整。
- R6 T08B-e2 实际写入尝试次数未证实：仅有 pending stage 计划写入 8 次、旧回调 `AssertionError` 和终态位点 3/0 行；不得将其改写为“已写入 8 次”或“零次尝试”。
- 正常关闭不能替代强杀：所有真实轮次均为正常关闭/重启；A60 的强制终止子场景无真实执行证据。
- 命名差异：R6 摘要历史累计字段把首轮真实 IT 标为 `R1`，与修正任务 R1（`306f37d`）重名；消息计数 5+5+8=18 与任务轮次一致，不影响结论，但引用时应按首轮/R2/R4 澄清。
- 未核实范围：未读取凭据、完整配置、消息体、未脱敏日志、导出原件及未列举的逐例细节；本报告不将这些内容推断为已验证或失败原因。

## 8. 关联材料

- [验收基线](../../ACCEPTANCE.md)
- [需求](../../REQUIREMENTS.md)
- [事务测试证据评估](EVIDENCE.md)
- [A03 审批材料](../LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md)
- [测试适配证据清单](../LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md)
- [R6 正式提示词](../../prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R6.md)
- [R7 正式提示词](../../prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R7.md)
- [R8 正式提示词](../../prompts/LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R8.md)
- [开发迁移与运行联调报告](../LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001/REPORT.md)
- [数据库迁移离线报告](../LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/REPORT.md)
