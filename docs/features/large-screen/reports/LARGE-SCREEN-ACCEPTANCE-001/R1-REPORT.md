# LARGE-SCREEN-ACCEPTANCE-001-R1 · 第 5 步开发环境补验（中期状态）

- 分支：`develop`。首轮提示词发布提交 `00bcd2d`；已复审实现 `d09c36d`；R1 提示词发布提交 `fbf9115`。
- 本报告为 R1 执行状态：**只读核对与 PART C（A07/A09/A10 隔离夹具）已完成并清理；真实 Kafka 消费（A01～A04/A12、§1.3 抽样）仍待开发 Broker 地址。** PART C 期间仅执行经 §12.2 明确批准的 LSACC 建号/建表/48 行夹具/独立 8090 取证，随后 `DROP USER LSACC CASCADE` 恢复共享库；未连接任何 Kafka Broker。
- 沿用[正式验收基线](../../ACCEPTANCE.md)。首轮 4 PASS / 0 FAIL / 8 BLOCKED / 0 NOT_RUN；PART C 后累计 **PASS 7 / FAIL 0 / BLOCKED 5 / NOT_RUN 0**（新增 PASS：A07、A09、A10）。

## 1. 同步状态与代码一致性

详见 [evidence/r1/sync-state.txt](evidence/r1/sync-state.txt)。

- 本地 HEAD `00bcd2d`，`origin/develop` `fbf9115`；本地领先 0 / 落后 1（可快进，非分叉）。
- `git merge --ff-only origin/develop` 因本地 `docs/features/large-screen/README.md` 存在首轮未提交回写会被覆盖而被拒绝。按指令与提示词：不强推、不覆盖、不 stash，保留本地文件，HEAD 维持 `00bcd2d`；从发布提交读取提示词执行。
- `fbf9115` 相对 `00bcd2d` 仅改文档（README 9 增删 + R1 提示词 39 行），无 backend/frontend 代码变化。
- 产品代码一致性：`git diff d09c36d HEAD -- backend frontend` 为空（退出码 0），工作副本与已复审版本一致。

## 2. 运行环境与数据来源

详见 [evidence/r1/readonly-checks.txt](evidence/r1/readonly-checks.txt)。

- Oracle 19c：Service `prod.enmotech.com`，192.168.174.65:1521，Schema `CDC`（CLAUDE.md §11 指定的开发库；DB_NAME=prod）。本轮仅执行 SELECT/数据字典查询。
- 开发 Kafka Broker：**当前环境无法定位/连接任何开发 Kafka Broker**。
  - `cdc.large-screen.kafka.bootstrap-servers`=${CDC_KAFKA_BOOTSTRAP_SERVERS:}（默认空）；
  - `agent-env.sh` 无 Kafka 变量；运行中后端（pid 7415）环境仅 ZK；
  - 本机 9092/9093 未监听，无本地 Kafka 进程与 `/opt` 安装；
  - 仓库/文档仅记录 Topic 名 `cdc.sync.server.logs.v1`，无对应 Broker 地址。

## 3. 真实日志只读抽样（§1.3）

- 结果：`NOT_EXECUTED`。
- 原因：无可连接开发 Kafka Broker，无法建立临时读取客户端对现有日志 Topic 做手动分配/定位的只读抽样。
- 临时客户端脚本与抽样计划已就绪，待提供 Broker 地址后执行（关闭自动提交、手动 assign+seek、限定条数与等待时间、不加入现有消费组、不写其位点）。

## 4. 逐用例结果（累计）

| 用例 | 状态 | 说明 |
| --- | --- | --- |
| A05 / A06 / A08 / A11 | PASS（首轮） | 页面层证据保留，不重跑。 |
| A01 | BLOCKED | 静态核对：中心端唯一登记成立（CDC_SERVER 1 行 Server001）、Topic 配置唯一（Server001→`cdc.sync.server.logs.v1`）、表结构在库。但「唯一中心端 + 分区 0 从非零最早位置消费 + 异常不推进」需真实消费，缺开发 Kafka Broker；且 `LARGE_SCREEN_KAFKA_STATS` 任务配置行缺失（0 行），真实消费会因配置缺失暂停。 |
| A02 | BLOCKED | 跨整点/跨午夜/仅 insertTime/双空 的累计·日·小时增量需真实消费注入合成日志，缺 Broker。 |
| A03 | BLOCKED | 提交前失败、提交后重启、三种位点边界需真实消费与事务路径，缺 Broker。 |
| A04 | BLOCKED | 整批无效消息后诊断/位点前移/汇总不变，需真实消费，缺 Broker。 |
| A07 | PASS（PART C） | 经隔离 LSACC + 8090 真实 API 实测：coverageStats=(3,3,3,3,5)、today=100/80/20、成功率 80.00（数值比较）、累计 1100、dataStatus=PARTIAL、todayErrorInstitutionCount=2，全部符合预期。证据 [evidence/r1-exec/c14-api.txt](evidence/r1-exec/c14-api.txt)。 |
| A09 | PASS（PART C） | todayTargetDatabases 5 行 40/30/30/0/0；R1T1（大写 `TARGET`）仍命中、R1T4 停用与 R1T5 未订阅仍入清单；目标=源=当日总表=80/20/100。证据 [c14-api.txt](evidence/r1-exec/c14-api.txt) / [c15-page.txt](evidence/r1-exec/c15-page.txt)。 |
| A10 | PASS（PART C） | sevenDayTrend 7 点 120/130/140/150/160/170/100 且以请求日结尾；todayHourlyTrend 24 点 hour 0..23、唯一 isCurrent=独立观测上海小时 `H=14`、过去/当前=夹具（无行则 0）、未来 `count` 显式 null。证据 [c14-api.txt](evidence/r1-exec/c14-api.txt)。 |
| A12 | BLOCKED | 并发竞争提交仅生效一次、五表与进度一致、小时键唯一、无 top.tables，需真实消费，缺 Broker。 |

累计：`PASS 7`（A05/A06/A08/A11/A07/A09/A10）、`BLOCKED 5`（A01/A02/A03/A04/A12）、`FAIL 0`、`NOT_RUN 0`。A07/A09/A10 经 PART C 隔离夹具 + 8090 真实 API/页面取证通过并已清理；其余 BLOCKED 均因缺开发 Kafka Broker。

## 5. 已发现的启动前置缺项（只读）

- `CDC_STATS_TASK_CONFIG` 中 **`TASK_CODE='LARGE_SCREEN_KAFKA_STATS'` 配置行缺失（0 行）**。代码 `KafkaStatsConfigLoader.load()` 缺失即抛 `KafkaStatsStartupException`，`KafkaStatsConsumerStartup` 记 WARN 并暂停消费。即使提供 Broker，真实消费仍会暂停。该行是「启动真实消费」的必要前置。
- 其余对象就绪：`CDC_STATS_KAFKA_OFFSET`（0 行，列结构符合）、`CDC_STATS_HOURLY_OVERVIEW`（0 行）、四张结果表（新任务码 0 行）。

## 6. §12.2 写操作审批清单（PART C 已批准执行并清理；PART B/Kafka 仍 PROPOSED）

完整 SQL 见 [R1-APPROVAL-PLAN.sql](R1-APPROVAL-PLAN.sql)。分三部分，可分别批准；其中 PART C（§6.3）已获负责人批准执行并清理，PART B（§6.2）与 Kafka（§6.1）仍待批准：

### 6.1 Kafka 路径（条件：需负责人提供开发 Kafka Broker 地址）
- **目的**：执行 A01～A04、A12 及 §1.3 抽样。
- **操作**：在开发 Broker 创建唯一命名单分区测试 Topic（如 `ls-acc-r1-<YYYYMMDDHHMI>`，`partitions=1, replication=1`）；仅向该测试 Topic 发送合成日志；抽样/消费只手动分配分区 0，不向原日志 Topic `cdc.sync.server.logs.v1` 追加或改保留/位点；不加入现有消费组。
- **Oracle 配合**：仅需 §6.2 的任务配置行与进度行（进度表由消费自动写入；验收后清理）。
- **风险**：仅新增独立测试 Topic 与合成消息；不触碰既有 Topic/消费组/生产。
- **回滚**：验收后删除测试 Topic；清理 Oracle 侧测试进度行与（如有）测试结果行。

### 6.2 Oracle：`LARGE_SCREEN_KAFKA_STATS` 任务配置行（独立于隔离 Schema，先行必需）
- **目的**：解除「真实消费因任务配置缺失而暂停」，也是产品配置缺项。
- **对象**：`CDC.CDC_STATS_TASK_CONFIG`。
- **操作**：INSERT 一行 `TASK_CODE='LARGE_SCREEN_KAFKA_STATS'`，`ENABLED=1`，`BATCH_SIZE` 取验收用小值（如 10，便于边界场景），其余按 `LARGE_SCREEN_STATS` 同构（`TASK_NAME` 等）。仅一行。
- **影响/风险**：新增一个此前不存在的任务编码行；不改动既有 `LARGE_SCREEN_STATS`。消费是否启用还取决于 Broker 与 Task 开关，验收时可临时 `ENABLED=0` 控制。
- **回滚**：`DELETE FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'`（恢复原「无此行」状态）。

### 6.3 Oracle：A07/A09/A10 隔离测试数据（专用测试 Schema，方案 A · 修订版 R1-C3）
- **目的**：在真实查询链路上受控验证覆盖规模、目标库、日/小时趋势，不污染共享配置。
- **方案 A（推荐，修订版）**：在开发实例内新建专用 Schema `LSACC`（`CREATE USER`/`GRANT`），`CREATE TABLE ... AS SELECT ... WHERE 1=0` 克隆 8 张所需表结构，插入受控夹具，用**独立后端进程（端口 8090，数据源指向 `LSACC`）**经真实 `/api/large-screen/dashboard` 校验。验收后 `DROP USER LSACC CASCADE`。
  - 受影响对象：新建 `LSACC` Schema 及其 8 张克隆表 + 48 行夹具；不修改 `CDC` 现有数据。
  - 依赖权限（已只读确认存在）：`CREATE USER`、`ALTER USER`、`DROP USER`、`GRANT ANY PRIVILEGE`、`GRANT`、`CREATE SESSION`、`CREATE TABLE`。**不再使用 `UNLIMITED TABLESPACE`**，改为 `USERS` 表空间 `QUOTA 50M`（CDC 默认表空间=USERS、临时=TEMP，已只读核实）。
  - **R1-C3 修订（四项）**：(a) C-1/C-13 改小额配额 + 8090 启动改用 0600 临时属性文件（口令本地随机生成，清理即删，不外发）；(b) C-3 将 R1T1 类别改为大写 `TARGET`，其余保持小写 `target`，验证 A09 的 `LOWER(...)` 大小写兼容；(c) C-10/C-12 目标维度当日改为 `30/10/40`、`25/5/30`、`25/5/30`，使目标维度=源维度=当日总表=80 成/20 错/100 条；(d) C-6～C-12 改用“上海 `CURRENT_DATE` 基准”生成日期/近七日/更新时间（不再固定 `2026-12-09 13:xx`），当前小时/未来 null 按请求时刻断言。**第 3 轮定点修订**：C-3 按实际列名为 `CDC_DATA_SOURCE` 的 8 个必填列补合成值；C-2b 改为逐列覆盖核对；C-14 改为请求前后上海时间独立判定、成功率数值比较、未来小时断言 `count` 存在且为 null；C-17 仅清理本轮 `LSACC` 与临时进程/文件。
  - **CTAS 必填列核对**：C-0b 已实测 8 张基线表 NOT NULL 列与类型（`CDC_DATA_SOURCE` 8 个：ID/ORG/HOST/PORT/USER/PWD/TYPE/SERVICE，**均为 VARCHAR2，PORT 也是 VARCHAR2(64)**）；`C-2b-0` 预期克隆表 `NULLABLE='N'` 计数=0；`C-2b` 以 `ALL_TAB_COLUMNS(OWNER='CDC')` 逐列比对 INSERT 覆盖，期望全部 `COVERED`、无 `MISSING`；C-3 已为 8 个必填列补齐夹具合成值（HOST='127.0.0.1'、PORT='1521'、USER/PWD='r1_dummy'、TYPE='ORACLE'、SERVICE='r1service'），其余 7 张表的 INSERT 列已覆盖实际必填列。
- **方案 B（备选，影响更大，不推荐）**：在共享 `CDC` 内临时插入夹具并对共享配置表做备份/恢复；风险较高。
- **完整脱敏 SQL 与逐项预期值**见 [R1-APPROVAL-PLAN.sql](R1-APPROVAL-PLAN.sql) C-0～C-17。回滚：`DROP USER LSACC CASCADE`（方案 B 按备份逐行还原）。

### 6.4 逐项预期值（8090 真实 API 的 `data`；时间以执行时上海 `CURRENT_DATE` 为基准，不硬编码日期）
- **A07 覆盖规模/核心指标**：`clientCount=3`、`institutionCount=3`、`sourceDbCount=3`、`subscribeTableCount=3`、`targetDbCount=5`；`todaySync=100`、`todaySuccess=80`、`todayError=20`、`todaySuccessRate=80.00`、`cumulativeSync=1100`；`dataStatus=PARTIAL`；`dataUpdateTime`=C-11b 回读的 C-6 `UPDATE_TIME`（动态值）；`todayErrorInstitutionCount=2`。
- **A09 目标库**：`targetDbCount=5`；`todayTargetDatabases` 恰 5 行（`success/error/total`）——`R1T1=30/10/40`（类别为大写 `TARGET`，仍应命中）、`R1T2=25/5/30`、`R1T3=25/5/30`、`R1T4=0/0/0`（停用仍入清单）、`R1T5=0/0/0`（未订阅零同步）；目标维度合计 = 源维度合计 = 当日总表 = `80/20/100`。
- **A10 趋势**：`sevenDayTrend` 7 点、日期=请求日-6..请求日、count 依次 `120/130/140/150/160/170/100`；`todayHourlyTrend` 24 点，小时 `0..23` 依次排列，0..13 = `2,2,2,2,3,3,4,6,8,10,12,14,17,15`（合计 100）。当前小时由**请求前 T0 / 请求后 T1 的上海时间**独立判定；若跨整点只读重发一次，仍跨整点则停止回报。同一小时内 `H=T0.hour=T1.hour`：断言唯一 `isCurrent=H`；`hour<H` 与 `hour==H` 的 `count` 均等于夹具值（无行则 0）；仅 `hour>H` 允许 `count` 键存在且为 null。成功率按数值比较（`abs(float(v)-80.0)<1e-9`）。

### 6.5 验证方式（8090 API + 页面，保留 8080）
- **API**：8090 验收后端（数据源=LSACC，bootstrap 空）启动后，`curl --noproxy '*' http://127.0.0.1:8090/api/large-screen/dashboard` 对照 §6.4 断言。
- **启动凭据**：口令在服务器本地随机生成；命令行**不含** `--spring.datasource.password`，改用 `chmod 600` 的 `/tmp/lsacc-8090.properties`（`--spring.config.additional-location` 加载），清理时删除该文件；口令不外发。
- **页面**：Playwright 对 `**/api/large-screen/dashboard` 做路由重写到 8090（真实响应、非 mock），页面仍由现有 5173 提供；不修改 `vite.config.ts`、不重启 5173。
- **保留 8080**：现有后端（pid 7415，数据源=CDC）与 Vite 代理（→8080）均不动；8090 仅绑定 127.0.0.1，不新开对外端口、不改防火墙。
- 负责人手动目测入口仍为 `http://192.168.174.70:5173/large-screen`（8080，当前空态，保持不变）。

### 6.6 按表行数与 Kafka 消费停用验证（执行时取证）
- **夹具后按表行数（期望）**：`CDC_DATA_SOURCE=8`、`CDC_CLIENT_MULTIPLE=4`、`CDC_DATA_SUBSCRIBE=2`、`CDC_STATS_CUMULATIVE_OVERVIEW=1`、`CDC_STATS_DAILY_OVERVIEW=7`、`CDC_STATS_HOURLY_OVERVIEW=14`、`CDC_STATS_DIM_CUMULATIVE=6`、`CDC_STATS_DIM_DAILY=6`（合计 48）。
- **CTAS 必填列核对（写入前置条件）**：C-2b-0 仅记录克隆表实际必填列（可能为空，不预设 0）；C-2b 以 `ALL_TAB_COLUMNS(OWNER='CDC')` 逐列比对 INSERT 覆盖，**必须全部 `COVERED`、无 `MISSING` 才写入夹具；有 MISSING 则停止并回报**。C-3 的 `CDC_DATA_SOURCE` INSERT 已含实际必填的 ID/ORG/HOST/PORT/USER/PWD/TYPE/SERVICE 8 列（PORT 为 VARCHAR2，值 `'1521'`），`CDC_DATA_SUBSCRIBE` 的 `DATA_SUB_ID` 亦在核对清单中，其余表 INSERT 列覆盖实际必填列。
- **Kafka 停用**：8090 启动日志须出现逐字 `未配置 cdc.large-screen.kafka.bootstrap-servers，暂停大屏 Kafka 消费，不连接任何默认 broker`；进程环境无 `CDC_KAFKA_BOOTSTRAP_SERVERS`；`jstack` 无 Kafka 线程、`ss` 无 broker 出站连接。该 pause 判断在读取任务配置之前，故 8090 不会读 `CDC_STATS_TASK_CONFIG`。
- **清理前后核对**：`DROP USER LSACC CASCADE` 后，`ALL_USERS` 中 LSACC 计数=0；C-0a 记录的 8 张 CDC 表行数与清理后复测逐表一致；`/tmp/lsacc-8090.properties` 已删除；8090 停止、8080 仍在。
- 本小节当前状态：**EXECUTED（2026-12-09，已清理）**。实测如下：
  - 夹具后按表行数（实测）：`CDC_DATA_SOURCE=8`、`CDC_CLIENT_MULTIPLE=4`、`CDC_DATA_SUBSCRIBE=2`、`CDC_STATS_CUMULATIVE_OVERVIEW=1`、`CDC_STATS_DAILY_OVERVIEW=7`、`CDC_STATS_HOURLY_OVERVIEW=14`、`CDC_STATS_DIM_CUMULATIVE=6`、`CDC_STATS_DIM_DAILY=6`（合计 48），与期望一致；中文以 UTF-8 正确入库（DUMP 校验 `机构甲/源库甲/目标一/目标库一/探针1` 字节正确，CLOB `TAB_A<LF>TAB_B` LEN=11 正确），见 [c11-fixtures.txt](evidence/r1-exec/c11-fixtures.txt)。
  - CTAS 必填列核对（实测）：C-2b-0 克隆表实际 `NULLABLE='N'` 列=0；C-2b 逐列覆盖 45 项全部 `COVERED`、`MISSING_CNT=0`，满足写入前置；`CDC_DATA_SUBSCRIBE.DATA_SUB_ID` 已在校对清单内。
  - 动态基准（C-11b）：`TODAY=2026-12-09`、`DATA_UPDATE_TIME=2026-12-09 14:09:48`；API `dataUpdateTime` 与之完全相等。
  - 8090 API（C-14）：`/api/large-screen/dashboard` 全部断言通过（coverage/core=A07、target=A09、trend=A10、dataUpdateTime），独立观测上海当前小时 `H=14` 且同小时、无跨整点重发。证据 [c14-api.txt](evidence/r1-exec/c14-api.txt)。
  - 页面（C-15）：真实路由 `/large-screen`（Vite 5173）渲染，dashboard 由 8090 回填（非 mock）；更新时间 14:09:48、无 `load-error`、无 `stale`；DOM 值 80.00%/80/20/2、机构 60/30/10、`100`/`1,100`、`3/3/3/5`、目标库 `40/30/30/0/0` 与 §6.4 一致；截图 [c15-large-screen.png](evidence/r1-exec/c15-large-screen.png)。
  - Kafka 停用（C-16）：启动日志出现逐字 pause 行；进程环境无 `CDC_KAFKA_BOOTSTRAP_SERVERS`；`jstack` 无 Kafka 线程；无 `:9092` broker 连接。**如实说明**：8090 另有一条到 `10.19.16.111:2181` 的只读 ZooKeeper 连接（应用既有“CDC 节点状态”客户端监控，默认 `zookeeper.connect-string`，前端仅 GET），与 Kafka 无关、非大屏统计链路；证据 [c16-kafka-disabled.txt](evidence/r1-exec/c16-kafka-disabled.txt)。
  - 清理前后核对（C-17）：`DROP USER LSACC CASCADE` 成功，`ALL_USERS` LSACC 计数=0（清理前=1）；CDC 8 表实测 `273/97/14/0/0/0/0/0` 与清理前逐表一致；`/tmp/lsacc-8090.properties`、`/tmp/lsacc-8090.pid` 已删；8090 已停、端口不再监听；8080（pid7415）与 5173（pid3904）仍在监听；证据 [c17-cleanup.txt](evidence/r1-exec/c17-cleanup.txt)。

> **A07/A09/A10 已通过 PART C 独立夹具执行并通过，不依赖 PART B 或 Kafka**；口令由 Agent 在服务器本地随机生成并写入 0600 临时文件，取证后已删除、未外发。PART B（§6.2 任务配置行）与 Kafka（§6.1）路径仍待单独批准。

## 7. 实际写入 / 恢复记录

- **PART C（已获负责人明确批准并执行，2026-12-09，已清理）**：
  - 建号：`CREATE USER LSACC`（USERS `QUOTA 50M`，仅 `CREATE SESSION`/`CREATE TABLE` + 8 张表 `SELECT` 授权）。
  - 建表：CTAS 克隆 8 张表（`WHERE 1=0`）；逐列必填覆盖核对通过（`MISSING_CNT=0`）后写入 48 行夹具。
  - 取证：8090 独立后端（数据源=LSACC，bootstrap 空）+ 真实 `/api/large-screen/dashboard` + Playwright 页面。
  - 恢复：`DROP USER LSACC CASCADE`；共享 `CDC` 数据未改动（8 表行数与清理前逐表一致）；临时口令/pid 文件删除。
- PART B（`CDC_STATS_TASK_CONFIG` 任务配置行）、Kafka 路径、Git 发布：**仍未执行，待单独授权**。
- 脱敏证据留存于 `evidence/r1-exec/`（c11/c14/c15/c16/c17）。

## 8. 遗留项

1. 开发 Kafka Broker 地址缺失 → A01/A02/A03/A04/A12 与 §1.3 抽样无法执行。
2. `LARGE_SCREEN_KAFKA_STATS` 任务配置行缺失 → 真实消费前置（待 §6.2/PART B 批准）。
3. 本地 README 首轮回写与 `origin/develop` 冲突，未快进；README 第 5 步与 R1 任务行回写待安全同步后再做（本报告 §9）。
4. 验收基线批准状态由后续确认收口。
5. PART C 期间发现 8090 进程对 `10.19.16.111:2181` 的只读 ZK 连接为应用既有客户端监控行为（非 Kafka、非大屏统计链路），已如实记录，不影响 A07/A09/A10。

## 9. README 回写（待安全同步）

本地 `docs/features/large-screen/README.md` 含首轮回写（第 5 步 PASS 4 / BLOCKED 8），与 `fbf9115` 上游改动冲突。本轮未强推/覆盖；README 第 5 步与 R1 任务行回写待同步问题解决后执行，暂不落盘。

## 10. 负责人目测入口

- 前端仍在运行：`http://192.168.174.70:5173/large-screen`（Vite 0.0.0.0:5173，代理 /api → 127.0.0.1:8080），负责人手动目测入口保持不变（8080 当前空态）。
- A07/A09/A10 的受控页面证据已由独立 8090 后端采集（经 Playwright 路由回填，见 [c15-large-screen.png](evidence/r1-exec/c15-large-screen.png)）；该 8090 进程与 LSACC 已于取证后清理，不改变负责人 5173/8080 目测链路。
