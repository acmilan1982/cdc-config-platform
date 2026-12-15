# LARGE-SCREEN-KAFKA-SASL-002 · 开发环境真实鉴权与只读核对报告

## 1. 任务、版本与现场

- 任务编号：`LARGE-SCREEN-KAFKA-SASL-002`
- 执行日期：2026-12-15
- 分支：`develop`
- 代码基线：`223c058b9176e0da73e82998b8f3bac571d823d3`（包含 `LARGE-SCREEN-KAFKA-SASL-001` 及 R1 修复）
- 同步后工作区 HEAD：`6f0b6c5d2e949fdde0fb8618015c3fb986c223f2`（远端仅新增本任务提示词及 README 登记，已按授权 `git merge --ff-only origin/develop` 快进）
- 执行前检查：未发现 Java/Kafka 统计消费进程，8080/5173/5201 未监听；未停止任何他人服务。既有 `.claude/settings.local.json` 个人修改保持原样，未纳入本任务。
- 本轮未启动正式 Spring Boot 应用、前后端服务或真实 Kafka 统计消费线程；未连接生产环境、ZooKeeper 或其他 Broker；未执行任何 Oracle 写操作、Kafka 消息收发、Topic 创建删除、ACL 操作或消费组位点操作；未执行 Git 暂存、提交或推送。

## 2. 外置配置文件

- 路径：`/agent/cdc-config-platform-config/application.yml`
- 创建前状态：目录及文件均不存在，无覆盖、无符号链接。
- 目录权限：`0700 root:root`，普通目录。
- 文件权限：`0600 root:root`，普通文件；当前服务器实际运行账号为 `root`，具备读取权限。
- 写入方式：在受限目录内创建临时文件、设置 `0600` 权限后原子替换为 `application.yml`。
- 配置内容：`cdc.kafka` 五项已填写，地址为 `10.19.16.111:9092`，安全协议为 `SASL_PLAINTEXT`，SASL 机制为 `PLAIN`，用户名及密码均已配置且非空；按任务要求不在本报告记录真实密码。
- 文件长期保留供后续正式运行使用；未复制到 Git 仓库，未提交真实密码。

## 3. Spring Boot 配置加载与绑定核验

使用仓库外一次性 Java 验证程序，调用已发布的生产类与 Spring Boot 2.7.18 配置加载机制，在最小非 Web 环境（`WebApplicationType.NONE`）中加载：

```text
--spring.config.location=file:/agent/cdc-config-platform-config/application.yml
```

最小配置仅导入并装配实际 `KafkaConnectionProperties`、`KafkaClientPropertiesBuilder`、`DefaultKafkaConsumerFactory`，未进行应用扫描，未加载 `KafkaStatsConsumerStartup`，未调用引擎 `open`/`processOnce`、进度服务或任何写入路径。

核验结果：

- 两次独立重建最小 Spring 环境均实际加载到外部配置来源：
  `Config resource 'file [/agent/cdc-config-platform-config/application.yml]' via location 'file:/agent/cdc-config-platform-config/application.yml'`
- 五项绑定结果：`bootstrap-servers` 为 `10.19.16.111:9092`，`security-protocol` 为 `SASL_PLAINTEXT`，`sasl-mechanism` 为 `PLAIN`；用户名、密码均绑定为非空，且与外部配置属性源一致。
- 由实际 `KafkaClientPropertiesBuilder` 生成客户端参数并通过 `JaasContext` 解析验证：解析后的用户名、密码与绑定原值一致（`JAAS_USERNAME_MATCH=true`、`JAAS_PASSWORD_MATCH=true`）。
- 两次重建最小环境的来源与五项绑定完全一致（`RELOAD_IDENTICAL=true`）。
- 验证输出未打印完整 `Environment`、完整属性集合、密码或完整 JAAS 配置。

## 4. 真实 Kafka 鉴权及只读验证

验证程序通过实际 `DefaultKafkaConsumerFactory` 创建一次性 `KafkaConsumer`，在正式客户端参数基础上沿用 String 反序列化器、`enable.auto.commit=false`、`auto.offset.reset=none`，额外设置 `allow.auto.create.topics=false`，使用独立 client-id 及有限超时（`request.timeout.ms=10000`、`default.api.timeout.ms=15000`），未设置 `group.id`。

实际只读调用及结果：

- 鉴权及元数据读取：`KAFKA_AUTH_AND_METADATA_STATUS=SUCCESS`
- Topic 名称：`cdc.sync.server.logs.v1`
- Topic 分区数量：`1`
- 分区集合：`[0]`，符合预期 `{0}`
- 分区 0 `beginningOffset`：`3,267,597`
- 分区 0 `endOffset`：`65,142,029`
- Kafka API 观测时间：`2026-12-15 13:36:51.269 +08:00` 至 `2026-12-15 13:36:52.037 +08:00`
- 仅调用 `partitionsFor`、`beginningOffsets`、`endOffsets`；未调用 `subscribe`、`poll`、`commit` 或读取消息内容。
- 客户端在 `finally` 中关闭：`CONSUMER_CLOSED=true`；临时程序正常退出（`VERIFY_STATUS=SUCCESS`）。

A30 结论：**PASS**。已使用正确凭据通过产品代码及实际客户端只读取得指定 Topic 的指定分区 0 元数据及起止位置，未写统计和位点。该结果仅证明认证、元数据及边界读取成功，不证明后续 Fetch 消息读取权限；真实消息读取待 `LARGE-SCREEN-KAFKA-SASL-003`。

## 5. Oracle 只读基线

### 5.1 连接与身份

- 目标：开发库 `192.168.174.65:1521/prod.enmotech.com`
- `CURRENT_USER`：`CDC`；`CURRENT_SCHEMA`：`CDC`
- `DB_NAME`：`prod`；`SERVER_HOST`：`snoopy-linux`；`INSTANCE_NAME`：`prod`；`SERVICE_NAME`：`prod.enmotech.com`
- 数据库时间：`2026-12-15 13:35:55.285 +08:00`
- 时区：`DBTIMEZONE` 为 `+00:00`，`SESSIONTIMEZONE` 为 `+08:00`
- 仅执行 `SELECT` 只读查询，未执行任何 DDL/DML。

### 5.2 任务、中心端与日志 Topic

- `CDC_STATS_TASK_CONFIG` 中 `LARGE_SCREEN_KAFKA_STATS` 唯一，计 1 行；`ENABLED=1`，`BATCH_SIZE=1000`，`UPDATE_TIME=2026-12-09 16:31:49`。
- `CDC_SERVER` 唯一登记中心端 `Server001`，计 1 行。
- `CDC_SERVER_CONFIG` 中该中心端 `CONFIG_KEY='server-log-topic-name'` 唯一，`ID_SERVER_CONFIG=001`，`CONFIG_VALUE=cdc.sync.server.logs.v1`，与预期一致。

### 5.3 消费位点

查询窗口时间：

- 首次基线观测：`2026-12-15 13:36:15.038 +08:00`
- 验证后复查：`2026-12-15 13:37:59.003 +08:00`

同一任务、Topic、分区 0 的 `CDC_STATS_KAFKA_OFFSET`：

| 字段 | 首次读取 | 验证后复查 |
| --- | --- | --- |
| 行数 | 1 | 1 |
| TASK_CODE | LARGE_SCREEN_KAFKA_STATS | LARGE_SCREEN_KAFKA_STATS |
| TOPIC_NAME | cdc.sync.server.logs.v1 | cdc.sync.server.logs.v1 |
| PARTITION_ID | 0 | 0 |
| NEXT_OFFSET | 32,792,690 | 32,792,690 |
| CREATE_TIME | 2026-12-09 16:32:01 | 2026-12-09 16:32:01 |
| UPDATE_TIME | 2026-12-10 12:13:08 | 2026-12-10 12:13:08 |

### 5.4 位点判断

同一观测窗口内：

- `beginningOffset = 3,267,597`
- `NEXT_OFFSET = 32,792,690`
- `endOffset = 65,142,029`

满足 `beginning ≤ NEXT_OFFSET < end`，位点唯一且有效，**具备续跑条件**；当前位点距离为 `endOffset − NEXT_OFFSET = 32,349,339`。该差值仅表示 Kafka 位点距离，不等于有效同步记录数；Topic 可能持续写入，后续以 003 实时观测为准。本轮未初始化、未推进、未重置位点，历史值 `32,792,690` 仅作比较，未作为输入。

### 5.5 五张统计表摘要

验证前（13:36:15 基线）与验证后（13:37:59 复查）结果完全一致：

| 表名 | 行数 | SUCCESS 合计 | ERROR 合计 | TOTAL 合计 | 最小 UPDATE_TIME | 最大 UPDATE_TIME |
| --- | ---: | ---: | ---: | ---: | --- | --- |
| CDC_STATS_CUMULATIVE_OVERVIEW | 1 | 32,722,290 | 70,400 | 32,792,690 | 2026-12-10 12:13:08 | 2026-12-10 12:13:08 |
| CDC_STATS_DAILY_OVERVIEW | 5 | 32,722,290 | 70,400 | 32,792,690 | 2026-12-09 16:33:03 | 2026-12-10 12:13:08 |
| CDC_STATS_DIM_CUMULATIVE | 3 | 65,444,580 | 140,800 | 65,585,380 | 2026-12-09 16:33:10 | 2026-12-10 12:13:08 |
| CDC_STATS_DIM_DAILY | 12 | 65,444,580 | 140,800 | 65,585,380 | 2026-12-09 16:33:01 | 2026-12-10 12:13:08 |
| CDC_STATS_HOURLY_OVERVIEW | 16 | — | — | 32,792,690 | 2026-12-09 16:32:16 | 2026-12-10 12:13:08 |

补充核对：

- `CDC_STATS_CUMULATIVE_OVERVIEW` 行值：`SUCCESS_COUNT=32,722,290`、`ERROR_COUNT=70,400`、`TOTAL_COUNT=32,792,690`，`LAST_BATCH_ID` 为空，`UPDATE_TIME=2026-12-10 12:13:08`。
- `CDC_STATS_DAILY_OVERVIEW` 共 5 个统计日期：`2026-11-11`、`2026-11-12`、`2026-12-08`、`2026-12-09`、`2026-12-10`；`TOTAL_COUNT` 合计 `32,792,690`，`UPDATE_TIME` 范围为 `2026-12-09 16:33:03` 至 `2026-12-10 12:13:08`。
- 维度表按多行维度记录汇总，其 `TOTAL` 合计为各维度行之和，不能直接与概览表总计比较；上述数值为实际查询结果。
- 五张表行数、合计计数、更新时间在验证前后逐项一致；任务配置与位点亦逐项一致，本轮验证未修改数据库状态。

## 6. 前后核对与资源释放

- 任务配置：`LARGE_SCREEN_KAFKA_STATS` 行数、`ENABLED=1`、`BATCH_SIZE=1000`、`UPDATE_TIME` 前后一致。
- 中心端配置：`CDC_SERVER` 数量 1；`Server001` 的 `server-log-topic-name` 配置行数 1、值 `cdc.sync.server.logs.v1` 前后一致。
- 消费位点：`NEXT_OFFSET=32,792,690`、`CREATE_TIME`、`UPDATE_TIME` 前后一致。
- 五张统计表摘要：行数、计数合计、最小/最大更新时间前后一致。
- 临时验证程序已关闭 Spring 上下文及一次性 Kafka 消费者（`CONSUMER_CLOSED=true`），进程正常退出。
- 验证后未发现遗留 Java/Kafka 进程或 8080/5173/5201 监听端口；临时验证程序目录已清理。
- 外置配置文件按任务要求保留。

## 7. 结论、遗留风险与后续

- A30：**PASS**（真实 SASL 认证、指定 Topic 元数据、分区 0 起止位点只读验证通过）。
- A41：本轮完成只读前置数据收集，真实续读及消费核对仍待 `LARGE-SCREEN-KAFKA-SASL-003`；不得将本轮结果视为续跑或消息读取已通过。
- 现有位点处于有效可读区间，地址、协议、机制、凭据及外置文件权限满足后续验证前置条件；未发现阻碍 003 的配置或位点问题。
- 遗留风险/注意事项：
  - 本次仅验证元数据与边界读取，未验证真实 Fetch 消息权限及实际消息内容；003 需按授权读取并核对。
  - Topic 持续写入且当前位点距离较大（`endOffset − NEXT_OFFSET = 32,349,339` 位点距离），003 需在同一观测窗口重新核对边界与位点，不能将历史距离直接作为有效同步量。
  - `SASL_PLAINTEXT` 不提供传输加密，仅在指定开发网络使用。
  - 后续启动正式单后端时需确认通过外置配置路径加载 `/agent/cdc-config-platform-config/application.yml`，且启动前确认无旧消费实例。
- `LARGE-SCREEN-KAFKA-SASL-003` 的真实消息读取、正式后端重启、五表增量对账、A41～A43 与页面目测仍待另行批准；历史 A03「提交失败/结果未知」子项保持 `BLOCKED`。
- Git 状态：HEAD 为 `6f0b6c5d2e949fdde0fb8618015c3fb986c223f2`；本轮新增本报告文件；既有 `.claude/settings.local.json` 修改保留；未执行暂存、提交或推送。
