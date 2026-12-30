# ZK-NODE-MONITOR-IMPLEMENTATION-001-R1

2026-12-30 · 阶段 8 定向修订 · 仅 P01～P07 与配套回归

## 1. 接手与边界

初版提交 B 为 [28e211925f4ae4a23dabdb4f2a71881647829239](https://github.com/acmilan1982/cdc-config-platform/commit/28e211925f4ae4a23dabdb4f2a71881647829239)。初版已推送，干净副本后端 1196 项、前端 1445 项及构建通过，静态复审结论 CHANGES_REQUIRED。负责人已确认本轮修订方向。维持 IMPLEMENTED_PENDING_REVIEW 和 130 项 NOT_RUN。本文只补充[初版任务](ZK-NODE-MONITOR-IMPLEMENTATION-001.md)，批准的业务规则不变。

1. 按 CLAUDE.md §§3～10、15～17、21～22，在 /agent/cdc-config-platform 加载 agent-env.sh，记录启动前 HEAD、分支、索引及状态。完成 Git、JDK 8、Maven、前端预检。读 docs/baseline/README.md 规定的项目基线及[流程 §14](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)，经功能索引进入[功能入口](../README.md)，核对[需求](../REQUIREMENTS.md)、[验收](../ACCEPTANCE.md)、[设计](../DESIGN.md)、[接口](../API.md)、[页面](../UI.md)、[数据库](../DATABASE.md)正文及受影响源码和测试。
2. T 为启动指令中的完整登记提交号。若启动指令授权，git fetch origin develop，核实实时远端和 FETCH_HEAD 均为 T，T 唯一父提交为 B，只新增本提示词、修改本功能 README。当前 develop 已在 T 则跳过合并，在 B 时确认无冲突后仅 git merge --ff-only 至指定 T。版本漂移、分叉或重叠无法分离时停报。保护无关修改，.claude/settings.local.json 仅记状态，不读取或复制。禁止 reset、stash、checkout 覆盖、clean、强推。
3. 后端仅限 monitor/zookeeper 包内 ZooKeeperMonitorServiceImpl、NodeDataParser、SubscriptionTableParser、SourceModificationTask、MonitorTime、必要的本模块专用脱敏辅助类及对应测试（含控制器响应测试）。前端仅限 views/cdc-node-status/ 的 selection.ts、CdcNodeStatusPage.vue 与测试，以及 components/monitor/ClientCard.spec.ts、api/monitor.spec.ts。文档只更新本功能 README 本轮进度和 R1 行。不得改六份批准基线、公共组件、依赖、配置、业务表、线程池、缓存策略、查询范围和 API 字段，不涉及大屏或故障监控。

## 2. 修订与回归

每项先构造可检出原问题的输入，再核对修复。以下行号均对应 B。使用虚构标记，不把原始敏感内容写入报告或日志。

### P01 · ZK 详情脱敏

服务第 388～389、492～494 行将上报内容直接放入客户端及任务 VO。后端在进入响应前统一处理两层 detailInfo，同时检查同来源的 description 等可携带错误文本的字段，避免换字段泄漏。保留正常多行诊断文本、可公开的错误类别与错误码。凭据、连接串、原始 SQL、堆栈和敏感日志不得出现在响应、页面、复制内容或新增日志。不能可靠脱敏的异常段返回安全摘要，禁止一律清空正常详情。

用带模拟密码、JDBC URL、SQL 和多行堆栈的原始 ZK JSON 走真实解析、服务组装及序列化，断言客户端与任务均无测试秘密。另验正常内容保留。前端实际点击复制，验证剪贴板只收到接口的安全文本。不能仅对预脱敏样例断言。

### P02 · 订阅表解析错误摘要

SubscriptionTableParser.maskExcerpt 第 106～120 行盲信首段。按已知源库 ID 验证，只允许回显确认为该源库 ID 的段。无点号、陌生前缀、含换行或无法辨识的输入不得整段回显。保留安全结构、空段、原始位置、记录 ID 和原因。更新原来要求保留错误前缀的断言。测试 E24、E27～E29、连续逗号、多个错误、单段敏感内容及错误前缀。验证响应、浮层及缓存结果安全，同源库仍为零连接、零 SQL，其他源库不受影响。

### P03、P04 · 多选值与范围键

selection.ts 第 2、17～18、27～29 行及页面请求路径。真实 CLIENT_ID 可能恰为 __ALL__。用互不碰撞的类型或可逆编码区分本地“全部”与所有原始 ID，不换另一个保留字符串。仅在 UI 边界转换一次，后端返回的具体 ID、已生效条件、刷新及重试不得再次过滤。空数组才表示全部。具体选齐仍发送重复键。范围键用去重、稳定排序后 JSON.stringify 的结果，移除源码实际 NUL 字节。验证文件 UTF-8、零 NUL、git diff --text 完整，说明旧版本含 NUL 时本次普通 diff 仍可能被判二进制。

新增真实 Element Plus 多选交互回归，挂载页面并打开下拉，在实际浮层定位并点击“全部”、__ALL__ 和普通项，验证互斥、移除、清空、查询、未提交草稿下刷新、重试及候选变动。断言具体 __ALL__ 以原 ID 发出，选“全部”省略参数。使用真实点击和请求边界断言，不能仅调用内部函数、手动 $emit 或在找不到选项时跳过。补充范围键顺序、去重和分隔符碰撞测试。

### P05 · ZK 局部异常

区分成功查无节点、允许的空快照与非空非法 JSON。核对客户端 alive 数据、任务 status、元数据及 scn 等解析路径。损坏数据产生具体到节点类别的安全告警并反映至 readStatus、partialFailure 及页面。保留已经确认的 alive 结果、可用字段和其他任务。禁止把局部问题升为整体失联，禁止把空 SCN 快照当成坏数据。测试单个坏节点与正常任务并存、离线历史值及未知状态。同步纠正将损坏数据静默视为成功的旧断言。

### P06 · 时间异常与实际 NULL

SourceModificationTask 第 171～184、215～223 行及服务 SCN 校验路径。用严格的公历时间解析（如 uuuu-MM-dd HH:mm:ss 配合 ResolverStyle.STRICT），保持展示格式和时区不变。数据库真实 NULL 可以参与空值聚合，所有批次均无值才为 SUCCESS 空值。非空但无法解析的时间必须终止后续批次、丢弃部分值，返回 FAILED、queryEndedAt 及脱敏原因，不能落入“暂无修改监控记录”。SCN 时间非法不触发过期，不影响在线判定。

注入真实 NULL、正常时间、非法字符串、非闰年 2 月 29 日、合法闰日、24:00:00 和中间批非法值。验证未执行下一批、资源释放及失败覆盖缓存。回归 SCN 恰好 24 小时、超过 1 秒、未来时间及空值。

### P07 · 进度

登记提交已更新初版提交、干净构建及历史问题。交付只补足 R1 真实改动、测试结果、未验证范围和下一步。不得将初版计数写作 R1 结果，禁止标记复审通过、负责人目测通过或正式验收完成。

## 3. 验证与交付

- 先跑受影响的定向测试，再在 backend 执行 mvn clean test、mvn clean package，在 frontend 执行 npm test、npm run build。记录退出码、数量、失败及跳过，不累计重复执行。遵守仓库失败处理要求，不以跳过测试、改弱断言或修改无关测试换取成功。
- 新增用例使用受控数据。全量构建沿用已确认的开发环境补测权限，仅在测试所需范围允许开发库读写、Kafka 正常消费及配套写入、开发 ZooKeeper 只读。串行运行，先检查消费实例冲突，不补配 Kafka 地址、不启用真实 A03 IT、不访问医院源库、目标库或生产，不单独启停前后端。报告实际外部操作。
- 相对 T 核对已跟踪差异及未跟踪新增文件，限定路径 git diff --check，核查 UTF-8、NUL、敏感数据与范围。保留工作副本。未授权暂存、Commit、Push、创建分支或改写历史。干净提交验证待后续发布授权。
- 按流程 §13.4 和 CLAUDE.md §22 回传 P01～P07 对照、实际路径与差异摘要、回归证据、构建结果、前后工作区和未执行项。附完整 AGENT_TASK_RESULT_BEGIN 至 AGENT_TASK_RESULT_END，task_code=ZK-NODE-MONITOR-IMPLEMENTATION-001-R1，result_commit_id 和 push_status 为 NOT_APPLICABLE。完成后停止，等待定向复审及负责人决定，不自行进入正式验收。
