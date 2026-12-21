# LARGE-SCREEN-KAFKA-FLUSH-LEGACY-AUDIT-001

步骤 2 · 旧统计退役范围只读补核

## 目标和现场

依据 `01a5c59d19b0820bda9915c987bcb0471e92919a` 修订版，查清旧日志扫描任务的剩余依赖、删除影响和备份缺口，给出可复审清单。本次只读，数据库预期修改 0 行、0 对象。不得执行迁移、清理或补备份。

- 在 /agent/cdc-config-platform 按 CLAUDE.md §3、§5、§6、§8、§11～13、§20～23 和[项目入口](../../../baseline/README.md)读取六份项目基线、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) §12.3、§21.5、[功能索引](../../README.md)与[大屏 README](../README.md)。核对 [R40～R46](../REQUIREMENTS.md#flush-requirements)、[A48～A64](../ACCEPTANCE.md#flush-acceptance)、[设计](../DESIGN.md#timed-flush-design)、[数据库设计](../DATABASE.md#timed-flush-database)和现有 API、UI 边界。
- 记录同步前 HEAD、分支、暂存区及工作区，依负责人启动指令仅安全快进到指定登记提交。核对其父提交为上述版本，差异仅本文件和大屏 README。已同步则跳过。保留既有个人修改，不读取、不暂存、不覆盖 .claude/settings.local.json。分叉、身份不符、范围重叠或版本无法核实即停报。
- 复用 12 月 18 日预检及[备份验证](LARGE-SCREEN-KAFKA-FLUSH-DB-BACKUP-VERIFY-001.md)结论。禁止重跑历史任务、旧 A/B 脚本或沿用历史写入授权。保护既有证据和 A03 隔离资源。

## 一、仓库静态核对

在登记版本检索旧任务编码 LARGE_SCREEN_STATS、CDC_STATS_WATERMARK、旧调度器、实体、Mapper/XML、动态 SQL、五个旧字段及驼峰属性，检查业务代码、测试、配置、启动与维护脚本。区分历史文档、已删除实现、仍有调用的代码和共享组件。列出路径、行号、调用方、用途与处理建议，核实自动生成 SELECT、无列名 INSERT 及旧版本回退风险。不要因名称相似将 Kafka、日志查询、中心端或 A03 测试列入删除清单。

## 二、开发库只读核对

仅访问指定 Oracle 开发库 192.168.174.65:1521/prod.enmotech.com。使用已批准的本地连接方式，核实实际端点、服务、实例及容器 prod、DB_NAME PROD（忽略大小写）、19c、PRIMARY、READ WRITE、用户和 Schema CDC、对象属主。不能仅凭库名判断。身份不符或无法确认即断开并停止。只用必要的普通只读 SELECT 和字典查询，不使用 FOR UPDATE、匿名块、存储过程、DDL、DML、授权或锁表。无法只读取得的信息标为未知。

1. 先查真实结构与键。核对 CDC_STATS_TASK_CONFIG 任务列表、批量精度、默认值、非空和约束。区分 CK_CDC_STATS_CFG_BATCH 与 CK_CDC_STATS_CFG_BATCHES。列出 STARTUP_DELAY_MINUTES、SCHEDULE_INTERVAL_MINUTES、SAFETY_DELAY_MINUTES、MAX_BATCHES_PER_RUN、MAX_RUN_DURATION_SECONDS 及其专属依赖。评估缩小批量精度至 NUMBER(9,0) 的保留值风险。
2. 分别统计 CDC_STATS_CUMULATIVE_OVERVIEW、CDC_STATS_DAILY_OVERVIEW、CDC_STATS_DIM_CUMULATIVE、CDC_STATS_DIM_DAILY、CDC_STATS_HOURLY_OVERVIEW 中 TASK_CODE 精确等于 LARGE_SCREEN_STATS 的实际行数，列出 Kafka 行数和其他或空键行数，明确零行、无表和未核实的区别。按行计数，不以业务计数之和替代。尽量单语句汇总，记录时点，不将运行中变化判为迁移影响。
3. 单独核实 CDC_STATS_WATERMARK 的结构、行数、实际归属、其他用户及引用。没有任务键时按实际证据判断，不能仅凭表名或空表认定可删。共享汇总表只评估旧任务行。保护 Kafka 行、CDC_STATS_KAFKA_OFFSET、CDC_TOPIC_OFFSET、CDC_LOG_CORRECT 和 CDC_LOG_ERROR，无需读取日志正文。
4. 对候选对象核查入向和出向外键、约束、索引、同义词、触发器、视图、物化视图、程序、作业、授权及可见的跨 Schema 依赖。结合源码和可见定义检查动态引用。说明权限、覆盖范围、截断和外部程序盲区。此前物化视图结论仅覆盖原检查范围。不得将未检出等同于无依赖。
5. 对照既有配置备份和六表观察快照，逐项列明还需备份的对象定义、历史行、键及校验与恢复要求。快照不能恢复明细。未知任务、归属不明、依赖未解或无法恢复均列为迁移阻断项，不扩大权限或自行处理。

## 三、回传与停止

按 CLAUDE.md §22 回传脱敏结果及 AGENT_TASK_RESULT。附同步前后完整 SHA、身份、可复核查询及计数、源码定位、依赖与备份缺口。按“候选清理／必须保留／待确认”逐项给出对象、依据、预计影响行数及阻断条件，明确水位表是否具备整表退役条件。权限不足或关键查询失败时标明未完成项，不报全部通过。

仅在会话中回传，不提交报告、不修改仓库文件、不 commit/push、不构建测试、不启停服务、不连接生产、Kafka 或 ZooKeeper。不输出凭据或业务明细。A03 仍 BLOCKED，A48～A64 仍 NOT_RUN。回传后停止等待复审，不自动进入迁移脚本准备或实施。
