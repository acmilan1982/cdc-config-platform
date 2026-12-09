-- =====================================================================
-- R3 阶段一 · 30 测试现场恢复（写，带校验；异常时随时可先执行本脚本）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com（用户/口令本地占位符注入）
-- 作用：1) 日志 Topic 恢复为 cdc.sync.server.logs.v1
--       2) 若 v5 快照行 R3V5SNP1 存在（v5 APPLY 后未 RESTORE），先用快照还原 Server001 并核对，最后清理快照
--       3) 移除其余测试配置（R3DUP01/R3OTH01）与第二中心端（R3SVR2），确保 Server001 原行
--       4) 删除临时任务配置 LARGE_SCREEN_KAFKA_STATS
--       5) 删除测试任务在五表/位点表中的行；位点仅限本轮六个测试 Topic 名称与分区 0（基线均 0 行）
--       6) 提交前再核对基线（配置/中心端/任务配置/六表残留），不符整体回滚
-- 前置（人工/运维，不在本脚本内）：先停止 R3 测试实例 5200/5201，确认无监听。
-- 可运行状态：任一 A01 变体未 RESTORE 时（配置缺失/空白/重复、中心端 0/2 个）
--             亦可直接运行本脚本恢复到基线。
-- 安全校验（任一不满足则整体 ROLLBACK 退出，不删除任何数据）：
--   a) 六张表中不存在“非 LARGE_SCREEN_KAFKA_STATS”任务的行（防止误删真实数据）
--   b) 唯一配置行 001 的值属于测试集（lsacc-r3-*）或空白，或已是真实基线
--   c) CDC_SERVER 除 Server001/R3SVR2 外无其他中心端
--   d) server-log-topic-name 键下无未知 ID 的配置行
-- =====================================================================
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON
DECLARE
  c_task CONSTANT VARCHAR2(64) := 'LARGE_SCREEN_KAFKA_STATS';
  c_real CONSTANT VARCHAR2(64) := 'cdc.sync.server.logs.v1';
  v_foreign NUMBER;
  v_val     VARCHAR2(64);
  v_n       NUMBER;
  v_v5      NUMBER := 0;
BEGIN
  -- a) 六表不得含其他任务的数据
  SELECT NVL(SUM(c),0) INTO v_foreign FROM (
    SELECT COUNT(*) c FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE <> c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DAILY_OVERVIEW     WHERE TASK_CODE <> c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_HOURLY_OVERVIEW    WHERE TASK_CODE <> c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DIM_CUMULATIVE     WHERE TASK_CODE <> c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DIM_DAILY          WHERE TASK_CODE <> c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_KAFKA_OFFSET       WHERE TASK_CODE <> c_task
  );
  IF v_foreign <> 0 THEN
    RAISE_APPLICATION_ERROR(-20080,
      '检测到其他任务数据行=' || v_foreign || '，拒绝删除，请人工核对');
  END IF;

  -- b0) 若行 001 已存在，必须就是 Server001 的 server-log-topic-name 行，防止误覆盖
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG
   WHERE ID_SERVER_CONFIG='001'
     AND (SERVER_ID <> 'Server001' OR CONFIG_KEY <> 'server-log-topic-name');
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20084, '行 001 已存在但身份不符（非 Server001/server-log-topic-name），拒绝覆盖');
  END IF;

  -- b) 唯一配置行 001 的当前值必须属于测试集/空白/真实基线
  SELECT MAX(CONFIG_VALUE) INTO v_val FROM CDC_SERVER_CONFIG
   WHERE ID_SERVER_CONFIG='001';
  IF v_val IS NOT NULL AND TRIM(v_val) IS NOT NULL
     AND v_val <> c_real AND v_val NOT LIKE 'lsacc-r3-%' THEN
    RAISE_APPLICATION_ERROR(-20081,
      '配置 001 当前值=' || v_val || '，非测试值亦非真实基线，拒绝覆盖');
  END IF;

  -- c) CDC_SERVER 仅允许 Server001 与测试用 R3SVR2
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER
   WHERE SERVER_ID NOT IN ('Server001','R3SVR2');
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20082,
      '检测到未知中心端行=' || v_n || '，拒绝删除，请人工核对');
  END IF;

  -- d) server-log-topic-name 键下仅允许已知 ID
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY='server-log-topic-name'
     AND ID_SERVER_CONFIG NOT IN ('001','R3DUP01','R3OTH01');
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20083,
      '检测到未知 topic 配置行=' || v_n || '，拒绝删除，请人工核对');
  END IF;

  ------------------------------------------------------------------
  -- 恢复动作（校验全部通过后才执行）
  ------------------------------------------------------------------
  -- 1) 先用写前原值还原配置行 001（真实基线）
  MERGE INTO CDC_SERVER_CONFIG t
  USING (SELECT '001' AS ID_SERVER_CONFIG FROM DUAL) s
  ON (t.ID_SERVER_CONFIG = s.ID_SERVER_CONFIG)
  WHEN MATCHED THEN UPDATE SET
    SERVER_ID='Server001',
    CONFIG_DESC='# kafka 日志topic name',
    CONFIG_KEY='server-log-topic-name',
    CONFIG_VALUE=c_real,
    IS_EDITABLE='0'
  WHEN NOT MATCHED THEN INSERT
    (ID_SERVER_CONFIG, SERVER_ID, CONFIG_DESC, CONFIG_KEY, CONFIG_VALUE, IS_EDITABLE)
    VALUES ('001','Server001','# kafka 日志topic name','server-log-topic-name',c_real,'0');

  -- 2) 若 v5 快照行存在（v5 APPLY 后未 RESTORE）：先用快照还原 Server001，核对后再清理快照
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
  IF v_n = 1 THEN
    SELECT COUNT(*) INTO v_n FROM CDC_SERVER WHERE SERVER_ID='Server001';
    IF v_n <> 0 THEN
      RAISE_APPLICATION_ERROR(-20100,
        'v5 快照存在但 Server001 已存在(行数=' || v_n || ')，状态不一致，拒绝继续');
    END IF;
    INSERT INTO CDC_SERVER (SERVER_ID, SERVER_DESC, DATA_SOURCE_ID, FG_ACTIVE)
    SELECT SERVER_ID, CONFIG_DESC, CONFIG_VALUE, IS_EDITABLE
      FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
    IF SQL%ROWCOUNT <> 1 THEN
      RAISE_APPLICATION_ERROR(-20101, 'v5 快照还原 Server001 行数=' || SQL%ROWCOUNT || '，期望 1');
    END IF;
    SELECT COUNT(*) INTO v_n FROM CDC_SERVER WHERE SERVER_ID='Server001';
    IF v_n <> 1 THEN
      RAISE_APPLICATION_ERROR(-20102, 'v5 快照还原后 Server001 行数=' || v_n || '，期望 1');
    END IF;
    DELETE FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
    IF SQL%ROWCOUNT <> 1 THEN
      RAISE_APPLICATION_ERROR(-20103, 'v5 快照清理行数=' || SQL%ROWCOUNT || '，期望 1');
    END IF;
    v_v5 := 1;
  END IF;

  -- 3) 删除其余测试配置行（v5 快照已在第 2 步按原值还原后清理）
  DELETE FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG IN ('R3DUP01','R3OTH01');

  -- 4) 删除测试第二中心端；未经快照还原时按写前原值补回 Server001
  DELETE FROM CDC_SERVER WHERE SERVER_ID='R3SVR2';
  IF v_v5 = 0 THEN
    MERGE INTO CDC_SERVER t
    USING (SELECT 'Server001' AS SERVER_ID FROM DUAL) s
    ON (t.SERVER_ID = s.SERVER_ID)
    WHEN MATCHED THEN UPDATE SET
      SERVER_DESC='服务端注册自: Server001 IP: 3.3.0.168, 192.168.174.1, 10.0.0.4, 192.168.100.1, 192.168.1.130',
      DATA_SOURCE_ID='a31a1a6e542747ea8bcbfb12bd43b6b9',
      FG_ACTIVE='1'
    WHEN NOT MATCHED THEN INSERT (SERVER_ID, SERVER_DESC, DATA_SOURCE_ID, FG_ACTIVE)
      VALUES ('Server001',
              '服务端注册自: Server001 IP: 3.3.0.168, 192.168.174.1, 10.0.0.4, 192.168.100.1, 192.168.1.130',
              'a31a1a6e542747ea8bcbfb12bd43b6b9','1');
  END IF;

  -- 5) 删除临时任务配置
  DELETE FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE=c_task;

  -- 6) 删除测试统计；位点仅删除本轮六个测试 Topic 且分区 0 的行
  DELETE FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_DAILY_OVERVIEW      WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_HOURLY_OVERVIEW     WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_DIM_CUMULATIVE      WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_DIM_DAILY           WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_KAFKA_OFFSET
   WHERE TASK_CODE=c_task
     AND PARTITION_ID=0
     AND TOPIC_NAME IN (
       'lsacc-r3-a01-20261209t1500',
       'lsacc-r3-a01b-20261209t1500',
       'lsacc-r3-a02-20261209t1500',
       'lsacc-r3-a03-20261209t1500',
       'lsacc-r3-a04-20261209t1500',
       'lsacc-r3-a12-20261209t1500');

  -- 7) 提交前核对：恢复结果必须回到基线，否则整体回滚
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG
   WHERE CONFIG_KEY='server-log-topic-name';
  IF v_n <> 1 THEN
    RAISE_APPLICATION_ERROR(-20086, '恢复核对失败：server-log-topic-name 配置行数=' || v_n || '，期望 1');
  END IF;
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name' AND CONFIG_VALUE=c_real;
  IF v_n <> 1 THEN
    RAISE_APPLICATION_ERROR(-20085, '恢复核对失败：Server001 Topic 配置行数=' || v_n || '，期望 1');
  END IF;
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER;
  IF v_n <> 1 THEN
    RAISE_APPLICATION_ERROR(-20087, '恢复核对失败：CDC_SERVER 行数=' || v_n || '，期望 1');
  END IF;
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER WHERE SERVER_ID='Server001' AND FG_ACTIVE='1';
  IF v_n <> 1 THEN
    RAISE_APPLICATION_ERROR(-20088, '恢复核对失败：Server001 有效行数=' || v_n || '，期望 1');
  END IF;
  SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE=c_task;
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20089, '恢复核对失败：任务配置残留行数=' || v_n || '，期望 0');
  END IF;
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1';
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20094, '恢复核对失败：v5 快照行残留=' || v_n || '，期望 0');
  END IF;
  SELECT NVL(SUM(c),0) INTO v_n FROM (
    SELECT COUNT(*) c FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DAILY_OVERVIEW     WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_HOURLY_OVERVIEW    WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DIM_CUMULATIVE     WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DIM_DAILY          WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_KAFKA_OFFSET       WHERE TASK_CODE=c_task
  );
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20095, '恢复核对失败：测试任务残留行数=' || v_n || '，期望 0');
  END IF;

  COMMIT;
  DBMS_OUTPUT.PUT_LINE('OK: restore committed');
EXCEPTION
  WHEN OTHERS THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('ROLLBACK(no data changed): ' || SQLERRM);
    RAISE;
END;
/
PROMPT ===== restore verification =====
SELECT 'SERVER' T, COUNT(*) C FROM CDC_SERVER
UNION ALL SELECT 'TOPIC_CFG', COUNT(*) FROM CDC_SERVER_CONFIG
  WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name'
UNION ALL SELECT 'KAFKA_TASK_CFG', COUNT(*) FROM CDC_STATS_TASK_CONFIG
  WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'CUM', COUNT(*) FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'DAILY', COUNT(*) FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'HOURLY', COUNT(*) FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'DIMCUM', COUNT(*) FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'DIMDAILY', COUNT(*) FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'OFFSET', COUNT(*) FROM CDC_STATS_KAFKA_OFFSET WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'V5_SNAPSHOT', COUNT(*) FROM CDC_SERVER_CONFIG WHERE ID_SERVER_CONFIG='R3V5SNP1'
ORDER BY 1;

SELECT ID_SERVER_CONFIG, SERVER_ID, CONFIG_KEY, CONFIG_VALUE FROM CDC_SERVER_CONFIG
 WHERE CONFIG_KEY='server-log-topic-name' ORDER BY ID_SERVER_CONFIG;
SELECT SERVER_ID, FG_ACTIVE FROM CDC_SERVER ORDER BY SERVER_ID;
EXIT
