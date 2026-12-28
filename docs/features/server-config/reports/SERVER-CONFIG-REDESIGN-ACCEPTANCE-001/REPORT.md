# SERVER-CONFIG-REDESIGN-ACCEPTANCE-001 执行报告

<a id="summary"></a>

## 1. 结论摘要

2026-12-25，按[专项验收提示词](../../prompts/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001.md)与[验收 §7](../../ACCEPTANCE.md#sc-redesign-ac)执行分类卡片改版全部 24 项专项验收。结果：**PASS 24 项，FAIL 0 项，BLOCKED 0 项，NOT_RUN 0 项**（合计 24）。

- 本轮同时按负责人 2026-12-25 批准的修订口径执行 `SC-RDAC-03`（固定 220px 菜单；仅折叠操作不适用）与 `SC-RDAC-09`（按开发库迁移当次前后检核对，003 为当次单独批准的越界值修正例外）。
- 开发现场主动访问只读：真实页面仅查询与本地编辑/撤销，未发送保存；`GET /api/server-config` 另以直连和代理各探测一次，均只读取计数与结构，不记录配置值。
- 保存、异常注入、故障与隔离数据场景全部在独立浏览器上下文（`Fetch` 拦截封闭业务网络）或仓库外临时后端夹具中验证；后端直调实际经过请求解析、控制器、服务与校验路径。
- 未修改业务代码，未写开发 Oracle，未操作 Kafka/ZooKeeper，未重启或重复启动服务；未暂存、提交或推送。
- **执行完成不等于正式接受**：本报告只证明 SC-RDAC-01～24 的预期有证据；第 7 步实现批准、基线收口与发布仍需负责人另行决定。§1–6 的历史 66 项 PASS 仅属于旧版。

<a id="environment"></a>

## 2. 任务基准、版本与环境

| 项目 | 实测值 |
|---|---|
| 任务编号 | `SERVER-CONFIG-REDESIGN-ACCEPTANCE-001`（第 6 步专项验收） |
| 分支 | `develop` |
| 任务开始前 Commit | `c7f720616ab66f0c046e8cb84b8a24f545bb4141` |
| 登记提交 | `c20a4e61a7cae538bcb321f3b7933561bd57b2a1`；唯一父提交 `260b6833d792f71c322cb9984b2e8da899680b9f` |
| 同步方式与结果 | 按授权 `git fetch origin develop` 后安全快进至登记提交；执行时 `HEAD=c20a4e61a7cae538bcb321f3b7933561bd57b2a1` |
| 版本差异核对 | `c7f72061..c20a4e61` 仅 6 个文档文件：项目基线 README、公共主按钮视觉模板 README、功能 ACCEPTANCE/README/UI、本任务提示词；未涉及代码 |
| 工作区既有修改 | `.claude/settings.local.json` 为任务开始前已有修改，未读取内容、未修改、未暂存 |
| 环境预检 | SUCCESS；JDK `1.8.0_202`，Maven `3.8.8`，Node `v24.17.0`，npm `11.13.0`，Git `2.47.3` |
| 后端运行现场 | 复用既有进程 PID `28870`：`java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar ... --server.address=0.0.0.0 --server.port=8080`；监听 `*:8080`；未重启或重复启动 |
| 前端运行现场 | 复用既有进程 PID `29195`：`node frontend/node_modules/.bin/vite --host 0.0.0.0 --port 5173 --strictPort`；监听 `0.0.0.0:5173`；未重启或重复启动 |
| 交付页面 URL | `http://192.168.174.70:5173/config/server`（页面与代理本机回环 HTTP 200） |
| 开发 Oracle | 仅开发库 `CDC` schema 只读元数据核验；未读配置值、未执行写 SQL |
| Kafka / ZooKeeper | 本轮未访问、未消费消息、未写位点、未改节点 |
| 执行时间 | 2026-12-25 18:21–18:40（UTC+8） |

环境/健康核验（只读）：直连后端 `GET http://127.0.0.1:8080/api/server-config` 与经 Vite 代理 `GET http://127.0.0.1:5173/api/server-config` 均 HTTP 200、业务码 200，返回 8 个项目与 5 个分类；页面 `http://192.168.174.70:5173/config/server` HTTP 200。

<a id="method"></a>

## 3. 取证方法与隔离边界

### 3.1 现场真实浏览器（只读）

独立 headless Chrome 上下文（独立 profile），打开 `http://192.168.174.70:5173/config/server`，仅执行页面查询、切换分类、本地编辑后撤销、键盘/整卡操作；未点击确认保存。真实探测采集的 48 个网络请求中，`/api/server-config` 仅 1 次 GET（HTTP 200），`/api/server-config/save` 0 次 POST。真实页面未发送任何保存请求。

### 3.2 隔离浏览器（浏览器侧合成响应）

独立 headless Chrome 上下文，在打开页面前启用 CDP `Fetch.enable`（`*`，请求阶段）封闭业务网络出口：

- 仅继续加载同源本地页面静态资源；
- 仅对 `GET /api/server-config` 与 `POST /api/server-config/save` 返回脚本内合成响应；
- 未匹配的 `/api/` 请求和非本地来源请求一律拒绝转发并记录；
- 每个场景记录实际请求次数，负例场景的保存也仅命中本地拦截，不向真实保存地址提交。

本轮隔离浏览器覆盖 `SC-RDAC-01、08、12、14、15、17、18、22、24`（2026-12-25 18:37:26–18:38:02）。隔离场景中 `/api/data-sources` 等应用外壳请求被拒绝并记录，不代表本页面业务请求。

### 3.3 仓库外后端直调夹具

在仓库外临时副本 `/tmp/server-config-acceptance-001-20261225-182109/backend-harness` 中复制 `pom.xml` 与 `src`，仅新增验收测试类 `ServerConfigAcceptanceHarnessTest`；被测源码未修改、未接入真实数据源。夹具使用：

- 真实 `ServerConfigController` → `ServerConfigRequestParser` → `ServerConfigServiceImpl` → 值/控件定义校验器路径；
- standalone `MockMvc` 挂载 `ServerConfigExceptionHandler` 与 `GlobalExceptionHandler`；
- Mapper 全部为 Mockito 替身；MyBatis-Plus `LambdaUpdateWrapper` 使用项目现有测试相同的 `TableInfoHelper` 初始化；
- 响应按 UTF-8 解码，记录业务码、错误 ID/原因及是否发生 mock 更新。

夹具共 10 个测试，覆盖 `SC-RDAC-10、11、13、14、17、18、19、20、21` 的后端直调子项。事务回滚由项目既有 `ServerConfigServiceTransactionTest` 的 **Spring 事务代理 + 模拟事务管理器** 证明；该测试不连接真实 Oracle，不能替代真实数据库事务验证。

### 3.4 重新执行的现有测试与命令

| 范围 | 命令 | 结果 |
|---|---|---|
| 前端定向 | `cd frontend && npx vitest run src/views/server-config src/api/serverConfig.spec.ts` | 退出码 0；3 个文件 111 项通过（`configRules.spec.ts` 25、`ServerConfigPage.spec.ts` 80、`serverConfig.spec.ts` 6），2026-12-25 18:21:10 开始 |
| 后端隔离定向 | `cd backend && mvn -Dtest='ServerConfigValueValidatorTest,ServerConfigControlConfigValidatorTest,ServerConfigServiceImplTest,ServerConfigServiceTransactionTest,ServerConfigRequestParserTest,ServerConfigControllerTest,ServerConfigControllerSerializationTest' test` | 退出码 0；111 项，0 失败 / 0 错误 / 0 跳过，BUILD SUCCESS；2026-12-25 18:21:52 结束 |
| 后端直调夹具 | `cd /tmp/server-config-acceptance-001-20261225-182109/backend-harness && mvn -q -Dtest=ServerConfigAcceptanceHarnessTest test` | 退出码 0；10 项，0 失败 / 0 错误 / 0 跳过；2026-12-25 18:39–18:40 |

后端 7 类用例分布：`ServerConfigControllerTest` 23、`ServerConfigControllerSerializationTest` 8、`ServerConfigServiceImplTest` 29、`ServerConfigServiceTransactionTest` 5、`ServerConfigValueValidatorTest` 17、`ServerConfigControlConfigValidatorTest` 14、`ServerConfigRequestParserTest` 15。

### 3.5 历史材料复用

| 材料 | 来源版本/时间 | 复用范围与理由 |
|---|---|---|
| [开发库迁移执行报告](../SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md) | 2026-12-24，执行提交 `30507d63b1e262f768d0316bfffdf5c2c4342cd4` 的迁移当次记录 | `SC-RDAC-09`：当次前检、CTAS 备份、执行与提交后即时核验是判断“迁移前后七项值不变、003 改 500”的唯一可靠时点证据；负责人后续保存过配置，当前值不能倒推迁移差异。本轮另以开发库只读元数据独立补充结构/分类/选项/计数核对 |
| [后端 R1 报告](../SERVER-CONFIG-REDESIGN-BACKEND-001-R1/REPORT.md) | 2026-12-24，工作基准 `828c3f76` | 用于对照后端 7 类定向测试范围；本轮仍重新执行命令取得当前版本结果，未仅引用历史总数 |
| [视觉 R2 报告](../SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2/REPORT.md) | 2026-12-25，代码基准 `a4abb9c6` | `SC-RDAC-03`：复用 §4.3 容器断点与横向溢出、§4.4 长内容/超长分类名/窄容器隔离样例（18 项 5 类合成数据）。复用理由：R3 仅改确认弹窗与主按钮样式，未改分类导航与配置行布局；当前版本另以现场测量复核 960/640 两侧、吸底栏与末行 |
| [视觉 R3 报告](../SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3/REPORT.md) | 2026-12-25，代码基准 `a4abb9c6`（当前最后代码改动） | `SC-RDAC-24`：复用 §5 中普通加载失败/保存失败/保存成功重载失败及重试加载次按钮与加载态的隔离记录；本轮仍以当前版本隔离探针重复验证请求次数、编辑保留与锁定 |
| 负责人 P01～P13 视觉人工确认 | 2026-12-25 | 按提示词不再逐图要求负责人确认；仅有视觉人工结论复用，不用作任何保存/异常/数据库操作的替代证据 |

<a id="writes"></a>

### 3.6 实际写入情况

| 对象 | 本轮实际操作 | 说明 |
|---|---|---|
| 开发 Oracle | 仅 `SELECT` 数据字典与 `CDC_SERVER_CONFIG` / `CDC_SERVER_CONFIG_CATEGORY` 元数据、分类、计数与 JSON 选项定义；未读取 `CONFIG_VALUE`；未执行 INSERT/UPDATE/DELETE/MERGE/DDL | 无数据库写入，无审批事项；未访问 CTAS 备份表或任何私有备份位置 |
| 真实页面与后端 | 页面只读查询 1 次 GET，直连与代理探测各 1 次 GET；0 次 POST；未向真实保存地址提交 | 本地编辑均在撤销后恢复；未持久化任何修改 |
| 隔离浏览器 | 仅本地拦截响应；0 次真实后端请求 | 合成响应与模拟网络失败不等同现场持久化 |
| 后端直调夹具 | MockMvc + mock Mapper；0 次真实数据库/外部连接 | 事务管理器为模拟，非真实 Oracle 事务 |
| Kafka / ZooKeeper | 未访问 | 未消费消息、未写位点、未改节点 |
| 代码/服务 | 无业务代码改动；服务未启停 | 既有前后端进程继续运行 |
| Git | 未 `add` / `commit` / `push` | 仅本地修改验收文档与新增执行报告 |

<a id="sc-rdac-01"></a>

## 4. 逐项验收记录

> 约定：以下页面数据除标注“现场”外均为合成夹具；测试中的数字、开关状态与配置值不代表开发库真实配置。以下“锚点”均指向本报告具体用例或仓库内测试/报告。

### SC-RDAC-01 零个/多个/唯一空中心端 — PASS

- **来源**：隔离浏览器（合成 `GET /api/server-config` 响应）+ 现有前端单测。
- **前置**：独立浏览器上下文已封闭业务网络；分别注入零个中心端（40210）、多个中心端（40211）、唯一中心端但零配置项（200 空页）。
- **步骤**：从原侧栏菜单点击“中心端配置”进入 `/config/server`；读取页面状态、摘要、导航、行、保存/撤销按钮；不执行保存。
- **预期**：分别显示未注册、多中心端、暂无配置项；均不可保存；不误报控件故障。
- **实测矩阵**：

| 子例 | 页面文案 | 摘要/导航/配置行 | 保存/撤销 | 是否误报定义错误 |
|---|---|---|---|---|
| 零个中心端 | `中心端尚未注册`；说明提示先启动 sync-server 后再查看 | 0 / 0 / 0 | 无保存按钮、无撤销按钮 | 否；`definition-error-page` 0 |
| 多个中心端 | `检测到多个中心端`；提示仅支持唯一中心端 | 0 / 0 / 0 | 无保存按钮、无撤销按钮 | 否；`definition-error-page` 0 |
| 唯一但空配置 | 摘要“中心端参数配置”、`中心端 IDServer001`、`共 0 项`、`可编辑 0 项`、`只读 0 项`、`暂无配置项` | 摘要 1；导航 0；配置行 0 | “保存全部”禁用；“撤销修改”禁用 | 否；`definition-error-page` 0 |

- **请求摘要**：每个子例均只发生 1 次模拟 `GET /api/server-config`，0 次 POST；应用外壳的 1 次 `/api/data-sources` 未匹配请求被本地拦截拒绝并记录，未转发。
- **单元测试证据**：[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “中心端未注册（40210）展示独立阻断页且无操作按钮”“多个中心端（40211）展示独立阻断页”“正常空配置保留摘要与暂无配置项，不显示空分类，保存与撤销禁用”。
- **结论**：PASS。

<a id="sc-rdac-02"></a>

### SC-RDAC-02 初始化样例首次加载与导航 — PASS

- **来源**：现场真实页面（新浏览器会话）+ 现场直连/代理只读探测。
- **前置**：既有前后端运行中（PID 28870 / 29195），开发库处于迁移后状态；新增独立浏览器 profile。
- **步骤**：新会话直接打开 `http://192.168.174.70:5173/config/server`；记录初始网络请求；读取摘要、导航与四组内容并逐组切换；另分别直连 `8080`、经 `5173` 代理请求只读接口并计数。
- **预期**：首次仅一次查询；标题“中心端参数配置”；Server001、共 8、可编辑 6、只读 2；四组各 2 项；默认 Kafka；空 OTHER 隐藏。
- **实测**：
  - 初始请求：全部 48 个请求中 API 仅 `GET /api/server-config` 1 次、HTTP 200；POST 0 次。
  - 摘要：标题 `中心端参数配置`；`中心端 IDServer001`、`共 8 项`、`可编辑 6 项`、`只读 2 项`；Server001 仅出现 1 处。
  - 导航 4 组、默认激活 `Kafka 通道配置`、无“其他配置”组（`hasOtherGroup=false`）；组计数均为“2 项”（aria“共 2 项”）。
  - 各组行：Kafka 001/002（只读、原始值）；快照与写入性能 003（INTEGER）、008（CHECKBOX，3 个选项）；数据存储与删除策略 004（RADIO，3 个选项）、005（RADIO，2 个选项）；表结构自动化 006/007（SWITCH）。每组 2 行、摘要 8 项、可编辑 6/只读 2 一致。
  - 侧栏宽度 220px，无可折叠按钮；页面无“查看变更明细/恢复默认/复制/搜索/分页/自动刷新”等额外操作。
  - 直连探测：HTTP 200、业务码 200、8 项/5 分类；代理探测：HTTP 200、业务码 200、8 项/5 分类。两次独立只读探测未记录配置原值。
- **测试方法**：现场真实浏览器 CDP 测量 + `curl --noproxy '*'` 只读探测；另与前端单测“首次加载只发一次 GET…”交叉一致。
- **证据**：本轮现场探测记录与直连/代理只读探测计数；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) 首次加载与摘要相关用例。
- **结论**：PASS。

<a id="sc-rdac-03"></a>

### SC-RDAC-03 固定菜单、断点、同组标题与吸底栏 — PASS

- **来源**：现场真实页面（当前版本测量）+ 历史复核视觉 R2 §4.3～4.4（长内容隔离样例）。
- **前置**：固定 220px 系统侧栏；无折叠入口；当前页面四组 2 项；隔离合成 18 项 5 类样例来自 R2。
- **步骤**：在 1920、1366、1268、1252、1024、948、932 视口测量容器宽度与 960/640 断点两侧；依次切换四组比较导航与表头名称/颜色；测量吸底栏与最后一行位置、横向溢出；长内容复用 R2 隔离样例（1920 与 700 窄容器）。
- **预期**：导航与表头同名同色系；右侧仅当前组；窄屏上下排列；吸底栏不遮挡菜单或末项；无额外操作；仅“折叠操作”记不适用。
- **实测布局矩阵**（固定侧栏均为 220px；各视口 `panelCount=1`、`activeNavCount=1`、末行均不被遮挡）：

| 视口 | 容器宽 | 相对 960 | 相对 640 | 工作区列 | 导航形态 | 吸底栏实测 | 末行不被遮挡 |
|---|---|---|---|---|---|---|---|
| 1920 | 1620 | >960 | >640 | `280px 1320px` | sticky，纵向不换行 | sticky bottom 0，高 60，白底 | 是 |
| 1366 | 1066 | >960 | >640 | `280px 766px` | sticky 纵向 | 高 60 | 是 |
| 1268 | 968 | >960 | >640 | `280px 668px` | sticky 纵向 | 高 60 | 是 |
| 1252 | 952 | ≤960 | >640 | 单列 `952px` | static，横向换行 | 高 60 | 是 |
| 1024 | 724 | ≤960 | >640 | 单列 `724px` | static，横向换行 | 高 60 | 是 |
| 948 | 648 | ≤960 | >640 | 单列 `648px` | static，横向换行；行内边距 `18px 24px` | 高 60，`12px 24px` | 是 |
| 932 | 632 | ≤960 | ≤640 | 单列 `632px` | static，横向换行；行内边距 `16px` | 高 87.8，`12px 16px`，左侧 `flex-basis:100%`，动作区宽 600 | 是 |

- **分组标题一致性**：四组均满足导航激活名与分类标题同名、文字颜色一致，分类表头背景均为 `rgb(230, 236, 243)`，色条分别为 `#2563eb`、`#d97706`、`#4f46e5`、`#059669`；右侧仅渲染 1 个当前组面板。
- **长内容与窄容器复核**：R2 §4.4 隔离样例中，长分类名在 1920 为 4 行、700 窄容器为 2 行，编辑前后行数/位置稳定；700×768 下末行 bottom 623.22 ≤ 吸底栏 top 644.22，页面/内容区无横向溢出（700=700、465=465）。R2 §4.3 另记录 968/952/648/632/724/400 容器宽均无横向溢出。
- **折叠操作**：当前页面无折叠按钮或可折叠入口（`sidebarButtonCount=0`、`collapse=0`）；按批准口径仅该项操作记不适用，其余预期均已实测。
- **测试方法/请求摘要**：现场真实浏览器 CDP 视口测量与样式/DOM 断言；长内容隔离样例复用 R2 报告记录。页面只读检查，保存请求 0 次。
- **证据**：[视觉 R2 报告](../SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R2/REPORT.md) §4.2～4.4；本轮真实页面 CDP 测量。
- **结论**：PASS。

<a id="sc-rdac-04"></a>

### SC-RDAC-04 乱序分类/项目排序、同序与空序、重复 Key — PASS

- **来源**：隔离前端测试（jsdom + mock fetch，合成乱序数据）+ 现有分组排序单测。
- **前置**：合成分类与项目乱序数据；无真实后端。
- **步骤**：以同 `sortNo` 分类、空 `sortNo` 项目、字符串主键（`1/10/2/20`、`a/b/c`）、重复 Key 与特殊主键（`constructor`/`toString`/`__proto__`/`007`/`7`）构造响应，加载后核对实际渲染顺序、数量与跨组独立编辑。
- **预期**：分类按排序和分类 ID，组内按排序及字符串主键，空序最后，按记录完整展示。
- **实测矩阵**：

| 子例 | 输入 | 实际输出 | 结论 |
|---|---|---|---|
| 分类排序 | `B(1)`、`A(1)`、`C(0)`；另 `B(1)`、`A(1)`、`C(0)` | 渲染顺序 `C 组 → A 组 → B 组`；同序按分类 ID 字符串升序 | 符合 |
| 组内排序/空序/字符串主键 | A 组项目 `sortNo=null(id 20)`、`5(id 2)`、`5(id 10)`、`1(id 1)` | 渲染 `A-1 → A-10 → A-2 → A-null`；字符串主键 `10 < 2`，空排序最后 | 符合 |
| 分类空序比较器 | `compareNumberNullLast` 同时用于分类与项目排序 | 代码路径与项目空序单测共同覆盖；空值排在非空之后 | 符合 |
| 重复 Key | 两条同 Key 可编辑项 | 2 行均展示，摘要“共 2 项 / 可编辑 2”，不合并计数 | 符合 |
| 特殊主键/前导零 | `constructor`、`toString`、`__proto__`、`007`、`7` | 完整展示，首次 1 次 GET、无脏；可分别编辑、跨组互不影响、错误定位与撤销正常 | 符合 |

- **测试方法/证据**：[configRules.spec.ts](../../../../../frontend/src/views/server-config/configRules.spec.ts) “分类按 sortNo、categoryId 升序…”“分类同 sortNo 按 categoryId 字符串升序”“保留有效新分类，按主键保留重复 Key 与空 Key…”；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “乱序分类与行按批准规则排序…”“按主键保留重复 Key 记录…”“特殊主键、前导零与重复 Key 混合…”。隔离加载请求均为 1 次 GET、0 次写。
- **结论**：PASS。

<a id="sc-rdac-05"></a>

### SC-RDAC-05 空关联、失效关联、显式 OTHER、缺 OTHER 记录、未知 Key — PASS

- **来源**：隔离前端测试（合成响应）。
- **前置**：jsdom + mock fetch 的隔离前端测试，响应全部为合成数据；无真实后端或数据库。
- **步骤**：分别构造 `categoryId=null`、纯空白、失效 `GONE`、显式 `OTHER`、缺少 `OTHER` 分类字典、未知 Key / 旧 008 Key / 不兼容控件 / `editable=false`。
- **预期**：全部归入唯一兜底组或对应有效分类，未知 Key 只读，不能漏项或重复计数。
- **实测矩阵**：

| 子例 | 实际归组/呈现 | 计数与只读 |
|---|---|---|
| 空白/失效关联 | 与显式 OTHER 一起归入唯一 `OTHER` 组；使用显式 OTHER 名称“自定义其他”与排序 88；顺序按组内排序/主键 | 4 项均在唯一 OTHER 组，无丢失/重复 |
| 缺少 OTHER 字典 | 自动补虚拟“其他配置”排序 90；不写回输入分类数组（原分类数不变、项目原 `categoryId` 不变） | 归组唯一，无重复计数 |
| 未知 Key | `monitor-metric-topic-name` 显示只读 raw 值 | 只读 |
| 旧 008 Key | `realtime-insert-batch-enabled-database-types` 降为只读原始值，无复选框 | 只读 |
| 未知/不兼容控件 | `auto-create-table` + `TEXT` 降为只读 | 只读 |
| `editable=false` | 只读 | 只读 |
| 只读项程序化修改 | 向编辑器发送 `update:value` 不进入编辑集 | 不产生脏标记 |

- **证据**：[configRules.spec.ts](../../../../../frontend/src/views/server-config/configRules.spec.ts) “空白和失效关联归入唯一 OTHER，显式 OTHER 优先”“缺少 OTHER 字典时补虚拟‘其他配置’90 且不写回输入”；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “空白和失效关联归唯一 OTHER…”“未知 Key、旧 008 Key、未知控件或不兼容控件、editable=false 均降为只读，不提供文本后门”。合计 1 次 GET、0 POST。
- **请求摘要**：隔离加载请求合计 1 次 GET、0 次 POST；无真实后端访问。
- **结论**：PASS。

<a id="sc-rdac-06"></a>

### SC-RDAC-06 显示兜底、去重、换行/HTML 与悬停完整信息 — PASS

- **来源**：隔离前端测试（合成字段）。
- **前置**：jsdom + mock fetch 的隔离前端测试，名称/说明/Key/值均为合成字段；无真实后端或数据库。
- **步骤**：对名称、说明、Key 分别构造空/纯空白/Unicode 空白、长值、LF、CRLF、字面量 `\n`、HTML/脚本；另构造 Key 有值和空白、只读长值与空值；核对渲染与 Tooltip。
- **预期**：按名称、说明、Key、占位顺序回退，不重复或留空行；换行折行正确；文本不执行；悬停可读完整 Key 或只读值。
- **实测矩阵**：

| 子例 | 实际结果 |
|---|---|
| 四级兜底 | 标题依次按 `configName → configDesc → configKey → 未定义配置项`；Unicode 空白/全角空白视为空；原文保留前后普通空格；说明为空或与标题相同不渲染说明行，无重复/空行 |
| 长值/空值 | 只读 120 字符长值完整保留在等宽胶囊中，可经 Tooltip 读取全文；空值显示“（空值）”；样式契约含 `white-space: pre-wrap`、`overflow-wrap: anywhere`、`word-break: break-word`，不截断省略 |
| LF/CRLF/字面量 `\n` | 标题与说明保留 `\n`、`\r\n` 及字面量 `\n`；不误拆 |
| HTML/脚本 | `<b>`、`<br>`、`<script>` 等按纯文本渲染，DOM 无对应可执行元素，HTML 转义输出；只读值同样不生成脚本 |
| Key Tooltip | Key 有值时显示信息图标，Tooltip 精确为 `配置Key：{key}`，触发 `hover/focus`；空白 Key 不显示图标；正常行不展示主键 |
| 换行折行 | 视觉契约测试覆盖只读值框 400px 上限与换行、卡片说明 `white-space: pre-wrap` 与自动换行，无截断/省略 |

- **证据**：[configRules.spec.ts](../../../../../frontend/src/views/server-config/configRules.spec.ts) 标题/说明兜底用例；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “标题按 configName → configDesc → configKey → 未定义配置项回退…”“标题与说明保留 LF/CRLF 与字面量 \n…”“Key 有值才显示信息图标…”“只读 TEXT 长值等宽胶囊…”“只读值含 HTML/脚本…”及视觉 P06/P07 契约测试。隔离加载 1 次 GET、0 POST。
- **请求摘要**：隔离加载请求 1 次 GET、0 次 POST；无真实后端访问。
- **结论**：PASS。

<a id="sc-rdac-07"></a>

### SC-RDAC-07 现场跨组修改、切换第三组与全局撤销 — PASS

- **来源**：现场真实浏览器（只读，编辑后撤销）。
- **前置**：四组各 2 项的现场页面；未发送保存。
- **步骤**：在 DDL 组改 2 项、在存储组改 1 项，切到第三组 Kafka；观察导航/分组/全局计数、弹窗与请求；修改前后测量导航行高与名称区域；最后全局撤销。
- **预期**：无切换请求和弹窗；标记与分组及全局计数正确；撤销恢复全部；按钮禁用。
- **实测**：
  - 初始：底栏“暂无未保存的修改”，无未保存徽标、0 脏行，撤销/保存禁用；可见弹窗/遮罩 0（关闭后的 `.el-overlay` 节点为 `display:none`、0×0 的隐藏容器，不构成可见弹窗）。
  - DDL 组改 2 项：导航徽标“2”（aria“2 项未保存”）、组头“2 项未保存”、摘要“2 项未保存”、底栏“有 2 项配置未保存”、DDL 脏行 2。
  - 存储组改 1 项：该组导航徽标“1”（aria“1 项未保存”）、组头“1 项未保存”、摘要“3 项未保存”、底栏“有 3 项配置未保存”、存储脏行 1。
  - 切到第三组 Kafka：该组无脏标记/组头无脏文本，其他两组徽标保留（1 与 2）；摘要“3 项未保存”、底栏“有 3 项配置未保存”；切换期间请求 0、弹窗 0、消息 0。
  - 布局：四个导航项高度均 44px 未变，名称区域位置未变，脏徽标 20×20 位于 20px 槽内，槽宽均 20；无布局位移。
  - 撤销：状态恢复“暂无未保存的修改”，脏徽标 0、脏行 0，撤销/保存重新禁用，弹窗 0；DDL/存储编辑值均恢复（以修改前状态为基准比对为 true）；撤销期间请求 0。
- **证据**：本轮现场 CDP 探测（18:28）；与前端单测“两个分类共改三项并切换分组…”及 R2 导航槽位结论交叉一致。
- **测试方法/请求摘要**：现场真实浏览器 CDP 只读交互、DOM/样式测量与网络计数；仅本地编辑后全局撤销，未发送保存（0 POST）。
- **结论**：PASS。

<a id="sc-rdac-08"></a>

### SC-RDAC-08 取消确认、双击确认、一次 POST 与请求体边界 — PASS

- **来源**：隔离浏览器（浏览器侧拦截合成 GET/POST）。
- **前置**：合成页面含 001 开关与 003 整数；先在两组各改 1 项；POST 模拟延迟以检验双击。
- **步骤**：点击“保存全部”打开确认框；核对明细并取消；再次打开后快速双击“确认保存”；核对请求次数、请求体键、编辑保留与最终状态。
- **预期**：仅保存全部打开明细；取消保留修改；确认仅一次 POST；仅提交变更 ID 与新值。
- **实测**：
  - 编辑后摘要“2 项未保存”、底栏“有 2 项配置未保存”，撤销/保存可用，003 输入为 `150`。
  - 确认框提示“即将保存以下 2 项配置修改，请核对变更内容。”；变更行 2，名称“自动建表开关”“快照批次大小”，原值 `false`/`300`，新值 `true`/`150`。
  - 打开/取消确认框前后请求均为：GET 1、POST 0；取消后摘要仍“2 项未保存”、003 仍 `150`、撤销/保存仍可用。
  - 双击确认：保存期间确认按钮禁用；第一次点击触发保存；观察到成功后重载；稳定后 POST 仅 1 次。
  - POST 载荷：顶层仅 `items`；共 2 项，每项键仅为 `idServerConfig` 与 `configValue`：`001=true`、`003=150`（属合成值）。
  - 最终：摘要无脏、底栏“暂无未保存的修改”、脏行 0、撤销/保存禁用，当前组保留在“快照与写入性能”；全部请求 GET 2、POST 1、其他 API 0。
- **证据**：本轮隔离探针场景 08；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “仅保存全部打开明细…取消保留编辑”“跨组改动确认保存仅提交变更的 ID 与规范值…”“确认时锁定、显示保存中…、防双击与关闭”。
- **测试方法/请求摘要**：隔离浏览器 CDP `Fetch` 拦截并合成 GET/POST，逐次计数与核对请求体；保存仅命中本地拦截，不向真实保存地址提交（最终 GET 2、POST 1、其他 API 0）。
- **结论**：PASS。

<a id="sc-rdac-09"></a>

### SC-RDAC-09 开发库迁移当次证据与当前结构核对 — PASS

- **来源**：历史复核（迁移报告 §2～§5）+ 现场只读开发库元数据。
- **前置**：迁移执行于 2026-12-24，执行提交 `30507d63b1e262f768d0316bfffdf5c2c4342cd4`；本轮连接同一开发 Oracle `CDC` schema，只读查询数据字典、分类、计数与 JSON 选项定义，不读取配置值；负责人后来在页面保存过配置，故当前值不用于倒推迁移差异。
- **步骤**：复核迁移报告 §3～§5（前检、CTAS、STEP0～STEP6、独立后检）；再以只读 SQL 核对当前表/列/约束/索引/注释、分类、行数、编辑标志、控件类型、JSON 有效性与选项定义。
- **预期**：新增一表五字段；无选项表和 JSON 约束；五类八项及三组八个选项匹配 §21；原键、主键、归属和编辑标志不变；仅开发库经单独批准的 003 越界值修正为 500，其余七项值迁移前后不变。
- **实测矩阵**：

| 核对项 | 迁移报告当次（2026-12-24） | 本轮开发库只读核对（2026-12-25） |
|---|---|---|
| 新增对象 | STEP1 创建分类表；STEP2 新增五列；STEP3 九条注释；STEP4 单事务初始化与 003 修正；STEP5 显式提交；STEP6 提交后核对；独立后检通过 | 存在 `CDC_SERVER_CONFIG_CATEGORY`（3 列）与 `CDC_SERVER_CONFIG` 五列；九条注释存在；仅主键索引；无额外 CHECK/JSON 约束；`OPTION_LIKE_TABLE_COUNT=0` |
| 五类 | STEP4/后检：5 类，ID 去重 5，OTHER 0 | 5 行：`KAFKA(10)`、`PERFORMANCE(20)`、`STORAGE(30)`、`DDL(40)`、`OTHER(90)`，名称字节长度合规 |
| 八项与分类分布 | 8 行，8 个不同主键；KAFKA 2、PERFORMANCE 2、STORAGE 2、DDL 2 | 8 行、8 个不同 ID、全部归属 Server001、8 行均为有效分类；`configCount` 一致 |
| 原键/归属/编辑标志 | 前检：唯一中心端 Server001、8 行 8 个不同键、无重复/孤立；后检：8 行有有效分类；可编辑 0 共 2、1 共 6；主键与归属未变 | 8 行 Server001；8 个不同主键；`editable=0` 2 行、`editable=1` 6 行；8 个不同配置键与迁移前一致；008 使用新键（旧键 0 行） |
| 控件类型 | 后检：`CONTROL_CONFIG` 非空 3、空 5、无效 JSON 0、长度违规 0，共 8 个选项 | 控件类型：001 TEXT、002 TEXT、003 INTEGER、004 RADIO、005 RADIO、006 SWITCH、007 SWITCH、008 CHECKBOX；非空控件 JSON 3 行且 `IS JSON` 有效 3 行；空 5 行 |
| 三组八个选项 | 后检统计 8 个选项 | JSON_TABLE 展开 8 个：004 为 NONE/PLAIN/COMPRESS（COMPRESS 推荐 success）；005 为 DELETE/DELETE_FLAG（DELETE_FLAG 慎用 warning）；008 为 doris/oracle/mysql；标签、说明、标签类型与 §21 样例一致 |
| 003 与其余七值 | 前检 003 为越界整数；STEP4 单独批准修正为 500；后检 `VALUE_IS_500=1`；与 CTAS 备份比对：除 003 外的其余七项值及全部非目标字段不一致行数 0；备份中 003 保留原值 | 不读取当前配置值；不据此倒推迁移差异。当前 003 控件类型/结构正常。迁移当次差值证据采用报告 §5 的提交后立即比对 |
| 字段空值/长度 | 后检：`CONFIG_NAME`/`CONFIG_DESC`/`CONTROL_TYPE` 无空白或长度违规；`SORT_NO` 空值 0；分类名称非空且长度合规 | 8 行 `CONFIG_NAME`/`CONFIG_DESC`/`CONTROL_TYPE` 空白行 0；`SORT_NO` 空值 0；`CONTROL_CONFIG` 空 5、非空 3 |

- **说明**：CTAS 备份表保留及私有备份约束见[迁移报告 §3、§5、§6](../SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)；本报告不复述备份位置或配置值。外部 `sync-server` 兼容性仍属未核实范围。
- **测试方法**：阅读迁移报告与批准脚本哈希；`sqlplus` 只读 SQL（开发 Oracle，`CDC` schema；只输出元数据、计数、分类与选项定义）。
- **请求摘要**：仅只读 `SELECT`/数据字典查询与 JSON 选项展开，无 INSERT/UPDATE/DELETE/DDL，无保存请求，未访问备份表或私有备份位置。
- **结论**：PASS。

<a id="sc-rdac-10"></a>

### SC-RDAC-10 额外元数据、只读/非归属记录与批内失败回滚 — PASS

- **来源**：仓库外后端夹具直调 + 现有后端事务/服务/控制器测试 + 前端失败保留测试。
- **前置**：MockMvc 使用真实控制器/解析器/服务/校验器；Mapper 为 mock；无真实 Oracle。
- **步骤**：分别向 `POST /api/server-config/save` 提交额外展示字段、顶层额外字段、只读记录、其他中心端记录、不存在记录、以及“首项合法 + 第二项只读/失败”的批量请求；核对业务码、mock 更新次数与事务测试的回滚事件；前端保存失败时保留编辑。
- **预期**：不能写入展示字段；非法项拒绝；整批失败无部分更新；编辑保留。
- **实测矩阵**：

| 子例 | 直调/测试结果 |
|---|---|
| 项目级额外元数据 | `configName`/`categoryId`/`sortNo`/`controlType`/`controlConfig`/`editable` 等以项目额外字段提交 → 40227；无 update |
| 顶层额外字段 | 顶层含 `serverId` 等额外字段 → 40227；既有控制器测试覆盖顶层/项目/展示字段额外字段 40227 |
| 只读记录 | id 002（`IS_EDITABLE=0`）→ 40421；无 update |
| 非归属记录 | id 003 归属 Server002 → 40423；无 update |
| 不存在记录 | id 999 → 40420；无 update |
| 批内第二项只读 | `[001 合法, 002 只读]` → 40421；mock 上首项 update 被调用 1 次、第二项未更新；整批回滚由事务测试证明 |
| 批内第二项校验失败/影响 0 行/DB 异常 | `ServerConfigServiceTransactionTest`：先 update 后第二项失败（格式错误、0 行、模拟 DB 异常）均记录 `begin → update… → rollback`，commit 0、rollback 1 |
| 前端编辑保留 | 隔离场景 24-B：保存网络失败显示“保存失败：Network Error”，1 次 POST 后编辑与未保存状态保留；单测覆盖业务失败/网络失败均保留编辑并可重试 |

- **重要边界**：上述回滚是在 **Spring 事务代理 + 模拟事务管理器（`RecordingTransactionManager`）** 与 mock Mapper 上验证的，属于隔离模拟；本轮未向真实 Oracle 提交写入，也未执行真实数据库事务回滚验证。
- **证据**：仓库外夹具 `item10_forgedReadonlyBelongingAndBatchFailure`；[ServerConfigServiceTransactionTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceTransactionTest.java) `save_laterItemValidationFailure_rollsBackAfterEarlierUpdate`、`save_laterItemZeroRows_rollsBackWholeBatch`、`save_laterItemDbException_rollsBackAndWrapsInto50030`、`save_readonlyFailure_rollsBackWithoutAnyUpdate`；[ServerConfigControllerTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/controller/ServerConfigControllerTest.java) 额外字段 40227 用例；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) 保存失败保留编辑用例。
- **结论**：PASS（隔离范围；真实 Oracle 事务未验证边界已披露）。

<a id="sc-rdac-11"></a>

### SC-RDAC-11 开关文字/小写布尔、受限只读与未知 Key — PASS

- **来源**：现场真实页面（开关与撤销）+ 隔离后端直调 + 隔离浏览器 + 前端测试。
- **前置**：现场页面四组 2 项（只读交互后撤销）；仓库外后端夹具为真实控制器/解析器/服务/校验路径 + mock Mapper；隔离浏览器使用合成响应；无真实数据库写入。
- **步骤**：现场切换 006/007 然后撤销；后端直调合法布尔/非法布尔/只读/不兼容/未知 Key/旧 Key/伪造展示字段；前端检查只读与未知 Key 展示。
- **预期**：开关文字正确且保存小写布尔值；受限项只读；不能靠修改展示字段开放未知 Key。
- **实测矩阵**：

| 子例 | 结果 |
|---|---|
| 开关文字/状态 | 前端单测显示“已开启/已关闭”；非法布尔显示“未确定”并保留原值可修正；现场切换 006/007 产生变更、撤销后恢复原状态（不记录真实值） |
| 小写布尔保存 | 隔离浏览器 POST 合成载荷为小写 `true`；后端直调 `" false "`（带空格）→ 200 并规范化为 `false` 更新 |
| 非法布尔 | `"TRUE"` → 40226，不更新 |
| 只读标志 | id 002（只读）提交 → 40421，不更新 |
| 不兼容控件 | id 008 以不兼容控件定义提交 → 40421，不更新 |
| 未知 Key | id 009（未知 Key）→ 40422，不更新 |
| 旧 008 Key | id 010（旧 Key）→ 40422，不更新 |
| 伪造展示元数据 | 项目额外 `configKey`/`editable` 等 → 40227，不更新 |
| 前端只读/未知 Key | 未知 Key、旧 008 Key、未知/不兼容控件、`editable=false` 均只读，无文本编辑后门；程序化 `update:value` 不产生脏 |

- **证据**：仓库外夹具 `item11_switchNormalizationAndRestrictedRecords`；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) 开关与“未知 Key、旧 008 Key…”用例；[configRules.spec.ts](../../../../../frontend/src/views/server-config/configRules.spec.ts) 布尔/未知 Key 用例；本轮现场 07/16 与隔离 08/24。
- **请求摘要**：现场仅本地切换并撤销，0 次保存；后端夹具直调保存均命中内存 mock（非法例 update 0 次）；隔离载荷查询与保存仅命中浏览器本地拦截。
- **结论**：PASS。

<a id="sc-rdac-12"></a>

### SC-RDAC-12 003 手输边界、步进与隔离保存 — PASS

- **来源**：隔离浏览器（合成 003 初始值 `300`）+ 仓库外后端夹具 + 前端测试。
- **前置**：隔离浏览器封闭业务网络并合成 GET/POST 响应；仓库外后端夹具为真实解析/控制器/服务/校验路径 + mock Mapper；无真实数据库连接或写入。
- **步骤**：隔离页面依次点击步进、手输 150/100/500/399、验证边界按钮禁用；保存并核对载荷与重载；后端直调 100/150/399/500。
- **预期**：含两端及非整百整数均可保存；步进 100；无自动覆盖。
- **实测矩阵**：

| 操作 | 页面结果 |
|---|---|
| 初始 `300` | 值 `300`，无脏；加减可用 |
| 点击加 | `400`，摘要“1 项未保存” |
| 点击减 | `300`，回到原值，脏清除 |
| 手输 `150` | 原记录：值 `150`，加可用、减可用，脏“1 项未保存”；2026-12-28 R1 复测更正：值 `150`，加可用、**减禁用**，脏“1 项未保存”（见 [R1 报告 SC-RDAC-12](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1/REPORT.md#sc-rdac-12)） |
| 从 150 加 → 250 → 减 → 150 | 步进 100，值随步进变化，脏保持 |
| 手输 `100` | 接受，减少按钮禁用，脏保持 |
| 手输 `500` | 接受，增加按钮禁用，脏保持 |
| 手输 `399` | 接受，加减均可用，未吸附到整百 |
| 最终 `150` 保存 | 确认框新值 `150`；POST 载荷 `{"items":[{"idServerConfig":"003","configValue":"150"}]}`；重载后值 `150`、无脏、底栏“暂无未保存的修改”；GET 2、POST 1、其他 API 0 |

- **后端直调**：`100`、`150`、`399`、`500` 均 200；捕获 4 次更新值精确等于规范值，SQL 仅设置 `CONFIG_VALUE`，无自动覆盖/舍入/截断。
- **前端单测**：手输 100/150/399/500 有效、失焦不改写、保存规范值；步进 100 与边界禁用；500 增加禁用、非法原值 10000 保留可修不自动替换。
- **请求摘要**：隔离最终保存 GET 2、POST 1（均本地拦截合成响应）；后端直调 4 次合法保存仅捕获 mock 更新，无真实数据库连接。
- **证据**：隔离探针场景 12；后端夹具 `item13_integerDirectPostRejectMatrix_andValidBoundary` 的合法边界子例；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) 整数步进/手输/边界禁用与保存规范值用例。
- **结论**：PASS。

<a id="sc-rdac-13"></a>

### SC-RDAC-13 003 非法值前后端逐例拒绝 — PASS

- **来源**：前端隔离单测 + 仓库外后端直调夹具。
- **前置**：前端为 jsdom + mock fetch 隔离单测（合成 003）；后端夹具使用真实请求解析/控制器/服务/校验路径 + mock Mapper，无真实 Oracle 或外部连接。
- **步骤**：逐例在前端输入/规则校验与后端直调保存中提交非法值，核对页面报错/保存禁用、业务码与 mock `update` 次数。
- **预期**：均拒绝，不舍入、不截断，失败不产生更新。
- **实测矩阵**：

| 输入 | 前端页面 | 后端直调 |
|---|---|---|
| `99` | 保留原文、提示“当前值无效”、导航错误、全局计数 1、保存禁用 | 40226，无更新 |
| `501` | 同上 | 40226，无更新 |
| `10000` | 同上；不自动替换 500 | 40226，无更新 |
| `100.5` | 同上 | 40226，无更新 |
| `1e2` | 同上 | 40226，无更新 |
| `+100` | 同上 | 40226，无更新 |
| 负数（前端 `-100`；后端 `-5`） | `-100`：保留原文、报错、保存禁用 | `-5`：40226，无更新 |
| 空值（`""` / 纯空白 / 缺失或 null） | 前端 `""`/`abc` 保留、报错、保存禁用；规则层空/纯空白为 `VALUE_EMPTY` | `""`/`"   "`/缺失/`null` → 40224，无更新 |
| 修正 `399` | 报错清除、全局错误消失、保存启用 | 合法 200，更新为 `399` |

- **补充**：前端规则单测同时拒绝 `0`、超长数字串、`abc`；后端夹具对上述每个非法例验证 mock `update` 从未调用，合法边界例验证精确规范值更新。前端非法输入不被截断/舍入/自动填 500。
- **证据**：本轮后端夹具 `item13_integerDirectPostRejectMatrix_andValidBoundary`；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “非法输入保留原文、行内报错并阻止保存…”；[configRules.spec.ts](../../../../../frontend/src/views/server-config/configRules.spec.ts) “snapshotBatchSize 拒绝越界、小数、指数、符号、空白和非安全整数”。
- **测试方法/请求摘要**：前端 jsdom 输入校验；后端 MockMvc 直调 `POST /api/server-config/save`（内存 mock，非法例 `update` 0 次）；无真实保存地址提交。
- **结论**：PASS。

<a id="sc-rdac-14"></a>

### SC-RDAC-14 008 新旧 Key、最后一项与非法直交 — PASS

- **来源**：隔离浏览器（合成数据）+ 仓库外后端直调 + 前端测试。
- **前置**：隔离浏览器封闭业务网络并合成 008 新 Key 与 009 旧 Key 响应；仓库外后端夹具使用真实路径 + mock Mapper；无真实数据。
- **步骤**：同时提供 008 新 Key CHECKBOX 与 009 旧 Key；对比渲染；尝试取消最后一项；后端直调空值、未知类型与旧 Key。
- **预期**：仅实际 Key 支持编辑；最后一项保留；非法提交拒绝；不提示默认 Doris。
- **实测矩阵**：

| 子例 | 结果 |
|---|---|
| 008 新 Key | 渲染 3 个复选框选项（合成值 `doris` 时仅对应项勾选），无原始值胶囊；无“默认/Doris 默认”提示；初始无脏、保存禁用 |
| 旧 Key 行 | 渲染只读原始值胶囊、只读标签；无选项网格、无复选框 |
| 尝试取消最后一项 | 已选 1 项时点击该项：保持选中，不产生修改/脏、保存仍禁用；就地提示“至少选择一种”（另由场景 15 在多选减到仅 1 项后验证同一行为） |
| 后端空值 | 008 `""` / `"   "` → 40224，无更新 |
| 后端未知类型 | `doris,mongodb`、`doris,`、`postgres` → 40226，无更新 |
| 后端旧 Key | 009 旧键 → 40422，无更新 |
| 后端合法组合 | `" MYSQL , Oracle "` → 200，规范化为 `"oracle,mysql"` 后更新 |

- **前端补充**：单测覆盖空值不预选、不提示 Doris、多选独立、最后一项保持与提示；前端规则 `008 仅识别新 Key` 拒绝旧 Key。
- **证据**：隔离探针场景 14（及 15）；后端夹具 `item14_newAndOldKeyDirectPost`；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “008 CHECKBOX 按 options 顺序展示 3 个选项，空值不代选不提示 Doris…”“008 取消最后一项维持选中并就地提示至少选择一种…”。
- **请求摘要**：隔离页面加载 1 次 GET、0 次 POST（本地拦截合成响应）；后端直调保存均命中内存 mock，无真实数据库连接。
- **结论**：PASS。

<a id="sc-rdac-15"></a>

### SC-RDAC-15 008 JSON 顺序、点击顺序、等价集合与固定顺序 — PASS

- **来源**：隔离浏览器（合成乱序选项）+ 前端规则测试。
- **前置**：隔离浏览器封闭业务网络，合成倒序 options JSON 与当前值 `" MYSQL , Doris , doris , ORACLE "`；无真实数据。
- **步骤**：注入倒序选项 JSON（`mysql, oracle, doris`）与合成值 `" MYSQL , Doris , doris , ORACLE "`；依次切换等价集合、减到仅剩一项再点最后一项、按 oracle→doris 顺序勾选后保存。
- **预期**：按 JSON 顺序展示；保存按业务固定顺序小写去重；等价集合不算修改。
- **实测**：

| 阶段 | 实际结果 |
|---|---|
| 初始渲染 | 选项显示顺序 `mysql → oracle → doris`（JSON 顺序）；三项均选中；无脏、保存禁用、底栏“暂无未保存的修改” |
| 取消 mysql | mysql 未选中，oracle/doris 选中；脏“1 项未保存”、底栏“有 1 项配置未保存”、保存启用 |
| 重新勾选 mysql | 回到等价集合，脏清除、保存禁用（等价集合不算修改） |
| 依次取消 mysql、doris | 仅 oracle 选中；脏“1 项未保存” |
| 尝试取消最后一项 oracle | 保持 oracle 选中；就地提示“至少选择一种”；无新修改 |
| 点击顺序 oracle→doris | 选中 oracle+doris；脏“1 项未保存” |
| 确认弹窗新值 | `doris,oracle`（业务固定顺序子序列） |
| POST 载荷 | `{"items":[{"idServerConfig":"008","configValue":"doris,oracle"}]}` |
| 保存重载后 | oracle/doris 选中、无脏、保存禁用；GET 2、POST 1、其他 API 0 |

- **规则测试**：`" MYSQL , oracle ,doris "` → `"doris,oracle,mysql"`；`orderDbTypes(['mysql','oracle','doris'])` → `doris,oracle,mysql`；大小写/空格/重复去重；未知 token 保留提示并可修正。
- **证据**：隔离探针场景 15；[configRules.spec.ts](../../../../../frontend/src/views/server-config/configRules.spec.ts) “008 仅识别新 Key，token 去空格转小写去重并按固定顺序输出”“orderDbTypes 按 doris,oracle,mysql 固定相对顺序输出”；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “008 等价集合不算修改…”“008 未知 token 保留提示…”。
- **请求摘要**：隔离场景最终请求 GET 2、POST 1（保存载荷仅合成 008 值），均为本地拦截合成响应，0 次真实后端请求。
- **结论**：PASS。

<a id="sc-rdac-16"></a>

### SC-RDAC-16 004/005/008 整卡、键盘与全部八选项 — PASS

- **来源**：现场真实页面（只读交互，最后撤销）+ 前端选项单测。
- **前置**：现场真实页面（迁移后控件定义元数据）与独立浏览器 profile；仅本地交互，未发送保存。
- **步骤**：逐项点击 004/005/008 整卡、键盘操作单选与复选；核对 8 个选项的标签、说明、标签与警示态；撤销恢复。
- **预期**：单选互斥、多选独立；英文标题同值、中文说明正确；推荐与慎用标签常显；警示态明确。
- **实测矩阵**（现场页面真实控件定义元数据，不记录真实当前值；操作后已撤销）：

| 行 | 选项数与布局 | 选项（标签=英文标题） | 中文说明/标签 | 交互 |
|---|---|---|---|---|
| 004 RADIO | 3 项，三列网格 `418px×3` | NONE / PLAIN / COMPRESS | NONE“不存储原始消息。”；PLAIN“不压缩，直接存储原始文本。”；COMPRESS“压缩后存储，节省存储空间。”，标签“推荐”（success） | 整卡点击有效，状态变化 |
| 005 RADIO | 2 项，两列网格 `631px×2` | DELETE / DELETE_FLAG | DELETE“删除目标表中的对应记录。”；DELETE_FLAG“保留目标表中的对应记录，仅更新删除标志位。删除后重新插入相同数据可能严重影响性能。”，标签“慎用”（warning） | 整卡点击有效且选中卡片应用 caution 类，背景 `rgb(255,251,235)`、边框 `rgb(217,119,6)`、标签可见；键盘 ArrowRight 改变选择 |
| 008 CHECKBOX | 3 项，三列网格 | doris / oracle / mysql | doris“使用 HTTP Stream Load 批量写入数据。”；oracle/mysql“使用 JDBC Batch 批量写入数据。” | 整卡点击有效；键盘 Space 改变选择 |

- **八选项合计**：3 + 2 + 3 = 8；无选项说明与标签错位；无默认 Doris 文案/提示。
- **跨行补充**：单测覆盖 RADIO 按 options 顺序、单选互斥、整卡可点、慎用选中样式；CHECKBOX 多选独立；标签类型白名单（未知降级默认）。撤销后底栏“暂无未保存的修改”、脏徽标 0、脏行 0、保存/撤销禁用。
- **证据**：本轮现场探测（18:28）；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “RADIO 按 options 顺序展示全部选项…”“008 CHECKBOX 按 options 顺序展示 3 个选项…”“选项 tagType 仅白名单映射…”。
- **测试方法/请求摘要**：现场 CDP 整卡点击、键盘操作与 DOM/样式测量，最后全局撤销；本项交互期间无保存请求（0 POST）。
- **结论**：PASS。

<a id="sc-rdac-17"></a>

### SC-RDAC-17 HTML 安全、非法选项加载阻断与后端独立拒绝 — PASS

- **来源**：隔离浏览器（合成 GET/POST）+ 仓库外后端直调。
- **前置**：隔离浏览器封闭业务网络并合成响应；仓库外后端夹具使用真实请求解析/控制器/服务/校验路径 + mock Mapper；无真实数据写入。
- **步骤**：Part A 将卡片描述/标题/原值/选项说明设为 HTML 字面量；Part B 注入含不支持选项的控件定义；后端独立直调非法选项保存与伪造元数据。
- **预期**：文字安全呈现；非法选项触发加载阻断；后端独立拒绝非法保存。
- **实测**：
  - **Part A**：标题显示 `<b>标题</b>`；描述显示 `<script>…</script><img …>` 原文；只读值显示 `<i>原始值</i>`；选项说明显示 `<b>选项说明</b><img …>` 与 `<script>…` 字面量；行内注入元素 0、选项内注入元素 0、页面注入脚本 0；`window.__xss` 未定义；选项说明 `innerHTML` 为转义文本。请求：GET 1、POST 0。
  - **Part B（加载阻断）**：`GET` 返回 40212，错误项 `004`、名称“原始消息存储策略”、原因“第 2 个选项的 value 超出允许值域”；页面为阻断页“中心端配置加载失败”，说明检查 `CONTROL_CONFIG` 字段修复后重新加载；仅“重新加载”按钮；摘要/工作区/导航/配置行/底栏/弹窗/消息均为 0；请求 GET 1、POST 0。
  - **后端直调**：`GET` 遇到 `NONE/BOGUS` 选项 → 40212，错误 `[004]`，原因“第 2 个选项的 value 超出允许值域”，响应仅错误数据、无 `BOGUS`/原始选项/配置值；直调保存非法选项 `DELETE`/`none` → 40226 无更新；伪造展示元数据 → 40227 无更新；合法 `COMPRESS` → 200 并更新为 `COMPRESS`。
  - **R1 补证（BOGUS 保存拒绝）**：上述原 GET 夹具与 GET 遇到 `NONE/BOGUS` → 40212 是查询拒绝；原保存夹具实际提交 `DELETE`/`none` 被拒（40226），并非 POST `BOGUS`。新增独立服务层证据：`ServerConfigServiceImplTest#save_doesNotRelyOnControlConfigOptionsOrJson`（[测试源码](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceImplTest.java)）合成记录 `R1` 的 Key 为 `raw-message-storage-strategy`、控件为 `RADIO`、控件定义为损坏 JSON `{broken`；测试先对 `R1=PLAIN` 等合法保存并验证 `update` 调用 2 次，随后 `service.save(request(item("R1", "BOGUS")))` 直接提交非法值 `BOGUS`，断言抛出 `BusinessException` 且业务码为 `VALUE_FORMAT_INVALID`（40226）。该证据使用与原 GET 不同的夹具，属于独立服务层拒绝证据，不代表同一 HTTP 请求、真实数据库结果，也不表示该断言单独验证了更新次数。初版报告 §3.4 所列 7 类 111 项测试（含 `ServerConfigServiceImplTest` 29 项）已通过，本轮未重复执行；见 [R1 报告 SC-RDAC-17](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1/REPORT.md#sc-rdac-17)。
- **证据**：隔离探针场景 17；后端夹具 `item17_forgedMetadataAndIllegalOptionDirectPost`、`item17_getIllegalOptionDefinitionBlocked`；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) 只读值 HTML 用例与“页面与子组件不包含 v-html…”；后端 [ServerConfigControlConfigValidatorTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/validator/ServerConfigControlConfigValidatorTest.java)；服务层补证 [ServerConfigServiceImplTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceImplTest.java) `save_doesNotRelyOnControlConfigOptionsOrJson`。
- **测试方法/请求摘要**：Part A 与 Part B 各为隔离浏览器本地拦截 GET 1、POST 0；后端直调 GET/POST 仅命中内存 mock，非法保存未触达真实地址。
- **结论**：PASS。

<a id="sc-rdac-18"></a>

### SC-RDAC-18 非首组单条破损 JSON 首次进入阻断 — PASS

- **来源**：隔离浏览器（合成 40212 响应）+ 仓库外后端直调（真实生成该错误响应）。
- **前置**：隔离浏览器封闭业务网络并返回合成 40212；仓库外后端夹具以真实控制器/服务/校验路径与 mock Mapper 运行；无真实数据。
- **步骤**：隔离页面首入返回含 005 破损 JSON 错误的 40212 响应；核对页面结构并点击重新加载（仍失败）；后端夹具以 001 正常 TEXT、004 正常 RADIO、005 破损 JSON 的混合记录直调 `GET`。
- **预期**：专用业务错误码 40212；页内展示该项 ID、名称、原因及检查提示和重新加载；无弹窗、摘要、分类、配置项和操作栏。
- **实测**：
  - 隔离页面：路径 `/config/server`；错误页 1，标题“中心端配置加载失败”，说明“请检查 CDC_SERVER_CONFIG 表的 CONTROL_CONFIG 字段，修复后重新加载。”；错误项 `005`、名称“存储策略名称”、原因“JSON 格式错误”；“重新加载”按钮启用；摘要/工作区/导航/面板/配置行/底栏/`el-message`/可见弹窗均 0。重新点击仍返回 40212 时页面保持一致；请求共 2 次均为 `GET /api/server-config`、业务码 40212，POST 0。
  - 后端真实路径：GET 返回 40212，`errors` 仅 005（含 displayName 与“JSON 格式错误”）；响应无 `items`/`categories`/`serverId`；不含 `Exception`、`at com.` 或原始配置值；每次尝试只查询一次（`selectList=1`），无 `selectById`/`update`。
- **证据**：隔离探针场景 18；后端夹具 `item18_singleBrokenJsonInNonFirstGroup`；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “首次进入即 40212：只显示阻断错误页…”；[ServerConfigServiceImplTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceImplTest.java) 与 [ServerConfigControllerTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/controller/ServerConfigControllerTest.java) 的 40212 用例。
- **测试方法/请求摘要**：隔离页面结构检查与 2 次 GET 计数（0 POST，均本地拦截）；后端 MockMvc 直调 GET 并统计 mapper 查询 1 次，无写调用。
- **结论**：PASS。

<a id="sc-rdac-19"></a>

### SC-RDAC-19 卡片定义七种结构错误与普通 NULL 对照 — PASS

- **来源**：仓库外后端直调夹具（真实服务/校验路径，mock Mapper）。
- **前置**：仓库外临时后端夹具，真实请求解析/控制器/服务/校验路径 + mock Mapper；无真实 Oracle 或外部连接。
- **步骤**：对 004 RADIO、005 RADIO、008 CHECKBOX 三种卡片，逐例构造 7 类结构错误（根类型错误按卡片分别使用 `[]`/`"str"`/`123`），检查业务码、错误 ID 与原因；另对 TEXT/SWITCH/INTEGER 普通项传 NULL 控件定义作对照。
- **预期**：逐例阻断并返回对应原因；普通 TEXT、INTEGER、SWITCH 的 NULL 正常。
- **实测矩阵**（3 种卡片 × 7 类 = 21 次运行全部为 40212；每种卡片均仅返回自身 ID，`data` 无 `items`）：

| 结构错误 | 输入摘要 | 返回原因 |
|---|---|---|
| NULL | 控件定义 NULL | 缺少控件定义 |
| 空白 | 纯空白 | 缺少控件定义 |
| 错误根类型 | 004=`[]`、005=`"str"`、008=`123` | 控件配置根节点必须为对象 |
| 缺 options | `{}` | 缺少 options 数组 |
| options 非数组 | `{"options":{}}` | options 必须为数组 |
| 空数组 | `{"options":[]}` | options 不能为空数组 |
| 非对象元素 | `{"options":[1]}` | 第 1 个选项必须为对象 |

- **普通 NULL 对照**：001 `TEXT`、002 `SWITCH`、003 `INTEGER` 的控件定义 NULL → 200，返回 3 项、`configCount=3`，正常展示。
- **证据**：后端夹具 `item19_cardStructureErrorMatrix_andOrdinaryNullAllowed`（断言运行次数 21）；[ServerConfigControlConfigValidatorTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/validator/ServerConfigControlConfigValidatorTest.java)。
- **测试方法/请求摘要**：21 次卡片结构错误内存 GET 直调（3 种卡片 × 7 类）+ 普通 NULL 对照直调；全部命中 MockMvc 与 mock Mapper，无真实数据库连接、无写调用。
- **结论**：PASS。

<a id="sc-rdac-20"></a>

### SC-RDAC-20 选项字段异常逐例阻断 — PASS

- **来源**：仓库外后端直调夹具（真实服务/校验路径，mock Mapper）。
- **前置**：仓库外临时后端夹具，真实请求解析/控制器/服务/校验路径 + mock Mapper；无真实 Oracle 或外部连接。
- **步骤**：对 004 RADIO 逐项构造 value 与 label 的缺失、空白、类型错误，以及重复 value、越界选项。
- **预期**：逐例整页阻断且指出异常项及原因。
- **实测矩阵**（每例均 40212、错误 ID `004`、`data` 无 `items`、原始响应不含 `"options"` 或 `BOGUS`）：

| 子例 | 构造 | 返回原因 |
|---|---|---|
| value 缺失 | 仅有 label | 第 1 个选项缺少 value |
| value 空白 | `"  "` | 第 1 个选项的 value 必须为非空白字符串 |
| value 类型错误 | `123` | 第 1 个选项的 value 必须为非空白字符串 |
| label 缺失 | 仅有 value | 第 1 个选项缺少 label |
| label 空白 | `"   "` | 第 1 个选项的 label 必须为非空白字符串 |
| label 类型错误 | `123` | 第 1 个选项的 label 必须为非空白字符串 |
| value 重复 | 第 2 项 `NONE` | 第 2 个选项的 value 重复 |
| 选项越界 | `BOGUS` | 第 1 个选项的 value 超出允许值域 |

- **证据**：后端夹具 `item20_optionFieldErrorMatrix`；[ServerConfigControlConfigValidatorTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/validator/ServerConfigControlConfigValidatorTest.java)。
- **测试方法/请求摘要**：逐例子例共 8 次内存 GET 直调（真实控制器与服务校验路径、mock Mapper），无真实数据库连接、无写调用。
- **结论**：PASS。

<a id="sc-rdac-21"></a>

### SC-RDAC-21 跨组多错聚合、脱敏、部分修复与单次查询 — PASS

- **来源**：仓库外后端直调夹具（真实服务/校验路径，mock Mapper）+ 隔离浏览器重新加载请求计数。
- **前置**：仓库外临时后端夹具（真实路径 + mock Mapper）；隔离浏览器封闭业务网络并返回合成错误响应；无真实数据写入。
- **步骤**：构造 001 正常、004 破损 JSON、005 选项重复、008 选项越界、010 只读项破损 JSON；连续 4 次 `GET`，逐步修复 004 → 修复 005 与 010 → 全部修复；检查错误集、脱敏字段、mapper 查询次数与写调用。
- **预期**：一次列出所有异常项；不泄露堆栈、原始 JSON 或值；部分修复仍阻断；全部修复后恢复；每次只查询。
- **实测矩阵**：

| 尝试 | 修复状态 | 业务码 | 错误 ID | 其他断言 |
|---|---|---|---|---|
| 1 | 004/005/008/010 均异常 | 40212 | `004,005,008,010` | 原因分别为 JSON 格式错误、第 2 个选项的 value 重复、第 2 个选项的 value 超出允许值域、JSON 格式错误；响应不含 `"options"`/`"configValue"`/`"controlConfig"`/`BOGUS`/`Exception`/`at com.`/原始文本；`data` 无 `items` |
| 2 | 修复 004 | 40212 | `005,008,010` | 仍不返回正常内容与 `items` |
| 3 | 修复 005 与只读 010 | 40212 | `008` | 仍阻断 |
| 4 | 全部修复 | 200 | 无 errors | 返回 5 项，无条目级 error 字段 |

- **单次查询**：4 次尝试中 `cdcServerMapper.selectList`、`cdcServerConfigMapper.selectList`、`categoryMapper.selectList` 各调用 4 次（每次尝试各 1 次）；`selectById` 0 次、`update` 0 次。隔离页面重试只发 GET（场景 18/22）。
- **证据**：后端夹具 `item21_crossGroupErrorsPartialFixAndSingleQueryPerAttempt`；[ServerConfigServiceImplTest.java](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceImplTest.java)；前端重载单测“重新加载期间禁用按钮防重复点击…”。
- **测试方法/请求摘要**：连续 4 次内存 GET 直调并统计各 mapper `selectList` 调用；无真实数据库连接、`selectById` 0 次、`update` 0 次；隔离浏览器重试仅本地拦截 GET（0 POST）。
- **结论**：PASS。

<a id="sc-rdac-22"></a>

### SC-RDAC-22 保存成功后重载返回 40212 — PASS

- **来源**：隔离浏览器（合成 GET/POST）+ 前端单测。
- **前置**：隔离浏览器封闭业务网络，合成保存成功与重载 40212 响应；无真实后端或数据库。
- **步骤**：合成 1 项开关页面 → 修改并确认保存（POST 成功）→ 重载 GET 返回 40212 错误 → 点击重新加载（再次返回 40212）。
- **预期**：明确保存已成功，仅保留错误页面和重试；旧数据不可操作；不重复提交。
- **实测**：
  - 保存后重载失败页：`definition-error-page` 1；已保存提示“修改已保存，最新配置加载失败。”；错误项 `001`、名称“自动建表开关”、原因“JSON 格式错误”；“重新加载”按钮启用；摘要/工作区/导航/配置行/底栏/可见弹窗均 0。
  - 点击重新加载后仍为同一错误页与已保存提示、错误数 1、重试按钮可用；无旧表单/旧值展示。
  - 请求：保存后阶段 GET 2、POST 1、其他 API 0；重试后 GET 3、POST 1；POST 全阶段仅 1 次，且载荷仅 `001=true`（合成值）。
- **证据**：隔离探针场景 22；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “保存成功后查询返回 40212：保留已保存提示、丢弃旧内容、仅重新 GET…”“保存后重载返回 40212 时整页阻断并清空旧编辑…”。
- **测试方法/请求摘要**：隔离浏览器逐次计数 GET/POST，保存与重载响应均为本地合成拦截；POST 全阶段 1 次且未触达真实保存地址。
- **结论**：PASS。

<a id="sc-rdac-23"></a>

### SC-RDAC-23 定义合法但当前值非法：保留、定位与全部修正后保存 — PASS

- **来源**：隔离前端单测（jsdom + mock fetch，合成页面）。
- **前置**：合成页面控件定义合法，当前值注入：开关非法布尔 `TRUE`、整数 003=`600`、复选框空值（库存样例以 004 CHECKBOX 承接 008 空值规则，非真实库 ID 映射）；其他项正常。
- **步骤**：首次加载；观察错误提示、摘要/全局/分组标记；切换到其他组；点击定位；依次修正三项；核对保存禁用/启用与最终载荷。
- **预期**：页面可用，未静默替换；分类提示和全局数量正确；可定位；全部修正后才可保存。
- **实测**：
  - 首次加载：非法开关保留原文，显示“未确定”与“当前值无效”；摘要仍显示可编辑 6，未静默替换；保存/撤销禁用；导航错误标记出现在 Kafka 与性能两分组（共 2 个 `nav-error`），存储组无错误；全局提示“共 3 项配置值无效，定位错误”；底栏不显示“有修改”状态。
  - 切到存储组：全局无效计数仍为 3，Kafka 错误标记保留，跨组不丢失。
  - 点击定位：切回首个错误组 Kafka 并聚焦首个错误控件、调用滚动；再次定位后切到性能组并聚焦 003 输入框，值仍为 `600` 且带行内错误。
  - 修正开关：该行“已开启”，行内错误消失，Kafka 组错误清除，全局计数变 2，保存仍禁用（003、复选框未修）。
  - 修正 003 为 `399`：全局计数变 1，保存仍禁用；复选框空值行显示“至少选择一种”、三个复选框均未选中、无“默认 Doris”；勾选 `mysql` 后错误清零，底栏“有 3 项配置未保存”，保存启用。
  - 保存确认：3 条变更；POST 载荷为 `001=true`、`003=399`、`004=mysql`（合成值）。
  - 补充用例：仅存在非法值且无其他改动时定位不产生脏值。
- **证据**：[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “定义合法但当前值非法：保留原文与修正入口…”“非法值未修完且无其他改动时定位到当前组错误控件…”“非法原值按原始字符串展示…”“仅在用户主动修正后更新值与错误计数…”。
- **测试方法/请求摘要**：隔离前端单测（jsdom + mock fetch，合成页面）；保存请求为测试内合成 mock 断言，不向真实保存地址提交。
- **结论**：PASS。

<a id="sc-rdac-24"></a>

### SC-RDAC-24 普通查询失败、保存失败、成功后重载失败 — PASS

- **来源**：隔离浏览器（本地拦截/模拟网络失败）+ 现有前端单测 + 历史复核 R3 §5（次按钮/加载态）。
- **前置**：隔离浏览器封闭业务网络，以本地拦截/模拟网络失败注入 GET/POST 故障；现有前端单测；无真实后端保存。
- **步骤**：A 首次 GET 模拟网络失败 → 点击重试成功；B GET 成功、保存 POST 模拟网络失败；C GET 成功、保存成功、重载 GET 模拟网络失败 → 点击重试加载成功；核对提示、编辑保留、锁定与请求次数。
- **预期**：区别于定义错误；查询可重试；保存失败保留编辑；成功后重载失败禁止重复保存并允许重查。
- **实测矩阵**：

| 场景 | 页面结果 | 请求次数 |
|---|---|---|
| A 普通查询失败 | `page-state`“配置加载失败”（描述 `Network Error`），非定义错误页；显示“重试”按钮；无摘要/底栏；点击重试后进入正常页（摘要标题、1 行、底栏“暂无未保存的修改”），错误页消失 | GET 2、POST 0；失败 GET 由本地模拟失败拦截，无真实后端访问 |
| B 保存失败 | 定义错误页 0；显示“保存失败：Network Error”；无重载错误横幅；摘要“1 项未保存”、底栏“有 1 项配置未保存”、脏行 1；合成开关值 `true`、控件未禁用；保存/撤销可用、确认框 0 | GET 1、POST 1；保存失败由本地拦截，编辑保留 |
| C 成功后重载失败 | 定义错误页 0；横幅“修改已保存，最新配置加载失败，请重试加载：Network Error”与“重试加载”按钮；保留旧行 1（合成旧值 `false`）、摘要仍显示旧状态；开关/导航/保存/撤销全部禁用；点击保存不再产生 POST（POST 仍 1）；点击“重试加载”后 GET 成功，横幅消失、合成开关为 `true`、无脏、底栏“暂无未保存的修改”、行 1 | GET 3、POST 1（保存 1 次；重载失败 1 次 GET + 重试 1 次 GET）；保存被锁期间 0 新增 POST |

- **补充复用**：R3 §5 已在当前最后代码版本（代码基准 `a4abb9c6`）记录“保存成功但重载失败”使用白色次按钮“重试加载”、点击后慢 GET 呈加载态且按钮仍为次按钮、全程 1 次 POST；本轮场景 C 在相同当前代码版本上复核行为与计数。普通查询失败/保存失败/40212 的加载态与 R3 §5 一致。
- **证据**：隔离探针场景 24；[ServerConfigPage.spec.ts](../../../../../frontend/src/views/server-config/ServerConfigPage.spec.ts) “普通查询失败展示失败页并支持重试…”“保存业务失败保留编辑与安全原因…”“保存网络异常保留编辑并展示安全原因”“保存成功但重载网络失败：明确已保存，锁定编辑与重提，仅可重试 GET…”；[R3 报告 §5](../SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3/REPORT.md)。
- **测试方法/请求摘要**：场景 A/B/C 均记录本地拦截请求次数（见上表）；未匹配请求与非本地来源拒绝转发；保存失败/重载失败均为本地模拟，0 次真实写。
- **结论**：PASS。

<a id="not-verified"></a>

## 5. 未验证范围、复用边界与风险

- **真实 Oracle 事务**：本轮未执行真实数据库写入或回滚；`SC-RDAC-10` 的整批回滚证据来自模拟事务管理器与 mock Mapper，只能证明服务/事务代理的调用行为，不能宣称真实 Oracle 事务已在本轮验证。
- **真实保存**：本轮未向开发后端提交任何保存；负责人此前在页面执行过一次保存并观察到成功提示与恢复，该历史观察只作为负责人人工体验记录，不扩大为数据库事务或本轮专项验收证据。
- **隔离模拟**：隔离浏览器中的保存成功、40212、网络失败、空/多中心端等均来自合成响应或本地拦截，不代表现场数据已持久化；真实浏览器现场仅执行查询、本地编辑与撤销。
- **未访问组件**：Kafka、ZooKeeper 未主动访问；既有后台任务状态未变；未消费消息、未写位点、未改节点。未访问生产库或任何私有备份文件。
- **外部 sync-server**：迁移报告已记录的外部 `sync-server` 对新增可空列的兼容性仍未核实，本轮不扩大范围。
- **视觉人工确认**：P01～P13 已由负责人于 2026-12-25 人工目测确认通过；本轮按提示词复用该结论，不再逐图要求确认。程序化测量不替代人工视觉与鼠标手感确认。
- **版本边界**：本轮代码始终为登记提交 `c20a4e61`（相对 `c7f72061` 只有文档差异）；运行服务为既有构建产物，未重建/重启。历史 R2/R3 报告与当前版本之间除已列文档外无代码差异。

<a id="conclusion"></a>

## 6. 结论与停止点

- **结果分布**：PASS `24`、FAIL `0`、BLOCKED `0`、NOT_RUN `0`（合计 24；逐行与[验收 §7](../../ACCEPTANCE.md#sc-redesign-ac)一致）。
- **缺陷与代码改动**：未发现需登记为 FAIL 的问题；未修改任何业务代码、测试源码或服务配置。
- **文档更新（仅本地）**：新增本报告；更新[验收 §7](../../ACCEPTANCE.md#sc-redesign-ac)执行摘要、24 行状态与证据链接；更新[功能 README](../../README.md)第 6 步与任务行。
- **服务与 Git**：前端 PID `29195`（`0.0.0.0:5173`）与后端 PID `28870`（`*:8080`）保持运行；未暂存、未提交、未推送。
- **停止点**：等待负责人/远端复审本报告与文档更新，并按另行发布授权决定后续提交、推送与第 7 步收口。本轮执行完成不代表实现已获批准或可部署生产。
