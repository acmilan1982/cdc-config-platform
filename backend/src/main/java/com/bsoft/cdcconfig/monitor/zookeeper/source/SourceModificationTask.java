package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.datasource.connection.ConnectionFactory;
import com.bsoft.cdcconfig.monitor.zookeeper.config.SourceModificationProperties;
import com.bsoft.cdcconfig.monitor.zookeeper.support.MonitorTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 单源库订阅表最近修改时间异步任务。按 DATABASE.md §3、§4 执行：
 * 先严格解析清单，再收集连接参数错误，全部合法后以只读事务分批查询
 * ALL_TAB_MODIFICATIONS。任何失败只影响本源库并保留分类原因与原始异常诊断。
 */
@Component
public class SourceModificationTask {

    private static final Logger log = LoggerFactory.getLogger(SourceModificationTask.class);

    private static final String ORACLE_DRIVER = "oracle.jdbc.OracleDriver";
    private static final String SQL_PREFIX =
            "SELECT TO_CHAR(MAX(m.TIMESTAMP), 'YYYY-MM-DD HH24:MI:SS') AS latest_modified_time\n"
                    + "FROM ALL_TAB_MODIFICATIONS m\n";
    private static final Pattern ORA_CODE_PATTERN = Pattern.compile("(?i)ora-\\d{5}");

    private final ConnectionFactory connectionFactory;
    private final SourceModificationProperties properties;
    private final Supplier<LocalDateTime> nowProvider;

    @Autowired
    public SourceModificationTask(ConnectionFactory connectionFactory, SourceModificationProperties properties) {
        this(connectionFactory, properties, MonitorTime::now);
    }

    public SourceModificationTask(ConnectionFactory connectionFactory, SourceModificationProperties properties,
                                  Supplier<LocalDateTime> nowProvider) {
        this.connectionFactory = connectionFactory;
        this.properties = properties;
        this.nowProvider = nowProvider;
    }

    public SourceModificationResult execute(SourceTaskInput input) {
        if (input == null) {
            return SourceModificationResult.failedPreAttempt(
                    SourceModificationResult.FAILURE_STAGE_CONFIG, "查询任务参数缺失", currentTime(), null);
        }
        List<SourceTaskInput.SubscriptionInput> subscriptions = input.getSubscriptions();
        if (subscriptions == null || subscriptions.isEmpty()) {
            return SourceModificationResult.noSubscription();
        }
        SubscriptionTableParser.ParseOutcome parsed =
                SubscriptionTableParser.parse(input.getDataSourceId(), subscriptions);
        if (parsed.hasErrors()) {
            return SourceModificationResult.parseFailed(currentTime(), parsed.getErrors());
        }
        List<String> parameterErrors = validateParameters(input);
        if (!parameterErrors.isEmpty()) {
            return SourceModificationResult.failedPreAttempt(
                    SourceModificationResult.FAILURE_STAGE_CONFIG, joinLines(parameterErrors), currentTime(), null);
        }
        return executeQuery(input, parsed.getPairs());
    }

    private List<String> validateParameters(SourceTaskInput input) {
        List<String> reasons = new ArrayList<>();
        if (isBlank(input.getHost())) {
            reasons.add("连接地址缺失");
        }
        if (!isValidPort(input.getPort())) {
            reasons.add("端口缺失或无效");
        }
        if (isBlank(input.getServiceName())) {
            reasons.add("服务名缺失");
        }
        if (isBlank(input.getUserName())) {
            reasons.add("用户名缺失");
        }
        if (isBlank(input.getPassword())) {
            reasons.add("密码缺失");
        }
        if (input.getType() == null || !"ORACLE".equalsIgnoreCase(input.getType().trim())) {
            reasons.add("源库类型不支持此查询");
        }
        return reasons;
    }

    private SourceModificationResult executeQuery(SourceTaskInput input,
                                                  List<SubscriptionTableParser.TablePair> pairs) {
        Connection connection = null;
        try {
            Properties connectionProperties = new Properties();
            connectionProperties.setProperty("oracle.net.CONNECT_TIMEOUT",
                    String.valueOf(properties.getConnectTimeoutMs()));
            connectionProperties.setProperty("oracle.jdbc.ReadTimeout",
                    String.valueOf(properties.getReadTimeoutMs()));
            String url = "jdbc:oracle:thin:@//" + input.getHost().trim() + ":" + input.getPort().trim()
                    + "/" + input.getServiceName().trim();
            try {
                connection = connectionFactory.open(url, ORACLE_DRIVER, connectionProperties,
                        input.getUserName(), input.getPassword());
            } catch (Exception connectError) {
                log.warn("source-modification connect failed source={}", input.getDataSourceId(), connectError);
                return SourceModificationResult.failedAttempted(
                        SourceModificationResult.FAILURE_STAGE_CONNECT,
                        classifyFailure(connectError, true), currentTime(), connectError);
            }
            if (connection == null) {
                log.warn("source-modification connect failed source={} error=nullConnection",
                        input.getDataSourceId());
                return SourceModificationResult.failedAttempted(
                        SourceModificationResult.FAILURE_STAGE_CONNECT, "源库连接失败", currentTime(), null);
            }
            String latest;
            try {
                latest = runBatches(connection, pairs);
            } catch (InvalidSourceTimeException invalidTime) {
                Throwable cause = invalidTime.getCause() != null ? invalidTime.getCause() : invalidTime;
                log.warn("source-modification query failed source={}", input.getDataSourceId(), cause);
                return SourceModificationResult.failedAttempted(
                        SourceModificationResult.FAILURE_STAGE_QUERY, "源库返回时间格式无效", currentTime(), cause);
            } catch (Exception queryError) {
                log.warn("source-modification query failed source={}", input.getDataSourceId(), queryError);
                return SourceModificationResult.failedAttempted(
                        SourceModificationResult.FAILURE_STAGE_QUERY,
                        classifyFailure(queryError, false), currentTime(), queryError);
            }
            return SourceModificationResult.success(latest, currentTime());
        } finally {
            closeQuietly(connection);
        }
    }

    private String runBatches(Connection connection, List<SubscriptionTableParser.TablePair> pairs)
            throws Exception {
        boolean originalAutoCommit = connection.getAutoCommit();
        boolean autoCommitChanged = false;
        boolean rolledBack = false;
        try {
            connection.setAutoCommit(false);
            autoCommitChanged = true;
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET TRANSACTION READ ONLY");
            }
            LocalDateTime latest = null;
            int batchSize = properties.getTableBatchSize();
            if (batchSize < 1) {
                batchSize = 1;
            }
            for (int from = 0; from < pairs.size(); from += batchSize) {
                int to = Math.min(pairs.size(), from + batchSize);
                List<SubscriptionTableParser.TablePair> batch = pairs.subList(from, to);
                String sql = buildSql(batch.size());
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    ps.setQueryTimeout(properties.getQueryTimeoutSeconds());
                    int index = 1;
                    for (SubscriptionTableParser.TablePair pair : batch) {
                        ps.setString(index++, pair.getSchema());
                        ps.setString(index++, pair.getTable());
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            String value = rs.getString(1);
                            LocalDateTime parsed = parseSourceTime(value);
                            if (parsed != null && (latest == null || parsed.isAfter(latest))) {
                                latest = parsed;
                            }
                        }
                    }
                }
            }
            connection.rollback();
            rolledBack = true;
            return latest == null ? null : latest.format(MonitorTime.FORMATTER);
        } finally {
            if (!rolledBack) {
                try {
                    connection.rollback();
                } catch (Exception ignored) {
                    // 忽略清理异常
                }
            }
            if (autoCommitChanged) {
                try {
                    connection.setAutoCommit(originalAutoCommit);
                } catch (Exception ignored) {
                    // 忽略清理异常
                }
            }
        }
    }

    static String buildSql(int pairCount) {
        StringBuilder builder = new StringBuilder(SQL_PREFIX);
        for (int i = 0; i < pairCount; i++) {
            if (i == 0) {
                builder.append("WHERE (m.TABLE_OWNER = ? AND m.TABLE_NAME = ?)");
            } else {
                builder.append("\n   OR (m.TABLE_OWNER = ? AND m.TABLE_NAME = ?)");
            }
        }
        return builder.toString();
    }

    private static LocalDateTime parseSourceTime(String value) throws InvalidSourceTimeException {
        if (value == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim(), MonitorTime.STRICT_FORMATTER);
        } catch (DateTimeParseException e) {
            throw new InvalidSourceTimeException(e);
        }
    }

    private static final class InvalidSourceTimeException extends Exception {
        InvalidSourceTimeException(Throwable cause) {
            super(null, cause, false, false);
        }
    }

    private String currentTime() {
        return MonitorTime.format(nowProvider.get());
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static boolean isValidPort(String port) {
        if (port == null) {
            return false;
        }
        String value = port.trim();
        if (value.isEmpty() || value.length() > 5) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        int numeric = Integer.parseInt(value);
        return numeric >= 1 && numeric <= 65535;
    }

    private static String joinLines(List<String> lines) {
        StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(line);
        }
        return builder.toString();
    }

    private static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (Exception ignored) {
            // 忽略关闭异常
        }
    }

    private static String classifyFailure(Throwable error, boolean connectPhase) {
        String message = collectLowerMessages(error);
        SQLException sqlException = findSqlException(error);
        String oraCode = extractOraCode(error, sqlException);
        String sqlState = sqlException == null ? null : sqlException.getSQLState();
        if (connectPhase) {
            for (Throwable t = error; t != null; t = t.getCause()) {
                if (t instanceof ClassNotFoundException) {
                    return "驱动不支持";
                }
                if (t instanceof UnknownHostException) {
                    return "连接地址无法解析";
                }
                if (t instanceof SocketTimeoutException) {
                    return "连接超时";
                }
            }
            if ("ORA-01017".equals(oraCode) || "28000".equals(sqlState)
                    || message.contains("invalid username") || message.contains("access denied")) {
                return "凭据认证失败";
            }
            if ("ORA-12514".equals(oraCode) || "ORA-12505".equals(oraCode)
                    || message.contains("listener") || message.contains("service name")) {
                return "服务名无效或不可用";
            }
            if ("ORA-01031".equals(oraCode) || message.contains("insufficient privileges")) {
                return "权限不足（ORA-01031）";
            }
            if ("ORA-12170".equals(oraCode) || message.contains("timeout")
                    || message.contains("timed out")) {
                return "连接超时";
            }
            if (hasCause(error, ConnectException.class) || message.contains("connection refused")
                    || message.contains("no route to host") || message.contains("network is unreachable")
                    || message.contains("unreachable") || message.contains("could not connect")
                    || message.contains("cannot connect")) {
                return "源库连接失败";
            }
            return "源库连接失败";
        }
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLTimeoutException) {
                return "SQL 查询超时";
            }
        }
        if ("ORA-01013".equals(oraCode)) {
            return "SQL 查询超时";
        }
        if (hasCause(error, SocketTimeoutException.class) || message.contains("socket read timed out")
                || message.contains("read timed out")) {
            return "读取超时";
        }
        if ("ORA-01017".equals(oraCode) || "28000".equals(sqlState)) {
            return "凭据认证失败";
        }
        if ("ORA-01031".equals(oraCode) || message.contains("insufficient privileges")) {
            return "权限不足（ORA-01031）";
        }
        if (message.contains("timeout") || message.contains("timed out")) {
            return "查询超时";
        }
        return "查询执行失败";
    }

    private static SQLException findSqlException(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException) {
                return (SQLException) t;
            }
        }
        return null;
    }

    private static String extractOraCode(Throwable error, SQLException sqlException) {
        if (sqlException != null && sqlException.getErrorCode() > 0) {
            return String.format("ORA-%05d", sqlException.getErrorCode());
        }
        String messages = collectLowerMessages(error).toUpperCase();
        Matcher matcher = ORA_CODE_PATTERN.matcher(messages);
        if (matcher.find()) {
            return matcher.group().toUpperCase();
        }
        return null;
    }

    private static String collectLowerMessages(Throwable error) {
        StringBuilder builder = new StringBuilder();
        int depth = 0;
        for (Throwable t = error; t != null && depth < 10; t = t.getCause(), depth++) {
            String message = t.getMessage();
            if (message != null) {
                builder.append(message.toLowerCase()).append(' ');
            }
        }
        return builder.toString();
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
