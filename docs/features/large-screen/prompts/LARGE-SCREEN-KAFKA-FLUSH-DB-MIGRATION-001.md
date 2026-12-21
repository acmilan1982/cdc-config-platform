# LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001

步骤 2 · 大屏旧统计退役及统一迁移脚本编制（仅离线）

## 1. 现场与边界

在 /agent/cdc-config-platform 的 develop 分支接手。遵守 CLAUDE.md §3、§5、§6、§8、§11～13、§20～23，经[项目导航](../../../baseline/README.md)读取六份项目基线、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) §12.3、§20.4、§21.5 及[功能索引](../../README.md)。核对[大屏进度和退役复审结论](../README.md)、[R40～R46](../REQUIREMENTS.md#flush-requirements)、[A48～A64](../ACCEPTANCE.md#flush-acceptance)、[设计](../DESIGN.md#timed-flush-design)、[数据库设计](../DATABASE.md#timed-flush-database)，保持 API、UI 不变。

记录同步前后分支、HEAD、暂存区及工作区。仅按负责人指令安全快进至指定登记提交，已到位则跳过。其父提交应为 `062b6985bb0c099815fb5ae28d917cb61c40f151`，差异仅本提示词及大屏 README。保护既有修改，禁止读取、修改、暂存 .claude/settings.local.json。分叉、覆盖风险或范围不明即停。

本轮只在 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001/` 新建以下五个文件，若已有同名成果先停报。不得修改其他文件或业务代码。禁止连接任何数据库、Kafka 或 ZooKeeper，禁止运行 SQL、迁移、补备份、恢复演练、服务操作及构建联调。不得重跑历史任务、调用旧 A/B 脚本或沿用写入授权。可离线参考既有备份说明、仓库源码与本机已有脱敏核查结果，缺失项标明待实测，不复制凭据、原始数据或受限证据。

## 2. 五份交付件

- DEV-MIGRATION.sql：Oracle 19c 开发库完整分阶段迁移脚本。
- PRODUCTION-MIGRATION.sql：生产独立人工执行脚本，无默认目标或开发库回退。需要的现场参数、预检和批准范围在执行前明确，缺失即停。
- VERIFY.sql：可分别用于迁移前、迁移后的只读核验，给出明确调用方式、逐项期望和判定。不得依赖另一阶段才存在的列或已删除的表。
- BACKUP-RECOVERY.md：分环境列出备份提取、完整性及可恢复性核验、各失败阶段处置与恢复步骤，附必要的可审查 SQL。恢复写操作单独审批。
- REPORT.md：列明依据、影响行数与对象、顺序、风险、审批点、执行说明、离线检查结果、未验证项与停止点，链接其余四件。两环境执行均为 PENDING_APPROVAL。

## 3. 迁移脚本要求（供将来另批执行）

1. 按 SQL*Plus 编写。明确材料版本、独立会话、人工核实端点、环境及对象属主、已批准窗口、停旧实例、无并发写入、备份通过等前提。开发目标仅为 192.168.174.65:1521/prod.enmotech.com，CDC，实例及容器 prod，DB_NAME PROD。检查身份、版本、PRIMARY 和 READ WRITE。生产独立核实，限制并验证输入，不把任意文本拼入 SQL。不要在脚本中保存连接凭据或控制服务。
2. 首次写入前集中验证对象定义、键、约束、行归属、精度、依赖、临时列冲突和预期影响量。已有完整目标状态只核对并退出，不重置运维值。部分完成、目标不符、未知任务、归属不清或备份缺失时停止，无自动续删。失败退出非零，区分 SQL/OS 和 SQL*Plus 客户端错误，记录阶段、退出码及唯一最终成功标识。DDL 隐式提交，说明每段 DML 的提交和行数断言，禁止盲重试。
3. 开发原表 12 列两行，旧任务批量 100000，Kafka 任务批量 1000，均启用。保留 Kafka 行的任务名、开关、批量和审计值。BATCH_SIZE 原 NUMBER(10,0) NOT NULL DEFAULT 200000，采用临时列复制、逐值核对后替换，禁止对非空列直接缩精度。移除 CK_CDC_STATS_CFG_BATCH 和批量 NOT NULL，不硬编码系统约束名。CK_CDC_STATS_CFG_BATCHES 属于 MAX_BATCHES_PER_RUN。保留主键与 ENABLED 校验。
4. 最终八列按 DATABASE.md。BATCH_SIZE、FLUSH_INTERVAL_SECONDS 均为可空 NUMBER(9,0)，默认分别 5000、60，新增间隔初始化 60。注释逐项符合基线，不加范围 CHECK 或任务区分约束，不以 Java 兜底值覆盖原配置。删除基线列明的旧五列及专属约束。
5. 对五张共享表逐表按 TASK_CODE 精确区分旧任务与 Kafka。开发库旧任务行预期均为零，核实后跳过删除，非零即停报。删除旧配置仅限 LARGE_SCREEN_STATS 一行。确认水位表 CDC_STATS_WATERMARK 专属、已备份、无其他依赖且开发库仍为空才可退役。生产以独立核准的对象与行数清单为准，非零旧数据须先有逐键全列备份、核验和明确授权。禁止扩大删除范围、级联清理或清空共享表。
6. 保护 Kafka 五表及 CDC_STATS_KAFKA_OFFSET，在停服窗口内按迁移前后同一任务逐键、逐值对比，勿以历史计数或汇总代替。不得改动 CDC_TOPIC_OFFSET、日志表、无关作业、视图或隔离资源。列明上线前提及启动后续读验证方法，当前旧实体仍引用五列，新代码改造完成前不得迁移。

## 4. 备份、验证和回传

复用 12 月 18 日开发配置备份的核验方法，执行前比对时效、摘要和在线定义及原值。历史观察快照不能恢复明细。补齐水位表完整建表定义、默认、约束、索引、表列注释及空表证明。明确有行时的数据备份、保密、校验和恢复办法。区分部分 DDL 成功、临时列残留、已删行、已删表及回退旧程序的恢复顺序。不得覆盖后续新数据、回拨 Kafka 位点或恢复过期统计快照。

离线检查五件一致性、脚本变量及分支、错误退出和影响范围，推演正常、错库、备份缺失、数据漂移、精度溢出、部分完成、重复运行和恢复场景。给出逐项结论，严禁把静态推演当成 Oracle 实测。检查 git status 和新增文件差异、空白及敏感信息，不暂存。

按 CLAUDE.md §22 回传结果摘要、AGENT_TASK_RESULT、完整登记 SHA、五个文件路径与 SHA-256、检查结论、风险及待授权事项。仅保留工作区成果，不 Commit、不 Push，等待单独发布授权。A03 仍 BLOCKED，A48～A64 仍 NOT_RUN。不得进入代码改造或真实执行。
