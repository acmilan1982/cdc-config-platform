# SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1 执行报告

## 1. 任务基准

| 项目 | 值 |
|---|---|
| 任务编号 | `SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1` |
| 分支 | `develop` |
| 任务登记提交 | `a4abb9c635f67b0bd05985fe780f6a2e6a5c5963` |
| 同步前 HEAD | `b44f99eec6341c62475975c40895dc7575308baf` |
| 同步后 HEAD（任务期间工作基准） | `a4abb9c635f67b0bd05985fe780f6a2e6a5c5963` |
| Git 同步 | 按授权执行 `git fetch origin develop`，核对登记提交唯一父提交为 `eece0548977e02ccb25aa4ffea4415c380c100d6`、差异仅 R1 提示词和功能 README，满足安全快进条件后执行 `git merge --ff-only FETCH_HEAD`。此后未执行任何 Git 写操作。 |
| 任务类型 | 第 5 步开发环境正常启动与只读核验（R1；完整替代未执行的初版） |
| 环境预检 | SUCCESS（`/agent/cdc-config-platform/agent-env.sh` 已加载） |
| JDK / Maven | JDK 8（`/usr/java/latest`） / Maven 3.8.8 |
| Node.js / npm | `v24.17.0` / `11.13.0` |
| 工作区既有修改 | `.claude/settings.local.json` 为任务开始前已有修改，保持原样，未读取、未覆盖、未暂存 |
| 代码/依赖/配置/网络/系统服务 | 未修改代码、依赖、锁文件、配置文件、网络策略或系统服务；未新增永久服务 |
| 数据库/消息/ZooKeeper | Agent 未手工写库、未发起保存请求、未调整位点、未管理 Topic、未写入 ZooKeeper、未运行迁移或恢复脚本；未访问生产。应用按现有 dev 配置正常访问开发 Oracle、Kafka 及只读 ZooKeeper。 |

依据：[R1 提示词](../../prompts/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1.md)、[功能入口](../../README.md)、CLAUDE.md、[接口 §12](../../API.md#sc4-api)及[界面 §21](../../UI.md#sc4-ui)。初版提示词未执行，本报告仅对应 R1。

## 2. 启动前现场核对

1. 启动前检查：无本平台运行中 java、vite 或 npm dev 进程，8080 与 5173 均未监听，无需停止任何旧进程。
2. 确认实际启动来源：
   - 后端外置开发配置来源为 `/agent/cdc-config-platform-config/application.yml`，沿用现有 `--spring.config.additional-location=file:/agent/cdc-config-platform-config/application.yml` 指向；未修改该文件，未记录其内容。
   - 默认 profile 为 `dev`，默认端口 8080。
   - 前端 `/api` 代理目标为 `http://127.0.0.1:8080`（[vite.config.ts](../../../../../frontend/vite.config.ts)），`.env.development` 中 `VITE_API_BASE_URL` 为空。
3. 本次未传入初版提示词中清空 Kafka 地址的参数，未变更任何任务开关或外置配置。

## 3. 构建结果

| 端 | 工作目录 | 命令 | 退出码与结果 |
|---|---|---|---|
| 后端 | `/agent/cdc-config-platform/backend` | `mvn clean package -DskipTests` | EXIT 0；BUILD SUCCESS（13.169s）；产物 `backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar`（62,154,306 字节） |
| 前端 | `/agent/cdc-config-platform/frontend` | `npm run build` | EXIT 0；`vue-tsc --noEmit && vite build` 通过（15.61s）；存在既有 chunk 超过 500 kB 提示，无构建错误 |

按 R1 要求本次为已复审版本的运行交付，未重复全量回归；未重新运行后端或前端自动化测试，本报告不声称测试在本轮通过。构建日志保存于 `runtime-logs/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1/`（Git 忽略）。

## 4. 启动与进程状态

### 4.1 启动命令（按实际执行记录）

后端（工作目录 `/agent/cdc-config-platform`，使用本次构建产物）：

```bash
source /agent/cdc-config-platform/agent-env.sh
cd /agent/cdc-config-platform
nohup java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar \
  --spring.config.additional-location=file:/agent/cdc-config-platform-config/application.yml \
  --server.address=0.0.0.0 --server.port=8080 \
  --logging.level.com.bsoft.cdcconfig=INFO \
  --logging.level.com.bsoft.cdcconfig.serverconfig.mapper=INFO \
  > /agent/cdc-config-platform/runtime-logs/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1/backend-8080.log 2>&1 &
```

前端（后端就绪后启动，工作目录 `/agent/cdc-config-platform/frontend`）：

```bash
source /agent/cdc-config-platform/agent-env.sh
cd /agent/cdc-config-platform/frontend
nohup npm run dev -- --host 0.0.0.0 --port 5173 --strictPort \
  > /agent/cdc-config-platform/runtime-logs/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1/frontend-5173.log 2>&1 &
```

### 4.2 进程、监听与日志

| 组件 | 实际进程与身份 | 实际监听 | 状态 | 日志位置 |
|---|---|---|---|---|
| 后端 | Java PID `28870`（父进程为本次启动 shell `28869`）；工作目录 `/agent/cdc-config-platform`；命令含 `--spring.config.additional-location=file:/agent/cdc-config-platform-config/application.yml --server.address=0.0.0.0 --server.port=8080` | `*:8080` | 存活 | `/agent/cdc-config-platform/runtime-logs/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1/backend-8080.log` |
| 前端 | Vite node 进程 PID `29195`（父进程 npm `29184`，启动 shell `29183`）；工作目录 `/agent/cdc-config-platform/frontend`；命令 `node /agent/cdc-config-platform/frontend/node_modules/.bin/vite --host 0.0.0.0 --port 5173 --strictPort` | `0.0.0.0:5173` | 存活 | `/agent/cdc-config-platform/runtime-logs/SERVER-CONFIG-REDESIGN-DEV-RUNTIME-001-R1/frontend-5173.log` |

- 本次为全新启动，未复用既有实例。主机上仅此一个本平台 java 进程与一个 Vite node 进程，无重复后端或第二个统计消费者。
- 启动日志位置位于仓库内 `runtime-logs/`（被 Git 忽略），未提交、未记录敏感内容。

### 4.3 正常停止命令（仅提供，未执行）

执行前先核实进程身份，确认无误再正常停止（SIGTERM，不使用强杀、不按端口盲停）：

```bash
ps -p 28870 -o pid,ppid,args   # 应为本次 java -jar backend/target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar ... --server.port=8080
kill 28870

ps -p 29195 -o pid,ppid,args   # 应为本次 node .../vite --host 0.0.0.0 --port 5173 --strictPort
kill 29195

# 等待退出后确认端口释放
ss -ltnp | grep -E ':(8080|5173)\b'
```

## 5. 大屏 Kafka 消费观察

- 启动日志确认单实例线程已启动一次：`大屏 Kafka 消费线程已启动：task=LARGE_SCREEN_KAFKA_STATS enabled=1`，按现有开发配置正常认证并读取分区边界，消费位点就绪后 `state=WAITING_END`（位于分区末尾，flush 间隔 60 秒）。未传入清空 Kafka 地址参数，未变更任务开关。
- 日志检索到 `ERROR`/`Exception` 0 条。`WAITING_END` 状态下消费者每轮 poll 前 seek 到当前末尾，Kafka 客户端以 INFO 输出重复的 `Seeking to offset ...`，属于引擎 `processOnce` 在末尾等待的既有行为；无连接或认证失败。
- 启动时存在既有 MyBatis-Plus WARN（大屏统计实体未标注 `@TableId`，`CumulativeOverviewEntity`、`DailyOverviewEntity`、`DimCumulativeEntity`、`DimDailyEntity`，与配置页面无关，单列记录，未修复）。
- 本次窗口内未观察到新消息消费、统计批次提交或 `CDC_STATS_KAFKA_OFFSET` 位点写入日志；线程启动不等同于已验证写入。按要求未等待新增消息或追平积压，不要求非零提交。
- Kafka 客户端 INFO 输出中敏感项（如认证配置）显示为 `[hidden]`；本报告未记录 Kafka 地址、凭据、完整配置或实际配置值。

## 6. 只读核验结果（脱敏摘要）

所有请求仅 GET，未调用 `POST /api/server-config/save`，未打印或保存完整 JSON 或配置值；`curl` 使用 `--noproxy '*'` 规避服务器代理环境变量。

| 检查项 | 直连后端 `http://127.0.0.1:8080/api/server-config` | 经前端代理 `http://127.0.0.1:5173/api/server-config` |
|---|---|---|
| HTTP 状态 / 类型 | 200 / `application/json` | 200 / `application/json` |
| 业务 code / message | 200 / success | 200 / success |
| 中心端 | 唯一 `Server001` | 唯一 `Server001` |
| configCount / items 长度 | 8 / 8 | 8 / 8 |
| 可编辑 / 只读 | 6 / 2 | 6 / 2 |
| 分类字典数量与排序 | 5 类：KAFKA(10)、PERFORMANCE(20)、STORAGE(30)、DDL(40)、OTHER(90) | 同左 |
| 003 | `snapshotBatchSize`，INTEGER，可编辑，PERFORMANCE | 同左 |
| 004 / 005 | RADIO，controlConfig 为对象且含 options（3 项 / 2 项），STORAGE | 同左 |
| 006 / 007 | SWITCH，可编辑，DDL | 同左 |
| 008 | 新键 `realtime-batch-enabled-database-types`，CHECKBOX，controlConfig 为对象且含 options（3 项），PERFORMANCE | 同左 |
| options 合计 | 8 项（004:3 + 005:2 + 008:3） | 同左 |
| 001 / 002 | 只读 TEXT，KAFKA | 同左 |

- 直连与代理结果一致，未出现 40210、40211、40212 或结构不符。
- 额外经内网地址 `http://192.168.174.70:5173/api/server-config` 核对，返回 HTTP 200 `application/json`。

### 6.1 前端入口与可达性

| 检查项 | 结果 |
|---|---|
| 页面入口 `http://192.168.174.70:5173/config/server` | HTTP 200，`text/html`，返回 SPA 外壳（标题 `CDC 配置管理平台`、`#app`、`/src/main.ts`），非接口 JSON |
| 本机 `http://127.0.0.1:5173/config/server` 与 `/` | HTTP 200，同一 SPA 外壳 |
| Vite 模块转换 | `/src/main.ts` 与 `/src/views/server-config/ServerConfigPage.vue` 均返回 HTTP 200 `text/javascript` |
| 前端启动日志 | Vite v5.4.21 ready，无 ERROR/WARN 或代理报错；代理 `/api` 目标为 `127.0.0.1:8080` |
| 浏览器实际渲染 | 未执行真实浏览器渲染核验，标为待负责人目测 |
| 负责人侧网络可达性 | Agent 仅在本机通过 `192.168.174.70:5173` 请求成功，未验证负责人终端网络/防火墙可达性；未修改防火墙或网络策略 |

## 7. 交付地址与人工测试清单

- 主页面 URL：`http://192.168.174.70:5173/config/server`
- 后端地址：`http://192.168.174.70:8080`（本机核验 `http://127.0.0.1:8080`）
- 保持前后端运行，等待负责人人工测试。

建议负责人目测项目：

1. 宽屏与窄屏布局、侧栏折叠、吸底操作栏与最后一行/多行提示无遮挡。
2. 分类导航与非空分组切换（KAFKA、PERFORMANCE、STORAGE、DDL；OTHER 空组隐藏）。
3. 配置说明、只读胶囊、卡片/控件样式与选项展示。
4. 键盘操作与焦点可见性。
5. 跨分类编辑、未保存标记与计数、撤销。
6. 打开“保存全部”确认框查看变更明细后取消（不点最终“确认保存”）。
7. 如自行确认保存：保存会实际更新开发库，随后页面自动重载，可刷新核对。Agent 未代为保存或改库。

## 8. 风险与未验证项

1. 真实浏览器视觉与交互尚未由负责人确认；DOM 测试、静态样式断言与 HTML 入口可达不代表视觉验收通过。
2. 负责人侧网络可达性未验证；若浏览器超时，需检查网络/防火墙策略，Agent 未修改网络配置。
3. 大屏 Kafka 消费线程已按现有配置启动并等待分区末尾；本次未观察到统计表增量或位点写入，新增消息后的消费与写入未在本窗口验证（已获授权，允许其正常写入）。
4. 按 R1 未重跑自动化测试；构建通过不替代回归测试结论。
5. 外部 `sync-server` 与新版配置值（003 上限、008 新键）兼容性仍待核实；本阶段不构成部署批准。
6. 启动时既有 MyBatis-Plus 大屏统计实体 `@TableId` WARN 为历史现象，不影响页面，未处理。
7. `SC-RDAC-01～24` 保持 `NOT_RUN`，历史 66 项验收结论不变。

## 9. 结论与停止点

- 已在开发环境正常构建并全新启动前后端，保持运行；服务监听 `0.0.0.0:8080` 与 `0.0.0.0:5173`，进程存活。
- 后端直连与前端代理 `GET /api/server-config` 只读核验一致通过：5 类、8 项、6 可编辑、2 只读，003 为 INTEGER，008 为新键 CHECKBOX，004/005 为 RADIO，共 8 个选项。
- 大屏 Kafka 单实例消费线程按现有配置启动并处于末尾等待状态，无异常；未观察到统计或位点写入。
- Agent 未主动修改业务配置、未手工写库、未发起保存请求、未写入 ZooKeeper；未执行 `git add`、`git commit`、`git push`。
- 停在等待负责人人工目测与反馈，不进入第 6 步。
