# SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1 修订报告

## 1. 任务与停止点

- 任务编号：`SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1`
- 分支：`develop`
- 登记/基准提交：`dae9cf769d3595451fe151968389a403df3ef484`（与 `origin/develop` 一致，未执行 fetch/merge）
- 前序首版提交：`9563a920d6acf834fab10f5d902b90b52d70d6bb`（保留其 `REPORT.md` 与两个提示词）
- 当前状态：R1 修订材料已准备，**待复审与发布授权**。工作区仅有本任务文件修改/新增；未授权且未执行 `git add`、`git commit`、`git push`。
- 本轮仅准备可审阅材料，**未执行任何数据库写操作**：无 CTAS、无 DDL、无 DML、无锁表、无匿名块执行、无过程/包调用、无迁移或恢复试跑。未连接生产库或其他业务库，未操作服务、Kafka、ZooKeeper，未重做或操作仓库外备份，未构建应用。
- `.claude/settings.local.json` 为任务开始前已有修改，本轮保持原样：不读取、不修改、不暂存、不提交。

## 2. 环境预检与只读核验

### 2.1 工具与 Git 现场

```text
git version 2.47.3
claude 2.1.143
sqlplus /opt/oracle/instantclient/sqlplus
SQL*Plus: Release 19.0.0.0.0 - Production, Version 19.31.0.0.0
LANG=en_US.UTF-8
branch=develop
HEAD=dae9cf769d3595451fe151968389a403df3ef484
remote develop=dae9cf769d3595451fe151968389a403df3ef484
```

工作区开始/结束时预存修改：`.claude/settings.local.json`（保持不动）；本任务修改/新增文件见 §8。

### 2.2 开发库身份（只读）

通过 `verify_readonly.sql` 阶段 0 实际返回：

```text
SESSION_USER=CDC
CURRENT_SCHEMA=CDC
DB_NAME=prod
SERVICE_NAME=prod.enmotech.com
INSTANCE_NAME=prod
CON_NAME=prod
SERVER_HOST=snoopy-linux
```

连接端点仅使用 `192.168.174.65:1521/prod.enmotech.com`（`CDC`）。脚本不含连接命令或密码。

### 2.3 预检实际计数（`verify_readonly.sql` 已执行，SQL*Plus 退出码 0）

| 检查项 | 实际返回值 |
|---|---|
| `CDC_SERVER_TABLE` / `CDC_SERVER_CONFIG_TABLE` | 1 / 1 |
| `CDC_SERVER_CONFIG_CATEGORY_TABLE` / `CDC_SERVER_CONFIG_BAK_R1_TABLE` | 0 / 0 |
| `TARGET_CATEGORY_COLUMN_COUNT` / `TARGET_NEW_CONFIG_COLUMN_COUNT` | 0 / 0 |
| `SERVER_ROWS` / `SERVER_DISTINCT_IDS` | 1 / 1 |
| `CONFIG_ROWS` / `CONFIG_DISTINCT_PKS` | 8 / 8 |
| `NULL_OR_BLANK_KEY` / `NULL_OR_BLANK_SERVER` / `ORPHAN_SERVER_ROWS` | 0 / 0 / 0 |
| `DUP_SERVER_KEY_ROWS` / `DUP_GLOBAL_KEY_ROWS` | 0 / 0 |
| 008 实际 Key `realtime-batch-enabled-database-types` 行数 / 旧 Key 行数 | 1 / 0 |
| 003 `MATCHING_ROWS` / `OUT_OF_RANGE` / `VALID_CANONICAL` / `VALID_NORMALIZABLE` / `NULL_OR_BLANK` / `FORMAT_ERROR` | 1 / 1 / 0 / 0 / 0 / 0 |
| 003 `WHITESPACE_PADDED` / `LEADING_ZERO` | 0 / 0 |
| 008 `MATCHING_ROWS` / `VALID_CANONICAL` / `VALID_NORMALIZABLE` / `NULL_OR_BLANK` | 1 / 1 / 0 / 0 |
| 008 `EMPTY_TOKEN_ROWS` / `UNKNOWN_TYPE_ROWS` / `INVALID_EMPTY_TOKEN_ROWS` / `INVALID_UNKNOWN_TYPE_ROWS` | 0 / 0 / 0 / 0 |
| 断言结果 | `PRE_CHECK_ASSERT_OK` |
| 成功标志 | `=== VERIFY_READONLY_PRE_SUCCESS_MARKER ===` |

- 1.6 节实际返回 8 行、均属 `Server001`、`DESC_IS_NULL=0`、`DESC_IS_BLANK=0`，每行均输出 `DESC_BYTES`、换行计数与 `DESC_SHA256`；未输出 `CONFIG_VALUE` 或 `CONFIG_DESC` 原文。
- 未输出、落盘到仓库或提交任何实际配置值；本地临时输出仅含元数据计数与摘要。
- `DATA_DEFAULT` 字典只读核实：开发库 `IS_EDITABLE` 的 `DATA_DEFAULT` 实际字节为 `31 0a`（即无引号单字符 `1`，长度 1）；旧表其余列默认值为空。由此脚本采用精确匹配 `v_def IS NULL OR v_def <> '1'`，不剥离引号、不忽略换行、不放宽校验。

### 2.4 未执行/未验证范围

- `migration_dev.sql`、`migration_production.sql`、`recovery.sql` 均未执行，仅静态复核与只读 SQL 预先核验；DDL、CTAS、DML、过程编译与运行结果、提交/回滚结果均未验证。
- `verify_post_readonly.sql` 依赖尚未创建的分类表、五个新列与 CTAS 备份表，只做静态复核，未执行；其断言与输出计数未通过真实数据库验证。
- 生产库连接、生产实际身份、生产独立镜像逐行摘要、生产备份、生产恢复方案及外部 sync-server 兼容性均未核实；`migration_production.sql` 仍为未执行的人工模板。
- SC-RDAC-01～24 仍为 `NOT_RUN`；未启动前后端、未做页面或联调验证。

## 3. 按复审问题逐项修订

### 3.1 声明顺序与本机子程序后变量（复审 §2.1）

- `migration_dev.sql`：STEP 0（44–56 行变量/常量，57 行起子程序）、STEP 0B（464–476 行）、STEP 1（563–568 行）、STEP 2（675–681 行）、STEP 3（784–788 行）、STEP 4（842–853 行）、STEP 6（1451–1459 行）均将变量/常量放在局部子程序之前。
- `migration_production.sql`：STEP 0（98–123 行）、STEP 1（558–562 行）、STEP 2（678–683 行）、STEP 3（799–802 行）、STEP 4（865–881 行）已调整声明顺序。
- `recovery.sql`：场景 B（141–145 行）、场景 C 预检块（289–292 行）、场景 C 主块（332–338 行）、提交后块（826–830 行）均将变量放在局部子程序之前。
- 验证方法：Python 静态扫描全部五个 SQL 文件中每个顶层 `DECLARE` 块，检查 `PROCEDURE`/`FUNCTION` 之后是否仍声明变量；结果全部 `ORDER_ISSUES=0`。未执行 PL/SQL 编译。
- `recovery.sql` 中 `STANDARD_HASH` 修订：`restore_target`（385 行）改为 SQL 上下文 `SELECT RAWTOHEX(STANDARD_HASH(v_orig_desc, 'SHA256')) INTO v_sha FROM dual` 后再比对；场景 B/场景 C 主块/提交后块的 SQL CTE 仍保持 SQL 上下文 `RAWTOHEX(STANDARD_HASH(...))`。

### 3.2 `verify_readonly.sql` 与独立后检入口（复审 §2.2）

- `verify_readonly.sql`：改为迁移前专用入口，不再引用未创建的 `CDC_SERVER_CONFIG_CATEGORY`、五个新列或备份表；删除原阶段 2 后检内容，避免迁移前执行落入后检。头部与执行边界已同步说明（1–13 行）。
- `RAW` 别名改为非保留名 `raw_value`；阶段 0 输出身份与对象存在计数（32–73 行），阶段 1 保留 1.1–1.8（78–316 行），最终断言使用运行时除零保护，仅通过后输出 `PRE_CHECK_ASSERT_OK` 与成功标志（319–367 行）。
- 新增独立后检入口 `verify_post_readonly.sql`：仅用于迁移后，引用新建分类表、五个新列与 `CDC_SERVER_CONFIG_BAK_R1`；包含身份/结构/注释/索引/数据/003/008/备份逐行比对与最终断言（详情见 §4.2）。
- 两文件均设置 `SET AUTOCOMMIT OFF`、`SET EXITCOMMIT OFF`，配置 `WHENEVER OSERROR EXIT 2 ROLLBACK`、`WHENEVER SQLERROR EXIT 3 ROLLBACK`；失败时在打印成功标志前以 SQL 错误退出，正常退出不顺带提交。
- 修正旧说明中“要求 003 迁移前后分类不变”的表述：未再保留该限制；后检按本任务批准语义检查 003 精确值 `500` 与 `VALID_CANONICAL`。
- 008 保留首尾/连续空 token 检测：`verify_readonly.sql` 1.8 与 `verify_post_readonly.sql` 2.5 均保留 token 级检查与原因类别统计。
- 实际验证：`verify_readonly.sql` 已对开发库只读执行通过（见 §2.3）；`verify_post_readonly.sql` 静态复核，未执行。

### 3.3 `DATA_DEFAULT` 精确匹配与空值安全（复审 §2.3）

- `migration_dev.sql` 与 `migration_production.sql`：`IS_EDITABLE` 默认值改为精确比较 `v_def IS NULL OR v_def <> '1'`；其余旧列默认值要求为 NULL。开发库字节级核实见 §2.3；生产模板注明如目标字典表示不同则停止复核。
- 恢复与恢复保护中的空值比较取消易碰撞占位符：`recovery.sql` 等脚本中不再使用 `NVL(col, '~')` 之类哨兵；`CONTROL_CONFIG`、`CONFIG_VALUE`、`CONFIG_DESC`、`SERVER_ID` 等采用 `IS NULL` 与 `IS NOT NULL AND ...` 组合（如 `restore_target` 的 399–405、433–448 行及现场/提交后核对 CTE）。

### 3.4 开发库 CTAS 与 003 定向修正路径（复审 §2.4）

- `migration_dev.sql` 已包含 R1 已确认方案的准备内容，但本轮未执行：
  - 前置只接受 003 唯一匹配且仍为纯整数越界的修正路径；若已合法或变为其他异常即停止；008 按实际 Key 检查且值保持不变；备份名 `CDC_SERVER_CONFIG_BAK_R1` 必须无冲突。
  - STEP 0B（456–551 行）：在任何原表变更前 `CREATE TABLE CDC_SERVER_CONFIG_BAK_R1 AS SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE FROM CDC_SERVER_CONFIG`；校验原表/备份表结构、行数 8、主键 8、六列双向 `MINUS` 差异为 0；备份保留，不删表/不覆盖/不自动复用。
  - STEP 1–3：分类表、五列及注释，逐步校验。
  - STEP 4（842–1441 行）：同一初始化事务内先插入五类、修正 003（`correct_003_value` 967–1039 行，匹配备份主键/归属/精确 Key/原值/仍越界条件，命中恰好 1 行，并额外以 `EXISTS` 关联备份），再初始化展示字段；事务内复核五类、八行、三组 JSON、八个选项、八行映射、003 精确值 `500`、备份其余七值及非目标字段（空值安全，含 NULL），并确认备份保留。核对通过后才进入 STEP 5 显式 `COMMIT`（1444–1446 行），STEP 6（1451–1696 行）独立提交后复查。
  - 阶段区分：CTAS 完成（STEP 0B）、DDL 部分完成（STEP 1–3）、DML 未提交（STEP 4 未到 STEP 5）、DML 已提交（STEP 5 之后）；出错即退出并回滚未提交事务，DDL/CTAS 隐式提交部分无法靠 ROLLBACK 撤销。
- 恢复同步：`recovery.sql` 场景 C 使用 CTAS 备份恢复原说明及 003 原值，并清除展示初始化与五条分类；原说明/003 原值不再依赖受限备份或外部参数文件（见 §4.5）。恢复脚本仍提示恢复后 003 回到原始越界值时与 `100～500` 的版本兼容风险及结构回退须另行审批。

### 3.5 生产模板的变更前说明保护（复审 §2.5）

- `migration_production.sql` 增加独立镜像逐行摘要参数 `EXPECTED_DESC_SHA_001`～`008`（53–60、68–75、83–90 行），绑定为 `P_EXPECTED_DESC_SHA_*`；`expect_sha`（128–137 行）要求非空、Trim 后为 64 位十六进制，否则停止；不预置开发库摘要或原文。
- STEP 0 与 STEP 4 均在事务/DML 前通过 SQL 上下文 `RAWTOHEX(STANDARD_HASH(CONFIG_DESC, 'SHA256'))` 校验当前旧说明与独立镜像预期一致（STEP 4 预检查 CTE 1120–1143 行）；`resolve_target` 与 `update_target`（968–1039 行）把旧说明摘要纳入定位与 UPDATE 的 `WHERE` 保护，并检查命中恰好一行；缺失、空白、格式无效或摘要不符均停止，不执行 UPDATE。
- 生产模板明确不自动将生产 003 改为 `500`、不套用开发库备份/数据、不整表覆盖；`SET EXITCOMMIT OFF` 防止正常退出提交。
- 未执行生产模板；生产现场逐行摘要、生产备份、生产恢复方案与外部 sync-server 兼容性仍未核实，保留为待人工确认事项。

### 3.6 恢复脚本的提交、独立会话与确认防护（复审 §2.6）

- `recovery.sql` 场景 A/B/C 均增加 `SET AUTOCOMMIT OFF` + `SET EXITCOMMIT OFF`（50、134、282 行），`EXIT 0` 不再顺带提交；保留 `WHENEVER OSERROR/SQLERROR` 非零退出与 ROLLBACK。
- 场景 B 明确限定在新独立会话执行；不执行 ROLLBACK 或任何写操作，未提交事务由原迁移会话处理；加强场景识别（分类表/列结构、展示列为空、003 仍为越界原值），并在发现已提交迹象时指向场景 C。
- 场景 C：移除 `ACCEPT PARAM_FILE`、`:M_DESC_001..008` 绑定变量及 `@&PARAM_FILE` 外部参数文件加载；改由 `CDC_SERVER_CONFIG_BAK_R1` 读取原说明和 003 原值且不打印。执行顺序为：独立只读块先核验身份与备份表存在（289–318 行）→ 再提示输入确认词（320–327 行）→ 主块再次核验身份、非空确认（`IS NULL`/`TRIM(...) IS NULL`/不等于 `DML_COMMITTED` 均停止，含空白绕过防护）与备份完整性（332–554 行）→ 校验现场匹配批准后像后按目标行更新（仅还原说明、003 原值及清空五列展示字段；不整表覆盖、不改其他七个值、不覆盖后来修改）→ 删除五条分类 → 事务内复核 → 显式 `COMMIT`（821 行）→ 提交后独立只读复查（826–919 行）。恢复完成或失败均保留备份表，结构回退须另行审批。

## 4. 各文件修订说明

### 4.1 `migration_dev.sql`（1696 行，修改）

- 头部任务/范围/前置/禁止事项更新为 R1：明确开发端点、对象、CTAS 备份名称与保留要求、003 定向修正路径、CTAS 与 003 改值为未来单独审批事项（1–41 行）。
- STEP 0 只读预检（44–452 行）：身份/环境、备份名冲突、结构/注释/默认值/索引/约束基线、八行映射、003 越界路径、008 实际 Key；输出 `STEP0_PRECHECK_OK`（451 行）。
- STEP 0B CTAS 全表备份及校验（456–551 行）；STEP 1 分类表、STEP 2 五列、STEP 3 注释；STEP 4 单事务初始化与 003 修正；STEP 5 显式提交；STEP 6 提交后独立复核；成功标志 `SERVER_CONFIG_REDESIGN_DB_PREPARE_001_DEV_MIGRATION_SUCCESS_MARKER`（1695 行）。
- 验证方法：Python 声明顺序检查 0 问题；括号/引号平衡检查 0 差异；哨兵/`RAW` 别名扫描无命中；未执行。

### 4.2 `verify_post_readonly.sql`（363 行，新增）

- 独立迁移后只读入口，引用新建分类表、五个新列与 `CDC_SERVER_CONFIG_BAK_R1`；不落入迁移前流程。
- 阶段 0 身份/对象（1–70 行）；阶段 2 结构/注释/约束/索引、分类行、配置元数据、003/008 分类与精确值、备份逐行比较（含 NULL 安全）（约 72–278 行）；最终断言（279–360 行）要求五类、八行、三组 JSON、八个选项、八行映射、003 精确 `500`、008 有效、备份 8 行/8 主键/差异 0；通过后输出 `POST_CHECK_ASSERT_OK` 与 `=== VERIFY_POST_READONLY_SUCCESS_MARKER ===`（362 行）。
- 验证方法：静态复核 + 括号/引号平衡检查；因对象未创建，**未执行**。

### 4.3 `migration_production.sql`（1503 行，修改）

- 头部（1–33 行）说明生产模板定位、身份参数与独立镜像摘要参数、禁止事项、未核实项；参数采集与绑定（46–93 行）；注释/DDL/事务步骤同 R1 要求；成功标志 `SERVER_CONFIG_REDESIGN_DB_PREPARE_001_PROD_TEMPLATE_SUCCESS_MARKER`（1502 行）。
- 验证方法：Python 声明顺序检查 0 问题；括号/引号平衡检查 0 差异；未执行，未连接生产库。

### 4.4 `recovery.sql`（922 行，修改）

- 头部（1–35 行）更新 R1、CTAS 备份依赖、A/B/C 场景边界、无外部参数文件、确认与校验要求、`EXITCOMMIT OFF`。
- 场景 A（39–116 行）：只读字典诊断，增加备份表/列存在计数，`EXIT 0` 不提交。
- 场景 B（119–264 行）：独立会话只读核对，增加备份结构/行数/主键与未提交 003 识别，明确不代替原会话回滚。
- 场景 C（267–919 行）：身份/备份预检、确认提示、主事务恢复、显式 `COMMIT`、提交后复核；恢复警告明确 003 原始越界值与新版本兼容风险、备份保留及结构回退须另行审批。
- 验证方法：Python 声明顺序检查 0 问题；括号/引号平衡检查 0 差异；无 `PARAM_FILE`/`M_DESC_`/`backup_rows.hex`/外部参数加载；SQL 上下文哈希与常量集合核对；未执行。

### 4.5 跨脚本一致性

- 统一引用 `CDC.CDC_SERVER_CONFIG`、`CDC.CDC_SERVER_CONFIG_CATEGORY`、`CDC.CDC_SERVER_CONFIG_BAK_R1`；开发库三脚本与前后检脚本的身份/环境判定一致。
- 原说明摘要常量集合在 `migration_dev.sql` 与 `recovery.sql` 中一致（均 8 条），生产模板不内嵌任何环境摘要。
- 003/008 键名与分类/展示字段名称在五个脚本中一致；`verify_readonly.sql` 与 `verify_post_readonly.sql` 均不输出配置值原文。
- 脚本中未发现数据库连接命令、密码、实际 `CONFIG_VALUE` 原文或私有备份文件路径；未发现 `AS RAW` 别名与 `NVL(..., '~')` 哨兵。

## 5. 待审批 SQL 与执行边界（本轮均未执行）

### 5.1 执行身份与对象

- 目标：开发库 `192.168.174.65:1521/prod.enmotech.com`，会话身份/环境须满足 `USER/SCHEMA=CDC`、`DB_NAME=prod`、`SERVICE_NAME=prod.enmotech.com`、`INSTANCE_NAME=prod`、`CON_NAME=prod`。
- 业务对象：`CDC.CDC_SERVER`、`CDC.CDC_SERVER_CONFIG`；拟建 `CDC.CDC_SERVER_CONFIG_CATEGORY`；备份 `CDC.CDC_SERVER_CONFIG_BAK_R1`（仅创建/读取/保留）。
- 预计影响（未来获批并执行时）：创建分类表 1 个、为配置表增加 5 列及注释；初始化 5 条分类与 8 条展示元数据；将 003 `CONFIG_VALUE` 由原纯整数越界值定向改为字符串 `500`；生成并保留 8 行×6 列备份；其余七个值及非目标字段不变；不修改其他表、不建额外约束/索引/选项表。

### 5.2 建议顺序与停止/恢复条件

1. 先运行只读预检 `verify_readonly.sql`（已核验通过）；确认唯一归属、八键映射、结构/注释/默认/索引、原说明摘要、003 越界路径、008 实际 Key 与备份名无冲突。
2. 未来**单独审批**后执行 `migration_dev.sql` STEP 0B 的 CTAS 全表备份（备份名 `CDC_SERVER_CONFIG_BAK_R1`；同名即停，禁止覆盖/删表/复用）；校验 8 行、8 主键、六列双向一致，失败即停并保留现场。
3. 未来**单独审批**后执行 `migration_dev.sql` STEP 1–3 结构 DDL（隐式提交；部分失败停止评估，不盲重跑）；确认 DDL 完整后再执行 STEP 4 事务内初始化与 003 定向修正、STEP 5 显式提交、STEP 6 提交后复查；提交后执行 `verify_post_readonly.sql`。CTAS 与 003 改值均为未来单独审批事项，本轮仅准备脚本。
4. 恢复：按 `recovery.sql` 场景区分处理：DDL 部分完成走 A（只读停止，结构回退另行审批）；DML 未提交走 B（新独立会话只读，原会话处理回滚）；DML 已提交且另获恢复授权且现场仍匹配批准后像走 C（按备份恢复说明/003 原值、清空展示初始化、删除五条分类，保留备份，不整表覆盖）。C 的恢复后 003 原始越界值存在版本兼容风险，且结构回退须另行审批。

### 5.3 明确未获授权的未来事项

- R1 材料发布（git 暂存/提交/推送）尚未授权。
- 开发库 STEP 0B CTAS 全表备份尚未授权；禁止执行。
- 开发库迁移及 003 改 `500` 尚未授权；禁止执行。
- 恢复脚本、生产模板及任何生产写入尚未授权；禁止执行。
- 页面权限、生产数据、业务值域与正式基线本轮均未修改。

## 6. 拟发布文件清单（等待发布授权）

1. `docs/features/server-config/README.md`（仅第 1 步状态及 R1 任务行）
2. `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/migration_dev.sql`
3. `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/migration_production.sql`
4. `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/recovery.sql`
5. `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/verify_readonly.sql`
6. `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/verify_post_readonly.sql`（新增）
7. `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/R1-REPORT.md`（新增）

保留未改动：首版 `REPORT.md`、`docs/features/server-config/prompts/SERVER-CONFIG-REDESIGN-DB-PREPARE-001.md`、`SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1.md`，以及既有 `.claude/settings.local.json` 修改（不纳本任务发布范围）。

## 7. 结构化结果

```text
AGENT_TASK_RESULT_BEGIN
status=SUCCESS
task_code=SERVER-CONFIG-REDESIGN-DB-PREPARE-001-R1
branch=develop
base_commit_id=dae9cf769d3595451fe151968389a403df3ef484
result_commit_id=NOT_APPLICABLE
env_check_status=SUCCESS
backend_build_status=NOT_APPLICABLE
frontend_build_status=NOT_APPLICABLE
database_write_status=NOT_REQUESTED
zookeeper_write_status=NOT_REQUESTED
push_status=NOT_APPLICABLE
changed_files=docs/features/server-config/README.md,docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/migration_dev.sql,docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/migration_production.sql,docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/recovery.sql,docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/verify_readonly.sql,docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/verify_post_readonly.sql,docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/R1-REPORT.md
error=
AGENT_TASK_RESULT_END
```

未决事项：等待负责人复审及发布授权；等待未来分别审批开发库 CTAS、迁移/003 改值；生产模板执行、生产备份、生产恢复及 sync-server 兼容性待另行核实；SC-RDAC-01～24 仍为 `NOT_RUN`。
