# SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1 · 第 5 步正常启动开发环境

2026-12-25 负责人批准本次启动范围调整。本任务完整替代[未执行的初版](./SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001.md)，只执行 R1。目标是让负责人直接打开中心端配置页面进行人工测试。程序保持正常业务运行，Agent 只做启动与查询核验。

## 1. 范围与权限

收到负责人下发的 R1 启动指令后，在 /agent/cdc-config-platform 按 CLAUDE.md、[功能入口](../README.md)、[接口 §12](../API.md#sc4-api)和[界面 §21](../UI.md#sc4-ui)执行。仅限本项目内网开发环境。

- 允许正常停止并重启确认属于本项目的开发前后端。沿用现场 dev 配置、工作目录及外置配置来源，允许应用正常访问开发 Oracle、Kafka 和只读 ZooKeeper。**不要传入初版清空 Kafka 地址的参数**，不要变更任务开关。允许现有 LARGE_SCREEN_KAFKA_STATS 单实例按[大屏设计](../../large-screen/DESIGN.md#timed-flush-design)正常消费、提交五张统计表增量和 CDC_STATS_KAFKA_OFFSET 位点。
- 负责人可自行通过正常页面打开确认框、确认保存并刷新核对，保存会实际更新开发库。Agent 不代为修改配置或发起保存请求，不注入异常数据。不手工写库、调整位点、管理 Topic、写入 ZooKeeper 或运行迁移与恢复脚本。禁止生产操作。
- 不改代码、依赖、配置文件、网络策略或系统服务。仅允许在本地更新功能 README 第 5 步状态及 R1 任务行，新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1/REPORT.md。不得记录凭据、完整配置、原始接口响应或实际配置值。

## 2. 同步、构建、启动

1. 核对分支、工作区、索引、远端与进程。按下发授权执行 git fetch origin develop，核实登记提交的唯一父提交为 `eece0548977e02ccb25aa4ffea4415c380c100d6`，差异仅本提示词和功能 README。仅在 develop 可安全快进时执行 git merge --ff-only FETCH_HEAD，已同步则跳过。保留原有 .claude/settings.local.json 修改，不读取、不暂存、不覆盖。分叉、版本不符或覆盖风险时停止报告。
2. 核实本平台 Java 和 Vite 的工作目录、启动来源、PID、端口及现有消费实例。确保可以按现场方式重新启动，再正常停止需替换的本项目旧进程，等待退出和端口释放。同步或清理构建目录可能影响运行实例时先妥善停旧。已确认版本正确、运行正常且符合 R1 的实例可复用。不得仅按端口杀进程，不得强杀、停止其他 CDC 程序或并行启动两个统计消费者。身份不明、正常停止失败或其他实例冲突时报告，不盲目重试。
3. 本次为已复审版本的运行交付，不重复全量回归。按[后端说明](../../../../backend/README.md)和[前端说明](../../../../frontend/README.md)使用预装环境。后端在 backend 用 JDK 8、Maven 执行 `mvn clean package -DskipTests`，前端在 frontend 执行 `npm run build`。复用实例需核实同版构建证据，不清理在用产物。记录实际构建结果，不把未重跑的测试写为本次通过。构建失败不使用旧包冒充新版本。
4. 依项目现有启动方式后台运行。后端使用本次包 `java -jar target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`（路径按现场工作目录调整，保留原开发配置来源）。待后端就绪再运行前端 `npm run dev -- --host 0.0.0.0 --port 5173 --strictPort`。按[现有代理配置](../../../../frontend/vite.config.ts)核实 /api 指向本机 8080。不得为运行本任务新增永久服务。
5. 查看本次启动日志，简述大屏消费线程是否启动、按现有配置停用或存在异常。无需等待新增消息或追平积压，不要求非零提交。不得将线程启动等同于已验证写入。遇无关的大屏异常单列报告，不自行修复或阻碍可用页面的交接。若出现重复消费实例或错连环境，及时正常停止本次误启动的进程并报告。

## 3. 核验与交接

- 核实 Java、Vite 的实际监听 PID、端口和存活状态。分别直连后端和经前端代理 GET /api/server-config，核对 HTTP 200、JSON 业务 code=200、configCount 与 items 长度及分类字典。开发库迁移时为 5 类、8 项、6 可编辑、2 只读，核对 003 为 INTEGER、008 为新键 realtime-batch-enabled-database-types 且为 CHECKBOX。仅输出脱敏摘要。若不符说明差异，40212 等失败不得记为通过。
- 按 CLAUDE.md §19 核实前端入口，优先检查 http://192.168.174.70:5173/config/server 。提供实际可用的完整内网地址。区分页面入口、代理、浏览器实际渲染及负责人侧可达性。未在浏览器确认的部分留给负责人，不以 HTML 返回成功代替视觉验收。
- 正常启动后保持服务运行。回传页面 URL、后端地址、PID、日志位置、核实进程身份后的正常停止命令、简短核验结果和风险，附报告路径及 CLAUDE.md §22 结果块。区分 Agent 未手工写库、应用正常写入已授权及是否观察到提交，未知如实标明。提示负责人检查宽窄屏、侧栏折叠、吸底栏、卡片选择、跨分类编辑、撤销与保存重载。
- 停在等待负责人目测与反馈。不得 git add、commit、push，不进入第 6 步。SC-RDAC-01～24 保持 NOT_RUN，历史 66 项不变。
