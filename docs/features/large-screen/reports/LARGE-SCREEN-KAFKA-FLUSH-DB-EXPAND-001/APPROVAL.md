# LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001 · 数据库变更审批材料（R2 修订工作副本）

- 任务编号：`LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R2`（初版任务编号：`LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001`；前轮任务编号：`LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001-R1`）
- 分支：`develop`
- 修订日期：2026-12-18
- 初版已发布提交：`a47fc77eee1c3d63e621d7e976ba655cdca8d8b5`
- 初版远程复审结论：`CHANGES_REQUIRED`
- R1 材料基准提交（R1 实际发布提交）：`0a0f7ca74d40d7bfdcb401c1ffe1fef965a6ee1a`
- R1 远程复审结论：`CHANGES_REQUIRED`
- R2 登记提交：`d5a2d280108a4a002769d629a202c7cb76c9dbb6`
- R2 当前状态：**R2 工作副本离线验证完成，待复审和发布**
- 材料性质：本轮仅修复 R2 指定的四项问题（R2-01～R2-04），仅修改 `APPROVAL.md`、`BACKUP-VERIFY-RECOVERY.md`、`DEV-BATCH-CHECK.sql`、`PRODUCTION-BATCH-CHECK.sql`；两个 INTERVAL 脚本保持不变。本轮仅离线修订与静态复核，并仅使用合成数据离线运行文档中的 Python 解码器，**不构成数据库执行授权**。本轮未连接 Oracle、Kafka、ZooKeeper，未执行任何 SQL/PL/SQL/DDL/DML、实际试导出、备份/恢复/迁移、构建、集成测试或服务操作；未修改业务代码、正式基线、正式提示词、README 或历史报告；未 `git add`、Commit 或 Push。R1 实际提交与远程复审结论、R2 登记提交已记录；R2 提交号、复审结论及后续执行结论均不预填。
- A48～A64：**未执行**；A03：仍 **BLOCKED**。
- 审批状态：
  - 包 A 开发库脚本：`PENDING_APPROVAL`
  - 包 B 开发库脚本：`PENDING_APPROVAL`
  - 包 A 生产人工脚本：`PENDING_APPROVAL`
  - 包 B 生产人工脚本：`PENDING_APPROVAL`

## 0. 已知决策、不变量与范围边界

负责人已确认：

1. 原 Oracle 日志表统计任务 `LARGE_SCREEN_STATS` 永久废弃，保留历史配置行及其原值；不改 `ENABLED`、不删行、不恢复调度，也不能据此断定其他主机、作业或旧映射都已退出。
2. 当前 Kafka 统计任务 `LARGE_SCREEN_KAFKA_STATS` 的 `BATCH_SIZE=1000` 保持不变；旧行 `BATCH_SIZE=100000` 保持不变。
3. 新增 `FLUSH_INTERVAL_SECONDS NUMBER DEFAULT 60 NOT NULL`，范围 10～3600 的整数，保持不变。
4. 开发库共享默认 `BATCH_SIZE=200000` 保持不变；新 Kafka 配置默认 `BATCH_SIZE=5000` 仅通过后续明确列名和值初始化实现；本批不对既有行执行 `INSERT`/`UPDATE`/`DELETE`/`MERGE`，不更改共享默认。
5. 本阶段保留原有全部 12 列及其约束（扩展后为 13 列）和旧五列映射；当前 `StatsTaskConfigEntity` 仍映射旧五列，换版、收缩旧列及服务切换另批处理。
6. 包 B 仅允许 `LARGE_SCREEN_KAFKA_STATS` 批量下限为 `1`，其他任务（含 `LARGE_SCREEN_STATS`）下限仍为 `1000`，上限均 `1000000`。
7. `BATCH_SIZE` 列类型不变（`NUMBER(10,0)`），Oracle 在写入/比较前按标度舍入；本批不宣称 CHECK 能识别已舍入的原始小数输入，不修改列类型。
8. 本批严格不包含：清表、删除旧列、删除旧配置行、禁用旧任务、修改 Kafka 位点、覆盖统计结果、恢复历史统计、授权、服务切换、应用代码修改、`INSERT`/`UPDATE`/`DELETE`/`MERGE`/`TRUNCATE`、自动恢复。包 B 仅包含必需的 `DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH`，且必须在新约束已启用、已验证、语义与列正确、数据与快照无异常之后执行。
9. 保留初版全部边界推演与依赖待核项；不得把离线推演写成真实环境实测。

## 1. 两个独立审批包与完整脚本链接

本任务按两个**相互独立**的数据库变更审批包编制：包 A（新增间隔列）与包 B（批量范围约束）。每个包分别提供开发库脚本与生产人工脚本；四条执行路径均必须逐项获得人工明确执行授权，开发库审批不替代生产库审批，包 A 审批不替代包 B 审批，当前工作副本审阅不替代执行授权。完整 SQL/PL/SQL 以下列文件为准（当前为 R2 工作副本，待复审和发布；两个 INTERVAL 脚本沿用 R1 发布版本且保持不变；审批人须基于经审阅批准的对应版本完整查阅，摘要不替代完整脚本）：

| 审批包 | 执行环境 | 完整脚本 | 状态 |
|---|---|---|---|
| 包 A：新增 `FLUSH_INTERVAL_SECONDS` | 开发库 | [DEV-INTERVAL.sql](DEV-INTERVAL.sql) | PENDING_APPROVAL |
| 包 A：新增 `FLUSH_INTERVAL_SECONDS` | 生产人工 | [PRODUCTION-INTERVAL.sql](PRODUCTION-INTERVAL.sql) | PENDING_APPROVAL |
| 包 B：`BATCH_SIZE` 任务区分约束 | 开发库 | [DEV-BATCH-CHECK.sql](DEV-BATCH-CHECK.sql) | PENDING_APPROVAL |
| 包 B：`BATCH_SIZE` 任务区分约束 | 生产人工 | [PRODUCTION-BATCH-CHECK.sql](PRODUCTION-BATCH-CHECK.sql) | PENDING_APPROVAL |

备份、恢复与上线前提见 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md)。

### 1.1 包 A：新增 `FLUSH_INTERVAL_SECONDS`（开发库 / 生产人工）

**目标数据库和对象**

- 开发库：连接标识 `192.168.174.65:1521/prod.enmotech.com`，实例 `prod`，`DB_NAME=PROD`，`SERVICE_NAME=prod.enmotech.com`，`CON_NAME=prod`，会话用户 `CDC`，当前 Schema `CDC`，对象 `CDC.CDC_STATS_TASK_CONFIG`。
- 生产库：连接标识、`DB_NAME`、实例名、`SERVICE_NAME`、`CON_NAME`、会话用户、当前 Schema、表属主、数据库版本前缀均由人工在执行前通过 `ACCEPT EXPECTED_* CHAR` 显式提供并逐项核对，无开发库默认值；任一为空、非法或冲突立即停止。生产脚本不含开发库端点、开发 Schema 默认值或开发行快照常量。
- 端点与连接标识区分：`_CONNECT_IDENTIFIER` 是 SQL*Plus 连接时实际使用的连接标识文本（如 TNS 别名或 EZConnect 字符串），**不等同于实际网络端点**；脚本将 `_CONNECT_IDENTIFIER` 规范化后与显式提供的期望连接标识比对，实际端点须由执行人另行从其连接配置/TNS/网络路径人工核实。`ACCEPT CHAR` 仅接收单行字面输入，受 `DEFINE` 字符及单引号限制；包含多行、换行、未处理替换字符或无法确认的输入应停止。
- 版本限制：数据库版本为批准的 19 系列数字版本段（`19` 或 `19.<段>` 等，如 `19`、`19.21` 可接受；期望前缀仅匹配 `^19(\.[0-9]{1,2}){0,4}$`），按期望前缀与 `v$instance.version` 的版本段逐段数值比较；拒绝通配符、空段、非数字、越界前缀及与实际版本段不符的情况。
- 两端共同校验：`OPEN_MODE=READ WRITE`、`DATABASE_ROLE=PRIMARY`、实例状态 `OPEN`、对象为有效表；库名本身不足以辨别环境，必须同时核对连接标识、服务、数据库、实例、容器、账号、Schema、属主、对象与版本。**执行前（PRE）与建后（POST）均再次核验身份**；建后身份或对象异常时不得输出成功标识。
- 基线校验：开发库预检 12 列、2 行（`LARGE_SCREEN_KAFKA_STATS`、`LARGE_SCREEN_STATS`）、原 6 个固定用户 CHECK（`CK_CDC_STATS_CFG_BATCHES`、`CK_CDC_STATS_CFG_DELAY`、`CK_CDC_STATS_CFG_DURATION`、`CK_CDC_STATS_CFG_ENABLED`、`CK_CDC_STATS_CFG_INTERVAL`、`CK_CDC_STATS_CFG_START_DELAY`）、主键及 `BATCH_SIZE NUMBER(10,0) NOT NULL` 共享默认 `200000`；批量约束按包 B 实际进度独立判断：**仅旧有效或仅新有效均可进入包 A，双约束、均缺失、定义不明或冲突时在 DDL 前停止**。包 A 不修改批量约束。
- 生产库按实际核准元数据与数据基线只读校验并动态快照，不照搬开发库行数或环境常量；主键、批量约束状态按生产实际核准状态判定，发现异常或冲突停止。
- NULL 与空值严格判空：所需值缺失或无法确认即失败；区分预期的无精度/无标度 `NUMBER` 与必须为 `NUMBER(10,0)` 的 `BATCH_SIZE`；`BATCH_SIZE` 精度或标度为空即失败；共享默认值按实际基线无损比对（开发库为 `200000`，生产库按实际基线记录并校验不被改变）。
- CHECK 条件比较保留词法边界（字符串字面量内容大小写/空格、带引号标识符大小写、分组括号与运算符语义），不进行整表达式大写、删空白或抹括号后的盲目判等；`!=` 与 `<>` 等非法或等价差异按明确定义处理；条件为空、疑似截断（达到 4000 字符上限）或出现无法识别字符时停止。

**操作目的**

在保留原有 12 列及其约束、原值的基础上，新增：

- 列：`FLUSH_INTERVAL_SECONDS NUMBER DEFAULT 60 NOT NULL`
- 命名 CHECK：`CK_CDC_STATS_CFG_FLUSH_INTERVAL`
  ```sql
  CHECK (
    FLUSH_INTERVAL_SECONDS BETWEEN 10 AND 3600
    AND FLUSH_INTERVAL_SECONDS = TRUNC(FLUSH_INTERVAL_SECONDS)
  ) ENABLE VALIDATE
  ```
- 列注释：`写入间隔（秒），范围 10-3600 的整数；修改后重启生效`

DDL 优先单条 `ALTER TABLE ... ADD (...)` 同时包含列、默认值、NOT NULL 与命名 CHECK，避免无约束中间态；随后单独执行 `COMMENT ON COLUMN`。

系统命名 NOT NULL 约束校验：不依赖仅按列名关联，还要求可确认的 `GENERATED NAME`、`C`、`ENABLED`、`VALIDATED` 及 `FLUSH_INTERVAL_SECONDS IS NOT NULL` 条件证据；`ALL_CONS_COLUMNS` 缺行时必须有准确条件证据，成员关系矛盾即失败；额外匿名 CHECK（如将列限制至 300 的非目标 CHECK）、条件为空、错误列、多余或冲突 CHECK、用户 CHECK 冲突、注释缺失均停止，不自动修复。

**预计影响行数 / 对象范围**

- 开发库：预检基线 1 张表、12 列、2 行；首次执行新增 1 列、1 个用户命名 CHECK 及 Oracle 系统 NOT NULL 约束；两行新增列初始值为默认 60；原有 12 列定义与原值、6 个固定原用户 CHECK 及主键不变；包 A 不改变批量约束（无论其处于仅旧或仅新有效状态）。不得修改任何既有行字段，不执行全表更新初始化。
- 生产库：不引用开发库两行快照；行数、列定义与约束在执行前由只读快照动态记录并在建后校验原字段不变；预计新增对象范围同为 1 列 + 1 命名 CHECK + 系统 NOT NULL 约束，任务配置行数以生产实际为准。
- 已存在且完全符合（类型/无精度无标度/NOT NULL/默认值/注释/命名 CHECK 定义与状态/列引用/系统 NOT NULL 合法/无冲突约束）时：复核后跳过，不覆盖已有合法值（允许合法非 60 值）；同名异构、部分完成、约束冲突、系统约束异常或缺失注释等状态立即停止报告，不自动修复。初次新增与已有列重入均校验系统 NOT NULL 约束。

**风险说明**

- Oracle DDL 隐式提交；`ALTER` 与 `COMMENT` 之间可能因异常形成“列/约束已存在但注释缺失”的部分完成状态，脚本重跑会识别并停止，不自动修复；DDL 已隐式提交部分无法靠 `ROLLBACK` 撤销。
- 表结构变更可能短暂持有表锁；配置表很小，但仍应避开业务高峰并确认无并发结构迁移。
- 新增列默认值和约束会作用于当时表内所有任务配置行（包括已废弃但仍保留的 `LARGE_SCREEN_STATS` 行），其原有 12 列字段保持不变；负责人已确认保留旧行原值。
- 当前实体仍映射旧五列，新增列对现有程序行为无影响；不触发服务切换或配置重载。
- 外部依赖（尤其 `DBA_MVIEWS.QUERY` 的 LONG 文本）尚未完成核实，详见第 4 节待决项。
- 生产脚本的实际字典文本格式、权限及 `STANDARD_HASH`/`DBMS_OUTPUT` 行为须在获批后真实执行前核验；任何不匹配立即停止。

**备份**

执行前按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 1、2 节完成定义与原值无损备份并完成离线解码核验；另按第 3 节使用经核准的 `<OWNER>` 单独记录位点与五张统计表的一致语句快照（六表，仅观察证据，不作回滚目标）。本轮尚未生成或验证真实备份。

**失败恢复**

按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 4.1 节分阶段处置：首选保留兼容新增列，不自动删列；注释缺失在批准后人工补注释并复核；列异构/部分完成/冲突/双约束批量状态等停止上报；任何纠正操作另行审批，禁止借恢复名义回拨位点或覆盖统计结果。

### 1.2 包 B：`BATCH_SIZE` 任务区分范围约束（开发库 / 生产人工）

**目标数据库和对象**

- 开发库：同包 A 的开发库目标与完整身份核验（含连接标识、服务、数据库、实例、容器、账号、Schema、属主、对象、版本），对象 `CDC.CDC_STATS_TASK_CONFIG`。
- 生产库：同包 A 的生产人工显式参数核验规则（9 个 `ACCEPT EXPECTED_* CHAR`，无开发库默认值，连接标识与实际端点区分，版本 19 数字版本段匹配），采用生产实际元数据与数据校验，不引用开发库快照或开发行数。
- 两端均校验 `TASK_CODE` 非空且类型为 `VARCHAR2`/`CHAR`、`BATCH_SIZE` 为 `NUMBER(10,0) NOT NULL`（精度/标度不得为空）；开发库核对共享默认值 `200000` 基线，生产库以无损方式记录并校验实际默认值不被改变；不修改列类型、精度、NOT NULL、默认值或原值。可见列基线为 12 列（或包 A 完成后的 13 列，动态识别）。

**操作目的**

仅调整 `BATCH_SIZE` 的任务区分范围约束：

- 目标任务 `TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'`：允许 `1`～`1000000`；
- 其他任务：保持 `1000`～`1000000`。

旧约束：`CK_CDC_STATS_CFG_BATCH`，条件 `BATCH_SIZE BETWEEN 1000 AND 1000000`，引用列 `BATCH_SIZE`，须确认 `ENABLED`/`VALIDATED` 及精确条件。

新命名约束：

- 名称：`CK_CDC_STATS_CFG_BATCH_TASK`
- 条件：
  ```sql
  CHECK (
    BATCH_SIZE >= CASE
      WHEN TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS' THEN 1
      ELSE 1000
    END
    AND BATCH_SIZE <= 1000000
  ) ENABLE VALIDATE
  ```
- 条件比较保留字符串字面量内部大小写与空格、带引号标识符、括号与运算符语义；不整体大写、不删空白、不抹去括号后直接判等；条件为空、被截断（达到 4000 字符上限）或无法可靠识别时停止。快照同样使用无损编码，不掩盖变化。

状态机与执行路径：

- **仅旧约束有效（`OLD_ONLY_UNEXECUTED`）**：只读验证旧约束定义/状态/引用列、其他用户 CHECK 冲突及数据合法 → 新增 `CK_CDC_STATS_CFG_BATCH_TASK` → 确认本次新增成功、新旧均 `ENABLED`/`VALIDATED`、新约束条件语义与列引用正确、约束总数 +1、其他约束不变、行/列快照无异常、数据合法 → 才在同次正常流程中 `DROP` 旧约束 `CK_CDC_STATS_CFG_BATCH` → 最终验证旧不存在/新存在且有效/其他不变量保持不变。新约束验证通过前不删除旧约束，不留无有效约束窗口。
- **仅新约束有效（`COMPLETED_NEW_ONLY`）**：完整复核（身份、列/行/约束快照、新约束语义/状态/列、其他约束、数据）后跳过，不重复 DDL；不删除新约束（除非另有审批）。
- **启动即双约束并存**：新旧约束均有效时**立即报错停止并保留现场，不自动续删、不自动续做**；正向完成（移除旧约束）与回退（移除新约束）均须另行审批、另行执行。
- **两者均缺失或任一约束定义/状态/引用列异常、同名冲突、其他用户 CHECK 冲突、旧/新条件不符、数据违反目标条件**：停止报告，不执行 DDL，不自动修复。
- 执行前（PRE）与建后（POST）均再次核验身份；建后异常不得输出成功标识。
- 恢复旧约束前必须只读检查是否存在 `NULL`、小于 `1000` 或大于 `1000000` 的数据，存在冲突即停止，不修改数据。

**预计影响行数 / 对象范围**

- 每端影响 1 张表上的 2 个约束对象（仅旧有效时新增 1 个、移除 1 个原约束）；**0 行数据变更、0 列定义变更**。
- 开发库预检基线 2 行（目标任务与旧任务各 1 行）；生产库行数与其实际任务分布由脚本动态校验并输出。
- 原约束 `CK_CDC_STATS_CFG_BATCHES`（对应 `MAX_BATCHES_PER_RUN`）及其他约束不得混淆、不得修改。
- 仅新有效（已完成）状态重跑完整复核后跳过，不重复 DDL。

**风险说明**

- Oracle DDL 隐式提交；新增约束后删除原约束失败会停留在双约束状态，但不存在无约束窗口；启动遇双约束仅报错停止保留现场，按恢复文档人工另行审批处置，不自动重试/改写。
- `BATCH_SIZE` 为 `NUMBER(10,0)`：Oracle 在写入/比较前按标度舍入，本 CHECK 只能约束已存储的整数结果，**不能识别原始小数输入**（例如其他任务的 `999.6` 可能先舍入为 `1000` 再通过检查）。若需改变列类型或增加应用层整数校验，属于待决事项，不在本批脚本范围。
- 移除原约束后，目标任务在数据库层允许 `1`～`999`；旧任务与其他任务仍受 `1000`～`1000000` 限制。当前代码配置仍为 1000，本批不做应用切换。
- 恢复旧约束前若已出现小于 `1000`、大于 `1000000` 或 `NULL` 的值，原约束无法在不修改数据的情况下恢复，必须停止上报，禁止自动改数。
- 错误或语义不符的新约束绝不能触发删除旧约束；脚本在删除旧约束前再次校验新约束及数据、快照。

**备份**

执行前按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 完成定义/原值无损备份、离线解码核验、恢复可用性校验与单独位点/六表一致快照；本轮尚未生成真实备份。

**失败恢复**

按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 4.2 节：新增失败无无约束窗口；双约束状态（启动即双约束或中途删除失败形成）仅作诊断，正向完成或回退均另行审批；恢复旧约束前必须只读检查 `NULL`、`<1000`、`>1000000` 数据，冲突即停止；所有恢复动作均人工、分批、另行审批，不包含默认自动执行的破坏性恢复。

### 1.3 执行顺序与成功判定

- 包 A 与包 B 相互独立：包 B 不依赖 `FLUSH_INTERVAL_SECONDS` 存在（接受 12 或 13 列基线），包 A 不依赖包 B 的新约束（仅旧或仅新批量约束状态均可进入包 A）；可分别单独审批与执行。
- 同一环境可先 A 后 B、先 B 后 A，两包完成后可分别重入（包 A 重入跳过且保留合法非 60 值；包 B 完成态重入完整复核后跳过）；两个脚本不得自动串联执行，每个脚本均需独立审批、独立身份核验与独立成功判定。
- 开发库与生产库分别审批、分别备份、分别核验身份；警告：开发库表示内网开发库，生产参数未知且禁止默认指向开发库。
- 四份变更脚本均在操作前统一设置 `WHENEVER OSERROR EXIT FAILURE ROLLBACK` 与 `WHENEVER SQLERROR EXIT FAILURE ROLLBACK`；备份参考脚本同样设置上述错误退出处理。任何数据库/操作系统错误立即停止并以失败状态退出。
- 成功判定：必须是**独立新会话**、脚本**退出码为 0**、输出无 `ORA-`/`PLS-`/`SP2-` 错误，且对应最终成功标识**恰好出现一次**。中间输出（如 `PRECHECK_OK`、`STATE=`、`DDL_..._COMMITTED_IMPLICITLY`、建后明细查询）不代表完成；只有中间输出而无最终标识不得判成功。最终成功标识：
  - 开发库包 A：`LSKAFKA_FLUSH_DB_EXPAND_001_DEV_INTERVAL_SUCCESS_MARKER`
  - 开发库包 B：`LSKAFKA_FLUSH_DB_EXPAND_001_DEV_BATCH_CHECK_SUCCESS_MARKER`
  - 生产包 A：`LSKAFKA_FLUSH_DB_EXPAND_001_PROD_INTERVAL_SUCCESS_MARKER`
  - 生产包 B：`LSKAFKA_FLUSH_DB_EXPAND_001_PROD_BATCH_CHECK_SUCCESS_MARKER`
- DDL 已隐式提交的部分无法靠 `ROLLBACK` 撤销；失败时保留证据、停止，不得自动重试或把部分输出当成功。

## 2. 静态复核与离线推演（非实测，未连接数据库、未执行 SQL）

除 §2.8 明确标注的合成数据 Python 解码器离线运行外，以下内容均为基于脚本文本与已确认规则的**离线静态推演**，**不是真实环境实测结果**；本轮未连接 Oracle、Kafka、ZooKeeper，未运行任何 SQL/PL/SQL、试写、真实试导出或真实备份/恢复。正式验收 `A48`～`A64` 均未执行，须在获批后的真实环境验证中记录。

### 2.1 包 A 间隔值边界（`BETWEEN 10 AND 3600` 且 `= TRUNC(col)`，列 `NOT NULL`）

| 输入/情况 | 预期 |
|---|---|
| `9` | 拒绝（低于 10） |
| `10` | 通过 |
| `60` | 通过（默认值） |
| `3600` | 通过 |
| `3601` | 拒绝（高于 3600） |
| `NULL` | 拒绝（列 `NOT NULL`；CHECK 单独对 NULL 为 UNKNOWN，不能替代 NOT NULL） |
| 小数如 `10.5`、`59.99`、`3600.5` | 拒绝（`TRUNC` 比较不相等） |
| `60.0`（Oracle NUMBER 数值等于整数 60） | 通过（存储为整数语义 60） |
| 已存在完全合规列且持有合法非 60 值（如 120） | 复核通过并跳过，不覆盖已有合法值 |

### 2.2 包 B 批量范围边界（目标 `LARGE_SCREEN_KAFKA_STATS`：1～1000000；其他任务：1000～1000000）

| 输入/情况 | 目标任务 `LARGE_SCREEN_KAFKA_STATS` | 其他任务（含 `LARGE_SCREEN_STATS`） |
|---|---|---|
| `0` | 拒绝 | 拒绝 |
| `1` | 通过 | 拒绝 |
| `999` | 通过 | 拒绝 |
| `1000` | 通过 | 通过 |
| `1000000` | 通过 | 通过 |
| `1000001` | 拒绝 | 拒绝 |
| 负数 | 拒绝 | 拒绝 |
| `NULL` | 拒绝（列 `NOT NULL`） | 拒绝（列 `NOT NULL`） |

小数说明：`BATCH_SIZE` 实际定义为 `NUMBER(10,0)`，Oracle 会在写入/约束比较前舍入到 0 位小数；CHECK 无法识别舍入前的小数输入。是否修改列类型为待决事项，本批不改变列类型、不宣称 CHECK 可识别原始小数，也不通过脚本试写验证。

### 2.3 执行顺序与约束状态机推演（P1-01 / P1-02 / P2-05）

| 场景 / 输入状态 | 预期分支 | 是否产生 DDL | 离线推演结果 |
|---|---|---|---|
| 包 A 预检：批量约束仅旧有效（`CK_CDC_STATS_CFG_BATCH` 启用且已验证，新约束不存在） | 允许进入包 A | 是（新增列 + 注释） | 通过状态门槛；A 不修改批量约束；列/约束/注释按定义新增 |
| 包 A 预检：批量约束仅新有效（`CK_CDC_STATS_CFG_BATCH_TASK` 有效，旧约束不存在） | 允许进入包 A | 是（新增列 + 注释） | 通过状态门槛；不依赖旧约束存在 |
| 包 A 预检：双约束均有效 | 报错停止（DDL 前） | 否 | 不输出成功标识，不自动续删或修改批量约束 |
| 包 A 预检：两约束均缺失或任一异常/定义不明/冲突 | 报错停止（DDL 前） | 否 | 不执行新增列，不猜测修复 |
| 包 A 重入：列已存在且完全符合（含合法非 60 值） | `SKIP_ALREADY_COMPLIANT` | 否 | 复核列/默认值/NOT NULL/命名 CHECK/系统 NOT NULL/注释/冲突；保留已有值 |
| 包 A 重入：列存在但注释缺失、同名异构、部分完成或约束冲突 | 报错停止 | 否 | 不自动补列/删列/覆盖，转人工另行审批 |
| 包 B 启动：仅旧约束有效 | `OLD_ONLY_UNEXECUTED` → 验证数据 → 新增新约束 → 复核 → 删除旧约束 | 是（新增新约束、删除旧约束） | 删除旧约束前确认本次新增成功、新旧有效、语义/列/快照/数据无异常；无无约束窗口 |
| 包 B 启动：仅新约束有效 | `COMPLETED_NEW_ONLY` 完整复核后跳过 | 否 | 不重复 DDL；不删除新约束 |
| 包 B 启动：双约束并存 | 报错停止并保留现场 | 否 | 不自动续删/续做，正向完成或回退均另批审批 |
| 包 B 启动：均缺失、任一约束定义/状态/列引用不符、其他用户 CHECK 冲突、数据非法 | 报错停止（DDL 前） | 否 | 不新增/不删除约束 |
| A→B（先 A 后 B） | A 完成后 B 识别旧有效约束并正常推进 | A 是；B 是 | 两包互不依赖；B 接受 13 列基线；不自动串联 |
| B→A（先 B 后 A） | B 完成后 A 识别仅新有效批量约束并允许进入 | B 是；A 是 | A 的 6 个固定用户 CHECK 校验排除批量约束；两包互不依赖 |
| 两包均完成后分别重入 | 两脚本均跳过并复核 | 否 | 不重复 DDL；合法非 60 间隔值保留 |
| 备份核验：批量约束仅旧/仅新/双约束/异常 | 按状态分类记录；双约束仅诊断 | 否（只读） | 双约束正向或回退恢复均另行审批 |
| 恢复旧约束前检查：存在 `NULL`、`<1000` 或 `>1000000` 数据 | 停止，不改数据 | 否 | 冲突即停；无冲突仍需另行审批才可恢复 |

### 2.4 CHECK 语义、NULL 与系统命名约束推演（P1-03 / P1-04 / P1-05）

| 类别 | 输入/情况 | 预期分支 | 是否产生 DDL | 离线推演结果 |
|---|---|---|---|---|
| NULL（P1-03） | 应有默认值缺失（`DATA_DEFAULT IS NULL`） | 失败 | 否 | `default_is` 判空失败，停止 |
| NULL（P1-03） | `BATCH_SIZE` 精度或标度为 NULL | 失败 | 否 | 必填 `NUMBER(10,0)` 校验失败 |
| NULL（P1-03） | `FLUSH_INTERVAL_SECONDS` 为无精度/无标度 `NUMBER`（precision/scale 均 NULL） | 视为符合预期 | 按列是否已存在 | 与 `BATCH_SIZE` 明确区分：无精度/无标度是预期形态 |
| NULL（P1-03） | 约束条件 `search_condition_vc` 为空/NULL | 失败 | 否 | 无法确认语义，停止 |
| NULL（P1-03） | 连接标识规范化后为空 | 失败 | 否 | `norm_conn` 结果为空即停止 |
| NULL（P1-03） | 生产 `EXPECTED_*` 任一为空 | 失败 | 否 | 显式参数非空校验失败 |
| 语义等价（P1-04） | 旧/目标条件与预期仅存在未加引号标识符或关键字大小写差异、字面量外合法空白差异 | 按规范化结果判等，合法则通过 | 仅随后正常流程 | 保留字面量内容大小写/空格及带引号标识符大小写；`batch_size BETWEEN 1000 AND 1000000` 规范化后与预期相同 |
| 语义变化（P1-04） | 字符串字面量大小写改变（`'large_screen_kafka_stats'`） | 拒绝 | 否 | 字面量内容保留，规范化结果不同，停止 |
| 语义变化（P1-04） | 字面量内多空格（`'LARGE_SCREEN_KAFKA_STATS  '`） | 拒绝 | 否 | 字面量内空格保留，判为不同条件 |
| 语义变化（P1-04） | 边界值改变（`1`→`2`、`1000000`→`1000001`、`ELSE 1000`→`ELSE 999`） | 拒绝 | 否 | 规范化结果不同，停止；错误新约束不会触发删除旧约束 |
| 语义变化（P1-04） | 运算符改变（如 `>=`→`>`、`<=`→`<`） | 拒绝 | 否 | 运算符 token 保留比较，不通过 |
| 语义等价（P1-04） | 仅 `!=` 与 `<>` 写法差异 | 按定义的等价映射判等 | 按所在流程 | 仅此等价差异不改变语义；其他差异仍拒绝 |
| 语义变化（P1-04） | 分组括号或表达式结构改变 | 拒绝 | 否 | 保留括号与结构 token，不抹括号判等 |
| 无法识别（P1-04） | 条件为空、未闭合字符串、出现无法识别字符 | 失败 | 否 | 词法解析失败，停止 |
| 截断（P1-04） | 条件长度达到 4000 字符上限 | 失败 | 否 | 存在截断风险，无法可靠识别，停止 |
| 系统 NOT NULL（P1-05） | 生成名为 `GENERATED NAME`、类型 `C`、`ENABLED`/`VALIDATED`、条件规范化为 `FLUSH_INTERVAL_SECONDS IS NOT NULL`、列成员仅目标列 | 接受（作为合法系统 NOT NULL） | 初次由 ADD 生成；重入跳过 | 状态/语义/成员/注释均符合，合法 |
| 系统 NOT NULL（P1-05） | `ALL_CONS_COLUMNS` 缺行但条件证据准确为 `<目标列> IS NOT NULL` | 接受 | 否 | 不单凭缺成员行放行，也不单凭列关联放行；须有准确条件及其他状态证据 |
| 系统 NOT NULL（P1-05） | `ALL_CONS_COLUMNS` 成员矛盾（既关联目标列又关联他列或数量不符） | 拒绝 | 否 | 成员矛盾停止 |
| 系统 NOT NULL（P1-05） | 额外匿名 CHECK 将列限制至 300（非目标 NOT NULL） | 拒绝 | 否 | 相关约束候选被识别后语义/生成方式不符，停止 |
| 系统 NOT NULL（P1-05） | 条件为空、条件错误列（他列 `IS NOT NULL`）、多余系统约束或冲突用户 CHECK | 拒绝 | 否 | 候选数量/语义/成员异常，停止 |
| 系统 NOT NULL（P1-05） | 注释缺失或不一致 | 拒绝 | 否 | 不自动补注释，停止并另行审批 |
| 错误新约束（P1-04/P1-05） | 旧约束有效但待新增/已有新约束语义错误 | 报错停止 | 否（不执行 `DROP`） | 新约束验证不通过，旧约束绝不因此删除 |

### 2.5 生产显式参数与版本段推演（P2-02）

| 输入/情况 | 预期分支 | 是否产生 DDL | 离线推演结果 |
|---|---|---|---|
| 任一 `EXPECTED_*` 为空或未提供 | 失败 | 否 | 显式参数非空校验失败，无开发默认值兜底 |
| `EXPECTED_TABLE_OWNER` 或 `EXPECTED_CURRENT_SCHEMA`/用户非简单未加引号标识符 | 失败 | 否 | 标识符正则校验失败 |
| `EXPECTED_CONNECT_IDENTIFIER` 与规范化后的 `&_CONNECT_IDENTIFIER` 不一致 | 失败 | 否 | 连接标识比对失败；实际网络端点仍须人工另行核实 |
| 连接标识为 TNS 别名但实际端点未知/未人工核实 | 不构成端点确认 | 否（执行前人工核实） | 脚本只核验连接标识文本及数据库身份视图；实际端点须执行人从连接配置/TNS/网络路径确认 |
| 期望版本段 `19`，实际 `19.21.0.0.0` | 通过前缀段匹配 | 按正常流程 | 期望段与实参版本段逐段数值匹配 |
| 期望版本段 `19.21`，实际 `19.21.0.0.0` | 通过 | 按正常流程 | 前缀段逐段匹配 |
| 期望版本段 `19.21`，实际 `19.20.0.0.0` | 失败 | 否 | 版本段不一致 |
| 期望 `19.*`、`19..`、`19.`、`20`、非数字或越界前缀 | 失败 | 否 | 前缀格式正则与 19 系列限制拒绝通配符、空段、越界 |
| 实际版本不符合数字版本段格式或非 19 | 失败 | 否 | 身份核验失败 |
| `ACCEPT CHAR` 输入含多行、未处理 `DEFINE` 替换字符或无法确认字面值 | 停止/不执行 | 否 | `ACCEPT CHAR` 仅接收单行字面输入并受 `DEFINE`/单引号限制；人工须先确认实际值 |
| PRE 正常但 POST 身份/对象异常 | 建后停止 | 已发生 DDL 无法回滚 | 不输出成功标识；DDL 隐式提交部分留证并人工处置 |

### 2.6 备份无损导出与恢复推演（P2-03 / P2-04 / P2-05）

| 场景 / 输入情况 | 预期分支 | 是否产生 DDL | 离线推演结果 |
|---|---|---|---|
| 导出可见列 12 或 13 列（随包 A 是否完成） | 动态读取全部可见列 | 否（只读事务） | 导出器按 `ALL_TAB_COLS` 动态列清单；不支持类型或无主键即失败 |
| 文本含分隔符 `|`、换行、中文、尾空格、文本 `NULL`、空串/NULL | 长度前缀 token 无损保存 | 否 | `N` 与文本 `NULL` 的 `T4:4E554C4C` 严格区分；解码器严格还原字节 |
| 日期/数值（含 `NLS_NUMERIC_CHARACTERS`） | 记录格式与 NLS，可离线还原 | 否 | `D`、`M` token 与 `T` token 区分；解码器按记录 NLS 转 `Decimal`/日期 |
| 单行超过长度上限（30000/32767 字节） | 报错停止，不截断 | 否 | 防客户端列宽截断；SQL*Plus 设置 `LINESIZE 32767` |
| 导出文件被篡改、行数/主键/字段/校验和不符、非 ASCII 字节、字符集未知 | 解码失败 | 否 | 解码器逐行核对字段顺序、主键唯一、行数、规范化行 SHA-256 与文件 SHA-256 |
| 备份约束状态：仅旧/仅新/双约束/异常 | 分类记录；双约束仅诊断 | 否 | 双约束正向完成或回退恢复均另行审批 |
| 恢复旧约束前存在 `NULL`、`<1000` 或 `>1000000` 数据 | 停止 | 否 | 冲突即停，不修改数据绕过校验 |
| 六表快照属主 `<OWNER>` | 开发仅在确认后填 `CDC`；生产填核准属主 | 否（只读观察） | 禁止默认误读 `CDC`；仅观察，不回拨位点或覆盖统计 |

补充说明：第 1.3 节无损导出器与离线 Python 解码脚本为离线编写，**未在真实环境试导出验证**；解码脚本仅执行过本地语法与合成样例级离线检查（非 Oracle 导出实测），真实执行前须在获批只读会话先试导出、核对 Oracle 字典文本/权限/`STANDARD_HASH`/`UTL_RAW`/NLS/`DBMS_OUTPUT` 兼容性并人工记录文件 SHA-256。

### 2.7 失败判定与成功标识推演（P1-06）

| 情况 | 预期行为 | 是否判成功 | 离线推演结果 |
|---|---|---|---|
| 四脚本/备份参考脚本遇到 SQL 或操作系统错误 | `WHENEVER ... EXIT FAILURE ROLLBACK` 停止，非零失败退出 | 否 | 不输出成功标识；中间输出不算完成 |
| 脚本正常完成全部建后明细与断言，输出唯一最终标识并以 `EXIT 0` 结束 | 独立新会话退出码 0，无 `ORA-`/`PLS-`/`SP2-` 错误，最终标识恰好一次 | 是 | 四个变更脚本及两个备份参考脚本各自唯一标识；缺标识或重复均不判成功 |
| DDL 已隐式提交后后续步骤失败 | 保留现场与证据，停止 | 否 | `ROLLBACK` 不能撤销已隐式提交 DDL；不得自动重试（恢复另批） |
| 仅出现 `PRECHECK_OK`/`STATE=`/建后明细但无最终标识 | 未完成 | 否 | 不得把中间输出视为完成 |

<a id="r2-verification"></a>
### 2.8 R2 四项修订离线验证与静态推演

本节仅记录 R2 四项修订的离线静态核查与合成数据 Python 解码器运行证据。**所有 SQL/PL/SQL 仅做静态核查，未连接 Oracle，未执行任何 SQL、真实试导出、备份、恢复或构建；真实导出、解码和恢复可用性尚待另批验证。** 下方测试为仓库外临时目录中使用合成数据的离线运行，不代表 Oracle 真实导出通过。

#### R2-01 字符串列读取长度（`BACKUP-VERIFY-RECOVERY.md`）

- 修订位置：格式与字节规则（第 137～142 行）、常量与变量（第 165～169、205 行）、`emit_line`/`assert_fetched_token`（第 242～307 行）、`token_expr` 超限哨兵（第 316～335 行）、读取与截断异常处理（第 438～457 行）、未验证声明（第 752～756 行）。
- 保留数值行号列 3 参数 `DBMS_SQL.DEFINE_COLUMN(v_cur, 1, v_rn)`；对 `VARCHAR2` 类型的 `v_tok_val` 改为 4 参数 `DBMS_SQL.DEFINE_COLUMN(v_cur, i + 1, v_tok_val, c_token_max_bytes)`，`column_size=4000` 与变量 `v_tok_val VARCHAR2(4000)` 容量对齐。
- 字节边界静态推演：SQL `VARCHAR2` 表达式上限 4000 字节、SQL `RAW`/`UTL_RAW.CAST_TO_RAW` 上限 2000 字节；原始值上限 `c_token_raw_max_bytes=1900`，经 `RAWTOHEX` 膨胀 2 倍后十六进制部分 3800 字节，加 token 前缀（类型 1 + 长度前缀 + `:`）最大约 3807 字节 < 4000，原始值 1900 ≤ 2000；SQL 表达式返回长度不超过 4000。超过 1900 字节的原值由 `CASE` 返回 `!OVER_LIMIT` 哨兵，PL/SQL 收到后显式失败，不再生成 token。
- 完整性读取校验：读取 `DBMS_SQL.COLUMN_VALUE` 异常时终止并报告；`assert_fetched_token` 对空 token、`!OVER_LIMIT`、超过 4000 字节、类型标记不符、长度前缀非数字、声明长度超限、实际长度与声明长度不一致、十六进制内容非法均显式失败；`emit_line` 对所有输出行检查 `LENGTHB ≤ 30000`（低于 `DBMS_OUTPUT.PUT_LINE`/`LINESIZE 32767` 上限），失败即停止，绝不把截断内容当作成功备份。不修改任何数据库参数。

#### R2-02 导出顺序（`BACKUP-VERIFY-RECOVERY.md`）

- 修订位置：格式约定（第 141 行）、动态 SQL 最外层（第 423～425 行）、解码器行号顺序校验（第 690～694 行）。
- 保留 `ROW_NUMBER() OVER (ORDER BY <完整主键>) AS RN` 生成逻辑与各列别名 `T1..Tn` 的拼接方式；在动态 SELECT 最外层追加 `ORDER BY RN`，SQL 拼接为 `... FROM <OWNER>.<TABLE> ORDER BY RN`，列位置仍为第 1 列 `RN`、后续为各字段 token。
- 解码器仍要求 `ROW_BEGIN` 行号从 1 开始、连续且与文件顺序一致，保持 `ROW_BEGIN → FIELD（列顺序）→ ROW_END` 严格校验，不在客户端重排或掩盖乱序错误；离线合成用例“行块乱序”在行号校验处被拒绝。

#### R2-03 解码器非空校验（`BACKUP-VERIFY-RECOVERY.md`）

- 修订位置：`decode_value`（第 574～578 行）、核验范围说明（第 750 行）。
- `decode_value` 遇到字段 token 为 `N` 时先检查列元数据：`nullable` 为 `N` 立即失败并指出列名；仅 `nullable` 为 `Y` 的可空列返回 `None`。列默认值元数据（`DEFAULT=N` 表示无默认或 `DEFAULT=<token>`）仍在 `COLUMN` 记录解析阶段独立校验，与字段实值 NULL 分开处理。
- 保留主键非空、组合主键唯一、`COLUMN`/`FIELD` 字段顺序与唯一性、`ROW_BEGIN` 主键 token 与 `FIELD` 一致、行号连续有序、逐行规范化 SHA-256、行数/主键计数及整文件 SHA-256 校验。
- 实际离线测试方法：用测试脚本从修订后的 `BACKUP-VERIFY-RECOVERY.md` 提取 ` ```python ` 代码块到仓库外 `/tmp/r2_decoder_tests/decode_backup.py`；`/tmp/r2_decoder_tests/run_tests.py` 生成 12 列与 13 列合成导出文件（AL32UTF8，`NLS_NUMERIC_CHARACTERS=.,`，2 行），除“行摘要错误”故意只破坏第 1 行 `ROW_END` 摘要外，所有用例均按合成内容重算行摘要和整文件 SHA-256，并把整文件 SHA-256 作为第二个参数传入，以排除文件摘要误报。实际运行结果（共 11 个用例全部符合预期）：

| 列数 | 合成用例 | 退出码 | 实际输出（stdout/stderr） | 传入文件 SHA-256 |
|---|---|---|---|---|
| 12 | 正常多行（含中文、竖线分隔符、换行、尾空格） | 0 | `OK columns=12 rows=2 distinct_pk=2 pk=TASK_CODE sha256=c0af8efae9914dcd387e2613ab2e394a2787fcb76750089c7af3ef5763a38d1b` | `c0af8efae9914dcd387e2613ab2e394a2787fcb76750089c7af3ef5763a38d1b` |
| 12 | 可空非主键 `UPDATED_BY` 为 NULL | 0 | `OK columns=12 rows=2 distinct_pk=2 pk=TASK_CODE sha256=ee501dc3cfbb6512bce88a65fefc02af12a6fd08fa6e102c753c911df47fcca1` | `ee501dc3cfbb6512bce88a65fefc02af12a6fd08fa6e102c753c911df47fcca1` |
| 12 | `ENABLED` 标为不可空却为 NULL | 1 | `FAIL: NULL in NOT NULL column: ENABLED` | `095cfb37de5bcac8caa02104d12b7ad30dff522f709d0656d500420e89aabb36` |
| 12 | 行摘要错误 | 1 | `FAIL: row checksum mismatch at row 1` | `813571f8f8052da23a7cc612e01b88ff45acd11471966d5d3cda3d84b8d28040` |
| 12 | 行块乱序（交换行 1/2 块） | 1 | `FAIL: bad ROW_BEGIN or non-contiguous row number at row 1` | `5ed832beeec2d67206a3c4f32040468f2c74aeeee1df3e93bf87a72d3bd195fa` |
| 13 | 正常多行（含中文、竖线分隔符、换行、尾空格） | 0 | `OK columns=13 rows=2 distinct_pk=2 pk=TASK_CODE sha256=e2c75091b12f8389a8b7d2f80bae7040ec86456bfb374f703531391fd5bb2100` | `e2c75091b12f8389a8b7d2f80bae7040ec86456bfb374f703531391fd5bb2100` |
| 13 | 可空非主键 `UPDATED_BY` 为 NULL | 0 | `OK columns=13 rows=2 distinct_pk=2 pk=TASK_CODE sha256=f713c2df3274c692b409f14a680cd69bdf252470125f1097ddfe27e5d3b696cf` | `f713c2df3274c692b409f14a680cd69bdf252470125f1097ddfe27e5d3b696cf` |
| 13 | `ENABLED` 标为不可空却为 NULL | 1 | `FAIL: NULL in NOT NULL column: ENABLED` | `91ab9c7ed796a682c7e33fde0ce6a7e400e35f652e8b4c1d75764e962db8ea7b` |
| 13 | `FLUSH_INTERVAL_SECONDS` 标为不可空却为 NULL | 1 | `FAIL: NULL in NOT NULL column: FLUSH_INTERVAL_SECONDS` | `0d8d695dd58c04a0ed8217dc8aa7e6d25ead6d8b8b7f78aabc3da92162203453` |
| 13 | 行摘要错误 | 1 | `FAIL: row checksum mismatch at row 1` | `f371c2132e71f142dc97548d41587d08997c67e5d09d6176054f6ee67bc9db97` |
| 13 | 行块乱序（交换行 1/2 块） | 1 | `FAIL: bad ROW_BEGIN or non-contiguous row number at row 1` | `a6c72b3a9c80f9c007d6ea8a0e741edb8118f7d01c3b761f1b7f3fb8d20eeb47` |

- 结果说明：正常多行与可空列 NULL 通过；`ENABLED`、13 列 `FLUSH_INTERVAL_SECONDS` 的不可空列 NULL 均由 `decode_value` 的元数据校验拒绝并指出列名；行摘要错误与行块乱序分别由对应校验拒绝，证明异常来自目标规则而非文件摘要错误。该测试仅验证文档内 Python 解码器逻辑，不代表真实 Oracle 导出可用性。

#### R2-04 包 B 识别额外 CHECK（`DEV-BATCH-CHECK.sql` / `PRODUCTION-BATCH-CHECK.sql`）

- 修订位置：开发脚本头部说明（第 1～5 行）、`validate_batch_related_constraints`（第 664～743 行）、调用位置（第 847 行）、最终成功标识说明（第 984 行）；生产脚本对应为第 1～5、772～851、963、1104 行。
- 实现规则：遍历 `ALL_CONSTRAINTS` 中目标表全部 `CONSTRAINT_TYPE='C'` 约束（排除本轮目标旧/新约束），不再仅按 `USER NAME` 筛选；将 `SEARCH_CONDITION_VC` 经保留词法边界的 `canon_cond` 规范化后查找标识符 token `I10:BATCH_SIZE;`，并查询 `ALL_CONS_COLUMNS` 的成员总数、`BATCH_SIZE` 成员数及其他列成员数；条件为空即停止；条件与成员关系冲突（成员含 `BATCH_SIZE` 但条件未引用，或条件引用 `BATCH_SIZE` 但成员不含该列）即停止。判定为涉及 `BATCH_SIZE` 的约束仅当 `ENABLED`、`VALIDATED`、条件规范化恰为 `BATCH_SIZE IS NOT NULL`、`GENERATED NAME` 且成员为空（`ALL_CONS_COLUMNS` 缺行）或恰为 1 行且列名仅 `BATCH_SIZE` 时，才作为合法系统 NOT NULL 放行；其余一律停止。其他列 NOT NULL 因条件不含 `BATCH_SIZE` 且成员无 `BATCH_SIZE` 不被误判为批量约束。开发与生产规则一致，各自保留原有环境身份、版本、基线、数据快照及 DDL 流程校验。
- 静态推演（未在 Oracle 执行，实际数据字典文本/成员缺行行为待另批只读核验）：

| 场景 | 预期分支 | 是否产生 DDL | 静态推演结论 |
|---|---|---|---|
| 仅旧约束有效（`OLD_ONLY_UNEXECUTED`）且无额外相关 CHECK | 验证关系扫描通过 → 验证数据 → 新增新约束 → 复核新旧有效/语义/列/快照 → 删除旧约束 | 是（新增新约束、删除旧约束） | 保持“新增后复核成功才删旧约束”，无无约束窗口 |
| 仅新约束有效（`COMPLETED_NEW_ONLY`）且无额外相关 CHECK | 完整复核后跳过 | 否 | 不重复 DDL，不删除新约束 |
| 启动即双约束有效 | 报错停止并保留现场 | 否 | 不自动续删；正向完成或回退另批审批恢复 |
| 旧/新约束均缺失或任一异常 | 报错停止（DDL 前） | 否 | 不新增/不删除约束 |
| 合法系统 NOT NULL（`GENERATED NAME`、`ENABLED`、`VALIDATED`、条件 `BATCH_SIZE IS NOT NULL`、成员恰为 `BATCH_SIZE`） | 放行并记录 `RELATED_BATCH_CHECK_ALLOWED` | 按主流程 | 不误判为额外限制 |
| 合法系统 NOT NULL 但 `ALL_CONS_COLUMNS` 缺行 | 条件证据准确时放行；成员不一致或条件不符时停止 | 按主流程 | 兼顾成员缺失，不单凭成员缺行或列关联放行 |
| 额外匿名 CHECK `CHECK (BATCH_SIZE >= 1000)` | 条件引用 `BATCH_SIZE` 且规范化不等于 `BATCH_SIZE IS NOT NULL` → 失败 | 否（变更前阻断） | 即使仅新约束已存在，重入时扫描仍拒绝，不误判完成 |
| 额外具名限制（如 `CK_EXTRA_BATCH` 限制 `BATCH_SIZE`） | 条件引用 `BATCH_SIZE` 且非合法系统 NOT NULL/生成方式不符 → 失败 | 否（变更前阻断） | 不因非 `USER NAME` 或非旧/新名称而漏检 |
| 多列冲突/条件与成员冲突（条件含 `BATCH_SIZE` 但成员不含、或成员含 `BATCH_SIZE` 但条件未引用、或系统 NOT NULL 成员含其他列/数量不符） | 关系冲突或成员矛盾 → 失败 | 否 | 停止报告，不猜测修复 |
| 其他列 NOT NULL（条件不引用 `BATCH_SIZE`、成员无 `BATCH_SIZE`） | 不视为批量相关约束 | 否 | 不会误判为批量约束 |
| `CK_CDC_STATS_CFG_BATCHES`（`MAX_BATCHES_PER_RUN` 相关） | 仅按自身条件/成员判断，与 `BATCH_SIZE` 无关则不动 | 否 | 本批始终不修改该约束 |

- R2 SQL 修订仅静态核查，未连接 Oracle、未执行 SQL/PL/SQL；真实约束元数据形态（`SEARCH_CONDITION_VC`、`ALL_CONS_COLUMNS` 缺行、系统命名）与执行结果待另批获授权后在真实环境验证。

## 3. 十二项修订对应位置与静态复核结论

以下行号为 R1 基准位置；R2 局部修订已使 `BACKUP-VERIFY-RECOVERY.md` 与两个 BATCH 脚本的行号相对 R1 基准偏移，当前 R2 四项修订位置见 §3.1。R1 全部保护逻辑继续保留；静态结论为离线核对，不是执行实测。

| 修订项 | 文件与主要行号 | 静态复核结论 |
|---|---|---|
| P1-01 包 A/B 执行顺序 | `DEV-INTERVAL.sql:368-441,442-471,982-983`；`PRODUCTION-INTERVAL.sql:473-546,547-576`；`BACKUP-VERIFY-RECOVERY.md:686-690,801-817`；`APPROVAL.md:§2.3` | 包 A 仅允许仅旧或仅新批量约束有效，双约束/均缺失/异常在 DDL 前停止；校验其余 6 个固定命名 CHECK 与主键，不混淆 `CK_CDC_STATS_CFG_BATCHES`；A/B 任意顺序与重入可推演通过；生产按实际核准基线与参数判断、不照搬开发常量 |
| P1-02 包 B 启动双约束停止 | `DEV-BATCH-CHECK.sql:753-765,806-865`；`PRODUCTION-BATCH-CHECK.sql:869-882,912-992`；`BACKUP-VERIFY-RECOVERY.md:813-817,842-843` | 删除启动自动续删路径；仅旧有效验证后新增再验证后删除；仅新有效完整复核跳过；启动双约束报错保留现场不自动恢复；无无约束窗口；错误新约束绝不触发删除旧约束 |
| P1-03 NULL 漏判 | `DEV-INTERVAL.sql:127-146,161-166,290-296,311-340`；`PRODUCTION-INTERVAL.sql:143-180,198,394,435`；`DEV-BATCH-CHECK.sql:117-136,287-331,711-731`；`PRODUCTION-BATCH-CHECK.sql:155-174,192,388,429,842-855` | 必需值先判空；默认值缺失、`BATCH_SIZE` 精度/标度为空、约束条件为空、连接标识规范化后为空、生产期望参数为空均失败；无精度 `NUMBER` 与 `NUMBER(10,0)` 区分；快照使用无损编码；生产共享默认按实际基线无损比对 |
| P1-04 CHECK 语义 | `DEV-INTERVAL.sql:148-270`；`PRODUCTION-INTERVAL.sql:182-304`；`DEV-BATCH-CHECK.sql:138-260`；`PRODUCTION-BATCH-CHECK.sql:176-298` | 保留词法边界比较字符串字面量大小写/空格、带引号标识符、括号/运算符；整体大小写/空白/括号不抹除；条件空/截断（≥4000）/无法识别字符失败；推演覆盖大小写、字面量空格、边界/运算符/分组变化及合法格式差异；语义不符绝不放行删除旧约束 |
| P1-05 系统命名约束 | `DEV-INTERVAL.sql:640-755,757-902`；`PRODUCTION-INTERVAL.sql:745-860,862-1010` | 初次新增与已有列重入均校验；仅接受目标列 `IS NOT NULL` 条件且配合 `GENERATED NAME`、`C`、`ENABLED`/`VALIDATED`、成员关系与条件证据；成员缺行须有准确条件证据，矛盾则停止；覆盖额外匿名 CHECK 限至 300、空条件、错误列、多余/冲突约束、注释缺失；合法值保留 |
| P1-06 SQL*Plus 失败判定 | `DEV-INTERVAL.sql:26-27,1192-1193`；`PRODUCTION-INTERVAL.sql:28-29,1313-1314`；`DEV-BATCH-CHECK.sql:39-40,918-919`；`PRODUCTION-BATCH-CHECK.sql:41-42,1038-1039`；`BACKUP-VERIFY-RECOVERY.md:37-38,156-157,790-797` | 四脚本及备份参考脚本均在操作前设置 OSERROR/SQLERROR `EXIT FAILURE ROLLBACK`；四脚本在全部建后明细与断言后输出唯一成功标识并 `EXIT 0`；成功需独立新会话、退出码 0、无 ORA-/PLS-/SP2- 错误且标识恰好一次；中间输出不算完成；DDL 隐式提交部分留证停止不自动重试 |
| P2-01 前后身份核验 | `DEV-INTERVAL.sql:272-366,906,1152`；`PRODUCTION-INTERVAL.sql:358-471,1028,1259`；`DEV-BATCH-CHECK.sql:262-354,665,887`；`PRODUCTION-BATCH-CHECK.sql:352-465,790,993` | 四脚本 PRE 与 POST 均核验连接标识、服务、数据库、实例、容器、账号、Schema、属主、对象、版本及读写/主库/打开状态；POST 异常不输出成功标识 |
| P2-02 生产显式参数/版本段/端点 | `PRODUCTION-INTERVAL.sql:32-45,57-67,143-153,306-356,358-471`；`PRODUCTION-BATCH-CHECK.sql:45-58,71-81,135-145,300-350,352-465` | 9 个 `ACCEPT EXPECTED_* CHAR` 显式提供、无开发默认值；连接标识与实际端点分开说明并需人工核实；`ACCEPT CHAR` 单行/DEFINE/引号限制已注明；版本仅 19 系列数字段、拒绝通配符/空段/越界、逐段匹配；生产无开发端点/行快照常量 |
| P2-03 六表快照属主区分 | `BACKUP-VERIFY-RECOVERY.md:692-784` | 位点表 + 五张统计表统一 `<OWNER>`；开发仅在确认后填 `CDC`，生产填核准属主，禁止默认误读 `CDC`；同一语句一致快照，仅观察不回拨位点/覆盖统计 |
| P2-04 无损导出与离线解码 | `BACKUP-VERIFY-RECOVERY.md:7-21,117-674` | 动态 12/13 列、长度前缀 ASCII token，覆盖分隔符/换行/中文/尾空格/NULL/文本 NULL/日期/数值/客户端截断；主键、行列数、原值、行校验与文件 SHA-256；完整离线 Python 解码器严格校验；按环境与审批轮次受限路径保存（700/600）；明确标注未真实环境验证 |
| P2-05 备份约束状态与恢复旧检查 | `BACKUP-VERIFY-RECOVERY.md:675-690,809-844,846-856` | 区分仅旧/仅新/双约束/异常；双约束仅诊断、正向完成或回退另批；恢复旧约束前只读检查 NULL、<1000、>1000000，冲突即停不改数 |
| P2-06 版本与状态溯源 | `APPROVAL.md:1-28,§1,§4` | 明确记录初版已发布 SHA `a47fc77...`、复审 `CHANGES_REQUIRED`、R1 登记提交 `d1b163b...` 与“R1 工作副本静态复核完成，待审阅和发布”；删除过期初版未发布描述；不预填 R1 提交号或审批结论；四条路径均 `PENDING_APPROVAL`；A48～A64 未执行、A03 BLOCKED |

### 3.1 R2 四项修订对应位置

| 修订项 | 文件与主要行号（R2 工作副本） | 静态复核 / 离线验证结论 |
|---|---|---|
| R2-01 字符串列读取长度 | `BACKUP-VERIFY-RECOVERY.md:137-142,165-169,205,242-307,316-335,438-457,752-756` | 数值 `RN` 保留 3 参数 `DEFINE_COLUMN`；`VARCHAR2` 字段使用 4 参数且 `column_size=4000` 与 `VARCHAR2(4000)` 对齐；1900 字节原始值上限兼顾 SQL `VARCHAR2` 4000 与 `RAW` 2000/hex 膨胀，超限返回 `!OVER_LIMIT` 并失败；读取与实际长度/十六进制完整性校验失败即终止，不生成可误判成功的截断备份；仅静态核查与合成解码测试，未真实导出 |
| R2-02 导出顺序 | `BACKUP-VERIFY-RECOVERY.md:141,423-425,690-694` | 保留按完整主键 `ROW_NUMBER`；最外层追加 `ORDER BY RN`；保留别名与列位置；解码器仍要求行号从 1 开始、连续有序，乱序用例实际被拒绝；未真实连接 Oracle |
| R2-03 解码器非空校验 | `BACKUP-VERIFY-RECOVERY.md:574-578,750`；验证证据见 §2.8 | `decode_value` 遇到 `N` 先查列元数据，`nullable=N` 拒绝并指出列名，仅可空列返回 `None`；默认值元数据缺失与实值 NULL 分开；主键非空/组合唯一、字段顺序、行与文件摘要保留；12/13 列合成用例 11 项实际运行全部符合预期 |
| R2-04 包 B 识别额外 CHECK | `DEV-BATCH-CHECK.sql:1-5,664-743,847,984`；`PRODUCTION-BATCH-CHECK.sql:1-5,772-851,963,1104` | 遍历全部 CHECK，不再仅按 `USER NAME`；结合条件 token 与 `ALL_CONS_COLUMNS` 成员识别涉及 `BATCH_SIZE` 约束，兼容成员缺行、条件/成员冲突及系统命名；仅放行合法系统 NOT NULL；额外匿名/具名限制及多列冲突在变更前阻断且重入不误判完成；保留仅旧新增→验证→删旧、仅新跳过、启动双约束停止、最终成功标识与失败停止；SQL 仅静态核查，未执行 |

## 4. 待决项与待核实项

1. 本材料仅为离线修订与验证的审批准备，**尚未获得任何数据库执行授权**；R2 工作副本待复审和发布，生产包与开发包均须分别人工明确同意；四条执行路径全部 `PENDING_APPROVAL`。
2. 本轮仅修改 R2 允许的四份文件，未连接 Oracle、Kafka、ZooKeeper，未执行任何 SQL/PL/SQL、DDL/DML、实际试导出、备份/恢复、构建、集成测试或服务操作；仅使用合成数据离线运行了文档中的 Python 解码器（结果见 §2.8）。A48～A64 未执行，A03 仍 BLOCKED，R2 不进入数据库执行。
3. 生产目标参数（连接标识/实际端点、数据库、实例、服务、容器、会话用户、当前 Schema、表属主、版本数字版本段）未知，须由负责人/执行人显式提供并人工核实实际端点；冲突或缺失停止，禁止默认指向开发库。
4. 生产表实际定义、约束、默认值与数据尚未预检；须在生产执行前以只读核验确认，不得引用开发库两行快照或开发默认值。
5. 真实备份尚未生成、真实试导出/解码/恢复可用性尚待另批验证；R2 §2.8 的 Python 解码器合成用例通过不代表 Oracle 真实导出通过。执行前须完成并核对 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 要求。配置原值恢复如需执行属另行审批写操作。
6. 前序只读预检 `DBA_MVIEWS.QUERY`（LONG）尚未核实，外部/动态依赖仍未知；上线前建议完成 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 5 节只读补核方法或由负责人明确接受该风险。本轮不重连数据库。
7. `BATCH_SIZE NUMBER(10,0)` 的小数舍入与是否修改列类型/增加应用层整数校验为待决事项，不得扩大本批脚本范围；不宣称 CHECK 可识别已舍入的原始小数。
8. 新 Kafka 任务默认 `BATCH_SIZE=5000` 的显式初始化、后续删除旧五列/切换实体/服务切换均不在本批；旧任务 `LARGE_SCREEN_STATS` 保持 `ENABLED=1` 历史行不动、不恢复调度。
9. 当前静态复核与正式验收分开：静态推演不是实测；实际数据库执行与结果验证需在获批后按正式验收流程单独记录。Oracle 字典文本格式（`SEARCH_CONDITION_VC`/`DATA_DEFAULT`）、权限、`STANDARD_HASH`/`UTL_RAW`/`DBMS_OUTPUT`、`DBMS_SQL.DEFINE_COLUMN` 显式 `column_size`、SQL `VARCHAR2` 4000/`RAW` 2000 字节限制、动态查询 `ORDER BY RN`、NLS 行为及 `ALL_CONSTRAINTS`/`ALL_CONS_COLUMNS` 实际元数据形态（含系统命名与成员缺行）若与脚本假设不符，脚本应停止报告，由负责人判断后另行审批，不得静默放宽脚本。
10. 生产若发现原约束定义/名称/状态与脚本预期不一致，或存在其他用户 CHECK/系统约束冲突，脚本会停止报告；不得静默调整脚本范围或自动修复。
11. 双约束状态不自动恢复；恢复旧约束前若存在 `NULL`、`<1000` 或 `>1000000` 数据必须停止上报，禁止自动改数；任何恢复/纠正均另行审批。

## 5. 当前工作副本与待发布文件

- 当前状态：**R2 工作副本离线验证完成，待复审和发布**；不预填 R2 提交号、复审结论或执行结论。
- 相对 R2 登记提交 `d5a2d280108a4a002769d629a202c7cb76c9dbb6`，本轮仅允许修改目录内以下四份现有文件；两个 INTERVAL 脚本（`DEV-INTERVAL.sql`、`PRODUCTION-INTERVAL.sql`）保持不变。待复审/发布文件：
  1. `APPROVAL.md`
  2. `BACKUP-VERIFY-RECOVERY.md`
  3. `DEV-BATCH-CHECK.sql`
  4. `PRODUCTION-BATCH-CHECK.sql`
- 未授权且未执行 `git add`、Commit、Push；复审与发布授权另行处理，发布后仍不自动进入数据库执行。真实导出、解码和恢复可用性尚待另批验证。
