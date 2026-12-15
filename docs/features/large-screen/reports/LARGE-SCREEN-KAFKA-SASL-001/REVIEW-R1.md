# LARGE-SCREEN-KAFKA-SASL-001-R1 · Spring 构造注入复核与修复报告

## 1. 背景与基线

- 任务编号：`LARGE-SCREEN-KAFKA-SASL-001-R1`
- 分支：`develop`
- 基线 Commit：`572d5701346548ab8fd3d7c2613832e136eb2d6a`（`LARGE-SCREEN-KAFKA-SASL-001` 已发布远程版本）
- 任务开始前工作区：仅有既有 `.claude/settings.local.json` 个人配置修改，未触碰；无其他未提交变更。
- 复核来源：远程代码审查指出 `KafkaConnectionProperties` 与 `KafkaStatsConsumerStartup` 两个 `@Component` 存在多构造器但缺少 `@Autowired` 的风险，且既有单元测试通过 `new` 构造，未覆盖真实 Spring 容器装配。
- 实际依赖版本：
  - Spring Boot `2.7.18`
  - Spring Framework `5.3.31`（`spring-context`、`spring-beans`、`spring-core`）
- 本轮仅执行隔离测试与后端构建；未连接真实 Kafka、Oracle、ZooKeeper，未启动正式前后端服务或真实消费者，未执行数据库/ZooKeeper 写操作，未执行任何 Git 写操作（`git add`/`commit`/`push`）。

## 2. 修复前复现步骤与结果

复现方式：使用轻量 `AnnotationConfigApplicationContext` 注册真实 Spring 环境与模拟依赖，直接注册目标生产类，不通过 `new` 或手工 `@Bean` 调用目标构造器绕过容器装配；先验证 `KafkaConnectionProperties` 单独装配、`KafkaStatsConsumerStartup` 单独装配，再验证二者联合装配。

修复前新增 `KafkaStatsSpringContextTest`（3 个测试方法）执行：

```bash
cd /agent/cdc-config-platform/backend
source /agent/cdc-config-platform/agent-env.sh
mvn -Dtest=KafkaStatsSpringContextTest test
```

修复前实际结果：3 个测试全部失败（3 errors），`context.refresh()` 在创建目标 Bean 时抛出 `BeanCreationException`，最内层异常均为 `NoSuchMethodException: <init>()`：

- `KafkaConnectionProperties` 装配：

```text
org.springframework.beans.factory.BeanCreationException: Error creating bean with name 'kafkaConnectionProperties':
Instantiation of bean failed; nested exception is org.springframework.beans.BeanInstantiationException:
Failed to instantiate [com.bsoft.cdcconfig.common.kafka.KafkaConnectionProperties]:
No default constructor found; nested exception is java.lang.NoSuchMethodException:
com.bsoft.cdcconfig.common.kafka.KafkaConnectionProperties.<init>()
```

- `KafkaStatsConsumerStartup` 装配：

```text
org.springframework.beans.factory.BeanCreationException: Error creating bean with name 'kafkaStatsConsumerStartup':
Instantiation of bean failed; nested exception is org.springframework.beans.BeanInstantiationException:
Failed to instantiate [com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaStatsConsumerStartup]:
No default constructor found; nested exception is java.lang.NoSuchMethodException:
com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaStatsConsumerStartup.<init>()
```

- 联合装配：失败于上述目标 Bean 创建阶段（`kafkaConnectionProperties`）。
- 失败位置：Spring `DefaultListableBeanFactory` 实例化目标 Bean 的构造器选择阶段，并非测试缺少 `Environment` 或业务依赖（相关依赖 Bean 已注册）。
- 修复前未进入后续启动监听、消费资源释放等场景：容器刷新即因目标 Bean 无法实例化而中止，未单独绕过装配补测；不标记为通过。

## 3. 根因分析

- `KafkaConnectionProperties` 存在 `public KafkaConnectionProperties(Environment)` 与 `private` 五项字符串构造器，共有多个构造器。
- `KafkaStatsConsumerStartup` 存在 `public` 十参数生产构造器与包级 11 参数测试辅助构造器，共有多个构造器。
- Spring Framework 对“多构造器且未标注 `@Autowired`”的 Bean 不会自动选择唯一生产构造器，而是回退查找无参默认构造器；两个类都没有无参构造器，因此容器装配失败。
- 既有单元测试直接 `new` 生产对象或包级构造器，未暴露真实 Spring 容器构造器选择问题。

## 4. 实际修复内容

仅做最小修复：

- `backend/src/main/java/com/bsoft/cdcconfig/common/kafka/KafkaConnectionProperties.java`
  - 引入 `org.springframework.beans.factory.annotation.Autowired`。
  - 在 `public KafkaConnectionProperties(Environment environment)` 生产构造器上增加 `@Autowired`。
  - 私有五项字符串构造器与 `of(...)` 保持不变。
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerStartup.java`
  - 引入 `org.springframework.beans.factory.annotation.Autowired`。
  - 在 `public` 十参数生产构造器上增加 `@Autowired`，内部继续委托包级 11 参数构造器并传入 `Thread::sleep`。
  - 包级 11 参数测试辅助构造器保持可用，未增加无参构造器、字段注入或改变任何业务逻辑。

未改动配置绑定规则、Kafka 认证协议/机制校验、JAAS 构造与转义、位点管理、异常分类与重试规则、数据库事务机制或其他模块。

## 5. 新增 Spring 容器装配测试设计

新增文件：`backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsSpringContextTest.java`。

设计要点：

- 使用 `AnnotationConfigApplicationContext`，通过 `Environment` Bean 与 `MapPropertySource` 提供配置；目标生产类通过 `context.register(...)` 交给 Spring 容器装配，不通过手工 `@Bean` 或 `new` 绕过装配。
- 轻量容器不会自动发布 `ApplicationReadyEvent`；涉及启动行为的测试显式调用 `context.publishEvent(new ApplicationReadyEvent(mock(SpringApplication.class), new String[0], context))`，并通过日志、加载器调用、消费者工厂、工作线程及提交器等可观察结果确认监听逻辑确实执行，而不是仅凭容器刷新成功断言。
- 外部依赖使用模拟对象与脚本化内存消费者，不连接真实 Kafka、Oracle 或 ZooKeeper。

测试场景与方法：

| 编号 | 测试方法 | 验证内容 |
| --- | --- | --- |
| T01 | `connectionPropertiesIsCreatedBySpringContainer` | 容器创建 `KafkaConnectionProperties`；上下文启动成功；Bean 唯一；通过正式构造器从 `Environment` 绑定五项配置。 |
| T02 | `consumerStartupIsCreatedBySpringContainer` | 容器创建 `KafkaStatsConsumerStartup`；Bean 唯一；依赖注入完成且无需注册 Sleeper Bean；发布就绪事件后 `loader.load()` 被调用，未创建消费者与工作线程。 |
| 联合 | `bothComponentsAreAssembledTogetherBySpringContainer` | 真实 `KafkaConnectionProperties` 与 `KafkaStatsConsumerStartup` 在同一容器中联合装配成功。 |
| T03 | `blankBrokerPausesAfterReadyEventWithoutCreatingConsumer` | `cdc.kafka.bootstrap-servers` 为空；上下文正常启动；发布就绪事件后暂停消费，不调用加载器、Topic 解析器、消费者工厂或位点组件，不创建消费者与工作线程；日志含安全提示。 |
| T04 | `missingAuthParametersPauseAfterReadyEventWithoutCreatingConsumer` | 分别缺失用户名与密码（使用合成标记值）；已加载启用任务；发布事件后暂停消费；无消费者、工作线程及位点访问；日志指出缺失字段且不包含测试标记、完整 JAAS 或 `PlainLoginModule`。 |
| T05 | `disabledTaskSkipsConsumerAfterReadyEvent` | 完整合成认证配置，任务 `ENABLED=0`；发布事件后加载任务并跳过消费；不解析 Topic、不创建消费者/工作线程、不访问位点；日志含“已停用”。 |
| T06 | `fullSimulatedConfigurationAssemblesAndConsumesThroughFactoryMock` | 完整合成配置与启用任务；发布事件后工厂收到正确 bootstrap、协议、机制、client-id、关闭自动提交、`auto.offset.reset=none`、反序列化器、批量大小 7；JAAS 解析后的用户名/密码与含引号、反斜杠原文一致；通过模拟消费者完成一次批次提交；日志含线程启动、认证边界与位点就绪且无敏感信息。 |
| T07 | `closingSpringContextRunsDestroyCallbackAndReleasesConsumer` | 完整配置下发布事件并确认工作线程运行；调用 `context.close()` 后 `@PreDestroy` 销毁回调生效，工作线程退出，模拟消费者关闭，引擎状态为 `CLOSED`，无残留同名工作线程。 |

## 6. 修复前后对比

| 项目 | 修复前 | 修复后 |
| --- | --- | --- |
| `KafkaConnectionProperties` Spring 装配 | FAILED：`BeanCreationException` → `BeanInstantiationException: No default constructor found` → `NoSuchMethodException: <init>()` | PASS：容器创建唯一 Bean，绑定值正确 |
| `KafkaStatsConsumerStartup` Spring 装配 | FAILED：同类构造器选择异常 | PASS：容器创建唯一 Bean，10 参生产构造器完成依赖注入 |
| 联合装配 | FAILED：在目标 Bean 创建阶段中止 | PASS：两个目标 Bean 同时装配成功 |
| Broker 地址为空的启动（Spring 启动监听） | 未执行：修复前容器无法完成目标 Bean 装配，未进入启动监听阶段，未绕过装配单独补测 | PASS：容器正常启动，就绪事件触发监听后暂停，无消费者、无工作线程 |
| 消费资源释放（Spring 容器关闭） | 未执行：修复前容器无法完成目标 Bean 装配，未进入该场景 | PASS：销毁回调执行，工作线程退出，模拟消费者关闭，引擎为 `CLOSED`，无残留工作线程 |
| 认证参数缺失暂停（Spring 启动监听） | 未执行：同上装配阻塞 | PASS：加载启用任务后暂停，无消费者及位点访问，日志无敏感信息 |
| 任务停用跳过（Spring 启动监听） | 未执行：同上装配阻塞 | PASS：加载任务后跳过，无 Topic 解析、消费者及工作线程 |
| 完整模拟配置消费（Spring 启动监听） | 未执行：同上装配阻塞 | PASS：完整装配并触发监听，模拟工厂收到正确连接/认证参数，完成一次模拟提交，无真实网络/数据库连接 |

## 7. 测试与构建结果

### 7.1 新增 Spring 容器装配测试

命令：

```bash
cd /agent/cdc-config-platform/backend
source /agent/cdc-config-platform/agent-env.sh
mvn -Dtest=KafkaStatsSpringContextTest test
```

结果：`Tests run: 8, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

### 7.2 公共 Kafka 配置与大屏 Kafka 定向测试

命令：

```bash
cd /agent/cdc-config-platform/backend
mvn -Dtest='com.bsoft.cdcconfig.common.kafka.*Test,com.bsoft.cdcconfig.largescreen.stats.kafka.**.*Test' test
```

结果：`Tests run: 111, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

说明：该结果包含上述新增 `KafkaStatsSpringContextTest` 的 8 个用例；与 001 基线 103 个用例相比新增 8 个，无重复计数。明细：

- `KafkaStatsConsumerEngineTest`：24
- `KafkaStatsConsumerStartupTest`：14
- `KafkaStatsSpringContextTest`：8（新增）
- `KafkaConsumerFailureClassifierTest`：3
- `KafkaStatsResultWriterTest`：4
- `KafkaBatchAggregatorTest`：8
- `KafkaStatsConfigLoaderTest`：8
- `KafkaStatsTopicResolverTest`：6
- `KafkaLogMessageParserTest`：14
- `KafkaStatsBatchServiceTest`：9
- `KafkaClientPropertiesBuilderTest`：8
- `KafkaConnectionPropertiesTest`：5

### 7.3 大屏查询与日志查询隔离回归

命令：

```bash
cd /agent/cdc-config-platform/backend
mvn -Dtest='DimKeyBuilderTest,LargeScreenControllerTest,LargeScreenMapperSqlCheckTest,LargeScreenServiceTest,LogQueryConfigTest,LogQueryControllerTest,LogCursorCodecTest,LogQueryFingerprintTest,LogQueryStaticCheckTest,LogQueryMapperXmlCheckTest,LogQueryServiceImplTest' test
```

结果：`Tests run: 194, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`，与 001 基线一致。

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

### 7.4 后端构建与静态检查

```bash
cd /agent/cdc-config-platform/backend
mvn -DskipTests clean package
```

结果：`BUILD SUCCESS`，生成 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`。

`git diff --check`：无输出、返回码 0。

## 8. 实际变更文件

- `backend/src/main/java/com/bsoft/cdcconfig/common/kafka/KafkaConnectionProperties.java`（修改：生产构造器增加 `@Autowired` 与导入）
- `backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerStartup.java`（修改：生产构造器增加 `@Autowired` 与导入）
- `backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsSpringContextTest.java`（新增：8 个 Spring 容器装配与启动监听测试）
- `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-001/REVIEW-R1.md`（新增：本报告）

既有 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-001/REPORT.md` 保持原样；未修改前端代码、README、REQUIREMENTS、ACCEPTANCE、DESIGN、ENVIRONMENT.md 或其他基线文件；既有 `.claude/settings.local.json` 个人配置修改保持原样、未纳入本任务。

## 9. 未验证项与风险

- 未连接真实 Kafka Broker，未实测 `SASL_PLAINTEXT` + `PLAIN` 真实认证、Topic 元数据及授权结果；真实只读验证仍留待 `LARGE-SCREEN-KAFKA-SASL-002`。
- 未启动完整 Spring Boot 应用或正式前后端服务；本轮通过轻量 `AnnotationConfigApplicationContext` 验证 Spring 5.3.31 下构造器注入、就绪事件监听与销毁回调行为，不等同于完整服务部署与真实进程重启验证。
- 未连接真实 Oracle，未执行数据库集成测试、真实位点读取/提交或生产数据对账；相关验证留待 `LARGE-SCREEN-KAFKA-SASL-003`。
- 真实服务器外置 `config/application.yml` 与重启部署流程未在本轮执行，仍由后续部署/验收任务覆盖。
- 本轮未执行 Git 暂存、提交或推送，变更保留在本地工作区等待人工复核与发布授权。
