package com.bsoft.cdcconfig.monitor.zookeeper.snapshot;

import com.bsoft.cdcconfig.monitor.zookeeper.exception.ConfigDataLoadException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.Reader;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * 每次请求使用独立配置连接读取三表。关闭自动提交，事务首句 SET TRANSACTION READ ONLY，
 * 依次批量查询三表各一次（FG_ACTIVE='1' 下推）。CLOB 在 ResultSet 有效期内经字符流完整读取至 EOF，
 * 结束后关闭流/释放 CLOB/结束事务/恢复自动提交/关闭连接。任一失败整批丢弃并抛出配置加载异常。
 * 任何路径均不读取 CDC_DATA_SOURCE_RUN_STATE。
 */
@Component
public class ConfigSnapshotReader {

    private static final Logger log = LoggerFactory.getLogger(ConfigSnapshotReader.class);

    static final String SQL_CLIENTS =
            "SELECT CLIENT_ID, DATA_SOURCE_ID, FG_ACTIVE, CLIENT_DESC "
                    + "FROM CDC_CLIENT_MULTIPLE WHERE FG_ACTIVE = '1'";

    static final String SQL_DATA_SOURCES =
            "SELECT DATA_SOURCE_ID, FG_ACTIVE, DATA_SOURCE_CATEGORY, DATA_SOURCE_NAME, DATA_SOURCE_ORG, "
                    + "DATA_SOURCE_TYPE, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_SERVICE_NAME, "
                    + "DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD FROM CDC_DATA_SOURCE WHERE FG_ACTIVE = '1'";

    static final String SQL_SUBSCRIPTIONS =
            "SELECT DATA_SUB_ID, FG_ACTIVE, DATA_FROM_SOURCE_ID, DATA_TO_SOURCE_ID, DATA_SOURCE_TABLE "
                    + "FROM CDC_DATA_SUBSCRIBE WHERE FG_ACTIVE = '1'";

    private final DataSource dataSource;

    public ConfigSnapshotReader(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public ConfigSnapshot read() {
        Connection connection = null;
        boolean originalAutoCommit = true;
        boolean autoCommitChanged = false;
        boolean rolledBack = false;
        Statement statement = null;
        try {
            connection = dataSource.getConnection();
            originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            autoCommitChanged = true;
            statement = connection.createStatement();
            statement.execute("SET TRANSACTION READ ONLY");

            List<ConfigSnapshot.ClientRow> clients = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery(SQL_CLIENTS)) {
                while (rs.next()) {
                    clients.add(new ConfigSnapshot.ClientRow(
                            rs.getString("CLIENT_ID"),
                            rs.getString("DATA_SOURCE_ID"),
                            rs.getString("FG_ACTIVE"),
                            rs.getString("CLIENT_DESC")));
                }
            }

            List<ConfigSnapshot.DataSourceRow> dataSources = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery(SQL_DATA_SOURCES)) {
                while (rs.next()) {
                    dataSources.add(new ConfigSnapshot.DataSourceRow(
                            rs.getString("DATA_SOURCE_ID"),
                            rs.getString("FG_ACTIVE"),
                            rs.getString("DATA_SOURCE_CATEGORY"),
                            rs.getString("DATA_SOURCE_NAME"),
                            rs.getString("DATA_SOURCE_ORG"),
                            rs.getString("DATA_SOURCE_TYPE"),
                            rs.getString("DATA_SOURCE_HOST"),
                            rs.getString("DATA_SOURCE_PORT"),
                            rs.getString("DATA_SOURCE_SERVICE_NAME"),
                            rs.getString("DATA_SOURCE_USER_NAME"),
                            rs.getString("DATA_SOURCE_PASSWORD")));
                }
            }

            List<ConfigSnapshot.SubscribeRow> subscriptions = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery(SQL_SUBSCRIPTIONS)) {
                while (rs.next()) {
                    String dataSubId = rs.getString("DATA_SUB_ID");
                    String fgActive = rs.getString("FG_ACTIVE");
                    String fromSourceId = rs.getString("DATA_FROM_SOURCE_ID");
                    String toSourceId = rs.getString("DATA_TO_SOURCE_ID");
                    String tableText = readClobText(rs, "DATA_SOURCE_TABLE");
                    subscriptions.add(new ConfigSnapshot.SubscribeRow(
                            dataSubId, fgActive, fromSourceId, toSourceId, tableText));
                }
            }

            ConfigSnapshot snapshot = new ConfigSnapshot(clients, dataSources, subscriptions);
            statement.close();
            statement = null;
            connection.rollback();
            rolledBack = true;
            return snapshot;
        } catch (Exception e) {
            log.error("Config snapshot load failed", e);
            throw new ConfigDataLoadException("配置数据加载失败", e);
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (Exception ignored) {
                    // 忽略清理异常
                }
            }
            if (connection != null) {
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
                try {
                    connection.close();
                } catch (Exception ignored) {
                    // 忽略清理异常
                }
            }
        }
    }

    private static String readClobText(ResultSet rs, String column) throws Exception {
        Clob clob = rs.getClob(column);
        if (clob == null || rs.wasNull()) {
            if (clob != null) {
                freeQuietly(clob);
            }
            return null;
        }
        try {
            Reader reader = clob.getCharacterStream();
            if (reader == null) {
                long length = clob.length();
                return length <= 0 ? "" : clob.getSubString(1, (int) length);
            }
            try {
                StringBuilder builder = new StringBuilder();
                char[] buffer = new char[4096];
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    builder.append(buffer, 0, read);
                }
                return builder.toString();
            } finally {
                try {
                    reader.close();
                } catch (Exception ignored) {
                    // 忽略流关闭异常
                }
            }
        } finally {
            freeQuietly(clob);
        }
    }

    private static void freeQuietly(Clob clob) {
        try {
            clob.free();
        } catch (Exception ignored) {
            // 忽略释放异常
        }
    }
}
