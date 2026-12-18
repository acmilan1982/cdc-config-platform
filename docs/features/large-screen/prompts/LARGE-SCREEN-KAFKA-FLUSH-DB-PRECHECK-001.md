# LARGE-SCREEN-KAFKA-FLUSH-DB-PRECHECK-001 · 新会话开发库只读核查

## 目标和停止点

为 R40～R46 的配置表迁移核对现状。只读核查结束后回传脱敏结果并停止。提示词发布本身不授权连接数据库。按负责人转发的启动指令确认本次只读范围，未获授权时仅做仓库静态检查。禁止从历史任务恢复执行权限。

## 一、新会话恢复

1. 工作目录 `/agent/cdc-config-platform`，分支 `develop`。读取根目录 CLAUDE.md，按 §8 和任务实际需要加载 agent-env.sh、完成环境预检，不回显环境变量或凭据。记录同步前 HEAD、暂存区、工作区及是否有同任务进程。历史例外为 `.claude/settings.local.json` 本地修改，保留原样，不查看内容、不暂存、不覆盖。保护其他无关改动。
2. 以负责人下发的完整登记提交为目标。获准同步时只执行 `git fetch origin develop`，核对分支、祖先关系、变更路径及覆盖风险，再用 `git merge --ff-only <登记提交>` 快进。已同步则跳过。分叉、目标不一致或冲突即停止报告，不清理、不变基、不强推。记录实际核查 SHA。设计审阅底本 `b7a81c5277c70a130adc5cf0bf4fb555d0ff622e`，登记提交含设计批准记录。
3. 经[项目导航](../../../baseline/README.md)核对六份项目基线和[流程 §21.5](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md#agent-session-handoff)，再读[功能索引](../../README.md)、[大屏进度](../README.md)、[R40～R46](../REQUIREMENTS.md#flush-requirements)、[A48～A64](../ACCEPTANCE.md#flush-acceptance)、[技术设计](../DESIGN.md#timed-flush-design)、[数据库设计](../DATABASE.md#timed-flush-database)，按需核对数据库基线与代码。历史 Oracle 日志任务与现行 Kafka 任务必须区分。

## 二、现场保留

O1 首次段 C 曾失败，R2 后只读复核通过。保留隔离用户 LSA03TR01、六表、七索引、68 个约束和仓库外 /root/cdc-handoff/ 中的证据及受限凭据。本次不检查隔离用户、不进入凭据目录。O2-A 已提交 13 个测试文件，原 R3 暂缓。后续统一处理拦截时序、异常链、失败停止、Oracle 目标校验、Topic 归属。禁止重跑 A03，禁止创建 Kafka Topic。A03 历史子项仍为 BLOCKED。

## 三、核查步骤

1. **静态依赖。** 检查 StatsTaskConfigEntity、StatsTaskConfigMapper、KafkaStatsConfigLoader、KafkaStatsTaskConfig、启动逻辑、测试和迁移脚本。搜索表名、旧列及对应 Java 属性、两种任务编码、无列名 INSERT、SELECT * 和 ORM 自动选列。区分当前运行依赖、测试及历史文档。给出文件路径、行号和旧版能否在扩展表或删列后运行的依据。
2. **连接身份。** 仅在本次启动指令明确授权后，以 CDC 连接已确认的 Oracle 19c 开发库 `192.168.174.65:1521/prod.enmotech.com`。使用现有受限配置，不在命令行、日志或报告显示密码。只执行普通只读 SELECT。核对连接端点、DB_NAME=PROD、实例 prod、服务 prod.enmotech.com、会话用户及当前 Schema 均为 CDC。名称 PROD 单独不足以确认环境。端点或身份不符立即断开并报告。
3. **结构与数据。** 限定 CDC.CDC_STATS_TASK_CONFIG 及相关元数据。列出列顺序、类型、精度、小数位、可空性、默认值、注释、主键、唯一性、检查约束和索引。按 TASK_CODE 分列行数、启停、批量、新列是否存在及其取值，核实 LARGE_SCREEN_KAFKA_STATS 唯一性和旧 LARGE_SCREEN_STATS 是否仍存在。核对现有合法值，标明空值、非法整数、越界及默认值差异，不输出无关个人信息。
4. **旧列依赖。** 分别核查 STARTUP_DELAY_MINUTES、SCHEDULE_INTERVAL_MINUTES、SAFETY_DELAY_MINUTES、MAX_BATCHES_PER_RUN、MAX_RUN_DURATION_SECONDS 的约束、索引、视图、触发器、存储程序、同义词和可见作业依赖。只查相关字典信息，不执行存储程序。标注字典可见范围、动态 SQL 和外部作业盲区。未验证写 UNKNOWN，不能用“未查到”证明无依赖。
5. **兼容与基准。** 核对 BATCH_SIZE 新配置默认 5000、范围 1～1000000，既有合法值保留。FLUSH_INTERVAL_SECONDS 默认 60、非空、整数 10～3600。评估共享表其他任务、现存同名列、旧实体仍引用五列的影响。仅对目标任务读取 CDC_STATS_KAFKA_OFFSET 位点及五表必要的只读摘要，记录采样时间，避免扫描原始日志或导出业务明细。注明运行中的自然变化。需要一致快照时采用单条只读查询，无法获取则说明限制。

## 四、交付和边界

- 按“可先新增间隔列 / 新版本切换前提 / 旧列逐项可否删除”分别给出结论、证据和未知项。提交后续备份、校验、恢复、开发库和生产人工迁移的建议顺序。即使未发现数据库依赖，旧版程序仍引用旧列时也不得判定可立即删除。
- 本轮不改仓库文件，不新增报告入库，不 Commit 或 Push。脱敏摘要在会话回传，详细证据如需保存仅在仓库外新建独立受限目录（0700，文件 0600），不得覆盖历史材料。
- 禁止 DDL、DML、授权变更、匿名 PL/SQL、锁行、执行任何迁移或清理脚本。禁止连接其他数据库、Kafka、ZooKeeper，禁止构建、运行测试和启停服务。发现异常时不修复、不扩大权限，完成可独立开展的静态核查。
- 按 CLAUDE.md §22 回传 AGENT_TASK_RESULT 结果块，附同步前后 SHA、Git 例外、预检、身份、字段与依赖矩阵、配置合法性、位点和五表基准、结论与风险、证据位置及未执行项。断开连接后停止，等待负责人复审和下一阶段授权。
