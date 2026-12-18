# LARGE-SCREEN-KAFKA-FLUSH-DB-EXPAND-001 · 备份、校验与失败恢复（R2 修订工作副本）

状态：PENDING_APPROVAL（R2 工作副本，最高状态“R2 工作副本离线验证完成，待复审和发布”；仅审批材料，不构成数据库执行授权）。本轮仅离线修订与静态复核，并仅使用合成数据离线运行文档中的 Python 解码器；未连接 Oracle、Kafka、ZooKeeper，未执行任何 SQL/PL/SQL，未进行真实备份、恢复或迁移。以下命令均由人工在获得相应执行授权后经批准的连接方式执行；不包含连接命令、密码或密钥。生产执行时必须将 `<OWNER>`、`<ENV>`、`<APPROVAL_ROUND>`、`<SECURE_PATH>` 等占位符替换为已核对的生产实际值，禁止把开发库值当作生产默认值。

## 1. 配置定义与原值备份（包 A / 包 B 执行前均需完成）

### 1.1 备份内容与保存要求

对目标表 `<OWNER>.CDC_STATS_TASK_CONFIG` 至少备份：

1. 表 DDL 与对象元数据：列定义、默认值、注释、约束、约束列、索引及主键。
2. 全部任务配置行的全部可见列原值（不得只导出部分列；包 A 未执行时为 12 列，包 A 完成后为 13 列，导出器按 `ALL_TAB_COLS` 动态读取全部可见列）。
3. 备份时的只读计数、主键唯一性与对象状态快照，用于核对备份完整性。

备份保存要求：

- 按环境与审批轮次受限保存：建议目录 `<SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/`，例如开发库与生产库分别使用独立 `<ENV>` 目录，每次审批轮次独立子目录；禁止开发库与生产库备份混放。
- 目录权限建议 `700`、文件权限 `600`，仅限审批人与执行人访问；备份文件与校验清单（`sha256sum` 输出）单独记录并随审批材料留存；按批准的保存期限保管，到期按安全流程销毁。
- 不包含数据库密码或连接凭据；不得用历史日志/历史报表替代配置表原值备份。
- 所有只读导出脚本须在**独立新的 SQL*Plus 会话**执行；脚本成功判定为：会话退出码为 0、输出无 `ORA-`/`PLS-`/`SP2-` 错误、且对应最终成功标识恰好出现一次。中间输出不代表成功；任何错误须保留日志、停止，不自动重试。

### 1.2 参考元数据导出脚本（人工执行，非自动执行）

```sql
-- 在已核验身份的只读会话中执行；请将 <OWNER> 与 <SECURE_PATH> 等占位符替换为经批准的值。
-- 独立新会话；成功判定：退出码 0、无 ORA-/PLS-/SP2- 错误、且最终 BACKUP_METADATA 成功标识恰好一次。
SET ECHO OFF
SET FEEDBACK OFF
SET PAGESIZE 0
SET LINESIZE 32767
SET LONG 1000000
SET LONGCHUNKSIZE 32767
SET TRIMSPOOL ON
SET HEADING ON
SET COLSEP '|'
SET DEFINE OFF
WHENEVER OSERROR EXIT FAILURE ROLLBACK
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

-- 1) 表 DDL
SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_ddl_before.txt
SELECT DBMS_METADATA.GET_DDL('TABLE', 'CDC_STATS_TASK_CONFIG', '<OWNER>') FROM dual;
SPOOL OFF

-- 2) 列定义与默认值
SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_columns_before.txt
SELECT column_id, column_name, data_type, data_length, data_precision, data_scale,
       nullable, data_default
  FROM all_tab_cols
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
   AND hidden_column = 'NO'
 ORDER BY column_id;
SPOOL OFF

-- 3) 列注释
SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_comments_before.txt
SELECT column_name, comments
  FROM all_col_comments
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY column_name;
SPOOL OFF

-- 4) 约束与约束列
SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_constraints_before.txt
SELECT constraint_name, constraint_type, status, validated, generated,
       search_condition_vc, r_constraint_name, delete_rule
  FROM all_constraints
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY constraint_name;
SPOOL OFF

SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_cons_columns_before.txt
SELECT constraint_name, column_name, position
  FROM all_cons_columns
 WHERE owner = '<OWNER>'
   AND table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY constraint_name, position;
SPOOL OFF

-- 5) 索引信息
SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_indexes_before.txt
SELECT i.index_name, i.uniqueness, i.status, i.index_type,
       ic.column_name, ic.column_position
  FROM all_indexes i
  LEFT JOIN all_ind_columns ic
    ON ic.index_owner = i.owner
   AND ic.index_name = i.index_name
 WHERE i.table_owner = '<OWNER>'
   AND i.table_name = 'CDC_STATS_TASK_CONFIG'
 ORDER BY i.index_name, ic.column_position;
SPOOL OFF

-- 6) 主键与约束状态分类只读依据
SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_pk_and_batch_state_before.txt
SELECT con.constraint_name, con.constraint_type, con.status, con.validated,
       con.generated, con.search_condition_vc,
       cc.position, cc.column_name
  FROM all_constraints con
  LEFT JOIN all_cons_columns cc
    ON cc.owner = con.owner
   AND cc.table_name = con.table_name
   AND cc.constraint_name = con.constraint_name
 WHERE con.owner = '<OWNER>'
   AND con.table_name = 'CDC_STATS_TASK_CONFIG'
   AND con.constraint_name IN ('CK_CDC_STATS_CFG_BATCH', 'CK_CDC_STATS_CFG_BATCH_TASK')
 ORDER BY con.constraint_name, cc.position;
SPOOL OFF

PROMPT === BACKUP METADATA COMPLETE ===
PROMPT LSKAFKA_FLUSH_DB_EXPAND_001_BACKUP_METADATA_SUCCESS_MARKER
EXIT 0
```

### 1.3 原值无损导出与离线解码核验方法（离线编写，未实际验证）

原值导出不得使用固定分隔符拼接且不转义的简单 `SELECT ... TO_CHAR` 文本（该方式无法区分 NULL 与同名文本、无法保留换行/尾空格/分隔符，并受客户端列宽与字符集转换影响）。以下参考方法按可见列动态导出，做到可无损还原全部原值，再由离线解码器逐项核验。

无损导出格式约定（每行均为 ASCII，行内不出现未转义分隔符）：

- `HEADER|SCHEMA=1|OWNER=...|TABLE=...|DB_CHARSET=...|NLS_NUMERIC_CHARACTERS=...|EXPORTED_AT=...|COLUMN_COUNT=n`
- `COLUMN|<position>|<name>|<data_type>|<data_length>|<precision>|<scale>|<nullable>|DEFAULT=<token>`
- `PK|<position>|<column_name>`
- `ROW_BEGIN|<row_no>|<pk_token1>|<pk_token2>...`
- `FIELD|<row_no>|<column_name>|<token>`（按 `COLUMN` 顺序每行一字段）
- `ROW_END|<row_no>|<SHA256_HEX_OF_CANONICAL_ROW>`
- `COUNT|ROWS|<n>`、`COUNT|DISTINCT_PK|<m>`
- `TABLE_END|COLUMNS=<n>|ROWS=<n>`

字段 token 规则：

- `N` 表示 SQL NULL；文本值 `NULL` 编码为 `T4:4E554C4C`，与 NULL 严格区分。
- `T<byte_len>:<UPPER_HEX>` 表示字符值（`LENGTHB` 与 `UTL_RAW.CAST_TO_RAW`，保留尾空格、换行、分隔符、中文等原始字节）。
- `M<byte_len>:<UPPER_HEX>` 表示数值（`TO_CHAR(col,'TM9')` 的文本字节，HEADER 同时记录会话 `NLS_NUMERIC_CHARACTERS`）。
- `D<byte_len>:<UPPER_HEX>` 表示日期（`TO_CHAR(col,'YYYY-MM-DD HH24:MI:SS')` 的字节）。
- 单条 SQL 字符串以长度前缀定界，字段间与行间不使用裸分隔符，因此换行、`|`、中文、尾空格、文本 `NULL` 均不会产生歧义。
- 单行长度在数据库输出前检查，超过 30000 字节即报错停止（不得截断）；SQL*Plus 设置 `LINESIZE 32767`（`DBMS_OUTPUT.PUT_LINE` 单行上限亦为 32767 字节，30000 为保守余量），并禁止中间错误后输出成功标识。
- 字段 token 的 SQL 表达式为 SQL `VARCHAR2`，标准上限 4000 字节，`RAWTOHEX` 使原始字节膨胀为 2 倍十六进制字符；`UTL_RAW.CAST_TO_RAW`/SQL `RAW` 亦受 2000 字节上限约束。本工作副本显式将 token 原始值上限设为 1900 字节（token 最大约 3807 字节 < 4000），并以 `DBMS_SQL.DEFINE_COLUMN` 第四参数 `column_size=4000` 与 `VARCHAR2(4000)` 变量容量对齐；读取后校验 token 声明长度、十六进制内容与完整长度，无法证明完整即终止，不把变量容量当作 SQL 可返回长度，也不生成可被误判成功的截断备份。超限原值由 SQL 表达式返回 `!OVER_LIMIT` 哨兵并在 PL/SQL 中显式失败。
- 动态查询最外层追加 `ORDER BY RN`，保证导出行按完整主键的 `ROW_NUMBER` 顺序稳定输出；解码器仍按 `ROW_BEGIN` 的行号从 1 开始、连续且有序严格校验，不在客户端重排掩盖错误。
- 行校验和为按列顺序对 `列名=token;` 串联字符串计算 `RAWTOHEX(STANDARD_HASH(canon,'SHA256'))`；离线解码器用相同规则重算核对。
- 只导出全部可见列（12 或 13 列）；不在脚本中写死只导出旧 12 列；遇到不支持的数据类型或主键缺失即报错停止，不静默丢列。

参考导出脚本（人工在独立新会话、获批只读连接下执行；`<OWNER>`、`<SECURE_PATH>`、`<ENV>`、`<APPROVAL_ROUND>`、`<TIMESTAMP>` 由人工替换；本脚本未实际执行验证）：

```sql
-- 独立新会话；成功判定：退出码 0、无 ORA-/PLS-/SP2- 错误、且最终 BACKUP_ROWS 成功标识恰好一次。
SET ECHO OFF
SET FEEDBACK OFF
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 32767
SET PAGESIZE 0
SET TRIMSPOOL ON
SET HEADING OFF
SET VERIFY OFF
SET DEFINE OFF
WHENEVER OSERROR EXIT FAILURE ROLLBACK
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SPOOL <SECURE_PATH>/<ENV>/<APPROVAL_ROUND>/<TIMESTAMP>/CDC_STATS_TASK_CONFIG_rows_before.txt
SET TRANSACTION READ ONLY;

DECLARE
  c_owner CONSTANT VARCHAR2(128) := '<OWNER>';
  c_table CONSTANT VARCHAR2(128) := 'CDC_STATS_TASK_CONFIG';
  c_token_max_bytes CONSTANT INTEGER := 4000;
  c_token_raw_max_bytes CONSTANT INTEGER := 1900;
  c_line_max_bytes CONSTANT INTEGER := 30000;
  v_q CONSTANT VARCHAR2(1) := '''';
  TYPE t_str_arr IS TABLE OF VARCHAR2(32767) INDEX BY PLS_INTEGER;
  TYPE t_seen_map IS TABLE OF PLS_INTEGER INDEX BY VARCHAR2(32767);
  TYPE t_num_arr IS TABLE OF PLS_INTEGER INDEX BY PLS_INTEGER;
  v_col_name t_str_arr;
  v_col_type t_str_arr;
  v_col_len t_str_arr;
  v_col_prec t_str_arr;
  v_col_scale t_str_arr;
  v_col_null t_str_arr;
  v_col_def t_str_arr;
  v_tok_expr t_str_arr;
  v_col_cnt INTEGER := 0;
  v_pk_col_idx t_num_arr;
  v_row_tokens t_str_arr;
  v_field_lines t_str_arr;
  v_pk_cnt INTEGER := 0;
  v_pk_order VARCHAR2(4000);
  v_charset VARCHAR2(128);
  v_nls_num VARCHAR2(128);
  v_nls_lang VARCHAR2(128);
  v_exported_at VARCHAR2(128);
  v_pos NUMBER;
  v_name VARCHAR2(128);
  v_type VARCHAR2(128);
  v_len NUMBER;
  v_prec NUMBER;
  v_sc NUMBER;
  v_null VARCHAR2(4);
  v_def VARCHAR2(4000);
  v_pk_name VARCHAR2(128);
  v_tok_expr_sql VARCHAR2(32767);
  v_sql VARCHAR2(32767);
  v_cur INTEGER;
  v_exec INTEGER;
  v_rn NUMBER;
  v_tok_val VARCHAR2(4000);
  v_canon VARCHAR2(32767);
  v_row_hash VARCHAR2(64);
  v_begin_line VARCHAR2(32767);
  v_field_line VARCHAR2(32767);
  v_pk_key VARCHAR2(32767);
  v_rows INTEGER := 0;
  v_row_count INTEGER;
  v_distinct_pk INTEGER;
  v_seen t_seen_map;
  v_tag VARCHAR2(1);
  v_i INTEGER;
  CURSOR c_cols IS
    SELECT column_id, column_name, data_type, data_length, data_precision, data_scale,
           nullable, data_default
      FROM all_tab_cols
     WHERE owner = c_owner
       AND table_name = c_table
       AND hidden_column = 'NO'
     ORDER BY column_id;
  CURSOR c_pk IS
    SELECT cc.position, cc.column_name
      FROM all_constraints con
      JOIN all_cons_columns cc
        ON cc.owner = con.owner
       AND cc.table_name = con.table_name
       AND cc.constraint_name = con.constraint_name
     WHERE con.owner = c_owner
       AND con.table_name = c_table
       AND con.constraint_type = 'P'
     ORDER BY cc.position;

  PROCEDURE fail(p_msg VARCHAR2) IS
  BEGIN
    RAISE_APPLICATION_ERROR(-20001, '[BACKUP-ROWS] ' || p_msg);
  END;

  PROCEDURE emit_line(p_line VARCHAR2) IS
  BEGIN
    IF p_line IS NULL THEN
      fail('输出行为空，停止导出');
    END IF;
    IF LENGTHB(p_line) > c_line_max_bytes THEN
      fail('输出行超过长度上限，停止导出: bytes=' || LENGTHB(p_line) ||
           ', max=' || c_line_max_bytes);
    END IF;
    DBMS_OUTPUT.PUT_LINE(p_line);
  END;

  PROCEDURE assert_fetched_token(
    p_tok VARCHAR2,
    p_expected_tag VARCHAR2,
    p_col_name VARCHAR2
  ) IS
    v_colon PLS_INTEGER;
    v_prefix VARCHAR2(64);
    v_declared INTEGER;
    v_expected_len INTEGER;
    v_hex VARCHAR2(8192);
  BEGIN
    IF p_tok IS NULL THEN
      fail('字段 token 为空（未读取到值），停止导出: ' || p_col_name);
    END IF;
    IF p_tok = 'N' THEN
      RETURN;
    END IF;
    IF p_tok = '!OVER_LIMIT' THEN
      fail('字段原值超过无损导出字节上限（原始值 > ' || c_token_raw_max_bytes ||
           ' 字节，hex 膨胀受 SQL VARCHAR2 4000/RAW 2000 限制），停止导出: ' || p_col_name);
    END IF;
    IF LENGTHB(p_tok) > c_token_max_bytes THEN
      fail('字段 token 超过 SQL/缓冲区字节上限，停止导出: ' || p_col_name);
    END IF;
    v_colon := INSTR(p_tok, ':');
    IF v_colon <= 2 THEN
      fail('字段 token 格式无效或被截断，停止导出: ' || p_col_name || ' ' ||
           SUBSTR(p_tok, 1, 80));
    END IF;
    IF SUBSTR(p_tok, 1, 1) <> p_expected_tag THEN
      fail('字段 token 类型标记不符，停止导出: ' || p_col_name);
    END IF;
    v_prefix := SUBSTR(p_tok, 2, v_colon - 2);
    IF NOT REGEXP_LIKE(v_prefix, '^[0-9]+$') THEN
      fail('字段 token 长度前缀无效，停止导出: ' || p_col_name);
    END IF;
    v_declared := TO_NUMBER(v_prefix);
    IF v_declared < 1 OR v_declared > c_token_raw_max_bytes THEN
      fail('字段 token 声明长度无效或超出安全字节上限，停止导出: ' || p_col_name ||
           ' declared=' || v_prefix);
    END IF;
    v_expected_len := v_colon + 2 * v_declared;
    IF LENGTHB(p_tok) <> v_expected_len THEN
      fail('字段 token 实际长度与声明不一致（可能截断），停止导出: ' || p_col_name ||
           ' actual=' || LENGTHB(p_tok) || ' expected=' || v_expected_len);
    END IF;
    v_hex := SUBSTR(p_tok, v_colon + 1);
    IF v_hex IS NULL OR NOT REGEXP_LIKE(v_hex, '^[0-9A-F]+$')
       OR LENGTH(v_hex) <> 2 * v_declared THEN
      fail('字段 token 十六进制内容无效，停止导出: ' || p_col_name);
    END IF;
  END;

  FUNCTION hex_token(p_val VARCHAR2, p_tag VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_val IS NULL THEN
      RETURN 'N';
    END IF;
    RETURN p_tag || TO_CHAR(LENGTHB(p_val)) || ':' ||
           RAWTOHEX(UTL_RAW.CAST_TO_RAW(p_val));
  END;

  FUNCTION token_expr(p_qcol VARCHAR2, p_type VARCHAR2) RETURN VARCHAR2 IS
    v_val VARCHAR2(4000);
    v_tag VARCHAR2(1);
  BEGIN
    IF p_type = 'DATE' THEN
      v_val := 'TO_CHAR(' || p_qcol || ', ''YYYY-MM-DD HH24:MI:SS'')';
      v_tag := 'D';
    ELSIF p_type = 'NUMBER' THEN
      v_val := 'TO_CHAR(' || p_qcol || ', ''TM9'')';
      v_tag := 'M';
    ELSIF p_type IN ('VARCHAR2', 'NVARCHAR2', 'CHAR', 'NCHAR') THEN
      v_val := 'TO_CHAR(' || p_qcol || ')';
      v_tag := 'T';
    ELSE
      fail('不支持无损导出的数据类型: ' || p_type);
    END IF;
    RETURN 'CASE WHEN ' || p_qcol || ' IS NULL THEN ''N'' ' ||
           'WHEN LENGTHB(' || v_val || ') > ' || TO_CHAR(c_token_raw_max_bytes) ||
           ' THEN ''!OVER_LIMIT'' ELSE ''' || v_tag ||
           ''' || TO_CHAR(LENGTHB(' || v_val || ')) || '':'' || ' ||
           'RAWTOHEX(UTL_RAW.CAST_TO_RAW(' || v_val || ')) END';
  END;

BEGIN
  IF NOT REGEXP_LIKE(c_owner, '^[A-Z][A-Z0-9_$#]{0,127}$') THEN
    fail('OWNER 非简单未加引号标识符');
  END IF;
  SELECT value INTO v_charset FROM nls_database_parameters
   WHERE parameter = 'NLS_CHARACTERSET';
  SELECT value INTO v_nls_num FROM nls_session_parameters
   WHERE parameter = 'NLS_NUMERIC_CHARACTERS';
  SELECT value INTO v_nls_lang FROM nls_session_parameters
   WHERE parameter = 'NLS_LANGUAGE';
  v_exported_at := TO_CHAR(SYSTIMESTAMP, 'YYYY-MM-DD HH24:MI:SS TZH:TZM');

  OPEN c_cols;
  LOOP
    FETCH c_cols INTO v_pos, v_name, v_type, v_len, v_prec, v_sc, v_null, v_def;
    EXIT WHEN c_cols%NOTFOUND;
    v_col_cnt := v_col_cnt + 1;
    v_col_name(v_col_cnt) := v_name;
    v_col_type(v_col_cnt) := v_type;
    v_col_len(v_col_cnt) := TO_CHAR(v_len);
    v_col_prec(v_col_cnt) := CASE WHEN v_prec IS NULL THEN 'N' ELSE TO_CHAR(v_prec) END;
    v_col_scale(v_col_cnt) := CASE WHEN v_sc IS NULL THEN 'N' ELSE TO_CHAR(v_sc) END;
    v_col_null(v_col_cnt) := v_null;
    v_col_def(v_col_cnt) := hex_token(v_def, 'T');
    v_tok_expr(v_col_cnt) := token_expr(
      '"' || REPLACE(v_name, '"', '""') || '"', v_type);
  END LOOP;
  CLOSE c_cols;
  IF v_col_cnt NOT IN (12, 13) THEN
    fail('可见列数非 12 或 13，停止导出: ' || v_col_cnt);
  END IF;

  OPEN c_pk;
  LOOP
    FETCH c_pk INTO v_pos, v_pk_name;
    EXIT WHEN c_pk%NOTFOUND;
    v_pk_cnt := v_pk_cnt + 1;
    v_i := NULL;
    FOR i IN 1 .. v_col_cnt LOOP
      IF v_col_name(i) = v_pk_name THEN
        v_i := i;
      END IF;
    END LOOP;
    IF v_i IS NULL THEN
      fail('主键列未在可见列中找到: ' || v_pk_name);
    END IF;
    v_pk_col_idx(v_pk_cnt) := v_i;
    IF v_pk_order IS NULL THEN
      v_pk_order := '"' || REPLACE(v_pk_name, '"', '""') || '"';
    ELSE
      v_pk_order := v_pk_order || ', "' || REPLACE(v_pk_name, '"', '""') || '"';
    END IF;
  END LOOP;
  CLOSE c_pk;
  IF v_pk_cnt = 0 THEN
    fail('未找到主键，无法核对主键唯一性');
  END IF;

  emit_line('HEADER|SCHEMA=1|OWNER=' || c_owner || '|TABLE=' || c_table ||
    '|DB_CHARSET=' || v_charset || '|NLS_NUMERIC_CHARACTERS=' || v_nls_num ||
    '|NLS_LANGUAGE=' || v_nls_lang || '|EXPORTED_AT=' || v_exported_at ||
    '|COLUMN_COUNT=' || v_col_cnt);
  FOR i IN 1 .. v_col_cnt LOOP
    emit_line('COLUMN|' || i || '|' || v_col_name(i) || '|' ||
      v_col_type(i) || '|' || v_col_len(i) || '|' || v_col_prec(i) || '|' ||
      v_col_scale(i) || '|' || v_col_null(i) || '|DEFAULT=' || v_col_def(i));
  END LOOP;
  FOR r IN (
    SELECT cc.position, cc.column_name
      FROM all_constraints con
      JOIN all_cons_columns cc
        ON cc.owner = con.owner
       AND cc.table_name = con.table_name
       AND cc.constraint_name = con.constraint_name
     WHERE con.owner = c_owner
       AND con.table_name = c_table
       AND con.constraint_type = 'P'
     ORDER BY cc.position
  ) LOOP
    emit_line('PK|' || r.position || '|' || r.column_name);
  END LOOP;

  v_sql := 'SELECT ROW_NUMBER() OVER (ORDER BY ' || v_pk_order || ') AS RN';
  FOR i IN 1 .. v_col_cnt LOOP
    v_sql := v_sql || ', ' || v_tok_expr(i) || ' AS T' || i;
  END LOOP;
  v_sql := v_sql || ' FROM ' || c_owner || '.' || c_table || ' ORDER BY RN';
  v_cur := DBMS_SQL.OPEN_CURSOR;
  DBMS_SQL.PARSE(v_cur, v_sql, DBMS_SQL.NATIVE);
  DBMS_SQL.DEFINE_COLUMN(v_cur, 1, v_rn);
  FOR i IN 1 .. v_col_cnt LOOP
    DBMS_SQL.DEFINE_COLUMN(v_cur, i + 1, v_tok_val, c_token_max_bytes);
  END LOOP;
  v_exec := DBMS_SQL.EXECUTE(v_cur);
  LOOP
    EXIT WHEN DBMS_SQL.FETCH_ROWS(v_cur) = 0;
    DBMS_SQL.COLUMN_VALUE(v_cur, 1, v_rn);
    v_canon := NULL;
    v_pk_key := NULL;
    v_field_lines.DELETE;
    FOR i IN 1 .. v_col_cnt LOOP
      BEGIN
        DBMS_SQL.COLUMN_VALUE(v_cur, i + 1, v_tok_val);
      EXCEPTION
        WHEN OTHERS THEN
          fail('读取字段 token 失败或发生截断，停止导出: ' || v_col_name(i) ||
               ' ' || SQLERRM);
      END;
      v_tag := CASE v_col_type(i)
                 WHEN 'DATE' THEN 'D'
                 WHEN 'NUMBER' THEN 'M'
                 ELSE 'T'
               END;
      assert_fetched_token(v_tok_val, v_tag, v_col_name(i));
      v_row_tokens(i) := v_tok_val;
      v_canon := v_canon || v_col_name(i) || '=' || v_tok_val || ';';
      v_field_line := 'FIELD|' || v_rn || '|' || v_col_name(i) || '|' || v_tok_val;
      IF LENGTHB(v_field_line) > c_line_max_bytes THEN
        fail('输出行超过长度上限，停止导出');
      END IF;
      v_field_lines(i) := v_field_line;
    END LOOP;
    IF LENGTHB(v_canon) > c_line_max_bytes THEN
      fail('行规范化字符串超过长度上限，停止导出');
    END IF;
    v_begin_line := 'ROW_BEGIN|' || v_rn;
    FOR k IN 1 .. v_pk_cnt LOOP
      v_tok_val := v_row_tokens(v_pk_col_idx(k));
      IF v_tok_val = 'N' THEN
        fail('主键列存在 NULL');
      END IF;
      v_begin_line := v_begin_line || '|' || v_tok_val;
      v_pk_key := v_pk_key || v_tok_val || '|';
    END LOOP;
    IF LENGTHB(v_begin_line) > c_line_max_bytes OR LENGTHB(v_pk_key) > c_line_max_bytes THEN
      fail('ROW_BEGIN 或主键行超过长度上限，停止导出');
    END IF;
    IF v_seen.EXISTS(v_pk_key) THEN
      fail('主键重复: ' || v_pk_key);
    END IF;
    v_seen(v_pk_key) := 1;
    SELECT RAWTOHEX(STANDARD_HASH(v_canon, 'SHA256')) INTO v_row_hash FROM dual;
    emit_line(v_begin_line);
    FOR i IN 1 .. v_col_cnt LOOP
      emit_line(v_field_lines(i));
    END LOOP;
    emit_line('ROW_END|' || v_rn || '|' || v_row_hash);
    v_rows := v_rows + 1;
  END LOOP;
  DBMS_SQL.CLOSE_CURSOR(v_cur);

  EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM ' || c_owner || '.' || c_table
    INTO v_row_count;
  EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM (SELECT DISTINCT ' || v_pk_order ||
    ' FROM ' || c_owner || '.' || c_table || ')' INTO v_distinct_pk;
  IF v_rows <> v_row_count OR v_distinct_pk <> v_row_count THEN
    fail('导出行数/主键唯一性与只读计数不一致: rows=' || v_rows ||
         ', count=' || v_row_count || ', distinct_pk=' || v_distinct_pk);
  END IF;
  emit_line('COUNT|ROWS|' || v_row_count);
  emit_line('COUNT|DISTINCT_PK|' || v_distinct_pk);
  emit_line('TABLE_END|COLUMNS=' || v_col_cnt || '|ROWS=' || v_row_count);
END;
/
COMMIT;
SPOOL OFF
PROMPT === BACKUP ROWS COMPLETE ===
PROMPT LSKAFKA_FLUSH_DB_EXPAND_001_BACKUP_ROWS_SUCCESS_MARKER
EXIT 0
```

导出块按严格顺序输出每行：`ROW_BEGIN`（含按主键顺序的全部主键列 token）→ `FIELD`（严格按 `COLUMN` 顺序每列一条）→ `ROW_END`（规范化行 SHA-256）；全部行之后输出 `COUNT|ROWS`、`COUNT|DISTINCT_PK`、`TABLE_END`。离线解码器按下述严格顺序流式解析，不依赖“聚合或打乱顺序”的宽松规则。

离线解码核验脚本（完整 Python 3 示例，仅读取导出文件，不连接数据库；离线编写，**尚未在真实环境试导出验证**）：

```python
import sys, re, hashlib, datetime, pathlib
from decimal import Decimal

if len(sys.argv) not in (2, 3):
    sys.exit("usage: decode_backup.py <export_file> [expected_sha256]")
path = pathlib.Path(sys.argv[1])
raw = path.read_bytes()
actual_sha = hashlib.sha256(raw).hexdigest()
if len(sys.argv) == 3 and actual_sha != sys.argv[2].lower():
    sys.exit("FAIL: file sha256 mismatch: " + actual_sha)

def fail(msg):
    sys.exit("FAIL: " + msg)

try:
    text = raw.decode("ascii")
except UnicodeDecodeError:
    fail("non-ASCII byte in export file (client charset/translation?)")
lines = text.split("\n")
if lines and lines[-1] == "":
    lines.pop()
lines = [ln[:-1] if ln.endswith("\r") else ln for ln in lines]
if not lines:
    fail("empty export file")
if any(len(ln.encode("ascii")) > 32767 for ln in lines):
    fail("line exceeds 32767 bytes")

CHARSET_MAP = {
    "AL32UTF8": "utf-8", "UTF8": "utf-8",
    "ZHS16GBK": "gbk", "WE8ISO8859P1": "latin-1", "US7ASCII": "ascii",
}
SUPPORTED_TYPES = {"VARCHAR2", "NVARCHAR2", "CHAR", "NCHAR", "DATE", "NUMBER"}
BASE_COLUMNS = {
    "TASK_CODE", "TASK_NAME", "ENABLED", "STARTUP_DELAY_MINUTES",
    "SCHEDULE_INTERVAL_MINUTES", "SAFETY_DELAY_MINUTES", "BATCH_SIZE",
    "MAX_BATCHES_PER_RUN", "MAX_RUN_DURATION_SECONDS", "CREATE_TIME",
    "UPDATE_TIME", "UPDATED_BY",
}

def parse_token(tok, expected_tag):
    if tok == "N":
        return None
    m = re.fullmatch(r"([TMD])([0-9]+):([0-9A-F]+)", tok)
    if not m:
        fail("bad token: " + tok[:80])
    tag, n, h = m.group(1), int(m.group(2)), m.group(3)
    if len(h) != n * 2 or n > 30000:
        fail("token byte length mismatch or exceeds limit")
    if tag != expected_tag:
        fail("token type tag mismatch: expected " + expected_tag)
    return bytes.fromhex(h)

def col_tag(col_type):
    if col_type == "DATE":
        return "D"
    if col_type == "NUMBER":
        return "M"
    return "T"

def decode_value(col, tok, charset, nls_dec):
    if tok == "N":
        if col["nullable"] == "N":
            fail("NULL in NOT NULL column: " + col["name"])
        return None
    b = parse_token(tok, col_tag(col["type"]))
    try:
        s = b.decode("ascii" if col["type"] in ("NUMBER", "DATE") else charset)
    except UnicodeDecodeError as e:
        fail("cannot decode token bytes for " + col["name"] + ": " + str(e))
    if col["type"] == "DATE":
        if not re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}", s):
            fail("bad date token: " + s)
        try:
            return datetime.datetime.strptime(s, "%Y-%m-%d %H:%M:%S")
        except ValueError as e:
            fail("bad date value: " + str(e))
    if col["type"] == "NUMBER":
        s = s.strip()
        if not re.fullmatch(r"-?(?:[0-9]+|" + re.escape(nls_dec) + r"[0-9]+|[0-9]+" +
                            re.escape(nls_dec) + r"[0-9]*)", s):
            fail("bad number token: " + s)
        try:
            return Decimal(s.replace(nls_dec, "."))
        except Exception as e:
            fail("bad number value: " + str(e))
    return s

# HEADER 必须是首行且字段齐全唯一
if not lines[0].startswith("HEADER|"):
    fail("first record is not HEADER")
hdr = {}
for part in lines[0].split("|")[1:]:
    if "=" not in part:
        fail("bad HEADER field: " + part)
    k, v = part.split("=", 1)
    if k in hdr:
        fail("duplicate HEADER key: " + k)
    hdr[k] = v
for k in ("SCHEMA", "OWNER", "TABLE", "DB_CHARSET", "NLS_NUMERIC_CHARACTERS",
          "NLS_LANGUAGE", "EXPORTED_AT", "COLUMN_COUNT"):
    if k not in hdr or hdr[k] == "":
        fail("missing HEADER key: " + k)
if hdr["SCHEMA"] != "1":
    fail("unsupported HEADER schema")
if not re.fullmatch(r"[A-Z][A-Z0-9_$#]{0,127}", hdr["OWNER"]):
    fail("bad OWNER")
if hdr["TABLE"] != "CDC_STATS_TASK_CONFIG":
    fail("unexpected table: " + hdr["TABLE"])
if hdr["DB_CHARSET"] not in CHARSET_MAP:
    fail("unknown DB_CHARSET (update decoder mapping before use): " + hdr["DB_CHARSET"])
charset = CHARSET_MAP[hdr["DB_CHARSET"]]
nls = hdr["NLS_NUMERIC_CHARACTERS"]
if len(nls) != 2 or nls[0] == nls[1]:
    fail("bad NLS_NUMERIC_CHARACTERS: " + nls)
try:
    col_count = int(hdr["COLUMN_COUNT"])
except ValueError:
    fail("bad COLUMN_COUNT")
if col_count not in (12, 13):
    fail("COLUMN_COUNT not 12 or 13")

i = 1
columns = []
names = set()
for pos in range(1, col_count + 1):
    if i >= len(lines):
        fail("missing COLUMN record")
    parts = lines[i].split("|")
    if len(parts) != 9 or parts[0] != "COLUMN":
        fail("bad COLUMN record: " + lines[i][:120])
    try:
        p = int(parts[1]); dlen = int(parts[4])
    except ValueError:
        fail("bad COLUMN numeric field")
    if p != pos or dlen <= 0:
        fail("COLUMN position/length invalid")
    name, ctype = parts[2], parts[3]
    if not re.fullmatch(r"[A-Z][A-Z0-9_$#]{0,127}", name) or name in names:
        fail("bad or duplicate COLUMN name: " + name)
    if ctype not in SUPPORTED_TYPES:
        fail("unsupported column type: " + ctype)
    for v in (parts[5], parts[6]):
        if v != "N" and not re.fullmatch(r"-?[0-9]+", v):
            fail("bad COLUMN precision/scale")
    if parts[7] not in ("Y", "N"):
        fail("bad COLUMN nullable")
    if not parts[8].startswith("DEFAULT="):
        fail("bad COLUMN DEFAULT field")
    parse_token(parts[8][len("DEFAULT="):], "T")  # DATA_DEFAULT is text or N
    names.add(name)
    columns.append({"pos": p, "name": name, "type": ctype, "nullable": parts[7]})
    i += 1
expected_set = BASE_COLUMNS | ({"FLUSH_INTERVAL_SECONDS"} if col_count == 13 else set())
if names != expected_set:
    fail("column set does not match baseline 12/13 columns")

pk_cols = []
while i < len(lines) and lines[i].startswith("PK|"):
    parts = lines[i].split("|")
    if len(parts) != 3:
        fail("bad PK record: " + lines[i][:120])
    try:
        p = int(parts[1])
    except ValueError:
        fail("bad PK position")
    if p != len(pk_cols) + 1 or parts[2] not in names or parts[2] in pk_cols:
        fail("bad or duplicate PK column/position")
    pk_cols.append(parts[2])
    i += 1
if not pk_cols:
    fail("no PK record")
col_by_name = {c["name"]: c for c in columns}

rows = 0
seen_pk = set()
while i < len(lines) and lines[i].startswith("ROW_BEGIN|"):
    rows += 1
    parts = lines[i].split("|")
    if len(parts) != 2 + len(pk_cols) or parts[1] != str(rows):
        fail("bad ROW_BEGIN or non-contiguous row number at row " + str(rows))
    begin_pk = parts[2:]
    pk_vals = []
    for pname, ptok in zip(pk_cols, begin_pk):
        if ptok == "N":
            fail("NULL primary key at row " + str(rows))
        v = decode_value(col_by_name[pname], ptok, charset, nls[0])
        pk_vals.append(v)
    i += 1
    if i + col_count + 1 > len(lines):
        fail("truncated row block at row " + str(rows))
    field_toks = {}
    tok_seq = []
    for col in columns:
        parts = lines[i].split("|")
        if (len(parts) != 4 or parts[0] != "FIELD" or parts[1] != str(rows)
                or parts[2] != col["name"]):
            fail("field record order/name mismatch at row " + str(rows) + " col " + col["name"])
        tok = parts[3]
        decode_value(col, tok, charset, nls[0])
        field_toks[col["name"]] = tok
        tok_seq.append(tok)
        i += 1
    for pname, ptok in zip(pk_cols, begin_pk):
        if field_toks[pname] != ptok:
            fail("ROW_BEGIN pk token differs from FIELD token at row " + str(rows))
    parts = lines[i].split("|")
    if len(parts) != 3 or parts[0] != "ROW_END" or parts[1] != str(rows):
        fail("bad ROW_END at row " + str(rows))
    canon = "".join(c["name"] + "=" + t + ";" for c, t in zip(columns, tok_seq))
    calc = hashlib.sha256(canon.encode("ascii")).hexdigest().upper()
    if parts[2] != calc:
        fail("row checksum mismatch at row " + str(rows))
    pk_key = tuple(pk_vals)
    if pk_key in seen_pk:
        fail("duplicate primary key at row " + str(rows))
    seen_pk.add(pk_key)
    i += 1

if i + 3 != len(lines):
    fail("missing or extra trailing records after last row")
m_rows = re.fullmatch(r"COUNT\|ROWS\|([0-9]+)", lines[i])
m_pk = re.fullmatch(r"COUNT\|DISTINCT_PK\|([0-9]+)", lines[i + 1])
m_end = re.fullmatch(r"TABLE_END\|COLUMNS=([0-9]+)\|ROWS=([0-9]+)", lines[i + 2])
if not m_rows or not m_pk or not m_end:
    fail("bad COUNT/TABLE_END records")
c_rows, c_pk, c_end_cols, c_end_rows = (
    int(m_rows.group(1)), int(m_pk.group(1)), int(m_end.group(1)), int(m_end.group(2)))
if c_rows != rows or c_pk != len(seen_pk) or c_end_cols != col_count or c_end_rows != rows:
    fail("counts mismatch: rows=%d distinct_pk=%d table_end=%d/%d" %
         (rows, len(seen_pk), c_end_cols, c_end_rows))

print("OK columns=%d rows=%d distinct_pk=%d pk=%s sha256=%s" %
      (col_count, rows, len(seen_pk), ",".join(pk_cols), actual_sha))
```

核验范围：HEADER 字段与字符集映射未知即失败；`COLUMN` 数量、顺序、类型、唯一性、可空元数据及 12/13 列基线与导出文件一致；`decode_value` 遇到 `N` 标记时先检查列元数据，`nullable=N` 的列出现 NULL 立即拒绝并指出列名，仅可空列返回 `None`，列默认值元数据缺失（`DEFAULT=N`）与字段实值 NULL 分开处理；严格按 `ROW_BEGIN` → `FIELD`（列顺序）→ `ROW_END` 解析，`FIELD` 数必须等于列数且无重复/缺列；`T` 按 `DB_CHARSET` 严格解码，`M` 按记录的 `NLS_NUMERIC_CHARACTERS` 的十进制分隔符转 `Decimal` 并拒绝非法字符，`D` 按 `YYYY-MM-DD HH24:MI:SS` 解析；主键 token 在 `ROW_BEGIN` 与 `FIELD` 一致、非 NULL 且组合唯一并等于 `COUNT|DISTINCT_PK`；行号从 1 开始、连续且按文件顺序校验（不在客户端重排），总数等于 `COUNT|ROWS` 与 `TABLE_END`；逐行按列顺序重算 `列名=token;` 的 SHA-256 与 `ROW_END` 比对；整个文件 SHA-256 与人工记录的 `sha256sum` 比对（或通过第二个参数传入）。任何未知/残缺记录、非 ASCII 字节、行数或主键不符、校验和不符均失败。由于本方法为离线编写，**尚未在真实环境试导出验证**；R2 已从本文档提取实际解码器对 12/13 列合成样例离线运行（见 [APPROVAL.md §2.8](APPROVAL.md#r2-verification)），但仍不是 Oracle 真实试导出验证，执行前须在获批只读会话中先试导出并复核；本工作副本不连接数据库。

### 1.4 显式声明：未实际验证

- 第 1.2 节元数据导出、第 1.3 节无损导出与离线解码方案均为离线编写的审批材料，**未实际执行验证**；不得把静态推演写成实测结果。R2 仅完成静态修订及提取文档内 Python 解码器对合成数据的离线运行，未连接数据库，不代表真实试导出通过。
- 原值导出覆盖 12/13 列、分隔符、换行、中文、尾空格、NULL 与同名文本、日期、数值及客户端截断防护；实际执行前须在批准环境核对 Oracle 版本对 `STANDARD_HASH`、`UTL_RAW`、`TO_CHAR`/`NLS`、`DBMS_SQL.DEFINE_COLUMN` 显式 `column_size`、SQL `VARCHAR2` 4000/`RAW` 2000 字节限制、动态查询 `ORDER BY RN` 行为、`DBMS_OUTPUT` 行限制及对导出目录权限的兼容性。
- 导出/解码失败时保留原始错误与不完整文件，不得将其当作有效备份，不得在失败后自动重试或降低校验标准。

## 2. 恢复可用性校验（与备份动作分开执行）

在依赖备份进行任何恢复之前，人工核对：

1. 备份文件可读、非空，行数与备份时只读计数一致；列定义文件中的列名/类型/默认值可完整解析；离线解码通过（含字段数、主键唯一性、逐行校验和与文件校验和）。
2. DDL 导出可读，包含目标表及约束定义；约束清单中能定位 `CK_CDC_STATS_CFG_BATCH`（以及已完成包 A 时的 `CK_CDC_STATS_CFG_FLUSH_INTERVAL`）。
3. 备份内容与当前在线元数据在备份时间点一致（只读比对）；如备份后已发生其他变更，重新备份并记录差异。
4. 恢复演练必须在独立、经批准的非生产环境进行，并确认演练不会回写生产；生产环境禁止以“测试恢复”名义执行破坏性操作。
5. 恢复配置表数据属于数据写操作（`UPDATE`/`INSERT` 等），必须另行审批并限定最小行、最小列；本任务脚本不执行任何配置数据修改。恢复前先保留当前数据备份，禁止覆盖新数据而不比对。
6. 包 A 新增列优先保留（向前兼容），恢复可用性不以自动删列为前提；任何 `DROP COLUMN` 都是独立破坏性操作，须另行明确审批。
7. 包 B 相关备份/恢复核验必须区分四种约束状态（只读观察，不得自动写）：
   - 仅旧约束有效（仅 `CK_CDC_STATS_CFG_BATCH` 存在且 `ENABLED`/`VALIDATED`）：包 B 未执行；
   - 仅新约束有效（仅 `CK_CDC_STATS_CFG_BATCH_TASK` 存在且有效）：包 B 已完成；
   - 双约束并存（新旧均有效）：仅作为中间态诊断证据，**不得由包 B 启动自动续删**；正向完成（移除旧约束）或回退（移除新约束）均须另行审批、另行执行；
   - 均缺失或任一约束定义/状态/引用列异常：异常，停止报告，不猜测、不自动建约束/删约束、不修改数据。
8. 恢复旧约束 `CK_CDC_STATS_CFG_BATCH` 前必须只读检查是否存在 `NULL`、小于 `1000` 或大于 `1000000` 的行（见第 4.2 节查询）；只要存在冲突立即停止，不得通过修改/删除数据绕过校验。

## 3. Kafka 位点与五张统计表的一致语句快照（六表，单独说明）

用途：仅作为只读观察与故障时的证据对照；**不是回滚点，不得用于回拨位点或恢复历史统计覆盖新数据**。必须与配置定义/原值备份分开记录、分开存放。

属主区分：以下六表（位点表 `CDC_STATS_KAFKA_OFFSET` 与五张统计结果表 `CDC_STATS_CUMULATIVE_OVERVIEW`、`CDC_STATS_DAILY_OVERVIEW`、`CDC_STATS_DIM_CUMULATIVE`、`CDC_STATS_DIM_DAILY`、`CDC_STATS_HOURLY_OVERVIEW`）统一使用占位符 `<OWNER>`。开发库仅当已确认对象属主为 `CDC` 时填写 `CDC`；生产库必须填写**经核准的生产对象属主**，不得默认或照搬 `CDC`，以免误读其他 Schema 或读取空结果误判。执行前须只读核对六表实际属主与对象存在性。

以下为**单条 SQL 语句**（同一语句级读取一致性/SCN，覆盖位点表与五张结果表），由人工在批准后只读执行；不写死也不断言 `NEXT_OFFSET=119369278`，只记录当时实际观察值：

```sql
SELECT SYSTIMESTAMP AS SNAPSHOT_TS,
       (SELECT COUNT(*)
          FROM <OWNER>.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_ROWS,
       (SELECT SUM(NEXT_OFFSET)
          FROM <OWNER>.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_SUM_NEXT,
       (SELECT MAX(NEXT_OFFSET)
          FROM <OWNER>.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_MAX_NEXT,
       (SELECT MAX(UPDATE_TIME)
          FROM <OWNER>.CDC_STATS_KAFKA_OFFSET
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS OFFSET_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM <OWNER>.CDC_STATS_CUMULATIVE_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS CUM_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM <OWNER>.CDC_STATS_CUMULATIVE_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS CUM_SUM_TOTAL,
       (SELECT MAX(UPDATE_TIME)
          FROM <OWNER>.CDC_STATS_CUMULATIVE_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS CUM_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM <OWNER>.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM <OWNER>.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_SUM_TOTAL,
       (SELECT MIN(STAT_DATE)
          FROM <OWNER>.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_MIN_DATE,
       (SELECT MAX(STAT_DATE)
          FROM <OWNER>.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_MAX_DATE,
       (SELECT MAX(UPDATE_TIME)
          FROM <OWNER>.CDC_STATS_DAILY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DAILY_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM <OWNER>.CDC_STATS_DIM_CUMULATIVE
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_CUM_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM <OWNER>.CDC_STATS_DIM_CUMULATIVE
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_CUM_SUM_TOTAL,
       (SELECT MAX(UPDATE_TIME)
          FROM <OWNER>.CDC_STATS_DIM_CUMULATIVE
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_CUM_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM <OWNER>.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM <OWNER>.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_SUM_TOTAL,
       (SELECT MIN(STAT_DATE)
          FROM <OWNER>.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_MIN_DATE,
       (SELECT MAX(STAT_DATE)
          FROM <OWNER>.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_MAX_DATE,
       (SELECT MAX(UPDATE_TIME)
          FROM <OWNER>.CDC_STATS_DIM_DAILY
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS DIM_DAILY_MAX_UPDATE,
       (SELECT COUNT(*)
          FROM <OWNER>.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_ROWS,
       (SELECT SUM(TOTAL_COUNT)
          FROM <OWNER>.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_SUM_TOTAL,
       (SELECT MIN(STAT_HOUR)
          FROM <OWNER>.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_MIN_HOUR,
       (SELECT MAX(STAT_HOUR)
          FROM <OWNER>.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_MAX_HOUR,
       (SELECT MAX(UPDATE_TIME)
          FROM <OWNER>.CDC_STATS_HOURLY_OVERVIEW
         WHERE TASK_CODE = 'LARGE_SCREEN_KAFKA_STATS') AS HOURLY_MAX_UPDATE
  FROM dual;
```

说明：

- 单条语句内的各标量子查询共享同一读取一致性，用于同时观察六表状态；如需明细行，应另起只读查询并明确其为额外快照，不应拼成跨语句“回滚脚本”。
- 禁止通过 `UPDATE`/`INSERT`/`DELETE`/`MERGE` 回拨 `NEXT_OFFSET`、回填或覆盖五张统计结果表；不得以历史快照覆盖新数据。
- 本任务任何脚本均不修改位点表或统计结果表。

## 4. 分阶段失败恢复方案

通用原则：

- 四份正式变更脚本统一设置 `WHENEVER OSERROR EXIT FAILURE ROLLBACK` 与 `WHENEVER SQLERROR EXIT FAILURE ROLLBACK`；备份参考脚本同样设置上述错误退出处理。任何数据库/操作系统错误立即停止并以非零失败状态退出。
- 成功判定：必须是独立新会话、脚本退出码为 0、输出无 `ORA-`/`PLS-`/`SP2-` 错误，且对应最终成功标识恰好出现一次。中间输出不代表完成；若只有部分查询/中间提示输出而无最终标识，不得判成功。
- 成功标识（四份变更脚本各唯一）：`LSKAFKA_FLUSH_DB_EXPAND_001_DEV_INTERVAL_SUCCESS_MARKER`、`LSKAFKA_FLUSH_DB_EXPAND_001_DEV_BATCH_CHECK_SUCCESS_MARKER`、`LSKAFKA_FLUSH_DB_EXPAND_001_PROD_INTERVAL_SUCCESS_MARKER`、`LSKAFKA_FLUSH_DB_EXPAND_001_PROD_BATCH_CHECK_SUCCESS_MARKER`；备份参考脚本标记：`LSKAFKA_FLUSH_DB_EXPAND_001_BACKUP_METADATA_SUCCESS_MARKER`、`LSKAFKA_FLUSH_DB_EXPAND_001_BACKUP_ROWS_SUCCESS_MARKER`。
- Oracle DDL 会隐式提交前后事务，不能依靠 `ROLLBACK` 撤销已完成的 `ALTER`/`COMMENT`/`DROP CONSTRAINT`；失败后保留日志/错误与现场，停止并转入人工评估，**不得自动重试**。
- 失败后先保留 SQL*Plus 日志/报错与对应失败阶段输出，再用只读查询确认对象、约束、默认值、注释、数据与状态分类，提交报告后再决定是否需要另行审批的纠正操作。
- 以下命令均为人工、分阶段、另行审批后的参考步骤，不会由脚本自动执行；不含默认自动执行的破坏性恢复。

### 4.1 包 A（新增 FLUSH_INTERVAL_SECONDS）

| 阶段 | 现象 | 处置 |
|---|---|---|
| A0 前置核验失败 | 身份/端点/版本/对象/基线不符，或列/约束同名冲突，或批量约束为双约束/均缺失/异常 | 无 DDL 执行；不绕过检查；修正参数或对象冲突后重新审批。 |
| A1 单条 `ALTER TABLE ADD` 失败 | 报错退出 | 单条 DDL 原子，核查列是否出现；不得立即重跑；如无列则仍为未变更状态，需重新审批。 |
| A2 列已新增、注释失败 | 列/默认值/约束可能已隐式提交，注释缺失/不一致 | 当前为部分完成；脚本重跑会检测并停止。首选人工核验后，经单独审批仅执行 `COMMENT ON COLUMN <OWNER>.CDC_STATS_TASK_CONFIG.FLUSH_INTERVAL_SECONDS IS '写入间隔（秒），范围 10-3600 的整数；修改后重启生效'`，随后重新只读校验。不得自动删列，不覆盖已有合法值。 |
| A3 列已存在但不完全符合 | 类型/精度/默认值/NOT NULL/约束条件/状态/注释/约束名冲突/系统 NOT NULL 约束异常 | 停止并报告；不自动修改或删除；单独评估后另行审批，优先保留兼容列。 |
| A4 建后复核失败 | 原列定义/原行值/原约束/批量约束状态出现非预期变化，或建后身份核验失败 | 停止并保留证据，不输出成功标识；先排查并发写入、触发器或其他操作人。本脚本不执行 DML；如需恢复配置原值，必须比对已校验备份并另行审批，不得回拨位点或恢复历史统计。 |

包 A 默认恢复策略：**保留已新增的兼容列**（当前实体仍映射旧列，新列不破坏旧代码）；`DROP COLUMN` 属破坏性操作，未获单独明确审批不得执行。

### 4.2 包 B（BATCH_SIZE 任务区分约束）

| 阶段/状态 | 现象 | 处置 |
|---|---|---|
| 仅旧约束有效（启动） | 原约束存在且有效，新约束不存在 | 脚本验证数据后新增新约束，确认本次新增成功、新旧均 `ENABLED`/`VALIDATED`、条件语义与列引用正确、数据合法及列/行/其他约束快照无异常，才在同次正常流程中移除原约束；新约束验证通过前不删除原约束。 |
| 启动即双约束并存（DUAL） | 新旧约束均存在且均启用/已验证 | **脚本报错停止并保留现场，不自动续删。** 双约束仅作为诊断证据；正向继续（另行审批后移除旧约束）或回退（另行审批后移除新约束）均属另批恢复动作，不得由本包启动自动执行。 |
| 新增失败 | `ADD CONSTRAINT` 报错退出 | 单条 DDL 原子，原约束仍在、新约束未生效；无无约束窗口；核查错误后重新审批，不自动重试。 |
| 删除原约束失败 | 删除原约束报错退出 | 当前处于双约束中间态且无无约束窗口；保留现场，按双约束另批处置，不自动重试。 |
| 已完成（仅新约束有效） | 原约束不存在，新约束存在且启用/已验证 | 脚本完整复核（数据、列/行/约束快照、身份）后跳过，不重复 DDL；不得删除新约束除非另有审批。 |
| 异常 | 新旧约束均不存在、定义不符、未启用、未验证、引用列异常、同名冲突、其他用户 CHECK 冲突或约束条件为空/截断/无法可靠识别 | 立即停止报告；人工查明根因，依据已校验备份与只读核验结果另行审批恢复，不猜测、不自动建约束/删约束、不修改数据。 |
| 原约束删除后需恢复旧范围 | 已进入新约束单约束状态，需要回到旧约束 | 先只读检查是否存在 NULL、小于 1000 或大于 1000000 的值（见下）；只要存在冲突立即停止，不得更新/删除数据。无冲突后再另行审批手工恢复。 |

恢复原约束前的强制只读检查（任何行存在 NULL/小于 1000/大于 1000000 即冲突停止）：

```sql
SELECT COUNT(*) AS OUT_OF_OLD_RANGE_ROWS
  FROM <OWNER>.CDC_STATS_TASK_CONFIG
 WHERE BATCH_SIZE IS NULL
    OR BATCH_SIZE < 1000
    OR BATCH_SIZE > 1000000;
```

仅当上述计数为 0、且已获得单独审批时，人工执行旧约束恢复（非自动执行，示例）：

```sql
ALTER TABLE <OWNER>.CDC_STATS_TASK_CONFIG
  ADD CONSTRAINT CK_CDC_STATS_CFG_BATCH
  CHECK (BATCH_SIZE BETWEEN 1000 AND 1000000) ENABLE VALIDATE;
```

说明：

- 若已有目标任务 `BATCH_SIZE` 小于 1000（新约束允许），旧约束无法在不修改数据的前提下恢复；必须停止并上报，是否调整数据或保留新约束由负责人另行决策，禁止脚本修改数据。
- 双约束状态（无论启动即双约束还是中途删除失败形成）只供诊断，不自动恢复；正向完成或回退均须另行审批并保留操作前后只读证据。
- 恢复旧约束并经只读确认其启用/已验证后，新约束 `CK_CDC_STATS_CFG_BATCH_TASK` 与旧约束同时存在时等价于旧范围；如需完全回到原始单约束结构，是否删除新约束需另批审批，不作为默认步骤。
- 包 B 失败恢复不得清表、不得修改配置原值、不得回拨 Kafka 位点、不得恢复历史统计覆盖新数据。

## 5. 上线前提与待核实项

执行任何数据库变更前至少满足：

1. 对应审批包获得人工明确执行授权（开发包 A/B 与生产包 A/B 分别审批；生产包不存在默认目标）。
2. 只读身份核验通过：连接标识与实际端点经人工分别核实、服务名、实例、`DB_NAME`、`CON_NAME`、会话用户、当前 Schema、对象属主、对象有效、数据库版本（生产按批准的 19 系列数字版本段匹配）、`READ WRITE` 与 `PRIMARY` 状态；执行前与建后（生产脚本建后明细前）均再次核验，建后异常不得输出成功标识。
3. 已完成第 1 节备份并完成离线解码/校验与第 2 节恢复可用性核验；备份文件与校验值可被审批人核对；备份按环境与审批轮次受限保存。
4. 已依据第 3 节使用经核准的 `<OWNER>` 单独记录位点/六表一致快照（仅作观察证据，不作为回滚目标，不得默认误读 `CDC`）。
5. 已确认当前表结构、约束、默认值与数据满足脚本前置断言；开发库确认仍为预检基线；生产确认实际基线默认值等元数据按生产实际无损比对，不照搬开发常量。
6. 已确认无并发结构迁移、无其他会话同时修改配置表；安排维护窗口并明确失败时人工响应人。
7. 已理解当前 `StatsTaskConfigEntity` 仍映射旧五列、新列对现有程序开关无影响；任何换版/收缩旧列/服务切换均为后续独立任务，不在本批执行。
8. 负责人已确认：旧任务 `LARGE_SCREEN_STATS` 永久废弃但保留历史配置行及原值，不修改 `ENABLED`、不删行、不恢复调度；当前 Kafka 任务 `BATCH_SIZE` 保持 1000；新 Kafka 配置默认 5000 通过显式列名和值初始化，不在本批对既有行执行 `INSERT`/`UPDATE`。
9. 已知静态盲区仍按原方法处理：前序只读预检未能读取 `DBA_MVIEWS.QUERY`（LONG 类型比较报 `ORA-00932`），外部依赖仍未知。后续只读补核方法（本轮不执行、不连接）：

```sql
-- 方法 1：仅只读导出所有物化视图 DDL，再离线全文检索目标表/列引用
SET LONG 1000000
SET PAGESIZE 0
SET LINESIZE 32767
SET LONGCHUNKSIZE 32767
SET TRIMSPOOL ON
SPOOL <SECURE_PATH>/mviews_ddl.txt
SELECT DBMS_METADATA.GET_DDL('MATERIALIZED_VIEW', mview_name, owner)
  FROM dba_mviews
 ORDER BY owner, mview_name;
SPOOL OFF
```

```sql
-- 方法 2：PL/SQL 只读逐行读取 LONG 文本并检索（需相应数据字典权限）
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  v_q VARCHAR2(32767);
BEGIN
  FOR r IN (SELECT owner, mview_name FROM dba_mviews ORDER BY owner, mview_name) LOOP
    BEGIN
      SELECT query INTO v_q
        FROM dba_mviews
       WHERE owner = r.owner AND mview_name = r.mview_name;
      IF UPPER(v_q) LIKE '%CDC_STATS_TASK_CONFIG%'
         OR UPPER(v_q) LIKE '%FLUSH_INTERVAL_SECONDS%'
         OR UPPER(v_q) LIKE '%BATCH_SIZE%' THEN
        DBMS_OUTPUT.PUT_LINE('MATCH ' || r.owner || '.' || r.mview_name);
      ELSE
        DBMS_OUTPUT.PUT_LINE('NO_MATCH ' || r.owner || '.' || r.mview_name);
      END IF;
    EXCEPTION
      WHEN OTHERS THEN
        DBMS_OUTPUT.PUT_LINE('READ_FAIL ' || r.owner || '.' || r.mview_name || ' ' || SQLERRM);
    END;
  END LOOP;
END;
/
```

若 `DBA_MVIEWS` 权限不足，改用 `ALL_MVIEWS` 并记录权限边界；若方法 2 因 LONG 长度失败，使用方法 1 导出后离线检索。还应检查视图/同义词/调度作业参数等潜在动态依赖；前序只读预检的 `DBA_DEPENDENCIES`、触发器、调度作业及源码匹配均为空，但该结论不替代上述 LONG 文本补核。

10. 生产环境参数（端点/连接标识、服务、实例、`DB_NAME`、`CON_NAME`、用户、Schema、对象属主、版本段）必须由人工显式提供并在生产脚本中逐项核对；缺失或冲突脚本立即停止。`_CONNECT_IDENTIFIER` 仅为 SQL*Plus 连接标识，不等同于实际网络端点，人工须另行核实实际端点；`ACCEPT EXPECTED_* CHAR` 仅接收单行字面输入，受 `DEFINE` 字符和单引号限制，不得输入含未转义单引号或 `&` 的值；版本段仅接受批准的 19 系列数字段，拒绝通配符、空段和越界前缀。
11. `BATCH_SIZE NUMBER(10,0)` 的小数输入舍入问题未在本批改变：Oracle 先按列标度舍入再检查，CHECK 不能识别原始小数输入。是否需要列类型/应用层整数校验变更属于待决事项，需另行评审，不得在本批扩大脚本范围。
12. 本任务静态检查结论与正式验收（`A48`–`A64` 尚未执行；`A03` 仍 `BLOCKED`）分开记录；静态检查不能替代真实环境执行与验收。无损导出/离线解码与恢复演练尚未在真实环境实测，须在获批后验证并记录。
