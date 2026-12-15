package com.bsoft.cdcconfig.common.kafka;

/**
 * 公共 Kafka 连接配置校验失败。
 * 异常信息仅包含字段名和修正建议，不包含认证凭据。
 */
public class KafkaClientConfigurationException extends RuntimeException {

    public KafkaClientConfigurationException(String message) {
        super(message);
    }

    public KafkaClientConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
