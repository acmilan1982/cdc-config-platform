-- ============================================================================
-- LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001
-- 审批包 O3：隔离 Schema 清理【清理】
-- 状态：仅审阅材料，禁止在第一阶段执行；必须在第三阶段经负责人对 O3 单独明确批准后执行，
--       O1/O2 批准不得推定 O3 获批，且不得与 Kafka 清理（K3）相互推定。
-- 审批状态：PENDING_APPROVAL（O3 未获批；GitHub 发布仅用于远程复审，不构成执行授权）。
-- 目标库：192.168.174.65:1521/prod.enmotech.com（Oracle 19c 开发库）
-- 执行身份：DBA 或负责人明确授权的具备 DROP USER/对象管理权限的管理员账号。
-- 权限未知项：既有只读证据仅确认 CDC 具备 CONNECT/DBA/RESOURCE 角色，未直接证明
--   DROP USER/DROP ANY TABLE 等具体系统权限（记录为 UNKNOWN）；执行前须先以另行批准的
--   只读权限查询确认，或由 DBA/明确授权的管理员执行（DROP TABLE 亦可由所有者 LSA03TR01 执行自身表）。
-- 凭据占位：无口令内嵌；仅删除精确用户名 LSA03TR01 及其 6 张精确表。
-- 目的：仅删除本次任务创建并经确认的隔离用户 LSA03TR01 与其自身 Schema 下 6 张同构表。
-- 范围与影响量：
--   * 精确删除表 6 张（含自动删除其 7 个索引与全部约束），删除用户 1 个；
--   * 不删除其他用户/Schema/对象，不使用通配符，不使用 CASCADE，不触碰 CDC 业务 Schema；
--   * 保留所有外部证据与历史验收材料（证据目录另行按约定处置，不由本脚本删除）。
-- 风险与不可回滚：
--   * DROP TABLE / DROP USER 均为 DDL，Oracle 隐式提交，执行后不可 ROLLBACK；
--   * 删除后隔离测试数据结构与数据永久丢失（仅测试夹具合成数据，不影响业务）；
--   * 若对象名/数量/归属与预期有任何不符，立即中止，不执行删除，回传现场等待人工确认。
-- 失败处理与恢复：
--   * 预检断言失败：停止执行，保留现场，不删除任何对象；
--   * 中途失败：立即停止后续语句，保留剩余对象并记录精准残留，提交负责人复审，不扩大删除范围；
--   * 本脚本无回滚 SQL；如删除后确需恢复，只能按 O1 重新走审批创建，禁止靠备份/其他业务表替代。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- STEP 1（管理员执行）：精确预检（硬断言，任一不符即中止，不删除）
-- ----------------------------------------------------------------------------
DECLARE
  v_cnt NUMBER;
BEGIN
  SELECT COUNT(*) INTO v_cnt FROM DBA_USERS WHERE USERNAME = 'LSA03TR01';
  IF v_cnt <> 1 THEN
    RAISE_APPLICATION_ERROR(-20101, 'ABORT_O3: user LSA03TR01 count=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TABLES
   WHERE OWNER = 'LSA03TR01'
     AND TABLE_NAME IN (
       'CDC_STATS_KAFKA_OFFSET',
       'CDC_STATS_CUMULATIVE_OVERVIEW',
       'CDC_STATS_DAILY_OVERVIEW',
       'CDC_STATS_DIM_CUMULATIVE',
       'CDC_STATS_DIM_DAILY',
       'CDC_STATS_HOURLY_OVERVIEW');
  IF v_cnt <> 6 THEN
    RAISE_APPLICATION_ERROR(-20102, 'ABORT_O3: expected 6 owned tables, got ' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_TABLES
   WHERE OWNER = 'LSA03TR01'
     AND TABLE_NAME NOT IN (
       'CDC_STATS_KAFKA_OFFSET',
       'CDC_STATS_CUMULATIVE_OVERVIEW',
       'CDC_STATS_DAILY_OVERVIEW',
       'CDC_STATS_DIM_CUMULATIVE',
       'CDC_STATS_DIM_DAILY',
       'CDC_STATS_HOURLY_OVERVIEW');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20103, 'ABORT_O3: unexpected owned tables=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_OBJECTS
   WHERE OWNER = 'LSA03TR01'
     AND OBJECT_TYPE NOT IN ('TABLE', 'INDEX');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20104, 'ABORT_O3: unexpected non-table/index objects=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_INDEXES
   WHERE OWNER = 'LSA03TR01'
     AND INDEX_NAME NOT IN (
       'PK_CDC_STATS_KAFKA_OFFSET',
       'PK_CDC_STATS_CUM_OVERVIEW',
       'PK_CDC_STATS_DAILY_OVERVIEW',
       'PK_CDC_STATS_DIM_CUMULATIVE',
       'PK_CDC_STATS_DIM_DAILY',
       'PK_CDC_STATS_HOURLY_OVERVIEW',
       'IDX_CDS_DIM_DA_TYPE_DATE');
  IF v_cnt <> 0 THEN
    RAISE_APPLICATION_ERROR(-20105, 'ABORT_O3: unexpected owned indexes=' || v_cnt);
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM DBA_INDEXES
   WHERE OWNER = 'LSA03TR01';
  IF v_cnt <> 7 THEN
    RAISE_APPLICATION_ERROR(-20106, 'ABORT_O3: expected 7 owned indexes, got ' || v_cnt);
  END IF;
END;
/

-- 预检明细留证（只读）：
SELECT USERNAME, ACCOUNT_STATUS, DEFAULT_TABLESPACE, TEMPORARY_TABLESPACE
  FROM DBA_USERS WHERE USERNAME = 'LSA03TR01';
SELECT TABLE_NAME FROM DBA_TABLES WHERE OWNER = 'LSA03TR01' ORDER BY TABLE_NAME;
SELECT OWNER, OBJECT_TYPE, OBJECT_NAME FROM DBA_OBJECTS
 WHERE OWNER = 'LSA03TR01' ORDER BY OBJECT_TYPE, OBJECT_NAME;

-- ----------------------------------------------------------------------------
-- STEP 2（管理员执行）：仅删除精确 6 张表（PURGE，无 CASCADE，无通配）
-- 说明：DDL 隐式提交、不可回滚。
-- ----------------------------------------------------------------------------
DROP TABLE LSA03TR01.CDC_STATS_KAFKA_OFFSET PURGE;
DROP TABLE LSA03TR01.CDC_STATS_CUMULATIVE_OVERVIEW PURGE;
DROP TABLE LSA03TR01.CDC_STATS_DAILY_OVERVIEW PURGE;
DROP TABLE LSA03TR01.CDC_STATS_HOURLY_OVERVIEW PURGE;
DROP TABLE LSA03TR01.CDC_STATS_DIM_CUMULATIVE PURGE;
DROP TABLE LSA03TR01.CDC_STATS_DIM_DAILY PURGE;

-- ----------------------------------------------------------------------------
-- STEP 3（管理员执行）：删除表后残留核对（只读；必须为 0，否则停止且不删用户）
-- ----------------------------------------------------------------------------
SELECT OWNER, OBJECT_TYPE, OBJECT_NAME
  FROM DBA_OBJECTS
 WHERE OWNER = 'LSA03TR01'
 ORDER BY OBJECT_TYPE, OBJECT_NAME;

-- 仅在 STEP 3 返回 0 行后，才能继续 STEP 4。

-- ----------------------------------------------------------------------------
-- STEP 4：删除精确隔离用户（不使用 CASCADE；若仍有对象 Oracle 会拒绝，需人工复核）
-- 说明：DDL 隐式提交、不可回滚。
-- ----------------------------------------------------------------------------
DROP USER LSA03TR01;

-- ----------------------------------------------------------------------------
-- STEP 5（管理员执行）：清理后最终核验（只读；必须为 0/0）
-- ----------------------------------------------------------------------------
SELECT COUNT(*) AS REMAINING_USER_COUNT
  FROM DBA_USERS WHERE USERNAME = 'LSA03TR01';
SELECT COUNT(*) AS REMAINING_OBJECT_COUNT
  FROM DBA_OBJECTS WHERE OWNER = 'LSA03TR01';
SELECT COUNT(*) AS REMAINING_SYNONYM_COUNT
  FROM DBA_SYNONYMS WHERE OWNER = 'LSA03TR01' OR TABLE_OWNER = 'LSA03TR01';

-- STEP 6（测试侧清理，不在数据库脚本内执行）：删除仓库外受限连接配置文件中的 LSA03TR01
-- 口令文件与临时构建副本事宜由第三阶段报告说明并单独记录；不得触碰仓库内历史材料。
