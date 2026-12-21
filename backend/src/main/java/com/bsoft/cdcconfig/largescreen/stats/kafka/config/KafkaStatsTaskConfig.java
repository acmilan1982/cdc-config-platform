package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

/**
 * 大屏 Kafka 统计任务的不可变运行配置。
 * 批量和间隔均为加载时兜底后的生效值。
 */
public final class KafkaStatsTaskConfig {

    public static final int MIN_BATCH_SIZE = 100;
    public static final int MAX_BATCH_SIZE = 10000;
    public static final int MIN_FLUSH_INTERVAL_SECONDS = 10;
    public static final int MAX_FLUSH_INTERVAL_SECONDS = 3600;

    private final String taskCode;
    private final int enabled;
    private final int batchSize;
    private final int flushIntervalSeconds;

    public KafkaStatsTaskConfig(String taskCode, int enabled, int batchSize,
                                int flushIntervalSeconds) {
        if (taskCode == null || taskCode.trim().isEmpty()) {
            throw new IllegalArgumentException("taskCode must not be empty");
        }
        if (enabled != 0 && enabled != 1) {
            throw new IllegalArgumentException("enabled must be 0 or 1");
        }
        if (batchSize < MIN_BATCH_SIZE || batchSize > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("batchSize must be 100-10000");
        }
        if (flushIntervalSeconds < MIN_FLUSH_INTERVAL_SECONDS
                || flushIntervalSeconds > MAX_FLUSH_INTERVAL_SECONDS) {
            throw new IllegalArgumentException("flushIntervalSeconds must be 10-3600");
        }
        this.taskCode = taskCode;
        this.enabled = enabled;
        this.batchSize = batchSize;
        this.flushIntervalSeconds = flushIntervalSeconds;
    }

    public String getTaskCode() { return taskCode; }

    public int getEnabled() { return enabled; }

    public boolean isEnabled() { return enabled == 1; }

    public int getBatchSize() { return batchSize; }

    public int getFlushIntervalSeconds() { return flushIntervalSeconds; }
}
