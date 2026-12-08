package com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm;

import com.bsoft.cdcconfig.largescreen.stats.mapper.CumulativeOverviewMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DailyOverviewMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DimCumulativeMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DimDailyMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.HourlyOverviewMapper;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class KafkaStatsResultWriterTest {

    private static final String TASK = "LARGE_SCREEN_KAFKA_STATS";
    private static final Date BATCH_TIME = new Date(1_700_000_000_000L);

    private final CumulativeOverviewMapper cumulative = mock(CumulativeOverviewMapper.class);
    private final DailyOverviewMapper daily = mock(DailyOverviewMapper.class);
    private final HourlyOverviewMapper hourly = mock(HourlyOverviewMapper.class);
    private final DimCumulativeMapper dimCumulative = mock(DimCumulativeMapper.class);
    private final DimDailyMapper dimDaily = mock(DimDailyMapper.class);

    private final KafkaStatsResultWriter writer = new KafkaStatsResultWriter(
            cumulative, daily, hourly, dimCumulative, dimDaily);

    @Test
    void writesEachTableWithConvertedKeys() {
        KafkaBatchAggregationResult r = new KafkaBatchAggregationResult();
        r.addCumulative(TASK, 2, 1);
        r.addDaily(TASK + "|2026-01-02", 2, 1);
        r.addHourly(TASK + "|2026-01-02 03", 2, 1);
        r.addDimCumulative(TASK + "|SOURCE_DATA_SOURCE|DS1", 2, 1);
        r.addDimDaily(TASK + "|TARGET_DB|TD1|2026-01-02", 2, 1);

        writer.mergeAll(TASK, r, BATCH_TIME);

        verify(cumulative).mergeIncrement(TASK, 2, 1, BATCH_TIME);
        verify(daily).mergeIncrement(TASK, java.sql.Date.valueOf(LocalDate.of(2026, 1, 2)),
                2, 1, BATCH_TIME);
        verify(hourly).mergeIncrement(TASK,
                java.sql.Timestamp.valueOf(LocalDateTime.of(2026, 1, 2, 3, 0)),
                3, BATCH_TIME);
        verify(dimCumulative).mergeIncrement(TASK, "SOURCE_DATA_SOURCE", "DS1", 2, 1, BATCH_TIME);
        verify(dimDaily).mergeIncrement(TASK, "TARGET_DB", "TD1",
                java.sql.Date.valueOf(LocalDate.of(2026, 1, 2)), 2, 1, BATCH_TIME);
    }

    @Test
    void skipsAllZeroIncrements() {
        KafkaBatchAggregationResult r = new KafkaBatchAggregationResult();
        r.addCumulative(TASK, 0, 0);
        r.addDaily(TASK + "|2026-01-02", 0, 0);
        r.addHourly(TASK + "|2026-01-02 03", 0, 0);
        r.addDimCumulative(TASK + "|SOURCE_DATA_SOURCE|DS1", 0, 0);
        r.addDimDaily(TASK + "|SOURCE_DATA_SOURCE|DS1|2026-01-02", 0, 0);

        writer.mergeAll(TASK, r, BATCH_TIME);

        verifyNoInteractions(cumulative, daily, hourly, dimCumulative, dimDaily);
    }

    @Test
    void writesDimKeysInStableOrder() {
        KafkaBatchAggregationResult r = new KafkaBatchAggregationResult();
        r.addDimCumulative(TASK + "|SOURCE_DATA_SOURCE|DS2", 0, 1);
        r.addDimCumulative(TASK + "|SOURCE_DATA_SOURCE|DS1", 0, 1);

        writer.mergeAll(TASK, r, BATCH_TIME);

        InOrder order = inOrder(dimCumulative);
        order.verify(dimCumulative).mergeIncrement(TASK, "SOURCE_DATA_SOURCE", "DS1", 0, 1, BATCH_TIME);
        order.verify(dimCumulative).mergeIncrement(TASK, "SOURCE_DATA_SOURCE", "DS2", 0, 1, BATCH_TIME);
    }

    @Test
    void rejectsMalformedDimKey() {
        KafkaBatchAggregationResult r = new KafkaBatchAggregationResult();
        r.addDimCumulative(TASK + "|ONLYTWO", 1, 0);

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> writer.mergeAll(TASK, r, BATCH_TIME));
    }
}
