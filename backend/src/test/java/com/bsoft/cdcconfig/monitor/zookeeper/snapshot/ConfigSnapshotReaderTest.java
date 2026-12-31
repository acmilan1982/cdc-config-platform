package com.bsoft.cdcconfig.monitor.zookeeper.snapshot;

import com.bsoft.cdcconfig.monitor.zookeeper.exception.ConfigDataLoadException;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.Reader;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ConfigSnapshotReaderTest {

    @Test
    void shouldReadThreeTablesInSingleReadOnlyTransactionAndReleaseResources() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet clientRs = mock(ResultSet.class);
        ResultSet sourceRs = mock(ResultSet.class);
        ResultSet subscribeRs = mock(ResultSet.class);
        Clob clob = mock(Clob.class);
        Reader reader = new TrackingReader(new String[]{"S1.HIS.", ".PATIENT"});

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(ConfigSnapshotReader.SQL_CLIENTS)).thenReturn(clientRs);
        when(statement.executeQuery(ConfigSnapshotReader.SQL_DATA_SOURCES)).thenReturn(sourceRs);
        when(statement.executeQuery(ConfigSnapshotReader.SQL_SUBSCRIPTIONS)).thenReturn(subscribeRs);

        when(clientRs.next()).thenReturn(true, false);
        when(clientRs.getString("CLIENT_ID")).thenReturn("hosp-006");
        when(clientRs.getString("DATA_SOURCE_ID")).thenReturn("S1,S2");
        when(clientRs.getString("FG_ACTIVE")).thenReturn("1");
        when(clientRs.getString("CLIENT_DESC")).thenReturn("院区描述");

        when(sourceRs.next()).thenReturn(true, false);
        when(sourceRs.getString("DATA_SOURCE_ID")).thenReturn("S1");
        when(sourceRs.getString("FG_ACTIVE")).thenReturn("1");
        when(sourceRs.getString("DATA_SOURCE_CATEGORY")).thenReturn("SOURCE");
        when(sourceRs.getString("DATA_SOURCE_NAME")).thenReturn("源库1");
        when(sourceRs.getString("DATA_SOURCE_ORG")).thenReturn("机构1");
        when(sourceRs.getString("DATA_SOURCE_TYPE")).thenReturn("ORACLE");
        when(sourceRs.getString("DATA_SOURCE_HOST")).thenReturn("10.0.0.1");
        when(sourceRs.getString("DATA_SOURCE_PORT")).thenReturn("1521");
        when(sourceRs.getString("DATA_SOURCE_SERVICE_NAME")).thenReturn("orcl");
        when(sourceRs.getString("DATA_SOURCE_USER_NAME")).thenReturn("user1");
        when(sourceRs.getString("DATA_SOURCE_PASSWORD")).thenReturn("pwd1");

        when(subscribeRs.next()).thenReturn(true, false);
        when(subscribeRs.getString("DATA_SUB_ID")).thenReturn("SUB1");
        when(subscribeRs.getString("FG_ACTIVE")).thenReturn("1");
        when(subscribeRs.getString("DATA_FROM_SOURCE_ID")).thenReturn("S1");
        when(subscribeRs.getString("DATA_TO_SOURCE_ID")).thenReturn("T1");
        when(subscribeRs.getClob("DATA_SOURCE_TABLE")).thenReturn(clob);
        when(subscribeRs.wasNull()).thenReturn(false);
        when(clob.getCharacterStream()).thenReturn(reader);

        ConfigSnapshotReader readerUnderTest = new ConfigSnapshotReader(dataSource);
        ConfigSnapshot snapshot = readerUnderTest.read();

        assertEquals(1, snapshot.getClients().size());
        assertEquals("hosp-006", snapshot.getClients().get(0).getClientId());
        assertEquals("S1,S2", snapshot.getClients().get(0).getDataSourceId());
        assertEquals("1", snapshot.getClients().get(0).getFgActive());
        assertEquals("院区描述", snapshot.getClients().get(0).getClientDesc());
        assertEquals(1, snapshot.getDataSources().size());
        assertEquals("S1", snapshot.getDataSources().get(0).getId());
        assertEquals("SOURCE", snapshot.getDataSources().get(0).getCategory());
        assertEquals("源库1", snapshot.getDataSources().get(0).getName());
        assertEquals("机构1", snapshot.getDataSources().get(0).getOrg());
        assertEquals("ORACLE", snapshot.getDataSources().get(0).getType());
        assertEquals("10.0.0.1", snapshot.getDataSources().get(0).getHost());
        assertEquals("1521", snapshot.getDataSources().get(0).getPort());
        assertEquals("orcl", snapshot.getDataSources().get(0).getServiceName());
        assertEquals("user1", snapshot.getDataSources().get(0).getUserName());
        assertEquals("pwd1", snapshot.getDataSources().get(0).getPassword());
        assertEquals(1, snapshot.getSubscriptions().size());
        assertEquals("SUB1", snapshot.getSubscriptions().get(0).getDataSubId());
        assertEquals("1", snapshot.getSubscriptions().get(0).getFgActive());
        assertEquals("S1", snapshot.getSubscriptions().get(0).getDataFromSourceId());
        assertEquals("T1", snapshot.getSubscriptions().get(0).getDataToSourceId());
        assertEquals("S1.HIS..PATIENT", snapshot.getSubscriptions().get(0).getDataSourceTable());

        InOrder order = inOrder(connection, statement);
        order.verify(connection).getAutoCommit();
        order.verify(connection).setAutoCommit(false);
        order.verify(connection).createStatement();
        order.verify(statement).execute("SET TRANSACTION READ ONLY");
        order.verify(statement).executeQuery(ConfigSnapshotReader.SQL_CLIENTS);
        order.verify(statement).executeQuery(ConfigSnapshotReader.SQL_DATA_SOURCES);
        order.verify(statement).executeQuery(ConfigSnapshotReader.SQL_SUBSCRIPTIONS);
        order.verify(statement).close();
        order.verify(connection).rollback();
        order.verify(connection).setAutoCommit(true);
        order.verify(connection).close();

        verify(dataSource, times(1)).getConnection();
        verify(clientRs).close();
        verify(sourceRs).close();
        verify(subscribeRs).close();
        verify(statement, times(1)).close();
        verify(clob).free();
        assertTrue(((TrackingReader) reader).closed);
        verify(connection, times(1)).rollback();
        verify(connection, times(1)).close();
    }

    @Test
    void shouldUseOnlyThreeTableProjectionsWithoutRunState() {
        for (String sql : new String[]{
                ConfigSnapshotReader.SQL_CLIENTS,
                ConfigSnapshotReader.SQL_DATA_SOURCES,
                ConfigSnapshotReader.SQL_SUBSCRIPTIONS}) {
            assertNotNull(sql);
            assertTrue(sql.contains("FG_ACTIVE = '1'"), sql);
            assertFalse(sql.toUpperCase().contains("RUN_STATE"), sql);
            assertFalse(sql.toUpperCase().contains("INSERT"), sql);
            assertFalse(sql.toUpperCase().contains("UPDATE"), sql);
            assertFalse(sql.toUpperCase().contains("DELETE"), sql);
        }
        assertTrue(ConfigSnapshotReader.SQL_CLIENTS.startsWith(
                "SELECT CLIENT_ID, DATA_SOURCE_ID, FG_ACTIVE, CLIENT_DESC FROM CDC_CLIENT_MULTIPLE"));
        assertTrue(ConfigSnapshotReader.SQL_DATA_SOURCES.startsWith(
                "SELECT DATA_SOURCE_ID, FG_ACTIVE, DATA_SOURCE_CATEGORY, DATA_SOURCE_NAME, DATA_SOURCE_ORG, "
                        + "DATA_SOURCE_TYPE, DATA_SOURCE_HOST, DATA_SOURCE_PORT, DATA_SOURCE_SERVICE_NAME, "
                        + "DATA_SOURCE_USER_NAME, DATA_SOURCE_PASSWORD FROM CDC_DATA_SOURCE"));
        assertTrue(ConfigSnapshotReader.SQL_SUBSCRIPTIONS.startsWith(
                "SELECT DATA_SUB_ID, FG_ACTIVE, DATA_FROM_SOURCE_ID, DATA_TO_SOURCE_ID, DATA_SOURCE_TABLE "
                        + "FROM CDC_DATA_SUBSCRIBE"));
    }

    @Test
    void shouldReadLongClobAcrossMultipleCharacterStreamChunks() throws Exception {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 1500; i++) {
            content.append("S1.HIS.T").append(i).append(',');
        }
        String expected = content.toString();
        String[] chunks = {expected.substring(0, 4096), expected.substring(4096, 8192), expected.substring(8192)};

        Fixture fixture = new Fixture();
        fixture.subscribeClob = mock(Clob.class);
        when(fixture.subscribeClob.getCharacterStream()).thenReturn(new TrackingReader(chunks));
        when(fixture.subscribeRs.getClob("DATA_SOURCE_TABLE")).thenReturn(fixture.subscribeClob);
        when(fixture.subscribeRs.wasNull()).thenReturn(false);

        ConfigSnapshot snapshot = fixture.read();

        assertEquals(expected, snapshot.getSubscriptions().get(0).getDataSourceTable());
        verify(fixture.subscribeClob).free();
    }

    @Test
    void shouldPreserveNullClobAsNullString() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.subscribeRs.getClob("DATA_SOURCE_TABLE")).thenReturn(null);

        ConfigSnapshot snapshot = fixture.read();

        assertNull(snapshot.getSubscriptions().get(0).getDataSourceTable());
        verify(fixture.connection).rollback();
        verify(fixture.connection).close();
    }

    @Test
    void shouldTreatWasNullClobAsNullAndFreeIt() throws Exception {
        Fixture fixture = new Fixture();
        Clob clob = mock(Clob.class);
        when(fixture.subscribeRs.getClob("DATA_SOURCE_TABLE")).thenReturn(clob);
        when(fixture.subscribeRs.wasNull()).thenReturn(true);

        ConfigSnapshot snapshot = fixture.read();

        assertNull(snapshot.getSubscriptions().get(0).getDataSourceTable());
        verify(clob).free();
        verify(clob, never()).getCharacterStream();
    }

    @Test
    void shouldFallbackToClobLengthWhenCharacterStreamIsNull() throws Exception {
        Fixture fixture = new Fixture();
        Clob clob = mock(Clob.class);
        when(fixture.subscribeRs.getClob("DATA_SOURCE_TABLE")).thenReturn(clob);
        when(fixture.subscribeRs.wasNull()).thenReturn(false);
        when(clob.getCharacterStream()).thenReturn(null);
        when(clob.length()).thenReturn(5L);
        when(clob.getSubString(1, 5)).thenReturn("short");

        ConfigSnapshot snapshot = fixture.read();

        assertEquals("short", snapshot.getSubscriptions().get(0).getDataSourceTable());
        verify(clob).free();
    }

    @Test
    void shouldReturnEmptyStringWhenCharacterStreamNullAndLengthZero() throws Exception {
        Fixture fixture = new Fixture();
        Clob clob = mock(Clob.class);
        when(fixture.subscribeRs.getClob("DATA_SOURCE_TABLE")).thenReturn(clob);
        when(fixture.subscribeRs.wasNull()).thenReturn(false);
        when(clob.getCharacterStream()).thenReturn(null);
        when(clob.length()).thenReturn(0L);

        ConfigSnapshot snapshot = fixture.read();

        assertEquals("", snapshot.getSubscriptions().get(0).getDataSourceTable());
        verify(clob).free();
    }

    @Test
    void shouldWrapQueryFailureAndCleanupConnection() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(ConfigSnapshotReader.SQL_CLIENTS))
                .thenThrow(new SQLException("secret jdbc detail"));

        ConfigSnapshotReader reader = new ConfigSnapshotReader(dataSource);
        ConfigDataLoadException error = assertThrows(ConfigDataLoadException.class, reader::read);

        assertEquals("配置数据加载失败", error.getMessage());
        assertNotNull(error.getCause());
        assertFalse(error.getMessage().contains("secret jdbc detail"));
        InOrder order = inOrder(connection, statement);
        order.verify(connection).setAutoCommit(false);
        order.verify(statement).execute("SET TRANSACTION READ ONLY");
        order.verify(statement).close();
        order.verify(connection).rollback();
        order.verify(connection).setAutoCommit(true);
        order.verify(connection).close();
        verify(statement, times(1)).close();
        verify(connection, times(1)).rollback();
        verify(dataSource, times(1)).getConnection();
        verifyNoMoreInteractions(dataSource);
    }

    @Test
    void shouldWrapStreamReadFailureFreeClobAndCleanup() throws Exception {
        Fixture fixture = new Fixture();
        Clob clob = mock(Clob.class);
        TrackingReader failingReader = new TrackingReader(new String[0]);
        failingReader.failWith = new IOException("stream broken");
        when(fixture.subscribeRs.getClob("DATA_SOURCE_TABLE")).thenReturn(clob);
        when(fixture.subscribeRs.wasNull()).thenReturn(false);
        when(clob.getCharacterStream()).thenReturn(failingReader);

        ConfigDataLoadException error = assertThrows(ConfigDataLoadException.class, fixture::read);

        assertEquals("配置数据加载失败", error.getMessage());
        assertFalse(error.getMessage().contains("stream broken"));
        assertTrue(failingReader.closed);
        verify(clob).free();
        verify(fixture.connection).rollback();
        verify(fixture.connection).setAutoCommit(true);
        verify(fixture.connection).close();
    }

    @Test
    void shouldWrapConnectionFailure() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("connect secret"));

        ConfigSnapshotReader reader = new ConfigSnapshotReader(dataSource);
        ConfigDataLoadException error = assertThrows(ConfigDataLoadException.class, reader::read);

        assertEquals("配置数据加载失败", error.getMessage());
        assertFalse(error.getMessage().contains("connect secret"));
    }

    @Test
    void shouldWrapThirdTableFailureAndStillCleanup() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet clientRs = mock(ResultSet.class);
        ResultSet sourceRs = mock(ResultSet.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(ConfigSnapshotReader.SQL_CLIENTS)).thenReturn(clientRs);
        when(statement.executeQuery(ConfigSnapshotReader.SQL_DATA_SOURCES)).thenReturn(sourceRs);
        when(statement.executeQuery(ConfigSnapshotReader.SQL_SUBSCRIPTIONS))
                .thenThrow(new SQLException("third failed"));
        when(clientRs.next()).thenReturn(false);
        when(sourceRs.next()).thenReturn(false);

        ConfigSnapshotReader reader = new ConfigSnapshotReader(dataSource);
        assertThrows(ConfigDataLoadException.class, reader::read);

        verify(clientRs).close();
        verify(sourceRs).close();
        verify(statement).close();
        verify(connection).rollback();
        verify(connection).setAutoCommit(true);
        verify(connection).close();
    }

    @Test
    void shouldRestoreOriginalAutoCommitFalse() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.connection.getAutoCommit()).thenReturn(false);

        fixture.read();

        verify(fixture.connection, times(2)).setAutoCommit(false);
        verify(fixture.connection, never()).setAutoCommit(true);
    }

    private static final class Fixture {
        final DataSource dataSource = mock(DataSource.class);
        final Connection connection = mock(Connection.class);
        final Statement statement = mock(Statement.class);
        final ResultSet clientRs = mock(ResultSet.class);
        final ResultSet sourceRs = mock(ResultSet.class);
        final ResultSet subscribeRs = mock(ResultSet.class);
        Clob subscribeClob;

        Fixture() throws Exception {
            when(dataSource.getConnection()).thenReturn(connection);
            when(connection.getAutoCommit()).thenReturn(true);
            when(connection.createStatement()).thenReturn(statement);
            when(statement.executeQuery(ConfigSnapshotReader.SQL_CLIENTS)).thenReturn(clientRs);
            when(statement.executeQuery(ConfigSnapshotReader.SQL_DATA_SOURCES)).thenReturn(sourceRs);
            when(statement.executeQuery(ConfigSnapshotReader.SQL_SUBSCRIPTIONS)).thenReturn(subscribeRs);
            when(clientRs.next()).thenReturn(false);
            when(sourceRs.next()).thenReturn(false);
            when(subscribeRs.next()).thenReturn(true, false);
            when(subscribeRs.getString("DATA_SUB_ID")).thenReturn("SUB1");
            when(subscribeRs.getString("FG_ACTIVE")).thenReturn("1");
            when(subscribeRs.getString("DATA_FROM_SOURCE_ID")).thenReturn("S1");
            when(subscribeRs.getString("DATA_TO_SOURCE_ID")).thenReturn("T1");
        }

        ConfigSnapshot read() {
            return new ConfigSnapshotReader(dataSource).read();
        }
    }

    private static final class TrackingReader extends Reader {
        private final String[] chunks;
        private int index;
        private int offset;
        boolean closed;
        IOException failWith;

        TrackingReader(String[] chunks) {
            this.chunks = chunks;
        }

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            if (failWith != null) {
                throw failWith;
            }
            if (index >= chunks.length) {
                return -1;
            }
            String chunk = chunks[index];
            int available = chunk.length() - offset;
            if (available <= 0) {
                index++;
                offset = 0;
                if (index >= chunks.length) {
                    return -1;
                }
                chunk = chunks[index];
                available = chunk.length();
            }
            int count = Math.min(len, available);
            chunk.getChars(offset, offset + count, cbuf, off);
            offset += count;
            if (offset >= chunk.length()) {
                index++;
                offset = 0;
            }
            return count;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
