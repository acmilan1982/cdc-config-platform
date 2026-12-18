# LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001 · 数据库变更审批材料

- 任务编号：`LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001`
- 分支：`develop`
- 编制日期：2026-12-18
- 工作版本：`1add707acc1cd6de905684836f7b93639f310b38`
- 材料性质：仅离线编制、待复审的审批材料与脚本；**不构成数据库执行授权**。本轮未连接数据库、Kafka、ZooKeeper，未执行任何 SQL，未进行真实备份或迁移，未修改业务代码，未 Commit/Push。
- 审批状态：
  - 包 A 开发库脚本：`PENDING_APPROVAL`
  - 包 B 开发库脚本：`PENDING_APPROVAL`
  - 包 A 生产人工脚本：`PENDING_APPROVAL`
  - 包 B 生产人工脚本：`PENDING_APPROVAL`

## 0. 已知决策与范围边界

负责人已确认：

1. 原 Oracle 日志表统计任务 `LARGE_SCREEN_STATS` 永久废弃，保留历史配置行及其原值；不改 `ENABLED`、不删行、不恢复调度，也不能据此断定其他主机、作业或旧映射都已退出。
2. 当前 Kafka 统计任务 `LARGE_SCREEN_KAFKA_STATS` 的 `BATCH_SIZE=1000` 保持不变；旧行 `BATCH_SIZE=100000` 保持不变。
3. 新增 `FLUSH_INTERVAL_SECONDS`，默认 60 秒。
4. 新 Kafka 配置默认 `BATCH_SIZE=5000` 仅通过后续明确列名和值初始化实现；本批不对既有行执行 `INSERT`/`UPDATE`，不更改共享默认 `200000`。
5. 本阶段保留原有全部 12 列及其约束，扩展后为 13 列；当前 `StatsTaskConfigEntity` 仍映射旧五列，换版与收缩旧列另批处理。

本批严格不包含：清表、删除旧列、删除旧配置行、禁用旧任务、修改 Kafka 位点、恢复历史统计、授权、服务切换、应用代码修改、`INSERT`/`UPDATE`/`DELETE`/`MERGE`/`TRUNCATE`。包 B 仅包含必需的 `DROP CONSTRAINT CK_CDC_STATS_CFG_BATCH`，且必须在新约束已启用并验证之后执行。

## 1. 两个独立审批包与完整脚本链接

本任务按两个**相互独立**的数据库变更审批包编制：包 A（新增间隔列）与包 B（批量范围约束）。每个包分别提供开发库脚本与生产人工脚本；四条执行路径均必须逐项获得人工明确执行授权，开发库审批不替代生产库审批，包 A 审批不替代包 B 审批。完整 SQL/PL/SQL 以下列文件为准（当前为工作区文件，尚未发布；审批人可直接查阅；摘要不替代完整脚本）：

| 审批包 | 执行环境 | 完整脚本 | 状态 |
|---|---|---|---|
| 包 A：新增 `FLUSH_INTERVAL_SECONDS` | 开发库 | [DEV-INTERVAL.sql](DEV-INTERVAL.sql) | PENDING_APPROVAL |
| 包 A：新增 `FLUSH_INTERVAL_SECONDS` | 生产人工 | [PRODUCTION-INTERVAL.sql](PRODUCTION-INTERVAL.sql) | PENDING_APPROVAL |
| 包 B：`BATCH_SIZE` 任务区分约束 | 开发库 | [DEV-BATCH-CHECK.sql](DEV-BATCH-CHECK.sql) | PENDING_APPROVAL |
| 包 B：`BATCH_SIZE` 任务区分约束 | 生产人工 | [PRODUCTION-BATCH-CHECK.sql](PRODUCTION-BATCH-CHECK.sql) | PENDING_APPROVAL |

备份、恢复与上线前提见 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md)。

### 1.1 包 A：新增 `FLUSH_INTERVAL_SECONDS`（开发库 / 生产人工）

**目标数据库和对象**

- 开发库：端点 `192.168.174.65:1521/prod.enmotech.com`，实例 `prod`，`DB_NAME=PROD`，`SERVICE_NAME=prod.enmotech.com`，`CON_NAME=prod`，会话用户 `CDC`，当前 Schema `CDC`，对象 `CDC.CDC_STATS_TASK_CONFIG`。
- 生产库：端点、服务、实例、`DB_NAME`、`CON_NAME`、会话用户、当前 Schema、对象属主、数据库版本前缀均由人工在执行前显式提供；脚本通过 `ACCEPT EXPECTED_*` 全部逐项核对，任一为空或冲突立即停止。生产脚本不含开发库端点或开发默认值。
- 两端共同校验：数据库版本 `19.x`、`OPEN_MODE=READ WRITE`、`DATABASE_ROLE=PRIMARY`、实例状态 `OPEN`、对象为有效表；库名本身不足以辨别环境，必须同时核对端点、服务、身份、对象与版本。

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

**预计影响行数 / 对象范围**

- 开发库：预检基线为 1 张表、12 列、2 行；首次执行新增 1 列、1 个用户命名 CHECK 及 Oracle 系统 NOT NULL 约束；两行新增列初始值为默认 60；原有 12 列定义与原值、7 个原用户 CHECK 约束及主键不变。不得修改任何既有行字段，不执行全表更新初始化。
- 生产库：不引用开发库两行快照；行数、列定义与约束在脚本执行前由只读快照动态记录并校验原字段不变；预计新增对象范围同为 1 列 + 1 命名 CHECK + 系统 NOT NULL 约束，任务配置行数以生产实际为准。
- 已存在且完全符合（类型/无精度标度/NOT NULL/默认值/注释/约束定义与状态/列引用/无冲突）时：复核后跳过，不覆盖已有合法值（允许合法非 60 值）；同名异构、部分完成、约束冲突或缺失注释等状态立即停止报告，不自动修复。

**风险说明**

- Oracle DDL 隐式提交；`ALTER` 与 `COMMENT` 之间可能因异常形成“列/约束已存在但注释缺失”的部分完成状态，脚本重跑会识别并停止，不自动修复。
- 表结构变更可能短暂持有表锁；配置表很小，但仍应避开业务高峰并确认无并发结构迁移。
- 新增列默认值和约束会作用于当时表内所有任务配置行（包括已废弃但仍保留的 `LARGE_SCREEN_STATS` 行），其原有 12 列字段保持不变；负责人已确认保留旧行原值。
- 当前实体仍映射旧五列，新增列对现有程序行为无影响；不触发服务切换或配置重载。
- 外部依赖（尤其 `DBA_MVIEWS.QUERY` 的 LONG 文本）尚未完成核实，详见第 3 节待决项。

**备份**

执行前按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 1、2 节完成定义与原值备份并校验可用性；另按第 3 节单独记录位点/五表一致语句快照（仅观察证据，不作回滚目标）。本轮尚未生成真实备份。

**失败恢复**

按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 4.1 节分阶段处置：首选保留兼容新增列，不自动删列；注释缺失在批准后人工补注释并复核；列异构/部分完成/冲突停止上报；任何纠正操作另行审批，禁止借恢复名义回拨位点或覆盖统计结果。

### 1.2 包 B：`BATCH_SIZE` 任务区分范围约束（开发库 / 生产人工）

**目标数据库和对象**

- 开发库：同包 A 的开发库目标与完整身份核验；对象 `CDC.CDC_STATS_TASK_CONFIG`。
- 生产库：同包 A 的生产人工显式参数核验规则，无开发库默认值；采用生产实际元数据与数据校验，不引用开发库快照。
- 两端均校验 `TASK_CODE` 非空、`BATCH_SIZE` 为 `NUMBER(10,0) NOT NULL`；开发库同时核对共享默认值 `200000` 基线，生产库记录并校验实际默认值不被改变；不修改列类型、精度、NOT NULL、默认值或原值。

**操作目的**

仅调整 `BATCH_SIZE` 的任务区分范围约束：

- 目标任务 `TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS'`：允许 `1`～`1000000`；
- 其他任务：保持 `1000`～`1000000`。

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
- 执行顺序：先只读验证原约束 `CK_CDC_STATS_CFG_BATCH` 定义/状态/引用列与数据；新增新约束并确认 `ENABLED`/`VALIDATED`/定义/列引用/数据合法后，才移除原约束 `CK_CDC_STATS_CFG_BATCH`，确保不存在无约束窗口。

状态区分：

- 未执行：原约束有效存在、新约束不存在；
- 双约束中间态：原约束与新约束均存在且有效；
- 已完成：原约束不存在、新约束有效；
- 异常：两者均缺失或任一约束定义/状态/引用列不符、同名冲突、其他用户 CHECK 冲突等，停止报告。

**预计影响行数 / 对象范围**

- 每端影响 1 张表上的 2 个约束对象（新增 1 个、移除 1 个原约束）；**0 行数据变更、0 列定义变更**。
- 开发库预检基线 2 行（目标任务与旧任务各 1 行）；生产库行数与其实际任务分布由脚本动态校验并输出。
- 原约束 `CK_CDC_STATS_CFG_BATCHES`（对应 `MAX_BATCHES_PER_RUN`）及其他约束不得混淆、不得修改。
- 已完成状态重跑跳过，不重复 DDL。

**风险说明**

- Oracle DDL 隐式提交；新增约束后删除原约束失败会停留在双约束中间态，但不存在无约束窗口；按恢复文档人工处置，不自动重试/改写。
- `BATCH_SIZE` 为 `NUMBER(10,0)`：Oracle 在写入/比较前按列标度舍入，本 CHECK 只能约束已存储的整数结果，**不能识别原始小数输入**（例如其他任务的 `999.6` 可能先舍入为 `1000` 再通过检查）。若需改变列类型或增加应用层整数校验，属于待决事项，不在本批脚本范围。
- 移除原约束后，目标任务在数据库层允许 `1`～`999`；旧任务与其他任务仍受 `1000`～`1000000` 限制。当前代码配置仍为 1000，本批不做应用切换。
- 恢复旧约束前若已出现小于 `1000` 的值，原约束无法在不修改数据的情况下恢复，必须停止上报，禁止自动改数。

**备份**

执行前按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 完成定义/原值备份、恢复可用性校验与单独位点/五表一致快照；本轮尚未生成真实备份。

**失败恢复**

按 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 4.2 节：新增失败无无约束窗口；双约束中间态可经复核后正向完成或回退；恢复旧约束前必须只读检查是否存在 `<1000` 值，冲突即停止；所有恢复动作均人工、分批、另行审批，不包含默认自动执行的破坏性恢复。

### 1.3 执行顺序

- 包 A 与包 B 相互独立：包 B 不依赖 `FLUSH_INTERVAL_SECONDS` 存在，包 A 不依赖包 B 的新约束；可分别单独审批与执行。
- 同一环境如计划先后执行，建议先包 A 后包 B，并在每个脚本完成后分别执行只读复核，不得将两个脚本自动串联执行。
- 开发库与生产库分别审批、分别备份、分别核验身份；警告：开发库端点是内网开发库，生产参数未知且禁止默认指向开发库。
- 每个脚本均设置 `WHENEVER SQLERROR EXIT SQL.SQLCODE` 故障停止；任一失败即停止并转入恢复评估。

## 2. 静态检查结果（非正式验收，未执行 SQL 或试写）

以下仅基于脚本文本与已确认规则的静态推演，未连接数据库、未运行 SQL、未执行试写；正式验收 `A48`–`A64` 均未执行，须在获批后的真实环境验证中记录。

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
| 已存在完全合规列且持有合法非 60 值 | 复核跳过，不覆盖 |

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

### 2.3 脚本差异与边界核查

- 开发库脚本：固定开发库五元身份与对象；包 A 断言预检 12 列基线、2 行（`LARGE_SCREEN_KAFKA_STATS`、`LARGE_SCREEN_STATS`）、原 7 个用户 CHECK 与主键、`BATCH_SIZE` 默认 `200000`；包 B 同样断言开发基线；均对原列/原行/其他约束做执行前后快照比对。
- 生产人工脚本：全部环境参数与对象属主由 `ACCEPT EXPECTED_*` 显式输入并逐项校验；不包含开发库端点、开发库 Schema 默认值或开发行快照常量；按生产实际元数据与数据动态校验并快照比对；生产包 B 记录并保持实际默认值，生产包 A 不假定开发默认值。
- 两端条件、约束名、状态机、失败停止与不变量一致；均无 `INSERT`/`UPDATE`/`DELETE`/`MERGE`/`TRUNCATE`，无删表/删旧列/禁用旧任务/位点回拨/授权/服务切换；包 B 仅包含验证新约束后删除原 `CK_CDC_STATS_CFG_BATCH` 的 DDL。
- 脚本不包含连接命令、密码或密钥；仅开发库脚本引用既有开发库端点用于身份核对（CLAUDE.md §11 已授权范围），生产脚本不引用开发环境。
- 静态检查不能证明实际 Oracle 字典文本格式与权限一定满足脚本断言；任何不匹配均应停止并报告，由负责人判断后另行审批。

## 3. 待决项与待核实项

1. 本材料仅为审批准备，**尚未获得任何数据库执行授权**；生产包与开发包均须分别人工明确同意。
2. 生产目标参数（端点/服务/实例/DB_NAME/CON_NAME/用户/Schema/对象属主/版本前缀）未知，须由负责人/执行人显式提供并由脚本核对；冲突或缺失停止。
3. 生产表实际定义、约束、默认值与数据尚未预检；须在生产执行前以只读核验确认，不得引用开发库两行快照。
4. 真实备份尚未生成、恢复可用性尚未演练；执行前须完成并核对 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 要求；配置原值恢复如需执行属另行审批写操作。
5. 前序只读预检 `DBA_MVIEWS.QUERY`（LONG）尚未核实，外部/动态依赖仍未知；上线前建议完成 [BACKUP-VERIFY-RECOVERY.md](BACKUP-VERIFY-RECOVERY.md) 第 5 节只读补核方法或由负责人明确接受该风险。本轮不重连数据库。
6. `BATCH_SIZE NUMBER(10,0)` 的小数舍入与是否修改列类型/增加应用层整数校验为待决事项，不得扩大本批脚本范围。
7. 新 Kafka 任务默认 `BATCH_SIZE=5000` 的显式初始化、后续删除旧五列/切换实体/服务切换均不在本批；旧任务 `LARGE_SCREEN_STATS` 保持 `ENABLED=1` 历史行不动、不恢复调度。
8. 当前静态检查与正式验收分开：`A48`–`A64` 未执行，实际数据库执行与结果验证需在获批后按正式验收流程单独记录。
9. 生产若发现原约束定义/名称/状态与脚本预期不一致，或存在其他用户 CHECK 冲突，脚本会停止报告；不得静默调整脚本范围。
