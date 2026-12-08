package com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm;

import com.bsoft.cdcconfig.largescreen.stats.kafka.message.ParsedKafkaLog;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class KafkaBatchAggregatorTest {

    private static final String TASK = "LARGE_SCREEN_KAFKA_STATS";
    private final KafkaBatchAggregator aggregator = new KafkaBatchAggregator();

    private ParsedKafkaLog log(int code, String targetTime, String src, String tgt) {
        LocalDateTime t = targetTime == null ? null : LocalDateTime.parse(
                targetTime.replace(' ', 'T'));
        return new ParsedKafkaLog(code, t, null, src, tgt);
    }

    @Test
    void countsSuccessAndErrorInCumulative() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK, Arrays.asList(
                log(0, "2026-01-02 03:04:05", "DS1", "TD1"),
                log(1, "2026-01-02 03:04:05", "DS1", "TD1")));
        assertArrayEquals(new long[]{1, 1}, r.getCumulativeIncrements().get(TASK));
        assertEquals(1, r.getTotalSuccessIncrement());
        assertEquals(1, r.getTotalErrorIncrement());
        assertEquals(2, r.getTotalRecords());
        assertTrue(r.hasIncrements());
    }

    @Test
    void dualMissingTimeOnlyWritesCumulativeAndDimCumulative() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK,
                Collections.singletonList(log(0, null, "DS1", "TD1")));
        assertEquals(1, r.getDualNullTimeRecords());
        assertTrue(r.getDailyIncrements().isEmpty());
        assertTrue(r.getHourlyIncrements().isEmpty());
        assertTrue(r.getDimDailyIncrements().isEmpty());
        assertFalse(r.getCumulativeIncrements().isEmpty());
        assertEquals(2, r.getDimCumulativeIncrements().size());
    }

    @Test
    void derivesDayAndHourFromSameEffectiveTime() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK,
                Collections.singletonList(log(0, "2026-01-02 03:04:05", "DS1", "TD1")));
        assertNotNull(r.getDailyIncrements().get(TASK + "|2026-01-02"));
        assertNotNull(r.getHourlyIncrements().get(TASK + "|2026-01-02 03"));
    }

    @Test
    void splitsAcrossHoursAndDays() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK, Arrays.asList(
                log(0, "2026-01-02 03:10:00", "DS1", "TD1"),
                log(0, "2026-01-02 04:10:00", "DS1", "TD1"),
                log(0, "2026-01-03 04:10:00", "DS1", "TD1")));
        assertEquals(2, r.getDailyIncrements().size());
        assertEquals(3, r.getHourlyIncrements().size());
        assertArrayEquals(new long[]{2, 0}, r.getDailyIncrements().get(TASK + "|2026-01-02"));
    }

    @Test
    void hourlyIncrementIsSuccessPlusError() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK, Arrays.asList(
                log(0, "2026-01-02 03:10:00", "DS1", "TD1"),
                log(1, "2026-01-02 03:20:00", "DS1", "TD1")));
        // writer folds success+error; the map carries [success, error]
        assertArrayEquals(new long[]{1, 1}, r.getHourlyIncrements().get(TASK + "|2026-01-02 03"));
    }

    @Test
    void writesOnlySourceAndTargetDimensions() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK,
                Collections.singletonList(log(0, "2026-01-02 03:10:00", "DS1", "TD1")));
        assertEquals(2, r.getDimCumulativeIncrements().size());
        assertNotNull(r.getDimCumulativeIncrements()
                .get(TASK + "|" + KafkaBatchAggregator.DIM_SOURCE + "|DS1"));
        assertNotNull(r.getDimCumulativeIncrements()
                .get(TASK + "|" + KafkaBatchAggregator.DIM_TARGET + "|TD1"));
        assertEquals(2, r.getDimDailyIncrements().size());
    }

    @Test
    void unknownDimensionsUseReservedKeys() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK,
                Collections.singletonList(log(0, "2026-01-02 03:10:00", null, "  ")));
        assertNotNull(r.getDimCumulativeIncrements()
                .get(TASK + "|" + KafkaBatchAggregator.DIM_SOURCE + "|__UNIDENTIFIED_SOURCE__"));
        assertNotNull(r.getDimCumulativeIncrements()
                .get(TASK + "|" + KafkaBatchAggregator.DIM_TARGET + "|__UNIDENTIFIED_TARGET__"));
    }

    @Test
    void emptyInputHasNoIncrements() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK, Collections.emptyList());
        assertEquals(0, r.getTotalRecords());
        assertFalse(r.hasIncrements());
    }
}
