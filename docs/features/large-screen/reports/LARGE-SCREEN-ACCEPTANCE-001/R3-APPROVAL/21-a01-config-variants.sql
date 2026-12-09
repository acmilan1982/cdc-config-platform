-- =====================================================================
-- R3 阶段一 · 21 A01 异常/孤立配置变体（写，带校验，逐变体独立入口）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com（用户/口令本地占位符注入）
-- 用法：@21-a01-config-variants.sql <变体> <APPLY|RESTORE>
--   变体：v0 孤立配置 / v1 配置缺失 / v2 配置空白 / v3 配置重复 /
--         v4 两个中心端 / v5 零个中心端
--   每次 APPLY 前校验“前置状态”，不符即在提交前回滚退出；
--   每次 RESTORE 前校验“变体状态”，不符同样回滚退出。
-- 约定：本脚本运行期间 Server001 的 server-log-topic-name 应等于
--       lsacc-r3-a01b-20261209t1500（A01 变体段的当前测试 Topic）。
-- 启动与取证（关键）：
--   * 变体 APPLY 后直接启动测试进程，**不要执行 05**：05 是“期望正常启动”的
--     正常口径校验，会把无效配置提前拦下，导致看不到产品自身的暂停日志。
--   * v1..v5 通过条件：应用正常启动 + 产品 WARN（逐字）：
--       v1 大屏 Kafka 消费未启动，原因：中心端 Server001 缺少 CONFIG_KEY='server-log-topic-name' 配置
--       v2 大屏 Kafka 消费未启动，原因：中心端 Server001 的 CONFIG_KEY='server-log-topic-name' 配置为空白
--       v3 大屏 Kafka 消费未启动，原因：中心端 Server001 的 CONFIG_KEY='server-log-topic-name' 配置重复 2 条
--       v4 大屏 Kafka 消费未启动，原因：CDC_SERVER 登记了 2 个中心端，无法唯一确定日志 Topic
--       v5 大屏 Kafka 消费未启动，原因：CDC_SERVER 未登记任何中心端
--     且尾部 offsets 与五表 S/E/N 计数值相对 APPLY 快照无增量（行数不变也可能被更新）。
--   * v0 通过条件：应用正常启动（“大屏 Kafka 消费已启动 ... topic=...a01b...”），
--     无暂停 WARN；offsets 与五表 S/E/N 相对 APPLY 快照无增量。
--   * APPLY 前必须先停测试进程（尾部快照即“无增量”基线）；观察结束后停进程，
--     再以 RESTORE 的尾部输出对比：offsets 逐行相同、五表 S/E/N 三列相同；
--     SERVER_CNT/CFG_CNT 在 APPLY/RESTORE 间本就不同，不参与该比较。
--   * 观察完毕即停进程，再执行 RESTORE。
-- 影响：CDC_SERVER_CONFIG 0~2 行 / CDC_SERVER 0~1 行，每段结束 COMMIT。
-- 回滚：任一异常可直接运行 30-restore-all.sql。
-- =====================================================================
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON
DECLARE
  c_topic CONSTANT VARCHAR2(64) := 'lsacc-r3-a01b-20261209t1500';
  v_var   VARCHAR2(8) := '&1';
  v_mode  VARCHAR2(8) := '&2';
  v_cnt   NUMBER;
  v_val   VARCHAR2(64);
  v_n     NUMBER;
BEGIN
  IF v_mode NOT IN ('APPLY','RESTORE') THEN
    RAISE_APPLICATION_ERROR(-20048, '模式=' || v_mode || '，期望 APPLY 或 RESTORE');
  END IF;

  ------------------------------------------------------------------
  -- v0：其他 SERVER_ID 的孤立配置不参与选择（对照，不暂停）
  ------------------------------------------------------------------
  IF v_var = 'v0' THEN
    IF v_mode = 'APPLY' THEN
      SELECT COUNT(*), MAX(CONFIG_VALUE) INTO v_cnt, v_val
        FROM CDC_SERVER_CONFIG
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name'
         AND CONFIG_VALUE=c_topic;
      IF v_cnt <> 1 THEN
        RAISE_APPLICATION_ERROR(-20049, '前置不符：Server001 目标配置应为 1 行且等于测试 Topic');
      END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3OTH01';
      IF v_n <> 0 THEN
        RAISE_APPLICATION_ERROR(-20050, 'R3OTH01 已存在，前置不符');
      END IF;
      INSERT INTO CDC_SERVER_CONFIG
        (ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE)
      VALUES ('R3OTH01','GHOST01','# r3 orphan config','server-log-topic-name','lsacc-r3-orphan','0');
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20051, '孤立配置插入行数<>1');
      END IF;
    ELSE
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3OTH01';
      IF v_n <> 1 THEN
        RAISE_APPLICATION_ERROR(-20052, '恢复前置不符：R3OTH01 行数=' || v_n || '，期望 1');
      END IF;
      DELETE FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3OTH01';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20053, '删除 R3OTH01 行数<>1');
      END IF;
    END IF;

  ------------------------------------------------------------------
  -- v1：配置缺失 -> 暂停（缺少 CONFIG_KEY）
  ------------------------------------------------------------------
  ELSIF v_var = 'v1' THEN
    IF v_mode = 'APPLY' THEN
      SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name' AND CONFIG_VALUE=c_topic;
      IF v_cnt <> 1 THEN
        RAISE_APPLICATION_ERROR(-20054, '前置不符：目标配置应为 1 行且等于测试 Topic');
      END IF;
      DELETE FROM CDC_SERVER_CONFIG
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20055, '删除目标配置行数<>1');
      END IF;
    ELSE
      SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
      IF v_cnt <> 0 THEN
        RAISE_APPLICATION_ERROR(-20056, '恢复前置不符：目标配置行数=' || v_cnt || '，期望 0');
      END IF;
      INSERT INTO CDC_SERVER_CONFIG
        (ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE)
      VALUES ('001','Server001','# kafka 日志topic name','server-log-topic-name',c_topic,'0');
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20057, '恢复插入行数<>1');
      END IF;
    END IF;

  ------------------------------------------------------------------
  -- v2：配置空白 -> 暂停（配置为空白）
  ------------------------------------------------------------------
  ELSIF v_var = 'v2' THEN
    IF v_mode = 'APPLY' THEN
      SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name' AND CONFIG_VALUE=c_topic;
      IF v_cnt <> 1 THEN
        RAISE_APPLICATION_ERROR(-20058, '前置不符：目标配置应为 1 行且等于测试 Topic');
      END IF;
      UPDATE CDC_SERVER_CONFIG SET CONFIG_VALUE='   '
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20059, '置空白影响行数<>1');
      END IF;
    ELSE
      SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name'
         AND CONFIG_VALUE IS NOT NULL AND TRIM(CONFIG_VALUE) IS NULL;
      IF v_cnt <> 1 THEN
        RAISE_APPLICATION_ERROR(-20060, '恢复前置不符：空白配置行数=' || v_cnt || '，期望 1');
      END IF;
      UPDATE CDC_SERVER_CONFIG SET CONFIG_VALUE=c_topic
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20061, '恢复空白影响行数<>1');
      END IF;
    END IF;

  ------------------------------------------------------------------
  -- v3：配置重复 2 条 -> 暂停（配置重复 2 条）
  ------------------------------------------------------------------
  ELSIF v_var = 'v3' THEN
    IF v_mode = 'APPLY' THEN
      SELECT COUNT(*) INTO v_cnt FROM CDC_SERVER_CONFIG
       WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name' AND CONFIG_VALUE=c_topic;
      IF v_cnt <> 1 THEN
        RAISE_APPLICATION_ERROR(-20062, '前置不符：目标配置应为 1 行且等于测试 Topic');
      END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3DUP01';
      IF v_n <> 0 THEN
        RAISE_APPLICATION_ERROR(-20063, 'R3DUP01 已存在，前置不符');
      END IF;
      INSERT INTO CDC_SERVER_CONFIG
        (ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE)
      VALUES ('R3DUP01','Server001','# r3 duplicate','server-log-topic-name',c_topic,'0');
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20064, '重复配置插入行数<>1');
      END IF;
    ELSE
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3DUP01';
      IF v_n <> 1 THEN
        RAISE_APPLICATION_ERROR(-20065, '恢复前置不符：R3DUP01 行数=' || v_n || '，期望 1');
      END IF;
      DELETE FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3DUP01';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20066, '删除 R3DUP01 行数<>1');
      END IF;
    END IF;

  ------------------------------------------------------------------
  -- v4：CDC_SERVER 2 条 -> 暂停（登记了 2 个中心端）
  ------------------------------------------------------------------
  ELSIF v_var = 'v4' THEN
    IF v_mode = 'APPLY' THEN
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER;
      IF v_n <> 1 THEN
        RAISE_APPLICATION_ERROR(-20067, '前置不符：CDC_SERVER 行数=' || v_n || '，期望 1');
      END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER WHERE SERVER_ID='R3SVR2';
      IF v_n <> 0 THEN
        RAISE_APPLICATION_ERROR(-20068, 'R3SVR2 已存在，前置不符');
      END IF;
      INSERT INTO CDC_SERVER (SERVER_ID, SERVER_DESC, DATA_SOURCE_ID, FG_ACTIVE)
      VALUES ('R3SVR2','R3 第二中心端',NULL,'1');
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20069, '第二中心端插入行数<>1');
      END IF;
    ELSE
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER WHERE SERVER_ID='R3SVR2';
      IF v_n <> 1 THEN
        RAISE_APPLICATION_ERROR(-20070, '恢复前置不符：R3SVR2 行数=' || v_n || '，期望 1');
      END IF;
      DELETE FROM CDC_SERVER WHERE SERVER_ID='R3SVR2';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20071, '删除 R3SVR2 行数<>1');
      END IF;
    END IF;

  ------------------------------------------------------------------
  -- v5：CDC_SERVER 0 条 -> 暂停（未登记任何中心端）
  ------------------------------------------------------------------
  ELSIF v_var = 'v5' THEN
    IF v_mode = 'APPLY' THEN
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER;
      IF v_n <> 1 THEN
        RAISE_APPLICATION_ERROR(-20072, '前置不符：CDC_SERVER 行数=' || v_n || '，期望 1');
      END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
      IF v_n <> 0 THEN
        RAISE_APPLICATION_ERROR(-20077, '快照行 R3V5SNP1 已存在，前置不符（先 RESTORE 或跑 30）');
      END IF;
      -- 删除前按快照保存原中心端行（SERVER_DESC/DATA_SOURCE_ID/FG_ACTIVE 原值）
      INSERT INTO CDC_SERVER_CONFIG
        (ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE)
      SELECT 'R3V5SNP1', SERVER_ID, SERVER_DESC, 'r3-v5-snapshot', DATA_SOURCE_ID, FG_ACTIVE
        FROM CDC_SERVER WHERE SERVER_ID='Server001';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20078, '中心端快照行数=' || SQL%ROWCOUNT || '，期望 1');
      END IF;
      DELETE FROM CDC_SERVER WHERE SERVER_ID='Server001';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20073, '删除中心端行数=' || SQL%ROWCOUNT || '，期望 1');
      END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER;
      IF v_n <> 0 THEN
        RAISE_APPLICATION_ERROR(-20079, '删除后 CDC_SERVER 行数=' || v_n || '，期望 0');
      END IF;
    ELSE
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER;
      IF v_n <> 0 THEN
        RAISE_APPLICATION_ERROR(-20074, '恢复前置不符：CDC_SERVER 行数=' || v_n || '，期望 0');
      END IF;
      SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
      IF v_n <> 1 THEN
        RAISE_APPLICATION_ERROR(-20080, '快照行 R3V5SNP1 行数=' || v_n || '，期望 1');
      END IF;
      INSERT INTO CDC_SERVER (SERVER_ID, SERVER_DESC, DATA_SOURCE_ID, FG_ACTIVE)
      SELECT SERVER_ID, CONFIG_DESC, CONFIG_VALUE, IS_EDITABLE
        FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20075, '恢复中心端插入行数=' || SQL%ROWCOUNT || '，期望 1');
      END IF;
      DELETE FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
      IF SQL%ROWCOUNT <> 1 THEN
        RAISE_APPLICATION_ERROR(-20081, '快照行清理行数=' || SQL%ROWCOUNT || '，期望 1');
      END IF;
    END IF;

  ELSE
    RAISE_APPLICATION_ERROR(-20076, '未知变体=' || v_var || '，期望 v0..v5');
  END IF;

  COMMIT;
  DBMS_OUTPUT.PUT_LINE('OK: variant=' || v_var || ' mode=' || v_mode || ' committed');
EXCEPTION
  WHEN OTHERS THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('ROLLBACK: variant=' || v_var || ' mode=' || v_mode || ' : ' || SQLERRM);
    RAISE;
END;
/
PROMPT ===== A01 variants current state (read-only) =====
SELECT COUNT(*) AS SERVER_CNT FROM CDC_SERVER;
SELECT SERVER_ID, COUNT(*) AS CFG_CNT, MAX(CONFIG_VALUE) AS CFG_VAL
  FROM CDC_SERVER_CONFIG
 WHERE CONFIG_KEY='server-log-topic-name'
 GROUP BY SERVER_ID ORDER BY SERVER_ID;
PROMPT ---- offsets：APPLY 与 RESTORE 两次输出必须逐行相同 ----
SELECT TOPIC_NAME, PARTITION_ID, NEXT_OFFSET FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' ORDER BY TOPIC_NAME, PARTITION_ID;
PROMPT ---- 五表计数值：行数可能不变但既有行被 +1，必须比较 S/E/N 三列 ----
SELECT 'CUM' T, COUNT(*) CNT, SUM(SUCCESS_COUNT) S, SUM(ERROR_COUNT) E, SUM(TOTAL_COUNT) N
  FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL
SELECT 'DAILY', COUNT(*), SUM(SUCCESS_COUNT), SUM(ERROR_COUNT), SUM(TOTAL_COUNT)
  FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL
SELECT 'HOURLY', COUNT(*), NULL, NULL, SUM(TOTAL_COUNT)
  FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL
SELECT 'DIMCUM', COUNT(*), SUM(SUCCESS_COUNT), SUM(ERROR_COUNT), SUM(TOTAL_COUNT)
  FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL
SELECT 'DIMDAILY', COUNT(*), SUM(SUCCESS_COUNT), SUM(ERROR_COUNT), SUM(TOTAL_COUNT)
  FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
ORDER BY 1;
EXIT
