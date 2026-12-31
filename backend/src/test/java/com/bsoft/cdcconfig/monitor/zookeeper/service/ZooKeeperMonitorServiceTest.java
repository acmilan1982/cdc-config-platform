package com.bsoft.cdcconfig.monitor.zookeeper.service;

import com.bsoft.cdcconfig.monitor.zookeeper.client.ZooKeeperReadOnlyClient;
import com.bsoft.cdcconfig.monitor.zookeeper.config.MonitorConfig;
import com.bsoft.cdcconfig.monitor.zookeeper.config.ZooKeeperConfig;
import com.bsoft.cdcconfig.monitor.zookeeper.exception.ConfigDataLoadException;
import com.bsoft.cdcconfig.monitor.zookeeper.parser.NodeDataParser;
import com.bsoft.cdcconfig.monitor.zookeeper.service.impl.ZooKeeperMonitorServiceImpl;
import com.bsoft.cdcconfig.monitor.zookeeper.snapshot.ConfigSnapshot;
import com.bsoft.cdcconfig.monitor.zookeeper.snapshot.ConfigSnapshotReader;
import com.bsoft.cdcconfig.monitor.zookeeper.source.SourceModificationResult;
import com.bsoft.cdcconfig.monitor.zookeeper.source.SourceModificationScheduler;
import com.bsoft.cdcconfig.monitor.zookeeper.source.SourceTaskInput;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientMonitorResponse;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperJobVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.zookeeper.KeeperException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ZooKeeperMonitorServiceTest {

    private static final String CLIENTS_PATH = "/bsoft-cdc/clients";
    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 12, 29, 10, 0, 0);
    private static final String FIXED_TIME = "2026-12-29 10:00:00";

    private ConfigSnapshotReader snapshotReader;
    private SourceModificationScheduler scheduler;
    private FakeZooKeeperClient zkClient;
    private MonitorConfig monitorConfig;
    private NodeDataParser parser;
    private ZooKeeperMonitorServiceImpl service;

    @BeforeEach
    void setUp() {
        snapshotReader = mock(ConfigSnapshotReader.class);
        scheduler = mock(SourceModificationScheduler.class);
        zkClient = new FakeZooKeeperClient();
        monitorConfig = new MonitorConfig();
        parser = new NodeDataParser();
        service = new ZooKeeperMonitorServiceImpl(zkClient, parser, monitorConfig, snapshotReader, scheduler,
                () -> FIXED_NOW);
    }

    private static ConfigSnapshot.ClientRow clientRow(String clientId, String dataSourceId, String active) {
        return new ConfigSnapshot.ClientRow(clientId, dataSourceId, active, null);
    }

    private static ConfigSnapshot.ClientRow clientRow(String clientId, String dataSourceId, String active,
                                                      String clientDesc) {
        return new ConfigSnapshot.ClientRow(clientId, dataSourceId, active, clientDesc);
    }

    private static ConfigSnapshot.DataSourceRow sourceRow(String id, String active, String category, String name,
                                                          String org, String type, String host, String port,
                                                          String serviceName, String userName, String password) {
        return new ConfigSnapshot.DataSourceRow(id, active, category, name, org, type, host, port,
                serviceName, userName, password);
    }

    private static ConfigSnapshot.DataSourceRow source(String id, String org, String name) {
        return sourceRow(id, "1", "SOURCE", name, org, "ORACLE", "10.0.0.1", "1521", "orcl", "user1", "pwd1");
    }

    private static ConfigSnapshot.DataSourceRow target(String id) {
        return sourceRow(id, "1", "TARGET", null, null, null, null, null, null, null, null);
    }

    private static ConfigSnapshot.SubscribeRow sub(String id, String active, String from, String to, String table) {
        return new ConfigSnapshot.SubscribeRow(id, active, from, to, table);
    }

    private void givenSnapshot(ConfigSnapshot.ClientRow[] clients, ConfigSnapshot.DataSourceRow[] sources,
                               ConfigSnapshot.SubscribeRow[] subs) {
        ConfigSnapshot snapshot = new ConfigSnapshot(
                clients == null ? Collections.<ConfigSnapshot.ClientRow>emptyList() : Arrays.asList(clients),
                sources == null ? Collections.<ConfigSnapshot.DataSourceRow>emptyList() : Arrays.asList(sources),
                subs == null ? Collections.<ConfigSnapshot.SubscribeRow>emptyList() : Arrays.asList(subs));
        when(snapshotReader.read()).thenReturn(snapshot);
    }

    private static String clientPath(String clientId) {
        return CLIENTS_PATH + "/" + clientId;
    }

    private static String jobPath(String clientId, String jobId) {
        return CLIENTS_PATH + "/" + clientId + "/jobs/" + jobId;
    }

    private void givenQuietClient(String clientId) {
        String base = clientPath(clientId);
        zkClient.existsResults.put(base, true);
        zkClient.existsResults.put(base + "/alive", false);
        zkClient.dataResults.put(base + "/ip", "{\"ip\":\"10.0.0.9\"}");
        zkClient.dataResults.put(base + "/status",
                "{\"code\":\"200\",\"description\":\"运行中\",\"detailInfo\":\"detail\",\"updateTime\":\"2026-12-29 09:00:00\"}");
    }

    private void givenOnlineJob(String clientId, String jobId) {
        String base = jobPath(clientId, jobId);
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status",
                "{\"code\":\"200\",\"description\":\"任务运行中\",\"detailInfo\":\"job detail\"}");
        zkClient.dataResults.put(base + "/scn", "{\"scn\":\"12345\",\"updateTime\":\"2026-12-29 09:50:00\"}");
    }

    private static ZooKeeperClientVO clientByName(ZooKeeperClientMonitorResponse response, String name) {
        for (ZooKeeperClientVO client : response.getClients()) {
            if (name.equals(client.getClientName())) {
                return client;
            }
        }
        throw new AssertionError("client not found: " + name);
    }

    private static ZooKeeperJobVO jobByName(ZooKeeperClientVO client, String name) {
        for (ZooKeeperJobVO job : client.getJobs()) {
            if (name.equals(job.getJobName())) {
                return job;
            }
        }
        throw new AssertionError("job not found: " + name);
    }

    private static SourceTaskInput inputBySource(List<SourceTaskInput> inputs, String sourceId) {
        for (SourceTaskInput input : inputs) {
            if (sourceId.equals(input.getDataSourceId())) {
                return input;
            }
        }
        throw new AssertionError("input not found: " + sourceId);
    }

    private List<SourceTaskInput> captureSchedulerInputs(int expectedCalls) {
        ArgumentCaptor<SourceTaskInput> captor = ArgumentCaptor.forClass(SourceTaskInput.class);
        verify(scheduler, times(expectedCalls)).getOrSchedule(captor.capture());
        return captor.getAllValues();
    }

    private void givenSingleClientWithSubscription() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", "S1", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        source("S1", "机构1", "源库1"),
                        target("T1")},
                new ConfigSnapshot.SubscribeRow[]{
                        sub("SUB1", "1", "S1", "T1", "S1.HIS.PATIENT")});
    }

    @Test
    void shouldReturnEarlyWhenNoEnabledClients() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow(null, "S1", "1"),
                        clientRow("  ", "S1", "1"),
                        clientRow("C3", "S1", "0"),
                        null},
                new ConfigSnapshot.DataSourceRow[]{source("S1", "机构1", "源库1")},
                null);

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertEquals(FIXED_TIME, response.getRefreshedAt());
        assertEquals("/bsoft-cdc/clients", response.getSource());
        assertFalse(response.getPartialFailure());
        assertFalse(response.getZkUnavailable());
        assertFalse(response.getSelectionReset());
        assertTrue(response.getWarnings().isEmpty());
        assertTrue(response.getClientOptions().isEmpty());
        assertTrue(response.getClientDescriptions().isEmpty());
        assertTrue(response.getAppliedClientIds().isEmpty());
        assertTrue(response.getClients().isEmpty());
        verify(snapshotReader, times(1)).read();
        assertEquals(0, zkClient.isConnectedCalls);
        assertTrue(zkClient.existsCalls.isEmpty());
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldBuildSortedCandidatesFilterJobsAndSubscriptions() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C2", " S2 , S1 ,S3,T1, S2 ", "1"),
                        clientRow("C1", null, "1"),
                        clientRow("C3", "S1", "0"),
                        clientRow(" ", "S1", "1"),
                        null},
                new ConfigSnapshot.DataSourceRow[]{
                        sourceRow("S1", "1", " SOURCE ", " 源库1 ", " 机构1 ", " oracle ",
                                "10.0.0.1", "1521", "orcl", "user1", "pwd1"),
                        sourceRow("S2", "1", " source ", " 源库2 ", "  ", "ORACLE",
                                "10.0.0.2", "1522", "orcl2", "user2", "pwd2"),
                        sourceRow("S3", "0", "SOURCE", "停用源", "机构3", "ORACLE",
                                "h3", "1523", "s3", "u3", "p3"),
                        target("T1"),
                        sourceRow("TX", "0", "TARGET", null, null, null, null, null, null, null, null)},
                new ConfigSnapshot.SubscribeRow[]{
                        sub("SUB1", "1", " S1 ", "T1", "S1.HIS.A"),
                        sub("SUB2", "1", "S1", "T1, TX", "S1.HIS.B"),
                        sub("SUB3", "0", "S1", "T1", "S1.HIS.INACTIVE"),
                        sub("SUB4", "1", "S1, S2", "T1", "S1.HIS.MULTI_FROM"),
                        sub("SUB5", "1", "S1", "TX", "S1.HIS.NO_ENABLED_TARGET"),
                        sub("SUB6", "1", "S1", "  ", "S1.HIS.BLANK_TO"),
                        sub("SUB7", "1", "  ", "T1", "S1.HIS.BLANK_FROM"),
                        sub("SUB8", "1", null, "T1", "S1.HIS.NULL_FROM"),
                        sub("SUB9", "1", "s1", "T1", "S1.HIS.CASE_MISMATCH"),
                        sub("SUB10", "1", "S2", "T1", "S2.HIS.C"),
                        null});
        givenQuietClient("C1");
        givenQuietClient("C2");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertEquals(Arrays.asList("C1", "C2"), response.getClientOptions());
        assertTrue(response.getAppliedClientIds().isEmpty());
        assertFalse(response.getSelectionReset());
        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        assertEquals(2, response.getClients().size());
        assertEquals("C1", response.getClients().get(0).getClientName());
        assertEquals("C2", response.getClients().get(1).getClientName());
        assertTrue(clientByName(response, "C1").getJobs().isEmpty());
        ZooKeeperClientVO c2 = clientByName(response, "C2");
        assertEquals(2, c2.getJobs().size());
        assertEquals("S1", c2.getJobs().get(0).getJobName());
        assertEquals("S2", c2.getJobs().get(1).getJobName());
        assertEquals("机构1", c2.getJobs().get(0).getDisplayName());
        assertNull(c2.getJobs().get(1).getDisplayName());
        assertEquals("/bsoft-cdc/clients/C2/jobs/S1", c2.getJobs().get(0).getJobPath());
        assertEquals("PENDING", c2.getJobs().get(0).getSourceModification().getStatus());
        assertEquals("PENDING", c2.getJobs().get(1).getSourceModification().getStatus());

        assertTrue(zkClient.existsCalls.contains(clientPath("C1")));
        assertTrue(zkClient.existsCalls.contains(clientPath("C1") + "/alive"));
        assertTrue(zkClient.existsCalls.contains(clientPath("C2")));
        assertTrue(zkClient.existsCalls.contains(clientPath("C2") + "/alive"));
        assertTrue(zkClient.existsCalls.contains(clientPath("C2") + "/jobs/S1/alive"));
        assertTrue(zkClient.existsCalls.contains(clientPath("C2") + "/jobs/S2/alive"));
        for (String path : zkClient.existsCalls) {
            assertFalse(path.contains("/S3") || path.contains("/T1"), path);
        }

        List<SourceTaskInput> inputs = captureSchedulerInputs(2);
        SourceTaskInput s1 = inputBySource(inputs, "S1");
        assertEquals(" oracle ", s1.getType());
        assertEquals("10.0.0.1", s1.getHost());
        assertEquals("1521", s1.getPort());
        assertEquals("orcl", s1.getServiceName());
        assertEquals("user1", s1.getUserName());
        assertEquals("pwd1", s1.getPassword());
        assertEquals(2, s1.getSubscriptions().size());
        assertEquals("SUB1", s1.getSubscriptions().get(0).getSubscriptionId());
        assertEquals("S1.HIS.A", s1.getSubscriptions().get(0).getDataSourceTable());
        assertEquals("SUB2", s1.getSubscriptions().get(1).getSubscriptionId());
        assertEquals("S1.HIS.B", s1.getSubscriptions().get(1).getDataSourceTable());

        SourceTaskInput s2 = inputBySource(inputs, "S2");
        assertEquals("10.0.0.2", s2.getHost());
        assertEquals(1, s2.getSubscriptions().size());
        assertEquals("SUB10", s2.getSubscriptions().get(0).getSubscriptionId());
        assertEquals("S2.HIS.C", s2.getSubscriptions().get(0).getDataSourceTable());
    }

    @Test
    void shouldUseFirstEnabledRowForDuplicateClientAndSourceIds() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", "S1", "1"),
                        clientRow("C1", "S2", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        sourceRow("S1", "1", "SOURCE", "首名", "首机构", "ORACLE",
                                "10.0.0.1", "1521", "orcl", "user1", "pwd1"),
                        sourceRow("S1", "1", "SOURCE", "次名", "次机构", "ORACLE",
                                "9.9.9.9", "1521", "orcl", "user1", "pwd1"),
                        source("S2", "机构2", "源库2")},
                null);
        givenQuietClient("C1");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertEquals(Collections.singletonList("C1"), response.getClientOptions());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals(1, client.getJobs().size());
        assertEquals("S1", client.getJobs().get(0).getJobName());
        assertEquals("首机构", client.getJobs().get(0).getDisplayName());
        List<SourceTaskInput> inputs = captureSchedulerInputs(1);
        assertEquals("S1", inputs.get(0).getDataSourceId());
        assertEquals("10.0.0.1", inputs.get(0).getHost());
    }

    @Test
    void shouldApplySortedDedupedSelectionAndIgnoreInvalidIds() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C2", null, "1"),
                        clientRow("C1", null, "1"),
                        clientRow("C3", null, "1")},
                null, null);
        givenQuietClient("C1");
        givenQuietClient("C2");
        givenQuietClient("C3");

        ZooKeeperClientMonitorResponse response =
                service.getClients(Arrays.asList("C2", "C2", "C1", " UNKNOWN "));

        assertEquals(Arrays.asList("C1", "C2", "C3"), response.getClientOptions());
        assertEquals(Arrays.asList("C1", "C2"), response.getAppliedClientIds());
        assertFalse(response.getSelectionReset());
        assertEquals(2, response.getClients().size());
        assertEquals("C1", response.getClients().get(0).getClientName());
        assertEquals("C2", response.getClients().get(1).getClientName());
        assertTrue(zkClient.existsCalls.contains(clientPath("C1")));
        assertTrue(zkClient.existsCalls.contains(clientPath("C2")));
        assertFalse(zkClient.existsCalls.contains(clientPath("C3")));
        for (String path : zkClient.dataCalls) {
            assertFalse(path.startsWith(clientPath("C3")), path);
        }
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldResetSelectionWhenAllRequestedIdsInvalid() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", null, "1"),
                        clientRow("C2", null, "1")},
                null, null);
        givenQuietClient("C1");
        givenQuietClient("C2");

        ZooKeeperClientMonitorResponse response = service.getClients(Arrays.asList("BAD1", "BAD2"));

        assertTrue(response.getSelectionReset());
        assertTrue(response.getAppliedClientIds().isEmpty());
        assertEquals(Arrays.asList("C1", "C2"), response.getClientOptions());
        assertEquals(2, response.getClients().size());
        assertEquals("C1", response.getClients().get(0).getClientName());
        assertEquals("C2", response.getClients().get(1).getClientName());
    }

    @Test
    void shouldResetSelectionWhenConcreteRequestedButNoCandidates() {
        givenSnapshot(null, null, null);

        ZooKeeperClientMonitorResponse response = service.getClients(Collections.singletonList("X"));

        assertTrue(response.getSelectionReset());
        assertTrue(response.getAppliedClientIds().isEmpty());
        assertTrue(response.getClientOptions().isEmpty());
        assertTrue(response.getClients().isEmpty());
        assertEquals(0, zkClient.isConnectedCalls);
        assertTrue(zkClient.existsCalls.isEmpty());
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldTreatNullAndEmptySelectionAsAll() {
        givenSnapshot(new ConfigSnapshot.ClientRow[]{clientRow("C1", null, "1")}, null, null);
        givenQuietClient("C1");

        ZooKeeperClientMonitorResponse nullSelection = service.getClients(null);
        ZooKeeperClientMonitorResponse emptySelection = service.getClients(Collections.<String>emptyList());

        for (ZooKeeperClientMonitorResponse response : Arrays.asList(nullSelection, emptySelection)) {
            assertFalse(response.getSelectionReset());
            assertTrue(response.getAppliedClientIds().isEmpty());
            assertEquals(Collections.singletonList("C1"), response.getClientOptions());
            assertEquals(1, response.getClients().size());
            assertEquals("C1", response.getClients().get(0).getClientName());
        }
        verify(snapshotReader, times(2)).read();
        assertEquals(2, zkClient.isConnectedCalls);
    }

    @Test
    void shouldPropagateConfigDataLoadExceptionWithZeroZkAndSchedulerInteractions() {
        when(snapshotReader.read()).thenThrow(
                new ConfigDataLoadException("配置数据加载失败", new RuntimeException("db detail")));

        ConfigDataLoadException error = assertThrows(ConfigDataLoadException.class, () -> service.getClients());

        assertEquals("配置数据加载失败", error.getMessage());
        assertFalse(error.getMessage().contains("db detail"));
        verify(snapshotReader, times(1)).read();
        assertEquals(0, zkClient.isConnectedCalls);
        assertTrue(zkClient.existsCalls.isEmpty());
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldReturnGlobalUnavailableResponseWhenDisconnectedAndSkipAllZkAndScheduler() {
        givenSingleClientWithSubscription();
        zkClient.connected = false;

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("ZooKeeper 不可用"), response.getWarnings());
        assertNull(response.getRefreshedAt());
        assertTrue(response.getClients().isEmpty());
        assertEquals(Collections.singletonList("C1"), response.getClientOptions());
        assertTrue(response.getAppliedClientIds().isEmpty());
        assertEquals(1, zkClient.isConnectedCalls);
        assertTrue(zkClient.existsCalls.isEmpty());
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldTreatIsConnectedExceptionAsUnavailable() {
        givenSingleClientWithSubscription();
        zkClient.connectError = new RuntimeException("secret connect failure");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("ZooKeeper 不可用"), response.getWarnings());
        assertNull(response.getRefreshedAt());
        assertTrue(response.getClients().isEmpty());
        assertEquals(1, zkClient.isConnectedCalls);
        assertTrue(zkClient.existsCalls.isEmpty());
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldShortCircuitRootAbsentProbeWithoutChildAccessAndKeepScheduling() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", "S1", "1"),
                        clientRow("C2", "S2", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        source("S1", "机构1", "源库1"),
                        source("S2", "机构2", "源库2"),
                        target("T1")},
                new ConfigSnapshot.SubscribeRow[]{
                        sub("SUB1", "1", "S1", "T1", "S1.HIS.A"),
                        sub("SUB2", "1", "S2", "T1", "S2.HIS.B")});
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":\"10.9.9.9\"}");
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"200\",\"description\":\"不应读取\",\"detailInfo\":\"不应读取\",\"updateTime\":\"2026-12-29 09:00:00\"}");
        givenQuietClient("C2");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        assertEquals(FIXED_TIME, response.getRefreshedAt());
        assertEquals(2, response.getClients().size());

        ZooKeeperClientVO c1 = clientByName(response, "C1");
        assertEquals(Boolean.FALSE, c1.getOnline());
        assertNull(c1.getIp());
        assertEquals("--", c1.getStatusCode());
        assertEquals("未运行", c1.getStatusMessage());
        assertNull(c1.getDetailInfo());
        assertNull(c1.getUpdateTime());
        assertEquals("--", c1.getPid());
        assertEquals("--", c1.getInstanceId());
        assertEquals("--", c1.getStartTime());
        assertEquals("OK", c1.getReadStatus());
        assertTrue(c1.getWarnings().isEmpty());
        assertEquals(1, c1.getJobs().size());

        ZooKeeperJobVO s1 = jobByName(c1, "S1");
        assertEquals(Boolean.FALSE, s1.getRunning());
        assertEquals("--", s1.getStatusCode());
        assertEquals("未运行", s1.getStatusMessage());
        assertNull(s1.getScn());
        assertNull(s1.getScnUpdateTime());
        assertNull(s1.getScnStale());
        assertEquals(Long.valueOf(24L), s1.getScnStaleThresholdHours());
        assertEquals("OK", s1.getReadStatus());
        assertTrue(s1.getWarnings().isEmpty());
        assertEquals("机构1", s1.getDisplayName());
        assertEquals("PENDING", s1.getSourceModification().getStatus());

        assertEquals(clientPath("C1"), zkClient.existsCalls.get(0));
        for (String path : zkClient.existsCalls) {
            assertFalse(path.startsWith(clientPath("C1") + "/"), path);
        }
        for (String path : zkClient.dataCalls) {
            assertFalse(path.startsWith(clientPath("C1") + "/"), path);
        }

        List<SourceTaskInput> inputs = captureSchedulerInputs(2);
        assertNotNull(inputBySource(inputs, "S1"));
        assertNotNull(inputBySource(inputs, "S2"));
    }

    @Test
    void shouldStopReadsMidRoundAndDiscardCardsWhenGlobalFaultOccurs() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", "S1", "1"),
                        clientRow("C2", "S2", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        source("S1", "机构1", "源库1"),
                        source("S2", "机构2", "源库2"),
                        target("T1")},
                new ConfigSnapshot.SubscribeRow[]{
                        sub("SUB1", "1", "S1", "T1", "S1.HIS.A"),
                        sub("SUB2", "1", "S2", "T1", "S2.HIS.B")});
        zkClient.existsResults.put(clientPath("C1"), true);
        zkClient.existsResults.put(clientPath("C1") + "/alive", false);
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":\"10.0.0.1\"}");
        zkClient.dataResults.put(clientPath("C1") + "/status", new KeeperException.ConnectionLossException());
        givenQuietClient("C2");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("ZooKeeper 不可用"), response.getWarnings());
        assertNull(response.getRefreshedAt());
        assertTrue(response.getClients().isEmpty());
        assertEquals(Arrays.asList("C1", "C2"), response.getClientOptions());
        assertEquals(Arrays.asList(clientPath("C1"), clientPath("C1") + "/alive"), zkClient.existsCalls);
        assertTrue(zkClient.dataCalls.contains(clientPath("C1") + "/ip"));
        for (String path : zkClient.existsCalls) {
            assertFalse(path.startsWith(clientPath("C2")), path);
            assertFalse(path.contains("/jobs/"), path);
        }
        for (String path : zkClient.dataCalls) {
            assertFalse(path.startsWith(clientPath("C2")), path);
            assertFalse(path.contains("/jobs/"), path);
        }
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldDetectGlobalFailureFromSessionExpiredClassAtRootCheck() {
        givenSingleClientWithSubscription();
        zkClient.existsResults.put(clientPath("C1"),
                new RuntimeException(new SessionExpiredException("secret session")));

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("ZooKeeper 不可用"), response.getWarnings());
        assertNull(response.getRefreshedAt());
        assertTrue(response.getClients().isEmpty());
        assertEquals(Collections.singletonList(clientPath("C1")), zkClient.existsCalls);
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldTreatOperationTimeoutAtRootAsLocalWhenConnectionAvailable() {
        givenSingleClientWithSubscription();
        zkClient.existsResults.put(clientPath("C1"), new OperationTimeoutException("local operation timeout"));
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":\"10.0.0.1\"}");
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"200\",\"description\":\"运行中\",\"detailInfo\":\"原始详情\",\"updateTime\":\"2026-12-29 09:00:00\"}");
        givenOnlineJob("C1", "S1");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());
        assertEquals(FIXED_TIME, response.getRefreshedAt());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals("--", client.getStatusCode());
        assertEquals("状态未知", client.getStatusMessage());
        assertEquals("10.0.0.1", client.getIp());
        assertEquals("原始详情", client.getDetailInfo());
        assertEquals("2026-12-29 09:00:00", client.getUpdateTime());
        assertEquals("ERROR", client.getReadStatus());
        assertEquals(Collections.singletonList(
                "检查探针根节点存在性失败：节点路径=" + clientPath("C1")
                        + "；异常类型=" + OperationTimeoutException.class.getName()
                        + "；异常消息=local operation timeout"), client.getWarnings());

        ZooKeeperJobVO job = jobByName(client, "S1");
        assertEquals(Boolean.TRUE, job.getRunning());
        assertEquals("任务运行中", job.getStatusMessage());
        assertEquals("OK", job.getReadStatus());
        assertTrue(job.getWarnings().isEmpty());
        assertFalse(zkClient.existsCalls.contains(clientPath("C1") + "/alive"));
        assertTrue(zkClient.isConnectedCalls >= 2);
        captureSchedulerInputs(1);
    }

    @Test
    void shouldTreatOperationTimeoutAsGlobalWhenConnectionUnavailable() {
        givenSingleClientWithSubscription();
        zkClient.disconnectAfterFirstCheck = true;
        zkClient.existsResults.put(clientPath("C1"), new OperationTimeoutException("timeout after disconnect"));

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("ZooKeeper 不可用"), response.getWarnings());
        assertNull(response.getRefreshedAt());
        assertTrue(response.getClients().isEmpty());
        assertEquals(Collections.singletonList(clientPath("C1")), zkClient.existsCalls);
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldTolerateProbeFieldAnomaliesWithoutWarnings() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", null, "1"),
                        clientRow("C2", null, "1"),
                        clientRow("C3", null, "1"),
                        clientRow("C4", null, "1")},
                null, null);
        zkClient.existsResults.put(clientPath("C1"), true);
        zkClient.existsResults.put(clientPath("C1") + "/alive", true);
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":{\"nested\":1}}");
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"200\",\"description\":\"ok\",\"detailInfo\":\"原始详情\\n第二行\",\"updateTime\":\"2026-12-29 09:00:00\"}");
        zkClient.dataResults.put(clientPath("C1") + "/alive",
                "{\"pid\":\"   \",\"instanceId\":[\"x\"],\"startTime\":{\"a\":1}}");

        zkClient.existsResults.put(clientPath("C2"), true);
        zkClient.existsResults.put(clientPath("C2") + "/alive", false);
        zkClient.dataResults.put(clientPath("C2") + "/ip", "not-json");
        zkClient.dataResults.put(clientPath("C2") + "/status",
                "{\"code\":\"  \",\"description\":{\"a\":1},\"detailInfo\":[],\"updateTime\":\"\"}");

        zkClient.existsResults.put(clientPath("C3"), true);
        zkClient.existsResults.put(clientPath("C3") + "/alive", true);
        zkClient.dataResults.put(clientPath("C3") + "/ip", new OperationTimeoutException("local ip timeout"));
        zkClient.dataResults.put(clientPath("C3") + "/alive", "{broken");

        zkClient.existsResults.put(clientPath("C4"), true);
        zkClient.existsResults.put(clientPath("C4") + "/alive", true);
        zkClient.dataResults.put(clientPath("C4") + "/status",
                "{\"code\":\"500\",\"description\":\"错误\",\"detailInfo\":{\"x\":1},\"updateTime\":[\"2026\"]}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getPartialFailure());
        assertFalse(response.getZkUnavailable());
        assertTrue(response.getWarnings().isEmpty());

        ZooKeeperClientVO c1 = clientByName(response, "C1");
        assertEquals(Boolean.TRUE, c1.getOnline());
        assertNull(c1.getIp());
        assertEquals("200", c1.getStatusCode());
        assertEquals("ok", c1.getStatusMessage());
        assertEquals("原始详情\n第二行", c1.getDetailInfo());
        assertEquals("2026-12-29 09:00:00", c1.getUpdateTime());
        assertEquals("--", c1.getPid());
        assertEquals("--", c1.getInstanceId());
        assertEquals("--", c1.getStartTime());
        assertEquals("OK", c1.getReadStatus());
        assertTrue(c1.getWarnings().isEmpty());

        ZooKeeperClientVO c2 = clientByName(response, "C2");
        assertEquals(Boolean.FALSE, c2.getOnline());
        assertNull(c2.getIp());
        assertEquals("--", c2.getStatusCode());
        assertEquals("未运行", c2.getStatusMessage());
        assertNull(c2.getDetailInfo());
        assertNull(c2.getUpdateTime());
        assertEquals("OK", c2.getReadStatus());
        assertTrue(c2.getWarnings().isEmpty());

        ZooKeeperClientVO c3 = clientByName(response, "C3");
        assertEquals(Boolean.TRUE, c3.getOnline());
        assertNull(c3.getIp());
        assertNull(c3.getStatusCode());
        assertNull(c3.getStatusMessage());
        assertEquals("--", c3.getPid());
        assertEquals("OK", c3.getReadStatus());
        assertTrue(c3.getWarnings().isEmpty());

        ZooKeeperClientVO c4 = clientByName(response, "C4");
        assertEquals(Boolean.TRUE, c4.getOnline());
        assertEquals("500", c4.getStatusCode());
        assertEquals("错误", c4.getStatusMessage());
        assertNull(c4.getDetailInfo());
        assertNull(c4.getUpdateTime());
        assertEquals("OK", c4.getReadStatus());
        assertTrue(c4.getWarnings().isEmpty());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldKeepHistoricalIpStatusDetailWhenProbeOffline() {
        givenSnapshot(new ConfigSnapshot.ClientRow[]{clientRow("C1", null, "1")}, null, null);
        zkClient.existsResults.put(clientPath("C1"), true);
        zkClient.existsResults.put(clientPath("C1") + "/alive", false);
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":\"10.0.0.8\"}");
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"200\",\"description\":\"运行中\",\"detailInfo\":\"离线详情\",\"updateTime\":\"2026-12-29 08:00:00\"}");
        zkClient.dataResults.put(clientPath("C1") + "/alive", "{\"pid\":\"1\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getPartialFailure());
        ZooKeeperClientVO c1 = clientByName(response, "C1");
        assertEquals(Boolean.FALSE, c1.getOnline());
        assertEquals("10.0.0.8", c1.getIp());
        assertEquals("--", c1.getStatusCode());
        assertEquals("未运行", c1.getStatusMessage());
        assertEquals("离线详情", c1.getDetailInfo());
        assertEquals("2026-12-29 08:00:00", c1.getUpdateTime());
        assertEquals("--", c1.getPid());
        assertEquals("OK", c1.getReadStatus());
        assertTrue(c1.getWarnings().isEmpty());
        assertFalse(zkClient.dataCalls.contains(clientPath("C1") + "/alive"));
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldMarkProbeUnknownOnAliveCheckFailureAndReadJobsIndependently() {
        givenSingleClientWithSubscription();
        zkClient.existsResults.put(clientPath("C1"), true);
        zkClient.existsResults.put(clientPath("C1") + "/alive", new RuntimeException("local alive failure"));
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":\"10.0.0.1\"}");
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"200\",\"description\":\"运行中\",\"detailInfo\":\"历史详情\",\"updateTime\":\"2026-12-29 09:00:00\"}");
        givenOnlineJob("C1", "S1");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals("--", client.getStatusCode());
        assertEquals("状态未知", client.getStatusMessage());
        assertEquals("10.0.0.1", client.getIp());
        assertEquals("历史详情", client.getDetailInfo());
        assertEquals("2026-12-29 09:00:00", client.getUpdateTime());
        assertEquals("ERROR", client.getReadStatus());
        assertEquals(Collections.singletonList(
                "检查探针 alive 节点存在性失败：节点路径=" + clientPath("C1") + "/alive"
                        + "；异常类型=" + RuntimeException.class.getName()
                        + "；异常消息=local alive failure"), client.getWarnings());
        assertFalse(zkClient.dataCalls.contains(clientPath("C1") + "/alive"));

        ZooKeeperJobVO job = jobByName(client, "S1");
        assertEquals(Boolean.TRUE, job.getRunning());
        assertEquals("200", job.getStatusCode());
        assertEquals("任务运行中", job.getStatusMessage());
        assertEquals("OK", job.getReadStatus());
        assertTrue(job.getWarnings().isEmpty());
        assertEquals("机构1", job.getDisplayName());
        captureSchedulerInputs(1);
    }

    @Test
    void shouldTreatProbeRootCheckFailureAsLocalUnknown() {
        givenSingleClientWithSubscription();
        zkClient.existsResults.put(clientPath("C1"), new RuntimeException("local root failure"));
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":\"10.0.0.1\"}");
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"200\",\"description\":\"运行中\",\"detailInfo\":\"原始详情\",\"updateTime\":\"2026-12-29 09:00:00\"}");
        givenOnlineJob("C1", "S1");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals("--", client.getStatusCode());
        assertEquals("状态未知", client.getStatusMessage());
        assertEquals("原始详情", client.getDetailInfo());
        assertEquals("ERROR", client.getReadStatus());
        assertEquals(Collections.singletonList(
                "检查探针根节点存在性失败：节点路径=" + clientPath("C1")
                        + "；异常类型=" + RuntimeException.class.getName()
                        + "；异常消息=local root failure"), client.getWarnings());
        assertFalse(zkClient.existsCalls.contains(clientPath("C1") + "/alive"));
        assertEquals(Boolean.TRUE, jobByName(client, "S1").getRunning());
        captureSchedulerInputs(1);
    }

    @Test
    void shouldDescribeLocalAliveTimeoutWithPathTypeAndEmptyMessage() {
        givenSingleClientWithSubscription();
        zkClient.existsResults.put(clientPath("C1"), true);
        zkClient.existsResults.put(clientPath("C1") + "/alive", new OperationTimeoutException(""));
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"200\",\"description\":\"运行中\",\"detailInfo\":\"详情\"}");
        givenOnlineJob("C1", "S1");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals("ERROR", client.getReadStatus());
        assertEquals(Collections.singletonList(
                "检查探针 alive 节点存在性失败：节点路径=" + clientPath("C1") + "/alive"
                        + "；异常类型=" + OperationTimeoutException.class.getName()
                        + "；异常消息=为空"), client.getWarnings());
        ZooKeeperJobVO job = jobByName(client, "S1");
        assertEquals(Boolean.TRUE, job.getRunning());
        assertEquals("任务运行中", job.getStatusMessage());
        assertEquals("OK", job.getReadStatus());
        assertTrue(job.getWarnings().isEmpty());
        assertTrue(zkClient.isConnectedCalls >= 2);
        captureSchedulerInputs(1);
    }

    @Test
    void shouldPreserveUnderlyingCauseWhenLocalFailureWrapsIt() {
        givenSingleClientWithSubscription();
        zkClient.existsResults.put(clientPath("C1"),
                new RuntimeException("", new IllegalStateException("root cause detail")));

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals(Collections.singletonList(
                "检查探针根节点存在性失败：节点路径=" + clientPath("C1")
                        + "；异常类型=" + RuntimeException.class.getName()
                        + "；异常消息=为空"
                        + "；底层原因=" + IllegalStateException.class.getName()
                        + "：root cause detail"), client.getWarnings());
    }

    @Test
    void shouldDescribeJobStatusFactsAndEmptyExceptionMessages() {
        String[] ids = {"JOBJ", "JMISSING", "JNULL", "JEMPTYDESC", "JERR"};
        List<ConfigSnapshot.DataSourceRow> sources = new ArrayList<>();
        for (String id : ids) {
            sources.add(source(id, "机构-" + id, "源-" + id));
        }
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", String.join(",", ids), "1")},
                sources.toArray(new ConfigSnapshot.DataSourceRow[0]),
                null);
        givenQuietClient("C1");
        for (String id : ids) {
            zkClient.existsResults.put(jobPath("C1", id) + "/alive", true);
        }
        zkClient.dataResults.put(jobPath("C1", "JOBJ") + "/status", "[1,2]");
        zkClient.dataResults.put(jobPath("C1", "JMISSING") + "/status", "{\"code\":\"1\"}");
        zkClient.dataResults.put(jobPath("C1", "JNULL") + "/status",
                "{\"code\":\"1\",\"description\":null}");
        zkClient.dataResults.put(jobPath("C1", "JEMPTYDESC") + "/status",
                "{\"code\":\"1\",\"description\":\"\"}");
        zkClient.dataResults.put(jobPath("C1", "JERR") + "/status", new RuntimeException(""));

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertJobStatusFailure(client, "JOBJ", jobStatusFact("JOBJ", "节点内容不是 JSON 对象"), "--");
        assertJobStatusFailure(client, "JMISSING", jobStatusFact("JMISSING", "description 字段缺失"), "1");
        assertJobStatusFailure(client, "JNULL", jobStatusFact("JNULL", "description 为 null"), "1");
        assertJobStatusFailure(client, "JEMPTYDESC", jobStatusFact("JEMPTYDESC", "description 为空"), "1");
        assertJobStatusFailure(client, "JERR",
                "读取任务 status 节点失败：节点路径=" + jobPath("C1", "JERR") + "/status"
                        + "；异常类型=" + RuntimeException.class.getName()
                        + "；异常消息=为空", "--");
    }

    @Test
    void shouldUseConfigOrgOnlyForJobDisplayNameAndSkipJobMetadataReads() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", "S1,S2,S3,S4,S5", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        sourceRow("S1", "1", "SOURCE", "旧名1", " 配置机构A ", "ORACLE",
                                "10.0.0.1", "1521", "orcl", "u", "p"),
                        source("S2", "   ", "旧名2"),
                        source("S3", null, "旧名3"),
                        source("S4", "配置机构A", "同名"),
                        source("S5", "配置机构B", null),
                        target("T1")},
                null);
        givenQuietClient("C1");
        String[] ids = {"S1", "S2", "S3", "S4", "S5"};
        for (String id : ids) {
            String base = jobPath("C1", id);
            zkClient.existsResults.put(base + "/alive", false);
            zkClient.dataResults.put(base + "/status",
                    "{\"code\":\"1\",\"description\":\"desc\",\"detailInfo\":\"detail\"}");
            zkClient.dataResults.put(base + "/scn",
                    "{\"scn\":\"10\",\"updateTime\":\"2026-12-29 09:00:00\"}");
            zkClient.dataResults.put(base, "{\"dataSourceOrg\":\"ZK-" + id + "\"}");
        }

        ZooKeeperClientMonitorResponse response = service.getClients();

        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals("配置机构A", jobByName(client, "S1").getDisplayName());
        assertNull(jobByName(client, "S2").getDisplayName());
        assertNull(jobByName(client, "S3").getDisplayName());
        assertEquals("配置机构A", jobByName(client, "S4").getDisplayName());
        assertEquals("配置机构B", jobByName(client, "S5").getDisplayName());
        for (String id : ids) {
            String base = jobPath("C1", id);
            assertFalse(zkClient.dataCalls.contains(base));
            assertEquals(id, jobByName(client, id).getJobName());
            assertEquals(base, jobByName(client, id).getJobPath());
        }
        for (String path : zkClient.dataCalls) {
            assertFalse(path.contains("/jobs/") && !path.endsWith("/status") && !path.endsWith("/scn"), path);
        }
        captureSchedulerInputs(5);
    }

    @Test
    void shouldHandleJobStatusStatesAndAliveStates() {
        String[] ids = {"JABS", "JFAIL", "JOK", "JMISS", "JBLANK", "JCNT", "JARR", "JBAD", "JERR", "JBLANKDATA"};
        List<ConfigSnapshot.DataSourceRow> sources = new ArrayList<>();
        for (String id : ids) {
            sources.add(source(id, "机构-" + id, "源-" + id));
        }
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", String.join(",", ids), "1")},
                sources.toArray(new ConfigSnapshot.DataSourceRow[0]),
                null);
        givenQuietClient("C1");
        String statusOk = "{\"code\":\"200\",\"description\":\"任务运行中\",\"detailInfo\":\"jd\"}";
        String scnOk = "{\"scn\":\"1\",\"updateTime\":\"2026-12-29 09:00:00\"}";

        String base = jobPath("C1", "JABS");
        zkClient.existsResults.put(base + "/alive", false);
        zkClient.dataResults.put(base + "/status",
                "{\"code\":\"9\",\"description\":\"不应显示\",\"detailInfo\":\"历史详情\"}");
        zkClient.dataResults.put(base + "/scn", scnOk);

        base = jobPath("C1", "JFAIL");
        zkClient.existsResults.put(base + "/alive", new RuntimeException("local alive"));
        zkClient.dataResults.put(base + "/status", statusOk);
        zkClient.dataResults.put(base + "/scn", scnOk);

        givenOnlineJob("C1", "JOK");

        base = jobPath("C1", "JMISS");
        zkClient.existsResults.put(base + "/alive", true);

        base = jobPath("C1", "JBLANK");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status",
                "{\"code\":\"200\",\"description\":\"   \",\"detailInfo\":\"jd\"}");

        base = jobPath("C1", "JCNT");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status",
                "{\"code\":\"200\",\"description\":{\"a\":1},\"detailInfo\":\"jd\"}");

        base = jobPath("C1", "JARR");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status", "{\"description\":[\"x\"]}");

        base = jobPath("C1", "JBAD");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status", "{bad json");

        base = jobPath("C1", "JERR");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status", new RuntimeException("local status failure"));

        base = jobPath("C1", "JBLANKDATA");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status", "   ");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals("OK", client.getReadStatus());

        ZooKeeperJobVO jAbs = jobByName(client, "JABS");
        assertEquals(Boolean.FALSE, jAbs.getRunning());
        assertEquals("--", jAbs.getStatusCode());
        assertEquals("未运行", jAbs.getStatusMessage());
        assertEquals("历史详情", jAbs.getDetailInfo());
        assertEquals("1", jAbs.getScn());
        assertEquals("OK", jAbs.getReadStatus());
        assertTrue(jAbs.getWarnings().isEmpty());
        assertEquals("机构-JABS", jAbs.getDisplayName());

        ZooKeeperJobVO jFail = jobByName(client, "JFAIL");
        assertNull(jFail.getRunning());
        assertEquals("--", jFail.getStatusCode());
        assertEquals("状态获取失败", jFail.getStatusMessage());
        assertEquals("ERROR", jFail.getReadStatus());
        assertEquals(Collections.singletonList(
                "检查任务 alive 节点存在性失败：节点路径=" + jobPath("C1", "JFAIL") + "/alive"
                        + "；异常类型=" + RuntimeException.class.getName()
                        + "；异常消息=local alive"), jFail.getWarnings());
        assertEquals("1", jFail.getScn());

        ZooKeeperJobVO jOk = jobByName(client, "JOK");
        assertEquals(Boolean.TRUE, jOk.getRunning());
        assertEquals("200", jOk.getStatusCode());
        assertEquals("任务运行中", jOk.getStatusMessage());
        assertEquals("OK", jOk.getReadStatus());
        assertTrue(jOk.getWarnings().isEmpty());

        assertJobStatusFailure(client, "JMISS", jobStatusFact(
                "JMISS", "节点不存在或内容为空（读取接口无法区分缺失与空内容）"), "--");
        assertJobStatusFailure(client, "JBLANK", jobStatusFact("JBLANK", "description 为空"), "200");
        assertJobStatusFailure(client, "JCNT", jobStatusFact("JCNT", "description 不是有效文本"), "200");
        assertJobStatusFailure(client, "JARR", jobStatusFact("JARR", "description 不是有效文本"), "--");
        assertJobStatusFailure(client, "JBAD", jobStatusFact("JBAD", "节点内容不是合法 JSON"), "--");
        assertJobStatusFailure(client, "JERR",
                "读取任务 status 节点失败：节点路径=" + jobPath("C1", "JERR") + "/status"
                        + "；异常类型=" + RuntimeException.class.getName()
                        + "；异常消息=local status failure", "--");
        assertJobStatusFailure(client, "JBLANKDATA", jobStatusFact(
                "JBLANKDATA", "节点不存在或内容为空（读取接口无法区分缺失与空内容）"), "--");

        for (String id : ids) {
            String jobBase = jobPath("C1", id);
            assertFalse(zkClient.dataCalls.contains(jobBase));
            assertEquals("机构-" + id, jobByName(client, id).getDisplayName());
            assertEquals("PENDING", jobByName(client, id).getSourceModification().getStatus());
        }
        captureSchedulerInputs(ids.length);
    }

    private static void assertJobStatusFailure(ZooKeeperClientVO client, String jobId,
                                               String warning, String expectedCode) {
        ZooKeeperJobVO job = jobByName(client, jobId);
        assertEquals(Boolean.TRUE, job.getRunning());
        assertEquals(expectedCode, job.getStatusCode());
        assertEquals("状态获取失败", job.getStatusMessage());
        assertEquals("PARTIAL", job.getReadStatus());
        assertEquals(Collections.singletonList(warning), job.getWarnings());
    }

    private static String jobStatusFact(String jobId, String fact) {
        return "读取任务 status 节点失败：节点路径=" + jobPath("C1", jobId) + "/status"
                + "；原因=" + fact;
    }

    @Test
    void shouldTolerateScnFieldAnomaliesWithoutWarnings() {
        String[] ids = {"JEMPTY", "JBLANK", "JNULL", "JOBJ", "JARR", "JBADJSON", "JERR",
                "JINVALID", "JSTRICT", "JLEAP"};
        List<ConfigSnapshot.DataSourceRow> sources = new ArrayList<>();
        for (String id : ids) {
            sources.add(source(id, "机构-" + id, "源-" + id));
        }
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", String.join(",", ids), "1")},
                sources.toArray(new ConfigSnapshot.DataSourceRow[0]),
                null);
        givenQuietClient("C1");
        String statusOk = "{\"code\":\"1\",\"description\":\"d\"}";
        for (String id : ids) {
            String base = jobPath("C1", id);
            zkClient.existsResults.put(base + "/alive", true);
            zkClient.dataResults.put(base + "/status", statusOk);
        }
        zkClient.dataResults.put(jobPath("C1", "JBLANK") + "/scn",
                "{\"scn\":\"   \",\"updateTime\":\"2026-12-28 10:00:00\"}");
        zkClient.dataResults.put(jobPath("C1", "JNULL") + "/scn",
                "{\"scn\":null,\"updateTime\":\"2026-12-28 10:00:00\"}");
        zkClient.dataResults.put(jobPath("C1", "JOBJ") + "/scn",
                "{\"scn\":{\"a\":1},\"updateTime\":\"2026-12-28 10:00:00\"}");
        zkClient.dataResults.put(jobPath("C1", "JARR") + "/scn", "[1,2]");
        zkClient.dataResults.put(jobPath("C1", "JBADJSON") + "/scn", "not-json");
        zkClient.dataResults.put(jobPath("C1", "JERR") + "/scn", new RuntimeException("local scn failure"));
        zkClient.dataResults.put(jobPath("C1", "JINVALID") + "/scn",
                "{\"scn\":\"4\",\"updateTime\":\"2026-02-30 10:00:00\"}");
        zkClient.dataResults.put(jobPath("C1", "JSTRICT") + "/scn",
                "{\"scn\":\"5\",\"updateTime\":\"2026-12-28 10:00:00\"}");
        zkClient.dataResults.put(jobPath("C1", "JLEAP") + "/scn",
                "{\"scn\":\"6\",\"updateTime\":\"2024-02-29 10:00:00\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        ZooKeeperClientVO client = clientByName(response, "C1");
        for (String id : new String[]{"JEMPTY", "JBLANK", "JNULL", "JOBJ", "JARR", "JBADJSON", "JERR"}) {
            ZooKeeperJobVO job = jobByName(client, id);
            assertNull(job.getScn(), id);
            assertNull(job.getScnUpdateTime(), id);
            assertNull(job.getScnStale(), id);
            assertNull(job.getScnStaleDurationSeconds(), id);
            assertEquals(Long.valueOf(24L), job.getScnStaleThresholdHours());
            assertEquals("OK", job.getReadStatus());
            assertTrue(job.getWarnings().isEmpty());
        }
        ZooKeeperJobVO invalid = jobByName(client, "JINVALID");
        assertEquals("4", invalid.getScn());
        assertNull(invalid.getScnUpdateTime());
        assertNull(invalid.getScnStale());
        assertNull(invalid.getScnStaleDurationSeconds());
        assertEquals("OK", invalid.getReadStatus());
        assertTrue(invalid.getWarnings().isEmpty());

        ZooKeeperJobVO strict = jobByName(client, "JSTRICT");
        assertEquals("5", strict.getScn());
        assertEquals("2026-12-28 10:00:00", strict.getScnUpdateTime());
        assertEquals(Long.valueOf(86400L), strict.getScnStaleDurationSeconds());
        assertNull(strict.getScnStale());

        ZooKeeperJobVO leap = jobByName(client, "JLEAP");
        assertEquals("6", leap.getScn());
        assertEquals("2024-02-29 10:00:00", leap.getScnUpdateTime());
        assertEquals(Boolean.TRUE, leap.getScnStale());
        assertNotNull(leap.getScnStaleDurationSeconds());
    }

    @Test
    void shouldEvaluateScnStaleBoundariesForAllJobStates() {
        final List<String> ids = Arrays.asList(
                "J24", "J24P", "JFUTURE", "JINVALID", "JEMPTY", "JOFFLINE", "JUNKNOWN");
        List<ConfigSnapshot.DataSourceRow> sources = new ArrayList<>();
        for (String id : ids) {
            sources.add(source(id, "机构" + id, "源" + id));
        }
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", String.join(",", ids), "1")},
                sources.toArray(new ConfigSnapshot.DataSourceRow[0]),
                null);
        givenQuietClient("C1");
        for (String id : ids) {
            String base = jobPath("C1", id);
            if ("JOFFLINE".equals(id)) {
                zkClient.existsResults.put(base + "/alive", false);
            } else if ("JUNKNOWN".equals(id)) {
                zkClient.existsResults.put(base + "/alive", new RuntimeException("local alive"));
            } else {
                zkClient.existsResults.put(base + "/alive", true);
            }
            zkClient.dataResults.put(base + "/status", "JOFFLINE".equals(id)
                    ? "{\"code\":\"9\",\"description\":\"should-not-show\",\"detailInfo\":\"离线详情\"}"
                    : "{\"code\":\"1\",\"description\":\"d\",\"detailInfo\":\"jd\"}");
            String scn;
            if ("J24".equals(id)) {
                scn = "{\"scn\":\"1\",\"updateTime\":\"2026-12-28 10:00:00\"}";
            } else if ("J24P".equals(id)) {
                scn = "{\"scn\":\"2\",\"updateTime\":\"2026-12-28 09:59:59\"}";
            } else if ("JFUTURE".equals(id)) {
                scn = "{\"scn\":\"3\",\"updateTime\":\"2026-12-29 10:00:01\"}";
            } else if ("JINVALID".equals(id)) {
                scn = "{\"scn\":\"4\",\"updateTime\":\"bad\"}";
            } else if ("JEMPTY".equals(id)) {
                scn = "{\"scn\":\"\",\"updateTime\":\"2026-12-28 09:00:00\"}";
            } else if ("JOFFLINE".equals(id)) {
                scn = "{\"scn\":\"6\",\"updateTime\":\"2026-12-01 00:00:00\"}";
            } else {
                scn = "{\"scn\":\"7\",\"updateTime\":\"2026-12-01 00:00:00\"}";
            }
            zkClient.dataResults.put(base + "/scn", scn);
        }

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals("OK", client.getReadStatus());
        assertEquals(7, client.getJobs().size());

        ZooKeeperJobVO j24 = jobByName(client, "J24");
        assertEquals(Boolean.TRUE, j24.getRunning());
        assertEquals("1", j24.getScn());
        assertEquals("2026-12-28 10:00:00", j24.getScnUpdateTime());
        assertNull(j24.getScnStale());
        assertEquals(Long.valueOf(86400L), j24.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), j24.getScnStaleThresholdHours());
        assertEquals("OK", j24.getReadStatus());
        assertTrue(j24.getWarnings().isEmpty());

        ZooKeeperJobVO j24p = jobByName(client, "J24P");
        assertEquals(Boolean.TRUE, j24p.getScnStale());
        assertEquals(Long.valueOf(86401L), j24p.getScnStaleDurationSeconds());

        ZooKeeperJobVO jFuture = jobByName(client, "JFUTURE");
        assertNull(jFuture.getScnStale());
        assertEquals(Long.valueOf(-1L), jFuture.getScnStaleDurationSeconds());

        ZooKeeperJobVO jInvalid = jobByName(client, "JINVALID");
        assertEquals("4", jInvalid.getScn());
        assertNull(jInvalid.getScnUpdateTime());
        assertNull(jInvalid.getScnStale());
        assertNull(jInvalid.getScnStaleDurationSeconds());
        assertEquals("OK", jInvalid.getReadStatus());

        ZooKeeperJobVO jEmpty = jobByName(client, "JEMPTY");
        assertEquals(Boolean.TRUE, jEmpty.getRunning());
        assertNull(jEmpty.getScn());
        assertNull(jEmpty.getScnUpdateTime());
        assertNull(jEmpty.getScnStale());
        assertNull(jEmpty.getScnStaleDurationSeconds());

        ZooKeeperJobVO jOffline = jobByName(client, "JOFFLINE");
        assertEquals(Boolean.FALSE, jOffline.getRunning());
        assertEquals("--", jOffline.getStatusCode());
        assertEquals("未运行", jOffline.getStatusMessage());
        assertEquals("离线详情", jOffline.getDetailInfo());
        assertEquals("6", jOffline.getScn());
        assertEquals("2026-12-01 00:00:00", jOffline.getScnUpdateTime());
        assertEquals(Boolean.TRUE, jOffline.getScnStale());
        assertEquals(Long.valueOf(2455200L), jOffline.getScnStaleDurationSeconds());
        assertEquals("OK", jOffline.getReadStatus());
        assertTrue(jOffline.getWarnings().isEmpty());
        assertEquals("机构JOFFLINE", jOffline.getDisplayName());

        ZooKeeperJobVO jUnknown = jobByName(client, "JUNKNOWN");
        assertNull(jUnknown.getRunning());
        assertEquals("--", jUnknown.getStatusCode());
        assertEquals("状态获取失败", jUnknown.getStatusMessage());
        assertEquals("jd", jUnknown.getDetailInfo());
        assertEquals(Collections.singletonList(
                "检查任务 alive 节点存在性失败：节点路径=" + jobPath("C1", "JUNKNOWN") + "/alive"
                        + "；异常类型=" + RuntimeException.class.getName()
                        + "；异常消息=local alive"), jUnknown.getWarnings());
        assertEquals("ERROR", jUnknown.getReadStatus());
        assertEquals("7", jUnknown.getScn());
        assertEquals("2026-12-01 00:00:00", jUnknown.getScnUpdateTime());
        assertEquals(Boolean.TRUE, jUnknown.getScnStale());
        assertEquals(Long.valueOf(2455200L), jUnknown.getScnStaleDurationSeconds());
        assertEquals("机构JUNKNOWN", jUnknown.getDisplayName());
    }

    @Test
    void shouldUseConfiguredScnStaleThreshold() {
        monitorConfig.setScnStaleThresholdHours(1);
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", "J1,J2", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        source("J1", "机构1", "源库1"),
                        source("J2", "机构2", "源库2")},
                null);
        givenQuietClient("C1");
        String base1 = jobPath("C1", "J1");
        zkClient.existsResults.put(base1 + "/alive", true);
        zkClient.dataResults.put(base1 + "/status", "{\"code\":\"1\",\"description\":\"d\"}");
        zkClient.dataResults.put(base1 + "/scn", "{\"scn\":\"9\",\"updateTime\":\"2026-12-29 08:59:59\"}");
        String base2 = jobPath("C1", "J2");
        zkClient.existsResults.put(base2 + "/alive", false);
        zkClient.dataResults.put(base2 + "/scn", "{\"scn\":\"8\",\"updateTime\":\"2026-12-29 09:00:00\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        ZooKeeperJobVO job = jobByName(clientByName(response, "C1"), "J1");
        assertEquals(Long.valueOf(1L), job.getScnStaleThresholdHours());
        assertEquals(Long.valueOf(3601L), job.getScnStaleDurationSeconds());
        assertEquals(Boolean.TRUE, job.getScnStale());
        ZooKeeperJobVO equal = jobByName(clientByName(response, "C1"), "J2");
        assertEquals(Long.valueOf(1L), equal.getScnStaleThresholdHours());
        assertEquals(Long.valueOf(3600L), equal.getScnStaleDurationSeconds());
        assertNull(equal.getScnStale());
    }

    @Test
    void shouldSkipZkPathsForInvalidClientOrJobSegments() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", "S1,..", "1"),
                        clientRow("bad/id", "S1", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        source("S1", "机构1", "源库1"),
                        source("..", "点机构", "点源")},
                null);
        givenQuietClient("C1");
        givenOnlineJob("C1", "S1");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Arrays.asList("客户端 C1 存在读取异常", "客户端 bad/id 存在读取异常"),
                response.getWarnings());
        ZooKeeperClientVO c1 = clientByName(response, "C1");
        ZooKeeperJobVO validJob = jobByName(c1, "S1");
        assertEquals(Boolean.TRUE, validJob.getRunning());
        assertEquals("200", validJob.getStatusCode());
        assertEquals("任务运行中", validJob.getStatusMessage());
        assertEquals("OK", validJob.getReadStatus());
        assertTrue(validJob.getWarnings().isEmpty());
        assertEquals("机构1", validJob.getDisplayName());

        ZooKeeperJobVO invalidJob = jobByName(c1, "..");
        assertNull(invalidJob.getRunning());
        assertEquals("--", invalidJob.getStatusCode());
        assertEquals("状态获取失败", invalidJob.getStatusMessage());
        assertEquals(Collections.singletonList(
                "任务路径无效，未访问节点：节点路径=" + jobPath("C1", "..")), invalidJob.getWarnings());
        assertEquals("ERROR", invalidJob.getReadStatus());
        assertEquals("点机构", invalidJob.getDisplayName());

        ZooKeeperClientVO badClient = clientByName(response, "bad/id");
        assertNull(badClient.getOnline());
        assertEquals("--", badClient.getStatusCode());
        assertEquals("状态未知", badClient.getStatusMessage());
        assertEquals("ERROR", badClient.getReadStatus());
        assertEquals(Collections.singletonList(
                "客户端路径无效，未访问节点：节点路径=" + clientPath("bad/id")), badClient.getWarnings());
        ZooKeeperJobVO badClientJob = jobByName(badClient, "S1");
        assertNull(badClientJob.getRunning());
        assertEquals("--", badClientJob.getStatusCode());
        assertEquals("状态获取失败", badClientJob.getStatusMessage());
        assertEquals(Collections.singletonList(
                "任务路径无效，未访问节点：节点路径=" + jobPath("bad/id", "S1")), badClientJob.getWarnings());
        assertEquals("ERROR", badClientJob.getReadStatus());
        assertEquals("机构1", badClientJob.getDisplayName());

        assertTrue(zkClient.existsCalls.contains(clientPath("C1")));
        assertTrue(zkClient.existsCalls.contains(clientPath("C1") + "/alive"));
        assertTrue(zkClient.existsCalls.contains(clientPath("C1") + "/jobs/S1/alive"));
        for (String path : zkClient.existsCalls) {
            assertFalse(path.startsWith(clientPath("bad/id")), path);
            assertFalse(path.contains("/jobs/.."), path);
        }
        for (String path : zkClient.dataCalls) {
            assertFalse(path.startsWith(clientPath("bad/id")), path);
            assertFalse(path.contains("/jobs/.."), path);
        }
        List<SourceTaskInput> inputs = captureSchedulerInputs(2);
        assertEquals("..", inputs.get(0).getDataSourceId());
        assertEquals("S1", inputs.get(1).getDataSourceId());
    }

    @Test
    void shouldShareSingleSourceResultAcrossJobsAndFallbackToPendingWhenNull() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", "S1,S2", "1"),
                        clientRow("C2", "S1", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        source("S1", "机构1", "源库1"),
                        source("S2", "机构2", "源库2")},
                null);
        givenQuietClient("C1");
        givenQuietClient("C2");
        when(scheduler.getOrSchedule(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            SourceTaskInput input = invocation.getArgument(0);
            if ("S1".equals(input.getDataSourceId())) {
                return SourceModificationResult.success("2026-12-29 01:00:00", "2026-12-29 01:00:05");
            }
            return null;
        });

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        ZooKeeperClientVO c1 = clientByName(response, "C1");
        ZooKeeperClientVO c2 = clientByName(response, "C2");
        ZooKeeperJobVO c1s1 = jobByName(c1, "S1");
        ZooKeeperJobVO c1s2 = jobByName(c1, "S2");
        ZooKeeperJobVO c2s1 = jobByName(c2, "S1");

        SourceModificationVO s1Result = c1s1.getSourceModification();
        assertEquals("SUCCESS", s1Result.getStatus());
        assertEquals("2026-12-29 01:00:00", s1Result.getLatestModifiedTime());
        assertEquals("2026-12-29 01:00:05", s1Result.getQueryEndedAt());
        assertNull(s1Result.getFailedAt());
        assertNull(s1Result.getReason());
        assertTrue(s1Result.getErrors().isEmpty());
        assertSame(s1Result, c2s1.getSourceModification());

        SourceModificationVO s2Result = c1s2.getSourceModification();
        assertEquals("PENDING", s2Result.getStatus());
        assertNull(s2Result.getLatestModifiedTime());
        assertNull(s2Result.getQueryEndedAt());
        assertNull(s2Result.getFailedAt());
        assertNull(s2Result.getReason());
        assertTrue(s2Result.getErrors().isEmpty());

        List<SourceTaskInput> inputs = captureSchedulerInputs(2);
        assertEquals("S1", inputBySource(inputs, "S1").getDataSourceId());
        assertEquals("S2", inputBySource(inputs, "S2").getDataSourceId());
    }

    @Test
    void shouldPreserveRawDiagnosticsAndConnectionConfig() throws Exception {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", "S1", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        sourceRow("S1", "1", "SOURCE", "源库1", "机构1", "ORACLE",
                                "10.0.0.1", "1521", "orcl", "user1", "secret-password"),
                        target("T1")},
                new ConfigSnapshot.SubscribeRow[]{
                        sub("SUB1", "1", "S1", "T1", "S1.HIS.A")});
        zkClient.existsResults.put(clientPath("C1"), true);
        zkClient.existsResults.put(clientPath("C1") + "/alive", true);
        zkClient.dataResults.put(clientPath("C1") + "/alive",
                "{\"pid\":\"4321\",\"instanceId\":\"inst-1\",\"startTime\":\"2026-12-29 08:00:00\"}");
        zkClient.dataResults.put(clientPath("C1") + "/ip", "{\"ip\":\"10.0.0.7\"}");
        String rawDetail = "第一行\njava.lang.RuntimeException: 原始错误\n\tat com.example.A.b(A.java:1)";
        zkClient.dataResults.put(clientPath("C1") + "/status",
                "{\"code\":\"500\",\"description\":\"原始状态\",\"detailInfo\":\"第一行\\njava.lang.RuntimeException: 原始错误\\n\\tat com.example.A.b(A.java:1)\",\"updateTime\":\"2026-12-29 09:00:00\"}");
        zkClient.existsResults.put(jobPath("C1", "S1") + "/alive", true);
        zkClient.dataResults.put(jobPath("C1", "S1") + "/status",
                "{\"code\":\"502\",\"description\":\"任务原始描述\",\"detailInfo\":\"任务详情\"}");
        zkClient.dataResults.put(jobPath("C1", "S1") + "/scn",
                "{\"scn\":\"900\",\"updateTime\":\"2026-12-29 09:30:00\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals(rawDetail, client.getDetailInfo());
        assertEquals("原始状态", client.getStatusMessage());
        assertEquals("4321", client.getPid());
        ZooKeeperJobVO job = jobByName(client, "S1");
        assertEquals("任务原始描述", job.getStatusMessage());
        assertEquals("任务详情", job.getDetailInfo());

        List<SourceTaskInput> inputs = captureSchedulerInputs(1);
        assertEquals("10.0.0.1", inputs.get(0).getHost());
        assertEquals("secret-password", inputs.get(0).getPassword());

        String json = new ObjectMapper().writeValueAsString(response);
        assertTrue(json.contains("原始错误"));
        assertTrue(json.contains("任务原始描述"));
        assertFalse(json.contains("secret-password"));
    }

    @Test
    void shouldExposeRawDescriptionsForAllEnabledCandidatesIndependentOfFilter() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", null, "1", "描述1"),
                        clientRow("C2", null, "1", null),
                        clientRow("C3", null, "0", "停用描述")},
                null, null);
        zkClient.existsResults.put(clientPath("C1"), true);
        zkClient.existsResults.put(clientPath("C1") + "/alive", false);

        ZooKeeperClientMonitorResponse response = service.getClients(Collections.singletonList("C1"));

        assertEquals(Arrays.asList("C1", "C2"), response.getClientOptions());
        assertEquals(Collections.singletonList("C1"), response.getAppliedClientIds());
        assertFalse(response.getSelectionReset());
        assertEquals("描述1", response.getClientDescriptions().get("C1"));
        assertTrue(response.getClientDescriptions().containsKey("C2"));
        assertNull(response.getClientDescriptions().get("C2"));
        assertFalse(response.getClientDescriptions().containsKey("C3"));
        assertEquals(1, response.getClients().size());
        assertEquals("C1", response.getClients().get(0).getClientName());
        assertEquals(Arrays.asList(clientPath("C1"), clientPath("C1") + "/alive"), zkClient.existsCalls);
        for (String path : zkClient.dataCalls) {
            assertFalse(path.startsWith(clientPath("C2")), path);
        }
        verifyNoInteractions(scheduler);
    }

    @Test
    void shouldKeepZeroTaskProbeCardWhenRootAbsent() {
        givenSnapshot(new ConfigSnapshot.ClientRow[]{clientRow("C1", null, "1")}, null, null);

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals(Boolean.FALSE, client.getOnline());
        assertTrue(client.getJobs().isEmpty());
        assertEquals("OK", client.getReadStatus());
        assertEquals(Collections.singletonList(clientPath("C1")), zkClient.existsCalls);
        assertTrue(zkClient.dataCalls.isEmpty());
        verifyNoInteractions(scheduler);
    }

    private static final class SessionExpiredException extends RuntimeException {
        SessionExpiredException(String message) {
            super(message);
        }
    }

    private static final class OperationTimeoutException extends RuntimeException {
        OperationTimeoutException(String message) {
            super(message);
        }
    }

    private static final class FakeZooKeeperClient extends ZooKeeperReadOnlyClient {
        final Map<String, Object> existsResults = new HashMap<>();
        final Map<String, Object> dataResults = new HashMap<>();
        final List<String> existsCalls = new ArrayList<>();
        final List<String> dataCalls = new ArrayList<>();
        boolean connected = true;
        boolean disconnectAfterFirstCheck;
        RuntimeException connectError;
        int isConnectedCalls;

        FakeZooKeeperClient() {
            super(null, new ZooKeeperConfig());
        }

        @Override
        public boolean nodeExists(String path) throws Exception {
            existsCalls.add(path);
            Object value = existsResults.get(path);
            if (value instanceof Exception) {
                throw (Exception) value;
            }
            return Boolean.TRUE.equals(value);
        }

        @Override
        public String getNodeDataAsString(String path) throws Exception {
            dataCalls.add(path);
            Object value = dataResults.get(path);
            if (value instanceof Exception) {
                throw (Exception) value;
            }
            return value == null ? null : String.valueOf(value);
        }

        @Override
        public boolean isConnected() {
            isConnectedCalls++;
            if (connectError != null) {
                throw connectError;
            }
            boolean current = connected;
            if (disconnectAfterFirstCheck && isConnectedCalls == 1) {
                connected = false;
            }
            return current;
        }
    }
}
