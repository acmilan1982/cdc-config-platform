# 故障监控设计

本页说明管理平台怎样从配置、失败事件与处理记录构造只读视图。当前实现以 `5d9adf6` 核对，业务口径见[需求 §9–13](./REQUIREMENTS.md)，页面入口与已知差距见[功能概览](./README.md)。

## 页面与数据边界

| 入口 | 数据来源与处理 |
|---|---|
| 故障监控首页 | 以启用客户端的配置为全集，拆分其数据源 ID，保留停用或找不到的数据源并标记。按逻辑 Job（客户端 ID、数据源 ID）关联故障事实；ZooKeeper 只读快照补充客户端与 Job 在线状态。ZK 故障时页面提示并进入重试流程。 |
| 最近故障 / 指定过程详情 | 同一个详情组件按路由选择客户端与数据源，或直接使用精确的根事件 ID。后端组装过程、Job 链、事件卡片、时间线及异常。 |
| 独立故障历史概览 / 列表 | 历史统计按当前配置及数据库中的过程计算，不依赖 ZK 在线状态。概览显示今日、近 7 天、近 30 天；选中某数据源后一次返回所选窗口的完整列表。旧的按逻辑 Job 分页接口仍可独立调用。 |

物理字段及索引见[事件表](../../database/tables/CDC_JOB_FAILURE_EVENT.md)和[处理记录表](../../database/tables/CDC_JOB_FAILURE_HANDLE_LOG.md)。处理记录按 `FAILURE_EVENT_ID` 关联事件主键，关系见[项目关系 R11](../../database/RELATIONS.md)。两份单表文档登记的业务索引候选仍待决策。

## 一个逻辑 Job 如何形成多个故障过程

1. 服务层加载该逻辑 Job 的事件，按事件 ID 批量取处理记录。[组装器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/FaultProcessAssembler.java)先筛选主链候选，排除无效、过期或标有重复忽略日志的事件，再将候选交给归并器。
2. [归并器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/FaultProcessGrouper.java)把日志里的非空 `NEW_JOB_ID` 映射到产生日志的事件 ID。对每个候选事件，用 `FAILED_JOB_ID` 找匹配事件，建立邻接表。先从无前驱事件遍历，再处理尚未访问的事件；访问标志限制重复遍历。组内按故障时间升序、空值在后，首个事件 ID 作为 `faultRootId`。同一逻辑 Job 因而可以有多个独立过程。
3. 每组只挂接归属于组内事件的日志。时间线先按 `HANDLE_TIME` 升序，再按日志主键升序；同一处理时刻仍有稳定次序。[Job 链构造器](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/JobChainBuilder.java)按事件及日志收集、去重物理 Job ID。末态优先取稳定检查通过日志中的最后一个新 Job ID，缺少这一记录时再取最后的新 Job ID 或链末节点。
4. [异常检测](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/AnomalyDetector.java)标记分叉、多父、重复边、断链和循环等结构异常。详情返回异常类型、描述和涉及的事件，保留诊断线索。

## 次数、时间与状态

- **重启次数**按过程内 `RESTART_STARTED` 日志条数累计。单条记录的 `ATTEMPT_NO` 可以作为时间线字段展示。恢复时间取最后一条有处理时间的 `STABLE_CHECK_PASSED` 记录。见[过程计数](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/FaultProcessGroup.java)和[时间计算](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/TimeCalculator.java)。
- **自然日统计**按过程的首次故障时间计一次。窗口从当天、当天前 6 天或前 29 天的零点开始，截至服务时钟当前秒，含两端。完整列表按首次故障时间倒序，同一时刻按根事件 ID 升序。见[历史服务](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/service/impl/FaultHistoryServiceImpl.java)。
- **内部状态分两层**。记录状态主要由最新处理阶段和异常标记决定，未知阶段回落为 `NOT_CLOSED`。过程结果在有结构异常时为 `DATA_ANOMALY`，无异常且有稳定检查通过记录时为 `RECOVERY_RECORDED`，其余为 `NOT_CLOSED`。见[记录状态](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/RecordStatusResolver.java)和[过程结果](../../../backend/src/main/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/FaultProcessResultResolver.java)。
- **对外状态仍有已知差距**。已批准的五种对外故障过程状态、内部枚举透传、统一映射和“恢复失败”判定分别见需求 §9、§19 及 README §13 的 `GAP-STATUS-001～003`。“提交失败”或“跳过重启”单独出现时，不足以认定整个过程恢复失败。

## 大字段及验证依据

列表和统计按摘要读取；用户查看长文本时，单独请求指定过程内的事件或日志正文，归属校验、截断标志和参数见[接口说明](./API.md)。

已有[组装器测试](../../../backend/src/test/java/com/bsoft/cdcconfig/monitor/jobfailure/algorithm/FaultProcessAssemblerTest.java)覆盖单次恢复、多事件归并、未闭环和重启计数；[历史服务测试](../../../backend/src/test/java/com/bsoft/cdcconfig/monitor/jobfailure/service/impl/FaultHistoryServiceImplTest.java)覆盖自然日统计及列表；[精确 ID 测试](../../../backend/src/test/java/com/bsoft/cdcconfig/monitor/jobfailure/service/impl/JobFailurePreciseIdTest.java)覆盖详情与下钻标识。测试来源用于定位实现依据。负责人已接受的业务范围见[功能 README](./README.md)及需求 §6 的对应调整记录。

## 数据库专题稿中的索引与旧问题

项目单表基线 §4 记录了核验时两表的主键索引。旧查询稿提出的三个业务索引 `IDX_FEVT_CLIENT_DS`、`IDX_FHDL_EVENT_ID`、`IDX_FHDL_NEW_JOB_ID` 仍属建议。事件表 D03、处理记录表 D04 均为待决策项。后续评估应以实际查询计划和定向元数据核验为依据。

| 旧问题 | 现行依据与边界 |
|---|---|
| Q1 多事件样例、Q2 重启计数、Q3 可空字段、Q4 未观测阶段、Q8 同时刻排序 | 上述归并、计数、状态与时间线规则已有实现和测试入口。多事件测试使用构造数据，历史样本覆盖范围按当次报告理解。 |
| Q5 创建时间、Q6 异常详情 | 两张单表基线分别登记 `CREATED_AT` 的类型、非空约束与默认值。字段注释中的 SYSDATE 描述不构成数据库默认值的核验证据。`ERROR_DETAIL` 是可空 CLOB，历史样本为空时仍保留详情按需读取的接口。 |
| Q7 无故障记录、Q10 刷新一致性 | 首页按启用客户端配置展示。无故障过程时缺失项显示“—”，不提供详情入口。手动和自动刷新保留现有查询条件和展开状态，ZK 故障重试另按需求处理。 |
| Q9 日期兼容性 | Oracle DATE 映射有[专项测试](../../../backend/src/test/java/com/bsoft/cdcconfig/monitor/jobfailure/compat/OracleDateMappingTest.java)。历史环境中的测试结果应按当时的驱动及环境解读。 |
