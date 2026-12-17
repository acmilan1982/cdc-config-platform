package com.bsoft.cdcconfig.largescreen.stats.kafka;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 独立快照核对：每次用全新物理连接，以 SET TRANSACTION READ ONLY 作为事务首条语句，
 * 记录 SESSION_USER/CURRENT_SCHEMA/SID 并断言 LSA03TR01，查询六表精确 TASK_CODE 的
 * 行级结果与独立预期账本比对，随后 ROLLBACK 并关闭连接。
 */
public class A03IndependentSnapshotVerifier {

    public static final String EXPECTED_USER = "LSA03TR01";

    private static final Set<String> EXPECTED_TABLES = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList(
                    "CDC_STATS_CUMULATIVE_OVERVIEW",
                    "CDC_STATS_DAILY_OVERVIEW",
                    "CDC_STATS_DIM_CUMULATIVE",
                    "CDC_STATS_DIM_DAILY",
                    "CDC_STATS_HOURLY_OVERVIEW",
                    "CDC_STATS_KAFKA_OFFSET")));

    private final A03ExternalConfigLoader.DbConfig dbConfig;

    public A03IndependentSnapshotVerifier(A03ExternalConfigLoader.DbConfig dbConfig) {
        if (dbConfig == null) {
            throw new IllegalArgumentException("dbConfig is null");
        }
        if (!EXPECTED_USER.equals(dbConfig.getUsername())) {
            throw new IllegalArgumentException("DB username must be " + EXPECTED_USER);
        }
        this.dbConfig = dbConfig;
    }

    public static final class CumulativeRow {
        private final String taskCode;
        private final long successCount;
        private final long errorCount;
        private final long totalCount;
        private final String lastBatchId;
        private final Timestamp createTime;
        private final Timestamp updateTime;

        private CumulativeRow(String taskCode, long successCount, long errorCount, long totalCount,
                              String lastBatchId, Timestamp createTime, Timestamp updateTime) {
            this.taskCode = taskCode;
            this.successCount = successCount;
            this.errorCount = errorCount;
            this.totalCount = totalCount;
            this.lastBatchId = lastBatchId;
            this.createTime = createTime;
            this.updateTime = updateTime;
        }

        public String getTaskCode() { return taskCode; }

        public long getSuccessCount() { return successCount; }

        public long getErrorCount() { return errorCount; }

        public long getTotalCount() { return totalCount; }

        public String getLastBatchId() { return lastBatchId; }

        public Timestamp getCreateTime() { return createTime; }

        public Timestamp getUpdateTime() { return updateTime; }
    }

    public static final class DailyRow {
        private final String taskCode;
        private final LocalDate statDate;
        private final long successCount;
        private final long errorCount;
        private final long totalCount;
        private final String lastBatchId;
        private final Timestamp createTime;
        private final Timestamp updateTime;

        private DailyRow(String taskCode, LocalDate statDate, long successCount, long errorCount,
                         long totalCount, String lastBatchId, Timestamp createTime,
                         Timestamp updateTime) {
            this.taskCode = taskCode;
            this.statDate = statDate;
            this.successCount = successCount;
            this.errorCount = errorCount;
            this.totalCount = totalCount;
            this.lastBatchId = lastBatchId;
            this.createTime = createTime;
            this.updateTime = updateTime;
        }

        public String getTaskCode() { return taskCode; }

        public LocalDate getStatDate() { return statDate; }

        public long getSuccessCount() { return successCount; }

        public long getErrorCount() { return errorCount; }

        public long getTotalCount() { return totalCount; }

        public String getLastBatchId() { return lastBatchId; }

        public Timestamp getCreateTime() { return createTime; }

        public Timestamp getUpdateTime() { return updateTime; }
    }

    public static final class HourlyRow {
        private final String taskCode;
        private final LocalDateTime statHour;
        private final long totalCount;
        private final Timestamp updateTime;

        private HourlyRow(String taskCode, LocalDateTime statHour, long totalCount,
                          Timestamp updateTime) {
            this.taskCode = taskCode;
            this.statHour = statHour;
            this.totalCount = totalCount;
            this.updateTime = updateTime;
        }

        public String getTaskCode() { return taskCode; }

        public LocalDateTime getStatHour() { return statHour; }

        public long getTotalCount() { return totalCount; }

        public Timestamp getUpdateTime() { return updateTime; }
    }

    public static final class DimCumulativeRow {
        private final String taskCode;
        private final String dimType;
        private final String dimValue;
        private final long successCount;
        private final long errorCount;
        private final long totalCount;
        private final String lastBatchId;
        private final Timestamp createTime;
        private final Timestamp updateTime;

        private DimCumulativeRow(String taskCode, String dimType, String dimValue,
                                 long successCount, long errorCount, long totalCount,
                                 String lastBatchId, Timestamp createTime,
                                 Timestamp updateTime) {
            this.taskCode = taskCode;
            this.dimType = dimType;
            this.dimValue = dimValue;
            this.successCount = successCount;
            this.errorCount = errorCount;
            this.totalCount = totalCount;
            this.lastBatchId = lastBatchId;
            this.createTime = createTime;
            this.updateTime = updateTime;
        }

        public String getTaskCode() { return taskCode; }

        public String getDimType() { return dimType; }

        public String getDimValue() { return dimValue; }

        public long getSuccessCount() { return successCount; }

        public long getErrorCount() { return errorCount; }

        public long getTotalCount() { return totalCount; }

        public String getLastBatchId() { return lastBatchId; }

        public Timestamp getCreateTime() { return createTime; }

        public Timestamp getUpdateTime() { return updateTime; }
    }

    public static final class DimDailyRow {
        private final String taskCode;
        private final String dimType;
        private final String dimValue;
        private final LocalDate statDate;
        private final long successCount;
        private final long errorCount;
        private final long totalCount;
        private final String lastBatchId;
        private final Timestamp createTime;
        private final Timestamp updateTime;

        private DimDailyRow(String taskCode, String dimType, String dimValue, LocalDate statDate,
                            long successCount, long errorCount, long totalCount,
                            String lastBatchId, Timestamp createTime, Timestamp updateTime) {
            this.taskCode = taskCode;
            this.dimType = dimType;
            this.dimValue = dimValue;
            this.statDate = statDate;
            this.successCount = successCount;
            this.errorCount = errorCount;
            this.totalCount = totalCount;
            this.lastBatchId = lastBatchId;
            this.createTime = createTime;
            this.updateTime = updateTime;
        }

        public String getTaskCode() { return taskCode; }

        public String getDimType() { return dimType; }

        public String getDimValue() { return dimValue; }

        public LocalDate getStatDate() { return statDate; }

        public long getSuccessCount() { return successCount; }

        public long getErrorCount() { return errorCount; }

        public long getTotalCount() { return totalCount; }

        public String getLastBatchId() { return lastBatchId; }

        public Timestamp getCreateTime() { return createTime; }

        public Timestamp getUpdateTime() { return updateTime; }
    }

    public static final class SchemaIdentity {
        private final String user;
        private final String sessionUser;
        private final String currentSchema;
        private final String currentUser;
        private final String sid;
        private final List<String> tables;
        private final int synonymsCount;
        private final int dbLinksCount;
        private final int triggersCount;

        private SchemaIdentity(String user, String sessionUser, String currentSchema,
                               String currentUser, String sid, List<String> tables,
                               int synonymsCount, int dbLinksCount, int triggersCount) {
            this.user = user;
            this.sessionUser = sessionUser;
            this.currentSchema = currentSchema;
            this.currentUser = currentUser;
            this.sid = sid;
            this.tables = Collections.unmodifiableList(new ArrayList<>(tables));
            this.synonymsCount = synonymsCount;
            this.dbLinksCount = dbLinksCount;
            this.triggersCount = triggersCount;
        }

        public String getUser() { return user; }

        public String getSessionUser() { return sessionUser; }

        public String getCurrentSchema() { return currentSchema; }

        public String getCurrentUser() { return currentUser; }

        public String getSid() { return sid; }

        public List<String> getTables() { return tables; }

        public int getSynonymsCount() { return synonymsCount; }

        public int getDbLinksCount() { return dbLinksCount; }

        public int getTriggersCount() { return triggersCount; }

        public String summary() {
            return "SchemaIdentity{user='" + user + "', sessionUser='" + sessionUser
                    + "', currentSchema='" + currentSchema + "', currentUser='" + currentUser
                    + "', sid='" + sid + "', tables=" + tables + ", synonyms=" + synonymsCount
                    + ", dbLinks=" + dbLinksCount + ", triggers=" + triggersCount + "}";
        }
    }

    public static final class DbSnapshot {
        private final String taskCode;
        private final String topic;
        private final boolean newPhysicalConnection;
        private final boolean readOnlyTransaction;
        private final String user;
        private final String sessionUser;
        private final String currentSchema;
        private final String currentUser;
        private final String sid;
        private final String checkedAt;
        private final boolean offsetRowPresent;
        private final long nextOffset;
        private final List<CumulativeRow> cumulativeRows;
        private final List<DailyRow> dailyRows;
        private final List<HourlyRow> hourlyRows;
        private final List<DimCumulativeRow> dimCumulativeRows;
        private final List<DimDailyRow> dimDailyRows;

        private DbSnapshot(String taskCode,
                           String topic,
                           boolean newPhysicalConnection,
                           boolean readOnlyTransaction,
                           IdentityWithTime identity,
                           boolean offsetRowPresent,
                           long nextOffset,
                           List<CumulativeRow> cumulativeRows,
                           List<DailyRow> dailyRows,
                           List<HourlyRow> hourlyRows,
                           List<DimCumulativeRow> dimCumulativeRows,
                           List<DimDailyRow> dimDailyRows) {
            this.taskCode = taskCode;
            this.topic = topic;
            this.newPhysicalConnection = newPhysicalConnection;
            this.readOnlyTransaction = readOnlyTransaction;
            this.user = identity.user;
            this.sessionUser = identity.sessionUser;
            this.currentSchema = identity.currentSchema;
            this.currentUser = identity.currentUser;
            this.sid = identity.sid;
            this.checkedAt = identity.checkedAt;
            this.offsetRowPresent = offsetRowPresent;
            this.nextOffset = nextOffset;
            this.cumulativeRows = Collections.unmodifiableList(new ArrayList<>(cumulativeRows));
            this.dailyRows = Collections.unmodifiableList(new ArrayList<>(dailyRows));
            this.hourlyRows = Collections.unmodifiableList(new ArrayList<>(hourlyRows));
            this.dimCumulativeRows = Collections.unmodifiableList(new ArrayList<>(dimCumulativeRows));
            this.dimDailyRows = Collections.unmodifiableList(new ArrayList<>(dimDailyRows));
        }

        public String getTaskCode() { return taskCode; }

        public String getTopic() { return topic; }

        public boolean isNewPhysicalConnection() { return newPhysicalConnection; }

        public boolean isReadOnlyTransaction() { return readOnlyTransaction; }

        public String getUser() { return user; }

        public String getSessionUser() { return sessionUser; }

        public String getCurrentSchema() { return currentSchema; }

        public String getCurrentUser() { return currentUser; }

        public String getSid() { return sid; }

        public String getCheckedAt() { return checkedAt; }

        public boolean isOffsetRowPresent() { return offsetRowPresent; }

        public long getNextOffset() { return nextOffset; }

        public List<CumulativeRow> getCumulativeRows() { return cumulativeRows; }

        public List<DailyRow> getDailyRows() { return dailyRows; }

        public List<HourlyRow> getHourlyRows() { return hourlyRows; }

        public List<DimCumulativeRow> getDimCumulativeRows() { return dimCumulativeRows; }

        public List<DimDailyRow> getDimDailyRows() { return dimDailyRows; }

        public int totalStatRows() {
            return cumulativeRows.size() + dailyRows.size() + hourlyRows.size()
                    + dimCumulativeRows.size() + dimDailyRows.size();
        }

        public String summary() {
            return "DbSnapshot{taskCode='" + taskCode + "', topic='" + topic
                    + "', newPhysicalConnection=" + newPhysicalConnection
                    + ", readOnlyTransaction=" + readOnlyTransaction
                    + ", user='" + user + "', sessionUser='" + sessionUser
                    + "', currentSchema='" + currentSchema + "', sid='" + sid
                    + "', checkedAt='" + checkedAt + "', offsetRowPresent=" + offsetRowPresent
                    + ", nextOffset=" + nextOffset + ", cumulativeRows=" + cumulativeRows.size()
                    + ", dailyRows=" + dailyRows.size() + ", hourlyRows=" + hourlyRows.size()
                    + ", dimCumulativeRows=" + dimCumulativeRows.size()
                    + ", dimDailyRows=" + dimDailyRows.size()
                    + ", totalStatRows=" + totalStatRows() + "}";
        }
    }

    private static final class IdentityWithTime {
        private final String user;
        private final String sessionUser;
        private final String currentSchema;
        private final String currentUser;
        private final String sid;
        private final String checkedAt;

        private IdentityWithTime(String user, String sessionUser, String currentSchema,
                                 String currentUser, String sid, String checkedAt) {
            this.user = user;
            this.sessionUser = sessionUser;
            this.currentSchema = currentSchema;
            this.currentUser = currentUser;
            this.sid = sid;
            this.checkedAt = checkedAt;
        }
    }

    public DbSnapshot readSnapshot(String taskCode, String topic) {
        Connection connection = null;
        try {
            connection = openConnection();
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET TRANSACTION READ ONLY");
            }
            IdentityWithTime identity = readAndAssertIdentity(connection);
            long[] offset = readOffset(connection, taskCode, topic);
            List<CumulativeRow> cumulative = readCumulative(connection, taskCode);
            List<DailyRow> daily = readDaily(connection, taskCode);
            List<HourlyRow> hourly = readHourly(connection, taskCode);
            List<DimCumulativeRow> dimCumulative = readDimCumulative(connection, taskCode);
            List<DimDailyRow> dimDaily = readDimDaily(connection, taskCode);
            return new DbSnapshot(taskCode, topic, true, true, identity,
                    offset[0] == 1L, offset[1], cumulative, daily, hourly, dimCumulative, dimDaily);
        } catch (SQLException e) {
            throw new IllegalStateException("Read-only snapshot failed: "
                    + e.getClass().getSimpleName() + " (code=" + e.getErrorCode() + ")");
        } finally {
            if (connection != null) {
                try {
                    connection.rollback();
                } catch (Exception ignored) {
                    // best effort rollback of read-only transaction
                }
                try {
                    connection.close();
                } catch (Exception ignored) {
                    // closing connection ends the isolated read-only transaction
                }
            }
        }
    }

    public DbSnapshot readInTransaction(Connection connection, String taskCode, String topic) {
        if (connection == null) {
            throw new IllegalArgumentException("connection is null");
        }
        try {
            IdentityWithTime identity = readAndAssertIdentity(connection);
            long[] offset = readOffset(connection, taskCode, topic);
            List<CumulativeRow> cumulative = readCumulative(connection, taskCode);
            List<DailyRow> daily = readDaily(connection, taskCode);
            List<HourlyRow> hourly = readHourly(connection, taskCode);
            List<DimCumulativeRow> dimCumulative = readDimCumulative(connection, taskCode);
            List<DimDailyRow> dimDaily = readDimDaily(connection, taskCode);
            return new DbSnapshot(taskCode, topic, false, false, identity,
                    offset[0] == 1L, offset[1], cumulative, daily, hourly, dimCumulative, dimDaily);
        } catch (SQLException e) {
            throw new IllegalStateException("In-transaction snapshot failed: "
                    + e.getClass().getSimpleName() + " (code=" + e.getErrorCode() + ")");
        }
    }

    public SchemaIdentity verifySchemaIdentity() {
        Connection connection = null;
        try {
            connection = openConnection();
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET TRANSACTION READ ONLY");
            }
            IdentityWithTime identity = readAndAssertIdentity(connection);
            List<String> tables = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT TABLE_NAME FROM USER_TABLES ORDER BY TABLE_NAME");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
            if (tables.size() != EXPECTED_TABLES.size()
                    || !new LinkedHashSet<>(tables).equals(EXPECTED_TABLES)) {
                throw new AssertionError("Unexpected schema tables: " + tables);
            }
            int synonyms = countQuery(connection, "SELECT COUNT(*) FROM USER_SYNONYMS");
            int dbLinks = countQuery(connection, "SELECT COUNT(*) FROM USER_DB_LINKS");
            int triggers = countQuery(connection, "SELECT COUNT(*) FROM USER_TRIGGERS");
            if (synonyms != 0 || dbLinks != 0 || triggers != 0) {
                throw new AssertionError("Unexpected schema objects: synonyms=" + synonyms
                        + ", dbLinks=" + dbLinks + ", triggers=" + triggers);
            }
            return new SchemaIdentity(identity.user, identity.sessionUser,
                    identity.currentSchema, identity.currentUser, identity.sid,
                    tables, synonyms, dbLinks, triggers);
        } catch (SQLException e) {
            throw new IllegalStateException("Schema identity verification failed: "
                    + e.getClass().getSimpleName() + " (code=" + e.getErrorCode() + ")");
        } finally {
            if (connection != null) {
                try {
                    connection.rollback();
                } catch (Exception ignored) {
                    // best effort
                }
                try {
                    connection.close();
                } catch (Exception ignored) {
                    // best effort
                }
            }
        }
    }

    public void assertSnapshotMatches(String label, DbSnapshot snapshot,
                                      A03ExpectedLedger.ExpectedSnapshot expected) {
        if (snapshot == null || expected == null) {
            throw new AssertionError(label + ": snapshot or expected is null");
        }
        if (!snapshot.isNewPhysicalConnection() || !snapshot.isReadOnlyTransaction()) {
            throw new AssertionError(label + ": expected independent read-only snapshot, got "
                    + snapshot.summary());
        }
        assertRowsMatch(label, snapshot, expected);
    }

    public void assertRowsMatch(String label, DbSnapshot snapshot,
                                A03ExpectedLedger.ExpectedSnapshot expected) {
        assertIdentity(label, snapshot);
        if (!expected.getTaskCode().equals(snapshot.getTaskCode())) {
            throw new AssertionError(label + ": snapshot taskCode mismatch: expected="
                    + expected.getTaskCode() + ", actual=" + snapshot.getTaskCode());
        }
        if (!snapshot.isOffsetRowPresent()) {
            throw new AssertionError(label + ": offset row missing for taskCode "
                    + expected.getTaskCode() + "; " + snapshot.summary());
        }
        if (snapshot.getNextOffset() != expected.getNextOffset()) {
            throw new AssertionError(label + ": nextOffset mismatch: expected="
                    + expected.getNextOffset() + ", actual=" + snapshot.getNextOffset()
                    + "; " + snapshot.summary());
        }

        if (expected.isCumulativePresent()) {
            if (snapshot.getCumulativeRows().size() != 1) {
                throw new AssertionError(label + ": cumulative row count expected=1, actual="
                        + snapshot.getCumulativeRows().size() + "; " + snapshot.summary());
            }
            CumulativeRow row = snapshot.getCumulativeRows().get(0);
            if (!expected.getTaskCode().equals(row.getTaskCode())) {
                throw new AssertionError(label + ": cumulative taskCode mismatch: "
                        + row.getTaskCode());
            }
            checkCounts(label, "cumulative", row.getSuccessCount(), row.getErrorCount(),
                    row.getTotalCount(), expected.getCumulativeSuccess(),
                    expected.getCumulativeError());
            checkLastBatchAndTimes(label, "cumulative", row.getLastBatchId(),
                    row.getCreateTime(), row.getUpdateTime());
        } else if (!snapshot.getCumulativeRows().isEmpty()) {
            throw new AssertionError(label + ": unexpected cumulative rows: "
                    + snapshot.getCumulativeRows().size());
        }

        Map<LocalDate, DailyRow> dailyRows = new LinkedHashMap<>();
        for (DailyRow row : snapshot.getDailyRows()) {
            if (dailyRows.put(row.getStatDate(), row) != null) {
                throw new AssertionError(label + ": duplicate daily key " + row.getStatDate());
            }
        }
        Map<LocalDate, long[]> expectedDaily = expected.getDaily();
        if (!dailyRows.keySet().equals(expectedDaily.keySet())) {
            throw new AssertionError(label + ": daily keys mismatch: expected="
                    + expectedDaily.keySet() + ", actual=" + dailyRows.keySet());
        }
        for (Map.Entry<LocalDate, long[]> entry : expectedDaily.entrySet()) {
            DailyRow row = dailyRows.get(entry.getKey());
            if (!expected.getTaskCode().equals(row.getTaskCode())) {
                throw new AssertionError(label + ": daily taskCode mismatch for "
                        + entry.getKey() + ": " + row.getTaskCode());
            }
            checkCounts(label, "daily " + entry.getKey(), row.getSuccessCount(),
                    row.getErrorCount(), row.getTotalCount(),
                    entry.getValue()[0], entry.getValue()[1]);
            checkLastBatchAndTimes(label, "daily " + entry.getKey(), row.getLastBatchId(),
                    row.getCreateTime(), row.getUpdateTime());
        }

        Map<LocalDateTime, HourlyRow> hourlyRows = new LinkedHashMap<>();
        for (HourlyRow row : snapshot.getHourlyRows()) {
            if (hourlyRows.put(row.getStatHour(), row) != null) {
                throw new AssertionError(label + ": duplicate hourly key " + row.getStatHour());
            }
        }
        Map<LocalDateTime, Long> expectedHourly = expected.getHourlyTotals();
        if (!hourlyRows.keySet().equals(expectedHourly.keySet())) {
            throw new AssertionError(label + ": hourly keys mismatch: expected="
                    + expectedHourly.keySet() + ", actual=" + hourlyRows.keySet());
        }
        for (Map.Entry<LocalDateTime, Long> entry : expectedHourly.entrySet()) {
            HourlyRow row = hourlyRows.get(entry.getKey());
            if (!expected.getTaskCode().equals(row.getTaskCode())) {
                throw new AssertionError(label + ": hourly taskCode mismatch for "
                        + entry.getKey() + ": " + row.getTaskCode());
            }
            if (row.getTotalCount() != entry.getValue()) {
                throw new AssertionError(label + ": hourly total mismatch for " + entry.getKey()
                        + ": expected=" + entry.getValue() + ", actual=" + row.getTotalCount());
            }
            if (row.getUpdateTime() == null) {
                throw new AssertionError(label + ": hourly UPDATE_TIME is null for " + entry.getKey());
            }
        }

        Map<String, DimCumulativeRow> dimCumRows = new LinkedHashMap<>();
        for (DimCumulativeRow row : snapshot.getDimCumulativeRows()) {
            String key = row.getDimType() + "|" + row.getDimValue();
            if (dimCumRows.put(key, row) != null) {
                throw new AssertionError(label + ": duplicate dim cumulative key " + key);
            }
        }
        Map<String, long[]> expectedDimCum = expected.getDimCumulative();
        if (!dimCumRows.keySet().equals(expectedDimCum.keySet())) {
            throw new AssertionError(label + ": dim cumulative keys mismatch: expected="
                    + expectedDimCum.keySet() + ", actual=" + dimCumRows.keySet());
        }
        for (Map.Entry<String, long[]> entry : expectedDimCum.entrySet()) {
            DimCumulativeRow row = dimCumRows.get(entry.getKey());
            if (!expected.getTaskCode().equals(row.getTaskCode())) {
                throw new AssertionError(label + ": dim cumulative taskCode mismatch for "
                        + entry.getKey() + ": " + row.getTaskCode());
            }
            checkCounts(label, "dimCumulative " + entry.getKey(), row.getSuccessCount(),
                    row.getErrorCount(), row.getTotalCount(),
                    entry.getValue()[0], entry.getValue()[1]);
            checkLastBatchAndTimes(label, "dimCumulative " + entry.getKey(),
                    row.getLastBatchId(), row.getCreateTime(), row.getUpdateTime());
        }

        Map<String, DimDailyRow> dimDailyRows = new LinkedHashMap<>();
        for (DimDailyRow row : snapshot.getDimDailyRows()) {
            String key = row.getDimType() + "|" + row.getDimValue() + "|" + row.getStatDate();
            if (dimDailyRows.put(key, row) != null) {
                throw new AssertionError(label + ": duplicate dim daily key " + key);
            }
        }
        Map<String, long[]> expectedDimDaily = expected.getDimDaily();
        if (!dimDailyRows.keySet().equals(expectedDimDaily.keySet())) {
            throw new AssertionError(label + ": dim daily keys mismatch: expected="
                    + expectedDimDaily.keySet() + ", actual=" + dimDailyRows.keySet());
        }
        for (Map.Entry<String, long[]> entry : expectedDimDaily.entrySet()) {
            DimDailyRow row = dimDailyRows.get(entry.getKey());
            if (!expected.getTaskCode().equals(row.getTaskCode())) {
                throw new AssertionError(label + ": dim daily taskCode mismatch for "
                        + entry.getKey() + ": " + row.getTaskCode());
            }
            checkCounts(label, "dimDaily " + entry.getKey(), row.getSuccessCount(),
                    row.getErrorCount(), row.getTotalCount(),
                    entry.getValue()[0], entry.getValue()[1]);
            checkLastBatchAndTimes(label, "dimDaily " + entry.getKey(),
                    row.getLastBatchId(), row.getCreateTime(), row.getUpdateTime());
        }

        if (snapshot.totalStatRows() != expected.totalStatRows()) {
            throw new AssertionError(label + ": total stat rows mismatch: expected="
                    + expected.totalStatRows() + ", actual=" + snapshot.totalStatRows()
                    + "; " + snapshot.summary());
        }
    }

    public void assertBaseline(String label, DbSnapshot snapshot, long expectedNextOffset) {
        if (snapshot == null) {
            throw new AssertionError(label + ": snapshot is null");
        }
        if (!snapshot.isNewPhysicalConnection() || !snapshot.isReadOnlyTransaction()) {
            throw new AssertionError(label + ": expected independent read-only snapshot, got "
                    + snapshot.summary());
        }
        assertIdentity(label, snapshot);
        if (!snapshot.isOffsetRowPresent()) {
            throw new AssertionError(label + ": baseline offset row missing; "
                    + snapshot.summary());
        }
        if (snapshot.getNextOffset() != expectedNextOffset) {
            throw new AssertionError(label + ": baseline nextOffset expected="
                    + expectedNextOffset + ", actual=" + snapshot.getNextOffset());
        }
        if (snapshot.totalStatRows() != 0) {
            throw new AssertionError(label + ": baseline must have 0 stat rows, actual="
                    + snapshot.totalStatRows() + "; " + snapshot.summary());
        }
    }

    private void assertIdentity(String label, DbSnapshot snapshot) {
        if (!EXPECTED_USER.equals(snapshot.getUser())
                || !EXPECTED_USER.equals(snapshot.getSessionUser())
                || !EXPECTED_USER.equals(snapshot.getCurrentSchema())
                || !EXPECTED_USER.equals(snapshot.getCurrentUser())) {
            throw new AssertionError(label + ": unexpected database identity: "
                    + snapshot.summary());
        }
        if (snapshot.getSid() == null || snapshot.getSid().trim().isEmpty()) {
            throw new AssertionError(label + ": empty SID in snapshot");
        }
    }

    private void checkCounts(String label, String what, long actualSuccess, long actualError,
                             long actualTotal, long expectedSuccess, long expectedError) {
        long expectedTotal = expectedSuccess + expectedError;
        if (actualSuccess != expectedSuccess
                || actualError != expectedError
                || actualTotal != expectedTotal) {
            throw new AssertionError(label + ": " + what + " counts mismatch: expected=("
                    + expectedSuccess + "," + expectedError + "," + expectedTotal
                    + "), actual=(" + actualSuccess + "," + actualError + "," + actualTotal + ")");
        }
    }

    private void checkLastBatchAndTimes(String label, String what, String lastBatchId,
                                        Timestamp createTime, Timestamp updateTime) {
        if (lastBatchId != null) {
            throw new AssertionError(label + ": " + what + " LAST_BATCH_ID must stay null, actual="
                    + lastBatchId);
        }
        if (createTime == null) {
            throw new AssertionError(label + ": " + what + " CREATE_TIME is null");
        }
        if (updateTime == null) {
            throw new AssertionError(label + ": " + what + " UPDATE_TIME is null");
        }
    }

    private Connection openConnection() throws SQLException {
        try {
            Class.forName("oracle.jdbc.OracleDriver");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Oracle JDBC driver is not available");
        }
        return DriverManager.getConnection(dbConfig.getUrl(), dbConfig.getUsername(),
                dbConfig.getPassword());
    }

    private IdentityWithTime readAndAssertIdentity(Connection connection) throws SQLException {
        String sql = "SELECT USER, SYS_CONTEXT('USERENV','SESSION_USER'), "
                + "SYS_CONTEXT('USERENV','CURRENT_SCHEMA'), SYS_CONTEXT('USERENV','CURRENT_USER'), "
                + "SYS_CONTEXT('USERENV','SID'), TO_CHAR(SYSDATE,'YYYY-MM-DD HH24:MI:SS') FROM DUAL";
        IdentityWithTime identity;
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                throw new AssertionError("Identity query returned no rows");
            }
            identity = new IdentityWithTime(rs.getString(1), rs.getString(2),
                    rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6));
            if (rs.next()) {
                throw new AssertionError("Identity query returned more than one row");
            }
        }
        if (!EXPECTED_USER.equals(identity.user)
                || !EXPECTED_USER.equals(identity.sessionUser)
                || !EXPECTED_USER.equals(identity.currentSchema)
                || !EXPECTED_USER.equals(identity.currentUser)) {
            throw new AssertionError("Database identity assertion failed: user=" + identity.user
                    + ", sessionUser=" + identity.sessionUser
                    + ", currentSchema=" + identity.currentSchema
                    + ", currentUser=" + identity.currentUser);
        }
        if (identity.sid == null || identity.sid.trim().isEmpty()) {
            throw new AssertionError("Identity query returned empty SID");
        }
        return identity;
    }

    private long[] readOffset(Connection connection, String taskCode, String topic)
            throws SQLException {
        String sql = "SELECT NEXT_OFFSET FROM CDC_STATS_KAFKA_OFFSET "
                + "WHERE TASK_CODE = ? AND TOPIC_NAME = ? AND PARTITION_ID = 0";
        long[] result = new long[]{0L, 0L};
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, taskCode);
            ps.setString(2, topic);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (result[0] != 0L) {
                        throw new AssertionError("Duplicate offset rows for " + taskCode);
                    }
                    result[0] = 1L;
                    result[1] = rs.getLong(1);
                }
            }
        }
        return result;
    }

    private List<CumulativeRow> readCumulative(Connection connection, String taskCode)
            throws SQLException {
        String sql = "SELECT TASK_CODE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, "
                + "CREATE_TIME, UPDATE_TIME FROM CDC_STATS_CUMULATIVE_OVERVIEW "
                + "WHERE TASK_CODE = ?";
        List<CumulativeRow> rows = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, taskCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new CumulativeRow(rs.getString(1), rs.getLong(2), rs.getLong(3),
                            rs.getLong(4), rs.getString(5), rs.getTimestamp(6),
                            rs.getTimestamp(7)));
                }
            }
        }
        return rows;
    }

    private List<DailyRow> readDaily(Connection connection, String taskCode) throws SQLException {
        String sql = "SELECT TASK_CODE, STAT_DATE, SUCCESS_COUNT, ERROR_COUNT, TOTAL_COUNT, "
                + "LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME FROM CDC_STATS_DAILY_OVERVIEW "
                + "WHERE TASK_CODE = ? ORDER BY STAT_DATE";
        List<DailyRow> rows = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, taskCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDate statDate = requireLocalDate(rs.getTimestamp(2), "STAT_DATE");
                    rows.add(new DailyRow(rs.getString(1), statDate, rs.getLong(3),
                            rs.getLong(4), rs.getLong(5), rs.getString(6),
                            rs.getTimestamp(7), rs.getTimestamp(8)));
                }
            }
        }
        return rows;
    }

    private List<HourlyRow> readHourly(Connection connection, String taskCode) throws SQLException {
        String sql = "SELECT TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME "
                + "FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE = ? ORDER BY STAT_HOUR";
        List<HourlyRow> rows = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, taskCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDateTime statHour = requireLocalDateTime(rs.getTimestamp(2), "STAT_HOUR");
                    rows.add(new HourlyRow(rs.getString(1), statHour, rs.getLong(3),
                            rs.getTimestamp(4)));
                }
            }
        }
        return rows;
    }

    private List<DimCumulativeRow> readDimCumulative(Connection connection, String taskCode)
            throws SQLException {
        String sql = "SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, SUCCESS_COUNT, ERROR_COUNT, "
                + "TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME "
                + "FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE = ? "
                + "ORDER BY DIM_TYPE, DIM_VALUE";
        List<DimCumulativeRow> rows = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, taskCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new DimCumulativeRow(rs.getString(1), rs.getString(2),
                            rs.getString(3), rs.getLong(4), rs.getLong(5), rs.getLong(6),
                            rs.getString(7), rs.getTimestamp(8), rs.getTimestamp(9)));
                }
            }
        }
        return rows;
    }

    private List<DimDailyRow> readDimDaily(Connection connection, String taskCode)
            throws SQLException {
        String sql = "SELECT TASK_CODE, DIM_TYPE, DIM_VALUE, STAT_DATE, SUCCESS_COUNT, "
                + "ERROR_COUNT, TOTAL_COUNT, LAST_BATCH_ID, CREATE_TIME, UPDATE_TIME "
                + "FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE = ? "
                + "ORDER BY DIM_TYPE, DIM_VALUE, STAT_DATE";
        List<DimDailyRow> rows = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, taskCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDate statDate = requireLocalDate(rs.getTimestamp(4), "STAT_DATE");
                    rows.add(new DimDailyRow(rs.getString(1), rs.getString(2), rs.getString(3),
                            statDate, rs.getLong(5), rs.getLong(6), rs.getLong(7),
                            rs.getString(8), rs.getTimestamp(9), rs.getTimestamp(10)));
                }
            }
        }
        return rows;
    }

    private int countQuery(Connection connection, String sql) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                throw new AssertionError("Count query returned no rows");
            }
            return rs.getInt(1);
        }
    }

    private LocalDate requireLocalDate(Timestamp timestamp, String column) {
        if (timestamp == null) {
            throw new AssertionError("Column " + column + " is null");
        }
        return timestamp.toLocalDateTime().toLocalDate();
    }

    private LocalDateTime requireLocalDateTime(Timestamp timestamp, String column) {
        if (timestamp == null) {
            throw new AssertionError("Column " + column + " is null");
        }
        return timestamp.toLocalDateTime();
    }
}
