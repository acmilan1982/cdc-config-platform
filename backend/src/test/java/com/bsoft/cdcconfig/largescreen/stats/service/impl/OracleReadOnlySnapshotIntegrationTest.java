package com.bsoft.cdcconfig.largescreen.stats.service.impl;

import com.bsoft.cdcconfig.largescreen.stats.service.DashboardReadOnlySnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 开发库只读验证 Oracle 事务级只读快照：
 * <ul>
 *   <li>建立顺序：SET TRANSACTION 必须是首条语句，否则后续查询会触发 ORA-01453；能正常返回即证明顺序正确。</li>
 *   <li>连接归属：同一快照内两次查询的会话 SID 相同，证明复用同一事务连接。</li>
 *   <li>异常清理：回调异常向上传播，回滚后连接可继续用于新快照。</li>
 * </ul>
 * 全程只执行 SET TRANSACTION READ ONLY 与 SELECT，不写入业务数据。
 */
@SpringBootTest
class OracleReadOnlySnapshotIntegrationTest {

    @Autowired
    private DashboardReadOnlySnapshot snapshot;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void reusesSingleSessionWithinReadOnlySnapshot() {
        String[] sids = snapshot.execute(() -> {
            String first = jdbcTemplate.queryForObject(
                    "SELECT SYS_CONTEXT('USERENV', 'SID') FROM DUAL", String.class);
            String second = jdbcTemplate.queryForObject(
                    "SELECT SYS_CONTEXT('USERENV', 'SID') FROM DUAL", String.class);
            return new String[]{first, second};
        });

        assertNotNull(sids[0]);
        assertEquals(sids[0], sids[1], "同一快照内的查询必须复用同一会话/连接");
    }

    @Test
    void callbackExceptionPropagatesAndConnectionIsReusable() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> snapshot.execute(() -> {
                    throw new IllegalStateException("boom");
                }));
        assertEquals("boom", ex.getMessage());

        Integer one = snapshot.execute(
                () -> jdbcTemplate.queryForObject("SELECT 1 FROM DUAL", Integer.class));
        assertEquals(1, one);
    }
}
