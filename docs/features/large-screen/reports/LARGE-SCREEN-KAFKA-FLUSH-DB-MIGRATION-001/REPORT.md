# LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001 执行报告（R1 修订）

- 任务：LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1（步骤 2 · 统一迁移材料离线修订）
- 材料版本：MIGRATION-001-REPORT-R1-20261221
- 状态：PENDING_APPROVAL（仅审批材料；不构成数据库写入、备份、恢复或服务操作授权）
- 分支：`develop`
- 登记提交：`d21ba8b48cae562b310984e7d60f9eb09e5a30e7`（父提交 `0715071900cddaf76e786fcb9b3563eb665fdfb4`，即初版 R0 提交，已由 Git 历史保留）
- 同步与工作区：已按授权 `git fetch origin` 并快进核对到登记提交，无分叉、无覆盖；既有 `.claude/settings.local.json` 个人修改保留，未读取、未修改、未暂存
- 本会话边界：未连接任何数据库、Kafka、ZooKeeper；未运行任何 SQL、迁移、备份、恢复演练、服务操作或构建联调；未 `git add`/Commit/Push；未修改 README 或新增仓库文件
- A03 仍 BLOCKED；A48～A64 仍 NOT_RUN；开发库与生产库执行均为 PENDING_APPROVAL

## 1. 依据

- 项目基线：`docs/baseline/` 六份正式项目级基线（PROJECT / ENVIRONMENT / ARCHITECTURE / DEVELOPMENT_RULES / PROJECT_STATUS / DOMAIN_GLOSSARY）及开发流程 §12.3、§20.4、§21.5、功能索引。
- 功能基线：[大屏 README](../../README.md)、R40～R46（[REQUIREMENTS](../../REQUIREMENTS.md#flush-requirements)）、A48～A64（[ACCEPTANCE](../../ACCEPTANCE.md#flush-acceptance)）、[DESIGN](../../DESIGN.md#timed-flush-design)、[DATABASE](../../DATABASE.md#timed-flush-database)。
- 前序核查：`LARGE-SCREEN-KAFKA-FLUSH-LEGACY-AUDIT-001`（脱敏事实与表结构基线，执行前仍须在线复核）；2026-12-18 开发配置备份与 token 无损导出方法（`../LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001/BACKUP-VERIFY-RECOVERY.md`）。
- 修订依据：初版 R0 材料（提交 `0715071`）复审结论 CHANGES_REQUIRED、禁止执行；正式提示词 `docs/features/large-screen/prompts/LARGE-SCREEN-KAFKA-FLUSH-DB-MIGRATION-001-R1.md`。原 A/B 方案不再使用。
- 初版三份 SQL 基线行数：DEV 2338、PROD 2649、VERIFY 1780（`git show 0715071:... | wc -l` 复核）。

## 2. 交付件（仅修改工作区既有五份，未暂存/未提交）

| 文件 | 说明 | SHA-256 |
|---|---|---|
| [DEV-MIGRATION.sql](DEV-MIGRATION.sql) | 开发库 R1 精简迁移脚本（硬限定开发目标，预检→配置 DDL→定向清理→最终核对） | `c6886f0cc84a0ec038cce7981069c256462a52f2bfaf607db8c3fa1dda1e1f81` |
| [PRODUCTION-MIGRATION.sql](PRODUCTION-MIGRATION.sql) | 生产 R1 精简人工执行脚本（无默认目标，全参数化校验与确认） | `f920bf1a66ea3e273e554b6d8e2c9f9743237990782d0928f74eff328996bd83` |
| [VERIFY.sql](VERIFY.sql) | R1 只读独立复核脚本（PRE / POST_FIRST / RECHECK 三模式） | `7b6175159d9a3428b590ba24b82d4ea1aa246ccd5322e7d5b7815bb316e5dbcc` |
| [BACKUP-RECOVERY.md](BACKUP-RECOVERY.md) | R1 备份提取、SQL*Plus 变量与成功判定、有序无损快照离线比对、失败阶段恢复 | `3b5d8c9baaaf4b3beabbe80a36349aafbe70ba75e1e18e7ffaa8a1b187f8741d` |
| REPORT.md | 本报告 | 回传时提供 |

## 3. 精简对比

| 文件 | R0 行数 | R1 行数 | 减少 | 降幅 |
|---|---:|---:|---:|---:|
| DEV-MIGRATION.sql | 2338 | 1294 | 1044 | 44.7% |
| PRODUCTION-MIGRATION.sql | 2649 | 1606 | 1043 | 39.4% |
| VERIFY.sql | 1780 | 1385 | 395 | 22.2% |
| **三份 SQL 合计** | **6767** | **4285** | **2482** | **36.7%** |
| BACKUP-RECOVERY.md | 279 | 338 | +59 | 因 R1 必需的操作说明（变量、成功判定、快照离线比对、R1 恢复阶段）增加 |
| REPORT.md | 144 | 本文件 | — | 重写 |

- 精简方式：删除/合并重复逻辑，不靠压行、不删除必要注释或省略必要检查。三份 SQL 结构均为“环境与前置检查 → 配置迁移 → 定向清理 → 结果核对”，DBA 可顺序阅读。
- 删除或合并的逻辑：
  1. 取消三份脚本各自重复实现的通用元数据遍历框架，改为每脚本仅针对实际对象的最小定向断言（对象、列签名、主键、唯一索引、必需命名 CHECK 子集、NOT NULL、无触发器、规定注释）；取消逐字匹配无关注释与无关约束总数硬编码（DEV 471/502，PROD 684/715，VERIFY 815/846）。
  2. 依赖/源码/调度核查集中到变更前一次：`check_deps_once`（DEV 567，PROD 780，VERIFY 921 仅 PRE），取消各阶段重复全库扫描；以“首次写入前必须通过 + 写后对象未变”替代 FINAL 重复扫描。
  3. 共享表/offset 快照与比较收敛为“写前一次 + 最终一次”（DEV 1042-1069、1261-1265；PROD 1282-1297、1519-1523；VERIFY 1168/1187 每模式一次），取消分阶段重复扫描；离线逐键逐值比较由 VERIFY 有序无损快照承担。
  4. 删除 C1 删除后仍读取旧行的校验过程调用（R0 DEV 2180 / PROD 2476 的 `assert_config_preserved_equal`），替换为删除后不读旧行的断言（见 §4.1）。
  5. 输入校验与确认判断收敛为集中 helper（见 §4.2）；水位归属检查改为固定动态 SQL 逐项校验（见 §4.3）。
- 保留检查的具体位置（三项必修检查均保留）：
  - 身份/错库：DEV 418；PROD `validate_inputs` 281 + `verify_identity` 615；VERIFY 746。
  - 初始/最终结构：DEV 471/502；PROD 684/715；VERIFY 815/846。
  - 依赖：DEV 567；PROD 780；VERIFY 921。
  - 共享表归属/未知任务：DEV 807；PROD 1057；VERIFY 1079。
  - 配置任务键/行数：DEV 870；PROD 1086；VERIFY 1101。
  - 批量精度适配：DEV 891；PROD 1107；VERIFY 1122（仅 PRE）。
  - 写入间隔 60：DEV 902；PROD 1118；VERIFY 1133。
  - 水位表逐键/行数：DEV 911；PROD 1127；VERIFY 1142。
  - 删除后与最终：DEV 1214-1275；PROD 1450-1531；VERIFY 1310-1365。
- 原 A/B 方案及三份旧脚本中的重复框架不再保留；材料统一为上述五份。

## 4. 五项必修修复定位

### 4.1 删除后校验

- 修正位置：DEV 1214-1239（`C1_DELETE_OLD_CONFIG_ROW`）；PROD 1450-1489（有旧行分支与零旧行合法跳过分支）。
- 删除前核对：C1 前先 `check_config_keys('CLEANUP', ...)`、`assert_preserved*`、`assert_flush_60`、共享归属与水位核对；删除前单独断言旧行数量、`cfg_line(c_old) = v_old_base`、`cfg_line(c_kafka) = v_kafka_base`。
- 删除后：仅断言旧行 0、Kafka 行恰好 1、全表行数 1、Kafka 保留字段等于迁移前基准、间隔 60；`COMMIT` 后同样断言，不再读取旧行。
- 调用链推演（静态）：
  - DEV 旧行存在：PRECHECK 建立 `v_kafka_base`/`v_old_base`（1029-1040）→ B1～B9 迁移后 CLEANUP 复核（1206-1212）→ C1 删除前核对原值（1216-1219）→ DELETE 断言 1 行（1220-1221）→ 删除后断言（1223-1230）→ COMMIT 后断言（1231-1238）→ C2 核实旧共享行为 0 跳过（1241-1243）→ C3 删水位表（1245-1254）→ FINAL 结构与保留字段/间隔/共享快照/offset/受保护对象核对（1256-1273）。
  - PROD 旧行存在（清单 `EXPECTED_OLD_CONFIG_ROWS=1`）：PRECHECK 保存 `v_kafka_base`/`v_old_base`（1272-1280）→ B1～B9 → CLEANUP 复核（1442-1448）→ C1 删除前核对（1450-1457）→ DELETE 断言 1 行（1458-1459）→ 删除后断言（1461-1468）→ COMMIT 后断言（1469-1479）→ C2 逐表（清单为 0 的合法跳过，非零需授权并核对基准）→ C3 → FINAL（1509-1531）。
  - PROD 原本无旧行（`EXPECTED_OLD_CONFIG_ROWS=0`）：`validate_inputs` 强制 `CONFIG_ROWS_BEFORE=1`；PRECHECK `check_config_keys('PRECHECK',0)` 通过且不读取 `v_old_base`（1273-1275 条件跳过）；C1 走合法跳过分支（1480-1489）：断言旧行 0、总行数 1、Kafka 保留字段与基准一致、间隔 60，输出 `OLD_CONFIG_DELETE_SKIPPED rows=0 expected_old_config_rows=0`；随后 C2/C3/FINAL 仍完整执行。
- 编译安全：删除后断言只引用跨结构共享列（TASK_CODE/TASK_NAME/ENABLED/BATCH_SIZE/CREATE_TIME/UPDATE_TIME/UPDATED_BY）与固定字面量动态 SQL 的 `FLUSH_INTERVAL_SECONDS`/水位表检查，不引用已删除的旧五列或已删水位表列。

### 4.2 空确认与输入约束

- 拒绝 NULL/空串/空白/非法输入：DEV `req_yes`（177）逐项要求明确 `YES`（`CONFIRM_*` 全部 YES）；PROD `req_yes`（250）/`req_yes_or_na`（259）与 `validate_inputs`（281-376）：所有身份/清单先 TRIM 并正则校验，计数经 `parse_count` 仅接受 0-999999999；有数据行时对应备份/删除确认必须 YES，仅零行分支允许 NA；窗口 ID、连接标识、库/实例/服务/容器/用户/Schema/属主/版本前缀全部白名单校验；`EXPECTED_TABLE_OWNER = EXPECTED_CURRENT_SCHEMA`。
- VERIFY 输入校验：`check_clean`（222）拒绝 NULL、空白、首尾空白、单引号、换行、回车、制表符；`check_token`（237）、`parse_count`（246）、`norm_batch`（282，拒绝 NA/`<NULL>` 且限制 `NUMBER(9,0)` 范围）、`norm_datetime`（299，往返格式校验）、`norm_enabled`（321）、`norm_text`（330）、`norm_updated_by`（342，仅允许 `<NULL>` 哨兵映射为 NULL）、`valid_snapshot_ref`（359，相对路径白名单、禁前导 `/`、`..`、`//`、尾 `/`、`NA`）；PRE 确认必须 NA、POST_FIRST 必须 YES、RECHECK 为 YES/NA 且与引用一致；`req_na`（275）要求精确 NA。
- NULL 语义：配置/共享表未知任务与空键使用 `TASK_CODE IS NULL OR TASK_CODE NOT IN (...)`，水位空键使用 `TASK_CODE IS NULL OR TRIM(TASK_CODE) IS NULL`（DEV 818-850、879、922；PROD 920-948、1095、1135-1139；VERIFY 1042-1044、1148-1152），避免 `NOT IN` 对 NULL 返回 UNKNOWN 而漏检。
- 不把未经约束的替换文本拼入可执行语句：所有 `EXECUTE IMMEDIATE` 均为固定字面量或脚本内固定字面量常量（DEV 905/917/1095/1100/1116，PROD 1121/1133/1326/1332/1348/1539，VERIFY 1136/1148/1345），不含任何 `&VAR`、属主或用户输入拼接；替换变量仅经 ACCEPT 后作为字面值进入静态 PL/SQL 声明，先校验（或确认 YES/NA）再参与判断，文档明确禁止输入单引号/换行；未满足前提均在首次写入前 `fail`（`ORA-20001`）并退出非零。

### 4.3 水位表归属

- 修正位置：DEV `check_watermark_rows` 911（调用：PRECHECK 1068、CLEANUP 1212、PRE_DROP 1247）；PROD 1127（调用：PRECHECK 1300、CLEANUP 1448、PRE_DROP 1501）；VERIFY 1142（PRE）。
- 检查内容（固定字面量动态 SELECT）：空任务键、未知/混入任务（非 `LARGE_SCREEN_STATS`）、非法 `LOG_TYPE`（非 CORRECT/ERROR）、实际行数等于核准清单；即使总数一致，混入其他任务仍计数并失败。
- 归属与授权：PROD 非空水位须 `CONFIRM_WATERMARK_BACKUP_VERIFIED=YES`、`CONFIRM_WATERMARK_DATA_BACKUP_VERIFIED=YES`、`CONFIRM_WATERMARK_DROP_AUTHORIZED=YES`，且 `assert_watermark_shape` 校验 8 列/主键/唯一索引/3 个 CHECK/NOT NULL/无触发器/无隐藏列；DEV 只允许空表（`v_wm_rows := 0`），非零即停。禁止清空共享表、级联、变更 Kafka 数据；五张共享表旧任务行 DEV 期望 0，非零即停（DEV 807/`v_zero_counts`）；PROD 共享表旧行清单与授权标志匹配，C2 逐表断言未知行 0、旧行等于清单、Kafka 行数与停服基准一致、影响行数等于清单（PROD 1175-1262）。
- 动态 SQL 原因：水位表在 C3 删除后，FINAL/NOOP 不再访问其列；初始状态尚无 FLUSH 列，`assert_flush_60`/`check_watermark_rows` 用固定字面量动态 SQL 保证初始 12 列、最终 8 列与已删水位表三种状态均可编译。

### 4.4 SQL*Plus 变量

- `BACKUP-RECOVERY.md` §2.1：默认 `SET DEFINE ON`、`SET CONCAT '.'` 下统一使用 `&OWNER..表名`（展开为 `属主.表名`），撤回 R0 的 `&OWNER.表名` 错误写法（会粘连为 `属主表名`）；给出 `ACCEPT OWNER` 定义与 `SELECT '&OWNER..CDC_STATS_WATERMARK' FROM dual` 展开验证示例。备份提取、水位查询、重建 SQL 与注释示例全部改为 `&OWNER..`（43、48-49、145、155、163、196、208、215-219、293-319 等）。
- `BACKUP-RECOVERY.md` §2.2：替换变量（ACCEPT/DEFINE 文本替换）与绑定变量（`VARIABLE`/`EXEC`/`:name` 谓词值，SP2-0552 未声明即报错）输入方式与边界分别说明，二者不得混写。
- `BACKUP-RECOVERY.md` §2.3：成功判定不能只看退出码：须独立新会话、退出码 0、日志无 `ORA-`/`PLS-`/`SP2-` 且无 `Enter value for` 误提示（SP2- 客户端错误不被 WHENEVER 捕获）、唯一成功/通过标识恰好一次、SCOPE 行与 POST_FIRST 基准/外部快照证据齐备；迁移脚本 UNIQUE 标识为 `MIGRATION_001_DEV_SUCCESS_MARKER` / `MIGRATION_001_PROD_SUCCESS_MARKER`，VERIFY 三模式各有独立标识。
- 脚本内 `&` 变量扫描：全部由本脚本 `ACCEPT` 定义（`&_CONNECT_IDENTIFIER` 为 SQL*Plus 内置连接标识），无未定义替换变量；未出现 `&OWNER.` 单点写法。

### 4.5 验证判定

- 三模式区分（VERIFY）：`PRE`（仅只读迁移前状态与快照，不证明迁移成功；输出 `PRE_SCOPE=READ_ONLY_PRE_MIGRATION_STATE_ONLY_NO_WRITE_NO_MIGRATION_PROOF` 与 `MIGRATION_001_VERIFY_PRE_OK_MARKER`）；`POST_FIRST`（首次迁移后，必须将实际 Kafka 保留字段与独立核准的迁移前基准逐字段比对，输入 `EXPECTED_KAFKA_*` 构造 `v_base_line`，不等即失败（500-514、1318-1323）；检查间隔 60；要求 `CONFIRM_EXTERNAL_SNAPSHOT_MATCH=YES` 与相对路径引用（460-484、1332-1334））；`RECHECK`（日常只读复核，允许运维调整，不比对基准、不重置值，输出 `RECHECK_NO_RESET=YES BASELINE_COMPARED=NO` 与 `RECHECK_SCOPE=READ_ONLY_STATE_ONLY_VALUES_NOT_COMPARED_NOT_RESET_NO_OVERALL_PASS`（1349-1365））。
- 基准取值：开发库 POST_FIRST 清单强制 `EXPECTED_KAFKA_BATCH_SIZE=1000`、间隔 60；生产以负责人独立核准原值与新增间隔 60 为准（`EXPECTED_KAFKA_*` 六项逐字段对比，`BATCH_SIZE` 经 `norm_batch` 范围/整数校验、时间经 `norm_datetime` 校验、`UPDATED_BY` 支持 `<NULL>` 哨兵）。
- 证明范围：库内只读核验证明当下结构、归属、旧行 0/水位表不存在、间隔 60 与保留字段基准；外部快照离线比对（`BACKUP-RECOVERY.md` §3.4：`SNAPSHOT_EXPORT=YES` 导出有序无损 `SNAP_CONFIG|KAFKA|`/`SNAP_KAFKA|`/`SNAP_OFFSET|` 行，受限目录 `awk` 过滤后 `diff -u` 必须为空，逐键逐值而非总数）证明快照窗口内 Kafka 五表与位点未变。两者缺一不得整体 PASS；`POST_FIRST` 缺少外部快照确认或引用即失败。
- NOOP 复核：DEV 990-1020 / PROD 1532-1561 在完整最终态时仅只读复核并输出 `STATE=ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES`，不重置后续运维值。

## 5. 结构保护与恢复同步

- 最终 8 列（按列名排序签名）：`BATCH_SIZE:NUMBER(9,0) 可空 DEFAULT 5000`、`CREATE_TIME`、`ENABLED`、`FLUSH_INTERVAL_SECONDS:NUMBER(9,0) 可空 DEFAULT 60`、`TASK_CODE`、`TASK_NAME`、`UPDATED_BY`、`UPDATE_TIME`；主键 `PK_CDC_STATS_TASK_CONFIG (TASK_CODE)`；开关约束 `CK_CDC_STATS_CFG_ENABLED`；`BATCH_SIZE`/`FLUSH_INTERVAL_SECONDS` 无范围 CHECK；规定注释逐项校验（DEV 502-566，PROD 715-779）。
- 批量经临时列无损迁移：B1 删 `CK_CDC_STATS_CFG_BATCH`（仅 `BATCH_SIZE` 批量范围）；B2 加 `BATCH_SIZE_NEW NUMBER(9,0)`；B3 复制并显式提交；B4 删旧列；B5 重命名为 `BATCH_SIZE`；B6 默认 5000 与注释；B7 加 `FLUSH_INTERVAL_SECONDS` 默认 60 并断言存量行 60；B8 删 5 个旧命名 CHECK（其中 `CK_CDC_STATS_CFG_BATCHES` 属 `MAX_BATCHES_PER_RUN`，与 B1 的 `CK_CDC_STATS_CFG_BATCH` 区分）；B9 删旧五列。
- 部分 DDL 成功后立即停止并留证：`ddl_step` 捕获失败即 `fail` 并提示此前 DDL 已隐式提交，不自动重试/续删；恢复按 `BACKUP-RECOVERY.md` §5 分阶段（B1 后重加 `BATCH_SIZE` CHECK、B2/B3 后临时列核对与清理、B4/B5 后按备份恢复等），恢复另批单独审批。
- 已同步修正恢复顺序与报告，撤回 R0 不成立结论（POST 无基准整体通过、空确认可阻断、`&OWNER.表名` 可用、删除后仍读取旧行、水位仅核对总数即可退役等）；R1 以本报告与 R1 脚本/恢复文档为准。

## 6. 离线静态验证（合成输入/推演，非 Oracle 实测）

| 场景 | 输入/条件（静态推演） | 预期静态判断 | 实际依据与结论 |
|---|---|---|---|
| 空确认/空白/非法（必修2） | DEV/PROD 任一 `CONFIRM_*` 空、空白、NO、小写 yes、带引号；VERIFY 空/空白/单引号/换行/`<NULL>` 批量/越界计数/`..` 路径 | 首次写入前 `fail`（ORA-20001），不进入 B1/C1/C3 | DEV 177/1276-1290；PROD 250-275/281-376；VERIFY 222-380/389-515；拒绝分支完整 |
| 零行确认 NA 语义（必修2） | PROD `EXPECTED_OLD_CONFIG_ROWS=0` 时 `CONFIRM_OLD_CONFIG_*` 输 NA vs 输 YES；非零时输 NA | 零行分支 YES/NA 合法；非零分支必须 YES，NA 失败 | PROD 250/259/359-370；有行/零行分支匹配 |
| NULL 与 NOT IN 语义（必修2） | 共享表/水位表存在 `TASK_CODE IS NULL` 或空白任务行 | 归入 unknown/empty 计数并失败，不被 NULL 语义漏掉 | DEV 818-850/879；PROD 920-948/1095；VERIFY 1042-1044/1148-1152 显式 `IS NULL` 分支 |
| 删除后不读旧行（必修1） | DEV 旧行存在；PROD 旧行存在分支；PROD 旧行不存在分支 | 删除前核对原值；删除后仅断言旧行 0/Kafka 1/保留字段/60；零旧行走合法跳过 | DEV 1214-1239；PROD 1450-1489；调用链见 §4.1 |
| 水位表归属（必修3） | 水位表空键/未知任务/混入任务（即使总数等于清单）/非法 LOG_TYPE/行数不符；DEV 非空；PROD 非空但缺备份或删除授权 | 分别明确失败；DEV 非空即停；非空须逐键全列备份+校验+专项授权 | DEV 911-945；PROD 1127-1161/346-365；VERIFY 1142-1166；固定字面量动态 SQL 可编译 |
| SQL*Plus 变量（必修4） | 默认 CONCAT `.` 下 `&OWNER..CDC_STATS_WATERMARK` 与错误 `&OWNER.CDC_STATS_WATERMARK` 展开 | 前者为 `属主.表名`；后者粘连为 `属主表名`，已全部修正 | BACKUP-RECOVERY.md 43-64 及全篇 SQL 示例；脚本 `&` 仅 ACCEPT/内置变量 |
| 成功判定（必修4） | 退出码 0 但日志有 ORA-/SP2- 或 `Enter value for`；成功标识缺失/重复 | 均判失败；仅退出码 0+无错+标识唯一+SCOPE/证据齐备才通过 | 三脚本 WHENEVER 头、marker 行；BACKUP-RECOVERY.md §2.3 |
| 验证三模式（必修5） | PRE 输入基准值；POST_FIRST 输入错误批量/名称/时间/`UPDATED_BY` 或未确认快照；RECHECK 值已被运维调整 | PRE 只读；POST_FIRST 基准不等/缺证据即失败（开发必须批量 1000）；RECHECK 不比对不重置不整体 PASS | VERIFY 460-515/1310-1336/1337-1365；BACKUP-RECOVERY.md §3.4 |
| 错库/错身份 | 任一端点/库名/实例/服务/容器/用户/Schema/属主/版本前缀不符；DEV 非开发连接 | 首次写入前失败退出非零 | DEV 418-470/1278-1279；PROD 281-322/615-683；VERIFY 389-420/746-814 |
| 数据漂移 | 配置行数/任务键/批量精度/保留值；五表旧行与清单不符；未知任务行；水位行不符；Kafka/offset 前后不一致 | 写前或最终 `fail` 停止；删除影响行数不符即失败并回滚未提交 DML | DEV 807-946/1216-1239/1256-1273；PROD 1057-1262/1450-1531；VERIFY 1079-1186/1310-1365 |
| 精度不适配 | `BATCH_SIZE` 为 NULL/非整数/超 `NUMBER(9,0)` 范围 | 首次写入前 `assert_batch_precision_fit` 失败，禁止缩精度 | DEV 891-900；PROD 1107-1116；VERIFY 1122-1131；B3 复制后再次断言 |
| 中断/部分完成 | 13 列/临时列残留/旧列部分删除/水位表尾残留 | 状态分类进入失败分支并提示按恢复文档人工处置，不自动续改/续删/重跑；ddl_step 停止留证 | DEV 963-988；PROD 1569-1597；BACKUP-RECOVERY.md §5 部分 DDL 另批恢复 |
| 重复运行 | 完整最终 8 列状态且水位表已删 | 只读复核输出 `STATE=ALREADY_COMPLETE_VERIFIED_NOOP no_reset=YES`，不重置运维值 | DEV 990-1020；PROD 1532-1561；VERIFY RECHECK 允许调整不重置 |
| 快照离线比对 | 缺失 BEGIN/END、缺 `SNAP_CONFIG|KAFKA|`、diff 非空、缺确认/引用 | 不得判整体 PASS；diff 必须为空且人工核对标记/摘要 | BACKUP-RECOVERY.md §3.4；VERIFY 1187-1280 emit_snapshots |
| 差异/空白/敏感信息 | 五份文件扫描 | 无 CRLF/Tab/尾部空格，无凭据或原始数据泄漏；本任务仅修改五份，既有 `.claude/settings.local.json` 保留未触碰 | `grep -nP` 空白检查无命中；`git status --short` 与 `git diff --stat` 核对 |

## 7. 影响范围与保护

- 仅配置表结构与指定旧配置行 1 行删除（生产按清单 0/1）、共享表 `TASK_CODE='LARGE_SCREEN_STATS'` 精确行删除（开发为 0 跳过，生产按核准清单与授权逐表断言）、已验证空且专属的 `CDC_STATS_WATERMARK` 整表退役；受保护对象 `CDC_TOPIC_OFFSET`、`CDC_LOG_CORRECT`、`CDC_LOG_ERROR`、`CDC_STATS_KAFKA_OFFSET` 仅做存在性检查；不清空共享表、不级联、不变更 Kafka 数据、不回拨位点。
- 开发库固定前提：连接 `192.168.174.65:1521/PROD.ENMOTECH.COM`、会话/当前 Schema/属主/库/实例/容器/服务身份一致；旧配置行 1、Kafka 行批量 1000；五表旧任务行 0、水位空表。

## 8. 未验证项

1. 未连接 Oracle，未执行任何脚本；PL/SQL 编译、字典视图可见性与权限（`V$DATABASE`、`V$INSTANCE`、`DBA_*`）、在线元数据与 12-18 备份一致性、当前行数/归属、Kafka 行与 offset 实际值、`DBA_SOURCE` 扫描结果均待批准执行前实测核验。
2. 生产身份/参数、对象与行数清单、备份与授权材料尚未提供，待负责人另行批准准备。
3. 备份导出/解码与受限目录快照落地、恢复 SQL 未执行；恢复写操作需单独审批。
4. 新代码改造完成后仍需复核不再引用旧五列，并在批准启动后按新语义做只读续读验证。
5. 服务启停、外部访问 URL 与浏览器验收不属本轮范围，未执行。

## 9. 审批与停止点

- 待发布文件：`DEV-MIGRATION.sql`、`PRODUCTION-MIGRATION.sql`、`VERIFY.sql`、`BACKUP-RECOVERY.md`、`REPORT.md`（仅工作区修改，未暂存/提交/推送）。
- 待授权：材料发布/Git 暂存提交推送；开发库/生产库迁移窗口与写入执行；备份新增导出；恢复/回退写操作；服务启停。
- 停止点：成果保留在工作区等待复审与单独发布授权；开发及生产执行均 PENDING_APPROVAL，A03 BLOCKED，A48～A64 NOT_RUN。
