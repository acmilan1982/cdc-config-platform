package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import org.apache.kafka.clients.consumer.Consumer;

import java.util.Map;

/**
 * 消费者创建入口。生产实现返回真实 KafkaConsumer，测试注入 MockConsumer。
 */
@FunctionalInterface
public interface KafkaConsumerFactory {

    Consumer<String, String> create(Map<String, Object> configs);
}
