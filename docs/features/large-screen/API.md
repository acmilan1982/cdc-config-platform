# 镜像数据采集统计 · 接口设计

状态：`APPROVED`。2026-12-07，依据 [R01～R12](REQUIREMENTS.md) 和 [A01～A12](ACCEPTANCE.md) 编制。2026-12-08 负责人确认接口设计无误，审阅版本 `e1bd3785eb09ce6f7ead2f618f4e879a557beef7`。本文描述目标实现，现场核验和验收待执行。2026-12-24 最终状态（`LARGE-SCREEN-KAFKA-FLUSH-ACCEPTANCE-CLOSEOUT-001`）：接口已实现并可用，只读核对 `GET /api/large-screen/dashboard` 返回 HTTP 200 及预期字段，`/large-screen` 页面可用；上句“待执行”为批准时点历史记录。2026-12-24 负责人接受当前实现并批准本次功能调整验收收口，实现状态 `IMPLEMENTED_ACCEPTED`；正式验收状态与接受范围以 [ACCEPTANCE 收尾记录](ACCEPTANCE.md#flush-acceptance-closeout)为准。健康检查统一使用 `GET /api/health` 并验证响应内容，不能仅依据 HTTP 200；`/actuator/health` 返回 SPA 页面不能作为健康检查证据。

## 请求与兼容范围

GET /api/large-screen/dashboard，无请求参数、无请求体。沿用平台访问和异常处理方式。成功返回 HTTP 200，响应封装为 {code: 200, message: "success", data: DashboardVO, timestamp: string}。timestamp 为响应生成时间。网络失败、超时、HTTP 非成功、业务 code 非 200 或缺失 data 均进入页面失败处理；服务端查询异常通过既有异常处理返回，不返回伪造的全零成功快照。合法空结果返回正常快照。

修订现有 [DashboardVO](../../../frontend/src/types/largeScreen.ts)：删除响应字段 `top.tables`、后端同步表排名查询、前端对应类型和读取逻辑。`top` 保留源库与目标库累计排名。subtitle、todayRatio、cumulativeRatio、orgDetails、dataFlows 保留。dataStatus 继续兼容原 EMPTY/PARTIAL 语义，成功快照依据累计结果判断，页面不展示该值或 Kafka 追平状态。title、dataUpdateTime、coverageStats.targetDbCount 按本轮批准的新口径返回。前后端按删除字段后的契约配套发布。

| data 字段 | 类型及格式 | 语义 |
| --- | --- | --- |
| title | string | 镜像数据采集统计 |
| dataUpdateTime | string 或 null | 最近一批成功写入汇总结果的时间，上海时间 yyyy-MM-dd HH:mm:ss；没有有效结果时为 null，前端类型同步声明可空 |
| coreMetrics | 既有对象 | todaySync、todaySuccess、todayError、cumulativeSync 为条数。todaySuccessRate 为百分数，四舍五入保留两位；分母为零时沿用数值 0，页面按空态展示。 |
| coverageStats | 既有对象 | institutionCount、subscribeTableCount、clientCount、targetDbCount 为界面四项规模；sourceDbCount 保留兼容。 |
| sevenDayTrend | DailyTrendVO[] | 固定七点，日期 yyyy-MM-dd 升序，含当天；每点沿用 date、weekday、count，无数据日补 0。 |
| todayErrorInstitutionCount | number | 新增，当天源库清单中 errorCount > 0 的机构行数 |
| todaySourceDatabases、todayTargetDatabases | TopItemVO[] | 新增，全量今日列表。复用 rank、key、name、successCount、errorCount、totalCount；key 为数据源 ID。总量降序、同量按 ID 升序；rank 从 1 起。 |
| todayHourlyTrend | 对象数组 | 新增，固定 24 点，按 hour 从 0 到 23 升序。每项包含 hour（整数）、count（非负整数或 null）、isCurrent（布尔）。当前小时仅一项为 true。过去及当前无数据填 0，未来填 null。 |

机构名优先 DATA_SOURCE_ORG，缺失回退 ID；R5（R39）将 `todayTargetDatabases[].name` 改为优先使用 `CDC_DATA_SOURCE.DATA_SOURCE_ORG`，为 null、空串或纯空白时直接回退 `DATA_SOURCE_ID`，不用 `DATA_SOURCE_NAME`。`key` 和统计关联仍使用 ID，同名不同 ID 分行返回。此变更仅适用于今日目标库列表，累计排行和 `dataFlows` 沿用原规则。先确定配置清单再填充计数，数组始终存在，配置清单为空返回 []。所有统计使用条为单位，沿用项目 JSON 数值类型。当前及未来小时由服务端一次取时确定，页面无需从浏览器时区推断。日期与累计、当日与小时均以同一查询快照为准。

例如当前为上海时间 10:20，09 点无消息、10 点已统计 18 条，接口中相邻点依次为 `{"hour":9,"count":0,"isCurrent":false}`、`{"hour":10,"count":18,"isCurrent":true}`、`{"hour":11,"count":null,"isCurrent":false}`。页面按 24 个点画出时间轴，未来点保留空位。

对应 R05～R10、R12；A05～A11 校验字段含义、全量与零值、失败恢复及时间边界。大屏接口沿用同一基本路径，日志查询接口独立。

## B 版 R2 接入机构语义

| 字段 | R2 定义 |
| --- | --- |
| `todaySourceDatabases` | 由启用且类别为 SOURCE 的数据源清单生成，类别忽略大小写。按 ID 匹配今日源库维度，有统计填实际值，无统计补 0。按总量降序、同量按 ID 升序。 |
| `coverageStats.institutionCount` | 等于 `todaySourceDatabases` 的全量行数。 |
| `todayErrorInstitutionCount` | `todaySourceDatabases` 中今日 `errorCount > 0` 的机构行数。 |

沿用现有接口路径、响应结构和字段类型。`sourceDbCount` 为兼容字段，继续使用既有探针关联口径。`clientCount`、`subscribeTableCount`、目标库以及总量统计继续沿用原口径。
