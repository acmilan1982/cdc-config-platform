# LARGE-SCREEN-DASHBOARD-API-001-R2 · 第 3 步 Oracle 快照连接补验

复审对象为 `69b9d9adbf74c31a7eb1b46a72477cf2df9f09fc`。在 `/agent/cdc-config-platform` 的 `develop` 核对下发提交、功能 README 登记和工作区，保留既有本地改动。按 CLAUDE.md 及功能基线执行。本轮范围为快照集成测试、仅测试环境的观测代码、功能 README 和 R2 报告。

## 实测和断言

1. 在已配置的 Oracle 开发库上使用真实 `LargeScreenService.getDashboard()` 及实际 MyBatis Mapper。使用仅在集成测试启用的 JDBC 观测，或 MyBatis `StatementHandler.prepare(Connection, …)` 与 JDBC 观测组合。直接从执行 `SET TRANSACTION READ ONLY` 的 JDBC Statement 及执行大屏 SQL 的 Mapper Statement 或 prepare 参数取得真实连接标识。在代理封装导致对象不可直接比较时，使用同一底层连接标识或直接在各自实际连接上取得 Oracle SID。采集 SID 的诊断 SQL 须在只读事务建立后执行。
2. 断言 `SET TRANSACTION READ ONLY` 在首条 Mapper 业务查询前成功执行，且本次请求内观测到的实际 Mapper 查询与该语句复用同一 Oracle 连接或会话。断言观测确实捕获了累计、今日、小时及配置清单等代表性查询，避免空事件集合误通过。Mapper 调用前后的独立 JdbcTemplate SID 对照只作辅助证据。保留 R1 的异常传播、事务清理及业务断言。
3. 测试只操作开发库读路径。保持真实 Kafka 消费停用。若发现产品问题，记录具体复现、连接和 SQL 顺序，交复审决定修订范围。

## 验证和交付

运行 Oracle 快照集成测试及大屏后端定向测试。报告记录测试命令、实测用例数、SQL 顺序和连接同一性证据。事件摘要须脱敏，不记录凭据或业务行内容。若追加全量测试，记录实测结果并与已知 7 项逐项对照。A01～A12 正式验收维持 NOT_RUN。

报告路径为 `docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-API-001/R2-REPORT.md`。回写功能 README 的 R2 状态，回传 `AGENT_TASK_RESULT`、报告路径和拟提交文件清单。按 CLAUDE.md 获取本轮提交和推送授权，获批后回传完整提交号及报告链接，停在第 3 步等待远端复审。
