package com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 待提交区间的五类增量及计数。
 * 键格式：
 * 累计 taskCode
 * 每日 taskCode|yyyy-MM-dd
 * 小时 taskCode|yyyy-MM-dd HH
 * 维度累计 taskCode|DIM_TYPE|DIM_VALUE
 * 维度每日 taskCode|DIM_TYPE|DIM_VALUE|yyyy-MM-dd
 * 增量值不可变，跨 poll 合并时逐项检查 long 溢出。
 */
public class KafkaBatchAggregationResult {

    public static final class Increment {
        private final long success;
        private final long error;

        public Increment(long success, long error) {
            this.success = success;
            this.error = error;
        }

        public long getSuccess() { return success; }

        public long getError() { return error; }
    }

    private final Map<String, Increment> cumulativeIncrements = new LinkedHashMap<>();
    private final Map<String, Increment> dailyIncrements = new LinkedHashMap<>();
    private final Map<String, Increment> hourlyIncrements = new LinkedHashMap<>();
    private final Map<String, Increment> dimCumulativeIncrements = new LinkedHashMap<>();
    private final Map<String, Increment> dimDailyIncrements = new LinkedHashMap<>();

    private long totalRecords;
    private long dualNullTimeRecords;
    private long totalSuccessIncrement;
    private long totalErrorIncrement;

    public void addCumulative(String key, long successInc, long errorInc) {
        merge(cumulativeIncrements, key, successInc, errorInc);
    }

    public void addDaily(String key, long successInc, long errorInc) {
        merge(dailyIncrements, key, successInc, errorInc);
    }

    public void addHourly(String key, long successInc, long errorInc) {
        merge(hourlyIncrements, key, successInc, errorInc);
    }

    public void addDimCumulative(String key, long successInc, long errorInc) {
        merge(dimCumulativeIncrements, key, successInc, errorInc);
    }

    public void addDimDaily(String key, long successInc, long errorInc) {
        merge(dimDailyIncrements, key, successInc, errorInc);
    }

    public void mergeFrom(KafkaBatchAggregationResult other) {
        if (other == null) {
            return;
        }
        mergeMap(cumulativeIncrements, other.cumulativeIncrements);
        mergeMap(dailyIncrements, other.dailyIncrements);
        mergeMap(hourlyIncrements, other.hourlyIncrements);
        mergeMap(dimCumulativeIncrements, other.dimCumulativeIncrements);
        mergeMap(dimDailyIncrements, other.dimDailyIncrements);
        totalRecords = Math.addExact(totalRecords, other.totalRecords);
        dualNullTimeRecords = Math.addExact(dualNullTimeRecords, other.dualNullTimeRecords);
        totalSuccessIncrement = Math.addExact(totalSuccessIncrement, other.totalSuccessIncrement);
        totalErrorIncrement = Math.addExact(totalErrorIncrement, other.totalErrorIncrement);
    }

    private static void mergeMap(Map<String, Increment> target,
                                 Map<String, Increment> source) {
        for (Map.Entry<String, Increment> entry : source.entrySet()) {
            Increment inc = entry.getValue();
            merge(target, entry.getKey(), inc.getSuccess(), inc.getError());
        }
    }

    private static void merge(Map<String, Increment> map, String key,
                              long successInc, long errorInc) {
        Increment current = map.get(key);
        long newSuccess;
        long newError;
        if (current == null) {
            newSuccess = successInc;
            newError = errorInc;
        } else {
            newSuccess = Math.addExact(current.getSuccess(), successInc);
            newError = Math.addExact(current.getError(), errorInc);
        }
        map.put(key, new Increment(newSuccess, newError));
    }

    public Map<String, Increment> getCumulativeIncrements() {
        return Collections.unmodifiableMap(cumulativeIncrements);
    }

    public Map<String, Increment> getDailyIncrements() {
        return Collections.unmodifiableMap(dailyIncrements);
    }

    public Map<String, Increment> getHourlyIncrements() {
        return Collections.unmodifiableMap(hourlyIncrements);
    }

    public Map<String, Increment> getDimCumulativeIncrements() {
        return Collections.unmodifiableMap(dimCumulativeIncrements);
    }

    public Map<String, Increment> getDimDailyIncrements() {
        return Collections.unmodifiableMap(dimDailyIncrements);
    }

    public long getTotalRecords() { return totalRecords; }

    public void setTotalRecords(long totalRecords) { this.totalRecords = totalRecords; }

    public long getDualNullTimeRecords() { return dualNullTimeRecords; }

    public void setDualNullTimeRecords(long dualNullTimeRecords) {
        this.dualNullTimeRecords = dualNullTimeRecords;
    }

    public long getTotalSuccessIncrement() { return totalSuccessIncrement; }

    public void setTotalSuccessIncrement(long v) { this.totalSuccessIncrement = v; }

    public long getTotalErrorIncrement() { return totalErrorIncrement; }

    public void setTotalErrorIncrement(long v) { this.totalErrorIncrement = v; }

    public boolean hasIncrements() {
        return totalSuccessIncrement > 0 || totalErrorIncrement > 0;
    }
}
