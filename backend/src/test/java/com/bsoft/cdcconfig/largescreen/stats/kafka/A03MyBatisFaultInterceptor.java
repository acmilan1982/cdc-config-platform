package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * 测试侧 MyBatis 拦截器：记录关键写入的真实 statement id、绑定参数、影响行数、
 * 实际连接 SID 与事务活动标记；仅在真实写入返回后按测试钩子抛一次性异常。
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

    private static final List<String> PARAM_KEYS = Collections.unmodifiableList(java.util.Arrays.asList(
            "taskCode", "topic", "partition", "oldOffset", "newOffset",
            "successInc", "errorInc", "increment", "statDate", "statHour",
            "dimType", "dimValue", "batchTime"));

    public static final class InjectedFaultException extends RuntimeException {
        public InjectedFaultException(String message) {
            super(message);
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

    private final ThreadLocal<PrepareCapture> currentPrepare = new ThreadLocal<>();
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
        Connection connection = (Connection) invocation.getArgs()[0];
        if (connection == null) {
            throw new AssertionError("Write statement prepared without a bound JDBC connection");
        }
        boolean txActive = TransactionSynchronizationManager.isActualTransactionActive();
        if (!txActive) {
            throw new AssertionError("Write statement prepared outside active Spring transaction: "
                    + firstLine(sql));
        }
        Identity identity = readIdentity(connection);
        assertExpectedIdentity(identity, firstLine(sql));
        currentPrepare.set(new PrepareCapture(connection, identity.sid, identity.user,
                identity.sessionUser, identity.currentSchema, txActive, sql));
        try {
            return invocation.proceed();
        } catch (Throwable t) {
            currentPrepare.remove();
            throw t;
        }
    }

    private Object interceptUpdate(Invocation invocation) throws Throwable {
        MappedStatement statement = (MappedStatement) invocation.getArgs()[0];
        Object parameter = invocation.getArgs()[1];
        String statementId = statement.getId();
        if (statementId == null || !statementId.startsWith(A03ExpectedLedger.MAPPER_PACKAGE)) {
            return invocation.proceed();
        }
        PrepareCapture capture = currentPrepare.get();
        if (capture == null) {
            throw new AssertionError(
                    "StatementHandler.prepare was not observed for mapper write: " + statementId);
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new AssertionError("Mapper write invoked outside active Spring transaction: "
                    + statementId);
        }
        Object raw;
        try {
            raw = invocation.proceed();
        } finally {
            currentPrepare.remove();
        }
        if (!(raw instanceof Integer)) {
            throw new AssertionError("Unexpected mapper update result type for " + statementId
                    + ": " + (raw == null ? "null" : raw.getClass().getName()));
        }
        int rows = (Integer) raw;
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new AssertionError("Transaction became inactive after mapper write: " + statementId);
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
        WriteCallback currentCallback = callback;
        if (currentCallback != null) {
            currentCallback.onWrite(event, snapshot);
        }
        return raw;
    }

    private boolean isWatchedWriteSql(String sql) {
        if (sql == null) {
            return false;
        }
        String normalized = sql.trim().toUpperCase(Locale.ROOT);
        return normalized.startsWith("UPDATE CDC_STATS_KAFKA_OFFSET")
                || normalized.startsWith("INSERT INTO CDC_STATS_KAFKA_OFFSET")
                || normalized.startsWith("MERGE INTO CDC_STATS_");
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
        currentPrepare.remove();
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
