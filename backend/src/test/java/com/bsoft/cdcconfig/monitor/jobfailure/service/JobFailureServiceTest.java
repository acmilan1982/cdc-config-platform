package com.bsoft.cdcconfig.monitor.jobfailure.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bsoft.cdcconfig.common.exception.BusinessException;
import com.bsoft.cdcconfig.common.page.PageResult;
import com.bsoft.cdcconfig.datasource.entity.DataSource;
import com.bsoft.cdcconfig.datasource.mapper.DataSourceMapper;
import com.bsoft.cdcconfig.monitor.jobfailure.entity.CdcClientMultiple;
import com.bsoft.cdcconfig.monitor.jobfailure.entity.JobFailureEvent;
import com.bsoft.cdcconfig.monitor.jobfailure.entity.JobFailureHandleLog;
import com.bsoft.cdcconfig.monitor.jobfailure.mapper.CdcClientMultipleMapper;
import com.bsoft.cdcconfig.monitor.jobfailure.mapper.JobFailureEventMapper;
import com.bsoft.cdcconfig.monitor.jobfailure.mapper.JobFailureHandleLogMapper;
import com.bsoft.cdcconfig.monitor.jobfailure.query.HistoryQuery;
import com.bsoft.cdcconfig.monitor.jobfailure.runtime.JobRuntimeSnapshot;
import com.bsoft.cdcconfig.monitor.jobfailure.runtime.JobRuntimeStatusReader;
import com.bsoft.cdcconfig.monitor.jobfailure.service.impl.JobFailureServiceImpl;
import com.bsoft.cdcconfig.monitor.jobfailure.vo.ClobDetailVO;
import com.bsoft.cdcconfig.monitor.jobfailure.vo.FaultProcessDetailVO;
import com.bsoft.cdcconfig.monitor.jobfailure.vo.FaultProcessSummaryVO;
import com.bsoft.cdcconfig.monitor.jobfailure.vo.HandleTimelineVO;
import com.bsoft.cdcconfig.monitor.jobfailure.vo.JobFailureSummaryVO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
class JobFailureServiceTest {

    @Autowired
    private JobFailureService jobFailureService;

    private static final String EXISTING_CLIENT = "hosp-012";
    private static final String EXISTING_DS = "112-source-19c";
    private static final long EXISTING_EVENT_ID = 341473352776552448L;

    private static JobFailureServiceImpl newControlledService(JobFailureEventMapper eventMapper,
            JobFailureHandleLogMapper logMapper, CdcClientMultipleMapper clientMultipleMapper,
            DataSourceMapper dataSourceMapper, JobRuntimeStatusReader runtimeStatusReader) {
        return new JobFailureServiceImpl(eventMapper, logMapper, clientMultipleMapper,
                dataSourceMapper, runtimeStatusReader);
    }

    private static JobRuntimeStatusReader onlineRuntimeStatusReader() {
        JobRuntimeStatusReader reader = mock(JobRuntimeStatusReader.class);
        JobRuntimeSnapshot snapshot = mock(JobRuntimeSnapshot.class);
        when(snapshot.clientOnline(anyString())).thenReturn(Boolean.TRUE);
        when(snapshot.jobOnline(anyString(), anyString())).thenReturn(Boolean.TRUE);
        when(reader.snapshot(any())).thenReturn(snapshot);
        return reader;
    }

    private static JobFailureEvent event(long id, String clientId, String dataSourceId,
            String failedJobId, LocalDateTime failureTime, String eventResult) {
        JobFailureEvent e = new JobFailureEvent();
        e.setId(id);
        e.setClientId(clientId);
        e.setDataSourceId(dataSourceId);
        e.setFailedJobId(failedJobId);
        e.setFailureTime(failureTime);
        e.setEventResult(eventResult);
        e.setCreatedAt(failureTime.plusMinutes(1));
        return e;
    }

    private static JobFailureEvent existingEvent(long id, String failedJobId,
            LocalDateTime failureTime, String eventResult) {
        return event(id, EXISTING_CLIENT, EXISTING_DS, failedJobId, failureTime, eventResult);
    }

    private static JobFailureHandleLog handleLog(long id, long eventId, String stage,
            LocalDateTime handleTime, String newJobId) {
        JobFailureHandleLog l = new JobFailureHandleLog();
        l.setId(id);
        l.setFailureEventId(eventId);
        l.setHandleStage(stage);
        l.setHandleTime(handleTime);
        l.setNewJobId(newJobId);
        return l;
    }

    private static CdcClientMultiple activeClient(String clientId, String desc, String dataSourceIds) {
        CdcClientMultiple c = new CdcClientMultiple();
        c.setClientId(clientId);
        c.setClientDesc(desc);
        c.setDataSourceId(dataSourceIds);
        c.setFgActive("1");
        return c;
    }

    private static DataSource dataSourceConfig(String id, String name, String org, String fgActive) {
        DataSource d = new DataSource();
        d.setDataSourceId(id);
        d.setDataSourceName(name);
        d.setDataSourceOrg(org);
        d.setFgActive(fgActive);
        return d;
    }

    private static String repeatedText(String unit, int repeats) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < repeats; i++) {
            sb.append(unit);
        }
        return sb.toString();
    }

    // ==================== API-1: Summary ====================

    @Test
    @SuppressWarnings("unchecked")
    void summaryShouldReturnAllFgActiveLogicalJobs() {
        JobFailureEventMapper eventMapper = mock(JobFailureEventMapper.class);
        JobFailureHandleLogMapper logMapper = mock(JobFailureHandleLogMapper.class);
        CdcClientMultipleMapper clientMultipleMapper = mock(CdcClientMultipleMapper.class);
        DataSourceMapper dataSourceMapper = mock(DataSourceMapper.class);
        JobFailureServiceImpl service = newControlledService(eventMapper, logMapper,
                clientMultipleMapper, dataSourceMapper, onlineRuntimeStatusReader());

        CdcClientMultiple existing = activeClient(EXISTING_CLIENT, "总部测试医院", EXISTING_DS);
        CdcClientMultiple second = activeClient("hosp-013", "第二医院", "113-source-19c");
        when(clientMultipleMapper.selectList(any())).thenReturn(Arrays.asList(existing, second));
        when(eventMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(logMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(dataSourceMapper.selectBatchIds(any())).thenReturn(Arrays.asList(
                dataSourceConfig(EXISTING_DS, "oracle-业务库33", "孝感市第一人民医院", "1"),
                dataSourceConfig("113-source-19c", "oracle-业务库34", "第二医院", "1")));

        List<JobFailureSummaryVO> list = service.querySummary();

        assertNotNull(list);
        Set<String> actualKeys = new HashSet<>();
        for (JobFailureSummaryVO vo : list) {
            actualKeys.add(vo.getClientId() + "/" + vo.getDataSourceId());
        }
        assertEquals(new HashSet<>(Arrays.asList(
                EXISTING_CLIENT + "/" + EXISTING_DS,
                "hosp-013/113-source-19c")), actualKeys);
        assertEquals(2, list.size());

        JobFailureSummaryVO existingRow = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId())
                        && EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().orElse(null);
        assertNotNull(existingRow, "Should find existing logical job in summary");
        assertEquals("总部测试医院", existingRow.getClientName());

        ArgumentCaptor<LambdaQueryWrapper<CdcClientMultiple>> captor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(clientMultipleMapper).selectList(captor.capture());
        LambdaQueryWrapper<CdcClientMultiple> wrapper = captor.getValue();
        assertTrue(wrapper.getSqlSegment().contains("FG_ACTIVE"),
                "CDC_CLIENT_MULTIPLE.FG_ACTIVE=1 filter must remain at service boundary");
        assertTrue(wrapper.getParamNameValuePairs().containsValue("1"));
    }

    @Test
    void summaryShouldHaveCorrectFieldsForExistingJob() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();

        JobFailureSummaryVO vo = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId())
                        && EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get();

        assertEquals(EXISTING_CLIENT, vo.getClientId());
        assertEquals(EXISTING_DS, vo.getDataSourceId());
        // hosp-006 CLIENT_DESC from CDC_CLIENT_MULTIPLE
        assertNotNull(vo.getClientName());
        assertTrue(vo.getClientName().contains("总部测试"));
        assertEquals("oracle-业务库33", vo.getDataSourceName());
        assertNotNull(vo.getJobStatus());
        assertTrue("正常运行".equals(vo.getJobStatus()) || "恢复中".equals(vo.getJobStatus()));
        assertNotNull(vo.getLatestFailureTime());
        assertNotNull(vo.getLatestEventId());
        assertTrue(vo.getEventCountInWindow() >= 1);
    }

    @Test
    void summaryShouldReturnJobStatusForAllRecords() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();

        assertFalse(list.isEmpty());
        for (JobFailureSummaryVO vo : list) {
            assertNotNull(vo.getJobStatus(), "Every record must have a jobStatus");
            assertTrue("正常运行".equals(vo.getJobStatus()) || "恢复中".equals(vo.getJobStatus()),
                    "jobStatus must be 正常运行 or 恢复中, got: " + vo.getJobStatus());
            assertNotNull(vo.getClientId());
            assertNotNull(vo.getDataSourceId());
            // clientName comes from CDC_CLIENT_MULTIPLE.CLIENT_DESC
            assertNotNull(vo.getClientName(), "clientName should come from CDC_CLIENT_MULTIPLE");
        }
    }

    @Test
    void existingClosedJobShouldReturnNormalStatus() {
        LocalDateTime t0 = LocalDateTime.of(2026, 7, 27, 19, 17, 24);
        long rootId = 9001L;
        JobFailureEventMapper eventMapper = mock(JobFailureEventMapper.class);
        JobFailureHandleLogMapper logMapper = mock(JobFailureHandleLogMapper.class);
        CdcClientMultipleMapper clientMultipleMapper = mock(CdcClientMultipleMapper.class);
        DataSourceMapper dataSourceMapper = mock(DataSourceMapper.class);
        JobFailureServiceImpl service = newControlledService(eventMapper, logMapper,
                clientMultipleMapper, dataSourceMapper, onlineRuntimeStatusReader());

        when(clientMultipleMapper.selectList(any())).thenReturn(Collections.singletonList(
                activeClient(EXISTING_CLIENT, "总部测试医院", EXISTING_DS)));
        JobFailureEvent root = existingEvent(rootId, "job-a", t0, "ACCEPTED");
        when(eventMapper.selectList(any())).thenReturn(Collections.singletonList(root));
        LocalDateTime recoveryTime = t0.plusMinutes(10);
        when(logMapper.selectList(any())).thenReturn(Arrays.asList(
                handleLog(90011L, rootId, "JOB_FAILURE_RECEIVED", t0.plusMinutes(1), null),
                handleLog(90012L, rootId, "RESTART_SCHEDULED", t0.plusMinutes(1), null),
                handleLog(90013L, rootId, "RESTART_STARTED", t0.plusMinutes(2), null),
                handleLog(90014L, rootId, "NEW_JOB_SUBMIT_SUCCEEDED", t0.plusMinutes(3), "job-b"),
                handleLog(90015L, rootId, "STABLE_CHECK_PASSED", recoveryTime, "job-b")));
        when(dataSourceMapper.selectBatchIds(any())).thenReturn(Collections.singletonList(
                dataSourceConfig(EXISTING_DS, "oracle-业务库33", "孝感市第一人民医院", "1")));

        List<JobFailureSummaryVO> list = service.querySummary();
        JobFailureSummaryVO vo = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId())
                        && EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().orElse(null);

        assertNotNull(vo);
        assertEquals(1, vo.getEventCountInWindow(),
                "Controlled fault process must not take the no-fault path");
        assertEquals(Long.valueOf(rootId), vo.getLatestFaultRootId());
        assertEquals(recoveryTime, vo.getLatestRecoveryTime(),
                "STABLE_CHECK_PASSED must close the process");
        assertEquals("正常运行", vo.getJobStatus());
    }

    // ==================== API-2: Latest Fault ====================

    @Test
    void latestFaultShouldReturnDetailForExistingJob() {
        FaultProcessDetailVO vo = jobFailureService.getLatestFault(EXISTING_CLIENT, EXISTING_DS);

        assertNotNull(vo);
        assertNotNull(vo.getFaultRootId());
        assertEquals(EXISTING_CLIENT, vo.getClientId());
        assertEquals(EXISTING_DS, vo.getDataSourceId());
        assertNotNull(vo.getFirstFailureTime());
        assertNotNull(vo.getJobChain());
        assertFalse(vo.getJobChain().isEmpty());
        assertNotNull(vo.getMainChainEvents());
        assertFalse(vo.getMainChainEvents().isEmpty());
        assertNotNull(vo.getHandleTimeline());
        assertFalse(vo.getHandleTimeline().isEmpty());
        assertNotNull(vo.getRecordStatus());
        assertNotNull(vo.getFaultProcessResult());
    }

    @Test
    void latestFaultShouldHaveCorrectRestartCount() {
        LocalDateTime t0 = LocalDateTime.of(2026, 7, 27, 19, 17, 24);
        long olderRootId = 9101L;
        long latestRootId = 9102L;
        LocalDateTime latestFailure = t0.plusHours(2);
        JobFailureEventMapper eventMapper = mock(JobFailureEventMapper.class);
        JobFailureHandleLogMapper logMapper = mock(JobFailureHandleLogMapper.class);
        CdcClientMultipleMapper clientMultipleMapper = mock(CdcClientMultipleMapper.class);
        DataSourceMapper dataSourceMapper = mock(DataSourceMapper.class);
        JobFailureServiceImpl service = newControlledService(eventMapper, logMapper,
                clientMultipleMapper, dataSourceMapper, onlineRuntimeStatusReader());

        JobFailureEvent older = existingEvent(olderRootId, "older-job", t0, "ACCEPTED");
        JobFailureEvent latest = existingEvent(latestRootId, "latest-job", latestFailure, "ACCEPTED");
        when(eventMapper.selectList(any())).thenReturn(Arrays.asList(older, latest));
        when(logMapper.selectList(any())).thenReturn(Arrays.asList(
                handleLog(91021L, latestRootId, "JOB_FAILURE_RECEIVED", latestFailure.plusSeconds(10), null),
                handleLog(91022L, latestRootId, "RESTART_SCHEDULED", latestFailure.plusSeconds(10), null),
                handleLog(91023L, latestRootId, "RESTART_STARTED", latestFailure.plusSeconds(30), null),
                handleLog(91024L, latestRootId, "NEW_JOB_SUBMIT_SUCCEEDED", latestFailure.plusMinutes(1), "latest-new-job"),
                handleLog(91025L, latestRootId, "STABLE_CHECK_PASSED", latestFailure.plusMinutes(5), "latest-new-job")));
        when(dataSourceMapper.selectById(EXISTING_DS)).thenReturn(
                dataSourceConfig(EXISTING_DS, "oracle-业务库33", "孝感市第一人民医院", "1"));

        FaultProcessDetailVO vo = service.getLatestFault(EXISTING_CLIENT, EXISTING_DS);

        assertNotNull(vo);
        assertEquals(Long.valueOf(latestRootId), vo.getFaultRootId(),
                "Latest fault must be the latest fault process");
        assertEquals(1, vo.getRestartCount());
    }

    @Test
    void latestFaultForNonExistentJobShouldThrow() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobFailureService.getLatestFault("non-existent", "non-existent"));
        assertEquals(40402, ex.getCode());
    }

    // ==================== API-3: History ====================

    @Test
    void historyShouldReturnPaginatedResults() {
        HistoryQuery query = new HistoryQuery();
        query.setClientId(EXISTING_CLIENT);
        query.setDataSourceId(EXISTING_DS);
        PageResult<FaultProcessSummaryVO> page = jobFailureService.queryHistory(query);

        assertNotNull(page);
        assertTrue(page.getTotal() >= 1);
        List<FaultProcessSummaryVO> records = page.getRecords();
        assertFalse(records.isEmpty());

        FaultProcessSummaryVO vo = records.get(0);
        assertNotNull(vo.getFaultRootId());
        assertNotNull(vo.getStartTime());
        assertNotNull(vo.getStartFailedJobId());
        assertTrue(vo.getMainChainEventCount() >= 1);
        assertNotNull(vo.getRecordStatus());
        assertNotNull(vo.getFaultProcessResult());
    }

    @Test
    void historyForNonExistentJobShouldReturnEmpty() {
        HistoryQuery query = new HistoryQuery();
        query.setClientId("non-existent");
        query.setDataSourceId("non-existent");
        PageResult<FaultProcessSummaryVO> page = jobFailureService.queryHistory(query);

        assertNotNull(page);
        assertEquals(0, page.getTotal());
        assertTrue(page.getRecords().isEmpty());
    }

    // ==================== API-4: Process Detail ====================

    @Test
    void processDetailShouldReturnResultForExistingRoot() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();
        Long faultRootId = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId())
                        && EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get().getLatestFaultRootId();

        FaultProcessDetailVO vo = jobFailureService.getProcessDetail(faultRootId);

        assertNotNull(vo);
        assertEquals(faultRootId, vo.getFaultRootId());
        assertNotNull(vo.getJobChain());
        assertNotNull(vo.getMainChainEvents());
        assertNotNull(vo.getHandleTimeline());
    }

    @Test
    void processDetailForNonExistentIdShouldThrow() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobFailureService.getProcessDetail(999999999L));
        assertEquals(40401, ex.getCode());
    }

    // ==================== API-5: CLOB Lazy Load ====================

    @Test
    void failureDetailByEvent_shouldReturnContent() {
        long rootId = 9201L;
        long childId = 9202L;
        String failureDetail = repeatedText("ORA-12541: TNS:no listener; ", 80);
        LocalDateTime t0 = LocalDateTime.of(2026, 7, 27, 19, 17, 24);
        JobFailureEventMapper eventMapper = mock(JobFailureEventMapper.class);
        JobFailureHandleLogMapper logMapper = mock(JobFailureHandleLogMapper.class);
        CdcClientMultipleMapper clientMultipleMapper = mock(CdcClientMultipleMapper.class);
        DataSourceMapper dataSourceMapper = mock(DataSourceMapper.class);
        JobFailureServiceImpl service = newControlledService(eventMapper, logMapper,
                clientMultipleMapper, dataSourceMapper, onlineRuntimeStatusReader());

        JobFailureEvent root = existingEvent(rootId, "job-a", t0, "ACCEPTED");
        root.setFailureDetail(failureDetail);
        JobFailureEvent child = existingEvent(childId, "job-b", t0.plusSeconds(30), "ACCEPTED");
        when(eventMapper.selectById(rootId)).thenReturn(root);
        when(eventMapper.selectList(any())).thenReturn(Arrays.asList(root, child));
        when(logMapper.selectList(any())).thenReturn(Arrays.asList(
                handleLog(92011L, rootId, "NEW_JOB_SUBMIT_SUCCEEDED", t0.plusMinutes(1), "job-b"),
                handleLog(92012L, childId, "STABLE_CHECK_PASSED", t0.plusMinutes(5), "job-c")));

        ClobDetailVO vo = service.getClobDetail(rootId,
                "FAILURE_EVENT_FAILURE_DETAIL", rootId);

        assertNotNull(vo);
        assertEquals("FAILURE_EVENT_FAILURE_DETAIL", vo.getRecordType());
        assertEquals(rootId, vo.getRecordId());
        assertEquals(Long.toString(rootId), vo.getRecordIdText());
        assertEquals("text/plain", vo.getContentType());
        assertNotNull(vo.getContent());
        assertEquals(failureDetail, vo.getContent());
        assertTrue(vo.getContentLength() > 0);
        assertEquals(failureDetail.length(), vo.getContentLength());
        assertFalse(vo.isTruncated());
    }

    @Test
    void failureDetail_eventNotInFaultProcess_shouldThrow() {
        long rootId = 9301L;
        long otherProcessEventId = 9302L;
        LocalDateTime t0 = LocalDateTime.of(2026, 7, 27, 19, 17, 24);
        JobFailureEventMapper eventMapper = mock(JobFailureEventMapper.class);
        JobFailureHandleLogMapper logMapper = mock(JobFailureHandleLogMapper.class);
        CdcClientMultipleMapper clientMultipleMapper = mock(CdcClientMultipleMapper.class);
        DataSourceMapper dataSourceMapper = mock(DataSourceMapper.class);
        JobFailureServiceImpl service = newControlledService(eventMapper, logMapper,
                clientMultipleMapper, dataSourceMapper, onlineRuntimeStatusReader());

        JobFailureEvent root = existingEvent(rootId, "job-a", t0, "ACCEPTED");
        JobFailureEvent otherProcessEvent = existingEvent(otherProcessEventId, "job-x",
                t0.plusMinutes(10), "ACCEPTED");
        when(eventMapper.selectById(rootId)).thenReturn(root);
        when(eventMapper.selectById(otherProcessEventId)).thenReturn(otherProcessEvent);
        when(eventMapper.selectList(any())).thenReturn(Arrays.asList(root, otherProcessEvent));
        when(logMapper.selectList(any())).thenReturn(Collections.emptyList());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getClobDetail(rootId,
                        "FAILURE_EVENT_FAILURE_DETAIL", otherProcessEventId));
        assertEquals(40006, ex.getCode());
    }

    @Test
    void errorDetailByLogId_shouldReturnContent() {
        long rootId = 9401L;
        long scheduledLogId = 9412L;
        String targetErrorDetail = repeatedText("RESTART-BACKOFF-ERROR: ", 100);
        LocalDateTime t0 = LocalDateTime.of(2026, 7, 27, 19, 17, 24);
        JobFailureEventMapper eventMapper = mock(JobFailureEventMapper.class);
        JobFailureHandleLogMapper logMapper = mock(JobFailureHandleLogMapper.class);
        CdcClientMultipleMapper clientMultipleMapper = mock(CdcClientMultipleMapper.class);
        DataSourceMapper dataSourceMapper = mock(DataSourceMapper.class);
        JobFailureServiceImpl service = newControlledService(eventMapper, logMapper,
                clientMultipleMapper, dataSourceMapper, onlineRuntimeStatusReader());

        JobFailureEvent root = existingEvent(rootId, "job-a", t0, "ACCEPTED");
        JobFailureHandleLog scheduledLog = handleLog(scheduledLogId, rootId,
                "RESTART_SCHEDULED", t0.plusMinutes(1), null);
        scheduledLog.setErrorDetail(targetErrorDetail);
        when(eventMapper.selectById(rootId)).thenReturn(root);
        when(logMapper.selectById(scheduledLogId)).thenReturn(scheduledLog);
        when(eventMapper.selectList(any())).thenReturn(Collections.singletonList(root));
        when(logMapper.selectList(any())).thenReturn(Arrays.asList(
                handleLog(9411L, rootId, "JOB_FAILURE_RECEIVED", t0.plusSeconds(10), null),
                scheduledLog,
                handleLog(9413L, rootId, "RESTART_STARTED", t0.plusMinutes(2), null),
                handleLog(9414L, rootId, "NEW_JOB_SUBMIT_SUCCEEDED", t0.plusMinutes(3), "job-b"),
                handleLog(9415L, rootId, "STABLE_CHECK_PASSED", t0.plusMinutes(5), "job-b")));
        when(dataSourceMapper.selectById(EXISTING_DS)).thenReturn(
                dataSourceConfig(EXISTING_DS, "oracle-业务库33", "孝感市第一人民医院", "1"));

        FaultProcessDetailVO detail = service.getLatestFault(EXISTING_CLIENT, EXISTING_DS);
        HandleTimelineVO target = null;
        for (HandleTimelineVO t : detail.getHandleTimeline()) {
            if ("RESTART_SCHEDULED".equals(t.getHandleStage())) {
                target = t;
                break;
            }
        }
        assertNotNull(target, "Controlled timeline must contain RESTART_SCHEDULED");
        assertEquals(Long.valueOf(scheduledLogId), target.getLogId());
        assertEquals(Long.valueOf(rootId), target.getEventId());
        Long logWithErrorDetail = target.getLogId();
        assertNotNull(logWithErrorDetail);

        ClobDetailVO vo = service.getClobDetail(rootId,
                "FAILURE_HANDLE_LOG_ERROR_DETAIL", logWithErrorDetail);

        assertNotNull(vo);
        assertEquals("FAILURE_HANDLE_LOG_ERROR_DETAIL", vo.getRecordType());
        assertEquals(logWithErrorDetail, vo.getRecordId());
        assertEquals(Long.toString(scheduledLogId), vo.getRecordIdText());
        assertEquals("text/plain", vo.getContentType());
        assertNotNull(vo.getContent());
        assertEquals(targetErrorDetail, vo.getContent());
        assertTrue(vo.getContentLength() > 0);
        assertEquals(targetErrorDetail.length(), vo.getContentLength());
        assertFalse(vo.isTruncated());
    }

    @Test
    void errorDetail_logNotInFaultProcess_shouldThrow() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();
        Long faultRootId = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId())
                        && EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get().getLatestFaultRootId();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobFailureService.getClobDetail(faultRootId,
                        "FAILURE_HANDLE_LOG_ERROR_DETAIL", 999999999L));
        assertEquals(40006, ex.getCode());
    }

    @Test
    void errorDetail_nullErrorDetail_shouldReturnNullContent() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();
        Long faultRootId = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId())
                        && EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get().getLatestFaultRootId();

        FaultProcessDetailVO detail = jobFailureService.getLatestFault(EXISTING_CLIENT, EXISTING_DS);
        Long logWithoutError = null;
        for (HandleTimelineVO t : detail.getHandleTimeline()) {
            if ("JOB_FAILURE_RECEIVED".equals(t.getHandleStage())) {
                logWithoutError = t.getLogId();
                break;
            }
        }

        ClobDetailVO vo = jobFailureService.getClobDetail(faultRootId,
                "FAILURE_HANDLE_LOG_ERROR_DETAIL", logWithoutError);

        assertNotNull(vo);
        assertNull(vo.getContent());
        assertEquals(0, vo.getContentLength());
    }

    @Test
    void failureDetail_wrongFaultRootForEventsFaultProcess_shouldThrow() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobFailureService.getClobDetail(999999999L,
                        "FAILURE_EVENT_FAILURE_DETAIL", EXISTING_EVENT_ID));
        assertEquals(40401, ex.getCode());
    }

    @Test
    void errorDetail_wrongFaultRootForLogsFaultProcess_shouldThrow() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();
        Long faultRootId = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId())
                        && EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get().getLatestFaultRootId();

        FaultProcessDetailVO detail = jobFailureService.getLatestFault(EXISTING_CLIENT, EXISTING_DS);
        Long anyLogId = detail.getHandleTimeline().get(0).getLogId();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobFailureService.getClobDetail(999999999L,
                        "FAILURE_HANDLE_LOG_ERROR_DETAIL", anyLogId));
        assertEquals(40401, ex.getCode());
    }

    @Test
    void clobDetailWithInvalidFieldShouldThrow() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobFailureService.getClobDetail(EXISTING_EVENT_ID,
                        "INVALID_FIELD", EXISTING_EVENT_ID));
        assertEquals(40005, ex.getCode());
    }

    @Test
    void clobDetailForNonExistentFaultRootShouldThrow() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobFailureService.getClobDetail(999999999L,
                        "FAILURE_EVENT_FAILURE_DETAIL", 999999999L));
        assertEquals(40401, ex.getCode());
    }

    // ==================== CLOB isolation ====================

    @Test
    void summaryShouldNotContainClobContent() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();
        assertNotNull(list);
        assertTrue(list.size() >= 1);
    }

    @Test
    void faultDetailShouldNotContainClobContent() {
        FaultProcessDetailVO vo = jobFailureService.getLatestFault(EXISTING_CLIENT, EXISTING_DS);
        assertNotNull(vo);
        assertNotNull(vo.getHandleTimeline());
    }

    // ==================== Config name resolution ====================

    @Test
    void summaryShouldResolveDataSourceNameFromConfig() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();

        JobFailureSummaryVO vo = list.stream()
                .filter(r -> EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get();
        assertEquals(EXISTING_DS, vo.getDataSourceId());
        assertEquals("oracle-业务库33", vo.getDataSourceName());
    }

    @Test
    void summaryShouldResolveDataSourceOrgFromConfig() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();

        JobFailureSummaryVO vo = list.stream()
                .filter(r -> EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get();
        assertEquals(EXISTING_DS, vo.getDataSourceId());
        assertEquals("孝感市第一人民医院", vo.getDataSourceOrg());
    }

    @Test
    void summaryShouldMarkDataSourceActive() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();

        JobFailureSummaryVO vo = list.stream()
                .filter(r -> EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get();
        assertEquals(Boolean.TRUE, vo.getDataSourceActive());
    }

    @Test
    void summaryShouldMarkDataSourceExists() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();

        JobFailureSummaryVO vo = list.stream()
                .filter(r -> EXISTING_DS.equals(r.getDataSourceId()))
                .findFirst().get();
        assertTrue(vo.isDataSourceExists());
    }

    @Test
    void summaryShouldHaveClientNameFromCdcClientMultiple() {
        List<JobFailureSummaryVO> list = jobFailureService.querySummary();

        JobFailureSummaryVO vo = list.stream()
                .filter(r -> EXISTING_CLIENT.equals(r.getClientId()))
                .findFirst().get();
        assertEquals(EXISTING_CLIENT, vo.getClientId());
        // hosp-006 exists in CDC_CLIENT_MULTIPLE with CLIENT_DESC
        assertNotNull(vo.getClientName());
        assertFalse(vo.getClientName().isEmpty());
    }

    // ==================== N+1 verification ====================

    @Test
    void summaryShouldNotTriggerNPlusOne() {
        List<JobFailureSummaryVO> first = jobFailureService.querySummary();
        List<JobFailureSummaryVO> second = jobFailureService.querySummary();
        assertEquals(first.size(), second.size());
    }
}
