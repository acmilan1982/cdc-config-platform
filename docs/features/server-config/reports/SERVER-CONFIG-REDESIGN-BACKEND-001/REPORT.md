# SERVER-CONFIG-REDESIGN-BACKEND-001 执行报告

## 1. 任务基准

| 项目 | 值 |
|---|---|
| 任务编号 | `SERVER-CONFIG-REDESIGN-BACKEND-001` |
| 分支 | `develop` |
| 任务开始前 Commit | `bc817e057a82c7cae8cfd0a2787298d546b53371` |
| 任务完成时 Commit | `bc817e057a82c7cae8cfd0a2787298d546b53371`（未执行任何 Git 写操作） |
| 任务开始前工作区 | 仅 ` M .claude/settings.local.json`（预存修改，始终保持原样，未读取、未覆盖、未暂存） |
| 任务类型 | 后端开发（本地实现 + 隔离自动化测试 + 本地报告） |
| 环境预检 | SUCCESS |
| JDK | `1.8.0_202`（`JAVA_HOME=/usr/java/latest`） |
| Maven | `3.8.8`（`/usr/local/maven/bin/mvn`） |
| Spring Boot | `2.7.18` |
| 数据库/消息/ZooKeeper 写操作 | 未执行；未连接真实 Oracle（含备份表）、Kafka、ZooKeeper |

本轮仅修改本地工作副本，未执行 `git add`、`git commit`、`git push`，未进入第 4 步。

## 2. 文件与行为变化

### 2.1 生产代码（9 个修改文件）

| 文件 | 行为变化 |
|---|---|
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/controller/ServerConfigController.java` | `GET /api/server-config` 捕获 `ServerConfigControlConfigInvalidException`，返回 HTTP 200 + `code=40212`、`message=中心端配置加载失败`，`data` 仅含 `errors` 数组（无 `items/serverId/configCount/categories`）。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/converter/ServerConfigConverter.java` | 新增 `categoryId/configName/sortNo/controlType/controlConfig` 映射；不输出 `IS_EDITABLE` 与原始 JSON；`resolveDisplayName` 按 `CONFIG_NAME → CONFIG_DESC → CONFIG_KEY → 未定义配置项` 回退；`editable` 由只读标志、可编辑键白名单、控件兼容性三项共同决定。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/entity/CdcServerConfig.java` | 新增 `CATEGORY_ID`、`CONFIG_NAME`、`SORT_NO`、`CONTROL_TYPE`、`CONTROL_CONFIG` 字段映射（对应迁移新增五列）。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/enums/ServerConfigEditableKey.java` | 008 使用新键 `realtime-batch-enabled-database-types`；新增 `isControlCompatible` 控件兼容判定。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/exception/ServerConfigErrorCode.java` | 新增 `CONTROL_CONFIG_INVALID = 40212` 与消息常量 `中心端配置加载失败`。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/service/impl/ServerConfigServiceImpl.java` | 查询：保留唯一中心端 40210/40211；按 `SERVER_ID` 一次查询配置并读取分类字典；逐条校验控件定义（含只读项），错误按记录 ID 字符串升序聚合后抛出 40212；定义合法时非法当前值原样返回。保存：重查归属/可编辑/白名单/控件兼容（40421/40422），值校验与规范化后仅更新 `CONFIG_VALUE`，逐行影响数 `!= 1` 抛 50030；保留 `@Transactional(rollbackFor = Exception.class)`。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/validator/ServerConfigValueValidator.java` | 003 `snapshotBatchSize` 允许范围调整为 100～500 十进制整数；008 新键规范化小写去重并固定顺序 `doris,oracle,mysql`；两个 RADIO 与两个 SWITCH 校验保持。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/vo/ServerConfigItemVO.java` | 新增 `categoryId/configName/sortNo/controlType/controlConfig` 输出字段（`controlConfig` 对普通控件为空且因 `NON_NULL` 不序列化）。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/vo/ServerConfigPageVO.java` | 新增 `categories` 列表输出字段。 |

### 2.2 生产代码（8 个新增文件）

| 文件 | 用途 |
|---|---|
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/entity/CdcServerConfigCategory.java` | 分类表实体。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/enums/ServerConfigControlType.java` | 控件类型枚举（TEXT/INTEGER/SWITCH/RADIO/CHECKBOX 等）。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/exception/ServerConfigControlConfigInvalidException.java` | 40212 专用异常，携带按记录排序的错误列表。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/mapper/CdcServerConfigCategoryMapper.java` | 分类表 Mapper。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/validator/ServerConfigControlConfigValidator.java` | 严格 JSON 解析（`STRICT_DUPLICATE_DETECTION` + 尾随内容检测）与 RADIO/CHECKBOX 选项契约校验；按输入顺序保留允许字段并过滤额外属性。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/vo/ServerConfigCategoryVO.java` | 分类输出 VO。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/vo/ServerConfigLoadErrorDataVO.java` | 40212 响应 `data`（仅 `errors`）。 |
| `backend/src/main/java/com/bsoft/cdcconfig/serverconfig/vo/ServerConfigLoadErrorVO.java` | 单条加载错误（`idServerConfig/displayName/reasons`）。 |

### 2.3 测试代码（4 个修改 + 3 个新增）

| 文件 | 说明 |
|---|---|
| `backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceImplTest.java`（修改，28 用例） | 适配新字段/新键/新上限；`configOnServer` helper 改名消除重载冲突；补充可编辑三重判定、403 键、40422/40421 等。 |
| `backend/src/test/java/com/bsoft/cdcconfig/serverconfig/validator/ServerConfigControlConfigValidatorTest.java`（新增，10 用例） | 覆盖 strict JSON、重复键、尾随内容、根类型、options 缺失/非数组/空数组、元素字段类型、重复/越界值、允许字段按输入顺序保留且过滤额外属性。 |
| `backend/src/test/java/com/bsoft/cdcconfig/serverconfig/validator/ServerConfigValueValidatorTest.java`（修改，16 用例） | 003 100～500 边界与拒绝（99/501/10000/100.5/1e2/+100/负数/空值）；008 新键规范、旧键 40422。 |
| `backend/src/test/java/com/bsoft/cdcconfig/serverconfig/dto/ServerConfigRequestParserTest.java`（修改，15 用例） | 新增展示字段夹带整批 40227 覆盖；200 条上限成功。 |
| `backend/src/test/java/com/bsoft/cdcconfig/serverconfig/controller/ServerConfigControllerTest.java`（修改，23 用例） | 新 GET 响应结构、卡片 `controlConfig`、空数组、40212 结构化响应（HTTP 200、无部分成功字段）、POST 展示字段 40227。 |
| `backend/src/test/java/com/bsoft/cdcconfig/serverconfig/controller/ServerConfigControllerSerializationTest.java`（新增，7 用例） | standalone MockMvc 真实序列化：分类原序、null 省略、`controlConfig` 选择性输出、选项保序过滤、403 未知键只读、非法当前值原样返回不触发 40212、24 条记录覆盖全部错误类型与聚合排序、无敏感内容泄漏、修复后再查恢复、保存成功后 GET 40212 不改变保存结论、空数据与普通异常路径。 |
| `backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceTransactionTest.java`（新增，5 用例） | Spring 事务代理 + 模拟事务管理器，证明整批提交/回滚及 `CONFIG_VALUE` 单列更新。 |

### 2.4 文档

| 文件 | 说明 |
|---|---|
| `docs/features/server-config/README.md`（修改） | 仅更新第 3 步进度：任务行、实施计划表第 3 步状态、阶段说明。 |
| `docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-BACKEND-001/REPORT.md`（新增） | 本执行报告。 |

## 3. 命令与退出码

| 序号 | 命令（工作目录 `/agent/cdc-config-platform/backend`，已加载 `agent-env.sh`） | 结果 |
|---|---|---|
| 1 | `mvn -Dtest='ServerConfigValueValidatorTest,ServerConfigControlConfigValidatorTest,ServerConfigServiceImplTest,ServerConfigServiceTransactionTest,ServerConfigRequestParserTest,ServerConfigControllerTest,ServerConfigControllerSerializationTest' test` | EXIT 0；`Tests run: 104, Failures: 0, Errors: 0, Skipped: 0`；`BUILD SUCCESS` |
| 2 | `mvn clean test -Dtest='*,!OracleReadOnlySnapshotIntegrationTest,!CdcConfigPlatformApplicationTests,!HealthControllerTest,!OracleDateMappingTest,!JobFailureServiceTest'` | EXIT 0；`Tests run: 1141, Failures: 0, Errors: 0, Skipped: 9`；`BUILD SUCCESS`（日志 `/tmp/server-config-full-test.log`） |
| 3 | `mvn clean package -Dtest='*,!OracleReadOnlySnapshotIntegrationTest,!CdcConfigPlatformApplicationTests,!HealthControllerTest,!OracleDateMappingTest,!JobFailureServiceTest'` | EXIT 0；`Tests run: 1141, Failures: 0, Errors: 0, Skipped: 9`；`BUILD SUCCESS`；产物 `target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`（62,153,042 字节，日志 `/tmp/server-config-full-package.log`） |

### 3.1 被排除的 5 个测试类（会加载 dev 配置并连接真实外部资源）

| 测试类（全限定名） | 排除原因 |
|---|---|
| `com.bsoft.cdcconfig.largescreen.stats.service.impl.OracleReadOnlySnapshotIntegrationTest` | `@SpringBootTest`，连接真实 Oracle 开发库。 |
| `com.bsoft.cdcconfig.CdcConfigPlatformApplicationTests` | `@SpringBootTest` 全上下文，激活 `application-dev.yml`（真实 Oracle + ZooKeeper 配置）。 |
| `com.bsoft.cdcconfig.health.HealthControllerTest` | `@SpringBootTest` 全上下文。 |
| `com.bsoft.cdcconfig.monitor.jobfailure.compat.OracleDateMappingTest` | `@SpringBootTest` 全上下文。 |
| `com.bsoft.cdcconfig.monitor.jobfailure.service.JobFailureServiceTest` | `@SpringBootTest` 全上下文。 |

这些类未运行，属于本轮安全隔离措施下的“未验证范围”；被排除类的 surefire 日志中无任何记录。

### 3.2 Skipped 说明

9 个 skipped 均为既有门控测试，与本轮改动无关：`A03KafkaAdminIT`（1）和 `A03TransactionRecoveryIT`（8），由 `@EnabledIfSystemProperty(named="a03it.enabled", matches="true")` 门控，默认不启用。`ZooKeeperMonitorServiceTest` 使用进程内 `TestingServer`，不连接真实 ZooKeeper。

## 4. 用例统计（定向 7 类 / 104 用例）

| 测试类 | 用例数 | 失败 | 错误 | 跳过 |
|---|---|---|---|---|
| `ServerConfigServiceImplTest` | 28 | 0 | 0 | 0 |
| `ServerConfigControllerTest` | 23 | 0 | 0 | 0 |
| `ServerConfigControllerSerializationTest` | 7 | 0 | 0 | 0 |
| `ServerConfigServiceTransactionTest` | 5 | 0 | 0 | 0 |
| `ServerConfigValueValidatorTest` | 16 | 0 | 0 | 0 |
| `ServerConfigControlConfigValidatorTest` | 10 | 0 | 0 | 0 |
| `ServerConfigRequestParserTest` | 15 | 0 | 0 | 0 |
| **合计** | **104** | **0** | **0** | **0** |

全量隔离套件：`1141 tests, 0 failures, 0 errors, 9 skipped`。

## 5. SC-RDAC-01～24 对应关系

本轮专项验收 24 项全部保持 `NOT_RUN`，历史已接受版本 66 项验收结论不变。下表仅说明后端自动化测试对各项**可测后端部分**的覆盖点；涉及真实页面、交互与视觉的部分仍需后续步骤在真实环境验证，不能据此提前记为通过。

| 编号 | 后端自动化覆盖点 | 状态 |
|---|---|---|
| SC-RDAC-01 | `ServerConfigControllerTest` / 服务测试覆盖 40210/40211 原错误路径未变 | NOT_RUN |
| SC-RDAC-02 | 序列化测试 + 服务测试覆盖单次配置查询、分类与条目输出、默认分类顺序 | NOT_RUN |
| SC-RDAC-03 | 无后端覆盖（纯页面布局） | NOT_RUN |
| SC-RDAC-04 | 序列化测试覆盖分类原序与条目输出顺序 | NOT_RUN |
| SC-RDAC-05 | 转换器/服务测试覆盖分类归属与未知键只读 | NOT_RUN |
| SC-RDAC-06 | 服务/序列化测试覆盖 `resolveDisplayName` 四级回退 | NOT_RUN |
| SC-RDAC-07 | 无后端覆盖（页面交互） | NOT_RUN |
| SC-RDAC-08 | 无后端覆盖（页面交互）；保存接口仅提交 `idServerConfig/configValue` | NOT_RUN |
| SC-RDAC-09 | 无后端覆盖（需真实数据库核对，禁止访问） | NOT_RUN |
| SC-RDAC-10 | 解析器/控制器测试覆盖展示字段 40227、非归属 40421、不可编辑 40422、整批事务回滚 | NOT_RUN |
| SC-RDAC-11 | 值校验/服务测试覆盖 SWITCH 小写布尔、受限项只读、控件兼容判定 | NOT_RUN |
| SC-RDAC-12 | 值校验测试覆盖 003 的 100/150/399/500 通过 | NOT_RUN |
| SC-RDAC-13 | 值校验测试覆盖 99/501/10000/100.5/1e2/+100/负数/空值拒绝 | NOT_RUN |
| SC-RDAC-14 | 值校验/服务测试覆盖 008 新键可编辑、旧键 40422、空值与未知类型拒绝 | NOT_RUN |
| SC-RDAC-15 | 值校验测试覆盖大小写/空格/重复 Token 规范化去重及固定顺序 | NOT_RUN |
| SC-RDAC-16 | 控件校验测试覆盖 004/005/008 选项契约与保序；页面视觉无覆盖 | NOT_RUN |
| SC-RDAC-17 | 控件校验/序列化测试覆盖非法选项阻断加载与保存独立拒绝 | NOT_RUN |
| SC-RDAC-18 | 序列化测试覆盖单一破损 JSON 触发 40212、`data` 仅含 `errors`、无部分成功字段 | NOT_RUN |
| SC-RDAC-19 | 控件校验测试覆盖 NULL/空白/错误根类型/缺 options/非数组/空数组/非对象元素；普通控件 NULL 合法 | NOT_RUN |
| SC-RDAC-20 | 控件校验测试覆盖 value/label 缺失/空白/类型错误、重复与越界选项 | NOT_RUN |
| SC-RDAC-21 | 序列化测试覆盖 24 条多错误一次聚合、字符串升序、无泄漏、修复后恢复、单次查询 | NOT_RUN |
| SC-RDAC-22 | 序列化测试覆盖保存成功后 GET 40212 不改变保存结论；页面“重新加载”交互无覆盖 | NOT_RUN |
| SC-RDAC-23 | 序列化测试覆盖定义合法时非法当前值（如 003=600）原样返回不触发 40212 | NOT_RUN |
| SC-RDAC-24 | 序列化测试覆盖普通查询异常走原错误路径（HTTP 500 code 500、不泄漏 SQL） | NOT_RUN |

## 6. 实际响应结构脱敏断言

### 6.1 成功响应（GET `/api/server-config`）

`ServerConfigControllerSerializationTest` 通过 standalone MockMvc + `MappingJackson2HttpMessageConverter`（`NON_NULL`）断言真实 JSON 结构：

- 顶层 `code=200`，`data` 含 `serverId/configCount/categories/items`。
- `categories` 按数据库字典顺序输出，元素为 `categoryId/categoryName/sortNo`。
- `items` 元素含 `idServerConfig/configKey/configDesc/configValue/editable/categoryId/configName/sortNo/controlType`，`controlConfig` 仅卡片类控件输出。
- 不输出 `isEditable` 原始标志，不输出原始 `controlConfig` JSON 字符串字段。
- 卡片 `controlConfig.options` 按输入顺序输出允许字段并过滤额外属性（`description/value/label/tag/tagType`），额外字段如 `extra` 不出现。
- 普通控件 `controlConfig` 为 `null`，因 `NON_NULL` 在 JSON 中省略。

### 6.2 40212 响应结构

- HTTP 状态 200，`code=40212`，`message=中心端配置加载失败`，`timestamp` 非空。
- `data` 仅含 `errors` 数组；断言 `items/serverId/configCount/categories` 不存在（无部分展示数据）。
- `errors` 元素仅含 `idServerConfig/displayName/reasons`；按记录 ID 字符串升序排列（用例构造 `001`..`024` 并校验顺序与多条错误聚合）。
- 标题回退按 `CONFIG_NAME → CONFIG_DESC → CONFIG_KEY → 未定义配置项` 验证。
- 无敏感内容泄漏：断言响应中不出现示例敏感值 `SECRET_VALUE`、非法值 `BOGUS`、`TRUNCATE`、`postgres`、原始 JSON 片段 `"options"`、异常类名、SQL 文本等。

### 6.3 保存成功后 GET 40212 不改变保存结论

捕获 `save` 的更新 wrapper，确认 `sqlSet` 仅包含 `CONFIG_VALUE` 列，不包含 `CONTROL_CONFIG`/`IS_EDITABLE` 等展示列；随后 GET 返回 40212 不改变已成功保存的事实。

## 7. 事务证据（模拟验证，非真实 Oracle）

`ServerConfigServiceTransactionTest` 使用 `ProxyFactory` + `TransactionInterceptor` + 自定义 `RecordingTransactionManager`（继承 `AbstractPlatformTransactionManager`）记录事件序列；数据库写仅发生在 Mockito mock 上，**不连接真实 Oracle**。

| 用例 | 事件序列 | 断言 |
|---|---|---|
| `save_batchSuccess_commitsOnceAfterAllUpdates` | `begin, update, update, commit` | begins=1, commits=1, rollbacks=0；`update` 调用 2 次 |
| `save_laterItemValidationFailure_rollsBackAfterEarlierUpdate` | `begin, update, rollback` | 40226：begins=1, commits=0, rollbacks=1；仅先前行更新 1 次 |
| `save_laterItemZeroRows_rollsBackWholeBatch` | `begin, update, update, rollback` | 50030：begins=1, commits=0, rollbacks=1；`update` 2 次 |
| `save_laterItemDbException_rollsBackAndWrapsInto50030` | `begin, update, update, rollback` | 50030：begins=1, commits=0, rollbacks=1 |
| `save_readonlyFailure_rollsBackWithoutAnyUpdate` | `begin, rollback` | 40421：begins=1, commits=0, rollbacks=1；`update` 0 次 |

事务注解 `@Transactional(rollbackFor = Exception.class)` 已由反射用例确认存在。

## 8. 未验证范围

1. 5 个 `@SpringBootTest` 类（`OracleReadOnlySnapshotIntegrationTest`、`CdcConfigPlatformApplicationTests`、`HealthControllerTest`、`OracleDateMappingTest`、`JobFailureServiceTest`）未执行，因其会加载 dev 配置并访问真实 Oracle/ZooKeeper。
2. 9 个既有门控测试被跳过（`A03KafkaAdminIT` 1 项、`A03TransactionRecoveryIT` 8 项），默认未启用。
3. 未连接真实 Oracle 开发库及其中的 `CDC_SERVER_CONFIG`、`CDC_SERVER_CONFIG_CATEGORY` 与备份表 `CDC_SERVER_CONFIG_BAK_R1`；未执行真实 MyBatis-Plus/Oracle SQL 读写。
4. 未操作 Kafka、ZooKeeper；未启停任何服务。
5. 未验证前端页面、交互、视觉及真实前后端联调（属于第 4、5 步）。
6. 外部 `sync-server` 对 008 新键及 003 新上限的兼容性仍未核实。
7. 事务行为仅为模拟事务管理器验证，并非真实 Oracle 事务测试。

## 9. 前端衔接风险

- 当前前端（`frontend/src/views/server-config/` 的 `configRules.ts` 及 specs）仍使用 008 旧键 `realtime-insert-batch-enabled-database-types` 与 003 上限 10000。
- 本后端已切换为 008 新键 `realtime-batch-enabled-database-types`，旧键提交将返回 40422；003 超过 500（如 10000）将返回 40226。
- **旧页面与新键及上限不匹配，第 4 步前端改造完成并验证前，勿部署本后端改动。**

## 10. 结论与停止点

- 后端本地实现、隔离自动化测试、全量隔离套件及打包均通过，Python/前端未改动，未操作真实数据库、Kafka、ZooKeeper，未执行 Git 写操作。
- 24 项专项验收保持 `NOT_RUN`；历史 66 项验收结论不变。
- 本报告待复审；未获得 Commit/Push 或发布授权，不进入第 4 步。
