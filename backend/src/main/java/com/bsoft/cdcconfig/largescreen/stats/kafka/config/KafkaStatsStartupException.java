package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

/**
 * 大屏 Kafka 任务无法启动时的原因异常。
 * 调用方记录原因并暂停消费，不推进任何进度。
 */
public class KafkaStatsStartupException extends RuntimeException {

    public KafkaStatsStartupException(String message) {
        super(message);
    }

    public KafkaStatsStartupException(String message, Throwable cause) {
        super(message, cause);
    }
}
