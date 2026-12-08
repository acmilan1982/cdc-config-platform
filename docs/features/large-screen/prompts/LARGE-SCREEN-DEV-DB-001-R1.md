任务 LARGE-SCREEN-DEV-DB-001-R1 · 第 1 步交付修订

以远端复审提交 76f195e025e6861068f8b1fb30b81f191462952b 为依据，在 develop 上核对工作区和远端状态。先把本提示词原文保存到 docs/features/large-screen/prompts/LARGE-SCREEN-DEV-DB-001-R1.md，并在功能 README.md 的第 1 步下登记 R1。
1. 在 reports/LARGE-SCREEN-DEV-DB-001/PRODUCTION_DDL.sql 的 A 段，将小时表 TASK_CODE 改为 VARCHAR2(64 BYTE)，与开发库实测一致。将该段的开发库现状更新为「核验时缺失，现已获批建表」。EXECUTED_DEV_DDL.sql 保留历史实录。
2. 同步功能 README.md 的步骤表、任务登记和下一步说明。第 1 步写为「开发库核验及建表已完成，R1 交付待复审」，并注明 LARGE_SCREEN_KAFKA_STATS 配置缺项需在启动真实消费前另行处理。
3. 更新功能 DATABASE.md 开头的状态说明，记明开发库核验和建表已完成，正式验收仍待执行。A01～A12 保持 NOT_RUN。
本任务仅核对文件差异，不连接数据库、不执行 SQL、不写入任务配置、不启动 Kafka、不修改业务代码。将修订项和自检结论写入 reports/LARGE-SCREEN-DEV-DB-001/R1-REPORT.md。

授权提交并推送到 origin/develop。范围仅限上述 5 个文件，即 R1 提示词、功能 README.md、功能 DATABASE.md、生产建表脚本和 R1 报告。逐个暂存并核对差异，保留既有本地改动。若无法快进推送，报告具体原因。推送后返回 AGENT_TASK_RESULT、完整提交号和 R1 报告路径，停在第 1 步等待复审。
