package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

/**
 * 大屏 Kafka 统计任务配置：仅使用启停开关与批大小。
 */
public final class KafkaStatsTaskConfig {

    private final String taskCode;
    private final int enabled;
    private final int batchSize;

    public KafkaStatsTaskConfig(String taskCode, int enabled, int batchSize) {
        if (taskCode == null || taskCode.trim().isEmpty()) {
            throw new IllegalArgumentException("taskCode must not be empty");
        }
        if (enabled != 0 && enabled != 1) {
            throw new IllegalArgumentException("enabled must be 0 or 1");
        }
        if (batchSize < 1 || batchSize > 1000000) {
            throw new IllegalArgumentException("batchSize must be 1-1000000");
        }
        this.taskCode = taskCode;
        this.enabled = enabled;
        this.batchSize = batchSize;
    }

    public String getTaskCode() { return taskCode; }

    public int getEnabled() { return enabled; }

    public boolean isEnabled() { return enabled == 1; }

    public int getBatchSize() { return batchSize; }
}
