# LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001 · 开发库扩展与生产人工迁移材料

## 任务范围与停止点

步骤 2 本次仅离线编制可审阅的脚本和审批材料。不得连接任何数据库、Kafka、ZooKeeper，不运行 SQL、匿名块、构建、测试或服务操作。不修改程序、现有基线、历史材料或 A03 现场。没有另行明确授权时不暂存、不 Commit、不 Push。发布材料不构成数据库执行授权。交付后停止，等待复审。

在 /agent/cdc-config-platform 的 develop 分支接续，按 CLAUDE.md、[基线导航](../../../baseline/README.md)、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) 和 [功能 README](../README.md) 恢复现场。原预检基准 `85cb726d764d58b6c1ec6f58251823cf7793a824`，以负责人下发的登记提交为本次工作版本。记录 HEAD、暂存区及工作区，保留 .claude/settings.local.json 个人修改，不读取内容、不覆盖、不暂存。同步仅按启动指令授权进行，若分叉、覆盖风险或目标不符则停止。阅读 [R40～R46](../REQUIREMENTS.md#flush-requirements)、[A48～A64](../ACCEPTANCE.md#flush-acceptance)、[技术设计](../DESIGN.md#timed-flush-design)、[数据库设计](../DATABASE.md#timed-flush-database) 和[前序核查](LARGE-SCREEN-KAFKA-FLUSH-DB-PRECHECK-001.md)。不得重跑旧任务或继承旧授权。

## 已知事实与决策

- 负责人确认废弃直接从两张 Oracle 日志表统计的 LARGE_SCREEN_STATS。历史代码 `5b1803a417c4f0661af0f40a65c49c07b6323170` 的 StatsTaskConfigLoader、RoundExecutor 可追溯。保留旧配置行及其原值，不改 ENABLED、不删行、不恢复调度。不得据此断定其他主机、作业或旧映射都已退出。
- 2026-12-18 只读报告显示，CDC.CDC_STATS_TASK_CONFIG 现有 12 列、2 行。两行 ENABLED 均为 1。LARGE_SCREEN_KAFKA_STATS 的 BATCH_SIZE=1000 保持不动，旧行 100000 保持不动。新 Kafka 配置默认 5000 通过明确列名和值初始化，不对既有行执行 INSERT 或 UPDATE，不更改共享默认 200000。
- 现有 BATCH_SIZE 为 NUMBER(10,0) NOT NULL，CK_CDC_STATS_CFG_BATCH 约束 1000～1000000。不要混淆 CK_CDC_STATS_CFG_BATCHES。无 FLUSH_INTERVAL_SECONDS。现行 StatsTaskConfigEntity 仍映射五个旧列，本阶段保留全部旧列及其约束，扩展后为 13 列。后续换版和收缩另批。
- 如需复核，只读取 /tmp/cdc-kafka-flush-db-precheck-001/ 中本任务相关脱敏 .out 文件。若证据缺失，区分报告事实和待核实项，不自行重连。触发器查询已修正，DBA_MVIEWS.QUERY 的 LONG 文本核验尚未完成，外部依赖仍未知。给出后续只读补核办法。样本 NEXT_OFFSET=119369278 仅为历史观察，不得设为启动值、恢复目标或固定断言。

## 允许新增的文件

仅在 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/` 新增以下文件。若已有同名材料，先查明来源，不覆盖他人工作。

| 文件 | 内容 |
|---|---|
| APPROVAL.md | 按 CLAUDE.md §12 列出两个独立审批包的目标、身份、影响量、完整脚本链接、风险、备份、失败恢复、执行顺序和待决项。均为 PENDING_APPROVAL。 |
| DEV-INTERVAL.sql | 开发库包 A。建前断言、扩展间隔列、注释、建后复核。 |
| DEV-BATCH-CHECK.sql | 开发库包 B。仅处理批量范围兼容，独立执行、审批和验证。 |
| PRODUCTION-INTERVAL.sql | 生产人工包 A，独立目标核验，禁止默认指向开发库。 |
| PRODUCTION-BATCH-CHECK.sql | 生产人工包 B，单独核准，按生产实际定义和数据校验。 |
| BACKUP-VERIFY-RECOVERY.md | 备份及校验步骤、只读核对 SQL、分阶段失败恢复方案、上线前提。不得包含默认自动执行的破坏性恢复操作。 |

## 设计约束

1. 开发库目标为 192.168.174.65:1521/prod.enmotech.com，实例 prod、DB_NAME=PROD，CDC 用户和 Schema。实际执行前须同时核对端点、服务、身份、对象和版本，库名不能单独辨别环境。生产参数未知时要求人工显式提供并核对，缺失、冲突即停止。不得把开发库两行快照写成生产常量，不输出密钥或连接密码。
2. 包 A 仅增加 FLUSH_INTERVAL_SECONDS，Oracle NUMBER DEFAULT 60 NOT NULL，具名 CHECK 同时限制 10～3600 和整数，列注释写清单位及重启生效。优先单条加列 DDL 包含约束，避免中间无约束。已存在且完全符合时复核跳过，不覆盖合法值；同名异构、部分完成或约束冲突停止并报告。不得使用全表更新初始化。验证两行原字段不变、新列默认、约束启用及已验证。
3. 包 B 提供按 TASK_CODE 区分的 CHECK 方案。目标任务允许 1～1000000，其他任务保持 1000～1000000。先验证原定义及数据，再以不同名称新增并验证新约束，确认覆盖后才移除原 CK_CDC_STATS_CFG_BATCH，保证不存在无约束窗口。分清未执行、双约束中间态、已完成与异常状态。保留 NOT NULL、类型、默认及原值。说明 NUMBER(10,0) 对小数输入的限制，不能宣称 CHECK 能识别已舍入的输入。若需改变列类型，列为待决事项，禁止扩大脚本范围。
4. 提供 SQL*Plus 失败停止、执行前后身份检查、DDL 隐式提交及部分完成处置。配置定义与原值备份、恢复可用性、位点与五表一致语句快照分开说明。不得回拨位点或恢复历史统计覆盖新数据。包 B 恢复旧约束前检查是否已出现小于 1000 的值，冲突即停止。包 A 优先保留兼容新增列，不自动删列。
5. 静态核查脚本差异和边界，包括间隔 9、10、60、3600、3601、空值与小数，批量 0、1、999、1000、1000000、1000001 及其他任务限制。不得执行试写。无清表、删旧列、禁用旧任务、回拨位点、授权或服务切换动作。与正式验收结果分开记录。

按 CLAUDE.md §22 回传结果块，列出完整版本、现场例外、拟发布文件、脚本摘要、静态检查结果、待核实项和风险。说明未连接外部系统、未执行 SQL，未进行真实备份及迁移。不得自动进入下一阶段。
