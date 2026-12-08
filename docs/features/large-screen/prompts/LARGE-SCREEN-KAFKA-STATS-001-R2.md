# LARGE-SCREEN-KAFKA-STATS-001-R2 · 第 2 步连续位点越界修订

## 范围

复审对象为 `36b1e617ae437e680b2083b33a4860757207be2a`。在 `/agent/cdc-config-platform` 的 `develop` 上核对下发提交、功能 README 和工作区，保留既有本地改动。按 CLAUDE.md 和功能基线执行。本轮范围限于 Kafka 消费引擎、直接相关的测试及交付文档。

## 修订

- 现有 `readBatch()` 捕获 `OffsetOutOfRangeException` 后调用 `handleOutOfRange()`，后者重定位后又进入 `readBatch()`。连续异常会在同一轮递归重试，绕过外层退避。
- 把边界处理限制在重读 Oracle 已提交的 NEXT_OFFSET、核对 Kafka 起止位置、必要时用空增量 CAS 推进及重新定位。完成后结束本轮，由外层循环调度下一轮。持续越界使用现有配置的有界、可中断退避。保持每轮最多一次 poll。
- 延续 R1 的恢复约束。Oracle 位点读取失败时保持恢复状态，读到已提交位置之前暂停 poll。低于起点时只推进进度并记录跳过的位点区间，等于末端时等待，高于末端时暂停并按既有周期告警。进度保存、事务边界和坏消息处理沿用批准基线。

## 验证和交付

- 用可控 Kafka 测试复现连续多轮 `OffsetOutOfRangeException`，含重新定位后仍越界的分支，再恢复投递。断言每轮 poll 次数、退避生效、恢复后的首条消息及汇总只生效一次。覆盖保留起点连续前移时仅以空增量推进缺口。现有测试若依赖越界与恢复后读取同轮发生，更新测试时明确断言分轮行为。
- 执行 Kafka 定向测试、日志查询回归、后端构建、全量测试及差异检查，以实测记录结果。全量失败时与已知 7 项逐项对照。A01～A12 维持 NOT_RUN。真实 Kafka、共享 Oracle 写入、配置补写、DDL 和生产操作留待单独授权。
- 将报告保存到 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-STATS-001/R2-REPORT.md`，回写功能 README 任务状态，返回 `AGENT_TASK_RESULT`、报告路径和拟提交文件清单。按 CLAUDE.md 获取本轮提交及推送授权。获批推送后返回完整提交号和报告链接，停在第 2 步等待远端复审。
