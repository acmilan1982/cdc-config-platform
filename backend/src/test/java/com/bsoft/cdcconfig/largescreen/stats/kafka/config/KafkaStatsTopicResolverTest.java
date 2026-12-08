package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

import com.bsoft.cdcconfig.serverconfig.entity.CdcServer;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerMapper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KafkaStatsTopicResolverTest {

    private final CdcServerMapper serverMapper = mock(CdcServerMapper.class);
    private final CdcServerConfigMapper configMapper = mock(CdcServerConfigMapper.class);
    private final KafkaStatsTopicResolver resolver =
            new KafkaStatsTopicResolver(serverMapper, configMapper);

    private CdcServer server(String id) {
        CdcServer s = new CdcServer();
        s.setServerId(id);
        return s;
    }

    private CdcServerConfig topicConfig(String serverId, String value) {
        CdcServerConfig c = new CdcServerConfig();
        c.setServerId(serverId);
        c.setConfigKey(KafkaStatsTopicResolver.TOPIC_CONFIG_KEY);
        c.setConfigValue(value);
        return c;
    }

    @Test
    void resolvesTrimmedTopic() {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("Server001")));
        when(configMapper.selectList(any()))
                .thenReturn(Collections.singletonList(topicConfig("Server001", "  cdc.sync.server.logs.v1  ")));
        assertEquals("cdc.sync.server.logs.v1", resolver.resolveTopic());
    }

    @Test
    void noServerFails() {
        when(serverMapper.selectList(any())).thenReturn(Collections.emptyList());
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class,
                resolver::resolveTopic);
        assertTrue(e.getMessage().contains("未登记"));
    }

    @Test
    void multipleServersFail() {
        when(serverMapper.selectList(any()))
                .thenReturn(Arrays.asList(server("A"), server("B")));
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class,
                resolver::resolveTopic);
        assertTrue(e.getMessage().contains("2 个"));
    }

    @Test
    void missingTopicConfigFails() {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("Server001")));
        when(configMapper.selectList(any())).thenReturn(Collections.emptyList());
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class,
                resolver::resolveTopic);
        assertTrue(e.getMessage().contains("缺少"));
    }

    @Test
    void duplicateTopicConfigFails() {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("Server001")));
        when(configMapper.selectList(any())).thenReturn(Arrays.asList(
                topicConfig("Server001", "a"), topicConfig("Server001", "b")));
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class,
                resolver::resolveTopic);
        assertTrue(e.getMessage().contains("重复"));
    }

    @Test
    void blankTopicConfigFails() {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("Server001")));
        when(configMapper.selectList(any()))
                .thenReturn(Collections.singletonList(topicConfig("Server001", "   ")));
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class,
                resolver::resolveTopic);
        assertTrue(e.getMessage().contains("空白"));
    }
}
