package com.bsoft.cdcconfig.monitor.zookeeper.service;

import com.bsoft.cdcconfig.monitor.zookeeper.client.ZooKeeperReadOnlyClient;
import com.fasterxml.jackson.databind.ObjectMapper;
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
        zkClient.dataResults.put(base, "{\"dataSourceOrg\":\"机构A\"}");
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
        assertEquals("/bsoft-cdc/clients/C2/jobs/S1", c2.getJobs().get(0).getJobPath());
        assertEquals("源库2", c2.getJobs().get(1).getDisplayName());
        assertEquals("PENDING", c2.getJobs().get(0).getSourceModification().getStatus());
        assertEquals("PENDING", c2.getJobs().get(1).getSourceModification().getStatus());

        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C1/alive"));
        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C2/alive"));
        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C2/jobs/S1/alive"));
        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C2/jobs/S2/alive"));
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
        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C1/alive"));
        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C2/alive"));
        assertFalse(zkClient.existsCalls.contains("/bsoft-cdc/clients/C3/alive"));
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
    void shouldMarkZkUnavailableWhenDisconnectedAndSkipAllZkReads() {
        givenSingleClientWithSubscription();
        zkClient.connected = false;

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Arrays.asList("ZooKeeper 不可用", "客户端 C1 存在读取异常"), response.getWarnings());
        assertEquals(FIXED_TIME, response.getRefreshedAt());
        assertEquals("/bsoft-cdc/clients", response.getSource());
        assertEquals(1, zkClient.isConnectedCalls);
        assertTrue(zkClient.existsCalls.isEmpty());
        assertTrue(zkClient.dataCalls.isEmpty());

        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals("--", client.getStatusCode());
        assertEquals("状态未知", client.getStatusMessage());
        assertEquals("--", client.getPid());
        assertEquals("--", client.getInstanceId());
        assertEquals("--", client.getStartTime());
        assertEquals("ERROR", client.getReadStatus());
        assertEquals(Collections.singletonList("client alive 检查失败"), client.getWarnings());

        ZooKeeperJobVO job = jobByName(client, "S1");
        assertNull(job.getRunning());
        assertEquals("--", job.getStatusCode());
        assertEquals("状态未知", job.getStatusMessage());
        assertEquals("ERROR", job.getReadStatus());
        assertEquals(Collections.singletonList("job alive 检查失败"), job.getWarnings());
        assertEquals("机构1", job.getDisplayName());
        assertEquals(Long.valueOf(24L), job.getScnStaleThresholdHours());
        assertEquals("PENDING", job.getSourceModification().getStatus());

        List<SourceTaskInput> inputs = captureSchedulerInputs(1);
        assertEquals("S1", inputs.get(0).getDataSourceId());
        assertEquals(1, inputs.get(0).getSubscriptions().size());
        assertEquals("SUB1", inputs.get(0).getSubscriptions().get(0).getSubscriptionId());
    }

    @Test
    void shouldTreatIsConnectedExceptionAsUnavailable() {
        givenSingleClientWithSubscription();
        zkClient.connectError = new RuntimeException("secret connect failure");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertTrue(response.getWarnings().contains("ZooKeeper 不可用"));
        for (String warning : response.getWarnings()) {
            assertFalse(warning.contains("secret"));
        }
        assertEquals(1, zkClient.isConnectedCalls);
        assertTrue(zkClient.existsCalls.isEmpty());
        assertTrue(zkClient.dataCalls.isEmpty());
        assertNull(clientByName(response, "C1").getOnline());
    }

    @Test
    void shouldStopProbingWhenGlobalKeeperConnectionLossDetected() {
        givenSingleClientWithSubscription();
        zkClient.existsResults.put(clientPath("C1") + "/alive", new KeeperException.ConnectionLossException());

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertTrue(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Arrays.asList("ZooKeeper 不可用", "客户端 C1 存在读取异常"), response.getWarnings());
        assertEquals(Collections.singletonList(clientPath("C1") + "/alive"), zkClient.existsCalls);
        assertTrue(zkClient.dataCalls.isEmpty());

        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals("--", client.getStatusCode());
        assertEquals("状态未知", client.getStatusMessage());
        assertEquals("ERROR", client.getReadStatus());
        assertEquals(Collections.singletonList("client alive 检查失败"), client.getWarnings());

        ZooKeeperJobVO job = jobByName(client, "S1");
        assertNull(job.getRunning());
        assertEquals("--", job.getStatusCode());
        assertEquals("状态未知", job.getStatusMessage());
        assertEquals("ERROR", job.getReadStatus());
        assertEquals(Collections.singletonList("job alive 检查失败"), job.getWarnings());
        captureSchedulerInputs(1);
    }

    @Test
    void shouldDetectGlobalFailureBySessionExpiredAndOperationTimeoutClassNames() {
        ConfigSnapshot snapshot = new ConfigSnapshot(
                Collections.singletonList(clientRow("C1", null, "1")),
                Collections.<ConfigSnapshot.DataSourceRow>emptyList(),
                Collections.<ConfigSnapshot.SubscribeRow>emptyList());
        List<Throwable> errors = Arrays.asList(
                new RuntimeException(new SessionExpiredException("secret session")),
                new OperationTimeoutException("secret operation"));
        for (Throwable error : errors) {
            ConfigSnapshotReader reader = mock(ConfigSnapshotReader.class);
            when(reader.read()).thenReturn(snapshot);
            SourceModificationScheduler localScheduler = mock(SourceModificationScheduler.class);
            FakeZooKeeperClient localZk = new FakeZooKeeperClient();
            localZk.existsResults.put(clientPath("C1") + "/alive", error);
            ZooKeeperMonitorServiceImpl localService = new ZooKeeperMonitorServiceImpl(
                    localZk, parser, monitorConfig, reader, localScheduler, () -> FIXED_NOW);

            ZooKeeperClientMonitorResponse response = localService.getClients();

            assertTrue(response.getZkUnavailable());
            assertTrue(response.getPartialFailure());
            assertTrue(response.getWarnings().contains("ZooKeeper 不可用"));
            assertEquals(1, localZk.existsCalls.size());
            assertTrue(localZk.dataCalls.isEmpty());
            for (String warning : response.getWarnings()) {
                assertFalse(warning.contains("secret"));
            }
            verifyNoInteractions(localScheduler);
        }
    }

    @Test
    void shouldNotTreatLocalClientAliveReadErrorAsGlobalOutage() {
        givenSingleClientWithSubscription();
        givenQuietClient("C1");
        zkClient.existsResults.put(clientPath("C1") + "/alive", new RuntimeException("local alive SECRET"));
        givenOnlineJob("C1", "S1");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());
        assertFalse(zkClient.dataCalls.contains(clientPath("C1") + "/alive"));

        ZooKeeperClientVO client = clientByName(response, "C1");
        assertNull(client.getOnline());
        assertEquals("10.0.0.9", client.getIp());
        assertEquals("--", client.getStatusCode());
        assertEquals("状态未知", client.getStatusMessage());
        assertEquals("detail", client.getDetailInfo());
        assertEquals("2026-12-29 09:00:00", client.getUpdateTime());
        assertEquals("--", client.getPid());
        assertEquals("--", client.getInstanceId());
        assertEquals("--", client.getStartTime());
        assertEquals("ERROR", client.getReadStatus());
        assertEquals(Collections.singletonList("client alive 检查失败"), client.getWarnings());

        ZooKeeperJobVO job = jobByName(client, "S1");
        assertEquals(Boolean.TRUE, job.getRunning());
        assertEquals("200", job.getStatusCode());
        assertEquals("任务运行中", job.getStatusMessage());
        assertEquals("job detail", job.getDetailInfo());
        assertEquals("机构A", job.getDisplayName());
        assertEquals("12345", job.getScn());
        assertEquals("2026-12-29 09:50:00", job.getScnUpdateTime());
        assertNull(job.getScnStale());
        assertEquals(Long.valueOf(600L), job.getScnStaleDurationSeconds());
        assertEquals("OK", job.getReadStatus());
        assertTrue(job.getWarnings().isEmpty());
    }

    @Test
    void shouldReadOnlineClientFieldsAndPlaceholderEmptyAliveValues() {
        givenSnapshot(new ConfigSnapshot.ClientRow[]{clientRow("C1", null, "1")}, null, null);
        String base = clientPath("C1");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/ip", "{\"ip\":\"1.2.3.4\"}");
        zkClient.dataResults.put(base + "/status",
                "{\"code\":\"200\",\"description\":\"运行中\",\"detailInfo\":\"d\",\"updateTime\":\"2026-12-29 09:00:00\"}");
        zkClient.dataResults.put(base + "/alive", "{\"pid\":\"\",\"instanceId\":null,\"startTime\":\"ts\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals(Boolean.TRUE, client.getOnline());
        assertEquals("1.2.3.4", client.getIp());
        assertEquals("200", client.getStatusCode());
        assertEquals("运行中", client.getStatusMessage());
        assertEquals("d", client.getDetailInfo());
        assertEquals("2026-12-29 09:00:00", client.getUpdateTime());
        assertEquals("--", client.getPid());
        assertEquals("--", client.getInstanceId());
        assertEquals("ts", client.getStartTime());
        assertEquals("OK", client.getReadStatus());
        assertTrue(client.getWarnings().isEmpty());
    }

    @Test
    void shouldOverrideStatusAndPlaceholdersWhenClientOffline() {
        givenSnapshot(new ConfigSnapshot.ClientRow[]{clientRow("C1", null, "1")}, null, null);
        String base = clientPath("C1");
        zkClient.existsResults.put(base + "/alive", false);
        zkClient.dataResults.put(base + "/ip", "{\"ip\":\"2.3.4.5\"}");
        zkClient.dataResults.put(base + "/status",
                "{\"code\":\"500\",\"description\":\"错误\",\"detailInfo\":\"d\",\"updateTime\":\"2026-12-29 09:00:00\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals(Boolean.FALSE, client.getOnline());
        assertEquals("2.3.4.5", client.getIp());
        assertEquals("d", client.getDetailInfo());
        assertEquals("2026-12-29 09:00:00", client.getUpdateTime());
        assertEquals("--", client.getStatusCode());
        assertEquals("未运行", client.getStatusMessage());
        assertEquals("--", client.getPid());
        assertEquals("--", client.getInstanceId());
        assertEquals("--", client.getStartTime());
        assertEquals("OK", client.getReadStatus());
        assertTrue(client.getWarnings().isEmpty());
        assertFalse(zkClient.dataCalls.contains(base + "/alive"));
    }

    @Test
    void shouldReportClientNodeWarningsWithoutGlobalFailure() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C1", null, "1"),
                        clientRow("C2", null, "1")},
                null, null);
        String c1 = clientPath("C1");
        zkClient.existsResults.put(c1 + "/alive", true);
        zkClient.dataResults.put(c1 + "/alive", "bad-json");
        zkClient.dataResults.put(c1 + "/status", "bad-json");

        String c2 = clientPath("C2");
        zkClient.existsResults.put(c2 + "/alive", true);
        zkClient.dataResults.put(c2 + "/ip", new RuntimeException("ip secret"));
        zkClient.dataResults.put(c2 + "/status", new RuntimeException("status secret"));
        zkClient.dataResults.put(c2 + "/alive", new RuntimeException("alive secret"));

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Arrays.asList("客户端 C1 存在读取异常", "客户端 C2 存在读取异常"), response.getWarnings());

        ZooKeeperClientVO client1 = clientByName(response, "C1");
        assertEquals(Boolean.TRUE, client1.getOnline());
        assertEquals("PARTIAL", client1.getReadStatus());
        assertEquals(Arrays.asList("IP 节点不存在", "status 数据解析失败", "alive 数据解析失败"),
                client1.getWarnings());
        assertNull(client1.getIp());
        assertNull(client1.getStatusCode());
        assertNull(client1.getStatusMessage());
        assertNull(client1.getDetailInfo());
        assertEquals("--", client1.getPid());

        ZooKeeperClientVO client2 = clientByName(response, "C2");
        assertEquals(Boolean.TRUE, client2.getOnline());
        assertEquals("PARTIAL", client2.getReadStatus());
        assertEquals(Arrays.asList("IP 读取失败", "状态读取失败", "alive 数据读取失败"), client2.getWarnings());
    }

    @Test
    void shouldSetJobErrorStateWhenAliveCheckFailsLocally() {
        givenSingleClientWithSubscription();
        givenQuietClient("C1");
        givenOnlineJob("C1", "S1");
        zkClient.existsResults.put(jobPath("C1", "S1") + "/alive", new RuntimeException("job alive SECRET"));

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());

        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals("OK", client.getReadStatus());
        ZooKeeperJobVO job = jobByName(client, "S1");
        assertNull(job.getRunning());
        assertEquals("--", job.getStatusCode());
        assertEquals("状态未知", job.getStatusMessage());
        assertEquals("ERROR", job.getReadStatus());
        assertEquals(Collections.singletonList("job alive 检查失败"), job.getWarnings());
        assertEquals("job detail", job.getDetailInfo());
        assertEquals("机构A", job.getDisplayName());
        assertEquals("12345", job.getScn());
        assertEquals("2026-12-29 09:50:00", job.getScnUpdateTime());
        assertNull(job.getScnStale());
        assertNull(job.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), job.getScnStaleThresholdHours());
        captureSchedulerInputs(1);
    }

    @Test
    void shouldReportJobStatusMetadataAndScnFailuresAsWarnings() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", "S2,S3,S4,S5", "1")},
                new ConfigSnapshot.DataSourceRow[]{
                        source("S2", "机构S2", "源2"),
                        source("S3", "机构S3", "源3"),
                        source("S4", "机构S4", "源4"),
                        source("S5", "机构S5", "源5")},
                null);
        givenQuietClient("C1");
        for (String id : Arrays.asList("S2", "S3", "S4", "S5")) {
            String base = jobPath("C1", id);
            zkClient.existsResults.put(base + "/alive", true);
            zkClient.dataResults.put(base + "/status",
                    "{\"code\":\"200\",\"description\":\"ok\",\"detailInfo\":\"jd\"}");
            zkClient.dataResults.put(base, "{\"dataSourceOrg\":\"ZK-" + id + "\"}");
            zkClient.dataResults.put(base + "/scn",
                    "{\"scn\":\"123\",\"updateTime\":\"2026-12-29 09:59:00\"}");
        }
        zkClient.dataResults.put(jobPath("C1", "S2") + "/status", new RuntimeException("local status SECRET"));
        zkClient.dataResults.put(jobPath("C1", "S3"), new RuntimeException("local metadata SECRET"));
        zkClient.dataResults.put(jobPath("C1", "S4") + "/scn", new RuntimeException("local scn SECRET"));
        zkClient.dataResults.put(jobPath("C1", "S5") + "/scn", "{}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());
        ZooKeeperClientVO client = clientByName(response, "C1");

        ZooKeeperJobVO s2 = jobByName(client, "S2");
        assertEquals(Collections.singletonList("job status 读取失败"), s2.getWarnings());
        assertEquals("PARTIAL", s2.getReadStatus());
        assertEquals(Boolean.TRUE, s2.getRunning());
        assertNull(s2.getStatusCode());
        assertNull(s2.getStatusMessage());
        assertNull(s2.getDetailInfo());
        assertEquals("ZK-S2", s2.getDisplayName());
        assertEquals("123", s2.getScn());
        assertEquals("2026-12-29 09:59:00", s2.getScnUpdateTime());
        assertNull(s2.getScnStale());
        assertEquals(Long.valueOf(60L), s2.getScnStaleDurationSeconds());

        ZooKeeperJobVO s3 = jobByName(client, "S3");
        assertEquals(Collections.singletonList("job 元数据读取失败"), s3.getWarnings());
        assertEquals("PARTIAL", s3.getReadStatus());
        assertEquals("机构S3", s3.getDisplayName());
        assertEquals("200", s3.getStatusCode());
        assertEquals("ok", s3.getStatusMessage());
        assertEquals("jd", s3.getDetailInfo());
        assertEquals("123", s3.getScn());

        ZooKeeperJobVO s4 = jobByName(client, "S4");
        assertEquals(Collections.singletonList("SCN 读取失败"), s4.getWarnings());
        assertEquals("PARTIAL", s4.getReadStatus());
        assertNull(s4.getScn());
        assertNull(s4.getScnUpdateTime());
        assertNull(s4.getScnStale());
        assertNull(s4.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), s4.getScnStaleThresholdHours());
        assertEquals("200", s4.getStatusCode());

        ZooKeeperJobVO s5 = jobByName(client, "S5");
        assertTrue(s5.getWarnings().isEmpty());
        assertEquals("OK", s5.getReadStatus());
        assertNull(s5.getScn());
        assertNull(s5.getScnUpdateTime());
        assertNull(s5.getScnStale());
        assertNull(s5.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), s5.getScnStaleThresholdHours());
        assertEquals("200", s5.getStatusCode());
        assertEquals("ok", s5.getStatusMessage());
        assertEquals("jd", s5.getDetailInfo());

        List<SourceTaskInput> inputs = captureSchedulerInputs(4);
        for (SourceTaskInput input : inputs) {
            assertTrue(input.getSubscriptions().isEmpty());
        }
    }

    @Test
    void shouldPreserveRawClientAndJobDiagnosticsInResponse() throws Exception {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", "S1", "1")},
                new ConfigSnapshot.DataSourceRow[]{source("S1", "机构1", "源库1")},
                null);
        String rawPassword = "SecondTestPwd#2026";
        String rawHost = "10.20.30.40";
        String rawService = "PRODSVC";
        String rawTable = "SECRET_TABLE";
        String rawStackClass = "InternalWorker";
        String normalDiagnostic = "正常诊断：归档日志空间不足，请尽快处理。";
        String clientBase = clientPath("C1");
        zkClient.existsResults.put(clientBase + "/alive", true);
        zkClient.dataResults.put(clientBase + "/ip", "{\"ip\":\"10.0.0.9\"}");
        Map<String, String> clientStatus = new HashMap<>();
        clientStatus.put("code", "500");
        clientStatus.put("description", "连接失败 password=" + rawPassword
                + " jdbc:oracle:thin:@//" + rawHost + ":1521/" + rawService);
        clientStatus.put("updateTime", "2026-12-29 09:00:00");
        String clientDetail = "java.sql.SQLException: ORA-00257: archiver error\n"
                + "\tat com.bsoft.secret." + rawStackClass + ".run(InternalWorker.java:123)\n"
                + "连接串 jdbc:oracle:thin:@//" + rawHost + ":1521/" + rawService + "\n"
                + "执行 SQL: SELECT SECRET_COLUMN FROM " + rawTable
                + " WHERE PASSWORD='" + rawPassword + "'\n"
                + normalDiagnostic;
        clientStatus.put("detailInfo", clientDetail);
        ObjectMapper objectMapper = new ObjectMapper();
        zkClient.dataResults.put(clientBase + "/status", objectMapper.writeValueAsString(clientStatus));

        String jobBase = jobPath("C1", "S1");
        zkClient.existsResults.put(jobBase + "/alive", true);
        Map<String, String> jobStatus = new HashMap<>();
        jobStatus.put("code", "500");
        jobStatus.put("description", "任务连接失败 password=" + rawPassword
                + " jdbc:oracle:thin:@//" + rawHost + ":1521/" + rawService);
        String jobDetail = "java.sql.SQLException: ORA-00257: archiver error\n"
                + "\tat com.bsoft.secret." + rawStackClass + ".run(InternalWorker.java:456)\n"
                + normalDiagnostic;
        jobStatus.put("detailInfo", jobDetail);
        zkClient.dataResults.put(jobBase + "/status", objectMapper.writeValueAsString(jobStatus));
        zkClient.dataResults.put(jobBase, "{\"dataSourceOrg\":\"机构A\"}");
        zkClient.dataResults.put(jobBase + "/scn",
                "{\"scn\":\"12345\",\"updateTime\":\"2026-12-29 09:50:00\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();
        String serialized = objectMapper.writeValueAsString(response);

        assertTrue(serialized.contains("ORA-00257"));
        assertTrue(serialized.contains("InternalWorker.java"));
        assertTrue(serialized.contains(rawPassword));
        assertTrue(serialized.contains(rawHost));

        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals(clientDetail, client.getDetailInfo());
        assertEquals(clientStatus.get("description"), client.getStatusMessage());

        ZooKeeperJobVO job = jobByName(client, "S1");
        assertEquals(jobDetail, job.getDetailInfo());
        assertEquals(jobStatus.get("description"), job.getStatusMessage());
        assertEquals("12345", job.getScn());
    }

    @Test
    void shouldExposeRawDescriptionsForAllEnabledCandidatesIndependentOfFilter() {
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{
                        clientRow("C2", "S1", "1", " 院区 B <script>alert(1)</script> "),
                        clientRow("C1", "S1", "1", null),
                        clientRow("C3", "S1", "1", "   "),
                        clientRow("C1", "S2", "1", "重复启用行描述"),
                        clientRow("C4", "S1", "0", "停用行描述"),
                        clientRow("bad/id", "S1", "1", "特殊ID描述"),
                        clientRow(" ", "S1", "1", "空白ID描述")},
                new ConfigSnapshot.DataSourceRow[]{source("S1", "机构1", "源库1")},
                null);
        givenQuietClient("C2");
        zkClient.existsResults.put(clientPath("C2") + "/alive", false);

        ZooKeeperClientMonitorResponse response = service.getClients(Collections.singletonList("C2"));

        assertEquals(Collections.singletonList("C2"), response.getAppliedClientIds());
        assertTrue(response.getClientOptions().containsAll(Arrays.asList("C1", "C2", "C3", "bad/id")));
        assertEquals(4, response.getClientDescriptions().size());
        assertEquals(" 院区 B <script>alert(1)</script> ", response.getClientDescriptions().get("C2"));
        assertTrue(response.getClientDescriptions().containsKey("C1"));
        assertNull(response.getClientDescriptions().get("C1"));
        assertEquals("   ", response.getClientDescriptions().get("C3"));
        assertEquals("特殊ID描述", response.getClientDescriptions().get("bad/id"));
        assertFalse(response.getClientDescriptions().containsKey("C4"));
        assertFalse(response.getClientDescriptions().containsKey(" "));
    }

    @Test
    void shouldWarnOnCorruptJobNodesButKeepAliveOtherJobsAndAllowedEmptyScn() {
        String[] ids = {"S1", "S2", "S3", "S4", "S5", "S6"};
        List<ConfigSnapshot.DataSourceRow> sources = new ArrayList<>();
        for (String id : ids) {
            sources.add(source(id, "机构" + id, "源库" + id));
        }
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", String.join(",", ids), "1")},
                sources.toArray(new ConfigSnapshot.DataSourceRow[0]),
                null);
        givenQuietClient("C1");
        for (String id : ids) {
            String base = jobPath("C1", id);
            if ("S4".equals(id)) {
                zkClient.existsResults.put(base + "/alive", false);
            } else if ("S5".equals(id)) {
                zkClient.existsResults.put(base + "/alive", new RuntimeException("local alive SECRET"));
            } else {
                zkClient.existsResults.put(base + "/alive", true);
            }
            zkClient.dataResults.put(base + "/status",
                    "{\"code\":\"200\",\"description\":\"ok\",\"detailInfo\":\"jd\"}");
            zkClient.dataResults.put(base, "{\"dataSourceOrg\":\"ZK-" + id + "\"}");
            zkClient.dataResults.put(base + "/scn",
                    "{\"scn\":\"123\",\"updateTime\":\"2026-12-29 09:59:00\"}");
        }
        zkClient.dataResults.put(jobPath("C1", "S1") + "/status", "not-json");
        zkClient.dataResults.put(jobPath("C1", "S2"), "not-json");
        zkClient.dataResults.put(jobPath("C1", "S3") + "/scn", "not-json");
        zkClient.dataResults.put(jobPath("C1", "S4") + "/status",
                "{\"code\":\"9\",\"description\":\"离线历史\",\"detailInfo\":\"离线详情\"}");
        zkClient.dataResults.put(jobPath("C1", "S4") + "/scn",
                "{\"scn\":\"456\",\"updateTime\":\"2026-12-01 00:00:00\"}");
        zkClient.dataResults.put(jobPath("C1", "S5") + "/status",
                "{\"code\":\"200\",\"description\":\"未知历史\",\"detailInfo\":\"jd\"}");
        zkClient.dataResults.put(jobPath("C1", "S5") + "/scn",
                "{\"scn\":\"789\",\"updateTime\":\"2026-12-01 00:00:00\"}");
        zkClient.dataResults.put(jobPath("C1", "S6") + "/scn", "   ");

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Collections.singletonList("客户端 C1 存在读取异常"), response.getWarnings());
        assertEquals(1, response.getWarnings().size());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals("OK", client.getReadStatus());

        ZooKeeperJobVO s1 = jobByName(client, "S1");
        assertEquals(Boolean.TRUE, s1.getRunning());
        assertEquals(Collections.singletonList("job status 数据解析失败"), s1.getWarnings());
        assertEquals("PARTIAL", s1.getReadStatus());
        assertNull(s1.getStatusCode());
        assertNull(s1.getStatusMessage());
        assertNull(s1.getDetailInfo());
        assertEquals("ZK-S1", s1.getDisplayName());
        assertEquals("123", s1.getScn());

        ZooKeeperJobVO s2 = jobByName(client, "S2");
        assertEquals(Boolean.TRUE, s2.getRunning());
        assertEquals(Collections.singletonList("job 元数据解析失败"), s2.getWarnings());
        assertEquals("PARTIAL", s2.getReadStatus());
        assertEquals("机构S2", s2.getDisplayName());
        assertEquals("200", s2.getStatusCode());
        assertEquals("ok", s2.getStatusMessage());
        assertEquals("jd", s2.getDetailInfo());

        ZooKeeperJobVO s3 = jobByName(client, "S3");
        assertEquals(Boolean.TRUE, s3.getRunning());
        assertEquals(Collections.singletonList("SCN 数据解析失败"), s3.getWarnings());
        assertEquals("PARTIAL", s3.getReadStatus());
        assertNull(s3.getScn());
        assertNull(s3.getScnUpdateTime());
        assertNull(s3.getScnStale());
        assertEquals("200", s3.getStatusCode());

        ZooKeeperJobVO s4 = jobByName(client, "S4");
        assertEquals(Boolean.FALSE, s4.getRunning());
        assertTrue(s4.getWarnings().isEmpty());
        assertEquals("OK", s4.getReadStatus());
        assertEquals("--", s4.getStatusCode());
        assertEquals("未运行", s4.getStatusMessage());
        assertEquals("离线详情", s4.getDetailInfo());
        assertEquals("456", s4.getScn());
        assertNull(s4.getScnStale());

        ZooKeeperJobVO s5 = jobByName(client, "S5");
        assertNull(s5.getRunning());
        assertEquals(Collections.singletonList("job alive 检查失败"), s5.getWarnings());
        assertEquals("ERROR", s5.getReadStatus());
        assertEquals("--", s5.getStatusCode());
        assertEquals("状态未知", s5.getStatusMessage());
        assertEquals("jd", s5.getDetailInfo());
        assertEquals("789", s5.getScn());
        assertNull(s5.getScnStale());

        ZooKeeperJobVO s6 = jobByName(client, "S6");
        assertEquals(Boolean.TRUE, s6.getRunning());
        assertTrue(s6.getWarnings().isEmpty());
        assertEquals("OK", s6.getReadStatus());
        assertNull(s6.getScn());
        assertNull(s6.getScnUpdateTime());
        assertNull(s6.getScnStale());
    }

    @Test
    void shouldRequireStrictCalendarForScnTimeWithoutAffectingOnlineState() {
        List<String> ids = Arrays.asList("JBAD1", "JBAD2", "JBAD3", "JLEAP");
        List<ConfigSnapshot.DataSourceRow> sources = new ArrayList<>();
        for (String id : ids) {
            sources.add(source(id, "机构" + id, "源库" + id));
        }
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", String.join(",", ids), "1")},
                sources.toArray(new ConfigSnapshot.DataSourceRow[0]),
                null);
        givenQuietClient("C1");
        for (String id : ids) {
            String base = jobPath("C1", id);
            zkClient.existsResults.put(base + "/alive", true);
            zkClient.dataResults.put(base + "/status",
                    "{\"code\":\"1\",\"description\":\"d\",\"detailInfo\":\"jd\"}");
            zkClient.dataResults.put(base, "{\"dataSourceOrg\":\"ZK-" + id + "\"}");
            String updateTime;
            if ("JBAD1".equals(id)) {
                updateTime = "2025-02-29 10:00:00";
            } else if ("JBAD2".equals(id)) {
                updateTime = "2026-12-29 24:00:00";
            } else if ("JBAD3".equals(id)) {
                updateTime = "2026-12-29 23:59:60";
            } else {
                updateTime = "2024-02-29 10:00:00";
            }
            zkClient.dataResults.put(base + "/scn",
                    "{\"scn\":\"9\",\"updateTime\":\"" + updateTime + "\"}");
        }

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertFalse(response.getPartialFailure());
        assertTrue(response.getWarnings().isEmpty());
        ZooKeeperClientVO client = clientByName(response, "C1");
        assertEquals("OK", client.getReadStatus());

        for (String id : Arrays.asList("JBAD1", "JBAD2", "JBAD3")) {
            ZooKeeperJobVO job = jobByName(client, id);
            assertEquals(Boolean.TRUE, job.getRunning(), id);
            assertEquals("OK", job.getReadStatus(), id);
            assertTrue(job.getWarnings().isEmpty(), id);
            assertEquals("9", job.getScn(), id);
            assertNull(job.getScnStale(), id);
            assertNull(job.getScnStaleDurationSeconds(), id);
        }
        ZooKeeperJobVO leap = jobByName(client, "JLEAP");
        assertEquals(Boolean.TRUE, leap.getRunning());
        assertEquals("OK", leap.getReadStatus());
        assertTrue(leap.getWarnings().isEmpty());
        assertEquals("2024-02-29 10:00:00", leap.getScnUpdateTime());
        assertEquals(Boolean.TRUE, leap.getScnStale());
        assertNotNull(leap.getScnStaleDurationSeconds());
        assertTrue(leap.getScnStaleDurationSeconds() > 86400L);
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

        ZooKeeperClientMonitorResponse response = service.getClients();

        assertFalse(response.getZkUnavailable());
        assertTrue(response.getPartialFailure());
        assertEquals(Arrays.asList("客户端 C1 存在读取异常", "客户端 bad/id 存在读取异常"),
                response.getWarnings());
        assertEquals(Arrays.asList("C1", "bad/id"), response.getClientOptions());
        assertEquals(2, response.getClients().size());

        ZooKeeperClientVO c1 = clientByName(response, "C1");
        assertEquals("OK", c1.getReadStatus());
        assertEquals(Arrays.asList("..", "S1"), Arrays.asList(
                c1.getJobs().get(0).getJobName(), c1.getJobs().get(1).getJobName()));
        ZooKeeperJobVO invalidJob = jobByName(c1, "..");
        assertEquals(Collections.singletonList("任务路径无效"), invalidJob.getWarnings());
        assertNull(invalidJob.getRunning());
        assertEquals("--", invalidJob.getStatusCode());
        assertEquals("状态未知", invalidJob.getStatusMessage());
        assertEquals("ERROR", invalidJob.getReadStatus());
        assertEquals("点机构", invalidJob.getDisplayName());
        ZooKeeperJobVO validJob = jobByName(c1, "S1");
        assertEquals(Boolean.FALSE, validJob.getRunning());
        assertEquals("--", validJob.getStatusCode());
        assertEquals("未运行", validJob.getStatusMessage());
        assertEquals("OK", validJob.getReadStatus());
        assertTrue(validJob.getWarnings().isEmpty());
        assertEquals("机构1", validJob.getDisplayName());

        ZooKeeperClientVO badClient = clientByName(response, "bad/id");
        assertEquals("ERROR", badClient.getReadStatus());
        assertEquals(Collections.singletonList("客户端路径无效"), badClient.getWarnings());
        assertNull(badClient.getOnline());
        assertEquals("--", badClient.getStatusCode());
        assertEquals("状态未知", badClient.getStatusMessage());
        assertEquals("--", badClient.getPid());
        assertEquals("--", badClient.getInstanceId());
        assertEquals("--", badClient.getStartTime());
        ZooKeeperJobVO badClientJob = jobByName(badClient, "S1");
        assertEquals(Collections.singletonList("job alive 检查失败"), badClientJob.getWarnings());
        assertNull(badClientJob.getRunning());
        assertEquals("--", badClientJob.getStatusCode());
        assertEquals("状态未知", badClientJob.getStatusMessage());
        assertEquals("ERROR", badClientJob.getReadStatus());
        assertEquals("机构1", badClientJob.getDisplayName());

        assertEquals(2, zkClient.existsCalls.size());
        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C1/alive"));
        assertTrue(zkClient.existsCalls.contains("/bsoft-cdc/clients/C1/jobs/S1/alive"));
        for (String path : zkClient.existsCalls) {
            assertFalse(path.contains("bad/id"), path);
            assertFalse(path.contains("/jobs/.."), path);
        }
        for (String path : zkClient.dataCalls) {
            assertFalse(path.contains("bad/id"), path);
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
    void shouldEvaluateScnStaleBoundaries() {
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
            zkClient.dataResults.put(base, "{\"dataSourceOrg\":\"ZK-" + id + "\"}");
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
        assertEquals(Arrays.asList("J24", "J24P", "JEMPTY", "JFUTURE", "JINVALID", "JOFFLINE", "JUNKNOWN"),
                Arrays.asList(
                        client.getJobs().get(0).getJobName(),
                        client.getJobs().get(1).getJobName(),
                        client.getJobs().get(2).getJobName(),
                        client.getJobs().get(3).getJobName(),
                        client.getJobs().get(4).getJobName(),
                        client.getJobs().get(5).getJobName(),
                        client.getJobs().get(6).getJobName()));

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
        assertEquals(Long.valueOf(24L), j24p.getScnStaleThresholdHours());

        ZooKeeperJobVO jFuture = jobByName(client, "JFUTURE");
        assertNull(jFuture.getScnStale());
        assertEquals(Long.valueOf(-1L), jFuture.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), jFuture.getScnStaleThresholdHours());

        ZooKeeperJobVO jInvalid = jobByName(client, "JINVALID");
        assertEquals("4", jInvalid.getScn());
        assertEquals("bad", jInvalid.getScnUpdateTime());
        assertNull(jInvalid.getScnStale());
        assertNull(jInvalid.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), jInvalid.getScnStaleThresholdHours());
        assertEquals("OK", jInvalid.getReadStatus());

        ZooKeeperJobVO jEmpty = jobByName(client, "JEMPTY");
        assertEquals(Boolean.TRUE, jEmpty.getRunning());
        assertNull(jEmpty.getScn());
        assertNull(jEmpty.getScnUpdateTime());
        assertNull(jEmpty.getScnStale());
        assertNull(jEmpty.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), jEmpty.getScnStaleThresholdHours());
        assertEquals("OK", jEmpty.getReadStatus());

        ZooKeeperJobVO jOffline = jobByName(client, "JOFFLINE");
        assertEquals(Boolean.FALSE, jOffline.getRunning());
        assertEquals("--", jOffline.getStatusCode());
        assertEquals("未运行", jOffline.getStatusMessage());
        assertEquals("离线详情", jOffline.getDetailInfo());
        assertEquals("6", jOffline.getScn());
        assertEquals("2026-12-01 00:00:00", jOffline.getScnUpdateTime());
        assertNull(jOffline.getScnStale());
        assertNull(jOffline.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), jOffline.getScnStaleThresholdHours());
        assertEquals("OK", jOffline.getReadStatus());
        assertTrue(jOffline.getWarnings().isEmpty());
        assertEquals("ZK-JOFFLINE", jOffline.getDisplayName());

        ZooKeeperJobVO jUnknown = jobByName(client, "JUNKNOWN");
        assertNull(jUnknown.getRunning());
        assertEquals("--", jUnknown.getStatusCode());
        assertEquals("状态未知", jUnknown.getStatusMessage());
        assertEquals("jd", jUnknown.getDetailInfo());
        assertEquals(Collections.singletonList("job alive 检查失败"), jUnknown.getWarnings());
        assertEquals("ERROR", jUnknown.getReadStatus());
        assertEquals("7", jUnknown.getScn());
        assertNull(jUnknown.getScnStale());
        assertNull(jUnknown.getScnStaleDurationSeconds());
        assertEquals(Long.valueOf(24L), jUnknown.getScnStaleThresholdHours());
    }

    @Test
    void shouldUseConfiguredScnStaleThreshold() {
        monitorConfig.setScnStaleThresholdHours(1);
        givenSnapshot(
                new ConfigSnapshot.ClientRow[]{clientRow("C1", "J1", "1")},
                new ConfigSnapshot.DataSourceRow[]{source("J1", "机构1", "源库1")},
                null);
        givenQuietClient("C1");
        String base = jobPath("C1", "J1");
        zkClient.existsResults.put(base + "/alive", true);
        zkClient.dataResults.put(base + "/status", "{\"code\":\"1\",\"description\":\"d\"}");
        zkClient.dataResults.put(base, "{}");
        zkClient.dataResults.put(base + "/scn", "{\"scn\":\"9\",\"updateTime\":\"2026-12-29 08:59:59\"}");

        ZooKeeperClientMonitorResponse response = service.getClients();

        ZooKeeperJobVO job = jobByName(clientByName(response, "C1"), "J1");
        assertEquals(Long.valueOf(1L), job.getScnStaleThresholdHours());
        assertEquals(Long.valueOf(3601L), job.getScnStaleDurationSeconds());
        assertEquals(Boolean.TRUE, job.getScnStale());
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
            return connected;
        }
    }
}
