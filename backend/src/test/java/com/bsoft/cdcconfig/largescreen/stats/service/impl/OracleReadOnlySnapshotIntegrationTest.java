package com.bsoft.cdcconfig.largescreen.stats.service.impl;

import com.bsoft.cdcconfig.largescreen.stats.mapper.LargeScreenMapper;
import com.bsoft.cdcconfig.largescreen.stats.service.DashboardReadOnlySnapshot;
import com.bsoft.cdcconfig.largescreen.stats.service.LargeScreenService;
import com.bsoft.cdcconfig.largescreen.stats.vo.DashboardVO;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.StatementCallback;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 *   <li>实际连接证据（R2）：JDBC 语句级观测直接从执行 {@code SET TRANSACTION READ ONLY} 的
 *       JDBC Statement 取得连接，MyBatis {@code StatementHandler.prepare(Connection, …)} 取得
 *       实际 Mapper 查询所用连接；代理封装下对象不可直接比较时，比较各自实际连接上的 Oracle SID。</li>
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

    @Autowired
    private SqlObservationRegistry observation;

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

    /**
     * 直接从语句本身采集连接标识（R2 主证据）：
     * <ol>
     *   <li>JDBC 语句观测捕获执行 {@code SET TRANSACTION READ ONLY} 的 JDBC Statement，
     *       并从 {@code Statement.getConnection()} 取得真实连接，在该连接上执行 SID 诊断。</li>
     *   <li>MyBatis {@code StatementHandler.prepare(Connection, …)} 捕获每条实际 Mapper 查询所用连接，
     *       在各自实际连接上执行 SID 诊断。</li>
     *   <li>断言 SET TRANSACTION 先于首条 Mapper 查询执行，且二者 SID 一致（同一 Oracle 会话）。</li>
     *   <li>断言语义覆盖累计、今日、小时、配置清单等代表性查询，避免空事件集合误通过。</li>
     * </ol>
     * SET TRANSACTION 的 SID 诊断在语句成功执行后采集；Mapper 的 SID 诊断在其 prepare 阶段、
     * 只读事务已建立后采集。
     */
    @Test
    void readOnlyStatementAndMapperQueriesShareOneObservedOracleSession() {
        observation.beginRecording();
        DashboardVO vo;
        try {
            vo = largeScreenService.getDashboard();
        } finally {
            observation.endRecording();
        }
        assertNotNull(vo);

        List<SqlObservationRegistry.Event> events = observation.events();
        assertFalse(events.isEmpty(), "观测必须捕获真实执行的 SQL，空事件集合不得通过");

        List<SqlObservationRegistry.Event> setTransactions = new ArrayList<>();
        List<SqlObservationRegistry.Event> mapperEvents = new ArrayList<>();
        for (SqlObservationRegistry.Event event : events) {
            if (SqlObservationRegistry.KIND_SET_TRANSACTION.equals(event.kind)) {
                setTransactions.add(event);
            } else if (SqlObservationRegistry.KIND_MAPPER.equals(event.kind)) {
                mapperEvents.add(event);
            }
        }

        assertEquals(1, setTransactions.size(),
                "一次 getDashboard 只应执行一次 SET TRANSACTION READ ONLY，实际=" + setTransactions.size());
        assertFalse(mapperEvents.isEmpty(), "必须捕获到实际执行的 Mapper 查询");

        SqlObservationRegistry.Event setTransaction = setTransactions.get(0);
        assertNotNull(setTransaction.sid,
                "必须从执行 SET TRANSACTION READ ONLY 的 JDBC Statement 连接取得 Oracle SID");

        long firstMapperSeq = mapperEvents.stream().mapToLong(e -> e.seq).min().orElse(Long.MAX_VALUE);
        assertTrue(setTransaction.seq < firstMapperSeq,
                "SET TRANSACTION READ ONLY 必须在首条 Mapper 业务查询之前成功执行");

        Set<String> categories = new HashSet<>();
        for (SqlObservationRegistry.Event event : mapperEvents) {
            assertNotNull(event.sid, "Mapper 查询连接必须能取得 Oracle SID");
            assertEquals(setTransaction.sid, event.sid,
                    "Mapper 查询必须与 SET TRANSACTION 复用同一 Oracle 会话，类别=" + event.category);
            categories.add(event.category);
        }

        assertTrue(categories.contains("CUMULATIVE"), "必须捕获累计概览查询，实际类别=" + categories);
        assertTrue(categories.contains("DAILY"), "必须捕获今日 / 每日概览查询，实际类别=" + categories);
        assertTrue(categories.contains("HOURLY"), "必须捕获小时概览查询，实际类别=" + categories);
        assertTrue(categories.contains("CONFIG_DATA_SOURCE") || categories.contains("CONFIG_CLIENT"),
                "必须捕获配置清单查询，实际类别=" + categories);

        // 脱敏证据摘要：顺序 + 连接标识（SID），不含 SQL 文本或业务行内容。
        StringBuilder summary = new StringBuilder("[snapshot-observation] ");
        for (SqlObservationRegistry.Event event : events) {
            summary.append(event.seq).append(':').append(event.kind);
            if (!SqlObservationRegistry.KIND_SET_TRANSACTION.equals(event.kind)) {
                summary.append('/').append(event.category);
            }
            summary.append("@sid=").append(event.sid).append("  ");
        }
        System.out.println(summary.toString().trim());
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

    // ---- 仅集成测试启用的 SQL 观测 ----

    @TestConfiguration
    static class SnapshotObservationConfig {

        @Bean
        SqlObservationRegistry sqlObservationRegistry() {
            return new SqlObservationRegistry();
        }

        /** 包装 JdbcTemplate bean，从执行 SET TRANSACTION 的 JDBC Statement 取得真实连接。 */
        @Bean
        static BeanPostProcessor observingJdbcTemplatePostProcessor(SqlObservationRegistry registry) {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    if (bean instanceof JdbcTemplate && !(bean instanceof ObservingJdbcTemplate)) {
                        return new ObservingJdbcTemplate((JdbcTemplate) bean, registry);
                    }
                    return bean;
                }
            };
        }

        /** MyBatis-Plus 自动配置会把 Interceptor bean 注册到 SqlSessionFactory。 */
        @Bean
        MapperStatementObserver mapperStatementObserver(SqlObservationRegistry registry) {
            return new MapperStatementObserver(registry);
        }
    }

    /** 记录在当前线程、当前录制窗口内在实际连接上执行的 SQL 事件。 */
    static final class SqlObservationRegistry {

        static final String KIND_SET_TRANSACTION = "SET_TRANSACTION";
        static final String KIND_MAPPER = "MAPPER";

        private final AtomicLong sequence = new AtomicLong();
        private final List<Event> events = new CopyOnWriteArrayList<>();
        private volatile boolean recording;
        private volatile Thread recordingThread;

        void beginRecording() {
            events.clear();
            sequence.set(0);
            recordingThread = Thread.currentThread();
            recording = true;
        }

        void endRecording() {
            recording = false;
            recordingThread = null;
        }

        boolean isRecording() {
            return recording && Thread.currentThread() == recordingThread;
        }

        void record(String kind, String category, Connection connection) {
            if (!isRecording()) {
                return;
            }
            String sid = sidOf(connection);
            long seq = sequence.incrementAndGet();
            events.add(new Event(seq, kind, category, sid, System.identityHashCode(connection)));
        }

        List<Event> events() {
            return new ArrayList<>(events);
        }

        static final class Event {
            final long seq;
            final String kind;
            final String category;
            final String sid;
            final int connectionIdentity;

            Event(long seq, String kind, String category, String sid, int connectionIdentity) {
                this.seq = seq;
                this.kind = kind;
                this.category = category;
                this.sid = sid;
                this.connectionIdentity = connectionIdentity;
            }
        }
    }

    /** JDBC 观测：SET TRANSACTION 走 JdbcTemplate.execute(String)，从实际 Statement 取连接。 */
    static final class ObservingJdbcTemplate extends JdbcTemplate {

        private final SqlObservationRegistry registry;

        ObservingJdbcTemplate(JdbcTemplate source, SqlObservationRegistry registry) {
            super(source.getDataSource());
            this.registry = registry;
        }

        @Override
        public void execute(String sql) throws DataAccessException {
            if (registry.isRecording() && isSetTransactionReadOnly(sql)) {
                final Connection[] executedOn = new Connection[1];
                super.execute((StatementCallback<Void>) stmt -> {
                    executedOn[0] = stmt.getConnection();
                    stmt.execute(sql);
                    return null;
                });
                registry.record(SqlObservationRegistry.KIND_SET_TRANSACTION, "SET_TRANSACTION", executedOn[0]);
            } else {
                super.execute(sql);
            }
        }

        private static boolean isSetTransactionReadOnly(String sql) {
            return sql != null && "SET TRANSACTION READ ONLY".equalsIgnoreCase(sql.trim());
        }
    }

    /** MyBatis 观测：从 {@code StatementHandler.prepare(Connection, …)} 的参数取得 Mapper 实际连接。 */
    @Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
            args = {Connection.class, Integer.class}))
    static final class MapperStatementObserver implements Interceptor {

        private final SqlObservationRegistry registry;

        MapperStatementObserver(SqlObservationRegistry registry) {
            this.registry = registry;
        }

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            if (registry.isRecording() && invocation.getArgs().length > 0
                    && invocation.getArgs()[0] instanceof Connection) {
                Connection connection = (Connection) invocation.getArgs()[0];
                String sql = null;
                Object target = invocation.getTarget();
                if (target instanceof StatementHandler) {
                    sql = ((StatementHandler) target).getBoundSql().getSql();
                }
                registry.record(SqlObservationRegistry.KIND_MAPPER, classify(sql), connection);
            }
            return invocation.proceed();
        }

        @Override
        public Object plugin(Object target) {
            return Plugin.wrap(target, this);
        }

        @Override
        public void setProperties(Properties properties) {
            // no properties
        }

        private static String classify(String sql) {
            if (sql == null) {
                return "OTHER";
            }
            String upper = sql.toUpperCase(Locale.ROOT);
            if (upper.contains("CDC_STATS_CUMULATIVE_OVERVIEW")) {
                return "CUMULATIVE";
            }
            if (upper.contains("CDC_STATS_DAILY_OVERVIEW")) {
                return "DAILY";
            }
            if (upper.contains("CDC_STATS_HOURLY_OVERVIEW")) {
                return "HOURLY";
            }
            if (upper.contains("CDC_STATS_DIM_DAILY")) {
                return "DIM_DAILY";
            }
            if (upper.contains("CDC_STATS_DIM_CUMULATIVE")) {
                return "DIM_CUMULATIVE";
            }
            if (upper.contains("CDC_CLIENT_MULTIPLE")) {
                return "CONFIG_CLIENT";
            }
            if (upper.contains("CDC_DATA_SUBSCRIBE")) {
                return "CONFIG_SUBSCRIBE";
            }
            if (upper.contains("CDC_DATA_SOURCE")) {
                return "CONFIG_DATA_SOURCE";
            }
            return "OTHER";
        }
    }
}
