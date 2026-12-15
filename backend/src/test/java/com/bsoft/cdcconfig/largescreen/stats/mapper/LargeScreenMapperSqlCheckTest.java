package com.bsoft.cdcconfig.largescreen.stats.mapper;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SQL 边界检查：验证 LargeScreenMapper 中的 @Select 注解不包含禁止模式。
 * - 禁止 SELECT *
 * - 禁止 ${} 动态拼接
 * - 禁止日志大表和禁用统计表
 * - 禁止 NLS 隐式转换
 */
class LargeScreenMapperSqlCheckTest {

    private static final Set<String> FORBIDDEN_TABLES = new HashSet<>(Arrays.asList(
            "CDC_LOG_CORRECT",
            "CDC_LOG_ERROR",
            "CDC_SYNC_CURRENT_STATS",
            "CDC_ABNORMAL_COUNT_STATS",
            "CDC_ORG_SYNC_STATS",
            "MV_CDC_STATS"
    ));

    @Test
    void noSelectStarInAnyMapperMethod() throws Exception {
        for (Method method : LargeScreenMapper.class.getDeclaredMethods()) {
            org.apache.ibatis.annotations.Select select =
                    method.getAnnotation(org.apache.ibatis.annotations.Select.class);
            if (select != null) {
                for (String sql : select.value()) {
                    String upper = sql.toUpperCase();
                    assertFalse(upper.contains("SELECT *"),
                            method.getName() + " contains SELECT *: " + sql);
                    assertFalse(upper.contains("SELECT  *"),
                            method.getName() + " contains SELECT  *: " + sql);
                }
            }
        }
    }

    @Test
    void noStringInterpolationInAnyMapperMethod() throws Exception {
        for (Method method : LargeScreenMapper.class.getDeclaredMethods()) {
            org.apache.ibatis.annotations.Select select =
                    method.getAnnotation(org.apache.ibatis.annotations.Select.class);
            if (select != null) {
                for (String sql : select.value()) {
                    assertFalse(sql.contains("${"),
                            method.getName() + " contains ${}: " + sql);
                }
            }
        }
    }

    @Test
    void noForbiddenTableAccessInAnyMapperMethod() throws Exception {
        for (Method method : LargeScreenMapper.class.getDeclaredMethods()) {
            org.apache.ibatis.annotations.Select select =
                    method.getAnnotation(org.apache.ibatis.annotations.Select.class);
            if (select != null) {
                for (String sql : select.value()) {
                    String upper = sql.toUpperCase();
                    for (String forbidden : FORBIDDEN_TABLES) {
                        assertFalse(upper.contains(forbidden),
                                method.getName() + " references " + forbidden);
                    }
                }
            }
        }
    }

    @Test
    void coverageDoesNotUseOrgDedupInSql() throws Exception {
        // R17 允许 SELECT DATA_SOURCE_ORG 生成机构名称，但机构清单必须按 DATA_SOURCE_ID 一家一行，
        // 不得在 SQL 侧按 ORG 去重或分组（否则会把同名不同 ID 合并）。
        for (Method method : LargeScreenMapper.class.getDeclaredMethods()) {
            org.apache.ibatis.annotations.Select select =
                    method.getAnnotation(org.apache.ibatis.annotations.Select.class);
            if (select != null) {
                for (String sql : select.value()) {
                    String upper = sql.toUpperCase().replaceAll("\\s+", " ");
                    assertFalse(upper.contains("COUNT(DISTINCT DATA_SOURCE_ORG"),
                            method.getName() + " dedups by DATA_SOURCE_ORG: " + sql);
                    assertFalse(upper.contains("DISTINCT DATA_SOURCE_ORG"),
                            method.getName() + " dedups by DATA_SOURCE_ORG: " + sql);
                    assertFalse(upper.contains("GROUP BY DATA_SOURCE_ORG"),
                            method.getName() + " groups by DATA_SOURCE_ORG: " + sql);
                }
            }
        }
    }

    @Test
    void enabledSourceInstitutionListKeyedById() throws Exception {
        // 接入机构清单：按 DATA_SOURCE_ID 选行、以 FG_ACTIVE='1' + UPPER(category)='SOURCE' 过滤
        Method method = LargeScreenMapper.class.getDeclaredMethod("selectEnabledSourceDataSources");
        org.apache.ibatis.annotations.Select select =
                method.getAnnotation(org.apache.ibatis.annotations.Select.class);
        String sql = select.value()[0].toUpperCase().replaceAll("\\s+", " ");
        assertTrue(sql.contains("DATA_SOURCE_ID"), sql);
        assertTrue(sql.contains("FG_ACTIVE = '1'"), sql);
        assertTrue(sql.contains("UPPER(DATA_SOURCE_CATEGORY) = 'SOURCE'"), sql);
        assertFalse(sql.contains("COUNT("), sql);
    }

    @Test
    void targetDataSourceListProjectsOrgWithoutActiveFilter() throws Exception {
        Method method = LargeScreenMapper.class.getDeclaredMethod("selectTargetDataSources");
        org.apache.ibatis.annotations.Select select =
                method.getAnnotation(org.apache.ibatis.annotations.Select.class);
        String sql = select.value()[0].toUpperCase().replaceAll("\\s+", " ");
        assertTrue(sql.contains("DATA_SOURCE_ID"), sql);
        assertTrue(sql.contains("DATA_SOURCE_ORG"), sql);
        assertTrue(sql.contains("LOWER(DATA_SOURCE_CATEGORY) = 'TARGET'"), sql);
        assertFalse(sql.contains("DATA_SOURCE_NAME"), sql);
        assertFalse(sql.contains("FG_ACTIVE"), sql);
        assertFalse(sql.contains("DISTINCT"), sql);
    }

    @Test
    void noTruncSysdateOrImplicitNlsConversion() throws Exception {
        for (Method method : LargeScreenMapper.class.getDeclaredMethods()) {
            org.apache.ibatis.annotations.Select select =
                    method.getAnnotation(org.apache.ibatis.annotations.Select.class);
            if (select != null) {
                for (String sql : select.value()) {
                    String upper = sql.toUpperCase();
                    assertFalse(upper.contains("TRUNC("),
                            method.getName() + " uses TRUNC(): " + sql);
                    assertFalse(upper.contains("TO_DATE(") && sql.toUpperCase().contains("SYSDATE"),
                            method.getName() + " uses TO_DATE with SYSDATE: " + sql);
                }
            }
        }
    }

    @Test
    void allParameterizedSelectMethodsUseParamAnnotation() throws Exception {
        for (Method method : LargeScreenMapper.class.getDeclaredMethods()) {
            org.apache.ibatis.annotations.Select select =
                    method.getAnnotation(org.apache.ibatis.annotations.Select.class);
            if (select != null && method.getParameterCount() > 0) {
                for (String sql : select.value()) {
                    assertTrue(sql.contains("#{"),
                            method.getName() + " with params does not use #{bound params}: " + sql);
                }
            }
        }
    }

    @Test
    void top10MethodsUseFetchFirst() throws Exception {
        Method[] top10Methods = {
                LargeScreenMapper.class.getDeclaredMethod("selectTop10SourceDatabases", String.class),
                LargeScreenMapper.class.getDeclaredMethod("selectTop10TargetDatabases", String.class)
        };
        for (Method method : top10Methods) {
            org.apache.ibatis.annotations.Select select =
                    method.getAnnotation(org.apache.ibatis.annotations.Select.class);
            boolean hasFetchFirst = false;
            for (String sql : select.value()) {
                if (sql.toUpperCase().contains("FETCH FIRST 10 ROWS ONLY")) {
                    hasFetchFirst = true;
                }
            }
            assertTrue(hasFetchFirst, method.getName() + " missing FETCH FIRST 10 ROWS ONLY");
        }
    }
}
