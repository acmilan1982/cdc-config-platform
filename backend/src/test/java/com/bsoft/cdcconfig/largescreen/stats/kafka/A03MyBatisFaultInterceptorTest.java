package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.mapping.SqlSource;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.plugin.Invocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * O2-A 第 1 项拦截时序离线正反例：每次调用独立上下文、捕获对应关系、
 * 影响行数/连接身份校验、执行失败与回调异常后的清理，以及串用证据防护。
 */
class A03MyBatisFaultInterceptorTest {

    private static final String SQL_CAS =
            "UPDATE CDC_STATS_KAFKA_OFFSET SET NEXT_OFFSET = #{newOffset}, "
                    + "UPDATE_TIME = #{batchTime} WHERE TASK_CODE = #{taskCode}";
    private static final String SQL_CUMULATIVE =
            "MERGE INTO CDC_STATS_CUMULATIVE_OVERVIEW t USING (SELECT #{taskCode} AS task_code FROM DUAL) s "
                    + "ON (t.TASK_CODE = s.task_code) WHEN MATCHED THEN UPDATE SET SUCCESS_COUNT = 1";

    private A03MyBatisFaultInterceptor interceptor;

    @BeforeEach
    void setUp() {
        TransactionSynchronizationManager.clear();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        interceptor = new A03MyBatisFaultInterceptor();
    }

    @AfterEach
    void tearDown() {
        interceptor.reset();
        TransactionSynchronizationManager.clear();
    }

    @Test
    void recordsSuccessfulWriteWithCapturedConnectionAndIdentity() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        AtomicInteger callbackCalls = new AtomicInteger();
        interceptor.setCallback((event, all) -> {
            callbackCalls.incrementAndGet();
            assertEquals(1, all.size());
            assertEquals(A03ExpectedLedger.STMT_CAS, event.getStatementId());
            assertEquals("111", event.getConnectionSid());
        });
        Executor executor = executorReturning(1, SQL_CAS, connection, "111");

        Object result = interceptUnwrapped(interceptor, updateInvocation(executor,
                A03ExpectedLedger.STMT_CAS, casParams()));

        assertEquals(1, result);
        assertEquals(1, callbackCalls.get());
        assertEquals(1, interceptor.writeCount());
        A03MyBatisFaultInterceptor.WriteEvent event = interceptor.getWrites().get(0);
        assertEquals(A03ExpectedLedger.STMT_CAS, event.getStatementId());
        assertEquals(1, event.getRows());
        assertEquals("111", event.getConnectionSid());
        assertEquals("LSA03TR01", event.getUser());
        assertEquals("LSA03TR01", event.getSessionUser());
        assertEquals("LSA03TR01", event.getCurrentSchema());
        assertTrue(event.isTxActive());
        assertEquals(1L, event.getParams().get("oldOffset"));
        assertEquals(2L, event.getParams().get("newOffset"));
        assertEquals("TASK", event.getParams().get("taskCode"));
        assertEquals("topic", event.getParams().get("topic"));
    }

    @Test
    void rejectsMissingPrepareCaptureAndDoesNotReusePreviousEvidence() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        Executor noPrepare = mock(Executor.class);
        when(noPrepare.update(any(MappedStatement.class), any())).thenReturn(1);

        AssertionError missing = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(noPrepare,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(missing.getMessage().contains("was not observed"));
        assertEquals(0, interceptor.writeCount());

        // 下一次正常调用不受上一次失败影响，且不会串用上次捕获
        Executor good = executorReturning(1, SQL_CAS,
                connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "222", false), "222");
        assertEquals(1, interceptUnwrapped(interceptor, updateInvocation(good,
                A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals(1, interceptor.writeCount());
        assertEquals("222", interceptor.getWrites().get(0).getConnectionSid());
    }

    @Test
    void rejectsWrongConnectionIdentityAtPrepare() throws Throwable {
        Connection wrongUser = connection("OTHER", "LSA03TR01", "LSA03TR01", "111", false);
        Executor executor = executorReturning(1, SQL_CAS, wrongUser, "111");

        AssertionError error = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(error.getMessage().contains("Unexpected database identity"));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void rejectsWrongSchemaAndBlankSid() throws Throwable {
        Connection wrongSchema = connection("LSA03TR01", "LSA03TR01", "CDC", "111", false);
        Executor executor = executorReturning(1, SQL_CAS, wrongSchema, "111");
        AssertionError error = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(error.getMessage().contains("Unexpected database identity"));

        Connection blankSid = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", " ", false);
        Executor executor2 = executorReturning(1, SQL_CAS, blankSid, " ");
        AssertionError sidError = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor2,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(sidError.getMessage().contains("Empty session SID"));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void rejectsIdentityChangeBetweenPrepareAndPostExecute() throws Throwable {
        Connection changing = mock(Connection.class);
        when(changing.isClosed()).thenReturn(false);
        ResultSet beforeIdentity = identityResultSet(
                "LSA03TR01", "LSA03TR01", "LSA03TR01", "111");
        ResultSet afterIdentity = identityResultSet(
                "LSA03TR01", "LSA03TR01", "LSA03TR01", "999");
        PreparedStatement beforePrepare = mock(PreparedStatement.class);
        when(beforePrepare.executeQuery()).thenReturn(beforeIdentity);
        PreparedStatement afterPrepare = mock(PreparedStatement.class);
        when(afterPrepare.executeQuery()).thenReturn(afterIdentity);
        when(changing.prepareStatement(anyString())).thenReturn(beforePrepare, afterPrepare);
        Executor executor = executorReturning(1, SQL_CAS, changing, "111");

        AssertionError error = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(error.getMessage().contains("identity changed"));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void rejectsInactiveTransactionAtPrepareAndUpdateEntry() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        TransactionSynchronizationManager.clear();

        Executor executor = executorReturning(1, SQL_CAS, connection, "111");
        AssertionError updateError = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(updateError.getMessage().contains("outside active Spring transaction"));

        TransactionSynchronizationManager.setActualTransactionActive(true);
        Executor inactiveAtPrepare = mock(Executor.class);
        when(inactiveAtPrepare.update(any(MappedStatement.class), any())).thenAnswer(invocation -> {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            runPrepare(interceptor, SQL_CAS, connection);
            return 1;
        });
        AssertionError prepareError = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(inactiveAtPrepare,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(prepareError.getMessage().contains("outside active Spring transaction"));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void rejectsPrepareWithoutUpdateContext() throws Throwable {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        StatementHandler handler = statementHandler(SQL_CAS, connection);
        Invocation prepareInvocation = new Invocation(handler,
                StatementHandler.class.getMethod("prepare", Connection.class, Integer.class),
                new Object[]{connection, 0});

        AssertionError error = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, prepareInvocation));
        assertTrue(error.getMessage().contains("without active mapper update context"));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void rejectsSqlAndStatementMismatch() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        Executor executor = executorReturning(1, SQL_CUMULATIVE, connection, "111");

        AssertionError error = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(error.getMessage().contains("does not correspond"));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void rejectsDuplicatePrepareCaptureWithinSingleCall() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        Executor executor = mock(Executor.class);
        when(executor.update(any(MappedStatement.class), any())).thenAnswer(invocation -> {
            runPrepare(interceptor, SQL_CAS, connection);
            runPrepare(interceptor, SQL_CAS, connection);
            return 1;
        });

        AssertionError error = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(error.getMessage().contains("more than once"));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void rejectsNonSingleAffectedRowsAndCleansContext() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        Executor zeroRows = executorReturning(0, SQL_CAS, connection, "111");
        AssertionError zeroError = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(zeroRows,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(zeroError.getMessage().contains("affected rows must be 1"));
        assertEquals(0, interceptor.writeCount());

        Executor twoRows = executorReturning(2, SQL_CAS, connection, "111");
        AssertionError twoError = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(twoRows,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(twoError.getMessage().contains("actual=2"));
        assertEquals(0, interceptor.writeCount());

        Executor good = executorReturning(1, SQL_CAS, connection, "111");
        assertEquals(1, interceptUnwrapped(interceptor, updateInvocation(good,
                A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals(1, interceptor.writeCount());
    }

    @Test
    void executionFailureDoesNotRecordHitAndDoesNotLeakContext() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        Executor failing = mock(Executor.class);
        when(failing.update(any(MappedStatement.class), any())).thenAnswer(invocation -> {
            runPrepare(interceptor, SQL_CAS, connection);
            throw new IllegalStateException("db execution failed");
        });

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(failing,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals("db execution failed", error.getMessage());
        assertEquals(0, interceptor.writeCount());

        Executor good = executorReturning(1, SQL_CAS, connection, "111");
        assertEquals(1, interceptUnwrapped(interceptor, updateInvocation(good,
                A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals(1, interceptor.writeCount());
    }

    @Test
    void prepareExecutionFailureDoesNotRecordHit() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        StatementHandler handler = mock(StatementHandler.class);
        BoundSql boundSql = mock(BoundSql.class);
        when(boundSql.getSql()).thenReturn(SQL_CAS);
        when(handler.getBoundSql()).thenReturn(boundSql);
        when(handler.prepare(any(Connection.class), any()))
                .thenThrow(new java.sql.SQLException("prepare failed"));
        Executor executor = mock(Executor.class);
        when(executor.update(any(MappedStatement.class), any())).thenAnswer(invocation -> {
            Invocation prepareInvocation = new Invocation(handler,
                    StatementHandler.class.getMethod("prepare", Connection.class, Integer.class),
                    new Object[]{connection, Integer.valueOf(0)});
            try {
                interceptUnwrapped(interceptor, prepareInvocation);
            } catch (Throwable t) {
                if (t instanceof RuntimeException) {
                    throw (RuntimeException) t;
                }
                throw new RuntimeException(t);
            }
            return 1;
        });

        Throwable error = assertThrows(RuntimeException.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(executor,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertNotNull(error);
        assertTrue(A03ExceptionChain.containsType(error, java.sql.SQLException.class),
                A03ExceptionChain.describe(error));
        assertEquals(0, interceptor.writeCount());
    }

    @Test
    void callbackFailureStillRecordsWriteButCleansContextForNextCall() throws Throwable {
        Connection connection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        interceptor.setCallback((event, all) -> {
            throw new A03MyBatisFaultInterceptor.InjectedFaultException("fault");
        });
        Executor first = executorReturning(1, SQL_CAS, connection, "111");
        Throwable thrown = assertThrows(A03MyBatisFaultInterceptor.InjectedFaultException.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(first,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals("fault", thrown.getMessage());
        assertEquals(1, interceptor.writeCount(),
                "executed write remains recorded but callback failure is not a second hit");

        interceptor.setCallback(null);
        Connection secondConnection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "333", false);
        Executor second = executorReturning(1, SQL_CAS, secondConnection, "333");
        assertEquals(1, interceptUnwrapped(interceptor, updateInvocation(second,
                A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals(2, interceptor.writeCount());
        assertEquals("333", interceptor.getWrites().get(1).getConnectionSid());
    }

    @Test
    void staleCallbackTriggersAgainOnNextWriteUntilExplicitlyCleared() throws Throwable {
        Connection firstConnection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "111", false);
        AtomicInteger callbackCalls = new AtomicInteger();
        interceptor.setCallback((event, all) -> {
            int call = callbackCalls.incrementAndGet();
            if (call == 1) {
                throw new A03MyBatisFaultInterceptor.InjectedFaultException("fault");
            }
            throw new AssertionError("stale callback invoked again at call " + call);
        });
        Executor first = executorReturning(1, SQL_CAS, firstConnection, "111");
        assertThrows(A03MyBatisFaultInterceptor.InjectedFaultException.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(first,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals(1, callbackCalls.get());
        assertEquals(1, interceptor.writeCount());

        Connection staleConnection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "222", false);
        Executor stale = executorReturning(1, SQL_CAS, staleConnection, "222");
        AssertionError staleError = assertThrows(AssertionError.class,
                () -> interceptUnwrapped(interceptor, updateInvocation(stale,
                        A03ExpectedLedger.STMT_CAS, casParams())));
        assertTrue(staleError.getMessage().contains("stale callback invoked again"));
        assertEquals(2, callbackCalls.get());
        assertEquals(2, interceptor.writeCount(),
                "write is recorded before the stale callback runs again");

        interceptor.setCallback(null);
        Connection clearedConnection = connection("LSA03TR01", "LSA03TR01", "LSA03TR01", "333", false);
        Executor cleared = executorReturning(1, SQL_CAS, clearedConnection, "333");
        assertEquals(1, interceptUnwrapped(interceptor, updateInvocation(cleared,
                A03ExpectedLedger.STMT_CAS, casParams())));
        assertEquals(2, callbackCalls.get(), "cleared callback must not run again");
        assertEquals(3, interceptor.writeCount());
        assertEquals("111", interceptor.getWrites().get(0).getConnectionSid());
        assertEquals("222", interceptor.getWrites().get(1).getConnectionSid());
        assertEquals("333", interceptor.getWrites().get(2).getConnectionSid());
    }

    private static Object interceptUnwrapped(A03MyBatisFaultInterceptor target,
                                              Invocation invocation) throws Throwable {
        try {
            return target.intercept(invocation);
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable cause = e.getCause();
            throw cause == null ? e : cause;
        }
    }

    private Executor executorReturning(int rows, String sql, Connection connection,
                                       String sid) throws Exception {
        Executor executor = mock(Executor.class);
        when(executor.update(any(MappedStatement.class), any())).thenAnswer(invocation -> {
            runPrepare(interceptor, sql, connection);
            return rows;
        });
        return executor;
    }

    private static void runPrepare(A03MyBatisFaultInterceptor target, String sql,
                                   Connection connection) throws Throwable {
        StatementHandler handler = statementHandler(sql, connection);
        Invocation prepareInvocation = new Invocation(handler,
                StatementHandler.class.getMethod("prepare", Connection.class, Integer.class),
                new Object[]{connection, Integer.valueOf(0)});
        interceptUnwrapped(target, prepareInvocation);
    }

    private static StatementHandler statementHandler(String sql, Connection connection)
            throws Exception {
        StatementHandler handler = mock(StatementHandler.class);
        BoundSql boundSql = mock(BoundSql.class);
        when(boundSql.getSql()).thenReturn(sql);
        when(handler.getBoundSql()).thenReturn(boundSql);
        PreparedStatement ps = mock(PreparedStatement.class);
        when(handler.prepare(any(Connection.class), any())).thenReturn(ps);
        return handler;
    }

    private static Invocation updateInvocation(Executor executor, String statementId,
                                               Map<String, Object> params) throws Exception {
        Configuration configuration = new Configuration();
        SqlSource sqlSource = mock(SqlSource.class);
        MappedStatement statement = new MappedStatement.Builder(configuration, statementId,
                sqlSource, SqlCommandType.UPDATE).build();
        Method method = Executor.class.getMethod("update", MappedStatement.class, Object.class);
        return new Invocation(executor, method, new Object[]{statement, params});
    }

    private static Map<String, Object> casParams() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("taskCode", "TASK");
        params.put("topic", "topic");
        params.put("partition", 0);
        params.put("oldOffset", 1L);
        params.put("newOffset", 2L);
        params.put("batchTime", new java.sql.Timestamp(System.currentTimeMillis()));
        return params;
    }

    private static Connection connection(String user, String sessionUser, String schema,
                                         String sid, boolean closed) throws Exception {
        Connection connection = mock(Connection.class);
        when(connection.isClosed()).thenReturn(closed);
        when(connection.prepareStatement(anyString())).thenAnswer(invocation -> {
            ResultSet rs = identityResultSet(user, sessionUser, schema, sid);
            PreparedStatement ps = mock(PreparedStatement.class);
            when(ps.executeQuery()).thenReturn(rs);
            return ps;
        });
        return connection;
    }

    private static ResultSet identityResultSet(String user, String sessionUser, String schema,
                                               String sid) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString(1)).thenReturn(user);
        when(rs.getString(2)).thenReturn(sessionUser);
        when(rs.getString(3)).thenReturn(schema);
        when(rs.getString(4)).thenReturn(sid);
        return rs;
    }
}
