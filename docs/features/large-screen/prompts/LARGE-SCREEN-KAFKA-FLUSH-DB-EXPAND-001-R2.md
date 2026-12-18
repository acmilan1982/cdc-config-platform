# LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R2

## 1. 目标与现场

步骤 2。R1 已发布，远程复审结论为 CHANGES_REQUIRED。本轮只修复下列四项，最高状态为“R2 工作副本离线验证完成，待复审和发布”。不重跑初版、R1 或预检，不改变需求、设计和验收结论。

在 /agent/cdc-config-platform 的 develop 分支，按 CLAUDE.md §3、§5、§6 记录同步前 HEAD、远端、工作区和暂存区。R1 材料基准为 `0a0f7ca74d40d7bfdcb401c1ffe1fef965a6ee1a`。按启动指令核实 R2 登记提交及同步权限，确认相对 R1 仅修改功能 README 并新增本提示词。已到目标版本则跳过同步。分叉、版本不符、既有修改无法区分或存在覆盖风险时停止。保留 .claude/settings.local.json 个人修改，不读取内容、不覆盖、不暂存。

## 2. 依据和文件范围

先按 [项目基线导航](../../../baseline/README.md) 读取规定基线及[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)，经[功能导航](../../README.md)进入[大屏 README](../README.md)。核对[初版任务](LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001.md)、[需求 R40～R46](../REQUIREMENTS.md#flush-requirements)、[验收 A48～A64](../ACCEPTANCE.md#flush-acceptance)、[技术设计](../DESIGN.md#timed-flush-design)、[数据库设计](../DATABASE.md#timed-flush-database)。 阅读 [R1 任务](LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R1.md) 和 R1 六份材料，保留既有保护及审批边界。

仅允许修改 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/` 中的以下现有文件。

- [APPROVAL.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/APPROVAL.md)
- [BACKUP-VERIFY-RECOVERY.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/BACKUP-VERIFY-RECOVERY.md)
- [DEV-BATCH-CHECK.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/DEV-BATCH-CHECK.sql)
- [PRODUCTION-BATCH-CHECK.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/PRODUCTION-BATCH-CHECK.sql)

两个 INTERVAL 脚本保持原样。不得新增仓库文件，不改 README、提示词、正式基线、业务代码、测试或历史报告。禁止连接 Oracle、Kafka、ZooKeeper，禁止执行任何 SQL、PL/SQL、真实试导出、备份、恢复、构建、服务操作及访问 A03 凭据和现场。只允许静态检查及使用合成数据离线运行文档中的 Python 解码器。

## 3. 四个修订项

行号均指 R1 基准。采用局部修改，避免重写脚本或新增依赖。

### R2-01 字符串列读取长度

BACKUP-VERIFY-RECOVERY.md 第 354～359 行。保留数值行号的 DEFINE_COLUMN 调用。对 VARCHAR2 类型的 v_tok_val 使用带第四个 column_size 参数的 DBMS_SQL.DEFINE_COLUMN，明确缓冲区上限并与变量容量相符。核对 RAW、十六进制膨胀、SQL 表达式、PL/SQL 和输出行的字节限制，不把变量容量视作 SQL 可返回的长度。读取时检查实际长度与截断错误，无法证明完整即终止，禁止生成可被误判成功的截断备份。不得更改数据库参数。

### R2-02 导出顺序

同文档第 349～353 行。保留按完整主键生成 ROW_NUMBER 的逻辑，在动态 SELECT 最外层追加 ORDER BY RN 或相同的完整主键顺序。核对最终 SQL 拼接、别名、空格和列位置。保留解码器对行号从 1 开始、连续且有序的要求，禁止在客户端重排掩盖错误。

### R2-03 解码器非空校验

同文档第 493～495 行。decode_value 对 NULL 标记先检查列元数据。nullable 为 N 时拒绝并指出列名，可空列才返回 None。保留主键非空、组合唯一、字段顺序、行与文件摘要校验。列默认值元数据缺失和字段实值 NULL 分开处理。

分别对 12 列、13 列从修订后的文档提取实际解码器，在仓库外临时目录或内存中运行合成数据用例。每种列数至少验证以下情况。

- 正常多行，含中文、分隔符、换行及尾空格，通过。
- 可空非主键字段为 NULL，通过。
- ENABLED 标为不可空却为 NULL，拒绝。13 列再测间隔列不可空却为 NULL。
- 行摘要错误、行块乱序各自拒绝。

除专门破坏摘要的样例外，按合成内容重算行和文件摘要。检查退出码及错误原因，证明异常由目标规则捕获。未运行时如实报告，静态推演不能代替 Python 结果。

### R2-04 包 B 识别额外 CHECK

DEV-BATCH-CHECK.sql 第 765～779 行及 PRODUCTION-BATCH-CHECK.sql 第 882～895 行。检查所有涉及 BATCH_SIZE 的 CHECK，不得仅按 USER NAME 筛选。仅放行按当前阶段验证的目标新旧约束和语义、状态、列归属均可确认的合法 NOT NULL。兼顾 ALL_CONS_COLUMNS 成员缺失、条件冲突及系统命名情况，避免将其他列的 NOT NULL 误判为批量约束。无法判断与目标列关系或条件不完整时报告并停止。开发与生产规则一致，保留环境各自的身份和基线校验。

静态推演仅旧、仅新、启动双约束、均缺失、合法系统 NOT NULL、额外匿名 CHECK (BATCH_SIZE >= 1000)、额外具名限制和多列冲突。额外限制必须在变更前阻断，重入不得误判完成。保持本次新增后复核成功才删旧约束，已存在双约束时停止并另批恢复。不得改动 CK_CDC_STATS_CFG_BATCHES。

## 4. 交付与停止

APPROVAL.md 同步四项变更、验证证据、R1 实际提交与复审结果、R2 待审状态。记录 SQL 仅静态核查，真实导出、解码和恢复可用性尚待另批验证。保留开发库及生产人工 A/B 四条路径 PENDING_APPROVAL、A48～A64 未执行、A03 BLOCKED。不得改变现有批量值、共享默认、五个旧列、两条任务记录或位点与统计数据。

核对相对登记提交的逐文件差异、链接、敏感信息、DDL 范围、最终成功标识、失败停止及原有保护。仅对允许的四个路径执行 git diff --check 和内容检查。按 CLAUDE.md §22 回传结果块、四项对应位置、各用例实际结果、静态推演和未实测风险，列明同步前与登记提交完整 SHA。不得 git add、Commit 或 Push。完成工作副本后停止，等待复审及另行发布授权。
