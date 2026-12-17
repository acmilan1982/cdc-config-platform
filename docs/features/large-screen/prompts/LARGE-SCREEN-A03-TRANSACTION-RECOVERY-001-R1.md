# LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001-R1 · 修订 A03 审批材料

## 目标与停止点

仅修订第一阶段审批材料，提交并推送后停止，等待负责人远程复审。此次授权只涵盖本任务文档、SQL 注释和指定 SQL*Plus 输出设置及其 Git 发布。O1、O2-A、K1、O2-B、K2、O3、K3 全部维持 PENDING_APPROVAL。不得执行原任务后续阶段，不解除 A03 历史子项 BLOCKED，不改变正式验收状态。

## 接续现场

1. 在 /agent/cdc-config-platform 按 CLAUDE.md 和 [项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md) §12.3、§21.5 核对所在阶段、进程和 Git 现场。记录同步前 HEAD、暂存区、工作区。已知本地 .claude/settings.local.json 有未暂存修改，禁止查看敏感内容、覆盖、暂存或提交它。保留其他无关改动。
2. 已审材料基准为 5986684cfd181f5636b2a3e3a39ca0d8237e9b9c。本轮允许 git fetch origin develop，核对负责人下发的登记提交、祖先关系和待合入文件，在 develop 无分叉、无覆盖风险时仅用 git merge --ff-only 快进到指定登记提交。若已同步则跳过。不得强推、重置、变基、清理或自动解决冲突。若远端又有变化，先核对影响，存在冲突或无法确认范围时停止并报告。
3. 读取 [功能索引](../README.md)、[原任务](./LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001.md)、[预检](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/PRECHECK.md)、[审批清单](../reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/APPROVAL.md) 和同目录三份 SQL。原提示词仅供理解范围。禁止重新预检外部系统、连接 Oracle/Kafka/ZooKeeper、执行任何 SQL 或匿名块、构建、运行测试、启停服务、修改业务代码或授权。不得新增临时账号或扩大 CDC 权限。

## 负责人转交的补充核查摘要

证据来源为 2026-12-17 Agent 在上述基准回传的只读核查报告。以下为摘要，不伪造原始查询输出、时间戳或证据路径。保留原预检历史及其证据边界，将当前结论与历史快照区分开。

- 已确认开发库 DB_NAME=PROD、实例 prod、服务 prod.enmotech.com、Oracle 19c、OPEN READ WRITE，USER、SESSION_USER、CURRENT_SCHEMA、CURRENT_USER 均为 CDC。执行时仍须核对已批准开发库端点、身份与角色，不能只凭库名辨别环境。
- USER_SYS_PRIVS 仅 UNLIMITED TABLESPACE 直接授予，ADMIN_OPTION=NO。已启用默认角色 CONNECT、DBA、RESOURCE，ADMIN_OPTION=NO。DBA 提供 CREATE USER、ALTER USER、DROP USER、GRANT ANY PRIVILEGE、GRANT ANY OBJECT PRIVILEGE、CREATE SESSION、CREATE TABLE、SELECT ANY DICTIONARY、SELECT ANY TABLE，CONNECT 另提供 CREATE SESSION，RESOURCE 另提供 CREATE TABLE。上述系统权限均在 SESSION_PRIVS 有效。不要把 UNLIMITED TABLESPACE 归为角色派生，也不要把未核实的 ANY 权限写成已证实。
- CDC 访问 DBA_* 和跨 Schema 数据的权限依据分别为角色提供的 SELECT ANY DICTIONARY、SELECT ANY TABLE。隔离用户尚不存在，未实测读取其六表。LSA03TR01、LSA03% 与 LSACC% 用户计数及目标用户对象数均为 0，仅代表核查时点。
- USERS 在线，文件 30 MB，块大小 8192 字节，已用约 65%，自动扩展增量约 1.25 MB，最大约 32 GB。TEMP 在线，131 MB，可扩至约 32 GB。64 MB 是隔离用户配额上限，当前文件空闲量与可扩展上限分列，不承诺底层磁盘可用量。旧值 0.068% 和 160 KB 不能继续作为当前值。

## 文件范围与修改要求

仅允许修改 docs/features/large-screen/README.md 和 docs/features/large-screen/reports/LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001/ 下列文件，禁止新增报告、修改原提示词或正式验收基线。

1. PRECHECK.md §5.1 及相关结论，补入上述权限来源、有效性、隔离资源和容量信息。保留仍未证实事项，尤其 Kafka 管理、生产、消费权限。
2. APPROVAL.md §5.4 及相关摘要，区分具备权限与获准执行。CDC 可作为 O1、O3 管理员段 A/C 的候选账号，按已启用角色静态判断无需 DBA 介入，匿名块未实测。O1 依赖 CREATE USER 和 GRANT ANY PRIVILEGE，O3 依赖 DROP USER 及字典和跨 Schema 查询。段 B 必须由 LSA03TR01 独立新连接执行。保留逐段身份校验、失败停止、DDL 隐式提交、部分创建另行精确审批、非 CASCADE 清理等限制。无需追加直接授权。说明已核实的权限和脚本实际使用的权限之间的区别。
3. SETUP.sql 更新过期权限注释，仅在管理员段 A 的 DBMS_OUTPUT 调用前新增独立一行 `SET SERVEROUTPUT ON`，保持凭据回显保护。CLEANUP.sql 仅更新过期权限注释。TEST-WRITES.sql 默认只读，确有同类过期说明时只改注释并说明理由。禁止更改 SQL、PL/SQL、断言、DDL、授权、口令处理、PROFILE、测试数据或执行顺序。
4. README.md 仅更新本步骤原任务和 R1 行，链接实际材料，写明材料已修订待远程复审。禁止提前记录复审通过或环境已创建。

## 静态验收与发布

- 逐项检查三份脚本差异。排除整行注释、空行和 SETUP.sql 本次唯一新增的输出命令后，逐行比对其余内容与登记版本相同。检查七包状态、真实 IT 联合前置、历史 BLOCKED、相对链接、敏感信息和 git diff --check。不要全局替换 UNKNOWN。若发现超范围问题，记录并报告，不自行改动。
- 负责人已同意本轮修订及提交推送。仅按文件路径暂存本轮实际修改，复核 git diff --cached --name-only、git diff --cached --check 及完整暂存差异。确认无无关文件、无凭据且远端未变化后，允许创建一个 R1 提交并普通推送至 origin/develop。失败时保留现场，禁止强推。
- 按 CLAUDE.md §22 回传结果块，附同步前、登记、结果及远端完整 SHA，ahead/behind、变更文件、三份脚本对比结果、未执行项、七包状态、工作区例外。明确没有连接外部业务系统、没有执行 SQL、没有新增资源。推送后停止，不开始 O1。
