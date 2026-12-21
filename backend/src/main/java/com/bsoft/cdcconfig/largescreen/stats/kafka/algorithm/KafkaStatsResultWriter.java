package com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm;

import com.bsoft.cdcconfig.largescreen.stats.mapper.CumulativeOverviewMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DailyOverviewMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DimCumulativeMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DimDailyMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.HourlyOverviewMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.TreeSet;

/**
 * 五张结果表的原子增量写入。
 * 每个键只写一次，按稳定键序遍历；所有语句使用同一批次数据库时间。
 */
@Component
public class KafkaStatsResultWriter {

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsResultWriter.class);

    private static final String SEP = "|";

    private final CumulativeOverviewMapper cumulativeOverviewMapper;
    private final DailyOverviewMapper dailyOverviewMapper;
    private final HourlyOverviewMapper hourlyOverviewMapper;
    private final DimCumulativeMapper dimCumulativeMapper;
    private final DimDailyMapper dimDailyMapper;

    public KafkaStatsResultWriter(CumulativeOverviewMapper cumulativeOverviewMapper,
                                  DailyOverviewMapper dailyOverviewMapper,
                                  HourlyOverviewMapper hourlyOverviewMapper,
                                  DimCumulativeMapper dimCumulativeMapper,
                                  DimDailyMapper dimDailyMapper) {
        this.cumulativeOverviewMapper = cumulativeOverviewMapper;
        this.dailyOverviewMapper = dailyOverviewMapper;
        this.hourlyOverviewMapper = hourlyOverviewMapper;
        this.dimCumulativeMapper = dimCumulativeMapper;
        this.dimDailyMapper = dimDailyMapper;
    }

    public void mergeAll(String taskCode, KafkaBatchAggregationResult result, java.util.Date batchTime) {
        writeCumulative(taskCode, result, batchTime);
        writeDaily(taskCode, result, batchTime);
        writeHourly(taskCode, result, batchTime);
        writeDimCumulative(taskCode, result, batchTime);
        writeDimDaily(taskCode, result, batchTime);

        log.debug("Kafka batch merged: cumulative={}, daily={}, hourly={}, dimCum={}, dimDaily={}",
                result.getCumulativeIncrements().size(),
                result.getDailyIncrements().size(),
                result.getHourlyIncrements().size(),
                result.getDimCumulativeIncrements().size(),
                result.getDimDailyIncrements().size());
    }

    private void writeCumulative(String taskCode, KafkaBatchAggregationResult result,
                                 java.util.Date batchTime) {
        for (String key : new TreeSet<>(result.getCumulativeIncrements().keySet())) {
            KafkaBatchAggregationResult.Increment inc =
                    result.getCumulativeIncrements().get(key);
            if (inc.getSuccess() > 0 || inc.getError() > 0) {
                cumulativeOverviewMapper.mergeIncrement(taskCode, inc.getSuccess(),
                        inc.getError(), batchTime);
            }
        }
    }

    private void writeDaily(String taskCode, KafkaBatchAggregationResult result,
                            java.util.Date batchTime) {
        for (String key : new TreeSet<>(result.getDailyIncrements().keySet())) {
            KafkaBatchAggregationResult.Increment inc = result.getDailyIncrements().get(key);
            if (inc.getSuccess() <= 0 && inc.getError() <= 0) {
                continue;
            }
            String[] parts = split(key, 2);
            LocalDate day = LocalDate.parse(parts[1]);
            dailyOverviewMapper.mergeIncrement(taskCode, java.sql.Date.valueOf(day),
                    inc.getSuccess(), inc.getError(), batchTime);
        }
    }

    private void writeHourly(String taskCode, KafkaBatchAggregationResult result,
                             java.util.Date batchTime) {
        for (String key : new TreeSet<>(result.getHourlyIncrements().keySet())) {
            KafkaBatchAggregationResult.Increment inc = result.getHourlyIncrements().get(key);
            long increment = Math.addExact(inc.getSuccess(), inc.getError());
            if (increment <= 0) {
                continue;
            }
            String[] parts = split(key, 2);
            LocalDateTime hour = LocalDateTime.parse(parts[1],
                    KafkaBatchAggregator.HOUR_KEY_FORMAT);
            hourlyOverviewMapper.mergeIncrement(taskCode, java.sql.Timestamp.valueOf(hour),
                    increment, batchTime);
        }
    }

    private void writeDimCumulative(String taskCode, KafkaBatchAggregationResult result,
                                    java.util.Date batchTime) {
        for (String key : new TreeSet<>(result.getDimCumulativeIncrements().keySet())) {
            KafkaBatchAggregationResult.Increment inc =
                    result.getDimCumulativeIncrements().get(key);
            if (inc.getSuccess() <= 0 && inc.getError() <= 0) {
                continue;
            }
            String[] parts = split(key, 3);
            dimCumulativeMapper.mergeIncrement(taskCode, parts[1], parts[2],
                    inc.getSuccess(), inc.getError(), batchTime);
        }
    }

    private void writeDimDaily(String taskCode, KafkaBatchAggregationResult result,
                               java.util.Date batchTime) {
        for (String key : new TreeSet<>(result.getDimDailyIncrements().keySet())) {
            KafkaBatchAggregationResult.Increment inc =
                    result.getDimDailyIncrements().get(key);
            if (inc.getSuccess() <= 0 && inc.getError() <= 0) {
                continue;
            }
            String[] parts = split(key, 4);
            LocalDate day = LocalDate.parse(parts[3]);
            dimDailyMapper.mergeIncrement(taskCode, parts[1], parts[2], java.sql.Date.valueOf(day),
                    inc.getSuccess(), inc.getError(), batchTime);
        }
    }

    private String[] split(String key, int expectedParts) {
        String[] parts = key.split("\\" + SEP, -1);
        if (parts.length != expectedParts) {
            throw new IllegalArgumentException(
                    "Invalid aggregation key, expected " + expectedParts + " parts: " + key);
        }
        return parts;
    }
}
