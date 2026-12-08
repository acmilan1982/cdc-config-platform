package com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 单批 Kafka 日志的五类增量。
 * 键格式：
 * 累计 taskCode
 * 每日 taskCode|yyyy-MM-dd
 * 小时 taskCode|yyyy-MM-dd HH
 * 维度累计 taskCode|DIM_TYPE|DIM_VALUE
 * 维度每日 taskCode|DIM_TYPE|DIM_VALUE|yyyy-MM-dd
 */
public class KafkaBatchAggregationResult {

    private final Map<String, long[]> cumulativeIncrements = new LinkedHashMap<>();
    private final Map<String, long[]> dailyIncrements = new LinkedHashMap<>();
    private final Map<String, long[]> hourlyIncrements = new LinkedHashMap<>();
    private final Map<String, long[]> dimCumulativeIncrements = new LinkedHashMap<>();
    private final Map<String, long[]> dimDailyIncrements = new LinkedHashMap<>();

    private int totalRecords;
    private int dualNullTimeRecords;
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

    private void merge(Map<String, long[]> map, String key, long successInc, long errorInc) {
        long[] current = map.get(key);
        if (current == null) {
            map.put(key, new long[]{successInc, errorInc});
        } else {
            current[0] += successInc;
            current[1] += errorInc;
        }
    }

    public Map<String, long[]> getCumulativeIncrements() { return cumulativeIncrements; }

    public Map<String, long[]> getDailyIncrements() { return dailyIncrements; }

    public Map<String, long[]> getHourlyIncrements() { return hourlyIncrements; }

    public Map<String, long[]> getDimCumulativeIncrements() { return dimCumulativeIncrements; }

    public Map<String, long[]> getDimDailyIncrements() { return dimDailyIncrements; }

    public int getTotalRecords() { return totalRecords; }

    public void setTotalRecords(int totalRecords) { this.totalRecords = totalRecords; }

    public int getDualNullTimeRecords() { return dualNullTimeRecords; }

    public void setDualNullTimeRecords(int dualNullTimeRecords) {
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
