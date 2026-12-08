# LARGE-SCREEN-KAFKA-STATS-001 · 第 2 步 Kafka 消费与汇总写入

## 基准和范围

在开发服务器 `/agent/cdc-config-platform` 的 `develop` 上执行。启动指令中的提交是本任务下发版本，前序规则基准为 `81374560ba595583800786b6bc58202aa147b808`。核对本地包含下发提交、记录 Git 现场、保留既有改动。按 CLAUDE.md 从项目基线入口读取规定文档，并核对功能 README 的任务登记及六份专项基线。实现以 DESIGN、DATABASE、REQUIREMENTS、ACCEPTANCE 为准，使用第 1 步已复审的实测物理映射。

本任务覆盖后端消费、汇总写入、必要依赖、测试及任务交付文档。大屏查询接口及 `top.tables` 读侧改造、菜单和前端留到后续步骤。

## 实现

1. 仅按 `CDC_STATS_TASK_CONFIG` 的 `LARGE_SCREEN_KAFKA_STATS` 读取开关和批大小。先确定 `CDC_SERVER` 唯一登记，再按该 `SERVER_ID` 读取 `server-log-topic-name`。任务配置缺失或停用、中心端登记数量异常、当前中心端 Topic 配置缺失、重复或空白时，记录具体原因并暂停大屏消费。其他中心端的孤立配置不参与选择。
2. 单实例独占消费者的 poll/seek，只消费配置 Topic 的分区 0，关闭 Kafka 自动提交和自动重置。Oracle `CDC_STATS_KAFKA_OFFSET` 的键为 `(TASK_CODE, TOPIC_NAME, PARTITION_ID)`。首次从 beginning offset 初始化，竞争时重新读取胜者位置。低于起点时记录缺口并条件推进，等于末端时等待，高于末端时暂停并周期告警。使用实际 Kafka record offset，按最后一条已处理或明确跳过的记录加一保存位置。每批不超过 BATCH_SIZE，保留或重新读取本次 poll 的剩余记录。
3. 以脱敏日志样例或生产者契约核对 JSON 字段和时间格式。按 resultCode 0/1 统计成功/错误，优先 targetTime，其次 insertTime，转换为 Asia/Shanghai 后从同一时点归日和归小时。双时间缺失的有效日志进入累计概览与累计维度。维度仅写 SOURCE_DATA_SOURCE、TARGET_DB，沿用未识别键口径。坏消息记录原因、分区及位置后跳过，基础设施故障进入重试路径。
4. 以任务、Topic、分区和预期旧位置为条件更新进度，影响行数须为 1。五张结果表的非零增量按稳定键序与进度在同一 Oracle 事务提交。每批使用同一数据库写入时间，显式赋值小时表 UPDATE_TIME。空 poll 无写入，整批跳过只推进位点。回滚、竞争失败、提交结果未知或重启后，重读 Oracle 已提交位置再 seek，丢弃旧的内存批次。
5. 移除大屏专用的 Oracle 日志统计调度、日志读表和旧水位更新路径，保留独立的 Oracle 日志查询功能。应用启动直接按新任务编码读写，启动路径禁止核表、建表、清理旧汇总或重置进度。

## 验证和交付

使用可控 Kafka 及持久化测试夹具覆盖配置异常、非零起点、三个保存位点边界、批量截断、Kafka 与业务 offset 不同、跨小时与跨日、坏消息、事务失败、提交后重启和同位点竞争。对应记录 A01～A04、A12 中本步覆盖的分支、证据及未验证项。执行后端构建、日志查询相关回归和差异检查。正式验收 A01～A12 维持 NOT_RUN，测试结果写入报告。

本次授权范围为本地代码、必要依赖、自动化测试及交付文档。真实 Kafka 消费、共享 Oracle 写入、任务配置补写、DDL 和生产操作需另行授权。缺失的 `LARGE_SCREEN_KAFKA_STATS` 配置行按现状报告。

将完整报告保存到 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-STATS-001/REPORT.md`，列出改动、测试命令和结果、事务与恢复证据、日志查询回归、未验证事项及后续联调前置条件。更新功能 README 原任务行状态。交付时输出 `AGENT_TASK_RESULT`、报告路径及拟提交文件清单。代码、测试、README 和完整报告需要推送到 origin/develop 供远端复审。执行提交和推送前，按 CLAUDE.md 获取本次发布授权。获准推送后返回完整提交号和报告路径，停在第 2 步等待复审。
