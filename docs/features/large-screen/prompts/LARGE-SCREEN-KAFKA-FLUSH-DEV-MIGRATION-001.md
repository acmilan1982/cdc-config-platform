# LARGE-SCREEN-KAFKA-FLUSH-DEV-MIGRATION-001

步骤 4 第一阶段 · Oracle 19c 开发库一次性迁移，停在新版启动之前。

## 范围和授权

项目负责人于 2026-12-21 明确回复“全部授权”，仅在负责人下发本任务启动指令后使用本次授权。允许正常停止已确认的本平台旧后端实例、连接 CLAUDE.md §11 指定的 Oracle 19c 开发库 CDC、执行下列三个文件以及必要的只读核验。仅 02 原文中的 PL/SQL、备份、DDL、DML、COMMENT、COMMIT 等写操作获批。不得继承其他授权或重复执行。

在 /agent/cdc-config-platform 按 CLAUDE.md、[大屏进度](../README.md)和[数据库目标](../DATABASE.md#timed-flush-database)接手。核对 develop，安全快进到启动指令指定的登记提交，父提交 `2fe170663460ebb0143657204e3b1af659371e98`，差异仅本提示词及大屏 README。核对三份 dev19 文件与父提交完全一致，分叉、覆盖风险或脚本差异即停。保护个人修改，不读写 .claude/settings.local.json。无需构建、重测或改仓库。

## 执行顺序

1. 核对旧后端所属项目及进程，存在则仅正常停止该实例并确认已停，已停则记录跳过。确保配置无人修改、统计无并发写入。不能确认则停。不得停止 sync-server，不操作前端，不连接 Kafka、ZooKeeper 或生产库。不得启动或重启任何服务。
2. 用 SQL*Plus 执行 [01_precheck.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/dev19/01_precheck.sql)。核实账号和当前 Schema 均为 CDC，主机、服务及版本与 02 保护条件一致。配置表原 12 列，两项任务各一行，Kafka 批量 1000，记录原 ENABLED；水位表为空，无新增阻断依赖，四个固定备份名均未占用。五张汇总表和统计位点表允许为空或仅有 Kafka 任务，勿套用历史行数。用只读查询按实际主键有序保留六表全列无损基准，含时间精度和 NULL，证据限仓库外受限位置。任何不符在写入前停止。
3. 预检通过后用独立 SQL*Plus 会话原样执行一次 [02_migrate.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/dev19/02_migrate.sql)。建立 BAK_CFG_20261221、BAK_WM_20261221、BAK_DDL_20261221、BAK_COMMENTS_20261221，备份配置、水位数据及两表定义和注释。删除 LARGE_SCREEN_STATS 一行，复制 Kafka 一行批量值，移除五个旧调度列、替换批量列、新增间隔，删除空 CDC_STATS_WATERMARK。不得改写五张汇总表、Kafka 位点或日志。核实无报错、退出码正常且出现脚本完成标记后再继续。
4. 执行 [03_verify.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/dev19/03_verify.sql) 并逐项判读。仅 LARGE_SCREEN_KAFKA_STATS 一行，七字段差集为空，原开关不变，批量 1000、间隔 60。核对最终八列、两参数 NUMBER(9,0) 可空且默认 5000/60、注释、主键及 CK_CDC_STATS_CFG_ENABLED 有效、无参数范围约束、旧水位表已删除。只读确认四份备份完整。按相同方法复取五表及位点全部行，逐键逐值比对，必须零差异，不能仅凭行数判定。

## 失败与回传

任一步失败、出现 ORA-/PLS-/SP2- 或结果不符，立即停止，报告最后成功步骤和已生效变更。DDL 隐式提交，ROLLBACK 无法撤销已生效的结构变更。保留备份和现场，禁止覆盖、重跑、补写或自行恢复。如需恢复，另批后依据原 DDL、注释及两份数据备份重建并核对，旧版恢复前须先恢复旧结构和数据。

按 CLAUDE.md §22 回传 AGENT_TASK_RESULT、同步前后 SHA、旧实例状态、三脚本结果、备份核对、配置前后值、六表各自行数与差异数、位点是否一致及未验证项。仅回传脱敏摘要，不提交凭据、数据或原始快照。不暂存、提交或推送。后端保持停止，等待远程复审和另行启动授权。A03 仍 BLOCKED，A48～A64 正式验收仍 NOT_RUN。
