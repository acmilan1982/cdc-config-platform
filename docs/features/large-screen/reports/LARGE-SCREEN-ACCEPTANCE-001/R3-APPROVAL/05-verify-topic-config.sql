-- =====================================================================
-- R3 阶段一 · 05 启动消费者前校验解析口径（只读，失败即退出）
-- 目标：开发库 192.168.174.65:1521/prod.enmotech.com（用户/口令本地占位符注入）
-- 用法：sqlplus ... @05-verify-topic-config.sql <本轮测试Topic>
-- 校验：CDC_SERVER 唯一且启用；目标配置唯一且非空；解析值等于期望测试 Topic；
--       LARGE_SCREEN_KAFKA_STATS 配置唯一且 ENABLED=1
-- =====================================================================
DEFINE R3_EXPECTED_TOPIC = '&1'
WHENEVER SQLERROR EXIT FAILURE
SET SERVEROUTPUT ON
DECLARE
  v_servers  NUMBER;
  v_cfg_cnt  NUMBER;
  v_cfg_val  VARCHAR2(64);
  v_task_cnt NUMBER;
  v_enabled  NUMBER;
BEGIN
  SELECT COUNT(*) INTO v_servers FROM CDC_SERVER;
  IF v_servers <> 1 THEN
    RAISE_APPLICATION_ERROR(-20011, 'CDC_SERVER 行数=' || v_servers || '，期望 1');
  END IF;

  SELECT COUNT(*), MAX(CONFIG_VALUE) INTO v_cfg_cnt, v_cfg_val
    FROM CDC_SERVER_CONFIG
   WHERE SERVER_ID='Server001' AND CONFIG_KEY='server-log-topic-name';
  IF v_cfg_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20012, '目标配置行数=' || v_cfg_cnt || '，期望 1');
  END IF;
  IF v_cfg_val IS NULL OR TRIM(v_cfg_val) IS NULL THEN
    RAISE_APPLICATION_ERROR(-20013, '目标配置为空');
  END IF;
  IF v_cfg_val <> '&1' THEN
    RAISE_APPLICATION_ERROR(-20014, '解析 Topic=' || v_cfg_val || '，期望 &1');
  END IF;

  SELECT COUNT(*), MAX(ENABLED) INTO v_task_cnt, v_enabled
    FROM CDC_STATS_TASK_CONFIG WHERE TASK_CODE='LARGE_SCREEN_KAFKA_STATS';
  IF v_task_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20015, '任务配置行数=' || v_task_cnt || '，期望 1');
  END IF;
  IF v_enabled <> 1 THEN
    RAISE_APPLICATION_ERROR(-20016, '任务 ENABLED=' || v_enabled || '，期望 1');
  END IF;

  DBMS_OUTPUT.PUT_LINE('OK: resolver(target)=' || v_cfg_val
    || ' task=LARGE_SCREEN_KAFKA_STATS enabled=1');
END;
/
EXIT
