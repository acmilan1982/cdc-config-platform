-- =====================================================================
-- R3 阶段二 · 41 消费起点播种（写，可选，带校验）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com（用户/口令本地占位符注入）
-- 用途：控制真实 Topic cdc.sync.server.logs.v1 分区 0 首次从哪里开始消费。
--   用法：@41-phase2-seed-offset.sql <NEXT_OFFSET> <beginning> <end>
--     NEXT_OFFSET：欲播种的库内进度（整数）
--     beginning  ：播种时 kt.sh describe 得到的最早可读位点
--     end        ：播种时 kt.sh describe 得到的末端位点（endOffset）
--   取值建议（负责人决定，见 PHASE2-APPROVAL.md §4）：
--     方案 B（仅增量）：NEXT_OFFSET = end
--     方案 C（有界回补，推荐）：NEXT_OFFSET = end - N，N 建议 5000~100000
--     方案 A（最早全量回补）：不执行本脚本，由产品 open() 以 beginning 初始化
-- 前置：40-phase2-insert-task-config.sql 已执行（任务配置存在且 ENABLED=1）；
--       本任务五表与位点表均为 0 行（首次启用干净的现场）。
-- 校验（任一不满足则整体 ROLLBACK 退出，不写任何数据）：
--   a) 任务配置恰好 1 行且 ENABLED=1
--   b) 目标配置行 001 解析值 = cdc.sync.server.logs.v1（确认播种对象就是真实 Topic）
--   c) 该任务五表 + 位点表均为 0 行（拒绝在已有数据上播种，避免覆盖/混淆进度）
--   d) beginning <= NEXT_OFFSET <= end（越界即拒绝）
-- 影响：CDC_STATS_KAFKA_OFFSET +1 行（TASK_CODE=LARGE_SCREEN_KAFKA_STATS,
--       TOPIC_NAME=cdc.sync.server.logs.v1, PARTITION_ID=0, NEXT_OFFSET=参数）。
-- 回滚：43-phase2-restore.sql。
-- =====================================================================
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON
DECLARE
  c_task  CONSTANT VARCHAR2(64) := 'LARGE_SCREEN_KAFKA_STATS';
  c_real  CONSTANT VARCHAR2(64) := 'cdc.sync.server.logs.v1';
  v_next  NUMBER := &1;
  v_begin NUMBER := &2;
  v_end   NUMBER := &3;
  v_n     NUMBER;
  v_task  NUMBER;
  v_en    NUMBER;
  v_val   VARCHAR2(64);
BEGIN
  -- a) 任务配置唯一且启用
  SELECT COUNT(*), MAX(ENABLED) INTO v_task, v_en
    FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE=c_task;
  IF v_task <> 1 THEN
    RAISE_APPLICATION_ERROR(-20110, '任务配置行数=' || v_task || '，期望 1（请先执行 40）');
  END IF;
  IF v_en <> 1 THEN
    RAISE_APPLICATION_ERROR(-20111, '任务 ENABLED=' || v_en || '，期望 1');
  END IF;

  -- b) 播种对象就是真实 Topic
  SELECT MAX(CONFIG_VALUE) INTO v_val FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
  IF v_val IS NULL OR v_val <> c_real THEN
    RAISE_APPLICATION_ERROR(-20112, '当前解析 Topic=' || NVL(v_val,'<空>') || '，期望 ' || c_real);
  END IF;

  -- c) 五表 + 位点表必须为空（首次启用现场）
  SELECT NVL(SUM(c),0) INTO v_n FROM (
    SELECT COUNT(*) c FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DAILY_OVERVIEW     WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_HOURLY_OVERVIEW    WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DIM_CUMULATIVE     WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_DIM_DAILY          WHERE TASK_CODE=c_task
    UNION ALL SELECT COUNT(*) FROM CDC_STATS_KAFKA_OFFSET       WHERE TASK_CODE=c_task
  );
  IF v_n <> 0 THEN
    RAISE_APPLICATION_ERROR(-20113, '该任务已存在数据行=' || v_n || '，拒绝在既有数据上播种');
  END IF;

  -- d) 位点区间校验
  IF v_next < v_begin OR v_next > v_end THEN
    RAISE_APPLICATION_ERROR(-20114,
      'NEXT_OFFSET=' || v_next || ' 不在可读区间 [' || v_begin || ',' || v_end || ']');
  END IF;

  INSERT INTO CDC_STATS_KAFKA_OFFSET (
    TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, CREATE_TIME, UPDATE_TIME
  ) VALUES (
    c_task, c_real, 0, v_next, SYSDATE, SYSDATE
  );
  IF SQL%ROWCOUNT <> 1 THEN
    RAISE_APPLICATION_ERROR(-20115, '播种影响行数=' || SQL%ROWCOUNT || '，期望 1');
  END IF;

  COMMIT;
  DBMS_OUTPUT.PUT_LINE('OK: seed NEXT_OFFSET=' || v_next
    || ' (beginning=' || v_begin || ', end=' || v_end
    || ', 回补条数≈' || (v_end - v_next) || ')');
EXCEPTION
  WHEN OTHERS THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('ROLLBACK(no data changed): ' || SQLERRM);
    RAISE;
END;
/
PROMPT ===== offset now =====
SELECT TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' ORDER BY TOPIC_NAME, PARTITION_ID;
EXIT
