# LARGE-SCREEN-KAFKA-FLUSH-DB-BACKUP-VERIFY-001

## 1. 新会话接手与授权

步骤 2。负责人已明确授权本任务在指定 Oracle 开发库执行必要的只读 SQL、只读匿名 PL/SQL、配置表元数据和原值导出、离线解码比对、六表一致语句快照及物化视图依赖补核。允许在仓库外受限目录保存本次脚本与证据。数据库预期修改 0 行、0 对象。最高结论为“本次开发库备份导出及只读核验通过”，不代表恢复演练、变更批准或正式验收。

在 /agent/cdc-config-platform 的 develop 分支按 CLAUDE.md §3、§5、§6、§8、§11～13、§20、§22 恢复现场。按[项目基线导航](../../../baseline/README.md)、[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)和[功能导航](../../README.md)进入[大屏 README](../README.md)，定位[数据库设计](../DATABASE.md#timed-flush-database)、[前序预检](LARGE-SCREEN-KAFKA-FLUSH-DB-PRECHECK-001.md)及[R2 任务](LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R2.md)。预检和 R2 离线修订已完成，勿重跑历史阶段或继承其他授权。

同步前记录 HEAD、分支、暂存区和工作区。R2 基准 `15d2004ef80531fdaf9ea7653123e742334e1040`。按负责人启动指令同步至登记提交，确认仅新增本提示词并更新功能 README。分叉、版本不符、覆盖风险即停。保留 .claude/settings.local.json 既有个人修改，不读取内容、不修改、不暂存。已在登记提交时跳过同步。

## 2. 锁定材料与禁止事项

按 R2 基准核对下列原文及 Git blob，登记版本和工作区应与其一致。文内工作副本状态记录的是编制当时的情况，当前只读权限以本任务及负责人转发的启动指令为准。

- [APPROVAL.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/APPROVAL.md)（`e1c47bff7cdd7e1c38248498d1c3a2c52d4ff77f`）仅作基线与风险说明。
- [BACKUP-VERIFY-RECOVERY.md](../reports/LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/BACKUP-VERIFY-RECOVERY.md)（`f890b6f863508c7d26892b34d80bd13063f9c30f`）仅取 §1.2 元数据、§1.3 原值 SQL 与 Python、§2 只读核对、§3 单条快照及 §5 物化视图只读核查。只允许为参考脚本替换已核实的属主和受限路径占位符。记录原文、提取件和替换后执行件摘要。执行前检查每个代码块边界、实际语句及动态 SQL 仅用于读取。禁止整份 Markdown 串联执行。

严禁执行 §4 恢复示例或任何 DEV/PRODUCTION 的 INTERVAL、BATCH-CHECK 变更脚本，包括试跑。禁止 DDL、DML、授权变更、锁行、回拨位点、恢复演练、生产访问、Kafka/ZooKeeper 连接、构建、服务操作及接触 A03 隔离资源和凭据。开发和生产 A/B 四条路径均 PENDING_APPROVAL。不得修改仓库文件或执行 git add、Commit、Push。

## 3. 现场保护与身份

1. 加载 `source /agent/cdc-config-platform/agent-env.sh`，检查 SQL*Plus、Python 3、校验工具、字符集和可用空间。禁止安装依赖或调整数据库、客户端配置。使用既有安全凭据渠道，禁止密码进入参数、日志、脚本、报告或命令跟踪。
2. 设 umask 077，在 /root/cdc-handoff/ 下以本任务号和时间戳新建独占目录，目录 0700、文件 0600。分开保存配置备份、独立对账、六表观察及依赖证据。禁止覆盖历史材料、上传原始数据或打印敏感字段。若发生错误，保留已生成证据并标明不可用，不做数据库补偿。
3. 每次使用独立新 SQL*Plus 会话，在业务读取前核对实际连接标识、端点 192.168.174.65:1521/prod.enmotech.com、服务 prod.enmotech.com、DB_NAME prod（字典 PROD，忽略大小写）、实例和容器 prod、19c、PRIMARY、READ WRITE、OPEN、SESSION_USER/CURRENT_USER/CURRENT_SCHEMA 均为 CDC、表属主 CDC。库名不能单独辨别环境。身份错误或无法核实立即断开。核验放在导出 SPOOL 之外，原值脚本 SET TRANSACTION READ ONLY 前确保无活动事务，必要时结束本会话前置只读事务。脚本末尾 COMMIT 仅用于结束该新会话的只读事务，严禁复用含未提交操作的连接。
4. 每段用失败退出保护并检查真实退出码、日志无 ORA-/PLS-/SP2- 错误及输出完整性。两个导出脚本各需对应 BACKUP_METADATA 或 BACKUP_ROWS 完整最终成功标识恰好一次。不得以中间输出、空文件或摘要存在判定成功。

## 4. 执行和验收

### 4.1 建立当前基线

只读核实 CDC.CDC_STATS_TASK_CONFIG 的表、列、默认、注释、主键、索引、约束条件及列成员和两行全部原值。预期 12 个可见列，无 FLUSH_INTERVAL_SECONDS，保留旧五列。两行 ENABLED 均为 1，LARGE_SCREEN_KAFKA_STATS 的 BATCH_SIZE=1000，LARGE_SCREEN_STATS 为 100000。共享列 NUMBER(10,0) NOT NULL DEFAULT 200000，旧 CK_CDC_STATS_CFG_BATCH 有效且范围 1000～1000000，新 CK_CDC_STATS_CFG_BATCH_TASK 尚不存在。核对其他 CHECK，勿混淆 CK_CDC_STATS_CFG_BATCHES。基线漂移或约束异常先停报，禁止改值适配。仅访问本表、§3 六表及必要的身份与元数据字典。

### 4.2 真实导出及独立逐字段比对

- 依次运行 §1.2、§1.3 的独立导出脚本。核对七份元数据输出和一份原值输出，逐项确认可读、非空、无截断与乱码，定义、默认值、约束及主键与在线元数据一致。GET_DDL 返回的文本只能存档。记录文件大小及 SHA-256，检查单字段 1900 字节保护、行长度和 NLS 兼容性。超限、异常或缺失立即停止，不放宽阈值。
- 从同一固定版本提取 §1.3 Python 解码器原样运行，传原值文件及独立计算的整文件 SHA-256，核对退出码、摘要和输出。预期 12 列、2 行、2 个不同 TASK_CODE，逐行校验通过。
- 解码器 OK 只证明文件内部校验通过。另在受限目录用独立只读 SELECT 按实际列名取在线原值，用独立于导出块的取值方式逐项比对解码值。可用仓库外辅助程序解析已校验文件，不改变原解码器。按 TASK_CODE 和列名配对，区分 NULL、同名文本、空格、换行及中文，数字精确比较，日期核至秒。记录匹配字段数，预期 24/24，差异仅回传列名和脱敏定位。不得用文件自身重算摘要代替在线比对。
- 导出前后复核定义及配置原值；不同会话不声称共用同一 SCN。若出现并发变化、对账差异或读取不全，报告证据和时点，禁止拼接不同批次、自动重试或直接修脚本。仅评价可读性、完整性及恢复所需信息，实际恢复未演练。

### 4.3 六表观察与依赖补核

- 确认 §3 所列位点表及五张统计表属主、对象及所需字段后，仅执行该节单条 SELECT，保存时间、位点及统计摘要。六表共享该语句的读取时点，独立于配置备份。统计运行中数值可自然变化，历史位点不作断言或恢复目标。无需连接 Kafka。
- 按 §5 补核 DBA_MVIEWS.QUERY 的 LONG 文本，优先使用已列出的只读逐行读取方法，对读取不全项按该节只读方法定向提取完整定义并离线检索。不得在 SQL 中直接对 LONG 执行 UPPER/LIKE。核对配置表、旧五列、BATCH_SIZE、FLUSH_INTERVAL_SECONDS 及相关引用，区分直接命中和同名误匹配。仅保留必要受限证据，回传扫描范围、总数、完整读取数、命中及未核实数。权限不足、READ_FAIL、超长或截断不能计入无依赖。可见范围受限或仍有缺口时明确报告，外部动态依赖保持未知。

## 5. 回传和停止

按 CLAUDE.md §22 给出 AGENT_TASK_RESULT，附同步前与登记完整 SHA、材料 blob、执行时间及身份、各段退出码与成功标识计数、文件清单和摘要、解码统计、在线对账、六表摘要、依赖覆盖率、证据位置与权限、实际未执行项。任一必需检查失败或未完成不得报整体成功，区分已完成部分与阻断原因。确认无数据库写入、无仓库变更，database_write_status 和 zookeeper_write_status 为 NOT_REQUESTED。A48～A64 未执行，A03 仍 BLOCKED。完成后停止等待复审，不自动进入包 A 或包 B。后续变更前仍应核对备份时效及当时基线。
