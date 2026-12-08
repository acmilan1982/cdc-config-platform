package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

import com.bsoft.cdcconfig.largescreen.stats.entity.StatsTaskConfigEntity;
import com.bsoft.cdcconfig.largescreen.stats.mapper.StatsTaskConfigMapper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KafkaStatsConfigLoaderTest {

    private final StatsTaskConfigMapper mapper = mock(StatsTaskConfigMapper.class);
    private final KafkaStatsConfigLoader loader = new KafkaStatsConfigLoader(mapper);

    private StatsTaskConfigEntity row(Integer enabled, Integer batchSize) {
        StatsTaskConfigEntity e = new StatsTaskConfigEntity();
        e.setTaskCode(KafkaStatsConfigLoader.TASK_CODE);
        e.setEnabled(enabled);
        e.setBatchSize(batchSize);
        return e;
    }

    @Test
    void loadsEnabledTask() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(1, 500)));
        KafkaStatsTaskConfig config = loader.load();
        assertEquals(KafkaStatsConfigLoader.TASK_CODE, config.getTaskCode());
        assertTrue(config.isEnabled());
        assertEquals(500, config.getBatchSize());
    }

    @Test
    void acceptsDisabledTask() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(0, 500)));
        assertFalse(loader.load().isEnabled());
    }

    @Test
    void missingRowFails() {
        when(mapper.selectList(any())).thenReturn(Collections.emptyList());
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class, loader::load);
        assertTrue(e.getMessage().contains("缺少"));
    }

    @Test
    void duplicateRowsFail() {
        when(mapper.selectList(any())).thenReturn(Arrays.asList(row(1, 1), row(1, 1)));
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class, loader::load);
        assertTrue(e.getMessage().contains("存在 2 条"));
    }

    @Test
    void nullEnabledFails() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(null, 10)));
        assertThrows(KafkaStatsStartupException.class, loader::load);
    }

    @Test
    void nullBatchSizeFails() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(1, null)));
        assertThrows(KafkaStatsStartupException.class, loader::load);
    }

    @Test
    void nonPositiveBatchSizeFails() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(1, 0)));
        assertThrows(KafkaStatsStartupException.class, loader::load);
    }

    @Test
    void invalidEnabledFails() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(2, 10)));
        assertThrows(KafkaStatsStartupException.class, loader::load);
    }
}
