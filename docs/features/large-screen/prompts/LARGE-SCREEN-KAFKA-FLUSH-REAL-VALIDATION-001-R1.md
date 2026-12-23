# LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001-R1

## 1. 范围与执行门槛

2026-12-24 负责人同意直接使用开发 CDC 配置和现有业务积压。本文合并 A49 代表性真实边界、A50 启停与参数、A63 页面刷新，取代[原准备材料](../reports/LARGE-SCREEN-KAFKA-FLUSH-REAL-VALIDATION-001/APPROVAL.md)中相应执行计划。文档发布只供审阅。**必须收到负责人针对本版本 §2～5 的明确执行批准及含登记 SHA 的启动指令才可执行一次。** 否则停止。A60 强杀另案，不触及隔离库及 K1 资源。不新增表、Topic、消息、测试代码或离线测试，不重做历史任务。A62 专项实测和 A64 对照已取消，不记通过。

依据仓库 CLAUDE.md、[流程](../../../baseline/FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)、[进度](../README.md)、[需求](../REQUIREMENTS.md)、[验收](../ACCEPTANCE.md)、[设计](../DESIGN.md)、[接口](../API.md)、[页面](../UI.md)、[数据库](../DATABASE.md)及[既有开发运行方式](LARGE-SCREEN-KAFKA-FLUSH-DEV-RUNTIME-001.md)。不沿用旧授权。最高状态为本轮实测完成待复审，不变更正式验收状态。

## 2. 操作与影响

- 仅内网 Oracle 19c 开发库 CDC。手工写入仅 §3 单行配置的 ENABLED、BATCH_SIZE、FLUSH_INTERVAL_SECONDS，正常 6 次单行更新含恢复，失败时以一次恢复代替余下步骤。保留其余五列原值。禁止并行维护该配置。临时异常值可能被其他实例读取，须确认独占。只读快照保存原值和变更时间线。
- 仅启动本项目开发后端，串行最多 5 次，前端 1 次。只允许正常停止本次启动且核验身份的进程。允许开发后端正常消费唯一已核准日志 Topic 分区 0，并由 §4 应用事务推进位点、写五表。只读 ZooKeeper。禁生产、额外消费者、手工位点操作、消息投递、资源管理、同步程序操作、DDL、清理、强杀、修改源码或配置文件。
- 上轮 P=169546828，end=186537238，差 16990410 为位点距离。执行前重测，不能承诺消息条数。运行期间包含新到消息。每次正常提交最多更新一行位点，汇总按有效数据的不同键各 MERGE 一行，累计最多一键，另含日、小时、维度、维度日各实际键。无固定总行数上限。已提交业务进度和统计持续保留，恢复配置不会撤销消费。失败只停止新操作并按 §5 收尾，不倒退位点，不手工回滚已提交统计。

## 3. 配置 SQL（完整待批）

仅使用已核准开发连接，先从受限配置独立核对主机、端口、服务和账号，核实 DB_NAME 与预检一致（名称中含 prod 不作为环境判据）。同会话读取以下结果。首次记录全部八列、确认整表仅一行且为状态 S0，检查表归属、无额外触发器及列定义。比对历史预检的任务、配置、位点、唯一中心端及 Topic，业务位点意外变化即停。

```sql
SELECT SYS_CONTEXT('USERENV','DB_NAME'), SYS_CONTEXT('USERENV','SERVICE_NAME'),
       SYS_CONTEXT('USERENV','SESSION_USER'), SYS_CONTEXT('USERENV','CURRENT_SCHEMA'),
       SYS_CONTEXT('USERENV','CURRENT_USER') FROM DUAL;
SELECT TASK_CODE,TASK_NAME,ENABLED,BATCH_SIZE,FLUSH_INTERVAL_SECONDS,
       CREATE_TIME,UPDATE_TIME,UPDATED_BY FROM CDC.CDC_STATS_TASK_CONFIG;
SELECT s.SERVER_ID,c.CONFIG_VALUE FROM CDC.CDC_SERVER s
  LEFT JOIN CDC.CDC_SERVER_CONFIG c ON c.SERVER_ID=s.SERVER_ID
   AND c.CONFIG_KEY='server-log-topic-name';
SELECT TASK_CODE,TOPIC_NAME,PARTITION_ID,NEXT_OFFSET,UPDATE_TIME
  FROM CDC.CDC_STATS_KAFKA_OFFSET WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
```

各状态顺序为开关、批量、秒。S0=(1,1000,60)，S1=(1,99,3601)，S2=(1,5000,60)，S3=(1,1000,120)，S4=(0,1000,120)。在 §5 指定时点分别执行以下同一块，禁止连续批跑。每次独立全新 SQL*Plus 会话，关闭自动提交，确认其余五列与初始快照一致。两个 ACCEPT 只输入表中整数。每次成功后独立重读八列。执行结果未知先查实，不重试。

| 时点 | from_state | to_state |
|---|---:|---:|
| 边界启动前 | 0 | 1 |
| 异常实例正常停止后 | 1 | 2 |
| 旧参数实例运行中 | 2 | 3 |
| 旧参数实例停止后 | 3 | 4 |
| 禁用实例停止后 | 4 | 3 |
| 新参数实例停止后 | 3 | 0 |
| 异常恢复，仅限本轮最后已确认的临时状态 | 1、2、3、4 中实际一项 | 0 |

```sql
WHENEVER OSERROR EXIT FAILURE ROLLBACK
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET AUTOCOMMIT OFF
SET DEFINE ON
ACCEPT from_state NUMBER FORMAT '9' PROMPT 'from_state > '
ACCEPT to_state NUMBER FORMAT '9' PROMPT 'to_state > '
DECLARE
  f CONSTANT PLS_INTEGER := TO_NUMBER('&from_state');
  t CONSTANT PLS_INTEGER := TO_NUMBER('&to_state');
  e NUMBER;
  b NUMBER;
  s NUMBER;
  FUNCTION enabled_for(i PLS_INTEGER) RETURN NUMBER IS
  BEGIN RETURN CASE WHEN i=4 THEN 0 ELSE 1 END; END;
  FUNCTION batch_for(i PLS_INTEGER) RETURN NUMBER IS
  BEGIN RETURN CASE i WHEN 1 THEN 99 WHEN 2 THEN 5000 ELSE 1000 END; END;
  FUNCTION seconds_for(i PLS_INTEGER) RETURN NUMBER IS
  BEGIN RETURN CASE i WHEN 1 THEN 3601 WHEN 3 THEN 120 WHEN 4 THEN 120 ELSE 60 END; END;
BEGIN
  IF NVL(UPPER(SYS_CONTEXT('USERENV','DB_NAME')),'?') <> 'PROD'
     OR NVL(SYS_CONTEXT('USERENV','SESSION_USER'),'?') <> 'CDC'
     OR NVL(SYS_CONTEXT('USERENV','CURRENT_USER'),'?') <> 'CDC'
     OR NVL(SYS_CONTEXT('USERENV','CURRENT_SCHEMA'),'?') <> 'CDC'
  THEN RAISE_APPLICATION_ERROR(-20001,'Wrong target'); END IF;
  IF f IS NULL OR t IS NULL OR NOT (
    (f=0 AND t=1) OR (f=1 AND t=2) OR (f=2 AND t=3)
    OR (f=3 AND t=4) OR (f=4 AND t=3) OR (f BETWEEN 1 AND 4 AND t=0))
  THEN RAISE_APPLICATION_ERROR(-20002,'Invalid transition'); END IF;
  SELECT ENABLED,BATCH_SIZE,FLUSH_INTERVAL_SECONDS INTO e,b,s
    FROM CDC.CDC_STATS_TASK_CONFIG
   WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' FOR UPDATE NOWAIT;
  IF NVL(e,-1)<>enabled_for(f) OR NVL(b,-1)<>batch_for(f) OR NVL(s,-1)<>seconds_for(f)
  THEN RAISE_APPLICATION_ERROR(-20003,'Unexpected state'); END IF;
  e:=enabled_for(t); b:=batch_for(t); s:=seconds_for(t);
  UPDATE CDC.CDC_STATS_TASK_CONFIG
     SET ENABLED=e,BATCH_SIZE=b,FLUSH_INTERVAL_SECONDS=s
   WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
  IF SQL%ROWCOUNT<>1 THEN RAISE_APPLICATION_ERROR(-20004,'Unexpected count'); END IF;
  COMMIT;
EXCEPTION WHEN OTHERS THEN ROLLBACK; RAISE;
END;
/
EXIT SUCCESS ROLLBACK
```

## 4. 已有应用完整 SQL（固定版本）

以下链接为本轮应用实际源码。仅允许任务 LARGE_SCREEN_KAFKA_STATS、配置解析所得且与预检一致的单一业务 Topic、分区 0。进度行必须已存在，不授权初始化、过期缺口跳过或手工调用 Mapper。正常提交取 SELECT SYSDATE FROM DUAL 作为批次时间，旧位点 CAS 与统计增量同事务。无有效增量时可仅推进位点。单键影响最多一行，维度仅 SOURCE_DATA_SOURCE、TARGET_DB。

- [KafkaOffsetMapper.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/KafkaOffsetMapper.java) 读取位点和 CAS，禁止缺行初始化
- [CumulativeOverviewMapper.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/CumulativeOverviewMapper.java) 按任务累计
- [DailyOverviewMapper.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/DailyOverviewMapper.java) 按统计日
- [HourlyOverviewMapper.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/HourlyOverviewMapper.java) 按统计小时
- [DimCumulativeMapper.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/DimCumulativeMapper.java) 按维度类型和值
- [DimDailyMapper.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/mapper/DimDailyMapper.java) 按维度类型、值和日期
- [KafkaStatsBatchService.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/progress/KafkaStatsBatchService.java) 事务边界和批次时间
- [KafkaStatsResultWriter.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/algorithm/KafkaStatsResultWriter.java) 增量与键顺序
- [KafkaStatsConsumerEngine.java](https://github.com/acmilan1982/cdc-config-platform/blob/1910351414a274ab76f1f4b283118ca608a5ccd4/backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/kafka/consumer/KafkaStatsConsumerEngine.java) 启动定位、poll 上限和到期提交

## 5. 单次执行顺序

1. 在 develop 核对工作区和远端。仅允许 git fetch origin develop 并从 `1910351414a274ab76f1f4b283118ca608a5ccd4` 安全快进至启动指令指定的登记提交，已一致跳过。登记提交须为实时远端且唯一父提交为上述基准，差异仅本提示词和大屏 README。分叉、漂移、重复启动、版本不符或其他意外修改即停。既有 .claude/settings.local.json 不读取、不复制、不改动、不暂存。仓库外用 umask 077 新建受限证据目录，独占创建执行标记。禁止暂存、提交、推送。
2. JDK 8，复用已核验且后端输入未变的开发 JAR，缺失或无法证明一致时仅允许 backend 下 mvn package -DskipTests 一次，复核运行产物。前端用现有依赖 npm run dev。确认端口、浏览器工具、受限日志和单实例条件。所有检查通过才允许改变配置。按 §3 核对，保存配置、位点及五表全列有序快照。每次启用前只读查 Kafka 元数据（禁止自动建 Topic），确认身份、单分区及 beginning ≤ P ≤ end，预留保留期余量。首次要求存在积压。严禁改位点或另开消费者补证。每次重启核对上次停稳后的 P。启用后核对真实就绪位置与边界。
3. **A49**。0→1，按既有开发配置启动后端。核对加载 INFO 生效 100/3600、每字段各一次 WARN，原值、范围、生效值正确，多轮消费期间无重复，库内仍为 99/3601。就绪后观察约 10 秒即正常停止，核对未提前提交。未提交消息由后续实例从 P 续读。不等待一小时。其他矩阵引用历史证据，逐项标明未实测，不将代表性检查扩为 A49 全通过。
4. **A50 旧实例**。1→2，启动前端并预置浏览器网络观察。启动后端，确认 5000/60 和就绪，从消费线程启动时计时，就绪后尽早在首次到期前完成 2→3，并独立确认变更可见且 P 尚未推进。核对原进程未重载、仍按约 60 秒首次提交。观察到首个独立可见的位点推进后尽快正常停止后端，留出积压供下一阶段。记录停稳位点及快照。若错过变更窗口或数据提前耗尽，如实记缺口，禁止重造积压。
5. **A50 禁用和恢复**。3→4，启动后端，从应用就绪起观察至少 15 秒，确认禁用日志、无统计消费者线程、无位点和汇总变化，正常停止。4→3，启动后端，确认 1000/120、从已保存 P 续读。有持续待提交数据时，核对约 60 秒仍未写、约 120 秒到期后一次提交。独立确认后正常停止。两次计时按应用单调时间语义解释，记录实际采样误差、批后延迟和两端时钟偏差。无待提交进度时不要求空提交。无可观测新数据只记录配置与启动证据。核对启动日志、现有 Kafka max.poll.records 生效记录及可得实际切片，上限不代表每次取满，禁止用位点差反推单次 poll。不得开启可能泄密的额外调试。每段最多观察至预期首次到期后 60 秒，有积压且无进展则停查。
6. **恢复与 A63**。3→0，确认八列与初始一致，再启动最终后端 1000/60。前端全程只启动一次。从第 4 步起记录同一稳定服务窗口内的新提交、五表、API、页面时间线。不要把计划重启计为刷新失败。最终实例连续观察至少两次可见刷新，切换实际标签页隐藏超过 60 秒验证暂停，切回确认立即刷新并恢复周期。通过浏览器仅中止本页 Dashboard 请求验证首载失败、旧快照保留及解除后恢复，不替换响应、不干扰其他用户。核对首次成功、自然零值、刷新失败提示及恢复、更新时间与累计表 UPDATE_TIME、配置入口未增、日志查询默认状态与 Topic 来源不变。不得开启日志查询。若无自然样本则记缺口。
7. 对照迁移历史快照和本轮基准，独立只读一致性快照按任务、统计日、小时、源及目标维度核算，结合现有接入清单核对 Dashboard 原始值和页面格式。用位点和更新时间前后夹住请求，排除并发提交错窗。位点距离不能代替有效条数，历史积压不一定计入今日，缺少同输入独立账本时不宣称逐消息无漏重。记录前后汇总、可见提交、异常及结束积压，最长观测 15 分钟后按事实报告，不要求持续流量下强行追平。
8. **异常处理**。错误目标、锁冲突、身份/配置漂移、位点异常、重复实例、认证或事务故障、敏感输出、脚本报错或关键断言失败即停止后续阶段。仅正常停止本次可确证身份的进程（核实 PID、启动时刻和命令，SIGTERM，确认退出），不强杀。未提交配置回滚。若临时配置已提交，仅在能确认本轮归属、无并发改动、后端已停且独立复核符合最后状态时，用 §3 对应临时状态→0 恢复一次并复核。已是原值不重复写。身份不明、断连、结果不明或无法安全恢复时立即报告最后状态和残留，禁止盲改或自动重跑。未完成恢复不得宣告成功。应用提交保留。
9. 正常完成后保留恢复原配置的单实例前后端，统计消费者持续正常工作，提供实际地址、PID、停止命令和内外网验证边界。保留受限证据，禁止回传原始日志、消息体、完整配置或凭据。按 CLAUDE.md §22 中文回传版本、产物、各次配置前后值和恢复结果、时序、位点、五表/API/页面对照、未验证项、实际写入及进程状态和 AGENT_TASK_RESULT。仅聊天回传，不在仓库新增报告。停止等待复审。
