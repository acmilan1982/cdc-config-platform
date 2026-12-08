# 第 1 步 · 开发库核表与建表

任务编号 `LARGE-SCREEN-DEV-DB-001`。以开发库实测确定后续实现可使用的物理结构，交付核验记录和生产人工建表 SQL。本步止于结果交回复审。

## 执行入口

在 `/agent/cdc-config-platform` 核对 develop、origin/develop、工作区状态和本任务文件版本。记录基准提交，保护已有改动。按根目录 CLAUDE.md 加载 agent-env.sh，不回显凭据。按项目导航读取项目级六份基线、功能开发流程、功能总索引及本功能 README、六份已批准专项基线。以 [DATABASE.md](../DATABASE.md) 和其引用的[单表物理文档](../../../database/README.md)核对对象。

## 开发库只读核对

1. 仅使用已配置的 Oracle 19c 开发库账号，记录服务、当前用户与目标 schema，确认与开发环境一致；身份不明时停止。用目标 owner 的数据字典确认对象类型和可见性。权限不足或同名对象冲突单列，不能据此判定缺表。
2. 逐项核对 CDC_STATS_CUMULATIVE_OVERVIEW、CDC_STATS_DAILY_OVERVIEW、CDC_STATS_DIM_CUMULATIVE、CDC_STATS_DIM_DAILY、CDC_STATS_HOURLY_OVERVIEW、CDC_STATS_KAFKA_OFFSET 和 CDC_STATS_TASK_CONFIG。记录列名、类型、长度及 BYTE/CHAR 语义、精度、小数位、可空性、默认值、主键列序、约束条件和启用状态，以及额外必填审计列。将期望、实测、差异和读写兼容性并列。日概览核对 (TASK_CODE, STAT_DATE)，累计维度按实表无 STAT_DATE 的基线核对。
3. 明确小时表和进度表各自是否存在。小时表核对 (TASK_CODE, STAT_HOUR)、整点约束与非负计数。进度表从实表确认 Topic 列实际拼写，核对其长度、(TASK_CODE, 实际 Topic 列, PARTITION_ID) 主键顺序、分区和位点非负约束、UPDATE_TIME 及已有行情况。区分全表已有行与新任务分区 0 的已有进度。若实际列为 KAFKA_TOPIC 等名称，说明其与拟定 TOPIC_NAME 的映射及证据；不能确定等价时列为待决。勿用 CDC_TOPIC_OFFSET 或旧 CDC_STATS_WATERMARK 代替。
4. 只读检查 CDC_STATS_TASK_CONFIG 中 TASK_CODE 精确为 LARGE_SCREEN_KAFKA_STATS 的行数、启停值和批大小，引用实际字段。任务配置缺失、重复、值异常分别列明并说明影响。按 DATABASE.md 只读核对唯一 CDC_SERVER 及其对应 CDC_SERVER_CONFIG 中 server-log-topic-name 的配置情况。此检查无需连接 Kafka。

## 缺表与批准

- 结构兼容的对象直接复用。不兼容对象逐表列出差异和受影响的读写，交负责人裁定。配置缺项独立报告。禁止自行 ALTER、改名、重建已有对象或补写配置。
- 对确认缺失且物理定义有依据的表，逐对象给出 Oracle 建表 SQL。定义不足时列明待决项。按 CLAUDE.md §12.2 在开发服务器会话向负责人展示完整待执行 SQL、目标开发库及 schema/对象、目的、影响范围、风险和可行回滚方式。说明 Oracle DDL 隐式提交，普通 ROLLBACK 无法撤销建表。回退方案须单独批准，勿混入执行脚本。
- 展示后暂停写入，待负责人对该批具体 SQL 明确同意，再由 Agent 在开发库执行。授权交付提示词不构成 DDL 授权。执行前复查目标和对象状态；如现场或语句改变，重新核对并呈报变更部分。逐句记录实际结果。遇到失败，先核实已创建对象，报告部分完成情况，不盲目重跑。完成后重新查询数据字典，按同一清单复核。

## 回报与边界

1. 提交脱敏核验矩阵、只读查询及关键输出，标明开发库身份、时间、基准提交、实测 Topic 列、任务配置、兼容对象、缺表、不兼容项和待决事项。
2. 分开列出开发库实际执行和仅拟议的 SQL，附批准范围、执行时间、逐条结果及建后元数据。没有执行 DDL 时写明原因。按 DATABASE.md 将已实测的兼容映射写回功能数据库文档，建表后同步对应项目级单表文档；拟议结构不得标成实测。执行报告与 SQL 放在本功能 reports/ 下的本任务目录，列出文件路径。按 CLAUDE.md 处理结果文件的提交与推送授权。
3. 单独提供供负责人在生产人工执行的建表 SQL。按对象分段，说明执行前由人工核对 schema、对象是否缺失及已有结构。即使开发库两张重点表均可复用，仍需为生产可能缺失的表提供与已核实映射一致的完整定义。若某表有未决结构差异，明确标记该表待裁定，不把候选 SQL 当成可执行定稿。
4. 不连接生产库，不执行生产 SQL，不清理旧汇总、不重置进度、不启动 Kafka 消费或前后端服务，不修改前后端业务代码，不实现启动时核表或建表。保持 A01～A12 为 NOT_RUN。按 CLAUDE.md 回报执行结果和遗留问题，到第 1 步停止，等待复审。
