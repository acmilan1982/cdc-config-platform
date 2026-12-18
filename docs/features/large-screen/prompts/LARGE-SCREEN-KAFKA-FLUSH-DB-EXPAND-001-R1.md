# LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R1

## 1. 目标与停止点

步骤 2 初版远程复审为 CHANGES_REQUIRED。仅离线修订下列六份材料，最高状态为“R1 工作副本静态复核完成，待审阅和发布”。开发库 A、开发库 B、生产人工 A、生产人工 B 四条路径均保持 PENDING_APPROVAL。未授权执行任何一包。A48～A64 未执行，A03 仍 BLOCKED。

## 2. 版本与现场

仓库 /agent/cdc-config-platform，分支 develop。初版材料提交 `a47fc77eee1c3d63e621d7e976ba655cdca8d8b5`。启动指令给出的 R1 登记提交应仅修改功能 README 并新增本提示词。按 CLAUDE.md §3、§5、§6 核对分支、HEAD、远端、暂存区及工作区，记录同步前完整 SHA 和实际登记版本。仅按启动指令授权同步。已在目标版本则不重复同步。分叉、版本不符、存在覆盖风险或无法区分既有修改时停止。保留 .claude/settings.local.json 个人修改，不查看内容、不覆盖、不暂存。不得重跑初版及预检，不继承旧授权。

## 3. 依据及允许修改范围

先按 [项目基线导航](../../../baseline/README.md) 读取规定基线及[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)，经[功能导航](../../README.md)进入[大屏 README](../README.md)。核对[初版任务](LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001.md)、[需求 R40～R46](../REQUIREMENTS.md#flush-requirements)、[验收 A48～A64](../ACCEPTANCE.md#flush-acceptance)、[技术设计](../DESIGN.md#timed-flush-design)、[数据库设计](../DATABASE.md#timed-flush-database)。

只允许修改 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/` 内现有六个文件。

- [APPROVAL.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/APPROVAL.md)
- [BACKUP-VERIFY-RECOVERY.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/BACKUP-VERIFY-RECOVERY.md)
- [DEV-INTERVAL.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/DEV-INTERVAL.sql)
- [PRODUCTION-INTERVAL.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/PRODUCTION-INTERVAL.sql)
- [DEV-BATCH-CHECK.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/DEV-BATCH-CHECK.sql)
- [PRODUCTION-BATCH-CHECK.sql](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/PRODUCTION-BATCH-CHECK.sql)

不得新增文件或修改 README、提示词、正式基线、业务代码、测试或历史材料。README 状态由后续发布复审环节维护。禁止连接数据库、Kafka、ZooKeeper，禁止执行 SQL、PL/SQL、实际备份恢复、构建、集成测试、服务操作或接触 A03 凭据与资源。

## 4. 必修项与静态验证

以下行号对应初版。开发和生产同类逻辑同步复核，保留各环境独立身份、元数据与数据边界。将代表性正反例、预期分支、是否产生 DDL 及离线推演结果写入 APPROVAL.md。不得将推演写成实测。

### P1-01 包 A 与包 B 的执行顺序

修正 DEV-INTERVAL.sql 573～588 固定要求旧批量约束的问题。开发库其余六个固定 CHECK 及主键仍须校验，勿混淆 CK_CDC_STATS_CFG_BATCHES。分别核实旧 CK_CDC_STATS_CFG_BATCH 与新 CK_CDC_STATS_CFG_BATCH_TASK 的定义、引用列、启用和验证状态。仅旧有效或仅新有效均可进入 A，双约束、均缺失、定义不明或冲突时在 DDL 前停止。生产按实际核准基线判断，不照搬开发行数与环境常量。A 不改批量约束。推演 A→B、B→A、两包完成后分别重入和合法非 60 间隔保留。同步修正备份及建后明细。

### P1-02 包 B 启动时的双约束状态

删除开发 623～632、生产 653 附近启动即自动续删的路径。启动仅旧有效时，验证数据后新增新约束，确认本次新增成功、新旧均 ENABLED/VALIDATED、语义和列正确、数据及快照无异常，才允许在同次正常流程中移除旧约束。启动仅新有效则完整复核后跳过。启动双约束必须报错停止，保留现场，正向完成和回退均另批。均缺失或任一异常也停止。不得出现无有效约束窗口。

### P1-03 NULL 漏判

逐项检查四脚本的比较、NOT、组合条件及快照。必需值先判空，缺失或无法确认即失败。覆盖应有默认值缺失、BATCH_SIZE 精度或标度为空、约束条件为空、连接标识规范化后为空等。区分预期为空的无精度 NUMBER 与必须为 NUMBER(10,0) 的批量列。生产共享默认值按实际基线无损比对。

### P1-04 CHECK 语义

禁止对整个表达式统一大写、删空白或抹去括号后直接判等。采用可审阅的严格模板或保留词法边界的比较，保持字符串字面量、带引号标识符及分组语义。条件截断、无法可靠识别时停止。快照也不得掩盖变化。推演任务编码大小写变化、字面量内多空格、边界值或运算符改变及合法格式差异。错误新约束绝不能触发删除旧约束。

### P1-05 系统命名约束

包 A 初次新增与已有列重入均校验。仅接受可确认的目标列 IS NOT NULL 条件，配合列 NULLABLE、状态、生成方式及列成员关系。ALL_CONS_COLUMNS 缺行时须有准确条件证据，成员矛盾则停止。仅关联该列不足以放行。覆盖额外匿名 CHECK 限制至 300、条件为空、错误列、多余或冲突约束及注释缺失。保留已有合法值。

### P1-06 SQL*Plus 失败判定

四脚本在操作前统一设置 WHENEVER OSERROR EXIT FAILURE ROLLBACK 和 WHENEVER SQLERROR EXIT FAILURE ROLLBACK。每份脚本在全部建后明细与断言完成后输出唯一明确的成功标识并正常退出。写明独立新会话、脚本退出码为零、无 ORA-/PLS-/SP2- 错误且对应最终标识恰好一次才可判成功。不得把中间输出视为完成。DDL 已隐式提交的部分无法靠 ROLLBACK 撤销，失败留证、停止、不得自动重试。同步更新两份说明及备份命令错误处理。

### P2 配套修订

1. P2-01 四脚本执行前与建后再次核验目标连接、服务、数据库、实例、容器、账号、Schema、属主、对象及版本。建后异常不得输出成功标识。
2. P2-02 生产参数继续人工显式提供，无开发默认值。限制版本为批准的 19 系列数字版本段，拒绝通配符、空段和越界前缀，按版本段匹配。区分连接标识与实际端点，说明人工核实方式及 SQL*Plus 替换参数输入限制。
3. P2-03 备份文档六表同一语句快照区分开发和生产属主，生产使用核准属主，避免误读 CDC。仅观察，不回拨位点或覆盖统计。
4. P2-04 给出可无损导出并离线解码核验全部原值的具体方法。覆盖 12/13 列、分隔符、换行、中文、尾空格、NULL 与同名文本、日期、数值及客户端截断。核对行列、主键、原值和校验和，备份按环境、审批轮次受限保存，未实际验证须明确标注。
5. P2-05 备份核验区分仅旧、仅新、双约束及异常，双约束只供诊断及另批恢复。恢复旧约束前检查 NULL、低于 1000 或高于 1000000 的数据，冲突即停，不改数。
6. P2-06 记录初版已发布的真实 SHA、复审结论及 R1 待审状态。删除过期的初版未发布描述，不预填 R1 提交号或审批结论。

## 5. 不变量与交付

保持间隔 NUMBER DEFAULT 60 NOT NULL，整数 10～3600。保留现有两行和五个旧列，Kafka 行批量 1000、旧行 100000，开发共享默认 200000，新配置显式 5000 留待后续。仅 LARGE_SCREEN_KAFKA_STATS 下限 1，其他任务下限 1000，上限均 1000000。不变更列类型，不宣称能识别已舍入的原始小数。保留初版全部边界推演与依赖待核项。不得增加数据改写、删列、授权、切换或自动恢复操作。

逐文件核对相对登记版本的差异，检查开发与生产逻辑、链接、敏感信息、允许的 DDL、失败分支及原有保护。执行 git diff --check 并核对工作区、暂存区和文件范围，排除个人文件内容。按 CLAUDE.md §22 回传结果块，列出十二项对应文件、行号和静态结论，列明待发布文件、未实测事项与风险。任何未解决项如实报告。未授权 git add、Commit 或 Push。完成工作副本后停止，等待复审及另行发布授权，不进入数据库执行。
