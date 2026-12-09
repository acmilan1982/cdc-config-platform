-- =====================================================================
-- R3 阶段一 · 20-a01b 日志 Topic：lsacc-r3-a01-20261209t1500 -> lsacc-r3-a01b-20261209t1500（写，带校验）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com（用户/口令本地占位符注入）
-- 前置：目标配置恰好 1 行，且当前值（非空）必须等于写前原值 lsacc-r3-a01-20261209t1500
-- 用途：仅用于“期望正常启动”的场景；无效配置变体不走本脚本/不走 05，见 21。
-- 影响：CDC_SERVER_CONFIG 1 行
-- 回滚：30-restore-all.sql
-- =====================================================================
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON
DECLARE
  v_cnt NUMBER;
  v_cur VARCHAR2(64);
BEGIN
  SELECT COUNT(*), MAX(CONFIG_VALUE) INTO v_cnt, v_cur
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20035, '目标配置行数=' || v_cnt || '，期望 1');
  END IF;
  IF v_cur IS NULL OR v_cur <> 'lsacc-r3-a01-20261209t1500' THEN
    RAISE_APPLICATION_ERROR(-20034, '当前值=' || v_cur || '，与写前原值 lsacc-r3-a01-20261209t1500 不符');
  END IF;

  UPDATE CDC_SERVER_CONFIG SET CONFIG_VALUE='lsacc-r3-a01b-20261209t1500'
   WHERE ID_SERVER_CONFIG='001'
     AND SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name'
     AND CONFIG_VALUE='lsacc-r3-a01-20261209t1500';
  IF SQL%ROWCOUNT <> 1 THEN
    RAISE_APPLICATION_ERROR(-20033, '更新影响行数=' || SQL%ROWCOUNT || '，期望 1（原值可能已变化）');
  END IF;
  SELECT MAX(CONFIG_VALUE) INTO v_cur FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
  IF v_cur IS NULL OR v_cur <> 'lsacc-r3-a01b-20261209t1500' THEN
    RAISE_APPLICATION_ERROR(-20095, '更新后核对值=' || v_cur || '，期望 lsacc-r3-a01b-20261209t1500');
  END IF;
  COMMIT;
  DBMS_OUTPUT.PUT_LINE('OK: lsacc-r3-a01-20261209t1500 -> lsacc-r3-a01b-20261209t1500');
EXCEPTION
  WHEN OTHERS THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('ROLLBACK: ' || SQLERRM);
    RAISE;
END;
/
PROMPT ===== verify =====
SELECT SERVER_ID, CONFIG_KEY, CONFIG_VALUE FROM CDC_SERVER_CONFIG
 WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
EXIT
