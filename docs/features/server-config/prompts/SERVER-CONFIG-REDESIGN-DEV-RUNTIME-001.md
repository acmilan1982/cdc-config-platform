# SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001 · 第 5 步开发环境启动与只读联调

## 1. 交付目标和授权边界

为负责人提供当前版本的“配置管理 → 中心端配置”页面，核实后端查询与前端代理，成功后保持运行。最高状态为开发环境只读联调通过、等待负责人视觉确认。任务登记不等于获得现场操作授权。收到负责人明确下发的启动指令后，按其范围执行。

遵循根目录 CLAUDE.md（尤其 §5、§8～20、§22）和[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)。阅读[功能入口](../README.md)、[需求 §21](../REQUIREMENTS.md#sc-redesign)、[界面 §21](../UI.md#sc4-ui)、[接口 §12](../API.md#sc4-api)、[验收 §7](../ACCEPTANCE.md#sc-redesign-ac)、[迁移报告](../reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)、[后端 R1](../reports/SERVER-CONFIG-REDESIGN-BACKEND-001-R1/REPORT.md)和[前端 R1](../reports/SERVER-CONFIG-REDESIGN-FRONTEND-001-R1/REPORT.md)。

- 只允许在内网开发环境运行本平台。仅通过应用查询开发库，允许应用启动所需的只读 ZooKeeper 访问。不直连数据库，不查备份表，不执行 SQL 脚本，不访问生产。禁止配置保存、数据库或 ZooKeeper 写入、Kafka 连接及消费、统计表或位点更新。不得沿用历史任务的写入授权。
- 只做启动、只读检查及证据记录。不得修改源码、依赖、锁文件、配置文件、网络策略或系统服务，不安装软件。仅允许更新功能 README 第 5 步进度及本任务行，新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001/REPORT.md。不得提交运行日志、原始接口响应、配置值、认证信息、私有配置或未脱敏截图。
- 任何现有实例的停止、替换或重启均需另获授权。仅在下发指令允许时，可正常停止本次新启动且运行异常、启动失败或造成冲突的本任务进程。禁止批量杀进程、强杀或按端口盲停。

## 2. 启动前检查

1. 在 /agent/cdc-config-platform 核对 develop、HEAD、索引、工作区和远端。实际基准为启动指令指定的登记提交，唯一父提交应为 `b44f99eec6341c62475975c40895dc7575308baf`，差异仅本提示词和功能 README。仅按下发授权 fetch 和快进。保留原有 .claude/settings.local.json，不读取或改动。发现分叉、输入冲突或版本不符则停止报告。
2. 在同步可能影响运行中的 Vite 或清理构建目录之前先检查现有进程、工作目录、端口、代理和构建产物占用。通过进程归属、版本证据、监听和启动日志核实，不打印完整命令行或环境变量。已有实例仅在版本、环境和本任务隔离条件都可验证时复用，勿覆盖其运行产物。若旧版、来源不明、仍在消费的同平台后端或端口冲突阻止安全启动，保留现场，报告 PID、影响及建议处置，等待授权。不得启动第二个本平台后端或擅自改端口绕开冲突。
3. 核对 JDK 8、Maven、Node、npm、依赖及真实启动方式。依据[后端说明](../../../../backend/README.md)、[前端说明](../../../../frontend/README.md)、[Vite 配置](../../../../frontend/vite.config.ts)和实际外置配置来源，确认 dev 指向批准的 CDC 开发库。核对应用就绪监听器、定时任务、初始化和其他写入路径。若不能排除未授权写入，停止并报告。不要仅凭服务名判断环境。
4. 按 §15～17 构建。后端沿用已认可的外部资源隔离范围，在 backend 先执行下列两条命令，前端在 frontend 使用现有依赖依次执行 npm test、npm run build。复用时不得 clean 正被使用的目录，核对同版构建证据，必要时在仓库外隔离构建。不得启动真实资源测试，不能扩大排除范围。记录命令、退出码、测试及跳过数、产物来源。失败停止，禁止使用旧包。

```bash
mvn clean test -Dtest='*,!OracleReadOnlySnapshotIntegrationTest,!CdcConfigPlatformApplicationTests,!HealthControllerTest,!OracleDateMappingTest,!JobFailureServiceTest'
mvn clean package -Dtest='*,!OracleReadOnlySnapshotIntegrationTest,!CdcConfigPlatformApplicationTests,!HealthControllerTest,!OracleDateMappingTest,!JobFailureServiceTest'
```

## 3. 启动和大屏隔离

[KafkaConnectionProperties](../../../../backend/src/main/java/com/bsoft/cdcconfig/common/kafka/KafkaConnectionProperties.java) 排除系统环境变量属性源。[KafkaStatsConsumerStartup](../../../../backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerStartup.java) 在应用就绪后先检查连接地址，地址为空即返回。不要依赖清空旧环境变量，也不要修改外置文件、库中 ENABLED 或任务位点。

1. 核对 Spring Boot 命令行覆盖有效、无冲突启动参数，确认空地址会在创建 Kafka 客户端前生效。使用现有后台运行方式和正确工作目录，仅本次新进程通过命令行覆盖。以下为 backend 目录下的启动参数示例，保持现场已核实的开发配置来源。只在开发内网监听，日志放仓库外受限位置，避免调试输出配置值。

```bash
java -jar target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar \
  --spring.profiles.active=dev --server.address=0.0.0.0 --server.port=8080 \
  --cdc.kafka.bootstrap-servers= --logging.level.com.bsoft.cdcconfig=INFO \
  --logging.level.com.bsoft.cdcconfig.serverconfig.mapper=INFO
```

2. 在本次启动日志核对“未配置 cdc.kafka.bootstrap-servers，暂停大屏 Kafka 消费，不连接任何默认 broker”，并核实无实际消费线程、连接、统计提交或位点推进迹象。认证失败或连接报错不算正常暂停。缺少可靠隔离证据、出现意外连接或写入时，立即停止后续动作，按授权正常停止本次新实例，报告证据和影响，禁止自动恢复或重试写入。
3. 后端就绪再在 frontend 按项目方式运行 npm run dev -- --host 0.0.0.0 --port 5173 --strictPort。确认 /api 代理目标为本次核实的 127.0.0.1:8080，检查实际 API 基地址覆盖，避免误连其他后端。记录实际 Java 与 Vite 监听 PID，不能只记启动 shell 或 npm 父进程。

## 4. 只读验证和目测交接

- 按 CLAUDE.md §19 核实监听地址、端口和进程存活。分别从后端和前端代理 GET /api/server-config，检查 HTTP 状态、业务 code、JSON 类型和关键聚合结果一致，避免将 SPA 回退 HTML 当成接口成功。只在内存中解析响应，禁止打印或保存完整 JSON、CONFIG_VALUE、请求凭据。不得 POST /api/server-config/save 或构造真实异常数据。
- 正常预期为 code=200，唯一中心端 Server001，configCount 与 items 长度均为 8，可编辑 6、只读 2。字典 5 类，非空 4 类，OTHER 空组应隐藏。核验 003 的 INTEGER 和 008 的实际键 realtime-batch-enabled-database-types、CHECKBOX，004/005 的 RADIO，三组共 8 个选项，controlConfig 为对象。按当前数据报告差异，禁止自动修改。若 40210、40211、40212、其他异常或结构不符，报告脱敏原因，不将 HTTP 200 写成联调通过。
- GET /config/server 验证页面入口。优先核对 http://192.168.174.70:5173/config/server，以实际监听和协议为准，按 §19 给出完整内网 URL。区分入口 HTML 可达、代理成功、浏览器渲染和负责人侧可达。没有真实浏览器证据时明确标为待目测。不得为打开页面修改防火墙或对公网开放服务。
- 提供负责人目测清单：宽窄屏、侧栏折叠、底栏与末行、四组切换、说明和卡片、键盘操作、跨组修改、打开“保存全部”查看明细后取消、撤销。仅做未提交的界面操作，不点最终“确认保存”。不要求人为改库触发错误。真实保存另行授权。

## 5. 停止点

成功后保持前后端运行，等待负责人目测。说明本次后端未运行大屏 Kafka 消费，不代表大屏实时统计已验证。按 CLAUDE.md §22 回传主页面 URL、后端地址、进程归属与 PID、实际监听、受限日志定位、核对 PID 后的正常停止命令（只提供，不执行）、只读核验摘要、阻断及未验证项、报告路径、变更文件和 AGENT_TASK_RESULT。区分本次启动与复用。失败时如实记录已完成步骤、剩余进程和所需授权。

不自动停止正常运行的验收实例，不进行 git add、commit、push，不自行进入第 6 步。24 项专项验收仍为 NOT_RUN，历史 66 项不动。人工视觉确认、正式验收及报告发布分别处理。
