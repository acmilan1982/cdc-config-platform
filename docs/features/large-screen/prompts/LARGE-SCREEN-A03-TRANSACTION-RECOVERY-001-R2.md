# LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R2 · 修订 Oracle 默认用户继承授权检查

## 一、任务与授权

负责人已同意 R2。仅离线修订下列文件、静态验证、提交并普通推送至 origin/develop。完成后停止，等待远程复审。禁止连接 Oracle、Kafka、ZooKeeper，禁止运行 SQL、匿名块、构建或集成测试，禁止启停服务、读取凭据或操作现存资源。不得重跑 O1 的任何段。O1 段 C 只读复核须在 R2 远程复审后另行明确授权。O2-A、O2-B、O3、K1、K2、K3 均未获批。

在 /agent/cdc-config-platform 按 CLAUDE.md、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) §12.3、§21.5 与 [功能索引](../README.md) 接续。阅读[原任务](./LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001.md)、[R1](./LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R1.md) 及下列材料，历史指令仅供追溯。核对会话、进程、分支、HEAD、暂存区和工作区。保留既有 .claude/settings.local.json 修改，不查看其内容、不暂存、不覆盖。保留其他无关改动。

材料基准 `140d87f96df8ec322971fa2ee1cb552aedf01b17`。允许 git fetch origin develop，确认登记提交、祖先关系及待合入文件后，在 develop 安全执行 git merge --ff-only 至负责人转发的登记提交。已同步则跳过。若分叉、可能覆盖改动或任务范围冲突，停止并报告。不得强推、重置、变基或清理工作区。

## 二、现场与根因

以下源自负责人转交的 2026-12-17 O1 执行报告。批准版本 SETUP.sql blob 为 `b9269973da382df9c33de3f9cc613a7693ee1ad9`。CDC 段 A 和 LSA03TR01 段 B 均退出 0。用户 CREATED 为 `2026-12-17 20:20:37`，六表为空、七索引、68 个约束已创建，保留现场。CDC 段 C 退出 1，ORA-20015 unexpected object grants=1，其后断言未完整执行。只读诊断不能替代段 C。O1 本次执行结果为 FAILED，A03 历史子项保持 BLOCKED。不得修改历史证据或将本次静态检查描述为数据库实测。

[Oracle 19c 官方说明](https://docs.oracle.com/en/database/oracle/oracle-database/19/dbseg/managing-security-for-definers-rights-and-invokers-rights.html)中关于调用者权限的章节说明，新用户默认存在面向 PUBLIC 的 INHERIT PRIVILEGES ON USER 授权。它涉及调用者权限过程，不是六张表的读写授权。现场行因 GRANTOR 命中检查范围。保留这条授权，不做 GRANT、REVOKE 或重建。

## 三、仅允许修改以下五个文件

相对 docs/features/large-screen/，报告目录为 `reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/`。

| 文件 | 允许的改动 |
|---|---|
| [SETUP.sql](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/SETUP.sql) | 仅管理员段 C 的 ORA-20015、ORA-20055 两处 DBA_TAB_PRIVS 检查及紧邻说明，原行 753、819 |
| [CLEANUP.sql](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/CLEANUP.sql) | 仅段 A 的 ORA-20110 检查及紧邻说明，原行 130。段 C 删除用户后的 ORA-20166 原行 665 必须原样保留 |
| [PRECHECK.md](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/PRECHECK.md) | 标明历史快照与 O1 现场的区别，更新建后授权检查口径 |
| [APPROVAL.md](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md) | 同步 O1、O3 授权断言、实际执行结果、复核待批状态和修订记录。保留原批准版本、历史窗口和其他包边界 |
| [README.md](../README.md) | 仅回写本步骤 R2 行，记录静态修订完成待远程复审，链接材料 |

禁止新增文件，禁止修改 TEST-WRITES.sql、提示词、业务代码、测试、正式验收基线和历史报告。不得把修改后的脚本视为已获执行授权。

## 四、三处统一判定规则

保持 DBA_TAB_PRIVS 原始范围 `(GRANTEE = 'LSA03TR01' OR GRANTOR = 'LSA03TR01' OR OWNER = 'LSA03TR01')`。仅允许下列七列同时精确匹配的行出现零次或一次。

| GRANTEE | OWNER | TABLE_NAME | GRANTOR | PRIVILEGE | GRANTABLE | TYPE |
|---|---|---|---|---|---|---|
| PUBLIC | SYS | LSA03TR01 | LSA03TR01 | INHERIT PRIVILEGES | NO | USER |

1. 以同一条聚合查询计算范围内总数与精确匹配数。可将总数减去精确匹配数与 1 的较小值，写入现有 v_cnt。用 COUNT(CASE WHEN 七列全部相等 THEN 1 END) 计数，保证空集为零、任一比较为 NULL 时不计作匹配。保留原错误编号、失败退出和零异常行要求。
2. 不能仅按 PUBLIC、权限名、用户名或 TYPE 排除。禁止默认放过一行任意授权、忽略重复行或因 SQL 三值逻辑漏掉异常行。不得改变身份、权限、配额、表、索引、约束、行数、列授权、同义词、链接、触发器等检查。
3. DROP USER 后严格零残留，不应用例外。保持全部 DDL、脚本分段和执行顺序不变。不得用此次修订补跑、清理或绕过失败段。

## 五、静态验收与发布

- 离线逐处核对条件及差异，给出预期判定表。空集、仅一条精确行通过。仅一条异常行、精确行与异常行混合、重复精确行、范围内任一字段不符或 NULL 均失败。删除后存在任何范围内记录均失败。区分静态推演和实际执行。
- 对比登记版本，确认仅三处检查及其说明有变化，SETUP 段 A/B、CLEANUP 段 B/C、TEST-WRITES.sql 内容不变。核对文档链接、状态、凭据风险和 git diff --check。
- 仅按精确路径暂存本轮改动，检查 git diff --cached --name-only、git diff --cached --check 和完整暂存差异。确认无越界且远端未变化，授权创建一个 R2 提交并普通推送 origin/develop。遇冲突或失败保留现场并报告。
- 按 CLAUDE.md §22 回传结果块和同步前、登记、结果、远端完整 SHA，ahead/behind、修改清单、三处断言与删除后检查的对照、静态验证、未执行项和工作区例外。说明本轮未连接外部业务系统、未执行 SQL。推送后停止，等待 R2 远程复审及 O1 段 C 单独只读授权。
