package com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm;

import com.bsoft.cdcconfig.largescreen.stats.config.DimKeyBuilder;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.ParsedKafkaLog;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Kafka 日志批次聚合：仅写 SOURCE_DATA_SOURCE 与 TARGET_DB 两个维度。
 * 每次聚合只处理本次 poll 的解析结果，由调用方通过 mergeFrom 累积到待提交区间。
 */
@Component
public class KafkaBatchAggregator {

    public static final String DIM_SOURCE = "SOURCE_DATA_SOURCE";
    public static final String DIM_TARGET = "TARGET_DB";

    static final DateTimeFormatter HOUR_KEY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH");

    private static final String SEP = "|";

    public KafkaBatchAggregationResult aggregate(String taskCode, List<ParsedKafkaLog> logs) {
        KafkaBatchAggregationResult result = new KafkaBatchAggregationResult();
        long dualNull = 0;
        long totalSuccess = 0;
        long totalError = 0;

        for (ParsedKafkaLog log : logs) {
            long successInc = log.getResultCode() == 0 ? 1L : 0L;
            long errorInc = log.getResultCode() == 0 ? 0L : 1L;

            result.addCumulative(taskCode, successInc, errorInc);

            String srcDim = DimKeyBuilder.buildSourceDimKey(log.getSourceDataSourceId());
            String tgtDim = DimKeyBuilder.buildTargetDbDimKey(log.getTargetDataSourceId());
            result.addDimCumulative(taskCode + SEP + DIM_SOURCE + SEP + srcDim,
                    successInc, errorInc);
            result.addDimCumulative(taskCode + SEP + DIM_TARGET + SEP + tgtDim,
                    successInc, errorInc);

            LocalDateTime effective = log.effectiveTime();
            if (effective != null) {
                LocalDate day = effective.toLocalDate();
                LocalDateTime hour = effective.truncatedTo(ChronoUnit.HOURS);

                result.addDaily(taskCode + SEP + day, successInc, errorInc);
                result.addHourly(taskCode + SEP + HOUR_KEY_FORMAT.format(hour),
                        successInc, errorInc);

                result.addDimDaily(taskCode + SEP + DIM_SOURCE + SEP + srcDim + SEP + day,
                        successInc, errorInc);
                result.addDimDaily(taskCode + SEP + DIM_TARGET + SEP + tgtDim + SEP + day,
                        successInc, errorInc);
            } else {
                dualNull = Math.addExact(dualNull, 1L);
            }

            totalSuccess = Math.addExact(totalSuccess, successInc);
            totalError = Math.addExact(totalError, errorInc);
        }

        result.setTotalRecords(logs.size());
        result.setDualNullTimeRecords(dualNull);
        result.setTotalSuccessIncrement(totalSuccess);
        result.setTotalErrorIncrement(totalError);
        return result;
    }
}
