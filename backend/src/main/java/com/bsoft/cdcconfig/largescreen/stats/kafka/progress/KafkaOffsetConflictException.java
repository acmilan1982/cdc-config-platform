package com.bsoft.cdcconfig.largescreen.stats.kafka.progress;

/**
 * 进度条件更新影响行数不为 1：存在并发写入或提交结果未知。
 * 调用方必须重新读取库内已提交位置后再消费。
 */
public class KafkaOffsetConflictException extends RuntimeException {

    public KafkaOffsetConflictException(String message) {
        super(message);
    }
}
