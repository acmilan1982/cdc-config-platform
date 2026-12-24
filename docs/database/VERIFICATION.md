# VERIFICATION — 只读核验方法与自检清单（项目数据库物理基线）
> 2026-12-24 中心端配置增量依据为[开发库迁移报告](../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)，其余核验日期沿用原记录。

> 文档状态：`APPROVED`
> 批准任务：PROJECT-DATABASE-BASELINE-APPROVAL-001
> 批准日期：2026-08-26
> 批准基线提交：35ca45d3fab23ac95c5fb42c6623cfb7589ce82a
> 核验时间：2026-08-26
> 数据库：Oracle 19c 开发库（192.168.174.65:1521/prod.enmotech.com）
> Schema：CDC
> 目的：给出可在 Oracle 19c 与当前普通只读账号权限边界下安全执行的元数据核验查询与文档自检清单；不得要求提升权限，无权限项提供降级方式。

---

## 1. 执行环境约定

- 连接：开发库连接命令（含账号密码）见 `CLAUDE.md` §11；本文件不重复输出连接密码。
- 执行前加载：`source /agent/cdc-config-platform/agent-env.sh`（提供 ORACLE_HOME / TNS_ADMIN / NLS_LANG / LD_LIBRARY_PATH / PATH）。
- 只允许：SELECT / WITH ... SELECT / 查询数据字典与少量样例；禁止任何写操作（见 §6）。
- 本项目基线核验对象清单：14 张表（见 `SCHEMA.md` §2）。

## 2. 表/对象清单

```sql
-- 目标表清单与 LAST_DDL_TIME（ALL_TABLES 无 LAST_DDL_TIME，需 LEFT JOIN ALL_OBJECTS）
SELECT o.OBJECT_NAME AS TABLE_NAME, t.NUM_ROWS, o.LAST_DDL_TIME
FROM ALL_TABLES t
LEFT JOIN ALL_OBJECTS o ON o.OWNER=t.OWNER AND o.OBJECT_NAME=t.TABLE_NAME AND o.OBJECT_TYPE='TABLE'
WHERE t.OWNER='CDC' AND t.TABLE_NAME IN (/* 14 张表清单 */)
ORDER BY o.OBJECT_NAME;

-- 表注释
SELECT TABLE_NAME, COMMENTS FROM ALL_TAB_COMMENTS WHERE OWNER='CDC' AND TABLE_TYPE='TABLE' AND TABLE_NAME IN (/* 14 张表 */) ORDER BY TABLE_NAME;
```

## 3. 字段类型、默认值与注释

```sql
SELECT c.TABLE_NAME, c.COLUMN_ID, c.COLUMN_NAME, c.DATA_TYPE, c.DATA_LENGTH,
       c.CHAR_LENGTH, c.CHAR_USED, c.DATA_PRECISION, c.DATA_SCALE, c.NULLABLE, c.DATA_DEFAULT,
       cc.COMMENTS
FROM ALL_TAB_COLUMNS c
LEFT JOIN ALL_COL_COMMENTS cc ON cc.OWNER=c.OWNER AND cc.TABLE_NAME=c.TABLE_NAME AND cc.COLUMN_NAME=c.COLUMN_NAME
WHERE c.OWNER='CDC' AND c.TABLE_NAME IN (/* 14 张表 */)
ORDER BY c.TABLE_NAME, c.COLUMN_ID;
```

> 降级说明：`DATA_DEFAULT`（默认值）在某些版本需 LONG 处理，可用 `SELECT TEXT FROM ALL_TAB_COLS` 降级读取；字符语义取 `CHAR_USED`（C=CHAR 语义 / B=BYTE 语义）。

## 4. 主键、唯一、Check、外键

```sql
SELECT ac.OWNER, ac.TABLE_NAME, ac.CONSTRAINT_NAME, ac.CONSTRAINT_TYPE, ac.STATUS,
       ac.SEARCH_CONDITION, acc.COLUMN_NAME, acc.POSITION
FROM ALL_CONSTRAINTS ac
LEFT JOIN ALL_CONS_COLUMNS acc ON acc.OWNER=ac.OWNER AND acc.CONSTRAINT_NAME=ac.CONSTRAINT_NAME AND acc.TABLE_NAME=ac.TABLE_NAME
WHERE ac.OWNER='CDC' AND ac.TABLE_NAME IN (/* 14 张表 */)
ORDER BY ac.TABLE_NAME, ac.CONSTRAINT_NAME, acc.POSITION;
```

- 外键专项：`SELECT ... FROM ALL_CONSTRAINTS WHERE CONSTRAINT_TYPE='R' AND TABLE_NAME IN (...)`；本项目 14 张使用表结果为 0 行。

## 5. 索引字段顺序、表达式与分区属性

```sql
SELECT ai.TABLE_NAME, ai.INDEX_NAME, ai.UNIQUENESS, ai.INDEX_TYPE, ai.STATUS, ai.FUNCTIONAL,
       aic.COLUMN_NAME, aic.COLUMN_POSITION, aic.DESCEND
FROM ALL_INDEXES ai
LEFT JOIN ALL_IND_COLUMNS aic ON aic.INDEX_OWNER=ai.OWNER AND aic.INDEX_NAME=ai.INDEX_NAME AND aic.TABLE_NAME=ai.TABLE_NAME
WHERE ai.OWNER='CDC' AND ai.TABLE_NAME IN (/* 14 张表 */)
ORDER BY ai.TABLE_NAME, ai.INDEX_NAME, aic.COLUMN_POSITION;
```

- 表达式索引：查 `ALL_IND_EXPRESSIONS`（WHERE INDEX_OWNER='CDC'）。
- 分区属性：`ALL_PART_INDEXES` / `ALL_IND_PARTITIONS`；本项目 14 张表无分区。

## 6. 表分区、子分区与 LOB

```sql
-- 分区（结果为 0 行表示未分区）
SELECT TABLE_NAME, PARTITION_NAME, HIGH_VALUE FROM ALL_TAB_PARTITIONS WHERE TABLE_OWNER='CDC' AND TABLE_NAME IN (/* 14 张表 */);
-- 子分区
SELECT TABLE_NAME, SUBPARTITION_NAME FROM ALL_TAB_SUBPARTITIONS WHERE TABLE_OWNER='CDC' AND TABLE_NAME IN (/* 14 张表 */);
-- LOB 段（注意 ALL_LOBS 无 INROW 列，避免误写）
SELECT TABLE_NAME, COLUMN_NAME, SEGMENT_NAME, TABLESPACE_NAME, CHUNK
FROM ALL_LOBS WHERE OWNER='CDC' AND TABLE_NAME IN (/* 14 张表 */) ORDER BY TABLE_NAME, COLUMN_NAME;
```

> 踩坑记录：ALL_LOBS 无 INROW 列；ALL_TABLES 无 LAST_DDL_TIME，需经 ALL_OBJECTS；字符型 LOB 的 CHAR_LENGTH 为 4000 上限占位，不代表实际最大长度。

## 7. 触发器、序列、视图与依赖关系

```sql
SELECT o.OBJECT_TYPE, o.OBJECT_NAME, o.STATUS
FROM ALL_OBJECTS o
WHERE o.OWNER='CDC' AND o.OBJECT_TYPE IN ('TRIGGER','SEQUENCE','VIEW','MATERIALIZED VIEW','PROCEDURE','FUNCTION','JOB')
ORDER BY o.OBJECT_TYPE, o.OBJECT_NAME;
-- 触发器依赖
SELECT * FROM ALL_TRIGGERS WHERE OWNER='CDC';
-- 依赖（引用本 Schema 对象的对象）
SELECT * FROM ALL_DEPENDENCIES WHERE OWNER='CDC' AND REFERENCED_OWNER='CDC';
```

## 8. LAST_DDL_TIME

见 §2 的 LAST_DDL_TIME 查询（LEFT JOIN ALL_OBJECTS，OBJECT_TYPE='TABLE'）。

## 9. 表统计信息与数据画像（只读）

```sql
-- 统计信息
SELECT TABLE_NAME, NUM_ROWS, BLOCKS, AVG_ROW_LEN, LAST_ANALYZED FROM ALL_TABLES WHERE OWNER='CDC' AND TABLE_NAME IN (/* 14 张表 */);
-- 精确计数（仅小表/可接受成本表，大表优先用统计信息或受控范围，见 §10）
SELECT 'CDC_LOG_ERROR' AS T, COUNT(*) AS CNT FROM CDC.CDC_LOG_ERROR;  -- 示例：小表精确
-- 码值分布（非敏感字段）
SELECT DATA_SOURCE_TYPE AS VAL, COUNT(*) FROM CDC.CDC_DATA_SOURCE GROUP BY DATA_SOURCE_TYPE ORDER BY 2 DESC;
```

> 大表成本原则：对大规模日志表（如 CDC_LOG_CORRECT）不做全表 COUNT，采用 `NUM_ROWS` 统计信息或受控范围查询（OBSERVED_ESTIMATED）；对小型表才做精确 COUNT（OBSERVED_EXACT）。精确/估算的区分与原因记录于 `DATA_PROFILE.md` 和 `reports/PROJECT-DATABASE-BASELINE-001.md`。

## 10. 数据库环境事实（只读）

```sql
SELECT BANNER_FULL FROM V$VERSION WHERE ROWNUM=1;
SELECT PROPERTY_NAME, PROPERTY_VALUE FROM DATABASE_PROPERTIES WHERE PROPERTY_NAME IN ('NLS_CHARACTERSET','NLS_NCHAR_CHARACTERSET','NLS_RDBMS_VERSION');
SELECT DBTIMEZONE AS DB_TZ, SESSIONTIMEZONE AS SESSION_TZ FROM DUAL;
```

### 10.1 中心端配置迁移核验（开发库）

依 §2～5 对照[配置项表](tables/CDC_SERVER_CONFIG.md)和[分类表](tables/CDC_SERVER_CONFIG_CATEGORY.md)，核对 11 列与 3 列的顺序、BYTE 长度、精度、空值、默认值、主键索引和新增九条注释。以下只读统计保留未匹配项，按实际环境与核验时点解释。

```sql
SELECT COUNT(*) AS total_rows,
       COUNT(CASE WHEN TRIM(c.category_id) IS NULL THEN 1 END) AS blank_refs,
       COUNT(CASE WHEN TRIM(c.category_id) IS NOT NULL
                   AND k.category_id IS NULL THEN 1 END) AS orphan_refs,
       COUNT(c.control_config) AS defined_controls
FROM CDC.CDC_SERVER_CONFIG c
LEFT JOIN CDC.CDC_SERVER_CONFIG_CATEGORY k ON k.category_id = c.category_id;
```

迁移时依次为 8、0、0、3。完整核验见[后检脚本](../features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/verify_post_readonly.sql)和[开发库迁移报告](../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)。该脚本依赖迁移时点与备份，日常核验不得假定业务值仍与当时一致。禁止输出配置原值。

## 11. 文档更新前后自检清单

必须重新读库核验的触发条件已收窄，见 `README.md` §6；普通业务规则调整、前端开发、后端非结构性开发、常规单元测试不得仅因“涉及数据库”强制重新连接数据库。

文档写入/更新必须完成以下检查，全部通过后才允许 Commit：

1. `SCHEMA.md` 当前使用表清单 = 用户确认的 14 张表，数量精确一致；
2. 14 张目标表每张恰好有一个 `tables/表名.md`，且不存在 `tables/CDC_CLIENT.md`；
3. 每个单表文件的字段集合、顺序、类型、可空性与数据库核验结果一致；
4. 主键、约束、索引字段顺序、分区属性与数据库核验结果一致；
5. `README.md`、`SCHEMA.md`、`RELATIONS.md` 与单表链接无断裂（相对链接可解析）；
6. 现行基线文档状态均为 `APPROVED`（2026-08-26 批准），无遗留 `DRAFT_PENDING_USER_REVIEW` 的现行基线文档；
7. 旧文档已加 `HISTORICAL_SUPERSEDED` 标识并指向新权威文档；
8. `DATA_PROFILE.md` 每条观测与负责人描述类型明确（OBSERVED_EXACT / OBSERVED_ESTIMATED / CONFIRMED_HARD_LIMIT / CONFIRMED_EXPECTED_SCALE / UNVERIFIED_ASSUMPTION / PENDING_CONFIRMATION / PENDING_DECISION）；
9. 不含连接密码、字段密码值、RAW_MESSAGE、LOG_DETAIL 或敏感样例数据；
10. 没有业务代码、Feature 文档、配置和测试文件 diff（`git status` 核对）；
11. `git diff --check` 通过（无空白错误）；
12. Markdown 表格、标题、相对链接和文件命名一致。

## 12. 数据库只读边界（禁止项）

核验全程严格禁止：INSERT/UPDATE/DELETE/MERGE、CREATE/ALTER/DROP/TRUNCATE/COMMENT ON、存储过程/函数/包调用（写语义）、匿名 PL/SQL 写块、LOCK TABLE、统计信息收集/修改、任何 ZooKeeper 读写、启动/停止/重启业务进程。核验只读，不改变任何数据库状态。

## 13. 文档级变更记录

| 日期 | 变更 | 依据 |
|---|---|---|
| 2026-08-26 | 建立只读核验方法基线（DRAFT_PENDING_USER_REVIEW） | PROJECT-DATABASE-BASELINE-001 只读核验 |
| 2026-08-26 | R1：同步重新读库触发条件（见 README §6）与 PENDING_DECISION 类型 | PROJECT-DATABASE-BASELINE-001-R1 修订 |
| 2026-08-26 | 批准：项目级数据库基线正式批准收口（APPROVED） | PROJECT-DATABASE-BASELINE-APPROVAL-001 批准 |
| 2026-12-24 | 新增分类引用及列定义核验方法。 | [开发库迁移报告](../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md) |
