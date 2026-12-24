# SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001

## 1. 范围与结论

2026-12-24，按项目负责人专项授权与批准版本 `30507d63b1e262f768d0316bfffdf5c2c4342cd4`，在开发库执行中心端配置改版第 2 步迁移。任务开始时本地分支 `develop`，HEAD 为登记提交 `1466aa964cf8e8e05219d7cbd2d9f5de455293cf`，与 `origin/develop` 一致；仅既有 `.claude/settings.local.json` 修改保持原样，未读取、未修改、未暂存。

执行结果：开发库前检、CTAS 备份、结构变更、初始化与 003 定向修正、显式提交及独立后检全部通过，三份脚本各执行一次，无重跑。CTAS 备份表保留。未执行恢复、生产模板、服务操作或第 3 步。24 项专项验收（SC-RDAC-01～24）保持 `NOT_RUN`。

## 2. 授权与脚本校验

授权范围：迁移前只读核验、`CDC_SERVER_CONFIG` CTAS 全表备份、创建分类表、新增五列及注释、003 修正为 500、初始化分类及配置项展示信息、事务提交及迁移后核验。仅开发库，仅下列三个完整脚本，写入脚本限一次；不含恢复、生产执行或后续步骤。

三份脚本均位于 `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/`，执行前用 `git hash-object --no-filters` 对照批准 Git blob，全部字节一致，未编辑、拼接或重排：

| 脚本 | 批准 Git blob | 实际执行次数 | 结果 |
|---|---|---|---|
| `verify_readonly.sql` | `9fcda7a6d631b04dc748eb524ea28e189d10acca` | 1 | 退出码 0；`PRE_CHECK_ASSERT_OK`；`VERIFY_READONLY_PRE_SUCCESS_MARKER` |
| `migration_dev.sql` | `77846722f6f1a87fef45dbe2589ff0b646ba1639` | 1 | 退出码 0；STEP0→STEP6 标志齐全；`SERVER_CONFIG_REDESIGN_DB_PREPARE_001_DEV_MIGRATION_SUCCESS_MARKER` |
| `verify_post_readonly.sql` | `0cb97f21c784941f27bbd58be1666edf01b0ab42` | 1 | 退出码 0；`POST_CHECK_ASSERT_OK`；`VERIFY_POST_READONLY_SUCCESS_MARKER` |

每次均使用 SQL*Plus 独立新连接，核对实际退出码、完整输出与阶段标志，未出现 `ORA-`/`PLS-`/`SP2-` 等错误。执行日志保存在仓库外受限目录，未纳入 Git，不包含配置原值。

## 3. 现场与执行前核对

- 执行身份：`USER` 与 `CURRENT_SCHEMA` 均为 `CDC`；`DB_NAME`、`INSTANCE_NAME`、`CON_NAME` 为 `prod`；`SERVICE_NAME` 为 `prod.enmotech.com`；数据库字符集 `AL32UTF8`。连接目标为已登记 Oracle 19c 开发端点，`SERVER_HOST` 为 `snoopy-linux`。未访问生产、其他业务库、Kafka 或 ZooKeeper。
- 旧说明镜像无漂移：前检输出的 8 行 `DESC_SHA256` 与 `migration_dev.sql` 内批准常量逐行一致（001 `DFA9159B…`、002 `762A815D…`、003 `E4AE7AAE…`、004 `8EA5E22F…`、005 `31958F9F…`、006 `BAA6D653…`、007 `4B383B89…`、008 `612871FA…`），未重新导出。
- 写入窗口与写入方证据：负责人已批准执行窗口；服务器未见相关业务服务或外部 `sync-server` 进程；开发库可见 `CDC` 会话 3 个、活跃写入会话 0 个；未自行停启程序。外部 `sync-server` 源码与运行现场仍不可见，其对新增可空列的兼容性未核实，现场是否完全隔离未能证实；本项沿用了第 1 步缺口，作为未验证范围记录。
- 对象占用：执行前 `CDC_SERVER_CONFIG_BAK_R1`、`CDC_SERVER_CONFIG_CATEGORY` 均不存在，五个新列均未占用。
- 迁移前数据：唯一中心端 `Server001`；`CDC_SERVER_CONFIG` 8 行、8 个主子键、8 个不同键、无重复键与孤立行；003 唯一匹配且为纯整数 `OUT_OF_RANGE`（1 行，其他类别均为 0）；008 实际键唯一且为 `VALID_CANONICAL`，旧键 008 行数为 0。

## 4. 迁移各阶段结果

| 阶段 | 结果 |
|---|---|
| STEP 0 只读前置 | `STEP0_PRECHECK_OK: 8 rows, backup_name_free=1, 003=OUT_OF_RANGE_FIX_PATH, 008=VALID_CANONICAL` |
| STEP 0B CTAS 全表备份 | 创建 `CDC_SERVER_CONFIG_BAK_R1`（原六列全部数据）；`STEP0B_CTAS_BACKUP_VERIFY_OK: rows=8, distinct_pks=8, mismatch_ab=0, mismatch_ba=0` |
| STEP 1 分类表 | 创建 `CDC_SERVER_CONFIG_CATEGORY`；`STEP1_CREATE_TABLE_OK` |
| STEP 2 新增五列 | 为 `CDC_SERVER_CONFIG` 增加 `CATEGORY_ID`、`CONFIG_NAME`、`SORT_NO`、`CONTROL_TYPE`、`CONTROL_CONFIG`；`STEP2_ADD_COLUMNS_OK` |
| STEP 3 注释 | 九条注释创建完成；`STEP3_COMMENTS_OK` |
| STEP 4 单事务初始化 | 五类初始化、003 修正为 `500`、八行展示元数据初始化；`STEP4_IN_TX_VERIFY_OK: categories=5, rows=8, control_config_non_null=3` |
| STEP 5 显式提交 | 脚本执行 `COMMIT`，`Commit complete.`；未另行发送 COMMIT |
| STEP 6 提交后核对 | `STEP6_POST_COMMIT_VERIFY_OK`；`=== SERVER_CONFIG_REDESIGN_DB_PREPARE_001_DEV_MIGRATION_SUCCESS_MARKER ===` |

提交边界：STEP 0B、STEP 1–3 的 DDL/CTAS 由 Oracle 隐式提交并逐段确认完成标志；STEP 4 的 DML 在单一事务内完成并在 STEP 5 由脚本显式提交；STEP 6 在提交后重新只读核对。未执行恢复脚本或任何额外数据库变更。

## 5. 独立后检结果

`verify_post_readonly.sql` 通过，摘要如下（仅计数、布尔结论与分类，不输出配置原值或旧描述原文）：

- 结构：分类表 3 列、主键及非空约束、表与字段注释均符合；`CDC_SERVER_CONFIG` 五列与九条注释均存在；仅主键索引，无额外约束或索引。
- 分类数据：5 行分类，ID 去重 5；名称非空且字节长度合规；分布 KAFKA 2、PERFORMANCE 2、STORAGE 2、DDL 2、OTHER 0。
- 配置展示元数据：8 行均有有效分类；`CONFIG_NAME`、`CONFIG_DESC`、`CONTROL_TYPE` 无空白或长度违规；`CONTROL_CONFIG` 非空 3 行、空 5 行、无效 JSON 0、长度违规 0，共 8 个选项；`SORT_NO` 空值 0；可编辑标记分布 0 共 2 行、1 共 6 行。
- 003/008：003 当前为 `VALID_CANONICAL` 且 `VALUE_IS_500=1`；008 仍为 `VALID_CANONICAL` 且值与备份一致。
- 与 CTAS 备份比较：备份表 8 行、8 个不同主键、当前与备份主键关联 8 行；除 003 值外的其余七项值与全部非目标字段与备份比较不一致行数为 0；备份中 003 仍保留原值。
- 最终断言 `POST_CHECK_ASSERT_OK` 与 `VERIFY_POST_READONLY_SUCCESS_MARKER` 均出现。

## 6. 保留备份与未完成事项

- `CDC_SERVER_CONFIG_BAK_R1` 已保留，含原六列全部值（包含配置值），本次未覆盖、未复用、未删除；第 1 步形成的仓库外私有备份未改动，仍按受限权限保存。任何后续访问须遵守凭据与配置值不外泄要求。
- 未执行：`recovery.sql`、`migration_production.sql`、任何生产库操作、服务启停、构建、第 3 步及之后环节、正式验收。SC-RDAC-01～24 均为 `NOT_RUN`。
- 风险与未验证范围：外部 `sync-server` 对新增可空列的兼容性未核实；执行窗口依赖负责人批准与可见写入方检查，未见数据库侧强隔离机制；CTAS 备份表保留在开发库且包含配置值，需控制访问。
- 待负责人复审本报告并决定是否发布；本次未暂存、提交或推送任何 Git 变更。
