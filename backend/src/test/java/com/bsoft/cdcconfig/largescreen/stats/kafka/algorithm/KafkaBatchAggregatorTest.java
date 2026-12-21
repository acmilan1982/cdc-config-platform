package com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm;

import com.bsoft.cdcconfig.largescreen.stats.kafka.message.ParsedKafkaLog;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KafkaBatchAggregatorTest {

    private static final String TASK = "LARGE_SCREEN_KAFKA_STATS";
    private final KafkaBatchAggregator aggregator = new KafkaBatchAggregator();

    private ParsedKafkaLog log(int code, String targetTime, String src, String tgt) {
        LocalDateTime t = targetTime == null ? null : LocalDateTime.parse(
                targetTime.replace(' ', 'T'));
        return new ParsedKafkaLog(code, t, null, src, tgt);
    }

    private static void assertIncrement(Map<String, KafkaBatchAggregationResult.Increment> map,
                                        String key, long success, long error) {
        KafkaBatchAggregationResult.Increment inc = map.get(key);
        assertNotNull(inc, "missing key " + key);
        assertEquals(success, inc.getSuccess(), "success for " + key);
        assertEquals(error, inc.getError(), "error for " + key);
    }

    @Test
    void countsSuccessAndErrorInCumulative() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK, Arrays.asList(
                log(0, "2026-01-02 03:04:05", "DS1", "TD1"),
                log(1, "2026-01-02 03:04:05", "DS1", "TD1")));
        assertIncrement(r.getCumulativeIncrements(), TASK, 1, 1);
        assertEquals(1L, r.getTotalSuccessIncrement());
        assertEquals(1L, r.getTotalErrorIncrement());
        assertEquals(2L, r.getTotalRecords());
        assertTrue(r.hasIncrements());
    }

    @Test
    void dualMissingTimeOnlyWritesCumulativeAndDimCumulative() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK,
                Collections.singletonList(log(0, null, "DS1", "TD1")));
        assertEquals(1L, r.getDualNullTimeRecords());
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
        assertIncrement(r.getDailyIncrements(), TASK + "|2026-01-02", 2, 0);
    }

    @Test
    void hourlyIncrementIsSuccessPlusError() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK, Arrays.asList(
                log(0, "2026-01-02 03:10:00", "DS1", "TD1"),
                log(1, "2026-01-02 03:20:00", "DS1", "TD1")));
        // writer folds success+error; the map carries success/error pair
        assertIncrement(r.getHourlyIncrements(), TASK + "|2026-01-02 03", 1, 1);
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
        assertEquals(0L, r.getTotalRecords());
        assertFalse(r.hasIncrements());
    }

    @Test
    void mergesSameKeyAcrossPollsAndCountsAreLong() {
        KafkaBatchAggregationResult first = aggregator.aggregate(TASK, Arrays.asList(
                log(0, "2026-01-02 03:04:05", "DS1", "TD1"),
                log(1, "2026-01-02 03:04:05", "DS1", "TD1")));
        KafkaBatchAggregationResult second = aggregator.aggregate(TASK, Arrays.asList(
                log(0, "2026-01-02 03:04:05", "DS1", "TD1"),
                log(0, "2026-01-03 00:00:01", "DS1", "TD1")));
        KafkaBatchAggregationResult.Increment firstCumulative =
                first.getCumulativeIncrements().get(TASK);
        first.mergeFrom(second);

        assertIncrement(first.getCumulativeIncrements(), TASK, 3, 1);
        assertIncrement(first.getDailyIncrements(), TASK + "|2026-01-02", 2, 1);
        assertIncrement(first.getDailyIncrements(), TASK + "|2026-01-03", 1, 0);
        assertIncrement(first.getHourlyIncrements(), TASK + "|2026-01-02 03", 2, 1);
        assertIncrement(first.getDimCumulativeIncrements(),
                TASK + "|SOURCE_DATA_SOURCE|DS1", 3, 1);
        assertEquals(4L, first.getTotalRecords());
        assertEquals(3L, first.getTotalSuccessIncrement());
        assertEquals(1L, first.getTotalErrorIncrement());

        // previously returned snapshot is immutable and unaffected by cross-poll merge
        assertEquals(1L, firstCumulative.getSuccess());
        assertEquals(1L, firstCumulative.getError());
        assertNotSame(firstCumulative, first.getCumulativeIncrements().get(TASK));
    }

    @Test
    void rejectsLongOverflowWhenMerging() {
        KafkaBatchAggregationResult result = new KafkaBatchAggregationResult();
        result.addCumulative(TASK, Long.MAX_VALUE, 0);
        assertThrows(ArithmeticException.class,
                () -> result.addCumulative(TASK, 1, 0));
        assertThrows(ArithmeticException.class,
                () -> result.addCumulative(TASK, Long.MAX_VALUE, 0));

        KafkaBatchAggregationResult other = new KafkaBatchAggregationResult();
        other.addCumulative(TASK, 1, 0);
        KafkaBatchAggregationResult target = new KafkaBatchAggregationResult();
        target.addCumulative(TASK, Long.MAX_VALUE, 0);
        assertThrows(ArithmeticException.class, () -> target.mergeFrom(other));
    }

    @Test
    void incrementsMapsAreUnmodifiable() {
        KafkaBatchAggregationResult r = aggregator.aggregate(TASK,
                Collections.singletonList(log(0, "2026-01-02 03:04:05", "DS1", "TD1")));
        assertThrows(UnsupportedOperationException.class,
                () -> r.getCumulativeIncrements().put(TASK,
                        new KafkaBatchAggregationResult.Increment(1, 0)));
    }
}
