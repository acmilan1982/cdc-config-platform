# SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1

2026-12-28 · 第 6 步 · 验收证据定向复核

[初版交付](https://github.com/acmilan1982/cdc-config-platform/commit/6b6b37b2fb631083be2dac045c35ee7574056ebc)远端复审为 `CHANGES_REQUIRED`。本轮只复核[验收 §7](../ACCEPTANCE.md#sc-redesign-ac)的 SC-RDAC-12 和 17。初版统计为 24 PASS，最终判断以证据为准。原 README 中过期的待发布表述已在登记时修正。

## 版本与操作边界

- 在 /agent/cdc-config-platform 按 CLAUDE.md、agent-env.sh 和[项目流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)预检，核对 develop、HEAD、暂存区、工作区和服务。保留已有修改及日志，不读取或改动 .claude/settings.local.json。
- 允许 git fetch origin develop，核实 FETCH_HEAD 与下发 SHA 一致、唯一父提交为 6b6b37b2fb631083be2dac045c35ee7574056ebc、仅修改功能 README 和新增本提示词后，允许 git merge --ff-only 指定登记 SHA。已同步则直接核对。遇分叉、未知目标文件修改或意外代码差异时停止并说明。阅读[初版任务](./SERVER-CONFIG-REDESIGN-ACCEPTANCE-001.md)、[原报告](../reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md)、[功能登记](../README.md)及[UI §21](../UI.md#sc4-ui)。
- 复用可用的 5173 前端，或在仓库外隔离副本中使用已有依赖运行同版本前端。仅临时启动的隔离进程用后清理。不得启停既有服务、操作数据库、Kafka 或 ZooKeeper。不得发送真实业务请求。无须重跑 24 项或完整构建，不修改业务代码、测试、依赖或验收标准。

## P01 · SC-RDAC-12

[初版报告](../reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#sc-rdac-12)记载输入 150 后加减均可用。[ConfigValueEditor.vue](../../../../frontend/src/views/server-config/ConfigValueEditor.vue) 中减号受 canDecrement 控制，150 减去 100 会低于下限。必须以真实浏览器 DOM 实测核对，不能把推导当成测量。

1. 在独立浏览器上下文打开 /config/server，导航前拦截业务请求，仅为 GET /api/server-config 返回合成正常数据，003 为可编辑 snapshotBatchSize、INTEGER、初值 300。其他业务请求一律拦截并计数，不转发，不点击确认保存。
2. 手输下表各值，等待响应式更新稳定，记录输入框原文、两个原生按钮的 disabled 属性值、失焦后值及是否符合预期。按同一行的“减少 100”“增加 100”定位，不以颜色判定。下表仅为预期。

| 输入 | 减 100 | 加 100 |
|---|---|---|
| 100 | 禁用 | 可用 |
| 150 | 禁用 | 可用 |
| 200 | 可用 | 可用 |
| 399 | 可用 | 可用 |
| 400 | 可用 | 可用 |
| 450 | 可用 | 禁用 |
| 500 | 可用 | 禁用 |

3. 额外验证 150 加到 250 再减回 150，减号依次禁用、可用、禁用。用 450 验证反向边界。记录实际浏览器版本、运行版本、操作顺序、请求计数与实测表。保留初版合法保存证据，不重复保存。
4. 一致时在原报告 12 的错误行旁就地注明原记录、复测日期、实际更正及 R1 证据链接。不要声称已知初次记录错误的原因。若复现实现异常则标 FAIL，无法复测则标 BLOCKED，保留原始记录并说明原因。

## P02 · SC-RDAC-17

- 核对[原报告 17](../reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001/REPORT.md#sc-rdac-17)中非法枚举 BOGUS 触发查询 40212，以及原 MockMvc 保存 DELETE、none 被拒绝的事实。不要将其改写为原夹具曾 POST BOGUS。
- 引用[ServerConfigServiceImplTest.java](../../../../backend/src/test/java/com/bsoft/cdcconfig/serverconfig/service/ServerConfigServiceImplTest.java) 的 save_doesNotRelyOnControlConfigOptionsOrJson 及原报告 §3.4 的 7 类 111 项测试。核对合成记录 R1 的 Key 为 raw-message-storage-strategy、控件 RADIO、定义是损坏 JSON，service.save 直接提交同一个非法值 BOGUS，断言 VALUE_FORMAT_INVALID。明确与原 GET 为不同夹具，属于独立服务层拒绝证据，不宣称同一 HTTP 请求、真实数据库结果或该断言单独验证了更新次数。
- 将上述证据和相对链接补入原报告 17。原测试运行记录够用时无需重复执行。若需核实单方法，可在隔离副本 backend 下只运行 mvn -Dtest='ServerConfigServiceImplTest#save_doesNotRelyOnControlConfigOptionsOrJson' test。证据不足如实报告，不补造成功结果。

## 本地交付

1. 在 docs/features/server-config/reports/SERVER-CONFIG-REDESIGN-ACCEPTANCE-001-R1/REPORT.md 新增复核记录，含版本、测量方法、预期与实测、两项结论、证据引用及未覆盖范围。原报告只在 12、17 定向勘误和补证，保留既有锚点、初版统计和其余记录。原报告与 R1 互链。
2. 仅更新功能 README 的 R1 任务行和相关进度，写明待复审。若两项维持 PASS，原 ACCEPTANCE.md 的证据链接仍指向修订章节，无需修改。若结论变化，明确列出差异和待修订状态，停止收口并报告负责人，不擅改批准条件或其他用例。
3. 核对 git diff --check、新报告格式、相对链接和敏感信息。返回两项结果、150 实测、未验证项、文件清单及 CLAUDE.md §22 结果块。仅保留上述三份材料在本地，不暂存、不提交、不推送，不进入第 7 步。
