# LARGE-SCREEN-KAFKA-SASL-002 · 开发环境真实鉴权与只读核对

2026-12-15 负责人批准本任务。代码基线为 `223c058b9176e0da73e82998b8f3bac571d823d3`。目标是使用 001/R1 已发布的 Java 代码加载真实外置文件，验证 A30，并为 A41 收集只读前置数据。不要启动正式消费者。

## 1. 现场与授权

- 在 `/agent/cdc-config-platform` 主工作区阅读 `CLAUDE.md`，按规范加载 `agent-env.sh`，核对 develop、环境和 Git 状态。阅读[任务登记](../README.md)、[需求](../REQUIREMENTS.md#kafka-sasl-认证适配)、[验收](../ACCEPTANCE.md#kafka-sasl-认证适配)、[设计](../DESIGN.md#kafka-sasl-认证适配)及 [R1 报告](../reports/LARGE-SCREEN-KAFKA-SASL-001/REVIEW-R1.md)。
- 允许 fetch。若仅落后本次已批准的两份文档、无分叉且不会覆盖本地改动，可快进同步。保留个人配置及其他工作成果。确认 001/R1 已包含，检查是否已有统计消费进程，不停止他人服务。若发现正在消费，报告可能影响对账，不将前后变化归因于本次验证。
- 授权配置开发服务器外置 YAML、只读访问指定开发 Kafka 及开发 Oracle。不得连接生产环境、ZooKeeper 或其他 Broker。不得启动 8080、5173、5201、sync-server、统计线程或完整平台。禁止 Oracle DDL/DML、位点初始化及重置、40/41/43 脚本、消息收发、消费组操作、Topic 创建删除及 ACL 修改。
- 不修改仓库业务文件、基线、环境文档或仓库内配置。仅允许新增下述本地报告及必要的脱敏证据。不得暂存、提交或推送。临时验证程序存放在仓库外。

## 2. 准备外置配置

负责人授权服务器 Agent 创建 `/agent/cdc-config-platform-config/application.yml` 并填写开发账号和实际明文密码。目录权限 0700，文件 0600，归属实际服务运行账号。先核实路径和归属，避免符号链接或误覆盖。若文件已存在，先在受限目录备份，保留其他配置，仅更新 `cdc.kafka`。若已正确配置则直接复用。使用受限临时文件原子替换，保留 YAML 字符原值，不把示例占位符当作密码。

```yaml
cdc:
  kafka:
    bootstrap-servers: "10.19.16.111:9092"
    security-protocol: SASL_PLAINTEXT
    sasl-mechanism: PLAIN
    username: "cdc_app"
    password: "<由服务器 Agent 填入已授权的开发密码>"
```

使用当前服务器 Agent 已获提供的开发凭据或明确指定的本地受限配置。不得猜测密码、搜索无关文件或回显完整配置。若缺少实际值，先完成可独立执行的只读检查，再请负责人通过本地受限输入提供缺失项。不得把密码写入命令参数、脚本源码、Git、日志、报告或截图。SASL_PLAINTEXT 不提供传输加密，仅在指定开发网络执行。

## 3. Oracle 只读基线

1. 按仓库规范确认开发库服务、主机及 schema 身份，不能仅凭 DB_NAME 判断。仅使用 SELECT，记录主机与库时间及时区。只查必要列。
2. 核对 `CDC_STATS_TASK_CONFIG` 中 `LARGE_SCREEN_KAFKA_STATS` 的唯一性、ENABLED 和 BATCH_SIZE。按正式规则从 `CDC_SERVER` 取得唯一中心端，再查 `CDC_SERVER_CONFIG` 中该中心端唯一的 `server-log-topic-name`。预期 `cdc.sync.server.logs.v1`。若异常或指向其他 Topic，报告并停止相关连接，不猜测或写回配置。
3. 从 `CDC_STATS_KAFKA_OFFSET` 按任务、实际 Topic、分区 0 查行数、NEXT_OFFSET、UPDATE_TIME。记录该任务五张统计表的行数和可核对的计数、更新时间摘要。历史值 32,792,690 仅供比较，绝不作为当前起点输入。任务停用或位点异常仅报告，不修复。

## 4. 真实鉴权验证

- 使用项目实际依赖与已发布类，构建仓库外一次性 Java 验证程序。必要时仅在 backend 进行不连接业务系统的编译或依赖类路径准备，不执行依赖外部系统的测试。禁止运行正式应用主类。
- 通过 Spring Boot 配置加载机制在最小非 Web 环境中加载指定外置文件，核实来源及五项绑定结果。仅装配实际 `KafkaConnectionProperties`、`KafkaClientPropertiesBuilder` 和需要的客户端工厂，不扫描应用，不加载 `KafkaStatsConsumerStartup`，不调用引擎 open/processOnce、进度服务或任何写入路径。重建最小环境复核可重复加载。严禁输出整个 Environment 或属性集合。
- 从实际构造器得到客户端参数，核对目标地址、协议和机制。沿用正式 String 反序列化及 `enable.auto.commit=false`、`auto.offset.reset=none`，额外明确 `allow.auto.create.topics=false`。使用独立 client-id、有限超时、无 group.id，通过实际工厂创建一次性客户端。禁止伪造成功或以其他工具独立连通代替产品代码验证。
- 仅查询目标 Topic 的 `partitionsFor`、分区 0 的 `beginningOffsets` 与 `endOffsets`。预期分区集合为 {0}。不调用 subscribe、poll、commit 或获取消息内容。认证、授权、配置、超时或网络异常分别报告，禁止降级或反复试错，始终在 finally 或 try-with-resources 关闭客户端和临时上下文。
- 仅当真实认证及指定分区元数据、边界读取均成功时记录 A30 PASS。创建对象成功不算通过。读取元数据及边界不能证明 Fetch 消息权限，实际读取待 003。若未取得分区边界，禁止推算积压。

## 5. 位点判断与结束核验

记录同一观测窗口的 beginning、end、NEXT_OFFSET 及时间。Topic 可能持续写入，差值表示位点距离，不等于有效同步记录数。

| 条件 | 只读结论 |
| --- | --- |
| 位点唯一且 beginning ≤ NEXT_OFFSET < end | 可续读，当前位点距离为 end − NEXT_OFFSET |
| NEXT_OFFSET = end | 已追平该次快照，等待新增日志 |
| NEXT_OFFSET < beginning | 报告保留缺口和可读区间，留待负责人决定，不推进 |
| NEXT_OFFSET > end | 报告越界，暂停后续启用，不回拨 |
| 无位点、重复或异常 | 单独报告，禁止初始化或以 0 代替 |

复查任务配置、同一位点和五表摘要，逐项列示前后差异。确认临时进程退出、未启动正式服务、无残留消费者。保留受限外置文件供后续使用，清理本任务临时程序。任何失败均按事实记录，勿输出原始敏感异常。

## 6. 交付

写入 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-002/REPORT.md`。回传配置路径及权限、代码版本、认证结果、Topic 与分区、边界、位点及差值、前后核对、资源释放、A30 结论、遗留风险、Git 状态和 CLAUDE.md 规定的结果块。真实消息读取、正式后端重启、五表增量对账、A41～A43 与页面目测仍待 003。保持 A03 历史子项 BLOCKED。

本任务结束后停止。不得自动恢复消费，003 的 Oracle 写入与服务启动须另行批准。
