package com.bsoft.cdcconfig.largescreen.stats.service.impl;

import com.bsoft.cdcconfig.largescreen.stats.mapper.LargeScreenMapper;
import com.bsoft.cdcconfig.largescreen.stats.service.DashboardReadOnlySnapshot;
import com.bsoft.cdcconfig.largescreen.stats.service.LargeScreenService;
import com.bsoft.cdcconfig.largescreen.stats.vo.DashboardVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 开发库只读验证 Oracle 事务级只读快照，且通过真实大屏 Mapper / getDashboard() 覆盖实际查询路径：
 * <ul>
 *   <li>建立顺序：SET TRANSACTION 必须是事务首条语句，否则后续业务查询触发 ORA-01453；
 *       真实 Mapper 查询能正常返回即证明其先于业务查询执行。</li>
 *   <li>连接/会话归属：快照连接为 Spring 事务绑定连接，真实 Mapper 查询前后 Oracle SID 不变，
 *       且 JdbcTemplate 观测到的会话与事务绑定连接一致。</li>
 *   <li>异常清理：回调异常向上传播，回滚后连接可继续用于新快照。</li>
 *   <li>端到端：{@code getDashboard()} 在只读快照内跑通全部 Mapper SQL。</li>
 * </ul>
 * 全程只执行 SET TRANSACTION READ ONLY 与 SELECT，不写入业务数据。
 */
@SpringBootTest
class OracleReadOnlySnapshotIntegrationTest {

    private static final String TC = "LARGE_SCREEN_KAFKA_STATS";

    @Autowired
    private DashboardReadOnlySnapshot snapshot;

    @Autowired
    private LargeScreenService largeScreenService;

    @Autowired
    private LargeScreenMapper largeScreenMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Test
    void mapperQueriesRunOnSingleReadOnlySession() {
        String[] sids = snapshot.execute(() -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive(),
                    "快照必须在真实事务内运行");
            String before = currentSid();
            // 真实大屏 Mapper 查询（实际执行 SQL）；若 SET TRANSACTION READ ONLY 不是首条语句会抛 ORA-01453
            largeScreenMapper.selectCumulativeOverview(TC);
            largeScreenMapper.selectTargetDataSources();
            largeScreenMapper.selectTop10SourceDatabases(TC);
            String after = currentSid();
            return new String[]{before, after};
        });

        assertNotNull(sids[0]);
        assertEquals(sids[0], sids[1],
                "真实 Mapper 查询前后必须复用同一 Oracle 会话（同一只读事务连接）");
    }

    @Test
    void mapperQueriesUseTransactionBoundConnection() {
        String[] sids = snapshot.execute(() -> {
            Connection bound = DataSourceUtils.getConnection(dataSource);
            assertTrue(DataSourceUtils.isConnectionTransactional(bound, dataSource),
                    "快照连接必须是 Spring 事务绑定连接");
            String boundSid = sidOf(bound);

            // 真实 Mapper 查询走同一事务绑定连接
            largeScreenMapper.selectTargetDataSources();

            String observed = currentSid();
            String boundSidAfter = sidOf(bound);
            return new String[]{boundSid, observed, boundSidAfter};
        });

        assertEquals(sids[0], sids[1], "JdbcTemplate 观测会话应与事务绑定连接一致");
        assertEquals(sids[0], sids[2], "真实 Mapper 查询后事务绑定连接的 Oracle 会话不变");
    }

    @Test
    void getDashboardRunsUnderReadOnlySnapshot() {
        DashboardVO vo = largeScreenService.getDashboard();

        assertNotNull(vo);
        assertNotNull(vo.getCoreMetrics());
        assertNotNull(vo.getTop());
        assertEquals(7, vo.getSevenDayTrend().size(), "近 7 天固定 7 点");
        assertEquals(24, vo.getTodayHourlyTrend().size(), "今日分时固定 24 点");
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

    private String currentSid() {
        return jdbcTemplate.queryForObject(
                "SELECT SYS_CONTEXT('USERENV', 'SID') FROM DUAL", String.class);
    }

    private static String sidOf(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT SYS_CONTEXT('USERENV', 'SID') FROM DUAL")) {
            rs.next();
            return rs.getString(1);
        } catch (SQLException e) {
            throw new IllegalStateException("读取会话 SID 失败", e);
        }
    }
}
