package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.datasource.connection.ConnectionFactory;
import com.bsoft.cdcconfig.monitor.zookeeper.config.SourceModificationProperties;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SourceModificationTaskTest {

    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 12, 29, 10, 2, 3);
    private static final String FIXED_TIME = "2026-12-29 10:02:03";

    private ConnectionFactory connectionFactory;
    private SourceModificationProperties properties;
    private SourceModificationTask task;

    @BeforeEach
    void setUp() {
        connectionFactory = mock(ConnectionFactory.class);
        properties = new SourceModificationProperties();
        task = new SourceModificationTask(connectionFactory, properties, () -> FIXED_NOW);
    }

    private static SourceTaskInput input(String sourceId, String tableCsv) {
        return new SourceTaskInput(sourceId, "ORACLE", "10.0.0.1", "1521", "orcl", "user1", "pwd1",
                Collections.singletonList(new SourceTaskInput.SubscriptionInput("SUB1", tableCsv)));
    }

    private static SourceTaskInput inputWithParams(String tableCsv, String type, String host, String port,
                                                   String serviceName, String userName, String password) {
        return new SourceTaskInput("S1", type, host, port, serviceName, userName, password,
                Collections.singletonList(new SourceTaskInput.SubscriptionInput("SUB1", tableCsv)));
    }

    private static String tableCsv(int count) {
        StringBuilder builder = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append("S1.SCH.T").append(i);
        }
        return builder.toString();
    }

    private void stubOpen(Connection connection) throws Exception {
        when(connectionFactory.open(anyString(), anyString(), any(Properties.class), anyString(), anyString()))
                .thenReturn(connection);
    }

    private void stubOpenFailure(Exception error) throws Exception {
        when(connectionFactory.open(anyString(), anyString(), any(Properties.class), anyString(), anyString()))
                .thenThrow(error);
    }

    @Test
    void shouldReturnNoSubscriptionWithoutTouchingConnection() {
        SourceTaskInput input = new SourceTaskInput("S1", "ORACLE", "10.0.0.1", "1521", "orcl", "user1", "pwd1",
                Collections.<SourceTaskInput.SubscriptionInput>emptyList());

        SourceModificationResult result = task.execute(input);

        assertEquals(SourceModificationResult.STATUS_NO_SUBSCRIPTION, result.getStatus());
        assertNull(result.getLatestModifiedTime());
        assertNull(result.getQueryEndedAt());
        assertNull(result.getFailedAt());
        assertNull(result.getReason());
        assertNull(result.getFailureStage());
        assertNull(result.getExceptionType());
        assertNull(result.getExceptionMessage());
        assertNull(result.getStackTrace());
        assertTrue(result.getErrors().isEmpty());
        verifyNoInteractions(connectionFactory);

        SourceTaskInput nullSubs = new SourceTaskInput("S1", null, null, null, null, null, null, null);
        assertEquals(SourceModificationResult.STATUS_NO_SUBSCRIPTION, task.execute(nullSubs).getStatus());
        verifyNoInteractions(connectionFactory);
    }

    @Test
    void shouldReturnParseFailedBeforeParameterValidationWithZeroConnection() {
        SourceTaskInput input = inputWithParams("S1..BAD", "MYSQL", "", "abc", null, "", "  ");

        SourceModificationResult result = task.execute(input);

        assertEquals(SourceModificationResult.STATUS_PARSE_FAILED, result.getStatus());
        assertNull(result.getLatestModifiedTime());
        assertNull(result.getQueryEndedAt());
        assertEquals(FIXED_TIME, result.getFailedAt());
        assertNull(result.getReason());
        assertNull(result.getFailureStage());
        assertNull(result.getExceptionType());
        assertNull(result.getExceptionMessage());
        assertNull(result.getStackTrace());
        assertEquals(1, result.getErrors().size());
        SourceModificationErrorVO error = result.getErrors().get(0);
        assertEquals("S1", error.getSourceId());
        assertEquals("SUB1", error.getSubscriptionId());
        assertEquals("DATA_SOURCE_TABLE", error.getField());
        assertEquals(Integer.valueOf(1), error.getPosition());
        assertEquals("E29", error.getCode());
        assertEquals("S1..BAD", error.getExcerpt());
        assertEquals("缺少 Schema", error.getReason());
        verifyNoInteractions(connectionFactory);
    }

    @Test
    void shouldReturnAllParameterErrorsJoinedByLfInFieldOrderWithZeroConnection() {
        SourceTaskInput input = inputWithParams("S1.HIS.T", "MYSQL", "   ", "abc", null, "", "  ");

        SourceModificationResult result = task.execute(input);

        assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
        assertEquals("连接地址缺失\n端口缺失或无效\n服务名缺失\n用户名缺失\n密码缺失\n源库类型不支持此查询",
                result.getReason());
        assertNull(result.getLatestModifiedTime());
        assertNull(result.getQueryEndedAt());
        assertEquals(FIXED_TIME, result.getFailedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_CONFIG, result.getFailureStage());
        assertNull(result.getExceptionType());
        assertNull(result.getExceptionMessage());
        assertNull(result.getStackTrace());
        assertTrue(result.getErrors().isEmpty());
        verifyNoInteractions(connectionFactory);
    }

    @Test
    void shouldRejectUnsupportedOrMissingTypeAndAcceptCaseInsensitiveTrimmedOracle() throws Exception {
        SourceModificationResult mysql = task.execute(inputWithParams(
                "S1.HIS.T", "MYSQL", "10.0.0.1", "1521", "orcl", "user1", "pwd1"));
        assertEquals(SourceModificationResult.STATUS_FAILED, mysql.getStatus());
        assertEquals("源库类型不支持此查询", mysql.getReason());
        assertEquals(FIXED_TIME, mysql.getFailedAt());
        verifyNoInteractions(connectionFactory);

        SourceModificationResult missingType = task.execute(inputWithParams(
                "S1.HIS.T", null, "10.0.0.1", "1521", "orcl", "user1", "pwd1"));
        assertEquals("源库类型不支持此查询", missingType.getReason());

        Fixture fixture = new Fixture();
        fixture.stubOpenWithSingleResult("2026-12-28 10:00:00");
        SourceTaskInput oracleLower = new SourceTaskInput("S1", " oracle ", " 10.0.0.1 ", " 1521 ",
                " orcl ", "user1", "pwd1",
                Collections.singletonList(new SourceTaskInput.SubscriptionInput("SUB1", "S1.HIS.T")));
        SourceModificationResult ok = task.execute(oracleLower);
        assertEquals(SourceModificationResult.STATUS_SUCCESS, ok.getStatus());
        assertEquals("2026-12-28 10:00:00", ok.getLatestModifiedTime());
        verify(connectionFactory).open(eq("jdbc:oracle:thin:@//10.0.0.1:1521/orcl"),
                eq("oracle.jdbc.OracleDriver"), any(Properties.class), eq("user1"), eq("pwd1"));
    }

    @Test
    void shouldAcceptPortBoundariesAndRejectInvalidPorts() throws Exception {
        String[] validPorts = {"1", "1521", "65535", "01521"};
        for (String port : validPorts) {
            ConnectionFactory factory = mock(ConnectionFactory.class);
            when(factory.open(anyString(), anyString(), any(Properties.class), anyString(), anyString()))
                    .thenThrow(new RuntimeException("stop after port check"));
            SourceModificationTask localTask = new SourceModificationTask(factory, properties, () -> FIXED_NOW);
            SourceModificationResult result = localTask.execute(inputWithParams(
                    "S1.HIS.T", "ORACLE", "10.0.0.1", port, "orcl", "user1", "pwd1"));
            assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
            assertEquals(FIXED_TIME, result.getQueryEndedAt());
            assertNull(result.getFailedAt());
            assertEquals(SourceModificationResult.FAILURE_STAGE_CONNECT, result.getFailureStage());
            assertNotNull(result.getExceptionType());
            assertFalse(result.getReason().contains("端口缺失或无效"), "port " + port);
        }

        String[] invalidPorts = {null, "", "   ", "0", "65536", "100000", "abc", "-1", "+1", "1 521", "12.3"};
        ConnectionFactory factory = mock(ConnectionFactory.class);
        SourceModificationTask localTask = new SourceModificationTask(factory, properties, () -> FIXED_NOW);
        for (String port : invalidPorts) {
            SourceModificationResult result = localTask.execute(inputWithParams(
                    "S1.HIS.T", "ORACLE", "10.0.0.1", port, "orcl", "user1", "pwd1"));
            assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus(), "port " + port);
            assertTrue(result.getReason().contains("端口缺失或无效"), "port " + port);
            assertNull(result.getQueryEndedAt(), "port " + port);
            assertEquals(FIXED_TIME, result.getFailedAt(), "port " + port);
            assertEquals(SourceModificationResult.FAILURE_STAGE_CONFIG, result.getFailureStage(), "port " + port);
            assertNull(result.getExceptionType(), "port " + port);
            assertNull(result.getStackTrace(), "port " + port);
        }
        verifyNoInteractions(factory);
    }

    @Test
    void shouldValidateMissingHostServiceUserPasswordReasons() {
        SourceModificationResult missingAll = task.execute(inputWithParams(
                "S1.HIS.T", "ORACLE", null, "1521", "", null, " "));
        assertEquals("连接地址缺失\n服务名缺失\n用户名缺失\n密码缺失", missingAll.getReason());
        assertEquals(FIXED_TIME, missingAll.getFailedAt());
        verifyNoInteractions(connectionFactory);
    }

    @Test
    void shouldExecuteExactSqlWithBoundPairsTimeoutsAndRestoreTransaction() throws Exception {
        Fixture fixture = new Fixture();
        fixture.stubOpenWithSingleResult("2026-12-28 08:09:10");

        SourceModificationResult result = task.execute(input("S1", "S1.HIS.PATIENT"));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus());
        assertEquals("2026-12-28 08:09:10", result.getLatestModifiedTime());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertNull(result.getFailedAt());
        assertNull(result.getReason());
        assertTrue(result.getErrors().isEmpty());

        ArgumentCaptor<Properties> propsCaptor = ArgumentCaptor.forClass(Properties.class);
        verify(connectionFactory, times(1)).open(
                eq("jdbc:oracle:thin:@//10.0.0.1:1521/orcl"),
                eq("oracle.jdbc.OracleDriver"),
                propsCaptor.capture(),
                eq("user1"),
                eq("pwd1"));
        Properties openedProps = propsCaptor.getValue();
        assertEquals("5000", openedProps.getProperty("oracle.net.CONNECT_TIMEOUT"));
        assertEquals("10000", openedProps.getProperty("oracle.jdbc.ReadTimeout"));
        assertEquals(2, openedProps.size());

        String expectedSql = "SELECT TO_CHAR(MAX(m.TIMESTAMP), 'YYYY-MM-DD HH24:MI:SS') AS latest_modified_time\n"
                + "FROM ALL_TAB_MODIFICATIONS m\n"
                + "WHERE (m.TABLE_OWNER = ? AND m.TABLE_NAME = ?)";
        assertEquals(expectedSql, SourceModificationTask.buildSql(1));

        InOrder order = inOrder(fixture.connection, fixture.readOnlyStatement, fixture.preparedStatement,
                fixture.resultSet);
        order.verify(fixture.connection).getAutoCommit();
        order.verify(fixture.connection).setAutoCommit(false);
        order.verify(fixture.connection).createStatement();
        order.verify(fixture.readOnlyStatement).execute("SET TRANSACTION READ ONLY");
        order.verify(fixture.readOnlyStatement).close();
        order.verify(fixture.connection).prepareStatement(expectedSql);
        order.verify(fixture.preparedStatement).setQueryTimeout(5);
        order.verify(fixture.preparedStatement).setString(1, "HIS");
        order.verify(fixture.preparedStatement).setString(2, "PATIENT");
        order.verify(fixture.preparedStatement).executeQuery();
        order.verify(fixture.resultSet).close();
        order.verify(fixture.preparedStatement).close();
        order.verify(fixture.connection).rollback();
        order.verify(fixture.connection).setAutoCommit(true);
        order.verify(fixture.connection).close();

        verify(fixture.connection, times(1)).rollback();
        verify(fixture.connection, times(1)).close();
        verify(fixture.preparedStatement, times(1)).executeQuery();
        verify(fixture.connection, never()).commit();
    }

    @Test
    void shouldBuildSqlForTwoPairsWithPlaceholdersOnly() {
        String sql = SourceModificationTask.buildSql(2);
        assertEquals("SELECT TO_CHAR(MAX(m.TIMESTAMP), 'YYYY-MM-DD HH24:MI:SS') AS latest_modified_time\n"
                + "FROM ALL_TAB_MODIFICATIONS m\n"
                + "WHERE (m.TABLE_OWNER = ? AND m.TABLE_NAME = ?)\n"
                + "   OR (m.TABLE_OWNER = ? AND m.TABLE_NAME = ?)", sql);
        assertFalse(sql.contains("S1"));
        assertFalse(sql.contains("HIS"));
        assertFalse(sql.contains("IN ("));
    }

    @Test
    void shouldUseConfiguredTimeoutsAndBatchSize() throws Exception {
        properties.setConnectTimeoutMs(1234);
        properties.setReadTimeoutMs(5678);
        properties.setQueryTimeoutSeconds(7);
        properties.setTableBatchSize(2);

        Connection connection = mock(Connection.class);
        Statement readOnly = mock(Statement.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(readOnly);
        PreparedStatement ps1 = mock(PreparedStatement.class);
        PreparedStatement ps2 = mock(PreparedStatement.class);
        ResultSet rs1 = mock(ResultSet.class);
        ResultSet rs2 = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(ps1, ps2);
        when(ps1.executeQuery()).thenReturn(rs1);
        when(ps2.executeQuery()).thenReturn(rs2);
        when(rs1.next()).thenReturn(true, false);
        when(rs2.next()).thenReturn(true, false);
        when(rs1.getString(1)).thenReturn("2026-12-20 00:00:00");
        when(rs2.getString(1)).thenReturn("2026-12-28 12:00:00");
        stubOpen(connection);

        SourceModificationResult result = task.execute(input("S1", "S1.SCH.T1,S1.SCH.T2,S1.SCH.T3"));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus());
        assertEquals("2026-12-28 12:00:00", result.getLatestModifiedTime());
        ArgumentCaptor<Properties> propsCaptor = ArgumentCaptor.forClass(Properties.class);
        verify(connectionFactory).open(anyString(), anyString(), propsCaptor.capture(), anyString(), anyString());
        assertEquals("1234", propsCaptor.getValue().getProperty("oracle.net.CONNECT_TIMEOUT"));
        assertEquals("5678", propsCaptor.getValue().getProperty("oracle.jdbc.ReadTimeout"));
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(connection, times(2)).prepareStatement(sqlCaptor.capture());
        assertEquals(SourceModificationTask.buildSql(2), sqlCaptor.getAllValues().get(0));
        assertEquals(SourceModificationTask.buildSql(1), sqlCaptor.getAllValues().get(1));
        verify(ps1).setQueryTimeout(7);
        verify(ps2).setQueryTimeout(7);
        verify(ps1).setString(1, "SCH");
        verify(ps1).setString(2, "T1");
        verify(ps1).setString(3, "SCH");
        verify(ps1).setString(4, "T2");
        verify(ps2).setString(1, "SCH");
        verify(ps2).setString(2, "T3");
        verify(connection).rollback();
        verify(connection).setAutoCommit(true);
        verify(connection).close();
    }

    @Test
    void shouldBatch500501And1200PairsIntoOneTwoAndThreeBatches() throws Exception {
        assertBatchCountAndBinds(500, 1);
        assertBatchCountAndBinds(501, 2);
        assertBatchCountAndBinds(1200, 3);
    }

    private void assertBatchCountAndBinds(int pairCount, int expectedBatches) throws Exception {
        ConnectionFactory factory = mock(ConnectionFactory.class);
        SourceModificationTask localTask = new SourceModificationTask(factory, properties, () -> FIXED_NOW);
        Connection connection = mock(Connection.class);
        Statement readOnly = mock(Statement.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(readOnly);
        when(factory.open(anyString(), anyString(), any(Properties.class), anyString(), anyString()))
                .thenReturn(connection);

        List<PreparedStatement> statements = new ArrayList<>();
        for (int i = 0; i < expectedBatches; i++) {
            PreparedStatement ps = mock(PreparedStatement.class);
            ResultSet rs = mock(ResultSet.class);
            when(ps.executeQuery()).thenReturn(rs);
            when(rs.next()).thenReturn(true, false);
            String time = i == expectedBatches - 1 ? "2026-12-28 12:00:00" : "2026-12-2" + i + " 00:00:00";
            when(rs.getString(1)).thenReturn(time);
            statements.add(ps);
        }
        PreparedStatement[] stubArray = statements.toArray(new PreparedStatement[0]);
        when(connection.prepareStatement(anyString())).thenReturn(stubArray[0],
                java.util.Arrays.copyOfRange(stubArray, 1, stubArray.length));

        SourceModificationResult result = localTask.execute(input("S1", tableCsv(pairCount)));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus());
        assertEquals("2026-12-28 12:00:00", result.getLatestModifiedTime());
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(connection, times(expectedBatches)).prepareStatement(sqlCaptor.capture());
        List<String> sqls = sqlCaptor.getAllValues();
        for (int i = 0; i < expectedBatches; i++) {
            int batchSize = Math.min(500, pairCount - i * 500);
            assertEquals(SourceModificationTask.buildSql(batchSize), sqls.get(i), "batch " + i);
        }

        int totalBinds = 0;
        for (PreparedStatement ps : statements) {
            int pairsInBatch = Math.min(500, pairCount - totalBinds / 2);
            verify(ps).setQueryTimeout(5);
            verify(ps, times(pairsInBatch * 2)).setString(org.mockito.ArgumentMatchers.anyInt(), anyString());
            totalBinds += pairsInBatch * 2;
        }
        verify(statements.get(0)).setString(1, "SCH");
        verify(statements.get(0)).setString(2, "T1");
        verify(statements.get(0)).setString(2 * Math.min(500, pairCount) - 1, "SCH");
        verify(statements.get(0)).setString(2 * Math.min(500, pairCount), "T" + Math.min(500, pairCount));
        if (pairCount > 500) {
            verify(statements.get(1)).setString(1, "SCH");
            verify(statements.get(1)).setString(2, "T501");
            int secondBatchPairs = Math.min(500, pairCount - 500);
            verify(statements.get(1)).setString(2 * secondBatchPairs, "T" + (500 + secondBatchPairs));
        }
        if (pairCount > 1000) {
            verify(statements.get(2)).setString(1, "SCH");
            verify(statements.get(2)).setString(2, "T1001");
            verify(statements.get(2)).setString(399, "SCH");
            verify(statements.get(2)).setString(400, "T1200");
        }
        verify(connection, times(1)).rollback();
        verify(connection, times(1)).setAutoCommit(true);
        verify(connection, times(1)).close();
        assertEquals(1, inOrderReadOnlyCalls(readOnly));
    }

    private int inOrderReadOnlyCalls(Statement readOnly) throws Exception {
        verify(readOnly).execute("SET TRANSACTION READ ONLY");
        return 1;
    }

    @Test
    void shouldTakeMaximumTimestampAcrossBatches() throws Exception {
        properties.setTableBatchSize(2);
        Connection connection = mock(Connection.class);
        Statement readOnly = mock(Statement.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(readOnly);
        PreparedStatement ps1 = mock(PreparedStatement.class);
        PreparedStatement ps2 = mock(PreparedStatement.class);
        ResultSet rs1 = mock(ResultSet.class);
        ResultSet rs2 = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(ps1, ps2);
        when(ps1.executeQuery()).thenReturn(rs1);
        when(ps2.executeQuery()).thenReturn(rs2);
        when(rs1.next()).thenReturn(true, false);
        when(rs2.next()).thenReturn(true, false);
        when(rs1.getString(1)).thenReturn("2026-12-28 12:00:00");
        when(rs2.getString(1)).thenReturn("2026-12-20 00:00:00");
        stubOpen(connection);

        SourceModificationResult result = task.execute(input("S1", "S1.SCH.T1,S1.SCH.T2,S1.SCH.T3"));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus());
        assertEquals("2026-12-28 12:00:00", result.getLatestModifiedTime());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
    }

    @Test
    void shouldReturnSuccessWithNullLatestWhenAllTimestampsNull() throws Exception {
        Fixture fixture = new Fixture();
        fixture.stubOpenWithSingleResult(null);

        SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus());
        assertNull(result.getLatestModifiedTime());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertNull(result.getFailedAt());
        assertNull(result.getReason());
    }

    @Test
    void shouldAllowNullBatchAndTakeMaximumAcrossBatches() throws Exception {
        properties.setTableBatchSize(2);
        Connection connection = mock(Connection.class);
        Statement readOnly = mock(Statement.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(readOnly);
        PreparedStatement ps1 = mock(PreparedStatement.class);
        PreparedStatement ps2 = mock(PreparedStatement.class);
        ResultSet rs1 = mock(ResultSet.class);
        ResultSet rs2 = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(ps1, ps2);
        when(ps1.executeQuery()).thenReturn(rs1);
        when(ps2.executeQuery()).thenReturn(rs2);
        when(rs1.next()).thenReturn(true, false);
        when(rs2.next()).thenReturn(true, false);
        when(rs1.getString(1)).thenReturn(null);
        when(rs2.getString(1)).thenReturn("2026-12-28 12:00:00");
        stubOpen(connection);

        SourceModificationResult result = task.execute(input("S1", "S1.SCH.T1,S1.SCH.T2,S1.SCH.T3"));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus());
        assertEquals("2026-12-28 12:00:00", result.getLatestModifiedTime());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertNull(result.getReason());
    }

    @Test
    void shouldFailAndDiscardResultWhenSourceTimestampIsNotStrictlyParseable() throws Exception {
        String[] invalidValues = {
                "invalid-time",
                "2025-02-29 00:00:00",
                "2026-02-30 00:00:00",
                "2026-12-29 24:00:00",
                "2026-12-29T10:00:00"
        };
        for (String invalidValue : invalidValues) {
            Fixture fixture = new Fixture();
            fixture.stubOpenWithSingleResult(invalidValue);

            SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

            assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus(), invalidValue);
            assertNull(result.getLatestModifiedTime(), invalidValue);
            assertEquals(FIXED_TIME, result.getQueryEndedAt(), invalidValue);
            assertNull(result.getFailedAt(), invalidValue);
            assertEquals(SourceModificationResult.FAILURE_STAGE_QUERY, result.getFailureStage(), invalidValue);
            assertEquals("源库返回时间格式无效", result.getReason(), invalidValue);
            assertEquals("java.time.format.DateTimeParseException", result.getExceptionType(), invalidValue);
            assertNotNull(result.getExceptionMessage(), invalidValue);
            assertTrue(result.getStackTrace().contains("Caused by")
                    || result.getStackTrace().contains("DateTimeParseException"), invalidValue);
            assertFalse(result.getReason().contains(invalidValue), invalidValue);
            assertTrue(result.getErrors().isEmpty(), invalidValue);
            verify(fixture.preparedStatement).close();
            verify(fixture.readOnlyStatement).close();
            verify(fixture.connection, times(1)).rollback();
            verify(fixture.connection, times(1)).setAutoCommit(true);
            verify(fixture.connection, times(1)).close();
        }
    }

    @Test
    void shouldAcceptValidLeapDayAndNormalStrictTimes() throws Exception {
        String[] validValues = {"2024-02-29 23:59:59", "2026-12-29 00:00:00"};
        for (String validValue : validValues) {
            Fixture fixture = new Fixture();
            fixture.stubOpenWithSingleResult(validValue);

            SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

            assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus(), validValue);
            assertEquals(validValue, result.getLatestModifiedTime(), validValue);
            assertEquals(FIXED_TIME, result.getQueryEndedAt(), validValue);
            assertNull(result.getReason(), validValue);
        }
    }

    @Test
    void shouldStopRemainingBatchesDiscardPartialAndCleanupOnMidBatchInvalidTime() throws Exception {
        properties.setTableBatchSize(2);
        Connection connection = mock(Connection.class);
        Statement readOnly = mock(Statement.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(readOnly);
        PreparedStatement ps1 = mock(PreparedStatement.class);
        PreparedStatement ps2 = mock(PreparedStatement.class);
        PreparedStatement ps3 = mock(PreparedStatement.class);
        ResultSet rs1 = mock(ResultSet.class);
        ResultSet rs2 = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(ps1, ps2, ps3);
        when(ps1.executeQuery()).thenReturn(rs1);
        when(ps2.executeQuery()).thenReturn(rs2);
        when(rs1.next()).thenReturn(true, false);
        when(rs2.next()).thenReturn(true, false);
        when(rs1.getString(1)).thenReturn("2026-12-28 12:00:00");
        when(rs2.getString(1)).thenReturn("SECRET-INVALID-2025-02-29 00:00:00");
        stubOpen(connection);

        SourceModificationResult result = task.execute(input("S1", tableCsv(6)));

        assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
        assertNull(result.getLatestModifiedTime());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertNull(result.getFailedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_QUERY, result.getFailureStage());
        assertEquals("源库返回时间格式无效", result.getReason());
        assertFalse(result.getReason().contains("SECRET"));
        assertFalse(result.getReason().contains("2025-02-29"));
        assertEquals("java.time.format.DateTimeParseException", result.getExceptionType());
        assertTrue(result.getExceptionMessage().contains("SECRET-INVALID-2025-02-29 00:00:00"));
        assertTrue(result.getStackTrace().contains("DateTimeParseException"));
        verify(connection, times(2)).prepareStatement(anyString());
        verifyNoInteractions(ps3);
        verify(rs1).close();
        verify(rs2).close();
        verify(ps1).close();
        verify(ps2).close();
        verify(readOnly).close();
        verify(connection, times(1)).rollback();
        verify(connection, times(1)).setAutoCommit(true);
        verify(connection, times(1)).close();
    }

    @Test
    void shouldReturnRawParseFailedWithZeroConnectionAndKeepOtherSourceUnaffected() throws Exception {
        SourceModificationResult bad = task.execute(input("S1",
                "OtherPrefix.SecretSchema.SecretTable,SecretNoDot"));

        assertEquals(SourceModificationResult.STATUS_PARSE_FAILED, bad.getStatus());
        assertNull(bad.getLatestModifiedTime());
        assertNull(bad.getQueryEndedAt());
        assertEquals(FIXED_TIME, bad.getFailedAt());
        assertNull(bad.getReason());
        assertNull(bad.getFailureStage());
        assertNull(bad.getExceptionType());
        assertNull(bad.getExceptionMessage());
        assertNull(bad.getStackTrace());
        assertEquals(2, bad.getErrors().size());
        assertEquals("OtherPrefix.SecretSchema.SecretTable", bad.getErrors().get(0).getExcerpt());
        assertEquals("SecretNoDot", bad.getErrors().get(1).getExcerpt());
        for (SourceModificationErrorVO error : bad.getErrors()) {
            assertTrue(error.getExcerpt().contains("Secret"));
            assertFalse(error.getReason().contains("Secret"));
        }
        verifyNoInteractions(connectionFactory);

        Fixture goodFixture = new Fixture();
        goodFixture.stubOpenWithSingleResult("2026-12-29 09:00:00");
        SourceModificationResult good = task.execute(input("S2", "S2.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, good.getStatus());
        assertEquals("2026-12-29 09:00:00", good.getLatestModifiedTime());
        verify(connectionFactory, times(1)).open(anyString(), anyString(), any(Properties.class),
                anyString(), anyString());
        verify(goodFixture.connection, times(1)).close();
    }

    @Test
    void shouldAbortRemainingBatchesAndDiscardPartialResultOnBatchFailure() throws Exception {
        properties.setTableBatchSize(2);
        Connection connection = mock(Connection.class);
        Statement readOnly = mock(Statement.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(readOnly);
        PreparedStatement ps1 = mock(PreparedStatement.class);
        PreparedStatement ps2 = mock(PreparedStatement.class);
        PreparedStatement ps3 = mock(PreparedStatement.class);
        ResultSet rs1 = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(ps1, ps2, ps3);
        when(ps1.executeQuery()).thenReturn(rs1);
        when(rs1.next()).thenReturn(true, false);
        when(rs1.getString(1)).thenReturn("2026-12-01 00:00:00");
        when(ps2.executeQuery()).thenThrow(new SQLException("ORA-01031: insufficient privileges", "72000", 1031));
        stubOpen(connection);

        SourceModificationResult result = task.execute(input("S1", tableCsv(6)));

        assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
        assertNull(result.getLatestModifiedTime());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertNull(result.getFailedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_QUERY, result.getFailureStage());
        assertEquals("权限不足（ORA-01031）", result.getReason());
        assertFalse(result.getReason().contains("insufficient"));
        assertEquals("java.sql.SQLException", result.getExceptionType());
        assertEquals("ORA-01031: insufficient privileges", result.getExceptionMessage());
        assertTrue(result.getStackTrace().contains("java.sql.SQLException"));
        assertTrue(result.getStackTrace().contains("ORA-01031: insufficient privileges"));
        verify(connection, times(2)).prepareStatement(anyString());
        verifyNoInteractions(ps3);
        verify(ps1).close();
        verify(ps2).close();
        verify(readOnly).close();
        verify(connection, times(1)).rollback();
        verify(connection, times(1)).setAutoCommit(true);
        verify(connection, times(1)).close();
    }

    @Test
    void shouldClassifyConnectPhaseFailuresWithWhitelistedReasons() throws Exception {
        assertConnectFailure("驱动不支持", new ClassNotFoundException("oracle.jdbc.OracleDriver secret"));
        assertConnectFailure("连接地址无法解析", new UnknownHostException("db.secret.host"));
        assertConnectFailure("连接超时", new SocketTimeoutException("connect timed out"));
        assertConnectFailure("凭据认证失败",
                new SQLException("ORA-01017: invalid username/password; logon denied for SECRET_USER", "28000", 1017));
        assertConnectFailure("服务名无效或不可用",
                new SQLException("ORA-12514: TNS:listener does not currently know of service", "08006", 12514));
        assertConnectFailure("权限不足（ORA-01031）",
                new SQLException("ORA-01031: insufficient privileges for DBA_SECRET", "42000", 1031));
        assertConnectFailure("连接超时", new SQLException("ORA-12170: TNS:Connect timeout occurred", "08006", 12170));
        assertConnectFailure("源库连接失败", new ConnectException("Connection refused"));
        assertConnectFailure("源库连接失败", new RuntimeException("connection refused to secret-host:1521"));
        assertConnectFailure("源库连接失败", new RuntimeException("unexpected secret detail"));
    }

    private void assertConnectFailure(String expectedReason, Exception error) throws Exception {
        when(connectionFactory.open(anyString(), anyString(), any(Properties.class), anyString(), anyString()))
                .thenThrow(error);
        SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
        assertNull(result.getLatestModifiedTime());
        assertNull(result.getFailedAt());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_CONNECT, result.getFailureStage());
        assertEquals(expectedReason, result.getReason());
        assertFalse(result.getReason().contains("SECRET"));
        assertFalse(result.getReason().contains("secret"));
        assertEquals(error.getClass().getName(), result.getExceptionType());
        assertEquals(error.getMessage(), result.getExceptionMessage());
        assertTrue(result.getStackTrace().contains(error.getClass().getName()));
        assertTrue(result.getStackTrace().contains("at "));
        assertTrue(result.getErrors().isEmpty());
    }

    @Test
    void shouldReturnFailedAttemptedWhenConnectionIsNull() throws Exception {
        when(connectionFactory.open(anyString(), anyString(), any(Properties.class), anyString(), anyString()))
                .thenReturn(null);

        SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
        assertEquals(SourceModificationResult.FAILURE_STAGE_CONNECT, result.getFailureStage());
        assertEquals("源库连接失败", result.getReason());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertNull(result.getFailedAt());
        assertNull(result.getLatestModifiedTime());
        assertNull(result.getExceptionType());
        assertNull(result.getExceptionMessage());
        assertNull(result.getStackTrace());
    }

    @Test
    void shouldClassifyQueryPhaseFailuresAndCleanupResources() throws Exception {
        assertQueryFailure("SQL 查询超时", new SQLTimeoutException("query timeout"), null);
        assertQueryFailure("SQL 查询超时",
                new SQLException("ORA-01013: user requested cancel of current operation", "72000", 1013), null);
        assertQueryFailure("读取超时", new SQLException(new SocketTimeoutException("socket read timed out")), null);
        assertQueryFailure("读取超时", new SQLException("socket read timed out"), null);
        assertQueryFailure("凭据认证失败",
                new SQLException("ORA-01017: invalid username/password for SECRET_USER", "28000", 1017), null);
        assertQueryFailure("权限不足（ORA-01031）",
                new SQLException("ORA-01031: insufficient privileges for DBA_SECRET on jdbc:oracle:thin:@host", "42000", 1031),
                null);
        assertQueryFailure("查询超时", new SQLException("operation timed out"), null);
        assertQueryFailure("查询执行失败", new SQLException("ORA-00942: table or view does not exist", "42000", 942), null);
        assertQueryFailure("查询执行失败", new SQLException("generic failure SECRET"), null);
        assertQueryFailure("查询执行失败", new RuntimeException("runtime secret detail"), null);
    }

    private void assertQueryFailure(String expectedReason, Throwable failure, String unused) throws Exception {
        Fixture fixture = new Fixture();
        fixture.stubOpen();
        when(fixture.connection.prepareStatement(anyString())).thenReturn(fixture.preparedStatement);
        when(fixture.preparedStatement.executeQuery()).thenThrow(failure);

        SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
        assertNull(result.getLatestModifiedTime());
        assertEquals(FIXED_TIME, result.getQueryEndedAt());
        assertNull(result.getFailedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_QUERY, result.getFailureStage());
        assertEquals(expectedReason, result.getReason());
        assertFalse(result.getReason().contains("SECRET"));
        assertFalse(result.getReason().contains("secret"));
        assertEquals(failure.getClass().getName(), result.getExceptionType());
        assertEquals(failure.getMessage(), result.getExceptionMessage());
        assertTrue(result.getStackTrace().contains(failure.getClass().getName()));
        if (failure.getCause() != null) {
            assertTrue(result.getStackTrace().contains("Caused by: " + failure.getCause().getClass().getName()));
        }
        verify(fixture.preparedStatement).close();
        verify(fixture.readOnlyStatement).close();
        verify(fixture.connection, times(1)).rollback();
        verify(fixture.connection, times(1)).setAutoCommit(true);
        verify(fixture.connection, times(1)).close();
    }

    @Test
    void shouldKeepRawNestedCauseStackAndMessageWithoutExportingConnectionConfig() throws Exception {
        RuntimeException cause = new IllegalStateException("inner SECRET detail");
        SQLException failure = new SQLException("outer message for SECRET_USER", "08006", new SQLException(cause));
        Fixture fixture = new Fixture();
        fixture.stubOpen();
        when(fixture.connection.prepareStatement(anyString())).thenReturn(fixture.preparedStatement);
        when(fixture.preparedStatement.executeQuery()).thenThrow(failure);

        SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
        assertEquals(SourceModificationResult.FAILURE_STAGE_QUERY, result.getFailureStage());
        assertEquals("查询执行失败", result.getReason());
        assertEquals("java.sql.SQLException", result.getExceptionType());
        assertEquals("outer message for SECRET_USER", result.getExceptionMessage());
        assertTrue(result.getStackTrace().contains("java.sql.SQLException: outer message for SECRET_USER"));
        assertTrue(result.getStackTrace().contains("Caused by: java.sql.SQLException"));
        assertTrue(result.getStackTrace().contains("Caused by: java.lang.IllegalStateException: inner SECRET detail"));
        assertFalse(result.getStackTrace().contains("jdbc:oracle:thin"));
        assertFalse(result.getStackTrace().contains("pwd1"));
        assertTrue(result.getErrors().isEmpty());
    }

    @Test
    void shouldStillReturnSuccessWhenCleanupRestoreOrCloseFails() throws Exception {
        Fixture fixture = new Fixture();
        fixture.stubOpenWithSingleResult("2026-12-28 08:09:10");
        doThrow(new SQLException("restore failed")).when(fixture.connection).setAutoCommit(true);
        doThrow(new SQLException("close failed")).when(fixture.connection).close();

        SourceModificationResult result = task.execute(input("S1", "S1.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_SUCCESS, result.getStatus());
        assertEquals("2026-12-28 08:09:10", result.getLatestModifiedTime());
        verify(fixture.connection).close();
    }

    private final class Fixture {
        final Connection connection = mock(Connection.class);
        final Statement readOnlyStatement = mock(Statement.class);
        final PreparedStatement preparedStatement = mock(PreparedStatement.class);
        final ResultSet resultSet = mock(ResultSet.class);

        Fixture() throws Exception {
            when(connection.getAutoCommit()).thenReturn(true);
            when(connection.createStatement()).thenReturn(readOnlyStatement);
        }

        void stubOpen() throws Exception {
            when(connectionFactory.open(anyString(), anyString(), any(Properties.class), anyString(), anyString()))
                    .thenReturn(connection);
        }

        void stubOpenWithSingleResult(String value) throws Exception {
            stubOpen();
            when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
            when(preparedStatement.executeQuery()).thenReturn(resultSet);
            when(resultSet.next()).thenReturn(true, false);
            when(resultSet.getString(1)).thenReturn(value);
        }
    }
}
