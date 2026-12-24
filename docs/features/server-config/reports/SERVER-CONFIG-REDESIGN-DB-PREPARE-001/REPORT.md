# SERVER-CONFIG-REDESIGN-DB-PREPARE-001 执行报告

## 1. 现场与版本

- 任务：`SERVER-CONFIG-REDESIGN-DB-PREPARE-001`（中心端配置分类卡片改版第 1 步：只读核验、仓库外受限备份、迁移与恢复材料准备）。
- 分支：`develop`；同步前 `HEAD`：`81f82a900330ab9bf37e480cd9e1029fdd9228f7`；同步后与实际执行版本 `HEAD`：`e15157fc3c03b7e0124c4b2529e7c3ddacd34da6`。登记提交的父提交为 `7c08af4a219e04f0382e73aaf85c1128124cf6ba`（详细设计批准及任务基准），未将基准提交误作提示词版本。
- 远端关系：`git fetch origin develop` 后已核对登记提交在远端历史内，执行安全快进；当前 `HEAD` 与 `origin/develop` 均为 `e15157fc3c03b7e0124c4b2529e7c3ddacd34da6`，无分叉。
- 提示词：`docs/features/server-config/prompts/SERVER-CONFIG-REDESIGN-DB-PREPARE-001.md`（登记提交内）。
- 工作区：任务开始前已存在 ` M .claude/settings.local.json`；该文件未被读取、修改、覆盖或暂存。本任务未执行 `git add`、`commit`、`push`、强推或清理。
- 基线核对：已按 `docs/baseline/README.md` 与功能 README 阅读项目级六份基线，以及 server-config 的 REQUIREMENTS §21、ACCEPTANCE §7、DATABASE §19、DESIGN §20、API §12、UI §21 与引用的原有值校验；并核对 `ServerConfigEditableKey`、`ServerConfigValueValidator`、`configRules.ts` 等现有实现。
- 环境预检：`git`（`/usr/bin/git` 2.47.3）、`claude`（2.1.143）、locale `en_US.UTF-8`、SQL*Plus（`/opt/oracle/instantclient`，19.31.0.0.0）通过；本任务为文档与数据库只读预检，无需构建、启动服务或执行应用测试。
- 交付状态：本地材料已准备，待复审；未执行迁移、恢复或正式验收。README 仅更新本任务行与第 1 步状态；专项验收 24 项保持 `NOT_RUN`。

## 2. 实际执行的只读核验

- 仅连接开发环境，核对会话身份与 Schema：`USER=CDC`、`CURRENT_SCHEMA=CDC`、`DB_NAME=prod`、`SERVICE_NAME=prod.enmotech.com`、`INSTANCE_NAME=prod`、`CON_NAME=prod`；仅使用 `SELECT`、只读 `WITH` 查询与字典视图，未执行任何 DDL、DML、CTAS、授权、锁表、匿名块、过程或包调用；未访问生产库、其他业务库、Kafka、ZooKeeper。
- 对象与旧结构：`CDC.CDC_SERVER_CONFIG` 存在，6 个可见列定义与基线一致；`ID_SERVER_CONFIG` 为 `VARCHAR2(32 BYTE)` 非空，`SERVER_ID`、`CONFIG_KEY`、`CONFIG_DESC`、`CONFIG_VALUE` 为可空 `VARCHAR2`（其中 `CONFIG_DESC` 为 `VARCHAR2(1024 BYTE)`，`CONFIG_VALUE` 为 `VARCHAR2(64 BYTE)`），`IS_EDITABLE` 为 `CHAR(1 BYTE)`、默认 `'1'`；表注释为空；6 列注释核对一致；主键 `PK_CDC_SERVER_CONFIG` 约束与唯一索引存在，另有系统命名非空检查约束；无触发器、无依赖对象。`CDC_SERVER_CONFIG_CATEGORY` 与五个新列在迁移前均不存在。
- 数据完整性（仅计数与脱敏映射）：`CDC_SERVER` 1 行（`Server001`）；`CDC_SERVER_CONFIG` 8 行，全部归属 `Server001`，8 个不同主键，配置键为批准的 8 个实际 Key，无缺失、空白、重复、多匹配、孤立或额外记录；旧 008 键 `realtime-insert-batch-enabled-database-types` 为 0 行，实际键 `realtime-batch-enabled-database-types` 为 1 行。
- 003 `snapshotBatchSize`：匹配 1 行；`OUT_OF_RANGE` 1 行，其余 `VALID_CANONICAL`、`VALID_NORMALIZABLE`、`NULL_OR_BLANK`、`FORMAT_ERROR` 均为 0；空白填充 0、前导零 0。按新规则 100～500（含端点）判定为不兼容，属第 2 步阻断。查询内部引用 `CONFIG_VALUE`，仅输出计数与原因类别，未输出实际值或规范化结果。
- 008 `realtime-batch-enabled-database-types`：匹配 1 行；`VALID_CANONICAL` 1 行，`VALID_NORMALIZABLE`、`NULL_OR_BLANK`、空 token、未知类型、非法类别均为 0；未输出实际值或规范化结果。
- 原始 `CONFIG_DESC` 备份统计：8 行均非空非空白；字节长度按主键依次为 24、24、195、188、246、43、63、265；含 LF 的行 4 行，CR 0 行；本轮只读查询未输出原文。
- 代码现状核对：当前仓库可见读写代码使用显式列映射，未发现针对两表的无列名 `INSERT` 或 `SELECT *`；现有编辑键与范围校验仍为旧实现，本次未修改代码。外部 `sync-server` 源码或依赖不可见，无法核实其兼容风险，列为缺口，未宣称验证通过。

## 3. 受限备份与离线验证摘要

- 已在服务器当前账号私有、持久且位于仓库外的新目录完成备份（目录位置另行回传负责人，未写入本报告或仓库）。新目录权限 700，文件权限 600，创建时使用 umask 077，未覆盖旧备份。
- 仅保存迁移涉及的原结构、列默认值/注释、目标记录 `ID_SERVER_CONFIG`、`SERVER_ID`、`CONFIG_KEY`、`CONFIG_DESC`；`CONFIG_DESC` 使用可逆 hex 保留原始字节、空值、空格与 LF/CRLF；未包含 `CONFIG_VALUE`、其他业务字段、凭据或连接串。备份共 5 个文件（结构快照、默认值快照、行数据 hex、SHA-256 清单、清单元数据）。
- 验证结果：记录数 8、主键去重 8、归属 `Server001`、键与只读结果一致；离线解码 8 行并与只读统计逐项比对一致；无空/空白说明；LF 行 4、CR 0；未输出原文。文件权限、大小与 SHA-256 清单核验通过（`sha256sum -c` 通过）。
- 边界：仅完成可读性与清单核对，**未执行恢复演练**；备份仅代表本次快照，不能覆盖后续变更。第 2 步须协调暂停元数据维护，重新比对变更前镜像；若漂移则停止并重新评估。禁止自动删除备份。

## 4. 与既有基线/实现的差异及风险

1. **003 存量值阻断**：新规则 100～500，当前开发库匹配 1 行且判定 `OUT_OF_RANGE`。`migration_dev.sql` 的 STEP 0 与 STEP 4 事务前复查会主动失败停止，因此不得直接执行第 2 步。存量值处理不在本任务授权内，需另行评估与批准，不得展示、猜测或套写旧值/旧 Key。
2. **008 映射**：实际键为 `realtime-batch-enabled-database-types`，当前值为合法已规范；旧拼写键为 0 行。脚本按实际键定位，不按历史编号 008 直接套写。
3. **新增注释文字**：新表/新列的 9 条中文注释为本材料提出的建议值（数据库基线未逐条固定文字），已与现有物理注释（如 `CONFIG_DESC` 保持 `配置项描述`）区分；需复审确认。
4. **旧 `CONFIG_DESC` 状态保护**：`migration_dev.sql` 使用备份镜像中每行原说明的 SHA-256 摘要作为更新前置保护（脚本仅含摘要，不含原文）；`migration_production.sql` 不预置任何环境旧值或摘要，生产执行前必须以生产受限镜像完成停写窗口核对与漂移复核。
5. **外部兼容性缺口**：`sync-server` 等外部程序源码不可见，新增可空列及 `SELECT *`/无列名 `INSERT` 的潜在兼容性未验证；执行前需在具备现场条件时补充核对。
6. **生产模板边界**：`migration_production.sql` 仅作人工审阅模板，未接生产库；身份由执行时人工输入，中心端 `SERVER_ID` 和八项主键按现场唯一映射解析，不含开发库 ID 或 `Server001`。在生产完成独立备份、身份/映射核验和审批前不得执行。生产恢复模板未在本任务准备，须另行按生产镜像与授权材料处理。
7. **恢复边界**：`recovery.sql` 按开发库现场编写；恢复 C 场景依赖私有镜像生成的绑参文件（禁止写入仓库或 SQL），并校验长度、SHA-256 与初始化现场；如存在后来修改、结构不完整或参数不符将停止。结构/注释回退不自动执行，须单独评审和授权；不得自动删表删列。
8. **静态验证边界**：写入脚本未连接数据库试跑，SQL 语法与执行路径仅经静态复核；只读查询已实际执行。备份未做恢复演练。

## 5. 脚本次序与执行身份/对象

- 执行身份与对象（开发环境）：会话用户与当前 Schema 为 `CDC`；`DB_NAME/SERVICE_NAME/INSTANCE_NAME/CON_NAME` 为 `prod` / `prod.enmotech.com` / `prod` / `prod`；涉及对象 `CDC.CDC_SERVER`、`CDC.CDC_SERVER_CONFIG`，以及拟新建 `CDC.CDC_SERVER_CONFIG_CATEGORY`。本次只读核验未输出连接凭据。
- 建议次序（均须另获对应授权后执行）：
  1. 迁移前只读复核：执行 `verify_readonly.sql` 阶段 0 与阶段 1；确认身份、结构、唯一映射与两键兼容分类。
  2. 第 2 步迁移前：协调暂停元数据维护，重新比对私有镜像无漂移；核对执行身份；执行 `migration_dev.sql`（STEP 0 只读前置 → STEP 1 建表 → STEP 2 增五列 → STEP 3 注释 → STEP 4 单事务初始化 → STEP 5 明确提交 → STEP 6 提交后核对）。任一步失败即停止；DDL 隐式提交部分不可靠 ROLLBACK 撤销，DML 未提交由错误退出回滚。当前 003 不兼容将在 STEP 0 停止。
  3. 迁移后只读复核：`verify_readonly.sql` 阶段 0 与阶段 2（仅结构建好后），并原样重跑阶段 1.7 与 1.8 核对 003/008 计数与分类不变。
  4. 生产模板：人工审阅 `migration_production.sql`，仅在具备生产现场身份、唯一映射、生产受限镜像、停写窗口和单独审批后考虑执行；本任务未连接生产库。
  5. 恢复：按实际阶段仅选择 `recovery.sql` 的 A（DDL 部分完成，只读诊断后停止）、B（DML 未提交，只读核对并由原会话回滚）、C（DML 已提交，单事务受控恢复 + 明确提交）之一；禁止整文件无差别执行。C 场景需授权人员在仓库外私有目录按镜像生成绑参文件，绑定原 `CONFIG_DESC` 字节，缺失或校验失败即停止。

## 6. 预计影响与失败停止点

- 预计影响（若未来获批执行成功）：新建 1 张分类表（3 列、主键）；为 `CDC_SERVER_CONFIG` 增加 5 个可空无默认值新列；补充 9 条表/列注释；插入 5 条分类；更新 8 条配置记录的展示字段与说明（`CONTROL_CONFIG` 非空 3 行、为空 5 行；各分类行数 2/2/2/2/0）。不修改 `CONFIG_VALUE`、`CONFIG_KEY`、`IS_EDITABLE`、`SERVER_ID`、`ID_SERVER_CONFIG`；不删表删列，不建选项表、物理外键、JSON 约束或额外业务索引。
- 失败停止点：
  - `migration_dev.sql`：STEP 0 身份/对象存在性/旧结构注释约束索引/无触发器依赖/唯一中心端/8 行 8 键/主键归属编辑标志/原说明摘要/003 与 008 兼容性；STEP 1/2/3 的 DDL 后结构、列、默认值、约束、索引、注释核对；STEP 4 事务前复查、受保护更新每行恰好命中 1 行（主键、归属、键、编辑标志、原说明摘要、五列为空）、事务内计数/JSON/LENGTHB/分类引用/逐行与分类逐项核对；STEP 5 仅在 STEP 4 通过后执行；STEP 6 提交后只读核对。SQL*Plus `WHENEVER SQLERROR/OSERROR` 出错退出并回滚未提交 DML。
  - `migration_production.sql`：除上述外，执行身份参数为空或不符、唯一中心端/8 行 8 键不满足、存在旧 008 键、任一现场映射不唯一均停止；不预置旧说明摘要，需依赖生产镜像现场核对。
  - `recovery.sql`：A 只读诊断后停止；B 仅只读核对，检测到已提交 DML 时停止并转向 C；C 需显式确认、私有绑参齐全且长度/SHA-256 一致、现场仍为本轮已提交初始化状态且无后续修改，否则在写入前或事务内停止并回滚。
- 恢复前提：明确当前变更阶段；具备私有备份镜像及受控绑参；身份与环境核对通过；结构完整（C 场景）；无后续修改；已获单独恢复授权；结构回退另评审。

## 7. 仅静态复核范围与待批准事项

- 仅静态复核：本报告所列迁移/恢复脚本的语法与执行守卫、SQL 对象引用和前向引用、敏感信息与连接串排除、编号/Key 映射和脚本分段；未在数据库执行写入脚本，未做恢复演练，未构建或启动服务。
- 已实际执行：开发库只读核验（含只读字典与内部引用 `CONFIG_VALUE` 的 003/008 计数查询，不输出值）、受限备份创建与离线摘要/解码核对、仓库外备份清单校验。
- 待批准/待确认：
  1. 003 存量值 `OUT_OF_RANGE` 的第 2 步阻断处理方案与授权（需单独任务/审批，不得由本材料自动处理）。
  2. 新增表/列中文注释文字复审确认。
  3. 本报告与四份 SQL 材料复审；材料发布授权（本任务未发布、未暂存）。
  4. 第 2 步数据库写入单独授权、元数据维护暂停与镜像漂移复核安排。
  5. 外部 `sync-server` 等消费方兼容性核对；生产模板的现场条件与生产专属备份/恢复材料另行评审。
- 专项验收 24 项仍全部 `NOT_RUN`；本任务成功与否均不授予数据库写权限。
