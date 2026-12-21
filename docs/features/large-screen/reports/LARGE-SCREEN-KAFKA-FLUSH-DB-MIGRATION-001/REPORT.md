# LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001 执行报告

- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001（步骤 2 · 大屏旧统计退役及统一迁移脚本编制，仅离线）
- 材料版本：MIGRATION-001-REPORT-R0-20261221
- 状态：PENDING_APPROVAL（仅审批材料；不构成数据库写入、备份、恢复或服务操作授权）
- 分支：`develop`
- 登记提交：`7cc5d513045d9ff4d07f30d6834865735701ed86`（父提交 `062b6985bb0c099815fb5ae28d917cb61c40f151`）
- 同步结果：快进/核对到登记提交，无分叉、无覆盖；既有 `.claude/settings.local.json` 修改保留且未读取、未修改、未暂存
- 本会话边界：未连接任何数据库、Kafka、ZooKeeper；未运行任何 SQL、迁移、备份、恢复演练、服务操作或构建联调；未 Commit、未 Push、未 `git add`
- A03 仍 BLOCKED；A48～A64 仍 NOT_RUN；开发库与生产库执行均为 PENDING_APPROVAL

## 1. 依据

- 项目基线：`docs/baseline/` 六份正式项目级基线（PROJECT / ENVIRONMENT / ARCHITECTURE / DEVELOPMENT_RULES / PROJECT_STATUS / DOMAIN_GLOSSARY）及开发流程 §12.3、§20.4、§21.5、功能索引。
- 功能基线：[大屏 README](../../README.md)、R40～R46（[REQUIREMENTS](../../REQUIREMENTS.md#flush-requirements)）、A48～A64（[ACCEPTANCE](../../ACCEPTANCE.md#flush-acceptance)）、[DESIGN](../../DESIGN.md#timed-flush-design)、[DATABASE](../../DATABASE.md#timed-flush-database)。
- 前序只读核查：`LARGE-SCREEN-KAFKA-FLUSH-LEGACY-AUDIT-001`（提示词见 `../../prompts/LARGE-SCREEN-KAFKA-FLUSH-LEGACY-AUDIT-001.md`；核查结论当时直接回传，未在仓库单独建报告目录；本报告沿用其脱敏事实与表结构基线，执行前仍须在线复核）。
- 备份方法：`../LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/BACKUP-VERIFY-RECOVERY.md`（2026-12-18 开发配置备份与 token 无损导出/核验方法）。
- 任务提示词：`docs/features/large-screen/prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001.md`。
- 本轮未修改 API、UI、业务代码、正式基线或其他文件。

## 2. 交付件（仅工作区新增，未暂存/未提交）

| 文件 | 说明 | SHA-256 |
|---|---|---|
| [DEV-MIGRATION.sql](DEV-MIGRATION.sql) | 开发库 Oracle 19c 分阶段迁移脚本（DEV 目标硬限定，B1～B9 + 定向清理 + 最终核验） | `a69c33c07384861e1a1a3b69f915f8485b8716f5f6a4140a794e27881add0fbb` |
| [PRODUCTION-MIGRATION.sql](PRODUCTION-MIGRATION.sql) | 生产独立人工执行脚本（无默认目标/无开发回退/全参数化与确认标志） | `98fdd8c5e12c3004fec236e81277521051dc7e2672c70004cd5449c33cf7f19a` |
| [VERIFY.sql](VERIFY.sql) | 迁移前/迁移后只读核验（PRE/POST 双模式，按模式分支且不依赖另一阶段对象） | `da575f0722149e1e68465f3d753bedbd58cf51f1d84192fd4a47ef9caab10f7f` |
| [BACKUP-RECOVERY.md](BACKUP-RECOVERY.md) | 分环境备份提取、完整性/可恢复性核验、失败阶段处置与恢复步骤、可审查 SQL | `d58bc0771778507e27938a0332d34368f9660e7d07bac7a4000bfcd26b1684df` |
| REPORT.md | 本报告 | 回传时提供 |

## 3. 影响对象与行数

### 3.1 开发库（DEV，目标仅 `192.168.174.65:1521/prod.enmotech.com`、CDC、实例/容器 prod、DB_NAME PROD）

| 对象 | 迁移前（执行前脚本集中复核） | 迁移后目标 |
|---|---|---|
| `CDC_STATS_TASK_CONFIG` | 12 列（含旧五列与 `BATCH_SIZE NUMBER(10,0) NOT NULL DEFAULT 200000`）、19 约束、2 行（Kafka 1000/启用，旧任务 100000/启用） | 8 列、7 约束、1 行；`BATCH_SIZE NUMBER(9,0)` 可空 DEFAULT 5000 原值保留，`FLUSH_INTERVAL_SECONDS NUMBER(9,0)` 可空 DEFAULT 60 存量行 60；保留 Kafka 行任务名/开关/批量/审计值；删除旧配置 `LARGE_SCREEN_STATS` 1 行 |
| 五张共享统计表 | 旧任务行逐表预期 0，Kafka 行仅只读基线 | 旧任务行核实为 0 后跳过删除（非零即停）；Kafka 行迁移前后逐键逐值+行指纹比对不变 |
| `CDC_STATS_WATERMARK` | 8 列、10 约束、主键唯一索引、0 行 | 核实专属、无依赖、已备份且仍为空后 DROP 1 表 |
| `CDC_STATS_KAFKA_OFFSET` | 6 列、主键 `TASK_CODE,TOPIC_NAME,PARTITION_ID` | 只读逐键逐值+行指纹比对不变 |
| 受保护对象 | `CDC_TOPIC_OFFSET`、`CDC_LOG_CORRECT`、`CDC_LOG_ERROR`、`CDC_STATS_KAFKA_OFFSET` | 仅验证存在与结构不变，不改动 |

### 3.2 生产库（PROD，目标由负责人另行批准并逐项输入）

- 脚本不内置端点、实例、库名、服务名、Schema/属主或开发回退；所有对象属主来自执行参数并通过 `EXPECTED_TABLE_OWNER = EXPECTED_CURRENT_SCHEMA` 等校验。
- 影响量以执行时输入的独立核准清单为准：`EXPECTED_CONFIG_ROWS_BEFORE=1+EXPECTED_OLD_CONFIG_ROWS`、旧配置行仅允许 0/1、五张共享表逐表 `EXPECTED_OLD_*_ROWS`、`EXPECTED_WATERMARK_ROWS`；任一与现场不符在首次写入前失败停止。
- 共享表旧任务行或水位表非零时，须先完成逐键全列数据备份、核验与明确删除授权（对应 `CONFIRM_*` 标志必须 YES）；否则仅核实后跳过。
- 删除仅限：配置表 `TASK_CODE = 'LARGE_SCREEN_STATS'` 一行（授权且清单为 1）、五张共享表同任务键精确行（授权且清单非零，逐表断言影响行数）、水位表整表（专属/无依赖/备份核验/授权后）。不级联、不清空共享表、不扩大范围。

## 4. 执行顺序（DEV 与 PROD 一致）

1. SQL*Plus 独立新会话；加载环境；按批准端点连接；`SPOOL` 记录日志；`@` 执行对应迁移脚本；逐项输入参数与确认标志。
2. 脚本校验输入（PROD）/前提确认（DEV）；身份/版本前缀/PRIMARY/READ WRITE/容器/Schema 复核；配置表状态分类（12 列初始态 / 8 列最终态 / 其他部分完成即失败）。
3. 首次写入前集中预检：配置表结构/约束/行数/任务键/精度/保留值/依赖/源码扫描；五表结构与旧任务行清单/未知任务行/Kafka 与 offset 快照；水位表结构/行数/专属与依赖；受保护对象；身份复核。
4. 配置表 DDL（DDL 隐式提交，逐步打印 `DDL_COMMITTED_IMPLICITLY` 并断言）：
   - B1 删除 `CK_CDC_STATS_CFG_BATCH`；
   - B2 新增临时列 `BATCH_SIZE_NEW NUMBER(9,0)`；
   - B3 复制原 `BATCH_SIZE`、逐值核对、断言影响行数后显式 `COMMIT`（`DML_COMMIT action=COPY_BATCH_SIZE`）；
   - B4 删除旧 `BATCH_SIZE`；B5 临时列重命名为 `BATCH_SIZE`；
   - B6 设置 DEFAULT 5000 与新注释；B7 新增 `FLUSH_INTERVAL_SECONDS NUMBER(9,0) DEFAULT 60` 与新注释并断言存量行 60；
   - B8 删除 5 个旧命名 CHECK；B9 删除旧五列并复核最终 8 列/7 约束/保留值与 60。
5. 定向清理：
   - CLEANUP_PRECHECK（重新核验身份、配置表、五表清单/未知行、Kafka/offset 逐键不变、水位表可退役）；
   - C1 删除旧配置行（PROD 仅在清单为 1 且获授权时；断言影响行数 1、行数/任务键/保留值后显式 `COMMIT`；否则核实后跳过）；
   - C2 共享表旧任务行（DEV 核实 0 跳过；PROD 清单非零时逐表前置核对、未知行检查、限定 `TASK_CODE` 删除、断言 `SQL%ROWCOUNT`、提交前复核、显式 `COMMIT` 后复核；清单为 0 跳过）；
   - C3 复核水位表可退役后 `DROP TABLE` 并确认对象不存在。
6. 最终核验：身份；配置表最终结构/约束/行数/任务键/保留值/60；五表结构与依赖、旧任务行 0、未知行 0、Kafka 行与 offset 逐键逐值/指纹与迁移前一致；水位表不存在；受保护对象存在；源码扫描；输出 `MIGRATION_001_*_IMPACT` 与 `STATE=MIGRATED`。
7. 退出判定：退出码 0 + 日志无 `ORA-`/`PLS-`/`SP2-` + 唯一成功标识 `MIGRATION_001_DEV_SUCCESS_MARKER` 或 `MIGRATION_001_PROD_SUCCESS_MARKER` 恰好一次；或完整目标状态复核通过输出 `STATE=ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES`（不重置运维值）。

## 5. 风险

1. DDL 隐式提交且失败不可回滚；B1～B9/C1～C3 任一步中断会留下中间态（临时列残留、旧列部分删除、已删行/表），必须停止并按 `BACKUP-RECOVERY.md` 人工恢复，禁止盲重试。
2. 最终列物理顺序与基线不同（重命名/新增导致），脚本按列集合与定义校验而非列顺序；下游不得依赖列顺序。
3. `BATCH_SIZE` 缩精度依赖前置逐行范围校验（`-999999999..999999999` 且为整数）；现值为 1000/100000 均安全，但生产漂移超范围即停止。
4. 可空且不设范围 CHECK（按基线），越界由新代码运行时回退值处理；不得用 Java 兜底值回写覆盖原配置。
5. 当前旧实体仍引用旧五列，**新代码改造完成前不得执行迁移**；脚本以确认标志强制该前提。
6. 依赖检查基于 `DBA_DEPENDENCIES`/`DBA_SOURCE`/调度/同义词/授权/物化视图等；动态 SQL 字符串拼接或外部非数据库调用方无法被完全覆盖，需执行前人工确认停旧实例与无并发写入。
7. 需要执行账号可读 `V$DATABASE`、`V$INSTANCE`、`DBA_*` 视图；权限不足即失败停止，不得绕过。
8. PROD 参数清单与备份时效是关键风险点；清单错误/漂移在首次写入前停止，但误授权删除范围无法由脚本发现，需审批人复核。
9. 水位表退役后旧程序重启可能重新扫描或重算；回退需按备份重建并评估旧任务开关。
10. 本轮所有结论来自离线静态检查与推演，**未在 Oracle 实测**；首次真实执行前必须按批准窗口完成预检与核验。

## 6. 审批点

1. 开发库迁移执行、生产库迁移执行：分别单独审批（当前均为 PENDING_APPROVAL）。
2. 备份/新导出：只读查询按数据库访问规则执行；原始数据落受控目录并管理访问。
3. 恢复/回退写操作（DDL/DML/重建表与约束/回填）：单独审批，不得沿用迁移授权。
4. 服务停止/启动：单独审批。
5. 任何材料发布、Git 暂存/提交/推送：另行明确授权。

## 7. 执行说明

- 迁移前：按 `BACKUP-RECOVERY.md` 完成备份与核验；先运行 `VERIFY.sql` 并输入 `VERIFY_MODE=PRE` 及身份/期望行数参数，输出 `MIGRATION_001_VERIFY_PRE_PASS_MARKER` 后才进入迁移窗口。
- 迁移执行：DEV 按批准连接与 `DEV-MIGRATION.sql`；PROD 按另行批准端点/参数与 `PRODUCTION-MIGRATION.sql`；必须独立新会话、`SPOOL` 日志、记录退出码与阶段；失败立即停止，不重跑。
- 迁移后（启动前）：再次运行 `VERIFY.sql`（`VERIFY_MODE=POST`，旧配置/五表旧任务/水位期望全 0），输出 `MIGRATION_001_VERIFY_POST_PASS_MARKER`。
- 上线前提：新代码改造完成（旧实体不再引用旧五列）；配置表目标结构就绪；停旧实例且无并发写入；迁移前后 Kafka 五表与 offset 逐键逐值一致；未改动 `CDC_TOPIC_OFFSET`、日志表、无关作业、视图或隔离资源。
- 启动后只读续读验证（需单独批准启动）：检查新程序启动日志无报错、成功读取 Kafka 任务配置（批量/写入间隔按新语义生效）；对五张共享表与 `CDC_STATS_KAFKA_OFFSET` 做只读查询确认 Kafka 任务行继续更新、offset 正常推进且无旧任务 `LARGE_SCREEN_STATS` 新写入；通过大屏既有只读查询/接口验证统计结果连续、无重复或倒退；检查 `CDC_STATS_TASK_CONFIG` 仅 Kafka 一行且运维值未被迁移重置。
- 本阶段停止点：仅保留工作区成果，不暂存、不 Commit、不 Push，等待复审与单独发布授权。

## 8. 离线检查结果

以下均为离线静态检查结论，**不是 Oracle 实测**。

### 8.1 文件与结构

- 五件一致：`c_table`/`c_kafka`/`c_old`/`c_wm`/`c_pk_name`/表注释/`BATCH_SIZE` 注释/`FLUSH_INTERVAL_SECONDS` 注释/初始 12 列序列/水位 8 列序列在三份脚本中逐字一致；五张共享表清单与顺序一致；成功/通过标识互不重复。
- 脚本结构：三份 SQL 均为单个顶层 `DECLARE ... BEGIN ... END; /` 块，结尾 `EXIT 0`；`WHENEVER OSERROR EXIT 2 ROLLBACK` / `WHENEVER SQLERROR EXIT 3 ROLLBACK`（迁移）或 `EXIT 2`/`EXIT 3`（VERIFY）。
- 变量与分支：所有 `ACCEPT` 变量与 `&VAR` 引用一一对应；`&_CONNECT_IDENTIFIER` 为 SQL*Plus 内置连接标识变量；无未定义替换变量；三份脚本引用的全局 `v_*` 均在各自 DECLARE 中声明；DEV/PROD 状态分类分支为初始 12 列→迁移、最终 8 列→完整目标只读复核、其余→失败停止。
- 常量隔离：PROD 与 VERIFY 无开发端点、无 `CDC`/`PROD` 字面默认、无 `MIGRATION-001-DEV`/`_DEV_` 标识、无开发固定行数检查；DEV 仅硬限定开发目标并显式校验 `192.168.174.65:1521/PROD.ENMOTECH.COM` 规范化值。
- VERIFY 只读：全文件扫描无 `INSERT`/`UPDATE`/`DELETE`/`MERGE`/DDL/`COMMIT`/`ROLLBACK`；动态 SQL 全部为 `SELECT COUNT(*)`/只读字典或表读取；POST 路径不访问旧五列或水位表数据（仅字典不存在性检查），PRE 路径不依赖 `FLUSH_INTERVAL_SECONDS`/`BATCH_SIZE_NEW` 或已删水位表；所有表列访问经字典/动态 SQL，不会因另一阶段对象缺失而编译失败。
- 空白与敏感信息：四份交付件尾部空白 0 行、CRLF 0 行、Tab 0 行、均以换行结束；无凭据、连接串密码、原始数据或受限证据；未修改 `.claude/settings.local.json`；`git status --short` 仅显示既有 `.claude/settings.local.json` 修改与本任务未跟踪目录，未暂存。
- 离线修订记录：删除 DEV/PROD B2 冗余静态计数查询（保留动态可见列数断言）；影响输出标签修正为 `shared_kafka_tables_compared`；DEV 增加显式 C2 共享表旧行核实跳过阶段并与 C3 水位表退役编号对齐；`BACKUP-RECOVERY.md` 将示例 Schema 统一为 `&OWNER.` 占位并加占位说明。

### 8.2 场景静态推演（逐项结论，均非 Oracle 实测）

| 场景 | 预期行为（静态推演） | 结论 |
|---|---|---|
| 正常执行 | 预检全部通过；B1→B9 隐式提交逐步断言；C1/C2/C3 按清单与授权执行并显式提交；最终核验通过；退出码 0；唯一成功标识恰好一次 | 逻辑闭合 |
| 错库/错身份 | PROD 任一身份/端点/库/实例/服务/容器/用户/Schema/属主/版本前缀不符即 `validate_inputs` 或 `verify_identity` 失败，首次写入前退出非零；DEV 硬校验开发端点与身份 | 首次写入前阻断 |
| 备份缺失/未确认 | DEV 任一前提标志非 YES 即失败；PROD 旧配置/旧行/水位有行时对应备份与授权标志必须 YES，否则失败；`assert_watermark_droppable`/共享表清单在写前核对 | 首次写入前阻断 |
| 数据漂移 | 配置行数/任务键/精度/保留值、五表旧任务行数 vs 清单、未知任务行、水位行数 vs 清单、Kafka/offset 前后对比任一不符均抛 `ORA-20001` 停止；C1/C2 删除后 `SQL%ROWCOUNT` 断言 | 漂移即停，不自动续删 |
| 精度溢出 | `assert_batch_precision_fit` 在首次写入前检查 NULL/非整数/超出 `NUMBER(9,0)` 范围；B3 复制后再检查临时列整数/范围；不满足即停，禁止缩精度 | 写前阻断 |
| 部分完成 | 若中断后处于部分结构（如 13 列/临时列残留/旧列未删），状态分类落入失败分支并提示按恢复文档人工处置；不会误走 NOOP 或自动续删；重跑不会自动清理 | 安全停止 |
| 重复运行 | 已完成目标状态时状态分类为 FINAL，走只读完整复核并输出 `ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES`，不重置运维值；若部分完成则失败停止 | 幂等只读或停止 |
| 恢复/回退 | `BACKUP-RECOVERY.md` 按 B1～B9/C1～C3/最终失败给出特征、已完成副作用与最小恢复顺序；回退旧程序需先冻结备份当前现场、结构恢复（临时列恢复原精度/默认/NOT NULL与原 CHECK）、按备份恢复行、重建水位表，禁止恢复过期快照/回拨位点/覆盖 Kafka 新数据；恢复写操作单独审批 | 有据可循，需审批执行 |

### 8.3 影响范围核对

- 仅修改配置表结构与指定行、删除已授权且满足条件的旧共享行、退役水位表；受保护对象仅存在性与结构核查；`CDC_TOPIC_OFFSET`、日志表、无关作业、视图、隔离 Schema 资源不进入任何 DDL/DML。
- DEV 固定影响：配置表 12→8 列、19→7 约束、2→1 行；共享表旧行 0 跳过；水位表 0 行退役 1 表；Kafka 行/offset 只读比对。

## 9. 未验证项与待实测

1. 未连接 Oracle，未执行任何脚本；PL/SQL 编译、数据字典实际可见性/权限（`V$DATABASE`、`V$INSTANCE`、`DBA_*`）、在线元数据与 12-18 备份一致性、当前水位表仍为空、五表旧任务行仍为 0、Kafka 行/offset 实际值、`DBA_SOURCE` 扫描结果均需在批准执行前实测核验。
2. 生产环境的实际身份/参数、对象与行数清单、备份与授权材料尚未提供，待负责人另行批准与准备。
3. 备份导出/解码工具链的实际运行与受控目录落地未演练；恢复 SQL 未执行。
4. 新代码改造完成后需复核其不再引用旧五列，并在批准启动后做只读续读验证。
5. 服务启停、外部访问 URL 与浏览器验收不属于本轮范围，未执行。

## 10. 待授权与停止点

- 待发布文件：本目录下 `DEV-MIGRATION.sql`、`PRODUCTION-MIGRATION.sql`、`VERIFY.sql`、`BACKUP-RECOVERY.md`、`REPORT.md`（仅工作区新增，未暂存、未提交、未推送）。
- 待授权事项：材料发布/Git 暂存提交推送；开发库/生产库迁移窗口与写入执行；备份新增导出；恢复写操作；服务启停。
- 停止点：素材已完成并停留在工作区，等待复审与单独发布授权；不进入代码改造或真实执行。A03 仍 BLOCKED，A48～A64 仍 NOT_RUN。
