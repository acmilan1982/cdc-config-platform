# LARGE-SCREEN-A03-TEST-ISOLATION-001

2026-12-29 · 独立测试隔离缺陷 · 仅后端离线复现、最小修复及验证

## 1. 目标与证据边界

CDC 节点状态实现任务报告后端 1194 项中 38 个 Spring 上下文错误，涉及 OracleReadOnlySnapshotIntegrationTest、JobFailureServiceTest、OracleDateMappingTest、CdcConfigPlatformApplicationTests、HealthControllerTest。报告指向 kafkaStatsResultWriter 重名。先验证干净基线是否复现，逐类核实根因，不能把该报告当成独立复现结论。保持正式大屏业务语义、A03 显式装配能力及两项功能的验收状态。

按根 CLAUDE.md §§3～10、15～16、21～23，先读 docs/baseline/README.md 指定基线、[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)及开发规则 §11，经功能总索引进入[大屏入口](../README.md)。核对 [A03 验收与历史状态](../ACCEPTANCE.md)、[测试适配边界](LARGE-SCREEN-KAFKA-FLUSH-TEST-ADAPT-001.md)和 [CDC 在途任务](../../zk-node-monitor/prompts/ZK-NODE-MONITOR-IMPLEMENTATION-001.md)。旧任务授权不继承。

## 2. 现场和隔离

1. 在 /agent/cdc-config-platform 按规定加载 agent-env.sh，完成通用、Git、JDK 8 和 Maven 预检。记录分支、启动前 HEAD、实时远端及状态。基线 B 为 `96af665ed6abcf12c2a5b0314dc35c5a45555589`，登记提交 T 取负责人指令中的完整 SHA。确认 develop，T 唯一父提交为 B，差异仅本文件和大屏 README。若获授权，执行 git fetch origin develop，核对 FETCH_HEAD 和实时远端均为 T。本地仅允许已在 T 或从 B 安全快进至 T。确认两条登记路径无重叠后才可 git merge --ff-only 指定 T。漂移、分叉、覆盖风险均停报。
2. 现有 CDC 工作副本预计含 38 个任务文件，含未跟踪项和 zk-node-monitor/README.md。按实际状态分类，逐路径记录任务前后内容摘要并对比，禁止输出内容。对 .claude/settings.local.json 只记录状态，禁止读取或复制。记录索引是否变化。不得为了清场执行 reset、stash、checkout 覆盖、clean、删除或搬移原文件。
3. 在仓库外新建本任务私有临时目录，用 git archive B backend 导出纯净基线，校验目标源码与 B 一致。另从 B 独立导出修复验证副本。不要复制主工作区、复用旧 target 或带入 CDC 新文件。临时目录不建立新分支。报告目录位置和用途，保留脱敏证据，不清理其他现场。

## 3. 先复现，后修复

- 追踪应用根 @SpringBootApplication、普通测试扫描、A03ItSpringConfig 的 @Configuration 及同名 @Bean、正式 kafka/algorithm/KafkaStatsResultWriter 的 @Component。检查所有引用和相关测试配置。A03TransactionRecoveryIT 在 B 的第 120～123 行使用 AnnotationConfigApplicationContext.registerBean 和供应器显式注册，再 refresh。核对其实际装配路径与 a03it.enabled 防护。
- 执行前检查测试启动器、profile、外部配置、环境变量、监听器、自启动消费者及 Oracle 集成测试。不得回显秘密。保证离线且不会访问真实设施后，先在 B 运行最小可复现测试，再按安全条件覆盖五类。优先使用普通 Boot 测试扫描环境并仅解析 Bean 定义的离线探针，在实例化真实业务 Bean 前停止。若需新增探针，只在独立导出副本加入相同测试，明确标为“基线加探针”，不得称为原样全量复现。
- 保留命令、退出码、首个根异常、冲突 Bean 及两个定义来源，区分后续上下文连带报错。仅凭类名相同或人工构造两个重名 Bean 不算复现。若无法证明 B 的正常测试扫描产生该冲突，停止修复并报告缺口。若仅证明部分原因，限定结论范围。

## 4. 修改白名单

仅允许下列工作区改动，先在隔离副本验证，再将经过核对的同一份修复落回主工作区，禁止覆盖既有修改。

- backend/src/test/java/com/bsoft/cdcconfig/largescreen/stats/kafka/A03ItSpringConfig.java。优先仅将普通配置注解和导入改为 Spring Boot 的 @TestConfiguration，保留原代理语义、事务管理、构造校验及所有 Bean。先确认项目版本和默认扫描排除机制适用。
- 同目录可新增 A03ItSpringConfigIsolationTest.java，提供最小离线回归，必须验证行为。若原有测试能充分覆盖则说明依据。
- 交付时仅更新大屏 README 本任务行，记录复现范围、修复、实际验证及遗留项。

禁止修改生产代码、CDC 实现和测试、A03TransactionRecoveryIT、其他失败测试、POM、配置、依赖、全局扫描、数据库脚本、验收基线或历史记录。禁止启用 Bean 覆盖、改名绕开、放宽断言、禁用测试或跳过测试冒充通过。若必须越界，先停报证据与最小建议。

## 5. 验证矩阵与外部权限

|现场|要求|
|---|---|
|B 原始副本|核实原始失败，能安全运行时记录五类及全量基线。明确区分未执行项和加探针结果|
|B 加最小修复|同环境同命令复测。普通 Boot 测试扫描排除 A03 配置及专用 Bean，保留正式 writer 唯一定义。显式注册路径仍能解析 A03 配置、writer 和事务服务定义。用定义级检查或隔离替身，不能仅断言注解存在|
|主工作副本含 CDC 改动|核对修复文件与验证副本一致。复测上述五类和 CDC 六个专项测试类并核对实际计数，区分与独立副本的差异。不能将混合结果当作独立修复证据|

在每个修复后现场的 backend 目录执行 mvn clean test、mvn clean package，按 CLAUDE.md 处理失败。逐轮记录总数、失败、错误、跳过及退出码，重复执行不累计。发现其他错误分开归因并停报，不扩修。禁止用 -DskipTests 或定向通过替代全量结果。本任务不涉及前端构建。

仅允许离线测试及必要的本机隔离测试上下文。禁止开启 a03it.enabled、真实 A03 IT、访问真实配置库、医院源库、目标库、Kafka、ZooKeeper 或运行中的服务，禁止 DDL、DML、重放、资源恢复清理、业务服务启停。原冲突消失后可能进入真实连接逻辑，必须事先核查。若某命令不能确保安全，暂停该命令，写明阻断依据，继续安全独立检查。未执行的全量检查不能记通过，单独报告后续所需权限。

## 6. 交付即停

- 对照 T 检查限定路径的差异和 git diff --check，单独检查新增文件、编码、敏感信息。提供最小修复完整脱敏 diff 和新增回归源码，附引用位置、离线反例与修复后对照、CDC 文件摘要对比结论、实际外部操作情况。不得夹带其他工作区差异。
- 仅保留工作副本，禁止暂存、Commit、Push、强推。无修复提交，干净提交验证待另获授权后执行。禁止发布 CDC 成果、修改其任务状态或宣布验收。最高 IMPLEMENTED_PENDING_REVIEW。
- 按 CLAUDE.md §22 和流程 §13.4 给出报告及完整 AGENT_TASK_RESULT_BEGIN 至 AGENT_TASK_RESULT_END 结果块。分别记录起始 HEAD、B、T、结束 HEAD、远端、ahead/behind 和实际修改清单。result_commit_id、push_status、frontend_build_status 为 NOT_APPLICABLE，数据库与 ZK 写入为 NOT_REQUESTED。全量要求未满足则 FAILED，区分修复效果和剩余阻断。回传后等待 GPT 复审和负责人决定。
