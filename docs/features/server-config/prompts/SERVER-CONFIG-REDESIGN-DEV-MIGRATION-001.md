# SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001

## 1. 第 2 步专项授权

2026-12-24 项目负责人明确批准按已复审提交 `30507d63b1e262f768d0316bfffdf5c2c4342cd4` 执行开发库 CTAS 全表备份、DDL、DML、003 修正、事务提交及前后核验。仅本次、仅开发库、仅下列三个完整脚本，写入脚本限一次。历史脚本头部的待审批状态由本次专项批准补足，无需再次请求同一授权。登记提交由负责人启动指令指定。未授权恢复、生产执行、服务操作或后续步骤。

目录 `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/`。按表中顺序使用 SQL*Plus，每个脚本独立新连接。

| 文件 | 批准 Git blob | 用途 |
|---|---|---|
| [verify_readonly.sql](../reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/verify_readonly.sql) | `9fcda7a6d631b04dc748eb524ea28e189d10acca` | 迁移前只读核验 |
| [migration_dev.sql](../reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/migration_dev.sql) | `77846722f6f1a87fef45dbe2589ff0b646ba1639` | 开发库迁移及脚本内校验、提交 |
| [verify_post_readonly.sql](../reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/verify_post_readonly.sql) | `0cb97f21c784941f27bbd58be1666edf01b0ab42` | 独立后检 |

## 2. 现场检查

- 进入 /agent/cdc-config-platform，按 CLAUDE.md §3、§5、§6、§8–13、§20–23 核对环境、分支、同步前 HEAD、暂存区、工作区、实时远端。仅 develop，按转发授权执行 git fetch origin develop，必要时 git merge --ff-only FETCH_HEAD。记录同步后版本，核对登记提交的父版本、任务文件、README 和批准依据，无关后续提交不需回退。保护既有 .claude/settings.local.json 等个人修改，不读取其内容。分叉、重叠、版本或权限无法核实则暂停相关操作。
- 从 docs/baseline/README.md 读完规定项目基线，经功能索引进入 server-config/README.md，核对 REQUIREMENTS §21、ACCEPTANCE §7、DATABASE §19、DESIGN §20、API §12、UI §21 及适用项目数据库基线。阅读准备目录中的 REPORT.md、R1-REPORT.md、R2-REPORT.md、三个执行脚本及 recovery.sql 的恢复边界。核对批准提交、登记提交和工作副本文件，使用 git hash-object --no-filters 对照表中 blob，字节不一致不得执行。禁止编辑、拼接、重排脚本或绕过断言。
- 只连已登记 Oracle 19c 开发端点 192.168.174.65:1521/prod.enmotech.com。USER 与 CURRENT_SCHEMA 为 CDC，DB_NAME、INSTANCE_NAME、CON_NAME 为 prod。核实连接目标、服务、身份和中文字符集。禁止仅凭服务名判断环境。CDC_SERVER 只读。确认相关写入处于暂停窗口，核实可见写入方和外部 sync-server 对加列的兼容性或当前开发现场隔离情况。记录依据及未验证范围，不自行停启程序。核对旧说明镜像与现场无漂移，不重新导出。存在活动冲突、不可确认的目标或已执行迹象时不要写入。
- 保持凭据、私有备份、配置值及未脱敏输出在仓库之外。不打印连接串和原值。允许必要的只读身份、字典及目标表聚合核对，不访问生产、其他业务库、Kafka 或 ZooKeeper。

## 3. 执行顺序与判定

1. 先运行前检，确认退出码 0、PRE_CHECK_ASSERT_OK 及 VERIFY_READONLY_PRE_SUCCESS_MARKER。核实唯一 Server001、8 行及 8 键、旧结构和映射、003 唯一纯整数越界、008 实际键合法、备份名与分类表及五列未占用。若 003 已合法、缺失或其他异常，停止并报告，不能套写。
2. 完整执行 migration_dev.sql 一次，遵循脚本自身顺序。STEP 0 再检查身份、结构、原说明摘要等。STEP 0B 创建 CDC_SERVER_CONFIG_BAK_R1，含原六列全部值，核验八行、主键唯一、双向差集均零。不得覆盖、复用或删除备份。STEP 1–3 新建 CDC_SERVER_CONFIG_CATEGORY、为 CDC_SERVER_CONFIG 增加五列、补九条注释。DDL 可隐式提交，逐段记录完成标志。
3. 同一文件 STEP 4 在单一 DML 事务内插入五类、将唯一仍越界且与备份匹配的 003 snapshotBatchSize 修正为字符串 500，初始化八行展示字段及说明。确认三组 JSON、八个选项、分类行数 2/2/2/2/0，其余七项值与所有主键、归属、键、编辑标记不变。STEP 5 仅在事务内断言通过后由脚本显式提交。STEP 6 核对提交后状态，检查 STEP6_POST_COMMIT_VERIFY_OK 及 SERVER_CONFIG_REDESIGN_DB_PREPARE_001_DEV_MIGRATION_SUCCESS_MARKER。不要另发 COMMIT。
4. 迁移成功后执行独立后检，确认 POST_CHECK_ASSERT_OK 及 VERIFY_POST_READONLY_SUCCESS_MARKER，复核结构、分类关联、003 精确值、008 合法且未变化、七项值及非目标字段与备份一致。只回传计数、布尔结论与分类，保留 CTAS 表和原私有备份。

每次核对 SQL*Plus 实际退出码、完整阶段标志、断言以及 ORA-/PLS-/SP2- 等错误，不以管道末端退出码代替。遇异常或断连停止后续操作，不重跑写脚本。记录最后确认阶段、已存在对象、事务提交或回滚证据。若提交结果未知，只读核对后如实报告，不能推定已回滚。后检失败不重复提交。仅按脚本处理未提交事务，禁止执行 recovery.sql、生产模板、补写、删表删列、恢复演练或任何额外数据库变更。

## 4. 交付后停止

仅允许本地更新 docs/features/server-config/README.md 的第 2 步、当前状态与本任务行，新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md。记录实际版本、授权范围、执行身份核验、写入窗口、外部兼容性证据、三份脚本校验与实际执行次数、各阶段结果、提交边界、备份保留、未完成事项及风险。成功或异常均区分已执行与未执行，禁止把正式验收改为通过。24 项保持 NOT_RUN。

不修改程序、其他基线或原脚本，不构建、不启动服务。自查差异与新增材料，按 CLAUDE.md §22 回传结果块、简述和拟发布文件。负责人此次 Git 发布授权仅覆盖提示词与登记，不含 Agent 结果发布。不得暂存、提交或推送结果，禁止自动进入第 3 步。
