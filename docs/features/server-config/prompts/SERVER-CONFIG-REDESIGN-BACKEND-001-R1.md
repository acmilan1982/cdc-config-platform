# SERVER-CONFIG-REDESIGN-BACKEND-001-R1 · 第 3 步后端复审修正

## 1. 目标与基准

首版 [18e65db3](https://github.com/acmilan1982/cdc-config-platform/commit/18e65db3336e0f89dd6e630992daaa02f1f50c9f) 远端复审结论为 CHANGES_REQUIRED。仅修正 P01、P02 并补回归测试。沿用[首版提示词](./SERVER-CONFIG-REDESIGN-BACKEND-001.md)的业务边界及[首版报告](../reports/SERVER-CONFIG-REDESIGN-BACKEND-001/REPORT.md)的隔离方式。参照[需求 §21](../REQUIREMENTS.md#sc-redesign)、[接口 §12](../API.md#sc4-api)、[验收 §7](../ACCEPTANCE.md#sc-redesign-ac)和[功能入口](../README.md)。

遵守根目录 CLAUDE.md 和项目流程。在 /agent/cdc-config-platform 核对 develop、工作区、索引、HEAD、远端及环境。实际基准为下发指令中的登记提交，其唯一父提交应为 `18e65db3336e0f89dd6e630992daaa02f1f50c9f`，仅变更本提示词和功能 README。仅在下发指令明确授权时允许 fetch 和快进至登记提交。不得读取、覆盖或暂存既有 .claude/settings.local.json 修改。若分叉、版本不符、工作区冲突或环境不满足，停止并报告。

## 2. 修改范围

- 在 backend/src/main/java/com/bsoft/cdcconfig/serverconfig/ 内仅修改 validator/ServerConfigControlConfigValidator.java、converter/ServerConfigConverter.java、validator/ServerConfigValueValidator.java。必要时可新增一个本功能包内共享的空白判断工具类。
- 在 backend/src/test/java/com/bsoft/cdcconfig/serverconfig/ 内按需修改 ServerConfigControlConfigValidatorTest、ServerConfigServiceImplTest、ServerConfigControllerSerializationTest、ServerConfigValueValidatorTest。
- 仅更新功能 README 的第 3 步进度和 R1 任务行，新增 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-BACKEND-001-R1/REPORT.md。保留首版报告、提示词与复审记录。
- 不改公共模块、前端、依赖、构建配置、SQL、数据库结构、接口契约或正式验收状态。禁止访问真实数据库、备份表、Kafka、ZooKeeper，禁止启停服务和运行迁移、恢复脚本。

## 3. 两项修正

### P01 控件定义与错误标题的空白判断

JDK 8 的 String.trim() 无法识别全角空格 U+3000 和不换行空格 U+00A0。统一判断 null、空串、纯空白串。按码点组合 Character.isWhitespace 与 Character.isSpaceChar，兼顾原 trim 对 U+0020 及以下字符的处理。可用 String.codePoints().allMatch，禁止依赖 Java 11 的 String.isBlank。

- RADIO、CHECKBOX 的纯空白定义按缺少控件定义处理。选项 value 或 label 全为空白时按对应字段报错。普通控件仍只有数据库 NULL 免解析，非 NULL 空白文本不得当作无配置放行。
- 40212 的 displayName 依次取非空白 CONFIG_NAME、CONFIG_DESC、CONFIG_KEY，最后用“未定义配置项”。仅判断是否为空白，保留实际选中的非空白原文。
- 不清洗原始 JSON、不修剪枚举值、不改权限或保存规则。保持全量聚合、按 ID 排序、单项多因及安全响应。
- 回归覆盖普通空格、制表符、U+3000、U+00A0、混合空白、带空白的有效文案和逐级标题回退。至少一例通过真实控制器序列化验证：合法 value 配纯全角空格 label 时，HTTP 200、code=40212，data 仅有 errors，原因指向 label，标题正确回退，无部分配置或原值泄漏。另验纯空白 value 的明确原因，不能仅依赖枚举越界报错。

### P02 消除 008 对默认语言环境的依赖

在 normalizeDbTypes 中使用 java.util.Locale.ROOT 转小写。保留原来的去首尾空格、去重、拒绝空 token 和未知类型、至少一项、按 doris,oracle,mysql 固定顺序输出。旧键继续拒绝。生产代码不得修改 JVM 默认 Locale。

测试在土耳其语 tr-TR 下确认 DORIS 正确归一为 doris，混合大小写、空格、乱序和重复输入仍按固定顺序输出。覆盖非法 token。若临时修改测试 JVM 的默认 Locale，必须隔离并在 finally 中恢复原默认值及受影响的分类默认值，避免并行污染或断言失败后残留。

## 4. 验证与报告

使用预装 JDK 8、Maven，先检查外部资源隔离。建议先用新增用例复现，再修正并验证。沿用负责人认可的五类排除范围，在 backend 下依次执行，逐条检查退出码。

```bash
mvn -Dtest='ServerConfigValueValidatorTest,ServerConfigControlConfigValidatorTest,ServerConfigServiceImplTest,ServerConfigServiceTransactionTest,ServerConfigRequestParserTest,ServerConfigControllerTest,ServerConfigControllerSerializationTest' test
mvn clean test -Dtest='*,!OracleReadOnlySnapshotIntegrationTest,!CdcConfigPlatformApplicationTests,!HealthControllerTest,!OracleDateMappingTest,!JobFailureServiceTest'
mvn clean package -Dtest='*,!OracleReadOnlySnapshotIntegrationTest,!CdcConfigPlatformApplicationTests,!HealthControllerTest,!OracleDateMappingTest,!JobFailureServiceTest'
```

不得扩大排除范围、启用外部资源门控或跳过打包测试。如发现新的真实资源依赖，停止报告。最终验证失败按 CLAUDE.md §16 处理。不得把隔离结果写成所有测试都已运行。

报告记录工作基准、实际文件、两项修正与回归断言、命令及退出码、测试统计、排除类和跳过原因、打包结果、未验证范围。无需为取得修正前证据回退代码。核对已有及新增文件的格式、敏感信息和改动范围。SC-RDAC-01～24 保持 NOT_RUN，历史 66 项结论不动。旧前端仍有版本差异，禁止部署。

## 5. 停止点

仅完成本地 R1 工作副本，未获 git add、commit、push 授权。按 CLAUDE.md §22 返回结果简述、报告路径、完整文件清单、验证结果、遗留风险和 AGENT_TASK_RESULT。停在待复审状态，不进入第 4 步。
