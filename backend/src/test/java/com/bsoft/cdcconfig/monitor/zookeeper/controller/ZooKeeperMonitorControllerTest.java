package com.bsoft.cdcconfig.monitor.zookeeper.controller;

import com.bsoft.cdcconfig.monitor.zookeeper.config.ZooKeeperConfig;
import com.bsoft.cdcconfig.monitor.zookeeper.exception.ConfigDataLoadException;
import com.bsoft.cdcconfig.monitor.zookeeper.service.ZooKeeperMonitorService;
import com.bsoft.cdcconfig.monitor.zookeeper.source.SourceModificationResult;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientMonitorResponse;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperJobVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ZooKeeperMonitorController.class)
class ZooKeeperMonitorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ZooKeeperMonitorService monitorService;

    @MockBean
    private ZooKeeperConfig zooKeeperConfig;

    @Test
    void shouldReturnSuccessForClientsEndpointWithNoStore() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        ZooKeeperClientVO client = new ZooKeeperClientVO();
        client.setClientName("hosp-006");
        client.setOnline(true);
        client.setIp("10.16.18.86:10003");
        client.setStatusCode("1002");
        client.setReadStatus("OK");
        resp.setClients(Collections.singletonList(client));
        resp.setClientOptions(Arrays.asList("hosp-006", "hosp-007"));
        resp.setAppliedClientIds(Collections.emptyList());

        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.clients[0].clientName").value("hosp-006"))
                .andExpect(jsonPath("$.data.clients[0].online").value(true))
                .andExpect(jsonPath("$.data.source").value("/bsoft-cdc/clients"))
                .andExpect(jsonPath("$.data.clientOptions[0]").value("hosp-006"))
                .andExpect(jsonPath("$.data.appliedClientIds").isArray())
                .andExpect(jsonPath("$.data.selectionReset").value(false))
                .andExpect(jsonPath("$.data.zkUnavailable").value(false));
    }

    @Test
    void shouldPassRepeatedClientIdsWithoutCommaSplit() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        when(monitorService.getClients(anyList())).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients")
                        .param("clientId", "A,B")
                        .param("clientId", "C"))
                .andExpect(status().isOk());

        verify(monitorService).getClients(Arrays.asList("A,B", "C"));
    }

    @Test
    void shouldPassOrderOfRepeatedClientIdsAsIs() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        when(monitorService.getClients(anyList())).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients?clientId=B&clientId=A"))
                .andExpect(status().isOk());

        verify(monitorService).getClients(Arrays.asList("B", "A"));
        verify(monitorService, never()).getClients();
    }

    @Test
    void shouldRejectBlankClientIdWithoutCallingService() throws Exception {
        mockMvc.perform(get("/api/monitor/zookeeper/clients?clientId=A&clientId="))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data").doesNotExist());
        mockMvc.perform(get("/api/monitor/zookeeper/clients").param("clientId", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data").doesNotExist());
        verifyNoInteractions(monitorService);
    }

    @Test
    void shouldReturnEmptyList() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clients").isArray())
                .andExpect(jsonPath("$.data.clients").isEmpty());
    }

    @Test
    void shouldReturnPartialFailureFlag() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        resp.addWarning("client x read failed");
        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.partialFailure").value(true))
                .andExpect(jsonPath("$.data.warnings[0]").value(containsString("client x")));
    }

    @Test
    void shouldReturnRefreshedAt() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshedAt").isNotEmpty());
    }

    @Test
    void shouldSerializeNullableBooleansAndSourceModification() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        ZooKeeperClientVO client = new ZooKeeperClientVO();
        client.setClientName("hosp-006");
        client.setOnline(null);
        client.setReadStatus("ERROR");

        ZooKeeperJobVO job = new ZooKeeperJobVO();
        job.setJobName("my-19c");
        job.setRunning(null);
        job.setReadStatus("ERROR");
        SourceModificationVO sm = new SourceModificationVO();
        sm.setStatus("PENDING");
        sm.setErrors(Collections.emptyList());
        job.setSourceModification(sm);
        client.setJobs(Collections.singletonList(job));
        resp.setClients(Collections.singletonList(client));

        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"online\":null")))
                .andExpect(content().string(containsString("\"running\":null")))
                .andExpect(content().string(containsString("\"sourceModification\"")))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.status").value("PENDING"))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.latestModifiedTime").value(nullValue()))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.queryEndedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.failedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.reason").value(nullValue()))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.errors").isArray())
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.errors").isEmpty());
    }

    @Test
    void shouldReturnClientsWithJobs() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        ZooKeeperClientVO client = new ZooKeeperClientVO();
        client.setClientName("hosp-006");
        client.setOnline(true);
        client.setReadStatus("OK");

        ZooKeeperJobVO job = new ZooKeeperJobVO();
        job.setJobName("my-19c");
        job.setStatusCode("1101");
        job.setScn("31120290432");
        job.setReadStatus("OK");
        client.setJobs(Collections.singletonList(job));
        resp.setClients(Collections.singletonList(client));

        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clients[0].jobs[0].jobName").value("my-19c"))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].scn").value("31120290432"));
    }

    @Test
    void shouldOmitScnWhenNull() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        ZooKeeperClientVO client = new ZooKeeperClientVO();
        client.setClientName("hosp-006");
        client.setOnline(true);
        client.setReadStatus("OK");

        ZooKeeperJobVO job = new ZooKeeperJobVO();
        job.setJobName("snapshot-job");
        job.setReadStatus("OK");
        client.setJobs(Collections.singletonList(job));
        resp.setClients(Collections.singletonList(client));

        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clients[0].jobs[0].scn").doesNotExist());
    }

    @Test
    void shouldReturnOfflineClientWithDashPlaceholders() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        ZooKeeperClientVO client = new ZooKeeperClientVO();
        client.setClientName("hosp-007");
        client.setOnline(false);
        client.setPid("--");
        client.setInstanceId("--");
        client.setStartTime("--");
        client.setReadStatus("OK");
        client.setJobs(Collections.emptyList());
        resp.setClients(Collections.singletonList(client));

        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clients[0].online").value(false))
                .andExpect(jsonPath("$.data.clients[0].pid").value("--"))
                .andExpect(jsonPath("$.data.clients[0].jobs").isEmpty());
    }

    @Test
    void shouldMapConfigDataLoadExceptionTo503And50301() throws Exception {
        when(monitorService.getClients()).thenThrow(new ConfigDataLoadException("配置数据加载失败", null));

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.code").value(50301))
                .andExpect(jsonPath("$.message").value("配置数据加载失败"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void shouldMapUnexpectedExceptionTo500WithSafeMessage() throws Exception {
        when(monitorService.getClients()).thenThrow(new IllegalStateException("secret detail"));

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("服务器内部错误"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("secret detail"))));
    }

    @Test
    void shouldReturnHealthConnected() throws Exception {
        when(monitorService.isZooKeeperConnected()).thenReturn(true);
        when(zooKeeperConfig.getConnectString()).thenReturn("localhost:2181");
        when(zooKeeperConfig.getRootPath()).thenReturn("/bsoft-cdc");

        mockMvc.perform(get("/api/monitor/zookeeper/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.connected").value(true));
    }

    @Test
    void shouldReturnHealthDisconnected() throws Exception {
        when(monitorService.isZooKeeperConnected()).thenReturn(false);
        when(zooKeeperConfig.getConnectString()).thenReturn("localhost:2181");
        when(zooKeeperConfig.getRootPath()).thenReturn("/bsoft-cdc");

        mockMvc.perform(get("/api/monitor/zookeeper/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.connected").value(false))
                .andExpect(jsonPath("$.data.errorMessage").isNotEmpty());
    }

    @Test
    void shouldIncludeDetailInfoInResponse() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        ZooKeeperClientVO client = new ZooKeeperClientVO();
        client.setClientName("hosp-006");
        client.setDetailInfo("java.sql.SQLException: ORA-00257: Archiver error\nat oracle.jdbc...");
        client.setReadStatus("OK");
        resp.setClients(Collections.singletonList(client));

        when(monitorService.getClients()).thenReturn(resp);

        mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clients[0].detailInfo").value(containsString("ORA-00257")));
    }

    @Test
    void shouldSerializeSanitizedDiagnosticsAndMaskedParseErrorsWithoutLeakingSecrets() throws Exception {
        ZooKeeperClientMonitorResponse resp = new ZooKeeperClientMonitorResponse();
        ZooKeeperClientVO client = new ZooKeeperClientVO();
        client.setClientName("hosp-006");
        client.setStatusCode("1002");
        client.setStatusMessage("SQLException: ORA-00257: [异常详情已脱敏]");
        client.setDetailInfo("SQLException: ORA-00257: [异常详情已脱敏]\narchive log full");
        client.setReadStatus("OK");
        SourceModificationVO sm = new SourceModificationVO();
        sm.setStatus(SourceModificationResult.STATUS_FAILED);
        sm.setReason("源库返回时间格式无效");
        sm.setQueryEndedAt("2026-12-29 10:00:00");
        SourceModificationErrorVO error = new SourceModificationErrorVO();
        error.setSourceId("S1");
        error.setSubscriptionId("SUB1");
        error.setField("DATA_SOURCE_TABLE");
        error.setPosition(2);
        error.setCode("E28");
        error.setExcerpt("***.***.***");
        error.setReason("表项前缀与源库 ID 不匹配");
        sm.setErrors(Collections.singletonList(error));
        ZooKeeperJobVO job = new ZooKeeperJobVO();
        job.setJobName("my-19c");
        job.setReadStatus("WARN");
        job.setSourceModification(sm);
        client.setJobs(Collections.singletonList(job));
        resp.setClients(Collections.singletonList(client));
        resp.addWarning("client hosp-006 job my-19c SCN 数据解析失败");

        when(monitorService.getClients()).thenReturn(resp);

        String body = mockMvc.perform(get("/api/monitor/zookeeper/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clients[0].detailInfo").value(containsString("ORA-00257")))
                .andExpect(jsonPath("$.data.clients[0].detailInfo").value(containsString("archive log full")))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.errors[0].excerpt")
                        .value("***.***.***"))
                .andExpect(jsonPath("$.data.clients[0].jobs[0].sourceModification.reason")
                        .value("源库返回时间格式无效"))
                .andExpect(jsonPath("$.data.partialFailure").value(true))
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("jdbc:"));
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("oracle.jdbc"));
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("SECRET"));
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("S2.HIS.TABLE"));
    }
}
