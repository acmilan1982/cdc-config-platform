# SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1 复核报告

<a id="summary"></a>

## 1. 结论摘要

2026-12-28，按[验收 R1 提示词](../../prompts/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1.md)对[初版执行报告](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md)的 `SC-RDAC-12` 与 `SC-RDAC-17` 做定向复核。

- **SC-RDAC-12：PASS**（定向复测）。真实浏览器实测确认手输 `150` 时减号按钮为原生禁用状态，初版报告该行“减可用”记录错误；已在[初版报告 SC-RDAC-12](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#sc-rdac-12)该行就地注明原记录、复测日期、实际更正与本 R1 报告链接。提示词所列 7 个手输值及 150、450 两个方向的步进边界全部符合预期。
- **SC-RDAC-17：PASS**（定向补证）。初版报告的 GET 非法选项 40212、保存 `DELETE`/`none` 被拒记录保持不变；已补充 `ServerConfigServiceImplTest#save_doesNotRelyOnControlConfigOptionsOrJson` 中直接提交同一非法值 `BOGUS` 被服务层拒绝的独立证据，并写明其与原 GET 夹具不同及证据边界。
- 两项仍为 PASS，初版 24 项统计（24 PASS / 0 FAIL / 0 BLOCKED / 0 NOT_RUN）及历史 66 项验收结论均不变；[验收 §7](../../ACCEPTANCE.md#sc-redesign-ac)证据链接仍指向已修订章节，无需修改。本轮执行完成不构成正式接受，待远端复审。

<a id="environment"></a>

## 2. 版本、环境与边界

| 项目 | 实测值 |
|---|---|
| 任务编号 | `SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1`（第 6 步验收证据定向复核） |
| 分支 | `develop` |
| 任务开始前 Commit | `6b6b37b2fb631083be2dac045c35ee7574056ebc` |
| 登记提交 / 同步后 HEAD | `6d426a7e130247bc513fd036048f84b69e9d9349`；唯一父提交 `6b6b37b2fb631083be2dac045c35ee7574056ebc`；仅修改功能 README 与新增 R1 提示词 |
| 工作区既有修改 | `.claude/settings.local.json` 任务开始前已有修改，未读取、未修改、未暂存 |
| 浏览器 | `/usr/bin/google-chrome` `148.0.7778.167`；probe 内 `navigator.userAgent` 为 `HeadlessChrome/148.0.0.0`（独立 headless 上下文与独立 profile） |
| 页面与运行版本 | 复用 `http://192.168.174.70:5173/config/server`（Vite PID `29195`，监听 `0.0.0.0:5173`）；当前 HEAD `6d426a7e` 下 `frontend`/`backend` 源码自 `c7f72061` 无代码差异；后端复用既有进程 PID `28870`（jar 时间戳 2026-12-25 09:46:45，监听 `*:8080`）；均未启停或重启 |
| 复测时间 | 2026-12-28 13:18:54–13:19:04（UTC+8） |
| 外部组件 | 未操作数据库、Kafka、ZooKeeper；未发送真实业务请求或真实保存 |

<a id="method"></a>

## 3. 测量方法

### 3.1 隔离浏览器探针（SC-RDAC-12）

在仓库外临时目录 `/tmp/server-config-acceptance-001-r1-20261228` 复用既有 CDP 辅助脚本并新增 `r1_probe.mjs`；结果 JSON 位于同目录 `r1_probe_result.json`，不纳入仓库。

- 在打开页面前启用 CDP `Fetch.enable`（`*`，Request 阶段）封闭业务网络；仅对 `GET /api/server-config` 返回合成正常响应：唯一配置项 `003`，`configKey=snapshotBatchSize`、`controlType=INTEGER`、`editable=true`、初值 `300`，分类 `PERFORMANCE`。
- 其他业务请求一律拒绝转发并计数；未点击保存或确认弹窗。加载后页面全部业务请求计数为：`GET /api/server-config` 1 次（HTTP 200、业务码 200）、`POST /api/server-config/save` 0 次、其他 API 0 次、被拒绝转发的未匹配/非本地请求 0 次。
- 按同一行 `[data-row-id="003"]` 内的原生按钮 `aria-label="减少 100"` 与 `aria-label="增加 100"` 定位，不按颜色判断；记录元素 `tagName=BUTTON`、`type=button`、`disabled` 属性（DOM property 与 attribute 原值）。
- 对每个手输值：聚焦并全选输入框 → `Input.insertText` 输入原文 → 等待 350ms 响应式稳定 → 读取失焦前的输入框原文与两个按钮 `disabled` → 触发失焦并等待 250ms → 读取失焦后值。
- 操作顺序：初次加载 `300`；依次手输 `100`、`150`、`200`、`399`、`400`、`450`、`500`；随后 `150` → 点击“增加 100” → `250` → 点击“减少 100” → `150`；再以 `450` → 点击“减少 100” → `350` → 点击“增加 100” → `450` 验证反向边界。全流程未点击保存。

### 3.2 历史测试与源码核对（SC-RDAC-17）

- 阅读 `ServerConfigServiceImplTest.java` 的 `save_doesNotRelyOnControlConfigOptionsOrJson` 方法与测试辅助构造；核对现有 surefire XML 记录中该测试类 29 项、0 失败/0 错误/0 跳过且包含该方法。
- 未重复执行后端或前端测试；复用[初版报告 §3.4](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#method)记录的 2026-12-25 定向 7 类 111 项通过（含 `ServerConfigServiceImplTest` 29 项）与初版运行记录。

<a id="sc-rdac-12"></a>

## 4. SC-RDAC-12 复核（P01）

### 4.1 预期（提示词给定）

| 手输值 | 减少 100 | 增加 100 |
|---|---|---|
| `100` | 禁用 | 可用 |
| `150` | 禁用 | 可用 |
| `200` | 可用 | 可用 |
| `399` | 可用 | 可用 |
| `400` | 可用 | 可用 |
| `450` | 可用 | 禁用 |
| `500` | 可用 | 禁用 |

### 4.2 实测表

`disabled` 属性列按 `property / attribute` 记录：`true / ""` 表示原生禁用属性存在，`false / null` 表示未禁用。所有按钮均为原生 `<button type="button">`。

| 手输原文 | 失焦前输入框原文 | 减号 disabled（property / attribute） | 加号 disabled（property / attribute） | 失焦后值 | 减号/加号是否符合预期 |
|---|---|---|---|---|---|
| `100` | `100` | `true / ""`（禁用） | `false / null`（可用） | `100` | 符合 |
| `150` | `150` | `true / ""`（禁用） | `false / null`（可用） | `150` | 符合 |
| `200` | `200` | `false / null`（可用） | `false / null`（可用） | `200` | 符合 |
| `399` | `399` | `false / null`（可用） | `false / null`（可用） | `399` | 符合 |
| `400` | `400` | `false / null`（可用） | `false / null`（可用） | `400` | 符合 |
| `450` | `450` | `false / null`（可用） | `true / ""`（禁用） | `450` | 符合 |
| `500` | `500` | `false / null`（可用） | `true / ""`（禁用） | `500` | 符合 |

- **150 重点核实**：输入框原文失焦前后均为 `150`；同行的“减少 100”原生按钮 `disabled` property 为 `true`、attribute 为 `""`，即**减号确为禁用**；“增加 100”按钮 `disabled=false` 可用；脏状态“1 项未保存”，底栏“有 1 项配置未保存”。
- 失焦不改写输入值；7 个手输值的输入框原文与失焦后值均相同。

### 4.3 步进边界序列

| 步骤 | 操作 | 结果值 | 减号 disabled | 加号 disabled | 结论 |
|---|---|---|---|---|---|
| 1 | 手输 `150` | `150` | `true`（禁用） | `false`（可用） | 初始禁用 |
| 2 | 点击“增加 100” | `250` | `false`（可用） | `false`（可用） | 减号变为可用 |
| 3 | 点击“减少 100” | `150` | `true`（禁用） | `false`（可用） | 减号恢复禁用，符合“禁用→可用→禁用” |
| 4 | 手输 `450` | `450` | `false`（可用） | `true`（禁用） | 反向边界：加号禁用 |
| 5 | 点击“减少 100” | `350` | `false`（可用） | `false`（可用） | 回落至中段 |
| 6 | 点击“增加 100” | `450` | `false`（可用） | `true`（禁用） | 加号恢复禁用 |

### 4.4 结论与勘误

- **结论：PASS**。实际浏览器 DOM 实测与提示词预期表及 150、450 边界序列一致。
- **初版勘误**：初版报告 SC-RDAC-12 表格“手输 `150`”行原记录为“加可用、减可用”，与本次实测不符；2026-12-28 实测应为“加可用、减禁用”。已在[初版报告 SC-RDAC-12](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#sc-rdac-12)该行旁保留原记录并注明更正及本报告链接。不推测初版记录错误的原因。
- 初版隔离保存证据（`150` 保存载荷 `003=150`、重载后值 `150`）与后端直调合法边界证据保留，本轮不重复保存。

<a id="sc-rdac-17"></a>

## 5. SC-RDAC-17 复核与补证（P02）

### 5.1 初版事实核对（保持不变）

- 初版报告 [SC-RDAC-17](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#sc-rdac-17) 中，隔离 GET 遇到含 `NONE/BOGUS` 选项的控件定义返回 40212；这是**查询拒绝**证据。
- 初版后端夹具 `item17_forgedMetadataAndIllegalOptionDirectPost` 的保存负例实际提交 `DELETE`/`none` 并返回 40226；并未 POST `BOGUS`。本 R1 未将该事实改写为“原夹具曾 POST BOGUS”。

### 5.2 新增独立服务层保存拒绝证据

- 测试：`ServerConfigServiceImplTest#save_doesNotRelyOnControlConfigOptionsOrJson`（[测试源码](../../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceImplTest.java)）。
- 核对到的合成记录与断言：
  - 合成记录 `R1` 的 Key 为 `raw-message-storage-strategy`，控件类型为 `RADIO`，`controlConfig` 为损坏 JSON `{broken`。
  - 测试先以 `R1=PLAIN` 与 `C1=oracle,doris` 执行合法保存，并验证 `update` 调用 2 次；随后直接调用 `service.save(request(item("R1", "BOGUS")))` 提交非法值 `BOGUS`，断言抛出 `BusinessException` 且错误码为 `VALUE_FORMAT_INVALID`（40226）。
- **证据边界**：该服务层测试与初版 GET 夹具不同，属于独立的保存拒绝证据；不宣称同一 HTTP 请求、不宣称真实数据库结果，也不宣称该非法值断言单独验证了更新次数。
- 初版报告 §3.4 记录的后端定向 7 类 111 项测试（含 `ServerConfigServiceImplTest` 29 项）已通过；现有 surefire 记录显示该类 29 项、0 失败/0 错误/0 跳过且包含该方法。本轮未重复执行测试。

### 5.3 结论

- **结论：PASS**。初版报告 SC-RDAC-17 已补充上述服务层证据、源码相对链接及本 R1 报告链接；原 HTML 安全、GET 40212 与保存 `DELETE`/`none` 拒绝记录保留不变。

<a id="not-verified"></a>

## 6. 未覆盖范围与限制

- 本轮仅复核 `SC-RDAC-12` 与 `SC-RDAC-17`，未重跑全部 24 项验收或完整构建。
- SC-RDAC-12 使用仓库外隔离浏览器合成响应：未发送真实保存、未读写开发数据库；合成数据不代表现场配置值或持久化结果。
- SC-RDAC-17 的 BOGUS 保存拒绝证据来自既有服务层测试源码与历史测试记录，未执行真实 HTTP 保存，也不代表真实 Oracle 写入或事务结果。
- 未修改业务代码、测试、依赖、验收标准或批准条件；未启停既有服务；未操作数据库、Kafka、ZooKeeper；未进入第 7 步；未暂存、提交或推送。

<a id="conclusion"></a>

## 7. 文件与停止点

- 新增本 R1 复核报告；修订[初版报告 SC-RDAC-12、17](../SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md)并互链；更新[功能 README](../../README.md)的 R1 任务行与相关进度。`ACCEPTANCE.md` 无需修改，24 项统计与历史 66 项结论不变。
- 停止点：等待远端复审 R1 材料；在另行发布授权前不暂存、不提交、不推送，不进入第 7 步。
