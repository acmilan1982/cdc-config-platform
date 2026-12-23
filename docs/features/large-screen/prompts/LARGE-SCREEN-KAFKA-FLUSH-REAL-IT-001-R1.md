# LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R1

步骤 6 · 仅离线修正首轮真实 IT 暴露的测试驱动超时问题

## 接手与范围

在 /agent/cdc-config-platform 的 develop 核对工作区、分支和实时远端，记录同步前后 HEAD。启动指令指定的登记提交须为 origin/develop 实时头，唯一父提交为 `0fbb85161700f9005dd37cd9b6f6e3070260026e`，仅变更本提示词与大屏 README.md。允许从该父提交安全快进至登记提交，已一致则跳过。分叉、远端漂移或覆盖风险即停。保护 .claude/settings.local.json，不读取、修改或暂存。

阅读 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[大屏进度](../README.md)及[首轮提示词](LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001.md)。首轮提示词仅用于追溯，禁止执行其命令。2026-12-23 负责人仅授权修改以下三个现有文件并离线验证。

- backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/A03FlushDriver.java
- backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/A03FlushDriverTest.java
- docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001/EVIDENCE.md（仅追加本次记录）

首轮真实 IT 已停止。根据回传，T01 发送 5 条（offset 0～4），读取首条后 P=0、Q=1，尚无统计提交。Oracle 仅预置 T01 位点 0，五张汇总表均为空，T02～T08 跳过。保留现场、原始证据及 K1 凭证。已发 5 条与原预算的差额不构成后续授权。

## 最小修正与验证

1. 检查 accumulateTo 与 commitToTarget 两个循环。真实端口的 wallNanos() 来自 System.nanoTime()，离线 FakeWallClock 也返回纳秒。先用现有离线替身复现 184 ms 被误判超过 10000 ms，记录两条路径修正前结果。禁止改生产计时、放宽上限或引入新框架。
2. 在各方法参数检查后、循环外用 TimeUnit.MILLISECONDS.toNanos(maxElapsedMillis) 得到纳秒阈值，用 elapsedNanos > timeoutNanos 比较。保留严格大于、原有检查时点、轮次限制与失败优先级。计算差值和传给 boundFailure 的实参均保持纳秒，只有输出 elapsedMs 时转成毫秒，禁止重复换算。不要将实际耗时先截断为整毫秒再比较。业务提交时钟与测试执行耗时仍独立。
3. 对两个方法都用确定性时间推进覆盖 10000 ms 上限下的 184、9999、10000、10001 ms。首轮模拟空 poll，确保进入下一轮检查。前三种须继续并完成目标，最后一种须在下一次 poll 前因超时停止，无额外写入或提交。保留原有持续空轮、轮次上限和计时重置断言，避免真实长时间睡眠。另静态核对真实 IT 端口的时间单位，不启用真实 IT。
4. 修复原 2000 ms 耗时、1500 ms 上限用例。elapsedMs 应精确等于 2000，不能使用 contains("elapsedMs=2") 之类前缀匹配。校验完整字段值，可按当前末字段使用 endsWith(", elapsedMs=2000")。同样核对其他耗时断言及失败原因，避免把达到轮次上限当作超时。
5. JDK 8 下在 backend 使用 Maven 离线编译并仅运行定向单测。记录修正前复现、最终各命令退出码及实跑、失败、错误和跳过数量。

```bash
mvn -o -DskipTests test-compile
mvn -o -Dtest=A03FlushDriverTest test
```

## 停止点

禁止连接 Oracle、Kafka、ZooKeeper 或业务服务，禁止任何真实 IT、a03it.enabled、SQL、夹具重置、消息收发、资源创建或清理、服务启停、clean、package、全量测试及仓库外现场变更。禁止修改其他文件、暂存、Commit、Push。

在 EVIDENCE.md 区分首轮真实失败回传与本次离线实测。记录两方法边界矩阵及诊断结果，不复制敏感数据。A03 历史子项仍 BLOCKED，A48～A70 正式执行仍 NOT_RUN。执行 git diff --check，核实文件范围及敏感信息，按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步前后 SHA、三文件变更摘要、测试结果和未验证项。保留工作区，等 GPT 复审及单独发布授权。
