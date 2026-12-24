# LARGE-SCREEN-KAFKA-FLUSH-CLEANUP-001

## 1. 范围和授权

2026-12-24 登记。大屏专项已[验收收口](../reports/LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001/REPORT.md)，本任务为独立运维。先核验，后删除。文档发布、旧授权和旧执行窗口均不构成本轮删除许可。仅按负责人下发的登记 SHA、阶段和明确授权范围操作。

- **预检**仅允许检查本次开发目标、归属、占用与现存数据，准备仓库外受限证据。若只获预检授权，回传后停止。先前审批窗口已过，重新核对实际资源并向负责人报告。若无针对复核后现场的明确批准，不得执行删除。
- **O3** 仅 Oracle 19c 开发库的隔离账号 LSA03TR01、其六张测试表及附属索引约束。完整 SQL 见[固定版本 CLEANUP.sql](https://github.com/acmilan1982/cdc-config-platform/blob/aae6a32faa1d69406c59b74e89d85b486f4bdd22/docs/features/large-screen/reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/CLEANUP.sql)，仅 A/B/C 三段。**K3** 仅 K1 创建的八个精确测试 Topic 及其中的合成消息，见[既有审批材料](https://github.com/acmilan1982/cdc-config-platform/blob/aae6a32faa1d69406c59b74e89d85b486f4bdd22/docs/features/large-screen/reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md) §5.3、§6.5 及下文。两项分别批准，可在同一回复逐项确认。按本轮新窗口各一次。过期、现场变化或部分执行不得凭原授权重试。
- 永久排除生产、CDC 业务对象及位点、四个开发迁移备份、业务 Topic、消费组、ACL、ZooKeeper、sync-server、运行中的平台、历史受限证据、原始归属记录、外置连接配置和临时构建目录。禁止停止服务、终止会话、修改权限、运行回归/消费测试、投递消息、执行其他清理或批量删文件。不得回写正式验收状态。

## 2. 接手与共同预检

1. 读 CLAUDE.md、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[当前状态](../README.md)、上述脚本和审批材料、[K1](LARGE-SCREEN-KAFKA-FLUSH-REAL-PRECHECK-001.md)、[R8](LARGE-SCREEN-KAFKA-FLUSH-REAL-IT-001-R8.md) 及实际工具源码。仅复用身份、命令参数与日志保护方法，不照搬旧写命令。
2. 核对 develop、暂存区和实时远端。允许 git fetch origin develop 并从 `aae6a32faa1d69406c59b74e89d85b486f4bdd22` 安全快进至启动指令指定的登记提交，已一致跳过。要求唯一父提交为该基准、差异仅本提示词和大屏 README、登记提交为实时远端。漂移、分叉、覆盖风险或未知修改即停。不读、不复制、不改动、不暂存 .claude/settings.local.json。不改仓库、不提交推送。
3. 仓库外 umask 077 新建独占任务目录，目录 0700、文件 0600。按需用 git archive 仅导出登记版 backend。只使用已有受限开发连接和原始归属材料。禁止输出连接串、口令、完整配置、消息、原始日志和敏感端点。核实无并行资源操作、无正在使用测试资源的进程。保留前后证据、时间、每步退出码和独占动作标记。
4. 按下两节分别完成只读部分，核对历史与实时资源，报告实际清单及任何差异。不得以名称相同替代身份一致。删除前必须再次复核并与本轮已批准快照匹配。若同批批准两项，先完成两项预检，再依次 O3、K3。任一异常停止后续操作并报告，已成功的动作不重做。

## 3. O3 开发隔离账号

**只读部分**：用已批准的开发管理员 CDC 仅执行 SELECT，按 O1/O1-C 原证据核对开发端点、服务、数据库、会话、Schema、用户创建时间（2026-12-17 20:20:37）和表归属。核验 DROP USER 有效权限、隔离用户状态/配额、13 个对象（六表七索引）、68 个约束、无额外授权、依赖、触发器、同义词、DB 链接或活动连接。预检不运行匿名块。比对 R8 后九个准确任务码及各自位点，顺序 T01～T07、T08A、T08B 应为 20、3、0、0、4、4、3、9、12。统计表累计、每日、小时、维度累计、维度每日分别 6、6、10、18、18 行，共 58 行。无其他任务或非测试数据。保留独立一致性快照和对象定义于受限目录，仅回传脱敏摘要。

**仅 O3 获批后**：六表 PURGE 和 DROP USER 为隐式提交的不可回滚 DDL。影响 9 行测试位点、58 行汇总、7 个索引、68 个约束、6 张表和 1 个账号。快照仅供留证，重建及恢复须另批，无法还原原账号身份。严禁 CASCADE、通配、清理回收站、跳过校验或单连接整份执行。

1. 校验登记版脚本与固定提交逐字一致。按原段落边界原样提取，保留各段 WHENEVER、全部校验及最终核对。每段新 SQL*Plus 会话、显式设置替换变量 expected_admin_user=CDC（管理员段）、expected_o1_user_created 为已核验的 O1 原始创建时间。每次核实开发端点、DB_NAME 大小写归一、SESSION_USER/CURRENT_SCHEMA/CURRENT_USER。先确认所有分段边界、输入及下阶段连接可用。
2. A 以 CDC 执行管理员前置保护。B 仅以 LSA03TR01 执行，精确删除其自身 CDC_STATS_KAFKA_OFFSET、CDC_STATS_CUMULATIVE_OVERVIEW、CDC_STATS_DAILY_OVERVIEW、CDC_STATS_HOURLY_OVERVIEW、CDC_STATS_DIM_CUMULATIVE、CDC_STATS_DIM_DAILY。断开 B，确认无残留会话。C 以 CDC 新连接核实空 Schema 后执行 DROP USER LSA03TR01 并核对归零。D 不执行。
3. 每段须退出码 0、无 ORA-/PLS-/SP2-、未解析替换或意外提示，全部断言及预期动作数一致才继续。任何中断列出已删与剩余对象，不补删、不重跑、不自行重建。最终只读确认隔离账号与对象归零，CDC 正式对象和四份迁移备份仍存在，运行中业务数据可自然变化。

## 4. K3 专用测试 Topic

**只读部分**：按[管理入口](https://github.com/acmilan1982/cdc-config-platform/blob/aae6a32faa1d69406c59b74e89d85b486f4bdd22/backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/A03KafkaAdminIT.java)、[管理实现](https://github.com/acmilan1982/cdc-config-platform/blob/aae6a32faa1d69406c59b74e89d85b486f4bdd22/backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/A03KafkaTopicAdmin.java)及[归属校验](https://github.com/acmilan1982/cdc-config-platform/blob/aae6a32faa1d69406c59b74e89d85b486f4bdd22/backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/A03KafkaTopicOwnership.java)核对。仅允许八个名称 cdc.a03tr01.t01、cdc.a03tr01.t02、cdc.a03tr01.t03、cdc.a03tr01.t04、cdc.a03tr01.t05、cdc.a03tr01.t06、cdc.a03tr01.t07、cdc.a03tr01.t08。

- 复用 K1 原始 RUN_ID 和 OWN。先将原始八份归属记录只读归档，核对文件清单、权限及 SHA-256，另做逐字一致的受限工作副本。工具成功后会清除已删对象的工作凭据，禁止直接指向原件、重建或伪造归属。
- 必要时仅在导出副本用 JDK 8、Maven 离线 test-compile 准备已有管理入口，不执行单元测试、事务 IT、clean 或 package。加载受限配置前验证隔离日志保护。仅允许定向 A03KafkaAdminIT，显式设置 a03it.enabled=true、a03it.kafka.config、a03it.evidence.dir、a03it.topic.ownership.dir（工作副本）和 a03it.topic.ownership.runId。预检命令严格为 a03it.adminCommand=describe。禁止 create。
- 实时核对集群 ID、单 Broker、八个非零互异 Topic ID 与 K1 原件逐一相同、单分区 0、单副本、无自定义覆盖。用既有只读边界工具核对 earliest 均 0、latest 依次 20、6、3、3、4、4、3、12，历史确认合成消息 55 条。只查元数据，不拉消息、不提交位点、不加入消费组。留存其他 Topic 清单供前后对照。缺工具、归属或边界漂移即报告，不放宽条件、不重新造数。

**仅 K3 获批后**：本轮只允许一次上述管理入口 delete 命令，必须通过原代码按已核准的 Topic ID 删除，无按名称回退。消息和原 ID 永久丢失，重新建同名 Topic 不能恢复。校验 Maven 退出码、实际执行 1 项且无跳过、逐 ID 回执与删除后 describe 结果、非白名单及正式 Topic 清单不变。失败、超时、部分成功或结果不明只读核对残留，禁止再次删除。原始归属和证据永久保留至另行决定。

## 5. 回传

按 CLAUDE.md §22 用 UTF-8 中文分别报告 Git 版本、预检和授权范围、O3/K3 真实状态、核对项、已执行操作、残留、风险、证据位置与 AGENT_TASK_RESULT。只读阶段只报告待批清单，数据库写入状态为 NOT_REQUESTED。执行阶段按实际结果记录，不能把准备成功写成删除成功。仅聊天回传，停止等待复审。
