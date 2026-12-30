# CDC 节点状态｜配置快照与 Oracle 查询

> 2026-12-30 · R2 负责人批准修订 · 设计基线 `APPROVED` · 当前实现 `IMPLEMENTED_PENDING_REVIEW` · R2 待执行 · 正式验收 `NOT_RUN`
>
> 项目负责人已批准[阶段 4 草案](https://github.com/acmilan1982/cdc-config-platform/commit/622b058abd561ff7581d932a4b07c97f0c05d84f)及 D01～D05 修订。依据 [已批准需求](REQUIREMENTS.md) 和 [验收清单](ACCEPTANCE.md)，基准 [1f8051c](https://github.com/acmilan1982/cdc-config-platform/commit/1f8051cc289e3ab1dd5f3f1904420ce8cd296b51)。返回[功能入口](README.md)。

## 1. 监控程序只读边界

不需要 DDL。不新增表、列、索引、授权、存储过程或迁移。配置库仅执行以下三表投影查询，任何路径均不得查询 CDC_DATA_SOURCE_RUN_STATE。医院源库仅查 ALL_TAB_MODIFICATIONS。不访问目标库，不扫描业务表，不刷新监控信息或收集统计信息，不执行 DML。物理定义以[项目数据库基线](../../database/README.md)为准。

|配置表|本轮读取字段|
|---|---|
|[CDC_CLIENT_MULTIPLE](../../database/tables/CDC_CLIENT_MULTIPLE.md)|CLIENT_ID、CLIENT_DESC、DATA_SOURCE_ID、FG_ACTIVE|
|[CDC_DATA_SOURCE](../../database/tables/CDC_DATA_SOURCE.md)|DATA_SOURCE_ID、FG_ACTIVE、DATA_SOURCE_CATEGORY、DATA_SOURCE_NAME、DATA_SOURCE_ORG、DATA_SOURCE_TYPE、DATA_SOURCE_HOST、DATA_SOURCE_PORT、DATA_SOURCE_SERVICE_NAME、DATA_SOURCE_USER_NAME、DATA_SOURCE_PASSWORD|
|[CDC_DATA_SUBSCRIBE](../../database/tables/CDC_DATA_SUBSCRIBE.md)|DATA_SUB_ID、FG_ACTIVE、DATA_FROM_SOURCE_ID、DATA_TO_SOURCE_ID、DATA_SOURCE_TABLE|

## 2. 每次请求的配置读取

首次、查询、手动、自动及重试均使用独立配置连接。关闭自动提交，在干净事务首句执行 `SET TRANSACTION READ ONLY`，再依次批量查询三表，每表一次，均可下推 FG_ACTIVE='1'。禁止拆连接、并行独立事务或仅依赖 Spring readOnly 提示。无分页截断，无逐卡回查。

在 ResultSet 有效期内用字符流将每条清单完整读至 EOF，NULL 单独保留。关闭流、释放 CLOB、关闭结果集和语句，结束只读事务并恢复连接状态后归还。任何表读取、流读取中断或事务失败均丢弃整批并清理资源，按 [API](API.md) 返回配置失败。完整读取到的非法内容属于行级异常。请求线程不拆解源表原文，不跨请求保留配置。仅向获准执行的任务传递该源库必要的不可变参数与独立字符串，禁止传 JDBC 对象、记录凭据或输出任务对象。

## 3. 关联与严格解析（D03-01～05、D04-01）

1. E01～E12。过滤空 ID 和非启用项。类别忽略大小写，按 SOURCE、TARGET 分别建索引，未知类别忽略。探针关联清单按英文逗号切分、去首尾空格、跳空去重，仅保留启用 SOURCE。未匹配的任务隐藏，卡片保留。原始标识精确匹配，禁止子串关联。
2. E18～E23。按[订阅协议](../data-subscription/DATABASE.md)取启用订阅，单一 DATA_FROM_SOURCE_ID 必须匹配当前源库。目标清单同样拆分，至少命中一个启用 TARGET。无效记录先排除，不能因其清单异常阻止查询。零参与记录产生 NO_SUBSCRIPTION，不建连接。
3. E24～E29。后台逐记录按英文逗号保留空段切分，先赋从 1 开始的原位置再去首尾空格、跳空。整条无非空项或 NULL 记 E24，定位字段。其余逐项按字面点号切分并保留尾空段，段数非三记 E27，首段与源库 ID 不同记 E28，Schema 或表名空白记 E29。收集全部异常，不因首错停止扫描。例 `S.H.T,,S.H.` 的错误位于第 3 项。任一错误产生 PARSE_FAILED，连一次测试连接也不得打开。
4. 全部合法后按原始字典名二元组去重，保留大小写，不跨 Schema 合并。再校验 E13～E17 的地址、十进制端口 1～65535、服务名、用户、密码及 Oracle 类型。一次收集全部可检出的连接参数错误，按字段逐项提供具体原因，结果为 FAILED，不建连接。无参与记录直接结束。解析失败收齐全部解析错误后结束，跳过连接参数检查。

## 4. 源库执行（D02-01～05、D04-02～07）

沿用现有 Oracle 服务名 URL 构造及 ConnectionFactory.open 的临时连接机制。每任务独占一个连接，按 [DESIGN §4](DESIGN.md) 配置，每连接 oracle.net.CONNECT_TIMEOUT=5000 ms、oracle.jdbc.ReadTimeout=10000 ms，每条查询 setQueryTimeout(5) 秒。不得改变全局驱动和配置池。超时依赖驱动及网络，不承诺任务总耗时上限。超时按失败覆盖缓存，不主动重试。实际结束前不得释放防重令牌。

示例为两对绑定参数，仅按数量生成占位符。使用 PreparedStatement 逐对 setString，禁止拼入配置值或将两列分别 IN。

```sql
SELECT TO_CHAR(MAX(m.TIMESTAMP), 'YYYY-MM-DD HH24:MI:SS') AS latest_modified_time
FROM ALL_TAB_MODIFICATIONS m
WHERE (m.TABLE_OWNER = ? AND m.TABLE_NAME = ?)
   OR (m.TABLE_OWNER = ? AND m.TABLE_NAME = ?)
```

按 table-batch-size 串行分批，默认每批最多 500 对，不限制组合总数，通常 150 对一次完成。多批同一连接同一只读事务，首句同 §2。包含分区、子分区，不按时间或计数过滤。不取 LAST_ANALYZED 或表名。按秒解析各批非空值并求最大，全部 NULL 仍为成功。任一批失败立即终止后续批次并舍弃已取得的全部部分结果。逐批关闭语句和结果集，最终结束事务并关闭连接。连接、权限、超时、执行失败仅影响本源库，更新最新终态，允许时间回退或变空。

## 5. 时间、可见性与验收

D05-01～07。保留 Oracle DATE 无时区的年月日时分秒，SCN 沿用现有上报时间处理，平台刷新、查询结束与失败时间按 Asia/Shanghai 格式化。禁止浏览器二次时区转换。现场时区尚未核实。G-C 经授权后在稳定窗口记录源库时钟、会话及数据库时区、上报端与平台时区，用同一账号比对字典值、缓存和下次响应。数据库时区本身不能证明历史 DATE 的时区。运行期不另查源库时钟，不校正偏差，不计算两列差值或据此告警。现场核对仅属独立验收。

字典可见性、监控延迟和统计收集均会影响结果。NULL 仅说明当前没有可见的匹配时间。按 AC33～61、EX01～29、G-B、G-C、G-G、G-I、G-J 核对过滤、跨批一致性、连接次数、零写入和错误隔离。调度与资源生命周期见 [DESIGN](DESIGN.md)。

## 6. R2 开发数据准备（DATA-01、DATA-02）

仅 Agent 在确认开发库及当前用户、Schema 均为 CDC 后一次性执行。负责人明确授权免备份、保留新增记录。此授权独立于程序只读契约。仅允许向 §1 三表 INSERT 模拟数据，禁止改删既有记录、DDL、触碰生产、伪造 ZK 状态或改变 hosp-012 的关联。前端只读当前配置，禁止代码内造数。

|探针 ID|可见任务数|覆盖场景|
|---|---:|---|
|mock-hosp-001|0|空关联|
|mock-hosp-002|1|无有效订阅|
|mock-hosp-003|2|清单为空及非法表项|
|mock-hosp-004|3|多项连接配置错误|
|mock-hosp-005|4|受控本地连接失败|
|mock-hosp-006|5|无订阅、解析、配置、连接异常混合|
|mock-hosp-007|6|常见规模及描述折叠|
|mock-hosp-008|9|超过八项纵向滚动|
|mock-hosp-009|12|长名称，至少一项含 150 个非法表项|

- 九个启用探针、42 个独立启用 SOURCE。另在 CDC_DATA_SOURCE 新增一个隔离的启用模拟 TARGET 供有效订阅引用，不计入任务。仅在需要的源库建立模拟订阅。全部 ID 用 mock- 前缀，满足实际长度、字节和非空约束。覆盖描述为空、普通及超长三种。停用对象过滤用测试夹具验证，不额外扩大持久造数范围。
- 模拟探针仅引用模拟源，模拟订阅只关联模拟源和模拟目标。预查拟用 ID 与已有主键、逗号分隔引用及订阅的交叉，避免激活原有悬空关联。核实无运行中的真实同步任务使用这些标识。仅用虚构账号和本地回环无监听测试端口，严禁使用实际医院或真实目标。利用非法端口、空白必填值等符合实库约束的数据覆盖配置异常，无法持久化的组合用桩验证，不放宽约束。
- 先核实库身份、约束和拟插清单。关闭自动提交，单事务按依赖顺序插入并复核主键、引用、可见数量、原有对象不变后再提交。异常回滚本事务。重复执行时逐条比对，完全一致可复用，冲突停止造数，不覆盖。记录实际新增数、复用数及提交后只读核对。若原先仅有 hosp-012，合计应为 10 张卡，既有任务另计。页面刷新加载结果缓存时允许下一次刷新才出现终态。
