# LARGE-SCREEN-KAFKA-SASL-003 · 真实消费续跑、增量对账与 B 版页面验收

2026-12-15 登记。依据[任务表](../README.md)、[R29～R36](../REQUIREMENTS.md#kafka-sasl-认证适配)、[A41～A43](../ACCEPTANCE.md#kafka-sasl-认证适配)、[设计](../DESIGN.md#kafka-sasl-认证适配)、[数据库口径](../DATABASE.md)和 [002 报告](../reports/LARGE-SCREEN-KAFKA-SASL-002/REPORT.md)。002 报告提交 `e6505f35b41b6da94a20f331a27af167ce6f0b09`，产品基线 `223c058`。

**执行分两阶段。首次收到预检指令只做第一阶段，回传审批材料后停止。发布本文、通过 A30、数据库 ENABLED=1 均不构成正式启动或 Oracle 写入授权。**

## 第一阶段 · 只读预检与写入审批材料

1. 在 `/agent/cdc-config-platform` 阅读 `CLAUDE.md`（特别是 §12.2），按规范加载 `agent-env.sh`。记录时间、分支、HEAD、工作区。允许 fetch；仅落后本次两份文档且无覆盖风险时可在 develop 执行 `git merge --ff-only origin/develop`。保留个人配置及既有文件。检查 8080、5173、5201 和本任务消费者的进程、命令行及工作目录，不停止他人进程。核实其他部署是否可能并发消费，无法排除时报告。
2. 只读核实外置文件 `/agent/cdc-config-platform-config/application.yml` 存在、归属及服务账号可读性（目录 0700、文件 0600）。不改写、不回显凭据。按 002 用最小非 Web 上下文、产品配置类与工厂复核配置及边界。不得加载正式启动监听器、调用引擎、启动服务、拉取消息或执行写入。临时验证程序放仓库外，关闭自动建 Topic、自动提交，不设消费组，不调用 subscribe/poll/commit，使用有限超时并关闭资源。
3. 仅对 002 已确认的开发 Oracle 做 SELECT，核对主机、服务、用户、schema、时钟及时区，不凭 DB_NAME=prod 单独判断。核对 `CDC_STATS_TASK_CONFIG` 唯一任务 `LARGE_SCREEN_KAFKA_STATS`、ENABLED=1、BATCH_SIZE=1000；通过 `CDC_SERVER` 和 `CDC_SERVER_CONFIG` 确认唯一 Server001 与唯一 `server-log-topic-name`。核实开发 Broker `10.19.16.111:9092`、SASL_PLAINTEXT/PLAIN、Topic `cdc.sync.server.logs.v1`、分区集合 {0}。
4. 同一观测窗口取得 beginning、end 和 `CDC_STATS_KAFKA_OFFSET` 中同一任务、Topic、分区 0 的唯一 NEXT_OFFSET=P。002 快照为 3,267,597 ≤ 32,792,690 < 65,142,029，距离 32,349,339。只作历史比较，不能把历史值写回或用作启动参数。若 P 缺失、重复、越界、偏离上次停机位点且原因不明，或配置、身份、并发情况异常，停止并说明，不允许通过启动引擎自动初始化、推进缺口或修复现场。P=end 表示目前无积压。
5. 采集任务级五表基线，保存累计成功、错误、总量、每日及小时、按维度类型和键分组的计数及更新时间。保留可恢复的完整行级快照与位点原值于仓库外受限目录，核验行数和校验和，不提交原始数据。数据库读取尽量使用同一一致性快照，记录取数窗口和上海日期。保留实际查询 SQL，不含凭据。

### 强制暂停点

在 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-003/` 生成本地 `APPROVAL.md` 和供审阅的完整 `WRITE-SQL.sql`，不要执行 SQL 文件。按 §12.2 向负责人提供可直接审阅的全文或文件，不得仅给路径或伪代码。

- 从当前生产代码、Mapper 及动态 SQL 中提取真实写入语句，注明来源、绑定参数含义、事务顺序、触发条件及批次范围。列全正常、有时间缺失、坏消息、缺口及无位点初始化分支，明确本轮禁止触发的分支。核对其他随应用自动启动的写入任务，若有超范围副作用先报告。
- 仅拟授权该任务五表 `CDC_STATS_CUMULATIVE_OVERVIEW`、`CDC_STATS_DAILY_OVERVIEW`、`CDC_STATS_HOURLY_OVERVIEW`、`CDC_STATS_DIM_CUMULATIVE`、`CDC_STATS_DIM_DAILY` 的产品增量合并及 `CDC_STATS_KAFKA_OFFSET` 唯一现有行的 CAS 更新。说明目标开发库、用途、键范围、预计受影响行数或范围、持续新消息、资源负载及运行期限。明确是否获准追平后保留服务供目测。
- 说明未提交批次可事务回滚，已提交批次不会因停机撤销。异常先停本任务消费并保留证据。若确需恢复，须排除并发写入并对比快照和新消息，另批一致恢复五表及位点的方案。禁止单独回拨位点或直接用清库脚本。
- 回传预检、快照摘要、审批文件、启动及停止方案，标记 `database_write_status=PENDING_APPROVAL`。**到此停止，等待负责人针对该审批包明确批准。**

## 第二阶段 · 获批后方可执行

### 启动与 A41

- 重查版本、配置、端口、唯一消费者、数据库身份、P 和五表基线，重新读取 Kafka 边界。仅 end 随正常新增消息增长或 beginning 正常推进且 P 仍有效时可按原范围继续。若授权前提变化，停止并重新报告。确认外置配置生效且不会被其他配置覆盖。
- 确认后端 JAR 对应获批代码，必要时按仓库规范构建。由 8080 唯一后端提供 API 与消费，5173 提供前端，不启 5201。正式应用追加外置配置，保留内置数据库等默认配置，不照搬 002 最小验证程序的替换式加载参数。仅在第二阶段从项目根目录执行，使用独立受限日志并记录实际 PID。

```bash
java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar \
  --spring.config.additional-location=file:/agent/cdc-config-platform-config/application.yml \
  --server.address=0.0.0.0 --server.port=8080
```

另开进程在 `frontend/` 执行 `npm run dev -- --host 0.0.0.0 --port 5173 --strictPort`。检查监听、日志、页面和 API。不得改防火墙或其他平台配置。

- 分别记录认证及分区访问成功、按 P 定位、首次实际读取和首批事务提交证据。只看到线程启动或元数据成功不能证明 Fetch。若 P=end 且无新增记录，报告等待有效消息，不伪造、重放或自行运行 sync-server。
- 每约 30～60 秒记录同窗 end、NEXT_OFFSET、距离、增量速率与时间，保留启动、首批、中间、追平或最终快照。区分已处理启动时积压与实时 lag=0。动态写入时如实记录末端变化。若连续无进展、异常竞争、越界、认证或授权失败，检查日志并按批准范围安全暂停，不反复重启、不修改 ACL 或位点。

### A42 增量核算

- 对比一致性快照 S0、S1。按实际消费区间核对读取、有效成功、有效错误、跳过数量及缺口。位点差不直接等同消息数。用产品日志或独立可核查证据核算，缺少独立证据时列出未验证项，不从库内总数倒推通过。
- 累计增量等于有效成功加错误。按 targetTime、其次 insertTime 归属上海自然日与小时，双空只增累计及相应累计维度。迟到消息可更新历史日期。分别核对 SOURCE_DATA_SOURCE 与 TARGET_DB，含未识别项，不合并两类直接与概览比较。核对同一批次进度与统计一致性，不在真实位点上注入故障。隔离 CAS 回归与历史 A03 提交结果未知子项分列，后者保持 BLOCKED。

### A43 真实非零对账及交接

- 从开发网打开 `http://192.168.174.70:5173/large-screen`，核实页面实际请求及代理到 8080 的 `/api/large-screen/dashboard`。以同一稳定窗口核对 Oracle、API 原始整数及 B 版展示。持续写入时用前后快照夹取，无法对齐须说明。
- 核对今日成功、错误、成功率与出错机构，启用 SOURCE 按 ID 的机构清单和数量，探针、订阅、目标库总数及可见完整行，累计、分时、近七天、更新时间。依现有基线检查万条精度、悬停原值及上海时区。不得强求可见目标行或当前机构清单合计等于全部日志总量。
- 保留真实截图和精简对账证据。追平后若今日仍为零，先核对事件日期及跳过原因，报告负责人是否需运行 sync-server；等待新消息后复验。负责人目测前不判 A43 全通过。
- 按批准的运行期限保留预览或核实进程归属后优雅停止，保留已提交统计与位点。回传 URL、数据日期、更新时间、服务 PID、最新位点、差异、证据位置及本轮实际写入范围。将结果写入本任务 `REPORT.md`，按 `CLAUDE.md` 回传结果块，分别列明 A41～A43 及人工目测状态。

全程禁止修改产品代码、任务配置、Topic 配置、真实凭据或 ZooKeeper 数据。不得创建、删除或写入 Kafka Topic、操作消费组位点、执行 40/41/43、手工 DML 或 DDL。不得自行 Git 暂存、提交、推送或宣告整体正式验收通过。
