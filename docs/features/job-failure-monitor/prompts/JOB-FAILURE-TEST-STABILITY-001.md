# JOB-FAILURE-TEST-STABILITY-001

2026-12-29 · 历史测试稳定性修复 · 仅工作副本实现、自测与回传

## 1. 任务与依据

修复后端全量验证中 OracleDateMappingTest 的 1 个失败和 JobFailureServiceTest 的 4 个失败、2 个错误。原 38 个 Spring Bean 冲突已由工作副本中的独立 A03 测试修复消除。保留该修复。不得重开大屏业务调整或改变故障监控、CDC 节点状态的功能与验收口径。

按根 CLAUDE.md §§3～10、12、14～16、21～23，从 docs/baseline/README.md 读规定基线及[开发流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)，再经功能索引读[功能入口](../README.md)、[需求](../REQUIREMENTS.md)、[设计](../DESIGN.md)、[接口](../API.md)及对应验收条款。核对两个测试原文、JobFailureServiceImpl、FaultProcessAssembler、重启计数、过程排除、Mapper、运行状态读取及错误码。优先复用项目现有测试构造方式。历史执行报告仅作线索，若发现生产语义与基线冲突，报告证据，停止相关修复。

## 2. 同步、现场保护与隔离

- /agent/cdc-config-platform，develop。按规范加载 agent-env.sh，完成环境预检，记录启动前 HEAD、索引及状态。基准 B 为 `81f60e46c887e311638d8ac28d08ac9747aa8f81`，登记提交 T 为负责人转发的完整 SHA。按启动指令授权 git fetch origin develop，核验实时远端和 FETCH_HEAD 均为 T，T 唯一父提交 B，差异限本提示词及本功能 README。本地在 B 时确认无重叠后仅 git merge --ff-only 至指定 T，已在 T 则跳过。版本漂移、分叉、覆盖风险停报。
- 按实际清单分别记录 CDC 在途 38 个文件及 A03 两个测试文件和大屏 README 的哈希，含未跟踪文件。前后逐项比对，保持内容、归属、暂存状态不变。个人 .claude/settings.local.json 仅记状态，不读、不复制。不可通过 reset、checkout 覆盖、stash、clean 或删除文件清场。
- 沿用上轮独立修复副本前先验证其 backend 相对 B 仅含已复审的 A03ItSpringConfig.java 和 A03ItSpringConfigIsolationTest.java 两项测试差异，且与主工作区同源。也可在仓库外新建私有目录 git archive B backend，仅叠加上述两份 A03 测试文件。不要复制整个工作区或复用旧构建产物。保留既有证据。
- 先核对上轮 Surefire 或日志中七项方法、异常及行号，在独立修复副本定向运行原两个测试类取对照。现场数据变化时记录实际差异，不为强行复现修改共享数据。纯 B 缺少 A03 修复，会先触发 Bean 冲突，不用纯 B 冒充本轮对照。

## 3. 修改白名单

相对 backend/src/test/java/com/bsoft/cdcconfig/monitor/jobfailure/ 仅允许修改 compat/OracleDateMappingTest.java、service/JobFailureServiceTest.java。夹具使用这两个类内部的私有辅助方法。交付时仅更新本功能 README §16 本任务行。禁止修改正式代码、其他测试、全局 Spring 配置、依赖、SQL 脚本、基线和旧报告。禁止修订 A03 或 CDC 文件。若需超范围改动，说明最小需求并停报。

## 4. 七项逐一修复

保留原有测试方法及业务断言。将变化中的输入换为受控数据，不按开发库当前值改期望。禁止跳过、条件早退、放宽断言、吞异常、仅判非空、mock 被测方法或直接构造最终返回 VO。

1. oracleDateToLocalDateTime_viaJdbcTemplate_shouldMapCorrectly。保留真实 Oracle 驱动、JdbcTemplate 和 ResultSet.getObject(列名, LocalDateTime.class)。用 DUAL 及显式格式的 TO_DATE 生成固定 Oracle DATE，保留 FAILURE_TIME 与 CREATED_AT 别名及原两个精确时刻，断言到秒、纳秒为零和先后关系。去掉本方法两处无序 ROWNUM 取数。另一项现有 NULL 用例照常运行，不顺手扩修。
2. summaryShouldReturnAllFgActiveLogicalJobs。构造至少两个不同的启用逻辑任务和相应配置，核对实际标识集合及原目标任务，按服务边界验证过滤，不能只把数量门槛降为 1。
3. existingClosedJobShouldReturnNormalStatus。构造有真实故障且按现行规则稳定关闭的链，包含有效的 STABLE_CHECK_PASSED，控制运行状态输入。先证明命中已关闭过程，避免无故障默认正常造成假阳性。
4. latestFaultShouldHaveCorrectRestartCount。提供能确定最新过程及恰好一次有效重启的事件和处理记录，走真实组装和 countRestarts，断言目标过程及重启次数为 1。
5. failureDetailByEvent_shouldReturnContent。构造有效、未排除的故障根及属于该过程的事件，返回确定的非空长文本。校验类型、记录 ID、内容与长度。
6. failureDetail_eventNotInFaultProcess_shouldThrow。getClobDetail 的第一参数为有效 faultRootId，第三参数为过程外 recordId。使用存在但归属另一过程的事件，必须断言 40006。根不存在或被排除的 40401 由原独立测试继续覆盖，不互换。
7. errorDetailByLogId_shouldReturnContent。构造含 RESTART_SCHEDULED、非空日志 ID 和错误详情的有效时间线。显式检查目标阶段及 ID 后再调用，验证过程归属、类型、ID、文本与长度。

服务六项优先在方法内构造真实 JobFailureServiceImpl，仅按需替换底层 Mapper 和 JobRuntimeStatusReader，使用固定实体、时间、关联 ID 和独立输入。实际执行组装、状态、成员校验与详情选择。核对相邻用例依赖，保留其原 Spring 上下文和真实查询覆盖，不对整类注入共享 mock。说明本次由实库转为受控输入的覆盖边界，不宣称替身验证了真实 SQL。不得修改共享库故障记录来迎合断言。

## 5. 构建、外部权限与结果判定

- 沿用负责人本轮开发环境补测授权，允许测试所需的开发库读写、Kafka 正常消费与随之产生的统计及位点提交，开发 ZK 只读。不得操作生产、医院源库或目标库，不开启真实 A03 IT，不人工重放或重置位点，不修改外部配置或单独启停业务服务。原有测试进程自行启动的上下文照常结束。Kafka 未配置时保留现状，不为测试添加地址。串行执行，先确认没有并行消费冲突，记录实际读写、消费及位点变化或未验证范围，证据脱敏。
- 独立副本修复后先执行 mvn -Dtest=OracleDateMappingTest,JobFailureServiceTest test，确认原 2+28 项均执行，列出七项前后结果。复跑定向测试确认无顺序依赖。核对后将相同的两份测试变更落到主工作区，校验两处文件一致。
- 在独立修复副本及含 CDC 的主工作副本各自 backend 下，按 CLAUDE.md 依次执行 mvn clean test 和 mvn clean package。另核实 A03 两项隔离回归及主工作副本 CDC 六类 94 项。上次总数分别为 1179 和 1196，仅供核对，计数变化须解释。记录每条命令的退出码、总数、失败、错误、跳过、JAR 生成情况，不重复累计。禁止跳过用例或测试阶段。若其他既有失败阻断，按仓库规定停报，不扩大修改范围。
- 本轮最高 IMPLEMENTED_PENDING_REVIEW。要求七项得到稳定验证、相邻断言保持、两现场完整测试和打包成功、保护清单无变化。缺一不得报 SUCCESS。既有 CDC 验收 130 项维持 NOT_RUN，其他功能验收状态不动。

## 6. 交付并停止

以 T 为基准限定三条路径检查 git diff --check 和文件范围。回传完整脱敏测试差异、README 行差异、七项前后对照、测试与构建证据、范围保护、外部访问摘要、残余风险。保留工作区及仓库外证据。不得暂存、Commit、Push、强推。无代码提交，干净提交验证留待另行授权。禁止宣布正式验收通过或自行继续实施。

按 CLAUDE.md §22 和流程 §13.4 报告起始 HEAD、B、T、结束 HEAD、远端、ahead/behind，附完整 AGENT_TASK_RESULT_BEGIN 至 AGENT_TASK_RESULT_END。task_code=JOB-FAILURE-TEST-STABILITY-001，result_commit_id、push_status、frontend_build_status 为 NOT_APPLICABLE。数据库按实际执行披露授权与写入情况，ZK 禁止写入。报告后等待复审。
