# LARGE-SCREEN-DASHBOARD-API-001-R1 · 第 3 步远端复审补验

复审对象为 `f67a4d22c7facb1509cf52e08dc1fd63c727579d`。在 `/agent/cdc-config-platform` 的 `develop` 核对下发提交、功能 README 登记和工作区，保留既有本地改动。按 CLAUDE.md 及功能专项基线执行。本轮目标是补齐测试与证据。若补验发现产品缺陷，记录复现、实际行为和影响，交复审决定修订范围。

## 补验事项

1. **Oracle 只读快照与 MyBatis 实际路径。** 扩充 `OracleReadOnlySnapshotIntegrationTest`，在已配置的 Oracle 开发库上通过真实大屏 Mapper 或 `getDashboard()` 验证查询路径。用测试范围内的 SQL 和连接观测记录，断言 `SET TRANSACTION READ ONLY` 在首条业务查询前执行，且建快照与实际 MyBatis SQL 使用同一事务绑定连接或 Oracle 会话。观测必须来自实际执行的 Mapper SQL。继续覆盖异常传播和事务清理后可建立新快照。执行范围限于开发库只读查询与建立只读事务，材料须脱敏。
2. **补回两项原有断言。** 扩充 `LargeScreenServiceTest` 现有用例。让启用探针引用至少一个非 `source` 数据源，断言该 ID 不进入今日源库清单或机构、源库计数，同时保留同名不同 ID 和订阅表去重断言。在累计 `top.sourceDatabases` 和 `top.targetDatabases` 的实际路径验证缺配置名称时回退到维度 ID。今日清单的名称回退测试继续覆盖其各自路径。
3. **修订覆盖说明。** 更新初版 `REPORT.md` §10.1，区分初版覆盖缺口与 R1 接续用例，保留初版 983 用例统计及原始验证结果。在 R1 报告记录真实 SQL 的先后顺序、同会话证据、异常清理、接续断言和本轮测试结果。

## 验证与交付

运行大屏后端定向测试、日志查询回归、后端打包和差异检查。报告注明 Oracle 实测结果和测试命令。若执行全量测试，记录总数和全部失败，并与已知基准逐项对照。A01～A12 正式验收维持 NOT_RUN。本步不涉及共享开发库写入、DDL、补写配置、Kafka 启动或页面改造。

将报告保存到 `docs/features/large-screen/reports/LARGE-SCREEN-DASHBOARD-API-001/R1-REPORT.md`，回写功能 README 的 R1 状态，回传 `AGENT_TASK_RESULT`、报告路径和拟提交文件清单。按 CLAUDE.md 获取本轮提交和推送授权。获批推送后回传完整提交号和报告链接，停在第 3 步等待复审。
