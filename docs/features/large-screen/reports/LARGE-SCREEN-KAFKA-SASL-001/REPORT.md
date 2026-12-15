# LARGE-SCREEN-KAFKA-SASL-001 · 实施与隔离验证报告

## 1. 任务与版本

- 任务编号：`LARGE-SCREEN-KAFKA-SASL-001`
- 提示词：`docs/features/large-screen/prompts/LARGE-SCREEN-KAFKA-SASL-001.md`
- 分支：`develop`
- 任务开始前 Commit：`2711ffc1c9e1ae03a4d0e9a59291fc145403e0d4`
- 环境：JDK `1.8.0_202`、Maven `3.8.8`（`/usr/local/maven`），已加载 `agent-env.sh`
- 本轮授权：实施、隔离测试、后端构建及报告；**未授权 `git add`/`git commit`/`git push`**，未执行任何 Git 写操作。
- 本轮未连接真实 Kafka、Oracle 或 ZooKeeper；未启动平台服务或真实消费者；未写服务器外置认证配置文件；未执行 40/41/43 等数据库脚本；未修改前端、数据库结构、`ENVIRONMENT.md` 或其他功能基线。
- 工作区既有的 `.claude/settings.local.json` 修改保持原样，未纳入本任务变更。

## 2. 影响范围与变更文件

生产代码修改：

- `backend/src/main/resources/application.yml` —— 合并 `cdc.kafka` 五项公共连接配置；移除 `cdc.large-screen.kafka.bootstrap-servers` 及旧 `CDC_KAFKA_BOOTSTRAP_SERVERS` 占位符；保留四项大屏专用参数及环境变量覆盖能力。
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/config/KafkaStatsProperties.java` —— 移除地址字段及相关判断，仅保留 `client-id`、`poll-timeout-ms`、`alarm-interval-seconds`、`retry-backoff-ms`。
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngine.java` —— 接收并复制公共客户端属性后追加专用参数；区分认证及分区边界成功、位点就绪日志；越界不记录位点就绪；异常日志仅输出异常类型及安全字段。
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerStartup.java` —— 按地址、任务配置/ENABLED、公共配置校验、Topic 解析顺序启动单线程；异常分类处理；终止类错误退出并释放消费者；临时故障保留退避重试；停机中断优先退出。

生产代码新增：

- `backend/src/main/java/com/bsoft/cdcconfig/common/kafka/KafkaConnectionProperties.java` —— 公共五项配置绑定，默认协议 `SASL_PLAINTEXT`、机制 `PLAIN`；过滤系统环境属性源，避免旧环境变量 `CDC_KAFKA_BOOTSTRAP_SERVERS` 经宽松绑定误启用连接；字符串表示掩码凭据。
- `backend/src/main/java/com/bsoft/cdcconfig/common/kafka/KafkaClientPropertiesBuilder.java` —— 逐字段校验并汇总缺失项；仅支持 `SASL_PLAINTEXT` + `PLAIN`，不回退无鉴权；按需生成客户端独立 `sasl.jaas.config`，先转义反斜杠再转义双引号，保留有效凭据原文。
- `backend/src/main/java/com/bsoft/cdcconfig/common/kafka/KafkaClientConfigurationException.java` —— 安全配置异常，消息仅包含字段名、支持项和修正建议。
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaConsumerFailureClassifier.java` —— 沿包装原因链分类配置、认证、授权及临时故障，支持循环引用链终止。

测试修改与新增：

- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngineTest.java` —— 适配新构造器并增加客户端属性复制与专用参数追加测试。
- `backend/src/test/java/com/bsoft/cdcconfig/common/kafka/KafkaConnectionPropertiesTest.java`（新增）
- `backend/src/test/java/com/bsoft/cdcconfig/common/kafka/KafkaClientPropertiesBuilderTest.java`（新增）
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaConsumerFailureClassifierTest.java`（新增）
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerStartupTest.java`（新增）

文档：

- `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-001/REPORT.md`（本文件）
- `docs/features/large-screen/README.md` —— 仅回写 001 实际进度。

## 3. 配置迁移

仓库 `application.yml` 目标配置：

```yaml
cdc:
  kafka:
    bootstrap-servers: ""
    security-protocol: SASL_PLAINTEXT
    sasl-mechanism: PLAIN
    username: ""
    password: ""
  large-screen:
    kafka:
      client-id: ${CDC_KAFKA_CLIENT_ID:cdc-config-large-screen-stats}
      poll-timeout-ms: ${CDC_KAFKA_POLL_TIMEOUT_MS:1000}
      alarm-interval-seconds: ${CDC_KAFKA_ALARM_INTERVAL_SECONDS:60}
      retry-backoff-ms: ${CDC_KAFKA_RETRY_BACKOFF_MS:5000}
```

- 仓库仅保留结构、默认值与空凭据；真实地址、用户名和密码只由服务器运行目录外置 `config/application.yml` 的 `cdc.kafka` 五项提供，修改后重启生效。
- 仅保留旧地址键 `cdc.large-screen.kafka.bootstrap-servers` 或仅设置旧环境变量 `CDC_KAFKA_BOOTSTRAP_SERVERS` 时不会触发连接。
- 未引入第二个启用开关，仍沿用 `CDC_STATS_TASK_CONFIG.ENABLED`；未改动表结构或初始化脚本。

## 4. 异常分类与处理

| 分类 | 覆盖异常 | 处置 |
| --- | --- | --- |
| 配置错误 | `KafkaClientConfigurationException`、`ConfigException`、`InvalidConfigurationException` | 仅记录字段名和修正建议，暂停消费并退出循环 |
| 认证失败 | `AuthenticationException`（含 `SaslAuthenticationException` 等）、`LoginException`、`SaslException` | 记录认证失败类别，停止重试，修正配置后重启；不读取/初始化/推进位点 |
| Topic 授权失败 | `AuthorizationException`（含 `TopicAuthorizationException`） | 指明访问被拒绝、Topic 与权限核对，暂停至重启，不按临时断网重试 |
| 临时故障 | 网络超时、断网、Broker 暂不可用及其他 `RuntimeException` | 保持既有退避重试与恢复；恢复时按库内已提交进度继续 |

- 分类沿包装原因链及循环安全集合识别，覆盖构造、分区边界读取、poll 和运行中重新认证。
- 终止类错误与临时故障退出路径均通过 `finally` 关闭消费者；关闭可重复调用。
- 日志仅输出固定原因、字段名、任务/Topic/分区及异常简单类名；不输出异常消息、堆栈、密码或完整 JAAS。

## 5. 测试与构建结果

### 5.1 大屏 Kafka 与公共 Kafka 定向测试

命令：

```bash
cd /agent/cdc-config-platform/backend
source /agent/cdc-config-platform/agent-env.sh
mvn -Dtest='com.bsoft.cdcconfig.common.kafka.*Test,com.bsoft.cdcconfig.largescreen.stats.kafka.**.*Test' test
```

结果：`Tests run: 103, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

明细：

- `KafkaStatsConsumerEngineTest`：24
- `KafkaStatsConsumerStartupTest`：14
- `KafkaConsumerFailureClassifierTest`：3
- `KafkaStatsResultWriterTest`：4
- `KafkaBatchAggregatorTest`：8
- `KafkaStatsConfigLoaderTest`：8
- `KafkaStatsTopicResolverTest`：6
- `KafkaLogMessageParserTest`：14
- `KafkaStatsBatchServiceTest`：9
- `KafkaClientPropertiesBuilderTest`：8
- `KafkaConnectionPropertiesTest`：5

### 5.2 受影响大屏查询与日志查询隔离回归

命令：

```bash
cd /agent/cdc-config-platform/backend
mvn -Dtest='DimKeyBuilderTest,LargeScreenControllerTest,LargeScreenMapperSqlCheckTest,LargeScreenServiceTest,LogQueryConfigTest,LogQueryControllerTest,LogCursorCodecTest,LogQueryFingerprintTest,LogQueryStaticCheckTest,LogQueryMapperXmlCheckTest,LogQueryServiceImplTest' test
```

结果：`Tests run: 194, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

明细：

- `LargeScreenServiceTest`：28
- `DimKeyBuilderTest`：19
- `LargeScreenMapperSqlCheckTest`：8
- `LargeScreenControllerTest`：3
- `LogQueryConfigTest`：9
- `LogQueryMapperXmlCheckTest`：13
- `LogQueryFingerprintTest`：10
- `LogCursorCodecTest`：28
- `LogQueryControllerTest`：13
- `LogQueryServiceImplTest`：53
- `LogQueryStaticCheckTest`：10

### 5.3 后端构建

```bash
cd /agent/cdc-config-platform/backend
mvn -DskipTests clean package
```

结果：`BUILD SUCCESS`，生成 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`。

### 5.4 未执行项

- `OracleReadOnlySnapshotIntegrationTest` 未执行：需要真实 Oracle，本轮禁止连接真实数据库。
- 未启动 8080/5173/5201 或真实 Kafka 消费者；未执行真实 Broker 认证、真实消费、真实位点及页面实测。
- `git diff --check` 无输出；新增及修改源码中仅含合成测试凭据标记，无真实凭据、构建产物或运行日志纳入交付。

## 6. A29～A44 逐项证据

| 用例 | 证据类型与结果 | 未验证项 |
| --- | --- | --- |
| A29 | 隔离自动化通过：`application.yml` 默认值、四项专用参数与覆盖、临时外置 YAML 绑定及修改后重新绑定、仅旧键/旧环境变量不触发连接 | 未执行真实进程重启及真实外置文件 |
| A30 | 未执行 | 留待 `LARGE-SCREEN-KAFKA-SASL-002` 真机只读验证 |
| A31 | 隔离自动化通过：null/空串/纯空白地址时正常返回、不加载任务、不创建消费者；历史查询回归通过 | 未启动真实平台服务 |
| A32 | 隔离自动化通过：协议、机制、用户名、密码逐项缺失或空白均指出字段并暂停，零工厂调用；全缺失汇总列出 | — |
| A33 | 隔离自动化通过：`PLAINTEXT`、`SASL_SSL`、小写协议及 `SCRAM-SHA-256`、`GSSAPI`、小写机制均拒绝且不回退 | — |
| A34 | 隔离自动化通过：直接错误凭据及嵌套认证/机制不匹配异常后暂停、退出、关闭消费者、无重试、无进度读取/初始化/提交，日志安全 | 未连接真实 Broker 注入错误凭据 |
| A35 | 隔离自动化通过：错误密码暂停且无进度写入；修正凭据后新启动可重新认证并消费提交 | 未执行真实服务重启 |
| A36 | 隔离自动化通过：`TopicAuthorizationException` 与认证失败分类及日志区分，明确权限提示，无重试、无进度、关闭消费者 | 未连接真实 Broker 验证 Topic 权限 |
| A37 | 隔离自动化通过：含双引号、反斜杠及组合字符的测试凭据经外置 YAML 绑定、JAAS 转义、`JaasContext` 解析及 `ConsumerConfig` `Password` 解析后与原值一致 | — |
| A38 | 隔离自动化与静态检查通过：正常启动、配置错误、认证/授权日志、异常消息与配置对象输出均无凭据或完整 JAAS；接口契约未变且无认证信息字段，查询控制器回归通过；交付文件扫描无真实凭据 | 未启动真实服务检查接口响应 |
| A39 | 隔离自动化通过：有效配置下任务停用返回且不解析 Topic、不创建消费者；重新启用仍经任务配置加载、中心端/Topic 解析与批量大小传参，Topic 异常仍暂停 | — |
| A40 | 隔离自动化通过：启动超时退避后二次连接成功、运行中断网退避后按已提交位点续读且不重复计数、运行中重新认证失败终止且无进度写入 | 未对真实网络断连进行验证 |
| A41 | 隔离位点边界回归通过：无记录初始化、低于起点推进缺口、等于末端等待、高于末端越界告警且不记录消费就绪、有效位点续读 | 真实 Kafka 边界与 Oracle 位点核对留待 003 |
| A42 | 隔离自动化通过：五表增量聚合与写入、跳过记录、时间/维度归属、CAS 冲突、事务提交失败/结果未知恢复均无重复计数 | 真实消费前后五表快照对账留待 003 |
| A43 | 未执行 | 留待 `LARGE-SCREEN-KAFKA-SASL-003` 真实非零数据对账与页面目测 |
| A44 | 隔离自动化回归通过：消息分类、坏消息跳过、消费边界、机构/目标库口径、历史快照及 Oracle 日志查询配置/服务/控制器/游标/静态检查与 Mapper 检查 | 页面实测未执行，不以模拟代替页面实测 |

历史 `LARGE-SCREEN-ACCEPTANCE-001` 中 A03「提交失败/结果未知」子项仍保留 `BLOCKED`；本轮不替代该项实测。

## 7. 风险与后续

- 真实 Broker 的 `SASL_PLAINTEXT` + `PLAIN` 认证、Topic 元数据与授权结果尚未实测，须在 002 使用正确凭据只读验证；`SASL_PLAINTEXT` 不加密传输。
- 真实服务器外置配置文件与进程重启流程尚未执行，部署时需按设计放置外置 `config/application.yml` 并确认无旧消费者后重启唯一 8080 后端。
- 001 未启动前端/后端/真实消费者，未验证真实非零数据展示及页面行为；不得将本轮隔离测试视为真实认证、真实消费、非零目测或整体正式验收通过。
- `ENVIRONMENT.md` 修订按任务要求暂缓，旧地址环境变量与双实例命令仅保留历史追溯。
