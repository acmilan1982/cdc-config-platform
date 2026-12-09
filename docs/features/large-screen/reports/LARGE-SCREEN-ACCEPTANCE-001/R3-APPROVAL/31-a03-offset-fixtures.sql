-- =====================================================================
-- R3 阶段一 · 31 A01/A03 位点夹具（写，带校验，逐步骤独立入口）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com（用户/口令本地占位符注入）
-- 用法：@31-a03-offset-fixtures.sql <步骤> <期望旧NEXT_OFFSET>
--   步骤：
--     A01B_RESET  ：删除 A01b 位点行（期望旧值=3）——配合 delete-records 做非零最早位置
--     A03_TO_0    ：A03 位点 旧值 -> 0      ——配合 delete-records 做“低于最早位置”
--     A03_TO_100  ：A03 位点 旧值 -> 100    ——做“高于末端”
--     A03_TO_8    ：A03 位点 旧值 -> 8      ——高位点演练后复位
--     A03_RESET   ：删除 A03 位点行（期望旧值=给定）——按当前最早位置重新初始化
--     A12_RESET   ：删除 A12 位点行（期望旧值=给定）——A12 空 Topic 竞态前清位点
--   每次执行前校验：该 Topic 位点行恰好 1 行且 NEXT_OFFSET 等于“期望旧值”，
--   否则在提交前回滚退出；影响行数<>1 亦回滚退出。
--   A01b 只在“非零最早位置”前执行 A01B_RESET；A03 系列在本段停止测试实例后执行。
-- 影响：CDC_STATS_KAFKA_OFFSET 0~1 行/次。
-- 回滚：30-restore-all.sql。
-- =====================================================================
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON
DECLARE
  c_a01b CONSTANT VARCHAR2(64) := 'lsacc-r3-a01b-20261209t1500';
  c_a03  CONSTANT VARCHAR2(64) := 'lsacc-r3-a03-20261209t1500';
  c_a12  CONSTANT VARCHAR2(64) := 'lsacc-r3-a12-20261209t1500';
  v_step VARCHAR2(16) := '&1';
  v_old  NUMBER        := &2;
  v_cnt  NUMBER;
  v_cur  NUMBER;
  v_topic VARCHAR2(64);
BEGIN
  IF v_step IN ('A01B_RESET') THEN
    v_topic := c_a01b;
  ELSIF v_step IN ('A03_TO_0','A03_TO_100','A03_TO_8','A03_RESET') THEN
    v_topic := c_a03;
  ELSIF v_step = 'A12_RESET' THEN
    v_topic := c_a12;
  ELSE
    RAISE_APPLICATION_ERROR(-20090, '未知步骤=' || v_step);
  END IF;

  SELECT COUNT(*), MAX(NEXT_OFFSET) INTO v_cnt, v_cur
    FROM CDC_STATS_KAFKA_OFFSET
   WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' AND TOPIC_NAME=v_topic AND PARTITION_ID=0;
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20091, v_topic || ' 位点行数=' || v_cnt || '，期望 1');
  END IF;
  IF v_cur <> v_old THEN
    RAISE_APPLICATION_ERROR(-20092, v_topic || ' 当前 NEXT_OFFSET=' || v_cur || '，期望旧值 ' || v_old);
  END IF;

  IF v_step = 'A01B_RESET' THEN
    DELETE FROM CDC_STATS_KAFKA_OFFSET
     WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' AND TOPIC_NAME=v_topic AND PARTITION_ID=0;
  ELSIF v_step = 'A03_TO_0' THEN
    UPDATE CDC_STATS_KAFKA_OFFSET SET NEXT_OFFSET=0
     WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' AND TOPIC_NAME=v_topic AND PARTITION_ID=0;
  ELSIF v_step = 'A03_TO_100' THEN
    UPDATE CDC_STATS_KAFKA_OFFSET SET NEXT_OFFSET=100
     WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' AND TOPIC_NAME=v_topic AND PARTITION_ID=0;
  ELSIF v_step = 'A03_TO_8' THEN
    UPDATE CDC_STATS_KAFKA_OFFSET SET NEXT_OFFSET=8
     WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' AND TOPIC_NAME=v_topic AND PARTITION_ID=0;
  ELSIF v_step = 'A03_RESET' THEN
    DELETE FROM CDC_STATS_KAFKA_OFFSET
     WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' AND TOPIC_NAME=v_topic AND PARTITION_ID=0;
  ELSIF v_step = 'A12_RESET' THEN
    DELETE FROM CDC_STATS_KAFKA_OFFSET
     WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' AND TOPIC_NAME=v_topic AND PARTITION_ID=0;
  END IF;

  IF SQL%ROWCOUNT <> 1 THEN
    RAISE_APPLICATION_ERROR(-20093, v_step || ' 影响行数=' || SQL%ROWCOUNT || '，期望 1');
  END IF;
  COMMIT;
  DBMS_OUTPUT.PUT_LINE('OK: ' || v_step || ' topic=' || v_topic || ' old=' || v_old);
EXCEPTION
  WHEN OTHERS THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('ROLLBACK: step=' || v_step || ' : ' || SQLERRM);
    RAISE;
END;
/
PROMPT ===== test-topic offsets now =====
SELECT TOPIC_NAME, PARTITION_ID, NEXT_OFFSET FROM CDC_STATS_KAFKA_OFFSET
 WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS' ORDER BY TOPIC_NAME, PARTITION_ID;
EXIT
