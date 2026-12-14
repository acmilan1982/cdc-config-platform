# LARGE-SCREEN-KAFKA-SASL-001 · 公共 Kafka 配置及大屏认证适配

## 任务范围

负责人于 2026-12-14 批准需求、验收标准及技术设计。收到负责人实施指令后执行本任务。目标是完成后端改造、隔离测试及构建，提交复审。本文不授予 Git 暂存、提交或推送权限。不得连接真实 Kafka、Oracle 或 ZooKeeper，不启动平台服务，不写实际外置文件，不进入 002 或 003。

## 进入任务

1. 在 `/agent/cdc-config-platform` 主工作区读取 `CLAUDE.md`，按仓库规范加载 `agent-env.sh`，核对 Java、Maven、develop、HEAD、索引和工作区。仅记录必要的非敏感信息。保留 `.claude/settings.local.json` 和其他既有改动。
2. 核对 `origin/develop` 与本地差异。若主工作区仅落后已批准的文档提交、索引为空且本地文件不会被覆盖，使用 `git fetch origin develop` 后的 `git merge --ff-only origin/develop` 同步。若有分叉、覆盖风险或与本任务冲突的改动，保留现场并报告。禁止 reset、clean、stash、强推或改写历史。
3. 按顺序阅读 `docs/baseline/README.md`、`docs/features/README.md`、[功能登记](../README.md)、[R29～R36](../REQUIREMENTS.md#kafka-sasl-认证适配)、[A29～A44](../ACCEPTANCE.md#kafka-sasl-认证适配)、[批准设计](../DESIGN.md#kafka-sasl-认证适配)及既有进度规则。环境基线暂缓修订，旧地址环境变量和 5201 双实例命令仅供追溯。
4. 搜索后端所有 Kafka 客户端创建点、地址绑定、启动日志、异常处理和测试构造器，列明真实影响范围。不得扩展到无关模块。保持当前项目 JDK 及依赖兼容性。

## 实施要求

- 在现有 application.yml 合并 `cdc.kafka` 五项，仓库地址、用户名、密码留空，协议和机制按设计设置。仅保留四项大屏专用参数及原覆盖能力。移除旧地址入口，不引入第二个 enabled 开关。只用合成凭据测试文件绑定。
- 按项目包结构新增公共 `KafkaConnectionProperties` 和 `KafkaClientPropertiesBuilder`。公共类不依赖大屏业务。逐字段校验，保留有效凭据原文，正确转义，构造客户端独立的 JAAS。禁用无鉴权回退，避免全局配置和敏感字符串输出。
- 调整 `KafkaStatsProperties`、`KafkaStatsConsumerStartup`、`KafkaStatsConsumerEngine` 及直接受影响测试。优先复用既有工厂和依赖。地址为空、任务停用、配置非法时不创建消费者，不阻止平台启动。Topic 只在启动时解析，不在重试中切换。
- 现有 runLoop 对 RuntimeException 统一重试。按设计区分配置错误、认证失败、Topic 授权失败、可重试网络故障、库内提交异常及停机中断。覆盖构造和运行期间的包装异常。终止类错误释放资源、退出循环，修正后重启。检查启动与循环中直接打印异常的路径，凭据不得出现在日志、配置对象输出和报告中。
- 区分线程启动、认证及分区访问成功、位点就绪三类事件。认证失败不能初始化或推进进度。手动分区、事务 CAS、边界、消息分类、重试恢复、五表及 API 行为不变。不重置位点，不执行 40、41、43 或其他数据库脚本。
- 正式使用唯一 8080 后端。001 不启动 8080、5173、5201 或真实消费者。不得修改前端、数据库结构、其他功能基线、ENVIRONMENT.md 或真实凭据。

## 隔离验证

测试前确认不调用外部系统，使用测试属性源、可控消费者工厂、模拟提交器及可控退避。不得向真实 Broker 发送错误凭据。新增或扩展测试至少覆盖：

| 用例 | 001 验证范围 |
| --- | --- |
| A29、A31～A33、A39 | 实际配置绑定、外置配置覆盖、仅旧地址键及仅旧环境变量、空地址、缺失或空白认证项、不支持的协议机制、任务禁用。断言不应连接时工厂调用为零。 |
| A30、A34～A38 | 捕获工厂参数核对协议、机制及 JAAS，测试密码含引号、反斜杠及组合字符，解析后与测试原值一致。模拟认证、授权与嵌套异常，核对退出、关闭、无重试、无进度写入、敏感标记不出现在日志和异常。A30 真机结果留给 002。 |
| A40～A42 | 模拟启动超时、运行中断网、恢复、重认证失败、有效位点续跑和各边界。回归五表增量、CAS、事务提交失败或结果未知，验证不重复计数。真实位点与统计对账留给 003。 |
| A43、A44 | A43 留给 003。按影响面回归大屏消费与查询、日志查询的隔离用例，不以模拟代替页面实测。 |

在 backend 目录运行大屏 Kafka 全部相关隔离单测、公共配置和构造类新增测试、受影响查询回归测试，并执行 `mvn -DskipTests clean package`。按实际类名使用 Maven 定向选择，检查 Surefire 明细及用例数量，不允许空跑。若测试依赖真实环境，单列未执行项与原因，不为通过测试改动无关模块。检查 `git diff --check` 及所有新增文件，核对无真实凭据、构建产物或运行日志纳入交付。

## 交付与停止点

在 `docs/features/large-screen/reports/LARGE-SCREEN-KAFKA-SASL-001/REPORT.md` 记录版本、影响范围、配置迁移、异常分类、测试命令及数量、构建结果、A29～A44 逐项证据类型及未验证项。仅回写功能 README 中 001 的实际进度。不得宣称真实认证、真实消费、非零目测或整体正式验收通过。保留历史 A03 提交结果未知子项 BLOCKED。

回传实际改动清单、测试与构建结论、风险及 `CLAUDE.md` 要求的 `AGENT_TASK_RESULT_BEGIN` 至 `AGENT_TASK_RESULT_END` 结果块。无提交时 result_commit_id 和 push_status 为 NOT_APPLICABLE，数据库及 ZooKeeper 写入为 NOT_REQUESTED。完成后停在本地复审点，等待负责人单独授权发布。
