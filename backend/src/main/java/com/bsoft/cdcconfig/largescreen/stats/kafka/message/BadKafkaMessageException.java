package com.bsoft.cdcconfig.largescreen.stats.kafka.message;

/**
 * 无法解析或无法分类的消息。记录原因后跳过，不视为基础设施故障。
 */
public class BadKafkaMessageException extends Exception {

    public BadKafkaMessageException(String reason) {
        super(reason);
    }
}
