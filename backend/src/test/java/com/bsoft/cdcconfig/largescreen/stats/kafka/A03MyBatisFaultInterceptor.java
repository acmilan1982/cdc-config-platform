package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * 测试侧 MyBatis 拦截器：在每次 Executor.update 调用内建立独立上下文，绑定本次
 * StatementHandler.prepare 捕获的连接/事务/身份信息，执行后核对实际影响行数与
 * SQL/statement 对应关系及同一事务连接身份，再记录真实写入并按钩子触发一次性故障。
 * 无捕获、错误连接、执行失败或上下文不匹配均不得记为成功命中，异常时清理本次上下文。
 */
@Intercepts({
        @Signature(type = Executor.class, method = "update",
                args = {MappedStatement.class, Object.class}),
        @Signature(type = StatementHandler.class, method = "prepare",
                args = {Connection.class, Integer.class})
})
public class A03MyBatisFaultInterceptor implements Interceptor {

    public static final String EXPECTED_DB_USER = "LSA03TR01";

    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final List<String> PARAM_KEYS = Collections.unmodifiableList(Arrays.asList(
            "taskCode", "topic", "partition", "oldOffset", "newOffset", "nextOffset",
            "successInc", "errorInc", "increment", "statDate", "statHour",
            "dimType", "dimValue", "batchTime"));

    private static final String[][] WATCHED_SQL_TARGETS = {
            {"UPDATE CDC_STATS_KAFKA_OFFSET",
                    A03ExpectedLedger.MAPPER_PACKAGE + "KafkaOffsetMapper.casAdvance"},
            {"INSERT INTO CDC_STATS_KAFKA_OFFSET",
                    A03ExpectedLedger.MAPPER_PACKAGE + "KafkaOffsetMapper.insertIfAbsent"},
            {"MERGE INTO CDC_STATS_CUMULATIVE_OVERVIEW",
                    A03ExpectedLedger.MAPPER_PACKAGE + "CumulativeOverviewMapper.mergeIncrement"},
            {"MERGE INTO CDC_STATS_DAILY_OVERVIEW",
                    A03ExpectedLedger.MAPPER_PACKAGE + "DailyOverviewMapper.mergeIncrement"},
            {"MERGE INTO CDC_STATS_HOURLY_OVERVIEW",
                    A03ExpectedLedger.MAPPER_PACKAGE + "HourlyOverviewMapper.mergeIncrement"},
            {"MERGE INTO CDC_STATS_DIM_CUMULATIVE",
                    A03ExpectedLedger.MAPPER_PACKAGE + "DimCumulativeMapper.mergeIncrement"},
            {"MERGE INTO CDC_STATS_DIM_DAILY",
                    A03ExpectedLedger.MAPPER_PACKAGE + "DimDailyMapper.mergeIncrement"}
    };

    public static final class InjectedFaultException extends RuntimeException {
        public InjectedFaultException(String message) {
            super(message);
        }

        public InjectedFaultException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public interface WriteCallback {
        void onWrite(WriteEvent event, List<WriteEvent> allEvents);
    }

    public static final class WriteEvent {
        private final int sequence;
        private final String statementId;
        private final Map<String, Object> params;
        private final int rows;
        private final String connectionSid;
        private final String user;
        private final String sessionUser;
        private final String currentSchema;
        private final boolean txActive;
        private final Connection connection;
        private final String sql;

        WriteEvent(int sequence,
                   String statementId,
                   Map<String, Object> params,
                   int rows,
                   String connectionSid,
                   String user,
                   String sessionUser,
                   String currentSchema,
                   boolean txActive,
                   Connection connection,
                   String sql) {
            this.sequence = sequence;
            this.statementId = statementId;
            this.params = Collections.unmodifiableMap(new LinkedHashMap<>(params));
            this.rows = rows;
            this.connectionSid = connectionSid;
            this.user = user;
            this.sessionUser = sessionUser;
            this.currentSchema = currentSchema;
            this.txActive = txActive;
            this.connection = connection;
            this.sql = sql;
        }

        public int getSequence() { return sequence; }

        public String getStatementId() { return statementId; }

        public Map<String, Object> getParams() { return params; }

        public int getRows() { return rows; }

        public String getConnectionSid() { return connectionSid; }

        public String getUser() { return user; }

        public String getSessionUser() { return sessionUser; }

        public String getCurrentSchema() { return currentSchema; }

        public boolean isTxActive() { return txActive; }

        public Connection getConnection() { return connection; }

        public String getSql() { return sql; }

        @Override
        public String toString() {
            return "WriteEvent{#" + sequence + ", " + statementId + ", rows=" + rows
                    + ", sid=" + connectionSid + ", txActive=" + txActive
                    + ", params=" + params + "}";
        }
    }

    private static final class PrepareCapture {
        private final Connection connection;
        private final String connectionSid;
        private final String user;
        private final String sessionUser;
        private final String currentSchema;
        private final boolean txActive;
        private final String sql;

        private PrepareCapture(Connection connection,
                               String connectionSid,
                               String user,
                               String sessionUser,
                               String currentSchema,
                               boolean txActive,
                               String sql) {
            this.connection = connection;
            this.connectionSid = connectionSid;
            this.user = user;
            this.sessionUser = sessionUser;
            this.currentSchema = currentSchema;
            this.txActive = txActive;
            this.sql = sql;
        }
    }

    private static final class CallContext {
        private final String statementId;
        private PrepareCapture capture;
        private boolean prepared;
        private boolean failed;

        private CallContext(String statementId) {
            this.statementId = statementId;
        }
    }

    private final ThreadLocal<CallContext> currentCall = new ThreadLocal<>();
    private final List<WriteEvent> events = new ArrayList<>();
    private int sequence;
    private volatile WriteCallback callback;

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        if (invocation.getTarget() instanceof StatementHandler) {
            return interceptPrepare(invocation);
        }
        if (invocation.getTarget() instanceof Executor) {
            return interceptUpdate(invocation);
        }
        return invocation.proceed();
    }

    private Object interceptPrepare(Invocation invocation) throws Throwable {
        StatementHandler handler = (StatementHandler) invocation.getTarget();
        String sql = handler.getBoundSql().getSql();
        if (!isWatchedWriteSql(sql)) {
            return invocation.proceed();
        }
        CallContext context = currentCall.get();
        if (context == null) {
            throw new AssertionError("Write statement prepared without active mapper update context: "
                    + firstLine(sql));
        }
        Connection connection = (Connection) invocation.getArgs()[0];
        if (connection == null) {
            context.failed = true;
            throw new AssertionError("Write statement prepared without a bound JDBC connection");
        }
        boolean txActive = TransactionSynchronizationManager.isActualTransactionActive();
        if (!txActive) {
            context.failed = true;
            throw new AssertionError("Write statement prepared outside active Spring transaction: "
                    + firstLine(sql));
        }
        String expectedStatementId = expectedStatementIdForSql(sql);
        if (expectedStatementId == null || !expectedStatementId.equals(context.statementId)) {
            context.failed = true;
            throw new AssertionError("Write SQL does not correspond to mapper statement: statement="
                    + context.statementId + ", sqlMapsTo=" + expectedStatementId
                    + ", sql=" + firstLine(sql));
        }
        if (context.prepared) {
            context.failed = true;
            throw new AssertionError("StatementHandler.prepare captured more than once for "
                    + context.statementId);
        }
        Identity identity = readIdentity(connection);
        assertExpectedIdentity(identity, firstLine(sql));
        PrepareCapture capture = new PrepareCapture(connection, identity.sid, identity.user,
                identity.sessionUser, identity.currentSchema, txActive, sql);
        context.prepared = true;
        context.capture = capture;
        try {
            return invocation.proceed();
        } catch (Throwable t) {
            context.capture = null;
            context.failed = true;
            throw t;
        }
    }

    private Object interceptUpdate(Invocation invocation) throws Throwable {
        MappedStatement statement = (MappedStatement) invocation.getArgs()[0];
        Object parameter = invocation.getArgs()[1];
        String statementId = statement == null ? null : statement.getId();
        if (statementId == null || !statementId.startsWith(A03ExpectedLedger.MAPPER_PACKAGE)) {
            return invocation.proceed();
        }
        if (currentCall.get() != null) {
            throw new AssertionError("Nested mapper write is not supported inside call context: "
                    + currentCall.get().statementId + " -> " + statementId);
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new AssertionError("Mapper write invoked outside active Spring transaction: "
                    + statementId);
        }
        CallContext context = new CallContext(statementId);
        currentCall.set(context);
        try {
            Object raw;
            try {
                raw = invocation.proceed();
            } catch (Throwable t) {
                context.failed = true;
                context.capture = null;
                throw t;
            }
            if (context.failed) {
                throw new AssertionError("Mapper write context was marked failed: " + statementId);
            }
            PrepareCapture capture = context.capture;
            if (capture == null || !context.prepared) {
                throw new AssertionError(
                        "StatementHandler.prepare was not observed for mapper write: " + statementId);
            }
            if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("Transaction became inactive after mapper write: "
                        + statementId);
            }
            String expectedFromSql = expectedStatementIdForSql(capture.sql);
            if (!statementId.equals(expectedFromSql)) {
                throw new AssertionError("Captured write SQL does not correspond to executed statement: "
                        + statementId + ", sqlMapsTo=" + expectedFromSql);
            }
            verifyConnectionAfterExecute(capture, statementId);
            if (!(raw instanceof Integer)) {
                throw new AssertionError("Unexpected mapper update result type for " + statementId
                        + ": " + (raw == null ? "null" : raw.getClass().getName()));
            }
            int rows = (Integer) raw;
            if (rows != 1) {
                throw new AssertionError("Mapper write affected rows must be 1 for " + statementId
                        + ", actual=" + rows);
            }
            Map<String, Object> params = extractParams(parameter, statementId);
            WriteEvent event;
            List<WriteEvent> snapshot;
            synchronized (this) {
                sequence++;
                event = new WriteEvent(sequence, statementId, params, rows,
                        capture.connectionSid, capture.user, capture.sessionUser,
                        capture.currentSchema, capture.txActive, capture.connection, capture.sql);
                events.add(event);
                snapshot = new ArrayList<>(events);
            }
            // 触发故障或回调前清理本次调用上下文，避免回调/异常把本次证据串用到后续调用
            if (currentCall.get() == context) {
                currentCall.remove();
            }
            context.capture = null;
            WriteCallback currentCallback = callback;
            if (currentCallback != null) {
                currentCallback.onWrite(event, snapshot);
            }
            return raw;
        } finally {
            if (currentCall.get() == context) {
                currentCall.remove();
            }
            context.capture = null;
        }
    }

    private void verifyConnectionAfterExecute(PrepareCapture capture, String statementId) {
        Connection connection = capture.connection;
        try {
            if (connection.isClosed()) {
                throw new AssertionError("Transaction connection was closed after mapper write: "
                        + statementId);
            }
        } catch (SQLException e) {
            throw new AssertionError("Failed to inspect transaction connection after write "
                    + statementId + ": " + e.getClass().getSimpleName());
        }
        Identity after = readIdentity(connection);
        assertExpectedIdentity(after, firstLine(capture.sql));
        if (!capture.connectionSid.equals(after.sid)
                || !capture.user.equals(after.user)
                || !capture.sessionUser.equals(after.sessionUser)
                || !capture.currentSchema.equals(after.currentSchema)) {
            throw new AssertionError("Transaction connection identity changed during write "
                    + statementId + ": before=" + capture.connectionSid + "/" + capture.user
                    + "/" + capture.currentSchema + ", after=" + after.sid + "/" + after.user
                    + "/" + after.currentSchema);
        }
    }

    static boolean isWatchedWriteSql(String sql) {
        return expectedStatementIdForSql(sql) != null;
    }

    static String expectedStatementIdForSql(String sql) {
        if (sql == null) {
            return null;
        }
        String normalized = sql.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        for (String[] target : WATCHED_SQL_TARGETS) {
            if (normalized.equals(target[0]) || normalized.startsWith(target[0] + " ")) {
                return target[1];
            }
        }
        return null;
    }

    private Map<String, Object> extractParams(Object parameter, String statementId) {
        if (!(parameter instanceof Map)) {
            throw new AssertionError("Mapper parameter is not a ParamMap for " + statementId);
        }
        Map<?, ?> source = (Map<?, ?>) parameter;
        Map<String, Object> canonical = new LinkedHashMap<>();
        for (String key : PARAM_KEYS) {
            if (!source.containsKey(key)) {
                continue;
            }
            Object value = source.get(key);
            if (value == null) {
                canonical.put(key, null);
            } else if (value instanceof Number) {
                canonical.put(key, ((Number) value).longValue());
            } else if (value instanceof Timestamp) {
                LocalDateTime time = ((Timestamp) value).toLocalDateTime();
                canonical.put(key, "batchTime".equals(key)
                        ? time.format(DATE_TIME_FORMAT)
                        : "statHour".equals(key) || "statDate".equals(key)
                        ? formatTemporalKey(key, time) : time.format(DATE_TIME_FORMAT));
            } else if (value instanceof java.sql.Date) {
                LocalDateTime time = ((java.sql.Date) value).toLocalDate().atStartOfDay();
                canonical.put(key, formatTemporalKey(key, time));
            } else if (value instanceof java.util.Date) {
                LocalDateTime time = new Timestamp(
                        ((java.util.Date) value).getTime()).toLocalDateTime();
                canonical.put(key, formatTemporalKey(key, time));
            } else {
                canonical.put(key, value.toString());
            }
        }
        return canonical;
    }

    private String formatTemporalKey(String key, LocalDateTime time) {
        if ("statDate".equals(key)) {
            return time.toLocalDate().toString();
        }
        if ("statHour".equals(key)) {
            return time.format(DATE_TIME_FORMAT);
        }
        return time.format(DATE_TIME_FORMAT);
    }

    private Identity readIdentity(Connection connection) {
        String sql = "SELECT USER, SYS_CONTEXT('USERENV','SESSION_USER'), "
                + "SYS_CONTEXT('USERENV','CURRENT_SCHEMA'), SYS_CONTEXT('USERENV','SID') FROM DUAL";
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                throw new AssertionError("Identity query returned no rows");
            }
            Identity identity = new Identity(rs.getString(1), rs.getString(2),
                    rs.getString(3), rs.getString(4));
            if (rs.next()) {
                throw new AssertionError("Identity query returned more than one row");
            }
            return identity;
        } catch (SQLException e) {
            throw new AssertionError("Failed to read session identity on transaction connection: "
                    + e.getClass().getSimpleName());
        }
    }

    private void assertExpectedIdentity(Identity identity, String sqlHint) {
        if (!EXPECTED_DB_USER.equals(identity.user)
                || !EXPECTED_DB_USER.equals(identity.sessionUser)
                || !EXPECTED_DB_USER.equals(identity.currentSchema)) {
            throw new AssertionError("Unexpected database identity for write " + sqlHint
                    + ": user=" + identity.user + ", sessionUser=" + identity.sessionUser
                    + ", currentSchema=" + identity.currentSchema);
        }
        if (identity.sid == null || identity.sid.trim().isEmpty()) {
            throw new AssertionError("Empty session SID for write " + sqlHint);
        }
    }

    private static String firstLine(String sql) {
        if (sql == null) {
            return "";
        }
        int idx = sql.indexOf('\n');
        String line = idx >= 0 ? sql.substring(0, idx) : sql;
        return line.trim();
    }

    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    @Override
    public void setProperties(Properties properties) {
        // no configurable properties
    }

    public synchronized void setCallback(WriteCallback callback) {
        this.callback = callback;
    }

    public synchronized void reset() {
        currentCall.remove();
        events.clear();
        sequence = 0;
        callback = null;
    }

    public synchronized List<WriteEvent> getWrites() {
        return Collections.unmodifiableList(new ArrayList<>(events));
    }

    public synchronized int writeCount() {
        return events.size();
    }

    private static final class Identity {
        private final String user;
        private final String sessionUser;
        private final String currentSchema;
        private final String sid;

        private Identity(String user, String sessionUser, String currentSchema, String sid) {
            this.user = user;
            this.sessionUser = sessionUser;
            this.currentSchema = currentSchema;
            this.sid = sid;
        }
    }
}
