-- =====================================================================
-- R3 阶段二 · 43 现场恢复（写，带校验；异常时随时可先执行本脚本）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com（用户/口令本地占位符注入）
-- 前置（人工/运维，不在本脚本内）：先停止 5201 阶段二消费实例并确认无监听。
-- 作用（仅回收阶段二新增内容；阶段二不改 CDC_SERVER_CONFIG / CDC_SERVER）：
--   1) 删除临时任务配置 LARGE_SCREEN_KAFKA_STATS
--   2) 删除该任务在五张结果表中的行
--   3) 删除该任务在真实 Topic cdc.sync.server.logs.v1 分区 0 的位点行
--   4) 提交前核对回到基线（任务配置/五表/位点残留均为 0），不符整体回滚；
--      并核对 001 配置仍为真实基线 Topic、CDC_SERVER 仍唯一（确认未误伤）
-- 安全校验（任一不满足则整体 ROLLBACK 退出，不删除任何数据）：
--   a) 六张表中不存在“非 LARGE_SCREEN_KAFKA_STATS”任务的行（防误删真实数据）
--   b) 该任务的位点行只可能是真实 Topic 分区 0 的一种（防残留其他 Topic 时误删/漏删）
-- =====================================================================
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON
DECLARE
  c_task CONSTANT VARCHAR2(64) := 'LARGE_SCREEN_KAFKA_STATS';
  c_real CONSTANT VARCHAR2(64) := 'cdc.sync.server.logs.v1';
  v_foreign NUMBER;
  v_other   NUMBER;
  v_n       NUMBER;
  v_val     VARCHAR2(64);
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
    RAISE_APPLICATION_ERROR(-20120,
      '检测到其他任务数据行=' || v_foreign || '，拒绝删除，请人工核对');
  END IF;

  -- b) 本任务位点行只允许真实 Topic 分区 0；出现其他 Topic 视为异常，拒绝继续
  SELECT COUNT(*) INTO v_other FROM CDC_STATS_KAFKA_OFFSET
   WHERE TASK_CODE=c_task
     AND NOT (TOPIC_NAME=c_real AND PARTITION_ID=0);
  IF v_other <> 0 THEN
    RAISE_APPLICATION_ERROR(-20121,
      '检测到该任务非真实 Topic 分区 0 的位点行=' || v_other || '，拒绝继续，请人工核对');
  END IF;

  ------------------------------------------------------------------
  -- 恢复动作（校验全部通过后才执行）
  ------------------------------------------------------------------
  DELETE FROM CDC_STATS_TASK_CONFIG           WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_CUMULATIVE_OVERVIEW   WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_DAILY_OVERVIEW        WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_HOURLY_OVERVIEW       WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_DIM_CUMULATIVE        WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_DIM_DAILY             WHERE TASK_CODE=c_task;
  DELETE FROM CDC_STATS_KAFKA_OFFSET
   WHERE TASK_CODE=c_task AND TOPIC_NAME=c_real AND PARTITION_ID=0;

  -- 提交前核对：必须回到基线，否则整体回滚
  SELECT COUNT(*) INTO v_n FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE=c_task;
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20122, '恢复核对失败：任务配置残留行数=' || v_n || '，期望 0');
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
    RAISE_APPLICATION_ERROR(-20123, '恢复核对失败：本任务残留行数=' || v_n || '，期望 0');
  END IF;

  -- 确认未误伤真实基线：001 配置仍为真实 Topic、CDC_SERVER 仍唯一
  SELECT MAX(CONFIG_VALUE) INTO v_val FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
  IF v_val IS NULL OR v_val <> c_real THEN
    RAISE_APPLICATION_ERROR(-20124,
      '恢复后 001 配置=' || NVL(v_val,'<空>') || '，期望 ' || c_real || '，请人工核对');
  END IF;
  SELECT COUNT(*) INTO v_n FROM CDC_SERVER;
  IF v_n <> 1 THEN
    RAISE_APPLICATION_ERROR(-20125, '恢复后 CDC_SERVER 行数=' || v_n || '，期望 1');
  END IF;

  COMMIT;
  DBMS_OUTPUT.PUT_LINE('OK: phase2 restore committed (task config / five tables / real-topic offset removed)');
EXCEPTION
  WHEN OTHERS THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('ROLLBACK(no data changed): ' || SQLERRM);
    RAISE;
END;
/
PROMPT ===== restore verification =====
SELECT 'KAFKA_TASK_CFG' T, COUNT(*) C FROM CDC_STATS_TASK_CONFIG
  WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'CUM', COUNT(*) FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'DAILY', COUNT(*) FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'HOURLY', COUNT(*) FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'DIMCUM', COUNT(*) FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'DIMDAILY', COUNT(*) FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'OFFSET', COUNT(*) FROM CDC_STATS_KAFKA_OFFSET WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS'
UNION ALL SELECT 'TOPIC_CFG', COUNT(*) FROM CDC_SERVER_CONFIG
  WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name'
UNION ALL SELECT 'SERVER', COUNT(*) FROM CDC_SERVER
ORDER BY 1;
EXIT
