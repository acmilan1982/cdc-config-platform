package com.bsoft.cdcconfig.largescreen.stats.kafka.progress;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaStatsResultWriter;
import com.bsoft.cdcconfig.largescreen.stats.mapper.KafkaOffsetMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KafkaStatsBatchServiceTest {

    private static final String TASK = "LARGE_SCREEN_KAFKA_STATS";
    private static final String TOPIC = "cdc.sync.server.logs.v1";
    private static final Date BATCH_TIME = new Date(1_700_000_000_000L);

    private final KafkaOffsetMapper offsetMapper = mock(KafkaOffsetMapper.class);
    private final KafkaStatsResultWriter writer = mock(KafkaStatsResultWriter.class);
    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final KafkaStatsBatchService service =
            new KafkaStatsBatchService(offsetMapper, writer, jdbcTemplate);

    private KafkaBatchAggregationResult withIncrements() {
        KafkaBatchAggregationResult r = new KafkaBatchAggregationResult();
        r.setTotalSuccessIncrement(1);
        return r;
    }

    @Test
    void commitAdvancesProgressThenWritesIncrementsWithOneTimestamp() {
        when(jdbcTemplate.queryForObject("SELECT SYSDATE FROM DUAL", Date.class))
                .thenReturn(BATCH_TIME);
        when(offsetMapper.casAdvance(TASK, TOPIC, 0, 10, 15, BATCH_TIME)).thenReturn(1);

        service.commitBatch(TASK, TOPIC, 0, 10, 15, withIncrements());

        verify(offsetMapper).casAdvance(TASK, TOPIC, 0, 10, 15, BATCH_TIME);
        verify(writer).mergeAll(eq(TASK), any(KafkaBatchAggregationResult.class), eq(BATCH_TIME));
    }

    @Test
    void emptyIncrementOnlyAdvancesProgress() {
        when(jdbcTemplate.queryForObject("SELECT SYSDATE FROM DUAL", Date.class))
                .thenReturn(BATCH_TIME);
        when(offsetMapper.casAdvance(TASK, TOPIC, 0, 10, 15, BATCH_TIME)).thenReturn(1);

        service.commitBatch(TASK, TOPIC, 0, 10, 15, new KafkaBatchAggregationResult());

        verify(offsetMapper).casAdvance(TASK, TOPIC, 0, 10, 15, BATCH_TIME);
        verifyNoInteractions(writer);
    }

    @Test
    void zeroAffectedRowsThrowsConflictAndSkipsWrites() {
        when(jdbcTemplate.queryForObject("SELECT SYSDATE FROM DUAL", Date.class))
                .thenReturn(BATCH_TIME);
        when(offsetMapper.casAdvance(TASK, TOPIC, 0, 10, 15, BATCH_TIME)).thenReturn(0);

        assertThrows(KafkaOffsetConflictException.class,
                () -> service.commitBatch(TASK, TOPIC, 0, 10, 15, withIncrements()));
        verifyNoInteractions(writer);
    }

    @Test
    void moreThanOneAffectedRowThrowsConflict() {
        when(jdbcTemplate.queryForObject("SELECT SYSDATE FROM DUAL", Date.class))
                .thenReturn(BATCH_TIME);
        when(offsetMapper.casAdvance(TASK, TOPIC, 0, 10, 15, BATCH_TIME)).thenReturn(2);

        assertThrows(KafkaOffsetConflictException.class,
                () -> service.commitBatch(TASK, TOPIC, 0, 10, 15, withIncrements()));
        verifyNoInteractions(writer);
    }

    @Test
    void readNextOffsetDelegates() {
        when(offsetMapper.selectNextOffset(TASK, TOPIC, 0)).thenReturn(77L);
        assertEquals(Long.valueOf(77L), service.readNextOffset(TASK, TOPIC, 0));
    }

    @Test
    void initializeInsertsBeginningWhenAbsent() {
        when(offsetMapper.insertIfAbsent(TASK, TOPIC, 0, 100)).thenReturn(1);
        assertEquals(100L, service.initializeOffset(TASK, TOPIC, 0, 100));
        verify(offsetMapper, never()).selectNextOffset(anyString(), anyString(), anyInt());
    }

    @Test
    void initializeReturnsExistingWinnerWhenRowPresent() {
        when(offsetMapper.insertIfAbsent(TASK, TOPIC, 0, 100)).thenReturn(0);
        when(offsetMapper.selectNextOffset(TASK, TOPIC, 0)).thenReturn(150L);
        assertEquals(150L, service.initializeOffset(TASK, TOPIC, 0, 100));
    }

    @Test
    void initializeHandlesConcurrentDuplicateKey() {
        when(offsetMapper.insertIfAbsent(TASK, TOPIC, 0, 100))
                .thenThrow(new DuplicateKeyException("dup"));
        when(offsetMapper.selectNextOffset(TASK, TOPIC, 0)).thenReturn(120L);
        assertEquals(120L, service.initializeOffset(TASK, TOPIC, 0, 100));
    }

    @Test
    void initializeFailsWhenWinnerMissing() {
        when(offsetMapper.insertIfAbsent(TASK, TOPIC, 0, 100)).thenReturn(0);
        when(offsetMapper.selectNextOffset(TASK, TOPIC, 0)).thenReturn(null);
        assertThrows(IllegalStateException.class,
                () -> service.initializeOffset(TASK, TOPIC, 0, 100));
    }
}
